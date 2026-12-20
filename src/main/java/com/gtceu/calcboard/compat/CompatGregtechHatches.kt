package com.gtceu.calcboard.compat
import com.gtceu.calcboard.compat.CompatGregtechAddons.EnergyHatch.Direction
import com.gtceu.calcboard.compat.CompatGregtechAddons.EnergyHatch.Kind
import com.gtceu.calcboard.compat.CompatGregtechAddons.Hatch.HatchType
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogParts.Category
import com.gtceu.calcboard.core.CoreCatalogParts.HatchTierMode
import com.gtceu.calcboard.core.CoreCatalogParts.StructureDef
import com.gtceu.calcboard.core.CoreCatalogParts.StructurePart
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.ThreadingHelix
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.hasWord
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.lower
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.EnumMap
import java.util.EnumSet
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Predicate
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraft.world.level.block.Block
import net.minecraftforge.registries.ForgeRegistries
object CompatGregtechHatches {
    val GT_REGISTRIES = Reflect.cls("com.gregtechceu.gtceu.api.registry.GTRegistries")
    val HOLDER_CLS = Reflect.cls("com.gregtechceu.gtceu.api.machine.IMachineBlockEntity")
    @Volatile var holder: Any? = null
    /** GTCEu's machine registry; null without GTCEu. */
    fun machines() = Reflect.getStatic(GT_REGISTRIES, "MACHINES")

    /** A machine holder that answers zero/false/null, to build machines off-world and read their stats. */
    fun dummyHolder(): Any? {
        holder?.let { return it }
        if (HOLDER_CLS == null) return null
        synchronized(CompatGregtechHatches::class.java) {
            if (holder == null) {
                try {
                    holder = Proxy.newProxyInstance(HOLDER_CLS.classLoader, arrayOf(HOLDER_CLS)) { _, method, _ ->
                        when (method.returnType) {
                            Boolean::class.javaPrimitiveType -> false
                            Int::class.javaPrimitiveType, Byte::class.javaPrimitiveType, Short::class.javaPrimitiveType -> 0
                            Long::class.javaPrimitiveType -> 0L
                            Float::class.javaPrimitiveType -> 0f
                            Double::class.javaPrimitiveType -> 0.0
                            else -> null
                        }
                    }
                } catch (ignored: IllegalArgumentException) {} catch (ignored: SecurityException) {}
            }
        }
        return holder
    }

    /** Hands every GTCEu machine definition to process; true when it accepted any. */
    fun scanMachineRegistry(process: Predicate<Any>): Boolean {
        var foundAny = false
        (machines() as? Iterable<*>)?.forEach { if (it != null && process.test(it)) foundAny = true }
        return foundAny
    }

    /** "lv_input_hatch" becomes "Lv Input Hatch". */
    fun formatDisplayName(id: ResourceLocation) = id.path.split("_").filter { it.isNotEmpty() }.joinToString(" ") { it[0].uppercaseChar() + it.substring(1) }

    object EnergyHatches {
        val STATS_CACHE = ConcurrentHashMap<ResourceLocation, EnergyHatchStats>()
        /** Cached for ids that are not energy hatches. */
        val NULL_STATS = EnergyHatchStats(Voltage.ULV, 0, Kind.NORMAL, Direction.INPUT)

        /** Every GTCEu and Star Technology energy hatch id with its tier, amps and kind, for when GTCEu can't be asked. */
        val KNOWN_HATCH_SPECS = HashMap<ResourceLocation, EnergyHatchStats>().apply {
            fun add(key: String, stats: EnergyHatchStats) { this[id(key)!!] = stats }
            for (tier in Voltage.entries) {
                val t = "gtceu:" + lower(tier.name)
                for (out in Direction.entries) {
                    val dir = if (out == Direction.OUTPUT) "output" else "input"
                    val laser = if (out == Direction.OUTPUT) "source" else "target"
                    add("${t}_energy_${dir}_hatch", EnergyHatchStats(tier, 2, Kind.NORMAL, out))
                    for (amp in intArrayOf(4, 16)) add("${t}_energy_${dir}_hatch_${amp}a", EnergyHatchStats(tier, amp, Kind.NORMAL, out))
                    add("${t}_substation_${dir}_hatch_64a", EnergyHatchStats(tier, 64, Kind.SUBSTATION, out))
                    add("${t}_laser_${laser}_hatch", EnergyHatchStats(tier, 256, Kind.LASER, out))
                    for (amp in intArrayOf(256, 1024, 4096)) {
                        val stats = EnergyHatchStats(tier, amp, Kind.LASER, out)
                        add("${t}_laser_${laser}_hatch_${amp}a", stats)
                        add("${t}_${amp}a_laser_${laser}_hatch", stats)
                    }
                }
                for (amp in intArrayOf(64, 256, 1024, 4096, 16384)) {
                    val dream = EnergyHatchStats(tier, amp, Kind.NORMAL, Direction.INPUT)
                    val prefix = "start_core:" + lower(tier.name) + "_" + amp + "a_dream_link"
                    add(prefix + "_energy_hatch", dream)
                    add(prefix + "_hatch", dream)
                }
            }
        }

        val LASER_PART_NAMES = setOf("LaserHatchPartMachine", "LaserTargetHatchPartMachine", "LaserSourceHatchPartMachine", "SubstationLaserTargetPartMachine")
        val ENERGY_HATCH_PART_CLS = Reflect.cls("com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine")
        val LASER_HATCH_PART_CLS = Reflect.cls("com.gregtechceu.gtceu.common.machine.multiblock.part.LaserHatchPartMachine")
        val PART_ABILITY_CLS = Reflect.cls("com.gregtechceu.gtceu.api.machine.multiblock.PartAbility")
        val ABILITY_INPUT_ENERGY = Reflect.getStatic(PART_ABILITY_CLS, "INPUT_ENERGY")
        val ABILITY_SUBSTATION_INPUT_ENERGY = Reflect.getStatic(PART_ABILITY_CLS, "SUBSTATION_INPUT_ENERGY")
        val ABILITY_INPUT_LASER = Reflect.getStatic(PART_ABILITY_CLS, "INPUT_LASER")
        val ABILITY_OUTPUT_ENERGY = Reflect.getStatic(PART_ABILITY_CLS, "OUTPUT_ENERGY")
        val ABILITY_SUBSTATION_OUTPUT_ENERGY = Reflect.getStatic(PART_ABILITY_CLS, "SUBSTATION_OUTPUT_ENERGY")
        val ABILITY_OUTPUT_LASER = Reflect.getStatic(PART_ABILITY_CLS, "OUTPUT_LASER")
        @JvmRecord data class EnergyHatchStats(val tier: Voltage, val amperage: Int, val kind: Kind, val direction: Direction)
        fun hatchAddon(id: ResourceLocation, name: String, stats: EnergyHatchStats) = CompatGregtechAddons.EnergyHatch(id.toString(), name, formatHatchDescription(stats), id, stats.tier, stats.amperage, stats.kind, stats.direction)
        fun addIfAbsent(collector: MutableList<CoreCatalogAddon>, addon: CoreCatalogAddon) { if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon) }

        /** From GTCEu's machine registry and the item registry; the default set fills in when inputs or dynamos are missing. */
        fun discoverGTCEuEnergyHatches(collector: MutableList<CoreCatalogAddon>) {
            val registrySuccess = scanMachineRegistry { processMachineDefHatch(it, collector) } or scanHatchesFromItemRegistry(collector)
            if (!registrySuccess || Direction.entries.any { d -> collector.none { it is CompatGregtechAddons.EnergyHatch && it.direction == d } }) { for (d in Direction.entries) registerDefaultHatches(collector, d) }
        }

        fun processMachineDefHatch(machineDef: Any, collector: MutableList<CoreCatalogAddon>): Boolean {
            val id = Reflect.call(machineDef, "getId") as? ResourceLocation ?: return false
            val stats = extractStatsFromMachineDef(machineDef, id) ?: return false
            val asItem = (Reflect.call(machineDef, "asItem") as? Item)?.takeIf { it !== Items.AIR } ?: (if (ForgeRegistries.ITEMS != null) item(id) else null)?.takeIf { it !== Items.AIR }
            val stack = asItem?.let { ItemStack(it) }
            val addon = hatchAddon(id, stack?.takeIf { !it.isEmpty }?.hoverName?.string ?: formatDisplayName(id), stats)
            if (stack != null) addon.setItemStackSample(stack)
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
                addon.setItemStackSample(stack)
                addon.discoverySource = "Item Registry [$id]"
                if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) {
                    collector.add(addon)
                    foundAny = true
                }
            }
            return foundAny
        }

        fun resolveStatsForItem(item: Item, id: ResourceLocation): EnergyHatchStats? {
            (item as? BlockItem)?.block?.let { Reflect.call(it, "getDefinition") ?: Reflect.call(it, "getMachineDefinition") }?.let { extractStatsFromMachineDef(it, id) }?.let {
                STATS_CACHE[id] = it
                return it
            }
            return getEnergyHatchStats(id)
        }

        fun formatHatchDescription(stats: EnergyHatchStats) = fmt("%s (%s, %,dA)", if (stats.direction == Direction.OUTPUT) (if (stats.kind == Kind.LASER) "Laser Source Output" else "Dynamo Output Hatch") else (if (stats.kind == Kind.LASER) "Laser Target Input" else "Energy Input Hatch"), stats.tier.name, stats.amperage)

        /** Puts in the tier's plain 2A energy input (or, on a generator, dynamo) hatch in place of the current ones. */
        fun installDefaultEnergyHatch(node: CoreModelNode?, targetTier: Voltage?): Boolean {
            if (node == null || targetTier == null || !node.isMultiblock) return false
            if (!EnergyCalculator.requiresEnergyHatch(node)) return false
            node.addons.removeIf { it.category === CoreCatalogAddon.Category.ENERGY_HATCH }
            val isDynamo = node.isGenerator
            val hatchId = id("gtceu:" + lower(targetTier.name) + (if (isDynamo) "_energy_output_hatch" else "_energy_input_hatch")) ?: return false
            val amp = getEnergyHatchStats(hatchId)?.amperage ?: 2
            CompatGregtechAddons.Lifecycle.onAddonInstalled(node, hatchAddon(hatchId, targetTier.name + (if (isDynamo) " Dynamo Hatch (" else " Energy Input Hatch (") + amp + "A)", EnergyHatchStats(targetTier, amp, Kind.NORMAL, if (isDynamo) Direction.OUTPUT else Direction.INPUT)))
            node.targetTier = targetTier
            node.markOverclockDirty()
            return true
        }

        /** GTCEu's energy, substation and laser hatches for every tier they exist at. */
        fun registerDefaultHatches(collector: MutableList<CoreCatalogAddon>, direction: Direction) {
            val dir = if (direction == Direction.OUTPUT) "output" else "input"
            val labelBase = if (direction == Direction.OUTPUT) "Dynamo Hatch" else "Energy Input Hatch"
            for (tier in Voltage.entries) addIfAbsent(collector, hatchAddon(id("gtceu:" + lower(tier.name) + "_energy_" + dir + "_hatch")!!, tier.name + " " + labelBase + " (2A)", EnergyHatchStats(tier, 2, Kind.NORMAL, direction)))
            for (amp in intArrayOf(4, 16)) {
                for (tier in Voltage.entries) { if (tier >= Voltage.EV) addIfAbsent(collector, hatchAddon(id("gtceu:" + lower(tier.name) + "_energy_" + dir + "_hatch_" + amp + "a")!!, tier.name + " " + amp + "A " + labelBase, EnergyHatchStats(tier, amp, Kind.NORMAL, direction))) }
            }
            val subLabel = if (direction == Direction.OUTPUT) "64A Substation Dynamo Hatch" else "64A Substation Input Hatch"
            for (tier in Voltage.entries) { if (tier >= Voltage.IV) addIfAbsent(collector, hatchAddon(id("gtceu:" + lower(tier.name) + "_substation_" + dir + "_hatch_64a")!!, tier.name + " " + subLabel, EnergyHatchStats(tier, 64, Kind.SUBSTATION, direction))) }
            val kind = if (direction == Direction.OUTPUT) "source" else "target"
            val label = if (direction == Direction.OUTPUT) "Laser Source Hatch" else "Laser Target Hatch"
            for (tier in Voltage.entries) {
                if (tier < Voltage.IV) continue
                val tierLower = lower(tier.name)
                for (amp in intArrayOf(256, 1024, 4096)) {
                    val name = fmt("%s %,dA %s", tier.name, amp, label)
                    val stats = EnergyHatchStats(tier, amp, Kind.LASER, direction)
                    addIfAbsent(collector, hatchAddon(id("gtceu:" + tierLower + "_laser_" + kind + "_hatch_" + amp + "a")!!, name, stats))
                    addIfAbsent(collector, hatchAddon(id("gtceu:" + tierLower + "_" + amp + "a_laser_" + kind + "_hatch")!!, name, stats))
                }
            }
        }

        /** Asks GTCEu first, then the known list; the answer, even "not a hatch", is cached. */
        fun getEnergyHatchStats(id: ResourceLocation): EnergyHatchStats? = STATS_CACHE.getOrPut(id) { Reflect.call(machines(), "get", id)?.let { extractStatsFromMachineDef(it, id) } ?: KNOWN_HATCH_SPECS[id] ?: NULL_STATS }.takeIf { it !== NULL_STATS }

        /** Reads an energy hatch from its abilities and a throwaway machine, then the known list. Null if not one. */
        fun extractStatsFromMachineDef(def: Any, id: ResourceLocation?): EnergyHatchStats? {
            val block = Reflect.call(def, "getBlock") as? Block ?: Reflect.call(def, "get") as? Block
            val inEnergy = isAbilityApplicable(ABILITY_INPUT_ENERGY, block)
            val inSub = isAbilityApplicable(ABILITY_SUBSTATION_INPUT_ENERGY, block)
            val inLaser = isAbilityApplicable(ABILITY_INPUT_LASER, block)
            val outEnergy = isAbilityApplicable(ABILITY_OUTPUT_ENERGY, block)
            val outSub = isAbilityApplicable(ABILITY_SUBSTATION_OUTPUT_ENERGY, block)
            val outLaser = isAbilityApplicable(ABILITY_OUTPUT_LASER, block)
            val matchedAbility = inEnergy || inSub || inLaser || outEnergy || outSub || outLaser
            val machine = dummyHolder()?.let { Reflect.call(def, "createMetaMachine", it) ?: Reflect.call(def, "createMachine", it) }
            val simpleName = (machine ?: def).javaClass.simpleName
            val isLaserClass = Reflect.`is`(LASER_HATCH_PART_CLS, machine) || LASER_PART_NAMES.contains(simpleName)
            val isEnergyPartClass = Reflect.`is`(ENERGY_HATCH_PART_CLS, machine) || isLaserClass || simpleName == "EnergyHatchPartMachine" || simpleName == "SubstationLaserTarget"
            val knownSpec = id?.let { KNOWN_HATCH_SPECS[it] }
            if (!matchedAbility && !isEnergyPartClass && knownSpec == null) return null
            // The part's IO direction, from getIo() or its io field, before the isExport-like methods.
            val isDynamo = if (matchedAbility) outEnergy || outSub || outLaser else simpleName == "LaserSourceHatchPartMachine" || (((Reflect.call(machine, "getIo") as? Enum<*>) ?: (Reflect.get(machine, "io") as? Enum<*>))?.let { it.name == "OUT" } ?: ((machine != null && extractBoolean(machine, "isExport", "isOutput", "isDynamo")) || knownSpec?.direction == Direction.OUTPUT))
            val isLaser = inLaser || outLaser || isLaserClass || knownSpec?.kind == Kind.LASER
            val isSubstation = inSub || outSub || simpleName == "SubstationLaserTargetPartMachine" || simpleName == "SubstationLaserTarget" || knownSpec?.kind == Kind.SUBSTATION
            var tierInt = extractTierIndex(def)
            if (tierInt < 0 && machine != null) tierInt = extractTierIndex(machine)
            // Amperage from the machine, its definition or the known list, else 256A laser / 64A substation / 2A.
            val amp = machine?.let { m -> extractInt(m, "getAmperage", "getMaxAmperage", "getAmps", "getInAmperage", "getOutAmperage").takeIf { it > 0 } ?: extractAmperageFromFields(m) }?.takeIf { it > 0 } ?: extractInt(def, "getAmperage", "getMaxAmperage", "getAmps").takeIf { it > 0 } ?: knownSpec?.amperage?.takeIf { it > 0 } ?: if (isLaser) 256 else if (isSubstation) 64 else 2
            return EnergyHatchStats(Voltage.entries.getOrNull(tierInt) ?: knownSpec?.tier ?: Voltage.LV, amp, if (isLaser) Kind.LASER else if (isSubstation) Kind.SUBSTATION else Kind.NORMAL, if (isDynamo) Direction.OUTPUT else Direction.INPUT)
        }

        fun extractTierIndex(target: Any) = (Reflect.call(target, "getTier") as? Number)?.toInt() ?: -1
        /** The amperage or maxAmperage field, else the amps of the energyContainer or buffer field. */
        fun extractAmperageFromFields(machine: Any) = arrayOf("amperage", "maxAmperage").firstNotNullOfOrNull { (Reflect.get(machine, it) as? Number)?.toInt()?.takeIf { n -> n > 0 } } ?: arrayOf("energyContainer", "buffer").firstNotNullOfOrNull { extractInt(Reflect.get(machine, it), "getInputAmperage", "getOutputAmperage", "getAmperage").takeIf { n -> n > 0 } } ?: 0
        fun isAbilityApplicable(ability: Any?, block: Block?) = block != null && Reflect.call(ability, "isApplicable", block) == true

        fun parseEnergyHatch(stack: ItemStack?, id: ResourceLocation?): CoreCatalogAddon? {
            if (id == null) return null
            val sample = stack?.takeIf { !blank(it) }
            val stats = (if (sample != null) resolveStatsForItem(sample.item, id) else getEnergyHatchStats(id)) ?: return null
            val addon = hatchAddon(id, sample?.hoverName?.string ?: formatDisplayName(id), stats)
            if (sample != null) addon.setItemStackSample(sample)
            return addon
        }

        /** The first of the named no-argument methods that returns a positive number. */
        fun extractInt(target: Any?, vararg methodNames: String) = methodNames.firstNotNullOfOrNull { (Reflect.call(target, it) as? Number)?.toInt()?.takeIf { n -> n > 0 } } ?: 0
        /** The first of the named no-argument methods that returns a boolean. */
        fun extractBoolean(target: Any?, vararg methodNames: String) = methodNames.firstNotNullOfOrNull { Reflect.call(target, it) as? Boolean } ?: false
    }

    /** Voltage tiers, overclock limits and energy capacity from a GTCEu machine's energy hatches. */
    object EnergyCalculator {
        fun energyHatches(node: CoreModelNode) = node.addons.filterIsInstance<CompatGregtechAddons.EnergyHatch>()

        /** The structure's energy hatch slots, else 2; one on a turbine or combustion engine, none on a steam multiblock. */
        fun getMaxAllowedEnergyHatches(node: CoreModelNode?): Int {
            if (node == null || !node.isMultiblock) return 1
            if (node.isGenerator && (node.isTurbine || CompatGregtechCombustion.isCombustionFamily(node))) return 1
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
        fun getPrimaryEnergyHatchTier(node: CoreModelNode?): Voltage? {
            if (node == null) return null
            val hatches = energyHatches(node)
            if (hatches.isEmpty()) return null
            if (hatches.size == 2 && getMaxAllowedEnergyHatches(node) >= 2 && hatches[0].tier == hatches[1].tier) {
                val base = hatches[0].tier
                return if (base < Voltage.MAX) Voltage.getByIndex(base.ordinal + 1) else base
            }
            return maxOf(Voltage.ULV, hatches.maxOf { it.tier })
        }

        fun requiresEnergyHatch(node: CoreModelNode?): Boolean {
            if (node == null || !node.isMultiblock || node.isModule) return false
            if (node.isTurbine || CompatGregtechTurbines.isTurbine(node) || node.isFusion || CompatGregtechHardware.Fusion.isFusion(node)) return false
            if (node.energyType != CoreModelTypes.Energy.ELECTRIC_EU) return false
            if (CompatGregtechPower.Boilers.isBoilerRecipe(node) || CompatGregtechCombustion.isCombustionFamily(node)) return false
            return !node.steamMode.isSteam && !CoreCatalogMultiblocks.isSteamMultiblock(node)
        }

        /** The machine runs at its hatches' tier (or its recipe tier without hatches); a turbine's dynamo follows them too. */
        fun updateNodeTierFromEnergyHatches(node: CoreModelNode?) {
            if (node == null) return
            val hatchTier = getPrimaryEnergyHatchTier(node)
            node.targetTier = hatchTier ?: node.recipeTier
            if (hatchTier == null || !CompatGregtechTurbines.isTurbine(node)) return
            val hatches = energyHatches(node)
            CompatGregtechTurbines.setDynamoTier(node, hatches[0].tier)
            CompatGregtechTurbines.setDynamoAmperage(node, hatches.sumOf { it.amperage })
        }

        /** With a parallel hatch on a machine set above its recipe tier: the tier it runs at, else null. */
        fun parallelOverclockTier(node: CoreModelNode): Voltage? = node.targetTier?.takeIf { node.addons.any { a -> a is CompatGregtechAddons.ParallelHatch || a.category === CoreCatalogAddon.Category.PARALLEL } && it > node.recipeTier }

        /** Volts x amps over the hatches; without hatches, 16A at the machine tier for parallel machines. */
        fun getMaxEUtCapacity(node: CoreModelNode?): Long {
            if (node == null) return Long.MAX_VALUE
            val hatches = energyHatches(node)
            if (hatches.isNotEmpty()) return hatches.sumOf { it.tier.voltage * it.amperage }
            return parallelOverclockTier(node)?.let { it.voltage * 16L } ?: Long.MAX_VALUE
        }

        fun getOverclockVoltage(node: CoreModelNode?): Long {
            if (node == null) return Long.MAX_VALUE
            val hatches = energyHatches(node)
            if (hatches.isNotEmpty()) {
                val totalInputVoltage = hatches.sumOf { it.tier.voltage * it.amperage }
                val inputAmperage = hatches.sumOf { it.amperage.toLong() }
                return if (totalInputVoltage <= 1 || inputAmperage <= 1) totalInputVoltage else calculateEffectiveOverclockVoltage(totalInputVoltage, inputAmperage)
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
        fun hasEnergyHatch(node: CoreModelNode?) = node != null && node.addons.any { it is CompatGregtechAddons.EnergyHatch || it.category === CoreCatalogAddon.Category.ENERGY_HATCH }
    }

    object Hatches {
        val STATS_CACHE = ConcurrentHashMap<ResourceLocation, GTHatchStats>()
        data class GTHatchStats(val hatchType: HatchType, val tier: Voltage, val slotCapacity: Int, val tankCapacityMB: Long, val isME: Toggle, val abilities: Set<String>)

        /** Input/output buses and hatches from GTCEu's machine registry; the default set when none are found. */
        fun discoverGTCEuHatches(collector: MutableList<CoreCatalogAddon>) { if (!scanMachineRegistry { processMachineDefHatch(it, collector) } || collector.none { it.category === CoreCatalogAddon.Category.HATCH_BUS }) registerDefaultHatches(collector) }

        fun processMachineDefHatch(machineDef: Any, collector: MutableList<CoreCatalogAddon>): Boolean {
            val id = Reflect.call(machineDef, "getId") as? ResourceLocation ?: return false
            val stats = extractStatsFromMachineDef(machineDef, id) ?: return false
            val stack = (if (ForgeRegistries.ITEMS != null) item(id) else null)?.let { ItemStack(it) } ?: ItemStack.EMPTY
            val addon = CompatGregtechAddons.Hatch(id.toString(), if (!stack.isEmpty) stack.hoverName.string else formatDisplayName(id), formatHatchDescription(stats), id, stats.hatchType, stats.tier, stats.slotCapacity, stats.tankCapacityMB, stats.isME)
            addon.setAbilities(stats.abilities)
            addon.setItemStackSample(stack)
            addon.discoverySource = "GTCEu Machine Registry [$id]"
            if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon)
            return true
        }

        /** Kind, tier, size and abilities of a bus or hatch, from its id; null for anything else. */
        fun extractStatsFromMachineDef(machineDef: Any?, id: ResourceLocation?): GTHatchStats? {
            if (id == null) return null
            STATS_CACHE[id]?.let { return it }
            val path = lower(id.path)
            if (has(path, "energy", "substation", "laser_target", "laser_source", "maintenance")) return null
            val tier = Voltage.entries.firstOrNull { hasWord(path, lower(it.name)) } ?: Voltage.LV
            val isME = if (has(path, "me_", "ae2", "pattern")) Toggle.ON else Toggle.OFF
            val isSteam = path.contains("steam_")
            val abilities = LinkedHashSet<String>()
            machineDef?.javaClass?.methods?.forEach { m -> if (m.parameterCount == 0 && m.name.contains("Abilities")) extractAbilitiesFromObject(Reflect.call(machineDef, m.name), abilities) }
            val (type, slots, me) = when {
                isSteam && has(path, "input_bus", "import_bus") -> typed(abilities, HatchType.ITEM_INPUT, 4, Toggle.OFF, "STEAM_IMPORT_ITEMS")
                isSteam && has(path, "output_bus", "export_bus") -> typed(abilities, HatchType.ITEM_OUTPUT, 4, Toggle.OFF, "STEAM_EXPORT_ITEMS")
                isSteam && (has(path, "input_hatch", "fluid_import") || path == "steam_hatch") -> typed(abilities, HatchType.FLUID_INPUT, 1, Toggle.OFF, "STEAM_IMPORT_FLUIDS")
                isSteam && has(path, "output_hatch", "fluid_export") -> typed(abilities, HatchType.FLUID_OUTPUT, 1, Toggle.OFF, "STEAM_EXPORT_FLUIDS")
                isSteam -> null
                path.contains("dual") && has(path, "hatch", "bus") -> {
                    val dualSlots = if (path.contains("4x")) 4 else if (path.contains("9x")) 9 else if (path.contains("16x")) 16 else 4
                    if (has(path, "output", "export")) typed(abilities, HatchType.DUAL_OUTPUT, dualSlots, Toggle.OFF, "EXPORT_ITEMS", "EXPORT_FLUIDS") else typed(abilities, HatchType.DUAL_INPUT, dualSlots, Toggle.OFF, "IMPORT_ITEMS", "IMPORT_FLUIDS")
                }
                path.contains("pattern") -> typed(abilities, HatchType.ME_PATTERN_PROVIDER, 16, Toggle.ON, "IMPORT_ITEMS", "IMPORT_FLUIDS")
                has(path, "input_bus", "import_bus") -> typed(abilities, HatchType.ITEM_INPUT, getBusSlotCount(tier), isME, "IMPORT_ITEMS")
                has(path, "output_bus", "export_bus") -> typed(abilities, HatchType.ITEM_OUTPUT, getBusSlotCount(tier), isME, "EXPORT_ITEMS")
                has(path, "input_hatch", "fluid_import") -> typed(abilities, HatchType.FLUID_INPUT, extractMultiHatchSlots(path), isME, "IMPORT_FLUIDS")
                has(path, "output_hatch", "fluid_export") -> typed(abilities, HatchType.FLUID_OUTPUT, extractMultiHatchSlots(path), isME, "EXPORT_FLUIDS")
                else -> null
            } ?: return null
            val baseTank = if (isSteam) (if (has(path, "hp_", "high_pressure")) 16000L else 8000L) else tankPerSlotMB(tier, if (type == HatchType.FLUID_INPUT || type == HatchType.FLUID_OUTPUT) slots else 1)
            return GTHatchStats(type, tier, slots, if (type.isFluid == Toggle.ON) baseTank * slots else 0L, me, Collections.unmodifiableSet(abilities)).also { STATS_CACHE[id] = it }
        }

        /** The hatch kind, slots and ME flag; fills in the default abilities when GTCEu gave none. */
        fun typed(abilities: MutableSet<String>, type: HatchType, slots: Int, isME: Toggle, vararg defaultAbilities: String): Triple<HatchType, Int, Toggle> {
            if (abilities.isEmpty()) abilities.addAll(defaultAbilities)
            return Triple(type, slots, isME)
        }

        /** Ability names from enums, lists, arrays, objects with a name, or words like IMPORT/EXPORT in their text. */
        fun extractAbilitiesFromObject(obj: Any?, abilities: MutableSet<String>) {
            when (obj) {
                null -> {}
                is Enum<*> -> abilities.add(obj.name.uppercase())
                is Iterable<*> -> for (each in obj) extractAbilitiesFromObject(each, abilities)
                is Array<*> -> for (each in obj) extractAbilitiesFromObject(each, abilities)
                else -> {
                    for (mName in arrayOf("getName", "name")) {
                        Reflect.call(obj, mName)?.let {
                            abilities.add(it.toString().trim().uppercase())
                            return
                        }
                    }
                    for (token in obj.toString().uppercase().split(Regex("[,\\s\\[\\]()]+"))) { if (token.isNotBlank() && has(token, "IMPORT", "EXPORT", "STEAM", "ENERGY", "MAINTENANCE", "PARALLEL")) abilities.add(token) }
                }
            }
        }

        /** GTCEu's ItemBusPartMachine.getInventorySize: (1 + tier, at most 9) squared: ULV 1, LV 4 ... UHV+ 100. */
        @JvmStatic fun getBusSlotCount(tier: Voltage?) = if (tier == null) 1 else (1 + Math.min(9, tier.ordinal)).let { it * it }
        /** GTCEu's FluidHatchPartMachine.getTankCapacity: a 1x/4x/9x tank is 8000/2000/1000 mB, doubled per tier to UHV. */
        @JvmStatic fun tankPerSlotMB(tier: Voltage, tanks: Int) = (if (tanks >= 9) 1000L else if (tanks >= 4) 2000L else 8000L) shl Math.min(9, tier.ordinal)
        fun extractMultiHatchSlots(path: String) = if (has(path, "16x", "hexadecatuple")) 16 else if (has(path, "9x", "nonuple")) 9 else if (has(path, "4x", "quad")) 4 else 1

        fun formatHatchDescription(stats: GTHatchStats): String {
            if (listOf("STEAM_IMPORT_ITEMS", "STEAM_EXPORT_ITEMS", "STEAM_IMPORT_FLUIDS", "STEAM_EXPORT_FLUIDS").any { it in stats.abilities }) { return if (stats.hatchType.isFluid == Toggle.ON) fmt("Steam Fluid Hatch (%,d mB)", stats.tankCapacityMB) else fmt("Steam Item Bus (%d Slots)", stats.slotCapacity) }
            if (stats.isME == Toggle.ON) return "ME Automation Hatch (" + stats.slotCapacity + " Slots)"
            return if (stats.hatchType.isFluid == Toggle.ON) fmt("%s Fluid Hatch (%dx, %,d mB)", stats.tier.name, stats.slotCapacity, stats.tankCapacityMB) else fmt("%s Item Bus (%d Slots)", stats.tier.name, stats.slotCapacity)
        }

        /** Steam, per-tier, 4x/9x (from EV) and ME buses and hatches. */
        fun registerDefaultHatches(collector: MutableList<CoreCatalogAddon>) {
            steamPart(collector, "", Toggle.ON, Side.INPUT)
            steamPart(collector, "", Toggle.ON, Side.OUTPUT)
            steamPart(collector, "", Toggle.OFF, Side.INPUT)
            for (bus in Toggle.entries) {
                for (side in Side.entries) { for (prefix in arrayOf("lp_", "hp_")) steamPart(collector, prefix, bus, side) }
            }
            registerDefaultHatch(collector, "gtceu:steam_hatch", "Steam Input Hatch", "Steam Fluid Hatch (16,000 mB)", HatchType.FLUID_INPUT, Voltage.ULV, 1, 16000L, Toggle.OFF, "STEAM_IMPORT_FLUIDS")
            for (tier in Voltage.entries) {
                val id = "gtceu:" + lower(tier.name)
                val name = tier.name
                val busSlots = getBusSlotCount(tier)
                registerDefaultHatch(collector, id + "_input_bus", "$name Input Bus", "$name Input Bus ($busSlots Slots)", HatchType.ITEM_INPUT, tier, busSlots, 0L, Toggle.OFF, "IMPORT_ITEMS")
                registerDefaultHatch(collector, id + "_output_bus", "$name Output Bus", "$name Output Bus ($busSlots Slots)", HatchType.ITEM_OUTPUT, tier, busSlots, 0L, Toggle.OFF, "EXPORT_ITEMS")
                for (n in intArrayOf(1, 4, 9)) {
                    if (n > 1 && tier < Voltage.EV) continue
                    val suffix = if (n == 1) "" else "_" + n + "x"
                    val sizeLabel = if (n == 1) "" else n.toString() + "x "
                    val tank = tankPerSlotMB(tier, n) * n
                    registerDefaultHatch(collector, id + "_input_hatch" + suffix, "$name ${sizeLabel}Input Hatch", fmt("%s %sInput Hatch (%dx, %,d mB)", name, sizeLabel, n, tank), HatchType.FLUID_INPUT, tier, n, tank, Toggle.OFF, "IMPORT_FLUIDS")
                    registerDefaultHatch(collector, id + "_output_hatch" + suffix, "$name ${sizeLabel}Output Hatch", fmt("%s %sOutput Hatch (%dx, %,d mB)", name, sizeLabel, n, tank), HatchType.FLUID_OUTPUT, tier, n, tank, Toggle.OFF, "EXPORT_FLUIDS")
                }
            }
            registerDefaultHatch(collector, "gtceu:me_dual_input_hatch", "ME Dual Input Hatch", "ME Integrated Item & Fluid Input Hatch (16 Slots)", HatchType.DUAL_INPUT, Voltage.IV, 16, 10000000L, Toggle.ON, "IMPORT_ITEMS", "IMPORT_FLUIDS")
            registerDefaultHatch(collector, "gtceu:me_pattern_provider_hatch", "ME Pattern Provider Hatch", "AE2 Direct Pattern Automation Interface", HatchType.ME_PATTERN_PROVIDER, Voltage.IV, 36, 10000000L, Toggle.ON, "IMPORT_ITEMS", "IMPORT_FLUIDS")
        }

        /** A steam bus (4 slots) or hatch (8000 mB low pressure, else 16000 mB); prefix is "", "lp_" or "hp_". */
        fun steamPart(collector: MutableList<CoreCatalogAddon>, prefix: String, bus: Toggle, side: Side) {
            val dir = if (side == Side.INPUT) "Input" else "Output"
            val label = (if (prefix.isEmpty()) "" else prefix.substring(0, 2).uppercase() + " ") + "Steam " + dir + (if (bus == Toggle.ON) " Bus" else " Hatch")
            val id = "gtceu:" + prefix + "steam_" + lower(dir) + (if (bus == Toggle.ON) "_bus" else "_hatch")
            if (bus == Toggle.ON) { registerDefaultHatch(collector, id, label, "Steam Item Bus (4 Slots)", if (side == Side.INPUT) HatchType.ITEM_INPUT else HatchType.ITEM_OUTPUT, Voltage.ULV, 4, 0L, Toggle.OFF, if (side == Side.INPUT) "STEAM_IMPORT_ITEMS" else "STEAM_EXPORT_ITEMS") }
            else {
                val tank = if (prefix == "lp_") 8000L else 16000L
                registerDefaultHatch(collector, id, label, fmt("Steam Fluid Hatch (%,d mB)", tank), if (side == Side.INPUT) HatchType.FLUID_INPUT else HatchType.FLUID_OUTPUT, Voltage.ULV, 1, tank, Toggle.OFF, if (side == Side.INPUT) "STEAM_IMPORT_FLUIDS" else "STEAM_EXPORT_FLUIDS")
            }
        }

        fun registerDefaultHatch(collector: MutableList<CoreCatalogAddon>, idStr: String, name: String, desc: String, hatchType: HatchType, tier: Voltage, slotCapacity: Int, tankCapacityMB: Long, isME: Toggle, vararg abilities: String) {
            val rl = id(idStr)
            val hatch = CompatGregtechAddons.Hatch(rl.toString(), name, desc, rl, hatchType, tier, slotCapacity, tankCapacityMB, isME)
            hatch.setAbilities(abilities.toList())
            if (!CompatGregtechAddons.Crawler.containsAddonId(collector, hatch.id)) collector.add(hatch)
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
        ITEM_IN("_input_bus", "STEAM_IMPORT_ITEMS", "item_input_slot_deficit"), ITEM_OUT("_output_bus", "STEAM_EXPORT_ITEMS", "item_slot_deficit"), FLUID_IN("_input_hatch", "STEAM_IMPORT_FLUIDS", "fluid_input_slot_deficit"), FLUID_OUT("_output_hatch", "STEAM_EXPORT_FLUIDS", "fluid_slot_deficit");
        val isBus get() = this == ITEM_IN || this == ITEM_OUT
        /** How many slots of this kind the node's recipe has. */
        fun recipeSlots(node: CoreModelNode) = (if (this == ITEM_IN || this == FLUID_IN) node.inputs else node.outputs).count { if (isBus) it.isItem else it.isFluid }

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
    fun named(id: ResourceLocation, amount: Int) = StructurePart(id, CoreCatalogParts.Names.resolve(id, CoreCatalogParts.Structures.formatMachineName(id.path)), amount, Category.HATCH_BUS)
    fun addonPart(addon: CoreCatalogAddon, amount: Int) = StructurePart(addon.itemIcon, addon.getName(), amount, Category.HATCH_BUS)
    fun steamInputHatch() = StructurePart(STEAM_INPUT_HATCH_ID, CoreCatalogParts.Names.resolve(STEAM_INPUT_HATCH_ID, "Steam Input Hatch"), 1, Category.HATCH_BUS)
    fun maintenancePart(equippedMaint: CoreCatalogAddon?, amount: Int) = if (equippedMaint?.itemIcon != null) addonPart(equippedMaint, amount) else StructurePart(MAINTENANCE_HATCH_ID, CoreCatalogParts.Names.resolve(MAINTENANCE_HATCH_ID, "Maintenance Hatch"), amount, Category.HATCH_BUS)

    fun isSteamMachine(node: CoreModelNode, def: StructureDef?): Boolean {
        if (node.steamMode.isSteam || CoreCatalogMultiblocks.isSteamMultiblock(node) || CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon) || CoreCatalogMultiblocks.isSteamMultiblock(node.multiblockWorkstation)) return true
        if (def == null) return false
        if (CoreCatalogMultiblocks.isSteamMultiblock(def.controllerId) || def.supportsAbility("STEAM") || IoKind.entries.any { def.supportsAbility(it.steamAbility) }) return true
        return def.parts.any { isSteamInputHatchId(it.itemId) || isSteamBusId(it.itemId) }
    }

    fun resolveGTMultiblockParts(node: CoreModelNode?, dualLowerTierEnergyHatches: Toggle?, tierMode: HatchTierMode?): List<StructurePart> {
        if (node == null) return listOf()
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
            for (kind in IoKind.of(gh.hatchType)) { if (!(isDT && kind == IoKind.FLUID_OUT)) req[kind] = Math.max(1, 1 + Math.max(0, req.getValue(kind) - gh.slotCapacity)) }
        }
        val def = (listOf(machineId) + node.availableWorkstations).firstNotNullOfOrNull { CoreCatalogParts.Structures.getMatchingStructure(it, req.getValue(IoKind.FLUID_OUT), req.getValue(IoKind.ITEM_OUT), req.getValue(IoKind.FLUID_IN), req.getValue(IoKind.ITEM_IN)) }
        val tier = node.targetTier ?: Voltage.LV
        val isSteam = if (isSteamMachine(node, def)) Toggle.ON else Toggle.OFF
        val list = if (def == null) resolvePartsWithoutStructure(node, tier, isSteam, dualLowerTierEnergyHatches) else PartsBuild(node, def, tier, isSteam, dualLowerTierEnergyHatches, tierMode).build()
        return if (CompatGregtechCombustion.isModularCombustionFrame(node)) appendMCFModuleParts(node, list) else list
    }

    fun determineHatchTier(machineTier: Voltage, tierMode: HatchTierMode?) = when (tierMode ?: HatchTierMode.MATCH_MACHINE) {
        HatchTierMode.FORCE_LV, HatchTierMode.AUTO_MINIMUM -> Voltage.LV
        HatchTierMode.FORCE_MV -> Voltage.MV
        HatchTierMode.FORCE_HV -> Voltage.HV
        HatchTierMode.MATCH_MACHINE -> machineTier
    }

    /** Parts for a machine with no known structure: the controller, its power input and its addons. */
    fun resolvePartsWithoutStructure(node: CoreModelNode, tier: Voltage, isSteam: Toggle, dualLowerTierEnergyHatches: Toggle?): List<StructurePart> {
        val list = ArrayList<StructurePart>()
        val adapter = CoreMods.getAdapterForNode(node)
        val machineId = (adapter.getWorkstationForTier(node, tier) ?: node.machineIcon)?.takeIf { adapter.isLikelyMachineOrStructure(node, it) } ?: return list
        list.add(StructurePart(machineId, CoreCatalogParts.Names.resolve(machineId, CoreCatalogParts.Structures.formatMachineName(machineId.path)), 1, Category.CONTROLLER))
        if (isSteam == Toggle.ON) { list.add(steamInputHatch()) }
        else if (node.energyType == Energy.ELECTRIC_EU) { list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), if (dualLowerTierEnergyHatches == Toggle.ON) 2 else 1)) }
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
    class PartsBuild(val node: CoreModelNode, val def: StructureDef, val tier: Voltage, val isSteam: Toggle, val dualLowerTierEnergyHatches: Toggle?, val tierMode: HatchTierMode?) {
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
        val equippedHelixes: Map<ThreadingHelix, Int>? = if (node.hasThreading() && CompatStarTech.Threading.getThreadingConfig(node).totalHelixCount > 0) CompatStarTech.Threading.getThreadingConfig(node).helixCounts else null
        var handledEnergyHatch = Toggle.OFF
        var handledMaint = Toggle.OFF
        var handledParallel = Toggle.OFF
        var handledHelixes = Toggle.OFF

        init {
            for (kind in IoKind.entries) recipeCount[kind] = kind.recipeSlots(node)
            needed.putAll(recipeCount)
            // Each hatch the player added is counted, and lowers how many standard hatches are still needed.
            for (addon in node.addons) {
                val h = when {
                    addon is CompatGregtechAddons.Hatch -> addon
                    addon.category === CoreCatalogAddon.Category.HATCH_BUS -> CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, addon.itemIcon)?.let { CompatGregtechAddons.Hatch(addon.id, addon.getName(), addon.getDescription(), addon.itemIcon, it.hatchType, it.tier, it.slotCapacity, it.tankCapacityMB, it.isME) } ?: CompatGregtechAddons.Hatch(addon.id, addon.getName(), addon.getDescription(), addon.itemIcon)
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
            if (handledHelixes == Toggle.OFF && equippedHelixes != null) appendHelixes(equippedHelixes)
            if (handledParallel == Toggle.OFF && equippedParallel?.itemIcon != null) list.add(addonPart(equippedParallel, 1))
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
                    handledParallel = Toggle.ON
                    list.add(addonPart(equippedParallel, part.amount))
                }
            }
            else if (has(path, "data_access", "computing_data", "optical_data", "object_holder")) { if (itemId != null && node.addons.any { itemId == it.itemIcon }) list.add(part) }
            else if (path.contains("helix")) {
                if (handledHelixes == Toggle.OFF) {
                    handledHelixes = Toggle.ON
                    if (blank(equippedHelixes)) { list.add(part) }
                    else {
                        val totalEquipped = appendHelixes(equippedHelixes!!)
                        if (totalEquipped < part.amount) list.add(StructurePart(part.itemId, part.displayName, part.amount - totalEquipped, Category.COIL))
                    }
                }
            }
            else if (part.category == Category.COIL || CompatGregtechHardware.Coils.isHeatingCoil(itemId)) { list.add(if (equippedCoil?.itemIcon != null && def.coilSlotCount > 0) StructurePart(equippedCoil.itemIcon, equippedCoil.getName(), part.amount, Category.COIL) else part) }
            else if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch")) || has(path, "laser_target", "laser_source")) {
                handledEnergyHatch = Toggle.ON
                if (!placeSteamOrEquippedEnergy()) list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), if (dualLowerTierEnergyHatches == Toggle.ON) Math.max(2, part.amount * 2) else part.amount))
            }
            else if (has(path, "input_bus", "import_bus", "item_import")) { addIoPart(IoKind.ITEM_IN, part) }
            else if (has(path, "output_bus", "export_bus", "item_export")) { addIoPart(IoKind.ITEM_OUT, part) }
            else if (has(path, "input_hatch", "fluid_import")) { addIoPart(IoKind.FLUID_IN, part) }
            else if (has(path, "output_hatch", "fluid_export")) { addIoPart(IoKind.FLUID_OUT, part) }
            else if (path.contains("maintenance")) {
                handledMaint = Toggle.ON
                if (isSteam == Toggle.OFF) list.add(maintenancePart(equippedMaint, part.amount))
            }
            else if (path.contains("muffler")) { list.add(if (equippedMuffler?.itemIcon != null) addonPart(equippedMuffler, part.amount) else named(tieredId(if (tier < Voltage.LV) Voltage.LV else tier, "_muffler_hatch"), part.amount)) }
            else { list.add(part) }
        }

        /** Steam machines take a steam hatch and equipped energy hatches replace the default; false if neither applies. */
        fun placeSteamOrEquippedEnergy(): Boolean {
            if (isSteam == Toggle.ON) { if (list.none { isSteamInputHatchId(it.itemId) }) list.add(steamInputHatch()) }
            else if (equippedEnergyHatches.isNotEmpty()) { appendCounted(list, equippedEnergyHatches) }
            else { return false }
            return true
        }

        /**
         * Adds a bus or hatch of one slot kind: in place of the structure's [part], or, with no part, one the structure
         * lacks. With the player's own hatches of that kind (or no part) it covers only the slots still needed.
         */
        fun addIoPart(kind: IoKind, part: StructurePart?) {
            val partId = part?.itemId
            if (part != null) handled.add(kind)
            val steam = isSteam == Toggle.ON || def.supportsAbility(kind.steamAbility) || (kind == IoKind.FLUID_IN && def.supportsAbility("STEAM")) || (if (kind.isBus) isSteamBusId(partId) else kind == IoKind.FLUID_IN && isSteamInputHatchId(partId))
            val exact = part == null || kind in custom
            val count = if (exact) needed.getValue(kind) else recipeCount.getValue(kind)
            val id: ResourceLocation
            val amount: Int
            if (kind.isBus) {
                val busTier = if (tierMode == HatchTierMode.AUTO_MINIMUM) (if (count <= 4) Voltage.LV else if (count <= 9) Voltage.MV else Voltage.HV) else determineHatchTier(tier, tierMode)
                val slotsPerBus = if (steam) 4 else Math.max(1, CompatGregtechHatches.Hatches.getBusSlotCount(busTier))
                id = if (steam) (if (kind == IoKind.ITEM_IN) STEAM_INPUT_BUS_ID else STEAM_OUTPUT_BUS_ID) else tieredId(busTier, kind.idSuffix)
                val buses = Math.ceil(count.toDouble() / slotsPerBus.toDouble()).toInt()
                amount = if (exact || count > 0) buses else part!!.amount
            }
            else {
                id = if (steam) partId?.takeIf { isSteamInputHatchId(it) } ?: STEAM_INPUT_HATCH_ID else tieredId(determineHatchTier(tier, tierMode), kind.idSuffix)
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
            if (handledEnergyHatch == Toggle.OFF && !placeSteamOrEquippedEnergy() && baseHatchCount == 0 && !node.isGenerator && node.energyType != Energy.NONE && node.energyType != Energy.KINETIC_SU) list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), if (dualLowerTierEnergyHatches == Toggle.ON) 2 else 1))
            for (kind in IoKind.entries) { if (kind !in handled && needed.getValue(kind) > 0 && kind !in custom) addIoPart(kind, null) }
            if (handledMaint == Toggle.OFF && isSteam == Toggle.OFF && (equippedMaint?.itemIcon != null || (baseHatchCount == 0 && node.energyType != Energy.NONE))) list.add(maintenancePart(equippedMaint, 1))
        }
    }

    /** One part per distinct item, counting how many of the addons use it. */
    fun appendCounted(list: MutableList<StructurePart>, addons: List<CoreCatalogAddon>) {
        val counts = LinkedHashMap<ResourceLocation, Int>()
        val names = HashMap<ResourceLocation, String>()
        for (h in addons) {
            val icon = h.itemIcon ?: continue
            counts.merge(icon, 1) { a, b -> a + b }
            names[icon] = h.getName()
        }
        counts.forEach { (icon, count) -> list.add(StructurePart(icon, names[icon], count, Category.HATCH_BUS)) }
    }

    fun appendMCFModuleParts(node: CoreModelNode, list: List<StructurePart>): List<StructurePart> {
        val result = ArrayList(list)
        if (result.none { CompatGregtechCombustion.START_MCF == it.itemId }) result.add(0, StructurePart(CompatGregtechCombustion.START_MCF, "Modular Combustion Frame", 1, Category.CONTROLLER))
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
            if (slot.oxidizerBoosted == Toggle.ON) result.add(StructurePart(inputHatch.itemId, inputHatch.displayName, 1, Category.HATCH_BUS))
        }
        return result
    }

    /** The GTCEu item `<tier><suffix>`, e.g. `gtceu:hv_input_bus`; no tier means LV. */
    fun tieredId(tier: Voltage?, suffix: String): ResourceLocation = id("gtceu:" + lower((tier ?: Voltage.LV).name) + suffix)!!
    fun resolveEnergyHatchId(tier: Voltage, dualLowerTier: Toggle?) = tieredId(if (dualLowerTier == Toggle.ON && tier.ordinal > 0) Voltage.getByIndex(tier.ordinal - 1) else tier, "_energy_input_hatch")

    fun isReplaceableCasing(itemId: ResourceLocation?): Boolean {
        if (itemId == null) return false
        val path = lower(itemId.path)
        return !has(path, "pipe", "frame", "glass", "gearbox", "firebox", "coil", "filter", "grate", "muffler", "rotor", "turbine") && has(path, "casing", "wall", "plating", "hull")
    }
}
