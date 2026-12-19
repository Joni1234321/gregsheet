package com.gtceu.calcboard;

import com.gtceu.calcboard.CompatGregtechAddons.Hatch.HatchType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

public final class CompatGregtechHatches {
    private CompatGregtechHatches() {}

    public static class EnergyHatches {

        private static final Map<ResourceLocation, EnergyHatchStats> STATS_CACHE = new ConcurrentHashMap<>();
        private static final EnergyHatchStats NULL_STATS = new EnergyHatchStats(null, 0, false, false, false);
        private static final Map<ResourceLocation, EnergyHatchStats> KNOWN_HATCH_SPECS;

        private static final Class<?> GT_REGISTRIES_CLS;
        private static final Field MACHINES_FIELD;
        private static final Class<?> HOLDER_CLS;
        private static final Class<?> ENERGY_HATCH_PART_CLS;
        private static final Class<?> LASER_HATCH_PART_CLS;
        private static final Method PART_ABILITY_IS_APPLICABLE;
        private static final Object ABILITY_INPUT_ENERGY;
        private static final Object ABILITY_SUBSTATION_INPUT_ENERGY;
        private static final Object ABILITY_INPUT_LASER;
        private static final Object ABILITY_OUTPUT_ENERGY;
        private static final Object ABILITY_SUBSTATION_OUTPUT_ENERGY;
        private static final Object ABILITY_OUTPUT_LASER;
        private static volatile Object DUMMY_HOLDER_PROXY = null;

        private static final ClassValue<Field> IO_FIELD_CACHE = new ClassValue<>() {
            @Override
            protected Field computeValue(Class<?> type) {
                Class<?> curr = type;
                while (curr != null && curr != Object.class) {
                    Field f = findDeclaredFieldSafe(curr, "io");
                    if (f != null) return f;
                    curr = curr.getSuperclass();
                }
                return null;
            }
        };

        private static final ClassValue<Method> BLOCK_GETTER_CACHE = new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> type) {
                Method m = findPublicNoArgMethodSafe(type, "getBlock");
                return m != null ? m : findPublicNoArgMethodSafe(type, "get");
            }
        };

        private static final ClassValue<Method> BLOCK_DEF_GETTER_CACHE = new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> type) {
                Method m = findPublicNoArgMethodSafe(type, "getDefinition");
                return m != null ? m : findPublicNoArgMethodSafe(type, "getMachineDefinition");
            }
        };

        private static final ClassValue<Method> CREATE_MACHINE_METHOD_CACHE = new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> type) {
                for (Method m : type.getMethods()) {
                    if (m.getParameterCount() == 1 && (m.getName().equals("createMetaMachine") || m.getName().equals("createMachine"))) {
                        m.setAccessible(true);
                        return m;
                    }
                }
                return null;
            }
        };

        private static Field findDeclaredFieldSafe(Class<?> cls, String name) {
            try {
                Field f = cls.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }

        private static Method findPublicNoArgMethodSafe(Class<?> cls, String name) {
            try {
                Method m = cls.getMethod(name);
                if (m.getParameterCount() == 0) {
                    m.setAccessible(true);
                    return m;
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        static {
            KNOWN_HATCH_SPECS = buildKnownHatchSpecs();

            ClassLoader cl = EnergyHatches.class.getClassLoader();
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

            Class<?> ehCls = null;
            try {
                ehCls = Class.forName("com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            Class<?> lhCls = null;
            try {
                lhCls = Class.forName("com.gregtechceu.gtceu.common.machine.multiblock.part.LaserHatchPartMachine", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            Method mApplicable = null;
            Object inEnergy = null;
            Object subInEnergy = null;
            Object inLaser = null;
            Object outEnergy = null;
            Object subOutEnergy = null;
            Object outLaser = null;
            try {
                Class<?> abilityCls = Class.forName("com.gregtechceu.gtceu.api.machine.multiblock.PartAbility", false, cl);
                mApplicable = abilityCls.getMethod("isApplicable", Block.class);
                inEnergy = getStaticFieldValue(abilityCls, "INPUT_ENERGY");
                subInEnergy = getStaticFieldValue(abilityCls, "SUBSTATION_INPUT_ENERGY");
                inLaser = getStaticFieldValue(abilityCls, "INPUT_LASER");
                outEnergy = getStaticFieldValue(abilityCls, "OUTPUT_ENERGY");
                subOutEnergy = getStaticFieldValue(abilityCls, "SUBSTATION_OUTPUT_ENERGY");
                outLaser = getStaticFieldValue(abilityCls, "OUTPUT_LASER");
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            GT_REGISTRIES_CLS = gtRegs;
            MACHINES_FIELD = mField;
            HOLDER_CLS = hCls;
            ENERGY_HATCH_PART_CLS = ehCls;
            LASER_HATCH_PART_CLS = lhCls;
            PART_ABILITY_IS_APPLICABLE = mApplicable;
            ABILITY_INPUT_ENERGY = inEnergy;
            ABILITY_SUBSTATION_INPUT_ENERGY = subInEnergy;
            ABILITY_INPUT_LASER = inLaser;
            ABILITY_OUTPUT_ENERGY = outEnergy;
            ABILITY_SUBSTATION_OUTPUT_ENERGY = subOutEnergy;
            ABILITY_OUTPUT_LASER = outLaser;
        }

        private static Object getStaticFieldValue(Class<?> cls, String fieldName) {
            try {
                Field f = cls.getField(fieldName);
                return f.get(null);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }

        private static Map<ResourceLocation, EnergyHatchStats> buildKnownHatchSpecs() {
            Map<ResourceLocation, EnergyHatchStats> map = new HashMap<>();
            CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values();
            int[] standardHighAmps = new int[]{4, 16};
            int[] laserAmps = new int[]{256, 1024, 4096};
            int[] dreamLinkAmps = new int[]{64, 256, 1024, 4096, 16384};

            for (CoreModelTypes.Voltage tier : tiers) {
                String t = tier.name().toLowerCase(Locale.ROOT);
                putSpec(map, "gtceu:" + t + "_energy_input_hatch", new EnergyHatchStats(tier, 2, false, false, false));
                putSpec(map, "gtceu:" + t + "_energy_output_hatch", new EnergyHatchStats(tier, 2, false, false, true));

                for (int amp : standardHighAmps) {
                    putSpec(map, "gtceu:" + t + "_energy_input_hatch_" + amp + "a", new EnergyHatchStats(tier, amp, false, false, false));
                    putSpec(map, "gtceu:" + t + "_energy_output_hatch_" + amp + "a", new EnergyHatchStats(tier, amp, false, false, true));
                }

                putSpec(map, "gtceu:" + t + "_substation_input_hatch_64a", new EnergyHatchStats(tier, 64, false, true, false));
                putSpec(map, "gtceu:" + t + "_substation_output_hatch_64a", new EnergyHatchStats(tier, 64, false, true, true));

                putSpec(map, "gtceu:" + t + "_laser_target_hatch", new EnergyHatchStats(tier, 256, true, false, false));
                putSpec(map, "gtceu:" + t + "_laser_source_hatch", new EnergyHatchStats(tier, 256, true, false, true));
                for (int amp : laserAmps) {
                    EnergyHatchStats laserIn = new EnergyHatchStats(tier, amp, true, false, false);
                    EnergyHatchStats laserOut = new EnergyHatchStats(tier, amp, true, false, true);
                    putSpec(map, "gtceu:" + t + "_laser_target_hatch_" + amp + "a", laserIn);
                    putSpec(map, "gtceu:" + t + "_" + amp + "a_laser_target_hatch", laserIn);
                    putSpec(map, "gtceu:" + t + "_laser_source_hatch_" + amp + "a", laserOut);
                    putSpec(map, "gtceu:" + t + "_" + amp + "a_laser_source_hatch", laserOut);
                }

                for (int amp : dreamLinkAmps) {
                    EnergyHatchStats dreamIn = new EnergyHatchStats(tier, amp, false, false, false);
                    putSpec(map, "start_core:" + t + "_" + amp + "a_dream_link_energy_hatch", dreamIn);
                    putSpec(map, "start_core:" + t + "_" + amp + "a_dream_link_hatch", dreamIn);
                }
            }
            return Map.copyOf(map);
        }

        private static void putSpec(Map<ResourceLocation, EnergyHatchStats> map, String idStr, EnergyHatchStats stats) {
            ResourceLocation id = ResourceLocation.tryParse(idStr);
            if (id != null) {
                map.put(id, stats);
            }
        }

        public record EnergyHatchStats(CoreModelTypes.Voltage tier, int amperage, boolean isLaser, boolean isSubstation, boolean isDynamo) {
            public EnergyHatchStats(CoreModelTypes.Voltage tier, int amperage, boolean isLaser, boolean isSubstation) {
                this(tier, amperage, isLaser, isSubstation, false);
            }
        }

        public static void discoverGTCEuEnergyHatches(List<CoreCatalogAddon> collector) {
            if (collector == null) return;

            boolean registrySuccess = scanHatchesFromMachinesRegistry(collector);
            registrySuccess |= scanHatchesFromItemRegistry(collector);

            boolean hasInput = collector.stream().anyMatch(a -> a instanceof CompatGregtechAddons.EnergyHatch eh && !eh.isDynamo());
            boolean hasDynamo = collector.stream().anyMatch(a -> a instanceof CompatGregtechAddons.EnergyHatch eh && eh.isDynamo());
            if (!registrySuccess || !hasInput || !hasDynamo) {
                registerDefaultHatches(collector);
            }
        }

        private static boolean scanHatchesFromMachinesRegistry(List<CoreCatalogAddon> collector) {
            if (MACHINES_FIELD == null) return false;
            boolean foundAny = false;
            try {
                Object machinesRegistry = MACHINES_FIELD.get(null);
                if (machinesRegistry instanceof Iterable<?> iterable) {
                    for (Object machineDef : iterable) {
                        if (machineDef == null) continue;
                        if (processMachineDefHatch(machineDef, collector)) {
                            foundAny = true;
                        }
                    }
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return foundAny;
        }

        private static boolean processMachineDefHatch(Object machineDef, List<CoreCatalogAddon> collector) {
            try {
                Method mGetId = machineDef.getClass().getMethod("getId");
                mGetId.setAccessible(true);
                ResourceLocation id = (ResourceLocation) mGetId.invoke(machineDef);
                if (id == null) return false;

                EnergyHatchStats stats = extractStatsFromMachineDef(machineDef, id);
                if (stats == null) return false;

                ItemStack stack = getItemStackForDef(machineDef, id);
                String name = stack != null && !stack.isEmpty() ? stack.getHoverName().getString() : formatDisplayName(id);
                String desc = formatHatchDescription(stats);

                CompatGregtechAddons.EnergyHatch addon = new CompatGregtechAddons.EnergyHatch(
                        id.toString(), name, desc, id,
                        stats.tier(), stats.amperage(), stats.isLaser(), stats.isSubstation(), false, stats.isDynamo()
                );
                if (stack != null) addon.setItemStackSample(stack);
                addon.setDiscoverySource("GTCEu Machine Registry [" + id + "]");
                if (!containsAddonId(collector, addon.getId())) {
                    collector.add(addon);
                }
                return true;
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return false;
        }

        private static boolean scanHatchesFromItemRegistry(List<CoreCatalogAddon> collector) {
            if (ForgeRegistries.ITEMS == null) return false;
            boolean foundAny = false;
            for (Map.Entry<net.minecraft.resources.ResourceKey<Item>, Item> entry : ForgeRegistries.ITEMS.getEntries()) {
                ResourceLocation id = entry.getKey().location();
                if (id == null) continue;

                Item item = entry.getValue();
                EnergyHatchStats stats = resolveStatsForItem(item, id);
                if (stats == null) continue;

                ItemStack stack = new ItemStack(item);
                String name = stack.getHoverName().getString();
                String desc = formatHatchDescription(stats);

                CompatGregtechAddons.EnergyHatch addon = new CompatGregtechAddons.EnergyHatch(
                        id.toString(), name, desc, id,
                        stats.tier(), stats.amperage(), stats.isLaser(), stats.isSubstation(), false, stats.isDynamo()
                );
                addon.setItemStackSample(stack);
                addon.setDiscoverySource("Item Registry [" + id + "]");
                if (!containsAddonId(collector, addon.getId())) {
                    collector.add(addon);
                    foundAny = true;
                }
            }
            return foundAny;
        }

        private static EnergyHatchStats resolveStatsForItem(Item item, ResourceLocation id) {
            if (item instanceof BlockItem blockItem) {
                Block block = blockItem.getBlock();
                Object def = extractMachineDefFromBlock(block);
                if (def != null) {
                    EnergyHatchStats defStats = extractStatsFromMachineDef(def, id);
                    if (defStats != null) {
                        STATS_CACHE.put(id, defStats);
                        return defStats;
                    }
                }
            }
            return getEnergyHatchStats(id, true);
        }

        private static Object extractMachineDefFromBlock(Block block) {
            if (block == null) return null;
            Method m = BLOCK_DEF_GETTER_CACHE.get(block.getClass());
            if (m == null) return null;
            try {
                return m.invoke(block);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }

        public static boolean isLikelyEnergyHatchPath(String path) {
            if (path == null || path.isEmpty()) return false;
            ResourceLocation gtId = ResourceLocation.tryParse(path.contains(":") ? path : "gtceu:" + path);
            if (gtId != null && getEnergyHatchStats(gtId, false) != null) {
                return true;
            }
            ResourceLocation startId = ResourceLocation.tryParse(path.contains(":") ? path : "start_core:" + path);
            return startId != null && getEnergyHatchStats(startId, false) != null;
        }

        private static String formatHatchDescription(EnergyHatchStats stats) {
            if (stats.isDynamo()) {
                return stats.isLaser()
                        ? String.format(Locale.ROOT, "Laser Source Output (%s, %,dA)", stats.tier().getName(), stats.amperage())
                        : String.format(Locale.ROOT, "Dynamo Output Hatch (%s, %,dA)", stats.tier().getName(), stats.amperage());
            }
            return stats.isLaser()
                    ? String.format(Locale.ROOT, "Laser Target Input (%s, %,dA)", stats.tier().getName(), stats.amperage())
                    : String.format(Locale.ROOT, "Energy Input Hatch (%s, %,dA)", stats.tier().getName(), stats.amperage());
        }

        public static ResourceLocation getDefaultHatchIdForTier(CoreModelTypes.Voltage tier) {
            return getDefaultHatchIdForTier(tier, false);
        }

        public static ResourceLocation getDefaultHatchIdForTier(CoreModelTypes.Voltage tier, boolean isDynamo) {
            if (tier == null) return null;
            String suffix = isDynamo ? "_energy_output_hatch" : "_energy_input_hatch";
            return ResourceLocation.tryParse("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + suffix);
        }

        public static boolean installDefaultEnergyHatch(CoreModelNode node, CoreModelTypes.Voltage targetTier) {
            if (node == null || targetTier == null || !node.isMultiblock()) return false;
            if (!EnergyCalculator.requiresEnergyHatch(node)) return false;

            node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH);

            boolean isDynamo = node.isGenerator();
            ResourceLocation hatchId = getDefaultHatchIdForTier(targetTier, isDynamo);
            if (hatchId == null) return false;

            EnergyHatchStats stats = getEnergyHatchStats(hatchId, true);
            int amp = stats != null ? stats.amperage() : 2;
            String name = isDynamo
                    ? targetTier.getName() + " Dynamo Hatch (" + amp + "A)"
                    : targetTier.getName() + " Energy Input Hatch (" + amp + "A)";
            String desc = formatHatchDescription(new EnergyHatchStats(targetTier, amp, false, false, isDynamo));

            CompatGregtechAddons.EnergyHatch addon = new CompatGregtechAddons.EnergyHatch(
                    hatchId.toString(), name, desc, hatchId, targetTier, amp, false, false, false, isDynamo
            );
            CompatGregtechAddons.Lifecycle.onAddonInstalled(node, addon);
            node.setTargetTier(targetTier);
            node.markOverclockDirty();
            return true;
        }

        private static void registerDefaultHatches(List<CoreCatalogAddon> collector) {
            registerDefaultDirectionalHatches(collector, false);
            registerDefaultDirectionalHatches(collector, true);
        }

        private static void registerDefaultDirectionalHatches(List<CoreCatalogAddon> collector, boolean isDynamo) {
            CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values();
            String dirToken = isDynamo ? "output" : "input";
            String labelBase = isDynamo ? "Dynamo Hatch" : "Energy Input Hatch";

            for (CoreModelTypes.Voltage tier : tiers) {
                String tierLower = tier.name().toLowerCase(Locale.ROOT);
                ResourceLocation id = ResourceLocation.tryParse("gtceu:" + tierLower + "_energy_" + dirToken + "_hatch");
                String name = tier.getName() + " " + labelBase + " (2A)";
                String desc = formatHatchDescription(new EnergyHatchStats(tier, 2, false, false, isDynamo));
                addDefaultHatchIfAbsent(collector, new CompatGregtechAddons.EnergyHatch(id.toString(), name, desc, id, tier, 2, false, false, false, isDynamo));
            }

            int[] standardAmps = new int[]{4, 16};
            for (int amp : standardAmps) {
                for (CoreModelTypes.Voltage tier : tiers) {
                    if (tier.ordinal() < CoreModelTypes.Voltage.EV.ordinal()) continue;
                    String tierLower = tier.name().toLowerCase(Locale.ROOT);
                    ResourceLocation id = ResourceLocation.tryParse("gtceu:" + tierLower + "_energy_" + dirToken + "_hatch_" + amp + "a");
                    String name = tier.getName() + " " + amp + "A " + labelBase;
                    String desc = formatHatchDescription(new EnergyHatchStats(tier, amp, false, false, isDynamo));
                    addDefaultHatchIfAbsent(collector, new CompatGregtechAddons.EnergyHatch(id.toString(), name, desc, id, tier, amp, false, false, false, isDynamo));
                }
            }

            String subLabel = isDynamo ? "64A Substation Dynamo Hatch" : "64A Substation Input Hatch";
            for (CoreModelTypes.Voltage tier : tiers) {
                if (tier.ordinal() < CoreModelTypes.Voltage.IV.ordinal()) continue;
                String tierLower = tier.name().toLowerCase(Locale.ROOT);
                ResourceLocation id = ResourceLocation.tryParse("gtceu:" + tierLower + "_substation_" + dirToken + "_hatch_64a");
                String name = tier.getName() + " " + subLabel;
                String desc = formatHatchDescription(new EnergyHatchStats(tier, 64, false, true, isDynamo));
                addDefaultHatchIfAbsent(collector, new CompatGregtechAddons.EnergyHatch(id.toString(), name, desc, id, tier, 64, false, true, false, isDynamo));
            }

            registerDefaultLaserHatches(collector, tiers, isDynamo);
        }

        private static void registerDefaultLaserHatches(List<CoreCatalogAddon> collector, CoreModelTypes.Voltage[] tiers, boolean isDynamo) {
            int[] laserAmps = new int[]{256, 1024, 4096};
            String kind = isDynamo ? "source" : "target";
            String label = isDynamo ? "Laser Source Hatch" : "Laser Target Hatch";
            for (CoreModelTypes.Voltage tier : tiers) {
                if (tier.ordinal() < CoreModelTypes.Voltage.IV.ordinal()) continue;
                String tierLower = tier.name().toLowerCase(Locale.ROOT);
                for (int amp : laserAmps) {
                    ResourceLocation id = ResourceLocation.tryParse("gtceu:" + tierLower + "_laser_" + kind + "_hatch_" + amp + "a");
                    String name = String.format(Locale.ROOT, "%s %,dA %s", tier.getName(), amp, label);
                    String desc = formatHatchDescription(new EnergyHatchStats(tier, amp, true, false, isDynamo));
                    addDefaultHatchIfAbsent(collector, new CompatGregtechAddons.EnergyHatch(id.toString(), name, desc, id, tier, amp, true, false, false, isDynamo));

                    ResourceLocation altId = ResourceLocation.tryParse("gtceu:" + tierLower + "_" + amp + "a_laser_" + kind + "_hatch");
                    addDefaultHatchIfAbsent(collector, new CompatGregtechAddons.EnergyHatch(altId.toString(), name, desc, altId, tier, amp, true, false, false, isDynamo));
                }
            }
        }

        private static void addDefaultHatchIfAbsent(List<CoreCatalogAddon> collector, CompatGregtechAddons.EnergyHatch addon) {
            if (!containsAddonId(collector, addon.getId())) {
                collector.add(addon);
            }
        }

        public static EnergyHatchStats getEnergyHatchStats(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return null;
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (id == null) return null;
            EnergyHatchStats stats = resolveStatsForItem(stack.getItem(), id);
            return (stats != null && !stats.isDynamo()) ? stats : null;
        }

        public static EnergyHatchStats getEnergyHatchStats(ResourceLocation id) {
            return getEnergyHatchStats(id, false);
        }

        public static EnergyHatchStats getEnergyHatchStats(ResourceLocation id, boolean allowDynamo) {
            if (id == null) return null;
            EnergyHatchStats cached = STATS_CACHE.get(id);
            if (cached != null) {
                if (cached == NULL_STATS) return null;
                return (!allowDynamo && cached.isDynamo()) ? null : cached;
            }

            EnergyHatchStats registryStats = queryStatsFromGTRegistries(id);
            if (registryStats != null) {
                STATS_CACHE.put(id, registryStats);
                return (!allowDynamo && registryStats.isDynamo()) ? null : registryStats;
            }

            EnergyHatchStats known = KNOWN_HATCH_SPECS.get(id);
            if (known != null) {
                STATS_CACHE.put(id, known);
                return (!allowDynamo && known.isDynamo()) ? null : known;
            }

            STATS_CACHE.put(id, NULL_STATS);
            return null;
        }

        private static EnergyHatchStats queryStatsFromGTRegistries(ResourceLocation id) {
            if (MACHINES_FIELD == null) return null;
            try {
                Object machinesRegistry = MACHINES_FIELD.get(null);
                if (machinesRegistry != null) {
                    Method mGet = machinesRegistry.getClass().getMethod("get", ResourceLocation.class);
                    mGet.setAccessible(true);
                    Object def = mGet.invoke(machinesRegistry, id);
                    if (def != null) {
                        return extractStatsFromMachineDef(def, id);
                    }
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        private static EnergyHatchStats extractStatsFromMachineDef(Object def, ResourceLocation id) {
            if (def == null) return null;

            Block block = extractBlockFromMachineDef(def);
            boolean inEnergy = isAbilityApplicable(ABILITY_INPUT_ENERGY, block);
            boolean inSub = isAbilityApplicable(ABILITY_SUBSTATION_INPUT_ENERGY, block);
            boolean inLaser = isAbilityApplicable(ABILITY_INPUT_LASER, block);
            boolean outEnergy = isAbilityApplicable(ABILITY_OUTPUT_ENERGY, block);
            boolean outSub = isAbilityApplicable(ABILITY_SUBSTATION_OUTPUT_ENERGY, block);
            boolean outLaser = isAbilityApplicable(ABILITY_OUTPUT_LASER, block);
            boolean matchedAbility = inEnergy || inSub || inLaser || outEnergy || outSub || outLaser;

            Object machine = instantiateDummyMachine(def, getOrCreateDummyHolderProxy());
            String simpleName = machine != null ? machine.getClass().getSimpleName() : def.getClass().getSimpleName();
            boolean isEnergyPartClass = isEnergyOrLaserPartMachine(machine, simpleName);

            EnergyHatchStats knownSpec = id != null ? KNOWN_HATCH_SPECS.get(id) : null;
            if (!matchedAbility && !isEnergyPartClass && knownSpec == null) {
                return null;
            }

            boolean isDynamo = resolveIsDynamo(matchedAbility, outEnergy, outSub, outLaser, machine, simpleName, knownSpec);
            boolean isLaser = inLaser || outLaser
                    || (LASER_HATCH_PART_CLS != null && machine != null && LASER_HATCH_PART_CLS.isInstance(machine))
                    || "LaserHatchPartMachine".equals(simpleName)
                    || "LaserTargetHatchPartMachine".equals(simpleName)
                    || "LaserSourceHatchPartMachine".equals(simpleName)
                    || "SubstationLaserTargetPartMachine".equals(simpleName)
                    || (knownSpec != null && knownSpec.isLaser());
            boolean isSubstation = inSub || outSub
                    || "SubstationLaserTargetPartMachine".equals(simpleName)
                    || "SubstationLaserTarget".equals(simpleName)
                    || (knownSpec != null && knownSpec.isSubstation());

            CoreModelTypes.Voltage tier = resolveTier(def, machine, knownSpec);
            int amp = resolveAmperage(def, machine, knownSpec, isLaser, isSubstation);

            return new EnergyHatchStats(tier, amp, isLaser, isSubstation, isDynamo);
        }

        private static boolean isEnergyOrLaserPartMachine(Object machine, String simpleName) {
            if (machine != null) {
                if (ENERGY_HATCH_PART_CLS != null && ENERGY_HATCH_PART_CLS.isInstance(machine)) return true;
                if (LASER_HATCH_PART_CLS != null && LASER_HATCH_PART_CLS.isInstance(machine)) return true;
            }
            return "EnergyHatchPartMachine".equals(simpleName)
                    || "LaserHatchPartMachine".equals(simpleName)
                    || "LaserTargetHatchPartMachine".equals(simpleName)
                    || "LaserSourceHatchPartMachine".equals(simpleName)
                    || "SubstationLaserTargetPartMachine".equals(simpleName)
                    || "SubstationLaserTarget".equals(simpleName);
        }

        private static boolean resolveIsDynamo(
                boolean matchedAbility, boolean outEnergy, boolean outSub, boolean outLaser,
                Object machine, String simpleName, EnergyHatchStats knownSpec) {
            if (matchedAbility) {
                return outEnergy || outSub || outLaser;
            }
            if ("LaserSourceHatchPartMachine".equals(simpleName)) {
                return true;
            }
            Boolean ioOut = extractIoDirectionIsOut(machine);
            if (ioOut != null) {
                return ioOut;
            }
            if (machine != null && extractBoolean(machine, "isExport", "isOutput", "isDynamo")) {
                return true;
            }
            return knownSpec != null && knownSpec.isDynamo();
        }

        private static Boolean extractIoDirectionIsOut(Object machine) {
            if (machine == null) return null;
            try {
                Method mGetIo = machine.getClass().getMethod("getIo");
                Object ioObj = mGetIo.invoke(machine);
                if (ioObj instanceof Enum<?> e) {
                    return "OUT".equals(e.name());
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            Field fIo = IO_FIELD_CACHE.get(machine.getClass());
            if (fIo != null) {
                try {
                    Object ioObj = fIo.get(machine);
                    if (ioObj instanceof Enum<?> e) {
                        return "OUT".equals(e.name());
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return null;
        }

        private static CoreModelTypes.Voltage resolveTier(Object def, Object machine, EnergyHatchStats knownSpec) {
            int tierInt = extractTierIndex(def);
            if (tierInt < 0 && machine != null) {
                tierInt = extractTierIndex(machine);
            }
            if (tierInt >= 0 && tierInt < CoreModelTypes.Voltage.values().length) {
                return CoreModelTypes.Voltage.values()[tierInt];
            }
            return knownSpec != null ? knownSpec.tier() : CoreModelTypes.Voltage.LV;
        }

        private static int extractTierIndex(Object target) {
            if (target == null) return -1;
            try {
                Method m = target.getClass().getMethod("getTier");
                if (m.getParameterCount() == 0) {
                    m.setAccessible(true);
                    Object val = m.invoke(target);
                    if (val instanceof Number n) {
                        return n.intValue();
                    }
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return -1;
        }

        private static int resolveAmperage(Object def, Object machine, EnergyHatchStats knownSpec, boolean isLaser, boolean isSubstation) {
            int amp = 0;
            if (machine != null) {
                amp = extractInt(machine, "getAmperage", "getMaxAmperage", "getAmps", "getInAmperage", "getOutAmperage");
                if (amp <= 0) {
                    amp = extractAmperageFromFields(machine);
                }
            }
            if (amp <= 0) {
                amp = extractInt(def, "getAmperage", "getMaxAmperage", "getAmps");
            }
            if (amp <= 0 && knownSpec != null) {
                amp = knownSpec.amperage();
            }
            if (amp <= 0) {
                amp = isLaser ? 256 : (isSubstation ? 64 : 2);
            }
            return amp;
        }

        private static int extractAmperageFromFields(Object machine) {
            Class<?> curr = machine.getClass();
            while (curr != null && curr != Object.class) {
                for (Field f : curr.getDeclaredFields()) {
                    int val = tryReadAmperageField(machine, f);
                    if (val > 0) return val;
                }
                curr = curr.getSuperclass();
            }
            return 0;
        }

        private static int tryReadAmperageField(Object machine, Field f) {
            try {
                f.setAccessible(true);
                String fName = f.getName();
                if ("amperage".equals(fName) || "maxAmperage".equals(fName)) {
                    Object val = f.get(machine);
                    if (val instanceof Number n && n.intValue() > 0) {
                        return n.intValue();
                    }
                }
                if ("energyContainer".equals(fName) || "buffer".equals(fName)) {
                    Object container = f.get(machine);
                    if (container != null) {
                        int inAmp = extractInt(container, "getInputAmperage", "getOutputAmperage", "getAmperage");
                        if (inAmp > 0) return inAmp;
                    }
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return 0;
        }

        private static Block extractBlockFromMachineDef(Object def) {
            if (def == null) return null;
            Method m = BLOCK_GETTER_CACHE.get(def.getClass());
            if (m == null) return null;
            try {
                Object res = m.invoke(def);
                if (res instanceof Block b) return b;
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        private static boolean isAbilityApplicable(Object abilityObj, Block block) {
            if (abilityObj == null || block == null || PART_ABILITY_IS_APPLICABLE == null) return false;
            try {
                Object res = PART_ABILITY_IS_APPLICABLE.invoke(abilityObj, block);
                return Boolean.TRUE.equals(res);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return false;
            }
        }

        private static Object instantiateDummyMachine(Object def, Object dummyHolder) {
            if (def == null || dummyHolder == null) return null;
            Method m = CREATE_MACHINE_METHOD_CACHE.get(def.getClass());
            if (m == null) return null;
            try {
                return m.invoke(def, dummyHolder);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }

        public static CoreCatalogAddon parseEnergyHatch(ItemStack stack, ResourceLocation id) {
            if (id == null) return null;
            EnergyHatchStats stats = stack != null && !stack.isEmpty()
                    ? resolveStatsForItem(stack.getItem(), id)
                    : getEnergyHatchStats(id, true);
            if (stats == null) return null;

            String name = stack != null && !stack.isEmpty() ? stack.getHoverName().getString() : formatDisplayName(id);
            String desc = formatHatchDescription(stats);

            CompatGregtechAddons.EnergyHatch addon = new CompatGregtechAddons.EnergyHatch(
                    id.toString(), name, desc, id,
                    stats.tier(), stats.amperage(), stats.isLaser(), stats.isSubstation(), false, stats.isDynamo()
            );
            if (stack != null && !stack.isEmpty()) {
                addon.setItemStackSample(stack);
            }
            return addon;
        }

        private static ItemStack getItemStackForDef(Object def, ResourceLocation id) {
            try {
                Method mAsItem = def.getClass().getMethod("asItem");
                Object itemObj = mAsItem.invoke(def);
                if (itemObj instanceof Item item && item != net.minecraft.world.item.Items.AIR) {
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
            String path = id.getPath();
            StringBuilder sb = new StringBuilder();
            for (String part : path.split("_")) {
                if (!part.isEmpty()) {
                    sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(" ");
                }
            }
            return sb.toString().trim();
        }

        private static Object getOrCreateDummyHolderProxy() {
            if (DUMMY_HOLDER_PROXY != null) {
                return DUMMY_HOLDER_PROXY;
            }
            if (HOLDER_CLS == null) return null;

            synchronized (EnergyHatches.class) {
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

        static int extractInt(Object target, String... methodNames) {
            if (target == null) return 0;
            for (String mName : methodNames) {
                try {
                    Method m = target.getClass().getMethod(mName);
                    if (m.getParameterCount() == 0) {
                        m.setAccessible(true);
                        Object val = m.invoke(target);
                        if (val instanceof Number n && n.intValue() > 0) {
                            return n.intValue();
                        }
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return 0;
        }

        static boolean extractBoolean(Object target, String... methodNames) {
            if (target == null) return false;
            for (String mName : methodNames) {
                try {
                    Method m = target.getClass().getMethod(mName);
                    if (m.getParameterCount() == 0) {
                        m.setAccessible(true);
                        Object val = m.invoke(target);
                        if (val instanceof Boolean b) {
                            return b;
                        }
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return false;
        }

        private static boolean containsAddonId(List<CoreCatalogAddon> list, String id) {
            for (CoreCatalogAddon a : list) {
                if (a.getId().equals(id)) return true;
            }
            return false;
        }
    }

    /**
     * Calculates voltage tiers, overclock limits, and energy hatch capacities for GTCEu machines.
     */
    public static final class EnergyCalculator {

        private EnergyCalculator() {}

        public static int getMaxAllowedEnergyHatches(CoreModelNode node) {
            if (node == null || !node.isMultiblock()) return 1;
            if (node.isGenerator() && (node.isTurbine() || CompatGregtechCombustion.isCombustionFamily(node))) {
                return 1;
            }

            ResourceLocation mbId = node.getMachineIcon();
            CoreCatalogParts.StructureDef def = mbId != null ? CoreCatalogParts.Structures.getStructure(mbId) : null;
            if (def == null && node.getMultiblockWorkstation() != null) {
                mbId = node.getMultiblockWorkstation();
                def = CoreCatalogParts.Structures.getStructure(mbId);
            }

            if (mbId != null && CoreCatalogMultiblocks.isSteamMultiblock(mbId)) {
                return 0;
            }

            if (def != null && def.energyHatchSlotCount() > 0) {
                return def.energyHatchSlotCount();
            }

            return 2;
        }

        public static CoreModelTypes.Voltage getPrimaryEnergyHatchTier(CoreModelNode node) {
            if (node == null) return null;
            List<CompatGregtechAddons.EnergyHatch> hatches = new ArrayList<>();
            for (CoreCatalogAddon a : node.getAddons()) {
                if (a instanceof CompatGregtechAddons.EnergyHatch eh) {
                    hatches.add(eh);
                }
            }
            if (hatches.isEmpty()) {
                return null;
            }
            if (hatches.size() == 2 && getMaxAllowedEnergyHatches(node) >= 2 && hatches.get(0).getTier() == hatches.get(1).getTier()) {
                CoreModelTypes.Voltage base = hatches.get(0).getTier();
                return base.ordinal() < CoreModelTypes.Voltage.MAX.ordinal()
                        ? CoreModelTypes.Voltage.getByIndex(base.ordinal() + 1)
                        : base;
            }
            CoreModelTypes.Voltage maxSingleHatchTier = CoreModelTypes.Voltage.ULV;
            for (var h : hatches) {
                if (h.getTier().ordinal() > maxSingleHatchTier.ordinal()) {
                    maxSingleHatchTier = h.getTier();
                }
            }
            return maxSingleHatchTier;
        }

        public static boolean requiresEnergyHatch(CoreModelNode node) {
            if (node == null || !node.isMultiblock() || node.isModule()) {
                return false;
            }
            if (node.isTurbine() || com.gtceu.calcboard.CompatGregtechTurbines.isTurbine(node)) {
                return false;
            }
            if (node.isFusion() || CompatGregtechHardware.Fusion.isFusion(node)) {
                return false;
            }
            if (node.getEnergyType() != CoreModelTypes.Energy.ELECTRIC_EU) {
                return false;
            }
            if (CompatGregtechPower.isBoilerRecipe(node) || CompatGregtechCombustion.isCombustionFamily(node)) {
                return false;
            }
            if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                return false;
            }
            if (CoreCatalogMultiblocks.isSteamMultiblock(node)) {
                return false;
            }
            return true;
        }

        public static void updateNodeTierFromEnergyHatches(CoreModelNode node) {
            if (node == null) return;
            CoreModelTypes.Voltage hatchTier = getPrimaryEnergyHatchTier(node);
            if (hatchTier == null) {
                if (node.getRecipeTier() != null) {
                    node.setTargetTier(node.getRecipeTier());
                }
                return;
            }

            node.setTargetTier(hatchTier);

            if (com.gtceu.calcboard.CompatGregtechTurbines.isTurbine(node)) {
                List<CompatGregtechAddons.EnergyHatch> hatches = new ArrayList<>();
                for (CoreCatalogAddon a : node.getAddons()) {
                    if (a instanceof CompatGregtechAddons.EnergyHatch eh) {
                        hatches.add(eh);
                    }
                }
                if (!hatches.isEmpty()) {
                    CompatGregtechAddons.EnergyHatch primary = hatches.get(0);
                    com.gtceu.calcboard.CompatGregtechTurbines.setDynamoTier(node, primary.getTier());
                    int totalAmps = hatches.stream().mapToInt(CompatGregtechAddons.EnergyHatch::getAmperage).sum();
                    com.gtceu.calcboard.CompatGregtechTurbines.setDynamoAmperage(node, totalAmps);
                }
            }
        }

        public static long getMaxEUtCapacity(CoreModelNode node) {
            if (node == null) return Long.MAX_VALUE;
            List<CompatGregtechAddons.EnergyHatch> hatches = new ArrayList<>();
            for (CoreCatalogAddon a : node.getAddons()) {
                if (a instanceof CompatGregtechAddons.EnergyHatch eh) {
                    hatches.add(eh);
                }
            }
            if (!hatches.isEmpty()) {
                long total = 0;
                for (var h : hatches) {
                    total += (long) h.getTier().getVoltage() * h.getAmperage();
                }
                return total;
            }
            if (node.getTargetTier() != null) {
                boolean hasParallelHatch = node.getAddons().stream().anyMatch(a ->
                        a instanceof CompatGregtechAddons.ParallelHatch || a.getCategory() == CoreCatalogAddon.Category.PARALLEL);
                if (hasParallelHatch && node.getRecipeTier() != null && node.getTargetTier().ordinal() > node.getRecipeTier().ordinal()) {
                    return node.getTargetTier().getVoltage() * 16L;
                }
            }
            return Long.MAX_VALUE;
        }

        public static long getOverclockVoltage(CoreModelNode node) {
            if (node == null) return Long.MAX_VALUE;
            List<CompatGregtechAddons.EnergyHatch> hatches = new ArrayList<>();
            for (CoreCatalogAddon a : node.getAddons()) {
                if (a instanceof CompatGregtechAddons.EnergyHatch eh) {
                    hatches.add(eh);
                }
            }
            if (!hatches.isEmpty()) {
                long totalInputVoltage = 0;
                long inputAmperage = 0;
                for (var h : hatches) {
                    totalInputVoltage += (long) h.getTier().getVoltage() * h.getAmperage();
                    inputAmperage += h.getAmperage();
                }
                if (totalInputVoltage <= 1 || inputAmperage <= 1) {
                    return totalInputVoltage;
                }
                return calculateEffectiveOverclockVoltage(totalInputVoltage, inputAmperage);
            }
            if (node.isMultiblock() && requiresEnergyHatch(node)) {
                return Long.MAX_VALUE;
            }
            if (node.isMultiblock() && node.getTargetTier() != null) {
                boolean hasParallelHatch = node.getAddons().stream().anyMatch(a ->
                        a instanceof CompatGregtechAddons.ParallelHatch || a.getCategory() == CoreCatalogAddon.Category.PARALLEL);
                if (hasParallelHatch && node.getRecipeTier() != null && node.getTargetTier().ordinal() > node.getRecipeTier().ordinal()) {
                    return node.getTargetTier().getVoltage();
                }
            }
            return Long.MAX_VALUE;
        }

        private static long calculateEffectiveOverclockVoltage(long totalInputVoltage, long inputAmperage) {
            long voltage = totalInputVoltage;
            long amperage = inputAmperage;
            if (hasPrimeFactorGreaterThanTwo(amperage) || isPowerOfFour(amperage)) {
                amperage = 1;
            } else if (amperage % 4 == 0) {
                while (amperage > 4) {
                    amperage /= 4;
                }
                voltage /= amperage;
            } else if (amperage == 2) {
                voltage /= amperage;
            } else {
                amperage = 1;
            }

            if (amperage == 1) {
                CoreModelTypes.Voltage floorTier = CoreModelTypes.Voltage.getMaxTierProvided(voltage);
                return floorTier != null ? floorTier.getVoltage() : voltage;
            }
            return voltage;
        }

        private static boolean hasPrimeFactorGreaterThanTwo(long l) {
            int i = 2;
            long max = l / 2;
            while (i <= max) {
                if (l % i == 0) {
                    if (i > 2) return true;
                    l /= i;
                } else {
                    i++;
                }
            }
            return false;
        }

        private static boolean isPowerOfFour(long l) {
            if (l == 0) return false;
            if ((l & (l - 1)) != 0) return false;
            return (l & 0x55555555L) != 0;
        }

        public static boolean hasEnergyHatch(CoreModelNode node) {
            if (node == null) return false;
            for (CoreCatalogAddon a : node.getAddons()) {
                if (a instanceof CompatGregtechAddons.EnergyHatch || a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH) {
                    return true;
                }
            }
            return false;
        }
    }

    public static class Hatches {

        private static final Map<ResourceLocation, GTHatchStats> STATS_CACHE = new ConcurrentHashMap<>();

        private static final Class<?> GT_REGISTRIES_CLS;
        private static final Field MACHINES_FIELD;

        static {
            ClassLoader cl = Hatches.class.getClassLoader();
            Class<?> gtRegs = null;
            Field mField = null;
            try {
                gtRegs = Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries", false, cl);
                mField = gtRegs.getField("MACHINES");
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            GT_REGISTRIES_CLS = gtRegs;
            MACHINES_FIELD = mField;
        }

        public record GTHatchStats(
            HatchType hatchType,
            CoreModelTypes.Voltage tier,
            int slotCapacity,
            long tankCapacityMB,
            boolean isME,
            Set<String> abilities
        ) {}

        public static void discoverGTCEuHatches(List<CoreCatalogAddon> collector) {
            if (collector == null) return;

            boolean registrySuccess = scanHatchesFromMachinesRegistry(collector);
            if (!registrySuccess || collector.stream().noneMatch(a -> a.getCategory() == CoreCatalogAddon.Category.HATCH_BUS)) {
                registerDefaultHatches(collector);
            }
        }

        private static boolean scanHatchesFromMachinesRegistry(List<CoreCatalogAddon> collector) {
            if (MACHINES_FIELD == null) return false;
            boolean foundAny = false;
            try {
                Object machinesRegistry = MACHINES_FIELD.get(null);
                if (machinesRegistry instanceof Iterable<?> iterable) {
                    for (Object machineDef : iterable) {
                        if (machineDef == null) continue;
                        if (processMachineDefHatch(machineDef, collector)) {
                            foundAny = true;
                        }
                    }
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return foundAny;
        }

        private static boolean processMachineDefHatch(Object machineDef, List<CoreCatalogAddon> collector) {
            try {
                Method mGetId = machineDef.getClass().getMethod("getId");
                mGetId.setAccessible(true);
                ResourceLocation id = (ResourceLocation) mGetId.invoke(machineDef);
                if (id == null) return false;

                GTHatchStats stats = extractStatsFromMachineDef(machineDef, id);
                if (stats == null) return false;

                ItemStack stack = getItemStackForDef(machineDef, id);
                String name = stack != null && !stack.isEmpty() ? stack.getHoverName().getString() : formatDisplayName(id);
                String desc = formatHatchDescription(stats);

                CompatGregtechAddons.Hatch addon = new CompatGregtechAddons.Hatch(
                    id.toString(),
                    name,
                    desc,
                    id,
                    stats.hatchType(),
                    stats.tier(),
                    stats.slotCapacity(),
                    stats.tankCapacityMB(),
                    stats.isME()
                );
                if (stats.abilities() != null) {
                    addon.setAbilities(stats.abilities());
                }
                if (stack != null) addon.setItemStackSample(stack);
                addon.setDiscoverySource("GTCEu Machine Registry [" + id + "]");
                if (!containsAddonId(collector, addon.getId())) {
                    collector.add(addon);
                }
                return true;
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return false;
        }

        public static GTHatchStats extractStatsFromMachineDef(Object machineDef, ResourceLocation id) {
            if (id == null) return null;
            if (STATS_CACHE.containsKey(id)) return STATS_CACHE.get(id);

            String path = id.getPath().toLowerCase(Locale.ROOT);
            if (isDisqualifiedHatchPath(path)) {
                return null;
            }

            CoreModelTypes.Voltage tier = extractTierFromPath(path);
            boolean isME = path.contains("me_") || path.contains("ae2") || path.contains("pattern");
            boolean isSteam = path.contains("steam_") || path.startsWith("lp_steam_") || path.startsWith("hp_steam_");
            Set<String> abilities = new LinkedHashSet<>();

            extractAbilitiesFromMachineDef(machineDef, abilities);

            HatchTypeAndCapacity parsed = resolveHatchTypeAndCapacity(path, tier, isSteam, isME, abilities);
            if (parsed == null || parsed.hatchType == null) {
                return null;
            }

            long baseTank = isSteam ? ((path.contains("hp_") || path.contains("high_pressure")) ? 16000L : 8000L) : calculateTankCapacityMB(tier);
            long tankCapacityMB = parsed.hatchType.isFluid() ? baseTank * parsed.slotCapacity : 0L;

            GTHatchStats stats = new GTHatchStats(parsed.hatchType, tier, parsed.slotCapacity, tankCapacityMB, parsed.isME, Collections.unmodifiableSet(abilities));
            STATS_CACHE.put(id, stats);
            return stats;
        }

        private static boolean isDisqualifiedHatchPath(String path) {
            return path.contains("energy") || path.contains("substation") || path.contains("laser_target")
                    || path.contains("laser_source") || path.contains("maintenance");
        }

        private static void extractAbilitiesFromMachineDef(Object machineDef, Set<String> abilities) {
            if (machineDef == null) return;
            try {
                for (Method m : machineDef.getClass().getMethods()) {
                    if (m.getParameterCount() == 0 && (m.getName().contains("PartAbilities") || m.getName().contains("Abilities"))) {
                        m.setAccessible(true);
                        Object res = m.invoke(machineDef);
                        extractAbilitiesFromObject(res, abilities);
                    }
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
        }

        private record HatchTypeAndCapacity(HatchType hatchType, int slotCapacity, boolean isME) {}

        private static HatchTypeAndCapacity resolveHatchTypeAndCapacity(String path, CoreModelTypes.Voltage tier, boolean isSteam, boolean isME, Set<String> abilities) {
            if (isSteam) {
                return resolveSteamHatch(path, abilities);
            }
            if (path.contains("dual") && (path.contains("hatch") || path.contains("bus"))) {
                return resolveDualHatch(path, abilities);
            }
            if (path.contains("pattern_provider") || path.contains("pattern")) {
                if (abilities.isEmpty()) {
                    abilities.add("IMPORT_ITEMS");
                    abilities.add("IMPORT_FLUIDS");
                }
                return new HatchTypeAndCapacity(HatchType.ME_PATTERN_PROVIDER, 16, true);
            }
            if (path.contains("input_bus") || path.contains("import_bus")) {
                if (abilities.isEmpty()) abilities.add("IMPORT_ITEMS");
                return new HatchTypeAndCapacity(HatchType.ITEM_INPUT, getBusSlotCount(tier), isME);
            }
            if (path.contains("output_bus") || path.contains("export_bus")) {
                if (abilities.isEmpty()) abilities.add("EXPORT_ITEMS");
                return new HatchTypeAndCapacity(HatchType.ITEM_OUTPUT, getBusSlotCount(tier), isME);
            }
            if (path.contains("input_hatch") || path.contains("fluid_import")) {
                if (abilities.isEmpty()) abilities.add("IMPORT_FLUIDS");
                return new HatchTypeAndCapacity(HatchType.FLUID_INPUT, extractMultiHatchSlots(path), isME);
            }
            if (path.contains("output_hatch") || path.contains("fluid_export")) {
                if (abilities.isEmpty()) abilities.add("EXPORT_FLUIDS");
                return new HatchTypeAndCapacity(HatchType.FLUID_OUTPUT, extractMultiHatchSlots(path), isME);
            }
            return null;
        }

        private static HatchTypeAndCapacity resolveSteamHatch(String path, Set<String> abilities) {
            if (path.contains("input_bus") || path.contains("import_bus")) {
                if (abilities.isEmpty()) abilities.add("STEAM_IMPORT_ITEMS");
                return new HatchTypeAndCapacity(HatchType.ITEM_INPUT, 4, false);
            }
            if (path.contains("output_bus") || path.contains("export_bus")) {
                if (abilities.isEmpty()) abilities.add("STEAM_EXPORT_ITEMS");
                return new HatchTypeAndCapacity(HatchType.ITEM_OUTPUT, 4, false);
            }
            if (path.contains("input_hatch") || path.contains("fluid_import") || path.equals("steam_hatch")) {
                if (abilities.isEmpty()) abilities.add("STEAM_IMPORT_FLUIDS");
                return new HatchTypeAndCapacity(HatchType.FLUID_INPUT, 1, false);
            }
            if (path.contains("output_hatch") || path.contains("fluid_export")) {
                if (abilities.isEmpty()) abilities.add("STEAM_EXPORT_FLUIDS");
                return new HatchTypeAndCapacity(HatchType.FLUID_OUTPUT, 1, false);
            }
            return null;
        }

        private static HatchTypeAndCapacity resolveDualHatch(String path, Set<String> abilities) {
            boolean isOutput = path.contains("output") || path.contains("export");
            HatchType hatchType = isOutput ? HatchType.DUAL_OUTPUT : HatchType.DUAL_INPUT;
            int slotCapacity = path.contains("4x") ? 4 : path.contains("9x") ? 9 : path.contains("16x") ? 16 : 4;
            if (abilities.isEmpty()) {
                if (hatchType == HatchType.DUAL_INPUT) {
                    abilities.add("IMPORT_ITEMS");
                    abilities.add("IMPORT_FLUIDS");
                } else {
                    abilities.add("EXPORT_ITEMS");
                    abilities.add("EXPORT_FLUIDS");
                }
            }
            return new HatchTypeAndCapacity(hatchType, slotCapacity, false);
        }

        private static void extractAbilitiesFromObject(Object obj, Set<String> abilities) {
            if (obj == null) return;
            if (obj instanceof Enum<?> e) {
                abilities.add(e.name().toUpperCase(Locale.ROOT));
                return;
            }
            if (obj instanceof Iterable<?> it) {
                for (Object item : it) extractAbilitiesFromObject(item, abilities);
                return;
            }
            if (obj.getClass().isArray()) {
                for (Object item : (Object[]) obj) extractAbilitiesFromObject(item, abilities);
                return;
            }

            if (tryExtractNamedAbility(obj, abilities)) return;

            String str = obj.toString().toUpperCase(Locale.ROOT);
            for (String token : str.split("[,\\s\\[\\]()]+")) {
                if (!token.isBlank() && (token.contains("IMPORT") || token.contains("EXPORT") || token.contains("STEAM") || token.contains("ENERGY") || token.contains("MAINTENANCE") || token.contains("PARALLEL"))) {
                    abilities.add(token);
                }
            }
        }

        private static boolean tryExtractNamedAbility(Object obj, Set<String> abilities) {
            for (String mName : new String[]{"getName", "name"}) {
                try {
                    Method m = obj.getClass().getMethod(mName);
                    m.setAccessible(true);
                    Object nameRes = m.invoke(obj);
                    if (nameRes != null) {
                        abilities.add(nameRes.toString().trim().toUpperCase(Locale.ROOT));
                        return true;
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return false;
        }

        public static int getBusSlotCount(CoreModelTypes.Voltage tier) {
            if (tier == null) return 1;
            return switch (tier) {
                case ULV -> 1;
                case LV -> 4;
                case MV -> 9;
                default -> 16;
            };
        }

        public static long calculateTankCapacityMB(CoreModelTypes.Voltage tier) {
            if (tier == null) return 16000L;
            int ord = tier.ordinal();
            return 8000L * (1L << Math.min(15, ord));
        }

        private static int extractMultiHatchSlots(String path) {
            if (path.contains("16x") || path.contains("hexadecatuple")) return 16;
            if (path.contains("9x") || path.contains("nonuple")) return 9;
            if (path.contains("4x") || path.contains("quad")) return 4;
            return 1;
        }

        private static CoreModelTypes.Voltage extractTierFromPath(String path) {
            for (CoreModelTypes.Voltage t : CoreModelTypes.Voltage.values()) {
                if (path.startsWith(t.name().toLowerCase(Locale.ROOT) + "_") ||
                    path.contains("_" + t.name().toLowerCase(Locale.ROOT) + "_") ||
                    path.endsWith("_" + t.name().toLowerCase(Locale.ROOT))) {
                    return t;
                }
            }
            return CoreModelTypes.Voltage.LV;
        }

        private static String formatHatchDescription(GTHatchStats stats) {
            if (stats == null) return "";
            if (stats.abilities().contains("STEAM_IMPORT_ITEMS") || stats.abilities().contains("STEAM_EXPORT_ITEMS")
                    || stats.abilities().contains("STEAM_IMPORT_FLUIDS") || stats.abilities().contains("STEAM_EXPORT_FLUIDS")) {
                if (stats.hatchType().isFluid()) {
                    return String.format(Locale.ROOT, "Steam Fluid Hatch (%,d mB)", stats.tankCapacityMB());
                } else {
                    return String.format(Locale.ROOT, "Steam Item Bus (%d Slots)", stats.slotCapacity());
                }
            }
            if (stats.isME()) {
                return "ME Automation Hatch (" + stats.slotCapacity() + " Slots)";
            }
            if (stats.hatchType().isFluid()) {
                return String.format(Locale.ROOT, "%s Fluid Hatch (%dx, %,d mB)",
                    stats.tier().getName(), stats.slotCapacity(), stats.tankCapacityMB());
            } else {
                return String.format(Locale.ROOT, "%s Item Bus (%d Slots)",
                    stats.tier().getName(), stats.slotCapacity());
            }
        }

        private static void registerDefaultHatches(List<CoreCatalogAddon> collector) {
            registerDefaultHatch(collector, "gtceu:steam_input_bus", "Steam Input Bus", "Steam Item Bus (4 Slots)", HatchType.ITEM_INPUT, CoreModelTypes.Voltage.ULV, 4, 0L, false, Set.of("STEAM_IMPORT_ITEMS"));
            registerDefaultHatch(collector, "gtceu:steam_output_bus", "Steam Output Bus", "Steam Item Bus (4 Slots)", HatchType.ITEM_OUTPUT, CoreModelTypes.Voltage.ULV, 4, 0L, false, Set.of("STEAM_EXPORT_ITEMS"));
            registerDefaultHatch(collector, "gtceu:steam_input_hatch", "Steam Input Hatch", "Steam Fluid Hatch (16,000 mB)", HatchType.FLUID_INPUT, CoreModelTypes.Voltage.ULV, 1, 16000L, false, Set.of("STEAM_IMPORT_FLUIDS"));
            registerDefaultHatch(collector, "gtceu:lp_steam_input_bus", "LP Steam Input Bus", "Steam Item Bus (4 Slots)", HatchType.ITEM_INPUT, CoreModelTypes.Voltage.ULV, 4, 0L, false, Set.of("STEAM_IMPORT_ITEMS"));
            registerDefaultHatch(collector, "gtceu:hp_steam_input_bus", "HP Steam Input Bus", "Steam Item Bus (4 Slots)", HatchType.ITEM_INPUT, CoreModelTypes.Voltage.ULV, 4, 0L, false, Set.of("STEAM_IMPORT_ITEMS"));
            registerDefaultHatch(collector, "gtceu:lp_steam_output_bus", "LP Steam Output Bus", "Steam Item Bus (4 Slots)", HatchType.ITEM_OUTPUT, CoreModelTypes.Voltage.ULV, 4, 0L, false, Set.of("STEAM_EXPORT_ITEMS"));
            registerDefaultHatch(collector, "gtceu:hp_steam_output_bus", "HP Steam Output Bus", "Steam Item Bus (4 Slots)", HatchType.ITEM_OUTPUT, CoreModelTypes.Voltage.ULV, 4, 0L, false, Set.of("STEAM_EXPORT_ITEMS"));
            registerDefaultHatch(collector, "gtceu:lp_steam_input_hatch", "LP Steam Input Hatch", "Steam Fluid Hatch (8,000 mB)", HatchType.FLUID_INPUT, CoreModelTypes.Voltage.ULV, 1, 8000L, false, Set.of("STEAM_IMPORT_FLUIDS"));
            registerDefaultHatch(collector, "gtceu:hp_steam_input_hatch", "HP Steam Input Hatch", "Steam Fluid Hatch (16,000 mB)", HatchType.FLUID_INPUT, CoreModelTypes.Voltage.ULV, 1, 16000L, false, Set.of("STEAM_IMPORT_FLUIDS"));
            registerDefaultHatch(collector, "gtceu:lp_steam_output_hatch", "LP Steam Output Hatch", "Steam Fluid Hatch (8,000 mB)", HatchType.FLUID_OUTPUT, CoreModelTypes.Voltage.ULV, 1, 8000L, false, Set.of("STEAM_EXPORT_FLUIDS"));
            registerDefaultHatch(collector, "gtceu:hp_steam_output_hatch", "HP Steam Output Hatch", "Steam Fluid Hatch (16,000 mB)", HatchType.FLUID_OUTPUT, CoreModelTypes.Voltage.ULV, 1, 16000L, false, Set.of("STEAM_EXPORT_FLUIDS"));
            registerDefaultHatch(collector, "gtceu:steam_hatch", "Steam Input Hatch", "Steam Fluid Hatch (16,000 mB)", HatchType.FLUID_INPUT, CoreModelTypes.Voltage.ULV, 1, 16000L, false, Set.of("STEAM_IMPORT_FLUIDS"));

            CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values();
            for (CoreModelTypes.Voltage tier : tiers) {
                String tStr = tier.name().toLowerCase(Locale.ROOT);
                int busSlots = getBusSlotCount(tier);
                long tankMB = calculateTankCapacityMB(tier);

                registerDefaultHatch(collector, "gtceu:" + tStr + "_input_bus", tier.getName() + " Input Bus", tier.getName() + " Input Bus (" + busSlots + " Slots)", HatchType.ITEM_INPUT, tier, busSlots, 0L, false, Set.of("IMPORT_ITEMS"));
                registerDefaultHatch(collector, "gtceu:" + tStr + "_output_bus", tier.getName() + " Output Bus", tier.getName() + " Output Bus (" + busSlots + " Slots)", HatchType.ITEM_OUTPUT, tier, busSlots, 0L, false, Set.of("EXPORT_ITEMS"));
                registerDefaultHatch(collector, "gtceu:" + tStr + "_input_hatch", tier.getName() + " Input Hatch", String.format(Locale.ROOT, "%s Input Hatch (1x, %,d mB)", tier.getName(), tankMB), HatchType.FLUID_INPUT, tier, 1, tankMB, false, Set.of("IMPORT_FLUIDS"));
                registerDefaultHatch(collector, "gtceu:" + tStr + "_output_hatch", tier.getName() + " Output Hatch", String.format(Locale.ROOT, "%s Output Hatch (1x, %,d mB)", tier.getName(), tankMB), HatchType.FLUID_OUTPUT, tier, 1, tankMB, false, Set.of("EXPORT_FLUIDS"));

                if (tier.ordinal() >= CoreModelTypes.Voltage.EV.ordinal()) {
                    registerDefaultHatch(collector, "gtceu:" + tStr + "_input_hatch_4x", tier.getName() + " 4x Input Hatch", String.format(Locale.ROOT, "%s 4x Input Hatch (4x, %,d mB)", tier.getName(), tankMB * 4), HatchType.FLUID_INPUT, tier, 4, tankMB * 4, false, Set.of("IMPORT_FLUIDS"));
                    registerDefaultHatch(collector, "gtceu:" + tStr + "_output_hatch_4x", tier.getName() + " 4x Output Hatch", String.format(Locale.ROOT, "%s 4x Output Hatch (4x, %,d mB)", tier.getName(), tankMB * 4), HatchType.FLUID_OUTPUT, tier, 4, tankMB * 4, false, Set.of("EXPORT_FLUIDS"));
                }

                if (tier.ordinal() >= CoreModelTypes.Voltage.IV.ordinal()) {
                    registerDefaultHatch(collector, "gtceu:" + tStr + "_input_hatch_9x", tier.getName() + " 9x Input Hatch", String.format(Locale.ROOT, "%s 9x Input Hatch (9x, %,d mB)", tier.getName(), tankMB * 9), HatchType.FLUID_INPUT, tier, 9, tankMB * 9, false, Set.of("IMPORT_FLUIDS"));
                    registerDefaultHatch(collector, "gtceu:" + tStr + "_output_hatch_9x", tier.getName() + " 9x Output Hatch", String.format(Locale.ROOT, "%s 9x Output Hatch (9x, %,d mB)", tier.getName(), tankMB * 9), HatchType.FLUID_OUTPUT, tier, 9, tankMB * 9, false, Set.of("EXPORT_FLUIDS"));
                }

                if (tier.ordinal() >= CoreModelTypes.Voltage.LuV.ordinal()) {
                    registerDefaultHatch(collector, "gtceu:" + tStr + "_input_hatch_16x", tier.getName() + " 16x Input Hatch", String.format(Locale.ROOT, "%s 16x Input Hatch (16x, %,d mB)", tier.getName(), tankMB * 16), HatchType.FLUID_INPUT, tier, 16, tankMB * 16, false, Set.of("IMPORT_FLUIDS"));
                    registerDefaultHatch(collector, "gtceu:" + tStr + "_output_hatch_16x", tier.getName() + " 16x Output Hatch", String.format(Locale.ROOT, "%s 16x Output Hatch (16x, %,d mB)", tier.getName(), tankMB * 16), HatchType.FLUID_OUTPUT, tier, 16, tankMB * 16, false, Set.of("EXPORT_FLUIDS"));
                }
            }

            registerDefaultHatch(collector, "gtceu:me_dual_input_hatch", "ME Dual Input Hatch", "ME Integrated Item & Fluid Input Hatch (16 Slots)", HatchType.DUAL_INPUT, CoreModelTypes.Voltage.IV, 16, 10000000L, true, Set.of("IMPORT_ITEMS", "IMPORT_FLUIDS"));
            registerDefaultHatch(collector, "gtceu:me_pattern_provider_hatch", "ME Pattern Provider Hatch", "AE2 Direct Pattern Automation Interface", HatchType.ME_PATTERN_PROVIDER, CoreModelTypes.Voltage.IV, 36, 10000000L, true, Set.of("IMPORT_ITEMS", "IMPORT_FLUIDS"));
        }

        private static void registerDefaultHatch(List<CoreCatalogAddon> collector, String idStr, String name, String desc,
                                                HatchType hatchType, CoreModelTypes.Voltage tier, int slotCapacity, long tankCapacityMB,
                                                boolean isME, Set<String> abilities) {
            ResourceLocation id = ResourceLocation.tryParse(idStr);
            if (id == null) return;
            CompatGregtechAddons.Hatch hatch = new CompatGregtechAddons.Hatch(
                id.toString(),
                name,
                desc,
                id,
                hatchType,
                tier,
                slotCapacity,
                tankCapacityMB,
                isME
            );
            hatch.setAbilities(abilities);
            if (!containsAddonId(collector, hatch.getId())) collector.add(hatch);
        }

        private static ItemStack getItemStackForDef(Object machineDef, ResourceLocation id) {
            if (id == null) return ItemStack.EMPTY;
            if (ForgeRegistries.ITEMS != null) {
                var item = ForgeRegistries.ITEMS.getValue(id);
                if (item != null) return new ItemStack(item);
            }
            return ItemStack.EMPTY;
        }

        private static boolean containsAddonId(List<CoreCatalogAddon> collector, String id) {
            if (collector == null || id == null) return false;
            for (CoreCatalogAddon a : collector) {
                if (a != null && id.equals(a.getId())) return true;
            }
            return false;
        }

        private static String formatDisplayName(ResourceLocation id) {
            if (id == null) return "";
            String raw = id.getPath();
            String[] parts = raw.split("_");
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                if (p.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" ");
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
            return sb.toString();
        }
    }
}
