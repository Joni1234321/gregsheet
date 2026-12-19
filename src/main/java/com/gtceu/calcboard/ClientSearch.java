package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientSearchDialog.ContextualWireTarget;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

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
public class ClientSearch {

    public record CategoryInfo(String displayName, int count) {}

    public record MatchedOutputResult(ResourceLocation id, String name, int index) {}

    public static Map<String, CategoryInfo> discoverCategories(List<CoreModelRecipe.Searchable> allRecipes) {
        Map<String, Integer> counts = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        for (CoreModelRecipe.Searchable sr : allRecipes) {
            String catId = sr.categoryId();
            if (catId == null || catId.isEmpty()) continue;
            counts.merge(catId, 1, Integer::sum);
            String dName = sr.categoryName();
            names.putIfAbsent(catId, dName == null || dName.isEmpty() ? catId : dName);
        }
        Map<String, CategoryInfo> map = new LinkedHashMap<>();
        counts.forEach((id, n) -> map.put(id, new CategoryInfo(names.get(id), n)));
        return map;
    }

    public enum Scope { ALL, INPUT, OUTPUT }

    public enum MatchType { GENERAL, MOD_ID, TAG, CATEGORY, MACHINE }

    public record QueryTerm(String text, MatchType type, Scope scope, boolean negated) {}

    public record AndGroup(List<QueryTerm> terms) {}

    public record ParsedQuery(List<AndGroup> orGroups, boolean isEmpty) {}

    private static final Pattern TOKEN_PATTERN = Pattern.compile("(!?(?:in:|input:|out:|output:|>|<|\\^|m:|ws:|machine:|workstation:))?\"([^\"]*)\"|\\[([^\\]]*)\\]|(\\S+)");

    /** A query prefix. needsMore: only counts when more text follows it. */
    private record Prefix(String text, Scope scope, MatchType type, boolean needsMore) {}

    private static final List<Prefix> SCOPE_PREFIXES = List.of(
            new Prefix("in:", Scope.INPUT, MatchType.GENERAL, false),
            new Prefix("input:", Scope.INPUT, MatchType.GENERAL, false),
            new Prefix(">", Scope.INPUT, MatchType.GENERAL, true),
            new Prefix("out:", Scope.OUTPUT, MatchType.GENERAL, false),
            new Prefix("output:", Scope.OUTPUT, MatchType.GENERAL, false),
            new Prefix("<", Scope.OUTPUT, MatchType.GENERAL, true),
            new Prefix("^", Scope.OUTPUT, MatchType.GENERAL, true));

    private static final List<Prefix> TYPE_PREFIXES = List.of(
            new Prefix("@", Scope.ALL, MatchType.MOD_ID, true),
            new Prefix("#", Scope.ALL, MatchType.TAG, true),
            new Prefix("[", Scope.ALL, MatchType.CATEGORY, true),
            new Prefix("%", Scope.ALL, MatchType.CATEGORY, true),
            new Prefix("m:", Scope.ALL, MatchType.MACHINE, true),
            new Prefix("ws:", Scope.ALL, MatchType.MACHINE, true),
            new Prefix("machine:", Scope.ALL, MatchType.MACHINE, true),
            new Prefix("workstation:", Scope.ALL, MatchType.MACHINE, true));

    private static final List<String> BARE_OPERATORS = List.of("&", "|", "!", "@", "#", "%", "[", "]",
            "in:", "input:", "out:", "output:", ">", "<", "^", "m:", "ws:", "machine:", "workstation:");

    public static CoreModelRecipe.Searchable buildIndex(Object recipe) {
        if (recipe == null) return null;
        if (recipe instanceof ViewerJei.Wrapper<?> jrw) {
            return ViewerJei.Indexer.buildIndex(jrw, ViewerJeiAdapter.getJeiRuntime());
        }
        String className = recipe.getClass().getName();
        if (CoreUtil.ModCompat.isEmiLoaded() || className.startsWith("dev.emi.emi") || className.startsWith("com.gtceu.calcboard.ViewerEmi")) {
            return ViewerEmi.Indexer.buildIndex(recipe);
        }
        return null;
    }

    /**
     * Finds a recipe that consumes inputId in the template's machine category or workstations,
     * preferring recipes that share the template's other inputs (e.g. Lubricant vs Water).
     */
    public static CoreModelRecipe.Searchable findRecipeForInput(CoreModelNode templateNode, ResourceLocation inputId) {
        if (templateNode == null || inputId == null) return null;
        List<CoreModelRecipe.Searchable> allRecipes = Cache.getGlobalRecipes();
        if (allRecipes.isEmpty()) return null;

        Set<String> targetKeys = new HashSet<>();
        List<ResourceLocation> keyIds = new ArrayList<>();
        keyIds.add(templateNode.getRecipeCategoryId());
        keyIds.add(templateNode.getMachineIcon());
        if (templateNode.getAvailableWorkstations() != null) keyIds.addAll(templateNode.getAvailableWorkstations());
        for (ResourceLocation id : keyIds) {
            if (id == null) continue;
            targetKeys.add(id.toString().toLowerCase(Locale.ROOT));
            targetKeys.add(id.getPath().toLowerCase(Locale.ROOT));
        }

        Set<ResourceLocation> templateInputIds = new HashSet<>();
        for (CoreModelRecipe.Stack in : templateNode.getInputs()) {
            if (in != null && in.getId() != null) templateInputIds.add(in.getId());
        }

        CoreModelRecipe.Searchable best = bestBySharedInputs(allRecipes, inputId, templateInputIds,
                sr -> matchesCategoryOrWorkstation(sr.categoryId(), targetKeys));
        if (best != null) return best;

        String nodeName = templateNode.getName() == null ? "" : templateNode.getName();
        int paren = nodeName.indexOf(" (");
        String baseName = (paren >= 0 ? nodeName.substring(0, paren) : nodeName).toLowerCase(Locale.ROOT).trim();
        if (baseName.isEmpty()) return null;
        return bestBySharedInputs(allRecipes, inputId, templateInputIds,
                sr -> sr.categoryName() != null && sr.categoryName().toLowerCase(Locale.ROOT).contains(baseName));
    }

    /** The supported recipe consuming inputId that shares the most other inputs with the template. */
    private static CoreModelRecipe.Searchable bestBySharedInputs(List<CoreModelRecipe.Searchable> recipes, ResourceLocation inputId,
                                                                Set<ResourceLocation> templateInputIds, Predicate<CoreModelRecipe.Searchable> filter) {
        CoreModelRecipe.Searchable best = null;
        int maxScore = -1;
        for (CoreModelRecipe.Searchable sr : recipes) {
            if (!sr.isSupported() || !sr.hasExactInput(inputId) || !filter.test(sr)) continue;
            int score = 0;
            if (sr.inputIds() != null) {
                for (ResourceLocation inId : sr.inputIds()) {
                    if (inId != null && !inId.equals(inputId) && templateInputIds.contains(inId)) score += 100;
                }
            }
            if (score > maxScore) {
                maxScore = score;
                best = sr;
            }
        }
        return best;
    }

    private static boolean matchesCategoryOrWorkstation(String srCat, Set<String> targetKeys) {
        if (srCat == null || srCat.isEmpty()) return false;
        String lowerCat = srCat.toLowerCase(Locale.ROOT);
        if (targetKeys.contains(lowerCat)) return true;
        return lowerCat.contains(":") && targetKeys.contains(lowerCat.substring(lowerCat.indexOf(':') + 1));
    }

    /** Parses a search query into OR groups of AND terms. */
    public static ParsedQuery parseQuery(String query) {
        if (query == null || query.trim().isEmpty()) {
            return new ParsedQuery(Collections.emptyList(), true);
        }
        List<AndGroup> orGroups = new ArrayList<>();
        for (String part : query.split("\\|")) {
            String trimmedPart = part.trim();
            if (trimmedPart.isEmpty()) continue;
            if (trimmedPart.chars().filter(ch -> ch == '"').count() % 2 != 0) {
                trimmedPart += "\"";
            }
            List<QueryTerm> terms = new ArrayList<>();
            Matcher matcher = TOKEN_PATTERN.matcher(trimmedPart);
            while (matcher.find()) {
                QueryTerm term = parseToken(matcher.group(1), matcher.group(2), matcher.group(3), matcher.group(4));
                if (term != null) terms.add(term);
            }
            if (!terms.isEmpty()) orGroups.add(new AndGroup(terms));
        }
        return new ParsedQuery(orGroups, orGroups.isEmpty());
    }

    private static QueryTerm parseToken(String prefix, String quoted, String bracketed, String word) {
        String token;
        MatchType type = MatchType.GENERAL;
        Scope scope = Scope.ALL;
        boolean negated = false;

        if (quoted != null) {
            token = quoted.trim();
            if (prefix != null) {
                String p = prefix.toLowerCase(Locale.ROOT);
                negated = p.startsWith("!");
                if (negated) p = p.substring(1);
                for (List<Prefix> list : List.of(SCOPE_PREFIXES, TYPE_PREFIXES)) {
                    for (Prefix pre : list) {
                        if (pre.text().equals(p)) {
                            scope = pre.scope();
                            type = pre.type();
                        }
                    }
                }
            }
        } else if (bracketed != null) {
            token = bracketed.trim();
            type = MatchType.CATEGORY;
        } else {
            token = word;
            if (BARE_OPERATORS.stream().anyMatch(token::equalsIgnoreCase)) return null;
            if (token.startsWith("!") && token.length() > 1) {
                negated = true;
                token = token.substring(1);
            }
            // Machine prefixes are checked against the text before the scope prefix was cut off,
            // so 'in:m:x' stays a plain search for "m:x".
            String lower = token.toLowerCase(Locale.ROOT);
            for (Prefix p : SCOPE_PREFIXES) {
                if (lower.startsWith(p.text()) && (!p.needsMore() || token.length() > p.text().length())) {
                    scope = p.scope();
                    token = token.substring(p.text().length());
                    break;
                }
            }
            for (Prefix p : TYPE_PREFIXES) {
                String checked = p.type() == MatchType.MACHINE ? lower : token;
                if (checked.startsWith(p.text()) && token.length() > p.text().length()) {
                    type = p.type();
                    token = token.substring(p.text().length());
                    break;
                }
            }
            if (token.endsWith("]")) token = token.substring(0, token.length() - 1);
        }

        token = token.toLowerCase(Locale.ROOT).trim();
        return token.isEmpty() ? null : new QueryTerm(token, type, scope, negated);
    }

    /** True if any OR group has all its terms matching (negated terms must not match). */
    public static boolean matches(CoreModelRecipe.Searchable recipe, ParsedQuery query) {
        if (query.isEmpty()) return true;
        if (recipe == null) return false;
        for (AndGroup group : query.orGroups()) {
            if (group.terms().stream().allMatch(term -> matchesTerm(recipe, term) != term.negated())) return true;
        }
        return false;
    }

    public static final Pattern COLOR_PATTERN = Pattern.compile("§[0-9a-fk-or]");

    public static String stripFormatting(String str) {
        if (str == null || str.indexOf('§') == -1) return str;
        return COLOR_PATTERN.matcher(str).replaceAll("");
    }

    /** text, or one of its variants with spaces, underscores or trailing underscores changed; empty variants are skipped. */
    private static boolean containsAny(String hay, String text, String spaced, String under, String clean) {
        return hay.contains(text)
                || (!spaced.isEmpty() && hay.contains(spaced))
                || (!under.isEmpty() && hay.contains(under))
                || (!clean.isEmpty() && hay.contains(clean));
    }

    private static boolean matchesTerm(CoreModelRecipe.Searchable recipe, QueryTerm term) {
        String t = term.text();
        String sp = t.replace('_', ' ').trim();
        String un = t.replace(' ', '_').trim();
        String cl = t.replaceAll("_+$", "").trim();
        String in = recipe.inputSearchIndex();
        String out = recipe.outputSearchIndex();
        Scope scope = term.scope();

        return switch (term.type()) {
            case MOD_ID -> (scope == Scope.ALL && recipe.modId().contains(t))
                    || (scope != Scope.OUTPUT && in.contains(t))
                    || (scope != Scope.INPUT && out.contains(t));
            case TAG -> (scope != Scope.OUTPUT && containsAny(in, t, "", un, ""))
                    || (scope != Scope.INPUT && containsAny(out, t, "", un, ""));
            case CATEGORY -> scope == Scope.ALL && (recipe.categoryId().contains(t) || recipe.categoryId().contains(un)
                    || recipe.categoryName().contains(t) || recipe.categoryName().contains(sp));
            case MACHINE -> scope == Scope.ALL && matchesWorkstation(recipe, t, sp, un, cl);
            case GENERAL -> {
                String dn = recipe.displayName().toLowerCase(Locale.ROOT);
                yield switch (scope) {
                    case INPUT -> containsAny(in, t, sp, un, cl);
                    case OUTPUT -> containsAny(out, t, sp, un, cl) || containsAny(dn, t, sp, un, cl);
                    case ALL -> containsAny(dn, t, sp, un, cl)
                            || containsAny(out, t, sp, un, cl)
                            || containsAny(in, t, sp, un, cl)
                            || containsAny(recipe.categoryName(), t, sp, "", cl)
                            || containsAny(recipe.categoryId(), t, "", un, "")
                            || recipe.modId().contains(t);
                };
            }
        };
    }

    private static boolean matchesWorkstation(CoreModelRecipe.Searchable recipe, String t, String sp, String un, String cl) {
        String ws = recipe.workstationSearchIndex();
        if (!ws.isEmpty()) return containsAny(ws, t, sp, un, cl);
        ResourceLocation catId = ResourceLocation.tryParse(recipe.modId() + ":" + recipe.categoryId());
        if (catId == null) return false;
        var cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
        if (cap == null) return false;
        for (ResourceLocation wsId : cap.availableWorkstations()) {
            if (wsId != null && (containsAny(wsId.getPath().toLowerCase(Locale.ROOT), t, sp, un, "")
                    || wsId.toString().toLowerCase(Locale.ROOT).contains(t))) {
                return true;
            }
        }
        return false;
    }

    private static ResourceLocation outputId(CoreModelRecipe.Searchable recipe, int i) {
        return recipe.outputIds() != null && i < recipe.outputIds().length ? recipe.outputIds()[i] : null;
    }

    private static String outputName(CoreModelRecipe.Searchable recipe, int i) {
        return recipe.outputNames() != null && i < recipe.outputNames().length ? recipe.outputNames()[i] : null;
    }

    /**
     * The output that matches the wire target (by id, then by name) or else the search query.
     * Used to move that output to the front of the row's icons and title.
     */
    public static MatchedOutputResult findMatchedOutput(CoreModelRecipe.Searchable recipe, ParsedQuery query, ResourceLocation contextId, String contextName) {
        if (recipe == null) return null;
        if (contextId != null && recipe.outputIds() != null) {
            for (int i = 0; i < recipe.outputIds().length; i++) {
                ResourceLocation outId = recipe.outputIds()[i];
                if (outId != null && (outId.equals(contextId) || outId.getPath().equalsIgnoreCase(contextId.getPath()))) {
                    return new MatchedOutputResult(outId, outputName(recipe, i), i);
                }
            }
        }
        if (contextName != null && !contextName.isEmpty() && recipe.outputNames() != null) {
            for (int i = 0; i < recipe.outputNames().length; i++) {
                String outName = recipe.outputNames()[i];
                if (outName != null && outName.equalsIgnoreCase(contextName)) {
                    return new MatchedOutputResult(outputId(recipe, i), outName, i);
                }
            }
        }
        if (query == null || query.isEmpty() || recipe.outputNames() == null) return null;
        for (AndGroup group : query.orGroups()) {
            for (QueryTerm term : group.terms()) {
                if (term.negated() || term.scope() == Scope.INPUT || term.type() == MatchType.CATEGORY || term.type() == MatchType.MACHINE) continue;
                String t = term.text().toLowerCase(Locale.ROOT).trim();
                if (t.isEmpty()) continue;
                String tSpaced = t.replace('_', ' ').trim();
                String tUnder = t.replace(' ', '_').trim();
                MatchedOutputResult match = matchOutputTerm(recipe, t, tSpaced, tUnder, true);
                if (match == null) match = matchOutputTerm(recipe, t, tSpaced, tUnder, false);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static MatchedOutputResult matchOutputTerm(CoreModelRecipe.Searchable recipe, String t, String tSpaced, String tUnder, boolean exactOnly) {
        for (int i = 0; i < recipe.outputNames().length; i++) {
            String outName = recipe.outputNames()[i];
            ResourceLocation outId = outputId(recipe, i);
            if (matchesOutputNameOrPath(outName, outId, t, tSpaced, tUnder, exactOnly)) {
                return new MatchedOutputResult(outId, outName, i);
            }
        }
        return null;
    }

    private static boolean matchesOutputNameOrPath(String outName, ResourceLocation outId, String t, String tSpaced, String tUnder, boolean exactOnly) {
        if (outName != null) {
            String n = outName.toLowerCase(Locale.ROOT);
            if (exactOnly ? n.startsWith(t) || n.startsWith(tSpaced) : n.contains(t) || (!tSpaced.isEmpty() && n.contains(tSpaced))) return true;
        }
        if (outId == null) return false;
        String p = outId.getPath().toLowerCase(Locale.ROOT);
        return exactOnly ? p.startsWith(t) || p.startsWith(tUnder) : p.contains(t) || (!tUnder.isEmpty() && p.contains(tUnder));
    }

    /** Relevance score for sorting search results. */
    public static int calculateRelevanceScore(CoreModelRecipe.Searchable recipe, ParsedQuery query) {
        if (query.isEmpty()) return 0;
        String dn = recipe.displayName().toLowerCase(Locale.ROOT);
        String cat = recipe.categoryName().toLowerCase(Locale.ROOT);
        String catId = recipe.categoryId().toLowerCase(Locale.ROOT);
        int score = 0;
        for (AndGroup group : query.orGroups()) {
            StringJoiner joined = new StringJoiner(" ");
            for (QueryTerm term : group.terms()) {
                if (term.negated()) continue;
                joined.add(term.text());
                score += termScore(term, recipe, cat, catId, dn);
            }
            String full = joined.toString().toLowerCase(Locale.ROOT);
            if (full.isEmpty()) continue;
            String fullUnder = full.replace(' ', '_');
            if (dn.equals(full)) score += 20000;
            else if (dn.startsWith(full)) score += 10000;
            else if (dn.contains(full)) score += 6000;
            if (cat.equals(full) || catId.equals(full) || catId.equals(fullUnder)) score += 18000;
            else if (cat.contains(full) || catId.contains(full) || catId.contains(fullUnder)) score += 9000;
        }
        return score;
    }

    private static int termScore(QueryTerm term, CoreModelRecipe.Searchable recipe, String cat, String catId, String dn) {
        String t = term.text();
        String tUnder = t.replace(' ', '_');
        String in = recipe.inputSearchIndex();
        String out = recipe.outputSearchIndex();
        switch (term.type()) {
            case CATEGORY:
                if (cat.equals(t) || catId.equals(t) || catId.equals(tUnder)) return 20000;
                return cat.contains(t) || catId.contains(t) || catId.contains(tUnder) ? 10000 : 0;
            case MACHINE:
                String ws = recipe.workstationSearchIndex();
                return ws.contains(t) || ws.contains(tUnder) ? 15000 : 0;
            case MOD_ID:
                if (term.scope() != Scope.ALL) {
                    String idx = term.scope() == Scope.INPUT ? in : out;
                    return idx.startsWith(t + ":") || idx.contains(" " + t + ":") ? 10000 : 0;
                }
                if (recipe.modId().equals(t)) return 10000;
                return recipe.modId().contains(t) ? 5000 : 0;
            case TAG:
                return in.contains(t) || in.contains(tUnder) || out.contains(t) || out.contains(tUnder) ? 8000 : 0;
            default:
                break;
        }
        int s = 0;
        if (term.scope() == Scope.OUTPUT) {
            if (dn.equals(t)) s += 12000;
            else if (dn.startsWith(t)) s += 6000;
            else if (dn.contains(t)) s += 3000;
            if (out.contains(t)) s += 3000;
            return s;
        }
        if (term.scope() == Scope.INPUT) {
            return in.contains(t) ? 4000 : 0;
        }
        if (dn.equals(t)) s += 10000;
        else if (dn.startsWith(t)) s += 5000;
        else if (dn.contains(t)) s += 2500;
        if (cat.equals(t) || catId.equals(t) || catId.equals(tUnder)) s += 4000;
        else if (cat.contains(t) || catId.contains(t) || catId.contains(tUnder)) s += 2000;
        if (out.contains(t)) s += 1500;
        else if (in.contains(t)) s += 800;
        return s;
    }

    /**
     * The recipes of the recipe viewer, looked up per machine category. Create a new one for every action,
     * so it never holds on to recipes from before a reload.
     */
    public static final class Source implements CoreSolverOres.RecipeSource {

        private final List<CoreModelRecipe.Searchable> recipes = Cache.getGlobalRecipes();
        private final Map<ResourceLocation, List<CoreModelRecipe.Searchable>> byCategory = new HashMap<>();

        @Override
        public List<CoreModelRecipe.Searchable> inCategory(ResourceLocation categoryId) {
            if (categoryId == null) return List.of();
            // The index keeps only the path of a category, so recipes from same-named categories are
            // told apart when they are built.
            return byCategory.computeIfAbsent(categoryId, id -> recipes.stream()
                    .filter(recipe -> id.getPath().equalsIgnoreCase(recipe.categoryId()) || id.toString().equalsIgnoreCase(recipe.categoryId()))
                    .toList());
        }

        @Override
        public CoreModelNode build(CoreModelRecipe.Searchable recipe) {
            return ClientSearchDialog.Spawner.convertRecipeToNode(recipe.recipe());
        }
    }

    /** The global recipe cache, its background indexing, and recipe favorites. */
    public static final class Cache {

        public record RecipeLoadingProgress(int currentPhase, int totalPhases, String phaseKey, String detail) {}

        private static final ExecutorService INDEX_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "GTCalcBoard-RecipeIndexer");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });

        private static final List<CoreModelRecipe.Searchable> GLOBAL_RECIPES = Collections.synchronizedList(new ArrayList<>());
        private static final List<Runnable> ON_COMPLETE_CALLBACKS = Collections.synchronizedList(new ArrayList<>());
        private static final List<Runnable> FAVORITES_LISTENERS = new CopyOnWriteArrayList<>();

        private static volatile boolean GLOBAL_CACHED = false;
        private static volatile boolean IS_CACHING = false;
        private static volatile long GLOBAL_VERSION = 0;
        private static volatile CoreModelRecipe.Fingerprint CACHED_FINGERPRINT = CoreModelRecipe.Fingerprint.EMPTY;
        private static volatile RecipeLoadingProgress CACHING_PROGRESS = progress(1, "");

        private Cache() {}

        private static RecipeLoadingProgress progress(int phase, String detail) {
            return new RecipeLoadingProgress(phase, 4, "gui.gtcalcboard.loading_recipe_phase." + Math.min(phase, 3), detail);
        }

        public static void registerFavoritesListener(Runnable listener) {
            if (listener != null) FAVORITES_LISTENERS.add(listener);
        }

        public static void unregisterFavoritesListener(Runnable listener) {
            FAVORITES_LISTENERS.remove(listener);
        }

        public static void notifyFavoritesChanged() {
            ClientGuiWidgets.FavoritesDock.clearCache();
            for (Runnable r : FAVORITES_LISTENERS) {
                // One broken listener must not stop the others.
                try {
                    r.run();
                } catch (Throwable ignored) {}
            }
        }

        public static Set<ResourceLocation> getFavoriteRecipeIds() {
            try {
                return Viewer.getActiveAdapter().getFavoriteRecipeIds();
            } catch (Throwable t) {
                return Collections.emptySet();
            }
        }

        public static boolean isRecipeFavorite(Object recipe) {
            if (recipe == null) return false;
            try {
                return Viewer.getActiveAdapter().isFavorite(recipe);
            } catch (Throwable t) {
                return false;
            }
        }

        public static void toggleFavoriteRecipe(Object recipe) {
            if (recipe == null) return;
            try {
                Viewer.getActiveAdapter().toggleFavorite(recipe);
            } catch (Throwable ignored) {}
        }

        public static void clearGlobalCache() {
            GLOBAL_RECIPES.clear();
            ON_COMPLETE_CALLBACKS.clear();
            GLOBAL_CACHED = false;
            IS_CACHING = false;
            CACHED_FINGERPRINT = CoreModelRecipe.Fingerprint.EMPTY;
            GLOBAL_VERSION++;
        }

        public static void invalidateCache() {
            clearGlobalCache();
        }

        public static boolean isGlobalCached() {
            return GLOBAL_CACHED;
        }

        public static long getGlobalVersion() {
            return GLOBAL_VERSION;
        }

        public static int getCachedRecipeCount() {
            return GLOBAL_RECIPES.size();
        }

        public static List<CoreModelRecipe.Searchable> getGlobalRecipes() {
            synchronized (GLOBAL_RECIPES) {
                return new ArrayList<>(GLOBAL_RECIPES);
            }
        }

        public static RecipeLoadingProgress getCachingProgress() {
            return CACHING_PROGRESS;
        }

        public static boolean isCaching() {
            return IS_CACHING;
        }

        public static void ensureGlobalRecipesCachedAsync(Runnable onComplete) {
            if (onComplete != null && !ON_COMPLETE_CALLBACKS.contains(onComplete)) {
                ON_COMPLETE_CALLBACKS.add(onComplete);
            }

            var adapter = Viewer.getActiveAdapter();
            String viewer = adapter.getViewerId().toUpperCase(Locale.ROOT);
            if (!adapter.isRecipeBakingComplete()) {
                if (IS_CACHING) return;
                IS_CACHING = true;
                CACHING_PROGRESS = progress(1, "Waiting for " + viewer + " recipes to bake...");
                adapter.runWhenReady(() -> {
                    IS_CACHING = false;
                    ensureGlobalRecipesCachedAsync(null);
                });
                return;
            }

            CoreModelRecipe.Fingerprint currentFingerprint = adapter.computeFingerprint();
            if (GLOBAL_CACHED && CACHED_FINGERPRINT.matches(currentFingerprint)) {
                CalcBoard.LOGGER.info("[GTCalcBoard] [RecipeSearch] Recipe fingerprint matched ({} {} recipes). Reusing existing cache without re-indexing.",
                        currentFingerprint.recipeCount(), viewer);
                dispatchCompletedCallbacks();
                return;
            }

            if (IS_CACHING || Minecraft.getInstance().level == null) return;
            startIndexingAsync(adapter, currentFingerprint, viewer);
        }

        private static void dispatchCompletedCallbacks() {
            List<Runnable> callbacks;
            synchronized (ON_COMPLETE_CALLBACKS) {
                callbacks = new ArrayList<>(ON_COMPLETE_CALLBACKS);
                ON_COMPLETE_CALLBACKS.clear();
            }
            callbacks.forEach(Minecraft.getInstance()::execute);
        }

        private static void startIndexingAsync(Viewer.Adapter adapter, CoreModelRecipe.Fingerprint fingerprint, String viewer) {
            IS_CACHING = true;
            CACHING_PROGRESS = progress(1, "Connecting to " + viewer + " Recipe Manager");

            CompletableFuture.runAsync(() -> {
                try {
                    long startNanos = System.nanoTime();
                    List<CoreModelRecipe.Searchable> tempList = new ArrayList<>(adapter.collectSearchableRecipes());
                    CACHING_PROGRESS = progress(2, tempList.size() + " Recipes");
                    for (CoreMods.Adapter modAdapter : CoreMods.getAllLoadedAdapters()) {
                        try {
                            modAdapter.collectNativeCatalogRecipes(tempList);
                        } catch (Throwable ignored) {}
                    }

                    synchronized (GLOBAL_RECIPES) {
                        GLOBAL_RECIPES.clear();
                        GLOBAL_RECIPES.addAll(tempList);
                        GLOBAL_CACHED = true;
                        CACHED_FINGERPRINT = fingerprint.isEmpty() ? adapter.computeFingerprint() : fingerprint;
                        GLOBAL_VERSION++;
                    }

                    CACHING_PROGRESS = progress(3, "Baking Machine Capabilities Matrix");
                    ClientSearchFilter.updateDiscoveredCategories(discoverCategories(tempList));
                    try {
                        CoreCatalogCapabilities.getInstance().bake(null);
                    } catch (Throwable ignored) {}
                    CACHING_PROGRESS = progress(4, "Completed");

                    long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
                    CalcBoard.LOGGER.info("[GTCalcBoard] [RecipeSearch] Indexed {} {} recipes in {}ms in background.", tempList.size(), viewer, elapsedMs);
                    try {
                        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new CoreModelEvents.CatalogLifecycle.RecipesReady(tempList.size(), elapsedMs));
                    } catch (Throwable ignored) {}

                    dispatchCompletedCallbacks();
                } catch (Throwable t) {
                    CalcBoard.LOGGER.error("[GTCalcBoard] [RecipeSearch] Error during recipe indexing", t);
                } finally {
                    IS_CACHING = false;
                }
            }, INDEX_EXECUTOR);
        }
    }

    /** Runs recipe searches: debounced on a background thread, filtered, scored and sorted. */
    public static final class Query {

        private static final ScheduledExecutorService SEARCH_SCHEDULER = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "GTCalcBoard-SearchScheduler");
            t.setDaemon(true);
            return t;
        });

        private final AtomicInteger searchVersion = new AtomicInteger(0);
        private ScheduledFuture<?> pendingSearchTask = null;
        private ResourceLocation currentContextualDefaultRecipeId = null;
        private ParsedQuery currentParsedQuery = null;

        public ResourceLocation getCurrentContextualDefaultRecipeId() {
            return currentContextualDefaultRecipeId;
        }

        public ParsedQuery getCurrentParsedQuery() {
            return currentParsedQuery;
        }

        public void cancelPendingSearch() {
            if (pendingSearchTask != null) {
                pendingSearchTask.cancel(false);
                pendingSearchTask = null;
            }
        }

        public void scheduleSearch(String query, ContextualWireTarget contextualTarget, boolean showFavoritesOnly, String onlyCategory, Consumer<Results> onResults) {
            final int currentVersion = searchVersion.incrementAndGet();
            cancelPendingSearch();

            if (query == null || query.trim().isEmpty()) {
                onResults.accept(computeSearchResults("", contextualTarget, showFavoritesOnly, onlyCategory));
                return;
            }

            pendingSearchTask = SEARCH_SCHEDULER.schedule(() -> {
                try {
                    if (currentVersion != searchVersion.get()) return;
                    Results results = computeSearchResults(query, contextualTarget, showFavoritesOnly, onlyCategory);
                    if (currentVersion == searchVersion.get()) {
                        Minecraft.getInstance().execute(() -> {
                            if (currentVersion == searchVersion.get()) onResults.accept(results);
                        });
                    }
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }, 50, TimeUnit.MILLISECONDS);
        }

        private record ScoredRecipe(CoreModelRecipe.Searchable recipe, int score, int contextualScore, boolean isDefault, boolean isFavorite) {}

        /** One machine tab above the results: a recipe type and how many matches it has. */
        public record Tab(String categoryId, String name, int count) {}

        /** The recipes to list (only the chosen tab's) and the tabs for every match. */
        public record Results(List<CoreModelRecipe.Searchable> recipes, List<Tab> tabs) {
            static final Results EMPTY = new Results(List.of(), List.of());
        }

        private static final Set<String> VANILLA_CATEGORIES = Set.of(
                "crafting", "smelting", "blasting", "smoking", "campfire_cooking", "stonecutting", "smithing");

        /** onlyCategory: the tab's category id, or null for all. */
        public Results computeSearchResults(String query, ContextualWireTarget contextualWireTarget, boolean showFavoritesOnly, String onlyCategory) {
            ParsedQuery parsedQuery = parseQuery(query);
            this.currentParsedQuery = parsedQuery;

            List<CoreModelRecipe.Searchable> sourceList;
            if (ClientTutorial.getInstance().isActive()) {
                sourceList = getTutorialDummyRecipes();
            } else {
                sourceList = Cache.getGlobalRecipes();
                if (sourceList.isEmpty()) {
                    Cache.ensureGlobalRecipesCachedAsync(null);
                    return Results.EMPTY;
                }
            }

            boolean hasContext = contextualWireTarget != null && contextualWireTarget.sourceStack != null;
            CoreModelRecipe.Stack target = hasContext ? contextualWireTarget.sourceStack : null;
            boolean wantProducers = hasContext && contextualWireTarget.sourceIsInput;
            String targetIdPath = hasContext && target.getId() != null ? target.getId().getPath().toLowerCase(Locale.ROOT) : null;
            String targetName = hasContext && target.getDisplayName() != null ? target.getDisplayName().toLowerCase(Locale.ROOT) : null;

            ClientSearchFilter.Config filterConfig = ClientSearchFilter.Config.getInstance();
            boolean excludeCategories = !filterConfig.getExcludedCategories().isEmpty();
            boolean supportedOnly = !filterConfig.isIncludeUnsupported();
            Set<ResourceLocation> fetchedFavorites = Cache.getFavoriteRecipeIds();
            Set<ResourceLocation> favoriteIds = fetchedFavorites != null ? fetchedFavorites : Collections.emptySet();
            boolean hasQuery = query != null && !query.trim().isEmpty();

            ResourceLocation contextualDefaultId = hasContext && CoreUtil.ModCompat.isEmiLoaded()
                    ? ViewerEmi.Search.resolveContextualDefaultRecipeId(target, target.isFluid()) : null;
            this.currentContextualDefaultRecipeId = contextualDefaultId;

            List<ScoredRecipe> candidates = sourceList.parallelStream()
                    .filter(sr -> (!excludeCategories || !filterConfig.isCategoryExcluded(sr.categoryId()))
                            && (!supportedOnly || sr.isSupported())
                            && (!showFavoritesOnly || (sr.recipeId() != null && favoriteIds.contains(sr.recipeId())))
                            && matches(sr, parsedQuery))
                    .map(sr -> {
                        int contextualScore = hasContext ? contextualScore(sr, target, wantProducers, targetIdPath, targetName) : 0;
                        int totalScore = contextualScore;
                        String cat = sr.categoryId().toLowerCase(Locale.ROOT);
                        // Vanilla crafting and furnace recipes come after a machine that does the same job
                        if (!VANILLA_CATEGORIES.contains(cat)) totalScore += 100;
                        if (hasQuery) {
                            totalScore += calculateRelevanceScore(sr, parsedQuery);
                        } else if (cat.contains("turbine") || cat.contains("generator") || cat.contains("boiler")) {
                            totalScore += 50;
                        }
                        boolean isFav = sr.recipeId() != null && favoriteIds.contains(sr.recipeId());
                        return new ScoredRecipe(sr, totalScore, contextualScore, false, isFav);
                    })
                    .filter(sr -> !hasContext || sr.contextualScore() > 0)
                    .toList();

            Map<String, Integer> counts = new HashMap<>();
            Map<String, String> names = new HashMap<>();
            for (ScoredRecipe sr : candidates) {
                String id = sr.recipe().categoryId();
                counts.merge(id, 1, Integer::sum);
                names.putIfAbsent(id, sr.recipe().categoryName().isEmpty() ? id : sr.recipe().categoryName());
            }
            List<Tab> tabs = counts.entrySet().stream()
                    .map(e -> new Tab(e.getKey(), names.get(e.getKey()), e.getValue()))
                    .sorted(Comparator.comparingInt(Tab::count).reversed().thenComparing(Tab::name))
                    .toList();
            if (onlyCategory != null && !counts.containsKey(onlyCategory)) onlyCategory = null;
            String only = onlyCategory;
            candidates = candidates.stream()
                    .filter(sr -> only == null || only.equals(sr.recipe().categoryId()))
                    .sorted((a, b) -> Integer.compare(b.score(), a.score()))
                    .limit(200)
                    .toList();

            // Default-recipe lookup is not thread-safe, so it runs here on the top candidates only.
            List<ScoredRecipe> resolved = new ArrayList<>(candidates.size());
            for (ScoredRecipe sr : candidates) {
                boolean isDefault = CoreUtil.ModCompat.isEmiLoaded()
                        && ViewerEmi.Search.isDefaultRecipe(sr.recipe().recipe(), hasContext, contextualDefaultId, hasQuery, parsedQuery);
                resolved.add(new ScoredRecipe(sr.recipe(), sr.score(), sr.contextualScore(), isDefault, sr.isFavorite()));
            }

            resolved.sort(Comparator.comparingInt(ScoredRecipe::score).reversed()
                    .thenComparing(ScoredRecipe::isDefault, Comparator.reverseOrder())
                    .thenComparing(ScoredRecipe::isFavorite, Comparator.reverseOrder())
                    .thenComparing(sr -> sr.recipe().displayName()));

            return new Results(resolved.stream().limit(150).map(ScoredRecipe::recipe).toList(), tabs);
        }

        /** How well a recipe fits the wire being dragged: it must consume (or, for producers, make) the target. */
        private static int contextualScore(CoreModelRecipe.Searchable sr, CoreModelRecipe.Stack target, boolean wantProducers, String targetIdPath, String targetName) {
            ResourceLocation targetId = target.getId();
            if (targetId != null && (wantProducers ? sr.hasExactOutput(targetId) : sr.hasExactInput(targetId))) return 100000;
            if (targetIdPath != null && (wantProducers ? sr.hasOutputPath(targetIdPath) : sr.hasInputPath(targetIdPath))) return 80000;
            if (targetName != null && (wantProducers ? sr.hasExactOutputName(targetName) : sr.hasExactInputName(targetName))) return 50000;
            if (target.isStressUnit() && (wantProducers ? sr.outputIndex() : sr.inputIndex()).contains("stress_units")) return 90000;
            return 0;
        }

        public static List<CoreModelRecipe.Searchable> getTutorialDummyRecipes() {
            ResourceLocation steam = ResourceLocation.tryParse("gtceu:steam");

            CoreModelNode turbine = CoreModelNode.create("Steam Turbine (Tutorial)", 20.0, 64.0, CoreModelTypes.Voltage.LV);
            turbine.setGenerator(true);
            turbine.addInput(CoreModelRecipe.Stack.fluid(steam, "Steam", 100.0, 1.0));

            CoreModelNode boiler = CoreModelNode.create("Boiler (Tutorial)", 20.0, 0.0, CoreModelTypes.Voltage.LV);
            boiler.setEnergyType(CoreModelTypes.Energy.HEAT_OR_SELF);
            boiler.addOutput(CoreModelRecipe.Stack.fluid(steam, "Steam", 500.0, 1.0));

            CoreModelNode engine = CoreModelNode.create("Steam Engine (Tutorial)", 20.0, 32.0, CoreModelTypes.Voltage.LV);
            engine.setGenerator(true);
            engine.addInput(CoreModelRecipe.Stack.fluid(steam, "Steam", 200.0, 1.0));

            List<CoreModelRecipe.Searchable> list = new ArrayList<>();
            list.add(tutorialRecipe(turbine, "steam_turbine", "Steam Turbine"));
            list.add(tutorialRecipe(boiler, "boiler", "Boiler"));
            list.add(tutorialRecipe(engine, "steam_engine", "Steam Engine"));
            return list;
        }

        /** Ids, names (null when empty) and search text of one side of a tutorial recipe. */
        private record Side(ResourceLocation[] ids, String[] names, String index) {
            static Side of(List<CoreModelRecipe.Stack> stacks) {
                List<ResourceLocation> ids = new ArrayList<>();
                List<String> names = new ArrayList<>();
                StringBuilder sb = new StringBuilder();
                for (CoreModelRecipe.Stack s : stacks) {
                    if (s.getDisplayName() != null) {
                        names.add(s.getDisplayName());
                        sb.append(s.getDisplayName().toLowerCase(Locale.ROOT)).append(' ');
                    }
                    if (s.getId() != null) {
                        ids.add(s.getId());
                        sb.append(s.getId().toString().toLowerCase(Locale.ROOT)).append(' ')
                                .append(s.getId().getPath().toLowerCase(Locale.ROOT)).append(' ');
                    }
                }
                return new Side(ids.isEmpty() ? null : ids.toArray(new ResourceLocation[0]),
                        names.isEmpty() ? null : names.toArray(new String[0]), sb.toString().trim());
            }
        }

        private static CoreModelRecipe.Searchable tutorialRecipe(CoreModelNode template, String categoryId, String categoryName) {
            Side in = Side.of(template.getInputs());
            Side out = Side.of(template.getOutputs());
            ResourceLocation recipeId = template.getRecipeCategoryId() != null ? template.getRecipeCategoryId() : template.getMachineIcon();
            return new CoreModelRecipe.Searchable(template, recipeId, template.getName(), "gtceu", categoryId, categoryName,
                    in.index(), out.index(), in.ids(), out.ids(), in.names(), out.names(), true);
        }
    }
}
