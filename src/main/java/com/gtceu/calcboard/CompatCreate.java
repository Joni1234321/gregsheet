package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Mod Adapter facade for Create kinetic generators and processing machinery.
 */
public class CompatCreate extends CompatKinetic implements CoreMods.HardwareAddons, CoreMods.PartsProvider {

    private static final Set<Class<? extends CoreMods.Extension>> SUPPORTED_EXTENSIONS = Set.of(
            CoreMods.EnergySimulation.class,
            CoreMods.CompoundRecipes.class,
            CoreMods.CapabilityMatrixProvider.class,
            CoreMods.HardwareAddons.class,
            CoreMods.PartsProvider.class
    );

    @Override
    public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
        return SUPPORTED_EXTENSIONS;
    }

    public static final String MOD_ID = "create";
    public static final String MOD_ID_ADDITION = "createaddition";

    static {
        Properties.init();
        com.gtceu.calcboard.CoreCatalogAddon.Factories.register(
                com.gtceu.calcboard.CoreCatalogAddon.Category.HEATER,
                (id, name, desc, icon, tag) -> {
                    int heat = 1;
                    if (tag != null && tag.contains("heatLevel")) {
                        heat = tag.getInt("heatLevel");
                    } else if ("create:blaze_burner_superheated".equals(id)) {
                        heat = 2;
                    }
                    return new com.gtceu.calcboard.CompatCreate.HeaterAddon(
                            id, name, desc, icon, heat
                    );
                }
        );
    }

    @Override
    public String getModId() {
        return MOD_ID;
    }

    @Override
    public int getPriority() {
        return 90;
    }

    @Override
    public boolean isLoaded() {
        try {
            if (ModList.get() != null) {
                return ModList.get().isLoaded(MOD_ID)
                        || ModList.get().isLoaded(MOD_ID_ADDITION)
                        || !FMLLoader.isProduction();
            }
        } catch (Throwable t) {
            return true; // Test environment fallback
        }
        return true;
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        String ns = categoryId.getNamespace();
        if (ns.equals("create_new_age")) return false; // Dedicated CompatNewAge handles this
        if (ns.equals("createdieselgenerators")) return false; // Dedicated CompatDiesel handles this
        if (com.gtceu.calcboard.CoreUtil.ModCompat.isCreateFamilyNamespace(ns)) return true;
        return "gtcalcboard".equals(ns) && "kinetic_generation".equals(categoryId.getPath());
    }

    @Override
    public void initialize() {
        com.gtceu.calcboard.CoreModelProps.Extractors.register(new RpmExtractor());
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        if (node.getMachineIcon() != null && "createdieselgenerators".equals(node.getMachineIcon().getNamespace())) return false;
        if (node.getRecipeCategoryId() != null && "createdieselgenerators".equals(node.getRecipeCategoryId().getNamespace())) return false;
        return com.gtceu.calcboard.CoreUtil.ModCompat.isCreateMachine(node);
    }

    @Override
    public boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
        return Recipes.adaptRecipeDetails(emiRecipe, backingRecipe, details);
    }

    @Override
    public com.gtceu.calcboard.CoreModelRecipe.CompoundBuilder.CompoundCluster buildCompoundRecipe(
            Object recipeObj,
            Object backingRecipe,
            ResourceLocation preferredWorkstation,
            double startX,
            double startY
    ) {
        if (backingRecipe == null) return null;
        if (Sequenced.isSequencedRecipe(backingRecipe)) {
            String machineName = preferredWorkstation != null ? CoreUtil.RecipeConversion.formatName(preferredWorkstation.getPath()) : "Sequenced Assembly";
            ResourceLocation icon = preferredWorkstation != null ? preferredWorkstation : ResourceLocation.tryParse("create:sequenced_assembly");
            return Sequenced.buildCompoundCluster(
                    backingRecipe, machineName, icon, CoreModelTypes.Voltage.ULV, startX, startY
            );
        }
        return null;
    }

    @Override
    public void enrichCapabilities(CoreCatalogCapabilities matrix, Object emiRecipeManager) {
    }

    @Override
    public boolean supportsAddons(CoreModelNode node) {
        return Properties.isCreateBoiler(node);
    }

    @Override
    public List<com.gtceu.calcboard.CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
        if (Properties.isCreateBoiler(node)) {
            return List.of(com.gtceu.calcboard.CoreCatalogAddon.Category.HEATER, com.gtceu.calcboard.CoreCatalogAddon.Category.CUSTOM);
        }
        return List.of();
    }

    @Override
    public void discoverAddons(List<com.gtceu.calcboard.CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
        collector.add(new com.gtceu.calcboard.CompatCreate.HeaterAddon(
                "create:blaze_burner_heated",
                "gui.gtcalcboard.addon.create_heater",
                "gui.gtcalcboard.addon.create_heater_desc",
                ResourceLocation.tryParse("create:blaze_burner"),
                1
        ));
        collector.add(new com.gtceu.calcboard.CompatCreate.HeaterAddon(
                "create:blaze_burner_superheated",
                "gui.gtcalcboard.addon.create_superheated_heater",
                "gui.gtcalcboard.addon.create_superheated_heater_desc",
                ResourceLocation.tryParse("create:blaze_burner"),
                2
        ));
    }

    @Override
    public boolean isAddonCompatible(CoreModelNode node, com.gtceu.calcboard.CoreCatalogAddon addon) {
        if (node == null || addon == null) return false;
        if (addon.getCategory().equals(com.gtceu.calcboard.CoreCatalogAddon.Category.CUSTOM)) return true;
        return Properties.isCreateBoiler(node) && addon.getCategory().equals(com.gtceu.calcboard.CoreCatalogAddon.Category.HEATER);
    }

    @Override
    public boolean canInstallAddon(CoreModelNode node, com.gtceu.calcboard.CoreCatalogAddon addon) {
        if (!isAddonCompatible(node, addon)) return false;
        if (addon instanceof com.gtceu.calcboard.CompatCreate.HeaterAddon heater) {
            long currentBurners = node.getAddons().stream().filter(a -> a instanceof com.gtceu.calcboard.CompatCreate.HeaterAddon).count();
            if (currentBurners >= 9) return false;
            int currentHeat = Properties.calculateTotalHeatFromAddons(node);
            return currentHeat + heater.getHeatLevel() <= 18;
        }
        return true;
    }

    @Override
    public void onAddonInstalled(CoreModelNode node, com.gtceu.calcboard.CoreCatalogAddon addon) {
        if (node == null || addon == null) return;
        node.getAddons().add(addon);
        int totalHeat = Properties.calculateTotalHeatFromAddons(node);
        Properties.setBoilerHeat(node, totalHeat);
        node.markOverclockDirty();
    }

    @Override
    public void onAddonRemoved(CoreModelNode node, com.gtceu.calcboard.CoreCatalogAddon addon) {
        if (node == null || addon == null) return;
        int totalHeat = Properties.calculateTotalHeatFromAddons(node);
        Properties.setBoilerHeat(node, totalHeat);
        node.markOverclockDirty();
    }

    public static CoreModelNode createKineticGeneratorNode(ItemStack stack) {
        CoreModelNode node = Recipes.createKineticGeneratorNode(stack);
        if (node != null) return node;
        CoreModelNode cnaNode = com.gtceu.calcboard.CompatNewAge.Recipes.createKineticGeneratorNode(stack);
        if (cnaNode != null) return cnaNode;
        if (stack != null && !stack.isEmpty()) {
            ResourceLocation itemId = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
            return com.gtceu.calcboard.CompatDiesel.Recipes.createKineticGeneratorNode(itemId, stack.getHoverName().getString());
        }
        return null;
    }

    public static CoreModelNode createKineticGeneratorNode(ResourceLocation itemId, String displayName) {
        CoreModelNode node = Recipes.createKineticGeneratorNode(itemId, displayName);
        if (node != null) return node;
        CoreModelNode cnaNode = com.gtceu.calcboard.CompatNewAge.Recipes.createKineticGeneratorNode(itemId, displayName);
        if (cnaNode != null) return cnaNode;
        return com.gtceu.calcboard.CompatDiesel.Recipes.createKineticGeneratorNode(itemId, displayName);
    }

    @Override
    public void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
        Recipes.collectNativeCatalogRecipes(collector);
    }

    private static final ResourceLocation ITEM_FLUID_TANK = ResourceLocation.tryParse("create:fluid_tank");
    private static final ResourceLocation ITEM_STEAM_ENGINE = ResourceLocation.tryParse("create:steam_engine");

    @Override
    public void populateExtraBOMParts(CoreModelNode node, List<com.gtceu.calcboard.CoreCatalogParts.StructurePart> parts) {
        if (node == null || parts == null) return;
        if (!Properties.isCreateBoiler(node)) return;

        int sizeBlocks = node.getProperties().get(Properties.BOILER_SIZE_BLOCKS);
        if (sizeBlocks > 0) {
            String tankName = com.gtceu.calcboard.CoreCatalogParts.Names.resolve(ITEM_FLUID_TANK, "Fluid Tank");
            parts.add(new com.gtceu.calcboard.CoreCatalogParts.StructurePart(
                    ITEM_FLUID_TANK,
                    tankName,
                    sizeBlocks,
                    com.gtceu.calcboard.CoreCatalogParts.Category.CASING
            ));
        }

        int level = node.getProperties().get(Properties.BOILER_LEVEL);
        int requiredEngines = Math.max(1, level);
        if (requiredEngines > 1) {
            updateEngineControllerPartAmount(node, parts, requiredEngines);
        }
    }

    private void updateEngineControllerPartAmount(CoreModelNode node, List<com.gtceu.calcboard.CoreCatalogParts.StructurePart> parts, int requiredEngines) {
        ResourceLocation icon = node.getMachineIcon();
        for (int i = 0; i < parts.size(); i++) {
            com.gtceu.calcboard.CoreCatalogParts.StructurePart p = parts.get(i);
            if (p.category() == com.gtceu.calcboard.CoreCatalogParts.Category.CONTROLLER && Objects.equals(p.itemId(), icon)) {
                parts.set(i, new com.gtceu.calcboard.CoreCatalogParts.StructurePart(
                        p.itemId(),
                        p.displayName(),
                        requiredEngines,
                        p.category()
                ));
                return;
            }
        }
    }

    @Override
    public com.gtceu.calcboard.CoreCatalogParts.Category classifyBOMPart(ResourceLocation itemId) {
        if (itemId == null) return null;
        if (ITEM_FLUID_TANK.equals(itemId)) return com.gtceu.calcboard.CoreCatalogParts.Category.CASING;
        if (ITEM_STEAM_ENGINE.equals(itemId)) return com.gtceu.calcboard.CoreCatalogParts.Category.CONTROLLER;
        return null;
    }

    @Override
    public void onDetach(CoreModelNode node) {
        if (node == null) return;
        node.getProperties().remove(Properties.IS_CREATE_BOILER);
        node.getProperties().remove(Properties.BOILER_HEAT_LEVEL);
        node.getProperties().remove(Properties.BOILER_SIZE_BLOCKS);
        node.getProperties().remove(Properties.BOILER_WATER_MB_TICK);
        node.getProperties().remove(Properties.BOILER_LEVEL);
    }

    /**
     * Create Kinetic {@link CoreModelProps.Key} definitions registered to the core {@link CoreModelProps} registry.
     */
    public static final class Properties {

        public static final CoreModelProps.Key<Integer> KINETIC_RPM = CoreModelProps.register(
                CoreModelProps.Key.ofInt("kinetic_rpm", 32)
        );

        public static final CoreModelProps.Key<Integer> BASE_GENERATOR_RPM = CoreModelProps.register(
                CoreModelProps.Key.ofInt("base_generator_rpm", 0)
        );

        public static final CoreModelProps.Key<Integer> BOILER_SIZE_BLOCKS = CoreModelProps.register(
                CoreModelProps.Key.ofInt("create_boiler_size_blocks", 72)
        );

        public static final CoreModelProps.Key<Integer> BOILER_HEAT_LEVEL = CoreModelProps.register(
                CoreModelProps.Key.ofInt("create_boiler_heat_level", 0)
        );

        public static final CoreModelProps.Key<Integer> BOILER_WATER_MB_TICK = CoreModelProps.register(
                CoreModelProps.Key.ofInt("create_boiler_water_mbt", 180)
        );

        public static final CoreModelProps.Key<Integer> BOILER_LEVEL = CoreModelProps.register(
                CoreModelProps.Key.ofInt("create_boiler_level", 0)
        );

        public static final CoreModelProps.Key<Boolean> BOILER_WATER_MODE = CoreModelProps.register(
                CoreModelProps.Key.ofBoolean("create_boiler_water_mode", true)
        );

        public static final CoreModelProps.Key<Boolean> IS_CREATE_BOILER = CoreModelProps.register(
                CoreModelProps.Key.ofBoolean("is_create_boiler", false)
        );

        public static final CoreModelProps.Key<Integer> WINDMILL_SAILS = CoreModelProps.register(
                CoreModelProps.Key.ofInt("windmill_sails", 8)
        );

        public enum BoilerBottleneck {
            NONE,
            SIZE,
            WATER,
            HEAT,
            INACTIVE
        }

        public static final int[] STANDARD_RPMS = {4, 8, 16, 32, 64, 128, 256};

        private Properties() {}

        public static void init() {
            // Classloading triggers static initializer registration
        }

        public static boolean isCreateBoiler(com.gtceu.calcboard.CoreModelNode node) {
            if (node == null || !node.isGenerator()) return false;
            if (node.getEnergyType() != com.gtceu.calcboard.CoreModelTypes.Energy.KINETIC_SU) return false;
            if (Boolean.TRUE.equals(node.getProperties().get(IS_CREATE_BOILER))) return true;
            return Stress.isSteamEngine(Stress.findBlock(node.getMachineIcon()));
        }

        public static int getSizeLevel(int sizeBlocks) {
            return Math.max(0, Math.min(18, sizeBlocks / 4));
        }

        public static int getWaterLevel(int waterMbTick) {
            return Math.max(0, Math.min(18, waterMbTick / 10));
        }

        public static int calculateEffectiveLevel(int sizeBlocks, int heatLevel, int waterMbTick) {
            int sizeLvl = getSizeLevel(sizeBlocks);
            int waterLvl = getWaterLevel(waterMbTick);
            if (sizeLvl < 1 || waterLvl < 1) {
                return -1;
            }
            if (heatLevel <= 0) {
                return 0;
            }
            return Math.min(sizeLvl, Math.min(waterLvl, heatLevel));
        }

        public static BoilerBottleneck getBottleneck(int sizeBlocks, int heatLevel, int waterMbTick) {
            int sizeLvl = getSizeLevel(sizeBlocks);
            int waterLvl = getWaterLevel(waterMbTick);
            if (sizeLvl < 1 || waterLvl < 1) return BoilerBottleneck.INACTIVE;
            if (heatLevel <= 0) return BoilerBottleneck.NONE;
            int eff = Math.min(sizeLvl, Math.min(waterLvl, heatLevel));
            if (sizeLvl == eff && (waterLvl > eff || heatLevel > eff)) return BoilerBottleneck.SIZE;
            if (waterLvl == eff && (sizeLvl > eff || heatLevel > eff)) return BoilerBottleneck.WATER;
            if (heatLevel == eff && (sizeLvl > eff || waterLvl > eff)) return BoilerBottleneck.HEAT;
            return BoilerBottleneck.NONE;
        }

        public static void recalculateAndApplyBoiler(com.gtceu.calcboard.CoreModelNode node) {
            if (node == null) return;
            int size = node.getProperties().get(BOILER_SIZE_BLOCKS);
            int heat = node.getProperties().get(BOILER_HEAT_LEVEL);
            int water = node.getProperties().get(BOILER_WATER_MB_TICK);

            int eff = calculateEffectiveLevel(size, heat, water);
            if (eff < 0) {
                node.getProperties().set(BOILER_LEVEL, 0);
                node.setBaseEUt(0.0);
                node.setRpm(0);
                node.getProperties().set(BASE_GENERATOR_RPM, 0);
                syncBoilerOutput(node, 0.0);
                syncBoilerInput(node, 0);
                return;
            }

            node.getProperties().set(BOILER_LEVEL, eff);
            double totalSu = eff == 0 ? 2048.0 : (eff * 16384.0);
            int rpm = eff == 0 ? 16 : 64;

            node.setBaseEUt(totalSu);
            node.setRpm(rpm);
            node.getProperties().set(BASE_GENERATOR_RPM, rpm);

            syncBoilerOutput(node, totalSu);
            syncBoilerInput(node, eff);
        }

        public static void applyBoilerLevel(com.gtceu.calcboard.CoreModelNode node, int level) {
            if (node == null) return;
            int clamped = Math.max(0, Math.min(18, level));
            int targetSize = clamped == 0 ? 4 : (clamped * 4);
            int targetWater = clamped == 0 ? 10 : (clamped * 10);
            node.getProperties().set(BOILER_SIZE_BLOCKS, targetSize);
            node.getProperties().set(BOILER_HEAT_LEVEL, clamped);
            node.getProperties().set(BOILER_WATER_MB_TICK, targetWater);
            recalculateAndApplyBoiler(node);
        }

        public static void setBoilerSize(com.gtceu.calcboard.CoreModelNode node, int sizeBlocks) {
            if (node == null) return;
            node.getProperties().set(BOILER_SIZE_BLOCKS, Math.max(4, Math.min(72, sizeBlocks)));
            recalculateAndApplyBoiler(node);
        }

        public static void setBoilerHeat(com.gtceu.calcboard.CoreModelNode node, int heatLevel) {
            if (node == null) return;
            node.getProperties().set(BOILER_HEAT_LEVEL, Math.max(0, Math.min(18, heatLevel)));
            recalculateAndApplyBoiler(node);
        }

        public static void setBoilerWater(com.gtceu.calcboard.CoreModelNode node, int waterMbTick) {
            if (node == null) return;
            node.getProperties().set(BOILER_WATER_MB_TICK, Math.max(10, Math.min(180, waterMbTick)));
            recalculateAndApplyBoiler(node);
        }

        private static void syncBoilerOutput(com.gtceu.calcboard.CoreModelNode node, double totalSu) {
            if (node.getOutputs().isEmpty()) {
                node.addOutput(com.gtceu.calcboard.CoreModelRecipe.Stack.stressUnit(totalSu));
            } else {
                node.getOutputs().set(0, com.gtceu.calcboard.CoreModelRecipe.Stack.stressUnit(totalSu));
            }
        }

        private static void syncBoilerInput(com.gtceu.calcboard.CoreModelNode node, int level) {
            double rate = level == 0 ? 200.0 : (level * 200.0);
            updateOrAddFluidInput(node, net.minecraft.resources.ResourceLocation.tryParse("minecraft:water"), "Water", rate);
        }

        private static void updateOrAddFluidInput(com.gtceu.calcboard.CoreModelNode node, net.minecraft.resources.ResourceLocation id, String name, double amount) {
            com.gtceu.calcboard.CoreModelRecipe.Stack stack = com.gtceu.calcboard.CoreModelRecipe.Stack.fluid(id, name, amount, 1.0);
            if (node.getInputs().isEmpty()) {
                node.addInput(stack);
            } else {
                node.getInputs().set(0, stack);
            }
        }

        public static void cycleBoilerLevel(com.gtceu.calcboard.CoreModelNode node, int direction) {
            if (node == null) return;
            int current = node.getProperties().get(BOILER_LEVEL);
            int next = current + direction;
            if (next < 0) next = 18;
            else if (next > 18) next = 0;
            applyBoilerLevel(node, next);
        }

        public static int calculateTotalHeatFromAddons(com.gtceu.calcboard.CoreModelNode node) {
            if (node == null) return 0;
            int heat = 0;
            for (com.gtceu.calcboard.CoreCatalogAddon addon : node.getAddons()) {
                if (addon instanceof com.gtceu.calcboard.CompatCreate.HeaterAddon heater) {
                    heat += heater.getHeatLevel();
                }
            }
            return Math.min(18, heat);
        }

        public static int getNextRpm(int currentRpm, int direction) {
            int closestIdx = 3;
            int minDiff = Integer.MAX_VALUE;
            for (int i = 0; i < STANDARD_RPMS.length; i++) {
                int diff = Math.abs(STANDARD_RPMS[i] - currentRpm);
                if (diff < minDiff) {
                    minDiff = diff;
                    closestIdx = i;
                }
            }
            int nextIdx = closestIdx + direction;
            if (nextIdx < 0) nextIdx = STANDARD_RPMS.length - 1;
            else if (nextIdx >= STANDARD_RPMS.length) nextIdx = 0;
            return STANDARD_RPMS[nextIdx];
        }

        public static void cycleRpm(com.gtceu.calcboard.CoreModelNode node, int direction) {
            if (node == null) return;
            node.setRpm(getNextRpm(node.getRpm(), direction));
        }

        public static boolean isWindmill(com.gtceu.calcboard.CoreModelNode node) {
            if (node == null || !node.isGenerator()) return false;
            if (node.getProperties().has(WINDMILL_SAILS)) return true;
            return node.getMachineIcon() != null && "create".equals(node.getMachineIcon().getNamespace())
                    && "windmill_bearing".equals(node.getMachineIcon().getPath());
        }

        public static void applyWindmillSails(com.gtceu.calcboard.CoreModelNode node, int sails) {
            if (node == null) return;
            int clamped = Math.max(8, Math.min(128, sails));
            node.getProperties().set(WINDMILL_SAILS, clamped);
            Stress.KineticStats stats = Stress.calculateWindmillStats(clamped);
            node.setRpm(stats.rpm());
            node.getProperties().set(BASE_GENERATOR_RPM, stats.rpm());
            node.setBaseEUt(stats.totalSu());
            node.getOutputs().clear();
            node.addOutput(com.gtceu.calcboard.CoreModelRecipe.Stack.stressUnit(stats.totalSu()));
        }
    }

    /**
     * Defines the four rotational kinetic machine and energy converter categories (RFC-036 / ADR-036).
     */
    public enum Kinetic {
        SOURCE("kinetic_source", "category.gtcalcboard.kinetic_source", ResourceLocation.tryParse("create:large_water_wheel")),
        FUEL_ENGINE("fuel_kinetic_engine", "category.gtcalcboard.fuel_kinetic_engine", ResourceLocation.tryParse("create:steam_engine")),
        MOTOR("electric_motor", "category.gtcalcboard.electric_motor", ResourceLocation.tryParse("createaddition:electric_motor")),
        ALTERNATOR("kinetic_alternator", "category.gtcalcboard.kinetic_alternator", ResourceLocation.tryParse("createaddition:alternator"));

        private final String id;
        private final String langKey;
        private final ResourceLocation defaultIcon;
        private final ResourceLocation categoryId;

        Kinetic(String id, String langKey, ResourceLocation defaultIcon) {
            this.id = id;
            this.langKey = langKey;
            this.defaultIcon = defaultIcon;
            this.categoryId = ResourceLocation.tryParse("gtcalcboard:" + id);
        }

        public String getId() {
            return id;
        }

        public String getLangKey() {
            return langKey;
        }

        public ResourceLocation getDefaultIcon() {
            return defaultIcon;
        }

        public ResourceLocation getCategoryId() {
            return categoryId;
        }
    }

    /**
     * Machine addon representation for Create Blaze Burner heating sources (ADR-036).
     */
    public static class HeaterAddon extends CoreCatalogAddon {

        private final int heatLevel;

        public HeaterAddon(String id, String name, String description, ResourceLocation itemIcon, int heatLevel) {
            super(id, name, CoreCatalogAddon.Category.HEATER, description, itemIcon);
            setModId("create");
            this.heatLevel = heatLevel;
        }

        public int getHeatLevel() {
            return heatLevel;
        }

        public boolean isSuperheated() {
            return heatLevel >= 2;
        }

        @Override
        public CoreCatalogAddon forMachine(CoreModelNode node) {
            HeaterAddon cp = new HeaterAddon(getId(), getName(), getRawDescription(), getItemIcon(), heatLevel);
            cp.setModId(getModId());
            cp.setItemStackSample(getItemStackSample() != null ? getItemStackSample().copy() : null);
            cp.setDiscoverySource(getDiscoverySource());
            return cp;
        }

        @Override
        public CoreCatalogAddon copy() {
            HeaterAddon cp = new HeaterAddon(getId(), getName(), getRawDescription(), getItemIcon(), heatLevel);
            cp.setModId(getModId());
            cp.setItemStackSample(getItemStackSample() != null ? getItemStackSample().copy() : null);
            cp.setDiscoverySource(getDiscoverySource());
            cp.setDurationMultiplier(getDurationMultiplier());
            cp.setEutMultiplier(getEutMultiplier());
            cp.setParallelMultiplier(getParallelMultiplier());
            cp.setPowerConstant(isPowerConstant());
            return cp;
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putInt("heatLevel", heatLevel);
            return tag;
        }
    }

    /**
     * Extracts default kinetic RPM for Create family recipes.
     */
    public static class RpmExtractor implements CoreModelProps.Extractor {

        @Override
        public String getModId() {
            return "create";
        }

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

    public static final class Stress {

        public record KineticStats(double capacityPerRpm, int rpm, double totalSu) {}

        private static final Method GET_CAPACITY_METHOD;
        private static final Method GET_IMPACT_METHOD;
        private static final Object RPM_REGISTRY;
        private static final Method REGISTRY_GET_METHOD;
        private static final Method RPM_VALUE_METHOD;

        /** Total stress units produced by one Create steam engine. */
        public static final double STEAM_ENGINE_TOTAL_SU = 2048.0;
        public static final int STEAM_ENGINE_RPM = 64;

        private static final List<Class<?>> STEAM_ENGINE_CLASSES;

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

                Class<?> registryClass = Class.forName("com.simibubi.create.api.registry.SimpleRegistry");
                regGet = registryClass.getMethod("get", Object.class);

                Class<?> genRpmClass = Class.forName("com.simibubi.create.api.stress.BlockStressValues$GeneratedRpm");
                rpmVal = genRpmClass.getMethod("value");
            } catch (Throwable ignored) {
            }
            GET_CAPACITY_METHOD = getCap;
            GET_IMPACT_METHOD = getImp;
            RPM_REGISTRY = rpmReg;
            REGISTRY_GET_METHOD = regGet;
            RPM_VALUE_METHOD = rpmVal;

            List<Class<?>> steamClasses = new ArrayList<>();
            String[] classNames = {
                    "com.simibubi.create.content.kinetics.steamEngine.SteamEngineBlock",
                    "com.teammoeg.steampowered.content.engine.SteamEngineBlock",
                    "com.teammoeg.steampowered.content.engine.SteamEngineFlywheelBlock"
            };
            for (String name : classNames) {
                try {
                    steamClasses.add(Class.forName(name));
                } catch (Throwable ignored) {
                }
            }
            STEAM_ENGINE_CLASSES = Collections.unmodifiableList(steamClasses);
        }

        private Stress() {}

        @SuppressWarnings("deprecation")
        public static Block findBlock(ResourceLocation id) {
            if (id == null) return null;
            try {
                if (BuiltInRegistries.BLOCK != null && BuiltInRegistries.BLOCK.containsKey(id)) {
                    return BuiltInRegistries.BLOCK.get(id);
                }
            } catch (Throwable ignored) {
            }
            return null;
        }

        public static double getCapacity(Block block, double fallback) {
            if (block == null || GET_CAPACITY_METHOD == null) return fallback;
            try {
                double cap = (double) GET_CAPACITY_METHOD.invoke(null, block);
                return cap > 0.0 ? cap : fallback;
            } catch (Throwable ignored) {
                return fallback;
            }
        }

        public static double getImpact(Block block, double fallback) {
            if (block == null || GET_IMPACT_METHOD == null) return fallback;
            try {
                double impact = (double) GET_IMPACT_METHOD.invoke(null, block);
                return impact > 0.0 ? impact : fallback;
            } catch (Throwable ignored) {
                return fallback;
            }
        }

        public static int getGeneratedRpm(Block block, int fallback) {
            if (block == null || RPM_REGISTRY == null || REGISTRY_GET_METHOD == null || RPM_VALUE_METHOD == null) {
                return fallback;
            }
            try {
                Object rpmObj = REGISTRY_GET_METHOD.invoke(RPM_REGISTRY, block);
                if (rpmObj != null) {
                    return (int) RPM_VALUE_METHOD.invoke(rpmObj);
                }
            } catch (Throwable ignored) {
            }
            return fallback;
        }

        public static KineticStats deduceGeneratorStats(ResourceLocation itemId, double fallbackCapacityPerRpm, int fallbackRpm) {
            Block block = findBlock(itemId);
            if (isSteamEngine(block)) {
                return new KineticStats(STEAM_ENGINE_TOTAL_SU / STEAM_ENGINE_RPM, STEAM_ENGINE_RPM, STEAM_ENGINE_TOTAL_SU);
            }
            double cap = getCapacity(block, fallbackCapacityPerRpm);
            int rpm = getGeneratedRpm(block, fallbackRpm);
            double totalSu = cap * rpm;
            return new KineticStats(cap, rpm, totalSu);
        }

        public static boolean isSteamEngine(Block block) {
            if (block == null || STEAM_ENGINE_CLASSES.isEmpty()) return false;
            for (Class<?> cls : STEAM_ENGINE_CLASSES) {
                if (cls.isInstance(block)) return true;
            }
            return false;
        }

        public static KineticStats calculateWindmillStats(int sails) {
            int clampedSails = Math.max(8, Math.min(128, sails));
            int tier = Math.min(16, clampedSails / 8);
            int rpm = Math.max(1, tier);
            double totalSu = clampedSails * 64.0;
            double capPerRpm = totalSu / rpm;
            return new KineticStats(capPerRpm, rpm, totalSu);
        }
    }

    /**
     * Handles Create recipe adaptation and kinetic generator definitions.
     */
    public static class Recipes {

        public static final String MOD_ID = "create";

        public static boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
            ResourceLocation catId = null;
            if (com.gtceu.calcboard.CoreUtil.ModCompat.isEmiLoaded()) {
                catId = EmiCreateHelper.getCategoryId(emiRecipe);
            }
            if (catId != null && com.gtceu.calcboard.CoreUtil.ModCompat.isCreateFamilyNamespace(catId.getNamespace())) {
                if ("create_new_age".equals(catId.getNamespace())) return false; // Handled by CreateNewAge
                if ("liquid_burning".equals(catId.getPath())) return false; // Liquid burner produces FE from fuel
                details.energyType = CoreModelTypes.Energy.KINETIC_SU;
                details.tier = CoreModelTypes.Voltage.ULV;

                int duration = 0;
                if (backingRecipe != null) {
                    try {
                        var getProcessingDurationMethod = backingRecipe.getClass().getMethod("getProcessingDuration");
                        duration = (int) getProcessingDurationMethod.invoke(backingRecipe);
                    } catch (Throwable ignored) {
                        try {
                            var getProcessingTimeMethod = backingRecipe.getClass().getMethod("getProcessingTime");
                            duration = (int) getProcessingTimeMethod.invoke(backingRecipe);
                        } catch (Throwable ignored2) {
                            try {
                                var getDurationMethod = backingRecipe.getClass().getMethod("getDuration");
                                duration = (int) getDurationMethod.invoke(backingRecipe);
                            } catch (Throwable ignored3) {}
                        }
                    }
                }

                KineticCategorySpec spec = resolveCategorySpec(catId.getPath().toLowerCase(Locale.ROOT));
                if (duration <= 0) {
                    duration = spec.defaultDurationTicks();
                }
                details.durationTicks = duration;
                details.eut = spec.baseStressAt32Rpm();

                details.extraInputs.add(CoreModelRecipe.Stack.stressUnit(details.eut));
                return true;
            }
            return false;
        }

        private record KineticCategorySpec(int defaultDurationTicks, double baseStressAt32Rpm) {}

        private static final java.util.Map<String, KineticCategorySpec> CATEGORY_SPEC_MAP = new java.util.HashMap<>();
        static {
            KineticCategorySpec fanSpec = new KineticCategorySpec(150, 128.0);
            CATEGORY_SPEC_MAP.put("splashing", fanSpec);
            CATEGORY_SPEC_MAP.put("washing", fanSpec);
            CATEGORY_SPEC_MAP.put("haunting", fanSpec);
            CATEGORY_SPEC_MAP.put("smoking", fanSpec);
            CATEGORY_SPEC_MAP.put("blasting", fanSpec);

            KineticCategorySpec pressSpec = new KineticCategorySpec(200, 256.0);
            CATEGORY_SPEC_MAP.put("pressing", pressSpec);
            CATEGORY_SPEC_MAP.put("compacting", pressSpec);
            CATEGORY_SPEC_MAP.put("curving", pressSpec);

            CATEGORY_SPEC_MAP.put("hammering", new KineticCategorySpec(100, 512.0));

            KineticCategorySpec heavySpec = new KineticCategorySpec(100, 256.0);
            CATEGORY_SPEC_MAP.put("crushing", heavySpec);
            CATEGORY_SPEC_MAP.put("rolling", heavySpec);
            CATEGORY_SPEC_MAP.put("lathe", heavySpec);
            CATEGORY_SPEC_MAP.put("turning", heavySpec);
            CATEGORY_SPEC_MAP.put("laser_cutting", heavySpec);
            CATEGORY_SPEC_MAP.put("pressurizing", heavySpec);

            CATEGORY_SPEC_MAP.put("polishing", new KineticCategorySpec(100, 64.0));

            KineticCategorySpec mediumSpec = new KineticCategorySpec(100, 128.0);
            CATEGORY_SPEC_MAP.put("milling", mediumSpec);
            CATEGORY_SPEC_MAP.put("vibrating", mediumSpec);
            CATEGORY_SPEC_MAP.put("centrifugation", mediumSpec);
        }

        private static KineticCategorySpec resolveCategorySpec(String categoryPath) {
            if (categoryPath != null) {
                for (java.util.Map.Entry<String, KineticCategorySpec> entry : CATEGORY_SPEC_MAP.entrySet()) {
                    if (categoryPath.contains(entry.getKey())) {
                        return entry.getValue();
                    }
                }
            }
            return new KineticCategorySpec(100, 128.0);
        }

        public static CoreModelNode createCreateBoilerNode() {
            return createKineticGeneratorNode(ResourceLocation.tryParse("create:steam_engine"), "Steam Boiler (Create)");
        }

        public static CoreModelNode createKineticGeneratorNode(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return null;
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
            if (itemId == null) return null;
            return createKineticGeneratorNode(itemId, stack.getHoverName().getString());
        }

        public static String getItemDisplayName(ResourceLocation itemId, String fallback) {
            if (itemId != null) {
                try {
                    var item = ForgeRegistries.ITEMS.getValue(itemId);
                    if (item != null && item != net.minecraft.world.item.Items.AIR) {
                        String name = new ItemStack(item).getHoverName().getString();
                        if (name != null && !name.isEmpty()) {
                            return name;
                        }
                    }
                } catch (Throwable ignored) {}
            }
            return fallback != null ? fallback : (itemId != null ? itemId.getPath() : "");
        }

        private static CoreModelNode buildKineticNode(ResourceLocation itemId, String name, double fallbackCap, int fallbackRpm, CoreModelTypes.Voltage tier) {
            Stress.KineticStats stats = Stress.deduceGeneratorStats(itemId, fallbackCap, fallbackRpm);
            return buildDynamicKineticNode(itemId, name, stats.capacityPerRpm(), stats.rpm(), false);
        }

        private static CoreModelNode buildDynamicKineticNode(ResourceLocation itemId, String name, double capPerRpm, int rpm, boolean isSteam) {
            double totalSu = capPerRpm * rpm;
            CoreModelNode node = CoreModelNode.create(name != null ? name : (itemId != null ? itemId.getPath() : ""), 20.0, totalSu, CoreModelTypes.Voltage.LV);
            node.setEnergyType(CoreModelTypes.Energy.KINETIC_SU);
            node.setGenerator(true);
            node.setRpm(rpm);
            node.getProperties().set(Properties.BASE_GENERATOR_RPM, rpm);
            node.setMachineIcon(itemId);
            node.setRecipeCategoryId(ResourceLocation.tryParse("create:kinetic_generation"));
            node.addOutput(CoreModelRecipe.Stack.stressUnit(totalSu));
            if (isSteam) {
                node.getProperties().set(Properties.IS_CREATE_BOILER, true);
                node.getProperties().set(Properties.BOILER_LEVEL, 0);
                node.getProperties().set(Properties.BOILER_WATER_MODE, true);
                node.setRpm(16);
                node.getProperties().set(Properties.BASE_GENERATOR_RPM, 16);
                node.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 200.0, 1.0));
            }
            return node;
        }

        public static CoreModelNode createKineticGeneratorNode(ResourceLocation itemId, String displayName) {
            if (itemId == null) return null;
            String path = itemId.getPath();
            String namespace = itemId.getNamespace();
            String name = getItemDisplayName(itemId, displayName);

            net.minecraft.world.level.block.Block block = Stress.findBlock(itemId);
            if (Stress.isSteamEngine(block)) {
                double cap = Stress.STEAM_ENGINE_TOTAL_SU / Stress.STEAM_ENGINE_RPM;
                return buildDynamicKineticNode(itemId, name, cap, Stress.STEAM_ENGINE_RPM, true);
            }

            if ("create".equals(namespace) && "windmill_bearing".equals(path)) {
                CoreModelNode node = buildDynamicKineticNode(itemId, name, 512.0, 1, false);
                Properties.applyWindmillSails(node, 8);
                return node;
            }

            double cap = Stress.getCapacity(block, 0.0);
            if (cap > 0.0) {
                int rpm = Stress.getGeneratedRpm(block, 16);
                return buildDynamicKineticNode(itemId, name, cap, rpm, false);
            }

            if (namespace.equals("create")) {
                return createCreateFallbackNode(itemId, path, name);
            } else if (namespace.equals("createaddition")) {
                return createCreateAdditionNode(itemId, path, name);
            }
            return null;
        }

        private static CoreModelNode createCreateFallbackNode(ResourceLocation itemId, String path, String name) {
            if (path.equals("large_water_wheel")) {
                return buildKineticNode(itemId, name != null ? name : "Large Water Wheel", 128.0, 4, CoreModelTypes.Voltage.LV);
            } else if (path.equals("water_wheel")) {
                return buildKineticNode(itemId, name != null ? name : "Water Wheel", 32.0, 8, CoreModelTypes.Voltage.LV);
            } else if (path.equals("windmill_bearing")) {
                CoreModelNode node = buildKineticNode(itemId, name != null ? name : "Windmill Bearing", 512.0, 1, CoreModelTypes.Voltage.LV);
                Properties.applyWindmillSails(node, 8);
                return node;
            } else if (path.equals("steam_engine")) {
                return buildDynamicKineticNode(itemId, name != null ? name : "Steam Engine", 32.0, 64, true);
            } else if (path.equals("hand_crank")) {
                return buildKineticNode(itemId, name != null ? name : "Hand Crank", 16.0, 16, CoreModelTypes.Voltage.LV);
            } else if (path.equals("creative_motor")) {
                return buildKineticNode(itemId, name != null ? name : "Creative Motor", 1024.0, 16, CoreModelTypes.Voltage.LV);
            }
            return null;
        }

        private static CoreModelNode createCreateAdditionNode(ResourceLocation itemId, String path, String name) {
            if (path.equals("alternator")) {
                CoreModelNode node = CoreModelNode.create(name != null ? name : "Alternator", 20.0, 256.0, CoreModelTypes.Voltage.ULV);
                node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
                node.setGenerator(true);
                node.setMachineIcon(itemId);
                node.setRecipeCategoryId(ResourceLocation.tryParse("createaddition:alternator"));
                node.addInput(CoreModelRecipe.Stack.stressUnit(256.0));
                return node;
            } else if (path.equals("electric_motor")) {
                CoreModelNode node = CoreModelNode.create(name != null ? name : "Electric Motor", 20.0, 512.0, CoreModelTypes.Voltage.ULV);
                node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
                node.setGenerator(false);
                node.setMachineIcon(itemId);
                node.setRecipeCategoryId(ResourceLocation.tryParse("createaddition:electric_motor"));
                node.addOutput(CoreModelRecipe.Stack.stressUnit(1024.0));
                return node;
            }
            return null;
        }

        public static void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
            if (!CoreUtil.ModCompat.isCreateLoaded() && !CoreUtil.ModCompat.isCreateAdditionsLoaded()) return;

            record KineticCandidate(String modId, String path, String defaultName, Kinetic category) {}

            List<KineticCandidate> candidates = List.of(
                    new KineticCandidate("create", "large_water_wheel", "Large Water Wheel", Kinetic.SOURCE),
                    new KineticCandidate("create", "water_wheel", "Water Wheel", Kinetic.SOURCE),
                    new KineticCandidate("create", "windmill_bearing", "Windmill Bearing", Kinetic.SOURCE),
                    new KineticCandidate("create", "hand_crank", "Hand Crank", Kinetic.SOURCE),
                    new KineticCandidate("create", "creative_motor", "Creative Motor", Kinetic.SOURCE),
                    new KineticCandidate("create", "steam_engine", "Steam Engine", Kinetic.FUEL_ENGINE),
                    new KineticCandidate("createaddition", "alternator", "Alternator", Kinetic.ALTERNATOR),
                    new KineticCandidate("createaddition", "electric_motor", "Electric Motor", Kinetic.MOTOR)
            );

            for (KineticCandidate c : candidates) {
                ResourceLocation itemId = ResourceLocation.tryParse(c.modId + ":" + c.path);
                String name = c.defaultName;

                if (isRealModLoaded(c.modId) && ForgeRegistries.ITEMS != null) {
                    var item = ForgeRegistries.ITEMS.getValue(itemId);
                    if (item == null || item == net.minecraft.world.item.Items.AIR) continue;
                    if (CoreCatalogCrawler.isItemDisabledOrHidden(item, null)) continue;
                    String hover = new ItemStack(item).getHoverName().getString();
                    if (hover != null && !hover.isEmpty()) {
                        name = hover;
                    }
                }

                final String finalName = name;
                CoreModelNode templateNode = createKineticGeneratorNode(itemId, finalName);
                if (templateNode == null) continue;

                String catId = c.category.getCategoryId().toString();
                String catName = Component.translatable(c.category.getLangKey()).getString();

                collector.add(com.gtceu.calcboard.CoreCatalog.NativeSearch.createRecipe(
                        templateNode,
                        itemId,
                        catId,
                        catName,
                        () -> createKineticGeneratorNode(itemId, finalName)
                ));
            }
        }

        public static boolean isRealModLoaded(String modId) {
            try {
                var list = net.minecraftforge.fml.ModList.get();
                return list != null && list.isLoaded(modId);
            } catch (Throwable t) {
                return false;
            }
        }

        private static class EmiCreateHelper {
            private static ResourceLocation getCategoryId(Object emiRecipe) {
                if (emiRecipe instanceof dev.emi.emi.api.recipe.EmiRecipe recipe && recipe.getCategory() != null) {
                    return recipe.getCategory().getId();
                }
                return null;
            }
        }
    }

    /**
     * Deterministic API reflection extractor for Create Sequenced Assembly Recipes.
     * Interfaces directly with {@code com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe}.
     */
    public static final class Sequenced {

        private static final String SEQUENCED_RECIPE_CLASS = "com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe";

        private Sequenced() {}

        public static boolean isSequencedRecipe(Object backingRecipe) {
            if (backingRecipe == null) return false;
            try {
                Class<?> clazz = Class.forName(SEQUENCED_RECIPE_CLASS);
                return clazz.isInstance(backingRecipe);
            } catch (Throwable ignored) {
                return false;
            }
        }

        @SuppressWarnings("unchecked")
        public static CoreModelRecipe.CompoundBuilder.CompoundCluster buildCompoundCluster(
                Object backingRecipe,
                String defaultMachineName,
                ResourceLocation defaultMachineIcon,
                CoreModelTypes.Voltage tier,
                double startX,
                double startY
        ) {
            if (!isSequencedRecipe(backingRecipe)) return null;

            try {
                Class<?> seqClass = Class.forName(SEQUENCED_RECIPE_CLASS);

                int loops = 1;
                try {
                    Method getLoopsMethod = seqClass.getMethod("getLoops");
                    Object loopsObj = getLoopsMethod.invoke(backingRecipe);
                    if (loopsObj instanceof Number num && num.intValue() > 0) {
                        loops = num.intValue();
                    }
                } catch (Throwable ignored) {}

                Method getSequenceMethod = seqClass.getMethod("getSequence");
                Object sequenceObj = getSequenceMethod.invoke(backingRecipe);
                if (!(sequenceObj instanceof List<?> rawSteps) || rawSteps.isEmpty()) {
                    return null;
                }

                Ingredient baseIngredient = null;
                try {
                    Method getIngredientMethod = seqClass.getMethod("getIngredient");
                    Object ingObj = getIngredientMethod.invoke(backingRecipe);
                    if (ingObj instanceof Ingredient ing) {
                        baseIngredient = ing;
                    }
                } catch (Throwable ignored) {}

                List<CoreModelRecipe.Stack> finalOutputs = new ArrayList<>();
                try {
                    Method getResultMethod = seqClass.getMethod("getResultItem");
                    Object resItemObj = getResultMethod.invoke(backingRecipe);
                    if (resItemObj instanceof ItemStack resStack && !resStack.isEmpty()) {
                        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(resStack.getItem());
                        String name = resStack.getHoverName().getString();
                        finalOutputs.add(CoreModelRecipe.Stack.item(itemId, name, resStack.getCount()));
                    }
                } catch (Throwable ignored) {
                    try {
                        Method getResultMethod = seqClass.getMethod("getResultItem", net.minecraft.core.RegistryAccess.class);
                    } catch (Throwable ignored2) {}
                }

                List<CoreModelRecipe.CompoundBuilder.LayerSpec> layers = new ArrayList<>();
                double totalDurationTicks = 0.0;
                double baseSU = 128.0;

                int globalStepNumber = 1;
                for (int loop = 0; loop < loops; loop++) {
                    for (Object stepObj : rawSteps) {
                        if (stepObj == null) continue;

                        Object subRecipe = null;
                        try {
                            Method getRecipeMethod = stepObj.getClass().getMethod("getRecipe");
                            subRecipe = getRecipeMethod.invoke(stepObj);
                        } catch (Throwable ignored) {
                            subRecipe = stepObj;
                        }

                        if (subRecipe == null) continue;

                        List<CoreModelRecipe.Stack> stepInputs = new ArrayList<>();
                        List<CoreModelRecipe.Stack> stepOutputs = new ArrayList<>();

                        if (globalStepNumber == 1 && baseIngredient != null && baseIngredient.getItems().length > 0) {
                            ItemStack firstStack = baseIngredient.getItems()[0];
                            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(firstStack.getItem());
                            String name = firstStack.getHoverName().getString();
                            stepInputs.add(CoreModelRecipe.Stack.item(itemId, name, firstStack.getCount() > 0 ? firstStack.getCount() : 1));
                        }

                        extractSubRecipeInputs(subRecipe, stepInputs);

                        int stepDuration = 20;
                        try {
                            Method durMethod = subRecipe.getClass().getMethod("getProcessingDuration");
                            Object durObj = durMethod.invoke(subRecipe);
                            if (durObj instanceof Number num && num.intValue() > 0) {
                                stepDuration = num.intValue();
                            }
                        } catch (Throwable ignored) {}

                        totalDurationTicks += stepDuration;

                        String stepTitle = "Step " + globalStepNumber;
                        if (loops > 1) {
                            stepTitle += " (Loop " + (loop + 1) + "/" + loops + ")";
                        }

                        boolean isLastStep = (loop == loops - 1) && (stepObj == rawSteps.get(rawSteps.size() - 1));
                        if (isLastStep) {
                            stepOutputs.addAll(finalOutputs);
                        }

                        ResourceLocation stepMachineIcon = extractStepMachineIcon(subRecipe);

                        layers.add(new CoreModelRecipe.CompoundBuilder.LayerSpec(
                                stepTitle,
                                stepMachineIcon,
                                stepDuration,
                                baseSU,
                                stepInputs,
                                stepOutputs
                        ));

                        globalStepNumber++;
                    }
                }

                if (layers.isEmpty()) return null;

                return CoreModelRecipe.CompoundBuilder.build(
                        defaultMachineName != null ? defaultMachineName : "Sequenced Assembly",
                        defaultMachineIcon != null ? defaultMachineIcon : ResourceLocation.tryParse("create:sequenced_assembly"),
                        totalDurationTicks,
                        baseSU,
                        tier != null ? tier : CoreModelTypes.Voltage.ULV,
                        layers,
                        startX,
                        startY
                );

            } catch (Throwable ignored) {
                return null;
            }
        }

        private static void extractSubRecipeInputs(Object subRecipe, List<CoreModelRecipe.Stack> collector) {
            if (subRecipe == null || collector == null) return;
            extractItemIngredients(subRecipe, collector);
            extractFluidIngredients(subRecipe, collector);
        }

        private static void extractItemIngredients(Object subRecipe, List<CoreModelRecipe.Stack> collector) {
            try {
                Method getIngredientsMethod = subRecipe.getClass().getMethod("getIngredients");
                Object ingListObj = getIngredientsMethod.invoke(subRecipe);
                if (ingListObj instanceof List<?> ingList) {
                    for (int i = 1; i < ingList.size(); i++) {
                        collectItemIngredient(ingList.get(i), collector);
                    }
                }
            } catch (Throwable ignored) {}
        }

        private static void collectItemIngredient(Object itemIng, List<CoreModelRecipe.Stack> collector) {
            if (!(itemIng instanceof Ingredient ing) || ing.getItems().length == 0) return;
            ItemStack st = ing.getItems()[0];
            if (st.isEmpty()) return;
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(st.getItem());
            collector.add(CoreModelRecipe.Stack.item(id, st.getHoverName().getString(), st.getCount() > 0 ? st.getCount() : 1));
        }

        private static void extractFluidIngredients(Object subRecipe, List<CoreModelRecipe.Stack> collector) {
            try {
                Method getFluidIngredientsMethod = subRecipe.getClass().getMethod("getFluidIngredients");
                Object fluidListObj = getFluidIngredientsMethod.invoke(subRecipe);
                if (fluidListObj instanceof List<?> fluidList) {
                    for (Object fIng : fluidList) {
                        collectFluidIngredient(fIng, collector);
                    }
                }
            } catch (Throwable ignored) {}
        }

        private static void collectFluidIngredient(Object fIng, List<CoreModelRecipe.Stack> collector) {
            if (fIng == null) return;
            try {
                long amount = readFluidAmount(fIng);
                ResourceLocation fluidId = extractFluidId(fIng);
                if (fluidId != null) {
                    collector.add(CoreModelRecipe.Stack.fluid(fluidId, fluidId.getPath(), amount));
                }
            } catch (Throwable ignored) {}
        }

        private static long readFluidAmount(Object fIng) {
            try {
                Method getRequiredAmount = fIng.getClass().getMethod("getRequiredAmount");
                Object amtObj = getRequiredAmount.invoke(fIng);
                return (amtObj instanceof Number n) ? n.longValue() : 1000L;
            } catch (Throwable ignored) {
                return 1000L;
            }
        }

        private static ResourceLocation extractFluidId(Object fIng) {
            try {
                Method getMatchingFluids = fIng.getClass().getMethod("getMatchingFluidStacks");
                Object mFluids = getMatchingFluids.invoke(fIng);
                if (!(mFluids instanceof List<?> fStacks) || fStacks.isEmpty()) return null;
                Object fStack = fStacks.get(0);
                Method getFluidMethod = fStack.getClass().getMethod("getFluid");
                Object fluidObj = getFluidMethod.invoke(fStack);
                if (fluidObj instanceof net.minecraft.world.level.material.Fluid fluid) {
                    return ForgeRegistries.FLUIDS.getKey(fluid);
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static final Map<ResourceLocation, ResourceLocation> SEQUENCED_STEP_MACHINES = Map.of(
                ResourceLocation.tryParse("create:deploying"), ResourceLocation.tryParse("create:deployer"),
                ResourceLocation.tryParse("create:filling"), ResourceLocation.tryParse("create:spout"),
                ResourceLocation.tryParse("create:pressing"), ResourceLocation.tryParse("create:mechanical_press"),
                ResourceLocation.tryParse("create:cutting"), ResourceLocation.tryParse("create:mechanical_saw")
        );

        private static final Map<String, ResourceLocation> STEP_CLASS_SIMPLE_NAME_MACHINES = Map.of(
                "DeployerApplicationRecipe", ResourceLocation.tryParse("create:deployer"),
                "FillingRecipe", ResourceLocation.tryParse("create:spout"),
                "PressingRecipe", ResourceLocation.tryParse("create:mechanical_press"),
                "CuttingRecipe", ResourceLocation.tryParse("create:mechanical_saw")
        );

        private static final ResourceLocation DEFAULT_STEP_MACHINE = ResourceLocation.tryParse("create:deployer");

        @SuppressWarnings("deprecation")
        public static ResourceLocation extractStepMachineIcon(Object subRecipe) {
            if (subRecipe == null) return null;

            String simpleName = subRecipe.getClass().getSimpleName();
            ResourceLocation classMatch = STEP_CLASS_SIMPLE_NAME_MACHINES.get(simpleName);
            if (classMatch != null) {
                return classMatch;
            }

            try {
                Method getSerializerM = subRecipe.getClass().getMethod("getSerializer");
                Object ser = getSerializerM.invoke(subRecipe);
                if (ser instanceof net.minecraft.world.item.crafting.RecipeSerializer<?> serializer) {
                    ResourceLocation sId = null;
                    if (ForgeRegistries.RECIPE_SERIALIZERS != null) {
                        sId = ForgeRegistries.RECIPE_SERIALIZERS.getKey(serializer);
                    }
                    if (sId == null && BuiltInRegistries.RECIPE_SERIALIZER != null) {
                        sId = BuiltInRegistries.RECIPE_SERIALIZER.getKey(serializer);
                    }
                    if (sId != null) {
                        ResourceLocation mapped = SEQUENCED_STEP_MACHINES.get(sId);
                        if (mapped != null) {
                            return mapped;
                        }
                    }
                }
            } catch (Throwable ignored) {}

            return DEFAULT_STEP_MACHINE;
        }
    }
}
