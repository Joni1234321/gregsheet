package com.gtceu.calcboard;

import com.gtceu.calcboard.CompatGregtechAddons.Hatch.HatchType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

public final class CompatGregtechHatches {
    private CompatGregtechHatches() {}

    interface ReflectiveLookup {
        Object get() throws ReflectiveOperationException;
    }

    /** Runs a reflective lookup; null when GTCEu or the member is missing. */
    static Object reflect(ReflectiveLookup lookup) {
        try {
            return lookup.get();
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    private static final ClassLoader CL = CompatGregtechHatches.class.getClassLoader();
    /** GTCEu's GTRegistries.MACHINES. */
    static final Field MACHINES_FIELD = (Field) reflect(() -> Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries", false, CL).getField("MACHINES"));
    private static final Class<?> HOLDER_CLS = (Class<?>) reflect(() -> Class.forName("com.gregtechceu.gtceu.api.machine.IMachineBlockEntity", false, CL));
    private static volatile Object dummyHolder;

    /** A stand-in machine holder that answers every call with zero, false or null, so machines can be built off-world to read their stats. */
    static Object dummyHolder() {
        if (dummyHolder != null) return dummyHolder;
        if (HOLDER_CLS == null) return null;
        synchronized (CompatGregtechHatches.class) {
            if (dummyHolder == null) {
                try {
                    dummyHolder = Proxy.newProxyInstance(HOLDER_CLS.getClassLoader(), new Class<?>[] {HOLDER_CLS}, (proxy, method, args) -> {
                        Class<?> ret = method.getReturnType();
                        if (ret == boolean.class) return false;
                        if (ret == int.class || ret == byte.class || ret == short.class) return 0;
                        if (ret == long.class) return 0L;
                        if (ret == float.class) return 0f;
                        if (ret == double.class) return 0d;
                        return null;
                    });
                } catch (IllegalArgumentException | SecurityException ignored) {}
            }
        }
        return dummyHolder;
    }

    /** Hands every GTCEu machine definition to process; true when it accepted any. */
    static boolean scanMachineRegistry(Predicate<Object> process) {
        if (MACHINES_FIELD == null) return false;
        boolean foundAny = false;
        try {
            if (MACHINES_FIELD.get(null) instanceof Iterable<?> iterable) {
                for (Object machineDef : iterable) {
                    if (machineDef != null && process.test(machineDef)) foundAny = true;
                }
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {}
        return foundAny;
    }

    static ResourceLocation machineId(Object machineDef) throws ReflectiveOperationException {
        Method mGetId = machineDef.getClass().getMethod("getId");
        mGetId.setAccessible(true);
        return (ResourceLocation) mGetId.invoke(machineDef);
    }

    /** "lv_input_hatch" becomes "Lv Input Hatch". */
    static String formatDisplayName(ResourceLocation id) {
        StringBuilder sb = new StringBuilder();
        for (String part : id.getPath().split("_")) {
            if (!part.isEmpty()) sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(" ");
        }
        return sb.toString().trim();
    }

    public static class EnergyHatches {

        private static final Map<ResourceLocation, EnergyHatchStats> STATS_CACHE = new ConcurrentHashMap<>();
        private static final EnergyHatchStats NULL_STATS = new EnergyHatchStats(null, 0, false, false, false);
        private static final Map<ResourceLocation, EnergyHatchStats> KNOWN_HATCH_SPECS = buildKnownHatchSpecs();
        private static final Set<String> LASER_PART_NAMES = Set.of(
                "LaserHatchPartMachine", "LaserTargetHatchPartMachine", "LaserSourceHatchPartMachine", "SubstationLaserTargetPartMachine");

        private static final Class<?> ENERGY_HATCH_PART_CLS = (Class<?>) reflect(() -> Class.forName("com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine", false, CL));
        private static final Class<?> LASER_HATCH_PART_CLS = (Class<?>) reflect(() -> Class.forName("com.gregtechceu.gtceu.common.machine.multiblock.part.LaserHatchPartMachine", false, CL));
        private static final Class<?> PART_ABILITY_CLS = (Class<?>) reflect(() -> Class.forName("com.gregtechceu.gtceu.api.machine.multiblock.PartAbility", false, CL));
        private static final Method PART_ABILITY_IS_APPLICABLE = PART_ABILITY_CLS == null ? null : (Method) reflect(() -> PART_ABILITY_CLS.getMethod("isApplicable", Block.class));
        private static final Object ABILITY_INPUT_ENERGY = ability("INPUT_ENERGY");
        private static final Object ABILITY_SUBSTATION_INPUT_ENERGY = ability("SUBSTATION_INPUT_ENERGY");
        private static final Object ABILITY_INPUT_LASER = ability("INPUT_LASER");
        private static final Object ABILITY_OUTPUT_ENERGY = ability("OUTPUT_ENERGY");
        private static final Object ABILITY_SUBSTATION_OUTPUT_ENERGY = ability("SUBSTATION_OUTPUT_ENERGY");
        private static final Object ABILITY_OUTPUT_LASER = ability("OUTPUT_LASER");

        private static final ClassValue<Field> IO_FIELD_CACHE = new ClassValue<>() {
            @Override
            protected Field computeValue(Class<?> type) {
                for (Class<?> curr = type; curr != null && curr != Object.class; curr = curr.getSuperclass()) {
                    Class<?> c = curr;
                    Field f = (Field) reflect(() -> c.getDeclaredField("io"));
                    if (f != null) {
                        f.setAccessible(true);
                        return f;
                    }
                }
                return null;
            }
        };

        private static final ClassValue<Method> BLOCK_GETTER_CACHE = new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> type) {
                Method m = noArgMethod(type, "getBlock");
                return m != null ? m : noArgMethod(type, "get");
            }
        };

        private static final ClassValue<Method> BLOCK_DEF_GETTER_CACHE = new ClassValue<>() {
            @Override
            protected Method computeValue(Class<?> type) {
                Method m = noArgMethod(type, "getDefinition");
                return m != null ? m : noArgMethod(type, "getMachineDefinition");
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

        private static Method noArgMethod(Class<?> cls, String name) {
            Method m = (Method) reflect(() -> cls.getMethod(name));
            if (m != null) m.setAccessible(true);
            return m;
        }

        private static Object ability(String name) {
            return PART_ABILITY_CLS == null ? null : reflect(() -> PART_ABILITY_CLS.getField(name).get(null));
        }

        /** Every GTCEu and Star Technology energy hatch id with its tier, amps and kind, for when GTCEu can't be asked. */
        private static Map<ResourceLocation, EnergyHatchStats> buildKnownHatchSpecs() {
            Map<String, EnergyHatchStats> map = new HashMap<>();
            for (CoreModelTypes.Voltage tier : CoreModelTypes.Voltage.values()) {
                String t = "gtceu:" + tier.name().toLowerCase(Locale.ROOT);
                for (boolean out : new boolean[] {false, true}) {
                    String dir = out ? "output" : "input";
                    String laser = out ? "source" : "target";
                    map.put(t + "_energy_" + dir + "_hatch", new EnergyHatchStats(tier, 2, false, false, out));
                    for (int amp : new int[] {4, 16}) map.put(t + "_energy_" + dir + "_hatch_" + amp + "a", new EnergyHatchStats(tier, amp, false, false, out));
                    map.put(t + "_substation_" + dir + "_hatch_64a", new EnergyHatchStats(tier, 64, false, true, out));
                    map.put(t + "_laser_" + laser + "_hatch", new EnergyHatchStats(tier, 256, true, false, out));
                    for (int amp : new int[] {256, 1024, 4096}) {
                        EnergyHatchStats stats = new EnergyHatchStats(tier, amp, true, false, out);
                        map.put(t + "_laser_" + laser + "_hatch_" + amp + "a", stats);
                        map.put(t + "_" + amp + "a_laser_" + laser + "_hatch", stats);
                    }
                }
                for (int amp : new int[] {64, 256, 1024, 4096, 16384}) {
                    EnergyHatchStats dream = new EnergyHatchStats(tier, amp, false, false, false);
                    String prefix = "start_core:" + tier.name().toLowerCase(Locale.ROOT) + "_" + amp + "a_dream_link";
                    map.put(prefix + "_energy_hatch", dream);
                    map.put(prefix + "_hatch", dream);
                }
            }
            Map<ResourceLocation, EnergyHatchStats> byId = new HashMap<>();
            map.forEach((id, stats) -> byId.put(ResourceLocation.tryParse(id), stats));
            return Map.copyOf(byId);
        }

        public record EnergyHatchStats(CoreModelTypes.Voltage tier, int amperage, boolean isLaser, boolean isSubstation, boolean isDynamo) {}

        private static CompatGregtechAddons.EnergyHatch hatchAddon(ResourceLocation id, String name, EnergyHatchStats stats) {
            return new CompatGregtechAddons.EnergyHatch(id.toString(), name, formatHatchDescription(stats), id,
                    stats.tier(), stats.amperage(), stats.isLaser(), stats.isSubstation(), false, stats.isDynamo());
        }

        private static void addIfAbsent(List<CoreCatalogAddon> collector, CoreCatalogAddon addon) {
            if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.getId())) collector.add(addon);
        }

        /** From GTCEu's machine registry and the item registry; the default set fills in when inputs or dynamos are missing. */
        public static void discoverGTCEuEnergyHatches(List<CoreCatalogAddon> collector) {
            boolean registrySuccess = scanMachineRegistry(def -> processMachineDefHatch(def, collector));
            registrySuccess |= scanHatchesFromItemRegistry(collector);
            boolean hasInput = collector.stream().anyMatch(a -> a instanceof CompatGregtechAddons.EnergyHatch eh && !eh.isDynamo());
            boolean hasDynamo = collector.stream().anyMatch(a -> a instanceof CompatGregtechAddons.EnergyHatch eh && eh.isDynamo());
            if (!registrySuccess || !hasInput || !hasDynamo) {
                registerDefaultHatches(collector, false);
                registerDefaultHatches(collector, true);
            }
        }

        private static boolean processMachineDefHatch(Object machineDef, List<CoreCatalogAddon> collector) {
            try {
                ResourceLocation id = machineId(machineDef);
                if (id == null) return false;
                EnergyHatchStats stats = extractStatsFromMachineDef(machineDef, id);
                if (stats == null) return false;
                ItemStack stack = getItemStackForDef(machineDef, id);
                CompatGregtechAddons.EnergyHatch addon = hatchAddon(id, stack != null && !stack.isEmpty() ? stack.getHoverName().getString() : formatDisplayName(id), stats);
                if (stack != null) addon.setItemStackSample(stack);
                addon.setDiscoverySource("GTCEu Machine Registry [" + id + "]");
                addIfAbsent(collector, addon);
                return true;
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return false;
            }
        }

        private static boolean scanHatchesFromItemRegistry(List<CoreCatalogAddon> collector) {
            if (ForgeRegistries.ITEMS == null) return false;
            boolean foundAny = false;
            for (Map.Entry<net.minecraft.resources.ResourceKey<Item>, Item> entry : ForgeRegistries.ITEMS.getEntries()) {
                ResourceLocation id = entry.getKey().location();
                EnergyHatchStats stats = resolveStatsForItem(entry.getValue(), id);
                if (stats == null) continue;
                ItemStack stack = new ItemStack(entry.getValue());
                CompatGregtechAddons.EnergyHatch addon = hatchAddon(id, stack.getHoverName().getString(), stats);
                addon.setItemStackSample(stack);
                addon.setDiscoverySource("Item Registry [" + id + "]");
                if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.getId())) {
                    collector.add(addon);
                    foundAny = true;
                }
            }
            return foundAny;
        }

        private static EnergyHatchStats resolveStatsForItem(Item item, ResourceLocation id) {
            if (item instanceof BlockItem blockItem) {
                Block block = blockItem.getBlock();
                Method m = BLOCK_DEF_GETTER_CACHE.get(block.getClass());
                Object def = m == null ? null : reflect(() -> m.invoke(block));
                EnergyHatchStats defStats = def != null ? extractStatsFromMachineDef(def, id) : null;
                if (defStats != null) {
                    STATS_CACHE.put(id, defStats);
                    return defStats;
                }
            }
            return getEnergyHatchStats(id, true);
        }

        private static String formatHatchDescription(EnergyHatchStats stats) {
            String kind = stats.isDynamo() ? (stats.isLaser() ? "Laser Source Output" : "Dynamo Output Hatch")
                    : (stats.isLaser() ? "Laser Target Input" : "Energy Input Hatch");
            return String.format(Locale.ROOT, "%s (%s, %,dA)", kind, stats.tier().getName(), stats.amperage());
        }

        /** Puts in the tier's plain 2A energy input (or, on a generator, dynamo) hatch in place of the current ones. */
        public static boolean installDefaultEnergyHatch(CoreModelNode node, CoreModelTypes.Voltage targetTier) {
            if (node == null || targetTier == null || !node.isMultiblock()) return false;
            if (!EnergyCalculator.requiresEnergyHatch(node)) return false;

            node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH);
            boolean isDynamo = node.isGenerator();
            ResourceLocation hatchId = ResourceLocation.tryParse("gtceu:" + targetTier.name().toLowerCase(Locale.ROOT) + (isDynamo ? "_energy_output_hatch" : "_energy_input_hatch"));
            if (hatchId == null) return false;

            EnergyHatchStats stats = getEnergyHatchStats(hatchId, true);
            int amp = stats != null ? stats.amperage() : 2;
            String name = targetTier.getName() + (isDynamo ? " Dynamo Hatch (" : " Energy Input Hatch (") + amp + "A)";
            CompatGregtechAddons.Lifecycle.onAddonInstalled(node, hatchAddon(hatchId, name, new EnergyHatchStats(targetTier, amp, false, false, isDynamo)));
            node.setTargetTier(targetTier);
            node.markOverclockDirty();
            return true;
        }

        /** GTCEu's energy, substation and laser hatches for every tier they exist at. */
        private static void registerDefaultHatches(List<CoreCatalogAddon> collector, boolean isDynamo) {
            String dir = isDynamo ? "output" : "input";
            String labelBase = isDynamo ? "Dynamo Hatch" : "Energy Input Hatch";
            CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values();

            for (CoreModelTypes.Voltage tier : tiers) {
                ResourceLocation id = ResourceLocation.tryParse("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_energy_" + dir + "_hatch");
                addIfAbsent(collector, hatchAddon(id, tier.getName() + " " + labelBase + " (2A)", new EnergyHatchStats(tier, 2, false, false, isDynamo)));
            }
            for (int amp : new int[] {4, 16}) {
                for (CoreModelTypes.Voltage tier : tiers) {
                    if (tier.ordinal() < CoreModelTypes.Voltage.EV.ordinal()) continue;
                    ResourceLocation id = ResourceLocation.tryParse("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_energy_" + dir + "_hatch_" + amp + "a");
                    addIfAbsent(collector, hatchAddon(id, tier.getName() + " " + amp + "A " + labelBase, new EnergyHatchStats(tier, amp, false, false, isDynamo)));
                }
            }
            String subLabel = isDynamo ? "64A Substation Dynamo Hatch" : "64A Substation Input Hatch";
            for (CoreModelTypes.Voltage tier : tiers) {
                if (tier.ordinal() < CoreModelTypes.Voltage.IV.ordinal()) continue;
                ResourceLocation id = ResourceLocation.tryParse("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_substation_" + dir + "_hatch_64a");
                addIfAbsent(collector, hatchAddon(id, tier.getName() + " " + subLabel, new EnergyHatchStats(tier, 64, false, true, isDynamo)));
            }
            String kind = isDynamo ? "source" : "target";
            String label = isDynamo ? "Laser Source Hatch" : "Laser Target Hatch";
            for (CoreModelTypes.Voltage tier : tiers) {
                if (tier.ordinal() < CoreModelTypes.Voltage.IV.ordinal()) continue;
                String tierLower = tier.name().toLowerCase(Locale.ROOT);
                for (int amp : new int[] {256, 1024, 4096}) {
                    String name = String.format(Locale.ROOT, "%s %,dA %s", tier.getName(), amp, label);
                    EnergyHatchStats stats = new EnergyHatchStats(tier, amp, true, false, isDynamo);
                    addIfAbsent(collector, hatchAddon(ResourceLocation.tryParse("gtceu:" + tierLower + "_laser_" + kind + "_hatch_" + amp + "a"), name, stats));
                    addIfAbsent(collector, hatchAddon(ResourceLocation.tryParse("gtceu:" + tierLower + "_" + amp + "a_laser_" + kind + "_hatch"), name, stats));
                }
            }
        }

        /** Asks GTCEu first, then the known list; the answer, even "not a hatch", is cached. */
        private static EnergyHatchStats getEnergyHatchStats(ResourceLocation id, boolean allowDynamo) {
            if (id == null) return null;
            EnergyHatchStats stats = STATS_CACHE.get(id);
            if (stats == null) {
                stats = queryStatsFromGTRegistries(id);
                if (stats == null) stats = KNOWN_HATCH_SPECS.get(id);
                STATS_CACHE.put(id, stats != null ? stats : NULL_STATS);
            }
            if (stats == NULL_STATS) return null;
            return (!allowDynamo && stats.isDynamo()) ? null : stats;
        }

        private static EnergyHatchStats queryStatsFromGTRegistries(ResourceLocation id) {
            if (MACHINES_FIELD == null) return null;
            try {
                Object machinesRegistry = MACHINES_FIELD.get(null);
                if (machinesRegistry != null) {
                    Method mGet = machinesRegistry.getClass().getMethod("get", ResourceLocation.class);
                    mGet.setAccessible(true);
                    Object def = mGet.invoke(machinesRegistry, id);
                    if (def != null) return extractStatsFromMachineDef(def, id);
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        /**
         * Reads the hatch from its GTCEu part abilities and a throwaway machine built on the dummy holder; the known list
         * fills gaps. Null when it is not an energy hatch at all.
         */
        private static EnergyHatchStats extractStatsFromMachineDef(Object def, ResourceLocation id) {
            Block block = extractBlockFromMachineDef(def);
            boolean inEnergy = isAbilityApplicable(ABILITY_INPUT_ENERGY, block);
            boolean inSub = isAbilityApplicable(ABILITY_SUBSTATION_INPUT_ENERGY, block);
            boolean inLaser = isAbilityApplicable(ABILITY_INPUT_LASER, block);
            boolean outEnergy = isAbilityApplicable(ABILITY_OUTPUT_ENERGY, block);
            boolean outSub = isAbilityApplicable(ABILITY_SUBSTATION_OUTPUT_ENERGY, block);
            boolean outLaser = isAbilityApplicable(ABILITY_OUTPUT_LASER, block);
            boolean matchedAbility = inEnergy || inSub || inLaser || outEnergy || outSub || outLaser;

            Object machine = instantiateDummyMachine(def);
            String simpleName = machine != null ? machine.getClass().getSimpleName() : def.getClass().getSimpleName();
            boolean isLaserClass = (LASER_HATCH_PART_CLS != null && LASER_HATCH_PART_CLS.isInstance(machine)) || LASER_PART_NAMES.contains(simpleName);
            boolean isEnergyPartClass = (ENERGY_HATCH_PART_CLS != null && ENERGY_HATCH_PART_CLS.isInstance(machine)) || isLaserClass
                    || "EnergyHatchPartMachine".equals(simpleName) || "SubstationLaserTarget".equals(simpleName);

            EnergyHatchStats knownSpec = id != null ? KNOWN_HATCH_SPECS.get(id) : null;
            if (!matchedAbility && !isEnergyPartClass && knownSpec == null) return null;

            boolean isDynamo = resolveIsDynamo(matchedAbility, outEnergy || outSub || outLaser, machine, simpleName, knownSpec);
            boolean isLaser = inLaser || outLaser || isLaserClass || (knownSpec != null && knownSpec.isLaser());
            boolean isSubstation = inSub || outSub || "SubstationLaserTargetPartMachine".equals(simpleName) || "SubstationLaserTarget".equals(simpleName)
                    || (knownSpec != null && knownSpec.isSubstation());

            int tierInt = extractTierIndex(def);
            if (tierInt < 0 && machine != null) tierInt = extractTierIndex(machine);
            CoreModelTypes.Voltage tier = tierInt >= 0 && tierInt < CoreModelTypes.Voltage.values().length ? CoreModelTypes.Voltage.values()[tierInt]
                    : knownSpec != null ? knownSpec.tier() : CoreModelTypes.Voltage.LV;
            return new EnergyHatchStats(tier, resolveAmperage(def, machine, knownSpec, isLaser, isSubstation), isLaser, isSubstation, isDynamo);
        }

        private static boolean resolveIsDynamo(boolean matchedAbility, boolean outAbility, Object machine, String simpleName, EnergyHatchStats knownSpec) {
            if (matchedAbility) return outAbility;
            if ("LaserSourceHatchPartMachine".equals(simpleName)) return true;
            Boolean ioOut = extractIoDirectionIsOut(machine);
            if (ioOut != null) return ioOut;
            if (machine != null && extractBoolean(machine, "isExport", "isOutput", "isDynamo")) return true;
            return knownSpec != null && knownSpec.isDynamo();
        }

        /** The part's IO direction, from getIo() or its io field. */
        private static Boolean extractIoDirectionIsOut(Object machine) {
            if (machine == null) return null;
            if (reflect(() -> machine.getClass().getMethod("getIo").invoke(machine)) instanceof Enum<?> e) return "OUT".equals(e.name());
            Field fIo = IO_FIELD_CACHE.get(machine.getClass());
            if (fIo != null && reflect(() -> fIo.get(machine)) instanceof Enum<?> e) return "OUT".equals(e.name());
            return null;
        }

        private static int extractTierIndex(Object target) {
            try {
                Method m = target.getClass().getMethod("getTier");
                m.setAccessible(true);
                if (m.invoke(target) instanceof Number n) return n.intValue();
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return -1;
        }

        /** From the machine, its fields or energy container, the definition, the known list, else 256A laser / 64A substation / 2A. */
        private static int resolveAmperage(Object def, Object machine, EnergyHatchStats knownSpec, boolean isLaser, boolean isSubstation) {
            int amp = 0;
            if (machine != null) {
                amp = extractInt(machine, "getAmperage", "getMaxAmperage", "getAmps", "getInAmperage", "getOutAmperage");
                if (amp <= 0) amp = extractAmperageFromFields(machine);
            }
            if (amp <= 0) amp = extractInt(def, "getAmperage", "getMaxAmperage", "getAmps");
            if (amp <= 0 && knownSpec != null) amp = knownSpec.amperage();
            if (amp <= 0) amp = isLaser ? 256 : (isSubstation ? 64 : 2);
            return amp;
        }

        private static int extractAmperageFromFields(Object machine) {
            for (Class<?> curr = machine.getClass(); curr != null && curr != Object.class; curr = curr.getSuperclass()) {
                for (Field f : curr.getDeclaredFields()) {
                    try {
                        f.setAccessible(true);
                        String fName = f.getName();
                        if (("amperage".equals(fName) || "maxAmperage".equals(fName)) && f.get(machine) instanceof Number n && n.intValue() > 0) return n.intValue();
                        if ("energyContainer".equals(fName) || "buffer".equals(fName)) {
                            Object container = f.get(machine);
                            int inAmp = container != null ? extractInt(container, "getInputAmperage", "getOutputAmperage", "getAmperage") : 0;
                            if (inAmp > 0) return inAmp;
                        }
                    } catch (ReflectiveOperationException | LinkageError ignored) {}
                }
            }
            return 0;
        }

        private static Block extractBlockFromMachineDef(Object def) {
            Method m = BLOCK_GETTER_CACHE.get(def.getClass());
            return m != null && reflect(() -> m.invoke(def)) instanceof Block b ? b : null;
        }

        private static boolean isAbilityApplicable(Object abilityObj, Block block) {
            if (abilityObj == null || block == null || PART_ABILITY_IS_APPLICABLE == null) return false;
            return Boolean.TRUE.equals(reflect(() -> PART_ABILITY_IS_APPLICABLE.invoke(abilityObj, block)));
        }

        private static Object instantiateDummyMachine(Object def) {
            Object holder = dummyHolder();
            Method m = holder != null ? CREATE_MACHINE_METHOD_CACHE.get(def.getClass()) : null;
            return m != null ? reflect(() -> m.invoke(def, holder)) : null;
        }

        public static CoreCatalogAddon parseEnergyHatch(ItemStack stack, ResourceLocation id) {
            if (id == null) return null;
            boolean hasStack = stack != null && !stack.isEmpty();
            EnergyHatchStats stats = hasStack ? resolveStatsForItem(stack.getItem(), id) : getEnergyHatchStats(id, true);
            if (stats == null) return null;
            CompatGregtechAddons.EnergyHatch addon = hatchAddon(id, hasStack ? stack.getHoverName().getString() : formatDisplayName(id), stats);
            if (hasStack) addon.setItemStackSample(stack);
            return addon;
        }

        private static ItemStack getItemStackForDef(Object def, ResourceLocation id) {
            if (reflect(() -> def.getClass().getMethod("asItem").invoke(def)) instanceof Item item && item != net.minecraft.world.item.Items.AIR) {
                return new ItemStack(item);
            }
            if (ForgeRegistries.ITEMS != null) {
                Item item = ForgeRegistries.ITEMS.getValue(id);
                if (item != null && item != net.minecraft.world.item.Items.AIR) return new ItemStack(item);
            }
            return null;
        }

        /** The first of the named no-argument methods that returns a positive number. */
        static int extractInt(Object target, String... methodNames) {
            if (target == null) return 0;
            for (String mName : methodNames) {
                try {
                    Method m = target.getClass().getMethod(mName);
                    m.setAccessible(true);
                    if (m.invoke(target) instanceof Number n && n.intValue() > 0) return n.intValue();
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return 0;
        }

        /** The first of the named no-argument methods that returns a boolean. */
        static boolean extractBoolean(Object target, String... methodNames) {
            if (target == null) return false;
            for (String mName : methodNames) {
                try {
                    Method m = target.getClass().getMethod(mName);
                    m.setAccessible(true);
                    if (m.invoke(target) instanceof Boolean b) return b;
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            return false;
        }
    }

    /** Voltage tiers, overclock limits and energy capacity from a GTCEu machine's energy hatches. */
    public static final class EnergyCalculator {

        private EnergyCalculator() {}

        private static List<CompatGregtechAddons.EnergyHatch> energyHatches(CoreModelNode node) {
            return node.getAddons().stream().filter(CompatGregtechAddons.EnergyHatch.class::isInstance).map(CompatGregtechAddons.EnergyHatch.class::cast).toList();
        }

        /** The structure's energy hatch slots, else 2; one on a turbine or combustion engine, none on a steam multiblock. */
        public static int getMaxAllowedEnergyHatches(CoreModelNode node) {
            if (node == null || !node.isMultiblock()) return 1;
            if (node.isGenerator() && (node.isTurbine() || CompatGregtechCombustion.isCombustionFamily(node))) return 1;

            ResourceLocation mbId = node.getMachineIcon();
            CoreCatalogParts.StructureDef def = mbId != null ? CoreCatalogParts.Structures.getStructure(mbId) : null;
            if (def == null && node.getMultiblockWorkstation() != null) {
                mbId = node.getMultiblockWorkstation();
                def = CoreCatalogParts.Structures.getStructure(mbId);
            }
            if (mbId != null && CoreCatalogMultiblocks.isSteamMultiblock(mbId)) return 0;
            return def != null && def.energyHatchSlotCount() > 0 ? def.energyHatchSlotCount() : 2;
        }

        /** Two hatches of one tier run the machine a tier higher (GTCEu: 2A of a tier counts as the next tier); else the best hatch. */
        public static CoreModelTypes.Voltage getPrimaryEnergyHatchTier(CoreModelNode node) {
            if (node == null) return null;
            List<CompatGregtechAddons.EnergyHatch> hatches = energyHatches(node);
            if (hatches.isEmpty()) return null;
            if (hatches.size() == 2 && getMaxAllowedEnergyHatches(node) >= 2 && hatches.get(0).getTier() == hatches.get(1).getTier()) {
                CoreModelTypes.Voltage base = hatches.get(0).getTier();
                return base.ordinal() < CoreModelTypes.Voltage.MAX.ordinal() ? CoreModelTypes.Voltage.getByIndex(base.ordinal() + 1) : base;
            }
            CoreModelTypes.Voltage maxSingleHatchTier = CoreModelTypes.Voltage.ULV;
            for (var h : hatches) {
                if (h.getTier().ordinal() > maxSingleHatchTier.ordinal()) maxSingleHatchTier = h.getTier();
            }
            return maxSingleHatchTier;
        }

        public static boolean requiresEnergyHatch(CoreModelNode node) {
            if (node == null || !node.isMultiblock() || node.isModule()) return false;
            if (node.isTurbine() || CompatGregtechTurbines.isTurbine(node) || node.isFusion() || CompatGregtechHardware.Fusion.isFusion(node)) return false;
            if (node.getEnergyType() != CoreModelTypes.Energy.ELECTRIC_EU) return false;
            if (CompatGregtechPower.isBoilerRecipe(node) || CompatGregtechCombustion.isCombustionFamily(node)) return false;
            return !(node.getSteamMode() != null && node.getSteamMode().isSteam()) && !CoreCatalogMultiblocks.isSteamMultiblock(node);
        }

        /** The machine runs at its hatches' tier (or its recipe tier without hatches); a turbine's dynamo follows them too. */
        public static void updateNodeTierFromEnergyHatches(CoreModelNode node) {
            if (node == null) return;
            CoreModelTypes.Voltage hatchTier = getPrimaryEnergyHatchTier(node);
            if (hatchTier == null) {
                if (node.getRecipeTier() != null) node.setTargetTier(node.getRecipeTier());
                return;
            }
            node.setTargetTier(hatchTier);
            if (CompatGregtechTurbines.isTurbine(node)) {
                List<CompatGregtechAddons.EnergyHatch> hatches = energyHatches(node);
                if (!hatches.isEmpty()) {
                    CompatGregtechTurbines.setDynamoTier(node, hatches.get(0).getTier());
                    CompatGregtechTurbines.setDynamoAmperage(node, hatches.stream().mapToInt(CompatGregtechAddons.EnergyHatch::getAmperage).sum());
                }
            }
        }

        /** A parallel hatch on a machine set above its recipe tier. */
        private static boolean isParallelOverclocked(CoreModelNode node) {
            boolean hasParallelHatch = node.getAddons().stream().anyMatch(a ->
                    a instanceof CompatGregtechAddons.ParallelHatch || a.getCategory() == CoreCatalogAddon.Category.PARALLEL);
            return hasParallelHatch && node.getRecipeTier() != null && node.getTargetTier().ordinal() > node.getRecipeTier().ordinal();
        }

        /** Sum of voltage x amps over the hatches; without hatches, 16A at the machine tier for a parallel-overclocked machine. */
        public static long getMaxEUtCapacity(CoreModelNode node) {
            if (node == null) return Long.MAX_VALUE;
            List<CompatGregtechAddons.EnergyHatch> hatches = energyHatches(node);
            if (!hatches.isEmpty()) {
                long total = 0;
                for (var h : hatches) total += (long) h.getTier().getVoltage() * h.getAmperage();
                return total;
            }
            if (node.getTargetTier() != null && isParallelOverclocked(node)) return node.getTargetTier().getVoltage() * 16L;
            return Long.MAX_VALUE;
        }

        public static long getOverclockVoltage(CoreModelNode node) {
            if (node == null) return Long.MAX_VALUE;
            List<CompatGregtechAddons.EnergyHatch> hatches = energyHatches(node);
            if (!hatches.isEmpty()) {
                long totalInputVoltage = 0;
                long inputAmperage = 0;
                for (var h : hatches) {
                    totalInputVoltage += (long) h.getTier().getVoltage() * h.getAmperage();
                    inputAmperage += h.getAmperage();
                }
                if (totalInputVoltage <= 1 || inputAmperage <= 1) return totalInputVoltage;
                return calculateEffectiveOverclockVoltage(totalInputVoltage, inputAmperage);
            }
            if (node.isMultiblock() && requiresEnergyHatch(node)) return Long.MAX_VALUE;
            if (node.isMultiblock() && node.getTargetTier() != null && isParallelOverclocked(node)) return node.getTargetTier().getVoltage();
            return Long.MAX_VALUE;
        }

        /**
         * GTCEu's overclock voltage from several amps: amps that are a power of 4 or have an odd prime factor count as
         * one amp at the full voltage, otherwise the amps are folded down by 4 (or 2) into a higher voltage. One amp
         * then rounds down to a whole tier.
         */
        private static long calculateEffectiveOverclockVoltage(long totalInputVoltage, long inputAmperage) {
            long voltage = totalInputVoltage;
            long amperage = inputAmperage;
            if (hasPrimeFactorGreaterThanTwo(amperage) || isPowerOfFour(amperage)) {
                amperage = 1;
            } else if (amperage % 4 == 0) {
                while (amperage > 4) amperage /= 4;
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
            return l != 0 && (l & (l - 1)) == 0 && (l & 0x55555555L) != 0;
        }

        public static boolean hasEnergyHatch(CoreModelNode node) {
            if (node == null) return false;
            for (CoreCatalogAddon a : node.getAddons()) {
                if (a instanceof CompatGregtechAddons.EnergyHatch || a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH) return true;
            }
            return false;
        }
    }

    public static class Hatches {

        private static final Map<ResourceLocation, GTHatchStats> STATS_CACHE = new ConcurrentHashMap<>();

        public record GTHatchStats(HatchType hatchType, CoreModelTypes.Voltage tier, int slotCapacity, long tankCapacityMB, boolean isME, Set<String> abilities) {}

        /** Input/output buses and hatches from GTCEu's machine registry; the default set when none are found. */
        public static void discoverGTCEuHatches(List<CoreCatalogAddon> collector) {
            boolean registrySuccess = scanMachineRegistry(def -> processMachineDefHatch(def, collector));
            if (!registrySuccess || collector.stream().noneMatch(a -> a.getCategory() == CoreCatalogAddon.Category.HATCH_BUS)) {
                registerDefaultHatches(collector);
            }
        }

        private static boolean processMachineDefHatch(Object machineDef, List<CoreCatalogAddon> collector) {
            try {
                ResourceLocation id = machineId(machineDef);
                if (id == null) return false;
                GTHatchStats stats = extractStatsFromMachineDef(machineDef, id);
                if (stats == null) return false;
                ItemStack stack = getItemStackForDef(id);
                String name = !stack.isEmpty() ? stack.getHoverName().getString() : formatDisplayName(id);
                CompatGregtechAddons.Hatch addon = new CompatGregtechAddons.Hatch(id.toString(), name, formatHatchDescription(stats), id,
                        stats.hatchType(), stats.tier(), stats.slotCapacity(), stats.tankCapacityMB(), stats.isME());
                addon.setAbilities(stats.abilities());
                addon.setItemStackSample(stack);
                addon.setDiscoverySource("GTCEu Machine Registry [" + id + "]");
                if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.getId())) collector.add(addon);
                return true;
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return false;
            }
        }

        /** Kind, tier, size and abilities of a bus or hatch, mostly from its id; null for anything else (energy, maintenance...). */
        public static GTHatchStats extractStatsFromMachineDef(Object machineDef, ResourceLocation id) {
            if (id == null) return null;
            GTHatchStats cached = STATS_CACHE.get(id);
            if (cached != null) return cached;

            String path = id.getPath().toLowerCase(Locale.ROOT);
            if (path.contains("energy") || path.contains("substation") || path.contains("laser_target")
                    || path.contains("laser_source") || path.contains("maintenance")) {
                return null;
            }

            CoreModelTypes.Voltage tier = extractTierFromPath(path);
            boolean isME = path.contains("me_") || path.contains("ae2") || path.contains("pattern");
            boolean isSteam = path.contains("steam_") || path.startsWith("lp_steam_") || path.startsWith("hp_steam_");
            Set<String> abilities = new LinkedHashSet<>();
            if (machineDef != null) {
                try {
                    for (Method m : machineDef.getClass().getMethods()) {
                        if (m.getParameterCount() == 0 && m.getName().contains("Abilities")) {
                            m.setAccessible(true);
                            extractAbilitiesFromObject(m.invoke(machineDef), abilities);
                        }
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }

            HatchTypeAndCapacity parsed = isSteam ? resolveSteamHatch(path, abilities) : resolveHatchTypeAndCapacity(path, tier, isME, abilities);
            if (parsed == null) return null;

            long baseTank = isSteam ? ((path.contains("hp_") || path.contains("high_pressure")) ? 16000L : 8000L) : calculateTankCapacityMB(tier);
            long tankCapacityMB = parsed.hatchType.isFluid() ? baseTank * parsed.slotCapacity : 0L;
            GTHatchStats stats = new GTHatchStats(parsed.hatchType, tier, parsed.slotCapacity, tankCapacityMB, parsed.isME, Collections.unmodifiableSet(abilities));
            STATS_CACHE.put(id, stats);
            return stats;
        }

        private record HatchTypeAndCapacity(HatchType hatchType, int slotCapacity, boolean isME) {}

        /** Fills in the default abilities when GTCEu gave none. */
        private static HatchTypeAndCapacity typed(Set<String> abilities, HatchType type, int slots, boolean isME, String... defaultAbilities) {
            if (abilities.isEmpty()) abilities.addAll(List.of(defaultAbilities));
            return new HatchTypeAndCapacity(type, slots, isME);
        }

        private static HatchTypeAndCapacity resolveHatchTypeAndCapacity(String path, CoreModelTypes.Voltage tier, boolean isME, Set<String> abilities) {
            if (path.contains("dual") && (path.contains("hatch") || path.contains("bus"))) {
                int slots = path.contains("4x") ? 4 : path.contains("9x") ? 9 : path.contains("16x") ? 16 : 4;
                return path.contains("output") || path.contains("export")
                        ? typed(abilities, HatchType.DUAL_OUTPUT, slots, false, "EXPORT_ITEMS", "EXPORT_FLUIDS")
                        : typed(abilities, HatchType.DUAL_INPUT, slots, false, "IMPORT_ITEMS", "IMPORT_FLUIDS");
            }
            if (path.contains("pattern")) return typed(abilities, HatchType.ME_PATTERN_PROVIDER, 16, true, "IMPORT_ITEMS", "IMPORT_FLUIDS");
            if (path.contains("input_bus") || path.contains("import_bus")) return typed(abilities, HatchType.ITEM_INPUT, getBusSlotCount(tier), isME, "IMPORT_ITEMS");
            if (path.contains("output_bus") || path.contains("export_bus")) return typed(abilities, HatchType.ITEM_OUTPUT, getBusSlotCount(tier), isME, "EXPORT_ITEMS");
            if (path.contains("input_hatch") || path.contains("fluid_import")) return typed(abilities, HatchType.FLUID_INPUT, extractMultiHatchSlots(path), isME, "IMPORT_FLUIDS");
            if (path.contains("output_hatch") || path.contains("fluid_export")) return typed(abilities, HatchType.FLUID_OUTPUT, extractMultiHatchSlots(path), isME, "EXPORT_FLUIDS");
            return null;
        }

        private static HatchTypeAndCapacity resolveSteamHatch(String path, Set<String> abilities) {
            if (path.contains("input_bus") || path.contains("import_bus")) return typed(abilities, HatchType.ITEM_INPUT, 4, false, "STEAM_IMPORT_ITEMS");
            if (path.contains("output_bus") || path.contains("export_bus")) return typed(abilities, HatchType.ITEM_OUTPUT, 4, false, "STEAM_EXPORT_ITEMS");
            if (path.contains("input_hatch") || path.contains("fluid_import") || path.equals("steam_hatch")) {
                return typed(abilities, HatchType.FLUID_INPUT, 1, false, "STEAM_IMPORT_FLUIDS");
            }
            if (path.contains("output_hatch") || path.contains("fluid_export")) return typed(abilities, HatchType.FLUID_OUTPUT, 1, false, "STEAM_EXPORT_FLUIDS");
            return null;
        }

        /** Ability names from enums, lists, arrays, objects with a name, or words like IMPORT/EXPORT in their text. */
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
            for (String mName : new String[] {"getName", "name"}) {
                try {
                    Method m = obj.getClass().getMethod(mName);
                    m.setAccessible(true);
                    Object nameRes = m.invoke(obj);
                    if (nameRes != null) {
                        abilities.add(nameRes.toString().trim().toUpperCase(Locale.ROOT));
                        return;
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {}
            }
            for (String token : obj.toString().toUpperCase(Locale.ROOT).split("[,\\s\\[\\]()]+")) {
                if (!token.isBlank() && (token.contains("IMPORT") || token.contains("EXPORT") || token.contains("STEAM") || token.contains("ENERGY")
                        || token.contains("MAINTENANCE") || token.contains("PARALLEL"))) {
                    abilities.add(token);
                }
            }
        }

        /** GTCEu bus slots: ULV 1, LV 4, MV 9, HV and up 16. */
        public static int getBusSlotCount(CoreModelTypes.Voltage tier) {
            if (tier == null) return 1;
            return switch (tier) {
                case ULV -> 1;
                case LV -> 4;
                case MV -> 9;
                default -> 16;
            };
        }

        /** GTCEu hatch tank: 8000 mB doubled per tier. */
        private static long calculateTankCapacityMB(CoreModelTypes.Voltage tier) {
            return 8000L * (1L << Math.min(15, tier.ordinal()));
        }

        private static int extractMultiHatchSlots(String path) {
            if (path.contains("16x") || path.contains("hexadecatuple")) return 16;
            if (path.contains("9x") || path.contains("nonuple")) return 9;
            if (path.contains("4x") || path.contains("quad")) return 4;
            return 1;
        }

        private static CoreModelTypes.Voltage extractTierFromPath(String path) {
            for (CoreModelTypes.Voltage t : CoreModelTypes.Voltage.values()) {
                String name = t.name().toLowerCase(Locale.ROOT);
                if (path.startsWith(name + "_") || path.contains("_" + name + "_") || path.endsWith("_" + name)) return t;
            }
            return CoreModelTypes.Voltage.LV;
        }

        private static String formatHatchDescription(GTHatchStats stats) {
            Set<String> abilities = stats.abilities();
            if (abilities.contains("STEAM_IMPORT_ITEMS") || abilities.contains("STEAM_EXPORT_ITEMS")
                    || abilities.contains("STEAM_IMPORT_FLUIDS") || abilities.contains("STEAM_EXPORT_FLUIDS")) {
                return stats.hatchType().isFluid()
                        ? String.format(Locale.ROOT, "Steam Fluid Hatch (%,d mB)", stats.tankCapacityMB())
                        : String.format(Locale.ROOT, "Steam Item Bus (%d Slots)", stats.slotCapacity());
            }
            if (stats.isME()) return "ME Automation Hatch (" + stats.slotCapacity() + " Slots)";
            return stats.hatchType().isFluid()
                    ? String.format(Locale.ROOT, "%s Fluid Hatch (%dx, %,d mB)", stats.tier().getName(), stats.slotCapacity(), stats.tankCapacityMB())
                    : String.format(Locale.ROOT, "%s Item Bus (%d Slots)", stats.tier().getName(), stats.slotCapacity());
        }

        /** GTCEu's steam buses and hatches, every tier's buses and hatches, 4x/9x/16x hatches from EV/IV/LuV, and the ME parts. */
        private static void registerDefaultHatches(List<CoreCatalogAddon> collector) {
            steamPart(collector, "", true, true);
            steamPart(collector, "", true, false);
            steamPart(collector, "", false, true);
            for (boolean bus : new boolean[] {true, false}) {
                for (boolean input : new boolean[] {true, false}) {
                    for (String prefix : new String[] {"lp_", "hp_"}) steamPart(collector, prefix, bus, input);
                }
            }
            registerDefaultHatch(collector, "gtceu:steam_hatch", "Steam Input Hatch", "Steam Fluid Hatch (16,000 mB)", HatchType.FLUID_INPUT,
                    CoreModelTypes.Voltage.ULV, 1, 16000L, false, "STEAM_IMPORT_FLUIDS");

            CoreModelTypes.Voltage[] multiFrom = {null, CoreModelTypes.Voltage.EV, CoreModelTypes.Voltage.IV, CoreModelTypes.Voltage.LuV};
            int[] multiSlots = {1, 4, 9, 16};
            for (CoreModelTypes.Voltage tier : CoreModelTypes.Voltage.values()) {
                String id = "gtceu:" + tier.name().toLowerCase(Locale.ROOT);
                String name = tier.getName();
                int busSlots = getBusSlotCount(tier);
                long tankMB = calculateTankCapacityMB(tier);
                registerDefaultHatch(collector, id + "_input_bus", name + " Input Bus", name + " Input Bus (" + busSlots + " Slots)", HatchType.ITEM_INPUT, tier, busSlots, 0L, false, "IMPORT_ITEMS");
                registerDefaultHatch(collector, id + "_output_bus", name + " Output Bus", name + " Output Bus (" + busSlots + " Slots)", HatchType.ITEM_OUTPUT, tier, busSlots, 0L, false, "EXPORT_ITEMS");
                for (int i = 0; i < multiSlots.length; i++) {
                    if (multiFrom[i] != null && tier.ordinal() < multiFrom[i].ordinal()) continue;
                    int n = multiSlots[i];
                    String suffix = n == 1 ? "" : "_" + n + "x";
                    String sizeLabel = n == 1 ? "" : n + "x ";
                    long tank = tankMB * n;
                    registerDefaultHatch(collector, id + "_input_hatch" + suffix, name + " " + sizeLabel + "Input Hatch",
                            String.format(Locale.ROOT, "%s %sInput Hatch (%dx, %,d mB)", name, sizeLabel, n, tank), HatchType.FLUID_INPUT, tier, n, tank, false, "IMPORT_FLUIDS");
                    registerDefaultHatch(collector, id + "_output_hatch" + suffix, name + " " + sizeLabel + "Output Hatch",
                            String.format(Locale.ROOT, "%s %sOutput Hatch (%dx, %,d mB)", name, sizeLabel, n, tank), HatchType.FLUID_OUTPUT, tier, n, tank, false, "EXPORT_FLUIDS");
                }
            }

            registerDefaultHatch(collector, "gtceu:me_dual_input_hatch", "ME Dual Input Hatch", "ME Integrated Item & Fluid Input Hatch (16 Slots)",
                    HatchType.DUAL_INPUT, CoreModelTypes.Voltage.IV, 16, 10000000L, true, "IMPORT_ITEMS", "IMPORT_FLUIDS");
            registerDefaultHatch(collector, "gtceu:me_pattern_provider_hatch", "ME Pattern Provider Hatch", "AE2 Direct Pattern Automation Interface",
                    HatchType.ME_PATTERN_PROVIDER, CoreModelTypes.Voltage.IV, 36, 10000000L, true, "IMPORT_ITEMS", "IMPORT_FLUIDS");
        }

        /** A steam bus (4 slots) or hatch (8000 mB low pressure, else 16000 mB); prefix is "", "lp_" or "hp_". */
        private static void steamPart(List<CoreCatalogAddon> collector, String prefix, boolean bus, boolean input) {
            String dir = input ? "Input" : "Output";
            String label = (prefix.isEmpty() ? "" : prefix.substring(0, 2).toUpperCase(Locale.ROOT) + " ") + "Steam " + dir + (bus ? " Bus" : " Hatch");
            String id = "gtceu:" + prefix + "steam_" + dir.toLowerCase(Locale.ROOT) + (bus ? "_bus" : "_hatch");
            if (bus) {
                registerDefaultHatch(collector, id, label, "Steam Item Bus (4 Slots)", input ? HatchType.ITEM_INPUT : HatchType.ITEM_OUTPUT,
                        CoreModelTypes.Voltage.ULV, 4, 0L, false, input ? "STEAM_IMPORT_ITEMS" : "STEAM_EXPORT_ITEMS");
            } else {
                long tank = prefix.equals("lp_") ? 8000L : 16000L;
                registerDefaultHatch(collector, id, label, String.format(Locale.ROOT, "Steam Fluid Hatch (%,d mB)", tank), input ? HatchType.FLUID_INPUT : HatchType.FLUID_OUTPUT,
                        CoreModelTypes.Voltage.ULV, 1, tank, false, input ? "STEAM_IMPORT_FLUIDS" : "STEAM_EXPORT_FLUIDS");
            }
        }

        private static void registerDefaultHatch(List<CoreCatalogAddon> collector, String idStr, String name, String desc, HatchType hatchType,
                                                 CoreModelTypes.Voltage tier, int slotCapacity, long tankCapacityMB, boolean isME, String... abilities) {
            ResourceLocation id = ResourceLocation.tryParse(idStr);
            CompatGregtechAddons.Hatch hatch = new CompatGregtechAddons.Hatch(id.toString(), name, desc, id, hatchType, tier, slotCapacity, tankCapacityMB, isME);
            hatch.setAbilities(List.of(abilities));
            if (!CompatGregtechAddons.Crawler.containsAddonId(collector, hatch.getId())) collector.add(hatch);
        }

        private static ItemStack getItemStackForDef(ResourceLocation id) {
            Item item = ForgeRegistries.ITEMS != null ? ForgeRegistries.ITEMS.getValue(id) : null;
            return item != null ? new ItemStack(item) : ItemStack.EMPTY;
        }
    }
}
