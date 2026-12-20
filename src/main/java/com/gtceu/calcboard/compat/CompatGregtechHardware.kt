package com.gtceu.calcboard.compat
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.block
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.registries.ForgeRegistries
object CompatGregtechHardware {
    object Coils {
        val STATS_CACHE: MutableMap<String, CoilStats> = ConcurrentHashMap()

        /** Fallback when GregTech lacks the block: GTCEu's 8 coils and Star Technology's 3, as ICoilType gives them. */
        val FALLBACK = HashMap<String, CoilStats>().apply {
            fun coil(key: String, temp: Int, tier: Int, level: Int, discount: Int) {
                val stats = statsFor(temp, tier, level, discount)
                put(key, stats)
                put(otherSpelling(key), stats)
            }
            coil("gtceu:cupronickel_coil_block", 1800, 0, 1, 1)
            coil("gtceu:kanthal_coil_block", 2700, 1, 2, 1)
            coil("gtceu:nichrome_coil_block", 3600, 2, 2, 2)
            coil("gtceu:rtm_alloy_coil_block", 4500, 3, 4, 2)
            coil("gtceu:hssg_coil_block", 5400, 4, 4, 4)
            coil("gtceu:naquadah_coil_block", 7200, 5, 8, 4)
            coil("gtceu:trinium_coil_block", 9001, 6, 8, 8)
            coil("gtceu:tritanium_coil_block", 10800, 7, 16, 8)
            coil("kubejs:zalloy_coil_block", 13499, 8, 24, 12)
            coil("kubejs:magmada_alloy_coil_block", 16199, 9, 32, 16)
            coil("kubejs:abyssal_alloy_coil_block", 18888, 10, 40, 20)
        }

        /** The eight GTCEu coils offered when the catalog has none, with their short names. */
        val STANDARD_COILS = listOf("gtceu:cupronickel_coil_block" to "Cupronickel", "gtceu:kanthal_coil_block" to "Kanthal", "gtceu:nichrome_coil_block" to "Nichrome", "gtceu:rtm_alloy_coil_block" to "RTM Alloy", "gtceu:hssg_coil_block" to "HSS-G", "gtceu:naquadah_coil_block" to "Naquadah", "gtceu:trinium_coil_block" to "Trinium", "gtceu:tritanium_coil_block" to "Tritanium")
        fun otherSpelling(key: String) = if (key.endsWith("_block")) key.removeSuffix("_block") else key + "_block"
        @JvmRecord data class CoilStats(val temperature: Int, val pyrolyseSpeedPercent: Int, val crackingEnergyPercent: Int, val chemicalSpeedPercent: Int, val chemicalEnergyPercent: Int, val smelterParallel: Int, val smelterEUt: Int)
        fun isHeatingCoil(id: ResourceLocation?) = id != null && getCoilStats(id.toString()) != null
        fun getCoilStats(block: Block): CoilStats? = extractStatsFromBlockObject(block) ?: keyOf(block)?.let { getCoilStats(it.toString()) }

        /** What GregTech says about the coil block, else the fallback list. */
        @JvmStatic fun getCoilStats(coilIdentifier: String): CoilStats? {
            val key = coilIdentifier.lowercase().trim()
            STATS_CACHE[key]?.let { return it }
            val stats = computeCoilStatsFromRegistry(key) ?: FALLBACK[key] ?: FALLBACK[otherSpelling(key)]
            if (stats != null) STATS_CACHE[key] = stats
            return stats
        }

        fun computeCoilStatsFromRegistry(key: String): CoilStats? {
            val coilId = id(if (key.contains(":")) key else "gtceu:$key") ?: return null
            val block = block(coilId)
            if (block != null && block !== Blocks.AIR) extractStatsFromBlockObject(block)?.let { return it }
            return (item(coilId) as? BlockItem)?.let { extractStatsFromBlockObject(it.block) }
        }

        /** Reads a GTCEu ICoilType (temperature, tier, level and energy discount). */
        fun extractStatsFromBlockObject(blockObj: Any): CoilStats? {
            val coilType = resolveCoilTypeObject(blockObj) ?: return null
            val heat = extractInt(coilType, "getCoilTemperature", "getTemperature")
            return if (heat > 0) statsFor(heat, extractInt(coilType, "getTier"), extractInt(coilType, "getLevel"), extractInt(coilType, "getEnergyDiscount")) else null
        }

        /** GTRecipeModifiers' coil bonuses: the multi smelter runs 32 per coil level at that / (2 x energy discount) EU/t, the pyrolyse oven, cracker and (Star Technology) chemical reactor follow the coil tier. */
        fun statsFor(heat: Int, tier: Int, level: Int, discount: Int): CoilStats {
            val crackDiscount = if (tier <= 9) tier * 0.1 else 0.9 + (tier - 9) * 0.025
            val smelterParallel = 32 * maxOf(1, level)
            return CoilStats(heat, if (tier == 0) 75 else 50 * (tier + 1), maxOf(1, Math.floor((1.0 - crackDiscount) * 100.0 + EPS).toInt()), 75 + tier * 25, maxOf(50, 100 - tier * 5), smelterParallel, maxOf(1.0, 4L * smelterParallel / (8.0 * maxOf(1, discount))).toInt())
        }

        fun resolveCoilTypeObject(obj: Any): Any? {
            if (obj.javaClass.interfaces.any { it.name.endsWith("ICoilType") }) return obj
            if (Reflect.method(obj.javaClass, "getCoilTemperature") != null) return obj
            for (name in arrayOf("getCoilType", "coilType")) Reflect.call(obj, name)?.let { return it }
            Reflect.get(obj, "coilType")?.let { return it }
            return if (obj.javaClass.simpleName == "CoilBlock") obj else null
        }

        /** The first of the named no-argument methods, or else fields, that gives a number. */
        fun extractInt(target: Any, vararg names: String): Int {
            for (name in names) {
                (Reflect.call(target, name) as? Number)?.let { return it.toInt() }
                (Reflect.get(target, name) as? Number)?.let { return it.toInt() }
            }
            return 0
        }

        fun coilAddon(id: ResourceLocation, name: String, stats: CoilStats, sample: ItemStack?) = CompatGregtechAddons.Coil(id.toString(), name, formatCoilDescription(stats), id, stats).also {
            if (sample != null) it.setItemStackSample(sample)
            it.discoverySource = "GTCEu ICoilType Block API [$id]"
        }

        fun parseCoilBlock(stack: ItemStack, id: ResourceLocation): CompatGregtechAddons.Coil? {
            val stats = getCoilStats((stack.item as? BlockItem ?: return null).block) ?: return null
            val name = stack.hoverName.string
            return coilAddon(id, if (name.isEmpty()) id.toString() else name, stats, stack)
        }

        fun formatCoilDescription(stats: CoilStats): String {
            val desc = fmt("Heat: %d K\nSmelter: %dx Par\nPyrolyse: %d%% Spd\nCracking: %d%% Energy", stats.temperature, stats.smelterParallel, stats.pyrolyseSpeedPercent, stats.crackingEnergyPercent)
            return if (CoreUtil.ModCompat.isStarTLoaded() || CompatStarTech.Reflection.STAR_T_LOADED == Toggle.ON) desc + fmt("\nChemical Reactor: %d%% Spd, %d%% Energy", stats.chemicalSpeedPercent, stats.chemicalEnergyPercent) else desc
        }

        fun discoverGTCEuCoils(list: MutableList<CoreCatalogAddon>) {
            if (ForgeRegistries.BLOCKS == null) return
            for ((key, block) in ForgeRegistries.BLOCKS.entries) {
                val id = key.location()
                if (!id.path.lowercase().contains("coil")) continue
                val stats = extractStatsFromBlockObject(block) ?: continue
                val stack = ItemStack(block.asItem())
                val addon = coilAddon(id, if (!stack.isEmpty) stack.hoverName.string else block.name.string, stats, if (stack.isEmpty) null else stack)
                if (!CompatGregtechAddons.Crawler.containsAddonId(list, addon.id)) list.add(addon)
            }
        }

        fun tailorCoilAddon(source: CoreCatalogAddon, node: CoreModelNode) = source.copy().also { CoilModifiers.applyCoilModifiers(node, it) }

        fun getStandardCoils() = STANDARD_COILS.map { (key, name) ->
            val stats = getCoilStats(key)!!
            CompatGregtechAddons.Coil(key, name, formatCoilDescription(stats), id(key), stats).also { it.discoverySource = "GTCEu Standard Coil Specification" }
        }

        /** 0 when the coil is unknown. */
        fun coilTemperature(coil: CoreCatalogAddon) = if (coil is CompatGregtechAddons.Coil) coil.coilTemperature else getCoilStats(coil.id)?.temperature ?: 0

        /** Catalog coils plus the standard ones, coolest first; an unknown temperature counts as 1800K. */
        fun getAllCoils(): MutableList<CoreCatalogAddon> {
            val map = LinkedHashMap<String, CoreCatalogAddon>()
            for (c in CoreCatalogAddon.Catalog.getInstance().getAddonsByCategory(Category.COIL)) map.putIfAbsent(c.id, c)
            for (std in getStandardCoils()) map.putIfAbsent(std.id, std)
            return ArrayList(map.values).apply { sortWith(compareBy<CoreCatalogAddon> { coilTemperature(it).let { t -> if (t <= 0) 1800 else t } }.thenBy { it.getName() }) }
        }

        fun getCoilShortLabel(coil: CoreCatalogAddon): String {
            val temp = coilTemperature(coil).let { if (it <= 0) 1800 else it }
            val name = (coil.getName().takeIf { !it.isBlank() } ?: coil.id.substringAfter(':')).replace(" Coil Block", "").replace(" Alloy", "").replace(" Coil", "").replace(" Block", "").trim()
            val short = when (name.lowercase()) {
                "cupronickel" -> "Cupro"
                "kanthal" -> "Kanth"
                "nichrome" -> "Nich"
                "rtm" -> "RTM"
                "hss-g" -> "HSSG"
                "naquadah" -> "Naq"
                "trinium" -> "Trin"
                "tritanium" -> "Trit"
                else -> name
            }
            return short + " " + fmt("%.1fk", temp / 1000.0)
        }

        fun getInstalledCoil(node: CoreModelNode) = node.addons.firstOrNull { it.category === Category.COIL }

        /** The installed coil's heat; a coil multiblock without one counts as cupronickel (1800K). */
        fun getInstalledCoilTemperature(node: CoreModelNode): Int {
            if (CompatStarTech.HellForge.isHellForge(node)) return 0
            val installed = getInstalledCoil(node)
            if (installed is CompatGregtechAddons.Coil) return installed.coilTemperature
            if (installed != null) getCoilStats(installed.id)?.let { return it.temperature }
            val isCoilMb = node.isMultiblock && (node.machineIcon?.let { CoreCatalogMultiblocks.isCoilMultiblock(it) } ?: node.multiblockWorkstation?.let { CoreCatalogMultiblocks.isCoilMultiblock(it) } ?: CoreCatalogMultiblocks.isCoilRecipeCategory(node.recipeCategoryId))
            return if (isCoilMb) 1800 else 0
        }

        /** The installed coil's numbers; none or an unknown one counts as cupronickel. */
        fun getInstalledCoilStats(node: CoreModelNode) = getInstalledCoil(node)?.let { getCoilStats(it.id) } ?: getCoilStats("gtceu:cupronickel_coil_block")

        /** The coolest coil that reaches the temperature, else the hottest there is. */
        fun getCoilForTemperature(requiredTemp: Int): CoreCatalogAddon {
            val coils = getAllCoils()
            return coils.firstOrNull { coilTemperature(it) >= requiredTemp } ?: coils.last()
        }

        fun installCoil(node: CoreModelNode, coilAddon: CoreCatalogAddon) {
            if (CompatStarTech.HellForge.isHellForge(node)) {
                CompatStarTech.HellForge.ensureDefaultHeat(node)
                return
            }
            node.addons.removeIf { it.category === Category.COIL }
            node.addons.add(tailorCoilAddon(coilAddon, node))
            node.markOverclockDirty()
        }
    }

    /** How a coil machine uses its coil: class, modifiers and recipe types, else a known list. */
    object CoilModifiers {
        enum class CoilMachineKind { BLAST_FURNACE, PYROLYSE_OVEN, CRACKING_UNIT, CHEMICAL_REACTOR, MULTI_SMELTER, CUSTOM_COIL_MULTIBLOCK, GENERIC }

        @JvmRecord data class CustomCoilMultiplier(val durationMultiplier: Double, val energyMultiplier: Double, val parallelMultiplier: Int, val baseParallel: Int) {
            companion object { val DEFAULT = CustomCoilMultiplier(0.0, 0.0, 0, 1) }
        }

        @JvmRecord data class CoilMachineSpec(val kind: CoilMachineKind, val customMultiplier: CustomCoilMultiplier = CustomCoilMultiplier.DEFAULT) {
            companion object { val GENERIC = CoilMachineSpec(CoilMachineKind.GENERIC) }
        }

        val CONFIG_HOLDER_CLS = Reflect.cls("com.gregtechceu.gtceu.config.ConfigHolder")
        val SPEC_CACHE: MutableMap<ResourceLocation, CoilMachineSpec> = ConcurrentHashMap()
        val KNOWN_COIL_MACHINE_KINDS = mapOf(id("gtceu:pyrolyse_oven") to CoilMachineKind.PYROLYSE_OVEN, id("gtceu:liquefaction_tower") to CoilMachineKind.PYROLYSE_OVEN, id("gtceu:nuclear_fuel_factory") to CoilMachineKind.PYROLYSE_OVEN, id("gtceu:electric_blast_furnace") to CoilMachineKind.BLAST_FURNACE, id("gtceu:alloy_blast_smelter") to CoilMachineKind.BLAST_FURNACE, id("gtceu:mega_blast_furnace") to CoilMachineKind.BLAST_FURNACE, id("gtceu:cracking_unit") to CoilMachineKind.CRACKING_UNIT, id("gtceu:cracker") to CoilMachineKind.CRACKING_UNIT, id("gtceu:super_cracker") to CoilMachineKind.CRACKING_UNIT, id("gtceu:multi_smelter") to CoilMachineKind.MULTI_SMELTER)
        val KNOWN_CHEMICAL_REACTOR_IDS = setOf(id("gtceu:large_chemical_reactor"), id("gtceu:extreme_chemical_reactor"), id("gtceu:industrial_chemical_reactor"))

        /** Chemical reactors get coil bonuses on Star Technology, or when GTCEu's lcrCoilBenefits config is on. */
        fun isStarTCoilReactor() = CoreUtil.ModCompat.isStarTLoaded() || CompatStarTech.Reflection.STAR_T_LOADED == Toggle.ON || Reflect.get(Reflect.get(Reflect.getStatic(CONFIG_HOLDER_CLS, "INSTANCE"), "machines"), "lcrCoilBenefits") == true
        fun getCoilMachineSpec(machineId: ResourceLocation?) = if (machineId == null) CoilMachineSpec.GENERIC else SPEC_CACHE.computeIfAbsent(machineId) { inspectMachineDefinition(it) }
        @JvmStatic fun clearCache() { SPEC_CACHE.clear() }

        fun inspectMachineDefinition(machineId: ResourceLocation): CoilMachineSpec {
            try {
                val def = CompatGregtechReflection.getMachineDefinition(machineId) ?: return inspectFallback(machineId)
                if (CompatGregtechReflection.isGenerator(def)) return CoilMachineSpec.GENERIC
                val machineClass = CompatGregtechReflection.getMachineClass(def)
                if (!((machineClass != null && CompatGregtechReflection.isCoilWorkableClass(machineClass)) || CompatGregtechReflection.isMultiblockDefinition(def))) return CoilMachineSpec.GENERIC
                val kind = inspectRecipeModifiers(def)?.takeIf { it != CoilMachineKind.GENERIC } ?: inspectRecipeTypes(def)
                if (kind != null && kind != CoilMachineKind.GENERIC) return CoilMachineSpec(kind)
                return if (machineClass != null) resolveSpecFromMachineClass(machineClass) else CoilMachineSpec.GENERIC
            } catch (ignored: Throwable) {}
            return inspectFallback(machineId)
        }

        fun resolveSpecFromMachineClass(machineClass: Class<*>): CoilMachineSpec {
            val kindFromClass = classifyByMachineClass(machineClass)
            if (kindFromClass != CoilMachineKind.CUSTOM_COIL_MULTIBLOCK) return CoilMachineSpec(kindFromClass)
            val multiplier = extractCustomMultiplier(machineClass)
            return if (multiplier.durationMultiplier > 0 || multiplier.energyMultiplier > 0 || multiplier.parallelMultiplier > 0) CoilMachineSpec(CoilMachineKind.CUSTOM_COIL_MULTIBLOCK, multiplier) else CoilMachineSpec.GENERIC
        }

        /** A modifier's toString can throw. */
        fun inspectRecipeModifiers(def: Any) = try { CompatGregtechReflection.getRecipeModifiers(def).firstNotNullOfOrNull { classifyModifierObject(it) } } catch (ignored: Throwable) { null }

        /** By the modifier's name, else its text (KubeJS modifiers are wrapped in Rhino objects). */
        fun classifyModifierObject(modifier: Any): CoilMachineKind? {
            val modId = CompatGregtechReflection.getRecipeModifierName(modifier)
            if (modId != null && !modId.isBlank()) matchModifierDescriptor(modId.lowercase())?.let { return it }
            return matchModifierDescriptor(StringBuilder().also { collectDescriptor(modifier, it, 0) }.toString().lowercase())
        }

        fun collectDescriptor(obj: Any, sb: StringBuilder, depth: Int) {
            sb.append(obj.javaClass.name).append(' ').append(obj).append(' ')
            for (f in obj.javaClass.declaredFields) {
                try {
                    f.setAccessible(true)
                    val v = f.get(obj)
                    if (v != null && v !== obj) {
                        sb.append(v.javaClass.name).append(' ').append(v).append(' ')
                        if (depth < 1 && has(v.javaClass.name, "rhino", "kubejs")) collectDescriptor(v, sb, depth + 1)
                    }
                } catch (ignored: Throwable) {}
            }
        }

        fun matchModifierDescriptor(desc: String) = when {
            has(desc, "pyrolyse", "liquefaction") -> CoilMachineKind.PYROLYSE_OVEN
            has(desc, "ebf", "blastfurnace", "blast_furnace") -> CoilMachineKind.BLAST_FURNACE
            has(desc, "cracker", "cracking") -> CoilMachineKind.CRACKING_UNIT
            desc.contains("smelter") -> CoilMachineKind.MULTI_SMELTER
            has(desc, "chemical_reactor", "chemicalreactor") -> CoilMachineKind.CHEMICAL_REACTOR
            desc.contains("chemical") -> if (isStarTCoilReactor()) CoilMachineKind.CHEMICAL_REACTOR else CoilMachineKind.GENERIC
            else -> null
        }

        fun inspectRecipeTypes(def: Any) = CompatGregtechReflection.getRecipeTypes(def).firstNotNullOfOrNull { rt -> CoreCatalogMultiblocks.extractRecipeTypeId(rt)?.let { knownKind(it) } }
        /** The kind from the list of known machine and recipe type ids; null if it is not on it. */
        fun knownKind(id: ResourceLocation) = KNOWN_COIL_MACHINE_KINDS[id] ?: if (id in KNOWN_CHEMICAL_REACTOR_IDS && isStarTCoilReactor()) CoilMachineKind.CHEMICAL_REACTOR else null

        fun classifyByMachineClass(machineClass: Class<*>): CoilMachineKind {
            if (!CompatGregtechReflection.isCoilWorkableClass(machineClass)) return CoilMachineKind.GENERIC
            val name = machineClass.simpleName.lowercase()
            return when {
                has(name, "blastfurnace", "ebf") -> CoilMachineKind.BLAST_FURNACE
                name.contains("pyrolyse") -> CoilMachineKind.PYROLYSE_OVEN
                has(name, "cracking", "cracker") -> CoilMachineKind.CRACKING_UNIT
                has(name, "chemical", "reactor", "plant") -> if (isStarTCoilReactor()) CoilMachineKind.CHEMICAL_REACTOR else CoilMachineKind.GENERIC
                name.contains("smelter") -> CoilMachineKind.MULTI_SMELTER
                else -> CoilMachineKind.CUSTOM_COIL_MULTIBLOCK
            }
        }

        /** Addon coil machines keep their per-coil-level bonuses in static fields. */
        fun extractCustomMultiplier(machineClass: Class<*>): CustomCoilMultiplier {
            var durationMult = 0.0
            var energyMult = 0.0
            var parMult = 0
            var basePar = 1
            try {
                for (f in machineClass.declaredFields) {
                    val fName = f.name.lowercase()
                    f.setAccessible(true)
                    if (has(fName, "durationmultiplier", "speedmultiplier")) durationMult = f.getDouble(null)
                    else if (has(fName, "energymultiplier", "eutmultiplier")) energyMult = f.getDouble(null)
                    else if (has(fName, "parallelmultiplier", "parallelperlevel")) parMult = f.getInt(null)
                    else if (fName.contains("baseparallel")) basePar = f.getInt(null)
                }
            } catch (ignored: Throwable) {}
            return CustomCoilMultiplier(durationMult, energyMult, parMult, basePar)
        }

        fun inspectFallback(id: ResourceLocation) = knownKind(id)?.let { CoilMachineSpec(it) } ?: CoilMachineSpec.GENERIC

        /** Sets the coil addon's duration, EU/t and parallel multipliers for the machine it goes into, by GTCEu's coil rules. */
        fun applyCoilModifiers(node: CoreModelNode, coilAddon: CoreCatalogAddon) {
            val targetId = node.machineIcon ?: node.multiblockWorkstation ?: node.recipeCategoryId?.let { CoreCatalogCapabilities.INSTANCE.getCapability(it).defaultWorkstation ?: it } ?: return
            val spec = getCoilMachineSpec(targetId)
            val reqTemp = node.recipeTemperature
            val coilTemp = coilAddon.coilTemperature
            // Only the blast furnace gets perfect overclocks from its coil; it sets the count itself below.
            node.properties.set(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0)
            var duration = 1.0
            var eut = 1.0
            var parallel = 1
            when (spec.kind) {
                CoilMachineKind.BLAST_FURNACE, CoilMachineKind.GENERIC -> {
                    applyBlastFurnaceModifier(node, coilAddon, reqTemp, coilTemp, if (spec.kind == CoilMachineKind.BLAST_FURNACE) Toggle.ON else Toggle.OFF)
                    return
                }
                CoilMachineKind.PYROLYSE_OVEN -> {
                    val pyroSpeed = coilAddon.pyrolyseSpeedPercent
                    val speedMult = if (pyroSpeed > 0 && (pyroSpeed != 100 || coilTemp >= 2700)) pyroSpeed / 100.0 else if (coilTemp < 2700) 0.75 else 1.0 + (0.50 * maxOf(0, (coilTemp - 2700) / 900))
                    duration = 1.0 / maxOf(0.01, speedMult)
                }
                CoilMachineKind.CRACKING_UNIT -> eut = coilAddon.crackingEnergyPercent / 100.0
                CoilMachineKind.CHEMICAL_REACTOR -> {
                    val coilLevel = maxOf(0, (coilTemp - 1800) / 900)
                    duration = 100.0 / maxOf(1, if (coilAddon.chemicalSpeedPercent > 0) coilAddon.chemicalSpeedPercent else 75 + coilLevel * 25)
                    eut = (if (coilAddon.chemicalEnergyPercent > 0) coilAddon.chemicalEnergyPercent else maxOf(50, 100 - coilLevel * 5)) / 100.0
                }
                CoilMachineKind.MULTI_SMELTER -> parallel = maxOf(1, coilAddon.smelterParallel)
                CoilMachineKind.CUSTOM_COIL_MULTIBLOCK -> {
                    val cm = spec.customMultiplier
                    val coilLevel = maxOf(1, (coilTemp - 1800) / 900)
                    duration = if (cm.durationMultiplier > 0) maxOf(0.01, 1.0 - coilLevel * cm.durationMultiplier) else 1.0
                    eut = if (cm.energyMultiplier > 0) maxOf(0.01, 1.0 - coilLevel * cm.energyMultiplier) else 1.0
                    parallel = if (cm.parallelMultiplier > 0) cm.baseParallel + coilLevel * cm.parallelMultiplier else 1
                }
            }
            coilAddon.setDurationMultiplier(duration)
            coilAddon.setEutMultiplier(eut)
            coilAddon.setParallelMultiplier(parallel)
        }

        /**
         * GTCEu blast furnace rule: the machine's heat is the coil plus 100K per voltage tier above MV. Every 900K
         * above the recipe takes 5% off EU/t, and on a real blast furnace every 1800K gives one perfect overclock.
         */
        fun applyBlastFurnaceModifier(node: CoreModelNode, coilAddon: CoreCatalogAddon, reqTemp: Int, coilTemp: Int, isBlastFurnace: Toggle) {
            val totalMachineTemp = coilTemp + 100 * maxOf(0, (node.targetTier ?: node.recipeTier).ordinal - 2)
            coilAddon.setDurationMultiplier(1.0)
            coilAddon.setParallelMultiplier(1)
            if (reqTemp <= 0 || totalMachineTemp <= reqTemp) {
                coilAddon.setEutMultiplier(1.0)
                node.properties.set(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0)
                return
            }
            val discountAmount = (totalMachineTemp - reqTemp) / 900
            coilAddon.setEutMultiplier(Math.pow(0.95, discountAmount.toDouble()))
            node.properties.set(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, if (isBlastFurnace == Toggle.ON) discountAmount / 2 else 0)
        }
    }

    object Reflectors {
        const val SYNTHETIC_PREFIX = "gtceu:reflector_tier_"
        fun positiveInt(value: Any?) = (value as? Number)?.toInt()?.takeIf { it > 0 }

        fun getReflectorTier(stack: ItemStack): Int {
            stack.tag?.let { tag ->
                for (key in arrayOf("ReflectorTier", "reflector_tier", "Tier")) { if (tag.contains(key)) return tag.getInt(key) }
            }
            return inspectReflectorObject(stack.item, 0) ?: (stack.item as? BlockItem)?.let { inspectReflectorObject(it.block, 0) } ?: 0
        }

        /** Looks for a reflector tier getter or field, then (two levels deep) inside reflector/type fields and getters. */
        fun inspectReflectorObject(obj: Any, depth: Int): Int? {
            for (name in arrayOf("getReflectorTier", "getTier", "getFusionReflectorTier", "reflectorTier")) positiveInt(Reflect.call(obj, name))?.let { return it }
            // Fields are matched by part of their name, so they are listed by hand.
            for (f in obj.javaClass.fields) {
                val name = f.name.lowercase()
                val direct = name == "reflectortier" || name == "tier" || name == "fusionreflectortier"
                val nested = depth < 2 && has(name, "reflector", "type")
                if (!direct && !nested) continue
                try {
                    f.setAccessible(true)
                    val value = f.get(obj)
                    val tier = (if (direct) positiveInt(value) else null) ?: if (nested && value != null && value !== obj) inspectReflectorObject(value, depth + 1) else null
                    if (tier != null) return tier
                } catch (ignored: ReflectiveOperationException) {} catch (ignored: LinkageError) {}
            }
            if (depth >= 2) return null
            for (name in arrayOf("getReflectorType", "getReflector")) {
                val res = Reflect.call(obj, name)
                if (res != null && res !== obj) inspectReflectorObject(res, depth + 1)?.let { return it }
            }
            return null
        }

        fun parseReflectorItem(stack: ItemStack, id: ResourceLocation): CompatGregtechAddons.Reflector? {
            if (stack.isEmpty) return null
            val tier = getReflectorTier(stack)
            if (tier <= 0) return null
            val name = stack.hoverName.string
            val addon = CompatGregtechAddons.Reflector(id.toString(), if (name.isEmpty()) id.toString() else name, text("gui.gtcalcboard.addon.reflector_desc", tier), id, tier)
            addon.setItemStackSample(stack)
            addon.discoverySource = "GTCEu / Star Technology Reflector Item [$id]"
            return addon
        }

        /** Reflector items from the registry, plus a stand-in for each tier 1-5 that no item covers. */
        fun discoverGTCEuReflectors(collector: MutableList<CoreCatalogAddon>) {
            val discoveredTiers = HashSet<Int>()
            if (ForgeRegistries.ITEMS != null) {
                for (item in ForgeRegistries.ITEMS) {
                    val addon = keyOf(item)?.let { parseReflectorItem(ItemStack(item), it) }
                    if (addon != null && !CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) {
                        collector.add(addon)
                        discoveredTiers.add(addon.reflectorTier)
                    }
                }
            }
            for (t in 1..5) {
                if (t in discoveredTiers) continue
                val addon = standardReflector(t, "GTCEu Built-in Reflector Specification")
                if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon)
            }
        }

        fun standardReflector(tier: Int, source: String) = CompatGregtechAddons.Reflector(SYNTHETIC_PREFIX + tier, text("gui.gtcalcboard.addon.reflector_tier_name", tier), text("gui.gtcalcboard.addon.reflector_desc", tier), id("gtceu:fusion_reflector_t$tier"), tier).also { it.discoverySource = source }
        fun tierOf(a: CoreCatalogAddon) = if (a is CompatGregtechAddons.Reflector) a.reflectorTier else 0

        /** Catalog reflectors (or tiers 1-5 when there are none), real items before stand-ins of the same tier. */
        fun getAllReflectors(): List<CoreCatalogAddon> {
            val list = ArrayList(CoreCatalogAddon.Catalog.getInstance().getAddonsByCategory(Category.REFLECTOR))
            if (list.isEmpty()) { for (t in 1..5) list.add(standardReflector(t, "GTCEu Standard Reflector Specification")) }
            val realTiers = list.filter { !it.id.startsWith(SYNTHETIC_PREFIX) && it is CompatGregtechAddons.Reflector }.mapTo(HashSet()) { it.reflectorTier }
            list.removeIf { it.id.startsWith(SYNTHETIC_PREFIX) && it is CompatGregtechAddons.Reflector && it.reflectorTier in realTiers }
            list.sortWith(compareBy<CoreCatalogAddon> { tierOf(it) }.thenBy { it.id.startsWith(SYNTHETIC_PREFIX) }.thenComparator { a, b -> a.getName().compareTo(b.getName(), ignoreCase = true) })
            return list
        }

        fun getAvailableReflectorTiers(): List<Int> {
            val tiers = sortedSetOf(0)
            getAllReflectors().map { tierOf(it) }.filterTo(tiers) { it > 0 }
            if (tiers.size == 1) tiers.addAll(1..5)
            return ArrayList(tiers)
        }

        /** A real reflector item of the tier if there is one, else the stand-in. */
        fun getReflectorForTier(tier: Int): CoreCatalogAddon? {
            if (tier <= 0) return null
            val matching = getAllReflectors().filter { it is CompatGregtechAddons.Reflector && it.reflectorTier == tier }
            return matching.firstOrNull { !it.id.startsWith(SYNTHETIC_PREFIX) } ?: matching.firstOrNull() ?: standardReflector(tier, "GTCEu Standard Reflector Specification")
        }

        fun installReflector(node: CoreModelNode, tier: Int) {
            node.addons.removeIf { it is CompatGregtechAddons.Reflector || it.category === Category.REFLECTOR }
            getReflectorForTier(tier)?.let { node.addons.add(it.copy()) }
            node.markOverclockDirty()
        }
    }

    object Parallel {
        val STATS_CACHE: MutableMap<String, ParallelStats?> = ConcurrentHashMap()
        val PARALLEL_FIELDS = setOf("maxparallel", "currentparallel", "parallel")
        val ABSOLUTE_FIELDS = setOf("isabsolute", "isfixedenergy", "powerconstant", "energyfree")
        val BASE_HATCH_CLS = Reflect.cls("com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine")
        @JvmRecord data class ParallelStats(val maxParallel: Int, val isAbsolute: Toggle)

        fun getParallelStats(stack: ItemStack): ParallelStats? {
            if (stack.isEmpty) return null
            stack.tag?.let { tag ->
                val key = if (tag.contains("Parallel")) "Parallel" else if (tag.contains("MaxParallel")) "MaxParallel" else null
                if (key != null && tag.getInt(key) > 0) return ParallelStats(tag.getInt(key), if (tag.getBoolean("IsAbsolute")) Toggle.ON else Toggle.OFF)
            }
            val blockItem = stack.item as? BlockItem ?: return keyOf(stack.item)?.let { getParallelStats(it.toString()) }
            for (name in arrayOf("getMachineDefinition", "getDefinition")) Reflect.call(blockItem.block, name)?.let { def -> extractStatsFromMachineDef(def)?.let { return it } }
            return keyOf(blockItem.block)?.let { getParallelStats(it.toString()) }
        }

        fun getParallelStats(identifier: String): ParallelStats? = STATS_CACHE.computeIfAbsent(identifier.lowercase().trim().removePrefix("gtceu:")) { computeParallelStats(it) }
        /** Looks the machine up in GTRegistries.MACHINES. */
        fun computeParallelStats(identifier: String) = CompatGregtechReflection.getMachineDefinition(id(if (identifier.contains(":")) identifier else "gtceu:$identifier"))?.let { extractStatsFromMachineDef(it) }

        /** Builds a throwaway machine on a dummy holder to read its parallel, else asks the definition itself. */
        fun extractStatsFromMachineDef(machineDef: Any): ParallelStats? {
            CompatGregtechHatches.dummyHolder()?.let { holder ->
                for (name in arrayOf("createMetaMachine", "createMachine")) Reflect.call(machineDef, name, holder)?.let { machine -> extractStatsFromMachineInstance(machine)?.let { return it } }
            }
            val maxPar = CompatGregtechHatches.EnergyHatches.extractInt(machineDef, "getCurrentParallel", "getMaxParallel", "getParallel", "getMaxParallelAmount")
            val isAbsolute = CompatGregtechHatches.EnergyHatches.extractBoolean(machineDef, "isAbsolute", "isExact", "isFixedEnergy", "isPowerConstant")
            return if (maxPar > 0) ParallelStats(maxPar, if (isAbsolute) Toggle.ON else Toggle.OFF) else null
        }

        /** Getters first, then fields up the class chain. A hatch class that overrides modifyRecipe counts as absolute. */
        fun extractStatsFromMachineInstance(machine: Any): ParallelStats? {
            var maxPar = CompatGregtechHatches.EnergyHatches.extractInt(machine, "getCurrentParallel", "getMaxParallel", "getParallel", "getMaxParallelAmount")
            var isAbsolute = CompatGregtechHatches.EnergyHatches.extractBoolean(machine, "isAbsolute", "isExact", "isFixedEnergy", "isPowerConstant", "isEnergyFree", "hasFixedEnergy")
            if (maxPar <= 0) (scanFields(machine, PARALLEL_FIELDS) { it is Number && it.toInt() > 0 } as? Number)?.let { maxPar = it.toInt() }
            if (!isAbsolute) isAbsolute = scanFields(machine, ABSOLUTE_FIELDS) { it == true } != null
            if (!isAbsolute && BASE_HATCH_CLS != null && machine.javaClass != BASE_HATCH_CLS) isAbsolute = machine.javaClass.methods.any { it.name == "modifyRecipe" && it.declaringClass != BASE_HATCH_CLS }
            return if (maxPar > 0) ParallelStats(maxPar, if (isAbsolute) Toggle.ON else Toggle.OFF) else null
        }

        fun scanFields(machine: Any, names: Set<String>, accept: (Any?) -> Boolean): Any? {
            for (cls in generateSequence<Class<*>>(machine.javaClass) { it.superclass }.takeWhile { it != Any::class.java }) {
                for (f in cls.declaredFields) {
                    if (f.name.lowercase() !in names) continue
                    try {
                        f.setAccessible(true)
                        val v = f.get(machine)
                        if (accept(v)) return v
                    } catch (ignored: ReflectiveOperationException) {}
                }
            }
            return null
        }

        fun parallelAddon(id: ResourceLocation, name: String, stats: ParallelStats, sample: ItemStack?, source: String) = CompatGregtechAddons.ParallelHatch(id.toString(), name, text(if (stats.isAbsolute == Toggle.ON) "gui.gtcalcboard.addon.absolute_parallel_hatch_desc" else "gui.gtcalcboard.addon.parallel_hatch_desc", stats.maxParallel.toString()), id, stats.maxParallel, stats.isAbsolute).also {
            if (sample != null) it.setItemStackSample(sample)
            it.discoverySource = source
        }

        /** Parallel hatches from the GTCEu machine registry, or the default GTCEu set when none are found. */
        fun discoverGTCEuParallelHatches(collector: MutableList<CoreCatalogAddon>) {
            val registrySuccess = CompatGregtechHatches.scanMachineRegistry { processParallelMachineDefinition(it, collector) }
            if (!registrySuccess || collector.none { it.category === Category.PARALLEL }) registerDefaultParallelHatches(collector)
        }

        fun processParallelMachineDefinition(machineDef: Any, collector: MutableList<CoreCatalogAddon>): Boolean {
            val id = CompatGregtechReflection.getMachineId(machineDef)
            if (id == null || !id.path.lowercase().contains("parallel")) return false
            val stats = extractStatsFromMachineDef(machineDef) ?: getParallelStats(id.toString())
            if (stats == null || stats.maxParallel <= 1) return false
            val stack = getItemStackForDef(machineDef, id)
            val addon = parallelAddon(id, stack?.takeIf { !it.isEmpty }?.hoverName?.string ?: CompatGregtechHatches.formatDisplayName(id), stats, stack, "GTCEu Machine Registry [$id]")
            if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon)
            return true
        }

        /** GTCEu's parallel hatch sizes per tier; Star Technology's IV hatch gives 8 instead of 16. */
        fun registerDefaultParallelHatches(collector: MutableList<CoreCatalogAddon>) {
            val tiers = arrayOf("EV", "IV", "LuV", "ZPM", "UV", "UHV", "UEV", "UIV", "UXV", "OpV", "MAX")
            val parallels = intArrayOf(4, if (CoreUtil.ModCompat.isStarTLoaded()) 8 else 16, 64, 256, 1024, 4096, 16384, 65536, 262144, 1048576, 4194304)
            for (i in tiers.indices) {
                val hatchId = id("gtceu:" + tiers[i].lowercase() + "_parallel_hatch")
                val addon = CompatGregtechAddons.ParallelHatch(hatchId.toString(), tiers[i] + " Parallel Control Hatch", text("gui.gtcalcboard.addon.parallel_hatch_desc", parallels[i].toString()), hatchId, parallels[i], Toggle.OFF)
                if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon)
            }
        }

        fun getItemStackForDef(machineDef: Any, id: ResourceLocation): ItemStack? {
            (Reflect.call(machineDef, "asItem") as? Item)?.let { return ItemStack(it) }
            if (ForgeRegistries.ITEMS != null) {
                val item = item(id)
                if (item != null && item !== Items.AIR) return ItemStack(item)
            }
            return null
        }

        fun parseParallelHatch(stack: ItemStack, id: ResourceLocation): CompatGregtechAddons.ParallelHatch? {
            val stats = getParallelStats(stack)?.takeIf { it.maxParallel > 1 } ?: return null
            val name = stack.hoverName.string
            return parallelAddon(id, if (name.isEmpty()) id.path else name, stats, stack, "GTCEu MetaMachine Parallel Hatch API [$id]")
        }
    }

    /** GTCEu fusion reactors: tier from start energy or machine, minimum voltage, reflector bonus. */
    object Fusion {
        val FUSION_MK2 = id("gtceu:zpm_fusion_reactor")
        val FUSION_MK3 = id("gtceu:uv_fusion_reactor")
        val FUSION_MK4 = id("gtceu:uev_fusion_reactor")
        val FUSION_MK5 = id("gtceu:uxv_fusion_reactor")
        val REFLECTOR_FUSION = setOf(id("start_core:reflector_fusion_reactor_i"), id("start_core:reflector_fusion_reactor_ii"), id("start_core:reflector_fusion_reactor_iii"), id("start_core:reflector_fusion_reactor"), id("gtceu:reflector_fusion_reactor_i"), id("gtceu:reflector_fusion_reactor_ii"), id("gtceu:reflector_fusion_reactor_iii"), id("gtceu:reflector_fusion_reactor"))
        val FUSION_MACHINES = setOf(id("gtceu:luv_fusion_reactor"), FUSION_MK2, FUSION_MK3, FUSION_MK4, FUSION_MK5)
        fun isFusionCategory(catId: ResourceLocation?) = catId != null && (catId.toString() == "gtceu:fusion_reactor" || catId in REFLECTOR_FUSION)

        fun isFusion(node: CoreModelNode): Boolean {
            if (node.euToStart > 0 || node.requiredReflectorTier > 0 || isFusionCategory(node.recipeCategoryId)) return true
            val icon = node.machineIcon
            return icon != null && (icon in FUSION_MACHINES || icon in REFLECTOR_FUSION)
        }

        /** By start energy (GTCEu caps: 160M, 320M, 640M EU), else by the machine. */
        fun getFusionTier(node: CoreModelNode): Int {
            val startEU = node.euToStart
            if (startEU > 0) return if (startEU <= 160_000_000L) 1 else if (startEU <= 320_000_000L) 2 else if (startEU <= 640_000_000L) 3 else 4
            val icon = node.machineIcon ?: return 1
            if (FUSION_MK2 == icon || (icon in REFLECTOR_FUSION && icon.path.endsWith("_ii"))) return 2
            if (FUSION_MK3 == icon || (icon in REFLECTOR_FUSION && icon.path.endsWith("_iii"))) return 3
            if (FUSION_MK4 == icon) return 4
            return if (FUSION_MK5 == icon) 5 else 1
        }

        fun getMinFusionVoltageTier(node: CoreModelNode) = when (getFusionTier(node)) {
            1 -> Voltage.LuV
            2 -> Voltage.ZPM
            3 -> Voltage.UV
            4 -> Voltage.UEV
            else -> Voltage.UXV
        }

        /** Each reflector tier above the recipe's requirement is one extra overclock. */
        fun getReflectorOverclockDelta(node: CoreModelNode): Int {
            val req = node.requiredReflectorTier
            return if (req <= 0) 0 else maxOf(0, node.installedReflectorTier - req)
        }
    }
}
