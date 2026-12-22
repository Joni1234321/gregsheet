package com.gregsheet.compat
import com.gregtechceu.gtceu.api.machine.MachineDefinition
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition
import com.gregtechceu.gtceu.client.ClientProxy
import com.gregtechceu.gtceu.common.machine.multiblock.electric.FluidDrillMachine
import com.gregsheet.compat.CompatGregtech.Archetype
import com.gregsheet.compat.CompatGregtechAddons.Hatch.HatchType
import com.gregsheet.compat.CompatGregtechHatches.EnergyCalculator
import com.gregsheet.compat.CompatGregtechParts.IoKind
import com.gregsheet.compat.CompatStarTech.CompoundGenerator
import com.gregsheet.core.*
import com.gregsheet.core.CoreCatalogAddon.Category
import java.lang.reflect.Modifier
import java.util.EnumMap
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.registries.ForgeRegistries
/** The fluids under the ground, as the pack sets them, and what a Fluid Drilling Rig gets out of them. */
object FluidVeins {
    /** [strength]: how many times the vein's rate it pumps; it drains the vein once in [sparing] seconds. */
    class Rig(val tier: Voltage, val strength: Int, val sparing: Int) {
        /** One amp, as GregTech asks for it; with power of the next tier the rig pumps half as much again. */
        fun power(boost: Toggle) = (if (boost == ON) Voltage.entries[tier.ordinal + 1] else tier).voltage * 30 / 32
    }
    /** Rates in mB/s, the time until the vein gives no less than [lowest], and the mB pumped by then. */
    class Pump(val now: Double, val lowest: Double, val seconds: Double, val pumped: Double)

    /** [min] to [max] is a full vein's rate, in mB/s for the weakest rig. In [chance]% of the times a vein drains it loses [amount] of its [FULL] parts. */
    class Vein(val fluid: Stack, val place: String, val min: Int, val max: Int, val lowest: Int, val chance: Int, val amount: Int) {
        /** What the Prospector shows is the rate of the full vein and how much of it is left, so the rate falls evenly with what is left. */
        fun pump(shown: Int, percent: Double, rig: Rig, boost: Toggle): Pump {
            val times = rig.strength * (if (boost == ON) 1.5 else 1.0)
            val left = FULL * percent / 100
            val end = Math.min(left, FULL * lowest / shown)
            // GregTech lets a roll of 0 to 99 that equals the chance count too.
            val loss = amount * (if (chance == 0) 0.0 else Math.min(1.0, (chance + 1) / 100.0)) / rig.sparing
            val pumped = times * shown / FULL * (left * left - end * end) / 2 / loss
            return Pump(Math.max(lowest.toDouble(), shown * left / FULL) * times, lowest * times, (left - end) / loss, pumped)
        }
    }

    const val FULL = 100_000.0
    fun rigs() = listOf(Voltage.MV, Voltage.HV, Voltage.EV).map {
        Rig(it, FluidDrillMachine.getRigMultiplier(it.ordinal), FluidDrillMachine.getDepletionChance(it.ordinal))
    }

    /** Every vein of the pack, the Overworld's and the Nether's first. */
    fun all() = ClientProxy.CLIENT_FLUID_VEINS.values.flatMap { d ->
        d.dimensionFilter.orEmpty().map { it.location().path.removePrefix("the_") }.ifEmpty { listOf("everywhere") }.map { place ->
            Vein(Stack.fluid(ForgeRegistries.FLUIDS.getKey(d.storedFluid.get()), null, 1.0), place, d.minimumYield, d.maximumYield, d.depletedYield,
                d.depletionChance, d.depletionAmount)
        }
    }.sortedWith(compareBy<Vein> { v -> listOf("overworld", "nether").indexOf(v.place).let { if (it < 0) 2 else it } }.thenBy { it.place }.thenBy { -it.max })
}

object CompatGregtechMachines {
    /** Checks GregTech limits: reflector tier, coil heat, hatch tiers and slots, tanks, fusion tier. Every warning makes the node invalid. */
    object Validator {
        fun validateNode(node: CoreModelNode, warnings: MutableList<Component>): Boolean {
            var valid = true
            fun warn(key: String, vararg args: Any?) {
                warnings.add(Component.translatable(key, *args))
                valid = false
            }
            if (CompatGregtechCombustion.isCombustionEngine(node) && (node.parallel != 1 || node.customParallel != 0)) {
                node.parallel = 1
                node.customParallel = 0
            }
            val req = node.properties.get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER)
            val inst = node.installedReflectorTier
            if (req > 0 && inst < req) warn("gui.gregsheet.reflector_required_warning", req, if (inst > 0) "T$inst" else label("none_plain"))
            val reqTemp = node.properties.get(CompatGregtech.Properties.EBF_TEMPERATURE).takeIf { it > 0 } ?: node.recipeTemperature
            if (reqTemp > 0) {
                val hellForge = CompatStarTech.HellForge.isHellForge(node)
                val curTemp = if (hellForge) CompatStarTech.HellForge.getOperatingTemperature(node)
                    else CompatGregtechHardware.Coils.getInstalledCoilTemperature(node)
                if (curTemp < reqTemp) {
                    warn(if (hellForge) "gui.gregsheet.node_warning.hellforge_temp_deficit"
                        else "gui.gregsheet.node_warning.coil_temp_deficit", curTemp, reqTemp)
                }
            }
            if (EnergyCalculator.requiresEnergyHatch(node)) {
                if (!EnergyCalculator.hasEnergyHatch(node)) { warn("gui.gregsheet.node_warning.energy_hatch_missing") }
                else if (!EnergyCalculator.hatchesSuffice(node)) {
                    warn("gui.gregsheet.node_warning.energy_hatch_tier_deficit", node.recipeTier.name,
                        EnergyCalculator.getPrimaryEnergyHatchTier(node)?.name ?: "?")
                }
            }
            else if (CompoundGenerator.tierOf(node) != null) {
                val capacity = CompoundGenerator.capacity(node)
                if (capacity < Math.abs(node.baseEUt)) warn("gui.gregsheet.node_warning.compound_generator_weak", trim(Math.abs(node.baseEUt)), trim(capacity))
            }
            else if (!node.isMultiblock && !node.isGenerator && !node.isModule && node.energyType == Energy.ELECTRIC_EU && !node.steamMode.isSteam) {
                val curTier = node.targetTier
                if (curTier != null && curTier < node.recipeTier) warn("gui.gregsheet.node_warning.voltage_tier_deficit", node.recipeTier.name, curTier.name)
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
                    IoKind.ITEM_OUT, IoKind.FLUID_OUT -> kind.slotsFor(liveOutputs)
                    else -> kind.recipeSlots(node)
                }
                if (need > have) warn("gui.gregsheet.node_warning." + kind.deficitKey, need, have)
            }
            if (equipped.containsKey(IoKind.FLUID_OUT) && maxOutputTankCapacityMB > 0) {
                for (out in node.outputs) {
                    if (!out.isFluid) continue
                    val batchMB = out.atOnce * node.totalParallel
                    if (batchMB > maxOutputTankCapacityMB) {
                        warn("gui.gregsheet.node_warning.tank_capacity_overflow", out.displayName, Math.round(batchMB).toInt(), maxOutputTankCapacityMB)
                    }
                }
            }
            // A distillation tower: one single-slot output hatch per layer, no more hatches than outputs.
            if (CompatGregtechAddons.Compatibility.isDistillationTower(node)) {
                val reqFluidOutDT = node.outputs.count { it.isFluid }
                var installedFluidOutHatches = 0
                for (h in node.addons.filterIsInstance<CompatGregtechAddons.Hatch>()) {
                    if (h.hatchType != HatchType.FLUID_OUTPUT && h.hatchType != HatchType.DUAL_OUTPUT) continue
                    if (h.slotCapacity > 1) warn("gui.gregsheet.node_warning.dt_multi_fluid_unsupported", h.name)
                    installedFluidOutHatches++
                }
                if (installedFluidOutHatches > reqFluidOutDT && reqFluidOutDT > 0) {
                    warn("gui.gregsheet.node_warning.dt_excess_output_hatches", installedFluidOutHatches, reqFluidOutDT)
                }
            }
            if (node.isFusion) {
                for (eh in node.addons.filterIsInstance<CompatGregtechAddons.EnergyHatch>()) {
                    if (eh.tier != node.targetTier) {
                        warn("gui.gregsheet.node_warning.fusion_energy_hatch_tier_mismatch", node.targetTier?.name ?: "?", eh.tier.name)
                    }
                }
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
                availableWorkstations.mapNotNull { ws -> Workstations.extractVoltageTierFromIcon(ws)?.takeIf { it >= minTier }?.let { ws to it } }
                    .minByOrNull { it.second }?.let { return it.first }
            }
            // Preferences in order: named after the recipe category, a "large_" machine, a plain base machine, then any multiblock.
            val catId = node.recipeCategoryId
            val preferences = listOf<(ResourceLocation) -> Boolean>({ catId != null && CoreCatalogMultiblocks.isMultiblock(it) && it.path.equals(catId.path, ignoreCase = true) },
                { CoreCatalogMultiblocks.isMultiblock(it) && lowerPath(it).startsWith("large_") },
                { isBaseMultiblockWithoutUpgradeTraits(it) && !isUpgradeVariantPrefix(lowerPath(it)) }, { isBaseMultiblockWithoutUpgradeTraits(it) },
                { CoreCatalogMultiblocks.isMultiblock(it) && !isUpgradeVariantPrefix(lowerPath(it)) && !lowerPath(it).startsWith("advanced_") },
                { CoreCatalogMultiblocks.isMultiblock(it) })
            for (preference in preferences) availableWorkstations.firstOrNull(preference)?.let { return it }
            return null
        }

        fun lowerPath(id: ResourceLocation) = lower(id.path)
        fun isBaseMultiblockWithoutUpgradeTraits(ws: ResourceLocation) = CoreCatalogMultiblocks.isMultiblock(ws)
            && !CoreCatalogMultiblocks.supportsThroughputBoosting(ws) && !CoreCatalogMultiblocks.supportsBulkProcessing(ws)
            && !CoreCatalogMultiblocks.isThreadingMultiblock(ws)
        fun isUpgradeVariantPrefix(path: String) =
            arrayOf("mega_", "extreme_", "incomprehensible_", "yielding_", "super_", "supreme_", "nyinsane_", "true_", "ultimate_").any { path.startsWith(it) }
    }

    /** Checks compatibility and structure support for muffler hatches and maintenance addons. */
    object Muffler {
        val MUFFLER_ADDON_IDS = Voltage.entries.mapTo(hashSetOf("gtceu:muffler_hatch")) { "gtceu:" + lower(it.name) + "_muffler_hatch" }
        /** The chance in percent to give back a recipe's ash, as in GregTech's MufflerPartMachine. */
        fun ashChance(tier: Voltage) = clamp(tier.ordinal * 10, 1, 100)
        fun isMufflerAddon(addon: CoreCatalogAddon) = addon.id in MUFFLER_ADDON_IDS

        fun isMaintenanceAddonCompatible(node: CoreModelNode, addon: CoreCatalogAddon): Boolean {
            if (!node.isMultiblock) return false
            val mbId = node.machineIcon ?: node.multiblockWorkstation ?: return true
            val def = CoreCatalogParts.Structures.getStructure(mbId) ?: return true
            if (isMufflerAddon(addon)) return def.supportsAbility("MUFFLER")
            return def.maintenanceSlotCount > 0 || def.supportsAbility("MAINTENANCE")
        }
    }

    /** What a GregTech machine can do, from its pattern, modifiers and definition. */
    object Analyzer {
        data class MachineCapabilities(val id: ResourceLocation, val archetype: Archetype, val build: Build, val turbineTier: Voltage?,
            val turbineBaseEnergy: Double, val supportsParallelHatch: Toggle, val supportsBatchMode: Toggle, val supportsThroughputBoosting: Toggle,
            val supportsBulkProcessing: Toggle, val supportsOverpressure: Toggle, val supportsLaserHatch: Toggle, val steamDrainRate: Double,
            val defaultParallel: Int, val hasNativePerfectOverclock: Toggle) {
            val isTurbine get() = archetype == Archetype.TURBINE
            val isCoilWorkable get() = archetype == Archetype.COIL_HEATED
            val isSteam get() = archetype == Archetype.STEAM_MACHINE
        }

        fun analyze(id: ResourceLocation, def: MachineDefinition): MachineCapabilities {
            val abilities = CompatGregtechMultiblocks.Patterns.scanPattern(def).allowedAbilities
            val isMb = def is MultiblockMachineDefinition
            val archetype = deductArchetype(id, def, abilities)
            val specs = if (archetype == Archetype.TURBINE) CompatGregtechReflection.deductTurbineSpecs(def) else null
            val steam = archetype == Archetype.STEAM_MACHINE
            if (abilities.contains("COIL_PARALLEL") || CoreCatalogMultiblocks.isCoilParallelMultiblock(id)) {
                CoreCatalogMultiblocks.registerCoilParallelMultiblock(id)
            }
            return MachineCapabilities(id, archetype, if (isMb) Build.MULTIBLOCK else Build.SINGLEBLOCK, specs?.tier, specs?.baseEnergy ?: 0.0,
                toggle(abilities.contains("PARALLEL_HATCH") || CoreCatalogMultiblocks.supportsParallelHatch(id, null)),
                toggle(abilities.contains("BATCH_MODE") || CoreCatalogMultiblocks.supportsBatchMode(id, null)),
                toggle(abilities.contains("THROUGHPUT_BOOSTING") || CoreCatalogMultiblocks.supportsThroughputBoosting(id)),
                toggle(abilities.contains("BULK_PROCESSING") || CoreCatalogMultiblocks.supportsBulkProcessing(id)),
                toggle(abilities.contains("OVERPRESSURE") || CoreCatalogMultiblocks.supportsOverpressure(id)),
                toggle(abilities.contains("INPUT_LASER") || abilities.contains("LASER_TARGET_HATCH") || abilities.contains("LASER_SOURCE_HATCH") || CoreCatalogMultiblocks.supportsLaserHatch(id,
                    null)),
                if (steam) 64.0 else 0.0, if (steam) 8 else 1, toggle(NativeOverclock.hasNativePerfectOverclock(id, def)))
        }

        fun deductArchetype(id: ResourceLocation, def: MachineDefinition, abilities: Set<String>): Archetype {
            if (CompatGregtechReflection.isGenerator(def)) {
                if (abilities.contains("ROTOR_HOLDER") && CompatGregtechReflection.hasTurbineSignature(def)) return Archetype.TURBINE
                if (CompatGregtechCombustion.isCombustionEngine(id) || CompatGregtechCombustion.isSingleblockCombustionGenerator(id)) {
                    return Archetype.COMBUSTION_GENERATOR
                }
                return Archetype.STANDARD_PROCESSING
            }
            if (CoreCatalogMultiblocks.isSteamMultiblock(id) || abilities.contains("STEAM") || abilities.contains("STEAM_IMPORT_ITEMS")
                || CompatGregtechReflection.isSteamMachine(def)) {
                return Archetype.STEAM_MACHINE
            }
            if (def is MultiblockMachineDefinition) {
                if (abilities.contains("HEATING_COILS")
                    || CompatGregtechHardware.CoilModifiers.getCoilMachineKind(id) != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC
                    || CoreCatalogMultiblocks.isCoilMultiblock(id)) {
                    return Archetype.COIL_HEATED
                }
                val path = lower(id.path)
                if (abilities.contains("REFLECTOR") || path.endsWith("fusion_reactor") || path.contains("auxiliary_fusion")) return Archetype.FUSION_REACTOR
                if (abilities.contains("THREADING") || abilities.contains("HELIX") || CoreCatalogMultiblocks.isThreadingMultiblock(id)) {
                    return Archetype.THREADED_SYNTHESIS
                }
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
                else if (!Capabilities.isSteamDefinition(newIcon) && node.steamMode.isSteam) { node.steamMode = SteamMode.NONE }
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
            if (CoreCatalogMultiblocks.isMultiblock(oldIcon) && !CoreCatalogMultiblocks.isMultiblock(newIcon)) node.addons.removeIf {
                it.category === Category.MAINTENANCE || it.category === Category.ENERGY_HATCH || it.category === Category.HATCH_BUS
                    || it.category === Category.MULTIBLOCK_TRAIT
            }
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
            if (!CoreCatalogMultiblocks.supportsLaserHatch(newIcon, null)) node.addons.removeIf {
                it is CompatGregtechAddons.EnergyHatch && it.kind == CompatGregtechAddons.EnergyHatch.Kind.LASER
            }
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
            if (!CompatGregtechCombustion.isCombustionEngine(node) || !node.isMultiblock) node.addons.removeIf {
                CompatGregtechCombustion.Addon.isCombustionBoostAddon(it)
            }
        }

        fun applyMachinePresets(node: CoreModelNode, oldIcon: ResourceLocation?, newIcon: ResourceLocation) {
            val catId = node.recipeCategoryId
            val isGen = CompatGregtechCombustion.isCombustionMachine(newIcon) || CompatGregtechTurbines.isTurbineMachine(newIcon)
                || CoreCatalogMultiblocks.isTurbineRecipeCategory(catId) || CompatGregtechCombustion.COMBUSTION_GENERATOR == catId
                || id("gtceu:combustion_generator_fuels") == catId
            val wasGen = CompatGregtechCombustion.isCombustionMachine(oldIcon) || CompatGregtechTurbines.isTurbineMachine(oldIcon)
            if (isGen) { node.setGenerator(PowerFlow.GENERATOR) }
            else if (wasGen) { node.setGenerator(PowerFlow.CONSUMER) }
            val isPoc = CoreCatalogMultiblocks.isPerfectOverclockMachine(newIcon)
            val wasPoc = CoreCatalogMultiblocks.isPerfectOverclockMachine(oldIcon)
            if (isPoc && !wasPoc) { node.overclockMode = Overclock.PERFECT }
            else if (wasPoc && !isPoc && node.overclockMode == Overclock.PERFECT) { node.overclockMode = Overclock.STANDARD }
            if (CoreCatalogMultiblocks.isTurbineMachine(newIcon)) {
                node.setGenerator(PowerFlow.GENERATOR)
                val baseTier = CoreCatalogMultiblocks.getTurbineBaseTier(newIcon)
                val tier = node.targetTier
                if (baseTier != null && (tier == null || (CoreCatalogMultiblocks.requiresMinimumBaseTier(newIcon) && tier < baseTier))) {
                    node.targetTier = baseTier
                }
                val defPar = CoreCatalogMultiblocks.getDefaultParallel(newIcon)
                if (node.properties.has(CompatGregtech.Properties.DYNAMO_AMPERAGE)) {
                    CompatGregtechTurbines.setDynamoAmperage(node, CompatGregtechTurbines.getDynamoAmperage(node))
                }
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
                if (node.isFusion) node.addons.removeIf {
                    it.category === Category.ENERGY_HATCH && it is CompatGregtechAddons.EnergyHatch && it.tier != effectiveTier
                }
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
                else if (newNs == "minecraft" || newNs == Compat.IronFurnaces.MOD_ID) {
                    // Only back from an electric one: until then the card still has the recipe's own time.
                    if (node.baseEUt > 0.0) {
                        node.baseDurationTicks = when (node.recipeCategoryId!!.path) {
                            "blasting", "smoking" -> 100.0
                            "campfire_cooking" -> 600.0
                            else -> 200.0
                        }
                    }
                    node.baseEUt = 0.0
                    node.recipeTier = Voltage.ULV
                    node.targetTier = Voltage.ULV
                    node.energyType = Energy.NONE
                }
            }
        }

        fun ensureDefaultMachineTraits(node: CoreModelNode, icon: ResourceLocation?) {
            if (!node.isMultiblock) return
            for ((addonId, supported) in listOf("gtceu:throughput_boosting" to CoreCatalogMultiblocks.supportsThroughputBoosting(icon),
                "gtceu:overpressure_autoclave" to CoreCatalogMultiblocks.supportsOverpressure(icon))) {
                if (supported && node.addons.none { it.id == addonId }) CoreCatalogAddon.Catalog.getAddon(addonId)?.let { node.addAddon(it) }
            }
        }

        fun onSteamModeChanged(node: CoreModelNode, oldMode: SteamMode, newMode: SteamMode) {
            if (newMode.isSteam) {
                val catId = node.recipeCategoryId
                if (!node.isMultiblock && !CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon) && catId != null) {
                    val cap = CoreCatalogCapabilities.getCapability(catId)
                    val icon = (if (newMode == SteamMode.LOW_PRESSURE) cap.lowPressureWorkstation else cap.highPressureWorkstation) ?: (if (catId in CompatGregtech.VANILLA_COOKING_RECIPE_TYPES) id(if (newMode == SteamMode.LOW_PRESSURE) "gtceu:lp_steam_furnace" else "gtceu:hp_steam_furnace") else null)
                    if (icon != null) node.machineIcon = icon
                }
            }
            else if (oldMode.isSteam && !node.isMultiblock && !CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon)) {
                (node.getWorkstationForTier(node.targetTier) ?: node.singleblockWorkstation)?.let { node.machineIcon = it }
            }
            node.syncProjectedPorts()
        }

        /** Steam and combustion boost fluid input rates, which do not come from the recipe; for all machines or for one. */
        fun ingredientRate(node: CoreModelNode, stack: Stack, side: Side, defaultRate: Double, allMachines: Toggle): Double {
            val id = stack.id
            // Batch mode puts more runs into a longer one, which takes no more each tick.
            if (stack.perTicks > 0.0) return defaultRate / CompatGregtechPower.computeBatchMultiplier(node)
            if (side == Side.OUTPUT || !stack.isFluid || id == null) return defaultRate
            if (node.steamMode.isSteam && id.toString() == "gtceu:steam") {
                // GregTech steam machines burn 2 mB of steam per EU.
                val perMachine = if (node.isMultiblock || CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon)) {
                        CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.machineIcon, node.steamMode) * 20.0
                    }
                    else node.baseEUt * 2.0 * TICKS_PER_SECOND
                val steamRate = if (allMachines == ON) perMachine * node.machineCount else perMachine
                if (steamRate >= 0.0) return steamRate
            }
            if (id !in CompatGregtechCombustion.COMBUSTION_AUXILIARY_FLUIDS) return defaultRate
            val boostRate = CompatGregtechCombustion.getCombustionAuxiliaryRate(node, id)
            if (boostRate <= 0.0) return defaultRate
            if (!node.role.isOperational(null)) return 0.0
            return if (allMachines == ON) boostRate * node.machineCount else boostRate
        }
    }

    object Workstations {
        val DEDUCTED_TIER_WORKSTATIONS = ConcurrentHashMap<ResourceLocation, MutableMap<Voltage, ResourceLocation>>()
        val DEDUCTED_MULTIBLOCK_WORKSTATIONS = ConcurrentHashMap<ResourceLocation, List<ResourceLocation>>()
        /** Longest tier names first, so "uhv" is not taken for "hv". */
        val TIERS_LONGEST_NAME_FIRST = Voltage.entries.sortedByDescending { it.name.length }
        /** Fusion reactor name tokens (Mk1, Mk_II, Aux1...) and the tier they run at; longest first, so mk_ii and mk_iv are found before mk_i. */
        val FUSION_TIER_TOKENS = listOf(Voltage.LuV to listOf("mk1", "mk_1", "mk_i", "mki"), Voltage.ZPM to listOf("mk2", "mk_2", "mk_ii", "mkii"),
            Voltage.UV to listOf("mk3", "mk_3", "mk_iii", "mkiii"), Voltage.UHV to listOf("aux1", "aux_1", "aux_i", "auxi"),
            Voltage.UEV to listOf("mk4", "mk_4", "mk_iv", "mkiv"), Voltage.UIV to listOf("aux2", "aux_2", "aux_ii", "auxii"),
            Voltage.UXV to listOf("mk5", "mk_5"), Voltage.OpV to listOf("aux3", "aux_3"), Voltage.MAX to listOf("mk6", "mk_6"))
            .flatMap { (tier, tokens) -> tokens.map { it to tier } }.sortedByDescending { it.first.length }

        fun extractVoltageTierFromIcon(icon: ResourceLocation?): Voltage? {
            if (icon == null) return null
            CompatGregtechReflection.getMachineDefinition(icon)?.let { CompatGregtechReflection.getMachineTier(it) }?.let { return it }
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
                for (ws in CoreCatalogCapabilities.getCapability(catId).availableWorkstations) {
                    if (CoreCatalogMultiblocks.isMultiblock(ws)) addUnique(result, ws)
                }
            }
            val icon = node.machineIcon
            val isCombustion = CompatGregtechCombustion.COMBUSTION_CATEGORY_ID == catId || CompatGregtechCombustion.isCombustionMachine(icon)
            val isRocket = CompatGregtechCombustion.ROCKET_CATEGORY_ID == catId || CompatGregtechCombustion.isStarTRocketMachine(icon)
            if ((isCombustion || isRocket) && CompatGregtechCombustion.hasModularCombustionFrame()) addUnique(result, CompatGregtechCombustion.START_MCF)
            if (result.isEmpty() && icon != null && CoreCatalogMultiblocks.isMultiblock(icon)) result.add(icon)
            // Machines named after the recipe category first, then by tier, then by id.
            result.sortWith(compareBy({ catId != null && !(it == catId || it.path.endsWith("_" + lower(catId.path))) },
                { extractVoltageTierFromIcon(it)?.ordinal ?: -1 }, { it.toString() }))
            return result
        }

        fun deductMultiblocksFromGTRegistries(catId: ResourceLocation): List<ResourceLocation> =
            CompatGregtechReflection.machines?.filter { CoreCatalogMultiblocks.isMultiblock(it.id) && matchesRecipeType(it, catId) }?.map { it.id } ?: listOf()

        fun getWorkstationForTier(node: CoreModelNode, tier: Voltage?) = if (node.steamMode.isSteam) null else electricMachineForTier(node, tier)

        /** The single block of that tier for the node's recipe, also while the node runs on steam. */
        fun electricMachineForTier(node: CoreModelNode, tier: Voltage?): ResourceLocation? {
            if (tier == null) return null
            val catId = node.recipeCategoryId
            val cap = CoreCatalogCapabilities.getCapability(catId)
            if (cap.hasSingleblockOption == OFF) return null
            if (CompatGregtechPower.Boilers.isBoilerRecipe(node) || CompatGregtechPower.Boilers.isLiquidBoilerRecipe(node)) return null
            if (CompatGregtechCombustion.isCombustionFamily(node)) CompatGregtechCombustion.getCombustionMachineForTier(tier)?.let { return it }
            val fromList = node.getWorkstationForTierFromList(tier)
            if (fromList != null || catId == null) return fromList
            val tierMap = DEDUCTED_TIER_WORKSTATIONS.computeIfAbsent(catId) { ConcurrentHashMap() }
            tierMap[tier]?.let { return it }
            CompatGregtechReflection.machines?.firstOrNull {
                    !CoreCatalogMultiblocks.isMultiblock(it.id) && CompatGregtechReflection.getMachineTier(it) == tier && matchesRecipeType(it, catId)
                }?.let {
                tierMap[tier] = it.id
                return it.id
            }
            val tierName = lower(tier.name)
            for (ws in cap.availableWorkstations) {
                if (CoreCatalogMultiblocks.isMultiblock(ws)) continue
                val path = lower(ws.path)
                if (path.startsWith(tierName + "_") || path.contains("_" + tierName + "_")) return ws
            }
            // GTCEu names its single-block machines "<tier>_<recipe type>", e.g. gtceu:hv_macerator.
            if (catId.namespace == "gtceu" && tier != Voltage.ULV) {
                val cPath = Voltage.entries.map { lower(it.name) + "_" }.firstOrNull { catId.path.startsWith(it) }
                    ?.let { catId.path.substring(it.length) } ?: catId.path
                val cand = id("gtceu:" + tierName + "_" + cPath)
                val itemReg = ForgeRegistries.ITEMS
                if (itemReg == null || !itemReg.containsKey(id("gtceu:lv_macerator")) || itemReg.containsKey(cand)) return cand
            }
            return null
        }

        fun matchesRecipeType(def: MachineDefinition, catId: ResourceLocation) =
            def.recipeTypes.orEmpty().any { catId == CoreCatalogMultiblocks.extractRecipeTypeId(it) }

        fun getRecipeCategoryIdForMachine(machineId: ResourceLocation): ResourceLocation? =
            CompatGregtechReflection.getMachineDefinition(machineId)?.recipeTypes?.firstOrNull()?.let { CoreCatalogMultiblocks.extractRecipeTypeId(it) }

        /** The lowest tier among the recipe's machines; LV for a GTCEu recipe with no tiered machine. */
        fun getMinimumWorkstationTier(node: CoreModelNode) = node.availableWorkstations.filter { !RecipeConversion.isIgnoredWorkstation(it) }
            .mapNotNull { extractVoltageTierFromIcon(it) }.minOrNull() ?: (if (node.recipeCategoryId?.namespace == "gtceu") Voltage.LV else null)

        fun sanitizeTargetTier(node: CoreModelNode, requestedTier: Voltage?): Voltage {
            EnergyCalculator.getPrimaryEnergyHatchTier(node)?.let { return it }
            var tier = requestedTier ?: node.recipeTier
            val unpoweredOrCooking = node.recipeCategoryId in CompatGregtech.VANILLA_COOKING_RECIPE_TYPES || node.steamMode.isSteam
                || node.energyType == Energy.NONE
            if (!node.isTurbine && !unpoweredOrCooking) tier = atLeast(tier, node.recipeTier)
            if (CompatGregtechHardware.Fusion.isFusion(node)) tier = atLeast(tier, CompatGregtechHardware.Fusion.getMinFusionVoltageTier(node))
            if (node.isTurbine && node.isMultiblock) tier = atLeast(tier, CompatGregtechTurbines.getTurbineBaseTier(node))
            if (!unpoweredOrCooking) tier = atLeast(tier, getMinimumWorkstationTier(node))
            return tier
        }

        fun atLeast(tier: Voltage, min: Voltage?) = if (min != null && tier < min) min else tier
    }

    object Capabilities {
        fun enrichCapabilities(emiRecipeManager: Any?) {
            if (!ModCompat.isGTLoaded()) return
            for (def in CompatGregtechReflection.machines ?: return) { for (rt in def.recipeTypes.orEmpty()) registerMachineRecipeType(def.id, def, rt) }
        }

        fun registerMachineRecipeType(mId: ResourceLocation, def: Any?, rt: Any) {
            val catId = CoreCatalogMultiblocks.extractRecipeTypeId(rt) ?: return
            val isMb = CoreCatalogMultiblocks.inspectAndRegisterMachine(mId, def, catId)
            val usesCoils = CoreCatalogMultiblocks.isCoilMultiblock(mId)
            val isTurbine = CoreCatalogMultiblocks.isTurbineMachine(mId)
            val b = CoreCatalogCapabilities.getOrCreateBuilder(catId)
            b.addWorkstation(mId, toggle(isMb))
            if (usesCoils) b.canUseCoils = ON
            // Single blocks only: a steam multiblock is a machine of its own, not the HP version of another
            if (!isMb && isSteamDefinition(mId)) {
                if (isHighPressureDefinition(mId)) {
                    b.hasHighPressureSteamOption = ON
                    b.highPressureWorkstation = mId
                }
                else {
                    b.hasLowPressureSteamOption = ON
                    b.lowPressureWorkstation = mId
                }
            }
            if (isTurbine && CoreCatalogMultiblocks.isTurbineRecipeCategory(catId)) {
                b.isTurbine = ON
                val turbineTier = CoreCatalogMultiblocks.getTurbineBaseTier(mId)
                val turbineBaseEnergy = CoreCatalogMultiblocks.getTurbineBaseProduction(mId) ?: 4096.0
                if (turbineTier != null) b.turbineBaseTier = turbineTier
                if (turbineBaseEnergy > 0) b.turbineBaseProduction = turbineBaseEnergy
            }
            // A large/mega machine also runs the recipes of its base machine's category.
            val relatedCatId = if (isMb) getRelatedRecipeCategory(catId) else null
            if (relatedCatId != null && relatedCatId != catId) {
                val relB = CoreCatalogCapabilities.getOrCreateBuilder(relatedCatId)
                relB.addWorkstation(mId, ON)
                if (usesCoils) relB.canUseCoils = ON
            }
        }

        fun getRelatedRecipeCategory(catId: ResourceLocation): ResourceLocation? {
            val path = lower(catId.path)
            val ns = catId.namespace
            if (path == "large_chemical_reactor" || path == "extreme_chemical_reactor" || path == "incomprehensible_chemical_reactor") {
                return id("$ns:chemical_reactor")
            }
            if (path.startsWith("large_")) return id(ns + ":" + path.substring(6))
            return if (path.startsWith("mega_")) id(ns + ":" + path.substring(5)) else null
        }

        fun isSteamDefinition(id: ResourceLocation) = CoreCatalogMultiblocks.isSteamMultiblock(id) || lower(id.path).let {
            it.startsWith("lp_steam_") || it.startsWith("hp_steam_") || it.startsWith("steam_")
        }

        fun isHighPressureDefinition(id: ResourceLocation): Boolean {
            if (CoreCatalogMultiblocks.isSteamMultiblock(id)) return true
            val path = lower(id.path)
            if (path.startsWith("hp_steam_") || has(path, "_hp_", "high_pressure") || path.startsWith("steam_")) return true
            return !(path.startsWith("lp_steam_") || has(path, "_lp_", "low_pressure"))
        }
    }

    /** Whether a GTCEu machine overclocks perfectly by itself, read from its definition and recipe modifiers. */
    object NativeOverclock {
        val LCR_ID = id("gtceu:large_chemical_reactor")

        fun hasNativePerfectOverclock(id: ResourceLocation, def: MachineDefinition?): Boolean {
            // The Large Chemical Reactor overclocks perfectly, unless StarT turns it into a coil reactor.
            if (LCR_ID == id) return !CompatGregtechHardware.CoilModifiers.isStarTCoilReactor()
            val d = def ?: CompatGregtechReflection.getMachineDefinition(id) ?: return false
            return CompatGregtechReflection.getRecipeModifiers(d).any { isPerfectOverclockModifier(it) }
        }

        fun isPerfectOverclockModifier(modifier: Any): Boolean {
            val modName = CompatGregtechReflection.getRecipeModifierName(modifier)
            return if (!modName.isNullOrBlank()) saysPerfectOverclock(modName, "perfect_oc")
                else saysPerfectOverclock(extractModifierDescriptor(modifier), "perfectoverclock")
        }

        fun saysPerfectOverclock(text: String, extraMarker: String): Boolean {
            val t = lower(text)
            return !has(t, "non_perfect", "nonperfect", "not_perfect", "imperfect", "ebf")
                && (has(t, "perfect_overclock", "oc_perfect") || t.contains(extraMarker))
        }

        /** The modifier's class name, text and String/ResourceLocation fields, for modifiers without a registered name. */
        fun extractModifierDescriptor(modifier: Any): String {
            val sb = StringBuilder().append(modifier.javaClass.name).append(' ').append(modifier).append(' ')
            for (f in modifier.javaClass.declaredFields) {
                if (Modifier.isStatic(f.modifiers) || !(f.type == String::class.java || ResourceLocation::class.java.isAssignableFrom(f.type))) continue
                attempt {
                    f.isAccessible = true
                    f.get(modifier)?.let { sb.append(it).append(' ') }
                }
            }
            return sb.toString()
        }
    }
}
