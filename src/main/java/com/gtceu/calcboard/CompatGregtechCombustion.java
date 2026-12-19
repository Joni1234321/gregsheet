package com.gtceu.calcboard;

import static com.gtceu.calcboard.CoreModelTypes.Voltage.*;

import com.gtceu.calcboard.CompatGregtechMcf.ModuleType;
import com.gtceu.calcboard.CoreModelTypes.Voltage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Combustion generators and engines, singleblock to Star Technology modules: machine ids, old saved
 * board ids, oxygen/oxidizer/coolant boosts and the Modular Combustion Frame.
 */
public final class CompatGregtechCombustion {

    public static final ResourceLocation LV_COMBUSTION = ResourceLocation.tryParse("gtceu:lv_combustion");
    public static final ResourceLocation MV_COMBUSTION = ResourceLocation.tryParse("gtceu:mv_combustion");
    public static final ResourceLocation HV_COMBUSTION = ResourceLocation.tryParse("gtceu:hv_combustion");

    public static final ResourceLocation LV_COMBUSTION_GENERATOR = LV_COMBUSTION;
    public static final ResourceLocation MV_COMBUSTION_GENERATOR = MV_COMBUSTION;
    public static final ResourceLocation HV_COMBUSTION_GENERATOR = HV_COMBUSTION;
    public static final ResourceLocation COMBUSTION_GENERATOR = ResourceLocation.tryParse("gtceu:combustion_generator");

    // Ids used by older saved boards.
    private static final ResourceLocation LEGACY_LV_COMBUSTION_GENERATOR = ResourceLocation.tryParse("gtceu:lv_combustion_generator");
    private static final ResourceLocation LEGACY_MV_COMBUSTION_GENERATOR = ResourceLocation.tryParse("gtceu:mv_combustion_generator");
    private static final ResourceLocation LEGACY_HV_COMBUSTION_GENERATOR = ResourceLocation.tryParse("gtceu:hv_combustion_generator");

    public static final ResourceLocation LARGE_COMBUSTION_ENGINE = ResourceLocation.tryParse("gtceu:large_combustion_engine");
    public static final ResourceLocation EXTREME_COMBUSTION_ENGINE = ResourceLocation.tryParse("gtceu:extreme_combustion_engine");

    public static final ResourceLocation START_T1_COMBUSTION = ResourceLocation.tryParse("start_core:luv_combustion_module");
    public static final ResourceLocation START_T2_COMBUSTION = ResourceLocation.tryParse("start_core:zpm_combustion_module");
    public static final ResourceLocation START_T3_ROCKET = ResourceLocation.tryParse("start_core:uv_combustion_module");
    public static final ResourceLocation START_T4_ROCKET = ResourceLocation.tryParse("start_core:uev_combustion_module");
    public static final ResourceLocation START_T3_COMBUSTION = START_T3_ROCKET;
    public static final ResourceLocation START_T4_COMBUSTION = START_T4_ROCKET;
    public static final ResourceLocation START_MCF = ResourceLocation.tryParse("start_core:modular_combustion_frame");

    public static final ResourceLocation OXYGEN = ResourceLocation.tryParse("gtceu:oxygen");
    public static final ResourceLocation LIQUID_OXYGEN = ResourceLocation.tryParse("gtceu:liquid_oxygen");
    public static final ResourceLocation LUBRICANT = ResourceLocation.tryParse("gtceu:lubricant");
    public static final ResourceLocation TUNGSTEN_DISULFIDE = ResourceLocation.tryParse("gtceu:tungsten_disulfide");
    public static final ResourceLocation WHITE_FUMING_NITRIC_ACID = ResourceLocation.tryParse("gtceu:white_fuming_nitric_acid");
    public static final ResourceLocation RED_FUMING_NITRIC_ACID = ResourceLocation.tryParse("gtceu:red_fuming_nitric_acid");
    public static final ResourceLocation DIOXYGEN_DIFLUORIDE = ResourceLocation.tryParse("gtceu:dioxygen_difluoride");
    public static final ResourceLocation FERROCENIUM_SUPEROXIDE = ResourceLocation.tryParse("gtceu:ferrocenium_superoxide");
    public static final ResourceLocation DISTILLED_WATER = ResourceLocation.tryParse("gtceu:distilled_water");
    public static final ResourceLocation DEIONIZED_WATER = ResourceLocation.tryParse("gtceu:deionized_water");

    public static final Set<ResourceLocation> COMBUSTION_AUXILIARY_FLUIDS = Set.of(OXYGEN, LIQUID_OXYGEN, LUBRICANT, TUNGSTEN_DISULFIDE,
            WHITE_FUMING_NITRIC_ACID, RED_FUMING_NITRIC_ACID, DIOXYGEN_DIFLUORIDE, FERROCENIUM_SUPEROXIDE, DISTILLED_WATER, DEIONIZED_WATER);

    private static final Set<ResourceLocation> SINGLEBLOCK_COMBUSTION_GENERATORS = Set.of(LV_COMBUSTION, MV_COMBUSTION, HV_COMBUSTION,
            LEGACY_LV_COMBUSTION_GENERATOR, LEGACY_MV_COMBUSTION_GENERATOR, LEGACY_HV_COMBUSTION_GENERATOR, COMBUSTION_GENERATOR);
    private static final Set<ResourceLocation> COMBUSTION_ENGINES = Set.of(LARGE_COMBUSTION_ENGINE, EXTREME_COMBUSTION_ENGINE,
            START_T1_COMBUSTION, START_T2_COMBUSTION, START_T3_ROCKET, START_T4_ROCKET, START_MCF);
    private static final Set<ResourceLocation> START_COMBUSTION_MODULES = Set.of(START_T1_COMBUSTION, START_T2_COMBUSTION);
    private static final Set<ResourceLocation> START_ROCKET_MODULES = Set.of(START_T3_ROCKET, START_T4_ROCKET);
    private static final Set<ResourceLocation> START_MODULES = Set.of(START_T1_COMBUSTION, START_T2_COMBUSTION, START_T3_ROCKET, START_T4_ROCKET);

    private static final Map<ResourceLocation, Voltage> MACHINE_TIERS = Map.of(LV_COMBUSTION, LV, MV_COMBUSTION, MV, HV_COMBUSTION, HV,
            LARGE_COMBUSTION_ENGINE, EV, EXTREME_COMBUSTION_ENGINE, IV, START_MCF, LuV,
            START_T1_COMBUSTION, LuV, START_T2_COMBUSTION, ZPM, START_T3_ROCKET, UV, START_T4_ROCKET, UEV);

    public static final ResourceLocation COMBUSTION_CATEGORY_ID = ResourceLocation.tryParse("gtceu:combustion_generator");
    public static final ResourceLocation ROCKET_CATEGORY_ID = ResourceLocation.tryParse("start_core:modular_rocket_module");

    private CompatGregtechCombustion() {}

    public static boolean isStarTRocketMachine(ResourceLocation icon) {
        return icon != null && START_ROCKET_MODULES.contains(icon);
    }

    public static boolean isCombustionFamily(CoreModelNode node) {
        return node != null && (isCombustionEngine(node) || isSingleblockCombustionGenerator(node.getMachineIcon())
                || COMBUSTION_CATEGORY_ID.equals(node.getRecipeCategoryId()));
    }

    public static boolean isSingleblockCombustionGenerator(ResourceLocation icon) {
        return icon != null && SINGLEBLOCK_COMBUSTION_GENERATORS.contains(icon);
    }

    public static boolean isCombustionMachine(ResourceLocation icon) {
        return isCombustionEngine(icon) || isSingleblockCombustionGenerator(icon);
    }

    public static boolean isCombustionEngine(ResourceLocation icon) {
        return icon != null && COMBUSTION_ENGINES.contains(icon);
    }

    public static boolean isCombustionEngine(CoreModelNode node) {
        if (node == null || isSingleblockCombustionGenerator(node.getMachineIcon())) return false;
        if (isCombustionEngine(node.getMachineIcon())) return true;
        if (node.isMultiblock() && isCombustionEngine(node.getMultiblockWorkstation())) return true;
        return isLargeCombustionEngine(node) || isExtremeCombustionEngine(node) || isStarTModule(node);
    }

    public static boolean isLargeCombustionEngine(CoreModelNode node) {
        return isGtEngine(node, LARGE_COMBUSTION_ENGINE, EV);
    }

    public static boolean isExtremeCombustionEngine(CoreModelNode node) {
        return isGtEngine(node, EXTREME_COMBUSTION_ENGINE, IV);
    }

    /** By icon, else by workstation, else a generic multiblock running combustion recipes at the engine's tier. */
    private static boolean isGtEngine(CoreModelNode node, ResourceLocation engine, Voltage tier) {
        if (node == null) return false;
        ResourceLocation icon = node.getMachineIcon();
        if (isSingleblockCombustionGenerator(icon)) return false;
        if (engine.equals(icon)) return true;
        if (isCombustionEngine(icon) || !node.isMultiblock() || isStarTModule(node) || isModularCombustionFrame(node)) return false;
        return engine.equals(node.getMultiblockWorkstation())
                || COMBUSTION_CATEGORY_ID.equals(node.getRecipeCategoryId()) && node.getTargetTier() == tier;
    }

    public static boolean isStarTCombustionModule(CoreModelNode node) {
        return isModuleOf(node, START_COMBUSTION_MODULES);
    }

    public static boolean isStarTRocketModule(CoreModelNode node) {
        return isModuleOf(node, START_ROCKET_MODULES);
    }

    public static boolean isStarTModule(CoreModelNode node) {
        return isModuleOf(node, START_MODULES);
    }

    private static boolean isModuleOf(CoreModelNode node, Set<ResourceLocation> modules) {
        if (node == null) return false;
        ResourceLocation icon = node.getMachineIcon();
        if (isSingleblockCombustionGenerator(icon)) return false;
        if (icon != null && modules.contains(icon)) return true;
        ResourceLocation workstation = node.getMultiblockWorkstation();
        return node.isMultiblock() && workstation != null && modules.contains(workstation);
    }

    public static boolean isModularCombustionFrame(CoreModelNode node) {
        if (node == null) return false;
        if (node.getMachineIcon() != null) return START_MCF.equals(node.getMachineIcon());
        return node.isMultiblock() && START_MCF.equals(node.getMultiblockWorkstation());
    }

    public static boolean isModularCombustionFrame(ResourceLocation icon) {
        return START_MCF.equals(icon);
    }

    public static Voltage getMinCombustionTier() {
        return LV;
    }

    public static Voltage getMaxCombustionTier() {
        return hasStarTCombustionModules() ? ZPM : IV;
    }

    private static boolean hasStarTCombustionModules() {
        return ForgeRegistries.ITEMS != null && ForgeRegistries.ITEMS.containsKey(START_T1_COMBUSTION);
    }

    public static boolean hasModularCombustionFrame() {
        return (ForgeRegistries.ITEMS != null && ForgeRegistries.ITEMS.containsKey(START_MCF))
                || (ForgeRegistries.BLOCKS != null && ForgeRegistries.BLOCKS.containsKey(START_MCF));
    }

    public static List<Voltage> getAvailableCombustionTiers() {
        List<Voltage> list = new ArrayList<>(List.of(LV, MV, HV, EV, IV));
        if (hasStarTCombustionModules()) list.addAll(List.of(LuV, ZPM));
        return list;
    }

    public static ResourceLocation getCombustionMachineForTier(Voltage tier) {
        if (tier == null) return null;
        return switch (tier) {
            case LV -> LV_COMBUSTION_GENERATOR;
            case MV -> MV_COMBUSTION_GENERATOR;
            case HV -> HV_COMBUSTION_GENERATOR;
            case EV -> LARGE_COMBUSTION_ENGINE;
            case IV -> EXTREME_COMBUSTION_ENGINE;
            case LuV -> hasStarTCombustionModules() ? START_T1_COMBUSTION : null;
            case ZPM -> hasStarTCombustionModules() ? START_T2_COMBUSTION : null;
            default -> null;
        };
    }

    public static Voltage getCombustionTierForMachine(ResourceLocation icon) {
        return icon == null ? null : MACHINE_TIERS.get(normalizeMachineIcon(icon));
    }

    public static ResourceLocation normalizeMachineIcon(ResourceLocation icon) {
        if (LEGACY_LV_COMBUSTION_GENERATOR.equals(icon)) return LV_COMBUSTION;
        if (LEGACY_MV_COMBUSTION_GENERATOR.equals(icon)) return MV_COMBUSTION;
        if (LEGACY_HV_COMBUSTION_GENERATOR.equals(icon)) return HV_COMBUSTION;
        return icon;
    }

    public static boolean syncCombustionMachine(CoreModelNode node, Voltage targetTier) {
        if (node == null || targetTier == null) return false;
        ResourceLocation targetMachine = getCombustionMachineForTier(targetTier);
        if (targetMachine == null) return false;

        ResourceLocation oldIcon = node.getMachineIcon();
        node.setTargetTier(targetTier);
        node.setMachineIcon(targetMachine);
        node.setMultiblock(targetTier.ordinal() >= EV.ordinal());
        node.setGenerator(true);

        String resolvedName = CoreCatalogParts.Names.resolve(targetMachine, null);
        if (resolvedName != null && !resolvedName.isBlank()) node.setName(resolvedName);

        var adapter = CoreMods.getAdapterForNode(node);
        if (adapter != null) adapter.onMachineIconChanged(node, oldIcon, targetMachine);
        syncCombustionInputs(node);
        return true;
    }

    public static double getCombustionPowerMultiplier(CoreModelNode node) {
        if (node == null) return 1.0;
        if (isLargeCombustionEngine(node)) return isOxygenBoosted(node) ? 1.5 : 1.0;
        if (isExtremeCombustionEngine(node)) return isLiquidOxygenBoosted(node) ? 2.0 : 1.0;
        if (isStarTCombustionModule(node) || isStarTRocketModule(node)) {
            ModuleType type = ModuleType.fromMachineId(node.getMachineIcon());
            if (type == null) return 1.0;
            return isStarTModuleBoosted(node) ? type.getBoostAmps() : type.getBaseAmps();
        }
        return isModularCombustionFrame(node) ? getFrameCoolantMultiplier(node) : 1.0;
    }

    public static int getCombustionParallelMultiplier(CoreModelNode node) {
        if (node == null) return 1;
        if (isLargeCombustionEngine(node) && isOxygenBoosted(node)) return 2;
        if (isExtremeCombustionEngine(node) && isLiquidOxygenBoosted(node)) return 2;
        return (isStarTCombustionModule(node) || isStarTRocketModule(node)) && isStarTModuleBoosted(node) ? 2 : 1;
    }

    public static long getBaseCombustionVoltage(CoreModelNode node) {
        ResourceLocation id = node == null ? null : node.getMachineIcon();
        if (!isCombustionEngine(id) || START_MCF.equals(id)) return 0L;
        return MACHINE_TIERS.get(id).getVoltage();
    }

    private static boolean isStarTModuleBoosted(CoreModelNode node) {
        String oxidizer = node.getProperties().get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE);
        return oxidizer != null && !oxidizer.isEmpty() && !"none".equalsIgnoreCase(oxidizer);
    }

    public static String getMCFCoolantType(CoreModelNode node) {
        if (node == null) return "none";
        String mcf = node.getProperties().get(CompatGregtech.Properties.MCF_COOLANT_TYPE);
        if (mcf != null && !mcf.isEmpty() && !"none".equalsIgnoreCase(mcf)) return mcf;
        String comb = node.getProperties().get(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE);
        return (comb != null && !comb.isEmpty()) ? comb : "none";
    }

    public static void setMCFCoolantType(CoreModelNode node, String coolantType) {
        if (node == null) return;
        setCoolant(node, (coolantType != null && !coolantType.isBlank()) ? coolantType : "none");
        syncCombustionInputs(node);
    }

    private static void setCoolant(CoreModelNode node, String coolant) {
        node.getProperties().set(CompatGregtech.Properties.MCF_COOLANT_TYPE, coolant);
        node.getProperties().set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, coolant);
    }

    public static double getFrameCoolantMultiplier(CoreModelNode node) {
        String coolant = getMCFCoolantType(node);
        if ("deionized_water".equalsIgnoreCase(coolant)) return 1.4;
        if ("distilled_water".equalsIgnoreCase(coolant)) return 1.2;
        return isModularCombustionFrame(node) ? 0.9 : 1.0;
    }

    public static CompatGregtechMcf.SlotConfig getMCFConfiguration(CoreModelNode node) {
        return CompatGregtechMcf.SlotConfig.readFromNode(node);
    }

    public static double computeMCFTotalPower(CoreModelNode node) {
        if (node == null) return 0.0;
        double rawTotal = 0.0;
        for (CompatGregtechMcf.Slot slot : getMCFConfiguration(node).getActiveSlots()) {
            ModuleType type = slot.getModuleType();
            rawTotal += (double) type.getTier().getVoltage() * (slot.isOxidizerBoosted() ? type.getBoostAmps() : type.getBaseAmps());
        }
        return rawTotal * getFrameCoolantMultiplier(node);
    }

    public record LaserHatchRecommendation(Voltage tier, double amps, String label) {}

    public static LaserHatchRecommendation getLaserHatchRecommendation(double totalPowerEUt) {
        if (totalPowerEUt <= 0.0) return new LaserHatchRecommendation(IV, 0.0, "IV Laser Hatch, 0.0A");
        Voltage chosenTier = IV;
        for (int i = MAX.ordinal(); i > IV.ordinal(); i--) {
            if (totalPowerEUt >= Voltage.values()[i].getVoltage()) {
                chosenTier = Voltage.values()[i];
                break;
            }
        }
        double amps = totalPowerEUt / (double) chosenTier.getVoltage();
        return new LaserHatchRecommendation(chosenTier, amps, String.format(Locale.ROOT, "%s Laser Hatch, %.1fA", chosenTier.name(), amps));
    }

    public static double getCentralCoolantDemandMbPerSec(CoreModelNode node) {
        if (!isModularCombustionFrame(node) || "none".equalsIgnoreCase(getMCFCoolantType(node))) return 0.0;
        int activeModules = getMCFConfiguration(node).getActiveSlotCount();
        return activeModules <= 0 ? 0.0 : activeModules * (500000.0 / 3600.0);
    }

    public static Map<CompatGregtechMcf.Fuel, Double> getMCFFuelDemandMbPerSec(CoreModelNode node) {
        Map<CompatGregtechMcf.Fuel, Double> fuelDemandMbPerSec = new LinkedHashMap<>();
        if (!isModularCombustionFrame(node)) return fuelDemandMbPerSec;
        for (CompatGregtechMcf.Slot slot : getMCFConfiguration(node).getActiveSlots()) {
            double demandPerTick = ((double) slot.getModuleType().getTier().getVoltage() * (slot.isOxidizerBoosted() ? 2 : 1)) / slot.getFuel().getEnergyPerMb();
            fuelDemandMbPerSec.merge(slot.getFuel(), demandPerTick * 20.0, Double::sum);
        }
        return fuelDemandMbPerSec;
    }

    public static boolean isOxygenBoosted(CoreModelNode node) {
        return node != null && Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.OXYGEN_BOOST));
    }

    public static boolean isLiquidOxygenBoosted(CoreModelNode node) {
        return node != null && Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST));
    }

    public static boolean isOxidizerBoosted(CoreModelNode node) {
        return node != null && isStarTModuleBoosted(node);
    }

    public static boolean isCoolantBoosted(CoreModelNode node) {
        return !"none".equalsIgnoreCase(getMCFCoolantType(node));
    }

    public static String getOxidizerDisplayName(String oxidizer) {
        if (oxidizer == null || "none".equalsIgnoreCase(oxidizer)) return "None";
        return switch (oxidizer.toLowerCase(Locale.ROOT)) {
            case "white_fuming_nitric_acid" -> "WFNA";
            case "red_fuming_nitric_acid" -> "RFNA";
            case "dioxygen_difluoride" -> "O₂F₂";
            case "ferrocenium_superoxide" -> "FcSO₂";
            default -> oxidizer;
        };
    }

    public static String getCoolantDisplayName(String coolant) {
        if (coolant == null || "none".equalsIgnoreCase(coolant)) return "None";
        return switch (coolant.toLowerCase(Locale.ROOT)) {
            case "distilled_water" -> "Distilled (+20%)";
            case "deionized_water" -> "Deionized (+40%)";
            default -> coolant;
        };
    }

    public static double getCombustionAuxiliaryRate(CoreModelNode node, ResourceLocation fluidId) {
        if (node == null || fluidId == null || !COMBUSTION_AUXILIARY_FLUIDS.contains(fluidId) || !isCombustionEngine(node)) return 0.0;
        if (isLargeCombustionEngine(node)) return (OXYGEN.equals(fluidId) && isOxygenBoosted(node)) ? 20.0 : 0.0;
        if (isExtremeCombustionEngine(node)) return (LIQUID_OXYGEN.equals(fluidId) && isLiquidOxygenBoosted(node)) ? 80.0 : 0.0;
        if (isStarTCombustionModule(node) || isStarTRocketModule(node)) {
            return moduleAuxiliaryRate(ModuleType.fromMachineId(node.getMachineIcon()), isStarTModuleBoosted(node), fluidId);
        }
        if (!isModularCombustionFrame(node)) return 0.0;
        if (DISTILLED_WATER.equals(fluidId) || DEIONIZED_WATER.equals(fluidId)) {
            String coolant = getMCFCoolantType(node);
            boolean match = "distilled_water".equalsIgnoreCase(coolant) && DISTILLED_WATER.equals(fluidId)
                    || "deionized_water".equalsIgnoreCase(coolant) && DEIONIZED_WATER.equals(fluidId);
            return match ? getCentralCoolantDemandMbPerSec(node) : 0.0;
        }
        double rate = 0.0;
        for (CompatGregtechMcf.Slot slot : getMCFConfiguration(node).getActiveSlots()) {
            rate += moduleAuxiliaryRate(slot.getModuleType(), slot.isOxidizerBoosted(), fluidId);
        }
        return rate;
    }

    /** Lubricant always, oxidizer only when boosted. */
    private static double moduleAuxiliaryRate(ModuleType type, boolean boosted, ResourceLocation fluidId) {
        if (type == null) return 0.0;
        if (type.getLubricantFluid().equals(fluidId)) return type.getLubricantMbPerPeriod() / 3.6;
        return boosted && type.getOxidizerFluid().equals(fluidId) ? type.getOxidizerMbPerPeriod() / 3.6 : 0.0;
    }

    public static String getExpectedOxidizerAddonId(CoreModelNode node) {
        ModuleType type = moduleOfIcon(node);
        return type == null ? null : type.getOxidizerAddonId();
    }

    public static String getExpectedOxidizerPropertyType(CoreModelNode node) {
        ModuleType type = moduleOfIcon(node);
        return type == null ? null : type.getOxidizerFluid().getPath();
    }

    private static ModuleType moduleOfIcon(CoreModelNode node) {
        return node == null ? null : ModuleType.fromMachineId(node.getMachineIcon());
    }

    public static void syncCombustionInputs(CoreModelNode node) {
        if (isCombustionFamily(node)) node.syncProjectedPorts();
    }

    public static void removeCombustionAuxiliaryInputs(CoreModelNode node) {
        if (node == null) return;
        node.restoreBaseRecipe();
        node.syncProjectedPorts();
    }

    public static void ensureCombustionInputs(CoreModelNode node) {
        if (isCombustionEngine(node) && areCombustionInputsOutOfSync(node)) syncCombustionInputs(node);
    }

    private static boolean areCombustionInputsOutOfSync(CoreModelNode node) {
        if (isLargeCombustionEngine(node)) return isOxygenBoosted(node) != hasAuxiliaryFluid(node, OXYGEN);
        if (isExtremeCombustionEngine(node)) return isLiquidOxygenBoosted(node) != hasAuxiliaryFluid(node, LIQUID_OXYGEN);
        boolean hasCoolant = hasAuxiliaryFluid(node, DISTILLED_WATER) || hasAuxiliaryFluid(node, DEIONIZED_WATER);
        if (isStarTCombustionModule(node) || isStarTRocketModule(node)) {
            ModuleType type = moduleOfIcon(node);
            if (type != null && !hasAuxiliaryFluid(node, type.getLubricantFluid())) return true;
            boolean hasOx = type != null && hasAuxiliaryFluid(node, type.getOxidizerFluid());
            return isStarTModuleBoosted(node) != hasOx || hasCoolant;
        }
        if (isModularCombustionFrame(node)) {
            Set<ResourceLocation> expected = new HashSet<>();
            for (CompatGregtechMcf.Fuel fuel : getMCFFuelDemandMbPerSec(node).keySet()) expected.add(fuel.getFluidId());
            if (getCentralCoolantDemandMbPerSec(node) > 0.0) {
                String coolant = getMCFCoolantType(node);
                if ("distilled_water".equalsIgnoreCase(coolant)) expected.add(DISTILLED_WATER);
                else if ("deionized_water".equalsIgnoreCase(coolant)) expected.add(DEIONIZED_WATER);
            }
            for (CompatGregtechMcf.Slot slot : getMCFConfiguration(node).getActiveSlots()) {
                expected.add(slot.getModuleType().getLubricantFluid());
                if (slot.isOxidizerBoosted()) expected.add(slot.getModuleType().getOxidizerFluid());
            }
            Set<ResourceLocation> actual = new HashSet<>();
            for (CoreModelRecipe.Stack in : node.getInputs()) {
                if (in.isFluid() && in.getId() != null) actual.add(in.getId());
            }
            return !expected.equals(actual);
        }
        return isCoolantBoosted(node) != hasCoolant;
    }

    private static boolean hasAuxiliaryFluid(CoreModelNode node, ResourceLocation fluidId) {
        for (CoreModelRecipe.Stack in : node.getInputs()) {
            if (in.isFluid() && fluidId.equals(in.getId())) return true;
        }
        return false;
    }

    /** Combustion engine addons: oxygen boosts, frame coolants and the Star Technology module oxidizers. */
    public static final class Addon {

        private Addon() {}

        public static boolean isCombustionBoostAddon(CoreCatalogAddon addon) {
            if (addon == null || addon.getId() == null) return false;
            String id = addon.getId();
            return "gtceu:oxygen_boost".equals(id) || "gtceu:liquid_oxygen_boost".equals(id) || isCoolantAddon(addon) || isOxidizerAddon(addon);
        }

        public static boolean isCoolantAddon(CoreCatalogAddon addon) {
            if (addon == null || addon.getId() == null) return false;
            return "start_core:distilled_water_coolant".equals(addon.getId()) || "start_core:deionized_water_coolant".equals(addon.getId());
        }

        public static boolean isOxidizerAddon(CoreCatalogAddon addon) {
            return addon != null && addon.getId() != null && addon.getId().matches("start_core:t[1-4]_oxidizer_boost");
        }

        public static boolean isCombustionBoostCompatible(CoreModelNode node, CoreCatalogAddon addon) {
            String id = addon.getId();
            if (isLargeCombustionEngine(node)) return "gtceu:oxygen_boost".equals(id);
            if (isExtremeCombustionEngine(node)) return "gtceu:liquid_oxygen_boost".equals(id);
            if (isModularCombustionFrame(node)) return isCoolantAddon(addon);
            ModuleType type = ModuleType.fromMachineId(node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation());
            return type != null && type.getOxidizerAddonId().equals(id);
        }

        public static void applyCombustionBoostInstallation(CoreModelNode node, CoreCatalogAddon addon) {
            String id = addon.getId();
            if ("gtceu:oxygen_boost".equals(id) || "gtceu:liquid_oxygen_boost".equals(id)) {
                node.getAddons().removeIf(a -> id.equals(a.getId()));
                node.getProperties().set("gtceu:oxygen_boost".equals(id) ? CompatGregtech.Properties.OXYGEN_BOOST : CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, true);
            } else if (isCoolantAddon(addon)) {
                node.getAddons().removeIf(Addon::isCoolantAddon);
                setCoolant(node, id.substring("start_core:".length(), id.length() - "_coolant".length()));
            } else if (isOxidizerAddon(addon)) {
                node.getAddons().removeIf(Addon::isOxidizerAddon);
                ModuleType type = ModuleType.values()[id.charAt("start_core:t".length()) - '1'];
                node.getProperties().set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, type.getOxidizerFluid().getPath());
            }
            syncCombustionInputs(node);
        }

        public static void applyCombustionBoostRemoval(CoreModelNode node, CoreCatalogAddon addon) {
            String id = addon.getId();
            if ("gtceu:oxygen_boost".equals(id)) {
                node.getProperties().set(CompatGregtech.Properties.OXYGEN_BOOST, false);
            } else if ("gtceu:liquid_oxygen_boost".equals(id)) {
                node.getProperties().set(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, false);
            } else if (isCoolantAddon(addon)) {
                setCoolant(node, "none");
            } else if (isOxidizerAddon(addon)) {
                node.getProperties().set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none");
            }
            syncCombustionInputs(node);
        }
    }
}
