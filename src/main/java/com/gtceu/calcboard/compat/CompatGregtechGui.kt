package com.gtceu.calcboard.compat
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientDialogAddons
import com.gtceu.calcboard.client.ClientDialogMachine
import com.gtceu.calcboard.client.ClientDialogMachine.ChipRow.Chip
import com.gtceu.calcboard.client.ClientDialogMachine.Companion.line
import com.gtceu.calcboard.client.ClientGui
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.CompatGregtechHardware.Coils
import com.gtceu.calcboard.compat.CompatStarTech.HellForge
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelTypes.BoilerTier
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.SteamMode
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.function.DoubleConsumer
import java.util.regex.Pattern
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.Items
import net.minecraftforge.api.distmarker.*
/** GTCEu (and Star Technology) machine header in the machine settings dialog. */
@OnlyIn(Dist.CLIENT)
class CompatGregtechGui : CompatGui.Handler {
    val ROMAN = arrayOf("", "I", "II", "III", "IV", "V", "VI")
    override fun getModId() = "gtceu"

    override fun drawHeader(dialog: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        when {
            CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock -> turbineHeader(dialog, k, node, x, y, w)
            CompatGregtechCombustion.isCombustionEngine(node) -> combustionHeader(dialog, k, node, x, y, w)
            node.isLiquidBoilerRecipe || CoreMods.getAdapterForNode(node).isBoilerRecipe(node) -> boilerHeader(dialog, k, node, x, y, w)
            !node.isMultiblock -> singleHeader(dialog, k, node, x, y, w)
            node.isFusion || CompatGregtechHardware.Fusion.isFusion(node) -> fusionHeader(dialog, k, node, x, y, w)
            HellForge.isHellForge(node) -> hellForgeHeader(dialog, k, node, x, y, w)
            isCoilMultiblock(node) -> coilHeader(dialog, k, node, x, y, w)
            else -> controllerRow(dialog, k, node, x, y + 12, w, 16)
        }
    }

    fun toggle(on: Boolean) = if (on) Toggle.ON else Toggle.OFF

    fun isCoilMultiblock(node: CoreModelNode): Boolean {
        val mbId = node.machineIcon ?: node.multiblockWorkstation
        if (mbId != null) return CoreCatalogMultiblocks.isCoilMultiblock(mbId) || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(mbId).kind != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC
        return CoreCatalogMultiblocks.isCoilRecipeCategory(node.recipeCategoryId) || requiredCoilTemp(node) > 0
    }

    fun requiredCoilTemp(node: CoreModelNode) = node.properties.get(CompatGregtech.Properties.EBF_TEMPERATURE).takeIf { it > 0 } ?: node.recipeTemperature
    fun coilTemp(coil: CoreCatalogAddon) = (coil as? CompatGregtechAddons.Coil)?.coilTemperature ?: 1800

    /** A header row: its name on the left, then its chips, then note on the right. */
    fun labeledRow(d: ClientDialogMachine, k: Kit, row: Int, label: String, chips: List<Chip>, note: String, x: Int, y: Int, w: Int, h: Int, minW: Int) {
        k.text(label, x, y + (h - 8) / 2, Theme.MUTED)
        val noteW = if (note.isEmpty()) 0 else k.textRight(note, x + w, y + (h - 8) / 2, Theme.MUTED).let { x + w - it + 6 }
        d.headerChips[row].draw(d, k, chips, x + ClientDialogAddons.LABEL_W, y, w - ClientDialogAddons.LABEL_W - noteW, h, minW)
    }

    // ---- controllers ----
    fun supportsParallelHatch(node: CoreModelNode) = CoreCatalogMultiblocks.supportsParallelHatch(node.machineIcon, node.availableWorkstations)

    /** One chip per controller. lock tells why a controller is too weak for the recipe, or gives null. */
    fun controllerChips(node: CoreModelNode, lock: (ResourceLocation) -> String?, pick: (ResourceLocation) -> Unit) = CoreModelNodeLogic.Workstations.getMultiblockWorkstations(node).ifEmpty { if (node.isMultiblock) listOfNotNull(node.machineIcon) else listOf() }.map { id ->
        val locked = lock(id)
        val current = toggle(id == node.machineIcon)
        Chip(shortLabel(id), current, toggle(locked != null), { pick(id) }) {
            val item = item(id)
            listOf(line(Theme.TEXT, if (item != null && item !== Items.AIR) item.description.string else id.path), line(Theme.FAINT, id.toString()), chipState(locked, current, text("gui.gtcalcboard.config.active_controller"), "gui.gtcalcboard.action.click_to_select"))
        }
    }

    /** Last line of a chip's tooltip: why it can't run the recipe, that it is in use, or that a click picks it. */
    fun chipState(problem: String?, current: Toggle, currentText: String, clickKey: String): Component = if (problem != null) line(Theme.PROBLEM, problem) else if (current == Toggle.ON) line(Theme.POWER, currentText) else line(Theme.MUTED, text(clickKey))
    fun chipTooltip(name: String, description: String, state: Component) = listOf<Component>(line(Theme.TEXT, name)) + Pattern.compile("\n").split(description).map { line(Theme.MUTED, it) } + state

    /** The Machine row: Single block when there is one, then each multiblock; with the parallel hatch button on the right when the machine takes one. */
    fun controllerRow(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int, h: Int) {
        val hatch = node.isMultiblock && supportsParallelHatch(node)
        val single = if (node.singleblockWorkstation == null || CoreModelNodeLogic.Workstations.isMultiblockOnly(node)) listOf() else listOf(Chip(text("gui.gtcalcboard.config.single_block"), toggle(!node.isMultiblock), Toggle.OFF, { if (node.isMultiblock) d.toggleMultiblock(node) }) { listOf(line(Theme.TEXT, text("gui.gtcalcboard.config.single_block")), line(Theme.MUTED, text("gui.gtcalcboard.config.single_block_tip"))) })
        labeledRow(d, k, 0, text("gui.gtcalcboard.config.row.machine"), single + controllerChips(node, { null }) { id ->
            if (!node.isMultiblock) d.toggleMultiblock(node)
            selectController(d, node, id)
        }, "", x, y, if (hatch) w - 128 else w, h, 64)
        if (!hatch) return
        val bx = x + w - 120
        val equipped = node.addons.firstOrNull { it.category === Category.PARALLEL }
        if (equipped == null) { k.button(text("gui.gtcalcboard.config.install_parallel_hatch"), bx, y, 120, h) { d.setSelectedCategory(Category.PARALLEL) } }
        else {
            val hov = k.hover(bx, y, 120, h)
            k.button(if (hov) text("gui.gtcalcboard.config.remove") else text("gui.gtcalcboard.config.parallel_hatch", equipped.parallelMultiplier), bx, y, 120, h, if (hov) Kit.Style.DANGER else Kit.Style.PRIMARY) { CoreMods.getAdapterForNode(node).handleUninstallAddon(node, equipped) }
        }
    }

    fun selectController(d: ClientDialogMachine, node: CoreModelNode, id: ResourceLocation) {
        val threading = CoreCatalogMultiblocks.isThreadingMultiblock(id)
        node.machineIcon = id
        node.setThreadingActive(toggle(threading))
        if (!supportsParallelHatch(node)) {
            node.addons.removeIf { it.category === Category.PARALLEL }
            node.parallel = 1
            if (d.selectedCategory === Category.PARALLEL) d.setSelectedCategory(null)
        }
        if (!threading && d.selectedCategory === Category.THREADING) d.setSelectedCategory(null)
    }

    fun shortLabel(id: ResourceLocation?): String {
        if (id == null) return "Multi"
        val path = lower(id.path)
        if (has(path, "auxiliary_booster_fusion", "auxiliary_fusion", "aux_booster")) return if (has(path, "mk2", "mk_2", "ii", "aux2", "aux_2", "uiv")) "Aux Mk2" else if (has(path, "mk3", "mk_3", "iii", "aux3", "aux_3", "opv")) "Aux Mk3" else "Aux Mk1"
        if (path.contains("reflector_fusion")) return "Reflector"
        val fusionTiers = arrayOf("luv", "zpm", "uv", "uev", "uxv", "max")
        for (mk in 1..6) { if (has(path, fusionTiers[mk - 1] + "_fusion", "mk_$mk", "mk$mk", "mk" + lower(ROMAN[mk]))) return "Fusion Mk$mk" }
        val known = when {
            path.contains("extreme_chemical_reactor") || path == "ecr" -> "ECR"
            path.contains("incomprehensible_chemical_reactor") || path == "icr" -> "ICR"
            path.contains("large_chemical_reactor") || path == "lcr" -> "LCR"
            has(path, "super_cracker", "sdf") -> "SDF Cracker"
            path.contains("cracker") -> "Cracker"
            path.contains("supreme") -> "Supreme"
            path.contains("nyinsane") -> "Nyinsane"
            has(path, "large_fluid_distillation", "large_distillation") -> "Large DT"
            path.contains("distillation_tower") -> "Distillation"
            has(path, "yielding_exhaustor", "yeast") -> "Yeast"
            else -> null
        }
        if (known != null) return known
        val item = item(id)
        if (item == null || item === Items.AIR) return id.path
        val name = item.description.string.replace(Regex("\\[.*?\\]"), "").trim()
        if (name.contains("Fusion Reactor")) {
            for (mk in 6 downTo 1) { if (has(name, ROMAN[mk], "Mk $mk", "Mk.$mk", "MK $mk")) return "Fusion Mk$mk" }
            return "Fusion"
        }
        if (has(name, "Auxiliary Booster", "Auxiliary Fusion")) return if (has(name, "III", "3")) "Aux Mk3" else if (has(name, "II", "2")) "Aux Mk2" else "Aux Mk1"
        if (name.contains("Reflector Fusion")) return "Reflector"
        return when {
            name.startsWith("Advanced ") -> "Adv. " + name.substring(9)
            name.startsWith("Ultimate ") -> "Ult. " + name.substring(9)
            name.startsWith("Material Processing ") -> "Mat. Proc. " + name.substring(20)
            else -> name
        }
    }

    // ---- fusion ----
    fun fusionHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        val startEU = node.properties.get(CompatGregtech.Properties.FUSION_START_EU)
        val minTier = node.minFusionVoltageTier
        labeledRow(d, k, 0, text("gui.gtcalcboard.config.row.machine"), controllerChips(node, { id -> CompatGregtechMachines.Workstations.extractVoltageTierFromIcon(id).let { tier -> if (minTier == null || tier == null || tier >= minTier) null else text("gui.gtcalcboard.config.fusion_req_tooltip", minTier.name) } }) { id ->
            node.machineIcon = id
            CompatGregtechMachines.Workstations.extractVoltageTierFromIcon(id)?.let { node.targetTier = it }
        }, "", x, y + 3, w, 15, 68)
        val installed = node.installedReflectorTier
        val required = node.properties.get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER)
        labeledRow(d, k, 1, text("gui.gtcalcboard.config.row.reflector"), CompatGregtechHardware.Reflectors.getAvailableReflectorTiers().map { t ->
            val weak = required > 0 && t < required
            Chip(if (t == 0) text("gui.gtcalcboard.reflector.none") else "T$t", toggle(t == installed), toggle(weak), { CompatGregtechHardware.Reflectors.installReflector(node, t) }) {
                val refl = if (t == 0) null else CompatGregtechHardware.Reflectors.getReflectorForTier(t)
                val name = if (t == 0) text("gui.gtcalcboard.reflector.none") else refl?.getName() ?: text("gui.gtcalcboard.addon.reflector_tier_name", t)
                val desc = if (t == 0) text("gui.gtcalcboard.reflector.none_desc") else refl?.getDescription() ?: text("gui.gtcalcboard.addon.reflector_desc", t)
                chipTooltip(name, desc, chipState(if (weak) text("gui.gtcalcboard.config.reflector_req_tooltip", required) else null, toggle(t == installed), text("gui.gtcalcboard.reflector_met"), "gui.gtcalcboard.action.click_to_equip"))
            }
        }, if (startEU > 0) text("gui.gtcalcboard.config.fusion_start", compact(startEU)) else "", x, y + 21, w, 15, 48)
    }

    // ---- coils ----
    fun coilHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        controllerRow(d, k, node, x, y + 3, w, 15)
        val installed = Coils.getInstalledCoilTemperature(node)
        val required = requiredCoilTemp(node)
        labeledRow(d, k, 1, text("gui.gtcalcboard.config.row.coil"), Coils.getAllCoils().map { coil ->
            val current = toggle(coilTemp(coil) == installed)
            val weak = required > 0 && coilTemp(coil) < required
            Chip(Coils.getCoilShortLabel(coil), current, toggle(weak), { Coils.installCoil(node, coil) }) { chipTooltip(coil.getName(), coil.getDescription(), chipState(if (weak) text("gui.gtcalcboard.config.coil_req_tooltip", required) else null, current, text("gui.gtcalcboard.coil_met"), "gui.gtcalcboard.action.click_to_equip")) }
        }, "", x, y + 21, w, 15, 54)
    }

    // ---- Star Technology Hellforge: heating fluids ----
    fun hellForgeHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        HellForge.ensureDefaultHeat(node)
        controllerRow(d, k, node, x, y + 3, w, 15)
        val current = HellForge.getOperatingTemperature(node)
        val required = HellForge.getRequiredTemperature(node)
        labeledRow(d, k, 1, text("gui.gtcalcboard.config.row.heat"), HellForge.ALL_FLUIDS.map { fluid ->
            val temp = fluid.maxTempMK
            val weak = required > 0 && temp < required
            Chip(fmt("%,d MK", temp), toggle(temp == current), toggle(weak), { HellForge.setOperatingTemperature(node, temp) }) {
                val tt = mutableListOf<Component>(line(Theme.TEXT, fluid.displayName), line(Theme.MUTED, text("gui.gtcalcboard.hellforge.fluid_max_temp", fmt("%,d", temp), fluid.heatPerBucketMK)))
                if (required > 0 && !weak) tt.add(line(Theme.MUTED, text("gui.gtcalcboard.hellforge.infernal_parallel_tooltip", HellForge.computeInfernalParallelForTemp(required, temp), HellForge.computeExcessTiers(required, temp))))
                tt.add(chipState(if (weak) text("gui.gtcalcboard.node_warning.hellforge_temp_deficit", temp, required) else null, toggle(temp == current), text("gui.gtcalcboard.hellforge.active_fluid"), "gui.gtcalcboard.action.click_to_select"))
                tt
            }
        }, text("gui.gtcalcboard.hellforge.parallel_summary", node.totalParallel, HellForge.computeInfernalParallel(node)), x, y + 21, w, 15, 58)
    }

    // ---- combustion engines ----
    fun combustionHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        val total = node.effectiveTotalEUt
        val tier = node.targetTier ?: Voltage.EV
        val resetX = resetButton(k, x + w, y + 2) { clearCombustionBoosts(node) }
        val power = fmt("+%,.1f EU/t (%.2fA %s)", total, total / Math.max(1L, tier.voltage), tier.name)
        k.textRight(power, resetX - 8, y + 5, Theme.POWER)
        k.text(ClientDialogAddons.ellipsize(k.font, node.name, resetX - 16 - k.font.width(power) - x), x, y + 5, Theme.TEXT)
        if (CompatGregtechCombustion.isLargeCombustionEngine(node)) { oxygenBoost(d, k, node, "gui.gtcalcboard.addon.oxygen_boost", "gtceu:oxygen_boost", CompatGregtech.Properties.OXYGEN_BOOST, toggle(CompatGregtechCombustion.isOxygenBoosted(node)), x, y + 20) }
        else if (CompatGregtechCombustion.isExtremeCombustionEngine(node)) { oxygenBoost(d, k, node, "gui.gtcalcboard.addon.liquid_oxygen_boost", "gtceu:liquid_oxygen_boost", CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, toggle(CompatGregtechCombustion.isLiquidOxygenBoosted(node)), x, y + 20) }
        else {
            var bx = x
            if (CompatGregtechCombustion.isStarTModule(node)) {
                val oxidizer = node.properties.get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE)
                val on = !blank(oxidizer) && !oxidizer.equals("none", ignoreCase = true)
                if (k.checkbox(text(if (on) "gui.gtcalcboard.config.oxidizer_on" else "gui.gtcalcboard.config.oxidizer", CompatGregtechCombustion.getOxidizerDisplayName(oxidizer)), x - 4, y + 20, 230, 16, toggle(on)) { toggleStarTOxidizer(node) }) { d.deferredTooltip = listOf(line(Theme.TEXT, text("gui.gtcalcboard.tooltip.oxidizer_boost")), line(Theme.MUTED, text("gui.gtcalcboard.tooltip.click_toggle"))) }
                bx += 234
            }
            if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
                val coolant = CompatGregtechCombustion.getMCFCoolantType(node)
                if (k.tab(text("gui.gtcalcboard.config.coolant", coolant.label), bx, y + 20, 150, 16, toggle(coolant != CompatGregtechCombustion.Coolant.NONE)) { cycleStarTCoolant(node) }) { d.deferredTooltip = listOf(line(Theme.TEXT, text("gui.gtcalcboard.tooltip.coolant_boost")), line(Theme.MUTED, text("gui.gtcalcboard.tooltip.click_next_coolant"))) }
            }
        }
    }

    /** The oxygen toggle of a Large or Extreme Combustion Engine. */
    fun oxygenBoost(d: ClientDialogMachine, k: Kit, node: CoreModelNode, key: String, addonId: String, prop: CoreModelProps.Key<Boolean>, on: Toggle, x: Int, y: Int) {
        val hov = k.checkbox(text(key), x - 4, y, 260, 16, on) {
            val addon = if (on == Toggle.ON) null else CoreCatalogAddon.Catalog.getInstance().getAddon(addonId)
            if (on == Toggle.ON || addon != null) node.addons.removeIf { addonId == it.id }
            if (addon != null) node.addons.add(addon)
            node.properties.set(prop, on == Toggle.OFF)
            CompatGregtechCombustion.syncCombustionInputs(node)
        }
        if (hov) d.deferredTooltip = listOf(line(Theme.TEXT, text(key)), line(Theme.MUTED, text("$key.desc")), line(Theme.MUTED, text("gui.gtcalcboard.tooltip.click_toggle")))
    }

    /** A Reset button that ends at right. Returns its left edge. */
    fun resetButton(k: Kit, right: Int, y: Int, reset: Runnable): Int {
        val label = text("gui.gtcalcboard.rotor.reset_btn")
        val w = k.font.width(label) + 12
        k.button(label, right - w, y, w, 14, reset)
        return right - w
    }

    fun toggleStarTOxidizer(node: CoreModelNode) {
        if (CompatGregtechCombustion.isOxidizerBoosted(node)) {
            node.addons.removeIf { CompatGregtechCombustion.Addon.isOxidizerAddon(it) }
            node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none")
        }
        else {
            val addonId = CompatGregtechCombustion.getExpectedOxidizerAddonId(node)
            val oxType = CompatGregtechCombustion.getExpectedOxidizerPropertyType(node)
            if (addonId != null && oxType != null) {
                node.addons.removeIf { CompatGregtechCombustion.Addon.isOxidizerAddon(it) }
                CoreCatalogAddon.Catalog.getInstance().getAddon(addonId)?.let { node.addons.add(it) }
                node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, oxType)
            }
        }
        CompatGregtechCombustion.syncCombustionInputs(node)
    }

    /** None, then distilled water, then deionized water, then none again. */
    fun cycleStarTCoolant(node: CoreModelNode) {
        val next = CompatGregtechCombustion.getMCFCoolantType(node).next()
        node.addons.removeIf { CompatGregtechCombustion.Addon.isCoolantAddon(it) }
        if (next != CompatGregtechCombustion.Coolant.NONE) CoreCatalogAddon.Catalog.getInstance().getAddon(next.addonId())?.let { node.addons.add(it) }
        CompatGregtechCombustion.setMCFCoolantType(node, next)
    }

    fun clearCombustionBoosts(node: CoreModelNode) {
        node.addons.removeIf { it.category === Category.MULTIBLOCK_TRAIT }
        node.properties.set(CompatGregtech.Properties.OXYGEN_BOOST, false)
        node.properties.set(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, false)
        node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none")
        node.properties.set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, CompatGregtechCombustion.Coolant.NONE)
        node.parallel = 1
        node.customParallel = 0
        CompatGregtechCombustion.syncCombustionInputs(node)
    }

    // ---- boilers and steam ----
    fun boilerHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        k.text(text("gui.gtcalcboard.boiler_type_title"), x, y + 4, Theme.TEXT)
        val current = BoilerTier.getBoilerTier(node)
        val throttle = node.boilerThrottle
        if (current.build == Build.MULTIBLOCK) {
            val tx = x + w - 190
            k.textRight(text("gui.gtcalcboard.boiler_throttle"), tx - 6, y + 4, Theme.MUTED)
            k.button("-", tx, y + 1, 14, 14) { node.boilerThrottle = Math.max(25, throttle - 5) }
            k.textCenter("$throttle%", tx + 30, y + 4, Theme.TEXT)
            k.button("+", tx + 46, y + 1, 14, 14) { node.boilerThrottle = Math.min(100, throttle + 5) }
            for (i in 1..4) {
                val pct = i * 25
                k.tab("$pct%", tx + 35 + i * 31, y + 1, 28, 14, toggle(throttle == pct)) { node.boilerThrottle = pct }
            }
        }
        val liquid = toggle(node.isLiquidBoilerRecipe)
        var bx = x
        for (tier in BoilerTier.entries) {
            val next = CompatGui.option(k, tier.displayName, bx, y, 70, toggle(current == tier)) {
                node.machineIcon = tier.getDefaultIcon(liquid)
                node.setMultiblock(tier.build)
            }
            if (k.hover(bx, y + 18, next - 4 - bx, 16)) {
                val mult = if (tier.build == Build.MULTIBLOCK) throttle / 100.0 else 1.0
                val steam = tier.getSteamRatePerSec(liquid) * mult
                d.deferredTooltip = listOf(line(Theme.TEXT, tier.displayName), line(Theme.MUTED, text("gui.gtcalcboard.summary.fuel_burn_speed", fmt("%.2f", tier.getSpeedMultiplier(liquid) * mult), if (mult < 1) " (" + text("gui.gtcalcboard.boiler_throttle") + " " + throttle + "%)" else "")), line(Theme.MUTED, text("gui.gtcalcboard.summary.steam_output", fmt("%,.0f", steam), fmt("%,.0f", steam / 20.0))))
            }
            bx = next
        }
    }

    /** A single block: the Machine row, then its tier, steam ones first. */
    fun singleHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        val steam = if (node.supportsSteamMode()) listOf(SteamMode.LOW_PRESSURE, SteamMode.HIGH_PRESSURE).map { m -> Chip(m.displayName, toggle(node.steamMode == m), Toggle.OFF, { node.steamMode = m }) { listOf(line(Theme.TEXT, m.displayName), line(Theme.MUTED, text("gui.gtcalcboard.config.steam_speed", fmt("%.1fx", 1 / m.durationMultiplier)))) } } else listOf()
        val tiers = Voltage.entries.filter { it == node.targetTier || node.getWorkstationForTierFromList(it) != null }.map { t -> Chip(t.name, toggle(!node.steamMode.isSteam && node.targetTier == t), Toggle.OFF, { setTier(node, t) }, null).apply { tier = t } }
        if (steam.isEmpty() && tiers.size <= 1) {
            controllerRow(d, k, node, x, y + 12, w, 16)
            return
        }
        controllerRow(d, k, node, x, y + 3, w, 15)
        labeledRow(d, k, 1, text("gui.gtcalcboard.config.row.tier"), steam + tiers, "", x, y + 21, w, 15, 26)
    }

    /** An electric single block at this tier, as the Details panel's tier grid does. */
    fun setTier(node: CoreModelNode, tier: Voltage) {
        node.steamMode = SteamMode.NONE
        node.targetTier = tier
        CoreModelNodeLogic.Workstations.getWorkstationForTier(node, tier)?.let { node.machineIcon = it }
        CompatGregtechTurbines.syncTurbineMachineIcon(node)
    }

    // ---- large turbines ----
    fun turbineHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        val pmax = CompatGregtechPower.getMaxParallelCapacity(node)
        val bottleneck = CompatGregtechTurbines.isDynamoBottleneck(node)
        val pmaxText = text("gui.gtcalcboard.config.pmax", pmax) + (if (bottleneck) " ⚠" else "")
        val pmaxW = k.font.width(pmaxText) + 12
        if (k.button(pmaxText, x + w - pmaxW, y + 2, pmaxW, 14, if (bottleneck) Kit.Style.DANGER else Kit.Style.NORMAL) { node.parallel = pmax }) d.deferredTooltip = pmaxTooltip(node, pmax, toggle(bottleneck))
        val resetX = resetButton(k, x + w - pmaxW - 4, y + 2) { resetRotor(node) }
        rotorSummary(d, k, node, x, y + 2, resetX - 8 - x)
        val by = y + 20
        stepper(d, k, text("gui.gtcalcboard.config.turbine_holder_tier"), CompatGregtechTurbines.getRotorHolderTier(node), x, by, 96, Toggle.OFF) { CompatGregtechTurbines.cycleRotorHolderTier(node, it) }
        val dynamoHover = stepper(d, k, text("gui.gtcalcboard.config.turbine_dynamo_tier"), CompatGregtechTurbines.getDynamoTier(node), x + 100, by, 96, toggle(bottleneck)) { CompatGregtechTurbines.cycleDynamoTier(node, it) } or stepper(d, k, text("gui.gtcalcboard.config.turbine_dynamo_amps", CompatGregtechTurbines.getDynamoAmperage(node)), null, x + 200, by, 76, toggle(bottleneck)) { CompatGregtechTurbines.cycleDynamoAmperage(node, it) }
        if (dynamoHover && bottleneck) d.deferredTooltip = listOf(line(Theme.PROBLEM, text("gui.gtcalcboard.tooltip.pmax_dynamo_bottleneck_hatch", compact(CompatGregtechTurbines.getDynamoMaxCapacity(node)), compact(CompatGregtechTurbines.getRotorHolderCapacity(node)))))
        val adapter = CoreMods.getAdapterForNode(node)
        if (adapter.supportsBoosterControl(node)) {
            val boost = adapter.getBoosterDisplayComponent(node)!!.string
            if (stepper(d, k, boost, null, x + 280, by, k.font.width(boost) + 12, Toggle.OFF) { adapter.cycleBooster(node, it) }) d.deferredTooltip = ArrayList<Component>().also { adapter.buildBoosterTooltip(node, it) }
        }
    }

    /** Rotor name, efficiency, power and lifespan on one line, with the full story in the tooltip. */
    fun rotorSummary(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        val rotor = node.rotorName.let { if (blank(it) || it.startsWith("Standard")) text("gui.gtcalcboard.rotor.standard") else it }
        val eff = "${node.rotorEfficiency}%"
        val power = "${node.rotorPower}%"
        val bonus = CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node)
        val hasRotor = CompatGregtechTurbines.hasRotorAddon(node)
        val hours = if (hasRotor) CompatGregtechTurbines.calculateRotorLifespanHours(node) else 0.0
        val wears = hours > 0 && !hours.isInfinite()
        k.text(ClientDialogAddons.ellipsize(k.font, text("gui.gtcalcboard.config.rotor_summary", rotor, eff + (if (bonus > 0) " +$bonus%" else ""), power) + (if (wears) fmt(", %.1f h", hours) else ""), w), x, y + 3, Theme.TEXT)
        if (!k.hover(x, y, w, 14)) return
        val tt = mutableListOf<Component>(line(Theme.TEXT, rotor), line(Theme.MUTED, text("gui.gtcalcboard.addon.rotor.efficiency", eff)), line(Theme.MUTED, text("gui.gtcalcboard.addon.rotor.power", power)))
        if (bonus > 0) tt.add(line(Theme.POWER, text("gui.gtcalcboard.config.holder_bonus_tooltip", "$bonus%", "${CompatGregtechTurbines.getTotalTurbineEfficiency(node)}%")))
        if (hasRotor) tt.add(line(Theme.MUTED, text("gui.gtcalcboard.tooltip.rotor_wear_rate") + fmt(": %,.2f dmg/s", CompatGregtechTurbines.calculateRotorWearPerSecond(node))))
        if (wears) {
            tt.add(line(Theme.MUTED, text("gui.gtcalcboard.tooltip.rotor_lifespan") + fmt(": %,.2f h", hours)))
            val replaced = CompatGregtechTurbines.calculateRotorReplacementRatePerHour(node)
            if (replaced > 0) tt.add(line(Theme.MUTED, text("gui.gtcalcboard.tooltip.rotor_replacement_rate") + fmt(": %,.4f /h", replaced)))
        }
        d.deferredTooltip = tt
    }

    /** A button that steps on click, back on right-click, and both ways with the wheel; it may end in a tier label. */
    fun stepper(d: ClientDialogMachine, k: Kit, label: String, tier: Voltage?, x: Int, y: Int, w: Int, problem: Toggle, step: (Int) -> Unit): Boolean {
        val hov = k.button(if (tier == null) label else "", x, y, w, 16, if (problem == Toggle.ON) Kit.Style.DANGER else Kit.Style.NORMAL) { step(if (d.button == 1) -1 else 1) }
        if (tier != null) {
            k.text(label, x + 6, y + 4, if (problem == Toggle.ON && !hov) Theme.PROBLEM else Theme.TEXT)
            ClientGui.TierLabel.draw(k.g, tier, x + w - 5 - ClientGui.TierLabel.width(tier), y + 3)
        }
        if (hov) {
            d.wheel = DoubleConsumer { delta ->
                step(if (delta > 0) 1 else -1)
                d.changed()
            }
        }
        return hov
    }

    fun compact(eut: Number) = CoreUtil.Numbers.formatCompactNumber(eut.toDouble())

    fun pmaxTooltip(node: CoreModelNode, pmax: Int, bottleneck: Toggle): List<Component> {
        val title = line(Theme.TEXT, text("gui.gtcalcboard.config.pmax_title") + ": " + pmax + "x")
        if (bottleneck == Toggle.OFF) return listOf(title, line(Theme.POWER, text("gui.gtcalcboard.tooltip.pmax_fully_utilized")), line(Theme.MUTED, text("gui.gtcalcboard.tooltip.pmax_max_cap", compact(CompatGregtechTurbines.getGeneratorMaxEUt(node)))))
        return listOf(title, line(Theme.PROBLEM, text("gui.gtcalcboard.tooltip.pmax_dynamo_limited")), line(Theme.MUTED, text("gui.gtcalcboard.tooltip.pmax_holder_cap", compact(CompatGregtechTurbines.getRotorHolderCapacity(node)), CompatGregtechTurbines.getRotorHolderMaxParallel(node))), line(Theme.MUTED, text("gui.gtcalcboard.tooltip.pmax_dynamo_cap", compact(CompatGregtechTurbines.getDynamoMaxCapacity(node)), pmax)), line(Theme.MUTED, text("gui.gtcalcboard.tooltip.pmax_dynamo_tip")))
    }

    fun resetRotor(node: CoreModelNode) {
        val adapter = CoreMods.getAdapterForNode(node)
        node.addons.filter { it.category === Category.ROTOR }.forEach { adapter.handleUninstallAddon(node, it) }
        node.rotorEfficiency = 100
        node.rotorPower = 100
        node.rotorName = CoreModelNode.STANDARD_ROTOR
    }
}
