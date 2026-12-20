package com.gtceu.calcboard.compat
import com.gtceu.calcboard.compat.CompatGregtechAddons.Hatch.HatchType
import com.gtceu.calcboard.compat.CompatGregtechHardware.CoilModifiers.CoilMachineKind
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreCatalogParts.StructureDef
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.readEnum
import com.gtceu.calcboard.core.CoreUtil.text
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraftforge.registries.ForgeRegistries
object CompatGregtechAddons {
    fun toggle(on: Boolean) = if (on) Toggle.ON else Toggle.OFF

    /** Copies the fields every GTCEu addon copy() shares; the multipliers only for the addons that keep them. */
    fun <T : CoreCatalogAddon> copyCommon(from: CoreCatalogAddon, cp: T, multipliers: Toggle): T {
        cp.modId = from.getModId()
        if (multipliers == Toggle.ON) {
            cp.setDurationMultiplier(from.durationMultiplier)
            cp.setEutMultiplier(from.eutMultiplier)
            cp.setParallelMultiplier(from.parallelMultiplier)
        }
        cp.discoverySource = from.discoverySource
        cp.setItemStackSample(from.getItemStackSample())
        return cp
    }

    /** GTCEu heating coil. */
    class Coil(id: String, name: String?, description: String?, itemIcon: ResourceLocation?) : CoreCatalogAddon(id, name, Category.COIL, description, itemIcon) {
        init { modId = "gtceu" }

        constructor(id: String, name: String?, description: String?, itemIcon: ResourceLocation?, stats: CompatGregtechHardware.Coils.CoilStats?) : this(id, name, description, itemIcon) {
            if (stats != null) {
                coilTemperature = stats.temperature
                pyrolyseSpeedPercent = stats.pyrolyseSpeedPercent
                crackingEnergyPercent = stats.crackingEnergyPercent
                chemicalSpeedPercent = stats.chemicalSpeedPercent
                chemicalEnergyPercent = stats.chemicalEnergyPercent
                smelterParallel = stats.smelterParallel
            }
        }

        override fun copy(): CoreCatalogAddon = copyCommon(this, Coil(id, getName(), getDescription(), itemIcon), Toggle.ON).also {
            it.coilTemperature = coilTemperature
            it.pyrolyseSpeedPercent = pyrolyseSpeedPercent
            it.crackingEnergyPercent = crackingEnergyPercent
            it.chemicalSpeedPercent = chemicalSpeedPercent
            it.chemicalEnergyPercent = chemicalEnergyPercent
            it.smelterParallel = smelterParallel
        }
    }

    /** GTCEu energy input hatch, laser target hatch, substation hatch or dynamo hatch. */
    class EnergyHatch(id: String, name: String?, description: String?, itemIcon: ResourceLocation?) : CoreCatalogAddon(id, name, Category.ENERGY_HATCH, description, itemIcon) {
        /** Energy in, or out of a generator (dynamo and laser source hatches). */
        enum class Direction { INPUT, OUTPUT }
        /** A laser hatch that also takes a substation's amps counts as a laser. */
        enum class Kind { NORMAL, SUBSTATION, LASER }
        @JvmField var tier = Voltage.LV
        @JvmField var amperage = 1
        @JvmField var kind = Kind.NORMAL
        var direction = Direction.INPUT
        init { modId = "gtceu" }

        @JvmOverloads constructor(id: String, name: String?, description: String?, itemIcon: ResourceLocation?, tier: Voltage?, amperage: Int, kind: Kind = Kind.NORMAL, direction: Direction = Direction.INPUT) : this(id, name, description, itemIcon) {
            this.tier = tier ?: Voltage.LV
            this.amperage = maxOf(1, amperage)
            this.kind = kind
            this.direction = direction
        }

        override fun copy(): CoreCatalogAddon = copyCommon(this, EnergyHatch(id, getName(), getDescription(), itemIcon, tier, amperage, kind, direction), Toggle.OFF)

        /** Saved as the true / false flags boards always had. */
        override fun serializeNBT(): CompoundTag = super.serializeNBT().apply {
            putString("Tier", tier.name)
            putInt("Amperage", amperage)
            putBoolean("IsLaser", kind == Kind.LASER)
            putBoolean("IsSubstation", kind == Kind.SUBSTATION)
            putBoolean("IsDynamo", direction == Direction.OUTPUT)
        }

        override fun deserializeAdditionalNBT(tag: CompoundTag) {
            super.deserializeAdditionalNBT(tag)
            tier = readEnum(tag, "Tier", Voltage::class.java, Voltage.LV)
            if (tag.contains("Amperage")) amperage = tag.getInt("Amperage")
            kind = if (tag.getBoolean("IsLaser")) Kind.LASER else if (tag.getBoolean("IsSubstation")) Kind.SUBSTATION else Kind.NORMAL
            direction = if (tag.getBoolean("IsDynamo")) Direction.OUTPUT else Direction.INPUT
        }
    }

    /** GTCEu input/output hatches and buses, multi-fluid hatches, ME dual hatches and AE2 pattern providers. */
    class Hatch(id: String, name: String?, description: String?, itemIcon: ResourceLocation?) : CoreCatalogAddon(id, name, Category.HATCH_BUS, description, itemIcon) {
        enum class HatchType(@JvmField val id: String, @JvmField val isFluid: Toggle) {
            ITEM_INPUT("item_input", Toggle.OFF), ITEM_OUTPUT("item_output", Toggle.OFF), FLUID_INPUT("fluid_input", Toggle.ON), FLUID_OUTPUT("fluid_output", Toggle.ON), DUAL_INPUT("dual_input", Toggle.ON), DUAL_OUTPUT("dual_output", Toggle.ON), ME_PATTERN_PROVIDER("me_pattern_provider", Toggle.ON), GENERIC_HATCH("generic_hatch", Toggle.OFF);

            companion object {
                fun fromString(str: String) = entries.firstOrNull { it.name.equals(str, ignoreCase = true) || it.id.equals(str, ignoreCase = true) } ?: GENERIC_HATCH
            }
        }

        @JvmField var hatchType = HatchType.GENERIC_HATCH
        @JvmField var tier = Voltage.LV
        var slotCapacity = 1
        var tankCapacityMB = 16000L
        var isME = Toggle.OFF
        val abilities = LinkedHashSet<String>()
        init { modId = "gtceu" }

        constructor(id: String, name: String?, description: String?, itemIcon: ResourceLocation?, hatchType: HatchType?, tier: Voltage?, slotCapacity: Int, tankCapacityMB: Long, isME: Toggle) : this(id, name, description, itemIcon) {
            this.hatchType = hatchType ?: HatchType.GENERIC_HATCH
            this.tier = tier ?: Voltage.LV
            this.slotCapacity = maxOf(1, slotCapacity)
            this.tankCapacityMB = maxOf(0L, tankCapacityMB)
            this.isME = isME
        }

        fun setAbilities(newAbilities: Collection<String>?) {
            abilities.clear()
            newAbilities?.forEach { addAbility(it) }
        }

        fun addAbility(ability: String?) { if (ability != null && !ability.isBlank()) abilities.add(ability.trim().uppercase()) }
        override fun copy(): CoreCatalogAddon = copyCommon(this, Hatch(id, getName(), getDescription(), itemIcon, hatchType, tier, slotCapacity, tankCapacityMB, isME), Toggle.OFF).also { it.setAbilities(abilities) }

        override fun serializeNBT(): CompoundTag = super.serializeNBT().apply {
            putString("HatchType", hatchType.name)
            putString("Tier", tier.name)
            putInt("SlotCapacity", slotCapacity)
            putLong("TankCapacityMB", tankCapacityMB)
            putBoolean("IsME", isME == Toggle.ON)
            if (!abilities.isEmpty()) putString("Abilities", abilities.joinToString(";"))
        }

        override fun deserializeAdditionalNBT(tag: CompoundTag) {
            super.deserializeAdditionalNBT(tag)
            hatchType = HatchType.fromString(tag.getString("HatchType"))
            tier = readEnum(tag, "Tier", Voltage::class.java, tier)
            slotCapacity = maxOf(1, tag.getInt("SlotCapacity"))
            if (tag.contains("TankCapacityMB")) tankCapacityMB = maxOf(0L, tag.getLong("TankCapacityMB"))
            isME = toggle(tag.getBoolean("IsME"))
            for (a in tag.getString("Abilities").split(";")) addAbility(a)
            // Older boards saved GregTech's bus and hatch sizes from a wrong table.
            if (isME == Toggle.ON || !id.startsWith("gtceu:") || id.contains("steam")) return
            if (hatchType == HatchType.ITEM_INPUT || hatchType == HatchType.ITEM_OUTPUT) { slotCapacity = CompatGregtechHatches.Hatches.getBusSlotCount(tier) }
            else if (hatchType == HatchType.FLUID_INPUT || hatchType == HatchType.FLUID_OUTPUT) { tankCapacityMB = CompatGregtechHatches.Hatches.tankPerSlotMB(tier, slotCapacity) * slotCapacity }
        }
    }

    /** GTCEu parallel control hatch. */
    class ParallelHatch(id: String, name: String?, description: String?, itemIcon: ResourceLocation?) : CoreCatalogAddon(id, name, Category.PARALLEL, description, itemIcon) {
        var isAbsolute = Toggle.OFF
        init { modId = "gtceu" }

        constructor(id: String, name: String?, description: String?, itemIcon: ResourceLocation?, parallel: Int, isAbsolute: Toggle) : this(id, name, description, itemIcon) {
            this.isAbsolute = isAbsolute
            setParallelMultiplier(parallel)
            powerConstant = isAbsolute
        }

        override fun copy(): CoreCatalogAddon = copyCommon(this, ParallelHatch(id, getName(), getDescription(), itemIcon, parallelMultiplier, isAbsolute), Toggle.ON)
        override fun serializeNBT(): CompoundTag = super.serializeNBT().apply { putBoolean("isAbsolute", isAbsolute == Toggle.ON) }

        override fun deserializeAdditionalNBT(tag: CompoundTag) {
            super.deserializeAdditionalNBT(tag)
            if (tag.contains("isAbsolute")) {
                isAbsolute = toggle(tag.getBoolean("isAbsolute"))
                powerConstant = isAbsolute
            }
        }
    }

    /** GTCEu and Star Technology fusion reflector. The tier lives in the base class. */
    class Reflector(id: String, name: String?, description: String?, itemIcon: ResourceLocation?) : CoreCatalogAddon(id, name, Category.REFLECTOR, description, itemIcon) {
        init {
            modId = "gtceu"
            reflectorTier = 1
        }

        constructor(id: String, name: String?, description: String?, itemIcon: ResourceLocation?, reflectorTier: Int) : this(id, name, description, itemIcon) { this.reflectorTier = reflectorTier }
        override fun copy(): CoreCatalogAddon = copyCommon(this, Reflector(id, getName(), getDescription(), itemIcon, reflectorTier), Toggle.ON)
        /** Always written, even 0, unlike the base class. */
        override fun serializeNBT(): CompoundTag = super.serializeNBT().apply { putInt("reflectorTier", reflectorTier) }
    }

    /** GTCEu turbine rotor. Efficiency, power and max EU/t live in the base class. */
    class Rotor(id: String, name: String?, description: String?, itemIcon: ResourceLocation?) : CoreCatalogAddon(id, name, Category.ROTOR, description, itemIcon) {
        init { modId = "gtceu" }

        constructor(id: String, name: String?, description: String?, itemIcon: ResourceLocation?, efficiency: Int, power: Int, maxEUt: Double) : this(id, name, description, itemIcon) {
            rotorEfficiency = efficiency
            rotorPower = power
            rotorMaxEUt = maxEUt
            setDurationMultiplier(efficiency / 100.0)
        }

        override fun copy(): CoreCatalogAddon = copyCommon(this, Rotor(id, getName(), getDescription(), itemIcon, rotorEfficiency, rotorPower, rotorMaxEUt), Toggle.ON)

        /** Always written, even 0, unlike the base class. */
        override fun serializeNBT(): CompoundTag = super.serializeNBT().apply {
            putInt("rotorEfficiency", rotorEfficiency)
            putInt("rotorPower", rotorPower)
            putDouble("rotorMaxEUt", rotorMaxEUt)
        }

        /** Builds the GTCEu rotor item with its GT.PartStats material tag when the sample has none. */
        override fun getItemStackSample(): ItemStack? {
            val sample = super.getItemStackSample()
            if (sample != null && !sample.isEmpty && sample.tag?.contains("GT.PartStats") == true) return sample
            val matName = id.removePrefix("gtceu:rotor_")
            if (blank(matName)) return sample
            val stack = ItemStack(item(id("gtceu:turbine_rotor")) ?: return sample)
            val tag = stack.orCreateTag
            tag.put("GT.PartStats", CompoundTag().apply { putString("Material", if (matName.contains(":")) matName else "gtceu:$matName") })
            stack.tag = tag
            setItemStackSample(stack)
            return stack
        }
    }

    /** Finds GTCEu coils, rotors, parallel hatches, energy hatches, maintenance hatches, reflectors and multiblock traits. */
    object Crawler {
        val RECIPE_OUTPUT_PARSERS: List<(ItemStack, ResourceLocation) -> CoreCatalogAddon?> = listOf(CompatGregtechTurbines.Rotors::parseTurbineRotor, CompatGregtechHardware.Coils::parseCoilBlock, CompatGregtechHardware.Parallel::parseParallelHatch, CompatGregtechHatches.EnergyHatches::parseEnergyHatch, CompatGregtechHardware.Reflectors::parseReflectorItem)
        val REGISTRY_PARSERS: List<(ItemStack, ResourceLocation) -> CoreCatalogAddon?> = listOf(CompatGregtechHardware.Coils::parseCoilBlock, CompatGregtechHardware.Parallel::parseParallelHatch, CompatGregtechHatches.EnergyHatches::parseEnergyHatch, CompatGregtechTurbines.Rotors::parseTurbineRotor, CompatGregtechHardware.Reflectors::parseReflectorItem)

        fun addNew(collector: MutableList<CoreCatalogAddon>, seenIds: MutableSet<String>, addon: CoreCatalogAddon?): Boolean {
            if (addon == null || !seenIds.add(addon.id)) return false
            collector.add(addon)
            return true
        }

        fun discoverAddons(collector: MutableList<CoreCatalogAddon>, recipeOutputStacks: List<ItemStack>?) {
            val seenIds = HashSet<String>()
            collector.mapTo(seenIds) { it.id }
            addBuiltinTraits(collector, seenIds)
            try {
                CompatGregtechTurbines.Rotors.discoverGTCEuRotors(collector)
                CompatGregtechHardware.Coils.discoverGTCEuCoils(collector)
                CompatGregtechHardware.Reflectors.discoverGTCEuReflectors(collector)
                CompatGregtechHatches.EnergyHatches.discoverGTCEuEnergyHatches(collector)
                CompatGregtechHatches.Hatches.discoverGTCEuHatches(collector)
                CompatGregtechHardware.Parallel.discoverGTCEuParallelHatches(collector)
                collector.mapTo(seenIds) { it.id }
            } catch (ignored: Throwable) {}
            val nbtItemSamples = HashMap<Item, ItemStack>()
            val activeRecipeItems = HashSet<Item>()
            if (recipeOutputStacks != null) {
                for (s in recipeOutputStacks) {
                    if (blank(s)) continue
                    val id = keyOf(s.item) ?: continue
                    for (parser in RECIPE_OUTPUT_PARSERS) addNew(collector, seenIds, parser(s, id))
                }
                for (s in recipeOutputStacks) {
                    if (blank(s)) continue
                    activeRecipeItems.add(s.item)
                    if (s.hasTag()) nbtItemSamples[s.item] = s
                }
            }
            if (ForgeRegistries.ITEMS == null) return
            for (item in ForgeRegistries.ITEMS) {
                val id = keyOf(item)
                if (id == null || (id.namespace != "gtceu" && id.namespace != "kubejs")) continue
                if (!has(id.path, "coil", "parallel", "hatch", "rotor", "reflector", "maintenance", "laser", "bus")) continue
                if (CoreCatalog.Crawler.isItemDisabledOrHidden(item, activeRecipeItems)) continue
                val stack = nbtItemSamples.getOrDefault(item, ItemStack(item))
                if (REGISTRY_PARSERS.none { addNew(collector, seenIds, it(stack, id)) } && isMaintenanceHatchItem(item, id)) { for (addon in parseMaintenanceHatches(stack, id)) addNew(collector, seenIds, addon) }
            }
        }

        fun containsAddonId(list: List<CoreCatalogAddon>, id: String) = list.any { it.id == id }

        fun addTrait(list: MutableList<CoreCatalogAddon>, seenIds: MutableSet<String>, path: String, category: Category, icon: ResourceLocation?, parallel: Int, duration: Double, eut: Double, powerConstant: Toggle, source: String) {
            val key = "gui.gtcalcboard.addon.$path"
            val addon = CoreCatalogAddon("gtceu:$path", key, category, "$key.desc", icon)
            addon.setParallelMultiplier(parallel)
            addon.setDurationMultiplier(duration)
            addon.setEutMultiplier(eut)
            addon.powerConstant = powerConstant
            addon.discoverySource = source
            addNew(list, seenIds, addon)
        }

        /** Multiblock traits and maintenance/muffler hatches that are always offered, with their GregTech multipliers. */
        fun addBuiltinTraits(list: MutableList<CoreCatalogAddon>, seenIds: MutableSet<String>) {
            val trait = Category.MULTIBLOCK_TRAIT
            val maint = Category.MAINTENANCE
            val startSpec = "GTCEu / StarT Multiblock Trait Specification"
            addTrait(list, seenIds, "throughput_boosting", trait, null, 4, 1.6, 0.95, Toggle.ON, "$startSpec (Throughput Boosting)")
            addTrait(list, seenIds, "batch_processing", trait, null, 1, 1.0, 1.0, Toggle.OFF, "GTCEu Multiblock Trait Specification")
            addTrait(list, seenIds, "bulk_processing_4_3", trait, null, 4, 3.25, 1.0, Toggle.ON, "$startSpec (Bulk 4:3.25)")
            addTrait(list, seenIds, "bulk_processing_8_6", trait, null, 8, 6.5, 1.0, Toggle.ON, "$startSpec (Bulk 8:6.5)")
            addTrait(list, seenIds, "bulk_processing", trait, null, 16, 13.0, 1.0, Toggle.ON, startSpec)
            addTrait(list, seenIds, "bulk_processing_32_26", trait, null, 32, 26.0, 1.0, Toggle.ON, "$startSpec (Bulk 32:26)")
            addTrait(list, seenIds, "bulk_processing_64_52", trait, null, 64, 52.0, 1.0, Toggle.ON, "$startSpec (Bulk 64:52)")
            addTrait(list, seenIds, "overpressure_autoclave", trait, id("gtceu:autoclave"), 8, 1.5, 1.25, Toggle.OFF, "GTCEu Multiblock Trait Specification [gtceu:autoclave]")
            addTrait(list, seenIds, "oxygen_boost", trait, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE, 2, 1.0, 1.5, Toggle.OFF, "GTCEu Large Combustion Engine Oxygen Boost Specification")
            addTrait(list, seenIds, "liquid_oxygen_boost", trait, CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE, 2, 1.0, 2.0, Toggle.OFF, "GTCEu Extreme Combustion Engine Liquid Oxygen Boost Specification")
            addTrait(list, seenIds, "maintenance_hatch", maint, id("gtceu:maintenance_hatch"), 1, 1.0, 1.0, Toggle.OFF, "GTCEu Maintenance Hatch Specification")
            addTrait(list, seenIds, "auto_maintenance_hatch", maint, id("gtceu:auto_maintenance_hatch"), 1, 1.0, 1.0, Toggle.OFF, "GTCEu Auto Maintenance Hatch Specification")
            addTrait(list, seenIds, "cleaning_maintenance_hatch", maint, id("gtceu:cleaning_maintenance_hatch"), 1, 1.0, 1.0, Toggle.OFF, "GTCEu Cleaning Maintenance Hatch Specification")
            val configurable = id("gtceu:configurable_maintenance_hatch")
            addTrait(list, seenIds, "configurable_maintenance_hatch_fast", maint, configurable, 1, 0.9, 1.0, Toggle.OFF, "GTCEu Configurable Maintenance Hatch (Fast Mode)")
            addTrait(list, seenIds, "configurable_maintenance_hatch_eco", maint, configurable, 1, 1.1, 1.0, Toggle.OFF, "GTCEu Configurable Maintenance Hatch (Eco Mode)")
            // Muffler hatches LV and up. Checked against the list only, so they are not marked as seen.
            for (tier in Voltage.entries) {
                if (tier.ordinal < Voltage.LV.ordinal) continue
                val mId = id("gtceu:" + tier.name.lowercase() + "_muffler_hatch")
                val muffler = CoreCatalogAddon(mId.toString(), tier.name + " Muffler Hatch", maint, "gui.gtcalcboard.addon.muffler_hatch_desc", mId)
                muffler.discoverySource = "GTCEu Muffler Hatch Specification [${tier.name}]"
                if (!containsAddonId(list, muffler.id)) list.add(muffler)
            }
            CompatStarTech.Crawler.addBuiltinStarTTraits(list, null)
        }

        fun machineClassOf(item: Item?) = (item as? BlockItem)?.let { CompatGregtechReflection.getBlockMachineDefinition(it.block) }?.let { CompatGregtechReflection.getMachineClass(it) }
        fun isMufflerHatchItem(item: Item?, id: ResourceLocation?) = CompatGregtechReflection.isMufflerMachineClass(machineClassOf(item)) || CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, id)?.abilities?.contains("MUFFLER") == true
        fun isMaintenanceHatchItem(item: Item, id: ResourceLocation) = isMufflerHatchItem(item, id) || CompatGregtechReflection.isMaintenanceMachineClass(machineClassOf(item))

        fun maintenanceAddon(id: String, name: String, desc: String, icon: ResourceLocation, duration: Double, stack: ItemStack, source: String) = CoreCatalogAddon(id, name, Category.MAINTENANCE, desc, icon).also {
            it.setDurationMultiplier(duration)
            it.setItemStackSample(stack)
            it.discoverySource = source
        }

        /** A configurable maintenance hatch becomes a fast (0.9x time) and an eco (1.1x time) card. */
        fun parseMaintenanceHatches(stack: ItemStack, id: ResourceLocation): List<CoreCatalogAddon> {
            if (CompatGregtechReflection.isConfigurableMaintenanceMachineClass(machineClassOf(stack.item))) {
                val fast = "gui.gtcalcboard.addon.configurable_maintenance_hatch_fast"
                val eco = "gui.gtcalcboard.addon.configurable_maintenance_hatch_eco"
                return listOf(maintenanceAddon("${id}_fast", text(fast), text("$fast.desc"), id, 0.9, stack, "GTCEu Configurable Maintenance Hatch Definition (Fast Mode) [$id]"), maintenanceAddon("${id}_eco", text(eco), text("$eco.desc"), id, 1.1, stack, "GTCEu Configurable Maintenance Hatch Definition (Eco Mode) [$id]"))
            }
            val muffler = isMufflerHatchItem(stack.item, id)
            val name = stack.hoverName.string
            return listOf(maintenanceAddon(id.toString(), if (name.isEmpty()) id.toString() else name, text(if (muffler) "gui.gtcalcboard.addon.muffler_hatch_desc" else "gui.gtcalcboard.addon.maintenance_hatch_desc"), id, 1.0, stack, (if (muffler) "GTCEu Muffler Hatch Definition [" else "GTCEu Maintenance Hatch Definition [") + id + "]"))
        }
    }

    /** GTCEu machine addon compatibility, categories and install hooks. */
    object Compatibility {
        val DISTILLATION_TOWER_ID = id("gtceu:distillation_tower")
        /** The multiblock id: machine icon, else the multiblock workstation. */
        fun mbId(node: CoreModelNode) = node.machineIcon ?: node.multiblockWorkstation
        fun isBulkProcessingAddon(addon: CoreCatalogAddon?) = addon != null && (addon.id == "gtceu:bulk_processing" || addon.id.startsWith("gtceu:bulk_processing_"))
        fun isDistillationTower(id: ResourceLocation?) = DISTILLATION_TOWER_ID == id
        fun isDistillationTower(node: CoreModelNode?) = node != null && (isDistillationTower(node.machineIcon) || isDistillationTower(node.multiblockWorkstation) || isDistillationTower(node.recipeCategoryId))

        fun supportsAddons(node: CoreModelNode?): Boolean {
            if (node == null || node.energyType == Energy.NONE) return false
            if (CompatGregtechCombustion.isCombustionFamily(node) || CompatGregtechPower.Boilers.isBoilerRecipe(node) || node.isTurbine) return node.isMultiblock
            return node.isMultiblock || node.hasMultiblockOption() || node.canUseCoils() || node.isFusion || node.requiredReflectorTier > 0
        }

        fun getApplicableAddonCategories(node: CoreModelNode?): List<Category> {
            if (node == null) return listOf()
            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                if (!node.isMultiblock) return listOf(Category.CUSTOM)
                return mutableListOf(if (CompatGregtechCombustion.isModularCombustionFrame(node)) Category.MCF_MODULE else Category.MULTIBLOCK_TRAIT, Category.MAINTENANCE, Category.HATCH_BUS, Category.CUSTOM)
            }
            if (CompatGregtechPower.Boilers.isBoilerRecipe(node)) return if (node.isMultiblock) mutableListOf(Category.MAINTENANCE, Category.HATCH_BUS, Category.CUSTOM) else listOf()
            if (node.isTurbine) {
                if (!node.isMultiblock) return listOf()
                val cats = mutableListOf(Category.ROTOR, Category.MAINTENANCE)
                if (CompatGregtechTurbines.Plasma.isPlasmaTurbine(node)) cats.add(Category.MULTIBLOCK_TRAIT)
                cats.add(Category.CUSTOM)
                return cats
            }
            if (CompatGregtechHardware.Fusion.isFusion(node)) return mutableListOf(Category.REFLECTOR, Category.ENERGY_HATCH, Category.PARALLEL, Category.MAINTENANCE, Category.CUSTOM)
            node.recipeCategoryId?.let { catId ->
                val cap = CoreCatalogCapabilities.INSTANCE.getCapability(catId)
                if (cap !== CoreCatalogCapabilities.Capability.DEFAULT) return cap.getActiveCategoriesForNode(node)
            }
            if (node.isMultiblock || node.hasMultiblockOption()) return resolveMultiblockApplicableCategories(node)
            return if (node.hasThreading()) mutableListOf(Category.THREADING, Category.CUSTOM) else mutableListOf(Category.CUSTOM)
        }

        fun resolveMultiblockApplicableCategories(node: CoreModelNode): List<Category> {
            if (CoreCatalogMultiblocks.isSteamMultiblock(node)) return listOf(Category.HATCH_BUS, Category.CUSTOM)
            val mbId = mbId(node)
            val def = mbId?.let { CoreCatalogParts.Structures.getStructure(it) }
            val cats = ArrayList<Category>()
            if (supportsMultiblockEnergyOrDynamoHatch(node, def)) cats.add(Category.ENERGY_HATCH)
            if (def == null || !def.allowedAbilities.isEmpty() || def.inputBusSlotCount > 0 || def.outputBusSlotCount > 0 || def.inputHatchSlotCount > 0 || def.outputHatchSlotCount > 0 || !node.inputs.isEmpty() || !node.outputs.isEmpty() || node.isMultiblock) cats.add(Category.HATCH_BUS)
            if (!node.isGenerator && !CompatStarTech.HellForge.isHellForge(node) && (CoreCatalogMultiblocks.isCoilMultiblock(mbId) || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(mbId).kind != CoilMachineKind.GENERIC || node.recipeTemperature > 0)) cats.add(Category.COIL)
            if (supportsParallelHatch(node, mbId, def)) cats.add(Category.PARALLEL)
            if (def == null || def.supportsAbility("MAINTENANCE") || def.maintenanceSlotCount > 0 || node.energyType != Energy.NONE) cats.add(Category.MAINTENANCE)
            if (node.hasThreading()) cats.add(Category.THREADING)
            cats.add(Category.MULTIBLOCK_TRAIT)
            cats.add(Category.CUSTOM)
            return cats
        }

        fun supportsParallelHatch(node: CoreModelNode, mbId: ResourceLocation?, def: StructureDef?) = if (mbId == null) CoreCatalogMultiblocks.supportsParallelHatch(null, node.availableWorkstations) else CoreCatalogMultiblocks.supportsParallelHatch(mbId) || def?.supportsAbility("PARALLEL_HATCH") == true

        fun isAddonCompatible(node: CoreModelNode?, addon: CoreCatalogAddon?): Boolean {
            if (node == null || addon == null) return false
            val cat = addon.category
            if (cat == Category.CUSTOM) return true
            if (CoreCatalogMultiblocks.isSteamMultiblock(node)) return cat === Category.HATCH_BUS && isHatchBusCompatible(node, addon)
            if (CompatGregtechPower.Boilers.isBoilerRecipe(node)) return node.isMultiblock && (cat === Category.MAINTENANCE || cat === Category.HATCH_BUS)
            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                if (!node.isMultiblock) return false
                if (cat === Category.MAINTENANCE || cat === Category.HATCH_BUS) return true
                return cat === Category.MULTIBLOCK_TRAIT && CompatGregtechCombustion.Addon.isCombustionBoostCompatible(node, addon)
            }
            if (node.isTurbine) {
                if (!node.isMultiblock) return false
                if (cat === Category.ROTOR || cat === Category.MAINTENANCE || cat === Category.HATCH_BUS) return true
                return cat === Category.MULTIBLOCK_TRAIT && CompatStarTech.Turbines.isStarTTrait(addon) && CompatStarTech.Turbines.isCompatibleStarTTrait(node, addon)
            }
            val isGen = toggle(node.isGenerator)
            val isFusion = CompatGregtechHardware.Fusion.isFusion(node)
            return when {
                // A turbine returned above, so a rotor never fits here.
                cat === Category.ROTOR -> false
                cat === Category.REFLECTOR -> isFusion
                cat === Category.COIL -> isGen == Toggle.OFF && node.canUseCoils() && node.isMultiblock && mbId(node)?.let { CoreCatalogParts.Structures.getStructure(it) }?.coilSlotCount != 0
                cat === Category.PARALLEL -> node.isMultiblock && mbId(node).let { supportsParallelHatch(node, it, it?.let { mb -> CoreCatalogParts.Structures.getStructure(mb) }) }
                cat === Category.MAINTENANCE -> CompatGregtechMachines.Muffler.isMaintenanceAddonCompatible(node, addon)
                cat === Category.ENERGY_HATCH -> isEnergyHatchCompatible(node, addon, isGen, toggle(isFusion))
                cat === Category.HATCH_BUS -> isHatchBusCompatible(node, addon)
                cat == Category.THREADING -> node.hasThreading()
                cat === Category.MULTIBLOCK_TRAIT -> isMultiblockTraitCompatible(node, addon, isGen)
                else -> true
            }
        }

        fun supportsMultiblockEnergyOrDynamoHatch(node: CoreModelNode, def: StructureDef?): Boolean {
            if (node.energyType == Energy.NONE || node.energyType == Energy.KINETIC_SU) return false
            if (node.isTurbine || CompatGregtechCombustion.isCombustionFamily(node)) return false
            if (def == null || def.energyHatchSlotCount > 0 || def.allowedAbilities.isEmpty()) return true
            // The energy type was checked above, so a consumer always takes some energy hatch.
            return !node.isGenerator || def.supportsAbility("OUTPUT_ENERGY") || def.supportsAbility("SUBSTATION_OUTPUT_ENERGY") || def.supportsAbility("OUTPUT_LASER") || def.supportsAbility("LASER_SOURCE_HATCH")
        }

        fun isEnergyHatchCompatible(node: CoreModelNode, addon: CoreCatalogAddon, isGen: Toggle, isFusion: Toggle): Boolean {
            if (!node.isMultiblock && isFusion == Toggle.OFF) return false
            if (isGen == Toggle.ON && (node.isTurbine || CompatGregtechCombustion.isCombustionFamily(node))) return false
            if (addon is EnergyHatch && ((addon.direction == EnergyHatch.Direction.OUTPUT) != (isGen == Toggle.ON) || (isFusion == Toggle.ON && addon.tier != node.targetTier))) return false
            val mbId = mbId(node) ?: return true
            val def = CoreCatalogParts.Structures.getStructure(mbId) ?: return true
            if (!matchesEnergyHatchAbilities(def, addon, node, mbId, isGen)) return false
            return def.energyHatchSlotCount != 0 || !CoreCatalogMultiblocks.isSteamMultiblock(mbId)
        }

        fun matchesEnergyHatchAbilities(def: StructureDef, addon: CoreCatalogAddon, node: CoreModelNode, mbId: ResourceLocation, isGen: Toggle): Boolean {
            if (addon is EnergyHatch) {
                if (isGen == Toggle.ON) {
                    return when (addon.kind) {
                        EnergyHatch.Kind.LASER -> def.supportsAbility("OUTPUT_LASER") || def.supportsAbility("LASER_SOURCE_HATCH") || def.allowedAbilities.isEmpty()
                        EnergyHatch.Kind.SUBSTATION -> def.supportsAbility("SUBSTATION_OUTPUT_ENERGY") || def.allowedAbilities.isEmpty()
                        EnergyHatch.Kind.NORMAL -> def.supportsAbility("OUTPUT_ENERGY") || def.energyHatchSlotCount > 0 || def.allowedAbilities.isEmpty()
                    }
                }
                if (addon.kind == EnergyHatch.Kind.LASER) return def.supportsAbility("INPUT_LASER") || def.allowedAbilities.isEmpty()
                if (addon.kind == EnergyHatch.Kind.SUBSTATION) return def.supportsAbility("SUBSTATION_INPUT_ENERGY") || def.allowedAbilities.isEmpty()
                if (def.supportsAbility("INPUT_ENERGY") || def.energyHatchSlotCount > 0 || def.allowedAbilities.isEmpty()) return true
                val isSteam = node.steamMode?.isSteam == true || CoreCatalogMultiblocks.isSteamMultiblock(mbId)
                return !isSteam && node.energyType != Energy.NONE && node.energyType != Energy.KINETIC_SU
            }
            if (def.allowedAbilities.isEmpty()) return true
            if (isGen == Toggle.ON) return def.supportsAbility("OUTPUT_ENERGY") || def.supportsAbility("OUTPUT_LASER") || def.supportsAbility("SUBSTATION_OUTPUT_ENERGY")
            return def.supportsAbility("INPUT_ENERGY") || def.supportsAbility("INPUT_LASER") || def.supportsAbility("SUBSTATION_INPUT_ENERGY")
        }

        fun isHatchBusCompatible(node: CoreModelNode, addon: CoreCatalogAddon): Boolean {
            if (!node.isMultiblock) return false
            // Steam multiblocks take only steam hatches, and the other way round.
            if (CoreCatalogMultiblocks.isSteamMultiblock(node) != (addon is Hatch && addon.abilities.any { it.startsWith("STEAM") })) return false
            val mbId = mbId(node)
            if (mbId != null && !matchesHatchStructure(mbId, addon)) return false
            return !isDistillationTower(node) || isDistillationTowerHatchCompatible(addon)
        }

        fun matchesHatchStructure(mbId: ResourceLocation, addon: CoreCatalogAddon): Boolean {
            val def = CoreCatalogParts.Structures.getStructure(mbId) ?: return true
            if (addon.itemIcon != null && def.isCandidateBlock(addon.itemIcon)) return true
            if (def.allowedAbilities.isEmpty()) return true
            if (addon is Hatch && !addon.abilities.isEmpty()) return addon.abilities.all { def.supportsAbility(it) }
            return when (resolveHatchType(addon)) {
                HatchType.ITEM_INPUT -> def.supportsAbility("IMPORT_ITEMS") || def.supportsAbility("STEAM_IMPORT_ITEMS")
                HatchType.ITEM_OUTPUT -> def.supportsAbility("EXPORT_ITEMS") || def.supportsAbility("STEAM_EXPORT_ITEMS")
                HatchType.FLUID_INPUT -> def.supportsAbility("IMPORT_FLUIDS") || def.supportsAbility("STEAM_IMPORT_FLUIDS")
                HatchType.FLUID_OUTPUT -> def.supportsAbility("EXPORT_FLUIDS") || def.supportsAbility("STEAM_EXPORT_FLUIDS")
                HatchType.DUAL_INPUT -> def.supportsAbility("IMPORT_ITEMS") || def.supportsAbility("IMPORT_FLUIDS")
                HatchType.DUAL_OUTPUT -> def.supportsAbility("EXPORT_ITEMS") || def.supportsAbility("EXPORT_FLUIDS")
                else -> true
            }
        }

        fun isFluidOutput(addon: CoreCatalogAddon) = addon is Hatch && (addon.hatchType == HatchType.FLUID_OUTPUT || addon.hatchType == HatchType.DUAL_OUTPUT)
        /** By id, for hatches that are not a [Hatch]: a multi-fluid output hatch. */
        fun isMultiFluidOutputId(addon: CoreCatalogAddon) = addon.id.lowercase().let { has(it, "4x", "9x", "16x", "quadruple", "nonuple", "hexadecimal", "multi_fluid") && has(it, "output", "export") }
        /** A distillation tower needs one single fluid output hatch per layer, so multi-fluid outputs don't fit. */
        fun isDistillationTowerHatchCompatible(addon: CoreCatalogAddon) = if (addon is Hatch) !isFluidOutput(addon) || addon.slotCapacity <= 1 else !isMultiFluidOutputId(addon)

        fun isMultiblockTraitCompatible(node: CoreModelNode, addon: CoreCatalogAddon, isGen: Toggle): Boolean {
            if (!node.isMultiblock) return false
            if (CompatStarTech.Turbines.isStarTTrait(addon)) return node.isTurbine && CompatStarTech.Turbines.isCompatibleStarTTrait(node, addon)
            if (node.isTurbine) return false
            val id = addon.id
            if (id == "gtceu:batch_processing") return isGen == Toggle.OFF && mbId(node).let { if (it != null) CoreCatalogMultiblocks.supportsBatchMode(it) else CoreCatalogMultiblocks.supportsBatchMode(null, node.availableWorkstations) }
            if (id == "gtceu:throughput_boosting") return isGen == Toggle.OFF && CoreCatalogMultiblocks.supportsThroughputBoosting(node.machineIcon)
            if (isBulkProcessingAddon(addon)) return isGen == Toggle.OFF && CoreCatalogMultiblocks.supportsBulkProcessing(node.machineIcon)
            if (id == "gtceu:overpressure_autoclave") return isGen == Toggle.OFF && CoreCatalogMultiblocks.supportsOverpressure(node.machineIcon)
            val target = addon.itemIcon
            return target != null && (target == node.machineIcon || target == node.recipeCategoryId)
        }

        fun canInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?): Boolean {
            if (node == null || addon == null) return false
            if (addon.category === Category.CUSTOM || addon.category === Category.THERMAL_AUGMENT) return true
            if (isDistillationTower(node) && !canInstallDistillationTowerHatch(node, addon)) return false
            if (node.isMultiblock && !canInstallMultiblockAddon(node, addon)) return false
            return addon.category !== Category.ROTOR || node.isTurbine || CoreCatalogAddon.isTurbineMachine(node)
        }

        /** No more single fluid output hatches than the recipe has fluid outputs. */
        fun canInstallDistillationTowerHatch(node: CoreModelNode, addon: CoreCatalogAddon): Boolean {
            if (addon is Hatch) {
                if (!isFluidOutput(addon)) return true
                if (addon.slotCapacity > 1) return false
                val reqFluidOut = node.outputs.count { it.isFluid }
                return reqFluidOut == 0 || node.addons.count { isFluidOutput(it) } < reqFluidOut
            }
            return addon.category !== Category.HATCH_BUS || !isMultiFluidOutputId(addon)
        }

        fun canInstallMultiblockAddon(node: CoreModelNode, addon: CoreCatalogAddon): Boolean {
            val mbWs = mbId(node) ?: return true
            val def = CoreCatalogParts.Structures.getStructure(mbWs) ?: return true
            val cat = addon.category
            if (cat === Category.COIL && def.coilSlotCount == 0 && !CoreCatalogMultiblocks.isCoilMultiblock(mbWs)) return false
            if (cat === Category.MAINTENANCE && def.maintenanceSlotCount == 0 && !def.supportsAbility("MAINTENANCE") && !def.allowedAbilities.isEmpty()) return false
            if (cat === Category.ENERGY_HATCH && def.energyHatchSlotCount == 0 && !def.supportsAbility("INPUT_ENERGY") && !def.supportsAbility("SUBSTATION_INPUT_ENERGY") && !def.supportsAbility("OUTPUT_ENERGY") && !def.supportsAbility("SUBSTATION_OUTPUT_ENERGY") && !def.supportsAbility("OUTPUT_LASER") && CoreCatalogMultiblocks.isSteamMultiblock(mbWs)) return false
            return cat !== Category.HATCH_BUS || isHatchBusCompatible(node, addon)
        }

        /** The hatch type, guessed from the id for hatches that are not a [Hatch]. */
        fun resolveHatchType(addon: CoreCatalogAddon): HatchType {
            if (addon is Hatch) return addon.hatchType
            val idStr = addon.id.lowercase()
            return when {
                idStr.contains("pattern_provider") -> HatchType.ME_PATTERN_PROVIDER
                has(idStr, "dual_input", "stocking_input", "stocking_bus") -> HatchType.DUAL_INPUT
                idStr.contains("dual_output") -> HatchType.DUAL_OUTPUT
                has(idStr, "input_hatch", "fluid_import", "multi_fluid_input") -> HatchType.FLUID_INPUT
                has(idStr, "output_hatch", "fluid_export", "multi_fluid_output") -> HatchType.FLUID_OUTPUT
                has(idStr, "input_bus", "import_bus", "item_import") -> HatchType.ITEM_INPUT
                has(idStr, "output_bus", "export_bus", "item_export") -> HatchType.ITEM_OUTPUT
                else -> HatchType.ITEM_INPUT
            }
        }
    }

    /** Installing and removing GTCEu machine addons. */
    object Lifecycle {
        /** Any real addon turns the node into its multiblock form. */
        fun onAddonInstalled(node: CoreModelNode?, addon: CoreCatalogAddon?) {
            if (node == null || addon == null) return
            if (!node.isMultiblock && addon.category !== Category.CUSTOM && addon.category !== Category.THERMAL_AUGMENT) {
                node.setMultiblock(Build.MULTIBLOCK)
                node.multiblockWorkstation?.let { node.machineIcon = it }
            }
            applyAddonInstallation(node, addon)
            node.markOverclockDirty()
        }

        fun removeCategory(node: CoreModelNode, category: Category) { node.addons.removeIf { it.category === category } }

        fun applyAddonInstallation(node: CoreModelNode, addon: CoreCatalogAddon) {
            val cat = addon.category
            val addons = node.addons
            when {
                cat === Category.THERMAL_AUGMENT -> {
                    if (addon.isThermalUpgradeKit) addons.removeIf { it.category === Category.THERMAL_AUGMENT && it.isThermalUpgradeKit }
                    addons.add(addon)
                }
                cat === Category.ROTOR -> {
                    removeCategory(node, cat)
                    node.rotorEfficiency = Math.round(addon.durationMultiplier * 100.0).toInt()
                    node.rotorPower = if (addon.rotorPower > 0) addon.rotorPower else 100
                    node.rotorName = addon.getName()
                    addons.add(addon)
                    CompatGregtechTurbines.autoCalculateTurbineParallel(node)
                }
                cat === Category.COIL -> {
                    removeCategory(node, cat)
                    addons.add(addon.forMachine(node))
                }
                cat === Category.REFLECTOR -> {
                    removeCategory(node, cat)
                    addons.add(addon)
                }
                cat === Category.MAINTENANCE -> {
                    // A muffler and a maintenance hatch are separate parts, each replaces only its own kind.
                    val muffler = CompatGregtechMachines.Muffler.isMufflerAddon(addon)
                    addons.removeIf { if (muffler) CompatGregtechMachines.Muffler.isMufflerAddon(it) else it.category === Category.MAINTENANCE && !CompatGregtechMachines.Muffler.isMufflerAddon(it) }
                    addons.add(addon)
                }
                cat === Category.PARALLEL -> {
                    removeCategory(node, cat)
                    addons.add(addon)
                    node.customParallel = 0
                }
                cat === Category.ENERGY_HATCH -> {
                    // Over the hatch limit, the oldest hatches go first.
                    val maxHatches = CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node)
                    val existing = addons.filterTo(ArrayList()) { it.category === Category.ENERGY_HATCH }
                    while (existing.size >= maxHatches && !existing.isEmpty()) addons.remove(existing.removeAt(0))
                    addons.add(addon)
                    CompatGregtechHatches.EnergyCalculator.updateNodeTierFromEnergyHatches(node)
                }
                CompatGregtechCombustion.Addon.isCombustionBoostAddon(addon) -> {
                    CompatGregtechCombustion.Addon.applyCombustionBoostInstallation(node, addon)
                    addons.add(addon)
                    CompatGregtechCombustion.syncCombustionInputs(node)
                }
                cat === Category.MULTIBLOCK_TRAIT -> {
                    // Bulk processing levels replace each other.
                    if (Compatibility.isBulkProcessingAddon(addon)) addons.removeIf { Compatibility.isBulkProcessingAddon(it) }
                    else addons.removeIf { it.id == addon.id }
                    addons.add(addon)
                }
                cat === Category.HATCH_BUS -> addons.add(addon)
                else -> {
                    addons.removeIf { it.id == addon.id }
                    addons.add(addon)
                }
            }
        }

        fun onAddonRemoved(node: CoreModelNode?, addon: CoreCatalogAddon?) {
            if (node == null || addon == null) return
            val cat = addon.category
            when {
                cat === Category.PARALLEL -> {
                    node.customParallel = 0
                    CoreModelNodeLogic.HardwareSync.clampParallel(node)
                }
                cat === Category.ENERGY_HATCH -> {
                    CompatGregtechHatches.EnergyCalculator.updateNodeTierFromEnergyHatches(node)
                    if (CompatGregtechTurbines.isTurbine(node)) {
                        // A turbine's dynamo follows its remaining hatches.
                        val remaining = node.addons.filterIsInstance<EnergyHatch>()
                        if (!remaining.isEmpty()) {
                            CompatGregtechTurbines.setDynamoTier(node, remaining[0].tier)
                            CompatGregtechTurbines.setDynamoAmperage(node, remaining.sumOf { it.amperage })
                        } else {
                            CompatGregtechTurbines.setDynamoTier(node, node.targetTier ?: Voltage.EV)
                            CompatGregtechTurbines.setDynamoAmperage(node, 1)
                        }
                    }
                }
                cat === Category.ROTOR -> {
                    removeCategory(node, cat)
                    node.rotorEfficiency = 100
                    node.rotorPower = 100
                    CompatGregtechTurbines.autoCalculateTurbineParallel(node)
                }
                cat === Category.MULTIBLOCK_TRAIT -> {
                    node.addons.removeIf { it.id == addon.id }
                    if (CompatGregtechCombustion.Addon.isCombustionBoostAddon(addon)) CompatGregtechCombustion.Addon.applyCombustionBoostRemoval(node, addon)
                    CoreModelNodeLogic.HardwareSync.clampParallel(node)
                }
            }
            node.markOverclockDirty()
        }
    }
}
