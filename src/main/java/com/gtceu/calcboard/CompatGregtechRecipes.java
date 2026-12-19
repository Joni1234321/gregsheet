package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreUtil.Reflect;
import java.lang.reflect.*;
import java.util.*;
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

    // GregTech is read by reflection, so its members are looked up by name. Only the first of the names the object
    // has is used, even when it gives null.

    /** The value of the first of these no-argument methods the object has, else of the first of these fields; null if none. */
    private static Object member(Object target, String[] methods, String... fields) {
        for (String name : methods) {
            if (Reflect.method(target.getClass(), name) != null) return Reflect.call(target, name);
        }
        for (String name : fields) {
            if (Reflect.field(target.getClass(), name) != null) return Reflect.get(target, name);
        }
        return null;
    }

    private static Object callFirst(Object target, String... methods) {
        return member(target, methods);
    }

    private static Object getFirst(Object target, String... fields) {
        return member(target, new String[0], fields);
    }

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

        public static boolean isGTCategoryNamespace(String namespace) {
            if (namespace == null) return false;
            String ns = namespace.toLowerCase(Locale.ROOT);
            return ns.equals("gtceu") || ns.equals("start_core") || ns.equals("gtceu_start") || ns.equals("start") || ns.equals("star_technology");
        }

        public static boolean isGTRecipe(Object backing) {
            return matchesGTRecipeShape(unwrapRecipe(backing));
        }

        private static ResourceLocation readRecipeTypeId(Object recipe) {
            return CoreCatalogMultiblocks.extractRecipeTypeId(Reflect.get(recipe, "recipeType"));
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
                Details.extractGTRecipeDetails(backing, details);
                return true;
            }

            // GregTech boilers make steam from water at a fixed rate: no EU, the steam and water are worked out here.
            if (backing != null) Details.extractGTRecipeDetails(backing, details);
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
            if (Reflect.get(backing, "inputs") instanceof Map<?, ?> map) {
                for (Object key : map.keySet()) {
                    if (key != null && (key.getClass().getSimpleName().equals("FluidRecipeCapability") || key.toString().equalsIgnoreCase("fluid"))) {
                        return true;
                    }
                }
            }
            return Ingredients.extractGTRecipeContents(backing, "inputs").stream().anyMatch(CoreModelRecipe.Stack::isFluid);
        }

        public static CoreModelRecipe.Stack findMatchingTickIngredient(List<CoreModelRecipe.Stack> tickIngredients, CoreModelRecipe.Stack target) {
            if (tickIngredients == null || target == null || target.id == null) return null;
            for (CoreModelRecipe.Stack tick : tickIngredients) {
                if (tick != null && target.id.equals(tick.id) && target.isFluid() == tick.isFluid()) return tick;
            }
            return null;
        }

        /** Follows non-static wrapper fields (up to 8 deep) to the GregTech recipe inside; the object itself if there is none. */
        public static Object unwrapRecipe(Object backing) {
            if (backing == null) return null;
            Object cur = backing;
            Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            for (int i = 0; i < 8 && cur != null && visited.add(cur); i++) {
                if (matchesGTRecipeShape(cur)) return cur;
                Object next = null;
                for (String name : RECIPE_BACKING_FIELDS) {
                    Field field = Reflect.field(cur.getClass(), name);
                    Object value = field == null || Modifier.isStatic(field.getModifiers()) ? null : Reflect.get(cur, name);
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
                    || hasMethod(type, "getDuration", "duration", "getDurationTicks");
            return hasDuration && hasMethod(type, "getInputEUt", "getOutputEUt", "inputEUt", "outputEUt");
        }

        private static boolean hasMethod(Class<?> type, String... names) {
            return Arrays.stream(names).anyMatch(name -> Reflect.method(type, name) != null);
        }

        private static boolean hasField(Class<?> type, String fieldName) {
            return Reflect.field(type, fieldName) != null;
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

        /** {@code fieldName} is one of inputs, outputs, tickInputs and tickOutputs. */
        public static List<CoreModelRecipe.Stack> extractGTRecipeContents(Object gtRecipe, String fieldName) {
            List<CoreModelRecipe.Stack> result = new ArrayList<>();
            if (gtRecipe == null) return result;
            Object unwrapped = Handler.unwrapRecipe(gtRecipe);

            // The content map sits on the recipe, or on its data object.
            Object mapObj = findMapOnObject(unwrapped, fieldName);
            if (mapObj == null) {
                Object dataObj = member(unwrapped, new String[]{"data", "getData", "getRecipeData"}, "data", "recipeData", "mRecipeData");
                if (dataObj != null && dataObj != unwrapped) mapObj = findMapOnObject(dataObj, fieldName);
            }
            if (mapObj instanceof Map<?, ?> map) {
                boolean isInput = fieldName.toLowerCase(Locale.ROOT).contains("input");
                for (Object contentList : map.values()) {
                    if (!(contentList instanceof List<?> list)) continue;
                    for (Object contentObj : list) {
                        CoreModelRecipe.Stack is = parseGTContent(contentObj);
                        if (is == null || is.id == null) continue;
                        if (isInput && CoreUtil.RecipeConversion.isIgnoredInput(is.id, is.chance)) continue;
                        if (!isInput && CoreUtil.RecipeConversion.isDummyConditionMarker(is.id)) continue;
                        result.add(is);
                    }
                }
            }
            return result;
        }

        /** The content map, from a getter ("inputs", "getInputs", "getInputsContents"...) or else the field. */
        private static Object findMapOnObject(Object target, String fieldName) {
            String cap = Character.toUpperCase(fieldName.charAt(0)) + fieldName.substring(1);
            return member(target, new String[]{fieldName, "get" + cap, "get" + cap + "Contents", fieldName + "Contents"}, fieldName)
                    instanceof Map<?, ?> map ? map : null;
        }

        /** Per-tick contents (EU, fluids) scaled to one whole recipe run. */
        public static List<CoreModelRecipe.Stack> extractTickIngredients(Object backing, String fieldName, double durationTicks) {
            List<CoreModelRecipe.Stack> result = new ArrayList<>();
            if (backing == null) return result;
            double multiplier = Math.max(1.0, durationTicks);
            for (CoreModelRecipe.Stack stack : extractGTRecipeContents(Handler.unwrapRecipe(backing), fieldName)) {
                if (stack != null) result.add(stack.withAmount(stack.amount * multiplier));
            }
            return result;
        }

        private static CoreModelRecipe.Stack parseGTContent(Object contentObj) {
            if (contentObj == null) return null;
            Object res = member(contentObj, new String[]{"content", "getContent", "getInner", "getStack", "getItems", "getItemStack", "getFluid", "getIngredient", "inner"},
                    "content", "inner", "stack", "itemStack", "ingredient", "fluid");
            Object inner = res != null ? res : contentObj;

            // GregTech stores chances out of 10000.
            double chance = readNumber(contentObj, "chance", 1.0, "chance", "getChance");
            if (chance > 1.0) chance = chance / 10000.0;
            chance = Math.max(0.0, Math.min(1.0, chance));
            double tierChanceBoost = readNumber(contentObj, "tierChanceBoost", 0.0, "tierChanceBoost", "getTierChanceBoost", "tierBoost");
            if (Math.abs(tierChanceBoost) > 1.0) tierChanceBoost = tierChanceBoost / 10000.0;

            CoreModelRecipe.Stack is = convertToIngredientStack(inner, chance);
            if (is != null && Math.abs(tierChanceBoost) > 0.00001) is.tierChanceBoost = tierChanceBoost;
            return is;
        }

        /** A number read from the field if there is one, else from the first of the methods; {@code fallback} if neither gives one. */
        private static double readNumber(Object target, String field, double fallback, String... methods) {
            Object val = Reflect.field(target.getClass(), field) != null ? Reflect.get(target, field) : callFirst(target, methods);
            return val instanceof Number n ? n.doubleValue() : fallback;
        }

        private static void addAlternative(CoreModelRecipe.Stack is, ResourceLocation altId) {
            if (altId != null && !is.alternatives.contains(altId)) is.alternatives.add(altId);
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
                long amount = Reflect.call(inner, "getAmount") instanceof Number n ? n.longValue() : 1;
                CoreModelRecipe.Stack is = CoreModelRecipe.Stack.item(ForgeRegistries.ITEMS.getKey(first.getItem()), first.getHoverName().getString(), amount, (float) chance);
                for (int i = 1; i < items.length; i++) {
                    if (items[i] != null && !items[i].isEmpty()) addAlternative(is, ForgeRegistries.ITEMS.getKey(items[i].getItem()));
                }
                return is;
            }
            if (inner != null && inner.getClass().getName().contains("FluidIngredient")) {
                Object res = Reflect.call(inner, "getStacks");
                if (res instanceof FluidStack[] fArray && fArray.length > 0) return convertFluidStackArray(fArray, chance);
                if (res instanceof Object[] ldArray && ldArray.length > 0) return convertFluidDescriptorArray(ldArray, chance);
                return null;
            }
            if (inner instanceof CoreModelRecipe.Stack existing) {
                CoreModelRecipe.Stack copied = existing.copy();
                copied.setChance((float) chance);
                return copied;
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
            if ((name == null || name.isEmpty()) && id != null) name = formatFallbackName(id);
            CoreModelRecipe.Stack is = CoreModelRecipe.Stack.fluid(id, name, first.getAmount(), (float) chance);
            for (int i = 1; i < fArray.length; i++) {
                if (fArray[i] != null && !fArray[i].isEmpty()) addAlternative(is, ForgeRegistries.FLUIDS.getKey(fArray[i].getFluid()));
            }
            return is;
        }

        /** Fluid ingredients given as descriptor objects with getFluid / getAmount / getDisplayName. */
        private static CoreModelRecipe.Stack convertFluidDescriptorArray(Object[] ldArray, double chance) {
            Object first = ldArray[0];
            ResourceLocation id = descriptorFluidId(first);
            if (id == null) return null;
            long amount = Reflect.call(first, "getAmount") instanceof Number n ? n.longValue() : 1;
            String name = Reflect.call(first, "getDisplayName") instanceof Component c ? c.getString() : "";
            if (name.isEmpty()) name = formatFallbackName(id);

            CoreModelRecipe.Stack is = CoreModelRecipe.Stack.fluid(id, name, amount, (float) chance);
            for (int i = 1; i < ldArray.length; i++) addAlternative(is, descriptorFluidId(ldArray[i]));
            return is;
        }

        private static ResourceLocation descriptorFluidId(Object descriptor) {
            return Reflect.call(descriptor, "getFluid") instanceof Fluid fluid ? ForgeRegistries.FLUIDS.getKey(fluid) : null;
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

        // GregTech's LayeredRecipeHelper, looked up by hand: getLayeredSteps has a recipe and a tag overload, and
        // Reflect.call keeps whichever method fitted its first call.
        private static final Method HAS_LAYERED_STEPS;
        private static final Method GET_LAYERED_STEPS_RECIPE;
        private static final Method GET_LAYERED_STEPS_TAG;
        private static final Method CALCULATE_RECIPE_STEPS;
        private static final Class<?> GT_EMI_RECIPE = Reflect.cls("com.gregtechceu.gtceu.integration.emi.recipe.GTEmiRecipe");

        static {
            Method hasSteps = null;
            Method getStepsRecipe = null;
            Method getStepsTag = null;
            Method calcSteps = null;
            Class<?> helperClass = Reflect.cls("com.gregtechceu.gtceu.api.recipe.LayeredRecipeHelper");
            try {
                for (Method m : helperClass != null ? helperClass.getMethods() : new Method[0]) {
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
        }

        private Layered() {}

        private static Object invokeHelper(Method m, Object arg) {
            try {
                return m == null ? null : m.invoke(null, arg);
            } catch (Throwable e) {
                return null;
            }
        }

        public static boolean isLayeredRecipe(Object backingRecipe, Object recipeObj) {
            Object candidate = resolveBackingRecipe(backingRecipe, recipeObj);
            if (candidate == null) return false;
            if (invokeHelper(HAS_LAYERED_STEPS, candidate) instanceof Boolean b && b) return true;

            CompoundTag dataTag = Details.extractRecipeDataTag(candidate);
            if (dataTag != null && (dataTag.contains("layered_steps") || dataTag.contains("layered_info") || dataTag.contains("is_layer"))) {
                return true;
            }
            return Reflect.call(Reflect.get(candidate, "recipeType"), "isLayered") instanceof Boolean b && b;
        }

        /** The layer recipes: from GregTech's helper by recipe, by data tag, calculated from layer info, or from the recipe itself. */
        private static List<Object> extractLayeredSteps(Object candidate) {
            List<Object> steps = asList(invokeHelper(GET_LAYERED_STEPS_RECIPE, candidate));
            if (!steps.isEmpty()) return steps;

            CompoundTag dataTag = Details.extractRecipeDataTag(candidate);
            if (dataTag != null) {
                steps = asList(invokeHelper(GET_LAYERED_STEPS_TAG, dataTag));
                if (!steps.isEmpty()) return steps;
                if (dataTag.contains("layered_info")) {
                    steps = asList(invokeHelper(CALCULATE_RECIPE_STEPS, candidate));
                    if (!steps.isEmpty()) return steps;
                }
            }
            return asList(Reflect.call(candidate, "getLayeredSteps"));
        }

        @SuppressWarnings("unchecked")
        private static List<Object> asList(Object result) {
            return result instanceof List<?> list && !list.isEmpty() ? (List<Object>) list : Collections.emptyList();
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
            Details.extractGTRecipeDetails(resolvedRecipe, parentDetails);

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
                Details.extractGTRecipeDetails(stepObj, stepDetails);
                double stepDuration = stepDetails.durationTicks > 0.0 ? stepDetails.durationTicks : fallbackDurationPerStep;
                double stepEUt = stepDetails.eut > 0.0 ? stepDetails.eut : baseEUt;
                accumulatedDuration += stepDuration;
                layers.add(new CoreModelRecipe.CompoundBuilder.LayerSpec("Layer " + CoreModelRecipe.CompoundBuilder.formatRoman(layers.size() + 1),
                        stepDuration, stepEUt, Ingredients.extractGTRecipeContents(stepObj, "inputs"), Ingredients.extractGTRecipeContents(stepObj, "outputs")));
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

            CoreModelProps.Extractors.extractAll(stepObj, Details.extractRecipeDataTag(stepObj), categoryId, node.properties);

            // Fit the hardware each layer needs: coils for its temperature, a reflector for fusion.
            int reqTemp = node.properties.get(CompatGregtech.Properties.EBF_TEMPERATURE);
            if (reqTemp <= 0) reqTemp = node.getRecipeTemperature();
            if (reqTemp > 0) {
                var coil = CompatGregtechHardware.Coils.getCoilForTemperature(reqTemp);
                if (coil != null) CompatGregtechHardware.Coils.installCoil(node, coil);
            }
            int reqReflector = node.properties.get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
            if (reqReflector > 0) CompatGregtechHardware.Reflectors.installReflector(node, reqReflector);
            CompatGregtechMachines.Lifecycle.ensureDefaultMachineTraits(node, node.getMachineIcon());
            if (preferredWorkstation == null) CoreModelTypes.Presets.INSTANCE.applyPresetIfPresent(node);
            CoreModelTypes.Voltage currentTier = node.getTargetTier() != null ? node.getTargetTier() : node.getRecipeTier();
            if (currentTier != null) node.setTargetTier(CompatGregtechMachines.Workstations.sanitizeTargetTier(node, currentTier));

            node.setBaseSpec(CoreModelRecipe.Spec.of(node.id, node.getRecipeCategoryId(), node.getBaseDurationTicks(),
                    node.getBaseEUt(), node.inputs, node.outputs));
        }

        private static List<ResourceLocation> resolveLayeredWorkstations(ResourceLocation categoryId, Object recipeObj, ResourceLocation initialIcon) {
            List<ResourceLocation> workstations = new ArrayList<>();
            CoreCatalogCapabilities.Capability cap = categoryId != null ? CoreCatalogCapabilities.INSTANCE.getCapability(categoryId) : null;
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
            CoreCatalogCapabilities.Capability cap = categoryId != null ? CoreCatalogCapabilities.INSTANCE.getCapability(categoryId) : null;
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
            Object inner = Reflect.is(GT_EMI_RECIPE, recipeObj) ? Reflect.get(recipeObj, "recipe") : null;
            return inner != null ? Handler.unwrapRecipe(inner) : null;
        }
    }

    /**
     * Extracts GTCEu recipe runtime details including duration, EU/t, voltage tier, and temperature.
     */
    public static final class Details {

        private Details() {}

        public static void extractGTRecipeDetails(Object backing, CoreModelRecipe.Details details) {
            if (backing == null || details == null) return;
            backing = Handler.unwrapRecipe(backing);

            double duration = extractDuration(backing);
            if (duration > 0.0) details.durationTicks = duration;

            double outputEUt = extractEUt(backing, new String[]{"getOutputEUt", "outputEUt", "getEUtOutput"},
                    new String[]{"tickOutputs", "tick_outputs", "outputs"}, "output_eut", "eut_output");
            double inputEUt = outputEUt > 0.0 ? 0.0 : extractEUt(backing, new String[]{"getInputEUt", "inputEUt", "getEUtInput"},
                    new String[]{"tickInputs", "tick_inputs", "inputs"}, "eut", "EUt", "eu_per_tick", "input_eut", "voltage");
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
            if (callFirst(backing, "getDuration", "duration", "getDurationTicks", "durationTicks", "getTime", "time", "getCookingTime", "cookingTime")
                    instanceof Number num && num.doubleValue() > 0) {
                return num.doubleValue();
            }
            if (getFirst(backing, "duration", "durationTicks", "time", "cookingTime", "mDuration") instanceof Number num && num.doubleValue() > 0) {
                return num.doubleValue();
            }
            Double tagged = tagDouble(extractRecipeDataTag(backing), "duration", "duration_ticks", "time");
            return tagged != null ? tagged : 0.0;
        }

        /** EU/t from the getter, else summed from the EU entries of the content maps, else from the data tag. */
        private static double extractEUt(Object backing, String[] getters, String[] mapNames, String... tagKeys) {
            double val = parseEnergyValue(callFirst(backing, getters));
            if (val > 0.0) return val;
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

            // Voltage times amperage, from the first getter pair the object has both of.
            Class<?> type = energyObj.getClass();
            String[] va = Reflect.method(type, "voltage") != null && Reflect.method(type, "amperage") != null
                    ? new String[]{"voltage", "amperage"} : new String[]{"getVoltage", "getAmperage"};
            if (Reflect.call(energyObj, va[0]) instanceof Number v && v.longValue() > 0 && Reflect.call(energyObj, va[1]) instanceof Number a) {
                return (double) v.longValue() * Math.max(1L, a.longValue());
            }
            return callFirst(energyObj, "getEUt", "eut", "getAmount", "amount", "getContent", "content", "getValue", "value")
                    instanceof Number num && num.doubleValue() > 0 ? num.doubleValue() : 0.0;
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
            return member(target, new String[]{name}, name);
        }

        private static double parseContentAmount(Object contentObj) {
            if (contentObj == null) return 0.0;
            if (contentObj instanceof Number num) return num.doubleValue();
            if (callFirst(contentObj, "getContent", "content", "getAmount", "amount", "getValue", "value") instanceof Number num) return num.doubleValue();
            return getFirst(contentObj, "content", "amount", "value") instanceof Number num ? num.doubleValue() : 0.0;
        }

        private static int extractRecipeTemperature(Object backing) {
            Integer tagged = tagInt(extractRecipeDataTag(backing), "ebf_temp", "temp", "temperature", "blast_furnace_temp");
            if (tagged != null) return tagged;
            if (callFirst(backing, "getTemperature", "getTemp", "getEbfTemp", "temperature", "temp") instanceof Number num && num.intValue() > 0) {
                return num.intValue();
            }
            return getFirst(backing, "temperature", "temp", "ebfTemp", "blastFurnaceTemp") instanceof Number num && num.intValue() > 0 ? num.intValue() : 0;
        }

        public static CompoundTag extractRecipeDataTag(Object backing) {
            if (backing == null) return null;
            if (callFirst(backing, "data", "getData") instanceof CompoundTag tag) return tag;
            return getFirst(backing, "data") instanceof CompoundTag tag ? tag : null;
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

            if (Reflect.get(inner, "configuration") instanceof Number n) return n.intValue();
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
