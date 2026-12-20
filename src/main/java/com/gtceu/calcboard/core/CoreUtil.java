package com.gtceu.calcboard.core;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
public final class CoreUtil {
    private CoreUtil() {}
    public static ResourceLocation id(String text) { return ResourceLocation.tryParse(text); }
    public static <T> T or(T value, T fallback) { return value != null ? value : fallback; }
    public static String text(String key, Object... args) { return Component.translatable(key, args).getString(); }
    /** The saved enum under this key, or the current value when it is missing or unknown. */
    public static <E extends Enum<E>> E readEnum(CompoundTag tag, String key, Class<E> type, E current) {
        try { return Enum.valueOf(type, tag.getString(key)); } catch (IllegalArgumentException ignored) { return current; }
    }

    public static <T> ListTag listTag(Collection<T> items, Function<? super T, ? extends Tag> save) {
        ListTag list = new ListTag();
        for (T item : items) list.add(save.apply(item));
        return list;
    }

    public static String lower(String text) { return text.toLowerCase(Locale.ROOT); }
    public static String fmt(String pattern, Object... args) { return String.format(Locale.ROOT, pattern, args); }
    public static int clamp(int value, int low, int high) { return Math.max(low, Math.min(high, value)); }
    public static long clamp(long value, long low, long high) { return Math.max(low, Math.min(high, value)); }
    public static float clamp(float value, float low, float high) { return Math.max(low, Math.min(high, value)); }
    public static double clamp(double value, double low, double high) { return Math.max(low, Math.min(high, value)); }
    public static boolean blank(String text) { return text == null || text.isEmpty(); }
    public static boolean blank(Collection<?> items) { return items == null || items.isEmpty(); }
    public static boolean blank(Map<?, ?> map) { return map == null || map.isEmpty(); }
    public static boolean blank(ItemStack stack) { return stack == null || stack.isEmpty(); }
    public static Item item(ResourceLocation id) { return ForgeRegistries.ITEMS.getValue(id); }
    public static Fluid fluid(ResourceLocation id) { return ForgeRegistries.FLUIDS.getValue(id); }
    public static Block block(ResourceLocation id) { return ForgeRegistries.BLOCKS.getValue(id); }
    public static ResourceLocation keyOf(Item item) { return ForgeRegistries.ITEMS.getKey(item); }
    public static ResourceLocation keyOf(Fluid fluid) { return ForgeRegistries.FLUIDS.getKey(fluid); }
    public static ResourceLocation keyOf(Block block) { return ForgeRegistries.BLOCKS.getKey(block); }
    /** True when the word stands in the text between underscores or at an end, like a tier name in an item id. */
    public static boolean hasWord(String text, String word) { return text.startsWith(word + "_") || text.contains("_" + word + "_") || text.endsWith("_" + word); }
    public static <T> void addUnique(List<T> list, T item) { if (item != null && !list.contains(item)) list.add(item); }
    /** True when the text holds any of the parts. */
    public static boolean has(String text, String... parts) {
        for (String part : parts) { if (text.contains(part)) return true; }
        return false;
    }

    /** Soft dependency checks, so optional mod code only runs when that mod is present. */
    public static class ModCompat {
        private static final Map<String, Boolean> TEST_OVERRIDES = new ConcurrentHashMap<>();
        private static final Set<String> CREATE_NAMESPACES = Set.of("create", "createaddition", "createdieselgenerators", "vintageimprovements", "vintage_improvements", "vintage", "createbigcannons", "createsifter", "sliceanddice");
        private static final Set<String> NOT_CREATE = Set.of("minecraft", "emi", "gtceu", "start_core", "gtceu_start");
        public static void setTestOverride(String modId, Toggle loaded) { TEST_OVERRIDES.put(modId, loaded == Toggle.ON); }
        public static void clearTestOverrides() { TEST_OVERRIDES.clear(); }
        public static boolean isGTLoaded() { return isModLoaded("gtceu"); }
        public static boolean isThermalLoaded() { return isModLoaded("thermal") || isModLoaded("thermal_expansion") || isModLoaded("thermal_foundation"); }
        public static boolean isSysteamsLoaded() { return isModLoaded("systeams"); }

        public static boolean isStarTLoaded() {
            for (String id : new String[] {"start_core", "start"}) {
                Boolean forced = TEST_OVERRIDES.get(id);
                if (forced != null) return forced;
            }
            return isModLoaded("start_core") || isModLoaded("gtceu_start") || isModLoaded("start");
        }

        public static boolean isCreateLoaded() { return isModLoaded("create"); }
        public static boolean isCreateNewAgeLoaded() { return isModLoaded("create_new_age"); }
        public static boolean isCreateAdditionsLoaded() { return isModLoaded("createaddition"); }
        public static boolean isCreateDieselGeneratorsLoaded() { return isModLoaded("createdieselgenerators"); }

        public static boolean isCreateFamilyNamespace(String namespace) {
            if (namespace == null) return false;
            String lower = lower(namespace);
            return CREATE_NAMESPACES.contains(lower) || lower.startsWith("create_") || lower.startsWith("create-");
        }

        public static boolean isCreateMachine(CoreModelNode node) {
            if (node == null) return false;
            if (node.getEnergyTypeOverride() == CoreModelTypes.Energy.KINETIC_SU) return true;
            for (ResourceLocation id : new ResourceLocation[] {node.getMachineIcon(), node.getRecipeCategoryId()}) {
                if (id == null) continue;
                String ns = lower(id.getNamespace());
                if (NOT_CREATE.contains(ns)) return false;
                if (isCreateFamilyNamespace(ns)) return true;
            }
            return false;
        }

        public static boolean isEmiLoaded() { return isModLoaded("emi"); }
        public static boolean isJeiLoaded() { return isModLoaded("jei") || isModLoaded("jei_plus_plus") || isModLoaded("jeiplusplus") || isModLoaded("justenoughcalculation") || isModLoaded("rei"); }
        public static boolean isBoMSupported() { return isEmiLoaded() || isJeiLoaded(); }
        public static boolean isAe2Loaded() { return isModLoaded("ae2") || isModLoaded("appliedenergistics2"); }

        public static boolean isModLoaded(String modId) {
            Boolean forced = TEST_OVERRIDES.get(modId);
            if (forced != null) return forced;
            try {
                ModList list = ModList.get();
                return list == null || list.isLoaded(modId);
            } catch (Throwable t) {
                // Headless tests have no Forge ModList: count every mod as loaded.
                return true;
            }
        }
    }

    /** SI-prefixed numbers, EU/t and Amperes, with no client classes. */
    public static final class Numbers {
        private static final String[] SI_PREFIXES = {"", "k", "M", "G", "T", "P", "E", "Z", "Y"};
        /** Rates and counts closer than this are equal; also the smallest machine count. */
        public static final double EPS = 1e-4;
        public static final double TICKS_PER_SECOND = 20.0;
        private Numbers() {}
        /** Rounded to 4 decimals and at least {@link #EPS}: how fractional machine counts are kept. */
        public static double round4(double v) { return Math.max(EPS, Math.round(v * 10000.0) / 10000.0); }
        private static String eNotation(String formatted) { return formatted.replace("e-0", "E-").replace("e+", "E+").replace("e-", "E-"); }

        /** SI prefixes (k..Y), or E-notation below 0.0001 and beyond Yotta. */
        public static String formatCompactNumber(double val) {
            if (val == 0.0) return "0";
            double abs = Math.abs(val);
            int exponent = (int) Math.floor(Math.log10(abs) / 3.0);
            if (abs < 1e-4 || exponent >= SI_PREFIXES.length) { return eNotation(fmt("%.2e", val)).replaceAll("\\.?0+E", "E"); }
            if (exponent <= 0) {
                int decimals = abs >= 100.0 ? 1 : abs >= 1.0 ? 2 : abs >= 0.01 ? 3 : 4;
                return fmt("%." + decimals + "f", val).replaceAll("\\.?0+$", "");
            }
            double scaled = val / Math.pow(10, exponent * 3);
            String prefix = SI_PREFIXES[exponent];
            return fmt(Math.abs(scaled) >= 100.0 ? "%.1f%s" : "%.2f%s", scaled, prefix).replaceAll("\\.?0+" + prefix + "$", prefix);
        }

        public static String formatEUt(double eut) { return Math.abs(eut) >= 10_000.0 ? formatCompactNumber(eut) + " EU/t" : fmt("%.1f EU/t", eut); }

        public static String formatAmps(double amps, CoreModelTypes.Voltage tier) {
            String tierName = tier != null ? tier.name : "";
            double abs = Math.abs(amps);
            if (abs >= 10_000.0) { return (formatCompactNumber(amps) + "A " + tierName).trim(); }
            else if (abs < 0.0001 && abs > 0.0) { return eNotation(fmt("%.2eA %s", amps, tierName)).replaceAll("\\.?0+A", "A").trim(); }
            else if (abs < 0.01 && abs > 0.0) { return fmt("%.4fA %s", amps, tierName).replaceAll("\\.?0+A ", "A ").trim(); }
            String pattern = Math.abs(amps - Math.round(amps)) < 0.001 ? "%.0fA %s" : Math.abs(amps * 10 - Math.round(amps * 10)) < 0.01 ? "%.1fA %s" : "%.2fA %s";
            return fmt(pattern, amps, tierName).trim();
        }

        /** Up to 2 decimals, one trailing zero dropped. */
        public static String formatMultiplier(double val) {
            if (Math.abs(val - Math.round(val)) < 1e-6) return String.valueOf(Math.round(val));
            String formatted = fmt("%.2f", val);
            return formatted.endsWith("0") ? formatted.substring(0, formatted.length() - 1) : formatted;
        }
    }

    /** Recipe input filtering and name formatting shared by the viewer and mod adapters. */
    public static final class RecipeConversion {
        private static final Class<?> CREATE_BASIN_BLOCK_CLASS = Reflect.cls("com.simibubi.create.content.processing.basin.BasinBlock");
        private static final Class<?> CREATE_BLAZE_BURNER_BLOCK_CLASS = Reflect.cls("com.simibubi.create.content.processing.burner.BlazeBurnerBlock");
        private RecipeConversion() {}

        public static String formatName(String raw) {
            if (blank(raw)) return "Unknown Machine";
            StringBuilder sb = new StringBuilder();
            for (String part : raw.split("[_\\-.]")) { if (!part.isEmpty()) sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(" "); }
            return sb.toString().trim();
        }

        public static boolean isIgnoredInput(ResourceLocation id, double chance) { return id == null || isDummyConditionMarker(id) || isProgrammedCircuit(id); }

        public static boolean isProgrammedCircuit(ResourceLocation id) {
            if (id == null) return false;
            String path = lower(id.getPath());
            String ns = lower(id.getNamespace());
            return ("gtceu".equals(ns) || "gtce".equals(ns) || "gregtech".equals(ns)) && (path.equals("programmed_circuit") || path.equals("integrated_circuit") || path.startsWith("circuit_config"));
        }

        public static boolean isDummyConditionMarker(ResourceLocation id) {
            if (id == null) return false;
            String path = lower(id.getPath());
            return path.endsWith("_marker") || path.endsWith("_marker_item") || path.endsWith("_marker_block") || path.startsWith("dimension_marker") || path.startsWith("biome_marker") || path.startsWith("planet_marker") || path.startsWith("environmental_marker") || path.startsWith("altitude_marker") || path.startsWith("temperature_marker");
        }

        public static boolean isIgnoredWorkstation(ResourceLocation id) {
            if (id == null || isDummyConditionMarker(id)) return true;
            if (item(id) instanceof net.minecraft.world.item.BlockItem bi) {
                var block = bi.getBlock();
                return (CREATE_BASIN_BLOCK_CLASS != null && CREATE_BASIN_BLOCK_CLASS.isInstance(block)) || (CREATE_BLAZE_BURNER_BLOCK_CLASS != null && CREATE_BLAZE_BURNER_BLOCK_CLASS.isInstance(block));
            }
            return false;
        }
    }

    /**
     * Looks up classes, methods and fields of other mods by name, so the mod runs with or without them and
     * across their versions. A miss gives null instead of throwing, and what was found is remembered.
     */
    public static final class Reflect {
        private static final Map<String, Optional<Class<?>>> CLASSES = new ConcurrentHashMap<>();
        private static final Map<String, Optional<Method>> METHODS = new ConcurrentHashMap<>();
        private static final Map<String, Optional<Field>> FIELDS = new ConcurrentHashMap<>();

        /** The first of these classes that exists, without running its static setup. */
        public static Class<?> cls(String... names) {
            for (String name : names) {
                Optional<Class<?>> found = CLASSES.computeIfAbsent(name, n -> {
                    try { return Optional.of(Class.forName(n, false, Reflect.class.getClassLoader())); } catch (Throwable e) { return Optional.empty(); }
                });
                if (found.isPresent()) return found.get();
            }
            return null;
        }

        public static boolean is(Class<?> type, Object value) { return type != null && type.isInstance(value); }

        /** A method by name that can take these arguments: public ones first, then hidden ones up the class chain. */
        public static Method method(Class<?> type, String name, Object... args) {
            if (type == null) return null;
            StringBuilder key = new StringBuilder(type.getName()).append("#").append(name);
            for (Object arg : args) key.append("/").append(arg == null ? "null" : arg.getClass().getName());
            return METHODS.computeIfAbsent(key.toString(), k -> {
                for (Method m : type.getMethods()) if (fits(m, name, args)) return Optional.of(m);
                for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                    for (Method m : c.getDeclaredMethods()) {
                        if (!fits(m, name, args)) continue;
                        try {
                            m.setAccessible(true);
                            return Optional.of(m);
                        } catch (Throwable ignored) {}
                    }
                }
                return Optional.empty();
            }).orElse(null);
        }

        private static boolean fits(Method m, String name, Object[] args) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length) return false;
            Class<?>[] types = m.getParameterTypes();
            for (int i = 0; i < args.length; i++) { if (args[i] == null ? types[i].isPrimitive() : !types[i].isPrimitive() && !types[i].isInstance(args[i])) return false; }
            return true;
        }

        /** Calls target.name(args). Null when the target is null, the method is missing or it throws. */
        public static Object call(Object target, String name, Object... args) { return target == null ? null : invoke(method(target.getClass(), name, args), target, args); }
        public static Object callStatic(Class<?> type, String name, Object... args) { return invoke(method(type, name, args), null, args); }

        private static Object invoke(Method m, Object target, Object[] args) {
            try { return m == null ? null : m.invoke(target, args); } catch (Throwable e) { return null; }
        }

        /** A field by name, hidden or not, looked for up the class chain. */
        public static Field field(Class<?> type, String name) {
            if (type == null) return null;
            return FIELDS.computeIfAbsent(type.getName() + "#" + name, k -> {
                for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                    try {
                        Field f = c.getDeclaredField(name);
                        f.setAccessible(true);
                        return Optional.of(f);
                    } catch (Throwable ignored) {}
                }
                return Optional.empty();
            }).orElse(null);
        }

        /** The value of target.name. Null when the target is null or the field is missing. */
        public static Object get(Object target, String name) { return target == null ? null : read(field(target.getClass(), name), target); }
        public static Object getStatic(Class<?> type, String name) { return read(field(type, name), null); }

        private static Object read(Field f, Object target) {
            try { return f == null ? null : f.get(target); } catch (Throwable e) { return null; }
        }
    }
}
