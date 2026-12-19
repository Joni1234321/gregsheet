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

/**
 * Singleton manager for category-level default machine configuration presets.
 * Handles storage, retrieval, NBT serialization, and automatic application to new RecipeNodes.
 */
public class CoreModelPresets {

    private static final CoreModelPresets INSTANCE = new CoreModelPresets();

    private final Map<ResourceLocation, Preset> presets = new LinkedHashMap<>();

    private CoreModelPresets() {}

    public static CoreModelPresets getInstance() {
        return INSTANCE;
    }

    public synchronized Preset getPreset(ResourceLocation categoryId) {
        if (categoryId == null) return null;
        return presets.get(categoryId);
    }

    public synchronized boolean hasPreset(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        return presets.containsKey(categoryId);
    }

    public synchronized void setPreset(Preset preset) {
        if (preset == null || preset.getCategoryId() == null) return;
        presets.put(preset.getCategoryId(), preset);
    }

    public synchronized boolean removePreset(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        return presets.remove(categoryId) != null;
    }

    public synchronized void clearAll() {
        presets.clear();
    }

    public synchronized Map<ResourceLocation, Preset> getAllPresets() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(presets));
    }

    public synchronized boolean applyPresetIfPresent(CoreModelNode node) {
        if (node == null) return false;
        ResourceLocation catId = node.getRecipeCategoryId();
        if (catId == null) {
            catId = node.getMachineIcon();
        }
        if (catId != null && presets.containsKey(catId)) {
            presets.get(catId).applyTo(node);
            return true;
        }
        return false;
    }

    public synchronized CompoundTag serializeNBT() {
        CompoundTag root = new CompoundTag();
        ListTag list = new ListTag();
        for (Preset preset : presets.values()) {
            if (preset != null) {
                list.add(preset.serializeNBT());
            }
        }
        root.put("presets", list);
        return root;
    }

    public synchronized void deserializeNBT(CompoundTag root) {
        presets.clear();
        if (root == null || !root.contains("presets", Tag.TAG_LIST)) return;

        ListTag list = root.getList("presets", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            Preset preset = Preset.deserializeNBT(list.getCompound(i));
            if (preset != null && preset.getCategoryId() != null) {
                presets.put(preset.getCategoryId(), preset);
            }
        }
    }

    /**
     * Domain entity representing a machine default configuration preset for a specific recipe category.
     * Encapsulates machine icon, multiblock structure state, voltage tier, parallel factor, overclock mode,
     * steam mode, active hardware addons/hatches, and extensible node properties.
     */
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
            if (node == null) return null;
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId == null) {
                catId = node.getMachineIcon();
            }
            if (catId == null) return null;

            Preset preset = new Preset(catId);
            preset.setMachineIcon(node.getMachineIcon());
            preset.setMultiblock(node.isMultiblock());
            preset.setTargetTier(node.getTargetTier());
            preset.setParallel(node.getParallel());
            preset.setOverclockMode(node.getOverclockMode());
            preset.setSteamMode(node.getSteamMode());

            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon != null) {
                    preset.getAddons().add(addon.copy());
                }
            }
            preset.getProperties().copyFrom(node.getProperties());
            return preset;
        }

        public void applyTo(CoreModelNode node) {
            if (node == null) return;

            // 1. Multiblock Mode
            if (this.isMultiblock) {
                if (node.hasMultiblockOption()) {
                    node.setMultiblock(true);
                }
            } else {
                node.setMultiblock(false);
            }

            // 2. Machine Icon
            if (this.machineIcon != null) {
                node.setMachineIcon(this.machineIcon);
                if (!node.getAvailableWorkstations().contains(this.machineIcon)) {
                    node.getAvailableWorkstations().add(0, this.machineIcon);
                }
            }

            // 3. Target Tier (safely preserve minimum recipe requirements)
            if (this.targetTier != null) {
                CoreModelTypes.Voltage recTier = node.getRecipeTier() != null ? node.getRecipeTier() : CoreModelTypes.Voltage.ULV;
                CoreModelTypes.Voltage effectiveTier = (recTier.compareTo(this.targetTier) > 0) ? recTier : this.targetTier;
                node.setTargetTier(effectiveTier);
            }

            // 4. Parallel & Overclock Mode
            node.setCustomParallel(0);
            if (this.parallel > 1) {
                node.setParallel(this.parallel);
            }
            if (this.overclockMode != null) {
                node.setOverclockMode(this.overclockMode);
            }
            if (this.steamMode != null && this.steamMode.isSteam()) {
                node.setSteamMode(this.steamMode);
            }

            // 5. Addons
            node.clearAddons();
            for (CoreCatalogAddon a : this.addons) {
                if (a != null) {
                    node.addAddon(a.copy());
                }
            }

            // 6. Properties & Threading
            node.getProperties().copyFrom(this.properties);

            // 7. Post-processing physics
            node.autoCalculateTurbineParallel();
        }

        public ResourceLocation getCategoryId() {
            return categoryId;
        }

        public ResourceLocation getMachineIcon() {
            return machineIcon;
        }

        public void setMachineIcon(ResourceLocation machineIcon) {
            this.machineIcon = machineIcon;
        }

        public boolean isMultiblock() {
            return isMultiblock;
        }

        public void setMultiblock(boolean multiblock) {
            isMultiblock = multiblock;
        }

        public CoreModelTypes.Voltage getTargetTier() {
            return targetTier;
        }

        public void setTargetTier(CoreModelTypes.Voltage targetTier) {
            this.targetTier = targetTier != null ? targetTier : CoreModelTypes.Voltage.ULV;
        }

        public int getParallel() {
            return parallel;
        }

        public void setParallel(int parallel) {
            this.parallel = Math.max(1, parallel);
        }

        public CoreModelTypes.Overclock getOverclockMode() {
            return overclockMode;
        }

        public void setOverclockMode(CoreModelTypes.Overclock overclockMode) {
            this.overclockMode = overclockMode != null ? overclockMode : CoreModelTypes.Overclock.STANDARD;
        }

        public CoreModelTypes.SteamMode getSteamMode() {
            return steamMode;
        }

        public void setSteamMode(CoreModelTypes.SteamMode steamMode) {
            this.steamMode = steamMode != null ? steamMode : CoreModelTypes.SteamMode.NONE;
        }

        public List<CoreCatalogAddon> getAddons() {
            return addons;
        }

        public CoreModelProps.Store getProperties() {
            return properties;
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("categoryId", categoryId.toString());
            if (machineIcon != null) {
                tag.putString("machineIcon", machineIcon.toString());
            }
            tag.putBoolean("isMultiblock", isMultiblock);
            if (targetTier != null) {
                tag.putString("targetTier", targetTier.name());
            }
            tag.putInt("parallel", parallel);
            if (overclockMode != null) {
                tag.putString("overclockMode", overclockMode.name());
            }
            if (steamMode != null && steamMode.isSteam()) {
                tag.putString("steamMode", steamMode.name());
            }

            if (!addons.isEmpty()) {
                ListTag addonList = new ListTag();
                for (CoreCatalogAddon a : addons) {
                    if (a != null) {
                        addonList.add(a.serializeNBT());
                    }
                }
                tag.put("addons", addonList);
            }

            CompoundTag propTag = properties.serializeNBT();
            if (!propTag.isEmpty()) {
                tag.put("properties", propTag);
            }

            return tag;
        }

        public static Preset deserializeNBT(CompoundTag tag) {
            if (tag == null || !tag.contains("categoryId")) return null;

            ResourceLocation catId = ResourceLocation.tryParse(tag.getString("categoryId"));
            if (catId == null) return null;

            Preset preset = new Preset(catId);
            if (tag.contains("machineIcon")) {
                preset.setMachineIcon(ResourceLocation.tryParse(tag.getString("machineIcon")));
            }
            if (tag.contains("isMultiblock")) {
                preset.setMultiblock(tag.getBoolean("isMultiblock"));
            }
            if (tag.contains("targetTier")) {
                try {
                    preset.setTargetTier(CoreModelTypes.Voltage.valueOf(tag.getString("targetTier")));
                } catch (Exception ignored) {}
            }
            if (tag.contains("parallel")) {
                preset.setParallel(tag.getInt("parallel"));
            }
            if (tag.contains("overclockMode")) {
                try {
                    preset.setOverclockMode(CoreModelTypes.Overclock.valueOf(tag.getString("overclockMode")));
                } catch (Exception ignored) {}
            }
            if (tag.contains("steamMode")) {
                try {
                    preset.setSteamMode(CoreModelTypes.SteamMode.valueOf(tag.getString("steamMode")));
                } catch (Exception ignored) {}
            }

            if (tag.contains("addons", Tag.TAG_LIST)) {
                ListTag addonList = tag.getList("addons", Tag.TAG_COMPOUND);
                for (int i = 0; i < addonList.size(); i++) {
                    CoreCatalogAddon a = CoreCatalogAddon.deserializeNBT(addonList.getCompound(i));
                    if (a != null) {
                        preset.getAddons().add(a);
                    }
                }
            }

            if (tag.contains("properties", Tag.TAG_COMPOUND)) {
                preset.getProperties().deserializeNBT(tag.getCompound("properties"));
            } else if (tag.contains("threadingJson")) {
                CompoundTag legacyProps = new CompoundTag();
                legacyProps.putString("threadingJson", tag.getString("threadingJson"));
                preset.getProperties().deserializeNBT(legacyProps);
            }

            return preset;
        }
    }
}
