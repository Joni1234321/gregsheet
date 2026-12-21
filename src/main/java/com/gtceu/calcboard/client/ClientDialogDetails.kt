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
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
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

    /** A module: its page, how many slots it has, and what it uses. */
    class Module(screen: ClientGuiScreen) : Base(screen) {
        override val contentHeight get() = 170
        override fun draw(k: Kit, px: Int, py: Int): Component? {
            val node = node() ?: return null
            val icon = node.machineIcon?.let { stackOf(it) }?.takeIf { !it.isEmpty }
            panelHeader(k, px, py, PW, node.name.orEmpty(), if (icon == null) null else Runnable { k.g.renderItem(icon, px + 4, py + 3) })
            val x = px + 8
            labeledValue(k, x, py + 28, tr("inspector.subpage_module"), node.dedicatedSubPage?.name ?: node.subPageId.ifEmpty { "/" }, Theme.TEXT)
            k.button(tr("inspector.open_subpage"), x, py + 64, CONTENT_W, 22, if (node.subPageId.isEmpty()) null else Runnable { screen.openModuleSubPage(node) })
            field(k, x, py + 90, CONTENT_W, 20, null)
            k.g.drawCenteredString(k.font, tr("inspector.module_pins", node.inputs.size, node.outputs.size), x + CONTENT_W / 2, py + 96, Theme.MUTED)
            field(k, x, py + 114, CONTENT_W, 48, null)
            // Power is stored as an amount: generators make it (+, green), everything else uses it (-, orange).
            val sign = if (node.isGenerator) 1.0 else -1.0
            for ((i, row) in listOf("inspector.single_power" to node.role.singleMachinePower, "inspector.total_power" to node.role.totalPower).withIndex()) statRow(k, x, py + 120 + i * 14, CONTENT_W, tr(row.first), Sections.formatPower(node, sign * Math.abs(row.second)), Sections.powerColor(sign * Math.abs(row.second)))
            statRow(k, x, py + 148, CONTENT_W, tr("inspector.duration"), fmt("%.2f s", node.role.effectiveDurationSeconds), Theme.TEXT)
            return null
        }
    }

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
            val page = CoreStorage.pageManager.activePage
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
                CoreStorage.saveForCurrentContext()
                screen.rebuildWidgets()
            }
            if (hovered >= 0) { tooltip = tiers[hovered].let { tier -> if (tier == null) Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto") else Component.literal(fmt("%s (%,d EU/t)", tier.name, tier.voltage)) } }
            y += 80
            if (k.checkbox(k.font.plainSubstrByWidth(tr("page_settings.autohatch_toggle"), CONTENT_W - 24), x, y, CONTENT_W, 16, page.autoEquipEnergyHatches) {
                page.autoEquipEnergyHatches = page.autoEquipEnergyHatches.other()
                CoreStorage.saveForCurrentContext()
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
    }
}
