package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

public final class CompatGregtechRecipes {
    private CompatGregtechRecipes() {}

    /**
     * Handles GTCEu recipe reflection and detail extraction (EUt, duration, voltage tier, ebf temp, steam boilers).
     * Delegated to Ingredients and Details.
     */
    public static class Handler {

        private static final String GT_RECIPE_CLASS_NAME = "com.gregtechceu.gtceu.api.recipe.GTRecipe";
        private static final String[] RECIPE_BACKING_FIELDS = {
                "recipe", "gtRecipe", "backingRecipe", "backing", "originalRecipe", "delegate", "value"
        };
        private static final String[] DURATION_METHOD_NAMES = {"getDuration", "duration", "getDurationTicks"};
        private static final String[] EUt_METHOD_NAMES = {"getInputEUt", "getOutputEUt", "inputEUt", "outputEUt"};

        private static final ClassValue<Boolean> GT_SHAPE_CACHE = new ClassValue<>() {
            @Override
            protected Boolean computeValue(Class<?> type) {
                return computeGTRecipeShape(type);
            }
        };

        private static final ClassValue<List<Field>> BACKING_FIELDS_CACHE = new ClassValue<>() {
            @Override
            protected List<Field> computeValue(Class<?> type) {
                List<Field> fields = new ArrayList<>();
                for (String fieldName : RECIPE_BACKING_FIELDS) {
                    Class<?> cur = type;
                    while (cur != null && cur != Object.class) {
                        try {
                            Field field = cur.getDeclaredField(fieldName);
                            if (!Modifier.isStatic(field.getModifiers())) {
                                field.setAccessible(true);
                                fields.add(field);
                            }
                        } catch (NoSuchFieldException ignored) {
                        } catch (SecurityException ignored) {
                            break;
                        }
                        cur = cur.getSuperclass();
                    }
                }
                return fields;
            }
        };

        private static final ClassValue<Field> RECIPE_TYPE_FIELD_CACHE = new ClassValue<>() {
            @Override
            protected Field computeValue(Class<?> type) {
                try {
                    Field f = type.getField("recipeType");
                    f.setAccessible(true);
                    return f;
                } catch (ReflectiveOperationException ignored) {
                    return null;
                }
            }
        };

        private static final ClassValue<Field> INPUTS_FIELD_CACHE = new ClassValue<>() {
            @Override
            protected Field computeValue(Class<?> type) {
                try {
                    Field f = type.getField("inputs");
                    f.setAccessible(true);
                    return f;
                } catch (ReflectiveOperationException ignored) {
                    return null;
                }
            }
        };

        public static boolean isGTCategoryNamespace(String namespace) {
            if (namespace == null) return false;
            String ns = namespace.toLowerCase(Locale.ROOT);
            return ns.equals("gtceu") || ns.equals("start_core") || ns.equals("gtceu_start")
                    || ns.equals("start") || ns.equals("star_technology");
        }

        public static boolean isGTRecipe(Object backing) {
            return matchesGTRecipeShape(unwrapRecipe(backing));
        }

        public static ResourceLocation extractRecipeCategoryId(Object emiRecipeObj, Object backing) {
            if (CoreUtil.ModCompat.isEmiLoaded() && emiRecipeObj != null) {
                ResourceLocation emiCatId = EmiGTCEuHelper.getCategoryId(emiRecipeObj);
                if (emiCatId != null) return emiCatId;
            }
            Object unwrapped = unwrapRecipe(backing != null ? backing : emiRecipeObj);
            if (unwrapped == null) return null;
            Field recipeTypeField = RECIPE_TYPE_FIELD_CACHE.get(unwrapped.getClass());
            if (recipeTypeField == null) return null;
            try {
                Object rt = recipeTypeField.get(unwrapped);
                return rt != null ? CoreCatalogMultiblocks.extractRecipeTypeId(rt) : null;
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }

        public static boolean adaptRecipeDetails(Object emiRecipeObj, Object backing, CoreModelRecipe.Details details) {
            if (backing == null && emiRecipeObj == null) return false;

            if (backing != null) {
                backing = unwrapRecipe(backing);
            }

            ResourceLocation catId = null;
            if (CoreUtil.ModCompat.isEmiLoaded()) {
                catId = EmiGTCEuHelper.getCategoryId(emiRecipeObj);
            }

            ResourceLocation recipeTypeId = null;
            if (backing != null && isGTRecipe(backing)) {
                Field recipeTypeField = RECIPE_TYPE_FIELD_CACHE.get(backing.getClass());
                if (recipeTypeField != null) {
                    try {
                        Object rt = recipeTypeField.get(backing);
                        recipeTypeId = CoreCatalogMultiblocks.extractRecipeTypeId(rt);
                    } catch (ReflectiveOperationException ignored) {}
                }
            }

            boolean isGT = isGTRecipe(backing) || (catId != null && isGTCategoryNamespace(catId.getNamespace()));
            if (!isGT && backing == null) return false;

            boolean isGTBoiler = (catId != null && CompatGregtechPower.Boilers.isBoilerCategory(catId))
                    || (recipeTypeId != null && CompatGregtechPower.Boilers.isBoilerCategory(recipeTypeId))
                    || (CoreUtil.ModCompat.isEmiLoaded() && EmiGTCEuHelper.isBoiler(emiRecipeObj));

            if (isGTBoiler) {
                if (backing != null) {
                    extractGTRecipeDetails(backing, details);
                }
                details.energyType = CoreModelTypes.Energy.HEAT_OR_SELF;
                details.isGenerator = false;
                details.eut = 0.0;
                details.tier = CoreModelTypes.Voltage.ULV;

                boolean isLiquidFuel = isLiquidFuelGTRecipe(backing);
                if (!isLiquidFuel && CoreUtil.ModCompat.isEmiLoaded()) {
                    isLiquidFuel = EmiGTCEuHelper.isLiquidFuel(emiRecipeObj);
                }

                boolean isLargeBoiler = (catId != null && CompatGregtechPower.Boilers.isLargeBoilerCategory(catId))
                        || (recipeTypeId != null && CompatGregtechPower.Boilers.isLargeBoilerCategory(recipeTypeId))
                        || (CoreUtil.ModCompat.isEmiLoaded() && EmiGTCEuHelper.isLargeBoiler(emiRecipeObj));

                double baseSteamPerTick = isLargeBoiler ? 800.0 : (isLiquidFuel ? 15.0 : 6.0);
                double durationTicks = Math.max(1.0, details.durationTicks);
                double totalSteam = baseSteamPerTick * durationTicks;
                double totalWater = totalSteam / 160.0;

                details.overrideOutputs = true;
                details.customOutputs.clear();
                details.customOutputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", totalSteam));

                if (CoreUtil.ModCompat.isEmiLoaded()) {
                    EmiGTCEuHelper.enrichBucketOutputs(emiRecipeObj, details);
                }

                details.extraInputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", totalWater));
                return true;
            }

            if (backing != null) {
                extractGTRecipeDetails(backing, details);
                return true;
            }
            return false;
        }

        private static boolean isLiquidFuelGTRecipe(Object backing) {
            if (backing == null) return false;
            Field inputsField = INPUTS_FIELD_CACHE.get(backing.getClass());
            if (inputsField != null) {
                try {
                    Object inMap = inputsField.get(backing);
                    if (inMap instanceof Map<?, ?> map && hasFluidCapabilityKey(map)) {
                        return true;
                    }
                } catch (ReflectiveOperationException ignored) {}
            }
            List<CoreModelRecipe.Stack> inputs = extractGTRecipeContents(backing, "inputs");
            return inputs.stream().anyMatch(CoreModelRecipe.Stack::isFluid);
        }

        private static boolean hasFluidCapabilityKey(Map<?, ?> map) {
            for (Object key : map.keySet()) {
                if (key == null) continue;
                String kName = key.getClass().getSimpleName();
                if (kName.equals("FluidRecipeCapability") || key.toString().equalsIgnoreCase("fluid")) {
                    return true;
                }
            }
            return false;
        }

        public static void extractGTRecipeDetails(Object backing, CoreModelRecipe.Details details) {
            Details.extractGTRecipeDetails(backing, details);
        }

        public static double extractDuration(Object backing) {
            return Details.extractDuration(backing);
        }

        public static double extractOutputEUt(Object backing) {
            return Details.extractOutputEUt(backing);
        }

        public static double extractInputEUt(Object backing) {
            return Details.extractInputEUt(backing);
        }

        public static int extractRecipeTemperature(Object backing) {
            return Details.extractRecipeTemperature(backing);
        }

        public static CompoundTag extractRecipeDataTag(Object backing) {
            return Details.extractRecipeDataTag(backing);
        }

        public static List<CoreModelRecipe.Stack> extractGTRecipeContents(Object gtRecipe, String fieldName) {
            return Ingredients.extractGTRecipeContents(gtRecipe, fieldName);
        }

        public static List<CoreModelRecipe.Stack> extractTickIngredients(Object backing, String fieldName, double durationTicks) {
            return Ingredients.extractTickIngredients(backing, fieldName, durationTicks);
        }

        public static CoreModelRecipe.Stack findMatchingTickIngredient(List<CoreModelRecipe.Stack> tickIngredients, CoreModelRecipe.Stack target) {
            return Ingredients.findMatchingTickIngredient(tickIngredients, target);
        }

        public static Object unwrapRecipe(Object backing) {
            if (backing == null) return null;

            Object cur = backing;
            Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int i = 0; i < 8 && cur != null && visited.add(cur); i++) {
                if (matchesGTRecipeShape(cur)) return cur;

                Object next = readRecipeBackingField(cur);
                if (next == null || next == cur) break;
                cur = next;
            }

            return backing;
        }

        private static boolean matchesGTRecipeShape(Object candidate) {
            if (candidate == null) return false;
            return GT_SHAPE_CACHE.get(candidate.getClass());
        }

        private static boolean computeGTRecipeShape(Class<?> type) {
            Class<?> cur = type;
            while (cur != null && cur != Object.class) {
                if (GT_RECIPE_CLASS_NAME.equals(cur.getName())) return true;
                cur = cur.getSuperclass();
            }

            if (hasField(type, "recipeType")
                    && hasField(type, "duration")
                    && hasField(type, "inputs")
                    && hasField(type, "outputs")
                    && hasField(type, "tickInputs")
                    && hasField(type, "tickOutputs")) {
                return true;
            }

            return hasDurationSignal(type) && hasEUtSignal(type);
        }

        private static boolean hasDurationSignal(Class<?> type) {
            if (hasField(type, "duration") || hasField(type, "durationTicks")) return true;
            for (String mName : DURATION_METHOD_NAMES) {
                if (hasPublicMethod(type, mName)) return true;
            }
            return false;
        }

        private static boolean hasEUtSignal(Class<?> type) {
            for (String mName : EUt_METHOD_NAMES) {
                if (hasPublicMethod(type, mName)) return true;
            }
            return false;
        }

        private static boolean hasPublicMethod(Class<?> type, String methodName) {
            try {
                type.getMethod(methodName);
                return true;
            } catch (ReflectiveOperationException ignored) {
                return false;
            }
        }

        private static boolean hasField(Class<?> type, String fieldName) {
            Class<?> cur = type;
            while (cur != null && cur != Object.class) {
                try {
                    cur.getDeclaredField(fieldName);
                    return true;
                } catch (NoSuchFieldException ignored) {
                } catch (SecurityException ignored) {
                    break;
                }
                cur = cur.getSuperclass();
            }
            return false;
        }

        private static Object readRecipeBackingField(Object holder) {
            for (Field field : BACKING_FIELDS_CACHE.get(holder.getClass())) {
                try {
                    Object value = field.get(holder);
                    if (value != null && value != holder) return value;
                } catch (ReflectiveOperationException ignored) {}
            }
            return null;
        }

        private static class EmiGTCEuHelper {
            private static ResourceLocation getCategoryId(Object emiRecipeObj) {
                if (emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe recipe && recipe.getCategory() != null) {
                    return recipe.getCategory().getId();
                }
                return null;
            }

            private static boolean isBoiler(Object emiRecipeObj) {
                if (emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe er) {
                    if (er.getCategory() != null && CompatGregtechPower.Boilers.isBoilerCategory(er.getCategory().getId())) return true;
                    if (er.getId() != null && CompatGregtechPower.Boilers.isBoilerCategory(er.getId())) return true;
                }
                return false;
            }

            private static boolean isLargeBoiler(Object emiRecipeObj) {
                if (emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe er) {
                    if (er.getCategory() != null && CompatGregtechPower.Boilers.isLargeBoilerCategory(er.getCategory().getId())) return true;
                    if (er.getId() != null && CompatGregtechPower.Boilers.isLargeBoilerCategory(er.getId())) return true;
                }
                return false;
            }

            private static boolean isLiquidFuel(Object emiRecipeObj) {
                if (!(emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe emiRecipe) || emiRecipe.getInputs() == null) {
                    return false;
                }
                for (var in : emiRecipe.getInputs()) {
                    if (hasLiquidStack(in)) return true;
                }
                return false;
            }

            private static boolean hasLiquidStack(dev.emi.emi.api.stack.EmiIngredient in) {
                if (in == null || in.getEmiStacks() == null) return false;
                for (var st : in.getEmiStacks()) {
                    if (isLiquidEmiStack(st)) return true;
                }
                return false;
            }

            private static boolean isLiquidEmiStack(dev.emi.emi.api.stack.EmiStack st) {
                if (st == null) return false;
                Object key = st.getKey();
                if (key instanceof net.minecraft.world.level.material.Fluid || (key != null && key.getClass().getSimpleName().endsWith("Fluid"))) {
                    return true;
                }
                ResourceLocation sId = st.getId();
                if (sId != null && net.minecraftforge.registries.ForgeRegistries.FLUIDS.containsKey(sId)) {
                    return true;
                }
                return st.getItemStack() != null
                        && st.getItemStack().getItem() instanceof net.minecraft.world.item.BucketItem bi
                        && bi.getFluid() != net.minecraft.world.level.material.Fluids.EMPTY;
            }

            private static void enrichBucketOutputs(Object emiRecipeObj, CoreModelRecipe.Details details) {
                if (!(emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe emiRecipe) || emiRecipe.getInputs() == null) {
                    return;
                }
                if (hasBucketInput(emiRecipe.getInputs())) {
                    details.customOutputs.add(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:bucket"), "Bucket", 1.0));
                }
            }

            private static boolean hasBucketInput(List<dev.emi.emi.api.stack.EmiIngredient> inputs) {
                for (var in : inputs) {
                    if (in != null && in.getEmiStacks() != null && hasBucketStack(in.getEmiStacks())) {
                        return true;
                    }
                }
                return false;
            }

            private static boolean hasBucketStack(List<dev.emi.emi.api.stack.EmiStack> stacks) {
                for (var st : stacks) {
                    if (st != null && st.getId() != null) {
                        String itemPath = st.getId().getPath();
                        if (itemPath.equals("lava_bucket") || itemPath.endsWith("_bucket")) {
                            return true;
                        }
                    }
                }
                return false;
            }
        }
    }

    /**
     * Parses and extracts ingredient stacks and contents from GTCEu recipes.
     */
    public static final class Ingredients {

        private Ingredients() {}

        private record ContentAccessors(
                Method innerMethod,
                Field innerField,
                Method chanceMethod,
                Field chanceField,
                Method boostMethod,
                Field boostField
        ) {}

        private static final String[] INNER_METHOD_NAMES = {
                "content", "getContent", "getInner", "getStack", "getItems", "getItemStack", "getFluid", "getIngredient", "inner"
        };
        private static final String[] INNER_FIELD_NAMES = {
                "content", "inner", "stack", "itemStack", "ingredient", "fluid"
        };
        private static final String[] CHANCE_METHOD_NAMES = {"chance", "getChance"};
        private static final String[] CHANCE_FIELD_NAMES = {"chance"};
        private static final String[] BOOST_METHOD_NAMES = {"tierChanceBoost", "getTierChanceBoost", "tierBoost"};
        private static final String[] BOOST_FIELD_NAMES = {"tierChanceBoost"};

        private static final ClassValue<ContentAccessors> ACCESSOR_CACHE = new ClassValue<>() {
            @Override
            protected ContentAccessors computeValue(Class<?> type) {
                Method innerM = findFirstMethod(type, INNER_METHOD_NAMES);
                Field innerF = (innerM == null) ? findFirstField(type, INNER_FIELD_NAMES) : null;
                Method chanceM = findFirstMethod(type, CHANCE_METHOD_NAMES);
                Field chanceF = findFirstField(type, CHANCE_FIELD_NAMES);
                Method boostM = findFirstMethod(type, BOOST_METHOD_NAMES);
                Field boostF = findFirstField(type, BOOST_FIELD_NAMES);
                return new ContentAccessors(innerM, innerF, chanceM, chanceF, boostM, boostF);
            }
        };

        private static final ClassValue<Function<Object, Object>> DATA_SUB_OBJECT_EXTRACTOR_CACHE = new ClassValue<>() {
            @Override
            protected Function<Object, Object> computeValue(Class<?> type) {
                for (String mName : new String[]{"data", "getData", "getRecipeData"}) {
                    try {
                        Method m = type.getMethod(mName);
                        m.setAccessible(true);
                        return obj -> {
                            try {
                                return m.invoke(obj);
                            } catch (ReflectiveOperationException e) {
                                return null;
                            }
                        };
                    } catch (ReflectiveOperationException ignored) {}
                }
                for (String fName : new String[]{"data", "recipeData", "mRecipeData"}) {
                    Field f = findFirstField(type, new String[]{fName});
                    if (f != null) {
                        return obj -> {
                            try {
                                return f.get(obj);
                            } catch (ReflectiveOperationException e) {
                                return null;
                            }
                        };
                    }
                }
                return obj -> null;
            }
        };

        private static final String[] FIELD_NAMES_TO_CACHE = {"inputs", "outputs", "tickInputs", "tickOutputs"};

        private static final ClassValue<Map<String, Function<Object, Object>>> MAP_ACCESSORS_CACHE = new ClassValue<>() {
            @Override
            protected Map<String, Function<Object, Object>> computeValue(Class<?> type) {
                Map<String, Function<Object, Object>> map = new HashMap<>();
                for (String fieldName : FIELD_NAMES_TO_CACHE) {
                    Function<Object, Object> fn = computeMapExtractor(type, fieldName);
                    if (fn != null) {
                        map.put(fieldName, fn);
                    }
                }
                return map;
            }
        };

        private static Function<Object, Object> computeMapExtractor(Class<?> type, String fieldName) {
            String capitalized = Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
            String[] methodCandidates = {fieldName, "get" + capitalized, "get" + capitalized + "Contents", fieldName + "Contents"};

            for (String mName : methodCandidates) {
                try {
                    Method m = type.getMethod(mName);
                    m.setAccessible(true);
                    return obj -> {
                        try {
                            return m.invoke(obj);
                        } catch (ReflectiveOperationException e) {
                            return null;
                        }
                    };
                } catch (ReflectiveOperationException ignored) {}
            }

            Field f = findFirstField(type, new String[]{fieldName});
            if (f != null) {
                return obj -> {
                    try {
                        return f.get(obj);
                    } catch (ReflectiveOperationException e) {
                        return null;
                    }
                };
            }
            return null;
        }

        private static final ClassValue<Method> INNER_AMOUNT_METHOD_CACHE = new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> type) {
                try {
                    Method m = type.getMethod("getAmount");
                    m.setAccessible(true);
                    return m;
                } catch (ReflectiveOperationException ignored) {
                    return null;
                }
            }
        };

        private static final ClassValue<Method> INNER_STACKS_METHOD_CACHE = new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> type) {
                try {
                    Method m = type.getMethod("getStacks");
                    m.setAccessible(true);
                    return m;
                } catch (ReflectiveOperationException ignored) {
                    return null;
                }
            }
        };

        private record DescriptorAccessors(Method getFluidMethod, Method getAmountMethod, Method getDisplayNameMethod) {}

        private static final ClassValue<DescriptorAccessors> DESCRIPTOR_ACCESSORS_CACHE = new ClassValue<>() {
            @Override
            protected DescriptorAccessors computeValue(Class<?> type) {
                Method fluidM = findFirstMethod(type, new String[]{"getFluid"});
                Method amountM = findFirstMethod(type, new String[]{"getAmount"});
                Method displayM = findFirstMethod(type, new String[]{"getDisplayName"});
                return new DescriptorAccessors(fluidM, amountM, displayM);
            }
        };

        private static Method findFirstMethod(Class<?> type, String[] names) {
            for (String name : names) {
                try {
                    Method m = type.getMethod(name);
                    m.setAccessible(true);
                    return m;
                } catch (ReflectiveOperationException ignored) {}
            }
            return null;
        }

        private static Field findFirstField(Class<?> type, String[] names) {
            Class<?> cur = type;
            while (cur != null && cur != Object.class) {
                for (String name : names) {
                    try {
                        Field f = cur.getDeclaredField(name);
                        f.setAccessible(true);
                        return f;
                    } catch (ReflectiveOperationException ignored) {}
                }
                cur = cur.getSuperclass();
            }
            return null;
        }

        public static List<CoreModelRecipe.Stack> extractGTRecipeContents(Object gtRecipe, String fieldName) {
            List<CoreModelRecipe.Stack> result = new ArrayList<>();
            if (gtRecipe == null) return result;

            Object unwrapped = Handler.unwrapRecipe(gtRecipe);
            if (unwrapped == null) unwrapped = gtRecipe;

            Object mapObj = findContentMap(unwrapped, fieldName);
            if (mapObj instanceof Map<?, ?> map) {
                boolean isInput = fieldName != null && fieldName.toLowerCase(Locale.ROOT).contains("input");
                for (Object contentList : map.values()) {
                    if (contentList instanceof List<?> list) {
                        parseAndCollectGTContents(list, isInput, result);
                    }
                }
            }
            return result;
        }

        private static Object findContentMap(Object unwrapped, String fieldName) {
            Object mapObj = findMapOnObject(unwrapped, fieldName);
            if (mapObj != null) return mapObj;

            Object dataObj = findDataSubObject(unwrapped);
            if (dataObj != null) {
                return findMapOnObject(dataObj, fieldName);
            }
            return null;
        }

        private static Object findDataSubObject(Object target) {
            if (target == null) return null;
            Object res = DATA_SUB_OBJECT_EXTRACTOR_CACHE.get(target.getClass()).apply(target);
            return (res != null && res != target) ? res : null;
        }

        private static Object findMapOnObject(Object target, String fieldName) {
            if (target == null || fieldName == null) return null;
            Function<Object, Object> extractor = MAP_ACCESSORS_CACHE.get(target.getClass()).get(fieldName);
            if (extractor == null) return null;
            Object res = extractor.apply(target);
            return (res instanceof Map<?, ?>) ? res : null;
        }

        public static void parseAndCollectGTContents(List<?> list, boolean isInput, List<CoreModelRecipe.Stack> result) {
            if (list == null) return;
            for (Object contentObj : list) {
                CoreModelRecipe.Stack is = parseGTContent(contentObj);
                if (is == null || is.getId() == null) continue;
                if (isInput && CoreUtil.RecipeConversion.isIgnoredInput(is.getId(), is.getChance())) continue;
                if (!isInput && CoreUtil.RecipeConversion.isDummyConditionMarker(is.getId())) continue;
                result.add(is);
            }
        }

        public static List<CoreModelRecipe.Stack> extractTickIngredients(Object backing, String fieldName, double durationTicks) {
            List<CoreModelRecipe.Stack> result = new ArrayList<>();
            if (backing == null) return result;
            Object unwrapped = Handler.unwrapRecipe(backing);
            List<CoreModelRecipe.Stack> raw = extractGTRecipeContents(unwrapped, fieldName);
            if (raw == null || raw.isEmpty()) return result;
            double multiplier = Math.max(1.0, durationTicks);
            for (CoreModelRecipe.Stack stack : raw) {
                if (stack == null) continue;
                result.add(stack.withAmount(stack.getAmount() * multiplier));
            }
            return result;
        }

        public static CoreModelRecipe.Stack findMatchingTickIngredient(List<CoreModelRecipe.Stack> tickIngredients, CoreModelRecipe.Stack target) {
            if (tickIngredients == null || target == null || target.getId() == null) return null;
            for (CoreModelRecipe.Stack tick : tickIngredients) {
                if (tick != null && target.getId().equals(tick.getId()) && target.isFluid() == tick.isFluid()) {
                    return tick;
                }
            }
            return null;
        }

        public static CoreModelRecipe.Stack parseGTContent(Object contentObj) {
            if (contentObj == null) return null;
            try {
                ContentAccessors accessors = ACCESSOR_CACHE.get(contentObj.getClass());
                Object inner = resolveInner(contentObj, accessors);
                double chance = resolveChance(contentObj, accessors);
                double tierChanceBoost = resolveTierChanceBoost(contentObj, accessors);

                CoreModelRecipe.Stack is = convertToIngredientStack(inner, chance);
                if (is != null && Math.abs(tierChanceBoost) > 0.00001) {
                    is.setTierChanceBoost(tierChanceBoost);
                }
                return is;
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }

        private static Object resolveInner(Object contentObj, ContentAccessors accessors) throws ReflectiveOperationException {
            if (accessors.innerMethod() != null) {
                Object res = accessors.innerMethod().invoke(contentObj);
                if (res != null && res != contentObj) return res;
            }
            if (accessors.innerField() != null) {
                Object res = accessors.innerField().get(contentObj);
                if (res != null && res != contentObj) return res;
            }
            return contentObj;
        }

        private static double resolveChance(Object contentObj, ContentAccessors accessors) {
            double chance = 1.0;
            try {
                if (accessors.chanceField() != null) {
                    Object val = accessors.chanceField().get(contentObj);
                    if (val instanceof Number n) chance = n.doubleValue();
                } else if (accessors.chanceMethod() != null) {
                    Object val = accessors.chanceMethod().invoke(contentObj);
                    if (val instanceof Number n) chance = n.doubleValue();
                }
            } catch (ReflectiveOperationException ignored) {}

            if (chance > 1.0) {
                chance = chance / 10000.0;
            }
            return Math.max(0.0, Math.min(1.0, chance));
        }

        private static double resolveTierChanceBoost(Object contentObj, ContentAccessors accessors) {
            double boost = 0.0;
            try {
                if (accessors.boostField() != null) {
                    Object val = accessors.boostField().get(contentObj);
                    if (val instanceof Number n) boost = n.doubleValue();
                } else if (accessors.boostMethod() != null) {
                    Object val = accessors.boostMethod().invoke(contentObj);
                    if (val instanceof Number n) boost = n.doubleValue();
                }
            } catch (ReflectiveOperationException ignored) {}

            if (Math.abs(boost) > 1.0) {
                boost = boost / 10000.0;
            }
            return boost;
        }

        private static CoreModelRecipe.Stack convertToIngredientStack(Object inner, double chance) {
            if (inner instanceof ItemStack stack) {
                if (stack.isEmpty()) return null;
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
                return CoreModelRecipe.Stack.item(id, stack.getHoverName().getString(), stack.getCount(), (float) chance);
            }
            if (inner instanceof FluidStack fStack) {
                if (fStack.isEmpty()) return null;
                ResourceLocation id = ForgeRegistries.FLUIDS.getKey(fStack.getFluid());
                return CoreModelRecipe.Stack.fluid(id, fStack.getDisplayName().getString(), fStack.getAmount(), (float) chance);
            }
            if (inner instanceof net.minecraft.world.item.crafting.Ingredient ing) {
                return convertCraftingIngredient(inner, ing, chance);
            }
            if (inner != null && inner.getClass().getName().contains("FluidIngredient")) {
                return convertFluidIngredient(inner, chance);
            }
            if (inner instanceof CoreModelRecipe.Stack existing) {
                CoreModelRecipe.Stack copied = existing.copy();
                copied.setChance((float) chance);
                return copied;
            }
            return null;
        }

        private static CoreModelRecipe.Stack convertCraftingIngredient(Object inner, net.minecraft.world.item.crafting.Ingredient ing, double chance) {
            ItemStack[] items = ing.getItems();
            if (items == null || items.length == 0 || items[0].isEmpty()) return null;

            ItemStack first = items[0];
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(first.getItem());
            long amount = 1;
            Method getAmountMethod = INNER_AMOUNT_METHOD_CACHE.get(inner.getClass());
            if (getAmountMethod != null) {
                try {
                    amount = ((Number) getAmountMethod.invoke(inner)).longValue();
                } catch (ReflectiveOperationException ignored) {}
            }

            CoreModelRecipe.Stack is = CoreModelRecipe.Stack.item(id, first.getHoverName().getString(), amount, (float) chance);
            for (int i = 1; i < items.length; i++) {
                ItemStack alt = items[i];
                if (alt != null && !alt.isEmpty()) {
                    ResourceLocation altId = ForgeRegistries.ITEMS.getKey(alt.getItem());
                    if (altId != null && !is.getAlternatives().contains(altId)) {
                        is.getAlternatives().add(altId);
                    }
                }
            }
            return is;
        }

        private static CoreModelRecipe.Stack convertFluidIngredient(Object inner, double chance) {
            Method getStacksMethod = INNER_STACKS_METHOD_CACHE.get(inner.getClass());
            if (getStacksMethod != null) {
                try {
                    Object res = getStacksMethod.invoke(inner);
                    if (res instanceof FluidStack[] fArray && fArray.length > 0) {
                        return convertFluidStackArray(fArray, chance);
                    }
                    if (res instanceof Object[] ldArray && ldArray.length > 0) {
                        return convertFluidDescriptorArray(ldArray, chance);
                    }
                } catch (ReflectiveOperationException ignored) {}
            }
            return null;
        }

        private static CoreModelRecipe.Stack convertFluidStackArray(FluidStack[] fArray, double chance) {
            FluidStack first = fArray[0];
            ResourceLocation id = ForgeRegistries.FLUIDS.getKey(first.getFluid());
            String name = "";
            try {
                name = first.getDisplayName().getString();
            } catch (Throwable ignored) {}
            if ((name == null || name.isEmpty()) && id != null) {
                name = formatFallbackName(id);
            }
            CoreModelRecipe.Stack is = CoreModelRecipe.Stack.fluid(id, name, first.getAmount(), (float) chance);
            for (int i = 1; i < fArray.length; i++) {
                FluidStack alt = fArray[i];
                if (alt != null && !alt.isEmpty()) {
                    ResourceLocation altId = ForgeRegistries.FLUIDS.getKey(alt.getFluid());
                    if (altId != null && !is.getAlternatives().contains(altId)) {
                        is.getAlternatives().add(altId);
                    }
                }
            }
            return is;
        }

        private static CoreModelRecipe.Stack convertFluidDescriptorArray(Object[] ldArray, double chance) {
            try {
                Object first = ldArray[0];
                DescriptorAccessors accessors = DESCRIPTOR_ACCESSORS_CACHE.get(first.getClass());
                if (accessors.getFluidMethod() == null) return null;

                Fluid fluid = (Fluid) accessors.getFluidMethod().invoke(first);
                ResourceLocation id = (fluid != null) ? ForgeRegistries.FLUIDS.getKey(fluid) : null;
                if (id == null) return null;

                long amount = 1;
                if (accessors.getAmountMethod() != null) {
                    try {
                        amount = ((Number) accessors.getAmountMethod().invoke(first)).longValue();
                    } catch (ReflectiveOperationException ignored) {}
                }

                String name = "";
                if (accessors.getDisplayNameMethod() != null) {
                    try {
                        name = ((Component) accessors.getDisplayNameMethod().invoke(first)).getString();
                    } catch (ReflectiveOperationException ignored) {}
                }
                if (name.isEmpty()) {
                    name = formatFallbackName(id);
                }

                CoreModelRecipe.Stack is = CoreModelRecipe.Stack.fluid(id, name, amount, (float) chance);
                for (int i = 1; i < ldArray.length; i++) {
                    Object alt = ldArray[i];
                    if (alt == null) continue;
                    try {
                        Fluid altFluid = (Fluid) accessors.getFluidMethod().invoke(alt);
                        ResourceLocation altId = (altFluid != null) ? ForgeRegistries.FLUIDS.getKey(altFluid) : null;
                        if (altId != null && !is.getAlternatives().contains(altId)) {
                            is.getAlternatives().add(altId);
                        }
                    } catch (ReflectiveOperationException ignored) {}
                }
                return is;
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }

        public static String formatFallbackName(ResourceLocation id) {
            if (id == null) return "";
            String path = id.getPath();
            StringBuilder sb = new StringBuilder();
            for (String part : path.split("_")) {
                if (part.isEmpty()) continue;
                if (sb.length() > 0) sb.append(' ');
                sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
            return sb.length() > 0 ? sb.toString() : path;
        }
    }

    /**
     * Decomposes multi-step progressive (layered) recipes into sequential compound clusters.
     * Utilizes static reflection and multi-tier deterministic NBT deduction to extract individual
     * processing layers without merging composite steps into a single monolithic recipe card.
     */
    public static final class Layered {

        private static final Method HAS_LAYERED_STEPS;
        private static final Method GET_LAYERED_STEPS_RECIPE;
        private static final Method GET_LAYERED_STEPS_TAG;
        private static final Method CALCULATE_RECIPE_STEPS;
        private static final Method IS_LAYERED_TYPE;
        private static final Field RECIPE_FIELD_IN_EMI;

        private static final ClassValue<Method> DIRECT_STEPS_METHOD_CACHE = new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> type) {
                try {
                    Method m = type.getMethod("getLayeredSteps");
                    m.setAccessible(true);
                    return m;
                } catch (ReflectiveOperationException ignored) {
                    return null;
                }
            }
        };

        private static final ClassValue<Method> IS_LAYERED_METHOD_CACHE = new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> type) {
                try {
                    Method m = type.getMethod("isLayered");
                    m.setAccessible(true);
                    return m;
                } catch (ReflectiveOperationException ignored) {
                    return null;
                }
            }
        };

        private static final ClassValue<Field> RECIPE_TYPE_FIELD_CACHE = new ClassValue<>() {
            @Override
            protected Field computeValue(Class<?> type) {
                try {
                    Field f = type.getField("recipeType");
                    f.setAccessible(true);
                    return f;
                } catch (ReflectiveOperationException ignored) {
                    return null;
                }
            }
        };

        static {
            Method hasSteps = null;
            Method getStepsRecipe = null;
            Method getStepsTag = null;
            Method calcSteps = null;
            try {
                Class<?> helperClass = Class.forName("com.gregtechceu.gtceu.api.recipe.LayeredRecipeHelper");
                for (Method m : helperClass.getMethods()) {
                    if (m.getParameterCount() != 1) continue;
                    Class<?> pType = m.getParameterTypes()[0];
                    if ("hasLayeredSteps".equals(m.getName()) && !CompoundTag.class.isAssignableFrom(pType)) {
                        hasSteps = m;
                    } else if ("getLayeredSteps".equals(m.getName())) {
                        if (CompoundTag.class.isAssignableFrom(pType)) {
                            getStepsTag = m;
                        } else {
                            getStepsRecipe = m;
                        }
                    } else if ("calculateRecipeSteps".equals(m.getName())) {
                        calcSteps = m;
                    }
                }
            } catch (Throwable ignored) {}
            HAS_LAYERED_STEPS = hasSteps;
            GET_LAYERED_STEPS_RECIPE = getStepsRecipe;
            GET_LAYERED_STEPS_TAG = getStepsTag;
            CALCULATE_RECIPE_STEPS = calcSteps;

            Method isLayered = null;
            try {
                Class<?> typeClass = Class.forName("com.gregtechceu.gtceu.api.recipe.GTRecipeType");
                isLayered = typeClass.getMethod("isLayered");
            } catch (Throwable ignored) {}
            IS_LAYERED_TYPE = isLayered;

            Field emiRecipe = null;
            try {
                Class<?> emiClass = Class.forName("com.gregtechceu.gtceu.integration.emi.recipe.GTEmiRecipe");
                emiRecipe = emiClass.getDeclaredField("recipe");
                emiRecipe.setAccessible(true);
            } catch (Throwable ignored) {}
            RECIPE_FIELD_IN_EMI = emiRecipe;
        }

        private Layered() {}

        public static boolean isLayeredRecipe(Object backingRecipe) {
            return isLayeredRecipe(backingRecipe, null);
        }

        public static boolean isLayeredRecipe(Object backingRecipe, Object recipeObj) {
            Object candidate = resolveBackingRecipe(backingRecipe, recipeObj);
            if (candidate == null) return false;

            if (checkHasLayeredSteps(candidate)) return true;

            CompoundTag dataTag = Handler.extractRecipeDataTag(candidate);
            if (dataTag != null && (dataTag.contains("layered_steps") || dataTag.contains("layered_info") || dataTag.contains("is_layer"))) {
                return true;
            }

            return checkRecipeTypeIsLayered(candidate);
        }

        public static List<Object> extractLayeredSteps(Object backingRecipe) {
            return extractLayeredSteps(backingRecipe, null);
        }

        public static List<Object> extractLayeredSteps(Object backingRecipe, Object recipeObj) {
            Object candidate = resolveBackingRecipe(backingRecipe, recipeObj);
            if (candidate == null) return Collections.emptyList();

            List<Object> steps = invokeGetLayeredStepsRecipe(candidate);
            if (!steps.isEmpty()) return steps;

            CompoundTag dataTag = Handler.extractRecipeDataTag(candidate);
            if (dataTag != null) {
                steps = invokeGetLayeredStepsTag(dataTag);
                if (!steps.isEmpty()) return steps;

                if (dataTag.contains("layered_info")) {
                    steps = invokeCalculateRecipeSteps(candidate);
                    if (!steps.isEmpty()) return steps;
                }
            }

            return invokeDirectGetLayeredSteps(candidate);
        }

        public static CoreModelRecipe.CompoundBuilder.CompoundCluster buildCompoundCluster(
                Object backingRecipe,
                String machineName,
                ResourceLocation machineIcon,
                CoreModelTypes.Voltage tier,
                double startX,
                double startY
        ) {
            return buildCompoundCluster(backingRecipe, null, machineName, machineIcon, null, tier, startX, startY);
        }

        public static CoreModelRecipe.CompoundBuilder.CompoundCluster buildCompoundCluster(
                Object backingRecipe,
                Object recipeObj,
                String machineName,
                ResourceLocation machineIcon,
                CoreModelTypes.Voltage tier,
                double startX,
                double startY
        ) {
            return buildCompoundCluster(backingRecipe, recipeObj, machineName, machineIcon, null, tier, startX, startY);
        }

        public static CoreModelRecipe.CompoundBuilder.CompoundCluster buildCompoundCluster(
                Object backingRecipe,
                Object recipeObj,
                String machineName,
                ResourceLocation machineIcon,
                ResourceLocation preferredWorkstation,
                CoreModelTypes.Voltage tier,
                double startX,
                double startY
        ) {
            Object resolvedRecipe = resolveBackingRecipe(backingRecipe, recipeObj);
            if (resolvedRecipe == null || !isLayeredRecipe(resolvedRecipe, recipeObj)) return null;

            List<Object> stepRecipes = extractLayeredSteps(resolvedRecipe, recipeObj);
            if (stepRecipes.size() < 2) return null;

            CoreModelRecipe.Details parentDetails = new CoreModelRecipe.Details();
            Handler.extractGTRecipeDetails(resolvedRecipe, parentDetails);

            double totalDurationTicks = parentDetails.durationTicks;
            double baseEUt = parentDetails.eut;
            CoreModelTypes.Voltage effectiveTier = tier != null ? tier : parentDetails.tier;
            double fallbackDurationPerStep = totalDurationTicks > 0.0 ? totalDurationTicks / stepRecipes.size() : 20.0;

            List<CoreModelRecipe.CompoundBuilder.LayerSpec> layers = new ArrayList<>();
            List<Object> validSteps = new ArrayList<>();
            double accumulatedDuration = 0.0;
            int stepIndex = 1;

            for (Object stepObj : stepRecipes) {
                if (stepObj == null) continue;

                CoreModelRecipe.Details stepDetails = new CoreModelRecipe.Details();
                Handler.extractGTRecipeDetails(stepObj, stepDetails);

                double stepDuration = stepDetails.durationTicks > 0.0 ? stepDetails.durationTicks : fallbackDurationPerStep;
                double stepEUt = stepDetails.eut > 0.0 ? stepDetails.eut : baseEUt;
                accumulatedDuration += stepDuration;

                List<CoreModelRecipe.Stack> stepInputs = Handler.extractGTRecipeContents(stepObj, "inputs");
                List<CoreModelRecipe.Stack> stepOutputs = Handler.extractGTRecipeContents(stepObj, "outputs");

                String roman = CoreModelRecipe.CompoundBuilder.formatRoman(stepIndex);
                layers.add(new CoreModelRecipe.CompoundBuilder.LayerSpec("Layer " + roman, stepDuration, stepEUt, stepInputs, stepOutputs));
                validSteps.add(stepObj);
                stepIndex++;
            }

            if (layers.size() < 2) return null;

            double finalDuration = accumulatedDuration > 0.0 ? accumulatedDuration : totalDurationTicks;
            CoreModelRecipe.CompoundBuilder.CompoundCluster cluster = CoreModelRecipe.CompoundBuilder.build(
                    machineName, machineIcon, finalDuration, baseEUt, effectiveTier, layers, startX, startY
            );
            configureLayerNodes(cluster, validSteps, resolvedRecipe, recipeObj, machineIcon, preferredWorkstation);
            return cluster;
        }

        private static void configureLayerNodes(
                CoreModelRecipe.CompoundBuilder.CompoundCluster cluster,
                List<Object> stepRecipes,
                Object resolvedRecipe,
                Object recipeObj,
                ResourceLocation initialIcon,
                ResourceLocation preferredWorkstation
        ) {
            if (cluster == null || cluster.nodes().isEmpty()) return;

            ResourceLocation categoryId = Handler.extractRecipeCategoryId(recipeObj, resolvedRecipe);
            List<ResourceLocation> workstations = resolveLayeredWorkstations(categoryId, recipeObj, initialIcon);
            boolean multiblockOnly = isMultiblockOnly(categoryId, workstations);

            List<CoreModelNode> nodes = cluster.nodes();
            for (int i = 0; i < nodes.size(); i++) {
                Object stepObj = i < stepRecipes.size() ? stepRecipes.get(i) : resolvedRecipe;
                configureSingleLayerNode(nodes.get(i), stepObj, categoryId, workstations, multiblockOnly, preferredWorkstation);
            }
        }

        private static void configureSingleLayerNode(
                CoreModelNode node,
                Object stepObj,
                ResourceLocation categoryId,
                List<ResourceLocation> workstations,
                boolean multiblockOnly,
                ResourceLocation preferredWorkstation
        ) {
            if (categoryId != null) {
                node.setRecipeCategoryId(categoryId);
            }
            if (!workstations.isEmpty()) {
                node.setAvailableWorkstations(new ArrayList<>(workstations));
            }

            if (multiblockOnly) {
                node.setMultiblock(true);
                ResourceLocation targetWs = preferredWorkstation != null
                        ? preferredWorkstation
                        : CompatGregtechMachines.WorkstationSelector.getPreferredMultiblockWorkstation(node, node.getAvailableWorkstations());
                if (targetWs != null) {
                    node.setMachineIcon(targetWs);
                }
            }

            CompoundTag stepDataTag = Handler.extractRecipeDataTag(stepObj);
            CoreModelProps.Extractors.extractAll(stepObj, stepDataTag, categoryId, node.getProperties());
            autoProvisionLayerHardware(node, preferredWorkstation);
            refreshLayerBaseSpec(node);
        }

        private static void autoProvisionLayerHardware(CoreModelNode node, ResourceLocation preferredWorkstation) {
            int reqTemp = node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE);
            if (reqTemp <= 0) reqTemp = node.getRecipeTemperature();
            if (reqTemp > 0) {
                var coil = CompatGregtechHardware.Coils.getCoilForTemperature(reqTemp);
                if (coil != null) {
                    CompatGregtechHardware.Coils.installCoil(node, coil);
                }
            }

            int reqReflector = node.getProperties().get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
            if (reqReflector > 0) {
                CompatGregtechHardware.Reflectors.installReflector(node, reqReflector);
            }

            com.gtceu.calcboard.CompatGregtechMachines.Lifecycle.ensureDefaultMachineTraits(node, node.getMachineIcon());

            if (preferredWorkstation == null) {
                CoreModelPresets.getInstance().applyPresetIfPresent(node);
            }

            CoreModelTypes.Voltage currentTier = node.getTargetTier() != null ? node.getTargetTier() : node.getRecipeTier();
            if (currentTier != null) {
                node.setTargetTier(CompatGregtechMachines.Workstations.sanitizeTargetTier(node, currentTier));
            }
        }

        private static void refreshLayerBaseSpec(CoreModelNode node) {
            node.setBaseSpec(CoreModelRecipe.Spec.of(
                    node.getId(),
                    node.getRecipeCategoryId(),
                    node.getBaseDurationTicks(),
                    node.getBaseEUt(),
                    node.getInputs(),
                    node.getOutputs()
            ));
        }

        private static List<ResourceLocation> resolveLayeredWorkstations(
                ResourceLocation categoryId,
                Object recipeObj,
                ResourceLocation initialIcon
        ) {
            List<ResourceLocation> workstations = new ArrayList<>();
            CoreCatalogCapabilities.Capability cap = categoryId != null ? CoreCatalogCapabilities.getInstance().getCapability(categoryId) : null;
            if (cap != null && cap.availableWorkstations() != null) {
                for (ResourceLocation ws : cap.availableWorkstations()) {
                    addUniqueWorkstation(workstations, ws);
                }
            }

            CoreMods.ViewerBridge bridge = CoreMods.ViewerBridges.getActiveBridge();
            if (bridge != null && recipeObj != null) {
                for (ResourceLocation ws : bridge.findAllWorkstations(recipeObj)) {
                    addUniqueWorkstation(workstations, ws);
                }
            }

            if (categoryId != null) {
                for (ResourceLocation ws : CompatGregtechMachines.Workstations.deductMultiblocksFromGTRegistries(categoryId)) {
                    addUniqueWorkstation(workstations, ws);
                }
            }

            if (cap != null && cap.hasMultiblockOption() && !cap.hasSingleblockOption()) {
                workstations.removeIf(ws -> !CoreCatalogMultiblocks.isMultiblock(ws));
            }

            if (workstations.isEmpty() && initialIcon != null) {
                addUniqueWorkstation(workstations, initialIcon);
            }
            return workstations;
        }

        private static void addUniqueWorkstation(List<ResourceLocation> workstations, ResourceLocation ws) {
            if (ws == null || CoreUtil.RecipeConversion.isIgnoredWorkstation(ws)) return;
            if (!workstations.contains(ws)) {
                workstations.add(ws);
            }
        }

        private static boolean isMultiblockOnly(ResourceLocation categoryId, List<ResourceLocation> workstations) {
            if (categoryId != null) {
                CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(categoryId);
                if (cap != null && cap.hasMultiblockOption() && !cap.hasSingleblockOption()) {
                    return true;
                }
            }
            boolean hasMulti = false;
            boolean hasSingle = false;
            for (ResourceLocation ws : workstations) {
                if (CoreCatalogMultiblocks.isMultiblock(ws) || CoreModelNode.isMultiblockWorkstation(ws)) {
                    hasMulti = true;
                } else {
                    hasSingle = true;
                }
            }
            return hasMulti && !hasSingle;
        }

        private static Object resolveBackingRecipe(Object backingRecipe, Object recipeObj) {
            if (backingRecipe != null) {
                Object unwrapped = Handler.unwrapRecipe(backingRecipe);
                if (unwrapped != null) return unwrapped;
            }

            if (recipeObj != null && RECIPE_FIELD_IN_EMI != null) {
                try {
                    Object inner = RECIPE_FIELD_IN_EMI.get(recipeObj);
                    if (inner != null) {
                        return Handler.unwrapRecipe(inner);
                    }
                } catch (Throwable ignored) {}
            }

            return backingRecipe;
        }

        private static boolean checkHasLayeredSteps(Object recipe) {
            if (HAS_LAYERED_STEPS == null || recipe == null) return false;
            try {
                Object res = HAS_LAYERED_STEPS.invoke(null, recipe);
                return res instanceof Boolean b && b;
            } catch (Throwable ignored) {
                return false;
            }
        }

        private static boolean checkRecipeTypeIsLayered(Object recipe) {
            if (recipe == null) return false;
            Field typeField = RECIPE_TYPE_FIELD_CACHE.get(recipe.getClass());
            if (typeField == null) return false;
            try {
                Object recipeType = typeField.get(recipe);
                if (recipeType == null) return false;
                Method method = IS_LAYERED_TYPE != null ? IS_LAYERED_TYPE : IS_LAYERED_METHOD_CACHE.get(recipeType.getClass());
                if (method == null) return false;
                Object res = method.invoke(recipeType);
                return res instanceof Boolean b && b;
            } catch (Throwable ignored) {
                return false;
            }
        }

        @SuppressWarnings("unchecked")
        private static List<Object> invokeGetLayeredStepsRecipe(Object recipe) {
            if (GET_LAYERED_STEPS_RECIPE == null || recipe == null) return Collections.emptyList();
            try {
                Object res = GET_LAYERED_STEPS_RECIPE.invoke(null, recipe);
                if (res instanceof List<?> list && !list.isEmpty()) {
                    return (List<Object>) list;
                }
            } catch (Throwable ignored) {}
            return Collections.emptyList();
        }

        @SuppressWarnings("unchecked")
        private static List<Object> invokeGetLayeredStepsTag(CompoundTag tag) {
            if (GET_LAYERED_STEPS_TAG == null || tag == null) return Collections.emptyList();
            try {
                Object res = GET_LAYERED_STEPS_TAG.invoke(null, tag);
                if (res instanceof List<?> list && !list.isEmpty()) {
                    return (List<Object>) list;
                }
            } catch (Throwable ignored) {}
            return Collections.emptyList();
        }

        @SuppressWarnings("unchecked")
        private static List<Object> invokeCalculateRecipeSteps(Object recipe) {
            if (CALCULATE_RECIPE_STEPS == null || recipe == null) return Collections.emptyList();
            try {
                Object res = CALCULATE_RECIPE_STEPS.invoke(null, recipe);
                if (res instanceof List<?> list && !list.isEmpty()) {
                    return (List<Object>) list;
                }
            } catch (Throwable ignored) {}
            return Collections.emptyList();
        }

        @SuppressWarnings("unchecked")
        private static List<Object> invokeDirectGetLayeredSteps(Object recipe) {
            if (recipe == null) return Collections.emptyList();
            Method directMethod = DIRECT_STEPS_METHOD_CACHE.get(recipe.getClass());
            if (directMethod == null) return Collections.emptyList();
            try {
                Object res = directMethod.invoke(recipe);
                if (res instanceof List<?> list && !list.isEmpty()) {
                    return (List<Object>) list;
                }
            } catch (Throwable ignored) {}
            return Collections.emptyList();
        }
    }

    /**
     * Extracts GTCEu recipe runtime details including duration, EU/t, voltage tier, and temperature.
     */
    public static final class Details {

        private Details() {}

        private static final String[] DURATION_METHODS = {
                "getDuration", "duration", "getDurationTicks", "durationTicks", "getTime", "time", "getCookingTime", "cookingTime"
        };
        private static final String[] DURATION_FIELDS = {
                "duration", "durationTicks", "time", "cookingTime", "mDuration"
        };
        private static final String[] OUTPUT_EUT_METHODS = {"getOutputEUt", "outputEUt", "getEUtOutput"};
        private static final String[] INPUT_EUT_METHODS = {"getInputEUt", "inputEUt", "getEUtInput"};
        private static final String[] TEMP_METHODS = {"getTemperature", "getTemp", "getEbfTemp", "temperature", "temp"};
        private static final String[] TEMP_FIELDS = {"temperature", "temp", "ebfTemp", "blastFurnaceTemp"};
        private static final String[] DATA_METHODS = {"data", "getData"};
        private static final String[] ENERGY_METHODS = {"getEUt", "eut", "getAmount", "amount", "getContent", "content", "getValue", "value"};
        private static final String[] AMOUNT_METHODS = {"getContent", "content", "getAmount", "amount", "getValue", "value"};
        private static final String[] AMOUNT_FIELDS = {"content", "amount", "value"};

        private static final ClassValue<Method> DURATION_METHOD_CACHE = createMethodCache(DURATION_METHODS);
        private static final ClassValue<Field> DURATION_FIELD_CACHE = createFieldCache(DURATION_FIELDS);
        private static final ClassValue<Method> OUTPUT_EUT_CACHE = createMethodCache(OUTPUT_EUT_METHODS);
        private static final ClassValue<Method> INPUT_EUT_CACHE = createMethodCache(INPUT_EUT_METHODS);
        private static final ClassValue<Method> TEMP_METHOD_CACHE = createMethodCache(TEMP_METHODS);
        private static final ClassValue<Field> TEMP_FIELD_CACHE = createFieldCache(TEMP_FIELDS);
        private static final ClassValue<Method> DATA_METHOD_CACHE = createMethodCache(DATA_METHODS);
        private static final ClassValue<Field> DATA_FIELD_CACHE = createFieldCache(new String[]{"data"});
        private static final ClassValue<Method> ENERGY_METHOD_CACHE = createMethodCache(ENERGY_METHODS);
        private static final ClassValue<Method> AMOUNT_METHOD_CACHE = createMethodCache(AMOUNT_METHODS);
        private static final ClassValue<Field> AMOUNT_FIELD_CACHE = createFieldCache(AMOUNT_FIELDS);

        private static ClassValue<Method> createMethodCache(String[] names) {
            return new ClassValue<>() {
                @Override
                protected Method computeValue(Class<?> type) {
                    for (String name : names) {
                        try {
                            Method m = type.getMethod(name);
                            m.setAccessible(true);
                            return m;
                        } catch (ReflectiveOperationException ignored) {}
                    }
                    return null;
                }
            };
        }

        private static ClassValue<Field> createFieldCache(String[] names) {
            return new ClassValue<>() {
                @Override
                protected Field computeValue(Class<?> type) {
                    Class<?> cur = type;
                    while (cur != null && cur != Object.class) {
                        for (String name : names) {
                            try {
                                Field f = cur.getDeclaredField(name);
                                f.setAccessible(true);
                                return f;
                            } catch (ReflectiveOperationException ignored) {}
                        }
                        cur = cur.getSuperclass();
                    }
                    return null;
                }
            };
        }

        public static void extractGTRecipeDetails(Object backing, CoreModelRecipe.Details details) {
            if (backing == null || details == null) return;

            backing = Handler.unwrapRecipe(backing);

            double duration = extractDuration(backing);
            if (duration > 0.0) {
                details.durationTicks = duration;
            }

            double outputEUt = extractOutputEUt(backing);
            if (outputEUt > 0.0) {
                details.eut = outputEUt;
                details.tier = CoreModelTypes.Voltage.getTierForVoltage((long) outputEUt);
                details.energyType = CoreModelTypes.Energy.ELECTRIC_EU;
                details.isGenerator = true;
            } else {
                double inputEUt = extractInputEUt(backing);
                if (inputEUt > 0.0) {
                    details.eut = inputEUt;
                    details.tier = CoreModelTypes.Voltage.getTierForVoltage((long) inputEUt);
                    details.energyType = CoreModelTypes.Energy.ELECTRIC_EU;
                    details.isGenerator = false;
                }
            }

            int recipeTemp = extractRecipeTemperature(backing);
            if (recipeTemp > 0) {
                details.backingRecipeTemp = recipeTemp;
            }

            int circuit = extractCircuitNumber(backing);
            if (circuit >= 0) {
                details.circuitNumber = circuit;
            }
        }

        public static double extractDuration(Object backing) {
            if (backing == null) return 0.0;

            Method m = DURATION_METHOD_CACHE.get(backing.getClass());
            if (m != null) {
                try {
                    Object res = m.invoke(backing);
                    if (res instanceof Number num && num.doubleValue() > 0) {
                        return num.doubleValue();
                    }
                } catch (ReflectiveOperationException ignored) {}
            }

            Field f = DURATION_FIELD_CACHE.get(backing.getClass());
            if (f != null) {
                try {
                    Object res = f.get(backing);
                    if (res instanceof Number num && num.doubleValue() > 0) {
                        return num.doubleValue();
                    }
                } catch (ReflectiveOperationException ignored) {}
            }

            CompoundTag tag = extractRecipeDataTag(backing);
            if (tag != null) {
                if (tag.contains("duration")) return tag.getDouble("duration");
                if (tag.contains("duration_ticks")) return tag.getDouble("duration_ticks");
                if (tag.contains("time")) return tag.getDouble("time");
            }

            return 0.0;
        }

        public static double extractOutputEUt(Object backing) {
            if (backing == null) return 0.0;

            Method m = OUTPUT_EUT_CACHE.get(backing.getClass());
            if (m != null) {
                try {
                    Object res = m.invoke(backing);
                    double val = parseEnergyValue(res);
                    if (val > 0.0) return val;
                } catch (ReflectiveOperationException ignored) {}
            }

            double tickOutVal = inspectEnergyMap(backing, "tickOutputs", "tick_outputs", "outputs");
            if (tickOutVal > 0.0) return tickOutVal;

            CompoundTag tag = extractRecipeDataTag(backing);
            if (tag != null) {
                if (tag.contains("output_eut")) return tag.getDouble("output_eut");
                if (tag.contains("eut_output")) return tag.getDouble("eut_output");
            }

            return 0.0;
        }

        public static double extractInputEUt(Object backing) {
            if (backing == null) return 0.0;

            Method m = INPUT_EUT_CACHE.get(backing.getClass());
            if (m != null) {
                try {
                    Object res = m.invoke(backing);
                    double val = parseEnergyValue(res);
                    if (val > 0.0) return val;
                } catch (ReflectiveOperationException ignored) {}
            }

            double tickInVal = inspectEnergyMap(backing, "tickInputs", "tick_inputs", "inputs");
            if (tickInVal > 0.0) return tickInVal;

            CompoundTag tag = extractRecipeDataTag(backing);
            if (tag != null) {
                if (tag.contains("eut")) return tag.getDouble("eut");
                if (tag.contains("EUt")) return tag.getDouble("EUt");
                if (tag.contains("eu_per_tick")) return tag.getDouble("eu_per_tick");
                if (tag.contains("input_eut")) return tag.getDouble("input_eut");
                if (tag.contains("voltage")) return tag.getDouble("voltage");
            }

            return 0.0;
        }

        public static double parseEnergyValue(Object energyObj) {
            if (energyObj == null) return 0.0;
            if (energyObj instanceof Number num) return Math.max(0.0, num.doubleValue());

            double voltageAmperage = tryParseVoltageAmperage(energyObj);
            if (voltageAmperage > 0.0) return voltageAmperage;

            Method m = ENERGY_METHOD_CACHE.get(energyObj.getClass());
            if (m != null) {
                try {
                    Object res = m.invoke(energyObj);
                    if (res instanceof Number num && num.doubleValue() > 0) {
                        return num.doubleValue();
                    }
                } catch (ReflectiveOperationException ignored) {}
            }

            return 0.0;
        }

        private record VoltageAmperageMethods(Method voltageMethod, Method amperageMethod) {}

        private static final ClassValue<VoltageAmperageMethods> VOLTAGE_AMPERAGE_METHODS_CACHE = new ClassValue<>() {
            @Override
            protected VoltageAmperageMethods computeValue(Class<?> type) {
                try {
                    Method v = type.getMethod("voltage");
                    Method a = type.getMethod("amperage");
                    v.setAccessible(true);
                    a.setAccessible(true);
                    return new VoltageAmperageMethods(v, a);
                } catch (ReflectiveOperationException ignored) {}

                try {
                    Method v = type.getMethod("getVoltage");
                    Method a = type.getMethod("getAmperage");
                    v.setAccessible(true);
                    a.setAccessible(true);
                    return new VoltageAmperageMethods(v, a);
                } catch (ReflectiveOperationException ignored) {}

                return new VoltageAmperageMethods(null, null);
            }
        };

        private static double tryParseVoltageAmperage(Object energyObj) {
            if (energyObj == null) return 0.0;
            VoltageAmperageMethods vam = VOLTAGE_AMPERAGE_METHODS_CACHE.get(energyObj.getClass());
            if (vam.voltageMethod() != null && vam.amperageMethod() != null) {
                try {
                    long voltage = ((Number) vam.voltageMethod().invoke(energyObj)).longValue();
                    long amperage = ((Number) vam.amperageMethod().invoke(energyObj)).longValue();
                    if (voltage > 0) return (double) voltage * Math.max(1L, amperage);
                } catch (ReflectiveOperationException ignored) {}
            }
            return 0.0;
        }

        public static double inspectEnergyMap(Object backing, String... mapNames) {
            if (backing == null) return 0.0;

            for (String mapName : mapNames) {
                Object mapObj = readFieldOrMethod(backing, mapName);
                if (mapObj instanceof Map<?, ?> map) {
                    double total = aggregateEnergyMapEntries(map);
                    if (total > 0.0) return total;
                }
            }
            return 0.0;
        }

        private static double aggregateEnergyMapEntries(Map<?, ?> map) {
            double total = 0.0;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                total += processEnergyEntry(entry);
            }
            return total;
        }

        private static double processEnergyEntry(Map.Entry<?, ?> entry) {
            Object key = entry.getKey();
            if (key == null) return 0.0;
            String keyStr = key.toString().toLowerCase(Locale.ROOT);
            String keyCls = key.getClass().getName().toLowerCase(Locale.ROOT);
            if (!keyStr.contains("eu") && !keyStr.contains("energy") && !keyCls.contains("eu") && !keyCls.contains("energy")) {
                return 0.0;
            }
            if (entry.getValue() instanceof List<?> list) {
                return sumContentAmounts(list);
            }
            return 0.0;
        }

        private static double sumContentAmounts(List<?> list) {
            double total = 0.0;
            for (Object contentObj : list) {
                double v = parseContentAmount(contentObj);
                if (v > 0) total += v;
            }
            return total;
        }

        private static final ClassValue<Map<String, Function<Object, Object>>> PROPERTY_EXTRACTORS_CACHE = new ClassValue<>() {
            @Override
            protected Map<String, Function<Object, Object>> computeValue(Class<?> type) {
                return new ConcurrentHashMap<>();
            }
        };

        private static Object readFieldOrMethod(Object target, String name) {
            if (target == null || name == null) return null;
            Function<Object, Object> fn = PROPERTY_EXTRACTORS_CACHE.get(target.getClass())
                    .computeIfAbsent(name, n -> resolveMemberExtractor(target.getClass(), n));
            return fn.apply(target);
        }

        private static Function<Object, Object> resolveMemberExtractor(Class<?> type, String name) {
            try {
                Method m = type.getMethod(name);
                m.setAccessible(true);
                return obj -> {
                    try {
                        return m.invoke(obj);
                    } catch (ReflectiveOperationException e) {
                        return null;
                    }
                };
            } catch (ReflectiveOperationException ignored) {}

            Class<?> cur = type;
            while (cur != null && cur != Object.class) {
                try {
                    Field f = cur.getDeclaredField(name);
                    f.setAccessible(true);
                    return obj -> {
                        try {
                            return f.get(obj);
                        } catch (ReflectiveOperationException e) {
                            return null;
                        }
                    };
                } catch (ReflectiveOperationException ignored) {}
                cur = cur.getSuperclass();
            }
            return obj -> null;
        }

        public static double parseContentAmount(Object contentObj) {
            if (contentObj == null) return 0.0;
            if (contentObj instanceof Number num) return num.doubleValue();

            Method m = AMOUNT_METHOD_CACHE.get(contentObj.getClass());
            if (m != null) {
                try {
                    Object res = m.invoke(contentObj);
                    if (res instanceof Number num) return num.doubleValue();
                } catch (ReflectiveOperationException ignored) {}
            }

            Field f = AMOUNT_FIELD_CACHE.get(contentObj.getClass());
            if (f != null) {
                try {
                    Object res = f.get(contentObj);
                    if (res instanceof Number num) return num.doubleValue();
                } catch (ReflectiveOperationException ignored) {}
            }

            return 0.0;
        }

        public static int extractRecipeTemperature(Object backing) {
            if (backing == null) return 0;

            CompoundTag tag = extractRecipeDataTag(backing);
            if (tag != null) {
                if (tag.contains("ebf_temp")) return tag.getInt("ebf_temp");
                if (tag.contains("temp")) return tag.getInt("temp");
                if (tag.contains("temperature")) return tag.getInt("temperature");
                if (tag.contains("blast_furnace_temp")) return tag.getInt("blast_furnace_temp");
            }

            Method m = TEMP_METHOD_CACHE.get(backing.getClass());
            if (m != null) {
                try {
                    Object res = m.invoke(backing);
                    if (res instanceof Number num && num.intValue() > 0) {
                        return num.intValue();
                    }
                } catch (ReflectiveOperationException ignored) {}
            }

            Field f = TEMP_FIELD_CACHE.get(backing.getClass());
            if (f != null) {
                try {
                    Object res = f.get(backing);
                    if (res instanceof Number num && num.intValue() > 0) {
                        return num.intValue();
                    }
                } catch (ReflectiveOperationException ignored) {}
            }

            return 0;
        }

        public static CompoundTag extractRecipeDataTag(Object backing) {
            if (backing == null) return null;

            Method m = DATA_METHOD_CACHE.get(backing.getClass());
            if (m != null) {
                try {
                    Object res = m.invoke(backing);
                    if (res instanceof CompoundTag tag) return tag;
                } catch (ReflectiveOperationException ignored) {}
            }

            Field f = DATA_FIELD_CACHE.get(backing.getClass());
            if (f != null) {
                try {
                    Object res = f.get(backing);
                    if (res instanceof CompoundTag tag) return tag;
                } catch (ReflectiveOperationException ignored) {}
            }

            return null;
        }

        private static final ClassValue<Field> INT_CIRCUIT_CONFIG_FIELD_CACHE = new ClassValue<>() {
            @Override
            protected Field computeValue(Class<?> type) {
                Class<?> cur = type;
                while (cur != null && cur != Object.class) {
                    try {
                        Field f = cur.getDeclaredField("configuration");
                        f.setAccessible(true);
                        return f;
                    } catch (NoSuchFieldException ignored) {}
                    cur = cur.getSuperclass();
                }
                return null;
            }
        };

        public static int extractCircuitNumber(Object backing) {
            if (backing == null) return -1;

            CompoundTag tag = extractRecipeDataTag(backing);
            if (tag != null) {
                if (tag.contains("circuit_config")) return tag.getInt("circuit_config");
                if (tag.contains("circuit_number")) return tag.getInt("circuit_number");
                if (tag.contains("circuit")) return tag.getInt("circuit");
                if (tag.contains("Configuration")) return tag.getInt("Configuration");
            }

            return inspectCircuitInputs(backing);
        }

        private static int inspectCircuitInputs(Object backing) {
            Object mapObj = readFieldOrMethod(backing, "inputs");
            if (!(mapObj instanceof Map<?, ?> map)) {
                return -1;
            }
            for (Object contentList : map.values()) {
                if (contentList instanceof List<?> list) {
                    int circuit = scanListForCircuit(list);
                    if (circuit >= 0) return circuit;
                }
            }
            return -1;
        }

        private static int scanListForCircuit(List<?> list) {
            for (Object contentObj : list) {
                if (contentObj == null) continue;
                int circuit = extractCircuitFromContent(contentObj);
                if (circuit >= 0) return circuit;
            }
            return -1;
        }

        private static int extractCircuitFromContent(Object contentObj) {
            Object inner = readFieldOrMethod(contentObj, "content");
            if (inner == null) {
                inner = readFieldOrMethod(contentObj, "inner");
            }
            if (inner == null) {
                inner = contentObj;
            }

            Field configField = INT_CIRCUIT_CONFIG_FIELD_CACHE.get(inner.getClass());
            if (configField != null) {
                try {
                    Object val = configField.get(inner);
                    if (val instanceof Number n) return n.intValue();
                } catch (ReflectiveOperationException ignored) {}
            }

            if (inner instanceof ItemStack stack) {
                return extractCircuitFromItemStack(stack);
            }

            if (inner instanceof net.minecraft.world.item.crafting.Ingredient ing) {
                return extractCircuitFromIngredient(ing);
            }

            return -1;
        }

        private static int extractCircuitFromItemStack(ItemStack stack) {
            if (stack.isEmpty() || !stack.hasTag()) return -1;
            CompoundTag tag = stack.getTag();
            if (tag != null && tag.contains("Configuration")) {
                return tag.getInt("Configuration");
            }
            return -1;
        }

        private static int extractCircuitFromIngredient(net.minecraft.world.item.crafting.Ingredient ing) {
            ItemStack[] items = ing.getItems();
            if (items == null) return -1;
            for (ItemStack item : items) {
                int circuit = extractCircuitFromItemStack(item);
                if (circuit >= 0) return circuit;
            }
            return -1;
        }
    }
}
