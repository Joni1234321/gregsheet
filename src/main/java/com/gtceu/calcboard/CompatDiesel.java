package com.gtceu.calcboard;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/** Create: Diesel Generators: diesel engines, distillation and basin fermenting. */
public class CompatDiesel extends Compat.KineticAdapter {

    public static final String MOD_ID = "createdieselgenerators";

    private static final Set<String> PASSIVE_PATHS = Set.of("basin_fermenting", "bulk_fermenting", "casting", "distillation", "hammering", "wire_cutting");

    @Override
    public String getModId() {
        return MOD_ID;
    }

    @Override
    public int getPriority() {
        return 95;
    }

    @Override
    public boolean isLoaded() {
        return Compat.anyModLoaded(true, MOD_ID);
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        return categoryId != null && MOD_ID.equals(categoryId.getNamespace());
    }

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
    public void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
        Recipes.collectNativeCatalogRecipes(collector);
    }

    /** Recipe details and engine stats, read from the mod's fuel registry by reflection. */
    public static class Recipes {

        private static final ResourceLocation CAT_DIESEL_COMBUSTION = ResourceLocation.tryParse("createdieselgenerators:diesel_combustion");
        private static final ResourceLocation ITEM_DIESEL_ENGINE = ResourceLocation.tryParse("createdieselgenerators:diesel_engine");
        private static final ResourceLocation ITEM_MODULAR_DIESEL_ENGINE = ResourceLocation.tryParse("createdieselgenerators:large_diesel_engine");
        private static final ResourceLocation ITEM_HUGE_DIESEL_ENGINE = ResourceLocation.tryParse("createdieselgenerators:huge_diesel_engine");
        private static final ResourceLocation FLUID_DIESEL = ResourceLocation.tryParse("createdieselgenerators:diesel");

        private static final String FUEL_TYPE = "com.jesz.createdieselgenerators.fuel_type.FuelType";
        private static final String ENGINE_PROPS = FUEL_TYPE + "$PerEngineProperties";
        private static final Method GET_PROCESSING_DURATION_METHOD = method("com.simibubi.create.content.processing.recipe.ProcessingRecipe", "getProcessingDuration");
        private static final Method GET_PROCESSING_TIME_METHOD = method("net.minecraft.world.item.crafting.Recipe", "getProcessingTime");
        private static final Method FUEL_NORMAL_METHOD = method(FUEL_TYPE, "normal");
        private static final Method FUEL_MODULAR_METHOD = method(FUEL_TYPE, "modular");
        private static final Method FUEL_HUGE_METHOD = method(FUEL_TYPE, "huge");
        private static final Method PROP_SPEED_METHOD = method(ENGINE_PROPS, "speed");
        private static final Method PROP_STRENGTH_METHOD = method(ENGINE_PROPS, "strength");
        private static final Method PROP_BURN_METHOD = method(ENGINE_PROPS, "burn");
        private static final ResourceKey<? extends Registry<?>> FUEL_TYPE_REGISTRY_KEY =
                ResourceKey.createRegistryKey(ResourceLocation.tryParse("createdieselgenerators:fuel_type"));

        private static Method method(String className, String name) {
            try {
                return Class.forName(className).getMethod(name);
            } catch (Throwable ignored) {
                return null;
            }
        }

        public static boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
            ResourceLocation catId = Compat.EmiCategory.of(emiRecipe);
            if (catId == null || !MOD_ID.equals(catId.getNamespace())) return false;

            int duration = extractDuration(backingRecipe);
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

        private static int extractDuration(Object backingRecipe) {
            if (backingRecipe == null) return 0;
            for (Method m : new Method[]{GET_PROCESSING_DURATION_METHOD, GET_PROCESSING_TIME_METHOD}) {
                if (m == null) continue;
                try {
                    if (m.invoke(backingRecipe) instanceof Number n) return n.intValue();
                } catch (Throwable ignored) {}
            }
            return 0;
        }

        private record EngineSpec(int rpm, double totalSu, double fuelMbPerSec) {}

        private static RegistryAccess getRegistryAccess() {
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null) return server.registryAccess();
            try {
                var provider = CoreCatalogCrawler.levelRecipeProvider;
                if (provider != null) return provider.getRegistryAccess();
            } catch (Throwable ignored) {}
            return null;
        }

        private static EngineSpec deduceEngineSpec(ResourceLocation itemId, int fallbackRpm, double fallbackSu, double fallbackBurnMbPerSec) {
            EngineSpec fallback = new EngineSpec(fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
            if (!CoreUtil.ModCompat.isCreateDieselGeneratorsLoaded() || FUEL_NORMAL_METHOD == null || PROP_SPEED_METHOD == null) return fallback;
            RegistryAccess regAccess = getRegistryAccess();
            if (regAccess == null) return fallback;
            try {
                var opt = regAccess.registry(FUEL_TYPE_REGISTRY_KEY);
                if (opt.isEmpty()) return fallback;
                Registry<?> reg = opt.get();
                Object fuelObj = reg.containsKey(FLUID_DIESEL) ? reg.get(FLUID_DIESEL)
                        : reg.size() > 0 ? reg.iterator().next() : null;
                Method propMethod = ITEM_MODULAR_DIESEL_ENGINE.equals(itemId) ? FUEL_MODULAR_METHOD
                        : ITEM_HUGE_DIESEL_ENGINE.equals(itemId) ? FUEL_HUGE_METHOD : FUEL_NORMAL_METHOD;
                if (fuelObj == null || propMethod == null) return fallback;
                Object propObj = propMethod.invoke(fuelObj);
                if (propObj == null) return fallback;
                Number speedNum = (Number) PROP_SPEED_METHOD.invoke(propObj);
                Number strengthNum = (Number) PROP_STRENGTH_METHOD.invoke(propObj);
                Number burnNum = (Number) PROP_BURN_METHOD.invoke(propObj);
                return new EngineSpec(
                        speedNum != null ? Math.round(speedNum.floatValue()) : fallbackRpm,
                        strengthNum != null ? strengthNum.doubleValue() : fallbackSu,
                        burnNum != null ? burnNum.doubleValue() * 20.0 : fallbackBurnMbPerSec);
            } catch (Throwable ignored) {
                return fallback;
            }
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
