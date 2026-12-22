package com.gregsheet.compat
import com.gregtechceu.gtceu.api.block.IMachineBlock
import com.gregtechceu.gtceu.api.capability.recipe.IO
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity
import com.gregtechceu.gtceu.api.machine.MachineDefinition
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine
import com.gregtechceu.gtceu.common.machine.multiblock.part.LaserHatchPartMachine
import com.gregsheet.compat.CompatGregtechAddons.EnergyHatch.Direction
import com.gregsheet.compat.CompatGregtechAddons.EnergyHatch.Kind
import com.gregsheet.compat.CompatGregtechAddons.Hatch.HatchType
import com.gregsheet.compat.CompatStarTech.CompoundGenerator
import com.gregsheet.core.*
import com.gregsheet.core.CoreCatalogParts.Category
import com.gregsheet.core.CoreCatalogParts.HatchTierMode
import com.gregsheet.core.CoreCatalogParts.StructureDef
import com.gregsheet.core.CoreCatalogParts.StructurePart
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.EnumMap
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraftforge.registries.ForgeRegistries
object CompatGregtechHatches {
    /** A machine holder that answers zero, false or null to everything. */
    val dummyHolder by lazy {
        Proxy.newProxyInstance(IMachineBlockEntity::class.java.classLoader, arrayOf(IMachineBlockEntity::class.java)) { _, method, _ ->
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType, Byte::class.javaPrimitiveType, Short::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                Float::class.javaPrimitiveType -> 0f
                Double::class.javaPrimitiveType -> 0.0
                else -> null
            }
        } as IMachineBlockEntity
    }

    /** The machine built off-world, to read what it says about itself; null when its code can't do without a world. */
    fun offWorldMachine(def: MachineDefinition) = attempt { def.createMetaMachine(dummyHolder) }
    /** Hands every GTCEu machine definition to process; true when it accepted any. */
    fun scanMachineRegistry(process: (MachineDefinition) -> Boolean) = (CompatGregtechReflection.machines?.count(process) ?: 0) > 0

    object EnergyHatches {
        val STATS_CACHE = ConcurrentHashMap<ResourceLocation, EnergyHatchStats>()
        /** Cached for ids that are not energy hatches. */
        val NULL_STATS = EnergyHatchStats(Voltage.ULV, 0, Kind.NORMAL, Direction.INPUT)

        data class EnergyHatchStats(val tier: Voltage, val amperage: Int, val kind: Kind, val direction: Direction)
        fun hatchAddon(id: ResourceLocation, name: String, stats: EnergyHatchStats) =
            CompatGregtechAddons.EnergyHatch(id.toString(), name, formatHatchDescription(stats), id, stats.tier, stats.amperage, stats.kind, stats.direction)
        fun addIfAbsent(collector: MutableList<CoreCatalogAddon>, addon: CoreCatalogAddon) {
            if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon)
        }

        /** From GTCEu's machine registry and the item registry. */
        fun discoverGTCEuEnergyHatches(collector: MutableList<CoreCatalogAddon>) {
            scanMachineRegistry { processMachineDefHatch(it, collector) }
            scanHatchesFromItemRegistry(collector)
        }

        fun processMachineDefHatch(def: MachineDefinition, collector: MutableList<CoreCatalogAddon>): Boolean {
            val id = def.id
            val stats = readStats(def) ?: return false
            val stack = item(id)?.takeIf { it !== Items.AIR }?.let { ItemStack(it) }
            val addon = hatchAddon(id, stack?.takeIf { !it.isEmpty }?.hoverName?.string ?: RecipeConversion.formatName(id.path), stats)
            if (stack != null) addon.itemStackSample = stack
            addon.discoverySource = "GTCEu Machine Registry [$id]"
            addIfAbsent(collector, addon)
            return true
        }

        fun scanHatchesFromItemRegistry(collector: MutableList<CoreCatalogAddon>): Boolean {
            if (ForgeRegistries.ITEMS == null) return false
            var foundAny = false
            for ((key, item) in ForgeRegistries.ITEMS.entries) {
                val id = key.location()
                val stats = resolveStatsForItem(item, id) ?: continue
                val stack = ItemStack(item)
                val addon = hatchAddon(id, stack.hoverName.string, stats)
                addon.itemStackSample = stack
                addon.discoverySource = "Item Registry [$id]"
                if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) {
                    collector.add(addon)
                    foundAny = true
                }
            }
            return foundAny
        }

        fun resolveStatsForItem(item: Item, id: ResourceLocation): EnergyHatchStats? {
            ((item as? BlockItem)?.block as? IMachineBlock)?.definition?.let { readStats(it) }?.let {
                STATS_CACHE[id] = it
                return it
            }
            return getEnergyHatchStats(id)
        }

        fun formatHatchDescription(stats: EnergyHatchStats) = fmt("%s (%s, %,dA)",
            if (stats.direction == Direction.OUTPUT) (if (stats.kind == Kind.LASER) "Laser Source Output" else "Dynamo Output Hatch")
                else (if (stats.kind == Kind.LASER) "Laser Target Input" else "Energy Input Hatch"),
            stats.tier.name, stats.amperage)

        /** Puts in the tier's plain 2A energy input (or, on a generator, dynamo) hatch in place of the current ones. */
        fun installDefaultEnergyHatch(node: CoreModelNode, targetTier: Voltage?): Boolean {
            if (targetTier == null || !node.isMultiblock) return false
            if (!EnergyCalculator.requiresEnergyHatch(node)) return false
            node.addons.removeIf { it.category === CoreCatalogAddon.Category.ENERGY_HATCH }
            val isDynamo = node.isGenerator
            val hatchId = id("gtceu:" + lower(targetTier.name) + (if (isDynamo) "_energy_output_hatch" else "_energy_input_hatch")) ?: return false
            val amp = getEnergyHatchStats(hatchId)?.amperage ?: 2
            CompatGregtechAddons.Lifecycle.onAddonInstalled(node,
                hatchAddon(hatchId, targetTier.name + (if (isDynamo) " Dynamo Hatch (" else " Energy Input Hatch (") + amp + "A)", EnergyHatchStats(targetTier, amp, Kind.NORMAL, if (isDynamo) Direction.OUTPUT else Direction.INPUT)))
            node.targetTier = targetTier
            node.markOverclockDirty()
            return true
        }

        /** Asks GTCEu; the answer, even "not a hatch", is cached. */
        fun getEnergyHatchStats(id: ResourceLocation): EnergyHatchStats? =
            STATS_CACHE.getOrPut(id) { CompatGregtechReflection.getMachineDefinition(id)?.let { readStats(it) } ?: NULL_STATS }.takeIf { it !== NULL_STATS }

        /** Reads an energy hatch from its abilities and the machine built off-world. Null if it is not one. */
        fun readStats(def: MachineDefinition): EnergyHatchStats? {
            fun takes(vararg abilities: PartAbility) = abilities.any { it.isApplicable(def.block) }
            val input = takes(PartAbility.INPUT_ENERGY, PartAbility.SUBSTATION_INPUT_ENERGY, PartAbility.INPUT_LASER)
            val output = takes(PartAbility.OUTPUT_ENERGY, PartAbility.SUBSTATION_OUTPUT_ENERGY, PartAbility.OUTPUT_LASER)
            val machine = offWorldMachine(def)
            if (!input && !output && machine !is EnergyHatchPartMachine && machine !is LaserHatchPartMachine) return null
            val isOutput = if (input || output) output else (Reflect.get(machine, "io") as? IO) == IO.OUT
            val kind = when {
                machine is LaserHatchPartMachine || takes(PartAbility.INPUT_LASER, PartAbility.OUTPUT_LASER) -> Kind.LASER
                takes(PartAbility.SUBSTATION_INPUT_ENERGY, PartAbility.SUBSTATION_OUTPUT_ENERGY) -> Kind.SUBSTATION
                else -> Kind.NORMAL
            }
            // The amps from the machine or what it stores power in; else 256A laser, 64A substation, 2A.
            val amps = (machine as? EnergyHatchPartMachine)?.amperage ?: containerAmps(machine) ?: when (kind) { Kind.LASER ->
                256
                Kind.SUBSTATION -> 64
                Kind.NORMAL -> 2
            }
            return EnergyHatchStats(Voltage.entries.getOrNull(def.tier) ?: Voltage.LV, amps, kind, if (isOutput) Direction.OUTPUT else Direction.INPUT)
        }

        /** Laser hatches keep theirs in buffer; one of Star Technology's in energyContainer. */
        fun containerAmps(machine: Any?) = listOf("energyContainer", "buffer").firstNotNullOfOrNull { field ->
            Reflect.get(machine, field)?.let { box ->
                listOf("getInputAmperage", "getOutputAmperage").firstNotNullOfOrNull {
                    (Reflect.call(box, it) as? Number)?.toInt()?.takeIf { amps -> amps > 0 }
                }
            }
        }

        fun parseEnergyHatch(stack: ItemStack?, id: ResourceLocation): CoreCatalogAddon? {
            val sample = stack?.takeIf { !blank(it) }
            val stats = (if (sample != null) resolveStatsForItem(sample.item, id) else getEnergyHatchStats(id)) ?: return null
            val addon = hatchAddon(id, sample?.hoverName?.string ?: RecipeConversion.formatName(id.path), stats)
            if (sample != null) addon.itemStackSample = sample
            return addon
        }
    }

    /** Voltage tiers, overclock limits and energy capacity from a GTCEu machine's energy hatches. */
    object EnergyCalculator {
        fun energyHatches(node: CoreModelNode) = node.addons.filterIsInstance<CompatGregtechAddons.EnergyHatch>()

        /** The structure's energy hatch slots, else 2; one on a turbine or combustion engine, none on a steam multiblock. */
        fun getMaxAllowedEnergyHatches(node: CoreModelNode): Int {
            if (!node.isMultiblock) return 1
            if (node.isGenerator && (node.isTurbine || CompatGregtechCombustion.isCombustionFamily(node))) return 1
            if (CompoundGenerator.tierOf(node) != null) return CompoundGenerator.SLICES
            var mbId = node.machineIcon
            var def = mbId?.let { CoreCatalogParts.Structures.getStructure(it) }
            if (def == null) {
                node.multiblockWorkstation?.let {
                    mbId = it
                    def = CoreCatalogParts.Structures.getStructure(it)
                }
            }
            if (CoreCatalogMultiblocks.isSteamMultiblock(mbId)) return 0
            return def?.energyHatchSlotCount?.takeIf { it > 0 } ?: 2
        }

        /** Two hatches of one tier run the machine a tier higher, as in GregTech; else the best hatch. */
        fun getPrimaryEnergyHatchTier(node: CoreModelNode): Voltage? {
            CompoundGenerator.tierOf(node)?.let { return it }
            val hatches = energyHatches(node)
            if (hatches.isEmpty()) return null
            if (hatches.size == 2 && getMaxAllowedEnergyHatches(node) >= 2 && hatches[0].tier == hatches[1].tier) {
                val base = hatches[0].tier
                return if (base < Voltage.MAX) Voltage.getByIndex(base.ordinal + 1) else base
            }
            return maxOf(Voltage.ULV, hatches.maxOf { it.tier })
        }

        /** Whether the hatches there are run the recipe. A generator's dynamo hatches only need to carry its output. */
        fun hatchesSuffice(node: CoreModelNode) = if (node.isGenerator) getMaxEUtCapacity(node) >= Math.ceil(node.baseEUt * node.combinedEutMultiplier).toLong()
            else (getPrimaryEnergyHatchTier(node) ?: node.recipeTier) >= node.recipeTier

        fun requiresEnergyHatch(node: CoreModelNode): Boolean {
            if (!node.isMultiblock || node.isModule || CompoundGenerator.tierOf(node) != null) return false
            if (node.isTurbine || CompatGregtechTurbines.isTurbine(node) || node.isFusion || CompatGregtechHardware.Fusion.isFusion(node)) return false
            if (node.energyType != Energy.ELECTRIC_EU) return false
            if (CompatGregtechPower.Boilers.isBoilerRecipe(node) || CompatGregtechCombustion.isCombustionFamily(node)) return false
            return !node.steamMode.isSteam && !CoreCatalogMultiblocks.isSteamMultiblock(node)
        }

        /** The machine runs at its hatches' tier (or its recipe tier without hatches); a turbine's dynamo follows them too. */
        fun updateNodeTierFromEnergyHatches(node: CoreModelNode) {
            val hatchTier = getPrimaryEnergyHatchTier(node)
            node.targetTier = hatchTier ?: node.recipeTier
            if (hatchTier == null || !CompatGregtechTurbines.isTurbine(node)) return
            val hatches = energyHatches(node)
            CompatGregtechTurbines.setDynamoTier(node, hatches[0].tier)
            CompatGregtechTurbines.setDynamoAmperage(node, hatches.sumOf { it.amperage })
        }

        /** With a parallel hatch on a machine set above its recipe tier: the tier it runs at, else null. */
        fun parallelOverclockTier(node: CoreModelNode): Voltage? = node.targetTier?.takeIf {
            node.addons.any { a -> a is CompatGregtechAddons.ParallelHatch || a.category === CoreCatalogAddon.Category.PARALLEL } && it > node.recipeTier
        }

        /** Volts x amps over the hatches; without hatches, 16A at the machine tier for parallel machines. */
        fun getMaxEUtCapacity(node: CoreModelNode): Long {
            val hatches = energyHatches(node)
            if (hatches.isNotEmpty()) return hatches.sumOf { it.tier.voltage * it.amperage }
            return parallelOverclockTier(node)?.let { it.voltage * 16L } ?: Long.MAX_VALUE
        }

        fun getOverclockVoltage(node: CoreModelNode): Long {
            val hatches = energyHatches(node)
            if (hatches.isNotEmpty()) {
                val totalInputVoltage = hatches.sumOf { it.tier.voltage * it.amperage }
                val inputAmperage = hatches.sumOf { it.amperage.toLong() }
                return if (totalInputVoltage <= 1 || inputAmperage <= 1) totalInputVoltage
                    else calculateEffectiveOverclockVoltage(totalInputVoltage, inputAmperage)
            }
            return if (node.isMultiblock && !requiresEnergyHatch(node)) parallelOverclockTier(node)?.voltage ?: Long.MAX_VALUE else Long.MAX_VALUE
        }

        /**
         * GTCEu's overclock voltage from several amps: amps that are a power of 4 or have an odd prime factor count as
         * one amp at the full voltage, otherwise the amps are folded down by 4 (or 2) into a higher voltage. One amp
         * then rounds down to a whole tier.
         */
        fun calculateEffectiveOverclockVoltage(totalInputVoltage: Long, inputAmperage: Long): Long {
            var voltage = totalInputVoltage
            var amperage = inputAmperage
            if (hasPrimeFactorGreaterThanTwo(amperage) || isPowerOfFour(amperage)) { amperage = 1 }
            else if (amperage % 4 == 0L) {
                while (amperage > 4) amperage /= 4
                voltage /= amperage
            }
            else if (amperage == 2L) { voltage /= amperage }
            else { amperage = 1 }
            return if (amperage == 1L) Voltage.getMaxTierProvided(voltage).voltage else voltage
        }

        fun hasPrimeFactorGreaterThanTwo(value: Long): Boolean {
            var l = value
            var i = 2
            val max = l / 2
            while (i <= max) {
                if (l % i == 0L) {
                    if (i > 2) return true
                    l /= i
                }
                else { i++ }
            }
            return false
        }

        fun isPowerOfFour(l: Long) = l != 0L && (l and (l - 1)) == 0L && (l and 0x55555555L) != 0L
        fun hasEnergyHatch(node: CoreModelNode) =
            node.addons.any { it is CompatGregtechAddons.EnergyHatch || it.category === CoreCatalogAddon.Category.ENERGY_HATCH }
    }

    object Hatches {
        val STATS_CACHE = ConcurrentHashMap<ResourceLocation, GTHatchStats>()
        data class GTHatchStats(val hatchType: HatchType, val tier: Voltage, val slotCapacity: Int, val tankCapacityMB: Long, val isME: Toggle,
            val abilities: Set<String>)

        /** Input and output buses and hatches from GTCEu's machine registry. */
        fun discoverGTCEuHatches(collector: MutableList<CoreCatalogAddon>) { scanMachineRegistry { processMachineDefHatch(it, collector) } }

        fun processMachineDefHatch(def: MachineDefinition, collector: MutableList<CoreCatalogAddon>): Boolean {
            val id = def.id
            val stats = statsOf(id) ?: return false
            val stack = item(id)?.let { ItemStack(it) } ?: ItemStack.EMPTY
            val addon = CompatGregtechAddons.Hatch(id.toString(), if (!stack.isEmpty) stack.hoverName.string else RecipeConversion.formatName(id.path),
                formatHatchDescription(stats), id, stats.hatchType, stats.tier, stats.slotCapacity, stats.tankCapacityMB, stats.isME)
            addon.setAbilities(stats.abilities)
            addon.itemStackSample = stack
            addon.discoverySource = "GTCEu Machine Registry [$id]"
            if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon)
            return true
        }

        /** Kind, tier, size and abilities of a bus or hatch, from its id; null for anything else. */
        fun statsOf(id: ResourceLocation?): GTHatchStats? {
            if (id == null) return null
            STATS_CACHE[id]?.let { return it }
            val path = lower(id.path)
            if (has(path, "energy", "substation", "laser_target", "laser_source", "maintenance")) return null
            val tier = Voltage.entries.firstOrNull { hasWord(path, lower(it.name)) } ?: Voltage.LV
            val isME = toggle(has(path, "me_", "ae2", "pattern"))
            val isSteam = path.contains("steam_")
            val abilities = LinkedHashSet<String>()
            val (type, slots, me) = when {
                isSteam && has(path, "input_bus", "import_bus") -> typed(abilities, HatchType.ITEM_INPUT, 4, OFF, "STEAM_IMPORT_ITEMS")
                isSteam && has(path, "output_bus", "export_bus") -> typed(abilities, HatchType.ITEM_OUTPUT, 4, OFF, "STEAM_EXPORT_ITEMS")
                isSteam
                    && (has(path, "input_hatch", "fluid_import") || path == "steam_hatch") -> typed(abilities, HatchType.FLUID_INPUT, 1, OFF,
                        "STEAM_IMPORT_FLUIDS")
                isSteam && has(path, "output_hatch", "fluid_export") -> typed(abilities, HatchType.FLUID_OUTPUT, 1, OFF, "STEAM_EXPORT_FLUIDS")
                isSteam -> null
                path.contains("dual") && has(path, "hatch", "bus") -> {
                    val dualSlots = when {
                        path.contains("4x") -> 4
                        path.contains("9x") -> 9
                        path.contains("16x") -> 16
                        else -> 4
                    }
                    if (has(path, "output", "export")) typed(abilities, HatchType.DUAL_OUTPUT, dualSlots, OFF, "EXPORT_ITEMS", "EXPORT_FLUIDS")
                    else typed(abilities, HatchType.DUAL_INPUT, dualSlots, OFF, "IMPORT_ITEMS", "IMPORT_FLUIDS")
                }
                path.contains("pattern") -> typed(abilities, HatchType.ME_PATTERN_PROVIDER, 16, ON, "IMPORT_ITEMS", "IMPORT_FLUIDS")
                has(path, "input_bus", "import_bus") -> typed(abilities, HatchType.ITEM_INPUT, getBusSlotCount(tier), isME, "IMPORT_ITEMS")
                has(path, "output_bus", "export_bus") -> typed(abilities, HatchType.ITEM_OUTPUT, getBusSlotCount(tier), isME, "EXPORT_ITEMS")
                has(path, "input_hatch", "fluid_import") -> typed(abilities, HatchType.FLUID_INPUT, extractMultiHatchSlots(path), isME, "IMPORT_FLUIDS")
                has(path, "output_hatch", "fluid_export") -> typed(abilities, HatchType.FLUID_OUTPUT, extractMultiHatchSlots(path), isME, "EXPORT_FLUIDS")
                else -> null
            } ?: return null
            val baseTank = if (isSteam) if (has(path, "hp_", "high_pressure")) 16000L else 8000L
                else tankPerSlotMB(tier, if (type == HatchType.FLUID_INPUT || type == HatchType.FLUID_OUTPUT) slots else 1)
            return GTHatchStats(type, tier, slots, if (type.isFluid == ON) baseTank * slots else 0L, me,
                Collections.unmodifiableSet(abilities)).also { STATS_CACHE[id] = it }
        }

        /** The hatch kind, slots and ME flag; adds the abilities that go with it. */
        fun typed(abilities: MutableSet<String>, type: HatchType, slots: Int, isME: Toggle, vararg gives: String): Triple<HatchType, Int, Toggle> {
            abilities.addAll(gives)
            return Triple(type, slots, isME)
        }

        /** GTCEu's ItemBusPartMachine.getInventorySize: (1 + tier, at most 9) squared: ULV 1, LV 4 ... UHV+ 100. */
        fun getBusSlotCount(tier: Voltage) = (1 + Math.min(9, tier.ordinal)).let { it * it }
        /** GTCEu's FluidHatchPartMachine.getTankCapacity: a 1x/4x/9x tank is 8000/2000/1000 mB, doubled per tier to UHV. */
        fun tankPerSlotMB(tier: Voltage, tanks: Int) = (when { tanks >= 9 -> 1000L; tanks >= 4 -> 2000L; else -> 8000L }) shl Math.min(9, tier.ordinal)
        fun extractMultiHatchSlots(path: String) = when {
            has(path, "16x", "hexadecatuple") -> 16
            has(path, "9x", "nonuple") -> 9
            has(path, "4x", "quad") -> 4
            else -> 1
        }

        fun formatHatchDescription(stats: GTHatchStats): String {
            if (listOf("STEAM_IMPORT_ITEMS", "STEAM_EXPORT_ITEMS", "STEAM_IMPORT_FLUIDS", "STEAM_EXPORT_FLUIDS").any { it in stats.abilities }) {
                return if (stats.hatchType.isFluid == ON) fmt("Steam Fluid Hatch (%,d mB)", stats.tankCapacityMB)
                    else fmt("Steam Item Bus (%d Slots)", stats.slotCapacity)
            }
            if (stats.isME == ON) return "ME Automation Hatch (" + stats.slotCapacity + " Slots)"
            return if (stats.hatchType.isFluid == ON) fmt("%s Fluid Hatch (%dx, %,d mB)", stats.tier.name, stats.slotCapacity, stats.tankCapacityMB)
                else fmt("%s Item Bus (%d Slots)", stats.tier.name, stats.slotCapacity)
        }

    }
}

/** GTCEu multiblock parts lists (BOM): structure parts, hatch sizing, coils, helixes and casing reduction. */
object CompatGregtechParts {
    val STEAM_INPUT_HATCH_ID: ResourceLocation = id("gtceu:steam_input_hatch")!!
    val STEAM_HATCH_ID: ResourceLocation = id("gtceu:steam_hatch")!!
    val STEAM_INPUT_BUS_ID: ResourceLocation = id("gtceu:steam_input_bus")!!
    val STEAM_OUTPUT_BUS_ID: ResourceLocation = id("gtceu:steam_output_bus")!!
    val MAINTENANCE_HATCH_ID: ResourceLocation = id("gtceu:maintenance_hatch")!!

    /** The four kinds of bus and hatch slot a multiblock has. */
    enum class IoKind(val idSuffix: String, val steamAbility: String, val deficitKey: String) {
        ITEM_IN("_input_bus", "STEAM_IMPORT_ITEMS", "item_input_slot_deficit"), ITEM_OUT("_output_bus", "STEAM_EXPORT_ITEMS", "item_slot_deficit"), FLUID_IN("_input_hatch",
            "STEAM_IMPORT_FLUIDS", "fluid_input_slot_deficit"), FLUID_OUT("_output_hatch", "STEAM_EXPORT_FLUIDS", "fluid_slot_deficit");
        val isBus get() = this == ITEM_IN || this == ITEM_OUT
        /** How many slots of this kind the node's recipe has. */
        fun recipeSlots(node: CoreModelNode) = slotsFor(if (this == ITEM_IN || this == FLUID_IN) node.inputs else node.outputs)
        /** Slots of this kind the stacks take: an output of 128 items fills two. */
        fun slotsFor(stacks: List<Stack>) = when {
            this == ITEM_OUT -> stacks.filter { it.isItem }.sumOf { Math.max(1, Math.ceil(it.amount / 64).toInt()) }
            isBus -> stacks.count { it.isItem }
            else -> stacks.count { it.isFluid }
        }

        companion object {
            /** The slot kinds a bus or hatch of this type fills. */
            fun of(type: HatchType): List<IoKind> = when (type) {
                HatchType.ITEM_INPUT -> listOf(ITEM_IN)
                HatchType.ITEM_OUTPUT -> listOf(ITEM_OUT)
                HatchType.FLUID_INPUT -> listOf(FLUID_IN)
                HatchType.FLUID_OUTPUT -> listOf(FLUID_OUT)
                HatchType.DUAL_INPUT, HatchType.ME_PATTERN_PROVIDER -> listOf(ITEM_IN, FLUID_IN)
                HatchType.DUAL_OUTPUT -> listOf(ITEM_OUT, FLUID_OUT)
                else -> listOf()
            }
        }
    }

    fun isSteamInputHatchId(id: ResourceLocation?) = id == STEAM_INPUT_HATCH_ID || id == STEAM_HATCH_ID
    fun isSteamBusId(id: ResourceLocation?) = id == STEAM_INPUT_BUS_ID || id == STEAM_OUTPUT_BUS_ID
    /** A hatch/bus part named after its item. */
    fun named(id: ResourceLocation, amount: Int) =
        StructurePart(id, CoreCatalogParts.Names.resolve(id, CoreCatalogParts.Structures.formatMachineName(id.path)), amount, Category.HATCH_BUS)
    fun addonPart(addon: CoreCatalogAddon, amount: Int) = StructurePart(addon.itemIcon, addon.name, amount, Category.HATCH_BUS)
    fun steamInputHatch() =
        StructurePart(STEAM_INPUT_HATCH_ID, CoreCatalogParts.Names.resolve(STEAM_INPUT_HATCH_ID, "Steam Input Hatch"), 1, Category.HATCH_BUS)
    fun maintenancePart(equippedMaint: CoreCatalogAddon?, amount: Int) = if (equippedMaint?.itemIcon != null) addonPart(equippedMaint, amount)
        else StructurePart(MAINTENANCE_HATCH_ID, CoreCatalogParts.Names.resolve(MAINTENANCE_HATCH_ID, "Maintenance Hatch"), amount, Category.HATCH_BUS)

    fun isSteamMachine(node: CoreModelNode, def: StructureDef?): Boolean {
        if (node.steamMode.isSteam || CoreCatalogMultiblocks.isSteamMultiblock(node) || CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon)
            || CoreCatalogMultiblocks.isSteamMultiblock(node.multiblockWorkstation)) {
            return true
        }
        if (def == null) return false
        if (CoreCatalogMultiblocks.isSteamMultiblock(def.controllerId) || def.supportsAbility("STEAM")
            || IoKind.entries.any { def.supportsAbility(it.steamAbility) }) {
            return true
        }
        return def.parts.any { isSteamInputHatchId(it.itemId) || isSteamBusId(it.itemId) }
    }

    fun resolveGTMultiblockParts(node: CoreModelNode, dualLowerTierEnergyHatches: Toggle, tierMode: HatchTierMode): List<StructurePart> {
        val machineId = node.machineIcon ?: node.availableWorkstations.firstOrNull() ?: return listOf()
        // Hatches the player equipped lower how many slots the matching structure must offer.
        val req = EnumMap<IoKind, Int>(IoKind::class.java)
        for (kind in IoKind.entries) req[kind] = kind.recipeSlots(node)
        val isDT = CompatGregtechAddons.Compatibility.DISTILLATION_TOWER_ID == machineId
        for (gh in node.addons.filterIsInstance<CompatGregtechAddons.Hatch>()) {
            if (gh.hatchType == HatchType.ME_PATTERN_PROVIDER) {
                req[IoKind.FLUID_IN] = 1
                req[IoKind.ITEM_IN] = 1
                continue
            }
            for (kind in IoKind.of(gh.hatchType)) {
                if (!(isDT && kind == IoKind.FLUID_OUT)) req[kind] = Math.max(1, 1 + Math.max(0, req.getValue(kind) - gh.slotCapacity))
            }
        }
        val def = (listOf(machineId) + node.availableWorkstations).firstNotNullOfOrNull {
            CoreCatalogParts.Structures.getMatchingStructure(it, req.getValue(IoKind.FLUID_OUT), req.getValue(IoKind.ITEM_OUT), req.getValue(IoKind.FLUID_IN),
                req.getValue(IoKind.ITEM_IN), if (CompoundGenerator.tierOf(node) == null) 0 else CompoundGenerator.slices(node))
        }
        val tier = node.targetTier ?: Voltage.LV
        val isSteam = toggle(isSteamMachine(node, def))
        val list = if (def == null) resolvePartsWithoutStructure(node, tier, isSteam, dualLowerTierEnergyHatches)
            else PartsBuild(node, def, tier, isSteam, dualLowerTierEnergyHatches, tierMode).build()
        return if (CompatGregtechCombustion.isModularCombustionFrame(node)) appendMCFModuleParts(node, list) else list
    }

    fun determineHatchTier(machineTier: Voltage, tierMode: HatchTierMode) = when (tierMode ?: HatchTierMode.MATCH_MACHINE) {
        HatchTierMode.FORCE_LV, HatchTierMode.AUTO_MINIMUM -> Voltage.LV
        HatchTierMode.FORCE_MV -> Voltage.MV
        HatchTierMode.FORCE_HV -> Voltage.HV
        HatchTierMode.MATCH_MACHINE -> machineTier
    }

    /** Parts for a machine with no known structure: the controller, its power input and its addons. */
    fun resolvePartsWithoutStructure(node: CoreModelNode, tier: Voltage, isSteam: Toggle, dualLowerTierEnergyHatches: Toggle): List<StructurePart> {
        val list = ArrayList<StructurePart>()
        val adapter = node.adapter
        val machineId = (adapter.getWorkstationForTier(node, tier) ?: node.machineIcon)?.takeIf { adapter.isLikelyMachineOrStructure(node, it) } ?: return list
        list.add(StructurePart(machineId, CoreCatalogParts.Names.resolve(machineId, CoreCatalogParts.Structures.formatMachineName(machineId.path)), 1,
            Category.CONTROLLER))
        if (isSteam == ON) { list.add(steamInputHatch()) }
        else if (node.energyType == Energy.ELECTRIC_EU) {
            list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), if (dualLowerTierEnergyHatches == ON) 2 else 1))
        }
        for (addon in node.addons) { if (addon.itemIcon != null) list.add(addonPart(addon, 1)) }
        return list
    }

    fun countHatches(parts: List<StructurePart>) = parts.filter { it.category == Category.HATCH_BUS }.sumOf { it.amount }

    /** Takes casings away for each hatch added beyond the structure's own, or adds them back for each one fewer. */
    fun adjustPrimaryCasing(list: MutableList<StructurePart>, def: StructureDef, baseHatchCount: Int) {
        val extraHatches = countHatches(list) - baseHatchCount
        if (extraHatches == 0) return
        val idx = list.indices.filter { list[it].category == Category.CASING && list[it].amount > 0 && (def.isCandidateBlock(list[it].itemId) || isReplaceableCasing(list[it].itemId)) }.maxByOrNull { list[it].amount } ?: return
        val primaryCasing = list[idx]
        val adjustedAmount = Math.max(0, primaryCasing.amount - extraHatches)
        if (adjustedAmount > 0) { list[idx] = StructurePart(primaryCasing.itemId, primaryCasing.displayName, adjustedAmount, Category.CASING) }
        else { list.removeAt(idx) }
    }

    /** The parts list for one machine with a known structure, built in steps. */
    class PartsBuild(val node: CoreModelNode, val def: StructureDef, val tier: Voltage, val isSteam: Toggle, val dualLowerTierEnergyHatches: Toggle,
        val tierMode: HatchTierMode) {
        val list = ArrayList<StructurePart>()
        val customHatches = ArrayList<CoreCatalogAddon>()
        /**
         * Per slot kind: slots the recipe uses, slots still needed after the player's own hatches,
         * whether the player added a hatch of that kind, and whether the structure already had a slot for it.
         */
        val recipeCount = EnumMap<IoKind, Int>(IoKind::class.java)
        val needed = EnumMap<IoKind, Int>(IoKind::class.java)
        val custom: MutableSet<IoKind> = EnumSet.noneOf(IoKind::class.java)
        val handled: MutableSet<IoKind> = EnumSet.noneOf(IoKind::class.java)
        val equippedCoil = node.addons.firstOrNull { it.category === CoreCatalogAddon.Category.COIL }
        val equippedMaint = node.addons.firstOrNull { it.category === CoreCatalogAddon.Category.MAINTENANCE && !lower(it.id).contains("muffler") }
        val equippedMuffler = node.addons.lastOrNull { it.category === CoreCatalogAddon.Category.MAINTENANCE && lower(it.id).contains("muffler") }
        val equippedParallel = node.addons.firstOrNull { it.category === CoreCatalogAddon.Category.PARALLEL }
        val equippedEnergyHatches = node.addons.filter { it.category === CoreCatalogAddon.Category.ENERGY_HATCH }
        val equippedHelixes: Map<ThreadingHelix, Int>? = if (node.hasThreading() && CompatStarTech.Threading.getThreadingConfig(node).totalHelixCount > 0) {
                CompatStarTech.Threading.getThreadingConfig(node).helixCounts
            }
            else null
        var handledEnergyHatch = OFF
        var handledMaint = OFF
        var handledParallel = OFF
        var handledHelixes = OFF

        init {
            for (kind in IoKind.entries) recipeCount[kind] = kind.recipeSlots(node)
            needed.putAll(recipeCount)
            // Each hatch the player added is counted, and lowers how many standard hatches are still needed.
            for (addon in node.addons) {
                val h = when {
                    addon is CompatGregtechAddons.Hatch -> addon
                    addon.category === CoreCatalogAddon.Category.HATCH_BUS -> CompatGregtechHatches.Hatches.statsOf(addon.itemIcon)?.let { CompatGregtechAddons.Hatch(addon.id,
                        addon.name, addon.description, addon.itemIcon, it.hatchType, it.tier, it.slotCapacity, it.tankCapacityMB,
                        it.isME) } ?: CompatGregtechAddons.Hatch(addon.id, addon.name, addon.description, addon.itemIcon)
                    else -> continue
                }
                customHatches.add(h)
                for (kind in IoKind.of(h.hatchType)) {
                    custom.add(kind)
                    needed[kind] = Math.max(0, needed.getValue(kind) - (if (h.hatchType == HatchType.ME_PATTERN_PROVIDER) Int.MAX_VALUE else h.slotCapacity))
                }
            }
        }

        fun build(): List<StructurePart> {
            for (part in def.parts) placeStructurePart(part)
            appendCounted(list, customHatches)
            // Helixes and parallel hatches the player equipped that the structure has no slot for.
            if (handledHelixes == OFF && equippedHelixes != null) appendHelixes(equippedHelixes)
            if (handledParallel == OFF && equippedParallel?.itemIcon != null) list.add(addonPart(equippedParallel, 1))
            val baseHatchCount = countHatches(def.parts)
            addMissingParts(baseHatchCount)
            adjustPrimaryCasing(list, def, baseHatchCount)
            return list
        }

        /** Adds one slot of the structure, swapped for what the player equipped where that applies. */
        fun placeStructurePart(part: StructurePart) {
            val itemId = part.itemId
            val path = if (itemId != null) lower(itemId.path) else ""
            if (path.contains("parallel")) {
                if (equippedParallel?.itemIcon != null) {
                    handledParallel = ON
                    list.add(addonPart(equippedParallel, part.amount))
                }
            }
            else if (has(path, "data_access", "computing_data", "optical_data", "object_holder")) {
                if (itemId != null && node.addons.any { itemId == it.itemIcon }) list.add(part)
            }
            else if (path.contains("helix")) {
                if (handledHelixes == OFF) {
                    handledHelixes = ON
                    if (blank(equippedHelixes)) { list.add(part) }
                    else {
                        val totalEquipped = appendHelixes(equippedHelixes!!)
                        if (totalEquipped < part.amount) list.add(StructurePart(part.itemId, part.displayName, part.amount - totalEquipped, Category.COIL))
                    }
                }
            }
            else if (part.category == Category.COIL || CompatGregtechHardware.Coils.isHeatingCoil(itemId)) {
                list.add(if (equippedCoil?.itemIcon != null && def.coilSlotCount > 0) StructurePart(equippedCoil.itemIcon, equippedCoil.name, part.amount,
                    Category.COIL) else part)
            }
            else if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch")) || has(path, "laser_target",
                "laser_source")) {
                handledEnergyHatch = ON
                if (!placeSteamOrEquippedEnergy()) {
                    list.add(if (CompoundGenerator.tierOf(node) != null) named(tieredId(tier, "_energy_output_hatch"), CompoundGenerator.SLICES)
                        else named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches),
                            if (dualLowerTierEnergyHatches == ON) Math.max(2, part.amount * 2) else part.amount))
                }
            }
            else if (has(path, "input_bus", "import_bus", "item_import")) { addIoPart(IoKind.ITEM_IN, part) }
            else if (has(path, "output_bus", "export_bus", "item_export")) { addIoPart(IoKind.ITEM_OUT, part) }
            else if (has(path, "input_hatch", "fluid_import")) { addIoPart(IoKind.FLUID_IN, part) }
            else if (has(path, "output_hatch", "fluid_export")) { addIoPart(IoKind.FLUID_OUT, part) }
            else if (path.contains("maintenance")) {
                handledMaint = ON
                if (isSteam == OFF) list.add(maintenancePart(equippedMaint, part.amount))
            }
            else if (path.contains("muffler")) {
                list.add(if (equippedMuffler?.itemIcon != null) addonPart(equippedMuffler, part.amount)
                    else named(tieredId(maxOf(Voltage.LV, determineHatchTier(tier, tierMode)), "_muffler_hatch"), part.amount))
            }
            else { list.add(part) }
        }

        /** Steam machines take a steam hatch and equipped energy hatches replace the default; false if neither applies. */
        fun placeSteamOrEquippedEnergy(): Boolean {
            if (isSteam == ON) { if (list.none { isSteamInputHatchId(it.itemId) }) list.add(steamInputHatch()) }
            else if (equippedEnergyHatches.isNotEmpty()) { appendCounted(list, equippedEnergyHatches) }
            else { return false }
            return true
        }

        /** The lowest tier (LV to HV) whose bus has that many slots, or whose tank holds a whole batch of the recipe's biggest fluid. */
        fun lowestTier(kind: IoKind, slots: Int): Voltage {
            if (kind.isBus) return when { slots <= 4 -> Voltage.LV; slots <= 9 -> Voltage.MV; else -> Voltage.HV }
            val batch = (if (kind == IoKind.FLUID_IN) node.inputs else node.outputs).filter { it.isFluid }.maxOfOrNull { it.atOnce * node.totalParallel } ?: 0.0
            return Voltage.entries.firstOrNull { it >= Voltage.LV && CompatGregtechHatches.Hatches.tankPerSlotMB(it, 1) >= batch } ?: Voltage.UHV
        }

        /**
         * Adds a bus or hatch of one slot kind: in place of the structure's [part], or, with no part, one the structure
         * lacks. With the player's own hatches of that kind (or no part) it covers only the slots still needed.
         */
        fun addIoPart(kind: IoKind, part: StructurePart?) {
            val partId = part?.itemId
            if (part != null) handled.add(kind)
            val steam = isSteam == ON || def.supportsAbility(kind.steamAbility) || (kind == IoKind.FLUID_IN && def.supportsAbility("STEAM"))
                || (if (kind.isBus) isSteamBusId(partId) else kind == IoKind.FLUID_IN && isSteamInputHatchId(partId))
            val exact = part == null || kind in custom
            val count = if (exact) needed.getValue(kind) else recipeCount.getValue(kind)
            val id: ResourceLocation
            val amount: Int
            if (kind.isBus) {
                val busTier = if (tierMode == HatchTierMode.AUTO_MINIMUM) lowestTier(kind, count) else determineHatchTier(tier, tierMode)
                val slotsPerBus = if (steam) 4 else Math.max(1, CompatGregtechHatches.Hatches.getBusSlotCount(busTier))
                id = if (steam) (if (kind == IoKind.ITEM_IN) STEAM_INPUT_BUS_ID else STEAM_OUTPUT_BUS_ID) else tieredId(busTier, kind.idSuffix)
                val buses = Math.ceil(count.toDouble() / slotsPerBus.toDouble()).toInt()
                amount = if (exact || count > 0) buses else part!!.amount
            }
            else {
                id = if (steam) partId?.takeIf { isSteamInputHatchId(it) } ?: STEAM_INPUT_HATCH_ID
                    else tieredId(if (tierMode == HatchTierMode.AUTO_MINIMUM) lowestTier(kind, 1) else determineHatchTier(tier, tierMode), kind.idSuffix)
                amount = if (exact) count else Math.max(part!!.amount, count)
            }
            if (!exact || amount > 0) list.add(named(id, amount))
        }

        fun appendHelixes(helixes: Map<ThreadingHelix, Int>): Int {
            var total = 0
            for ((helix, count) in helixes) {
                if (count <= 0) continue
                total += count
                list.add(StructurePart(helix.id, helix.englishName, count, Category.COIL))
            }
            return total
        }

        /** Adds the hatches and buses the recipe needs that the structure did not list. */
        fun addMissingParts(baseHatchCount: Int) {
            if (handledEnergyHatch == OFF && !placeSteamOrEquippedEnergy() && baseHatchCount == 0 && !node.isGenerator && node.energyType != Energy.NONE
                && node.energyType != Energy.KINETIC_SU) {
                list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), if (dualLowerTierEnergyHatches == ON) 2 else 1))
            }
            for (kind in IoKind.entries) { if (kind !in handled && needed.getValue(kind) > 0 && kind !in custom) addIoPart(kind, null) }
            if (handledMaint == OFF && isSteam == OFF && (equippedMaint?.itemIcon != null || (baseHatchCount == 0 && node.energyType != Energy.NONE))) {
                list.add(maintenancePart(equippedMaint, 1))
            }
        }
    }

    /** One part per distinct item, counting how many of the addons use it. */
    fun appendCounted(list: MutableList<StructurePart>, addons: List<CoreCatalogAddon>) {
        val counts = LinkedHashMap<ResourceLocation, Int>()
        val names = HashMap<ResourceLocation, String>()
        for (h in addons) {
            val icon = h.itemIcon ?: continue
            counts.merge(icon, 1) { a, b -> a + b }
            names[icon] = h.name
        }
        counts.forEach { (icon, count) -> list.add(StructurePart(icon, names[icon], count, Category.HATCH_BUS)) }
    }

    fun appendMCFModuleParts(node: CoreModelNode, list: List<StructurePart>): List<StructurePart> {
        val result = ArrayList(list)
        if (result.none { CompatGregtechCombustion.START_MCF == it.itemId }) {
            result.add(0, StructurePart(CompatGregtechCombustion.START_MCF, "Modular Combustion Frame", 1, Category.CONTROLLER))
        }
        val laserTier = CompatGregtechCombustion.getLaserHatchRecommendation(CompatGregtechCombustion.computeMCFTotalPower(node)).tier
        result.add(StructurePart(tieredId(laserTier, "_laser_source_hatch"), laserTier.name + " Laser Source Hatch", 1, Category.HATCH_BUS))
        for (slot in CompatGregtechMultiblocks.Mcf.SlotConfig.readFromNode(node).activeSlots) {
            val type = slot.moduleType
            val moduleDef = CoreCatalogParts.Structures.getStructure(type.machineId)
            if (moduleDef != null) {
                // The module's own parts, with its controller in front when the structure did not list it.
                val hasController = moduleDef.parts.any { it.category == Category.CONTROLLER || moduleDef.controllerId == it.itemId }
                result.addAll(moduleDef.parts)
                if (!hasController) result.add(0, StructurePart(moduleDef.controllerId, moduleDef.controllerName ?: type.displayName, 1, Category.CONTROLLER))
                continue
            }
            result.add(StructurePart(type.machineId, type.displayName + " Controller", 1, Category.CONTROLLER))
            val inputHatch = named(tieredId(type.tier, "_input_hatch"), 2)
            result.add(inputHatch)
            if (slot.oxidizerBoosted == ON) result.add(StructurePart(inputHatch.itemId, inputHatch.displayName, 1, Category.HATCH_BUS))
        }
        return result
    }

    /** The GTCEu item `<tier><suffix>`, e.g. `gtceu:hv_input_bus`; no tier means LV. */
    fun tieredId(tier: Voltage, suffix: String): ResourceLocation = id("gtceu:" + lower(tier.name) + suffix)!!
    fun resolveEnergyHatchId(tier: Voltage, dualLowerTier: Toggle) =
        tieredId(if (dualLowerTier == ON && tier.ordinal > 0) Voltage.getByIndex(tier.ordinal - 1) else tier, "_energy_input_hatch")

    fun isReplaceableCasing(itemId: ResourceLocation?): Boolean {
        if (itemId == null) return false
        val path = lower(itemId.path)
        return !has(path, "pipe", "frame", "glass", "gearbox", "firebox", "coil", "filter", "grate", "muffler", "rotor", "turbine")
            && has(path, "casing", "wall", "plating", "hull")
    }
}
