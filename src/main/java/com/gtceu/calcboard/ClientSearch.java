package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientSearch.ParsedQuery;
import com.gtceu.calcboard.ClientSearchDialog.ContextualWireTarget;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Advanced parametric and boolean recipe search engine supporting:
 * - Multi-token AND (spaces or '&'): 'pyrolyse oil'
 * - OR ('|'): 'oil | creosote'
 * - NOT ('!'): 'pyrolyse !charcoal'
 * - Mod ID prefix ('@'): '@gtceu', '@thermal'
 * - Tag prefix ('#'): '#logs', '#forge:dusts'
 * - Category prefix ('[' or '%'): '[pyrolyse_oven]'
 * - Machine / Workstation prefix ('m:', 'ws:', 'machine:', 'workstation:'): 'm:large_macerator', 'ws:macerator'
 * - Input prefix ('in:', 'input:', '>'): 'in:iron', 'input:steam', '>polyethylene'
 * - Output prefix ('out:', 'output:', '<', '^'): 'out:steel', 'output:oxygen', '<phenol'
 * - Quoted phrases ("..."): '"heavy fuel"', 'in:"heavy fuel"'
 */
public class ClientSearch {

    public record CategoryInfo(String displayName, int count) {}

    public record MatchedOutputResult(
            ResourceLocation id,
            String name,
            int index
    ) {}

    public static Map<String, CategoryInfo> discoverCategories(List<ApiModelRecipe.Searchable> allRecipes) {
        Map<String, CategoryInfo> map = new LinkedHashMap<>();
        if (allRecipes == null) return map;

        Map<String, Integer> counts = new HashMap<>();
        Map<String, String> names = new HashMap<>();

        for (ApiModelRecipe.Searchable sr : allRecipes) {
            String catId = sr.categoryId();
            if (catId == null || catId.isEmpty()) continue;

            counts.put(catId, counts.getOrDefault(catId, 0) + 1);
            if (!names.containsKey(catId) || names.get(catId).isEmpty()) {
                String dName = sr.categoryName();
                if (dName == null || dName.isEmpty()) {
                    dName = catId;
                }
                names.put(catId, dName);
            }
        }

        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            map.put(e.getKey(), new CategoryInfo(names.getOrDefault(e.getKey(), e.getKey()), e.getValue()));
        }

        return map;
    }

    public enum Scope {
        ALL,
        INPUT,
        OUTPUT
    }

    public enum MatchType {
        GENERAL,
        MOD_ID,      // @mod
        TAG,         // #tag
        CATEGORY,    // [category] or %category
        MACHINE      // m:machine, ws:machine, machine:machine, workstation:machine
    }

    public record QueryTerm(String text, MatchType type, Scope scope, boolean negated) {
        public QueryTerm(String text, MatchType type, boolean negated) {
            this(text, type, Scope.ALL, negated);
        }
    }

    public record AndGroup(List<QueryTerm> terms) {}

    public record ParsedQuery(List<AndGroup> orGroups, boolean isEmpty) {}

    private static final Pattern TOKEN_PATTERN = Pattern.compile("(!?(?:in:|input:|out:|output:|>|<|\\^|m:|ws:|machine:|workstation:))?\"([^\"]*)\"|\\[([^\\]]*)\\]|(\\S+)");

    public static ApiModelRecipe.Searchable buildIndex(Object recipe) {
        if (recipe == null) return null;
        if (recipe instanceof com.gtceu.calcboard.IntegrationJei.Wrapper<?> jrw) {
            return com.gtceu.calcboard.IntegrationJei.Indexer.buildIndex(jrw, com.gtceu.calcboard.IntegrationJeiAdapter.getJeiRuntime());
        }
        if (com.gtceu.calcboard.ApiUtil.ModCompat.isEmiLoaded() || isEmiRecipeObject(recipe)) {
            return com.gtceu.calcboard.IntegrationEmi.Indexer.buildIndex(recipe);
        }
        return null;
    }

    private static boolean isEmiRecipeObject(Object recipe) {
        if (recipe == null) return false;
        String name = recipe.getClass().getName();
        return name.startsWith("dev.emi.emi") || name.startsWith("com.gtceu.calcboard.IntegrationEmi");
    }

    /**
     * Finds a matching recipe that consumes the given inputId within the specified machine category or workstations,
     * prioritizing recipes that share the same secondary inputs/fluids (e.g. Lubricant vs Water) as templateNode.
     */
    public static ApiModelRecipe.Searchable findRecipeForInput(
            ApiModelNode templateNode,
            ResourceLocation inputId
    ) {
        if (templateNode == null || inputId == null) return null;
        List<ApiModelRecipe.Searchable> allRecipes = Cache.getGlobalRecipes();
        if (allRecipes == null || allRecipes.isEmpty()) return null;

        ResourceLocation catId = templateNode.getRecipeCategoryId();
        ResourceLocation machineIcon = templateNode.getMachineIcon();
        List<ResourceLocation> workstations = templateNode.getAvailableWorkstations();

        Set<String> targetKeys = new HashSet<>();
        if (catId != null) {
            targetKeys.add(catId.toString().toLowerCase(Locale.ROOT));
            targetKeys.add(catId.getPath().toLowerCase(Locale.ROOT));
        }
        if (machineIcon != null) {
            targetKeys.add(machineIcon.toString().toLowerCase(Locale.ROOT));
            targetKeys.add(machineIcon.getPath().toLowerCase(Locale.ROOT));
        }
        if (workstations != null) {
            for (ResourceLocation ws : workstations) {
                if (ws != null) {
                    targetKeys.add(ws.toString().toLowerCase(Locale.ROOT));
                    targetKeys.add(ws.getPath().toLowerCase(Locale.ROOT));
                }
            }
        }

        Set<ResourceLocation> templateInputIds = new HashSet<>();
        for (ApiModelRecipe.Stack in : templateNode.getInputs()) {
            if (in != null && in.getId() != null) {
                templateInputIds.add(in.getId());
            }
        }

        ApiModelRecipe.Searchable bestSr = null;
        int maxScore = -1;

        for (ApiModelRecipe.Searchable sr : allRecipes) {
            if (!sr.isSupported() || !sr.hasExactInput(inputId)) continue;
            if (!matchesCategoryOrWorkstation(sr.categoryId(), targetKeys)) continue;

            int score = calculateSecondaryMatchScore(sr, templateInputIds, inputId);
            if (score > maxScore) {
                maxScore = score;
                bestSr = sr;
            }
        }

        if (bestSr != null) {
            return bestSr;
        }

        String nodeName = templateNode.getName();
        String baseName = nodeName != null && nodeName.contains(" (") ? nodeName.substring(0, nodeName.indexOf(" (")).toLowerCase(Locale.ROOT).trim() : (nodeName != null ? nodeName.toLowerCase(Locale.ROOT).trim() : "");

        for (ApiModelRecipe.Searchable sr : allRecipes) {
            if (!sr.isSupported() || !sr.hasExactInput(inputId)) continue;
            String catName = sr.categoryName();
            if (catName == null || baseName.isEmpty() || !catName.toLowerCase(Locale.ROOT).contains(baseName)) continue;

            int score = calculateSecondaryMatchScore(sr, templateInputIds, inputId);
            if (score > maxScore) {
                maxScore = score;
                bestSr = sr;
            }
        }

        return bestSr;
    }

    private static boolean matchesCategoryOrWorkstation(String srCat, Set<String> targetKeys) {
        if (srCat == null || srCat.isEmpty()) return false;
        String lowerCat = srCat.toLowerCase(Locale.ROOT);
        if (targetKeys.contains(lowerCat)) return true;
        if (lowerCat.contains(":")) {
            String path = lowerCat.substring(lowerCat.indexOf(':') + 1);
            return targetKeys.contains(path);
        }
        return false;
    }

    private static int calculateSecondaryMatchScore(ApiModelRecipe.Searchable sr, Set<ResourceLocation> templateInputIds, ResourceLocation mainInputId) {
        if (sr.inputIds() == null || templateInputIds == null || templateInputIds.isEmpty()) return 0;
        int score = 0;
        for (ResourceLocation inId : sr.inputIds()) {
            if (inId == null || inId.equals(mainInputId)) continue;
            if (templateInputIds.contains(inId)) {
                score += 100;
            }
        }
        return score;
    }

    private record ParsedPrefix(Scope scope, MatchType type, boolean negated) {}

    private static ParsedPrefix parsePrefix(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return new ParsedPrefix(Scope.ALL, MatchType.GENERAL, false);
        }
        String p = prefix.toLowerCase(Locale.ROOT);
        boolean neg = p.startsWith("!");
        if (neg) p = p.substring(1);

        if (p.equals("in:") || p.equals("input:") || p.equals(">")) {
            return new ParsedPrefix(Scope.INPUT, MatchType.GENERAL, neg);
        }
        if (p.equals("out:") || p.equals("output:") || p.equals("<") || p.equals("^")) {
            return new ParsedPrefix(Scope.OUTPUT, MatchType.GENERAL, neg);
        }
        if (p.equals("m:") || p.equals("ws:") || p.equals("machine:") || p.equals("workstation:")) {
            return new ParsedPrefix(Scope.ALL, MatchType.MACHINE, neg);
        }
        return new ParsedPrefix(Scope.ALL, MatchType.GENERAL, neg);
    }

    public record StackSearchData(String name, String searchText) {}
    private static final Map<ResourceLocation, StackSearchData> STACK_DATA_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private static String formatName(String path) {
        String[] parts = path.replace('_', ' ').replace('-', ' ').split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1));
            }
            sb.append(" ");
        }
        return sb.toString().trim();
    }

    /**
     * Parses a user search query into boolean AST (OR groups containing AND terms).
     */
    public static ParsedQuery parseQuery(String query) {
        if (query == null || query.trim().isEmpty()) {
            return new ParsedQuery(Collections.emptyList(), true);
        }

        List<AndGroup> orGroups = new ArrayList<>();
        // Split by '|' for OR conditions
        String[] orParts = query.split("\\|");

        for (String part : orParts) {
            String trimmedPart = part.trim();
            if (trimmedPart.isEmpty()) continue;

            if ((trimmedPart.chars().filter(ch -> ch == '\"').count() % 2) != 0) {
                trimmedPart = trimmedPart + "\"";
            }

            List<QueryTerm> terms = new ArrayList<>();
            Matcher matcher = TOKEN_PATTERN.matcher(trimmedPart);

            while (matcher.find()) {
                String prefix = matcher.group(1);
                String quoted = matcher.group(2);
                String bracketed = matcher.group(3);
                String word = matcher.group(4);

                String token;
                MatchType type = MatchType.GENERAL;
                Scope scope = Scope.ALL;
                boolean negated = false;

                if (quoted != null) {
                    token = quoted.trim();
                    ParsedPrefix pp = parsePrefix(prefix);
                    type = pp.type();
                    scope = pp.scope();
                    negated = pp.negated();
                } else if (bracketed != null) {
                    token = bracketed.trim();
                    type = MatchType.CATEGORY;
                    scope = Scope.ALL;
                } else {
                    token = word != null ? word.trim() : "";
                    if (token.isEmpty() || token.equals("&") || token.equals("|")
                            || token.equals("!") || token.equals("@") || token.equals("#") || token.equals("%")
                            || token.equals("[") || token.equals("]") || token.equalsIgnoreCase("in:")
                            || token.equalsIgnoreCase("input:") || token.equalsIgnoreCase("out:")
                            || token.equalsIgnoreCase("output:") || token.equals(">") || token.equals("<") || token.equals("^")
                            || token.equalsIgnoreCase("m:") || token.equalsIgnoreCase("ws:")
                            || token.equalsIgnoreCase("machine:") || token.equalsIgnoreCase("workstation:")) {
                        continue;
                    }

                    if (token.startsWith("!") && token.length() > 1) {
                        negated = true;
                        token = token.substring(1);
                    }

                    // Check Input / Output scope prefixes
                    String lower = token.toLowerCase(Locale.ROOT);
                    if (lower.startsWith("in:")) {
                        scope = Scope.INPUT;
                        token = token.substring(3);
                    } else if (lower.startsWith("input:")) {
                        scope = Scope.INPUT;
                        token = token.substring(6);
                    } else if (token.startsWith(">") && token.length() > 1) {
                        scope = Scope.INPUT;
                        token = token.substring(1);
                    } else if (lower.startsWith("out:")) {
                        scope = Scope.OUTPUT;
                        token = token.substring(4);
                    } else if (lower.startsWith("output:")) {
                        scope = Scope.OUTPUT;
                        token = token.substring(7);
                    } else if ((token.startsWith("<") || token.startsWith("^")) && token.length() > 1) {
                        scope = Scope.OUTPUT;
                        token = token.substring(1);
                    }

                    if (token.startsWith("@") && token.length() > 1) {
                        type = MatchType.MOD_ID;
                        token = token.substring(1);
                    } else if (token.startsWith("#") && token.length() > 1) {
                        type = MatchType.TAG;
                        token = token.substring(1);
                    } else if (token.startsWith("[") && token.length() > 1) {
                        type = MatchType.CATEGORY;
                        token = token.substring(1);
                    } else if (token.startsWith("%") && token.length() > 1) {
                        type = MatchType.CATEGORY;
                        token = token.substring(1);
                    } else if (lower.startsWith("m:") && token.length() > 2) {
                        type = MatchType.MACHINE;
                        token = token.substring(2);
                    } else if (lower.startsWith("ws:") && token.length() > 3) {
                        type = MatchType.MACHINE;
                        token = token.substring(3);
                    } else if (lower.startsWith("machine:") && token.length() > 8) {
                        type = MatchType.MACHINE;
                        token = token.substring(8);
                    } else if (lower.startsWith("workstation:") && token.length() > 12) {
                        type = MatchType.MACHINE;
                        token = token.substring(12);
                    }

                    if (token.endsWith("]")) {
                        token = token.substring(0, token.length() - 1);
                    }
                }

                token = token.toLowerCase(Locale.ROOT).trim();
                if (!token.isEmpty()) {
                    terms.add(new QueryTerm(token, type, scope, negated));
                }
            }

            if (!terms.isEmpty()) {
                orGroups.add(new AndGroup(terms));
            }
        }

        return new ParsedQuery(orGroups, orGroups.isEmpty());
    }

    /**
     * Tests if a recipe matches a parsed query.
     */
    public static boolean matches(ApiModelRecipe.Searchable recipe, ParsedQuery query) {
        if (query.isEmpty()) return true;
        if (recipe == null) return false;

        // Any OR group must evaluate to TRUE
        for (AndGroup group : query.orGroups()) {
            if (matchesGroup(recipe, group)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesGroup(ApiModelRecipe.Searchable recipe, AndGroup group) {
        // ALL terms in an AND group must evaluate to TRUE
        for (QueryTerm term : group.terms()) {
            boolean termMatch = matchesTerm(recipe, term);
            if (term.negated()) {
                if (termMatch) return false; // Negated term matched -> group fails
            } else {
                if (!termMatch) return false; // Required term did not match -> group fails
            }
        }
        return true;
    }

    public static final Pattern COLOR_PATTERN = Pattern.compile("§[0-9a-fk-or]");

    public static String stripFormatting(String str) {
        if (str == null || str.indexOf('§') == -1) return str;
        return COLOR_PATTERN.matcher(str).replaceAll("");
    }

    private static boolean matchesTerm(ApiModelRecipe.Searchable recipe, QueryTerm term) {
        String text = term.text();
        String textSpaced = text.replace('_', ' ').trim();
        String textUnder = text.replace(' ', '_').trim();
        String textClean = text.replaceAll("_+$", "").trim();

        return switch (term.scope()) {
            case INPUT -> matchesInput(recipe, term.type(), text, textSpaced, textUnder, textClean);
            case OUTPUT -> matchesOutput(recipe, term.type(), text, textSpaced, textUnder, textClean);
            case ALL -> matchesAll(recipe, term.type(), text, textSpaced, textUnder, textClean);
        };
    }

    private static boolean matchesInput(ApiModelRecipe.Searchable recipe, MatchType type, String text, String textSpaced, String textUnder, String textClean) {
        return switch (type) {
            case MOD_ID -> recipe.inputSearchIndex().startsWith(text + ":") || recipe.inputSearchIndex().contains(" " + text + ":") || recipe.inputSearchIndex().contains(text);
            case TAG -> recipe.inputSearchIndex().contains(text) || recipe.inputSearchIndex().contains(textUnder);
            case CATEGORY, MACHINE -> false;
            case GENERAL -> recipe.inputSearchIndex().contains(text)
                    || (!textSpaced.isEmpty() && recipe.inputSearchIndex().contains(textSpaced))
                    || (!textUnder.isEmpty() && recipe.inputSearchIndex().contains(textUnder))
                    || (!textClean.isEmpty() && recipe.inputSearchIndex().contains(textClean));
        };
    }

    private static boolean matchesOutput(ApiModelRecipe.Searchable recipe, MatchType type, String text, String textSpaced, String textUnder, String textClean) {
        return switch (type) {
            case MOD_ID -> recipe.outputSearchIndex().startsWith(text + ":") || recipe.outputSearchIndex().contains(" " + text + ":") || recipe.outputSearchIndex().contains(text);
            case TAG -> recipe.outputSearchIndex().contains(text) || recipe.outputSearchIndex().contains(textUnder);
            case CATEGORY, MACHINE -> false;
            case GENERAL -> recipe.outputSearchIndex().contains(text)
                    || recipe.displayName().toLowerCase(Locale.ROOT).contains(text)
                    || (!textSpaced.isEmpty() && (recipe.outputSearchIndex().contains(textSpaced) || recipe.displayName().toLowerCase(Locale.ROOT).contains(textSpaced)))
                    || (!textUnder.isEmpty() && (recipe.outputSearchIndex().contains(textUnder) || recipe.displayName().toLowerCase(Locale.ROOT).contains(textUnder)))
                    || (!textClean.isEmpty() && (recipe.outputSearchIndex().contains(textClean) || recipe.displayName().toLowerCase(Locale.ROOT).contains(textClean)));
        };
    }

    private static boolean matchesAll(ApiModelRecipe.Searchable recipe, MatchType type, String text, String textSpaced, String textUnder, String textClean) {
        return switch (type) {
            case MOD_ID -> recipe.modId().contains(text) || recipe.inputSearchIndex().contains(text) || recipe.outputSearchIndex().contains(text);
            case TAG -> recipe.inputSearchIndex().contains(text) || recipe.inputSearchIndex().contains(textUnder) || recipe.outputSearchIndex().contains(text) || recipe.outputSearchIndex().contains(textUnder);
            case CATEGORY -> recipe.categoryId().contains(text)
                    || recipe.categoryId().contains(textUnder)
                    || recipe.categoryName().contains(text)
                    || recipe.categoryName().contains(textSpaced);
            case MACHINE -> matchesWorkstation(recipe, text, textSpaced, textUnder, textClean);
            case GENERAL -> {
                String dNameLower = recipe.displayName().toLowerCase(Locale.ROOT);
                yield dNameLower.contains(text)
                        || recipe.outputSearchIndex().contains(text)
                        || recipe.inputSearchIndex().contains(text)
                        || recipe.categoryName().contains(text)
                        || recipe.categoryId().contains(text)
                        || recipe.modId().contains(text)
                        || (!textSpaced.isEmpty() && (dNameLower.contains(textSpaced) || recipe.outputSearchIndex().contains(textSpaced) || recipe.inputSearchIndex().contains(textSpaced) || recipe.categoryName().contains(textSpaced)))
                        || (!textUnder.isEmpty() && (dNameLower.contains(textUnder) || recipe.outputSearchIndex().contains(textUnder) || recipe.inputSearchIndex().contains(textUnder) || recipe.categoryId().contains(textUnder)))
                        || (!textClean.isEmpty() && (dNameLower.contains(textClean) || recipe.outputSearchIndex().contains(textClean) || recipe.inputSearchIndex().contains(textClean) || recipe.categoryName().contains(textClean)));
            }
        };
    }

    private static boolean matchesWorkstation(ApiModelRecipe.Searchable recipe, String text, String textSpaced, String textUnder, String textClean) {
        String ws = recipe.workstationSearchIndex();
        if (!ws.isEmpty()) {
            return matchesWorkstationText(ws, text, textSpaced, textUnder, textClean);
        }
        ResourceLocation catId = ResourceLocation.tryParse(recipe.modId() + ":" + recipe.categoryId());
        if (catId == null) return false;
        return matchesCapabilityWorkstations(catId, text, textSpaced, textUnder);
    }

    private static boolean matchesWorkstationText(String ws, String text, String textSpaced, String textUnder, String textClean) {
        return ws.contains(text)
                || (!textSpaced.isEmpty() && ws.contains(textSpaced))
                || (!textUnder.isEmpty() && ws.contains(textUnder))
                || (!textClean.isEmpty() && ws.contains(textClean));
    }

    private static boolean matchesCapabilityWorkstations(ResourceLocation catId, String text, String textSpaced, String textUnder) {
        var cap = com.gtceu.calcboard.ApiCatalogCapabilities.getInstance().getCapability(catId);
        if (cap == null) return false;
        for (ResourceLocation wsId : cap.availableWorkstations()) {
            if (wsId != null && matchesWorkstationId(wsId, text, textSpaced, textUnder)) {
                return true;
            }
        }
        return false;
    }

    private static boolean matchesWorkstationId(ResourceLocation wsId, String text, String textSpaced, String textUnder) {
        String p = wsId.getPath().toLowerCase(Locale.ROOT);
        return p.contains(text)
                || (!textSpaced.isEmpty() && p.contains(textSpaced))
                || (!textUnder.isEmpty() && p.contains(textUnder))
                || wsId.toString().toLowerCase(Locale.ROOT).contains(text);
    }

    /**
     * Finds the primary output matching the active search query or contextual target.
     * Used for promoting the matched secondary output to the front of row icons and title label.
     */
    public static MatchedOutputResult findMatchedOutput(ApiModelRecipe.Searchable recipe, ParsedQuery query, ResourceLocation contextId, String contextName) {
        if (recipe == null) return null;

        MatchedOutputResult byId = findMatchedOutputByContextId(recipe, contextId);
        if (byId != null) return byId;

        MatchedOutputResult byName = findMatchedOutputByContextName(recipe, contextName);
        if (byName != null) return byName;

        return findMatchedOutputByQuery(recipe, query);
    }

    private static MatchedOutputResult findMatchedOutputByContextId(ApiModelRecipe.Searchable recipe, ResourceLocation contextId) {
        if (contextId == null || recipe.outputIds() == null) return null;
        for (int i = 0; i < recipe.outputIds().length; i++) {
            ResourceLocation outId = recipe.outputIds()[i];
            if (outId != null && (outId.equals(contextId) || outId.getPath().equalsIgnoreCase(contextId.getPath()))) {
                String name = (recipe.outputNames() != null && i < recipe.outputNames().length) ? recipe.outputNames()[i] : null;
                return new MatchedOutputResult(outId, name, i);
            }
        }
        return null;
    }

    private static MatchedOutputResult findMatchedOutputByContextName(ApiModelRecipe.Searchable recipe, String contextName) {
        if (contextName == null || contextName.isEmpty() || recipe.outputNames() == null) return null;
        for (int i = 0; i < recipe.outputNames().length; i++) {
            String outName = recipe.outputNames()[i];
            if (outName != null && outName.equalsIgnoreCase(contextName)) {
                ResourceLocation id = (recipe.outputIds() != null && i < recipe.outputIds().length) ? recipe.outputIds()[i] : null;
                return new MatchedOutputResult(id, outName, i);
            }
        }
        return null;
    }

    private static MatchedOutputResult findMatchedOutputByQuery(ApiModelRecipe.Searchable recipe, ParsedQuery query) {
        if (query == null || query.isEmpty() || query.orGroups() == null || recipe.outputNames() == null) return null;
        for (AndGroup group : query.orGroups()) {
            MatchedOutputResult match = findMatchedOutputInGroup(recipe, group);
            if (match != null) return match;
        }
        return null;
    }

    private static MatchedOutputResult findMatchedOutputInGroup(ApiModelRecipe.Searchable recipe, AndGroup group) {
        for (QueryTerm term : group.terms()) {
            MatchedOutputResult match = findMatchedOutputForTerm(recipe, term);
            if (match != null) return match;
        }
        return null;
    }

    private static MatchedOutputResult findMatchedOutputForTerm(ApiModelRecipe.Searchable recipe, QueryTerm term) {
        if (term.negated()) return null;
        if (term.scope() == Scope.INPUT || term.type() == MatchType.CATEGORY || term.type() == MatchType.MACHINE) return null;

        String t = term.text().toLowerCase(Locale.ROOT).trim();
        if (t.isEmpty()) return null;
        String tSpaced = t.replace('_', ' ').trim();
        String tUnder = t.replace(' ', '_').trim();

        MatchedOutputResult exactMatch = matchOutputTerm(recipe, t, tSpaced, tUnder, true);
        if (exactMatch != null) return exactMatch;

        return matchOutputTerm(recipe, t, tSpaced, tUnder, false);
    }

    private static MatchedOutputResult matchOutputTerm(ApiModelRecipe.Searchable recipe, String t, String tSpaced, String tUnder, boolean exactOnly) {
        if (recipe.outputNames() == null) return null;
        for (int i = 0; i < recipe.outputNames().length; i++) {
            String outName = recipe.outputNames()[i];
            ResourceLocation outId = (recipe.outputIds() != null && i < recipe.outputIds().length) ? recipe.outputIds()[i] : null;

            if (matchesOutputNameOrPath(outName, outId, t, tSpaced, tUnder, exactOnly)) {
                return new MatchedOutputResult(outId, outName, i);
            }
        }
        return null;
    }

    private static boolean matchesOutputNameOrPath(String outName, ResourceLocation outId, String t, String tSpaced, String tUnder, boolean exactOnly) {
        if (outName != null) {
            String lowerName = outName.toLowerCase(Locale.ROOT);
            if (exactOnly) {
                if (lowerName.equals(t) || lowerName.equals(tSpaced) || lowerName.startsWith(t) || lowerName.startsWith(tSpaced)) return true;
            } else {
                if (lowerName.contains(t) || (!tSpaced.isEmpty() && lowerName.contains(tSpaced))) return true;
            }
        }
        if (outId != null) {
            String lowerPath = outId.getPath().toLowerCase(Locale.ROOT);
            if (exactOnly) {
                return lowerPath.equals(t) || lowerPath.equals(tUnder) || lowerPath.startsWith(t) || lowerPath.startsWith(tUnder);
            } else {
                return lowerPath.contains(t) || (!tUnder.isEmpty() && lowerPath.contains(tUnder));
            }
        }
        return false;
    }

    /**
     * Finds alternative recipes suitable for switching an existing node,
     * ranked by category/machine match and shared output ingredients.
     */
    public static List<ApiModelRecipe.Searchable> findAlternativeRecipes(com.gtceu.calcboard.ApiModelNode node, List<ApiModelRecipe.Searchable> allRecipes) {
        if (node == null || allRecipes == null || allRecipes.isEmpty()) return Collections.emptyList();

        ResourceLocation machineIcon = node.getMachineIcon();
        ResourceLocation catId = node.getRecipeCategoryId();
        String machinePath = (machineIcon != null) ? machineIcon.getPath().toLowerCase(Locale.ROOT) : "";
        String catPath = (catId != null) ? catId.getPath().toLowerCase(Locale.ROOT) : "";

        List<ApiModelRecipe.Stack> currentOutputs = node.getOutputs();
        Set<ResourceLocation> outIds = new HashSet<>();
        Set<String> outNames = new HashSet<>();
        for (ApiModelRecipe.Stack out : currentOutputs) {
            if (out != null) {
                if (out.getId() != null) outIds.add(out.getId());
                if (out.getDisplayName() != null) outNames.add(out.getDisplayName().toLowerCase(Locale.ROOT));
            }
        }

        record ScoredAlternative(ApiModelRecipe.Searchable recipe, int score) {}
        List<ScoredAlternative> list = new ArrayList<>();

        for (ApiModelRecipe.Searchable sr : allRecipes) {
            if (sr == null) continue;
            int score = 0;

            String srCat = sr.categoryId().toLowerCase(Locale.ROOT);
            boolean machineMatch = (!machinePath.isEmpty() && (srCat.equals(machinePath) || srCat.contains(machinePath)))
                    || (!catPath.isEmpty() && (srCat.equals(catPath) || srCat.contains(catPath)));

            if (machineMatch) {
                score += 10000;
            }

            score += calculateAlternativeSharedScore(sr, outIds, outNames);

            if (score > 0) {
                list.add(new ScoredAlternative(sr, score));
            }
        }

        list.sort((a, b) -> Integer.compare(b.score(), a.score()));

        return list.stream()
                .limit(80)
                .map(ScoredAlternative::recipe)
                .toList();
    }

    private static int calculateAlternativeSharedScore(ApiModelRecipe.Searchable sr, Set<ResourceLocation> outIds, Set<String> outNames) {
        int score = 0;
        if (sr.outputIds() != null) {
            for (ResourceLocation rid : sr.outputIds()) {
                if (rid != null && outIds.contains(rid)) {
                    score += 4000;
                }
            }
        }
        if (sr.outputNames() != null) {
            for (String oname : sr.outputNames()) {
                if (oname != null && outNames.contains(oname.toLowerCase(Locale.ROOT))) {
                    score += 2000;
                }
            }
        }
        return score;
    }

    /**
     * Categorical ranking score:
     * 3: Query matches directly in outputs or display name
     * 2: Query matches in inputs or category
     * 1: General match in full index
     */
    public static int calculateRank(ApiModelRecipe.Searchable recipe, ParsedQuery query) {
        if (query.isEmpty()) return 1;

        int maxScore = 1;
        for (AndGroup group : query.orGroups()) {
            boolean allInOutputs = true;
            boolean allInInputsOrCat = true;

            for (QueryTerm term : group.terms()) {
                if (term.negated()) continue;
                String t = term.text();
                String tSpaced = t.replace('_', ' ').trim();
                String tUnder = t.replace(' ', '_').trim();
                String tClean = t.replaceAll("_+$", "").trim();

                if (allInOutputs && !checkTermMatch(recipe, term, t, tSpaced, tUnder, tClean, true)) {
                    allInOutputs = false;
                }
                if (allInInputsOrCat && !checkTermMatch(recipe, term, t, tSpaced, tUnder, tClean, false)) {
                    allInInputsOrCat = false;
                }
                if (!allInOutputs && !allInInputsOrCat) {
                    break;
                }
            }

            int groupScore = 1;
            if (allInOutputs) {
                groupScore = 3;
            } else if (allInInputsOrCat) {
                groupScore = 2;
            }
            if (groupScore > maxScore) {
                maxScore = groupScore;
            }
        }
        return maxScore;
    }

    private static boolean checkTermMatch(ApiModelRecipe.Searchable recipe, QueryTerm term, String t, String tSpaced, String tUnder, String tClean, boolean isOutputCheck) {
        if (term.scope() == Scope.OUTPUT) {
            return isOutputCheck && matchesOutput(recipe, term.type(), t, tSpaced, tUnder, tClean);
        }
        if (term.scope() == Scope.INPUT) {
            return !isOutputCheck && matchesInput(recipe, term.type(), t, tSpaced, tUnder, tClean);
        }
        if (isOutputCheck) {
            return recipe.outputSearchIndex().contains(t) || recipe.displayName().toLowerCase(Locale.ROOT).contains(t);
        }
        return recipe.inputSearchIndex().contains(t) || recipe.categoryName().contains(t) || recipe.categoryId().contains(t);
    }

    /**
     * Highly responsive fine-grained relevance score for sorting search results.
     */
    public static int calculateRelevanceScore(ApiModelRecipe.Searchable recipe, ParsedQuery query) {
        if (query.isEmpty()) return 0;

        int score = 0;
        for (AndGroup group : query.orGroups()) {
            score += calculateGroupScore(recipe, group);
        }
        return score;
    }

    private static int calculateGroupScore(ApiModelRecipe.Searchable recipe, AndGroup group) {
        String fullGroupText = buildGroupSearchText(group);
        String fullGroupUnder = fullGroupText.replace(' ', '_');

        String dn = recipe.displayName().toLowerCase(Locale.ROOT);
        String cat = recipe.categoryName().toLowerCase(Locale.ROOT);
        String catId = recipe.categoryId().toLowerCase(Locale.ROOT);

        int score = 0;
        if (!fullGroupText.isEmpty()) {
            score += scoreFullGroupText(fullGroupText, fullGroupUnder, dn, cat, catId);
        }

        for (QueryTerm term : group.terms()) {
            if (term.negated()) continue;
            score += calculateTermScore(term, recipe, cat, catId, dn);
        }
        return score;
    }

    private static String buildGroupSearchText(AndGroup group) {
        StringBuilder groupTextSb = new StringBuilder();
        for (QueryTerm term : group.terms()) {
            if (term.negated()) {
                continue;
            }
            if (groupTextSb.length() > 0) {
                groupTextSb.append(" ");
            }
            groupTextSb.append(term.text());
        }
        return groupTextSb.toString().toLowerCase(Locale.ROOT);
    }

    private static int scoreFullGroupText(String fullGroupText, String fullGroupUnder, String dn, String cat, String catId) {
        int score = 0;
        if (dn.equals(fullGroupText)) {
            score += 20000;
        } else if (dn.startsWith(fullGroupText)) {
            score += 10000;
        } else if (dn.contains(fullGroupText)) {
            score += 6000;
        }

        if (cat.equals(fullGroupText) || catId.equals(fullGroupText) || catId.equals(fullGroupUnder)) {
            score += 18000;
        } else if (cat.contains(fullGroupText) || catId.contains(fullGroupText) || catId.contains(fullGroupUnder)) {
            score += 9000;
        }
        return score;
    }

    private static int calculateTermScore(QueryTerm term, ApiModelRecipe.Searchable recipe, String cat, String catId, String dn) {
        String t = term.text();
        String tUnder = t.replace(' ', '_');

        if (term.type() == MatchType.CATEGORY) {
            return scoreCategoryTerm(t, tUnder, cat, catId);
        }
        if (term.type() == MatchType.MACHINE) {
            return scoreMachineTerm(recipe, t, tUnder);
        }
        if (term.type() == MatchType.MOD_ID) {
            return scoreModIdTerm(term, recipe, t);
        }
        if (term.type() == MatchType.TAG) {
            return scoreTagTerm(recipe, t, tUnder);
        }
        return scoreGeneralTerm(term, recipe, t, tUnder, cat, catId, dn);
    }

    private static int scoreMachineTerm(ApiModelRecipe.Searchable recipe, String t, String tUnder) {
        String ws = recipe.workstationSearchIndex();
        if (ws.contains(t) || ws.contains(tUnder)) return 15000;
        return 0;
    }

    private static int scoreCategoryTerm(String t, String tUnder, String cat, String catId) {
        if (cat.equals(t) || catId.equals(t) || catId.equals(tUnder)) return 20000;
        if (cat.contains(t) || catId.contains(t) || catId.contains(tUnder)) return 10000;
        return 0;
    }

    private static int scoreModIdTerm(QueryTerm term, ApiModelRecipe.Searchable recipe, String t) {
        if (term.scope() == Scope.INPUT) {
            if (recipe.inputSearchIndex().startsWith(t + ":") || recipe.inputSearchIndex().contains(" " + t + ":")) return 10000;
            return 0;
        }
        if (term.scope() == Scope.OUTPUT) {
            if (recipe.outputSearchIndex().startsWith(t + ":") || recipe.outputSearchIndex().contains(" " + t + ":")) return 10000;
            return 0;
        }
        if (recipe.modId().equals(t)) return 10000;
        if (recipe.modId().contains(t)) return 5000;
        return 0;
    }

    private static int scoreTagTerm(ApiModelRecipe.Searchable recipe, String t, String tUnder) {
        if (recipe.inputSearchIndex().contains(t) || recipe.inputSearchIndex().contains(tUnder)
                || recipe.outputSearchIndex().contains(t) || recipe.outputSearchIndex().contains(tUnder)) {
            return 8000;
        }
        return 0;
    }

    private static int scoreGeneralTerm(QueryTerm term, ApiModelRecipe.Searchable recipe, String t, String tUnder, String cat, String catId, String dn) {
        int s = 0;
        if (term.scope() == Scope.OUTPUT) {
            if (dn.equals(t)) s += 12000;
            else if (dn.startsWith(t)) s += 6000;
            else if (dn.contains(t)) s += 3000;

            if (recipe.outputSearchIndex().contains(t)) s += 3000;
            return s;
        }
        if (term.scope() == Scope.INPUT) {
            if (recipe.inputSearchIndex().contains(t)) s += 4000;
            return s;
        }

        if (dn.equals(t)) s += 10000;
        else if (dn.startsWith(t)) s += 5000;
        else if (dn.contains(t)) s += 2500;

        if (cat.equals(t) || catId.equals(t) || catId.equals(tUnder)) s += 4000;
        else if (cat.contains(t) || catId.contains(t) || catId.contains(tUnder)) s += 2000;

        if (recipe.outputSearchIndex().contains(t)) s += 1500;
        else if (recipe.inputSearchIndex().contains(t)) s += 800;
        return s;
    }

    public static void clearCaches() {
        if (com.gtceu.calcboard.ApiUtil.ModCompat.isEmiLoaded()) {
            com.gtceu.calcboard.IntegrationEmi.Indexer.clearCaches();
        }
        STACK_DATA_CACHE.clear();
    }

    /**
     * The recipes of the recipe viewer, looked up per machine category. Create a new one for every action,
     * so it never holds on to recipes from before a reload.
     */
    public static final class Source implements ApiSolverOres.RecipeSource {

        private final List<ApiModelRecipe.Searchable> recipes = Cache.getGlobalRecipes();
        private final Map<ResourceLocation, List<ApiModelRecipe.Searchable>> byCategory = new HashMap<>();

        @Override
        public List<ApiModelRecipe.Searchable> inCategory(ResourceLocation categoryId) {
            if (categoryId == null) return List.of();
            // The index keeps only the path of a category, so recipes from same-named categories are
            // told apart when they are built.
            return byCategory.computeIfAbsent(categoryId, id -> recipes.stream()
                    .filter(recipe -> id.getPath().equalsIgnoreCase(recipe.categoryId()) || id.toString().equalsIgnoreCase(recipe.categoryId()))
                    .toList());
        }

        @Override
        public ApiModelNode build(ApiModelRecipe.Searchable recipe) {
            return ClientSearchDialog.Spawner.convertRecipeToNode(recipe.recipe());
        }
    }

    /**
     * Manages the static global recipe cache, background indexing lifecycles,
     * and recipe favorite tracking.
     */
    public static final class Cache {

        public record RecipeLoadingProgress(int currentPhase, int totalPhases, String phaseKey, String detail) {}

        private static final ExecutorService INDEX_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "GTCalcBoard-RecipeIndexer");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });

        private static final List<ApiModelRecipe.Searchable> GLOBAL_RECIPES = Collections.synchronizedList(new ArrayList<>());
        private static final List<Runnable> ON_COMPLETE_CALLBACKS = Collections.synchronizedList(new ArrayList<>());
        private static final List<Runnable> FAVORITES_LISTENERS = new CopyOnWriteArrayList<>();

        private static volatile boolean GLOBAL_CACHED = false;
        private static volatile boolean IS_CACHING = false;
        private static volatile long GLOBAL_VERSION = 0;
        private static volatile ApiModelRecipe.Fingerprint CACHED_FINGERPRINT = ApiModelRecipe.Fingerprint.EMPTY;
        private static volatile RecipeLoadingProgress CACHING_PROGRESS = new RecipeLoadingProgress(1, 4, "gui.gtcalcboard.loading_recipe_phase.1", "");

        private Cache() {}

        public static void registerFavoritesListener(Runnable listener) {
            if (listener != null) {
                FAVORITES_LISTENERS.add(listener);
            }
        }

        public static void unregisterFavoritesListener(Runnable listener) {
            FAVORITES_LISTENERS.remove(listener);
        }

        public static void notifyFavoritesChanged() {
            ClientGuiWidgets.FavoritesDock.clearCache();
            for (Runnable r : FAVORITES_LISTENERS) {
                try {
                    r.run();
                } catch (Throwable ignored) {}
            }
        }

        public static Set<ResourceLocation> getFavoriteRecipeIds() {
            try {
                return com.gtceu.calcboard.Integration.getActiveAdapter().getFavoriteRecipeIds();
            } catch (Throwable t) {
                return Collections.emptySet();
            }
        }

        public static boolean isRecipeFavorite(Object recipe) {
            if (recipe == null) return false;
            try {
                return com.gtceu.calcboard.Integration.getActiveAdapter().isFavorite(recipe);
            } catch (Throwable t) {
                return false;
            }
        }

        public static void toggleFavoriteRecipe(Object recipe) {
            if (recipe == null) return;
            try {
                com.gtceu.calcboard.Integration.getActiveAdapter().toggleFavorite(recipe);
            } catch (Throwable ignored) {}
        }

        public static void clearGlobalCache() {
            GLOBAL_RECIPES.clear();
            ON_COMPLETE_CALLBACKS.clear();
            GLOBAL_CACHED = false;
            IS_CACHING = false;
            CACHED_FINGERPRINT = ApiModelRecipe.Fingerprint.EMPTY;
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

        public static ApiModelRecipe.Fingerprint getCachedFingerprint() {
            return CACHED_FINGERPRINT;
        }

        public static void setCachedFingerprintForTesting(ApiModelRecipe.Fingerprint fingerprint) {
            CACHED_FINGERPRINT = fingerprint != null ? fingerprint : ApiModelRecipe.Fingerprint.EMPTY;
        }

        public static List<ApiModelRecipe.Searchable> getGlobalRecipes() {
            synchronized (GLOBAL_RECIPES) {
                return new ArrayList<>(GLOBAL_RECIPES);
            }
        }

        public static void setGlobalRecipesForTesting(List<ApiModelRecipe.Searchable> recipes) {
            synchronized (GLOBAL_RECIPES) {
                GLOBAL_RECIPES.clear();
                if (recipes != null) {
                    GLOBAL_RECIPES.addAll(recipes);
                }
                GLOBAL_CACHED = true;
                GLOBAL_VERSION++;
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

            var adapter = com.gtceu.calcboard.Integration.getActiveAdapter();
            if (!adapter.isRecipeBakingComplete()) {
                if (IS_CACHING) return;
                IS_CACHING = true;
                CACHING_PROGRESS = new RecipeLoadingProgress(1, 4, "gui.gtcalcboard.loading_recipe_phase.1", "Waiting for " + adapter.getViewerId().toUpperCase(Locale.ROOT) + " recipes to bake...");
                adapter.runWhenReady(() -> {
                    IS_CACHING = false;
                    ensureGlobalRecipesCachedAsync(null);
                });
                return;
            }

            ApiModelRecipe.Fingerprint currentFingerprint = adapter.computeFingerprint();
            if (GLOBAL_CACHED && CACHED_FINGERPRINT.matches(currentFingerprint)) {
                com.gtceu.calcboard.CalcBoard.LOGGER.info(
                        "[GTCalcBoard] [RecipeSearch] Recipe fingerprint matched ({} {} recipes). Reusing existing cache without re-indexing.",
                        currentFingerprint.recipeCount(), adapter.getViewerId().toUpperCase(Locale.ROOT)
                );
                dispatchCompletedCallbacks();
                return;
            }

            if (IS_CACHING) return;

            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.level == null) {
                return;
            }

            startIndexingAsync(adapter, currentFingerprint);
        }

        private static void dispatchCompletedCallbacks() {
            List<Runnable> callbacks;
            synchronized (ON_COMPLETE_CALLBACKS) {
                callbacks = new ArrayList<>(ON_COMPLETE_CALLBACKS);
                ON_COMPLETE_CALLBACKS.clear();
            }
            for (Runnable cb : callbacks) {
                Minecraft.getInstance().execute(cb);
            }
        }

        private static void startIndexingAsync(com.gtceu.calcboard.Integration.Adapter adapter, ApiModelRecipe.Fingerprint fingerprint) {
            IS_CACHING = true;
            CACHING_PROGRESS = new RecipeLoadingProgress(1, 4, "gui.gtcalcboard.loading_recipe_phase.1", "Connecting to " + adapter.getViewerId().toUpperCase(Locale.ROOT) + " Recipe Manager");

            CompletableFuture.runAsync(() -> {
                try {
                    long startNanos = System.nanoTime();
                    List<ApiModelRecipe.Searchable> rawList = adapter.collectSearchableRecipes();

                    CACHING_PROGRESS = new RecipeLoadingProgress(2, 4, "gui.gtcalcboard.loading_recipe_phase.2", rawList.size() + " Recipes");
                    List<ApiModelRecipe.Searchable> tempList = new ArrayList<>(rawList);
                    for (com.gtceu.calcboard.ApiMods.Adapter modAdapter : com.gtceu.calcboard.ApiMods.getAllLoadedAdapters()) {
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

                    CACHING_PROGRESS = new RecipeLoadingProgress(3, 4, "gui.gtcalcboard.loading_recipe_phase.3", "Baking Machine Capabilities Matrix");
                    ClientSearchFilter.updateDiscoveredCategories(ClientSearch.discoverCategories(tempList));
                    try {
                        com.gtceu.calcboard.ApiCatalogCapabilities.getInstance().bake(null);
                    } catch (Throwable ignored) {}
                    CACHING_PROGRESS = new RecipeLoadingProgress(4, 4, "gui.gtcalcboard.loading_recipe_phase.3", "Completed");

                    long elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L;
                    com.gtceu.calcboard.CalcBoard.LOGGER.info(
                            "[GTCalcBoard] [RecipeSearch] Indexed {} {} recipes in {}ms in background.",
                            tempList.size(), adapter.getViewerId().toUpperCase(Locale.ROOT), elapsedMs
                    );

                    try {
                        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(
                                new com.gtceu.calcboard.ApiModelEvents.CatalogLifecycle.RecipesReady(tempList.size(), elapsedMs)
                        );
                    } catch (Throwable ignored) {}

                    dispatchCompletedCallbacks();
                } catch (Throwable t) {
                    com.gtceu.calcboard.CalcBoard.LOGGER.error("[GTCalcBoard] [RecipeSearch] Error during recipe indexing", t);
                } finally {
                    IS_CACHING = false;
                }
            }, INDEX_EXECUTOR);
        }
    }

    /**
     * Dedicated query execution engine for recipe search, handling asynchronous
     * debounce scheduling, filter chip matching, contextual scoring, and default recipe resolution.
     */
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

        public Query() {}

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

        public void scheduleSearch(String query, ContextualWireTarget contextualTarget, boolean showFavoritesOnly, Consumer<List<ApiModelRecipe.Searchable>> onResults) {
            final int currentVersion = searchVersion.incrementAndGet();
            cancelPendingSearch();

            if (query == null || query.trim().isEmpty()) {
                List<ApiModelRecipe.Searchable> syncResults = computeSearchResults("", contextualTarget, showFavoritesOnly);
                if (onResults != null) {
                    onResults.accept(syncResults);
                }
                return;
            }

            pendingSearchTask = SEARCH_SCHEDULER.schedule(() -> {
                try {
                    if (currentVersion != searchVersion.get()) {
                        return;
                    }

                    List<ApiModelRecipe.Searchable> results = computeSearchResults(query, contextualTarget, showFavoritesOnly);
                    if (currentVersion == searchVersion.get()) {
                        Minecraft.getInstance().execute(() -> {
                            if (currentVersion == searchVersion.get() && onResults != null) {
                                onResults.accept(results);
                            }
                        });
                    }
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }, 50, TimeUnit.MILLISECONDS);
        }

        public List<ApiModelRecipe.Searchable> computeSearchResults(String query, ContextualWireTarget contextualWireTarget, boolean showFavoritesOnly) {
            ParsedQuery parsedQuery = ClientSearch.parseQuery(query);
            this.currentParsedQuery = parsedQuery;

            boolean isTutorial = ClientTutorial.getInstance().isActive();
            List<ApiModelRecipe.Searchable> sourceList;
            if (isTutorial) {
                sourceList = getTutorialDummyRecipes();
            } else {
                List<ApiModelRecipe.Searchable> globalList = Cache.getGlobalRecipes();
                if (globalList.isEmpty()) {
                    Cache.ensureGlobalRecipesCachedAsync(null);
                    return Collections.emptyList();
                }
                sourceList = globalList;
            }

            record ScoredRecipe(ApiModelRecipe.Searchable recipe, int score, int contextualScore, boolean isDefault, boolean isFavorite) {}

            boolean hasContext = (contextualWireTarget != null && contextualWireTarget.sourceStack != null);
            boolean targetIsFluid = hasContext && contextualWireTarget.sourceStack.isFluid();
            String targetIdPath = (hasContext && contextualWireTarget.sourceStack.getId() != null)
                    ? contextualWireTarget.sourceStack.getId().getPath().toLowerCase(Locale.ROOT) : null;
            String targetName = (hasContext && contextualWireTarget.sourceStack.getDisplayName() != null)
                    ? contextualWireTarget.sourceStack.getDisplayName().toLowerCase(Locale.ROOT) : null;

            ClientSearchFilter.Config filterConfig = ClientSearchFilter.Config.getInstance();
            Set<ResourceLocation> allFavoriteIds = Cache.getFavoriteRecipeIds();
            boolean hasQuery = (query != null && !query.trim().isEmpty());

            ExecContext searchContext = new ExecContext(
                    contextualWireTarget,
                    showFavoritesOnly,
                    allFavoriteIds,
                    filterConfig,
                    isTutorial
            );
            Spec searchSpecification = SpecBuilder.buildDefault(parsedQuery, searchContext);

            ResourceLocation contextualDefaultRecipeId = null;
            if (hasContext && contextualWireTarget.sourceStack != null && ApiUtil.ModCompat.isEmiLoaded()) {
                contextualDefaultRecipeId = com.gtceu.calcboard.IntegrationEmi.Search.resolveContextualDefaultRecipeId(contextualWireTarget.sourceStack, targetIsFluid);
            }
            this.currentContextualDefaultRecipeId = contextualDefaultRecipeId;
            final ResourceLocation finalContextualDefaultId = contextualDefaultRecipeId;

            List<ScoredRecipe> candidateList = sourceList.parallelStream()
                    .filter(sr -> searchSpecification.isSatisfiedBy(sr, searchContext))
                    .map(sr -> {
                        int contextualScore = 0;
                        if (hasContext) {
                            ResourceLocation targetId = contextualWireTarget.sourceStack.getId();
                            boolean isStress = contextualWireTarget.sourceStack.isStressUnit();
                            if (!contextualWireTarget.sourceIsInput) {
                                // Looking for CONSUMERS (recipes with matching input)
                                if (targetId != null && sr.hasExactInput(targetId)) {
                                    contextualScore = 100000;
                                } else if (targetIdPath != null && sr.hasInputPath(targetIdPath)) {
                                    contextualScore = 80000;
                                } else if (targetName != null && sr.hasExactInputName(targetName)) {
                                    contextualScore = 50000;
                                } else if (isStress && (sr.inputIndex().contains("stress_units") || sr.inputIndex().contains("create:stress_units"))) {
                                    contextualScore = 90000;
                                }
                            } else {
                                // Looking for PRODUCERS (recipes with matching output)
                                if (targetId != null && sr.hasExactOutput(targetId)) {
                                    contextualScore = 100000;
                                } else if (targetIdPath != null && sr.hasOutputPath(targetIdPath)) {
                                    contextualScore = 80000;
                                } else if (targetName != null && sr.hasExactOutputName(targetName)) {
                                    contextualScore = 50000;
                                } else if (isStress && (sr.outputIndex().contains("stress_units") || sr.outputIndex().contains("create:stress_units"))) {
                                    contextualScore = 90000;
                                }
                            }
                        }

                        int totalScore = contextualScore;
                        if (hasQuery) {
                            totalScore += ClientSearch.calculateRelevanceScore(sr, parsedQuery);
                        } else {
                            // Default recommendations when search query is empty
                            String cat = sr.categoryId().toLowerCase(Locale.ROOT);
                            if (!cat.equals("crafting") && !cat.equals("minecraft:crafting")) {
                                totalScore += 100;
                            }
                            if (cat.contains("turbine") || cat.contains("generator") || cat.contains("boiler")) {
                                totalScore += 50;
                            }
                        }

                        boolean isFav = false;
                        ResourceLocation rId = sr.recipeId();
                        if (rId != null && allFavoriteIds != null && allFavoriteIds.contains(rId)) {
                            isFav = true;
                        }
                        return new ScoredRecipe(sr, totalScore, contextualScore, false, isFav);
                    })
                    .filter(sr -> !hasContext || sr.contextualScore() > 0)
                    .sorted((a, b) -> Integer.compare(b.score(), a.score()))
                    .limit(200)
                    .toList();

            // 2. Sequential thread-safe resolution of Default Recipe on the top 200 candidates only
            List<ScoredRecipe> resolvedMatches = new ArrayList<>(candidateList.size());
            for (ScoredRecipe sr : candidateList) {
                boolean isDefault = false;
                if (ApiUtil.ModCompat.isEmiLoaded()) {
                    isDefault = com.gtceu.calcboard.IntegrationEmi.Search.isDefaultRecipe(sr.recipe().recipe(), hasContext, finalContextualDefaultId, hasQuery, parsedQuery);
                }
                resolvedMatches.add(new ScoredRecipe(sr.recipe(), sr.score(), sr.contextualScore(), isDefault, sr.isFavorite()));
            }

            resolvedMatches.sort((a, b) -> {
                int cmp = Integer.compare(b.score(), a.score());
                if (cmp != 0) return cmp;
                if (a.isDefault() != b.isDefault()) {
                    return a.isDefault() ? -1 : 1;
                }
                if (a.isFavorite() != b.isFavorite()) {
                    return a.isFavorite() ? -1 : 1;
                }
                return a.recipe().displayName().compareTo(b.recipe().displayName());
            });

            return resolvedMatches.stream()
                    .limit(150)
                    .map(ScoredRecipe::recipe)
                    .toList();
        }

        public static List<ApiModelRecipe.Searchable> getTutorialDummyRecipes() {
            List<ApiModelRecipe.Searchable> list = new ArrayList<>();

            // 1. Steam Turbine (Tutorial)
            ApiModelNode turbine = ApiModelNode.create("Steam Turbine (Tutorial)", 20.0, 64.0, ApiModelTypes.Voltage.LV);
            turbine.setGenerator(true);
            turbine.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 100.0, 1.0));
            list.add(createTutorialSearchableRecipe(turbine, "gtceu", "steam_turbine", "Steam Turbine"));

            // 2. Boiler (Tutorial)
            ApiModelNode boiler = ApiModelNode.create("Boiler (Tutorial)", 20.0, 0.0, ApiModelTypes.Voltage.LV);
            boiler.setEnergyType(com.gtceu.calcboard.ApiModelTypes.Energy.HEAT_OR_SELF);
            boiler.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
            list.add(createTutorialSearchableRecipe(boiler, "gtceu", "boiler", "Boiler"));

            // 3. Steam Engine (Tutorial)
            ApiModelNode engine = ApiModelNode.create("Steam Engine (Tutorial)", 20.0, 32.0, ApiModelTypes.Voltage.LV);
            engine.setGenerator(true);
            engine.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 200.0, 1.0));
            list.add(createTutorialSearchableRecipe(engine, "gtceu", "steam_engine", "Steam Engine"));

            return list;
        }

        private static ApiModelRecipe.Searchable createTutorialSearchableRecipe(
                ApiModelNode template,
                String modId,
                String categoryId,
                String categoryName
        ) {
            List<ResourceLocation> outputIds = new ArrayList<>();
            List<String> outputNames = new ArrayList<>();
            List<ResourceLocation> inputIds = new ArrayList<>();
            List<String> inputNames = new ArrayList<>();
            StringBuilder outSb = new StringBuilder();
            StringBuilder inSb = new StringBuilder();

            for (ApiModelRecipe.Stack in : template.getInputs()) {
                if (in.getDisplayName() != null) {
                    inputNames.add(in.getDisplayName());
                    inSb.append(in.getDisplayName().toLowerCase(Locale.ROOT)).append(" ");
                }
                if (in.getId() != null) {
                    inputIds.add(in.getId());
                    inSb.append(in.getId().toString().toLowerCase(Locale.ROOT)).append(" ")
                            .append(in.getId().getPath().toLowerCase(Locale.ROOT)).append(" ");
                }
            }

            for (ApiModelRecipe.Stack out : template.getOutputs()) {
                if (out.getDisplayName() != null) {
                    outputNames.add(out.getDisplayName());
                    outSb.append(out.getDisplayName().toLowerCase(Locale.ROOT)).append(" ");
                }
                if (out.getId() != null) {
                    outputIds.add(out.getId());
                    outSb.append(out.getId().toString().toLowerCase(Locale.ROOT)).append(" ")
                            .append(out.getId().getPath().toLowerCase(Locale.ROOT)).append(" ");
                }
            }

            ResourceLocation[] inArr = inputIds.isEmpty() ? null : inputIds.toArray(new ResourceLocation[0]);
            ResourceLocation[] outArr = outputIds.isEmpty() ? null : outputIds.toArray(new ResourceLocation[0]);
            String[] inNamesArr = inputNames.isEmpty() ? null : inputNames.toArray(new String[0]);
            String[] outNamesArr = outputNames.isEmpty() ? null : outputNames.toArray(new String[0]);
            ResourceLocation recipeId = template.getRecipeCategoryId() != null ? template.getRecipeCategoryId() : template.getMachineIcon();

            return new ApiModelRecipe.Searchable(
                    template,
                    recipeId,
                    template.getName(),
                    modId.intern(),
                    categoryId.intern(),
                    categoryName.intern(),
                    inSb.toString().trim(),
                    outSb.toString().trim(),
                    inArr,
                    outArr,
                    inNamesArr,
                    outNamesArr,
                    true
            );
        }
    }

    /**
     * Standard specification predicate contract for searchable recipes.
     */
    public interface Spec {

        boolean isSatisfiedBy(ApiModelRecipe.Searchable recipe, ExecContext context);

        default int getCost() {
            return 50;
        }
    }

    /**
     * Composite specification representing logical AND with short-circuit evaluation.
     */
    public static final class And implements Spec {

        private final List<Spec> specifications;
        private final int totalCost;

        public And(Spec... specs) {
            this(Arrays.asList(specs));
        }

        public And(List<Spec> specifications) {
            this.specifications = new ArrayList<>(specifications);
            int cost = 0;
            for (Spec spec : this.specifications) {
                cost += spec.getCost();
            }
            this.totalCost = cost;
        }

        @Override
        public boolean isSatisfiedBy(ApiModelRecipe.Searchable recipe, ExecContext context) {
            for (Spec spec : specifications) {
                if (!spec.isSatisfiedBy(recipe, context)) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int getCost() {
            return totalCost;
        }

        public List<Spec> getSpecifications() {
            return specifications;
        }
    }

    /**
     * Composite specification representing logical OR with short-circuit evaluation.
     */
    public static final class Or implements Spec {

        private final List<Spec> specifications;
        private final int totalCost;

        public Or(Spec... specs) {
            this(Arrays.asList(specs));
        }

        public Or(List<Spec> specifications) {
            this.specifications = new ArrayList<>(specifications);
            int cost = 0;
            for (Spec spec : this.specifications) {
                cost += spec.getCost();
            }
            this.totalCost = cost;
        }

        @Override
        public boolean isSatisfiedBy(ApiModelRecipe.Searchable recipe, ExecContext context) {
            for (Spec spec : specifications) {
                if (spec.isSatisfiedBy(recipe, context)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public int getCost() {
            return totalCost;
        }

        public List<Spec> getSpecifications() {
            return specifications;
        }
    }

    /**
     * Composite specification representing logical NOT inversion.
     */
    public static final class Not implements Spec {

        private final Spec target;

        public Not(Spec target) {
            this.target = Objects.requireNonNull(target);
        }

        @Override
        public boolean isSatisfiedBy(ApiModelRecipe.Searchable recipe, ExecContext context) {
            return !target.isSatisfiedBy(recipe, context);
        }

        @Override
        public int getCost() {
            return target.getCost();
        }

        public Spec getTarget() {
            return target;
        }
    }

    /**
     * Filter specification enforcing user category exclusions.
     */
    public static final class CategoryBlacklist implements Spec {

        @Override
        public boolean isSatisfiedBy(ApiModelRecipe.Searchable recipe, ExecContext context) {
            if (recipe == null || context == null || context.filterConfig() == null) {
                return true;
            }
            return !context.filterConfig().isCategoryExcluded(recipe.categoryId());
        }

        @Override
        public int getCost() {
            return 10;
        }
    }

    /**
     * Filter specification restricting candidates to bookmarked favorites.
     */
    public static final class FavoriteOnly implements Spec {

        @Override
        public boolean isSatisfiedBy(ApiModelRecipe.Searchable recipe, ExecContext context) {
            if (recipe == null || context == null) return false;
            if (!context.showFavoritesOnly()) return true;
            if (recipe.recipeId() == null) return false;
            return context.favoriteRecipeIds().contains(recipe.recipeId());
        }

        @Override
        public int getCost() {
            return 10;
        }
    }

    /**
     * Filter specification delegating search matching to the parsed query AST.
     */
    public static final class QuerySpec implements Spec {

        private final ParsedQuery parsedQuery;

        public QuerySpec(ParsedQuery parsedQuery) {
            this.parsedQuery = Objects.requireNonNull(parsedQuery);
        }

        @Override
        public boolean isSatisfiedBy(ApiModelRecipe.Searchable recipe, ExecContext context) {
            if (parsedQuery.isEmpty()) return true;
            return ClientSearch.matches(recipe, parsedQuery);
        }

        @Override
        public int getCost() {
            return 100;
        }
    }

    /**
     * Filter specification checking whether unsupported recipes are permitted.
     */
    public static final class Supported implements Spec {

        @Override
        public boolean isSatisfiedBy(ApiModelRecipe.Searchable recipe, ExecContext context) {
            if (recipe == null) return false;
            if (context == null || context.filterConfig() == null) return recipe.isSupported();
            if (context.filterConfig().isIncludeUnsupported()) return true;
            return recipe.isSupported();
        }

        @Override
        public int getCost() {
            return 10;
        }
    }

    /**
     * Constructs an optimized, cost-sorted composite specification tree for recipe filtering.
     */
    public static final class SpecBuilder {

        private final List<Spec> specifications = new ArrayList<>();

        public SpecBuilder withDefaultFilters(ParsedQuery parsedQuery, ExecContext context) {
            if (context != null) {
                if (context.filterConfig() != null && !context.filterConfig().getExcludedCategories().isEmpty()) {
                    this.specifications.add(new CategoryBlacklist());
                }
                if (context.filterConfig() != null && !context.filterConfig().isIncludeUnsupported()) {
                    this.specifications.add(new Supported());
                }
                if (context.showFavoritesOnly()) {
                    this.specifications.add(new FavoriteOnly());
                }
            }
            if (parsedQuery != null && !parsedQuery.isEmpty()) {
                this.specifications.add(new QuerySpec(parsedQuery));
            }
            return this;
        }

        public Spec build() {
            if (specifications.isEmpty()) {
                return (recipe, context) -> true;
            }
            if (specifications.size() == 1) {
                return specifications.get(0);
            }

            List<Spec> sorted = new ArrayList<>(specifications);
            sorted.sort(Comparator.comparingInt(Spec::getCost));
            return new And(sorted);
        }

        public static Spec buildDefault(ParsedQuery parsedQuery, ExecContext context) {
            return new SpecBuilder()
                    .withDefaultFilters(parsedQuery, context)
                    .build();
        }
    }

    /**
     * Immutable execution context encapsulating state and filter parameters for recipe search.
     */
    public record ExecContext(
            ContextualWireTarget contextualWireTarget,
            boolean showFavoritesOnly,
            Set<ResourceLocation> favoriteRecipeIds,
            ClientSearchFilter.Config filterConfig,
            boolean isTutorialActive
    ) {
        public ExecContext {
            if (favoriteRecipeIds == null) {
                favoriteRecipeIds = Collections.emptySet();
            }
        }
    }
}
