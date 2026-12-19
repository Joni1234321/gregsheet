package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;

/**
 * Mod Adapter facade for GregTech CEu Modern (GTCEu).
 * Manages GTCEu hardware addons, overclock physics, multiblock BOMs, and recipe conversion.
 */
public class CompatGregtech implements CoreMods.Adapter {

    static {
        Properties.init();

        CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.COIL, (id, name, desc, icon, tag) -> new CompatGregtechAddons.Coil(id, name, desc, icon));
        CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.ROTOR, (id, name, desc, icon, tag) -> new CompatGregtechAddons.Rotor(id, name, desc, icon));
        CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.REFLECTOR, (id, name, desc, icon, tag) -> new CompatGregtechAddons.Reflector(id, name, desc, icon));
        CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.PARALLEL, (id, name, desc, icon, tag) -> new CompatGregtechAddons.ParallelHatch(id, name, desc, icon));
        CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.ENERGY_HATCH, (id, name, desc, icon, tag) -> new CompatGregtechAddons.EnergyHatch(id, name, desc, icon));
        CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.HATCH_BUS, (id, name, desc, icon, tag) -> new CompatGregtechAddons.Hatch(id, name, desc, icon));

        Badges.registerAll();
    }

    public static final Set<ResourceLocation> VANILLA_COOKING_RECIPE_TYPES = Set.of(
            ResourceLocation.tryParse("minecraft:smelting"),
            ResourceLocation.tryParse("minecraft:blasting"),
            ResourceLocation.tryParse("minecraft:smoking"),
            ResourceLocation.tryParse("minecraft:campfire_cooking"),
            ResourceLocation.tryParse("minecraft:furnace")
    );

    @Override
    public String getModId() {
        return "gtceu";
    }

    @Override
    public int getPriority() {
        return 100;
    }

    @Override
    public void invalidateTextCaches() {
        com.gtceu.calcboard.CompatGregtechMultiblocks.StructureScanner.invalidateTextCaches();
    }

    @Override
    public boolean isLoaded() {
        try {
            if (ModList.get() != null) {
                return ModList.get().isLoaded("gtceu");
            }
        } catch (Throwable ignored) {}
        return true;
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        return CompatGregtechRecipes.Handler.isGTCategoryNamespace(categoryId.getNamespace());
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        if (com.gtceu.calcboard.CoreUtil.ModCompat.isCreateMachine(node)) return false;
        if (com.gtceu.calcboard.CompatThermal.Augments.isThermalMachine(node)) return false;
        if (node.getEnergyTypeOverride() == CoreModelTypes.Energy.KINETIC_SU) return false;
        if (CompatGregtechHardware.Fusion.isFusion(node)) return true;
        if (node.getRecipeCategoryId() != null && VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId())) {
            return true;
        }

        if (node.getMachineIcon() != null) {
            String ns = node.getMachineIcon().getNamespace().toLowerCase(Locale.ROOT);
            if (ns.equals("minecraft") || ns.equals("emi")) {
                return false;
            }
            if (CompatGregtechRecipes.Handler.isGTCategoryNamespace(ns)) {
                return true;
            }
        }
        if (node.getRecipeCategoryId() != null) {
            String ns = node.getRecipeCategoryId().getNamespace().toLowerCase(Locale.ROOT);
            if (ns.equals("minecraft") || ns.equals("emi")) {
                return false;
            }
            if (CompatGregtechRecipes.Handler.isGTCategoryNamespace(ns)) {
                return true;
            }
        }
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            if (ws != null && CompatGregtechRecipes.Handler.isGTCategoryNamespace(ws.getNamespace())) {
                return true;
            }
        }
        return node.getEnergyTypeOverride() == CoreModelTypes.Energy.ELECTRIC_EU || (node.getEnergyTypeOverride() == null && node.getBaseEUt() > 0 && (node.getMachineIcon() == null || !node.getMachineIcon().getNamespace().equals("minecraft")));
    }

    @Override
    public void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
        CompatGregtechAddons.Crawler.discoverAddons(collector, recipeOutputStacks);
    }

    @Override
    public void enrichCapabilities(CoreCatalogCapabilities matrix, Object emiRecipeManager) {
        CompatGregtechMachines.Capabilities.enrichCapabilities(matrix, emiRecipeManager);
    }

    @Override
    public void scanMultiblocks(Object emiRecipeManager) {
        CompatGregtechMultiblocks.Scanner.scan(emiRecipeManager);
    }

    @Override
    public void scanMultiblockStructures() {
        CompatGregtechMultiblocks.StructureScanner.scan();
    }

    @Override
    public CoreCatalogParts.StructureDef scanMultiblockStructure(ResourceLocation machineId) {
        return CompatGregtechMultiblocks.PartsResolver.scanMultiblockStructure(machineId);
    }

    @Override
    public CoreCatalogParts.Category classifyBOMPart(ResourceLocation itemId) {
        return CompatGregtechMultiblocks.PartsResolver.classifyBOMPart(itemId);
    }

    @Override
    public void accumulateStructureSlots(
            ResourceLocation itemId,
            CoreCatalogParts.Category category,
            int amount,
            com.gtceu.calcboard.CoreCatalogParts.Structures.StructureSlotCounts slots
    ) {
        CompatGregtechMultiblocks.PartsResolver.accumulateStructureSlots(itemId, category, amount, slots);
    }

    @Override
    public boolean isTurbine(CoreModelNode node) {
        return CompatGregtechTurbines.Physics.isTurbine(node);
    }

    @Override
    public boolean isLargeTurbine(CoreModelNode node) {
        return CompatGregtechTurbines.Physics.isLargeTurbine(node);
    }

    public static void syncTurbineMachineIcon(CoreModelNode node) {
        CompatGregtechTurbines.Physics.syncTurbineMachineIcon(node);
    }

    @Override
    public boolean isGenerator(CoreModelNode node) {
        if (node == null) return false;
        if (CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon()) || CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId())) {
            return false;
        }
        return node.isGenerator() || CompatGregtechTurbines.Physics.isTurbine(node) || node.getBaseEUt() < 0;
    }

    @Override
    public double getGeneratorMaxPower(CoreModelNode node) {
        return CompatGregtechTurbines.Physics.getGeneratorMaxEUt(node);
    }

    @Override
    public double computeEffectiveOutputChance(CoreModelNode node, int outputIndex, double defaultChance) {
        return CompatGregtechPower.computeEffectiveOutputChance(node, outputIndex, defaultChance);
    }

    @Override
    public int getMaxParallelCapacity(CoreModelNode node) {
        return CompatGregtechPower.getMaxParallelCapacity(node);
    }

    @Override
    public boolean supportsAddons(CoreModelNode node) {
        return CompatGregtechAddons.Compatibility.supportsAddons(node);
    }

    @Override
    public List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
        return CompatGregtechAddons.Compatibility.getApplicableAddonCategories(node);
    }

    @Override
    public boolean isAddonCompatible(CoreModelNode node, CoreCatalogAddon addon) {
        return CompatGregtechAddons.Compatibility.isAddonCompatible(node, addon);
    }

    public static boolean isDistillationTower(CoreModelNode node) {
        return CompatGregtechAddons.Compatibility.isDistillationTower(node);
    }

    @Override
    public boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        return CompatGregtechAddons.Compatibility.canInstallAddon(node, addon);
    }

    public static CompatGregtechAddons.Hatch.HatchType resolveHatchType(CoreCatalogAddon addon) {
        return CompatGregtechAddons.Compatibility.resolveHatchType(addon);
    }

    @Override
    public ResourceLocation getPreferredMultiblockWorkstation(CoreModelNode node, List<ResourceLocation> availableWorkstations) {
        return CompatGregtechAddons.Compatibility.getPreferredMultiblockWorkstation(node, availableWorkstations);
    }

    @Override
    public void onAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
        CompatGregtechAddons.Compatibility.onAddonInstalled(node, addon);
    }

    @Override
    public void onAddonRemoved(CoreModelNode node, CoreCatalogAddon addon) {
        CompatGregtechAddons.Compatibility.onAddonRemoved(node, addon);
    }

    @Override
    public void onAddonsUpdated(CoreModelNode node) {
        if (node != null && node.isMultiblock()) {
            CompatGregtechAddons.Compatibility.updateNodeTierFromEnergyHatches(node);
        }
    }

    public static void updateNodeTierFromEnergyHatches(CoreModelNode node) {
        CompatGregtechAddons.Compatibility.updateNodeTierFromEnergyHatches(node);
    }

    public static long getMaxEUtCapacity(CoreModelNode node) {
        return CompatGregtechAddons.Compatibility.getMaxEUtCapacity(node);
    }

    public static long getOverclockVoltage(CoreModelNode node) {
        return CompatGregtechAddons.Compatibility.getOverclockVoltage(node);
    }

    @Override
    public void buildAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
        if (addon == null || tooltip == null) return;
        CompatGregtechAddons.Compatibility.buildAddonTooltip(node, addon, isActiveAddon, tooltip);
        if (addon.getCategory() == CoreCatalogAddon.Category.ROTOR) {
            int eff = (int) Math.round(addon.getDurationMultiplier() * 100.0);
            int pwr = addon.getRotorPower() > 0 ? addon.getRotorPower() : 100;
            tooltip.add(Component.literal("§a⚙ ").append(Component.translatable("gui.gtcalcboard.addon.rotor.efficiency", eff + "%")));
            tooltip.add(Component.literal("§6⚡ ").append(Component.translatable("gui.gtcalcboard.addon.rotor.power", pwr + "%")));
            return;
        }
        if (addon.getCategory() == CoreCatalogAddon.Category.COIL) {
            tooltip.add(Component.literal("§6♨ ").append(Component.translatable("gui.gtcalcboard.addon.stat.coil_temp", addon.getCoilTemperature())));
            CoreCatalogAddon tailored = addon.forMachine(node);
            if (tailored.getParallelMultiplier() > 1) {
                tooltip.add(Component.literal("§b⚡ ").append(Component.translatable("gui.gtcalcboard.addon.stat.parallel", tailored.getParallelMultiplier())));
            }
            if (tailored.getDurationMultiplier() != 1.0) {
                tooltip.add(Component.literal("§a⏳ ").append(Component.translatable("gui.gtcalcboard.addon.stat.speed_mult", String.format(Locale.ROOT, "%.2fx", 1.0 / tailored.getDurationMultiplier()))));
            }
            if (tailored.getEutMultiplier() != 1.0) {
                tooltip.add(Component.literal("§e⚡ ").append(Component.translatable("gui.gtcalcboard.addon.stat.eut_mult", String.format(Locale.ROOT, "%.2fx", tailored.getEutMultiplier()))));
            }
            return;
        }
        if (addon.getCategory() == CoreCatalogAddon.Category.REFLECTOR) {
            tooltip.add(Component.literal("§b✦ ").append(Component.translatable("gui.gtcalcboard.addon.reflector.tier", addon.getReflectorTier())));
            return;
        }
        CoreMods.Adapter.super.buildAddonTooltip(node, addon, isActiveAddon, tooltip);
    }

    @Override
    public List<CoreCatalogAddon> getResetAddonCards(CoreModelNode node) {
        List<CoreCatalogAddon> list = new ArrayList<>();
        if (node == null) return list;

        if (node.isTurbine() && node.isMultiblock()) {
            CompatGregtechAddons.Rotor stdRotor = new CompatGregtechAddons.Rotor("gtceu:rotor_standard",
                    Component.translatable("gui.gtcalcboard.rotor.standard").getString(),
                    Component.translatable("gui.gtcalcboard.addon.turbine_efficiency_desc", "100").getString(),
                    ResourceLocation.tryParse("gtceu:turbine_rotor"), 100, 100, 1600.0);
            stdRotor.setDiscoverySource("Standard Default Rotor");
            list.add(stdRotor);
        }

        boolean isFusion = CompatGregtechHardware.Fusion.isFusion(node);

        if (isFusion) {
            CompatGregtechAddons.Reflector noRefl = new CompatGregtechAddons.Reflector("gtceu:reflector_none",
                    Component.translatable("gui.gtcalcboard.reflector.none").getString(),
                    Component.translatable("gui.gtcalcboard.reflector.none_desc").getString(),
                    null, 0);
            noRefl.setDiscoverySource("No Reflector Default");
            list.add(noRefl);
        }

        return list;
    }

    @Override
    public boolean validateNode(CoreModelNode node, List<Component> warnings) {
        return validateNode(node, (CoreModelGraph) null, warnings);
    }

    @Override
    public boolean validateNode(CoreModelNode node, CoreModelGraph graph, List<Component> warnings) {
        return CompatGregtechMachines.Validator.validateNode(node, graph, warnings);
    }

    @Override
    public CoreCatalogAddon tailorAddon(CoreCatalogAddon addon, CoreModelNode targetNode) {
        if (addon == null || targetNode == null) return addon;
        if (addon.getCategory() == CoreCatalogAddon.Category.COIL) {
            return CompatGregtechHardware.Coils.tailorCoilAddon(addon, targetNode);
        }
        return addon;
    }

    @Override
    public CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
        return CompatGregtechPower.computeOverclock(node, targetTier, isGenerator);
    }

    public static double getBoilerSpeedMultiplier(CoreModelNode node) {
        return CompatGregtechPower.getBoilerSpeedMultiplier(node);
    }

    public static boolean isLargeBoilerRecipe(CoreModelNode node) {
        return CompatGregtechPower.isLargeBoilerRecipe(node);
    }

    @Override
    public List<Component> buildEnergyTooltip(CoreModelNode node) {
        return CompatGregtechPower.buildEnergyTooltip(node);
    }

    @Override
    public boolean adaptRecipeDetails(Object emiRecipeObj, Object backing, CoreModelRecipe.Details details) {
        return CompatGregtechRecipes.Handler.adaptRecipeDetails(emiRecipeObj, backing, details);
    }

    @Override
    public com.gtceu.calcboard.CoreModelRecipe.CompoundBuilder.CompoundCluster buildCompoundRecipe(
            Object recipeObj,
            Object backingRecipe,
            ResourceLocation preferredWorkstation,
            double startX,
            double startY
    ) {
        if (backingRecipe == null && recipeObj == null) return null;

        String machineName = preferredWorkstation != null ? CoreUtil.RecipeConversion.formatName(preferredWorkstation.getPath()) : resolveMachineName(recipeObj, backingRecipe);
        ResourceLocation icon = preferredWorkstation != null ? preferredWorkstation : resolveMachineIcon(recipeObj);

        if (CompatGregtechRecipes.Layered.isLayeredRecipe(backingRecipe, recipeObj)) {
            CoreModelRecipe.Details details = new CoreModelRecipe.Details();
            Object detailSource = backingRecipe != null ? backingRecipe : recipeObj;
            CompatGregtechRecipes.Handler.extractGTRecipeDetails(detailSource, details);
            return CompatGregtechRecipes.Layered.buildCompoundCluster(
                    backingRecipe, recipeObj, machineName, icon, preferredWorkstation, details.tier, startX, startY
            );
        }

        return null;
    }

    private static String resolveMachineName(Object recipeObj, Object backingRecipe) {
        ResourceLocation catId = CompatGregtechRecipes.Handler.extractRecipeCategoryId(recipeObj, backingRecipe);
        if (catId != null) {
            return CoreUtil.RecipeConversion.formatName(catId.getPath());
        }
        if (recipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe emi && emi.getCategory() != null && emi.getCategory().getId() != null) {
            return CoreUtil.RecipeConversion.formatName(emi.getCategory().getId().getPath());
        }
        return "Machine";
    }

    private static ResourceLocation resolveMachineIcon(Object recipeObj) {
        var bridge = CoreMods.ViewerBridges.getActiveBridge();
        return bridge != null ? bridge.findMachineIcon(recipeObj) : null;
    }

    @Override
    public double computeSingleMachinePower(CoreModelNode node) {
        return CompatGregtechPower.computeSingleMachinePower(node);
    }

    @Override
    public int computeEffectiveParallel(CoreModelNode node) {
        return CompatGregtechPower.computeEffectiveParallel(node);
    }

    @Override
    public int getDefaultParallel(CoreModelNode node) {
        return CompatGregtechPower.getDefaultParallel(node);
    }

    @Override
    public void autoTuneParallel(CoreModelNode node) {
        CompatGregtechPower.autoTuneParallel(node);
    }

    @Override
    public boolean supportsSteamMode(CoreModelNode node) {
        if (node == null) return false;
        if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
            return true;
        }
        if (CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon()) || CoreCatalogMultiblocks.isSteamMultiblock(node.getMultiblockWorkstation())) {
            return true;
        }
        if (node.getRecipeCategoryId() != null) {
            CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
            if (cap != null && cap.supportsSteamMode()) {
                return true;
            }
            if (VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId())) {
                return true;
            }
        }
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            if (ws != null && (CoreCatalogMultiblocks.isSteamMultiblock(ws) || ws.getPath().startsWith("steam_") || ws.getPath().startsWith("lp_steam_") || ws.getPath().startsWith("hp_steam_"))) {
                return true;
            }
            if (ws != null && ws.getNamespace().equals("gtceu")) {
                Object def = com.gtceu.calcboard.CompatGregtechReflection.getMachineDefinition(ws);
                if (def != null && CompatGregtechMachines.Capabilities.isSteamDefinition(def, ws)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static CoreModelTypes.Voltage extractVoltageTierFromIcon(ResourceLocation icon) {
        return CompatGregtechMachines.Workstations.extractVoltageTierFromIcon(icon);
    }

    @Override
    public List<ResourceLocation> getMultiblockWorkstations(CoreModelNode node) {
        return CompatGregtechMachines.Workstations.getMultiblockWorkstations(node);
    }

    @Override
    public ResourceLocation getWorkstationForTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
        return CompatGregtechMachines.Workstations.getWorkstationForTier(node, tier);
    }

    @Override
    public void onMachineIconChanged(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {
        CompatGregtechMachines.Lifecycle.onMachineIconChanged(node, oldIcon, newIcon);
    }

    @Override
    public boolean hasNativePerfectOverclock(ResourceLocation machineId) {
        return com.gtceu.calcboard.CompatGregtechMachines.Overclock.hasNativePerfectOverclock(machineId);
    }

    @Override
    public CoreModelTypes.Energy getEnergyType(CoreModelNode node) {
        return CompatGregtechPower.getEnergyType(node);
    }

    @Override
    public void onSteamModeChanged(CoreModelNode node, CoreModelTypes.SteamMode oldMode, CoreModelTypes.SteamMode newMode) {
        CompatGregtechMachines.Lifecycle.onSteamModeChanged(node, oldMode, newMode);
    }

    @Override
    public double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        return CompatGregtechMachines.Lifecycle.computeEffectiveIngredientRate(node, stack, isInput, defaultRate);
    }

    @Override
    public double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        return CompatGregtechMachines.Lifecycle.computeSingleMachineIngredientRate(node, stack, isInput, defaultRate);
    }

    @Override
    public boolean isBoilerRecipe(CoreModelNode node) {
        return CompatGregtechPower.isBoilerRecipe(node);
    }

    @Override
    public boolean isLiquidBoilerRecipe(CoreModelNode node) {
        return CompatGregtechPower.isLiquidBoilerRecipe(node);
    }

    public static boolean isMufflerAddon(CoreCatalogAddon addon) {
        return CompatGregtechAddons.Compatibility.isMufflerAddon(addon);
    }

    @Override
    public List<CoreCatalogParts.StructurePart> resolveStructureParts(CoreModelNode node, boolean dualLowerTierEnergyHatches) {
        return resolveStructureParts(node, dualLowerTierEnergyHatches, com.gtceu.calcboard.CoreCatalogParts.HatchTierMode.MATCH_MACHINE);
    }

    @Override
    public List<CoreCatalogParts.StructurePart> resolveStructureParts(CoreModelNode node, boolean dualLowerTierEnergyHatches, com.gtceu.calcboard.CoreCatalogParts.HatchTierMode hatchTierMode) {
        if (node == null) return List.of();
        ResourceLocation machineId = node.getMachineIcon();
        if (node.isMultiblock() || (machineId != null && CoreCatalogMultiblocks.isMultiblock(machineId))) {
            return CompatGregtechMultiblocks.PartsResolver.resolveStructureParts(node, dualLowerTierEnergyHatches, hatchTierMode);
        }
        return CoreMods.Adapter.super.resolveStructureParts(node, dualLowerTierEnergyHatches, hatchTierMode);
    }

    @Override
    public int getMultiblockCount(CoreModelNode node, int baseMachineCount) {
        if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
            com.gtceu.calcboard.CompatGregtechMcf.SlotConfig cfg = CompatGregtechCombustion.getMCFConfiguration(node);
            int activeCount = cfg != null ? cfg.getActiveSlotCount() : 0;
            return baseMachineCount * (1 + activeCount);
        }
        return baseMachineCount;
    }

    @Override
    public boolean isFusion(CoreModelNode node) {
        return CompatGregtechHardware.Fusion.isFusion(node);
    }

    @Override
    public int getFusionTier(CoreModelNode node) {
        return CompatGregtechHardware.Fusion.getFusionTier(node);
    }

    @Override
    public CoreModelTypes.Voltage getMinFusionVoltageTier(CoreModelNode node) {
        return CompatGregtechHardware.Fusion.getMinFusionVoltageTier(node);
    }

    @Override
    public CoreModelTypes.Voltage getMinimumWorkstationTier(CoreModelNode node) {
        return CompatGregtechMachines.Workstations.getMinimumWorkstationTier(node);
    }

    @Override
    public ResourceLocation getRecipeCategoryIdForMachine(ResourceLocation machineId) {
        return CompatGregtechMachines.Workstations.getRecipeCategoryIdForMachine(machineId);
    }

    @Override
    public CoreModelTypes.Voltage sanitizeTargetTier(CoreModelNode node, CoreModelTypes.Voltage requestedTier) {
        return CompatGregtechMachines.Workstations.sanitizeTargetTier(node, requestedTier);
    }

    @Override
    public String formatAddonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
        if (addon == null) return "";
        if (addon.getCategory().equals(CoreCatalogAddon.Category.ENERGY_HATCH) && addon instanceof CompatGregtechAddons.EnergyHatch eh) {
            return String.format("Tier: %s (%,dA)", eh.getTier().getName(), eh.getAmperage());
        }
        if (addon.getCategory().equals(CoreCatalogAddon.Category.HATCH_BUS) && addon instanceof CompatGregtechAddons.Hatch h) {
            return String.format("Tier: %s", h.getTier().getName());
        }
        return CoreMods.Adapter.super.formatAddonSubtitle(node, addon);
    }

    @Override
    public String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
        if (addon == null) return "";
        if (addon.getCategory() == CoreCatalogAddon.Category.ENERGY_HATCH && addon instanceof CompatGregtechAddons.EnergyHatch eh) {
            return eh.getAmperage() > 2
                    ? String.format("§e⚡%s (%,dA)", eh.getTier().getName(), eh.getAmperage())
                    : String.format("§e⚡%s", eh.getTier().getName());
        }
        if (addon.getCategory() == CoreCatalogAddon.Category.HATCH_BUS && addon instanceof CompatGregtechAddons.Hatch h) {
            return String.format("§d⚡%s", h.getTier().getName());
        }
        return CoreMods.Adapter.super.formatAddonBadge(node, addon);
    }

    @Override
    public void initialize() {
        CoreModelProps.Extractors.register(new EbfExtractor());
        CoreModelProps.Extractors.register(new FusionEnergyExtractor());
        CoreModelProps.Extractors.register(new CleanroomExtractor());
        CoreModelProps.Extractors.register(new com.gtceu.calcboard.CompatGregtech.CircuitExtractor());
    }

    @Override
    public int calculateTierDelta(CoreModelNode node, CoreModelTypes.Voltage targetTier, CoreModelTypes.Voltage recipeTier) {
        if (targetTier == null || recipeTier == null) return 0;
        int delta = targetTier.ordinal() - recipeTier.ordinal();
        if (recipeTier == CoreModelTypes.Voltage.ULV) {
            delta--;
        }
        return Math.max(0, delta);
    }

    @Override
    public boolean isMultiblock(ResourceLocation machineId) {
        if (machineId == null) return false;
        if (isCombustionEngine(machineId)) return true;
        Object def = CompatGregtechReflection.getMachineDefinition(machineId);
        return def != null && CompatGregtechReflection.isMultiblockDefinition(def);
    }

    @Override
    public boolean isCoilMultiblock(ResourceLocation machineId) {
        if (machineId == null) return false;
        Object def = CompatGregtechReflection.getMachineDefinition(machineId);
        if (def != null) {
            Class<?> mCls = CompatGregtechReflection.getMachineClass(def);
            if (mCls != null && CompatGregtechReflection.isCoilWorkableClass(mCls)) {
                return true;
            }
        }
        return CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(machineId).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC;
    }

    @Override
    public boolean isCombustionEngine(ResourceLocation machineId) {
        if (machineId == null) return false;
        return CompatGregtechCombustion.isCombustionEngine(machineId);
    }

    @Override
    public boolean isTurbine(ResourceLocation machineId) {
        if (machineId == null) return false;
        if (CoreCatalog.Turbines.classifyTurbineId(machineId) != null || CoreCatalog.Turbines.getTurbineBaseTier(machineId) != null) {
            return true;
        }
        return hasTurbineSignature(machineId, CoreCatalog.Turbines.getTurbineAlias(machineId));
    }

    @Override
    public boolean isPlasmaTurbine(CoreModelNode node) {
        return com.gtceu.calcboard.CompatGregtechTurbines.Plasma.isPlasmaTurbine(node);
    }

    @Override
    public boolean isCombustionMachine(CoreModelNode node) {
        return CompatGregtechCombustion.isCombustionEngine(node);
    }

    @Override
    public boolean hasTurbineSignature(ResourceLocation machineId, ResourceLocation alias) {
        Object gtDef = CompatGregtechReflection.getMachineDefinition(machineId);
        if (gtDef == null && alias != null) {
            gtDef = CompatGregtechReflection.getMachineDefinition(alias);
        }
        return gtDef != null && CompatGregtechReflection.hasTurbineSignature(gtDef);
    }

    @Override
    public boolean isThreadingAvailable(CoreModelNode node) {
        return com.gtceu.calcboard.CompatStarTech.Threading.isThreadingAvailable(node);
    }

    @Override
    public boolean hasThreading(CoreModelNode node) {
        return com.gtceu.calcboard.CompatStarTech.Threading.hasThreading(node);
    }

    @Override
    public void setThreadingActive(CoreModelNode node, boolean active) {
        com.gtceu.calcboard.CompatStarTech.Threading.setThreadingActive(node, active);
    }

    @Override
    public List<com.gtceu.calcboard.CoreModelPorts.Projected> projectInputPorts(CoreModelNode node, com.gtceu.calcboard.CoreModelRecipe.Spec baseSpec) {
        return com.gtceu.calcboard.CompatGregtech.Ports.getInstance().projectInputPorts(node, baseSpec);
    }

    @Override
    public List<com.gtceu.calcboard.CoreModelPorts.Projected> projectOutputPorts(CoreModelNode node, com.gtceu.calcboard.CoreModelRecipe.Spec baseSpec) {
        return com.gtceu.calcboard.CompatGregtech.Ports.getInstance().projectOutputPorts(node, baseSpec);
    }

    @Override
    public List<com.gtceu.calcboard.CoreModelRecipe.Stack> sanitizeLegacyCoreInputs(CoreModelNode node, List<com.gtceu.calcboard.CoreModelRecipe.Stack> savedInputs) {
        return com.gtceu.calcboard.CompatGregtech.Ports.getInstance().sanitizeLegacyCoreInputs(node, savedInputs);
    }

    /**
     * GTCEu-specific {@link CoreModelProps.Key} definitions registered to the core {@link CoreModelProps} registry.
     */
    public static final class Properties {

        // GTCEu & Fusion Properties
        public static final CoreModelProps.Key<Long> FUSION_START_EU = CoreModelProps.register(
                CoreModelProps.Key.ofLong("fusion_start_eu", 0L)
        );
        public static final CoreModelProps.Key<Integer> REQUIRED_REFLECTOR_TIER = CoreModelProps.register(
                CoreModelProps.Key.ofInt("required_reflector_tier", 0)
        );
        public static final CoreModelProps.Key<Integer> EBF_TEMPERATURE = CoreModelProps.register(
                CoreModelProps.Key.ofInt("ebf_temperature", 0)
        );
        public static final CoreModelProps.Key<String> CLEANROOM_TYPE = CoreModelProps.register(
                CoreModelProps.Key.ofString("cleanroom_type", "")
        );
        public static final CoreModelProps.Key<Integer> BOILER_THROTTLE = CoreModelProps.register(
                CoreModelProps.Key.ofInt("boiler_throttle", 100)
        );

        // Large Turbine & Rotor Properties
        public static final CoreModelProps.Key<Integer> TURBINE_ROTOR_EFFICIENCY = CoreModelProps.register(
                CoreModelProps.Key.ofInt("rotor_efficiency", 100)
        );
        public static final CoreModelProps.Key<Integer> TURBINE_ROTOR_POWER = CoreModelProps.register(
                CoreModelProps.Key.ofInt("rotor_power", 100)
        );
        public static final CoreModelProps.Key<String> TURBINE_ROTOR_NAME = CoreModelProps.register(
                CoreModelProps.Key.ofString("rotor_name", "Standard (100%)")
        );

        // RFC-006: Decoupled Hatch Tiers & Turbine Enhancements
        public static final CoreModelProps.Key<CoreModelTypes.Voltage> ROTOR_HOLDER_TIER = CoreModelProps.register(
                CoreModelProps.Key.ofEnum("rotor_holder_tier", CoreModelTypes.Voltage.class, null)
        );
        public static final CoreModelProps.Key<CoreModelTypes.Voltage> DYNAMO_HATCH_TIER = CoreModelProps.register(
                CoreModelProps.Key.ofEnum("dynamo_hatch_tier", CoreModelTypes.Voltage.class, null)
        );
        public static final CoreModelProps.Key<Integer> DYNAMO_AMPERAGE = CoreModelProps.register(
                CoreModelProps.Key.ofInt("dynamo_amperage", 16)
        );
        public static final CoreModelProps.Key<Boolean> LUBRICANT_BOOST = CoreModelProps.register(
                CoreModelProps.Key.ofBoolean("lubricant_boost", false)
        );
        public static final CoreModelProps.Key<Boolean> COOLANT_BOOST = CoreModelProps.register(
                CoreModelProps.Key.ofBoolean("coolant_boost", false)
        );
        public static final CoreModelProps.Key<Double> ROTOR_WEAR_PER_SEC = CoreModelProps.register(
                CoreModelProps.Key.ofDouble("rotor_wear_per_sec", 0.0)
        );
        public static final CoreModelProps.Key<Integer> EBF_PERFECT_OC_COUNT = CoreModelProps.register(
                CoreModelProps.Key.ofInt("ebf_perfect_oc_count", 0)
        );
        public static final CoreModelProps.Key<Boolean> OXYGEN_BOOST = CoreModelProps.register(
                CoreModelProps.Key.ofBoolean("oxygen_boost", false)
        );
        public static final CoreModelProps.Key<Boolean> LIQUID_OXYGEN_BOOST = CoreModelProps.register(
                CoreModelProps.Key.ofBoolean("liquid_oxygen_boost", false)
        );
        public static final CoreModelProps.Key<String> COMBUSTION_COOLANT_TYPE = CoreModelProps.register(
                CoreModelProps.Key.ofString("combustion_coolant_type", "none")
        );
        public static final CoreModelProps.Key<String> COMBUSTION_OXIDIZER_TYPE = CoreModelProps.register(
                CoreModelProps.Key.ofString("combustion_oxidizer_type", "none")
        );

        // RFC-013: Modular Combustion Complex Properties
        public static final CoreModelProps.Key<String> MCF_COOLANT_TYPE = CoreModelProps.register(
                CoreModelProps.Key.ofString("mcf_coolant_type", "none")
        );
        public static final CoreModelProps.Key<String> MCF_SLOTS_DATA = CoreModelProps.register(
                CoreModelProps.Key.ofString("mcf_slots_data", "[]")
        );

        private Properties() {}

        /**
         * Ensures class loading and property key registration.
         */
        public static void init() {
            // Classloading triggers static initializer registration
        }
    }

    /**
     * Mutually exclusive primary archetype for GTCEu machines.
     * Established via positive contract deduction (generator role, machine class hierarchy, and capability signatures).
     */
    public enum Archetype {
        /** Standard recipe processing machine (Distillation Tower, Chemical Reactor, Centrifuge, Assembler, etc.) */
        STANDARD_PROCESSING,

        /** Heating coil furnace (Electric Blast Furnace, Pyrolyse Oven, Cracker, Multi-Smelter, etc.) */
        COIL_HEATED,

        /** Turbine fluid-to-power generator (Steam, Gas, Plasma Turbines) */
        TURBINE,

        /** Fuel-burning combustion generator or engine (Large Combustion Engine, Extreme Combustion Engine, etc.) */
        COMBUSTION_GENERATOR,

        /** Steam-driven machinery or steam boilers (Steam Grinder, Steam Oven, Steam Boilers, etc.) */
        STEAM_MACHINE,

        /** Nuclear fusion reactor (Fusion Reactor MK1-MK4) */
        FUSION_REACTOR,

        /** Multithreaded component synthesis machinery (Start Core / add-ons) */
        THREADED_SYNTHESIS
    }

    /**
     * Dynamic port projection provider for GregTech machines, boilers, turbines, and modular combustion frames.
     * <p>
     * Projects auxiliary fluid ports (steam, oxygen boost, coolant, lubricant) while preserving core recipe inputs.
     */
    public static final class Ports implements CoreMods.PortProjection {

        private static final Ports INSTANCE = new Ports();
        private static final ResourceLocation STEAM_ID = ResourceLocation.tryParse("gtceu:steam");

        private Ports() {}

        public static Ports getInstance() {
            return INSTANCE;
        }

        @Override
        public List<CoreModelPorts.Projected> projectInputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (node == null) return Collections.emptyList();
            if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
                return projectMCFInputs(node);
            }

            List<CoreModelPorts.Projected> ports = new ArrayList<>();
            appendCoreInputs(node, baseSpec, ports);
            appendSteamInput(node, ports);
            appendCombustionInputs(node, ports);
            return Collections.unmodifiableList(ports);
        }

        @Override
        public List<CoreModelPorts.Projected> projectOutputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (node == null) return Collections.emptyList();
            List<CoreModelRecipe.Stack> baseOutputs = (baseSpec != null && baseSpec.baseOutputs() != null && !baseSpec.baseOutputs().isEmpty())
                    ? baseSpec.baseOutputs()
                    : (node != null ? node.getOutputs() : Collections.emptyList());
            if (baseOutputs == null || baseOutputs.isEmpty()) {
                return Collections.emptyList();
            }
            List<CoreModelPorts.Projected> ports = new ArrayList<>(baseOutputs.size());
            for (int i = 0; i < baseOutputs.size(); i++) {
                ports.add(CoreModelPorts.Projected.ofCore(baseOutputs.get(i), i));
            }
            return Collections.unmodifiableList(ports);
        }

        private static void appendCoreInputs(CoreModelNode node, CoreModelRecipe.Spec baseSpec, List<CoreModelPorts.Projected> ports) {
            List<CoreModelRecipe.Stack> coreInputs;
            if (baseSpec != null && baseSpec.baseInputs() != null && !baseSpec.baseInputs().isEmpty()) {
                coreInputs = INSTANCE.sanitizeLegacyCoreInputs(node, baseSpec.baseInputs());
            } else if (node != null && node.getInputs() != null && !node.getInputs().isEmpty()) {
                coreInputs = INSTANCE.sanitizeLegacyCoreInputs(node, node.getInputs());
            } else {
                return;
            }
            for (int i = 0; i < coreInputs.size(); i++) {
                ports.add(CoreModelPorts.Projected.ofCore(coreInputs.get(i), i));
            }
        }

        private static void appendSteamInput(CoreModelNode node, List<CoreModelPorts.Projected> ports) {
            CoreModelTypes.SteamMode steamMode = node.getSteamMode();
            if (steamMode == null || !steamMode.isSteam() || STEAM_ID == null) return;

            double durTicks = node.getBaseDurationTicks() * steamMode.getDurationMultiplier();
            double baseEu = node.getBaseEUt() > 0 ? node.getBaseEUt() : 4.0;
            double batchAmount = computeSteamBatchAmount(node, steamMode, durTicks, baseEu);
            ports.add(CoreModelPorts.Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(STEAM_ID, "Steam", batchAmount), "gtceu:steam_mode"));
        }

        private static double computeSteamBatchAmount(CoreModelNode node, CoreModelTypes.SteamMode steamMode, double durTicks, double baseEu) {
            if (node.isMultiblock() || CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())) {
                double steamRatePerTick = CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.getMachineIcon(), steamMode);
                int parallel = Math.max(1, node.getParallel());
                return (steamRatePerTick * durTicks) / parallel;
            }
            return (baseEu * 2.0) * durTicks;
        }

        private static void appendCombustionInputs(CoreModelNode node, List<CoreModelPorts.Projected> ports) {
            if (!CompatGregtechCombustion.isCombustionEngine(node)) return;

            double durSec = Math.max(0.05, node.getBaseDurationTicks() / 20.0);
            int parallel = Math.max(1, CompatGregtechPower.computeEffectiveParallel(node));

            if (CompatGregtechCombustion.isLargeCombustionEngine(node)) {
                appendLCEInputs(node, ports, durSec, parallel);
            } else if (CompatGregtechCombustion.isExtremeCombustionEngine(node)) {
                appendECEInputs(node, ports, durSec, parallel);
            } else if (CompatGregtechCombustion.isStarTCombustionModule(node) || CompatGregtechCombustion.isStarTRocketModule(node)) {
                appendStarTModuleInputs(node, ports, durSec, parallel);
            }
        }

        private static void appendLCEInputs(CoreModelNode node, List<CoreModelPorts.Projected> ports, double durSec, int parallel) {
            if (!CompatGregtechCombustion.isOxygenBoosted(node)) return;
            double batchAmount = (20.0 * durSec) / parallel;
            ports.add(CoreModelPorts.Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(CompatGregtechCombustion.OXYGEN, "Oxygen", batchAmount), "gtceu:oxygen_boost"));
        }

        private static void appendECEInputs(CoreModelNode node, List<CoreModelPorts.Projected> ports, double durSec, int parallel) {
            if (!CompatGregtechCombustion.isLiquidOxygenBoosted(node)) return;
            double batchAmount = (80.0 * durSec) / parallel;
            ports.add(CoreModelPorts.Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(CompatGregtechCombustion.LIQUID_OXYGEN, "Liquid Oxygen", batchAmount), "gtceu:liquid_oxygen_boost"));
        }

        private static void appendStarTModuleInputs(CoreModelNode node, List<CoreModelPorts.Projected> ports, double durSec, int parallel) {
            ResourceLocation icon = node.getMachineIcon();
            if (CompatGregtechCombustion.START_T1_COMBUSTION.equals(icon)) {
                projectStarTTier(ports, CompatGregtechCombustion.LUBRICANT, "Lubricant", 100.0, CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID, "White Fuming Nitric Acid", 324.0, node, durSec, parallel, "start_core:t1_oxidizer_boost");
            } else if (CompatGregtechCombustion.START_T2_COMBUSTION.equals(icon)) {
                projectStarTTier(ports, CompatGregtechCombustion.LUBRICANT, "Lubricant", 200.0, CompatGregtechCombustion.RED_FUMING_NITRIC_ACID, "Red Fuming Nitric Acid", 432.0, node, durSec, parallel, "start_core:t2_oxidizer_boost");
            } else if (CompatGregtechCombustion.START_T3_ROCKET.equals(icon)) {
                projectStarTTier(ports, CompatGregtechCombustion.TUNGSTEN_DISULFIDE, "Tungsten Disulfide", 200.0, CompatGregtechCombustion.DIOXYGEN_DIFLUORIDE, "Dioxygen Difluoride", 756.0, node, durSec, parallel, "start_core:t3_oxidizer_boost");
            } else if (CompatGregtechCombustion.START_T4_ROCKET.equals(icon)) {
                projectStarTTier(ports, CompatGregtechCombustion.TUNGSTEN_DISULFIDE, "Tungsten Disulfide", 400.0, CompatGregtechCombustion.FERROCENIUM_SUPEROXIDE, "Ferrocenium Superoxide", 864.0, node, durSec, parallel, "start_core:t4_oxidizer_boost");
            }
        }

        private static void projectStarTTier(List<CoreModelPorts.Projected> ports, ResourceLocation lubeId, String lubeName, double lubeMb, ResourceLocation oxId, String oxName, double oxMb, CoreModelNode node, double durSec, int parallel, String boostAddonId) {
            double lubeBatch = ((lubeMb / 3.6) * durSec) / parallel;
            ports.add(CoreModelPorts.Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(lubeId, lubeName, lubeBatch), "start_core:lubricant"));
            if (CompatGregtechCombustion.isOxidizerBoosted(node)) {
                double oxBatch = ((oxMb / 3.6) * durSec) / parallel;
                ports.add(CoreModelPorts.Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(oxId, oxName, oxBatch), boostAddonId));
            }
        }

        private static List<CoreModelPorts.Projected> projectMCFInputs(CoreModelNode node) {
            double durSec = Math.max(0.05, node.getBaseDurationTicks() / 20.0);
            int parallel = Math.max(1, CompatGregtechPower.computeEffectiveParallel(node));
            List<CoreModelPorts.Projected> ports = new ArrayList<>();

            int coreIdx = 0;
            for (Map.Entry<CompatGregtechMcf.Fuel, Double> entry : CompatGregtechCombustion.getMCFFuelDemandMbPerSec(node).entrySet()) {
                CompatGregtechMcf.Fuel fuel = entry.getKey();
                double batch = (entry.getValue() * durSec) / parallel;
                ports.add(new CoreModelPorts.Projected(CoreModelRecipe.Stack.fluid(fuel.getFluidId(), fuel.getDisplayName(), batch), CoreModelPorts.Role.CORE_RECIPE, coreIdx++, null));
            }

            appendMCFCoolant(node, ports, durSec, parallel);
            appendMCFAuxFluids(node, ports, durSec, parallel);
            return Collections.unmodifiableList(ports);
        }

        private static void appendMCFCoolant(CoreModelNode node, List<CoreModelPorts.Projected> ports, double durSec, int parallel) {
            double rate = CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node);
            if (rate <= 0.0) return;
            double batch = (rate * durSec) / parallel;
            String coolant = CompatGregtechCombustion.getMCFCoolantType(node);
            if ("distilled_water".equalsIgnoreCase(coolant)) {
                ports.add(CoreModelPorts.Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(CompatGregtechCombustion.DISTILLED_WATER, "Distilled Water", batch), "start_core:distilled_water_coolant"));
            } else if ("deionized_water".equalsIgnoreCase(coolant)) {
                ports.add(CoreModelPorts.Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(CompatGregtechCombustion.DEIONIZED_WATER, "Deionized Water", batch), "start_core:deionized_water_coolant"));
            }
        }

        private static void appendMCFAuxFluids(CoreModelNode node, List<CoreModelPorts.Projected> ports, double durSec, int parallel) {
            CompatGregtechMcf.SlotConfig config = CompatGregtechCombustion.getMCFConfiguration(node);
            Map<ResourceLocation, Double> auxRates = new LinkedHashMap<>();
            for (CompatGregtechMcf.Slot slot : config.getActiveSlots()) {
                CompatGregtechMcf.ModuleType type = slot.getModuleType();
                if (type == null) continue;
                auxRates.merge(type.getLubricantFluid(), type.getLubricantMbPerPeriod() / 3.6, Double::sum);
                if (slot.isOxidizerBoosted()) {
                    auxRates.merge(type.getOxidizerFluid(), type.getOxidizerMbPerPeriod() / 3.6, Double::sum);
                }
            }
            for (Map.Entry<ResourceLocation, Double> entry : auxRates.entrySet()) {
                double batch = (entry.getValue() * durSec) / parallel;
                ports.add(CoreModelPorts.Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(entry.getKey(), resolveFluidDisplayName(entry.getKey()), batch), "start_core:mcf_auxiliary"));
            }
        }

        private static String resolveFluidDisplayName(ResourceLocation id) {
            if (id == null) return "Fluid";
            CompatGregtechMcf.Fuel fuel = CompatGregtechMcf.Fuel.fromFluidId(id);
            if (fuel != null) return fuel.getDisplayName();
            if (CompatGregtechCombustion.LUBRICANT.equals(id)) return "Lubricant";
            if (CompatGregtechCombustion.TUNGSTEN_DISULFIDE.equals(id)) return "Tungsten Disulfide";
            if (CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID.equals(id)) return "White Fuming Nitric Acid";
            if (CompatGregtechCombustion.RED_FUMING_NITRIC_ACID.equals(id)) return "Red Fuming Nitric Acid";
            if (CompatGregtechCombustion.DIOXYGEN_DIFLUORIDE.equals(id)) return "Dioxygen Difluoride";
            if (CompatGregtechCombustion.FERROCENIUM_SUPEROXIDE.equals(id)) return "Ferrocenium Superoxide";
            if (CompatGregtechCombustion.DISTILLED_WATER.equals(id)) return "Distilled Water";
            if (CompatGregtechCombustion.DEIONIZED_WATER.equals(id)) return "Deionized Water";
            return id.getPath();
        }

        @Override
        public List<CoreModelRecipe.Stack> sanitizeLegacyCoreInputs(CoreModelNode node, List<CoreModelRecipe.Stack> savedInputs) {
            if (savedInputs == null) return Collections.emptyList();
            List<CoreModelRecipe.Stack> result = new ArrayList<>();
            boolean isSteam = node != null && node.getSteamMode() != null && node.getSteamMode().isSteam();

            for (CoreModelRecipe.Stack in : savedInputs) {
                if (isSteam && in.isFluid() && STEAM_ID != null && STEAM_ID.equals(in.getId())) {
                    continue;
                }
                if (node != null && (CompatGregtechCombustion.isCombustionEngine(node) || CompatGregtechCombustion.isModularCombustionFrame(node)) && in.isFluid()) {
                    ResourceLocation id = in.getId();
                    if (CompatGregtechCombustion.COMBUSTION_AUXILIARY_FLUIDS.contains(id)) {
                        continue;
                    }
                }
                result.add(in.copy());
            }
            return result;
        }
    }

    /**
     * Registers GTCEu-specific node badges and tooltips (Fusion, Cleanroom, Reflector, Turbine Deficit).
     */
    public static final class Badges {

        private Badges() {}

        public static void registerAll() {
            CoreModelProps.Badges.register(Badges::fusionBadges);
            CoreModelProps.Badges.register(Badges::cleanroomBadges);
            CoreModelProps.Badges.register(Badges::reflectorBadges);
            CoreModelProps.Badges.register(Badges::turbineDeficitBadges);
            CoreModelProps.Badges.register(Badges::missingEnergyHatchBadges);
            CoreModelProps.Badges.register(Badges::coilBadges);
            CoreModelProps.Badges.register(Badges::combustionBoostBadges);
            CoreModelProps.Badges.register((node, store) -> buildHellForgeBadges(node));
        }

        /** Fusion reactor Mk level and the energy needed to start it. */
        private static List<CoreModelProps.Badge> fusionBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || store == null) return List.of();
            long startEU = store.get(Properties.FUSION_START_EU);
            boolean isFusionCat = com.gtceu.calcboard.CompatGregtechHardware.Fusion.isFusionCategory(node.getRecipeCategoryId());
            if (startEU <= 0 && !isFusionCat && !node.isFusion()) return List.of();

            CoreModelTypes.Voltage ctrlTier = CompatGregtech.extractVoltageTierFromIcon(node.getMachineIcon());
            CoreModelTypes.Voltage tier = (ctrlTier != null) ? ctrlTier : node.getTargetTier();
            String mkLabel;
            if (tier == CoreModelTypes.Voltage.ZPM) mkLabel = "Mk2";
            else if (tier == CoreModelTypes.Voltage.UV) mkLabel = "Mk3";
            else if (tier == CoreModelTypes.Voltage.UHV) mkLabel = "AUX I";
            else if (tier == CoreModelTypes.Voltage.UEV) mkLabel = "Mk4";
            else if (tier == CoreModelTypes.Voltage.UIV) mkLabel = "AUX II";
            else if (tier == CoreModelTypes.Voltage.UXV) mkLabel = "Mk5";
            else if (tier == CoreModelTypes.Voltage.OpV) mkLabel = "AUX III";
            else if (tier == CoreModelTypes.Voltage.MAX) mkLabel = "Mk6";
            else if (tier == CoreModelTypes.Voltage.LuV) mkLabel = "Mk1";
            else {
                int fTier = startEU <= 160_000_000L ? 1 : (startEU <= 320_000_000L ? 2 : 3);
                mkLabel = "Mk" + fTier;
            }

            String tierBadgeText = "⚛ " + mkLabel;
            List<Component> tierTooltip = List.of(
                    Component.literal("§d⚛ ").append(Component.translatable("gui.gtcalcboard.badge.fusion_reactor_title", mkLabel)),
                    Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.operating_voltage_tier", "§f" + node.getTargetTier().getName()))
            );
            CoreModelProps.Badge tierBadge = new CoreModelProps.Badge(tierBadgeText, 0xFFFFFFFF, 0xEE3D1B5E, 0xFFCC44FF, tierTooltip);

            if (startEU > 0) {
                String startText = "⚡ " + CoreUtil.Numbers.formatCompactNumber(startEU) + " EU";
                List<Component> startTooltip = List.of(
                        Component.literal("§e⚡ ").append(Component.translatable("gui.gtcalcboard.fusion_start_buffer_title")),
                        Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.required_ignition_energy", String.format(Locale.ROOT, "§e%,d", startEU))),
                        Component.literal(String.format(Locale.ROOT, "§7Formatted: §f%s EU", CoreUtil.Numbers.formatCompactNumber(startEU)))
                );
                CoreModelProps.Badge startBadge = new CoreModelProps.Badge(startText, 0xFFFFAA00, 0xEE3D2B1E, 0xFFFFAA00, startTooltip);
                return List.of(tierBadge, startBadge);
            }

            return List.of(tierBadge);
        }

        /** Cleanroom or sterile room needed by the recipe. */
        private static List<CoreModelProps.Badge> cleanroomBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || store == null) return List.of();
            String cleanroom = store.get(Properties.CLEANROOM_TYPE);
            if (cleanroom == null || cleanroom.isEmpty()) return List.of();

            String label = cleanroom.toLowerCase(Locale.ROOT).startsWith("sterile") ? "☣ Sterile" : "★ Cleanroom";
            List<Component> tooltip = List.of(
                    Component.literal("§b★ ").append(Component.translatable("gui.gtcalcboard.badge.cleanroom_required")),
                    Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.cleanroom_type", "§f" + cleanroom))
            );
            return List.of(new CoreModelProps.Badge(label, 0xFF55FFFF, 0xEE1E2D3D, 0xFF55FFFF, tooltip));
        }

        /** Fusion reflector: installed tier against the one required. */
        private static List<CoreModelProps.Badge> reflectorBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || store == null) return List.of();
            int reqTier = store.get(Properties.REQUIRED_REFLECTOR_TIER);
            int instTier = node.getInstalledReflectorTier();
            if (reqTier <= 0 && instTier <= 0) return List.of();

            if (reqTier > 0) {
                if (instTier >= reqTier) {
                    String badgeText = "✦ T" + instTier;
                    List<Component> tooltip = new ArrayList<>();
                    tooltip.add(Component.literal("§b✦ ").append(Component.translatable("gui.gtcalcboard.reflector_valid_title")));
                    tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.installed_reflector", "§aTier " + instTier)));
                    tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.required_reflector", reqTier)));
                    int boost = instTier - reqTier;
                    if (boost > 0) {
                        int speed = 1 << boost;
                        tooltip.add(Component.literal("§e⚡ ").append(Component.translatable("gui.gtcalcboard.reflector_boost_tooltip", boost, speed)));
                    }
                    tooltip.add(Component.literal("§a✔ ").append(Component.translatable("gui.gtcalcboard.reflector_met")));
                    return List.of(new CoreModelProps.Badge(badgeText, 0xFF55FFFF, 0xEE1E3D3D, 0xFF55FFFF, tooltip));
                } else {
                    String badgeText = Component.translatable("gui.gtcalcboard.node_badge.reflector_required", reqTier).getString();
                    List<Component> tooltip = List.of(
                            Component.literal("§c⚠ ").append(Component.translatable("gui.gtcalcboard.reflector_missing_title")),
                            Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.required_reflector", reqTier)),
                            Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.installed_reflector", instTier > 0 ? ("§eTier " + instTier) : Component.translatable("gui.gtcalcboard.reflector.none").getString())),
                            Component.literal("§c❌ ").append(Component.translatable("gui.gtcalcboard.reflector_missing_desc", reqTier))
                    );
                    return List.of(new CoreModelProps.Badge(badgeText, 0xFFFF5555, 0xEE3D1E1E, 0xFFFF5555, tooltip, true));
                }
            } else if (instTier > 0) {
                String badgeText = "✦ T" + instTier;
                List<Component> tooltip = List.of(
                        Component.literal("§b✦ ").append(Component.translatable("gui.gtcalcboard.reflector_installed_title")),
                        Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.installed_reflector", "§bTier " + instTier))
                );
                return List.of(new CoreModelProps.Badge(badgeText, 0xFF55FFFF, 0xEE1E3D3D, 0xFF55FFFF, tooltip));
            }
            return List.of();
        }

        /** A turbine that does not get enough fuel. */
        private static List<CoreModelProps.Badge> turbineDeficitBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || !CompatGregtechTurbines.isTurbine(node)) return List.of();
            CoreModelGraph graph = CoreStorage.getInstance().getActiveGraph();
            if (graph != null && CompatGregtechTurbines.hasTurbineFlowDeficit(node, graph)) {
                String badgeText = Component.translatable("gui.gtcalcboard.node_badge.turbine_deficit").getString();
                List<Component> tooltip = List.of(
                        Component.literal("§c⚠ " + Component.translatable("gui.gtcalcboard.turbine_deficit_title").getString()),
                        Component.literal("§7" + Component.translatable("gui.gtcalcboard.turbine_deficit_desc").getString()),
                        Component.literal("§c❌ " + Component.translatable("gui.gtcalcboard.node_warning.inactive").getString())
                );
                return List.of(new CoreModelProps.Badge(badgeText, 0xFFFF5555, 0xEE3D1E1E, 0xFFFF5555, tooltip, true));
            }
            return List.of();
        }

        /** A multiblock that needs an energy hatch but has none. */
        private static List<CoreModelProps.Badge> missingEnergyHatchBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null) return List.of();
            if (CompatGregtechAddons.Compatibility.requiresEnergyHatch(node) && !CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) {
                String badgeText = "⚡ ⚠ " + Component.translatable("gui.gtcalcboard.node_badge.energy_hatch_missing").getString();
                List<Component> tooltip = List.of(
                        Component.literal("§c⚠ " + Component.translatable("gui.gtcalcboard.node_warning.inactive").getString()),
                        Component.literal("§c❌ " + Component.translatable("gui.gtcalcboard.node_warning.energy_hatch_missing").getString())
                );
                return List.of(new CoreModelProps.Badge(badgeText, 0xFFFF5555, 0xEE3D1E1E, 0xFFFF5555, tooltip, true));
            }
            return List.of();
        }

        /** Heating coil temperature against the recipe's required temperature. */
        private static List<CoreModelProps.Badge> coilBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || store == null) return List.of();
            if (com.gtceu.calcboard.CompatStarTech.HellForge.isHellForge(node)) return List.of();
            int reqTemp = store.get(Properties.EBF_TEMPERATURE);
            if (reqTemp <= 0) reqTemp = node.getRecipeTemperature();

            boolean isCoilMb = false;
            if (node.isMultiblock()) {
                if (node.getMachineIcon() != null) {
                    isCoilMb = com.gtceu.calcboard.CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon());
                } else if (node.getMultiblockWorkstation() != null) {
                    isCoilMb = com.gtceu.calcboard.CoreCatalogMultiblocks.isCoilMultiblock(node.getMultiblockWorkstation());
                } else {
                    isCoilMb = com.gtceu.calcboard.CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId());
                }
            }
            int instTemp = com.gtceu.calcboard.CompatGregtechHardware.Coils.getInstalledCoilTemperature(node);

            if (reqTemp <= 0 && instTemp <= 0 && !isCoilMb) return List.of();

            if (reqTemp > 0) {
                if (instTemp >= reqTemp) {
                    String badgeText = String.format(Locale.ROOT, "♨ %,dK", instTemp);
                    List<Component> tooltip = List.of(
                            Component.literal("§6♨ ").append(Component.translatable("gui.gtcalcboard.coil_valid_title")),
                            Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.installed_coil", String.format(Locale.ROOT, "§a%,d", instTemp))),
                            Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.required_temp", String.format(Locale.ROOT, "§f%,d", reqTemp))),
                            Component.literal("§a✔ ").append(Component.translatable("gui.gtcalcboard.coil_met"))
                    );
                    return List.of(new CoreModelProps.Badge(badgeText, 0xFFFFAA00, 0xEE3D2E1E, 0xFFFFAA00, tooltip));
                } else {
                    String badgeText = String.format(Locale.ROOT, "♨ ⚠ %,dK", instTemp);
                    List<Component> tooltip = List.of(
                            Component.literal("§c⚠ ").append(Component.translatable("gui.gtcalcboard.coil_missing_title")),
                            Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.required_temp", String.format(Locale.ROOT, "§c%,d", reqTemp))),
                            Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.installed_coil", String.format(Locale.ROOT, "§e%,d", instTemp))),
                            Component.literal("§c❌ ").append(Component.translatable("gui.gtcalcboard.coil_missing_desc", reqTemp))
                    );
                    return List.of(new CoreModelProps.Badge(badgeText, 0xFFFF5555, 0xEE3D1E1E, 0xFFFF5555, tooltip, true));
                }
            } else if (instTemp > 0 && isCoilMb) {
                String badgeText = String.format(Locale.ROOT, "♨ %,dK", instTemp);
                List<Component> tooltip = List.of(
                        Component.literal("§6♨ ").append(Component.translatable("gui.gtcalcboard.coil_installed_title")),
                        Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.installed_coil", String.format(Locale.ROOT, "§e%,d", instTemp)))
                );
                return List.of(new CoreModelProps.Badge(badgeText, 0xFFFFAA00, 0xEE3D2E1E, 0xFFFFAA00, tooltip));
            }
            return List.of();
        }

        /** Oxygen, oxidizer and coolant boosts on combustion engines. */
        private static List<CoreModelProps.Badge> combustionBoostBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || store == null) return List.of();
            if (!com.gtceu.calcboard.CompatGregtechCombustion.isCombustionEngine(node)) return List.of();

            List<CoreModelProps.Badge> badges = new ArrayList<>();
            if (com.gtceu.calcboard.CompatGregtechCombustion.isOxygenBoosted(node)) {
                List<Component> tt = List.of(
                        Component.literal("§b💨 ").append(Component.translatable("gui.gtcalcboard.addon.oxygen_boost")),
                        Component.literal("§7").append(Component.translatable("gui.gtcalcboard.addon.oxygen_boost.desc")),
                        Component.literal("§a✔ ").append(Component.translatable("gui.gtcalcboard.node_badge.oxygen_boost"))
                );
                badges.add(new CoreModelProps.Badge("💨 Boost (3.0x)", 0xFF55FFAA, 0xEE1E3D2D, 0xFF55FFAA, tt));
            } else if (com.gtceu.calcboard.CompatGregtechCombustion.isLiquidOxygenBoosted(node)) {
                List<Component> tt = List.of(
                        Component.literal("§b💨 ").append(Component.translatable("gui.gtcalcboard.addon.liquid_oxygen_boost")),
                        Component.literal("§7").append(Component.translatable("gui.gtcalcboard.addon.liquid_oxygen_boost.desc")),
                        Component.literal("§a✔ ").append(Component.translatable("gui.gtcalcboard.node_badge.liquid_oxygen_boost"))
                );
                badges.add(new CoreModelProps.Badge("💨 Boost (4.0x)", 0xFF55FFAA, 0xEE1E3D2D, 0xFF55FFAA, tt));
            }

            if (com.gtceu.calcboard.CompatGregtechCombustion.isOxidizerBoosted(node)) {
                String ox = store.get(Properties.COMBUSTION_OXIDIZER_TYPE);
                String oxName = com.gtceu.calcboard.CompatGregtechCombustion.getOxidizerDisplayName(ox);
                List<Component> tt = List.of(
                        Component.literal("§b💨 ").append(Component.translatable("gui.gtcalcboard.tooltip.oxidizer_boost")),
                        Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.oxidizer_label", "§f" + oxName)),
                        Component.literal("§a✔ ").append(Component.translatable("gui.gtcalcboard.badge.oxidizer_boost_active"))
                );
                badges.add(new CoreModelProps.Badge("💨 " + oxName, 0xFF55FFAA, 0xEE1E3D2D, 0xFF55FFAA, tt));
            }

            if (com.gtceu.calcboard.CompatGregtechCombustion.isCoolantBoosted(node)) {
                String cl = store.get(Properties.COMBUSTION_COOLANT_TYPE);
                String clName = com.gtceu.calcboard.CompatGregtechCombustion.getCoolantDisplayName(cl);
                List<Component> tt = List.of(
                        Component.literal("§b❄ ").append(Component.translatable("gui.gtcalcboard.tooltip.coolant_boost")),
                        Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.coolant_label", "§f" + clName))
                );
                badges.add(new CoreModelProps.Badge("❄ " + clName, 0xFF58D3FF, 0xEE1E2E3D, 0xFF58D3FF, tt));
            }

            return badges;
        }

        private static List<CoreModelProps.Badge> buildHellForgeBadges(CoreModelNode node) {
            if (node == null || !com.gtceu.calcboard.CompatStarTech.HellForge.isHellForge(node)) {
                return List.of();
            }
            com.gtceu.calcboard.CompatStarTech.HellForge.purgeLegacyCoilAddons(node);
            int reqTemp = com.gtceu.calcboard.CompatStarTech.HellForge.getRequiredTemperature(node);
            int curTemp = com.gtceu.calcboard.CompatStarTech.HellForge.getOperatingTemperature(node);
            var fluid = com.gtceu.calcboard.CompatStarTech.HellForge.getSelectedFluid(node);
            Runnable cycleAction = () -> com.gtceu.calcboard.CompatStarTech.HellForge.cycleTemperature(node, 1);

            if (reqTemp > 0 && curTemp < reqTemp) {
                return List.of(createHellForgeDeficitBadge(fluid, curTemp, reqTemp, cycleAction));
            }
            return List.of(createHellForgeValidBadge(node, fluid, curTemp, reqTemp, cycleAction));
        }

        private static CoreModelProps.Badge createHellForgeValidBadge(
                CoreModelNode node,
                com.gtceu.calcboard.CompatStarTech.HellForge.HeatingFluid fluid,
                int curTemp,
                int reqTemp,
                Runnable cycleAction
        ) {
            String badgeText = String.format(Locale.ROOT, "🔥 %,dMK", curTemp);
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(Component.literal("§6🔥 ").append(Component.translatable("gui.gtcalcboard.hellforge.crucible_heat")));
            tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.hellforge_fluid", "§e" + fluid.getDisplayName(), String.format(Locale.ROOT, "%,d", curTemp))));
            if (reqTemp > 0) {
                int infPar = com.gtceu.calcboard.CompatStarTech.HellForge.computeInfernalParallel(node);
                int tiersAbove = com.gtceu.calcboard.CompatStarTech.HellForge.computeExcessTiers(reqTemp, curTemp);
                tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.hellforge_required_temp", String.format(Locale.ROOT, "§f%,d", reqTemp))));
                tooltip.add(Component.literal("§a⚡ ").append(Component.translatable("gui.gtcalcboard.hellforge.infernal_parallel_tooltip", infPar, tiersAbove)));
            }
            tooltip.add(Component.literal("§8").append(Component.translatable("gui.gtcalcboard.hellforge.click_to_cycle_fluid")));
            return new CoreModelProps.Badge(badgeText, 0xFFFF8833, 0xEE3D2418, 0xFFFF8833, tooltip, false, cycleAction);
        }

        private static CoreModelProps.Badge createHellForgeDeficitBadge(
                com.gtceu.calcboard.CompatStarTech.HellForge.HeatingFluid fluid,
                int curTemp,
                int reqTemp,
                Runnable cycleAction
        ) {
            String badgeText = String.format(Locale.ROOT, "🔥 ⚠ %,dMK", curTemp);
            List<Component> tooltip = List.of(
                    Component.literal("§c⚠ ").append(Component.translatable("gui.gtcalcboard.hellforge.temp_deficit_title")),
                    Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.hellforge_required_temp", String.format(Locale.ROOT, "§c%,d", reqTemp))),
                    Component.literal("§7").append(Component.translatable("gui.gtcalcboard.badge.hellforge_fluid", "§e" + fluid.getDisplayName(), String.format(Locale.ROOT, "%,d", curTemp))),
                    Component.literal("§c❌ ").append(Component.translatable("gui.gtcalcboard.node_warning.hellforge_temp_deficit", curTemp, reqTemp)),
                    Component.literal("§8").append(Component.translatable("gui.gtcalcboard.hellforge.click_to_cycle_fluid"))
            );
            return new CoreModelProps.Badge(badgeText, 0xFFFF5555, 0xEE3D1E1E, 0xFFFF5555, tooltip, true, cycleAction);
        }
    }

    /**
     * Extracts Programmed Circuit configuration number for GTCEu recipes.
     */
    public static class CircuitExtractor implements CoreModelProps.Extractor {

        @Override
        public String getModId() {
            return "gtceu";
        }

        @Override
        public boolean matches(Object backingRecipe, ResourceLocation categoryId) {
            if (categoryId != null && "gtceu".equals(categoryId.getNamespace())) {
                return true;
            }
            return backingRecipe != null && com.gtceu.calcboard.CompatGregtechRecipes.Handler.isGTRecipe(backingRecipe);
        }

        @Override
        public void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, CoreModelProps.Store store) {
            int circuit = CompatGregtechRecipes.Details.extractCircuitNumber(backingRecipe);
            if (circuit >= 0) {
                store.set(CoreModelProps.CIRCUIT_NUMBER, circuit);
            }
        }
    }

    /**
     * Extracts Cleanroom type requirement for GTCEu recipes.
     */
    public static class CleanroomExtractor implements CoreModelProps.Extractor {

        @Override
        public String getModId() {
            return "gtceu";
        }

        @Override
        public boolean matches(Object backingRecipe, ResourceLocation categoryId) {
            return (categoryId != null && categoryId.getNamespace().equals("gtceu"))
                    || (backingRecipe != null && backingRecipe.getClass().getName().contains("GTRecipe"));
        }

        @Override
        public void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, CoreModelProps.Store store) {
            if (recipeDataTag != null && recipeDataTag.contains("cleanroom")) {
                String cleanroom = recipeDataTag.getString("cleanroom");
                if (cleanroom != null && !cleanroom.isEmpty()) {
                    store.setById("cleanroom_type", cleanroom);
                }
            }
        }
    }

    /**
     * Extracts Electric Blast Furnace (EBF) required temperature for GTCEu recipes.
     */
    public static class EbfExtractor implements CoreModelProps.Extractor {

        @Override
        public String getModId() {
            return "gtceu";
        }

        @Override
        public boolean matches(Object backingRecipe, ResourceLocation categoryId) {
            return (categoryId != null && categoryId.getNamespace().equals("gtceu"))
                    || (backingRecipe != null && backingRecipe.getClass().getName().contains("GTRecipe"));
        }

        @Override
        public void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, CoreModelProps.Store store) {
            int temp = 0;
            if (recipeDataTag != null) {
                if (recipeDataTag.contains("ebf_temp")) temp = recipeDataTag.getInt("ebf_temp");
                else if (recipeDataTag.contains("temp")) temp = recipeDataTag.getInt("temp");
                else if (recipeDataTag.contains("temperature")) temp = recipeDataTag.getInt("temperature");
            }
            if (temp > 0) {
                store.setById("ebf_temperature", temp);
            }
        }
    }

    /**
     * Extracts Fusion Reactor start energy (EU to start) and reflector tiers for GTCEu recipes.
     */
    public static class FusionEnergyExtractor implements CoreModelProps.Extractor {

        @Override
        public String getModId() {
            return "gtceu";
        }

        @Override
        public boolean matches(Object backingRecipe, ResourceLocation categoryId) {
            if (categoryId != null) {
                String ns = categoryId.getNamespace().toLowerCase(Locale.ROOT);
                String path = categoryId.getPath().toLowerCase(Locale.ROOT);
                if (ns.equals("gtceu") || ns.equals("start_core") || ns.equals("gtceu_start") || ns.equals("star_technology") || ns.equals("start")) {
                    return true;
                }
                if (path.contains("fusion") || path.contains("reflector")) {
                    return true;
                }
            }
            return backingRecipe != null && backingRecipe.getClass().getName().contains("GTRecipe");
        }

        @Override
        public void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, CoreModelProps.Store store) {
            long euToStart = extractEuFromTag(recipeDataTag);
            int minReflectorTier = extractReflectorFromTag(recipeDataTag);

            if (backingRecipe != null) {
                long reflectionEu = extractEuFromReflection(backingRecipe);
                if (reflectionEu > 0 && euToStart <= 0) {
                    euToStart = reflectionEu;
                }
                int reflectionRefl = extractReflectorFromReflection(backingRecipe);
                if (reflectionRefl > 0 && minReflectorTier <= 0) {
                    minReflectorTier = reflectionRefl;
                }
            }

            if (minReflectorTier <= 0 && categoryId != null) {
                String path = categoryId.getPath().toLowerCase(Locale.ROOT);
                if (path.contains("reflector")) {
                    if (path.contains("ii") || path.endsWith("_2")) minReflectorTier = 2;
                    else if (path.contains("iii") || path.endsWith("_3")) minReflectorTier = 3;
                    else if (path.contains("iv") || path.endsWith("_4")) minReflectorTier = 4;
                    else minReflectorTier = 1;
                }
            }

            if (euToStart > 0) {
                store.setById("fusion_start_eu", euToStart);
            }
            if (minReflectorTier > 0) {
                store.setById("required_reflector_tier", minReflectorTier);
            }
        }

        private long extractEuFromTag(CompoundTag recipeDataTag) {
            if (recipeDataTag == null) return 0L;
            for (String key : recipeDataTag.getAllKeys()) {
                String k = key.toLowerCase(Locale.ROOT);
                if (k.contains("start") && (k.contains("eu") || k.contains("energy"))) {
                    try {
                        return recipeDataTag.getLong(key);
                    } catch (Throwable t) {
                        return recipeDataTag.getInt(key);
                    }
                }
            }
            return 0L;
        }

        private int extractReflectorFromTag(CompoundTag recipeDataTag) {
            if (recipeDataTag == null) return 0;
            for (String key : recipeDataTag.getAllKeys()) {
                String k = key.toLowerCase(Locale.ROOT);
                if (k.contains("reflector")) {
                    return recipeDataTag.getInt(key);
                }
            }
            return 0;
        }

        private long extractEuFromReflection(Object backingRecipe) {
            List<?> condList = getRecipeConditions(backingRecipe);
            if (condList == null) return 0L;

            for (Object c : condList) {
                long val = tryExtractEuFromCondition(c);
                if (val > 0) return val;
            }
            return 0L;
        }

        private int extractReflectorFromReflection(Object backingRecipe) {
            List<?> condList = getRecipeConditions(backingRecipe);
            if (condList == null) return 0;

            for (Object c : condList) {
                int val = tryExtractReflectorFromCondition(c);
                if (val > 0) return val;
            }
            return 0;
        }

        private List<?> getRecipeConditions(Object backingRecipe) {
            if (backingRecipe == null) return null;
            try {
                Method mConds = backingRecipe.getClass().getMethod("conditions");
                Object conds = mConds.invoke(backingRecipe);
                if (conds instanceof List<?> condList) {
                    return condList;
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private long tryExtractEuFromCondition(Object c) {
            if (c == null) return 0L;
            String cName = c.getClass().getName();
            if (!cName.contains("Fusion") && !cName.contains("Reflector")) return 0L;

            return readNumericMember(c, "getEuToStart", "euToStart");
        }

        private int tryExtractReflectorFromCondition(Object c) {
            if (c == null) return 0;
            String cName = c.getClass().getName();
            if (!cName.contains("Reflector") && !cName.contains("Fusion")) return 0;

            long val = readNumericMember(c, "getReflectorTier", "reflectorTier");
            if (val <= 0) {
                val = readNumericMember(c, "getMinReflectorTier", "minReflectorTier");
            }
            return val > 0 ? (int) val : 0;
        }

        private long readNumericMember(Object target, String methodName, String fieldName) {
            try {
                Method m = target.getClass().getMethod(methodName);
                Object res = m.invoke(target);
                if (res instanceof Number num) return num.longValue();
            } catch (Throwable ignored) {}
            try {
                Field f = target.getClass().getField(fieldName);
                Object res = f.get(target);
                if (res instanceof Number num) return num.longValue();
            } catch (Throwable ignored) {}
            return 0L;
        }
    }
}
