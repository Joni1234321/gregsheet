package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreModelTypes.Voltage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;

public final class CompatGregtechReflection {

    private static final String GT = "com.gregtechceu.gtceu.";
    private static final String BASE_PRODUCTION_KEY = "gtceu.universal.tooltip.base_production_eut";
    private static final String TURBINE_EFFICIENCY_KEY = "gtceu.multiblock.turbine.efficiency_tooltip";
    private static final Map<String, Method> METHOD_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private static final Class<?> MULTIBLOCK_DEF_CLASS = loadClass(GT + "api.machine.MultiblockMachineDefinition");
    private static final List<Class<?>> MULTIBLOCK_MACHINE_CLASSES = loadClasses(
            GT + "api.machine.feature.multiblock.IMultiController",
            GT + "api.machine.multiblock.WorkableElectricMultiblockMachine",
            GT + "api.machine.multiblock.WorkableMultiblockMachine",
            GT + "api.machine.multiblock.MultiblockControllerMachine",
            GT + "api.machine.feature.multiblock.IMultiMachine",
            GT + "api.machine.MultiblockMachine",
            GT + "api.machine.multiblock.MultiblockMachine",
            GT + "api.machine.IMultiblockMachine");
    private static final List<Class<?>> STEAM_MACHINE_CLASSES = loadClasses(
            GT + "common.machine.multiblock.steam.SteamParallelMultiblockMachine",
            GT + "api.machine.steam.SteamWorkableTieredMachine",
            GT + "api.machine.steam.SteamProgressMachine",
            GT + "api.machine.steam.SteamMinerMachine",
            GT + "api.machine.steam.SteamBoilerMachine");
    private static final Class<?> COIL_WORKABLE_CLASS = firstClass(
            GT + "api.machine.multiblock.CoilWorkableElectricMultiblockMachine",
            GT + "common.machine.multiblock.electric.CoilWorkableElectricMultiblockMachine");
    private static final Class<?> LARGE_TURBINE_CLASS = loadClass(GT + "common.machine.multiblock.generator.LargeTurbineMachine");
    private static final Class<?> I_TURBINE_CLASS = loadClass(GT + "api.machine.feature.multiblock.ITurbineMachine");
    private static final Class<?> LARGE_COMBUSTION_ENGINE_CLASS = loadClass(GT + "common.machine.multiblock.generator.LargeCombustionEngineMachine");
    private static final Class<?> MUFFLER_PART_CLASS = firstClass(
            GT + "common.machine.multiblock.part.MufflerPartMachine",
            GT + "common.machine.multiblock.part.MufflerHatchPartMachine");
    private static final Class<?> MAINTENANCE_HATCH_CLASS = loadClass(GT + "common.machine.multiblock.part.MaintenanceHatchPartMachine");
    private static final Class<?> CONFIGURABLE_MAINT_HATCH_CLASS = loadClass(GT + "common.machine.multiblock.part.ConfigurableMaintenanceHatchPartMachine");

    private static final Field MACHINES_REGISTRY_FIELD;
    private static final Method REGISTRY_GET_METHOD;
    private static final Method GET_ID_METHOD;
    private static final Method GET_MACHINE_CLASS_METHOD;
    private static final Method GET_TIER_METHOD;
    private static final Method GET_RECIPE_TYPES_METHOD;
    private static final Method GET_RECIPE_TYPE_METHOD;
    private static final Method IS_MULTIBLOCK_METHOD;
    private static final Method GET_RECIPE_MODIFIERS_METHOD;
    private static final Method GET_RECIPE_MODIFIER_METHOD;
    private static final Method GET_PAGINATED_TOOLTIPS_METHOD;
    private static final Field PAGINATED_TOOLTIPS_FIELD;
    private static final Method IS_GENERATOR_METHOD;
    private static final Field GENERATOR_FIELD;
    private static final Map<Object, String> RECIPE_MODIFIER_NAMES = new IdentityHashMap<>();

    static {
        Field registryField = null;
        Method registryGet = null;
        try {
            registryField = Class.forName(GT + "api.registry.GTRegistries").getField("MACHINES");
            Object registry = registryField.get(null);
            if (registry != null) registryGet = registryGetMethod(registry);
        } catch (Throwable ignored) {}
        MACHINES_REGISTRY_FIELD = registryField;
        REGISTRY_GET_METHOD = registryGet;

        Class<?> machineDefClass = loadClass(GT + "api.machine.MachineDefinition");
        Class<?> def = machineDefClass != null ? machineDefClass : MULTIBLOCK_DEF_CLASS;
        GET_ID_METHOD = findMethod(def, "getId");
        GET_MACHINE_CLASS_METHOD = findMethod(def, "getMachineClass");
        GET_TIER_METHOD = findMethod(def, "getTier");
        GET_RECIPE_TYPES_METHOD = findMethod(def, "getRecipeTypes");
        GET_RECIPE_TYPE_METHOD = findMethod(def, "getRecipeType");
        IS_MULTIBLOCK_METHOD = findMethod(def, "isMultiblock");
        GET_RECIPE_MODIFIERS_METHOD = findMethod(def, "getRecipeModifiers");
        GET_RECIPE_MODIFIER_METHOD = findMethod(def, "getRecipeModifier");
        GET_PAGINATED_TOOLTIPS_METHOD = findMethod(def, "getPaginatedTooltips");
        PAGINATED_TOOLTIPS_FIELD = findField(def, "paginatedTooltips");
        Class<?> mbDef = MULTIBLOCK_DEF_CLASS != null ? MULTIBLOCK_DEF_CLASS : def;
        IS_GENERATOR_METHOD = findMethod(mbDef, "isGenerator");
        GENERATOR_FIELD = findField(mbDef, "generator");

        Class<?> modifiers = loadClass(GT + "common.data.GTRecipeModifiers");
        if (modifiers != null) {
            for (Field f : modifiers.getFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                try {
                    Object mod = f.get(null);
                    if (mod != null) RECIPE_MODIFIER_NAMES.put(mod, f.getName().toUpperCase(Locale.ROOT));
                } catch (Throwable ignored) {}
            }
        }
    }

    private CompatGregtechReflection() {}

    private static Object registry() {
        try {
            return MACHINES_REGISTRY_FIELD == null ? null : MACHINES_REGISTRY_FIELD.get(null);
        } catch (Throwable e) {
            return null;
        }
    }

    private static Method registryGetMethod(Object registry) throws NoSuchMethodException {
        try {
            return registry.getClass().getMethod("get", ResourceLocation.class);
        } catch (NoSuchMethodException e) {
            return registry.getClass().getMethod("get", Object.class);
        }
    }

    public static Iterable<?> getMachinesRegistryIterable() {
        Object registry = registry();
        if (registry == null) return null;
        try {
            return registry.getClass().getMethod("values").invoke(registry) instanceof Iterable<?> it ? it : null;
        } catch (Throwable e) {
            return null;
        }
    }

    public static Object getMachineDefinition(ResourceLocation id) {
        Object registry = registry();
        if (id == null || registry == null) return null;
        try {
            return (REGISTRY_GET_METHOD != null ? REGISTRY_GET_METHOD : registryGetMethod(registry)).invoke(registry, id);
        } catch (Throwable e) {
            return null;
        }
    }

    public static ResourceLocation getMachineId(Object def) {
        return invokeMethodQuietly(GET_ID_METHOD, def, ResourceLocation.class);
    }

    public static Class<?> getMachineClass(Object def) {
        return invokeMethodQuietly(GET_MACHINE_CLASS_METHOD, def, Class.class);
    }

    public static Voltage getMachineTier(Object def) {
        Object val = invokeMethodQuietly(GET_TIER_METHOD, def, Object.class);
        if (val instanceof Number num) {
            int idx = num.intValue();
            return idx > 0 && idx < Voltage.values().length ? Voltage.values()[idx] : null;
        }
        if (val instanceof Enum<?> en) {
            try {
                Voltage parsed = Voltage.valueOf(en.name());
                return parsed != Voltage.ULV ? parsed : null;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    public record TurbineSpecs(Voltage tier, double baseEnergy) {}

    /** Tier and base EU/t of a large turbine: tooltips first, then the machine tier, then the catalog by id and recipe type, then the name. */
    public static TurbineSpecs deductTurbineSpecs(Object def) {
        if (def == null) return new TurbineSpecs(Voltage.HV, 1024.0);

        Object raw = invokeMethodQuietly(GET_PAGINATED_TOOLTIPS_METHOD, def, Object.class);
        if (raw == null) raw = read(PAGINATED_TOOLTIPS_FIELD, def);
        Voltage tier = null;
        double base = 0.0;
        for (Object line : tooltipLines(raw)) {
            Object[] args = tooltipArgs(line, BASE_PRODUCTION_KEY);
            if (base <= 0.0 && args != null && args.length > 0 && args[0] instanceof Number n && n.doubleValue() > 0.0) {
                base = n.doubleValue();
            }
            args = tooltipArgs(line, TURBINE_EFFICIENCY_KEY);
            if (tier == null && args != null && args.length > 0) {
                tier = Voltage.fromName(args[0] instanceof Component c ? c.getString() : String.valueOf(args[0]));
            }
        }
        if (tier == null && base > 0.0) tier = Voltage.fromVoltage(Math.round(base / 2.0));
        if (tier == null) tier = getMachineTier(def);

        ResourceLocation id = getMachineId(def);
        List<ResourceLocation> catalogIds = new ArrayList<>();
        if (id != null) catalogIds.add(id);
        for (Object rt : getRecipeTypes(def)) {
            ResourceLocation rtId = CoreCatalogMultiblocks.extractRecipeTypeId(rt);
            if (rtId != null) catalogIds.add(rtId);
        }
        for (ResourceLocation rl : catalogIds) {
            if (tier == null) tier = CoreCatalogMultiblocks.getTurbineBaseTier(rl);
            if (base <= 0.0) {
                Double e = CoreCatalogMultiblocks.getTurbineBaseProduction(rl);
                if (e != null && e > 0.0) base = e;
            }
        }

        if (tier == null) {
            String path = id != null ? id.getPath().toLowerCase(Locale.ROOT) : "";
            tier = path.contains("gas_turbine") || path.contains("gas_large") || path.contains("large_gas") ? Voltage.EV
                    : path.contains("plasma") ? Voltage.IV : Voltage.HV;
        }
        if (base <= 0.0) base = tier.getVoltage() * 2L;
        return new TurbineSpecs(tier, base);
    }

    /** The tooltip lines of all pages of a paginated tooltip (a list of pages, each a list of components). */
    private static List<Object> tooltipLines(Object raw) {
        List<Object> lines = new ArrayList<>();
        if (raw instanceof List<?> pages) {
            for (Object page : pages) if (page instanceof List<?> l) lines.addAll(l);
        }
        return lines;
    }

    private static Object[] tooltipArgs(Object line, String key) {
        return line instanceof Component comp && comp.getContents() instanceof TranslatableContents tc
                && key.equals(tc.getKey()) ? tc.getArgs() : null;
    }

    public static boolean isGenerator(Object def) {
        if (def == null) return false;
        Boolean res = invokeMethodQuietly(IS_GENERATOR_METHOD, def, Boolean.class);
        if (res != null) return res;
        try {
            return GENERATOR_FIELD != null && GENERATOR_FIELD.getBoolean(def);
        } catch (Throwable e) {
            return false;
        }
    }

    public static boolean isCombustionMachineClass(Class<?> mCls) {
        return isSub(LARGE_COMBUSTION_ENGINE_CLASS, mCls);
    }

    public static boolean hasTurbineSignature(Object def) {
        if (!isGenerator(def)) return false;
        ResourceLocation id = getMachineId(def);
        if (id != null && (CompatGregtechCombustion.isCombustionEngine(id)
                || CompatGregtechCombustion.isSingleblockCombustionGenerator(id))) {
            return false;
        }
        Class<?> mCls = getMachineClass(def);
        if (isCombustionMachineClass(mCls)) return false;
        if (isLargeTurbineClass(mCls) || isITurbineClass(mCls)) return true;
        if (tooltipLines(read(PAGINATED_TOOLTIPS_FIELD, def)).stream()
                .anyMatch(line -> tooltipArgs(line, TURBINE_EFFICIENCY_KEY) != null)) {
            return true;
        }
        String modName = getRecipeModifierName(def);
        if (modName != null && modName.toUpperCase(Locale.ROOT).contains("TURBINE")) return true;
        return id != null && CoreCatalogMultiblocks.getAllTurbineControllers().contains(id);
    }

    public static boolean isSteamMachine(Object def) {
        if (def == null) return false;
        Class<?> mCls = getMachineClass(def);
        for (Class<?> steamCls : STEAM_MACHINE_CLASSES) {
            if (isSub(steamCls, mCls) || steamCls.isInstance(def)) return true;
        }
        for (Object mod : getRecipeModifiers(def)) {
            String name = getRecipeModifierName(mod);
            if (name != null && name.contains("STEAM")) return true;
        }
        return false;
    }

    public static List<Object> getRecipeTypes(Object def) {
        List<Object> list = new ArrayList<>();
        Object[] array = invokeMethodQuietly(GET_RECIPE_TYPES_METHOD, def, Object[].class);
        if (array != null) Collections.addAll(list, array);
        if (list.isEmpty()) {
            Object single = invokeMethodQuietly(GET_RECIPE_TYPE_METHOD, def, Object.class);
            if (single != null) list.add(single);
        }
        return list;
    }

    public static boolean isMultiblockDefinition(Object def) {
        return (MULTIBLOCK_DEF_CLASS != null && MULTIBLOCK_DEF_CLASS.isInstance(def))
                || Boolean.TRUE.equals(invokeMethodQuietly(IS_MULTIBLOCK_METHOD, def, Boolean.class));
    }

    public static List<Object> getRecipeModifiers(Object def) {
        List<Object> result = new ArrayList<>();
        if (def == null) return result;
        Object rawMod = invokeMethodQuietly(GET_RECIPE_MODIFIER_METHOD, def, Object.class);
        if (rawMod == null) rawMod = invokeMethodQuietly(GET_RECIPE_MODIFIERS_METHOD, def, Object.class);
        if (rawMod == null) {
            Method m = findMethod(def.getClass(), "getRecipeModifier");
            if (m == null) m = findMethod(def.getClass(), "getRecipeModifiers");
            rawMod = invokeMethodQuietly(m, def, Object.class);
        }
        if (rawMod == null) rawMod = fieldValue(def, "recipeModifier");
        flattenRecipeModifiers(rawMod, result);
        return result;
    }

    /** Unpacks arrays, lists and combined modifiers (a {@code modifiers} method or field) into single modifiers. */
    private static void flattenRecipeModifiers(Object modifier, List<Object> collector) {
        if (modifier == null) return;
        if (modifier instanceof Object[] arr) modifier = Arrays.asList(arr);
        if (modifier instanceof Iterable<?> iterable) {
            for (Object m : iterable) flattenRecipeModifiers(m, collector);
            return;
        }
        Object inner = call(modifier, "modifiers");
        if (inner == null || inner == modifier) inner = fieldValue(modifier, "modifiers");
        if (inner != null && inner != modifier) flattenRecipeModifiers(inner, collector);
        else collector.add(modifier);
    }

    public static String getRecipeModifierName(Object modifier) {
        if (modifier == null) return null;
        String name = RECIPE_MODIFIER_NAMES.get(modifier);
        if (name != null) return name;
        String starTName = CompatStarTech.Reflection.getRecipeModifierName(modifier);
        if (starTName != null) return starTName;
        Object id = call(modifier, "getId");
        if (id == null) id = fieldValue(modifier, "id");
        if (id != null) return id.toString().toUpperCase(Locale.ROOT);
        Object delegate = fieldValue(modifier, "delegate");
        return delegate != null && delegate != modifier ? getRecipeModifierName(delegate) : null;
    }

    public static boolean isMultiblockClass(Class<?> cls) {
        return MULTIBLOCK_MACHINE_CLASSES.stream().anyMatch(mb -> isSub(mb, cls));
    }

    public static boolean isCoilWorkableClass(Class<?> cls) {
        return isSub(COIL_WORKABLE_CLASS, cls);
    }

    public static boolean isLargeTurbineClass(Class<?> cls) {
        return isSub(LARGE_TURBINE_CLASS, cls);
    }

    public static boolean isITurbineClass(Class<?> cls) {
        return isSub(I_TURBINE_CLASS, cls);
    }

    public static boolean isMufflerMachineClass(Class<?> cls) {
        return isSub(MUFFLER_PART_CLASS, cls);
    }

    public static boolean isMaintenanceMachineClass(Class<?> cls) {
        return isSub(MAINTENANCE_HATCH_CLASS, cls);
    }

    public static boolean isConfigurableMaintenanceMachineClass(Class<?> cls) {
        return isSub(CONFIGURABLE_MAINT_HATCH_CLASS, cls);
    }

    public static int getDefaultParallel(Object def) {
        if (def == null) return 1;
        for (String mName : new String[]{"getParallelAmount", "getSteamParallel", "getBaseParallel", "getParallels", "getParallelCount", "getDefaultParallel"}) {
            if (call(def, mName) instanceof Number num && num.intValue() > 1) return num.intValue();
        }
        return 1;
    }

    public static double getSteamDrainRate(Object def) {
        if (def == null) return 64.0;
        for (String mName : new String[]{"getSteamDrainRate", "getSteamDrain", "getSteamConsumption", "getSteamPerTick", "getSteamRate", "getBaseSteamRate", "getConversionRate"}) {
            if (call(def, mName) instanceof Number num && num.doubleValue() > 0) return num.doubleValue();
        }
        return 64.0;
    }

    public static Object getBlockMachineDefinition(net.minecraft.world.level.block.Block block) {
        if (block == null) return null;
        try {
            return block.getClass().getMethod("getDefinition").invoke(block);
        } catch (Throwable e) {
            return null;
        }
    }

    private static boolean isSub(Class<?> base, Class<?> cls) {
        return base != null && cls != null && base.isAssignableFrom(cls);
    }

    private static Class<?> loadClass(String className) {
        try {
            return Class.forName(className);
        } catch (Throwable e) {
            return null;
        }
    }

    private static Class<?> firstClass(String... names) {
        for (String n : names) {
            Class<?> c = loadClass(n);
            if (c != null) return c;
        }
        return null;
    }

    private static List<Class<?>> loadClasses(String... names) {
        return Arrays.stream(names).map(CompatGregtechReflection::loadClass).filter(Objects::nonNull).toList();
    }

    private static Method findMethod(Class<?> targetClass, String methodName) {
        if (targetClass == null) return null;
        String key = targetClass.getName() + "#" + methodName;
        Method cached = METHOD_CACHE.get(key);
        if (cached != null) return cached;
        for (Class<?> c = targetClass; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(methodName);
                m.setAccessible(true);
                METHOD_CACHE.put(key, m);
                return m;
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable e) {
                break;
            }
        }
        return null;
    }

    public static Field findField(Class<?> targetClass, String fieldName) {
        if (targetClass == null || fieldName == null) return null;
        for (Class<?> c = targetClass; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {}
        }
        return null;
    }

    /** Calls a no-argument method found by name on the object or its superclasses; null if missing or failing. */
    private static Object call(Object target, String methodName) {
        return invokeMethodQuietly(findMethod(target.getClass(), methodName), target, Object.class);
    }

    private static Object fieldValue(Object target, String fieldName) {
        try {
            return read(findField(target.getClass(), fieldName), target);
        } catch (Throwable e) {
            return null;
        }
    }

    private static Object read(Field field, Object target) {
        try {
            return field == null ? null : field.get(target);
        } catch (Throwable e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T invokeMethodQuietly(Method method, Object target, Class<T> returnType) {
        if (method == null || target == null) return null;
        try {
            Object result = method.invoke(target);
            if (returnType.isInstance(result)) return (T) result;
        } catch (Throwable ignored) {}
        return null;
    }
}
