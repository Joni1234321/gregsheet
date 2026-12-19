package com.gtceu.calcboard;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

public class CoreCatalogCrawler {

    /** GTRegistries.RECIPE_TYPES, found by reflection because GregTech is optional. */
    private static final Field RECIPE_TYPES_FIELD;

    static {
        Field rtField = null;
        try {
            rtField = Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries", false, CoreCatalogCrawler.class.getClassLoader())
                    .getField("RECIPE_TYPES");
        } catch (ReflectiveOperationException | LinkageError ignored) {}
        RECIPE_TYPES_FIELD = rtField;
    }

    private static volatile CoreCatalog.LevelRecipes levelRecipeProvider = new CoreCatalog.LevelRecipes() {
        @Override
        public boolean isRecipeBakingComplete() {
            return true;
        }

        @Override
        public void collectClientRecipes(Consumer<ItemStack> collector) {
        }

        @Override
        public ItemStack getRecipeResultItem(Recipe<?> recipe) {
            return recipe != null ? recipe.getResultItem(RegistryAccess.EMPTY) : ItemStack.EMPTY;
        }

        @Override
        public String getSelectedLanguage() {
            return "en_us";
        }
    };

    private static final Set<String> ADDON_NAMESPACES = Set.of("gtceu", "start_core", "gtceu_start", "thermal", "thermal_expansion",
            "thermal_foundation", "thermal_innovation", "thermal_extra", "cofh_core", "systeams", "kubejs");
    private static final List<String> ADDON_KEYWORDS = List.of("rotor", "augment", "hatch", "coil", "kit", "component", "reflector");
    private static final Set<String> STACK_FIELDS = Set.of("content", "stack", "itemStack", "ingredient", "inner", "outputs");
    private static final Set<String> STACK_METHODS = Set.of("getContent", "getItems", "getMatchingStacks", "getInner", "getItemStack",
            "getOutputs", "getOutputsList", "getResults", "getResultItem", "item");

    public static void setLevelRecipeProvider(CoreCatalog.LevelRecipes provider) {
        if (provider != null) levelRecipeProvider = provider;
    }

    public static CoreCatalog.LevelRecipes getLevelRecipeProvider() {
        return levelRecipeProvider;
    }

    public static List<CoreCatalogAddon> getBuiltinTraits() {
        List<CoreCatalogAddon> list = new ArrayList<>();
        for (CoreMods.Adapter adapter : CoreMods.getAllLoadedAdapters()) {
            adapter.discoverAddons(list, Collections.emptyList());
        }
        CoreModelEvents.AddonRegister event = new CoreModelEvents.AddonRegister();
        MinecraftForge.EVENT_BUS.post(event);
        for (CoreCatalogAddon custom : event.getRegisteredAddons()) {
            if (custom != null) list.add(custom);
        }
        return list;
    }

    public static boolean isRecipeBakingComplete() {
        return levelRecipeProvider.isRecipeBakingComplete();
    }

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
        if (!CoreUtil.ModCompat.isGTLoaded() || RECIPE_TYPES_FIELD == null) return;
        try {
            if (!(RECIPE_TYPES_FIELD.get(null) instanceof Iterable<?> recipeTypes)) return;
            List<ItemStack> outputs = new ArrayList<>();
            for (Object rt : recipeTypes) {
                if (rt == null) continue;
                callThen(rt, "getRecipes", recipes -> {
                    if (!(recipes instanceof Collection<?> col)) return;
                    for (Object r : col) {
                        outputs.clear();
                        extractRecipeOutputs(r, outputs);
                        outputs.forEach(collector);
                    }
                });
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {}
    }

    /** Calls a public no-argument method and hands a non-null result on. Reflection and missing-class errors are ignored. */
    private static void callThen(Object obj, String methodName, Consumer<Object> use) {
        try {
            Method m = obj.getClass().getMethod(methodName);
            m.setAccessible(true);
            Object res = m.invoke(obj);
            if (res != null) use.accept(res);
        } catch (ReflectiveOperationException | LinkageError ignored) {}
    }

    public static void extractRecipeOutputs(Object recipe, List<ItemStack> outputStacks) {
        if (recipe == null) return;
        for (CoreMods.ViewerBridge bridge : CoreMods.ViewerBridges.getActiveBridges()) {
            if (bridge.extractRecipeOutputs(recipe, outputStacks)) return;
        }
        if (recipe.getClass().getName().contains("GTRecipe")) {
            try {
                Field outputsField = recipe.getClass().getField("outputs");
                outputsField.setAccessible(true);
                Object outs = outputsField.get(recipe);
                if (outs != null) {
                    extractItemStacks(outs, outputStacks);
                    return;
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            callThen(recipe, "outputs", outs -> extractItemStacks(outs, outputStacks));
        } else if (recipe instanceof Recipe<?> r) {
            ItemStack res = levelRecipeProvider.getRecipeResultItem(r);
            if (res == null || res.isEmpty()) res = r.getResultItem(RegistryAccess.EMPTY);
            if (res != null && !res.isEmpty()) outputStacks.add(res);
        } else {
            callThen(recipe, "getOutputs", outs -> extractItemStacks(outs, outputStacks));
            callThen(recipe, "getResultItem", res -> {
                if (res instanceof ItemStack is && !is.isEmpty()) outputStacks.add(is);
            });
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
            if (a != null && a.getId() != null) unique.putIfAbsent(a.getId(), a);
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
                invokeAndExtract(obj, "getInner", outputStacks);
                invokeAndExtract(obj, "getItems", outputStacks);
            } else if (clName.contains("Content")) {
                invokeAndExtract(obj, "getContent", outputStacks);
            } else {
                for (Field f : obj.getClass().getFields()) {
                    if (!STACK_FIELDS.contains(f.getName())) continue;
                    try {
                        extractUnlessSelf(obj, f.get(obj), outputStacks);
                    } catch (ReflectiveOperationException ignored) {}
                }
                for (Method m : obj.getClass().getMethods()) {
                    if (m.getParameterCount() != 0 || !STACK_METHODS.contains(m.getName())) continue;
                    try {
                        extractUnlessSelf(obj, m.invoke(obj), outputStacks);
                    } catch (ReflectiveOperationException ignored) {}
                }
            }
        }
    }

    private static void invokeAndExtract(Object obj, String methodName, List<ItemStack> outputStacks) {
        try {
            extractUnlessSelf(obj, obj.getClass().getMethod(methodName).invoke(obj), outputStacks);
        } catch (ReflectiveOperationException ignored) {}
    }

    private static void extractUnlessSelf(Object obj, Object value, List<ItemStack> outputStacks) {
        if (value != obj) extractItemStacks(value, outputStacks);
    }
}
