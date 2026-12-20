package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Companion.tr
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientDialogDetails.Sections.field
import com.gtceu.calcboard.client.ClientDialogDetails.Sections.panelHeader
import com.gtceu.calcboard.client.ClientDialogDetails.Sections.statRow
import com.gtceu.calcboard.client.ClientDialogDetails.Sections.tierGrid
import com.gtceu.calcboard.client.ClientDialogDetails.Sections.wideButton
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelTypes.SteamMode
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.stackOf
import com.gtceu.calcboard.core.CoreUtil.text
import net.minecraft.client.gui.*
import net.minecraft.network.chat.Component
object ClientDialogDetails {
    val PW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH
    val CONTENT_W = PW - 16

    interface Section {
        fun bind(targetWidget: ClientGuiCard?)
        fun render(graphics: GuiGraphics, font: Font, px: Int, py: Int, ph: Int, mouseX: Int, mouseY: Int)
        fun mouseClicked(px: Int, py: Int, mouseX: Double, mouseY: Double, button: Int): Boolean
        val contentHeight: Int
        val pendingTooltip: Component?
    }

    /** Grey caption with a box below it holding one coloured line. */
    fun labeledValue(k: Kit, x: Int, y: Int, caption: String, value: String, color: Int) {
        k.text(caption, x, y, Theme.MUTED)
        field(k, x, y + 12, CONTENT_W, 20, null)
        k.text(k.font.plainSubstrByWidth(value, CONTENT_W - 8), x + 5, y + 18, color)
    }

    /** A Details section with its own Kit; a left click runs the part under the mouse. */
    abstract class Base(val screen: ClientGuiScreen) : Section {
        val kit = Kit()
        var targetWidget: ClientGuiCard? = null
        override var pendingTooltip: Component? = null
        override fun bind(targetWidget: ClientGuiCard?) { this.targetWidget = targetWidget }
        override val contentHeight get() = 240
        override fun render(graphics: GuiGraphics, font: Font, px: Int, py: Int, ph: Int, mouseX: Int, mouseY: Int) { pendingTooltip = draw(kit.begin(graphics, mouseX, mouseY), px, py) }
        override fun mouseClicked(px: Int, py: Int, mouseX: Double, mouseY: Double, button: Int) = button == 0 && kit.click(mouseX, mouseY)
        /** Draws the section and its click actions; returns the tooltip of the hovered part, or null. */
        abstract fun draw(k: Kit, px: Int, py: Int): Component?
        /** The bound node, or null when nothing is bound. */
        fun node() = targetWidget?.node
    }

    /** A machine: see ClientDialogDetails.Sections.MachineParts. */
    class Machine(screen: ClientGuiScreen) : Sections.MachineParts(screen)

    class Junction(screen: ClientGuiScreen) : Base(screen) {
        override fun draw(k: Kit, px: Int, py: Int): Component? {
            val node = node() ?: return null
            val boundStack = node.junctionIngredient
            panelHeader(k, px, py, PW, boundStack?.displayName ?: tr("inspector.junction_title"), if (boundStack == null) null else Runnable { ClientRender.Ingredients.render(k.g, boundStack, px + 4, py + 3) })
            val x = px + 8
            var y = py + 28
            val isFluid = if (boundStack != null && boundStack.isFluid) Toggle.ON else Toggle.OFF
            val mode = node.supplyMode
            var supply = text(mode.translationKey)
            val supplyCol = when (mode) {
                Supply.INFINITE -> Theme.INPUT
                Supply.FIXED_RATE -> {
                    supply += " (+" + ClientGuiFormat.formatRate(node.externalSupplyRate, boundStack) + ")"
                    Theme.SELECTED
                }
                Supply.FIXED_DRAIN -> {
                    supply += " (-" + ClientGuiFormat.formatRate(node.externalDrainRate, boundStack) + ")"
                    Theme.OUTPUT
                }
                Supply.VOID_SINK -> Theme.PROBLEM
                else -> Theme.TEXT
            }
            labeledValue(k, x, y, tr("inspector.supply_mode"), supply, supplyCol)
            y += 36
            val buffering = if (node.isJunctionBuffer) Toggle.ON else Toggle.OFF
            val buffer = if (buffering == Toggle.ON) tr("junction.mode_buffer") + " (" + ClientGuiFormat.formatBatchAmount(node.junctionBufferSize, isFluid) + ")" else tr("junction.mode_passthrough")
            labeledValue(k, x, y, tr("inspector.buffer_mode"), buffer, if (buffering == Toggle.ON) Theme.INPUT else Theme.MUTED)
            y += 36
            drawBatch(k, x, y, node, isFluid)
            y += 40
            wideButton(k, x, y, CONTENT_W, 36, tr("inspector.configure_junction_btn"), tr("inspector.configure_junction_sub"), "»") { screen.dialogManager.openJunctionSupplyDialog(node) }
            y += 44
            field(k, x, y, CONTENT_W, 48, null)
            val graph = screen.graph
            val inRate = CoreSolverSummary.Eta.calculateNetInflowRate(graph, node, 0)
            val outRate = CoreSolverSummary.Eta.calculateNetOutflowRate(graph, node)
            val netRate = inRate - outRate
            statRow(k, x, y + 6, CONTENT_W, tr("inspector.inflow_rate"), "+" + ClientGuiFormat.formatRate(inRate, boundStack), Theme.POWER)
            statRow(k, x, y + 20, CONTENT_W, tr("inspector.outflow_rate"), "-" + ClientGuiFormat.formatRate(outRate, boundStack), Theme.OUTPUT)
            statRow(k, x, y + 34, CONTENT_W, tr("inspector.net_rate"), (if (netRate >= 0) "+" else "") + ClientGuiFormat.formatRate(netRate, boundStack), if (Math.abs(netRate) < EPS) Theme.MUTED else if (netRate > 0) Theme.INPUT else Theme.PROBLEM)
            return null
        }

        fun drawBatch(k: Kit, x: Int, y: Int, node: CoreModelNode, isFluid: Toggle) {
            k.text(tr("inspector.target_batch"), x, y, Theme.MUTED)
            field(k, x, y + 12, CONTENT_W, 24) { targetWidget?.targetBatchEditor?.startEditing() }
            val targetAmount = node.targetBatchAmount
            if (targetAmount <= 0.0) {
                k.text(tr("inspector.no_target_batch"), x + 6, y + 20, Theme.FAINT)
                return
            }
            k.text(ClientGuiFormat.formatBatchAmount(targetAmount, isFluid), x + 6, y + 20, Theme.SELECTED)
            val graph = screen.graph
            // Source junctions show when the stock runs out, others when the target is reached.
            val source = ClientRenderCard.isInputSourceJunction(graph, node)
            val badge = if (source) "DT: " + ClientGuiFormat.formatETA(CoreSolverSummary.Eta.calculateDepletionTime(graph, node, targetAmount, CoreSolverSummary.Eta.calculateNetOutflowRate(graph, node))) else "ET: " + ClientGuiFormat.formatETA(CoreSolverSummary.Eta.calculateETA(graph, node, targetAmount, CoreSolverSummary.Eta.calculateNetInflowRate(graph, node, 0)))
            k.textRight(badge, x + CONTENT_W - 6, y + 20, if (source) Theme.INPUT else Theme.POWER)
        }
    }

    class PageSettings(screen: ClientGuiScreen, val closeAction: Runnable) : Base(screen) {
        override val contentHeight get() = 210

        override fun draw(k: Kit, px: Int, py: Int): Component? {
            val page = CoreStorage.getInstance().pageManager.activePage
            var tooltip: Component? = null
            panelHeader(k, px, py, PW, tr("page_settings.title"), null)
            if (k.button(tr("page_settings.pop_out"), px + PW - 72, py + 4, 50, 14) {
                closeAction.run()
                screen.dialogManager.openPageSettingsDialog(page)
            }) { tooltip = Component.translatable("gui.gtcalcboard.page_settings.pop_out_tooltip") }
            val x = px + 8
            var y = py + 28
            field(k, x, y, CONTENT_W, 30, null)
            k.text(k.font.plainSubstrByWidth(page.name, CONTENT_W - 12), x + 6, y + 4, Theme.TEXT)
            k.text(k.font.plainSubstrByWidth(page.folderPath.ifEmpty { "/" }, CONTENT_W - 12), x + 6, y + 16, Theme.MUTED)
            y += 34
            k.text(tr("page_settings.target_voltage"), x, y, Theme.MUTED)
            y += 12
            // The first chip is "Auto" (no default tier), then every voltage tier.
            val tiers = listOf(null) + (0 until 15).map { Voltage.getByIndex(it) }
            val currentTier = page.defaultVoltageTier
            val hovered = tierGrid(k, tiers, x, y, CONTENT_W, currentTier) { tier ->
                page.defaultVoltageTier = tier
                CoreStorage.getInstance().saveForCurrentContext()
                screen.rebuildWidgets()
            }
            if (hovered >= 0) { tooltip = tiers[hovered].let { tier -> if (tier == null) Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto") else Component.literal(fmt("%s (%,d EU/t)", tier.name, tier.voltage)) } }
            y += 80
            if (k.checkbox(k.font.plainSubstrByWidth(tr("page_settings.autohatch_toggle"), CONTENT_W - 24), x, y, CONTENT_W, 16, page.autoEquipEnergyHatches) {
                page.autoEquipEnergyHatches = page.autoEquipEnergyHatches.other()
                CoreStorage.getInstance().saveForCurrentContext()
            }) { tooltip = Component.translatable("gui.gtcalcboard.page_settings.autohatch_tooltip") }
            y += 22
            val applicableCount = ClientGuiActions.countBatchApplicableNodes(screen.graph, currentTier)
            k.button(k.font.plainSubstrByWidth(tr("page_settings.apply_to_existing", applicableCount), CONTENT_W - 8), x, y, CONTENT_W, 22, Kit.Style.PRIMARY, if (currentTier != null && applicableCount > 0) Runnable { screen.actionHandler.batchApplyPageTargetVoltage() } else null)
            if (k.hover(x, y, CONTENT_W, 22)) tooltip = Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing_tooltip")
            return tooltip
        }
    }

    /** Drawing helpers shared by the sections and ClientDialogDetails, and the machine sections. */
    object Sections {
        /** Made power is green, used power orange. */
        fun powerColor(power: Double) = if (power > 0) Theme.POWER else if (power < 0) Theme.OUTPUT else Theme.MUTED

        /** "+512 EU/t" made, "-120 EU/t" used, in the machine's own unit. */
        fun formatPower(node: CoreModelNode, power: Double): String {
            val unit = when (node.energyType) {
                CoreModelTypes.Energy.NONE -> return tr("energy_passive_stat")
                CoreModelTypes.Energy.KINETIC_SU -> "SU"
                CoreModelTypes.Energy.ELECTRIC_FE -> "FE/t"
                else -> "EU/t"
            }
            return fmt(if (power > 0) "+%,.0f %s" else "%,.0f %s", if (power == 0.0) 0.0 else power, unit)
        }

        /** A tier choice: the tier label in the middle of a chip. Null is "Auto". Locked choices are dimmed. */
        fun tierChip(g: GuiGraphics, font: Font, tier: Voltage?, x: Int, y: Int, w: Int, h: Int, cur: Toggle, hov: Toggle, locked: Toggle) {
            val lit = hov == Toggle.ON && locked == Toggle.OFF
            g.fill(x, y, x + w, y + h, if (cur == Toggle.ON || lit) Theme.CARD_LINE else Theme.CARD)
            g.renderOutline(x, y, w, h, if (cur == Toggle.ON) Theme.SELECTED else if (lit) Theme.HOVER_LINE else Theme.CARD_LINE)
            ClientGui.TierLabel.draw(g, tier, x + (w - ClientGui.TierLabel.width(tier)) / 2, y + (h - ClientGui.TierLabel.HEIGHT) / 2)
            if (locked == Toggle.ON && cur == Toggle.OFF) g.fill(x + 1, y + 1, x + w - 1, y + h - 1, Theme.alpha(Theme.PANEL, 170))
        }

        /** Four columns of 16-high tier chips, 4 apart. A null pick locks them. Returns the hovered chip's index, or -1. */
        fun tierGrid(k: Kit, tiers: List<Voltage?>, x: Int, y: Int, w: Int, current: Voltage?, pick: ((Voltage?) -> Unit)?): Int {
            val cw = (w - 12) / 4
            var hovered = -1
            for ((i, t) in tiers.withIndex()) {
                val cx = x + (i % 4) * (cw + 4)
                val cy = y + (i / 4) * 20
                val hov = k.hit(cx, cy, cw, 16, if (pick == null) null else Runnable { pick(t) })
                tierChip(k.g, k.font, t, cx, cy, cw, 16, if (t == current) Toggle.ON else Toggle.OFF, if (hov) Toggle.ON else Toggle.OFF, if (pick == null) Toggle.ON else Toggle.OFF)
                if (hov) hovered = i
            }
            return hovered
        }

        /** A dark value box. With an action it is clickable and lights up when hovered. */
        fun field(k: Kit, x: Int, y: Int, w: Int, h: Int, action: Runnable?) { k.box(x, y, w, h, Theme.SLOT, if (k.hit(x, y, w, h, action) && action != null) Theme.HOVER_LINE else Theme.SLOT_LINE) }

        /** Full-width button with a title, an optional grey hint below it and an arrow on the right. */
        fun wideButton(k: Kit, x: Int, y: Int, w: Int, h: Int, title: String, hint: String?, arrow: String, action: Runnable?) {
            val hov = k.hit(x, y, w, h, action)
            k.box(x, y, w, h, if (hov) Theme.CARD_LINE else Theme.CARD, if (hov) Theme.HOVER_LINE else Theme.CARD_LINE)
            k.text(k.font.plainSubstrByWidth(title, w - 20), x + 6, if (hint == null) y + (h - 8) / 2 else y + 6, Theme.TEXT)
            if (hint != null) k.text(k.font.plainSubstrByWidth(hint, w - 20), x + 6, y + h / 2 + 2, Theme.MUTED)
            k.text(arrow, x + w - 12, y + (h - 8) / 2, if (hov) Theme.TEXT else Theme.FAINT)
        }

        /** Grey label on the left, coloured value on the right. */
        fun statRow(k: Kit, x: Int, y: Int, w: Int, label: String, value: String, color: Int) {
            k.text(k.font.plainSubstrByWidth(label, w - 16 - k.font.width(value)), x + 6, y, Theme.FAINT)
            k.textRight(value, x + w - 6, y, color)
        }

        /** Title bar of the Details panel with an optional icon and the close cross (the panel itself handles that click). */
        fun panelHeader(k: Kit, x: Int, y: Int, w: Int, title: String, icon: Runnable?) {
            k.box(x, y, w, 22, Theme.BAR, Theme.LINE)
            icon?.run()
            k.text(k.font.plainSubstrByWidth(title, w - 44), if (icon != null) x + 24 else x + 6, y + 7, Theme.TEXT)
            k.closeBox(x + w - 17, y + 4, null)
        }

        /** A machine's Details panel: a title bar, then the parts that apply to it. */
        open class MachineParts(screen: ClientGuiScreen) : Base(screen) {
            /** A part, when it applies, how high it is and how it is drawn (returning its tooltip). */
            data class Part(val applies: (CoreModelNode) -> Boolean, val height: (CoreModelNode) -> Int, val draw: (Kit, Int, Int, Int) -> Component?)
            val parts = listOf(Part({ true }, { 34 }, ::count), Part(::showsTier, { 18 + tierControlsHeight(it) }, ::tier), Part(::needsEnergyHatch, { 42 + tierControlsHeight(it) }, ::energyHatch), Part(::showsOverclock, { 32 }, ::overclock), Part(::isSteamNode, { 52 }, ::steamMode), Part(::isBoiler, { 68 }, ::boiler), Part(CompatStarTech.Reflection::isBacterialHarvester, { 74 }, ::bacteria), Part(CompatStarTech.HellForge::isHellForge, { 54 }, ::hellForge), Part({ it.isModule }, { 86 }, ::subPage), Part({ !it.isModule }, { 44 }, ::machineConfig), Part({ screen.graph.isShared(it) }, { 46 }, ::shared), Part({ true }, { 56 }, ::stats))
            /** The node being drawn; set at the start of every draw. */
            lateinit var node: CoreModelNode
            override val contentHeight get() = calculateContentHeight(node())
            fun calculateContentHeight(node: CoreModelNode?) = if (node == null) 0 else 28 + parts.filter { it.applies(node) }.sumOf { it.height(node) }

            override fun draw(k: Kit, px: Int, py: Int): Component? {
                node = node() ?: return null
                val icon = node.machineIcon?.let { stackOf(it) }?.takeIf { !it.isEmpty }
                panelHeader(k, px, py, PW, node.name.orEmpty(), if (icon == null) null else Runnable { k.g.renderItem(icon, px + 4, py + 3) })
                var tooltip: Component? = null
                var y = py + 28
                for (part in parts) {
                    if (!part.applies(node)) continue
                    part.draw(k, px + 8, y, PW - 16)?.let { tooltip = it }
                    y += part.height(node)
                }
                return tooltip
            }

            override fun mouseClicked(px: Int, py: Int, mouseX: Double, mouseY: Double, button: Int): Boolean {
                if (!super.mouseClicked(px, py, mouseX, mouseY, button)) return false
                if (node.isCompoundNode) {
                    screen.graph.syncCompoundParameters(node)
                    screen.rebuildWidgets()
                    screen.markSummaryDirty()
                }
                return true
            }

            // ---- Keeping the board in step after a change ----
            /** Copies a compound node's settings to its children. */
            fun syncCompound() {
                if (node.isCompoundNode) {
                    screen.graph.syncCompoundParameters(node)
                    screen.rebuildWidgets()
                }
            }

            fun refresh() {
                targetWidget?.invalidateCache()
                syncCompound()
                screen.markSummaryDirty()
            }

            /** The change, followed by refresh(). */
            fun edit(change: () -> Unit) = Runnable {
                change()
                refresh()
            }

            /** Also copies the change to the other recipes sharing this machine. */
            fun syncShared() {
                val graph = screen.graph
                syncCompound()
                if (graph.isShared(node)) {
                    graph.syncSharedHardware(node)
                    screen.rebuildWidgets()
                }
            }

            // ---- Which parts apply ----
            fun isBoiler(node: CoreModelNode) = node.isLiquidBoilerRecipe || CoreMods.getAdapterForNode(node).isBoilerRecipe(node)
            fun isSteamNode(node: CoreModelNode) = !isBoiler(node) && (if (node.isMultiblock) CoreCatalogMultiblocks.isSteamMultiblock(node) else node.steamMode.isSteam)
            fun needsEnergyHatch(node: CoreModelNode) = !isSteamNode(node) && !isBoiler(node) && node.isMultiblock && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node)
            fun showsTier(node: CoreModelNode) = node.targetTier != null && !node.isModule && !isSteamNode(node) && !isBoiler(node) && node.energyType == CoreModelTypes.Energy.ELECTRIC_EU && !(node.isMultiblock && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node))
            fun showsOverclock(node: CoreModelNode) = !node.isModule && !node.isGenerator && !isSteamNode(node) && !isBoiler(node) && node.energyType == CoreModelTypes.Energy.ELECTRIC_EU

            // ---- The parts ----
            fun count(k: Kit, x: Int, y: Int, w: Int): Component? {
                k.text(tr("inspector.count"), x, y, Theme.MUTED)
                val cy = y + 12
                val widget = targetWidget ?: return null
                k.button("-", x, cy, 16, 16) { ClientGuiCard.Interaction.adjustMachineCount(widget, screen, node, -1, if (ClientGui.Safety.isShiftDown) Toggle.ON else Toggle.OFF) }
                field(k, x + 18, cy, 56, 16) { editCount(k, x + 20) }
                val editor = widget.countEditor
                k.g.drawCenteredString(k.font, if (editor.editor.isEditing == Toggle.ON) editor.displayText else ClientGuiEditors.Count.formatCount(node.machineCount), x + 46, cy + 4, Theme.SELECTED)
                k.button("+", x + 76, cy, 16, 16) { ClientGuiCard.Interaction.adjustMachineCount(widget, screen, node, 1, if (ClientGui.Safety.isShiftDown) Toggle.ON else Toggle.OFF) }
                k.button("/2", x + 94, cy, 22, 16) { ClientGuiCard.Interaction.scaleMachineCount(widget, screen, node, 0.5) }
                k.button("x2", x + 118, cy, 22, 16) { ClientGuiCard.Interaction.scaleMachineCount(widget, screen, node, 2.0) }
                // The same mark as on the card; there is no room for the words.
                val hov = k.tab("⌖", x + 142, cy, 18, 16, if (node.anchoring == Anchoring.ANCHOR) Toggle.ON else Toggle.OFF) { ClientGuiCard.Interaction.handleTargetBaseToggle(screen, node) }
                return if (hov) Component.translatable("gui.gtcalcboard.tooltip.target_base") else null
            }

            fun editCount(k: Kit, textX: Int) {
                val editor = targetWidget?.countEditor ?: return
                if (editor.editor.isEditing == Toggle.OFF) editor.startEditing()
                else editor.onClick(k.font, k.mouseX.toDouble(), textX.toDouble(), if (ClientGui.Safety.isShiftDown) Toggle.ON else Toggle.OFF)
            }

            fun tierControlsHeight(node: CoreModelNode): Int {
                if (node.targetTier == null) return 0
                val count = detailsTiers(node).size
                return if (count == 0) 0 else ((count + 3) / 4) * 20 - 4
            }

            fun detailsTiers(node: CoreModelNode): List<Voltage> {
                if (CompatGregtechCombustion.isCombustionFamily(node)) { return CompatGregtechCombustion.getAvailableCombustionTiers() }
                if (node.isTurbine) { return if (!node.isMultiblock) listOf(Voltage.LV, Voltage.MV, Voltage.HV) else tierRange(node, CompatGregtechTurbines.getTurbineBaseTier(node).ordinal) }
                var minIdx = node.recipeTier.ordinal
                if (node.isGenerator && node.isMultiblock) { minIdx = Voltage.LV.ordinal }
                val adapter = CoreMods.getAdapterForNode(node)
                if (node.isMultiblock) {
                    minIdx = Math.max(minIdx, Voltage.LV.ordinal)
                    if (adapter.isFusion(node)) adapter.getMinFusionVoltageTier(node)?.let { minIdx = Math.max(minIdx, it.ordinal) }
                }
                if (node.recipeCategoryId !in CompatGregtech.VANILLA_COOKING_RECIPE_TYPES) adapter.getMinimumWorkstationTier(node)?.let { minIdx = Math.max(minIdx, it.ordinal) }
                return tierRange(node, minIdx)
            }

            /** Tiers from minIdx up to MAX, widened to include the node's current tier. */
            fun tierRange(node: CoreModelNode, minIdx: Int) = (Math.min(minIdx, node.targetTier?.ordinal ?: minIdx)..Voltage.MAX.ordinal).map { Voltage.getByIndex(it) }

            fun tier(k: Kit, x: Int, y: Int, w: Int): Component? {
                k.text(tr("inspector.tier"), x, y, Theme.MUTED)
                val currentTier = node.targetTier
                // An energy hatch decides the tier, so the chips are locked.
                val locked = CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node)
                val i = tierGrid(k, detailsTiers(node), x, y + 12, w, currentTier, if (locked) null else ::applyTier)
                if (!locked || i < 0) return null
                return Component.translatable("gui.gtcalcboard.inspector.tier_locked_by_energy_hatch", currentTier?.name ?: "Unknown")
            }

            fun applyTier(tier: Voltage?) {
                val oldTier: Voltage?
                if (CompatGregtechCombustion.isCombustionFamily(node)) {
                    oldTier = node.targetTier
                    if (!CompatGregtechCombustion.syncCombustionMachine(node, tier)) return
                }
                else {
                    if (node.steamMode.isSteam) { node.steamMode = SteamMode.NONE }
                    oldTier = node.targetTier
                    node.targetTier = tier
                    if (node.isLargeTurbine) { CompatGregtechTurbines.setRotorHolderTier(node, tier) }
                    if (!node.isMultiblock) { CoreModelNodeLogic.Workstations.getWorkstationForTier(node, tier)?.let { node.machineIcon = it } }
                    CompatGregtechTurbines.syncTurbineMachineIcon(node)
                }
                screen.recordCommand(CoreHistory.ModifyProperty.targetTier(node.id, oldTier, tier))
                syncShared()
                targetWidget?.invalidateCache()
                screen.markSummaryDirty()
            }

            fun energyHatch(k: Kit, x: Int, y: Int, w: Int): Component? {
                k.text(tr("inspector.energy_hatch"), x, y, Theme.MUTED)
                val hatch = node.addons.filterIsInstance<CompatGregtechAddons.EnergyHatch>().maxByOrNull { it.tier.ordinal }
                val count = node.addons.count { it is CompatGregtechAddons.EnergyHatch }
                val banner = if (hatch == null) tr("inspector.hatch_missing") else fmt("%s%s %dA (%,d EU/t)", if (count > 1) "${count}x " else "", hatch.tier.name, hatch.amperage, CompatGregtechHatches.EnergyCalculator.getMaxEUtCapacity(node))
                val color = if (hatch != null) Theme.POWER else Theme.PROBLEM
                k.box(x, y + 12, w, 20, Theme.CARD, color)
                k.text(k.font.plainSubstrByWidth(banner, w - 8), x + 6, y + 18, color)
                val tiers = detailsTiers(node)
                val current = hatch?.tier
                val i = tierGrid(k, tiers, x, y + 36, w, current) { t ->
                    if (t != current && CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, t)) {
                        targetWidget?.invalidateCache()
                        screen.markSummaryDirty()
                        syncShared()
                    }
                }
                if (i < 0) return null
                return Component.translatable("gui.gtcalcboard.inspector.hatch_install_tooltip", tiers[i].name, 2, fmt("%,d", tiers[i].voltage * 2L))
            }

            fun overclock(k: Kit, x: Int, y: Int, w: Int): Component? {
                k.text(tr("inspector.overclock"), x, y, Theme.MUTED)
                wideButton(k, x, y + 12, w, 16, node.overclockMode.displayName, null, "▼") {
                    val curMode = node.overclockMode
                    val nextMode = CoreModelTypes.Overclock.entries[(curMode.ordinal + 1) % CoreModelTypes.Overclock.entries.size]
                    node.overclockMode = nextMode
                    targetWidget?.invalidateCache()
                    syncShared()
                    screen.recordCommand(CoreHistory.ModifyProperty.overclockMode(node.id, curMode, nextMode))
                    screen.markSummaryDirty()
                }
                return null
            }

            fun steamMode(k: Kit, x: Int, y: Int, w: Int): Component? {
                k.text(tr("inspector.steam_mode"), x, y, Theme.MUTED)
                val btnW = (w - 4) / 2
                val curMode = if (node.steamMode.isSteam) node.steamMode else SteamMode.HIGH_PRESSURE
                for ((i, mode) in STEAM_MODES.withIndex()) k.tab(mode.displayName, x + i * (btnW + 4), y + 12, btnW, 18, if (curMode == mode) Toggle.ON else Toggle.OFF, edit { node.steamMode = mode })
                field(k, x, y + 34, w, 18, null)
                val ratePerTick = if (node.isMultiblock || CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon)) CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.machineIcon, curMode) else (if (node.baseEUt > 0) node.baseEUt else 4.0) * 2.0
                k.g.drawCenteredString(k.font, tr("inspector.steam_flow", fmt("%.1f", ratePerTick), fmt("%,.0f", ratePerTick * TICKS_PER_SECOND)), x + w / 2, y + 39, Theme.TEXT)
                return null
            }

            fun boiler(k: Kit, x: Int, y: Int, w: Int): Component? {
                k.text(tr("inspector.boiler_control"), x, y, Theme.MUTED)
                val widget = targetWidget ?: return null
                wideButton(k, x, y + 12, w, 20, CoreModelTypes.BoilerTier.getBoilerTier(node).displayName, null, "»") { ClientGuiCard.TierChange.changeTier(widget, node, screen, 1) }
                val cur = node.boilerThrottle
                k.text(tr("inspector.boiler_throttle", cur), x, y + 36, Theme.MUTED)
                val cw = (w - 12) / 4
                for ((i, pct) in THROTTLE_PRESETS.withIndex()) k.tab("$pct%", x + i * (cw + 4), y + 48, cw, 16, if (pct == cur) Toggle.ON else Toggle.OFF, edit { node.boilerThrottle = pct })
                return null
            }

            /** Bacterial Hydrocarbon Harvester colony stats. */
            fun bacteria(k: Kit, x: Int, y: Int, w: Int): Component? {
                k.text(tr("bacteria_stats.title"), x, y, Theme.MUTED)
                val p = CompatStarTech.Bacteria.getProduction(node)
                val m = CompatStarTech.Bacteria.getMetabolism(node)
                stepper(k, "P", p, Toggle.ON, x, y + 12) { setBacteria(p + it, m) }
                stepper(k, "M", m, Toggle.OFF, x, y + 30) { setBacteria(p, m + it) }
                val btnW = (w - 6) / 3
                for ((i, preset) in BACTERIA_PRESETS.withIndex()) k.button("${preset.first}/${preset.second}", x + i * (btnW + 3), y + 48, btnW, 14) { setBacteria(preset.first, preset.second) }
                return null
            }

            fun stepper(k: Kit, label: String, value: Int, highIsGood: Toggle, x: Int, y: Int, change: (Int) -> Unit) {
                k.text("$label:", x, y + 2, Theme.MUTED)
                k.button("-", x + 16, y, 14, 12) { change(-1) }
                k.text(value.toString(), x + 32, y + 2, Theme.TEXT)
                k.button("+", x + 40, y, 14, 12) { change(1) }
                ClientDialogMachineViews.Bacteria.drawStat(k, value, highIsGood, x + 60, y + 2)
            }

            fun setBacteria(production: Int, metabolism: Int) {
                CompatStarTech.Bacteria.setProduction(node, production)
                CompatStarTech.Bacteria.setMetabolism(node, metabolism)
                node.syncProjectedPorts()
                refresh()
            }

            /** Star Technology Hellforge crucible heating fluid and infernal parallels. */
            fun hellForge(k: Kit, x: Int, y: Int, w: Int): Component? {
                CompatStarTech.HellForge.ensureDefaultHeat(node)
                k.text(tr("hellforge.crucible_heat"), x, y, Theme.MUTED)
                val curTemp = CompatStarTech.HellForge.getOperatingTemperature(node)
                val reqTemp = CompatStarTech.HellForge.getRequiredTemperature(node)
                val deficit = reqTemp > 0 && curTemp < reqTemp
                val rowY = y + 12
                k.button("-", x, rowY, 16, 14, edit { CompatStarTech.HellForge.cycleTemperature(node, -1) })
                // Clicking the temperature resets it to the minimum the recipe needs.
                val hov = k.hit(x + 19, rowY, 68, 14, edit { CompatStarTech.HellForge.setOperatingTemperature(node, CompatStarTech.HellForge.getFluidForTemperature(CompatStarTech.HellForge.getRequiredTemperature(node)).maxTempMK) })
                k.box(x + 19, rowY, 68, 14, if (hov) Theme.CARD_LINE else Theme.CARD, if (deficit) Theme.PROBLEM else if (hov) Theme.HOVER_LINE else Theme.CARD_LINE)
                k.g.drawCenteredString(k.font, fmt("%,d MK", curTemp), x + 53, rowY + 3, if (deficit) Theme.PROBLEM else Theme.TEXT)
                k.button("+", x + 90, rowY, 16, 14, edit { CompatStarTech.HellForge.cycleTemperature(node, 1) })
                if (deficit) k.text(fmt("⚠ <%,d", reqTemp), x + 110, rowY + 3, Theme.PROBLEM)
                else k.text(CompatStarTech.HellForge.computeInfernalParallel(node).toString() + "x", x + 110, rowY + 3, Theme.POWER)
                k.text(k.font.plainSubstrByWidth(CompatStarTech.HellForge.getSelectedFluid(node).displayName, w), x, y + 30, Theme.MUTED)
                return null
            }

            fun subPage(k: Kit, x: Int, y: Int, w: Int): Component? {
                k.text(tr("inspector.subpage_module"), x, y, Theme.MUTED)
                field(k, x, y + 12, w, 20, null)
                k.text(k.font.plainSubstrByWidth(node.dedicatedSubPage?.name ?: node.subPageId.ifEmpty { "/" }, w - 12), x + 6, y + 18, Theme.TEXT)
                k.button(tr("inspector.open_subpage"), x, y + 36, w, 22, if (node.subPageId.isEmpty()) null else Runnable { screen.openModuleSubPage(node) })
                field(k, x, y + 62, w, 20, null)
                k.g.drawCenteredString(k.font, tr("inspector.module_pins", node.inputs.size, node.outputs.size), x + w / 2, y + 68, Theme.MUTED)
                return null
            }

            fun machineConfig(k: Kit, x: Int, y: Int, w: Int): Component? {
                wideButton(k, x, y, w, 36, tr("inspector.machine_config"), tr(if (node.isMultiblock) "inspector.multiblock" else "inspector.singleblock"), "»") {
                    targetWidget?.commitCountEdit()
                    screen.dialogManager.openMachineConfigDialog(node)
                }
                return null
            }

            /** The recipes this one takes turns with in one machine, how busy that machine is, and Unshare. */
            fun shared(k: Kit, x: Int, y: Int, w: Int): Component? {
                val graph = screen.graph
                val group = graph.sharedGroup(node)
                val busy = graph.sharedBusy(group)
                k.text(tr("inspector.shared", group.size), x, y, Theme.TEXT)
                k.text(tr("inspector.shared_busy", CoreModelGraph.machinesToBuild(busy), fmt("%.0f%%", CoreModelGraph.sharedLoad(busy) * 100.0)), x, y + 11, Theme.MUTED)
                k.button(tr("menu.unshare"), x, y + 24, w, 16) { screen.actionHandler.unshare(listOf(node)) }
                return null
            }

            fun stats(k: Kit, x: Int, y: Int, w: Int): Component? {
                field(k, x, y, w, 48, null)
                // Power is stored as an amount: generators make it (+, green), everything else uses it (-, orange).
                val sign = if (node.isGenerator) 1.0 else -1.0
                val power = sign * Math.abs(node.role.singleMachinePower)
                statRow(k, x, y + 6, w, tr("inspector.single_power"), formatPower(node, power), powerColor(power))
                val totalPower = sign * Math.abs(node.role.totalPower)
                statRow(k, x, y + 20, w, tr("inspector.total_power"), formatPower(node, totalPower), powerColor(totalPower))
                statRow(k, x, y + 34, w, tr("inspector.duration"), fmt("%.2f s", node.role.effectiveDurationSeconds), Theme.TEXT)
                return null
            }

            companion object {
                /** Production and metabolism of the bacteria presets; each button reads "production/metabolism". */
                val BACTERIA_PRESETS = listOf(5 to 1, 5 to 5, 1 to 5)
                val THROTTLE_PRESETS = listOf(25, 50, 75, 100)
                val STEAM_MODES = listOf(SteamMode.LOW_PRESSURE, SteamMode.HIGH_PRESSURE)
            }
        }
    }
}
