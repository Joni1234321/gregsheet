package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientDialogMachine.Companion.line
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component
/** Special lower-body views of the machine settings dialog, drawn with the dialog's Kit. */
object ClientDialogMachineViews {
    /** Star Technology Bacterial Hydrocarbon Harvester: production and metabolism tiers. */
    object Bacteria {
        const val LEFT_W = 210
        data class Preset(val key: String, val style: Kit.Style, val prod: Int, val meta: Int)
        val PRESETS = listOf(Preset("gui.gtcalcboard.bacteria_stats.preset_perfect", Kit.Style.PRIMARY, 5, 1), Preset("gui.gtcalcboard.bacteria_stats.preset_default", Kit.Style.NORMAL, 5, 5), Preset("gui.gtcalcboard.bacteria_stats.preset_initial", Kit.Style.NORMAL, 1, 5))

        fun draw(k: Kit, node: CoreModelNode, startX: Int, startY: Int, width: Int, height: Int) {
            k.panel(startX, startY, LEFT_W, height)
            val x = startX + 6
            val prod = CompatStarTech.Bacteria.getProduction(node)
            val meta = CompatStarTech.Bacteria.getMetabolism(node)
            k.text(text("gui.gtcalcboard.bacteria_stats.title"), x, startY + 6, Theme.TEXT)
            statControl(k, "gui.gtcalcboard.bacteria_stats.production", prod, Toggle.ON, x, startY + 20) { setStats(node, it, meta) }
            k.text(text("gui.gtcalcboard.bacteria_stats.production_desc", fmt("%,dx", prod)), x, startY + 37, Theme.MUTED)
            statControl(k, "gui.gtcalcboard.bacteria_stats.metabolism", meta, Toggle.OFF, x, startY + 50) { setStats(node, prod, it) }
            val saving = if (meta == 5) "" else fmt(" (-%.1f%%)", 100.0 - 100.0 / (1 shl (5 - meta)))
            k.text(fmt("%s: %d, %s: %,d mB%s", text("gui.gtcalcboard.bacteria_stats.sugar"), 1 shl meta, text("gui.gtcalcboard.bacteria_stats.biomass"), 100L shl meta, saving), x, startY + 67, Theme.MUTED)
            k.text(text("gui.gtcalcboard.bacteria_stats.presets"), x, startY + 82, Theme.TEXT)
            for ((i, p) in PRESETS.withIndex()) k.button(text(p.key), x, startY + 93 + i * 12, LEFT_W - 12, 11, p.style) { setStats(node, p.prod, p.meta) }
            // The preview on the right: what the harvester takes and makes at these stats.
            val px = startX + LEFT_W + 4
            val pw = width - LEFT_W - 4
            k.panel(px, startY, pw, height)
            k.text(text("gui.gtcalcboard.bacteria_stats.preview_title"), px + 6, startY + 6, Theme.TEXT)
            k.text("8.0s (160t) | ZPM 65.5k EU/t", px + 6, startY + 18, Theme.MUTED)
            val cy = drawStacks(k, "gui.gtcalcboard.bacteria_stats.inputs_header", Theme.INPUT, node.projectedInputs, px + 6, startY + 34, pw - 12)
            drawStacks(k, "gui.gtcalcboard.bacteria_stats.outputs_header", Theme.OUTPUT, node.projectedOutputs, px + 6, cy + 5, pw - 12)
        }

        fun statControl(k: Kit, titleKey: String, stat: Int, highIsGood: Toggle, x: Int, y: Int, set: (Int) -> Unit) {
            k.text(text(titleKey), x, y + 3, Theme.TEXT)
            k.button("-", x + 66, y, 16, 14) { set(stat - 1) }
            k.textCenter("$stat / 5", x + 99, y + 3, Theme.TEXT)
            k.button("+", x + 116, y, 16, 14) { set(stat + 1) }
            drawStat(k, stat, highIsGood, x + 140, y + 3)
        }

        /** A header and one line per stack; returns the y below the list. */
        fun drawStacks(k: Kit, headerKey: String, headerColor: Int, list: List<CoreModelTypes.Ports.Projected>, x: Int, y: Int, w: Int): Int {
            k.text(text(headerKey), x, y, headerColor)
            var rowY = y
            for (p in list) {
                val stack = p.stack
                rowY += 11
                val amount = fmt("%,.0f%s", stack.amount, if (stack.isFluid) " mB" else "x")
                k.text(ClientDialogAddons.ellipsize(k.font, stack.displayName, w - 14 - k.font.width(amount)), x + 6, rowY, Theme.TEXT)
                k.textRight(amount, x + w, rowY, Theme.MUTED)
            }
            return rowY + 11
        }

        fun setStats(node: CoreModelNode, prod: Int, meta: Int) {
            CompatStarTech.Bacteria.setProduction(node, prod)
            CompatStarTech.Bacteria.setMetabolism(node, meta)
            node.syncProjectedPorts()
        }

        /** A stat of 1 to 5 as five small squares, green when it is good and red when it is bad. Also used by Details. */
        fun drawStat(k: Kit, stat: Int, highIsGood: Toggle, x: Int, y: Int) {
            val good = if (highIsGood == Toggle.ON) stat else 6 - stat
            val color = if (good >= 4) Theme.POWER else if (good == 3) Theme.SELECTED else Theme.PROBLEM
            for (i in 0 until 5) k.box(x + i * 10, y, 8, 8, if (i < stat) color else Theme.SLOT, if (i < stat) color else Theme.SLOT_LINE)
        }
    }

    /** GregTech Modular Combustion Frame: coolant, module slots and presets. */
    class Mcf(val dialog: ClientDialogMachine) {
        val scroll = ClientDialog.Scroll()

        fun draw(k: Kit, node: CoreModelNode, startX: Int, startY: Int, width: Int, height: Int) {
            val cfg = CompatGregtechMultiblocks.Mcf.SlotConfig.readFromNode(node)
            renderLeftPanel(k, node, cfg.activeSlotCount, startX, startY, height)
            val rightX = startX + LEFT_W + 4
            val rightW = width - LEFT_W - 4
            k.panel(rightX, startY, rightW, height)
            renderSlotRows(k, node, cfg, rightX, startY, rightW, height)
            k.button(text("gui.gtcalcboard.mcf.preset_8x_ucm"), rightX + 4, startY + 3, 86, 13) { edit(node) { it.fillAll(CompatGregtechMultiblocks.Mcf.ModuleType.UCM) } }
            k.button(text("gui.gtcalcboard.mcf.preset_8x_scm"), rightX + 94, startY + 3, 86, 13) { edit(node) { it.fillAll(CompatGregtechMultiblocks.Mcf.ModuleType.SCM) } }
            k.button(text("gui.gtcalcboard.mcf.preset_clear"), rightX + 184, startY + 3, 64, 13) { edit(node) { it.clearAll() } }
        }

        fun renderSlotRows(k: Kit, node: CoreModelNode, cfg: CompatGregtechMultiblocks.Mcf.SlotConfig, rightX: Int, startY: Int, rightW: Int, height: Int) {
            k.list(scroll, cfg.slots.asList(), rightX + 2, startY + 19, rightW - 4, height - 21, 14) { slot, idx, rx, rowY, rw ->
                val typeX = rx + 36
                val fuelX = typeX + 71
                val oxX = fuelX + 97
                k.g.fill(rx + 2, rowY, rx + rw - 2, rowY + 13, if (slot.enabled == Toggle.ON) Theme.CARD else Theme.PANEL)
                k.checkbox("#" + (idx + 1), rx, rowY, 34, 13, slot.enabled) { edit(node) { it.getSlot(idx).enabled = it.getSlot(idx).enabled.other() } }
                k.button(k.font.plainSubstrByWidth(slot.moduleType.displayName, 66), typeX, rowY + 1, 68, 11) { editSlot(node, idx) { it.setModuleType(if (dialog.button == 1) previous(it.moduleType) else it.moduleType.next()) } }
                val fuelHover = k.button(k.font.plainSubstrByWidth(slot.fuel.displayName, 92), fuelX, rowY + 1, 94, 11) { editSlot(node, idx) { it.setFuel(it.moduleType.stepFuel(it.fuel, if (dialog.button == 1) -1 else 1)) } }
                k.tab(text("gui.gtcalcboard.mcf.oxidizer_amps", if (slot.oxidizerBoosted == Toggle.ON) slot.moduleType.boostAmps else slot.moduleType.baseAmps), oxX, rowY + 1, rx + rw - 4 - oxX, 11, slot.oxidizerBoosted) { editSlot(node, idx) { it.oxidizerBoosted = it.oxidizerBoosted.other() } }
                if (slot.enabled == Toggle.ON && fuelHover) {
                    val demandPerTick = (slot.moduleType.tier.voltage.toDouble() * (if (slot.oxidizerBoosted == Toggle.ON) 2.0 else 1.0)) / slot.fuel.energyPerMb
                    dialog.deferredTooltip = listOf(line(Theme.TEXT, slot.fuel.displayName), line(Theme.MUTED, text("gui.gtcalcboard.mcf.coolant_demand", fmt("%.2f mB/t (%.1f mB/s)", demandPerTick, demandPerTick * TICKS_PER_SECOND))))
                }
            }
        }

        companion object {
            const val LEFT_W = 168

            fun renderLeftPanel(k: Kit, node: CoreModelNode, activeModules: Int, startX: Int, startY: Int, height: Int) {
                k.panel(startX, startY, LEFT_W, height)
                val x = startX + 4
                val w = LEFT_W - 8
                k.text(text("gui.gtcalcboard.mcf.cooling_boost"), x, startY + 4, Theme.TEXT)
                val currentCoolant = CompatGregtechCombustion.getMCFCoolantType(node)
                for (coolant in CompatGregtechCombustion.Coolant.entries) { k.tab(text(coolant.key), x, startY + 16 + coolant.ordinal * 15, w, 13, if (coolant == currentCoolant) Toggle.ON else Toggle.OFF) { CompatGregtechCombustion.setMCFCoolantType(node, coolant) } }
                val demandText = if (currentCoolant == CompatGregtechCombustion.Coolant.NONE) "0 B/hr" else fmt("%,d B/hr (%.1f mB/s)", activeModules.toLong() * 500, CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node))
                k.text(k.font.plainSubstrByWidth(text("gui.gtcalcboard.mcf.coolant_demand", demandText), w), x, startY + 62, Theme.MUTED)
                k.g.fill(x, startY + 75, startX + LEFT_W - 4, startY + 76, Theme.LINE)
                val totalPower = CompatGregtechCombustion.computeMCFTotalPower(node)
                k.text(text("gui.gtcalcboard.mcf.net_generation", fmt("%,d EU/t", totalPower.toLong())), x, startY + 79, Theme.POWER)
                k.text(CompatGregtechCombustion.getLaserHatchRecommendation(totalPower).label, x, startY + 91, Theme.MUTED)
                k.text(k.font.plainSubstrByWidth(text("gui.gtcalcboard.mcf.bom_summary", activeModules), w), x, startY + 103, Theme.MUTED)
                var fy = startY + 115
                for ((fuel, demand) in CompatGregtechCombustion.getMCFFuelDemandMbPerSec(node)) {
                    if (fy + 10 > startY + height) break
                    k.text(k.font.plainSubstrByWidth(fmt("%s: %.1f mB/t", fuel.displayName, demand / 20.0), w), x, fy, Theme.INPUT)
                    fy += 11
                }
            }

            fun edit(node: CoreModelNode, change: (CompatGregtechMultiblocks.Mcf.SlotConfig) -> Unit) {
                val cfg = CompatGregtechMultiblocks.Mcf.SlotConfig.readFromNode(node)
                change(cfg)
                cfg.saveToNode(node)
                CompatGregtechCombustion.syncCombustionInputs(node)
            }

            /** Changes one slot and switches it on. */
            fun editSlot(node: CoreModelNode, i: Int, change: (CompatGregtechMultiblocks.Mcf.Slot) -> Unit) {
                edit(node) {
                    change(it.getSlot(i))
                    it.getSlot(i).enabled = Toggle.ON
                }
            }

            fun previous(current: CompatGregtechMultiblocks.Mcf.ModuleType) = CompatGregtechMultiblocks.Mcf.ModuleType.entries.let { it[(current.ordinal - 1 + it.size) % it.size] }
        }
    }

    /** The multiblock's pattern the way GregTech's code writes it: a block of letters per slice, and what each letter may be. Hovering a letter or its legend row lights both. */
    class Structure(val dialog: ClientDialogMachine) {
        val scroll = ClientDialog.Scroll()
        /** The letter under the mouse last frame, or null. */
        var lit: Char? = null

        fun draw(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int, h: Int) {
            val layout = CompatGregtechMultiblocks.Patterns.layout(node.machineIcon) ?: return
            val roles = layout.legend.associate { it.letter to it.role }
            val legendW = Math.min(300, w / 2)
            val lx = x + w - legendW - 8
            var hovered: Char? = null
            // Twice as big when all slices fit beside the legend in one row
            val size = if (layout.slices.sumOf { it.maxOf { r -> r.length } * CELL_W * 2 + 12 } <= lx - 8 - x && layout.slices.maxOf { it.size } * CELL_H * 2 + 11 <= h) 2 else 1
            val cellW = CELL_W * size
            val cellH = CELL_H * size
            k.area(scroll, x, y, w, h, 12) { top ->
                var sx = x
                var sy = top
                var rowH = 0
                for ((i, slice) in layout.slices.withIndex()) {
                    val rep = layout.repeats[i]
                    val label = "${i + 1}" + if (rep[0] != 1 || rep[1] != 1) " ×${rep[0]}–${rep[1]}" else ""
                    val sw = Math.max(slice.maxOf { it.length } * cellW, k.font.width(label))
                    if (sx > x && sx + sw > lx - 8) {
                        sx = x
                        sy += rowH + 8
                        rowH = 0
                    }
                    k.text(label, sx, sy, Theme.FAINT)
                    // GregTech lists a slice's rows bottom first: drawn top first, as it is built
                    for ((r, row) in slice.asReversed().withIndex()) {
                        for ((c, ch) in row.withIndex()) {
                            if (ch == ' ') continue
                            val cx = sx + c * cellW
                            val cy = sy + 11 + r * cellH
                            if (ch == lit) k.g.fill(cx, cy, cx + cellW, cy + cellH, Theme.CARD_LINE)
                            if (k.hover(cx, cy, cellW, cellH)) hovered = ch
                            k.g.pose().pushPose()
                            k.g.pose().translate(cx.toFloat(), cy.toFloat(), 0f)
                            k.g.pose().scale(size.toFloat(), size.toFloat(), 1f)
                            k.textCenter(ch.toString(), CELL_W / 2 + 1, 1, color(roles[ch]))
                            k.g.pose().popPose()
                        }
                    }
                    sx += sw + 12
                    rowH = Math.max(rowH, 11 + slice.size * cellH)
                }
                var ly = top
                for (l in layout.legend) {
                    val lines = describe(l)
                    val lh = Math.max(20, lines.size * 10 + 6)
                    if (l.letter == lit) k.g.fill(lx, ly, lx + legendW, ly + lh, Theme.CARD_LINE)
                    if (k.hover(lx, ly, legendW, lh)) hovered = l.letter
                    k.text(l.letter.toString(), lx + 3, ly + 6, color(l.role))
                    ClientDialogAddons.renderItem(k, l.icon, lx + 12, ly + 2)
                    k.textRight("${l.count}", lx + legendW - 3, ly + 6, Theme.FAINT)
                    for ((i, t) in lines.withIndex()) k.text(ClientDialogAddons.ellipsize(k.font, t, legendW - 58), lx + 32, ly + 6 + i * 10, if (i == 0) Theme.TEXT else Theme.MUTED)
                    ly += lh + 2
                }
                Math.max(sy + rowH, ly)
            }
            lit = hovered
            if (hovered != null && hovered != '·') dialog.deferredTooltip = listOf(line(Theme.TEXT, text("gui.gtcalcboard.structure.letter", hovered.toString())), line(Theme.MUTED, text("gui.gtcalcboard.structure.order")))
        }

        fun color(role: CompatGregtechMultiblocks.Patterns.Role?) = when (role) {
            CompatGregtechMultiblocks.Patterns.Role.CONTROLLER -> Theme.SELECTED
            CompatGregtechMultiblocks.Patterns.Role.HATCH, CompatGregtechMultiblocks.Patterns.Role.PART -> Theme.INPUT
            CompatGregtechMultiblocks.Patterns.Role.COIL -> Theme.OUTPUT
            CompatGregtechMultiblocks.Patterns.Role.CASING -> Theme.TEXT
            else -> Theme.FAINT
        }

        /** One line per choice: block names, or hatch kinds, with GregTech's limits; the first choice of a coil letter reads "Heating coil". */
        fun describe(l: CompatGregtechMultiblocks.Patterns.Legend): List<String> {
            if (l.role == CompatGregtechMultiblocks.Patterns.Role.AIR) return listOf(text("gui.gtcalcboard.structure.air"))
            if (l.role == CompatGregtechMultiblocks.Patterns.Role.CONTROLLER) return listOf(l.choices.firstOrNull()?.names?.firstOrNull().orEmpty(), text("gui.gtcalcboard.structure.controller"))
            return l.choices.mapIndexed { i, c ->
                val what = if (l.role == CompatGregtechMultiblocks.Patterns.Role.COIL && c.names.size > 1) text("gui.gtcalcboard.structure.coil") else if (c.names.isEmpty()) c.abilities.joinToString(" / ") { ability(it) } else c.names.take(2).joinToString(", ") + if (c.names.size > 2) " +${c.names.size - 2}" else ""
                val limit = when {
                    c.min > 0 && c.min == c.max -> text("gui.gtcalcboard.structure.exactly", c.min)
                    c.min > 0 && c.max > 0 -> text("gui.gtcalcboard.structure.range", c.min, c.max)
                    c.max > 0 -> text("gui.gtcalcboard.structure.max", c.max)
                    c.min > 0 -> text("gui.gtcalcboard.structure.at_least", c.min)
                    else -> ""
                }
                (if (i > 0) text("gui.gtcalcboard.structure.or") + " " else "") + what + (if (limit.isEmpty()) "" else " ($limit)")
            }
        }

        /** "IMPORT_ITEMS" reads "Input bus"; kinds without a name of ours are written out. */
        fun ability(name: String) = ("gui.gtcalcboard.structure.ability." + lower(name)).let { key -> if (net.minecraft.client.resources.language.I18n.exists(key)) text(key) else CoreCatalogParts.Structures.formatMachineName(lower(name)) }

        companion object {
            const val CELL_W = 7
            const val CELL_H = 9
        }
    }

    /** Manual override of recipe duration, base EU/t and ingredient amounts. */
    class RecipeOverride(val dialog: ClientDialogMachine) {
        /** A small labelled button in a row, 2 apart from the one before. */
        data class Btn(val label: String, val w: Int, val action: Runnable)
        lateinit var node: CoreModelNode
        var selectedSide = Side.INPUT
        var selectedIngredientIndex = 0
        val inputScroll = ClientDialog.Scroll()
        val outputScroll = ClientDialog.Scroll()
        var isSyncing = Toggle.OFF
        val durationButtons = listOf(Btn("-20t", 24) { setDuration(Math.max(1.0, node.baseDurationTicks - 20.0)) }, Btn("+20t", 24) { setDuration(Math.max(1.0, node.baseDurationTicks + 20.0)) }, Btn("1s", 18) { setDuration(20.0) }, Btn("5s", 18) { setDuration(100.0) })
        val powerButtons = listOf(Btn("0", 14) { setPower(0.0) }, Btn("32", 18) { setPower(32.0) }, Btn("128", 22) { setPower(128.0) }, Btn("512", 22) { setPower(512.0) })
        val amountButtons = listOf(Btn("-1", 16) { stepAmount(selectedSide, selectedIngredientIndex, -1.0) }, Btn("+1", 16) { stepAmount(selectedSide, selectedIngredientIndex, 1.0) }, Btn("/2", 16) { scaleSelectedAmount(0.5) }, Btn("x2", 16) { scaleSelectedAmount(2.0) })
        val durationBox = numberBox(DUR_BOX_W, 8, "gui.gtcalcboard.config.override.duration", Toggle.OFF) { node.overrideDurationTicks(it) }
        val powerBox = numberBox(PWR_BOX_W, 10, "gui.gtcalcboard.config.override.power", Toggle.ON) { node.overrideBaseEUt(it, if (node.isGenerator) Toggle.ON else Toggle.OFF) }
        val amountBox = numberBox(AMT_BOX_W, 10, "gui.gtcalcboard.config.override.amount", Toggle.OFF) { if (selectedIngredientIndex >= 0 && !isSelectedAuxiliary) overrideAmount(selectedSide, selectedIngredientIndex, it) }

        /** A number box that applies what is typed, if it is a number above zero (or zero itself when allowed). */
        fun numberBox(w: Int, maxLength: Int, key: String, allowZero: Toggle, onValue: (Double) -> Unit) = EditBox(Minecraft.getInstance().font, 0, 0, w, 14, Component.translatable(key)).apply {
            setMaxLength(maxLength)
            setResponder { typed ->
                if (isSyncing == Toggle.ON) return@setResponder
                try {
                    val v = typed.trim().toDouble()
                    if (!(v > 0.0 || (allowZero == Toggle.ON && v == 0.0))) return@setResponder
                    onValue(v)
                    dialog.changed()
                } catch (ignored: NumberFormatException) {}
            }
        }

        fun init(node: CoreModelNode) {
            this.node = node
            inputScroll.toTop()
            outputScroll.toTop()
            for (box in listOf(durationBox, powerBox, amountBox)) box.setFocused(false)
            selectDefaultIngredient()
            syncBoxesFromNode()
        }

        fun selectDefaultIngredient() {
            selectedSide = if (node.inputs.isEmpty()) Side.OUTPUT else Side.INPUT
            selectedIngredientIndex = if (node.inputs.isEmpty() && node.outputs.isEmpty()) -1 else 0
        }

        fun syncBoxesFromNode() {
            setQuietly(durationBox, formatNumber(node.baseDurationTicks))
            setQuietly(powerBox, formatNumber(node.baseEUt))
            syncAmountBox()
        }

        fun syncAmountBox() { setQuietly(amountBox, selectedStack?.takeIf { !isSelectedAuxiliary }?.let { formatNumber(it.amount) } ?: "") }

        /** Sets a box without firing its responder. */
        fun setQuietly(box: EditBox, value: String) {
            isSyncing = Toggle.ON
            box.value = value
            isSyncing = Toggle.OFF
        }

        val selectedStack get() = (if (selectedSide == Side.INPUT) node.inputs else node.outputs).getOrNull(selectedIngredientIndex)
        fun isAux(side: Side, idx: Int) = if (side == Side.INPUT) node.isAuxiliaryInputPort(idx) else node.isAuxiliaryOutputPort(idx)
        val isSelectedAuxiliary get() = selectedIngredientIndex >= 0 && isAux(selectedSide, selectedIngredientIndex)

        fun overrideAmount(side: Side, idx: Int, amount: Double) {
            if (side == Side.INPUT) node.overrideInputAmount(idx, amount)
            else node.overrideOutputAmount(idx, amount)
        }

        fun draw(k: Kit, startX: Int, startY: Int, width: Int, height: Int) {
            renderHeaderControls(k, startX, startY, width)
            val colW = (width - 8) / 2
            renderIngredientList(k, startX, startY + 24, colW, height - 52, Side.INPUT)
            renderIngredientList(k, startX + colW + 8, startY + 24, colW, height - 52, Side.OUTPUT)
            renderBottomBar(k, startX, startY + height - 26, width)
        }

        fun renderHeaderControls(k: Kit, startX: Int, startY: Int, width: Int) {
            val by = startY + 2
            val ty = startY + 4
            val durLabel = text("gui.gtcalcboard.config.override.duration")
            val secStr = fmt("%.2fs", node.baseDurationTicks / TICKS_PER_SECOND)
            k.text(durLabel, startX + 4, ty, Theme.TEXT)
            val durBoxX = startX + 8 + k.font.width(durLabel)
            dialog.place(durationBox, durBoxX, by, DUR_BOX_W)
            val secX = durBoxX + DUR_BOX_W + 4
            k.text(secStr, secX, ty, Theme.MUTED)
            buttons(k, durationButtons, secX + k.font.width(secStr) + 6, by)
            val pwrLabel = text("gui.gtcalcboard.config.override.power")
            val pwrX = startX + (width - 8) / 2 + 8
            k.text(pwrLabel, pwrX, ty, Theme.TEXT)
            val pwrBoxX = pwrX + 6 + k.font.width(pwrLabel)
            dialog.place(powerBox, pwrBoxX, by, PWR_BOX_W)
            val genX = pwrBoxX + PWR_BOX_W + 4
            val gen = if (node.isGenerator) Toggle.ON else Toggle.OFF
            k.tab(text(if (gen == Toggle.ON) "gui.gtcalcboard.config.override.generator" else "gui.gtcalcboard.config.override.consumer"), genX, by, GEN_W, 14, gen) { node.overrideBaseEUt(node.baseEUt, if (node.isGenerator) Toggle.OFF else Toggle.ON) }
            buttons(k, powerButtons, genX + GEN_W + 4, by)
        }

        fun renderIngredientList(k: Kit, x: Int, y: Int, width: Int, height: Int, side: Side) {
            k.text(text(if (side == Side.INPUT) "gui.gtcalcboard.config.override.inputs" else "gui.gtcalcboard.config.override.outputs"), x + 2, y + 2, if (side == Side.INPUT) Theme.INPUT else Theme.OUTPUT)
            val list = if (side == Side.INPUT) node.inputs else node.outputs
            if (list.isEmpty()) {
                k.text(text(if (side == Side.INPUT) "gui.gtcalcboard.config.override.no_inputs" else "gui.gtcalcboard.config.override.no_outputs"), x + 4, y + 18, Theme.FAINT)
                return
            }
            k.list(if (side == Side.INPUT) inputScroll else outputScroll, list, x, y + 12, width, height - 12, 19) { stack, idx, rx, ry, rw ->
                val isAux = isAux(side, idx)
                val hover = k.row(rx, ry, rw, 19, if (selectedSide == side && selectedIngredientIndex == idx) Toggle.ON else Toggle.OFF) { select(side, idx) }
                ClientRender.Ingredients.render(k.g, stack, rx + 1, ry + 1)
                val amount = if (stack.isFluid) fmt("%.0f mB", stack.amount) else formatNumber(stack.amount) + "x"
                k.text(ClientDialogAddons.ellipsize(k.font, stack.displayName, rw - 66 - k.font.width(amount)), rx + 20, ry + 6, Theme.TEXT)
                k.textRight(amount, rx + rw - 40, ry + 6, Theme.MUTED)
                if (isAux) {
                    k.box(rx + rw - 36, ry + 2, 32, 15, Theme.SLOT, Theme.SLOT_LINE)
                    k.textCenter(text("gui.gtcalcboard.config.override.auto"), rx + rw - 20, ry + 6, Theme.FAINT)
                } else {
                    k.button("-", rx + rw - 36, ry + 2, 14, 15) { stepAmount(side, idx, -1.0) }
                    k.button("+", rx + rw - 18, ry + 2, 14, 15) { stepAmount(side, idx, 1.0) }
                }
                if (hover && k.mouseX <= rx + rw - 40) {
                    val tooltip = arrayListOf<Component>(line(Theme.TEXT, stack.displayName), line(Theme.FAINT, stack.id.toString()), line(Theme.MUTED, amount))
                    if (isAux) tooltip.add(line(Theme.MUTED, text("gui.gtcalcboard.config.override.auxiliary_tooltip")))
                    dialog.deferredTooltip = tooltip
                }
            }
        }

        fun renderBottomBar(k: Kit, startX: Int, y: Int, width: Int) {
            val selected = selectedStack
            if (selected != null) {
                ClientRender.Ingredients.render(k.g, selected, startX + 4, y + 2)
                if (!isSelectedAuxiliary) {
                    val prefix = text("gui.gtcalcboard.config.override.amount")
                    k.text(prefix, startX + 24, y + 6, Theme.TEXT)
                    val amtBoxX = startX + 30 + k.font.width(prefix)
                    dialog.place(amountBox, amtBoxX, y + 3, AMT_BOX_W)
                    buttons(k, amountButtons, amtBoxX + AMT_BOX_W + 6, y + 3)
                }
                else { k.text(text("gui.gtcalcboard.config.override.auxiliary_notice"), startX + 24, y + 6, Theme.MUTED) }
            }
            val resetX = startX + width - RESET_W - 2
            val reset = text("gui.gtcalcboard.config.override.reset")
            if (k.button(reset, resetX, y + 2, RESET_W, 16, if (node.isManualOverride) Kit.Style.DANGER else Kit.Style.NORMAL, ::resetRecipe)) { dialog.deferredTooltip = listOf(line(Theme.TEXT, reset), line(Theme.MUTED, text("gui.gtcalcboard.config.override.reset_tooltip"))) }
            if (node.isManualOverride) k.textRight(text("gui.gtcalcboard.config.override.active_status"), resetX - 8, y + 6, Theme.SELECTED)
        }

        fun resetRecipe() {
            if (!node.resetToOriginalRecipe()) return
            selectDefaultIngredient()
            syncBoxesFromNode()
        }

        fun setDuration(ticks: Double) {
            node.overrideDurationTicks(ticks)
            setQuietly(durationBox, formatNumber(ticks))
        }

        fun setPower(eut: Double) {
            node.overrideBaseEUt(eut, if (node.isGenerator) Toggle.ON else Toggle.OFF)
            setQuietly(powerBox, formatNumber(eut))
        }

        fun select(side: Side, idx: Int) {
            selectedSide = side
            selectedIngredientIndex = idx
            syncAmountBox()
        }

        /** +/- one item, or 100 mB for fluids; also selects that ingredient. Only offered for non-auxiliary stacks. */
        fun stepAmount(side: Side, idx: Int, step: Double) {
            val stack = (if (side == Side.INPUT) node.inputs else node.outputs)[idx]
            overrideAmount(side, idx, Math.max(if (stack.isFluid) 1.0 else 0.01, stack.amount + (if (stack.isFluid) step * 100.0 else step)))
            select(side, idx)
        }

        fun scaleSelectedAmount(factor: Double) {
            overrideAmount(selectedSide, selectedIngredientIndex, Math.max(EPS, selectedStack!!.amount * factor))
            syncAmountBox()
        }

        companion object {
            const val DUR_BOX_W = 34
            const val PWR_BOX_W = 36
            const val GEN_W = 56
            const val AMT_BOX_W = 42
            const val RESET_W = 104

            fun buttons(k: Kit, btns: List<Btn>, x: Int, y: Int) {
                var bx = x
                for (b in btns) {
                    k.button(b.label, bx, y, b.w, 14, b.action)
                    bx += b.w + 2
                }
            }

            fun formatNumber(v: Double) = fmt(if (v == Math.floor(v)) "%.0f" else "%.2f", v)
        }
    }

    /** Star Technology threading helixes: helix counts on the left, stat allocation on the right. */
    class ThreadingHelix(val dialog: ClientDialogMachine) {
        data class HelixStat(val key: String, val value: (CoreModelTypes.ThreadingHelix) -> Int)
        /** A stat that general points can be assigned to. */
        data class Allocation(val labelKey: String, val effect: (CompatStarTech.ThreadingConfig) -> String, val points: (CompatStarTech.ThreadingConfig) -> Int, val setPoints: (CompatStarTech.ThreadingConfig, Int) -> Unit)
        var selectedTab = TABS[0]

        fun draw(k: Kit, node: CoreModelNode, startX: Int, startY: Int, width: Int, height: Int) {
            val font = k.font
            val cfg = CompatStarTech.Threading.getThreadingConfig(node)
            val maxHelix = CoreCatalogMultiblocks.getMaxHelixCount(node)
            if (maxHelix > 0) cfg.maxHelixCapacity = maxHelix
            k.panel(startX, startY, LEFT_W, height)
            val tabW = LEFT_W / 4
            for ((i, tab) in TABS.withIndex()) {
                val name = lower(tab.name)
                if (k.tab(text("gui.gtcalcboard.threading.tab.$name"), startX + i * tabW, startY, if (i == 3) LEFT_W - 3 * tabW else tabW, 14, if (selectedTab == tab) Toggle.ON else Toggle.OFF) { selectedTab = tab }) { dialog.deferredTooltip = listOf(line(Theme.TEXT, text("gui.gtcalcboard.threading.cat.$name"))) }
            }
            val maxTextW = LEFT_W - 76
            val btnX = startX + LEFT_W - 68
            var rowY = startY + 18
            for (helix in CoreModelTypes.ThreadingHelix.entries) {
                if (helix.category != selectedTab) continue
                val count = cfg.getHelixCount(helix)
                k.text(ClientDialogAddons.ellipsize(font, helix.displayName.string, maxTextW), startX + 4, rowY + 3, Theme.TEXT)
                k.text(ClientDialogAddons.ellipsize(font, HELIX_STATS.filter { it.value(helix) > 0 }.joinToString(" ") { "+" + it.value(helix) + " " + text(it.key) }, maxTextW), startX + 4, rowY + 15, Theme.MUTED)
                val btnY = rowY + 6
                k.button("-", btnX, btnY, 14, 14) { addHelix(node, cfg, helix, -1) }
                k.textCenter(count.toString(), btnX + 22, btnY + 3, if (count > 0) Theme.POWER else Theme.MUTED)
                k.button("+", btnX + 30, btnY, 14, 14) { addHelix(node, cfg, helix, 1) }
                k.button("+10", btnX + 46, btnY, 20, 14) { addHelix(node, cfg, helix, 10) }
                if (k.hover(startX, rowY, btnX - startX - 1, ROW_HEIGHT - 1)) dialog.deferredTooltip = listOf(line(Theme.TEXT, helix.displayName.string)) + HELIX_STATS.filter { it.value(helix) > 0 }.map { line(Theme.MUTED, text(it.key) + ": +" + it.value(helix)) }
                rowY += ROW_HEIGHT
            }
            val helixCapStr = if (maxHelix > 0) text("gui.gtcalcboard.threading.helixes_cap", cfg.totalHelixCount, maxHelix) else text("gui.gtcalcboard.threading.helixes_count", cfg.totalHelixCount)
            k.text(font.plainSubstrByWidth(helixCapStr, LEFT_W - 8), startX + 4, startY + height - 22, Theme.TEXT)
            k.text(font.plainSubstrByWidth(text("gui.gtcalcboard.threading.base_stats", cfg.baseSpeed, cfg.baseEfficiency, cfg.baseParallels, cfg.baseThreading), LEFT_W - 8), startX + 4, startY + height - 11, Theme.MUTED)
            val rightX = startX + LEFT_W + PANEL_GAP
            val rightW = width - LEFT_W - PANEL_GAP
            k.panel(rightX, startY, rightW, height)
            k.text(font.plainSubstrByWidth(text("gui.gtcalcboard.threading.stat.generalis", cfg.remainingGeneral, cfg.baseGeneral), rightW - 8), rightX + 4, startY + 4, Theme.TEXT)
            for ((r, a) in ALLOCATIONS.withIndex()) {
                val ry = startY + 16 + r * 22
                k.text(text(a.labelKey) + " (+" + a.points(cfg) + ")", rightX + 4, ry + 1, Theme.TEXT)
                k.text(a.effect(cfg), rightX + 4, ry + 10, Theme.MUTED)
                var bx = rightX + rightW - 72
                for ((b, step) in ALLOC_STEPS.withIndex()) {
                    k.button((if (step > 0) "+" else "") + step, bx, ry + 2, ALLOC_W[b], 14) {
                        val cur = a.points(cfg)
                        a.setPoints(cfg, if (step < 0) Math.max(0, cur + step) else cur + Math.min(step, cfg.remainingGeneral))
                    }
                    bx += ALLOC_W[b] + 2
                }
            }
            var curBtnX = rightX + 4
            for ((i, action) in ACTIONS.withIndex()) {
                val label = text("gui.gtcalcboard.threading.btn.$action")
                val w = font.width(label) + 8
                // Max speed / efficiency / parallels: the first three allocations
                val a = if (i == 0) null else ALLOCATIONS[i - 1]
                k.button(label, curBtnX, startY + height - 15, w, 14, if (a == null) Runnable { cfg.reset() } else Runnable { a.setPoints(cfg, a.points(cfg) + cfg.remainingGeneral) })
                curBtnX += w + 4
            }
        }

        companion object {
            const val LEFT_W = 212
            const val PANEL_GAP = 6
            const val ROW_HEIGHT = 28
            /** One tab per helix family; label key threading.tab.NAME, tooltip key threading.cat.NAME. */
            val TABS = CoreModelTypes.ThreadingHelix.Category.entries
            val HELIX_STATS = listOf(HelixStat("gui.gtcalcboard.threading.stat.gen") { it.general }, HelixStat("gui.gtcalcboard.threading.stat.spd") { it.speed }, HelixStat("gui.gtcalcboard.threading.stat.eff") { it.efficiency }, HelixStat("gui.gtcalcboard.threading.stat.par") { it.parallels }, HelixStat("gui.gtcalcboard.threading.stat.thrd") { it.threading })
            val ALLOCATIONS = listOf(Allocation("gui.gtcalcboard.threading.stat.velocitas", { c -> text("gui.gtcalcboard.threading.effect.speed", fmt("%.2f", c.calculateDurationMultiplier()), fmt("%.1f", 1.0 / Math.max(0.001, c.calculateDurationMultiplier()))) }, { it.assignedSpeed }, CompatStarTech.ThreadingConfig::setAssignedSpeed), Allocation("gui.gtcalcboard.threading.stat.efficienta", { c -> text("gui.gtcalcboard.threading.effect.efficiency", fmt("%.2f", c.calculateEnergyMultiplier()), fmt("%.0f", c.calculateEnergyMultiplier() * 100.0)) }, { it.assignedEfficiency }, CompatStarTech.ThreadingConfig::setAssignedEfficiency), Allocation("gui.gtcalcboard.threading.stat.parallelismus", { c -> text("gui.gtcalcboard.threading.effect.parallels", c.effectiveParallels, fmt("%.0f", (Math.sqrt(c.effectiveParallels.toDouble()) - 1.0) * 100.0)) }, { it.assignedParallels }, CompatStarTech.ThreadingConfig::setAssignedParallels), Allocation("gui.gtcalcboard.threading.stat.filum", { c -> text("gui.gtcalcboard.threading.effect.threads", c.effectiveThreads) }, { it.assignedThreading }, CompatStarTech.ThreadingConfig::setAssignedThreading))
            val ALLOC_STEPS = listOf(-10, -1, 1, 10)
            val ALLOC_W = listOf(16, 14, 14, 20)
            /** Bottom buttons (threading.btn.NAME): reset, then put all free points into speed, efficiency or parallels. */
            val ACTIONS = listOf("reset", "max_spd", "max_eff", "max_par")

            /** Changes a helix count and keeps the add-on tray in step. */
            fun addHelix(node: CoreModelNode, cfg: CompatStarTech.ThreadingConfig, helix: CoreModelTypes.ThreadingHelix, by: Int) {
                cfg.addHelixCount(helix, by)
                CompatStarTech.syncThreadingAddons(node)
            }
        }
    }
}
