package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

public final class CompatGregtechAddons {
    private CompatGregtechAddons() {}

    /** Copies the fields every GTCEu addon copy() shares; the multipliers only for the addons that keep them. */
    private static <T extends CoreCatalogAddon> T copyCommon(CoreCatalogAddon from, T cp, boolean multipliers) {
        cp.setModId(from.getModId());
        if (multipliers) {
            cp.setDurationMultiplier(from.getDurationMultiplier());
            cp.setEutMultiplier(from.getEutMultiplier());
            cp.setParallelMultiplier(from.getParallelMultiplier());
        }
        cp.setDiscoverySource(from.getDiscoverySource());
        cp.setItemStackSample(from.getItemStackSample());
        return cp;
    }

    private static CoreModelTypes.Voltage readTier(CompoundTag tag, CoreModelTypes.Voltage fallback) {
        try {
            return CoreModelTypes.Voltage.valueOf(tag.getString("Tier"));
        } catch (Exception ignored) {
            return fallback;
        }
    }

    /** GTCEu heating coil. */
    public static class Coil extends CoreCatalogAddon {

        public Coil(String id, String name, String description, ResourceLocation itemIcon, CompatGregtechHardware.Coils.CoilStats stats) {
            this(id, name, description, itemIcon);
            if (stats != null) {
                setCoilTemperature(stats.temperature());
                setPyrolyseSpeedPercent(stats.pyrolyseSpeedPercent());
                setCrackingEnergyPercent(stats.crackingEnergyPercent());
                setChemicalSpeedPercent(stats.chemicalSpeedPercent());
                setChemicalEnergyPercent(stats.chemicalEnergyPercent());
                setSmelterParallel(stats.smelterParallel());
            }
        }

        public Coil(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.COIL, description, itemIcon);
            setModId("gtceu");
        }

        @Override
        public CoreCatalogAddon copy() {
            Coil cp = copyCommon(this, new Coil(getId(), getName(), getDescription(), getItemIcon()), true);
            cp.setCoilTemperature(getCoilTemperature());
            cp.setPyrolyseSpeedPercent(getPyrolyseSpeedPercent());
            cp.setCrackingEnergyPercent(getCrackingEnergyPercent());
            cp.setChemicalSpeedPercent(getChemicalSpeedPercent());
            cp.setChemicalEnergyPercent(getChemicalEnergyPercent());
            cp.setSmelterParallel(getSmelterParallel());
            return cp;
        }
    }

    /** GTCEu energy input hatch, laser target hatch, substation hatch or dynamo hatch. */
    public static class EnergyHatch extends CoreCatalogAddon {

        private CoreModelTypes.Voltage tier = CoreModelTypes.Voltage.LV;
        private int amperage = 1;
        private boolean isLaser;
        private boolean isSubstation;
        private boolean isDualLowerTier;
        private boolean isDynamo;

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon,
                           CoreModelTypes.Voltage tier, int amperage, boolean isLaser, boolean isSubstation, boolean isDualLowerTier, boolean isDynamo) {
            this(id, name, description, itemIcon);
            this.tier = tier != null ? tier : CoreModelTypes.Voltage.LV;
            this.amperage = Math.max(1, amperage);
            this.isLaser = isLaser;
            this.isSubstation = isSubstation;
            this.isDualLowerTier = isDualLowerTier;
            this.isDynamo = isDynamo;
        }

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon,
                           CoreModelTypes.Voltage tier, int amperage, boolean isLaser, boolean isSubstation, boolean isDualLowerTier) {
            this(id, name, description, itemIcon, tier, amperage, isLaser, isSubstation, isDualLowerTier, false);
        }

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon, CoreModelTypes.Voltage tier, int amperage) {
            this(id, name, description, itemIcon, tier, amperage, false, false, false);
        }

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.ENERGY_HATCH, description, itemIcon);
            setModId("gtceu");
        }

        public CoreModelTypes.Voltage getTier() { return tier; }
        public void setTier(CoreModelTypes.Voltage tier) { this.tier = tier != null ? tier : CoreModelTypes.Voltage.LV; }
        public int getAmperage() { return amperage; }
        public boolean isLaser() { return isLaser; }
        public boolean isSubstation() { return isSubstation; }
        public boolean isDualLowerTier() { return isDualLowerTier; }
        public boolean isDynamo() { return isDynamo; }

        @Override
        public CoreCatalogAddon copy() {
            return copyCommon(this, new EnergyHatch(getId(), getName(), getDescription(), getItemIcon(),
                    tier, amperage, isLaser, isSubstation, isDualLowerTier, isDynamo), false);
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putString("Tier", tier.name());
            tag.putInt("Amperage", amperage);
            tag.putBoolean("IsLaser", isLaser);
            tag.putBoolean("IsSubstation", isSubstation);
            tag.putBoolean("IsDualLowerTier", isDualLowerTier);
            tag.putBoolean("IsDynamo", isDynamo);
            return tag;
        }

        @Override
        public void deserializeAdditionalNBT(CompoundTag tag) {
            super.deserializeAdditionalNBT(tag);
            if (tag.contains("Tier")) this.tier = readTier(tag, CoreModelTypes.Voltage.LV);
            if (tag.contains("Amperage")) this.amperage = tag.getInt("Amperage");
            if (tag.contains("IsLaser")) this.isLaser = tag.getBoolean("IsLaser");
            if (tag.contains("IsSubstation")) this.isSubstation = tag.getBoolean("IsSubstation");
            if (tag.contains("IsDualLowerTier")) this.isDualLowerTier = tag.getBoolean("IsDualLowerTier");
            if (tag.contains("IsDynamo")) this.isDynamo = tag.getBoolean("IsDynamo");
        }
    }

    /** GTCEu input/output hatches and buses, multi-fluid hatches, ME dual hatches and AE2 pattern providers. */
    public static class Hatch extends CoreCatalogAddon {

        public enum HatchType {
            ITEM_INPUT("item_input", true, false),
            ITEM_OUTPUT("item_output", false, false),
            FLUID_INPUT("fluid_input", true, true),
            FLUID_OUTPUT("fluid_output", false, true),
            DUAL_INPUT("dual_input", true, true),
            DUAL_OUTPUT("dual_output", false, true),
            ME_PATTERN_PROVIDER("me_pattern_provider", true, true),
            GENERIC_HATCH("generic_hatch", false, false);

            private final String id;
            private final boolean isInput;
            private final boolean isFluid;

            HatchType(String id, boolean isInput, boolean isFluid) {
                this.id = id;
                this.isInput = isInput;
                this.isFluid = isFluid;
            }

            public String getId() { return id; }
            public boolean isInput() { return isInput; }
            public boolean isFluid() { return isFluid; }

            public static HatchType fromString(String str) {
                for (HatchType t : values()) {
                    if (t.name().equalsIgnoreCase(str) || t.id.equalsIgnoreCase(str)) return t;
                }
                return GENERIC_HATCH;
            }
        }

        private HatchType hatchType = HatchType.GENERIC_HATCH;
        private CoreModelTypes.Voltage tier = CoreModelTypes.Voltage.LV;
        private int slotCapacity = 1;
        private long tankCapacityMB = 16000L;
        private boolean isME;
        private final Set<String> abilities = new LinkedHashSet<>();

        public Hatch(String id, String name, String description, ResourceLocation itemIcon,
                     HatchType hatchType, CoreModelTypes.Voltage tier, int slotCapacity, long tankCapacityMB, boolean isME) {
            this(id, name, description, itemIcon);
            this.hatchType = hatchType != null ? hatchType : HatchType.GENERIC_HATCH;
            this.tier = tier != null ? tier : CoreModelTypes.Voltage.LV;
            this.slotCapacity = Math.max(1, slotCapacity);
            this.tankCapacityMB = Math.max(0L, tankCapacityMB);
            this.isME = isME;
        }

        public Hatch(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, CoreCatalogAddon.Category.HATCH_BUS, description, itemIcon);
            setModId("gtceu");
        }

        public HatchType getHatchType() { return hatchType; }
        public CoreModelTypes.Voltage getTier() { return tier; }
        public void setTier(CoreModelTypes.Voltage tier) { this.tier = tier != null ? tier : CoreModelTypes.Voltage.LV; }
        public int getSlotCapacity() { return slotCapacity; }
        public long getTankCapacityMB() { return tankCapacityMB; }
        public boolean isME() { return isME; }
        public Set<String> getAbilities() { return java.util.Collections.unmodifiableSet(abilities); }

        public void setAbilities(java.util.Collection<String> newAbilities) {
            abilities.clear();
            if (newAbilities != null) newAbilities.forEach(this::addAbility);
        }

        public void addAbility(String ability) {
            if (ability != null && !ability.isBlank()) abilities.add(ability.trim().toUpperCase(Locale.ROOT));
        }

        @Override
        public CoreCatalogAddon copy() {
            Hatch cp = copyCommon(this, new Hatch(getId(), getName(), getDescription(), getItemIcon(), hatchType, tier, slotCapacity, tankCapacityMB, isME), false);
            cp.setAbilities(abilities);
            return cp;
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putString("HatchType", hatchType.name());
            tag.putString("Tier", tier.name());
            tag.putInt("SlotCapacity", slotCapacity);
            tag.putLong("TankCapacityMB", tankCapacityMB);
            tag.putBoolean("IsME", isME);
            if (!abilities.isEmpty()) tag.putString("Abilities", String.join(";", abilities));
            return tag;
        }

        @Override
        public void deserializeAdditionalNBT(CompoundTag tag) {
            super.deserializeAdditionalNBT(tag);
            if (tag.contains("HatchType")) this.hatchType = HatchType.fromString(tag.getString("HatchType"));
            if (tag.contains("Tier")) this.tier = readTier(tag, this.tier);
            if (tag.contains("SlotCapacity")) this.slotCapacity = Math.max(1, tag.getInt("SlotCapacity"));
            if (tag.contains("TankCapacityMB")) this.tankCapacityMB = Math.max(0L, tag.getLong("TankCapacityMB"));
            if (tag.contains("IsME")) this.isME = tag.getBoolean("IsME");
            if (tag.contains("Abilities")) {
                for (String a : tag.getString("Abilities").split(";")) addAbility(a);
            }
        }
    }

    /** GTCEu parallel control hatch. */
    public static class ParallelHatch extends CoreCatalogAddon {

        private boolean isAbsolute;

        public ParallelHatch(String id, String name, String description, ResourceLocation itemIcon, int parallel, boolean isAbsolute) {
            this(id, name, description, itemIcon);
            this.isAbsolute = isAbsolute;
            setParallelMultiplier(parallel);
            setPowerConstant(isAbsolute);
        }

        public ParallelHatch(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.PARALLEL, description, itemIcon);
            setModId("gtceu");
        }

        public boolean isAbsolute() { return isAbsolute; }

        @Override
        public CoreCatalogAddon copy() {
            return copyCommon(this, new ParallelHatch(getId(), getName(), getDescription(), getItemIcon(), getParallelMultiplier(), isAbsolute), true);
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putBoolean("isAbsolute", isAbsolute);
            return tag;
        }

        @Override
        public void deserializeAdditionalNBT(CompoundTag tag) {
            super.deserializeAdditionalNBT(tag);
            if (tag.contains("isAbsolute")) {
                isAbsolute = tag.getBoolean("isAbsolute");
                setPowerConstant(isAbsolute);
            }
        }
    }

    /** GTCEu and Star Technology fusion reflector. The tier lives in the base class. */
    public static class Reflector extends CoreCatalogAddon {

        public Reflector(String id, String name, String description, ResourceLocation itemIcon, int reflectorTier) {
            this(id, name, description, itemIcon);
            setReflectorTier(reflectorTier);
        }

        public Reflector(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.REFLECTOR, description, itemIcon);
            setModId("gtceu");
            setReflectorTier(1);
        }

        @Override
        public CoreCatalogAddon copy() {
            return copyCommon(this, new Reflector(getId(), getName(), getDescription(), getItemIcon(), getReflectorTier()), true);
        }

        /** Always written, even 0, unlike the base class. */
        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putInt("reflectorTier", getReflectorTier());
            return tag;
        }
    }

    /** GTCEu turbine rotor. Efficiency, power and max EU/t live in the base class. */
    public static class Rotor extends CoreCatalogAddon {

        public Rotor(String id, String name, String description, ResourceLocation itemIcon, int efficiency, int power, double maxEUt) {
            this(id, name, description, itemIcon);
            setRotorEfficiency(efficiency);
            setRotorPower(power);
            setRotorMaxEUt(maxEUt);
            setDurationMultiplier(efficiency / 100.0);
        }

        public Rotor(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.ROTOR, description, itemIcon);
            setModId("gtceu");
        }

        @Override
        public CoreCatalogAddon copy() {
            return copyCommon(this, new Rotor(getId(), getName(), getDescription(), getItemIcon(), getRotorEfficiency(), getRotorPower(), getRotorMaxEUt()), true);
        }

        /** Always written, even 0, unlike the base class. */
        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putInt("rotorEfficiency", getRotorEfficiency());
            tag.putInt("rotorPower", getRotorPower());
            tag.putDouble("rotorMaxEUt", getRotorMaxEUt());
            return tag;
        }

        /** Builds the GTCEu rotor item with its GT.PartStats material tag when the sample has none. */
        @Override
        public ItemStack getItemStackSample() {
            ItemStack sample = super.getItemStackSample();
            if (sample != null && !sample.isEmpty() && sample.hasTag() && sample.getTag().contains("GT.PartStats")) return sample;
            try {
                String matName = getId();
                if (matName != null && matName.startsWith("gtceu:rotor_")) matName = matName.substring("gtceu:rotor_".length());
                if (matName != null && !matName.isEmpty()) {
                    Item rotorItem = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gtceu:turbine_rotor"));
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
            } catch (Throwable ignored) {}
            return sample;
        }
    }

    /** Finds GTCEu coils, rotors, parallel hatches, energy hatches, maintenance hatches, reflectors and multiblock traits. */
    public static class Crawler {

        private static final List<BiFunction<ItemStack, ResourceLocation, CoreCatalogAddon>> RECIPE_OUTPUT_PARSERS = List.of(
                CompatGregtechTurbines.Rotors::parseTurbineRotor, CompatGregtechHardware.Coils::parseCoilBlock,
                CompatGregtechHardware.Parallel::parseParallelHatch, CompatGregtechHatches.EnergyHatches::parseEnergyHatch,
                CompatGregtechHardware.Reflectors::parseReflectorItem);
        private static final List<BiFunction<ItemStack, ResourceLocation, CoreCatalogAddon>> REGISTRY_PARSERS = List.of(
                CompatGregtechHardware.Coils::parseCoilBlock, CompatGregtechHardware.Parallel::parseParallelHatch,
                CompatGregtechHatches.EnergyHatches::parseEnergyHatch, CompatGregtechTurbines.Rotors::parseTurbineRotor,
                CompatGregtechHardware.Reflectors::parseReflectorItem);

        private static boolean addNew(List<CoreCatalogAddon> collector, Set<String> seenIds, CoreCatalogAddon addon) {
            if (addon == null || !seenIds.add(addon.getId())) return false;
            collector.add(addon);
            return true;
        }

        private static void addKnownIds(List<CoreCatalogAddon> collector, Set<String> seenIds) {
            for (CoreCatalogAddon a : collector) {
                if (a != null && a.getId() != null) seenIds.add(a.getId());
            }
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

            Map<Item, ItemStack> nbtItemSamples = new HashMap<>();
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
                if (!path.contains("coil") && !path.contains("parallel") && !path.contains("hatch") && !path.contains("rotor")
                        && !path.contains("reflector") && !path.contains("maintenance") && !path.contains("laser") && !path.contains("bus")) {
                    continue;
                }
                if (CoreCatalogCrawler.isItemDisabledOrHidden(item, activeRecipeItems)) continue;

                ItemStack stack = nbtItemSamples.getOrDefault(item, new ItemStack(item));
                boolean added = false;
                for (var parser : REGISTRY_PARSERS) {
                    if (addNew(collector, seenIds, parser.apply(stack, id))) {
                        added = true;
                        break;
                    }
                }
                if (!added && isMaintenanceHatchItem(item, id)) {
                    for (CoreCatalogAddon addon : parseMaintenanceHatches(stack, id)) addNew(collector, seenIds, addon);
                }
            }
        }

        public static boolean containsAddonId(List<CoreCatalogAddon> list, String id) {
            for (CoreCatalogAddon a : list) {
                if (a != null && a.getId() != null && a.getId().equals(id)) return true;
            }
            return false;
        }

        private static void addTrait(List<CoreCatalogAddon> list, Set<String> seenIds, String path, CoreCatalogAddon.Category category, ResourceLocation icon,
                                     int parallel, double duration, double eut, boolean powerConstant, String source) {
            String key = "gui.gtcalcboard.addon." + path;
            CoreCatalogAddon addon = new CoreCatalogAddon("gtceu:" + path, key, category, key + ".desc", icon);
            addon.setParallelMultiplier(parallel);
            addon.setDurationMultiplier(duration);
            addon.setEutMultiplier(eut);
            addon.setPowerConstant(powerConstant);
            addon.setDiscoverySource(source);
            addNew(list, seenIds, addon);
        }

        /** Multiblock traits and maintenance/muffler hatches that are always offered, with their GregTech multipliers. */
        public static void addBuiltinTraits(List<CoreCatalogAddon> list, Set<String> seenIds) {
            CoreCatalogAddon.Category trait = CoreCatalogAddon.Category.MULTIBLOCK_TRAIT;
            CoreCatalogAddon.Category maint = CoreCatalogAddon.Category.MAINTENANCE;
            String startSpec = "GTCEu / StarT Multiblock Trait Specification";
            addTrait(list, seenIds, "throughput_boosting", trait, null, 4, 1.6, 0.95, true, startSpec + " (Throughput Boosting)");
            addTrait(list, seenIds, "batch_processing", trait, null, 1, 1.0, 1.0, false, "GTCEu Multiblock Trait Specification");
            addTrait(list, seenIds, "bulk_processing_4_3", trait, null, 4, 3.25, 1.0, true, startSpec + " (Bulk 4:3.25)");
            addTrait(list, seenIds, "bulk_processing_8_6", trait, null, 8, 6.5, 1.0, true, startSpec + " (Bulk 8:6.5)");
            addTrait(list, seenIds, "bulk_processing", trait, null, 16, 13.0, 1.0, true, startSpec);
            addTrait(list, seenIds, "bulk_processing_32_26", trait, null, 32, 26.0, 1.0, true, startSpec + " (Bulk 32:26)");
            addTrait(list, seenIds, "bulk_processing_64_52", trait, null, 64, 52.0, 1.0, true, startSpec + " (Bulk 64:52)");
            addTrait(list, seenIds, "overpressure_autoclave", trait, ResourceLocation.tryParse("gtceu:autoclave"), 8, 1.5, 1.25, false,
                    "GTCEu Multiblock Trait Specification [gtceu:autoclave]");
            addTrait(list, seenIds, "oxygen_boost", trait, CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE, 2, 1.0, 1.5, false,
                    "GTCEu Large Combustion Engine Oxygen Boost Specification");
            addTrait(list, seenIds, "liquid_oxygen_boost", trait, CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE, 2, 1.0, 2.0, false,
                    "GTCEu Extreme Combustion Engine Liquid Oxygen Boost Specification");
            addTrait(list, seenIds, "maintenance_hatch", maint, ResourceLocation.tryParse("gtceu:maintenance_hatch"), 1, 1.0, 1.0, false,
                    "GTCEu Maintenance Hatch Specification");
            addTrait(list, seenIds, "auto_maintenance_hatch", maint, ResourceLocation.tryParse("gtceu:auto_maintenance_hatch"), 1, 1.0, 1.0, false,
                    "GTCEu Auto Maintenance Hatch Specification");
            addTrait(list, seenIds, "cleaning_maintenance_hatch", maint, ResourceLocation.tryParse("gtceu:cleaning_maintenance_hatch"), 1, 1.0, 1.0, false,
                    "GTCEu Cleaning Maintenance Hatch Specification");
            ResourceLocation configurable = ResourceLocation.tryParse("gtceu:configurable_maintenance_hatch");
            addTrait(list, seenIds, "configurable_maintenance_hatch_fast", maint, configurable, 1, 0.9, 1.0, false, "GTCEu Configurable Maintenance Hatch (Fast Mode)");
            addTrait(list, seenIds, "configurable_maintenance_hatch_eco", maint, configurable, 1, 1.1, 1.0, false, "GTCEu Configurable Maintenance Hatch (Eco Mode)");

            // Muffler hatches LV and up. Checked against the list only, so they are not marked as seen.
            for (CoreModelTypes.Voltage tier : CoreModelTypes.Voltage.values()) {
                if (tier.ordinal() < CoreModelTypes.Voltage.LV.ordinal()) continue;
                ResourceLocation mId = ResourceLocation.tryParse("gtceu:" + tier.getName().toLowerCase(Locale.ROOT) + "_muffler_hatch");
                CoreCatalogAddon muffler = new CoreCatalogAddon(mId.toString(), tier.getName() + " Muffler Hatch", maint, "gui.gtcalcboard.addon.muffler_hatch_desc", mId);
                muffler.setDiscoverySource("GTCEu Muffler Hatch Specification [" + tier.getName() + "]");
                if (!containsAddonId(list, muffler.getId())) list.add(muffler);
            }

            CompatStarTech.Crawler.addBuiltinStarTTraits(list);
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

        private static boolean isMaintenanceHatchItem(Item item, ResourceLocation id) {
            return isMufflerHatchItem(item, id) || CompatGregtechReflection.isMaintenanceMachineClass(machineClassOf(item));
        }

        private static CoreCatalogAddon maintenanceAddon(String id, String name, String desc, ResourceLocation icon, double duration, ItemStack stack, String source) {
            CoreCatalogAddon addon = new CoreCatalogAddon(id, name, CoreCatalogAddon.Category.MAINTENANCE, desc, icon);
            addon.setDurationMultiplier(duration);
            addon.setItemStackSample(stack);
            addon.setDiscoverySource(source);
            return addon;
        }

        /** A configurable maintenance hatch becomes a fast (0.9x time) and an eco (1.1x time) card. */
        private static List<CoreCatalogAddon> parseMaintenanceHatches(ItemStack stack, ResourceLocation id) {
            if (CompatGregtechReflection.isConfigurableMaintenanceMachineClass(machineClassOf(stack.getItem()))) {
                String fast = "gui.gtcalcboard.addon.configurable_maintenance_hatch_fast";
                String eco = "gui.gtcalcboard.addon.configurable_maintenance_hatch_eco";
                return List.of(
                        maintenanceAddon(id + "_fast", Component.translatable(fast).getString(), Component.translatable(fast + ".desc").getString(), id, 0.9, stack,
                                "GTCEu Configurable Maintenance Hatch Definition (Fast Mode) [" + id + "]"),
                        maintenanceAddon(id + "_eco", Component.translatable(eco).getString(), Component.translatable(eco + ".desc").getString(), id, 1.1, stack,
                                "GTCEu Configurable Maintenance Hatch Definition (Eco Mode) [" + id + "]"));
            }
            boolean muffler = isMufflerHatchItem(stack.getItem(), id);
            String name = stack.getHoverName().getString();
            String desc = Component.translatable(muffler ? "gui.gtcalcboard.addon.muffler_hatch_desc" : "gui.gtcalcboard.addon.maintenance_hatch_desc").getString();
            return List.of(maintenanceAddon(id.toString(), name.isEmpty() ? id.toString() : name, desc, id, 1.0, stack,
                    (muffler ? "GTCEu Muffler Hatch Definition [" : "GTCEu Maintenance Hatch Definition [") + id + "]"));
        }
    }

    /** GTCEu machine addon compatibility, categories and install hooks. */
    public static final class Compatibility {

        private Compatibility() {}

        public static final ResourceLocation DISTILLATION_TOWER_ID = ResourceLocation.tryParse("gtceu:distillation_tower");

        /** The multiblock id: machine icon, else the multiblock workstation. */
        private static ResourceLocation mbId(CoreModelNode node) {
            return node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
        }

        public static boolean isBulkProcessingAddon(CoreCatalogAddon addon) {
            if (addon == null || addon.getId() == null) return false;
            return addon.getId().equals("gtceu:bulk_processing") || addon.getId().startsWith("gtceu:bulk_processing_");
        }

        public static boolean isDistillationTower(ResourceLocation id) {
            return DISTILLATION_TOWER_ID.equals(id);
        }

        public static boolean isDistillationTower(CoreModelNode node) {
            return node != null && (isDistillationTower(node.getMachineIcon()) || isDistillationTower(node.getMultiblockWorkstation())
                    || isDistillationTower(node.getRecipeCategoryId()));
        }

        public static boolean supportsAddons(CoreModelNode node) {
            if (node == null || node.getEnergyType() == CoreModelTypes.Energy.NONE) return false;
            if (CompatGregtechCombustion.isCombustionFamily(node) || CompatGregtechPower.isBoilerRecipe(node) || node.isTurbine()) return node.isMultiblock();
            return node.isMultiblock() || node.hasMultiblockOption() || node.canUseCoils() || node.isFusion() || node.getRequiredReflectorTier() > 0;
        }

        private static List<CoreCatalogAddon.Category> mutable(CoreCatalogAddon.Category... cats) {
            return new ArrayList<>(List.of(cats));
        }

        public static List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
            if (node == null) return List.of();

            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                if (!node.isMultiblock()) return List.of(CoreCatalogAddon.Category.CUSTOM);
                return mutable(CompatGregtechCombustion.isModularCombustionFrame(node) ? CoreCatalogAddon.Category.MCF_MODULE : CoreCatalogAddon.Category.MULTIBLOCK_TRAIT,
                        CoreCatalogAddon.Category.MAINTENANCE, CoreCatalogAddon.Category.HATCH_BUS, CoreCatalogAddon.Category.CUSTOM);
            }
            if (CompatGregtechPower.isBoilerRecipe(node)) {
                return node.isMultiblock() ? mutable(CoreCatalogAddon.Category.MAINTENANCE, CoreCatalogAddon.Category.HATCH_BUS, CoreCatalogAddon.Category.CUSTOM) : List.of();
            }

            boolean isFusion = CompatGregtechHardware.Fusion.isFusion(node);
            if (node.isTurbine()) {
                if (!node.isMultiblock()) return List.of();
                List<CoreCatalogAddon.Category> cats = mutable(CoreCatalogAddon.Category.ROTOR, CoreCatalogAddon.Category.MAINTENANCE);
                if (CompatGregtechTurbines.Plasma.isPlasmaTurbine(node)) cats.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
                cats.add(CoreCatalogAddon.Category.CUSTOM);
                return cats;
            }
            if (isFusion) {
                return mutable(CoreCatalogAddon.Category.REFLECTOR, CoreCatalogAddon.Category.ENERGY_HATCH, CoreCatalogAddon.Category.PARALLEL,
                        CoreCatalogAddon.Category.MAINTENANCE, CoreCatalogAddon.Category.CUSTOM);
            }
            if (node.getRecipeCategoryId() != null) {
                CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
                if (cap != null && cap != CoreCatalogCapabilities.Capability.DEFAULT) return cap.getActiveCategoriesForNode(node);
            }
            if (node.isMultiblock() || node.hasMultiblockOption()) return resolveMultiblockApplicableCategories(node);

            List<CoreCatalogAddon.Category> cats = new ArrayList<>();
            if (node.hasThreading()) cats.add(CoreCatalogAddon.Category.THREADING);
            cats.add(CoreCatalogAddon.Category.CUSTOM);
            return cats;
        }

        private static List<CoreCatalogAddon.Category> resolveMultiblockApplicableCategories(CoreModelNode node) {
            if (CoreCatalogMultiblocks.isSteamMultiblock(node)) return List.of(CoreCatalogAddon.Category.HATCH_BUS, CoreCatalogAddon.Category.CUSTOM);
            ResourceLocation mbId = mbId(node);
            var def = mbId != null ? CoreCatalogParts.Structures.getStructure(mbId) : null;

            List<CoreCatalogAddon.Category> cats = new ArrayList<>();
            if (supportsMultiblockEnergyOrDynamoHatch(node, def)) cats.add(CoreCatalogAddon.Category.ENERGY_HATCH);
            if (def == null || !def.allowedAbilities().isEmpty() || def.inputBusSlotCount() > 0 || def.outputBusSlotCount() > 0 || def.inputHatchSlotCount() > 0
                    || def.outputHatchSlotCount() > 0 || !node.getInputs().isEmpty() || !node.getOutputs().isEmpty() || node.isMultiblock()) {
                cats.add(CoreCatalogAddon.Category.HATCH_BUS);
            }
            if (!node.isGenerator() && !CompatStarTech.HellForge.isHellForge(node) && (CoreCatalogMultiblocks.isCoilMultiblock(mbId)
                    || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(mbId).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC
                    || node.getRecipeTemperature() > 0)) {
                cats.add(CoreCatalogAddon.Category.COIL);
            }
            if (supportsParallelHatch(node, mbId, def)) cats.add(CoreCatalogAddon.Category.PARALLEL);
            if (def == null || def.supportsAbility("MAINTENANCE") || def.maintenanceSlotCount() > 0 || node.getEnergyType() != CoreModelTypes.Energy.NONE) {
                cats.add(CoreCatalogAddon.Category.MAINTENANCE);
            }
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
            CoreCatalogAddon.Category cat = addon.getCategory();
            if (cat.equals(CoreCatalogAddon.Category.CUSTOM)) return true;
            if (CoreCatalogMultiblocks.isSteamMultiblock(node)) return cat == CoreCatalogAddon.Category.HATCH_BUS && isHatchBusCompatible(node, addon);

            if (CompatGregtechPower.isBoilerRecipe(node)) {
                return node.isMultiblock() && (cat == CoreCatalogAddon.Category.MAINTENANCE || cat == CoreCatalogAddon.Category.HATCH_BUS);
            }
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
            if (cat == CoreCatalogAddon.Category.ENERGY_HATCH) return isEnergyHatchCompatible(node, addon, isGen, isFusion);
            if (cat == CoreCatalogAddon.Category.HATCH_BUS) return isHatchBusCompatible(node, addon);
            if (cat.equals(CoreCatalogAddon.Category.THREADING)) return node.hasThreading();
            if (cat == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT) return isMultiblockTraitCompatible(node, addon, isGen);
            return true;
        }

        private static boolean supportsMultiblockEnergyOrDynamoHatch(CoreModelNode node, CoreCatalogParts.StructureDef def) {
            if (node.getEnergyType() == CoreModelTypes.Energy.NONE || node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU) return false;
            if (node.isTurbine() || CompatGregtechCombustion.isCombustionFamily(node)) return false;
            if (def == null || def.energyHatchSlotCount() > 0 || def.allowedAbilities().isEmpty()) return true;
            if (node.isGenerator()) {
                return def.supportsAbility("OUTPUT_ENERGY") || def.supportsAbility("SUBSTATION_OUTPUT_ENERGY")
                        || def.supportsAbility("OUTPUT_LASER") || def.supportsAbility("LASER_SOURCE_HATCH");
            }
            // The energy type was checked above, so a consumer always takes some energy hatch.
            return true;
        }

        private static boolean isEnergyHatchCompatible(CoreModelNode node, CoreCatalogAddon addon, boolean isGen, boolean isFusion) {
            if (!node.isMultiblock() && !isFusion) return false;
            if (isGen && (node.isTurbine() || CompatGregtechCombustion.isCombustionFamily(node))) return false;
            if (addon instanceof EnergyHatch eh && (eh.isDynamo() != isGen || (isFusion && eh.getTier() != node.getTargetTier()))) return false;
            ResourceLocation mbId = mbId(node);
            if (mbId == null) return true;
            CoreCatalogParts.StructureDef def = CoreCatalogParts.Structures.getStructure(mbId);
            if (def == null) return true;
            if (!matchesEnergyHatchAbilities(def, addon, node, mbId, isGen)) return false;
            return def.energyHatchSlotCount() != 0 || !CoreCatalogMultiblocks.isSteamMultiblock(mbId);
        }

        private static boolean matchesEnergyHatchAbilities(CoreCatalogParts.StructureDef def, CoreCatalogAddon addon, CoreModelNode node, ResourceLocation mbId, boolean isGen) {
            if (addon instanceof EnergyHatch eh) {
                if (isGen) {
                    if (eh.isLaser()) return def.supportsAbility("OUTPUT_LASER") || def.supportsAbility("LASER_SOURCE_HATCH") || def.allowedAbilities().isEmpty();
                    if (eh.isSubstation()) return def.supportsAbility("SUBSTATION_OUTPUT_ENERGY") || def.allowedAbilities().isEmpty();
                    return def.supportsAbility("OUTPUT_ENERGY") || def.energyHatchSlotCount() > 0 || def.allowedAbilities().isEmpty();
                }
                if (eh.isLaser()) return def.supportsAbility("INPUT_LASER") || def.allowedAbilities().isEmpty();
                if (eh.isSubstation()) return def.supportsAbility("SUBSTATION_INPUT_ENERGY") || def.allowedAbilities().isEmpty();
                if (def.supportsAbility("INPUT_ENERGY") || def.energyHatchSlotCount() > 0 || def.allowedAbilities().isEmpty()) return true;
                boolean isSteam = (node.getSteamMode() != null && node.getSteamMode().isSteam()) || CoreCatalogMultiblocks.isSteamMultiblock(mbId);
                return !isSteam && node.getEnergyType() != CoreModelTypes.Energy.NONE && node.getEnergyType() != CoreModelTypes.Energy.KINETIC_SU;
            }
            if (def.allowedAbilities().isEmpty()) return true;
            if (isGen) return def.supportsAbility("OUTPUT_ENERGY") || def.supportsAbility("OUTPUT_LASER") || def.supportsAbility("SUBSTATION_OUTPUT_ENERGY");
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
            if (addon.getItemIcon() != null && def.isCandidateBlock(addon.getItemIcon())) return true;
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

        private static boolean isFluidOutput(CoreCatalogAddon addon) {
            return addon instanceof Hatch h && (h.getHatchType() == Hatch.HatchType.FLUID_OUTPUT || h.getHatchType() == Hatch.HatchType.DUAL_OUTPUT);
        }

        /** By id, for hatches that are not a {@link Hatch}: a multi-fluid output hatch. */
        private static boolean isMultiFluidOutputId(CoreCatalogAddon addon) {
            String path = addon.getId().toLowerCase(Locale.ROOT);
            boolean isMultiFluid = path.contains("4x") || path.contains("9x") || path.contains("16x") || path.contains("quadruple")
                    || path.contains("nonuple") || path.contains("hexadecimal") || path.contains("multi_fluid");
            return isMultiFluid && (path.contains("output") || path.contains("export"));
        }

        /** A distillation tower needs one single fluid output hatch per layer, so multi-fluid outputs don't fit. */
        private static boolean isDistillationTowerHatchCompatible(CoreCatalogAddon addon) {
            if (addon instanceof Hatch h) return !isFluidOutput(h) || h.getSlotCapacity() <= 1;
            return !isMultiFluidOutputId(addon);
        }

        private static boolean isMultiblockTraitCompatible(CoreModelNode node, CoreCatalogAddon addon, boolean isGen) {
            if (!node.isMultiblock()) return false;
            if (CompatStarTech.Turbines.isStarTTrait(addon)) return node.isTurbine() && CompatStarTech.Turbines.isCompatibleStarTTrait(node, addon);
            if (node.isTurbine()) return false;
            String id = addon.getId();
            if (id.equals("gtceu:batch_processing")) {
                ResourceLocation mbId = mbId(node);
                return !isGen && (mbId != null ? CoreCatalogMultiblocks.supportsBatchMode(mbId) : CoreCatalogMultiblocks.supportsBatchMode(null, node.getAvailableWorkstations()));
            }
            if (id.equals("gtceu:throughput_boosting")) return !isGen && CoreCatalogMultiblocks.supportsThroughputBoosting(node.getMachineIcon());
            if (isBulkProcessingAddon(addon)) return !isGen && CoreCatalogMultiblocks.supportsBulkProcessing(node.getMachineIcon());
            if (id.equals("gtceu:overpressure_autoclave")) return !isGen && CoreCatalogMultiblocks.supportsOverpressure(node.getMachineIcon());
            ResourceLocation target = addon.getItemIcon();
            return target != null && (target.equals(node.getMachineIcon()) || target.equals(node.getRecipeCategoryId()));
        }

        public static boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return false;
            if (addon.getCategory() == CoreCatalogAddon.Category.CUSTOM || addon.getCategory() == CoreCatalogAddon.Category.THERMAL_AUGMENT) return true;
            if (isDistillationTower(node) && !canInstallDistillationTowerHatch(node, addon)) return false;
            if (node.isMultiblock() && !canInstallMultiblockAddon(node, addon)) return false;
            return addon.getCategory() != CoreCatalogAddon.Category.ROTOR || node.isTurbine() || CoreCatalogAddon.isTurbineMachine(node);
        }

        /** No more single fluid output hatches than the recipe has fluid outputs. */
        private static boolean canInstallDistillationTowerHatch(CoreModelNode node, CoreCatalogAddon addon) {
            if (addon instanceof Hatch h) {
                if (!isFluidOutput(h)) return true;
                if (h.getSlotCapacity() > 1) return false;
                int reqFluidOut = (int) node.getOutputs().stream().filter(CoreModelRecipe.Stack::isFluid).count();
                long currentInstalled = node.getAddons().stream().filter(Compatibility::isFluidOutput).count();
                return reqFluidOut == 0 || currentInstalled < reqFluidOut;
            }
            return addon.getCategory() != CoreCatalogAddon.Category.HATCH_BUS || !isMultiFluidOutputId(addon);
        }

        private static boolean canInstallMultiblockAddon(CoreModelNode node, CoreCatalogAddon addon) {
            ResourceLocation mbWs = mbId(node);
            if (mbWs == null) return true;
            CoreCatalogParts.StructureDef def = CoreCatalogParts.Structures.getStructure(mbWs);
            if (def == null) return true;
            CoreCatalogAddon.Category cat = addon.getCategory();
            if (cat == CoreCatalogAddon.Category.COIL && def.coilSlotCount() == 0 && !CoreCatalogMultiblocks.isCoilMultiblock(mbWs)) return false;
            if (cat == CoreCatalogAddon.Category.MAINTENANCE && def.maintenanceSlotCount() == 0 && !def.supportsAbility("MAINTENANCE")
                    && def.allowedAbilities() != null && !def.allowedAbilities().isEmpty()) return false;
            if (cat == CoreCatalogAddon.Category.ENERGY_HATCH && def.energyHatchSlotCount() == 0
                    && !def.supportsAbility("INPUT_ENERGY") && !def.supportsAbility("SUBSTATION_INPUT_ENERGY")
                    && !def.supportsAbility("OUTPUT_ENERGY") && !def.supportsAbility("SUBSTATION_OUTPUT_ENERGY")
                    && !def.supportsAbility("OUTPUT_LASER") && CoreCatalogMultiblocks.isSteamMultiblock(mbWs)) return false;
            return cat != CoreCatalogAddon.Category.HATCH_BUS || isHatchBusCompatible(node, addon);
        }

        /** The hatch type, guessed from the id for hatches that are not a {@link Hatch}. */
        private static Hatch.HatchType resolveHatchType(CoreCatalogAddon addon) {
            if (addon instanceof Hatch gh) return gh.getHatchType();
            if (addon.getId() == null) return Hatch.HatchType.ITEM_INPUT;
            String idStr = addon.getId().toLowerCase(Locale.ROOT);
            if (idStr.contains("pattern_provider")) return Hatch.HatchType.ME_PATTERN_PROVIDER;
            if (idStr.contains("dual_input") || idStr.contains("stocking_input") || idStr.contains("stocking_bus")) return Hatch.HatchType.DUAL_INPUT;
            if (idStr.contains("dual_output")) return Hatch.HatchType.DUAL_OUTPUT;
            if (idStr.contains("input_hatch") || idStr.contains("fluid_import") || idStr.contains("multi_fluid_input")) return Hatch.HatchType.FLUID_INPUT;
            if (idStr.contains("output_hatch") || idStr.contains("fluid_export") || idStr.contains("multi_fluid_output")) return Hatch.HatchType.FLUID_OUTPUT;
            if (idStr.contains("input_bus") || idStr.contains("import_bus") || idStr.contains("item_import")) return Hatch.HatchType.ITEM_INPUT;
            if (idStr.contains("output_bus") || idStr.contains("export_bus") || idStr.contains("item_export")) return Hatch.HatchType.ITEM_OUTPUT;
            return Hatch.HatchType.ITEM_INPUT;
        }

        public static ResourceLocation getPreferredMultiblockWorkstation(CoreModelNode node, List<ResourceLocation> availableWorkstations) {
            return CompatGregtechMachines.WorkstationSelector.getPreferredMultiblockWorkstation(node, availableWorkstations);
        }

        public static void onAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
            Lifecycle.onAddonInstalled(node, addon);
        }

        public static void onAddonRemoved(CoreModelNode node, CoreCatalogAddon addon) {
            Lifecycle.onAddonRemoved(node, addon);
        }

        public static boolean isCombustionBoostAddon(CoreCatalogAddon addon) {
            return CompatGregtechCombustion.Addon.isCombustionBoostAddon(addon);
        }

        public static boolean isCoolantAddon(CoreCatalogAddon addon) {
            return CompatGregtechCombustion.Addon.isCoolantAddon(addon);
        }

        public static boolean isOxidizerAddon(CoreCatalogAddon addon) {
            return CompatGregtechCombustion.Addon.isOxidizerAddon(addon);
        }

        public static CoreModelTypes.Voltage getPrimaryEnergyHatchTier(CoreModelNode node) {
            return CompatGregtechHatches.EnergyCalculator.getPrimaryEnergyHatchTier(node);
        }

        public static boolean requiresEnergyHatch(CoreModelNode node) {
            return CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node);
        }

        public static void updateNodeTierFromEnergyHatches(CoreModelNode node) {
            CompatGregtechHatches.EnergyCalculator.updateNodeTierFromEnergyHatches(node);
        }

        public static long getOverclockVoltage(CoreModelNode node) {
            return CompatGregtechHatches.EnergyCalculator.getOverclockVoltage(node);
        }

        public static boolean hasEnergyHatch(CoreModelNode node) {
            return CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node);
        }
    }

    /** Installing and removing GTCEu machine addons. */
    public static final class Lifecycle {

        private Lifecycle() {}

        /** Any real addon turns the node into its multiblock form. */
        public static void onAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            if (!node.isMultiblock() && addon.getCategory() != CoreCatalogAddon.Category.CUSTOM && addon.getCategory() != CoreCatalogAddon.Category.THERMAL_AUGMENT) {
                node.setMultiblock(true);
                if (node.getMultiblockWorkstation() != null) node.setMachineIcon(node.getMultiblockWorkstation());
            }
            applyAddonInstallation(node, addon);
            node.markOverclockDirty();
        }

        private static void removeCategory(CoreModelNode node, CoreCatalogAddon.Category category) {
            node.getAddons().removeIf(a -> a.getCategory() == category);
        }

        private static void applyAddonInstallation(CoreModelNode node, CoreCatalogAddon addon) {
            CoreCatalogAddon.Category cat = addon.getCategory();
            List<CoreCatalogAddon> addons = node.getAddons();
            if (cat == CoreCatalogAddon.Category.THERMAL_AUGMENT) {
                if (addon.isThermalUpgradeKit()) addons.removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.THERMAL_AUGMENT && a.isThermalUpgradeKit());
                addons.add(addon);
            } else if (cat == CoreCatalogAddon.Category.ROTOR) {
                removeCategory(node, cat);
                node.setRotorEfficiency((int) Math.round(addon.getDurationMultiplier() * 100.0));
                node.setRotorPower(addon.getRotorPower() > 0 ? addon.getRotorPower() : 100);
                node.setRotorName(addon.getName());
                addons.add(addon);
                CompatGregtechTurbines.Physics.autoCalculateTurbineParallel(node);
            } else if (cat == CoreCatalogAddon.Category.COIL) {
                removeCategory(node, cat);
                addons.add(addon.forMachine(node));
            } else if (cat == CoreCatalogAddon.Category.REFLECTOR) {
                removeCategory(node, cat);
                addons.add(addon);
            } else if (cat == CoreCatalogAddon.Category.MAINTENANCE) {
                // A muffler and a maintenance hatch are separate parts, each replaces only its own kind.
                boolean muffler = CompatGregtechMachines.Muffler.isMufflerAddon(addon);
                addons.removeIf(a -> muffler ? CompatGregtechMachines.Muffler.isMufflerAddon(a)
                        : a.getCategory() == CoreCatalogAddon.Category.MAINTENANCE && !CompatGregtechMachines.Muffler.isMufflerAddon(a));
                addons.add(addon);
            } else if (cat == CoreCatalogAddon.Category.PARALLEL) {
                removeCategory(node, cat);
                addons.add(addon);
                node.setCustomParallel(0);
            } else if (cat == CoreCatalogAddon.Category.ENERGY_HATCH) {
                // Over the hatch limit, the oldest hatches go first.
                int maxHatches = CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node);
                List<CoreCatalogAddon> existing = new ArrayList<>(addons.stream().filter(a -> a.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH).toList());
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
                else addons.removeIf(a -> a.getId().equals(addon.getId()));
                addons.add(addon);
            } else if (cat == CoreCatalogAddon.Category.HATCH_BUS) {
                addons.add(addon);
            } else {
                addons.removeIf(a -> a.getId().equals(addon.getId()));
                addons.add(addon);
            }
        }

        public static void onAddonRemoved(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            CoreCatalogAddon.Category cat = addon.getCategory();
            if (cat == CoreCatalogAddon.Category.PARALLEL) {
                node.setCustomParallel(0);
                CoreModelNodeLogic.HardwareSync.clampParallel(node);
            } else if (cat == CoreCatalogAddon.Category.ENERGY_HATCH) {
                CompatGregtechHatches.EnergyCalculator.updateNodeTierFromEnergyHatches(node);
                if (CompatGregtechTurbines.isTurbine(node)) {
                    // A turbine's dynamo follows its remaining hatches.
                    List<EnergyHatch> remaining = node.getAddons().stream().filter(EnergyHatch.class::isInstance).map(EnergyHatch.class::cast).toList();
                    if (!remaining.isEmpty()) {
                        CompatGregtechTurbines.setDynamoTier(node, remaining.get(0).getTier());
                        CompatGregtechTurbines.setDynamoAmperage(node, remaining.stream().mapToInt(EnergyHatch::getAmperage).sum());
                    } else {
                        CompatGregtechTurbines.setDynamoTier(node, node.getTargetTier() != null ? node.getTargetTier() : CoreModelTypes.Voltage.EV);
                        CompatGregtechTurbines.setDynamoAmperage(node, 1);
                    }
                }
            } else if (cat == CoreCatalogAddon.Category.ROTOR) {
                removeCategory(node, cat);
                node.setRotorEfficiency(100);
                node.setRotorPower(100);
                CompatGregtechTurbines.Physics.autoCalculateTurbineParallel(node);
            } else if (cat == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT) {
                node.getAddons().removeIf(a -> a.getId().equals(addon.getId()));
                if (CompatGregtechCombustion.Addon.isCombustionBoostAddon(addon)) CompatGregtechCombustion.Addon.applyCombustionBoostRemoval(node, addon);
                CoreModelNodeLogic.HardwareSync.clampParallel(node);
            }
            node.markOverclockDirty();
        }
    }
}
