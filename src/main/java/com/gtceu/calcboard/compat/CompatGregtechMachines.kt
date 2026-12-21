package com.gtceu.calcboard.compat
import com.gtceu.calcboard.compat.CompatGregtech.Archetype
import com.gtceu.calcboard.compat.CompatGregtechAddons.Hatch.HatchType
import com.gtceu.calcboard.compat.CompatGregtechHatches.EnergyCalculator
import com.gtceu.calcboard.compat.CompatGregtechParts.IoKind
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.SteamMode
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreSolver.Wiring
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.addUnique
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.hasWord
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.lower
import java.lang.reflect.Modifier
import java.util.EnumMap
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.registries.ForgeRegistries
object CompatGregtechMachines {
    /** Checks GregTech limits: reflector tier, coil heat, hatch tiers and slots, turbine fuel, tanks, fusion tier. Every warning makes the node invalid. */
    object Validator {
        fun validateNode(node: CoreModelNode, graph: CoreModelGraph?, warnings: MutableList<Component>?): Boolean {
            var valid = true
            fun warn(key: String, vararg args: Any?) {
                warnings?.add(Component.translatable(key, *args))
                valid = false
            }
            if (CompatGregtechCombustion.isCombustionEngine(node) && (node.parallel != 1 || node.customParallel != 0)) {
                node.parallel = 1
                node.customParallel = 0
            }
            val req = node.properties.get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER)
            val inst = node.installedReflectorTier
            if (req > 0 && inst < req) warn("gui.gtcalcboard.reflector_required_warning", req, if (inst > 0) "T$inst" else Component.translatable("gui.gtcalcboard.none_plain"))
            val reqTemp = node.properties.get(CompatGregtech.Properties.EBF_TEMPERATURE).takeIf { it > 0 } ?: node.recipeTemperature
            if (reqTemp > 0) {
                val hellForge = CompatStarTech.HellForge.isHellForge(node)
                val curTemp = if (hellForge) CompatStarTech.HellForge.getOperatingTemperature(node) else CompatGregtechHardware.Coils.getInstalledCoilTemperature(node)
                if (curTemp < reqTemp) warn(if (hellForge) "gui.gtcalcboard.node_warning.hellforge_temp_deficit" else "gui.gtcalcboard.node_warning.coil_temp_deficit", curTemp, reqTemp)
            }
            if (EnergyCalculator.requiresEnergyHatch(node)) {
                // A generator's dynamo hatches only need to carry its output.
                if (!EnergyCalculator.hasEnergyHatch(node)) { warn("gui.gtcalcboard.node_warning.energy_hatch_missing") }
                else if (!(node.isGenerator && EnergyCalculator.getMaxEUtCapacity(node) >= Math.ceil(node.baseEUt * node.combinedEutMultiplier).toLong())) {
                    val hatchTier = EnergyCalculator.getPrimaryEnergyHatchTier(node)
                    if (node.isGenerator) { warn("gui.gtcalcboard.node_warning.energy_hatch_tier_deficit", node.recipeTier.name, hatchTier?.name ?: "?") }
                    else if (hatchTier != null && hatchTier < node.recipeTier) { warn("gui.gtcalcboard.node_warning.energy_hatch_tier_deficit", node.recipeTier.name, hatchTier.name) }
                }
            }
            else if (!node.isMultiblock && !node.isGenerator && !node.isModule && node.energyType == Energy.ELECTRIC_EU && !node.steamMode.isSteam) {
                val curTier = node.targetTier
                if (curTier != null && curTier < node.recipeTier) warn("gui.gtcalcboard.node_warning.voltage_tier_deficit", node.recipeTier.name, curTier.name)
            }
            if (graph != null && CompatGregtechTurbines.isTurbine(node)) {
                for (inIdx in node.inputs.indices) {
                    val stats = graph.getInputPortStats(node, inIdx)
                    if (stats.wiring == Wiring.WIRED && stats.isNominalDeficit) warn("gui.gtcalcboard.turbine_flow_deficit_warning", node.inputs[inIdx].displayName, Math.round(stats.percent).toInt())
                }
            }
            // Hatches and buses the player equipped must offer enough slots for the recipe; a kind is checked only when the player added a hatch of it.
            val equipped = EnumMap<IoKind, Int>(IoKind::class.java)
            var maxOutputTankCapacityMB = 0L
            for (h in node.addons.filterIsInstance<CompatGregtechAddons.Hatch>()) {
                val kinds = IoKind.of(h.hatchType)
                for (kind in kinds) equipped.merge(kind, if (h.hatchType == HatchType.ME_PATTERN_PROVIDER) 36 else h.slotCapacity) { a, b -> a + b }
                if (IoKind.FLUID_OUT in kinds) maxOutputTankCapacityMB = Math.max(maxOutputTankCapacityMB, h.tankCapacityMB / Math.max(1, h.slotCapacity))
            }
            val liveOutputs = node.outputs.filterIndexed { i, _ -> node.getEffectiveOutputChance(i) > 0.0 }
            for ((kind, have) in equipped) {
                val need = when (kind) {
                    IoKind.ITEM_OUT -> liveOutputs.count { it.isItem }
                    IoKind.FLUID_OUT -> liveOutputs.count { it.isFluid }
                    else -> kind.recipeSlots(node)
                }
                if (need > have) warn("gui.gtcalcboard.node_warning." + kind.deficitKey, need, have)
            }
            if (equipped.containsKey(IoKind.FLUID_OUT) && maxOutputTankCapacityMB > 0) {
                for (out in node.outputs) {
                    if (!out.isFluid) continue
                    val batchMB = out.amount * node.totalParallel
                    if (batchMB > maxOutputTankCapacityMB) warn("gui.gtcalcboard.node_warning.tank_capacity_overflow", out.displayName, Math.round(batchMB).toInt(), maxOutputTankCapacityMB)
                }
            }
            // A distillation tower: one single-slot output hatch per layer, no more hatches than outputs.
            if (CompatGregtechAddons.Compatibility.isDistillationTower(node)) {
                val reqFluidOutDT = node.outputs.count { it.isFluid }
                var installedFluidOutHatches = 0
                for (h in node.addons.filterIsInstance<CompatGregtechAddons.Hatch>()) {
                    if (h.hatchType != HatchType.FLUID_OUTPUT && h.hatchType != HatchType.DUAL_OUTPUT) continue
                    if (h.slotCapacity > 1) warn("gui.gtcalcboard.node_warning.dt_multi_fluid_unsupported", h.getName())
                    installedFluidOutHatches++
                }
                if (installedFluidOutHatches > reqFluidOutDT && reqFluidOutDT > 0) warn("gui.gtcalcboard.node_warning.dt_excess_output_hatches", installedFluidOutHatches, reqFluidOutDT)
            }
            if (node.isFusion) {
                for (eh in node.addons.filterIsInstance<CompatGregtechAddons.EnergyHatch>()) { if (eh.tier != node.targetTier) warn("gui.gtcalcboard.node_warning.fusion_energy_hatch_tier_mismatch", node.targetTier?.name ?: "?", eh.tier.name) }
            }
            return valid
        }
    }

    /** Selects preferred multiblock workstations and controllers for recipes and nodes. */
    object WorkstationSelector {
        fun getPreferredMultiblockWorkstation(node: CoreModelNode, availableWorkstations: List<ResourceLocation>): ResourceLocation? {
            if (CompatGregtechHardware.Fusion.isFusion(node)) {
                // The fusion reactor of the recipe's minimum tier, else the lowest one above it.
                val minTier = CompatGregtechHardware.Fusion.getMinFusionVoltageTier(node)
                availableWorkstations.mapNotNull { ws -> Workstations.extractVoltageTierFromIcon(ws)?.takeIf { it >= minTier }?.let { ws to it } }.minByOrNull { it.second }?.let { return it.first }
            }
            // Preferences in order: named after the recipe category, a "large_" machine, a plain base machine, then any multiblock.
            val catId = node.recipeCategoryId
            val preferences = listOf<(ResourceLocation) -> Boolean>({ catId != null && CoreCatalogMultiblocks.isMultiblock(it) && it.path.equals(catId.path, ignoreCase = true) }, { CoreCatalogMultiblocks.isMultiblock(it) && lowerPath(it).startsWith("large_") }, { isBaseMultiblockWithoutUpgradeTraits(it) && !isUpgradeVariantPrefix(lowerPath(it)) }, { isBaseMultiblockWithoutUpgradeTraits(it) }, { CoreCatalogMultiblocks.isMultiblock(it) && !isUpgradeVariantPrefix(lowerPath(it)) && !lowerPath(it).startsWith("advanced_") }, { CoreCatalogMultiblocks.isMultiblock(it) })
            for (preference in preferences) availableWorkstations.firstOrNull(preference)?.let { return it }
            return null
        }

        fun lowerPath(id: ResourceLocation) = lower(id.path)
        fun isBaseMultiblockWithoutUpgradeTraits(ws: ResourceLocation) = CoreCatalogMultiblocks.isMultiblock(ws) && !CoreCatalogMultiblocks.supportsThroughputBoosting(ws) && !CoreCatalogMultiblocks.supportsBulkProcessing(ws) && !CoreCatalogMultiblocks.isThreadingMultiblock(ws)
        fun isUpgradeVariantPrefix(path: String) = arrayOf("mega_", "extreme_", "incomprehensible_", "yielding_", "super_", "supreme_", "nyinsane_", "true_", "ultimate_").any { path.startsWith(it) }
    }

    /** Checks compatibility and structure support for muffler hatches and maintenance addons. */
    object Muffler {
        val MUFFLER_SUPPORT_CACHE = ConcurrentHashMap<ResourceLocation, Boolean>()
        val MUFFLER_ADDON_IDS = Voltage.entries.mapTo(hashSetOf("gtceu:muffler_hatch")) { "gtceu:" + lower(it.name) + "_muffler_hatch" }
        fun isMufflerAddon(addon: CoreCatalogAddon) = addon.id in MUFFLER_ADDON_IDS || (addon.itemIcon != null && CompatGregtechAddons.Crawler.isMufflerHatchItem(null, addon.itemIcon))

        fun isMaintenanceAddonCompatible(node: CoreModelNode, addon: CoreCatalogAddon): Boolean {
            if (!node.isMultiblock) return false
            val mbId = node.machineIcon ?: node.multiblockWorkstation ?: return true
            val def = CoreCatalogParts.Structures.getStructure(mbId) ?: return true
            if (isMufflerAddon(addon)) return MUFFLER_SUPPORT_CACHE.computeIfAbsent(mbId) { def.supportsAbility("MUFFLER") || def.parts.any { it.itemId != null && CompatGregtechAddons.Crawler.isMufflerHatchItem(null, it.itemId) } }
            return def.maintenanceSlotCount > 0 || def.supportsAbility("MAINTENANCE")
        }
    }

    /** What a GregTech machine can do, from its class, modifiers and definition. */
    object Analyzer {
        data class MachineCapabilities(val id: ResourceLocation, val archetype: Archetype, val build: Build, val turbineTier: Voltage?, val turbineBaseEnergy: Double, val supportsParallelHatch: Toggle, val supportsBatchMode: Toggle, val supportsThroughputBoosting: Toggle, val supportsBulkProcessing: Toggle, val supportsOverpressure: Toggle, val supportsLaserHatch: Toggle, val steamDrainRate: Double, val defaultParallel: Int, val hasNativePerfectOverclock: Toggle) {
            val isTurbine get() = archetype == Archetype.TURBINE
            val isCoilWorkable get() = archetype == Archetype.COIL_HEATED
            val isSteam get() = archetype == Archetype.STEAM_MACHINE
        }

        fun analyze(id: ResourceLocation, def: Any?): MachineCapabilities {
            val mCls = CompatGregtechReflection.getMachineClass(def)
            val abilities = CompatGregtechMultiblocks.Patterns.scanPattern(def).allowedAbilities
            val isMb = CompatGregtechReflection.isMultiblockDefinition(def) || CompatGregtechReflection.isMultiblockClass(mCls) || abilities.isNotEmpty()
            val archetype = deductArchetype(id, def, mCls, abilities, if (isMb) Toggle.ON else Toggle.OFF)
            val specs = if (archetype == Archetype.TURBINE) CompatGregtechReflection.deductTurbineSpecs(def) else null
            var innatePar = CompatGregtechReflection.getDefaultParallel(def)
            if (archetype == Archetype.STEAM_MACHINE && innatePar <= 1) innatePar = 8
            if (abilities.contains("COIL_PARALLEL") || CoreCatalogMultiblocks.isCoilParallelMultiblock(id)) CoreCatalogMultiblocks.registerCoilParallelMultiblock(id)
            fun toggle(on: Boolean) = if (on) Toggle.ON else Toggle.OFF
            return MachineCapabilities(id, archetype, if (isMb) Build.MULTIBLOCK else Build.SINGLEBLOCK, specs?.tier, specs?.baseEnergy ?: 0.0, toggle(abilities.contains("PARALLEL_HATCH") || CoreCatalogMultiblocks.supportsParallelHatch(id, null)), toggle(abilities.contains("BATCH_MODE") || CoreCatalogMultiblocks.supportsBatchMode(id, null)), toggle(abilities.contains("THROUGHPUT_BOOSTING") || CoreCatalogMultiblocks.supportsThroughputBoosting(id)), toggle(abilities.contains("BULK_PROCESSING") || CoreCatalogMultiblocks.supportsBulkProcessing(id)), toggle(abilities.contains("OVERPRESSURE") || CoreCatalogMultiblocks.supportsOverpressure(id)), toggle(abilities.contains("INPUT_LASER") || abilities.contains("LASER_TARGET_HATCH") || abilities.contains("LASER_SOURCE_HATCH") || CoreCatalogMultiblocks.supportsLaserHatch(id, null)), if (archetype == Archetype.STEAM_MACHINE) CompatGregtechReflection.getSteamDrainRate(def) else 0.0, innatePar, toggle(Overclock.hasNativePerfectOverclock(id, def)))
        }

        fun deductArchetype(id: ResourceLocation, def: Any?, mCls: Class<*>?, abilities: Set<String>, isMb: Toggle): Archetype {
            if (CompatGregtechReflection.isGenerator(def)) {
                if (CompatGregtechReflection.isLargeTurbineClass(mCls) || CompatGregtechReflection.isITurbineClass(mCls) || (abilities.contains("ROTOR_HOLDER") && CompatGregtechReflection.hasTurbineSignature(def))) return Archetype.TURBINE
                if (CompatGregtechReflection.isCombustionMachineClass(mCls) || CompatGregtechCombustion.isCombustionEngine(id) || CompatGregtechCombustion.isSingleblockCombustionGenerator(id)) return Archetype.COMBUSTION_GENERATOR
                return Archetype.STANDARD_PROCESSING
            }
            if (CoreCatalogMultiblocks.isSteamMultiblock(id) || abilities.contains("STEAM") || abilities.contains("STEAM_IMPORT_ITEMS") || CompatGregtechReflection.isSteamMachine(def)) return Archetype.STEAM_MACHINE
            if (isMb == Toggle.ON) {
                if (CompatGregtechReflection.isCoilWorkableClass(mCls) || abilities.contains("HEATING_COILS") || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(id).kind != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC || CoreCatalogMultiblocks.isCoilMultiblock(id)) return Archetype.COIL_HEATED
                val path = lower(id.path)
                if (abilities.contains("REFLECTOR") || path.endsWith("fusion_reactor") || path.contains("auxiliary_fusion")) return Archetype.FUSION_REACTOR
                if (abilities.contains("THREADING") || abilities.contains("HELIX") || CoreCatalogMultiblocks.isThreadingMultiblock(id)) return Archetype.THREADED_SYNTHESIS
            }
            return Archetype.STANDARD_PROCESSING
        }
    }

    object Lifecycle {
        fun onMachineIconChanged(node: CoreModelNode, oldIcon: ResourceLocation?, newIcon: ResourceLocation?) {
            if (newIcon == null) return
            val normalized = CompatGregtechCombustion.normalizeMachineIcon(newIcon)
            if (normalized != node.machineIcon) {
                node.machineIcon = normalized
                return
            }
            if (CompatGregtechCombustion.isSingleblockCombustionGenerator(newIcon)) {
                node.setMultiblock(Build.SINGLEBLOCK)
                node.setGenerator(PowerFlow.GENERATOR)
                if (node.steamMode.isSteam) node.steamMode = SteamMode.NONE
            }
            else if (CoreCatalogMultiblocks.isSteamMultiblock(newIcon)) {
                node.setMultiblock(Build.MULTIBLOCK)
                node.parallel = Math.max(1, CoreCatalogMultiblocks.getDefaultParallel(newIcon))
                node.steamMode = SteamMode.HIGH_PRESSURE
            }
            else if (CoreCatalogMultiblocks.isMultiblock(newIcon) || node.isFusion || CompatGregtechCombustion.isCombustionEngine(newIcon)) {
                node.setMultiblock(Build.MULTIBLOCK)
                if (node.steamMode.isSteam) node.steamMode = SteamMode.NONE
                val defPar = CoreCatalogMultiblocks.getDefaultParallel(newIcon)
                if (defPar > 1 && node.parallel <= 1) node.parallel = defPar
            }
            else {
                node.setMultiblock(Build.SINGLEBLOCK)
                node.customParallel = 0
                if (node.parallel > 1 && CoreCatalogMultiblocks.isMultiblock(oldIcon)) node.parallel = 1
                // A steam machine runs on steam at its own pressure, anything else on EU
                val path = lower(newIcon?.path.orEmpty())
                if (path.startsWith("lp_steam_")) { node.steamMode = SteamMode.LOW_PRESSURE }
                else if (path.startsWith("hp_steam_")) { node.steamMode = SteamMode.HIGH_PRESSURE }
                else if (!Capabilities.isSteamDefinition(CompatGregtechReflection.getMachineDefinition(newIcon), newIcon) && node.steamMode.isSteam) { node.steamMode = SteamMode.NONE }
            }
            if (oldIcon != null && oldIcon != newIcon) {
                if (CompatGregtechCombustion.START_MCF == oldIcon) node.restoreBaseRecipe()
                purgeIncompatibleAddons(node, oldIcon, newIcon)
            }
            applyMachinePresets(node, oldIcon, newIcon)
            val wasCombustion = CompatGregtechCombustion.isCombustionMachine(oldIcon)
            val isCombustion = CompatGregtechCombustion.isCombustionFamily(node)
            if (wasCombustion && !isCombustion) { CompatGregtechCombustion.removeCombustionAuxiliaryInputs(node) }
            else if (isCombustion) { CompatGregtechCombustion.syncCombustionInputs(node) }
        }

        fun purgeIncompatibleAddons(node: CoreModelNode, oldIcon: ResourceLocation, newIcon: ResourceLocation) {
            if (CoreCatalogMultiblocks.isMultiblock(oldIcon) && !CoreCatalogMultiblocks.isMultiblock(newIcon)) node.addons.removeIf { it.category === Category.MAINTENANCE || it.category === Category.ENERGY_HATCH || it.category === Category.HATCH_BUS || it.category === Category.MULTIBLOCK_TRAIT }
            if (CoreCatalogMultiblocks.isSteamMultiblock(newIcon)) node.addons.removeIf { it.category !== Category.CUSTOM }
            if (!CoreCatalogMultiblocks.isCoilMultiblock(newIcon) && !node.canUseCoils()) node.addons.removeIf { it.category === Category.COIL }
            if (!CoreCatalogMultiblocks.supportsParallelHatch(newIcon, null, null)) {
                val hadParAddon = node.addons.removeIf { it.category === Category.PARALLEL }
                if (hadParAddon || CompatGregtechCombustion.isCombustionEngine(newIcon)) {
                    node.parallel = Math.max(1, CoreCatalogMultiblocks.getDefaultParallel(newIcon))
                    node.customParallel = 0
                }
            }
            if (!CoreCatalogMultiblocks.supportsTurbineRotor(newIcon, null) && !CoreCatalogMultiblocks.isTurbineMachine(newIcon)) {
                node.addons.removeIf { it.category === Category.ROTOR }
                node.rotorEfficiency = 100
                node.rotorPower = 100
                node.rotorName = CoreModelNode.STANDARD_ROTOR
            }
            if (!CoreCatalogMultiblocks.supportsLaserHatch(newIcon, null)) node.addons.removeIf { it is CompatGregtechAddons.EnergyHatch && it.kind == CompatGregtechAddons.EnergyHatch.Kind.LASER }
            if (CoreCatalogMultiblocks.getMaxHelixCount(newIcon) == 0) { CompatStarTech.Threading.setThreadingConfig(node, null) }
            else { node.properties.get(CompatStarTech.Properties.THREADING_CONFIG)?.maxHelixCapacity = CoreCatalogMultiblocks.getMaxHelixCount(newIcon) }
            if (!node.isFusion && node.requiredReflectorTier <= 0) node.addons.removeIf { it.category === Category.REFLECTOR }
            if (!CoreCatalogMultiblocks.supportsThroughputBoosting(newIcon)) node.addons.removeIf { it.id == "gtceu:throughput_boosting" }
            if (!CoreCatalogMultiblocks.supportsBulkProcessing(newIcon)) node.addons.removeIf { CompatGregtechAddons.Compatibility.isBulkProcessingAddon(it) }
            if (!CoreCatalogMultiblocks.supportsOverpressure(newIcon)) node.addons.removeIf { it.id == "gtceu:overpressure_autoclave" }
            if (!CompatGregtechCombustion.isLargeCombustionEngine(node)) {
                node.properties.set(CompatGregtech.Properties.OXYGEN_BOOST, false)
                node.addons.removeIf { it.id == "gtceu:oxygen_boost" }
            }
            if (!CompatGregtechCombustion.isExtremeCombustionEngine(node)) {
                node.properties.set(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, false)
                node.addons.removeIf { it.id == "gtceu:liquid_oxygen_boost" }
            }
            if (!CompatGregtechCombustion.isStarTCombustionModule(node) && !CompatGregtechCombustion.isStarTRocketModule(node)) {
                node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none")
                node.addons.removeIf { CompatGregtechCombustion.Addon.isOxidizerAddon(it) }
            }
            if (!CompatGregtechCombustion.isModularCombustionFrame(newIcon)) {
                node.properties.set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, CompatGregtechCombustion.Coolant.NONE)
                node.properties.set(CompatGregtech.Properties.MCF_COOLANT_TYPE, CompatGregtechCombustion.Coolant.NONE)
                node.properties.set(CompatGregtech.Properties.MCF_SLOTS_DATA, "[]")
                node.addons.removeIf { CompatGregtechCombustion.Addon.isCoolantAddon(it) }
            }
            if (!CompatGregtechCombustion.isCombustionEngine(node) || !node.isMultiblock) node.addons.removeIf { CompatGregtechCombustion.Addon.isCombustionBoostAddon(it) }
        }

        fun applyMachinePresets(node: CoreModelNode, oldIcon: ResourceLocation?, newIcon: ResourceLocation) {
            val catId = node.recipeCategoryId
            val isGen = CompatGregtechCombustion.isCombustionMachine(newIcon) || CompatGregtechTurbines.isTurbineMachine(newIcon) || CoreCatalogMultiblocks.isTurbineRecipeCategory(catId) || CompatGregtechCombustion.COMBUSTION_GENERATOR == catId || id("gtceu:combustion_generator_fuels") == catId
            val wasGen = CompatGregtechCombustion.isCombustionMachine(oldIcon) || CompatGregtechTurbines.isTurbineMachine(oldIcon)
            if (isGen) { node.setGenerator(PowerFlow.GENERATOR) }
            else if (wasGen) { node.setGenerator(PowerFlow.CONSUMER) }
            val isPoc = CoreCatalogMultiblocks.isPerfectOverclockMachine(newIcon)
            val wasPoc = CoreCatalogMultiblocks.isPerfectOverclockMachine(oldIcon)
            if (isPoc && !wasPoc) { node.overclockMode = CoreModelTypes.Overclock.PERFECT }
            else if (wasPoc && !isPoc && node.overclockMode == CoreModelTypes.Overclock.PERFECT) { node.overclockMode = CoreModelTypes.Overclock.STANDARD }
            if (CoreCatalogMultiblocks.isTurbineMachine(newIcon)) {
                node.setGenerator(PowerFlow.GENERATOR)
                val baseTier = CoreCatalogMultiblocks.getTurbineBaseTier(newIcon)
                val tier = node.targetTier
                if (baseTier != null && (tier == null || (CoreCatalogMultiblocks.requiresMinimumBaseTier(newIcon) && tier < baseTier))) node.targetTier = baseTier
                val defPar = CoreCatalogMultiblocks.getDefaultParallel(newIcon)
                if (node.properties.has(CompatGregtech.Properties.DYNAMO_AMPERAGE)) CompatGregtechTurbines.setDynamoAmperage(node, CompatGregtechTurbines.getDynamoAmperage(node))
                if (CoreCatalogMultiblocks.isTurbineMachine(oldIcon)) {
                    if (CompatGregtechTurbines.hasRotorAddon(node)) { CompatGregtechTurbines.autoCalculateTurbineParallel(node) }
                    else { node.parallel = Math.max(1, defPar) }
                }
                else if (defPar > 1) { node.parallel = defPar }
            }
            if (oldIcon != null && oldIcon != newIcon) ensureDefaultMachineTraits(node, newIcon)
            val iconTier = Workstations.extractVoltageTierFromIcon(newIcon)
            if (iconTier != null && !node.isTurbine) {
                val effectiveTier = Workstations.sanitizeTargetTier(node, iconTier)
                node.targetTier = effectiveTier
                if (node.isFusion) node.addons.removeIf { it.category === Category.ENERGY_HATCH && it is CompatGregtechAddons.EnergyHatch && it.tier != effectiveTier }
            }
            // Vanilla cooking recipes run as a GregTech LV electric machine or as a plain unpowered furnace.
            if (node.recipeCategoryId in CompatGregtech.VANILLA_COOKING_RECIPE_TYPES) {
                val newNs = lower(newIcon.namespace)
                if (newNs == "gtceu" || newNs.contains("start")) {
                    node.baseEUt = 4.0
                    node.recipeTier = Voltage.LV
                    if (node.targetTier == null || node.targetTier == Voltage.ULV) node.targetTier = Voltage.LV
                    node.baseDurationTicks = 128.0
                    node.energyType = Energy.ELECTRIC_EU
                }
                else if (newNs == "minecraft") {
                    node.baseEUt = 0.0
                    node.recipeTier = Voltage.ULV
                    node.targetTier = Voltage.ULV
                    node.baseDurationTicks = 200.0
                    node.energyType = Energy.NONE
                }
            }
        }

        fun ensureDefaultMachineTraits(node: CoreModelNode, icon: ResourceLocation?) {
            if (!node.isMultiblock) return
            for ((addonId, supported) in listOf("gtceu:throughput_boosting" to CoreCatalogMultiblocks.supportsThroughputBoosting(icon), "gtceu:overpressure_autoclave" to CoreCatalogMultiblocks.supportsOverpressure(icon))) {
                if (supported && node.addons.none { it.id == addonId }) CoreCatalogAddon.Catalog.getInstance().getAddon(addonId)?.let { node.addAddon(it) }
            }
        }

        fun onSteamModeChanged(node: CoreModelNode, oldMode: SteamMode, newMode: SteamMode) {
            if (newMode.isSteam) {
                val catId = node.recipeCategoryId
                if (!node.isMultiblock && !CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon) && catId != null) {
                    val cap = CoreCatalogCapabilities.INSTANCE.getCapability(catId)
                    val icon = (if (newMode == SteamMode.LOW_PRESSURE) cap.lowPressureWorkstation else cap.highPressureWorkstation) ?: (if (catId in CompatGregtech.VANILLA_COOKING_RECIPE_TYPES) id(if (newMode == SteamMode.LOW_PRESSURE) "gtceu:lp_steam_furnace" else "gtceu:hp_steam_furnace") else null)
                    if (icon != null) node.machineIcon = icon
                }
            }
            else if (oldMode.isSteam && !node.isMultiblock && !CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon)) { (node.getWorkstationForTier(node.targetTier) ?: node.singleblockWorkstation)?.let { node.machineIcon = it } }
            node.syncProjectedPorts()
        }

        /** Steam and combustion boost fluid input rates, which do not come from the recipe; for all machines or for one. */
        fun ingredientRate(node: CoreModelNode, stack: CoreModelRecipe.Stack, side: Side?, defaultRate: Double, allMachines: Toggle): Double {
            val id = stack.id
            if (side == Side.OUTPUT || !stack.isFluid || id == null) return defaultRate
            if (node.steamMode.isSteam && id.toString() == "gtceu:steam") {
                // GregTech steam machines burn 2 mB of steam per EU.
                val perMachine = if (node.isMultiblock || CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon)) CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.machineIcon, node.steamMode) * 20.0 else node.baseEUt * 2.0 * TICKS_PER_SECOND
                val steamRate = if (allMachines == Toggle.ON) perMachine * node.machineCount else perMachine
                if (steamRate >= 0.0) return steamRate
            }
            if (id !in CompatGregtechCombustion.COMBUSTION_AUXILIARY_FLUIDS) return defaultRate
            val boostRate = CompatGregtechCombustion.getCombustionAuxiliaryRate(node, id)
            if (boostRate <= 0.0) return defaultRate
            if (!node.role.isOperational(null)) return 0.0
            return if (allMachines == Toggle.ON) boostRate * node.machineCount else boostRate
        }
    }

    object Workstations {
        val DEDUCTED_TIER_WORKSTATIONS = ConcurrentHashMap<ResourceLocation, MutableMap<Voltage, ResourceLocation>>()
        val DEDUCTED_MULTIBLOCK_WORKSTATIONS = ConcurrentHashMap<ResourceLocation, List<ResourceLocation>>()
        /** Longest tier names first, so "uhv" is not taken for "hv". */
        val TIERS_LONGEST_NAME_FIRST = Voltage.entries.sortedByDescending { it.name.length }
        /** Fusion reactor name tokens (Mk1, Mk_II, Aux1...) and the tier they run at; longest first, so mk_ii and mk_iv are found before mk_i. */
        val FUSION_TIER_TOKENS = listOf(Voltage.LuV to listOf("mk1", "mk_1", "mk_i", "mki"), Voltage.ZPM to listOf("mk2", "mk_2", "mk_ii", "mkii"), Voltage.UV to listOf("mk3", "mk_3", "mk_iii", "mkiii"), Voltage.UHV to listOf("aux1", "aux_1", "aux_i", "auxi"), Voltage.UEV to listOf("mk4", "mk_4", "mk_iv", "mkiv"), Voltage.UIV to listOf("aux2", "aux_2", "aux_ii", "auxii"), Voltage.UXV to listOf("mk5", "mk_5"), Voltage.OpV to listOf("aux3", "aux_3"), Voltage.MAX to listOf("mk6", "mk_6")).flatMap { (tier, tokens) -> tokens.map { it to tier } }.sortedByDescending { it.first.length }

        fun extractVoltageTierFromIcon(icon: ResourceLocation?): Voltage? {
            if (icon == null) return null
            CompatGregtechReflection.getMachineTier(CompatGregtechReflection.getMachineDefinition(icon))?.let { return it }
            val path = lower(icon.path)
            if (has(path, "auxiliary", "aux_booster", "aux_fusion")) {
                if (has(path, "mk3", "mk_3", "iii", "aux3", "aux_3", "opv")) return Voltage.OpV
                if (has(path, "mk2", "mk_2", "ii", "aux2", "aux_2", "uiv")) return Voltage.UIV
                return Voltage.UHV
            }
            TIERS_LONGEST_NAME_FIRST.firstOrNull { hasWord(path, lower(it.name)) }?.let { return it }
            FUSION_TIER_TOKENS.firstOrNull { path.contains(it.first) }?.let { return it.second }
            return if (CompatGregtechCombustion.START_MCF == icon) Voltage.LuV else null
        }

        fun getMultiblockWorkstations(node: CoreModelNode): List<ResourceLocation> {
            val result = ArrayList<ResourceLocation>()
            for (ws in node.availableWorkstations) { if (CoreCatalogMultiblocks.isMultiblock(ws)) addUnique(result, ws) }
            val catId = node.recipeCategoryId
            if (catId != null) {
                DEDUCTED_MULTIBLOCK_WORKSTATIONS.computeIfAbsent(catId) { deductMultiblocksFromGTRegistries(it) }.forEach { addUnique(result, it) }
                for (ws in CoreCatalogCapabilities.INSTANCE.getCapability(catId).availableWorkstations) { if (CoreCatalogMultiblocks.isMultiblock(ws)) addUnique(result, ws) }
            }
            val icon = node.machineIcon
            val isCombustion = CompatGregtechCombustion.COMBUSTION_CATEGORY_ID == catId || CompatGregtechCombustion.isCombustionMachine(icon)
            val isRocket = CompatGregtechCombustion.ROCKET_CATEGORY_ID == catId || CompatGregtechCombustion.isStarTRocketMachine(icon)
            if ((isCombustion || isRocket) && CompatGregtechCombustion.hasModularCombustionFrame()) addUnique(result, CompatGregtechCombustion.START_MCF)
            if (result.isEmpty() && icon != null && CoreCatalogMultiblocks.isMultiblock(icon)) result.add(icon)
            // Machines named after the recipe category first, then by tier, then by id.
            result.sortWith(compareBy({ catId != null && !(it == catId || it.path.endsWith("_" + lower(catId.path))) }, { extractVoltageTierFromIcon(it)?.ordinal ?: -1 }, { it.toString() }))
            return result
        }

        fun deductMultiblocksFromGTRegistries(catId: ResourceLocation): List<ResourceLocation> = CompatGregtechReflection.getMachinesRegistryIterable()?.mapNotNull { def -> CompatGregtechReflection.getMachineId(def)?.takeIf { CoreCatalogMultiblocks.isMultiblock(it) && matchesRecipeType(def, catId) } }?.distinct() ?: ArrayList()

        fun getWorkstationForTier(node: CoreModelNode, tier: Voltage?) = if (node.steamMode.isSteam) null else electricMachineForTier(node, tier)

        /** The single block of that tier for the node's recipe, also while the node runs on steam. */
        fun electricMachineForTier(node: CoreModelNode, tier: Voltage?): ResourceLocation? {
            if (tier == null) return null
            val catId = node.recipeCategoryId
            val cap = CoreCatalogCapabilities.INSTANCE.getCapability(catId)
            if (cap.hasSingleblockOption == Toggle.OFF) return null
            if (CompatGregtechPower.Boilers.isBoilerRecipe(node) || CompatGregtechPower.Boilers.isLiquidBoilerRecipe(node)) return null
            if (CompatGregtechCombustion.isCombustionFamily(node)) CompatGregtechCombustion.getCombustionMachineForTier(tier)?.let { return it }
            val fromList = node.getWorkstationForTierFromList(tier)
            if (fromList != null || catId == null) return fromList
            val tierMap = DEDUCTED_TIER_WORKSTATIONS.computeIfAbsent(catId) { ConcurrentHashMap() }
            tierMap[tier]?.let { return it }
            CompatGregtechReflection.getMachinesRegistryIterable()?.firstNotNullOfOrNull { def -> CompatGregtechReflection.getMachineId(def)?.takeIf { !CoreCatalogMultiblocks.isMultiblock(it) && CompatGregtechReflection.getMachineTier(def) == tier && matchesRecipeType(def, catId) } }?.let {
                tierMap[tier] = it
                return it
            }
            val tierName = lower(tier.name)
            for (ws in cap.availableWorkstations) {
                if (CoreCatalogMultiblocks.isMultiblock(ws)) continue
                val path = lower(ws.path)
                if (path.startsWith(tierName + "_") || path.contains("_" + tierName + "_")) return ws
            }
            // GTCEu names its single-block machines "<tier>_<recipe type>", e.g. gtceu:hv_macerator.
            if (catId.namespace == "gtceu" && tier != Voltage.ULV) {
                val cPath = Voltage.entries.map { lower(it.name) + "_" }.firstOrNull { catId.path.startsWith(it) }?.let { catId.path.substring(it.length) } ?: catId.path
                val cand = id("gtceu:" + tierName + "_" + cPath)
                val itemReg = ForgeRegistries.ITEMS
                if (itemReg == null || !itemReg.containsKey(id("gtceu:lv_macerator")) || itemReg.containsKey(cand)) return cand
            }
            return null
        }

        fun matchesRecipeType(machineDef: Any?, catId: ResourceLocation) = CompatGregtechReflection.getRecipeTypes(machineDef).any { catId == CoreCatalogMultiblocks.extractRecipeTypeId(it) }

        fun getRecipeCategoryIdForMachine(machineId: ResourceLocation?): ResourceLocation? {
            val def = CompatGregtechReflection.getMachineDefinition(machineId) ?: return null
            return CompatGregtechReflection.getRecipeTypes(def).let { if (it.isEmpty()) null else CoreCatalogMultiblocks.extractRecipeTypeId(it[0]) }
        }

        /** The lowest tier among the recipe's machines; LV for a GTCEu recipe with no tiered machine. */
        fun getMinimumWorkstationTier(node: CoreModelNode) = node.availableWorkstations.filter { !CoreUtil.RecipeConversion.isIgnoredWorkstation(it) }.mapNotNull { extractVoltageTierFromIcon(it) }.minOrNull() ?: (if (node.recipeCategoryId?.namespace == "gtceu") Voltage.LV else null)

        fun sanitizeTargetTier(node: CoreModelNode, requestedTier: Voltage?): Voltage {
            EnergyCalculator.getPrimaryEnergyHatchTier(node)?.let { return it }
            var tier = requestedTier ?: node.recipeTier
            val unpoweredOrCooking = node.recipeCategoryId in CompatGregtech.VANILLA_COOKING_RECIPE_TYPES || node.steamMode.isSteam || node.energyType == Energy.NONE
            if (!node.isTurbine && !unpoweredOrCooking) tier = atLeast(tier, node.recipeTier)
            if (CompatGregtechHardware.Fusion.isFusion(node)) tier = atLeast(tier, CompatGregtechHardware.Fusion.getMinFusionVoltageTier(node))
            if (node.isTurbine && node.isMultiblock) tier = atLeast(tier, CompatGregtechTurbines.getTurbineBaseTier(node))
            if (!unpoweredOrCooking) tier = atLeast(tier, getMinimumWorkstationTier(node))
            return tier
        }

        fun atLeast(tier: Voltage, min: Voltage?) = if (min != null && tier < min) min else tier
    }

    object Capabilities {
        fun enrichCapabilities(matrix: CoreCatalogCapabilities, emiRecipeManager: Any?) {
            if (!CoreUtil.ModCompat.isGTLoaded()) return
            val iterable = CoreCatalogMultiblocks.getRegistryIterable(Reflect.getStatic(Reflect.cls("com.gregtechceu.gtceu.api.registry.GTRegistries"), "MACHINES")) ?: return
            for (def in iterable) {
                val mId = Reflect.call(def, "getId") as? ResourceLocation ?: continue
                try {
                    val rTypes = Reflect.call(def, "getRecipeTypes")
                    for (rt in (if (rTypes is Array<*>) rTypes.asList() else rTypes as? Iterable<*> ?: emptyList<Any?>()).filterNotNull().ifEmpty { listOfNotNull(Reflect.call(def, "getRecipeType")) }) registerMachineRecipeType(mId, def, rt, matrix)
                } catch (ignored: Throwable) {}
            }
        }

        fun registerMachineRecipeType(mId: ResourceLocation, def: Any?, rt: Any, matrix: CoreCatalogCapabilities) {
            val catId = CoreCatalogMultiblocks.extractRecipeTypeId(rt) ?: return
            val isMb = CoreCatalogMultiblocks.inspectAndRegisterMachine(mId, def, catId)
            val usesCoils = CoreCatalogMultiblocks.isCoilMultiblock(mId)
            val isTurbine = CoreCatalogMultiblocks.isTurbineMachine(mId)
            val b = matrix.getOrCreateBuilder(catId)
            b.addWorkstation(mId, if (isMb) Toggle.ON else Toggle.OFF)
            if (usesCoils) b.canUseCoils = Toggle.ON
            // Single blocks only: a steam multiblock is a machine of its own, not the HP version of another
            if (!isMb && isSteamDefinition(def, mId)) {
                if (isHighPressureDefinition(def, mId)) {
                    b.hasHighPressureSteamOption = Toggle.ON
                    b.highPressureWorkstation = mId
                }
                else {
                    b.hasLowPressureSteamOption = Toggle.ON
                    b.lowPressureWorkstation = mId
                }
            }
            if (isTurbine && CoreCatalogMultiblocks.isTurbineRecipeCategory(catId)) {
                b.isTurbine = Toggle.ON
                val turbineTier = CoreCatalogMultiblocks.getTurbineBaseTier(mId)
                val turbineBaseEnergy = CoreCatalogMultiblocks.getTurbineBaseProduction(mId) ?: 4096.0
                if (turbineTier != null) b.turbineBaseTier = turbineTier
                if (turbineBaseEnergy > 0) b.turbineBaseProduction = turbineBaseEnergy
            }
            // A large/mega machine also runs the recipes of its base machine's category.
            val relatedCatId = if (isMb) getRelatedRecipeCategory(catId) else null
            if (relatedCatId != null && relatedCatId != catId) {
                val relB = matrix.getOrCreateBuilder(relatedCatId)
                relB.addWorkstation(mId, Toggle.ON)
                if (usesCoils) relB.canUseCoils = Toggle.ON
            }
        }

        fun getRelatedRecipeCategory(catId: ResourceLocation): ResourceLocation? {
            val path = lower(catId.path)
            val ns = catId.namespace
            if (path == "large_chemical_reactor" || path == "extreme_chemical_reactor" || path == "incomprehensible_chemical_reactor") return id("$ns:chemical_reactor")
            if (path.startsWith("large_")) return id(ns + ":" + path.substring(6))
            return if (path.startsWith("mega_")) id(ns + ":" + path.substring(5)) else null
        }

        fun isSteamDefinition(def: Any?, id: ResourceLocation): Boolean {
            if (CoreCatalogMultiblocks.isSteamMultiblock(id) || Reflect.`is`(Reflect.cls("com.gregtechceu.gtceu.api.machine.SteamMachineDefinition"), def) || Reflect.`is`(Reflect.cls("com.gregtechceu.gtceu.api.machine.multiblock.SteamMultiblockMachineDefinition"), def)) return true
            val path = lower(id.path)
            return path.startsWith("lp_steam_") || path.startsWith("hp_steam_") || path.startsWith("steam_")
        }

        fun isHighPressureDefinition(def: Any?, id: ResourceLocation): Boolean {
            if (CoreCatalogMultiblocks.isSteamMultiblock(id)) return true
            (Reflect.call(def, "isHighPressure") as? Boolean)?.let { return it }
            val path = lower(id.path)
            if (path.startsWith("hp_steam_") || has(path, "_hp_", "high_pressure") || path.startsWith("steam_")) return true
            return !(path.startsWith("lp_steam_") || has(path, "_lp_", "low_pressure"))
        }
    }

    /** Whether a GTCEu machine overclocks perfectly by itself, read from its definition and recipe modifiers. */
    object Overclock {
        val LCR_ID = id("gtceu:large_chemical_reactor")

        fun hasNativePerfectOverclock(id: ResourceLocation?, def: Any?): Boolean {
            // The Large Chemical Reactor overclocks perfectly, unless StarT turns it into a coil reactor.
            if (LCR_ID == id) return !CompatGregtechHardware.CoilModifiers.isStarTCoilReactor()
            val d = def ?: CompatGregtechReflection.getMachineDefinition(id) ?: return false
            return CompatGregtechReflection.getRecipeModifiers(d).any { isPerfectOverclockModifier(it) }
        }

        fun isPerfectOverclockModifier(modifier: Any): Boolean {
            val modName = CompatGregtechReflection.getRecipeModifierName(modifier)
            return if (!modName.isNullOrBlank()) saysPerfectOverclock(modName, "perfect_oc") else saysPerfectOverclock(extractModifierDescriptor(modifier), "perfectoverclock")
        }

        fun saysPerfectOverclock(text: String, extraMarker: String): Boolean {
            val t = lower(text)
            return !has(t, "non_perfect", "nonperfect", "not_perfect", "imperfect", "ebf") && (has(t, "perfect_overclock", "oc_perfect") || t.contains(extraMarker))
        }

        /** The modifier's class name, text and String/ResourceLocation fields, for modifiers without a registered name. */
        fun extractModifierDescriptor(modifier: Any): String {
            val sb = StringBuilder().append(modifier.javaClass.name).append(' ').append(modifier).append(' ')
            for (f in modifier.javaClass.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || !(f.type == String::class.java || ResourceLocation::class.java.isAssignableFrom(f.type))) continue
                try {
                    f.isAccessible = true
                    f.get(modifier)?.let { sb.append(it).append(' ') }
                } catch (ignored: Throwable) {}
            }
            return sb.toString()
        }
    }
}
