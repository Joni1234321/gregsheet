package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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

        /** Stores the stats under the id with and without its "_block" suffix. */
        private static void registerCoil(String key, int temp, int pyro, int crack, int chemSpd, int chemEut, int smelterPar) {
            CoilStats stats = new CoilStats(temp, pyro, crack, chemSpd, chemEut, smelterPar);
            STATS_CACHE.put(key, stats);
            STATS_CACHE.put(key.endsWith("_block") ? key.substring(0, key.length() - "_block".length()) : key + "_block", stats);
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

        /** The eight GTCEu coils offered when the catalog has none, with their short names. */
        private static final String[][] STANDARD_COILS = {
                {"gtceu:cupronickel_coil_block", "Cupronickel"}, {"gtceu:kanthal_coil_block", "Kanthal"},
                {"gtceu:nichrome_coil_block", "Nichrome"}, {"gtceu:rtm_alloy_coil_block", "RTM Alloy"},
                {"gtceu:hssg_coil_block", "HSS-G"}, {"gtceu:naquadah_coil_block", "Naquadah"},
                {"gtceu:trinium_coil_block", "Trinium"}, {"gtceu:tritanium_coil_block", "Tritanium"}};

        public record CoilStats(int temperature, int pyrolyseSpeedPercent, int crackingEnergyPercent,
                                int chemicalSpeedPercent, int chemicalEnergyPercent, int smelterParallel) {
            public static final CoilStats DEFAULT = new CoilStats(1800, 100, 100, 75, 100, 16);
        }

        public static boolean isHeatingCoil(ResourceLocation id) {
            if (id == null) return false;
            CoilStats stats = getCoilStats(id.toString());
            return stats != null && stats.temperature() > 0;
        }

        private static CoilStats getCoilStats(Block block) {
            CoilStats stats = extractStatsFromBlockObject(block);
            if (stats != null) return stats;
            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
            return id != null ? getCoilStats(id.toString()) : null;
        }

        public static CoilStats getCoilStats(String coilIdentifier) {
            if (coilIdentifier == null || coilIdentifier.isEmpty()) return null;
            String key = coilIdentifier.toLowerCase().trim();
            CoilStats stats = STATS_CACHE.get(key);
            if (stats == null) stats = STATS_CACHE.get(key.endsWith("_block") ? key.substring(0, key.length() - "_block".length()) : key + "_block");
            if (stats != null) return stats;
            stats = computeCoilStatsFromRegistry(key);
            if (stats != null) STATS_CACHE.put(key, stats);
            return stats;
        }

        private static CoilStats computeCoilStatsFromRegistry(String key) {
            ResourceLocation id = ResourceLocation.tryParse(key.contains(":") ? key : "gtceu:" + key);
            if (id == null) return null;
            Block block = ForgeRegistries.BLOCKS.getValue(id);
            if (block != null && block != Blocks.AIR) {
                CoilStats stats = extractStatsFromBlockObject(block);
                if (stats != null) return stats;
            }
            return ForgeRegistries.ITEMS.getValue(id) instanceof BlockItem bi ? extractStatsFromBlockObject(bi.getBlock()) : null;
        }

        /** Reads a GTCEu ICoilType; the bonuses follow GTCEu's per-tier coil formulas when the type does not give them. */
        private static CoilStats extractStatsFromBlockObject(Object blockObj) {
            Object coilTypeObj = resolveCoilTypeObject(blockObj);
            if (coilTypeObj == null) return null;

            int heat = extractInt(coilTypeObj, "getCoilTemperature", "getTemperature");
            if (heat <= 0) return null;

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
            for (Class<?> iface : obj.getClass().getInterfaces()) {
                if (iface.getName().endsWith("ICoilType")) return obj;
            }
            try {
                if (obj.getClass().getMethod("getCoilTemperature").getParameterCount() == 0) return obj;
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            for (String mName : new String[] {"getCoilType", "coilType"}) {
                try {
                    Method m = obj.getClass().getMethod(mName);
                    m.setAccessible(true);
                    Object res = m.invoke(obj);
                    if (res != null) return res;
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            for (Class<?> curr = obj.getClass(); curr != null && curr != Object.class; curr = curr.getSuperclass()) {
                try {
                    Field f = curr.getDeclaredField("coilType");
                    f.setAccessible(true);
                    Object res = f.get(obj);
                    if (res != null) return res;
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return obj.getClass().getSimpleName().equals("CoilBlock") ? obj : null;
        }

        /** The first of the named no-argument methods, or else public fields, that gives a number. */
        private static int extractInt(Object target, String... methodNames) {
            for (String mName : methodNames) {
                try {
                    Method m = target.getClass().getMethod(mName);
                    m.setAccessible(true);
                    if (m.invoke(target) instanceof Number n) return n.intValue();
                } catch (ReflectiveOperationException | LinkageError ignored) {}
                try {
                    Field f = target.getClass().getField(mName);
                    f.setAccessible(true);
                    if (f.get(target) instanceof Number n) return n.intValue();
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return 0;
        }

        private static CompatGregtechAddons.Coil coilAddon(ResourceLocation id, String name, CoilStats stats, ItemStack sample) {
            CompatGregtechAddons.Coil addon = new CompatGregtechAddons.Coil(id.toString(), name, formatCoilDescription(stats), id, stats);
            if (sample != null) addon.setItemStackSample(sample);
            addon.setDiscoverySource("GTCEu ICoilType Block API [" + id + "]");
            return addon;
        }

        public static CompatGregtechAddons.Coil parseCoilBlock(ItemStack stack, ResourceLocation id) {
            if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof BlockItem bi)) return null;
            CoilStats stats = getCoilStats(bi.getBlock());
            if (stats == null || stats.temperature() <= 0) return null;
            String name = stack.getHoverName().getString();
            return coilAddon(id, name.isEmpty() ? id.toString() : name, stats, stack);
        }

        private static String formatCoilDescription(CoilStats stats) {
            String desc = String.format(Locale.ROOT, "Heat: %d K\nSmelter: %dx Par\nPyrolyse: %d%% Spd\nCracking: %d%% Energy",
                    stats.temperature(), stats.smelterParallel(), stats.pyrolyseSpeedPercent(), stats.crackingEnergyPercent());
            if (CoreUtil.ModCompat.isStarTLoaded() || CompatStarTech.Reflection.isStarTLoaded()) {
                desc += String.format(Locale.ROOT, "\nChemical Reactor: %d%% Spd, %d%% Energy", stats.chemicalSpeedPercent(), stats.chemicalEnergyPercent());
            }
            return desc;
        }

        public static void discoverGTCEuCoils(List<CoreCatalogAddon> list) {
            if (ForgeRegistries.BLOCKS == null) return;
            for (Map.Entry<net.minecraft.resources.ResourceKey<Block>, Block> entry : ForgeRegistries.BLOCKS.getEntries()) {
                ResourceLocation id = entry.getKey().location();
                if (!id.getPath().toLowerCase(Locale.ROOT).contains("coil")) continue;
                Block block = entry.getValue();
                CoilStats stats = extractStatsFromBlockObject(block);
                if (stats == null || stats.temperature() <= 0) continue;
                ItemStack stack = new ItemStack(block.asItem());
                String displayName = !stack.isEmpty() ? stack.getHoverName().getString() : block.getName().getString();
                CompatGregtechAddons.Coil addon = coilAddon(id, displayName, stats, stack.isEmpty() ? null : stack);
                if (!CompatGregtechAddons.Crawler.containsAddonId(list, addon.getId())) list.add(addon);
            }
        }

        public static CoreCatalogAddon tailorCoilAddon(CoreCatalogAddon source, CoreModelNode node) {
            if (source == null) return null;
            CoreCatalogAddon cp = source.copy();
            if (source.getCategory() == CoreCatalogAddon.Category.COIL && node != null) CoilModifiers.applyCoilModifiers(node, cp);
            return cp;
        }

        private static List<CoreCatalogAddon> getStandardCoils() {
            List<CoreCatalogAddon> list = new ArrayList<>();
            for (String[] coil : STANDARD_COILS) {
                CoilStats stats = STATS_CACHE.getOrDefault(coil[0], CoilStats.DEFAULT);
                CompatGregtechAddons.Coil addon = new CompatGregtechAddons.Coil(coil[0], coil[1], formatCoilDescription(stats), ResourceLocation.tryParse(coil[0]), stats);
                addon.setDiscoverySource("GTCEu Standard Coil Specification");
                list.add(addon);
            }
            return list;
        }

        private static int coilTemperature(CoreCatalogAddon coil) {
            return coil instanceof CompatGregtechAddons.Coil c ? c.getCoilTemperature() : getCoilStats(coil.getId()).temperature();
        }

        /** Catalog coils plus the standard ones, coolest first; an unknown temperature counts as 1800K. */
        public static List<CoreCatalogAddon> getAllCoils() {
            Map<String, CoreCatalogAddon> map = new LinkedHashMap<>();
            List<CoreCatalogAddon> catalogCoils = CoreCatalogAddon.Catalog.getInstance().getAddonsByCategory(CoreCatalogAddon.Category.COIL);
            if (catalogCoils != null) {
                for (CoreCatalogAddon c : catalogCoils) {
                    if (c != null && c.getId() != null) map.putIfAbsent(c.getId(), c);
                }
            }
            for (CoreCatalogAddon std : getStandardCoils()) map.putIfAbsent(std.getId(), std);

            List<CoreCatalogAddon> list = new ArrayList<>(map.values());
            list.sort(Comparator.<CoreCatalogAddon>comparingInt(c -> {
                int temp = coilTemperature(c);
                return temp <= 0 ? 1800 : temp;
            }).thenComparing(CoreCatalogAddon::getName));
            return list;
        }

        public static String getCoilShortLabel(CoreCatalogAddon coil) {
            if (coil == null) return "Coil";
            int temp = coilTemperature(coil);
            if (temp <= 0) temp = 1800;

            String name = coil.getName();
            if (name == null || name.isBlank()) {
                name = coil.getId();
                if (name.contains(":")) name = name.substring(name.indexOf(':') + 1);
            }
            name = name.replace(" Coil Block", "").replace(" Alloy", "").replace(" Coil", "").replace(" Block", "").trim();
            name = switch (name.toLowerCase(Locale.ROOT)) {
                case "cupronickel" -> "Cupro";
                case "kanthal" -> "Kanth";
                case "nichrome" -> "Nich";
                case "rtm" -> "RTM";
                case "hss-g" -> "HSSG";
                case "naquadah" -> "Naq";
                case "trinium" -> "Trin";
                case "tritanium" -> "Trit";
                default -> name;
            };
            return name + " " + String.format(Locale.ROOT, "%.1fk", temp / 1000.0);
        }

        private static CoreCatalogAddon getInstalledCoil(CoreModelNode node) {
            for (CoreCatalogAddon a : node.getAddons()) {
                if (a != null && a.getCategory() == CoreCatalogAddon.Category.COIL) return a;
            }
            return null;
        }

        /** The installed coil's heat; a coil multiblock without one counts as cupronickel (1800K). */
        public static int getInstalledCoilTemperature(CoreModelNode node) {
            if (node == null || CompatStarTech.HellForge.isHellForge(node)) return 0;
            CoreCatalogAddon installed = getInstalledCoil(node);
            if (installed instanceof CompatGregtechAddons.Coil c) return c.getCoilTemperature();
            if (installed != null) {
                CoilStats stats = getCoilStats(installed.getId());
                if (stats != null && stats.temperature() > 0) return stats.temperature();
            }
            boolean isCoilMb = node.isMultiblock() && (node.getMachineIcon() != null ? CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon())
                    : node.getMultiblockWorkstation() != null ? CoreCatalogMultiblocks.isCoilMultiblock(node.getMultiblockWorkstation())
                    : CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId()));
            return isCoilMb ? 1800 : 0;
        }

        public static int getInstalledCoilSmelterParallel(CoreModelNode node) {
            if (node == null) return 16;
            if (CompatStarTech.HellForge.isHellForge(node)) return 0;
            CoreCatalogAddon installed = getInstalledCoil(node);
            CoilStats stats = installed != null ? getCoilStats(installed.getId()) : null;
            return stats != null && stats.smelterParallel() > 0 ? stats.smelterParallel() : 16;
        }

        /** The coolest coil that reaches the temperature, else the hottest there is. */
        public static CoreCatalogAddon getCoilForTemperature(int requiredTemp) {
            List<CoreCatalogAddon> coils = getAllCoils();
            for (CoreCatalogAddon c : coils) {
                if (coilTemperature(c) >= requiredTemp) return c;
            }
            return !coils.isEmpty() ? coils.get(coils.size() - 1) : null;
        }

        public static void installCoil(CoreModelNode node, CoreCatalogAddon coilAddon) {
            if (node == null) return;
            if (CompatStarTech.HellForge.isHellForge(node)) {
                CompatStarTech.HellForge.ensureDefaultHeat(node);
                return;
            }
            node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.COIL);
            if (coilAddon != null) node.getAddons().add(tailorCoilAddon(coilAddon, node));
            node.markOverclockDirty();
        }
    }

    /**
     * Works out how a GTCEu coil machine uses its coil, from its class, its recipe modifiers and recipe types,
     * with a list of known machines as fallback.
     */
    public static final class CoilModifiers {

        private CoilModifiers() {}

        public enum CoilMachineKind {
            BLAST_FURNACE, PYROLYSE_OVEN, CRACKING_UNIT, CHEMICAL_REACTOR, MULTI_SMELTER, LIQUEFACTION_TOWER, CUSTOM_COIL_MULTIBLOCK, GENERIC
        }

        public record CustomCoilMultiplier(double durationMultiplier, double energyMultiplier, int parallelMultiplier, int baseParallel) {
            public static final CustomCoilMultiplier DEFAULT = new CustomCoilMultiplier(0.0, 0.0, 0, 1);
        }

        public record CoilMachineSpec(CoilMachineKind kind, CustomCoilMultiplier customMultiplier) {
            public static final CoilMachineSpec GENERIC = new CoilMachineSpec(CoilMachineKind.GENERIC, CustomCoilMultiplier.DEFAULT);

            static CoilMachineSpec of(CoilMachineKind kind) {
                return new CoilMachineSpec(kind, CustomCoilMultiplier.DEFAULT);
            }
        }

        private static final Class<?> COIL_WORKABLE_CLS;
        private static final Field CONFIG_HOLDER_INSTANCE_FIELD;
        private static final Field MACHINES_CONFIG_FIELD;
        private static final Field LCR_COIL_BENEFITS_FIELD;
        private static final Map<ResourceLocation, CoilMachineSpec> SPEC_CACHE = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, CoilMachineKind> KNOWN_COIL_MACHINE_KINDS = Map.of(
                ResourceLocation.tryParse("gtceu:pyrolyse_oven"), CoilMachineKind.PYROLYSE_OVEN,
                ResourceLocation.tryParse("gtceu:liquefaction_tower"), CoilMachineKind.PYROLYSE_OVEN,
                ResourceLocation.tryParse("gtceu:nuclear_fuel_factory"), CoilMachineKind.PYROLYSE_OVEN,
                ResourceLocation.tryParse("gtceu:electric_blast_furnace"), CoilMachineKind.BLAST_FURNACE,
                ResourceLocation.tryParse("gtceu:alloy_blast_smelter"), CoilMachineKind.BLAST_FURNACE,
                ResourceLocation.tryParse("gtceu:mega_blast_furnace"), CoilMachineKind.BLAST_FURNACE,
                ResourceLocation.tryParse("gtceu:cracking_unit"), CoilMachineKind.CRACKING_UNIT,
                ResourceLocation.tryParse("gtceu:cracker"), CoilMachineKind.CRACKING_UNIT,
                ResourceLocation.tryParse("gtceu:super_cracker"), CoilMachineKind.CRACKING_UNIT,
                ResourceLocation.tryParse("gtceu:multi_smelter"), CoilMachineKind.MULTI_SMELTER);
        private static final Set<ResourceLocation> KNOWN_CHEMICAL_REACTOR_IDS = Set.of(
                ResourceLocation.tryParse("gtceu:large_chemical_reactor"),
                ResourceLocation.tryParse("gtceu:extreme_chemical_reactor"),
                ResourceLocation.tryParse("gtceu:industrial_chemical_reactor"));

        static {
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
                lcrField = Class.forName("com.gregtechceu.gtceu.config.ConfigHolder$MachineConfigs").getField("lcrCoilBenefits");
            } catch (Throwable ignored) {}
            CONFIG_HOLDER_INSTANCE_FIELD = instanceField;
            MACHINES_CONFIG_FIELD = machinesField;
            LCR_COIL_BENEFITS_FIELD = lcrField;
        }

        /** Chemical reactors get coil bonuses on Star Technology, or when GTCEu's lcrCoilBenefits config is on. */
        public static boolean isStarTCoilReactor() {
            if (CoreUtil.ModCompat.isStarTLoaded() || CompatStarTech.Reflection.isStarTLoaded()) return true;
            if (LCR_COIL_BENEFITS_FIELD == null || MACHINES_CONFIG_FIELD == null || CONFIG_HOLDER_INSTANCE_FIELD == null) return false;
            try {
                Object instance = CONFIG_HOLDER_INSTANCE_FIELD.get(null);
                Object machines = instance != null ? MACHINES_CONFIG_FIELD.get(instance) : null;
                return machines != null && LCR_COIL_BENEFITS_FIELD.getBoolean(machines);
            } catch (Throwable ignored) {
                return false;
            }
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
                if (CompatGregtechReflection.isGenerator(def)) return CoilMachineSpec.GENERIC;

                Class<?> machineClass = CompatGregtechReflection.getMachineClass(def);
                boolean isCoilCandidate = (machineClass != null && CompatGregtechReflection.isCoilWorkableClass(machineClass))
                        || CompatGregtechReflection.isMultiblockDefinition(def);
                if (!isCoilCandidate) return CoilMachineSpec.GENERIC;

                CoilMachineKind kind = inspectRecipeModifiers(def);
                if (kind == null || kind == CoilMachineKind.GENERIC) kind = inspectRecipeTypes(def);
                if (kind != null && kind != CoilMachineKind.GENERIC) return CoilMachineSpec.of(kind);
                return machineClass != null ? resolveSpecFromMachineClass(def, machineClass) : CoilMachineSpec.GENERIC;
            } catch (Throwable ignored) {}
            return inspectFallback(machineId);
        }

        private static CoilMachineSpec resolveSpecFromMachineClass(Object def, Class<?> machineClass) {
            CoilMachineKind kindFromClass = classifyByMachineClass(machineClass);
            if (kindFromClass == CoilMachineKind.CUSTOM_COIL_MULTIBLOCK) {
                CustomCoilMultiplier multiplier = extractCustomMultiplier(machineClass);
                if (multiplier.durationMultiplier() > 0 || multiplier.energyMultiplier() > 0 || multiplier.parallelMultiplier() > 0) {
                    return new CoilMachineSpec(CoilMachineKind.CUSTOM_COIL_MULTIBLOCK, multiplier);
                }
                return CoilMachineSpec.GENERIC;
            }
            return kindFromClass != CoilMachineKind.GENERIC ? CoilMachineSpec.of(kindFromClass) : CoilMachineSpec.GENERIC;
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

        /** By the modifier's registered name, else by a text dump of the object (KubeJS modifiers are wrapped in Rhino objects). */
        public static CoilMachineKind classifyModifierObject(Object modifier) {
            if (modifier == null) return null;
            String modId = CompatGregtechReflection.getRecipeModifierName(modifier);
            if (modId != null && !modId.isBlank()) {
                CoilMachineKind directKind = matchModifierDescriptor(modId.toLowerCase(Locale.ROOT));
                if (directKind != null) return directKind;
            }
            StringBuilder sb = new StringBuilder();
            collectDescriptor(modifier, sb, 0);
            return matchModifierDescriptor(sb.toString().toLowerCase(Locale.ROOT));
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
            if (desc.contains("smelter")) return CoilMachineKind.MULTI_SMELTER;
            if (desc.contains("chemical_reactor") || desc.contains("chemicalreactor")) return CoilMachineKind.CHEMICAL_REACTOR;
            if (desc.contains("chemical")) return isStarTCoilReactor() ? CoilMachineKind.CHEMICAL_REACTOR : CoilMachineKind.GENERIC;
            return null;
        }

        private static CoilMachineKind inspectRecipeTypes(Object def) {
            try {
                List<Object> recipeTypes = CompatGregtechReflection.getRecipeTypes(def);
                if (recipeTypes != null) {
                    for (Object rt : recipeTypes) {
                        ResourceLocation rtId = CoreCatalogMultiblocks.extractRecipeTypeId(rt);
                        if (rtId == null) continue;
                        CoilMachineKind known = KNOWN_COIL_MACHINE_KINDS.get(rtId);
                        if (known != null) return known;
                        if (KNOWN_CHEMICAL_REACTOR_IDS.contains(rtId) && isStarTCoilReactor()) return CoilMachineKind.CHEMICAL_REACTOR;
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static CoilMachineKind classifyByMachineClass(Class<?> machineClass) {
            if (COIL_WORKABLE_CLS == null || !COIL_WORKABLE_CLS.isAssignableFrom(machineClass)) return CoilMachineKind.GENERIC;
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

        /** Addon coil machines keep their per-coil-level bonuses in static fields. */
        private static CustomCoilMultiplier extractCustomMultiplier(Class<?> machineClass) {
            double durationMult = 0.0;
            double energyMult = 0.0;
            int parMult = 0;
            int basePar = 1;
            try {
                for (Field f : machineClass.getDeclaredFields()) {
                    String fName = f.getName().toLowerCase(Locale.ROOT);
                    f.setAccessible(true);
                    if (fName.contains("durationmultiplier") || fName.contains("speedmultiplier")) durationMult = f.getDouble(null);
                    else if (fName.contains("energymultiplier") || fName.contains("eutmultiplier")) energyMult = f.getDouble(null);
                    else if (fName.contains("parallelmultiplier") || fName.contains("parallelperlevel")) parMult = f.getInt(null);
                    else if (fName.contains("baseparallel")) basePar = f.getInt(null);
                }
            } catch (Throwable ignored) {}
            return new CustomCoilMultiplier(durationMult, energyMult, parMult, basePar);
        }

        private static CoilMachineSpec inspectFallback(ResourceLocation id) {
            CoilMachineKind knownKind = KNOWN_COIL_MACHINE_KINDS.get(id);
            if (knownKind != null) return CoilMachineSpec.of(knownKind);
            if (KNOWN_CHEMICAL_REACTOR_IDS.contains(id) && isStarTCoilReactor()) return CoilMachineSpec.of(CoilMachineKind.CHEMICAL_REACTOR);
            return CoilMachineSpec.GENERIC;
        }

        /** Sets the coil addon's duration, EU/t and parallel multipliers for the machine it goes into, by GTCEu's coil rules. */
        static void applyCoilModifiers(CoreModelNode node, CoreCatalogAddon coilAddon) {
            ResourceLocation targetId = node.getMachineIcon();
            if (targetId == null) targetId = node.getMultiblockWorkstation();
            if (targetId == null && node.getRecipeCategoryId() != null) {
                var cap = CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
                targetId = cap != null && cap.defaultWorkstation() != null ? cap.defaultWorkstation() : node.getRecipeCategoryId();
            }
            if (targetId == null) return;

            CoilMachineSpec spec = getCoilMachineSpec(targetId);
            int reqTemp = node.getRecipeTemperature();
            int coilTemp = coilAddon.getCoilTemperature();
            // Only the blast furnace gets perfect overclocks from its coil; it sets the count itself below.
            node.getProperties().set(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0);
            double duration = 1.0;
            double eut = 1.0;
            int parallel = 1;

            switch (spec.kind()) {
                case BLAST_FURNACE, GENERIC -> {
                    applyBlastFurnaceModifier(node, coilAddon, reqTemp, coilTemp, spec.kind() == CoilMachineKind.BLAST_FURNACE);
                    return;
                }
                case PYROLYSE_OVEN, LIQUEFACTION_TOWER -> {
                    int pyroSpeed = coilAddon.getPyrolyseSpeedPercent();
                    double speedMult;
                    if (pyroSpeed > 0 && (pyroSpeed != 100 || coilTemp >= 2700)) speedMult = pyroSpeed / 100.0;
                    else if (coilTemp < 2700) speedMult = 0.75;
                    else speedMult = 1.0 + (0.50 * Math.max(0, (coilTemp - 2700) / 900));
                    duration = 1.0 / Math.max(0.01, speedMult);
                }
                case CRACKING_UNIT -> eut = coilAddon.getCrackingEnergyPercent() / 100.0;
                case CHEMICAL_REACTOR -> {
                    int chemSpeed = coilAddon.getChemicalSpeedPercent();
                    int chemEnergy = coilAddon.getChemicalEnergyPercent();
                    int effectiveChemSpeed = chemSpeed > 0 ? chemSpeed : (75 + Math.max(0, (coilTemp - 1800) / 900) * 25);
                    int effectiveChemEnergy = chemEnergy > 0 ? chemEnergy : Math.max(50, 100 - (Math.max(0, (coilTemp - 1800) / 900) * 5));
                    duration = 100.0 / Math.max(1, effectiveChemSpeed);
                    eut = effectiveChemEnergy / 100.0;
                }
                case MULTI_SMELTER -> parallel = Math.max(1, coilAddon.getSmelterParallel());
                case CUSTOM_COIL_MULTIBLOCK -> {
                    CustomCoilMultiplier cm = spec.customMultiplier();
                    int coilLevel = Math.max(1, (coilTemp - 1800) / 900);
                    duration = (cm.durationMultiplier() > 0) ? Math.max(0.01, 1.0 - (coilLevel * cm.durationMultiplier())) : 1.0;
                    eut = (cm.energyMultiplier() > 0) ? Math.max(0.01, 1.0 - (coilLevel * cm.energyMultiplier())) : 1.0;
                    parallel = (cm.parallelMultiplier() > 0) ? (cm.baseParallel() + (coilLevel * cm.parallelMultiplier())) : 1;
                }
            }
            coilAddon.setDurationMultiplier(duration);
            coilAddon.setEutMultiplier(eut);
            coilAddon.setParallelMultiplier(parallel);
        }

        /**
         * GTCEu blast furnace rule: the machine's heat is the coil plus 100K per voltage tier above MV. Every 900K
         * above the recipe takes 5% off EU/t, and on a real blast furnace every 1800K gives one perfect overclock.
         */
        private static void applyBlastFurnaceModifier(CoreModelNode node, CoreCatalogAddon coilAddon, int reqTemp, int coilTemp, boolean isBlastFurnace) {
            int targetTierOrdinal = (node.getTargetTier() != null) ? node.getTargetTier().ordinal() : (node.getRecipeTier() != null ? node.getRecipeTier().ordinal() : 0);
            int totalMachineTemp = coilTemp + 100 * Math.max(0, targetTierOrdinal - 2);
            coilAddon.setDurationMultiplier(1.0);
            coilAddon.setParallelMultiplier(1);
            if (reqTemp <= 0 || totalMachineTemp <= reqTemp) {
                coilAddon.setEutMultiplier(1.0);
                node.getProperties().set(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, 0);
                return;
            }
            int discountAmount = (totalMachineTemp - reqTemp) / 900;
            coilAddon.setEutMultiplier(Math.pow(0.95, discountAmount));
            node.getProperties().set(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT, isBlastFurnace ? (discountAmount / 2) : 0);
        }
    }

    public static class Reflectors {

        private static final String SYNTHETIC_PREFIX = "gtceu:reflector_tier_";

        private static Integer positiveInt(Object value) {
            return value instanceof Number num && num.intValue() > 0 ? num.intValue() : null;
        }

        private static int getReflectorTier(ItemStack stack) {
            CompoundTag tag = stack.getTag();
            if (tag != null) {
                if (tag.contains("ReflectorTier")) return tag.getInt("ReflectorTier");
                if (tag.contains("reflector_tier")) return tag.getInt("reflector_tier");
                if (tag.contains("Tier")) return tag.getInt("Tier");
            }
            Integer tier = inspectReflectorObject(stack.getItem(), 0);
            if (tier == null && stack.getItem() instanceof BlockItem blockItem) tier = inspectReflectorObject(blockItem.getBlock(), 0);
            return tier != null ? tier : 0;
        }

        /** Looks for a reflector tier getter or field, then (two levels deep) inside reflector/type fields and getters. */
        private static Integer inspectReflectorObject(Object obj, int depth) {
            if (obj == null || depth > 2) return null;
            Class<?> clazz = obj.getClass();
            for (Method m : clazz.getMethods()) {
                String name = m.getName().toLowerCase(Locale.ROOT);
                if (m.getParameterCount() != 0 || !(name.equals("getreflectortier") || name.equals("gettier")
                        || name.equals("getfusionreflectortier") || name.equals("reflectortier"))) continue;
                try {
                    m.setAccessible(true);
                    Integer tier = positiveInt(m.invoke(obj));
                    if (tier != null) return tier;
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            for (Field f : clazz.getFields()) {
                String name = f.getName().toLowerCase(Locale.ROOT);
                boolean direct = name.equals("reflectortier") || name.equals("tier") || name.equals("fusionreflectortier");
                boolean nested = depth < 2 && (name.contains("reflector") || name.contains("type"));
                if (!direct && !nested) continue;
                try {
                    f.setAccessible(true);
                    Object value = f.get(obj);
                    Integer tier = direct ? positiveInt(value) : null;
                    if (tier == null && nested && value != null && value != obj) tier = inspectReflectorObject(value, depth + 1);
                    if (tier != null) return tier;
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            if (depth >= 2) return null;
            for (Method m : clazz.getMethods()) {
                String name = m.getName().toLowerCase(Locale.ROOT);
                if (m.getParameterCount() != 0 || !(name.equals("getreflectortype") || name.equals("getreflector"))) continue;
                try {
                    m.setAccessible(true);
                    Object res = m.invoke(obj);
                    Integer tier = res != null && res != obj ? inspectReflectorObject(res, depth + 1) : null;
                    if (tier != null) return tier;
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return null;
        }

        public static CompatGregtechAddons.Reflector parseReflectorItem(ItemStack stack, ResourceLocation id) {
            if (stack == null || stack.isEmpty()) return null;
            int tier = getReflectorTier(stack);
            if (tier <= 0) return null;
            String name = stack.getHoverName().getString();
            String desc = Component.translatable("gui.gtcalcboard.addon.reflector_desc", tier).getString();
            CompatGregtechAddons.Reflector addon = new CompatGregtechAddons.Reflector(id.toString(), name.isEmpty() ? id.toString() : name, desc, id, tier);
            addon.setItemStackSample(stack);
            addon.setDiscoverySource("GTCEu / Star Technology Reflector Item [" + id + "]");
            return addon;
        }

        /** Reflector items from the registry, plus a stand-in for each tier 1-5 that no item covers. */
        public static void discoverGTCEuReflectors(List<CoreCatalogAddon> collector) {
            Set<Integer> discoveredTiers = new HashSet<>();
            if (ForgeRegistries.ITEMS != null) {
                for (Item item : ForgeRegistries.ITEMS) {
                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                    CompatGregtechAddons.Reflector addon = id != null ? parseReflectorItem(new ItemStack(item), id) : null;
                    if (addon != null && !CompatGregtechAddons.Crawler.containsAddonId(collector, addon.getId())) {
                        collector.add(addon);
                        discoveredTiers.add(addon.getReflectorTier());
                    }
                }
            }
            for (int t = 1; t <= 5; t++) {
                if (discoveredTiers.contains(t)) continue;
                CoreCatalogAddon addon = standardReflector(t, "GTCEu Built-in Reflector Specification");
                if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.getId())) collector.add(addon);
            }
        }

        private static CompatGregtechAddons.Reflector standardReflector(int tier, String source) {
            String name = Component.translatable("gui.gtcalcboard.addon.reflector_tier_name", tier).getString();
            String desc = Component.translatable("gui.gtcalcboard.addon.reflector_desc", tier).getString();
            CompatGregtechAddons.Reflector addon = new CompatGregtechAddons.Reflector(SYNTHETIC_PREFIX + tier, name, desc,
                    ResourceLocation.tryParse("gtceu:fusion_reflector_t" + tier), tier);
            addon.setDiscoverySource(source);
            return addon;
        }

        private static int tierOf(CoreCatalogAddon a) {
            return a instanceof CompatGregtechAddons.Reflector r ? r.getReflectorTier() : 0;
        }

        /** Catalog reflectors (or tiers 1-5 when there are none), real items before stand-ins of the same tier. */
        private static List<CoreCatalogAddon> getAllReflectors() {
            List<CoreCatalogAddon> list = new ArrayList<>();
            List<CoreCatalogAddon> catalogReflectors = CoreCatalogAddon.Catalog.getInstance().getAddonsByCategory(CoreCatalogAddon.Category.REFLECTOR);
            if (catalogReflectors != null) list.addAll(catalogReflectors);
            if (list.isEmpty()) {
                for (int t = 1; t <= 5; t++) list.add(standardReflector(t, "GTCEu Standard Reflector Specification"));
            }

            Set<Integer> realTiers = new HashSet<>();
            for (CoreCatalogAddon a : list) {
                if (!a.getId().startsWith(SYNTHETIC_PREFIX) && a instanceof CompatGregtechAddons.Reflector ra) realTiers.add(ra.getReflectorTier());
            }
            list.removeIf(a -> a.getId().startsWith(SYNTHETIC_PREFIX) && a instanceof CompatGregtechAddons.Reflector ra && realTiers.contains(ra.getReflectorTier()));

            list.sort(Comparator.comparingInt(Reflectors::tierOf)
                    .thenComparing(a -> a.getId().startsWith(SYNTHETIC_PREFIX))
                    .thenComparing(CoreCatalogAddon::getName, String::compareToIgnoreCase));
            return list;
        }

        public static List<Integer> getAvailableReflectorTiers() {
            TreeSet<Integer> tiers = new TreeSet<>();
            tiers.add(0);
            for (CoreCatalogAddon a : getAllReflectors()) {
                if (tierOf(a) > 0) tiers.add(tierOf(a));
            }
            if (tiers.size() == 1) {
                for (int t = 1; t <= 5; t++) tiers.add(t);
            }
            return new ArrayList<>(tiers);
        }

        /** A real reflector item of the tier if there is one, else the stand-in. */
        public static CoreCatalogAddon getReflectorForTier(int tier) {
            if (tier <= 0) return null;
            CoreCatalogAddon fallback = null;
            for (CoreCatalogAddon a : getAllReflectors()) {
                if (a instanceof CompatGregtechAddons.Reflector ra && ra.getReflectorTier() == tier) {
                    if (!a.getId().startsWith(SYNTHETIC_PREFIX)) return a;
                    if (fallback == null) fallback = a;
                }
            }
            return fallback != null ? fallback : standardReflector(tier, "GTCEu Standard Reflector Specification");
        }

        public static void installReflector(CoreModelNode node, int tier) {
            if (node == null) return;
            node.getAddons().removeIf(a -> a instanceof CompatGregtechAddons.Reflector || a.getCategory() == CoreCatalogAddon.Category.REFLECTOR);
            CoreCatalogAddon addon = getReflectorForTier(tier);
            if (addon != null) node.getAddons().add(addon.copy());
            node.markOverclockDirty();
        }
    }

    public static class Parallel {

        private static final Map<String, ParallelStats> STATS_CACHE = new ConcurrentHashMap<>();
        private static final Set<String> PARALLEL_FIELDS = Set.of("maxparallel", "currentparallel", "parallel");
        private static final Set<String> ABSOLUTE_FIELDS = Set.of("isabsolute", "isfixedenergy", "powerconstant", "energyfree");

        private static final Class<?> BASE_HATCH_CLS = (Class<?>) CompatGregtechHatches.reflect(() ->
                Class.forName("com.gregtechceu.gtceu.common.machine.multiblock.part.ParallelHatchPartMachine", false, Parallel.class.getClassLoader()));

        public record ParallelStats(int maxParallel, boolean isAbsolute) {
            public static final ParallelStats DEFAULT = new ParallelStats(4, false);
        }

        private static ParallelStats getParallelStats(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return null;
            CompoundTag tag = stack.getTag();
            if (tag != null) {
                String key = tag.contains("Parallel") ? "Parallel" : tag.contains("MaxParallel") ? "MaxParallel" : null;
                if (key != null && tag.getInt(key) > 0) return new ParallelStats(tag.getInt(key), tag.getBoolean("IsAbsolute"));
            }
            if (stack.getItem() instanceof BlockItem blockItem) {
                Block block = blockItem.getBlock();
                for (Method m : block.getClass().getMethods()) {
                    if (m.getParameterCount() != 0 || !(m.getName().equalsIgnoreCase("getMachineDefinition") || m.getName().equalsIgnoreCase("getDefinition"))) continue;
                    try {
                        Object def = m.invoke(block);
                        ParallelStats s = def != null ? extractStatsFromMachineDef(def) : null;
                        if (s != null) return s;
                    } catch (ReflectiveOperationException ignored) {}
                }
                ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
                return id != null ? getParallelStats(id.toString()) : null;
            }
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            return id != null ? getParallelStats(id.toString()) : null;
        }

        private static ParallelStats getParallelStats(String identifier) {
            if (identifier == null || identifier.isEmpty()) return null;
            String key = identifier.toLowerCase().trim();
            if (key.startsWith("gtceu:")) key = key.substring("gtceu:".length());
            return STATS_CACHE.computeIfAbsent(key, Parallel::computeParallelStats);
        }

        /** Looks the machine up in GTRegistries.MACHINES. */
        private static ParallelStats computeParallelStats(String identifier) {
            ResourceLocation id = ResourceLocation.tryParse(identifier.contains(":") ? identifier : "gtceu:" + identifier);
            if (id == null || CompatGregtechHatches.MACHINES_FIELD == null) return null;
            try {
                Object machinesRegistry = CompatGregtechHatches.MACHINES_FIELD.get(null);
                if (machinesRegistry == null) return null;
                for (Method m : machinesRegistry.getClass().getMethods()) {
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == ResourceLocation.class) {
                        Object machineDef = m.invoke(machinesRegistry, id);
                        return machineDef != null ? extractStatsFromMachineDef(machineDef) : null;
                    }
                }
            } catch (ReflectiveOperationException ignored) {}
            return null;
        }

        /** Builds a throwaway machine on a dummy holder to read its parallel, else asks the definition itself. */
        private static ParallelStats extractStatsFromMachineDef(Object machineDef) {
            Object dummyHolder = CompatGregtechHatches.dummyHolder();
            if (dummyHolder != null) {
                for (Method m : machineDef.getClass().getMethods()) {
                    if (m.getParameterCount() != 1 || !(m.getName().equals("createMetaMachine") || m.getName().equals("createMachine"))) continue;
                    try {
                        Object machine = m.invoke(machineDef, dummyHolder);
                        ParallelStats stats = machine != null ? extractStatsFromMachineInstance(machine) : null;
                        if (stats != null) return stats;
                    } catch (ReflectiveOperationException ignored) {}
                }
            }
            int maxPar = CompatGregtechHatches.EnergyHatches.extractInt(machineDef, "getCurrentParallel", "getMaxParallel", "getParallel", "getMaxParallelAmount");
            boolean isAbsolute = CompatGregtechHatches.EnergyHatches.extractBoolean(machineDef, "isAbsolute", "isExact", "isFixedEnergy", "isPowerConstant");
            return maxPar > 0 ? new ParallelStats(maxPar, isAbsolute) : null;
        }

        /** Getters first, then fields up the class chain. A hatch class that overrides modifyRecipe counts as absolute. */
        private static ParallelStats extractStatsFromMachineInstance(Object machine) {
            int maxPar = CompatGregtechHatches.EnergyHatches.extractInt(machine, "getCurrentParallel", "getMaxParallel", "getParallel", "getMaxParallelAmount");
            boolean isAbsolute = CompatGregtechHatches.EnergyHatches.extractBoolean(machine, "isAbsolute", "isExact", "isFixedEnergy", "isPowerConstant", "isEnergyFree", "hasFixedEnergy");
            if (maxPar <= 0 && scanFields(machine, PARALLEL_FIELDS, v -> v instanceof Number n && n.intValue() > 0) instanceof Number n) maxPar = n.intValue();
            if (!isAbsolute) isAbsolute = scanFields(machine, ABSOLUTE_FIELDS, v -> v instanceof Boolean b && b) != null;
            if (!isAbsolute && BASE_HATCH_CLS != null && machine.getClass() != BASE_HATCH_CLS) {
                isAbsolute = Arrays.stream(machine.getClass().getMethods())
                        .anyMatch(m -> m.getName().equals("modifyRecipe") && m.getDeclaringClass() != BASE_HATCH_CLS);
            }
            return maxPar > 0 ? new ParallelStats(maxPar, isAbsolute) : null;
        }

        private static Object scanFields(Object machine, Set<String> names, Predicate<Object> accept) {
            for (Class<?> curr = machine.getClass(); curr != null && curr != Object.class; curr = curr.getSuperclass()) {
                for (Field f : curr.getDeclaredFields()) {
                    if (!names.contains(f.getName().toLowerCase(Locale.ROOT))) continue;
                    try {
                        f.setAccessible(true);
                        Object v = f.get(machine);
                        if (accept.test(v)) return v;
                    } catch (ReflectiveOperationException ignored) {}
                }
            }
            return null;
        }

        private static CompatGregtechAddons.ParallelHatch parallelAddon(ResourceLocation id, String name, ParallelStats stats, ItemStack sample, String source) {
            String desc = Component.translatable(stats.isAbsolute() ? "gui.gtcalcboard.addon.absolute_parallel_hatch_desc" : "gui.gtcalcboard.addon.parallel_hatch_desc",
                    String.valueOf(stats.maxParallel())).getString();
            CompatGregtechAddons.ParallelHatch addon = new CompatGregtechAddons.ParallelHatch(id.toString(), name, desc, id, stats.maxParallel(), stats.isAbsolute());
            if (sample != null) addon.setItemStackSample(sample);
            addon.setDiscoverySource(source);
            return addon;
        }

        /** Parallel hatches from the GTCEu machine registry, or the default GTCEu set when none are found. */
        public static void discoverGTCEuParallelHatches(List<CoreCatalogAddon> collector) {
            boolean registrySuccess = CompatGregtechHatches.scanMachineRegistry(def -> processParallelMachineDefinition(def, collector));
            if (!registrySuccess || collector.stream().noneMatch(a -> a.getCategory() == CoreCatalogAddon.Category.PARALLEL)) {
                registerDefaultParallelHatches(collector);
            }
        }

        private static boolean processParallelMachineDefinition(Object machineDef, List<CoreCatalogAddon> collector) {
            try {
                ResourceLocation id = CompatGregtechHatches.machineId(machineDef);
                if (id == null || !id.getPath().toLowerCase(Locale.ROOT).contains("parallel")) return false;
                ParallelStats stats = extractStatsFromMachineDef(machineDef);
                if (stats == null) stats = getParallelStats(id.toString());
                if (stats == null || stats.maxParallel() <= 1) return false;

                ItemStack stack = getItemStackForDef(machineDef, id);
                String name = stack != null && !stack.isEmpty() ? stack.getHoverName().getString() : CompatGregtechHatches.formatDisplayName(id);
                CompatGregtechAddons.ParallelHatch addon = parallelAddon(id, name, stats, stack, "GTCEu Machine Registry [" + id + "]");
                if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.getId())) collector.add(addon);
                return true;
            } catch (ReflectiveOperationException ignored) {
                return false;
            }
        }

        /** GTCEu's parallel hatch sizes per tier; Star Technology's IV hatch gives 8 instead of 16. */
        private static void registerDefaultParallelHatches(List<CoreCatalogAddon> collector) {
            String[] tiers = {"EV", "IV", "LuV", "ZPM", "UV", "UHV", "UEV", "UIV", "UXV", "OpV", "MAX"};
            int[] parallels = {4, CoreUtil.ModCompat.isStarTLoaded() ? 8 : 16, 64, 256, 1024, 4096, 16384, 65536, 262144, 1048576, 4194304};
            for (int i = 0; i < tiers.length; i++) {
                ResourceLocation id = ResourceLocation.tryParse("gtceu:" + tiers[i].toLowerCase(Locale.ROOT) + "_parallel_hatch");
                String desc = Component.translatable("gui.gtcalcboard.addon.parallel_hatch_desc", String.valueOf(parallels[i])).getString();
                CompatGregtechAddons.ParallelHatch addon = new CompatGregtechAddons.ParallelHatch(id.toString(), tiers[i] + " Parallel Control Hatch", desc, id, parallels[i], false);
                if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.getId())) collector.add(addon);
            }
        }

        private static ItemStack getItemStackForDef(Object machineDef, ResourceLocation id) {
            try {
                if (machineDef.getClass().getMethod("asItem").invoke(machineDef) instanceof Item item) return new ItemStack(item);
            } catch (ReflectiveOperationException ignored) {}
            if (ForgeRegistries.ITEMS != null) {
                Item item = ForgeRegistries.ITEMS.getValue(id);
                if (item != null && item != net.minecraft.world.item.Items.AIR) return new ItemStack(item);
            }
            return null;
        }

        public static CompatGregtechAddons.ParallelHatch parseParallelHatch(ItemStack stack, ResourceLocation id) {
            ParallelStats stats = getParallelStats(stack);
            if (stats == null || stats.maxParallel() <= 1) return null;
            String name = stack.getHoverName().getString();
            return parallelAddon(id, name.isEmpty() ? id.getPath() : name, stats, stack, "GTCEu MetaMachine Parallel Hatch API [" + id + "]");
        }
    }

    /** GTCEu fusion reactors: tier from start energy or machine, minimum voltage, reflector bonus. */
    public static final class Fusion {

        private Fusion() {}

        private static final ResourceLocation FUSION_MK2 = ResourceLocation.tryParse("gtceu:zpm_fusion_reactor");
        private static final ResourceLocation FUSION_MK3 = ResourceLocation.tryParse("gtceu:uv_fusion_reactor");
        private static final ResourceLocation FUSION_MK4 = ResourceLocation.tryParse("gtceu:uev_fusion_reactor");
        private static final ResourceLocation FUSION_MK5 = ResourceLocation.tryParse("gtceu:uxv_fusion_reactor");
        private static final Set<ResourceLocation> REFLECTOR_FUSION = Set.of(
                ResourceLocation.tryParse("start_core:reflector_fusion_reactor_i"), ResourceLocation.tryParse("start_core:reflector_fusion_reactor_ii"),
                ResourceLocation.tryParse("start_core:reflector_fusion_reactor_iii"), ResourceLocation.tryParse("start_core:reflector_fusion_reactor"),
                ResourceLocation.tryParse("gtceu:reflector_fusion_reactor_i"), ResourceLocation.tryParse("gtceu:reflector_fusion_reactor_ii"),
                ResourceLocation.tryParse("gtceu:reflector_fusion_reactor_iii"), ResourceLocation.tryParse("gtceu:reflector_fusion_reactor"));
        private static final Set<ResourceLocation> FUSION_MACHINES = Set.of(
                ResourceLocation.tryParse("gtceu:luv_fusion_reactor"), FUSION_MK2, FUSION_MK3, FUSION_MK4, FUSION_MK5);

        public static boolean isFusionCategory(ResourceLocation catId) {
            return catId != null && (catId.toString().equals("gtceu:fusion_reactor") || REFLECTOR_FUSION.contains(catId));
        }

        public static boolean isFusion(CoreModelNode node) {
            if (node == null) return false;
            if (node.getEuToStart() > 0 || node.getRequiredReflectorTier() > 0 || isFusionCategory(node.getRecipeCategoryId())) return true;
            ResourceLocation icon = node.getMachineIcon();
            return icon != null && (FUSION_MACHINES.contains(icon) || REFLECTOR_FUSION.contains(icon));
        }

        /** By start energy (GTCEu caps: 160M, 320M, 640M EU), else by the machine. */
        public static int getFusionTier(CoreModelNode node) {
            if (node == null) return 1;
            long startEU = node.getEuToStart();
            if (startEU > 0) return startEU <= 160_000_000L ? 1 : startEU <= 320_000_000L ? 2 : startEU <= 640_000_000L ? 3 : 4;
            ResourceLocation icon = node.getMachineIcon();
            if (icon == null) return 1;
            String path = icon.getPath();
            if (FUSION_MK2.equals(icon) || (REFLECTOR_FUSION.contains(icon) && path.endsWith("_ii"))) return 2;
            if (FUSION_MK3.equals(icon) || (REFLECTOR_FUSION.contains(icon) && path.endsWith("_iii"))) return 3;
            if (FUSION_MK4.equals(icon)) return 4;
            return FUSION_MK5.equals(icon) ? 5 : 1;
        }

        public static CoreModelTypes.Voltage getMinFusionVoltageTier(CoreModelNode node) {
            return switch (getFusionTier(node)) {
                case 1 -> CoreModelTypes.Voltage.LuV;
                case 2 -> CoreModelTypes.Voltage.ZPM;
                case 3 -> CoreModelTypes.Voltage.UV;
                case 4 -> CoreModelTypes.Voltage.UEV;
                default -> CoreModelTypes.Voltage.UXV;
            };
        }

        /** Each reflector tier above the recipe's requirement is one extra overclock. */
        public static int getReflectorOverclockDelta(CoreModelNode node) {
            if (node == null || !isFusion(node)) return 0;
            int req = node.getRequiredReflectorTier();
            return req <= 0 ? 0 : Math.max(0, node.getInstalledReflectorTier() - req);
        }
    }
}
