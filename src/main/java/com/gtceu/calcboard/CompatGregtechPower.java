package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreModelTypes.Energy;
import com.gtceu.calcboard.CoreModelTypes.Overclock.OverclockResult;
import com.gtceu.calcboard.CoreModelTypes.Voltage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * GTCEu overclocking formulas, power calculation (EU/t), parallel computation, and energy tooltips.
 */
public final class CompatGregtechPower {

    private CompatGregtechPower() {}

    public static boolean isBoilerRecipe(CoreModelNode node) {
        return Boilers.isBoilerRecipe(node);
    }

    public static boolean isLiquidBoilerRecipe(CoreModelNode node) {
        return Boilers.isLiquidBoilerRecipe(node);
    }

    public static double getBoilerSpeedMultiplier(CoreModelNode node) {
        return Boilers.getBoilerSpeedMultiplier(node);
    }

    public static boolean isLargeBoilerRecipe(CoreModelNode node) {
        return Boilers.isLargeBoilerRecipe(node);
    }

    public static Energy getEnergyType(CoreModelNode node) {
        if (node == null) return Energy.ELECTRIC_EU;
        if (isBoilerRecipe(node)) return Energy.HEAT_OR_SELF;
        return node.getBaseEUt() <= 0.0 && !node.isGenerator() ? Energy.NONE : Energy.ELECTRIC_EU;
    }

    private static boolean isSteam(CoreModelNode node) {
        return node.getSteamMode() != null && node.getSteamMode().isSteam();
    }

    private static double threadingPowerMultiplier(CoreModelNode node) {
        return node.hasThreading() ? CompatStarTech.Threading.getThreadingConfig(node).getFinalPowerMultiplier() : 1.0;
    }

    /** How many recipes of {@code perRecipe} EU/t fit into {@code capacity}, at least 1. */
    private static int fit(double capacity, double perRecipe) {
        return (int) Math.max(1, Math.floor(capacity / perRecipe));
    }

    public static double computeSingleMachinePower(CoreModelNode node) {
        if (!node.isOperational()) return 0.0;
        if (node.isModule()) return node.getBaseEUt();
        if (!node.isGenerator()) {
            return computeOverclock(node, node.getTargetTier(), false).eut() * computePowerEffectiveParallel(node);
        }
        boolean largeTurbine = CompatGregtechTurbines.isLargeTurbine(node);
        if (!largeTurbine && CompatGregtechCombustion.isCombustionEngine(node)) return computeCombustionPower(node);
        double gen = computeOverclock(node, node.getTargetTier(), true).eut() * computeEffectiveParallel(node);
        if (largeTurbine) {
            double boost = node.getAddons().stream()
                    .filter(a -> a.getCategory() != CoreCatalogAddon.Category.MULTIBLOCK_TRAIT)
                    .mapToDouble(CoreCatalogAddon::getEutMultiplier)
                    .reduce(1.0, (a, b) -> a * b) * CompatGregtechTurbines.getTurbineBoostMultiplier(node);
            return (CompatGregtechTurbines.hasRotorAddon(node) ? Math.min(gen, CompatGregtechTurbines.getGeneratorMaxEUt(node)) : gen) * boost;
        }
        if (isGTGenerator(node) && !node.isMultiblock()) {
            return Math.min(gen, (double) node.getTargetTier().getVoltage() * node.getParallel());
        }
        return gen;
    }

    public static double computeCombustionPower(CoreModelNode node) {
        if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
            return CompatGregtechCombustion.computeMCFTotalPower(node);
        }
        double recipeEUt = Math.abs(node.getBaseEUt());
        if (recipeEUt <= 0.0) return 0.0;
        int baseParallels = getEffectiveCombustionParallel(node);
        double mult = CompatGregtechCombustion.getCombustionPowerMultiplier(node);
        if (CompatGregtechCombustion.isLargeCombustionEngine(node) || CompatGregtechCombustion.isExtremeCombustionEngine(node)) {
            return recipeEUt * baseParallels * CompatGregtechCombustion.getCombustionParallelMultiplier(node) * mult;
        }
        return recipeEUt * baseParallels * mult;
    }

    public static OverclockResult computeOverclock(CoreModelNode node, Voltage targetTier, boolean isGenerator) {
        if (node.isModule()) {
            return new OverclockResult(Math.max(1.0, node.getBaseDurationTicks()), node.getBaseEUt(), 1.0, 0);
        }
        if (node.getEnergyType() == Energy.NONE) {
            return new OverclockResult(Math.max(1.0, (int) (node.getBaseDurationTicks() * node.getCombinedDurationMultiplier())), 0.0, 1.0, 0);
        }
        if (isSteam(node)) {
            double durationTicks = Math.max(1.0, (int) (node.getBaseDurationTicks() * node.getSteamMode().getDurationMultiplier() * node.getCombinedDurationMultiplier()));
            return new OverclockResult(durationTicks, 0.0, 1.0, 0);
        }
        if (node.getEnergyType() == Energy.HEAT_OR_SELF) {
            return new OverclockResult(Math.max(1.0, node.getBaseDurationTicks() / getBoilerSpeedMultiplier(node)), 0.0, 1.0, 0);
        }

        OverclockResult baseRes = isGenerator
                ? new OverclockResult(node.getBaseDurationTicks(), node.getBaseEUt(), 1.0, 0)
                : calculateElectricOverclock(node);
        boolean turbine = isGenerator && CompatGregtechTurbines.isLargeTurbine(node);

        double duration;
        if (turbine) {
            duration = calculateLargeTurbineDuration(node, baseRes);
        } else {
            duration = calculatePreBatchDuration(node, baseRes);
            if (hasBatchModeAddon(node)) duration *= computeBatchMultiplierFromDuration(duration);
            duration = Math.max(1.0, duration);
        }

        double eut = turbine ? baseRes.eut() : Math.max(1.0, baseRes.eut() * node.getCombinedEutMultiplier());
        if (node.hasThreading()) eut = Math.max(1.0, eut * threadingPowerMultiplier(node));

        return new OverclockResult(duration, eut, baseRes.batchesPerTick(), baseRes.overclocks());
    }

    private static OverclockResult calculateElectricOverclock(CoreModelNode node) {
        Voltage reqTier = node.getRecipeTier();
        if (reqTier == null && node.getBaseEUt() > 0) {
            reqTier = Voltage.getTierForVoltage((long) Math.ceil(node.getBaseEUt()));
        }
        Voltage targetTier = node.getTargetTier();
        if (!node.isGenerator() && node.getEnergyType() == Energy.ELECTRIC_EU && reqTier != null && targetTier != null
                && targetTier.ordinal() < reqTier.ordinal()) {
            return new OverclockResult(node.getBaseDurationTicks(), 0.0, 1.0, 0);
        }

        int maxTierDelta = resolveMaxTierDelta(node);
        int effectivePar = computePowerEffectiveParallel(node);
        double combinedEutMult = node.getCombinedEutMultiplier();
        double threadingPowerMult = threadingPowerMultiplier(node);
        long maxVoltage = CompatGregtechAddons.Compatibility.getOverclockVoltage(node);

        double currentEUt = node.getBaseEUt();
        int performedOcs = 0;
        double energyFactor = node.isFusion() ? 2.0 : node.getOverclockMode().getEnergyFactor();
        double speedFactor = node.isFusion() ? 2.0 : node.getOverclockMode().getSpeedFactor();

        // Only multiblocks can go below 1 tick per recipe: further overclocks then run recipes in parallel instead.
        boolean allowSubtick = node.isMultiblock();
        double subtickParallel = 1.0;
        boolean isSubticking = false;
        int maxParallels = getHatchAndHardwareParallelLimit(node);
        double runningDuration = resolvePreOverclockBaseDuration(node);

        int ebfPerfectOCs = node.getProperties().get(CompatGregtech.Properties.EBF_PERFECT_OC_COUNT);

        for (int i = 0; i < maxTierDelta; i++) {
            double nextEUt = currentEUt * energyFactor;
            if (nextEUt > maxVoltage) break;
            if (nextEUt * effectivePar * subtickParallel * combinedEutMult * threadingPowerMult > maxVoltage) break;

            boolean stepPerfect = i < ebfPerfectOCs || node.getOverclockMode() == CoreModelTypes.Overclock.PERFECT;
            double stepSpeedFactor = stepPerfect ? 4.0 : speedFactor;
            double nextDuration = Math.floor(runningDuration / stepSpeedFactor);

            if (!allowSubtick) {
                if (nextDuration < 1.0) break;
                runningDuration = nextDuration;
            } else if (isSubticking || nextDuration < 1.0) {
                double nextParallel = subtickParallel * stepSpeedFactor;
                if (nextParallel > maxParallels) break;
                subtickParallel = nextParallel;
                isSubticking = true;
            } else {
                runningDuration = nextDuration;
            }

            currentEUt = nextEUt;
            performedOcs++;
        }

        return new OverclockResult(Math.max(1.0, runningDuration), currentEUt, subtickParallel, performedOcs);
    }

    private static int resolveMaxTierDelta(CoreModelNode node) {
        if (node.isFusion()) {
            return node.getTierDelta() + CompatGregtechHardware.Fusion.getReflectorOverclockDelta(node);
        }
        int maxTierDelta = node.getTierDelta();
        long maxVoltage = CompatGregtechAddons.Compatibility.getOverclockVoltage(node);
        if (maxVoltage >= Long.MAX_VALUE || node.getRecipeTier() == null) return maxTierDelta;
        int capacityDelta = Voltage.getMaxTierProvided(maxVoltage).ordinal() - node.getRecipeTier().ordinal();
        if (node.getRecipeTier() == Voltage.ULV) capacityDelta--;
        return Math.max(maxTierDelta, Math.max(0, capacityDelta));
    }

    /** Addons applied one after another after overclocking, each rounding the duration down. */
    private static boolean isSequentialPostOcAddon(CoreCatalogAddon addon) {
        String id = addon.getId();
        return id != null && ("gtceu:throughput_boosting".equals(id) || id.startsWith("gtceu:bulk_processing")
                || "gtceu:batch_processing".equals(id) || "gtceu:batch_mode".equals(id));
    }

    private static boolean hasAddon(CoreModelNode node, Predicate<String> id) {
        return node.getAddons().stream().anyMatch(a -> a != null && a.getId() != null && id.test(a.getId()));
    }

    private static boolean hasBatchModeAddon(CoreModelNode node) {
        return node != null && hasAddon(node, id -> "gtceu:batch_processing".equals(id) || "gtceu:batch_mode".equals(id));
    }

    private static double durationProduct(CoreModelNode node, Predicate<CoreCatalogAddon> filter) {
        return node.getAddons().stream().filter(a -> a != null && filter.test(a))
                .mapToDouble(CoreCatalogAddon::getDurationMultiplier).reduce(1.0, (a, b) -> a * b);
    }

    private static double resolvePreOverclockBaseDuration(CoreModelNode node) {
        double maintDurationMult = durationProduct(node, a -> a.getCategory() == CoreCatalogAddon.Category.MAINTENANCE);
        double maintDuration = maintDurationMult != 1.0
                ? Math.max(1.0, Math.round(node.getBaseDurationTicks() * maintDurationMult))
                : node.getBaseDurationTicks();
        double coilDurationMult = durationProduct(node, a -> a.getCategory() == CoreCatalogAddon.Category.COIL);
        return Math.max(1.0, Math.floor(maintDuration * coilDurationMult + 1e-9));
    }

    private static int computeBatchMultiplierFromDuration(double dur) {
        return dur <= 0.0 || dur >= 100.0 ? 1 : Math.max(1, (int) Math.floor(100.0 / dur));
    }

    private static double calculatePreBatchDuration(CoreModelNode node, OverclockResult baseRes) {
        double nonSeqMult = durationProduct(node, a -> a.getCategory() != CoreCatalogAddon.Category.COIL
                && a.getCategory() != CoreCatalogAddon.Category.MAINTENANCE && !isSequentialPostOcAddon(a));
        double dur = Math.max(1.0, Math.floor(baseRes.durationTicks() * nonSeqMult + 1e-9));
        if (hasAddon(node, "gtceu:throughput_boosting"::equals)) {
            dur = Math.max(1.0, Math.floor(dur * 1.6 + 1e-9));
        }
        double bulkMult = node.getAddons().stream()
                .filter(a -> a.getId() != null && a.getId().startsWith("gtceu:bulk_processing"))
                .findFirst().map(CoreCatalogAddon::getDurationMultiplier).orElse(0.0);
        if (bulkMult > 0.0) {
            dur = Math.max(1.0, Math.floor(dur * bulkMult + 1e-9));
        }
        if (node.hasThreading()) {
            dur = Math.max(1.0, dur * CompatStarTech.Threading.getThreadingConfig(node).getFinalDurationMultiplier());
        }
        return dur;
    }

    public static int computeBatchMultiplier(CoreModelNode node) {
        if (!hasBatchModeAddon(node)) return 1;
        return computeBatchMultiplierFromDuration(calculatePreBatchDuration(node, calculateElectricOverclock(node)));
    }

    private static double calculateLargeTurbineDuration(CoreModelNode node, OverclockResult baseRes) {
        int holderBonus = CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node);
        double rMult = node.getAddons().stream().filter(a -> a.getCategory() == CoreCatalogAddon.Category.ROTOR)
                .findFirst().map(CoreCatalogAddon::getDurationMultiplier)
                .orElse((node.getRotorEfficiency() > 0 ? node.getRotorEfficiency() : 100) / 100.0);
        double rotorEffMult = Math.max(1.0, rMult * (1.0 + (holderBonus / 100.0)));
        double otherMult = durationProduct(node, a -> a.getCategory() != CoreCatalogAddon.Category.ROTOR);
        return Math.max(1.0, baseRes.durationTicks() * rotorEffMult * otherMult);
    }

    /** Parallel multipliers that do not add power draw (e.g. Throughput Boosting, the Hell Forge's infernal parallel). */
    private static int powerConstantMultiplier(CoreModelNode node) {
        int mult = CoreModelNodeLogic.Addons.getPowerConstantParallelMultiplier(node.getAddons());
        if (CompatStarTech.HellForge.isHellForge(node)) mult *= CompatStarTech.HellForge.computeInfernalParallel(node);
        return mult;
    }

    public static int computeEffectiveParallel(CoreModelNode node) {
        if (!node.isGenerator()) {
            int par = Math.max(1, computePowerConsumingParallel(node) * powerConstantMultiplier(node));
            return hasBatchModeAddon(node) ? par * computeBatchMultiplier(node) : par;
        }
        if (CompatGregtechTurbines.isLargeTurbine(node)) {
            return CompatGregtechTurbines.getEffectiveTurbineParallel(node) * node.getCombinedParallelMultiplier();
        }
        if (CompatGregtechCombustion.isCombustionEngine(node)) {
            return getEffectiveCombustionParallel(node)
                    * Math.max(CompatGregtechCombustion.getCombustionParallelMultiplier(node), node.getCombinedParallelMultiplier());
        }
        if (isGTGenerator(node) && !node.isMultiblock()) {
            return getEffectiveSingleblockParallel(node) * node.getCombinedParallelMultiplier();
        }
        return computeGeneratorMultiblockParallel(node);
    }

    /** The parallel count that draws power, capped by the energy hatches; power-constant traits are left out. */
    private static int computePowerConsumingParallel(CoreModelNode node) {
        int par;
        int base = node.isMultiblock() ? getDefaultParallel(node) : 1;
        int effectiveBase = Math.max(base, node.getParallel() > 1 ? node.getParallel() : 1);
        if (isCoilParallelNode(node)) {
            int coilPar = 0;
            int nonCoilPowerConsumingMult = 1;
            for (CoreCatalogAddon a : node.getAddons()) {
                coilPar = Math.max(coilPar, extractCoilSmelterParallel(a));
                if (a.getCategory() != CoreCatalogAddon.Category.COIL && !a.isPowerConstant()) {
                    nonCoilPowerConsumingMult *= a.getParallelMultiplier();
                }
            }
            par = Math.max(1, (coilPar > 0 ? coilPar : effectiveBase) * nonCoilPowerConsumingMult);
        } else {
            int powerConsumingMult = CoreModelNodeLogic.Addons.getPowerConsumingParallelMultiplier(node.getAddons());
            par = calculateEnergyParallelCap(node, Math.max(1, effectiveBase * powerConsumingMult));
        }
        if (node.hasThreading()) {
            par *= CompatStarTech.Threading.getThreadingConfig(node).getEffectiveParallels();
        }
        return par;
    }

    private static int extractCoilSmelterParallel(CoreCatalogAddon addon) {
        if (addon instanceof CompatGregtechAddons.Coil coil) return coil.getSmelterParallel();
        if (addon.getCategory() != CoreCatalogAddon.Category.COIL) return 0;
        if (addon.getSmelterParallel() > 0) return addon.getSmelterParallel();
        var stats = CompatGregtechHardware.Coils.getCoilStats(addon.getId());
        return stats != null && stats.smelterParallel() > 0 ? stats.smelterParallel() : 0;
    }

    private static int calculateEnergyParallelCap(CoreModelNode node, int defaultCap) {
        if (isCoilParallelNode(node) || node.getEnergyType() != Energy.ELECTRIC_EU || isSteam(node)) return defaultCap;
        if (node.isMultiblock() && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node)
                && !CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node)) {
            return defaultCap;
        }
        double singleRecipeEUt = node.getBaseEUt() * threadingPowerMultiplier(node);
        if (singleRecipeEUt <= 0.0) return defaultCap;
        long maxVoltage = CompatGregtechAddons.Compatibility.getOverclockVoltage(node);
        if (maxVoltage <= 0 || maxVoltage == Long.MAX_VALUE) return defaultCap;
        return Math.min(defaultCap, fit(maxVoltage, singleRecipeEUt));
    }

    /** The parallel count used for power and overclocking: without power-constant multipliers and batching. */
    public static int computePowerEffectiveParallel(CoreModelNode node) {
        if (node == null) return 1;
        return node.isGenerator() ? computeEffectiveParallel(node) : computePowerConsumingParallel(node);
    }

    private static boolean isCoilParallelNode(CoreModelNode node) {
        return (node.getMachineIcon() != null && CoreCatalogMultiblocks.isCoilParallelMultiblock(node.getMachineIcon()))
                || (node.getMultiblockWorkstation() != null && CoreCatalogMultiblocks.isCoilParallelMultiblock(node.getMultiblockWorkstation()));
    }

    public static int getDefaultParallel(CoreModelNode node) {
        if (node == null) return 1;
        if (node.isMultiblock() && isCoilParallelNode(node)) {
            for (CoreCatalogAddon addon : node.getAddons()) {
                int coilPar = extractCoilSmelterParallel(addon);
                if (coilPar > 0) return coilPar;
            }
        }
        return CoreCatalogMultiblocks.getDefaultParallel(node);
    }

    public static void autoTuneParallel(CoreModelNode node) {
        if (node.isGenerator() && CompatGregtechTurbines.isLargeTurbine(node)) {
            CompatGregtechTurbines.autoCalculateTurbineParallel(node);
        } else if (node.getParallel() <= 1) {
            int defPar = getDefaultParallel(node);
            if (defPar > 1) node.setParallel(defPar);
        }
    }

    private static boolean isGtNamespace(ResourceLocation id) {
        return id != null && (id.getNamespace().equals("gtceu") || id.getNamespace().equals("start"));
    }

    private static boolean isGTGenerator(CoreModelNode node) {
        return node.isGenerator() && node.getEnergyType() == Energy.ELECTRIC_EU
                && (isGtNamespace(node.getRecipeCategoryId())
                || node.getAvailableWorkstations().stream().anyMatch(CompatGregtechPower::isGtNamespace)
                || isGtNamespace(node.getMachineIcon()));
    }

    public static int getEffectiveCombustionParallel(CoreModelNode node) {
        double recipeEUt = Math.abs(node.getBaseEUt());
        if (recipeEUt <= 0.0) return 1;
        long baseVoltage = CompatGregtechCombustion.getBaseCombustionVoltage(node);
        if (baseVoltage <= 0L && node.getTargetTier() != null) baseVoltage = node.getTargetTier().getVoltage();
        return fit(baseVoltage, recipeEUt);
    }

    private static int computeGeneratorMultiblockParallel(CoreModelNode node) {
        int rawPar = Math.max(1, node.getParallel() * node.getCombinedParallelMultiplier());
        if (!CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node)) return rawPar;
        double singleRecipeEUt = Math.abs(node.getBaseEUt()) * node.getCombinedEutMultiplier();
        if (singleRecipeEUt <= 0.0) return rawPar;
        long dynamoCap = CompatGregtechHatches.EnergyCalculator.getMaxEUtCapacity(node);
        if (dynamoCap <= 0 || dynamoCap >= Long.MAX_VALUE) return rawPar;
        return Math.min(rawPar, fit(dynamoCap, singleRecipeEUt));
    }

    private static int getEffectiveSingleblockParallel(CoreModelNode node) {
        double recipeEUt = Math.abs(node.getBaseEUt());
        if (isGTGenerator(node) && !node.isMultiblock() && !CompatGregtechTurbines.isLargeTurbine(node) && node.getParallel() <= 1
                && recipeEUt > 0 && node.getTargetTier() != null && recipeEUt < node.getTargetTier().getVoltage()) {
            return fit(node.getTargetTier().getVoltage(), recipeEUt);
        }
        return Math.max(1, node.getParallel());
    }

    public static int getMaxParallelCapacity(CoreModelNode node) {
        if (node == null || CompatGregtechCombustion.isCombustionEngine(node)) return 1;
        if (node.isGenerator() || CompatGregtechTurbines.isTurbine(node)) {
            if (node.isMultiblock() && !CompatGregtechTurbines.isTurbine(node)
                    && CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node)) {
                double singleRecipeEUt = Math.abs(node.getBaseEUt()) * node.getCombinedEutMultiplier();
                long dynamoCap = CompatGregtechHatches.EnergyCalculator.getMaxEUtCapacity(node);
                int dynamoLimit = singleRecipeEUt > 0.0 && dynamoCap < Long.MAX_VALUE ? fit(dynamoCap, singleRecipeEUt) : Integer.MAX_VALUE;
                return limitOrParallel(node, Math.min(getHatchAndHardwareParallelLimit(node), dynamoLimit));
            }
            double cap = CompatGregtechTurbines.getGeneratorMaxEUt(node);
            double recipeEUt = Math.abs(node.getBaseEUt());
            if (recipeEUt <= 0.0 || cap >= Double.MAX_VALUE) return Math.max(1, node.getParallel());
            return (int) Math.max(1, Math.ceil(cap / recipeEUt));
        }

        // Processing machine
        int energyLimit = Integer.MAX_VALUE;
        long maxVoltage = CompatGregtechAddons.Compatibility.getOverclockVoltage(node);
        if (maxVoltage > 0 && maxVoltage < Long.MAX_VALUE && !isCoilParallelNode(node)) {
            double singleRecipeEUt = node.getBaseEUt() * threadingPowerMultiplier(node);
            if (singleRecipeEUt > 0.0) energyLimit = fit(maxVoltage, singleRecipeEUt);
        }
        int baseLimit = limitOrParallel(node, Math.min(getHatchAndHardwareParallelLimit(node), energyLimit));
        return baseLimit * powerConstantMultiplier(node) * computeBatchMultiplier(node);
    }

    private static int limitOrParallel(CoreModelNode node, int limit) {
        return Math.max(1, limit == Integer.MAX_VALUE ? node.getParallel() : limit);
    }

    private static int getHatchAndHardwareParallelLimit(CoreModelNode node) {
        int hatchLimit = node.getAddons().stream().filter(a -> a instanceof CompatGregtechAddons.ParallelHatch)
                .findFirst().map(CoreCatalogAddon::getParallelMultiplier)
                .orElse(node.isMultiblock() ? Integer.MAX_VALUE : 1);
        if (node.isMultiblock() && CoreCatalogMultiblocks.isCoilParallelMultiblock(node)) {
            int coilSmelterPar = CompatGregtechHardware.Coils.getInstalledCoilSmelterParallel(node);
            if (coilSmelterPar > 0) return Math.min(hatchLimit, coilSmelterPar);
        }
        return hatchLimit;
    }

    private static Set<ResourceLocation> ids(String... ids) {
        return new HashSet<>(Arrays.stream(ids).map(ResourceLocation::tryParse).toList());
    }

    private static final Set<ResourceLocation> MACERATOR_CATEGORIES = ids(
            "gtceu:macerator", "gtceu:macerator_recipes", "gtceu:ore_crushing", "gtceu:macerator_recycling");

    private static final Set<ResourceLocation> MACERATOR_MACHINES = ids(
            "gtceu:lp_steam_macerator", "gtceu:hp_steam_macerator", "gtceu:large_macerator");

    static {
        for (Voltage tier : Voltage.values()) {
            MACERATOR_MACHINES.add(ResourceLocation.tryParse("gtceu:" + tier.getName().toLowerCase(Locale.ROOT) + "_macerator"));
        }
    }

    public static boolean isMaceratorNode(CoreModelNode node) {
        return node != null && (MACERATOR_CATEGORIES.contains(node.getRecipeCategoryId())
                || MACERATOR_MACHINES.contains(node.getMachineIcon())
                || node.getAvailableWorkstations().stream().anyMatch(MACERATOR_MACHINES::contains));
    }

    public static double computeEffectiveOutputChance(CoreModelNode node, int outputIndex, double defaultChance) {
        if (node == null || outputIndex < 0 || outputIndex >= node.getOutputs().size()) return defaultChance;
        CoreModelRecipe.Stack out = node.getOutputs().get(outputIndex);
        if (outputIndex == 0) {
            return out.getChance() >= 1.0 ? 1.0 : out.getEffectiveChance(node.getTierDelta());
        }
        if (node.isMultiblock() && CoreCatalogMultiblocks.isSteamOreFactory(node)) {
            return out.getEffectiveChance(node.getTierDelta());
        }
        if (isSteam(node)) return 0.0;

        // GregTech macerator byproducts need HV; each tier above adds the output's chance boost.
        if (isMaceratorNode(node)) {
            int curTierIdx = (node.getTargetTier() != null ? node.getTargetTier() : Voltage.LV).ordinal();
            Voltage reqTier = node.getRecipeTier() != null && node.getRecipeTier().ordinal() > Voltage.HV.ordinal()
                    ? node.getRecipeTier() : Voltage.HV;
            if (curTierIdx < reqTier.ordinal()) return 0.0;
            int extraTiers = curTierIdx - reqTier.ordinal();
            return Math.min(1.0, Math.max(0.0, out.getChance() + extraTiers * out.getTierChanceBoost()));
        }
        return out.getChance() >= 1.0 ? 1.0 : defaultChance;
    }

    private static Component line(String format, Object... args) {
        return Component.literal(String.format(Locale.ROOT, format, args));
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    private static Component durationLine(CoreModelNode node, String secondsFormat, double cyclesPerSecond) {
        return line("§7Duration: §f" + secondsFormat + "s §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), cyclesPerSecond);
    }

    public static List<Component> buildEnergyTooltip(CoreModelNode node) {
        List<Component> lines = new ArrayList<>();
        if (node == null) return lines;

        if (!node.isOperational()) {
            List<Component> warnings = node.getOperationalWarnings(null);
            if (!warnings.isEmpty()) {
                lines.add(Component.literal("§c⚠ " + tr("gui.gtcalcboard.node_warning.inactive")));
                for (Component warning : warnings) lines.add(Component.literal("§c❌ ").append(warning));
            }
        }

        if (node.getEnergyType() == Energy.NONE) {
            lines.add(Component.literal("§7- " + tr("gui.gtcalcboard.energy_passive")));
            lines.add(durationLine(node, "%.2f", node.getEffectiveCyclesPerSecond()));
            return lines;
        }

        if (isBoilerRecipe(node) || node.isLiquidBoilerRecipe()) {
            CoreModelTypes.BoilerTier boilerTier = CoreModelTypes.BoilerTier.getBoilerTier(node);
            lines.add(Component.literal("§6♨ " + tr("gui.gtcalcboard.boiler_title")));
            lines.add(line("§7Boiler Type: %s%s", boilerTier.getFormatCode(), boilerTier.getDisplayName()));
            if (boilerTier.isMultiblock()) lines.add(line("§7Throttle: §b%d%%", node.getBoilerThrottle()));
            lines.add(line("§7Speed Multiplier: §e%.2fx", getBoilerSpeedMultiplier(node)));
            lines.add(durationLine(node, "%.2f", node.getEffectiveCyclesPerSecond()));
            return lines;
        }

        if (isSteam(node)) {
            lines.add(Component.literal("§6♨ " + tr("gui.gtcalcboard.steam_machine_title")));
            lines.add(line("§7Total Steam Consumption: §b♨ %,.1f L/s", node.getBaseEUt() * 2.0 * 20.0 * node.getMachineCount()));
            lines.add(line("§7Operating Mode: %s%s", node.getSteamMode().getFormatCode(), node.getSteamMode().getDisplayName()));
            lines.add(durationLine(node, "%.4f", node.getEffectiveCyclesPerSecond()));
            lines.add(line("§8* Steam Ratio: 1 EU = 2 mB Steam (Speed: %s)", node.getSteamMode() == CoreModelTypes.SteamMode.LOW_PRESSURE ? "0.5x" : "1.0x"));
            return lines;
        }

        double totEUt = node.getEffectiveTotalEUt();
        if (node.isFusion()) {
            lines.add(line("§d⚛ Fusion Reactor Mk%d", node.getFusionTier()));
            long startEU = node.getEuToStart();
            if (startEU > 0) {
                lines.add(line("§7Start Ignition Energy: §e%,d EU §7(§f%s EU§7)", startEU, CoreUtil.Numbers.formatCompactNumber(startEU)));
            }
            Voltage tier = node.getTargetTier() != null ? node.getTargetTier() : node.getMinFusionVoltageTier();
            lines.add(line("§7Running Power: §c%,.2f EU/t", totEUt));
            lines.add(line("§7Current: §e%,.4fA %s", totEUt / (double) tier.getVoltage(), tier.getName()));
            lines.add(durationLine(node, "%.4f", node.getEffectiveCyclesPerSecond()));
            lines.add(line("§7Minimum Voltage Tier: §f%s", node.getMinFusionVoltageTier().getName()));
            if (node.getEfficiency() < 0.999) {
                lines.add(line("§c⚠ %s: %.1f%%", tr("gui.gtcalcboard.tooltip.bottleneck_eff"), node.getEfficiency() * 100.0));
            }
            return lines;
        }

        Voltage tier = node.getTargetTier() != null ? node.getTargetTier() : Voltage.LV;
        double amps = totEUt / (double) tier.getVoltage();
        if (node.isGenerator()) {
            lines.add(Component.literal("§a⚡ " + tr("gui.gtcalcboard.total_gen")));
            lines.add(line("§7Total Generation: §a+%,.2f EU/t", totEUt));
            lines.add(line("§7Current: §a+%,.4fA %s", amps, tier.getName()));
            double dispCps = CompatGregtechCombustion.isCombustionEngine(node)
                    ? (1.0 / Math.max(0.05, node.getEffectiveDurationSeconds())) * node.getMachineCount()
                    : node.getEffectiveCyclesPerSecond();
            lines.add(durationLine(node, "%.4f", dispCps));

            if (CompatGregtechTurbines.isTurbine(node)) {
                lines.add(line("§7Holder: §b%s §7| Dynamo: §e%s §7(%dA)", CompatGregtechTurbines.getRotorHolderTier(node).getName(),
                        CompatGregtechTurbines.getDynamoTier(node).getName(), CompatGregtechTurbines.getDynamoAmperage(node)));
                if (CompatGregtechTurbines.isCoolantBoost(node)) {
                    lines.add(Component.literal("§b❄ " + tr("gui.gtcalcboard.boost_coolant_active") + " §a(+50%)"));
                } else if (CompatGregtechTurbines.isLubricantBoost(node)) {
                    lines.add(Component.literal("§e~ " + tr("gui.gtcalcboard.boost_lubricant_active") + " §a(+25%)"));
                }
                if (CompatGregtechTurbines.hasRotorAddon(node)) appendTurbineRotorWearTooltip(node, lines);
                if (node.getEfficiency() < 0.999) {
                    lines.add(line("§e⚡ Rotor Efficiency: §f%.1f%%", node.getEfficiency() * 100.0));
                }
            } else if (CompatGregtechCombustion.isCombustionEngine(node)) {
                if (CompatGregtechCombustion.isOxygenBoosted(node)) {
                    lines.add(Component.literal("§b💨 " + tr("gui.gtcalcboard.addon.oxygen_boost") + " §a(+50% EU/t, 2x Fuel)"));
                } else if (CompatGregtechCombustion.isLiquidOxygenBoosted(node)) {
                    lines.add(Component.literal("§b💨 " + tr("gui.gtcalcboard.addon.liquid_oxygen_boost") + " §a(+100% EU/t, 2x Fuel)"));
                }
                if (CompatGregtechCombustion.isOxidizerBoosted(node)) {
                    String ox = node.getProperties().get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE);
                    lines.add(Component.literal("§b💨 " + tr("gui.gtcalcboard.tooltip.oxidizer_boost") + ": §e" + CompatGregtechCombustion.getOxidizerDisplayName(ox) + " §a(2x Fuel, Amp Boost)"));
                }
                if (CompatGregtechCombustion.isCoolantBoosted(node)) {
                    String cl = node.getProperties().get(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE);
                    lines.add(Component.literal("§b❄ " + tr("gui.gtcalcboard.tooltip.coolant_boost") + ": §e" + CompatGregtechCombustion.getCoolantDisplayName(cl)));
                }
            }
            return lines;
        }

        lines.add(Component.literal("§e⚡ " + tr("gui.gtcalcboard.total_power")));
        lines.add(line("§7Total Consumption: §e%,.2f EU/t", totEUt));
        lines.add(line("§7Current: §e%,.4fA %s", amps, tier.getName()));
        if (node.isCompoundNode()) {
            double totalCycleSec = CoreModelNodeLogic.Performance.computeCompoundCycleDurationTicks(node) / 20.0;
            lines.add(line("§7Duration: §f%.4fs §7/ §f%.4fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), totalCycleSec, node.getEffectiveCyclesPerSecond()));
        } else {
            lines.add(durationLine(node, "%.4f", node.getEffectiveCyclesPerSecond()));
        }
        if (CompatStarTech.HellForge.isHellForge(node)) {
            var fluid = CompatStarTech.HellForge.getSelectedFluid(node);
            lines.add(line("§6🔥 " + tr("gui.gtcalcboard.hellforge.crucible_heat") + ": §f%,d MK §7(%s) §a[%dx]",
                    CompatStarTech.HellForge.getOperatingTemperature(node), fluid.getDisplayName(), CompatStarTech.HellForge.computeInfernalParallel(node)));
        }
        return lines;
    }

    private static void appendTurbineRotorWearTooltip(CoreModelNode node, List<Component> lines) {
        lines.add(line("§7" + tr("gui.gtcalcboard.tooltip.rotor_wear_rate") + ": §c-%,.2f dmg/s", CompatGregtechTurbines.calculateRotorWearPerSecond(node)));
        double lifespanHours = CompatGregtechTurbines.calculateRotorLifespanHours(node);
        if (Double.isInfinite(lifespanHours) || lifespanHours <= 0) return;
        lines.add(line("§7" + tr("gui.gtcalcboard.tooltip.rotor_lifespan") + ": §e%,.2f h", lifespanHours));
        double replacementRate = CompatGregtechTurbines.calculateRotorReplacementRatePerHour(node);
        if (replacementRate > 0) {
            lines.add(line("§7" + tr("gui.gtcalcboard.tooltip.rotor_replacement_rate") + ": §6%,.4f /h", replacementRate));
        }
    }

    /** Throttle and steam generation rules for GTCEu boilers. */
    public static final class Boilers {

        private Boilers() {}

        private static final ResourceLocation WATER_ID = ResourceLocation.tryParse("minecraft:water");
        private static final Set<ResourceLocation> BOILER_CATEGORIES = ids(
                "gtceu:steam_boiler", "gtceu:large_boiler", "systeams:boiling", "systeams:steam_boiler", "gtceu:super_boiler");
        private static final Set<ResourceLocation> LARGE_BOILER_CATEGORIES = ids("gtceu:large_boiler", "gtceu:super_boiler");
        private static final Set<ResourceLocation> LARGE_BOILER_MACHINES = ids(
                "gtceu:large_bronze_boiler", "gtceu:large_steel_boiler", "gtceu:large_titanium_boiler", "gtceu:large_tungstensteel_boiler");
        private static final Set<ResourceLocation> LIQUID_BOILER_MACHINES = ids(
                "gtceu:lp_steam_liquid_boiler", "gtceu:hp_steam_liquid_boiler", "systeams:compression_boiler", "systeams:magmatic_boiler");
        private static final Set<ResourceLocation> BOILER_MACHINES = ids(
                "gtceu:lp_steam_solid_boiler", "gtceu:hp_steam_solid_boiler", "gtceu:bronze_boiler", "gtceu:steel_boiler",
                "gtceu:titanium_boiler", "gtceu:tungstensteel_boiler", "systeams:lapidary_boiler", "systeams:stirling_boiler",
                "systeams:gourmand_boiler", "systeams:pneumatic_boiler", "systeams:disenchantment_boiler");

        static {
            BOILER_MACHINES.addAll(LARGE_BOILER_MACHINES);
            BOILER_MACHINES.addAll(LIQUID_BOILER_MACHINES);
        }

        public static boolean isBoilerCategory(ResourceLocation catId) {
            return BOILER_CATEGORIES.contains(catId);
        }

        public static boolean isLargeBoilerCategory(ResourceLocation catId) {
            return LARGE_BOILER_CATEGORIES.contains(catId);
        }

        public static boolean isBoilerRecipe(CoreModelNode node) {
            return node != null && (isBoilerCategory(node.getRecipeCategoryId()) || BOILER_MACHINES.contains(node.getMachineIcon()));
        }

        public static boolean isLargeBoilerRecipe(CoreModelNode node) {
            return node != null && (isLargeBoilerCategory(node.getRecipeCategoryId()) || LARGE_BOILER_MACHINES.contains(node.getMachineIcon()));
        }

        /** A boiler burning a fluid other than water; with no such fluid, any item input makes it a solid boiler. */
        public static boolean isLiquidBoilerRecipe(CoreModelNode node) {
            if (!isBoilerRecipe(node)) return false;
            boolean hasItemInput = false;
            for (CoreModelRecipe.Stack in : node.getInputs()) {
                if (in == null || in.getId() == null) continue;
                if (in.isItem()) hasItemInput = true;
                else if (in.isFluid() && !WATER_ID.equals(in.getId())) return true;
            }
            return !hasItemInput && LIQUID_BOILER_MACHINES.contains(node.getMachineIcon());
        }

        public static double getBoilerSpeedMultiplier(CoreModelNode node) {
            if (node == null) return 1.0;
            CoreModelTypes.BoilerTier bt = CoreModelTypes.BoilerTier.getBoilerTier(node);
            double speed = bt.getSpeedMultiplier(isLiquidBoilerRecipe(node), isLargeBoilerRecipe(node));
            if (bt.isMultiblock()) {
                int throttle = node.getProperties().get(CompatGregtech.Properties.BOILER_THROTTLE);
                speed *= Math.max(25, Math.min(100, throttle)) / 100.0;
            }
            return speed;
        }
    }
}
