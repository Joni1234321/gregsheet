package com.gtceu.calcboard.compat
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientDialogAddons
import com.gtceu.calcboard.client.ClientDialogMachine
import com.gtceu.calcboard.client.ClientDialogMachine.ChipRow.Chip
import com.gtceu.calcboard.client.ClientDialogMachine.Companion.line
import com.gtceu.calcboard.client.ClientGui
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.client.font
import com.gtceu.calcboard.compat.CompatGregtechHardware.Coils
import com.gtceu.calcboard.compat.CompatStarTech.HellForge
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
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
            !node.isMultiblock -> machineRow(dialog, k, x, y + 11)
            node.isFusion || CompatGregtechHardware.Fusion.isFusion(node) -> fusionHeader(dialog, k, node, x, y, w)
            HellForge.isHellForge(node) -> hellForgeHeader(dialog, k, node, x, y, w)
            isCoilMultiblock(node) -> coilHeader(dialog, k, node, x, y, w)
            CoreCatalogMultiblocks.isSteamMultiblock(node) -> {
                machineRow(dialog, k, x, y + 2)
                labeledRow(dialog, k, 1, tr("config.row.steam"),
                    listOf(SteamMode.LOW_PRESSURE, SteamMode.HIGH_PRESSURE).map { m -> Chip(m.displayName, toggle(node.steamMode == m), Toggle.OFF,
                        { node.steamMode = m }, null) },
                    "", x, y + 21, w, 15, 54)
            }
            else -> machineRow(dialog, k, x, y + 11)
        }
    }

    fun isCoilMultiblock(node: CoreModelNode): Boolean {
        val mbId = node.machineIcon ?: node.multiblockWorkstation
        if (mbId != null) {
            return CoreCatalogMultiblocks.isCoilMultiblock(mbId)
                || CompatGregtechHardware.CoilModifiers.getCoilMachineKind(mbId) != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC
        }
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
    /** One chip per controller. lock tells why a controller is too weak for the recipe, or gives null. */
    fun controllerChips(node: CoreModelNode, lock: (ResourceLocation) -> String?, pick: (ResourceLocation) -> Unit) =
        CoreModelNodeLogic.Workstations.getMultiblockWorkstations(node)
        .ifEmpty { if (node.isMultiblock) listOfNotNull(node.machineIcon) else listOf() }.map { id ->
        val locked = lock(id)
        val current = toggle(id == node.machineIcon)
        Chip(shortLabel(id), current, toggle(locked != null), { pick(id) }) {
            val item = item(id)
            listOf(line(Theme.TEXT, if (item != null && item !== Items.AIR) item.description.string else id.path), line(Theme.FAINT, id.toString()),
                chipState(locked, current, tr("config.active_controller"), "gui.gtcalcboard.action.click_to_select"))
        }
    }

    /** Last line of a chip's tooltip: why it can't run the recipe, that it is in use, or that a click picks it. */
    fun chipState(problem: String?, current: Toggle, currentText: String, clickKey: String): Component = when {
        problem != null -> line(Theme.PROBLEM, problem)
        current == Toggle.ON -> line(Theme.POWER, currentText)
        else -> line(Theme.MUTED, text(clickKey))
    }
    fun chipTooltip(name: String, description: String, state: Component) =
        listOf<Component>(line(Theme.TEXT, name)) + Pattern.compile("\n").split(description).map { line(Theme.MUTED, it) } + state

    /** The Machine row: the machine in use with its tags. A click goes to the list of machines. */
    fun machineRow(d: ClientDialogMachine, k: Kit, x: Int, y: Int) {
        k.text(tr("config.row.machine"), x, y + 5, Theme.MUTED)
        val e = d.machinesView.current() ?: return
        val left = x + ClientDialogAddons.LABEL_W
        val name = k.fit(e.displayName, 180)
        val w = 28 + font.width(name) + e.badges.filter { it.tier == null }.sumOf { it.width() + 3 }
        val hov = k.hit(left, y, w, 18) { d.setSelectedCategory(Category.MACHINE) }
        k.box(left, y, w, 18, if (hov) Theme.CARD_LINE else Theme.CARD, if (hov) Theme.HOVER_LINE else Theme.CARD_LINE)
        ClientDialogAddons.renderItem(k, e.itemStack, left + 2, y + 1)
        var cx = k.text(name, left + 21, y + 5, Theme.TEXT) + 4
        for (b in e.badges) {
            if (b.tier != null) continue
            k.box(cx, y + 2, b.width(), 14, Theme.SLOT, Theme.CARD_LINE)
            k.text(b.text, cx + 3, y + 5, b.color)
            cx += b.width() + 3
        }
        if (hov) d.deferredTooltip = e.tooltip.dropLast(1) + line(Theme.POWER, tr("config.pick_machine"))
    }

    fun shortLabel(id: ResourceLocation): String {
        val path = lower(id.path)
        if (has(path, "auxiliary_booster_fusion", "auxiliary_fusion",
            "aux_booster")) return when { has(path, "mk2", "mk_2", "ii", "aux2", "aux_2", "uiv") -> "Aux Mk2"; has(path, "mk3", "mk_3", "iii", "aux3", "aux_3", "opv") -> "Aux Mk3"; else -> "Aux Mk1" }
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
        val name = net.minecraft.ChatFormatting.stripFormatting(item.description.string).orEmpty().replace(Regex("\\[.*?\\]"), "").trim()
        if (name.contains("Fusion Reactor")) {
            for (mk in 6 downTo 1) { if (has(name, ROMAN[mk], "Mk $mk", "Mk.$mk", "MK $mk")) return "Fusion Mk$mk" }
            return "Fusion"
        }
        if (has(name, "Auxiliary Booster", "Auxiliary Fusion")) return if (has(name, "III", "3")) "Aux Mk3"
            else if (has(name, "II", "2")) "Aux Mk2" else "Aux Mk1"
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
        labeledRow(d, k, 0, tr("config.row.machine"), controllerChips(node,
            { id -> CompatGregtechMachines.Workstations.extractVoltageTierFromIcon(id).let { tier -> if (minTier == null || tier == null || tier >= minTier) null else tr("config.fusion_req_tooltip", minTier.name) } }) { id ->
            node.machineIcon = id
            CompatGregtechMachines.Workstations.extractVoltageTierFromIcon(id)?.let { node.targetTier = it }
        }, "", x, y + 3, w, 15, 68)
        val installed = node.installedReflectorTier
        val required = node.properties.get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER)
        labeledRow(d, k, 1, tr("config.row.reflector"), CompatGregtechHardware.Reflectors.availableReflectorTiers.map { t ->
            val weak = required > 0 && t < required
            Chip(if (t == 0) tr("reflector.none") else "T$t", toggle(t == installed), toggle(weak),
                { CompatGregtechHardware.Reflectors.installReflector(node, t) }) {
                val refl = if (t == 0) null else CompatGregtechHardware.Reflectors.getReflectorForTier(t)
                val name = if (t == 0) tr("reflector.none") else refl?.name ?: tr("addon.reflector_tier_name", t)
                val desc = if (t == 0) tr("reflector.none_desc") else refl?.description ?: tr("addon.reflector_desc", t)
                chipTooltip(name, desc,
                    chipState(if (weak) tr("config.reflector_req_tooltip", required) else null, toggle(t == installed), tr("reflector_met"), "gui.gtcalcboard.action.click_to_equip"))
            }
        }, if (startEU > 0) tr("config.fusion_start", compact(startEU)) else "", x, y + 21, w, 15, 48)
    }

    // ---- coils ----
    fun coilHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        machineRow(d, k, x, y + 2)
        val installed = Coils.getInstalledCoilTemperature(node)
        val required = requiredCoilTemp(node)
        labeledRow(d, k, 1, tr("config.row.coil"), Coils.allCoils.map { coil ->
            val current = toggle(coilTemp(coil) == installed)
            val weak = required > 0 && coilTemp(coil) < required
            Chip(Coils.getCoilShortLabel(coil), current, toggle(weak), { Coils.installCoil(node, coil) }) {
                chipTooltip(coil.name, coil.description,
                    chipState(if (weak) tr("config.coil_req_tooltip", required) else null, current, tr("coil_met"), "gui.gtcalcboard.action.click_to_equip"))
            }
        }, "", x, y + 21, w, 15, 54)
    }

    // ---- Star Technology Hellforge: heating fluids ----
    fun hellForgeHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        HellForge.ensureDefaultHeat(node)
        machineRow(d, k, x, y + 2)
        val current = HellForge.getOperatingTemperature(node)
        val required = HellForge.getRequiredTemperature(node)
        labeledRow(d, k, 1, tr("config.row.heat"), HellForge.ALL_FLUIDS.map { fluid ->
            val temp = fluid.maxTempMK
            val weak = required > 0 && temp < required
            Chip(fmt("%,d MK", temp), toggle(temp == current), toggle(weak), { HellForge.setOperatingTemperature(node, temp) }) {
                val tt = mutableListOf<Component>(line(Theme.TEXT, fluid.displayName),
                    line(Theme.MUTED, tr("hellforge.fluid_max_temp", fmt("%,d", temp), fluid.heatPerBucketMK)))
                if (required > 0 && !weak) {
                    tt.add(line(Theme.MUTED,
                        tr("hellforge.infernal_parallel_tooltip", HellForge.computeInfernalParallelForTemp(required, temp), HellForge.computeExcessTiers(required, temp))))
                }
                tt.add(chipState(if (weak) tr("node_warning.hellforge_temp_deficit", temp, required) else null, toggle(temp == current),
                    tr("hellforge.active_fluid"), "gui.gtcalcboard.action.click_to_select"))
                tt
            }
        }, tr("hellforge.parallel_summary", node.totalParallel, HellForge.computeInfernalParallel(node)), x, y + 21, w, 15, 58)
    }

    // ---- combustion engines ----
    fun combustionHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        val total = node.effectiveTotalEUt
        val tier = node.targetTier ?: Voltage.EV
        val resetX = resetButton(k, x + w, y + 2) { clearCombustionBoosts(node) }
        val power = fmt("+%,.1f EU/t (%.2fA %s)", total, total / Math.max(1L, tier.voltage), tier.name)
        k.textRight(power, resetX - 8, y + 5, Theme.POWER)
        labeledRow(d, k, 0, tr("config.row.tier"),
            CompatGregtechCombustion.availableCombustionTiers.map { t -> Chip(t.name, toggle(node.targetTier == t), Toggle.OFF,
                { CompatGregtechCombustion.syncCombustionMachine(node, t) }, null).apply { this.tier = t } },
            "", x, y + 2, resetX - 16 - font.width(power) - x, 15, 26)
        if (CompatGregtechCombustion.isLargeCombustionEngine(node)) {
            oxygenBoost(d, k, node, "gui.gtcalcboard.addon.oxygen_boost", "gtceu:oxygen_boost", CompatGregtech.Properties.OXYGEN_BOOST,
                toggle(CompatGregtechCombustion.isOxygenBoosted(node)), x, y + 20)
        }
        else if (CompatGregtechCombustion.isExtremeCombustionEngine(node)) {
            oxygenBoost(d, k, node, "gui.gtcalcboard.addon.liquid_oxygen_boost", "gtceu:liquid_oxygen_boost", CompatGregtech.Properties.LIQUID_OXYGEN_BOOST,
                toggle(CompatGregtechCombustion.isLiquidOxygenBoosted(node)), x, y + 20)
        }
        else {
            var bx = x
            if (CompatGregtechCombustion.isStarTModule(node)) {
                val oxidizer = node.properties.get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE)
                val on = !blank(oxidizer) && !oxidizer.equals("none", ignoreCase = true)
                if (k.checkbox(tr(if (on) "config.oxidizer_on" else "config.oxidizer", CompatGregtechCombustion.getOxidizerDisplayName(oxidizer)), x - 4,
                    y + 20, 230, 16, toggle(on)) { toggleStarTOxidizer(node) }) {
                    d.deferredTooltip = listOf(line(Theme.TEXT, tr("tooltip.oxidizer_boost")), line(Theme.MUTED, tr("tooltip.click_toggle")))
                }
                bx += 234
            }
            if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
                val coolant = CompatGregtechCombustion.getMCFCoolantType(node)
                if (k.tab(tr("config.coolant", coolant.label), bx, y + 20, 150, 16,
                    toggle(coolant != CompatGregtechCombustion.Coolant.NONE)) { cycleStarTCoolant(node) }) {
                    d.deferredTooltip = listOf(line(Theme.TEXT, tr("tooltip.coolant_boost")), line(Theme.MUTED, tr("tooltip.click_next_coolant")))
                }
            }
        }
    }

    /** The oxygen toggle of a Large or Extreme Combustion Engine. */
    fun oxygenBoost(d: ClientDialogMachine, k: Kit, node: CoreModelNode, key: String, addonId: String, prop: CoreModelProps.Key<Boolean>, on: Toggle, x: Int,
        y: Int) {
        val hov = k.checkbox(text(key), x - 4, y, 260, 16, on) {
            val addon = if (on == Toggle.ON) null else CoreCatalogAddon.Catalog.getAddon(addonId)
            if (on == Toggle.ON || addon != null) node.addons.removeIf { addonId == it.id }
            if (addon != null) node.addons.add(addon)
            node.properties.set(prop, on == Toggle.OFF)
            CompatGregtechCombustion.syncCombustionInputs(node)
        }
        if (hov) d.deferredTooltip = listOf(line(Theme.TEXT, text(key)), line(Theme.MUTED, text("$key.desc")), line(Theme.MUTED, tr("tooltip.click_toggle")))
    }

    /** A Reset button that ends at right. Returns its left edge. */
    fun resetButton(k: Kit, right: Int, y: Int, reset: Runnable): Int {
        val label = tr("rotor.reset_btn")
        val w = font.width(label) + 12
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
                CoreCatalogAddon.Catalog.getAddon(addonId)?.let { node.addons.add(it) }
                node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, oxType)
            }
        }
        CompatGregtechCombustion.syncCombustionInputs(node)
    }

    /** None, then distilled water, then deionized water, then none again. */
    fun cycleStarTCoolant(node: CoreModelNode) {
        val next = CompatGregtechCombustion.getMCFCoolantType(node).next()
        node.addons.removeIf { CompatGregtechCombustion.Addon.isCoolantAddon(it) }
        if (next != CompatGregtechCombustion.Coolant.NONE) CoreCatalogAddon.Catalog.getAddon(next.addonId())?.let { node.addons.add(it) }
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
        k.text(tr("boiler_type_title"), x, y + 4, Theme.TEXT)
        val current = BoilerTier.getBoilerTier(node)
        val throttle = node.boilerThrottle
        if (current.build == Build.MULTIBLOCK) {
            val tx = x + w - 190
            k.textRight(tr("boiler_throttle"), tx - 6, y + 4, Theme.MUTED)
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
                d.deferredTooltip = listOf(line(Theme.TEXT, tier.displayName),
                    line(Theme.MUTED,
                        tr("summary.fuel_burn_speed", fmt("%.2f", tier.getSpeedMultiplier(liquid) * mult), if (mult < 1) " (" + tr("boiler_throttle") + " " + throttle + "%)" else "")),
                    line(Theme.MUTED, tr("summary.steam_output", fmt("%,.0f", steam), fmt("%,.0f", steam / 20.0))))
            }
            bx = next
        }
    }

    // ---- large turbines ----
    fun turbineHeader(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        val pmax = CompatGregtechPower.getMaxParallelCapacity(node)
        val bottleneck = CompatGregtechTurbines.isDynamoBottleneck(node)
        val pmaxText = tr("config.pmax", pmax) + (if (bottleneck) " ⚠" else "")
        val pmaxW = font.width(pmaxText) + 12
        if (k.button(pmaxText, x + w - pmaxW, y + 2, pmaxW, 14, if (bottleneck) Kit.Style.DANGER else Kit.Style.NORMAL) { node.parallel = pmax }) {
            d.deferredTooltip = pmaxTooltip(node, pmax, toggle(bottleneck))
        }
        val resetX = resetButton(k, x + w - pmaxW - 4, y + 2) { resetRotor(node) }
        rotorSummary(d, k, node, x, y + 2, resetX - 8 - x)
        val by = y + 20
        stepper(d, k, tr("config.turbine_holder_tier"), CompatGregtechTurbines.getRotorHolderTier(node), x, by, 96, Toggle.OFF) {
            CompatGregtechTurbines.cycleRotorHolderTier(node, it)
        }
        val dynamoHover = stepper(d, k, tr("config.turbine_dynamo_tier"), CompatGregtechTurbines.getDynamoTier(node), x + 100, by, 96, toggle(bottleneck)) { CompatGregtechTurbines.cycleDynamoTier(node, it) } or stepper(d,
            k, tr("config.turbine_dynamo_amps", CompatGregtechTurbines.getDynamoAmperage(node)), null, x + 200, by, 76, toggle(bottleneck)) {
            CompatGregtechTurbines.cycleDynamoAmperage(node, it)
        }
        if (dynamoHover && bottleneck) {
            d.deferredTooltip = listOf(line(Theme.PROBLEM,
                tr("tooltip.pmax_dynamo_bottleneck_hatch", compact(CompatGregtechTurbines.getDynamoMaxCapacity(node)), compact(CompatGregtechTurbines.getRotorHolderCapacity(node)))))
        }
        val adapter = CoreMods.getAdapterForNode(node)
        if (adapter.supportsBoosterControl(node)) {
            val boost = adapter.getBoosterDisplayComponent(node)!!.string
            if (stepper(d, k, boost, null, x + 280, by, font.width(boost) + 12,
                Toggle.OFF) { adapter.cycleBooster(node, it) }) d.deferredTooltip = ArrayList<Component>().also {
                adapter.buildBoosterTooltip(node, it)
            }
        }
    }

    /** Rotor name, efficiency, power and lifespan on one line, with the full story in the tooltip. */
    fun rotorSummary(d: ClientDialogMachine, k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
        val rotor = node.rotorName.let { if (blank(it) || it.startsWith("Standard")) tr("rotor.standard") else it }
        val eff = "${node.rotorEfficiency}%"
        val power = "${node.rotorPower}%"
        val bonus = CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node)
        val hasRotor = CompatGregtechTurbines.hasRotorAddon(node)
        val hours = if (hasRotor) CompatGregtechTurbines.calculateRotorLifespanHours(node) else 0.0
        val wears = hours > 0 && !hours.isInfinite()
        k.text(ClientDialogAddons.ellipsize(tr("config.rotor_summary", rotor, eff + (if (bonus > 0) " +$bonus%" else ""), power) + (if (wears) fmt(", %.1f h", hours) else ""), w),
            x, y + 3, Theme.TEXT)
        if (!k.hover(x, y, w, 14)) return
        val tt = mutableListOf<Component>(line(Theme.TEXT, rotor), line(Theme.MUTED, tr("addon.rotor.efficiency", eff)),
            line(Theme.MUTED, tr("addon.rotor.power", power)))
        if (bonus > 0) tt.add(line(Theme.POWER, tr("config.holder_bonus_tooltip", "$bonus%", "${CompatGregtechTurbines.getTotalTurbineEfficiency(node)}%")))
        if (hasRotor) tt.add(line(Theme.MUTED, tr("tooltip.rotor_wear_rate") + fmt(": %,.2f dmg/s", CompatGregtechTurbines.calculateRotorWearPerSecond(node))))
        if (wears) {
            tt.add(line(Theme.MUTED, tr("tooltip.rotor_lifespan") + fmt(": %,.2f h", hours)))
            val replaced = CompatGregtechTurbines.calculateRotorReplacementRatePerHour(node)
            if (replaced > 0) tt.add(line(Theme.MUTED, tr("tooltip.rotor_replacement_rate") + fmt(": %,.4f /h", replaced)))
        }
        d.deferredTooltip = tt
    }

    /** A button that steps on click, back on right-click, and both ways with the wheel; it may end in a tier label. */
    fun stepper(d: ClientDialogMachine, k: Kit, label: String, tier: Voltage?, x: Int, y: Int, w: Int, problem: Toggle, step: (Int) -> Unit): Boolean {
        val hov = k.button(if (tier == null) label else "", x, y, w, 16, if (problem == Toggle.ON) Kit.Style.DANGER else Kit.Style.NORMAL) {
            step(if (d.button == 1) -1 else 1)
        }
        if (tier != null) {
            k.text(label, x + 6, y + 4, if (problem == Toggle.ON && !hov) Theme.PROBLEM else Theme.TEXT)
            ClientGui.TierLabel.draw(k.g, tier, x + w - 5 - ClientGui.TierLabel.WIDTH, y + 3)
        }
        if (hov) {
            d.wheel = DoubleConsumer { delta ->
                step(if (delta > 0) 1 else -1)
                d.changed()
            }
        }
        return hov
    }

    fun compact(eut: Number) = Numbers.formatCompactNumber(eut.toDouble())

    fun pmaxTooltip(node: CoreModelNode, pmax: Int, bottleneck: Toggle): List<Component> {
        val title = line(Theme.TEXT, tr("config.pmax_title") + ": " + pmax + "x")
        if (bottleneck == Toggle.OFF) {
            return listOf(title, line(Theme.POWER, tr("tooltip.pmax_fully_utilized")),
                line(Theme.MUTED, tr("tooltip.pmax_max_cap", compact(CompatGregtechTurbines.getGeneratorMaxEUt(node)))))
        }
        return listOf(title, line(Theme.PROBLEM, tr("tooltip.pmax_dynamo_limited")),
            line(Theme.MUTED,
                tr("tooltip.pmax_holder_cap", compact(CompatGregtechTurbines.getRotorHolderCapacity(node)), CompatGregtechTurbines.getRotorHolderMaxParallel(node))),
            line(Theme.MUTED, tr("tooltip.pmax_dynamo_cap", compact(CompatGregtechTurbines.getDynamoMaxCapacity(node)), pmax)),
            line(Theme.MUTED, tr("tooltip.pmax_dynamo_tip")))
    }

    fun resetRotor(node: CoreModelNode) {
        val adapter = CoreMods.getAdapterForNode(node)
        node.addons.filter { it.category === Category.ROTOR }.forEach { adapter.handleUninstallAddon(node, it) }
        node.rotorEfficiency = 100
        node.rotorPower = 100
        node.rotorName = CoreModelNode.STANDARD_ROTOR
    }
}
