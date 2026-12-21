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
    val ONE_AMP = mapOf(id("monilabs:large_lapotronic_generator") to Voltage.EV, id("monilabs:extreme_lapotronic_generator") to Voltage.IV)

    /**
     * A large turbine gets a rotor holder of the tier; its rotor is a plain one, 100% power and efficiency, until one is picked. Another generator gets the
     * dynamo hatch it can't run without.
     */
    fun large(node: CoreModelNode, machine: ResourceLocation, tier: Voltage) {
        CoreModelNodeLogic.HardwareSync.reconcileForMachine(node, machine)
        if (!CompatGregtechTurbines.isLargeTurbine(node)) {
            val amp = ONE_AMP[machine]
            if (amp != null) node.parallel = CompatGregtechPower.fit(amp.voltage.toDouble(), Math.abs(node.baseEUt))
            CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, amp ?: node.recipeTier)
            return
        }
        CompatGregtechTurbines.setRotorHolderTier(node, tier)
        CompatGregtechTurbines.autoCalculateTurbineParallel(node)
        node.markOverclockDirty()
    }
}

/** Power Options: type how much EU/t is needed, compare what gives it at a tier, and put the generators on the board with a click. */
class ClientDialogPower(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 0, 0) {
    enum class Sort { FUEL, MACHINES, MINE }
    val searchBox = ClientGuiDock.newField(label("power_options.search"), 40)
    val wantedBox = ClientGuiDock.newField(Component.empty(), 16)
    val machineScroll = ClientDialog.Scroll()
    val optionScroll = ClientDialog.Scroll()
    var fuels = listOf<CoreModelNode>()
    var fuelsFrom = -1L
    var tier = Voltage.LV
    /** Empty until worked out for the tier. */
    var options = listOf<PowerOptions.Option>()
    /** The generator whose fuels are shown, or null for all. */
    var machine: ResourceLocation? = null
    var sort = Sort.FUEL
    /** What the pages have left over, a second. */
    var made = mapOf<Stack, Double>()

    /** Asks for what the page is short of, or for one amp of the tier when it is short of nothing. */
    fun open() {
        fitSize(600, 330)
        visible = Toggle.ON
        tier = CoreStorage.pageManager.activePage.defaultVoltageTier ?: tier
        val short = -(CoreSolverSummary.powerPools(parent.graph.nodes).firstOrNull { it.steam == null }?.left ?: 0.0)
        wantedBox.value = fmt("%.0f", if (short > EPS) ceil(short) else tier.voltage.toDouble())
        searchBox.value = ""
        searchBox.isFocused = false
        wantedBox.isFocused = true
        made = CoreSolverSummary.Global.compute(CoreStorage.pageManager.pages.filter { !CoreStoragePages.isArchived(it) }).netOutputs
        options = listOf()
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null)
        load()
        sort = if (options.any { mine(it) > EPS }) Sort.MINE else Sort.FUEL
    }

    fun load() {
        if (ClientSearch.Cache.GLOBAL_CACHED == Toggle.OFF || options.isNotEmpty()) return
        if (fuelsFrom != ClientSearch.Cache.GLOBAL_VERSION) {
            fuels = PowerOptions.fuels(ClientSearch.Source())
            fuelsFrom = ClientSearch.Cache.GLOBAL_VERSION
        }
        options = fuels.flatMap { PowerOptions.options(it, tier) }
        if (options.none { it.machine == machine }) machine = null
    }

    override fun tick() { load() }

    fun wanted() = ClientGuiFormat.parseBatchAmount(wantedBox.value, Stack.Type.ITEM).takeIf { it > 0 } ?: tier.voltage.toDouble()
    /** The fuel's rate left over on the pages. */
    fun mine(option: PowerOptions.Option) = CoreSolverSummary.Global.rate(made, option.fuel)

    fun shown(): List<PowerOptions.Option> {
        val query = lower(searchBox.value.trim())
        val fitting = options.filter { (machine == null || it.machine == machine) && lower(it.fuel.displayName).contains(query) && (sort != Sort.MINE || mine(it) > EPS) }
        val fluidsFirst = compareBy<PowerOptions.Option> { it.fuel.isItem }
        return fitting.sortedWith(when (sort) {
            Sort.FUEL -> fluidsFirst.thenBy { -round4(it.perUnit) }.thenBy { it.count(wanted()) }
            Sort.MACHINES -> compareBy<PowerOptions.Option> { it.count(wanted()) }.thenBy { it.fuel.isItem }.thenBy { -it.perUnit }
            Sort.MINE -> compareBy { -mine(it) * it.perUnit }
        })
    }

    override fun draw(k: Kit, x: Int, y: Int) {
        frame(k, x, y, tr("power_options.title"))
        val leftW = minOf(170, w / 3)
        k.input(searchBox, x + 8, y + 26, leftW, 16)
        k.list(machineScroll, listOf(null) + options.distinctBy { it.machine }, x + 8, y + 46, leftW, h - 64, MACHINE_H) { o, _, rx, ry, rw ->
            k.row(rx, ry, rw, MACHINE_H, toggle(o?.machine == machine)) { machine = o?.machine; optionScroll.toTop() }
            if (o == null) { k.text(tr("power_options.all"), rx + 26, ry + 8, Theme.TEXT) }
            else {
                k.g.renderItem(stackOf(o.machine), rx + 5, ry + 4)
                k.text(k.fit(o.name, rw - 30), rx + 26, ry + 3, Theme.TEXT)
                k.text(tr("power_options.each", fmt("%,.0f", options.filter { it.machine == o.machine }.maxOf { it.eut })), rx + 26, ry + 13, Theme.FAINT)
            }
        }
        drawOptions(k, x + leftW + 16, y, w - leftW - 24)
        hint(k, tr("power_options.hint"))
    }

    fun drawOptions(k: Kit, x: Int, y: Int, w: Int) {
        val fieldW = ClientGui.TierLabel.WIDTH + 20
        val hover = k.hit(x, y + 26, fieldW, 16) {
            openMenu(x, y + 42) { m ->
                for (t in Voltage.entries.subList(Voltage.LV.ordinal, Voltage.UHV.ordinal + 1)) {
                    m.add(ClientDialog.Menu.Picture(ClientGui.TierLabel.WIDTH) { g, px, py -> ClientGui.TierLabel.draw(g, t, px, py) }) { tier = t; options = listOf(); load() }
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
        var tx = x
        var ty = y + 46
        for (s in Sort.entries) {
            val text = tr("power_options.sort_" + lower(s.name))
            if (tx > x && tx + font.width(text) + 10 > x + w) { tx = x; ty += 21 }
            k.tab(text, tx, ty, font.width(text) + 10, 18, toggle(sort == s)) { sort = s; optionScroll.toTop() }
            tx += font.width(text) + 13
        }
        val shown = shown()
        k.list(optionScroll, shown, x, ty + 22, w, y + h - 18 - ty - 22, OPTION_H) { o, _, rx, ry, rw -> drawOption(k, o, rx, ry, rw) }
        if (shown.isEmpty()) {
            k.textCenter(tr(when { options.isEmpty() && fuels.isEmpty() -> "swap_ore.loading"; sort == Sort.MINE -> "power_options.none_mine"; else -> "power_options.none" }),
                x + w / 2, y + h / 2, Theme.MUTED)
        }
    }

    /** The fuel with what the pages make of it, the generators for the wanted power, and the fuel that takes. */
    fun drawOption(k: Kit, o: PowerOptions.Option, x: Int, y: Int, w: Int) {
        val wanted = wanted()
        val burns = ClientGuiFormat.formatRate(o.burns(wanted), o.fuel)
        val perUnit = tr(if (o.fuel.isFluid) "power_options.per_mb" else "power_options.per_item", Numbers.formatCompactNumber(o.perUnit))
        val mine = mine(o)
        val covers = tr("power_options.you_make", ClientGuiFormat.formatRate(mine, o.fuel), Numbers.formatCompactNumber(mine * o.perUnit / TICKS_PER_SECOND))
        if (k.row(x, y, w, OPTION_H, Toggle.OFF) { place(o) }) {
            k.tooltip = listOf(line(o.fuel.displayName, Theme.TEXT), line("${o.name} ×${ClientGuiFormat.formatExactNumber(round4(wanted / o.eut))}", Theme.MUTED),
                line(tr("power_options.each", fmt("%,.0f", o.eut)), Theme.MUTED)) + (if (mine > EPS) listOf(line(covers, Theme.POWER)) else listOf()) +
                (if (CompatGregtechTurbines.isLargeTurbine(o.node)) listOf(line(tr("power_options.rotor"), Theme.MUTED)) else listOf()) +
                line(tr("power_options.place"), Theme.MUTED)
        }
        ClientRender.Ingredients.render(k.g, o.fuel, x + 5, y + 6)
        val right = x + w - 6
        val edge = minOf(k.textRight(burns, right, y + 5, Theme.INPUT), k.textRight(perUnit, right, y + 16, Theme.FAINT)) - 6
        val count = "×" + o.count(wanted)
        val countX = minOf(x + w * 6 / 10, edge - font.width(count))
        k.text(count, countX, y + 10, Theme.TEXT)
        k.g.renderItem(stackOf(o.machine), countX - 18, y + 6)
        val room = countX - 24 - (x + 26)
        k.text(k.fit(o.fuel.displayName, room), x + 26, y + 5, Theme.TEXT)
        k.text(k.fit(if (mine > EPS) covers else o.name, room), x + 26, y + 16, if (mine > EPS) Theme.POWER else Theme.FAINT)
    }

    fun place(option: PowerOptions.Option) {
        close()
        parent.actionHandler.placeGenerator(option.node.copy().also { it.machineCount = round4(wanted() / option.eut) }, option.fuel)
    }

    override fun closesOnOutsideClick() = true

    companion object {
        const val MACHINE_H = 24
        const val OPTION_H = 28
    }
}
