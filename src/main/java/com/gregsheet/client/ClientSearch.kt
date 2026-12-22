package com.gregsheet.client
import com.google.gson.*
import com.google.gson.reflect.TypeToken
import com.gregsheet.GregsheetMod
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelRecipe.Families.Family
import com.gregsheet.core.CoreModelRecipe.Makings
import com.gregsheet.viewer.*
import java.io.*
import java.nio.file.Path
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Consumer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.components.EditBox
import net.minecraft.core.RegistryAccess
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.Recipe
/**
 * Recipe search. Query syntax:
 * - AND (spaces or '&'): 'pyrolyse oil'
 * - OR ('|'): 'oil | creosote'
 * - NOT ('!'): 'pyrolyse !charcoal'
 * - Mod ID ('@'): '@gtceu'
 * - Tag ('#'): '#logs', '#forge:dusts'
 * - Category ('[' or '%'): '[pyrolyse_oven]'
 * - Machine ('m:', 'ws:', 'machine:', 'workstation:'): 'm:large_macerator'
 * - Input ('in:', 'input:', '>'): 'in:iron', '>polyethylene'
 * - Output ('out:', 'output:', '<', '^'): 'out:steel', '<phenol'
 * - Quoted phrases ("..."): '"heavy fuel"', 'in:"heavy fuel"'
 */
object ClientSearch {
    data class CategoryInfo(val displayName: String, val count: Int)
    data class MatchedOutputResult(val id: ResourceLocation?, val name: String?, val index: Int)
    enum class Scope { ALL, INPUT, OUTPUT }
    enum class MatchType { GENERAL, MOD_ID, TAG, CATEGORY, MACHINE }

    /** A search word with its _ and space variants worked out once. */
    data class QueryTerm(val text: String, val type: MatchType, val scope: Scope, val negated: Toggle, val spaced: String, val under: String,
        val clean: String) {
        constructor(text: String, type: MatchType, scope: Scope, negated: Toggle) : this(text, type, scope, negated, text.replace('_', ' ').trim(),
            text.replace(' ', '_').trim(), text.replace(Regex("_+$"), "").trim())
    }

    data class AndGroup(val terms: List<QueryTerm>)
    data class ParsedQuery(val orGroups: List<AndGroup>, val isEmpty: Toggle)
    /** A query prefix. needsMore: only counts when more text follows it. */
    data class Prefix(val text: String, val scope: Scope, val type: MatchType, val needsMore: Toggle)
    val TOKEN_PATTERN = Regex("(!?(?:in:|input:|out:|output:|>|<|\\^|m:|ws:|machine:|workstation:))?\"([^\"]*)\"|\\[([^\\]]*)\\]|(\\S+)")
    val SCOPE_PREFIXES = listOf(Prefix("in:", Scope.INPUT, MatchType.GENERAL, OFF), Prefix("input:", Scope.INPUT, MatchType.GENERAL, OFF),
        Prefix(">", Scope.INPUT, MatchType.GENERAL, ON), Prefix("out:", Scope.OUTPUT, MatchType.GENERAL, OFF),
        Prefix("output:", Scope.OUTPUT, MatchType.GENERAL, OFF), Prefix("<", Scope.OUTPUT, MatchType.GENERAL, ON),
        Prefix("^", Scope.OUTPUT, MatchType.GENERAL, ON))
    val TYPE_PREFIXES = listOf(Prefix("@", Scope.ALL, MatchType.MOD_ID, ON), Prefix("#", Scope.ALL, MatchType.TAG, ON),
        Prefix("[", Scope.ALL, MatchType.CATEGORY, ON), Prefix("%", Scope.ALL, MatchType.CATEGORY, ON),
        Prefix("m:", Scope.ALL, MatchType.MACHINE, ON), Prefix("ws:", Scope.ALL, MatchType.MACHINE, ON),
        Prefix("machine:", Scope.ALL, MatchType.MACHINE, ON), Prefix("workstation:", Scope.ALL, MatchType.MACHINE, ON))
    val BARE_OPERATORS = listOf("&", "|", "!", "@", "#", "%", "[", "]", "in:", "input:", "out:", "output:", ">", "<", "^", "m:", "ws:", "machine:",
        "workstation:")
    val COLOR_PATTERN = Regex("§[0-9a-fk-or]")

    fun discoverCategories(allRecipes: List<Searchable>): Map<String, CategoryInfo> {
        val counts = HashMap<String, Int>()
        val names = HashMap<String, String>()
        for (sr in allRecipes) {
            val catId = sr.categoryId
            if (catId.isNullOrEmpty()) continue
            counts.merge(catId, 1) { a, b -> a + b }
            names.putIfAbsent(catId, sr.categoryName.ifEmpty { catId })
        }
        return counts.entries.associateTo(LinkedHashMap()) { (id, n) -> id to CategoryInfo(names[id]!!, n) }
    }

    fun buildIndex(recipe: Any?): Searchable? {
        if (recipe is ViewerJei.Wrapper<*>) { return ViewerJei.Indexer.buildIndex(recipe, ViewerJeiAdapter.jeiRuntime) }
        val className = recipe?.javaClass?.name ?: return null
        return if (ModCompat.isEmiLoaded() || className.startsWith("dev.emi.emi") || className.startsWith("com.gregsheet.viewer.ViewerEmi")) ViewerEmi.Indexer.buildIndex(recipe)
            else null
    }

    /** Parses a search query into OR groups of AND terms. */
    fun parseQuery(query: String?): ParsedQuery {
        if (query.isNullOrBlank()) { return ParsedQuery(listOf(), ON) }
        val orGroups = ArrayList<AndGroup>()
        for (part in query.split('|')) {
            var trimmedPart = part.trim()
            if (trimmedPart.isEmpty()) continue
            if (trimmedPart.count { it == '"' } % 2 != 0) { trimmedPart += "\"" }
            val terms = TOKEN_PATTERN.findAll(trimmedPart)
                .mapNotNull { m -> parseToken(m.groups[1]?.value, m.groups[2]?.value, m.groups[3]?.value, m.groups[4]?.value) }.toList()
            if (terms.isNotEmpty()) orGroups.add(AndGroup(terms))
        }
        return ParsedQuery(orGroups, toggle(orGroups.isEmpty()))
    }

    fun parseToken(prefix: String?, quoted: String?, bracketed: String?, word: String?): QueryTerm? {
        var token: String
        var type = MatchType.GENERAL
        var scope = Scope.ALL
        var negated = OFF
        if (quoted != null) {
            token = quoted.trim()
            if (prefix != null) {
                var p = prefix.lowercase()
                if (p.startsWith("!")) {
                    negated = ON
                    p = p.substring(1)
                }
                for (pre in SCOPE_PREFIXES + TYPE_PREFIXES) {
                    if (pre.text == p) {
                        scope = pre.scope
                        type = pre.type
                    }
                }
            }
        }
        else if (bracketed != null) {
            token = bracketed.trim()
            type = MatchType.CATEGORY
        }
        else {
            token = word!!
            if (BARE_OPERATORS.any { it.equals(token, ignoreCase = true) }) return null
            if (token.startsWith("!") && token.length > 1) {
                negated = ON
                token = token.substring(1)
            }
            /** Machine prefixes are checked against the text before the scope prefix was cut off, so 'in:m:x' stays a plain search for "m:x". */
            val lower = token.lowercase()
            SCOPE_PREFIXES.firstOrNull { lower.startsWith(it.text) && (it.needsMore == OFF || token.length > it.text.length) }?.let {
                scope = it.scope
                token = token.substring(it.text.length)
            }
            TYPE_PREFIXES.firstOrNull { (if (it.type == MatchType.MACHINE) lower else token).startsWith(it.text) && token.length > it.text.length }?.let {
                type = it.type
                token = token.substring(it.text.length)
            }
            token = token.removeSuffix("]")
        }
        token = token.lowercase().trim()
        return if (token.isEmpty()) null else QueryTerm(token, type, scope, negated)
    }

    /** True if any OR group has all its terms matching (negated terms must not match). */
    fun matches(recipe: Searchable?, query: ParsedQuery): Boolean {
        if (query.isEmpty == ON) return true
        return recipe != null && query.orGroups.any { group -> group.terms.all { matchesTerm(recipe, it) != (it.negated == ON) } }
    }

    fun stripFormatting(str: String?): String = str.orEmpty().replace(COLOR_PATTERN, "")
    /** text, or one of its variants with spaces, underscores or trailing underscores changed; empty variants are skipped. */
    fun containsAny(hay: String, text: String, spaced: String, under: String, clean: String) = hay.contains(text)
        || (spaced.isNotEmpty() && hay.contains(spaced)) || (under.isNotEmpty() && hay.contains(under)) || (clean.isNotEmpty() && hay.contains(clean))

    fun matchesTerm(recipe: Searchable, term: QueryTerm): Boolean {
        val t = term.text
        val sp = term.spaced
        val un = term.under
        val cl = term.clean
        val inp = recipe.inputSearchIndex()
        val out = recipe.outputSearchIndex()
        val mod = recipe.modId.orEmpty()
        val catId = recipe.categoryId.orEmpty()
        val scope = term.scope
        return when (term.type) {
            MatchType.MOD_ID -> (scope == Scope.ALL && mod.contains(t)) || (scope != Scope.OUTPUT && inp.contains(t))
                || (scope != Scope.INPUT && out.contains(t))
            MatchType.TAG -> (scope != Scope.OUTPUT && containsAny(inp, t, "", un, "")) || (scope != Scope.INPUT && containsAny(out, t, "", un, ""))
            MatchType.CATEGORY -> scope == Scope.ALL
                && (catId.contains(t) || catId.contains(un) || recipe.categoryLower.contains(t) || recipe.categoryLower.contains(sp))
            MatchType.MACHINE -> scope == Scope.ALL && matchesWorkstation(recipe, t, sp, un, cl)
            MatchType.GENERAL -> when (scope) {
                Scope.INPUT -> containsAny(inp, t, sp, un, cl)
                Scope.OUTPUT -> containsAny(out, t, sp, un, cl) || containsAny(recipe.nameLower, t, sp, un, cl)
                Scope.ALL -> containsAny(recipe.nameLower, t, sp, un, cl) || containsAny(out, t, sp, un, cl) || containsAny(inp, t, sp, un, cl)
                    || containsAny(recipe.categoryLower, t, sp, "", cl) || containsAny(catId, t, "", un, "") || mod.contains(t)
            }
        }
    }

    fun matchesWorkstation(recipe: Searchable, t: String, sp: String, un: String, cl: String): Boolean {
        val ws = recipe.workstationSearchIndex()
        if (ws.isNotEmpty()) return containsAny(ws, t, sp, un, cl)
        val catId = id("${recipe.modId}:${recipe.categoryId}") ?: return false
        return CoreCatalogCapabilities.getCapability(catId).availableWorkstations.any {
            containsAny(it.path.lowercase(), t, sp, un, "") || it.toString().lowercase().contains(t)
        }
    }

    fun outputId(recipe: Searchable, i: Int) = recipe.outputIds?.getOrNull(i)

    /** The output matching the wire target (id, then name) or the query; shown first in the row. */
    fun findMatchedOutput(recipe: Searchable, query: ParsedQuery?, contextId: ResourceLocation?, contextName: String?): MatchedOutputResult? {
        if (contextId != null) {
            recipe.outputIds?.forEachIndexed { i, outId ->
                if (outId == contextId || outId.path.equals(contextId.path, ignoreCase = true)) {
                    return MatchedOutputResult(outId, recipe.outputNames?.getOrNull(i), i)
                }
            }
        }
        if (!blank(contextName)) {
            recipe.outputNames?.forEachIndexed { i, outName ->
                if (outName.equals(contextName, ignoreCase = true)) { return MatchedOutputResult(outputId(recipe, i), outName, i) }
            }
        }
        if (query == null || query.isEmpty == ON || recipe.outputNames == null) return null
        for (term in query.orGroups.flatMap { it.terms }) {
            if (term.negated == ON || term.scope == Scope.INPUT || term.type == MatchType.CATEGORY || term.type == MatchType.MACHINE) continue
            (matchOutputTerm(recipe, term, ON) ?: matchOutputTerm(recipe, term, OFF))?.let { return it }
        }
        return null
    }

    fun matchOutputTerm(recipe: Searchable, term: QueryTerm, exactOnly: Toggle): MatchedOutputResult? {
        recipe.outputNames!!.forEachIndexed { i, outName ->
            if (matchesOutputNameOrPath(outName, outputId(recipe, i), term.text, term.spaced, term.under, exactOnly)) {
                return MatchedOutputResult(outputId(recipe, i), outName, i)
            }
        }
        return null
    }

    fun matchesOutputNameOrPath(outName: String, outId: ResourceLocation?, t: String, tSpaced: String, tUnder: String, exactOnly: Toggle): Boolean {
        val n = outName.lowercase()
        if (if (exactOnly == ON) n.startsWith(t) || n.startsWith(tSpaced) else n.contains(t) || (tSpaced.isNotEmpty() && n.contains(tSpaced))) { return true }
        val p = outId?.path?.lowercase() ?: return false
        return if (exactOnly == ON) p.startsWith(t) || p.startsWith(tUnder) else p.contains(t) || (tUnder.isNotEmpty() && p.contains(tUnder))
    }

    /** Relevance score for sorting search results. */
    fun calculateRelevanceScore(recipe: Searchable, query: ParsedQuery): Int {
        if (query.isEmpty == ON) return 0
        val dn = recipe.nameLower
        val cat = recipe.categoryLower
        val catId = recipe.categoryId.orEmpty()
        var score = 0
        for (group in query.orGroups) {
            val terms = group.terms.filter { it.negated == OFF }
            score += terms.sumOf { termScore(it, recipe, cat, catId, dn) }
            val full = terms.joinToString(" ") { it.text }
            if (full.isEmpty()) continue
            val fullUnder = full.replace(' ', '_')
            score += when { dn == full -> 20000; dn.startsWith(full) -> 10000; dn.contains(full) -> 6000; else -> 0 }
            score += if (cat == full || catId == full || catId == fullUnder) 18000
                else if (cat.contains(full) || catId.contains(full) || catId.contains(fullUnder)) 9000 else 0
        }
        return score
    }

    fun termScore(term: QueryTerm, recipe: Searchable, cat: String, catId: String, dn: String): Int {
        val t = term.text
        val tUnder = term.under
        val inp = recipe.inputSearchIndex()
        val out = recipe.outputSearchIndex()
        val mod = recipe.modId.orEmpty()
        when (term.type) {
            MatchType.CATEGORY -> return if (cat == t || catId == t || catId == tUnder) 20000
                else if (cat.contains(t) || catId.contains(t) || catId.contains(tUnder)) 10000 else 0
            MatchType.MACHINE -> return recipe.workstationSearchIndex().let { if (it.contains(t) || it.contains(tUnder)) 15000 else 0 }
            MatchType.MOD_ID -> {
                if (term.scope != Scope.ALL) {
                    return (if (term.scope == Scope.INPUT) inp else out).let { if (it.startsWith("$t:") || it.contains(" $t:")) 10000 else 0 }
                }
                return when {
                    mod == t -> 10000
                    mod.contains(t) -> 5000
                    else -> 0
                }
            }
            MatchType.TAG -> return if (inp.contains(t) || inp.contains(tUnder) || out.contains(t) || out.contains(tUnder)) 8000 else 0
            MatchType.GENERAL -> {}
        }
        if (term.scope == Scope.OUTPUT) {
            return (when { dn == t -> 12000; dn.startsWith(t) -> 6000; dn.contains(t) -> 3000; else -> 0 }) + (if (out.contains(t)) 3000 else 0)
        }
        if (term.scope == Scope.INPUT) { return if (inp.contains(t)) 4000 else 0 }
        return (when { dn == t -> 10000; dn.startsWith(t) -> 5000; dn.contains(t) -> 2500; else -> 0 }) +
            (when { cat == t || catId == t || catId == tUnder -> 4000; cat.contains(t) || catId.contains(t) || catId.contains(tUnder) -> 2000; else -> 0 }) +
            (when { out.contains(t) -> 1500; inp.contains(t) -> 800; else -> 0 })
    }

    /** Recipe viewer recipes by machine. Make a new one per action, so none survive a reload. */
    class Source : CoreSolverOres.RecipeSource {
        val recipes = Cache.globalRecipes
        val byCategory = HashMap<ResourceLocation, List<Searchable>>()
        /** The index keeps only the path of a category, so recipes from same-named categories are told apart when they are built. */
        override fun inCategory(categoryId: ResourceLocation?): List<Searchable> = if (categoryId == null) listOf() else byCategory.getOrPut(categoryId) {
                recipes.filter { categoryId.path.equals(it.categoryId, ignoreCase = true) || categoryId.toString().equals(it.categoryId, ignoreCase = true) }
            }
        override fun build(recipe: Searchable) = ClientSearchDialog.Spawner.convertRecipeToNode(recipe.recipe)
    }

    /** The global recipe cache, its background indexing, and recipe favorites. */
    object Cache {
        data class RecipeLoadingProgress(val phase: LoadPhase, val detail: String)

        /** The steps of reading the viewer's recipes; the loading bar shows how far along it is. */
        enum class LoadPhase {
            CONNECTING, READING, BAKING, DONE;
            fun number() = ordinal + 1
            fun key() = "gui.gregsheet.loading_recipe_phase.${minOf(number(), 3)}"
        }

        val INDEX_EXECUTOR: ExecutorService = Executors.newSingleThreadExecutor { r ->
            Thread(r, "Gregsheet-RecipeIndexer").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
        }
        val GLOBAL_RECIPES: MutableList<Searchable> = Collections.synchronizedList(ArrayList())
        val ON_COMPLETE_CALLBACKS: MutableList<Runnable> = Collections.synchronizedList(ArrayList())
        val FAVORITES_LISTENERS = CopyOnWriteArrayList<Runnable>()
        @Volatile var GLOBAL_CACHED = OFF
        @Volatile var IS_CACHING = OFF
        @Volatile var GLOBAL_VERSION = 0L
        @Volatile var CACHED_FINGERPRINT = CoreModelRecipe.Fingerprint.EMPTY
        @Volatile var CACHING_PROGRESS = RecipeLoadingProgress(LoadPhase.CONNECTING, "")
        fun registerFavoritesListener(listener: Runnable?) { if (listener != null) FAVORITES_LISTENERS.add(listener) }
        fun unregisterFavoritesListener(listener: Runnable?) { FAVORITES_LISTENERS.remove(listener) }

        fun notifyFavoritesChanged() { for (r in FAVORITES_LISTENERS) { r.run() } }

        val favoriteRecipeIds: Set<ResourceLocation> get() = attempt { Viewer.activeAdapter.favoriteRecipeIds } ?: emptySet()
        val heartedRecipeIds: Set<ResourceLocation> get() = attempt { Viewer.activeAdapter.heartedRecipeIds } ?: emptySet()
        fun isRecipeFavorite(recipe: Any?) = recipe != null && attempt { Viewer.activeAdapter.isFavorite(recipe) } ?: false
        fun toggleFavoriteRecipe(recipe: Any?) { if (recipe != null) { attempt { Viewer.activeAdapter.toggleFavorite(recipe) } } }

        fun clearGlobalCache() {
            GLOBAL_RECIPES.clear()
            ON_COMPLETE_CALLBACKS.clear()
            GLOBAL_CACHED = OFF
            IS_CACHING = OFF
            CACHED_FINGERPRINT = CoreModelRecipe.Fingerprint.EMPTY
            GLOBAL_VERSION++
        }

        val cachedRecipeCount get() = GLOBAL_RECIPES.size
        val globalRecipes: List<Searchable> get() = synchronized(GLOBAL_RECIPES) { ArrayList(GLOBAL_RECIPES) }

        fun ensureGlobalRecipesCachedAsync(onComplete: Runnable?) {
            if (onComplete != null && !ON_COMPLETE_CALLBACKS.contains(onComplete)) { ON_COMPLETE_CALLBACKS.add(onComplete) }
            val adapter = Viewer.activeAdapter
            val viewer = adapter.viewerId.uppercase()
            if (!adapter.isRecipeBakingComplete) {
                if (IS_CACHING == ON) return
                IS_CACHING = ON
                CACHING_PROGRESS = RecipeLoadingProgress(LoadPhase.CONNECTING, "Waiting for $viewer recipes to bake...")
                adapter.runWhenReady {
                    IS_CACHING = OFF
                    ensureGlobalRecipesCachedAsync(null)
                }
                return
            }
            val currentFingerprint = adapter.computeFingerprint()
            if (GLOBAL_CACHED == ON && CACHED_FINGERPRINT.matches(currentFingerprint)) {
                GregsheetMod.LOGGER.info("[Gregsheet] [RecipeSearch] Recipe fingerprint matched ({} {} recipes). Reusing existing cache without re-indexing.",
                    currentFingerprint.recipeCount, viewer)
                dispatchCompletedCallbacks()
                return
            }
            if (IS_CACHING == ON || Minecraft.getInstance().level == null) return
            startIndexingAsync(adapter, currentFingerprint, viewer)
        }

        fun dispatchCompletedCallbacks() {
            synchronized(ON_COMPLETE_CALLBACKS) { ArrayList(ON_COMPLETE_CALLBACKS).also { ON_COMPLETE_CALLBACKS.clear() } }.forEach {
                Minecraft.getInstance().execute(it)
            }
        }

        fun startIndexingAsync(adapter: Viewer.Adapter, fingerprint: CoreModelRecipe.Fingerprint, viewer: String) {
            IS_CACHING = ON
            CACHING_PROGRESS = RecipeLoadingProgress(LoadPhase.CONNECTING, "Connecting to $viewer Recipe Manager")
            CompletableFuture.runAsync({
                try {
                    val startNanos = System.nanoTime()
                    val tempList = ArrayList(adapter.collectSearchableRecipes())
                    CACHING_PROGRESS = RecipeLoadingProgress(LoadPhase.READING, "${tempList.size} Recipes")
                    for (modAdapter in CoreMods.allLoadedAdapters) { attempt { modAdapter.collectNativeCatalogRecipes(tempList) } }
                    synchronized(GLOBAL_RECIPES) {
                        GLOBAL_RECIPES.clear()
                        GLOBAL_RECIPES.addAll(tempList)
                        GLOBAL_CACHED = ON
                        CACHED_FINGERPRINT = if (fingerprint.isEmpty) adapter.computeFingerprint() else fingerprint
                        GLOBAL_VERSION++
                    }
                    CACHING_PROGRESS = RecipeLoadingProgress(LoadPhase.BAKING, "Baking Machine Capabilities Matrix")
                    ClientSearchFilter.LAST_DISCOVERED = discoverCategories(tempList)
                    attempt { CoreCatalogCapabilities.bake(null) }
                    CACHING_PROGRESS = RecipeLoadingProgress(LoadPhase.DONE, "Completed")
                    val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
                    GregsheetMod.LOGGER.info("[Gregsheet] [RecipeSearch] Indexed {} {} recipes in {}ms in background.", tempList.size, viewer, elapsedMs)
                    attempt {
                        GregsheetMod.Events.rescanCatalogs()
                        CoreCatalogParts.Structures.addFromViewers()
                    }
                    dispatchCompletedCallbacks()
                } catch (t: Throwable) { GregsheetMod.LOGGER.error("[Gregsheet] [RecipeSearch] Error during recipe indexing", t) } finally { IS_CACHING = OFF }
            }, INDEX_EXECUTOR)
        }
    }

    /** Runs recipe searches: debounced on a background thread, filtered, scored and sorted. */
    class Query {
        val searchVersion = AtomicInteger(0)
        var pendingSearchTask: ScheduledFuture<*>? = null
        var currentContextualDefaultRecipeId: ResourceLocation? = null
        var currentParsedQuery: ParsedQuery? = null

        /** Drops a search that is still on its way: also one already running, whose result is then ignored. */
        fun cancelPendingSearch() {
            searchVersion.incrementAndGet()
            pendingSearchTask?.cancel(false)
            pendingSearchTask = null
        }

        fun scheduleSearch(query: String?, contextualTarget: OpenWire?, showFavoritesOnly: Toggle, onlyCategory: String?, family: Family?, products: Toggle, product: ResourceLocation?,
            onResults: (Results) -> Unit) {
            cancelPendingSearch()
            val currentVersion = searchVersion.get()
            if (query.isNullOrBlank()) {
                onResults(computeSearchResults("", contextualTarget, showFavoritesOnly, onlyCategory, family, ON, products, product))
                return
            }
            pendingSearchTask = SEARCH_SCHEDULER.schedule(Runnable {
                try {
                    if (currentVersion == searchVersion.get()) {
                        val results = computeSearchResults(query, contextualTarget, showFavoritesOnly, onlyCategory, family, ON, products, product)
                        if (currentVersion == searchVersion.get()) {
                            Minecraft.getInstance().execute { if (currentVersion == searchVersion.get()) onResults(results) }
                        }
                    }
                } catch (t: Throwable) { t.printStackTrace() }
            }, 50, TimeUnit.MILLISECONDS)
        }

        /** heart: what EMI's heart added to the score, because the player gave it one and it makes what is looked for; 0 without. */
        data class ScoredRecipe(val recipe: Searchable, val score: Int, val contextualScore: Int, val isDefault: Toggle, val isFavorite: Toggle,
            val heart: Int)
        /** One machine tab above the results: a recipe type and how many matches it has. */
        data class Tab(val categoryId: String?, val name: String, val count: Int)
        /** The rows to list (only the chosen tab's): recipes and folded families, best first; the tabs for every match, and total, the count on the All tab. */
        data class Results(val rows: List<Any>, val tabs: List<Tab>, val total: Int, val machines: List<Machine>) {
            val recipes get() = rows.filterIsInstance<Searchable>()
            companion object { val EMPTY = Results(listOf(), listOf(), 0, listOf()) }
        }

        /** The first row of an open family: a card for any material, which takes its material from the first item wired into it. */
        data class AnyMaterial(val family: Family)
        /** One row for a recipe that repeats per material: a click lists its members. materials: how many of them match the search. */
        data class FamilyRow(val family: Family, val materials: Int, val score: Int, val need: Viewer.Need?)
        /** Recipes that differ only in a modifier, on one row. */
        class ModifierRow(val options: List<CoreModelRecipe.Modifiers.Option>)
        /** One row for something the listed recipes make, in Switch Recipe: a click lists the recipes that give it. */
        data class ProductRow(val id: ResourceLocation, val name: String, val recipes: Int, val score: Int)
        /** A machine whose name matches the search, shown above the recipes: a click places it with its first recipe, then lists the rest. */
        class Machine(val categoryId: String, val name: String, val recipes: List<Searchable>) {
            /** One of its own type: the Macerator's recipes hold Ore Grinding too. */
            val first get() = recipes.firstOrNull { it.categoryId == categoryId } ?: recipes[0]
        }
        /** One of the player's modules that makes (or takes) what is looked for, shown above the recipes. card: how it would look on the page. */
        class ModuleRow(val page: Page, val card: CoreModelNode) {
            val main = CoreSolverModules.main(card, Side.OUTPUT)
            val search = lower(page.name + " " + card.outputs.joinToString(" ") { it.displayName })
        }
        /** A line from Templates that makes what is looked for: a pick makes it a module of the player's. */
        class TemplateRow(val template: Templates.Template)
        /** The line above the rows that can't be built yet at My tier. */
        object Later

        /** What keeps a row from being built at My tier; null when nothing does, no tier is set or nobody knows. A family waits for its first material. */
        fun later(row: Any): Viewer.Need? {
            val mine = CoreStorage.myTier ?: return null
            return when (row) {
                /** A card of our own (a machine without a recipe) waits for its machine. */
                is Searchable -> Viewer.activeAdapter.need(row.recipeId) ?: (row.recipe as? CoreModelNode)?.machineIcon?.let { machine ->
                    Viewer.activeAdapter.earliestTier(machine)?.let { Viewer.Need(it, machine) }
                }
                is TemplateRow -> row.template.recipes.mapNotNull { Viewer.activeAdapter.need(it) }.maxByOrNull { it.tier }
                is FamilyRow -> row.need
                /** It waits only when all its options do. */
                is ClientSearchDialog.OptionRow -> row.fitting.map { later(it.recipe) }.let { needs -> if (null in needs) null else needs.minBy { it!!.tier } }
                else -> null
            }?.takeIf { it.tier > mine }
        }

        /**
         * onlyCategory: the tab's category id, or null for all. family: list only this family's members. fold: matches of one family, three materials or more,
         * become one row.
         */
        fun computeSearchResults(query: String?, wire: OpenWire?, showFavoritesOnly: Toggle, onlyCategory: String?,
            family: Family?, fold: Toggle, products: Toggle = OFF, product: ResourceLocation? = null): Results {
            val parsedQuery = parseQuery(query)
            currentParsedQuery = parsedQuery
            val sourceList = if (ClientTutorial.active == ON) tutorialDummyRecipes else Cache.globalRecipes.ifEmpty {
                Cache.ensureGlobalRecipesCachedAsync(null)
                return Results.EMPTY
            }
            val target = wire?.port?.stack
            val wantProducers = toggle(target != null && wire?.port?.side == Side.INPUT)
            val targetIdPath = target?.id?.path?.lowercase()
            val targetName = target?.displayName?.lowercase()
            val excludeCategories = ClientSearchFilter.Config.excludedCategories.isNotEmpty()
            val favoriteIds = Cache.favoriteRecipeIds
            val heartedIds = Cache.heartedRecipeIds
            /** The words that name something made, or a machine; none when only a machine, a mod or an input is asked for. */
            val named = parsedQuery.orGroups.map { group -> group.terms.filter { it.type == MatchType.GENERAL && it.negated == OFF && it.scope != Scope.INPUT } }
            val words = named.flatten()
            val typed = named.map { terms -> Makings.spelled(terms.joinToString("") { it.text }) }
            val hasQuery = toggle(!query.isNullOrBlank())
            val contextualDefaultId = if (target != null && ModCompat.isEmiLoaded()) ViewerEmi.Search.resolveContextualDefaultRecipeId(target) else null
            currentContextualDefaultRecipeId = contextualDefaultId
            val members = if (ClientTutorial.active == ON) mapOf()
                else CoreModelRecipe.Families.current(Cache.GLOBAL_VERSION, sourceList) { CompatPipes.materialNames() }
            val makings = if (ClientTutorial.active == ON) mapOf() else Makings.current(Cache.GLOBAL_VERSION, sourceList)
            /** Whether the search is just a material's name: then a heart on Bronze Foil does not say how Bronze is made. */
            val namesMaterial = toggle(target == null && makings.values.any { making -> typed.any { it in making.materials } })
            val candidates = sourceList.parallelStream().filter { sr ->
                    (family == null || members[sr]?.family === family) && (product == null || sr.hasExactOutput(product)) && (!excludeCategories || !ClientSearchFilter.Config.isCategoryExcluded(sr.categoryId))
                        && (ClientSearchFilter.Config.includeUnsupported == ON || sr.isSupported == ON)
                        && (showFavoritesOnly == OFF || (sr.recipeId != null && sr.recipeId in favoriteIds)) && matches(sr, parsedQuery)
                        && !ClientSearchFilter.Decoration.hides(sr)
                }.map { sr ->
                val contextualScore = if (target != null) contextualScore(sr, target, wantProducers, targetIdPath, targetName) else 0
                val cat = sr.categoryId
                val making = makings[sr]
                /** With nothing named (Switch Recipe's list) only recycling goes last; what a wire gets only on the side is no way to make it. */
                val step = when {
                    making == null || making.step != Makings.Step.RECYCLES && target == null && words.isEmpty() -> Makings.Step.OTHER
                    making.step == Makings.Step.MAKES && wantProducers == ON && sr.outputIds!![0].path != targetIdPath
                        && Makings.spelled(targetIdPath.orEmpty()) !in making.materials -> Makings.Step.OTHER
                    else -> making.step
                }
                /** Vanilla crafting and furnace recipes come after a machine that does the same job. */
                var totalScore = contextualScore + step.ordinal * 100 - (if (cat in VANILLA_CATEGORIES) 50 else 0)
                /** The name of a material alone asks how it is made, also when that comes out as Liquid Polyethylene or a Hot Titanium Ingot. */
                val makesTyped = making != null && typed.any { it in making.materials }
                if (makesTyped) { totalScore += TYPED_MATERIAL }
                if (hasQuery == ON) { totalScore += calculateRelevanceScore(sr, parsedQuery) }
                else if (has(cat!!, "turbine", "generator", "boiler")) { totalScore += 50 }
                if (later(sr) != null) { totalScore += LATER }
                /** A heart says "this is how I make it", so one that only uses what is typed stays in its place. */
                val hearted = toggle(sr.recipeId in heartedIds && (target != null || words.isEmpty() || findMatchedOutput(sr, parsedQuery, null, null) != null
                    || words.any { it.text in sr.categoryLower }))
                val heart = when { hearted == OFF -> 0; namesMaterial == ON && !makesTyped -> HEARTED_PART; else -> HEARTED }
                totalScore += heart
                ScoredRecipe(sr, totalScore, contextualScore, OFF, toggle(sr.recipeId != null && sr.recipeId in favoriteIds), heart)
            }.filter { target == null || it.contextualScore > 0 }.toList()
            val counts = HashMap<String?, Int>()
            val names = HashMap<String?, String?>()
            /** A tab is a machine: GregTech's Ore Grinding and Part Grinding count under the Macerator. */
            val machineOf = if (ModCompat.isGTLoaded()) CompatGregtechRecipes.Handler.machineOfCategory else mapOf()
            for (sr in candidates) {
                val machine = machineOf[sr.recipe.categoryId]
                val id = machine?.first ?: sr.recipe.categoryId
                counts.merge(id, 1) { a, b -> a + b }
                names.putIfAbsent(id, machine?.second ?: sr.recipe.categoryName.ifEmpty { id })
            }
            val tabs = counts.entries.map { Tab(it.key, names[it.key]!!, it.value) }.sortedWith(compareByDescending<Tab> { it.count }.thenBy { it.name })
            val only = onlyCategory?.takeIf { it in counts }
            /** Default-recipe lookup is not thread-safe, so it runs here on the top candidates only. */
            val single = withoutCopies(candidates,
                if (ClientTutorial.active == ON) mapOf() else CoreModelRecipe.Copies.current(Cache.GLOBAL_VERSION, sourceList))
            val listed = if (only == null) single else candidates.filter { only == (machineOf[it.recipe.categoryId]?.first ?: it.recipe.categoryId) }
            val folded = if (fold == OFF || family != null || showFavoritesOnly == ON) listOf()
                else listed.filter { it.recipe in members }.groupBy { members[it.recipe]!!.family }.map { (f, matches) ->
                        val needs = matches.map { later(it.recipe) }
                        FamilyRow(f, matches.distinctBy { members[it.recipe]!!.material }.size,
                            matches.maxOf { it.score - it.heart },
                            if (null in needs) null else needs.minBy { it!!.tier })
                    }.filter { it.materials >= CoreModelRecipe.Families.MIN_MATERIALS }
            val foldedFamilies = folded.mapTo(HashSet()) { it.family }
            /** A hearted recipe also gets a row of its own, above the family it is in. */
            val plain = listed.filter { it.heart > 0 || members[it.recipe]?.family !in foldedFamilies }
            /** Recipes that differ only in a modifier are one row, in the place of the best of them; the others get null here. */
            val together = IdentityHashMap<Searchable, ModifierRow?>()
            if (fold == ON && showFavoritesOnly == OFF && ClientTutorial.active == OFF) {
                val modifiers = CoreModelRecipe.Modifiers.current(Cache.GLOBAL_VERSION, sourceList)
                val best = plain.filter { it.recipe in modifiers }.sortedByDescending { it.score }.map { it.recipe }
                for (options in CoreModelRecipe.Modifiers.rows(best, modifiers).filter { it.size > 1 }) {
                    options.forEachIndexed { i, option -> together[option.recipe] = if (i == 0) ModifierRow(options) else null }
                }
            }
            val resolved = plain.filter { it.recipe !in together || together[it.recipe] != null }.sortedByDescending { it.score }.take(200).map {
                it.copy(isDefault = toggle(ModCompat.isEmiLoaded() && ViewerEmi.Search.isDefaultRecipe(it.recipe.recipe, toggle(target != null),
                    contextualDefaultId, hasQuery, parsedQuery)))
            }
            if (products == ON && product == null && family == null && target == null && showFavoritesOnly == OFF) {
                /** Products the search words name; with no words (only the machine, as Switch Recipe opens), all of them. */
                val made = LinkedHashMap<ResourceLocation, ProductRow>()
                for (scored in plain) {
                    val score = if (scored.score < LATER / 2) scored.score - LATER else scored.score
                    scored.recipe.outputIds?.forEachIndexed { i, id ->
                        val name = scored.recipe.outputNames?.getOrNull(i) ?: id.path
                        if (words.isEmpty() || words.any { matchesOutputNameOrPath(name, id, it.text, it.spaced, it.under, OFF) }) { made.merge(id, ProductRow(id, name, 1, score)) { a, b -> a.copy(recipes = a.recipes + 1, score = maxOf(a.score, b.score)) } }
                    }
                }
                /** A generator burns its fuel for power alone: with no product to list it under, the recipe is a row of its own. */
                val fuels = resolved.filter { it.recipe.outputIds.isNullOrEmpty() }.sortedBy { it.recipe.displayName }.map { it.score to it.recipe }
                return Results((folded.sortedBy { it.family.title }.map { it.score to it } + made.values.sortedBy { it.name }.map { it.score to it } + fuels).sortedByDescending { it.first }.take(150).map { it.second }, tabs, single.size, listOf())
            }
            /** Families go first, so on equal scores they stay ahead of the plain rows and are not cut off. */
            return Results((folded.sortedBy { it.family.title }.map { it.score to it } + resolved.sortedWith(compareByDescending<ScoredRecipe> { it.score }.thenByDescending { it.isDefault }.thenByDescending { it.isFavorite }.thenBy { it.recipe.displayName }).map { it.score to (together[it.recipe] ?: it.recipe) }).sortedByDescending { it.first }.take(150).map { it.second },
                tabs, single.size,
                if (target == null && only == null && family == null && showFavoritesOnly == OFF) findMachines(query.orEmpty(), sourceList) else listOf())
        }

        /**
         * Of a recipe and its copy for the large machine only one is listed: the hearted or favourite one, else the small machine's, since its card can also be
         * set to the large machine.
         */
        fun withoutCopies(found: List<ScoredRecipe>, originals: Map<Searchable, Searchable>): List<ScoredRecipe> {
            val copies = found.filter { it.recipe in originals }.associateByTo(IdentityHashMap()) { originals[it.recipe]!! }
            val hidden = Collections.newSetFromMap(IdentityHashMap<ScoredRecipe, Boolean>())
            for (small in found) {
                val large = copies[small.recipe] ?: continue
                hidden.add(if (compareValuesBy(large, small, { it.heart > 0 }, { it.isFavorite == ON }) > 0) small else large)
            }
            return found.filter { it !in hidden }
        }

        /**
         * Up to three machines for a plain query (no prefixes): by name ("blast") or initials ("ebf"), best fit first, each with its first supported recipe.
         */
        fun findMachines(query: String, sourceList: List<Searchable>): List<Machine> {
            val q = query.trim().lowercase().replace(Regex("\\s+"), " ")
            if (q.length < 2 || q.any { it in ":[]@#%|!<>^&\"" }) return listOf()
            val cats = ClientSearchFilter.LAST_DISCOVERED ?: return listOf()
            val fit = HashMap<String, Int>()
            for ((id, info) in cats) {
                val name = info.displayName.lowercase()
                val initials = name.split(' ', '-').filter { it.isNotEmpty() }.joinToString("") { it.take(1) }
                val score = when {
                    name == q || initials == q -> 3
                    name.startsWith(q) || initials.startsWith(q) -> 2
                    name.contains(q) -> 1
                    else -> 0
                }
                if (score > 0 && !ClientSearchFilter.Config.isCategoryExcluded(id)) fit[id] = score
            }
            if (fit.isEmpty()) return listOf()
            val machineOf = if (ModCompat.isGTLoaded()) CompatGregtechRecipes.Handler.machineOfCategory else mapOf()
            val found = HashMap<String, ArrayList<Searchable>>()
            for (sr in sourceList) {
                val ids = setOfNotNull(sr.categoryId, machineOf[sr.categoryId]?.first).filter { it in fit }
                if (ids.isEmpty() || sr.isSupported == OFF || ClientSearchFilter.Config.isCategoryExcluded(sr.categoryId) || ClientSearchFilter.Decoration.hides(sr)) continue
                for (id in ids) { found.getOrPut(id) { ArrayList() }.add(sr) }
            }
            return found.keys.sortedWith(compareByDescending<String> { fit[it] }.thenByDescending { found[it]!!.size }).take(3).map {
                Machine(it, cats[it]!!.displayName, found[it]!!)
            }
        }

        companion object {
            /** Added to the score of a recipe that can't be built yet, so it comes after every one that can. */
            const val LATER = -10_000_000
            /** Added to the score of a hearted recipe: more than any words or wire give, and less than LATER takes. */
            const val HEARTED = 1_000_000
            /** The same for a hearted part of the material typed: above the other parts, below everything that makes the material. */
            const val HEARTED_PART = 10_000
            /** Added to the score of a recipe that makes the material typed: more than a machine's name with the word in it gives. */
            const val TYPED_MATERIAL = 20_000

            val SEARCH_SCHEDULER: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
                Thread(r, "Gregsheet-SearchScheduler").apply { isDaemon = true }
            }
            val VANILLA_CATEGORIES = setOf("crafting", "smelting", "blasting", "smoking", "campfire_cooking", "stonecutting", "smithing")

            /** How well a recipe fits the wire being dragged: it must consume (or, for producers, make) the target. */
            fun contextualScore(sr: Searchable, target: Stack, wantProducers: Toggle, targetIdPath: String?, targetName: String?): Int {
                val producers = wantProducers == ON
                val targetId = target.id
                if (targetId != null && (if (producers) sr.hasExactOutput(targetId) else sr.hasExactInput(targetId))) return 100000
                if (targetIdPath != null && (if (producers) sr.hasOutputPath(targetIdPath) else sr.hasInputPath(targetIdPath))) return 80000
                if (targetName != null && (if (producers) sr.hasExactOutputName(targetName) else sr.hasExactInputName(targetName))) return 50000
                return if (target.isStressUnit && (if (producers) sr.outputIndex else sr.inputIndex)?.contains("stress_units") == true) 90000 else 0
            }

            val tutorialDummyRecipes: List<Searchable> get() {
                val crushed = id("gtceu:crushed_iron_ore")
                val washer = CoreModelNode.create("Ore Washer (Tutorial)", 20.0, 16.0, Voltage.LV).apply {
                    addInput(Stack.item(crushed, "Crushed Iron Ore", 1.0))
                    addOutput(Stack.item(id("gtceu:purified_iron_ore"), "Purified Iron Ore", 1.0))
                }
                val macerator = CoreModelNode.create("Macerator (Tutorial)", 20.0, 8.0, Voltage.LV).apply {
                    addInput(Stack.item(id("gtceu:iron_ore"), "Iron Ore", 1.0))
                    addOutput(Stack.item(crushed, "Crushed Iron Ore", 5.0))
                }
                val centrifuge = CoreModelNode.create("Thermal Centrifuge (Tutorial)", 20.0, 32.0, Voltage.LV).apply {
                    addInput(Stack.item(crushed, "Crushed Iron Ore", 2.0))
                    addOutput(Stack.item(id("gtceu:refined_iron_ore"), "Refined Iron Ore", 2.0))
                }
                return arrayListOf(tutorialRecipe(washer, "ore_washer", "Ore Washer"), tutorialRecipe(macerator, "macerator", "Macerator"),
                    tutorialRecipe(centrifuge, "thermal_centrifuge", "Thermal Centrifuge"))
            }

            fun tutorialRecipe(template: CoreModelNode, categoryId: String, categoryName: String): Searchable {
                val ins = SideIndex(template.inputs)
                val outs = SideIndex(template.outputs)
                return Searchable(template, template.recipeCategoryId ?: template.machineIcon, template.name!!, "gtceu", categoryId,
                    categoryName, ins.index, outs.index, ins.ids, outs.ids, ins.names, outs.names, ON)
            }
        }

        /** Ids, names (null when empty) and search text of one side of a tutorial recipe. */
        class SideIndex(stacks: List<Stack>) {
            val ids = stacks.mapNotNull { it.id }.ifEmpty { null }?.toTypedArray()
            val names = stacks.map { it.displayName }.ifEmpty { null }?.toTypedArray()
            val index = stacks.joinToString("") { s -> s.displayName.lowercase() + " " + (s.id?.let { "${it.toString().lowercase()} ${it.path.lowercase()} " } ?: "") }.trim()
        }
    }

    /** Client-only access to the level's recipes and the language. */
    object LevelRecipes : CoreCatalog.LevelRecipes {
        override val isRecipeBakingComplete get() = Minecraft.getInstance().level != null && Viewer.activeAdapter.isRecipeBakingComplete

        override fun collectClientRecipes(collector: Consumer<ItemStack>) {
            val level = Minecraft.getInstance().level ?: return
            for (r in level.recipeManager.recipes) {
                attempt {
                    val outputs = ArrayList<ItemStack>()
                    CoreCatalog.Crawler.extractRecipeOutputs(r, outputs)
                    if (outputs.isEmpty()) outputs.add(r.getResultItem(level.registryAccess()))
                    for (s in outputs) { if (!blank(s)) collector.accept(s) }
                }
            }
        }

        override fun getRecipeResultItem(recipe: Recipe<*>?): ItemStack = try { recipe!!.getResultItem(Minecraft.getInstance().level?.registryAccess() ?: RegistryAccess.EMPTY) } catch (ignored: Throwable) {
            attempt { recipe!!.getResultItem(RegistryAccess.EMPTY) } ?: ItemStack.EMPTY
        }
        override val selectedLanguage: String get() = Minecraft.getInstance().languageManager.selected
        override val registryAccess get() = Minecraft.getInstance().level?.registryAccess()
    }
}

/** Dialog for choosing which recipe categories the search shows, with a category search box. */
class ClientSearchFilter(val parent: ClientGuiScreen) {
    data class CategoryEntry(val id: String, val displayName: String, val count: Int)

    /** Where everything in the dialog sits. The three preset buttons are All, None and Defaults. */
    class Layout(val x: Int, val y: Int, val w: Int, val h: Int, val btnX: IntArray, val btnW: IntArray, val listX: Int, val listY: Int, val listW: Int,
        val listH: Int) {
        val unsuppY get() = listY + listH + 4
        val decoY get() = unsuppY + 16
        val doneX get() = x + (w - 60) / 2
        val doneY get() = y + h - 20
    }

    val searchBox = EditBox(font, 0, 0, 100, 14, label("search")).apply {
        setMaxLength(256)
        setBordered(false)
        setTextColor(Theme.TEXT)
        setResponder { applyFilter(it) }
        setHint(label("filter.search_hint"))
    }
    val kit = ClientDialog.Kit()
    val allCategories = ArrayList<CategoryEntry>()
    val filteredCategories = ArrayList<CategoryEntry>()
    val scroll = ClientDialog.Scroll()
    var onFilterChanged: (() -> Unit)? = null
    var visible = OFF
        set(v) {
            field = v
            if (v == ON) {
                scroll.toTop()
                searchBox.value = ""
                searchBox.isFocused = true
                LAST_DISCOVERED?.let { updateCategories(it) }
                applyFilter("")
            }
        }

    fun updateCategories(discovered: Map<String, ClientSearch.CategoryInfo>?) {
        LAST_DISCOVERED = discovered
        allCategories.clear()
        discovered?.forEach { (id, info) -> allCategories.add(CategoryEntry(id, info.displayName, info.count)) }
        allCategories.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
        applyFilter(searchBox.value)
    }

    fun applyFilter(query: String?) {
        filteredCategories.clear()
        val lower = query?.trim()?.lowercase() ?: ""
        allCategories.filterTo(filteredCategories) { it.displayName.lowercase().contains(lower) || it.id.lowercase().contains(lower) }
        scroll.toTop()
    }

    fun layout(): Layout {
        val w = minOf(340, parent.width - 20)
        val h = minOf(260, parent.height - 20)
        val x = (parent.width - w) / 2
        val y = (parent.height - h) / 2
        val btnW = IntArray(3) { font.width(PRESETS[it].string) + 8 }
        return Layout(x, y, w, h, IntArray(3) { i -> x + 8 + (0 until i).sumOf { btnW[it] + 4 } }, btnW, x + 8, y + 44, w - 16, h - 106)
    }

    fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        if (visible == OFF) return
        val k = kit.begin(graphics, mouseX, mouseY)
        val l = layout()
        graphics.layer(1000f) {
            k.frame(l.x, l.y, l.w, l.h, tr("filter.title"))
            k.closeBox(l.x + l.w - 18, l.y + 3) { close() }
            /** All / None / Defaults, then the category search box */
            val btnY = l.y + 26
            for (i in 0 until 3) { k.button(PRESETS[i].string, l.btnX[i], btnY, l.btnW[i], 14) { applyPreset(i) } }
            val boxX = l.btnX[2] + l.btnW[2] + 6
            val boxW = l.x + l.w - 8 - boxX
            k.box(boxX, btnY, boxW, 14, Theme.BAR, if (searchBox.isFocused) Theme.HOVER_LINE else Theme.CARD_LINE)
            searchBox.x = boxX + 4
            searchBox.y = btnY + 3
            searchBox.width = boxW - 8
            searchBox.render(graphics, mouseX, mouseY, 0f)
            /** The categories, each a checkbox row with its recipe count */
            k.list(scroll, filteredCategories, l.listX, l.listY, l.listW, l.listH, ROW_HEIGHT) { entry, _, rx, ry, rw ->
                val included = !Config.isCategoryExcluded(entry.id)
                k.row(rx, ry, rw, ROW_HEIGHT, OFF, null)
                k.checkbox(font.plainSubstrByWidth(entry.displayName, rw - 70), rx - 1, ry, rw, ROW_HEIGHT, toggle(included)) {
                    Config.setCategoryExcluded(entry.id, toggle(included))
                    changed()
                }
                k.textRight(entry.count.toString(), rx + rw - 6, ry + 5, Theme.FAINT)
            }
            if (filteredCategories.isEmpty()) {
                graphics.drawCenteredString(font, tr("no_matching_recipes"), l.listX + l.listW / 2, l.listY + l.listH / 2 - 4, Theme.MUTED)
            }
            val unsuppHover = k.checkbox(tr("filter.include_unsupported"), l.listX, l.unsuppY, l.listW, 14, Config.includeUnsupported) {
                Config.includeUnsupported = Config.includeUnsupported.other()
                Config.save()
                changed()
            }
            val decoHover = k.checkbox(tr("filter.include_decoration"), l.listX, l.decoY, l.listW, 14, Decoration.shown) {
                Decoration.shown = Decoration.shown.other()
                Config.save()
                changed()
            }
            k.button(tr("filter.done"), l.doneX, l.doneY, 60, 16, ClientDialog.Kit.Style.PRIMARY) { close() }
            if (unsuppHover || decoHover) {
                ClientRenderTooltips.Board.renderTooltip(graphics, label(if (unsuppHover) "filter.include_unsupported.desc" else "filter.include_decoration.desc"),
                    mouseX, mouseY, parent.width, parent.height)
            }
        }
    }

    /** All, None or Defaults; while searching, All and None only touch the categories shown. */
    fun applyPreset(i: Int) {
        if (i == 2) { Config.resetDefaults() }
        else if (searchBox.value.trim().isNotEmpty()) { filteredCategories.forEach { Config.setCategoryExcluded(it.id, toggle(i == 1)) } }
        else if (i == 0) { Config.selectAll() }
        else { Config.deselectAll(allCategories.map { it.id }) }
        changed()
    }

    fun changed() { onFilterChanged?.invoke() }

    fun close(): Boolean {
        visible = OFF
        changed()
        return true
    }

    /** Left clicks go to the parts drawn; a click outside closes. The category search box keeps the typing focus. */
    fun mouseClicked(mouse: Mouse): Boolean {
        if (visible == OFF) return false
        val l = layout()
        if (!ClientDialog.inside(mouse, l.x, l.y, l.w, l.h)) return close()
        if (mouse.button == 0 && kit.click(mouse)) return true
        searchBox.mouseClicked(mouse)
        searchBox.isFocused = true
        return true
    }

    fun mouseScrolled(mouse: Mouse): Boolean {
        if (visible == OFF) return false
        val l = layout()
        if (ClientDialog.inside(mouse, l.x, l.y, l.w, l.h)) kit.scroll(mouse, 2.0)
        return true
    }

    fun keyPressed(key: Key): Boolean {
        if (visible == OFF) return false
        if (key.isEscape) return close()
        searchBox.keyPressed(key)
        return true
    }

    fun charTyped(char: Char) = visible == ON && searchBox.charTyped(char)

    /**
     * Recipes for blocks that only look different. There are about 25,000 (a cable facade per block, every Chipped pattern, every dyed chest), so search
     * hides them.
     */
    object Decoration {
        val MODS = setOf("chipped", "chisel_chipped_integration", "rechiseled", "antiblocksrechiseled", "xtonesreworked", "framedblocks")
        val FUELS = setOf("large_boiler", "steam_boiler", "stirling_fuel")
        /** Saved with Config. */
        var shown = OFF

        /**
         * A recipe that makes decoration, burns it, or cuts a block back from its own patterns. One that only accepts it stays: a decorated Block of Steel
         * is one of the choices for every recipe that takes the plain block.
         */
        fun hides(sr: Searchable): Boolean {
            if (shown == ON) return false
            val made = sr.outputIds?.firstOrNull()
            val type = sr.categoryId?.substringAfter(':')
            return made != null && (made.namespace in MODS || made.namespace == "ae2" && made.path == "facade" || type == "stonecutting" && sr.hasExactInput(made))
                || type in FUELS && sr.inputIds.orEmpty().any { it.namespace in MODS || it.namespace == "quark" }
                || made != null && Variants.holds(sr, made, type)
        }
    }

    /** The same thing in another colour or wood: dyeing it, Sophisticated Storage's list of every chest it can upgrade, and Quark's building blocks. */
    object Variants {
        val COLOUR = Regex("(^|_)(white|orange|magenta|light_blue|yellow|lime|pink|light_gray|gray|cyan|purple|blue|brown|green|red|black)(?=_|$)")
        /** What Quark makes that is more than a building block. */
        val QUARK_TOOLS = setOf("abacus", "backpack", "crafter", "ender_watcher", "feeding_trough", "grate", "gravisand", "gunpowder_sack", "iron_rod",
            "obsidian_pressure_plate", "pickarang", "redstone_randomizer", "rope", "seed_pouch", "trowel")

        fun holds(sr: Searchable, made: ResourceLocation, type: String?) = when (made.namespace) {
            "quark" -> (type == "crafting" || type == "stonecutting") && made.path !in QUARK_TOOLS
            "sophisticatedstorage" -> has(sr.recipeId?.path.orEmpty(), "maincolor_", "woodname_")
            else -> type == "crafting" && isRecolour(sr, made)
        }

        /** Mixing two dyes into a third is a real recipe, not a recolour. */
        fun isRecolour(sr: Searchable, made: ResourceLocation): Boolean {
            val plain = COLOUR.replace(made.path, "")
            val inputs = sr.inputIds.orEmpty()
            return plain != made.path && "dye" !in made.path && inputs.any { "dye" in it.path }
                && inputs.any { it.namespace == made.namespace && COLOUR.replace(it.path, "") == plain }
        }
    }

    /** Which recipe categories are hidden, saved to a JSON file in the config folder. */
    object Config {
        val DEFAULT_EXCLUSIONS = setOf("gtceu:world_interaction", "world_interaction", "gtceu:fluid_canning", "fluid_canning", "gtceu:fluid_encapsulation",
            "fluid_encapsulation")
        val GSON: Gson = GsonBuilder().setPrettyPrinting().create()
        val excluded = HashSet(DEFAULT_EXCLUSIONS)
        var includeUnsupported = OFF
        val excludedCategories: Set<String> get() = Collections.unmodifiableSet(excluded)

        fun isCategoryExcluded(categoryId: String?): Boolean {
            if (blank(categoryId)) return false
            val lower = categoryId!!.lowercase()
            if (lower in excluded) return true
            if (lower.contains(":")) return lower.substringAfter(':') in excluded
            return excluded.any { it.endsWith(":$lower") }
        }

        fun setCategoryExcluded(categoryId: String?, exclude: Toggle) {
            if (blank(categoryId)) return
            val lower = categoryId!!.lowercase()
            if (exclude == ON) { exclude(lower) }
            else {
                excluded.remove(lower)
                if (lower.contains(":")) { excluded.remove(lower.substringAfter(':')) }
                else { excluded.removeIf { it.endsWith(":$lower") } }
            }
            save()
        }

        /** Adds the category and, for "mod:name", also the bare "name". */
        fun exclude(lower: String) {
            excluded.add(lower)
            if (lower.contains(":")) excluded.add(lower.substringAfter(':'))
        }

        fun resetDefaults() {
            excluded.clear()
            excluded.addAll(DEFAULT_EXCLUSIONS)
            includeUnsupported = OFF
            Decoration.shown = OFF
            save()
        }

        fun selectAll() {
            excluded.clear()
            save()
        }

        fun deselectAll(categories: Collection<String?>) {
            for (cat in categories) { if (cat != null) exclude(cat.lowercase()) }
            save()
        }

        class ConfigData {
            var excludedCategories: MutableSet<String>? = null
            var includeUnsupported: Boolean? = null
            var includeDecoration: Boolean? = null
        }

        fun load() {
            val file = configFile()
            if (!file.exists()) return
            try {
                FileReader(file).use { reader ->
                    val element = JsonParser.parseReader(reader)
                    var loaded: Collection<String?>? = null
                    if (element.isJsonObject) {
                        GSON.fromJson(element, ConfigData::class.java)?.let { data ->
                            loaded = data.excludedCategories
                            data.includeUnsupported?.let { includeUnsupported = toggle(it) }
                            data.includeDecoration?.let { Decoration.shown = toggle(it) }
                        }
                    }
                    else if (element.isJsonArray) { loaded = GSON.fromJson<MutableSet<String?>>(element, object : TypeToken<MutableSet<String?>>() {}.type) }
                    loaded?.let { list ->
                        excluded.clear()
                        for (s in list) { if (s != null) excluded.add(s.lowercase()) }
                    }
                }
            } catch (t: Throwable) { t.printStackTrace() }
        }

        fun save() {
            val file = configFile()
            try {
                file.parentFile?.let { if (!it.exists()) it.mkdirs() }
                FileWriter(file).use { writer ->
                    GSON.toJson(ConfigData().apply {
                        excludedCategories = HashSet(excluded)
                        includeUnsupported = this@Config.includeUnsupported == ON
                        includeDecoration = Decoration.shown == ON
                    }, writer)
                }
            } catch (t: Throwable) { t.printStackTrace() }
        }

        /** Reflection, so this also works outside Forge (tests). */
        fun configFile() = (Reflect.call(Reflect.getStatic(Reflect.cls("net.minecraftforge.fml.loading.FMLPaths"), "CONFIGDIR"), "get") as? Path)
            ?.resolve("gregsheet_filters.json")?.toFile() ?: File("config/gregsheet_filters.json")
        init { load() }
    }

    companion object {
        val PRESETS = arrayOf(label("filter.all"), label("filter.none"), label("filter.defaults"))
        const val ROW_HEIGHT = 18
        var LAST_DISCOVERED: Map<String, ClientSearch.CategoryInfo>? = null
    }
}
