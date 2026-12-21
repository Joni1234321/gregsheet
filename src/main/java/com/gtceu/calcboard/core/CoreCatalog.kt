package com.gtceu.calcboard.core
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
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
        fun createRecipe(templateNode: CoreModelNode, itemId: ResourceLocation, categoryId: String, categoryName: String, nodeSupplier: Supplier<CoreModelNode>): CoreModelRecipe.Searchable {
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
                if (!stack.displayName.isEmpty()) { names.add(stack.displayName.lowercase()) }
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
        fun classifyTurbineId(turbineId: ResourceLocation?) = KNOWN_TIERS[turbineId]

        fun registerTurbineTierAndProduction(turbineId: ResourceLocation, baseTier: Voltage?, baseProduction: Double) {
            if (baseTier != null) TURBINE_BASE_TIERS[turbineId] = baseTier
            if (baseProduction > 0) TURBINE_BASE_PRODUCTIONS[turbineId] = baseProduction
        }

        fun clear() {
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

        fun getTurbineBaseTier(turbineId: ResourceLocation?): Voltage? = turbineId?.let { lookup(TURBINE_BASE_TIERS, it) ?: classifyTurbineId(it) }
        /** Falls back to twice the base tier's voltage. */
        fun getTurbineBaseProduction(turbineId: ResourceLocation?): Double? = turbineId?.let { lookup(TURBINE_BASE_PRODUCTIONS, it) ?: getTurbineBaseTier(it)?.let { t -> (t.voltage * 2L).toDouble() } }

        /** Tries the machine, the recipe type, then each workstation; HV if none is known. */
        fun <T : Any> firstKnown(node: CoreModelNode, get: (ResourceLocation?) -> T?): T? = (listOf(node.machineIcon, node.recipeCategoryId) + node.availableWorkstations).firstNotNullOfOrNull(get)
        fun getTurbineBaseTier(node: CoreModelNode): Voltage = firstKnown(node) { getTurbineBaseTier(it) } ?: Voltage.HV
        fun getTurbineBaseProduction(node: CoreModelNode): Double = firstKnown(node) { rl -> getTurbineBaseProduction(rl)?.takeIf { it > 0 } } ?: (getTurbineBaseTier(node).voltage * 2L).toDouble()

        fun requiresMinimumBaseTier(turbineId: ResourceLocation?) = getTurbineBaseTier(turbineId)?.let { it.ordinal >= Voltage.IV.ordinal } == true
    }

    /** A machine's hardware setup (tier, overclock, parallel, addons...), copied onto other recipes. templateId is no longer used; kept so callers need not change. */
    class Template(templateId: String?, val displayName: String?, val machineId: ResourceLocation?, voltageTier: Voltage?, overclockMode: CoreModelTypes.Overclock?, parallelLimit: Int, steamMode: CoreModelTypes.SteamMode?, val build: Build) {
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
            fun fromNode(node: CoreModelNode) = Template(null, node.machineDisplayName, node.machineIcon, node.targetTier, node.overclockMode, node.parallel, node.steamMode, if (node.isMultiblock) Build.MULTIBLOCK else Build.SINGLEBLOCK).apply {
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

        fun isRecipeBakingComplete() = levelRecipeProvider.isRecipeBakingComplete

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

        fun extractRecipeOutputs(recipe: Any?, outputStacks: MutableList<ItemStack>) {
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
        fun isItemDisabledOrHidden(item: Item?, activeRecipeItems: Set<Item>?): Boolean {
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

class CoreCatalogCapabilities {
    val capabilities: MutableMap<ResourceLocation, Capability> = ConcurrentHashMap()
    var baked = Toggle.OFF
    var currentBuilders: MutableMap<ResourceLocation, CategoryBuilder>? = null
    init { initTestDefaults() }

    fun getCapability(categoryId: ResourceLocation?): Capability {
        if (categoryId == null) return Capability.DEFAULT
        return capabilities[categoryId] ?: buildFallback(categoryId)
    }

    val isBaked get() = baked == Toggle.ON || !capabilities.isEmpty()

    @Synchronized fun reset() {
        capabilities.clear()
        baked = Toggle.OFF
        initTestDefaults()
    }

    /** During [bake] this returns the shared builder for the category; otherwise a throwaway one. */
    fun getOrCreateBuilder(categoryId: ResourceLocation?): CategoryBuilder {
        val builders = currentBuilders
        if (builders != null && categoryId != null) return builders.computeIfAbsent(categoryId) { CategoryBuilder(it) }
        return CategoryBuilder(categoryId)
    }

    /** Works out, for every recipe category, which machines can run it and what options they have. */
    @Synchronized fun bake(emiRecipeManager: Any?) {
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [CoreCatalogCapabilities] Starting pre-baking capability matrix...")
        CoreCatalogMultiblocks.reinitialize(emiRecipeManager)
        val builders = HashMap<ResourceLocation, CategoryBuilder>()
        currentBuilders = builders
        CoreMods.ViewerBridges.getActiveBridges().forEach { bridge ->
            bridge.discoverCategoryWorkstations { catId, ws ->
                val b = getOrCreateBuilder(catId)
                b.addWorkstation(ws, if (CoreCatalogMultiblocks.inspectAndRegisterMachine(ws, Reflect.call(Reflect.getStatic(CoreCatalogMultiblocks.GT_REGISTRIES_CLS, "MACHINES"), "get", ws), catId)) Toggle.ON else Toggle.OFF)
                if (CoreCatalogMultiblocks.isCoilMultiblock(ws)) {
                    b.canUseCoils = Toggle.ON
                    CoreCatalogMultiblocks.registerCoilCategory(catId)
                }
                if (CoreCatalogMultiblocks.isTurbineMachine(ws) && CoreCatalogMultiblocks.isTurbineRecipeCategory(catId)) b.isTurbine = Toggle.ON
            }
        }
        for (adapter in CoreMods.getAllLoadedAdapters()) {
            try { adapter.enrichCapabilities(this, emiRecipeManager) } catch (e: Exception) {
                CalcBoardMod.LOGGER.warn("[GTCalcBoard] [CoreCatalogCapabilities] Adapter '{}' enrichCapabilities failed: {}", adapter.modId, e.message)
            }
        }
        for (catId in CoreCatalogMultiblocks.getAllCoilCategories()) {
            val b = getOrCreateBuilder(catId)
            b.canUseCoils = Toggle.ON
            b.hasMultiblockOption = Toggle.ON
        }
        for (catId in CoreCatalogMultiblocks.getAllTurbineCategories()) {
            val b = getOrCreateBuilder(catId)
            b.isTurbine = Toggle.ON
            b.hasMultiblockOption = Toggle.ON
            CoreCatalogMultiblocks.getTurbineBaseTier(catId)?.let { b.turbineBaseTier = it }
            CoreCatalogMultiblocks.getTurbineBaseProduction(catId)?.let { if (it > 0) b.turbineBaseProduction = it }
        }
        val newMap = builders.mapValuesTo(HashMap()) { it.value.build() }
        currentBuilders = null
        if (newMap.isEmpty()) {
            CalcBoardMod.LOGGER.info("[GTCalcBoard] [CoreCatalogCapabilities] Pre-baking deferred: recipe list not yet available.")
            return
        }
        capabilities.clear()
        capabilities.putAll(newMap)
        baked = Toggle.ON
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [CoreCatalogCapabilities] Pre-baking completed successfully. Total baked categories: {}", capabilities.size)
    }

    /** A guess from the category id alone, for categories the bake did not see. */
    fun buildFallback(categoryId: ResourceLocation): Capability {
        val isCoil = CoreCatalogMultiblocks.isCoilRecipeCategory(categoryId)
        val isTurbine = CoreCatalogMultiblocks.isTurbineRecipeCategory(categoryId)
        val prod = if (isTurbine) CoreCatalogMultiblocks.getTurbineBaseProduction(categoryId) else null
        return Capability(categoryId, emptyList(), null, Toggle.ON, if (isCoil || isTurbine) Toggle.ON else Toggle.OFF, if (isCoil) Toggle.ON else Toggle.OFF, if (isTurbine) Toggle.ON else Toggle.OFF, if (isThermalNamespace(categoryId)) Toggle.ON else Toggle.OFF, Toggle.OFF, Toggle.OFF, null, null, if (isTurbine) CoreCatalogMultiblocks.getTurbineBaseTier(categoryId) else null, prod ?: 0.0)
    }

    /** Built-in categories, used in tests and until the recipe viewers have been read. Plain names are gtceu ids. */
    fun initTestDefaults() {
        for (cat in listOf("electric_blast_furnace", "pyrolyse_oven", "cracker", "multi_smelter")) { gt(cat, cat, Toggle.OFF, Toggle.ON, Toggle.ON, Toggle.OFF, null, 0.0, cat) }
        gt("large_chemical_reactor", "large_chemical_reactor", Toggle.OFF, Toggle.ON, Toggle.ON, Toggle.OFF, null, 0.0, "large_chemical_reactor", "extreme_chemical_reactor", "incomprehensible_chemical_reactor")
        gt("chemical_reactor", "chemical_reactor", Toggle.ON, Toggle.ON, Toggle.ON, Toggle.OFF, null, 0.0, "chemical_reactor", "large_chemical_reactor", "extreme_chemical_reactor", "incomprehensible_chemical_reactor")
        gt("alloy_blast_smelter", "alloy_blast_smelter", Toggle.OFF, Toggle.ON, Toggle.ON, Toggle.OFF, null, 0.0, "alloy_blast_smelter", "super_abs", "mega_abs", "ultimate_abs")
        for (cat in listOf("steam_turbine", "steam_turbine_fuels")) { gt(cat, "steam_large_turbine", Toggle.ON, Toggle.ON, Toggle.OFF, Toggle.ON, CoreModelTypes.Voltage.HV, 1024.0, "lv_steam_turbine", "mv_steam_turbine", "hv_steam_turbine", "steam_large_turbine", "large_steam_turbine") }
        for (cat in listOf("gas_turbine", "gas_turbine_fuels")) { gt(cat, "gas_large_turbine", Toggle.ON, Toggle.ON, Toggle.OFF, Toggle.ON, CoreModelTypes.Voltage.EV, 4096.0, "lv_gas_turbine", "mv_gas_turbine", "hv_gas_turbine", "gas_large_turbine", "large_gas_turbine") }
        for (cat in listOf("combustion_generator", "combustion_generator_fuels")) { gt(cat, "large_combustion_engine", Toggle.ON, Toggle.ON, Toggle.OFF, Toggle.OFF, CoreModelTypes.Voltage.EV, 4096.0, "lv_combustion", "mv_combustion", "hv_combustion", "large_combustion_engine", "extreme_combustion_engine") }
        for (cat in listOf("plasma_turbine", "plasma_generator_fuels")) { gt(cat, "plasma_large_turbine", Toggle.OFF, Toggle.ON, Toggle.OFF, Toggle.ON, CoreModelTypes.Voltage.IV, 16384.0, "plasma_large_turbine", "large_plasma_turbine", "supreme_plasma_turbine", "nyinsane_plasma_turbine") }
        val lapidary = id("thermal:dynamo_lapidary")!!
        add(Capability(id("thermal:lapidary_fuel"), listOf(lapidary), lapidary, Toggle.ON, Toggle.OFF, Toggle.OFF, Toggle.OFF, Toggle.ON, Toggle.OFF, Toggle.OFF, null, null, null, 0.0))
        gt("rock_filtrator", "rock_filtrator", Toggle.OFF, Toggle.ON, Toggle.OFF, Toggle.OFF, null, 0.0, "rock_filtrator")
        for (cat in listOf("macerator", "ore_crushing", "macerator_recycling")) steam(cat, "macerator", Toggle.ON, "large_macerator")
        steam("compressor", "compressor", Toggle.OFF)
        steam("alloy_smelter", "alloy_smelter", Toggle.ON, "combination_smelter")
        for (machine in listOf("extractor", "forge_hammer", "ore_washer", "rock_breaker")) steam(machine, machine, Toggle.OFF)
        gt("thermal_centrifuge", "lv_thermal_centrifuge", Toggle.ON, Toggle.OFF, Toggle.OFF, Toggle.OFF, null, 0.0, "lv_thermal_centrifuge", "mv_thermal_centrifuge", "hv_thermal_centrifuge")
        gt("centrifuge", "mv_centrifuge", Toggle.ON, Toggle.OFF, Toggle.OFF, Toggle.OFF, null, 0.0, "mv_centrifuge", "hv_centrifuge")
    }

    fun gt(cat: String, defWs: String, single: Toggle, multi: Toggle, coil: Toggle, turbine: Toggle, tier: CoreModelTypes.Voltage?, prod: Double, vararg ws: String) { add(Capability(gtId(cat), ws.map { gtId(it) }, gtId(defWs), single, multi, coil, turbine, Toggle.OFF, Toggle.OFF, Toggle.OFF, null, null, tier, prod)) }

    /** A machine line with low and high pressure steam versions: lp_steam_X, hp_steam_X, lv_X, then extras. */
    fun steam(cat: String, machine: String, multi: Toggle, vararg extra: String) { add(Capability(gtId(cat), listOf(gtId("lp_steam_$machine"), gtId("hp_steam_$machine"), gtId("lv_$machine")) + extra.map { gtId(it) }, gtId("lv_$machine"), Toggle.ON, multi, Toggle.OFF, Toggle.OFF, Toggle.OFF, Toggle.ON, Toggle.ON, gtId("lp_steam_$machine"), gtId("hp_steam_$machine"), null, 0.0)) }

    fun add(c: Capability) { capabilities[c.categoryId!!] = c }

    /** Collects what is known about one category while baking; the adapters fill in the public fields. */
    class CategoryBuilder(val categoryId: ResourceLocation?) {
        val workstations = ArrayList<ResourceLocation>()
        var defaultWorkstation: ResourceLocation? = null
        var hasSingleblockOption = Toggle.OFF
        var hasMultiblockOption = Toggle.OFF
        var canUseCoils = Toggle.OFF
        var isTurbine = Toggle.OFF
        var isThermal = if (isThermalNamespace(categoryId)) Toggle.ON else Toggle.OFF
        var hasLowPressureSteamOption = Toggle.OFF
        var hasHighPressureSteamOption = Toggle.OFF
        var lowPressureWorkstation: ResourceLocation? = null
        var highPressureWorkstation: ResourceLocation? = null
        var turbineBaseTier: CoreModelTypes.Voltage? = null
        var turbineBaseProduction = 0.0

        /** A machine named like the category goes first and becomes the default. */
        fun addWorkstation(ws: ResourceLocation?, isMb: Toggle) {
            if (ws == null) return
            if (ws.path.equals(categoryId!!.path, ignoreCase = true)) {
                workstations.remove(ws)
                workstations.add(0, ws)
                defaultWorkstation = ws
            }
            else if (!workstations.contains(ws)) { workstations.add(ws) }
            if (isMb == Toggle.ON) hasMultiblockOption = Toggle.ON
            else hasSingleblockOption = Toggle.ON
            if (defaultWorkstation == null) defaultWorkstation = ws
        }

        fun build(): Capability {
            // Order: the machine named like the category, then multiblocks (plain before large/mega/advanced), then by id.
            workstations.sortWith(compareBy({ !it.path.equals(categoryId!!.path, ignoreCase = true) }, { !CoreCatalogMultiblocks.isMultiblock(it) }, { CoreCatalogMultiblocks.isMultiblock(it) && it.path.lowercase().let { p -> listOf("large_", "mega_", "advanced_", "yielding_").any { p.startsWith(it) } } }, { it.toString() }))
            // Default: the single-block machine named like the category, else the first single block, else the first machine.
            if (!workstations.isEmpty()) {
                val singles = workstations.filter { !CoreCatalogMultiblocks.isMultiblock(it) }
                defaultWorkstation = singles.firstOrNull { it.path.equals(categoryId!!.path, ignoreCase = true) } ?: singles.firstOrNull() ?: workstations[0]
            }
            return Capability(categoryId, Collections.unmodifiableList(workstations), defaultWorkstation ?: workstations.firstOrNull(), hasSingleblockOption, hasMultiblockOption, canUseCoils, isTurbine, isThermal, hasLowPressureSteamOption, hasHighPressureSteamOption, lowPressureWorkstation, highPressureWorkstation, turbineBaseTier, turbineBaseProduction)
        }
    }

    /** What a recipe category can run on: its machines, single/multiblock, coils, turbine, steam and thermal options. */
    data class Capability(val categoryId: ResourceLocation?, val availableWorkstations: List<ResourceLocation>, val defaultWorkstation: ResourceLocation?, val hasSingleblockOption: Toggle, val hasMultiblockOption: Toggle, val canUseCoils: Toggle, val isTurbine: Toggle, val isThermal: Toggle, val hasLowPressureSteamOption: Toggle, val hasHighPressureSteamOption: Toggle, val lowPressureWorkstation: ResourceLocation?, val highPressureWorkstation: ResourceLocation?, val turbineBaseTier: CoreModelTypes.Voltage?, val turbineBaseProduction: Double) {
        /** The addon tabs to show for this node. */
        fun getActiveCategoriesForNode(node: CoreModelNode?): List<CoreCatalogAddon.Category> {
            if (node == null) return ArrayList(CoreCatalogAddon.Category.values())
            val cats = ArrayList<CoreCatalogAddon.Category>()
            if (isThermal == Toggle.ON) {
                cats.add(CoreCatalogAddon.Category.THERMAL_AUGMENT)
                cats.add(CoreCatalogAddon.Category.CUSTOM)
                return cats
            }
            val isMb = node.isMultiblock || node.hasMultiblockOption() || hasMultiblockOption == Toggle.ON
            val isTurbineNode = (isTurbine == Toggle.ON && (node.machineIcon == null || CoreCatalogMultiblocks.isTurbineMachine(node.machineIcon))) || node.isTurbine
            if (isTurbineNode) {
                if (!isMb) return listOf(CoreCatalogAddon.Category.CUSTOM)
                cats.add(CoreCatalogAddon.Category.ROTOR)
                cats.add(CoreCatalogAddon.Category.MAINTENANCE)
                if (CoreMods.getAdapterForNode(node).isPlasmaTurbine(node)) cats.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT)
                cats.add(CoreCatalogAddon.Category.CUSTOM)
                return cats
            }
            if (node.isFusion || node.requiredReflectorTier > 0) {
                cats.addAll(listOf(CoreCatalogAddon.Category.REFLECTOR, CoreCatalogAddon.Category.ENERGY_HATCH, CoreCatalogAddon.Category.HATCH_BUS, CoreCatalogAddon.Category.PARALLEL, CoreCatalogAddon.Category.MAINTENANCE, CoreCatalogAddon.Category.CUSTOM))
                return cats
            }
            if (isMb) {
                val mbId = node.machineIcon ?: node.multiblockWorkstation
                val def = if (mbId != null) CoreCatalogParts.Structures.getStructure(mbId) else null
                val isSteamMb = node.steamMode?.isSteam == true || (mbId != null && CoreCatalogMultiblocks.isSteamMultiblock(mbId))
                val energy = node.energyType
                if (!isSteamMb && !node.isTurbine && energy != CoreModelTypes.Energy.NONE && energy != CoreModelTypes.Energy.KINETIC_SU) { cats.add(CoreCatalogAddon.Category.ENERGY_HATCH) }
                cats.add(CoreCatalogAddon.Category.HATCH_BUS)
                if (CoreMods.getAdapterForNode(node).canUseCoils(node) && !node.isGenerator && (CoreCatalogMultiblocks.isCoilMultiblock(mbId) || (mbId == null && canUseCoils == Toggle.ON) || node.recipeTemperature > 0)) cats.add(CoreCatalogAddon.Category.COIL)
                val supportsPar = if (mbId != null) CoreCatalogMultiblocks.supportsParallelHatch(mbId) || (def != null && def.supportsAbility("PARALLEL_HATCH")) else CoreCatalogMultiblocks.supportsParallelHatch(null, node.availableWorkstations, node.recipeCategoryId)
                if (!isSteamMb && supportsPar) cats.add(CoreCatalogAddon.Category.PARALLEL)
                if (!isSteamMb && (def == null || def.supportsAbility("MAINTENANCE") || def.maintenanceSlotCount > 0 || energy != CoreModelTypes.Energy.NONE)) { cats.add(CoreCatalogAddon.Category.MAINTENANCE) }
                if (node.hasThreading()) cats.add(CoreCatalogAddon.Category.THREADING)
                cats.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT)
            }
            else if (node.hasThreading()) { cats.add(CoreCatalogAddon.Category.THREADING) }
            cats.add(CoreCatalogAddon.Category.CUSTOM)
            return cats
        }

        /** Whether a single block runs this recipe type on steam. */
        fun supportsSteamMode() = listOfNotNull(lowPressureWorkstation, highPressureWorkstation).any { !CoreCatalogMultiblocks.isMultiblock(it) }

        companion object {
            val DEFAULT = Capability(null, emptyList(), null, Toggle.ON, Toggle.OFF, Toggle.OFF, Toggle.OFF, Toggle.OFF, Toggle.OFF, Toggle.OFF, null, null, null, 0.0)
        }
    }

    companion object {
        val INSTANCE = CoreCatalogCapabilities()
        fun isThermalNamespace(id: ResourceLocation?) = id?.namespace?.lowercase() in listOf("thermal", "thermal_expansion", "systeams", "cofh_core")
        fun gtId(path: String): ResourceLocation = id("gtceu:$path")!!
    }
}
