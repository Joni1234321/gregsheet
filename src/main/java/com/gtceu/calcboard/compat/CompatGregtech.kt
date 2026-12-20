package com.gtceu.calcboard.compat
import com.gtceu.calcboard.compat.CompatGregtechMultiblocks.Mcf.ModuleType
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelProps.Badge
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.Ports.Projected
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.RecipeConversion.formatName
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import java.lang.reflect.Method
import java.util.Collections
import java.util.IdentityHashMap
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraftforge.fml.ModList
/** GregTech CEu Modern: addons, overclocks, parts lists, recipes; most work is in other CompatGregtech* files. */
open class CompatGregtech : CoreMods.Adapter {
    companion object {
        init {
            Properties.init()
            CoreCatalogAddon.Factories.register(Category.COIL) { id, name, desc, icon, _ -> CompatGregtechAddons.Coil(id, name, desc, icon) }
            CoreCatalogAddon.Factories.register(Category.ROTOR) { id, name, desc, icon, _ -> CompatGregtechAddons.Rotor(id, name, desc, icon) }
            CoreCatalogAddon.Factories.register(Category.REFLECTOR) { id, name, desc, icon, _ -> CompatGregtechAddons.Reflector(id, name, desc, icon) }
            CoreCatalogAddon.Factories.register(Category.PARALLEL) { id, name, desc, icon, _ -> CompatGregtechAddons.ParallelHatch(id, name, desc, icon) }
            CoreCatalogAddon.Factories.register(Category.ENERGY_HATCH) { id, name, desc, icon, _ -> CompatGregtechAddons.EnergyHatch(id, name, desc, icon) }
            CoreCatalogAddon.Factories.register(Category.HATCH_BUS) { id, name, desc, icon, _ -> CompatGregtechAddons.Hatch(id, name, desc, icon) }
            Badges.registerAll()
        }

        val VANILLA_COOKING_RECIPE_TYPES: Set<ResourceLocation?> = setOf(id("minecraft:smelting"), id("minecraft:blasting"), id("minecraft:smoking"), id("minecraft:campfire_cooking"), id("minecraft:furnace"))
    }

    override val modId = "gtceu"
    override val priority = 100
    override val isLoaded: Boolean get() = ModList.get() == null || ModList.get().isLoaded("gtceu")
    override fun invalidateTextCaches() { CompatGregtechMultiblocks.StructureScanner.invalidateTextCaches() }

    /** Info pages (ore processing / vein / bedrock diagrams, multiblock previews) are not recipes a machine runs. */
    override fun handlesCategory(categoryId: ResourceLocation?) = CompatGregtechRecipes.Handler.isGTCategoryNamespace(categoryId!!.namespace) && !categoryId.path.endsWith("_diagram") && categoryId.path != "multiblock_info"

    override fun handlesNode(node: CoreModelNode?): Boolean {
        if (CoreUtil.ModCompat.isCreateMachine(node) || CompatThermal.Augments.isThermalMachine(node)) return false
        if (CompatGregtechHardware.Fusion.isFusion(node!!)) return true
        if (node.recipeCategoryId in VANILLA_COOKING_RECIPE_TYPES) return true
        for (id in arrayOf(node.machineIcon, node.recipeCategoryId)) {
            if (id == null) continue
            val ns = lower(id.namespace)
            if (ns == "minecraft" || ns == "emi") return false
            if (CompatGregtechRecipes.Handler.isGTCategoryNamespace(ns)) return true
        }
        if (node.availableWorkstations.any { CompatGregtechRecipes.Handler.isGTCategoryNamespace(it.namespace) }) return true
        val energyOverride = node.energyTypeOverride
        return energyOverride == Energy.ELECTRIC_EU || (energyOverride == null && node.baseEUt > 0 && node.machineIcon?.namespace != "minecraft")
    }

    override fun discoverAddons(collector: MutableList<CoreCatalogAddon>, recipeOutputStacks: List<ItemStack>) { CompatGregtechAddons.Crawler.discoverAddons(collector, recipeOutputStacks) }
    override fun enrichCapabilities(matrix: CoreCatalogCapabilities, emiRecipeManager: Any?) { CompatGregtechMachines.Capabilities.enrichCapabilities(matrix, emiRecipeManager) }
    override fun scanMultiblocks(emiRecipeManager: Any?) { CompatGregtechMultiblocks.Scanner.scan(emiRecipeManager) }
    override fun scanMultiblockStructures() { CompatGregtechMultiblocks.StructureScanner.scan() }
    override fun scanMultiblockStructure(machineId: ResourceLocation?) = CompatGregtechMultiblocks.StructureScanner.scanSingle(machineId)
    override fun classifyBOMPart(itemId: ResourceLocation?) = CompatGregtechMultiblocks.PartsResolver.classifyBOMPart(itemId)
    override fun accumulateStructureSlots(itemId: ResourceLocation?, category: CoreCatalogParts.Category?, amount: Int, slots: CoreCatalogParts.Structures.StructureSlotCounts) { CompatGregtechMultiblocks.PartsResolver.accumulateStructureSlots(itemId, category, amount, slots) }
    override fun isTurbine(node: CoreModelNode?) = CompatGregtechTurbines.isTurbine(node!!)
    override fun isLargeTurbine(node: CoreModelNode?) = CompatGregtechTurbines.isLargeTurbine(node!!)
    override fun isGenerator(node: CoreModelNode?) = !CoreCatalogMultiblocks.isCoilMultiblock(node!!.machineIcon) && !CoreCatalogMultiblocks.isCoilRecipeCategory(node.recipeCategoryId) && (node.isGenerator || CompatGregtechTurbines.isTurbine(node) || node.baseEUt < 0)
    override fun getGeneratorMaxPower(node: CoreModelNode?) = CompatGregtechTurbines.getGeneratorMaxEUt(node!!)
    override fun computeEffectiveOutputChance(node: CoreModelNode?, outputIndex: Int, defaultChance: Double) = CompatGregtechPower.computeEffectiveOutputChance(node, outputIndex, defaultChance)
    override fun getMaxParallelCapacity(node: CoreModelNode?) = CompatGregtechPower.getMaxParallelCapacity(node)
    override fun supportsAddons(node: CoreModelNode?) = CompatGregtechAddons.Compatibility.supportsAddons(node)
    override fun getApplicableAddonCategories(node: CoreModelNode?): List<Category> = CompatGregtechAddons.Compatibility.getApplicableAddonCategories(node)
    override fun isAddonCompatible(node: CoreModelNode?, addon: CoreCatalogAddon?) = CompatGregtechAddons.Compatibility.isAddonCompatible(node, addon)
    override fun canInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?) = CompatGregtechAddons.Compatibility.canInstallAddon(node, addon)
    override fun getPreferredMultiblockWorkstation(node: CoreModelNode?, availableWorkstations: List<ResourceLocation>?) = CompatGregtechMachines.WorkstationSelector.getPreferredMultiblockWorkstation(node!!, availableWorkstations!!)
    override fun onAddonInstalled(node: CoreModelNode?, addon: CoreCatalogAddon?) { CompatGregtechAddons.Lifecycle.onAddonInstalled(node, addon) }
    override fun onAddonRemoved(node: CoreModelNode?, addon: CoreCatalogAddon?) { CompatGregtechAddons.Lifecycle.onAddonRemoved(node, addon) }
    override fun onAddonsUpdated(node: CoreModelNode?) { if (node!!.isMultiblock) CompatGregtechHatches.EnergyCalculator.updateNodeTierFromEnergyHatches(node) }

    override fun buildAddonTooltip(node: CoreModelNode?, addon: CoreCatalogAddon?, isActiveAddon: Toggle?, tooltip: MutableList<Component>) {
        val category = addon!!.category
        if (category === Category.ROTOR) {
            tooltip.add(Badges.line("§a⚙ ", "gui.gtcalcboard.addon.rotor.efficiency", "${Math.round(addon.durationMultiplier * 100.0).toInt()}%"))
            tooltip.add(Badges.line("§6⚡ ", "gui.gtcalcboard.addon.rotor.power", "${if (addon.rotorPower > 0) addon.rotorPower else 100}%"))
        }
        else if (category === Category.COIL) {
            tooltip.add(Badges.line("§6♨ ", "gui.gtcalcboard.addon.stat.coil_temp", addon.coilTemperature))
            val tailored = addon.forMachine(node)
            if (tailored.parallelMultiplier > 1) tooltip.add(Badges.line("§b⚡ ", "gui.gtcalcboard.addon.stat.parallel", tailored.parallelMultiplier))
            if (tailored.durationMultiplier != 1.0) tooltip.add(Badges.line("§a⏳ ", "gui.gtcalcboard.addon.stat.speed_mult", fmt("%.2fx", 1.0 / tailored.durationMultiplier)))
            if (tailored.eutMultiplier != 1.0) tooltip.add(Badges.line("§e⚡ ", "gui.gtcalcboard.addon.stat.eut_mult", fmt("%.2fx", tailored.eutMultiplier)))
        }
        else if (category === Category.REFLECTOR) { tooltip.add(Badges.line("§b✦ ", "gui.gtcalcboard.addon.reflector.tier", addon.reflectorTier)) }
    }

    override fun getResetAddonCards(node: CoreModelNode?): List<CoreCatalogAddon> {
        val list = ArrayList<CoreCatalogAddon>()
        if (node!!.isTurbine && node.isMultiblock) list.add(CompatGregtechAddons.Rotor("gtceu:rotor_standard", text("gui.gtcalcboard.rotor.standard"), text("gui.gtcalcboard.addon.turbine_efficiency_desc", "100"), id("gtceu:turbine_rotor"), 100, 100, 1600.0).apply { discoverySource = "Standard Default Rotor" })
        if (CompatGregtechHardware.Fusion.isFusion(node)) list.add(CompatGregtechAddons.Reflector("gtceu:reflector_none", text("gui.gtcalcboard.reflector.none"), text("gui.gtcalcboard.reflector.none_desc"), null, 0).apply { discoverySource = "No Reflector Default" })
        return list
    }

    override fun validateNode(node: CoreModelNode?, warnings: MutableList<Component>?): Boolean = validateNode(node, null, warnings)
    override fun validateNode(node: CoreModelNode?, graph: CoreModelGraph?, warnings: MutableList<Component>?): Boolean = CompatGregtechMachines.Validator.validateNode(node!!, graph, warnings)
    override fun tailorAddon(addon: CoreCatalogAddon, targetNode: CoreModelNode?): CoreCatalogAddon = if (targetNode != null && addon.category === Category.COIL) CompatGregtechHardware.Coils.tailorCoilAddon(addon, targetNode) else addon
    override fun computeOverclock(node: CoreModelNode?, targetTier: Voltage?, powerFlow: PowerFlow?) = CompatGregtechPower.computeOverclock(node!!, targetTier, powerFlow)
    override fun buildEnergyTooltip(node: CoreModelNode?) = CompatGregtechPower.buildEnergyTooltip(node)
    override fun adaptRecipeDetails(emiRecipe: Any?, backingRecipe: Any?, details: CoreModelRecipe.Details?) = CompatGregtechRecipes.Handler.adaptRecipeDetails(emiRecipe, backingRecipe, details!!)

    override fun buildCompoundRecipe(recipeObj: Any?, backingRecipe: Any?, preferredWorkstation: ResourceLocation?, startX: Double, startY: Double): CoreModelRecipe.CompoundBuilder.CompoundCluster? {
        if (!CompatGregtechRecipes.Layered.isLayeredRecipe(backingRecipe, recipeObj)) return null
        val machineName = if (preferredWorkstation != null) formatName(preferredWorkstation.path) else CompatGregtechRecipes.Handler.extractRecipeCategoryId(recipeObj, backingRecipe)?.let { formatName(it.path) } ?: (recipeObj as? dev.emi.emi.api.recipe.EmiRecipe)?.category?.id?.let { formatName(it.path) } ?: "Machine"
        val icon = preferredWorkstation ?: CoreMods.ViewerBridges.getActiveBridge()?.findMachineIcon(recipeObj)
        val details = CoreModelRecipe.Details()
        CompatGregtechRecipes.Details.extractGTRecipeDetails(backingRecipe ?: recipeObj, details)
        return CompatGregtechRecipes.Layered.buildCompoundCluster(backingRecipe, recipeObj, machineName, icon, preferredWorkstation, details.tier, startX, startY)
    }

    override fun computeSingleMachinePower(node: CoreModelNode?) = CompatGregtechPower.computeSingleMachinePower(node!!)
    override fun computeEffectiveParallel(node: CoreModelNode?) = CompatGregtechPower.computeEffectiveParallel(node!!)
    override fun getDefaultParallel(node: CoreModelNode?) = CompatGregtechPower.getDefaultParallel(node)
    override fun autoTuneParallel(node: CoreModelNode?) { CompatGregtechPower.autoTuneParallel(node!!) }

    override fun supportsSteamMode(node: CoreModelNode?): Boolean {
        if (node!!.steamMode.isSteam) return true
        if (CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon) || CoreCatalogMultiblocks.isSteamMultiblock(node.multiblockWorkstation)) return true
        val catId = node.recipeCategoryId
        if (catId != null && (CoreCatalogCapabilities.INSTANCE.getCapability(catId).supportsSteamMode() || catId in VANILLA_COOKING_RECIPE_TYPES)) return true
        for (ws in node.availableWorkstations) {
            val path = ws.path
            if (CoreCatalogMultiblocks.isSteamMultiblock(ws) || path.startsWith("steam_") || path.startsWith("lp_steam_") || path.startsWith("hp_steam_")) return true
            if (ws.namespace == "gtceu" && CompatGregtechReflection.getMachineDefinition(ws)?.let { CompatGregtechMachines.Capabilities.isSteamDefinition(it, ws) } == true) return true
        }
        return false
    }

    override fun getMultiblockWorkstations(node: CoreModelNode?) = CompatGregtechMachines.Workstations.getMultiblockWorkstations(node!!)
    override fun getWorkstationForTier(node: CoreModelNode?, tier: Voltage?) = CompatGregtechMachines.Workstations.getWorkstationForTier(node!!, tier)
    override fun onMachineIconChanged(node: CoreModelNode?, oldIcon: ResourceLocation?, newIcon: ResourceLocation?) { CompatGregtechMachines.Lifecycle.onMachineIconChanged(node!!, oldIcon, newIcon) }
    override fun hasNativePerfectOverclock(machineId: ResourceLocation?) = CompatGregtechMachines.Overclock.hasNativePerfectOverclock(machineId, null)
    override fun getEnergyType(node: CoreModelNode?) = CompatGregtechPower.getEnergyType(node)
    override fun onSteamModeChanged(node: CoreModelNode?, oldMode: CoreModelTypes.SteamMode?, newMode: CoreModelTypes.SteamMode?) { CompatGregtechMachines.Lifecycle.onSteamModeChanged(node!!, oldMode!!, newMode!!) }
    override fun computeEffectiveIngredientRate(node: CoreModelNode?, stack: CoreModelRecipe.Stack?, side: Side?, defaultRate: Double) = CompatGregtechMachines.Lifecycle.ingredientRate(node!!, stack!!, side, defaultRate, Toggle.ON)
    override fun computeSingleMachineIngredientRate(node: CoreModelNode?, stack: CoreModelRecipe.Stack?, side: Side?, defaultRate: Double) = CompatGregtechMachines.Lifecycle.ingredientRate(node!!, stack!!, side, defaultRate, Toggle.OFF)
    override fun isBoilerRecipe(node: CoreModelNode?) = CompatGregtechPower.Boilers.isBoilerRecipe(node)
    override fun isLiquidBoilerRecipe(node: CoreModelNode?) = CompatGregtechPower.Boilers.isLiquidBoilerRecipe(node)

    override fun resolveStructureParts(node: CoreModelNode?, dualLowerTierEnergyHatches: Toggle?, hatchTierMode: CoreCatalogParts.HatchTierMode?): List<CoreCatalogParts.StructurePart> {
        if (node!!.isMultiblock || CoreCatalogMultiblocks.isMultiblock(node.machineIcon)) return CompatGregtechMultiblocks.PartsResolver.resolveStructureParts(node, dualLowerTierEnergyHatches, hatchTierMode)
        return super.resolveStructureParts(node, dualLowerTierEnergyHatches, hatchTierMode)
    }

    /** A Modular Combustion Frame counts as itself plus one multiblock per docked module. */
    override fun getMultiblockCount(node: CoreModelNode?, baseMachineCount: Int) = if (!CompatGregtechCombustion.isModularCombustionFrame(node)) baseMachineCount else baseMachineCount * (1 + CompatGregtechMultiblocks.Mcf.SlotConfig.readFromNode(node!!).activeSlotCount)
    override fun isFusion(node: CoreModelNode?) = CompatGregtechHardware.Fusion.isFusion(node!!)
    override fun getFusionTier(node: CoreModelNode?) = CompatGregtechHardware.Fusion.getFusionTier(node!!)
    override fun getMinFusionVoltageTier(node: CoreModelNode?): Voltage? = CompatGregtechHardware.Fusion.getMinFusionVoltageTier(node!!)
    override fun getMinimumWorkstationTier(node: CoreModelNode?) = CompatGregtechMachines.Workstations.getMinimumWorkstationTier(node!!)
    override fun getRecipeCategoryIdForMachine(machineId: ResourceLocation?) = CompatGregtechMachines.Workstations.getRecipeCategoryIdForMachine(machineId)
    override fun sanitizeTargetTier(node: CoreModelNode?, requestedTier: Voltage?) = CompatGregtechMachines.Workstations.sanitizeTargetTier(node!!, requestedTier)

    override fun formatAddonSubtitle(node: CoreModelNode?, addon: CoreCatalogAddon?) = when (addon) {
        is CompatGregtechAddons.EnergyHatch -> String.format("Tier: %s (%,dA)", addon.tier.name, addon.amperage)
        is CompatGregtechAddons.Hatch -> String.format("Tier: %s", addon.tier.name)
        else -> super.formatAddonSubtitle(node, addon)
    }

    override fun formatAddonBadge(node: CoreModelNode?, addon: CoreCatalogAddon?) = when (addon) {
        is CompatGregtechAddons.EnergyHatch -> if (addon.amperage > 2) String.format("§e⚡%s (%,dA)", addon.tier.name, addon.amperage) else String.format("§e⚡%s", addon.tier.name)
        is CompatGregtechAddons.Hatch -> String.format("§d⚡%s", addon.tier.name)
        else -> super.formatAddonBadge(node, addon)
    }

    override fun initialize() {
        CoreModelProps.Extractors.register(EbfExtractor())
        CoreModelProps.Extractors.register(FusionEnergyExtractor())
        CoreModelProps.Extractors.register(CleanroomExtractor())
        CoreModelProps.Extractors.register(CircuitExtractor())
    }

    /** GregTech overclocks count tiers above the recipe; a ULV recipe gets one fewer. */
    override fun calculateTierDelta(node: CoreModelNode?, targetTier: Voltage?, recipeTier: Voltage?) = if (targetTier == null || recipeTier == null) 0 else Math.max(0, targetTier.ordinal - recipeTier.ordinal - (if (recipeTier == Voltage.ULV) 1 else 0))
    override fun isMultiblock(machineId: ResourceLocation?) = isCombustionEngine(machineId) || CompatGregtechReflection.isMultiblockDefinition(CompatGregtechReflection.getMachineDefinition(machineId))
    override fun isCoilMultiblock(machineId: ResourceLocation?) = CompatGregtechReflection.isCoilWorkableClass(CompatGregtechReflection.getMachineClass(CompatGregtechReflection.getMachineDefinition(machineId))) || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(machineId).kind != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC
    override fun isCombustionEngine(machineId: ResourceLocation?) = CompatGregtechCombustion.isCombustionEngine(machineId)
    override fun isPlasmaTurbine(node: CoreModelNode?) = CompatGregtechTurbines.Plasma.isPlasmaTurbine(node!!)
    override fun isCombustionMachine(node: CoreModelNode?) = CompatGregtechCombustion.isCombustionEngine(node)
    override fun hasTurbineSignature(machineId: ResourceLocation?, alias: ResourceLocation?) = (CompatGregtechReflection.getMachineDefinition(machineId) ?: CompatGregtechReflection.getMachineDefinition(alias))?.let { CompatGregtechReflection.hasTurbineSignature(it) } == true
    override fun isThreadingAvailable(node: CoreModelNode?) = CompatStarTech.Threading.isThreadingAvailable(node!!)
    override fun hasThreading(node: CoreModelNode?) = CompatStarTech.Threading.hasThreading(node!!)
    override fun setThreadingActive(node: CoreModelNode?, active: Toggle?) { CompatStarTech.Threading.setThreadingActive(node!!, active) }
    override fun projectInputPorts(node: CoreModelNode?, baseSpec: CoreModelRecipe.Spec?) = Ports.projectInputPorts(node, baseSpec)
    override fun projectOutputPorts(node: CoreModelNode?, baseSpec: CoreModelRecipe.Spec?) = Ports.projectOutputPorts(node, baseSpec)
    override fun sanitizeLegacyCoreInputs(node: CoreModelNode?, savedInputs: List<CoreModelRecipe.Stack>?) = Ports.sanitizeLegacyCoreInputs(node, savedInputs)

    /** GTCEu property keys. The names are saved in boards, so never change them. */
    object Properties {
        val FUSION_START_EU: CoreModelProps.Key<Long> = CoreModelProps.register(CoreModelProps.Key.ofLong("fusion_start_eu", 0L))
        val REQUIRED_REFLECTOR_TIER: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("required_reflector_tier", 0))
        val EBF_TEMPERATURE: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("ebf_temperature", 0))
        val CLEANROOM_TYPE: CoreModelProps.Key<String> = CoreModelProps.register(CoreModelProps.Key.ofString("cleanroom_type", ""))
        val BOILER_THROTTLE: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("boiler_throttle", 100))
        val TURBINE_ROTOR_EFFICIENCY: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("rotor_efficiency", 100))
        val TURBINE_ROTOR_POWER: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("rotor_power", 100))
        val TURBINE_ROTOR_NAME: CoreModelProps.Key<String> = CoreModelProps.register(CoreModelProps.Key.ofString("rotor_name", "Standard (100%)"))
        /** No default tier: Class.cast(null) hands ofEnum the null its type does not allow. */
        val ROTOR_HOLDER_TIER: CoreModelProps.Key<Voltage> = CoreModelProps.register(CoreModelProps.Key.ofEnum("rotor_holder_tier", Voltage::class.java, Voltage::class.java.cast(null)))
        val DYNAMO_HATCH_TIER: CoreModelProps.Key<Voltage> = CoreModelProps.register(CoreModelProps.Key.ofEnum("dynamo_hatch_tier", Voltage::class.java, Voltage::class.java.cast(null)))
        val DYNAMO_AMPERAGE: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("dynamo_amperage", 16))
        val LUBRICANT_BOOST: CoreModelProps.Key<Boolean> = CoreModelProps.register(CoreModelProps.Key.ofBoolean("lubricant_boost", Toggle.OFF))
        val COOLANT_BOOST: CoreModelProps.Key<Boolean> = CoreModelProps.register(CoreModelProps.Key.ofBoolean("coolant_boost", Toggle.OFF))
        val ROTOR_WEAR_PER_SEC: CoreModelProps.Key<Double> = CoreModelProps.register(CoreModelProps.Key.ofDouble("rotor_wear_per_sec", 0.0))
        @JvmField val EBF_PERFECT_OC_COUNT: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("ebf_perfect_oc_count", 0))
        @JvmField val OXYGEN_BOOST: CoreModelProps.Key<Boolean> = CoreModelProps.register(CoreModelProps.Key.ofBoolean("oxygen_boost", Toggle.OFF))
        @JvmField val LIQUID_OXYGEN_BOOST: CoreModelProps.Key<Boolean> = CoreModelProps.register(CoreModelProps.Key.ofBoolean("liquid_oxygen_boost", Toggle.OFF))
        val COMBUSTION_COOLANT_TYPE: CoreModelProps.Key<CompatGregtechCombustion.Coolant> = CoreModelProps.register(CoreModelProps.Key.ofEnumLowerCase("combustion_coolant_type", CompatGregtechCombustion.Coolant::class.java, CompatGregtechCombustion.Coolant.NONE))
        val COMBUSTION_OXIDIZER_TYPE: CoreModelProps.Key<String> = CoreModelProps.register(CoreModelProps.Key.ofString("combustion_oxidizer_type", "none"))
        val MCF_COOLANT_TYPE: CoreModelProps.Key<CompatGregtechCombustion.Coolant> = CoreModelProps.register(CoreModelProps.Key.ofEnumLowerCase("mcf_coolant_type", CompatGregtechCombustion.Coolant::class.java, CompatGregtechCombustion.Coolant.NONE))
        val MCF_SLOTS_DATA: CoreModelProps.Key<String> = CoreModelProps.register(CoreModelProps.Key.ofString("mcf_slots_data", "[]"))
        /** Loads the class, which registers the keys above. */
        fun init() {}
    }

    /** The one main kind of a GTCEu machine, worked out from its generator role, machine class and capabilities. */
    enum class Archetype {
        /** Distillation Tower, Chemical Reactor, Centrifuge, Assembler... */
        STANDARD_PROCESSING,
        /** Heating coil machines: Electric Blast Furnace, Pyrolyse Oven, Cracker, Multi Smelter... */
        COIL_HEATED,
        /** Steam, Gas and Plasma Turbines. */
        TURBINE,
        /** Combustion generators and engines. */
        COMBUSTION_GENERATOR,
        /** Steam machines and boilers. */
        STEAM_MACHINE,
        /** Fusion Reactor MK1-MK4. */
        FUSION_REACTOR,
        /** Star Technology threaded component machines. */
        THREADED_SYNTHESIS
    }

    /** Extra fluid inputs of GregTech machines: steam, oxygen, coolant, lubricant, oxidizer. */
    object Ports : CoreMods.PortProjection {
        val STEAM_ID = id("gtceu:steam")
        val FLUID_NAMES = mapOf(CompatGregtechCombustion.OXYGEN to "Oxygen", CompatGregtechCombustion.LIQUID_OXYGEN to "Liquid Oxygen", CompatGregtechCombustion.LUBRICANT to "Lubricant", CompatGregtechCombustion.TUNGSTEN_DISULFIDE to "Tungsten Disulfide", CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID to "White Fuming Nitric Acid", CompatGregtechCombustion.RED_FUMING_NITRIC_ACID to "Red Fuming Nitric Acid", CompatGregtechCombustion.DIOXYGEN_DIFLUORIDE to "Dioxygen Difluoride", CompatGregtechCombustion.FERROCENIUM_SUPEROXIDE to "Ferrocenium Superoxide", CompatGregtechCombustion.DISTILLED_WATER to "Distilled Water", CompatGregtechCombustion.DEIONIZED_WATER to "Deionized Water")

        override fun projectInputPorts(node: CoreModelNode?, baseSpec: CoreModelRecipe.Spec?): List<Projected> {
            val ports = ArrayList<Projected>()
            val durSec = Math.max(0.05, node!!.baseDurationTicks / TICKS_PER_SECOND)
            if (CompatGregtechCombustion.isModularCombustionFrame(node)) { projectMCFInputs(node, ports, durSec) }
            else {
                sanitizeLegacyCoreInputs(node, baseSpec?.baseInputs?.takeIf { it.isNotEmpty() } ?: node.inputs).forEachIndexed { i, stack -> ports.add(Projected.ofCore(stack, i)) }
                appendSteamInput(node, ports)
                appendCombustionInputs(node, ports, durSec)
            }
            return Collections.unmodifiableList(ports)
        }

        override fun projectOutputPorts(node: CoreModelNode?, baseSpec: CoreModelRecipe.Spec?) = CoreMods.PortProjection.asIs(baseSpec?.baseOutputs?.takeIf { it.isNotEmpty() } ?: node!!.outputs)

        fun appendSteamInput(node: CoreModelNode, ports: MutableList<Projected>) {
            val steamMode = node.steamMode
            if (!steamMode.isSteam) return
            val durTicks = node.baseDurationTicks * steamMode.durationMultiplier
            // Singleblock steam machines burn 2 steam per EU.
            val batchAmount = if (node.isMultiblock || CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon)) (CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.machineIcon, steamMode) * durTicks) / Math.max(1, node.parallel) else ((if (node.baseEUt > 0) node.baseEUt else 4.0) * 2.0) * durTicks
            ports.add(Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(STEAM_ID, "Steam", batchAmount), CoreModelTypes.Ports.STEAM_MODE))
        }

        fun appendCombustionInputs(node: CoreModelNode, ports: MutableList<Projected>, durSec: Double) {
            if (!CompatGregtechCombustion.isCombustionEngine(node)) return
            val parallel = Math.max(1, CompatGregtechPower.computeEffectiveParallel(node))
            if (CompatGregtechCombustion.isLargeCombustionEngine(node)) { if (CompatGregtechCombustion.isOxygenBoosted(node)) addAux(ports, CompatGregtechCombustion.OXYGEN, 20.0, durSec, parallel, "gtceu:oxygen_boost") }
            else if (CompatGregtechCombustion.isExtremeCombustionEngine(node)) { if (CompatGregtechCombustion.isLiquidOxygenBoosted(node)) addAux(ports, CompatGregtechCombustion.LIQUID_OXYGEN, 80.0, durSec, parallel, "gtceu:liquid_oxygen_boost") }
            else if (CompatGregtechCombustion.isStarTCombustionModule(node) || CompatGregtechCombustion.isStarTRocketModule(node)) {
                val type = ModuleType.fromMachineId(node.machineIcon) ?: return
                addAux(ports, type.lubricantFluid, type.lubricantMbPerPeriod / 3.6, durSec, parallel, "start_core:lubricant")
                if (CompatGregtechCombustion.isOxidizerBoosted(node)) addAux(ports, type.oxidizerFluid, type.oxidizerMbPerPeriod / 3.6, durSec, parallel, type.oxidizerAddonId)
            }
        }

        fun addAux(ports: MutableList<Projected>, fluid: ResourceLocation?, ratePerSec: Double, durSec: Double, parallel: Int, sourceAddonId: String?) { ports.add(Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(fluid, FLUID_NAMES[fluid] ?: fluid?.path, (ratePerSec * durSec) / parallel), sourceAddonId)) }

        /** Fuels are the frame's own recipe; coolant and each module's lubricant/oxidizer come on top. */
        fun projectMCFInputs(node: CoreModelNode, ports: MutableList<Projected>, durSec: Double) {
            val parallel = Math.max(1, CompatGregtechPower.computeEffectiveParallel(node))
            var coreIdx = 0
            for ((fuel, rate) in CompatGregtechCombustion.getMCFFuelDemandMbPerSec(node)) ports.add(Projected(CoreModelRecipe.Stack.fluid(fuel.fluidId, fuel.displayName, (rate * durSec) / parallel), CoreModelTypes.Ports.Role.CORE_RECIPE, coreIdx++, null))
            val coolantRate = CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node)
            if (coolantRate > 0.0) CompatGregtechCombustion.getMCFCoolantType(node).let { addAux(ports, it.fluid, coolantRate, durSec, parallel, it.addonId()) }
            val auxRates = LinkedHashMap<ResourceLocation, Double>()
            for (slot in CompatGregtechMultiblocks.Mcf.SlotConfig.readFromNode(node).activeSlots) {
                val type = slot.moduleType
                auxRates.merge(type.lubricantFluid, type.lubricantMbPerPeriod / 3.6) { a, b -> a + b }
                if (slot.oxidizerBoosted == Toggle.ON) auxRates.merge(type.oxidizerFluid, type.oxidizerMbPerPeriod / 3.6) { a, b -> a + b }
            }
            auxRates.forEach { (fluid, rate) -> addAux(ports, fluid, rate, durSec, parallel, "start_core:mcf_auxiliary") }
        }

        /** Drops the steam and combustion extras that older boards saved as normal recipe inputs. */
        override fun sanitizeLegacyCoreInputs(node: CoreModelNode?, savedInputs: List<CoreModelRecipe.Stack>?): List<CoreModelRecipe.Stack> {
            val isSteam = node!!.steamMode.isSteam
            val isCombustion = CompatGregtechCombustion.isCombustionEngine(node) || CompatGregtechCombustion.isModularCombustionFrame(node)
            return savedInputs!!.filter { !(it.isFluid && ((isSteam && STEAM_ID == it.id) || (isCombustion && it.id in CompatGregtechCombustion.COMBUSTION_AUXILIARY_FLUIDS))) }.map { it.copy() }
        }
    }

    /** GregTech card badges (fusion, cleanroom, turbines, hatches, coils, boosts...). */
    object Badges {
        fun registerAll() {
            CoreModelProps.Badges.register(::fusionBadges)
            CoreModelProps.Badges.register(::cleanroomBadges)
            CoreModelProps.Badges.register(::reflectorBadges)
            CoreModelProps.Badges.register(::turbineDeficitBadges)
            CoreModelProps.Badges.register(::missingEnergyHatchBadges)
            CoreModelProps.Badges.register(::coilBadges)
            CoreModelProps.Badges.register(::combustionBoostBadges)
            CoreModelProps.Badges.register { node, _ -> hellForgeBadges(node) }
        }

        fun line(prefix: String, key: String, vararg args: Any?): Component = Component.literal(prefix).append(Component.translatable(key, *args))
        /** A badge whose text and outline share one colour, unless an outline is given. */
        fun badge(text: String, color: Long, bg: Long, tooltip: List<Component>, warning: Toggle = Toggle.OFF, onClick: Runnable? = null, outline: Long = color) = Badge(text, color.toInt(), bg.toInt(), outline.toInt(), tooltip, warning, onClick)
        /** A red warning badge from plain translated lines. */
        fun warning(text: String, vararg lines: String) = listOf(badge(text, 0xFFFF5555, 0xEE3D1E1E, lines.map { Component.literal(it) }, Toggle.ON))

        /** Fusion reactor Mk level and the energy needed to start it. */
        fun fusionBadges(node: CoreModelNode, store: CoreModelProps.Store): List<Badge> {
            val startEU = store.get(Properties.FUSION_START_EU)
            if (startEU <= 0 && !CompatGregtechHardware.Fusion.isFusionCategory(node.recipeCategoryId) && !node.isFusion) return listOf()
            val mkLabel = when (CompatGregtechMachines.Workstations.extractVoltageTierFromIcon(node.machineIcon) ?: node.targetTier) {
                Voltage.LuV -> "Mk1"
                Voltage.ZPM -> "Mk2"
                Voltage.UV -> "Mk3"
                Voltage.UHV -> "AUX I"
                Voltage.UEV -> "Mk4"
                Voltage.UIV -> "AUX II"
                Voltage.UXV -> "Mk5"
                Voltage.OpV -> "AUX III"
                Voltage.MAX -> "Mk6"
                else -> "Mk" + (if (startEU <= 160_000_000L) 1 else if (startEU <= 320_000_000L) 2 else 3)
            }
            val tierBadge = badge("⚛ $mkLabel", 0xFFFFFFFF, 0xEE3D1B5E, listOf(line("§d⚛ ", "gui.gtcalcboard.badge.fusion_reactor_title", mkLabel), line("§7", "gui.gtcalcboard.badge.operating_voltage_tier", "§f" + node.targetTier!!.name)), outline = 0xFFCC44FF)
            if (startEU <= 0) return listOf(tierBadge)
            val compact = CoreUtil.Numbers.formatCompactNumber(startEU.toDouble())
            return listOf(tierBadge, badge("⚡ $compact EU", 0xFFFFAA00, 0xEE3D2B1E, listOf(line("§e⚡ ", "gui.gtcalcboard.fusion_start_buffer_title"), line("§7", "gui.gtcalcboard.badge.required_ignition_energy", fmt("§e%,d", startEU)), Component.literal(fmt("§7Formatted: §f%s EU", compact)))))
        }

        /** Cleanroom or sterile room needed by the recipe. */
        fun cleanroomBadges(node: CoreModelNode, store: CoreModelProps.Store): List<Badge> {
            val cleanroom = store.get(Properties.CLEANROOM_TYPE)
            if (cleanroom.isEmpty()) return listOf()
            return listOf(badge(if (lower(cleanroom).startsWith("sterile")) "☣ Sterile" else "★ Cleanroom", 0xFF55FFFF, 0xEE1E2D3D, listOf(line("§b★ ", "gui.gtcalcboard.badge.cleanroom_required"), line("§7", "gui.gtcalcboard.badge.cleanroom_type", "§f$cleanroom"))))
        }

        /** Fusion reflector: installed tier against the one required. Each tier above doubles speed. */
        fun reflectorBadges(node: CoreModelNode, store: CoreModelProps.Store): List<Badge> {
            val reqTier = store.get(Properties.REQUIRED_REFLECTOR_TIER)
            val instTier = node.installedReflectorTier
            if (reqTier <= 0) return if (instTier <= 0) listOf() else listOf(badge("✦ T$instTier", 0xFF55FFFF, 0xEE1E3D3D, listOf(line("§b✦ ", "gui.gtcalcboard.reflector_installed_title"), line("§7", "gui.gtcalcboard.badge.installed_reflector", "§bTier $instTier"))))
            if (instTier < reqTier) return listOf(badge(text("gui.gtcalcboard.node_badge.reflector_required", reqTier), 0xFFFF5555, 0xEE3D1E1E, listOf(line("§c⚠ ", "gui.gtcalcboard.reflector_missing_title"), line("§7", "gui.gtcalcboard.badge.required_reflector", reqTier), line("§7", "gui.gtcalcboard.badge.installed_reflector", if (instTier > 0) "§eTier $instTier" else text("gui.gtcalcboard.reflector.none")), line("§c❌ ", "gui.gtcalcboard.reflector_missing_desc", reqTier)), Toggle.ON))
            val tooltip = mutableListOf(line("§b✦ ", "gui.gtcalcboard.reflector_valid_title"), line("§7", "gui.gtcalcboard.badge.installed_reflector", "§aTier $instTier"), line("§7", "gui.gtcalcboard.badge.required_reflector", reqTier))
            val boost = instTier - reqTier
            if (boost > 0) tooltip.add(line("§e⚡ ", "gui.gtcalcboard.reflector_boost_tooltip", boost, 1 shl boost))
            tooltip.add(line("§a✔ ", "gui.gtcalcboard.reflector_met"))
            return listOf(badge("✦ T$instTier", 0xFF55FFFF, 0xEE1E3D3D, tooltip))
        }

        /** A turbine that does not get enough fuel. */
        fun turbineDeficitBadges(node: CoreModelNode, store: CoreModelProps.Store): List<Badge> {
            if (!CompatGregtechTurbines.isTurbine(node) || !CompatGregtechTurbines.hasTurbineFlowDeficit(node, CoreStorage.getInstance().pageManager.activeGraph)) return listOf()
            return warning(text("gui.gtcalcboard.node_badge.turbine_deficit"), "§c⚠ " + text("gui.gtcalcboard.turbine_deficit_title"), "§7" + text("gui.gtcalcboard.turbine_deficit_desc"), "§c❌ " + text("gui.gtcalcboard.node_warning.inactive"))
        }

        /** A multiblock that needs an energy hatch but has none. */
        fun missingEnergyHatchBadges(node: CoreModelNode, store: CoreModelProps.Store): List<Badge> {
            if (!CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node) || CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node)) return listOf()
            return warning("⚡ ⚠ " + text("gui.gtcalcboard.node_badge.energy_hatch_missing"), "§c⚠ " + text("gui.gtcalcboard.node_warning.inactive"), "§c❌ " + text("gui.gtcalcboard.node_warning.energy_hatch_missing"))
        }

        /** Heating coil temperature against the recipe's required temperature. */
        fun coilBadges(node: CoreModelNode, store: CoreModelProps.Store): List<Badge> {
            if (CompatStarTech.HellForge.isHellForge(node)) return listOf()
            val reqTemp = store.get(Properties.EBF_TEMPERATURE).takeIf { it > 0 } ?: node.recipeTemperature
            val isCoilMb = node.isMultiblock && (node.machineIcon?.let { CoreCatalogMultiblocks.isCoilMultiblock(it) } ?: node.multiblockWorkstation?.let { CoreCatalogMultiblocks.isCoilMultiblock(it) } ?: CoreCatalogMultiblocks.isCoilRecipeCategory(node.recipeCategoryId))
            val instTemp = CompatGregtechHardware.Coils.getInstalledCoilTemperature(node)
            if (reqTemp <= 0) return if (instTemp <= 0 || !isCoilMb) listOf() else listOf(badge(fmt("♨ %,dK", instTemp), 0xFFFFAA00, 0xEE3D2E1E, listOf(line("§6♨ ", "gui.gtcalcboard.coil_installed_title"), line("§7", "gui.gtcalcboard.badge.installed_coil", fmt("§e%,d", instTemp)))))
            if (instTemp >= reqTemp) return listOf(badge(fmt("♨ %,dK", instTemp), 0xFFFFAA00, 0xEE3D2E1E, listOf(line("§6♨ ", "gui.gtcalcboard.coil_valid_title"), line("§7", "gui.gtcalcboard.badge.installed_coil", fmt("§a%,d", instTemp)), line("§7", "gui.gtcalcboard.badge.required_temp", fmt("§f%,d", reqTemp)), line("§a✔ ", "gui.gtcalcboard.coil_met"))))
            return listOf(badge(fmt("♨ ⚠ %,dK", instTemp), 0xFFFF5555, 0xEE3D1E1E, listOf(line("§c⚠ ", "gui.gtcalcboard.coil_missing_title"), line("§7", "gui.gtcalcboard.badge.required_temp", fmt("§c%,d", reqTemp)), line("§7", "gui.gtcalcboard.badge.installed_coil", fmt("§e%,d", instTemp)), line("§c❌ ", "gui.gtcalcboard.coil_missing_desc", reqTemp)), Toggle.ON))
        }

        /** Oxygen, oxidizer and coolant boosts on combustion engines. */
        fun combustionBoostBadges(node: CoreModelNode, store: CoreModelProps.Store): List<Badge> {
            if (!CompatGregtechCombustion.isCombustionEngine(node)) return listOf()
            val badges = ArrayList<Badge>()
            if (CompatGregtechCombustion.isOxygenBoosted(node)) { badges.add(boostBadge("💨 Boost (3.0x)", "oxygen_boost")) }
            else if (CompatGregtechCombustion.isLiquidOxygenBoosted(node)) { badges.add(boostBadge("💨 Boost (4.0x)", "liquid_oxygen_boost")) }
            if (CompatGregtechCombustion.isOxidizerBoosted(node)) {
                val oxName = CompatGregtechCombustion.getOxidizerDisplayName(store.get(Properties.COMBUSTION_OXIDIZER_TYPE))
                badges.add(badge("💨 $oxName", 0xFF55FFAA, 0xEE1E3D2D, listOf(line("§b💨 ", "gui.gtcalcboard.tooltip.oxidizer_boost"), line("§7", "gui.gtcalcboard.badge.oxidizer_label", "§f$oxName"), line("§a✔ ", "gui.gtcalcboard.badge.oxidizer_boost_active"))))
            }
            if (CompatGregtechCombustion.isCoolantBoosted(node)) {
                val clName = store.get(Properties.COMBUSTION_COOLANT_TYPE).label
                badges.add(badge("❄ $clName", 0xFF58D3FF, 0xEE1E2E3D, listOf(line("§b❄ ", "gui.gtcalcboard.tooltip.coolant_boost"), line("§7", "gui.gtcalcboard.badge.coolant_label", "§f$clName"))))
            }
            return badges
        }

        fun boostBadge(text: String, boost: String) = badge(text, 0xFF55FFAA, 0xEE1E3D2D, listOf(line("§b💨 ", "gui.gtcalcboard.addon.$boost"), line("§7", "gui.gtcalcboard.addon.$boost.desc"), line("§a✔ ", "gui.gtcalcboard.node_badge.$boost")))

        /** Hell Forge crucible heat; clicking the badge cycles the heating fluid. */
        fun hellForgeBadges(node: CoreModelNode): List<Badge> {
            if (!CompatStarTech.HellForge.isHellForge(node)) return listOf()
            CompatStarTech.HellForge.purgeLegacyCoilAddons(node)
            val reqTemp = CompatStarTech.HellForge.getRequiredTemperature(node)
            val curTemp = CompatStarTech.HellForge.getOperatingTemperature(node)
            val cycleAction = Runnable { CompatStarTech.HellForge.cycleTemperature(node, 1) }
            val fluidLine = line("§7", "gui.gtcalcboard.badge.hellforge_fluid", "§e" + CompatStarTech.HellForge.getSelectedFluid(node).displayName, fmt("%,d", curTemp))
            val cycleLine = line("§8", "gui.gtcalcboard.hellforge.click_to_cycle_fluid")
            if (reqTemp > 0 && curTemp < reqTemp) return listOf(badge(fmt("🔥 ⚠ %,dMK", curTemp), 0xFFFF5555, 0xEE3D1E1E, listOf(line("§c⚠ ", "gui.gtcalcboard.hellforge.temp_deficit_title"), line("§7", "gui.gtcalcboard.badge.hellforge_required_temp", fmt("§c%,d", reqTemp)), fluidLine, line("§c❌ ", "gui.gtcalcboard.node_warning.hellforge_temp_deficit", curTemp, reqTemp), cycleLine), Toggle.ON, cycleAction))
            val tooltip = mutableListOf(line("§6🔥 ", "gui.gtcalcboard.hellforge.crucible_heat"), fluidLine)
            if (reqTemp > 0) {
                tooltip.add(line("§7", "gui.gtcalcboard.badge.hellforge_required_temp", fmt("§f%,d", reqTemp)))
                tooltip.add(line("§a⚡ ", "gui.gtcalcboard.hellforge.infernal_parallel_tooltip", CompatStarTech.HellForge.computeInfernalParallel(node), CompatStarTech.HellForge.computeExcessTiers(reqTemp, curTemp)))
            }
            tooltip.add(cycleLine)
            return listOf(badge(fmt("🔥 %,dMK", curTemp), 0xFFFF8833, 0xEE3D2418, tooltip, Toggle.OFF, cycleAction))
        }
    }

    /** Recipe data extractors for GTCEu recipes; by default they match the gtceu namespace or a GTRecipe object. */
    abstract class GtExtractor : CoreModelProps.Extractor {
        override val modId = "gtceu"
        override fun matches(backingRecipe: Any?, categoryId: ResourceLocation?) = categoryId?.namespace == "gtceu" || (backingRecipe != null && backingRecipe.javaClass.name.contains("GTRecipe"))
    }

    /** Programmed Circuit number. */
    class CircuitExtractor : GtExtractor() {
        override fun matches(backingRecipe: Any?, categoryId: ResourceLocation?) = categoryId?.namespace == "gtceu" || (backingRecipe != null && CompatGregtechRecipes.Handler.isGTRecipe(backingRecipe))
        override fun extract(backingRecipe: Any?, recipeDataTag: CompoundTag?, categoryId: ResourceLocation?, store: CoreModelProps.Store) { CompatGregtechRecipes.Details.extractCircuitNumber(backingRecipe).takeIf { it >= 0 }?.let { store.set(CoreModelProps.CIRCUIT_NUMBER, it) } }
    }

    /** Cleanroom type the recipe needs. */
    class CleanroomExtractor : GtExtractor() {
        override fun extract(backingRecipe: Any?, recipeDataTag: CompoundTag?, categoryId: ResourceLocation?, store: CoreModelProps.Store) { recipeDataTag?.getString("cleanroom")?.takeIf { it.isNotEmpty() }?.let { store.setById("cleanroom_type", it) } }
    }

    /** Electric Blast Furnace temperature. */
    class EbfExtractor : GtExtractor() {
        override fun extract(backingRecipe: Any?, recipeDataTag: CompoundTag?, categoryId: ResourceLocation?, store: CoreModelProps.Store) {
            if (recipeDataTag == null) return
            val temp = listOf("ebf_temp", "temp", "temperature").firstOrNull { recipeDataTag.contains(it) }?.let { recipeDataTag.getInt(it) } ?: 0
            if (temp > 0) store.setById("ebf_temperature", temp)
        }
    }

    /** Fusion start energy and reflector tier: recipe data, else conditions, else category name. */
    class FusionEnergyExtractor : GtExtractor() {
        override fun matches(backingRecipe: Any?, categoryId: ResourceLocation?): Boolean {
            if (categoryId != null && (lower(categoryId.namespace) in setOf("gtceu", "start_core", "gtceu_start", "star_technology", "start") || has(lower(categoryId.path), "fusion", "reflector"))) return true
            return backingRecipe != null && backingRecipe.javaClass.name.contains("GTRecipe")
        }

        override fun extract(backingRecipe: Any?, recipeDataTag: CompoundTag?, categoryId: ResourceLocation?, store: CoreModelProps.Store) {
            var euToStart = 0L
            var minReflectorTier = 0
            if (recipeDataTag != null) {
                recipeDataTag.allKeys.firstOrNull { lower(it).let { k -> k.contains("start") && has(k, "eu", "energy") } }?.let { euToStart = recipeDataTag.getLong(it) }
                recipeDataTag.allKeys.firstOrNull { lower(it).contains("reflector") }?.let { minReflectorTier = recipeDataTag.getInt(it) }
            }
            for (c in (CoreUtil.Reflect.call(backingRecipe, "conditions") as? List<*>).orEmpty()) {
                if (c == null || !has(c.javaClass.name, "Fusion", "Reflector")) continue
                if (euToStart <= 0) euToStart = readNumericMember(c, "getEuToStart", "euToStart")
                if (minReflectorTier <= 0) {
                    val tier = readNumericMember(c, "getReflectorTier", "reflectorTier").takeIf { it > 0 } ?: readNumericMember(c, "getMinReflectorTier", "minReflectorTier")
                    if (tier > 0) minReflectorTier = tier.toInt()
                }
            }
            if (minReflectorTier <= 0 && categoryId != null) {
                val path = lower(categoryId.path)
                if (path.contains("reflector")) minReflectorTier = if (path.contains("iii") || path.endsWith("_3")) 3 else if (path.contains("ii") || path.endsWith("_2")) 2 else if (path.contains("iv") || path.endsWith("_4")) 4 else 1
            }
            if (euToStart > 0) store.setById("fusion_start_eu", euToStart)
            if (minReflectorTier > 0) store.setById("required_reflector_tier", minReflectorTier)
        }

        fun readNumericMember(target: Any, methodName: String, fieldName: String) = (CoreUtil.Reflect.call(target, methodName) as? Number ?: CoreUtil.Reflect.get(target, fieldName) as? Number)?.toLong() ?: 0L
    }
}

object CompatGregtechReflection {
    const val GT = "com.gregtechceu.gtceu."
    const val BASE_PRODUCTION_KEY = "gtceu.universal.tooltip.base_production_eut"
    const val TURBINE_EFFICIENCY_KEY = "gtceu.multiblock.turbine.efficiency_tooltip"
    val MULTIBLOCK_DEF_CLASS = Reflect.cls(GT + "api.machine.MultiblockMachineDefinition")
    /** The class isGenerator and the generator field are read on: the multiblock definition, else any machine definition. */
    val GENERATOR_DEF_CLASS = Reflect.cls(GT + "api.machine.MultiblockMachineDefinition", GT + "api.machine.MachineDefinition")
    val MULTIBLOCK_MACHINE_CLASSES = classes(GT + "api.machine.feature.multiblock.IMultiController", GT + "api.machine.multiblock.WorkableElectricMultiblockMachine", GT + "api.machine.multiblock.WorkableMultiblockMachine", GT + "api.machine.multiblock.MultiblockControllerMachine", GT + "api.machine.feature.multiblock.IMultiMachine", GT + "api.machine.MultiblockMachine", GT + "api.machine.multiblock.MultiblockMachine", GT + "api.machine.IMultiblockMachine")
    val STEAM_MACHINE_CLASSES = classes(GT + "common.machine.multiblock.steam.SteamParallelMultiblockMachine", GT + "api.machine.steam.SteamWorkableTieredMachine", GT + "api.machine.steam.SteamProgressMachine", GT + "api.machine.steam.SteamMinerMachine", GT + "api.machine.steam.SteamBoilerMachine")
    val COIL_WORKABLE_CLASS = Reflect.cls(GT + "api.machine.multiblock.CoilWorkableElectricMultiblockMachine", GT + "common.machine.multiblock.electric.CoilWorkableElectricMultiblockMachine")
    val LARGE_TURBINE_CLASS = Reflect.cls(GT + "common.machine.multiblock.generator.LargeTurbineMachine")
    val I_TURBINE_CLASS = Reflect.cls(GT + "api.machine.feature.multiblock.ITurbineMachine")
    val LARGE_COMBUSTION_ENGINE_CLASS = Reflect.cls(GT + "common.machine.multiblock.generator.LargeCombustionEngineMachine")
    val MUFFLER_PART_CLASS = Reflect.cls(GT + "common.machine.multiblock.part.MufflerPartMachine", GT + "common.machine.multiblock.part.MufflerHatchPartMachine")
    val MAINTENANCE_HATCH_CLASS = Reflect.cls(GT + "common.machine.multiblock.part.MaintenanceHatchPartMachine")
    val CONFIGURABLE_MAINT_HATCH_CLASS = Reflect.cls(GT + "common.machine.multiblock.part.ConfigurableMaintenanceHatchPartMachine")
    val GT_REGISTRIES = Reflect.cls(GT + "api.registry.GTRegistries")
    /** GTRecipeModifiers' constants by object, named after their field. */
    val RECIPE_MODIFIER_NAMES = IdentityHashMap<Any, String>()
    init { Reflect.cls(GT + "common.data.GTRecipeModifiers")?.let { modifiers -> for (f in modifiers.fields) Reflect.getStatic(modifiers, f.name)?.let { RECIPE_MODIFIER_NAMES[it] = f.name.uppercase() } } }
    /** get(ResourceLocation), else get(Object). By hand: Reflect.call picks by argument count only. */
    var registryGet: Method? = null
    fun classes(vararg names: String) = names.mapNotNull { Reflect.cls(it) }
    fun registry() = Reflect.getStatic(GT_REGISTRIES, "MACHINES")
    fun getMachinesRegistryIterable() = Reflect.call(registry(), "values") as? Iterable<*>

    fun getMachineDefinition(id: ResourceLocation?): Any? {
        val registry = registry()
        if (id == null || registry == null) return null
        if (registryGet == null) registryGet = arrayOf(ResourceLocation::class.java, Any::class.java).firstNotNullOfOrNull { try { registry.javaClass.getMethod("get", it) } catch (ignored: NoSuchMethodException) { null } }
        return try { registryGet?.invoke(registry, id) } catch (e: Throwable) { null }
    }

    fun getMachineId(def: Any?) = Reflect.call(def, "getId") as? ResourceLocation
    fun getMachineClass(def: Any?) = Reflect.call(def, "getMachineClass") as? Class<*>

    fun getMachineTier(def: Any?): Voltage? = when (val v = Reflect.call(def, "getTier")) {
        is Number -> v.toInt().let { if (it > 0 && it < Voltage.entries.size) Voltage.entries[it] else null }
        is Enum<*> -> try { Voltage.valueOf(v.name).takeIf { it != Voltage.ULV } } catch (ignored: IllegalArgumentException) { null }
        else -> null
    }

    data class TurbineSpecs(val tier: Voltage, val baseEnergy: Double)

    /** Large turbine tier and EU/t: tooltips, machine tier, catalog, then name. */
    fun deductTurbineSpecs(def: Any?): TurbineSpecs {
        if (def == null) return TurbineSpecs(Voltage.HV, 1024.0)
        var tier: Voltage? = null
        var base = 0.0
        for (line in tooltipLines(Reflect.call(def, "getPaginatedTooltips") ?: Reflect.get(def, "paginatedTooltips"))) {
            val production = tooltipArgs(line, BASE_PRODUCTION_KEY)?.firstOrNull() as? Number
            if (base <= 0.0 && production != null && production.toDouble() > 0.0) base = production.toDouble()
            val args = tooltipArgs(line, TURBINE_EFFICIENCY_KEY)
            if (tier == null && !args.isNullOrEmpty()) tier = Voltage.fromName((args[0] as? Component)?.string ?: args[0].toString())
        }
        if (tier == null && base > 0.0) tier = Voltage.getTierForVoltage(Math.round(base / 2.0))
        if (tier == null) tier = getMachineTier(def)
        val id = getMachineId(def)
        for (rl in listOfNotNull(id) + getRecipeTypes(def).mapNotNull { CoreCatalogMultiblocks.extractRecipeTypeId(it) }) {
            if (tier == null) tier = CoreCatalogMultiblocks.getTurbineBaseTier(rl)
            if (base <= 0.0) CoreCatalogMultiblocks.getTurbineBaseProduction(rl)?.takeIf { it > 0.0 }?.let { base = it }
        }
        val found = tier ?: lower(id?.path ?: "").let { path -> if (has(path, "gas_turbine", "gas_large", "large_gas")) Voltage.EV else if (path.contains("plasma")) Voltage.IV else Voltage.HV }
        return TurbineSpecs(found, if (base <= 0.0) (found.voltage * 2L).toDouble() else base)
    }

    /** The tooltip lines of all pages of a paginated tooltip (a list of pages, each a list of components). */
    fun tooltipLines(raw: Any?): List<Any?> = (raw as? List<*>)?.flatMap { it as? List<*> ?: emptyList() } ?: emptyList()
    fun tooltipArgs(line: Any?, key: String): Array<out Any?>? = ((line as? Component)?.contents as? TranslatableContents)?.takeIf { key == it.key }?.args
    fun isGenerator(def: Any?) = Reflect.`is`(GENERATOR_DEF_CLASS, def) && (Reflect.call(def, "isGenerator") as? Boolean ?: (Reflect.get(def, "generator") == true))
    fun isCombustionMachineClass(mCls: Class<*>?) = isSub(LARGE_COMBUSTION_ENGINE_CLASS, mCls)

    fun hasTurbineSignature(def: Any?): Boolean {
        if (!isGenerator(def)) return false
        val id = getMachineId(def)
        if (id != null && (CompatGregtechCombustion.isCombustionEngine(id) || CompatGregtechCombustion.isSingleblockCombustionGenerator(id))) return false
        val mCls = getMachineClass(def)
        if (isCombustionMachineClass(mCls)) return false
        if (isLargeTurbineClass(mCls) || isITurbineClass(mCls)) return true
        if (tooltipLines(Reflect.get(def, "paginatedTooltips")).any { tooltipArgs(it, TURBINE_EFFICIENCY_KEY) != null }) return true
        if (getRecipeModifierName(def)?.uppercase()?.contains("TURBINE") == true) return true
        return id != null && CoreCatalogMultiblocks.getAllTurbineControllers().contains(id)
    }

    fun isSteamMachine(def: Any?): Boolean {
        if (def == null) return false
        val mCls = getMachineClass(def)
        return STEAM_MACHINE_CLASSES.any { isSub(it, mCls) || it.isInstance(def) } || getRecipeModifiers(def).any { getRecipeModifierName(it)?.contains("STEAM") == true }
    }

    fun getRecipeTypes(def: Any?): List<Any?> = (Reflect.call(def, "getRecipeTypes") as? Array<*>)?.toList()?.takeIf { it.isNotEmpty() } ?: listOfNotNull(Reflect.call(def, "getRecipeType"))
    fun isMultiblockDefinition(def: Any?) = Reflect.`is`(MULTIBLOCK_DEF_CLASS, def) || Reflect.call(def, "isMultiblock") == true
    fun getRecipeModifiers(def: Any?): List<Any> = ArrayList<Any>().also { flattenRecipeModifiers(Reflect.call(def, "getRecipeModifier") ?: Reflect.call(def, "getRecipeModifiers") ?: Reflect.get(def, "recipeModifier"), it) }

    /** Unpacks arrays, lists and combined modifiers (a `modifiers` method or field) into single modifiers. */
    fun flattenRecipeModifiers(modifier: Any?, collector: MutableList<Any>) {
        val m = (if (modifier is Array<*>) modifier.asList() else modifier) ?: return
        if (m is Iterable<*>) {
            for (each in m) flattenRecipeModifiers(each, collector)
            return
        }
        val inner = Reflect.call(m, "modifiers")?.takeIf { it !== m } ?: Reflect.get(m, "modifiers")
        if (inner != null && inner !== m) { flattenRecipeModifiers(inner, collector) }
        else { collector.add(m) }
    }

    fun getRecipeModifierName(modifier: Any?): String? {
        if (modifier == null) return null
        RECIPE_MODIFIER_NAMES[modifier]?.let { return it }
        CompatStarTech.Reflection.getRecipeModifierName(modifier)?.let { return it }
        (Reflect.call(modifier, "getId") ?: Reflect.get(modifier, "id"))?.let { return it.toString().uppercase() }
        val delegate = Reflect.get(modifier, "delegate")
        return if (delegate != null && delegate !== modifier) getRecipeModifierName(delegate) else null
    }

    fun isMultiblockClass(cls: Class<*>?) = MULTIBLOCK_MACHINE_CLASSES.any { isSub(it, cls) }
    fun isCoilWorkableClass(cls: Class<*>?) = isSub(COIL_WORKABLE_CLASS, cls)
    fun isLargeTurbineClass(cls: Class<*>?) = isSub(LARGE_TURBINE_CLASS, cls)
    fun isITurbineClass(cls: Class<*>?) = isSub(I_TURBINE_CLASS, cls)
    fun isMufflerMachineClass(cls: Class<*>?) = isSub(MUFFLER_PART_CLASS, cls)
    fun isMaintenanceMachineClass(cls: Class<*>?) = isSub(MAINTENANCE_HATCH_CLASS, cls)
    fun isConfigurableMaintenanceMachineClass(cls: Class<*>?) = isSub(CONFIGURABLE_MAINT_HATCH_CLASS, cls)
    fun getDefaultParallel(def: Any?) = arrayOf("getParallelAmount", "getSteamParallel", "getBaseParallel", "getParallels", "getParallelCount", "getDefaultParallel").firstNotNullOfOrNull { (Reflect.call(def, it) as? Number)?.toInt()?.takeIf { n -> n > 1 } } ?: 1
    fun getSteamDrainRate(def: Any?) = arrayOf("getSteamDrainRate", "getSteamDrain", "getSteamConsumption", "getSteamPerTick", "getSteamRate", "getBaseSteamRate", "getConversionRate").firstNotNullOfOrNull { (Reflect.call(def, it) as? Number)?.toDouble()?.takeIf { n -> n > 0 } } ?: 64.0
    fun getBlockMachineDefinition(block: Block?) = Reflect.call(block, "getDefinition")
    fun isSub(base: Class<*>?, cls: Class<*>?) = base != null && cls != null && base.isAssignableFrom(cls)
}
