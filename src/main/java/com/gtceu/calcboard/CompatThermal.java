package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Mod Adapter facade for Thermal Series (Thermal Expansion, Foundation, Innovation).
 * Manages Thermal augments, upgrade kit discovery, slot validation, and recipe scaling.
 */
public class CompatThermal implements CoreMods.Adapter {

    private static final Set<Class<? extends CoreMods.Extension>> SUPPORTED_EXTENSIONS = Set.of(
            CoreMods.HardwareAddons.class,
            CoreMods.EnergySimulation.class,
            CoreMods.CompoundRecipes.class,
            CoreMods.CapabilityMatrixProvider.class
    );

    @Override
    public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
        return SUPPORTED_EXTENSIONS;
    }

    static {
        Properties.init();
        com.gtceu.calcboard.CoreCatalogAddon.Factories.register(com.gtceu.calcboard.CoreCatalogAddon.Category.THERMAL_AUGMENT, (id, name, desc, icon, tag) -> new com.gtceu.calcboard.CompatThermal.AugmentAddon(id, name, desc, icon));
    }

    @Override
    public String getModId() {
        return "thermal";
    }

    @Override
    public int getPriority() {
        return 101;
    }

    @Override
    public boolean isLoaded() {
        try {
            if (ModList.get() != null) {
                return CoreUtil.ModCompat.isThermalLoaded() || ModList.get().isLoaded("cofh_core");
            }
        } catch (Throwable ignored) {}
        return true;
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        String ns = categoryId.getNamespace().toLowerCase();
        return ns.equals("thermal") || ns.equals("thermal_expansion") || ns.equals("cofh_core");
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        if (node.getMachineIcon() != null && "gtceu".equalsIgnoreCase(node.getMachineIcon().getNamespace())) {
            if (com.gtceu.calcboard.CompatGregtechPower.Boilers.isBoilerRecipe(node)) {
                return false;
            }
        }
        return Augments.isThermalMachine(node);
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
        if (!addon.getCategory().equals(CoreCatalogAddon.Category.THERMAL_AUGMENT)) return false;

        if (addon instanceof AugmentAddon ta) {
            boolean isDynamo = Augments.isDynamoNode(node);
            if (ta.getTarget() == AugmentAddon.AugmentTarget.DYNAMO && !isDynamo) {
                return false;
            }
            if (ta.getTarget() == AugmentAddon.AugmentTarget.MACHINE && isDynamo) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean canInstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        return Augments.canInstallThermalAddon(node, addon, this::isAddonCompatible);
    }

    @Override
    public void onAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
        Augments.onThermalAddonInstalled(node, addon);
    }

    @Override
    public void handleInstallAddon(CoreModelNode node, CoreCatalogAddon addon, boolean shiftClick) {
        Augments.handleInstallThermalAddon(node, addon, shiftClick);
    }

    @Override
    public void handleUninstallAddon(CoreModelNode node, CoreCatalogAddon addon) {
        Augments.handleUninstallThermalAddon(node, addon, this::onAddonRemoved);
    }

    @Override
    public void buildAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
        Augments.buildThermalAddonTooltip(node, addon, isActiveAddon, tooltip);
    }

    @Override
    public void onAddonRemoved(CoreModelNode node, CoreCatalogAddon addon) {
        // Lifecycle hook
    }

    @Override
    public String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
        if (addon == null) return "";
        boolean isKit = (addon instanceof AugmentAddon ta && ta.isUpgradeKit()) || addon.getParallelMultiplier() > 1;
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
    public void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
        Crawler.discoverAddons(collector, recipeOutputStacks);
    }

    @Override
    public void enrichCapabilities(CoreCatalogCapabilities matrix, Object emiRecipeManager) {
        // Enriched through CoreCatalogCapabilities Thermal dynamo/machine detection
    }

    @Override
    public boolean adaptRecipeDetails(Object emiRecipeObj, Object backing, CoreModelRecipe.Details details) {
        return Recipes.adaptRecipeDetails(emiRecipeObj, backing, details);
    }

    @Override
    public boolean isThermalMachine(CoreModelNode node) {
        return Augments.isThermalMachine(node);
    }

    public static long extractEnergyRF(Object backing) {
        return Recipes.extractEnergyRF(backing);
    }

    @Override
    public CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
        CoreModelTypes.Overclock.OverclockResult baseRes = new CoreModelTypes.Overclock.OverclockResult(node.getBaseDurationTicks(), node.getBaseEUt(), 1.0, 0);
        double scaleFactor = Math.max(1, node.getCombinedParallelMultiplier());
        double powerMult = Math.max(0.01, node.getCombinedEutMultiplier());
        double fuelEnergyMult = Math.max(0.01, node.getCombinedDurationMultiplier());

        if (isGenerator) {
            double rawDuration = baseRes.durationTicks() * fuelEnergyMult / (scaleFactor * powerMult);
            double finalDuration = Math.max(1.0, rawDuration);
            double batchesPerTick = (rawDuration < 1.0 && rawDuration > 0.0) ? (1.0 / rawDuration) : 1.0;
            double finalEut = Math.max(1.0, baseRes.eut() * scaleFactor * powerMult);
            return new CoreModelTypes.Overclock.OverclockResult(finalDuration, finalEut, batchesPerTick, 0);
        } else {
            double rawDuration = baseRes.durationTicks() / (scaleFactor * node.getCombinedDurationMultiplier());
            double finalDuration = Math.max(1.0, rawDuration);
            double batchesPerTick = (rawDuration < 1.0 && rawDuration > 0.0) ? (1.0 / rawDuration) : 1.0;
            double finalEut = Math.max(1.0, baseRes.eut() * scaleFactor * powerMult);
            return new CoreModelTypes.Overclock.OverclockResult(finalDuration, finalEut, batchesPerTick, 0);
        }
    }

    @Override
    public String formatAddonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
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
        if (node.getEnergyType() == CoreModelTypes.Energy.HEAT_OR_SELF) {
            if (node.getEfficiency() < 0.999) {
                return String.format(java.util.Locale.ROOT, "§e♨%.0f%%", node.getEfficiency() * 100.0);
            }
            return "§6♨";
        }
        double rfRate = node.getEffectiveTotalEUt();
        String rfStr = node.isGenerator()
                ? String.format(java.util.Locale.ROOT, "§a+%,.0f RF/t", rfRate)
                : String.format(java.util.Locale.ROOT, "§e%,.0f RF/t", rfRate);
        if (node.getEfficiency() < 0.999) {
            return String.format(java.util.Locale.ROOT, "§e⚡%.0f%% %s", node.getEfficiency() * 100.0, rfStr);
        }
        return rfStr;
    }

    @Override
    public List<Component> buildEnergyTooltip(CoreModelNode node) {
        List<Component> tooltipLines = new java.util.ArrayList<>();
        if (node == null) return tooltipLines;
        double totPower = node.getEffectiveTotalEUt();
        if (node.isGenerator()) {
            tooltipLines.add(Component.literal("§a⚡ " + Component.translatable("gui.gtcalcboard.dynamo_badge").getString()));
            tooltipLines.add(Component.literal(String.format(java.util.Locale.ROOT, "§7Total Generation: §a+%,.2f RF/t §7(§a+%,.2f EU/t eq§7)", totPower, totPower / 4.0)));
        } else {
            tooltipLines.add(Component.literal("§e⚡ " + Component.translatable("gui.gtcalcboard.total_power").getString()));
            tooltipLines.add(Component.literal(String.format(java.util.Locale.ROOT, "§7Total Consumption: §c%,.2f RF/t §7(§c%,.2f EU/t eq§7)", totPower, totPower / 4.0)));
        }
        tooltipLines.add(Component.literal(String.format(java.util.Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
        return tooltipLines;
    }

    @Override
    public CoreModelTypes.Energy getEnergyType(CoreModelNode node) {
        return CoreModelTypes.Energy.ELECTRIC_FE;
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
     * Handles dynamic discovery of Thermal augments and KubeJS upgrade kits with AugmentData.
     */
    public static class Crawler {

        public static void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
            java.util.Set<String> seenIds = new java.util.HashSet<>();
            for (CoreCatalogAddon a : collector) {
                if (a != null && a.getId() != null) seenIds.add(a.getId());
            }

            java.util.Map<Item, ItemStack> nbtItemSamples = new java.util.HashMap<>();
            java.util.Set<Item> activeRecipeItems = new java.util.HashSet<>();

            if (recipeOutputStacks != null && !recipeOutputStacks.isEmpty()) {
                for (ItemStack s : recipeOutputStacks) {
                    try {
                        if (s == null || s.isEmpty()) continue;
                        activeRecipeItems.add(s.getItem());
                        ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.getItem());
                        if (id == null) continue;

                        if (s.hasTag()) {
                            nbtItemSamples.put(s.getItem(), s);
                        }

                        CoreCatalogAddon aug = Augments.parseThermalAugment(s, id);
                        if (aug != null && seenIds.add(aug.getId())) {
                            collector.add(aug);
                        }
                    } catch (Throwable ignored) {}
                }
            }

            try {
                if (ForgeRegistries.ITEMS != null) {
                    for (Item item : ForgeRegistries.ITEMS) {
                        try {
                            ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                            if (id == null) continue;

                            // When recipes have been scanned, only discover items that actually have an active recipe!
                            if (!activeRecipeItems.isEmpty() && !activeRecipeItems.contains(item)) {
                                continue;
                            }

                            if (CoreCatalogCrawler.isItemDisabledOrHidden(item, activeRecipeItems)) {
                                continue;
                            }

                            String ns = id.getNamespace().toLowerCase();
                            String path = id.getPath().toLowerCase();

                            boolean isCandidate = ns.equals("thermal") || ns.equals("thermal_expansion") || ns.equals("thermal_foundation")
                                    || ns.equals("thermal_innovation") || ns.equals("thermal_extra") || ns.equals("cofh_core")
                                    || ns.equals("systeams") || ns.equals("kubejs")
                                    || path.contains("augment") || path.contains("upgrade_kit") || path.contains("integral_component")
                                    || path.contains("reaction_chamber") || path.contains("injector") || path.contains("amplifier")
                                    || path.contains("sieve") || path.contains("throttle");

                            if (!isCandidate) {
                                continue;
                            }

                            ItemStack s = nbtItemSamples.getOrDefault(item, new ItemStack(item));
                            CoreCatalogAddon aug = Augments.parseThermalAugment(s, id);
                            if (aug != null && seenIds.add(aug.getId())) {
                                collector.add(aug);
                            }
                        } catch (Throwable ignored) {}
                    }
                }
            } catch (Throwable ignored) {}
        }

        public static boolean containsAddonId(List<CoreCatalogAddon> list, String id) {
            for (CoreCatalogAddon a : list) {
                if (a.getId().equals(id)) return true;
            }
            return false;
        }
    }

    /**
     * Thermal & Systeams {@link CoreModelProps.Key} definitions registered to the core {@link CoreModelProps} registry.
     */
    public static final class Properties {

        public static final CoreModelProps.Key<Double> THERMAL_BASE_ENERGY_RF = CoreModelProps.register(
                CoreModelProps.Key.ofDouble("thermal_base_energy_rf", 0.0)
        );

        private Properties() {}

        public static void init() {
            // Classloading triggers static initializer registration
        }
    }

    /**
     * Handles Thermal recipe reflection, energy (RF) extraction, and dynamo/machine classification.
     */
    public static class Recipes {

        public static boolean adaptRecipeDetails(Object emiRecipeObj, Object backing, CoreModelRecipe.Details details) {
            ResourceLocation catId = null;
            if (com.gtceu.calcboard.CoreUtil.ModCompat.isEmiLoaded()) {
                catId = EmiThermalHelper.getCategoryId(emiRecipeObj);
            }

            if (catId != null) {
                String ns = catId.getNamespace().toLowerCase();
                if (!ns.equals("thermal") && !ns.equals("thermal_expansion") && !ns.equals("cofh_core") && !ns.equals("systeams")) {
                    return false;
                }
            } else if (backing != null) {
                String clsName = backing.getClass().getName().toLowerCase();
                if (!clsName.contains("thermal") && !clsName.contains("cofh") && !clsName.contains("systeams")) {
                    return false;
                }
            }

            long energyRF = extractEnergyRF(backing);
            if (energyRF <= 0) return false;

            // Deductive classification via Recipe class hierarchy and official TagKey
            boolean isDynamo = Augments.isDynamoRecipe(backing);
            if (!isDynamo && catId != null) {
                isDynamo = Augments.isDynamoItem(catId);
            }

            if (isDynamo) {
                details.isGenerator = true;
                details.energyType = CoreModelTypes.Energy.ELECTRIC_FE;
                double basePowerRF = Augments.getThermalDynamoBasePowerRF(catId);
                details.eut = basePowerRF; // Base RF/t
                details.durationTicks = Math.max(1.0, (double) energyRF / basePowerRF);
                details.tier = CoreModelTypes.Voltage.LV;
            } else {
                details.isGenerator = false;
                details.energyType = CoreModelTypes.Energy.ELECTRIC_FE;
                double baseMachPowerRF = Augments.getThermalMachineBasePowerRF(catId);
                details.eut = baseMachPowerRF; // Base RF/t
                details.durationTicks = Math.max(1.0, (double) energyRF / baseMachPowerRF);
                details.tier = CoreModelTypes.Voltage.LV;
            }
            return true;
        }

        public static long extractEnergyRF(Object backing) {
            if (backing == null) return 0;
            try {
                Method getEnergyMethod = backing.getClass().getMethod("getEnergy");
                Object res = getEnergyMethod.invoke(backing);
                if (res instanceof Number num) {
                    return num.longValue();
                }
            } catch (Throwable ignored) {
                try {
                    Field energyField = backing.getClass().getDeclaredField("energy");
                    energyField.setAccessible(true);
                    Object res = energyField.get(backing);
                    if (res instanceof Number num) {
                        return num.longValue();
                    }
                } catch (Throwable ignored2) {}
            }
            return 0;
        }

        private static class EmiThermalHelper {
            private static ResourceLocation getCategoryId(Object emiRecipeObj) {
                if (emiRecipeObj instanceof dev.emi.emi.api.recipe.EmiRecipe recipe && recipe.getCategory() != null) {
                    return recipe.getCategory().getId();
                }
                return null;
            }
        }
    }

    /**
     * Thermal Series / CoFH augment and upgrade kit addon model.
     */
    public static class AugmentAddon extends CoreCatalogAddon {

        public enum AugmentTarget {
            ALL,
            DYNAMO,
            MACHINE
        }

        private boolean isUpgradeKit = false;
        private AugmentTarget target = AugmentTarget.ALL;

        public AugmentAddon(String id, String name, String description, ResourceLocation itemIcon, int parallel, double durationMultiplier, double eutMultiplier, boolean isUpgradeKit, AugmentTarget target) {
            super(id, name, Category.THERMAL_AUGMENT, description, itemIcon);
            setModId("thermal");
            this.isUpgradeKit = isUpgradeKit;
            setUpgradeTierKit(isUpgradeKit);
            this.target = target != null ? target : AugmentTarget.ALL;
            setParallelMultiplier(parallel);
            setDurationMultiplier(durationMultiplier);
            setEutMultiplier(eutMultiplier);
            setPowerConstant(true); // Thermal dynamos/machines maintain scale-adjusted base without standard exponential GT OC
        }

        public AugmentAddon(String id, String name, String description, ResourceLocation itemIcon, int parallel, double durationMultiplier, double eutMultiplier, boolean isUpgradeKit) {
            this(id, name, description, itemIcon, parallel, durationMultiplier, eutMultiplier, isUpgradeKit, AugmentTarget.ALL);
        }

        public AugmentAddon(String id, String name, String description, ResourceLocation itemIcon) {
            super(id, name, Category.THERMAL_AUGMENT, description, itemIcon);
            setModId("thermal");
        }

        public boolean isUpgradeKit() {
            return isUpgradeKit;
        }

        public AugmentTarget getTarget() {
            return target;
        }

        @Override
        public CoreCatalogAddon copy() {
            AugmentAddon cp = new AugmentAddon(getId(), getName(), getDescription(), getItemIcon(), getParallelMultiplier(), getDurationMultiplier(), getEutMultiplier(), isUpgradeKit, target);
            cp.setModId(getModId());
            cp.setDiscoverySource(getDiscoverySource());
            cp.setItemStackSample(getItemStackSample());
            return cp;
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = super.serializeNBT();
            tag.putBoolean("isUpgradeKit", isUpgradeKit);
            tag.putString("augmentTarget", target.name());
            return tag;
        }

        @Override
        public void deserializeAdditionalNBT(CompoundTag tag) {
            super.deserializeAdditionalNBT(tag);
            if (tag.contains("isUpgradeKit")) {
                isUpgradeKit = tag.getBoolean("isUpgradeKit");
            }
            if (tag.contains("augmentTarget")) {
                try {
                    this.target = AugmentTarget.valueOf(tag.getString("augmentTarget"));
                } catch (Throwable ignored) {}
            }
        }
    }

    public static class Augments {

        private static final Class<?> DYNAMO_BLOCK_ENTITY_CLS;
        private static final Class<?> MACHINE_BLOCK_ENTITY_CLS;
        private static final Class<?> THERMAL_CORE_CONFIG_CLS;

        static {
            ClassLoader cl = Augments.class.getClassLoader();
            Class<?> dynCls = null;
            try {
                dynCls = Class.forName("cofh.thermal.expansion.block.entity.dynamo.DynamoBlockEntity", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            DYNAMO_BLOCK_ENTITY_CLS = dynCls;

            Class<?> machCls = null;
            try {
                machCls = Class.forName("cofh.thermal.expansion.block.entity.machine.MachineBlockEntity", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            MACHINE_BLOCK_ENTITY_CLS = machCls;

            Class<?> cfgCls = null;
            try {
                cfgCls = Class.forName("cofh.thermal.core.config.ThermalCoreConfig", false, cl);
            } catch (ReflectiveOperationException | LinkageError ignored) {}
            THERMAL_CORE_CONFIG_CLS = cfgCls;
        }

        public static CoreCatalogAddon parseThermalAugment(ItemStack stack, ResourceLocation id) {
            if (stack == null || stack.isEmpty()) {
                return null;
            }

            CompoundTag augTag = extractAugmentTag(stack);
            if (augTag == null) {
                return null;
            }

            CoreCatalogAddon addon = parseThermalAugmentTag(augTag, stack.getHoverName().getString(), id);
            if (addon != null) {
                addon.setItemStackSample(stack);
                addon.setDiscoverySource((stack.hasTag() ? "Active Recipe Output NBT (AugmentData)" : "Thermal IAugmentItem Reflection") + " [" + id + "]");
            }
            return addon;
        }

        private static CompoundTag extractAugmentTag(ItemStack stack) {
            if (stack.hasTag()) {
                CompoundTag tag = stack.getTag();
                if (tag != null) {
                    if (tag.contains("AugmentData")) return tag.getCompound("AugmentData");
                    if (hasAnyAugmentKey(tag)) return tag;
                }
            }

            CompoundTag methodTag = inspectAugmentMethods(stack);
            if (methodTag != null) return methodTag;

            return inspectAugmentFields(stack);
        }

        private static CompoundTag inspectAugmentMethods(ItemStack stack) {
            Item item = stack.getItem();
            for (Method m : item.getClass().getMethods()) {
                CompoundTag tag = tryInvokeAugmentMethod(m, item, stack);
                if (tag != null) return tag;
            }
            return null;
        }

        private static CompoundTag tryInvokeAugmentMethod(Method m, Item item, ItemStack stack) {
            String mn = m.getName().toLowerCase(Locale.ROOT);
            if (!mn.contains("augmentdata") && !mn.contains("augmenttag") && !mn.contains("augment") && !mn.contains("data")) {
                return null;
            }
            try {
                Object res = null;
                if (m.getParameterCount() == 1 && m.getParameterTypes()[0].isAssignableFrom(ItemStack.class)) {
                    res = m.invoke(item, stack);
                } else if (m.getParameterCount() == 0) {
                    res = m.invoke(item);
                }
                if (res instanceof CompoundTag ct && hasAnyAugmentKey(ct)) {
                    return ct;
                }
            } catch (ReflectiveOperationException ignored) {}
            return null;
        }

        private static CompoundTag inspectAugmentFields(ItemStack stack) {
            Class<?> cl = stack.getItem().getClass();
            while (cl != null && cl != Object.class) {
                CompoundTag tag = inspectClassAugmentFields(cl, stack.getItem());
                if (tag != null) return tag;
                cl = cl.getSuperclass();
            }
            return null;
        }

        private static CompoundTag inspectClassAugmentFields(Class<?> cl, Item item) {
            for (Field f : cl.getDeclaredFields()) {
                CompoundTag tag = tryExtractAugmentField(f, item);
                if (tag != null) return tag;
            }
            return null;
        }

        private static CompoundTag tryExtractAugmentField(Field f, Item item) {
            try {
                f.setAccessible(true);
                Object fVal = f.get(item);
                if (fVal instanceof CompoundTag ct) {
                    if (ct.contains("AugmentData")) return ct.getCompound("AugmentData");
                    if (hasAnyAugmentKey(ct)) return ct;
                }
            } catch (ReflectiveOperationException ignored) {}
            return null;
        }

        private static boolean hasAnyAugmentKey(CompoundTag tag) {
            if (tag == null || tag.isEmpty()) return false;
            return tag.contains("Scale") || tag.contains("BaseMod") || tag.contains("DynScale") || tag.contains("DynamoScale")
                    || tag.contains("Parallel") || tag.contains("Factor") || tag.contains("Tier") || tag.contains("Level")
                    || tag.contains("DynamoPower") || tag.contains("DynPower") || tag.contains("PowerMod") || tag.contains("EnergyMod")
                    || tag.contains("ProcessPower") || tag.contains("MachinePower") || tag.contains("SteamMod")
                    || tag.contains("DynamoEnergy") || tag.contains("DynEnergy") || tag.contains("SpeedMod") || tag.contains("FuelMod")
                    || tag.contains("EfficiencyMod") || tag.contains("ProcessEnergy") || tag.contains("MachineEnergy")
                    || tag.contains("ProcessSpeed") || tag.contains("Type") || tag.contains("AugmentData");
        }

        public static CoreCatalogAddon parseThermalAugmentTag(CompoundTag augTag, String name, ResourceLocation id) {
            if (augTag == null) return null;

            if (augTag.contains("AugmentData")) {
                augTag = augTag.getCompound("AugmentData");
            }

            int parallel = extractTagInt(augTag, 1, "Scale", "BaseMod", "Factor", "Tier", "Level", "DynScale", "DynamoScale", "MachineScale", "Parallel");
            double eutMult = calculateEutMultiplier(augTag);
            double durMult = calculateDurationMultiplier(augTag);

            if (parallel <= 1 && eutMult == 1.0 && durMult == 1.0) {
                return null;
            }

            boolean isKit = parallel > 1;
            AugmentAddon.AugmentTarget target = resolveAugmentTarget(augTag, id, isKit);
            String desc = formatAugmentDescription(isKit, parallel, eutMult, durMult);
            String addonId = id.toString() + (parallel > 1 ? "_scale_" + parallel : "");

            AugmentAddon addon = new AugmentAddon(addonId, name == null || name.isEmpty() ? id.getPath() : name, desc, id, parallel, durMult, eutMult, isKit, target);
            addon.setDiscoverySource("AugmentData NBT Tag [" + id + "]");
            return addon;
        }

        private static double calculateEutMultiplier(CompoundTag augTag) {
            if (augTag.contains("DynamoPower") || augTag.contains("DynPower")) {
                return 1.0 + extractTagRawNumber(augTag, "DynamoPower", "DynPower");
            } else if (augTag.contains("MachinePower") || augTag.contains("ProcessPower")) {
                return 1.0 + extractTagRawNumber(augTag, "MachinePower", "ProcessPower");
            } else if (augTag.contains("PowerMod") || augTag.contains("EnergyMod")) {
                return extractTagNumber(augTag, "PowerMod", "EnergyMod");
            }
            return 1.0;
        }

        private static double calculateDurationMultiplier(CompoundTag augTag) {
            if (augTag.contains("DynamoEnergy") || augTag.contains("DynEnergy")) {
                return extractTagNumber(augTag, "DynamoEnergy", "DynEnergy");
            } else if (augTag.contains("MachineSpeed") || augTag.contains("ProcessSpeed")) {
                double spd = extractTagRawNumber(augTag, "MachineSpeed", "ProcessSpeed");
                return spd > 0 ? 1.0 / (1.0 + spd) : 1.0;
            } else if (augTag.contains("SpeedMod")) {
                double spdMod = extractTagNumber(augTag, "SpeedMod");
                return spdMod > 0 ? 1.0 / spdMod : 1.0;
            } else if (augTag.contains("FuelMod")) {
                return extractTagNumber(augTag, "FuelMod");
            } else if (augTag.contains("EfficiencyMod") || augTag.contains("ProcessEnergy") || augTag.contains("MachineEnergy")) {
                return extractTagNumber(augTag, "EfficiencyMod", "ProcessEnergy", "MachineEnergy");
            }
            return 1.0;
        }

        private static final java.util.Set<String> DYNAMO_AUGMENT_TYPES = java.util.Set.of("dynamo", "fuel");
        private static final java.util.Set<String> MACHINE_AUGMENT_TYPES = java.util.Set.of("machine", "process");

        private static final java.util.Set<String> DYNAMO_AUGMENT_PATHS = java.util.Set.of(
                "dynamo", "reaction_chamber", "injector", "flux_linkage"
        );
        private static final java.util.Set<String> MACHINE_AUGMENT_PATHS = java.util.Set.of(
                "machine", "sieve", "reclamation", "catalyst", "filter"
        );

        private static AugmentAddon.AugmentTarget resolveAugmentTarget(CompoundTag augTag, ResourceLocation id, boolean isKit) {
            if (isKit) return AugmentAddon.AugmentTarget.ALL;

            String typeStr = augTag.getString("Type").toLowerCase(Locale.ROOT);
            String path = id != null ? id.getPath().toLowerCase(Locale.ROOT) : "";

            boolean hasDynamoKeys = augTag.contains("DynamoPower") || augTag.contains("DynPower") || augTag.contains("DynamoEnergy") || augTag.contains("DynEnergy") || augTag.contains("FuelMod");
            boolean hasMachineKeys = augTag.contains("MachinePower") || augTag.contains("ProcessPower") || augTag.contains("MachineSpeed") || augTag.contains("ProcessSpeed") || augTag.contains("MachineEnergy");

            boolean isDynamo = hasDynamoKeys || DYNAMO_AUGMENT_TYPES.contains(typeStr) || path.startsWith("dynamo") || DYNAMO_AUGMENT_PATHS.contains(path);
            boolean isMachine = hasMachineKeys || MACHINE_AUGMENT_TYPES.contains(typeStr) || path.startsWith("machine") || MACHINE_AUGMENT_PATHS.contains(path);

            if (isDynamo) {
                return AugmentAddon.AugmentTarget.DYNAMO;
            } else if (isMachine) {
                return AugmentAddon.AugmentTarget.MACHINE;
            }

            return AugmentAddon.AugmentTarget.ALL;
        }

        private static String formatAugmentDescription(boolean isKit, int parallel, double eutMult, double durMult) {
            if (isKit) {
                return String.format(Locale.ROOT, "⚡ %dx Scale", parallel);
            } else if (eutMult != 1.0 && durMult != 1.0) {
                return String.format(Locale.ROOT, "⚡%+d%% · ⏱%+d%%", (int) Math.round((eutMult - 1.0) * 100), (int) Math.round((durMult - 1.0) * 100));
            } else if (durMult != 1.0) {
                return String.format(Locale.ROOT, "⏱ Fuel: %+d%%", (int) Math.round((durMult - 1.0) * 100));
            } else if (eutMult != 1.0) {
                return String.format(Locale.ROOT, "⚡ Output: %+d%%", (int) Math.round((eutMult - 1.0) * 100));
            }
            return "";
        }

        public static final Set<ResourceLocation> KNOWN_DYNAMO_CATEGORIES = Set.of(
                ResourceLocation.tryParse("thermal:dynamo_stirling"),
                ResourceLocation.tryParse("thermal:dynamo_compression"),
                ResourceLocation.tryParse("thermal:dynamo_magmatic"),
                ResourceLocation.tryParse("thermal:dynamo_numismatic"),
                ResourceLocation.tryParse("thermal:dynamo_lapidary"),
                ResourceLocation.tryParse("thermal:dynamo_disenchantment"),
                ResourceLocation.tryParse("thermal:dynamo_gourmand"),
                ResourceLocation.tryParse("thermal:stirling_fuel"),
                ResourceLocation.tryParse("thermal:compression_fuel"),
                ResourceLocation.tryParse("thermal:magmatic_fuel"),
                ResourceLocation.tryParse("thermal:numismatic_fuel"),
                ResourceLocation.tryParse("thermal:lapidary_fuel"),
                ResourceLocation.tryParse("thermal:disenchantment_fuel"),
                ResourceLocation.tryParse("thermal:gourmand_fuel"),
                ResourceLocation.tryParse("thermal:dynamo_steam"),
                ResourceLocation.tryParse("systeams:steam_dynamo")
        );

        public static final Set<ResourceLocation> KNOWN_DYNAMO_ICONS = Set.of(
                ResourceLocation.tryParse("thermal:dynamo_stirling"),
                ResourceLocation.tryParse("thermal:dynamo_compression"),
                ResourceLocation.tryParse("thermal:dynamo_magmatic"),
                ResourceLocation.tryParse("thermal:dynamo_numismatic"),
                ResourceLocation.tryParse("thermal:dynamo_lapidary"),
                ResourceLocation.tryParse("thermal:dynamo_disenchantment"),
                ResourceLocation.tryParse("thermal:dynamo_gourmand"),
                ResourceLocation.tryParse("thermal:dynamo_steam"),
                ResourceLocation.tryParse("systeams:steam_dynamo")
        );

        public static boolean isDynamoNode(CoreModelNode node) {
            if (node == null) return false;
            if (node.isGenerator() || node.getBaseEUt() < 0) return true;

            if (node.getRecipeCategoryId() != null && KNOWN_DYNAMO_CATEGORIES.contains(node.getRecipeCategoryId())) {
                return true;
            }
            if (node.getMachineIcon() != null) {
                ResourceLocation icon = node.getMachineIcon();
                if (KNOWN_DYNAMO_ICONS.contains(icon) || KNOWN_DYNAMO_CATEGORIES.contains(icon) || isDynamoItem(icon)) {
                    return true;
                }
            }
            return false;
        }

        public static double extractTagRawNumber(CompoundTag tag, String... keys) {
            if (tag == null) return 0.0;
            for (String k : keys) {
                if (tag.contains(k) && tag.get(k) instanceof NumericTag num) {
                    return num.getAsDouble();
                }
            }
            return 0.0;
        }

        public static double extractTagNumber(CompoundTag tag, String... keys) {
            if (tag == null) return 1.0;
            for (String k : keys) {
                if (tag.contains(k) && tag.get(k) instanceof NumericTag num) {
                    return num.getAsDouble();
                }
            }
            return 1.0;
        }

        public static int extractTagInt(CompoundTag tag, int def, String... keys) {
            if (tag == null) return def;
            for (String k : keys) {
                if (tag.contains(k) && tag.get(k) instanceof NumericTag num) {
                    int val = (int) Math.round(num.getAsDouble());
                    if (val > 0) return val;
                }
            }
            return def;
        }

        public static boolean isThermalMachine(CoreModelNode node) {
            if (node == null) return false;

            ResourceLocation icon = node.getMachineIcon();
            if (icon != null && isThermalNamespaceOrTag(icon)) {
                return true;
            }

            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null && isThermalNamespace(catId.getNamespace())) {
                return true;
            }

            return node.getAddons().stream().anyMatch(a -> a instanceof AugmentAddon || a.getCategory() == CoreCatalogAddon.Category.THERMAL_AUGMENT || "thermal".equals(a.getModId()));
        }

        private static boolean isThermalNamespace(String ns) {
            String lower = ns.toLowerCase(Locale.ROOT);
            return lower.equals("thermal") || lower.equals("thermal_expansion") || lower.equals("thermal_foundation")
                    || lower.equals("thermal_innovation") || lower.equals("thermal_extra") || lower.equals("cofh_core")
                    || lower.equals("systeams");
        }

        private static boolean isThermalNamespaceOrTag(ResourceLocation icon) {
            return isThermalNamespace(icon.getNamespace()) || isThermalTaggedItem(icon);
        }

        public static boolean isThermalTaggedItem(ResourceLocation id) {
            if (id == null) return false;
            if (isThermalNamespace(id.getNamespace())) return true;
            return hasItemTag(id, "thermal:dynamos", "systeams:dynamos", "thermal:machines", "systeams:machines", "systeams:boilers");
        }

        public static boolean isDynamoItem(ResourceLocation id) {
            if (id == null) return false;
            if (hasItemTag(id, "thermal:dynamos", "systeams:dynamos", "forge:dynamos")) return true;
            return checkItemClassHierarchy(id, "Dynamo");
        }

        public static boolean isBoilerItem(ResourceLocation id) {
            if (id == null) return false;
            if (hasItemTag(id, "systeams:boilers", "thermal:boilers", "forge:boilers")) return true;
            return checkItemClassHierarchy(id, "Boiler");
        }

        private static boolean checkItemClassHierarchy(ResourceLocation id, String searchName) {
            if (id == null || ForgeRegistries.ITEMS == null) return false;
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null) return false;
            return matchesClassOrInterface(item.getClass(), searchName);
        }

        private static boolean matchesClassOrInterface(Class<?> clazz, String searchName) {
            Class<?> cur = clazz;
            while (cur != null && cur != Object.class) {
                if (cur.getSimpleName().contains(searchName)) return true;
                if (interfacesContain(cur.getInterfaces(), searchName)) return true;
                cur = cur.getSuperclass();
            }
            return false;
        }

        private static boolean interfacesContain(Class<?>[] ifaces, String searchName) {
            for (Class<?> iface : ifaces) {
                if (iface.getSimpleName().contains(searchName)) return true;
            }
            return false;
        }

        private static boolean hasItemTag(ResourceLocation id, String... tagIds) {
            if (id == null || ForgeRegistries.ITEMS == null) return false;
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null) return false;

            var holderOpt = ForgeRegistries.ITEMS.getHolder(item);
            if (holderOpt.isPresent()) {
                var holder = holderOpt.get();
                var itemReg = Registries.ITEM;
                for (String t : tagIds) {
                    TagKey<Item> tagKey = TagKey.create(itemReg, ResourceLocation.tryParse(t));
                    if (holder.containsTag(tagKey)) {
                        return true;
                    }
                }
            }
            return false;
        }

        public static boolean isDynamoRecipe(Object backing) {
            if (backing == null) return false;
            Class<?> cl = backing.getClass();
            while (cl != null && cl != Object.class) {
                String name = cl.getName();
                String simpleName = cl.getSimpleName();
                if (name.equals("cofh.thermal.lib.util.recipes.ThermalFuel") ||
                    name.equals("chiefarug.mods.systeams.recipe.SteamFuel") ||
                    simpleName.endsWith("Fuel") || simpleName.endsWith("FuelRecipe") ||
                    simpleName.equals("DynamoFuel")) {
                    return true;
                }
                for (Class<?> iface : cl.getInterfaces()) {
                    String iname = iface.getSimpleName();
                    if (iname.endsWith("Fuel") || iname.endsWith("FuelRecipe") || iname.contains("Dynamo")) {
                        return true;
                    }
                }
                cl = cl.getSuperclass();
            }
            return false;
        }

        public static boolean isBoilerRecipe(Object backing) {
            if (backing == null) return false;
            Class<?> cl = backing.getClass();
            while (cl != null && cl != Object.class) {
                String name = cl.getName();
                String simpleName = cl.getSimpleName();
                if (name.equals("chiefarug.mods.systeams.recipe.BoilingRecipe") ||
                    simpleName.endsWith("Boil") || simpleName.endsWith("Boiler") ||
                    simpleName.endsWith("BoilingRecipe") || simpleName.endsWith("BoilerRecipe")) {
                    return true;
                }
                for (Class<?> iface : cl.getInterfaces()) {
                    String iname = iface.getSimpleName();
                    if (iname.endsWith("Boiler") || iname.endsWith("BoilingRecipe") || iname.endsWith("BoilerRecipe")) {
                        return true;
                    }
                }
                cl = cl.getSuperclass();
            }
            return false;
        }

        public static double getThermalDynamoBasePowerRF(ResourceLocation dynamoId) {
            double power = readStaticDoubleField(DYNAMO_BLOCK_ENTITY_CLS, name ->
                    name.equalsIgnoreCase("BASE_POWER") || name.equalsIgnoreCase("DEFAULT_POWER"));
            if (power > 0) return power;

            power = readStaticDoubleField(THERMAL_CORE_CONFIG_CLS, name -> {
                String lower = name.toLowerCase(Locale.ROOT);
                return lower.contains("dynamopower") || lower.contains("defaultpower");
            });
            if (power > 0) return power;

            return 200.0;
        }

        public static double getThermalMachineBasePowerRF(ResourceLocation machineId) {
            double power = readStaticDoubleField(MACHINE_BLOCK_ENTITY_CLS, name ->
                    name.equalsIgnoreCase("BASE_POWER") || name.equalsIgnoreCase("DEFAULT_POWER"));
            return power > 0 ? power : 20.0;
        }

        private static double readStaticDoubleField(Class<?> cls, java.util.function.Predicate<String> nameFilter) {
            if (cls == null) return 0.0;
            for (Field f : cls.getDeclaredFields()) {
                if (!nameFilter.test(f.getName())) continue;
                try {
                    f.setAccessible(true);
                    Object val = f.get(null);
                    if (val instanceof Number num && num.doubleValue() > 0) {
                        return num.doubleValue();
                    }
                } catch (ReflectiveOperationException ignored) {}
            }
            return 0.0;
        }

        public static boolean isThermalUpgradeKit(CoreCatalogAddon addon) {
            if (addon == null) return false;
            if (addon instanceof AugmentAddon ta && ta.isUpgradeKit()) return true;
            if (addon.isUpgradeTierKit()) return true;
            if (addon.getCategory() == CoreCatalogAddon.Category.THERMAL_AUGMENT) {
                return addon.getParallelMultiplier() > 1;
            }
            return false;
        }

        public static boolean canInstallThermalAddon(CoreModelNode node, CoreCatalogAddon addon, BiPredicate<CoreModelNode, CoreCatalogAddon> compatibilityChecker) {
            if (node == null || addon == null) return false;
            if (compatibilityChecker != null && !compatibilityChecker.test(node, addon)) return false;
            if (isThermalUpgradeKit(addon)) {
                boolean sameKitInstalled = node.getAddons().stream().anyMatch(a -> a.getId().equals(addon.getId()));
                return !sameKitInstalled;
            }
            long nonKitCount = node.getAddons().stream().filter(a -> !isThermalUpgradeKit(a)).count();
            return nonKitCount < 3;
        }

        public static void onThermalAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            if (isThermalUpgradeKit(addon)) {
                node.getAddons().removeIf(Augments::isThermalUpgradeKit);
            }
            node.getAddons().add(addon);
        }

        public static void handleInstallThermalAddon(CoreModelNode node, CoreCatalogAddon addon, boolean shiftClick) {
            if (node == null || addon == null) return;
            if (isThermalUpgradeKit(addon)) {
                onThermalAddonInstalled(node, addon.copy());
            } else {
                long nonKitCount = node.getAddons().stream().filter(a -> !isThermalUpgradeKit(a)).count();
                if (shiftClick) {
                    int toAdd = (int) (3 - nonKitCount);
                    for (int k = 0; k < toAdd; k++) {
                        onThermalAddonInstalled(node, addon.copy());
                    }
                } else {
                    if (nonKitCount < 3) {
                        onThermalAddonInstalled(node, addon.copy());
                    }
                }
            }
        }

        public static void handleUninstallThermalAddon(CoreModelNode node, CoreCatalogAddon addon, BiConsumer<CoreModelNode, CoreCatalogAddon> onRemovedCallback) {
            if (node == null || addon == null) return;
            if (isThermalUpgradeKit(addon)) {
                node.getAddons().removeIf(a -> a.getId().equals(addon.getId()) || isThermalUpgradeKit(a));
                if (onRemovedCallback != null) {
                    onRemovedCallback.accept(node, addon);
                }
            } else {
                node.removeSingleAddon(addon.getId());
            }
        }

        public static void buildThermalAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
            if (addon == null || tooltip == null) return;
            if (isThermalUpgradeKit(addon)) {
                buildUpgradeKitTooltip(node, addon, isActiveAddon, tooltip);
            } else {
                buildRegularAugmentTooltip(node, addon, isActiveAddon, tooltip);
            }
        }

        private static void buildUpgradeKitTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
            tooltip.add(Component.literal("§6").append(Component.translatable("gui.gtcalcboard.addon.thermal.upgrade_desc", addon.getParallelMultiplier())));
            if (isActiveAddon) {
                tooltip.add(Component.literal("§c").append(Component.translatable("gui.gtcalcboard.addon.thermal.remove_kit")));
            } else {
                boolean isInst = node != null && node.getAddons().stream().anyMatch(a -> a.getId().equals(addon.getId()));
                if (isInst) {
                    tooltip.add(Component.literal("§c").append(Component.translatable("gui.gtcalcboard.addon.thermal.remove_kit")));
                } else {
                    tooltip.add(Component.literal("§a").append(Component.translatable("gui.gtcalcboard.addon.thermal.install_kit")));
                }
            }
        }

        private static void buildRegularAugmentTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
            boolean isGenerator = node != null && (node.isGenerator() || isDynamoNode(node));
            double eutMult = addon.getEutMultiplier();
            double durMult = addon.getDurationMultiplier();
            int parallel = addon.getParallelMultiplier();

            if (parallel > 1) {
                tooltip.add(Component.literal("§d⚡ ").append(Component.translatable("gui.gtcalcboard.addon.thermal.scale_factor", parallel)));
            }
            if (eutMult != 1.0) {
                String pctStr = String.format(Locale.ROOT, "%+d%%", (int) Math.round((eutMult - 1.0) * 100));
                String multStr = String.format(Locale.ROOT, "%.2fx", eutMult);
                String key = isGenerator ? "gui.gtcalcboard.addon.thermal.power_output" : "gui.gtcalcboard.addon.thermal.machine_power";
                tooltip.add(Component.literal("§b⚡ ").append(Component.translatable(key, pctStr, multStr)));
            }
            if (durMult != 1.0) {
                String multStr = String.format(Locale.ROOT, "%.2fx", durMult);
                String pctStr = String.format(Locale.ROOT, "%+d%%", (int) Math.round((durMult - 1.0) * 100));
                String key = isGenerator ? "gui.gtcalcboard.addon.thermal.fuel_energy" : "gui.gtcalcboard.addon.thermal.process_duration";
                tooltip.add(Component.literal("§e⏱ ").append(Component.translatable(key, multStr, pctStr)));
            }

            long totalRegAugs = node != null ? node.getAddons().stream().filter(a -> !isThermalUpgradeKit(a)).count() : 0;
            int targetCount = node != null ? (int) node.getAddons().stream().filter(a -> a.getId().equals(addon.getId())).count() : 0;

            if (targetCount > 1 && (eutMult != 1.0 || durMult != 1.0 || parallel > 1)) {
                String combSummary = formatCombinedSummary(eutMult, durMult, parallel, targetCount);
                tooltip.add(Component.literal("§a  ↳ ").append(Component.translatable("gui.gtcalcboard.addon.thermal.combined_effect", targetCount, combSummary)));
            }

            tooltip.add(Component.literal("§7").append(Component.translatable("gui.gtcalcboard.addon.thermal.slots", totalRegAugs)));
            if (targetCount > 0) {
                tooltip.add(Component.literal("§a").append(Component.translatable("gui.gtcalcboard.addon.thermal.installed", targetCount)));
                if (!isActiveAddon) {
                    if (totalRegAugs < 3) {
                        tooltip.add(Component.literal("§a").append(Component.translatable("gui.gtcalcboard.addon.thermal.add_copy")));
                    }
                    tooltip.add(Component.literal("§c").append(Component.translatable("gui.gtcalcboard.addon.thermal.remove_copy")));
                }
            } else {
                if (totalRegAugs < 3) {
                    tooltip.add(Component.literal("§a").append(Component.translatable("gui.gtcalcboard.addon.thermal.install")));
                } else {
                    tooltip.add(Component.literal("§e").append(Component.translatable("gui.gtcalcboard.addon.thermal.slots_full")));
                }
            }
        }

        private static String formatCombinedSummary(double eutMult, double durMult, int parallel, int count) {
            StringBuilder sb = new StringBuilder();
            if (parallel > 1) {
                sb.append(String.format(Locale.ROOT, "⚡%dx ", (int) Math.pow(parallel, count)));
            }
            if (eutMult != 1.0) {
                sb.append(String.format(Locale.ROOT, "⚡%.2fx ", Math.pow(eutMult, count)));
            }
            if (durMult != 1.0) {
                sb.append(String.format(Locale.ROOT, "⏱%.2fx ", Math.pow(durMult, count)));
            }
            return sb.toString().trim();
        }
    }
}
