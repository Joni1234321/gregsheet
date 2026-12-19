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
 * A machine addon: coil, hatch, rotor, augment, trait or custom multiplier. The compat files subclass it per mod.
 */
public class CoreCatalogAddon {

    public final String id;
    public String name;
    public String modId = "";
    public final Category category;
    public String description;
    public final ResourceLocation itemIcon;
    private ItemStack itemStackSample;

    public double durationMultiplier = 1.0;
    public double eutMultiplier = 1.0;
    public int parallelMultiplier = 1;
    public boolean powerConstant = false;
    public boolean upgradeTierKit = false;
    public int magneticForce = 0;
    public String discoverySource;
    private transient String cachedResolvedName;
    private transient String cachedResolvedDescription;

    // Coil bonuses for the machines that use them
    public int coilTemperature = 1800;
    public int pyrolyseSpeedPercent = 100;
    public int crackingEnergyPercent = 100;
    public int chemicalSpeedPercent = 100;
    public int chemicalEnergyPercent = 100;
    public int smelterParallel = 16;

    // Turbine rotor
    public int rotorEfficiency = 100;
    public int rotorPower = 100;
    public double rotorMaxEUt = 1600.0;

    public int reflectorTier = 0;

    public CoreCatalogAddon(String id, String name, Category category, String description, ResourceLocation itemIcon) {
        this.id = id;
        this.name = name;
        this.category = category != null ? category : Category.CUSTOM;
        this.description = description != null ? description : "";
        this.itemIcon = itemIcon;
    }

    public static CoreCatalogAddon custom(String name, double durationMult, double eutMult, int parallelMult) {
        CoreCatalogAddon addon = new CoreCatalogAddon("custom:" + System.currentTimeMillis(), name, Category.CUSTOM, "gui.gtcalcboard.addon.custom_modifier_desc", null);
        addon.setDurationMultiplier(durationMult);
        addon.setEutMultiplier(eutMult);
        addon.setParallelMultiplier(parallelMult);
        return addon;
    }

    /** The set mod id, else the namespace of the addon id. */
    public String getModId() {
        return modId != null && !modId.isEmpty() ? modId : (id.contains(":") ? id.substring(0, id.indexOf(":")) : "");
    }

    public String getName() {
        if (cachedResolvedName == null) cachedResolvedName = resolveName();
        return cachedResolvedName;
    }

    /** Traits, custom addons and our own lang keys use their given name; others prefer the item's name. */
    private String resolveName() {
        boolean preferExplicit = category == Category.MULTIBLOCK_TRAIT || category == Category.CUSTOM
                || (name != null && (name.startsWith("gui.gtcalcboard.") || name.startsWith("item.gtcalcboard.") || name.startsWith("block.gtcalcboard.")))
                || "gtceu:rotor_standard".equals(id) || "gtceu:reflector_none".equals(id);
        String explicit = translatedName();
        if (preferExplicit && explicit != null) return explicit;
        String fromStack = nameFromStack();
        if (fromStack != null) return fromStack;
        if (explicit != null) return explicit;
        String fromItem = nameFromItemIcon();
        if (fromItem != null) return fromItem;
        return name != null ? name : id;
    }

    private String translatedName() {
        if (name == null || name.isEmpty() || name.contains("%s")) return null;
        if (name.contains(".")) {
            try {
                String trans = Component.translatable(name).getString();
                if (!trans.contains("%s")) return trans;
            } catch (Throwable ignored) {}
        }
        return name;
    }

    /** The sample stack's name, with "Nx " in front for stacks of more than one. */
    private String nameFromStack() {
        if (itemStackSample == null || itemStackSample.isEmpty()) return null;
        try {
            String stackName = itemStackSample.getHoverName().getString();
            if (stackName == null || stackName.isEmpty() || stackName.contains("%s")) return null;
            int count = itemStackSample.getCount();
            return count > 1 && !stackName.startsWith(count + "x") && !stackName.startsWith(count + " ") ? count + "x " + stackName : stackName;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String nameFromItemIcon() {
        if (itemIcon == null) return null;
        try {
            var item = ForgeRegistries.ITEMS.getValue(itemIcon);
            if (item != null && item != Items.AIR) {
                String itemDesc = item.getDescription().getString();
                if (!itemDesc.contains("%s")) return itemDesc;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    public void setName(String name) {
        this.name = name;
        this.cachedResolvedName = null;
    }

    public String getDescription() {
        if (cachedResolvedDescription == null) cachedResolvedDescription = resolveDescription();
        return cachedResolvedDescription;
    }

    /** The given description (translated if it is a lang key), else the item tooltip. */
    private String resolveDescription() {
        if (description != null && !description.trim().isEmpty()) {
            if (description.startsWith("gui.gtcalcboard.") || description.startsWith("item.") || description.startsWith("block.")) {
                try {
                    return Component.translatable(description).getString();
                } catch (Throwable ignored) {}
            }
            return description;
        }
        String fromStack = tooltipDescription(itemStackSample);
        if (fromStack != null) return fromStack;
        if (itemIcon == null || category == Category.ROTOR) return "";
        try {
            var item = ForgeRegistries.ITEMS.getValue(itemIcon);
            if (item != null && item != Items.AIR) {
                String desc = tooltipDescription(new ItemStack(item));
                return desc != null ? desc : "";
            }
        } catch (Throwable ignored) {}
        return "";
    }

    /** The tooltip lines under the name, joined with " | ". */
    private static String tooltipDescription(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        try {
            var lines = stack.getTooltipLines(null, TooltipFlag.Default.NORMAL);
            if (lines == null || lines.size() <= 1) return null;
            String joined = lines.subList(1, lines.size()).stream().map(l -> l.getString().trim())
                    .filter(s -> !s.isEmpty()).collect(Collectors.joining(" | "));
            return joined.isEmpty() ? null : joined;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public void setDescription(String description) {
        this.description = description;
        this.cachedResolvedDescription = null;
    }

    public ItemStack getItemStackSample() { return itemStackSample; }

    public ItemStack getRenderItemStack() {
        try {
            if (itemStackSample != null && !itemStackSample.isEmpty()) return itemStackSample;
            if (itemIcon != null) {
                Item item = ForgeRegistries.ITEMS.getValue(itemIcon);
                if (item != null && item != Items.AIR) {
                    itemStackSample = new ItemStack(item);
                    return itemStackSample;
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

    public void setDurationMultiplier(double durationMultiplier) { this.durationMultiplier = Math.max(0.01, durationMultiplier); }
    public void setEutMultiplier(double eutMultiplier) { this.eutMultiplier = Math.max(0.0, eutMultiplier); }
    public void setParallelMultiplier(int parallelMultiplier) { this.parallelMultiplier = Math.max(1, parallelMultiplier); }

    public boolean isThermalUpgradeKit() {
        return upgradeTierKit || (category == Category.THERMAL_AUGMENT && parallelMultiplier > 1);
    }

    public static boolean isTurbineMachine(CoreModelNode node) {
        return node != null && node.isTurbine();
    }

    public static boolean isCombustionMachine(CoreModelNode node) {
        if (node == null) return false;
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        return adapter != null && adapter.isCombustionMachine(node);
    }

    /** The addon as it behaves on this machine (its mod adapter may adjust the numbers). */
    public CoreCatalogAddon forMachine(CoreModelNode node) {
        if (node == null) return this;
        return CoreMods.getAdapterForNode(node).tailorAddon(this, node);
    }

    public boolean isCompatibleWith(CoreModelNode node) {
        if (node == null || category.equals(Category.CUSTOM)) return true;
        return CoreMods.getAdapterForNode(node).isAddonCompatible(node, this);
    }

    public static List<Category> getRelevantCategories(CoreModelNode node) {
        if (node == null) return new ArrayList<>(Category.values());
        return CoreMods.getAdapterForNode(node).getApplicableAddonCategories(node);
    }

    /** A plain copy (not of the subclass) with all numbers. */
    public CoreCatalogAddon copy() {
        CoreCatalogAddon cp = new CoreCatalogAddon(id, name, category, description, itemIcon);
        cp.modId = modId;
        cp.itemStackSample = itemStackSample != null ? itemStackSample.copy() : null;
        cp.durationMultiplier = durationMultiplier;
        cp.eutMultiplier = eutMultiplier;
        cp.parallelMultiplier = parallelMultiplier;
        cp.powerConstant = powerConstant;
        cp.upgradeTierKit = upgradeTierKit;
        cp.magneticForce = magneticForce;
        cp.coilTemperature = coilTemperature;
        cp.pyrolyseSpeedPercent = pyrolyseSpeedPercent;
        cp.crackingEnergyPercent = crackingEnergyPercent;
        cp.chemicalSpeedPercent = chemicalSpeedPercent;
        cp.chemicalEnergyPercent = chemicalEnergyPercent;
        cp.smelterParallel = smelterParallel;
        cp.rotorEfficiency = rotorEfficiency;
        cp.rotorPower = rotorPower;
        cp.rotorMaxEUt = rotorMaxEUt;
        cp.reflectorTier = reflectorTier;
        cp.discoverySource = discoverySource;
        return cp;
    }

    public CompoundTag serializeNBT() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", id);
        if (name != null && !name.isEmpty()) tag.putString("name", name);
        if (!getModId().isEmpty()) tag.putString("modId", getModId());
        if (category != Category.CUSTOM) tag.putString("category", category.id);
        if (description != null && !description.isEmpty()) tag.putString("description", description);
        if (itemIcon != null) tag.putString("icon", itemIcon.toString());
        if (Math.abs(durationMultiplier - 1.0) > 0.0001) tag.putDouble("durationMultiplier", durationMultiplier);
        if (Math.abs(eutMultiplier - 1.0) > 0.0001) tag.putDouble("eutMultiplier", eutMultiplier);
        if (parallelMultiplier != 0) tag.putInt("parallelMultiplier", parallelMultiplier);
        if (powerConstant) tag.putBoolean("powerConstant", true);
        if (upgradeTierKit) tag.putBoolean("upgradeTierKit", true);
        putNonZero(tag, "magneticForce", magneticForce);
        putNonZero(tag, "coilTemperature", coilTemperature);
        putNonZero(tag, "pyrolyseSpeedPercent", pyrolyseSpeedPercent);
        putNonZero(tag, "crackingEnergyPercent", crackingEnergyPercent);
        putNonZero(tag, "chemicalSpeedPercent", chemicalSpeedPercent);
        putNonZero(tag, "chemicalEnergyPercent", chemicalEnergyPercent);
        putNonZero(tag, "smelterParallel", smelterParallel);
        putNonZero(tag, "rotorEfficiency", rotorEfficiency);
        putNonZero(tag, "rotorPower", rotorPower);
        if (rotorMaxEUt != 0.0) tag.putDouble("rotorMaxEUt", rotorMaxEUt);
        putNonZero(tag, "reflectorTier", reflectorTier);
        if (discoverySource != null && !discoverySource.isEmpty()) tag.putString("discoverySource", discoverySource);
        if (itemStackSample != null && !itemStackSample.isEmpty()) tag.put("itemStackSample", itemStackSample.serializeNBT());
        return tag;
    }

    private static void putNonZero(CompoundTag tag, String key, int value) {
        if (value != 0) tag.putInt(key, value);
    }

    public void deserializeAdditionalNBT(CompoundTag tag) {
        if (tag.contains("modId")) modId = tag.getString("modId");
        if (tag.contains("itemStackSample")) {
            try {
                setItemStackSample(ItemStack.of(tag.getCompound("itemStackSample")));
            } catch (Throwable ignored) {}
        }
        if (tag.contains("durationMultiplier")) setDurationMultiplier(tag.getDouble("durationMultiplier"));
        if (tag.contains("eutMultiplier")) setEutMultiplier(tag.getDouble("eutMultiplier"));
        if (tag.contains("parallelMultiplier")) setParallelMultiplier(tag.getInt("parallelMultiplier"));
        if (tag.contains("powerConstant")) powerConstant = tag.getBoolean("powerConstant");
        if (tag.contains("upgradeTierKit")) upgradeTierKit = tag.getBoolean("upgradeTierKit");
        else if (tag.contains("isUpgradeKit")) upgradeTierKit = tag.getBoolean("isUpgradeKit");
        if (tag.contains("magneticForce")) magneticForce = tag.getInt("magneticForce");
        if (tag.contains("coilTemperature")) coilTemperature = tag.getInt("coilTemperature");
        if (tag.contains("pyrolyseSpeedPercent")) pyrolyseSpeedPercent = tag.getInt("pyrolyseSpeedPercent");
        if (tag.contains("crackingEnergyPercent")) crackingEnergyPercent = tag.getInt("crackingEnergyPercent");
        if (tag.contains("chemicalSpeedPercent")) chemicalSpeedPercent = tag.getInt("chemicalSpeedPercent");
        if (tag.contains("chemicalEnergyPercent")) chemicalEnergyPercent = tag.getInt("chemicalEnergyPercent");
        if (tag.contains("smelterParallel")) smelterParallel = tag.getInt("smelterParallel");
        if (tag.contains("rotorEfficiency")) rotorEfficiency = tag.getInt("rotorEfficiency");
        if (tag.contains("rotorPower")) rotorPower = tag.getInt("rotorPower");
        if (tag.contains("rotorMaxEUt")) rotorMaxEUt = tag.getDouble("rotorMaxEUt");
        if (tag.contains("reflectorTier")) reflectorTier = tag.getInt("reflectorTier");
        if (tag.contains("discoverySource")) discoverySource = tag.getString("discoverySource");
    }

    /** Builds the mod's subclass when a factory is registered for the category. */
    public static CoreCatalogAddon deserializeNBT(CompoundTag tag) {
        if (tag == null || !tag.contains("id")) return null;
        String id = tag.getString("id");
        String name = tag.getString("name");
        Category cat = tag.contains("category") ? Category.get(tag.getString("category")) : Category.CUSTOM;
        String desc = tag.getString("description");
        ResourceLocation icon = tag.contains("icon") ? ResourceLocation.tryParse(tag.getString("icon")) : null;
        CoreCatalogAddon addon = Factories.create(cat, id, name, desc, icon, tag);
        if (addon == null) addon = new CoreCatalogAddon(id, name, cat, desc, icon);
        addon.deserializeAdditionalNBT(tag);
        return addon;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof CoreCatalogAddon that && Objects.equals(id, that.id));
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    /** Addon categories. Mod adapters can register their own; values() lists them by priority, highest first. */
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

        public final String id;
        public final String englishName;
        public final String translatableKey;
        public final int priority;

        public Category(String id, String englishName, String translatableKey, int priority) {
            this.id = id != null ? id.toLowerCase(Locale.ROOT) : "custom";
            this.englishName = englishName != null ? englishName : id;
            this.translatableKey = translatableKey != null ? translatableKey : "gui.gtcalcboard.addon_cat." + this.id;
            this.priority = priority;
        }

        public static synchronized Category register(String id, String englishName, String translatableKey, int priority) {
            if (id == null) return CUSTOM;
            Category cat = new Category(id.toLowerCase(Locale.ROOT), englishName, translatableKey, priority);
            REGISTRY.put(cat.id, cat);
            return cat;
        }

        public static Category get(String id) {
            if (id == null) return CUSTOM;
            return REGISTRY.getOrDefault(id.toLowerCase(Locale.ROOT), CUSTOM);
        }

        public static Collection<Category> values() {
            List<Category> list = new ArrayList<>(REGISTRY.values());
            list.sort((a, b) -> Integer.compare(b.priority, a.priority));
            return Collections.unmodifiableList(list);
        }

        public String name() { return id.toUpperCase(Locale.ROOT); }

        @Override
        public boolean equals(Object o) {
            return this == o || (o instanceof Category that && Objects.equals(id, that.id));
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

    /** Per-category factories, so saved addons load back as the mod's own subclass. */
    public static final class Factories {

        @FunctionalInterface
        public interface AddonFactory {
            CoreCatalogAddon create(String id, String name, String description, ResourceLocation icon, CompoundTag tag);
        }

        private static final Map<Category, AddonFactory> FACTORIES = new ConcurrentHashMap<>();

        private Factories() {}

        public static void register(Category category, AddonFactory factory) {
            if (category != null && factory != null) FACTORIES.put(category, factory);
        }

        /** @return null when there is no factory or it fails */
        public static CoreCatalogAddon create(Category category, String id, String name, String description, ResourceLocation icon, CompoundTag tag) {
            AddonFactory factory = category != null ? FACTORIES.get(category) : null;
            if (factory == null) return null;
            try {
                return factory.create(id, name, description, icon, tag);
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    /**
     * All known addons. A fast pass reads the registries; a slower background pass then scans every recipe output.
     */
    public static class Catalog {

        private static Catalog instance;

        private final List<CoreCatalogAddon> allAddons = Collections.synchronizedList(new ArrayList<>());
        private final List<CoreCatalogAddon> customAddons = Collections.synchronizedList(new ArrayList<>());
        private volatile boolean isDirty = true;
        public volatile boolean isFastLoaded = false;
        public volatile boolean isExhaustiveScanRunning = false;
        public volatile boolean isExhaustiveScanComplete = false;
        public volatile double exhaustiveProgress = 0.0;
        private volatile CompletableFuture<Void> exhaustiveFuture = null;
        public volatile long catalogVersion = 0;
        private String lastLanguageCode = "";
        private boolean wasRecipeReady = false;

        private Catalog() {}

        public static synchronized Catalog getInstance() {
            if (instance == null) instance = new Catalog();
            return instance;
        }

        public boolean isLoading() { return !isFastLoaded || isExhaustiveScanRunning; }

        public void markDirty() {
            isDirty = true;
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
            }
        }

        /** The language the names were read in, so a language change reloads them. */
        private static String currentLanguage() {
            try {
                return CoreCatalogCrawler.levelRecipeProvider.getSelectedLanguage();
            } catch (Throwable ignored) {
                return null;
            }
        }

        private void replaceAll(List<CoreCatalogAddon> found) {
            allAddons.clear();
            allAddons.addAll(found);
            allAddons.addAll(customAddons);
            catalogVersion++;
        }

        /** Fast pass: the addons the registries know about. */
        public synchronized void ensureFastLoaded() {
            if (isFastLoaded && !isDirty) return;
            String currentLang = currentLanguage();
            if (currentLang != null && !currentLang.isEmpty()) lastLanguageCode = currentLang;
            List<CoreCatalogAddon> fastList = CoreCatalogCrawler.crawlFastRegistries();
            synchronized (allAddons) {
                replaceAll(fastList);
                isFastLoaded = true;
                isDirty = false;
            }
        }

        public CompletableFuture<Void> ensureFastLoadedAsync() {
            if (isFastLoaded && !isDirty) return CompletableFuture.completedFuture(null);
            return CompletableFuture.runAsync(this::ensureFastLoaded, Util.backgroundExecutor());
        }

        /** Slow pass in the background: every recipe output that could be an addon. */
        public synchronized CompletableFuture<Void> startExhaustiveScanAsync() {
            if (isExhaustiveScanRunning && exhaustiveFuture != null && !exhaustiveFuture.isDone()) return exhaustiveFuture;
            if (isExhaustiveScanComplete && !isDirty) return CompletableFuture.completedFuture(null);

            isExhaustiveScanRunning = true;
            exhaustiveProgress = 0.0;
            exhaustiveFuture = CompletableFuture.supplyAsync(
                    () -> CoreCatalogCrawler.crawlExhaustiveRecipesParallel(p -> exhaustiveProgress = p), Util.backgroundExecutor()
            ).thenAccept(extraList -> {
                if (extraList != null && !extraList.isEmpty()) {
                    synchronized (allAddons) {
                        replaceAll(extraList);
                    }
                }
                isExhaustiveScanRunning = false;
                isExhaustiveScanComplete = true;
                exhaustiveProgress = 1.0;
                catalogVersion++;
                CalcBoard.LOGGER.info("[GTCalcBoard] [Catalog] 2-Track indexing complete. Total Addons: {}", allAddons.size());
                try {
                    net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new CoreModelEvents.CatalogLifecycle.AddonsReady(allAddons.size()));
                } catch (Throwable ignored) {}
            }).exceptionally(ex -> {
                isExhaustiveScanRunning = false;
                return null;
            });
            return exhaustiveFuture;
        }

        /** Runs the fast pass now and starts the slow one. Once recipes are loaded, both run again. */
        public synchronized CompletableFuture<Void> preloadAsync() {
            try {
                if (CoreCatalogCrawler.isRecipeBakingComplete() && !wasRecipeReady) {
                    wasRecipeReady = true;
                    isDirty = true;
                    isExhaustiveScanComplete = false;
                }
            } catch (Throwable ignored) {}
            ensureFastLoaded();
            if (!isExhaustiveScanComplete && !isExhaustiveScanRunning) startExhaustiveScanAsync();
            return exhaustiveFuture != null ? exhaustiveFuture : CompletableFuture.completedFuture(null);
        }

        public synchronized void refresh() {
            isDirty = true;
            ensureFastLoaded();
        }

        public List<CoreCatalogAddon> getAllAddons() {
            String currentLang = currentLanguage();
            if (currentLang != null && !currentLang.isEmpty() && !currentLang.equals(lastLanguageCode)) {
                if (!lastLanguageCode.isEmpty()) isDirty = true;
                lastLanguageCode = currentLang;
            }
            if (isDirty || !isFastLoaded) ensureFastLoaded();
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
            return getAllAddons().stream().filter(a -> a.category.equals(category)).collect(Collectors.toList());
        }

        public CoreCatalogAddon getAddon(String id) {
            if (id == null) return null;
            for (CoreCatalogAddon addon : getAllAddons()) {
                if (addon != null && id.equals(addon.id)) return addon;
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
