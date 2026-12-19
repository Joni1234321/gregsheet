package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.ModList;

/**
 * Mod Adapter facade for Thermal Systeams (boilers, steam generation, steam dynamos).
 * Manages boiler recipe parsing, water-to-steam scaling, and steam dynamo conversions.
 */
public class CompatSteam implements CoreMods.Adapter {

    private static final Set<Class<? extends CoreMods.Extension>> SUPPORTED_EXTENSIONS = Set.of(
            CoreMods.EnergySimulation.class,
            CoreMods.CompoundRecipes.class
    );

    @Override
    public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
        return SUPPORTED_EXTENSIONS;
    }

    @Override
    public String getModId() {
        return "systeams";
    }

    @Override
    public int getPriority() {
        return 110;
    }

    @Override
    public boolean isLoaded() {
        try {
            if (ModList.get() != null) {
                return ModList.get().isLoaded("systeams");
            }
        } catch (Throwable ignored) {}
        return true;
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        String ns = categoryId.getNamespace().toLowerCase();
        if (ns.equals("systeams")) return true;
        if (ns.equals("thermal") && CompatThermal.Augments.isBoilerItem(categoryId)) return true;
        return false;
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        if (node.getMachineIcon() != null) {
            String ns = node.getMachineIcon().getNamespace().toLowerCase();
            if (ns.equals("gtceu")) return false;
            if (ns.equals("systeams")) return true;
            if (ns.equals("thermal") && CompatThermal.Augments.isBoilerItem(node.getMachineIcon())) {
                return true;
            }
        }
        if (node.getRecipeCategoryId() != null && handlesCategory(node.getRecipeCategoryId())) {
            return true;
        }
        return false;
    }

    @Override
    public boolean supportsAddons(CoreModelNode node) {
        return true;
    }

    @Override
    public List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
        return List.of(CoreCatalogAddon.Category.THERMAL_AUGMENT, CoreCatalogAddon.Category.CUSTOM);
    }

    @Override
    public boolean isAddonCompatible(CoreModelNode node, CoreCatalogAddon addon) {
        if (node == null || addon == null) return false;
        if (addon.getCategory().equals(CoreCatalogAddon.Category.CUSTOM)) return true;
        return addon.getCategory().equals(CoreCatalogAddon.Category.THERMAL_AUGMENT);
    }

    @Override
    public boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        return CompatThermal.Augments.canInstallThermalAddon(node, addon, this::isAddonCompatible);
    }

    @Override
    public void onAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
        CompatThermal.Augments.onThermalAddonInstalled(node, addon);
    }

    @Override
    public void handleInstallAddon(CoreModelNode node, CoreCatalogAddon addon, boolean shiftClick) {
        CompatThermal.Augments.handleInstallThermalAddon(node, addon, shiftClick);
    }

    @Override
    public void handleUninstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        CompatThermal.Augments.handleUninstallThermalAddon(node, addon, this::onAddonRemoved);
    }

    @Override
    public void buildAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
        CompatThermal.Augments.buildThermalAddonTooltip(node, addon, isActiveAddon, tooltip);
    }

    @Override
    public void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
        // Systeams uses Thermal Augments
    }

    @Override
    public void enrichCapabilities(CoreCatalogCapabilities matrix, Object emiRecipeManager) {
        // Enriched through CoreCatalogCapabilities Thermal dynamo/machine detection
    }

    @Override
    public boolean adaptRecipeDetails(Object emiRecipeObj, Object backing, CoreModelRecipe.Details details) {
        return Recipes.adaptRecipeDetails(emiRecipeObj, backing, details, this);
    }

    public static boolean isSteamDynamo(Object backing, ResourceLocation catId) {
        return Recipes.isSteamDynamo(backing, catId);
    }

    public static boolean adaptSteamDynamoRecipe(Object backing, CoreModelRecipe.Details details, ResourceLocation catId) {
        return Recipes.adaptSteamDynamoRecipe(backing, details, catId);
    }

    public static boolean adaptBoilerRecipe(Object backing, CoreModelRecipe.Details details, ResourceLocation catId) {
        return Recipes.adaptBoilerRecipe(backing, details, catId);
    }

    public static double getSteamDynamoBasePowerRF() {
        return Recipes.getSteamDynamoBasePowerRF();
    }

    public static double getSteamRatio(ResourceLocation catId) {
        return Recipes.getSteamRatio(catId);
    }

    public static double getSpeedMultiplier(ResourceLocation catId) {
        return Recipes.getSpeedMultiplier(catId);
    }

    public static double getWaterToSteamRatio() {
        return Recipes.getWaterToSteamRatio();
    }

    public static double getBaseSteamPerTick(ResourceLocation catId) {
        return Recipes.getBaseSteamPerTick(catId);
    }

    @Override
    public CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
        double scaleFactor = Math.max(1, node.getCombinedParallelMultiplier());
        double powerMult = Math.max(0.01, node.getCombinedEutMultiplier());
        double fuelEnergyMult = Math.max(0.01, node.getCombinedDurationMultiplier());

        if (node.isGenerator()) {
            // Steam Dynamo Generator (Scales EU/t with scaleFactor * powerMult, duration with fuelEnergyMult / (scaleFactor * powerMult))
            double finalEut = node.getBaseEUt() * scaleFactor * powerMult;
            double rawDuration = node.getBaseDurationTicks() * fuelEnergyMult / (scaleFactor * powerMult);
            double finalDuration = Math.max(1.0, rawDuration);
            double batchesPerTick = (rawDuration < 1.0 && rawDuration > 0.0) ? (1.0 / rawDuration) : 1.0;
            return new CoreModelTypes.Overclock.OverclockResult(finalDuration, finalEut, batchesPerTick, 0);
        } else {
            // Systeams Boiler (0 EU/t Fluid Producer, duration scales with fuelEnergyMult / (scaleFactor * powerMult))
            double rawDuration = node.getBaseDurationTicks() * fuelEnergyMult / (scaleFactor * powerMult);
            double finalDuration = Math.max(1.0, rawDuration);
            double batchesPerTick = (rawDuration < 1.0 && rawDuration > 0.0) ? (1.0 / rawDuration) : 1.0;
            return new CoreModelTypes.Overclock.OverclockResult(finalDuration, 0.0, batchesPerTick, 0);
        }
    }

    @Override
    public String formatAddonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
        return "";
    }

    @Override
    public String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
        if (addon == null) return "";
        boolean isKit = (addon instanceof com.gtceu.calcboard.CompatThermal.AugmentAddon ta && ta.isUpgradeKit()) || addon.getParallelMultiplier() > 1;
        if (isKit) {
            return String.format("§d⚡%dx", addon.getParallelMultiplier());
        }
        if (addon.getDurationMultiplier() != 1.0 && addon.getEutMultiplier() != 1.0) {
            return String.format("§e⚡%.1fx ⏱%.1fx", addon.getEutMultiplier(), addon.getDurationMultiplier());
        }
        if (addon.getEutMultiplier() != 1.0) {
            return String.format("§e⚡%.1fx", addon.getEutMultiplier());
        }
        if (addon.getDurationMultiplier() != 1.0) {
            return String.format("§a⏱%.1fx", addon.getDurationMultiplier());
        }
        return "";
    }

    @Override
    public int computeEffectiveParallel(CoreModelNode node) {
        return Math.max(1, node.getParallel());
    }

    @Override
    public double computeSingleMachinePower(CoreModelNode node) {
        if (node == null) return 0.0;
        return node.getOverclockResult().eut();
    }

    @Override
    public String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
        if (node == null) return "";
        if (node.isGenerator() || node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) {
            double rfRate = node.getEffectiveTotalEUt();
            String rfStr = node.isGenerator()
                    ? String.format(java.util.Locale.ROOT, "§a+%,.0f RF/t", rfRate)
                    : String.format(java.util.Locale.ROOT, "§e%,.0f RF/t", rfRate);
            if (node.getEfficiency() < 0.999) {
                return String.format(java.util.Locale.ROOT, "§e⚡%.0f%% %s", node.getEfficiency() * 100.0, rfStr);
            }
            return rfStr;
        }
        if (node.getEfficiency() < 0.999) {
            return String.format(java.util.Locale.ROOT, "§e♨%.0f%%", node.getEfficiency() * 100.0);
        }
        double steamRate = 0.0;
        for (var entry : node.calculateEffectiveOutputRates().entrySet()) {
            if (entry.getKey().isFluid() && isSteamFluid(entry.getKey().getId())) {
                steamRate += entry.getValue();
            }
        }
        if (steamRate > 0) {
            return String.format(java.util.Locale.ROOT, "§b♨ +%s Steam", formatSteamRate(steamRate));
        }
        return "§6♨";
    }

    private String formatSteamRate(double steamRate) {
        if (steamRate >= 1000.0) {
            return com.gtceu.calcboard.CoreUtil.Numbers.formatCompactNumber(steamRate / 1000.0) + " B/s";
        } else {
            return com.gtceu.calcboard.CoreUtil.Numbers.formatCompactNumber(steamRate) + " mB/s";
        }
    }

    @Override
    public List<Component> buildEnergyTooltip(CoreModelNode node) {
        List<Component> tooltipLines = new java.util.ArrayList<>();
        if (node == null) return tooltipLines;
        if (node.isGenerator() || node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE) {
            double totPower = node.getEffectiveTotalEUt();
            tooltipLines.add(Component.literal("§a⚡ " + Component.translatable("gui.gtcalcboard.dynamo_badge").getString()));
            tooltipLines.add(Component.literal(String.format(java.util.Locale.ROOT, "§7Total Generation: §a+%,.2f RF/t §7(§a+%,.2f EU/t eq§7)", totPower, totPower / 4.0)));
            tooltipLines.add(Component.literal(String.format(java.util.Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
            return tooltipLines;
        }
        tooltipLines.add(Component.literal("§6♨ " + Component.translatable("gui.gtcalcboard.boiler_badge").getString()));
        double steamRate = 0.0;
        for (var entry : node.calculateEffectiveOutputRates().entrySet()) {
            if (entry.getKey().isFluid() && isSteamFluid(entry.getKey().getId())) {
                steamRate += entry.getValue();
            }
        }
        if (steamRate > 0) {
            tooltipLines.add(Component.literal(String.format(java.util.Locale.ROOT, "§7Total Steam: §b+%,.2f mB/s §7(§b+%,.2f mB/t§7)", steamRate, steamRate / 20.0)));
        }
        tooltipLines.add(Component.literal(String.format(java.util.Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
        return tooltipLines;
    }

    private static final java.util.Set<ResourceLocation> WATER_FLUID_IDS = java.util.Set.of(
            ResourceLocation.tryParse("minecraft:water"),
            ResourceLocation.tryParse("minecraft:flowing_water")
    );
    private static final java.util.Set<ResourceLocation> STEAM_FLUID_IDS = java.util.Set.of(
            ResourceLocation.tryParse("gtceu:steam"),
            ResourceLocation.tryParse("thermal:steam"),
            ResourceLocation.tryParse("systeams:steamier"),
            ResourceLocation.tryParse("systeams:steamiest"),
            ResourceLocation.tryParse("systeams:steamiester"),
            ResourceLocation.tryParse("systeams:steamiestest")
    );

    private static boolean isWaterFluid(ResourceLocation id) {
        if (id == null) return false;
        return WATER_FLUID_IDS.contains(id) || id.getPath().equals("water");
    }

    private static boolean isSteamFluid(ResourceLocation id) {
        if (id == null) return false;
        return STEAM_FLUID_IDS.contains(id) || id.getPath().equals("steam");
    }

    @Override
    public double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        if (node == null || stack == null) return defaultRate;
        double fuelEnergyMult = Math.max(0.01, node.getCombinedDurationMultiplier());
        if (isInput && stack.isFluid() && isWaterFluid(stack.getId())) {
            return defaultRate * fuelEnergyMult;
        }
        if (!isInput && stack.isFluid() && isSteamFluid(stack.getId())) {
            return defaultRate * fuelEnergyMult;
        }
        return defaultRate;
    }

    @Override
    public double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        if (node == null || stack == null) return defaultRate;
        double fuelEnergyMult = Math.max(0.01, node.getCombinedDurationMultiplier());
        if (isInput && stack.isFluid() && isWaterFluid(stack.getId())) {
            return defaultRate * fuelEnergyMult;
        }
        if (!isInput && stack.isFluid() && isSteamFluid(stack.getId())) {
            return defaultRate * fuelEnergyMult;
        }
        return defaultRate;
    }

    /**
     * Handles Systeams recipe adaptation, boiler boiling physics, and steam dynamo statistics.
     */
    public static class Recipes {

        private static final Map<String, ResourceLocation> DYNAMO_BOILER_TYPES = Map.of(
                "lapidary", ResourceLocation.tryParse("systeams:lapidary"),
                "stirling", ResourceLocation.tryParse("systeams:stirling"),
                "compression", ResourceLocation.tryParse("systeams:compression"),
                "gourmand", ResourceLocation.tryParse("systeams:gourmand"),
                "magmatic", ResourceLocation.tryParse("systeams:magmatic"),
                "pneumatic", ResourceLocation.tryParse("systeams:pneumatic"),
                "disenchantment", ResourceLocation.tryParse("systeams:disenchantment")
        );

        private static final Map<ResourceLocation, ResourceLocation> KNOWN_BOILER_CATEGORY_MAP = Map.ofEntries(
                Map.entry(ResourceLocation.tryParse("thermal:lapidary_fuel"), ResourceLocation.tryParse("systeams:lapidary")),
                Map.entry(ResourceLocation.tryParse("thermal:stirling_fuel"), ResourceLocation.tryParse("systeams:stirling")),
                Map.entry(ResourceLocation.tryParse("thermal:compression_fuel"), ResourceLocation.tryParse("systeams:compression")),
                Map.entry(ResourceLocation.tryParse("thermal:gourmand_fuel"), ResourceLocation.tryParse("systeams:gourmand")),
                Map.entry(ResourceLocation.tryParse("thermal:magmatic_fuel"), ResourceLocation.tryParse("systeams:magmatic")),
                Map.entry(ResourceLocation.tryParse("thermal:pneumatic_fuel"), ResourceLocation.tryParse("systeams:pneumatic")),
                Map.entry(ResourceLocation.tryParse("thermal:disenchantment_fuel"), ResourceLocation.tryParse("systeams:disenchantment")),
                Map.entry(ResourceLocation.tryParse("systeams:lapidary_boiler"), ResourceLocation.tryParse("systeams:lapidary")),
                Map.entry(ResourceLocation.tryParse("systeams:stirling_boiler"), ResourceLocation.tryParse("systeams:stirling")),
                Map.entry(ResourceLocation.tryParse("systeams:compression_boiler"), ResourceLocation.tryParse("systeams:compression")),
                Map.entry(ResourceLocation.tryParse("systeams:gourmand_boiler"), ResourceLocation.tryParse("systeams:gourmand")),
                Map.entry(ResourceLocation.tryParse("systeams:magmatic_boiler"), ResourceLocation.tryParse("systeams:magmatic")),
                Map.entry(ResourceLocation.tryParse("systeams:pneumatic_boiler"), ResourceLocation.tryParse("systeams:pneumatic")),
                Map.entry(ResourceLocation.tryParse("systeams:disenchantment_boiler"), ResourceLocation.tryParse("systeams:disenchantment")),
                Map.entry(ResourceLocation.tryParse("thermal:dynamo_lapidary"), ResourceLocation.tryParse("systeams:lapidary")),
                Map.entry(ResourceLocation.tryParse("thermal:dynamo_stirling"), ResourceLocation.tryParse("systeams:stirling")),
                Map.entry(ResourceLocation.tryParse("thermal:dynamo_compression"), ResourceLocation.tryParse("systeams:compression")),
                Map.entry(ResourceLocation.tryParse("thermal:dynamo_gourmand"), ResourceLocation.tryParse("systeams:gourmand")),
                Map.entry(ResourceLocation.tryParse("thermal:dynamo_magmatic"), ResourceLocation.tryParse("systeams:magmatic")),
                Map.entry(ResourceLocation.tryParse("thermal:dynamo_pneumatic"), ResourceLocation.tryParse("systeams:pneumatic")),
                Map.entry(ResourceLocation.tryParse("thermal:dynamo_disenchantment"), ResourceLocation.tryParse("systeams:disenchantment")),
                Map.entry(ResourceLocation.tryParse("systeams:boiling/lapidary"), ResourceLocation.tryParse("systeams:lapidary")),
                Map.entry(ResourceLocation.tryParse("systeams:boiling/stirling"), ResourceLocation.tryParse("systeams:stirling")),
                Map.entry(ResourceLocation.tryParse("systeams:boiling/compression"), ResourceLocation.tryParse("systeams:compression")),
                Map.entry(ResourceLocation.tryParse("systeams:boiling/gourmand"), ResourceLocation.tryParse("systeams:gourmand")),
                Map.entry(ResourceLocation.tryParse("systeams:boiling/magmatic"), ResourceLocation.tryParse("systeams:magmatic")),
                Map.entry(ResourceLocation.tryParse("systeams:boiling/pneumatic"), ResourceLocation.tryParse("systeams:pneumatic")),
                Map.entry(ResourceLocation.tryParse("systeams:boiling/disenchantment"), ResourceLocation.tryParse("systeams:disenchantment"))
        );

        private static final java.util.Set<ResourceLocation> STEAM_DYNAMO_IDS = java.util.Set.of(
                ResourceLocation.tryParse("thermal:dynamo_steam"),
                ResourceLocation.tryParse("systeams:steam_dynamo"),
                ResourceLocation.tryParse("thermal:steam"),
                ResourceLocation.tryParse("systeams:steam")
        );

        private static final Map<ResourceLocation, String> SYSTEAMS_FLUID_NAMES = Map.of(
                ResourceLocation.tryParse("systeams:steamier"), "Warm Steam",
                ResourceLocation.tryParse("systeams:steamiest"), "Hot Steam",
                ResourceLocation.tryParse("systeams:steamiester"), "Superhot Steam",
                ResourceLocation.tryParse("systeams:steamiestest"), "Plasma",
                ResourceLocation.tryParse("minecraft:water"), "Water",
                ResourceLocation.tryParse("gtceu:steam"), "Steam"
        );

        private static final double DEFAULT_STEAM_DYNAMO_BASE_POWER = 400.0;
        private static final double DEFAULT_STEAM_RATIO = 0.5;
        private static final double DEFAULT_SPEED_MULTIPLIER = 15.0;
        private static final double DEFAULT_WATER_TO_STEAM_RATIO = 0.25;

        private static java.util.function.DoubleSupplier steamDynamoBasePowerSupplier = () -> DEFAULT_STEAM_DYNAMO_BASE_POWER;
        private static final Map<String, java.util.function.DoubleSupplier> STEAM_RATIO_SUPPLIERS = new java.util.concurrent.ConcurrentHashMap<>();
        private static final Map<String, java.util.function.DoubleSupplier> SPEED_MULTIPLIER_SUPPLIERS = new java.util.concurrent.ConcurrentHashMap<>();

        private static Object boilingRecipeManagerInstance;
        private static Method boilingRecipeManagerBoilMethod;
        private static Method boiledFluidRatioMethod;
        private static Method boiledFluidOutputMethod;
        private static Method configValueGetMethod;
        private static Class<?> systeamsConfigClass;

        static {
            initReflectionCache();
        }

        private static void initReflectionCache() {
            try {
                systeamsConfigClass = Class.forName("chiefarug.mods.systeams.SysteamsConfig");
                Field basePowerField = systeamsConfigClass.getDeclaredField("STEAM_DYNAMO_BASE_POWER");
                Object basePowerVal = basePowerField.get(null);
                if (basePowerVal != null) {
                    configValueGetMethod = basePowerVal.getClass().getMethod("get");
                    steamDynamoBasePowerSupplier = () -> {
                        try {
                            Object res = configValueGetMethod.invoke(basePowerVal);
                            if (res instanceof Number n) return n.doubleValue();
                        } catch (Throwable ignored) {}
                        return DEFAULT_STEAM_DYNAMO_BASE_POWER;
                    };
                }
            } catch (Throwable ignored) {}

            try {
                Class<?> brmCls = Class.forName("chiefarug.mods.systeams.recipe.BoilingRecipeManager");
                Method instanceM = brmCls.getMethod("instance");
                boilingRecipeManagerInstance = instanceM.invoke(null);
                if (boilingRecipeManagerInstance != null) {
                    try {
                        boilingRecipeManagerBoilMethod = brmCls.getMethod("boil", FluidStack.class);
                    } catch (NoSuchMethodException e) {
                        boilingRecipeManagerBoilMethod = brmCls.getMethod("getBoiledFluid", FluidStack.class);
                    }
                }
            } catch (Throwable ignored) {}
        }

        private static java.util.function.DoubleSupplier resolveConfigFieldSupplier(String fieldName, double defaultVal) {
            if (systeamsConfigClass == null || configValueGetMethod == null) return () -> defaultVal;
            try {
                Field f = systeamsConfigClass.getDeclaredField(fieldName);
                Object val = f.get(null);
                if (val != null) {
                    return () -> {
                        try {
                            Object res = configValueGetMethod.invoke(val);
                            if (res instanceof Number n) return n.doubleValue();
                        } catch (Throwable ignored) {}
                        return defaultVal;
                    };
                }
            } catch (Throwable ignored) {}
            return () -> defaultVal;
        }

        public static boolean adaptRecipeDetails(Object emiRecipeObj, Object backing, CoreModelRecipe.Details details, CompatSteam adapter) {
            ResourceLocation catId = null;
            if (com.gtceu.calcboard.CoreUtil.ModCompat.isEmiLoaded()) {
                catId = EmiSysteamsHelper.getCategoryId(emiRecipeObj);
            }
            if (catId == null || !adapter.handlesCategory(catId)) {
                return false;
            }

            if (isSteamDynamo(backing, catId)) {
                return adaptSteamDynamoRecipe(backing, details, catId);
            }

            return adaptBoilerRecipe(backing, details, catId);
        }

        private static class EmiSysteamsHelper {
            private static ResourceLocation getCategoryId(Object emiRecipeObj) {
                if (emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe recipe && recipe.getCategory() != null) {
                    return recipe.getCategory().getId();
                }
                return null;
            }
        }

        public static boolean isSteamDynamo(Object backing, ResourceLocation catId) {
            if (CompatThermal.Augments.isDynamoRecipe(backing)) {
                return true;
            }
            if (catId != null && CompatThermal.Augments.isDynamoItem(catId)) {
                return true;
            }
            return false;
        }

        public static boolean adaptSteamDynamoRecipe(Object backing, CoreModelRecipe.Details details, ResourceLocation catId) {
            long energyRF = CompatThermal.extractEnergyRF(backing);
            if (energyRF <= 0) return false;

            double basePowerRF = getSteamDynamoBasePowerRF();
            details.isGenerator = true;
            details.energyType = CoreModelTypes.Energy.ELECTRIC_FE;
            details.eut = basePowerRF;
            details.durationTicks = Math.max(1.0, (double) energyRF / basePowerRF);
            details.tier = CoreModelTypes.Voltage.LV;
            details.overrideOutputs = false;
            return true;
        }

        public static boolean adaptBoilerRecipe(Object backing, CoreModelRecipe.Details details, ResourceLocation catId) {
            long energyRF = CompatThermal.extractEnergyRF(backing);
            if (energyRF <= 0) return false;

            ResourceLocation effectiveCat = catId;
            if (effectiveCat == null || com.gtceu.calcboard.CompatGregtechPower.Boilers.isBoilerCategory(effectiveCat)) {
                effectiveCat = resolveEffectiveBoilerCategory(backing, catId);
            }

            double steamRatio = getSteamRatio(effectiveCat);
            double waterToSteamRatio = getWaterToSteamRatio();
            double baseSteamPerTick = getBaseSteamPerTick(effectiveCat);

            double totalSteam = (double) energyRF * steamRatio;
            double totalWater = totalSteam * waterToSteamRatio;

            details.overrideOutputs = true;
            details.customOutputs.clear();
            details.customOutputs.add(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", totalSteam));
            CoreModelRecipe.Stack waterIn = CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", totalWater);
            waterIn.setAlternatives(getAllBoilingFluidInputs());
            details.extraInputs.add(waterIn);

            details.isGenerator = false;
            details.eut = 0.0;
            details.energyType = CoreModelTypes.Energy.HEAT_OR_SELF;
            details.durationTicks = Math.max(1.0, totalSteam / baseSteamPerTick);
            details.tier = CoreModelTypes.Voltage.LV;

            return true;
        }

        private static ResourceLocation resolveEffectiveBoilerCategory(Object backing, ResourceLocation fallbackCatId) {
            if (fallbackCatId != null) {
                ResourceLocation mapped = KNOWN_BOILER_CATEGORY_MAP.get(fallbackCatId);
                if (mapped != null) return mapped;
            }
            if (backing instanceof net.minecraft.world.item.crafting.Recipe<?> recipe) {
                ResourceLocation recipeId = recipe.getId();
                ResourceLocation mapped = KNOWN_BOILER_CATEGORY_MAP.get(recipeId);
                if (mapped != null) return mapped;
            }
            return fallbackCatId;
        }

        public record BoiledFluidResult(ResourceLocation outputFluidId, String outputName, double waterToSteamRatio, double customRatioMult) {}

        public static List<ResourceLocation> getAllBoilingFluidInputs() {
            List<ResourceLocation> list = new java.util.ArrayList<>();
            list.add(ResourceLocation.tryParse("minecraft:water"));

            if (com.gtceu.calcboard.CoreUtil.ModCompat.isThermalLoaded()) {
                ResourceLocation steam = ResourceLocation.tryParse("thermal:steam");
                if (!list.contains(steam)) list.add(steam);
            }
            if (com.gtceu.calcboard.CoreUtil.ModCompat.isSysteamsLoaded()) {
                ResourceLocation sysSteam = ResourceLocation.tryParse("systeams:steam");
                ResourceLocation steamier = ResourceLocation.tryParse("systeams:steamier");
                ResourceLocation steamiest = ResourceLocation.tryParse("systeams:steamiest");
                ResourceLocation steamiester = ResourceLocation.tryParse("systeams:steamiester");
                if (!list.contains(sysSteam)) list.add(sysSteam);
                if (!list.contains(steamier)) list.add(steamier);
                if (!list.contains(steamiest)) list.add(steamiest);
                if (!list.contains(steamiester)) list.add(steamiester);
            }

            return list;
        }

        public static BoiledFluidResult getBoiledResult(ResourceLocation inputFluidId, ResourceLocation boilerCatId) {
            if (inputFluidId == null) {
                inputFluidId = ResourceLocation.tryParse("minecraft:water");
            }

            BoiledFluidResult modResult = extractBoiledResultFromMod(inputFluidId);
            if (modResult != null) {
                return modResult;
            }

            if (com.gtceu.calcboard.CoreUtil.ModCompat.isSysteamsLoaded()) {
                String path = inputFluidId.getPath();
                if ("steam".equals(path)) {
                    return new BoiledFluidResult(ResourceLocation.tryParse("systeams:steamier"), "Warm Steam", getWaterToSteamRatio(), 1.0);
                }
                if ("steamier".equals(path) || "warm_steam".equals(path)) {
                    return new BoiledFluidResult(ResourceLocation.tryParse("systeams:steamiest"), "Hot Steam", getWaterToSteamRatio(), 1.0);
                }
                if ("steamiest".equals(path) || "hot_steam".equals(path)) {
                    return new BoiledFluidResult(ResourceLocation.tryParse("systeams:steamiester"), "Superhot Steam", getWaterToSteamRatio(), 1.0);
                }
                if ("steamiester".equals(path) || "superhot_steam".equals(path)) {
                    return new BoiledFluidResult(ResourceLocation.tryParse("systeams:steamiestest"), "Plasma", getWaterToSteamRatio(), 1.0);
                }
            }

            ResourceLocation steamId = ResourceLocation.tryParse("gtceu:steam");
            return new BoiledFluidResult(steamId, "Steam", getWaterToSteamRatio(), 1.0);
        }

        private static BoiledFluidResult extractBoiledResultFromMod(ResourceLocation inputFluidId) {
            if (boilingRecipeManagerInstance == null || boilingRecipeManagerBoilMethod == null) return null;
            try {
                net.minecraft.world.level.material.Fluid fluid = net.minecraftforge.registries.ForgeRegistries.FLUIDS.getValue(inputFluidId);
                if (fluid != null && fluid != Fluids.EMPTY) {
                    Object boiled = boilingRecipeManagerBoilMethod.invoke(boilingRecipeManagerInstance, new FluidStack(fluid, 1000));
                    if (boiled != null) {
                        if (boiledFluidRatioMethod == null) {
                            boiledFluidRatioMethod = boiled.getClass().getMethod("inToOutRatio");
                        }
                        Object ratioObj = boiledFluidRatioMethod.invoke(boiled);
                        double ratio = (ratioObj instanceof Number n) ? n.doubleValue() : DEFAULT_WATER_TO_STEAM_RATIO;

                        if (boiledFluidOutputMethod == null) {
                            try {
                                boiledFluidOutputMethod = boiled.getClass().getMethod("fluidOut");
                            } catch (NoSuchMethodException e) {
                                boiledFluidOutputMethod = boiled.getClass().getMethod("fluid");
                            }
                        }
                        Object outFluidObj = boiledFluidOutputMethod.invoke(boiled);
                        if (outFluidObj instanceof FluidStack fs && !fs.isEmpty()) {
                            ResourceLocation outId = net.minecraftforge.registries.ForgeRegistries.FLUIDS.getKey(fs.getFluid());
                            String outName = fs.getDisplayName().getString();
                            return new BoiledFluidResult(outId, outName, ratio, 1.0);
                        }
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }

        public static String getFluidDisplayName(ResourceLocation fluidId) {
            if (fluidId == null) return "";
            try {
                var fluid = net.minecraftforge.registries.ForgeRegistries.FLUIDS.getValue(fluidId);
                if (fluid != null && fluid != Fluids.EMPTY) {
                    String name = fluid.getFluidType().getDescription().getString();
                    if (name != null && !name.isEmpty()) {
                        return name;
                    }
                }
            } catch (Throwable ignored) {}

            String staticName = SYSTEAMS_FLUID_NAMES.get(fluidId);
            if (staticName != null) {
                return staticName;
            }
            return fluidId.getPath();
        }

        public static boolean isDynamoToBoilerConvertible(CoreModelNode node) {
            if (node == null) return false;
            if (!com.gtceu.calcboard.CoreUtil.ModCompat.isSysteamsLoaded()) return false;
            if (isSteamDynamoNode(node)) return false;

            String type = getDynamoBoilerType(node);
            return type != null && !type.isEmpty();
        }

        public static boolean isSteamDynamoNode(CoreModelNode node) {
            if (node == null) return false;
            if (node.getMachineIcon() != null && STEAM_DYNAMO_IDS.contains(node.getMachineIcon())) return true;
            if (node.getRecipeCategoryId() != null && STEAM_DYNAMO_IDS.contains(node.getRecipeCategoryId())) return true;
            return false;
        }

        public static String getDynamoBoilerType(CoreModelNode node) {
            if (node == null) return null;
            if (node.getMachineIcon() != null) {
                ResourceLocation mapped = KNOWN_BOILER_CATEGORY_MAP.get(node.getMachineIcon());
                if (mapped != null) return mapped.getPath();
            }
            if (node.getRecipeCategoryId() != null) {
                ResourceLocation mapped = KNOWN_BOILER_CATEGORY_MAP.get(node.getRecipeCategoryId());
                if (mapped != null) return mapped.getPath();
                if (DYNAMO_BOILER_TYPES.containsKey(node.getRecipeCategoryId().getPath())) {
                    return node.getRecipeCategoryId().getPath();
                }
            }
            return null;
        }

        public static void toggleDynamoBoilerMode(CoreModelNode node) {
            if (!isDynamoToBoilerConvertible(node)) return;

            boolean isDynamoMode = node.isGenerator() || node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE;
            String type = getDynamoBoilerType(node);
            ResourceLocation catRef = ResourceLocation.tryParse("systeams:" + type);

            if (isDynamoMode) {
                double energyRF = node.getProperties().get(com.gtceu.calcboard.CompatThermal.Properties.THERMAL_BASE_ENERGY_RF);
                if (energyRF <= 0) {
                    energyRF = node.getBaseDurationTicks() * node.getBaseEUt();
                    if (energyRF <= 0) {
                        energyRF = 200.0 * 20.0;
                    }
                    node.getProperties().set(com.gtceu.calcboard.CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, energyRF);
                }

                double steamRatio = getSteamRatio(catRef);
                double baseSteamPerTick = getBaseSteamPerTick(catRef);
                ResourceLocation defFluid = ResourceLocation.tryParse("minecraft:water");
                BoiledFluidResult boiled = getBoiledResult(defFluid, catRef);

                double totalSteam = energyRF * steamRatio * boiled.customRatioMult();
                double totalWater = totalSteam * boiled.waterToSteamRatio();
                double durationTicks = Math.max(1.0, totalSteam / baseSteamPerTick);

                List<CoreModelRecipe.Stack> fuelInputs = new java.util.ArrayList<>();
                for (CoreModelRecipe.Stack in : node.getInputs()) {
                    if (!in.isFluid()) {
                        fuelInputs.add(in.copy());
                    }
                }
                node.clearInputs();
                for (CoreModelRecipe.Stack fuel : fuelInputs) {
                    node.addInput(fuel);
                }

                CoreModelRecipe.Stack fluidIn = CoreModelRecipe.Stack.fluid(defFluid, "Water", totalWater);
                fluidIn.setAlternatives(getAllBoilingFluidInputs());
                node.addInput(fluidIn);

                node.clearOutputs();
                node.addOutput(CoreModelRecipe.Stack.fluid(boiled.outputFluidId(), boiled.outputName(), totalSteam));

                node.setMachineIcon(ResourceLocation.tryParse("systeams:" + type + "_boiler"));
                if (node.getRecipeCategoryId() == null || node.getRecipeCategoryId().getPath().equals("boiling")) {
                    node.setRecipeCategoryId(ResourceLocation.tryParse("thermal:" + type + "_fuel"));
                }
                node.setGenerator(false);
                node.setEnergyType(CoreModelTypes.Energy.HEAT_OR_SELF);
                node.setBaseEUt(0.0);
                node.setBaseDurationTicks(durationTicks);

                if (type != null && !type.isEmpty()) {
                    String boilerName = Character.toUpperCase(type.charAt(0)) + type.substring(1) + " Boiler";
                    node.setName(boilerName);
                }

                node.setBaseSpec(CoreModelRecipe.Spec.of(
                        node.getId(),
                        node.getRecipeCategoryId(),
                        durationTicks,
                        0.0,
                        node.getInputs(),
                        node.getOutputs()
                ));
            } else {
                double energyRF = node.getProperties().get(com.gtceu.calcboard.CompatThermal.Properties.THERMAL_BASE_ENERGY_RF);
                if (energyRF <= 0) {
                    double totalSteam = 0.0;
                    for (CoreModelRecipe.Stack out : node.getOutputs()) {
                        if (out.isFluid()) totalSteam += out.getAmount();
                    }
                    double steamRatio = getSteamRatio(catRef);
                    energyRF = steamRatio > 0 ? (totalSteam / steamRatio) : 300000.0;
                    node.getProperties().set(com.gtceu.calcboard.CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, energyRF);
                }

                double basePowerRF = CompatThermal.Augments.getThermalDynamoBasePowerRF(null);
                double durationTicks = Math.max(1.0, energyRF / basePowerRF);

                List<CoreModelRecipe.Stack> fuelInputs = new java.util.ArrayList<>();
                for (CoreModelRecipe.Stack in : node.getInputs()) {
                    if (!in.isFluid()) {
                        fuelInputs.add(in.copy());
                    }
                }
                node.clearInputs();
                for (CoreModelRecipe.Stack fuel : fuelInputs) {
                    node.addInput(fuel);
                }

                node.clearOutputs();

                node.setMachineIcon(ResourceLocation.tryParse("thermal:dynamo_" + type));
                node.setRecipeCategoryId(ResourceLocation.tryParse("thermal:" + type + "_fuel"));
                node.setGenerator(true);
                node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
                node.setBaseEUt(basePowerRF);
                node.setBaseDurationTicks(durationTicks);

                if (type != null && !type.isEmpty()) {
                    String dynamoName = Character.toUpperCase(type.charAt(0)) + type.substring(1) + " Dynamo";
                    node.setName(dynamoName);
                }

                node.setBaseSpec(CoreModelRecipe.Spec.of(
                        node.getId(),
                        node.getRecipeCategoryId(),
                        durationTicks,
                        basePowerRF,
                        node.getInputs(),
                        node.getOutputs()
                ));
            }
        }

        public static void updateBoilerFluidRecipe(CoreModelNode node, ResourceLocation selectedFluidId) {
            if (node == null || selectedFluidId == null) {
                return;
            }

            String type = getDynamoBoilerType(node);
            ResourceLocation catRef = ResourceLocation.tryParse("systeams:" + type);

            double energyRF = node.getProperties().get(com.gtceu.calcboard.CompatThermal.Properties.THERMAL_BASE_ENERGY_RF);
            if (energyRF <= 0) {
                double totalSteam = 0.0;
                for (CoreModelRecipe.Stack out : node.getOutputs()) {
                    if (out.isFluid()) totalSteam += out.getAmount();
                }
                double steamRatio = getSteamRatio(catRef);
                energyRF = steamRatio > 0 ? (totalSteam / steamRatio) : 300000.0;
                node.getProperties().set(com.gtceu.calcboard.CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, energyRF);
            }

            double steamRatio = getSteamRatio(catRef);
            double baseSteamPerTick = getBaseSteamPerTick(catRef);
            BoiledFluidResult boiled = getBoiledResult(selectedFluidId, catRef);

            double totalBoiledFluid = energyRF * steamRatio * boiled.customRatioMult();
            double totalInputFluid = totalBoiledFluid * boiled.waterToSteamRatio();
            double durationTicks = Math.max(1.0, totalBoiledFluid / baseSteamPerTick);

            for (int i = 0; i < node.getInputs().size(); i++) {
                CoreModelRecipe.Stack in = node.getInputs().get(i);
                if (in.isFluid()) {
                    String inName = getFluidDisplayName(selectedFluidId);
                    CoreModelRecipe.Stack updatedIn = CoreModelRecipe.Stack.fluid(selectedFluidId, inName, totalInputFluid);
                    updatedIn.setAlternatives(in.getAlternatives());
                    updatedIn.selectAlternative(selectedFluidId);
                    node.getInputs().set(i, updatedIn);
                    break;
                }
            }

            node.clearOutputs();
            node.addOutput(CoreModelRecipe.Stack.fluid(boiled.outputFluidId(), boiled.outputName(), totalBoiledFluid));
            node.setBaseDurationTicks(durationTicks);
            node.setBaseSpec(CoreModelRecipe.Spec.of(
                    node.getId(),
                    node.getRecipeCategoryId(),
                    durationTicks,
                    node.getBaseEUt(),
                    node.getInputs(),
                    node.getOutputs()
            ));
        }

        public static double getSteamDynamoBasePowerRF() {
            return steamDynamoBasePowerSupplier.getAsDouble();
        }

        public static double getSteamRatio(ResourceLocation catId) {
            if (catId == null) return DEFAULT_STEAM_RATIO;
            String path = catId.getPath().toLowerCase(java.util.Locale.ROOT);
            String cleaned = path.replace("_fuel", "").replace("dynamo_", "").replace("_boiler", "").replace("boiler_", "").replace("dynamo", "");
            return STEAM_RATIO_SUPPLIERS.computeIfAbsent(cleaned, k -> {
                String fieldName = "STEAM_RATIO_" + k.toUpperCase(java.util.Locale.ROOT);
                return resolveConfigFieldSupplier(fieldName, DEFAULT_STEAM_RATIO);
            }).getAsDouble();
        }

        public static double getSpeedMultiplier(ResourceLocation catId) {
            if (catId == null) return DEFAULT_SPEED_MULTIPLIER;
            String path = catId.getPath().toLowerCase(java.util.Locale.ROOT);
            String cleaned = path.replace("_fuel", "").replace("dynamo_", "").replace("_boiler", "").replace("boiler_", "").replace("dynamo", "");
            double fallback = "stirling".equals(cleaned) ? 5.0 : DEFAULT_SPEED_MULTIPLIER;
            return SPEED_MULTIPLIER_SUPPLIERS.computeIfAbsent(cleaned, k -> {
                String fieldName = "SPEED_" + k.toUpperCase(java.util.Locale.ROOT);
                return resolveConfigFieldSupplier(fieldName, fallback);
            }).getAsDouble();
        }

        public static double getWaterToSteamRatio() {
            BoiledFluidResult boiled = extractBoiledResultFromMod(ResourceLocation.tryParse("minecraft:water"));
            return boiled != null && boiled.waterToSteamRatio() > 0 ? boiled.waterToSteamRatio() : DEFAULT_WATER_TO_STEAM_RATIO;
        }

        public static double getBaseSteamPerTick(ResourceLocation catId) {
            double baseProcessTick = 20.0;
            double speedMult = getSpeedMultiplier(catId);
            if (speedMult > 50.0) {
                speedMult = speedMult / 10.0;
            }
            double steamRatio = getSteamRatio(catId);
            return Math.max(1.0, baseProcessTick * speedMult * steamRatio);
        }
    }
}
