package com.gtceu.calcboard.compat
import com.gtceu.calcboard.compat.CompatGregtechMultiblocks.Mcf
import com.gtceu.calcboard.compat.CompatGregtechMultiblocks.Mcf.ModuleType
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreModelTypes.Voltage.*
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.id
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.registries.ForgeRegistries
/** Combustion generators and engines up to Star Technology's Modular Combustion Frame, and their boosts. */
object CompatGregtechCombustion {
    @JvmField val LV_COMBUSTION_GENERATOR = id("gtceu:lv_combustion")
    @JvmField val MV_COMBUSTION_GENERATOR = id("gtceu:mv_combustion")
    @JvmField val HV_COMBUSTION_GENERATOR = id("gtceu:hv_combustion")
    val COMBUSTION_GENERATOR = id("gtceu:combustion_generator")
    // Ids used by older saved boards.
    val LEGACY_LV_COMBUSTION_GENERATOR = id("gtceu:lv_combustion_generator")
    val LEGACY_MV_COMBUSTION_GENERATOR = id("gtceu:mv_combustion_generator")
    val LEGACY_HV_COMBUSTION_GENERATOR = id("gtceu:hv_combustion_generator")
    @JvmField val LARGE_COMBUSTION_ENGINE = id("gtceu:large_combustion_engine")
    @JvmField val EXTREME_COMBUSTION_ENGINE = id("gtceu:extreme_combustion_engine")
    @JvmField val START_T1_COMBUSTION = id("start_core:luv_combustion_module")
    @JvmField val START_T2_COMBUSTION = id("start_core:zpm_combustion_module")
    /** The T3 and T4 modules are rocket modules. */
    val START_T3_COMBUSTION = id("start_core:uv_combustion_module")
    val START_T4_COMBUSTION = id("start_core:uev_combustion_module")
    val START_MCF = id("start_core:modular_combustion_frame")
    val OXYGEN = id("gtceu:oxygen")!!
    val LIQUID_OXYGEN = id("gtceu:liquid_oxygen")!!
    val LUBRICANT = id("gtceu:lubricant")!!
    val TUNGSTEN_DISULFIDE = id("gtceu:tungsten_disulfide")!!
    val WHITE_FUMING_NITRIC_ACID = id("gtceu:white_fuming_nitric_acid")!!
    val RED_FUMING_NITRIC_ACID = id("gtceu:red_fuming_nitric_acid")!!
    val DIOXYGEN_DIFLUORIDE = id("gtceu:dioxygen_difluoride")!!
    val FERROCENIUM_SUPEROXIDE = id("gtceu:ferrocenium_superoxide")!!
    val DISTILLED_WATER = Coolant.DISTILLED_WATER.fluid
    val DEIONIZED_WATER = Coolant.DEIONIZED_WATER.fluid
    val COMBUSTION_AUXILIARY_FLUIDS = setOf(OXYGEN, LIQUID_OXYGEN, LUBRICANT, TUNGSTEN_DISULFIDE, WHITE_FUMING_NITRIC_ACID, RED_FUMING_NITRIC_ACID, DIOXYGEN_DIFLUORIDE, FERROCENIUM_SUPEROXIDE, DISTILLED_WATER, DEIONIZED_WATER)
    val SINGLEBLOCK_COMBUSTION_GENERATORS = setOf(LV_COMBUSTION_GENERATOR, MV_COMBUSTION_GENERATOR, HV_COMBUSTION_GENERATOR, LEGACY_LV_COMBUSTION_GENERATOR, LEGACY_MV_COMBUSTION_GENERATOR, LEGACY_HV_COMBUSTION_GENERATOR, COMBUSTION_GENERATOR)
    val COMBUSTION_ENGINES = setOf(LARGE_COMBUSTION_ENGINE, EXTREME_COMBUSTION_ENGINE, START_T1_COMBUSTION, START_T2_COMBUSTION, START_T3_COMBUSTION, START_T4_COMBUSTION, START_MCF)
    val START_COMBUSTION_MODULES = setOf(START_T1_COMBUSTION, START_T2_COMBUSTION)
    val START_ROCKET_MODULES = setOf(START_T3_COMBUSTION, START_T4_COMBUSTION)
    val START_MODULES = START_COMBUSTION_MODULES + START_ROCKET_MODULES
    val MACHINE_TIERS = mapOf(LV_COMBUSTION_GENERATOR to LV, MV_COMBUSTION_GENERATOR to MV, HV_COMBUSTION_GENERATOR to HV, LARGE_COMBUSTION_ENGINE to EV, EXTREME_COMBUSTION_ENGINE to IV, START_MCF to LuV, START_T1_COMBUSTION to LuV, START_T2_COMBUSTION to ZPM, START_T3_COMBUSTION to UV, START_T4_COMBUSTION to UEV)
    val COMBUSTION_CATEGORY_ID = id("gtceu:combustion_generator")
    val ROCKET_CATEGORY_ID = id("start_core:modular_rocket_module")
    fun isStarTRocketMachine(icon: ResourceLocation?) = icon in START_ROCKET_MODULES
    @JvmStatic fun isCombustionFamily(node: CoreModelNode?) = node != null && (isCombustionEngine(node) || isSingleblockCombustionGenerator(node.machineIcon) || COMBUSTION_CATEGORY_ID == node.recipeCategoryId)
    fun isSingleblockCombustionGenerator(icon: ResourceLocation?) = icon in SINGLEBLOCK_COMBUSTION_GENERATORS
    fun isCombustionMachine(icon: ResourceLocation?) = isCombustionEngine(icon) || isSingleblockCombustionGenerator(icon)
    @JvmStatic fun isCombustionEngine(icon: ResourceLocation?) = icon in COMBUSTION_ENGINES

    @JvmStatic fun isCombustionEngine(node: CoreModelNode?): Boolean {
        if (node == null || isSingleblockCombustionGenerator(node.machineIcon)) return false
        if (isCombustionEngine(node.machineIcon)) return true
        if (node.isMultiblock && isCombustionEngine(node.multiblockWorkstation)) return true
        return isLargeCombustionEngine(node) || isExtremeCombustionEngine(node) || isStarTModule(node)
    }

    fun isLargeCombustionEngine(node: CoreModelNode?) = isGtEngine(node, LARGE_COMBUSTION_ENGINE, EV)
    fun isExtremeCombustionEngine(node: CoreModelNode?) = isGtEngine(node, EXTREME_COMBUSTION_ENGINE, IV)

    /** By icon, else by workstation, else a generic multiblock running combustion recipes at the engine's tier. */
    fun isGtEngine(node: CoreModelNode?, engine: ResourceLocation?, tier: Voltage): Boolean {
        if (node == null) return false
        val icon = node.machineIcon
        if (isSingleblockCombustionGenerator(icon)) return false
        if (engine == icon) return true
        if (isCombustionEngine(icon) || !node.isMultiblock || isStarTModule(node) || isModularCombustionFrame(node)) return false
        return engine == node.multiblockWorkstation || COMBUSTION_CATEGORY_ID == node.recipeCategoryId && node.targetTier == tier
    }

    fun isStarTCombustionModule(node: CoreModelNode?) = isModuleOf(node, START_COMBUSTION_MODULES)
    fun isStarTRocketModule(node: CoreModelNode?) = isModuleOf(node, START_ROCKET_MODULES)
    fun isStarTModule(node: CoreModelNode?) = isModuleOf(node, START_MODULES)

    fun isModuleOf(node: CoreModelNode?, modules: Set<ResourceLocation?>): Boolean {
        if (node == null) return false
        val icon = node.machineIcon
        if (isSingleblockCombustionGenerator(icon)) return false
        return icon in modules || node.isMultiblock && node.multiblockWorkstation in modules
    }

    @JvmStatic fun isModularCombustionFrame(node: CoreModelNode?): Boolean {
        if (node == null) return false
        node.machineIcon?.let { return START_MCF == it }
        return node.isMultiblock && START_MCF == node.multiblockWorkstation
    }

    fun isModularCombustionFrame(icon: ResourceLocation?) = START_MCF == icon
    @JvmStatic fun getMinCombustionTier() = LV
    @JvmStatic fun getMaxCombustionTier() = if (hasStarTCombustionModules()) ZPM else IV
    fun hasStarTCombustionModules() = ForgeRegistries.ITEMS != null && ForgeRegistries.ITEMS.containsKey(START_T1_COMBUSTION)
    fun hasModularCombustionFrame() = (ForgeRegistries.ITEMS != null && ForgeRegistries.ITEMS.containsKey(START_MCF)) || (ForgeRegistries.BLOCKS != null && ForgeRegistries.BLOCKS.containsKey(START_MCF))
    @JvmStatic fun getAvailableCombustionTiers(): List<Voltage> = mutableListOf(LV, MV, HV, EV, IV).apply { if (hasStarTCombustionModules()) addAll(listOf(LuV, ZPM)) }

    fun getCombustionMachineForTier(tier: Voltage?) = when (tier) {
        LV -> LV_COMBUSTION_GENERATOR
        MV -> MV_COMBUSTION_GENERATOR
        HV -> HV_COMBUSTION_GENERATOR
        EV -> LARGE_COMBUSTION_ENGINE
        IV -> EXTREME_COMBUSTION_ENGINE
        LuV -> if (hasStarTCombustionModules()) START_T1_COMBUSTION else null
        ZPM -> if (hasStarTCombustionModules()) START_T2_COMBUSTION else null
        else -> null
    }

    @JvmStatic fun getCombustionTierForMachine(icon: ResourceLocation?) = if (icon == null) null else MACHINE_TIERS[normalizeMachineIcon(icon)]

    fun normalizeMachineIcon(icon: ResourceLocation?) = when (icon) {
        LEGACY_LV_COMBUSTION_GENERATOR -> LV_COMBUSTION_GENERATOR
        LEGACY_MV_COMBUSTION_GENERATOR -> MV_COMBUSTION_GENERATOR
        LEGACY_HV_COMBUSTION_GENERATOR -> HV_COMBUSTION_GENERATOR
        else -> icon
    }

    @JvmStatic fun syncCombustionMachine(node: CoreModelNode?, targetTier: Voltage?): Boolean {
        if (node == null || targetTier == null) return false
        val targetMachine = getCombustionMachineForTier(targetTier) ?: return false
        val oldIcon = node.machineIcon
        node.targetTier = targetTier
        node.machineIcon = targetMachine
        node.setMultiblock(if (targetTier.ordinal >= EV.ordinal) Build.MULTIBLOCK else Build.SINGLEBLOCK)
        node.setGenerator(PowerFlow.GENERATOR)
        CoreCatalogParts.Names.resolve(targetMachine, null).let { if (!it.isBlank()) node.setName(it) }
        CoreMods.getAdapterForNode(node).onMachineIconChanged(node, oldIcon, targetMachine)
        syncCombustionInputs(node)
        return true
    }

    fun getCombustionPowerMultiplier(node: CoreModelNode?): Double {
        if (node == null) return 1.0
        if (isLargeCombustionEngine(node)) return if (isOxygenBoosted(node)) 1.5 else 1.0
        if (isExtremeCombustionEngine(node)) return if (isLiquidOxygenBoosted(node)) 2.0 else 1.0
        if (isStarTModule(node)) {
            val type = ModuleType.fromMachineId(node.machineIcon) ?: return 1.0
            return (if (isStarTModuleBoosted(node)) type.boostAmps else type.baseAmps).toDouble()
        }
        return if (isModularCombustionFrame(node)) getFrameCoolantMultiplier(node) else 1.0
    }

    fun getCombustionParallelMultiplier(node: CoreModelNode?): Int {
        if (node == null) return 1
        if (isLargeCombustionEngine(node) && isOxygenBoosted(node)) return 2
        if (isExtremeCombustionEngine(node) && isLiquidOxygenBoosted(node)) return 2
        return if (isStarTModule(node) && isStarTModuleBoosted(node)) 2 else 1
    }

    fun getBaseCombustionVoltage(node: CoreModelNode?): Long {
        val icon = node?.machineIcon
        return if (!isCombustionEngine(icon) || START_MCF == icon) 0L else MACHINE_TIERS[icon]!!.voltage
    }

    fun isStarTModuleBoosted(node: CoreModelNode) = node.properties.get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE).let { !blank(it) && !"none".equals(it, ignoreCase = true) }

    /** What cools a Modular Combustion Frame; saved by its lower-case name. */
    enum class Coolant(@JvmField val label: String, @JvmField val key: String) {
        NONE("None", "gui.gtcalcboard.mcf.coolant_none"), DISTILLED_WATER("Distilled (+20%)", "gui.gtcalcboard.mcf.coolant_distilled"), DEIONIZED_WATER("Deionized (+40%)", "gui.gtcalcboard.mcf.coolant_deionized");
        @JvmField val fluid: ResourceLocation? = id("gtceu:" + name.lowercase())
        fun addonId() = "start_core:" + name.lowercase() + "_coolant"
        fun next() = entries[(ordinal + 1) % entries.size]
    }

    @JvmStatic fun getMCFCoolantType(node: CoreModelNode?): Coolant {
        if (node == null) return Coolant.NONE
        val mcf = node.properties.get(CompatGregtech.Properties.MCF_COOLANT_TYPE)
        return if (mcf != Coolant.NONE) mcf else node.properties.get(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE)
    }

    @JvmStatic fun setMCFCoolantType(node: CoreModelNode?, coolant: Coolant) {
        if (node == null) return
        setCoolant(node, coolant)
        syncCombustionInputs(node)
    }

    fun setCoolant(node: CoreModelNode, coolant: Coolant) {
        node.properties.set(CompatGregtech.Properties.MCF_COOLANT_TYPE, coolant)
        node.properties.set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, coolant)
    }

    fun getFrameCoolantMultiplier(node: CoreModelNode?) = when (getMCFCoolantType(node)) {
        Coolant.DEIONIZED_WATER -> 1.4
        Coolant.DISTILLED_WATER -> 1.2
        Coolant.NONE -> if (isModularCombustionFrame(node)) 0.9 else 1.0
    }

    @JvmStatic fun computeMCFTotalPower(node: CoreModelNode?): Double {
        if (node == null) return 0.0
        return Mcf.SlotConfig.readFromNode(node).activeSlots.sumOf { it.moduleType.tier.voltage.toDouble() * (if (it.oxidizerBoosted == Toggle.ON) it.moduleType.boostAmps else it.moduleType.baseAmps) } * getFrameCoolantMultiplier(node)
    }

    @JvmRecord data class LaserHatchRecommendation(val tier: Voltage, val amps: Double, val label: String)

    /** The highest laser hatch tier above IV whose voltage the power reaches. */
    @JvmStatic fun getLaserHatchRecommendation(totalPowerEUt: Double): LaserHatchRecommendation {
        if (totalPowerEUt <= 0.0) return LaserHatchRecommendation(IV, 0.0, "IV Laser Hatch, 0.0A")
        val chosenTier = Voltage.entries.subList(IV.ordinal + 1, MAX.ordinal + 1).lastOrNull { totalPowerEUt >= it.voltage } ?: IV
        val amps = totalPowerEUt / chosenTier.voltage.toDouble()
        return LaserHatchRecommendation(chosenTier, amps, fmt("%s Laser Hatch, %.1fA", chosenTier.name, amps))
    }

    @JvmStatic fun getCentralCoolantDemandMbPerSec(node: CoreModelNode?): Double {
        if (node == null || !isModularCombustionFrame(node) || getMCFCoolantType(node) == Coolant.NONE) return 0.0
        val activeModules = Mcf.SlotConfig.readFromNode(node).activeSlotCount
        return if (activeModules <= 0) 0.0 else activeModules * (500000.0 / 3600.0)
    }

    @JvmStatic fun getMCFFuelDemandMbPerSec(node: CoreModelNode?): Map<Mcf.Fuel, Double> {
        val demand = LinkedHashMap<Mcf.Fuel, Double>()
        if (node == null || !isModularCombustionFrame(node)) return demand
        for (slot in Mcf.SlotConfig.readFromNode(node).activeSlots) { demand.merge(slot.fuel, slot.moduleType.tier.voltage.toDouble() * (if (slot.oxidizerBoosted == Toggle.ON) 2 else 1) / slot.fuel.energyPerMb * TICKS_PER_SECOND) { a, b -> a + b } }
        return demand
    }

    fun isOxygenBoosted(node: CoreModelNode?) = node != null && node.properties.get(CompatGregtech.Properties.OXYGEN_BOOST) == true
    fun isLiquidOxygenBoosted(node: CoreModelNode?) = node != null && node.properties.get(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST) == true
    fun isOxidizerBoosted(node: CoreModelNode?) = node != null && isStarTModuleBoosted(node)
    fun isCoolantBoosted(node: CoreModelNode?) = getMCFCoolantType(node) != Coolant.NONE

    fun getOxidizerDisplayName(oxidizer: String?): String {
        if (oxidizer == null || "none".equals(oxidizer, ignoreCase = true)) return "None"
        return when (oxidizer.lowercase()) {
            "white_fuming_nitric_acid" -> "WFNA"
            "red_fuming_nitric_acid" -> "RFNA"
            "dioxygen_difluoride" -> "O₂F₂"
            "ferrocenium_superoxide" -> "FcSO₂"
            else -> oxidizer
        }
    }

    fun getCombustionAuxiliaryRate(node: CoreModelNode?, fluidId: ResourceLocation?): Double {
        if (node == null || fluidId == null || fluidId !in COMBUSTION_AUXILIARY_FLUIDS || !isCombustionEngine(node)) return 0.0
        if (isLargeCombustionEngine(node)) return if (OXYGEN == fluidId && isOxygenBoosted(node)) 20.0 else 0.0
        if (isExtremeCombustionEngine(node)) return if (LIQUID_OXYGEN == fluidId && isLiquidOxygenBoosted(node)) 80.0 else 0.0
        if (isStarTModule(node)) return moduleAuxiliaryRate(ModuleType.fromMachineId(node.machineIcon), if (isStarTModuleBoosted(node)) Toggle.ON else Toggle.OFF, fluidId)
        if (!isModularCombustionFrame(node)) return 0.0
        if (DISTILLED_WATER == fluidId || DEIONIZED_WATER == fluidId) return if (fluidId == getMCFCoolantType(node).fluid) getCentralCoolantDemandMbPerSec(node) else 0.0
        return Mcf.SlotConfig.readFromNode(node).activeSlots.sumOf { moduleAuxiliaryRate(it.moduleType, it.oxidizerBoosted, fluidId) }
    }

    /** Lubricant always, oxidizer only when boosted. */
    fun moduleAuxiliaryRate(type: ModuleType?, boosted: Toggle, fluidId: ResourceLocation): Double {
        if (type == null) return 0.0
        if (type.lubricantFluid == fluidId) return type.lubricantMbPerPeriod / 3.6
        return if (boosted == Toggle.ON && type.oxidizerFluid == fluidId) type.oxidizerMbPerPeriod / 3.6 else 0.0
    }

    fun getExpectedOxidizerAddonId(node: CoreModelNode?) = moduleOfIcon(node)?.oxidizerAddonId
    fun getExpectedOxidizerPropertyType(node: CoreModelNode?) = moduleOfIcon(node)?.oxidizerFluid?.path
    fun moduleOfIcon(node: CoreModelNode?) = node?.let { ModuleType.fromMachineId(it.machineIcon) }
    @JvmStatic fun syncCombustionInputs(node: CoreModelNode?) { if (node != null && isCombustionFamily(node)) node.syncProjectedPorts() }

    fun removeCombustionAuxiliaryInputs(node: CoreModelNode?) {
        if (node == null) return
        node.restoreBaseRecipe()
        node.syncProjectedPorts()
    }

    fun ensureCombustionInputs(node: CoreModelNode?) { if (node != null && isCombustionEngine(node) && areCombustionInputsOutOfSync(node)) syncCombustionInputs(node) }

    fun areCombustionInputsOutOfSync(node: CoreModelNode): Boolean {
        if (isLargeCombustionEngine(node)) return isOxygenBoosted(node) != hasAuxiliaryFluid(node, OXYGEN)
        if (isExtremeCombustionEngine(node)) return isLiquidOxygenBoosted(node) != hasAuxiliaryFluid(node, LIQUID_OXYGEN)
        val hasCoolant = hasAuxiliaryFluid(node, DISTILLED_WATER) || hasAuxiliaryFluid(node, DEIONIZED_WATER)
        if (isStarTModule(node)) {
            val type = moduleOfIcon(node)
            if (type != null && !hasAuxiliaryFluid(node, type.lubricantFluid)) return true
            return isStarTModuleBoosted(node) != (type != null && hasAuxiliaryFluid(node, type.oxidizerFluid)) || hasCoolant
        }
        if (isModularCombustionFrame(node)) {
            val expected = HashSet<ResourceLocation?>()
            for (fuel in getMCFFuelDemandMbPerSec(node).keys) expected.add(fuel.fluidId)
            if (getCentralCoolantDemandMbPerSec(node) > 0.0) expected.add(getMCFCoolantType(node).fluid)
            for (slot in Mcf.SlotConfig.readFromNode(node).activeSlots) {
                expected.add(slot.moduleType.lubricantFluid)
                if (slot.oxidizerBoosted == Toggle.ON) expected.add(slot.moduleType.oxidizerFluid)
            }
            return expected != node.inputs.filter { it.isFluid && it.id != null }.mapTo(HashSet()) { it.id }
        }
        return isCoolantBoosted(node) != hasCoolant
    }

    fun hasAuxiliaryFluid(node: CoreModelNode, fluidId: ResourceLocation?) = node.inputs.any { it.isFluid && fluidId == it.id }

    /** Combustion engine addons: oxygen boosts, frame coolants and the Star Technology module oxidizers. */
    object Addon {
        fun isCombustionBoostAddon(addon: CoreCatalogAddon?) = addon != null && (addon.id == "gtceu:oxygen_boost" || addon.id == "gtceu:liquid_oxygen_boost" || isCoolantAddon(addon) || isOxidizerAddon(addon))
        fun isCoolantAddon(addon: CoreCatalogAddon?) = addon != null && (Coolant.DISTILLED_WATER.addonId() == addon.id || Coolant.DEIONIZED_WATER.addonId() == addon.id)
        fun isOxidizerAddon(addon: CoreCatalogAddon?) = addon != null && addon.id.matches(Regex("start_core:t[1-4]_oxidizer_boost"))

        fun isCombustionBoostCompatible(node: CoreModelNode, addon: CoreCatalogAddon): Boolean {
            if (isLargeCombustionEngine(node)) return addon.id == "gtceu:oxygen_boost"
            if (isExtremeCombustionEngine(node)) return addon.id == "gtceu:liquid_oxygen_boost"
            if (isModularCombustionFrame(node)) return isCoolantAddon(addon)
            return ModuleType.fromMachineId(node.machineIcon ?: node.multiblockWorkstation)?.oxidizerAddonId == addon.id
        }

        fun applyCombustionBoostInstallation(node: CoreModelNode, addon: CoreCatalogAddon) {
            val id = addon.id
            if (id == "gtceu:oxygen_boost" || id == "gtceu:liquid_oxygen_boost") {
                node.addons.removeIf { id == it.id }
                node.properties.set(if (id == "gtceu:oxygen_boost") CompatGregtech.Properties.OXYGEN_BOOST else CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, true)
            } else if (isCoolantAddon(addon)) {
                node.addons.removeIf { isCoolantAddon(it) }
                setCoolant(node, Coolant.valueOf(id.substring("start_core:".length, id.length - "_coolant".length).uppercase()))
            } else if (isOxidizerAddon(addon)) {
                node.addons.removeIf { isOxidizerAddon(it) }
                node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, ModuleType.entries[id["start_core:t".length] - '1'].oxidizerFluid.path)
            }
            syncCombustionInputs(node)
        }

        fun applyCombustionBoostRemoval(node: CoreModelNode, addon: CoreCatalogAddon) {
            when {
                addon.id == "gtceu:oxygen_boost" -> node.properties.set(CompatGregtech.Properties.OXYGEN_BOOST, false)
                addon.id == "gtceu:liquid_oxygen_boost" -> node.properties.set(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, false)
                isCoolantAddon(addon) -> setCoolant(node, Coolant.NONE)
                isOxidizerAddon(addon) -> node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none")
            }
            syncCombustionInputs(node)
        }
    }
}
