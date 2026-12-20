package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelTypes.Build;
import com.gtceu.calcboard.CoreModelTypes.Toggle;
import com.gtceu.calcboard.CoreModelTypes.Side;
import java.util.*;
import java.util.function.BiFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraftforge.registries.ForgeRegistries;
import static com.gtceu.calcboard.CoreUtil.id;
import static com.gtceu.calcboard.CoreUtil.or;
import static com.gtceu.calcboard.CoreUtil.has;
public final class CompatGregtechAddons {
    private CompatGregtechAddons() {}

    /** Copies the fields every GTCEu addon copy() shares; the multipliers only for the addons that keep them. */
    private static <T extends CoreCatalogAddon> T copyCommon(CoreCatalogAddon from, T cp, Toggle multipliers) {
        cp.modId = from.getModId();
        if (multipliers == Toggle.ON) {
            cp.setDurationMultiplier(from.durationMultiplier);
            cp.setEutMultiplier(from.eutMultiplier);
            cp.setParallelMultiplier(from.parallelMultiplier);
        }
        cp.discoverySource = from.discoverySource;
        cp.setItemStackSample(from.getItemStackSample());
        return cp;
    }

    private static CoreModelTypes.Voltage readTier(CompoundTag tag, CoreModelTypes.Voltage fallback) {
        try { return CoreModelTypes.Voltage.valueOf(tag.getString("Tier")); } catch (Exception ignored) { return fallback; }
    }

    /** GTCEu heating coil. */
    public static class Coil extends CoreCatalogAddon {
        public Coil(String id, String name, String description, ResourceLocation itemIcon, CompatGregtechHardware.Coils.CoilStats stats) {
            this(id, name, description, itemIcon);
            if (stats != null) {
                coilTemperature = stats.temperature();
                pyrolyseSpeedPercent = stats.pyrolyseSpeedPercent();
                crackingEnergyPercent = stats.crackingEnergyPercent();
                chemicalSpeedPercent = stats.chemicalSpeedPercent();
                chemicalEnergyPercent = stats.chemicalEnergyPercent();
                smelterParallel = stats.smelterParallel();
            }
        }

        public Coil(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.COIL, description, itemIcon);
            modId = "gtceu";
        }

        @Override public CoreCatalogAddon copy() {
            Coil cp = copyCommon(this, new Coil(id, getName(), getDescription(), itemIcon), Toggle.ON);
            cp.coilTemperature = coilTemperature;
            cp.pyrolyseSpeedPercent = pyrolyseSpeedPercent;
            cp.crackingEnergyPercent = crackingEnergyPercent;
            cp.chemicalSpeedPercent = chemicalSpeedPercent;
            cp.chemicalEnergyPercent = chemicalEnergyPercent;
            cp.smelterParallel = smelterParallel;
            return cp;
        }
    }

    /** GTCEu energy input hatch, laser target hatch, substation hatch or dynamo hatch. */
    public static class EnergyHatch extends CoreCatalogAddon {
        public CoreModelTypes.Voltage tier = CoreModelTypes.Voltage.LV;
        public int amperage = 1;
        public Toggle isLaser = Toggle.OFF;
        public Toggle isSubstation = Toggle.OFF;
        public Toggle isDualLowerTier = Toggle.OFF;
        public Toggle isDynamo = Toggle.OFF;

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon, CoreModelTypes.Voltage tier, int amperage, Toggle isLaser, Toggle isSubstation, Toggle isDualLowerTier, Toggle isDynamo) {
            this(id, name, description, itemIcon);
            this.tier = or(tier, CoreModelTypes.Voltage.LV);
            this.amperage = Math.max(1, amperage);
            this.isLaser = isLaser;
            this.isSubstation = isSubstation;
            this.isDualLowerTier = isDualLowerTier;
            this.isDynamo = isDynamo;
        }

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon, CoreModelTypes.Voltage tier, int amperage, Toggle isLaser, Toggle isSubstation, Toggle isDualLowerTier) { this(id, name, description, itemIcon, tier, amperage, isLaser, isSubstation, isDualLowerTier, Toggle.OFF); }
        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon, CoreModelTypes.Voltage tier, int amperage) { this(id, name, description, itemIcon, tier, amperage, Toggle.OFF, Toggle.OFF, Toggle.OFF); }

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.ENERGY_HATCH, description, itemIcon);
            modId = "gtceu";
        }

        public void setTier(CoreModelTypes.Voltage tier) { this.tier = or(tier, CoreModelTypes.Voltage.LV); }
        @Override public CoreCatalogAddon copy() { return copyCommon(this, new EnergyHatch(id, getName(), getDescription(), itemIcon, tier, amperage, isLaser, isSubstation, isDualLowerTier, isDynamo), Toggle.OFF); }

        @Override public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putString("Tier", tier.name());
            tag.putInt("Amperage", amperage);
            tag.putBoolean("IsLaser", isLaser == Toggle.ON);
            tag.putBoolean("IsSubstation", isSubstation == Toggle.ON);
            tag.putBoolean("IsDualLowerTier", isDualLowerTier == Toggle.ON);
            tag.putBoolean("IsDynamo", isDynamo == Toggle.ON);
            return tag;
        }

        @Override public void deserializeAdditionalNBT(CompoundTag tag) {
            super.deserializeAdditionalNBT(tag);
            this.tier = readTier(tag, CoreModelTypes.Voltage.LV);
            if (tag.contains("Amperage")) this.amperage = tag.getInt("Amperage");
            this.isLaser = tag.getBoolean("IsLaser") ? Toggle.ON : Toggle.OFF;
            this.isSubstation = tag.getBoolean("IsSubstation") ? Toggle.ON : Toggle.OFF;
            this.isDualLowerTier = tag.getBoolean("IsDualLowerTier") ? Toggle.ON : Toggle.OFF;
            this.isDynamo = tag.getBoolean("IsDynamo") ? Toggle.ON : Toggle.OFF;
        }
    }

    /** GTCEu input/output hatches and buses, multi-fluid hatches, ME dual hatches and AE2 pattern providers. */
    public static class Hatch extends CoreCatalogAddon {
        public enum HatchType {
            ITEM_INPUT("item_input", Side.INPUT, Toggle.OFF), ITEM_OUTPUT("item_output", Side.OUTPUT, Toggle.OFF), FLUID_INPUT("fluid_input", Side.INPUT, Toggle.ON), FLUID_OUTPUT("fluid_output", Side.OUTPUT, Toggle.ON), DUAL_INPUT("dual_input", Side.INPUT, Toggle.ON), DUAL_OUTPUT("dual_output", Side.OUTPUT, Toggle.ON), ME_PATTERN_PROVIDER("me_pattern_provider", Side.INPUT, Toggle.ON), GENERIC_HATCH("generic_hatch", Side.OUTPUT, Toggle.OFF);
            public final String id;
            public final Side side;
            public final Toggle isFluid;

            HatchType(String id, Side side, Toggle isFluid) {
                this.id = id;
                this.side = side;
                this.isFluid = isFluid;
            }

            public static HatchType fromString(String str) {
                for (HatchType t : values()) { if (t.name().equalsIgnoreCase(str) || t.id.equalsIgnoreCase(str)) return t; }
                return GENERIC_HATCH;
            }
        }

        public HatchType hatchType = HatchType.GENERIC_HATCH;
        public CoreModelTypes.Voltage tier = CoreModelTypes.Voltage.LV;
        public int slotCapacity = 1;
        public long tankCapacityMB = 16000L;
        public Toggle isME = Toggle.OFF;
        private final Set<String> abilities = new LinkedHashSet<>();

        public Hatch(String id, String name, String description, ResourceLocation itemIcon, HatchType hatchType, CoreModelTypes.Voltage tier, int slotCapacity, long tankCapacityMB, Toggle isME) {
            this(id, name, description, itemIcon);
            this.hatchType = or(hatchType, HatchType.GENERIC_HATCH);
            this.tier = or(tier, CoreModelTypes.Voltage.LV);
            this.slotCapacity = Math.max(1, slotCapacity);
            this.tankCapacityMB = Math.max(0L, tankCapacityMB);
            this.isME = isME;
        }

        public Hatch(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, CoreCatalogAddon.Category.HATCH_BUS, description, itemIcon);
            modId = "gtceu";
        }

        public void setTier(CoreModelTypes.Voltage tier) { this.tier = or(tier, CoreModelTypes.Voltage.LV); }
        public Set<String> getAbilities() { return java.util.Collections.unmodifiableSet(abilities); }

        public void setAbilities(java.util.Collection<String> newAbilities) {
            abilities.clear();
            if (newAbilities != null) newAbilities.forEach(this::addAbility);
        }

        public void addAbility(String ability) { if (ability != null && !ability.isBlank()) abilities.add(ability.trim().toUpperCase(Locale.ROOT)); }

        @Override public CoreCatalogAddon copy() {
            Hatch cp = copyCommon(this, new Hatch(id, getName(), getDescription(), itemIcon, hatchType, tier, slotCapacity, tankCapacityMB, isME), Toggle.OFF);
            cp.setAbilities(abilities);
            return cp;
        }

        @Override public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putString("HatchType", hatchType.name());
            tag.putString("Tier", tier.name());
            tag.putInt("SlotCapacity", slotCapacity);
            tag.putLong("TankCapacityMB", tankCapacityMB);
            tag.putBoolean("IsME", isME == Toggle.ON);
            if (!abilities.isEmpty()) tag.putString("Abilities", String.join(";", abilities));
            return tag;
        }

        @Override public void deserializeAdditionalNBT(CompoundTag tag) {
            super.deserializeAdditionalNBT(tag);
            this.hatchType = HatchType.fromString(tag.getString("HatchType"));
            this.tier = readTier(tag, this.tier);
            this.slotCapacity = Math.max(1, tag.getInt("SlotCapacity"));
            if (tag.contains("TankCapacityMB")) this.tankCapacityMB = Math.max(0L, tag.getLong("TankCapacityMB"));
            this.isME = tag.getBoolean("IsME") ? Toggle.ON : Toggle.OFF;
            for (String a : tag.getString("Abilities").split(";")) { addAbility(a); }
            // Older boards saved GregTech's bus and hatch sizes from a wrong table.
            if (isME == Toggle.ON || !id.startsWith("gtceu:") || id.contains("steam")) return;
            if (hatchType == HatchType.ITEM_INPUT || hatchType == HatchType.ITEM_OUTPUT) { slotCapacity = CompatGregtechHatches.Hatches.getBusSlotCount(tier); }
            else if (hatchType == HatchType.FLUID_INPUT || hatchType == HatchType.FLUID_OUTPUT) { tankCapacityMB = CompatGregtechHatches.Hatches.tankPerSlotMB(tier, slotCapacity) * slotCapacity; }
        }
    }

    /** GTCEu parallel control hatch. */
    public static class ParallelHatch extends CoreCatalogAddon {
        public Toggle isAbsolute = Toggle.OFF;

        public ParallelHatch(String id, String name, String description, ResourceLocation itemIcon, int parallel, Toggle isAbsolute) {
            this(id, name, description, itemIcon);
            this.isAbsolute = isAbsolute;
            setParallelMultiplier(parallel);
            powerConstant = isAbsolute;
        }

        public ParallelHatch(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.PARALLEL, description, itemIcon);
            modId = "gtceu";
        }

        @Override public CoreCatalogAddon copy() { return copyCommon(this, new ParallelHatch(id, getName(), getDescription(), itemIcon, parallelMultiplier, isAbsolute), Toggle.ON); }

        @Override public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putBoolean("isAbsolute", isAbsolute == Toggle.ON);
            return tag;
        }

        @Override public void deserializeAdditionalNBT(CompoundTag tag) {
            super.deserializeAdditionalNBT(tag);
            if (tag.contains("isAbsolute")) {
                isAbsolute = tag.getBoolean("isAbsolute") ? Toggle.ON : Toggle.OFF;
                powerConstant = isAbsolute;
            }
        }
    }

    /** GTCEu and Star Technology fusion reflector. The tier lives in the base class. */
    public static class Reflector extends CoreCatalogAddon {
        public Reflector(String id, String name, String description, ResourceLocation itemIcon, int reflectorTier) {
            this(id, name, description, itemIcon);
            this.reflectorTier = reflectorTier;
        }

        public Reflector(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.REFLECTOR, description, itemIcon);
            modId = "gtceu";
            reflectorTier = 1;
        }

        @Override public CoreCatalogAddon copy() { return copyCommon(this, new Reflector(id, getName(), getDescription(), itemIcon, reflectorTier), Toggle.ON); }

        /** Always written, even 0, unlike the base class. */
        @Override public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putInt("reflectorTier", reflectorTier);
            return tag;
        }
    }

    /** GTCEu turbine rotor. Efficiency, power and max EU/t live in the base class. */
    public static class Rotor extends CoreCatalogAddon {
        public Rotor(String id, String name, String description, ResourceLocation itemIcon, int efficiency, int power, double maxEUt) {
            this(id, name, description, itemIcon);
            rotorEfficiency = efficiency;
            rotorPower = power;
            rotorMaxEUt = maxEUt;
            setDurationMultiplier(efficiency / 100.0);
        }

        public Rotor(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.ROTOR, description, itemIcon);
            modId = "gtceu";
        }

        @Override public CoreCatalogAddon copy() { return copyCommon(this, new Rotor(id, getName(), getDescription(), itemIcon, rotorEfficiency, rotorPower, rotorMaxEUt), Toggle.ON); }

        /** Always written, even 0, unlike the base class. */
        @Override public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putInt("rotorEfficiency", rotorEfficiency);
            tag.putInt("rotorPower", rotorPower);
            tag.putDouble("rotorMaxEUt", rotorMaxEUt);
            return tag;
        }

        /** Builds the GTCEu rotor item with its GT.PartStats material tag when the sample has none. */
        @Override public ItemStack getItemStackSample() {
            ItemStack sample = super.getItemStackSample();
            if (sample != null && !sample.isEmpty() && sample.hasTag() && sample.getTag().contains("GT.PartStats")) return sample;
            String matName = id;
            if (matName != null && matName.startsWith("gtceu:rotor_")) matName = matName.substring("gtceu:rotor_".length());
            if (matName != null && !matName.isEmpty()) {
                Item rotorItem = ForgeRegistries.ITEMS.getValue(id("gtceu:turbine_rotor"));
                if (rotorItem != null) {
                    ItemStack stack = new ItemStack(rotorItem);
                    CompoundTag tag = stack.getOrCreateTag();
                    CompoundTag partStats = new CompoundTag();
                    partStats.putString("Material", matName.contains(":") ? matName : "gtceu:" + matName);
                    tag.put("GT.PartStats", partStats);
                    stack.setTag(tag);
                    setItemStackSample(stack);
                    return stack;
                }
            }
            return sample;
        }
    }

    /** Finds GTCEu coils, rotors, parallel hatches, energy hatches, maintenance hatches, reflectors and multiblock traits. */
    public static class Crawler {
        private static final List<BiFunction<ItemStack, ResourceLocation, CoreCatalogAddon>> RECIPE_OUTPUT_PARSERS = List.of(CompatGregtechTurbines.Rotors::parseTurbineRotor, CompatGregtechHardware.Coils::parseCoilBlock, CompatGregtechHardware.Parallel::parseParallelHatch, CompatGregtechHatches.EnergyHatches::parseEnergyHatch, CompatGregtechHardware.Reflectors::parseReflectorItem);
        private static final List<BiFunction<ItemStack, ResourceLocation, CoreCatalogAddon>> REGISTRY_PARSERS = List.of(CompatGregtechHardware.Coils::parseCoilBlock, CompatGregtechHardware.Parallel::parseParallelHatch, CompatGregtechHatches.EnergyHatches::parseEnergyHatch, CompatGregtechTurbines.Rotors::parseTurbineRotor, CompatGregtechHardware.Reflectors::parseReflectorItem);

        private static boolean addNew(List<CoreCatalogAddon> collector, Set<String> seenIds, CoreCatalogAddon addon) {
            if (addon == null || !seenIds.add(addon.id)) return false;
            collector.add(addon);
            return true;
        }

        private static void addKnownIds(List<CoreCatalogAddon> collector, Set<String> seenIds) {
            for (CoreCatalogAddon a : collector) { if (a != null && a.id != null) seenIds.add(a.id); }
        }

        public static void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
            Set<String> seenIds = new HashSet<>();
            addKnownIds(collector, seenIds);
            addBuiltinTraits(collector, seenIds);
            try {
                CompatGregtechTurbines.Rotors.discoverGTCEuRotors(collector);
                CompatGregtechHardware.Coils.discoverGTCEuCoils(collector);
                CompatGregtechHardware.Reflectors.discoverGTCEuReflectors(collector);
                CompatGregtechHatches.EnergyHatches.discoverGTCEuEnergyHatches(collector);
                CompatGregtechHatches.Hatches.discoverGTCEuHatches(collector);
                CompatGregtechHardware.Parallel.discoverGTCEuParallelHatches(collector);
                addKnownIds(collector, seenIds);
            } catch (Throwable ignored) {}
            var nbtItemSamples = new HashMap<Item, ItemStack>();
            Set<Item> activeRecipeItems = new HashSet<>();
            if (recipeOutputStacks != null) {
                for (ItemStack s : recipeOutputStacks) {
                    if (s == null || s.isEmpty()) continue;
                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.getItem());
                    if (id == null) continue;
                    for (var parser : RECIPE_OUTPUT_PARSERS) addNew(collector, seenIds, parser.apply(s, id));
                }
                for (ItemStack s : recipeOutputStacks) {
                    if (s == null || s.isEmpty()) continue;
                    activeRecipeItems.add(s.getItem());
                    if (s.hasTag()) nbtItemSamples.put(s.getItem(), s);
                }
            }
            if (ForgeRegistries.ITEMS == null) return;
            for (Item item : ForgeRegistries.ITEMS) {
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                if (id == null || (!id.getNamespace().equals("gtceu") && !id.getNamespace().equals("kubejs"))) continue;
                String path = id.getPath();
                if (!has(path, "coil", "parallel", "hatch", "rotor", "reflector", "maintenance", "laser", "bus")) { continue; }
                if (CoreCatalog.Crawler.isItemDisabledOrHidden(item, activeRecipeItems)) continue;
                ItemStack stack = nbtItemSamples.getOrDefault(item, new ItemStack(item));
                boolean added = false;
                for (var parser : REGISTRY_PARSERS) {
                    if (addNew(collector, seenIds, parser.apply(stack, id))) {
                        added = true;
                        break;
                    }
                }
                if (!added && isMaintenanceHatchItem(item, id)) { for (CoreCatalogAddon addon : parseMaintenanceHatches(stack, id)) addNew(collector, seenIds, addon); }
            }
        }

        public static boolean containsAddonId(List<CoreCatalogAddon> list, String id) {
            for (CoreCatalogAddon a : list) { if (a != null && a.id != null && a.id.equals(id)) return true; }
            return false;
        }

        private static void addTrait(List<CoreCatalogAddon> list, Set<String> seenIds, String path, CoreCatalogAddon.Category category, ResourceLocation icon, int parallel, double duration, double eut, Toggle powerConstant, String source) {
            String key = "gui.gtcalcboard.addon." + path;
            CoreCatalogAddon addon = new CoreCatalogAddon("gtceu:" + path, key, category, key + ".desc", icon);
            addon.setParallelMultiplier(parallel);
            addon.setDurationMultiplier(duration);
            addon.setEutMultiplier(eut);
            addon.powerConstant = powerConstant;
            addon.discoverySource = source;
            addNew(list, seenIds, addon);
        }

        /** Multiblock traits and maintenance/muffler hatches that are always offered, with their GregTech multipliers. */
        public static void addBuiltinTraits(List<CoreCatalogAddon> list, Set<String> seenIds) {
            CoreCatalogAddon.Category trait = CoreCatalogAddon.Category.MULTIBLOCK_TRAIT;
            CoreCatalogAddon.Category maint = CoreCatalogAddon.Category.MAINTENANCE;
            String startSpec = "GTCEu / StarT Multiblock Trait Specification";
            addTrait(list, seenIds, "throughput_boosting", trait, null, 4, 1.6, 0.95, Toggle.ON, startSpec + " (Throughput Boosting)");
            addTrait(list, seenIds, "batch_processing", trait, null, 1, 1.0, 1.0, Toggle.OFF, "GTCEu Multiblock Trait Specification");
            addTrait(list, seenIds, "bulk_processing_4_3", trait, null, 4, 3.25, 1.0, Toggle.ON, startSpec + " (Bulk 4:3.25)");
            addTrait(list, seenIds, "bulk_processing_8_6", trait, null, 8, 6.5, 1.0, Toggle.ON, startSpec + " (Bulk 8:6.5)");
            addTrait(list, seenIds, "bulk_processing", trait, null, 16, 13.0, 1.0, Toggle.ON, startSpec);
            addTrait(list, seenIds, "bulk_processing_32_26", trait, null, 32, 26.0, 1.0, Toggle.ON, startSpec + " (Bulk 32:26)");
            addTrait(list, seenIds, "bulk_processing_64_52", trait, null, 64, 52.0, 1.0, Toggle.ON, startSpec + " (Bulk 64:52)");
            addTrait(list, seenIds, "overpressure_autoclave", trait, id("gtceu:autoclave"), 8, 1.5, 1.25, Toggle.OFF, "GTCEu Multiblock Trait Specification [gtceu:autoclave]");
            addTrait(list, seenIds, "oxygen_boost", trait, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE, 2, 1.0, 1.5, Toggle.OFF, "GTCEu Large Combustion Engine Oxygen Boost Specification");
            addTrait(list, seenIds, "liquid_oxygen_boost", trait, CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE, 2, 1.0, 2.0, Toggle.OFF, "GTCEu Extreme Combustion Engine Liquid Oxygen Boost Specification");
            addTrait(list, seenIds, "maintenance_hatch", maint, id("gtceu:maintenance_hatch"), 1, 1.0, 1.0, Toggle.OFF, "GTCEu Maintenance Hatch Specification");
            addTrait(list, seenIds, "auto_maintenance_hatch", maint, id("gtceu:auto_maintenance_hatch"), 1, 1.0, 1.0, Toggle.OFF, "GTCEu Auto Maintenance Hatch Specification");
            addTrait(list, seenIds, "cleaning_maintenance_hatch", maint, id("gtceu:cleaning_maintenance_hatch"), 1, 1.0, 1.0, Toggle.OFF, "GTCEu Cleaning Maintenance Hatch Specification");
            ResourceLocation configurable = id("gtceu:configurable_maintenance_hatch");
            addTrait(list, seenIds, "configurable_maintenance_hatch_fast", maint, configurable, 1, 0.9, 1.0, Toggle.OFF, "GTCEu Configurable Maintenance Hatch (Fast Mode)");
            addTrait(list, seenIds, "configurable_maintenance_hatch_eco", maint, configurable, 1, 1.1, 1.0, Toggle.OFF, "GTCEu Configurable Maintenance Hatch (Eco Mode)");
            // Muffler hatches LV and up. Checked against the list only, so they are not marked as seen.
            for (CoreModelTypes.Voltage tier : CoreModelTypes.Voltage.values()) {
                if (tier.ordinal() < CoreModelTypes.Voltage.LV.ordinal()) continue;
                ResourceLocation mId = id("gtceu:" + tier.name.toLowerCase(Locale.ROOT) + "_muffler_hatch");
                CoreCatalogAddon muffler = new CoreCatalogAddon(mId.toString(), tier.name + " Muffler Hatch", maint, "gui.gtcalcboard.addon.muffler_hatch_desc", mId);
                muffler.discoverySource = "GTCEu Muffler Hatch Specification [" + tier.name + "]";
                if (!containsAddonId(list, muffler.id)) list.add(muffler);
            }
            CompatStarTech.Crawler.addBuiltinStarTTraits(list, null);
        }

        private static Class<?> machineClassOf(Item item) {
            if (!(item instanceof BlockItem bi)) return null;
            Object def = CompatGregtechReflection.getBlockMachineDefinition(bi.getBlock());
            return def != null ? CompatGregtechReflection.getMachineClass(def) : null;
        }

        public static boolean isMufflerHatchItem(Item item, ResourceLocation id) {
            if (CompatGregtechReflection.isMufflerMachineClass(machineClassOf(item))) return true;
            var stats = CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, id);
            return stats != null && stats.abilities() != null && stats.abilities().contains("MUFFLER");
        }

        private static boolean isMaintenanceHatchItem(Item item, ResourceLocation id) { return isMufflerHatchItem(item, id) || CompatGregtechReflection.isMaintenanceMachineClass(machineClassOf(item)); }

        private static CoreCatalogAddon maintenanceAddon(String id, String name, String desc, ResourceLocation icon, double duration, ItemStack stack, String source) {
            CoreCatalogAddon addon = new CoreCatalogAddon(id, name, CoreCatalogAddon.Category.MAINTENANCE, desc, icon);
            addon.setDurationMultiplier(duration);
            addon.setItemStackSample(stack);
            addon.discoverySource = source;
            return addon;
        }

        /** A configurable maintenance hatch becomes a fast (0.9x time) and an eco (1.1x time) card. */
        private static List<CoreCatalogAddon> parseMaintenanceHatches(ItemStack stack, ResourceLocation id) {
            if (CompatGregtechReflection.isConfigurableMaintenanceMachineClass(machineClassOf(stack.getItem()))) {
                String fast = "gui.gtcalcboard.addon.configurable_maintenance_hatch_fast";
                String eco = "gui.gtcalcboard.addon.configurable_maintenance_hatch_eco";
                return List.of(maintenanceAddon(id + "_fast", Component.translatable(fast).getString(), Component.translatable(fast + ".desc").getString(), id, 0.9, stack, "GTCEu Configurable Maintenance Hatch Definition (Fast Mode) [" + id + "]"), maintenanceAddon(id + "_eco", Component.translatable(eco).getString(), Component.translatable(eco + ".desc").getString(), id, 1.1, stack, "GTCEu Configurable Maintenance Hatch Definition (Eco Mode) [" + id + "]"));
            }
            boolean muffler = isMufflerHatchItem(stack.getItem(), id);
            String name = stack.getHoverName().getString();
            String desc = Component.translatable(muffler ? "gui.gtcalcboard.addon.muffler_hatch_desc" : "gui.gtcalcboard.addon.maintenance_hatch_desc").getString();
            return List.of(maintenanceAddon(id.toString(), name.isEmpty() ? id.toString() : name, desc, id, 1.0, stack, (muffler ? "GTCEu Muffler Hatch Definition [" : "GTCEu Maintenance Hatch Definition [") + id + "]"));
        }
    }

    /** GTCEu machine addon compatibility, categories and install hooks. */
    public static final class Compatibility {
        private Compatibility() {}
        public static final ResourceLocation DISTILLATION_TOWER_ID = id("gtceu:distillation_tower");
        /** The multiblock id: machine icon, else the multiblock workstation. */
        private static ResourceLocation mbId(CoreModelNode node) { return node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation(); }

        public static boolean isBulkProcessingAddon(CoreCatalogAddon addon) {
            if (addon == null || addon.id == null) return false;
            return addon.id.equals("gtceu:bulk_processing") || addon.id.startsWith("gtceu:bulk_processing_");
        }

        public static boolean isDistillationTower(ResourceLocation id) { return DISTILLATION_TOWER_ID.equals(id); }
        public static boolean isDistillationTower(CoreModelNode node) { return node != null && (isDistillationTower(node.getMachineIcon()) || isDistillationTower(node.getMultiblockWorkstation()) || isDistillationTower(node.getRecipeCategoryId())); }

        public static boolean supportsAddons(CoreModelNode node) {
            if (node == null || node.getEnergyType() == CoreModelTypes.Energy.NONE) return false;
            if (CompatGregtechCombustion.isCombustionFamily(node) || CompatGregtechPower.Boilers.isBoilerRecipe(node) || node.isTurbine()) return node.isMultiblock();
            return node.isMultiblock() || node.hasMultiblockOption() || node.canUseCoils() || node.isFusion() || node.getRequiredReflectorTier() > 0;
        }

        private static List<CoreCatalogAddon.Category> mutable(CoreCatalogAddon.Category... cats) { return new ArrayList<>(List.of(cats)); }

        public static List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
            if (node == null) return List.of();
            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                if (!node.isMultiblock()) return List.of(CoreCatalogAddon.Category.CUSTOM);
                return mutable(CompatGregtechCombustion.isModularCombustionFrame(node) ? CoreCatalogAddon.Category.MCF_MODULE : CoreCatalogAddon.Category.MULTIBLOCK_TRAIT, CoreCatalogAddon.Category.MAINTENANCE, CoreCatalogAddon.Category.HATCH_BUS, CoreCatalogAddon.Category.CUSTOM);
            }
            if (CompatGregtechPower.Boilers.isBoilerRecipe(node)) { return node.isMultiblock() ? mutable(CoreCatalogAddon.Category.MAINTENANCE, CoreCatalogAddon.Category.HATCH_BUS, CoreCatalogAddon.Category.CUSTOM) : List.of(); }
            boolean isFusion = CompatGregtechHardware.Fusion.isFusion(node);
            if (node.isTurbine()) {
                if (!node.isMultiblock()) return List.of();
                var cats = mutable(CoreCatalogAddon.Category.ROTOR, CoreCatalogAddon.Category.MAINTENANCE);
                if (CompatGregtechTurbines.Plasma.isPlasmaTurbine(node)) cats.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
                cats.add(CoreCatalogAddon.Category.CUSTOM);
                return cats;
            }
            if (isFusion) { return mutable(CoreCatalogAddon.Category.REFLECTOR, CoreCatalogAddon.Category.ENERGY_HATCH, CoreCatalogAddon.Category.PARALLEL, CoreCatalogAddon.Category.MAINTENANCE, CoreCatalogAddon.Category.CUSTOM); }
            if (node.getRecipeCategoryId() != null) {
                CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.INSTANCE.getCapability(node.getRecipeCategoryId());
                if (cap != null && cap != CoreCatalogCapabilities.Capability.DEFAULT) return cap.getActiveCategoriesForNode(node);
            }
            if (node.isMultiblock() || node.hasMultiblockOption()) return resolveMultiblockApplicableCategories(node);
            var cats = new ArrayList<CoreCatalogAddon.Category>();
            if (node.hasThreading()) cats.add(CoreCatalogAddon.Category.THREADING);
            cats.add(CoreCatalogAddon.Category.CUSTOM);
            return cats;
        }

        private static List<CoreCatalogAddon.Category> resolveMultiblockApplicableCategories(CoreModelNode node) {
            if (CoreCatalogMultiblocks.isSteamMultiblock(node)) return List.of(CoreCatalogAddon.Category.HATCH_BUS, CoreCatalogAddon.Category.CUSTOM);
            ResourceLocation mbId = mbId(node);
            var def = mbId != null ? CoreCatalogParts.Structures.getStructure(mbId) : null;
            var cats = new ArrayList<CoreCatalogAddon.Category>();
            if (supportsMultiblockEnergyOrDynamoHatch(node, def)) cats.add(CoreCatalogAddon.Category.ENERGY_HATCH);
            if (def == null || !def.allowedAbilities().isEmpty() || def.inputBusSlotCount() > 0 || def.outputBusSlotCount() > 0 || def.inputHatchSlotCount() > 0 || def.outputHatchSlotCount() > 0 || !node.inputs.isEmpty() || !node.outputs.isEmpty() || node.isMultiblock()) { cats.add(CoreCatalogAddon.Category.HATCH_BUS); }
            if (!node.isGenerator() && !CompatStarTech.HellForge.isHellForge(node) && (CoreCatalogMultiblocks.isCoilMultiblock(mbId) || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(mbId).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC || node.getRecipeTemperature() > 0)) { cats.add(CoreCatalogAddon.Category.COIL); }
            if (supportsParallelHatch(node, mbId, def)) cats.add(CoreCatalogAddon.Category.PARALLEL);
            if (def == null || def.supportsAbility("MAINTENANCE") || def.maintenanceSlotCount() > 0 || node.getEnergyType() != CoreModelTypes.Energy.NONE) { cats.add(CoreCatalogAddon.Category.MAINTENANCE); }
            if (node.hasThreading()) cats.add(CoreCatalogAddon.Category.THREADING);
            cats.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
            cats.add(CoreCatalogAddon.Category.CUSTOM);
            return cats;
        }

        private static boolean supportsParallelHatch(CoreModelNode node, ResourceLocation mbId, CoreCatalogParts.StructureDef def) {
            if (mbId == null) return CoreCatalogMultiblocks.supportsParallelHatch(null, node.getAvailableWorkstations());
            return CoreCatalogMultiblocks.supportsParallelHatch(mbId) || (def != null && def.supportsAbility("PARALLEL_HATCH"));
        }

        public static boolean isAddonCompatible(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return false;
            CoreCatalogAddon.Category cat = addon.category;
            if (cat.equals(CoreCatalogAddon.Category.CUSTOM)) return true;
            if (CoreCatalogMultiblocks.isSteamMultiblock(node)) return cat == CoreCatalogAddon.Category.HATCH_BUS && isHatchBusCompatible(node, addon);
            if (CompatGregtechPower.Boilers.isBoilerRecipe(node)) { return node.isMultiblock() && (cat == CoreCatalogAddon.Category.MAINTENANCE || cat == CoreCatalogAddon.Category.HATCH_BUS); }
            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                if (!node.isMultiblock()) return false;
                if (cat == CoreCatalogAddon.Category.MAINTENANCE || cat == CoreCatalogAddon.Category.HATCH_BUS) return true;
                return cat == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT && CompatGregtechCombustion.Addon.isCombustionBoostCompatible(node, addon);
            }
            if (node.isTurbine()) {
                if (!node.isMultiblock()) return false;
                if (cat == CoreCatalogAddon.Category.ROTOR || cat == CoreCatalogAddon.Category.MAINTENANCE || cat == CoreCatalogAddon.Category.HATCH_BUS) return true;
                return cat == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT && CompatStarTech.Turbines.isStarTTrait(addon) && CompatStarTech.Turbines.isCompatibleStarTTrait(node, addon);
            }
            boolean isGen = node.isGenerator();
            boolean isFusion = CompatGregtechHardware.Fusion.isFusion(node);
            // A turbine returned above, so a rotor never fits here.
            if (cat == CoreCatalogAddon.Category.ROTOR) return false;
            if (cat == CoreCatalogAddon.Category.REFLECTOR) return isFusion;
            if (cat == CoreCatalogAddon.Category.COIL) {
                if (isGen || !node.canUseCoils() || !node.isMultiblock()) return false;
                ResourceLocation mbId = mbId(node);
                var def = mbId != null ? CoreCatalogParts.Structures.getStructure(mbId) : null;
                return def == null || def.coilSlotCount() != 0;
            }
            if (cat == CoreCatalogAddon.Category.PARALLEL) {
                ResourceLocation mbId = mbId(node);
                return node.isMultiblock() && supportsParallelHatch(node, mbId, mbId != null ? CoreCatalogParts.Structures.getStructure(mbId) : null);
            }
            if (cat == CoreCatalogAddon.Category.MAINTENANCE) return CompatGregtechMachines.Muffler.isMaintenanceAddonCompatible(node, addon);
            if (cat == CoreCatalogAddon.Category.ENERGY_HATCH) return isEnergyHatchCompatible(node, addon, isGen ? Toggle.ON : Toggle.OFF, isFusion ? Toggle.ON : Toggle.OFF);
            if (cat == CoreCatalogAddon.Category.HATCH_BUS) return isHatchBusCompatible(node, addon);
            if (cat.equals(CoreCatalogAddon.Category.THREADING)) return node.hasThreading();
            if (cat == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT) return isMultiblockTraitCompatible(node, addon, isGen ? Toggle.ON : Toggle.OFF);
            return true;
        }

        private static boolean supportsMultiblockEnergyOrDynamoHatch(CoreModelNode node, CoreCatalogParts.StructureDef def) {
            if (node.getEnergyType() == CoreModelTypes.Energy.NONE || node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU) return false;
            if (node.isTurbine() || CompatGregtechCombustion.isCombustionFamily(node)) return false;
            if (def == null || def.energyHatchSlotCount() > 0 || def.allowedAbilities().isEmpty()) return true;
            if (node.isGenerator()) { return def.supportsAbility("OUTPUT_ENERGY") || def.supportsAbility("SUBSTATION_OUTPUT_ENERGY") || def.supportsAbility("OUTPUT_LASER") || def.supportsAbility("LASER_SOURCE_HATCH"); }
            // The energy type was checked above, so a consumer always takes some energy hatch.
            return true;
        }

        private static boolean isEnergyHatchCompatible(CoreModelNode node, CoreCatalogAddon addon, Toggle isGen, Toggle isFusion) {
            if (!node.isMultiblock() && isFusion == Toggle.OFF) return false;
            if (isGen == Toggle.ON && (node.isTurbine() || CompatGregtechCombustion.isCombustionFamily(node))) return false;
            if (addon instanceof EnergyHatch eh && ((eh.isDynamo == Toggle.ON) != (isGen == Toggle.ON) || (isFusion == Toggle.ON && eh.tier != node.getTargetTier()))) return false;
            ResourceLocation mbId = mbId(node);
            if (mbId == null) return true;
            CoreCatalogParts.StructureDef def = CoreCatalogParts.Structures.getStructure(mbId);
            if (def == null) return true;
            if (!matchesEnergyHatchAbilities(def, addon, node, mbId, isGen)) return false;
            return def.energyHatchSlotCount() != 0 || !CoreCatalogMultiblocks.isSteamMultiblock(mbId);
        }

        private static boolean matchesEnergyHatchAbilities(CoreCatalogParts.StructureDef def, CoreCatalogAddon addon, CoreModelNode node, ResourceLocation mbId, Toggle isGen) {
            if (addon instanceof EnergyHatch eh) {
                if (isGen == Toggle.ON) {
                    if (eh.isLaser == Toggle.ON) return def.supportsAbility("OUTPUT_LASER") || def.supportsAbility("LASER_SOURCE_HATCH") || def.allowedAbilities().isEmpty();
                    if (eh.isSubstation == Toggle.ON) return def.supportsAbility("SUBSTATION_OUTPUT_ENERGY") || def.allowedAbilities().isEmpty();
                    return def.supportsAbility("OUTPUT_ENERGY") || def.energyHatchSlotCount() > 0 || def.allowedAbilities().isEmpty();
                }
                if (eh.isLaser == Toggle.ON) return def.supportsAbility("INPUT_LASER") || def.allowedAbilities().isEmpty();
                if (eh.isSubstation == Toggle.ON) return def.supportsAbility("SUBSTATION_INPUT_ENERGY") || def.allowedAbilities().isEmpty();
                if (def.supportsAbility("INPUT_ENERGY") || def.energyHatchSlotCount() > 0 || def.allowedAbilities().isEmpty()) return true;
                boolean isSteam = (node.getSteamMode() != null && node.getSteamMode().isSteam()) || CoreCatalogMultiblocks.isSteamMultiblock(mbId);
                return !isSteam && node.getEnergyType() != CoreModelTypes.Energy.NONE && node.getEnergyType() != CoreModelTypes.Energy.KINETIC_SU;
            }
            if (def.allowedAbilities().isEmpty()) return true;
            if (isGen == Toggle.ON) return def.supportsAbility("OUTPUT_ENERGY") || def.supportsAbility("OUTPUT_LASER") || def.supportsAbility("SUBSTATION_OUTPUT_ENERGY");
            return def.supportsAbility("INPUT_ENERGY") || def.supportsAbility("INPUT_LASER") || def.supportsAbility("SUBSTATION_INPUT_ENERGY");
        }

        private static boolean isHatchBusCompatible(CoreModelNode node, CoreCatalogAddon addon) {
            if (!node.isMultiblock()) return false;
            boolean isSteamMb = CoreCatalogMultiblocks.isSteamMultiblock(node);
            // Steam multiblocks take only steam hatches, and the other way round.
            boolean isSteamHatch = addon instanceof Hatch gh && gh.getAbilities().stream().anyMatch(a -> a.startsWith("STEAM"));
            if (isSteamMb != isSteamHatch) return false;
            ResourceLocation mbId = mbId(node);
            if (mbId != null && !matchesHatchStructure(mbId, addon)) return false;
            return !isDistillationTower(node) || isDistillationTowerHatchCompatible(addon);
        }

        private static boolean matchesHatchStructure(ResourceLocation mbId, CoreCatalogAddon addon) {
            CoreCatalogParts.StructureDef def = CoreCatalogParts.Structures.getStructure(mbId);
            if (def == null) return true;
            if (addon.itemIcon != null && def.isCandidateBlock(addon.itemIcon)) return true;
            if (def.allowedAbilities() == null || def.allowedAbilities().isEmpty()) return true;
            if (addon instanceof Hatch gh && !gh.getAbilities().isEmpty()) return gh.getAbilities().stream().allMatch(def::supportsAbility);
            return switch (resolveHatchType(addon)) {
                case ITEM_INPUT -> def.supportsAbility("IMPORT_ITEMS") || def.supportsAbility("STEAM_IMPORT_ITEMS");
                case ITEM_OUTPUT -> def.supportsAbility("EXPORT_ITEMS") || def.supportsAbility("STEAM_EXPORT_ITEMS");
                case FLUID_INPUT -> def.supportsAbility("IMPORT_FLUIDS") || def.supportsAbility("STEAM_IMPORT_FLUIDS");
                case FLUID_OUTPUT -> def.supportsAbility("EXPORT_FLUIDS") || def.supportsAbility("STEAM_EXPORT_FLUIDS");
                case DUAL_INPUT -> def.supportsAbility("IMPORT_ITEMS") || def.supportsAbility("IMPORT_FLUIDS");
                case DUAL_OUTPUT -> def.supportsAbility("EXPORT_ITEMS") || def.supportsAbility("EXPORT_FLUIDS");
                default -> true;
            };
        }

        private static boolean isFluidOutput(CoreCatalogAddon addon) { return addon instanceof Hatch h && (h.hatchType == Hatch.HatchType.FLUID_OUTPUT || h.hatchType == Hatch.HatchType.DUAL_OUTPUT); }

        /** By id, for hatches that are not a {@link Hatch}: a multi-fluid output hatch. */
        private static boolean isMultiFluidOutputId(CoreCatalogAddon addon) {
            String path = addon.id.toLowerCase(Locale.ROOT);
            boolean isMultiFluid = has(path, "4x", "9x", "16x", "quadruple", "nonuple", "hexadecimal", "multi_fluid");
            return isMultiFluid && has(path, "output", "export");
        }

        /** A distillation tower needs one single fluid output hatch per layer, so multi-fluid outputs don't fit. */
        private static boolean isDistillationTowerHatchCompatible(CoreCatalogAddon addon) {
            if (addon instanceof Hatch h) return !isFluidOutput(h) || h.slotCapacity <= 1;
            return !isMultiFluidOutputId(addon);
        }

        private static boolean isMultiblockTraitCompatible(CoreModelNode node, CoreCatalogAddon addon, Toggle isGen) {
            if (!node.isMultiblock()) return false;
            if (CompatStarTech.Turbines.isStarTTrait(addon)) return node.isTurbine() && CompatStarTech.Turbines.isCompatibleStarTTrait(node, addon);
            if (node.isTurbine()) return false;
            String id = addon.id;
            if (id.equals("gtceu:batch_processing")) {
                ResourceLocation mbId = mbId(node);
                return isGen == Toggle.OFF && (mbId != null ? CoreCatalogMultiblocks.supportsBatchMode(mbId) : CoreCatalogMultiblocks.supportsBatchMode(null, node.getAvailableWorkstations()));
            }
            if (id.equals("gtceu:throughput_boosting")) return isGen == Toggle.OFF && CoreCatalogMultiblocks.supportsThroughputBoosting(node.getMachineIcon());
            if (isBulkProcessingAddon(addon)) return isGen == Toggle.OFF && CoreCatalogMultiblocks.supportsBulkProcessing(node.getMachineIcon());
            if (id.equals("gtceu:overpressure_autoclave")) return isGen == Toggle.OFF && CoreCatalogMultiblocks.supportsOverpressure(node.getMachineIcon());
            ResourceLocation target = addon.itemIcon;
            return target != null && (target.equals(node.getMachineIcon()) || target.equals(node.getRecipeCategoryId()));
        }

        public static boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return false;
            if (addon.category == CoreCatalogAddon.Category.CUSTOM || addon.category == CoreCatalogAddon.Category.THERMAL_AUGMENT) return true;
            if (isDistillationTower(node) && !canInstallDistillationTowerHatch(node, addon)) return false;
            if (node.isMultiblock() && !canInstallMultiblockAddon(node, addon)) return false;
            return addon.category != CoreCatalogAddon.Category.ROTOR || node.isTurbine() || CoreCatalogAddon.isTurbineMachine(node);
        }

        /** No more single fluid output hatches than the recipe has fluid outputs. */
        private static boolean canInstallDistillationTowerHatch(CoreModelNode node, CoreCatalogAddon addon) {
            if (addon instanceof Hatch h) {
                if (!isFluidOutput(h)) return true;
                if (h.slotCapacity > 1) return false;
                int reqFluidOut = (int) node.outputs.stream().filter(CoreModelRecipe.Stack::isFluid).count();
                long currentInstalled = node.getAddons().stream().filter(Compatibility::isFluidOutput).count();
                return reqFluidOut == 0 || currentInstalled < reqFluidOut;
            }
            return addon.category != CoreCatalogAddon.Category.HATCH_BUS || !isMultiFluidOutputId(addon);
        }

        private static boolean canInstallMultiblockAddon(CoreModelNode node, CoreCatalogAddon addon) {
            ResourceLocation mbWs = mbId(node);
            if (mbWs == null) return true;
            CoreCatalogParts.StructureDef def = CoreCatalogParts.Structures.getStructure(mbWs);
            if (def == null) return true;
            CoreCatalogAddon.Category cat = addon.category;
            if (cat == CoreCatalogAddon.Category.COIL && def.coilSlotCount() == 0 && !CoreCatalogMultiblocks.isCoilMultiblock(mbWs)) return false;
            if (cat == CoreCatalogAddon.Category.MAINTENANCE && def.maintenanceSlotCount() == 0 && !def.supportsAbility("MAINTENANCE") && def.allowedAbilities() != null && !def.allowedAbilities().isEmpty()) return false;
            if (cat == CoreCatalogAddon.Category.ENERGY_HATCH && def.energyHatchSlotCount() == 0 && !def.supportsAbility("INPUT_ENERGY") && !def.supportsAbility("SUBSTATION_INPUT_ENERGY") && !def.supportsAbility("OUTPUT_ENERGY") && !def.supportsAbility("SUBSTATION_OUTPUT_ENERGY") && !def.supportsAbility("OUTPUT_LASER") && CoreCatalogMultiblocks.isSteamMultiblock(mbWs)) return false;
            return cat != CoreCatalogAddon.Category.HATCH_BUS || isHatchBusCompatible(node, addon);
        }

        /** The hatch type, guessed from the id for hatches that are not a {@link Hatch}. */
        private static Hatch.HatchType resolveHatchType(CoreCatalogAddon addon) {
            if (addon instanceof Hatch gh) return gh.hatchType;
            if (addon.id == null) return Hatch.HatchType.ITEM_INPUT;
            String idStr = addon.id.toLowerCase(Locale.ROOT);
            if (idStr.contains("pattern_provider")) return Hatch.HatchType.ME_PATTERN_PROVIDER;
            if (has(idStr, "dual_input", "stocking_input", "stocking_bus")) return Hatch.HatchType.DUAL_INPUT;
            if (idStr.contains("dual_output")) return Hatch.HatchType.DUAL_OUTPUT;
            if (has(idStr, "input_hatch", "fluid_import", "multi_fluid_input")) return Hatch.HatchType.FLUID_INPUT;
            if (has(idStr, "output_hatch", "fluid_export", "multi_fluid_output")) return Hatch.HatchType.FLUID_OUTPUT;
            if (has(idStr, "input_bus", "import_bus", "item_import")) return Hatch.HatchType.ITEM_INPUT;
            if (has(idStr, "output_bus", "export_bus", "item_export")) return Hatch.HatchType.ITEM_OUTPUT;
            return Hatch.HatchType.ITEM_INPUT;
        }
    }

    /** Installing and removing GTCEu machine addons. */
    public static final class Lifecycle {
        private Lifecycle() {}

        /** Any real addon turns the node into its multiblock form. */
        public static void onAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            if (!node.isMultiblock() && addon.category != CoreCatalogAddon.Category.CUSTOM && addon.category != CoreCatalogAddon.Category.THERMAL_AUGMENT) {
                node.setMultiblock(Build.MULTIBLOCK);
                if (node.getMultiblockWorkstation() != null) node.setMachineIcon(node.getMultiblockWorkstation());
            }
            applyAddonInstallation(node, addon);
            node.markOverclockDirty();
        }

        private static void removeCategory(CoreModelNode node, CoreCatalogAddon.Category category) { node.getAddons().removeIf(a -> a.category == category); }

        private static void applyAddonInstallation(CoreModelNode node, CoreCatalogAddon addon) {
            CoreCatalogAddon.Category cat = addon.category;
            var addons = node.getAddons();
            if (cat == CoreCatalogAddon.Category.THERMAL_AUGMENT) {
                if (addon.isThermalUpgradeKit()) addons.removeIf(a -> a.category == CoreCatalogAddon.Category.THERMAL_AUGMENT && a.isThermalUpgradeKit());
                addons.add(addon);
            } else if (cat == CoreCatalogAddon.Category.ROTOR) {
                removeCategory(node, cat);
                node.setRotorEfficiency((int) Math.round(addon.durationMultiplier * 100.0));
                node.setRotorPower(addon.rotorPower > 0 ? addon.rotorPower : 100);
                node.setRotorName(addon.getName());
                addons.add(addon);
                CompatGregtechTurbines.autoCalculateTurbineParallel(node);
            } else if (cat == CoreCatalogAddon.Category.COIL) {
                removeCategory(node, cat);
                addons.add(addon.forMachine(node));
            } else if (cat == CoreCatalogAddon.Category.REFLECTOR) {
                removeCategory(node, cat);
                addons.add(addon);
            } else if (cat == CoreCatalogAddon.Category.MAINTENANCE) {
                // A muffler and a maintenance hatch are separate parts, each replaces only its own kind.
                boolean muffler = CompatGregtechMachines.Muffler.isMufflerAddon(addon);
                addons.removeIf(a -> muffler ? CompatGregtechMachines.Muffler.isMufflerAddon(a) : a.category == CoreCatalogAddon.Category.MAINTENANCE && !CompatGregtechMachines.Muffler.isMufflerAddon(a));
                addons.add(addon);
            } else if (cat == CoreCatalogAddon.Category.PARALLEL) {
                removeCategory(node, cat);
                addons.add(addon);
                node.setCustomParallel(0);
            } else if (cat == CoreCatalogAddon.Category.ENERGY_HATCH) {
                // Over the hatch limit, the oldest hatches go first.
                int maxHatches = CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node);
                var existing = new ArrayList<CoreCatalogAddon>(addons.stream().filter(a -> a.category == CoreCatalogAddon.Category.ENERGY_HATCH).toList());
                while (existing.size() >= maxHatches && !existing.isEmpty()) addons.remove(existing.remove(0));
                addons.add(addon);
                CompatGregtechHatches.EnergyCalculator.updateNodeTierFromEnergyHatches(node);
            } else if (CompatGregtechCombustion.Addon.isCombustionBoostAddon(addon)) {
                CompatGregtechCombustion.Addon.applyCombustionBoostInstallation(node, addon);
                addons.add(addon);
                CompatGregtechCombustion.syncCombustionInputs(node);
            } else if (cat == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT) {
                // Bulk processing levels replace each other.
                if (Compatibility.isBulkProcessingAddon(addon)) addons.removeIf(Compatibility::isBulkProcessingAddon);
                else addons.removeIf(a -> a.id.equals(addon.id));
                addons.add(addon);
            }
            else if (cat == CoreCatalogAddon.Category.HATCH_BUS) { addons.add(addon); }
            else {
                addons.removeIf(a -> a.id.equals(addon.id));
                addons.add(addon);
            }
        }

        public static void onAddonRemoved(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            CoreCatalogAddon.Category cat = addon.category;
            if (cat == CoreCatalogAddon.Category.PARALLEL) {
                node.setCustomParallel(0);
                CoreModelNodeLogic.HardwareSync.clampParallel(node);
            } else if (cat == CoreCatalogAddon.Category.ENERGY_HATCH) {
                CompatGregtechHatches.EnergyCalculator.updateNodeTierFromEnergyHatches(node);
                if (CompatGregtechTurbines.isTurbine(node)) {
                    // A turbine's dynamo follows its remaining hatches.
                    var remaining = node.getAddons().stream().filter(EnergyHatch.class::isInstance).map(EnergyHatch.class::cast).toList();
                    if (!remaining.isEmpty()) {
                        CompatGregtechTurbines.setDynamoTier(node, remaining.get(0).tier);
                        CompatGregtechTurbines.setDynamoAmperage(node, remaining.stream().mapToInt(h -> h.amperage).sum());
                    } else {
                        CompatGregtechTurbines.setDynamoTier(node, or(node.getTargetTier(), CoreModelTypes.Voltage.EV));
                        CompatGregtechTurbines.setDynamoAmperage(node, 1);
                    }
                }
            } else if (cat == CoreCatalogAddon.Category.ROTOR) {
                removeCategory(node, cat);
                node.setRotorEfficiency(100);
                node.setRotorPower(100);
                CompatGregtechTurbines.autoCalculateTurbineParallel(node);
            } else if (cat == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT) {
                node.getAddons().removeIf(a -> a.id.equals(addon.id));
                if (CompatGregtechCombustion.Addon.isCombustionBoostAddon(addon)) CompatGregtechCombustion.Addon.applyCombustionBoostRemoval(node, addon);
                CoreModelNodeLogic.HardwareSync.clampParallel(node);
            }
            node.markOverclockDirty();
        }
    }
}
