package com.gregsheet.client
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientDialogMachine.Companion.line
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.*
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Grows
import com.gregsheet.core.*
import java.util.function.DoubleConsumer
import kotlin.math.pow
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
/** Special lower-body views of the machine settings dialog, drawn with the dialog's Kit. */
object ClientDialogMachineViews {
    /** Star Technology Bacterial Hydrocarbon Harvester: production and metabolism tiers. */
    object Bacteria {
        const val LEFT_W = 210
        data class Preset(val key: String, val style: Kit.Style, val prod: Int, val meta: Int)
        val PRESETS = listOf(Preset("gui.gregsheet.bacteria_stats.preset_perfect", Kit.Style.PRIMARY, 5, 1),
            Preset("gui.gregsheet.bacteria_stats.preset_default", Kit.Style.NORMAL, 5, 5),
            Preset("gui.gregsheet.bacteria_stats.preset_initial", Kit.Style.NORMAL, 1, 5))

        fun draw(k: Kit, node: CoreModelNode, b: Box) {
            val (startX, startY, width, height) = b
            val x = startX
            val prod = CompatStarTech.Bacteria.getProduction(node)
            val meta = CompatStarTech.Bacteria.getMetabolism(node)
            k.heading(tr("bacteria_stats.title"), x, startY + 6)
            statControl(k, "gui.gregsheet.bacteria_stats.production", prod, ON, x, startY + 20) { setStats(node, it, meta) }
            k.text(tr("bacteria_stats.production_desc", fmt("%,dx", prod)), x, startY + 37, Theme.MUTED)
            statControl(k, "gui.gregsheet.bacteria_stats.metabolism", meta, OFF, x, startY + 50) { setStats(node, prod, it) }
            val saving = if (meta == 5) "" else fmt(" (-%.1f%%)", 100.0 - 100.0 / (1 shl (5 - meta)))
            k.text(fmt("%s: %d, %s: %,d mB%s", tr("bacteria_stats.sugar"), 1 shl meta, tr("bacteria_stats.biomass"), 100L shl meta, saving), x, startY + 67,
                Theme.MUTED)
            k.heading(tr("bacteria_stats.presets"), x, startY + 82)
            for ((i, p) in PRESETS.withIndex()) k.button(text(p.key), x, startY + 93 + i * 12, LEFT_W - 12, 11, p.style) { setStats(node, p.prod, p.meta) }
            // The preview on the right: what the harvester takes and makes at these stats.
            val px = startX + LEFT_W + 4
            val pw = width - LEFT_W - 4
            k.g.fill(px, startY, px + 1, startY + height, Theme.LINE)
            k.heading(tr("bacteria_stats.preview_title"), px + 6, startY + 6)
            k.text("8.0s (160t) | ZPM 65.5k EU/t", px + 6, startY + 18, Theme.MUTED)
            val cy = drawStacks(k, "gui.gregsheet.bacteria_stats.inputs_header", node.projectedInputs, px + 6, startY + 34, pw - 12)
            drawStacks(k, "gui.gregsheet.bacteria_stats.outputs_header", node.projectedOutputs, px + 6, cy + 5, pw - 12)
        }

        fun statControl(k: Kit, titleKey: String, stat: Int, highIsGood: Toggle, x: Int, y: Int, set: (Int) -> Unit) {
            k.text(text(titleKey), x, y + 3, Theme.TEXT)
            k.button("-", x + 66, y, 16, 14) { set(stat - 1) }
            k.textCenter("$stat / 5", x + 99, y + 3, Theme.TEXT)
            k.button("+", x + 116, y, 16, 14) { set(stat + 1) }
            drawStat(k, stat, highIsGood, x + 140, y + 3)
        }

        /** A header and one line per stack; returns the y below the list. */
        fun drawStacks(k: Kit, headerKey: String, list: List<Ports.Projected>, x: Int, y: Int, w: Int): Int {
            k.heading(text(headerKey), x, y)
            var rowY = y
            for (p in list) {
                val stack = p.stack
                rowY += 11
                val amount = fmt("%,.0f%s", stack.amount, if (stack.isFluid) " mB" else "x")
                k.text(ClientDialogAddons.ellipsize(stack.displayName, w - 14 - font.width(amount)), x + 6, rowY, Theme.TEXT)
                k.textRight(amount, x + w, rowY, Theme.MUTED)
            }
            return rowY + 11
        }

        fun setStats(node: CoreModelNode, prod: Int, meta: Int) {
            CompatStarTech.Bacteria.setProduction(node, prod)
            CompatStarTech.Bacteria.setMetabolism(node, meta)
            node.syncProjectedPorts()
        }

        /** A stat of 1 to 5 as five small squares, green when it is good and red when it is bad. */
        fun drawStat(k: Kit, stat: Int, highIsGood: Toggle, x: Int, y: Int) {
            val good = if (highIsGood == ON) stat else 6 - stat
            val color = when {
                good >= 4 -> Theme.POWER
                good == 3 -> Theme.SELECTED
                else -> Theme.PROBLEM
            }
            for (i in 0 until 5) k.box(x + i * 10, y, 8, 8, if (i < stat) color else Theme.SLOT, if (i < stat) color else Theme.SLOT_LINE)
        }
    }

    /** GregTech Modular Combustion Frame: coolant, module slots and presets. */
    class Mcf(val dialog: ClientDialogMachine) {
        val scroll = ClientDialog.Scroll()

        fun draw(k: Kit, node: CoreModelNode, b: Box) {
            val (startX, startY, width, height) = b
            val cfg = CompatGregtechMultiblocks.Mcf.SlotConfig.readFromNode(node)
            renderLeftPanel(k, node, cfg.activeSlotCount, startX, startY, height)
            val rightX = startX + LEFT_W + 4
            val rightW = width - LEFT_W - 4
            renderSlotRows(k, node, cfg, rightX, startY, rightW, height)
            k.button(tr("mcf.preset_8x_ucm"), rightX + 4, startY + 3, 86, 13) { edit(node) { it.fillAll(CompatGregtechMultiblocks.Mcf.ModuleType.UCM) } }
            k.button(tr("mcf.preset_8x_scm"), rightX + 94, startY + 3, 86, 13) { edit(node) { it.fillAll(CompatGregtechMultiblocks.Mcf.ModuleType.SCM) } }
            k.button(tr("mcf.preset_clear"), rightX + 184, startY + 3, 64, 13) { edit(node) { it.clearAll() } }
        }

        fun renderSlotRows(k: Kit, node: CoreModelNode, cfg: CompatGregtechMultiblocks.Mcf.SlotConfig, rightX: Int, startY: Int, rightW: Int, height: Int) {
            k.list(scroll, cfg.slots.asList(), rightX + 2, startY + 19, rightW - 4, height - 21, 14) { slot, idx, rx, rowY, rw ->
                val typeX = rx + 36
                val fuelX = typeX + 71
                val oxX = fuelX + 97
                k.g.fill(rx + 2, rowY, rx + rw - 2, rowY + 13, if (slot.enabled == ON) Theme.CARD else Theme.PANEL)
                k.checkbox("#" + (idx + 1), rx, rowY, 34, 13, slot.enabled) { edit(node) { it.getSlot(idx).enabled = it.getSlot(idx).enabled.other() } }
                k.button(font.plainSubstrByWidth(slot.moduleType.displayName, 66), typeX, rowY + 1, 68, 11) {
                    editSlot(node, idx) { it.moduleType = if (dialog.button == 1) previous(it.moduleType) else it.moduleType.next() }
                }
                val fuelHover = k.button(font.plainSubstrByWidth(slot.fuel.displayName, 92), fuelX, rowY + 1, 94, 11) {
                    editSlot(node, idx) { it.fuel = it.moduleType.stepFuel(it.fuel, if (dialog.button == 1) -1 else 1) }
                }
                k.choice(tr("mcf.oxidizer_amps", if (slot.oxidizerBoosted == ON) slot.moduleType.boostAmps else slot.moduleType.baseAmps), oxX, rowY + 1,
                    rx + rw - 4 - oxX, 11, slot.oxidizerBoosted) {
                    editSlot(node, idx) { it.oxidizerBoosted = it.oxidizerBoosted.other() }
                }
                if (slot.enabled == ON && fuelHover) {
                    val demandPerTick = (slot.moduleType.tier.voltage.toDouble() * (if (slot.oxidizerBoosted == ON) 2.0 else 1.0)) / slot.fuel.energyPerMb
                    dialog.deferredTooltip = listOf(line(Theme.TEXT, slot.fuel.displayName),
                        line(Theme.MUTED, tr("mcf.coolant_demand", fmt("%.2f mB/t (%.1f mB/s)", demandPerTick, demandPerTick * TICKS_PER_SECOND))))
                }
            }
        }

        companion object {
            const val LEFT_W = 168

            fun renderLeftPanel(k: Kit, node: CoreModelNode, activeModules: Int, startX: Int, startY: Int, height: Int) {
                val x = startX
                val w = LEFT_W - 8
                k.heading(tr("mcf.cooling_boost"), x, startY + 4)
                val currentCoolant = CompatGregtechCombustion.getMCFCoolantType(node)
                for (coolant in CompatGregtechCombustion.Coolant.entries) {
                    k.choice(text(coolant.key), x, startY + 16 + coolant.ordinal * 15, w, 13, toggle(coolant == currentCoolant)) {
                        CompatGregtechCombustion.setMCFCoolantType(node, coolant)
                    }
                }
                val demandText = if (currentCoolant == CompatGregtechCombustion.Coolant.NONE) "0 B/hr"
                    else fmt("%,d B/hr (%.1f mB/s)", activeModules.toLong() * 500, CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node))
                k.text(font.plainSubstrByWidth(tr("mcf.coolant_demand", demandText), w), x, startY + 62, Theme.MUTED)
                k.g.fill(x, startY + 75, startX + LEFT_W - 4, startY + 76, Theme.LINE)
                val totalPower = CompatGregtechCombustion.computeMCFTotalPower(node)
                k.text(tr("mcf.net_generation", fmt("%,d EU/t", totalPower.toLong())), x, startY + 79, Theme.POWER)
                k.text(CompatGregtechCombustion.getLaserHatchRecommendation(totalPower).label, x, startY + 91, Theme.MUTED)
                k.text(font.plainSubstrByWidth(tr("mcf.bom_summary", activeModules), w), x, startY + 103, Theme.MUTED)
                var fy = startY + 115
                for ((fuel, demand) in CompatGregtechCombustion.getMCFFuelDemandMbPerSec(node)) {
                    if (fy + 10 > startY + height) break
                    k.text(font.plainSubstrByWidth(fmt("%s: %.1f mB/t", fuel.displayName, demand / 20.0), w), x, fy, Theme.INPUT)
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
                    it.getSlot(i).enabled = ON
                }
            }

            fun previous(current: CompatGregtechMultiblocks.Mcf.ModuleType) =
                CompatGregtechMultiblocks.Mcf.ModuleType.entries.let { it[(current.ordinal - 1 + it.size) % it.size] }
        }
    }

    /**
     * The multiblock the way it is built: a block of letters per layer, the lowest first, and what each letter may be. Hovering a letter or its legend row
     * lights both. Beside the pop-up, where the window has room, stands the same in 3D: its blocks light up with their letter, and the other way round.
     * A card with several machines has a choice above the layers: with shared walls all of them are drawn as one.
     */
    class Structure(val dialog: ClientDialogMachine) {
        val scroll = ClientDialog.Scroll()
        /** The letter under the mouse last frame, or null. */
        var lit: Char? = null
        /** The machine in 3D, or all of them with shared walls ([picture]), made once for each machine or build shown ([modelOf]); null when there is none. */
        var model: CompatGregtechMultiblocks.Model? = null
        var picture: CompatGregtechWalls.Picture? = null
        var modelOf: Any? = null
        /** Whether the mouse holds the model, to turn it. */
        var held = OFF
        /** The card's machines with shared walls, for each way to share them, and what that was worked out from. */
        var joined = mapOf<Walls, CompatGregtechWalls.Joined>()
        var joinedOf = listOf<Any?>()

        /** Separate, One Row, Two Rows, and what the one under the mouse, or else the picked one, saves and asks for. */
        fun drawWalls(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
            var cx = k.text(tr("structure.walls"), x, y + 4, Theme.MUTED) + 6
            var told = node.walls
            for (way in listOf(null) + joined.keys) {
                val name = tr("structure.walls_" + (way?.let { lower(it.name) } ?: "separate"))
                val cw = font.width(name) + 12
                val hover = k.choice(name, cx, y, cw, 16, toggle(node.walls == way)) {
                    node.walls = way
                    scroll.toTop()
                    dialog.changed()
                }
                if (hover) told = way
                cx += cw + 2
            }
            val all = joined[told] ?: return
            cx = k.text(tr("structure.walls_save", all.saves), cx + 6, y + 4, Theme.POWER) + 12
            val double = all.hatches.double.values.sum()
            if (double > 0) k.text(k.fit(tr("structure.walls_double", double), x + w - cx), cx, y + 4, Theme.CAUTION)
        }

        fun draw(k: Kit, node: CoreModelNode, b: Box) {
            val single = CompatGregtechMultiblocks.Patterns.plan(node.machineIcon) ?: return
            val count = dialog.parent.graph.toBuild(node)
            val from = listOf(node.machineIcon, count, node.addons.map { it.id }, CoreCatalogParts.Structures.STRUCTURES.size)
            if (from != joinedOf) {
                joinedOf = from
                joined = CompatGregtechWalls.choices(node, count)
            }
            if (joined.isNotEmpty()) drawWalls(k, node, b.x, b.y, b.width)
            val plan = joined[node.walls]?.plan ?: single
            val (x, y, w, h) = if (joined.isEmpty()) b else Box(b.x, b.y + 22, b.width, b.height - 22)
            val roles = plan.legend.associate { it.letter to it.role }
            val legendW = Math.min(300, w / 2)
            var hovered = drawModel(k, node.machineIcon!!, single)
            val rows = plan.layers[0].size
            val columns = plan.layers[0][0].length
            val repeats = plan.repeats.mapValues { (_, times) -> "×${times.first}–${times.last}" }
            val repeatW = repeats.values.maxOfOrNull { font.width(it) + 14 } ?: 0
            // A layer's width and height with its number above it, and how many stand side by side
            fun layerW(size: Int) = if (plan.grows == Grows.ROWS) columns * CELL_W * size + repeatW else Math.max(columns * CELL_W * size, repeatW)
            fun layerH(size: Int) = 11 + rows * CELL_H * size + if (plan.grows == Grows.COLUMNS && repeats.isNotEmpty()) 10 else 0
            // A long row of machines takes the whole width, with the legend under it
            val beside = layerW(1) <= w - legendW - 16
            val room = if (beside) w - legendW - 16 else w - 8
            fun perRow(size: Int) = (room + 12) / (layerW(size) + 12)
            // Twice as big when all layers then fit without scrolling
            val size = if (perRow(2) > 0 && 14 + (plan.layers.size + perRow(2) - 1) / perRow(2) * (layerH(2) + 8) <= h) 2 else 1
            val cellW = CELL_W * size
            val cellH = CELL_H * size
            k.area(scroll, x, y, w, h, 12) { top ->
                val order = tr(if (node.walls == Walls.TWO_ROWS && plan !== single) "structure.order_two_rows" else "structure.order")
                k.text(ClientDialogAddons.ellipsize(order, room), x, top, Theme.FAINT)
                val side = Math.max(1, perRow(size))
                for ((i, layer) in plan.layers.withIndex()) {
                    val sx = x + i % side * (layerW(size) + 12)
                    val sy = top + 14 + i / side * (layerH(size) + 8)
                    k.text("${i + 1}" + if (plan.grows == Grows.LAYERS && i in repeats) " ${repeats[i]}" else "", sx, sy, Theme.FAINT)
                    for ((r, row) in layer.withIndex()) {
                        for ((c, ch) in row.withIndex()) {
                            if (ch == ' ') continue
                            val cx = sx + c * cellW
                            val cy = sy + 11 + r * cellH
                            if (ch == lit) k.g.fill(cx, cy, cx + cellW, cy + cellH, Theme.CARD_LINE)
                            if (k.hover(cx, cy, cellW, cellH)) hovered = ch
                            k.g.at(cx, cy, size.toFloat()) { k.textCenter(ch.toString(), CELL_W / 2 + 1, 1, color(roles[ch])) }
                        }
                    }
                    for ((n, times) in repeats) {
                        if (plan.grows == Grows.ROWS) k.text(times, sx + columns * cellW + 4, sy + 11 + n * cellH + (cellH - 8) / 2, Theme.FAINT)
                        if (plan.grows == Grows.COLUMNS) k.textCenter(times, sx + n * cellW + cellW / 2, sy + 12 + rows * cellH, Theme.FAINT)
                    }
                }
                val end = top + 14 + (plan.layers.size + side - 1) / side * (layerH(size) + 8)
                val lx = if (beside) x + room + 8 else x
                var ly = if (beside) top else end
                for (l in plan.legend) {
                    val lines = describe(l)
                    val lh = Math.max(20, lines.size * 10 + 6)
                    if (l.letter == lit) k.g.fill(lx, ly, lx + legendW, ly + lh, Theme.CARD_LINE)
                    // In a big multiblock the letter's row here can be scrolled out of view
                    if (l.letter == lit && (ly + lh <= y || ly >= y + h)) dialog.deferredTooltip = lines.map { line(Theme.TEXT, it) }
                    if (k.hover(lx, ly, legendW, lh)) hovered = l.letter
                    k.text(l.letter.toString(), lx + 3, ly + 6, color(l.role))
                    ClientDialogAddons.renderItem(k, l.icon, lx + 12, ly + 2)
                    k.textRight("${l.count}", lx + legendW - 3, ly + 6, Theme.FAINT)
                    for ((i, t) in lines.withIndex()) {
                        k.text(ClientDialogAddons.ellipsize(t, legendW - 58), lx + 32, ly + 6 + i * 10, if (i == 0) Theme.TEXT else Theme.MUTED)
                    }
                    ly += lh + 2
                }
                Math.max(end, ly)
            }
            lit = hovered
        }

        /** To the right of the pop-up, so that nothing in it moves; left out when the window is too narrow. Returns the letter of the block under the mouse. */
        fun drawModel(k: Kit, machine: ResourceLocation, plan: CompatGregtechMultiblocks.Patterns.Plan): Char? {
            val f = dialog.frame(0.0, 0.0)
            val x = f.x + f.w + 8
            val size = Math.min(MODEL_SIZE, dialog.parent.width - 8 - x)
            if (size < MODEL_MIN) return null
            val all = joined[dialog.node!!.walls]
            if (modelOf != (all ?: machine)) {
                val before = model
                closeModel()
                modelOf = all ?: machine
                // GregTech's preview may lack this size of it: then one machine is shown
                picture = all?.let { attempt { CompatGregtechWalls.Picture(it) } }
                model = picture?.model ?: CompatGregtechMultiblocks.Model.of(machine, plan)
                if (before != null) model?.run {
                    turn = before.turn
                    tilt = before.tilt
                    zoom = before.zoom
                }
            }
            val shown = model ?: return null
            k.panel(x, f.y, size, size + 12)
            val hover = k.hit(x, f.y, size, size + 12) { held = ON }
            if (hover) dialog.wheel = DoubleConsumer { shown.zoom *= 1.15.pow(it) }
            shown.lit = lit
            shown.draw(k.g, x + 1, f.y + 1, size - 2)
            k.textCenter(tr("structure.model"), x + size / 2, f.y + size, Theme.FAINT)
            val half = size / 2.0
            return if (hover && held == OFF) shown.letterAt((k.mouseX - x) / half - 1, 1 - (k.mouseY - f.y) / half) else null
        }

        /** Turns the model if the mouse holds it. */
        fun drag(mouse: Mouse): Boolean {
            val shown = model
            if (held == OFF || shown == null) return false
            shown.turn += mouse.dragX
            shown.tilt += mouse.dragY
            return true
        }

        fun closeModel() {
            picture?.close() ?: model?.close()
            picture = null
            model = null
            modelOf = null
        }

        fun color(role: CompatGregtechMultiblocks.Patterns.Role?) = when (role) {
            CompatGregtechMultiblocks.Patterns.Role.CONTROLLER -> Theme.SELECTED
            CompatGregtechMultiblocks.Patterns.Role.HATCH, CompatGregtechMultiblocks.Patterns.Role.PART -> Theme.INPUT
            CompatGregtechMultiblocks.Patterns.Role.COIL -> Theme.OUTPUT
            CompatGregtechMultiblocks.Patterns.Role.CASING -> Theme.TEXT
            else -> Theme.FAINT
        }

        companion object {
            const val CELL_W = 7
            const val CELL_H = 9
            const val MODEL_SIZE = 240
            const val MODEL_MIN = 80

            /** One line per choice: block names, or hatch kinds, with GregTech's limits; the first choice of a coil letter reads "Heating coil". */
            fun describe(l: CompatGregtechMultiblocks.Patterns.Legend): List<String> {
                if (l.role == CompatGregtechMultiblocks.Patterns.Role.AIR) return listOf(tr("structure.air"))
                if (l.role == CompatGregtechMultiblocks.Patterns.Role.CONTROLLER) {
                    return listOf(l.choices.firstOrNull()?.names?.firstOrNull().orEmpty(), tr("structure.controller"))
                }
                return l.choices.mapIndexed { i, c ->
                    val limit = when {
                        c.min > 0 && c.min == c.max -> tr("structure.exactly", c.min)
                        c.min > 0 && c.max > 0 -> tr("structure.range", c.min, c.max)
                        c.max > 0 -> tr("structure.max", c.max)
                        c.min > 0 -> tr("structure.at_least", c.min)
                        else -> ""
                    }
                    (if (i > 0) tr("structure.or") + " " else "") + name(l, c) + (if (limit.isEmpty()) "" else " ($limit)")
                }
            }

            fun name(l: CompatGregtechMultiblocks.Patterns.Legend, c: CompatGregtechMultiblocks.Patterns.Choice) = when {
                l.role == CompatGregtechMultiblocks.Patterns.Role.COIL && c.names.size > 1 -> tr("structure.coil")
                c.names.isEmpty() -> c.abilities.joinToString(" / ") { ability(it) }
                else -> c.names.take(2).joinToString(", ") + if (c.names.size > 2) " +${c.names.size - 2}" else ""
            }

            /** "IMPORT_ITEMS" reads "Input bus"; kinds without a name of ours are written out. */
            fun ability(name: String) = ("gui.gregsheet.structure.ability." + lower(name)).let { key ->
                if (net.minecraft.client.resources.language.I18n.exists(key)) text(key) else CoreCatalogParts.Structures.formatMachineName(lower(name))
            }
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
        var isSyncing = OFF
        val durationButtons = listOf(Btn("-20t", 24) { setDuration(Math.max(1.0, node.baseDurationTicks - 20.0)) },
            Btn("+20t", 24) { setDuration(Math.max(1.0, node.baseDurationTicks + 20.0)) }, Btn("1s", 18) { setDuration(20.0) },
            Btn("5s", 18) { setDuration(100.0) })
        val powerButtons = listOf(Btn("0", 14) { setPower(0.0) }, Btn("32", 18) { setPower(32.0) }, Btn("128", 22) { setPower(128.0) },
            Btn("512", 22) { setPower(512.0) })
        val amountButtons = listOf(Btn("-1", 16) { stepAmount(selectedSide, selectedIngredientIndex, -1.0) },
            Btn("+1", 16) { stepAmount(selectedSide, selectedIngredientIndex, 1.0) }, Btn("/2", 16) { scaleSelectedAmount(0.5) },
            Btn("x2", 16) { scaleSelectedAmount(2.0) })
        val durationBox = numberBox(DUR_BOX_W, 8, "gui.gregsheet.config.override.duration", OFF) { node.overrideDurationTicks(it) }
        val powerBox = numberBox(PWR_BOX_W, 10, "gui.gregsheet.config.override.power", ON) { node.overrideBaseEUt(it, toggle(node.isGenerator)) }
        val amountBox = numberBox(AMT_BOX_W, 10, "gui.gregsheet.config.override.amount", OFF) {
            if (selectedIngredientIndex >= 0 && !isSelectedAuxiliary) overrideAmount(selectedSide, selectedIngredientIndex, it)
        }

        /** A number box that applies what is typed, if it is a number above zero (or zero itself when allowed). */
        fun numberBox(w: Int, maxLength: Int, key: String, allowZero: Toggle,
            onValue: (Double) -> Unit) = EditBox(font, 0, 0, w, 14, Component.translatable(key)).apply {
            setMaxLength(maxLength)
            setResponder { typed ->
                if (isSyncing == ON) return@setResponder
                try {
                    val v = typed.trim().toDouble()
                    if (!(v > 0.0 || (allowZero == ON && v == 0.0))) return@setResponder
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
            isSyncing = ON
            box.value = value
            isSyncing = OFF
        }

        val selectedStack get() = node.slots(selectedSide).getOrNull(selectedIngredientIndex)
        fun isAux(side: Side, idx: Int) = node.isAuxiliaryPort(side, idx)
        val isSelectedAuxiliary get() = selectedIngredientIndex >= 0 && isAux(selectedSide, selectedIngredientIndex)

        fun overrideAmount(side: Side, idx: Int, amount: Double) {
            if (side == Side.INPUT) node.overrideInputAmount(idx, amount)
            else node.overrideOutputAmount(idx, amount)
        }

        fun draw(k: Kit, b: Box) {
            val (startX, startY, width, height) = b
            renderHeaderControls(k, startX, startY, width)
            val colW = (width - 8) / 2
            renderIngredientList(k, startX, startY + 24, colW, height - 52, Side.INPUT)
            renderIngredientList(k, startX + colW + 8, startY + 24, colW, height - 52, Side.OUTPUT)
            renderBottomBar(k, startX, startY + height - 26, width)
        }

        fun renderHeaderControls(k: Kit, startX: Int, startY: Int, width: Int) {
            val by = startY + 2
            val ty = startY + 4
            val durLabel = tr("config.override.duration")
            val secStr = fmt("%.2fs", node.baseDurationTicks / TICKS_PER_SECOND)
            k.text(durLabel, startX + 4, ty, Theme.TEXT)
            val durBoxX = startX + 8 + font.width(durLabel)
            dialog.place(durationBox, durBoxX, by, DUR_BOX_W)
            val secX = durBoxX + DUR_BOX_W + 4
            k.text(secStr, secX, ty, Theme.MUTED)
            buttons(k, durationButtons, secX + font.width(secStr) + 6, by)
            val pwrLabel = tr("config.override.power")
            val pwrX = startX + (width - 8) / 2 + 8
            k.text(pwrLabel, pwrX, ty, Theme.TEXT)
            val pwrBoxX = pwrX + 6 + font.width(pwrLabel)
            dialog.place(powerBox, pwrBoxX, by, PWR_BOX_W)
            val genX = pwrBoxX + PWR_BOX_W + 4
            val gen = toggle(node.isGenerator)
            k.choice(tr(if (gen == ON) "config.override.generator" else "config.override.consumer"), genX, by, GEN_W, 14, gen) {
                node.overrideBaseEUt(node.baseEUt, toggle(!node.isGenerator))
            }
            buttons(k, powerButtons, genX + GEN_W + 4, by)
        }

        fun renderIngredientList(k: Kit, x: Int, y: Int, width: Int, height: Int, side: Side) {
            k.heading(tr(if (side == Side.INPUT) "config.override.inputs" else "config.override.outputs"), x + 2, y + 2)
            val list = node.slots(side)
            if (list.isEmpty()) {
                k.text(tr(if (side == Side.INPUT) "config.override.no_inputs" else "config.override.no_outputs"), x + 4, y + 18, Theme.FAINT)
                return
            }
            k.list(if (side == Side.INPUT) inputScroll else outputScroll, list, x, y + 12, width, height - 12, 19) { stack, idx, rx, ry, rw ->
                val isAux = isAux(side, idx)
                val hover = k.row(rx, ry, rw, 19, toggle(selectedSide == side && selectedIngredientIndex == idx)) { select(side, idx) }
                ClientRender.Ingredients.render(k.g, stack, rx + 1, ry + 1)
                val amount = if (stack.isFluid) fmt("%.0f mB", stack.amount) else formatNumber(stack.amount) + "x"
                k.text(ClientDialogAddons.ellipsize(stack.displayName, rw - 66 - font.width(amount)), rx + 20, ry + 6, Theme.TEXT)
                k.textRight(amount, rx + rw - 40, ry + 6, Theme.MUTED)
                if (isAux) {
                    k.box(rx + rw - 36, ry + 2, 32, 15, Theme.SLOT, Theme.SLOT_LINE)
                    k.textCenter(tr("config.override.auto"), rx + rw - 20, ry + 6, Theme.FAINT)
                } else {
                    k.button("-", rx + rw - 36, ry + 2, 14, 15) { stepAmount(side, idx, -1.0) }
                    k.button("+", rx + rw - 18, ry + 2, 14, 15) { stepAmount(side, idx, 1.0) }
                }
                if (hover && k.mouseX <= rx + rw - 40) {
                    val tooltip = arrayListOf<Component>(line(Theme.TEXT, stack.displayName), line(Theme.FAINT, stack.id.toString()), line(Theme.MUTED, amount))
                    if (isAux) tooltip.add(line(Theme.MUTED, tr("config.override.auxiliary_tooltip")))
                    dialog.deferredTooltip = tooltip
                }
            }
        }

        fun renderBottomBar(k: Kit, startX: Int, y: Int, width: Int) {
            val selected = selectedStack
            if (selected != null) {
                ClientRender.Ingredients.render(k.g, selected, startX + 4, y + 2)
                if (!isSelectedAuxiliary) {
                    val prefix = tr("config.override.amount")
                    k.text(prefix, startX + 24, y + 6, Theme.TEXT)
                    val amtBoxX = startX + 30 + font.width(prefix)
                    dialog.place(amountBox, amtBoxX, y + 3, AMT_BOX_W)
                    buttons(k, amountButtons, amtBoxX + AMT_BOX_W + 6, y + 3)
                }
                else { k.text(tr("config.override.auxiliary_notice"), startX + 24, y + 6, Theme.MUTED) }
            }
            val resetX = startX + width - RESET_W - 2
            val reset = tr("config.override.reset")
            if (k.button(reset, resetX, y + 2, RESET_W, 16, if (node.isManualOverride) Kit.Style.DANGER else Kit.Style.NORMAL, ::resetRecipe)) {
                dialog.deferredTooltip = listOf(line(Theme.TEXT, reset), line(Theme.MUTED, tr("config.override.reset_tooltip")))
            }
            if (node.isManualOverride) k.textRight(tr("config.override.active_status"), resetX - 8, y + 6, Theme.SELECTED)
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
            node.overrideBaseEUt(eut, toggle(node.isGenerator))
            setQuietly(powerBox, formatNumber(eut))
        }

        fun select(side: Side, idx: Int) {
            selectedSide = side
            selectedIngredientIndex = idx
            syncAmountBox()
        }

        /** +/- one item, or 100 mB for fluids; also selects that ingredient. Only offered for non-auxiliary stacks. */
        fun stepAmount(side: Side, idx: Int, step: Double) {
            val stack = node.slots(side)[idx]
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
    class HelixView(val dialog: ClientDialogMachine) {
        data class HelixStat(val key: String, val value: (ThreadingHelix) -> Int)
        /** A stat that general points can be assigned to. */
        data class Allocation(val labelKey: String, val effect: (CompatStarTech.ThreadingConfig) -> String,
            val points: (CompatStarTech.ThreadingConfig) -> Int, val setPoints: (CompatStarTech.ThreadingConfig, Int) -> Unit)
        var selectedTab = TABS[0]

        fun draw(k: Kit, node: CoreModelNode, b: Box) {
            val (startX, startY, width, height) = b
            val cfg = CompatStarTech.Threading.getThreadingConfig(node)
            val maxHelix = CoreCatalogMultiblocks.getMaxHelixCount(node)
            if (maxHelix > 0) cfg.maxHelixCapacity = maxHelix
            val tabW = LEFT_W / 4
            for ((i, tab) in TABS.withIndex()) {
                val name = lower(tab.name)
                if (k.choice(tr("threading.tab.$name"), startX + i * tabW, startY, if (i == 3) LEFT_W - 3 * tabW else tabW, 14,
                    toggle(selectedTab == tab)) { selectedTab = tab }) {
                    dialog.deferredTooltip = listOf(line(Theme.TEXT, tr("threading.cat.$name")))
                }
            }
            val maxTextW = LEFT_W - 76
            val btnX = startX + LEFT_W - 68
            var rowY = startY + 18
            for (helix in ThreadingHelix.entries) {
                if (helix.category != selectedTab) continue
                val count = cfg.getHelixCount(helix)
                k.text(ClientDialogAddons.ellipsize(helix.displayName.string, maxTextW), startX + 4, rowY + 3, Theme.TEXT)
                k.text(ClientDialogAddons.ellipsize(HELIX_STATS.filter { it.value(helix) > 0 }.joinToString(" ") { "+" + it.value(helix) + " " + text(it.key) }, maxTextW),
                    startX + 4, rowY + 15, Theme.MUTED)
                val btnY = rowY + 6
                k.button("-", btnX, btnY, 14, 14) { addHelix(node, cfg, helix, -1) }
                k.textCenter(count.toString(), btnX + 22, btnY + 3, if (count > 0) Theme.POWER else Theme.MUTED)
                k.button("+", btnX + 30, btnY, 14, 14) { addHelix(node, cfg, helix, 1) }
                k.button("+10", btnX + 46, btnY, 20, 14) { addHelix(node, cfg, helix, 10) }
                if (k.hover(startX, rowY, btnX - startX - 1,
                    ROW_HEIGHT - 1)) dialog.deferredTooltip = listOf(line(Theme.TEXT, helix.displayName.string)) + HELIX_STATS.filter { it.value(helix) > 0 }.map {
                    line(Theme.MUTED, text(it.key) + ": +" + it.value(helix))
                }
                rowY += ROW_HEIGHT
            }
            val helixCapStr = if (maxHelix > 0) tr("threading.helixes_cap", cfg.totalHelixCount, maxHelix)
                else tr("threading.helixes_count", cfg.totalHelixCount)
            k.text(font.plainSubstrByWidth(helixCapStr, LEFT_W - 8), startX + 4, startY + height - 22, Theme.TEXT)
            k.text(font.plainSubstrByWidth(tr("threading.base_stats", cfg.baseSpeed, cfg.baseEfficiency, cfg.baseParallels, cfg.baseThreading), LEFT_W - 8),
                startX + 4, startY + height - 11, Theme.MUTED)
            val rightX = startX + LEFT_W + PANEL_GAP
            val rightW = width - LEFT_W - PANEL_GAP
            k.g.fill(rightX, startY, rightX + 1, startY + height, Theme.LINE)
            k.text(font.plainSubstrByWidth(tr("threading.stat.generalis", cfg.remainingGeneral, cfg.baseGeneral), rightW - 8), rightX + 4, startY + 4,
                Theme.TEXT)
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
                val label = tr("threading.btn.$action")
                val w = font.width(label) + 8
                // Max speed / efficiency / parallels: the first three allocations
                val a = if (i == 0) null else ALLOCATIONS[i - 1]
                k.button(label, curBtnX, startY + height - 15, w, 14,
                    if (a == null) Runnable { cfg.reset() } else Runnable { a.setPoints(cfg, a.points(cfg) + cfg.remainingGeneral) })
                curBtnX += w + 4
            }
        }

        companion object {
            const val LEFT_W = 212
            const val PANEL_GAP = 6
            const val ROW_HEIGHT = 28
            /** One tab per helix family; label key threading.tab.NAME, tooltip key threading.cat.NAME. */
            val TABS = ThreadingHelix.Category.entries
            val HELIX_STATS = listOf(HelixStat("gui.gregsheet.threading.stat.gen") { it.general },
                HelixStat("gui.gregsheet.threading.stat.spd") { it.speed }, HelixStat("gui.gregsheet.threading.stat.eff") { it.efficiency },
                HelixStat("gui.gregsheet.threading.stat.par") { it.parallels }, HelixStat("gui.gregsheet.threading.stat.thrd") { it.threading })
            val ALLOCATIONS = listOf(Allocation("gui.gregsheet.threading.stat.velocitas", { c -> tr("threading.effect.speed", fmt("%.2f", c.calculateDurationMultiplier()), fmt("%.1f", 1.0 / Math.max(0.001, c.calculateDurationMultiplier()))) }, { it.assignedSpeed }, CompatStarTech.ThreadingConfig::setAssignedSpeed),
                Allocation("gui.gregsheet.threading.stat.efficienta",
                    { c -> tr("threading.effect.efficiency", fmt("%.2f", c.calculateEnergyMultiplier()), fmt("%.0f", c.calculateEnergyMultiplier() * 100.0)) },
                    { it.assignedEfficiency }, CompatStarTech.ThreadingConfig::setAssignedEfficiency),
                Allocation("gui.gregsheet.threading.stat.parallelismus",
                    { c -> tr("threading.effect.parallels", c.effectiveParallels, fmt("%.0f", (Math.sqrt(c.effectiveParallels.toDouble()) - 1.0) * 100.0)) },
                    { it.assignedParallels }, CompatStarTech.ThreadingConfig::setAssignedParallels),
                Allocation("gui.gregsheet.threading.stat.filum", { c -> tr("threading.effect.threads", c.effectiveThreads) }, { it.assignedThreading }, CompatStarTech.ThreadingConfig::setAssignedThreading))
            val ALLOC_STEPS = listOf(-10, -1, 1, 10)
            val ALLOC_W = listOf(16, 14, 14, 20)
            /** Bottom buttons (threading.btn.NAME): reset, then put all free points into speed, efficiency or parallels. */
            val ACTIONS = listOf("reset", "max_spd", "max_eff", "max_par")

            /** Changes a helix count and keeps the add-on tray in step. */
            fun addHelix(node: CoreModelNode, cfg: CompatStarTech.ThreadingConfig, helix: ThreadingHelix, by: Int) {
                cfg.addHelixCount(helix, by)
                CompatStarTech.syncThreadingAddons(node)
            }
        }
    }
}
