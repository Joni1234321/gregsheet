package com.gregsheet.client
import com.gregsheet.client.ClientDialog.Companion.line
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.CompatGregtechRecipes
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelGraph.ConnectionEdge
import com.gregsheet.core.CoreModelRecipe.Stack
import kotlin.math.ceil
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import org.lwjgl.glfw.GLFW
/**
 * Every way through the ore machines for one ore at one tier, from the game's own recipes: [Move] lists which machine can take an ore from one stage to
 * another, and a route is any chain of moves from raw ore to dust that this ore has recipes for.
 */
class OreRoutes(val source: ClientSearch.Source, val material: String, val tier: Voltage) {
    enum class Stage(val before: String, val after: String) {
        RAW("raw_", ""), CRUSHED("crushed_", "_ore"), PURIFIED("purified_", "_ore"), REFINED("refined_", "_ore"), IMPURE("impure_", "_dust"), PURE("pure_", "_dust"),
        DUST("", "_dust");
        /** Redstone's dust is just "redstone". */
        fun isStage(id: ResourceLocation, material: String) = id.path == before + material + after || this == DUST && id.path == material
        fun materialOf(id: ResourceLocation) =
            if (this != DUST && id.path.startsWith(before) && id.path.endsWith(after)) id.path.removePrefix(before).removeSuffix(after) else null
    }
    /** The recipe types that make the same step; the best recipe of them all is used. */
    data class Move(val from: Stage, val to: Stage, val types: List<String>)
    /** An ore that can go through the machines, and what comes out beside it on one route or another. */
    class Ore(val material: String, val icon: ItemStack, val byproducts: List<ResourceLocation>) {
        val name: String = icon.hoverName.string
        val byproductNames = byproducts.map { shortName(it) }
        val gives = byproductNames.distinct().joinToString(", ")
        val search = lower("$name, $gives")
    }
    /** [perOre]: what one raw ore gives, its own dust and gems first and stone last. [uses]: water and the like for one raw ore. */
    class Route(val graph: CoreModelGraph, val perOre: List<Pair<Stack, Double>>, val uses: List<Pair<Stack, Double>>, val byproducts: Double, val eut: Double) {
        val machines = graph.nodes.sumOf { whole(it) }
        fun gives(id: ResourceLocation) = perOre.firstOrNull { it.first.id == id }?.second ?: 0.0
    }

    /** The best machine for each move this ore has a recipe for. */
    val machines = MOVES.associateWith { best(it) }

    fun best(move: Move): CoreModelNode? = recipes(source, move).filter { sr -> sr.inputIds!!.any { move.from.isStage(it, material) } && sr.outputIds!!.any { move.to.isStage(it, material) } }
        .mapNotNull { source.build(it) }.map { node ->
            node.inputs[input(node, move)].let { slot -> slot.selectAlternative(slot.alternatives.first { move.from.isStage(it, material) }) }
            CoreModelGraph().also { it.addNode(node); ClientGuiActions.applyTier(it, tier) }
            node
        }
        // Most ore first (a hammer gives half the crushed ore), plain water before distilled, then the byproducts, and the faster of equals.
        .minWithOrNull(compareBy<CoreModelNode> { -perOre(it, move) { stack -> if (move.to.isStage(stack.id!!, material)) 1.0 else 0.0 } }
            .thenBy { node -> node.inputs.count { it.id?.path == "distilled_water" } }.thenBy { -perOre(it, move, ::byproductWeight) }.thenBy { -it.getInputSlotRate(input(it, move), RateBasis.NOMINAL) })
    fun input(node: CoreModelNode, move: Move) = node.inputs.indexOfFirst { slot -> slot.alternatives.any { move.from.isStage(it, material) } }
    fun output(node: CoreModelNode, move: Move) = node.outputs.indexOfFirst { move.to.isStage(it.id!!, material) }
    /** What the machine makes for one ore that goes in, rounded so that equal recipes compare as equal. */
    fun perOre(node: CoreModelNode, move: Move, weight: (Stack) -> Double) =
        round4(node.outputs.indices.sumOf { node.getOutputSlotRate(it, RateBasis.NOMINAL) * weight(node.outputs[it]) } / node.getInputSlotRate(input(node, move), RateBasis.NOMINAL))
    /** Also "quartz" out of nether quartz. */
    fun isOwn(stack: Stack) = CoreSolverOres.Items.mentions(stack.id, material) || material.endsWith("_" + stack.id!!.path)
    /** In dusts: nine nuggets are one. Stone and more of the ore itself are no byproduct. */
    fun byproductWeight(stack: Stack) = when {
        isOwn(stack) || stack.id!!.path == STONE -> 0.0
        stack.id!!.path.endsWith("_nugget") -> 1 / 9.0
        else -> 1.0
    }

    /** Every route, sized to take [rate] raw ore a second, on graphs of their own. */
    fun routes(rate: Double) = chains(Stage.RAW).map { route(it, rate) }
    fun chains(from: Stage): List<List<Move>> =
        if (from == Stage.DUST) listOf(listOf()) else MOVES.filter { it.from == from && machines[it] != null }.flatMap { move -> chains(move.to).map { listOf(move) + it } }

    fun route(moves: List<Move>, rate: Double): Route {
        val graph = CoreModelGraph()
        var feed = rate
        for ((i, move) in moves.withIndex()) {
            val node = machines[move]!!.copy()
            graph.addNode(node)
            node.machineCount = 1.0
            node.machineCount = feed / node.getInputSlotRate(input(node, move), RateBasis.NOMINAL)
            feed = node.getOutputSlotRate(output(node, move), RateBasis.NOMINAL)
            if (i > 0) { graph.nodes[i - 1].let { graph.addConnection(ConnectionEdge(it.id, output(it, moves[i - 1]), node.id, input(node, move))) } }
        }
        val summary = CoreSolverSummary.computeSummary(graph)
        val made = summary.netOutputs.map { it.key to it.value / rate }
            .sortedWith(compareBy<Pair<Stack, Double>> { (stack, _) -> when { isOwn(stack) -> 0; stack.id!!.path == STONE -> 2; else -> 1 } }.thenBy { -it.second })
        return Route(graph, made, summary.rawInputs.filterKeys { !Stage.RAW.isStage(it.id!!, material) }.map { it.key to it.value / rate },
            made.sumOf { (stack, amount) -> amount * byproductWeight(stack) }, summary.totalEUt)
    }

    companion object {
        const val STONE = "stone_dust"
        val GRIND = listOf("macerator", "ore_crushing", "forge_hammer", "ore_forging")
        val MOVES = listOf(Move(Stage.RAW, Stage.CRUSHED, GRIND), Move(Stage.CRUSHED, Stage.IMPURE, GRIND), Move(Stage.PURIFIED, Stage.PURE, GRIND),
            Move(Stage.REFINED, Stage.DUST, GRIND), Move(Stage.CRUSHED, Stage.PURIFIED, listOf("ore_washer")),
            Move(Stage.CRUSHED, Stage.PURIFIED, listOf("chemical_bath", "ore_bathing")), Move(Stage.CRUSHED, Stage.REFINED, listOf("thermal_centrifuge")),
            Move(Stage.PURIFIED, Stage.REFINED, listOf("thermal_centrifuge")), Move(Stage.PURIFIED, Stage.PURE, listOf("sifter")),
            Move(Stage.IMPURE, Stage.DUST, listOf("centrifuge")), Move(Stage.IMPURE, Stage.DUST, listOf("ore_washer")),
            Move(Stage.PURE, Stage.DUST, listOf("centrifuge")), Move(Stage.PURE, Stage.DUST, listOf("electromagnetic_separator")))

        fun recipes(source: ClientSearch.Source, move: Move) =
            move.types.flatMap { source.inCategory(id("gtceu:$it")) }.filter { it.isSupported == Toggle.ON && it.inputIds != null && it.outputIds != null }
        fun whole(node: CoreModelNode) = ceil(node.machineCount - EPS).toInt()
        /** "Macerator" for an Advanced Macerator II: the tier is picked above the list. */
        fun machineName(node: CoreModelNode) = CompatGregtechRecipes.Handler.machineOfCategory[node.recipeCategoryId?.path]?.second ?: node.machineDisplayName ?: ""
        /** "Nickel" for Nickel Dust. */
        fun shortName(id: ResourceLocation) = stackOf(id).hoverName.string.removeSuffix(" Dust")

        /** Every ore that can be ground, by name. */
        fun ores(source: ClientSearch.Source): List<Ore> {
            val raw = HashMap<String, ResourceLocation>()
            val gives = HashMap<String, LinkedHashSet<ResourceLocation>>()
            for (move in MOVES) {
                for (sr in recipes(source, move)) {
                    for (input in sr.inputIds!!) {
                        val material = move.from.materialOf(input) ?: continue
                        if (sr.outputIds!!.none { move.to.isStage(it, material) }) continue
                        if (move.from == Stage.RAW) raw[material] = input
                        sr.outputIds.filterTo(gives.getOrPut(material) { LinkedHashSet() }) {
                            it.path != STONE && !it.path.endsWith("_nugget") && !CoreSolverOres.Items.mentions(it, material) && !material.endsWith("_" + it.path)
                        }
                    }
                }
            }
            return raw.map { (material, id) -> Ore(material, stackOf(id), gives[material].orEmpty().toList()) }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
    }
}

/** Ore Routes: pick an ore and a tier, compare what each way of processing it gives and costs, and put one on the board with a click. */
class ClientDialogOres(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 0, 0) {
    enum class Sort { BYPRODUCTS, MACHINES, POWER }
    val searchBox = ClientGuiDock.newField(label("ore_routes.search"), 40)
    val rateBox = ClientGuiDock.newField(Component.empty(), 16)
    val oreScroll = ClientDialog.Scroll()
    val routeScroll = ClientDialog.Scroll()
    var ores = listOf<OreRoutes.Ore>()
    var ore: OreRoutes.Ore? = null
    var tier = Voltage.LV
    var sort = Sort.BYPRODUCTS
    /** The byproduct the routes are sorted by instead of [sort]. */
    var wanted: ResourceLocation? = null
    /** The ore's machines at the tier, null until worked out. */
    var found: OreRoutes? = null
    var routes = listOf<OreRoutes.Route>()
    /** The rate the routes are sized for. */
    var sized = 0.0

    /** Opens on the ore of a clicked slot, or on the one looked at last. */
    fun open(material: String?) {
        fitSize(600, 330)
        visible = Toggle.ON
        tier = CoreStorage.pageManager.activePage.defaultVoltageTier ?: tier
        if (rateBox.value.isEmpty()) rateBox.value = "1/s"
        searchBox.value = ""
        searchBox.isFocused = true
        rateBox.isFocused = false
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null)
        load()
        pick(ores.firstOrNull { it.material == material } ?: ores.firstOrNull { it.material == ore?.material } ?: ores.firstOrNull { it.material == "iron" })
        oreScroll.offset = maxOf(0, ores.indexOf(ore) - 3) * ORE_H
    }

    /** The list of ores, narrower in a small window. */
    fun leftW() = minOf(170, w / 3)
    fun load() { if (ClientSearch.Cache.GLOBAL_CACHED == Toggle.ON) ores = OreRoutes.ores(ClientSearch.Source()) }

    override fun tick() {
        if (ores.isNotEmpty()) return
        load()
        pick(ores.firstOrNull { it.material == "iron" })
    }

    /** Shows an ore's routes. One found by the name of a byproduct has them sorted by it. */
    fun pick(ore: OreRoutes.Ore?) {
        this.ore = ore
        val query = lower(searchBox.value.trim())
        wanted = if (query.isEmpty() || ore == null || lower(ore.name).contains(query)) null else ore.byproducts.firstOrNull { lower(OreRoutes.shortName(it)).contains(query) }
        found = null
        routeScroll.toTop()
    }

    fun rate() = ClientGui.RateParser.parseRate(rateBox.value, ClientGuiFormat.activeTimeUnit).orElse(1.0)

    /** Works the routes out again after the ore, the tier or the rate changed. */
    fun update() {
        val ore = ore ?: return
        val known = found
        if (known != null && rate() == sized) return
        sized = rate()
        routes = (known ?: OreRoutes(ClientSearch.Source(), ore.material, tier).also { found = it }).routes(sized)
    }

    fun sorted() = routes.sortedWith(compareBy<OreRoutes.Route> { route ->
        val item = wanted
        when {
            item != null -> -round4(route.gives(item))
            sort == Sort.MACHINES -> route.machines.toDouble()
            sort == Sort.POWER -> route.eut
            else -> -round4(route.byproducts)
        }
    }.thenBy { it.machines }.thenBy { it.eut })

    fun shownOres() = lower(searchBox.value.trim()).let { query -> ores.filter { it.search.contains(query) } }

    override fun draw(k: Kit, x: Int, y: Int) {
        update()
        frame(k, x, y, tr("ore_routes.title"))
        guide(k, x, y, "monifactory/ores")
        k.input(searchBox, x + 8, y + 26, leftW(), 16)
        val shown = shownOres()
        k.list(oreScroll, shown, x + 8, y + 46, leftW(), h - 64, ORE_H) { row, _, rx, ry, rw ->
            k.row(rx, ry, rw, ORE_H, toggle(row === ore)) { pick(row) }
            k.g.renderItem(row.icon, rx + 5, ry + 4)
            k.text(k.fit(row.name, rw - 30), rx + 26, ry + 3, Theme.TEXT)
            k.text(k.fit(row.gives, rw - 30), rx + 26, ry + 13, Theme.FAINT)
        }
        if (shown.isEmpty()) k.textCenter(tr(if (ores.isEmpty()) "swap_ore.loading" else "ore_routes.no_ores"), x + 8 + leftW() / 2, y + h / 2, Theme.MUTED)
        if (ore != null) drawRoutes(k, x + leftW() + 16, y, w - leftW() - 24)
        hint(k, tr("ore_routes.hint"))
    }

    fun drawRoutes(k: Kit, x: Int, y: Int, w: Int) {
        val fieldW = ClientGui.TierLabel.WIDTH + 20
        val hover = k.hit(x, y + 26, fieldW, 16) {
            openMenu(x, y + 42) { m ->
                for (t in Voltage.entries.subList(Voltage.LV.ordinal, Voltage.UHV.ordinal + 1)) {
                    m.add(ClientDialog.Menu.Picture(ClientGui.TierLabel.WIDTH) { g, px, py -> ClientGui.TierLabel.draw(g, t, px, py) }) { tier = t; found = null }
                }
            }
        }
        k.box(x, y + 26, fieldW, 16, if (hover) Theme.CARD_LINE else Theme.SLOT, if (hover) Theme.HOVER_LINE else Theme.SLOT_LINE)
        ClientGui.TierLabel.draw(k.g, tier, x + 4, y + 29)
        k.textRight("▾", x + fieldW - 5, y + 30, Theme.MUTED)
        if (hover) k.tooltip = listOf(line(tr("ore_routes.tier"), Theme.TEXT))
        val rateX = k.text(tr("ore_routes.rate"), x + fieldW + 10, y + 30, Theme.MUTED) + 5
        k.input(rateBox, rateX, y + 26, minOf(60, x + w - rateX), 16)
        // Most byproducts, fewest machines, least power, then one icon per byproduct, on as many lines as they need.
        var tx = x
        var ty = y + 46
        fun fit(width: Int) { if (tx > x && tx + width > x + w) { tx = x; ty += 21 } }
        for (s in Sort.entries) {
            val text = tr("ore_routes.sort_" + lower(s.name))
            fit(font.width(text) + 10)
            k.tab(text, tx, ty, font.width(text) + 10, 18, toggle(wanted == null && sort == s)) { sort = s; wanted = null }
            tx += font.width(text) + 13
        }
        for (item in routes.flatMap { it.perOre }.filter { found!!.byproductWeight(it.first) == 1.0 }.distinctBy { it.first.id }.map { it.first }) {
            fit(18)
            if (k.tab("", tx, ty, 18, 18, toggle(wanted == item.id)) { wanted = item.id }) k.tooltip = listOf(line(tr("ore_routes.most", item.displayName), Theme.TEXT))
            ClientRender.Ingredients.render(k.g, item, tx + 1, ty + 1)
            tx += 21
        }
        val best = Math.max(EPS, routes.maxOf(::worth))
        k.list(routeScroll, sorted(), x, ty + 22, w, y + h - 18 - ty - 22, ROUTE_H) { route, _, rx, ry, rw -> drawRoute(k, route, rx, ry, rw, best) }
    }

    /** What the bar under a route measures: the byproduct picked, else all of them. */
    fun worth(route: OreRoutes.Route) = wanted?.let(route::gives) ?: route.byproducts

    /**
     * The machines by name, their icons with how many of each and the power, then what one ore gives and what it uses up. The bar along the bottom is its
     * byproducts against [best], the most of any route.
     */
    fun drawRoute(k: Kit, route: OreRoutes.Route, x: Int, y: Int, w: Int, best: Double) {
        val cost = tr("ore_routes.cost", route.machines, fmt("%,.0f", route.eut))
        val hover = k.row(x, y, w, ROUTE_H, Toggle.OFF) { place(route) }
        k.g.fill(x + 1, y + ROUTE_H - 3, x + 1 + ((w - 2) * worth(route) / best).toInt(), y + ROUTE_H - 1, if (wanted != null) Theme.SELECTED else Theme.OUTPUT)
        val title = route.graph.nodes.joinToString(" → ") { OreRoutes.machineName(it) }
        if (hover) { k.tooltip = listOf(line(title, Theme.TEXT), line(cost, Theme.MUTED)) }
        k.text(k.fit(title, w - 12), x + 6, y + 4, Theme.TEXT)
        var ix = x + 6
        for ((i, node) in route.graph.nodes.withIndex()) {
            if (i > 0) ix = k.text("→", ix, y + 20, Theme.FAINT) + 5
            k.g.renderItem(stackOf(node.machineIcon), ix, y + 15)
            val end = k.text("×" + OreRoutes.whole(node), ix + 18, y + 20, Theme.MUTED)
            if (k.hover(ix, y + 15, end - ix, 16)) {
                k.tooltip = listOf(line("${OreRoutes.machineName(node)} ×${ClientGuiFormat.formatExactNumber(round4(node.machineCount))}", Theme.TEXT)) +
                    node.inputs.map { line(tr("input"), it.displayName, Theme.INPUT) } + node.outputs.map { line(tr("output"), it.displayName, Theme.OUTPUT) }
            }
            ix = end + 5
        }
        if (ix + font.width(cost) < x + w - 6) k.textRight(cost, x + w - 6, y + 20, Theme.MUTED)
        ix = x + 6
        for ((stack, amount) in route.perOre) ix = drawAmount(k, stack, amount, ix, y + 33, when {
            stack.id == wanted -> Theme.SELECTED
            found!!.isOwn(stack) -> Theme.TEXT
            stack.id!!.path == OreRoutes.STONE -> Theme.FAINT
            else -> Theme.OUTPUT
        })
        if (route.uses.isEmpty()) return
        ix = k.text(tr("ore_routes.uses"), ix + 4, y + 38, Theme.FAINT) + 5
        for ((stack, amount) in route.uses) ix = drawAmount(k, stack, amount, ix, y + 33, Theme.INPUT)
    }

    /** An icon and how much of it goes with one ore; the name and the rate on hover. Returns where the next one goes. */
    fun drawAmount(k: Kit, stack: Stack, amount: Double, x: Int, y: Int, color: Int): Int {
        ClientRender.Ingredients.render(k.g, stack, x, y)
        val end = k.text(if (stack.isFluid) ClientGuiFormat.formatBatchAmount(round4(amount), stack.type) else ClientGuiFormat.formatWithTrimmedZeros(amount, 2, "", ""), x + 18, y + 5, color)
        if (k.hover(x, y, end - x, 16)) k.tooltip = listOf(line(stack.displayName, Theme.TEXT), line(ClientGuiFormat.formatRate(amount * sized, stack), color))
        return end + 6
    }

    fun place(route: OreRoutes.Route) {
        close()
        parent.actionHandler.placeRoute(route.graph, ore!!.name)
    }

    /** Up and down step through the ores. */
    override fun keyPressed(key: Key): Boolean {
        if (menu.open == Toggle.ON || key.code != GLFW.GLFW_KEY_UP && key.code != GLFW.GLFW_KEY_DOWN) return super.keyPressed(key)
        val shown = shownOres()
        if (shown.isEmpty()) return true
        val next = clamp(shown.indexOf(ore) + if (key.code == GLFW.GLFW_KEY_UP) -1 else 1, 0, shown.size - 1)
        pick(shown[next])
        oreScroll.show(next)
        return true
    }

    override fun closesOnOutsideClick() = true

    companion object {
        const val ORE_H = 24
        const val ROUTE_H = 52
    }
}
