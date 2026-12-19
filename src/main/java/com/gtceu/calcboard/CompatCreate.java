package com.gtceu.calcboard;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.BiFunction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import com.gtceu.calcboard.CoreUtil.Reflect;
import net.minecraft.core.*;
import net.minecraft.resources.*;

/** Create (and Create Crafts & Additions): kinetic generators, processing machines, steam boilers and sequenced assembly. */
public class CompatCreate extends Compat.KineticAdapter implements CoreMods.HardwareAddons, CoreMods.PartsProvider {

    public static final String MOD_ID = "create";
    public static final String MOD_ID_ADDITION = "createaddition";

    private static final ResourceLocation ITEM_FLUID_TANK = ResourceLocation.tryParse("create:fluid_tank");
    private static final ResourceLocation ITEM_STEAM_ENGINE = ResourceLocation.tryParse("create:steam_engine");
    private static final ResourceLocation ITEM_BLAZE_BURNER = ResourceLocation.tryParse("create:blaze_burner");

    static {
        Properties.init();
        CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.HEATER, (id, name, desc, icon, tag) -> {
            int heat = tag != null && tag.contains("heatLevel") ? tag.getInt("heatLevel")
                    : "create:blaze_burner_superheated".equals(id) ? 2 : 1;
            return new HeaterAddon(id, name, desc, icon, heat);
        });
    }

    @Override
    public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
        return Set.of(
                CoreMods.EnergySimulation.class,
                CoreMods.CompoundRecipes.class,
                CoreMods.CapabilityMatrixProvider.class,
                CoreMods.HardwareAddons.class,
                CoreMods.PartsProvider.class);
    }

    @Override
    public String getModId() { return MOD_ID; }

    @Override
    public int getPriority() { return 90; }

    @Override
    public boolean isLoaded() { return Compat.anyModLoaded(true, MOD_ID, MOD_ID_ADDITION); }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        String ns = categoryId.getNamespace();
        // New Age and Diesel Generators have their own adapters.
        if (ns.equals("create_new_age") || ns.equals("createdieselgenerators")) return false;
        return CoreUtil.ModCompat.isCreateFamilyNamespace(ns)
                || ("gtcalcboard".equals(ns) && "kinetic_generation".equals(categoryId.getPath()));
    }

    @Override
    public void initialize() { CoreModelProps.Extractors.register(new RpmExtractor()); }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        if (node.getMachineIcon() != null && "createdieselgenerators".equals(node.getMachineIcon().getNamespace())) return false;
        if (node.getRecipeCategoryId() != null && "createdieselgenerators".equals(node.getRecipeCategoryId().getNamespace())) return false;
        return CoreUtil.ModCompat.isCreateMachine(node);
    }

    @Override
    public boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
        return Recipes.adaptRecipeDetails(emiRecipe, backingRecipe, details);
    }

    @Override
    public CoreModelRecipe.CompoundBuilder.CompoundCluster buildCompoundRecipe(Object recipeObj, Object backingRecipe,
            ResourceLocation preferredWorkstation, double startX, double startY) {
        String machineName = preferredWorkstation != null ? CoreUtil.RecipeConversion.formatName(preferredWorkstation.getPath()) : "Sequenced Assembly";
        return Sequenced.buildCompoundCluster(backingRecipe, machineName, preferredWorkstation, CoreModelTypes.Voltage.ULV, startX, startY);
    }

    @Override
    public List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
        return Properties.isCreateBoiler(node) ? List.of(CoreCatalogAddon.Category.HEATER, CoreCatalogAddon.Category.CUSTOM) : List.of();
    }

    /** A blaze burner addon for the steam boiler: heated (1 heat) or superheated (2 heat). */
    static HeaterAddon newHeater(boolean superheated) {
        String key = superheated ? "create_superheated_heater" : "create_heater";
        return new HeaterAddon(superheated ? "create:blaze_burner_superheated" : "create:blaze_burner_heated",
                "gui.gtcalcboard.addon." + key, "gui.gtcalcboard.addon." + key + "_desc", ITEM_BLAZE_BURNER, superheated ? 2 : 1);
    }

    @Override
    public void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
        collector.add(newHeater(false));
        collector.add(newHeater(true));
    }

    @Override
    public boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        if (!isAddonCompatible(node, addon)) return false;
        if (!(addon instanceof HeaterAddon heater)) return true;
        long currentBurners = node.getAddons().stream().filter(a -> a instanceof HeaterAddon).count();
        return currentBurners < 9 && Properties.calculateTotalHeatFromAddons(node) + heater.heatLevel <= 18;
    }

    @Override
    public void onAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
        if (node == null || addon == null) return;
        node.getAddons().add(addon);
        onAddonRemoved(node, addon);
    }

    /** Sets the boiler heat from its burners. */
    @Override
    public void onAddonRemoved(CoreModelNode node, CoreCatalogAddon addon) {
        if (node == null || addon == null) return;
        Properties.setBoilerHeat(node, Properties.calculateTotalHeatFromAddons(node));
        node.markOverclockDirty();
    }

    public static CoreModelNode createKineticGeneratorNode(ItemStack stack) {
        CoreModelNode node = Recipes.createKineticGeneratorNode(stack);
        if (node == null) node = CompatNewAge.Recipes.createKineticGeneratorNode(stack);
        if (node == null && stack != null && !stack.isEmpty()) {
            node = CompatCreate.Diesel.Recipes.createKineticGeneratorNode(ForgeRegistries.ITEMS.getKey(stack.getItem()), stack.getHoverName().getString());
        }
        return node;
    }

    @Override
    public void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) { Recipes.collectNativeCatalogRecipes(collector); }

    @Override
    public void populateExtraBOMParts(CoreModelNode node, List<CoreCatalogParts.StructurePart> parts) {
        if (!Properties.isCreateBoiler(node)) return;

        int sizeBlocks = node.properties.get(Properties.BOILER_SIZE_BLOCKS);
        if (sizeBlocks > 0) {
            parts.add(new CoreCatalogParts.StructurePart(ITEM_FLUID_TANK, CoreCatalogParts.Names.resolve(ITEM_FLUID_TANK, "Fluid Tank"),
                    sizeBlocks, CoreCatalogParts.Category.CASING));
        }

        int requiredEngines = node.properties.get(Properties.BOILER_LEVEL);
        if (requiredEngines <= 1) return;
        for (int i = 0; i < parts.size(); i++) {
            CoreCatalogParts.StructurePart p = parts.get(i);
            if (p.category() == CoreCatalogParts.Category.CONTROLLER && Objects.equals(p.itemId(), node.getMachineIcon())) {
                parts.set(i, new CoreCatalogParts.StructurePart(p.itemId(), p.displayName(), requiredEngines, p.category()));
                return;
            }
        }
    }

    @Override
    public CoreCatalogParts.Category classifyBOMPart(ResourceLocation itemId) {
        if (ITEM_FLUID_TANK.equals(itemId)) return CoreCatalogParts.Category.CASING;
        if (ITEM_STEAM_ENGINE.equals(itemId)) return CoreCatalogParts.Category.CONTROLLER;
        return null;
    }

    @Override
    public void onDetach(CoreModelNode node) {
        if (node == null) return;
        for (var key : List.of(Properties.IS_CREATE_BOILER, Properties.BOILER_HEAT_LEVEL, Properties.BOILER_SIZE_BLOCKS,
                Properties.BOILER_WATER_MB_TICK, Properties.BOILER_LEVEL)) {
            node.properties.remove(key);
        }
    }

    /** Create's saved node settings: RPM, steam boiler and windmill. The key names are saved in boards. */
    public static final class Properties {

        public static final CoreModelProps.Key<Integer> KINETIC_RPM = CoreModelProps.register(CoreModelProps.Key.ofInt("kinetic_rpm", 32));
        public static final CoreModelProps.Key<Integer> BASE_GENERATOR_RPM = CoreModelProps.register(CoreModelProps.Key.ofInt("base_generator_rpm", 0));
        public static final CoreModelProps.Key<Integer> BOILER_SIZE_BLOCKS = CoreModelProps.register(CoreModelProps.Key.ofInt("create_boiler_size_blocks", 72));
        public static final CoreModelProps.Key<Integer> BOILER_HEAT_LEVEL = CoreModelProps.register(CoreModelProps.Key.ofInt("create_boiler_heat_level", 0));
        public static final CoreModelProps.Key<Integer> BOILER_WATER_MB_TICK = CoreModelProps.register(CoreModelProps.Key.ofInt("create_boiler_water_mbt", 180));
        public static final CoreModelProps.Key<Integer> BOILER_LEVEL = CoreModelProps.register(CoreModelProps.Key.ofInt("create_boiler_level", 0));
        public static final CoreModelProps.Key<Boolean> BOILER_WATER_MODE = CoreModelProps.register(CoreModelProps.Key.ofBoolean("create_boiler_water_mode", true));
        public static final CoreModelProps.Key<Boolean> IS_CREATE_BOILER = CoreModelProps.register(CoreModelProps.Key.ofBoolean("is_create_boiler", false));
        public static final CoreModelProps.Key<Integer> WINDMILL_SAILS = CoreModelProps.register(CoreModelProps.Key.ofInt("windmill_sails", 8));

        public enum BoilerBottleneck { NONE, SIZE, WATER, HEAT, INACTIVE }

        private static final int[] STANDARD_RPMS = {4, 8, 16, 32, 64, 128, 256};

        private Properties() {}

        /** Loading the class registers the keys. */
        public static void init() {}

        public static boolean isCreateBoiler(CoreModelNode node) {
            if (node == null || !node.isGenerator() || node.getEnergyType() != CoreModelTypes.Energy.KINETIC_SU) return false;
            return Boolean.TRUE.equals(node.properties.get(IS_CREATE_BOILER)) || Stress.isSteamEngine(Stress.findBlock(node.getMachineIcon()));
        }

        public static int getSizeLevel(int sizeBlocks) { return Math.max(0, Math.min(18, sizeBlocks / 4)); }

        private static int getWaterLevel(int waterMbTick) { return Math.max(0, Math.min(18, waterMbTick / 10)); }

        /** The boiler level: -1 when too small or dry, 0 when unheated (passive). */
        public static int calculateEffectiveLevel(int sizeBlocks, int heatLevel, int waterMbTick) {
            int sizeLvl = getSizeLevel(sizeBlocks);
            int waterLvl = getWaterLevel(waterMbTick);
            if (sizeLvl < 1 || waterLvl < 1) return -1;
            if (heatLevel <= 0) return 0;
            return Math.min(sizeLvl, Math.min(waterLvl, heatLevel));
        }

        public static BoilerBottleneck getBottleneck(int sizeBlocks, int heatLevel, int waterMbTick) {
            int eff = calculateEffectiveLevel(sizeBlocks, heatLevel, waterMbTick);
            if (eff < 0) return BoilerBottleneck.INACTIVE;
            if (eff == 0) return BoilerBottleneck.NONE;
            int sizeLvl = getSizeLevel(sizeBlocks);
            int waterLvl = getWaterLevel(waterMbTick);
            if (sizeLvl == eff && (waterLvl > eff || heatLevel > eff)) return BoilerBottleneck.SIZE;
            if (waterLvl == eff && (sizeLvl > eff || heatLevel > eff)) return BoilerBottleneck.WATER;
            if (heatLevel == eff && (sizeLvl > eff || waterLvl > eff)) return BoilerBottleneck.HEAT;
            return BoilerBottleneck.NONE;
        }

        private static void recalculateAndApplyBoiler(CoreModelNode node) {
            int eff = calculateEffectiveLevel(node.properties.get(BOILER_SIZE_BLOCKS),
                    node.properties.get(BOILER_HEAT_LEVEL), node.properties.get(BOILER_WATER_MB_TICK));
            boolean inactive = eff < 0;
            double totalSu = inactive ? 0.0 : eff == 0 ? 2048.0 : eff * 16384.0;
            int rpm = inactive ? 0 : eff == 0 ? 16 : 64;

            node.properties.set(BOILER_LEVEL, Math.max(0, eff));
            node.setBaseEUt(totalSu);
            node.setRpm(rpm);
            node.properties.set(BASE_GENERATOR_RPM, rpm);

            CoreModelRecipe.Stack su = CoreModelRecipe.Stack.stressUnit(totalSu);
            if (node.outputs.isEmpty()) node.addOutput(su);
            else node.outputs.set(0, su);

            int level = Math.max(0, eff);
            CoreModelRecipe.Stack water = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", level == 0 ? 200.0 : level * 200.0, 1.0);
            if (node.inputs.isEmpty()) node.addInput(water);
            else node.inputs.set(0, water);
        }

        public static void applyBoilerLevel(CoreModelNode node, int level) {
            if (node == null) return;
            int clamped = Math.max(0, Math.min(18, level));
            node.properties.set(BOILER_SIZE_BLOCKS, Math.max(1, clamped) * 4);
            node.properties.set(BOILER_HEAT_LEVEL, clamped);
            node.properties.set(BOILER_WATER_MB_TICK, Math.max(1, clamped) * 10);
            recalculateAndApplyBoiler(node);
        }

        public static void setBoilerSize(CoreModelNode node, int sizeBlocks) {
            node.properties.set(BOILER_SIZE_BLOCKS, Math.max(4, Math.min(72, sizeBlocks)));
            recalculateAndApplyBoiler(node);
        }

        public static void setBoilerHeat(CoreModelNode node, int heatLevel) {
            node.properties.set(BOILER_HEAT_LEVEL, Math.max(0, Math.min(18, heatLevel)));
            recalculateAndApplyBoiler(node);
        }

        public static void setBoilerWater(CoreModelNode node, int waterMbTick) {
            node.properties.set(BOILER_WATER_MB_TICK, Math.max(10, Math.min(180, waterMbTick)));
            recalculateAndApplyBoiler(node);
        }

        /** Steps the boiler level, wrapping between 0 and 18. */
        public static void cycleBoilerLevel(CoreModelNode node, int direction) {
            applyBoilerLevel(node, Math.floorMod(node.properties.get(BOILER_LEVEL) + direction, 19));
        }

        public static int calculateTotalHeatFromAddons(CoreModelNode node) {
            int heat = 0;
            for (CoreCatalogAddon addon : node.getAddons()) {
                if (addon instanceof HeaterAddon heater) heat += heater.heatLevel;
            }
            return Math.min(18, heat);
        }

        /** Moves the RPM to the next standard speed, starting from the nearest one and wrapping around. */
        public static void cycleRpm(CoreModelNode node, int direction) {
            int closestIdx = 3;
            int minDiff = Integer.MAX_VALUE;
            for (int i = 0; i < STANDARD_RPMS.length; i++) {
                int diff = Math.abs(STANDARD_RPMS[i] - node.getRpm());
                if (diff < minDiff) {
                    minDiff = diff;
                    closestIdx = i;
                }
            }
            node.setRpm(STANDARD_RPMS[Math.floorMod(closestIdx + direction, STANDARD_RPMS.length)]);
        }

        public static boolean isWindmill(CoreModelNode node) {
            if (node == null || !node.isGenerator()) return false;
            return node.properties.has(WINDMILL_SAILS)
                    || (node.getMachineIcon() != null && "create".equals(node.getMachineIcon().getNamespace())
                        && "windmill_bearing".equals(node.getMachineIcon().getPath()));
        }

        public static void applyWindmillSails(CoreModelNode node, int sails) {
            int clamped = Math.max(8, Math.min(128, sails));
            node.properties.set(WINDMILL_SAILS, clamped);
            Stress.KineticStats stats = Stress.calculateWindmillStats(clamped);
            node.setRpm(stats.rpm());
            node.properties.set(BASE_GENERATOR_RPM, stats.rpm());
            node.setBaseEUt(stats.totalSu());
            node.outputs.clear();
            node.addOutput(CoreModelRecipe.Stack.stressUnit(stats.totalSu()));
        }
    }

    /** The calculator's own search categories for kinetic sources, engines, motors and alternators. */
    public enum Kinetic {
        SOURCE("kinetic_source"),
        FUEL_ENGINE("fuel_kinetic_engine"),
        MOTOR("electric_motor"),
        ALTERNATOR("kinetic_alternator");

        public final String langKey;
        public final ResourceLocation categoryId;

        Kinetic(String id) {
            this.langKey = "category.gtcalcboard." + id;
            this.categoryId = ResourceLocation.tryParse("gtcalcboard:" + id);
        }
    }

    /** A blaze burner heating a Create steam boiler. */
    public static class HeaterAddon extends CoreCatalogAddon {

        public final int heatLevel;

        public HeaterAddon(String id, String name, String description, ResourceLocation itemIcon, int heatLevel) {
            super(id, name, CoreCatalogAddon.Category.HEATER, description, itemIcon);
            modId = "create";
            this.heatLevel = heatLevel;
        }

        public boolean isSuperheated() { return heatLevel >= 2; }

        @Override
        public CoreCatalogAddon forMachine(CoreModelNode node) {
            HeaterAddon cp = new HeaterAddon(id, getName(), description, itemIcon, heatLevel);
            cp.modId = getModId();
            cp.setItemStackSample(getItemStackSample() != null ? getItemStackSample().copy() : null);
            cp.discoverySource = discoverySource;
            return cp;
        }

        @Override
        public CoreCatalogAddon copy() {
            CoreCatalogAddon cp = forMachine((CoreModelNode) null);
            cp.setDurationMultiplier(durationMultiplier);
            cp.setEutMultiplier(eutMultiplier);
            cp.setParallelMultiplier(parallelMultiplier);
            cp.powerConstant = powerConstant;
            return cp;
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putInt("heatLevel", heatLevel);
            return tag;
        }
    }

    /** Gives Create family recipes a default of 32 RPM. */
    public static class RpmExtractor implements CoreModelProps.Extractor {

        @Override
        public String getModId() { return "create"; }

        @Override
        public boolean matches(Object backingRecipe, ResourceLocation categoryId) {
            return categoryId != null && CoreUtil.ModCompat.isCreateFamilyNamespace(categoryId.getNamespace());
        }

        @Override
        public void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, CoreModelProps.Store store) {
            if (!store.hasById("kinetic_rpm")) {
                store.setById("kinetic_rpm", 32);
            }
        }
    }

    /** Stress capacity, impact and generated RPM, read from Create's API by reflection. */
    public static final class Stress {

        public record KineticStats(double capacityPerRpm, int rpm, double totalSu) {}

        /** Total stress units produced by one Create steam engine. */
        private static final double STEAM_ENGINE_TOTAL_SU = 2048.0;
        private static final int STEAM_ENGINE_RPM = 64;

        private static final Method GET_CAPACITY_METHOD;
        private static final Method GET_IMPACT_METHOD;
        private static final Object RPM_REGISTRY;
        private static final Method REGISTRY_GET_METHOD;
        private static final Method RPM_VALUE_METHOD;
        private static final List<Class<?>> STEAM_ENGINE_CLASSES = new ArrayList<>();

        static {
            Method getCap = null;
            Method getImp = null;
            Object rpmReg = null;
            Method regGet = null;
            Method rpmVal = null;
            try {
                Class<?> bsvClass = Class.forName("com.simibubi.create.api.stress.BlockStressValues");
                getCap = bsvClass.getMethod("getCapacity", Block.class);
                getImp = bsvClass.getMethod("getImpact", Block.class);
                Field rpmField = bsvClass.getField("RPM");
                rpmReg = rpmField.get(null);
                regGet = Class.forName("com.simibubi.create.api.registry.SimpleRegistry").getMethod("get", Object.class);
                rpmVal = Class.forName("com.simibubi.create.api.stress.BlockStressValues$GeneratedRpm").getMethod("value");
            } catch (Throwable ignored) {
            }
            GET_CAPACITY_METHOD = getCap;
            GET_IMPACT_METHOD = getImp;
            RPM_REGISTRY = rpmReg;
            REGISTRY_GET_METHOD = regGet;
            RPM_VALUE_METHOD = rpmVal;

            for (String name : new String[]{
                    "com.simibubi.create.content.kinetics.steamEngine.SteamEngineBlock",
                    "com.teammoeg.steampowered.content.engine.SteamEngineBlock",
                    "com.teammoeg.steampowered.content.engine.SteamEngineFlywheelBlock"}) {
                try {
                    STEAM_ENGINE_CLASSES.add(Class.forName(name));
                } catch (Throwable ignored) {
                }
            }
        }

        private Stress() {}

        @SuppressWarnings("deprecation")
        public static Block findBlock(ResourceLocation id) {
            if (id == null) return null;
            try {
                if (BuiltInRegistries.BLOCK.containsKey(id)) return BuiltInRegistries.BLOCK.get(id);
            } catch (Throwable ignored) {
            }
            return null;
        }

        private static double invokePositive(Method method, Block block, double fallback) {
            if (block == null || method == null) return fallback;
            try {
                double value = (double) method.invoke(null, block);
                return value > 0.0 ? value : fallback;
            } catch (Throwable ignored) {
                return fallback;
            }
        }

        private static double getCapacity(Block block, double fallback) { return invokePositive(GET_CAPACITY_METHOD, block, fallback); }

        public static double getImpact(Block block, double fallback) { return invokePositive(GET_IMPACT_METHOD, block, fallback); }

        private static int getGeneratedRpm(Block block, int fallback) {
            if (block == null || RPM_REGISTRY == null || REGISTRY_GET_METHOD == null || RPM_VALUE_METHOD == null) return fallback;
            try {
                Object rpmObj = REGISTRY_GET_METHOD.invoke(RPM_REGISTRY, block);
                if (rpmObj != null) return (int) RPM_VALUE_METHOD.invoke(rpmObj);
            } catch (Throwable ignored) {
            }
            return fallback;
        }

        private static KineticStats deduceGeneratorStats(ResourceLocation itemId, double fallbackCapacityPerRpm, int fallbackRpm) {
            Block block = findBlock(itemId);
            if (isSteamEngine(block)) {
                return new KineticStats(STEAM_ENGINE_TOTAL_SU / STEAM_ENGINE_RPM, STEAM_ENGINE_RPM, STEAM_ENGINE_TOTAL_SU);
            }
            double cap = getCapacity(block, fallbackCapacityPerRpm);
            int rpm = getGeneratedRpm(block, fallbackRpm);
            return new KineticStats(cap, rpm, cap * rpm);
        }

        private static boolean isSteamEngine(Block block) {
            return block != null && STEAM_ENGINE_CLASSES.stream().anyMatch(cls -> cls.isInstance(block));
        }

        private static KineticStats calculateWindmillStats(int sails) {
            int clampedSails = Math.max(8, Math.min(128, sails));
            int rpm = Math.max(1, Math.min(16, clampedSails / 8));
            double totalSu = clampedSails * 64.0;
            return new KineticStats(totalSu / rpm, rpm, totalSu);
        }
    }

    /** Create recipe details and the kinetic generator nodes. */
    public static class Recipes {

        private record KineticCategorySpec(int defaultDurationTicks, double baseStressAt32Rpm) {}

        /** Matched by "path contains key", in this map's iteration order. */
        private static final Map<String, KineticCategorySpec> CATEGORY_SPEC_MAP = new HashMap<>();
        private static final KineticCategorySpec DEFAULT_SPEC = new KineticCategorySpec(100, 128.0);

        private static void spec(int ticks, double stress, String... paths) {
            for (String p : paths) CATEGORY_SPEC_MAP.put(p, new KineticCategorySpec(ticks, stress));
        }

        static {
            spec(150, 128.0, "splashing", "washing", "haunting", "smoking", "blasting");
            spec(200, 256.0, "pressing", "compacting", "curving");
            spec(100, 512.0, "hammering");
            spec(100, 256.0, "crushing", "rolling", "lathe", "turning", "laser_cutting", "pressurizing");
            spec(100, 64.0, "polishing");
            spec(100, 128.0, "milling", "vibrating", "centrifugation");
        }

        public static boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
            ResourceLocation catId = CoreUtil.ModCompat.isEmiLoaded() ? Compat.EmiCategory.of(emiRecipe) : null;
            if (catId == null || !CoreUtil.ModCompat.isCreateFamilyNamespace(catId.getNamespace())) return false;
            if ("create_new_age".equals(catId.getNamespace())) return false; // New Age has its own adapter
            if ("liquid_burning".equals(catId.getPath())) return false; // the liquid burner makes FE from fuel
            details.energyType = CoreModelTypes.Energy.KINETIC_SU;
            details.tier = CoreModelTypes.Voltage.ULV;

            int duration = backingRecipe == null ? 0 : reflectInt(backingRecipe, "getProcessingDuration", "getProcessingTime", "getDuration");
            String path = catId.getPath().toLowerCase(Locale.ROOT);
            KineticCategorySpec spec = CATEGORY_SPEC_MAP.entrySet().stream()
                    .filter(e -> path.contains(e.getKey())).map(Map.Entry::getValue).findFirst().orElse(DEFAULT_SPEC);
            details.durationTicks = duration > 0 ? duration : spec.defaultDurationTicks();
            details.eut = spec.baseStressAt32Rpm();
            details.extraInputs.add(CoreModelRecipe.Stack.stressUnit(details.eut));
            return true;
        }

        /** The first of these no-argument int methods that works, or 0. */
        private static int reflectInt(Object target, String... methodNames) {
            for (String name : methodNames) {
                try {
                    return (int) target.getClass().getMethod(name).invoke(target);
                } catch (Throwable ignored) {
                }
            }
            return 0;
        }

        public static CoreModelNode createKineticGeneratorNode(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return null;
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
            return itemId == null ? null : createKineticGeneratorNode(itemId, stack.getHoverName().getString());
        }

        /** The item's in-game name, else the fallback, else the id path. */
        public static String getItemDisplayName(ResourceLocation itemId, String fallback) {
            if (itemId != null) {
                try {
                    var item = ForgeRegistries.ITEMS.getValue(itemId);
                    if (item != null && item != Items.AIR) {
                        String name = new ItemStack(item).getHoverName().getString();
                        if (!name.isEmpty()) return name;
                    }
                } catch (Throwable ignored) {}
            }
            return fallback != null ? fallback : (itemId != null ? itemId.getPath() : "");
        }

        private static CoreModelNode buildKineticNode(ResourceLocation itemId, String name, double fallbackCap, int fallbackRpm) {
            Stress.KineticStats stats = Stress.deduceGeneratorStats(itemId, fallbackCap, fallbackRpm);
            return buildDynamicKineticNode(itemId, name, stats.capacityPerRpm(), stats.rpm(), false);
        }

        private static CoreModelNode buildDynamicKineticNode(ResourceLocation itemId, String name, double capPerRpm, int rpm, boolean isSteam) {
            double totalSu = capPerRpm * rpm;
            CoreModelNode node = CoreModelNode.create(name, 20.0, totalSu, CoreModelTypes.Voltage.LV);
            node.setEnergyType(CoreModelTypes.Energy.KINETIC_SU);
            node.setGenerator(true);
            node.setMachineIcon(itemId);
            node.setRecipeCategoryId(ResourceLocation.tryParse("create:kinetic_generation"));
            node.addOutput(CoreModelRecipe.Stack.stressUnit(totalSu));
            if (isSteam) {
                rpm = 16;
                node.properties.set(Properties.IS_CREATE_BOILER, true);
                node.properties.set(Properties.BOILER_LEVEL, 0);
                node.properties.set(Properties.BOILER_WATER_MODE, true);
                node.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 200.0, 1.0));
            }
            node.setRpm(rpm);
            node.properties.set(Properties.BASE_GENERATOR_RPM, rpm);
            return node;
        }

        public static CoreModelNode createKineticGeneratorNode(ResourceLocation itemId, String displayName) {
            if (itemId == null) return null;
            String path = itemId.getPath();
            String namespace = itemId.getNamespace();
            String name = getItemDisplayName(itemId, displayName);

            Block block = Stress.findBlock(itemId);
            if (Stress.isSteamEngine(block)) {
                return buildDynamicKineticNode(itemId, name, Stress.STEAM_ENGINE_TOTAL_SU / Stress.STEAM_ENGINE_RPM, Stress.STEAM_ENGINE_RPM, true);
            }
            if ("create".equals(namespace) && "windmill_bearing".equals(path)) {
                CoreModelNode node = buildDynamicKineticNode(itemId, name, 512.0, 1, false);
                Properties.applyWindmillSails(node, 8);
                return node;
            }
            double cap = Stress.getCapacity(block, 0.0);
            if (cap > 0.0) {
                return buildDynamicKineticNode(itemId, name, cap, Stress.getGeneratedRpm(block, 16), false);
            }

            if (namespace.equals("create")) {
                return switch (path) {
                    case "large_water_wheel" -> buildKineticNode(itemId, name, 128.0, 4);
                    case "water_wheel" -> buildKineticNode(itemId, name, 32.0, 8);
                    case "steam_engine" -> buildDynamicKineticNode(itemId, name, 32.0, 64, true);
                    case "hand_crank" -> buildKineticNode(itemId, name, 16.0, 16);
                    case "creative_motor" -> buildKineticNode(itemId, name, 1024.0, 16);
                    default -> null;
                };
            }
            if (namespace.equals("createaddition")) {
                return switch (path) {
                    case "alternator" -> feNode(itemId, name, 256.0, true, CoreModelRecipe.Stack.stressUnit(256.0));
                    case "electric_motor" -> feNode(itemId, name, 512.0, false, CoreModelRecipe.Stack.stressUnit(1024.0));
                    default -> null;
                };
            }
            return null;
        }

        /** An FE machine from Crafts & Additions: the alternator takes SU, the motor makes it. */
        private static CoreModelNode feNode(ResourceLocation itemId, String name, double eut, boolean generator, CoreModelRecipe.Stack su) {
            CoreModelNode node = CoreModelNode.create(name, 20.0, eut, CoreModelTypes.Voltage.ULV);
            node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
            node.setGenerator(generator);
            node.setMachineIcon(itemId);
            node.setRecipeCategoryId(itemId);
            if (generator) node.addInput(su);
            else node.addOutput(su);
            return node;
        }

        public static void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
            if (!CoreUtil.ModCompat.isCreateLoaded() && !CoreUtil.ModCompat.isCreateAdditionsLoaded()) return;
            BiFunction<ResourceLocation, String, CoreModelNode> factory = Recipes::createKineticGeneratorNode;
            addNativeRecipe(collector, "create", "large_water_wheel", "Large Water Wheel", Kinetic.SOURCE, factory);
            addNativeRecipe(collector, "create", "water_wheel", "Water Wheel", Kinetic.SOURCE, factory);
            addNativeRecipe(collector, "create", "windmill_bearing", "Windmill Bearing", Kinetic.SOURCE, factory);
            addNativeRecipe(collector, "create", "hand_crank", "Hand Crank", Kinetic.SOURCE, factory);
            addNativeRecipe(collector, "create", "creative_motor", "Creative Motor", Kinetic.SOURCE, factory);
            addNativeRecipe(collector, "create", "steam_engine", "Steam Engine", Kinetic.FUEL_ENGINE, factory);
            addNativeRecipe(collector, "createaddition", "alternator", "Alternator", Kinetic.ALTERNATOR, factory);
            addNativeRecipe(collector, "createaddition", "electric_motor", "Electric Motor", Kinetic.MOTOR, factory);
        }

        /**
         * Adds one generator to recipe search. With the real mod loaded, missing or hidden items are skipped and the
         * in-game name is used. Shared by the Create, New Age and Diesel Generators adapters.
         */
        static void addNativeRecipe(List<CoreModelRecipe.Searchable> collector, String modId, String path, String defaultName,
                                    Kinetic category, BiFunction<ResourceLocation, String, CoreModelNode> factory) {
            ResourceLocation itemId = ResourceLocation.tryParse(modId + ":" + path);
            String name = defaultName;
            if (isRealModLoaded(modId)) {
                var item = ForgeRegistries.ITEMS.getValue(itemId);
                if (item == null || item == Items.AIR || CoreCatalog.Crawler.isItemDisabledOrHidden(item, null)) return;
                String hover = new ItemStack(item).getHoverName().getString();
                if (!hover.isEmpty()) name = hover;
            }
            String finalName = name;
            CoreModelNode templateNode = factory.apply(itemId, finalName);
            if (templateNode == null) return;
            collector.add(CoreCatalog.NativeSearch.createRecipe(templateNode, itemId, category.categoryId.toString(),
                    Component.translatable(category.langKey).getString(), () -> factory.apply(itemId, finalName)));
        }

        public static boolean isRealModLoaded(String modId) {
            try {
                var list = ModList.get();
                return list != null && list.isLoaded(modId);
            } catch (Throwable t) {
                return false;
            }
        }
    }

    /** Turns a Create sequenced assembly recipe into a compound of one step per card, read by reflection. */
    public static final class Sequenced {

        private static final String SEQUENCED_RECIPE_CLASS = "com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe";

        private static final Map<ResourceLocation, ResourceLocation> SEQUENCED_STEP_MACHINES = Map.of(
                ResourceLocation.tryParse("create:deploying"), ResourceLocation.tryParse("create:deployer"),
                ResourceLocation.tryParse("create:filling"), ResourceLocation.tryParse("create:spout"),
                ResourceLocation.tryParse("create:pressing"), ResourceLocation.tryParse("create:mechanical_press"),
                ResourceLocation.tryParse("create:cutting"), ResourceLocation.tryParse("create:mechanical_saw"));

        private static final Map<String, ResourceLocation> STEP_CLASS_SIMPLE_NAME_MACHINES = Map.of(
                "DeployerApplicationRecipe", ResourceLocation.tryParse("create:deployer"),
                "FillingRecipe", ResourceLocation.tryParse("create:spout"),
                "PressingRecipe", ResourceLocation.tryParse("create:mechanical_press"),
                "CuttingRecipe", ResourceLocation.tryParse("create:mechanical_saw"));

        private static final ResourceLocation DEFAULT_STEP_MACHINE = ResourceLocation.tryParse("create:deployer");

        private Sequenced() {}

        private static Object call(Object target, String method) throws ReflectiveOperationException {
            return target.getClass().getMethod(method).invoke(target);
        }

        private static Object callOrNull(Object target, String method) {
            try {
                return call(target, method);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static CoreModelRecipe.Stack itemStack(ItemStack st) {
            return CoreModelRecipe.Stack.item(ForgeRegistries.ITEMS.getKey(st.getItem()), st.getHoverName().getString(), st.getCount() > 0 ? st.getCount() : 1);
        }

        public static CoreModelRecipe.CompoundBuilder.CompoundCluster buildCompoundCluster(Object backingRecipe, String defaultMachineName,
                ResourceLocation defaultMachineIcon, CoreModelTypes.Voltage tier, double startX, double startY) {
            if (backingRecipe == null) return null;
            try {
                if (!Class.forName(SEQUENCED_RECIPE_CLASS).isInstance(backingRecipe)) return null;

                int loops = callOrNull(backingRecipe, "getLoops") instanceof Number num && num.intValue() > 0 ? num.intValue() : 1;
                if (!(call(backingRecipe, "getSequence") instanceof List<?> rawSteps) || rawSteps.isEmpty()) return null;
                Ingredient baseIngredient = callOrNull(backingRecipe, "getIngredient") instanceof Ingredient ing ? ing : null;

                List<CoreModelRecipe.Stack> finalOutputs = new ArrayList<>();
                if (callOrNull(backingRecipe, "getResultItem") instanceof ItemStack resStack && !resStack.isEmpty()) {
                    finalOutputs.add(CoreModelRecipe.Stack.item(ForgeRegistries.ITEMS.getKey(resStack.getItem()), resStack.getHoverName().getString(), resStack.getCount()));
                }

                List<CoreModelRecipe.CompoundBuilder.LayerSpec> layers = new ArrayList<>();
                double totalDurationTicks = 0.0;
                double baseSU = 128.0;
                int stepNumber = 1;
                for (int loop = 0; loop < loops; loop++) {
                    for (Object stepObj : rawSteps) {
                        if (stepObj == null) continue;
                        Object subRecipe;
                        try {
                            subRecipe = call(stepObj, "getRecipe");
                        } catch (Throwable ignored) {
                            subRecipe = stepObj;
                        }
                        if (subRecipe == null) continue;

                        List<CoreModelRecipe.Stack> stepInputs = new ArrayList<>();
                        if (stepNumber == 1 && baseIngredient != null && baseIngredient.getItems().length > 0) {
                            stepInputs.add(itemStack(baseIngredient.getItems()[0]));
                        }
                        extractSubRecipeInputs(subRecipe, stepInputs);

                        int stepDuration = callOrNull(subRecipe, "getProcessingDuration") instanceof Number num && num.intValue() > 0 ? num.intValue() : 20;
                        totalDurationTicks += stepDuration;

                        String stepTitle = "Step " + stepNumber + (loops > 1 ? " (Loop " + (loop + 1) + "/" + loops + ")" : "");
                        boolean isLastStep = loop == loops - 1 && stepObj == rawSteps.get(rawSteps.size() - 1);
                        List<CoreModelRecipe.Stack> stepOutputs = isLastStep ? new ArrayList<>(finalOutputs) : new ArrayList<>();

                        layers.add(new CoreModelRecipe.CompoundBuilder.LayerSpec(stepTitle, extractStepMachineIcon(subRecipe), stepDuration, baseSU, stepInputs, stepOutputs));
                        stepNumber++;
                    }
                }
                if (layers.isEmpty()) return null;

                return CoreModelRecipe.CompoundBuilder.build(
                        defaultMachineName != null ? defaultMachineName : "Sequenced Assembly",
                        defaultMachineIcon != null ? defaultMachineIcon : ResourceLocation.tryParse("create:sequenced_assembly"),
                        totalDurationTicks, baseSU, tier != null ? tier : CoreModelTypes.Voltage.ULV, layers, startX, startY);
            } catch (Throwable ignored) {
                return null;
            }
        }

        /** Adds the step's extra items (the first ingredient is the item being assembled) and its fluids. */
        private static void extractSubRecipeInputs(Object subRecipe, List<CoreModelRecipe.Stack> collector) {
            if (callOrNull(subRecipe, "getIngredients") instanceof List<?> ingList) {
                for (int i = 1; i < ingList.size(); i++) {
                    if (ingList.get(i) instanceof Ingredient ing && ing.getItems().length > 0 && !ing.getItems()[0].isEmpty()) {
                        collector.add(itemStack(ing.getItems()[0]));
                    }
                }
            }
            if (callOrNull(subRecipe, "getFluidIngredients") instanceof List<?> fluidList) {
                for (Object fIng : fluidList) {
                    if (fIng == null) continue;
                    long amount = callOrNull(fIng, "getRequiredAmount") instanceof Number n ? n.longValue() : 1000L;
                    ResourceLocation fluidId = extractFluidId(fIng);
                    if (fluidId != null) collector.add(CoreModelRecipe.Stack.fluid(fluidId, fluidId.getPath(), amount));
                }
            }
        }

        private static ResourceLocation extractFluidId(Object fIng) {
            if (!(callOrNull(fIng, "getMatchingFluidStacks") instanceof List<?> fStacks) || fStacks.isEmpty()) return null;
            Object fStack = fStacks.get(0);
            if (fStack != null && callOrNull(fStack, "getFluid") instanceof net.minecraft.world.level.material.Fluid fluid) {
                return ForgeRegistries.FLUIDS.getKey(fluid);
            }
            return null;
        }

        @SuppressWarnings("deprecation")
        private static ResourceLocation extractStepMachineIcon(Object subRecipe) {
            ResourceLocation classMatch = STEP_CLASS_SIMPLE_NAME_MACHINES.get(subRecipe.getClass().getSimpleName());
            if (classMatch != null) return classMatch;
            if (callOrNull(subRecipe, "getSerializer") instanceof net.minecraft.world.item.crafting.RecipeSerializer<?> serializer) {
                ResourceLocation sId = ForgeRegistries.RECIPE_SERIALIZERS.getKey(serializer);
                if (sId == null) sId = BuiltInRegistries.RECIPE_SERIALIZER.getKey(serializer);
                ResourceLocation mapped = sId != null ? SEQUENCED_STEP_MACHINES.get(sId) : null;
                if (mapped != null) return mapped;
            }
            return DEFAULT_STEP_MACHINE;
        }
    }

    /** Create: Diesel Generators: diesel engines, distillation and basin fermenting. */
        public static class Diesel extends Compat.KineticAdapter {

        public static final String MOD_ID = "createdieselgenerators";

        private static final Set<String> PASSIVE_PATHS = Set.of("basin_fermenting", "bulk_fermenting", "casting", "distillation", "hammering", "wire_cutting");

        @Override
        public String getModId() { return MOD_ID; }

        @Override
        public int getPriority() { return 95; }

        @Override
        public boolean isLoaded() { return Compat.anyModLoaded(true, MOD_ID); }

        @Override
        public boolean handlesCategory(ResourceLocation categoryId) { return categoryId != null && MOD_ID.equals(categoryId.getNamespace()); }

        @Override
        public boolean handlesNode(CoreModelNode node) {
            if (node == null) return false;
            return (node.getMachineIcon() != null && MOD_ID.equals(node.getMachineIcon().getNamespace()))
                    || handlesCategory(node.getRecipeCategoryId());
        }

        @Override
        public boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
            return Recipes.adaptRecipeDetails(emiRecipe, backingRecipe, details);
        }

        @Override
        public CoreModelTypes.Energy getEnergyType(CoreModelNode node) {
            if (node != null && node.getRecipeCategoryId() != null && PASSIVE_PATHS.contains(node.getRecipeCategoryId().getPath())) {
                return CoreModelTypes.Energy.NONE;
            }
            return CoreModelTypes.Energy.KINETIC_SU;
        }

        @Override
        public String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
            if (node != null && getEnergyType(node) == CoreModelTypes.Energy.NONE) {
                return Component.translatable("gui.gtcalcboard.energy_passive_stat").getString();
            }
            return super.formatEnergyStats(node, displayMode);
        }

        @Override
        public List<Component> buildEnergyTooltip(CoreModelNode node) {
            if (node != null && getEnergyType(node) == CoreModelTypes.Energy.NONE) {
                return new ArrayList<>(List.of(
                        Component.literal("§a~ " + Component.translatable("gui.gtcalcboard.energy_passive_stat").getString()),
                        Component.literal(String.format(Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.role.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond()))));
            }
            return super.buildEnergyTooltip(node);
        }

        @Override
        public void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) { Recipes.collectNativeCatalogRecipes(collector); }

        /** Recipe details and engine stats, read from the mod's fuel registry by reflection. */
        public static class Recipes {

            private static final ResourceLocation CAT_DIESEL_COMBUSTION = ResourceLocation.tryParse("createdieselgenerators:diesel_combustion");
            private static final ResourceLocation ITEM_DIESEL_ENGINE = ResourceLocation.tryParse("createdieselgenerators:diesel_engine");
            private static final ResourceLocation ITEM_MODULAR_DIESEL_ENGINE = ResourceLocation.tryParse("createdieselgenerators:large_diesel_engine");
            private static final ResourceLocation ITEM_HUGE_DIESEL_ENGINE = ResourceLocation.tryParse("createdieselgenerators:huge_diesel_engine");
            private static final ResourceLocation FLUID_DIESEL = ResourceLocation.tryParse("createdieselgenerators:diesel");

            private static final ResourceKey<? extends Registry<?>> FUEL_TYPE_REGISTRY_KEY =
                    ResourceKey.createRegistryKey(ResourceLocation.tryParse("createdieselgenerators:fuel_type"));

            public static boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
                ResourceLocation catId = Compat.EmiCategory.of(emiRecipe);
                if (catId == null || !MOD_ID.equals(catId.getNamespace())) return false;

                int duration = Reflect.call(backingRecipe, "getProcessingDuration") instanceof Number n ? n.intValue() : 0;
                details.tier = CoreModelTypes.Voltage.ULV;
                details.energyType = CoreModelTypes.Energy.NONE;
                details.eut = 0.0;
                switch (catId.getPath().toLowerCase(Locale.ROOT)) {
                    case "basin_fermenting", "bulk_fermenting" -> details.durationTicks = duration > 0 ? duration : 200;
                    case "hammering", "wire_cutting" -> details.durationTicks = duration > 0 ? duration : 20;
                    case "compression_molding" -> {
                        details.durationTicks = duration > 0 ? duration : 100;
                        details.energyType = CoreModelTypes.Energy.KINETIC_SU;
                        double impact = CompatCreate.Stress.getImpact(CompatCreate.Stress.findBlock(ResourceLocation.tryParse("create:mechanical_press")), 8.0);
                        details.eut = impact * 32.0;
                        details.extraInputs.add(CoreModelRecipe.Stack.stressUnit(details.eut * (details.durationTicks / 20.0)));
                    }
                    case "diesel_combustion" -> {
                        details.durationTicks = duration > 0 ? duration : 20;
                        details.energyType = CoreModelTypes.Energy.KINETIC_SU;
                        details.isGenerator = true;
                        details.eut = deduceEngineSpec(ITEM_DIESEL_ENGINE, 96, 6144.0, 1.0).totalSu();
                        details.tier = CoreModelTypes.Voltage.LV;
                        details.extraOutputs.add(CoreModelRecipe.Stack.stressUnit(details.eut));
                    }
                    default -> details.durationTicks = duration > 0 ? duration : 100;
                }
                return true;
            }

            private record EngineSpec(int rpm, double totalSu, double fuelMbPerSec) {}

            private static RegistryAccess getRegistryAccess() {
                var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                if (server != null) return server.registryAccess();
                try {
                    var provider = CoreCatalog.Crawler.levelRecipeProvider;
                    if (provider != null) return provider.getRegistryAccess();
                } catch (Throwable ignored) {}
                return null;
            }

            private static EngineSpec deduceEngineSpec(ResourceLocation itemId, int fallbackRpm, double fallbackSu, double fallbackBurnMbPerSec) {
                EngineSpec fallback = new EngineSpec(fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
                if (!CoreUtil.ModCompat.isCreateDieselGeneratorsLoaded()) return fallback;
                RegistryAccess regAccess = getRegistryAccess();
                if (regAccess == null) return fallback;
                var opt = regAccess.registry(FUEL_TYPE_REGISTRY_KEY);
                if (opt.isEmpty()) return fallback;
                Registry<?> reg = opt.get();
                Object fuelObj = reg.containsKey(FLUID_DIESEL) ? reg.get(FLUID_DIESEL)
                        : reg.size() > 0 ? reg.iterator().next() : null;
                String engine = ITEM_MODULAR_DIESEL_ENGINE.equals(itemId) ? "modular" : ITEM_HUGE_DIESEL_ENGINE.equals(itemId) ? "huge" : "normal";
                Object propObj = Reflect.call(fuelObj, engine);
                if (propObj == null) return fallback;
                return new EngineSpec(
                        Reflect.call(propObj, "speed") instanceof Number speed ? Math.round(speed.floatValue()) : fallbackRpm,
                        Reflect.call(propObj, "strength") instanceof Number su ? su.doubleValue() : fallbackSu,
                        Reflect.call(propObj, "burn") instanceof Number burn ? burn.doubleValue() * 20.0 : fallbackBurnMbPerSec);
            }

            public static CoreModelNode createKineticGeneratorNode(ResourceLocation itemId, String displayName) {
                if (itemId == null) return null;
                return switch (itemId.getPath()) {
                    case "diesel_engine" -> buildEngineNode(itemId, displayName, "Diesel Engine", deduceEngineSpec(itemId, 96, 6144.0, 1.0));
                    case "large_diesel_engine" -> buildEngineNode(itemId, displayName, "Modular Diesel Engine", deduceEngineSpec(itemId, 96, 8192.0, 1.0));
                    case "huge_diesel_engine" -> buildEngineNode(itemId, displayName, "Huge Diesel Engine", deduceEngineSpec(itemId, 224, 16384.0, 1.0));
                    default -> null;
                };
            }

            private static CoreModelNode buildEngineNode(ResourceLocation itemId, String displayName, String fallbackName, EngineSpec spec) {
                String name = displayName != null && !displayName.isEmpty() ? displayName : CompatCreate.Recipes.getItemDisplayName(itemId, fallbackName);
                CoreModelNode node = CoreModelNode.create(name, 20.0, spec.totalSu(), CoreModelTypes.Voltage.LV);
                node.setEnergyType(CoreModelTypes.Energy.KINETIC_SU);
                node.setGenerator(true);
                node.setRpm(spec.rpm());
                node.properties.set(CompatCreate.Properties.BASE_GENERATOR_RPM, spec.rpm());
                node.setMachineIcon(itemId);
                node.setRecipeCategoryId(CAT_DIESEL_COMBUSTION);
                node.addOutput(CoreModelRecipe.Stack.stressUnit(spec.totalSu()));
                node.addInput(CoreModelRecipe.Stack.fluid(FLUID_DIESEL, "Diesel", spec.fuelMbPerSec(), 1.0));
                return node;
            }

            public static void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
                if (!CoreUtil.ModCompat.isCreateDieselGeneratorsLoaded()) return;
                CompatCreate.Recipes.addNativeRecipe(collector, MOD_ID, "diesel_engine", "Diesel Engine", CompatCreate.Kinetic.FUEL_ENGINE, Recipes::createKineticGeneratorNode);
                CompatCreate.Recipes.addNativeRecipe(collector, MOD_ID, "large_diesel_engine", "Modular Diesel Engine", CompatCreate.Kinetic.FUEL_ENGINE, Recipes::createKineticGeneratorNode);
                CompatCreate.Recipes.addNativeRecipe(collector, MOD_ID, "huge_diesel_engine", "Huge Diesel Engine", CompatCreate.Kinetic.FUEL_ENGINE, Recipes::createKineticGeneratorNode);
            }
        }
    }
}
