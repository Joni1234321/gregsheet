package com.gtceu.calcboard;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Hardware addon, trait, upgrade kit, hatch, or custom multiplier entity attached to a CoreModelNode.
 * Common mod-agnostic base class encapsulating polymorphic hardware components across mods.
 */
public class CoreCatalogAddon {

    private final String id;
    private String name;
    private String modId = "";
    private Category category;
    private String description;
    private ResourceLocation itemIcon;
    private ItemStack itemStackSample;

    private double durationMultiplier = 1.0;
    private double eutMultiplier = 1.0;
    private int parallelMultiplier = 1;
    private boolean powerConstant = false;
    private boolean upgradeTierKit = false;
    private int magneticForce = 0;
    private String discoverySource;
    private transient String cachedResolvedName;
    private transient String cachedResolvedDescription;

    public CoreCatalogAddon(String id, String name, Category category, String description, ResourceLocation itemIcon) {
        this.id = id;
        this.name = name;
        this.category = category != null ? category : Category.CUSTOM;
        this.description = description != null ? description : "";
        this.itemIcon = itemIcon;
        this.itemStackSample = null;
    }

    public static CoreCatalogAddon custom(String name, double durationMult, double eutMult, int parallelMult) {
        CoreCatalogAddon addon = new CoreCatalogAddon("custom:" + System.currentTimeMillis(), name, Category.CUSTOM, "gui.gtcalcboard.addon.custom_modifier_desc", null);
        addon.setDurationMultiplier(durationMult);
        addon.setEutMultiplier(eutMult);
        addon.setParallelMultiplier(parallelMult);
        return addon;
    }

    public String getId() {
        return id;
    }

    public String getModId() {
        return modId != null && !modId.isEmpty() ? modId : (id.contains(":") ? id.substring(0, id.indexOf(":")) : "");
    }

    public void setModId(String modId) {
        this.modId = modId;
    }

    public String getName() {
        if (cachedResolvedName != null) {
            return cachedResolvedName;
        }
        cachedResolvedName = resolveName();
        return cachedResolvedName;
    }

    private String resolveName() {
        if (shouldPreferExplicitName()) {
            String explicit = resolveTranslatableName();
            if (explicit != null) return explicit;
        }
        String fromStack = resolveNameFromItemStack();
        if (fromStack != null) return fromStack;

        String explicit = resolveTranslatableName();
        if (explicit != null) return explicit;

        String fromItem = resolveNameFromItemRegistry();
        if (fromItem != null) return fromItem;

        return name != null ? name : id;
    }

    private boolean shouldPreferExplicitName() {
        if (category == Category.MULTIBLOCK_TRAIT || category == Category.CUSTOM) {
            return true;
        }
        if (name != null && (name.startsWith("gui.gtcalcboard.") || name.startsWith("item.gtcalcboard.") || name.startsWith("block.gtcalcboard."))) {
            return true;
        }
        return "gtceu:rotor_standard".equals(id) || "gtceu:reflector_none".equals(id);
    }

    private String resolveTranslatableName() {
        if (name == null || name.isEmpty() || name.contains("%s")) {
            return null;
        }
        if (name.startsWith("gui.gtcalcboard.") || name.contains(".")) {
            try {
                String trans = Component.translatable(name).getString();
                if (!trans.contains("%s")) return trans;
            } catch (Throwable ignored) {}
        }
        return name;
    }

    private String resolveNameFromItemStack() {
        if (itemStackSample == null || itemStackSample.isEmpty()) {
            return null;
        }
        try {
            String stackName = itemStackSample.getHoverName().getString();
            if (stackName != null && !stackName.isEmpty() && !stackName.contains("%s")) {
                if (itemStackSample.getCount() > 1 && !stackName.startsWith(itemStackSample.getCount() + "x") && !stackName.startsWith(itemStackSample.getCount() + " ")) {
                    return itemStackSample.getCount() + "x " + stackName;
                }
                return stackName;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private String resolveNameFromItemRegistry() {
        if (itemIcon == null) {
            return null;
        }
        try {
            var item = ForgeRegistries.ITEMS.getValue(itemIcon);
            if (item != null && item != Items.AIR) {
                String itemDesc = item.getDescription().getString();
                if (!itemDesc.contains("%s")) {
                    return itemDesc;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public String getRawName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
        this.cachedResolvedName = null;
    }

    public Category getCategory() {
        return category != null ? category : Category.CUSTOM;
    }

    public String getDescription() {
        if (cachedResolvedDescription != null) {
            return cachedResolvedDescription;
        }
        cachedResolvedDescription = resolveDescription();
        return cachedResolvedDescription;
    }

    private String resolveDescription() {
        if (description != null && !description.trim().isEmpty()) {
            return resolveExplicitDescription();
        }
        String fromStack = extractTooltipDescription(itemStackSample);
        if (fromStack != null) return fromStack;

        if (itemIcon != null && category != Category.ROTOR) {
            return extractItemIconDescription();
        }
        return "";
    }

    private String resolveExplicitDescription() {
        if (description.startsWith("gui.gtcalcboard.") || description.startsWith("item.") || description.startsWith("block.")) {
            try {
                return Component.translatable(description).getString();
            } catch (Throwable ignored) {}
        }
        return description;
    }

    private String extractItemIconDescription() {
        try {
            var item = ForgeRegistries.ITEMS.getValue(itemIcon);
            if (item != null && item != Items.AIR) {
                String desc = extractTooltipDescription(new ItemStack(item));
                return desc != null ? desc : "";
            }
        } catch (Throwable ignored) {}
        return "";
    }

    private String extractTooltipDescription(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        try {
            var lines = stack.getTooltipLines(null, TooltipFlag.Default.NORMAL);
            if (lines == null || lines.size() <= 1) return null;
            return formatTooltipLines(lines);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String formatTooltipLines(List<Component> lines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < lines.size(); i++) {
            appendTooltipLine(sb, lines.get(i).getString().trim());
        }
        return sb.length() > 0 ? sb.toString() : null;
    }

    private void appendTooltipLine(StringBuilder sb, String line) {
        if (line.isEmpty()) return;
        if (sb.length() > 0) {
            sb.append(" | ");
        }
        sb.append(line);
    }

    public String getRawDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
        this.cachedResolvedDescription = null;
    }

    public ResourceLocation getItemIcon() {
        return itemIcon;
    }

    public ItemStack getItemStackSample() {
        return itemStackSample;
    }

    public ItemStack getRenderItemStack() {
        try {
            if (itemStackSample != null && !itemStackSample.isEmpty()) {
                return itemStackSample;
            }
            if (itemIcon != null) {
                Item item = ForgeRegistries.ITEMS.getValue(itemIcon);
                if (item != null && item != Items.AIR) {
                    this.itemStackSample = new ItemStack(item);
                    return this.itemStackSample;
                }
            }
            return ItemStack.EMPTY;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public void setItemStackSample(ItemStack itemStackSample) {
        this.itemStackSample = itemStackSample;
        this.cachedResolvedName = null;
        this.cachedResolvedDescription = null;
    }

    public double getDurationMultiplier() {
        return durationMultiplier;
    }

    public void setDurationMultiplier(double durationMultiplier) {
        this.durationMultiplier = Math.max(0.01, durationMultiplier);
    }

    public double getEutMultiplier() {
        return eutMultiplier;
    }

    public void setEutMultiplier(double eutMultiplier) {
        this.eutMultiplier = Math.max(0.0, eutMultiplier);
    }

    public int getParallelMultiplier() {
        return parallelMultiplier;
    }

    public void setParallelMultiplier(int parallelMultiplier) {
        this.parallelMultiplier = Math.max(1, parallelMultiplier);
    }

    public boolean isPowerConstant() {
        return powerConstant;
    }

    public void setPowerConstant(boolean powerConstant) {
        this.powerConstant = powerConstant;
    }

    public boolean isUpgradeTierKit() {
        return upgradeTierKit;
    }

    public boolean isThermalUpgradeKit() {
        if (this.upgradeTierKit) return true;
        if (this.category == Category.THERMAL_AUGMENT) {
            return this.parallelMultiplier > 1;
        }
        return false;
    }

    public void setUpgradeTierKit(boolean upgradeTierKit) {
        this.upgradeTierKit = upgradeTierKit;
    }

    public String getDiscoverySource() {
        return discoverySource;
    }

    public void setDiscoverySource(String discoverySource) {
        this.discoverySource = discoverySource;
    }

    public static boolean isTurbineMachine(CoreModelNode node) {
        return node != null && node.isTurbine();
    }

    public static boolean isCombustionMachine(CoreModelNode node) {
        if (node == null) return false;
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        return adapter != null && adapter.isCombustionMachine(node);
    }

    public static boolean isThermalMachine(CoreModelNode node) {
        if (node == null) return false;
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        return adapter != null && adapter.isThermalMachine(node);
    }

    // Machine-specific coil bonus metrics
    private int coilTemperature = 1800;
    private int pyrolyseSpeedPercent = 100;
    private int crackingEnergyPercent = 100;
    private int chemicalSpeedPercent = 100;
    private int chemicalEnergyPercent = 100;
    private int smelterParallel = 16;

    // Turbine rotor specific capacity
    private int rotorEfficiency = 100;
    private int rotorPower = 100;
    private double rotorMaxEUt = 1600.0;

    // Fusion reflector tier
    private int reflectorTier = 0;

    public int getCoilTemperature() {
        return coilTemperature;
    }

    public void setCoilTemperature(int coilTemperature) {
        this.coilTemperature = coilTemperature;
    }

    public int getPyrolyseSpeedPercent() {
        return pyrolyseSpeedPercent;
    }

    public void setPyrolyseSpeedPercent(int pyrolyseSpeedPercent) {
        this.pyrolyseSpeedPercent = pyrolyseSpeedPercent;
    }

    public int getCrackingEnergyPercent() {
        return crackingEnergyPercent;
    }

    public void setCrackingEnergyPercent(int crackingEnergyPercent) {
        this.crackingEnergyPercent = crackingEnergyPercent;
    }

    public int getChemicalSpeedPercent() {
        return chemicalSpeedPercent;
    }

    public void setChemicalSpeedPercent(int chemicalSpeedPercent) {
        this.chemicalSpeedPercent = chemicalSpeedPercent;
    }

    public int getChemicalEnergyPercent() {
        return chemicalEnergyPercent;
    }

    public void setChemicalEnergyPercent(int chemicalEnergyPercent) {
        this.chemicalEnergyPercent = chemicalEnergyPercent;
    }

    public int getSmelterParallel() {
        return smelterParallel;
    }

    public void setSmelterParallel(int smelterParallel) {
        this.smelterParallel = smelterParallel;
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

    public int getReflectorTier() {
        return reflectorTier;
    }

    public void setReflectorTier(int reflectorTier) {
        this.reflectorTier = reflectorTier;
    }

    public CoreCatalogAddon forMachine(CoreModelNode node) {
        if (node == null) return this;
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        return adapter.tailorAddon(this, node);
    }

    public int getMagneticForce() {
        return magneticForce;
    }

    public void setMagneticForce(int magneticForce) {
        this.magneticForce = magneticForce;
    }

    public CoreCatalogAddon forMachine(String machineName) {
        return forMachine(CoreModelNode.create(machineName, 20.0, 32.0, CoreModelTypes.Voltage.LV));
    }

    public boolean isCompatibleWith(CoreModelNode node) {
        if (node == null) return true;
        if (category == null || category.equals(Category.CUSTOM)) return true;
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        return adapter.isAddonCompatible(node, this);
    }

    public static List<Category> getRelevantCategories(CoreModelNode node) {
        if (node == null) {
            return new ArrayList<>(Category.values());
        }
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        return adapter.getApplicableAddonCategories(node);
    }

    public CoreCatalogAddon copy() {
        CoreCatalogAddon cp = new CoreCatalogAddon(this.id, this.name, this.category, this.description, this.itemIcon);
        cp.setModId(this.modId);
        cp.setItemStackSample(this.itemStackSample != null ? this.itemStackSample.copy() : null);
        cp.setDurationMultiplier(this.durationMultiplier);
        cp.setEutMultiplier(this.eutMultiplier);
        cp.setParallelMultiplier(this.parallelMultiplier);
        cp.setPowerConstant(this.powerConstant);
        cp.setUpgradeTierKit(this.upgradeTierKit);
        cp.setMagneticForce(this.magneticForce);
        cp.setCoilTemperature(this.coilTemperature);
        cp.setPyrolyseSpeedPercent(this.pyrolyseSpeedPercent);
        cp.setCrackingEnergyPercent(this.crackingEnergyPercent);
        cp.setChemicalSpeedPercent(this.chemicalSpeedPercent);
        cp.setChemicalEnergyPercent(this.chemicalEnergyPercent);
        cp.setSmelterParallel(this.smelterParallel);
        cp.setRotorEfficiency(this.rotorEfficiency);
        cp.setRotorPower(this.rotorPower);
        cp.setRotorMaxEUt(this.rotorMaxEUt);
        cp.setReflectorTier(this.reflectorTier);
        cp.setDiscoverySource(this.discoverySource);
        return cp;
    }

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        if (name != null && !name.isEmpty()) {
            tag.putString("name", name);
        }
        if (!getModId().isEmpty()) {
            tag.putString("modId", getModId());
        }
        if (category != null && category != Category.CUSTOM) {
            tag.putString("category", category.getId());
        }
        if (description != null && !description.isEmpty()) {
            tag.putString("description", description);
        }
        if (itemIcon != null) {
            tag.putString("icon", itemIcon.toString());
        }
        if (Math.abs(durationMultiplier - 1.0) > 0.0001) {
            tag.putDouble("durationMultiplier", durationMultiplier);
        }
        if (Math.abs(eutMultiplier - 1.0) > 0.0001) {
            tag.putDouble("eutMultiplier", eutMultiplier);
        }
        if (parallelMultiplier != 0) {
            tag.putInt("parallelMultiplier", parallelMultiplier);
        }
        if (powerConstant) {
            tag.putBoolean("powerConstant", true);
        }
        if (upgradeTierKit) {
            tag.putBoolean("upgradeTierKit", true);
        }
        if (magneticForce != 0) {
            tag.putInt("magneticForce", magneticForce);
        }
        if (coilTemperature != 0) {
            tag.putInt("coilTemperature", coilTemperature);
        }
        if (pyrolyseSpeedPercent != 0) {
            tag.putInt("pyrolyseSpeedPercent", pyrolyseSpeedPercent);
        }
        if (crackingEnergyPercent != 0) {
            tag.putInt("crackingEnergyPercent", crackingEnergyPercent);
        }
        if (chemicalSpeedPercent != 0) {
            tag.putInt("chemicalSpeedPercent", chemicalSpeedPercent);
        }
        if (chemicalEnergyPercent != 0) {
            tag.putInt("chemicalEnergyPercent", chemicalEnergyPercent);
        }
        if (smelterParallel != 0) {
            tag.putInt("smelterParallel", smelterParallel);
        }
        if (rotorEfficiency != 0) {
            tag.putInt("rotorEfficiency", rotorEfficiency);
        }
        if (rotorPower != 0) {
            tag.putInt("rotorPower", rotorPower);
        }
        if (rotorMaxEUt != 0.0) {
            tag.putDouble("rotorMaxEUt", rotorMaxEUt);
        }
        if (reflectorTier != 0) {
            tag.putInt("reflectorTier", reflectorTier);
        }
        if (discoverySource != null && !discoverySource.isEmpty()) {
            tag.putString("discoverySource", discoverySource);
        }
        if (itemStackSample != null && !itemStackSample.isEmpty()) {
            tag.put("itemStackSample", itemStackSample.serializeNBT());
        }
        return tag;
    }

    public void deserializeAdditionalNBT(CompoundTag tag) {
        if (tag.contains("modId")) setModId(tag.getString("modId"));
        if (tag.contains("itemStackSample")) {
            try {
                setItemStackSample(ItemStack.of(tag.getCompound("itemStackSample")));
            } catch (Throwable ignored) {}
        }
        if (tag.contains("durationMultiplier")) setDurationMultiplier(tag.getDouble("durationMultiplier"));
        if (tag.contains("eutMultiplier")) setEutMultiplier(tag.getDouble("eutMultiplier"));
        if (tag.contains("parallelMultiplier")) setParallelMultiplier(tag.getInt("parallelMultiplier"));
        if (tag.contains("powerConstant")) setPowerConstant(tag.getBoolean("powerConstant"));
        if (tag.contains("upgradeTierKit")) setUpgradeTierKit(tag.getBoolean("upgradeTierKit"));
        else if (tag.contains("isUpgradeKit")) setUpgradeTierKit(tag.getBoolean("isUpgradeKit"));
        if (tag.contains("magneticForce")) setMagneticForce(tag.getInt("magneticForce"));
        if (tag.contains("coilTemperature")) setCoilTemperature(tag.getInt("coilTemperature"));
        if (tag.contains("pyrolyseSpeedPercent")) setPyrolyseSpeedPercent(tag.getInt("pyrolyseSpeedPercent"));
        if (tag.contains("crackingEnergyPercent")) setCrackingEnergyPercent(tag.getInt("crackingEnergyPercent"));
        if (tag.contains("chemicalSpeedPercent")) setChemicalSpeedPercent(tag.getInt("chemicalSpeedPercent"));
        if (tag.contains("chemicalEnergyPercent")) setChemicalEnergyPercent(tag.getInt("chemicalEnergyPercent"));
        if (tag.contains("smelterParallel")) setSmelterParallel(tag.getInt("smelterParallel"));
        if (tag.contains("rotorEfficiency")) setRotorEfficiency(tag.getInt("rotorEfficiency"));
        if (tag.contains("rotorPower")) setRotorPower(tag.getInt("rotorPower"));
        if (tag.contains("rotorMaxEUt")) setRotorMaxEUt(tag.getDouble("rotorMaxEUt"));
        if (tag.contains("reflectorTier")) setReflectorTier(tag.getInt("reflectorTier"));
        if (tag.contains("discoverySource")) setDiscoverySource(tag.getString("discoverySource"));
    }

    public static CoreCatalogAddon deserializeNBT(CompoundTag tag) {
        if (tag == null || !tag.contains("id")) return null;
        String id = tag.getString("id");
        String name = tag.getString("name");
        Category cat = Category.CUSTOM;
        if (tag.contains("category")) {
            try {
                cat = Category.get(tag.getString("category"));
            } catch (Exception ignored) {}
        }
        String desc = tag.getString("description");
        ResourceLocation icon = tag.contains("icon") ? ResourceLocation.tryParse(tag.getString("icon")) : null;

        CoreCatalogAddon addon = Factories.create(cat, id, name, desc, icon, tag);
        if (addon == null) {
            addon = new CoreCatalogAddon(id, name, cat, desc, icon);
        }

        addon.deserializeAdditionalNBT(tag);
        return addon;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CoreCatalogAddon that)) return false;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    /**
     * Dynamic, extensible category registry for machine addons, traits, augments, and hardware components.
     * Allows mod adapters to register custom addon categories at runtime without modifying core enums.
     */
    public static final class Category {

        private static final Map<String, Category> REGISTRY = new ConcurrentHashMap<>();

        public static final Category PARALLEL = register("parallel", "Parallel Hatches", "gui.gtcalcboard.addon_cat.parallel", 100);
        public static final Category ENERGY_HATCH = register("energy_hatch", "Energy Hatches", "gui.gtcalcboard.addon_cat.energy_hatch", 98);
        public static final Category HATCH_BUS = register("hatch_bus", "Hatches & Buses", "gui.gtcalcboard.addon_cat.hatch_bus", 96);
        public static final Category MAINTENANCE = register("maintenance", "Maintenance & Hatches", "gui.gtcalcboard.addon_cat.maintenance", 95);
        public static final Category COIL = register("coil", "Heating Coils", "gui.gtcalcboard.addon_cat.coil", 90);
        public static final Category HEATER = register("heater", "Heaters & Burners", "gui.gtcalcboard.addon_cat.heater", 85);
        public static final Category ROTOR = register("rotor", "Turbine Rotors", "gui.gtcalcboard.addon_cat.rotor", 80);
        public static final Category MCF_MODULE = register("mcf_module", "MCF Modules", "gui.gtcalcboard.addon_cat.mcf_module", 75);
        public static final Category BACTERIA_STATS = register("bacteria_stats", "Bacteria Stats", "gui.gtcalcboard.addon_cat.bacteria_stats", 72);
        public static final Category REFLECTOR = register("reflector", "Fusion Reflectors", "gui.gtcalcboard.addon_cat.reflector", 70);
        public static final Category THREADING = register("threading", "Threading Helixes", "gui.gtcalcboard.addon_cat.threading", 68);
        public static final Category MULTIBLOCK_TRAIT = register("multiblock_trait", "Multiblock Traits", "gui.gtcalcboard.addon_cat.trait", 65);
        public static final Category THERMAL_AUGMENT = register("thermal_augment", "Thermal Augments & Kits", "gui.gtcalcboard.addon_cat.thermal", 60);
        public static final Category MAGNET = register("magnet", "Magnets & Magnetic Cores", "gui.gtcalcboard.addon_cat.magnet", 50);
        public static final Category MANUAL_OVERRIDE = register("manual_override", "Recipe Override", "gui.gtcalcboard.addon_cat.manual_override", 5);
        public static final Category CUSTOM = register("custom", "Custom Modifiers", "gui.gtcalcboard.addon_cat.custom", 0);

        private final String id;
        private final String englishName;
        private final String translatableKey;
        private final int priority;

        public Category(String id, String englishName, String translatableKey, int priority) {
            this.id = id != null ? id.toLowerCase(Locale.ROOT) : "custom";
            this.englishName = englishName != null ? englishName : id;
            this.translatableKey = translatableKey != null ? translatableKey : "gui.gtcalcboard.addon_cat." + this.id;
            this.priority = priority;
        }

        public static synchronized Category register(String id, String englishName, String translatableKey, int priority) {
            if (id == null) return CUSTOM;
            String key = id.toLowerCase(Locale.ROOT);
            Category cat = new Category(key, englishName, translatableKey, priority);
            REGISTRY.put(key, cat);
            return cat;
        }

        public static Category get(String id) {
            if (id == null) return CUSTOM;
            return REGISTRY.getOrDefault(id.toLowerCase(Locale.ROOT), CUSTOM);
        }

        public static Collection<Category> values() {
            List<Category> list = new ArrayList<>(REGISTRY.values());
            list.sort((a, b) -> Integer.compare(b.getPriority(), a.getPriority()));
            return Collections.unmodifiableList(list);
        }

        public String getId() {
            return id;
        }

        public String name() {
            return id.toUpperCase(Locale.ROOT);
        }

        public String getEnglishName() {
            return englishName;
        }

        public String getTranslatableKey() {
            return translatableKey;
        }

        public int getPriority() {
            return priority;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Category that)) return false;
            return Objects.equals(id, that.id);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id);
        }

        @Override
        public String toString() {
            return id;
        }
    }

    /**
     * Registry of deserializer factories for polymorphic CoreCatalogAddon categories.
     * Allows mod adapters to register custom CoreCatalogAddon subclasses without hardcoding them in the API.
     */
    public static final class Factories {

        @FunctionalInterface
        public interface AddonFactory {
            CoreCatalogAddon create(String id, String name, String description, ResourceLocation icon, CompoundTag tag);
        }

        private static final Map<Category, AddonFactory> FACTORIES = new ConcurrentHashMap<>();

        private Factories() {}

        public static void register(Category category, AddonFactory factory) {
            if (category != null && factory != null) {
                FACTORIES.put(category, factory);
            }
        }

        public static CoreCatalogAddon create(Category category, String id, String name, String description, ResourceLocation icon, CompoundTag tag) {
            if (category != null) {
                AddonFactory factory = FACTORIES.get(category);
                if (factory != null) {
                    try {
                        return factory.create(id, name, description, icon, tag);
                    } catch (Throwable ignored) {}
                }
            }
            return null;
        }
    }

    /**
     * Manages the global catalog of crawled and custom MachineAddons with asynchronous background preloading.
     */
    public static class Catalog {

        private static Catalog instance;

        private final List<CoreCatalogAddon> allAddons = Collections.synchronizedList(new ArrayList<>());
        private final List<CoreCatalogAddon> customAddons = Collections.synchronizedList(new ArrayList<>());
        private volatile boolean isDirty = true;
        private volatile boolean isFastLoaded = false;
        private volatile boolean isExhaustiveScanRunning = false;
        private volatile boolean isExhaustiveScanComplete = false;
        private volatile double exhaustiveProgress = 0.0;
        private volatile CompletableFuture<Void> exhaustiveFuture = null;
        private String lastLanguageCode = "";

        public record LoadingProgress(int currentPhase, int totalPhases, String phaseKey, String detail) {}
        private volatile LoadingProgress currentProgress = new LoadingProgress(1, 4, "gui.gtcalcboard.loading_phase.1", "");

        private Catalog() {
            // Initial state
        }

        public static synchronized Catalog getInstance() {
            if (instance == null) {
                instance = new Catalog();
            }
            return instance;
        }

        public boolean isLoading() {
            return !isFastLoaded || isExhaustiveScanRunning;
        }

        public boolean isReady() {
            return isFastLoaded;
        }

        public boolean isExhaustiveScanRunning() {
            return isExhaustiveScanRunning;
        }

        public boolean isExhaustiveScanComplete() {
            return isExhaustiveScanComplete;
        }

        public double getExhaustiveProgress() {
            return exhaustiveProgress;
        }

        public void markDirty() {
            this.isDirty = true;
        }

        public synchronized void reset() {
            synchronized (allAddons) {
                allAddons.clear();
                customAddons.clear();
                isFastLoaded = false;
                isExhaustiveScanRunning = false;
                isExhaustiveScanComplete = false;
                exhaustiveProgress = 0.0;
                isDirty = true;
                this.currentProgress = new LoadingProgress(1, 4, "gui.gtcalcboard.loading_phase.1", "");
            }
        }

        private volatile long catalogVersion = 0;

        public long getVersion() {
            return catalogVersion;
        }

        /**
         * Fast Track 1: Synchronously or asynchronously loads 100% of registry-backed addons in ~5ms.
         */
        public synchronized void ensureFastLoaded() {
            if (isFastLoaded && !isDirty) {
                return;
            }

            try {
                String currentLang = CoreCatalogCrawler.getLevelRecipeProvider().getSelectedLanguage();
                if (currentLang != null && !currentLang.isEmpty()) {
                    lastLanguageCode = currentLang;
                }
            } catch (Throwable ignored) {}

            List<CoreCatalogAddon> fastList = CoreCatalogCrawler.crawlFastRegistries();
            synchronized (allAddons) {
                allAddons.clear();
                allAddons.addAll(fastList);
                allAddons.addAll(customAddons);
                isFastLoaded = true;
                isDirty = false;
                catalogVersion++;
            }
        }

        public CompletableFuture<Void> ensureFastLoadedAsync() {
            if (isFastLoaded && !isDirty) {
                return CompletableFuture.completedFuture(null);
            }
            return CompletableFuture.runAsync(this::ensureFastLoaded, Util.backgroundExecutor());
        }

        /**
         * Track 2: Multi-threaded background deep scan across all recipes for custom NBT outputs.
         */
        public synchronized CompletableFuture<Void> startExhaustiveScanAsync() {
            if (isExhaustiveScanRunning && exhaustiveFuture != null && !exhaustiveFuture.isDone()) {
                return exhaustiveFuture;
            }
            if (isExhaustiveScanComplete && !isDirty) {
                return CompletableFuture.completedFuture(null);
            }

            isExhaustiveScanRunning = true;
            exhaustiveProgress = 0.0;

            exhaustiveFuture = CompletableFuture.supplyAsync(() -> {
                return CoreCatalogCrawler.crawlExhaustiveRecipesParallel(p -> {
                    this.exhaustiveProgress = p;
                });
            }, Util.backgroundExecutor())
            .thenAccept(extraList -> {
                if (extraList != null && !extraList.isEmpty()) {
                    synchronized (allAddons) {
                        allAddons.clear();
                        allAddons.addAll(extraList);
                        allAddons.addAll(customAddons);
                        catalogVersion++;
                    }
                }
                this.isExhaustiveScanRunning = false;
                this.isExhaustiveScanComplete = true;
                this.exhaustiveProgress = 1.0;
                catalogVersion++;
                com.gtceu.calcboard.CalcBoard.LOGGER.info(
                        "[GTCalcBoard] [Catalog] 2-Track indexing complete. Total Addons: {}", allAddons.size()
                );
                try {
                    net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(
                        new com.gtceu.calcboard.CoreModelEvents.CatalogLifecycle.AddonsReady(allAddons.size())
                    );
                } catch (Throwable ignored) {}
            }).exceptionally(ex -> {
                this.isExhaustiveScanRunning = false;
                return null;
            });

            return exhaustiveFuture;
        }

        /**
         * Triggers asynchronous background preloading of both Track 1 (Fast) and Track 2 (Exhaustive).
         */
        public synchronized CompletableFuture<Void> preloadAsync() {
            try {
                boolean recipeReady = CoreCatalogCrawler.isRecipeBakingComplete();
                if (recipeReady && !wasRecipeReady) {
                    wasRecipeReady = true;
                    isDirty = true;
                    isExhaustiveScanComplete = false;
                }
            } catch (Throwable ignored) {}

            ensureFastLoaded();
            if (!isExhaustiveScanComplete && !isExhaustiveScanRunning) {
                startExhaustiveScanAsync();
            }
            return exhaustiveFuture != null ? exhaustiveFuture : CompletableFuture.completedFuture(null);
        }

        public synchronized void refresh() {
            isDirty = true;
            ensureFastLoaded();
        }
        private boolean wasRecipeReady = false;

        public List<CoreCatalogAddon> getAllAddons() {
            try {
                String currentLang = CoreCatalogCrawler.getLevelRecipeProvider().getSelectedLanguage();
                if (currentLang != null && !currentLang.isEmpty()) {
                    if (lastLanguageCode.isEmpty()) {
                        lastLanguageCode = currentLang;
                    } else if (!currentLang.equals(lastLanguageCode)) {
                        lastLanguageCode = currentLang;
                        isDirty = true;
                    }
                }
            } catch (Throwable ignored) {}

            if (isDirty || !isFastLoaded) {
                ensureFastLoaded();
            }

            synchronized (allAddons) {
                if (allAddons.isEmpty()) {
                    allAddons.addAll(CoreCatalogCrawler.getBuiltinTraits());
                    allAddons.addAll(customAddons);
                }
                return new ArrayList<>(allAddons);
            }
        }

        public List<CoreCatalogAddon> getAddonsByCategory(Category category) {
            if (category == null) return getAllAddons();
            return getAllAddons().stream()
                    .filter(a -> a.getCategory().equals(category))
                    .collect(Collectors.toList());
        }

        public CoreCatalogAddon getAddon(String id) {
            if (id == null) return null;
            for (CoreCatalogAddon addon : getAllAddons()) {
                if (addon != null && id.equals(addon.getId())) {
                    return addon;
                }
            }
            return null;
        }

        public void registerCustomAddon(CoreCatalogAddon customAddon) {
            if (customAddon != null && !customAddons.contains(customAddon)) {
                customAddons.add(customAddon);
                allAddons.add(customAddon);
            }
        }
    }
}
