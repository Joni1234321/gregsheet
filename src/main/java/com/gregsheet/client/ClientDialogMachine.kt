package com.gregsheet.client
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientGui.Safety.playSound
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.core.CoreCatalogAddon.Category
import com.gregsheet.viewer.Viewer
import java.util.function.DoubleConsumer
import java.util.function.Supplier
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import net.minecraftforge.registries.ForgeRegistries
/**
 * Machine settings dialog. Top to bottom: the recipe with the title bar's buttons, the machine with its own settings (from [CompatGui]) and what they give
 * on the right, the installed add-ons, the tabs, and the open tab: machines, parts, structure, the add-on catalog or a special view
 * (custom add-on, recipe override, threading helix, Create boiler, MCF modules, bacteria stats).
 * Everything is drawn with one Kit, so a click runs the part under the mouse and then [changed].
 * The whole dialog is drawn smaller when the window is small, so mouse positions are turned into dialog space first.
 */
class ClientDialogMachine(val parent: ClientGuiScreen) : ClientDialog.Modal {
    var node: CoreModelNode? = null
    var visible = OFF
    val kit = Kit()
    /** The mouse button of the click being handled: a right click steps back, removes, or opens the machine picker. */
    var button = 0
    /** What the wheel does over the part under the mouse; set while drawing. */
    var wheel: DoubleConsumer? = null

    @JvmField var selectedCategory: Category? = null
    val partsView = ClientDialogAddons.Parts(this)
    /** Listed once per machine, because looking up its tiers searches all of GregTech's machines. */
    val machinesView = Machines(this)
    val structureView = ClientDialogMachineViews.Structure(this)
    val activeAddonsView = ClientDialogAddons.ActiveAddons(this)
    val addonCatalogView = ClientDialogAddons.CatalogView(this)
    val customAddonBuilderView = ClientDialogAddons.CustomAddon(this)
    val threadingHelixView = ClientDialogMachineViews.HelixView(this)
    val mcfConfigView = ClientDialogMachineViews.Mcf(this)
    val recipeOverrideView = ClientDialogMachineViews.RecipeOverride(this)
    val categoryChips = ChipRow()
    /** The two rows of settings under the machine: tiers or controllers, then reflectors. */
    val headerChips = arrayOf(ChipRow(), ChipRow())
    var pressedRow: ChipRow? = null
    var pressedChip: Runnable? = null
    var dragged = 0.0
    var wasReady = OFF
    var seenScan = CoreCatalogAddon.Catalog.Scan.NONE
    var lastObservedCatalogVersion = -1L
    var deferredTooltip: List<Component>? = null
    var onCloseCallback: Runnable? = null
    /** The machine, and those sharing it, as they were when the pop-up opened: closing it is one undo step. */
    var before: Map<String, net.minecraft.nbt.CompoundTag> = mapOf()
    init { kit.scissor = ClientDialog.Clipper { g, x1, y1, x2, y2 -> enableScaledScissor(g, x1, y1, x2, y2) } }

    /** Full size, or less when the pop-up would not fit in the window. */
    val zoom get() = Math.min(1f, Math.min(parent.width / (DIALOG_WIDTH + 8f), parent.height / (DIALOG_HEIGHT + 8f)))

    /** Mouse position in the scaled dialog space, and the dialog rectangle. */
    data class Frame(val mX: Int, val mY: Int, val x: Int, val y: Int, val w: Int, val h: Int)

    /** Chips in a row that scrolls sideways. A chip is picked on release, so dragging does not pick one. */
    class ChipRow {
        /** problem chips can't run the recipe: they are faint, and red when picked. The tooltip may be null. */
        data class Chip(val label: String, val selected: Toggle, val problem: Toggle, val pick: Runnable, val tooltip: Supplier<List<Component>>?) {
            /** Set to draw the tier label instead of the text. */
            var tier: Voltage? = null
        }

        var scroll = 0.0
        var max = 0.0
        /** Scroll to the selected chip at the next draw. */
        var reveal = OFF
        fun scrollBy(by: Double) { scroll = clamp(scroll + by, 0.0, max) }

        /** Returns where the last chip ends. */
        fun draw(d: ClientDialogMachine, k: Kit, chips: List<Chip>, x: Int, y: Int, w: Int, h: Int, minW: Int, look: Kit.Look = Kit.Look.CHOICE): Int {
            val widths = chips.map { if (it.tier != null) ClientGui.TierLabel.WIDTH + 2 else Math.max(minW, font.width(it.label) + 12) }
            val total = widths.sum() + GAP * (widths.size - 1)
            val arrows = total > w
            val left = x + (if (arrows) 14 else 0)
            val areaW = w - (if (arrows) 28 else 0)
            max = Math.max(0, total - areaW).toDouble()
            if (reveal == ON) {
                var at = 0
                for (i in widths.indices) {
                    if (chips[i].selected == ON) scroll = clamp(at.toDouble(), (at + widths[i] - areaW).toDouble(), scroll)
                    at += widths[i] + GAP
                }
                reveal = OFF
            }
            scrollBy(0.0)
            if (arrows) {
                k.button("◀", x, y, 12, h, if (scroll > 0) Runnable { scrollBy(-areaW * 0.75) } else null)
                k.button("▶", x + w - 12, y, 12, h, if (scroll < max) Runnable { scrollBy(areaW * 0.75) } else null)
            }
            if (k.hover(x, y, w, h)) d.wheel = DoubleConsumer { delta -> scrollBy(-delta * 24) }
            d.enableScaledScissor(k.g, left, y, left + areaW, y + h)
            var cx = left - scroll.toInt()
            for ((i, c) in chips.withIndex()) {
                val from = Math.max(cx, left)
                val to = Math.min(cx + widths[i], left + areaW)
                if (to > from) {
                    val hov = k.hit(from, y, to - from, h) { d.press(this, c.pick) }
                    k.pickBox(cx, y, widths[i], h, c.selected, toggle(hov), look)
                    if (c.tier != null) {
                        ClientGui.TierLabel.draw(k.g, c.tier, cx + (widths[i] - ClientGui.TierLabel.WIDTH) / 2, y + (h - ClientGui.TierLabel.HEIGHT) / 2)
                    }
                    else k.textCenter(c.label, cx + widths[i] / 2, y + (h - 8) / 2, when {
                        c.selected == ON && c.problem == ON -> Theme.PROBLEM
                        c.selected == ON || hov -> Theme.TEXT
                        c.problem == ON -> Theme.FAINT
                        else -> Theme.MUTED
                    })
                    if (hov && c.tooltip != null) d.deferredTooltip = c.tooltip.get()
                }
                cx += widths[i] + GAP
            }
            k.g.disableScissor()
            return Math.min(cx, x + w)
        }

        companion object {
            /** A steam machine's 15 tiers just fit beside its results. */
            const val GAP = 1
        }
    }

    fun setSelectedCategory(category: Category?) {
        selectedCategory = category
        partsView.picker = null
        addonCatalogView.invalidateCache()
        categoryChips.reveal = ON
    }

    fun open(node: CoreModelNode, initialCategory: Category?, onCloseCallback: Runnable?) {
        this.onCloseCallback = onCloseCallback
        visible = ON
        selectedCategory = initialCategory ?: getDefaultCategoryForNode(node)
        pressedRow = null
        pressedChip = null
        lastObservedCatalogVersion = CoreCatalogAddon.Catalog.catalogVersion
        wasReady = toggle(CoreCatalogAddon.Catalog.isFastLoaded == ON && CoreCatalogCapabilities.isBaked)
        seenScan = CoreCatalogAddon.Catalog.scan
        rebind(node)
        rememberState()
    }

    fun rememberState() { before = node?.let { CoreHistory.SetNodes.save(parent.graph.sharedGroup(it) + it) } ?: mapOf() }

    /** One undo step for everything changed since the pop-up opened, or since the last step. */
    fun recordChanges() {
        val step = CoreHistory.SetNodes.since(parent.graph, before, null, "Machine settings")
        if (step.before != step.after) parent.recordCommand(step)
        rememberState()
    }

    fun rebind(node: CoreModelNode) {
        this.node = node
        partsView.picker = null
        machinesView.refresh(node)
        addonCatalogView.invalidateCache()
        keepTab(node)
        resetCombustionParallel(node)
        activeAddonsView.resetScroll()
        addonCatalogView.init()
        customAddonBuilderView.init()
        recipeOverrideView.init(node)
        categoryChips.reveal = ON
        for (row in headerChips) row.reveal = ON
        CompatStarTech.syncThreadingAddons(node)
    }

    /** Leaves a tab this machine does not have (any more) for its default one, else its first. */
    fun keepTab(node: CoreModelNode) {
        val tabs = addonCatalogView.categories(node)
        if (selectedCategory !in tabs) selectedCategory = getDefaultCategoryForNode(node)?.takeIf { it in tabs } ?: tabs.firstOrNull()
    }

    /** Combustion engines never run in parallel. */
    fun resetCombustionParallel(node: CoreModelNode) {
        if (!CompatGregtechCombustion.isCombustionEngine(node)) return
        node.parallel = 1
        node.customParallel = 0
    }

    override fun close() {
        syncCompoundIfApplicable()
        structureView.closeModel()
        visible = OFF
        onCloseCallback?.let {
            it.run()
            onCloseCallback = null
        }
        recordChanges()
        parent.rebuildWidgets()
    }

    override val isVisible get() = visible == ON

    /** Rebuilds the add-on lists once the catalog changes or finishes loading. */
    fun watchCatalog() {
        val ready = wasReady == OFF && CoreCatalogAddon.Catalog.isFastLoaded == ON && CoreCatalogCapabilities.isBaked
        if (CoreCatalogAddon.Catalog.catalogVersion != lastObservedCatalogVersion || ready
            || (seenScan != CoreCatalogAddon.Catalog.scan && CoreCatalogAddon.Catalog.scan == CoreCatalogAddon.Catalog.Scan.DONE)) {
            addonCatalogView.invalidateCache()
        }
        lastObservedCatalogVersion = CoreCatalogAddon.Catalog.catalogVersion
        if (ready) wasReady = ON
        seenScan = CoreCatalogAddon.Catalog.scan
    }

    override fun renderModal(context: ClientDialog.ModalContext) {
        val node = node
        if (visible == OFF || node == null) return
        val g = context.graphics
        val screenWidth = context.screenWidth
        val screenHeight = context.screenHeight
        deferredTooltip = null
        wheel = null
        watchCatalog()
        g.fill(0, 0, screenWidth, screenHeight, Theme.alpha(Theme.BAR, 150))
        val scale = zoom
        val cx = screenWidth / 2
        val cy = screenHeight / 2
        g.layer(600f) {
            g.pose().translate(cx.toFloat(), cy.toFloat(), 0f)
            g.pose().scale(scale, scale, 1.0f)
            g.pose().translate(-cx.toFloat(), -cy.toFloat(), 0f)
            val f = frame(context.mouseX.toDouble(), context.mouseY.toDouble())
            val x = f.x
            val y = f.y
            val w = f.w
            val innerX = x + 10
            val innerW = w - 20
            val covered = partsView.picker != null
            val k = kit.begin(g, if (covered) ClientDialog.OFF_SCREEN else f.mX, if (covered) ClientDialog.OFF_SCREEN else f.mY)
            k.panel(x, y, w, f.h)
            k.box(x, y, w, 23, Theme.BAR, Theme.LINE)
            drawTitleBar(k, f, node)
            val headerW = innerW - RESULT_W - 16
            drawMachine(k, node, innerX, y + 27, headerW)
            val header = CompatGui.Header(this@ClientDialogMachine, k, node, innerX, y + 27 + CompatGui.Header.ROW_H, headerW)
            with(CompatGui.getHandlerForNode(node)) { header.draw() }
            var top = y + 31 + Math.max(CompatGui.Header.ROW_H * (1 + header.rows), drawResult(k, node, innerX + innerW - RESULT_W, y + 28, RESULT_W))
            val boxed = partsView.shows(node)
            if (!boxed && node.addons.any { it.category != Category.REFLECTOR }) {
                activeAddonsView.drawChips(k, node, innerX, top, innerW)
                top += 24
            }
            top = drawTabs(k, node, x, top, w, addonCatalogView.categories(node), toggle(boxed)) + 6
            val body = Box(innerX, top, innerW, y + f.h - top - 8)
            // The lower body: a special view for some categories, else the add-on catalog.
            when {
                selectedCategory === Category.MACHINE -> machinesView.draw(k, node, body)
                selectedCategory === Category.CUSTOM -> customAddonBuilderView.draw(k, node, body)
                selectedCategory === Category.MANUAL_OVERRIDE -> recipeOverrideView.draw(k, body)
                selectedCategory === Category.STRUCTURE -> structureView.draw(k, node, body)
                selectedCategory === Category.THREADING -> threadingHelixView.draw(k, node, body)
                selectedCategory === Category.HEATER && CompatCreate.Properties.isCreateBoiler(node) -> CompatGui.Create.BoilerView.draw(k, node, body)
                selectedCategory === Category.MCF_MODULE && CompatGregtechCombustion.isModularCombustionFrame(node) -> mcfConfigView.draw(k, node, body)
                selectedCategory === Category.BACTERIA_STATS
                    && CompatStarTech.Reflection.isBacterialHarvester(node) -> ClientDialogMachineViews.Bacteria.draw(k, node, body)
                selectedCategory == null && boxed -> partsView.draw(k, node, body)
                else -> addonCatalogView.draw(k, node, body)
            }
            if (covered) {
                k.mouseX = f.mX
                k.mouseY = f.mY
                partsView.drawPicker(k, node, f)
            }
        }
        deferredTooltip?.takeIf { it.isNotEmpty() }?.let {
            g.layer(1000f) { ClientRenderTooltips.Board.renderComponentTooltip(g, it, context.mouseX, context.mouseY, screenWidth, screenHeight) }
        }
    }

    /** "+512 EU/t" made, "-120 EU/t" used, in the machine's own unit. */
    fun powerText(node: CoreModelNode, power: Double): String {
        val unit = when (node.energyType) {
            Energy.NONE -> return tr("energy_passive_stat")
            Energy.KINETIC_SU -> "SU"
            Energy.ELECTRIC_FE -> "FE/t"
            else -> "EU/t"
        }
        return fmt(if (power > 0) "+%,.0f %s" else "%,.0f %s", if (power == 0.0) 0.0 else power, unit)
    }

    /** The machine in use with its tags. A click goes to the list of machines. */
    fun drawMachine(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        val e = machinesView.current()
        val name = k.fit(e?.displayName ?: node.machineDisplayName, w - 26)
        val tags = k.fit(e?.let { (if (it.build == Build.MULTIBLOCK) listOf(tr("multiblock_badge")) else listOf()) + it.tags }.orEmpty().joinToString(" · "),
            w - 38 - font.width(name))
        val open = selectedCategory === Category.MACHINE
        if (k.hit(x - 4, y, 38 + font.width(name) + font.width(tags), 18, if (open) null else Runnable { setSelectedCategory(Category.MACHINE) })) {
            if (!open) Theme.hoverBox(k.g, x - 4, y, 38 + font.width(name) + font.width(tags), 18)
            deferredTooltip = e?.tooltip?.let { if (open) it else it.dropLast(1) + line(Theme.POWER, tr("config.pick_machine")) }
        }
        ClientDialogAddons.renderItem(k, e?.itemStack ?: ClientRenderCard.iconOf(node), x, y + 1)
        k.text(tags, k.text(name, x + 22, y + 5, Theme.TEXT) + 10, y + 5, Theme.MUTED)
    }

    /**
     * The tabs as plain words, left out when there is only one, and why the machine can't run on the right, over a line across the pop-up. Returns where that
     * line is.
     */
    fun drawTabs(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int, tabs: List<Category?>, boxed: Toggle): Int {
        val problems = if (node.role.isOperational(parent.graph)) listOf() else node.getOperationalWarnings(parent.graph).map { line(Theme.PROBLEM, it.string) }
        val lineY = if (tabs.size > 1 || problems.isNotEmpty()) y + 18 else y
        k.g.fill(x + 1, lineY, x + w - 1, lineY + 1, Theme.LINE)
        val end = if (tabs.size < 2) x + 4 else categoryChips.draw(this, k, tabs.map { cat ->
            ChipRow.Chip(text(cat?.translatableKey ?: ("gui.gregsheet.addon_cat." + if (boxed == ON) "parts" else "all")), toggle(selectedCategory === cat), OFF,
                { setSelectedCategory(cat) }, null)
        }, x + 4, y, w - 8, 18, 0, Kit.Look.TAB)
        val room = x + w - 10 - end - 16
        if (problems.isEmpty() || room < 60) return lineY
        val from = k.textRight(k.fit(problems[0].string, room), x + w - 10, y + 5, Theme.PROBLEM)
        if (k.hover(from, y, x + w - 10 - from, 18)) deferredTooltip = problems
        return lineY
    }

    /**
     * What the settings give, a line each: time, power, overclocks and parallel of one machine, and the power of all of them; the recipe's own numbers on
     * hover. Returns its height, which does not change with the settings.
     */
    fun drawResult(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int): Int {
        val steam = node.steamMode.isSteam
        val one = if (steam) -steamPerTick(node) else (if (node.isGenerator) 1.0 else -1.0) * Math.abs(node.role.singleMachinePower)
        val show = { amount: Double -> if (steam) tr("config.result_steam", fmt("%,.0f", -amount)) else powerText(node, amount) }
        val color = if (one > 0) Theme.POWER else Theme.TEXT
        val many = Math.abs(node.machineCount - 1.0) > EPS
        val h = RESULT_LINE * (if (many) 5 else 4)
        if (k.hover(x, y, w, h)) {
            deferredTooltip = listOf(line(Theme.TEXT, tr("config.result_title")),
                line(Theme.MUTED,
                    tr("config.result_recipe", fmt("%.2f s", node.baseDurationTicks / TICKS_PER_SECOND), fmt("%,.0f EU/t", node.baseEUt), node.recipeTier.name)),
                line(Theme.MUTED, parallelSummary(node)))
        }
        var rowY = y
        /** Returns where the value starts. */
        fun row(name: String, value: String, color: Int): Int {
            k.text(name, x, rowY + 2, Theme.MUTED)
            rowY += RESULT_LINE
            return k.textRight(k.fit(value, w - font.width(name) - 6), x + w, rowY + 2 - RESULT_LINE, color)
        }
        row(tr("config.result.time"), fmt("%.2f s", node.role.effectiveDurationSeconds), Theme.TEXT)
        val power = tr(if (steam) "config.row.steam" else "config.result.power")
        val left = row(power, show(one), color) - 4 - ClientGui.TierLabel.WIDTH
        if (!steam && node.isMultiblock && node.energyType == Energy.ELECTRIC_EU && left > x + font.width(power) + 4) {
            node.targetTier?.let { ClientGui.TierLabel.draw(k.g, it, left, rowY + 1 - RESULT_LINE) }
        }
        if (!steam && !node.isGenerator) {
            // GregTech decides how a machine overclocks and the node is set to match, so the mode shows only where it is not the usual one
            val special = node.overclockMode != Overclock.STANDARD
            if (special && k.hit(x - 4, rowY, w + 8, RESULT_LINE) {
                    node.overclockMode = node.overclockMode.let { Overclock.entries[(it.ordinal + 1) % Overclock.entries.size] }
                }) {
                Theme.hoverBox(k.g, x - 4, rowY, w + 8, RESULT_LINE)
                deferredTooltip = listOf(line(Theme.TEXT, node.overclockMode.displayName), line(Theme.MUTED, tr("config.overclock_tip")))
            }
            row(tr("config.result.overclocks"), "${node.overclockResult.overclocks}" + if (special) " · " + node.overclockMode.displayName.substringBefore(" (") else "",
                Theme.TEXT)
        }
        if (node.totalParallel > 1) row(tr("config.row.parallel"), "${node.totalParallel}x", Theme.TEXT)
        if (many) row(tr("config.result.all", Numbers.formatCount(node.machineCount)), show(one * node.machineCount), color)
        return h
    }

    /** The steam one machine burns, in mB a tick. */
    fun steamPerTick(node: CoreModelNode) = if (node.isMultiblock) CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.machineIcon, node.steamMode)
        else (if (node.baseEUt > 0) node.baseEUt else 4.0) * 2.0

    /** The recipe, then from the right: close, switch recipe, category preset. */
    fun drawTitleBar(k: Kit, f: Frame, node: CoreModelNode) {
        val x = f.x
        val y = f.y
        val closeX = x + f.w - 20
        k.closeBox(closeX + 1, y + 4, ::close)
        val switchX = closeX - 90
        k.button(tr("switch_recipe.button"), switchX, y + 3, 86, 16) {
            recordChanges()
            parent.dialogManager.openRecipeSwitchDialog(node)
        }
        val presetX = switchX - 82
        val catId = node.recipeCategoryId ?: node.machineIcon
        val hasPreset = catId != null && Presets.hasPreset(catId)
        if (k.button(tr(if (hasPreset) "config.preset.active" else "config.preset.set"), presetX, y + 3, 78, 16) {
                if (catId != null) handlePresetButtonClick(catId, node)
            }) {
            deferredTooltip = listOf(line(Theme.TEXT, tr(if (hasPreset) "config.preset.tooltip_active_title" else "config.preset.tooltip_set_title")),
                line(Theme.FAINT, tr("config.preset.category", catId.toString()))) + (if (hasPreset) listOf("tooltip_update", "tooltip_reapply", "tooltip_clear") else listOf("tooltip_set_desc", "tooltip_click_save")).map {
                line(Theme.MUTED, tr("config.preset.$it"))
            }
        }
        val left = ClientDialogAddons.drawRecipe(k, node, x + 10, y + 4, 3) { deferredTooltip = it } + 6
        // The name is "Machine (recipe)" or only the machine, which is right below
        val name = ChatFormatting.stripFormatting(node.name).orEmpty()
        val bracket = name.indexOf(" (")
        k.text(k.fit(when {
            bracket > 0 && name.endsWith(")") -> name.substring(bracket + 2, name.length - 1)
            name == ChatFormatting.stripFormatting(node.machineDisplayName) -> (if (node.isGenerator) node.inputs else node.outputs).firstOrNull()?.displayName ?: name
            else -> name
        }, presetX - left - 6), left, y + 7, Theme.TEXT)
    }

    /** The mouse in dialog space, and the dialog's box, which is the same size for every machine. */
    fun frame(mouseX: Double, mouseY: Double): Frame {
        val scale = zoom
        val cx = parent.width / 2
        val cy = parent.height / 2
        val w = Math.min(680, Math.max(DIALOG_WIDTH, parent.width - 24))
        val h = Math.min(480, Math.max(DIALOG_HEIGHT, parent.height - 24))
        return Frame(Math.round((mouseX - cx) / scale + cx).toInt(), Math.round((mouseY - cy) / scale + cy).toInt(), (parent.width - w) / 2,
            (parent.height - h) / 2, w, h)
    }

    /** Clips drawing to a box given in dialog space. */
    fun enableScaledScissor(graphics: GuiGraphics, x1: Int, y1: Int, x2: Int, y2: Int) {
        val scale = zoom
        val cx = parent.width / 2
        val cy = parent.height / 2
        ClientGui.Scissor.enableScissor(graphics, Math.max(0, Math.floor(((x1 - cx) * scale + cx).toDouble()).toInt()),
            Math.max(0, Math.floor(((y1 - cy) * scale + cy).toDouble()).toInt()),
            Math.min(parent.width, Math.ceil(((x2 - cx) * scale + cx).toDouble()).toInt()),
            Math.min(parent.height, Math.ceil(((y2 - cy) * scale + cy).toDouble()).toInt()))
    }

    /** Puts a text box in its place, draws it, and lets it take clicks and keys this frame. */
    fun place(box: EditBox, x: Int, y: Int, w: Int) { kit.input(box, x, y, w, box.height) }

    fun syncCompoundIfApplicable() { node?.let { if (it.isCompoundNode) parent.graph.syncCompoundParameters(it) } }

    /** Call after anything that may have changed the machine; clicks do it by themselves. */
    fun changed() {
        node?.markOverclockDirty()
        addonCatalogView.invalidateCache()
        node?.let { keepTab(it) }
        syncCompoundIfApplicable()
        parent.markSummaryDirty()
    }

    fun press(row: ChipRow, pick: Runnable) {
        pressedRow = row
        pressedChip = pick
        dragged = 0.0
    }

    override fun closesOnOutsideClick() = true

    /** Any mouse button reaches the parts drawn; their actions read [button]. False beside the pop-up, which closes it; an open part list closes first. */
    override fun mouseClicked(mouse: Mouse): Boolean {
        if (visible == OFF || node == null) return false
        this.button = mouse.button
        val f = frame(mouse.x, mouse.y)
        if (kit.click(Mouse(f.mX.toDouble(), f.mY.toDouble()))) {
            changed()
            return true
        }
        return ClientDialog.inside(f.mX.toDouble(), f.mY.toDouble(), f.x, f.y, f.w, f.h)
    }

    /** The wheel does what the part under the mouse set; elsewhere it scrolls the list there. */
    override fun mouseScrolled(mouse: Mouse): Boolean {
        val f = frame(mouse.x, mouse.y)
        wheel?.accept(mouse.scroll) ?: kit.scroll(mouse.at(f.mX.toDouble(), f.mY.toDouble()))
        return true
    }

    override fun keyPressed(key: Key): Boolean {
        if (key.isEscape && partsView.picker != null) { partsView.picker = null }
        else if (key.isEscape) { close() }
        else kit.focused()?.keyPressed(key)
        return true
    }

    override fun charTyped(char: Char) = kit.focused()?.charTyped(char) == true

    override fun mouseDragged(mouse: Mouse): Boolean {
        if (kit.drag(frame(mouse.x, mouse.y).mY.toDouble()) || structureView.drag(mouse)) return true
        val row = pressedRow
        if (row != null && row.max > 0) {
            val by = mouse.dragX / zoom
            dragged += Math.abs(by)
            row.scrollBy(-by)
            if (dragged > 2) pressedChip = null
        }
        return true
    }

    override fun mouseReleased(mouse: Mouse): Boolean {
        if (kit.release()) return true
        structureView.held = OFF
        val pick = pressedChip
        pressedRow = null
        pressedChip = null
        if (pick != null) {
            pick.run()
            changed()
        }
        return true
    }

    /** Click saves the preset for this recipe type, Shift/Alt-click applies it, right-click clears it. */
    fun handlePresetButtonClick(catId: ResourceLocation, node: CoreModelNode) {
        val hasPreset = Presets.hasPreset(catId)
        val catDisplayName = catId.path
        if (button == 1) {
            if (!hasPreset) return
            Presets.removePreset(catId)
            CoreStorage.saveForCurrentContext()
            ClientGuiWidgets.Notice.show(line(Theme.TEXT, text("message.gregsheet.preset_cleared", catDisplayName)))
            return
        }
        if ((Screen.hasAltDown() || Screen.hasShiftDown()) && hasPreset) {
            Presets.getPreset(catId)?.applyTo(node)
            resetCombustionParallel(node)
            ClientGuiWidgets.Notice.show(line(Theme.POWER, text("message.gregsheet.preset_reapplied", catDisplayName)))
        }
        else {
            Presets.setPreset(Presets.Preset.fromNode(node))
            CoreStorage.saveForCurrentContext()
            ClientGuiWidgets.Notice.show(line(Theme.POWER, text("message.gregsheet.preset_saved", catDisplayName)))
        }
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
    }

    /** The Machine tab: every machine that can run the recipe, with its tags. A click switches to it and keeps the pop-up open. */
    class Machines(val dialog: ClientDialogMachine) {
        /** A machine row, with its tags ("Coil", "Batch") and tooltip worked out once when the list is built. */
        data class MachineEntry(val id: ResourceLocation, val itemStack: ItemStack, val displayName: String, val build: Build, val isSteam: Toggle,
            val tier: Voltage?, val isCurrent: Toggle, val tags: List<String>, val tooltip: List<Component>) {
            /** The same single block at each of its tiers, on steam first; empty for a machine with only one. */
            var choices: List<MachineEntry> = listOf()
        }

        val entries = ArrayList<MachineEntry>()
        val scroll = ClientDialog.Scroll()
        /** The machine in use. */
        fun current() = entries.firstOrNull { it.isCurrent == ON }

        fun refresh(node: CoreModelNode) {
            entries.clear()
            val wsSet = LinkedHashSet<ResourceLocation>(CoreModelNodeLogic.Workstations.getMultiblockWorkstations(node))
            val multiblockOnly = CoreModelNodeLogic.Workstations.isMultiblockOnly(node)
            node.availableWorkstations.filterTo(wsSet) { !multiblockOnly || CoreCatalogMultiblocks.isMultiblock(it) }
            val currentIcon = node.machineIcon
            if (currentIcon != null && (!multiblockOnly || CoreCatalogMultiblocks.isMultiblock(currentIcon))) { wsSet.add(currentIcon) }
            // The recipe viewer names only some tiers of a machine
            wsSet.addAll(findTierMachines(node).values)
            wsSet.removeIf { ws ->
                ws != currentIcon && !node.isGenerator && !CoreCatalogMultiblocks.isMultiblock(ws) && extractTier(ws).let { it != null && it < node.recipeTier }
            }
            // Miners name the Macerator's recipes because they grind what they dig up, but nothing can be put into them
            if (CompatGregtechPower.isMaceratorNode(node)) wsSet.removeIf { it != currentIcon && hasWord(lower(it.path), "miner") }
            // GregTech's steam machines only run recipes up to LV
            if (node.recipeTier > Voltage.LV) wsSet.removeIf { it != currentIcon && (steamLabel(it) != null || CoreCatalogMultiblocks.isSteamMultiblock(it)) }
            val isLiveRegistry = !ForgeRegistries.ITEMS.isEmpty
            for (ws in wsSet) {
                if (multiblockOnly && !CoreCatalogMultiblocks.isMultiblock(ws)) continue
                val stack = stackOf(ws)
                // In the live game, skip IDs with no registered item or block (unmapped placeholders)
                if (isLiveRegistry && stack.isEmpty) continue
                entries.add(entry(ws, stack, if (!stack.isEmpty) stack.hoverName.string else CoreModelNodeLogic.Workstations.formatId(ws), currentIcon))
            }
            // Fallback when nothing resolved (e.g. empty registries): list the raw IDs
            if (entries.isEmpty()) { for (ws in wsSet) entries.add(entry(ws, ItemStack.EMPTY, CoreModelNodeLogic.Workstations.formatId(ws), currentIcon)) }
            entries.sortWith(compareBy<MachineEntry>({ it.build == Build.SINGLEBLOCK }, { it.isSteam == OFF },
                { it.tier?.ordinal ?: -1 }).thenBy(String.CASE_INSENSITIVE_ORDER) { it.displayName }.thenBy { it.id.toString() })
            groupTiers(node)
        }

        /** One row for a single block that comes in several tiers or on steam, showing the one in use, else the one at the machine's tier. */
        fun groupTiers(node: CoreModelNode) {
            for (group in entries.filter { it.build == Build.SINGLEBLOCK && (it.tier != null || steamLabel(it.id) != null) }.groupBy { singleKey(it.id) }.values) {
                if (group.size < 2) continue
                val shown = group.firstOrNull { it.isCurrent == ON } ?: group.firstOrNull { it.tier == node.targetTier } ?: group.firstOrNull { it.tier != null } ?: group[0]
                val at = entries.indexOf(group[0])
                entries.removeAll(group.toSet())
                entries.add(at,
                    shown.copy(displayName = plainName(group), tags = listOf()).also { it.choices = group.sortedBy { e -> e.tier?.ordinal ?: if (steamLabel(e.id) == "LP") -2 else -1 } })
            }
        }

        fun draw(k: Kit, node: CoreModelNode, b: Box) {
            val x = b.x - 6
            val w = b.width + 6
            k.area(scroll, x, b.y, w + ClientDialog.Scroll.BAR_W, b.height, ROW_HEIGHT) { top ->
                var rowY = top
                for ((key, group) in entries.groupBy { if (it.build == Build.MULTIBLOCK) "config.multiblocks" else "config.single_blocks" }) {
                    k.heading(tr(key), x + 6, rowY + 3, group.size)
                    rowY += 16
                    for (e in group) {
                        drawRow(k, node, e, x, rowY, w)
                        rowY += ROW_HEIGHT
                    }
                    rowY += 6
                }
                rowY
            }
        }

        /** Icon, name, tags, and the tier at the right end; a single block that comes in several tiers has them all there to click, the one in use in the header. */
        fun drawRow(k: Kit, node: CoreModelNode, e: MachineEntry, x: Int, y: Int, w: Int) {
            if (k.row(x, y, w, ROW_HEIGHT, e.isCurrent) { select(node, e) }) dialog.deferredTooltip = e.tooltip
            if (ClientTutorial.isMachineSelectorRowGlowing(e.id)) {
                k.box(x, y, w, ROW_HEIGHT, ClientTutorial.getGlowBgColor(Theme.CARD), ClientTutorial.getGlowBorderColor(Theme.SELECTED))
            }
            if (!e.itemStack.isEmpty) k.g.renderItem(e.itemStack, x + 6, y + 2)
            var right = x + w - 6
            if (e.isCurrent == ON || e.choices.isEmpty()) {
                if (e.tier != null) { ClientGui.TierLabel.draw(k.g, e.tier, right - ClientGui.TierLabel.WIDTH, y + 5) }
                else k.textRight(steamLabel(e.id).orEmpty(), right, y + 6, Theme.MUTED)
                right = k.textRight(e.tags.joinToString(" · "), right - ClientGui.TierLabel.WIDTH - 8, y + 6, Theme.MUTED)
            }
            else for (c in e.choices.asReversed()) {
                val cw = if (c.tier != null) ClientGui.TierLabel.WIDTH + 2 else font.width(steamLabel(c.id).orEmpty()) + 4
                right -= cw
                val over = k.hit(right, y + 3, cw, 14) { select(node, c) }
                if (over) {
                    k.g.renderOutline(right, y + 3, cw, 14, Theme.HOVER_LINE)
                    dialog.deferredTooltip = c.tooltip
                }
                if (c.tier != null) { ClientGui.TierLabel.draw(k.g, c.tier, right + 1, y + 5) }
                else k.text(steamLabel(c.id).orEmpty(), right + 2, y + 6, if (over) Theme.TEXT else Theme.MUTED)
                right--
            }
            k.text(k.fit(e.displayName, right - x - 34), x + 28, y + 6, Theme.TEXT)
        }

        /** Switching is an undo step of its own, after what was changed before it. */
        fun select(node: CoreModelNode, selected: MachineEntry) {
            dialog.recordChanges()
            node.setThreadingActive(toggle(CoreCatalogMultiblocks.isThreadingMultiblock(selected.id)))
            dialog.parent.actionHandler.switchMachineWorkstation(node, selected.id, selected.displayName)
        }

        companion object {
            const val ROW_HEIGHT = 20
            fun extractTier(ws: ResourceLocation) = Voltage.entries.firstOrNull { hasWord(lower(ws.path), lower(it.name)) }

            /** LP or HP for a GregTech steam single block, else null. */
            fun steamLabel(ws: ResourceLocation) = if (CoreCatalogMultiblocks.isMultiblock(ws)) null
                else lower(ws.path).let { when { it.startsWith("lp_steam_") -> "LP"; it.startsWith("hp_steam_") -> "HP"; else -> null } }
            /** The words that are in every tier's name: "Macerator" for Basic Macerator and Advanced Macerator II. */
            fun plainName(group: List<MachineEntry>) = group.map { it.displayName.split(" ") }.let { names -> names[0].filter { word -> names.all { word in it } } }
                .joinToString(" ").ifEmpty { CoreCatalogParts.Structures.formatMachineName(singleKey(group[0].id)) }

            /** What all tiers of one single block have in common: "macerator" for hv_macerator and lp_steam_macerator. */
            fun singleKey(ws: ResourceLocation) = lower(ws.path).removePrefix("lp_steam_").removePrefix("hp_steam_").split("_")
                .filter { w -> Voltage.entries.none { lower(it.name) == w } }.joinToString("_")

            fun entry(ws: ResourceLocation, stack: ItemStack, coloredName: String, currentIcon: ResourceLocation?): MachineEntry {
                val name = ChatFormatting.stripFormatting(coloredName).orEmpty().trim()
                val multi = CoreCatalogMultiblocks.isMultiblock(ws)
                val steam = CoreCatalogMultiblocks.isSteamMultiblock(ws)
                val current = ws == currentIcon
                val helix = CoreCatalogMultiblocks.getMaxHelixCount(ws)
                val parallel = CoreCatalogMultiblocks.getDefaultParallel(ws)
                val tier = (if (multi) Viewer.activeAdapter.buildTier(ws) else null) ?: extractTier(ws)
                val b = ArrayList<String>()
                val t = arrayListOf<Component>(line(Theme.TEXT, name), line(Theme.FAINT, ws.toString()))
                if (steam) b.add(tr("steam_badge"))
                if (multi) t.add(line(Theme.MUTED, tr("tooltip.multiblock_structure")))
                if (multi && tier != null) t.add(line(Theme.MUTED, tr("tooltip.build_tier", tier.name)))
                tag(b, t, toggle(CoreCatalogMultiblocks.isCoilMultiblock(ws)), tr("coil_badge"), tr("tooltip.requires_heating_coil"))
                tag(b, t, toggle(CoreCatalogMultiblocks.supportsThroughputBoosting(ws)), tr("throughput_boosting_badge"),
                    tr("tooltip.supports_throughput_boosting"))
                tag(b, t, toggle(CoreCatalogMultiblocks.supportsBulkProcessing(ws)), tr("bulk_processing_badge"), tr("tooltip.supports_bulk_processing"))
                tag(b, t, toggle(CoreCatalogMultiblocks.supportsBatchMode(ws, null)), tr("batch_mode_badge"), tr("tooltip.supports_batch_mode"))
                tag(b, t, toggle(helix > 0), tr("helix_badge", helix), tr("tooltip.supports_threading_helix", helix))
                tag(b, t, toggle(CoreCatalogMultiblocks.supportsTurbineRotor(ws, null)), tr("rotor_badge"), tr("tooltip.supports_turbine_rotor"))
                tag(b, t, toggle(CoreCatalogMultiblocks.supportsLaserHatch(ws, null)), tr("laser_hatch_badge"), tr("tooltip.supports_laser_hatch"))
                tag(b, t, toggle(CoreCatalogMultiblocks.supportsParallelHatch(ws, null, null)), tr("parallel_hatch_badge"),
                    tr("tooltip.supports_parallel_hatch"))
                tag(b, t, toggle(parallel > 1), tr("parallel_badge", parallel), tr("tooltip.default_parallel", parallel))
                if (current) { t.add(line(Theme.POWER, tr("tooltip.currently_selected_machine"))) }
                return MachineEntry(ws, stack, name, if (multi) Build.MULTIBLOCK else Build.SINGLEBLOCK, toggle(steam), tier, toggle(current), b, t)
            }

            /** A tag after the name, with what it means as a tooltip line. */
            fun tag(tags: MutableList<String>, tooltip: MutableList<Component>, applies: Toggle, label: String, meaning: String) {
                if (applies == OFF) return
                tags.add(label)
                tooltip.add(line(Theme.MUTED, meaning))
            }
        }
    }

    companion object {
        const val DIALOG_WIDTH = 500
        const val DIALOG_HEIGHT = 295
        /** Width of the result block on the right of the header. */
        const val RESULT_W = 160
        const val RESULT_LINE = 12
        /** One tooltip or message line in a Theme colour. */
        fun line(color: Int, text: String): MutableComponent = Component.literal(text).withStyle { it.withColor(color) }

        /** "4x parallel (default 1x)", or the base parallel when only add-ons raise it. */
        fun parallelSummary(node: CoreModelNode): String {
            val byDefault = node.adapter.getDefaultParallel(node)
            val base = byDefault <= 1 && node.totalParallel > 1
            return tr(if (base) "config.parallel_base" else "config.parallel_default", node.totalParallel, if (base) node.parallel else Math.max(1, byDefault))
        }

        /** The node's machine as a single block at each tier that exists and can run the recipe. */
        fun findTierMachines(node: CoreModelNode): Map<Voltage, ResourceLocation> {
            if (CoreModelNodeLogic.Workstations.isMultiblockOnly(node)) return mapOf()
            return Voltage.entries.filter { node.isGenerator || it >= node.recipeTier }
                .mapNotNull { t -> CompatGregtechMachines.Workstations.electricMachineForTier(node, t)?.takeIf { !stackOf(it).isEmpty }?.let { t to it } }
                .toMap()
        }

        fun getDefaultCategoryForNode(node: CoreModelNode): Category? = when {
            node.properties.get(CoreModelProps.IS_GENERIC_UNSUPPORTED) == true -> Category.MANUAL_OVERRIDE
            CompatCreate.Properties.isCreateBoiler(node) -> Category.HEATER
            CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock -> Category.ROTOR
            CompatGregtechCombustion.isModularCombustionFrame(node) -> Category.MCF_MODULE
            CompatStarTech.Reflection.isBacterialHarvester(node) -> Category.BACTERIA_STATS
            CoreCatalogAddon.isCombustionMachine(node) && node.isMultiblock -> Category.MULTIBLOCK_TRAIT
            else -> null
        }

        /** What an add-on does, in a few letters. The mods' own badges come with colour codes, which are dropped. */
        fun addonBadge(node: CoreModelNode, addon: CoreCatalogAddon): String {
            val badge = node.adapter.formatAddonBadge(node, addon)
            if (badge.isNotEmpty()) return ChatFormatting.stripFormatting(badge).orEmpty()
            val parts = ArrayList<String>()
            if (addon.parallelMultiplier > 1) parts.add(tr("addon.badge.parallel", addon.parallelMultiplier))
            if (addon.durationMultiplier != 1.0) parts.add(tr("addon.badge.time", Numbers.formatMultiplier(addon.durationMultiplier)))
            if (addon.eutMultiplier != 1.0) parts.add(tr("addon.badge.power", Numbers.formatMultiplier(addon.eutMultiplier)))
            return if (parts.isEmpty()) tr("addon.subtitle.default") else parts.joinToString(" ")
        }


        fun addDebugInfo(tooltip: MutableList<Component>, addon: CoreCatalogAddon) {
            if (!CoreStorage.isShowDebugInfo) return
            tooltip.add(line(Theme.FAINT, "ID: " + addon.id))
            if (addon.itemIcon != null) tooltip.add(line(Theme.FAINT, "Icon: " + addon.itemIcon))
            tooltip.add(line(Theme.FAINT, "Category: " + addon.category.name()))
            if (!blank(addon.discoverySource)) tooltip.add(line(Theme.FAINT, "Found by: " + addon.discoverySource))
            val sample = addon.renderItemStack
            if (!blank(sample) && sample.hasTag()) tooltip.add(line(Theme.FAINT, "NBT: " + sample.tag))
        }
    }
}
