package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * GregTech Modern turbines: rotor holder capacity, separate dynamo tier and amps, rotor wear and lifespan,
 * and flow deficits.
 */
public final class CompatGregtechTurbines {

    private CompatGregtechTurbines() {}

    private static final CoreModelTypes.Voltage HV = CoreModelTypes.Voltage.HV;
    private static final CoreModelTypes.Voltage LV = CoreModelTypes.Voltage.LV;
    private static final int[] STANDARD_AMPERAGES = {1, 2, 4, 16};
    private static final int[] LASER_TURBINE_AMPERAGES = {1, 2, 4, 16, 256, 1024, 4096};

    private static CoreCatalogAddon rotor(CoreModelNode node) {
        return node.getAddons().stream().filter(a -> a.getCategory() == CoreCatalogAddon.Category.ROTOR).findFirst().orElse(null);
    }

    private static boolean isNamedRotor(String rotorName) {
        return rotorName != null && !rotorName.isEmpty() && !rotorName.startsWith("Standard");
    }

    /** A GregTech turbine, single block or multiblock. */
    public static boolean isTurbine(CoreModelNode node) {
        if (node == null || node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU) return false;
        CoreModelTypes.Energy override = node.getEnergyTypeOverride();
        if (override != null && override != CoreModelTypes.Energy.ELECTRIC_EU && override != CoreModelTypes.Energy.NONE) return false;
        boolean hasRotor = rotor(node) != null;
        if (!node.isGenerator() && !hasRotor) return false;
        if (CompatGregtechCombustion.isCombustionFamily(node)) return false;
        if (CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon()) || CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId())) return false;
        ResourceLocation category = node.getRecipeCategoryId();
        ResourceLocation mbWs = node.getMultiblockWorkstation();
        return (category != null && CoreCatalogMultiblocks.isTurbineRecipeCategory(category))
                || (mbWs != null && CoreCatalogMultiblocks.isTurbineMachine(mbWs))
                || isTurbineMachine(node.getMachineIcon())
                || hasRotor;
    }

    public static boolean isTurbineMachine(ResourceLocation icon) {
        if (icon == null) return false;
        if (CoreCatalogMultiblocks.isTurbineMachine(icon) || CoreCatalog.Turbines.classifyTurbineId(icon) != null) return true;
        for (ResourceLocation catId : CoreCatalogMultiblocks.getAllTurbineCategories()) {
            CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
            if (cap != null && cap.availableWorkstations() != null && cap.availableWorkstations().contains(icon)) return true;
        }
        return false;
    }

    /** A large (multiblock) turbine. */
    public static boolean isLargeTurbine(CoreModelNode node) {
        if (!isTurbine(node)) return false;
        ResourceLocation icon = node.getMachineIcon();
        return node.isMultiblock()
                || (icon != null && CoreCatalogMultiblocks.isTurbineMachine(icon) && CoreCatalogMultiblocks.isMultiblock(icon))
                || hasRotorAddon(node);
    }

    /** A rotor is fitted, or the node has a non-standard rotor name or power. */
    public static boolean hasRotorAddon(CoreModelNode node) {
        if (node == null || node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU
                || (node.getEnergyTypeOverride() != null && node.getEnergyTypeOverride() != CoreModelTypes.Energy.ELECTRIC_EU)
                || !isTurbine(node)) return false;
        int rPow = node.getRotorPower();
        return rotor(node) != null || isNamedRotor(node.getRotorName()) || (rPow > 0 && rPow != 100);
    }

    public static CoreModelTypes.Voltage getTurbineBaseTier(CoreModelNode node) {
        return node == null ? HV : CoreCatalogMultiblocks.getTurbineBaseTier(node);
    }

    /** Rotor holders start at HV, or at the turbine's own tier when that is higher. */
    private static CoreModelTypes.Voltage holderMin(CoreModelTypes.Voltage baseTier) {
        return baseTier != null && baseTier.ordinal() >= HV.ordinal() ? baseTier : HV;
    }

    private static CoreModelTypes.Voltage atLeast(CoreModelTypes.Voltage tier, CoreModelTypes.Voltage min) {
        return tier == null || tier.ordinal() < min.ordinal() ? min : tier;
    }

    /** The next tier from min up to the last one, wrapping around. */
    private static CoreModelTypes.Voltage step(CoreModelTypes.Voltage cur, CoreModelTypes.Voltage min, int direction) {
        CoreModelTypes.Voltage[] tiers = CoreModelTypes.Voltage.values();
        int offset = Math.max(0, cur.ordinal() - min.ordinal());
        return tiers[min.ordinal() + Math.floorMod(offset + direction, tiers.length - min.ordinal())];
    }

    public static CoreModelTypes.Voltage getRotorHolderTier(CoreModelNode node) {
        if (node == null) return HV;
        CoreModelTypes.Voltage target = node.getTargetTier();
        return atLeast(target != null ? target : node.getProperties().get(CompatGregtech.Properties.ROTOR_HOLDER_TIER), holderMin(getTurbineBaseTier(node)));
    }

    public static void setRotorHolderTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
        if (node == null || tier == null) return;
        CoreModelTypes.Voltage clamped = atLeast(tier, holderMin(getTurbineBaseTier(node)));
        node.getProperties().set(CompatGregtech.Properties.ROTOR_HOLDER_TIER, clamped);
        node.setTargetTier(clamped);
    }

    public static CoreModelTypes.Voltage getDynamoTier(CoreModelNode node) {
        if (node == null) return HV;
        CoreModelTypes.Voltage custom = node.getProperties().get(CompatGregtech.Properties.DYNAMO_HATCH_TIER);
        if (custom != null) return atLeast(custom, LV);
        CoreModelTypes.Voltage target = node.getTargetTier();
        return target != null && target.ordinal() >= LV.ordinal() ? target : atLeast(getTurbineBaseTier(node), LV);
    }

    public static void setDynamoTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
        if (node == null || tier == null) return;
        node.getProperties().set(CompatGregtech.Properties.DYNAMO_HATCH_TIER, atLeast(tier, LV));
        node.markOverclockDirty();
    }

    public static int getDynamoAmperage(CoreModelNode node) {
        if (node == null) return 16;
        if (node.getProperties().has(CompatGregtech.Properties.DYNAMO_AMPERAGE)) {
            return clampDynamoAmperage(node, node.getProperties().get(CompatGregtech.Properties.DYNAMO_AMPERAGE));
        }
        for (CoreCatalogAddon addon : node.getAddons()) {
            if (addon instanceof CompatGregtechAddons.EnergyHatch eh) return clampDynamoAmperage(node, eh.getAmperage());
        }
        return 16;
    }

    public static void setDynamoAmperage(CoreModelNode node, int amperage) {
        if (node == null) return;
        node.getProperties().set(CompatGregtech.Properties.DYNAMO_AMPERAGE, clampDynamoAmperage(node, amperage));
        node.markOverclockDirty();
    }

    private static boolean supportsLaserDynamo(CoreModelNode node) {
        ResourceLocation icon = node.getMachineIcon();
        if (icon != null && CoreCatalogMultiblocks.supportsLaserHatch(icon, null)) return true;
        Plasma model = Plasma.getModel(node);
        if (model == Plasma.SPT || model == Plasma.NPT) return true;
        var def = icon != null ? CoreCatalogParts.Structures.getStructure(icon) : null;
        return def != null && def.supportsAbility("OUTPUT_LASER");
    }

    private static int clampDynamoAmperage(CoreModelNode node, int amperage) {
        int amps = Math.max(1, amperage);
        if (!supportsLaserDynamo(node)) return Math.min(16, amps);
        return amps == 64 ? 16 : Math.min(4096, amps);
    }

    private static boolean supportsTurbineBoost(CoreModelNode node) {
        return node != null && isTurbine(node) && CoreMods.getAdapterForNode(node).supportsBoosterControl(node);
    }

    public static boolean isLubricantBoost(CoreModelNode node) {
        return supportsTurbineBoost(node) && Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.LUBRICANT_BOOST));
    }

    public static boolean isCoolantBoost(CoreModelNode node) {
        return supportsTurbineBoost(node) && Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.COOLANT_BOOST));
    }

    public static double getTurbineBoostMultiplier(CoreModelNode node) {
        if (node == null || !isTurbine(node)) return 1.0;
        return CoreMods.getAdapterForNode(node) instanceof CompatStarTech ? CompatStarTech.Turbines.getTurbineBoostMultiplier(node) : 1.0;
    }

    /** +10% efficiency per rotor holder tier above the turbine's own tier. */
    public static int getTurbineHolderEfficiencyBonus(CoreModelNode node) {
        if (node == null || !isLargeTurbine(node)) return 0;
        CoreModelTypes.Voltage baseTier = getTurbineBaseTier(node);
        if (baseTier == null) return 0;
        return Math.max(0, (getRotorHolderTier(node).ordinal() - baseTier.ordinal()) * 10);
    }

    /** max(100, rotor efficiency * (100 + holder bonus) / 100), as in GTCEu Modern. */
    public static int getTotalTurbineEfficiency(CoreModelNode node) {
        if (node == null) return 100;
        CoreCatalogAddon r = rotor(node);
        int rEff;
        if (r != null) {
            rEff = r.getRotorEfficiency() > 0 && r.getRotorEfficiency() != 100 ? r.getRotorEfficiency()
                    : r.getDurationMultiplier() > 0 ? (int) Math.round(r.getDurationMultiplier() * 100.0) : r.getRotorEfficiency();
        } else {
            rEff = node.getRotorEfficiency() > 0 ? node.getRotorEfficiency() : 100;
        }
        return Math.max(100, (int) Math.round((double) (rEff * (100 + getTurbineHolderEfficiencyBonus(node))) / 100.0));
    }

    /** Rotor holder throughput: doubles per tier above the turbine's tier, halves per tier below (down to 1/8). */
    private static double holderMaxEUt(CoreModelNode node, CoreModelTypes.Voltage tier, int rotorPower) {
        double baseProd = CoreCatalogMultiblocks.getTurbineBaseProduction(node);
        double baseCap = baseProd;
        if (tier != null) {
            CoreModelTypes.Voltage baseTier = getTurbineBaseTier(node);
            int delta = tier.ordinal() - (baseTier != null ? baseTier.ordinal() : CoreModelTypes.Voltage.EV.ordinal());
            baseCap = delta >= 0 ? baseProd * (1L << delta) : Math.max(baseProd / 8.0, baseProd / (1L << -delta));
        }
        return Math.floor(baseCap * ((rotorPower > 0 ? rotorPower : 100) / 100.0));
    }

    public static void cycleRotorHolderTier(CoreModelNode node, int direction) {
        setRotorHolderTier(node, step(getRotorHolderTier(node), holderMin(getTurbineBaseTier(node)), direction));
    }

    public static void cycleDynamoTier(CoreModelNode node, int direction) {
        setDynamoTier(node, step(getDynamoTier(node), LV, direction)); // the lowest GT dynamo hatch is LV
    }

    public static void cycleDynamoAmperage(CoreModelNode node, int direction) {
        int[] amps = supportsLaserDynamo(node) ? LASER_TURBINE_AMPERAGES : STANDARD_AMPERAGES;
        int cur = getDynamoAmperage(node);
        int idx = IntStream.range(0, amps.length).filter(i -> amps[i] == cur).findFirst().orElse(0);
        setDynamoAmperage(node, amps[Math.floorMod(idx + direction, amps.length)]);
    }

    /** Dynamo hatch capacity: voltage times amps. */
    public static double getDynamoMaxCapacity(CoreModelNode node) {
        if (node == null) return Double.MAX_VALUE;
        return (double) getDynamoTier(node).getVoltage() * getDynamoAmperage(node);
    }

    /** Generator ceiling: the smaller of rotor holder and dynamo capacity. */
    public static double getGeneratorMaxEUt(CoreModelNode node) {
        if (node == null || !node.isGenerator() || !isLargeTurbine(node)) return Double.MAX_VALUE;
        return Math.min(getRotorHolderCapacity(node), getDynamoMaxCapacity(node));
    }

    /** Rotor holder capacity with the fitted rotor's power, ignoring the dynamo. */
    public static double getRotorHolderCapacity(CoreModelNode node) {
        if (node == null || !isLargeTurbine(node)) return Double.MAX_VALUE;
        String rName = node.getRotorName();
        int rPower = node.getRotorPower();
        int power = rPower > 0 ? rPower : isNamedRotor(rName) ? Rotors.getRotorStats(rName).power() : 100;
        CoreCatalogAddon r = rotor(node);
        if (r != null && r.getRotorPower() > 0) power = r.getRotorPower();
        return holderMaxEUt(node, getRotorHolderTier(node), power);
    }

    /** The dynamo, not the rotor holder, limits output. */
    public static boolean isDynamoBottleneck(CoreModelNode node) {
        return node != null && isLargeTurbine(node) && getDynamoMaxCapacity(node) < getRotorHolderCapacity(node);
    }

    /** Parallel the rotor holder alone would allow. */
    public static int getRotorHolderMaxParallel(CoreModelNode node) {
        if (node == null || !isLargeTurbine(node)) return 1;
        double holderCap = getRotorHolderCapacity(node);
        double recipeEUt = Math.abs(node.getBaseEUt());
        if (recipeEUt <= 0.0 || holderCap >= Double.MAX_VALUE) return Math.max(1, node.getParallel());
        return (int) Math.max(1, Math.ceil(holderCap / recipeEUt));
    }

    public static int getEffectiveTurbineParallel(CoreModelNode node) {
        if (node == null) return 1;
        if (!isLargeTurbine(node) || !hasRotorAddon(node)) return Math.max(1, node.getParallel());
        double cap = getGeneratorMaxEUt(node);
        double recipeEUt = Math.abs(node.getBaseEUt());
        if (recipeEUt <= 0 || cap >= Double.MAX_VALUE) return Math.max(1, node.getParallel());
        return Math.max((int) Math.max(1, Math.ceil(cap / recipeEUt)), node.getParallel());
    }

    /** Sets the parallel that fills the generator ceiling. */
    public static void autoCalculateTurbineParallel(CoreModelNode node) {
        if (node == null) return;
        if (!node.isGenerator() || !isLargeTurbine(node)) {
            node.setParallel(1);
            return;
        }
        double recipeEUt = Math.abs(node.getBaseEUt());
        double cap = getGeneratorMaxEUt(node);
        if (recipeEUt <= 0 || cap <= 0.0 || cap >= Double.MAX_VALUE) return;
        node.setParallel((int) Math.max(1, Math.ceil(cap / recipeEUt)));
        CoreMods.getAdapterForNode(node).syncBoosterInputs(node);
    }

    /** Rotor damage per second: 20 at full rotor holder load. */
    public static double calculateRotorWearPerSecond(CoreModelNode node) {
        if (node == null || !node.isGenerator() || !isLargeTurbine(node) || !hasRotorAddon(node)) return 0.0;
        double capHolder = holderMaxEUt(node, getRotorHolderTier(node), node.getRotorPower());
        if (capHolder <= 0) return 0.0;
        return 20.0 * Math.min(1.0, CompatGregtechPower.computeSingleMachinePower(node) / capHolder);
    }

    public static double calculateRotorLifespanHours(CoreModelNode node) {
        if (node == null) return Double.POSITIVE_INFINITY;
        double durability = Rotors.getRotorStats(node.getRotorName()).durability();
        if (durability <= 0) durability = 100_000.0;
        double wearPerSec = calculateRotorWearPerSecond(node);
        return wearPerSec <= 0.0 ? Double.POSITIVE_INFINITY : durability / (wearPerSec * 3600.0);
    }

    /** Rotors used up per hour by all machines of the node. */
    public static double calculateRotorReplacementRatePerHour(CoreModelNode node) {
        if (node == null) return 0.0;
        double lifespanHours = calculateRotorLifespanHours(node);
        if (lifespanHours <= 0.0 || Double.isInfinite(lifespanHours)) return 0.0;
        return (1.0 / lifespanHours) * node.getMachineCount();
    }

    /** A connected input of the turbine gets less than it needs. */
    public static boolean hasTurbineFlowDeficit(CoreModelNode node, CoreModelGraph graph) {
        if (node == null || graph == null || !isTurbine(node)) return false;
        return IntStream.range(0, node.getInputs().size()).mapToObj(i -> graph.getInputPortStats(node, i))
                .anyMatch(s -> s != null && s.isConnected() && s.isNominalDeficit());
    }

    /** Turbine rotors, read from GregTech by reflection (GregTech is not on the compile path). */
    public static class Rotors {

        private static final Map<String, RotorStats> STATS_CACHE = new ConcurrentHashMap<>();

        private static final Class<?> MATERIAL_CLS = cls("com.gregtechceu.gtceu.api.data.chemical.material.Material");
        private static final Class<?> PROPERTY_KEY_CLS = cls("com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey");
        private static final Class<?> BEHAVIOUR_CLS = cls("com.gregtechceu.gtceu.common.item.TurbineRotorBehaviour");
        private static final Method GET_BEHAVIOUR = method(BEHAVIOUR_CLS, "getBehaviour", ItemStack.class);
        private static final Method GET_EFFICIENCY = method(BEHAVIOUR_CLS, "getRotorEfficiency", ItemStack.class);
        private static final Method GET_POWER = method(BEHAVIOUR_CLS, "getRotorPower", ItemStack.class);
        private static final Method GET_DURABILITY = method(BEHAVIOUR_CLS, "getPartMaxDurability", ItemStack.class);
        private static final Method SET_PART_MATERIAL = method(BEHAVIOUR_CLS, "setPartMaterial", ItemStack.class, MATERIAL_CLS);
        private static final Field MATERIALS_REGISTRY = field(cls("com.gregtechceu.gtceu.api.registry.GTRegistries"), "MATERIALS");
        private static final Field ROTOR_KEY = field(PROPERTY_KEY_CLS, "ROTOR");
        private static final Method HAS_PROPERTY = method(MATERIAL_CLS, "hasProperty", PROPERTY_KEY_CLS);
        private static final Method GET_PROPERTY = method(MATERIAL_CLS, "getProperty", PROPERTY_KEY_CLS);
        private static final Method GET_NAME = method(MATERIAL_CLS, "getName");
        private static final Method GET_LOCALIZED_NAME = method(MATERIAL_CLS, "getLocalizedName");

        private static Class<?> cls(String name) {
            try {
                return Class.forName(name, false, Rotors.class.getClassLoader());
            } catch (ReflectiveOperationException | LinkageError e) {
                return null;
            }
        }

        private static Method method(Class<?> owner, String name, Class<?>... params) {
            if (owner == null || Arrays.asList(params).contains(null)) return null;
            try {
                return owner.getMethod(name, params);
            } catch (ReflectiveOperationException | LinkageError e) {
                return null;
            }
        }

        private static Field field(Class<?> owner, String name) {
            try {
                return owner == null ? null : owner.getField(name);
            } catch (ReflectiveOperationException | LinkageError e) {
                return null;
            }
        }

        public record RotorStats(int efficiency, int power, double durability) {
            public static final RotorStats DEFAULT = new RotorStats(100, 100, 1600.0);
        }

        /** Stats for a rotor material or id such as "gtceu:rotor_titanium"; the default when unknown. */
        static RotorStats getRotorStats(String rotorIdentifier) {
            if (rotorIdentifier == null || rotorIdentifier.isEmpty()) return RotorStats.DEFAULT;
            String key = rotorIdentifier.toLowerCase().trim();
            key = key.startsWith("gtceu:rotor_") ? key.substring(12) : key.startsWith("gtceu:") ? key.substring(6) : key;
            RotorStats stats = STATS_CACHE.computeIfAbsent(key, Rotors::computeRotorStats);
            return stats != null ? stats : RotorStats.DEFAULT;
        }

        private static RotorStats getRotorStats(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return null;
            RotorStats stats = behaviourStats(stack, true);
            if (stats != null) return stats;
            String mat = materialOf(stack);
            if (mat == null || mat.isEmpty()) return null;
            stats = getRotorStats(mat);
            return stats.efficiency() > 0 ? stats : null;
        }

        private static String materialOf(ItemStack stack) {
            return stack.hasTag() && stack.getTag().contains("GT.PartStats") ? stack.getTag().getCompound("GT.PartStats").getString("Material") : null;
        }

        private static void tagMaterial(ItemStack stack, String matName) {
            CompoundTag partStats = new CompoundTag();
            partStats.putString("Material", matName.contains(":") ? matName : "gtceu:" + matName);
            stack.getOrCreateTag().put("GT.PartStats", partStats);
        }

        /** Stats GregTech's rotor behaviour reports for the stack. Without powerRequired a missing power counts as 100. */
        private static RotorStats behaviourStats(ItemStack stack, boolean powerRequired) {
            if (GET_BEHAVIOUR == null || GET_EFFICIENCY == null || GET_POWER == null || GET_DURABILITY == null) return null;
            try {
                Object behaviour = GET_BEHAVIOUR.invoke(null, stack);
                if (behaviour == null) return null;
                int eff = GET_EFFICIENCY.invoke(behaviour, stack) instanceof Number n && n.intValue() > 0 ? n.intValue() : 0;
                int power = GET_POWER.invoke(behaviour, stack) instanceof Number n && n.intValue() > 0 ? n.intValue() : 0;
                double dur = GET_DURABILITY.invoke(behaviour, stack) instanceof Number n && n.doubleValue() > 0 ? n.doubleValue() : 1600.0;
                if (eff <= 0 || (powerRequired && power <= 0)) return null;
                return new RotorStats(eff, power > 0 ? power : 100, dur);
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }

        private static RotorStats computeRotorStats(String matName) {
            Item rotorItem = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gtceu:turbine_rotor"));
            if (rotorItem != null) {
                ItemStack stack = new ItemStack(rotorItem);
                tagMaterial(stack, matName);
                RotorStats stats = behaviourStats(stack, false);
                if (stats != null) return stats;
            }
            return queryFromMaterialRegistry(matName);
        }

        /** Finds the material through any one-argument lookup method of GregTech's material registry. */
        private static RotorStats queryFromMaterialRegistry(String matName) {
            if (MATERIALS_REGISTRY == null || PROPERTY_KEY_CLS == null || ROTOR_KEY == null) return null;
            try {
                Object rotorKey = ROTOR_KEY.get(null);
                Object registry = MATERIALS_REGISTRY.get(null);
                if (registry == null) return null;
                for (Method m : registry.getClass().getMethods()) {
                    Class<?>[] p = m.getParameterTypes();
                    if (p.length != 1 || (p[0] != ResourceLocation.class && p[0] != String.class)) continue;
                    try {
                        Object param = p[0] == String.class ? matName : ResourceLocation.tryParse(matName.contains(":") ? matName : "gtceu:" + matName);
                        m.setAccessible(true);
                        Object mat = m.invoke(registry, param);
                        if (mat == null) continue;
                        Method getProp = GET_PROPERTY != null ? GET_PROPERTY : mat.getClass().getMethod("getProperty", PROPERTY_KEY_CLS);
                        getProp.setAccessible(true);
                        Object prop = getProp.invoke(mat, rotorKey);
                        RotorStats stats = prop != null ? propertyStats(prop) : null;
                        if (stats != null) return stats;
                    } catch (ReflectiveOperationException | LinkageError ignored) {}
                }
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            return null;
        }

        /** Reads a GregTech RotorProperty; efficiency and power may be fractions or percents. */
        private static RotorStats propertyStats(Object prop) {
            if (prop == null) return null;
            try {
                double ev = invokeNumber(prop, "getEfficiency");
                double pv = invokeNumber(prop, "getPower");
                double dv = invokeNumber(prop, "getDurability");
                int eff = ev <= 10.0 ? (int) Math.round(ev * 100.0) : ev <= 1000.0 ? (int) Math.round(ev) : (int) Math.round(ev / 100.0);
                int power = pv <= 10.0 ? (int) Math.round(pv * 100.0) : (int) Math.round(pv);
                return new RotorStats(eff > 0 ? eff : 100, power > 0 ? power : 100, dv > 0 ? dv : 1600.0);
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }

        private static double invokeNumber(Object target, String name) throws ReflectiveOperationException {
            Method m = target.getClass().getMethod(name);
            m.setAccessible(true);
            return ((Number) m.invoke(target)).doubleValue();
        }

        public static CompatGregtechAddons.Rotor parseTurbineRotor(ItemStack stack, ResourceLocation id) {
            if (stack == null || stack.isEmpty()) return null;
            String mat = materialOf(stack);
            String cleanMatName = mat != null && mat.contains(":") ? mat.substring(mat.indexOf(':') + 1) : mat;
            RotorStats stats = getRotorStats(stack);
            if (stats == null || stats.efficiency() <= 0) return null;

            String addonId = cleanMatName != null && !cleanMatName.isEmpty() ? "gtceu:rotor_" + cleanMatName : id.toString();
            int eff = stats.efficiency();
            String name = stack.getHoverName().getString();
            if ((name.isEmpty() || name.contains("%s") || name.contains("item.")) && cleanMatName != null) {
                name = formatMatName(cleanMatName) + " Turbine Rotor";
            }
            String desc = Component.translatable("gui.gtcalcboard.addon.turbine_efficiency_desc", String.valueOf(eff)).getString();
            CompatGregtechAddons.Rotor addon = new CompatGregtechAddons.Rotor(addonId, name.isEmpty() ? id.toString() : name, desc, id, eff,
                    stats.power() > 0 ? stats.power() : 100, stats.durability() > 0 ? stats.durability() : 1600.0);
            addon.setItemStackSample(stack);
            addon.setDiscoverySource("GTCEu TurbineRotorBehaviour API [" + id + "]");
            return addon;
        }

        public static void discoverGTCEuRotors(List<CoreCatalogAddon> list) {
            discoverRotorsFromMaterials(list);
            for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
                Collection<ItemStack> items = tab.getDisplayItems();
                if (items == null) continue;
                for (ItemStack s : items) {
                    if (s == null || s.isEmpty()) continue;
                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.getItem());
                    if (id == null || !id.getPath().equals("turbine_rotor")) continue;
                    CompatGregtechAddons.Rotor rotor = parseTurbineRotor(s, id);
                    if (rotor != null && list.stream().noneMatch(a -> a.getId().equals(rotor.getId()))) list.add(rotor);
                }
            }
        }

        private static void discoverRotorsFromMaterials(List<CoreCatalogAddon> list) {
            if (ROTOR_KEY == null || HAS_PROPERTY == null || GET_NAME == null) return;
            try {
                Item rotorItem = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gtceu:turbine_rotor"));
                Object rotorKey = ROTOR_KEY.get(null);
                Set<Object> materials = new LinkedHashSet<>();
                Object registry = MATERIALS_REGISTRY != null && MATERIAL_CLS != null ? MATERIALS_REGISTRY.get(null) : null;
                Iterable<?> all = registry != null ? CoreCatalogMultiblocks.getRegistryIterable(registry) : null;
                if (all != null) {
                    for (Object mat : all) if (MATERIAL_CLS.isInstance(mat)) materials.add(mat);
                }
                String pattern = Component.translatable("item.gtceu.turbine_rotor").getString();
                if (pattern.isEmpty() || pattern.contains("item.")) pattern = "%s Turbine Rotor";
                else if (!pattern.contains("%s")) pattern = "%s " + pattern;
                for (Object mat : materials) addMaterialRotor(mat, rotorItem, rotorKey, pattern, list);
            } catch (ReflectiveOperationException ignored) {}
        }

        private static void addMaterialRotor(Object mat, Item rotorItem, Object rotorKey, String pattern, List<CoreCatalogAddon> list) {
            try {
                Boolean hasRotor = (Boolean) HAS_PROPERTY.invoke(mat, rotorKey);
                Object prop = GET_PROPERTY != null ? GET_PROPERTY.invoke(mat, rotorKey) : null;
                if (!Boolean.TRUE.equals(hasRotor) && prop == null) return;
                String matName = (String) GET_NAME.invoke(mat);
                if (matName == null || matName.isEmpty()) return;
                String clean = matName.contains(":") ? matName.substring(matName.indexOf(':') + 1) : matName;
                if (Stream.of("standard", "none", "dummy").anyMatch(clean::equalsIgnoreCase)) return;

                ItemStack stack = rotorStack(rotorItem, mat, matName);
                RotorStats stats = stack.isEmpty() ? null : behaviourStats(stack, true);
                if (stats == null) stats = propertyStats(prop);
                if (stats == null || stats.efficiency() <= 0) return;

                String matDisplay = formatMatName(clean);
                if (GET_LOCALIZED_NAME != null) {
                    try {
                        if (GET_LOCALIZED_NAME.invoke(mat) instanceof Component c) matDisplay = c.getString();
                    } catch (ReflectiveOperationException ignored) {}
                }
                String desc = Component.translatable("gui.gtcalcboard.addon.turbine_efficiency_desc", String.valueOf(stats.efficiency())).getString();
                CompatGregtechAddons.Rotor rotor = new CompatGregtechAddons.Rotor("gtceu:rotor_" + clean, String.format(pattern, matDisplay), desc,
                        ResourceLocation.tryParse("gtceu:turbine_rotor"), stats.efficiency(), stats.power(), stats.durability());
                if (!stack.isEmpty()) rotor.setItemStackSample(stack);
                rotor.setDiscoverySource("GTCEu Material Rotor Registry [" + clean + "]");
                if (list.stream().noneMatch(a -> a.getId().equals(rotor.getId()) || a.getName().equalsIgnoreCase(rotor.getName()))) list.add(rotor);
            } catch (ReflectiveOperationException ignored) {}
        }

        private static ItemStack rotorStack(Item rotorItem, Object mat, String matName) {
            if (rotorItem == null) return ItemStack.EMPTY;
            ItemStack stack = new ItemStack(rotorItem);
            if (GET_BEHAVIOUR != null && SET_PART_MATERIAL != null) {
                try {
                    Object behaviour = GET_BEHAVIOUR.invoke(null, stack);
                    if (behaviour != null) SET_PART_MATERIAL.invoke(behaviour, stack, mat);
                } catch (ReflectiveOperationException ignored) {}
            }
            if (materialOf(stack) == null) tagMaterial(stack, matName);
            return stack;
        }

        /** "stainless_steel" to "Stainless Steel". */
        private static String formatMatName(String name) {
            return Arrays.stream(name.split("_")).filter(p -> !p.isEmpty())
                    .map(p -> Character.toUpperCase(p.charAt(0)) + p.substring(1)).collect(Collectors.joining(" ")).trim();
        }
    }

    /** Plasma turbine models: GTCEu's Large Plasma Turbine and Star Technology's Supreme and Nyinsane ones. */
    public enum Plasma {
        LPT(Set.of(
                ResourceLocation.tryParse("gtceu:large_plasma_turbine"),
                ResourceLocation.tryParse("gtceu:plasma_large_turbine"),
                ResourceLocation.tryParse("gtceu:plasma_generator"),
                ResourceLocation.tryParse("gtceu:plasma_generator_fuels"),
                ResourceLocation.tryParse("gtceu:plasma_turbine"))),
        SPT(Set.of(
                ResourceLocation.tryParse("gtceu:supreme_plasma_turbine"),
                ResourceLocation.tryParse("start_core:supreme_plasma_turbine"),
                ResourceLocation.tryParse("gtceu_start:supreme_plasma_turbine"))),
        NPT(Set.of(
                ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine"),
                ResourceLocation.tryParse("start_core:nyinsane_plasma_turbine"),
                ResourceLocation.tryParse("gtceu_start:nyinsane_plasma_turbine")));

        private final Set<ResourceLocation> matchingIcons;

        Plasma(Set<ResourceLocation> matchingIcons) {
            this.matchingIcons = matchingIcons;
        }

        public static Plasma getModel(CoreModelNode node) {
            ResourceLocation icon = node == null ? null : node.getMachineIcon();
            return Stream.of(values()).filter(m -> icon != null && m.matchingIcons.contains(icon)).findFirst().orElse(LPT);
        }

        private static final Set<ResourceLocation> PLASMA_CATEGORIES = Set.of(
                ResourceLocation.tryParse("gtceu:plasma_generator"),
                ResourceLocation.tryParse("gtceu:plasma_turbine"),
                ResourceLocation.tryParse("start_core:plasma_generator"),
                ResourceLocation.tryParse("start_core:plasma_turbine"));

        public static boolean isPlasmaTurbine(CoreModelNode node) {
            if (node == null) return false;
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null && PLASMA_CATEGORIES.contains(catId)) return true;
            return Stream.concat(Stream.of(node.getMachineIcon()), node.getAvailableWorkstations().stream())
                    .anyMatch(ws -> ws != null && Stream.of(values()).anyMatch(m -> m.matchingIcons.contains(ws)));
        }
    }

    /** Entry points other files call as CompatGregtechTurbines.Physics.*. */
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

        public static void autoCalculateTurbineParallel(CoreModelNode node) {
            CompatGregtechTurbines.autoCalculateTurbineParallel(node);
        }

        private static ResourceLocation defaultWorkstation(CoreModelNode node) {
            if (node.getRecipeCategoryId() == null) return null;
            var cap = CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
            return cap != null ? cap.defaultWorkstation() : null;
        }

        /** Points the machine icon at the multiblock (large turbines) or the tier's single block. */
        public static void syncTurbineMachineIcon(CoreModelNode node) {
            if (node == null || !node.isTurbine()) return;
            boolean hasRotor = CompatGregtechTurbines.hasRotorAddon(node);
            if (node.isMultiblock() || hasRotor) {
                if (hasRotor && !node.isMultiblock()) node.setMultiblock(true);
                ResourceLocation ws = node.getMultiblockWorkstation() != null ? node.getMultiblockWorkstation() : defaultWorkstation(node);
                if (ws != null) node.setMachineIcon(ws);
                return;
            }
            CoreModelTypes.Voltage tier = node.getTargetTier() != null ? node.getTargetTier() : LV;
            ResourceLocation tierWs = CoreModelNodeLogic.Workstations.getWorkstationForTier(node, tier);
            if (tierWs != null) {
                node.setMachineIcon(tierWs);
                return;
            }
            ResourceLocation def = defaultWorkstation(node);
            if (def == null) return;
            String baseName = def.getPath().replace("large_", "").replace("_large", "");
            ResourceLocation synthId = ResourceLocation.tryParse("gtceu:" + tier.name().toLowerCase(Locale.ROOT) + "_" + baseName);
            node.setMachineIcon(synthId != null && ForgeRegistries.ITEMS.containsKey(synthId) ? synthId : def);
        }
    }
}
