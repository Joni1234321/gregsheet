package com.gtceu.calcboard.compat
import com.gtceu.calcboard.compat.CompatGregtechAddons.Hatch.HatchType
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelTypes.Side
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
    @JvmStatic fun machines() = Reflect.getStatic(GT_REGISTRIES, "MACHINES")

    /** A machine holder that answers zero/false/null, to build machines off-world and read their stats. */
    @JvmStatic fun dummyHolder(): Any? {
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
    @JvmStatic fun scanMachineRegistry(process: Predicate<Any>): Boolean {
        var foundAny = false
        (machines() as? Iterable<*>)?.forEach { if (it != null && process.test(it)) foundAny = true }
        return foundAny
    }

    /** "lv_input_hatch" becomes "Lv Input Hatch". */
    @JvmStatic fun formatDisplayName(id: ResourceLocation) = id.path.split("_").filter { it.isNotEmpty() }.joinToString(" ") { it[0].uppercaseChar() + it.substring(1) }

    object EnergyHatches {
        val STATS_CACHE = ConcurrentHashMap<ResourceLocation, EnergyHatchStats>()
        /** Cached for ids that are not energy hatches. */
        val NULL_STATS = EnergyHatchStats(Voltage.ULV, 0, Toggle.OFF, Toggle.OFF, Toggle.OFF)

        /** Every GTCEu and Star Technology energy hatch id with its tier, amps and kind, for when GTCEu can't be asked. */
        val KNOWN_HATCH_SPECS = HashMap<ResourceLocation, EnergyHatchStats>().apply {
            fun add(key: String, stats: EnergyHatchStats) { this[id(key)!!] = stats }
            for (tier in Voltage.entries) {
                val t = "gtceu:" + lower(tier.name)
                for (out in Toggle.entries) {
                    val dir = if (out == Toggle.ON) "output" else "input"
                    val laser = if (out == Toggle.ON) "source" else "target"
                    add("${t}_energy_${dir}_hatch", EnergyHatchStats(tier, 2, Toggle.OFF, Toggle.OFF, out))
                    for (amp in intArrayOf(4, 16)) add("${t}_energy_${dir}_hatch_${amp}a", EnergyHatchStats(tier, amp, Toggle.OFF, Toggle.OFF, out))
                    add("${t}_substation_${dir}_hatch_64a", EnergyHatchStats(tier, 64, Toggle.OFF, Toggle.ON, out))
                    add("${t}_laser_${laser}_hatch", EnergyHatchStats(tier, 256, Toggle.ON, Toggle.OFF, out))
                    for (amp in intArrayOf(256, 1024, 4096)) {
                        val stats = EnergyHatchStats(tier, amp, Toggle.ON, Toggle.OFF, out)
                        add("${t}_laser_${laser}_hatch_${amp}a", stats)
                        add("${t}_${amp}a_laser_${laser}_hatch", stats)
                    }
                }
                for (amp in intArrayOf(64, 256, 1024, 4096, 16384)) {
                    val dream = EnergyHatchStats(tier, amp, Toggle.OFF, Toggle.OFF, Toggle.OFF)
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
        @JvmRecord data class EnergyHatchStats(val tier: Voltage, val amperage: Int, val isLaser: Toggle, val isSubstation: Toggle, val isDynamo: Toggle)
        fun hatchAddon(id: ResourceLocation, name: String, stats: EnergyHatchStats) = CompatGregtechAddons.EnergyHatch(id.toString(), name, formatHatchDescription(stats), id, stats.tier, stats.amperage, stats.isLaser, stats.isSubstation, Toggle.OFF, stats.isDynamo)
        fun addIfAbsent(collector: MutableList<CoreCatalogAddon>, addon: CoreCatalogAddon) { if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon) }

        /** From GTCEu's machine registry and the item registry; the default set fills in when inputs or dynamos are missing. */
        @JvmStatic fun discoverGTCEuEnergyHatches(collector: MutableList<CoreCatalogAddon>) {
            val registrySuccess = scanMachineRegistry { processMachineDefHatch(it, collector) } or scanHatchesFromItemRegistry(collector)
            if (!registrySuccess || collector.none { it is CompatGregtechAddons.EnergyHatch && it.isDynamo == Toggle.OFF } || collector.none { it is CompatGregtechAddons.EnergyHatch && it.isDynamo == Toggle.ON }) {
                registerDefaultHatches(collector, Toggle.OFF)
                registerDefaultHatches(collector, Toggle.ON)
            }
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

        fun formatHatchDescription(stats: EnergyHatchStats) = fmt("%s (%s, %,dA)", if (stats.isDynamo == Toggle.ON) (if (stats.isLaser == Toggle.ON) "Laser Source Output" else "Dynamo Output Hatch") else (if (stats.isLaser == Toggle.ON) "Laser Target Input" else "Energy Input Hatch"), stats.tier.name, stats.amperage)

        /** Puts in the tier's plain 2A energy input (or, on a generator, dynamo) hatch in place of the current ones. */
        @JvmStatic fun installDefaultEnergyHatch(node: CoreModelNode?, targetTier: Voltage?): Boolean {
            if (node == null || targetTier == null || !node.isMultiblock) return false
            if (!EnergyCalculator.requiresEnergyHatch(node)) return false
            node.addons.removeIf { it.category === Category.ENERGY_HATCH }
            val isDynamo = node.isGenerator
            val hatchId = id("gtceu:" + lower(targetTier.name) + (if (isDynamo) "_energy_output_hatch" else "_energy_input_hatch")) ?: return false
            val amp = getEnergyHatchStats(hatchId)?.amperage ?: 2
            CompatGregtechAddons.Lifecycle.onAddonInstalled(node, hatchAddon(hatchId, targetTier.name + (if (isDynamo) " Dynamo Hatch (" else " Energy Input Hatch (") + amp + "A)", EnergyHatchStats(targetTier, amp, Toggle.OFF, Toggle.OFF, if (isDynamo) Toggle.ON else Toggle.OFF)))
            node.targetTier = targetTier
            node.markOverclockDirty()
            return true
        }

        /** GTCEu's energy, substation and laser hatches for every tier they exist at. */
        fun registerDefaultHatches(collector: MutableList<CoreCatalogAddon>, isDynamo: Toggle) {
            val dir = if (isDynamo == Toggle.ON) "output" else "input"
            val labelBase = if (isDynamo == Toggle.ON) "Dynamo Hatch" else "Energy Input Hatch"
            for (tier in Voltage.entries) addIfAbsent(collector, hatchAddon(id("gtceu:" + lower(tier.name) + "_energy_" + dir + "_hatch")!!, tier.name + " " + labelBase + " (2A)", EnergyHatchStats(tier, 2, Toggle.OFF, Toggle.OFF, isDynamo)))
            for (amp in intArrayOf(4, 16)) {
                for (tier in Voltage.entries) { if (tier >= Voltage.EV) addIfAbsent(collector, hatchAddon(id("gtceu:" + lower(tier.name) + "_energy_" + dir + "_hatch_" + amp + "a")!!, tier.name + " " + amp + "A " + labelBase, EnergyHatchStats(tier, amp, Toggle.OFF, Toggle.OFF, isDynamo))) }
            }
            val subLabel = if (isDynamo == Toggle.ON) "64A Substation Dynamo Hatch" else "64A Substation Input Hatch"
            for (tier in Voltage.entries) { if (tier >= Voltage.IV) addIfAbsent(collector, hatchAddon(id("gtceu:" + lower(tier.name) + "_substation_" + dir + "_hatch_64a")!!, tier.name + " " + subLabel, EnergyHatchStats(tier, 64, Toggle.OFF, Toggle.ON, isDynamo))) }
            val kind = if (isDynamo == Toggle.ON) "source" else "target"
            val label = if (isDynamo == Toggle.ON) "Laser Source Hatch" else "Laser Target Hatch"
            for (tier in Voltage.entries) {
                if (tier < Voltage.IV) continue
                val tierLower = lower(tier.name)
                for (amp in intArrayOf(256, 1024, 4096)) {
                    val name = fmt("%s %,dA %s", tier.name, amp, label)
                    val stats = EnergyHatchStats(tier, amp, Toggle.ON, Toggle.OFF, isDynamo)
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
            val isDynamo = if (matchedAbility) outEnergy || outSub || outLaser else simpleName == "LaserSourceHatchPartMachine" || (((Reflect.call(machine, "getIo") as? Enum<*>) ?: (Reflect.get(machine, "io") as? Enum<*>))?.let { it.name == "OUT" } ?: ((machine != null && extractBoolean(machine, "isExport", "isOutput", "isDynamo")) || knownSpec?.isDynamo == Toggle.ON))
            val isLaser = inLaser || outLaser || isLaserClass || knownSpec?.isLaser == Toggle.ON
            val isSubstation = inSub || outSub || simpleName == "SubstationLaserTargetPartMachine" || simpleName == "SubstationLaserTarget" || knownSpec?.isSubstation == Toggle.ON
            var tierInt = extractTierIndex(def)
            if (tierInt < 0 && machine != null) tierInt = extractTierIndex(machine)
            // Amperage from the machine, its definition or the known list, else 256A laser / 64A substation / 2A.
            val amp = machine?.let { m -> extractInt(m, "getAmperage", "getMaxAmperage", "getAmps", "getInAmperage", "getOutAmperage").takeIf { it > 0 } ?: extractAmperageFromFields(m) }?.takeIf { it > 0 } ?: extractInt(def, "getAmperage", "getMaxAmperage", "getAmps").takeIf { it > 0 } ?: knownSpec?.amperage?.takeIf { it > 0 } ?: if (isLaser) 256 else if (isSubstation) 64 else 2
            return EnergyHatchStats(Voltage.entries.getOrNull(tierInt) ?: knownSpec?.tier ?: Voltage.LV, amp, if (isLaser) Toggle.ON else Toggle.OFF, if (isSubstation) Toggle.ON else Toggle.OFF, if (isDynamo) Toggle.ON else Toggle.OFF)
        }

        fun extractTierIndex(target: Any) = (Reflect.call(target, "getTier") as? Number)?.toInt() ?: -1
        /** The amperage or maxAmperage field, else the amps of the energyContainer or buffer field. */
        fun extractAmperageFromFields(machine: Any) = arrayOf("amperage", "maxAmperage").firstNotNullOfOrNull { (Reflect.get(machine, it) as? Number)?.toInt()?.takeIf { n -> n > 0 } } ?: arrayOf("energyContainer", "buffer").firstNotNullOfOrNull { extractInt(Reflect.get(machine, it), "getInputAmperage", "getOutputAmperage", "getAmperage").takeIf { n -> n > 0 } } ?: 0
        fun isAbilityApplicable(ability: Any?, block: Block?) = block != null && Reflect.call(ability, "isApplicable", block) == true

        @JvmStatic fun parseEnergyHatch(stack: ItemStack?, id: ResourceLocation?): CoreCatalogAddon? {
            if (id == null) return null
            val sample = stack?.takeIf { !blank(it) }
            val stats = (if (sample != null) resolveStatsForItem(sample.item, id) else getEnergyHatchStats(id)) ?: return null
            val addon = hatchAddon(id, sample?.hoverName?.string ?: formatDisplayName(id), stats)
            if (sample != null) addon.setItemStackSample(sample)
            return addon
        }

        /** The first of the named no-argument methods that returns a positive number. */
        @JvmStatic fun extractInt(target: Any?, vararg methodNames: String) = methodNames.firstNotNullOfOrNull { (Reflect.call(target, it) as? Number)?.toInt()?.takeIf { n -> n > 0 } } ?: 0
        /** The first of the named no-argument methods that returns a boolean. */
        @JvmStatic fun extractBoolean(target: Any?, vararg methodNames: String) = methodNames.firstNotNullOfOrNull { Reflect.call(target, it) as? Boolean } ?: false
    }

    /** Voltage tiers, overclock limits and energy capacity from a GTCEu machine's energy hatches. */
    object EnergyCalculator {
        fun energyHatches(node: CoreModelNode) = node.addons.filterIsInstance<CompatGregtechAddons.EnergyHatch>()

        /** The structure's energy hatch slots, else 2; one on a turbine or combustion engine, none on a steam multiblock. */
        @JvmStatic fun getMaxAllowedEnergyHatches(node: CoreModelNode?): Int {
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
        @JvmStatic fun getPrimaryEnergyHatchTier(node: CoreModelNode?): Voltage? {
            if (node == null) return null
            val hatches = energyHatches(node)
            if (hatches.isEmpty()) return null
            if (hatches.size == 2 && getMaxAllowedEnergyHatches(node) >= 2 && hatches[0].tier == hatches[1].tier) {
                val base = hatches[0].tier
                return if (base < Voltage.MAX) Voltage.getByIndex(base.ordinal + 1) else base
            }
            return maxOf(Voltage.ULV, hatches.maxOf { it.tier })
        }

        @JvmStatic fun requiresEnergyHatch(node: CoreModelNode?): Boolean {
            if (node == null || !node.isMultiblock || node.isModule) return false
            if (node.isTurbine || CompatGregtechTurbines.isTurbine(node) || node.isFusion || CompatGregtechHardware.Fusion.isFusion(node)) return false
            if (node.energyType != CoreModelTypes.Energy.ELECTRIC_EU) return false
            if (CompatGregtechPower.Boilers.isBoilerRecipe(node) || CompatGregtechCombustion.isCombustionFamily(node)) return false
            return !node.steamMode.isSteam && !CoreCatalogMultiblocks.isSteamMultiblock(node)
        }

        /** The machine runs at its hatches' tier (or its recipe tier without hatches); a turbine's dynamo follows them too. */
        @JvmStatic fun updateNodeTierFromEnergyHatches(node: CoreModelNode?) {
            if (node == null) return
            val hatchTier = getPrimaryEnergyHatchTier(node)
            node.targetTier = hatchTier ?: node.recipeTier
            if (hatchTier == null || !CompatGregtechTurbines.isTurbine(node)) return
            val hatches = energyHatches(node)
            CompatGregtechTurbines.setDynamoTier(node, hatches[0].tier)
            CompatGregtechTurbines.setDynamoAmperage(node, hatches.sumOf { it.amperage })
        }

        /** With a parallel hatch on a machine set above its recipe tier: the tier it runs at, else null. */
        fun parallelOverclockTier(node: CoreModelNode): Voltage? = node.targetTier?.takeIf { node.addons.any { a -> a is CompatGregtechAddons.ParallelHatch || a.category === Category.PARALLEL } && it > node.recipeTier }

        /** Volts x amps over the hatches; without hatches, 16A at the machine tier for parallel machines. */
        @JvmStatic fun getMaxEUtCapacity(node: CoreModelNode?): Long {
            if (node == null) return Long.MAX_VALUE
            val hatches = energyHatches(node)
            if (hatches.isNotEmpty()) return hatches.sumOf { it.tier.voltage * it.amperage }
            return parallelOverclockTier(node)?.let { it.voltage * 16L } ?: Long.MAX_VALUE
        }

        @JvmStatic fun getOverclockVoltage(node: CoreModelNode?): Long {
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
        @JvmStatic fun hasEnergyHatch(node: CoreModelNode?) = node != null && node.addons.any { it is CompatGregtechAddons.EnergyHatch || it.category === Category.ENERGY_HATCH }
    }

    object Hatches {
        val STATS_CACHE = ConcurrentHashMap<ResourceLocation, GTHatchStats>()
        @JvmRecord data class GTHatchStats(val hatchType: HatchType, val tier: Voltage, val slotCapacity: Int, val tankCapacityMB: Long, val isME: Toggle, val abilities: Set<String>)

        /** Input/output buses and hatches from GTCEu's machine registry; the default set when none are found. */
        @JvmStatic fun discoverGTCEuHatches(collector: MutableList<CoreCatalogAddon>) { if (!scanMachineRegistry { processMachineDefHatch(it, collector) } || collector.none { it.category === Category.HATCH_BUS }) registerDefaultHatches(collector) }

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
        @JvmStatic fun extractStatsFromMachineDef(machineDef: Any?, id: ResourceLocation?): GTHatchStats? {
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
