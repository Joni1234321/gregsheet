package com.gtceu.calcboard;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

public final class CompatGregtechAddons {
    private CompatGregtechAddons() {}

    /**
     * GTCEu Modern heating coil addon model.
     */
    public static class Coil extends ApiCatalogAddon {

        public Coil(String id, String name, String description, ResourceLocation itemIcon, CompatGregtechHardware.Coils.CoilStats stats) {
            super(id, name, Category.COIL, description, itemIcon);
            setModId("gtceu");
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
        public ApiCatalogAddon copy() {
            Coil cp = new Coil(getId(), getName(), getDescription(), getItemIcon());
            cp.setModId(getModId());
            cp.setDurationMultiplier(getDurationMultiplier());
            cp.setEutMultiplier(getEutMultiplier());
            cp.setParallelMultiplier(getParallelMultiplier());
            cp.setDiscoverySource(getDiscoverySource());
            cp.setItemStackSample(getItemStackSample());
            cp.setCoilTemperature(getCoilTemperature());
            cp.setPyrolyseSpeedPercent(getPyrolyseSpeedPercent());
            cp.setCrackingEnergyPercent(getCrackingEnergyPercent());
            cp.setChemicalSpeedPercent(getChemicalSpeedPercent());
            cp.setChemicalEnergyPercent(getChemicalEnergyPercent());
            cp.setSmelterParallel(getSmelterParallel());
            return cp;
        }
    }

    /**
     * GTCEu Modern energy input hatch and laser target hatch addon model.
     */
    public static class EnergyHatch extends ApiCatalogAddon {

        private ApiModelTypes.Voltage tier = ApiModelTypes.Voltage.LV;
        private int amperage = 1;
        private boolean isLaser = false;
        private boolean isSubstation = false;
        private boolean isDualLowerTier = false;
        private boolean isDynamo = false;

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon,
                                  ApiModelTypes.Voltage tier, int amperage, boolean isLaser, boolean isSubstation,
                                  boolean isDualLowerTier, boolean isDynamo) {
            super(id, name, Category.ENERGY_HATCH, description, itemIcon);
            setModId("gtceu");
            this.tier = tier != null ? tier : ApiModelTypes.Voltage.LV;
            this.amperage = Math.max(1, amperage);
            this.isLaser = isLaser;
            this.isSubstation = isSubstation;
            this.isDualLowerTier = isDualLowerTier;
            this.isDynamo = isDynamo;
        }

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon,
                                  ApiModelTypes.Voltage tier, int amperage, boolean isLaser, boolean isSubstation, boolean isDualLowerTier) {
            this(id, name, description, itemIcon, tier, amperage, isLaser, isSubstation, isDualLowerTier, false);
        }

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon,
                                  ApiModelTypes.Voltage tier, int amperage) {
            this(id, name, description, itemIcon, tier, amperage, false, false, false);
        }

        public EnergyHatch(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.ENERGY_HATCH, description, itemIcon);
            setModId("gtceu");
        }

        public ApiModelTypes.Voltage getTier() {
            return tier;
        }

        public void setTier(ApiModelTypes.Voltage tier) {
            this.tier = tier != null ? tier : ApiModelTypes.Voltage.LV;
        }

        public int getAmperage() {
            return amperage;
        }

        public boolean isLaser() {
            return isLaser;
        }

        public boolean isSubstation() {
            return isSubstation;
        }

        public boolean isDualLowerTier() {
            return isDualLowerTier;
        }

        public boolean isDynamo() {
            return isDynamo;
        }

        @Override
        public ApiCatalogAddon copy() {
            EnergyHatch cp = new EnergyHatch(getId(), getName(), getDescription(), getItemIcon(),
                    tier, amperage, isLaser, isSubstation, isDualLowerTier, isDynamo);
            cp.setModId(getModId());
            cp.setDiscoverySource(getDiscoverySource());
            cp.setItemStackSample(getItemStackSample());
            return cp;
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
            if (tag.contains("Tier")) {
                try {
                    this.tier = ApiModelTypes.Voltage.valueOf(tag.getString("Tier"));
                } catch (Exception ignored) {
                    this.tier = ApiModelTypes.Voltage.LV;
                }
            }
            if (tag.contains("Amperage")) this.amperage = tag.getInt("Amperage");
            if (tag.contains("IsLaser")) this.isLaser = tag.getBoolean("IsLaser");
            if (tag.contains("IsSubstation")) this.isSubstation = tag.getBoolean("IsSubstation");
            if (tag.contains("IsDualLowerTier")) this.isDualLowerTier = tag.getBoolean("IsDualLowerTier");
            if (tag.contains("IsDynamo")) this.isDynamo = tag.getBoolean("IsDynamo");
        }
    }

    /**
     * Hardware addon model representing GTCEu Input/Output Hatches, Item Buses,
     * Multi-Fluid Hatches, ME Dual Hatches, and AE2 Pattern Providers.
     */
    public static class Hatch extends ApiCatalogAddon {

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

            public String getId() {
                return id;
            }

            public boolean isInput() {
                return isInput;
            }

            public boolean isFluid() {
                return isFluid;
            }

            public static HatchType fromString(String str) {
                if (str == null) return GENERIC_HATCH;
                for (HatchType t : values()) {
                    if (t.name().equalsIgnoreCase(str) || t.id.equalsIgnoreCase(str)) {
                        return t;
                    }
                }
                return GENERIC_HATCH;
            }
        }

        private HatchType hatchType = HatchType.GENERIC_HATCH;
        private ApiModelTypes.Voltage tier = ApiModelTypes.Voltage.LV;
        private int slotCapacity = 1;
        private long tankCapacityMB = 16000L;
        private boolean isME = false;
        private final java.util.Set<String> abilities = new java.util.LinkedHashSet<>();

        public Hatch(String id, String name, String description, ResourceLocation itemIcon,
                            HatchType hatchType, ApiModelTypes.Voltage tier, int slotCapacity, long tankCapacityMB, boolean isME) {
            super(id, name, ApiCatalogAddon.Category.HATCH_BUS, description, itemIcon);
            setModId("gtceu");
            this.hatchType = hatchType != null ? hatchType : HatchType.GENERIC_HATCH;
            this.tier = tier != null ? tier : ApiModelTypes.Voltage.LV;
            this.slotCapacity = Math.max(1, slotCapacity);
            this.tankCapacityMB = Math.max(0L, tankCapacityMB);
            this.isME = isME;
        }

        public Hatch(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, ApiCatalogAddon.Category.HATCH_BUS, description, itemIcon);
            setModId("gtceu");
        }

        public HatchType getHatchType() {
            return hatchType;
        }

        public ApiModelTypes.Voltage getTier() {
            return tier;
        }

        public void setTier(ApiModelTypes.Voltage tier) {
            this.tier = tier != null ? tier : ApiModelTypes.Voltage.LV;
        }

        public int getSlotCapacity() {
            return slotCapacity;
        }

        public long getTankCapacityMB() {
            return tankCapacityMB;
        }

        public boolean isME() {
            return isME;
        }

        public java.util.Set<String> getAbilities() {
            return java.util.Collections.unmodifiableSet(abilities);
        }

        public void setAbilities(java.util.Collection<String> newAbilities) {
            this.abilities.clear();
            if (newAbilities != null) {
                for (String a : newAbilities) {
                    if (a != null && !a.isBlank()) {
                        this.abilities.add(a.trim().toUpperCase(Locale.ROOT));
                    }
                }
            }
        }

        public void addAbility(String ability) {
            if (ability != null && !ability.isBlank()) {
                this.abilities.add(ability.trim().toUpperCase(Locale.ROOT));
            }
        }

        @Override
        public ApiCatalogAddon copy() {
            Hatch cp = new Hatch(getId(), getName(), getDescription(), getItemIcon(),
                    hatchType, tier, slotCapacity, tankCapacityMB, isME);
            cp.setModId(getModId());
            cp.setDiscoverySource(getDiscoverySource());
            cp.setItemStackSample(getItemStackSample());
            cp.setAbilities(this.abilities);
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
            if (!abilities.isEmpty()) {
                tag.putString("Abilities", String.join(";", abilities));
            }
            return tag;
        }

        @Override
        public void deserializeAdditionalNBT(CompoundTag tag) {
            super.deserializeAdditionalNBT(tag);
            if (tag.contains("HatchType")) {
                this.hatchType = HatchType.fromString(tag.getString("HatchType"));
            }
            if (tag.contains("Tier")) {
                try {
                    this.tier = ApiModelTypes.Voltage.valueOf(tag.getString("Tier"));
                } catch (Exception ignored) {}
            }
            if (tag.contains("SlotCapacity")) {
                this.slotCapacity = Math.max(1, tag.getInt("SlotCapacity"));
            }
            if (tag.contains("TankCapacityMB")) {
                this.tankCapacityMB = Math.max(0L, tag.getLong("TankCapacityMB"));
            }
            if (tag.contains("IsME")) {
                this.isME = tag.getBoolean("IsME");
            }
            if (tag.contains("Abilities")) {
                String raw = tag.getString("Abilities");
                for (String a : raw.split(";")) {
                    addAbility(a);
                }
            }
        }
    }

    /**
     * GTCEu Modern parallel control hatch addon model.
     */
    public static class ParallelHatch extends ApiCatalogAddon {

        private boolean isAbsolute = false;

        public ParallelHatch(String id, String name, String description, ResourceLocation itemIcon, int parallel, boolean isAbsolute) {
            super(id, name, Category.PARALLEL, description, itemIcon);
            setModId("gtceu");
            this.isAbsolute = isAbsolute;
            setParallelMultiplier(parallel);
            setDurationMultiplier(1.0);
            setEutMultiplier(1.0);
            setPowerConstant(isAbsolute);
        }

        public ParallelHatch(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.PARALLEL, description, itemIcon);
            setModId("gtceu");
        }

        public boolean isAbsolute() {
            return isAbsolute;
        }

        @Override
        public ApiCatalogAddon copy() {
            ParallelHatch cp = new ParallelHatch(getId(), getName(), getDescription(), getItemIcon(), getParallelMultiplier(), isAbsolute);
            cp.setModId(getModId());
            cp.setDurationMultiplier(getDurationMultiplier());
            cp.setEutMultiplier(getEutMultiplier());
            cp.setDiscoverySource(getDiscoverySource());
            cp.setItemStackSample(getItemStackSample());
            return cp;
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

    /**
     * GTCEu Modern and Star Technology fusion reflector addon model.
     */
    public static class Reflector extends ApiCatalogAddon {

        private int reflectorTier = 1;

        public Reflector(String id, String name, String description, ResourceLocation itemIcon, int reflectorTier) {
            super(id, name, Category.REFLECTOR, description, itemIcon);
            setModId("gtceu");
            this.reflectorTier = reflectorTier;
            setDurationMultiplier(1.0);
            setEutMultiplier(1.0);
            setParallelMultiplier(1);
        }

        public Reflector(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.REFLECTOR, description, itemIcon);
            setModId("gtceu");
        }

        public int getReflectorTier() {
            return reflectorTier;
        }

        public void setReflectorTier(int reflectorTier) {
            this.reflectorTier = reflectorTier;
        }

        @Override
        public ApiCatalogAddon copy() {
            Reflector cp = new Reflector(getId(), getName(), getDescription(), getItemIcon(), reflectorTier);
            cp.setModId(getModId());
            cp.setDurationMultiplier(getDurationMultiplier());
            cp.setEutMultiplier(getEutMultiplier());
            cp.setParallelMultiplier(getParallelMultiplier());
            cp.setDiscoverySource(getDiscoverySource());
            cp.setItemStackSample(getItemStackSample());
            return cp;
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putInt("reflectorTier", reflectorTier);
            return tag;
        }

        @Override
        public void deserializeAdditionalNBT(CompoundTag tag) {
            super.deserializeAdditionalNBT(tag);
            if (tag.contains("reflectorTier")) {
                reflectorTier = tag.getInt("reflectorTier");
            }
        }
    }

    /**
     * GTCEu Modern turbine rotor addon model.
     */
    public static class Rotor extends ApiCatalogAddon {

        private int rotorEfficiency = 100;
        private int rotorPower = 100;
        private double rotorMaxEUt = 1600.0;

        public Rotor(String id, String name, String description, ResourceLocation itemIcon, int efficiency, int power, double maxEUt) {
            super(id, name, Category.ROTOR, description, itemIcon);
            setModId("gtceu");
            this.rotorEfficiency = efficiency;
            this.rotorPower = power;
            this.rotorMaxEUt = maxEUt;
            setDurationMultiplier(efficiency / 100.0);
            setEutMultiplier(1.0);
        }

        public Rotor(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.ROTOR, description, itemIcon);
            setModId("gtceu");
        }

        public int getRotorEfficiency() {
            return rotorEfficiency;
        }

        public void setRotorEfficiency(int rotorEfficiency) {
            this.rotorEfficiency = rotorEfficiency;
        }

        public int getRotorPower() {
            return rotorPower;
        }

        public void setRotorPower(int rotorPower) {
            this.rotorPower = rotorPower;
        }

        public double getRotorMaxEUt() {
            return rotorMaxEUt;
        }

        public void setRotorMaxEUt(double rotorMaxEUt) {
            this.rotorMaxEUt = rotorMaxEUt;
        }

        @Override
        public ApiCatalogAddon copy() {
            Rotor cp = new Rotor(getId(), getName(), getDescription(), getItemIcon(), rotorEfficiency, rotorPower, rotorMaxEUt);
            cp.setModId(getModId());
            cp.setDurationMultiplier(getDurationMultiplier());
            cp.setEutMultiplier(getEutMultiplier());
            cp.setParallelMultiplier(getParallelMultiplier());
            cp.setDiscoverySource(getDiscoverySource());
            cp.setItemStackSample(getItemStackSample());
            return cp;
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putInt("rotorEfficiency", rotorEfficiency);
            tag.putInt("rotorPower", rotorPower);
            tag.putDouble("rotorMaxEUt", rotorMaxEUt);
            return tag;
        }

        @Override
        public net.minecraft.world.item.ItemStack getItemStackSample() {
            net.minecraft.world.item.ItemStack sample = super.getItemStackSample();
            if (sample != null && !sample.isEmpty() && sample.hasTag() && sample.getTag().contains("GT.PartStats")) {
                return sample;
            }

            // Dynamically rebuild GTCEu rotor ItemStack with GT.PartStats material tag
            try {
                String matName = getId();
                if (matName != null && matName.startsWith("gtceu:rotor_")) {
                    matName = matName.substring("gtceu:rotor_".length());
                }
                if (matName != null && !matName.isEmpty()) {
                    net.minecraft.world.item.Item rotorItem = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                            ResourceLocation.tryParse("gtceu:turbine_rotor")
                    );
                    if (rotorItem != null) {
                        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(rotorItem);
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

        @Override
        public void deserializeAdditionalNBT(CompoundTag tag) {
            super.deserializeAdditionalNBT(tag);
            if (tag.contains("rotorEfficiency")) rotorEfficiency = tag.getInt("rotorEfficiency");
            if (tag.contains("rotorPower")) rotorPower = tag.getInt("rotorPower");
            if (tag.contains("rotorMaxEUt")) rotorMaxEUt = tag.getDouble("rotorMaxEUt");
        }
    }

    /**
     * Handles dynamic discovery of GregTech CEu Modern coils, turbine rotors,
     * parallel hatches, maintenance hatches, fusion reflectors, and multiblock traits.
     */
    public static class Crawler {

        public static void discoverAddons(List<ApiCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
            java.util.Set<String> seenIds = new java.util.HashSet<>();
            for (ApiCatalogAddon a : collector) {
                if (a != null && a.getId() != null) seenIds.add(a.getId());
            }

            addBuiltinTraits(collector, seenIds);

            try {
                CompatGregtechTurbines.Rotors.discoverGTCEuRotors(collector);
                CompatGregtechHardware.Coils.discoverGTCEuCoils(collector);
                CompatGregtechHardware.Reflectors.discoverGTCEuReflectors(collector);
                com.gtceu.calcboard.CompatGregtechHatches.EnergyHatches.discoverGTCEuEnergyHatches(collector);
                com.gtceu.calcboard.CompatGregtechHatches.Hatches.discoverGTCEuHatches(collector);
                CompatGregtechHardware.Parallel.discoverGTCEuParallelHatches(collector);
                for (ApiCatalogAddon a : collector) {
                    if (a != null && a.getId() != null) seenIds.add(a.getId());
                }
            } catch (Throwable ignored) {}

            if (recipeOutputStacks != null) {
                for (ItemStack s : recipeOutputStacks) {
                    if (s == null || s.isEmpty()) continue;
                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.getItem());
                    if (id == null) continue;

                    ApiCatalogAddon rotor = CompatGregtechTurbines.Rotors.parseTurbineRotor(s, id);
                    if (rotor != null && seenIds.add(rotor.getId())) {
                        collector.add(rotor);
                    }
                    ApiCatalogAddon coil = CompatGregtechHardware.Coils.parseCoilBlock(s, id);
                    if (coil != null && seenIds.add(coil.getId())) {
                        collector.add(coil);
                    }
                    ApiCatalogAddon parallel = CompatGregtechHardware.Parallel.parseParallelHatch(s, id);
                    if (parallel != null && seenIds.add(parallel.getId())) {
                        collector.add(parallel);
                    }
                    ApiCatalogAddon energyHatch = com.gtceu.calcboard.CompatGregtechHatches.EnergyHatches.parseEnergyHatch(s, id);
                    if (energyHatch != null && seenIds.add(energyHatch.getId())) {
                        collector.add(energyHatch);
                    }
                    ApiCatalogAddon reflector = CompatGregtechHardware.Reflectors.parseReflectorItem(s, id);
                    if (reflector != null && seenIds.add(reflector.getId())) {
                        collector.add(reflector);
                    }
                }
            }

            if (ForgeRegistries.ITEMS != null) {
                Map<Item, ItemStack> nbtItemSamples = new HashMap<>();
                java.util.Set<Item> activeRecipeItems = new java.util.HashSet<>();
                collectRecipeOutputSamples(recipeOutputStacks, activeRecipeItems, nbtItemSamples);

                for (Item item : ForgeRegistries.ITEMS) {
                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                    if (id == null) continue;
                    String ns = id.getNamespace();
                    if (!ns.equals("gtceu") && !ns.equals("kubejs")) continue;

                    String path = id.getPath();
                    if (!path.contains("coil") && !path.contains("parallel") && !path.contains("hatch")
                            && !path.contains("rotor") && !path.contains("reflector") && !path.contains("maintenance")
                            && !path.contains("laser") && !path.contains("bus")) {
                        continue;
                    }

                    if (ApiCatalogCrawler.isItemDisabledOrHidden(item, activeRecipeItems)) {
                        continue;
                    }

                    ItemStack stack = nbtItemSamples.getOrDefault(item, new ItemStack(item));

                    ApiCatalogAddon coil = CompatGregtechHardware.Coils.parseCoilBlock(stack, id);
                    if (coil != null && seenIds.add(coil.getId())) {
                        collector.add(coil);
                        continue;
                    }

                    ApiCatalogAddon parallel = CompatGregtechHardware.Parallel.parseParallelHatch(stack, id);
                    if (parallel != null && seenIds.add(parallel.getId())) {
                        collector.add(parallel);
                        continue;
                    }

                    ApiCatalogAddon energyHatch = com.gtceu.calcboard.CompatGregtechHatches.EnergyHatches.parseEnergyHatch(stack, id);
                    if (energyHatch != null && seenIds.add(energyHatch.getId())) {
                        collector.add(energyHatch);
                        continue;
                    }

                    ApiCatalogAddon rotor = CompatGregtechTurbines.Rotors.parseTurbineRotor(stack, id);
                    if (rotor != null && seenIds.add(rotor.getId())) {
                        collector.add(rotor);
                        continue;
                    }

                    ApiCatalogAddon reflector = CompatGregtechHardware.Reflectors.parseReflectorItem(stack, id);
                    if (reflector != null && seenIds.add(reflector.getId())) {
                        collector.add(reflector);
                        continue;
                    }

                    if (isMaintenanceHatchItem(item, id)) {
                        collectMaintenanceHatches(stack, id, seenIds, collector);
                    }
                }
            }
        }

        private static void collectRecipeOutputSamples(Collection<ItemStack> recipeOutputStacks, Set<Item> activeRecipeItems, Map<Item, ItemStack> nbtItemSamples) {
            if (recipeOutputStacks == null) return;
            for (ItemStack s : recipeOutputStacks) {
                if (s == null || s.isEmpty()) continue;
                activeRecipeItems.add(s.getItem());
                if (s.hasTag()) {
                    nbtItemSamples.put(s.getItem(), s);
                }
            }
        }

        private static void collectMaintenanceHatches(ItemStack stack, ResourceLocation id, Set<String> seenIds, List<ApiCatalogAddon> collector) {
            List<ApiCatalogAddon> mAddons = parseMaintenanceHatches(stack, id);
            for (ApiCatalogAddon addon : mAddons) {
                if (addon != null && seenIds.add(addon.getId())) {
                    collector.add(addon);
                }
            }
        }

        public static boolean containsAddonId(List<ApiCatalogAddon> list, String id) {
            for (ApiCatalogAddon a : list) {
                if (a.getId().equals(id)) return true;
            }
            return false;
        }

        public static void addBuiltinTraits(List<ApiCatalogAddon> list) {
            addBuiltinTraits(list, null);
        }

        private static void tryAddTrait(List<ApiCatalogAddon> list, java.util.Set<String> seenIds, ApiCatalogAddon addon) {
            if (addon == null || addon.getId() == null) return;
            if (seenIds != null) {
                if (seenIds.add(addon.getId())) list.add(addon);
            } else if (!containsAddonId(list, addon.getId())) {
                list.add(addon);
            }
        }

        public static void addBuiltinTraits(List<ApiCatalogAddon> list, java.util.Set<String> seenIds) {
            ApiCatalogAddon boost = new ApiCatalogAddon("gtceu:throughput_boosting", "gui.gtcalcboard.addon.throughput_boosting", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "gui.gtcalcboard.addon.throughput_boosting.desc", null);
            boost.setParallelMultiplier(4);
            boost.setDurationMultiplier(1.6);
            boost.setEutMultiplier(0.95);
            boost.setPowerConstant(true);
            boost.setDiscoverySource("GTCEu / StarT Multiblock Trait Specification (Throughput Boosting)");
            tryAddTrait(list, seenIds, boost);

            ApiCatalogAddon batch = new ApiCatalogAddon("gtceu:batch_processing", "gui.gtcalcboard.addon.batch_processing", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "gui.gtcalcboard.addon.batch_processing.desc", null);
            batch.setParallelMultiplier(1);
            batch.setDurationMultiplier(1.0);
            batch.setEutMultiplier(1.0);
            batch.setDiscoverySource("GTCEu Multiblock Trait Specification");
            tryAddTrait(list, seenIds, batch);

            ApiCatalogAddon bulk4 = new ApiCatalogAddon("gtceu:bulk_processing_4_3", "gui.gtcalcboard.addon.bulk_processing_4_3", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "gui.gtcalcboard.addon.bulk_processing_4_3.desc", null);
            bulk4.setParallelMultiplier(4);
            bulk4.setDurationMultiplier(3.25);
            bulk4.setEutMultiplier(1.0);
            bulk4.setPowerConstant(true);
            bulk4.setDiscoverySource("GTCEu / StarT Multiblock Trait Specification (Bulk 4:3.25)");
            tryAddTrait(list, seenIds, bulk4);

            ApiCatalogAddon bulk8 = new ApiCatalogAddon("gtceu:bulk_processing_8_6", "gui.gtcalcboard.addon.bulk_processing_8_6", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "gui.gtcalcboard.addon.bulk_processing_8_6.desc", null);
            bulk8.setParallelMultiplier(8);
            bulk8.setDurationMultiplier(6.5);
            bulk8.setEutMultiplier(1.0);
            bulk8.setPowerConstant(true);
            bulk8.setDiscoverySource("GTCEu / StarT Multiblock Trait Specification (Bulk 8:6.5)");
            tryAddTrait(list, seenIds, bulk8);

            ApiCatalogAddon bulk = new ApiCatalogAddon("gtceu:bulk_processing", "gui.gtcalcboard.addon.bulk_processing", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "gui.gtcalcboard.addon.bulk_processing.desc", null);
            bulk.setParallelMultiplier(16);
            bulk.setDurationMultiplier(13.0);
            bulk.setEutMultiplier(1.0);
            bulk.setPowerConstant(true);
            bulk.setDiscoverySource("GTCEu / StarT Multiblock Trait Specification");
            tryAddTrait(list, seenIds, bulk);

            ApiCatalogAddon bulk32 = new ApiCatalogAddon("gtceu:bulk_processing_32_26", "gui.gtcalcboard.addon.bulk_processing_32_26", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "gui.gtcalcboard.addon.bulk_processing_32_26.desc", null);
            bulk32.setParallelMultiplier(32);
            bulk32.setDurationMultiplier(26.0);
            bulk32.setEutMultiplier(1.0);
            bulk32.setPowerConstant(true);
            bulk32.setDiscoverySource("GTCEu / StarT Multiblock Trait Specification (Bulk 32:26)");
            tryAddTrait(list, seenIds, bulk32);

            ApiCatalogAddon bulk64 = new ApiCatalogAddon("gtceu:bulk_processing_64_52", "gui.gtcalcboard.addon.bulk_processing_64_52", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "gui.gtcalcboard.addon.bulk_processing_64_52.desc", null);
            bulk64.setParallelMultiplier(64);
            bulk64.setDurationMultiplier(52.0);
            bulk64.setEutMultiplier(1.0);
            bulk64.setPowerConstant(true);
            bulk64.setDiscoverySource("GTCEu / StarT Multiblock Trait Specification (Bulk 64:52)");
            tryAddTrait(list, seenIds, bulk64);

            ApiCatalogAddon overpressure = new ApiCatalogAddon("gtceu:overpressure_autoclave", "gui.gtcalcboard.addon.overpressure_autoclave", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "gui.gtcalcboard.addon.overpressure_autoclave.desc", ResourceLocation.tryParse("gtceu:autoclave"));
            overpressure.setParallelMultiplier(8);
            overpressure.setDurationMultiplier(1.5);
            overpressure.setEutMultiplier(1.25);
            overpressure.setDiscoverySource("GTCEu Multiblock Trait Specification [gtceu:autoclave]");
            tryAddTrait(list, seenIds, overpressure);

            ApiCatalogAddon oxygenBoost = new ApiCatalogAddon("gtceu:oxygen_boost", "gui.gtcalcboard.addon.oxygen_boost", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "gui.gtcalcboard.addon.oxygen_boost.desc", CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
            oxygenBoost.setParallelMultiplier(2);
            oxygenBoost.setEutMultiplier(1.5);
            oxygenBoost.setDiscoverySource("GTCEu Large Combustion Engine Oxygen Boost Specification");
            tryAddTrait(list, seenIds, oxygenBoost);

            ApiCatalogAddon liquidOxygenBoost = new ApiCatalogAddon("gtceu:liquid_oxygen_boost", "gui.gtcalcboard.addon.liquid_oxygen_boost", ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "gui.gtcalcboard.addon.liquid_oxygen_boost.desc", CompatGregtechCombustion.EXTREME_COMBUSTION_ENGINE);
            liquidOxygenBoost.setParallelMultiplier(2);
            liquidOxygenBoost.setEutMultiplier(2.0);
            liquidOxygenBoost.setDiscoverySource("GTCEu Extreme Combustion Engine Liquid Oxygen Boost Specification");
            tryAddTrait(list, seenIds, liquidOxygenBoost);

            ApiCatalogAddon maint = new ApiCatalogAddon("gtceu:maintenance_hatch", "gui.gtcalcboard.addon.maintenance_hatch", ApiCatalogAddon.Category.MAINTENANCE, "gui.gtcalcboard.addon.maintenance_hatch.desc", ResourceLocation.tryParse("gtceu:maintenance_hatch"));
            maint.setDurationMultiplier(1.0);
            maint.setEutMultiplier(1.0);
            maint.setDiscoverySource("GTCEu Maintenance Hatch Specification");
            tryAddTrait(list, seenIds, maint);

            ApiCatalogAddon autoMaint = new ApiCatalogAddon("gtceu:auto_maintenance_hatch", "gui.gtcalcboard.addon.auto_maintenance_hatch", ApiCatalogAddon.Category.MAINTENANCE, "gui.gtcalcboard.addon.auto_maintenance_hatch.desc", ResourceLocation.tryParse("gtceu:auto_maintenance_hatch"));
            autoMaint.setDurationMultiplier(1.0);
            autoMaint.setEutMultiplier(1.0);
            autoMaint.setDiscoverySource("GTCEu Auto Maintenance Hatch Specification");
            tryAddTrait(list, seenIds, autoMaint);

            ApiCatalogAddon cleanMaint = new ApiCatalogAddon("gtceu:cleaning_maintenance_hatch", "gui.gtcalcboard.addon.cleaning_maintenance_hatch", ApiCatalogAddon.Category.MAINTENANCE, "gui.gtcalcboard.addon.cleaning_maintenance_hatch.desc", ResourceLocation.tryParse("gtceu:cleaning_maintenance_hatch"));
            cleanMaint.setDurationMultiplier(1.0);
            cleanMaint.setEutMultiplier(1.0);
            cleanMaint.setDiscoverySource("GTCEu Cleaning Maintenance Hatch Specification");
            tryAddTrait(list, seenIds, cleanMaint);

            ApiCatalogAddon cmhFast = new ApiCatalogAddon("gtceu:configurable_maintenance_hatch_fast", "gui.gtcalcboard.addon.configurable_maintenance_hatch_fast", ApiCatalogAddon.Category.MAINTENANCE, "gui.gtcalcboard.addon.configurable_maintenance_hatch_fast.desc", ResourceLocation.tryParse("gtceu:configurable_maintenance_hatch"));
            cmhFast.setDurationMultiplier(0.9);
            cmhFast.setEutMultiplier(1.0);
            cmhFast.setDiscoverySource("GTCEu Configurable Maintenance Hatch (Fast Mode)");
            tryAddTrait(list, seenIds, cmhFast);

            ApiCatalogAddon cmhEco = new ApiCatalogAddon("gtceu:configurable_maintenance_hatch_eco", "gui.gtcalcboard.addon.configurable_maintenance_hatch_eco", ApiCatalogAddon.Category.MAINTENANCE, "gui.gtcalcboard.addon.configurable_maintenance_hatch_eco.desc", ResourceLocation.tryParse("gtceu:configurable_maintenance_hatch"));
            cmhEco.setDurationMultiplier(1.1);
            cmhEco.setEutMultiplier(1.0);
            cmhEco.setDiscoverySource("GTCEu Configurable Maintenance Hatch (Eco Mode)");
            tryAddTrait(list, seenIds, cmhEco);

            // Register Muffler Hatches (LV ~ MAX)
            for (ApiModelTypes.Voltage tier : ApiModelTypes.Voltage.values()) {
                if (tier.ordinal() < ApiModelTypes.Voltage.LV.ordinal()) continue;
                String prefix = tier.getName().toLowerCase(Locale.ROOT);
                ResourceLocation mId = ResourceLocation.tryParse("gtceu:" + prefix + "_muffler_hatch");
                if (mId != null) {
                    String mName = tier.getName() + " Muffler Hatch";
                    ApiCatalogAddon muffler = new ApiCatalogAddon(
                        mId.toString(),
                        mName,
                        ApiCatalogAddon.Category.MAINTENANCE,
                        "gui.gtcalcboard.addon.muffler_hatch_desc",
                        mId
                    );
                    muffler.setDurationMultiplier(1.0);
                    muffler.setEutMultiplier(1.0);
                    muffler.setDiscoverySource("GTCEu Muffler Hatch Specification [" + tier.getName() + "]");
                    if (!containsAddonId(list, muffler.getId())) list.add(muffler);
                }
            }

            // Include Star Technology turbine boosting traits in catalog
            com.gtceu.calcboard.CompatStart.Crawler.addBuiltinStarTTraits(list);
        }

        public static boolean isMufflerHatchItem(Item item, ResourceLocation id) {
            if (item instanceof BlockItem bi) {
                Object def = com.gtceu.calcboard.CompatGregtechReflection.getBlockMachineDefinition(bi.getBlock());
                if (def != null) {
                    Class<?> mCls = com.gtceu.calcboard.CompatGregtechReflection.getMachineClass(def);
                    if (com.gtceu.calcboard.CompatGregtechReflection.isMufflerMachineClass(mCls)) {
                        return true;
                    }
                }
            }
            var stats = com.gtceu.calcboard.CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, id);
            return stats != null && stats.abilities() != null && stats.abilities().contains("MUFFLER");
        }

        public static boolean isMaintenanceHatchItem(Item item, ResourceLocation id) {
            if (isMufflerHatchItem(item, id)) {
                return true;
            }
            if (item instanceof BlockItem bi) {
                Object def = com.gtceu.calcboard.CompatGregtechReflection.getBlockMachineDefinition(bi.getBlock());
                if (def != null) {
                    Class<?> mCls = com.gtceu.calcboard.CompatGregtechReflection.getMachineClass(def);
                    if (com.gtceu.calcboard.CompatGregtechReflection.isMaintenanceMachineClass(mCls)) {
                        return true;
                    }
                }
            }
            return false;
        }

        public static boolean isConfigurableMaintenanceHatch(Item item) {
            if (item instanceof BlockItem bi) {
                Object def = com.gtceu.calcboard.CompatGregtechReflection.getBlockMachineDefinition(bi.getBlock());
                if (def != null) {
                    Class<?> mCls = com.gtceu.calcboard.CompatGregtechReflection.getMachineClass(def);
                    return com.gtceu.calcboard.CompatGregtechReflection.isConfigurableMaintenanceMachineClass(mCls);
                }
            }
            return false;
        }

        public static List<ApiCatalogAddon> parseMaintenanceHatches(ItemStack stack, ResourceLocation id) {
            List<ApiCatalogAddon> list = new ArrayList<>();

            if (isConfigurableMaintenanceHatch(stack.getItem())) {
                ApiCatalogAddon fast = new ApiCatalogAddon(id + "_fast",
                        Component.translatable("gui.gtcalcboard.addon.configurable_maintenance_hatch_fast").getString(),
                        ApiCatalogAddon.Category.MAINTENANCE,
                        Component.translatable("gui.gtcalcboard.addon.configurable_maintenance_hatch_fast.desc").getString(),
                        id);
                fast.setDurationMultiplier(0.9);
                fast.setEutMultiplier(1.0);
                fast.setItemStackSample(stack);
                fast.setDiscoverySource("GTCEu Configurable Maintenance Hatch Definition (Fast Mode) [" + id + "]");
                list.add(fast);

                ApiCatalogAddon eco = new ApiCatalogAddon(id + "_eco",
                        Component.translatable("gui.gtcalcboard.addon.configurable_maintenance_hatch_eco").getString(),
                        ApiCatalogAddon.Category.MAINTENANCE,
                        Component.translatable("gui.gtcalcboard.addon.configurable_maintenance_hatch_eco.desc").getString(),
                        id);
                eco.setDurationMultiplier(1.1);
                eco.setEutMultiplier(1.0);
                eco.setItemStackSample(stack);
                eco.setDiscoverySource("GTCEu Configurable Maintenance Hatch Definition (Eco Mode) [" + id + "]");
                list.add(eco);
            } else if (isMufflerHatchItem(stack.getItem(), id)) {
                String name = stack.getHoverName().getString();
                String desc = Component.translatable("gui.gtcalcboard.addon.muffler_hatch_desc").getString();
                ApiCatalogAddon addon = new ApiCatalogAddon(id.toString(), name.isEmpty() ? id.toString() : name, ApiCatalogAddon.Category.MAINTENANCE, desc, id);
                addon.setDurationMultiplier(1.0);
                addon.setEutMultiplier(1.0);
                addon.setItemStackSample(stack);
                addon.setDiscoverySource("GTCEu Muffler Hatch Definition [" + id + "]");
                list.add(addon);
            } else {
                String name = stack.getHoverName().getString();
                String desc = Component.translatable("gui.gtcalcboard.addon.maintenance_hatch_desc").getString();
                ApiCatalogAddon addon = new ApiCatalogAddon(id.toString(), name.isEmpty() ? id.toString() : name, ApiCatalogAddon.Category.MAINTENANCE, desc, id);
                addon.setDurationMultiplier(1.0);
                addon.setEutMultiplier(1.0);
                addon.setItemStackSample(stack);
                addon.setDiscoverySource("GTCEu Maintenance Hatch Definition [" + id + "]");
                list.add(addon);
            }

            return list;
        }
    }

    /**
     * Handles GTCEu machine addon compatibility, categories, installation lifecycles, and tooltips.
     * Delegated to CompatGregtechHatches.EnergyCalculator, CompatGregtechCombustion.Addon, and Lifecycle.
     */
    public static final class Compatibility {

        private Compatibility() {}

        public static final ResourceLocation DISTILLATION_TOWER_ID = ResourceLocation.tryParse("gtceu:distillation_tower");

        public static boolean isMufflerAddon(ApiCatalogAddon addon) {
            return CompatGregtechMachines.Muffler.isMufflerAddon(addon);
        }

        public static boolean isBulkProcessingAddon(ApiCatalogAddon addon) {
            if (addon == null || addon.getId() == null) return false;
            String id = addon.getId();
            return id.equals("gtceu:bulk_processing") || id.startsWith("gtceu:bulk_processing_");
        }

        private static boolean isMaintenanceAddonCompatible(ApiModelNode node, ApiCatalogAddon addon) {
            return CompatGregtechMachines.Muffler.isMaintenanceAddonCompatible(node, addon);
        }

        public static boolean isDistillationTower(ResourceLocation id) {
            return DISTILLATION_TOWER_ID != null && DISTILLATION_TOWER_ID.equals(id);
        }

        public static boolean isDistillationTower(ApiModelNode node) {
            if (node == null) return false;
            if (isDistillationTower(node.getMachineIcon())) return true;
            if (isDistillationTower(node.getMultiblockWorkstation())) return true;
            if (isDistillationTower(node.getRecipeCategoryId())) return true;
            return false;
        }

        public static boolean isSteamMultiblock(ApiModelNode node) {
            return ApiCatalogMultiblocks.isSteamMultiblock(node);
        }

        public static boolean supportsAddons(ApiModelNode node) {
            if (node == null || node.getEnergyType() == ApiModelTypes.Energy.NONE) return false;
            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                return node.isMultiblock();
            }
            if (CompatGregtechPower.isBoilerRecipe(node)) {
                return node.isMultiblock();
            }
            if (node.isTurbine()) {
                return node.isMultiblock();
            }
            return node.isMultiblock() || node.hasMultiblockOption() || node.canUseCoils() || node.isFusion() || node.getRequiredReflectorTier() > 0;
        }

        public static List<ApiCatalogAddon.Category> getApplicableAddonCategories(ApiModelNode node) {
            if (node == null) return List.of();

            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                if (node.isMultiblock()) {
                    List<ApiCatalogAddon.Category> cats = new ArrayList<>();
                    if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
                        cats.add(ApiCatalogAddon.Category.MCF_MODULE);
                    } else {
                        cats.add(ApiCatalogAddon.Category.MULTIBLOCK_TRAIT);
                    }
                    cats.add(ApiCatalogAddon.Category.MAINTENANCE);
                    cats.add(ApiCatalogAddon.Category.HATCH_BUS);
                    cats.add(ApiCatalogAddon.Category.CUSTOM);
                    return cats;
                }
                return List.of(ApiCatalogAddon.Category.CUSTOM);
            }

            if (CompatGregtechPower.isBoilerRecipe(node)) {
                if (node.isMultiblock()) {
                    List<ApiCatalogAddon.Category> cats = new ArrayList<>();
                    cats.add(ApiCatalogAddon.Category.MAINTENANCE);
                    cats.add(ApiCatalogAddon.Category.HATCH_BUS);
                    cats.add(ApiCatalogAddon.Category.CUSTOM);
                    return cats;
                }
                return List.of();
            }

            boolean isTurbine = node.isTurbine();
            boolean isFusion = com.gtceu.calcboard.CompatGregtechHardware.Fusion.isFusion(node);
            boolean isMb = node.isMultiblock() || node.hasMultiblockOption() || isFusion;

            if (isTurbine) {
                if (node.isMultiblock()) {
                    List<ApiCatalogAddon.Category> cats = new ArrayList<>();
                    cats.add(ApiCatalogAddon.Category.ROTOR);
                    cats.add(ApiCatalogAddon.Category.MAINTENANCE);
                    if (CompatGregtechTurbines.Plasma.isPlasmaTurbine(node)) {
                        cats.add(ApiCatalogAddon.Category.MULTIBLOCK_TRAIT);
                    }
                    cats.add(ApiCatalogAddon.Category.CUSTOM);
                    return cats;
                }
                return List.of();
            }

            if (isFusion) {
                List<ApiCatalogAddon.Category> cats = new ArrayList<>();
                cats.add(ApiCatalogAddon.Category.REFLECTOR);
                cats.add(ApiCatalogAddon.Category.ENERGY_HATCH);
                cats.add(ApiCatalogAddon.Category.PARALLEL);
                cats.add(ApiCatalogAddon.Category.MAINTENANCE);
                cats.add(ApiCatalogAddon.Category.CUSTOM);
                return cats;
            }

            if (node.getRecipeCategoryId() != null) {
                ApiCatalogCapabilities.Capability cap = ApiCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
                if (cap != null && cap != ApiCatalogCapabilities.Capability.DEFAULT) {
                    return cap.getActiveCategoriesForNode(node);
                }
            }

            if (isMb) {
                return resolveMultiblockApplicableCategories(node);
            }

            List<ApiCatalogAddon.Category> cats = new ArrayList<>();
            if (node.hasThreading()) {
                cats.add(ApiCatalogAddon.Category.THREADING);
            }
            cats.add(ApiCatalogAddon.Category.CUSTOM);
            return cats;
        }

        private static List<ApiCatalogAddon.Category> resolveMultiblockApplicableCategories(ApiModelNode node) {
            if (isSteamMultiblock(node)) {
                return List.of(ApiCatalogAddon.Category.HATCH_BUS, ApiCatalogAddon.Category.CUSTOM);
            }
            ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
            var def = mbId != null ? ApiCatalogParts.Structures.getStructure(mbId) : null;
            boolean isSteamMb = false;

            List<ApiCatalogAddon.Category> cats = new ArrayList<>();
            if (supportsMultiblockEnergyOrDynamoHatch(node, def, isSteamMb)) {
                cats.add(ApiCatalogAddon.Category.ENERGY_HATCH);
            }
            if (def == null || !def.allowedAbilities().isEmpty() || def.inputBusSlotCount() > 0 || def.outputBusSlotCount() > 0 || def.inputHatchSlotCount() > 0 || def.outputHatchSlotCount() > 0 || !node.getInputs().isEmpty() || !node.getOutputs().isEmpty() || node.isMultiblock()) {
                cats.add(ApiCatalogAddon.Category.HATCH_BUS);
            }
            boolean supportsCoil = !node.isGenerator()
                    && !com.gtceu.calcboard.CompatStart.HellForge.isHellForge(node)
                    && (ApiCatalogMultiblocks.isCoilMultiblock(mbId)
                    || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(mbId).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC
                    || node.getRecipeTemperature() > 0);
            if (supportsCoil) {
                cats.add(ApiCatalogAddon.Category.COIL);
            }
            boolean supportsPar = mbId != null
                    ? (ApiCatalogMultiblocks.supportsParallelHatch(mbId) || (def != null && def.supportsAbility("PARALLEL_HATCH")))
                    : ApiCatalogMultiblocks.supportsParallelHatch(null, node.getAvailableWorkstations());
            if (!isSteamMb && supportsPar) {
                cats.add(ApiCatalogAddon.Category.PARALLEL);
            }
            if (!isSteamMb && (def == null || def.supportsAbility("MAINTENANCE") || def.maintenanceSlotCount() > 0 || node.getEnergyType() != ApiModelTypes.Energy.NONE)) {
                cats.add(ApiCatalogAddon.Category.MAINTENANCE);
            }
            if (node.hasThreading()) {
                cats.add(ApiCatalogAddon.Category.THREADING);
            }
            cats.add(ApiCatalogAddon.Category.MULTIBLOCK_TRAIT);
            cats.add(ApiCatalogAddon.Category.CUSTOM);
            return cats;
        }

        public static boolean isAddonCompatible(ApiModelNode node, ApiCatalogAddon addon) {
            if (node == null || addon == null) return false;
            if (addon.getCategory().equals(ApiCatalogAddon.Category.CUSTOM)) return true;
            if (isSteamMultiblock(node)) {
                if (addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) {
                    return isHatchBusCompatible(node, addon);
                }
                return false;
            }

            if (CompatGregtechPower.isBoilerRecipe(node)) {
                if (!node.isMultiblock()) return false;
                return addon.getCategory() == ApiCatalogAddon.Category.MAINTENANCE || addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS;
            }

            if (CompatGregtechCombustion.isCombustionFamily(node)) {
                if (!node.isMultiblock()) return false;
                if (addon.getCategory() == ApiCatalogAddon.Category.MAINTENANCE || addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) return true;
                if (addon.getCategory() == ApiCatalogAddon.Category.MULTIBLOCK_TRAIT) {
                    return CompatGregtechCombustion.Addon.isCombustionBoostCompatible(node, addon);
                }
                return false;
            }

            if (node.isTurbine()) {
                if (!node.isMultiblock()) return false;
                if (addon.getCategory() == ApiCatalogAddon.Category.ROTOR || addon.getCategory() == ApiCatalogAddon.Category.MAINTENANCE || addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) return true;
                if (addon.getCategory() == ApiCatalogAddon.Category.MULTIBLOCK_TRAIT && CompatStart.Turbines.isStarTTrait(addon)) {
                    return CompatStart.Turbines.isCompatibleStarTTrait(node, addon);
                }
                return false;
            }

            boolean isGen = node.isGenerator();
            boolean isFusion = com.gtceu.calcboard.CompatGregtechHardware.Fusion.isFusion(node);

            if (addon.getCategory() == ApiCatalogAddon.Category.ROTOR) {
                return node.isTurbine() && node.isMultiblock();
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.REFLECTOR) {
                return isFusion;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.COIL) {
                if (isGen || !node.canUseCoils() || !node.isMultiblock()) return false;
                ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
                if (mbId != null) {
                    var def = ApiCatalogParts.Structures.getStructure(mbId);
                    if (def != null && def.coilSlotCount() == 0) return false;
                }
                return true;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.PARALLEL) {
                if (!node.isMultiblock()) return false;
                ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
                if (mbId != null) {
                    var def = ApiCatalogParts.Structures.getStructure(mbId);
                    return ApiCatalogMultiblocks.supportsParallelHatch(mbId) || (def != null && def.supportsAbility("PARALLEL_HATCH"));
                }
                return ApiCatalogMultiblocks.supportsParallelHatch(null, node.getAvailableWorkstations());
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.MAINTENANCE) {
                return isMaintenanceAddonCompatible(node, addon);
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH) {
                return isEnergyHatchCompatible(node, addon, isGen, isFusion);
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) {
                return isHatchBusCompatible(node, addon);
            }
            if (addon.getCategory().equals(ApiCatalogAddon.Category.THREADING)) {
                return node.hasThreading();
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.MULTIBLOCK_TRAIT) {
                return isMultiblockTraitCompatible(node, addon, isGen);
            }

            return true;
        }

        private static boolean supportsMultiblockEnergyOrDynamoHatch(ApiModelNode node, ApiCatalogParts.StructureDef def, boolean isSteamMb) {
            if (isSteamMb || node.getEnergyType() == ApiModelTypes.Energy.NONE || node.getEnergyType() == ApiModelTypes.Energy.KINETIC_SU) {
                return false;
            }
            if (node.isTurbine() || CompatGregtechCombustion.isCombustionFamily(node)) {
                return false;
            }
            if (def == null || def.energyHatchSlotCount() > 0 || def.allowedAbilities().isEmpty()) {
                return true;
            }
            if (node.isGenerator()) {
                return def.supportsAbility("OUTPUT_ENERGY")
                        || def.supportsAbility("SUBSTATION_OUTPUT_ENERGY")
                        || def.supportsAbility("OUTPUT_LASER")
                        || def.supportsAbility("LASER_SOURCE_HATCH");
            }
            return def.supportsAbility("INPUT_ENERGY")
                    || def.supportsAbility("SUBSTATION_INPUT_ENERGY")
                    || def.supportsAbility("INPUT_LASER")
                    || node.getEnergyType() != ApiModelTypes.Energy.NONE;
        }

        private static boolean isEnergyHatchCompatible(ApiModelNode node, ApiCatalogAddon addon, boolean isGen, boolean isFusion) {
            if (!node.isMultiblock() && !isFusion) return false;
            if (isGen && (node.isTurbine() || CompatGregtechCombustion.isCombustionFamily(node))) return false;
            if (addon instanceof EnergyHatch eh && eh.isDynamo() != isGen) {
                return false;
            }
            if (isFusion && addon instanceof EnergyHatch eh && eh.getTier() != node.getTargetTier()) {
                return false;
            }
            ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
            if (mbId == null) return true;
            ApiCatalogParts.StructureDef def = ApiCatalogParts.Structures.getStructure(mbId);
            if (def == null) return true;
            if (!matchesEnergyHatchAbilities(def, addon, node, mbId, isGen)) return false;
            if (def.energyHatchSlotCount() == 0 && ApiCatalogMultiblocks.isSteamMultiblock(mbId)) return false;
            return true;
        }

        private static boolean matchesEnergyHatchAbilities(ApiCatalogParts.StructureDef def, ApiCatalogAddon addon, ApiModelNode node, ResourceLocation mbId, boolean isGen) {
            if (addon instanceof EnergyHatch eh) {
                if (isGen) {
                    return matchesGeneratorDynamoAbilities(def, eh);
                }
                if (eh.isLaser()) {
                    return def.supportsAbility("INPUT_LASER") || def.allowedAbilities().isEmpty();
                }
                if (eh.isSubstation()) {
                    return def.supportsAbility("SUBSTATION_INPUT_ENERGY") || def.allowedAbilities().isEmpty();
                }
                if (def.supportsAbility("INPUT_ENERGY") || def.energyHatchSlotCount() > 0 || def.allowedAbilities().isEmpty()) {
                    return true;
                }
                boolean isSteam = (node.getSteamMode() != null && node.getSteamMode().isSteam()) || ApiCatalogMultiblocks.isSteamMultiblock(mbId);
                return !isSteam && node.getEnergyType() != ApiModelTypes.Energy.NONE && node.getEnergyType() != ApiModelTypes.Energy.KINETIC_SU;
            }
            if (def.allowedAbilities().isEmpty()) return true;
            if (isGen) {
                return def.supportsAbility("OUTPUT_ENERGY") || def.supportsAbility("OUTPUT_LASER") || def.supportsAbility("SUBSTATION_OUTPUT_ENERGY");
            }
            return def.supportsAbility("INPUT_ENERGY") || def.supportsAbility("INPUT_LASER") || def.supportsAbility("SUBSTATION_INPUT_ENERGY");
        }

        private static boolean matchesGeneratorDynamoAbilities(ApiCatalogParts.StructureDef def, EnergyHatch eh) {
            if (eh.isLaser()) {
                return def.supportsAbility("OUTPUT_LASER")
                        || def.supportsAbility("LASER_SOURCE_HATCH")
                        || def.allowedAbilities().isEmpty();
            }
            if (eh.isSubstation()) {
                return def.supportsAbility("SUBSTATION_OUTPUT_ENERGY")
                        || def.allowedAbilities().isEmpty();
            }
            return def.supportsAbility("OUTPUT_ENERGY")
                    || def.energyHatchSlotCount() > 0
                    || def.allowedAbilities().isEmpty();
        }

        private static boolean isHatchBusCompatible(ApiModelNode node, ApiCatalogAddon addon) {
            if (!node.isMultiblock()) return false;
            boolean isSteamMb = isSteamMultiblock(node);
            if (addon instanceof Hatch gh) {
                boolean isSteamHatch = gh.getAbilities().stream().anyMatch(a -> a.startsWith("STEAM"));
                if (isSteamMb && !isSteamHatch) return false;
                if (!isSteamMb && isSteamHatch) return false;
            } else if (isSteamMb) {
                return false;
            }
            ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
            if (mbId != null && !matchesHatchStructure(mbId, addon)) {
                return false;
            }
            if (isDistillationTower(node) && !isDistillationTowerHatchCompatible(addon)) {
                return false;
            }
            return true;
        }

        private static boolean matchesHatchStructure(ResourceLocation mbId, ApiCatalogAddon addon) {
            ApiCatalogParts.StructureDef def = ApiCatalogParts.Structures.getStructure(mbId);
            if (def == null) return true;
            if (addon.getItemIcon() != null && def.isCandidateBlock(addon.getItemIcon())) {
                return true;
            }
            if (def.allowedAbilities() == null || def.allowedAbilities().isEmpty()) {
                return true;
            }
            if (addon instanceof Hatch gh && !gh.getAbilities().isEmpty()) {
                return gh.getAbilities().stream().allMatch(def::supportsAbility);
            }
            return matchesHatchTypeAbilities(def, resolveHatchType(addon));
        }

        private static boolean matchesHatchTypeAbilities(ApiCatalogParts.StructureDef def, Hatch.HatchType type) {
            return switch (type) {
                case ITEM_INPUT -> def.supportsAbility("IMPORT_ITEMS") || def.supportsAbility("STEAM_IMPORT_ITEMS");
                case ITEM_OUTPUT -> def.supportsAbility("EXPORT_ITEMS") || def.supportsAbility("STEAM_EXPORT_ITEMS");
                case FLUID_INPUT -> def.supportsAbility("IMPORT_FLUIDS") || def.supportsAbility("STEAM_IMPORT_FLUIDS");
                case FLUID_OUTPUT -> def.supportsAbility("EXPORT_FLUIDS") || def.supportsAbility("STEAM_EXPORT_FLUIDS");
                case DUAL_INPUT -> def.supportsAbility("IMPORT_ITEMS") || def.supportsAbility("IMPORT_FLUIDS");
                case DUAL_OUTPUT -> def.supportsAbility("EXPORT_ITEMS") || def.supportsAbility("EXPORT_FLUIDS");
                default -> true;
            };
        }

        private static boolean isDistillationTowerHatchCompatible(ApiCatalogAddon addon) {
            if (addon instanceof Hatch h) {
                boolean isFluidOut = h.getHatchType() == Hatch.HatchType.FLUID_OUTPUT || h.getHatchType() == Hatch.HatchType.DUAL_OUTPUT;
                return !isFluidOut || h.getSlotCapacity() <= 1;
            }
            String path = addon.getId().toLowerCase(Locale.ROOT);
            boolean isMultiFluid = path.contains("4x") || path.contains("9x") || path.contains("16x") || path.contains("quadruple") || path.contains("nonuple") || path.contains("hexadecimal") || path.contains("multi_fluid");
            boolean isOutput = path.contains("output") || path.contains("export");
            return !(isMultiFluid && isOutput);
        }

        private static boolean isMultiblockTraitCompatible(ApiModelNode node, ApiCatalogAddon addon, boolean isGen) {
            if (!node.isMultiblock()) return false;
            if (CompatStart.Turbines.isStarTTrait(addon)) {
                return node.isTurbine() && CompatStart.Turbines.isCompatibleStarTTrait(node, addon);
            }
            if (node.isTurbine()) return false;
            if (addon.getId().equals("gtceu:batch_processing")) {
                ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
                boolean supportsBatch = mbId != null
                        ? ApiCatalogMultiblocks.supportsBatchMode(mbId)
                        : ApiCatalogMultiblocks.supportsBatchMode(null, node.getAvailableWorkstations());
                return !isGen && node.isMultiblock() && supportsBatch;
            }
            if (addon.getId().equals("gtceu:throughput_boosting")) {
                return !isGen && node.isMultiblock() && ApiCatalogMultiblocks.supportsThroughputBoosting(node.getMachineIcon());
            }
            if (isBulkProcessingAddon(addon)) {
                return !isGen && node.isMultiblock() && ApiCatalogMultiblocks.supportsBulkProcessing(node.getMachineIcon());
            }
            if (addon.getId().equals("gtceu:overpressure_autoclave")) {
                return !isGen && node.isMultiblock() && ApiCatalogMultiblocks.supportsOverpressure(node.getMachineIcon());
            }
            if (addon.getItemIcon() != null) {
                ResourceLocation target = addon.getItemIcon();
                if (node.getMachineIcon() != null && node.getMachineIcon().equals(target)) return true;
                if (node.getRecipeCategoryId() != null && node.getRecipeCategoryId().equals(target)) return true;
                return false;
            }
            return false;
        }

        public static boolean canInstallAddon(ApiModelNode node, ApiCatalogAddon addon) {
            if (node == null || addon == null) return false;
            if (addon.getCategory() == ApiCatalogAddon.Category.CUSTOM || addon.getCategory() == ApiCatalogAddon.Category.THERMAL_AUGMENT) {
                return true;
            }
            if (isDistillationTower(node) && !canInstallDistillationTowerHatch(node, addon)) {
                return false;
            }
            if (node.isMultiblock() && !canInstallMultiblockAddon(node, addon)) {
                return false;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.ROTOR && !node.isTurbine() && !ApiCatalogAddon.isTurbineMachine(node)) {
                return false;
            }
            return true;
        }

        private static boolean canInstallDistillationTowerHatch(ApiModelNode node, ApiCatalogAddon addon) {
            if (addon instanceof Hatch h) {
                boolean isFluidOut = h.getHatchType() == Hatch.HatchType.FLUID_OUTPUT || h.getHatchType() == Hatch.HatchType.DUAL_OUTPUT;
                if (!isFluidOut) return true;
                if (h.getSlotCapacity() > 1) return false;
                int reqFluidOut = (int) node.getOutputs().stream().filter(ApiModelRecipe.Stack::isFluid).count();
                long currentInstalled = node.getAddons().stream()
                        .filter(a -> a instanceof Hatch gh && (gh.getHatchType() == Hatch.HatchType.FLUID_OUTPUT || gh.getHatchType() == Hatch.HatchType.DUAL_OUTPUT))
                        .count();
                return reqFluidOut == 0 || currentInstalled < reqFluidOut;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) {
                String path = addon.getId().toLowerCase(Locale.ROOT);
                boolean isMulti = path.contains("4x") || path.contains("9x") || path.contains("16x") || path.contains("quadruple") || path.contains("nonuple") || path.contains("hexadecimal") || path.contains("multi_fluid");
                boolean isOut = path.contains("output") || path.contains("export");
                if (isMulti && isOut) return false;
            }
            return true;
        }

        private static boolean canInstallMultiblockAddon(ApiModelNode node, ApiCatalogAddon addon) {
            ResourceLocation mbWs = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
            if (mbWs == null) return true;
            ApiCatalogParts.StructureDef def = ApiCatalogParts.Structures.getStructure(mbWs);
            if (def == null) return true;
            if (addon.getCategory() == ApiCatalogAddon.Category.COIL && def.coilSlotCount() == 0 && !ApiCatalogMultiblocks.isCoilMultiblock(mbWs)) return false;
            if (addon.getCategory() == ApiCatalogAddon.Category.MAINTENANCE && def.maintenanceSlotCount() == 0 && !def.supportsAbility("MAINTENANCE") && def.allowedAbilities() != null && !def.allowedAbilities().isEmpty()) return false;
            if (addon.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH && def.energyHatchSlotCount() == 0
                    && !def.supportsAbility("INPUT_ENERGY") && !def.supportsAbility("SUBSTATION_INPUT_ENERGY")
                    && !def.supportsAbility("OUTPUT_ENERGY") && !def.supportsAbility("SUBSTATION_OUTPUT_ENERGY")
                    && !def.supportsAbility("OUTPUT_LASER") && ApiCatalogMultiblocks.isSteamMultiblock(mbWs)) return false;
            if (addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS && !isHatchBusCompatible(node, addon)) return false;
            return true;
        }

        public static Hatch.HatchType resolveHatchType(ApiCatalogAddon addon) {
            if (addon instanceof Hatch gh) {
                return gh.getHatchType();
            }
            if (addon == null || addon.getId() == null) return Hatch.HatchType.ITEM_INPUT;
            String idStr = addon.getId().toLowerCase(Locale.ROOT);
            if (idStr.contains("me_pattern_provider") || idStr.contains("pattern_provider")) return Hatch.HatchType.ME_PATTERN_PROVIDER;
            if (idStr.contains("dual_input") || idStr.contains("stocking_input") || idStr.contains("stocking_bus")) return Hatch.HatchType.DUAL_INPUT;
            if (idStr.contains("dual_output")) return Hatch.HatchType.DUAL_OUTPUT;
            if (idStr.contains("input_hatch") || idStr.contains("fluid_import") || idStr.contains("multi_fluid_input")) return Hatch.HatchType.FLUID_INPUT;
            if (idStr.contains("output_hatch") || idStr.contains("fluid_export") || idStr.contains("multi_fluid_output")) return Hatch.HatchType.FLUID_OUTPUT;
            if (idStr.contains("input_bus") || idStr.contains("import_bus") || idStr.contains("item_import")) return Hatch.HatchType.ITEM_INPUT;
            if (idStr.contains("output_bus") || idStr.contains("export_bus") || idStr.contains("item_export")) return Hatch.HatchType.ITEM_OUTPUT;
            return Hatch.HatchType.ITEM_INPUT;
        }

        public static ResourceLocation getPreferredMultiblockWorkstation(ApiModelNode node, List<ResourceLocation> availableWorkstations) {
            return CompatGregtechMachines.WorkstationSelector.getPreferredMultiblockWorkstation(node, availableWorkstations);
        }

        public static void onAddonInstalled(ApiModelNode node, ApiCatalogAddon addon) {
            Lifecycle.onAddonInstalled(node, addon);
        }

        public static void onAddonRemoved(ApiModelNode node, ApiCatalogAddon addon) {
            Lifecycle.onAddonRemoved(node, addon);
        }

        public static boolean isCombustionBoostAddon(ApiCatalogAddon addon) {
            return CompatGregtechCombustion.Addon.isCombustionBoostAddon(addon);
        }

        public static boolean isCoolantAddon(ApiCatalogAddon addon) {
            return CompatGregtechCombustion.Addon.isCoolantAddon(addon);
        }

        public static boolean isOxidizerAddon(ApiCatalogAddon addon) {
            return CompatGregtechCombustion.Addon.isOxidizerAddon(addon);
        }

        public static int getMaxAllowedEnergyHatches(ApiModelNode node) {
            return CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node);
        }

        public static ApiModelTypes.Voltage getPrimaryEnergyHatchTier(ApiModelNode node) {
            return CompatGregtechHatches.EnergyCalculator.getPrimaryEnergyHatchTier(node);
        }

        public static boolean requiresEnergyHatch(ApiModelNode node) {
            return CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node);
        }

        public static void updateNodeTierFromEnergyHatches(ApiModelNode node) {
            CompatGregtechHatches.EnergyCalculator.updateNodeTierFromEnergyHatches(node);
        }

        public static long getMaxEUtCapacity(ApiModelNode node) {
            return CompatGregtechHatches.EnergyCalculator.getMaxEUtCapacity(node);
        }

        public static long getOverclockVoltage(ApiModelNode node) {
            return CompatGregtechHatches.EnergyCalculator.getOverclockVoltage(node);
        }

        public static boolean hasEnergyHatch(ApiModelNode node) {
            return CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node);
        }

        public static void buildAddonTooltip(ApiModelNode node, ApiCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
            if (addon == null || tooltip == null) return;
        }
    }

    /**
     * Handles installation and removal lifecycles of GTCEu machine addons.
     */
    public static final class Lifecycle {

        private Lifecycle() {}

        public static void onAddonInstalled(ApiModelNode node, ApiCatalogAddon addon) {
            if (node == null || addon == null) return;
            if (!node.isMultiblock() && addon.getCategory() != ApiCatalogAddon.Category.CUSTOM && addon.getCategory() != ApiCatalogAddon.Category.THERMAL_AUGMENT) {
                node.setMultiblock(true);
                ResourceLocation mbWs = node.getMultiblockWorkstation();
                if (mbWs != null) {
                    node.setMachineIcon(mbWs);
                }
            }
            applyAddonInstallation(node, addon);
            node.markOverclockDirty();
        }

        private static void applyAddonInstallation(ApiModelNode node, ApiCatalogAddon addon) {
            if (addon.getCategory() == ApiCatalogAddon.Category.THERMAL_AUGMENT) {
                if (addon.isThermalUpgradeKit()) {
                    node.getAddons().removeIf(a -> a.getCategory() == ApiCatalogAddon.Category.THERMAL_AUGMENT && a.isThermalUpgradeKit());
                }
                node.getAddons().add(addon);
                return;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.ROTOR) {
                node.getAddons().removeIf(a -> a.getCategory() == ApiCatalogAddon.Category.ROTOR);
                int eff = (int) Math.round(addon.getDurationMultiplier() * 100.0);
                int power = addon.getRotorPower() > 0 ? addon.getRotorPower() : 100;
                node.setRotorEfficiency(eff);
                node.setRotorPower(power);
                node.setRotorName(addon.getName());
                node.getAddons().add(addon);
                CompatGregtechTurbines.Physics.autoCalculateTurbineParallel(node);
                return;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.COIL) {
                node.getAddons().removeIf(a -> a.getCategory() == ApiCatalogAddon.Category.COIL);
                ApiCatalogAddon tailored = addon.forMachine(node);
                node.getAddons().add(tailored);
                return;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.REFLECTOR) {
                node.getAddons().removeIf(a -> a.getCategory() == ApiCatalogAddon.Category.REFLECTOR);
                node.getAddons().add(addon);
                return;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.MAINTENANCE) {
                if (Compatibility.isMufflerAddon(addon)) {
                    node.getAddons().removeIf(Compatibility::isMufflerAddon);
                } else {
                    node.getAddons().removeIf(a -> a.getCategory() == ApiCatalogAddon.Category.MAINTENANCE && !Compatibility.isMufflerAddon(a));
                }
                node.getAddons().add(addon);
                return;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.PARALLEL) {
                node.getAddons().removeIf(a -> a.getCategory() == ApiCatalogAddon.Category.PARALLEL);
                node.getAddons().add(addon);
                node.setCustomParallel(0);
                return;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH) {
                int maxHatches = CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node);
                List<ApiCatalogAddon> existing = new ArrayList<>();
                for (ApiCatalogAddon a : node.getAddons()) {
                    if (a.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH) {
                        existing.add(a);
                    }
                }
                while (existing.size() >= maxHatches && !existing.isEmpty()) {
                    node.getAddons().remove(existing.remove(0));
                }
                node.getAddons().add(addon);
                CompatGregtechHatches.EnergyCalculator.updateNodeTierFromEnergyHatches(node);
                return;
            }
            if (CompatGregtechCombustion.Addon.isCombustionBoostAddon(addon)) {
                CompatGregtechCombustion.Addon.applyCombustionBoostInstallation(node, addon);
                node.getAddons().add(addon);
                CompatGregtechCombustion.syncCombustionInputs(node);
                return;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.MULTIBLOCK_TRAIT) {
                if (Compatibility.isBulkProcessingAddon(addon)) {
                    node.getAddons().removeIf(Compatibility::isBulkProcessingAddon);
                } else {
                    node.getAddons().removeIf(a -> a.getId().equals(addon.getId()));
                }
                node.getAddons().add(addon);
                return;
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.HATCH_BUS) {
                node.getAddons().add(addon);
                return;
            }
            node.getAddons().removeIf(a -> a.getId().equals(addon.getId()));
            node.getAddons().add(addon);
        }

        public static void onAddonRemoved(ApiModelNode node, ApiCatalogAddon addon) {
            if (node == null || addon == null) return;
            if (addon.getCategory() == ApiCatalogAddon.Category.PARALLEL) {
                node.setCustomParallel(0);
                com.gtceu.calcboard.ApiModelNodeLogic.HardwareSync.clampParallel(node);
            } else if (addon.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH) {
                CompatGregtechHatches.EnergyCalculator.updateNodeTierFromEnergyHatches(node);
                if (CompatGregtechTurbines.isTurbine(node)) {
                    List<EnergyHatch> remaining = node.getAddons().stream()
                            .filter(a -> a instanceof EnergyHatch)
                            .map(a -> (EnergyHatch) a)
                            .toList();
                    if (!remaining.isEmpty()) {
                        CompatGregtechTurbines.setDynamoTier(node, remaining.get(0).getTier());
                        int totalAmps = remaining.stream().mapToInt(EnergyHatch::getAmperage).sum();
                        CompatGregtechTurbines.setDynamoAmperage(node, totalAmps);
                    } else {
                        CompatGregtechTurbines.setDynamoTier(node, node.getTargetTier() != null ? node.getTargetTier() : ApiModelTypes.Voltage.EV);
                        CompatGregtechTurbines.setDynamoAmperage(node, 1);
                    }
                }
            } else if (addon.getCategory() == ApiCatalogAddon.Category.ROTOR) {
                node.getAddons().removeIf(a -> a.getCategory() == ApiCatalogAddon.Category.ROTOR);
                node.setRotorEfficiency(100);
                node.setRotorPower(100);
                CompatGregtechTurbines.Physics.autoCalculateTurbineParallel(node);
            } else if (addon.getCategory() == ApiCatalogAddon.Category.MULTIBLOCK_TRAIT) {
                node.getAddons().removeIf(a -> a.getId().equals(addon.getId()));
                if (CompatGregtechCombustion.Addon.isCombustionBoostAddon(addon)) {
                    CompatGregtechCombustion.Addon.applyCombustionBoostRemoval(node, addon);
                }
                com.gtceu.calcboard.ApiModelNodeLogic.HardwareSync.clampParallel(node);
            }
            node.markOverclockDirty();
        }
    }
}
