package com.gtceu.calcboard;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.registries.ForgeRegistries;
import com.gtceu.calcboard.CoreUtil.Reflect;
import java.lang.reflect.*;

public final class CoreCatalog {
    private CoreCatalog() {}

    /** Client-side recipes and language, kept behind an interface so the core has no client code. */
    public interface LevelRecipes {

        boolean isRecipeBakingComplete();

        void collectClientRecipes(Consumer<ItemStack> collector);

        ItemStack getRecipeResultItem(Recipe<?> recipe);

        String getSelectedLanguage();

        default net.minecraft.core.RegistryAccess getRegistryAccess() { return null; }
    }

    public static final class NativeSearch {

        private NativeSearch() {}

        public static CoreModelRecipe.Searchable createRecipe(
                CoreModelNode templateNode,
                ResourceLocation itemId,
                String categoryId,
                String categoryName,
                Supplier<CoreModelNode> nodeSupplier
        ) {
            String displayName = templateNode.name;

            List<String> inputNames = new ArrayList<>();
            List<ResourceLocation> inputIds = new ArrayList<>();
            populateStackMetadata(templateNode.inputs, inputNames, inputIds);

            List<String> outputNames = new ArrayList<>();
            List<ResourceLocation> outputIds = new ArrayList<>();
            populateStackMetadata(templateNode.outputs, outputNames, outputIds);
            outputIds.add(itemId);
            outputNames.add(displayName.toLowerCase(Locale.ROOT));

            StringBuilder ws = new StringBuilder();
            if (templateNode.getMachineIcon() != null) appendId(ws, templateNode.getMachineIcon());
            for (ResourceLocation id : templateNode.getAvailableWorkstations()) {
                if (id != null) appendId(ws, id);
            }

            return new CoreModelRecipe.Searchable(
                    nodeSupplier,
                    ResourceLocation.tryParse("gtcalcboard:native/" + itemId.getNamespace() + "/" + itemId.getPath()),
                    displayName,
                    itemId.getNamespace().intern(),
                    categoryId.intern(),
                    categoryName.intern(),
                    buildSearchIndex(inputNames, inputIds, displayName, templateNode),
                    buildSearchIndex(outputNames, outputIds, displayName, templateNode),
                    inputIds.toArray(new ResourceLocation[0]),
                    outputIds.toArray(new ResourceLocation[0]),
                    inputNames.toArray(new String[0]),
                    outputNames.toArray(new String[0]),
                    true,
                    ws.toString().trim()
            );
        }

        private static void appendId(StringBuilder sb, ResourceLocation id) {
            sb.append(id.toString().toLowerCase(Locale.ROOT)).append(' ').append(id.getPath().toLowerCase(Locale.ROOT)).append(' ');
        }

        private static void populateStackMetadata(List<CoreModelRecipe.Stack> stacks, List<String> names, List<ResourceLocation> ids) {
            for (CoreModelRecipe.Stack stack : stacks) {
                if (stack == null) continue;
                if (stack.id != null) ids.add(stack.id);
                if (stack.getDisplayName() != null && !stack.getDisplayName().isEmpty()) {
                    names.add(stack.getDisplayName().toLowerCase(Locale.ROOT));
                }
                if (stack.isStressUnit()) names.addAll(List.of("su", "stress", "units", "kinetic"));
            }
        }

        private static String buildSearchIndex(List<String> names, List<ResourceLocation> ids, String displayName, CoreModelNode node) {
            StringBuilder sb = new StringBuilder();
            for (String name : names) sb.append(name).append(' ');
            for (ResourceLocation id : ids) appendId(sb, id);
            sb.append(displayName.toLowerCase(Locale.ROOT)).append(' ');
            if (node.isGenerator()) sb.append("generator generator_node ");
            if (node.getEnergyType() != null) sb.append(node.getEnergyType().name().toLowerCase(Locale.ROOT)).append(' ');
            return sb.toString().trim();
        }
    }

    /** Base voltage tier and base EU/t output of the large turbines, by controller or recipe type id. */
    public static final class Turbines {

        private static final Map<ResourceLocation, CoreModelTypes.Voltage> TURBINE_BASE_TIERS = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, Double> TURBINE_BASE_PRODUCTIONS = new ConcurrentHashMap<>();

        /** Known turbine ids, used when nothing was registered for an id. */
        private static final Map<ResourceLocation, CoreModelTypes.Voltage> KNOWN_TIERS = new HashMap<>();

        static {
            known(CoreModelTypes.Voltage.EV, "gtceu:large_gas_turbine", "gtceu:gas_large_turbine", "gtceu:gas_turbine", "gtceu:gas_turbine_fuels");
            known(CoreModelTypes.Voltage.IV, "gtceu:large_plasma_turbine", "gtceu:plasma_large_turbine", "gtceu:supreme_plasma_turbine",
                    "start_core:supreme_plasma_turbine", "gtceu:nyinsane_plasma_turbine", "start_core:nyinsane_plasma_turbine",
                    "gtceu:plasma_turbine", "gtceu:plasma_generator", "gtceu:plasma_generator_fuels");
            known(CoreModelTypes.Voltage.HV, "gtceu:large_steam_turbine", "gtceu:steam_large_turbine", "gtceu:steam_turbine",
                    "gtceu:steam_turbine_fuels", "gtceu:steam_turbine_superheated");
        }

        private static void known(CoreModelTypes.Voltage tier, String... ids) {
            for (String id : ids) KNOWN_TIERS.put(ResourceLocation.tryParse(id), tier);
        }

        private Turbines() {}

        public static CoreModelTypes.Voltage classifyTurbineId(ResourceLocation id) { return KNOWN_TIERS.get(id); }

        public static void registerTurbineTierAndProduction(ResourceLocation id, CoreModelTypes.Voltage baseTier, double baseProduction) {
            if (baseTier != null) TURBINE_BASE_TIERS.put(id, baseTier);
            if (baseProduction > 0) TURBINE_BASE_PRODUCTIONS.put(id, baseProduction);
        }

        public static void clear() {
            TURBINE_BASE_TIERS.clear();
            TURBINE_BASE_PRODUCTIONS.clear();
        }

        public static void registerBaselineTurbines() {
            turbine("gtceu:large_steam_turbine", "gtceu:steam_turbine", CoreModelTypes.Voltage.HV, 1024.0);
            turbine("gtceu:steam_large_turbine", "gtceu:steam_turbine_fuels", CoreModelTypes.Voltage.HV, 1024.0);
            turbine(null, "gtceu:steam_turbine_superheated", CoreModelTypes.Voltage.HV, 1024.0);
            turbine("gtceu:large_gas_turbine", "gtceu:gas_turbine", CoreModelTypes.Voltage.EV, 4096.0);
            turbine("gtceu:gas_large_turbine", "gtceu:gas_turbine_fuels", CoreModelTypes.Voltage.EV, 4096.0);
            turbine("gtceu:large_plasma_turbine", "gtceu:plasma_turbine", CoreModelTypes.Voltage.IV, 16384.0);
            turbine("gtceu:plasma_large_turbine", "gtceu:plasma_generator", CoreModelTypes.Voltage.IV, 16384.0);
            turbine(null, "gtceu:plasma_generator_fuels", CoreModelTypes.Voltage.IV, 16384.0);
            turbine("gtceu:supreme_plasma_turbine", null, CoreModelTypes.Voltage.IV, 98304.0);
            turbine("start_core:supreme_plasma_turbine", null, CoreModelTypes.Voltage.IV, 98304.0);
            turbine("gtceu:nyinsane_plasma_turbine", null, CoreModelTypes.Voltage.IV, 196608.0);
            turbine("start_core:nyinsane_plasma_turbine", null, CoreModelTypes.Voltage.IV, 196608.0);
        }

        private static void turbine(String controller, String category, CoreModelTypes.Voltage tier, double production) {
            CoreCatalogMultiblocks.registerTurbine(controller != null ? ResourceLocation.tryParse(controller) : null,
                    category != null ? ResourceLocation.tryParse(category) : null, tier, production);
        }

        /** large_X_turbine and X_large_turbine name the same machine in different packs. */
        public static ResourceLocation getTurbineAlias(ResourceLocation id) {
            String path = id.getPath();
            if (path.startsWith("large_") && path.endsWith("_turbine")) {
                String middle = path.substring("large_".length(), path.length() - "_turbine".length());
                return ResourceLocation.tryParse(id.getNamespace() + ":" + middle + "_large_turbine");
            }
            if (path.endsWith("_large_turbine")) {
                String prefix = path.substring(0, path.length() - "_large_turbine".length());
                return ResourceLocation.tryParse(id.getNamespace() + ":large_" + prefix + "_turbine");
            }
            return null;
        }

        /** Looks up the id, then its alias. */
        private static <T> T lookup(Map<ResourceLocation, T> map, ResourceLocation id) {
            T value = map.get(id);
            if (value == null) {
                ResourceLocation alias = getTurbineAlias(id);
                if (alias != null) value = map.get(alias);
            }
            return value;
        }

        public static CoreModelTypes.Voltage getTurbineBaseTier(ResourceLocation id) {
            if (id == null) return null;
            CoreModelTypes.Voltage tier = lookup(TURBINE_BASE_TIERS, id);
            return tier != null ? tier : classifyTurbineId(id);
        }

        /** Falls back to twice the base tier's voltage. */
        public static Double getTurbineBaseProduction(ResourceLocation id) {
            if (id == null) return null;
            Double prod = lookup(TURBINE_BASE_PRODUCTIONS, id);
            if (prod != null) return prod;
            CoreModelTypes.Voltage tier = getTurbineBaseTier(id);
            return tier != null ? (double) (tier.voltage * 2L) : null;
        }

        /** Tries the machine, the recipe type, then each workstation; HV if none is known. */
        private static <T> T firstKnown(CoreModelNode node, Function<ResourceLocation, T> get) {
            List<ResourceLocation> ids = new ArrayList<>();
            ids.add(node.getMachineIcon());
            ids.add(node.getRecipeCategoryId());
            ids.addAll(node.getAvailableWorkstations());
            for (ResourceLocation id : ids) {
                T value = get.apply(id);
                if (value != null) return value;
            }
            return null;
        }

        public static CoreModelTypes.Voltage getTurbineBaseTier(CoreModelNode node) {
            CoreModelTypes.Voltage tier = firstKnown(node, Turbines::getTurbineBaseTier);
            return tier != null ? tier : CoreModelTypes.Voltage.HV;
        }

        public static double getTurbineBaseProduction(CoreModelNode node) {
            Double prod = firstKnown(node, id -> {
                Double p = getTurbineBaseProduction(id);
                return p != null && p > 0 ? p : null;
            });
            return prod != null ? prod : (double) (getTurbineBaseTier(node).voltage * 2L);
        }

        public static boolean requiresMinimumBaseTier(ResourceLocation turbineId) {
            CoreModelTypes.Voltage baseTier = getTurbineBaseTier(turbineId);
            return baseTier != null && baseTier.ordinal() >= CoreModelTypes.Voltage.IV.ordinal();
        }
    }

    /** A machine's hardware setup (tier, overclock, parallel, addons...), copied onto other recipes. */
    public static class Template {
        public final String displayName;
        private final ResourceLocation machineId;
        private final CoreModelTypes.Voltage voltageTier;
        private final CoreModelTypes.Overclock overclockMode;
        private final int parallelLimit;
        private final CoreModelTypes.SteamMode steamMode;
        private final boolean isMultiblock;
        private final CoreModelProps.Store properties = new CoreModelProps.Store();
        private final List<CoreCatalogAddon> addons = new ArrayList<>();

        /** templateId is no longer used; kept so callers need not change. */
        public Template(String templateId, String displayName, ResourceLocation machineId,
                        CoreModelTypes.Voltage voltageTier, CoreModelTypes.Overclock overclockMode, int parallelLimit,
                        CoreModelTypes.SteamMode steamMode, boolean isMultiblock) {
            this.displayName = displayName;
            this.machineId = machineId;
            this.voltageTier = voltageTier != null ? voltageTier : CoreModelTypes.Voltage.LV;
            this.overclockMode = overclockMode != null ? overclockMode : CoreModelTypes.Overclock.STANDARD;
            this.parallelLimit = Math.max(1, parallelLimit);
            this.steamMode = steamMode != null ? steamMode : CoreModelTypes.SteamMode.NONE;
            this.isMultiblock = isMultiblock;
        }

        public static Template fromNode(CoreModelNode node) {
            Template template = new Template(null, node.getMachineDisplayName(), node.getMachineIcon(), node.getTargetTier(),
                    node.getOverclockMode(), node.getParallel(), node.getSteamMode(), node.isMultiblock());
            template.properties.copyFrom(node.properties);
            template.addons.addAll(node.getAddons());
            return template;
        }

        public CoreModelNode applyToRecipe(CoreModelNode recipeTemplateNode, double posX, double posY) {
            CoreModelNode node = recipeTemplateNode.copy();
            node.id = UUID.randomUUID().toString();
            node.posX = posX;
            node.posY = posY;
            if (machineId != null) node.setMachineIcon(machineId);
            node.setTargetTier(voltageTier);
            node.setOverclockMode(overclockMode);
            node.setParallel(parallelLimit);
            node.setSteamMode(steamMode);
            node.setMultiblock(isMultiblock);
            node.properties.copyFrom(properties);
            node.getAddons().clear();
            node.getAddons().addAll(addons);
            return node;
        }

        public String getHardwareSummary() {
            List<String> parts = new ArrayList<>();
            parts.add(voltageTier.name());
            if (parallelLimit > 1) parts.add(parallelLimit + "x Parallel");
            if (overclockMode != CoreModelTypes.Overclock.STANDARD) parts.add(overclockMode.name());
            if (isMultiblock) parts.add("Multiblock");
            if (steamMode != CoreModelTypes.SteamMode.NONE) parts.add(steamMode.name());
            for (CoreCatalogAddon addon : addons) {
                if (addon.category == CoreCatalogAddon.Category.COIL) parts.add(addon.getName());
            }
            return String.join(" / ", parts);
        }
    }

        public static class Crawler {

        public static volatile CoreCatalog.LevelRecipes levelRecipeProvider = new CoreCatalog.LevelRecipes() {
            @Override
            public boolean isRecipeBakingComplete() { return true; }

            @Override
            public void collectClientRecipes(Consumer<ItemStack> collector) {
            }

            @Override
            public ItemStack getRecipeResultItem(Recipe<?> recipe) {
                return recipe != null ? recipe.getResultItem(RegistryAccess.EMPTY) : ItemStack.EMPTY;
            }

            @Override
            public String getSelectedLanguage() { return "en_us"; }
        };

        private static final Set<String> ADDON_NAMESPACES = Set.of("gtceu", "start_core", "gtceu_start", "thermal", "thermal_expansion",
                "thermal_foundation", "thermal_innovation", "thermal_extra", "cofh_core", "systeams", "kubejs");
        private static final List<String> ADDON_KEYWORDS = List.of("rotor", "augment", "hatch", "coil", "kit", "component", "reflector");
        private static final Set<String> STACK_FIELDS = Set.of("content", "stack", "itemStack", "ingredient", "inner", "outputs");
        private static final Set<String> STACK_METHODS = Set.of("getContent", "getItems", "getMatchingStacks", "getInner", "getItemStack",
                "getOutputs", "getOutputsList", "getResults", "getResultItem", "item");

        public static void setLevelRecipeProvider(CoreCatalog.LevelRecipes provider) { if (provider != null) levelRecipeProvider = provider; }

        public static List<CoreCatalogAddon> getBuiltinTraits() {
            List<CoreCatalogAddon> list = new ArrayList<>();
            for (CoreMods.Adapter adapter : CoreMods.getAllLoadedAdapters()) {
                adapter.discoverAddons(list, Collections.emptyList());
            }
            CoreModelTypes.Events.AddonRegister event = new CoreModelTypes.Events.AddonRegister();
            MinecraftForge.EVENT_BUS.post(event);
            for (CoreCatalogAddon custom : event.getRegisteredAddons()) {
                if (custom != null) list.add(custom);
            }
            return list;
        }

        public static boolean isRecipeBakingComplete() { return levelRecipeProvider.isRecipeBakingComplete(); }

        /** Recipe outputs from the recipe viewers, GregTech and the client recipe book that could be machine addons, without repeats. */
        public static List<ItemStack> collectAllActiveItemStacks() {
            List<ItemStack> stacks = new ArrayList<>();
            Set<String> seenItemKeys = new HashSet<>();
            Consumer<ItemStack> collector = is -> {
                if (is == null || is.isEmpty()) return;
                ResourceLocation key = ForgeRegistries.ITEMS.getKey(is.getItem());
                if (key == null) return;
                String path = key.getPath().toLowerCase(Locale.ROOT);
                if (!ADDON_NAMESPACES.contains(key.getNamespace().toLowerCase(Locale.ROOT)) && ADDON_KEYWORDS.stream().noneMatch(path::contains)) return;
                if (seenItemKeys.add(key + (is.hasTag() ? "@" + is.getTag() : ""))) stacks.add(is);
            };
            CoreMods.ViewerBridges.getActiveBridges().forEach(b -> b.discoverRecipeOutputs(collector));
            scanGTOutputs(collector);
            levelRecipeProvider.collectClientRecipes(collector);
            return stacks;
        }

        private static void scanGTOutputs(Consumer<ItemStack> collector) {
            if (!CoreUtil.ModCompat.isGTLoaded()
                    || !(Reflect.getStatic(Reflect.cls("com.gregtechceu.gtceu.api.registry.GTRegistries"), "RECIPE_TYPES") instanceof Iterable<?> recipeTypes)) return;
            List<ItemStack> outputs = new ArrayList<>();
            for (Object rt : recipeTypes) {
                if (!(Reflect.call(rt, "getRecipes") instanceof Collection<?> col)) continue;
                for (Object r : col) {
                    outputs.clear();
                    extractRecipeOutputs(r, outputs);
                    outputs.forEach(collector);
                }
            }
        }

        public static void extractRecipeOutputs(Object recipe, List<ItemStack> outputStacks) {
            if (recipe == null) return;
            for (CoreMods.ViewerBridge bridge : CoreMods.ViewerBridges.getActiveBridges()) {
                if (bridge.extractRecipeOutputs(recipe, outputStacks)) return;
            }
            if (recipe.getClass().getName().contains("GTRecipe")) {
                Object outs = Reflect.get(recipe, "outputs");
                extractItemStacks(outs != null ? outs : Reflect.call(recipe, "outputs"), outputStacks);
            } else if (recipe instanceof Recipe<?> r) {
                ItemStack res = levelRecipeProvider.getRecipeResultItem(r);
                if (res == null || res.isEmpty()) res = r.getResultItem(RegistryAccess.EMPTY);
                if (res != null && !res.isEmpty()) outputStacks.add(res);
            } else {
                extractItemStacks(Reflect.call(recipe, "getOutputs"), outputStacks);
                if (Reflect.call(recipe, "getResultItem") instanceof ItemStack is && !is.isEmpty()) outputStacks.add(is);
            }
        }

        public static List<CoreCatalogAddon> crawlFastRegistries() {
            long startNanos = System.nanoTime();
            List<CoreCatalogAddon> rawList = new ArrayList<>();
            List<ItemStack> activeStacks = collectAllActiveItemStacks();
            for (CoreMods.Adapter adapter : CoreMods.getAllLoadedAdapters()) {
                adapter.discoverAddons(rawList, activeStacks);
            }
            List<CoreCatalogAddon> result = deduplicateAddons(rawList);
            CalcBoard.LOGGER.info("[GTCalcBoard] [Crawler] Fast Track: Loaded {} registry addons (raw: {}, active stacks: {}) in {}ms.",
                    result.size(), rawList.size(), activeStacks.size(), (System.nanoTime() - startNanos) / 1_000_000L);
            return result;
        }

        /** Items with these tags are hidden from recipe viewers or turned off by the pack. Built on first use. */
        private static final class HiddenTags {
            static final List<TagKey<Item>> TAGS = java.util.stream.Stream.of(
                    "c:hidden_from_recipe_viewers", "forge:hidden_from_recipe_viewers", "c:hidden_from_recipe_viewer",
                    "forge:hidden_from_recipe_viewer", "emi:hidden_from_recipe_viewers", "emi:hidden_from_recipe_viewer",
                    "jei:hidden_from_recipe_viewers", "c:disabled", "forge:disabled", "c:disabled_items", "forge:disabled_items"
            ).map(id -> TagKey.create(Registries.ITEM, ResourceLocation.tryParse(id))).toList();
        }

        /** activeRecipeItems is not used. */
        public static boolean isItemDisabledOrHidden(Item item, Set<Item> activeRecipeItems) {
            if (item == null || item == Items.AIR) return true;
            return ForgeRegistries.ITEMS.getHolder(item).map(h -> HiddenTags.TAGS.stream().anyMatch(h::containsTag)).orElse(false);
        }

        public static List<CoreCatalogAddon> crawlExhaustiveRecipesParallel(DoubleConsumer progressCallback) {
            long startNanos = System.nanoTime();
            List<CoreCatalogAddon> extraAddons = Collections.synchronizedList(new ArrayList<>());
            try {
                if (progressCallback != null) progressCallback.accept(0.1);
                List<ItemStack> activeStacks = collectAllActiveItemStacks();
                if (progressCallback != null) progressCallback.accept(0.5);
                for (CoreMods.Adapter adapter : CoreMods.getAllLoadedAdapters()) {
                    adapter.discoverAddons(extraAddons, activeStacks);
                }
            } finally {
                if (progressCallback != null) progressCallback.accept(1.0);
            }
            List<CoreCatalogAddon> result = deduplicateAddons(extraAddons);
            CalcBoard.LOGGER.info("[GTCalcBoard] [Crawler] Exhaustive Track: Completed scan in {}ms, total {} addons (raw: {}).",
                    (System.nanoTime() - startNanos) / 1_000_000L, result.size(), extraAddons.size());
            return result;
        }

        /** Keeps the first addon for each id. */
        public static List<CoreCatalogAddon> deduplicateAddons(List<CoreCatalogAddon> sourceList) {
            Map<String, CoreCatalogAddon> unique = new LinkedHashMap<>();
            for (CoreCatalogAddon a : sourceList) {
                if (a != null && a.id != null) unique.putIfAbsent(a.id, a);
            }
            return new ArrayList<>(unique.values());
        }

        /** Digs item stacks out of whatever a mod's recipe holds: stacks, ingredients, maps, lists, arrays and wrapper objects. */
        public static void extractItemStacks(Object obj, List<ItemStack> outputStacks) {
            if (obj == null) return;
            if (obj instanceof ItemStack is) {
                if (!is.isEmpty()) outputStacks.add(is);
                return;
            }
            if (obj instanceof Ingredient ing) {
                for (ItemStack is : ing.getItems()) {
                    if (is != null && !is.isEmpty()) outputStacks.add(is);
                }
                return;
            }
            for (CoreMods.ViewerBridge bridge : CoreMods.ViewerBridges.getActiveBridges()) {
                if (bridge.extractRecipeOutputs(obj, outputStacks)) return;
            }
            if (obj instanceof Map<?, ?> map) {
                for (Object val : map.values()) extractItemStacks(val, outputStacks);
            } else if (obj instanceof Iterable<?> iter) {
                for (Object item : iter) extractItemStacks(item, outputStacks);
            } else if (obj instanceof Object[] arr) {
                for (Object item : arr) extractItemStacks(item, outputStacks);
            } else {
                String clName = obj.getClass().getName();
                if (clName.contains("SizedIngredient")) {
                    extractUnlessSelf(obj, Reflect.call(obj, "getInner"), outputStacks);
                    extractUnlessSelf(obj, Reflect.call(obj, "getItems"), outputStacks);
                } else if (clName.contains("Content")) {
                    extractUnlessSelf(obj, Reflect.call(obj, "getContent"), outputStacks);
                } else {
                    for (Field f : obj.getClass().getFields()) {
                        if (STACK_FIELDS.contains(f.getName())) extractUnlessSelf(obj, Reflect.get(obj, f.getName()), outputStacks);
                    }
                    for (Method m : obj.getClass().getMethods()) {
                        if (m.getParameterCount() == 0 && STACK_METHODS.contains(m.getName())) extractUnlessSelf(obj, Reflect.call(obj, m.getName()), outputStacks);
                    }
                }
            }
        }

        private static void extractUnlessSelf(Object obj, Object value, List<ItemStack> outputStacks) {
            if (value != obj) extractItemStacks(value, outputStacks);
        }
    }
}
