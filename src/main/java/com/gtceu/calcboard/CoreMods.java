package com.gtceu.calcboard;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Pure domain Service Provider Interface registry and router for mod compatibility adapters.
 * Isolated from concrete compatibility implementations via bootstrap discovery.
 */
public class CoreMods {

    private static final List<Adapter> ADAPTERS = new CopyOnWriteArrayList<>();
    private static final Map<String, Adapter> ADAPTER_MAP = new ConcurrentHashMap<>();
    private static Adapter fallbackAdapter = new DefaultFallbackAdapter();
    private static boolean initialized = false;

    static {
        init();
    }

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;

        // Register default fallback
        register(fallbackAdapter);

        // Discovers built-in compatibility adapters without static coupling to compat
        try {
            Class<?> bootstrap = Class.forName("com.gtceu.calcboard.Compat");
            Method m = bootstrap.getMethod("registerBuiltinAdapters");
            m.invoke(null);
        } catch (Throwable ignored) {}

        // Fire extension event for third-party adapters & KubeJS
        try {
            var event = new com.gtceu.calcboard.CoreModelEvents.AdapterRegister();
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event);
            for (Adapter customAdapter : event.getRegisteredAdapters()) {
                register(customAdapter);
            }
        } catch (Throwable ignored) {}
    }

    public static synchronized void reset() {
        ADAPTERS.clear();
        ADAPTER_MAP.clear();
        initialized = false;
    }

    public static synchronized void register(Adapter adapter) {
        if (adapter == null) return;
        ADAPTERS.removeIf(a -> a.getModId().equals(adapter.getModId()));
        ADAPTERS.add(adapter);
        ADAPTERS.sort((a, b) -> Integer.compare(b.getPriority(), a.getPriority()));
        ADAPTER_MAP.put(adapter.getModId(), adapter);
        try {
            adapter.initialize();
        } catch (Throwable ignored) {}
    }

    public static List<Adapter> getAllLoadedAdapters() {
        init();
        List<Adapter> loaded = new ArrayList<>();
        for (Adapter a : ADAPTERS) {
            if (a.isLoaded()) {
                loaded.add(a);
            }
        }
        return Collections.unmodifiableList(loaded);
    }

    public static List<Adapter> getAdapters() {
        return getAllLoadedAdapters();
    }

    public static Adapter getFallbackAdapter() {
        return fallbackAdapter;
    }

    public static void setFallbackAdapter(Adapter fallback) {
        if (fallback != null) {
            fallbackAdapter = fallback;
        }
    }

    public static Adapter getAdapterForModId(String modId) {
        init();
        return ADAPTER_MAP.getOrDefault(modId, fallbackAdapter);
    }

    public static Adapter getAdapterForMod(String modId) {
        return getAdapterForModId(modId);
    }

    public static boolean isCategorySupported(ResourceLocation categoryId) {
        init();
        if (categoryId == null) return false;
        for (Adapter a : ADAPTERS) {
            if (a.isGenericFallback()) continue;
            if (a.isLoaded() && a.handlesCategory(categoryId)) return true;
        }
        return "minecraft".equals(categoryId.getNamespace());
    }

    public static boolean isRecipeSupported(String modId, ResourceLocation categoryId) {
        return isCategorySupported(categoryId);
    }

    public static CoreCatalogParts.Category classifyBOMPart(ResourceLocation itemId) {
        init();
        for (Adapter a : ADAPTERS) {
            if (a.isLoaded() && a.hasExtension(PartsProvider.class)) {
                CoreCatalogParts.Category cat = a.classifyBOMPart(itemId);
                if (cat != null && cat != CoreCatalogParts.Category.OTHER) return cat;
            }
        }
        return CoreCatalogParts.Category.OTHER;
    }

    public static Adapter getAdapterForCategory(ResourceLocation categoryId) {
        init();
        if (categoryId == null) return fallbackAdapter;

        for (Adapter a : ADAPTERS) {
            if (a.isLoaded() && a.handlesCategory(categoryId)) {
                return a;
            }
        }
        return fallbackAdapter;
    }

    public static ResourceLocation getRecipeCategoryIdForMachine(ResourceLocation machineId) {
        if (machineId == null) return null;
        init();
        for (Adapter a : ADAPTERS) {
            if (a.isLoaded()) {
                ResourceLocation catId = a.getRecipeCategoryIdForMachine(machineId);
                if (catId != null) return catId;
            }
        }
        return null;
    }

    public static Adapter getAdapterForNode(CoreModelNode node) {
        if (node == null) return fallbackAdapter;
        Adapter cached = node.getCachedModAdapter();
        if (cached != null) return cached;
        init();

        for (Adapter a : ADAPTERS) {
            if (a.isLoaded() && a.handlesNode(node)) {
                node.setCachedModAdapter(a);
                return a;
            }
        }
        node.setCachedModAdapter(fallbackAdapter);
        return fallbackAdapter;
    }

    public static <T extends Extension> Optional<T> findExtension(CoreModelNode node, Class<T> extensionClass) {
        Adapter adapter = getAdapterForNode(node);
        return adapter.getExtension(extensionClass);
    }

    public static <T extends Extension> Optional<T> getExtensionForMod(String modId, Class<T> extensionClass) {
        Adapter adapter = getAdapterForModId(modId);
        return adapter.getExtension(extensionClass);
    }

    public static void accumulateStructureSlots(ResourceLocation itemId, CoreCatalogParts.Category category, int amount, CoreCatalogParts.Structures.StructureSlotCounts slots) {
        init();
        for (Adapter a : ADAPTERS) {
            if (a.isLoaded() && a.hasExtension(PartsProvider.class)) {
                a.accumulateStructureSlots(itemId, category, amount, slots);
            }
        }
    }

    private static class DefaultFallbackAdapter implements Adapter {
        @Override
        public String getModId() {
            return "calcboard_fallback";
        }

        @Override
        public int getPriority() {
            return -1000;
        }

        @Override
        public boolean isGenericFallback() {
            return true;
        }

        @Override
        public boolean isLoaded() {
            return true;
        }

        @Override
        public boolean handlesCategory(ResourceLocation categoryId) {
            return false;
        }

        @Override
        public boolean handlesNode(CoreModelNode node) {
            return true;
        }
    }

    /**
     * Service Provider Interface (SPI) for external mod integration.
     * Employs the Extension Object Pattern to decouple domain capabilities (hardware addons,
     * multiblock BOMs, energy simulation, compound recipes, boosters, capability matrices, port projections)
     * while providing sub-interface composite inheritance for seamless backward compatibility.
     */
    public interface Adapter extends
            HardwareAddons,
            PartsProvider,
            EnergySimulation,
            CompoundRecipes,
            Boosters,
            CapabilityMatrixProvider,
            PortProjection {

        String getModId();

        default int getPriority() {
            return 100;
        }

        default boolean isGenericFallback() {
            return false;
        }

        boolean isLoaded();

        boolean handlesCategory(ResourceLocation categoryId);

        boolean handlesNode(CoreModelNode node);

        default void initialize() {
        }

        default void invalidateTextCaches() {
        }

        default int calculateTierDelta(CoreModelNode node, CoreModelTypes.Voltage targetTier, CoreModelTypes.Voltage recipeTier) {
            if (targetTier == null || recipeTier == null) return 0;
            return Math.max(0, targetTier.ordinal() - recipeTier.ordinal());
        }

        default boolean isMultiblock(ResourceLocation machineId) {
            return false;
        }

        default boolean isCoilMultiblock(ResourceLocation machineId) {
            return false;
        }

        default boolean canUseCoils(CoreModelNode node) {
            return true;
        }

        default boolean isCombustionEngine(ResourceLocation machineId) {
            return false;
        }

        default boolean isTurbine(ResourceLocation machineId) {
            return false;
        }

        default boolean isPlasmaTurbine(CoreModelNode node) {
            return false;
        }

        default boolean isCombustionMachine(CoreModelNode node) {
            return false;
        }

        default boolean isThermalMachine(CoreModelNode node) {
            return false;
        }

        default boolean hasTurbineSignature(ResourceLocation machineId, ResourceLocation alias) {
            return false;
        }

        default boolean isThreadingAvailable(CoreModelNode node) {
            return false;
        }

        default boolean hasThreading(CoreModelNode node) {
            return false;
        }

        default void setThreadingActive(CoreModelNode node, boolean active) {
        }

        default Set<Class<? extends Extension>> getSupportedExtensions() {
            return Set.of(
                    HardwareAddons.class,
                    PartsProvider.class,
                    EnergySimulation.class,
                    CompoundRecipes.class,
                    Boosters.class,
                    CapabilityMatrixProvider.class,
                    PortProjection.class
            );
        }

        @SuppressWarnings("unchecked")
        default <T> Optional<T> getExtension(Class<T> extensionClass) {
            if (extensionClass != null && extensionClass.isInstance(this)) {
                Set<Class<? extends Extension>> supported = getSupportedExtensions();
                if (supported != null && supported.contains(extensionClass)) {
                    return Optional.of((T) this);
                }
            }
            return Optional.empty();
        }

        default <T> boolean hasExtension(Class<T> extensionClass) {
            return getExtension(extensionClass).isPresent();
        }

        default ResourceLocation getWorkstationForTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            if (node == null || tier == null) return null;
            return node.getWorkstationForTierFromList(tier);
        }

        default CoreModelTypes.Voltage getMinimumWorkstationTier(CoreModelNode node) {
            return null;
        }

        default ResourceLocation getRecipeCategoryIdForMachine(ResourceLocation machineId) {
            return null;
        }

        default void onAttach(CoreModelNode node) {
        }

        default void onDetach(CoreModelNode node) {
        }

        default void onMachineIconChanged(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {
        }

        default boolean hasNativePerfectOverclock(ResourceLocation machineId) {
            return false;
        }

        default boolean validateNode(CoreModelNode node, List<Component> warnings) {
            return true;
        }

        default boolean validateNode(CoreModelNode node, CoreModelGraph graph, List<Component> warnings) {
            return validateNode(node, warnings);
        }

        default void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
        }
    }

    /**
     * Provider interface for interactive booster controls, catalysts, and oxidizer cycles.
     */
    public interface Boosters extends Extension {

        default boolean supportsBoosterControl(CoreModelNode node) {
            return false;
        }

        default Component getBoosterDisplayComponent(CoreModelNode node) {
            return null;
        }

        default void cycleBooster(CoreModelNode node, int direction) {
        }

        default void syncBoosterInputs(CoreModelNode node) {
        }

        default int getBoosterBackgroundColor(CoreModelNode node, boolean isHovered) {
            return isHovered ? 0xFF2A303C : 0xFF1E222D;
        }

        default int getBoosterBorderColor(CoreModelNode node, boolean isHovered) {
            return isHovered ? 0xFF6B7B96 : 0xFF353C4D;
        }

        default int getBoosterTextColor(CoreModelNode node, boolean isHovered) {
            return 0xFFFFFFFF;
        }

        default void buildBoosterTooltip(CoreModelNode node, List<Component> tooltip) {
        }
    }

    /**
     * Provider interface for category capability matrix enrichment and synthetic EMI recipe registration.
     */
    public interface CapabilityMatrixProvider extends Extension {

        default void enrichCapabilities(CoreCatalogCapabilities matrix, Object emiRecipeManager) {
        }
    }

    /**
     * Provider interface for compound recipes, recipe adaptation, and multi-step recipe cluster generation.
     */
    public interface CompoundRecipes extends Extension {

        default boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
            return false;
        }

        default CoreModelRecipe.CompoundBuilder.CompoundCluster buildCompoundRecipe(
                Object recipeObj,
                Object backingRecipe,
                ResourceLocation preferredWorkstation,
                double startX,
                double startY
        ) {
            return null;
        }
    }

    /**
     * Provider interface for energy forms (EU, FE, SU, Steam), overclocking, parallels, and machine power physics.
     */
    public interface EnergySimulation extends Extension {

        default CoreModelTypes.Energy getEnergyType(CoreModelNode node) {
            return CoreModelTypes.Energy.ELECTRIC_EU;
        }

        default CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
            if (node == null) return new CoreModelTypes.Overclock.OverclockResult(0, 0, 1.0, 0);
            if (isGenerator) {
                return new CoreModelTypes.Overclock.OverclockResult(node.getBaseDurationTicks(), node.getBaseEUt(), 1.0, 0);
            }
            return node.getOverclockMode().calculate(node.getBaseDurationTicks(), node.getBaseEUt(), node.getTierDelta());
        }

        default double computeSingleMachinePower(CoreModelNode node) {
            if (node == null || !node.isOperational()) return 0.0;
            if (node.isGenerator()) {
                return computeOverclock(node, node.getTargetTier(), true).eut() * computeEffectiveParallel(node);
            }
            return computeOverclock(node, node.getTargetTier(), false).eut() * node.getCombinedEutMultiplier();
        }

        default int computeEffectiveParallel(CoreModelNode node) {
            if (node == null) return 1;
            return Math.max(1, node.getParallel() * node.getCombinedParallelMultiplier());
        }

        default int getDefaultParallel(CoreModelNode node) {
            return 1;
        }

        default void autoTuneParallel(CoreModelNode node) {
        }

        default boolean supportsSteamMode(CoreModelNode node) {
            return false;
        }

        default void onSteamModeChanged(CoreModelNode node, CoreModelTypes.SteamMode oldMode, CoreModelTypes.SteamMode newMode) {
        }

        default double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
            return defaultRate;
        }

        default double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
            return defaultRate;
        }

        default int getMaxParallelCapacity(CoreModelNode node) {
            return 1;
        }

        default double computeEffectiveOutputChance(CoreModelNode node, int outputIndex, double defaultChance) {
            return defaultChance;
        }

        default double computeEffectiveInputChance(CoreModelNode node, int inputIndex, double defaultChance) {
            return defaultChance;
        }

        default boolean isBoilerRecipe(CoreModelNode node) {
            return false;
        }

        default boolean isLiquidBoilerRecipe(CoreModelNode node) {
            return false;
        }

        default boolean isTurbine(CoreModelNode node) {
            return false;
        }

        default boolean isLargeTurbine(CoreModelNode node) {
            return false;
        }

        default boolean isGenerator(CoreModelNode node) {
            return false;
        }

        default double getGeneratorMaxPower(CoreModelNode node) {
            return 0.0;
        }

        default String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
            if (node == null) return "";
            if (node.getEnergyType() == CoreModelTypes.Energy.NONE) {
                return Component.translatable("gui.gtcalcboard.energy_passive_stat").getString();
            }
            if (node.getEnergyType() == CoreModelTypes.Energy.HEAT_OR_SELF) {
                return (node.getEfficiency() < 0.999)
                        ? String.format(java.util.Locale.ROOT, "§e♨%.0f%%", node.getEfficiency() * 100.0)
                        : "§6♨";
            }
            String eutStr = displayMode != null ? displayMode.formatNodePower(node) : "";
            return (node.getEfficiency() < 0.999)
                    ? String.format(java.util.Locale.ROOT, "§e⚡%.0f%% %s", node.getEfficiency() * 100.0, eutStr)
                    : eutStr;
        }

        default List<Component> buildEnergyTooltip(CoreModelNode node) {
            return List.of();
        }

        default boolean isFusion(CoreModelNode node) {
            return false;
        }

        default int getFusionTier(CoreModelNode node) {
            return 0;
        }

        default CoreModelTypes.Voltage getMinFusionVoltageTier(CoreModelNode node) {
            return null;
        }

        default CoreModelTypes.Voltage sanitizeTargetTier(CoreModelNode node, CoreModelTypes.Voltage requestedTier) {
            return requestedTier;
        }
    }

    /**
     * Provider interface for modular hardware addons (coils, rotors, reflectors, hatches, augments).
     */
    public interface HardwareAddons extends Extension {

        default void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
        }

        default boolean supportsAddons(CoreModelNode node) {
            return !getApplicableAddonCategories(node).isEmpty();
        }

        default List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
            return List.of();
        }

        default boolean isAddonCompatible(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return false;
            if (addon.getCategory().equals(CoreCatalogAddon.Category.CUSTOM)) return true;
            return getApplicableAddonCategories(node).contains(addon.getCategory());
        }

        default boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
            return isAddonCompatible(node, addon);
        }

        default void onAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            if (addon.getCategory() == CoreCatalogAddon.Category.COIL ||
                    addon.getCategory() == CoreCatalogAddon.Category.ROTOR ||
                    addon.getCategory() == CoreCatalogAddon.Category.REFLECTOR ||
                    addon.getCategory() == CoreCatalogAddon.Category.PARALLEL ||
                    addon.getCategory() == CoreCatalogAddon.Category.MAINTENANCE ||
                    addon.getCategory() == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT ||
                    addon.isThermalUpgradeKit()) {
                node.getAddons().removeIf(a -> a.getCategory() == addon.getCategory() || (addon.isThermalUpgradeKit() && a.isThermalUpgradeKit()) || a.getId().equals(addon.getId()));
            } else if (addon.getCategory() != CoreCatalogAddon.Category.ENERGY_HATCH &&
                    addon.getCategory() != CoreCatalogAddon.Category.THERMAL_AUGMENT &&
                    !addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET)) {
                node.getAddons().removeIf(a -> a.getId().equals(addon.getId()));
            }
            node.getAddons().add(addon);
            node.markOverclockDirty();
        }

        default void onAddonRemoved(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            node.markOverclockDirty();
        }

        default void onAddonsUpdated(CoreModelNode node) {
        }

        default List<CoreCatalogAddon> getResetAddonCards(CoreModelNode node) {
            return List.of();
        }

        default void handleInstallAddon(CoreModelNode node, CoreCatalogAddon addon, boolean shiftClick) {
            if (node == null || addon == null) return;
            if (!node.isMultiblock() && node.hasMultiblockOption() && addon.getCategory() != CoreCatalogAddon.Category.CUSTOM && addon.getCategory() != CoreCatalogAddon.Category.THERMAL_AUGMENT) {
                node.setMultiblock(true);
                ResourceLocation mbWs = node.getMultiblockWorkstation();
                if (mbWs != null) {
                    node.setMachineIcon(mbWs);
                }
            }
            onAddonInstalled(node, addon.copy());
        }

        default void handleUninstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            node.removeOneAddon(addon.getId());
            onAddonRemoved(node, addon);
        }

        default boolean isAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return false;
            return node.getAddons().stream().anyMatch(a -> a.getId().equals(addon.getId()));
        }

        default int getAddonInstalledCount(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return 0;
            return (int) node.getAddons().stream().filter(a -> a.getId().equals(addon.getId())).count();
        }

        default String formatAddonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
            if (addon == null) return "";
            if (addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET)) {
                return String.format("Magnetic Force: %dx", addon.getMagneticForce());
            }
            if (addon.getCategory().equals(CoreCatalogAddon.Category.PARALLEL)) {
                return String.format("Parallel: %dx", addon.getParallelMultiplier());
            }
            return "";
        }

        default void buildAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
        }

        default String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
            if (addon == null) return "";
            if (addon.getCategory() == CoreCatalogAddon.Category.REFLECTOR) {
                return String.format("§b⚡Tier %d", addon.getReflectorTier());
            }
            if (addon.getCategory().equals(CoreCatalogAddon.Category.THREADING)) {
                return "§a⚡Thread";
            }
            if (addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET)) {
                return String.format("§b⚡%dx", addon.getMagneticForce());
            }
            if (addon.getCategory().equals(CoreCatalogAddon.Category.PARALLEL)) {
                return String.format("§a⚡%dx", addon.getParallelMultiplier());
            }
            return "";
        }

        default CoreCatalogAddon tailorAddon(CoreCatalogAddon addon, CoreModelNode targetNode) {
            return addon;
        }
    }

    /**
     * Marker interface for all modular capability extensions decoupled from the core Adapter SPI.
     */
    public interface Extension {
    }

    /**
     * Provider interface for multiblock structure detection, 3D structure scanning, and Bill of Materials (BOM) resolution.
     */
    public interface PartsProvider extends Extension {

        default void scanMultiblocks(Object emiRecipeManager) {
        }

        default void scanMultiblockStructures() {
        }

        default CoreCatalogParts.StructureDef scanMultiblockStructure(ResourceLocation machineId) {
            return null;
        }

        default CoreCatalogParts.Category classifyBOMPart(ResourceLocation itemId) {
            return null;
        }

        default void accumulateStructureSlots(ResourceLocation itemId, CoreCatalogParts.Category category, int amount, CoreCatalogParts.Structures.StructureSlotCounts slots) {
        }

        default void populateExtraBOMParts(CoreModelNode node, List<CoreCatalogParts.StructurePart> parts) {
        }

        default List<CoreCatalogParts.StructurePart> resolveStructureParts(CoreModelNode node, boolean dualLowerTierEnergyHatches) {
            return resolveStructureParts(node, dualLowerTierEnergyHatches, com.gtceu.calcboard.CoreCatalogParts.HatchTierMode.MATCH_MACHINE);
        }

        default List<CoreCatalogParts.StructurePart> resolveStructureParts(CoreModelNode node, boolean dualLowerTierEnergyHatches, com.gtceu.calcboard.CoreCatalogParts.HatchTierMode hatchTierMode) {
            List<CoreCatalogParts.StructurePart> list = new ArrayList<>();
            if (node == null) return list;

            ResourceLocation machineId = node.getMachineIcon();
            if (machineId == null && !node.getAvailableWorkstations().isEmpty()) {
                machineId = node.getAvailableWorkstations().get(0);
            }

            CoreModelTypes.Voltage targetTier = node.getTargetTier() != null ? node.getTargetTier() : node.getRecipeTier();
            if (targetTier != null) {
                ResourceLocation tieredWs = node.getWorkstationForTierFromList(targetTier);
                if (tieredWs != null) {
                    machineId = tieredWs;
                }
            }

            if (machineId != null && isLikelyMachineOrStructure(node, machineId)) {
                String displayName = CoreCatalogParts.Structures.formatMachineName(machineId.getPath());
                list.add(new CoreCatalogParts.StructurePart(
                        machineId,
                        displayName,
                        1,
                        CoreCatalogParts.Category.CONTROLLER
                ));
            }

            Map<ResourceLocation, Integer> addonCounts = new LinkedHashMap<>();
            Map<ResourceLocation, String> addonNames = new LinkedHashMap<>();
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon != null && addon.getItemIcon() != null) {
                    ResourceLocation icon = addon.getItemIcon();
                    addonCounts.merge(icon, 1, Integer::sum);
                    addonNames.put(icon, addon.getName());
                }
            }
            for (var entry : addonCounts.entrySet()) {
                ResourceLocation icon = entry.getKey();
                int count = entry.getValue();
                String partName = addonNames.getOrDefault(icon, icon.getPath());
                CoreCatalogParts.Category pCat = CoreCatalogParts.Structures.classifyPart(icon);
                list.add(new CoreCatalogParts.StructurePart(icon, partName, count, pCat));
            }

            populateExtraBOMParts(node, list);
            return list;
        }

        default boolean isLikelyMachineOrStructure(CoreModelNode node, ResourceLocation machineId) {
            if (machineId == null) return false;
            String path = machineId.getPath().toLowerCase(Locale.ROOT);
            if (path.equals("air") || path.equals("barrier") || path.equals("structure_void")) return false;

            if (node != null) {
                if (node.isMultiblock() || node.isGenerator()) return true;
                if (node.getEnergyType() != CoreModelTypes.Energy.NONE) return true;
                if (!node.getAddons().isEmpty()) return true;
                if (node.getSteamMode() != null && node.getSteamMode().isSteam()) return true;
            }

            if (CoreCatalogMultiblocks.isMultiblock(machineId)) return true;
            if (CoreCatalogParts.Structures.getStructure(machineId) != null) return true;

            return false;
        }

        default List<ResourceLocation> getMultiblockWorkstations(CoreModelNode node) {
            return List.of();
        }

        default ResourceLocation getPreferredMultiblockWorkstation(CoreModelNode node, List<ResourceLocation> availableWorkstations) {
            if (availableWorkstations == null || availableWorkstations.isEmpty()) return null;
            return availableWorkstations.get(0);
        }

        default int getMultiblockCount(CoreModelNode node, int baseMachineCount) {
            return baseMachineCount;
        }
    }

    /**
     * Provider interface for dynamic hardware port projections.
     * Synthesizes effective runtime ports from immutable base recipe specifications
     * and current node hardware configuration.
     */
    public interface PortProjection extends Extension {

        default List<CoreModelPorts.Projected> projectInputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (baseSpec == null || baseSpec.baseInputs() == null) {
                return Collections.emptyList();
            }
            List<CoreModelPorts.Projected> list = new ArrayList<>(baseSpec.baseInputs().size());
            for (int i = 0; i < baseSpec.baseInputs().size(); i++) {
                list.add(CoreModelPorts.Projected.ofCore(baseSpec.baseInputs().get(i), i));
            }
            return Collections.unmodifiableList(list);
        }

        default List<CoreModelPorts.Projected> projectOutputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (baseSpec == null || baseSpec.baseOutputs() == null) {
                return Collections.emptyList();
            }
            List<CoreModelPorts.Projected> list = new ArrayList<>(baseSpec.baseOutputs().size());
            for (int i = 0; i < baseSpec.baseOutputs().size(); i++) {
                list.add(CoreModelPorts.Projected.ofCore(baseSpec.baseOutputs().get(i), i));
            }
            return Collections.unmodifiableList(list);
        }

        default List<CoreModelRecipe.Stack> sanitizeLegacyCoreInputs(CoreModelNode node, List<CoreModelRecipe.Stack> savedInputs) {
            if (savedInputs == null) return Collections.emptyList();
            List<CoreModelRecipe.Stack> copy = new ArrayList<>(savedInputs.size());
            for (CoreModelRecipe.Stack stack : savedInputs) {
                copy.add(stack.copy());
            }
            return copy;
        }
    }

    /**
     * Service Provider Interface for external recipe viewer abstractions (EMI, JEI, REI).
     * Enables core domain catalogs and BOM builders to discover recipes, structures,
     * and category workstations without coupling to external viewer APIs.
     */
    public interface ViewerBridge {

        String getViewerId();

        boolean isAvailable();

        boolean isRecipeBakingComplete();

        default void discoverMultiblockStructures(Consumer<CoreCatalogParts.StructureDef> consumer) {
        }

        default void discoverCategoryWorkstations(BiConsumer<ResourceLocation, ResourceLocation> workstationConsumer) {
        }

        default void discoverRecipeOutputs(Consumer<ItemStack> outputConsumer) {
        }

        default boolean extractRecipeOutputs(Object recipe, List<ItemStack> outputs) {
            return false;
        }

        default void discoverMultiblockRecipes(BiConsumer<ResourceLocation, Object> multiblockRecipeConsumer) {
        }

        default void discoverMultiblockControllers(Consumer<ResourceLocation> controllerConsumer) {
        }

        default ResourceLocation findMachineIcon(Object recipe) {
            return null;
        }

        default List<ResourceLocation> findAllWorkstations(Object recipe) {
            return List.of();
        }

        default void invalidateTextCaches() {
        }
    }

    /**
     * Registry and coordinator for active {@link ViewerBridge} implementations.
     */
    public static final class ViewerBridges {

        private static final List<ViewerBridge> BRIDGES = new CopyOnWriteArrayList<>();
        private static final Map<String, ViewerBridge> BRIDGE_MAP = new ConcurrentHashMap<>();
        private static boolean initialized = false;

        private ViewerBridges() {}

        public static synchronized void init() {
            if (initialized) return;
            initialized = true;

            // Discover EMI bridge
            try {
                Class<?> emiBridge = Class.forName("com.gtceu.calcboard.ViewerEmiBridge");
                Method m = emiBridge.getMethod("getInstance");
                Object inst = m.invoke(null);
                if (inst instanceof ViewerBridge bridge) {
                    register(bridge);
                }
            } catch (Throwable ignored) {}

            // Discover JEI bridge
            try {
                Class<?> jeiBridge = Class.forName("com.gtceu.calcboard.ViewerJeiBridge");
                Method m = jeiBridge.getMethod("getInstance");
                Object inst = m.invoke(null);
                if (inst instanceof ViewerBridge bridge) {
                    register(bridge);
                }
            } catch (Throwable ignored) {}
        }

        public static synchronized void register(ViewerBridge bridge) {
            if (bridge == null) return;
            BRIDGES.removeIf(b -> b.getViewerId().equals(bridge.getViewerId()));
            BRIDGES.add(bridge);
            BRIDGE_MAP.put(bridge.getViewerId(), bridge);
        }

        public static List<ViewerBridge> getActiveBridges() {
            init();
            List<ViewerBridge> active = new ArrayList<>();
            for (ViewerBridge b : BRIDGES) {
                if (b.isAvailable()) {
                    active.add(b);
                }
            }
            return Collections.unmodifiableList(active);
        }

        public static ViewerBridge getActiveBridge() {
            init();
            for (ViewerBridge b : BRIDGES) {
                if (b.isAvailable()) {
                    return b;
                }
            }
            return null;
        }

        public static void invalidateAllTextCaches() {
            for (ViewerBridge b : getActiveBridges()) {
                b.invalidateTextCaches();
            }
        }
    }
}
