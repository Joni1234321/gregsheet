package com.gtceu.calcboard;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Mod Adapter for Create: Diesel Generators (createdieselgenerators).
 * Encapsulates diesel combustion kinetic generation, distillation towers, and basin fermenting.
 */
public class CompatDiesel extends CompatKinetic {

    private static final Set<Class<? extends CoreMods.Extension>> SUPPORTED_EXTENSIONS = Set.of(
            CoreMods.EnergySimulation.class
    );

    @Override
    public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
        return SUPPORTED_EXTENSIONS;
    }

    public static final String MOD_ID = "createdieselgenerators";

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
        try {
            if (ModList.get() != null) {
                return ModList.get().isLoaded(MOD_ID) || !FMLLoader.isProduction();
            }
        } catch (Throwable t) {
            return true;
        }
        return true;
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        return MOD_ID.equals(categoryId.getNamespace());
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        if (node.getMachineIcon() != null && MOD_ID.equals(node.getMachineIcon().getNamespace())) {
            return true;
        }
        return node.getRecipeCategoryId() != null && MOD_ID.equals(node.getRecipeCategoryId().getNamespace());
    }

    @Override
    public boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
        return Recipes.adaptRecipeDetails(emiRecipe, backingRecipe, details);
    }

    @Override
    public CoreModelTypes.Energy getEnergyType(CoreModelNode node) {
        if (node != null && node.getRecipeCategoryId() != null) {
            String path = node.getRecipeCategoryId().getPath();
            if (path.equals("basin_fermenting") || path.equals("bulk_fermenting") || path.equals("casting") || path.equals("distillation") || path.equals("hammering") || path.equals("wire_cutting")) {
                return CoreModelTypes.Energy.NONE;
            }
        }
        return CoreModelTypes.Energy.KINETIC_SU;
    }

    @Override
    public String formatEnergyStats(CoreModelNode node, com.gtceu.calcboard.CoreModelTypes.PowerDisplay displayMode) {
        if (node != null && getEnergyType(node) == CoreModelTypes.Energy.NONE) {
            return net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.energy_passive_stat").getString();
        }
        return super.formatEnergyStats(node, displayMode);
    }

    @Override
    public List<net.minecraft.network.chat.Component> buildEnergyTooltip(CoreModelNode node) {
        if (node != null && getEnergyType(node) == CoreModelTypes.Energy.NONE) {
            List<net.minecraft.network.chat.Component> tooltip = new java.util.ArrayList<>();
            tooltip.add(net.minecraft.network.chat.Component.literal("§a~ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.energy_passive_stat").getString()));
            tooltip.add(net.minecraft.network.chat.Component.literal(String.format(java.util.Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
            return tooltip;
        }
        return super.buildEnergyTooltip(node);
    }

    @Override
    public void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
        Recipes.collectNativeCatalogRecipes(collector);
    }

    /**
     * Recipe and specification deduction handler for Create: Diesel Generators.
     * Provides deterministic engine metrics extraction via dynamic registries and reflection caching.
     */
    public static class Recipes {

        public static final String MOD_ID = "createdieselgenerators";

        public static final ResourceLocation CAT_BASIN_FERMENTING = ResourceLocation.tryParse("createdieselgenerators:basin_fermenting");
        public static final ResourceLocation CAT_BULK_FERMENTING = ResourceLocation.tryParse("createdieselgenerators:bulk_fermenting");
        public static final ResourceLocation CAT_COMPRESSION_MOLDING = ResourceLocation.tryParse("createdieselgenerators:compression_molding");
        public static final ResourceLocation CAT_CASTING = ResourceLocation.tryParse("createdieselgenerators:casting");
        public static final ResourceLocation CAT_DISTILLATION = ResourceLocation.tryParse("createdieselgenerators:distillation");
        public static final ResourceLocation CAT_DIESEL_COMBUSTION = ResourceLocation.tryParse("createdieselgenerators:diesel_combustion");
        public static final ResourceLocation CAT_HAMMERING = ResourceLocation.tryParse("createdieselgenerators:hammering");
        public static final ResourceLocation CAT_WIRE_CUTTING = ResourceLocation.tryParse("createdieselgenerators:wire_cutting");

        public static final ResourceLocation ITEM_BASIN_LID = ResourceLocation.tryParse("createdieselgenerators:basin_lid");
        public static final ResourceLocation ITEM_BULK_FERMENTER = ResourceLocation.tryParse("createdieselgenerators:bulk_fermenter");
        public static final ResourceLocation ITEM_DISTILLATION_CONTROLLER = ResourceLocation.tryParse("createdieselgenerators:distillation_controller");
        public static final ResourceLocation ITEM_DIESEL_ENGINE = ResourceLocation.tryParse("createdieselgenerators:diesel_engine");
        public static final ResourceLocation ITEM_MODULAR_DIESEL_ENGINE = ResourceLocation.tryParse("createdieselgenerators:large_diesel_engine");
        public static final ResourceLocation ITEM_HUGE_DIESEL_ENGINE = ResourceLocation.tryParse("createdieselgenerators:huge_diesel_engine");

        public static final ResourceLocation FLUID_DIESEL = ResourceLocation.tryParse("createdieselgenerators:diesel");

        private static final Method GET_PROCESSING_DURATION_METHOD;
        private static final Method GET_PROCESSING_TIME_METHOD;

        private static final Method FUEL_NORMAL_METHOD;
        private static final Method FUEL_MODULAR_METHOD;
        private static final Method FUEL_HUGE_METHOD;
        private static final Method PROP_SPEED_METHOD;
        private static final Method PROP_STRENGTH_METHOD;
        private static final Method PROP_BURN_METHOD;
        private static final ResourceKey<? extends Registry<?>> FUEL_TYPE_REGISTRY_KEY;

        static {
            Method durationMethod = null;
            Method timeMethod = null;
            try {
                Class<?> processingRecipeCls = Class.forName("com.simibubi.create.content.processing.recipe.ProcessingRecipe");
                durationMethod = processingRecipeCls.getMethod("getProcessingDuration");
            } catch (Throwable ignored) {}
            try {
                Class<?> recipeCls = Class.forName("net.minecraft.world.item.crafting.Recipe");
                timeMethod = recipeCls.getMethod("getProcessingTime");
            } catch (Throwable ignored) {}
            GET_PROCESSING_DURATION_METHOD = durationMethod;
            GET_PROCESSING_TIME_METHOD = timeMethod;

            Method normM = null;
            Method modM = null;
            Method hugeM = null;
            Method spdM = null;
            Method strM = null;
            Method brnM = null;
            ResourceKey<? extends Registry<?>> fuelKey = null;
            try {
                Class<?> fuelTypeCls = Class.forName("com.jesz.createdieselgenerators.fuel_type.FuelType");
                normM = fuelTypeCls.getMethod("normal");
                modM = fuelTypeCls.getMethod("modular");
                hugeM = fuelTypeCls.getMethod("huge");
                Class<?> propCls = Class.forName("com.jesz.createdieselgenerators.fuel_type.FuelType$PerEngineProperties");
                spdM = propCls.getMethod("speed");
                strM = propCls.getMethod("strength");
                brnM = propCls.getMethod("burn");
                fuelKey = ResourceKey.createRegistryKey(ResourceLocation.tryParse("createdieselgenerators:fuel_type"));
            } catch (Throwable ignored) {}
            FUEL_NORMAL_METHOD = normM;
            FUEL_MODULAR_METHOD = modM;
            FUEL_HUGE_METHOD = hugeM;
            PROP_SPEED_METHOD = spdM;
            PROP_STRENGTH_METHOD = strM;
            PROP_BURN_METHOD = brnM;
            FUEL_TYPE_REGISTRY_KEY = fuelKey;
        }

        public static boolean adaptRecipeDetails(Object emiRecipe, Object backingRecipe, CoreModelRecipe.Details details) {
            ResourceLocation catId = extractCategoryId(emiRecipe, backingRecipe);
            if (catId == null || !MOD_ID.equals(catId.getNamespace())) {
                return false;
            }

            int duration = extractDuration(backingRecipe);

            String path = catId.getPath().toLowerCase(Locale.ROOT);
            return switch (path) {
                case "basin_fermenting" -> adaptBasinFermenting(details, duration);
                case "bulk_fermenting" -> adaptBulkFermenting(details, duration);
                case "compression_molding" -> adaptCompressionMolding(details, duration);
                case "casting" -> adaptCasting(details, duration);
                case "distillation" -> adaptDistillation(details, duration);
                case "diesel_combustion" -> adaptDieselCombustion(details, duration);
                case "hammering", "wire_cutting" -> adaptManualTool(details, duration);
                default -> adaptGenericCDG(details, duration);
            };
        }

        private static boolean adaptBasinFermenting(CoreModelRecipe.Details details, int duration) {
            details.durationTicks = duration > 0 ? duration : 200;
            details.energyType = CoreModelTypes.Energy.NONE;
            details.eut = 0.0;
            details.tier = CoreModelTypes.Voltage.ULV;
            return true;
        }

        private static boolean adaptBulkFermenting(CoreModelRecipe.Details details, int duration) {
            details.durationTicks = duration > 0 ? duration : 200;
            details.energyType = CoreModelTypes.Energy.NONE;
            details.eut = 0.0;
            details.tier = CoreModelTypes.Voltage.ULV;
            return true;
        }

        private static boolean adaptCompressionMolding(CoreModelRecipe.Details details, int duration) {
            details.durationTicks = duration > 0 ? duration : 100;
            details.energyType = CoreModelTypes.Energy.KINETIC_SU;
            net.minecraft.world.level.block.Block pressBlock = CompatCreate.Stress.findBlock(ResourceLocation.tryParse("create:mechanical_press"));
            double impact = CompatCreate.Stress.getImpact(pressBlock, 8.0);
            details.eut = impact * 32.0;
            details.tier = CoreModelTypes.Voltage.ULV;
            double durationSec = details.durationTicks / 20.0;
            details.extraInputs.add(CoreModelRecipe.Stack.stressUnit(details.eut * durationSec));
            return true;
        }

        private static boolean adaptCasting(CoreModelRecipe.Details details, int duration) {
            details.durationTicks = duration > 0 ? duration : 100;
            details.energyType = CoreModelTypes.Energy.NONE;
            details.eut = 0.0;
            details.tier = CoreModelTypes.Voltage.ULV;
            return true;
        }

        private static boolean adaptDistillation(CoreModelRecipe.Details details, int duration) {
            details.durationTicks = duration > 0 ? duration : 100;
            details.energyType = CoreModelTypes.Energy.NONE;
            details.eut = 0.0;
            details.tier = CoreModelTypes.Voltage.ULV;
            return true;
        }

        private static boolean adaptDieselCombustion(CoreModelRecipe.Details details, int duration) {
            details.durationTicks = duration > 0 ? duration : 20;
            details.energyType = CoreModelTypes.Energy.KINETIC_SU;
            details.isGenerator = true;
            EngineSpec spec = deduceEngineSpec(ITEM_DIESEL_ENGINE, 96, 6144.0, 1.0);
            details.eut = spec.totalSu();
            details.tier = CoreModelTypes.Voltage.LV;
            details.extraOutputs.add(CoreModelRecipe.Stack.stressUnit(details.eut));
            return true;
        }

        private static boolean adaptManualTool(CoreModelRecipe.Details details, int duration) {
            details.durationTicks = duration > 0 ? duration : 20;
            details.energyType = CoreModelTypes.Energy.NONE;
            details.eut = 0.0;
            details.tier = CoreModelTypes.Voltage.ULV;
            return true;
        }

        private static boolean adaptGenericCDG(CoreModelRecipe.Details details, int duration) {
            details.durationTicks = duration > 0 ? duration : 100;
            details.energyType = CoreModelTypes.Energy.NONE;
            details.eut = 0.0;
            details.tier = CoreModelTypes.Voltage.ULV;
            return true;
        }

        private static ResourceLocation extractCategoryId(Object emiRecipe, Object backingRecipe) {
            if (emiRecipe instanceof dev.emi.emi.api.recipe.EmiRecipe er && er.getCategory() != null) {
                return er.getCategory().getId();
            }
            return null;
        }

        private static int extractDuration(Object backingRecipe) {
            if (backingRecipe == null) return 0;
            if (GET_PROCESSING_DURATION_METHOD != null) {
                try {
                    Object res = GET_PROCESSING_DURATION_METHOD.invoke(backingRecipe);
                    if (res instanceof Number n) return n.intValue();
                } catch (Throwable ignored) {}
            }
            if (GET_PROCESSING_TIME_METHOD != null) {
                try {
                    Object res = GET_PROCESSING_TIME_METHOD.invoke(backingRecipe);
                    if (res instanceof Number n) return n.intValue();
                } catch (Throwable ignored) {}
            }
            return 0;
        }

        public record EngineSpec(int rpm, double totalSu, double fuelMbPerSec) {}

        private static RegistryAccess getClientRegistryAccess() {
            try {
                var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                if (server != null) {
                    return server.registryAccess();
                }
            } catch (Throwable ignored) {}
            try {
                var provider = CoreCatalogCrawler.getLevelRecipeProvider();
                if (provider != null) {
                    RegistryAccess access = provider.getRegistryAccess();
                    if (access != null) return access;
                }
            } catch (Throwable ignored) {}
            return null;
        }

        public static EngineSpec deduceEngineSpec(ResourceLocation itemId, int fallbackRpm, double fallbackSu, double fallbackBurnMbPerSec) {
            return deduceEngineSpec(itemId, FLUID_DIESEL, fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
        }

        public static EngineSpec deduceEngineSpec(ResourceLocation itemId, ResourceLocation fuelId, int fallbackRpm, double fallbackSu, double fallbackBurnMbPerSec) {
            if (itemId == null || !CoreUtil.ModCompat.isCreateDieselGeneratorsLoaded()) {
                return new EngineSpec(fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
            }
            RegistryAccess regAccess = getClientRegistryAccess();
            return deduceEngineSpec(regAccess, itemId, fuelId, fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
        }

        public static EngineSpec deduceEngineSpec(RegistryAccess regAccess, ResourceLocation itemId, ResourceLocation fuelId, int fallbackRpm, double fallbackSu, double fallbackBurnMbPerSec) {
            if (itemId == null || regAccess == null || FUEL_TYPE_REGISTRY_KEY == null || FUEL_NORMAL_METHOD == null || PROP_SPEED_METHOD == null) {
                return new EngineSpec(fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
            }
            try {
                var opt = regAccess.registry(FUEL_TYPE_REGISTRY_KEY);
                if (opt.isEmpty()) {
                    return new EngineSpec(fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
                }
                Registry<?> reg = opt.get();
                Object fuelObj = resolveFuelObject(reg, fuelId);
                if (fuelObj == null) {
                    return new EngineSpec(fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
                }
                Method propMethod = resolveEnginePropertyMethod(itemId);
                if (propMethod == null) {
                    return new EngineSpec(fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
                }
                Object propObj = propMethod.invoke(fuelObj);
                if (propObj == null) {
                    return new EngineSpec(fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
                }
                Number speedNum = (Number) PROP_SPEED_METHOD.invoke(propObj);
                Number strengthNum = (Number) PROP_STRENGTH_METHOD.invoke(propObj);
                Number burnNum = (Number) PROP_BURN_METHOD.invoke(propObj);
                int rpm = speedNum != null ? Math.round(speedNum.floatValue()) : fallbackRpm;
                double su = strengthNum != null ? strengthNum.doubleValue() : fallbackSu;
                double burnMbPerSec = burnNum != null ? (burnNum.doubleValue() * 20.0) : fallbackBurnMbPerSec;
                return new EngineSpec(rpm, su, burnMbPerSec);
            } catch (Throwable ignored) {
                return new EngineSpec(fallbackRpm, fallbackSu, fallbackBurnMbPerSec);
            }
        }

        private static Object resolveFuelObject(Registry<?> reg, ResourceLocation fuelId) {
            if (fuelId != null && reg.containsKey(fuelId)) {
                return reg.get(fuelId);
            }
            if (FLUID_DIESEL != null && reg.containsKey(FLUID_DIESEL)) {
                return reg.get(FLUID_DIESEL);
            }
            return reg.size() > 0 ? reg.iterator().next() : null;
        }

        private static Method resolveEnginePropertyMethod(ResourceLocation itemId) {
            if (ITEM_MODULAR_DIESEL_ENGINE.equals(itemId)) {
                return FUEL_MODULAR_METHOD;
            }
            if (ITEM_HUGE_DIESEL_ENGINE.equals(itemId)) {
                return FUEL_HUGE_METHOD;
            }
            return FUEL_NORMAL_METHOD;
        }

        public static CoreModelNode createKineticGeneratorNode(ResourceLocation itemId, String displayName) {
            if (itemId == null) return null;
            String path = itemId.getPath();
            return switch (path) {
                case "diesel_engine" -> {
                    EngineSpec spec = deduceEngineSpec(itemId, 96, 6144.0, 1.0);
                    yield buildEngineNode(itemId, displayName, "Diesel Engine", spec.rpm(), spec.totalSu(), spec.fuelMbPerSec());
                }
                case "large_diesel_engine" -> {
                    EngineSpec spec = deduceEngineSpec(itemId, 96, 8192.0, 1.0);
                    yield buildEngineNode(itemId, displayName, "Modular Diesel Engine", spec.rpm(), spec.totalSu(), spec.fuelMbPerSec());
                }
                case "huge_diesel_engine" -> {
                    EngineSpec spec = deduceEngineSpec(itemId, 224, 16384.0, 1.0);
                    yield buildEngineNode(itemId, displayName, "Huge Diesel Engine", spec.rpm(), spec.totalSu(), spec.fuelMbPerSec());
                }
                default -> null;
            };
        }

        private static CoreModelNode buildEngineNode(ResourceLocation itemId, String displayName, String fallbackName, int rpm, double totalSu, double fuelMbPerSec) {
            String name = resolveDisplayName(itemId, displayName, fallbackName);
            CoreModelNode node = CoreModelNode.create(name, 20.0, totalSu, CoreModelTypes.Voltage.LV);
            node.setEnergyType(CoreModelTypes.Energy.KINETIC_SU);
            node.setGenerator(true);
            node.setRpm(rpm);
            node.getProperties().set(CompatCreate.Properties.BASE_GENERATOR_RPM, rpm);
            node.setMachineIcon(itemId);
            node.setRecipeCategoryId(CAT_DIESEL_COMBUSTION);
            node.addOutput(CoreModelRecipe.Stack.stressUnit(totalSu));
            node.addInput(CoreModelRecipe.Stack.fluid(FLUID_DIESEL, "Diesel", fuelMbPerSec, 1.0));
            return node;
        }

        private static String resolveDisplayName(ResourceLocation itemId, String displayName, String fallback) {
            if (displayName != null && !displayName.isEmpty()) return displayName;
            if (itemId != null) {
                try {
                    var item = ForgeRegistries.ITEMS.getValue(itemId);
                    if (item != null && item != net.minecraft.world.item.Items.AIR) {
                        String name = new ItemStack(item).getHoverName().getString();
                        if (name != null && !name.isEmpty()) return name;
                    }
                } catch (Throwable ignored) {}
            }
            return fallback;
        }

        public static void collectNativeCatalogRecipes(List<CoreModelRecipe.Searchable> collector) {
            if (!CoreUtil.ModCompat.isCreateDieselGeneratorsLoaded()) return;

            ResourceLocation[] items = { ITEM_DIESEL_ENGINE, ITEM_MODULAR_DIESEL_ENGINE, ITEM_HUGE_DIESEL_ENGINE };
            String[] defaultNames = { "Diesel Engine", "Modular Diesel Engine", "Huge Diesel Engine" };

            String catId = com.gtceu.calcboard.CompatCreate.Kinetic.FUEL_ENGINE.getCategoryId().toString();
            String catName = Component.translatable(com.gtceu.calcboard.CompatCreate.Kinetic.FUEL_ENGINE.getLangKey()).getString();

            for (int i = 0; i < items.length; i++) {
                ResourceLocation itemId = items[i];
                String name = defaultNames[i];

                if (CompatCreate.Recipes.isRealModLoaded(MOD_ID) && ForgeRegistries.ITEMS != null) {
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

                collector.add(com.gtceu.calcboard.CoreCatalog.NativeSearch.createRecipe(
                        templateNode,
                        itemId,
                        catId,
                        catName,
                        () -> createKineticGeneratorNode(itemId, finalName)
                ));
            }
        }

    }
}
