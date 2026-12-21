package com.gregsheet.client
import com.gregsheet.client.ClientDialog.Companion.line
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelRecipe.Stack
import com.gregsheet.viewer.Viewer
import kotlin.math.ceil
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.phys.Vec2
/** Every fuel of every generator that can be built at a tier, from the game's own recipes and with the board's own power math. */
object PowerOptions {
    /** One fuel in one generator: [node] is a card of one machine at full power, on a graph of its own. */
    class Option(val node: CoreModelNode, val tier: Voltage?) {
        val fuel = node.inputs[0]
        val eut = node.role.totalPower
        val machine = node.machineIcon!!
        val name = if (tier != null) OreRoutes.machineName(node) else CoreModelNodeLogic.Workstations.getWorkstationDisplayName(machine)
        /** EU out of one mB, or of one item. */
        val perUnit = eut * TICKS_PER_SECOND / node.getInputSlotRate(0, RateBasis.NOMINAL)
        /** What it burns a second to give that much EU/t. */
        fun burns(wanted: Double) = wanted * TICKS_PER_SECOND / perUnit
        fun count(wanted: Double) = ceil(wanted / eut - EPS).toInt()
    }

    /** A card for each recipe that makes EU. Of each recipe type one is tried first, since building all 80,000 would take minutes. */
    fun fuels(source: ClientSearch.Source): List<CoreModelNode> = source.recipes.filter { it.isSupported == Toggle.ON && it.inputIds?.isNotEmpty() == true }.groupBy { it.categoryId }.values
        .filter { recipes -> source.build(recipes[0])?.let(::makesEu) == true }.flatMap { recipes -> recipes.mapNotNull { source.build(it) } }
        .filter { makesEu(it) && it.inputs.isNotEmpty() }
    fun makesEu(node: CoreModelNode) = node.isGenerator && node.energyType == Energy.ELECTRIC_EU && node.baseEUt != 0.0

    /** The fuel in its best single block up to the tier, and in every multiblock that can be built by then. */
    fun options(fuel: CoreModelNode, tier: Voltage): List<Option> {
        val single = if (fuel.recipeTier > tier) null else ClientDialogMachine.findTierMachines(fuel).filter { (t, id) -> t <= tier && !CoreCatalogMultiblocks.isMultiblock(id) }.keys.maxOrNull()
        val big = CoreModelNodeLogic.Workstations.getMultiblockWorkstations(fuel).filter { (Viewer.activeAdapter.buildTier(it) ?: Voltage.LV) <= tier }
        return (listOfNotNull(single?.let { t -> card(fuel) { ClientGuiActions.Provisioning.provisionSingleblock(it, t) }.let { Option(it, t) } }) +
            big.map { id -> Option(card(fuel) { large(it, id, tier) }, null) }).filter { it.eut > EPS }
    }

    fun card(fuel: CoreModelNode, change: (CoreModelNode) -> Unit) = fuel.copy().also { CoreModelGraph().addNode(it); change(it); it.machineCount = 1.0 }

    /** Machines that burn as many fuels at once as fill one amp of a tier. GregTech's own engines the board knows by itself. */
    fun oneAmp(machine: ResourceLocation) = when (machine.toString()) {
        "monilabs:large_lapotronic_generator" -> Voltage.EV
        "monilabs:extreme_lapotronic_generator" -> Voltage.IV
        else -> null
    }

    /**
     * A large turbine gets a rotor holder of the tier; its rotor is a plain one, 100% power and efficiency, until one is picked. Another generator gets the
     * dynamo hatch it can't run without.
     */
    fun large(node: CoreModelNode, machine: ResourceLocation, tier: Voltage) {
        CoreModelNodeLogic.HardwareSync.reconcileForMachine(node, machine)
        if (!CompatGregtechTurbines.isLargeTurbine(node)) {
            val amp = oneAmp(machine)
            if (amp != null) node.parallel = CompatGregtechPower.fit(amp.voltage.toDouble(), Math.abs(node.baseEUt))
            CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, amp ?: node.recipeTier)
            return
        }
        CompatGregtechTurbines.setRotorHolderTier(node, tier)
        CompatGregtechTurbines.autoCalculateTurbineParallel(node)
        node.markOverclockDirty()
    }
}

/**
 * What Power Options and Fluid Veins count with, kept until the recipes change: the lines that make a fuel out of something, which are module templates, and
 * every fuel by itself.
 */
object PowerLines {
    /** Something to feed and the fuels that come of it: a [line] of machines sized for 1 a second of its main fuel, or a fuel by itself. Rates are a second. */
    class Way(val from: Stack, val tier: Voltage, val line: CoreModelGraph?) {
        val sum = line?.let { CoreSolverSummary.computeSummary(it) }
        /** The EU/t its own machines use. */
        val uses = sum?.totalEUt ?: 0.0
        val takes = sum?.rawInputs ?: mapOf(from to 1.0)
        val feed = takes.entries.firstOrNull { it.key.id == from.id }?.value ?: 0.0
        /** A boiler's steam is power on the board and no output, so it is read from its card. */
        val gives = if (sum == null) takes else sum.netOutputs + line!!.nodes.flatMap { n ->
            n.outputs.indices.filter(n::isPowerOutput).map { n.outputs[it] to n.getOutputSlotRate(it, RateBasis.NOMINAL) }
        }
    }

    /** The generators of one kind and what they burn, for the way as it is built. */
    class Burner(val option: PowerOptions.Option, val rate: Double) { val eut = rate * option.perUnit / TICKS_PER_SECOND }

    /** A way with the generators for its fuels, the one that makes the most first, sized to have [wanted] EU/t left when its own machines have taken theirs. */
    class Plan(val way: Way, val burners: List<Burner>, val wanted: Double) {
        val scale = wanted / (burners.sumOf { it.eut } - way.uses)
        val made = wanted + way.uses * scale
        val feed = way.feed * scale
        val machines = way.line?.nodes.orEmpty().filter { !it.isJunction }.groupBy { it.machineIcon!! }
            .mapValues { (_, same) -> same.sumOf { ceil(it.machineCount * scale - EPS).toInt() } }
        val generators = burners.groupBy { it.option.machine }.mapValues { (_, same) -> same.sumOf(::count) }
        val total = machines.values.sum() + generators.values.sum()
        val fuels = burners.joinToString(", ") { it.option.fuel.displayName }
        fun exact(burner: Burner) = burner.eut * scale / burner.option.eut
        fun count(burner: Burner) = ceil(exact(burner) - EPS).toInt()

        /** The line with its generators wired to it, ready for the board. */
        fun build(): CoreModelGraph {
            val graph = CoreModelGraph()
            way.line?.let { CoreStorageNodes.Clipboard.copyInto(it, graph) }
            for (n in graph.nodes) {
                if (n.isJunction) { n.externalSupplyRate *= scale }
                else { n.machineCount *= scale }
            }
            for (burner in burners) {
                val makers = graph.nodes.flatMap { n ->
                    n.outputs.indices.filter { i -> burner.option.fuel.matchesOrAlternative(n.outputs[i]) && graph.connections.none { it.fromNodeId == n.id && it.outputIndex == i } }
                        .map { n to it }
                }
                val generator = burner.option.node.copy()
                graph.addNode(generator)
                generator.machineCount = round4(exact(burner))
                for ((n, i) in makers) graph.addConnection(n.id, i, generator.id, 0)
            }
            return graph
        }
    }

    var version = -1L
    var ways = listOf<Way>()
    var plain = listOf<Way>()
    var fuels = listOf<CoreModelNode>()
    val options = HashMap<Voltage, List<PowerOptions.Option>>()

    /** Whether the recipes are read. */
    fun load(): Boolean {
        if (ClientSearch.Cache.GLOBAL_CACHED == Toggle.OFF) return false
        if (version == ClientSearch.Cache.GLOBAL_VERSION) return true
        val source = ClientSearch.Source()
        val templates = Templates.current()!!
        options.clear()
        fuels = PowerOptions.fuels(source)
        plain = fuels.map { it.inputs[0] }.distinct().map { Way(it, Voltage.LV, null) }
        ways = templates.works.filter { it.from != null }.mapNotNull { t ->
            val from = ClientNoteText.Symbols.itemOf(t.from) ?: ClientNoteText.Symbols.fluidOf(t.from) ?: return@mapNotNull null
            // Overclocked, a line eats several times as much of its own power, and needs more generators than it saves machines.
            templates.build(t, Voltage.LV)?.let { Way(from, t.tier, it.graph) }
        }.filter { it.feed > 0 }
        version = ClientSearch.Cache.GLOBAL_VERSION
        return true
    }

    fun optionsAt(tier: Voltage) = options.getOrPut(tier) { fuels.flatMap { PowerOptions.options(it, tier) } }

    /** A way for that much power with the generators of a tier, or of its own when that is higher. Null when nothing burns, or the line eats all it makes. */
    fun plan(way: Way, wanted: Double, tier: Voltage): Plan? {
        val fitting = way.gives.mapNotNull { (stack, rate) ->
            optionsAt(maxOf(tier, way.tier)).filter { it.fuel.matchesOrAlternative(stack) }.ifEmpty { null }?.let { rate to it }
        }
        fun eut(rate: Double, option: PowerOptions.Option) = rate * option.perUnit / TICKS_PER_SECOND
        val best = fitting.map { (rate, burners) -> burners.maxOf { eut(rate, it) } }
        val left = best.sum() - way.uses
        if (left <= EPS) return null
        // No generator for a trickle: a byproduct that gives under 3% of the power is left over.
        val burners = fitting.filterIndexed { i, _ -> best[i] > best.sum() * 0.03 }.map { (rate, all) ->
            Burner(all.minWith(compareBy<PowerOptions.Option> { it.count(eut(rate, it) * wanted / left) }.thenBy { -round4(it.perUnit) }.thenBy { it.eut }), rate)
        }.sortedByDescending { it.eut }
        return if (burners.sumOf { it.eut } - way.uses > EPS) Plan(way, burners, wanted) else null
    }
}

/** Power Options: type how much EU/t is needed and see, for each thing you could feed, what to build for it and how much of the power the line eats itself. */
class ClientDialogPower(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 0, 0) {
    enum class Shelf { ALL, MINE, FROM, FUELS }
    /** A row of the list on the left; [from] is the thing to feed on [Shelf.FROM]. */
    data class Pick(val shelf: Shelf, val from: Stack?)
    val searchBox = ClientGuiDock.newField(label("power_options.search"), 40)
    val wantedBox = ClientGuiDock.newField(Component.empty(), 16)
    val fromScroll = ClientDialog.Scroll()
    val planScroll = ClientDialog.Scroll()
    var tier = Voltage.LV
    var picked = Pick(Shelf.ALL, null)
    /** What the pages have left over, a second. */
    var made = mapOf<Stack, Double>()
    /** The rows on show, and what they were worked out for. */
    var plans = listOf<PowerLines.Plan>()
    var picks = listOf<Pair<Pick, PowerLines.Plan?>>()
    var plansFor = listOf<Any?>()

    /** Asks for what is short (null: on the page), or for one amp of the tier when that is nothing. A notes page gives the tier and a fuel to look for. */
    fun open(at: Voltage?, fuel: String, shortOf: Double?) {
        fitSize(620, 350)
        visible = Toggle.ON
        tier = at ?: CoreStorage.pageManager.activePage.defaultVoltageTier ?: tier
        val short = shortOf ?: -(CoreSolverSummary.powerPools(parent.graph.nodes).firstOrNull { it.steam == null }?.left ?: 0.0)
        wantedBox.value = fmt("%.0f", if (short > EPS) ceil(short) else tier.voltage.toDouble())
        searchBox.value = fuel
        searchBox.isFocused = false
        wantedBox.isFocused = true
        picked = Pick(Shelf.ALL, null)
        made = CoreSolverSummary.Global.compute(CoreStorage.pageManager.pages.filter { !CoreStoragePages.isArchived(it) }).netOutputs
        plansFor = listOf()
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null)
    }

    fun wanted() = ClientGuiFormat.parseBatchAmount(wantedBox.value, Stack.Type.ITEM).takeIf { it > 0 } ?: tier.voltage.toDouble()
    /** How much of what it starts from the pages have left over. */
    fun mine(way: PowerLines.Way) = CoreSolverSummary.Global.rate(made, way.from)

    fun refresh() {
        val asked = listOf(tier, wantedBox.value, searchBox.value, picked, PowerLines.version)
        if (asked == plansFor) return
        plansFor = asked
        val typed = lower(searchBox.value.trim())
        val lines = PowerLines.ways.filter { it.tier <= next() }.mapNotNull { PowerLines.plan(it, wanted(), tier) }
        val plain = PowerLines.plain.mapNotNull { PowerLines.plan(it, wanted(), tier) }
        fun best(plans: List<PowerLines.Plan>) = plans.groupBy { it.way.from }.values.map { same -> same.minBy { it.feed } }
        val ready = lines.filter { it.way.tier <= tier }
        // With the tier after this one only what beats what can be built now is worth showing.
        val later = best(lines.filter { it.way.tier > tier }).filter { l -> ready.none { it.way.from == l.way.from && it.feed <= l.feed } }
        val mine = (ready + plain).filter { mine(it.way) > EPS }
        picks = listOf(Pick(Shelf.ALL, null) to null) + (if (mine.isEmpty()) listOf() else listOf(Pick(Shelf.MINE, null) to null)) +
            lines.map { it.way.from }.distinct().map { from -> Pick(Shelf.FROM, from) to (best(ready) + later).first { it.way.from == from } } + (Pick(Shelf.FUELS, null) to null)
        if (picks.none { it.first == picked }) picked = Pick(Shelf.ALL, null)
        val byWorth = compareBy<PowerLines.Plan> { it.way.from.isItem }.thenBy { it.feed }
        plans = when {
            picked.shelf == Shelf.MINE -> mine.sortedBy { it.feed / mine(it.way) }
            picked.shelf == Shelf.FUELS -> plain.sortedWith(byWorth)
            picked.shelf == Shelf.FROM -> ready.filter { it.way.from == picked.from }.sortedBy { it.feed } + later.filter { it.way.from == picked.from }
            typed.isEmpty() -> best(ready).sortedBy { it.total } + later.sortedBy { it.total }
            else -> ready.sortedBy { it.total } + later.sortedBy { it.total } + plain.sortedWith(byWorth)
        }.filter { p -> typed in lower("${p.way.from.displayName} ${p.fuels} ${p.burners.joinToString { it.option.name }}") }
    }

    /** The tier after the picked one: what it would bring is shown too. */
    fun next() = Voltage.entries[tier.ordinal + 1]

    override fun draw(k: Kit, x: Int, y: Int) {
        if (PowerLines.load()) refresh()
        frame(k, x, y, tr("power_options.title"))
        guide(k, x, y, "power")
        val leftW = minOf(170, w / 3)
        k.input(searchBox, x + 8, y + 26, leftW, 16)
        k.list(fromScroll, picks, x + 8, y + 46, leftW, h - 64, PICK_H) { (pick, plan), _, rx, ry, rw ->
            k.row(rx, ry, rw, PICK_H, toggle(pick == picked)) { picked = pick; planScroll.toTop() }
            if (plan == null) { k.text(tr("power_options.shelf_" + lower(pick.shelf.name)), rx + 26, ry + 8, Theme.TEXT) }
            else {
                ClientRender.Ingredients.render(k.g, plan.way.from, rx + 5, ry + 4)
                k.text(k.fit(plan.way.from.displayName, rw - 30), rx + 26, ry + 3, if (plan.way.tier > tier) Theme.MUTED else Theme.TEXT)
                k.text(if (plan.way.tier > tier) tr("power_options.from_tier", plan.way.tier.name) else feed(plan),
                    rx + 26, ry + 13, Theme.FAINT)
            }
        }
        drawPlans(k, x + leftW + 16, y, w - leftW - 24)
        hint(k, tr("power_options.hint"))
    }

    fun drawPlans(k: Kit, x: Int, y: Int, w: Int) {
        val fieldW = ClientGui.TierLabel.WIDTH + 20
        val hover = k.hit(x, y + 26, fieldW, 16) {
            openMenu(x, y + 42) { m ->
                for (t in Voltage.entries.subList(Voltage.LV.ordinal, Voltage.UHV.ordinal + 1)) {
                    m.add(ClientDialog.Menu.Picture(ClientGui.TierLabel.WIDTH) { g, px, py -> ClientGui.TierLabel.draw(g, t, px, py) }) { tier = t }
                }
            }
        }
        k.box(x, y + 26, fieldW, 16, if (hover) Theme.CARD_LINE else Theme.SLOT, if (hover) Theme.HOVER_LINE else Theme.SLOT_LINE)
        ClientGui.TierLabel.draw(k.g, tier, x + 4, y + 29)
        k.textRight("▾", x + fieldW - 5, y + 30, Theme.MUTED)
        if (hover) k.tooltip = listOf(line(tr("power_options.tier"), Theme.TEXT))
        val boxX = k.text(tr("power_options.wanted"), x + fieldW + 10, y + 30, Theme.MUTED) + 5
        val boxW = minOf(60, x + w - boxX - 30)
        k.input(wantedBox, boxX, y + 26, boxW, 16)
        k.text("EU/t", boxX + boxW + 5, y + 30, Theme.MUTED)
        k.list(planScroll, plans, x, y + 46, w, h - 64, PLAN_H) { p, _, rx, ry, rw -> drawPlan(k, p, rx, ry, rw) }
        if (plans.isEmpty()) { k.textCenter(tr(if (PowerLines.version < 0) "swap_ore.loading" else "power_options.none"), x + w / 2, y + h / 2, Theme.MUTED) }
    }

    /**
     * What to feed and the fuel it becomes, and under it the machines to build. The bar is all the power that is made: green is left for you, orange is what the
     * line eats. Under My leftovers it is how much of the power needed they give, yellow until it is enough.
     */
    fun drawPlan(k: Kit, p: PowerLines.Plan, x: Int, y: Int, w: Int) {
        val later = p.way.tier > tier
        val mine = if (picked.shelf == Shelf.MINE) mine(p.way) / p.feed else 0.0
        if (k.row(x, y, w, PLAN_H, Toggle.OFF) { place(p) }) k.tooltip = tip(p)
        val right = x + w - 6
        ClientRender.Ingredients.render(k.g, p.way.from, x + 5, y + 4)
        val top = when {
            mine > 0 -> tr("power_options.you_have", eu(mine * p.wanted))
            p.way.line == null -> tr(if (p.way.from.isFluid) "power_options.per_mb" else "power_options.per_item", Numbers.formatCompactNumber(p.burners[0].option.perUnit))
            w < 300 -> eu(p.made) + " EU/t"
            else -> tr("power_options.makes", eu(p.made))
        }
        val edge = k.textRight(top, right, y + 8, if (mine > 0) Theme.POWER else Theme.TEXT) - 6
        var at = k.text(feed(p), x + 26, y + 8, Theme.INPUT) + 6
        at = k.text(k.fit(p.way.from.displayName, edge - at), at, y + 8, Theme.TEXT) + 4
        for ((stack, _) in extras(p)) {
            if (at + 26 > edge) break
            k.text("+", at, y + 8, Theme.MUTED)
            ClientRender.Ingredients.render(k.g, stack, at + 8, y + 4)
            at += 28
        }
        if (p.way.line != null && edge - at > 40) k.text(k.fit("→ " + p.fuels, edge - at), at, y + 8, Theme.MUTED)
        if (later) { ClientGui.TierLabel.draw(k.g, p.way.tier, x + 4, y + 28) }
        val used = if (p.way.line == null) right else k.textRight(tr("power_options.uses", eu(p.made - p.wanted)), right, y + 29, Theme.MUTED) - 6
        val start = x + 26 + (if (later) ClientGui.TierLabel.WIDTH - 14 else 0)
        val step = minOf(ICON_W, (used - start - 14) / maxOf(1, p.machines.size + p.generators.size))
        at = start
        for ((machine, count) in p.machines) { machine(k, machine, count, at, y + 24); at += step }
        if (p.way.line != null) { k.text("→", at, y + 29, Theme.MUTED); at += 12 }
        for ((machine, count) in p.generators) { machine(k, machine, count, at, y + 24); at += step }
        val full = w - 2
        val kept = Math.round(full * (if (mine > 0) minOf(1.0, mine) else p.wanted / p.made)).toInt().coerceAtLeast(2)
        k.g.fill(x + 1, y + PLAN_H - 4, x + 1 + kept, y + PLAN_H - 2, if (mine > 0 && mine < 1) Theme.WIRE_POWER else Theme.POWER)
        if (mine == 0.0 && kept < full - 1) k.g.fill(x + 2 + kept, y + PLAN_H - 4, x + 1 + full, y + PLAN_H - 2, Theme.OUTPUT)
    }

    /** A machine with how many of it in the corner, like a stack of items. */
    fun machine(k: Kit, id: ResourceLocation, count: Int, x: Int, y: Int) {
        val stack = stackOf(id)
        k.g.renderItem(stack, x, y)
        k.g.renderItemDecorations(font, stack, x, y, if (count > 1) Numbers.formatCompactNumber(count.toDouble()) else null)
    }

    /** What the line needs beside the thing it is fed: not water, or the air of the place it stands in. */
    fun extras(p: PowerLines.Plan) = p.way.takes.filterKeys { it.id != p.way.from.id && it.id?.path != "water" && it.id?.path?.endsWith("_marker") != true }

    /** The rate to feed it at. Fewer than one item a second is told by the minute or the hour, which is easier to picture than 0.007/s. */
    fun feed(p: PowerLines.Plan) = when {
        p.way.from.isFluid || p.feed >= 1 -> ClientGuiFormat.formatRate(p.feed, p.way.from)
        p.feed * 60 >= 1 -> ClientGuiFormat.formatWithTrimmedZeros(p.feed * 60, 1, "/min", "")
        else -> ClientGuiFormat.formatWithTrimmedZeros(p.feed * 3600, 1, "/h", "")
    }

    fun eu(eut: Double) = if (eut >= 100_000) Numbers.formatCompactNumber(eut) else fmt("%,.0f", eut)

    fun tip(p: PowerLines.Plan): List<Component> {
        fun rate(stack: Stack, perSecond: Double) = ClientGuiFormat.formatRate(perSecond * p.scale, stack) + " " + stack.displayName
        fun times(count: Double) = "×" + ClientGuiFormat.formatExactNumber(round4(count))
        val burnt = p.burners.map { it.option.fuel }
        val left = if (p.way.line == null) listOf() else p.way.gives.filterKeys { g -> burnt.none { it.matchesOrAlternative(g) } }.toList()
        val vein = FluidVeins.all().filter { it.fluid.id == p.way.from.id && p.way.from.isFluid }
        return listOf(line("${feed(p)} ${p.way.from.displayName}", Theme.TEXT)) + extras(p).map { (stack, rate) -> line("+ " + rate(stack, rate), Theme.TEXT) } +
            vein.map { line(tr("power_options.vein", placeName(it), it.min, it.max), Theme.MUTED) } +
            p.way.line?.nodes.orEmpty().filter { !it.isJunction }.map {
                line("${OreRoutes.machineName(it)} ${times(it.machineCount * p.scale)}: ${it.outputs.firstOrNull()?.displayName.orEmpty()}", Theme.MUTED)
            } +
            p.burners.map { line("${it.option.name} ${times(p.exact(it))}: ${rate(it.option.fuel, it.rate)}", Theme.POWER) } +
            left.map { (stack, rate) -> line(tr("power_options.left_over", rate(stack, rate)), Theme.MUTED) } +
            (if (p.burners.any { CompatGregtechTurbines.isLargeTurbine(it.option.node) }) listOf(line(tr("power_options.rotor"), Theme.MUTED)) else listOf())
    }

    fun place(p: PowerLines.Plan) {
        close()
        parent.actionHandler.placePower(p.build(), p.way.from)
    }

    override fun closesOnOutsideClick() = true

    companion object {
        const val PICK_H = 24
        const val PLAN_H = 48
        const val ICON_W = 24
        fun placeName(v: FluidVeins.Vein) = v.place.split('_').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
    }
}

/** Fluid Veins: the power each Fluid Drilling Rig gets out of a vein, from what the Prospector shows, and how it falls over time. */
class ClientDialogVeins(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 0, 0) {
    /** What a rig gets out of the vein, [now] and at its [lowest]: EU/t with the rig's own power taken off, or mB/s of a fluid that nothing burns. */
    class Yield(val rig: FluidVeins.Rig, val pump: FluidVeins.Pump, val now: Double, val lowest: Double) {
        fun at(seconds: Double) = if (seconds >= pump.seconds) lowest else now + (lowest - now) * seconds / pump.seconds
    }
    val shownBox = ClientGuiDock.newField(Component.empty(), 6)
    val percentBox = ClientGuiDock.newField(Component.empty(), 5)
    val veinScroll = ClientDialog.Scroll()
    var veins = listOf<FluidVeins.Vein>()
    var vein: FluidVeins.Vein? = null
    var boost = Toggle.OFF
    /** The rig the graph is drawn for. */
    var rig = Voltage.MV
    /** What the fluid is turned into; null for the best at the page's tier. */
    var way: PowerLines.Way? = null

    fun open() {
        fitSize(620, 350)
        visible = Toggle.ON
        if (veins.isEmpty()) veins = FluidVeins.all()
        if (vein == null) veins.firstOrNull()?.let(::pick)
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null)
    }

    /** Starts from a full vein of the middle size. */
    fun pick(picked: FluidVeins.Vein) {
        vein = picked
        way = null
        shownBox.value = ((picked.min + picked.max) / 2).toString()
        percentBox.value = "100"
    }

    /** Each way to burn the fluid, with the EU/t that 1 mB/s of it leaves. */
    fun ways(v: FluidVeins.Vein) =
        (PowerLines.plain + PowerLines.ways).filter { it.from == v.fluid }.mapNotNull { PowerLines.plan(it, 1000.0, it.tier) }.map { it to it.wanted / it.feed }

    override fun draw(k: Kit, x: Int, y: Int) {
        PowerLines.load()
        frame(k, x, y, tr("fluid_veins.title"))
        guide(k, x, y, "monifactory/oil")
        val leftW = minOf(170, w / 3)
        k.list(veinScroll, veins, x + 8, y + 26, leftW, h - 44, VEIN_H) { v, _, rx, ry, rw ->
            k.row(rx, ry, rw, VEIN_H, toggle(v === vein)) { pick(v) }
            ClientRender.Ingredients.render(k.g, v.fluid, rx + 5, ry + 4)
            k.text(k.fit(v.fluid.displayName, rw - 30), rx + 26, ry + 3, Theme.TEXT)
            k.text(k.fit("${ClientDialogPower.placeName(v)}, ${tr("fluid_veins.range", v.min, v.max)}", rw - 30), rx + 26, ry + 13, Theme.FAINT)
        }
        val v = vein
        if (v == null) { k.textCenter(tr("fluid_veins.none"), x + (leftW + w) / 2, y + h / 2, Theme.MUTED) }
        else { drawVein(k, v, x + leftW + 18, y + 26, w - leftW - 28) }
        hint(k, tr("fluid_veins.hint"))
    }

    /** The boxes for what the Prospector shows, what to burn the fluid as, a row per rig, and the graph of the picked one. */
    fun drawVein(k: Kit, v: FluidVeins.Vein, x: Int, y: Int, w: Int) {
        ClientRender.Ingredients.render(k.g, v.fluid, x, y)
        k.text(k.fit("${v.fluid.displayName}, ${ClientDialogPower.placeName(v)}", w - 22), x + 22, y + 5, Theme.SELECTED)
        var at = k.text(tr("fluid_veins.shown"), x, y + 26, Theme.MUTED) + 4
        k.input(shownBox, at, y + 22, 34, 16)
        at = k.text("mB/s", at + 38, y + 26, Theme.MUTED) + 6
        k.input(percentBox, at, y + 22, 28, 16)
        k.text(tr("fluid_veins.left"), at + 32, y + 26, Theme.MUTED)
        k.checkbox(tr("fluid_veins.boost"), x - 4, y + 42, w, 16, boost) { boost = boost.other() }
        val ways = ways(v)
        // The first rig is an MV machine.
        val atTier = maxOf(CoreStorage.pageManager.activePage.defaultVoltageTier ?: Voltage.MV, Voltage.MV)
        val burnt = ways.firstOrNull { it.first.way === way } ?: ways.filter { it.first.way.tier <= atTier }.maxByOrNull { it.second }
            ?: ways.minByOrNull { it.first.way.tier }
        val tabs = ways.map { (plan, _) ->
            val names = plan.burners[0].option.fuel.displayName + (if (plan.burners.size > 1) " +${plan.burners.size - 1}" else "")
            plan to if (plan.way.line == null) names else "$names, ${plan.way.tier.name}"
        }
        val title = tr(if (ways.isEmpty()) "fluid_veins.no_fuel" else "fluid_veins.burn")
        // In a small window without room for both, the title goes and the buttons get narrower.
        val tight = font.width(title) + 6 + tabs.sumOf { font.width(it.second) + 13 } > w + 3
        val pad = if (tight) 6 else 10
        var tx = if (tight) x else k.text(title, x, y + 67, Theme.MUTED) + 6
        for ((plan, text) in tabs) {
            if (k.tab(text, tx, y + 62, font.width(text) + pad, 18, toggle(plan.way === burnt!!.first.way)) { way = plan.way }) {
                k.tooltip = listOf(line(plan.fuels, Theme.TEXT)) + plan.way.line?.nodes.orEmpty().filter { !it.isJunction }.map { line(OreRoutes.machineName(it), Theme.MUTED) }
            }
            tx += font.width(text) + pad + 3
        }
        val shown = Math.max(1.0, ClientGuiFormat.parseBatchAmount(shownBox.value, Stack.Type.ITEM)).toInt()
        val percent = Math.min(100.0, ClientGuiFormat.parseBatchAmount(percentBox.value, Stack.Type.ITEM))
        val yields = FluidVeins.rigs().map { rig ->
            val p = v.pump(shown, percent, rig, boost)
            fun worth(rate: Double) = if (burnt == null) rate else rate * burnt.second - rig.power(boost)
            Yield(rig, p, worth(p.now), worth(p.lowest))
        }
        val unit = if (burnt == null) "mB/s" else "EU/t"
        drawRigs(k, yields, unit, x, y + 86, w)
        val graphY = y + 86 + 18 + yields.size * RIG_H + 6
        drawGraph(k, yields, unit, x, graphY, w, this.y() + h - 32 - graphY)
    }

    fun drawRigs(k: Kit, yields: List<Yield>, unit: String, x: Int, y: Int, w: Int) {
        // A small window keeps the two that matter; the graph has the time.
        val columns = if (w < 330) listOf("now", "end") else listOf("now", "after", "end", "power")
        val colW = (w - RIG_W) / columns.size
        fun right(c: Int) = x + RIG_W + (c + 1) * colW - 6
        k.box(x, y, w, 16, Theme.BAR, Theme.LINE)
        columns.forEachIndexed { c, name ->
            k.textRight(tr("fluid_veins.$name"), right(c), y + 4, Theme.MUTED)
            if (k.hover(right(c) - colW + 6, y, colW, 16)) k.tooltip = listOf(line(tr("fluid_veins.$name.desc"), Theme.TEXT))
        }
        yields.forEachIndexed { r, own ->
            val ry = y + 18 + r * RIG_H
            val dry = own.pump.lowest == 0.0
            val over = k.hit(x, ry, w, RIG_H - 2) { rig = own.rig.tier }
            k.box(x, ry, w, RIG_H - 2, if (over) Theme.ROW_HOVER else Theme.CARD,
                when { own.rig.tier == rig -> Theme.SELECTED; over -> Theme.HOVER_LINE; else -> Theme.CARD_LINE })
            k.g.renderItem(stackOf(id("gtceu:${lower(own.rig.tier.name)}_fluid_drilling_rig")), x + 4, ry + 1)
            ClientGui.TierLabel.draw(k.g, own.rig.tier, x + 25, ry + 4)
            columns.forEachIndexed { c, name ->
                when {
                    name == "now" -> k.textRight(amount(own.now, unit), right(c), ry + 5, if (own.now < 0) Theme.PROBLEM else Theme.TEXT)
                    name == "after" -> k.textRight(if (own.pump.seconds > 0) ClientGuiFormat.formatETA(own.pump.seconds) else tr("fluid_veins.already"), right(c), ry + 5, Theme.TEXT)
                    name == "end" -> k.textRight(if (dry) tr("fluid_veins.dry") else amount(own.lowest, unit), right(c), ry + 5,
                        if (dry || own.lowest < 0) Theme.PROBLEM else Theme.TEXT)
                    else -> k.textRight(fmt("%,d EU/t", own.rig.power(boost)), right(c), ry + 5, Theme.MUTED)
                }
            }
            if (over) {
                k.tooltip = listOf(line(tr("fluid_veins.pumps", amount(own.pump.now, "mB/s"), amount(own.pump.lowest, "mB/s")), Theme.TEXT),
                    line(tr("fluid_veins.pumped", fmt("%,.0f B", own.pump.pumped / 1000)), Theme.MUTED))
            }
        }
    }

    /**
     * What the picked rig gets over time: it falls evenly and then stays. The other rigs' lines are drawn too where they fit in its scale, each with its tier at
     * its start. The mouse reads off any moment.
     */
    fun drawGraph(k: Kit, yields: List<Yield>, unit: String, x: Int, y: Int, w: Int, h: Int) {
        val own = yields.first { it.rig.tier == rig }
        val high = maxOf(own.now, 1.0)
        val step = ClientNoteText.Graph.step(high)
        val marks = ceil(high / step - EPS).toInt()
        val labels = (0..marks).map { fmt(if (step < 1) "%.1f" else "%,.0f", it * step) }
        val left = x + labels.maxOf { font.width(it) } + 6
        val room = x + w - left
        fun up(value: Double) = (h * (1 - maxOf(0.0, value) / (step * marks))).toFloat()
        labels.forEachIndexed { i, text ->
            if (h / marks > 9 || i == 0 || i == marks) k.textRight(text, left - 6, y + h - h * i / marks - 4, Theme.MUTED)
            k.g.fill(left, y + h - h * i / marks, x + w, y + h - h * i / marks + 1, Theme.LINE)
        }
        val span = if (own.pump.seconds > 0) own.pump.seconds * 1.4 else 86_400.0
        val gap = listOf(1, 2, 3, 6, 12, 24).map { it * 3600.0 }.firstOrNull { span / it <= 7 } ?: (ceil(span / 7 / 86_400) * 86_400)
        for (i in 0..(span / gap).toInt()) {
            val tx = left + (room * i * gap / span).toInt()
            k.g.fill(tx, y + h, tx + 1, y + h + 3, Theme.HOVER_LINE)
            val text = when { i == 0 -> tr("fluid_veins.start"); gap >= 86_400 -> fmt("%.0fd", i * gap / 86_400); else -> fmt("%.0fh", i * gap / 3600) }
            k.text(text, minOf(if (i == 0) tx else tx - font.width(text) / 2, x + w - font.width(text)), y + h + 5, Theme.MUTED)
        }
        for (px in 0 until room) {
            val top = up(own.at(span * px / room)).toInt()
            if (top < h) k.g.fill(left + px, y + top, left + px + 1, y + h, Theme.alpha(Theme.tier(own.rig.tier), 0x28))
        }
        for (drawn in yields.filter { it.now <= step * marks }) {
            val turn = (room * minOf(1.0, drawn.pump.seconds / span)).toFloat()
            val points = listOf(Vec2(0f, up(drawn.now)), Vec2(turn, up(drawn.at(span * turn / room))), Vec2(room.toFloat(), up(drawn.at(span))))
            k.g.at(left, y, 1f) { ClientNoteText.stroke(k.g, points.filterIndexed { i, p -> i == 0 || p.x > points[i - 1].x }, 0.8f, Theme.tier(drawn.rig.tier)) }
            if (drawn !== own && up(drawn.now) < h - 12) ClientGui.TierLabel.draw(k.g, drawn.rig.tier, left + 4, y + up(drawn.now).toInt() - 12)
        }
        if (own.lowest > 0) {
            val text = tr("fluid_veins.forever", amount(own.lowest, unit))
            k.textRight(text, x + w - 2, y + up(own.lowest).toInt() - 11, Theme.TEXT)
        }
        if (k.hover(left, y, room, h)) {
            val seconds = span * (k.mouseX - left) / room
            k.g.fill(k.mouseX, y, k.mouseX + 1, y + h, Theme.HOVER_LINE)
            k.tooltip = listOf(line(if (seconds < 60) tr("fluid_veins.start") else ClientGuiFormat.formatETA(seconds), Theme.MUTED)) +
                yields.map { line(it.rig.tier.name, amount(it.at(seconds), unit), if (it === own) Theme.TEXT else Theme.MUTED) }
        }
    }

    fun amount(value: Double, unit: String) = fmt("%,.0f ", value) + unit

    override fun closesOnOutsideClick() = true

    companion object {
        const val VEIN_H = 24
        const val RIG_W = 50
        const val RIG_H = 20
    }
}
