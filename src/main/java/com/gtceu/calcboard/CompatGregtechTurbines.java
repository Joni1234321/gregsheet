package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Helper utility encapsulating GregTech Modern turbine mechanics,
 * rotor holder throughput capacity, decoupled dynamo tiers, rotor wear/lifespan,
 * and flow deficit evaluations (RFC-006).
 */
public final class CompatGregtechTurbines {

    private CompatGregtechTurbines() {}

    /**
     * Checks whether the given node represents a GregTech Turbine (Singleblock or Multiblock).
     */
    public static boolean isTurbine(CoreModelNode node) {
        if (node == null || node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU) return false;
        if (node.getEnergyTypeOverride() != null && node.getEnergyTypeOverride() != CoreModelTypes.Energy.ELECTRIC_EU && node.getEnergyTypeOverride() != CoreModelTypes.Energy.NONE) return false;

        boolean hasRotorAddon = node.getAddons().stream().anyMatch(a -> a.getCategory() == CoreCatalogAddon.Category.ROTOR);
        if (!node.isGenerator() && !hasRotorAddon) {
            return false;
        }

        if (com.gtceu.calcboard.CompatGregtechCombustion.isCombustionFamily(node)) {
            return false;
        }

        if (CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon()) || CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId())) {
            return false;
        }

        ResourceLocation recipeCategoryId = node.getRecipeCategoryId();
        if (recipeCategoryId != null && CoreCatalogMultiblocks.isTurbineRecipeCategory(recipeCategoryId)) {
            return true;
        }

        ResourceLocation mbWs = node.getMultiblockWorkstation();
        if (mbWs != null && CoreCatalogMultiblocks.isTurbineMachine(mbWs)) {
            return true;
        }

        ResourceLocation machineIcon = node.getMachineIcon();
        if (machineIcon != null && isTurbineMachine(machineIcon)) {
            return true;
        }

        if (node.getAddons().stream().anyMatch(a -> a.getCategory() == CoreCatalogAddon.Category.ROTOR)) {
            return true;
        }

        return false;
    }

    public static boolean isTurbineMachine(ResourceLocation icon) {
        if (icon == null) return false;
        if (CoreCatalogMultiblocks.isTurbineMachine(icon)) return true;
        if (CoreCatalog.Turbines.classifyTurbineId(icon) != null) return true;
        for (ResourceLocation catId : CoreCatalogMultiblocks.getAllTurbineCategories()) {
            CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
            if (cap != null && cap.availableWorkstations() != null && cap.availableWorkstations().contains(icon)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks whether the given node represents a GTCEu Large Multiblock Turbine.
     */
    public static boolean isLargeTurbine(CoreModelNode node) {
        if (node == null || node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU) {
            return false;
        }
        if (node.getEnergyTypeOverride() != null && node.getEnergyTypeOverride() != CoreModelTypes.Energy.ELECTRIC_EU && node.getEnergyTypeOverride() != CoreModelTypes.Energy.NONE) {
            return false;
        }
        if (!isTurbine(node)) return false;
        if (node.isMultiblock()) return true;

        ResourceLocation machineIcon = node.getMachineIcon();
        if (machineIcon != null && CoreCatalogMultiblocks.isTurbineMachine(machineIcon) && CoreCatalogMultiblocks.isMultiblock(machineIcon)) {
            return true;
        }

        if (hasRotorAddon(node)) {
            return true;
        }

        return false;
    }

    /**
     * Checks whether the node has a rotor addon equipped or non-standard rotor properties.
     */
    public static boolean hasRotorAddon(CoreModelNode node) {
        if (node == null || node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU || (node.getEnergyTypeOverride() != null && node.getEnergyTypeOverride() != CoreModelTypes.Energy.ELECTRIC_EU)) return false;
        if (!isTurbine(node)) return false;
        String rName = node.getRotorName();
        int rPow = node.getRotorPower();
        return node.getAddons().stream().anyMatch(a -> a.getCategory() == CoreCatalogAddon.Category.ROTOR)
                || (rName != null && !rName.isEmpty() && !rName.startsWith("Standard"))
                || (rPow > 0 && rPow != 100);
    }

    /**
     * Deductively identifies the base voltage tier for this turbine type from GTCEu Machine Definitions or Recipe Category.
     */
    public static CoreModelTypes.Voltage getTurbineBaseTier(CoreModelNode node) {
        if (node == null) return CoreModelTypes.Voltage.HV;
        return CoreCatalogMultiblocks.getTurbineBaseTier(node);
    }

    /**
     * Base production for a turbine machine (in EU/t).
     */
    public static double getTurbineBaseProduction(CoreModelNode node) {
        if (node == null) return 1024.0;
        return CoreCatalogMultiblocks.getTurbineBaseProduction(node);
    }


    private static CoreModelTypes.Voltage clampToMinimumRotorHolderTier(CoreModelTypes.Voltage tier, CoreModelTypes.Voltage minTier) {
        CoreModelTypes.Voltage effectiveMin = (minTier != null && minTier.ordinal() >= CoreModelTypes.Voltage.HV.ordinal())
                ? minTier
                : CoreModelTypes.Voltage.HV;
        if (tier == null) return effectiveMin;
        return tier.ordinal() < effectiveMin.ordinal() ? effectiveMin : tier;
    }

    private static CoreModelTypes.Voltage clampToMinimumDynamoTier(CoreModelTypes.Voltage tier) {
        CoreModelTypes.Voltage minTier = CoreModelTypes.Voltage.LV;
        if (tier == null) return minTier;
        return tier.ordinal() < minTier.ordinal() ? minTier : tier;
    }

    public static CoreModelTypes.Voltage getRotorHolderTier(CoreModelNode node) {
        if (node == null) return CoreModelTypes.Voltage.HV;
        CoreModelTypes.Voltage baseTier = getTurbineBaseTier(node);
        CoreModelTypes.Voltage targetTier = node.getTargetTier();
        CoreModelTypes.Voltage customTier = node.getProperties().get(CompatGregtech.Properties.ROTOR_HOLDER_TIER);

        if (targetTier != null) {
            return clampToMinimumRotorHolderTier(targetTier, baseTier);
        }

        if (customTier != null) {
            return clampToMinimumRotorHolderTier(customTier, baseTier);
        }

        return clampToMinimumRotorHolderTier(baseTier, baseTier);
    }

    public static void setRotorHolderTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
        if (node == null || tier == null) return;
        CoreModelTypes.Voltage baseTier = getTurbineBaseTier(node);
        CoreModelTypes.Voltage clamped = clampToMinimumRotorHolderTier(tier, baseTier);
        node.getProperties().set(CompatGregtech.Properties.ROTOR_HOLDER_TIER, clamped);
        node.setTargetTier(clamped);
    }

    public static CoreModelTypes.Voltage getDynamoTier(CoreModelNode node) {
        if (node == null) return CoreModelTypes.Voltage.HV;
        CoreModelTypes.Voltage customTier = node.getProperties().get(CompatGregtech.Properties.DYNAMO_HATCH_TIER);
        if (customTier != null) {
            return clampToMinimumDynamoTier(customTier);
        }

        CoreModelTypes.Voltage targetTier = node.getTargetTier();
        if (targetTier != null && targetTier.ordinal() >= CoreModelTypes.Voltage.LV.ordinal()) {
            return targetTier;
        }

        CoreModelTypes.Voltage baseTier = getTurbineBaseTier(node);
        return clampToMinimumDynamoTier(baseTier);
    }

    public static void setDynamoTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
        if (node == null || tier == null) return;
        node.getProperties().set(CompatGregtech.Properties.DYNAMO_HATCH_TIER, clampToMinimumDynamoTier(tier));
        node.markOverclockDirty();
    }

    public static int getDynamoAmperage(CoreModelNode node) {
        if (node == null) return 16;
        if (node.getProperties().has(CompatGregtech.Properties.DYNAMO_AMPERAGE)) {
            return clampDynamoAmperage(node, node.getProperties().get(CompatGregtech.Properties.DYNAMO_AMPERAGE));
        }
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (addon instanceof CompatGregtechAddons.EnergyHatch eh) {
                return clampDynamoAmperage(node, eh.getAmperage());
            }
        }
        return 16;
    }

    public static void setDynamoAmperage(CoreModelNode node, int amperage) {
        if (node == null) return;
        node.getProperties().set(CompatGregtech.Properties.DYNAMO_AMPERAGE, clampDynamoAmperage(node, amperage));
        node.markOverclockDirty();
    }

    public static boolean supportsLaserDynamo(CoreModelNode node) {
        if (node == null) return false;
        ResourceLocation icon = node.getMachineIcon();
        if (icon != null && CoreCatalogMultiblocks.supportsLaserHatch(icon, null)) {
            return true;
        }
        Plasma model = Plasma.getModel(node);
        if (model == Plasma.SPT || model == Plasma.NPT) {
            return true;
        }
        if (icon != null) {
            var def = com.gtceu.calcboard.CoreCatalogParts.Structures.getStructure(icon);
            if (def != null && def.supportsAbility("OUTPUT_LASER")) {
                return true;
            }
        }
        return false;
    }

    public static int clampDynamoAmperage(CoreModelNode node, int amperage) {
        int clampedMin = Math.max(1, amperage);
        if (supportsLaserDynamo(node)) {
            if (clampedMin == 64) return 16;
            return Math.min(4096, clampedMin);
        }
        return Math.min(16, clampedMin);
    }

    public static boolean supportsTurbineBoost(CoreModelNode node) {
        if (node == null || !isTurbine(node)) return false;
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        return adapter != null && adapter.supportsBoosterControl(node);
    }

    public static boolean isLubricantBoost(CoreModelNode node) {
        return node != null && supportsTurbineBoost(node) && Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.LUBRICANT_BOOST));
    }

    public static void setLubricantBoost(CoreModelNode node, boolean boost) {
        if (node == null || !supportsTurbineBoost(node)) return;
        node.getProperties().set(CompatGregtech.Properties.LUBRICANT_BOOST, boost);
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        if (adapter != null) adapter.syncBoosterInputs(node);
        node.markOverclockDirty();
    }

    public static boolean isCoolantBoost(CoreModelNode node) {
        return node != null && supportsTurbineBoost(node) && Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.COOLANT_BOOST));
    }

    public static void setCoolantBoost(CoreModelNode node, boolean boost) {
        if (node == null || !supportsTurbineBoost(node)) return;
        node.getProperties().set(CompatGregtech.Properties.COOLANT_BOOST, boost);
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        if (adapter != null) adapter.syncBoosterInputs(node);
        node.markOverclockDirty();
    }

    public static void cycleTurbineBoost(CoreModelNode node, int direction) {
        if (node == null || !supportsTurbineBoost(node)) return;
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        if (adapter != null) adapter.cycleBooster(node, direction);
    }

    public static double getTurbineBoostMultiplier(CoreModelNode node) {
        if (node == null || !isTurbine(node)) return 1.0;
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        if (adapter instanceof com.gtceu.calcboard.CompatStarTech) {
            return com.gtceu.calcboard.CompatStarTech.Turbines.getTurbineBoostMultiplier(node);
        }
        return 1.0;
    }

    /**
     * Calculates the rotor holder efficiency bonus for a large turbine based on decoupled holder tier.
     */
    public static int getTurbineHolderEfficiencyBonus(CoreModelNode node) {
        if (node == null || !isLargeTurbine(node)) return 0;
        CoreModelTypes.Voltage baseTier = getTurbineBaseTier(node);
        CoreModelTypes.Voltage holderTier = getRotorHolderTier(node);
        if (baseTier == null || holderTier == null) return 0;
        int delta = holderTier.ordinal() - baseTier.ordinal();
        return Math.max(0, delta * 10);
    }

    /**
     * Calculates the combined total turbine efficiency (%) according to GTCEu Modern formulas.
     * Total = max(100, RotorEfficiency * (100 + HolderBonus) / 100).
     */
    public static int getTotalTurbineEfficiency(CoreModelNode node) {
        if (node == null) return 100;
        int rEff = 100;
        boolean foundRotor = false;
        for (CoreCatalogAddon a : node.getAddons()) {
            if (a.getCategory() == CoreCatalogAddon.Category.ROTOR) {
                if (a.getRotorEfficiency() > 0 && a.getRotorEfficiency() != 100) {
                    rEff = a.getRotorEfficiency();
                } else if (a.getDurationMultiplier() > 0) {
                    rEff = (int) Math.round(a.getDurationMultiplier() * 100.0);
                } else {
                    rEff = a.getRotorEfficiency();
                }
                foundRotor = true;
                break;
            }
        }
        if (!foundRotor && node.getRotorEfficiency() > 0) {
            rEff = node.getRotorEfficiency();
        }
        int holderBonus = getTurbineHolderEfficiencyBonus(node);
        int holderEff = 100 + holderBonus;
        return Math.max(100, (int) Math.round((double) (rEff * holderEff) / 100.0));
    }

    /**
     * Calculates base capacity of the rotor holder at the given voltage tier.
     */
    public static double getNodeRotorHolderBaseCapacity(CoreModelNode node, CoreModelTypes.Voltage tier) {
        if (tier == null) return getTurbineBaseProduction(node);
        int tierIndex = tier.ordinal();
        CoreModelTypes.Voltage baseTier = getTurbineBaseTier(node);
        int delta = tierIndex - (baseTier != null ? baseTier.ordinal() : CoreModelTypes.Voltage.EV.ordinal());
        double baseProd = getTurbineBaseProduction(node);
        if (delta >= 0) {
            return baseProd * (1L << delta);
        } else {
            return Math.max(baseProd / 8.0, baseProd / (1L << (-delta)));
        }
    }

    public static final int[] STANDARD_AMPERAGES = {1, 2, 4, 16};
    public static final int[] LASER_TURBINE_AMPERAGES = {1, 2, 4, 16, 256, 1024, 4096};

    public static void cycleRotorHolderTier(CoreModelNode node, int direction) {
        if (node == null) return;
        CoreModelTypes.Voltage cur = getRotorHolderTier(node);
        CoreModelTypes.Voltage baseTier = getTurbineBaseTier(node);
        CoreModelTypes.Voltage effectiveMin = (baseTier != null && baseTier.ordinal() >= CoreModelTypes.Voltage.HV.ordinal())
                ? baseTier
                : CoreModelTypes.Voltage.HV;
        int minIdx = effectiveMin.ordinal();
        CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values();
        int availableCount = tiers.length - minIdx;
        if (availableCount <= 0) return;

        int curOffset = Math.max(0, cur.ordinal() - minIdx);
        int nextOffset = (curOffset + direction + availableCount) % availableCount;
        setRotorHolderTier(node, tiers[minIdx + nextOffset]);
    }

    public static void cycleDynamoTier(CoreModelNode node, int direction) {
        if (node == null) return;
        CoreModelTypes.Voltage cur = getDynamoTier(node);
        int minIdx = CoreModelTypes.Voltage.LV.ordinal(); // Lowest dynamo hatch in GT is LV
        CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values();
        int availableCount = tiers.length - minIdx;
        if (availableCount <= 0) return;

        int curOffset = Math.max(0, cur.ordinal() - minIdx);
        int nextOffset = (curOffset + direction + availableCount) % availableCount;
        setDynamoTier(node, tiers[minIdx + nextOffset]);
    }

    public static void cycleDynamoAmperage(CoreModelNode node, int direction) {
        if (node == null) return;
        int[] allowedAmps = supportsLaserDynamo(node) ? LASER_TURBINE_AMPERAGES : STANDARD_AMPERAGES;
        int curAmps = getDynamoAmperage(node);
        int curIdx = 0;
        for (int i = 0; i < allowedAmps.length; i++) {
            if (allowedAmps[i] == curAmps) {
                curIdx = i;
                break;
            }
        }
        int nextIdx = (curIdx + direction + allowedAmps.length) % allowedAmps.length;
        setDynamoAmperage(node, allowedAmps[nextIdx]);
    }

    /**
     * Calculates maximum throughput EU/t of the rotor holder.
     */
    public static double getNodeRotorHolderMaxEUt(CoreModelNode node, CoreModelTypes.Voltage tier, int rotorPower) {
        double baseCap = getNodeRotorHolderBaseCapacity(node, tier);
        double powerMultiplier = (rotorPower > 0 ? rotorPower : 100) / 100.0;
        return Math.floor(baseCap * powerMultiplier);
    }

    /**
     * Calculates maximum dynamo hatch capacity (Voltage * Amperage).
     */
    public static double getDynamoMaxCapacity(CoreModelNode node) {
        if (node == null) return Double.MAX_VALUE;
        CoreModelTypes.Voltage dynamoTier = getDynamoTier(node);
        int amps = getDynamoAmperage(node);
        if (dynamoTier == null) dynamoTier = CoreModelTypes.Voltage.EV;
        return (double) dynamoTier.getVoltage() * amps;
    }

    /**
     * Fallback static rotor holder base capacity (EV = 4,096 EU/t base).
     */
    public static double getRotorHolderBaseCapacity(CoreModelTypes.Voltage tier) {
        if (tier == null) return 4096.0;
        int tierIndex = tier.ordinal();
        int delta = tierIndex - CoreModelTypes.Voltage.EV.ordinal();
        if (delta >= 0) {
            return 4096.0 * (1L << delta);
        } else {
            return Math.max(512.0, 4096.0 / (1L << (-delta)));
        }
    }

    public static double getRotorHolderMaxEUt(CoreModelTypes.Voltage tier, int rotorPower) {
        double baseCap = getRotorHolderBaseCapacity(tier);
        double powerMultiplier = (rotorPower > 0 ? rotorPower : 100) / 100.0;
        return Math.floor(baseCap * powerMultiplier);
    }

    public static double getRotorHolderMaxEUt(CoreModelTypes.Voltage tier) {
        return getRotorHolderMaxEUt(tier, 130);
    }

    /**
     * Calculates the maximum generator EU/t capacity based on min(RotorHolderCap, DynamoCap).
     */
    public static double getGeneratorMaxEUt(CoreModelNode node) {
        if (node == null || !node.isGenerator()) return Double.MAX_VALUE;
        if (!isLargeTurbine(node)) return Double.MAX_VALUE;

        String rName = node.getRotorName();
        int rPower = node.getRotorPower();
        int activePower = rPower > 0 ? rPower : (rName != null && !rName.isEmpty() && !rName.startsWith("Standard") ? Rotors.getRotorStats(rName).power() : 100);
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (addon.getCategory() == CoreCatalogAddon.Category.ROTOR) {
                if (addon.getRotorPower() > 0) {
                    activePower = addon.getRotorPower();
                }
                break;
            }
        }
        if (activePower <= 0) activePower = 100;

        CoreModelTypes.Voltage holderTier = getRotorHolderTier(node);
        double holderCap = getNodeRotorHolderMaxEUt(node, holderTier, activePower);
        double dynamoCap = getDynamoMaxCapacity(node);
        return Math.min(holderCap, dynamoCap);
    }

    /**
     * Calculates the unconstrained theoretical maximum EU/t capacity of the equipped rotor and holder.
     */
    public static double getRotorHolderCapacity(CoreModelNode node) {
        if (node == null || !isLargeTurbine(node)) return Double.MAX_VALUE;
        String rName = node.getRotorName();
        int rPower = node.getRotorPower();
        int activePower = rPower > 0 ? rPower : (rName != null && !rName.isEmpty() && !rName.startsWith("Standard") ? Rotors.getRotorStats(rName).power() : 100);
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (addon.getCategory() == CoreCatalogAddon.Category.ROTOR) {
                if (addon.getRotorPower() > 0) {
                    activePower = addon.getRotorPower();
                }
                break;
            }
        }
        if (activePower <= 0) activePower = 100;
        CoreModelTypes.Voltage holderTier = getRotorHolderTier(node);
        return getNodeRotorHolderMaxEUt(node, holderTier, activePower);
    }

    /**
     * Evaluates whether the dynamo hatch capacity is strictly limiting the turbine's throughput below holder capacity.
     */
    public static boolean isDynamoBottleneck(CoreModelNode node) {
        if (node == null || !isLargeTurbine(node)) return false;
        double holderCap = getRotorHolderCapacity(node);
        double dynamoCap = getDynamoMaxCapacity(node);
        return dynamoCap < holderCap;
    }

    /**
     * Calculates the theoretical maximum parallel supported by the rotor holder if not constrained by dynamo.
     */
    public static int getRotorHolderMaxParallel(CoreModelNode node) {
        if (node == null || !isLargeTurbine(node)) return 1;
        double holderCap = getRotorHolderCapacity(node);
        double recipeEUt = Math.abs(node.getBaseEUt());
        if (recipeEUt <= 0.0 || holderCap >= Double.MAX_VALUE) return Math.max(1, node.getParallel());
        return (int) Math.max(1, Math.ceil(holderCap / recipeEUt));
    }

    /**
     * Calculates effective turbine parallel count based on final capacity cap.
     */
    public static int getEffectiveTurbineParallel(CoreModelNode node) {
        if (node == null || !isLargeTurbine(node)) return Math.max(1, node != null ? node.getParallel() : 1);
        if (!hasRotorAddon(node)) return Math.max(1, node.getParallel());
        double cap = getGeneratorMaxEUt(node);
        double recipeEUt = Math.abs(node.getBaseEUt());
        if (recipeEUt <= 0 || cap >= Double.MAX_VALUE) return Math.max(1, node.getParallel());
        int calculated = (int) Math.max(1, Math.ceil(cap / recipeEUt));
        return Math.max(calculated, node.getParallel());
    }

    /**
     * Automatically calculates and tunes optimal turbine parallel count.
     */
    public static void autoCalculateTurbineParallel(CoreModelNode node) {
        if (node == null || !node.isGenerator() || !isLargeTurbine(node)) {
            if (node != null) node.setParallel(1);
            return;
        }
        double recipeEUt = Math.abs(node.getBaseEUt());
        if (recipeEUt <= 0) return;

        double capFinal = getGeneratorMaxEUt(node);
        if (capFinal <= 0.0 || capFinal >= Double.MAX_VALUE) return;

        node.setParallel((int) Math.max(1, Math.ceil(capFinal / recipeEUt)));
        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        if (adapter != null) adapter.syncBoosterInputs(node);
    }


    /**
     * Calculates the rotor durability loss per second based on machine throughput utilization.
     */
    public static double calculateRotorWearPerSecond(CoreModelNode node) {
        if (node == null || !node.isGenerator() || !isLargeTurbine(node)) return 0.0;
        if (!hasRotorAddon(node)) return 0.0;

        int activePower = node.getRotorPower() > 0 ? node.getRotorPower() : 100;
        double capHolder = getNodeRotorHolderMaxEUt(node, getRotorHolderTier(node), activePower);
        if (capHolder <= 0) return 0.0;

        double actualGen = CompatGregtechPower.computeSingleMachinePower(node);
        double ratio = Math.min(1.0, actualGen / capHolder);
        return 20.0 * ratio; // 20 damage/sec at 100% capacity
    }

    /**
     * Calculates total operating lifespan in hours for the equipped turbine rotor.
     */
    public static double calculateRotorLifespanHours(CoreModelNode node) {
        if (node == null) return Double.POSITIVE_INFINITY;
        String rName = node.getRotorName();
        double durability = Rotors.getRotorStats(rName).durability();
        if (durability <= 0) durability = 100_000.0;
        double wearPerSec = calculateRotorWearPerSecond(node);
        if (wearPerSec <= 0.0) return Double.POSITIVE_INFINITY;
        return durability / (wearPerSec * 3600.0);
    }

    /**
     * Calculates the hourly rotor replacement consumption rate for all machines in the node.
     */
    public static double calculateRotorReplacementRatePerHour(CoreModelNode node) {
        if (node == null) return 0.0;
        double lifespanHours = calculateRotorLifespanHours(node);
        if (lifespanHours <= 0.0 || Double.isInfinite(lifespanHours)) return 0.0;
        return (1.0 / lifespanHours) * node.getMachineCount();
    }

    /**
     * Evaluates whether a turbine node has any connected input with insufficient flow (< 100%).
     */
    public static boolean hasTurbineFlowDeficit(CoreModelNode node, CoreModelGraph graph) {
        if (node == null || graph == null || !isTurbine(node)) return false;
        for (int inIdx = 0; inIdx < node.getInputs().size(); inIdx++) {
            CoreSolver.PortFlowStats stats = graph.getInputPortStats(node, inIdx);
            if (stats != null && stats.isConnected() && stats.isNominalDeficit()) {
                return true;
            }
        }
        return false;
    }

    public static class Rotors {

        private static final Map<String, RotorStats> STATS_CACHE = new ConcurrentHashMap<>();

        private static final Class<?> BEHAVIOUR_CLS;
        private static final Method GET_BEHAVIOUR_METHOD;
        private static final Method GET_EFFICIENCY_METHOD;
        private static final Method GET_POWER_METHOD;
        private static final Method GET_DURABILITY_METHOD;
        private static final Method SET_PART_MATERIAL_METHOD;

        private static final Class<?> GT_REGISTRIES_CLS;
        private static final Field MATERIALS_REGISTRY_FIELD;
        private static final Class<?> PROPERTY_KEY_CLS;
        private static final Field ROTOR_KEY_FIELD;
        private static final Class<?> MATERIAL_CLS;
        private static final Method HAS_PROPERTY_METHOD;
        private static final Method GET_PROPERTY_METHOD;
        private static final Method GET_NAME_METHOD;
        private static final Method GET_LOCALIZED_NAME_METHOD;

        static {
            ClassLoader cl = Rotors.class.getClassLoader();
            Class<?> behCls = null;
            Method getBehM = null;
            Method getEffM = null;
            Method getPowM = null;
            Method getDurM = null;
            Method setMatM = null;

            try {
                behCls = Class.forName("com.gregtechceu.gtceu.common.item.TurbineRotorBehaviour", false, cl);
                getBehM = behCls.getMethod("getBehaviour", ItemStack.class);
                getEffM = behCls.getMethod("getRotorEfficiency", ItemStack.class);
                getPowM = behCls.getMethod("getRotorPower", ItemStack.class);
                getDurM = behCls.getMethod("getPartMaxDurability", ItemStack.class);
                setMatM = behCls.getMethod("setPartMaterial", ItemStack.class, Class.forName("com.gregtechceu.gtceu.api.data.chemical.material.Material", false, cl));
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            BEHAVIOUR_CLS = behCls;
            GET_BEHAVIOUR_METHOD = getBehM;
            GET_EFFICIENCY_METHOD = getEffM;
            GET_POWER_METHOD = getPowM;
            GET_DURABILITY_METHOD = getDurM;
            SET_PART_MATERIAL_METHOD = setMatM;

            Class<?> gtRegs = null;
            Field matField = null;
            Class<?> propKeyCls = null;
            Field rotorKeyF = null;
            Class<?> matCls = null;
            Method hasPropM = null;
            Method getPropM = null;
            Method getNameM = null;
            Method getLocNameM = null;

            try {
                gtRegs = Class.forName("com.gregtechceu.gtceu.api.registry.GTRegistries", false, cl);
                matField = gtRegs.getField("MATERIALS");
                propKeyCls = Class.forName("com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey", false, cl);
                rotorKeyF = propKeyCls.getField("ROTOR");
                matCls = Class.forName("com.gregtechceu.gtceu.api.data.chemical.material.Material", false, cl);
                hasPropM = matCls.getMethod("hasProperty", propKeyCls);
                getPropM = matCls.getMethod("getProperty", propKeyCls);
                getNameM = matCls.getMethod("getName");
                getLocNameM = matCls.getMethod("getLocalizedName");
            } catch (ReflectiveOperationException | LinkageError ignored) {}

            GT_REGISTRIES_CLS = gtRegs;
            MATERIALS_REGISTRY_FIELD = matField;
            PROPERTY_KEY_CLS = propKeyCls;
            ROTOR_KEY_FIELD = rotorKeyF;
            MATERIAL_CLS = matCls;
            HAS_PROPERTY_METHOD = hasPropM;
            GET_PROPERTY_METHOD = getPropM;
            GET_NAME_METHOD = getNameM;
            GET_LOCALIZED_NAME_METHOD = getLocNameM;
        }

        public record RotorStats(int efficiency, int power, double durability) {
            public static final RotorStats DEFAULT = new RotorStats(100, 100, 1600.0);
        }

        public static RotorStats getRotorStats(String rotorIdentifier) {
            if (rotorIdentifier == null || rotorIdentifier.isEmpty()) {
                return RotorStats.DEFAULT;
            }

            String key = sanitizeRotorKey(rotorIdentifier);
            RotorStats stats = STATS_CACHE.computeIfAbsent(key, Rotors::computeRotorStats);
            return stats != null ? stats : RotorStats.DEFAULT;
        }

        private static String sanitizeRotorKey(String identifier) {
            String key = identifier.toLowerCase().trim();
            if (key.startsWith("gtceu:rotor_")) {
                return key.substring("gtceu:rotor_".length());
            }
            if (key.startsWith("gtceu:")) {
                return key.substring("gtceu:".length());
            }
            return key;
        }

        public static RotorStats getRotorStats(ItemStack stack) {
            if (stack == null || stack.isEmpty()) {
                return null;
            }

            RotorStats stats = extractStatsFromBehaviour(stack);
            if (stats != null) {
                return stats;
            }

            return extractStatsFromItemStackTag(stack);
        }

        private static RotorStats extractStatsFromBehaviour(ItemStack stack) {
            if (GET_BEHAVIOUR_METHOD == null || GET_EFFICIENCY_METHOD == null || GET_POWER_METHOD == null || GET_DURABILITY_METHOD == null) {
                return null;
            }
            try {
                Object behaviour = GET_BEHAVIOUR_METHOD.invoke(null, stack);
                if (behaviour == null) {
                    return null;
                }

                int eff = ((Number) GET_EFFICIENCY_METHOD.invoke(behaviour, stack)).intValue();
                int power = ((Number) GET_POWER_METHOD.invoke(behaviour, stack)).intValue();
                double dur = ((Number) GET_DURABILITY_METHOD.invoke(behaviour, stack)).doubleValue();

                if (eff > 0 && power > 0) {
                    return new RotorStats(eff, power, dur > 0 ? dur : 1600.0);
                }
            } catch (ReflectiveOperationException ignored) {}
            return null;
        }

        private static RotorStats extractStatsFromItemStackTag(ItemStack stack) {
            if (!stack.hasTag()) return null;
            CompoundTag tag = stack.getTag();
            if (tag == null || !tag.contains("GT.PartStats")) return null;

            String mat = tag.getCompound("GT.PartStats").getString("Material");
            if (mat.isEmpty()) return null;

            RotorStats stats = getRotorStats(mat);
            return (stats != null && stats.efficiency() > 0) ? stats : null;
        }

        private static RotorStats computeRotorStats(String matName) {
            Item rotorItem = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gtceu:turbine_rotor"));
            if (rotorItem != null) {
                RotorStats stats = queryFromItemBehaviour(rotorItem, matName);
                if (stats != null) {
                    return stats;
                }
            }

            return queryFromMaterialRegistry(matName);
        }

        private static RotorStats queryFromItemBehaviour(Item rotorItem, String matName) {
            if (GET_BEHAVIOUR_METHOD == null || GET_EFFICIENCY_METHOD == null || GET_POWER_METHOD == null || GET_DURABILITY_METHOD == null) {
                return null;
            }
            try {
                ItemStack stack = new ItemStack(rotorItem);
                CompoundTag tag = new CompoundTag();
                CompoundTag partStats = new CompoundTag();
                partStats.putString("Material", matName.contains(":") ? matName : "gtceu:" + matName);
                tag.put("GT.PartStats", partStats);
                stack.setTag(tag);

                Object behaviour = GET_BEHAVIOUR_METHOD.invoke(null, stack);
                if (behaviour == null) return null;

                Number eNum = (Number) GET_EFFICIENCY_METHOD.invoke(behaviour, stack);
                Number pNum = (Number) GET_POWER_METHOD.invoke(behaviour, stack);
                Number dNum = (Number) GET_DURABILITY_METHOD.invoke(behaviour, stack);

                int eff = (eNum != null && eNum.intValue() > 0) ? eNum.intValue() : 0;
                int power = (pNum != null && pNum.intValue() > 0) ? pNum.intValue() : 100;
                double durability = (dNum != null && dNum.doubleValue() > 0) ? dNum.doubleValue() : 1600.0;

                if (eff > 0) {
                    return new RotorStats(eff, power, durability);
                }
            } catch (ReflectiveOperationException ignored) {}
            return null;
        }

        private static RotorStats queryFromMaterialRegistry(String matName) {
            if (MATERIALS_REGISTRY_FIELD == null || PROPERTY_KEY_CLS == null || ROTOR_KEY_FIELD == null) {
                return null;
            }
            try {
                Object rotorKey = ROTOR_KEY_FIELD.get(null);
                Object materialsRegistry = MATERIALS_REGISTRY_FIELD.get(null);
                if (materialsRegistry == null) return null;

                for (Method m : materialsRegistry.getClass().getMethods()) {
                    RotorStats stats = tryQueryRotorFromRegistryMethod(m, materialsRegistry, matName, rotorKey);
                    if (stats != null) return stats;
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        private static RotorStats tryQueryRotorFromRegistryMethod(Method m, Object materialsRegistry, String matName, Object rotorKey) {
            if (m.getParameterCount() != 1) return null;
            Class<?> pType = m.getParameterTypes()[0];
            if (pType != ResourceLocation.class && pType != String.class) return null;

            try {
                Object param = pType == String.class ? matName : ResourceLocation.tryParse(matName.contains(":") ? matName : "gtceu:" + matName);
                m.setAccessible(true);
                Object mat = m.invoke(materialsRegistry, param);
                if (mat == null) return null;

                return extractRotorStatsFromMaterial(mat, rotorKey);
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        private static RotorStats extractRotorStatsFromMaterial(Object mat, Object rotorKey) {
            try {
                Method getPropM = GET_PROPERTY_METHOD != null ? GET_PROPERTY_METHOD : mat.getClass().getMethod("getProperty", PROPERTY_KEY_CLS);
                getPropM.setAccessible(true);
                Object prop = getPropM.invoke(mat, rotorKey);
                if (prop != null) {
                    return extractStatsFromRotorProperty(prop);
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        public static RotorStats extractStatsFromRotorProperty(Object prop) {
            if (prop == null) return null;
            try {
                Method getEffM = prop.getClass().getMethod("getEfficiency");
                Method getPwrM = prop.getClass().getMethod("getPower");
                Method getDurM = prop.getClass().getMethod("getDurability");

                getEffM.setAccessible(true);
                getPwrM.setAccessible(true);
                getDurM.setAccessible(true);

                double ev = ((Number) getEffM.invoke(prop)).doubleValue();
                double pv = ((Number) getPwrM.invoke(prop)).doubleValue();
                double dv = ((Number) getDurM.invoke(prop)).doubleValue();

                int eff = (ev <= 10.0) ? (int) Math.round(ev * 100.0) : (ev <= 1000.0 ? (int) Math.round(ev) : (int) Math.round(ev / 100.0));
                int power = (pv <= 10.0) ? (int) Math.round(pv * 100.0) : (int) Math.round(pv);
                double durability = dv > 0 ? dv : 1600.0;

                return new RotorStats(eff > 0 ? eff : 100, power > 0 ? power : 100, durability);
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        public static CompatGregtechAddons.Rotor parseTurbineRotor(ItemStack stack, ResourceLocation id) {
            if (stack == null || stack.isEmpty()) {
                return null;
            }

            String matId = null;
            if (stack.hasTag() && stack.getTag().contains("GT.PartStats")) {
                matId = stack.getTag().getCompound("GT.PartStats").getString("Material");
            }
            String cleanMatName = matId;
            if (cleanMatName != null && cleanMatName.contains(":")) {
                cleanMatName = cleanMatName.substring(cleanMatName.indexOf(":") + 1);
            }

            RotorStats stats = getRotorStats(stack);
            if (stats == null || stats.efficiency() <= 0) {
                return null;
            }

            String addonId = (cleanMatName != null && !cleanMatName.isEmpty()) ? "gtceu:rotor_" + cleanMatName : id.toString();
            int eff = stats.efficiency() > 0 ? stats.efficiency() : 100;
            int power = stats.power() > 0 ? stats.power() : 100;
            double dynamicMaxEUt = stats.durability() > 0 ? stats.durability() : 1600.0;

            String name = stack.getHoverName().getString();
            if ((name.isEmpty() || name.contains("%s") || name.contains("item.")) && cleanMatName != null) {
                name = formatMatName(cleanMatName) + " Turbine Rotor";
            }

            String desc = Component.translatable("gui.gtcalcboard.addon.turbine_efficiency_desc", String.valueOf(eff)).getString();
            CompatGregtechAddons.Rotor addon = new CompatGregtechAddons.Rotor(addonId, name.isEmpty() ? id.toString() : name, desc, id, eff, power, dynamicMaxEUt);
            addon.setItemStackSample(stack);
            addon.setDiscoverySource("GTCEu TurbineRotorBehaviour API [" + id + "]");
            return addon;
        }

        public static void discoverGTCEuRotors(List<CoreCatalogAddon> list) {
            if (list == null) return;
            discoverRotorsFromMaterials(list);
            discoverRotorsFromCreativeTabs(list);
        }

        private static void discoverRotorsFromMaterials(List<CoreCatalogAddon> list) {
            if (ROTOR_KEY_FIELD == null || HAS_PROPERTY_METHOD == null || GET_NAME_METHOD == null) {
                return;
            }

            try {
                Item rotorItem = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gtceu:turbine_rotor"));
                Object rotorKey = ROTOR_KEY_FIELD.get(null);
                List<Object> allMaterials = new ArrayList<>();
                collectMaterialsFromGTRegistries(allMaterials);

                String rotorPattern = Component.translatable("item.gtceu.turbine_rotor").getString();
                if (rotorPattern.isEmpty() || rotorPattern.contains("item.")) {
                    rotorPattern = "%s Turbine Rotor";
                } else if (!rotorPattern.contains("%s")) {
                    rotorPattern = "%s " + rotorPattern;
                }

                for (Object mat : allMaterials) {
                    processMaterialForRotor(mat, rotorItem, rotorKey, rotorPattern, list);
                }
            } catch (ReflectiveOperationException ignored) {}
        }

        private static void processMaterialForRotor(Object mat, Item rotorItem, Object rotorKey, String rotorPattern, List<CoreCatalogAddon> list) {
            try {
                Boolean hasRotor = (Boolean) HAS_PROPERTY_METHOD.invoke(mat, rotorKey);
                Object prop = GET_PROPERTY_METHOD != null ? GET_PROPERTY_METHOD.invoke(mat, rotorKey) : null;

                if ((hasRotor == null || !hasRotor) && prop == null) {
                    return;
                }

                String matName = (String) GET_NAME_METHOD.invoke(mat);
                if (matName == null || matName.isEmpty()) return;

                String cleanMatName = matName.contains(":") ? matName.substring(matName.indexOf(":") + 1) : matName;
                if (cleanMatName.equalsIgnoreCase("standard") || cleanMatName.equalsIgnoreCase("none") || cleanMatName.equalsIgnoreCase("dummy")) {
                    return;
                }

                ItemStack stack = createRotorItemStack(rotorItem, mat, matName);
                RotorStats stats = resolveMaterialRotorStats(stack, prop);
                if (stats == null || stats.efficiency() <= 0) return;

                String displayName = resolveMaterialDisplayName(mat, cleanMatName, rotorPattern);
                String desc = Component.translatable("gui.gtcalcboard.addon.turbine_efficiency_desc", String.valueOf(stats.efficiency())).getString();
                CompatGregtechAddons.Rotor rAddon = new CompatGregtechAddons.Rotor("gtceu:rotor_" + cleanMatName, displayName, desc, ResourceLocation.tryParse("gtceu:turbine_rotor"), stats.efficiency(), stats.power(), stats.durability());
                if (!stack.isEmpty()) {
                    rAddon.setItemStackSample(stack);
                }
                rAddon.setDiscoverySource("GTCEu Material Rotor Registry [" + cleanMatName + "]");

                if (list.stream().noneMatch(a -> a.getId().equals(rAddon.getId()) || a.getName().equalsIgnoreCase(rAddon.getName()))) {
                    list.add(rAddon);
                }
            } catch (ReflectiveOperationException ignored) {}
        }

        private static ItemStack createRotorItemStack(Item rotorItem, Object mat, String matName) {
            if (rotorItem == null) return ItemStack.EMPTY;
            ItemStack stack = new ItemStack(rotorItem);
            if (GET_BEHAVIOUR_METHOD != null && SET_PART_MATERIAL_METHOD != null) {
                try {
                    Object behaviour = GET_BEHAVIOUR_METHOD.invoke(null, stack);
                    if (behaviour != null) {
                        SET_PART_MATERIAL_METHOD.invoke(behaviour, stack, mat);
                    }
                } catch (ReflectiveOperationException ignored) {}
            }
            if (!stack.hasTag() || !stack.getTag().contains("GT.PartStats")) {
                CompoundTag tag = stack.getOrCreateTag();
                CompoundTag partStats = new CompoundTag();
                partStats.putString("Material", matName.contains(":") ? matName : "gtceu:" + matName);
                tag.put("GT.PartStats", partStats);
                stack.setTag(tag);
            }
            return stack;
        }

        private static RotorStats resolveMaterialRotorStats(ItemStack stack, Object prop) {
            if (!stack.isEmpty()) {
                RotorStats stats = extractStatsFromBehaviour(stack);
                if (stats != null && stats.efficiency() > 0) return stats;
            }
            if (prop != null) {
                return extractStatsFromRotorProperty(prop);
            }
            return null;
        }

        private static String resolveMaterialDisplayName(Object mat, String cleanMatName, String rotorPattern) {
            String matDisplayName = formatMatName(cleanMatName);
            if (GET_LOCALIZED_NAME_METHOD != null) {
                try {
                    Object comp = GET_LOCALIZED_NAME_METHOD.invoke(mat);
                    if (comp instanceof Component c) {
                        matDisplayName = c.getString();
                    }
                } catch (ReflectiveOperationException ignored) {}
            }
            return String.format(rotorPattern, matDisplayName);
        }

        private static void discoverRotorsFromCreativeTabs(List<CoreCatalogAddon> list) {
            for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
                Collection<ItemStack> items = tab.getDisplayItems();
                if (items == null) continue;
                for (ItemStack s : items) {
                    tryRegisterCreativeTabRotor(s, list);
                }
            }
        }

        private static void tryRegisterCreativeTabRotor(ItemStack stack, List<CoreCatalogAddon> list) {
            if (stack == null || stack.isEmpty()) return;
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (id == null || !id.getPath().equals("turbine_rotor")) return;

            CompatGregtechAddons.Rotor rotor = parseTurbineRotor(stack, id);
            if (rotor != null && list.stream().noneMatch(a -> a.getId().equals(rotor.getId()))) {
                list.add(rotor);
            }
        }

        private static void collectMaterialsFromGTRegistries(List<Object> allMaterials) {
            if (MATERIALS_REGISTRY_FIELD == null || MATERIAL_CLS == null) return;
            try {
                Object materialsRegistry = MATERIALS_REGISTRY_FIELD.get(null);
                if (materialsRegistry == null) return;

                Iterable<?> iterable = CoreCatalogMultiblocks.getRegistryIterable(materialsRegistry);
                if (iterable == null) return;

                for (Object mat : iterable) {
                    if (mat != null && MATERIAL_CLS.isInstance(mat) && !allMaterials.contains(mat)) {
                        allMaterials.add(mat);
                    }
                }
            } catch (ReflectiveOperationException ignored) {}
        }

        private static String formatMatName(String name) {
            String[] parts = name.split("_");
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                if (!p.isEmpty()) {
                    sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1)).append(" ");
                }
            }
            return sb.toString().trim();
        }
    }

    /**
     * Model variants for GTCEu Modern (LPT) and GTCEuM Star Technology Fork (SPT, NPT) Plasma Turbines.
     * Evaluated deterministically using exact ResourceLocation sets without heuristic string deductions.
     */
    public enum Plasma {
        /**
         * Standard GTCEu Modern Large Plasma Turbine (1x parallel capacity, 16,384 EU/t base).
         */
        LPT("LPT", "§d", 1, 16384.0, 0xFFE080FF,
                ResourceLocation.tryParse("gtceu:large_plasma_turbine"),
                Set.of(
                        ResourceLocation.tryParse("gtceu:large_plasma_turbine"),
                        ResourceLocation.tryParse("gtceu:plasma_large_turbine"),
                        ResourceLocation.tryParse("gtceu:plasma_generator"),
                        ResourceLocation.tryParse("gtceu:plasma_generator_fuels"),
                        ResourceLocation.tryParse("gtceu:plasma_turbine")
                )),

        /**
         * Star Technology Fork Supreme Plasma Turbine (6x parallel capacity, 98,304 EU/t base).
         */
        SPT("SPT", "§b", 6, 98304.0, 0xFF55FFFF,
                ResourceLocation.tryParse("gtceu:supreme_plasma_turbine"),
                Set.of(
                        ResourceLocation.tryParse("gtceu:supreme_plasma_turbine"),
                        ResourceLocation.tryParse("start_core:supreme_plasma_turbine"),
                        ResourceLocation.tryParse("gtceu_start:supreme_plasma_turbine")
                )),

        /**
         * Star Technology Fork Nyinsane Plasma Turbine (12x parallel capacity, 196,608 EU/t base).
         */
        NPT("NPT", "§5", 12, 196608.0, 0xFFAA00FF,
                ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine"),
                Set.of(
                        ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine"),
                        ResourceLocation.tryParse("start_core:nyinsane_plasma_turbine"),
                        ResourceLocation.tryParse("gtceu_start:nyinsane_plasma_turbine")
                ));

        private final String shortName;
        private final String formatCode;
        private final int parallelMultiplier;
        private final double baseProductionEUt;
        private final int color;
        private final ResourceLocation defaultIcon;
        private final Set<ResourceLocation> matchingIcons;

        Plasma(String shortName, String formatCode, int parallelMultiplier, double baseProductionEUt, int color, ResourceLocation defaultIcon, Set<ResourceLocation> matchingIcons) {
            this.shortName = shortName;
            this.formatCode = formatCode;
            this.parallelMultiplier = parallelMultiplier;
            this.baseProductionEUt = baseProductionEUt;
            this.color = color;
            this.defaultIcon = defaultIcon;
            this.matchingIcons = matchingIcons;
        }

        public String getShortName() {
            return shortName;
        }

        public String getFormatCode() {
            return formatCode;
        }

        public int getParallelMultiplier() {
            return parallelMultiplier;
        }

        public int getColor() {
            return color;
        }

        public ResourceLocation getMachineIcon() {
            return defaultIcon;
        }

        public ResourceLocation getMachineIcon(CoreModelNode node) {
            if (node != null) {
                for (ResourceLocation ws : node.getAvailableWorkstations()) {
                    if (ws != null && matchingIcons.contains(ws)) {
                        return ws;
                    }
                }
            }
            return defaultIcon;
        }

        public static Plasma getModel(CoreModelNode node) {
            if (node == null) return LPT;
            ResourceLocation icon = node.getMachineIcon();
            if (icon != null) {
                for (Plasma m : values()) {
                    if (m.matchingIcons.contains(icon)) {
                        return m;
                    }
                }
            }
            return LPT;
        }

        private static final Set<ResourceLocation> PLASMA_CATEGORIES = Set.of(
                ResourceLocation.tryParse("gtceu:plasma_generator"),
                ResourceLocation.tryParse("gtceu:plasma_turbine"),
                ResourceLocation.tryParse("start_core:plasma_generator"),
                ResourceLocation.tryParse("start_core:plasma_turbine")
        );

        public static boolean isPlasmaTurbine(CoreModelNode node) {
            if (node == null) return false;
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null && PLASMA_CATEGORIES.contains(catId)) {
                return true;
            }
            ResourceLocation icon = node.getMachineIcon();
            if (icon != null && matchesAnyTurbineIcon(icon)) {
                return true;
            }
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws != null && matchesAnyTurbineIcon(ws)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean matchesAnyTurbineIcon(ResourceLocation icon) {
            for (Plasma m : values()) {
                if (m.matchingIcons.contains(icon)) return true;
            }
            return false;
        }
    }

    /**
     * Encapsulates physics, efficiency calculations, and parallel flow scaling for GTCEu turbines (RFC-006).
     */
    public static final class Physics {

        private Physics() {}

        public static boolean isTurbine(CoreModelNode node) {
            return CompatGregtechTurbines.isTurbine(node);
        }

        public static boolean isLargeTurbine(CoreModelNode node) {
            return CompatGregtechTurbines.isLargeTurbine(node);
        }

        public static double getGeneratorMaxEUt(CoreModelNode node) {
            return CompatGregtechTurbines.getGeneratorMaxEUt(node);
        }

        public static int getEffectiveTurbineParallel(CoreModelNode node) {
            return CompatGregtechTurbines.getEffectiveTurbineParallel(node);
        }

        public static void autoCalculateTurbineParallel(CoreModelNode node) {
            CompatGregtechTurbines.autoCalculateTurbineParallel(node);
        }

        public static boolean hasTurbineFlowDeficit(CoreModelNode node, CoreModelGraph graph) {
            return CompatGregtechTurbines.hasTurbineFlowDeficit(node, graph);
        }

        public static int getTurbineHolderEfficiencyBonus(CoreModelNode node) {
            return CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node);
        }

        public static int getTotalTurbineEfficiency(CoreModelNode node) {
            return CompatGregtechTurbines.getTotalTurbineEfficiency(node);
        }

        public static CoreModelTypes.Voltage getRotorHolderTier(CoreModelNode node) {
            return CompatGregtechTurbines.getRotorHolderTier(node);
        }

        public static void setRotorHolderTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            CompatGregtechTurbines.setRotorHolderTier(node, tier);
        }

        public static CoreModelTypes.Voltage getDynamoTier(CoreModelNode node) {
            return CompatGregtechTurbines.getDynamoTier(node);
        }

        public static void setDynamoTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            CompatGregtechTurbines.setDynamoTier(node, tier);
        }

        public static int getDynamoAmperage(CoreModelNode node) {
            return CompatGregtechTurbines.getDynamoAmperage(node);
        }

        public static void setDynamoAmperage(CoreModelNode node, int amperage) {
            CompatGregtechTurbines.setDynamoAmperage(node, amperage);
        }

        public static boolean isLubricantBoost(CoreModelNode node) {
            return CompatGregtechTurbines.isLubricantBoost(node);
        }

        public static void setLubricantBoost(CoreModelNode node, boolean boost) {
            CompatGregtechTurbines.setLubricantBoost(node, boost);
        }

        public static boolean isCoolantBoost(CoreModelNode node) {
            return CompatGregtechTurbines.isCoolantBoost(node);
        }

        public static void setCoolantBoost(CoreModelNode node, boolean boost) {
            CompatGregtechTurbines.setCoolantBoost(node, boost);
        }

        public static double getTurbineBoostMultiplier(CoreModelNode node) {
            return CompatGregtechTurbines.getTurbineBoostMultiplier(node);
        }

        public static double calculateRotorWearPerSecond(CoreModelNode node) {
            return CompatGregtechTurbines.calculateRotorWearPerSecond(node);
        }

        public static double calculateRotorLifespanHours(CoreModelNode node) {
            return CompatGregtechTurbines.calculateRotorLifespanHours(node);
        }

        public static double calculateRotorReplacementRatePerHour(CoreModelNode node) {
            return CompatGregtechTurbines.calculateRotorReplacementRatePerHour(node);
        }

        public static void syncTurbineMachineIcon(CoreModelNode node) {
            if (node == null || !node.isTurbine()) return;
            if (node.isMultiblock() || CompatGregtechTurbines.hasRotorAddon(node)) {
                if (CompatGregtechTurbines.hasRotorAddon(node) && !node.isMultiblock()) {
                    node.setMultiblock(true);
                }
                net.minecraft.resources.ResourceLocation mbWs = node.getMultiblockWorkstation();
                if (mbWs != null) {
                    node.setMachineIcon(mbWs);
                    return;
                }
                if (node.getRecipeCategoryId() != null) {
                    var cap = com.gtceu.calcboard.CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
                    if (cap != null && cap.defaultWorkstation() != null) {
                        node.setMachineIcon(cap.defaultWorkstation());
                    }
                }
            } else {
                com.gtceu.calcboard.CoreModelTypes.Voltage tier = node.getTargetTier();
                if (tier == null) tier = com.gtceu.calcboard.CoreModelTypes.Voltage.LV;
                net.minecraft.resources.ResourceLocation tierWs = com.gtceu.calcboard.CoreModelNodeLogic.Workstations.getWorkstationForTier(node, tier);
                if (tierWs != null) {
                    node.setMachineIcon(tierWs);
                } else if (node.getRecipeCategoryId() != null) {
                    var cap = com.gtceu.calcboard.CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
                    if (cap != null && cap.defaultWorkstation() != null) {
                        String baseName = cap.defaultWorkstation().getPath().replace("large_", "").replace("_large", "");
                        String prefix = tier.name().toLowerCase(java.util.Locale.ROOT);
                        net.minecraft.resources.ResourceLocation synthId = net.minecraft.resources.ResourceLocation.tryParse("gtceu:" + prefix + "_" + baseName);
                        if (synthId != null && net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(synthId)) {
                            node.setMachineIcon(synthId);
                        } else {
                            node.setMachineIcon(cap.defaultWorkstation());
                        }
                    }
                }
            }
        }
    }
}
