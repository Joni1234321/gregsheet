package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

public final class CompatGregtechRecipes {
    private CompatGregtechRecipes() {}

    // GregTech is read by reflection, so its members are looked up by name and cached per class.

    /** The first of these public no-argument methods the class has. */
    private static ClassValue<Method> methodCache(String... names) {
        return new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> type) {
                return findMethod(type, names);
            }
        };
    }

    /** The first of these fields declared by the class or, failing that, by its superclasses. */
    private static ClassValue<Field> fieldCache(String... names) {
        return new ClassValue<>() {
            @Override
            protected Field computeValue(Class<?> type) {
                return findField(type, names);
            }
        };
    }

    private static ClassValue<Field> publicFieldCache(String name) {
        return new ClassValue<>() {
            @Override
            protected Field computeValue(Class<?> type) {
                try {
                    Field f = type.getField(name);
                    f.setAccessible(true);
                    return f;
                } catch (ReflectiveOperationException ignored) {
                    return null;
                }
            }
        };
    }

    private static Method findMethod(Class<?> type, String... names) {
        for (String name : names) {
            try {
                Method m = type.getMethod(name);
                m.setAccessible(true);
                return m;
            } catch (ReflectiveOperationException ignored) {}
        }
        return null;
    }

    private static Field findField(Class<?> type, String... names) {
        for (Class<?> cur = type; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            for (String name : names) {
                try {
                    Field f = cur.getDeclaredField(name);
                    f.setAccessible(true);
                    return f;
                } catch (ReflectiveOperationException ignored) {}
            }
        }
        return null;
    }

    /** Reads a value through the first of these methods the class has, else the first of these fields; null if none. */
    private static Function<Object, Object> memberReader(Class<?> type, String[] methodNames, String... fieldNames) {
        Method m = findMethod(type, methodNames);
        if (m != null) return obj -> invoke(m, obj);
        for (String name : fieldNames) {
            Field f = findField(type, name);
            if (f != null) return obj -> get(f, obj);
        }
        return obj -> null;
    }

    private static Object invoke(Method m, Object target) {
        try {
            return m == null ? null : m.invoke(target);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static Object get(Field f, Object target) {
        try {
            return f == null ? null : f.get(target);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static final ClassValue<Field> RECIPE_TYPE_FIELD_CACHE = publicFieldCache("recipeType");

    /**
     * Handles GTCEu recipe reflection and detail extraction (EUt, duration, voltage tier, ebf temp, steam boilers).
     */
    public static class Handler {

        private static final String GT_RECIPE_CLASS_NAME = "com.gregtechceu.gtceu.api.recipe.GTRecipe";
        private static final String[] RECIPE_BACKING_FIELDS = {
                "recipe", "gtRecipe", "backingRecipe", "backing", "originalRecipe", "delegate", "value"
        };

        private static final ClassValue<Boolean> GT_SHAPE_CACHE = new ClassValue<>() {
            @Override
            protected Boolean computeValue(Class<?> type) {
                return computeGTRecipeShape(type);
            }
        };

        /** Every non-static field of a wrapper that may hold the GregTech recipe, in the class and its superclasses. */
        private static final ClassValue<List<Field>> BACKING_FIELDS_CACHE = new ClassValue<>() {
            @Override
            protected List<Field> computeValue(Class<?> type) {
                List<Field> fields = new ArrayList<>();
                for (String fieldName : RECIPE_BACKING_FIELDS) {
                    for (Class<?> cur = type; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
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
                    }
                }
                return fields;
            }
        };

        private static final ClassValue<Field> INPUTS_FIELD_CACHE = publicFieldCache("inputs");

        public static boolean isGTCategoryNamespace(String namespace) {
            if (namespace == null) return false;
            String ns = namespace.toLowerCase(Locale.ROOT);
            return ns.equals("gtceu") || ns.equals("start_core") || ns.equals("gtceu_start") || ns.equals("start") || ns.equals("star_technology");
        }

        public static boolean isGTRecipe(Object backing) {
            return matchesGTRecipeShape(unwrapRecipe(backing));
        }

        private static ResourceLocation readRecipeTypeId(Object recipe) {
            Field recipeTypeField = RECIPE_TYPE_FIELD_CACHE.get(recipe.getClass());
            return recipeTypeField == null ? null : CoreCatalogMultiblocks.extractRecipeTypeId(get(recipeTypeField, recipe));
        }

        public static ResourceLocation extractRecipeCategoryId(Object emiRecipeObj, Object backing) {
            if (CoreUtil.ModCompat.isEmiLoaded() && emiRecipeObj != null) {
                ResourceLocation emiCatId = EmiGTCEuHelper.getCategoryId(emiRecipeObj);
                if (emiCatId != null) return emiCatId;
            }
            Object unwrapped = unwrapRecipe(backing != null ? backing : emiRecipeObj);
            return unwrapped == null ? null : readRecipeTypeId(unwrapped);
        }

        public static boolean adaptRecipeDetails(Object emiRecipeObj, Object backing, CoreModelRecipe.Details details) {
            if (backing == null && emiRecipeObj == null) return false;
            if (backing != null) backing = unwrapRecipe(backing);

            boolean emi = CoreUtil.ModCompat.isEmiLoaded();
            ResourceLocation catId = emi ? EmiGTCEuHelper.getCategoryId(emiRecipeObj) : null;
            ResourceLocation recipeTypeId = backing != null && isGTRecipe(backing) ? readRecipeTypeId(backing) : null;

            boolean isGT = isGTRecipe(backing) || (catId != null && isGTCategoryNamespace(catId.getNamespace()));
            if (!isGT && backing == null) return false;

            boolean isGTBoiler = CompatGregtechPower.Boilers.isBoilerCategory(catId)
                    || CompatGregtechPower.Boilers.isBoilerCategory(recipeTypeId)
                    || (emi && EmiGTCEuHelper.hasCategoryOrId(emiRecipeObj, CompatGregtechPower.Boilers::isBoilerCategory));
            if (!isGTBoiler) {
                if (backing == null) return false;
                extractGTRecipeDetails(backing, details);
                return true;
            }

            // GregTech boilers make steam from water at a fixed rate: no EU, the steam and water are worked out here.
            if (backing != null) extractGTRecipeDetails(backing, details);
            details.energyType = CoreModelTypes.Energy.HEAT_OR_SELF;
            details.isGenerator = false;
            details.eut = 0.0;
            details.tier = CoreModelTypes.Voltage.ULV;

            boolean isLiquidFuel = isLiquidFuelGTRecipe(backing) || (emi && EmiGTCEuHelper.isLiquidFuel(emiRecipeObj));
            boolean isLargeBoiler = CompatGregtechPower.Boilers.isLargeBoilerCategory(catId)
                    || CompatGregtechPower.Boilers.isLargeBoilerCategory(recipeTypeId)
                    || (emi && EmiGTCEuHelper.hasCategoryOrId(emiRecipeObj, CompatGregtechPower.Boilers::isLargeBoilerCategory));

            double baseSteamPerTick = isLargeBoiler ? 800.0 : (isLiquidFuel ? 15.0 : 6.0);
            double totalSteam = baseSteamPerTick * Math.max(1.0, details.durationTicks);
            double totalWater = totalSteam / 160.0;

            details.overrideOutputs = true;
            details.customOutputs.clear();
            details.customOutputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", totalSteam));
            if (emi) EmiGTCEuHelper.enrichBucketOutputs(emiRecipeObj, details);
            details.extraInputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", totalWater));
            return true;
        }

        private static boolean isLiquidFuelGTRecipe(Object backing) {
            if (backing == null) return false;
            if (get(INPUTS_FIELD_CACHE.get(backing.getClass()), backing) instanceof Map<?, ?> map) {
                for (Object key : map.keySet()) {
                    if (key != null && (key.getClass().getSimpleName().equals("FluidRecipeCapability") || key.toString().equalsIgnoreCase("fluid"))) {
                        return true;
                    }
                }
            }
            return extractGTRecipeContents(backing, "inputs").stream().anyMatch(CoreModelRecipe.Stack::isFluid);
        }

        public static void extractGTRecipeDetails(Object backing, CoreModelRecipe.Details details) {
            Details.extractGTRecipeDetails(backing, details);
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
            if (tickIngredients == null || target == null || target.getId() == null) return null;
            for (CoreModelRecipe.Stack tick : tickIngredients) {
                if (tick != null && target.getId().equals(tick.getId()) && target.isFluid() == tick.isFluid()) return tick;
            }
            return null;
        }

        /** Follows wrapper fields (up to 8 deep) to the GregTech recipe inside; the object itself if there is none. */
        public static Object unwrapRecipe(Object backing) {
            if (backing == null) return null;
            Object cur = backing;
            Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int i = 0; i < 8 && cur != null && visited.add(cur); i++) {
                if (matchesGTRecipeShape(cur)) return cur;
                Object next = null;
                for (Field field : BACKING_FIELDS_CACHE.get(cur.getClass())) {
                    Object value = get(field, cur);
                    if (value != null && value != cur) {
                        next = value;
                        break;
                    }
                }
                if (next == null) break;
                cur = next;
            }
            return backing;
        }

        private static boolean matchesGTRecipeShape(Object candidate) {
            return candidate != null && GT_SHAPE_CACHE.get(candidate.getClass());
        }

        /** A GTRecipe subclass, or a class with GTRecipe's fields, or one with a duration and an EU/t getter. */
        private static boolean computeGTRecipeShape(Class<?> type) {
            for (Class<?> cur = type; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                if (GT_RECIPE_CLASS_NAME.equals(cur.getName())) return true;
            }
            if (Arrays.stream(new String[]{"recipeType", "duration", "inputs", "outputs", "tickInputs", "tickOutputs"}).allMatch(f -> hasField(type, f))) {
                return true;
            }
            boolean hasDuration = hasField(type, "duration") || hasField(type, "durationTicks")
                    || hasPublicMethod(type, "getDuration", "duration", "getDurationTicks");
            return hasDuration && hasPublicMethod(type, "getInputEUt", "getOutputEUt", "inputEUt", "outputEUt");
        }

        private static boolean hasPublicMethod(Class<?> type, String... names) {
            for (String name : names) {
                try {
                    type.getMethod(name);
                    return true;
                } catch (ReflectiveOperationException ignored) {}
            }
            return false;
        }

        private static boolean hasField(Class<?> type, String fieldName) {
            for (Class<?> cur = type; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                try {
                    cur.getDeclaredField(fieldName);
                    return true;
                } catch (NoSuchFieldException ignored) {
                } catch (SecurityException ignored) {
                    break;
                }
            }
            return false;
        }

        private static class EmiGTCEuHelper {
            private static ResourceLocation getCategoryId(Object emiRecipeObj) {
                return emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe recipe && recipe.getCategory() != null ? recipe.getCategory().getId() : null;
            }

            private static boolean hasCategoryOrId(Object emiRecipeObj, Predicate<ResourceLocation> test) {
                return emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe er
                        && ((er.getCategory() != null && test.test(er.getCategory().getId())) || (er.getId() != null && test.test(er.getId())));
            }

            private static List<dev.emi.emi.api.stack.EmiStack> inputStacks(Object emiRecipeObj) {
                List<dev.emi.emi.api.stack.EmiStack> stacks = new ArrayList<>();
                if (emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe emiRecipe && emiRecipe.getInputs() != null) {
                    for (var in : emiRecipe.getInputs()) {
                        if (in != null && in.getEmiStacks() != null) stacks.addAll(in.getEmiStacks());
                    }
                }
                return stacks;
            }

            private static boolean isLiquidFuel(Object emiRecipeObj) {
                for (var st : inputStacks(emiRecipeObj)) {
                    if (st == null) continue;
                    Object key = st.getKey();
                    if (key instanceof Fluid || (key != null && key.getClass().getSimpleName().endsWith("Fluid"))) return true;
                    if (st.getId() != null && ForgeRegistries.FLUIDS.containsKey(st.getId())) return true;
                    if (st.getItemStack() != null && st.getItemStack().getItem() instanceof net.minecraft.world.item.BucketItem bi
                            && bi.getFluid() != net.minecraft.world.level.material.Fluids.EMPTY) {
                        return true;
                    }
                }
                return false;
            }

            /** A boiler burning fuel from a bucket gives the empty bucket back. */
            private static void enrichBucketOutputs(Object emiRecipeObj, CoreModelRecipe.Details details) {
                if (inputStacks(emiRecipeObj).stream().anyMatch(st -> st != null && st.getId() != null && st.getId().getPath().endsWith("_bucket"))) {
                    details.customOutputs.add(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:bucket"), "Bucket", 1.0));
                }
            }
        }
    }

    /**
     * Parses and extracts ingredient stacks and contents from GTCEu recipes.
     */
    public static final class Ingredients {

        private Ingredients() {}

        private record ContentAccessors(Method innerMethod, Field innerField, Method chanceMethod, Field chanceField, Method boostMethod, Field boostField) {}

        private static final ClassValue<Field> INNER_FIELD_CACHE = fieldCache("content", "inner", "stack", "itemStack", "ingredient", "fluid");
        private static final ClassValue<Field> CHANCE_FIELD_CACHE = fieldCache("chance");
        private static final ClassValue<Field> BOOST_FIELD_CACHE = fieldCache("tierChanceBoost");

        private static final ClassValue<ContentAccessors> ACCESSOR_CACHE = new ClassValue<>() {
            @Override
            protected ContentAccessors computeValue(Class<?> type) {
                Method innerM = findMethod(type, "content", "getContent", "getInner", "getStack", "getItems", "getItemStack", "getFluid", "getIngredient", "inner");
                return new ContentAccessors(innerM, innerM == null ? INNER_FIELD_CACHE.get(type) : null,
                        findMethod(type, "chance", "getChance"), CHANCE_FIELD_CACHE.get(type),
                        findMethod(type, "tierChanceBoost", "getTierChanceBoost", "tierBoost"), BOOST_FIELD_CACHE.get(type));
            }
        };

        private static final ClassValue<Function<Object, Object>> DATA_SUB_OBJECT_EXTRACTOR_CACHE = new ClassValue<>() {
            @Override
            protected Function<Object, Object> computeValue(Class<?> type) {
                return memberReader(type, new String[]{"data", "getData", "getRecipeData"}, "data", "recipeData", "mRecipeData");
            }
        };

        /** Readers for the recipe content maps, tried as a getter ("inputs", "getInputs", "getInputsContents"...) and then as a field. */
        private static final ClassValue<Map<String, Function<Object, Object>>> MAP_ACCESSORS_CACHE = new ClassValue<>() {
            @Override
            protected Map<String, Function<Object, Object>> computeValue(Class<?> type) {
                Map<String, Function<Object, Object>> map = new HashMap<>();
                for (String fieldName : new String[]{"inputs", "outputs", "tickInputs", "tickOutputs"}) {
                    String capitalized = Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
                    map.put(fieldName, memberReader(type, new String[]{fieldName, "get" + capitalized, "get" + capitalized + "Contents", fieldName + "Contents"}, fieldName));
                }
                return map;
            }
        };

        private static final ClassValue<Method> INNER_AMOUNT_METHOD_CACHE = methodCache("getAmount");
        private static final ClassValue<Method> INNER_STACKS_METHOD_CACHE = methodCache("getStacks");

        private record DescriptorAccessors(Method getFluidMethod, Method getAmountMethod, Method getDisplayNameMethod) {}

        private static final ClassValue<DescriptorAccessors> DESCRIPTOR_ACCESSORS_CACHE = new ClassValue<>() {
            @Override
            protected DescriptorAccessors computeValue(Class<?> type) {
                return new DescriptorAccessors(findMethod(type, "getFluid"), findMethod(type, "getAmount"), findMethod(type, "getDisplayName"));
            }
        };

        public static List<CoreModelRecipe.Stack> extractGTRecipeContents(Object gtRecipe, String fieldName) {
            List<CoreModelRecipe.Stack> result = new ArrayList<>();
            if (gtRecipe == null) return result;
            Object unwrapped = Handler.unwrapRecipe(gtRecipe);

            // The content map sits on the recipe, or on its data object.
            Object mapObj = findMapOnObject(unwrapped, fieldName);
            if (mapObj == null) {
                Object dataObj = DATA_SUB_OBJECT_EXTRACTOR_CACHE.get(unwrapped.getClass()).apply(unwrapped);
                if (dataObj != null && dataObj != unwrapped) mapObj = findMapOnObject(dataObj, fieldName);
            }
            if (mapObj instanceof Map<?, ?> map) {
                boolean isInput = fieldName != null && fieldName.toLowerCase(Locale.ROOT).contains("input");
                for (Object contentList : map.values()) {
                    if (!(contentList instanceof List<?> list)) continue;
                    for (Object contentObj : list) {
                        CoreModelRecipe.Stack is = parseGTContent(contentObj);
                        if (is == null || is.getId() == null) continue;
                        if (isInput && CoreUtil.RecipeConversion.isIgnoredInput(is.getId(), is.getChance())) continue;
                        if (!isInput && CoreUtil.RecipeConversion.isDummyConditionMarker(is.getId())) continue;
                        result.add(is);
                    }
                }
            }
            return result;
        }

        private static Object findMapOnObject(Object target, String fieldName) {
            if (fieldName == null) return null;
            Function<Object, Object> extractor = MAP_ACCESSORS_CACHE.get(target.getClass()).get(fieldName);
            return extractor != null && extractor.apply(target) instanceof Map<?, ?> map ? map : null;
        }

        /** Per-tick contents (EU, fluids) scaled to one whole recipe run. */
        public static List<CoreModelRecipe.Stack> extractTickIngredients(Object backing, String fieldName, double durationTicks) {
            List<CoreModelRecipe.Stack> result = new ArrayList<>();
            if (backing == null) return result;
            double multiplier = Math.max(1.0, durationTicks);
            for (CoreModelRecipe.Stack stack : extractGTRecipeContents(Handler.unwrapRecipe(backing), fieldName)) {
                if (stack != null) result.add(stack.withAmount(stack.getAmount() * multiplier));
            }
            return result;
        }

        private static CoreModelRecipe.Stack parseGTContent(Object contentObj) {
            if (contentObj == null) return null;
            try {
                ContentAccessors accessors = ACCESSOR_CACHE.get(contentObj.getClass());
                Object inner = contentObj;
                Object res = accessors.innerMethod() != null ? accessors.innerMethod().invoke(contentObj) : null;
                if (res != null && res != contentObj) {
                    inner = res;
                } else if (accessors.innerField() != null) {
                    res = accessors.innerField().get(contentObj);
                    if (res != null && res != contentObj) inner = res;
                }

                // GregTech stores chances out of 10000.
                double chance = readNumber(contentObj, accessors.chanceField(), accessors.chanceMethod(), 1.0);
                if (chance > 1.0) chance = chance / 10000.0;
                chance = Math.max(0.0, Math.min(1.0, chance));
                double tierChanceBoost = readNumber(contentObj, accessors.boostField(), accessors.boostMethod(), 0.0);
                if (Math.abs(tierChanceBoost) > 1.0) tierChanceBoost = tierChanceBoost / 10000.0;

                CoreModelRecipe.Stack is = convertToIngredientStack(inner, chance);
                if (is != null && Math.abs(tierChanceBoost) > 0.00001) is.setTierChanceBoost(tierChanceBoost);
                return is;
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }

        /** A number read from the field if there is one, else from the method; {@code fallback} if neither gives one. */
        private static double readNumber(Object target, Field field, Method method, double fallback) {
            Object val = field != null ? get(field, target) : invoke(method, target);
            return val instanceof Number n ? n.doubleValue() : fallback;
        }

        private static void addAlternative(CoreModelRecipe.Stack is, ResourceLocation altId) {
            if (altId != null && !is.getAlternatives().contains(altId)) is.getAlternatives().add(altId);
        }

        private static CoreModelRecipe.Stack convertToIngredientStack(Object inner, double chance) {
            if (inner instanceof ItemStack stack) {
                if (stack.isEmpty()) return null;
                return CoreModelRecipe.Stack.item(ForgeRegistries.ITEMS.getKey(stack.getItem()), stack.getHoverName().getString(), stack.getCount(), (float) chance);
            }
            if (inner instanceof FluidStack fStack) {
                if (fStack.isEmpty()) return null;
                return CoreModelRecipe.Stack.fluid(ForgeRegistries.FLUIDS.getKey(fStack.getFluid()), fStack.getDisplayName().getString(), fStack.getAmount(), (float) chance);
            }
            if (inner instanceof net.minecraft.world.item.crafting.Ingredient ing) {
                ItemStack[] items = ing.getItems();
                if (items == null || items.length == 0 || items[0].isEmpty()) return null;
                ItemStack first = items[0];
                long amount = 1;
                Method getAmountMethod = INNER_AMOUNT_METHOD_CACHE.get(inner.getClass());
                if (getAmountMethod != null) {
                    try {
                        amount = ((Number) getAmountMethod.invoke(inner)).longValue();
                    } catch (ReflectiveOperationException ignored) {}
                }
                CoreModelRecipe.Stack is = CoreModelRecipe.Stack.item(ForgeRegistries.ITEMS.getKey(first.getItem()), first.getHoverName().getString(), amount, (float) chance);
                for (int i = 1; i < items.length; i++) {
                    if (items[i] != null && !items[i].isEmpty()) addAlternative(is, ForgeRegistries.ITEMS.getKey(items[i].getItem()));
                }
                return is;
            }
            if (inner != null && inner.getClass().getName().contains("FluidIngredient")) {
                try {
                    Object res = invokeOrThrow(INNER_STACKS_METHOD_CACHE.get(inner.getClass()), inner);
                    if (res instanceof FluidStack[] fArray && fArray.length > 0) return convertFluidStackArray(fArray, chance);
                    if (res instanceof Object[] ldArray && ldArray.length > 0) return convertFluidDescriptorArray(ldArray, chance);
                } catch (ReflectiveOperationException ignored) {}
                return null;
            }
            if (inner instanceof CoreModelRecipe.Stack existing) {
                CoreModelRecipe.Stack copied = existing.copy();
                copied.setChance((float) chance);
                return copied;
            }
            return null;
        }

        private static Object invokeOrThrow(Method m, Object target) throws ReflectiveOperationException {
            return m == null ? null : m.invoke(target);
        }

        private static CoreModelRecipe.Stack convertFluidStackArray(FluidStack[] fArray, double chance) {
            FluidStack first = fArray[0];
            ResourceLocation id = ForgeRegistries.FLUIDS.getKey(first.getFluid());
            String name = "";
            try {
                name = first.getDisplayName().getString();
            } catch (Throwable ignored) {}
            if ((name == null || name.isEmpty()) && id != null) name = formatFallbackName(id);
            CoreModelRecipe.Stack is = CoreModelRecipe.Stack.fluid(id, name, first.getAmount(), (float) chance);
            for (int i = 1; i < fArray.length; i++) {
                if (fArray[i] != null && !fArray[i].isEmpty()) addAlternative(is, ForgeRegistries.FLUIDS.getKey(fArray[i].getFluid()));
            }
            return is;
        }

        /** Fluid ingredients given as descriptor objects with getFluid / getAmount / getDisplayName. */
        private static CoreModelRecipe.Stack convertFluidDescriptorArray(Object[] ldArray, double chance) {
            try {
                Object first = ldArray[0];
                DescriptorAccessors accessors = DESCRIPTOR_ACCESSORS_CACHE.get(first.getClass());
                if (accessors.getFluidMethod() == null) return null;
                Fluid fluid = (Fluid) accessors.getFluidMethod().invoke(first);
                ResourceLocation id = fluid != null ? ForgeRegistries.FLUIDS.getKey(fluid) : null;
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
                if (name.isEmpty()) name = formatFallbackName(id);

                CoreModelRecipe.Stack is = CoreModelRecipe.Stack.fluid(id, name, amount, (float) chance);
                for (int i = 1; i < ldArray.length; i++) {
                    if (ldArray[i] == null) continue;
                    try {
                        Fluid altFluid = (Fluid) accessors.getFluidMethod().invoke(ldArray[i]);
                        addAlternative(is, altFluid != null ? ForgeRegistries.FLUIDS.getKey(altFluid) : null);
                    } catch (ReflectiveOperationException ignored) {}
                }
                return is;
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }

        private static String formatFallbackName(ResourceLocation id) {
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
     * Splits GTCEu layered (multi-step) recipes into one machine card per layer, grouped as a compound cluster.
     */
    public static final class Layered {

        private static final Method HAS_LAYERED_STEPS;
        private static final Method GET_LAYERED_STEPS_RECIPE;
        private static final Method GET_LAYERED_STEPS_TAG;
        private static final Method CALCULATE_RECIPE_STEPS;
        private static final Method IS_LAYERED_TYPE;
        private static final Field RECIPE_FIELD_IN_EMI;

        private static final ClassValue<Method> DIRECT_STEPS_METHOD_CACHE = methodCache("getLayeredSteps");
        private static final ClassValue<Method> IS_LAYERED_METHOD_CACHE = methodCache("isLayered");

        static {
            Method hasSteps = null;
            Method getStepsRecipe = null;
            Method getStepsTag = null;
            Method calcSteps = null;
            try {
                Class<?> helperClass = Class.forName("com.gregtechceu.gtceu.api.recipe.LayeredRecipeHelper");
                for (Method m : helperClass.getMethods()) {
                    if (m.getParameterCount() != 1) continue;
                    boolean tagParam = CompoundTag.class.isAssignableFrom(m.getParameterTypes()[0]);
                    if ("hasLayeredSteps".equals(m.getName()) && !tagParam) {
                        hasSteps = m;
                    } else if ("getLayeredSteps".equals(m.getName())) {
                        if (tagParam) getStepsTag = m;
                        else getStepsRecipe = m;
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
                isLayered = Class.forName("com.gregtechceu.gtceu.api.recipe.GTRecipeType").getMethod("isLayered");
            } catch (Throwable ignored) {}
            IS_LAYERED_TYPE = isLayered;

            Field emiRecipe = null;
            try {
                emiRecipe = Class.forName("com.gregtechceu.gtceu.integration.emi.recipe.GTEmiRecipe").getDeclaredField("recipe");
                emiRecipe.setAccessible(true);
            } catch (Throwable ignored) {}
            RECIPE_FIELD_IN_EMI = emiRecipe;
        }

        private Layered() {}

        public static boolean isLayeredRecipe(Object backingRecipe, Object recipeObj) {
            Object candidate = resolveBackingRecipe(backingRecipe, recipeObj);
            if (candidate == null) return false;
            try {
                if (HAS_LAYERED_STEPS != null && HAS_LAYERED_STEPS.invoke(null, candidate) instanceof Boolean b && b) return true;
            } catch (Throwable ignored) {}

            CompoundTag dataTag = Handler.extractRecipeDataTag(candidate);
            if (dataTag != null && (dataTag.contains("layered_steps") || dataTag.contains("layered_info") || dataTag.contains("is_layer"))) {
                return true;
            }

            Field typeField = RECIPE_TYPE_FIELD_CACHE.get(candidate.getClass());
            if (typeField == null) return false;
            try {
                Object recipeType = typeField.get(candidate);
                if (recipeType == null) return false;
                Method method = IS_LAYERED_TYPE != null ? IS_LAYERED_TYPE : IS_LAYERED_METHOD_CACHE.get(recipeType.getClass());
                return method != null && method.invoke(recipeType) instanceof Boolean b && b;
            } catch (Throwable ignored) {
                return false;
            }
        }

        /** The layer recipes: from GregTech's helper by recipe, by data tag, calculated from layer info, or from the recipe itself. */
        private static List<Object> extractLayeredSteps(Object candidate) {
            List<Object> steps = listResult(GET_LAYERED_STEPS_RECIPE, null, candidate);
            if (!steps.isEmpty()) return steps;

            CompoundTag dataTag = Handler.extractRecipeDataTag(candidate);
            if (dataTag != null) {
                steps = listResult(GET_LAYERED_STEPS_TAG, null, dataTag);
                if (!steps.isEmpty()) return steps;
                if (dataTag.contains("layered_info")) {
                    steps = listResult(CALCULATE_RECIPE_STEPS, null, candidate);
                    if (!steps.isEmpty()) return steps;
                }
            }
            return listResult(DIRECT_STEPS_METHOD_CACHE.get(candidate.getClass()), candidate);
        }

        @SuppressWarnings("unchecked")
        private static List<Object> listResult(Method m, Object target, Object... args) {
            if (m == null) return Collections.emptyList();
            try {
                if (m.invoke(target, args) instanceof List<?> list && !list.isEmpty()) return (List<Object>) list;
            } catch (Throwable ignored) {}
            return Collections.emptyList();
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

            List<Object> stepRecipes = extractLayeredSteps(resolvedRecipe);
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
            for (Object stepObj : stepRecipes) {
                if (stepObj == null) continue;
                CoreModelRecipe.Details stepDetails = new CoreModelRecipe.Details();
                Handler.extractGTRecipeDetails(stepObj, stepDetails);
                double stepDuration = stepDetails.durationTicks > 0.0 ? stepDetails.durationTicks : fallbackDurationPerStep;
                double stepEUt = stepDetails.eut > 0.0 ? stepDetails.eut : baseEUt;
                accumulatedDuration += stepDuration;
                layers.add(new CoreModelRecipe.CompoundBuilder.LayerSpec("Layer " + CoreModelRecipe.CompoundBuilder.formatRoman(layers.size() + 1),
                        stepDuration, stepEUt, Handler.extractGTRecipeContents(stepObj, "inputs"), Handler.extractGTRecipeContents(stepObj, "outputs")));
                validSteps.add(stepObj);
            }
            if (layers.size() < 2) return null;

            double finalDuration = accumulatedDuration > 0.0 ? accumulatedDuration : totalDurationTicks;
            CoreModelRecipe.CompoundBuilder.CompoundCluster cluster = CoreModelRecipe.CompoundBuilder.build(
                    machineName, machineIcon, finalDuration, baseEUt, effectiveTier, layers, startX, startY);
            if (cluster != null && !cluster.nodes().isEmpty()) {
                ResourceLocation categoryId = Handler.extractRecipeCategoryId(recipeObj, resolvedRecipe);
                List<ResourceLocation> workstations = resolveLayeredWorkstations(categoryId, recipeObj, machineIcon);
                boolean multiblockOnly = isMultiblockOnly(categoryId, workstations);
                List<CoreModelNode> nodes = cluster.nodes();
                for (int i = 0; i < nodes.size(); i++) {
                    Object stepObj = i < validSteps.size() ? validSteps.get(i) : resolvedRecipe;
                    configureLayerNode(nodes.get(i), stepObj, categoryId, workstations, multiblockOnly, preferredWorkstation);
                }
            }
            return cluster;
        }

        private static void configureLayerNode(CoreModelNode node, Object stepObj, ResourceLocation categoryId,
                                               List<ResourceLocation> workstations, boolean multiblockOnly, ResourceLocation preferredWorkstation) {
            if (categoryId != null) node.setRecipeCategoryId(categoryId);
            if (!workstations.isEmpty()) node.setAvailableWorkstations(new ArrayList<>(workstations));
            if (multiblockOnly) {
                node.setMultiblock(true);
                ResourceLocation targetWs = preferredWorkstation != null ? preferredWorkstation
                        : CompatGregtechMachines.WorkstationSelector.getPreferredMultiblockWorkstation(node, node.getAvailableWorkstations());
                if (targetWs != null) node.setMachineIcon(targetWs);
            }

            CoreModelProps.Extractors.extractAll(stepObj, Handler.extractRecipeDataTag(stepObj), categoryId, node.getProperties());

            // Fit the hardware each layer needs: coils for its temperature, a reflector for fusion.
            int reqTemp = node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE);
            if (reqTemp <= 0) reqTemp = node.getRecipeTemperature();
            if (reqTemp > 0) {
                var coil = CompatGregtechHardware.Coils.getCoilForTemperature(reqTemp);
                if (coil != null) CompatGregtechHardware.Coils.installCoil(node, coil);
            }
            int reqReflector = node.getProperties().get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
            if (reqReflector > 0) CompatGregtechHardware.Reflectors.installReflector(node, reqReflector);
            CompatGregtechMachines.Lifecycle.ensureDefaultMachineTraits(node, node.getMachineIcon());
            if (preferredWorkstation == null) CoreModelPresets.getInstance().applyPresetIfPresent(node);
            CoreModelTypes.Voltage currentTier = node.getTargetTier() != null ? node.getTargetTier() : node.getRecipeTier();
            if (currentTier != null) node.setTargetTier(CompatGregtechMachines.Workstations.sanitizeTargetTier(node, currentTier));

            node.setBaseSpec(CoreModelRecipe.Spec.of(node.getId(), node.getRecipeCategoryId(), node.getBaseDurationTicks(),
                    node.getBaseEUt(), node.getInputs(), node.getOutputs()));
        }

        private static List<ResourceLocation> resolveLayeredWorkstations(ResourceLocation categoryId, Object recipeObj, ResourceLocation initialIcon) {
            List<ResourceLocation> workstations = new ArrayList<>();
            CoreCatalogCapabilities.Capability cap = categoryId != null ? CoreCatalogCapabilities.getInstance().getCapability(categoryId) : null;
            if (cap != null && cap.availableWorkstations() != null) cap.availableWorkstations().forEach(ws -> addUniqueWorkstation(workstations, ws));
            CoreMods.ViewerBridge bridge = CoreMods.ViewerBridges.getActiveBridge();
            if (bridge != null && recipeObj != null) bridge.findAllWorkstations(recipeObj).forEach(ws -> addUniqueWorkstation(workstations, ws));
            if (categoryId != null) {
                CompatGregtechMachines.Workstations.deductMultiblocksFromGTRegistries(categoryId).forEach(ws -> addUniqueWorkstation(workstations, ws));
            }
            if (cap != null && cap.hasMultiblockOption() && !cap.hasSingleblockOption()) {
                workstations.removeIf(ws -> !CoreCatalogMultiblocks.isMultiblock(ws));
            }
            if (workstations.isEmpty() && initialIcon != null) addUniqueWorkstation(workstations, initialIcon);
            return workstations;
        }

        private static void addUniqueWorkstation(List<ResourceLocation> workstations, ResourceLocation ws) {
            if (ws != null && !CoreUtil.RecipeConversion.isIgnoredWorkstation(ws) && !workstations.contains(ws)) workstations.add(ws);
        }

        private static boolean isMultiblockOnly(ResourceLocation categoryId, List<ResourceLocation> workstations) {
            CoreCatalogCapabilities.Capability cap = categoryId != null ? CoreCatalogCapabilities.getInstance().getCapability(categoryId) : null;
            if (cap != null && cap.hasMultiblockOption() && !cap.hasSingleblockOption()) return true;
            boolean hasMulti = false;
            boolean hasSingle = false;
            for (ResourceLocation ws : workstations) {
                if (CoreCatalogMultiblocks.isMultiblock(ws) || CoreModelNode.isMultiblockWorkstation(ws)) hasMulti = true;
                else hasSingle = true;
            }
            return hasMulti && !hasSingle;
        }

        /** The GregTech recipe behind the backing object, else the one inside GregTech's EMI recipe. */
        private static Object resolveBackingRecipe(Object backingRecipe, Object recipeObj) {
            if (backingRecipe != null) return Handler.unwrapRecipe(backingRecipe);
            if (recipeObj != null && RECIPE_FIELD_IN_EMI != null) {
                try {
                    Object inner = RECIPE_FIELD_IN_EMI.get(recipeObj);
                    if (inner != null) return Handler.unwrapRecipe(inner);
                } catch (Throwable ignored) {}
            }
            return null;
        }
    }

    /**
     * Extracts GTCEu recipe runtime details including duration, EU/t, voltage tier, and temperature.
     */
    public static final class Details {

        private Details() {}

        private static final ClassValue<Method> DURATION_METHOD_CACHE = methodCache("getDuration", "duration", "getDurationTicks", "durationTicks", "getTime", "time", "getCookingTime", "cookingTime");
        private static final ClassValue<Field> DURATION_FIELD_CACHE = fieldCache("duration", "durationTicks", "time", "cookingTime", "mDuration");
        private static final ClassValue<Method> OUTPUT_EUT_CACHE = methodCache("getOutputEUt", "outputEUt", "getEUtOutput");
        private static final ClassValue<Method> INPUT_EUT_CACHE = methodCache("getInputEUt", "inputEUt", "getEUtInput");
        private static final ClassValue<Method> TEMP_METHOD_CACHE = methodCache("getTemperature", "getTemp", "getEbfTemp", "temperature", "temp");
        private static final ClassValue<Field> TEMP_FIELD_CACHE = fieldCache("temperature", "temp", "ebfTemp", "blastFurnaceTemp");
        private static final ClassValue<Method> DATA_METHOD_CACHE = methodCache("data", "getData");
        private static final ClassValue<Field> DATA_FIELD_CACHE = fieldCache("data");
        private static final ClassValue<Method> ENERGY_METHOD_CACHE = methodCache("getEUt", "eut", "getAmount", "amount", "getContent", "content", "getValue", "value");
        private static final ClassValue<Method> AMOUNT_METHOD_CACHE = methodCache("getContent", "content", "getAmount", "amount", "getValue", "value");
        private static final ClassValue<Field> AMOUNT_FIELD_CACHE = fieldCache("content", "amount", "value");
        private static final ClassValue<Field> INT_CIRCUIT_CONFIG_FIELD_CACHE = fieldCache("configuration");

        private static final ClassValue<Map<String, Function<Object, Object>>> PROPERTY_EXTRACTORS_CACHE = new ClassValue<>() {
            @Override
            protected Map<String, Function<Object, Object>> computeValue(Class<?> type) {
                return new ConcurrentHashMap<>();
            }
        };

        private record VoltageAmperageMethods(Method voltageMethod, Method amperageMethod) {}

        private static final ClassValue<VoltageAmperageMethods> VOLTAGE_AMPERAGE_METHODS_CACHE = new ClassValue<>() {
            @Override
            protected VoltageAmperageMethods computeValue(Class<?> type) {
                for (String[] names : new String[][]{{"voltage", "amperage"}, {"getVoltage", "getAmperage"}}) {
                    try {
                        Method v = type.getMethod(names[0]);
                        Method a = type.getMethod(names[1]);
                        v.setAccessible(true);
                        a.setAccessible(true);
                        return new VoltageAmperageMethods(v, a);
                    } catch (ReflectiveOperationException ignored) {}
                }
                return new VoltageAmperageMethods(null, null);
            }
        };

        public static void extractGTRecipeDetails(Object backing, CoreModelRecipe.Details details) {
            if (backing == null || details == null) return;
            backing = Handler.unwrapRecipe(backing);

            double duration = extractDuration(backing);
            if (duration > 0.0) details.durationTicks = duration;

            double outputEUt = extractEUt(backing, OUTPUT_EUT_CACHE, new String[]{"tickOutputs", "tick_outputs", "outputs"}, "output_eut", "eut_output");
            double inputEUt = outputEUt > 0.0 ? 0.0
                    : extractEUt(backing, INPUT_EUT_CACHE, new String[]{"tickInputs", "tick_inputs", "inputs"}, "eut", "EUt", "eu_per_tick", "input_eut", "voltage");
            double eut = outputEUt > 0.0 ? outputEUt : inputEUt;
            if (eut > 0.0) {
                details.eut = eut;
                details.tier = CoreModelTypes.Voltage.getTierForVoltage((long) eut);
                details.energyType = CoreModelTypes.Energy.ELECTRIC_EU;
                details.isGenerator = outputEUt > 0.0;
            }

            int recipeTemp = extractRecipeTemperature(backing);
            if (recipeTemp > 0) details.backingRecipeTemp = recipeTemp;

            int circuit = extractCircuitNumber(backing);
            if (circuit >= 0) details.circuitNumber = circuit;
        }

        private static double extractDuration(Object backing) {
            Class<?> cls = backing.getClass();
            if (invoke(DURATION_METHOD_CACHE.get(cls), backing) instanceof Number num && num.doubleValue() > 0) return num.doubleValue();
            if (get(DURATION_FIELD_CACHE.get(cls), backing) instanceof Number num && num.doubleValue() > 0) return num.doubleValue();
            Double tagged = tagDouble(extractRecipeDataTag(backing), "duration", "duration_ticks", "time");
            return tagged != null ? tagged : 0.0;
        }

        /** EU/t from the getter, else summed from the EU entries of the content maps, else from the data tag. */
        private static double extractEUt(Object backing, ClassValue<Method> getterCache, String[] mapNames, String... tagKeys) {
            Method m = getterCache.get(backing.getClass());
            if (m != null) {
                try {
                    double val = parseEnergyValue(m.invoke(backing));
                    if (val > 0.0) return val;
                } catch (ReflectiveOperationException ignored) {}
            }
            for (String mapName : mapNames) {
                if (readFieldOrMethod(backing, mapName) instanceof Map<?, ?> map) {
                    double total = 0.0;
                    for (Map.Entry<?, ?> entry : map.entrySet()) total += energyEntryAmount(entry);
                    if (total > 0.0) return total;
                }
            }
            Double tagged = tagDouble(extractRecipeDataTag(backing), tagKeys);
            return tagged != null ? tagged : 0.0;
        }

        private static Double tagDouble(CompoundTag tag, String... keys) {
            if (tag != null) {
                for (String key : keys) {
                    if (tag.contains(key)) return tag.getDouble(key);
                }
            }
            return null;
        }

        private static Integer tagInt(CompoundTag tag, String... keys) {
            if (tag != null) {
                for (String key : keys) {
                    if (tag.contains(key)) return tag.getInt(key);
                }
            }
            return null;
        }

        private static double parseEnergyValue(Object energyObj) {
            if (energyObj == null) return 0.0;
            if (energyObj instanceof Number num) return Math.max(0.0, num.doubleValue());

            VoltageAmperageMethods vam = VOLTAGE_AMPERAGE_METHODS_CACHE.get(energyObj.getClass());
            if (vam.voltageMethod() != null && vam.amperageMethod() != null) {
                try {
                    long voltage = ((Number) vam.voltageMethod().invoke(energyObj)).longValue();
                    long amperage = ((Number) vam.amperageMethod().invoke(energyObj)).longValue();
                    if (voltage > 0) return (double) voltage * Math.max(1L, amperage);
                } catch (ReflectiveOperationException ignored) {}
            }

            Method m = ENERGY_METHOD_CACHE.get(energyObj.getClass());
            if (m != null) {
                try {
                    if (m.invoke(energyObj) instanceof Number num && num.doubleValue() > 0) return num.doubleValue();
                } catch (ReflectiveOperationException ignored) {}
            }
            return 0.0;
        }

        /** The summed positive amounts of a content map entry whose capability key looks like EU or energy. */
        private static double energyEntryAmount(Map.Entry<?, ?> entry) {
            Object key = entry.getKey();
            if (key == null) return 0.0;
            String keyStr = key.toString().toLowerCase(Locale.ROOT);
            String keyCls = key.getClass().getName().toLowerCase(Locale.ROOT);
            if (!keyStr.contains("eu") && !keyStr.contains("energy") && !keyCls.contains("eu") && !keyCls.contains("energy")) return 0.0;
            if (!(entry.getValue() instanceof List<?> list)) return 0.0;
            double total = 0.0;
            for (Object contentObj : list) {
                double v = parseContentAmount(contentObj);
                if (v > 0) total += v;
            }
            return total;
        }

        private static Object readFieldOrMethod(Object target, String name) {
            return PROPERTY_EXTRACTORS_CACHE.get(target.getClass())
                    .computeIfAbsent(name, n -> memberReader(target.getClass(), new String[]{n}, n)).apply(target);
        }

        private static double parseContentAmount(Object contentObj) {
            if (contentObj == null) return 0.0;
            if (contentObj instanceof Number num) return num.doubleValue();
            Method m = AMOUNT_METHOD_CACHE.get(contentObj.getClass());
            if (m != null) {
                try {
                    if (m.invoke(contentObj) instanceof Number num) return num.doubleValue();
                } catch (ReflectiveOperationException ignored) {}
            }
            return get(AMOUNT_FIELD_CACHE.get(contentObj.getClass()), contentObj) instanceof Number num ? num.doubleValue() : 0.0;
        }

        private static int extractRecipeTemperature(Object backing) {
            Integer tagged = tagInt(extractRecipeDataTag(backing), "ebf_temp", "temp", "temperature", "blast_furnace_temp");
            if (tagged != null) return tagged;
            Class<?> cls = backing.getClass();
            if (invoke(TEMP_METHOD_CACHE.get(cls), backing) instanceof Number num && num.intValue() > 0) return num.intValue();
            if (get(TEMP_FIELD_CACHE.get(cls), backing) instanceof Number num && num.intValue() > 0) return num.intValue();
            return 0;
        }

        public static CompoundTag extractRecipeDataTag(Object backing) {
            if (backing == null) return null;
            if (invoke(DATA_METHOD_CACHE.get(backing.getClass()), backing) instanceof CompoundTag tag) return tag;
            return get(DATA_FIELD_CACHE.get(backing.getClass()), backing) instanceof CompoundTag tag ? tag : null;
        }

        /** The programmed circuit number of a recipe, from its data tag or its circuit input; -1 if none. */
        public static int extractCircuitNumber(Object backing) {
            if (backing == null) return -1;
            Integer tagged = tagInt(extractRecipeDataTag(backing), "circuit_config", "circuit_number", "circuit", "Configuration");
            if (tagged != null) return tagged;

            if (!(readFieldOrMethod(backing, "inputs") instanceof Map<?, ?> map)) return -1;
            for (Object contentList : map.values()) {
                if (!(contentList instanceof List<?> list)) continue;
                for (Object contentObj : list) {
                    if (contentObj == null) continue;
                    int circuit = extractCircuitFromContent(contentObj);
                    if (circuit >= 0) return circuit;
                }
            }
            return -1;
        }

        private static int extractCircuitFromContent(Object contentObj) {
            Object inner = readFieldOrMethod(contentObj, "content");
            if (inner == null) inner = readFieldOrMethod(contentObj, "inner");
            if (inner == null) inner = contentObj;

            if (get(INT_CIRCUIT_CONFIG_FIELD_CACHE.get(inner.getClass()), inner) instanceof Number n) return n.intValue();
            if (inner instanceof ItemStack stack) return extractCircuitFromItemStack(stack);
            if (inner instanceof net.minecraft.world.item.crafting.Ingredient ing && ing.getItems() != null) {
                for (ItemStack item : ing.getItems()) {
                    int circuit = extractCircuitFromItemStack(item);
                    if (circuit >= 0) return circuit;
                }
            }
            return -1;
        }

        private static int extractCircuitFromItemStack(ItemStack stack) {
            if (stack.isEmpty() || !stack.hasTag()) return -1;
            CompoundTag tag = stack.getTag();
            return tag != null && tag.contains("Configuration") ? tag.getInt("Configuration") : -1;
        }
    }
}
