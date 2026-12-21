package com.gregsheet.compat
import com.gregsheet.GregsheetMod
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientDialogAddons
import com.gregsheet.client.ClientDialogMachine
import com.gregsheet.client.ClientDialogMachine.ChipRow.Chip
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.Box
import com.gregsheet.client.font
import com.gregsheet.compat.CompatCreate.Properties
import com.gregsheet.compat.CompatCreate.Properties.BoilerBottleneck
import com.gregsheet.core.*
import java.nio.file.Files
import net.minecraftforge.api.distmarker.*
import net.minecraftforge.fml.ModList
import net.minecraftforge.fml.loading.FMLPaths
/** Picks the client [Handler] that draws a machine's header in the machine settings dialog. */
@OnlyIn(Dist.CLIENT)
object CompatGui {
    val HANDLERS = HashMap<String, Handler>()
    val FALLBACK_HANDLER: Handler = Generic()

    init {
        // Diesel Generators machines have no extra controls; Systeams boilers share Thermal's header.
        for (h in arrayOf(Create(), Handler { "createdieselgenerators" }, NewAge(), Thermal(), Vanilla())) HANDLERS[h.getModId()] = h
        HANDLERS["systeams"] = HANDLERS["thermal"]!!
        val gt = CompatGregtechGui()
        for (modId in arrayOf("gtceu", "start_core", "gtceu_start", "start", "star_technology")) HANDLERS[modId] = gt
    }

    fun getHandlerForNode(node: CoreModelNode): Handler {
        val adapter = node.adapter
        HANDLERS[adapter.modId]?.let { return it }
        if (adapter is CompatGregtech) return HANDLERS["gtceu"]!!
        return node.machineIcon?.let { HANDLERS.getOrDefault(it.namespace, FALLBACK_HANDLER) } ?: FALLBACK_HANDLER
    }

    /** Client side of a mod's machines: the header of the machine settings dialog. */
    @OnlyIn(Dist.CLIENT)
    fun interface Handler {
        fun getModId(): String
        /**
         * Draws the machine's own controls with their click actions, in one or two rows ([Header.rowY]) or none. The dialog refreshes itself
         * after every click; for the wheel and tooltips, set [ClientDialogMachine.wheel] and deferredTooltip.
         */
        fun Header.draw() {}
    }

    /** The settings under the machine's name in its pop-up: the dialog, its kit, the machine, and where the first row starts and how wide it is. */
    class Header(val d: ClientDialogMachine, val k: Kit, val node: CoreModelNode, val x: Int, val y: Int, val w: Int) {
        /** How many rows were used: the rest of the pop-up starts below them. */
        var rows = 0
        /** Where a row, the first being 0, starts. */
        fun rowY(row: Int): Int {
            rows = Math.max(rows, row + 1)
            return y + row * ROW_H
        }

        /** First row: what it is, and on the right how it stands. */
        fun titleLine(title: String, value: String) {
            k.text(title, x, rowY(0) + 5, Theme.TEXT)
            k.textRight(value, x + w, rowY(0) + 5, Theme.MUTED)
        }

        /** A choice in the second row, as wide as its text needs. Returns where the next one starts. */
        fun option(label: String, x: Int, minW: Int, selected: Toggle, action: Runnable): Int {
            val w = Math.max(minW, font.width(label) + 12)
            k.choice(label, x, rowY(1) + 1, w, 16, selected, action)
            return x + w + 2
        }

        /** A row of choices: its name on the left, then its chips, then note on the right. */
        fun labeledRow(row: Int, label: String, chips: List<Chip>, note: String = "", minW: Int = 34, w: Int = this.w) {
            val y = rowY(row)
            k.text(label, x, y + 5, Theme.MUTED)
            val noteW = if (note.isEmpty()) 0 else k.textRight(note, x + w, y + 5, Theme.MUTED).let { x + w - it + 6 }
            d.headerChips[row].draw(d, k, chips, x + ClientDialogAddons.LABEL_W, y + 1, w - ClientDialogAddons.LABEL_W - noteW, 16, minW)
        }

        /** The tiers, and steam, that the single block in use comes in. */
        fun tierRow() {
            val choices = d.machinesView.current()?.choices.orEmpty()
            if (choices.isNotEmpty()) labeledRow(0, tr("config.row.tier"), choices.map { c ->
                Chip(ClientDialogMachine.Machines.steamLabel(c.id).orEmpty(), c.isCurrent, OFF, { d.machinesView.select(node, c) }) { c.tooltip }.apply { tier = c.tier }
            }, "", 0)
        }

        fun parallelRow(w: Int = this.w) {
            labeledRow(0, tr("config.row.parallel"), listOf(1, 4, 16, 64, 256).map { p -> Chip("${p}x", toggle(node.parallel == p), OFF, { node.parallel = p }, null) },
                "", 34, w)
        }

        companion object { const val ROW_H = 20 }
    }

    /** Fallback: base parallel buttons, or the tiers of a single block, which can't run in parallel. */
    @OnlyIn(Dist.CLIENT)
    class Generic : Handler {
        override fun getModId() = "generic"

        override fun Header.draw() {
            if (!node.isMultiblock && !node.adapter.supportsAddons(node)) {
                tierRow()
                return
            }
            parallelRow(if (node.isGenerator) w - 96 else w)
            if (node.isGenerator) k.button(tr("config.auto_parallel"), x + w - 90, y + 1, 90, 16) { node.autoCalculateTurbineParallel() }
        }
    }

    /** Vanilla machines run one at a time. */
    @OnlyIn(Dist.CLIENT)
    class Vanilla : Handler {
        override fun getModId() = "minecraft"
        override fun Header.draw() { tierRow() }
    }

    object InventoryProfiles {
        /** Tells Inventory Profiles Next to leave the board's screens alone. */
        const val HINT_JSON = "{\n  \"com.gregsheet.client.ClientGuiScreen\": {\n    \"ignore\": true\n  },\n  \"com.gregsheet.viewer.ViewerEmiMenu\": {\n    \"ignore\": true\n  }\n}\n"

        fun ensureIntegrationHintInstalled() {
            try {
                val ipnDir = FMLPaths.CONFIGDIR.get().resolve("inventoryprofilesnext")
                if (!Files.exists(ipnDir) && !ModList.get().isLoaded("inventoryprofilesnext") && !ModList.get().isLoaded("inventoryprofiles")) return
                val target = Files.createDirectories(ipnDir.resolve("integrationHints")).resolve("gregsheet.json")
                if (!Files.exists(target) || HINT_JSON.trim() != Files.readString(target).trim()) {
                    Files.writeString(target, HINT_JSON)
                    GregsheetMod.LOGGER.info("[Gregsheet] Installed IPN integration hint at: {}", target)
                }
            } catch (t: Throwable) { GregsheetMod.LOGGER.warn("[Gregsheet] Failed to write IPN integration hint: {}", t.message) }
        }
    }

    /** Thermal and Systeams machines: base parallel buttons, or what the augments of a single block give. */
    @OnlyIn(Dist.CLIENT)
    class Thermal : Handler {
        override fun getModId() = "thermal"

        override fun Header.draw() {
            if (node.isMultiblock) {
                parallelRow()
                return
            }
            if (node.combinedParallelMultiplier > 1) k.text(tr("config.augment_scale", node.combinedParallelMultiplier), x, rowY(0) + 5, Theme.MUTED)
        }
    }

    /** Create: New Age machines: RPM presets and, on generators, the magnet count. */
    @OnlyIn(Dist.CLIENT)
    class NewAge : Handler {
        override fun getModId() = "create_new_age"

        override fun Header.draw() {
            if (node.isGenerator) {
                titleLine(tr("config.magnet_count", node.addons.count { CompatNewAge.isMagnet(it) }),
                    tr("config.magnet_force", CompatNewAge.calculateTotalMagnetStrength(node)))
                k.button(tr("config.clear_magnets"), x + w - 100, rowY(1) + 1, 100, 16, Kit.Style.DANGER) { node.addons.removeIf { CompatNewAge.isMagnet(it) } }
            }
            else { titleLine(tr("config.motor_speed"), "${node.rpm} RPM") }
            var bx = x
            for (rpm in intArrayOf(16, 32, 64, 128, 256)) bx = option("$rpm RPM", bx, 44, toggle(node.rpm == rpm)) { node.rpm = rpm }
        }
    }

    /** Create machines in the machine settings dialog: RPM, windmill and steam boiler presets, and the boiler settings. */
    @OnlyIn(Dist.CLIENT)
    class Create : Handler {
        override fun getModId() = "create"

        override fun Header.draw() {
            if (Compat.KineticAdapter.isFanProcessingRecipe(node)) {
                k.text(tr("encased_fan"), x, rowY(0) + 5, Theme.TEXT)
                k.text(tr("tooltip.fan_fixed_duration_hint"), x, rowY(1) + 5, Theme.MUTED)
                return
            }
            var bx = x
            if (Properties.isCreateBoiler(node)) {
                val cur = node.properties.get(Properties.BOILER_LEVEL)
                val title = tr("create.boiler_title") + ": " + boilerLevelName(cur)
                titleLine(title, stress(node.baseEUt))
                k.text(bottleneckText(node.properties.get(Properties.BOILER_SIZE_BLOCKS), node.properties.get(Properties.BOILER_HEAT_LEVEL), node.properties.get(Properties.BOILER_WATER_MB_TICK)),
                    x + font.width(title) + 10, y + 5, Theme.PROBLEM)
                for (lvl in BOILER_LEVEL_PRESETS) bx = option(boilerLevelName(lvl), bx, 32, toggle(cur == lvl)) { Properties.applyBoilerLevel(node, lvl) }
                bx = option("-", bx, 20, OFF) { Properties.cycleBoilerLevel(node, -1) }
                option("+", bx, 20, OFF) { Properties.cycleBoilerLevel(node, 1) }
            } else if (Properties.isWindmill(node)) {
                val stored = node.properties.get(Properties.WINDMILL_SAILS)
                val cur = if (stored <= 0) 8 else stored
                titleLine(tr("create.windmill_title") + ": " + tr("create.sails", cur), stress(node.baseEUt) + ", " + node.rpm + " RPM")
                for (s in WINDMILL_SAIL_PRESETS) { bx = option(tr("create.sails", s), bx, 38, toggle(cur == s)) { Properties.applyWindmillSails(node, s) } }
                bx = option("-8", bx, 24, OFF) { Properties.applyWindmillSails(node, cur - 8) }
                option("+8", bx, 24, OFF) { Properties.applyWindmillSails(node, cur + 8) }
            } else {
                val gen = node.isGenerator
                titleLine(tr(if (gen) "kinetic_generator" else "rotation_speed_controller") + ": " + node.rpm + " RPM",
                    if (gen) stress(node.effectiveTotalEUt) else "")
                for (rpm in if (gen) GENERATOR_RPM_PRESETS else MACHINE_RPM_PRESETS) {
                    bx = option("$rpm RPM", bx, 44, toggle(node.rpm == rpm)) { node.rpm = rpm }
                }
            }
        }

        companion object {
            val MACHINE_RPM_PRESETS = intArrayOf(16, 32, 64, 128, 256)
            val GENERATOR_RPM_PRESETS = intArrayOf(4, 8, 16, 32, 64)
            val BOILER_LEVEL_PRESETS = intArrayOf(0, 1, 4, 9, 18)
            val WINDMILL_SAIL_PRESETS = intArrayOf(8, 16, 32, 64, 128)
            fun boilerLevelName(level: Int) = if (level == 0) tr("create.boiler_passive") else tr("create.boiler_level", level)

            /** What holds the boiler back, with a warning mark, or an empty text. */
            fun bottleneckText(size: Int, heat: Int, water: Int) = when (Properties.getBottleneck(size, heat, water)) {
                BoilerBottleneck.SIZE -> "⚠ " + tr("create.boiler_bn_size")
                BoilerBottleneck.WATER -> "⚠ " + tr("create.boiler_bn_water")
                BoilerBottleneck.HEAT -> "⚠ " + tr("create.boiler_bn_heat")
                BoilerBottleneck.NONE, BoilerBottleneck.INACTIVE -> ""
            }

            fun stress(su: Double) = fmt("+%,.0f SU", su)
        }

        /** The steam boiler settings in the dialog's lower body: size, heat, water and blaze burners. */
        @OnlyIn(Dist.CLIENT)
        object BoilerView {
            val SIZE_PRESETS = intArrayOf(4, 16, 36, 72)
            const val BUTTONS_W = 250

            fun draw(k: Kit, node: CoreModelNode, b: Box) {
                val (x, y, w) = b
                val size = node.properties.get(Properties.BOILER_SIZE_BLOCKS)
                val heat = node.properties.get(Properties.BOILER_HEAT_LEVEL)
                val water = node.properties.get(Properties.BOILER_WATER_MB_TICK)
                drawSummary(k, node, size, heat, water, x, y, w)
                var by = y + 38
                var bx = row(k, tr("create.boiler_size_value", size, Properties.getSizeLevel(size)), x, by, w)
                bx = button(k, "-", bx, by, OFF) { Properties.setBoilerSize(node, size - 4) }
                bx = button(k, "+", bx, by, OFF) { Properties.setBoilerSize(node, size + 4) }
                for (p in SIZE_PRESETS) bx = button(k, p.toString(), bx, by, toggle(size == p)) { Properties.setBoilerSize(node, p) }
                by += 30
                bx = row(k, tr("create.boiler_heat") + ": " + boilerLevelName(heat), x, by, w)
                bx = button(k, "-", bx, by, OFF) { Properties.setBoilerHeat(node, heat - 1) }
                bx = button(k, "+", bx, by, OFF) { Properties.setBoilerHeat(node, heat + 1) }
                for (p in BOILER_LEVEL_PRESETS) bx = button(k, boilerLevelName(p), bx, by, toggle(heat == p)) { Properties.setBoilerHeat(node, p) }
                by += 30
                bx = row(k, tr("create.boiler_water_supply") + fmt(": %d mB/t (%,d mB/s)", water, water * 20), x, by, w)
                bx = button(k, "-", bx, by, OFF) { Properties.setBoilerWater(node, water - 10) }
                bx = button(k, "+", bx, by, OFF) { Properties.setBoilerWater(node, water + 10) }
                button(k, tr("create.boiler_auto_match"), bx, by, OFF) {
                    Properties.setBoilerWater(node, clamp(if (heat > 0) heat else 1, 1, Properties.getSizeLevel(size)) * 10)
                }
                by += 30
                val heated = burners(node, OFF)
                val superheated = burners(node, ON)
                val room = heated + superheated < 9
                val any = heated + superheated > 0
                bx = row(k, tr("create.boiler_burners_value", heated + superheated, heated, superheated), x, by, w)
                bx = button(k, tr("create.add_heated"), bx, by, OFF, if (room) Runnable { installHeater(node, OFF) } else null)
                bx = button(k, tr("create.add_superheated"), bx, by, OFF, if (room) Runnable { installHeater(node, ON) } else null)
                bx = button(k, "-1", bx, by, OFF,
                    if (any) Runnable { adapter(node).onAddonRemoved(node, node.addons.removeAt(node.addons.size - 1)) } else null)
                button(k, tr("create.clear_burners"), bx, by, OFF, if (any) Runnable {
                    node.addons.clear()
                    Properties.setBoilerHeat(node, 0)
                } else null)
            }

            /** A settings row with its label. Returns where its buttons start. */
            fun row(k: Kit, label: String, x: Int, y: Int, w: Int): Int {
                k.text(label, x, y + 9, Theme.TEXT)
                return x + w - BUTTONS_W
            }

            /** A button in a settings row; without an action it is switched off. Returns where the next one starts. */
            fun button(k: Kit, label: String, x: Int, y: Int, selected: Toggle, action: Runnable?): Int {
                val w = Math.max(18, font.width(label) + 8)
                if (selected == ON) k.choice(label, x, y + 5, w, 16, ON, action)
                else k.button(label, x, y + 5, w, 16, action)
                return x + w + 4
            }

            fun burners(node: CoreModelNode, superheated: Toggle) =
                node.addons.count { it is CompatCreate.HeaterAddon && it.isSuperheated == (superheated == ON) }
            fun adapter(node: CoreModelNode) = node.adapter as CompatCreate

            fun installHeater(node: CoreModelNode, superheated: Toggle) {
                val heater = CompatCreate.newHeater(superheated)
                if (adapter(node).canInstallAddon(node, heater)) adapter(node).onAddonInstalled(node, heater)
            }

            fun drawSummary(k: Kit, node: CoreModelNode, size: Int, heat: Int, water: Int, x: Int, y: Int, w: Int) {
                k.panel(x, y, w, 34)
                val level = Properties.calculateEffectiveLevel(size, heat, water)
                if (level < 0) { k.text(tr("create.boiler_inactive"), x + 6, y + 5, Theme.PROBLEM) }
                else {
                    k.text(boilerLevelName(level) + " (" + stress(node.baseEUt) + ")", x + 6, y + 5, Theme.TEXT)
                    val problem = bottleneckText(size, heat, water)
                    k.textRight(problem.ifEmpty { tr("create.boiler_bn_balanced") }, x + w - 6, y + 5, if (problem.isEmpty()) Theme.POWER else Theme.PROBLEM)
                }
                val barW = (w - 20) / 3
                bar(k, tr("create.boiler_size"), size, 72, x + 6, y + 18, barW, Theme.MUTED)
                bar(k, tr("create.boiler_heat"), heat, 18, x + 10 + barW, y + 18, barW, Theme.OUTPUT)
                bar(k, tr("create.boiler_water_supply"), water, 180, x + 14 + barW * 2, y + 18, barW, Theme.WIRE_FLUID)
            }

            fun bar(k: Kit, label: String, current: Int, max: Int, x: Int, y: Int, w: Int, color: Int) {
                k.box(x, y, w, 12, Theme.SLOT, Theme.SLOT_LINE)
                k.g.fill(x + 1, y + 1, x + 1 + clamp(w - 2, 0, (w - 2) * current / max), y + 11, Theme.alpha(color, 90))
                k.textCenter(label + ": " + current + "/" + max, x + w / 2, y + 2, Theme.TEXT)
            }
        }
    }
}
