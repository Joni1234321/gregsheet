package com.gtceu.calcboard;

import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

public final class CoreUtil {
    private CoreUtil() {}

    /**
     * Utility helper that provides soft dependency checks to isolate optional mod integrations
     * and prevent ClassNotFoundExceptions or unexpected crashes when optional mods are absent.
     */
    public static class ModCompat {

        private static final java.util.Map<String, Boolean> TEST_OVERRIDES = new java.util.concurrent.ConcurrentHashMap<>();

        public static void setTestOverride(String modId, boolean loaded) {
            TEST_OVERRIDES.put(modId, loaded);
        }

        public static void clearTestOverrides() {
            TEST_OVERRIDES.clear();
        }

        public static boolean isGTLoaded() {
            return isModLoaded("gtceu");
        }

        public static boolean isThermalLoaded() {
            return isModLoaded("thermal") || isModLoaded("thermal_expansion") || isModLoaded("thermal_foundation");
        }

        public static boolean isSysteamsLoaded() {
            return isModLoaded("systeams");
        }

        public static boolean isStarTLoaded() {
            if (TEST_OVERRIDES.containsKey("start_core")) {
                return Boolean.TRUE.equals(TEST_OVERRIDES.get("start_core"));
            }
            if (TEST_OVERRIDES.containsKey("start")) {
                return Boolean.TRUE.equals(TEST_OVERRIDES.get("start"));
            }
            return isModLoaded("start_core") || isModLoaded("gtceu_start") || isModLoaded("start");
        }

        public static boolean isCreateLoaded() {
            return isModLoaded("create");
        }

        public static boolean isCreateNewAgeLoaded() {
            return isModLoaded("create_new_age");
        }

        public static boolean isCreateAdditionsLoaded() {
            return isModLoaded("createaddition");
        }

        public static boolean isCreateDieselGeneratorsLoaded() {
            return isModLoaded("createdieselgenerators");
        }

        public static boolean isCreateFamilyNamespace(String namespace) {
            if (namespace == null) return false;
            String lower = namespace.toLowerCase(java.util.Locale.ROOT);
            return lower.equals("create")
                    || lower.equals("createaddition")
                    || lower.equals("create_new_age")
                    || lower.equals("createdieselgenerators")
                    || lower.equals("vintageimprovements")
                    || lower.equals("vintage_improvements")
                    || lower.equals("create_vintage_improvements")
                    || lower.equals("vintage")
                    || lower.equals("create_enchantment_industry")
                    || lower.equals("create_dd")
                    || lower.equals("createbigcannons")
                    || lower.equals("create_sa")
                    || lower.equals("create_connected")
                    || lower.equals("createsifter")
                    || lower.equals("sliceanddice")
                    || lower.startsWith("create_")
                    || lower.startsWith("create-");
        }

        public static boolean isCreateMachine(CoreModelNode node) {
            if (node == null) return false;
            if (node.getEnergyTypeOverride() == com.gtceu.calcboard.CoreModelTypes.Energy.KINETIC_SU) return true;
            if (node.getMachineIcon() != null) {
                String ns = node.getMachineIcon().getNamespace().toLowerCase(java.util.Locale.ROOT);
                if (ns.equals("minecraft") || ns.equals("emi") || ns.equals("gtceu") || ns.equals("start_core") || ns.equals("gtceu_start")) {
                    return false;
                }
                if (isCreateFamilyNamespace(ns)) {
                    return true;
                }
            }
            if (node.getRecipeCategoryId() != null) {
                String ns = node.getRecipeCategoryId().getNamespace().toLowerCase(java.util.Locale.ROOT);
                if (ns.equals("minecraft") || ns.equals("emi") || ns.equals("gtceu") || ns.equals("start_core") || ns.equals("gtceu_start")) {
                    return false;
                }
                if (isCreateFamilyNamespace(ns)) {
                    return true;
                }
            }
            return false;
        }

        public static boolean isEmiLoaded() {
            return isModLoaded("emi");
        }

        public static boolean isJeiLoaded() {
            return isModLoaded("jei") || isModLoaded("jei_plus_plus") || isModLoaded("jeiplusplus") || isModLoaded("justenoughcalculation") || isModLoaded("rei");
        }

        public static boolean isRecipeViewerLoaded() {
            return isEmiLoaded() || isJeiLoaded();
        }

        public static boolean isBoMSupported() {
            return isRecipeViewerLoaded();
        }

        public static boolean isAe2Loaded() {
            return isModLoaded("ae2") || isModLoaded("appliedenergistics2");
        }

        public static boolean isModLoaded(String modId) {
            if (TEST_OVERRIDES.containsKey(modId)) {
                return Boolean.TRUE.equals(TEST_OVERRIDES.get(modId));
            }
            try {
                ModList list = ModList.get();
                if (list != null) {
                    return list.isLoaded(modId);
                }
                return true;
            } catch (Throwable t) {
                // In JUnit headless test environment without Forge ModList initialized, return true by default
                return true;
            }
        }
    }

    /**
     * Pure headless utility for formatting SI-prefixed numbers, EU/t values, and Amperes.
     * Safe for server/headless execution without any client or GUI class dependencies.
     */
    public static final class Numbers {

        private static final String[] SI_PREFIXES = {
            "", "k", "M", "G", "T", "P", "E", "Z", "Y"
        };

        private Numbers() {}

        /**
         * Formats any floating point value with standard SI prefixes (k, M, G, T, P, E, Z, Y)
         * or scientific E-notation if extremely small (< 0.0001) or large (> 10^27).
         */
        public static String formatCompactNumber(double val) {
            if (val == 0.0) return "0";
            double abs = Math.abs(val);

            // Scientific E-notation for extremely small numbers (< 0.0001)
            if (abs < 1e-4) {
                String formatted = String.format(Locale.ROOT, "%.2e", val);
                return formatted.replace("e-0", "E-").replace("e+", "E+").replace("e-", "E-")
                        .replaceAll("\\.?0+E", "E");
            }

            // Standard scaling based on 10^(3*exp)
            int exponent = (int) Math.floor(Math.log10(abs) / 3.0);
            if (exponent <= 0) {
                if (abs >= 100.0) {
                    return String.format(Locale.ROOT, "%.1f", val).replaceAll("\\.?0+$", "");
                } else if (abs >= 1.0) {
                    return String.format(Locale.ROOT, "%.2f", val).replaceAll("\\.?0+$", "");
                } else if (abs >= 0.01) {
                    return String.format(Locale.ROOT, "%.3f", val).replaceAll("\\.?0+$", "");
                } else {
                    return String.format(Locale.ROOT, "%.4f", val).replaceAll("\\.?0+$", "");
                }
            }

            // Scientific notation for numbers beyond Yotta (10^24)
            if (exponent >= SI_PREFIXES.length) {
                String formatted = String.format(Locale.ROOT, "%.2e", val);
                return formatted.replace("e-0", "E-").replace("e+", "E+").replace("e-", "E-")
                        .replaceAll("\\.?0+E", "E");
            }

            double scaled = val / Math.pow(10, exponent * 3);
            String prefix = SI_PREFIXES[exponent];

            if (Math.abs(scaled) >= 100.0) {
                return String.format(Locale.ROOT, "%.1f%s", scaled, prefix).replaceAll("\\.?0+" + prefix + "$", prefix);
            } else {
                return String.format(Locale.ROOT, "%.2f%s", scaled, prefix).replaceAll("\\.?0+" + prefix + "$", prefix);
            }
        }

        /**
         * Formats an EU/t power value (e.g. "32.0 EU/t", "128.0 EU/t", "1.5M EU/t").
         */
        public static String formatEUt(double eut) {
            double abs = Math.abs(eut);
            if (abs >= 10_000.0) {
                return formatCompactNumber(eut) + " EU/t";
            } else {
                return String.format(Locale.ROOT, "%.1f EU/t", eut);
            }
        }

        /**
         * Formats Amperes cleanly with SI prefixes for large currents or E-notation for small currents.
         */
        public static String formatAmps(double amps, CoreModelTypes.Voltage tier) {
            String tierName = tier != null ? tier.getName() : "";
            double abs = Math.abs(amps);

            if (abs >= 10_000.0) {
                return (formatCompactNumber(amps) + "A " + tierName).trim();
            } else if (abs < 0.0001 && abs > 0.0) {
                String formatted = String.format(Locale.ROOT, "%.2eA %s", amps, tierName);
                return formatted.replace("e-0", "E-").replace("e+", "E+").replace("e-", "E-")
                        .replaceAll("\\.?0+A", "A").trim();
            } else if (abs < 0.01 && abs > 0.0) {
                return String.format(Locale.ROOT, "%.4fA %s", amps, tierName).replaceAll("\\.?0+A ", "A ").trim();
            } else if (Math.abs(amps - Math.round(amps)) < 0.001) {
                return String.format(Locale.ROOT, "%.0fA %s", amps, tierName).trim();
            } else if (Math.abs(amps * 10 - Math.round(amps * 10)) < 0.01) {
                return String.format(Locale.ROOT, "%.1fA %s", amps, tierName).trim();
            } else {
                return String.format(Locale.ROOT, "%.2fA %s", amps, tierName).trim();
            }
        }

        /**
         * Formats multiplier values cleanly without trailing zeros, preserving up to 2 decimal places.
         */
        public static String formatMultiplier(double val) {
            if (Math.abs(val - Math.round(val)) < 1e-6) {
                return String.valueOf(Math.round(val));
            }
            String formatted = String.format(Locale.ROOT, "%.2f", val);
            if (formatted.endsWith("0")) {
                return formatted.substring(0, formatted.length() - 1);
            }
            return formatted;
        }
    }

    /**
     * Universal utility helper for recipe conversion, input filtering, and name formatting.
     * Decouples mod compatibility adapters and core domain from external recipe viewers.
     */
    public static final class RecipeConversion {

        private static final Class<?> CREATE_BASIN_BLOCK_CLASS;
        private static final Class<?> CREATE_BLAZE_BURNER_BLOCK_CLASS;

        static {
            Class<?> basinCls = null;
            Class<?> burnerCls = null;
            try {
                basinCls = Class.forName("com.simibubi.create.content.processing.basin.BasinBlock");
            } catch (Throwable ignored) {}
            try {
                burnerCls = Class.forName("com.simibubi.create.content.processing.burner.BlazeBurnerBlock");
            } catch (Throwable ignored) {}
            CREATE_BASIN_BLOCK_CLASS = basinCls;
            CREATE_BLAZE_BURNER_BLOCK_CLASS = burnerCls;
        }

        private RecipeConversion() {}

        public static String formatName(String raw) {
            if (raw == null || raw.isEmpty()) return "Unknown Machine";
            String[] parts = raw.split("[_\\-.]");
            StringBuilder sb = new StringBuilder();
            for (String part : parts) {
                if (!part.isEmpty()) {
                    sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(" ");
                }
            }
            return sb.toString().trim();
        }

        public static boolean isIgnoredInput(ResourceLocation id, double chance) {
            if (id == null) return true;
            if (isDummyConditionMarker(id)) return true;
            return isProgrammedCircuit(id);
        }

        public static boolean isProgrammedCircuit(ResourceLocation id) {
            if (id == null) return false;
            String path = id.getPath().toLowerCase(Locale.ROOT);
            String ns = id.getNamespace().toLowerCase(Locale.ROOT);
            return ("gtceu".equals(ns) || "gtce".equals(ns) || "gregtech".equals(ns))
                    && (path.equals("programmed_circuit") || path.equals("integrated_circuit") || path.startsWith("circuit_config"));
        }

        public static boolean isDummyConditionMarker(ResourceLocation id) {
            if (id == null) return false;
            String path = id.getPath().toLowerCase(Locale.ROOT);

            return path.endsWith("_marker") || path.endsWith("_marker_item") || path.endsWith("_marker_block")
                    || path.startsWith("dimension_marker") || path.startsWith("biome_marker")
                    || path.startsWith("planet_marker") || path.startsWith("environmental_marker")
                    || path.startsWith("altitude_marker") || path.startsWith("temperature_marker");
        }

        public static boolean isIgnoredWorkstation(ResourceLocation id) {
            if (id == null) return true;
            if (isDummyConditionMarker(id)) return true;
            try {
                net.minecraft.world.item.Item item = ForgeRegistries.ITEMS.getValue(id);
                if (item instanceof net.minecraft.world.item.BlockItem bi) {
                    net.minecraft.world.level.block.Block block = bi.getBlock();
                    if (CREATE_BASIN_BLOCK_CLASS != null && CREATE_BASIN_BLOCK_CLASS.isInstance(block)) {
                        return true;
                    }
                    if (CREATE_BLAZE_BURNER_BLOCK_CLASS != null && CREATE_BLAZE_BURNER_BLOCK_CLASS.isInstance(block)) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {}
            return false;
        }
    }
}
