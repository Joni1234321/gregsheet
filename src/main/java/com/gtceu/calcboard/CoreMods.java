package com.gtceu.calcboard;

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

/** The registry of mod adapters; the adapters themselves are found at run time so this file needs no optional mod. */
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
        register(fallbackAdapter);
        try {
            Class.forName("com.gtceu.calcboard.Compat").getMethod("registerBuiltinAdapters").invoke(null);
        } catch (Throwable ignored) {}
        // Adapters from other mods and KubeJS
        try {
            var event = new CoreModelEvents.AdapterRegister();
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event);
            event.getRegisteredAdapters().forEach(CoreMods::register);
        } catch (Throwable ignored) {}
    }

    public static synchronized void register(Adapter adapter) {
        if (adapter == null) return;
        ADAPTERS.removeIf(a -> a.getModId().equals(adapter.getModId()));
        ADAPTERS.add(adapter);
        ADAPTERS.sort((a, b) -> Integer.compare(b.getPriority(), a.getPriority()));
        ADAPTER_MAP.put(adapter.getModId(), adapter);
        try {
            adapter.initialize();
        } catch (Throwable ignored) {} // an adapter's mod may be missing or broken
    }

    public static List<Adapter> getAllLoadedAdapters() {
        init();
        return ADAPTERS.stream().filter(Adapter::isLoaded).toList();
    }

    public static List<Adapter> getAdapters() {
        return getAllLoadedAdapters();
    }

    public static void setFallbackAdapter(Adapter fallback) {
        if (fallback != null) fallbackAdapter = fallback;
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
            if (!a.isGenericFallback() && a.isLoaded() && a.handlesCategory(categoryId)) return true;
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
            if (a.isLoaded() && a.handlesCategory(categoryId)) return a;
        }
        return fallbackAdapter;
    }

    public static ResourceLocation getRecipeCategoryIdForMachine(ResourceLocation machineId) {
        if (machineId == null) return null;
        init();
        for (Adapter a : ADAPTERS) {
            ResourceLocation catId = a.isLoaded() ? a.getRecipeCategoryIdForMachine(machineId) : null;
            if (catId != null) return catId;
        }
        return null;
    }

    public static Adapter getAdapterForNode(CoreModelNode node) {
        if (node == null) return fallbackAdapter;
        Adapter cached = node.getCachedModAdapter();
        if (cached != null) return cached;
        init();
        Adapter found = fallbackAdapter;
        for (Adapter a : ADAPTERS) {
            if (a.isLoaded() && a.handlesNode(node)) {
                found = a;
                break;
            }
        }
        node.setCachedModAdapter(found);
        return found;
    }

    public static <T extends Extension> Optional<T> findExtension(CoreModelNode node, Class<T> extensionClass) {
        return getAdapterForNode(node).getExtension(extensionClass);
    }

    public static void accumulateStructureSlots(ResourceLocation itemId, CoreCatalogParts.Category category, int amount, CoreCatalogParts.Structures.StructureSlotCounts slots) {
        init();
        for (Adapter a : ADAPTERS) {
            if (a.isLoaded() && a.hasExtension(PartsProvider.class)) {
                a.accumulateStructureSlots(itemId, category, amount, slots);
            }
        }
    }

    /** Takes every node no other adapter claims. */
    private static class DefaultFallbackAdapter implements Adapter {
        @Override public String getModId() { return "calcboard_fallback"; }

        @Override public int getPriority() { return -1000; }

        @Override public boolean isGenericFallback() { return true; }

        @Override public boolean isLoaded() { return true; }

        @Override public boolean handlesCategory(ResourceLocation categoryId) { return false; }

        @Override public boolean handlesNode(CoreModelNode node) { return true; }
    }

    /** What a mod adapter can do; each area is its own extension interface. */
    public interface Adapter extends
            HardwareAddons,
            PartsProvider,
            EnergySimulation,
            CompoundRecipes,
            Boosters,
            CapabilityMatrixProvider,
            PortProjection {

        String getModId();

        default int getPriority() { return 100; }
        default boolean isGenericFallback() { return false; }

        boolean isLoaded();

        boolean handlesCategory(ResourceLocation categoryId);

        boolean handlesNode(CoreModelNode node);

        default void initialize() {}
        default void invalidateTextCaches() {}

        default int calculateTierDelta(CoreModelNode node, CoreModelTypes.Voltage targetTier, CoreModelTypes.Voltage recipeTier) {
            if (targetTier == null || recipeTier == null) return 0;
            return Math.max(0, targetTier.ordinal() - recipeTier.ordinal());
        }

        default boolean isMultiblock(ResourceLocation machineId) { return false; }
        default boolean isCoilMultiblock(ResourceLocation machineId) { return false; }
        default boolean canUseCoils(CoreModelNode node) { return true; }
        default boolean isCombustionEngine(ResourceLocation machineId) { return false; }
        default boolean isTurbine(ResourceLocation machineId) { return false; }
        default boolean isPlasmaTurbine(CoreModelNode node) { return false; }
        default boolean isCombustionMachine(CoreModelNode node) { return false; }
        default boolean isThermalMachine(CoreModelNode node) { return false; }
        default boolean hasTurbineSignature(ResourceLocation machineId, ResourceLocation alias) { return false; }
        default boolean isThreadingAvailable(CoreModelNode node) { return false; }
        default boolean hasThreading(CoreModelNode node) { return false; }
        default void setThreadingActive(CoreModelNode node, boolean active) {}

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
            if (extensionClass == null || !extensionClass.isInstance(this)) return Optional.empty();
            Set<Class<? extends Extension>> supported = getSupportedExtensions();
            return supported != null && supported.contains(extensionClass) ? Optional.of((T) this) : Optional.empty();
        }

        default <T> boolean hasExtension(Class<T> extensionClass) { return getExtension(extensionClass).isPresent(); }

        default ResourceLocation getWorkstationForTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            return node == null || tier == null ? null : node.getWorkstationForTierFromList(tier);
        }

        default CoreModelTypes.Voltage getMinimumWorkstationTier(CoreModelNode node) { return null; }
        default ResourceLocation getRecipeCategoryIdForMachine(ResourceLocation machineId) { return null; }
        default void onAttach(CoreModelNode node) {}
        default void onDetach(CoreModelNode node) {}
        default void onMachineIconChanged(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {}
        default boolean hasNativePerfectOverclock(ResourceLocation machineId) { return false; }
        default boolean validateNode(CoreModelNode node, List<Component> warnings) { return true; }
        default boolean validateNode(CoreModelNode node, CoreModelGraph graph, List<Component> warnings) { return validateNode(node, warnings); }
        default void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {}
    }

    /** Booster, catalyst and oxidizer controls on a card (Star Technology turbines use them). */
    public interface Boosters extends Extension {

        default boolean supportsBoosterControl(CoreModelNode node) { return false; }
        default Component getBoosterDisplayComponent(CoreModelNode node) { return null; }
        default void cycleBooster(CoreModelNode node, int direction) {}
        default void syncBoosterInputs(CoreModelNode node) {}
        default int getBoosterBackgroundColor(CoreModelNode node, boolean isHovered) { return isHovered ? 0xFF2A303C : 0xFF1E222D; }
        default int getBoosterBorderColor(CoreModelNode node, boolean isHovered) { return isHovered ? 0xFF6B7B96 : 0xFF353C4D; }
        default int getBoosterTextColor(CoreModelNode node, boolean isHovered) { return 0xFFFFFFFF; }
        default void buildBoosterTooltip(CoreModelNode node, List<Component> tooltip) {}
    }

    /** Adds to the category capability matrix and registers synthetic EMI recipes. */
    public interface CapabilityMatrixProvider extends Extension {

        default void enrichCapabilities(CoreCatalogCapabilities matrix, Object emiRecipeManager) {}
    }

    /** Compound (multi-step) recipes and recipe detail fixes. */
    public interface CompoundRecipes extends Extension {

        default boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) { return false; }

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

    /** Energy forms (EU, FE, SU, steam), overclocking, parallels and machine power. */
    public interface EnergySimulation extends Extension {

        default CoreModelTypes.Energy getEnergyType(CoreModelNode node) { return CoreModelTypes.Energy.ELECTRIC_EU; }

        default CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
            if (node == null) return new CoreModelTypes.Overclock.OverclockResult(0, 0, 1.0, 0);
            if (isGenerator) return new CoreModelTypes.Overclock.OverclockResult(node.getBaseDurationTicks(), node.getBaseEUt(), 1.0, 0);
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
            return node == null ? 1 : Math.max(1, node.getParallel() * node.getCombinedParallelMultiplier());
        }

        default int getDefaultParallel(CoreModelNode node) { return 1; }
        default void autoTuneParallel(CoreModelNode node) {}
        default boolean supportsSteamMode(CoreModelNode node) { return false; }
        default void onSteamModeChanged(CoreModelNode node, CoreModelTypes.SteamMode oldMode, CoreModelTypes.SteamMode newMode) {}

        default double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
            return defaultRate;
        }

        default double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
            return defaultRate;
        }

        default int getMaxParallelCapacity(CoreModelNode node) { return 1; }
        default double computeEffectiveOutputChance(CoreModelNode node, int outputIndex, double defaultChance) { return defaultChance; }
        default double computeEffectiveInputChance(CoreModelNode node, int inputIndex, double defaultChance) { return defaultChance; }
        default boolean isBoilerRecipe(CoreModelNode node) { return false; }
        default boolean isLiquidBoilerRecipe(CoreModelNode node) { return false; }
        default boolean isTurbine(CoreModelNode node) { return false; }
        default boolean isLargeTurbine(CoreModelNode node) { return false; }
        default boolean isGenerator(CoreModelNode node) { return false; }
        default double getGeneratorMaxPower(CoreModelNode node) { return 0.0; }

        default String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
            if (node == null) return "";
            if (node.getEnergyType() == CoreModelTypes.Energy.NONE) return Component.translatable("gui.gtcalcboard.energy_passive_stat").getString();
            boolean reduced = node.getEfficiency() < 0.999;
            if (node.getEnergyType() == CoreModelTypes.Energy.HEAT_OR_SELF) {
                return reduced ? String.format(Locale.ROOT, "§e♨%.0f%%", node.getEfficiency() * 100.0) : "§6♨";
            }
            String eutStr = displayMode != null ? displayMode.formatNodePower(node) : "";
            return reduced ? String.format(Locale.ROOT, "§e⚡%.0f%% %s", node.getEfficiency() * 100.0, eutStr) : eutStr;
        }

        default List<Component> buildEnergyTooltip(CoreModelNode node) { return List.of(); }
        default boolean isFusion(CoreModelNode node) { return false; }
        default int getFusionTier(CoreModelNode node) { return 0; }
        default CoreModelTypes.Voltage getMinFusionVoltageTier(CoreModelNode node) { return null; }
        default CoreModelTypes.Voltage sanitizeTargetTier(CoreModelNode node, CoreModelTypes.Voltage requestedTier) { return requestedTier; }
    }

    /** Hardware addons: coils, rotors, reflectors, hatches, augments. */
    public interface HardwareAddons extends Extension {

        default void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {}
        default boolean supportsAddons(CoreModelNode node) { return !getApplicableAddonCategories(node).isEmpty(); }
        default List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) { return List.of(); }

        default boolean isAddonCompatible(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return false;
            return addon.getCategory().equals(CoreCatalogAddon.Category.CUSTOM) || getApplicableAddonCategories(node).contains(addon.getCategory());
        }

        default boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) { return isAddonCompatible(node, addon); }

        /** One-per-machine kinds replace the old one; hatches, augments and magnets stack; anything else replaces the same item. */
        default void onAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            CoreCatalogAddon.Category cat = addon.getCategory();
            if (cat == CoreCatalogAddon.Category.COIL || cat == CoreCatalogAddon.Category.ROTOR || cat == CoreCatalogAddon.Category.REFLECTOR
                    || cat == CoreCatalogAddon.Category.PARALLEL || cat == CoreCatalogAddon.Category.MAINTENANCE
                    || cat == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT || addon.isThermalUpgradeKit()) {
                node.getAddons().removeIf(a -> a.getCategory() == cat || (addon.isThermalUpgradeKit() && a.isThermalUpgradeKit()) || a.getId().equals(addon.getId()));
            } else if (cat != CoreCatalogAddon.Category.ENERGY_HATCH && cat != CoreCatalogAddon.Category.THERMAL_AUGMENT && !cat.equals(CoreCatalogAddon.Category.MAGNET)) {
                node.getAddons().removeIf(a -> a.getId().equals(addon.getId()));
            }
            node.getAddons().add(addon);
            node.markOverclockDirty();
        }

        default void onAddonRemoved(CoreModelNode node, CoreCatalogAddon addon) {
            if (node != null && addon != null) node.markOverclockDirty();
        }

        default void onAddonsUpdated(CoreModelNode node) {}
        default List<CoreCatalogAddon> getResetAddonCards(CoreModelNode node) { return List.of(); }

        default void handleInstallAddon(CoreModelNode node, CoreCatalogAddon addon, boolean shiftClick) {
            if (node == null || addon == null) return;
            if (!node.isMultiblock() && node.hasMultiblockOption() && addon.getCategory() != CoreCatalogAddon.Category.CUSTOM && addon.getCategory() != CoreCatalogAddon.Category.THERMAL_AUGMENT) {
                node.setMultiblock(true);
                ResourceLocation mbWs = node.getMultiblockWorkstation();
                if (mbWs != null) node.setMachineIcon(mbWs);
            }
            onAddonInstalled(node, addon.copy());
        }

        default void handleUninstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            node.removeOneAddon(addon.getId());
            onAddonRemoved(node, addon);
        }

        default boolean isAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) { return getAddonInstalledCount(node, addon) > 0; }

        default int getAddonInstalledCount(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return 0;
            return (int) node.getAddons().stream().filter(a -> a.getId().equals(addon.getId())).count();
        }

        default String formatAddonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
            if (addon == null) return "";
            if (addon.getCategory().equals(CoreCatalogAddon.Category.MAGNET)) return String.format("Magnetic Force: %dx", addon.getMagneticForce());
            if (addon.getCategory().equals(CoreCatalogAddon.Category.PARALLEL)) return String.format("Parallel: %dx", addon.getParallelMultiplier());
            return "";
        }

        default void buildAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {}

        default String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
            if (addon == null) return "";
            CoreCatalogAddon.Category cat = addon.getCategory();
            if (cat == CoreCatalogAddon.Category.REFLECTOR) return String.format("§b⚡Tier %d", addon.getReflectorTier());
            if (cat.equals(CoreCatalogAddon.Category.THREADING)) return "§a⚡Thread";
            if (cat.equals(CoreCatalogAddon.Category.MAGNET)) return String.format("§b⚡%dx", addon.getMagneticForce());
            if (cat.equals(CoreCatalogAddon.Category.PARALLEL)) return String.format("§a⚡%dx", addon.getParallelMultiplier());
            return "";
        }

        default CoreCatalogAddon tailorAddon(CoreCatalogAddon addon, CoreModelNode targetNode) { return addon; }
    }

    /** Marks the adapter extension interfaces. */
    public interface Extension {
    }

    /** Multiblock structures and the parts list. */
    public interface PartsProvider extends Extension {

        default void scanMultiblocks(Object emiRecipeManager) {}
        default void scanMultiblockStructures() {}
        default CoreCatalogParts.StructureDef scanMultiblockStructure(ResourceLocation machineId) { return null; }
        default CoreCatalogParts.Category classifyBOMPart(ResourceLocation itemId) { return null; }
        default void accumulateStructureSlots(ResourceLocation itemId, CoreCatalogParts.Category category, int amount, CoreCatalogParts.Structures.StructureSlotCounts slots) {}
        default void populateExtraBOMParts(CoreModelNode node, List<CoreCatalogParts.StructurePart> parts) {}

        default List<CoreCatalogParts.StructurePart> resolveStructureParts(CoreModelNode node, boolean dualLowerTierEnergyHatches) {
            return resolveStructureParts(node, dualLowerTierEnergyHatches, CoreCatalogParts.HatchTierMode.MATCH_MACHINE);
        }

        /** The controller (at the machine's tier) and one line per kind of installed addon. */
        default List<CoreCatalogParts.StructurePart> resolveStructureParts(CoreModelNode node, boolean dualLowerTierEnergyHatches, CoreCatalogParts.HatchTierMode hatchTierMode) {
            List<CoreCatalogParts.StructurePart> list = new ArrayList<>();
            if (node == null) return list;

            ResourceLocation machineId = node.getMachineIcon();
            if (machineId == null && !node.getAvailableWorkstations().isEmpty()) machineId = node.getAvailableWorkstations().get(0);
            CoreModelTypes.Voltage targetTier = node.getTargetTier() != null ? node.getTargetTier() : node.getRecipeTier();
            ResourceLocation tieredWs = targetTier != null ? node.getWorkstationForTierFromList(targetTier) : null;
            if (tieredWs != null) machineId = tieredWs;
            if (machineId != null && isLikelyMachineOrStructure(node, machineId)) {
                list.add(new CoreCatalogParts.StructurePart(machineId, CoreCatalogParts.Structures.formatMachineName(machineId.getPath()), 1,
                        CoreCatalogParts.Category.CONTROLLER));
            }

            Map<ResourceLocation, Integer> addonCounts = new LinkedHashMap<>();
            Map<ResourceLocation, String> addonNames = new LinkedHashMap<>();
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon == null || addon.getItemIcon() == null) continue;
                addonCounts.merge(addon.getItemIcon(), 1, Integer::sum);
                addonNames.put(addon.getItemIcon(), addon.getName());
            }
            addonCounts.forEach((icon, count) -> list.add(new CoreCatalogParts.StructurePart(icon, addonNames.getOrDefault(icon, icon.getPath()), count,
                    CoreCatalogParts.Structures.classifyPart(icon))));

            populateExtraBOMParts(node, list);
            return list;
        }

        default boolean isLikelyMachineOrStructure(CoreModelNode node, ResourceLocation machineId) {
            if (machineId == null) return false;
            String path = machineId.getPath().toLowerCase(Locale.ROOT);
            if (path.equals("air") || path.equals("barrier") || path.equals("structure_void")) return false;

            if (node != null && (node.isMultiblock() || node.isGenerator() || node.getEnergyType() != CoreModelTypes.Energy.NONE
                    || !node.getAddons().isEmpty() || (node.getSteamMode() != null && node.getSteamMode().isSteam()))) return true;
            return CoreCatalogMultiblocks.isMultiblock(machineId) || CoreCatalogParts.Structures.getStructure(machineId) != null;
        }

        default List<ResourceLocation> getMultiblockWorkstations(CoreModelNode node) { return List.of(); }

        default ResourceLocation getPreferredMultiblockWorkstation(CoreModelNode node, List<ResourceLocation> availableWorkstations) {
            return availableWorkstations == null || availableWorkstations.isEmpty() ? null : availableWorkstations.get(0);
        }

        default int getMultiblockCount(CoreModelNode node, int baseMachineCount) { return baseMachineCount; }
    }

    /** The ports a node shows, made from its base recipe and its hardware. By default the recipe's own ports. */
    public interface PortProjection extends Extension {

        default List<CoreModelPorts.Projected> projectInputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            return baseSpec == null ? Collections.emptyList() : asIs(baseSpec.baseInputs());
        }

        default List<CoreModelPorts.Projected> projectOutputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            return baseSpec == null ? Collections.emptyList() : asIs(baseSpec.baseOutputs());
        }

        private static List<CoreModelPorts.Projected> asIs(List<CoreModelRecipe.Stack> stacks) {
            if (stacks == null) return Collections.emptyList();
            List<CoreModelPorts.Projected> list = new ArrayList<>(stacks.size());
            for (int i = 0; i < stacks.size(); i++) list.add(CoreModelPorts.Projected.ofCore(stacks.get(i), i));
            return Collections.unmodifiableList(list);
        }

        default List<CoreModelRecipe.Stack> sanitizeLegacyCoreInputs(CoreModelNode node, List<CoreModelRecipe.Stack> savedInputs) {
            if (savedInputs == null) return Collections.emptyList();
            List<CoreModelRecipe.Stack> copy = new ArrayList<>(savedInputs.size());
            for (CoreModelRecipe.Stack stack : savedInputs) copy.add(stack.copy());
            return copy;
        }
    }

    /** A recipe viewer (EMI, JEI) as the catalogs and the parts list see it, without its API. */
    public interface ViewerBridge {

        String getViewerId();

        boolean isAvailable();

        boolean isRecipeBakingComplete();

        default void discoverMultiblockStructures(Consumer<CoreCatalogParts.StructureDef> consumer) {}
        default void discoverCategoryWorkstations(BiConsumer<ResourceLocation, ResourceLocation> workstationConsumer) {}
        default void discoverRecipeOutputs(Consumer<ItemStack> outputConsumer) {}
        default boolean extractRecipeOutputs(Object recipe, List<ItemStack> outputs) { return false; }
        default void discoverMultiblockControllers(Consumer<ResourceLocation> controllerConsumer) {}
        default ResourceLocation findMachineIcon(Object recipe) { return null; }
        default List<ResourceLocation> findAllWorkstations(Object recipe) { return List.of(); }
        default void invalidateTextCaches() {}
    }

    /** The registered recipe viewer bridges. */
    public static final class ViewerBridges {

        private static final List<ViewerBridge> BRIDGES = new CopyOnWriteArrayList<>();
        private static final Map<String, ViewerBridge> BRIDGE_MAP = new ConcurrentHashMap<>();
        private static boolean initialized = false;

        private ViewerBridges() {}

        public static synchronized void init() {
            if (initialized) return;
            initialized = true;
            for (String name : new String[] {"com.gtceu.calcboard.ViewerEmiBridge", "com.gtceu.calcboard.ViewerJeiBridge"}) {
                try {
                    if (Class.forName(name).getMethod("getInstance").invoke(null) instanceof ViewerBridge bridge) register(bridge);
                } catch (Throwable ignored) {} // that viewer is not installed
            }
        }

        public static synchronized void register(ViewerBridge bridge) {
            if (bridge == null) return;
            BRIDGES.removeIf(b -> b.getViewerId().equals(bridge.getViewerId()));
            BRIDGES.add(bridge);
            BRIDGE_MAP.put(bridge.getViewerId(), bridge);
        }

        public static List<ViewerBridge> getActiveBridges() {
            init();
            return BRIDGES.stream().filter(ViewerBridge::isAvailable).toList();
        }

        public static ViewerBridge getActiveBridge() {
            List<ViewerBridge> active = getActiveBridges();
            return active.isEmpty() ? null : active.get(0);
        }

        public static void invalidateAllTextCaches() {
            getActiveBridges().forEach(ViewerBridge::invalidateTextCaches);
        }
    }
}
