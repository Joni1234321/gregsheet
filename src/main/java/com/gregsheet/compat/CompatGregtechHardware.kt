package com.gregsheet.compat
import com.gregtechceu.gtceu.api.block.IMachineBlock
import com.gregtechceu.gtceu.api.machine.MachineDefinition
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition
import com.gregtechceu.gtceu.api.registry.GTRegistries
import com.gregtechceu.gtceu.common.block.CoilBlock
import com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine
import com.gregsheet.core.*
import com.gregsheet.core.CoreCatalogAddon.Category
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraft.world.level.block.Block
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
        val STANDARD_COILS = listOf("gtceu:cupronickel_coil_block" to "Cupronickel", "gtceu:kanthal_coil_block" to "Kanthal",
            "gtceu:nichrome_coil_block" to "Nichrome", "gtceu:rtm_alloy_coil_block" to "RTM Alloy", "gtceu:hssg_coil_block" to "HSS-G",
            "gtceu:naquadah_coil_block" to "Naquadah", "gtceu:trinium_coil_block" to "Trinium", "gtceu:tritanium_coil_block" to "Tritanium")
        fun otherSpelling(key: String) = if (key.endsWith("_block")) key.removeSuffix("_block") else key + "_block"
        data class CoilStats(val temperature: Int, val pyrolyseSpeedPercent: Int, val crackingEnergyPercent: Int, val chemicalSpeedPercent: Int,
            val chemicalEnergyPercent: Int, val smelterParallel: Int, val smelterEUt: Int)
        fun isHeatingCoil(id: ResourceLocation?) = id != null && getCoilStats(id.toString()) != null
        fun getCoilStats(block: Block): CoilStats? = statsOf(block) ?: keyOf(block)?.let { getCoilStats(it.toString()) }

        /** What GregTech says about the coil block, else the fallback list. */
        fun getCoilStats(coilIdentifier: String): CoilStats? {
            val key = coilIdentifier.lowercase().trim()
            STATS_CACHE[key]?.let { return it }
            val stats = computeCoilStatsFromRegistry(key) ?: FALLBACK[key] ?: FALLBACK[otherSpelling(key)]
            if (stats != null) STATS_CACHE[key] = stats
            return stats
        }

        fun computeCoilStatsFromRegistry(key: String) = id(if (key.contains(":")) key else "gtceu:$key")?.let { statsOf(block(it)) }

        /** Null for a block that is not a heating coil. */
        fun statsOf(block: Block?) = (block as? CoilBlock)?.coilType?.let { statsFor(it.coilTemperature, it.tier, it.level, it.energyDiscount) }

        /**
         * GTRecipeModifiers' coil bonuses: the multi smelter runs 32 per coil level at that / (2 x energy discount) EU/t, the pyrolyse oven, cracker and (Star
         * Technology) chemical reactor follow the coil tier.
         */
        fun statsFor(heat: Int, tier: Int, level: Int, discount: Int): CoilStats {
            val crackDiscount = if (tier <= 9) tier * 0.1 else 0.9 + (tier - 9) * 0.025
            val smelterParallel = 32 * maxOf(1, level)
            return CoilStats(heat, if (tier == 0) 75 else 50 * (tier + 1), maxOf(1, Math.floor((1.0 - crackDiscount) * 100.0 + EPS).toInt()), 75 + tier * 25,
                maxOf(50, 100 - tier * 5), smelterParallel, maxOf(1.0, 4L * smelterParallel / (8.0 * maxOf(1, discount))).toInt())
        }

        fun coilAddon(id: ResourceLocation, name: String, stats: CoilStats,
            sample: ItemStack?) = CompatGregtechAddons.Coil(id.toString(), name, "", id, stats).also {
            if (sample != null) it.itemStackSample = sample
            it.discoverySource = "GTCEu ICoilType Block API [$id]"
        }

        fun parseCoilBlock(stack: ItemStack, id: ResourceLocation): CompatGregtechAddons.Coil? {
            val stats = getCoilStats((stack.item as? BlockItem ?: return null).block) ?: return null
            val name = stack.hoverName.string
            return coilAddon(id, if (name.isEmpty()) id.toString() else name, stats, stack)
        }

        /**
         * What the coil gives this machine, a line each, for its tooltip. Tried on a copy, because fitting a coil also sets the card's perfect overclocks. The
         * tier named is the first that has room for all of them.
         */
        fun effects(node: CoreModelNode, coil: CoreCatalogAddon): List<String> {
            val trial = node.copy()
            val fitted = tailorCoilAddon(coil, trial)
            val perfect = trial.properties.get(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT)
            val needed = Voltage.entries[minOf(maxOf(node.recipeTier, Voltage.LV).ordinal + perfect, Voltage.MAX.ordinal)]
            return listOfNotNull(
                if (fitted.parallelMultiplier > 1) tr("config.coil.parallel", fitted.parallelMultiplier) else null,
                if (fitted.durationMultiplier != 1.0) tr("config.coil.speed", Math.round(100 / fitted.durationMultiplier)) else null,
                if (fitted.eutMultiplier != 1.0) tr("config.coil.less_power", Math.round(100 - 100 * fitted.eutMultiplier)) else null,
                when {
                    perfect == 0 -> null
                    (node.targetTier ?: node.recipeTier) < needed -> tr("config.coil.perfect_needs", perfect, needed.name)
                    else -> tr("config.coil.perfect", perfect)
                }).ifEmpty { listOf(tr("config.coil.none")) }
        }

        fun discoverGTCEuCoils(list: MutableList<CoreCatalogAddon>) {
            if (ForgeRegistries.BLOCKS == null) return
            for ((key, block) in ForgeRegistries.BLOCKS.entries) {
                val id = key.location()
                if (!id.path.lowercase().contains("coil")) continue
                val stats = statsOf(block) ?: continue
                val stack = ItemStack(block.asItem())
                val addon = coilAddon(id, if (!stack.isEmpty) stack.hoverName.string else block.name.string, stats, if (stack.isEmpty) null else stack)
                if (!CompatGregtechAddons.Crawler.containsAddonId(list, addon.id)) list.add(addon)
            }
        }

        fun tailorCoilAddon(source: CoreCatalogAddon, node: CoreModelNode) = source.copy().also { CoilModifiers.applyCoilModifiers(node, it) }

        val standardCoils get() = STANDARD_COILS.map { (key, name) ->
            val stats = getCoilStats(key)!!
            CompatGregtechAddons.Coil(key, name, "", id(key), stats).also { it.discoverySource = "GTCEu Standard Coil Specification" }
        }

        /** 0 when the coil is unknown. */
        fun coilTemperature(coil: CoreCatalogAddon) = if (coil is CompatGregtechAddons.Coil) coil.coilTemperature else getCoilStats(coil.id)?.temperature ?: 0

        /** Catalog coils plus the standard ones, coolest first; an unknown temperature counts as 1800K. */
        val allCoils: MutableList<CoreCatalogAddon> get() {
            val map = LinkedHashMap<String, CoreCatalogAddon>()
            for (c in CoreCatalogAddon.Catalog.getAddonsByCategory(Category.COIL)) map.putIfAbsent(c.id, c)
            for (std in standardCoils) map.putIfAbsent(std.id, std)
            return ArrayList(map.values).apply {
                sortWith(compareBy<CoreCatalogAddon> { coilTemperature(it).let { t -> if (t <= 0) 1800 else t } }.thenBy { it.name })
            }
        }

        fun getCoilShortLabel(coil: CoreCatalogAddon): String {
            val temp = coilTemperature(coil).let { if (it <= 0) 1800 else it }
            val name = (coil.name.takeIf { !it.isBlank() } ?: coil.id.substringAfter(':')).replace(" Coil Block", "").replace(" Alloy", "").replace(" Coil", "")
                .replace(" Block", "").trim()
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
            val isCoilMb = node.isMultiblock
                && (node.machineIcon?.let { CoreCatalogMultiblocks.isCoilMultiblock(it) } ?: node.multiblockWorkstation?.let { CoreCatalogMultiblocks.isCoilMultiblock(it) } ?: CoreCatalogMultiblocks.isCoilRecipeCategory(node.recipeCategoryId))
            return if (isCoilMb) 1800 else 0
        }

        /** The installed coil's numbers; none or an unknown one counts as cupronickel. */
        fun getInstalledCoilStats(node: CoreModelNode) = getInstalledCoil(node)?.let { getCoilStats(it.id) } ?: getCoilStats("gtceu:cupronickel_coil_block")

        /** The coolest coil that reaches the temperature, else the hottest there is. */
        fun getCoilForTemperature(requiredTemp: Int): CoreCatalogAddon {
            val coils = allCoils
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

    /** How a coil machine uses its coil: by its modifiers and recipe types, else a known list. */
    object CoilModifiers {
        enum class CoilMachineKind { BLAST_FURNACE, PYROLYSE_OVEN, CRACKING_UNIT, CHEMICAL_REACTOR, MULTI_SMELTER, GENERIC }

        val CONFIG_HOLDER_CLS = Reflect.cls("com.gregtechceu.gtceu.config.ConfigHolder")
        val KIND_CACHE: MutableMap<ResourceLocation, CoilMachineKind> = ConcurrentHashMap()
        val KNOWN_COIL_MACHINE_KINDS = mapOf(id("gtceu:pyrolyse_oven") to CoilMachineKind.PYROLYSE_OVEN,
            id("gtceu:liquefaction_tower") to CoilMachineKind.PYROLYSE_OVEN, id("gtceu:nuclear_fuel_factory") to CoilMachineKind.PYROLYSE_OVEN,
            id("gtceu:electric_blast_furnace") to CoilMachineKind.BLAST_FURNACE, id("gtceu:alloy_blast_smelter") to CoilMachineKind.BLAST_FURNACE,
            id("gtceu:mega_blast_furnace") to CoilMachineKind.BLAST_FURNACE, id("gtceu:cracking_unit") to CoilMachineKind.CRACKING_UNIT,
            id("gtceu:cracker") to CoilMachineKind.CRACKING_UNIT, id("gtceu:super_cracker") to CoilMachineKind.CRACKING_UNIT,
            id("gtceu:multi_smelter") to CoilMachineKind.MULTI_SMELTER)
        val KNOWN_CHEMICAL_REACTOR_IDS = setOf(id("gtceu:large_chemical_reactor"), id("gtceu:extreme_chemical_reactor"),
            id("gtceu:industrial_chemical_reactor"))

        /** Chemical reactors get coil bonuses on Star Technology, or when GTCEu's lcrCoilBenefits config is on. */
        fun isStarTCoilReactor() = ModCompat.isStarTLoaded() || CompatStarTech.Reflection.STAR_T_LOADED == ON
            || Reflect.get(Reflect.get(Reflect.getStatic(CONFIG_HOLDER_CLS, "INSTANCE"), "machines"), "lcrCoilBenefits") == true
        fun getCoilMachineKind(machineId: ResourceLocation?) = if (machineId == null) CoilMachineKind.GENERIC
            else KIND_CACHE.computeIfAbsent(machineId) { readMachineKind(it) }
        fun clearCache() { KIND_CACHE.clear() }

        fun readMachineKind(machineId: ResourceLocation): CoilMachineKind {
            val def = CompatGregtechReflection.getMachineDefinition(machineId) ?: return knownKind(machineId) ?: CoilMachineKind.GENERIC
            if (def !is MultiblockMachineDefinition || def.isGenerator) return CoilMachineKind.GENERIC
            return inspectRecipeModifiers(def)?.takeIf { it != CoilMachineKind.GENERIC } ?: def.recipeTypes.orEmpty()
                .firstNotNullOfOrNull { rt -> CoreCatalogMultiblocks.extractRecipeTypeId(rt)?.let { knownKind(it) } } ?: CoilMachineKind.GENERIC
        }

        /** A modifier's toString can throw. */
        fun inspectRecipeModifiers(def: MachineDefinition) =
            attempt { CompatGregtechReflection.getRecipeModifiers(def).firstNotNullOfOrNull { classifyModifierObject(it) } }

        /** By the modifier's name, else its text (KubeJS modifiers are wrapped in Rhino objects). */
        fun classifyModifierObject(modifier: Any): CoilMachineKind? {
            val modId = CompatGregtechReflection.getRecipeModifierName(modifier)
            if (modId != null && !modId.isBlank()) matchModifierDescriptor(modId.lowercase())?.let { return it }
            return matchModifierDescriptor(StringBuilder().also { collectDescriptor(modifier, it, 0) }.toString().lowercase())
        }

        fun collectDescriptor(obj: Any, sb: StringBuilder, depth: Int) {
            sb.append(obj.javaClass.name).append(' ').append(obj).append(' ')
            for (f in obj.javaClass.declaredFields) {
                attempt {
                    f.setAccessible(true)
                    val v = f.get(obj)
                    if (v != null && v !== obj) {
                        sb.append(v.javaClass.name).append(' ').append(v).append(' ')
                        if (depth < 1 && has(v.javaClass.name, "rhino", "kubejs")) collectDescriptor(v, sb, depth + 1)
                    }
                }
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

        /** The kind from the list of known machine and recipe type ids; null if it is not on it. */
        fun knownKind(id: ResourceLocation) =
            KNOWN_COIL_MACHINE_KINDS[id] ?: if (id in KNOWN_CHEMICAL_REACTOR_IDS && isStarTCoilReactor()) CoilMachineKind.CHEMICAL_REACTOR else null

        /** Sets the coil addon's duration, EU/t and parallel multipliers for the machine it goes into, by GTCEu's coil rules. */
        fun applyCoilModifiers(node: CoreModelNode, coilAddon: CoreCatalogAddon) {
            val targetId = node.machineIcon ?: node.multiblockWorkstation ?: node.recipeCategoryId?.let { CoreCatalogCapabilities.getCapability(it).defaultWorkstation ?: it } ?: return
            val kind = getCoilMachineKind(targetId)
            val reqTemp = node.recipeTemperature
            val coilTemp = coilAddon.coilTemperature
            // Only the blast furnace gets perfect overclocks from its coil; it sets the count itself below.
            node.properties.set(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0)
            var duration = 1.0
            var eut = 1.0
            var parallel = 1
            when (kind) {
                CoilMachineKind.BLAST_FURNACE, CoilMachineKind.GENERIC -> {
                    applyBlastFurnaceModifier(node, coilAddon, reqTemp, coilTemp, toggle(kind == CoilMachineKind.BLAST_FURNACE))
                    return
                }
                CoilMachineKind.PYROLYSE_OVEN -> {
                    val pyroSpeed = coilAddon.pyrolyseSpeedPercent
                    val speedMult = when {
                        pyroSpeed > 0 && (pyroSpeed != 100 || coilTemp >= 2700) -> pyroSpeed / 100.0
                        coilTemp < 2700 -> 0.75
                        else -> 1.0 + (0.50 * maxOf(0, (coilTemp - 2700) / 900))
                    }
                    duration = 1.0 / maxOf(0.01, speedMult)
                }
                CoilMachineKind.CRACKING_UNIT -> eut = coilAddon.crackingEnergyPercent / 100.0
                CoilMachineKind.CHEMICAL_REACTOR -> {
                    val coilLevel = maxOf(0, (coilTemp - 1800) / 900)
                    duration = 100.0 / maxOf(1, if (coilAddon.chemicalSpeedPercent > 0) coilAddon.chemicalSpeedPercent else 75 + coilLevel * 25)
                    eut = (if (coilAddon.chemicalEnergyPercent > 0) coilAddon.chemicalEnergyPercent else maxOf(50, 100 - coilLevel * 5)) / 100.0
                }
                CoilMachineKind.MULTI_SMELTER -> parallel = maxOf(1, coilAddon.smelterParallel)
            }
            coilAddon.durationMultiplier = duration
            coilAddon.eutMultiplier = eut
            coilAddon.parallelMultiplier = parallel
        }

        /**
         * GTCEu blast furnace rule: the machine's heat is the coil plus 100K per voltage tier above MV. Every 900K
         * above the recipe takes 5% off EU/t, and on a real blast furnace every 1800K gives one perfect overclock.
         */
        fun applyBlastFurnaceModifier(node: CoreModelNode, coilAddon: CoreCatalogAddon, reqTemp: Int, coilTemp: Int, isBlastFurnace: Toggle) {
            val totalMachineTemp = coilTemp + 100 * maxOf(0, (node.targetTier ?: node.recipeTier).ordinal - 2)
            coilAddon.durationMultiplier = 1.0
            coilAddon.parallelMultiplier = 1
            if (reqTemp <= 0 || totalMachineTemp <= reqTemp) {
                coilAddon.eutMultiplier = 1.0
                node.properties.set(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0)
                return
            }
            val discountAmount = (totalMachineTemp - reqTemp) / 900
            coilAddon.eutMultiplier = Math.pow(0.95, discountAmount.toDouble())
            node.properties.set(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, if (isBlastFurnace == ON) discountAmount / 2 else 0)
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
            for (name in arrayOf("getTier", "reflectorTier")) positiveInt(Reflect.call(obj, name))?.let { return it }
            // Fields are matched by part of their name, so they are listed by hand.
            for (f in obj.javaClass.fields) {
                val name = f.name.lowercase()
                val direct = name == "reflectortier" || name == "tier" || name == "fusionreflectortier"
                val nested = depth < 2 && has(name, "reflector", "type")
                if (!direct && !nested) continue
                try {
                    f.setAccessible(true)
                    val value = f.get(obj)
                    val tier = (if (direct) positiveInt(value) else null) ?: if (nested && value != null && value !== obj) inspectReflectorObject(value,
                        depth + 1) else null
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
            val addon = CompatGregtechAddons.Reflector(id.toString(), if (name.isEmpty()) id.toString() else name, tr("addon.reflector_desc", tier), id, tier)
            addon.itemStackSample = stack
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

        fun standardReflector(tier: Int, source: String) = CompatGregtechAddons.Reflector(SYNTHETIC_PREFIX + tier, tr("addon.reflector_tier_name", tier),
            tr("addon.reflector_desc", tier), id("gtceu:fusion_reflector_t$tier"), tier).also {
            it.discoverySource = source
        }
        fun tierOf(a: CoreCatalogAddon) = if (a is CompatGregtechAddons.Reflector) a.reflectorTier else 0

        /** Catalog reflectors (or tiers 1-5 when there are none), real items before stand-ins of the same tier. */
        val allReflectors: List<CoreCatalogAddon> get() {
            val list = ArrayList(CoreCatalogAddon.Catalog.getAddonsByCategory(Category.REFLECTOR))
            if (list.isEmpty()) { for (t in 1..5) list.add(standardReflector(t, "GTCEu Standard Reflector Specification")) }
            val realTiers = list.filter { !it.id.startsWith(SYNTHETIC_PREFIX) && it is CompatGregtechAddons.Reflector }.mapTo(HashSet()) { it.reflectorTier }
            list.removeIf { it.id.startsWith(SYNTHETIC_PREFIX) && it is CompatGregtechAddons.Reflector && it.reflectorTier in realTiers }
            list.sortWith(compareBy<CoreCatalogAddon> { tierOf(it) }.thenBy { it.id.startsWith(SYNTHETIC_PREFIX) }.thenComparator { a, b -> a.name.compareTo(b.name,
                ignoreCase = true) })
            return list
        }

        val availableReflectorTiers: List<Int> get() {
            val tiers = sortedSetOf(0)
            allReflectors.map { tierOf(it) }.filterTo(tiers) { it > 0 }
            if (tiers.size == 1) tiers.addAll(1..5)
            return ArrayList(tiers)
        }

        /** A real reflector item of the tier if there is one, else the stand-in. */
        fun getReflectorForTier(tier: Int): CoreCatalogAddon? {
            if (tier <= 0) return null
            val matching = allReflectors.filter { it is CompatGregtechAddons.Reflector && it.reflectorTier == tier }
            return matching.firstOrNull { !it.id.startsWith(SYNTHETIC_PREFIX) } ?: matching.firstOrNull() ?: standardReflector(tier,
                "GTCEu Standard Reflector Specification")
        }

        fun installReflector(node: CoreModelNode, tier: Int) {
            node.addons.removeIf { it is CompatGregtechAddons.Reflector || it.category === Category.REFLECTOR }
            getReflectorForTier(tier)?.let { node.addons.add(it.copy()) }
            node.markOverclockDirty()
        }
    }

    object Parallel {
        val STATS_CACHE: MutableMap<String, ParallelStats?> = ConcurrentHashMap()
        data class ParallelStats(val maxParallel: Int, val isAbsolute: Toggle)

        fun getParallelStats(stack: ItemStack): ParallelStats? {
            if (stack.isEmpty) return null
            stack.tag?.let { tag ->
                val key = when {
                    tag.contains("Parallel") -> "Parallel"
                    tag.contains("MaxParallel") -> "MaxParallel"
                    else -> null
                }
                if (key != null && tag.getInt(key) > 0) return ParallelStats(tag.getInt(key), toggle(tag.getBoolean("IsAbsolute")))
            }
            val blockItem = stack.item as? BlockItem ?: return keyOf(stack.item)?.let { getParallelStats(it.toString()) }
            (blockItem.block as? IMachineBlock)?.definition?.let { def -> extractStatsFromMachineDef(def)?.let { return it } }
            return keyOf(blockItem.block)?.let { getParallelStats(it.toString()) }
        }

        fun getParallelStats(identifier: String): ParallelStats? =
            STATS_CACHE.computeIfAbsent(identifier.lowercase().trim().removePrefix("gtceu:")) { computeParallelStats(it) }
        /** Looks the machine up in GTRegistries.MACHINES. */
        fun computeParallelStats(identifier: String) = CompatGregtechReflection.getMachineDefinition(id(if (identifier.contains(":")) identifier else "gtceu:$identifier"))?.let {
            extractStatsFromMachineDef(it)
        }

        /** Null when the machine is not a parallel hatch. A hatch class that changes modifyRecipe counts as absolute (Star Technology). */
        fun extractStatsFromMachineDef(def: MachineDefinition): ParallelStats? {
            val hatch = CompatGregtechHatches.offWorldMachine(def) as? ParallelHatchPartMachine ?: return null
            return ParallelStats(hatch.currentParallel,
                toggle(hatch.javaClass != ParallelHatchPartMachine::class.java && hatch.javaClass.methods.any { it.name == "modifyRecipe" && it.declaringClass != ParallelHatchPartMachine::class.java }))
        }

        fun parallelAddon(id: ResourceLocation, name: String, stats: ParallelStats, sample: ItemStack?, source: String) = CompatGregtechAddons.ParallelHatch(id.toString(),
            name, tr(if (stats.isAbsolute == ON) "addon.absolute_parallel_hatch_desc" else "addon.parallel_hatch_desc", stats.maxParallel.toString()),
            id, stats.maxParallel, stats.isAbsolute).also {
            if (sample != null) it.itemStackSample = sample
            it.discoverySource = source
        }

        /** Parallel hatches from GTCEu's machine registry. */
        fun discoverGTCEuParallelHatches(collector: MutableList<CoreCatalogAddon>) {
            CompatGregtechHatches.scanMachineRegistry { processParallelMachineDefinition(it, collector) }
        }

        fun processParallelMachineDefinition(def: MachineDefinition, collector: MutableList<CoreCatalogAddon>): Boolean {
            val id = def.id
            if (!id.path.lowercase().contains("parallel")) return false
            val stats = extractStatsFromMachineDef(def)?.takeIf { it.maxParallel > 1 } ?: return false
            val stack = item(id)?.takeIf { it !== Items.AIR }?.let { ItemStack(it) }
            val addon = parallelAddon(id, stack?.takeIf { !it.isEmpty }?.hoverName?.string ?: RecipeConversion.formatName(id.path), stats, stack,
                "GTCEu Machine Registry [$id]")
            if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon)
            return true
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
        val REFLECTOR_FUSION = setOf(id("start_core:reflector_fusion_reactor_i"), id("start_core:reflector_fusion_reactor_ii"),
            id("start_core:reflector_fusion_reactor_iii"), id("start_core:reflector_fusion_reactor"), id("gtceu:reflector_fusion_reactor_i"),
            id("gtceu:reflector_fusion_reactor_ii"), id("gtceu:reflector_fusion_reactor_iii"), id("gtceu:reflector_fusion_reactor"))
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
            if (startEU > 0) return when { startEU <= 160_000_000L -> 1; startEU <= 320_000_000L -> 2; startEU <= 640_000_000L -> 3; else -> 4 }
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
