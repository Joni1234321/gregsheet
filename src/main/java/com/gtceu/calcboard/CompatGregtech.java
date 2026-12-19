package com.gtceu.calcboard;

import com.gtceu.calcboard.CompatGregtechMcf.ModuleType;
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
 * Mod adapter for GregTech CEu Modern (GTCEu): hardware addons, overclocks, multiblock parts lists and recipe conversion.
 * Most work is handed to the other CompatGregtech* files.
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
            ResourceLocation.tryParse("minecraft:smelting"), ResourceLocation.tryParse("minecraft:blasting"), ResourceLocation.tryParse("minecraft:smoking"),
            ResourceLocation.tryParse("minecraft:campfire_cooking"), ResourceLocation.tryParse("minecraft:furnace"));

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
        CompatGregtechMultiblocks.StructureScanner.invalidateTextCaches();
    }

    @Override
    public boolean isLoaded() {
        try {
            return ModList.get() == null || ModList.get().isLoaded("gtceu");
        } catch (Throwable ignored) {
            return true;
        }
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        // Info pages (ore processing / vein / bedrock diagrams, multiblock previews) are not recipes a machine runs
        return categoryId != null && CompatGregtechRecipes.Handler.isGTCategoryNamespace(categoryId.getNamespace())
                && !categoryId.getPath().endsWith("_diagram") && !categoryId.getPath().equals("multiblock_info");
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null || CoreUtil.ModCompat.isCreateMachine(node) || CompatThermal.Augments.isThermalMachine(node)) return false;
        if (node.getEnergyTypeOverride() == CoreModelTypes.Energy.KINETIC_SU) return false;
        if (CompatGregtechHardware.Fusion.isFusion(node)) return true;
        if (node.getRecipeCategoryId() != null && VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId())) return true;

        for (ResourceLocation id : new ResourceLocation[] {node.getMachineIcon(), node.getRecipeCategoryId()}) {
            if (id == null) continue;
            String ns = id.getNamespace().toLowerCase(Locale.ROOT);
            if (ns.equals("minecraft") || ns.equals("emi")) return false;
            if (CompatGregtechRecipes.Handler.isGTCategoryNamespace(ns)) return true;
        }
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            if (ws != null && CompatGregtechRecipes.Handler.isGTCategoryNamespace(ws.getNamespace())) return true;
        }
        return node.getEnergyTypeOverride() == CoreModelTypes.Energy.ELECTRIC_EU || (node.getEnergyTypeOverride() == null && node.getBaseEUt() > 0
                && (node.getMachineIcon() == null || !node.getMachineIcon().getNamespace().equals("minecraft")));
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
    public void accumulateStructureSlots(ResourceLocation itemId, CoreCatalogParts.Category category, int amount, CoreCatalogParts.Structures.StructureSlotCounts slots) {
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
        if (CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon()) || CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId())) return false;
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

    @Override
    public boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        return CompatGregtechAddons.Compatibility.canInstallAddon(node, addon);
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
        if (node != null && node.isMultiblock()) CompatGregtechAddons.Compatibility.updateNodeTierFromEnergyHatches(node);
    }

    @Override
    public void buildAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
        if (addon == null || tooltip == null) return;
        if (addon.getCategory() == CoreCatalogAddon.Category.ROTOR) {
            int eff = (int) Math.round(addon.getDurationMultiplier() * 100.0);
            int pwr = addon.getRotorPower() > 0 ? addon.getRotorPower() : 100;
            tooltip.add(Badges.line("§a⚙ ", "gui.gtcalcboard.addon.rotor.efficiency", eff + "%"));
            tooltip.add(Badges.line("§6⚡ ", "gui.gtcalcboard.addon.rotor.power", pwr + "%"));
        } else if (addon.getCategory() == CoreCatalogAddon.Category.COIL) {
            tooltip.add(Badges.line("§6♨ ", "gui.gtcalcboard.addon.stat.coil_temp", addon.getCoilTemperature()));
            CoreCatalogAddon tailored = addon.forMachine(node);
            if (tailored.getParallelMultiplier() > 1) {
                tooltip.add(Badges.line("§b⚡ ", "gui.gtcalcboard.addon.stat.parallel", tailored.getParallelMultiplier()));
            }
            if (tailored.getDurationMultiplier() != 1.0) {
                tooltip.add(Badges.line("§a⏳ ", "gui.gtcalcboard.addon.stat.speed_mult", String.format(Locale.ROOT, "%.2fx", 1.0 / tailored.getDurationMultiplier())));
            }
            if (tailored.getEutMultiplier() != 1.0) {
                tooltip.add(Badges.line("§e⚡ ", "gui.gtcalcboard.addon.stat.eut_mult", String.format(Locale.ROOT, "%.2fx", tailored.getEutMultiplier())));
            }
        } else if (addon.getCategory() == CoreCatalogAddon.Category.REFLECTOR) {
            tooltip.add(Badges.line("§b✦ ", "gui.gtcalcboard.addon.reflector.tier", addon.getReflectorTier()));
        }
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
        if (CompatGregtechHardware.Fusion.isFusion(node)) {
            CompatGregtechAddons.Reflector noRefl = new CompatGregtechAddons.Reflector("gtceu:reflector_none",
                    Component.translatable("gui.gtcalcboard.reflector.none").getString(),
                    Component.translatable("gui.gtcalcboard.reflector.none_desc").getString(), null, 0);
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
        if (addon != null && targetNode != null && addon.getCategory() == CoreCatalogAddon.Category.COIL) {
            return CompatGregtechHardware.Coils.tailorCoilAddon(addon, targetNode);
        }
        return addon;
    }

    @Override
    public CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
        return CompatGregtechPower.computeOverclock(node, targetTier, isGenerator);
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
    public CoreModelRecipe.CompoundBuilder.CompoundCluster buildCompoundRecipe(Object recipeObj, Object backingRecipe,
            ResourceLocation preferredWorkstation, double startX, double startY) {
        if (backingRecipe == null && recipeObj == null) return null;
        if (!CompatGregtechRecipes.Layered.isLayeredRecipe(backingRecipe, recipeObj)) return null;

        String machineName = preferredWorkstation != null ? CoreUtil.RecipeConversion.formatName(preferredWorkstation.getPath()) : resolveMachineName(recipeObj, backingRecipe);
        ResourceLocation icon = preferredWorkstation;
        if (icon == null) {
            var bridge = CoreMods.ViewerBridges.getActiveBridge();
            icon = bridge != null ? bridge.findMachineIcon(recipeObj) : null;
        }
        CoreModelRecipe.Details details = new CoreModelRecipe.Details();
        CompatGregtechRecipes.Handler.extractGTRecipeDetails(backingRecipe != null ? backingRecipe : recipeObj, details);
        return CompatGregtechRecipes.Layered.buildCompoundCluster(backingRecipe, recipeObj, machineName, icon, preferredWorkstation, details.tier, startX, startY);
    }

    private static String resolveMachineName(Object recipeObj, Object backingRecipe) {
        ResourceLocation catId = CompatGregtechRecipes.Handler.extractRecipeCategoryId(recipeObj, backingRecipe);
        if (catId != null) return CoreUtil.RecipeConversion.formatName(catId.getPath());
        if (recipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe emi && emi.getCategory() != null && emi.getCategory().getId() != null) {
            return CoreUtil.RecipeConversion.formatName(emi.getCategory().getId().getPath());
        }
        return "Machine";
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
        if (node.getSteamMode() != null && node.getSteamMode().isSteam()) return true;
        if (CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon()) || CoreCatalogMultiblocks.isSteamMultiblock(node.getMultiblockWorkstation())) return true;
        if (node.getRecipeCategoryId() != null) {
            CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
            if ((cap != null && cap.supportsSteamMode()) || VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId())) return true;
        }
        for (ResourceLocation ws : node.getAvailableWorkstations()) {
            if (ws == null) continue;
            String path = ws.getPath();
            if (CoreCatalogMultiblocks.isSteamMultiblock(ws) || path.startsWith("steam_") || path.startsWith("lp_steam_") || path.startsWith("hp_steam_")) return true;
            if (ws.getNamespace().equals("gtceu")) {
                Object def = CompatGregtechReflection.getMachineDefinition(ws);
                if (def != null && CompatGregtechMachines.Capabilities.isSteamDefinition(def, ws)) return true;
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
        return CompatGregtechMachines.Overclock.hasNativePerfectOverclock(machineId);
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

    @Override
    public List<CoreCatalogParts.StructurePart> resolveStructureParts(CoreModelNode node, boolean dualLowerTierEnergyHatches, CoreCatalogParts.HatchTierMode hatchTierMode) {
        if (node == null) return List.of();
        ResourceLocation machineId = node.getMachineIcon();
        if (node.isMultiblock() || (machineId != null && CoreCatalogMultiblocks.isMultiblock(machineId))) {
            return CompatGregtechMultiblocks.PartsResolver.resolveStructureParts(node, dualLowerTierEnergyHatches, hatchTierMode);
        }
        return CoreMods.Adapter.super.resolveStructureParts(node, dualLowerTierEnergyHatches, hatchTierMode);
    }

    /** A Modular Combustion Frame counts as itself plus one multiblock per docked module. */
    @Override
    public int getMultiblockCount(CoreModelNode node, int baseMachineCount) {
        if (!CompatGregtechCombustion.isModularCombustionFrame(node)) return baseMachineCount;
        return baseMachineCount * (1 + CompatGregtechCombustion.getMCFConfiguration(node).getActiveSlotCount());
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
        CoreModelProps.Extractors.register(new CircuitExtractor());
    }

    /** GregTech overclocks count tiers above the recipe; a ULV recipe gets one fewer. */
    @Override
    public int calculateTierDelta(CoreModelNode node, CoreModelTypes.Voltage targetTier, CoreModelTypes.Voltage recipeTier) {
        if (targetTier == null || recipeTier == null) return 0;
        int delta = targetTier.ordinal() - recipeTier.ordinal();
        if (recipeTier == CoreModelTypes.Voltage.ULV) delta--;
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
            if (mCls != null && CompatGregtechReflection.isCoilWorkableClass(mCls)) return true;
        }
        return CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(machineId).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC;
    }

    @Override
    public boolean isCombustionEngine(ResourceLocation machineId) {
        return CompatGregtechCombustion.isCombustionEngine(machineId);
    }

    @Override
    public boolean isTurbine(ResourceLocation machineId) {
        if (machineId == null) return false;
        if (CoreCatalog.Turbines.classifyTurbineId(machineId) != null || CoreCatalog.Turbines.getTurbineBaseTier(machineId) != null) return true;
        return hasTurbineSignature(machineId, CoreCatalog.Turbines.getTurbineAlias(machineId));
    }

    @Override
    public boolean isPlasmaTurbine(CoreModelNode node) {
        return CompatGregtechTurbines.Plasma.isPlasmaTurbine(node);
    }

    @Override
    public boolean isCombustionMachine(CoreModelNode node) {
        return CompatGregtechCombustion.isCombustionEngine(node);
    }

    @Override
    public boolean hasTurbineSignature(ResourceLocation machineId, ResourceLocation alias) {
        Object gtDef = CompatGregtechReflection.getMachineDefinition(machineId);
        if (gtDef == null && alias != null) gtDef = CompatGregtechReflection.getMachineDefinition(alias);
        return gtDef != null && CompatGregtechReflection.hasTurbineSignature(gtDef);
    }

    @Override
    public boolean isThreadingAvailable(CoreModelNode node) {
        return CompatStarTech.Threading.isThreadingAvailable(node);
    }

    @Override
    public boolean hasThreading(CoreModelNode node) {
        return CompatStarTech.Threading.hasThreading(node);
    }

    @Override
    public void setThreadingActive(CoreModelNode node, boolean active) {
        CompatStarTech.Threading.setThreadingActive(node, active);
    }

    @Override
    public List<CoreModelPorts.Projected> projectInputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
        return Ports.INSTANCE.projectInputPorts(node, baseSpec);
    }

    @Override
    public List<CoreModelPorts.Projected> projectOutputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
        return Ports.INSTANCE.projectOutputPorts(node, baseSpec);
    }

    @Override
    public List<CoreModelRecipe.Stack> sanitizeLegacyCoreInputs(CoreModelNode node, List<CoreModelRecipe.Stack> savedInputs) {
        return Ports.INSTANCE.sanitizeLegacyCoreInputs(node, savedInputs);
    }

    /** GTCEu property keys. The names are saved in boards, so never change them. */
    public static final class Properties {
        public static final CoreModelProps.Key<Long> FUSION_START_EU = CoreModelProps.register(CoreModelProps.Key.ofLong("fusion_start_eu", 0L));
        public static final CoreModelProps.Key<Integer> REQUIRED_REFLECTOR_TIER = CoreModelProps.register(CoreModelProps.Key.ofInt("required_reflector_tier", 0));
        public static final CoreModelProps.Key<Integer> EBF_TEMPERATURE = CoreModelProps.register(CoreModelProps.Key.ofInt("ebf_temperature", 0));
        public static final CoreModelProps.Key<String> CLEANROOM_TYPE = CoreModelProps.register(CoreModelProps.Key.ofString("cleanroom_type", ""));
        public static final CoreModelProps.Key<Integer> BOILER_THROTTLE = CoreModelProps.register(CoreModelProps.Key.ofInt("boiler_throttle", 100));

        public static final CoreModelProps.Key<Integer> TURBINE_ROTOR_EFFICIENCY = CoreModelProps.register(CoreModelProps.Key.ofInt("rotor_efficiency", 100));
        public static final CoreModelProps.Key<Integer> TURBINE_ROTOR_POWER = CoreModelProps.register(CoreModelProps.Key.ofInt("rotor_power", 100));
        public static final CoreModelProps.Key<String> TURBINE_ROTOR_NAME = CoreModelProps.register(CoreModelProps.Key.ofString("rotor_name", "Standard (100%)"));
        public static final CoreModelProps.Key<CoreModelTypes.Voltage> ROTOR_HOLDER_TIER = CoreModelProps.register(CoreModelProps.Key.ofEnum("rotor_holder_tier", CoreModelTypes.Voltage.class, null));
        public static final CoreModelProps.Key<CoreModelTypes.Voltage> DYNAMO_HATCH_TIER = CoreModelProps.register(CoreModelProps.Key.ofEnum("dynamo_hatch_tier", CoreModelTypes.Voltage.class, null));
        public static final CoreModelProps.Key<Integer> DYNAMO_AMPERAGE = CoreModelProps.register(CoreModelProps.Key.ofInt("dynamo_amperage", 16));
        public static final CoreModelProps.Key<Boolean> LUBRICANT_BOOST = CoreModelProps.register(CoreModelProps.Key.ofBoolean("lubricant_boost", false));
        public static final CoreModelProps.Key<Boolean> COOLANT_BOOST = CoreModelProps.register(CoreModelProps.Key.ofBoolean("coolant_boost", false));
        public static final CoreModelProps.Key<Double> ROTOR_WEAR_PER_SEC = CoreModelProps.register(CoreModelProps.Key.ofDouble("rotor_wear_per_sec", 0.0));
        public static final CoreModelProps.Key<Integer> EBF_PERFECT_OC_COUNT = CoreModelProps.register(CoreModelProps.Key.ofInt("ebf_perfect_oc_count", 0));

        public static final CoreModelProps.Key<Boolean> OXYGEN_BOOST = CoreModelProps.register(CoreModelProps.Key.ofBoolean("oxygen_boost", false));
        public static final CoreModelProps.Key<Boolean> LIQUID_OXYGEN_BOOST = CoreModelProps.register(CoreModelProps.Key.ofBoolean("liquid_oxygen_boost", false));
        public static final CoreModelProps.Key<String> COMBUSTION_COOLANT_TYPE = CoreModelProps.register(CoreModelProps.Key.ofString("combustion_coolant_type", "none"));
        public static final CoreModelProps.Key<String> COMBUSTION_OXIDIZER_TYPE = CoreModelProps.register(CoreModelProps.Key.ofString("combustion_oxidizer_type", "none"));
        public static final CoreModelProps.Key<String> MCF_COOLANT_TYPE = CoreModelProps.register(CoreModelProps.Key.ofString("mcf_coolant_type", "none"));
        public static final CoreModelProps.Key<String> MCF_SLOTS_DATA = CoreModelProps.register(CoreModelProps.Key.ofString("mcf_slots_data", "[]"));

        private Properties() {}

        /** Loads the class, which registers the keys above. */
        public static void init() {}
    }

    /** The one main kind of a GTCEu machine, worked out from its generator role, machine class and capabilities. */
    public enum Archetype {
        /** Distillation Tower, Chemical Reactor, Centrifuge, Assembler... */
        STANDARD_PROCESSING,
        /** Heating coil machines: Electric Blast Furnace, Pyrolyse Oven, Cracker, Multi Smelter... */
        COIL_HEATED,
        /** Steam, Gas and Plasma Turbines. */
        TURBINE,
        /** Combustion generators and engines. */
        COMBUSTION_GENERATOR,
        /** Steam machines and boilers. */
        STEAM_MACHINE,
        /** Fusion Reactor MK1-MK4. */
        FUSION_REACTOR,
        /** Star Technology threaded component machines. */
        THREADED_SYNTHESIS
    }

    /**
     * Port projection for GregTech machines: adds the extra fluid inputs (steam, oxygen boost, coolant, lubricant,
     * oxidizer) next to the recipe's own inputs.
     */
    public static final class Ports implements CoreMods.PortProjection {

        private static final Ports INSTANCE = new Ports();
        private static final ResourceLocation STEAM_ID = ResourceLocation.tryParse("gtceu:steam");
        private static final Map<ResourceLocation, String> FLUID_NAMES = Map.of(
                CompatGregtechCombustion.OXYGEN, "Oxygen", CompatGregtechCombustion.LIQUID_OXYGEN, "Liquid Oxygen",
                CompatGregtechCombustion.LUBRICANT, "Lubricant", CompatGregtechCombustion.TUNGSTEN_DISULFIDE, "Tungsten Disulfide",
                CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID, "White Fuming Nitric Acid", CompatGregtechCombustion.RED_FUMING_NITRIC_ACID, "Red Fuming Nitric Acid",
                CompatGregtechCombustion.DIOXYGEN_DIFLUORIDE, "Dioxygen Difluoride", CompatGregtechCombustion.FERROCENIUM_SUPEROXIDE, "Ferrocenium Superoxide",
                CompatGregtechCombustion.DISTILLED_WATER, "Distilled Water", CompatGregtechCombustion.DEIONIZED_WATER, "Deionized Water");

        private Ports() {}

        public static Ports getInstance() {
            return INSTANCE;
        }

        @Override
        public List<CoreModelPorts.Projected> projectInputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (node == null) return Collections.emptyList();
            List<CoreModelPorts.Projected> ports = new ArrayList<>();
            double durSec = Math.max(0.05, node.getBaseDurationTicks() / 20.0);
            if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
                projectMCFInputs(node, ports, durSec);
                return Collections.unmodifiableList(ports);
            }

            List<CoreModelRecipe.Stack> coreInputs = baseSpec != null && baseSpec.baseInputs() != null && !baseSpec.baseInputs().isEmpty()
                    ? baseSpec.baseInputs() : node.getInputs();
            if (coreInputs != null && !coreInputs.isEmpty()) {
                coreInputs = sanitizeLegacyCoreInputs(node, coreInputs);
                for (int i = 0; i < coreInputs.size(); i++) ports.add(CoreModelPorts.Projected.ofCore(coreInputs.get(i), i));
            }
            appendSteamInput(node, ports);
            appendCombustionInputs(node, ports, durSec);
            return Collections.unmodifiableList(ports);
        }

        @Override
        public List<CoreModelPorts.Projected> projectOutputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (node == null) return Collections.emptyList();
            List<CoreModelRecipe.Stack> baseOutputs = baseSpec != null && baseSpec.baseOutputs() != null && !baseSpec.baseOutputs().isEmpty()
                    ? baseSpec.baseOutputs() : node.getOutputs();
            if (baseOutputs == null || baseOutputs.isEmpty()) return Collections.emptyList();
            List<CoreModelPorts.Projected> ports = new ArrayList<>(baseOutputs.size());
            for (int i = 0; i < baseOutputs.size(); i++) ports.add(CoreModelPorts.Projected.ofCore(baseOutputs.get(i), i));
            return Collections.unmodifiableList(ports);
        }

        private static void appendSteamInput(CoreModelNode node, List<CoreModelPorts.Projected> ports) {
            CoreModelTypes.SteamMode steamMode = node.getSteamMode();
            if (steamMode == null || !steamMode.isSteam()) return;
            double durTicks = node.getBaseDurationTicks() * steamMode.getDurationMultiplier();
            double batchAmount;
            if (node.isMultiblock() || CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())) {
                double steamRatePerTick = CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.getMachineIcon(), steamMode);
                batchAmount = (steamRatePerTick * durTicks) / Math.max(1, node.getParallel());
            } else {
                // Singleblock steam machines burn 2 steam per EU.
                batchAmount = ((node.getBaseEUt() > 0 ? node.getBaseEUt() : 4.0) * 2.0) * durTicks;
            }
            ports.add(CoreModelPorts.Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(STEAM_ID, "Steam", batchAmount), "gtceu:steam_mode"));
        }

        private static void appendCombustionInputs(CoreModelNode node, List<CoreModelPorts.Projected> ports, double durSec) {
            if (!CompatGregtechCombustion.isCombustionEngine(node)) return;
            int parallel = Math.max(1, CompatGregtechPower.computeEffectiveParallel(node));

            if (CompatGregtechCombustion.isLargeCombustionEngine(node)) {
                if (CompatGregtechCombustion.isOxygenBoosted(node)) addAux(ports, CompatGregtechCombustion.OXYGEN, 20.0, durSec, parallel, "gtceu:oxygen_boost");
            } else if (CompatGregtechCombustion.isExtremeCombustionEngine(node)) {
                if (CompatGregtechCombustion.isLiquidOxygenBoosted(node)) addAux(ports, CompatGregtechCombustion.LIQUID_OXYGEN, 80.0, durSec, parallel, "gtceu:liquid_oxygen_boost");
            } else if (CompatGregtechCombustion.isStarTCombustionModule(node) || CompatGregtechCombustion.isStarTRocketModule(node)) {
                ModuleType type = ModuleType.fromMachineId(node.getMachineIcon());
                if (type == null) return;
                addAux(ports, type.getLubricantFluid(), type.getLubricantMbPerPeriod() / 3.6, durSec, parallel, "start_core:lubricant");
                if (CompatGregtechCombustion.isOxidizerBoosted(node)) {
                    addAux(ports, type.getOxidizerFluid(), type.getOxidizerMbPerPeriod() / 3.6, durSec, parallel, type.getOxidizerAddonId());
                }
            }
        }

        private static void addAux(List<CoreModelPorts.Projected> ports, ResourceLocation fluid, double ratePerSec, double durSec, int parallel, String sourceAddonId) {
            double batch = (ratePerSec * durSec) / parallel;
            ports.add(CoreModelPorts.Projected.ofAuxInput(CoreModelRecipe.Stack.fluid(fluid, FLUID_NAMES.getOrDefault(fluid, fluid.getPath()), batch), sourceAddonId));
        }

        /** Fuels are the frame's own recipe; coolant and each module's lubricant/oxidizer come on top. */
        private static void projectMCFInputs(CoreModelNode node, List<CoreModelPorts.Projected> ports, double durSec) {
            int parallel = Math.max(1, CompatGregtechPower.computeEffectiveParallel(node));
            int coreIdx = 0;
            for (Map.Entry<CompatGregtechMcf.Fuel, Double> entry : CompatGregtechCombustion.getMCFFuelDemandMbPerSec(node).entrySet()) {
                CompatGregtechMcf.Fuel fuel = entry.getKey();
                double batch = (entry.getValue() * durSec) / parallel;
                ports.add(new CoreModelPorts.Projected(CoreModelRecipe.Stack.fluid(fuel.getFluidId(), fuel.getDisplayName(), batch), CoreModelPorts.Role.CORE_RECIPE, coreIdx++, null));
            }

            double coolantRate = CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node);
            if (coolantRate > 0.0) {
                String coolant = CompatGregtechCombustion.getMCFCoolantType(node);
                if ("distilled_water".equalsIgnoreCase(coolant)) {
                    addAux(ports, CompatGregtechCombustion.DISTILLED_WATER, coolantRate, durSec, parallel, "start_core:distilled_water_coolant");
                } else if ("deionized_water".equalsIgnoreCase(coolant)) {
                    addAux(ports, CompatGregtechCombustion.DEIONIZED_WATER, coolantRate, durSec, parallel, "start_core:deionized_water_coolant");
                }
            }

            Map<ResourceLocation, Double> auxRates = new LinkedHashMap<>();
            for (CompatGregtechMcf.Slot slot : CompatGregtechCombustion.getMCFConfiguration(node).getActiveSlots()) {
                ModuleType type = slot.getModuleType();
                auxRates.merge(type.getLubricantFluid(), type.getLubricantMbPerPeriod() / 3.6, Double::sum);
                if (slot.isOxidizerBoosted()) auxRates.merge(type.getOxidizerFluid(), type.getOxidizerMbPerPeriod() / 3.6, Double::sum);
            }
            auxRates.forEach((fluid, rate) -> addAux(ports, fluid, rate, durSec, parallel, "start_core:mcf_auxiliary"));
        }

        /** Drops the steam and combustion extras that older boards saved as normal recipe inputs. */
        @Override
        public List<CoreModelRecipe.Stack> sanitizeLegacyCoreInputs(CoreModelNode node, List<CoreModelRecipe.Stack> savedInputs) {
            if (savedInputs == null) return Collections.emptyList();
            boolean isSteam = node != null && node.getSteamMode() != null && node.getSteamMode().isSteam();
            boolean isCombustion = node != null && (CompatGregtechCombustion.isCombustionEngine(node) || CompatGregtechCombustion.isModularCombustionFrame(node));
            List<CoreModelRecipe.Stack> result = new ArrayList<>();
            for (CoreModelRecipe.Stack in : savedInputs) {
                if (in.isFluid() && ((isSteam && STEAM_ID.equals(in.getId())) || (isCombustion && CompatGregtechCombustion.COMBUSTION_AUXILIARY_FLUIDS.contains(in.getId())))) continue;
                result.add(in.copy());
            }
            return result;
        }
    }

    /** GTCEu node badges: fusion, cleanroom, reflector, turbine deficit, energy hatch, coils, combustion boosts, Hell Forge. */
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
            CoreModelProps.Badges.register((node, store) -> hellForgeBadges(node));
        }

        static Component line(String prefix, String key, Object... args) {
            return Component.literal(prefix).append(Component.translatable(key, args));
        }

        /** A red warning badge from plain translated lines. */
        private static List<CoreModelProps.Badge> warning(String text, String... lines) {
            List<Component> tooltip = new ArrayList<>();
            for (String l : lines) tooltip.add(Component.literal(l));
            return List.of(new CoreModelProps.Badge(text, 0xFFFF5555, 0xEE3D1E1E, 0xFFFF5555, List.copyOf(tooltip), true));
        }

        private static String tr(String key) {
            return Component.translatable(key).getString();
        }

        /** Fusion reactor Mk level and the energy needed to start it. */
        private static List<CoreModelProps.Badge> fusionBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || store == null) return List.of();
            long startEU = store.get(Properties.FUSION_START_EU);
            if (startEU <= 0 && !CompatGregtechHardware.Fusion.isFusionCategory(node.getRecipeCategoryId()) && !node.isFusion()) return List.of();

            CoreModelTypes.Voltage ctrlTier = extractVoltageTierFromIcon(node.getMachineIcon());
            CoreModelTypes.Voltage tier = ctrlTier != null ? ctrlTier : node.getTargetTier();
            String mkLabel;
            switch (tier) {
                case LuV -> mkLabel = "Mk1";
                case ZPM -> mkLabel = "Mk2";
                case UV -> mkLabel = "Mk3";
                case UHV -> mkLabel = "AUX I";
                case UEV -> mkLabel = "Mk4";
                case UIV -> mkLabel = "AUX II";
                case UXV -> mkLabel = "Mk5";
                case OpV -> mkLabel = "AUX III";
                case MAX -> mkLabel = "Mk6";
                default -> mkLabel = "Mk" + (startEU <= 160_000_000L ? 1 : (startEU <= 320_000_000L ? 2 : 3));
            }

            CoreModelProps.Badge tierBadge = new CoreModelProps.Badge("⚛ " + mkLabel, 0xFFFFFFFF, 0xEE3D1B5E, 0xFFCC44FF, List.of(
                    line("§d⚛ ", "gui.gtcalcboard.badge.fusion_reactor_title", mkLabel),
                    line("§7", "gui.gtcalcboard.badge.operating_voltage_tier", "§f" + node.getTargetTier().getName())));
            if (startEU <= 0) return List.of(tierBadge);

            String compact = CoreUtil.Numbers.formatCompactNumber(startEU);
            return List.of(tierBadge, new CoreModelProps.Badge("⚡ " + compact + " EU", 0xFFFFAA00, 0xEE3D2B1E, 0xFFFFAA00, List.of(
                    line("§e⚡ ", "gui.gtcalcboard.fusion_start_buffer_title"),
                    line("§7", "gui.gtcalcboard.badge.required_ignition_energy", String.format(Locale.ROOT, "§e%,d", startEU)),
                    Component.literal(String.format(Locale.ROOT, "§7Formatted: §f%s EU", compact)))));
        }

        /** Cleanroom or sterile room needed by the recipe. */
        private static List<CoreModelProps.Badge> cleanroomBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || store == null) return List.of();
            String cleanroom = store.get(Properties.CLEANROOM_TYPE);
            if (cleanroom == null || cleanroom.isEmpty()) return List.of();
            String label = cleanroom.toLowerCase(Locale.ROOT).startsWith("sterile") ? "☣ Sterile" : "★ Cleanroom";
            return List.of(new CoreModelProps.Badge(label, 0xFF55FFFF, 0xEE1E2D3D, 0xFF55FFFF, List.of(
                    line("§b★ ", "gui.gtcalcboard.badge.cleanroom_required"),
                    line("§7", "gui.gtcalcboard.badge.cleanroom_type", "§f" + cleanroom))));
        }

        /** Fusion reflector: installed tier against the one required. Each tier above doubles speed. */
        private static List<CoreModelProps.Badge> reflectorBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || store == null) return List.of();
            int reqTier = store.get(Properties.REQUIRED_REFLECTOR_TIER);
            int instTier = node.getInstalledReflectorTier();
            if (reqTier <= 0) {
                if (instTier <= 0) return List.of();
                return List.of(new CoreModelProps.Badge("✦ T" + instTier, 0xFF55FFFF, 0xEE1E3D3D, 0xFF55FFFF, List.of(
                        line("§b✦ ", "gui.gtcalcboard.reflector_installed_title"),
                        line("§7", "gui.gtcalcboard.badge.installed_reflector", "§bTier " + instTier))));
            }
            if (instTier < reqTier) {
                return List.of(new CoreModelProps.Badge(Component.translatable("gui.gtcalcboard.node_badge.reflector_required", reqTier).getString(),
                        0xFFFF5555, 0xEE3D1E1E, 0xFFFF5555, List.of(
                        line("§c⚠ ", "gui.gtcalcboard.reflector_missing_title"),
                        line("§7", "gui.gtcalcboard.badge.required_reflector", reqTier),
                        line("§7", "gui.gtcalcboard.badge.installed_reflector", instTier > 0 ? ("§eTier " + instTier) : tr("gui.gtcalcboard.reflector.none")),
                        line("§c❌ ", "gui.gtcalcboard.reflector_missing_desc", reqTier)), true));
            }
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(line("§b✦ ", "gui.gtcalcboard.reflector_valid_title"));
            tooltip.add(line("§7", "gui.gtcalcboard.badge.installed_reflector", "§aTier " + instTier));
            tooltip.add(line("§7", "gui.gtcalcboard.badge.required_reflector", reqTier));
            int boost = instTier - reqTier;
            if (boost > 0) tooltip.add(line("§e⚡ ", "gui.gtcalcboard.reflector_boost_tooltip", boost, 1 << boost));
            tooltip.add(line("§a✔ ", "gui.gtcalcboard.reflector_met"));
            return List.of(new CoreModelProps.Badge("✦ T" + instTier, 0xFF55FFFF, 0xEE1E3D3D, 0xFF55FFFF, tooltip));
        }

        /** A turbine that does not get enough fuel. */
        private static List<CoreModelProps.Badge> turbineDeficitBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || !CompatGregtechTurbines.isTurbine(node)) return List.of();
            CoreModelGraph graph = CoreStorage.getInstance().getActiveGraph();
            if (graph == null || !CompatGregtechTurbines.hasTurbineFlowDeficit(node, graph)) return List.of();
            return warning(tr("gui.gtcalcboard.node_badge.turbine_deficit"),
                    "§c⚠ " + tr("gui.gtcalcboard.turbine_deficit_title"),
                    "§7" + tr("gui.gtcalcboard.turbine_deficit_desc"),
                    "§c❌ " + tr("gui.gtcalcboard.node_warning.inactive"));
        }

        /** A multiblock that needs an energy hatch but has none. */
        private static List<CoreModelProps.Badge> missingEnergyHatchBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || !CompatGregtechAddons.Compatibility.requiresEnergyHatch(node) || CompatGregtechAddons.Compatibility.hasEnergyHatch(node)) return List.of();
            return warning("⚡ ⚠ " + tr("gui.gtcalcboard.node_badge.energy_hatch_missing"),
                    "§c⚠ " + tr("gui.gtcalcboard.node_warning.inactive"),
                    "§c❌ " + tr("gui.gtcalcboard.node_warning.energy_hatch_missing"));
        }

        /** Heating coil temperature against the recipe's required temperature. */
        private static List<CoreModelProps.Badge> coilBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || store == null || CompatStarTech.HellForge.isHellForge(node)) return List.of();
            int reqTemp = store.get(Properties.EBF_TEMPERATURE);
            if (reqTemp <= 0) reqTemp = node.getRecipeTemperature();

            boolean isCoilMb = node.isMultiblock() && (node.getMachineIcon() != null ? CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon())
                    : node.getMultiblockWorkstation() != null ? CoreCatalogMultiblocks.isCoilMultiblock(node.getMultiblockWorkstation())
                    : CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId()));
            int instTemp = CompatGregtechHardware.Coils.getInstalledCoilTemperature(node);

            if (reqTemp <= 0) {
                if (instTemp <= 0 || !isCoilMb) return List.of();
                return List.of(new CoreModelProps.Badge(String.format(Locale.ROOT, "♨ %,dK", instTemp), 0xFFFFAA00, 0xEE3D2E1E, 0xFFFFAA00, List.of(
                        line("§6♨ ", "gui.gtcalcboard.coil_installed_title"),
                        line("§7", "gui.gtcalcboard.badge.installed_coil", String.format(Locale.ROOT, "§e%,d", instTemp)))));
            }
            if (instTemp >= reqTemp) {
                return List.of(new CoreModelProps.Badge(String.format(Locale.ROOT, "♨ %,dK", instTemp), 0xFFFFAA00, 0xEE3D2E1E, 0xFFFFAA00, List.of(
                        line("§6♨ ", "gui.gtcalcboard.coil_valid_title"),
                        line("§7", "gui.gtcalcboard.badge.installed_coil", String.format(Locale.ROOT, "§a%,d", instTemp)),
                        line("§7", "gui.gtcalcboard.badge.required_temp", String.format(Locale.ROOT, "§f%,d", reqTemp)),
                        line("§a✔ ", "gui.gtcalcboard.coil_met"))));
            }
            return List.of(new CoreModelProps.Badge(String.format(Locale.ROOT, "♨ ⚠ %,dK", instTemp), 0xFFFF5555, 0xEE3D1E1E, 0xFFFF5555, List.of(
                    line("§c⚠ ", "gui.gtcalcboard.coil_missing_title"),
                    line("§7", "gui.gtcalcboard.badge.required_temp", String.format(Locale.ROOT, "§c%,d", reqTemp)),
                    line("§7", "gui.gtcalcboard.badge.installed_coil", String.format(Locale.ROOT, "§e%,d", instTemp)),
                    line("§c❌ ", "gui.gtcalcboard.coil_missing_desc", reqTemp)), true));
        }

        /** Oxygen, oxidizer and coolant boosts on combustion engines. */
        private static List<CoreModelProps.Badge> combustionBoostBadges(CoreModelNode node, CoreModelProps.Store store) {
            if (node == null || store == null || !CompatGregtechCombustion.isCombustionEngine(node)) return List.of();
            List<CoreModelProps.Badge> badges = new ArrayList<>();
            if (CompatGregtechCombustion.isOxygenBoosted(node)) {
                badges.add(boostBadge("💨 Boost (3.0x)", "oxygen_boost"));
            } else if (CompatGregtechCombustion.isLiquidOxygenBoosted(node)) {
                badges.add(boostBadge("💨 Boost (4.0x)", "liquid_oxygen_boost"));
            }
            if (CompatGregtechCombustion.isOxidizerBoosted(node)) {
                String oxName = CompatGregtechCombustion.getOxidizerDisplayName(store.get(Properties.COMBUSTION_OXIDIZER_TYPE));
                badges.add(new CoreModelProps.Badge("💨 " + oxName, 0xFF55FFAA, 0xEE1E3D2D, 0xFF55FFAA, List.of(
                        line("§b💨 ", "gui.gtcalcboard.tooltip.oxidizer_boost"),
                        line("§7", "gui.gtcalcboard.badge.oxidizer_label", "§f" + oxName),
                        line("§a✔ ", "gui.gtcalcboard.badge.oxidizer_boost_active"))));
            }
            if (CompatGregtechCombustion.isCoolantBoosted(node)) {
                String clName = CompatGregtechCombustion.getCoolantDisplayName(store.get(Properties.COMBUSTION_COOLANT_TYPE));
                badges.add(new CoreModelProps.Badge("❄ " + clName, 0xFF58D3FF, 0xEE1E2E3D, 0xFF58D3FF, List.of(
                        line("§b❄ ", "gui.gtcalcboard.tooltip.coolant_boost"),
                        line("§7", "gui.gtcalcboard.badge.coolant_label", "§f" + clName))));
            }
            return badges;
        }

        private static CoreModelProps.Badge boostBadge(String text, String boost) {
            return new CoreModelProps.Badge(text, 0xFF55FFAA, 0xEE1E3D2D, 0xFF55FFAA, List.of(
                    line("§b💨 ", "gui.gtcalcboard.addon." + boost),
                    line("§7", "gui.gtcalcboard.addon." + boost + ".desc"),
                    line("§a✔ ", "gui.gtcalcboard.node_badge." + boost)));
        }

        /** Hell Forge crucible heat; clicking the badge cycles the heating fluid. */
        private static List<CoreModelProps.Badge> hellForgeBadges(CoreModelNode node) {
            if (node == null || !CompatStarTech.HellForge.isHellForge(node)) return List.of();
            CompatStarTech.HellForge.purgeLegacyCoilAddons(node);
            int reqTemp = CompatStarTech.HellForge.getRequiredTemperature(node);
            int curTemp = CompatStarTech.HellForge.getOperatingTemperature(node);
            var fluid = CompatStarTech.HellForge.getSelectedFluid(node);
            Runnable cycleAction = () -> CompatStarTech.HellForge.cycleTemperature(node, 1);
            Component fluidLine = line("§7", "gui.gtcalcboard.badge.hellforge_fluid", "§e" + fluid.getDisplayName(), String.format(Locale.ROOT, "%,d", curTemp));
            Component cycleLine = line("§8", "gui.gtcalcboard.hellforge.click_to_cycle_fluid");

            if (reqTemp > 0 && curTemp < reqTemp) {
                return List.of(new CoreModelProps.Badge(String.format(Locale.ROOT, "🔥 ⚠ %,dMK", curTemp), 0xFFFF5555, 0xEE3D1E1E, 0xFFFF5555, List.of(
                        line("§c⚠ ", "gui.gtcalcboard.hellforge.temp_deficit_title"),
                        line("§7", "gui.gtcalcboard.badge.hellforge_required_temp", String.format(Locale.ROOT, "§c%,d", reqTemp)),
                        fluidLine,
                        line("§c❌ ", "gui.gtcalcboard.node_warning.hellforge_temp_deficit", curTemp, reqTemp),
                        cycleLine), true, cycleAction));
            }
            List<Component> tooltip = new ArrayList<>();
            tooltip.add(line("§6🔥 ", "gui.gtcalcboard.hellforge.crucible_heat"));
            tooltip.add(fluidLine);
            if (reqTemp > 0) {
                int infPar = CompatStarTech.HellForge.computeInfernalParallel(node);
                int tiersAbove = CompatStarTech.HellForge.computeExcessTiers(reqTemp, curTemp);
                tooltip.add(line("§7", "gui.gtcalcboard.badge.hellforge_required_temp", String.format(Locale.ROOT, "§f%,d", reqTemp)));
                tooltip.add(line("§a⚡ ", "gui.gtcalcboard.hellforge.infernal_parallel_tooltip", infPar, tiersAbove));
            }
            tooltip.add(cycleLine);
            return List.of(new CoreModelProps.Badge(String.format(Locale.ROOT, "🔥 %,dMK", curTemp), 0xFFFF8833, 0xEE3D2418, 0xFFFF8833, tooltip, false, cycleAction));
        }
    }

    /** Recipe data extractors for GTCEu recipes; by default they match the gtceu namespace or a GTRecipe object. */
    private abstract static class GtExtractor implements CoreModelProps.Extractor {
        @Override
        public String getModId() {
            return "gtceu";
        }

        @Override
        public boolean matches(Object backingRecipe, ResourceLocation categoryId) {
            return (categoryId != null && categoryId.getNamespace().equals("gtceu"))
                    || (backingRecipe != null && backingRecipe.getClass().getName().contains("GTRecipe"));
        }
    }

    /** Programmed Circuit number. */
    private static class CircuitExtractor extends GtExtractor {
        @Override
        public boolean matches(Object backingRecipe, ResourceLocation categoryId) {
            return (categoryId != null && "gtceu".equals(categoryId.getNamespace()))
                    || (backingRecipe != null && CompatGregtechRecipes.Handler.isGTRecipe(backingRecipe));
        }

        @Override
        public void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, CoreModelProps.Store store) {
            int circuit = CompatGregtechRecipes.Details.extractCircuitNumber(backingRecipe);
            if (circuit >= 0) store.set(CoreModelProps.CIRCUIT_NUMBER, circuit);
        }
    }

    /** Cleanroom type the recipe needs. */
    private static class CleanroomExtractor extends GtExtractor {
        @Override
        public void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, CoreModelProps.Store store) {
            if (recipeDataTag != null && !recipeDataTag.getString("cleanroom").isEmpty()) {
                store.setById("cleanroom_type", recipeDataTag.getString("cleanroom"));
            }
        }
    }

    /** Electric Blast Furnace temperature. */
    private static class EbfExtractor extends GtExtractor {
        @Override
        public void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, CoreModelProps.Store store) {
            if (recipeDataTag == null) return;
            int temp = 0;
            if (recipeDataTag.contains("ebf_temp")) temp = recipeDataTag.getInt("ebf_temp");
            else if (recipeDataTag.contains("temp")) temp = recipeDataTag.getInt("temp");
            else if (recipeDataTag.contains("temperature")) temp = recipeDataTag.getInt("temperature");
            if (temp > 0) store.setById("ebf_temperature", temp);
        }
    }

    /** Fusion start energy and required reflector tier: from the recipe data, else the recipe's conditions, else the category name. */
    private static class FusionEnergyExtractor extends GtExtractor {
        @Override
        public boolean matches(Object backingRecipe, ResourceLocation categoryId) {
            if (categoryId != null) {
                String ns = categoryId.getNamespace().toLowerCase(Locale.ROOT);
                String path = categoryId.getPath().toLowerCase(Locale.ROOT);
                if (Set.of("gtceu", "start_core", "gtceu_start", "star_technology", "start").contains(ns) || path.contains("fusion") || path.contains("reflector")) {
                    return true;
                }
            }
            return backingRecipe != null && backingRecipe.getClass().getName().contains("GTRecipe");
        }

        @Override
        public void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, CoreModelProps.Store store) {
            long euToStart = 0L;
            int minReflectorTier = 0;
            if (recipeDataTag != null) {
                for (String key : recipeDataTag.getAllKeys()) {
                    String k = key.toLowerCase(Locale.ROOT);
                    if (k.contains("start") && (k.contains("eu") || k.contains("energy"))) {
                        euToStart = recipeDataTag.getLong(key);
                        break;
                    }
                }
                for (String key : recipeDataTag.getAllKeys()) {
                    if (key.toLowerCase(Locale.ROOT).contains("reflector")) {
                        minReflectorTier = recipeDataTag.getInt(key);
                        break;
                    }
                }
            }

            for (Object c : recipeConditions(backingRecipe)) {
                if (c == null) continue;
                String cName = c.getClass().getName();
                if (!cName.contains("Fusion") && !cName.contains("Reflector")) continue;
                if (euToStart <= 0) euToStart = readNumericMember(c, "getEuToStart", "euToStart");
                if (minReflectorTier <= 0) {
                    long val = readNumericMember(c, "getReflectorTier", "reflectorTier");
                    if (val <= 0) val = readNumericMember(c, "getMinReflectorTier", "minReflectorTier");
                    if (val > 0) minReflectorTier = (int) val;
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

            if (euToStart > 0) store.setById("fusion_start_eu", euToStart);
            if (minReflectorTier > 0) store.setById("required_reflector_tier", minReflectorTier);
        }

        private static List<?> recipeConditions(Object backingRecipe) {
            if (backingRecipe == null) return List.of();
            try {
                Method mConds = backingRecipe.getClass().getMethod("conditions");
                if (mConds.invoke(backingRecipe) instanceof List<?> condList) return condList;
            } catch (Throwable ignored) {}
            return List.of();
        }

        private static long readNumericMember(Object target, String methodName, String fieldName) {
            try {
                Method m = target.getClass().getMethod(methodName);
                if (m.invoke(target) instanceof Number num) return num.longValue();
            } catch (Throwable ignored) {}
            try {
                Field f = target.getClass().getField(fieldName);
                if (f.get(target) instanceof Number num) return num.longValue();
            } catch (Throwable ignored) {}
            return 0L;
        }
    }
}
