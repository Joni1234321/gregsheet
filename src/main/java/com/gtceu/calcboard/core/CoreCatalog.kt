package com.gtceu.calcboard.core
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.keyOf
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.function.*
import net.minecraft.core.RegistryAccess
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.*
import net.minecraft.world.item.crafting.*
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.registries.ForgeRegistries
object CoreCatalog {
    /** Client-side recipes and language, kept behind an interface so the core has no client code. */
    interface LevelRecipes {
        val isRecipeBakingComplete: Boolean
        fun collectClientRecipes(collector: Consumer<ItemStack>)
        fun getRecipeResultItem(recipe: Recipe<*>?): ItemStack
        val selectedLanguage: String
        val registryAccess: RegistryAccess? get() = null
    }

    object NativeSearch {
        @JvmStatic fun createRecipe(templateNode: CoreModelNode, itemId: ResourceLocation, categoryId: String, categoryName: String, nodeSupplier: Supplier<CoreModelNode>): CoreModelRecipe.Searchable {
            val displayName = templateNode.name!!
            val inputNames = ArrayList<String>()
            val inputIds = ArrayList<ResourceLocation>()
            populateStackMetadata(templateNode.inputs, inputNames, inputIds)
            val outputNames = ArrayList<String>()
            val outputIds = ArrayList<ResourceLocation>()
            populateStackMetadata(templateNode.outputs, outputNames, outputIds)
            outputIds.add(itemId)
            outputNames.add(displayName.lowercase())
            val ws = StringBuilder()
            templateNode.machineIcon?.let { appendId(ws, it) }
            for (wsId in templateNode.availableWorkstations) { if (wsId != null) appendId(ws, wsId) }
            return CoreModelRecipe.Searchable(nodeSupplier, id("gtcalcboard:native/" + itemId.namespace + "/" + itemId.path), displayName, itemId.namespace.intern(), categoryId.intern(), categoryName.intern(), buildSearchIndex(inputNames, inputIds, displayName, templateNode), buildSearchIndex(outputNames, outputIds, displayName, templateNode), inputIds.toTypedArray(), outputIds.toTypedArray(), inputNames.toTypedArray(), outputNames.toTypedArray(), Toggle.ON, ws.toString().trim())
        }

        fun appendId(sb: StringBuilder, rl: ResourceLocation) { sb.append(rl.toString().lowercase()).append(' ').append(rl.path.lowercase()).append(' ') }

        fun populateStackMetadata(stacks: List<CoreModelRecipe.Stack?>, names: MutableList<String>, ids: MutableList<ResourceLocation>) {
            for (stack in stacks) {
                if (stack == null) continue
                stack.id?.let { ids.add(it) }
                if (!stack.getDisplayName().isEmpty()) { names.add(stack.getDisplayName().lowercase()) }
                if (stack.isStressUnit) names.addAll(listOf("su", "stress", "units", "kinetic"))
            }
        }

        fun buildSearchIndex(names: List<String>, ids: List<ResourceLocation>, displayName: String, node: CoreModelNode): String {
            val sb = StringBuilder()
            for (name in names) sb.append(name).append(' ')
            for (rl in ids) appendId(sb, rl)
            sb.append(displayName.lowercase()).append(' ')
            if (node.isGenerator) sb.append("generator generator_node ")
            node.energyType?.let { sb.append(it.name.lowercase()).append(' ') }
            return sb.toString().trim()
        }
    }

    /** Base voltage tier and base EU/t output of the large turbines, by controller or recipe type id. */
    object Turbines {
        val TURBINE_BASE_TIERS: MutableMap<ResourceLocation, Voltage> = ConcurrentHashMap()
        val TURBINE_BASE_PRODUCTIONS: MutableMap<ResourceLocation, Double> = ConcurrentHashMap()
        /** Known turbine ids (the built-in ones below), used when nothing was registered for an id. */
        val KNOWN_TIERS = HashMap<ResourceLocation, Voltage>()
        init { baseline { controller, category, tier, _ -> for (s in listOfNotNull(controller, category)) KNOWN_TIERS[id(s)!!] = tier } }
        @JvmStatic fun classifyTurbineId(turbineId: ResourceLocation?) = KNOWN_TIERS[turbineId]

        fun registerTurbineTierAndProduction(turbineId: ResourceLocation, baseTier: Voltage?, baseProduction: Double) {
            if (baseTier != null) TURBINE_BASE_TIERS[turbineId] = baseTier
            if (baseProduction > 0) TURBINE_BASE_PRODUCTIONS[turbineId] = baseProduction
        }

        @JvmStatic fun clear() {
            TURBINE_BASE_TIERS.clear()
            TURBINE_BASE_PRODUCTIONS.clear()
        }

        fun registerBaselineTurbines() = baseline { controller, category, tier, production -> CoreCatalogMultiblocks.registerTurbine(controller?.let { id(it) }, category?.let { id(it) }, tier, production) }

        /** The built-in turbines: controller, recipe type, base tier and base EU/t. */
        fun baseline(turbine: (String?, String?, Voltage, Double) -> Unit) {
            turbine("gtceu:large_steam_turbine", "gtceu:steam_turbine", Voltage.HV, 1024.0)
            turbine("gtceu:steam_large_turbine", "gtceu:steam_turbine_fuels", Voltage.HV, 1024.0)
            turbine(null, "gtceu:steam_turbine_superheated", Voltage.HV, 1024.0)
            turbine("gtceu:large_gas_turbine", "gtceu:gas_turbine", Voltage.EV, 4096.0)
            turbine("gtceu:gas_large_turbine", "gtceu:gas_turbine_fuels", Voltage.EV, 4096.0)
            turbine("gtceu:large_plasma_turbine", "gtceu:plasma_turbine", Voltage.IV, 16384.0)
            turbine("gtceu:plasma_large_turbine", "gtceu:plasma_generator", Voltage.IV, 16384.0)
            turbine(null, "gtceu:plasma_generator_fuels", Voltage.IV, 16384.0)
            turbine("gtceu:supreme_plasma_turbine", null, Voltage.IV, 98304.0)
            turbine("start_core:supreme_plasma_turbine", null, Voltage.IV, 98304.0)
            turbine("gtceu:nyinsane_plasma_turbine", null, Voltage.IV, 196608.0)
            turbine("start_core:nyinsane_plasma_turbine", null, Voltage.IV, 196608.0)
        }

        /** large_X_turbine and X_large_turbine name the same machine in different packs. */
        fun getTurbineAlias(turbineId: ResourceLocation): ResourceLocation? {
            val path = turbineId.path
            if (path.startsWith("large_") && path.endsWith("_turbine")) return id(turbineId.namespace + ":" + path.substring("large_".length, path.length - "_turbine".length) + "_large_turbine")
            if (path.endsWith("_large_turbine")) return id(turbineId.namespace + ":large_" + path.substring(0, path.length - "_large_turbine".length) + "_turbine")
            return null
        }

        /** Looks up the id, then its alias. */
        fun <T> lookup(map: Map<ResourceLocation, T>, key: ResourceLocation): T? = map[key] ?: getTurbineAlias(key)?.let { map[it] }

        @JvmStatic fun getTurbineBaseTier(turbineId: ResourceLocation?): Voltage? = turbineId?.let { lookup(TURBINE_BASE_TIERS, it) ?: classifyTurbineId(it) }
        /** Falls back to twice the base tier's voltage. */
        @JvmStatic fun getTurbineBaseProduction(turbineId: ResourceLocation?): Double? = turbineId?.let { lookup(TURBINE_BASE_PRODUCTIONS, it) ?: getTurbineBaseTier(it)?.let { t -> (t.voltage * 2L).toDouble() } }

        /** Tries the machine, the recipe type, then each workstation; HV if none is known. */
        fun <T : Any> firstKnown(node: CoreModelNode, get: (ResourceLocation?) -> T?): T? = (listOf(node.machineIcon, node.recipeCategoryId) + node.availableWorkstations).firstNotNullOfOrNull(get)
        @JvmStatic fun getTurbineBaseTier(node: CoreModelNode): Voltage = firstKnown(node) { getTurbineBaseTier(it) } ?: Voltage.HV
        @JvmStatic fun getTurbineBaseProduction(node: CoreModelNode): Double = firstKnown(node) { rl -> getTurbineBaseProduction(rl)?.takeIf { it > 0 } } ?: (getTurbineBaseTier(node).voltage * 2L).toDouble()

        @JvmStatic fun requiresMinimumBaseTier(turbineId: ResourceLocation?) = getTurbineBaseTier(turbineId)?.let { it.ordinal >= Voltage.IV.ordinal } == true
    }

    /** A machine's hardware setup (tier, overclock, parallel, addons...), copied onto other recipes. templateId is no longer used; kept so callers need not change. */
    class Template(templateId: String?, @JvmField val displayName: String?, val machineId: ResourceLocation?, voltageTier: Voltage?, overclockMode: CoreModelTypes.Overclock?, parallelLimit: Int, steamMode: CoreModelTypes.SteamMode?, val build: Build) {
        val voltageTier = voltageTier ?: Voltage.LV
        val overclockMode = overclockMode ?: CoreModelTypes.Overclock.STANDARD
        val parallelLimit = Math.max(1, parallelLimit)
        val steamMode = steamMode ?: CoreModelTypes.SteamMode.NONE
        val properties = CoreModelProps.Store()
        val addons = ArrayList<CoreCatalogAddon>()

        fun applyToRecipe(recipeTemplateNode: CoreModelNode, posX: Double, posY: Double): CoreModelNode {
            val node = recipeTemplateNode.copy()
            node.id = UUID.randomUUID().toString()
            node.posX = posX
            node.posY = posY
            if (machineId != null) node.machineIcon = machineId
            node.targetTier = voltageTier
            node.overclockMode = overclockMode
            node.parallel = parallelLimit
            node.steamMode = steamMode
            node.setMultiblock(build)
            node.properties.copyFrom(properties)
            node.addons.clear()
            node.addons.addAll(addons)
            return node
        }

        val hardwareSummary: String get() {
            val parts = ArrayList<String>()
            parts.add(voltageTier.name)
            if (parallelLimit > 1) parts.add("${parallelLimit}x Parallel")
            if (overclockMode != CoreModelTypes.Overclock.STANDARD) parts.add(overclockMode.name)
            if (build == Build.MULTIBLOCK) parts.add("Multiblock")
            if (steamMode != CoreModelTypes.SteamMode.NONE) parts.add(steamMode.name)
            for (addon in addons) { if (addon.category === CoreCatalogAddon.Category.COIL) parts.add(addon.getName()) }
            return parts.joinToString(" / ")
        }

        companion object {
            @JvmStatic fun fromNode(node: CoreModelNode) = Template(null, node.machineDisplayName, node.machineIcon, node.targetTier, node.overclockMode, node.parallel, node.steamMode, if (node.isMultiblock) Build.MULTIBLOCK else Build.SINGLEBLOCK).apply {
                properties.copyFrom(node.properties)
                addons.addAll(node.addons)
            }
        }
    }

    object Crawler {
        @Volatile @JvmField var levelRecipeProvider: LevelRecipes = object : LevelRecipes {
            override val isRecipeBakingComplete get() = true
            override fun collectClientRecipes(collector: Consumer<ItemStack>) {}
            override fun getRecipeResultItem(recipe: Recipe<*>?): ItemStack = if (recipe != null) recipe.getResultItem(RegistryAccess.EMPTY) else ItemStack.EMPTY
            override val selectedLanguage get() = "en_us"
        }
        val ADDON_NAMESPACES = setOf("gtceu", "start_core", "gtceu_start", "thermal", "thermal_expansion", "thermal_foundation", "thermal_innovation", "thermal_extra", "cofh_core", "systeams", "kubejs")
        val ADDON_KEYWORDS = listOf("rotor", "augment", "hatch", "coil", "kit", "component", "reflector")
        val STACK_FIELDS = setOf("content", "stack", "itemStack", "ingredient", "inner", "outputs")
        val STACK_METHODS = setOf("getContent", "getItems", "getMatchingStacks", "getInner", "getItemStack", "getOutputs", "getOutputsList", "getResults", "getResultItem", "item")
        @JvmStatic fun setLevelRecipeProvider(provider: LevelRecipes?) { if (provider != null) levelRecipeProvider = provider }

        fun getBuiltinTraits(): List<CoreCatalogAddon> {
            val list = ArrayList<CoreCatalogAddon>()
            for (adapter in CoreMods.getAllLoadedAdapters()) { adapter.discoverAddons(list, emptyList()) }
            val event = CoreModelTypes.Events.AddonRegister()
            MinecraftForge.EVENT_BUS.post(event)
            for (custom in event.getRegisteredAddons()) { if (custom != null) list.add(custom) }
            return list
        }

        @JvmStatic fun isRecipeBakingComplete() = levelRecipeProvider.isRecipeBakingComplete

        /** Recipe outputs that could be machine addons, from every source, without repeats. */
        fun collectAllActiveItemStacks(): List<ItemStack> {
            val stacks = ArrayList<ItemStack>()
            val seenItemKeys = HashSet<String>()
            val collector = Consumer<ItemStack> { stack ->
                if (blank(stack)) return@Consumer
                val key = keyOf(stack.item) ?: return@Consumer
                val path = key.path.lowercase()
                if (!ADDON_NAMESPACES.contains(key.namespace.lowercase()) && ADDON_KEYWORDS.none { path.contains(it) }) return@Consumer
                if (seenItemKeys.add(key.toString() + (if (stack.hasTag()) "@" + stack.tag else ""))) stacks.add(stack)
            }
            CoreMods.ViewerBridges.getActiveBridges().forEach { it.discoverRecipeOutputs(collector) }
            scanGTOutputs(collector)
            levelRecipeProvider.collectClientRecipes(collector)
            return stacks
        }

        fun scanGTOutputs(collector: Consumer<ItemStack>) {
            if (!CoreUtil.ModCompat.isGTLoaded()) return
            val recipeTypes = Reflect.getStatic(Reflect.cls("com.gregtechceu.gtceu.api.registry.GTRegistries"), "RECIPE_TYPES") as? Iterable<*> ?: return
            val outputs = ArrayList<ItemStack>()
            for (rt in recipeTypes) {
                val col = Reflect.call(rt, "getRecipes") as? Collection<*> ?: continue
                for (r in col) {
                    outputs.clear()
                    extractRecipeOutputs(r, outputs)
                    outputs.forEach { collector.accept(it) }
                }
            }
        }

        @JvmStatic fun extractRecipeOutputs(recipe: Any?, outputStacks: MutableList<ItemStack>) {
            if (recipe == null) return
            for (bridge in CoreMods.ViewerBridges.getActiveBridges()) { if (bridge.extractRecipeOutputs(recipe, outputStacks)) return }
            if (recipe.javaClass.name.contains("GTRecipe")) { extractItemStacks(Reflect.get(recipe, "outputs") ?: Reflect.call(recipe, "outputs"), outputStacks) }
            else if (recipe is Recipe<*>) {
                var res = levelRecipeProvider.getRecipeResultItem(recipe)
                if (blank(res)) res = recipe.getResultItem(RegistryAccess.EMPTY)
                if (!blank(res)) outputStacks.add(res)
            } else {
                extractItemStacks(Reflect.call(recipe, "getOutputs"), outputStacks)
                (Reflect.call(recipe, "getResultItem") as? ItemStack)?.let { if (!it.isEmpty) outputStacks.add(it) }
            }
        }

        fun crawlFastRegistries(): List<CoreCatalogAddon> {
            val startNanos = System.nanoTime()
            val rawList = ArrayList<CoreCatalogAddon>()
            val activeStacks = collectAllActiveItemStacks()
            for (adapter in CoreMods.getAllLoadedAdapters()) { adapter.discoverAddons(rawList, activeStacks) }
            val result = deduplicateAddons(rawList)
            CalcBoardMod.LOGGER.info("[GTCalcBoard] [Crawler] Fast Track: Loaded {} registry addons (raw: {}, active stacks: {}) in {}ms.", result.size, rawList.size, activeStacks.size, (System.nanoTime() - startNanos) / 1_000_000L)
            return result
        }

        /** Items with these tags are hidden from recipe viewers or turned off by the pack. Built on first use. */
        object HiddenTags { val TAGS: List<TagKey<Item>> = listOf("c:hidden_from_recipe_viewers", "forge:hidden_from_recipe_viewers", "c:hidden_from_recipe_viewer", "forge:hidden_from_recipe_viewer", "emi:hidden_from_recipe_viewers", "emi:hidden_from_recipe_viewer", "jei:hidden_from_recipe_viewers", "c:disabled", "forge:disabled", "c:disabled_items", "forge:disabled_items").map { TagKey.create(Registries.ITEM, id(it)) } }

        /** activeRecipeItems is not used. */
        @JvmStatic fun isItemDisabledOrHidden(item: Item?, activeRecipeItems: Set<Item>?): Boolean {
            if (item == null || item === Items.AIR) return true
            return ForgeRegistries.ITEMS.getHolder(item).map { h -> HiddenTags.TAGS.any { h.containsTag(it) } }.orElse(false)
        }

        fun crawlExhaustiveRecipesParallel(progressCallback: DoubleConsumer?): List<CoreCatalogAddon> {
            val startNanos = System.nanoTime()
            val extraAddons: MutableList<CoreCatalogAddon> = Collections.synchronizedList(ArrayList())
            try {
                progressCallback?.accept(0.1)
                val activeStacks = collectAllActiveItemStacks()
                progressCallback?.accept(0.5)
                for (adapter in CoreMods.getAllLoadedAdapters()) { adapter.discoverAddons(extraAddons, activeStacks) }
            } finally { progressCallback?.accept(1.0) }
            val result = deduplicateAddons(extraAddons)
            CalcBoardMod.LOGGER.info("[GTCalcBoard] [Crawler] Exhaustive Track: Completed scan in {}ms, total {} addons (raw: {}).", (System.nanoTime() - startNanos) / 1_000_000L, result.size, extraAddons.size)
            return result
        }

        /** Keeps the first addon for each id. */
        fun deduplicateAddons(sourceList: List<CoreCatalogAddon?>): List<CoreCatalogAddon> {
            val unique = LinkedHashMap<String, CoreCatalogAddon>()
            for (a in sourceList) { if (a?.id != null) unique.putIfAbsent(a.id, a) }
            return ArrayList(unique.values)
        }

        /** Digs item stacks out of any recipe object: stacks, ingredients, maps, lists, arrays, wrappers. */
        fun extractItemStacks(obj: Any?, outputStacks: MutableList<ItemStack>) {
            if (obj == null) return
            if (obj is ItemStack) {
                if (!obj.isEmpty) outputStacks.add(obj)
                return
            }
            if (obj is Ingredient) {
                for (stack in obj.items) { if (!blank(stack)) outputStacks.add(stack) }
                return
            }
            for (bridge in CoreMods.ViewerBridges.getActiveBridges()) { if (bridge.extractRecipeOutputs(obj, outputStacks)) return }
            if (obj is Map<*, *>) { for (v in obj.values) extractItemStacks(v, outputStacks) }
            else if (obj is Iterable<*>) { for (item in obj) extractItemStacks(item, outputStacks) }
            else if (obj is Array<*>) { for (item in obj) extractItemStacks(item, outputStacks) }
            else {
                val clName = obj.javaClass.name
                if (clName.contains("SizedIngredient")) {
                    extractUnlessSelf(obj, Reflect.call(obj, "getInner"), outputStacks)
                    extractUnlessSelf(obj, Reflect.call(obj, "getItems"), outputStacks)
                }
                else if (clName.contains("Content")) { extractUnlessSelf(obj, Reflect.call(obj, "getContent"), outputStacks) }
                else {
                    for (f in obj.javaClass.fields) { if (STACK_FIELDS.contains(f.name)) extractUnlessSelf(obj, Reflect.get(obj, f.name), outputStacks) }
                    for (m in obj.javaClass.methods) { if (m.parameterCount == 0 && STACK_METHODS.contains(m.name)) extractUnlessSelf(obj, Reflect.call(obj, m.name), outputStacks) }
                }
            }
        }

        fun extractUnlessSelf(obj: Any, value: Any?, outputStacks: MutableList<ItemStack>) { if (value !== obj) extractItemStacks(value, outputStacks) }
    }
}
