package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelTypes.Toggle;
import com.gtceu.calcboard.CoreModelTypes.Side;
import com.gtceu.calcboard.CompatGregtechAddons.Hatch.HatchType;
import com.gtceu.calcboard.CoreUtil.Reflect;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;
import static com.gtceu.calcboard.CoreUtil.id;
import static com.gtceu.calcboard.CoreUtil.or;
import static com.gtceu.calcboard.CoreUtil.has;
public final class CompatGregtechHatches {
    private CompatGregtechHatches() {}
    interface ReflectiveLookup { Object get() throws ReflectiveOperationException; }

    /** Runs a reflective lookup; null when GTCEu or the member is missing. */
    static Object reflect(ReflectiveLookup lookup) {
        try { return lookup.get(); } catch (ReflectiveOperationException | LinkageError ignored) { return null; }
    }

    private static final Class<?> GT_REGISTRIES = Reflect.cls("com.gregtechceu.gtceu.api.registry.GTRegistries");
    /** GTCEu's GTRegistries.MACHINES. */
    static final Field MACHINES_FIELD = Reflect.field(GT_REGISTRIES, "MACHINES");
    private static final Class<?> HOLDER_CLS = Reflect.cls("com.gregtechceu.gtceu.api.machine.IMachineBlockEntity");
    private static volatile Object dummyHolder;
    /** GTCEu's machine registry; null without GTCEu. */
    static Object machines() { return Reflect.getStatic(GT_REGISTRIES, "MACHINES"); }

    /** A machine holder that answers zero/false/null, to build machines off-world and read their stats. */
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
        boolean foundAny = false;
        if (machines() instanceof Iterable<?> iterable) {
            for (Object machineDef : iterable) { if (machineDef != null && process.test(machineDef)) foundAny = true; }
        }
        return foundAny;
    }

    /** The definition's id; null when it has none. (The throws clause is only kept for callers that still catch it.) */
    static ResourceLocation machineId(Object machineDef) throws ReflectiveOperationException { return Reflect.call(machineDef, "getId") instanceof ResourceLocation id ? id : null; }

    /** "lv_input_hatch" becomes "Lv Input Hatch". */
    static String formatDisplayName(ResourceLocation id) {
        StringBuilder sb = new StringBuilder();
        for (String part : id.getPath().split("_")) { if (!part.isEmpty()) sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(" "); }
        return sb.toString().trim();
    }

    public static class EnergyHatches {
        private static final Map<ResourceLocation, EnergyHatchStats> STATS_CACHE = new ConcurrentHashMap<>();
        private static final EnergyHatchStats NULL_STATS = new EnergyHatchStats(null, 0, Toggle.OFF, Toggle.OFF, Toggle.OFF);
        private static final Map<ResourceLocation, EnergyHatchStats> KNOWN_HATCH_SPECS = buildKnownHatchSpecs();
        private static final Set<String> LASER_PART_NAMES = Set.of("LaserHatchPartMachine", "LaserTargetHatchPartMachine", "LaserSourceHatchPartMachine", "SubstationLaserTargetPartMachine");
        private static final Class<?> ENERGY_HATCH_PART_CLS = Reflect.cls("com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine");
        private static final Class<?> LASER_HATCH_PART_CLS = Reflect.cls("com.gregtechceu.gtceu.common.machine.multiblock.part.LaserHatchPartMachine");
        private static final Class<?> PART_ABILITY_CLS = Reflect.cls("com.gregtechceu.gtceu.api.machine.multiblock.PartAbility");
        private static final Object ABILITY_INPUT_ENERGY = Reflect.getStatic(PART_ABILITY_CLS, "INPUT_ENERGY");
        private static final Object ABILITY_SUBSTATION_INPUT_ENERGY = Reflect.getStatic(PART_ABILITY_CLS, "SUBSTATION_INPUT_ENERGY");
        private static final Object ABILITY_INPUT_LASER = Reflect.getStatic(PART_ABILITY_CLS, "INPUT_LASER");
        private static final Object ABILITY_OUTPUT_ENERGY = Reflect.getStatic(PART_ABILITY_CLS, "OUTPUT_ENERGY");
        private static final Object ABILITY_SUBSTATION_OUTPUT_ENERGY = Reflect.getStatic(PART_ABILITY_CLS, "SUBSTATION_OUTPUT_ENERGY");
        private static final Object ABILITY_OUTPUT_LASER = Reflect.getStatic(PART_ABILITY_CLS, "OUTPUT_LASER");

        /** Every GTCEu and Star Technology energy hatch id with its tier, amps and kind, for when GTCEu can't be asked. */
        private static Map<ResourceLocation, EnergyHatchStats> buildKnownHatchSpecs() {
            var map = new HashMap<String, EnergyHatchStats>();
            for (CoreModelTypes.Voltage tier : CoreModelTypes.Voltage.values()) {
                String t = "gtceu:" + tier.name().toLowerCase(Locale.ROOT);
                for (boolean out : new boolean[] {false, true}) {
                    String dir = out ? "output" : "input";
                    String laser = out ? "source" : "target";
                    map.put(t + "_energy_" + dir + "_hatch", new EnergyHatchStats(tier, 2, Toggle.OFF, Toggle.OFF, out ? Toggle.ON : Toggle.OFF));
                    for (int amp : new int[] {4, 16}) map.put(t + "_energy_" + dir + "_hatch_" + amp + "a", new EnergyHatchStats(tier, amp, Toggle.OFF, Toggle.OFF, out ? Toggle.ON : Toggle.OFF));
                    map.put(t + "_substation_" + dir + "_hatch_64a", new EnergyHatchStats(tier, 64, Toggle.OFF, Toggle.ON, out ? Toggle.ON : Toggle.OFF));
                    map.put(t + "_laser_" + laser + "_hatch", new EnergyHatchStats(tier, 256, Toggle.ON, Toggle.OFF, out ? Toggle.ON : Toggle.OFF));
                    for (int amp : new int[] {256, 1024, 4096}) {
                        EnergyHatchStats stats = new EnergyHatchStats(tier, amp, Toggle.ON, Toggle.OFF, out ? Toggle.ON : Toggle.OFF);
                        map.put(t + "_laser_" + laser + "_hatch_" + amp + "a", stats);
                        map.put(t + "_" + amp + "a_laser_" + laser + "_hatch", stats);
                    }
                }
                for (int amp : new int[] {64, 256, 1024, 4096, 16384}) {
                    EnergyHatchStats dream = new EnergyHatchStats(tier, amp, Toggle.OFF, Toggle.OFF, Toggle.OFF);
                    String prefix = "start_core:" + tier.name().toLowerCase(Locale.ROOT) + "_" + amp + "a_dream_link";
                    map.put(prefix + "_energy_hatch", dream);
                    map.put(prefix + "_hatch", dream);
                }
            }
            var byId = new HashMap<ResourceLocation, EnergyHatchStats>();
            map.forEach((id, stats) -> byId.put(id(id), stats));
            return Map.copyOf(byId);
        }

        public record EnergyHatchStats(CoreModelTypes.Voltage tier, int amperage, Toggle isLaser, Toggle isSubstation, Toggle isDynamo) {}
        private static CompatGregtechAddons.EnergyHatch hatchAddon(ResourceLocation id, String name, EnergyHatchStats stats) { return new CompatGregtechAddons.EnergyHatch(id.toString(), name, formatHatchDescription(stats), id, stats.tier(), stats.amperage(), stats.isLaser(), stats.isSubstation(), Toggle.OFF, stats.isDynamo()); }
        private static void addIfAbsent(List<CoreCatalogAddon> collector, CoreCatalogAddon addon) { if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon); }

        /** From GTCEu's machine registry and the item registry; the default set fills in when inputs or dynamos are missing. */
        public static void discoverGTCEuEnergyHatches(List<CoreCatalogAddon> collector) {
            boolean registrySuccess = scanMachineRegistry(def -> processMachineDefHatch(def, collector));
            registrySuccess |= scanHatchesFromItemRegistry(collector);
            boolean hasInput = collector.stream().anyMatch(a -> a instanceof CompatGregtechAddons.EnergyHatch eh && eh.isDynamo == Toggle.OFF);
            boolean hasDynamo = collector.stream().anyMatch(a -> a instanceof CompatGregtechAddons.EnergyHatch eh && eh.isDynamo == Toggle.ON);
            if (!registrySuccess || !hasInput || !hasDynamo) {
                registerDefaultHatches(collector, Toggle.OFF);
                registerDefaultHatches(collector, Toggle.ON);
            }
        }

        private static boolean processMachineDefHatch(Object machineDef, List<CoreCatalogAddon> collector) {
            if (!(Reflect.call(machineDef, "getId") instanceof ResourceLocation id)) return false;
            EnergyHatchStats stats = extractStatsFromMachineDef(machineDef, id);
            if (stats == null) return false;
            ItemStack stack = getItemStackForDef(machineDef, id);
            CompatGregtechAddons.EnergyHatch addon = hatchAddon(id, stack != null && !stack.isEmpty() ? stack.getHoverName().getString() : formatDisplayName(id), stats);
            if (stack != null) addon.setItemStackSample(stack);
            addon.discoverySource = "GTCEu Machine Registry [" + id + "]";
            addIfAbsent(collector, addon);
            return true;
        }

        private static boolean scanHatchesFromItemRegistry(List<CoreCatalogAddon> collector) {
            if (ForgeRegistries.ITEMS == null) return false;
            boolean foundAny = false;
            for (var entry : ForgeRegistries.ITEMS.getEntries()) {
                ResourceLocation id = entry.getKey().location();
                EnergyHatchStats stats = resolveStatsForItem(entry.getValue(), id);
                if (stats == null) continue;
                ItemStack stack = new ItemStack(entry.getValue());
                CompatGregtechAddons.EnergyHatch addon = hatchAddon(id, stack.getHoverName().getString(), stats);
                addon.setItemStackSample(stack);
                addon.discoverySource = "Item Registry [" + id + "]";
                if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) {
                    collector.add(addon);
                    foundAny = true;
                }
            }
            return foundAny;
        }

        private static EnergyHatchStats resolveStatsForItem(Item item, ResourceLocation id) {
            if (item instanceof BlockItem blockItem) {
                Block block = blockItem.getBlock();
                Object def = Reflect.call(block, "getDefinition");
                if (def == null) def = Reflect.call(block, "getMachineDefinition");
                EnergyHatchStats defStats = def != null ? extractStatsFromMachineDef(def, id) : null;
                if (defStats != null) {
                    STATS_CACHE.put(id, defStats);
                    return defStats;
                }
            }
            return getEnergyHatchStats(id, Toggle.ON);
        }

        private static String formatHatchDescription(EnergyHatchStats stats) {
            String kind = stats.isDynamo() == Toggle.ON ? (stats.isLaser() == Toggle.ON ? "Laser Source Output" : "Dynamo Output Hatch") : (stats.isLaser() == Toggle.ON ? "Laser Target Input" : "Energy Input Hatch");
            return String.format(Locale.ROOT, "%s (%s, %,dA)", kind, stats.tier().name, stats.amperage());
        }

        /** Puts in the tier's plain 2A energy input (or, on a generator, dynamo) hatch in place of the current ones. */
        public static boolean installDefaultEnergyHatch(CoreModelNode node, CoreModelTypes.Voltage targetTier) {
            if (node == null || targetTier == null || !node.isMultiblock()) return false;
            if (!EnergyCalculator.requiresEnergyHatch(node)) return false;
            node.getAddons().removeIf(a -> a.category == CoreCatalogAddon.Category.ENERGY_HATCH);
            boolean isDynamo = node.isGenerator();
            ResourceLocation hatchId = id("gtceu:" + targetTier.name().toLowerCase(Locale.ROOT) + (isDynamo ? "_energy_output_hatch" : "_energy_input_hatch"));
            if (hatchId == null) return false;
            EnergyHatchStats stats = getEnergyHatchStats(hatchId, Toggle.ON);
            int amp = stats != null ? stats.amperage() : 2;
            String name = targetTier.name + (isDynamo ? " Dynamo Hatch (" : " Energy Input Hatch (") + amp + "A)";
            CompatGregtechAddons.Lifecycle.onAddonInstalled(node, hatchAddon(hatchId, name, new EnergyHatchStats(targetTier, amp, Toggle.OFF, Toggle.OFF, isDynamo ? Toggle.ON : Toggle.OFF)));
            node.setTargetTier(targetTier);
            node.markOverclockDirty();
            return true;
        }

        /** GTCEu's energy, substation and laser hatches for every tier they exist at. */
        private static void registerDefaultHatches(List<CoreCatalogAddon> collector, Toggle isDynamo) {
            String dir = isDynamo == Toggle.ON ? "output" : "input";
            String labelBase = isDynamo == Toggle.ON ? "Dynamo Hatch" : "Energy Input Hatch";
            CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values();
            for (CoreModelTypes.Voltage tier : tiers) {
                ResourceLocation id = id("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_energy_" + dir + "_hatch");
                addIfAbsent(collector, hatchAddon(id, tier.name + " " + labelBase + " (2A)", new EnergyHatchStats(tier, 2, Toggle.OFF, Toggle.OFF, isDynamo)));
            }
            for (int amp : new int[] {4, 16}) {
                for (CoreModelTypes.Voltage tier : tiers) {
                    if (tier.ordinal() < CoreModelTypes.Voltage.EV.ordinal()) continue;
                    ResourceLocation id = id("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_energy_" + dir + "_hatch_" + amp + "a");
                    addIfAbsent(collector, hatchAddon(id, tier.name + " " + amp + "A " + labelBase, new EnergyHatchStats(tier, amp, Toggle.OFF, Toggle.OFF, isDynamo)));
                }
            }
            String subLabel = isDynamo == Toggle.ON ? "64A Substation Dynamo Hatch" : "64A Substation Input Hatch";
            for (CoreModelTypes.Voltage tier : tiers) {
                if (tier.ordinal() < CoreModelTypes.Voltage.IV.ordinal()) continue;
                ResourceLocation id = id("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_substation_" + dir + "_hatch_64a");
                addIfAbsent(collector, hatchAddon(id, tier.name + " " + subLabel, new EnergyHatchStats(tier, 64, Toggle.OFF, Toggle.ON, isDynamo)));
            }
            String kind = isDynamo == Toggle.ON ? "source" : "target";
            String label = isDynamo == Toggle.ON ? "Laser Source Hatch" : "Laser Target Hatch";
            for (CoreModelTypes.Voltage tier : tiers) {
                if (tier.ordinal() < CoreModelTypes.Voltage.IV.ordinal()) continue;
                String tierLower = tier.name().toLowerCase(Locale.ROOT);
                for (int amp : new int[] {256, 1024, 4096}) {
                    String name = String.format(Locale.ROOT, "%s %,dA %s", tier.name, amp, label);
                    EnergyHatchStats stats = new EnergyHatchStats(tier, amp, Toggle.ON, Toggle.OFF, isDynamo);
                    addIfAbsent(collector, hatchAddon(id("gtceu:" + tierLower + "_laser_" + kind + "_hatch_" + amp + "a"), name, stats));
                    addIfAbsent(collector, hatchAddon(id("gtceu:" + tierLower + "_" + amp + "a_laser_" + kind + "_hatch"), name, stats));
                }
            }
        }

        /** Asks GTCEu first, then the known list; the answer, even "not a hatch", is cached. */
        private static EnergyHatchStats getEnergyHatchStats(ResourceLocation id, Toggle allowDynamo) {
            if (id == null) return null;
            EnergyHatchStats stats = STATS_CACHE.get(id);
            if (stats == null) {
                stats = queryStatsFromGTRegistries(id);
                if (stats == null) stats = KNOWN_HATCH_SPECS.get(id);
                STATS_CACHE.put(id, or(stats, NULL_STATS));
            }
            if (stats == NULL_STATS) return null;
            return (allowDynamo == Toggle.OFF && stats.isDynamo() == Toggle.ON) ? null : stats;
        }

        private static EnergyHatchStats queryStatsFromGTRegistries(ResourceLocation id) {
            Object def = Reflect.call(machines(), "get", id);
            return def != null ? extractStatsFromMachineDef(def, id) : null;
        }

        /** Reads an energy hatch from its abilities and a throwaway machine, then the known list. Null if not one. */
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
            boolean isEnergyPartClass = (ENERGY_HATCH_PART_CLS != null && ENERGY_HATCH_PART_CLS.isInstance(machine)) || isLaserClass || "EnergyHatchPartMachine".equals(simpleName) || "SubstationLaserTarget".equals(simpleName);
            EnergyHatchStats knownSpec = id != null ? KNOWN_HATCH_SPECS.get(id) : null;
            if (!matchedAbility && !isEnergyPartClass && knownSpec == null) return null;
            boolean isDynamo = resolveIsDynamo(matchedAbility ? Toggle.ON : Toggle.OFF, outEnergy || outSub || outLaser ? Toggle.ON : Toggle.OFF, machine, simpleName, knownSpec);
            boolean isLaser = inLaser || outLaser || isLaserClass || (knownSpec != null && knownSpec.isLaser() == Toggle.ON);
            boolean isSubstation = inSub || outSub || "SubstationLaserTargetPartMachine".equals(simpleName) || "SubstationLaserTarget".equals(simpleName) || (knownSpec != null && knownSpec.isSubstation() == Toggle.ON);
            int tierInt = extractTierIndex(def);
            if (tierInt < 0 && machine != null) tierInt = extractTierIndex(machine);
            CoreModelTypes.Voltage tier = tierInt >= 0 && tierInt < CoreModelTypes.Voltage.values().length ? CoreModelTypes.Voltage.values()[tierInt] : knownSpec != null ? knownSpec.tier() : CoreModelTypes.Voltage.LV;
            return new EnergyHatchStats(tier, resolveAmperage(def, machine, knownSpec, isLaser ? Toggle.ON : Toggle.OFF, isSubstation ? Toggle.ON : Toggle.OFF), isLaser ? Toggle.ON : Toggle.OFF, isSubstation ? Toggle.ON : Toggle.OFF, isDynamo ? Toggle.ON : Toggle.OFF);
        }

        private static boolean resolveIsDynamo(Toggle matchedAbility, Toggle outAbility, Object machine, String simpleName, EnergyHatchStats knownSpec) {
            if (matchedAbility == Toggle.ON) return outAbility == Toggle.ON;
            if ("LaserSourceHatchPartMachine".equals(simpleName)) return true;
            Boolean ioOut = extractIoDirectionIsOut(machine);
            if (ioOut != null) return ioOut;
            if (machine != null && extractBoolean(machine, "isExport", "isOutput", "isDynamo")) return true;
            return knownSpec != null && knownSpec.isDynamo() == Toggle.ON;
        }

        /** The part's IO direction, from getIo() or its io field. */
        private static Boolean extractIoDirectionIsOut(Object machine) {
            if (Reflect.call(machine, "getIo") instanceof Enum<?> e) return "OUT".equals(e.name());
            if (Reflect.get(machine, "io") instanceof Enum<?> e) return "OUT".equals(e.name());
            return null;
        }

        private static int extractTierIndex(Object target) { return Reflect.call(target, "getTier") instanceof Number n ? n.intValue() : -1; }

        /** From the machine, its definition or the known list, else 256A laser / 64A substation / 2A. */
        private static int resolveAmperage(Object def, Object machine, EnergyHatchStats knownSpec, Toggle isLaser, Toggle isSubstation) {
            int amp = 0;
            if (machine != null) {
                amp = extractInt(machine, "getAmperage", "getMaxAmperage", "getAmps", "getInAmperage", "getOutAmperage");
                if (amp <= 0) amp = extractAmperageFromFields(machine);
            }
            if (amp <= 0) amp = extractInt(def, "getAmperage", "getMaxAmperage", "getAmps");
            if (amp <= 0 && knownSpec != null) amp = knownSpec.amperage();
            if (amp <= 0) amp = isLaser == Toggle.ON ? 256 : (isSubstation == Toggle.ON ? 64 : 2);
            return amp;
        }

        /** The amperage or maxAmperage field, else the amps of the energyContainer or buffer field. */
        private static int extractAmperageFromFields(Object machine) {
            for (String name : new String[] {"amperage", "maxAmperage"}) { if (Reflect.get(machine, name) instanceof Number n && n.intValue() > 0) return n.intValue(); }
            for (String name : new String[] {"energyContainer", "buffer"}) {
                int amp = extractInt(Reflect.get(machine, name), "getInputAmperage", "getOutputAmperage", "getAmperage");
                if (amp > 0) return amp;
            }
            return 0;
        }

        private static Block extractBlockFromMachineDef(Object def) {
            if (Reflect.call(def, "getBlock") instanceof Block b) return b;
            return Reflect.call(def, "get") instanceof Block b ? b : null;
        }

        private static boolean isAbilityApplicable(Object abilityObj, Block block) { return block != null && Boolean.TRUE.equals(Reflect.call(abilityObj, "isApplicable", block)); }

        private static Object instantiateDummyMachine(Object def) {
            Object holder = dummyHolder();
            if (holder == null) return null;
            Object machine = Reflect.call(def, "createMetaMachine", holder);
            return machine != null ? machine : Reflect.call(def, "createMachine", holder);
        }

        public static CoreCatalogAddon parseEnergyHatch(ItemStack stack, ResourceLocation id) {
            if (id == null) return null;
            boolean hasStack = stack != null && !stack.isEmpty();
            EnergyHatchStats stats = hasStack ? resolveStatsForItem(stack.getItem(), id) : getEnergyHatchStats(id, Toggle.ON);
            if (stats == null) return null;
            CompatGregtechAddons.EnergyHatch addon = hatchAddon(id, hasStack ? stack.getHoverName().getString() : formatDisplayName(id), stats);
            if (hasStack) addon.setItemStackSample(stack);
            return addon;
        }

        private static ItemStack getItemStackForDef(Object def, ResourceLocation id) {
            if (Reflect.call(def, "asItem") instanceof Item item && item != net.minecraft.world.item.Items.AIR) { return new ItemStack(item); }
            if (ForgeRegistries.ITEMS != null) {
                Item item = ForgeRegistries.ITEMS.getValue(id);
                if (item != null && item != net.minecraft.world.item.Items.AIR) return new ItemStack(item);
            }
            return null;
        }

        /** The first of the named no-argument methods that returns a positive number. */
        static int extractInt(Object target, String... methodNames) {
            for (String name : methodNames) { if (Reflect.call(target, name) instanceof Number n && n.intValue() > 0) return n.intValue(); }
            return 0;
        }

        /** The first of the named no-argument methods that returns a boolean. */
        static boolean extractBoolean(Object target, String... methodNames) {
            for (String name : methodNames) { if (Reflect.call(target, name) instanceof Boolean b) return b; }
            return false;
        }
    }

    /** Voltage tiers, overclock limits and energy capacity from a GTCEu machine's energy hatches. */
    public static final class EnergyCalculator {
        private EnergyCalculator() {}
        private static List<CompatGregtechAddons.EnergyHatch> energyHatches(CoreModelNode node) { return node.getAddons().stream().filter(CompatGregtechAddons.EnergyHatch.class::isInstance).map(CompatGregtechAddons.EnergyHatch.class::cast).toList(); }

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

        /** Two hatches of one tier run the machine a tier higher, as in GregTech; else the best hatch. */
        public static CoreModelTypes.Voltage getPrimaryEnergyHatchTier(CoreModelNode node) {
            if (node == null) return null;
            var hatches = energyHatches(node);
            if (hatches.isEmpty()) return null;
            if (hatches.size() == 2 && getMaxAllowedEnergyHatches(node) >= 2 && hatches.get(0).tier == hatches.get(1).tier) {
                CoreModelTypes.Voltage base = hatches.get(0).tier;
                return base.ordinal() < CoreModelTypes.Voltage.MAX.ordinal() ? CoreModelTypes.Voltage.getByIndex(base.ordinal() + 1) : base;
            }
            CoreModelTypes.Voltage maxSingleHatchTier = CoreModelTypes.Voltage.ULV;
            for (var h : hatches) { if (h.tier.ordinal() > maxSingleHatchTier.ordinal()) maxSingleHatchTier = h.tier; }
            return maxSingleHatchTier;
        }

        public static boolean requiresEnergyHatch(CoreModelNode node) {
            if (node == null || !node.isMultiblock() || node.isModule()) return false;
            if (node.isTurbine() || CompatGregtechTurbines.isTurbine(node) || node.isFusion() || CompatGregtechHardware.Fusion.isFusion(node)) return false;
            if (node.getEnergyType() != CoreModelTypes.Energy.ELECTRIC_EU) return false;
            if (CompatGregtechPower.Boilers.isBoilerRecipe(node) || CompatGregtechCombustion.isCombustionFamily(node)) return false;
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
                var hatches = energyHatches(node);
                if (!hatches.isEmpty()) {
                    CompatGregtechTurbines.setDynamoTier(node, hatches.get(0).tier);
                    CompatGregtechTurbines.setDynamoAmperage(node, hatches.stream().mapToInt(h -> h.amperage).sum());
                }
            }
        }

        /** A parallel hatch on a machine set above its recipe tier. */
        private static boolean isParallelOverclocked(CoreModelNode node) {
            boolean hasParallelHatch = node.getAddons().stream().anyMatch(a -> a instanceof CompatGregtechAddons.ParallelHatch || a.category == CoreCatalogAddon.Category.PARALLEL);
            return hasParallelHatch && node.getRecipeTier() != null && node.getTargetTier().ordinal() > node.getRecipeTier().ordinal();
        }

        /** Volts x amps over the hatches; without hatches, 16A at the machine tier for parallel machines. */
        public static long getMaxEUtCapacity(CoreModelNode node) {
            if (node == null) return Long.MAX_VALUE;
            var hatches = energyHatches(node);
            if (!hatches.isEmpty()) {
                long total = 0;
                for (var h : hatches) total += (long) h.tier.voltage * h.amperage;
                return total;
            }
            if (node.getTargetTier() != null && isParallelOverclocked(node)) return node.getTargetTier().voltage * 16L;
            return Long.MAX_VALUE;
        }

        public static long getOverclockVoltage(CoreModelNode node) {
            if (node == null) return Long.MAX_VALUE;
            var hatches = energyHatches(node);
            if (!hatches.isEmpty()) {
                long totalInputVoltage = 0;
                long inputAmperage = 0;
                for (var h : hatches) {
                    totalInputVoltage += (long) h.tier.voltage * h.amperage;
                    inputAmperage += h.amperage;
                }
                if (totalInputVoltage <= 1 || inputAmperage <= 1) return totalInputVoltage;
                return calculateEffectiveOverclockVoltage(totalInputVoltage, inputAmperage);
            }
            if (node.isMultiblock() && requiresEnergyHatch(node)) return Long.MAX_VALUE;
            if (node.isMultiblock() && node.getTargetTier() != null && isParallelOverclocked(node)) return node.getTargetTier().voltage;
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
            if (hasPrimeFactorGreaterThanTwo(amperage) || isPowerOfFour(amperage)) { amperage = 1; }
            else if (amperage % 4 == 0) {
                while (amperage > 4) amperage /= 4;
                voltage /= amperage;
            }
            else if (amperage == 2) { voltage /= amperage; }
            else { amperage = 1; }
            if (amperage == 1) {
                CoreModelTypes.Voltage floorTier = CoreModelTypes.Voltage.getMaxTierProvided(voltage);
                return floorTier != null ? floorTier.voltage : voltage;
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
                }
                else { i++; }
            }
            return false;
        }

        private static boolean isPowerOfFour(long l) { return l != 0 && (l & (l - 1)) == 0 && (l & 0x55555555L) != 0; }

        public static boolean hasEnergyHatch(CoreModelNode node) {
            if (node == null) return false;
            for (CoreCatalogAddon a : node.getAddons()) { if (a instanceof CompatGregtechAddons.EnergyHatch || a.category == CoreCatalogAddon.Category.ENERGY_HATCH) return true; }
            return false;
        }
    }

    public static class Hatches {
        private static final Map<ResourceLocation, GTHatchStats> STATS_CACHE = new ConcurrentHashMap<>();
        public record GTHatchStats(HatchType hatchType, CoreModelTypes.Voltage tier, int slotCapacity, long tankCapacityMB, Toggle isME, Set<String> abilities) {}

        /** Input/output buses and hatches from GTCEu's machine registry; the default set when none are found. */
        public static void discoverGTCEuHatches(List<CoreCatalogAddon> collector) {
            boolean registrySuccess = scanMachineRegistry(def -> processMachineDefHatch(def, collector));
            if (!registrySuccess || collector.stream().noneMatch(a -> a.category == CoreCatalogAddon.Category.HATCH_BUS)) { registerDefaultHatches(collector); }
        }

        private static boolean processMachineDefHatch(Object machineDef, List<CoreCatalogAddon> collector) {
            if (!(Reflect.call(machineDef, "getId") instanceof ResourceLocation id)) return false;
            GTHatchStats stats = extractStatsFromMachineDef(machineDef, id);
            if (stats == null) return false;
            ItemStack stack = getItemStackForDef(id);
            String name = !stack.isEmpty() ? stack.getHoverName().getString() : formatDisplayName(id);
            CompatGregtechAddons.Hatch addon = new CompatGregtechAddons.Hatch(id.toString(), name, formatHatchDescription(stats), id, stats.hatchType(), stats.tier(), stats.slotCapacity(), stats.tankCapacityMB(), stats.isME());
            addon.setAbilities(stats.abilities());
            addon.setItemStackSample(stack);
            addon.discoverySource = "GTCEu Machine Registry [" + id + "]";
            if (!CompatGregtechAddons.Crawler.containsAddonId(collector, addon.id)) collector.add(addon);
            return true;
        }

        /** Kind, tier, size and abilities of a bus or hatch, from its id; null for anything else. */
        public static GTHatchStats extractStatsFromMachineDef(Object machineDef, ResourceLocation id) {
            if (id == null) return null;
            GTHatchStats cached = STATS_CACHE.get(id);
            if (cached != null) return cached;
            String path = id.getPath().toLowerCase(Locale.ROOT);
            if (has(path, "energy", "substation", "laser_target", "laser_source", "maintenance")) { return null; }
            CoreModelTypes.Voltage tier = extractTierFromPath(path);
            boolean isME = has(path, "me_", "ae2", "pattern");
            boolean isSteam = path.contains("steam_") || path.startsWith("lp_steam_") || path.startsWith("hp_steam_");
            Set<String> abilities = new LinkedHashSet<>();
            if (machineDef != null) {
                for (Method m : machineDef.getClass().getMethods()) { if (m.getParameterCount() == 0 && m.getName().contains("Abilities")) extractAbilitiesFromObject(Reflect.call(machineDef, m.getName()), abilities); }
            }
            HatchTypeAndCapacity parsed = isSteam ? resolveSteamHatch(path, abilities) : resolveHatchTypeAndCapacity(path, tier, isME ? Toggle.ON : Toggle.OFF, abilities);
            if (parsed == null) return null;
            long baseTank = isSteam ? ((has(path, "hp_", "high_pressure")) ? 16000L : 8000L) : tankPerSlotMB(tier, parsed.hatchType == HatchType.FLUID_INPUT || parsed.hatchType == HatchType.FLUID_OUTPUT ? parsed.slotCapacity : 1);
            long tankCapacityMB = parsed.hatchType.isFluid == Toggle.ON ? baseTank * parsed.slotCapacity : 0L;
            GTHatchStats stats = new GTHatchStats(parsed.hatchType, tier, parsed.slotCapacity, tankCapacityMB, parsed.isME, Collections.unmodifiableSet(abilities));
            STATS_CACHE.put(id, stats);
            return stats;
        }

        private record HatchTypeAndCapacity(HatchType hatchType, int slotCapacity, Toggle isME) {}

        /** Fills in the default abilities when GTCEu gave none. */
        private static HatchTypeAndCapacity typed(Set<String> abilities, HatchType type, int slots, Toggle isME, String... defaultAbilities) {
            if (abilities.isEmpty()) abilities.addAll(List.of(defaultAbilities));
            return new HatchTypeAndCapacity(type, slots, isME);
        }

        private static HatchTypeAndCapacity resolveHatchTypeAndCapacity(String path, CoreModelTypes.Voltage tier, Toggle isME, Set<String> abilities) {
            if (path.contains("dual") && has(path, "hatch", "bus")) {
                int slots = path.contains("4x") ? 4 : path.contains("9x") ? 9 : path.contains("16x") ? 16 : 4;
                return has(path, "output", "export") ? typed(abilities, HatchType.DUAL_OUTPUT, slots, Toggle.OFF, "EXPORT_ITEMS", "EXPORT_FLUIDS") : typed(abilities, HatchType.DUAL_INPUT, slots, Toggle.OFF, "IMPORT_ITEMS", "IMPORT_FLUIDS");
            }
            if (path.contains("pattern")) return typed(abilities, HatchType.ME_PATTERN_PROVIDER, 16, Toggle.ON, "IMPORT_ITEMS", "IMPORT_FLUIDS");
            if (has(path, "input_bus", "import_bus")) return typed(abilities, HatchType.ITEM_INPUT, getBusSlotCount(tier), isME, "IMPORT_ITEMS");
            if (has(path, "output_bus", "export_bus")) return typed(abilities, HatchType.ITEM_OUTPUT, getBusSlotCount(tier), isME, "EXPORT_ITEMS");
            if (has(path, "input_hatch", "fluid_import")) return typed(abilities, HatchType.FLUID_INPUT, extractMultiHatchSlots(path), isME, "IMPORT_FLUIDS");
            if (has(path, "output_hatch", "fluid_export")) return typed(abilities, HatchType.FLUID_OUTPUT, extractMultiHatchSlots(path), isME, "EXPORT_FLUIDS");
            return null;
        }

        private static HatchTypeAndCapacity resolveSteamHatch(String path, Set<String> abilities) {
            if (has(path, "input_bus", "import_bus")) return typed(abilities, HatchType.ITEM_INPUT, 4, Toggle.OFF, "STEAM_IMPORT_ITEMS");
            if (has(path, "output_bus", "export_bus")) return typed(abilities, HatchType.ITEM_OUTPUT, 4, Toggle.OFF, "STEAM_EXPORT_ITEMS");
            if (has(path, "input_hatch", "fluid_import") || path.equals("steam_hatch")) { return typed(abilities, HatchType.FLUID_INPUT, 1, Toggle.OFF, "STEAM_IMPORT_FLUIDS"); }
            if (has(path, "output_hatch", "fluid_export")) return typed(abilities, HatchType.FLUID_OUTPUT, 1, Toggle.OFF, "STEAM_EXPORT_FLUIDS");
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
                Object nameRes = Reflect.call(obj, mName);
                if (nameRes != null) {
                    abilities.add(nameRes.toString().trim().toUpperCase(Locale.ROOT));
                    return;
                }
            }
            for (String token : obj.toString().toUpperCase(Locale.ROOT).split("[,\\s\\[\\]()]+")) {
                if (!token.isBlank() && has(token, "IMPORT", "EXPORT", "STEAM", "ENERGY", "MAINTENANCE", "PARALLEL")) { abilities.add(token); }
            }
        }

        /** GTCEu's ItemBusPartMachine.getInventorySize: (1 + tier, at most 9) squared: ULV 1, LV 4 ... UHV+ 100. */
        public static int getBusSlotCount(CoreModelTypes.Voltage tier) {
            if (tier == null) return 1;
            int side = 1 + Math.min(9, tier.ordinal());
            return side * side;
        }

        /** GTCEu's FluidHatchPartMachine.getTankCapacity: a 1x/4x/9x tank is 8000/2000/1000 mB, doubled per tier to UHV. */
        static long tankPerSlotMB(CoreModelTypes.Voltage tier, int tanks) { return (tanks >= 9 ? 1000L : tanks >= 4 ? 2000L : 8000L) << Math.min(9, tier.ordinal()); }

        private static int extractMultiHatchSlots(String path) {
            if (has(path, "16x", "hexadecatuple")) return 16;
            if (has(path, "9x", "nonuple")) return 9;
            if (has(path, "4x", "quad")) return 4;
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
            if (abilities.contains("STEAM_IMPORT_ITEMS") || abilities.contains("STEAM_EXPORT_ITEMS") || abilities.contains("STEAM_IMPORT_FLUIDS") || abilities.contains("STEAM_EXPORT_FLUIDS")) { return stats.hatchType().isFluid == Toggle.ON ? String.format(Locale.ROOT, "Steam Fluid Hatch (%,d mB)", stats.tankCapacityMB()) : String.format(Locale.ROOT, "Steam Item Bus (%d Slots)", stats.slotCapacity()); }
            if (stats.isME() == Toggle.ON) return "ME Automation Hatch (" + stats.slotCapacity() + " Slots)";
            return stats.hatchType().isFluid == Toggle.ON ? String.format(Locale.ROOT, "%s Fluid Hatch (%dx, %,d mB)", stats.tier().name, stats.slotCapacity(), stats.tankCapacityMB()) : String.format(Locale.ROOT, "%s Item Bus (%d Slots)", stats.tier().name, stats.slotCapacity());
        }

        /** Steam, per-tier, 4x/9x (from EV) and ME buses and hatches. */
        private static void registerDefaultHatches(List<CoreCatalogAddon> collector) {
            steamPart(collector, "", Toggle.ON, Side.INPUT);
            steamPart(collector, "", Toggle.ON, Side.OUTPUT);
            steamPart(collector, "", Toggle.OFF, Side.INPUT);
            for (boolean bus : new boolean[] {true, false}) {
                for (Side side : Side.values()) {
                    for (String prefix : new String[] {"lp_", "hp_"}) steamPart(collector, prefix, bus ? Toggle.ON : Toggle.OFF, side);
                }
            }
            registerDefaultHatch(collector, "gtceu:steam_hatch", "Steam Input Hatch", "Steam Fluid Hatch (16,000 mB)", HatchType.FLUID_INPUT, CoreModelTypes.Voltage.ULV, 1, 16000L, Toggle.OFF, "STEAM_IMPORT_FLUIDS");
            int[] multiSlots = {1, 4, 9};
            for (CoreModelTypes.Voltage tier : CoreModelTypes.Voltage.values()) {
                String id = "gtceu:" + tier.name().toLowerCase(Locale.ROOT);
                String name = tier.name;
                int busSlots = getBusSlotCount(tier);
                registerDefaultHatch(collector, id + "_input_bus", name + " Input Bus", name + " Input Bus (" + busSlots + " Slots)", HatchType.ITEM_INPUT, tier, busSlots, 0L, Toggle.OFF, "IMPORT_ITEMS");
                registerDefaultHatch(collector, id + "_output_bus", name + " Output Bus", name + " Output Bus (" + busSlots + " Slots)", HatchType.ITEM_OUTPUT, tier, busSlots, 0L, Toggle.OFF, "EXPORT_ITEMS");
                for (int n : multiSlots) {
                    if (n > 1 && tier.ordinal() < CoreModelTypes.Voltage.EV.ordinal()) continue;
                    String suffix = n == 1 ? "" : "_" + n + "x";
                    String sizeLabel = n == 1 ? "" : n + "x ";
                    long tank = tankPerSlotMB(tier, n) * n;
                    registerDefaultHatch(collector, id + "_input_hatch" + suffix, name + " " + sizeLabel + "Input Hatch", String.format(Locale.ROOT, "%s %sInput Hatch (%dx, %,d mB)", name, sizeLabel, n, tank), HatchType.FLUID_INPUT, tier, n, tank, Toggle.OFF, "IMPORT_FLUIDS");
                    registerDefaultHatch(collector, id + "_output_hatch" + suffix, name + " " + sizeLabel + "Output Hatch", String.format(Locale.ROOT, "%s %sOutput Hatch (%dx, %,d mB)", name, sizeLabel, n, tank), HatchType.FLUID_OUTPUT, tier, n, tank, Toggle.OFF, "EXPORT_FLUIDS");
                }
            }
            registerDefaultHatch(collector, "gtceu:me_dual_input_hatch", "ME Dual Input Hatch", "ME Integrated Item & Fluid Input Hatch (16 Slots)", HatchType.DUAL_INPUT, CoreModelTypes.Voltage.IV, 16, 10000000L, Toggle.ON, "IMPORT_ITEMS", "IMPORT_FLUIDS");
            registerDefaultHatch(collector, "gtceu:me_pattern_provider_hatch", "ME Pattern Provider Hatch", "AE2 Direct Pattern Automation Interface", HatchType.ME_PATTERN_PROVIDER, CoreModelTypes.Voltage.IV, 36, 10000000L, Toggle.ON, "IMPORT_ITEMS", "IMPORT_FLUIDS");
        }

        /** A steam bus (4 slots) or hatch (8000 mB low pressure, else 16000 mB); prefix is "", "lp_" or "hp_". */
        private static void steamPart(List<CoreCatalogAddon> collector, String prefix, Toggle bus, Side side) {
            String dir = side == Side.INPUT ? "Input" : "Output";
            String label = (prefix.isEmpty() ? "" : prefix.substring(0, 2).toUpperCase(Locale.ROOT) + " ") + "Steam " + dir + (bus == Toggle.ON ? " Bus" : " Hatch");
            String id = "gtceu:" + prefix + "steam_" + dir.toLowerCase(Locale.ROOT) + (bus == Toggle.ON ? "_bus" : "_hatch");
            if (bus == Toggle.ON) { registerDefaultHatch(collector, id, label, "Steam Item Bus (4 Slots)", side == Side.INPUT ? HatchType.ITEM_INPUT : HatchType.ITEM_OUTPUT, CoreModelTypes.Voltage.ULV, 4, 0L, Toggle.OFF, side == Side.INPUT ? "STEAM_IMPORT_ITEMS" : "STEAM_EXPORT_ITEMS"); }
            else {
                long tank = prefix.equals("lp_") ? 8000L : 16000L;
                registerDefaultHatch(collector, id, label, String.format(Locale.ROOT, "Steam Fluid Hatch (%,d mB)", tank), side == Side.INPUT ? HatchType.FLUID_INPUT : HatchType.FLUID_OUTPUT, CoreModelTypes.Voltage.ULV, 1, tank, Toggle.OFF, side == Side.INPUT ? "STEAM_IMPORT_FLUIDS" : "STEAM_EXPORT_FLUIDS");
            }
        }

        private static void registerDefaultHatch(List<CoreCatalogAddon> collector, String idStr, String name, String desc, HatchType hatchType, CoreModelTypes.Voltage tier, int slotCapacity, long tankCapacityMB, Toggle isME, String... abilities) {
            ResourceLocation id = id(idStr);
            CompatGregtechAddons.Hatch hatch = new CompatGregtechAddons.Hatch(id.toString(), name, desc, id, hatchType, tier, slotCapacity, tankCapacityMB, isME);
            hatch.setAbilities(List.of(abilities));
            if (!CompatGregtechAddons.Crawler.containsAddonId(collector, hatch.id)) collector.add(hatch);
        }

        private static ItemStack getItemStackForDef(ResourceLocation id) {
            Item item = ForgeRegistries.ITEMS != null ? ForgeRegistries.ITEMS.getValue(id) : null;
            return item != null ? new ItemStack(item) : ItemStack.EMPTY;
        }
    }
}
