package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

/** Default machine settings per recipe category, applied to new machines of that category. */
public class CoreModelPresets {

    private static final CoreModelPresets INSTANCE = new CoreModelPresets();

    // A null category is never stored, so lookups with null simply miss.
    private final Map<ResourceLocation, Preset> presets = new LinkedHashMap<>();

    private CoreModelPresets() {}

    public static CoreModelPresets getInstance() {
        return INSTANCE;
    }

    public synchronized Preset getPreset(ResourceLocation categoryId) {
        return presets.get(categoryId);
    }

    public synchronized boolean hasPreset(ResourceLocation categoryId) {
        return presets.containsKey(categoryId);
    }

    public synchronized void setPreset(Preset preset) {
        if (preset != null) presets.put(preset.categoryId, preset);
    }

    public synchronized boolean removePreset(ResourceLocation categoryId) {
        return presets.remove(categoryId) != null;
    }

    public synchronized void clearAll() {
        presets.clear();
    }

    public synchronized Map<ResourceLocation, Preset> getAllPresets() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(presets));
    }

    public synchronized boolean applyPresetIfPresent(CoreModelNode node) {
        Preset preset = presets.get(categoryOf(node));
        if (preset == null) return false;
        preset.applyTo(node);
        return true;
    }

    private static ResourceLocation categoryOf(CoreModelNode node) {
        return node.getRecipeCategoryId() != null ? node.getRecipeCategoryId() : node.getMachineIcon();
    }

    public synchronized CompoundTag serializeNBT() {
        ListTag list = new ListTag();
        for (Preset preset : presets.values()) list.add(preset.serializeNBT());
        CompoundTag root = new CompoundTag();
        root.put("presets", list);
        return root;
    }

    public synchronized void deserializeNBT(CompoundTag root) {
        presets.clear();
        if (root == null || !root.contains("presets", Tag.TAG_LIST)) return;
        ListTag list = root.getList("presets", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) setPreset(Preset.deserializeNBT(list.getCompound(i)));
    }

    /** One category's defaults: machine, multiblock, tier, parallel, overclock, steam mode, addons and extra properties. */
    public static class Preset {

        private final ResourceLocation categoryId;
        private ResourceLocation machineIcon;
        private boolean isMultiblock = false;
        private CoreModelTypes.Voltage targetTier = CoreModelTypes.Voltage.ULV;
        private int parallel = 1;
        private CoreModelTypes.Overclock overclockMode = CoreModelTypes.Overclock.STANDARD;
        private CoreModelTypes.SteamMode steamMode = CoreModelTypes.SteamMode.NONE;
        private final List<CoreCatalogAddon> addons = new ArrayList<>();
        private final CoreModelProps.Store properties = new CoreModelProps.Store();

        public Preset(ResourceLocation categoryId) {
            this.categoryId = Objects.requireNonNull(categoryId, "categoryId cannot be null");
        }

        public static Preset fromNode(CoreModelNode node) {
            ResourceLocation catId = categoryOf(node);
            if (catId == null) return null;
            Preset preset = new Preset(catId);
            preset.machineIcon = node.getMachineIcon();
            preset.isMultiblock = node.isMultiblock();
            preset.targetTier = Objects.requireNonNullElse(node.getTargetTier(), CoreModelTypes.Voltage.ULV);
            preset.parallel = Math.max(1, node.getParallel());
            preset.overclockMode = Objects.requireNonNullElse(node.getOverclockMode(), CoreModelTypes.Overclock.STANDARD);
            preset.steamMode = Objects.requireNonNullElse(node.getSteamMode(), CoreModelTypes.SteamMode.NONE);
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon != null) preset.addons.add(addon.copy());
            }
            preset.properties.copyFrom(node.getProperties());
            return preset;
        }

        public void applyTo(CoreModelNode node) {
            if (!isMultiblock) node.setMultiblock(false);
            else if (node.hasMultiblockOption()) node.setMultiblock(true);
            if (machineIcon != null) {
                node.setMachineIcon(machineIcon);
                if (!node.getAvailableWorkstations().contains(machineIcon)) node.getAvailableWorkstations().add(0, machineIcon);
            }
            // Never below what the recipe needs.
            CoreModelTypes.Voltage recTier = node.getRecipeTier();
            node.setTargetTier(recTier.compareTo(targetTier) > 0 ? recTier : targetTier);
            node.setCustomParallel(0);
            if (parallel > 1) node.setParallel(parallel);
            node.setOverclockMode(overclockMode);
            if (steamMode.isSteam()) node.setSteamMode(steamMode);
            node.clearAddons();
            for (CoreCatalogAddon a : addons) node.addAddon(a.copy());
            node.getProperties().copyFrom(properties);
            node.autoCalculateTurbineParallel();
        }

        public ResourceLocation getMachineIcon() {
            return machineIcon;
        }

        public boolean isMultiblock() {
            return isMultiblock;
        }

        public CoreModelTypes.Voltage getTargetTier() {
            return targetTier;
        }

        public int getParallel() {
            return parallel;
        }

        public List<CoreCatalogAddon> getAddons() {
            return addons;
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("categoryId", categoryId.toString());
            if (machineIcon != null) tag.putString("machineIcon", machineIcon.toString());
            tag.putBoolean("isMultiblock", isMultiblock);
            tag.putString("targetTier", targetTier.name());
            tag.putInt("parallel", parallel);
            tag.putString("overclockMode", overclockMode.name());
            if (steamMode.isSteam()) tag.putString("steamMode", steamMode.name());
            if (!addons.isEmpty()) {
                ListTag addonList = new ListTag();
                for (CoreCatalogAddon a : addons) addonList.add(a.serializeNBT());
                tag.put("addons", addonList);
            }
            CompoundTag propTag = properties.serializeNBT();
            if (!propTag.isEmpty()) tag.put("properties", propTag);
            return tag;
        }

        public static Preset deserializeNBT(CompoundTag tag) {
            if (!tag.contains("categoryId")) return null;
            ResourceLocation catId = ResourceLocation.tryParse(tag.getString("categoryId"));
            if (catId == null) return null;
            Preset preset = new Preset(catId);
            if (tag.contains("machineIcon")) preset.machineIcon = ResourceLocation.tryParse(tag.getString("machineIcon"));
            preset.isMultiblock = tag.getBoolean("isMultiblock");
            preset.targetTier = readEnum(tag, "targetTier", CoreModelTypes.Voltage.class, preset.targetTier);
            if (tag.contains("parallel")) preset.parallel = Math.max(1, tag.getInt("parallel"));
            preset.overclockMode = readEnum(tag, "overclockMode", CoreModelTypes.Overclock.class, preset.overclockMode);
            preset.steamMode = readEnum(tag, "steamMode", CoreModelTypes.SteamMode.class, preset.steamMode);
            if (tag.contains("addons", Tag.TAG_LIST)) {
                ListTag addonList = tag.getList("addons", Tag.TAG_COMPOUND);
                for (int i = 0; i < addonList.size(); i++) {
                    CoreCatalogAddon a = CoreCatalogAddon.deserializeNBT(addonList.getCompound(i));
                    if (a != null) preset.addons.add(a);
                }
            }
            if (tag.contains("properties", Tag.TAG_COMPOUND)) {
                preset.properties.deserializeNBT(tag.getCompound("properties"));
            } else if (tag.contains("threadingJson")) {
                CompoundTag legacyProps = new CompoundTag();
                legacyProps.putString("threadingJson", tag.getString("threadingJson"));
                preset.properties.deserializeNBT(legacyProps);
            }
            return preset;
        }

        /** A missing or unknown name keeps {@code current}. */
        private static <E extends Enum<E>> E readEnum(CompoundTag tag, String key, Class<E> type, E current) {
            if (!tag.contains(key)) return current;
            try {
                return Enum.valueOf(type, tag.getString(key));
            } catch (IllegalArgumentException ignored) {
                return current;
            }
        }
    }
}
