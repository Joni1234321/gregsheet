package com.gtceu.calcboard.compat
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.client.ClientDialogMachine
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.CompatCreate.Properties
import com.gtceu.calcboard.compat.CompatCreate.Properties.BoilerBottleneck
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.text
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

    @JvmStatic fun getHandlerForNode(node: CoreModelNode?): Handler {
        if (node == null) return FALLBACK_HANDLER
        val adapter = CoreMods.getAdapterForNode(node)
        HANDLERS[adapter.modId]?.let { return it }
        if (adapter is CompatGregtech) return HANDLERS["gtceu"]!!
        return node.machineIcon?.let { HANDLERS.getOrDefault(it.namespace, FALLBACK_HANDLER) } ?: FALLBACK_HANDLER
    }

    /** Client side of a mod's machines: the header of the machine settings dialog. */
    @OnlyIn(Dist.CLIENT)
    fun interface Handler {
        fun getModId(): String
        /**
         * Draws the machine's own controls with their click actions, in a box 40 high. The dialog refreshes itself
         * after every click; for the wheel and tooltips, set [ClientDialogMachine.wheel] and deferredTooltip.
         */
        fun drawHeader(dialog: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {}
    }

    /** First line of a header: what it is, and on the right how it stands. */
    @JvmStatic fun titleLine(k: Kit, title: String, value: String, x: Int, y: Int, w: Int) {
        k.text(title, x, y + 4, Theme.TEXT)
        k.textRight(value, x + w, y + 4, Theme.MUTED)
    }

    /** A button of the header's second line, as wide as its text needs. Returns where the next one starts. */
    @JvmStatic fun option(k: Kit, label: String, x: Int, y: Int, minW: Int, selected: Toggle, action: Runnable): Int {
        val w = Math.max(minW, k.font.width(label) + 10)
        k.tab(label, x, y + 18, w, 16, selected, action)
        return x + w + 4
    }

    @JvmStatic fun singleblockNote(k: Kit, x: Int, y: Int) {
        k.text(text("gui.gtcalcboard.config.singleblock_parallel_fixed"), x, y + 6, Theme.TEXT)
        k.text(text("gui.gtcalcboard.config.singleblock_parallel_desc"), x, y + 22, Theme.MUTED)
    }

    fun parallelRow(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        titleLine(k, text("gui.gtcalcboard.config.base_parallel", node.parallel), text("gui.gtcalcboard.config.total_effective", node.totalParallel), x, y, w)
        var bx = x
        for (p in intArrayOf(1, 4, 16, 64, 256)) bx = option(k, "${p}x", bx, y, 34, if (node.parallel == p) Toggle.ON else Toggle.OFF) { node.parallel = p }
    }

    /** Fallback: base parallel buttons, or a note that a single block can't run in parallel. */
    @OnlyIn(Dist.CLIENT)
    class Generic : Handler {
        override fun getModId() = "generic"

        override fun drawHeader(dialog: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
            if (!node.isMultiblock && !CoreMods.getAdapterForNode(node).supportsAddons(node)) {
                singleblockNote(k, x, y)
                return
            }
            parallelRow(k, node, x, y, w)
            if (node.isGenerator) k.button(text("gui.gtcalcboard.config.auto_parallel"), x + w - 90, y + 18, 90, 16) { node.autoCalculateTurbineParallel() }
        }
    }

    /** Vanilla machines run one at a time. */
    @OnlyIn(Dist.CLIENT)
    class Vanilla : Handler {
        override fun getModId() = "minecraft"
        override fun drawHeader(dialog: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) { singleblockNote(k, x, y) }
    }

    object InventoryProfiles {
        /** Tells Inventory Profiles Next to leave the board's screens alone. */
        const val HINT_JSON = "{\n  \"com.gtceu.calcboard.client.ClientGuiScreen\": {\n    \"ignore\": true\n  },\n  \"com.gtceu.calcboard.viewer.ViewerEmiMenu\": {\n    \"ignore\": true\n  }\n}\n"

        @JvmStatic fun ensureIntegrationHintInstalled() {
            try {
                val ipnDir = FMLPaths.CONFIGDIR.get().resolve("inventoryprofilesnext")
                if (!Files.exists(ipnDir) && !ModList.get().isLoaded("inventoryprofilesnext") && !ModList.get().isLoaded("inventoryprofiles")) return
                val target = Files.createDirectories(ipnDir.resolve("integrationHints")).resolve("gtcalcboard.json")
                if (!Files.exists(target) || HINT_JSON.trim() != Files.readString(target).trim()) {
                    Files.writeString(target, HINT_JSON)
                    CalcBoardMod.LOGGER.info("[GTCalcBoard] Installed IPN integration hint at: {}", target)
                }
            } catch (t: Throwable) { CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to write IPN integration hint: {}", t.message) }
        }
    }

    /** Thermal and Systeams machines: a note for single blocks (with the augment scale), or base parallel buttons. */
    @OnlyIn(Dist.CLIENT)
    class Thermal : Handler {
        override fun getModId() = "thermal"

        override fun drawHeader(dialog: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
            if (node.isMultiblock) {
                parallelRow(k, node, x, y, w)
                return
            }
            singleblockNote(k, x, y)
            val scale = node.combinedParallelMultiplier
            if (scale > 1) k.textRight(text("gui.gtcalcboard.config.augment_scale", scale), x + w, y + 6, Theme.POWER)
        }
    }

    /** Create: New Age machines: RPM presets and, on generators, the magnet count. */
    @OnlyIn(Dist.CLIENT)
    class NewAge : Handler {
        override fun getModId() = "create_new_age"

        override fun drawHeader(dialog: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
            if (node.isGenerator) {
                titleLine(k, text("gui.gtcalcboard.config.magnet_count", node.addons.count { CompatNewAge.isMagnet(it) }), text("gui.gtcalcboard.config.magnet_force", CompatNewAge.calculateTotalMagnetStrength(node)), x, y, w)
                k.button(text("gui.gtcalcboard.config.clear_magnets"), x + w - 100, y + 18, 100, 16, Kit.Style.DANGER) { node.addons.removeIf { CompatNewAge.isMagnet(it) } }
            }
            else { titleLine(k, text("gui.gtcalcboard.config.motor_speed"), "${node.rpm} RPM", x, y, w) }
            var bx = x
            for (rpm in intArrayOf(16, 32, 64, 128, 256)) bx = option(k, "$rpm RPM", bx, y, 44, if (node.rpm == rpm) Toggle.ON else Toggle.OFF) { node.rpm = rpm }
        }
    }

    /** Create machines in the machine settings dialog: RPM, windmill and steam boiler presets, and the boiler settings. */
    @OnlyIn(Dist.CLIENT)
    class Create : Handler {
        override fun getModId() = "create"

        override fun drawHeader(dialog: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
            if (Compat.KineticAdapter.isFanProcessingRecipe(node)) {
                k.text(text("gui.gtcalcboard.encased_fan"), x, y + 6, Theme.TEXT)
                k.text(text("gui.gtcalcboard.tooltip.fan_fixed_duration_hint"), x, y + 22, Theme.MUTED)
                return
            }
            var bx = x
            if (Properties.isCreateBoiler(node)) {
                val cur = node.properties.get(Properties.BOILER_LEVEL)
                val title = text("gui.gtcalcboard.create.boiler_title") + ": " + boilerLevelName(cur)
                titleLine(k, title, stress(node.baseEUt), x, y, w)
                k.text(bottleneckText(node.properties.get(Properties.BOILER_SIZE_BLOCKS), node.properties.get(Properties.BOILER_HEAT_LEVEL), node.properties.get(Properties.BOILER_WATER_MB_TICK)), x + k.font.width(title) + 10, y + 4, Theme.PROBLEM)
                for (lvl in BOILER_LEVEL_PRESETS) bx = option(k, boilerLevelName(lvl), bx, y, 32, if (cur == lvl) Toggle.ON else Toggle.OFF) { Properties.applyBoilerLevel(node, lvl) }
                bx = option(k, "-", bx, y, 20, Toggle.OFF) { Properties.cycleBoilerLevel(node, -1) }
                option(k, "+", bx, y, 20, Toggle.OFF) { Properties.cycleBoilerLevel(node, 1) }
            } else if (Properties.isWindmill(node)) {
                val stored = node.properties.get(Properties.WINDMILL_SAILS)
                val cur = if (stored <= 0) 8 else stored
                titleLine(k, text("gui.gtcalcboard.create.windmill_title") + ": " + text("gui.gtcalcboard.create.sails", cur), stress(node.baseEUt) + ", " + node.rpm + " RPM", x, y, w)
                for (s in WINDMILL_SAIL_PRESETS) { bx = option(k, text("gui.gtcalcboard.create.sails", s), bx, y, 38, if (cur == s) Toggle.ON else Toggle.OFF) { Properties.applyWindmillSails(node, s) } }
                bx = option(k, "-8", bx, y, 24, Toggle.OFF) { Properties.applyWindmillSails(node, cur - 8) }
                option(k, "+8", bx, y, 24, Toggle.OFF) { Properties.applyWindmillSails(node, cur + 8) }
            } else {
                val gen = node.isGenerator
                titleLine(k, text(if (gen) "gui.gtcalcboard.kinetic_generator" else "gui.gtcalcboard.rotation_speed_controller") + ": " + node.rpm + " RPM", if (gen) stress(node.effectiveTotalEUt) else "", x, y, w)
                for (rpm in if (gen) GENERATOR_RPM_PRESETS else MACHINE_RPM_PRESETS) { bx = option(k, "$rpm RPM", bx, y, 44, if (node.rpm == rpm) Toggle.ON else Toggle.OFF) { node.rpm = rpm } }
            }
        }

        companion object {
            val MACHINE_RPM_PRESETS = intArrayOf(16, 32, 64, 128, 256)
            val GENERATOR_RPM_PRESETS = intArrayOf(4, 8, 16, 32, 64)
            val BOILER_LEVEL_PRESETS = intArrayOf(0, 1, 4, 9, 18)
            val WINDMILL_SAIL_PRESETS = intArrayOf(8, 16, 32, 64, 128)
            fun boilerLevelName(level: Int) = if (level == 0) text("gui.gtcalcboard.create.boiler_passive") else text("gui.gtcalcboard.create.boiler_level", level)

            /** What holds the boiler back, with a warning mark, or an empty text. */
            fun bottleneckText(size: Int, heat: Int, water: Int) = when (Properties.getBottleneck(size, heat, water)) {
                BoilerBottleneck.SIZE -> "⚠ " + text("gui.gtcalcboard.create.boiler_bn_size")
                BoilerBottleneck.WATER -> "⚠ " + text("gui.gtcalcboard.create.boiler_bn_water")
                BoilerBottleneck.HEAT -> "⚠ " + text("gui.gtcalcboard.create.boiler_bn_heat")
                BoilerBottleneck.NONE, BoilerBottleneck.INACTIVE -> ""
            }

            fun stress(su: Double) = fmt("+%,.0f SU", su)
        }

        /** The steam boiler settings in the dialog's lower body: size, heat, water and blaze burners. */
        @OnlyIn(Dist.CLIENT)
        object BoilerView {
            val SIZE_PRESETS = intArrayOf(4, 16, 36, 72)
            const val BUTTONS_W = 250

            @JvmStatic fun draw(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
                val size = node.properties.get(Properties.BOILER_SIZE_BLOCKS)
                val heat = node.properties.get(Properties.BOILER_HEAT_LEVEL)
                val water = node.properties.get(Properties.BOILER_WATER_MB_TICK)
                drawSummary(k, node, size, heat, water, x, y, w)
                var by = y + 38
                var bx = row(k, text("gui.gtcalcboard.create.boiler_size_value", size, Properties.getSizeLevel(size)), x, by, w)
                bx = button(k, "-", bx, by, Toggle.OFF) { Properties.setBoilerSize(node, size - 4) }
                bx = button(k, "+", bx, by, Toggle.OFF) { Properties.setBoilerSize(node, size + 4) }
                for (p in SIZE_PRESETS) bx = button(k, p.toString(), bx, by, if (size == p) Toggle.ON else Toggle.OFF) { Properties.setBoilerSize(node, p) }
                by += 30
                bx = row(k, text("gui.gtcalcboard.create.boiler_heat") + ": " + boilerLevelName(heat), x, by, w)
                bx = button(k, "-", bx, by, Toggle.OFF) { Properties.setBoilerHeat(node, heat - 1) }
                bx = button(k, "+", bx, by, Toggle.OFF) { Properties.setBoilerHeat(node, heat + 1) }
                for (p in BOILER_LEVEL_PRESETS) bx = button(k, boilerLevelName(p), bx, by, if (heat == p) Toggle.ON else Toggle.OFF) { Properties.setBoilerHeat(node, p) }
                by += 30
                bx = row(k, text("gui.gtcalcboard.create.boiler_water_supply") + fmt(": %d mB/t (%,d mB/s)", water, water * 20), x, by, w)
                bx = button(k, "-", bx, by, Toggle.OFF) { Properties.setBoilerWater(node, water - 10) }
                bx = button(k, "+", bx, by, Toggle.OFF) { Properties.setBoilerWater(node, water + 10) }
                button(k, text("gui.gtcalcboard.create.boiler_auto_match"), bx, by, Toggle.OFF) { Properties.setBoilerWater(node, clamp(if (heat > 0) heat else 1, 1, Properties.getSizeLevel(size)) * 10) }
                by += 30
                val heated = burners(node, Toggle.OFF)
                val superheated = burners(node, Toggle.ON)
                val room = heated + superheated < 9
                val any = heated + superheated > 0
                bx = row(k, text("gui.gtcalcboard.create.boiler_burners_value", heated + superheated, heated, superheated), x, by, w)
                bx = button(k, text("gui.gtcalcboard.create.add_heated"), bx, by, Toggle.OFF, if (room) Runnable { installHeater(node, Toggle.OFF) } else null)
                bx = button(k, text("gui.gtcalcboard.create.add_superheated"), bx, by, Toggle.OFF, if (room) Runnable { installHeater(node, Toggle.ON) } else null)
                bx = button(k, "-1", bx, by, Toggle.OFF, if (any) Runnable { adapter(node).onAddonRemoved(node, node.addons.removeAt(node.addons.size - 1)) } else null)
                button(k, text("gui.gtcalcboard.create.clear_burners"), bx, by, Toggle.OFF, if (any) Runnable {
                    node.addons.clear()
                    Properties.setBoilerHeat(node, 0)
                } else null)
            }

            /** A settings row with its label. Returns where its buttons start. */
            fun row(k: Kit, label: String, x: Int, y: Int, w: Int): Int {
                k.panel(x, y, w, 26)
                k.text(label, x + 6, y + 9, Theme.TEXT)
                return x + w - BUTTONS_W
            }

            /** A button in a settings row; without an action it is switched off. Returns where the next one starts. */
            fun button(k: Kit, label: String, x: Int, y: Int, selected: Toggle, action: Runnable?): Int {
                val w = Math.max(18, k.font.width(label) + 8)
                if (selected == Toggle.ON) k.tab(label, x, y + 5, w, 16, Toggle.ON, action)
                else k.button(label, x, y + 5, w, 16, action)
                return x + w + 4
            }

            fun burners(node: CoreModelNode, superheated: Toggle) = node.addons.count { it is CompatCreate.HeaterAddon && it.isSuperheated == (superheated == Toggle.ON) }
            fun adapter(node: CoreModelNode) = CoreMods.getAdapterForNode(node) as CompatCreate

            fun installHeater(node: CoreModelNode, superheated: Toggle) {
                val heater = CompatCreate.newHeater(superheated)
                if (adapter(node).canInstallAddon(node, heater)) adapter(node).onAddonInstalled(node, heater)
            }

            fun drawSummary(k: Kit, node: CoreModelNode, size: Int, heat: Int, water: Int, x: Int, y: Int, w: Int) {
                k.panel(x, y, w, 34)
                val level = Properties.calculateEffectiveLevel(size, heat, water)
                if (level < 0) { k.text(text("gui.gtcalcboard.create.boiler_inactive"), x + 6, y + 5, Theme.PROBLEM) }
                else {
                    k.text(boilerLevelName(level) + " (" + stress(node.baseEUt) + ")", x + 6, y + 5, Theme.TEXT)
                    val problem = bottleneckText(size, heat, water)
                    k.textRight(problem.ifEmpty { text("gui.gtcalcboard.create.boiler_bn_balanced") }, x + w - 6, y + 5, if (problem.isEmpty()) Theme.POWER else Theme.PROBLEM)
                }
                val barW = (w - 20) / 3
                bar(k, text("gui.gtcalcboard.create.boiler_size"), size, 72, x + 6, y + 18, barW, Theme.MUTED)
                bar(k, text("gui.gtcalcboard.create.boiler_heat"), heat, 18, x + 10 + barW, y + 18, barW, Theme.OUTPUT)
                bar(k, text("gui.gtcalcboard.create.boiler_water_supply"), water, 180, x + 14 + barW * 2, y + 18, barW, Theme.WIRE_FLUID)
            }

            fun bar(k: Kit, label: String, current: Int, max: Int, x: Int, y: Int, w: Int, color: Int) {
                k.box(x, y, w, 12, Theme.SLOT, Theme.SLOT_LINE)
                k.g.fill(x + 1, y + 1, x + 1 + clamp(w - 2, 0, (w - 2) * current / max), y + 11, Theme.alpha(color, 90))
                k.textCenter(label + ": " + current + "/" + max, x + w / 2, y + 2, Theme.TEXT)
            }
        }
    }
}
