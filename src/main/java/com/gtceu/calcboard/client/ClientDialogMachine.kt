package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Safety.clickSound
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.hasWord
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.stackOf
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.function.DoubleConsumer
import java.util.function.Supplier
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import net.minecraftforge.registries.ForgeRegistries
import org.lwjgl.glfw.GLFW
/**
 * Machine settings dialog. Top to bottom: title bar buttons, the machine's own header controls (from [CompatGui]),
 * the installed add-ons tray, the category chips, and a lower body that shows the add-on catalog or a special view
 * (custom add-on, recipe override, threading helix, Create boiler, MCF modules, bacteria stats).
 * Everything is drawn with one Kit, so a click runs the part under the mouse and then [changed].
 * The whole dialog is drawn scaled by the font scale, so mouse positions are turned into dialog space first.
 */
class ClientDialogMachine(val parent: ClientGuiScreen) : ClientDialog.Modal {
    var node: CoreModelNode? = null
    var visible = Toggle.OFF
    val kit = Kit()
    /** The mouse button of the click being handled: a right click steps back, removes, or opens the machine picker. */
    var button = 0
    /** What the wheel does over the part under the mouse; set while drawing. */
    var wheel: DoubleConsumer? = null
    /** The text boxes drawn last frame: only these take clicks and keys. */
    val boxes = ArrayList<EditBox>()
    @JvmField var selectedCategory: Category? = null
    val partsView = ClientDialogAddons.Parts(this)
    /** The machine as a single block, by tier; looked up once per machine, because a miss searches all of GregTech's machines. */
    var tierMachines: Map<CoreModelTypes.Voltage, ResourceLocation> = mapOf()
    val structureView = ClientDialogMachineViews.Structure(this)
    val activeAddonsView = ClientDialogAddons.ActiveAddons(this)
    val addonCatalogView = ClientDialogAddons.CatalogView(this)
    val customAddonBuilderView = ClientDialogAddons.CustomAddon(this)
    val threadingHelixView = ClientDialogMachineViews.ThreadingHelix(this)
    val mcfConfigView = ClientDialogMachineViews.Mcf(this)
    val recipeOverrideView = ClientDialogMachineViews.RecipeOverride(this)
    val categoryChips = ChipRow()
    /** Two rows for the machine's header: controllers, then coils, reflectors or heating fluids. */
    val headerChips = arrayOf(ChipRow(), ChipRow())
    var pressedRow: ChipRow? = null
    var pressedChip: Runnable? = null
    var dragged = 0.0
    var wasReady = Toggle.OFF
    var seenScan = CoreCatalogAddon.Catalog.Scan.NONE
    var lastObservedCatalogVersion = -1L
    var deferredTooltip: List<Component>? = null
    var onCloseCallback: Runnable? = null
    /** The machine, and those sharing it, as they were when the pop-up opened: closing it is one undo step. */
    var before: Map<String, net.minecraft.nbt.CompoundTag> = mapOf()
    init { kit.scissor = ClientDialog.Clipper { g, x1, y1, x2, y2 -> enableScaledScissor(g, x1, y1, x2, y2) } }

    /** Dialog zoom; each step's name is in the lang files under font_scale. */
    enum class FontScale(val scale: Float) {
        MINI(0.75f), COMPACT(0.85f), NORMAL(1.0f), LARGE(1.15f), HUGE(1.30f);
        fun label() = fmt("%.2fx", scale)
        fun key() = "gui.gtcalcboard.font_scale.${lower(name)}"
        fun step(by: Int) = entries[(ordinal + by + entries.size) % entries.size]
    }

    /** The font scale, or less when the pop-up would not fit in the window. */
    val zoom get() = Math.min(currentFontScale.scale, Math.min(parent.width / (DIALOG_WIDTH + 8f), parent.height / (DIALOG_HEIGHT + 8f)))

    /** Mouse position in the scaled dialog space, and the dialog rectangle. */
    data class Frame(val mX: Int, val mY: Int, val x: Int, val y: Int, val w: Int, val h: Int)

    /** Chips in a row that scrolls sideways. A chip is picked on release, so dragging does not pick one. */
    class ChipRow {
        /** problem chips are red: they can't run the recipe. The tooltip may be null. */
        data class Chip(val label: String, val selected: Toggle, val problem: Toggle, val pick: Runnable, val tooltip: Supplier<List<Component>>?) {
            /** Set to draw the tier label instead of the text. */
            var tier: CoreModelTypes.Voltage? = null
        }

        var scroll = 0.0
        var max = 0.0
        /** Scroll to the selected chip at the next draw. */
        var reveal = Toggle.OFF
        fun scrollBy(by: Double) { scroll = clamp(scroll + by, 0.0, max) }

        fun draw(d: ClientDialogMachine, k: Kit, chips: List<Chip>, x: Int, y: Int, w: Int, h: Int, minW: Int) {
            val widths = chips.map { Math.max(minW, (it.tier?.let { t -> ClientGui.TierLabel.width(t) } ?: k.font.width(it.label)) + 12) }
            val total = widths.sum() + 4 * (widths.size - 1)
            val arrows = total > w
            val left = x + (if (arrows) 14 else 0)
            val areaW = w - (if (arrows) 28 else 0)
            max = Math.max(0, total - areaW).toDouble()
            if (reveal == Toggle.ON) {
                var at = 0
                for (i in widths.indices) {
                    if (chips[i].selected == Toggle.ON) scroll = clamp(at.toDouble(), (at + widths[i] - areaW).toDouble(), scroll)
                    at += widths[i] + 4
                }
                reveal = Toggle.OFF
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
                    if (c.tier != null) { ClientDialogDetails.Sections.tierChip(k.g, k.font, c.tier, cx, y, widths[i], h, c.selected, if (hov) Toggle.ON else Toggle.OFF, Toggle.OFF) }
                    else if (c.problem == Toggle.ON) {
                        k.box(cx, y, widths[i], h, if (hov) Theme.CARD_LINE else Theme.CARD, if (c.selected == Toggle.ON) Theme.SELECTED else Theme.PROBLEM)
                        k.textCenter(c.label, cx + widths[i] / 2, y + (h - 8) / 2, Theme.PROBLEM)
                    }
                    else { k.tab(c.label, cx, y, widths[i], h, c.selected, null) }
                    if (hov && c.tooltip != null) d.deferredTooltip = c.tooltip.get()
                }
                cx += widths[i] + 4
            }
            k.g.disableScissor()
        }
    }

    fun setSelectedCategory(category: Category?) {
        selectedCategory = category
        partsView.picker = null
        addonCatalogView.invalidateCache()
        categoryChips.reveal = Toggle.ON
    }

    fun open(node: CoreModelNode, initialCategory: Category?, onCloseCallback: Runnable?) {
        this.onCloseCallback = onCloseCallback
        visible = Toggle.ON
        selectedCategory = initialCategory ?: getDefaultCategoryForNode(node)
        pressedRow = null
        pressedChip = null
        lastObservedCatalogVersion = CoreCatalogAddon.Catalog.catalogVersion
        wasReady = if (CoreCatalogAddon.Catalog.isFastLoaded == Toggle.ON && CoreCatalogCapabilities.isBaked) Toggle.ON else Toggle.OFF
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

    fun rebind(node: CoreModelNode?) {
        this.node = node
        partsView.picker = null
        if (node == null) return
        tierMachines = findTierMachines(node)
        addonCatalogView.invalidateCache()
        keepTab(node)
        resetCombustionParallel(node)
        activeAddonsView.resetScroll()
        addonCatalogView.init()
        customAddonBuilderView.init()
        recipeOverrideView.init(node)
        categoryChips.reveal = Toggle.ON
        for (row in headerChips) row.reveal = Toggle.ON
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
        visible = Toggle.OFF
        onCloseCallback?.let {
            it.run()
            onCloseCallback = null
        }
        recordChanges()
        parent.markSummaryDirty()
        parent.rebuildWidgets()
    }

    override val isVisible get() = visible == Toggle.ON

    /** Rebuilds the add-on lists once the catalog changes or finishes loading. */
    fun watchCatalog() {
        val ready = wasReady == Toggle.OFF && CoreCatalogAddon.Catalog.isFastLoaded == Toggle.ON && CoreCatalogCapabilities.isBaked
        if (CoreCatalogAddon.Catalog.catalogVersion != lastObservedCatalogVersion || ready || (seenScan != CoreCatalogAddon.Catalog.scan && CoreCatalogAddon.Catalog.scan == CoreCatalogAddon.Catalog.Scan.DONE)) addonCatalogView.invalidateCache()
        lastObservedCatalogVersion = CoreCatalogAddon.Catalog.catalogVersion
        if (ready) wasReady = Toggle.ON
        seenScan = CoreCatalogAddon.Catalog.scan
    }

    override fun renderModal(context: ClientDialog.ModalContext) {
        val node = node
        if (visible == Toggle.OFF || node == null) return
        val g = context.graphics
        val screenWidth = context.screenWidth
        val screenHeight = context.screenHeight
        deferredTooltip = null
        wheel = null
        boxes.clear()
        watchCatalog()
        g.fill(0, 0, screenWidth, screenHeight, Theme.alpha(Theme.BAR, 150))
        val scale = zoom
        val cx = screenWidth / 2
        val cy = screenHeight / 2
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 600f)
        g.pose().translate(cx.toFloat(), cy.toFloat(), 0f)
        g.pose().scale(scale, scale, 1.0f)
        g.pose().translate(-cx.toFloat(), -cy.toFloat(), 0f)
        val f = frame(context.mouseX.toDouble(), context.mouseY.toDouble(), screenWidth, screenHeight)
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
        k.box(x + 6, y + 26, w - 12, 40, Theme.CARD, Theme.LINE)
        CompatGui.getHandlerForNode(node).drawHeader(this, k, node, innerX, y + 26, innerW - RESULT_W - 8)
        k.g.fill(innerX + innerW - RESULT_W - 4, y + 30, innerX + innerW - RESULT_W - 3, y + 62, Theme.LINE)
        drawResult(k, node, innerX + innerW - RESULT_W, y + 28, RESULT_W)
        var top = y + 70
        val boxed = partsView.shows(node)
        if (!boxed && node.addons.any { it.category !in ClientDialogAddons.ROW_CATEGORIES }) {
            k.panel(x + 6, top, w - 12, 26)
            activeAddonsView.draw(k, node, innerX, top, innerW)
            top += 30
        }
        val tabs = addonCatalogView.categories(node)
        if (tabs.isNotEmpty()) k.box(x + 6, top, w - 12, 20, Theme.CARD, Theme.LINE)
        if (tabs.isNotEmpty()) categoryChips.draw(this, k, tabs.map { cat -> ChipRow.Chip(text(if (cat != null) cat.translatableKey else if (boxed) "gui.gtcalcboard.addon_cat.parts" else "gui.gtcalcboard.addon_cat.all"), if (selectedCategory === cat) Toggle.ON else Toggle.OFF, Toggle.OFF, { setSelectedCategory(cat) }, null) }, innerX, top + 2, innerW, 16, 0)
        if (tabs.isNotEmpty()) top += 24
        k.box(x + 6, top, w - 12, f.h - (top - y) - 6, Theme.SLOT, Theme.LINE)
        val bodyY = top + 4
        val bodyH = f.h - (top - y) - 14
        // The lower body: a special view for some categories, else the add-on catalog.
        when {
            tabs.isEmpty() -> k.textCenter(text(if (node.hasMultiblockOption()) "gui.gtcalcboard.config.nothing_to_build_multi" else "gui.gtcalcboard.config.nothing_to_build"), innerX + innerW / 2, bodyY + 20, Theme.FAINT)
            selectedCategory === Category.CUSTOM -> customAddonBuilderView.draw(k, node, innerX, bodyY, innerW)
            selectedCategory === Category.MANUAL_OVERRIDE -> recipeOverrideView.draw(k, innerX, bodyY, innerW, bodyH)
            selectedCategory === Category.STRUCTURE -> structureView.draw(k, node, innerX, bodyY, innerW, bodyH)
            selectedCategory === Category.THREADING -> threadingHelixView.draw(k, node, innerX, bodyY, innerW, bodyH)
            selectedCategory === Category.HEATER && CompatCreate.Properties.isCreateBoiler(node) -> CompatGui.Create.BoilerView.draw(k, node, innerX, bodyY, innerW)
            selectedCategory === Category.MCF_MODULE && CompatGregtechCombustion.isModularCombustionFrame(node) -> mcfConfigView.draw(k, node, innerX, bodyY, innerW, bodyH)
            selectedCategory === Category.BACTERIA_STATS && CompatStarTech.Reflection.isBacterialHarvester(node) -> ClientDialogMachineViews.Bacteria.draw(k, node, innerX, bodyY, innerW, bodyH)
            selectedCategory == null && boxed -> partsView.draw(k, node, innerX, bodyY, innerW, bodyH)
            else -> addonCatalogView.draw(k, node, innerX, bodyY, innerW, bodyH)
        }
        if (covered) {
            k.mouseX = f.mX
            k.mouseY = f.mY
            partsView.drawPicker(k, node, f)
        }
        g.pose().popPose()
        deferredTooltip?.takeIf { it.isNotEmpty() }?.let {
            g.pose().pushPose()
            g.pose().translate(0f, 0f, 1000f)
            ClientRenderTooltips.Board.renderComponentTooltip(g, k.font, it, context.mouseX, context.mouseY, screenWidth, screenHeight)
            g.pose().popPose()
        }
    }

    /** What the settings give: tier, overclocks and parallel, then time and power for one machine, then for all of them; the recipe's own numbers on hover. */
    fun drawResult(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        val oc = node.overclockResult
        val steam = node.steamMode.isSteam
        val tier = node.targetTier.takeIf { !steam && node.energyType == CoreModelTypes.Energy.ELECTRIC_EU }
        val tx = if (steam) k.text(node.steamMode.displayName, x, y + 2, Theme.TEXT) + 4 else if (tier == null) x else x + ClientGui.TierLabel.draw(k.g, tier, x, y + 1) + 4
        var end = k.text(if (steam) "${node.totalParallel}x" else text("gui.gtcalcboard.config.result_line", oc.overclocks, node.totalParallel), tx, y + 2, Theme.MUTED)
        val power = (if (node.isGenerator) 1.0 else -1.0) * Math.abs(node.role.singleMachinePower)
        val perMachine = if (steam) -steamPerTick(node) else power
        val show = { amount: Double -> if (steam) text("gui.gtcalcboard.config.result_steam", fmt("%,.0f", amount)) else ClientDialogDetails.Sections.formatPower(node, amount) }
        val time = k.text(fmt("%.2f s", node.role.effectiveDurationSeconds), x, y + 13, Theme.TEXT)
        k.text(k.fit(show(perMachine), x + w - time - 6), time + 6, y + 13, ClientDialogDetails.Sections.powerColor(perMachine))
        if (Math.abs(node.machineCount - 1.0) > CoreUtil.Numbers.EPS) k.text(k.fit(text("gui.gtcalcboard.config.result_total", ClientGuiEditors.Count.formatCount(node.machineCount), show(perMachine * node.machineCount)), w), x, y + 24, Theme.MUTED)
        if (k.hover(x, y, w, 34)) deferredTooltip = listOf(line(Theme.TEXT, text("gui.gtcalcboard.config.result_title")), line(Theme.MUTED, text("gui.gtcalcboard.config.result_recipe", fmt("%.2f s", node.baseDurationTicks / CoreUtil.Numbers.TICKS_PER_SECOND), fmt("%,.0f EU/t", node.baseEUt), node.recipeTier.name)), line(Theme.MUTED, text("gui.gtcalcboard.config.result_overclocks", oc.overclocks)), line(Theme.MUTED, parallelSummary(node)))
        // GregTech decides how a machine overclocks and the node is set to match, so the mode shows only where it is not the usual one
        if (steam || node.isGenerator || node.overclockMode == CoreModelTypes.Overclock.STANDARD) return
        val label = node.overclockMode.displayName.substringBefore(" (")
        end += 5
        val hov = k.hit(end - 2, y, k.font.width(label) + 4, 12) { node.overclockMode = node.overclockMode.let { CoreModelTypes.Overclock.entries[(it.ordinal + 1) % CoreModelTypes.Overclock.entries.size] } }
        k.text(label, end, y + 2, if (hov) Theme.TEXT else Theme.SELECTED)
        if (hov) deferredTooltip = listOf(line(Theme.TEXT, node.overclockMode.displayName), line(Theme.MUTED, text("gui.gtcalcboard.config.overclock_tip")))
    }

    /** The steam one machine burns, in mB a tick. */
    fun steamPerTick(node: CoreModelNode) = if (node.isMultiblock) CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.machineIcon, node.steamMode) else (if (node.baseEUt > 0) node.baseEUt else 4.0) * 2.0

    /** Machine name, then from the right: close, font scale, switch recipe, category preset. */
    fun drawTitleBar(k: Kit, f: Frame, node: CoreModelNode) {
        val x = f.x
        val y = f.y
        val closeX = x + f.w - 20
        k.closeBox(closeX + 1, y + 4, ::close)
        val fontX = closeX - 48
        if (k.button("Aa " + currentFontScale.label(), fontX, y + 4, 44, 14) { currentFontScale = currentFontScale.step(if (button == 1) -1 else 1) }) { deferredTooltip = listOf(line(Theme.TEXT, text("gui.gtcalcboard.config.font_scale", text(currentFontScale.key()))), line(Theme.MUTED, text("gui.gtcalcboard.config.font_scale.tooltip"))) }
        val switchX = fontX - 84
        k.button(text("gui.gtcalcboard.switch_recipe.button"), switchX, y + 3, 80, 16) {
            recordChanges()
            parent.dialogManager.openRecipeSwitchDialog(node)
        }
        val presetX = switchX - 70
        val catId = node.recipeCategoryId ?: node.machineIcon
        val hasPreset = catId != null && CoreModelTypes.Presets.hasPreset(catId)
        if (k.tab(text(if (hasPreset) "gui.gtcalcboard.config.preset.active" else "gui.gtcalcboard.config.preset.set"), presetX, y + 3, 66, 16, if (hasPreset) Toggle.ON else Toggle.OFF) { if (catId != null) handlePresetButtonClick(catId, node) }) { deferredTooltip = listOf(line(Theme.TEXT, text(if (hasPreset) "gui.gtcalcboard.config.preset.tooltip_active_title" else "gui.gtcalcboard.config.preset.tooltip_set_title")), line(Theme.FAINT, text("gui.gtcalcboard.config.preset.category", catId.toString()))) + (if (hasPreset) listOf("tooltip_update", "tooltip_reapply", "tooltip_clear") else listOf("tooltip_set_desc", "tooltip_click_save")).map { line(Theme.MUTED, text("gui.gtcalcboard.config.preset.$it")) } }
        val left = ClientDialogAddons.drawRecipe(k, node, x + 6, y + 4, 3) { deferredTooltip = it } + 6
        val titleW = presetX - left - 6
        // "Machine (recipe)" reads "recipe [Machine]" here: the Machine row below shows the machine
        val name = node.name.orEmpty()
        val bracket = name.indexOf(" (")
        if (bracket <= 0 || !name.endsWith(")")) { k.text(ClientDialogAddons.ellipsize(k.font, name, titleW), left, y + 7, Theme.TEXT) }
        else {
            val end = k.text(ClientDialogAddons.ellipsize(k.font, name.substring(bracket + 2, name.length - 1), titleW - 40), left, y + 7, Theme.TEXT)
            k.text(ClientDialogAddons.ellipsize(k.font, "[" + name.substring(0, bracket) + "]", left + titleW - end - 6), end + 6, y + 7, Theme.MUTED)
        }
        if (k.hover(left, y + 4, titleW, 16)) {
            val tt = arrayListOf<Component>(line(Theme.TEXT, text("gui.gtcalcboard.config_dialog_title", node.name)))
            val graph = parent.graph
            if (!node.role.isOperational(graph)) {
                tt.add(line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.node_warning.inactive")))
                for (warning in node.getOperationalWarnings(graph)) tt.add(line(Theme.PROBLEM, warning.string))
            }
            deferredTooltip = tt
        }
    }

    /** The mouse in dialog space, and the dialog's box, which is the same size for every machine. */
    fun frame(mouseX: Double, mouseY: Double, screenWidth: Int, screenHeight: Int): Frame {
        val scale = zoom
        val cx = screenWidth / 2
        val cy = screenHeight / 2
        val w = Math.min(680, Math.max(DIALOG_WIDTH, screenWidth - 24))
        val h = Math.min(480, Math.max(DIALOG_HEIGHT, screenHeight - 24))
        return Frame(Math.round((mouseX - cx) / scale + cx).toInt(), Math.round((mouseY - cy) / scale + cy).toInt(), (screenWidth - w) / 2, (screenHeight - h) / 2, w, h)
    }

    /** Clips drawing to a box given in dialog space. */
    fun enableScaledScissor(graphics: GuiGraphics, x1: Int, y1: Int, x2: Int, y2: Int) {
        val scale = zoom
        val cx = parent.width / 2
        val cy = parent.height / 2
        ClientGui.Scissor.enableScissor(graphics, Math.max(0, Math.floor(((x1 - cx) * scale + cx).toDouble()).toInt()), Math.max(0, Math.floor(((y1 - cy) * scale + cy).toDouble()).toInt()), Math.min(parent.width, Math.ceil(((x2 - cx) * scale + cx).toDouble()).toInt()), Math.min(parent.height, Math.ceil(((y2 - cy) * scale + cy).toDouble()).toInt()))
    }

    /** Puts a text box in its place, draws it, and lets it take clicks and keys this frame. */
    fun place(box: EditBox, x: Int, y: Int, w: Int) {
        ClientGuiDock.field(kit.g, box, x, y, w, box.height, kit.mouseX, kit.mouseY, 0f)
        boxes.add(box)
    }

    fun focusedBox() = boxes.firstOrNull { it.isFocused }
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

    /** Any mouse button reaches the parts drawn; their actions read [button]. */
    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int, screenWidth: Int, screenHeight: Int): Boolean {
        if (visible == Toggle.OFF || node == null) return false
        this.button = button
        val f = frame(mouseX, mouseY, screenWidth, screenHeight)
        for (box in boxes) box.setFocused(box.mouseClicked(f.mX.toDouble(), f.mY.toDouble(), button))
        if (kit.click(f.mX.toDouble(), f.mY.toDouble())) changed()
        return true
    }

    fun toggleMultiblock(node: CoreModelNode) {
        val nextMb = !node.isMultiblock
        node.setMultiblock(if (nextMb) Build.MULTIBLOCK else Build.SINGLEBLOCK)
        val adapter = CoreMods.getAdapterForNode(node)
        if (nextMb) {
            if (node.steamMode.isSteam) node.steamMode = CoreModelTypes.SteamMode.NONE
            adapter.getPreferredMultiblockWorkstation(node, node.availableWorkstations)?.let { node.machineIcon = it }
            val defPar = adapter.getDefaultParallel(node)
            if (defPar > 1 && node.parallel <= 1) node.parallel = defPar
        }
        else { (adapter.getWorkstationForTier(node, node.targetTier) ?: node.singleblockWorkstation)?.let { node.machineIcon = it } }
        CoreModelNodeLogic.HardwareSync.purgeIncompatibleAddons(node)
        CoreModelNodeLogic.HardwareSync.clampParallel(node)
        rebind(node)
    }

    /** The wheel does what the part under the mouse set; elsewhere it scrolls the list there. */
    override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
        val f = frame(mouseX, mouseY, parent.width, parent.height)
        wheel?.accept(delta) ?: kit.scroll(f.mX.toDouble(), f.mY.toDouble(), delta)
        return true
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && partsView.picker != null) { partsView.picker = null }
        else if (keyCode == GLFW.GLFW_KEY_ESCAPE) { close() }
        else focusedBox()?.keyPressed(keyCode, scanCode, modifiers)
        return true
    }

    override fun charTyped(codePoint: Char, modifiers: Int) = focusedBox()?.charTyped(codePoint, modifiers) == true

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double, screenWidth: Int, screenHeight: Int): Boolean {
        if (kit.drag(frame(mouseX, mouseY, screenWidth, screenHeight).mY.toDouble())) return true
        val row = pressedRow
        if (row != null && row.max > 0) {
            val by = dragX / zoom
            dragged += Math.abs(by)
            row.scrollBy(-by)
            if (dragged > 2) pressedChip = null
        }
        return true
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (kit.release()) return true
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
        val hasPreset = CoreModelTypes.Presets.hasPreset(catId)
        val catDisplayName = catId.path
        if (button == 1) {
            if (!hasPreset) return
            CoreModelTypes.Presets.removePreset(catId)
            CoreStorage.saveForCurrentContext()
            ClientGuiWidgets.Notice.show(line(Theme.TEXT, text("message.gtcalcboard.preset_cleared", catDisplayName)))
            return
        }
        if ((Screen.hasAltDown() || Screen.hasShiftDown()) && hasPreset) {
            CoreModelTypes.Presets.getPreset(catId)?.applyTo(node)
            resetCombustionParallel(node)
            ClientGuiWidgets.Notice.show(line(Theme.POWER, text("message.gtcalcboard.preset_reapplied", catDisplayName)))
        }
        else {
            CoreModelTypes.Presets.setPreset(CoreModelTypes.Presets.Preset.fromNode(node))
            CoreStorage.saveForCurrentContext()
            ClientGuiWidgets.Notice.show(line(Theme.POWER, text("message.gtcalcboard.preset_saved", catDisplayName)))
        }
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
    }

    /** Dialog for switching the machine (or multiblock controller) of a node. Machine presets are applied on selection. */
    class Picker(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 540, 280) {
        /** A machine row, with its tags and tooltip worked out once when the list is built. */
        data class MachineEntry(val id: ResourceLocation, val itemStack: ItemStack, val displayName: String, val build: Build, val isSteam: Toggle, val tier: CoreModelTypes.Voltage?, val isCurrent: Toggle, val badges: List<MachineBadge>, val tooltip: List<Component>) {
            /** The same single block at each of its tiers, on steam first; empty for a machine with only one. */
            var choices: List<MachineEntry> = listOf()
        }

        /** A tag after a machine's name. A tier tag is drawn as the tier label instead of text. */
        data class MachineBadge(val text: String, val color: Int, val tier: CoreModelTypes.Voltage? = null) {
            fun width() = if (tier != null) ClientGui.TierLabel.width(tier) else Minecraft.getInstance().font.width(text) + 6
        }

        lateinit var node: CoreModelNode
        val searchBox = EditBox(Minecraft.getInstance().font, 0, 0, SEARCH_W, 14, Component.translatable("gui.gtcalcboard.search.placeholder"))
        val allEntries = ArrayList<MachineEntry>()
        val filteredEntries = ArrayList<MachineEntry>()
        val scroll = ClientDialog.Scroll()

        init {
            searchBox.setHint(Component.translatable("gui.gtcalcboard.search.placeholder"))
            searchBox.setMaxLength(30)
            searchBox.setResponder { s ->
                scroll.toTop()
                updateFilteredList(lower(s.trim()))
            }
        }

        fun open(node: CoreModelNode) {
            this.node = node
            visible = Toggle.ON
            searchBox.value = ""
            searchBox.setFocused(false)
            scroll.toTop()
            populateEntries()
            updateFilteredList("")
        }

        override fun close() {
            super.close()
            searchBox.setFocused(false)
        }

        override fun closesOnOutsideClick() = true

        fun populateEntries() {
            allEntries.clear()
            val wsSet = LinkedHashSet<ResourceLocation>(CoreModelNodeLogic.Workstations.getMultiblockWorkstations(node))
            val multiblockOnly = CoreModelNodeLogic.Workstations.isMultiblockOnly(node)
            node.availableWorkstations.filterTo(wsSet) { !multiblockOnly || CoreCatalogMultiblocks.isMultiblock(it) }
            val currentIcon = node.machineIcon
            if (currentIcon != null && (!multiblockOnly || CoreCatalogMultiblocks.isMultiblock(currentIcon))) { wsSet.add(currentIcon) }
            // The recipe viewer names only some tiers of a machine
            wsSet.addAll(findTierMachines(node).values)
            wsSet.removeIf { ws -> ws != currentIcon && !node.isGenerator && !CoreCatalogMultiblocks.isMultiblock(ws) && extractTier(ws).let { it != null && it < node.recipeTier } }
            // GregTech's steam machines only run recipes up to LV
            if (node.recipeTier > CoreModelTypes.Voltage.LV) wsSet.removeIf { it != currentIcon && (steamLabel(it) != null || CoreCatalogMultiblocks.isSteamMultiblock(it)) }
            val isLiveRegistry = !ForgeRegistries.ITEMS.isEmpty
            for (ws in wsSet) {
                if (multiblockOnly && !CoreCatalogMultiblocks.isMultiblock(ws)) continue
                val stack = stackOf(ws)
                // In the live game, skip IDs with no registered item or block (unmapped placeholders)
                if (isLiveRegistry && stack.isEmpty) continue
                allEntries.add(entry(ws, stack, if (!stack.isEmpty) stack.hoverName.string else CoreModelNodeLogic.Workstations.formatId(ws), currentIcon))
            }
            // Fallback when nothing resolved (e.g. empty registries): list the raw IDs
            if (allEntries.isEmpty()) { for (ws in wsSet) allEntries.add(entry(ws, ItemStack.EMPTY, CoreModelNodeLogic.Workstations.formatId(ws), currentIcon)) }
            allEntries.sortWith(compareBy<MachineEntry>({ it.build == Build.SINGLEBLOCK }, { it.isSteam == Toggle.OFF }, { it.tier?.ordinal ?: -1 }).thenBy(String.CASE_INSENSITIVE_ORDER) { it.displayName }.thenBy { it.id.toString() })
            groupTiers()
        }

        /** One row for a single block that comes in several tiers or on steam, showing the one in use, else the one at the machine's tier. */
        fun groupTiers() {
            for ((key, group) in allEntries.filter { it.build == Build.SINGLEBLOCK && (it.tier != null || steamLabel(it.id) != null) }.groupBy { singleKey(it.id) }) {
                if (group.size < 2) continue
                val shown = group.firstOrNull { it.isCurrent == Toggle.ON } ?: group.firstOrNull { it.tier == node.targetTier } ?: group.firstOrNull { it.tier != null } ?: group[0]
                val at = allEntries.indexOf(group[0])
                allEntries.removeAll(group.toSet())
                allEntries.add(at, shown.copy(displayName = CoreCatalogParts.Structures.formatMachineName(key), badges = listOf()).also { it.choices = group.sortedBy { e -> e.tier?.ordinal ?: if (steamLabel(e.id) == "LP") -2 else -1 } })
            }
        }

        fun updateFilteredList(query: String) {
            filteredEntries.clear()
            allEntries.filterTo(filteredEntries) { e -> query.isEmpty() || (e.choices + e).any { lower(it.displayName).contains(query) || lower(it.id.path).contains(query) } }
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, text("gui.gtcalcboard.machine_selector.title"))
            ClientDialogAddons.drawRecipe(k, node, x + 12, y + 23, 8) { k.tooltip = it }
            ClientGuiDock.field(k.g, searchBox, x + w - 10 - SEARCH_W, y + 24, SEARCH_W, searchBox.height, k.mouseX, k.mouseY, 0f)
            k.list(scroll, filteredEntries, x + 10, y + LIST_Y, w - 20, h - LIST_Y - 10, ROW_HEIGHT) { e, _, rx, ry, rw ->
                val hov = k.row(rx, ry, rw, ROW_HEIGHT, e.isCurrent) { select(e) }
                if (hov) k.tooltip = e.tooltip
                if (ClientTutorial.isMachineSelectorRowGlowing(e.id)) k.box(rx, ry, rw, ROW_HEIGHT, ClientTutorial.getGlowBgColor(Theme.CARD), ClientTutorial.getGlowBorderColor(Theme.SELECTED))
                // The tier comes first, and its room stays empty without one
                if (e.tier != null) { ClientGui.TierLabel.draw(k.g, e.tier, rx + 6, ry + 7) }
                else { steamLabel(e.id)?.let { k.text(it, rx + 9, ry + 8, Theme.MUTED) } }
                val nameX = rx + ClientDialogAddons.TIER_W + 24
                if (!e.itemStack.isEmpty) k.g.renderItem(e.itemStack, nameX - 20, ry + 4)
                var badgeRight = rx + rw - 4
                for (b in e.badges.asReversed()) {
                    if (b.tier != null) continue
                    badgeRight -= b.width() + 3
                    k.box(badgeRight, ry + 5, b.width(), 14, Theme.CARD, Theme.CARD_LINE)
                    k.text(b.text, badgeRight + 3, ry + 8, b.color)
                }
                for (c in e.choices.asReversed()) {
                    val cw = (c.tier?.let { ClientGui.TierLabel.width(it) } ?: k.font.width(steamLabel(c.id).orEmpty())) + 4
                    badgeRight -= cw
                    val over = k.hit(badgeRight, ry + 5, cw, 14) { select(c) }
                    if (over || c.isCurrent == Toggle.ON) k.g.renderOutline(badgeRight, ry + 5, cw, 14, if (c.isCurrent == Toggle.ON) Theme.SELECTED else Theme.HOVER_LINE)
                    if (c.tier != null) { ClientGui.TierLabel.draw(k.g, c.tier, badgeRight + 2, ry + 7) }
                    else { k.text(steamLabel(c.id).orEmpty(), badgeRight + 2, ry + 8, if (over) Theme.TEXT else Theme.MUTED) }
                    if (over) k.tooltip = c.tooltip
                    badgeRight--
                }
                k.text(k.fit(e.displayName, badgeRight - nameX - 6), nameX, ry + 8, if (e.isCurrent == Toggle.ON) Theme.POWER else if (hov) Theme.TEXT else Theme.MUTED)
            }
        }

        fun select(selected: MachineEntry) {
            parent.actionHandler.switchMachineWorkstation(node, selected.id, selected.displayName)
            close()
        }

        override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (visible == Toggle.OFF) return false
            val inSearch = searchBox.isMouseOver(mouseX, mouseY)
            if (inSearch || button == 0) searchBox.setFocused(inSearch)
            return (inSearch && searchBox.mouseClicked(mouseX, mouseY, button)) || super.mouseClicked(mouseX, mouseY, button)
        }

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (visible == Toggle.OFF) return false
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close()
                return true
            }
            if (!searchBox.isFocused) return false
            if (keyCode == GLFW.GLFW_KEY_ENTER && filteredEntries.isNotEmpty()) {
                clickSound(1.1f)
                select(filteredEntries[0])
                return true
            }
            return searchBox.keyPressed(keyCode, scanCode, modifiers)
        }

        override fun charTyped(codePoint: Char, modifiers: Int) = visible == Toggle.ON && searchBox.isFocused && searchBox.charTyped(codePoint, modifiers)
        override val focusedWidget: GuiEventListener? get() = if (searchBox.isFocused) searchBox else null
        override fun tick() { searchBox.tick() }

        companion object {
            const val ROW_HEIGHT = 24
            const val SEARCH_W = 140
            const val LIST_Y = 44
            fun extractTier(ws: ResourceLocation) = CoreModelTypes.Voltage.entries.firstOrNull { hasWord(lower(ws.path), lower(it.name)) }

            /** LP or HP for a GregTech steam single block, else null. */
            fun steamLabel(ws: ResourceLocation) = if (CoreCatalogMultiblocks.isMultiblock(ws)) null else lower(ws.path).let { if (it.startsWith("lp_steam_")) "LP" else if (it.startsWith("hp_steam_")) "HP" else null }
            /** What all tiers of one single block have in common: "macerator" for hv_macerator and lp_steam_macerator. */
            fun singleKey(ws: ResourceLocation) = lower(ws.path).removePrefix("lp_steam_").removePrefix("hp_steam_").split("_").filter { w -> CoreModelTypes.Voltage.entries.none { lower(it.name) == w } }.joinToString("_")

            fun entry(ws: ResourceLocation, stack: ItemStack, coloredName: String, currentIcon: ResourceLocation?): MachineEntry {
                val name = ChatFormatting.stripFormatting(coloredName).orEmpty()
                val multi = CoreCatalogMultiblocks.isMultiblock(ws)
                val steam = CoreCatalogMultiblocks.isSteamMultiblock(ws)
                val current = ws == currentIcon
                val helix = CoreCatalogMultiblocks.getMaxHelixCount(ws)
                val parallel = CoreCatalogMultiblocks.getDefaultParallel(ws)
                val tier = extractTier(ws)
                val b = ArrayList<MachineBadge>()
                val t = arrayListOf<Component>(line(Theme.TEXT, name), line(Theme.FAINT, ws.toString()))
                if (multi) b.add(MachineBadge(text("gui.gtcalcboard.multiblock_badge"), Theme.MODULE))
                else if (steam) b.add(MachineBadge(text("gui.gtcalcboard.steam_badge"), Theme.MUTED))
                else if (tier != null) b.add(MachineBadge(tier.name, 0, tier))
                if (multi) t.add(line(Theme.MUTED, text("gui.gtcalcboard.tooltip.multiblock_structure")))
                tag(b, t, if (CoreCatalogMultiblocks.isCoilMultiblock(ws)) Toggle.ON else Toggle.OFF, text("gui.gtcalcboard.coil_badge"), text("gui.gtcalcboard.tooltip.requires_heating_coil"))
                tag(b, t, if (CoreCatalogMultiblocks.supportsThroughputBoosting(ws)) Toggle.ON else Toggle.OFF, text("gui.gtcalcboard.throughput_boosting_badge"), text("gui.gtcalcboard.tooltip.supports_throughput_boosting"))
                tag(b, t, if (CoreCatalogMultiblocks.supportsBulkProcessing(ws)) Toggle.ON else Toggle.OFF, text("gui.gtcalcboard.bulk_processing_badge"), text("gui.gtcalcboard.tooltip.supports_bulk_processing"))
                tag(b, t, if (CoreCatalogMultiblocks.supportsBatchMode(ws, null)) Toggle.ON else Toggle.OFF, text("gui.gtcalcboard.batch_mode_badge"), text("gui.gtcalcboard.tooltip.supports_batch_mode"))
                tag(b, t, if (helix > 0) Toggle.ON else Toggle.OFF, text("gui.gtcalcboard.helix_badge", helix), text("gui.gtcalcboard.tooltip.supports_threading_helix", helix))
                tag(b, t, if (CoreCatalogMultiblocks.supportsTurbineRotor(ws, null)) Toggle.ON else Toggle.OFF, text("gui.gtcalcboard.rotor_badge"), text("gui.gtcalcboard.tooltip.supports_turbine_rotor"))
                tag(b, t, if (CoreCatalogMultiblocks.supportsLaserHatch(ws, null)) Toggle.ON else Toggle.OFF, text("gui.gtcalcboard.laser_hatch_badge"), text("gui.gtcalcboard.tooltip.supports_laser_hatch"))
                tag(b, t, if (CoreCatalogMultiblocks.supportsParallelHatch(ws, null, null)) Toggle.ON else Toggle.OFF, text("gui.gtcalcboard.parallel_hatch_badge"), text("gui.gtcalcboard.tooltip.supports_parallel_hatch"))
                tag(b, t, if (parallel > 1) Toggle.ON else Toggle.OFF, text("gui.gtcalcboard.parallel_badge", parallel), text("gui.gtcalcboard.tooltip.default_parallel", parallel))
                t.add(if (current) line(Theme.POWER, text("gui.gtcalcboard.tooltip.currently_selected_machine")) else line(Theme.MUTED, text("gui.gtcalcboard.tooltip.apply_machine_preset")))
                return MachineEntry(ws, stack, name, if (multi) Build.MULTIBLOCK else Build.SINGLEBLOCK, if (steam) Toggle.ON else Toggle.OFF, tier, if (current) Toggle.ON else Toggle.OFF, b, t)
            }

            /** A tag after the name, with what it means as a tooltip line. */
            fun tag(badges: MutableList<MachineBadge>, tooltip: MutableList<Component>, applies: Toggle, label: String, meaning: String) {
                if (applies == Toggle.OFF) return
                badges.add(MachineBadge(label, Theme.MUTED))
                tooltip.add(line(Theme.MUTED, meaning))
            }
        }
    }

    companion object {
        const val DIALOG_WIDTH = 500
        const val DIALOG_HEIGHT = 295
        /** Width of the result block on the right of the header. */
        const val RESULT_W = 156
        var currentFontScale = FontScale.NORMAL
        /** One tooltip or message line in a Theme colour. */
        fun line(color: Int, text: String): MutableComponent = Component.literal(text).withStyle { it.withColor(color) }

        /** "4x parallel (default 1x)", or the base parallel when only add-ons raise it. */
        fun parallelSummary(node: CoreModelNode): String {
            val byDefault = CoreMods.getAdapterForNode(node).getDefaultParallel(node)
            val base = byDefault <= 1 && node.totalParallel > 1
            return text(if (base) "gui.gtcalcboard.config.parallel_base" else "gui.gtcalcboard.config.parallel_default", node.totalParallel, if (base) node.parallel else Math.max(1, byDefault))
        }

        /** The node's machine as a single block at each tier that exists and can run the recipe. */
        fun findTierMachines(node: CoreModelNode): Map<CoreModelTypes.Voltage, ResourceLocation> {
            if (CoreModelNodeLogic.Workstations.isMultiblockOnly(node)) return mapOf()
            return CoreModelTypes.Voltage.entries.filter { node.isGenerator || it >= node.recipeTier }.mapNotNull { t -> CompatGregtechMachines.Workstations.electricMachineForTier(node, t)?.takeIf { !stackOf(it).isEmpty }?.let { t to it } }.toMap()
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
            val badge = CoreMods.getAdapterForNode(node).formatAddonBadge(node, addon)
            if (badge.isNotEmpty()) return ChatFormatting.stripFormatting(badge).orEmpty()
            val parts = ArrayList<String>()
            if (addon.parallelMultiplier > 1) parts.add(text("gui.gtcalcboard.addon.badge.parallel", addon.parallelMultiplier))
            if (addon.durationMultiplier != 1.0) parts.add(text("gui.gtcalcboard.addon.badge.time", CoreUtil.Numbers.formatMultiplier(addon.durationMultiplier)))
            if (addon.eutMultiplier != 1.0) parts.add(text("gui.gtcalcboard.addon.badge.power", CoreUtil.Numbers.formatMultiplier(addon.eutMultiplier)))
            return if (parts.isEmpty()) text("gui.gtcalcboard.addon.subtitle.default") else parts.joinToString(" ")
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
