package com.gtceu.calcboard.compat
import com.gtceu.calcboard.compat.CompatGregtechHatches.EnergyCalculator
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelTypes.BoilerTier
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.Overclock
import com.gtceu.calcboard.core.CoreModelTypes.Overclock.OverclockResult
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.SteamMode
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
/** GTCEu overclocking formulas, power calculation (EU/t), parallel computation, and energy tooltips. */
object CompatGregtechPower {
    @JvmStatic fun getEnergyType(node: CoreModelNode?): Energy {
        if (node == null) return Energy.ELECTRIC_EU
        if (Boilers.isBoilerRecipe(node)) return Energy.HEAT_OR_SELF
        return if (node.baseEUt <= 0.0 && !node.isGenerator) Energy.NONE else Energy.ELECTRIC_EU
    }

    fun isSteam(node: CoreModelNode) = node.steamMode.isSteam
    fun threadingPowerMultiplier(node: CoreModelNode) = if (node.hasThreading()) CompatStarTech.Threading.getThreadingConfig(node).calculateEnergyMultiplier() else 1.0
    /** How many recipes of [perRecipe] EU/t fit into [capacity], at least 1. */
    fun fit(capacity: Double, perRecipe: Double) = Math.max(1.0, Math.floor(capacity / perRecipe)).toInt()

    @JvmStatic fun computeSingleMachinePower(node: CoreModelNode): Double {
        if (!node.role.isOperational(null)) return 0.0
        if (node.isModule) return node.baseEUt
        if (!node.isGenerator) return computeOverclock(node, node.targetTier, PowerFlow.CONSUMER).eut * computePowerEffectiveParallel(node)
        val largeTurbine = CompatGregtechTurbines.isLargeTurbine(node)
        if (!largeTurbine && CompatGregtechCombustion.isCombustionEngine(node)) return computeCombustionPower(node)
        val gen = computeOverclock(node, node.targetTier, PowerFlow.GENERATOR).eut * computeEffectiveParallel(node)
        if (largeTurbine) {
            val boost = node.addons.filter { it.category !== Category.MULTIBLOCK_TRAIT }.fold(1.0) { a, b -> a * b.eutMultiplier } * CompatGregtechTurbines.getTurbineBoostMultiplier(node)
            return (if (CompatGregtechTurbines.hasRotorAddon(node)) Math.min(gen, CompatGregtechTurbines.getGeneratorMaxEUt(node)) else gen) * boost
        }
        if (isGTGenerator(node) && !node.isMultiblock) return Math.min(gen, node.targetTier!!.voltage.toDouble() * node.parallel)
        return gen
    }

    fun computeCombustionPower(node: CoreModelNode): Double {
        if (CompatGregtechCombustion.isModularCombustionFrame(node)) return CompatGregtechCombustion.computeMCFTotalPower(node)
        val recipeEUt = Math.abs(node.baseEUt)
        if (recipeEUt <= 0.0) return 0.0
        val baseParallels = getEffectiveCombustionParallel(node)
        val mult = CompatGregtechCombustion.getCombustionPowerMultiplier(node)
        if (CompatGregtechCombustion.isLargeCombustionEngine(node) || CompatGregtechCombustion.isExtremeCombustionEngine(node)) return recipeEUt * baseParallels * CompatGregtechCombustion.getCombustionParallelMultiplier(node) * mult
        return recipeEUt * baseParallels * mult
    }

    /** targetTier is unused: the node's own tier is read. */
    @JvmStatic fun computeOverclock(node: CoreModelNode, targetTier: Voltage?, powerFlow: PowerFlow?): OverclockResult {
        if (node.isModule) return OverclockResult(Math.max(1.0, node.baseDurationTicks), node.baseEUt, 1.0, 0)
        if (node.energyType == Energy.NONE) return OverclockResult(Math.max(1.0, (node.baseDurationTicks * node.combinedDurationMultiplier).toInt().toDouble()), 0.0, 1.0, 0)
        if (isSteam(node)) return OverclockResult(Math.max(1.0, (node.baseDurationTicks * node.steamMode.durationMultiplier * node.combinedDurationMultiplier).toInt().toDouble()), 0.0, 1.0, 0)
        if (node.energyType == Energy.HEAT_OR_SELF) return OverclockResult(Math.max(1.0, node.baseDurationTicks / Boilers.getBoilerSpeedMultiplier(node)), 0.0, 1.0, 0)
        val baseRes = if (powerFlow == PowerFlow.GENERATOR) OverclockResult(node.baseDurationTicks, node.baseEUt, 1.0, 0) else calculateElectricOverclock(node)
        val turbine = powerFlow == PowerFlow.GENERATOR && CompatGregtechTurbines.isLargeTurbine(node)
        val duration = if (turbine) calculateLargeTurbineDuration(node, baseRes) else calculatePreBatchDuration(node, baseRes).let { Math.max(1.0, if (hasBatchModeAddon(node)) it * computeBatchMultiplierFromDuration(it) else it) }
        var eut = if (turbine) baseRes.eut else Math.max(1.0, baseRes.eut * node.combinedEutMultiplier)
        if (node.hasThreading()) eut = Math.max(1.0, eut * threadingPowerMultiplier(node))
        return OverclockResult(duration, eut, baseRes.batchesPerTick, baseRes.overclocks)
    }

    fun calculateElectricOverclock(node: CoreModelNode): OverclockResult {
        val targetTier = node.targetTier
        if (isCoilParallelNode(node)) {
            val voltage = EnergyCalculator.getOverclockVoltage(node)
            return multiSmelterOverclock(CompatGregtechHardware.Coils.getInstalledCoilStats(node)!!.smelterEUt.toLong(), if (voltage == Long.MAX_VALUE && targetTier != null) targetTier.voltage else voltage, SUBTICK_SMELTER)
        }
        val reqTier = node.recipeTier
        if (!node.isGenerator && node.energyType == Energy.ELECTRIC_EU && targetTier != null && targetTier < reqTier) return OverclockResult(node.baseDurationTicks, 0.0, 1.0, 0)
        val maxTierDelta = resolveMaxTierDelta(node)
        val effectivePar = computePowerEffectiveParallel(node)
        val combinedEutMult = node.combinedEutMultiplier
        val threadingPowerMult = threadingPowerMultiplier(node)
        val maxVoltage = EnergyCalculator.getOverclockVoltage(node)
        var currentEUt = node.baseEUt
        var performedOcs = 0
        val energyFactor = if (node.isFusion) 2.0 else node.overclockMode.energyFactor
        val speedFactor = if (node.isFusion) 2.0 else node.overclockMode.speedFactor
        // Only multiblocks can go below 1 tick per recipe: further overclocks then run recipes in parallel instead.
        val allowSubtick = node.isMultiblock
        var subtickParallel = 1.0
        var isSubticking = false
        val maxParallels = getHatchAndHardwareParallelLimit(node)
        var runningDuration = resolvePreOverclockBaseDuration(node)
        val ebfPerfectOCs = node.properties.get(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT)
        for (i in 0 until maxTierDelta) {
            val nextEUt = currentEUt * energyFactor
            if (nextEUt > maxVoltage) break
            if (nextEUt * effectivePar * subtickParallel * combinedEutMult * threadingPowerMult > maxVoltage) break
            val stepSpeedFactor = if (i < ebfPerfectOCs || node.overclockMode == Overclock.PERFECT) 4.0 else speedFactor
            val nextDuration = Math.floor(runningDuration / stepSpeedFactor)
            if (!allowSubtick) {
                if (nextDuration < 1.0) break
                runningDuration = nextDuration
            }
            else if (isSubticking || nextDuration < 1.0) {
                val nextParallel = subtickParallel * stepSpeedFactor
                if (nextParallel > maxParallels) break
                subtickParallel = nextParallel
                isSubticking = true
            }
            else { runningDuration = nextDuration }
            currentEUt = nextEUt
            performedOcs++
        }
        return OverclockResult(Math.max(1.0, runningDuration), currentEUt, subtickParallel, performedOcs)
    }

    /** Star Technology's GregTech (the one with GTParallelTypes) overclocks the multi smelter again below 1 tick, each step doubling the batches. */
    val SUBTICK_SMELTER = if (CoreUtil.Reflect.cls("com.gregtechceu.gtceu.common.data.GTParallelTypes") != null) Toggle.ON else Toggle.OFF

    /**
     * GTRecipeModifiers.multiSmelterParallel: whatever the recipe says, a full batch of 32 x coil level items takes 256 ticks at
     * [eut] (the coil's smelter EU/t), then non-perfect overclocks: one per tier from the EU/t's tier up to [voltage]'s.
     */
    @JvmStatic fun multiSmelterOverclock(eut: Long, voltage: Long, subtick: Toggle): OverclockResult {
        val tier = Voltage.getTierForVoltage(eut).ordinal
        val ocs = Voltage.getTierForVoltage(voltage).ordinal - tier - (if (tier == 0) 1 else 0)
        var stepEUt = eut
        var duration = 256.0
        var batches = 1.0
        var done = 0
        while (done < ocs && stepEUt * 4 <= voltage) {
            if (duration >= 2.0) { duration /= 2.0 }
            else if (subtick == Toggle.ON) { batches *= 2.0 }
            else { break }
            done++
            stepEUt *= 4
        }
        return OverclockResult(duration, stepEUt.toDouble(), batches, done)
    }

    fun resolveMaxTierDelta(node: CoreModelNode): Int {
        if (node.isFusion) return node.tierDelta + CompatGregtechHardware.Fusion.getReflectorOverclockDelta(node)
        val maxTierDelta = node.tierDelta
        val maxVoltage = EnergyCalculator.getOverclockVoltage(node)
        if (maxVoltage >= Long.MAX_VALUE) return maxTierDelta
        return Math.max(maxTierDelta, Math.max(0, Voltage.getMaxTierProvided(maxVoltage).ordinal - node.recipeTier.ordinal - (if (node.recipeTier == Voltage.ULV) 1 else 0)))
    }

    fun hasBatchModeAddon(node: CoreModelNode) = node.addons.any { it.id == "gtceu:batch_processing" || it.id == "gtceu:batch_mode" }
    fun durationProduct(node: CoreModelNode, filter: (CoreCatalogAddon) -> Boolean) = node.addons.filter(filter).fold(1.0) { a, b -> a * b.durationMultiplier }

    fun resolvePreOverclockBaseDuration(node: CoreModelNode): Double {
        val maintDurationMult = durationProduct(node) { it.category === Category.MAINTENANCE }
        val maintDuration = if (maintDurationMult != 1.0) Math.max(1.0, Math.round(node.baseDurationTicks * maintDurationMult).toDouble()) else node.baseDurationTicks
        return Math.max(1.0, Math.floor(maintDuration * durationProduct(node) { it.category === Category.COIL } + 1e-9))
    }

    fun computeBatchMultiplierFromDuration(dur: Double) = if (dur <= 0.0 || dur >= 100.0) 1 else Math.max(1, Math.floor(100.0 / dur).toInt())

    fun calculatePreBatchDuration(node: CoreModelNode, baseRes: OverclockResult): Double {
        // Throughput boosting, bulk processing and batch mode apply one after another after overclocking, each rounding the duration down.
        var dur = Math.max(1.0, Math.floor(baseRes.durationTicks * durationProduct(node) { it.category !== Category.COIL && it.category !== Category.MAINTENANCE && !(it.id == "gtceu:throughput_boosting" || it.id.startsWith("gtceu:bulk_processing") || it.id == "gtceu:batch_processing" || it.id == "gtceu:batch_mode") } + 1e-9))
        if (node.addons.any { it.id == "gtceu:throughput_boosting" }) dur = Math.max(1.0, Math.floor(dur * 1.6 + 1e-9))
        val bulkMult = node.addons.firstOrNull { it.id.startsWith("gtceu:bulk_processing") }?.durationMultiplier ?: 0.0
        if (bulkMult > 0.0) dur = Math.max(1.0, Math.floor(dur * bulkMult + 1e-9))
        if (node.hasThreading()) dur = Math.max(1.0, dur * CompatStarTech.Threading.getThreadingConfig(node).finalDurationMultiplier)
        return dur
    }

    fun computeBatchMultiplier(node: CoreModelNode) = if (!hasBatchModeAddon(node)) 1 else computeBatchMultiplierFromDuration(calculatePreBatchDuration(node, calculateElectricOverclock(node)))

    fun calculateLargeTurbineDuration(node: CoreModelNode, baseRes: OverclockResult): Double {
        val holderBonus = CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node)
        val rMult = node.addons.firstOrNull { it.category === Category.ROTOR }?.durationMultiplier ?: ((if (node.rotorEfficiency > 0) node.rotorEfficiency else 100) / 100.0)
        val rotorEffMult = Math.max(1.0, rMult * (1.0 + holderBonus / 100.0))
        return Math.max(1.0, baseRes.durationTicks * rotorEffMult * durationProduct(node) { it.category !== Category.ROTOR })
    }

    /** Parallel multipliers that do not add power draw (e.g. Throughput Boosting, the Hell Forge's infernal parallel). */
    fun powerConstantMultiplier(node: CoreModelNode) = CoreModelNodeLogic.Addons.getPowerConstantParallelMultiplier(node.addons) * (if (CompatStarTech.HellForge.isHellForge(node)) CompatStarTech.HellForge.computeInfernalParallel(node) else 1)

    @JvmStatic fun computeEffectiveParallel(node: CoreModelNode): Int {
        if (!node.isGenerator) return Math.max(1, computePowerConsumingParallel(node) * powerConstantMultiplier(node)) * computeBatchMultiplier(node)
        if (CompatGregtechTurbines.isLargeTurbine(node)) return CompatGregtechTurbines.getEffectiveTurbineParallel(node) * node.combinedParallelMultiplier
        if (CompatGregtechCombustion.isCombustionEngine(node)) return getEffectiveCombustionParallel(node) * Math.max(CompatGregtechCombustion.getCombustionParallelMultiplier(node), node.combinedParallelMultiplier)
        if (isGTGenerator(node) && !node.isMultiblock) {
            // A single GregTech generator runs as many recipes as fit into its tier's voltage.
            val recipeEUt = Math.abs(node.baseEUt)
            val tier = node.targetTier
            return (if (node.parallel <= 1 && recipeEUt > 0 && tier != null && recipeEUt < tier.voltage) fit(tier.voltage.toDouble(), recipeEUt) else Math.max(1, node.parallel)) * node.combinedParallelMultiplier
        }
        return computeGeneratorMultiblockParallel(node)
    }

    /** The parallel count that draws power, capped by the energy hatches; power-constant traits are left out. */
    fun computePowerConsumingParallel(node: CoreModelNode): Int {
        val effectiveBase = Math.max(if (node.isMultiblock) getDefaultParallel(node) else 1, if (node.parallel > 1) node.parallel else 1)
        var par: Int
        if (isCoilParallelNode(node)) {
            var coilPar = 0
            var nonCoilPowerConsumingMult = 1
            for (a in node.addons) {
                coilPar = Math.max(coilPar, extractCoilSmelterParallel(a))
                if (a.category !== Category.COIL && a.powerConstant == Toggle.OFF) nonCoilPowerConsumingMult *= a.parallelMultiplier
            }
            par = Math.max(1, (if (coilPar > 0) coilPar else effectiveBase) * nonCoilPowerConsumingMult)
        }
        else { par = calculateEnergyParallelCap(node, Math.max(1, effectiveBase * CoreModelNodeLogic.Addons.getPowerConsumingParallelMultiplier(node.addons))) }
        if (node.hasThreading()) par *= CompatStarTech.Threading.getThreadingConfig(node).effectiveParallels
        return par
    }

    /** Today's number for the coil before the saved one, so boards saved with the old coil table load right. */
    fun extractCoilSmelterParallel(addon: CoreCatalogAddon) = if (addon.category !== Category.COIL) 0 else CompatGregtechHardware.Coils.getCoilStats(addon.id)?.smelterParallel ?: addon.smelterParallel

    /** A non-coil machine's parallel count, capped by what its energy hatches can power. */
    fun calculateEnergyParallelCap(node: CoreModelNode, defaultCap: Int): Int {
        if (node.energyType != Energy.ELECTRIC_EU || isSteam(node)) return defaultCap
        if (node.isMultiblock && EnergyCalculator.requiresEnergyHatch(node) && !EnergyCalculator.hasEnergyHatch(node)) return defaultCap
        val singleRecipeEUt = node.baseEUt * threadingPowerMultiplier(node)
        if (singleRecipeEUt <= 0.0) return defaultCap
        val maxVoltage = EnergyCalculator.getOverclockVoltage(node)
        if (maxVoltage <= 0 || maxVoltage == Long.MAX_VALUE) return defaultCap
        return Math.min(defaultCap, fit(maxVoltage.toDouble(), singleRecipeEUt))
    }

    /** The parallel count used for power and overclocking: without power-constant multipliers and batching. The multi smelter's EU/t is already for the whole batch. */
    fun computePowerEffectiveParallel(node: CoreModelNode) = if (isCoilParallelNode(node)) 1 else if (node.isGenerator) computeEffectiveParallel(node) else computePowerConsumingParallel(node)
    fun isCoilParallelNode(node: CoreModelNode) = CoreCatalogMultiblocks.isCoilParallelMultiblock(node.machineIcon) || CoreCatalogMultiblocks.isCoilParallelMultiblock(node.multiblockWorkstation)

    fun getDefaultParallel(node: CoreModelNode?): Int {
        if (node == null) return 1
        if (node.isMultiblock && isCoilParallelNode(node)) node.addons.firstNotNullOfOrNull { extractCoilSmelterParallel(it).takeIf { p -> p > 0 } }?.let { return it }
        return CoreCatalogMultiblocks.getDefaultParallel(node)
    }

    fun autoTuneParallel(node: CoreModelNode) {
        if (node.isGenerator && CompatGregtechTurbines.isLargeTurbine(node)) { CompatGregtechTurbines.autoCalculateTurbineParallel(node) }
        else if (node.parallel <= 1) { getDefaultParallel(node).let { if (it > 1) node.parallel = it } }
    }

    fun isGtNamespace(id: ResourceLocation?) = id != null && (id.namespace == "gtceu" || id.namespace == "start")
    fun isGTGenerator(node: CoreModelNode) = node.isGenerator && node.energyType == Energy.ELECTRIC_EU && (isGtNamespace(node.recipeCategoryId) || node.availableWorkstations.any { isGtNamespace(it) } || isGtNamespace(node.machineIcon))

    fun getEffectiveCombustionParallel(node: CoreModelNode): Int {
        val recipeEUt = Math.abs(node.baseEUt)
        if (recipeEUt <= 0.0) return 1
        return fit(CompatGregtechCombustion.getBaseCombustionVoltage(node).let { if (it <= 0L) node.targetTier?.voltage ?: it else it }.toDouble(), recipeEUt)
    }

    fun computeGeneratorMultiblockParallel(node: CoreModelNode): Int {
        val rawPar = Math.max(1, node.parallel * node.combinedParallelMultiplier)
        if (!EnergyCalculator.hasEnergyHatch(node)) return rawPar
        val singleRecipeEUt = Math.abs(node.baseEUt) * node.combinedEutMultiplier
        if (singleRecipeEUt <= 0.0) return rawPar
        val dynamoCap = EnergyCalculator.getMaxEUtCapacity(node)
        if (dynamoCap <= 0 || dynamoCap >= Long.MAX_VALUE) return rawPar
        return Math.min(rawPar, fit(dynamoCap.toDouble(), singleRecipeEUt))
    }

    @JvmStatic fun getMaxParallelCapacity(node: CoreModelNode?): Int {
        if (node == null || CompatGregtechCombustion.isCombustionEngine(node)) return 1
        if (node.isGenerator || CompatGregtechTurbines.isTurbine(node)) {
            if (node.isMultiblock && !CompatGregtechTurbines.isTurbine(node) && EnergyCalculator.hasEnergyHatch(node)) {
                val singleRecipeEUt = Math.abs(node.baseEUt) * node.combinedEutMultiplier
                val dynamoCap = EnergyCalculator.getMaxEUtCapacity(node)
                val dynamoLimit = if (singleRecipeEUt > 0.0 && dynamoCap < Long.MAX_VALUE) fit(dynamoCap.toDouble(), singleRecipeEUt) else Int.MAX_VALUE
                return limitOrParallel(node, Math.min(getHatchAndHardwareParallelLimit(node), dynamoLimit))
            }
            val cap = CompatGregtechTurbines.getGeneratorMaxEUt(node)
            val recipeEUt = Math.abs(node.baseEUt)
            if (recipeEUt <= 0.0 || cap >= Double.MAX_VALUE) return Math.max(1, node.parallel)
            return Math.max(1.0, Math.ceil(cap / recipeEUt)).toInt()
        }
        // Processing machine
        var energyLimit = Int.MAX_VALUE
        val maxVoltage = EnergyCalculator.getOverclockVoltage(node)
        if (maxVoltage > 0 && maxVoltage < Long.MAX_VALUE && !isCoilParallelNode(node)) {
            val singleRecipeEUt = node.baseEUt * threadingPowerMultiplier(node)
            if (singleRecipeEUt > 0.0) energyLimit = fit(maxVoltage.toDouble(), singleRecipeEUt)
        }
        return limitOrParallel(node, Math.min(getHatchAndHardwareParallelLimit(node), energyLimit)) * powerConstantMultiplier(node) * computeBatchMultiplier(node)
    }

    fun limitOrParallel(node: CoreModelNode, limit: Int) = Math.max(1, if (limit == Int.MAX_VALUE) node.parallel else limit)

    fun getHatchAndHardwareParallelLimit(node: CoreModelNode): Int {
        val hatchLimit = node.addons.firstOrNull { it is CompatGregtechAddons.ParallelHatch }?.parallelMultiplier ?: (if (node.isMultiblock) Int.MAX_VALUE else 1)
        if (node.isMultiblock && CoreCatalogMultiblocks.isCoilParallelMultiblock(node)) return Math.min(hatchLimit, CompatGregtechHardware.Coils.getInstalledCoilStats(node)!!.smelterParallel)
        return hatchLimit
    }

    fun ids(vararg ids: String) = ids.mapNotNullTo(HashSet<ResourceLocation>()) { id(it) }
    val MACERATOR_CATEGORIES = ids("gtceu:macerator", "gtceu:macerator_recipes", "gtceu:ore_crushing", "gtceu:macerator_recycling")
    val MACERATOR_MACHINES = ids("gtceu:lp_steam_macerator", "gtceu:hp_steam_macerator", "gtceu:large_macerator").apply { Voltage.entries.mapNotNullTo(this) { id("gtceu:" + lower(it.name) + "_macerator") } }
    @JvmStatic fun isMaceratorNode(node: CoreModelNode?) = node != null && (node.recipeCategoryId in MACERATOR_CATEGORIES || node.machineIcon in MACERATOR_MACHINES || node.availableWorkstations.any { it in MACERATOR_MACHINES })

    fun computeEffectiveOutputChance(node: CoreModelNode?, outputIndex: Int, defaultChance: Double): Double {
        if (node == null || outputIndex < 0 || outputIndex >= node.outputs.size) return defaultChance
        val out = node.outputs[outputIndex]
        if (outputIndex == 0) return if (out.chance >= 1.0) 1.0 else out.getEffectiveChance(node.tierDelta)
        if (node.isMultiblock && CoreCatalogMultiblocks.isSteamOreFactory(node)) return out.getEffectiveChance(node.tierDelta)
        if (isSteam(node)) return 0.0
        // GregTech macerator byproducts need HV; each tier above adds the output's chance boost.
        if (isMaceratorNode(node)) {
            val curTierIdx = (node.targetTier ?: Voltage.LV).ordinal
            val reqTier = if (node.recipeTier > Voltage.HV) node.recipeTier else Voltage.HV
            if (curTierIdx < reqTier.ordinal) return 0.0
            return Math.min(1.0, Math.max(0.0, out.chance + (curTierIdx - reqTier.ordinal) * out.tierChanceBoost))
        }
        return if (out.chance >= 1.0) 1.0 else defaultChance
    }

    fun line(format: String, vararg args: Any?): Component = Component.literal(fmt(format, *args))
    fun durationLine(node: CoreModelNode, secondsFormat: String, cyclesPerSecond: Double) = line("§7Duration: §f" + secondsFormat + "s §7(§f%,.4f cycles/s§7)", node.role.effectiveDurationSeconds, cyclesPerSecond)

    fun buildEnergyTooltip(node: CoreModelNode?): List<Component> {
        val lines = ArrayList<Component>()
        if (node == null) return lines
        if (!node.role.isOperational(null)) {
            val warnings = node.getOperationalWarnings(null)
            if (warnings.isNotEmpty()) {
                lines.add(Component.literal("§c⚠ " + text("gui.gtcalcboard.node_warning.inactive")))
                for (warning in warnings) lines.add(Component.literal("§c❌ ").append(warning))
            }
        }
        if (node.energyType == Energy.NONE) {
            lines.add(Component.literal("§7- " + text("gui.gtcalcboard.energy_passive")))
            lines.add(durationLine(node, "%.2f", node.effectiveCyclesPerSecond))
            return lines
        }
        if (Boilers.isBoilerRecipe(node) || node.isLiquidBoilerRecipe) {
            val boilerTier = BoilerTier.getBoilerTier(node)
            lines.add(Component.literal("§6♨ " + text("gui.gtcalcboard.boiler_title")))
            lines.add(line("§7Boiler Type: %s%s", boilerTier.formatCode, boilerTier.displayName))
            if (boilerTier.build == Build.MULTIBLOCK) lines.add(line("§7Throttle: §b%d%%", node.boilerThrottle))
            lines.add(line("§7Speed Multiplier: §e%.2fx", Boilers.getBoilerSpeedMultiplier(node)))
            lines.add(durationLine(node, "%.2f", node.effectiveCyclesPerSecond))
            return lines
        }
        if (isSteam(node)) {
            lines.add(Component.literal("§6♨ " + text("gui.gtcalcboard.steam_machine_title")))
            lines.add(line("§7Total Steam Consumption: §b♨ %,.1f L/s", node.baseEUt * 2.0 * TICKS_PER_SECOND * node.machineCount))
            lines.add(line("§7Operating Mode: %s%s", node.steamMode.formatCode, node.steamMode.displayName))
            lines.add(durationLine(node, "%.4f", node.effectiveCyclesPerSecond))
            lines.add(line("§8* Steam Ratio: 1 EU = 2 mB Steam (Speed: %s)", if (node.steamMode == SteamMode.LOW_PRESSURE) "0.5x" else "1.0x"))
            return lines
        }
        val totEUt = node.effectiveTotalEUt
        if (node.isFusion) {
            lines.add(line("§d⚛ Fusion Reactor Mk%d", node.fusionTier))
            val startEU = node.euToStart
            if (startEU > 0) lines.add(line("§7Start Ignition Energy: §e%,d EU §7(§f%s EU§7)", startEU, CoreUtil.Numbers.formatCompactNumber(startEU.toDouble())))
            val tier = (node.targetTier ?: node.minFusionVoltageTier)!!
            lines.add(line("§7Running Power: §c%,.2f EU/t", totEUt))
            lines.add(line("§7Current: §e%,.4fA %s", totEUt / tier.voltage.toDouble(), tier.name))
            lines.add(durationLine(node, "%.4f", node.effectiveCyclesPerSecond))
            lines.add(line("§7Minimum Voltage Tier: §f%s", node.minFusionVoltageTier!!.name))
            if (node.efficiency < 0.999) lines.add(line("§c⚠ %s: %.1f%%", text("gui.gtcalcboard.tooltip.bottleneck_eff"), node.efficiency * 100.0))
            return lines
        }
        val tier = node.targetTier ?: Voltage.LV
        val amps = totEUt / tier.voltage.toDouble()
        if (node.isGenerator) {
            lines.add(Component.literal("§a⚡ " + text("gui.gtcalcboard.total_gen")))
            lines.add(line("§7Total Generation: §a+%,.2f EU/t", totEUt))
            lines.add(line("§7Current: §a+%,.4fA %s", amps, tier.name))
            lines.add(durationLine(node, "%.4f", if (CompatGregtechCombustion.isCombustionEngine(node)) (1.0 / Math.max(0.05, node.role.effectiveDurationSeconds)) * node.machineCount else node.effectiveCyclesPerSecond))
            if (CompatGregtechTurbines.isTurbine(node)) {
                lines.add(line("§7Holder: §b%s §7| Dynamo: §e%s §7(%dA)", CompatGregtechTurbines.getRotorHolderTier(node).name, CompatGregtechTurbines.getDynamoTier(node).name, CompatGregtechTurbines.getDynamoAmperage(node)))
                if (CompatGregtechTurbines.isCoolantBoost(node)) { lines.add(Component.literal("§b❄ " + text("gui.gtcalcboard.boost_coolant_active") + " §a(+50%)")) }
                else if (CompatGregtechTurbines.isLubricantBoost(node)) { lines.add(Component.literal("§e~ " + text("gui.gtcalcboard.boost_lubricant_active") + " §a(+25%)")) }
                if (CompatGregtechTurbines.hasRotorAddon(node)) {
                    lines.add(line("§7" + text("gui.gtcalcboard.tooltip.rotor_wear_rate") + ": §c-%,.2f dmg/s", CompatGregtechTurbines.calculateRotorWearPerSecond(node)))
                    val lifespanHours = CompatGregtechTurbines.calculateRotorLifespanHours(node)
                    if (!(lifespanHours.isInfinite() || lifespanHours <= 0)) {
                        lines.add(line("§7" + text("gui.gtcalcboard.tooltip.rotor_lifespan") + ": §e%,.2f h", lifespanHours))
                        val replacementRate = CompatGregtechTurbines.calculateRotorReplacementRatePerHour(node)
                        if (replacementRate > 0) lines.add(line("§7" + text("gui.gtcalcboard.tooltip.rotor_replacement_rate") + ": §6%,.4f /h", replacementRate))
                    }
                }
                if (node.efficiency < 0.999) lines.add(line("§e⚡ Rotor Efficiency: §f%.1f%%", node.efficiency * 100.0))
            }
            else if (CompatGregtechCombustion.isCombustionEngine(node)) {
                if (CompatGregtechCombustion.isOxygenBoosted(node)) { lines.add(Component.literal("§b💨 " + text("gui.gtcalcboard.addon.oxygen_boost") + " §a(+50% EU/t, 2x Fuel)")) }
                else if (CompatGregtechCombustion.isLiquidOxygenBoosted(node)) { lines.add(Component.literal("§b💨 " + text("gui.gtcalcboard.addon.liquid_oxygen_boost") + " §a(+100% EU/t, 2x Fuel)")) }
                if (CompatGregtechCombustion.isOxidizerBoosted(node)) lines.add(Component.literal("§b💨 " + text("gui.gtcalcboard.tooltip.oxidizer_boost") + ": §e" + CompatGregtechCombustion.getOxidizerDisplayName(node.properties.get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE)) + " §a(2x Fuel, Amp Boost)"))
                if (CompatGregtechCombustion.isCoolantBoosted(node)) lines.add(Component.literal("§b❄ " + text("gui.gtcalcboard.tooltip.coolant_boost") + ": §e" + node.properties.get(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE).label))
            }
            return lines
        }
        lines.add(Component.literal("§e⚡ " + text("gui.gtcalcboard.total_power")))
        lines.add(line("§7Total Consumption: §e%,.2f EU/t", totEUt))
        lines.add(line("§7Current: §e%,.4fA %s", amps, tier.name))
        if (node.isCompoundNode) { lines.add(line("§7Duration: §f%.4fs §7/ §f%.4fs §7(§f%,.4f cycles/s§7)", node.role.effectiveDurationSeconds, CoreModelNodeLogic.Performance.computeCompoundCycleDurationTicks(node) / TICKS_PER_SECOND, node.effectiveCyclesPerSecond)) }
        else { lines.add(durationLine(node, "%.4f", node.effectiveCyclesPerSecond)) }
        if (CompatStarTech.HellForge.isHellForge(node)) lines.add(line("§6🔥 " + text("gui.gtcalcboard.hellforge.crucible_heat") + ": §f%,d MK §7(%s) §a[%dx]", CompatStarTech.HellForge.getOperatingTemperature(node), CompatStarTech.HellForge.getSelectedFluid(node).displayName, CompatStarTech.HellForge.computeInfernalParallel(node)))
        return lines
    }

    /** Throttle and steam generation rules for GTCEu boilers. */
    object Boilers {
        val WATER_ID = id("minecraft:water")
        val BOILER_CATEGORIES = ids("gtceu:steam_boiler", "gtceu:large_boiler", "systeams:boiling", "systeams:steam_boiler", "gtceu:super_boiler")
        val LARGE_BOILER_CATEGORIES = ids("gtceu:large_boiler", "gtceu:super_boiler")
        val LARGE_BOILER_MACHINES = ids("gtceu:large_bronze_boiler", "gtceu:large_steel_boiler", "gtceu:large_titanium_boiler", "gtceu:large_tungstensteel_boiler")
        val LIQUID_BOILER_MACHINES = ids("gtceu:lp_steam_liquid_boiler", "gtceu:hp_steam_liquid_boiler", "systeams:compression_boiler", "systeams:magmatic_boiler")
        val BOILER_MACHINES = ids("gtceu:lp_steam_solid_boiler", "gtceu:hp_steam_solid_boiler", "gtceu:bronze_boiler", "gtceu:steel_boiler", "gtceu:titanium_boiler", "gtceu:tungstensteel_boiler", "systeams:lapidary_boiler", "systeams:stirling_boiler", "systeams:gourmand_boiler", "systeams:pneumatic_boiler", "systeams:disenchantment_boiler").apply {
            addAll(LARGE_BOILER_MACHINES)
            addAll(LIQUID_BOILER_MACHINES)
        }

        @JvmStatic fun isBoilerCategory(catId: ResourceLocation?) = catId in BOILER_CATEGORIES
        @JvmStatic fun isLargeBoilerCategory(catId: ResourceLocation?) = catId in LARGE_BOILER_CATEGORIES
        @JvmStatic fun isBoilerRecipe(node: CoreModelNode?) = node != null && (isBoilerCategory(node.recipeCategoryId) || node.machineIcon in BOILER_MACHINES)
        fun isLargeBoilerRecipe(node: CoreModelNode) = isLargeBoilerCategory(node.recipeCategoryId) || node.machineIcon in LARGE_BOILER_MACHINES

        /** A boiler burning a fluid other than water; with no such fluid, any item input makes it a solid boiler. */
        fun isLiquidBoilerRecipe(node: CoreModelNode?): Boolean {
            if (node == null || !isBoilerRecipe(node)) return false
            var hasItemInput = false
            for (input in node.inputs) {
                if (input.id == null) continue
                if (input.isItem) { hasItemInput = true }
                else if (input.isFluid && WATER_ID != input.id) { return true }
            }
            return !hasItemInput && node.machineIcon in LIQUID_BOILER_MACHINES
        }

        fun getBoilerSpeedMultiplier(node: CoreModelNode?): Double {
            if (node == null) return 1.0
            val bt = BoilerTier.getBoilerTier(node)
            val speed = bt.getSpeedMultiplier(if (isLiquidBoilerRecipe(node)) Toggle.ON else Toggle.OFF, if (isLargeBoilerRecipe(node)) Toggle.ON else Toggle.OFF)
            return if (bt.build == Build.MULTIBLOCK) speed * (clamp(node.properties.get(CompatGregtech.Properties.BOILER_THROTTLE), 25, 100) / 100.0) else speed
        }
    }
}
