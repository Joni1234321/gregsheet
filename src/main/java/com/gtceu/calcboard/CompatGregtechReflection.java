package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreModelTypes.Voltage;
import com.gtceu.calcboard.CoreUtil.Reflect;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.*;
import java.util.*;

public final class CompatGregtechReflection {

    private static final String GT = "com.gregtechceu.gtceu.";
    private static final String BASE_PRODUCTION_KEY = "gtceu.universal.tooltip.base_production_eut";
    private static final String TURBINE_EFFICIENCY_KEY = "gtceu.multiblock.turbine.efficiency_tooltip";

    private static final Class<?> MULTIBLOCK_DEF_CLASS = Reflect.cls(GT + "api.machine.MultiblockMachineDefinition");
    /** The class isGenerator and the generator field are read on: the multiblock definition, else any machine definition. */
    private static final Class<?> GENERATOR_DEF_CLASS = Reflect.cls(GT + "api.machine.MultiblockMachineDefinition", GT + "api.machine.MachineDefinition");
    private static final List<Class<?>> MULTIBLOCK_MACHINE_CLASSES = classes(
            GT + "api.machine.feature.multiblock.IMultiController",
            GT + "api.machine.multiblock.WorkableElectricMultiblockMachine",
            GT + "api.machine.multiblock.WorkableMultiblockMachine",
            GT + "api.machine.multiblock.MultiblockControllerMachine",
            GT + "api.machine.feature.multiblock.IMultiMachine",
            GT + "api.machine.MultiblockMachine",
            GT + "api.machine.multiblock.MultiblockMachine",
            GT + "api.machine.IMultiblockMachine");
    private static final List<Class<?>> STEAM_MACHINE_CLASSES = classes(
            GT + "common.machine.multiblock.steam.SteamParallelMultiblockMachine",
            GT + "api.machine.steam.SteamWorkableTieredMachine",
            GT + "api.machine.steam.SteamProgressMachine",
            GT + "api.machine.steam.SteamMinerMachine",
            GT + "api.machine.steam.SteamBoilerMachine");
    private static final Class<?> COIL_WORKABLE_CLASS = Reflect.cls(
            GT + "api.machine.multiblock.CoilWorkableElectricMultiblockMachine",
            GT + "common.machine.multiblock.electric.CoilWorkableElectricMultiblockMachine");
    private static final Class<?> LARGE_TURBINE_CLASS = Reflect.cls(GT + "common.machine.multiblock.generator.LargeTurbineMachine");
    private static final Class<?> I_TURBINE_CLASS = Reflect.cls(GT + "api.machine.feature.multiblock.ITurbineMachine");
    private static final Class<?> LARGE_COMBUSTION_ENGINE_CLASS = Reflect.cls(GT + "common.machine.multiblock.generator.LargeCombustionEngineMachine");
    private static final Class<?> MUFFLER_PART_CLASS = Reflect.cls(
            GT + "common.machine.multiblock.part.MufflerPartMachine",
            GT + "common.machine.multiblock.part.MufflerHatchPartMachine");
    private static final Class<?> MAINTENANCE_HATCH_CLASS = Reflect.cls(GT + "common.machine.multiblock.part.MaintenanceHatchPartMachine");
    private static final Class<?> CONFIGURABLE_MAINT_HATCH_CLASS = Reflect.cls(GT + "common.machine.multiblock.part.ConfigurableMaintenanceHatchPartMachine");
    private static final Class<?> GT_REGISTRIES = Reflect.cls(GT + "api.registry.GTRegistries");

    /** GTRecipeModifiers' constants by object, named after their field. */
    private static final Map<Object, String> RECIPE_MODIFIER_NAMES = new IdentityHashMap<>();

    static {
        Class<?> modifiers = Reflect.cls(GT + "common.data.GTRecipeModifiers");
        if (modifiers != null) {
            for (Field f : modifiers.getFields()) {
                Object mod = Reflect.getStatic(modifiers, f.getName());
                if (mod != null) RECIPE_MODIFIER_NAMES.put(mod, f.getName().toUpperCase(Locale.ROOT));
            }
        }
    }

    private CompatGregtechReflection() {}

    private static List<Class<?>> classes(String... names) {
        return Arrays.stream(names).<Class<?>>map(Reflect::cls).filter(Objects::nonNull).toList();
    }

    private static Object registry() {
        return Reflect.getStatic(GT_REGISTRIES, "MACHINES");
    }

    public static Iterable<?> getMachinesRegistryIterable() {
        return Reflect.call(registry(), "values") instanceof Iterable<?> it ? it : null;
    }

    /**
     * The registry's get(ResourceLocation), else get(Object). Looked up by hand because both can take an id,
     * and Reflect.call picks by argument count only.
     */
    private static Method registryGet;

    public static Object getMachineDefinition(ResourceLocation id) {
        Object registry = registry();
        if (id == null || registry == null) return null;
        if (registryGet == null) {
            for (Class<?> param : new Class<?>[]{ResourceLocation.class, Object.class}) {
                try {
                    registryGet = registry.getClass().getMethod("get", param);
                    break;
                } catch (NoSuchMethodException ignored) {}
            }
        }
        try {
            return registryGet == null ? null : registryGet.invoke(registry, id);
        } catch (Throwable e) {
            return null;
        }
    }

    public static ResourceLocation getMachineId(Object def) {
        return Reflect.call(def, "getId") instanceof ResourceLocation id ? id : null;
    }

    public static Class<?> getMachineClass(Object def) {
        return Reflect.call(def, "getMachineClass") instanceof Class<?> c ? c : null;
    }

    public static Voltage getMachineTier(Object def) {
        Object val = Reflect.call(def, "getTier");
        if (val instanceof Number num) {
            int idx = num.intValue();
            return idx > 0 && idx < Voltage.values().length ? Voltage.values()[idx] : null;
        }
        if (val instanceof Enum<?> en) {
            try {
                Voltage parsed = Voltage.valueOf(en.name());
                return parsed != Voltage.ULV ? parsed : null;
            } catch (IllegalArgumentException ignored) {}
        }
        return null;
    }

    public record TurbineSpecs(Voltage tier, double baseEnergy) {}

    /** Tier and base EU/t of a large turbine: tooltips first, then the machine tier, then the catalog by id and recipe type, then the name. */
    public static TurbineSpecs deductTurbineSpecs(Object def) {
        if (def == null) return new TurbineSpecs(Voltage.HV, 1024.0);

        Object raw = Reflect.call(def, "getPaginatedTooltips");
        if (raw == null) raw = Reflect.get(def, "paginatedTooltips");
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
        if (base <= 0.0) base = tier.voltage * 2L;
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
        if (!Reflect.is(GENERATOR_DEF_CLASS, def)) return false;
        if (Reflect.call(def, "isGenerator") instanceof Boolean b) return b;
        return Reflect.get(def, "generator") instanceof Boolean b && b;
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
        if (tooltipLines(Reflect.get(def, "paginatedTooltips")).stream()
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
        if (Reflect.call(def, "getRecipeTypes") instanceof Object[] array) Collections.addAll(list, array);
        if (list.isEmpty()) {
            Object single = Reflect.call(def, "getRecipeType");
            if (single != null) list.add(single);
        }
        return list;
    }

    public static boolean isMultiblockDefinition(Object def) {
        return Reflect.is(MULTIBLOCK_DEF_CLASS, def) || Boolean.TRUE.equals(Reflect.call(def, "isMultiblock"));
    }

    public static List<Object> getRecipeModifiers(Object def) {
        List<Object> result = new ArrayList<>();
        Object rawMod = Reflect.call(def, "getRecipeModifier");
        if (rawMod == null) rawMod = Reflect.call(def, "getRecipeModifiers");
        if (rawMod == null) rawMod = Reflect.get(def, "recipeModifier");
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
        Object inner = Reflect.call(modifier, "modifiers");
        if (inner == null || inner == modifier) inner = Reflect.get(modifier, "modifiers");
        if (inner != null && inner != modifier) flattenRecipeModifiers(inner, collector);
        else collector.add(modifier);
    }

    public static String getRecipeModifierName(Object modifier) {
        if (modifier == null) return null;
        String name = RECIPE_MODIFIER_NAMES.get(modifier);
        if (name != null) return name;
        String starTName = CompatStarTech.Reflection.getRecipeModifierName(modifier);
        if (starTName != null) return starTName;
        Object id = Reflect.call(modifier, "getId");
        if (id == null) id = Reflect.get(modifier, "id");
        if (id != null) return id.toString().toUpperCase(Locale.ROOT);
        Object delegate = Reflect.get(modifier, "delegate");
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
        for (String mName : new String[]{"getParallelAmount", "getSteamParallel", "getBaseParallel", "getParallels", "getParallelCount", "getDefaultParallel"}) {
            if (Reflect.call(def, mName) instanceof Number num && num.intValue() > 1) return num.intValue();
        }
        return 1;
    }

    public static double getSteamDrainRate(Object def) {
        for (String mName : new String[]{"getSteamDrainRate", "getSteamDrain", "getSteamConsumption", "getSteamPerTick", "getSteamRate", "getBaseSteamRate", "getConversionRate"}) {
            if (Reflect.call(def, mName) instanceof Number num && num.doubleValue() > 0) return num.doubleValue();
        }
        return 64.0;
    }

    public static Object getBlockMachineDefinition(net.minecraft.world.level.block.Block block) {
        return Reflect.call(block, "getDefinition");
    }

    private static boolean isSub(Class<?> base, Class<?> cls) {
        return base != null && cls != null && base.isAssignableFrom(cls);
    }

    public static Field findField(Class<?> targetClass, String fieldName) {
        return Reflect.field(targetClass, fieldName);
    }
}
