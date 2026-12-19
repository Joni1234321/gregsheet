package com.gtceu.calcboard;

import java.lang.reflect.Method;
import java.util.*;
import java.util.function.DoubleSupplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

/** Thermal Systeams: boilers that turn dynamo fuel into steam, and the steam dynamo. */
public class CompatSteam implements CoreMods.Adapter {

    @Override
    public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
        return Set.of(CoreMods.EnergySimulation.class, CoreMods.CompoundRecipes.class);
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
        return Compat.anyModLoaded(false, "systeams");
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        String ns = categoryId.getNamespace();
        return ns.equals("systeams") || (ns.equals("thermal") && CompatThermal.Augments.isBoilerItem(categoryId));
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        ResourceLocation icon = node.getMachineIcon();
        if (icon != null) {
            String ns = icon.getNamespace();
            if (ns.equals("gtceu")) return false;
            if (ns.equals("systeams") || (ns.equals("thermal") && CompatThermal.Augments.isBoilerItem(icon))) return true;
        }
        return handlesCategory(node.getRecipeCategoryId());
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
    public boolean adaptRecipeDetails(Object emiRecipeObj, Object backing, CoreModelRecipe.Details details) {
        ResourceLocation catId = CoreUtil.ModCompat.isEmiLoaded() ? Compat.EmiCategory.of(emiRecipeObj) : null;
        if (catId == null || !handlesCategory(catId)) return false;
        if (CompatThermal.Augments.isDynamoRecipe(backing) || CompatThermal.Augments.isDynamoItem(catId)) {
            return Recipes.adaptSteamDynamoRecipe(backing, details);
        }
        return adaptBoilerRecipe(backing, details, catId);
    }

    public static boolean adaptBoilerRecipe(Object backing, CoreModelRecipe.Details details, ResourceLocation catId) {
        return Recipes.adaptBoilerRecipe(backing, details, catId);
    }

    /** Dynamos scale RF/t with augments; boilers make no power. Both run faster with augments and slower with fuel augments. */
    @Override
    public CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
        double scaleFactor = Math.max(1, node.getCombinedParallelMultiplier());
        double powerMult = Math.max(0.01, node.getCombinedEutMultiplier());
        double fuelEnergyMult = Math.max(0.01, node.getCombinedDurationMultiplier());
        double rawDuration = node.getBaseDurationTicks() * fuelEnergyMult / (scaleFactor * powerMult);
        double batchesPerTick = (rawDuration < 1.0 && rawDuration > 0.0) ? (1.0 / rawDuration) : 1.0;
        double finalEut = node.isGenerator() ? node.getBaseEUt() * scaleFactor * powerMult : 0.0;
        return new CoreModelTypes.Overclock.OverclockResult(Math.max(1.0, rawDuration), finalEut, batchesPerTick, 0);
    }

    @Override
    public String formatAddonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
        return "";
    }

    @Override
    public String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
        return CompatThermal.augmentBadge(addon);
    }

    @Override
    public int computeEffectiveParallel(CoreModelNode node) {
        return Math.max(1, node.getParallel());
    }

    @Override
    public double computeSingleMachinePower(CoreModelNode node) {
        return node == null ? 0.0 : node.getOverclockResult().eut();
    }

    private static boolean isDynamoMode(CoreModelNode node) {
        return node.isGenerator() || node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_FE;
    }

    private static double steamRate(CoreModelNode node) {
        double steamRate = 0.0;
        for (var entry : node.calculateEffectiveOutputRates().entrySet()) {
            if (entry.getKey().isFluid() && CompatThermal.isSteamFluid(entry.getKey().getId())) steamRate += entry.getValue();
        }
        return steamRate;
    }

    @Override
    public String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
        if (node == null) return "";
        if (isDynamoMode(node)) return CompatThermal.rfStats(node);
        if (node.getEfficiency() < 0.999) {
            return String.format(Locale.ROOT, "§e♨%.0f%%", node.getEfficiency() * 100.0);
        }
        double steamRate = steamRate(node);
        if (steamRate <= 0) return "§6♨";
        String rate = steamRate >= 1000.0
                ? CoreUtil.Numbers.formatCompactNumber(steamRate / 1000.0) + " B/s"
                : CoreUtil.Numbers.formatCompactNumber(steamRate) + " mB/s";
        return "§b♨ +" + rate + " Steam";
    }

    @Override
    public List<Component> buildEnergyTooltip(CoreModelNode node) {
        List<Component> lines = new ArrayList<>();
        if (node == null) return lines;
        if (isDynamoMode(node)) {
            double totPower = node.getEffectiveTotalEUt();
            lines.add(Component.literal("§a⚡ " + Component.translatable("gui.gtcalcboard.dynamo_badge").getString()));
            lines.add(Component.literal(String.format(Locale.ROOT, "§7Total Generation: §a+%,.2f RF/t §7(§a+%,.2f EU/t eq§7)", totPower, totPower / 4.0)));
        } else {
            lines.add(Component.literal("§6♨ " + Component.translatable("gui.gtcalcboard.boiler_badge").getString()));
            double steamRate = steamRate(node);
            if (steamRate > 0) {
                lines.add(Component.literal(String.format(Locale.ROOT, "§7Total Steam: §b+%,.2f mB/s §7(§b+%,.2f mB/t§7)", steamRate, steamRate / 20.0)));
            }
        }
        lines.add(CompatThermal.durationLine(node));
        return lines;
    }

    @Override
    public double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        return CompatThermal.waterSteamRate(node, stack, isInput, defaultRate);
    }

    @Override
    public double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        return CompatThermal.waterSteamRate(node, stack, isInput, defaultRate);
    }

    /** Boiler and steam dynamo recipes, the boiler/dynamo switch, and Systeams' config values read by reflection. */
    public static class Recipes {

        private static final ResourceLocation WATER = ResourceLocation.tryParse("minecraft:water");
        private static final ResourceLocation GT_STEAM = ResourceLocation.tryParse("gtceu:steam");

        private static final Set<String> DYNAMO_BOILER_TYPES = Set.of(
                "lapidary", "stirling", "compression", "gourmand", "magmatic", "pneumatic", "disenchantment");

        /** Fuel categories, boilers, dynamos and boiling recipes, each to its systeams:type. */
        private static final Map<ResourceLocation, ResourceLocation> KNOWN_BOILER_CATEGORY_MAP = new HashMap<>();

        static {
            for (String type : DYNAMO_BOILER_TYPES) {
                ResourceLocation target = ResourceLocation.tryParse("systeams:" + type);
                for (String id : new String[]{"thermal:" + type + "_fuel", "systeams:" + type + "_boiler", "thermal:dynamo_" + type, "systeams:boiling/" + type}) {
                    KNOWN_BOILER_CATEGORY_MAP.put(ResourceLocation.tryParse(id), target);
                }
            }
        }

        private static final Set<ResourceLocation> STEAM_DYNAMO_IDS = Set.of(
                ResourceLocation.tryParse("thermal:dynamo_steam"),
                ResourceLocation.tryParse("systeams:steam_dynamo"),
                ResourceLocation.tryParse("thermal:steam"),
                ResourceLocation.tryParse("systeams:steam"));

        private static final Map<ResourceLocation, String> SYSTEAMS_FLUID_NAMES = Map.of(
                ResourceLocation.tryParse("systeams:steamier"), "Warm Steam",
                ResourceLocation.tryParse("systeams:steamiest"), "Hot Steam",
                ResourceLocation.tryParse("systeams:steamiester"), "Superhot Steam",
                ResourceLocation.tryParse("systeams:steamiestest"), "Plasma",
                WATER, "Water",
                GT_STEAM, "Steam");

        private static final double DEFAULT_STEAM_DYNAMO_BASE_POWER = 400.0;
        private static final double DEFAULT_STEAM_RATIO = 0.5;
        private static final double DEFAULT_SPEED_MULTIPLIER = 15.0;
        private static final double DEFAULT_WATER_TO_STEAM_RATIO = 0.25;

        private static final Map<String, DoubleSupplier> STEAM_RATIO_SUPPLIERS = new java.util.concurrent.ConcurrentHashMap<>();
        private static final Map<String, DoubleSupplier> SPEED_MULTIPLIER_SUPPLIERS = new java.util.concurrent.ConcurrentHashMap<>();

        private static Class<?> systeamsConfigClass;
        private static Method configValueGetMethod;
        private static DoubleSupplier steamDynamoBasePowerSupplier = () -> DEFAULT_STEAM_DYNAMO_BASE_POWER;
        private static Object boilingRecipeManagerInstance;
        private static Method boilingRecipeManagerBoilMethod;
        private static Method boiledFluidRatioMethod;
        private static Method boiledFluidOutputMethod;

        static {
            try {
                systeamsConfigClass = Class.forName("chiefarug.mods.systeams.SysteamsConfig");
                Object basePowerVal = systeamsConfigClass.getDeclaredField("STEAM_DYNAMO_BASE_POWER").get(null);
                if (basePowerVal != null) {
                    configValueGetMethod = basePowerVal.getClass().getMethod("get");
                    steamDynamoBasePowerSupplier = configSupplier(basePowerVal, DEFAULT_STEAM_DYNAMO_BASE_POWER);
                }
            } catch (Throwable ignored) {}

            try {
                Class<?> brmCls = Class.forName("chiefarug.mods.systeams.recipe.BoilingRecipeManager");
                boilingRecipeManagerInstance = brmCls.getMethod("instance").invoke(null);
                if (boilingRecipeManagerInstance != null) {
                    try {
                        boilingRecipeManagerBoilMethod = brmCls.getMethod("boil", FluidStack.class);
                    } catch (NoSuchMethodException e) {
                        boilingRecipeManagerBoilMethod = brmCls.getMethod("getBoiledFluid", FluidStack.class);
                    }
                }
            } catch (Throwable ignored) {}
        }

        /** Reads a Systeams config value each time, falling back to the default. */
        private static DoubleSupplier configSupplier(Object configValue, double defaultVal) {
            return () -> {
                try {
                    if (configValueGetMethod.invoke(configValue) instanceof Number n) return n.doubleValue();
                } catch (Throwable ignored) {}
                return defaultVal;
            };
        }

        private static DoubleSupplier resolveConfigFieldSupplier(String fieldName, double defaultVal) {
            if (systeamsConfigClass == null || configValueGetMethod == null) return () -> defaultVal;
            try {
                Object val = systeamsConfigClass.getDeclaredField(fieldName).get(null);
                if (val != null) return configSupplier(val, defaultVal);
            } catch (Throwable ignored) {}
            return () -> defaultVal;
        }

        private static boolean adaptSteamDynamoRecipe(Object backing, CoreModelRecipe.Details details) {
            long energyRF = CompatThermal.extractEnergyRF(backing);
            if (energyRF <= 0) return false;
            double basePowerRF = steamDynamoBasePowerSupplier.getAsDouble();
            details.isGenerator = true;
            details.energyType = CoreModelTypes.Energy.ELECTRIC_FE;
            details.eut = basePowerRF;
            details.durationTicks = Math.max(1.0, (double) energyRF / basePowerRF);
            details.tier = CoreModelTypes.Voltage.LV;
            details.overrideOutputs = false;
            return true;
        }

        private static boolean adaptBoilerRecipe(Object backing, CoreModelRecipe.Details details, ResourceLocation catId) {
            long energyRF = CompatThermal.extractEnergyRF(backing);
            if (energyRF <= 0) return false;

            ResourceLocation effectiveCat = catId;
            if (effectiveCat == null || CompatGregtechPower.Boilers.isBoilerCategory(effectiveCat)) {
                effectiveCat = resolveEffectiveBoilerCategory(backing, catId);
            }

            double totalSteam = (double) energyRF * getSteamRatio(effectiveCat);
            double totalWater = totalSteam * getWaterToSteamRatio();

            details.overrideOutputs = true;
            details.customOutputs.clear();
            details.customOutputs.add(CoreModelRecipe.Stack.fluid(GT_STEAM, "Steam", totalSteam));
            CoreModelRecipe.Stack waterIn = CoreModelRecipe.Stack.fluid(WATER, "Water", totalWater);
            waterIn.setAlternatives(getAllBoilingFluidInputs());
            details.extraInputs.add(waterIn);

            details.isGenerator = false;
            details.eut = 0.0;
            details.energyType = CoreModelTypes.Energy.HEAT_OR_SELF;
            details.durationTicks = Math.max(1.0, totalSteam / getBaseSteamPerTick(effectiveCat));
            details.tier = CoreModelTypes.Voltage.LV;
            return true;
        }

        private static ResourceLocation resolveEffectiveBoilerCategory(Object backing, ResourceLocation fallbackCatId) {
            ResourceLocation mapped = fallbackCatId != null ? KNOWN_BOILER_CATEGORY_MAP.get(fallbackCatId) : null;
            if (mapped == null && backing instanceof net.minecraft.world.item.crafting.Recipe<?> recipe) {
                mapped = KNOWN_BOILER_CATEGORY_MAP.get(recipe.getId());
            }
            return mapped != null ? mapped : fallbackCatId;
        }

        private record BoiledFluidResult(ResourceLocation outputFluidId, String outputName, double waterToSteamRatio) {}

        /** Water, plus Thermal steam and the Systeams steams that can be boiled further. */
        public static List<ResourceLocation> getAllBoilingFluidInputs() {
            List<ResourceLocation> list = new ArrayList<>();
            list.add(WATER);
            if (CoreUtil.ModCompat.isThermalLoaded()) list.add(ResourceLocation.tryParse("thermal:steam"));
            if (CoreUtil.ModCompat.isSysteamsLoaded()) {
                for (String id : new String[]{"systeams:steam", "systeams:steamier", "systeams:steamiest", "systeams:steamiester"}) {
                    list.add(ResourceLocation.tryParse(id));
                }
            }
            return list;
        }

        /** What boiling this fluid gives: asked from Systeams, else the next steam up, else GregTech steam. */
        private static BoiledFluidResult getBoiledResult(ResourceLocation inputFluidId) {
            BoiledFluidResult modResult = extractBoiledResultFromMod(inputFluidId);
            if (modResult != null) return modResult;

            if (CoreUtil.ModCompat.isSysteamsLoaded()) {
                String next = switch (inputFluidId.getPath()) {
                    case "steam" -> "steamier";
                    case "steamier", "warm_steam" -> "steamiest";
                    case "steamiest", "hot_steam" -> "steamiester";
                    case "steamiester", "superhot_steam" -> "steamiestest";
                    default -> null;
                };
                if (next != null) {
                    ResourceLocation outId = ResourceLocation.tryParse("systeams:" + next);
                    return new BoiledFluidResult(outId, SYSTEAMS_FLUID_NAMES.get(outId), getWaterToSteamRatio());
                }
            }
            return new BoiledFluidResult(GT_STEAM, "Steam", getWaterToSteamRatio());
        }

        private static BoiledFluidResult extractBoiledResultFromMod(ResourceLocation inputFluidId) {
            if (boilingRecipeManagerInstance == null || boilingRecipeManagerBoilMethod == null) return null;
            try {
                var fluid = ForgeRegistries.FLUIDS.getValue(inputFluidId);
                if (fluid == null || fluid == Fluids.EMPTY) return null;
                Object boiled = boilingRecipeManagerBoilMethod.invoke(boilingRecipeManagerInstance, new FluidStack(fluid, 1000));
                if (boiled == null) return null;
                if (boiledFluidRatioMethod == null) {
                    boiledFluidRatioMethod = boiled.getClass().getMethod("inToOutRatio");
                }
                double ratio = boiledFluidRatioMethod.invoke(boiled) instanceof Number n ? n.doubleValue() : DEFAULT_WATER_TO_STEAM_RATIO;
                if (boiledFluidOutputMethod == null) {
                    try {
                        boiledFluidOutputMethod = boiled.getClass().getMethod("fluidOut");
                    } catch (NoSuchMethodException e) {
                        boiledFluidOutputMethod = boiled.getClass().getMethod("fluid");
                    }
                }
                if (boiledFluidOutputMethod.invoke(boiled) instanceof FluidStack fs && !fs.isEmpty()) {
                    return new BoiledFluidResult(ForgeRegistries.FLUIDS.getKey(fs.getFluid()), fs.getDisplayName().getString(), ratio);
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static String getFluidDisplayName(ResourceLocation fluidId) {
            try {
                var fluid = ForgeRegistries.FLUIDS.getValue(fluidId);
                if (fluid != null && fluid != Fluids.EMPTY) {
                    String name = fluid.getFluidType().getDescription().getString();
                    if (!name.isEmpty()) return name;
                }
            } catch (Throwable ignored) {}
            return SYSTEAMS_FLUID_NAMES.getOrDefault(fluidId, fluidId.getPath());
        }

        /** A Thermal dynamo (or a boiler made from one) that Systeams can turn into a boiler and back. */
        public static boolean isDynamoToBoilerConvertible(CoreModelNode node) {
            if (node == null || !CoreUtil.ModCompat.isSysteamsLoaded()) return false;
            if ((node.getMachineIcon() != null && STEAM_DYNAMO_IDS.contains(node.getMachineIcon()))
                    || (node.getRecipeCategoryId() != null && STEAM_DYNAMO_IDS.contains(node.getRecipeCategoryId()))) {
                return false;
            }
            return getDynamoBoilerType(node) != null;
        }

        private static String getDynamoBoilerType(CoreModelNode node) {
            ResourceLocation mapped = node.getMachineIcon() != null ? KNOWN_BOILER_CATEGORY_MAP.get(node.getMachineIcon()) : null;
            if (mapped != null) return mapped.getPath();
            ResourceLocation cat = node.getRecipeCategoryId();
            if (cat == null) return null;
            mapped = KNOWN_BOILER_CATEGORY_MAP.get(cat);
            if (mapped != null) return mapped.getPath();
            return DYNAMO_BOILER_TYPES.contains(cat.getPath()) ? cat.getPath() : null;
        }

        /** The fuel energy behind the node, saved the first time it is needed. */
        private static double baseEnergyRF(CoreModelNode node, ResourceLocation catRef) {
            double energyRF = node.getProperties().get(CompatThermal.Properties.THERMAL_BASE_ENERGY_RF);
            if (energyRF > 0) return energyRF;
            double totalSteam = 0.0;
            for (CoreModelRecipe.Stack out : node.getOutputs()) {
                if (out.isFluid()) totalSteam += out.getAmount();
            }
            double steamRatio = getSteamRatio(catRef);
            energyRF = steamRatio > 0 ? (totalSteam / steamRatio) : 300000.0;
            node.getProperties().set(CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, energyRF);
            return energyRF;
        }

        private static void keepOnlyItemInputs(CoreModelNode node) {
            List<CoreModelRecipe.Stack> fuelInputs = new ArrayList<>();
            for (CoreModelRecipe.Stack in : node.getInputs()) {
                if (!in.isFluid()) fuelInputs.add(in.copy());
            }
            node.clearInputs();
            fuelInputs.forEach(node::addInput);
        }

        /** Switches a dynamo to the matching Systeams boiler (water in, steam out), or a boiler back to its dynamo. */
        public static void toggleDynamoBoilerMode(CoreModelNode node) {
            if (!isDynamoToBoilerConvertible(node)) return;

            String type = getDynamoBoilerType(node);
            ResourceLocation catRef = ResourceLocation.tryParse("systeams:" + type);
            String typeName = Character.toUpperCase(type.charAt(0)) + type.substring(1);

            if (isDynamoMode(node)) {
                double energyRF = node.getProperties().get(CompatThermal.Properties.THERMAL_BASE_ENERGY_RF);
                if (energyRF <= 0) {
                    energyRF = node.getBaseDurationTicks() * node.getBaseEUt();
                    if (energyRF <= 0) energyRF = 200.0 * 20.0;
                    node.getProperties().set(CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, energyRF);
                }

                BoiledFluidResult boiled = getBoiledResult(WATER);
                double totalSteam = energyRF * getSteamRatio(catRef);
                double totalWater = totalSteam * boiled.waterToSteamRatio();
                double durationTicks = Math.max(1.0, totalSteam / getBaseSteamPerTick(catRef));

                keepOnlyItemInputs(node);
                CoreModelRecipe.Stack fluidIn = CoreModelRecipe.Stack.fluid(WATER, "Water", totalWater);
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
                node.setName(typeName + " Boiler");
                node.setBaseSpec(CoreModelRecipe.Spec.of(node.getId(), node.getRecipeCategoryId(), durationTicks, 0.0, node.getInputs(), node.getOutputs()));
            } else {
                double energyRF = baseEnergyRF(node, catRef);
                double basePowerRF = CompatThermal.Augments.getThermalDynamoBasePowerRF();
                double durationTicks = Math.max(1.0, energyRF / basePowerRF);

                keepOnlyItemInputs(node);
                node.clearOutputs();
                node.setMachineIcon(ResourceLocation.tryParse("thermal:dynamo_" + type));
                node.setRecipeCategoryId(ResourceLocation.tryParse("thermal:" + type + "_fuel"));
                node.setGenerator(true);
                node.setEnergyType(CoreModelTypes.Energy.ELECTRIC_FE);
                node.setBaseEUt(basePowerRF);
                node.setBaseDurationTicks(durationTicks);
                node.setName(typeName + " Dynamo");
                node.setBaseSpec(CoreModelRecipe.Spec.of(node.getId(), node.getRecipeCategoryId(), durationTicks, basePowerRF, node.getInputs(), node.getOutputs()));
            }
        }

        /** Re-plans a boiler for another input fluid: steam can be boiled again into hotter steam. */
        public static void updateBoilerFluidRecipe(CoreModelNode node, ResourceLocation selectedFluidId) {
            if (node == null || selectedFluidId == null) return;

            ResourceLocation catRef = ResourceLocation.tryParse("systeams:" + getDynamoBoilerType(node));
            double energyRF = baseEnergyRF(node, catRef);
            BoiledFluidResult boiled = getBoiledResult(selectedFluidId);
            double totalBoiledFluid = energyRF * getSteamRatio(catRef);
            double totalInputFluid = totalBoiledFluid * boiled.waterToSteamRatio();
            double durationTicks = Math.max(1.0, totalBoiledFluid / getBaseSteamPerTick(catRef));

            for (int i = 0; i < node.getInputs().size(); i++) {
                CoreModelRecipe.Stack in = node.getInputs().get(i);
                if (in.isFluid()) {
                    CoreModelRecipe.Stack updatedIn = CoreModelRecipe.Stack.fluid(selectedFluidId, getFluidDisplayName(selectedFluidId), totalInputFluid);
                    updatedIn.setAlternatives(in.getAlternatives());
                    updatedIn.selectAlternative(selectedFluidId);
                    node.getInputs().set(i, updatedIn);
                    break;
                }
            }

            node.clearOutputs();
            node.addOutput(CoreModelRecipe.Stack.fluid(boiled.outputFluidId(), boiled.outputName(), totalBoiledFluid));
            node.setBaseDurationTicks(durationTicks);
            node.setBaseSpec(CoreModelRecipe.Spec.of(node.getId(), node.getRecipeCategoryId(), durationTicks, node.getBaseEUt(), node.getInputs(), node.getOutputs()));
        }

        /** "stirling_fuel", "dynamo_stirling", "stirling_boiler" and so on all become "stirling". */
        private static String boilerType(ResourceLocation catId) {
            return catId.getPath().toLowerCase(Locale.ROOT)
                    .replace("_fuel", "").replace("dynamo_", "").replace("_boiler", "").replace("boiler_", "").replace("dynamo", "");
        }

        private static double getSteamRatio(ResourceLocation catId) {
            if (catId == null) return DEFAULT_STEAM_RATIO;
            return STEAM_RATIO_SUPPLIERS.computeIfAbsent(boilerType(catId),
                    k -> resolveConfigFieldSupplier("STEAM_RATIO_" + k.toUpperCase(Locale.ROOT), DEFAULT_STEAM_RATIO)).getAsDouble();
        }

        private static double getSpeedMultiplier(ResourceLocation catId) {
            if (catId == null) return DEFAULT_SPEED_MULTIPLIER;
            String type = boilerType(catId);
            double fallback = "stirling".equals(type) ? 5.0 : DEFAULT_SPEED_MULTIPLIER;
            return SPEED_MULTIPLIER_SUPPLIERS.computeIfAbsent(type,
                    k -> resolveConfigFieldSupplier("SPEED_" + k.toUpperCase(Locale.ROOT), fallback)).getAsDouble();
        }

        private static double getWaterToSteamRatio() {
            BoiledFluidResult boiled = extractBoiledResultFromMod(WATER);
            return boiled != null && boiled.waterToSteamRatio() > 0 ? boiled.waterToSteamRatio() : DEFAULT_WATER_TO_STEAM_RATIO;
        }

        /** Steam per tick: 20 x speed (a config above 50 is taken as ten times too big) x steam ratio. */
        private static double getBaseSteamPerTick(ResourceLocation catId) {
            double speedMult = getSpeedMultiplier(catId);
            if (speedMult > 50.0) speedMult = speedMult / 10.0;
            return Math.max(1.0, 20.0 * speedMult * getSteamRatio(catId));
        }
    }
}
