package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

public final class CompatGregtechHardware {
    private CompatGregtechHardware() {}

    public static class Coils {

        private static final Map<String, CoilStats> STATS_CACHE = new ConcurrentHashMap<>();

        private static void registerCoil(String key, int temp, int pyro, int crack, int chemSpd, int chemEut, int smelterPar) {
            CoilStats stats = new CoilStats(temp, pyro, crack, chemSpd, chemEut, smelterPar);
            STATS_CACHE.put(key, stats);
            if (key.endsWith("_block")) {
                STATS_CACHE.put(key.substring(0, key.length() - "_block".length()), stats);
            } else {
                STATS_CACHE.put(key + "_block", stats);
            }
        }

        static {
            registerCoil("gtceu:cupronickel_coil_block", 1800, 100, 100, 75, 100, 16);
            registerCoil("gtceu:kanthal_coil_block", 2700, 100, 90, 100, 95, 32);
            registerCoil("gtceu:nichrome_coil_block", 3600, 150, 80, 125, 90, 64);
            registerCoil("gtceu:rtm_alloy_coil_block", 4500, 200, 70, 150, 85, 128);
            registerCoil("gtceu:hssg_coil_block", 5400, 250, 60, 175, 80, 256);
            registerCoil("gtceu:naquadah_coil_block", 7200, 300, 50, 200, 75, 2048);
            registerCoil("gtceu:trinium_coil_block", 9001, 350, 40, 225, 70, 4096);
            registerCoil("gtceu:tritanium_coil_block", 10800, 400, 30, 250, 65, 8192);
            registerCoil("kubejs:zalloy_coil_block", 13499, 450, 20, 275, 60, 4096);
            registerCoil("kubejs:magmada_alloy_coil_block", 16199, 500, 10, 300, 55, 8192);
            registerCoil("kubejs:abyssal_alloy_coil_block", 18888, 550, 7, 325, 50, 16384);
        }

        public record CoilStats(
                int temperature,
                int pyrolyseSpeedPercent,
                int crackingEnergyPercent,
                int chemicalSpeedPercent,
                int chemicalEnergyPercent,
                int smelterParallel
        ) {
            public static final CoilStats DEFAULT = new CoilStats(1800, 100, 100, 75, 100, 16);
        }

        public static boolean isHeatingCoil(ResourceLocation id) {
            if (id == null) return false;
            CoilStats stats = getCoilStats(id.toString());
            return stats != null && stats.temperature() > 0;
        }

        public static boolean isHeatingCoil(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return false;
            CoilStats stats = getCoilStats(stack);
            return stats != null && stats.temperature() > 0;
        }

        public static boolean isHeatingCoil(Block block) {
            if (block == null) return false;
            CoilStats stats = getCoilStats(block);
            return stats != null && stats.temperature() > 0;
        }

        public static CoilStats getCoilStats(ItemStack stack) {
            if (stack == null || stack.isEmpty()) {
                return null;
            }

            if (stack.getItem() instanceof BlockItem blockItem) {
                return getCoilStats(blockItem.getBlock());
            }

            return null;
        }

        public static CoilStats getCoilStats(Block block) {
            if (block == null) {
                return null;
            }

            CoilStats stats = extractStatsFromBlockObject(block);
            if (stats != null) {
                return stats;
            }

            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
            return id != null ? getCoilStats(id.toString()) : null;
        }

        public static CoilStats getCoilStats(String coilIdentifier) {
            if (coilIdentifier == null || coilIdentifier.isEmpty()) {
                return null;
            }

            String key = sanitizeCoilKey(coilIdentifier);
            if (STATS_CACHE.containsKey(key)) {
                return STATS_CACHE.get(key);
            }

            if (key.endsWith("_block")) {
                String withoutBlock = key.substring(0, key.length() - "_block".length());
                if (STATS_CACHE.containsKey(withoutBlock)) {
                    return STATS_CACHE.get(withoutBlock);
                }
            } else {
                String withBlock = key + "_block";
                if (STATS_CACHE.containsKey(withBlock)) {
                    return STATS_CACHE.get(withBlock);
                }
            }

            CoilStats computed = computeCoilStatsFromRegistry(key);
            if (computed != null) {
                STATS_CACHE.put(key, computed);
                return computed;
            }

            return null;
        }

        private static String sanitizeCoilKey(String identifier) {
            return identifier.toLowerCase().trim();
        }

        private static CoilStats computeCoilStatsFromRegistry(String key) {
            ResourceLocation id = ResourceLocation.tryParse(key.contains(":") ? key : "gtceu:" + key);
            if (id == null) return null;

            Block block = ForgeRegistries.BLOCKS.getValue(id);
            if (block != null && block != Blocks.AIR) {
                CoilStats stats = extractStatsFromBlockObject(block);
                if (stats != null) return stats;
            }

            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item instanceof BlockItem bi) {
                return extractStatsFromBlockObject(bi.getBlock());
            }

            return null;
        }

        public static CoilStats extractStatsFromBlockObject(Object blockObj) {
            if (blockObj == null) return null;

            Object coilTypeObj = resolveCoilTypeObject(blockObj);
            if (coilTypeObj == null) {
                return null;
            }

            int heat = extractInt(coilTypeObj, "getCoilTemperature", "getTemperature");
            if (heat <= 0) {
                return null;
            }

            int rawTier = extractInt(coilTypeObj, "getTier");
            int tier = (rawTier >= 0) ? rawTier : Math.max(0, (heat - 1800) / 900);

            int pyroSpeed = (tier == 0) ? 75 : (50 * (tier + 1));
            double crackDiscount = tier <= 9 ? (tier * 0.1) : (0.9 + (tier - 9) * 0.025);
            int crackEnergyPercent = Math.max(1, (int) Math.floor((1.0 - crackDiscount) * 100.0 + 0.0001));
            int chemSpeed = 75 + (tier * 25);
            int chemEnergy = Math.max(50, 100 - (tier * 5));

            int rawSmelterPar = extractInt(coilTypeObj, "getSmelterParallel", "getSmelterMaxParallel", "getMaxParallel", "getParallelMultiplier");
            int smelterPar = (rawSmelterPar > 0) ? rawSmelterPar : (int) (16 * Math.pow(2, Math.max(0, tier)));

            return new CoilStats(heat, pyroSpeed, crackEnergyPercent, chemSpeed, chemEnergy, smelterPar);
        }

        private static Object resolveCoilTypeObject(Object obj) {
            if (obj == null) return null;

            for (Class<?> iface : obj.getClass().getInterfaces()) {
                if (iface.getName().endsWith("ICoilType") || iface.getSimpleName().equals("ICoilType")) {
                    return obj;
                }
            }

            Object methodResult = inspectCoilMethods(obj);
            if (methodResult != null) return methodResult;

            Object fieldResult = inspectCoilFields(obj);
            if (fieldResult != null) return fieldResult;

            if (obj.getClass().getSimpleName().equals("CoilBlock")) {
                return obj;
            }

            return null;
        }

        private static Object inspectCoilMethods(Object obj) {
            try {
                Method m = obj.getClass().getMethod("getCoilTemperature");
                if (m.getParameterCount() == 0) return obj;
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            for (String mName : new String[]{"getCoilType", "coilType"}) {
                try {
                    Method m = obj.getClass().getMethod(mName);
                    if (m.getParameterCount() == 0) {
                        m.setAccessible(true);
                        Object res = m.invoke(obj);
                        if (res != null) return res;
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return null;
        }

        private static Object inspectCoilFields(Object obj) {
            Class<?> curr = obj.getClass();
            while (curr != null && curr != Object.class) {
                try {
                    Field f = curr.getDeclaredField("coilType");
                    f.setAccessible(true);
                    Object res = f.get(obj);
                    if (res != null) return res;
                } catch (ReflectiveOperationException | LinkageError ignored) {}
                curr = curr.getSuperclass();
            }
            return null;
        }

        private static int extractInt(Object target, String... methodNames) {
            if (target == null) return 0;
            for (String mName : methodNames) {
                try {
                    Method m = target.getClass().getMethod(mName);
                    if (m.getParameterCount() == 0) {
                        m.setAccessible(true);
                        Object val = m.invoke(target);
                        if (val instanceof Number n) {
                            return n.intValue();
                        }
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {}
                try {
                    Field f = target.getClass().getField(mName);
                    f.setAccessible(true);
                    Object val = f.get(target);
                    if (val instanceof Number n) {
                        return n.intValue();
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return 0;
        }

        public static CompatGregtechAddons.Coil parseCoilBlock(ItemStack stack, ResourceLocation id) {
            if (stack == null || stack.isEmpty()) return null;

            CoilStats stats = getCoilStats(stack);
            if (stats == null || stats.temperature() <= 0) {
                return null;
            }

            String name = stack.getHoverName().getString();
            String desc = formatCoilDescription(stats);

            CompatGregtechAddons.Coil addon = new CompatGregtechAddons.Coil(id.toString(), name.isEmpty() ? id.toString() : name, desc, id, stats);
            addon.setItemStackSample(stack);
            addon.setDiscoverySource("GTCEu ICoilType Block API [" + id + "]");
            return addon;
        }

        private static String formatCoilDescription(CoilStats stats) {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.ROOT, "Heat: %d K\nSmelter: %dx Par\nPyrolyse: %d%% Spd\nCracking: %d%% Energy",
                    stats.temperature(), stats.smelterParallel(), stats.pyrolyseSpeedPercent(), stats.crackingEnergyPercent()));
            if (com.gtceu.calcboard.CoreUtil.ModCompat.isStarTLoaded() || com.gtceu.calcboard.CompatStarTech.Reflection.isStarTLoaded()) {
                sb.append(String.format(Locale.ROOT, "\nChemical Reactor: %d%% Spd, %d%% Energy",
                        stats.chemicalSpeedPercent(), stats.chemicalEnergyPercent()));
            }
            return sb.toString();
        }

        public static void discoverGTCEuCoils(List<CoreCatalogAddon> list) {
            if (list == null || ForgeRegistries.BLOCKS == null) return;

            for (Map.Entry<net.minecraft.resources.ResourceKey<Block>, Block> entry : ForgeRegistries.BLOCKS.getEntries()) {
                ResourceLocation id = entry.getKey().location();
                if (id == null) continue;
                String path = id.getPath().toLowerCase(Locale.ROOT);
                if (!path.contains("coil")) continue;

                Block block = entry.getValue();
                CoilStats stats = extractStatsFromBlockObject(block);
                if (stats != null && stats.temperature() > 0) {
                    ItemStack stack = new ItemStack(block.asItem());
                    String displayName = !stack.isEmpty() ? stack.getHoverName().getString() : block.getName().getString();
                    String desc = formatCoilDescription(stats);

                    CompatGregtechAddons.Coil addon = new CompatGregtechAddons.Coil(id.toString(), displayName, desc, id, stats);
                    if (!stack.isEmpty()) {
                        addon.setItemStackSample(stack);
                    }
                    addon.setDiscoverySource("GTCEu ICoilType Block API [" + id + "]");

                    if (list.stream().noneMatch(a -> a.getId().equals(addon.getId()))) {
                        list.add(addon);
                    }
                }
            }
        }

        public static CoreCatalogAddon tailorCoilAddon(CoreCatalogAddon source, CoreModelNode node) {
            if (source == null || source.getCategory() != CoreCatalogAddon.Category.COIL) {
                return source != null ? source.copy() : null;
            }
            CoreCatalogAddon cp = source.copy();
            if (node == null) return cp;

            CoilModifiers.applyCoilModifiers(node, cp);
            return cp;
        }

        public static final List<String> STANDARD_COIL_IDS = List.of(
                "gtceu:cupronickel_coil_block",
                "gtceu:kanthal_coil_block",
                "gtceu:nichrome_coil_block",
                "gtceu:rtm_alloy_coil_block",
                "gtceu:hssg_coil_block",
                "gtceu:naquadah_coil_block",
                "gtceu:trinium_coil_block",
                "gtceu:tritanium_coil_block"
        );

        public static List<CoreCatalogAddon> getStandardCoils() {
            List<CoreCatalogAddon> list = new ArrayList<>();
            for (String idStr : STANDARD_COIL_IDS) {
                ResourceLocation id = ResourceLocation.tryParse(idStr);
                CoilStats stats = STATS_CACHE.getOrDefault(idStr, CoilStats.DEFAULT);
                String name = formatCoilName(idStr);
                String desc = formatCoilDescription(stats);
                CompatGregtechAddons.Coil addon = new CompatGregtechAddons.Coil(idStr, name, desc, id, stats);
                addon.setDiscoverySource("GTCEu Standard Coil Specification");
                list.add(addon);
            }
            return list;
        }

        private static String formatCoilName(String idStr) {
            if (idStr.contains("cupronickel")) return "Cupronickel";
            if (idStr.contains("kanthal")) return "Kanthal";
            if (idStr.contains("nichrome")) return "Nichrome";
            if (idStr.contains("rtm")) return "RTM Alloy";
            if (idStr.contains("hssg")) return "HSS-G";
            if (idStr.contains("naquadah")) return "Naquadah";
            if (idStr.contains("trinium")) return "Trinium";
            if (idStr.contains("tritanium")) return "Tritanium";
            return "Coil";
        }

        public static List<CoreCatalogAddon> getAllCoils() {
            Map<String, CoreCatalogAddon> map = new java.util.LinkedHashMap<>();
            List<CoreCatalogAddon> catalogCoils = com.gtceu.calcboard.CoreCatalogAddon.Catalog.getInstance().getAddonsByCategory(CoreCatalogAddon.Category.COIL);
            if (catalogCoils != null) {
                for (CoreCatalogAddon c : catalogCoils) {
                    if (c != null && c.getId() != null) {
                        map.putIfAbsent(c.getId(), c);
                    }
                }
            }

            List<CoreCatalogAddon> stdCoils = getStandardCoils();
            for (CoreCatalogAddon std : stdCoils) {
                if (std != null && std.getId() != null) {
                    map.putIfAbsent(std.getId(), std);
                }
            }

            List<CoreCatalogAddon> list = new ArrayList<>(map.values());
            list.sort((a, b) -> {
                int tempA = (a instanceof CompatGregtechAddons.Coil ca) ? ca.getCoilTemperature() : getCoilStats(a.getId()).temperature();
                int tempB = (b instanceof CompatGregtechAddons.Coil cb) ? cb.getCoilTemperature() : getCoilStats(b.getId()).temperature();
                if (tempA <= 0) tempA = 1800;
                if (tempB <= 0) tempB = 1800;
                if (tempA != tempB) return Integer.compare(tempA, tempB);
                return a.getName().compareTo(b.getName());
            });

            return list;
        }

        public static String getCoilShortLabel(CoreCatalogAddon coil) {
            if (coil == null) return "Coil";
            int temp = (coil instanceof CompatGregtechAddons.Coil ca) ? ca.getCoilTemperature() : getCoilStats(coil.getId()).temperature();
            if (temp <= 0) temp = 1800;

            String formattedTemp = String.format(Locale.ROOT, "%.1fk", temp / 1000.0);

            String name = coil.getName();
            if (name == null || name.isBlank()) {
                name = coil.getId();
                if (name.contains(":")) name = name.substring(name.indexOf(':') + 1);
            }
            name = name.replace(" Coil Block", "").replace(" Alloy", "").replace(" Coil", "").replace(" Block", "").trim();

            if (name.equalsIgnoreCase("Cupronickel")) name = "Cupro";
            else if (name.equalsIgnoreCase("Kanthal")) name = "Kanth";
            else if (name.equalsIgnoreCase("Nichrome")) name = "Nich";
            else if (name.equalsIgnoreCase("RTM")) name = "RTM";
            else if (name.equalsIgnoreCase("HSS-G")) name = "HSSG";
            else if (name.equalsIgnoreCase("Naquadah")) name = "Naq";
            else if (name.equalsIgnoreCase("Trinium")) name = "Trin";
            else if (name.equalsIgnoreCase("Tritanium")) name = "Trit";

            return name + " " + formattedTemp;
        }

        public static CoreCatalogAddon getInstalledCoil(CoreModelNode node) {
            if (node == null) return null;
            for (CoreCatalogAddon a : node.getAddons()) {
                if (a != null && a.getCategory() == CoreCatalogAddon.Category.COIL) {
                    return a;
                }
            }
            return null;
        }

        public static int getInstalledCoilTemperature(CoreModelNode node) {
            if (node == null) return 0;
            if (com.gtceu.calcboard.CompatStarTech.HellForge.isHellForge(node)) return 0;
            CoreCatalogAddon installed = getInstalledCoil(node);
            if (installed instanceof CompatGregtechAddons.Coil c) {
                return c.getCoilTemperature();
            } else if (installed != null) {
                CoilStats stats = getCoilStats(installed.getId());
                if (stats != null && stats.temperature() > 0) return stats.temperature();
            }
            boolean isCoilMb = false;
            if (node.isMultiblock()) {
                if (node.getMachineIcon() != null) {
                    isCoilMb = CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon());
                } else if (node.getMultiblockWorkstation() != null) {
                    isCoilMb = CoreCatalogMultiblocks.isCoilMultiblock(node.getMultiblockWorkstation());
                } else {
                    isCoilMb = CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId());
                }
            }
            if (isCoilMb) {
                return 1800;
            }
            return 0;
        }

        public static int getInstalledCoilSmelterParallel(CoreModelNode node) {
            if (node == null) return 16;
            if (com.gtceu.calcboard.CompatStarTech.HellForge.isHellForge(node)) return 0;
            CoreCatalogAddon installed = getInstalledCoil(node);
            if (installed != null) {
                CoilStats stats = getCoilStats(installed.getId());
                if (stats != null && stats.smelterParallel() > 0) {
                    return stats.smelterParallel();
                }
            }
            return 16;
        }

        public static CoreCatalogAddon getCoilForTemperature(int requiredTemp) {
            List<CoreCatalogAddon> coils = getAllCoils();
            for (CoreCatalogAddon c : coils) {
                int temp = (c instanceof CompatGregtechAddons.Coil gtCoil) ? gtCoil.getCoilTemperature() : getCoilStats(c.getId()).temperature();
                if (temp >= requiredTemp) {
                    return c;
                }
            }
            return !coils.isEmpty() ? coils.get(coils.size() - 1) : null;
        }

        public static void installCoil(CoreModelNode node, CoreCatalogAddon coilAddon) {
            if (node == null) return;
            if (com.gtceu.calcboard.CompatStarTech.HellForge.isHellForge(node)) {
                com.gtceu.calcboard.CompatStarTech.HellForge.ensureDefaultHeat(node);
                return;
            }
            node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.COIL);
            if (coilAddon != null) {
                CoreCatalogAddon tailored = tailorCoilAddon(coilAddon, node);
                node.getAddons().add(tailored != null ? tailored : coilAddon.copy());
            }
            node.markOverclockDirty();
        }

        public static void cycleCoil(CoreModelNode node) {
            if (node == null) return;
            List<CoreCatalogAddon> coils = getAllCoils();
            if (coils.isEmpty()) return;

            int curTemp = getInstalledCoilTemperature(node);
            int nextIdx = 0;
            for (int i = 0; i < coils.size(); i++) {
                int temp = (coils.get(i) instanceof CompatGregtechAddons.Coil gtCoil) ? gtCoil.getCoilTemperature() : getCoilStats(coils.get(i).getId()).temperature();
                if (temp == curTemp) {
                    nextIdx = (i + 1) % coils.size();
                    break;
                }
            }
            installCoil(node, coils.get(nextIdx));
        }
    }

    /**
     * Deterministic runtime reflection helper for GTCEu Modern coil-based recipe modifiers.
     * Replaces heuristic name/path matching with direct Java class hierarchy inspection,
     * GTRecipeModifiers function object matching, and custom machine field deduction.
     */
    public static final class CoilModifiers {

        private CoilModifiers() {}

        public enum CoilMachineKind {
            BLAST_FURNACE,
            PYROLYSE_OVEN,
            CRACKING_UNIT,
            CHEMICAL_REACTOR,
            MULTI_SMELTER,
            LIQUEFACTION_TOWER,
            CUSTOM_COIL_MULTIBLOCK,
            GENERIC
        }

        public record CustomCoilMultiplier(
                double durationMultiplier,
                double energyMultiplier,
                int parallelMultiplier,
                int baseParallel
        ) {
            public static final CustomCoilMultiplier DEFAULT = new CustomCoilMultiplier(0.0, 0.0, 0, 1);
        }

        public record CoilMachineSpec(
                CoilMachineKind kind,
                CustomCoilMultiplier customMultiplier
        ) {
            public static final CoilMachineSpec GENERIC = new CoilMachineSpec(CoilMachineKind.GENERIC, CustomCoilMultiplier.DEFAULT);
        }

        private static final Class<?> COIL_WORKABLE_CLS;
        private static final Field CONFIG_HOLDER_INSTANCE_FIELD;
        private static final Field MACHINES_CONFIG_FIELD;
        private static final Field LCR_COIL_BENEFITS_FIELD;
        private static final Map<ResourceLocation, CoilMachineSpec> SPEC_CACHE = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, CoilMachineKind> KNOWN_COIL_MACHINE_KINDS;
        private static final Set<ResourceLocation> KNOWN_CHEMICAL_REACTOR_IDS;

        static {
            Map<ResourceLocation, CoilMachineKind> kindMap = new HashMap<>();
            putCoilKind(kindMap, "gtceu:pyrolyse_oven", CoilMachineKind.PYROLYSE_OVEN);
            putCoilKind(kindMap, "gtceu:liquefaction_tower", CoilMachineKind.PYROLYSE_OVEN);
            putCoilKind(kindMap, "gtceu:nuclear_fuel_factory", CoilMachineKind.PYROLYSE_OVEN);
            putCoilKind(kindMap, "gtceu:electric_blast_furnace", CoilMachineKind.BLAST_FURNACE);
            putCoilKind(kindMap, "gtceu:alloy_blast_smelter", CoilMachineKind.BLAST_FURNACE);
            putCoilKind(kindMap, "gtceu:mega_blast_furnace", CoilMachineKind.BLAST_FURNACE);
            putCoilKind(kindMap, "gtceu:cracking_unit", CoilMachineKind.CRACKING_UNIT);
            putCoilKind(kindMap, "gtceu:cracker", CoilMachineKind.CRACKING_UNIT);
            putCoilKind(kindMap, "gtceu:super_cracker", CoilMachineKind.CRACKING_UNIT);
            putCoilKind(kindMap, "gtceu:multi_smelter", CoilMachineKind.MULTI_SMELTER);
            KNOWN_COIL_MACHINE_KINDS = Map.copyOf(kindMap);

            KNOWN_CHEMICAL_REACTOR_IDS = Set.of(
                    ResourceLocation.tryParse("gtceu:large_chemical_reactor"),
                    ResourceLocation.tryParse("gtceu:extreme_chemical_reactor"),
                    ResourceLocation.tryParse("gtceu:industrial_chemical_reactor")
            );

            Class<?> cls = null;
            try {
                cls = Class.forName("com.gregtechceu.gtceu.api.machine.multiblock.CoilWorkableElectricMultiblockMachine");
            } catch (Throwable t) {
                try {
                    cls = Class.forName("com.gregtechceu.gtceu.common.machine.multiblock.electric.CoilWorkableElectricMultiblockMachine");
                } catch (Throwable ignored) {}
            }
            COIL_WORKABLE_CLS = cls;

            Field instanceField = null;
            Field machinesField = null;
            Field lcrField = null;
            try {
                Class<?> configHolderCls = Class.forName("com.gregtechceu.gtceu.config.ConfigHolder");
                instanceField = configHolderCls.getField("INSTANCE");
                machinesField = configHolderCls.getField("machines");
                Class<?> machineConfigsCls = Class.forName("com.gregtechceu.gtceu.config.ConfigHolder$MachineConfigs");
                lcrField = machineConfigsCls.getField("lcrCoilBenefits");
            } catch (Throwable ignored) {}
            CONFIG_HOLDER_INSTANCE_FIELD = instanceField;
            MACHINES_CONFIG_FIELD = machinesField;
            LCR_COIL_BENEFITS_FIELD = lcrField;
        }

        public static boolean isStarTCoilReactor() {
            if (CoreUtil.ModCompat.isStarTLoaded() || CompatStarTech.Reflection.isStarTLoaded()) {
                return true;
            }
            if (LCR_COIL_BENEFITS_FIELD != null && MACHINES_CONFIG_FIELD != null && CONFIG_HOLDER_INSTANCE_FIELD != null) {
                try {
                    Object instance = CONFIG_HOLDER_INSTANCE_FIELD.get(null);
                    if (instance != null) {
                        Object machines = MACHINES_CONFIG_FIELD.get(instance);
                        if (machines != null) {
                            return LCR_COIL_BENEFITS_FIELD.getBoolean(machines);
                        }
                    }
                } catch (Throwable ignored) {}
            }
            return false;
        }

        public static CoilMachineSpec getCoilMachineSpec(ResourceLocation machineId) {
            if (machineId == null) return CoilMachineSpec.GENERIC;
            return SPEC_CACHE.computeIfAbsent(machineId, CoilModifiers::inspectMachineDefinition);
        }

        public static void clearCache() {
            SPEC_CACHE.clear();
        }

        private static CoilMachineSpec inspectMachineDefinition(ResourceLocation machineId) {
            try {
                Object def = CompatGregtechReflection.getMachineDefinition(machineId);
                if (def == null) return inspectFallback(machineId);
                if (CompatGregtechReflection.isGenerator(def)) {
                    return CoilMachineSpec.GENERIC;
                }

                Class<?> machineClass = extractMachineClass(def);
                boolean isCoilCandidate = (machineClass != null && CompatGregtechReflection.isCoilWorkableClass(machineClass))
                        || CompatGregtechReflection.isMultiblockDefinition(def);
                if (!isCoilCandidate) {
                    return CoilMachineSpec.GENERIC;
                }

                CoilMachineKind kindFromModifiers = inspectRecipeModifiers(def);
                if (kindFromModifiers != null && kindFromModifiers != CoilMachineKind.GENERIC) {
                    return new CoilMachineSpec(kindFromModifiers, CustomCoilMultiplier.DEFAULT);
                }

                CoilMachineKind kindFromRecipeTypes = inspectRecipeTypes(def);
                if (kindFromRecipeTypes != null && kindFromRecipeTypes != CoilMachineKind.GENERIC) {
                    return new CoilMachineSpec(kindFromRecipeTypes, CustomCoilMultiplier.DEFAULT);
                }

                if (machineClass != null) {
                    return resolveSpecFromMachineClass(def, machineClass);
                }
                return CoilMachineSpec.GENERIC;
            } catch (Throwable ignored) {}

            return inspectFallback(machineId);
        }

        private static CoilMachineSpec resolveSpecFromMachineClass(Object def, Class<?> machineClass) {
            CoilMachineKind kindFromClass = classifyByMachineClass(machineClass);
            if (kindFromClass == CoilMachineKind.CUSTOM_COIL_MULTIBLOCK) {
                CustomCoilMultiplier multiplier = extractCustomMultiplier(def, machineClass);
                if (multiplier.durationMultiplier() > 0 || multiplier.energyMultiplier() > 0 || multiplier.parallelMultiplier() > 0) {
                    return new CoilMachineSpec(CoilMachineKind.CUSTOM_COIL_MULTIBLOCK, multiplier);
                }
                return CoilMachineSpec.GENERIC;
            }
            if (kindFromClass != CoilMachineKind.GENERIC) {
                return new CoilMachineSpec(kindFromClass, CustomCoilMultiplier.DEFAULT);
            }
            return CoilMachineSpec.GENERIC;
        }

        private static CoilMachineKind inspectRecipeModifiers(Object def) {
            try {
                List<Object> modifiers = CompatGregtechReflection.getRecipeModifiers(def);
                if (modifiers != null) {
                    for (Object mod : modifiers) {
                        CoilMachineKind k = classifyModifierObject(mod);
                        if (k != null) return k;
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }

        public static CoilMachineKind classifyModifierObject(Object modifier) {
            if (modifier == null) return null;
            String modId = CompatGregtechReflection.getRecipeModifierName(modifier);
            if (modId != null && !modId.isBlank()) {
                CoilMachineKind directKind = matchModifierDescriptor(modId.toLowerCase(Locale.ROOT));
                if (directKind != null) return directKind;
            }

            String desc = extractModifierDescriptor(modifier);
            return matchModifierDescriptor(desc);
        }

        private static String extractModifierDescriptor(Object modifier) {
            StringBuilder sb = new StringBuilder();
            collectDescriptor(modifier, sb, 0);
            return sb.toString().toLowerCase(Locale.ROOT);
        }

        private static void collectDescriptor(Object obj, StringBuilder sb, int depth) {
            if (obj == null || depth > 2) return;
            sb.append(obj.getClass().getName()).append(' ').append(obj).append(' ');
            for (Field f : obj.getClass().getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(obj);
                    if (val != null && val != obj) {
                        sb.append(val.getClass().getName()).append(' ').append(val).append(' ');
                        if (depth < 1 && (val.getClass().getName().contains("rhino") || val.getClass().getName().contains("kubejs"))) {
                            collectDescriptor(val, sb, depth + 1);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }

        private static CoilMachineKind matchModifierDescriptor(String desc) {
            if (desc.contains("pyrolyse") || desc.contains("liquefaction")) return CoilMachineKind.PYROLYSE_OVEN;
            if (desc.contains("ebf") || desc.contains("blastfurnace") || desc.contains("blast_furnace")) return CoilMachineKind.BLAST_FURNACE;
            if (desc.contains("cracker") || desc.contains("cracking")) return CoilMachineKind.CRACKING_UNIT;
            if (desc.contains("smelter") || desc.contains("multismelter")) return CoilMachineKind.MULTI_SMELTER;
            if (desc.contains("chemical_reactor_oc") || desc.contains("chemical_reactor") || desc.contains("chemicalreactor")) {
                return CoilMachineKind.CHEMICAL_REACTOR;
            }
            if (desc.contains("chemical")) {
                return isStarTCoilReactor() ? CoilMachineKind.CHEMICAL_REACTOR : CoilMachineKind.GENERIC;
            }
            return null;
        }

        private static void putCoilKind(Map<ResourceLocation, CoilMachineKind> map, String idStr, CoilMachineKind kind) {
            ResourceLocation id = ResourceLocation.tryParse(idStr);
            if (id != null) {
                map.put(id, kind);
            }
        }

        private static CoilMachineKind inspectRecipeTypes(Object def) {
            try {
                List<Object> recipeTypes = CompatGregtechReflection.getRecipeTypes(def);
                if (recipeTypes != null) {
                    for (Object rt : recipeTypes) {
                        ResourceLocation rtId = com.gtceu.calcboard.CoreCatalogMultiblocks.extractRecipeTypeId(rt);
                        if (rtId == null) continue;
                        CoilMachineKind known = KNOWN_COIL_MACHINE_KINDS.get(rtId);
                        if (known != null) return known;
                        if (KNOWN_CHEMICAL_REACTOR_IDS.contains(rtId) && isStarTCoilReactor()) {
                            return CoilMachineKind.CHEMICAL_REACTOR;
                        }
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static Class<?> extractMachineClass(Object def) {
            return CompatGregtechReflection.getMachineClass(def);
        }

        private static CoilMachineKind classifyByMachineClass(Class<?> machineClass) {
            if (machineClass == null) return CoilMachineKind.GENERIC;
            if (COIL_WORKABLE_CLS != null && COIL_WORKABLE_CLS.isAssignableFrom(machineClass)) {
                String name = machineClass.getSimpleName().toLowerCase(Locale.ROOT);
                if (name.contains("blastfurnace") || name.contains("ebf")) return CoilMachineKind.BLAST_FURNACE;
                if (name.contains("pyrolyse")) return CoilMachineKind.PYROLYSE_OVEN;
                if (name.contains("cracking") || name.contains("cracker")) return CoilMachineKind.CRACKING_UNIT;
                if (name.contains("chemical") || name.contains("reactor") || name.contains("plant")) {
                    return isStarTCoilReactor() ? CoilMachineKind.CHEMICAL_REACTOR : CoilMachineKind.GENERIC;
                }
                if (name.contains("smelter")) return CoilMachineKind.MULTI_SMELTER;
                return CoilMachineKind.CUSTOM_COIL_MULTIBLOCK;
            }

            return CoilMachineKind.GENERIC;
        }

        private static CustomCoilMultiplier extractCustomMultiplier(Object def, Class<?> machineClass) {
            double durationMult = 0.0;
            double energyMult = 0.0;
            int parMult = 0;
            int basePar = 1;

            try {
                for (Field f : machineClass.getDeclaredFields()) {
                    String fName = f.getName().toLowerCase(Locale.ROOT);
                    f.setAccessible(true);
                    if (fName.contains("durationmultiplier") || fName.contains("speedmultiplier")) {
                        durationMult = f.getDouble(null);
                    } else if (fName.contains("energymultiplier") || fName.contains("eutmultiplier")) {
                        energyMult = f.getDouble(null);
                    } else if (fName.contains("parallelmultiplier") || fName.contains("parallelperlevel")) {
                        parMult = f.getInt(null);
                    } else if (fName.contains("baseparallel") || fName.contains("baseparallelism")) {
                        basePar = f.getInt(null);
                    }
                }
            } catch (Throwable ignored) {}

            return new CustomCoilMultiplier(durationMult, energyMult, parMult, basePar);
        }

        private static CoilMachineSpec inspectFallback(ResourceLocation id) {
            if (id == null) return CoilMachineSpec.GENERIC;
            CoilMachineKind knownKind = KNOWN_COIL_MACHINE_KINDS.get(id);
            if (knownKind != null) {
                return new CoilMachineSpec(knownKind, CustomCoilMultiplier.DEFAULT);
            }
            if (KNOWN_CHEMICAL_REACTOR_IDS.contains(id)) {
                return isStarTCoilReactor()
                        ? new CoilMachineSpec(CoilMachineKind.CHEMICAL_REACTOR, CustomCoilMultiplier.DEFAULT)
                        : CoilMachineSpec.GENERIC;
            }
            return CoilMachineSpec.GENERIC;
        }

        public static void applyCoilModifiers(CoreModelNode node, CoreCatalogAddon coilAddon) {
            if (node == null || coilAddon == null) return;

            ResourceLocation targetId = node.getMachineIcon();
            if (targetId == null) {
                targetId = node.getMultiblockWorkstation();
            }
            if (targetId == null && node.getRecipeCategoryId() != null) {
                var cap = com.gtceu.calcboard.CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
                if (cap != null && cap.defaultWorkstation() != null) {
                    targetId = cap.defaultWorkstation();
                } else {
                    targetId = node.getRecipeCategoryId();
                }
            }
            if (targetId == null) return;

            CoilMachineSpec spec = getCoilMachineSpec(targetId);
            int reqTemp = node.getRecipeTemperature();
            int coilTemp = coilAddon.getCoilTemperature();
            int pyroSpeed = coilAddon.getPyrolyseSpeedPercent();
            int crackEnergy = coilAddon.getCrackingEnergyPercent();
            int chemSpeed = coilAddon.getChemicalSpeedPercent();
            int chemEnergy = coilAddon.getChemicalEnergyPercent();
            int smelterPar = coilAddon.getSmelterParallel();

            switch (spec.kind()) {
                case BLAST_FURNACE -> applyBlastFurnaceModifier(node, coilAddon, reqTemp, coilTemp, true);
                case GENERIC -> applyBlastFurnaceModifier(node, coilAddon, reqTemp, coilTemp, false);
                case PYROLYSE_OVEN, LIQUEFACTION_TOWER -> {
                    node.getProperties().set(com.gtceu.calcboard.CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0);
                    double speedMult;
                    if (pyroSpeed > 0 && (pyroSpeed != 100 || coilTemp >= 2700)) {
                        speedMult = pyroSpeed / 100.0;
                    } else if (coilTemp < 2700) {
                        speedMult = 0.75;
                    } else {
                        int tiersAboveKanthal = Math.max(0, (coilTemp - 2700) / 900);
                        speedMult = 1.0 + (0.50 * tiersAboveKanthal);
                    }
                    coilAddon.setDurationMultiplier(1.0 / Math.max(0.01, speedMult));
                    coilAddon.setEutMultiplier(1.0);
                    coilAddon.setParallelMultiplier(1);
                }
                case CRACKING_UNIT -> {
                    node.getProperties().set(com.gtceu.calcboard.CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0);
                    coilAddon.setDurationMultiplier(1.0);
                    coilAddon.setEutMultiplier(crackEnergy / 100.0);
                    coilAddon.setParallelMultiplier(1);
                }
                case CHEMICAL_REACTOR -> {
                    node.getProperties().set(com.gtceu.calcboard.CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0);
                    int effectiveChemSpeed = chemSpeed > 0 ? chemSpeed : (75 + Math.max(0, (coilTemp - 1800) / 900) * 25);
                    int effectiveChemEnergy = chemEnergy > 0 ? chemEnergy : Math.max(50, 100 - (Math.max(0, (coilTemp - 1800) / 900) * 5));
                    coilAddon.setDurationMultiplier(100.0 / Math.max(1, effectiveChemSpeed));
                    coilAddon.setEutMultiplier(effectiveChemEnergy / 100.0);
                    coilAddon.setParallelMultiplier(1);
                }
                case MULTI_SMELTER -> {
                    node.getProperties().set(com.gtceu.calcboard.CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0);
                    coilAddon.setParallelMultiplier(Math.max(1, smelterPar));
                    coilAddon.setDurationMultiplier(1.0);
                    coilAddon.setEutMultiplier(1.0);
                }
                case CUSTOM_COIL_MULTIBLOCK -> {
                    node.getProperties().set(com.gtceu.calcboard.CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0);
                    CustomCoilMultiplier cm = spec.customMultiplier();
                    int coilLevel = Math.max(1, (coilTemp - 1800) / 900);
                    double durMult = (cm.durationMultiplier() > 0) ? Math.max(0.01, 1.0 - (coilLevel * cm.durationMultiplier())) : 1.0;
                    double eutMult = (cm.energyMultiplier() > 0) ? Math.max(0.01, 1.0 - (coilLevel * cm.energyMultiplier())) : 1.0;
                    int par = (cm.parallelMultiplier() > 0) ? (cm.baseParallel() + (coilLevel * cm.parallelMultiplier())) : 1;

                    coilAddon.setDurationMultiplier(durMult);
                    coilAddon.setEutMultiplier(eutMult);
                    coilAddon.setParallelMultiplier(par);
                }
            }
        }

        private static void applyBlastFurnaceModifier(CoreModelNode node, CoreCatalogAddon coilAddon, int reqTemp, int coilTemp, boolean isBlastFurnace) {
            int targetTierOrdinal = (node.getTargetTier() != null) ? node.getTargetTier().ordinal() : (node.getRecipeTier() != null ? node.getRecipeTier().ordinal() : 0);
            int tierBonus = 100 * Math.max(0, targetTierOrdinal - 2);
            int totalMachineTemp = coilTemp + tierBonus;

            if (reqTemp <= 0 || totalMachineTemp <= reqTemp) {
                coilAddon.setEutMultiplier(1.0);
                coilAddon.setDurationMultiplier(1.0);
                coilAddon.setParallelMultiplier(1);
                node.getProperties().set(com.gtceu.calcboard.CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0);
                return;
            }

            int excessTemp = totalMachineTemp - reqTemp;
            int discountAmount = excessTemp / 900;
            int perfectOCs = isBlastFurnace ? (discountAmount / 2) : 0;

            coilAddon.setEutMultiplier(Math.pow(0.95, discountAmount));
            coilAddon.setDurationMultiplier(1.0);
            coilAddon.setParallelMultiplier(1);
            node.getProperties().set(com.gtceu.calcboard.CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, perfectOCs);
        }
    }

    public static class Reflectors {

        public record ReflectorStats(int tier) {
            public static final ReflectorStats DEFAULT = new ReflectorStats(1);
        }

        public static final TagKey<Item> TAG_GT_REFLECTORS = TagKey.create(Registries.ITEM, ResourceLocation.tryParse("gtceu:fusion_reflectors"));
        public static final TagKey<Item> TAG_FORGE_REFLECTORS = TagKey.create(Registries.ITEM, ResourceLocation.tryParse("forge:fusion_reflectors"));
        public static final TagKey<Item> TAG_START_REFLECTORS = TagKey.create(Registries.ITEM, ResourceLocation.tryParse("start_core:fusion_reflectors"));

        public static ReflectorStats getReflectorStats(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return null;

            ReflectorStats nbtStats = extractStatsFromNbt(stack);
            if (nbtStats != null) return nbtStats;

            Item item = stack.getItem();
            ReflectorStats stats = inspectReflectorObject(item, 0);
            if (stats != null) return stats;

            if (item instanceof BlockItem blockItem) {
                Block block = blockItem.getBlock();
                if (block != null) {
                    stats = inspectReflectorObject(block, 0);
                    if (stats != null) return stats;
                }
            }

            return null;
        }

        private static ReflectorStats extractStatsFromNbt(ItemStack stack) {
            if (!stack.hasTag()) return null;
            CompoundTag tag = stack.getTag();
            if (tag == null) return null;

            if (tag.contains("ReflectorTier")) return new ReflectorStats(tag.getInt("ReflectorTier"));
            if (tag.contains("reflector_tier")) return new ReflectorStats(tag.getInt("reflector_tier"));
            if (tag.contains("Tier")) return new ReflectorStats(tag.getInt("Tier"));
            return null;
        }

        private static ReflectorStats inspectReflectorObject(Object obj, int depth) {
            if (obj == null || depth > 2) return null;
            Class<?> clazz = obj.getClass();

            ReflectorStats mStats = inspectMethodsForTier(clazz, obj);
            if (mStats != null) return mStats;

            ReflectorStats fStats = inspectFieldsForTier(clazz, obj, depth);
            if (fStats != null) return fStats;

            if (depth < 2) {
                return inspectNestedReflectorMethods(clazz, obj, depth);
            }

            return null;
        }

        private static ReflectorStats inspectMethodsForTier(Class<?> clazz, Object obj) {
            for (Method m : clazz.getMethods()) {
                ReflectorStats stats = tryInvokeTierMethod(m, obj);
                if (stats != null) return stats;
            }
            return null;
        }

        private static ReflectorStats tryInvokeTierMethod(Method m, Object obj) {
            if (m.getParameterCount() != 0) return null;
            String name = m.getName().toLowerCase(Locale.ROOT);
            if (!isTierMethodName(name)) return null;

            try {
                m.setAccessible(true);
                Object res = m.invoke(obj);
                if (res instanceof Number num && num.intValue() > 0) {
                    return new ReflectorStats(num.intValue());
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        private static boolean isTierMethodName(String name) {
            return name.equals("getreflectortier") || name.equals("gettier")
                    || name.equals("getfusionreflectortier") || name.equals("reflectortier");
        }

        private static ReflectorStats inspectFieldsForTier(Class<?> clazz, Object obj, int depth) {
            for (Field f : clazz.getFields()) {
                ReflectorStats directStats = tryInspectDirectField(f, obj);
                if (directStats != null) return directStats;

                if (depth < 2) {
                    ReflectorStats nestedStats = tryInspectNestedField(f, obj, depth);
                    if (nestedStats != null) return nestedStats;
                }
            }
            return null;
        }

        private static ReflectorStats tryInspectDirectField(Field f, Object obj) {
            String name = f.getName().toLowerCase(Locale.ROOT);
            if (!name.equals("reflectortier") && !name.equals("tier") && !name.equals("fusionreflectortier")) {
                return null;
            }
            try {
                f.setAccessible(true);
                Object res = f.get(obj);
                if (res instanceof Number num && num.intValue() > 0) {
                    return new ReflectorStats(num.intValue());
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        private static ReflectorStats tryInspectNestedField(Field f, Object obj, int depth) {
            String name = f.getName().toLowerCase(Locale.ROOT);
            if (!name.contains("reflector") && !name.contains("type")) return null;

            try {
                f.setAccessible(true);
                Object fieldObj = f.get(obj);
                if (fieldObj != null && fieldObj != obj) {
                    return inspectReflectorObject(fieldObj, depth + 1);
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        private static ReflectorStats inspectNestedReflectorMethods(Class<?> clazz, Object obj, int depth) {
            for (Method m : clazz.getMethods()) {
                ReflectorStats stats = tryInspectNestedMethod(m, obj, depth);
                if (stats != null) return stats;
            }
            return null;
        }

        private static ReflectorStats tryInspectNestedMethod(Method m, Object obj, int depth) {
            if (m.getParameterCount() != 0) return null;
            String name = m.getName().toLowerCase(Locale.ROOT);
            if (!name.equals("getreflectortype") && !name.equals("getreflector")) return null;

            try {
                m.setAccessible(true);
                Object res = m.invoke(obj);
                if (res != null && res != obj) {
                    return inspectReflectorObject(res, depth + 1);
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        public static CompatGregtechAddons.Reflector parseReflectorItem(ItemStack stack, ResourceLocation id) {
            if (stack == null || stack.isEmpty()) return null;

            ReflectorStats stats = getReflectorStats(stack);
            if (stats == null || stats.tier() <= 0) return null;

            String name = stack.getHoverName().getString();
            String desc = Component.translatable("gui.gtcalcboard.addon.reflector_desc", stats.tier()).getString();

            CompatGregtechAddons.Reflector addon = new CompatGregtechAddons.Reflector(id.toString(), name.isEmpty() ? id.toString() : name, desc, id, stats.tier());
            addon.setItemStackSample(stack);
            addon.setDiscoverySource("GTCEu / Star Technology Reflector Item [" + id + "]");
            return addon;
        }

        public static void discoverGTCEuReflectors(List<CoreCatalogAddon> collector) {
            if (collector == null) return;
            Set<Integer> discoveredTiers = new HashSet<>();

            if (ForgeRegistries.ITEMS != null) {
                for (Item item : ForgeRegistries.ITEMS) {
                    tryRegisterDiscoveredReflector(item, collector, discoveredTiers);
                }
            }

            for (int t = 1; t <= 5; t++) {
                if (!discoveredTiers.contains(t)) {
                    registerSyntheticReflector(t, collector);
                }
            }
        }

        private static void tryRegisterDiscoveredReflector(Item item, List<CoreCatalogAddon> collector, Set<Integer> discoveredTiers) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
            if (id == null) return;

            ItemStack stack = new ItemStack(item);
            ReflectorStats stats = getReflectorStats(stack);
            if (stats == null || stats.tier() <= 0) return;

            CompatGregtechAddons.Reflector addon = parseReflectorItem(stack, id);
            if (addon != null && collector.stream().noneMatch(a -> a.getId().equals(addon.getId()))) {
                collector.add(addon);
                discoveredTiers.add(stats.tier());
            }
        }

        private static void registerSyntheticReflector(int tier, List<CoreCatalogAddon> collector) {
            ResourceLocation id = ResourceLocation.tryParse("gtceu:fusion_reflector_t" + tier);
            String name = Component.translatable("gui.gtcalcboard.addon.reflector_tier_name", tier).getString();
            String desc = Component.translatable("gui.gtcalcboard.addon.reflector_desc", tier).getString();
            CompatGregtechAddons.Reflector addon = new CompatGregtechAddons.Reflector("gtceu:reflector_tier_" + tier, name, desc, id, tier);
            addon.setDiscoverySource("GTCEu Built-in Reflector Specification");
            if (collector.stream().noneMatch(a -> a.getId().equals(addon.getId()))) {
                collector.add(addon);
            }
        }

        public static List<CoreCatalogAddon> getAllReflectors() {
            List<CoreCatalogAddon> list = new ArrayList<>();
            List<CoreCatalogAddon> catalogReflectors = com.gtceu.calcboard.CoreCatalogAddon.Catalog.getInstance().getAddonsByCategory(CoreCatalogAddon.Category.REFLECTOR);
            if (catalogReflectors != null && !catalogReflectors.isEmpty()) {
                list.addAll(catalogReflectors);
            }

            if (list.isEmpty()) {
                list.addAll(getStandardReflectors());
            }

            deduplicateFallbackReflectors(list);

            list.sort((a, b) -> {
                int tierA = (a instanceof CompatGregtechAddons.Reflector ra) ? ra.getReflectorTier() : 0;
                int tierB = (b instanceof CompatGregtechAddons.Reflector rb) ? rb.getReflectorTier() : 0;
                if (tierA != tierB) return Integer.compare(tierA, tierB);
                boolean aSynth = a.getId().startsWith("gtceu:reflector_tier_");
                boolean bSynth = b.getId().startsWith("gtceu:reflector_tier_");
                if (aSynth != bSynth) return aSynth ? 1 : -1;
                return a.getName().compareToIgnoreCase(b.getName());
            });

            return list;
        }

        private static void deduplicateFallbackReflectors(List<CoreCatalogAddon> list) {
            boolean hasRealReflectors = list.stream().anyMatch(a -> !a.getId().startsWith("gtceu:reflector_tier_"));
            if (!hasRealReflectors) return;

            Set<Integer> realTiers = new HashSet<>();
            for (CoreCatalogAddon a : list) {
                if (!a.getId().startsWith("gtceu:reflector_tier_") && a instanceof CompatGregtechAddons.Reflector ra) {
                    realTiers.add(ra.getReflectorTier());
                }
            }
            list.removeIf(a -> a.getId().startsWith("gtceu:reflector_tier_") && a instanceof CompatGregtechAddons.Reflector ra && realTiers.contains(ra.getReflectorTier()));
        }

        public static List<Integer> getAvailableReflectorTiers() {
            List<Integer> tiers = new ArrayList<>();
            tiers.add(0);
            List<CoreCatalogAddon> all = getAllReflectors();
            for (CoreCatalogAddon a : all) {
                if (a instanceof CompatGregtechAddons.Reflector ra && ra.getReflectorTier() > 0) {
                    if (!tiers.contains(ra.getReflectorTier())) {
                        tiers.add(ra.getReflectorTier());
                    }
                }
            }
            if (tiers.size() == 1) {
                for (int t = 1; t <= 5; t++) tiers.add(t);
            }
            Collections.sort(tiers);
            return tiers;
        }

        public static List<CoreCatalogAddon> getStandardReflectors() {
            List<CoreCatalogAddon> list = new ArrayList<>();
            for (int t = 1; t <= 5; t++) {
                ResourceLocation id = ResourceLocation.tryParse("gtceu:fusion_reflector_t" + t);
                String name = Component.translatable("gui.gtcalcboard.addon.reflector_tier_name", t).getString();
                String desc = Component.translatable("gui.gtcalcboard.addon.reflector_desc", t).getString();
                CompatGregtechAddons.Reflector addon = new CompatGregtechAddons.Reflector("gtceu:reflector_tier_" + t, name, desc, id, t);
                addon.setDiscoverySource("GTCEu Standard Reflector Specification");
                list.add(addon);
            }
            return list;
        }

        public static CoreCatalogAddon getReflectorForTier(int tier) {
            if (tier <= 0) return null;
            List<CoreCatalogAddon> all = getAllReflectors();
            CoreCatalogAddon fallback = null;
            for (CoreCatalogAddon a : all) {
                if (a instanceof CompatGregtechAddons.Reflector ra && ra.getReflectorTier() == tier) {
                    if (!a.getId().startsWith("gtceu:reflector_tier_")) {
                        return a;
                    }
                    if (fallback == null) fallback = a;
                }
            }
            if (fallback != null) return fallback;
            ResourceLocation id = ResourceLocation.tryParse("gtceu:fusion_reflector_t" + tier);
            String name = Component.translatable("gui.gtcalcboard.addon.reflector_tier_name", tier).getString();
            String desc = Component.translatable("gui.gtcalcboard.addon.reflector_desc", tier).getString();
            CompatGregtechAddons.Reflector addon = new CompatGregtechAddons.Reflector("gtceu:reflector_tier_" + tier, name, desc, id, tier);
            addon.setDiscoverySource("GTCEu Standard Reflector Specification");
            return addon;
        }

        public static void installReflector(CoreModelNode node, int tier) {
            if (node == null) return;
            node.getAddons().removeIf(a -> a instanceof CompatGregtechAddons.Reflector || a.getCategory() == CoreCatalogAddon.Category.REFLECTOR);
            if (tier > 0) {
                CoreCatalogAddon addon = getReflectorForTier(tier);
                if (addon != null) {
                    node.getAddons().add(addon.copy());
                }
            }
            node.markOverclockDirty();
        }

        public static void cycleReflector(CoreModelNode node) {
            if (node == null) return;
            List<Integer> availableTiers = getAvailableReflectorTiers();
            int curTier = node.getInstalledReflectorTier();
            int curIdx = availableTiers.indexOf(curTier);
            if (curIdx < 0) curIdx = 0;
            int nextIdx = (curIdx + 1) % availableTiers.size();
            installReflector(node, availableTiers.get(nextIdx));
        }
    }

    public static class Parallel {

        private static final Map<String, ParallelStats> STATS_CACHE = new ConcurrentHashMap<>();

        private static final Class<?> GT_REGISTRIES_CLS;
        private static final Field MACHINES_FIELD;
        private static final Class<?> HOLDER_CLS;
        private static final Class<?> BASE_HATCH_CLS;
        private static volatile Object DUMMY_HOLDER_PROXY = null;

        static {
            ClassLoader cl = Parallel.class.getClassLoader();
            Class<?> gtRegs = null;
            Field mField = null;
            try {
                gtRegs = Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries", false, cl);
                mField = gtRegs.getField("MACHINES");
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            Class<?> hCls = null;
            try {
                hCls = Class.forName("com.gregtechceu.gtceu.api.machine.IMachineBlockEntity", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            Class<?> bhCls = null;
            try {
                bhCls = Class.forName("com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            GT_REGISTRIES_CLS = gtRegs;
            MACHINES_FIELD = mField;
            HOLDER_CLS = hCls;
            BASE_HATCH_CLS = bhCls;
        }

        public record ParallelStats(int maxParallel, boolean isAbsolute) {
            public static final ParallelStats DEFAULT = new ParallelStats(4, false);
        }

        public static ParallelStats getParallelStats(ItemStack stack) {
            if (stack == null || stack.isEmpty()) {
                return null;
            }

            ParallelStats nbtStats = extractStatsFromNbt(stack);
            if (nbtStats != null) {
                return nbtStats;
            }

            if (stack.getItem() instanceof BlockItem blockItem) {
                return getParallelStats(blockItem.getBlock());
            }

            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            return id != null ? getParallelStats(id.toString()) : null;
        }

        private static ParallelStats extractStatsFromNbt(ItemStack stack) {
            if (!stack.hasTag()) return null;
            CompoundTag tag = stack.getTag();
            if (tag == null) return null;

            if (tag.contains("Parallel")) {
                int p = tag.getInt("Parallel");
                if (p > 0) return new ParallelStats(p, tag.getBoolean("IsAbsolute"));
            } else if (tag.contains("MaxParallel")) {
                int p = tag.getInt("MaxParallel");
                if (p > 0) return new ParallelStats(p, tag.getBoolean("IsAbsolute"));
            }
            return null;
        }

        public static ParallelStats getParallelStats(Block block) {
            if (block == null) {
                return null;
            }

            ParallelStats blockStats = extractStatsFromBlockClass(block);
            if (blockStats != null) {
                return blockStats;
            }

            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
            return id != null ? getParallelStats(id.toString()) : null;
        }

        private static ParallelStats extractStatsFromBlockClass(Block block) {
            for (Method m : block.getClass().getMethods()) {
                if (isMachineDefinitionGetter(m)) {
                    ParallelStats s = tryExtractStatsFromMethod(block, m);
                    if (s != null) return s;
                }
            }
            return null;
        }

        private static boolean isMachineDefinitionGetter(Method m) {
            return (m.getName().equalsIgnoreCase("getMachineDefinition") || m.getName().equalsIgnoreCase("getDefinition"))
                    && m.getParameterCount() == 0;
        }

        private static ParallelStats tryExtractStatsFromMethod(Block block, Method m) {
            try {
                Object def = m.invoke(block);
                return def != null ? extractStatsFromMachineDef(def) : null;
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }

        public static ParallelStats getParallelStats(String identifier) {
            if (identifier == null || identifier.isEmpty()) {
                return null;
            }

            String key = sanitizeParallelKey(identifier);
            return STATS_CACHE.computeIfAbsent(key, Parallel::computeParallelStats);
        }

        private static String sanitizeParallelKey(String identifier) {
            String key = identifier.toLowerCase().trim();
            return key.startsWith("gtceu:") ? key.substring("gtceu:".length()) : key;
        }

        private static ParallelStats computeParallelStats(String identifier) {
            ResourceLocation id = ResourceLocation.tryParse(identifier.contains(":") ? identifier : "gtceu:" + identifier);
            if (id == null || MACHINES_FIELD == null) {
                return null;
            }

            try {
                Object machinesRegistry = MACHINES_FIELD.get(null);
                if (machinesRegistry == null) return null;

                for (Method m : machinesRegistry.getClass().getMethods()) {
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == ResourceLocation.class) {
                        Object machineDef = m.invoke(machinesRegistry, id);
                        if (machineDef != null) {
                            return extractStatsFromMachineDef(machineDef);
                        }
                        break;
                    }
                }
            } catch (ReflectiveOperationException ignored) {}

            return null;
        }

        public static ParallelStats extractStatsFromMachineDef(Object machineDef) {
            if (machineDef == null) return null;

            Object dummyHolder = getOrCreateDummyHolderProxy();
            ParallelStats dummyStats = tryExtractStatsViaDummyHolder(machineDef, dummyHolder);
            if (dummyStats != null) {
                return dummyStats;
            }

            int maxPar = CompatGregtechHatches.EnergyHatches.extractInt(machineDef, "getCurrentParallel", "getMaxParallel", "getParallel", "getMaxParallelAmount");
            boolean isAbsolute = CompatGregtechHatches.EnergyHatches.extractBoolean(machineDef, "isAbsolute", "isExact", "isFixedEnergy", "isPowerConstant");
            return maxPar > 0 ? new ParallelStats(maxPar, isAbsolute) : null;
        }

        private static ParallelStats tryExtractStatsViaDummyHolder(Object machineDef, Object dummyHolder) {
            if (dummyHolder == null) return null;
            for (Method m : machineDef.getClass().getMethods()) {
                if (isCreateMachineMethod(m)) {
                    ParallelStats stats = tryCreateAndExtractStats(machineDef, dummyHolder, m);
                    if (stats != null) return stats;
                }
            }
            return null;
        }

        private static boolean isCreateMachineMethod(Method m) {
            return m.getParameterCount() == 1
                    && (m.getName().equals("createMetaMachine") || m.getName().equals("createMachine"));
        }

        private static ParallelStats tryCreateAndExtractStats(Object machineDef, Object dummyHolder, Method m) {
            try {
                Object machine = m.invoke(machineDef, dummyHolder);
                return machine != null ? extractStatsFromMachineInstance(machine) : null;
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }

        public static ParallelStats extractStatsFromMachineInstance(Object machine) {
            if (machine == null) return null;

            int maxPar = CompatGregtechHatches.EnergyHatches.extractInt(machine, "getCurrentParallel", "getMaxParallel", "getParallel", "getMaxParallelAmount");
            boolean isAbsolute = CompatGregtechHatches.EnergyHatches.extractBoolean(machine, "isAbsolute", "isExact", "isFixedEnergy", "isPowerConstant", "isEnergyFree", "hasFixedEnergy");

            maxPar = inspectInstanceFieldsForParallel(machine, maxPar);
            isAbsolute = inspectInstanceFieldsForAbsolute(machine, isAbsolute);

            if (!isAbsolute && BASE_HATCH_CLS != null && machine.getClass() != BASE_HATCH_CLS) {
                isAbsolute = checkRecipeModifierOverride(machine);
            }

            return maxPar > 0 ? new ParallelStats(maxPar, isAbsolute) : null;
        }

        private static int inspectInstanceFieldsForParallel(Object machine, int currentMaxPar) {
            if (currentMaxPar > 0) return currentMaxPar;
            Class<?> curr = machine.getClass();
            while (curr != null && curr != Object.class) {
                int found = scanClassFieldsForParallel(machine, curr);
                if (found > 0) return found;
                curr = curr.getSuperclass();
            }
            return currentMaxPar;
        }

        private static int scanClassFieldsForParallel(Object machine, Class<?> clazz) {
            for (Field f : clazz.getDeclaredFields()) {
                int parallel = tryReadParallelField(machine, f);
                if (parallel > 0) return parallel;
            }
            return 0;
        }

        private static int tryReadParallelField(Object machine, Field f) {
            String fName = f.getName().toLowerCase(Locale.ROOT);
            if (!fName.equals("maxparallel") && !fName.equals("currentparallel") && !fName.equals("parallel")) {
                return 0;
            }
            try {
                f.setAccessible(true);
                Object v = f.get(machine);
                if (v instanceof Number n && n.intValue() > 0) {
                    return n.intValue();
                }
            } catch (ReflectiveOperationException ignored) {}
            return 0;
        }

        private static boolean inspectInstanceFieldsForAbsolute(Object machine, boolean currentAbsolute) {
            if (currentAbsolute) return true;
            Class<?> curr = machine.getClass();
            while (curr != null && curr != Object.class) {
                if (scanClassFieldsForAbsolute(machine, curr)) return true;
                curr = curr.getSuperclass();
            }
            return currentAbsolute;
        }

        private static boolean scanClassFieldsForAbsolute(Object machine, Class<?> clazz) {
            for (Field f : clazz.getDeclaredFields()) {
                if (tryReadAbsoluteField(machine, f)) return true;
            }
            return false;
        }

        private static boolean tryReadAbsoluteField(Object machine, Field f) {
            String fName = f.getName().toLowerCase(Locale.ROOT);
            if (!fName.equals("isabsolute") && !fName.equals("isfixedenergy") && !fName.equals("powerconstant") && !fName.equals("energyfree")) {
                return false;
            }
            try {
                f.setAccessible(true);
                Object v = f.get(machine);
                if (v instanceof Boolean b && b) {
                    return true;
                }
            } catch (ReflectiveOperationException ignored) {}
            return false;
        }

        private static boolean checkRecipeModifierOverride(Object machine) {
            for (Method m : machine.getClass().getMethods()) {
                if (m.getName().equals("modifyRecipe") && m.getDeclaringClass() != BASE_HATCH_CLS) {
                    return true;
                }
            }
            return false;
        }

        private static Object getOrCreateDummyHolderProxy() {
            if (DUMMY_HOLDER_PROXY != null) {
                return DUMMY_HOLDER_PROXY;
            }
            if (HOLDER_CLS == null) {
                return null;
            }
            synchronized (Parallel.class) {
                if (DUMMY_HOLDER_PROXY == null) {
                    try {
                        DUMMY_HOLDER_PROXY = Proxy.newProxyInstance(
                                HOLDER_CLS.getClassLoader(),
                                new Class<?>[]{HOLDER_CLS},
                                (proxy, method, args) -> {
                                    Class<?> ret = method.getReturnType();
                                    if (ret == boolean.class) return false;
                                    if (ret == int.class || ret == byte.class || ret == short.class) return 0;
                                    if (ret == long.class) return 0L;
                                    if (ret == float.class) return 0f;
                                    if (ret == double.class) return 0d;
                                    return null;
                                }
                        );
                    } catch (IllegalArgumentException | SecurityException ignored) {}
                }
            }
            return DUMMY_HOLDER_PROXY;
        }

        public static void discoverGTCEuParallelHatches(List<CoreCatalogAddon> collector) {
            if (collector == null) return;

            boolean registrySuccess = scanMachinesFromRegistry(collector);
            if (!registrySuccess || collector.stream().noneMatch(a -> a.getCategory() == CoreCatalogAddon.Category.PARALLEL)) {
                registerDefaultParallelHatches(collector);
            }
        }

        private static boolean scanMachinesFromRegistry(List<CoreCatalogAddon> collector) {
            if (MACHINES_FIELD == null) return false;
            boolean foundAny = false;
            try {
                Object machinesRegistry = MACHINES_FIELD.get(null);
                if (machinesRegistry instanceof Iterable<?> iterable) {
                    for (Object machineDef : iterable) {
                        if (machineDef == null) continue;
                        if (processParallelMachineDefinition(machineDef, collector)) {
                            foundAny = true;
                        }
                    }
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return foundAny;
        }

        private static boolean processParallelMachineDefinition(Object machineDef, List<CoreCatalogAddon> collector) {
            try {
                Method mGetId = machineDef.getClass().getMethod("getId");
                ResourceLocation id = (ResourceLocation) mGetId.invoke(machineDef);
                if (id == null) return false;

                String path = id.getPath().toLowerCase(Locale.ROOT);
                if (!path.contains("parallel")) return false;

                ParallelStats stats = extractStatsFromMachineDef(machineDef);
                if (stats == null) {
                    stats = getParallelStats(id.toString());
                }

                if (stats != null && stats.maxParallel() > 1) {
                    ItemStack stack = getItemStackForDef(machineDef, id);
                    String name = stack != null && !stack.isEmpty() ? stack.getHoverName().getString() : formatDisplayName(id);
                    String desc = stats.isAbsolute()
                            ? Component.translatable("gui.gtcalcboard.addon.absolute_parallel_hatch_desc", String.valueOf(stats.maxParallel())).getString()
                            : Component.translatable("gui.gtcalcboard.addon.parallel_hatch_desc", String.valueOf(stats.maxParallel())).getString();

                    CompatGregtechAddons.ParallelHatch addon = new CompatGregtechAddons.ParallelHatch(id.toString(), name, desc, id, stats.maxParallel(), stats.isAbsolute());
                    if (stack != null) addon.setItemStackSample(stack);
                    addon.setDiscoverySource("GTCEu Machine Registry [" + id + "]");
                    if (!containsAddonId(collector, addon.getId())) {
                        collector.add(addon);
                    }
                    return true;
                }
            } catch (ReflectiveOperationException ignored) {}
            return false;
        }

        public static void registerDefaultParallelHatches(List<CoreCatalogAddon> collector) {
            boolean isStarT = com.gtceu.calcboard.CoreUtil.ModCompat.isStarTLoaded();
            Object[][] tiers = new Object[][]{
                    {"ev", "EV", 4},
                    {"iv", "IV", isStarT ? 8 : 16},
                    {"luv", "LuV", 64},
                    {"zpm", "ZPM", 256},
                    {"uv", "UV", 1024},
                    {"uhv", "UHV", 4096},
                    {"uev", "UEV", 16384},
                    {"uiv", "UIV", 65536},
                    {"uxv", "UXV", 262144},
                    {"opv", "OpV", 1048576},
                    {"max", "MAX", 4194304}
            };

            for (Object[] t : tiers) {
                String code = (String) t[0];
                String tierName = (String) t[1];
                int par = (int) t[2];

                ResourceLocation id = ResourceLocation.tryParse("gtceu:" + code + "_parallel_hatch");
                String name = tierName + " Parallel Control Hatch";
                String desc = Component.translatable("gui.gtcalcboard.addon.parallel_hatch_desc", String.valueOf(par)).getString();

                CompatGregtechAddons.ParallelHatch addon = new CompatGregtechAddons.ParallelHatch(id.toString(), name, desc, id, par, false);
                if (!containsAddonId(collector, addon.getId())) {
                    collector.add(addon);
                }
            }
        }

        private static boolean containsAddonId(List<CoreCatalogAddon> list, String id) {
            for (CoreCatalogAddon a : list) {
                if (a.getId().equals(id)) return true;
            }
            return false;
        }

        private static ItemStack getItemStackForDef(Object machineDef, ResourceLocation id) {
            try {
                Method mAsItem = machineDef.getClass().getMethod("asItem");
                Object itemObj = mAsItem.invoke(machineDef);
                if (itemObj instanceof Item item) {
                    return new ItemStack(item);
                }
            } catch (ReflectiveOperationException ignored) {}

            if (ForgeRegistries.ITEMS != null) {
                Item item = ForgeRegistries.ITEMS.getValue(id);
                if (item != null && item != net.minecraft.world.item.Items.AIR) {
                    return new ItemStack(item);
                }
            }
            return null;
        }

        private static String formatDisplayName(ResourceLocation id) {
            if (id == null) return "";
            String[] parts = id.getPath().split("_");
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                if (!p.isEmpty()) {
                    sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1)).append(" ");
                }
            }
            return sb.toString().trim();
        }

        public static CompatGregtechAddons.ParallelHatch parseParallelHatch(ItemStack stack, ResourceLocation id) {
            ParallelStats stats = getParallelStats(stack);
            if (stats == null || stats.maxParallel() <= 1) {
                return null;
            }

            String name = stack.getHoverName().getString();
            int parallel = stats.maxParallel();
            boolean isAbsolute = stats.isAbsolute();

            String desc = isAbsolute
                    ? Component.translatable("gui.gtcalcboard.addon.absolute_parallel_hatch_desc", String.valueOf(parallel)).getString()
                    : Component.translatable("gui.gtcalcboard.addon.parallel_hatch_desc", String.valueOf(parallel)).getString();

            CompatGregtechAddons.ParallelHatch addon = new CompatGregtechAddons.ParallelHatch(id.toString(), name.isEmpty() ? id.getPath() : name, desc, id, parallel, isAbsolute);
            addon.setItemStackSample(stack);
            addon.setDiscoverySource("GTCEu MetaMachine Parallel Hatch API [" + id + "]");
            return addon;
        }
    }

    /**
     * Dedicated helper for GTCEu Fusion Reactor tier calculation, start EU requirements,
     * and minimum voltage tier resolutions.
     */
    public static final class Fusion {

        private Fusion() {}

        public static final ResourceLocation FUSION_REACTOR_CATEGORY = ResourceLocation.tryParse("gtceu:fusion_reactor");

        public static final ResourceLocation FUSION_MK1 = ResourceLocation.tryParse("gtceu:luv_fusion_reactor");
        public static final ResourceLocation FUSION_MK2 = ResourceLocation.tryParse("gtceu:zpm_fusion_reactor");
        public static final ResourceLocation FUSION_MK3 = ResourceLocation.tryParse("gtceu:uv_fusion_reactor");
        public static final ResourceLocation FUSION_MK4 = ResourceLocation.tryParse("gtceu:uev_fusion_reactor");
        public static final ResourceLocation FUSION_MK5 = ResourceLocation.tryParse("gtceu:uxv_fusion_reactor");

        public static final ResourceLocation START_REFLECTOR_FUSION_I = ResourceLocation.tryParse("start_core:reflector_fusion_reactor_i");
        public static final ResourceLocation START_REFLECTOR_FUSION_II = ResourceLocation.tryParse("start_core:reflector_fusion_reactor_ii");
        public static final ResourceLocation START_REFLECTOR_FUSION_III = ResourceLocation.tryParse("start_core:reflector_fusion_reactor_iii");
        public static final ResourceLocation START_REFLECTOR_FUSION = ResourceLocation.tryParse("start_core:reflector_fusion_reactor");

        public static final ResourceLocation GT_REFLECTOR_FUSION_I = ResourceLocation.tryParse("gtceu:reflector_fusion_reactor_i");
        public static final ResourceLocation GT_REFLECTOR_FUSION_II = ResourceLocation.tryParse("gtceu:reflector_fusion_reactor_ii");
        public static final ResourceLocation GT_REFLECTOR_FUSION_III = ResourceLocation.tryParse("gtceu:reflector_fusion_reactor_iii");
        public static final ResourceLocation GT_REFLECTOR_FUSION = ResourceLocation.tryParse("gtceu:reflector_fusion_reactor");

        private static final java.util.Set<ResourceLocation> FUSION_CATEGORIES = java.util.Set.of(
                FUSION_REACTOR_CATEGORY,
                START_REFLECTOR_FUSION_I,
                START_REFLECTOR_FUSION_II,
                START_REFLECTOR_FUSION_III,
                START_REFLECTOR_FUSION,
                GT_REFLECTOR_FUSION_I,
                GT_REFLECTOR_FUSION_II,
                GT_REFLECTOR_FUSION_III,
                GT_REFLECTOR_FUSION
        );

        private static final java.util.Set<ResourceLocation> FUSION_MACHINES = java.util.Set.of(
                FUSION_MK1,
                FUSION_MK2,
                FUSION_MK3,
                FUSION_MK4,
                FUSION_MK5,
                START_REFLECTOR_FUSION_I,
                START_REFLECTOR_FUSION_II,
                START_REFLECTOR_FUSION_III,
                START_REFLECTOR_FUSION,
                GT_REFLECTOR_FUSION_I,
                GT_REFLECTOR_FUSION_II,
                GT_REFLECTOR_FUSION_III,
                GT_REFLECTOR_FUSION
        );

        public static boolean isFusionCategory(ResourceLocation catId) {
            return catId != null && FUSION_CATEGORIES.contains(catId);
        }

        public static boolean isFusionMachine(ResourceLocation icon) {
            return icon != null && FUSION_MACHINES.contains(icon);
        }

        public static boolean isFusion(CoreModelNode node) {
            if (node == null) return false;
            if (node.getEuToStart() > 0 || node.getRequiredReflectorTier() > 0) return true;
            if (isFusionCategory(node.getRecipeCategoryId())) return true;
            return isFusionMachine(node.getMachineIcon());
        }

        public static int getFusionTier(CoreModelNode node) {
            if (node == null) return 1;
            long startEU = node.getEuToStart();
            if (startEU > 0) {
                if (startEU <= 160_000_000L) return 1;
                if (startEU <= 320_000_000L) return 2;
                if (startEU <= 640_000_000L) return 3;
                return 4;
            }
            ResourceLocation icon = node.getMachineIcon();
            if (icon != null) {
                if (FUSION_MK2.equals(icon) || START_REFLECTOR_FUSION_II.equals(icon) || GT_REFLECTOR_FUSION_II.equals(icon)) return 2;
                if (FUSION_MK3.equals(icon) || START_REFLECTOR_FUSION_III.equals(icon) || GT_REFLECTOR_FUSION_III.equals(icon)) return 3;
                if (FUSION_MK4.equals(icon)) return 4;
                if (FUSION_MK5.equals(icon)) return 5;
            }
            return 1;
        }

        public static CoreModelTypes.Voltage getMinFusionVoltageTier(CoreModelNode node) {
            int fTier = getFusionTier(node);
            return fTier == 1 ? CoreModelTypes.Voltage.LuV 
                    : (fTier == 2 ? CoreModelTypes.Voltage.ZPM 
                    : (fTier == 3 ? CoreModelTypes.Voltage.UV 
                    : (fTier == 4 ? CoreModelTypes.Voltage.UEV : CoreModelTypes.Voltage.UXV)));
        }

        public static int getReflectorOverclockDelta(CoreModelNode node) {
            if (node == null || !isFusion(node)) return 0;
            int req = node.getRequiredReflectorTier();
            if (req <= 0) return 0;
            int inst = node.getInstalledReflectorTier();
            return Math.max(0, inst - req);
        }
    }
}
