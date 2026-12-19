package com.gtceu.calcboard;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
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

/** Thermal Series (Expansion, Foundation, Innovation): dynamos, machines, augments and upgrade kits. */
public class CompatThermal implements CoreMods.Adapter {

    static {
        Properties.init();
        CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.THERMAL_AUGMENT, (id, name, desc, icon, tag) -> new AugmentAddon(id, name, desc, icon));
    }

    @Override
    public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
        return Set.of(
                CoreMods.HardwareAddons.class,
                CoreMods.EnergySimulation.class,
                CoreMods.CompoundRecipes.class,
                CoreMods.CapabilityMatrixProvider.class);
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
            return ModList.get() == null || CoreUtil.ModCompat.isThermalLoaded() || ModList.get().isLoaded("cofh_core");
        } catch (Throwable ignored) {
            return true;
        }
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        String ns = categoryId.getNamespace();
        return ns.equals("thermal") || ns.equals("thermal_expansion") || ns.equals("cofh_core");
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        if (node.getMachineIcon() != null && "gtceu".equalsIgnoreCase(node.getMachineIcon().getNamespace())
                && CompatGregtechPower.Boilers.isBoilerRecipe(node)) {
            return false;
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

    /** Augments made for dynamos don't fit machines and the other way round. */
    @Override
    public boolean isAddonCompatible(CoreModelNode node, CoreCatalogAddon addon) {
        if (node == null || addon == null) return false;
        if (addon.getCategory().equals(CoreCatalogAddon.Category.CUSTOM)) return true;
        if (!addon.getCategory().equals(CoreCatalogAddon.Category.THERMAL_AUGMENT)) return false;
        if (addon instanceof AugmentAddon ta) {
            boolean isDynamo = Augments.isDynamoNode(node);
            return !(ta.getTarget() == AugmentAddon.AugmentTarget.DYNAMO && !isDynamo)
                    && !(ta.getTarget() == AugmentAddon.AugmentTarget.MACHINE && isDynamo);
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
        // Thermal needs nothing here; the default would mark the overclock dirty.
    }

    @Override
    public String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
        return augmentBadge(addon);
    }

    /** The badge on an installed augment. Also used by the Systeams adapter. */
    static String augmentBadge(CoreCatalogAddon addon) {
        if (addon == null) return "";
        if ((addon instanceof AugmentAddon ta && ta.isUpgradeKit()) || addon.getParallelMultiplier() > 1) {
            return String.format("§d⚡%dx", addon.getParallelMultiplier());
        }
        boolean eut = addon.getEutMultiplier() != 1.0;
        boolean dur = addon.getDurationMultiplier() != 1.0;
        if (eut && dur) return String.format("§e⚡%.1fx ⏱%.1fx", addon.getEutMultiplier(), addon.getDurationMultiplier());
        if (eut) return String.format("§e⚡%.1fx", addon.getEutMultiplier());
        if (dur) return String.format("§a⏱%.1fx", addon.getDurationMultiplier());
        return "";
    }

    @Override
    public void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
        Crawler.discoverAddons(collector, recipeOutputStacks);
    }

    @Override
    public boolean adaptRecipeDetails(Object emiRecipeObj, Object backing, CoreModelRecipe.Details details) {
        return Recipes.adaptRecipeDetails(emiRecipeObj, backing, details);
    }

    @Override
    public boolean isThermalMachine(CoreModelNode node) {
        return Augments.isThermalMachine(node);
    }

    /** The recipe's energy in RF, from getEnergy() or the energy field, or 0. */
    public static long extractEnergyRF(Object backing) {
        if (backing == null) return 0;
        try {
            return backing.getClass().getMethod("getEnergy").invoke(backing) instanceof Number num ? num.longValue() : 0;
        } catch (Throwable ignored) {
            try {
                Field energyField = backing.getClass().getDeclaredField("energy");
                energyField.setAccessible(true);
                return energyField.get(backing) instanceof Number num ? num.longValue() : 0;
            } catch (Throwable ignored2) {
                return 0;
            }
        }
    }

    @Override
    public CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
        double scaleFactor = Math.max(1, node.getCombinedParallelMultiplier());
        double powerMult = Math.max(0.01, node.getCombinedEutMultiplier());
        double rawDuration = isGenerator
                ? node.getBaseDurationTicks() * Math.max(0.01, node.getCombinedDurationMultiplier()) / (scaleFactor * powerMult)
                : node.getBaseDurationTicks() / (scaleFactor * node.getCombinedDurationMultiplier());
        double batchesPerTick = (rawDuration < 1.0 && rawDuration > 0.0) ? (1.0 / rawDuration) : 1.0;
        double finalEut = Math.max(1.0, node.getBaseEUt() * scaleFactor * powerMult);
        return new CoreModelTypes.Overclock.OverclockResult(Math.max(1.0, rawDuration), finalEut, batchesPerTick, 0);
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
        return node == null ? 0.0 : node.getOverclockResult().eut();
    }

    @Override
    public String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
        if (node == null) return "";
        if (node.getEnergyType() == CoreModelTypes.Energy.HEAT_OR_SELF) {
            return node.getEfficiency() < 0.999 ? String.format(Locale.ROOT, "§e♨%.0f%%", node.getEfficiency() * 100.0) : "§6♨";
        }
        return rfStats(node);
    }

    /** "+N RF/t" for a dynamo or "N RF/t" for a machine, with the efficiency when below 100%. Also used by Systeams. */
    static String rfStats(CoreModelNode node) {
        String rfStr = String.format(Locale.ROOT, node.isGenerator() ? "§a+%,.0f RF/t" : "§e%,.0f RF/t", node.getEffectiveTotalEUt());
        return node.getEfficiency() < 0.999 ? String.format(Locale.ROOT, "§e⚡%.0f%% %s", node.getEfficiency() * 100.0, rfStr) : rfStr;
    }

    static Component durationLine(CoreModelNode node) {
        return Component.literal(String.format(Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond()));
    }

    @Override
    public List<Component> buildEnergyTooltip(CoreModelNode node) {
        List<Component> lines = new ArrayList<>();
        if (node == null) return lines;
        double totPower = node.getEffectiveTotalEUt();
        if (node.isGenerator()) {
            lines.add(Component.literal("§a⚡ " + Component.translatable("gui.gtcalcboard.dynamo_badge").getString()));
            lines.add(Component.literal(String.format(Locale.ROOT, "§7Total Generation: §a+%,.2f RF/t §7(§a+%,.2f EU/t eq§7)", totPower, totPower / 4.0)));
        } else {
            lines.add(Component.literal("§e⚡ " + Component.translatable("gui.gtcalcboard.total_power").getString()));
            lines.add(Component.literal(String.format(Locale.ROOT, "§7Total Consumption: §c%,.2f RF/t §7(§c%,.2f EU/t eq§7)", totPower, totPower / 4.0)));
        }
        lines.add(durationLine(node));
        return lines;
    }

    @Override
    public CoreModelTypes.Energy getEnergyType(CoreModelNode node) {
        return CoreModelTypes.Energy.ELECTRIC_FE;
    }

    private static final Set<ResourceLocation> WATER_FLUID_IDS = Set.of(
            ResourceLocation.tryParse("minecraft:water"),
            ResourceLocation.tryParse("minecraft:flowing_water"));
    private static final Set<ResourceLocation> STEAM_FLUID_IDS = Set.of(
            ResourceLocation.tryParse("gtceu:steam"),
            ResourceLocation.tryParse("thermal:steam"),
            ResourceLocation.tryParse("systeams:steamier"),
            ResourceLocation.tryParse("systeams:steamiest"),
            ResourceLocation.tryParse("systeams:steamiester"),
            ResourceLocation.tryParse("systeams:steamiestest"));

    static boolean isSteamFluid(ResourceLocation id) {
        return id != null && (STEAM_FLUID_IDS.contains(id) || id.getPath().equals("steam"));
    }

    /** Water in and steam out follow the fuel augments. Also used by Systeams. */
    static double waterSteamRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        if (node == null || stack == null || !stack.isFluid()) return defaultRate;
        ResourceLocation id = stack.getId();
        boolean scaled = isInput ? id != null && (WATER_FLUID_IDS.contains(id) || id.getPath().equals("water")) : isSteamFluid(id);
        return scaled ? defaultRate * Math.max(0.01, node.getCombinedDurationMultiplier()) : defaultRate;
    }

    @Override
    public double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        return waterSteamRate(node, stack, isInput, defaultRate);
    }

    @Override
    public double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        return waterSteamRate(node, stack, isInput, defaultRate);
    }

    /** Finds Thermal augments and KubeJS upgrade kits that carry AugmentData. */
    public static class Crawler {

        private static final String[] CANDIDATE_PATH_PARTS = {"augment", "upgrade_kit", "integral_component", "reaction_chamber",
                "injector", "amplifier", "sieve", "throttle"};

        public static void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
            Set<String> seenIds = new HashSet<>();
            for (CoreCatalogAddon a : collector) {
                if (a != null && a.getId() != null) seenIds.add(a.getId());
            }

            Map<Item, ItemStack> nbtItemSamples = new HashMap<>();
            Set<Item> activeRecipeItems = new HashSet<>();
            if (recipeOutputStacks != null) {
                for (ItemStack s : recipeOutputStacks) {
                    if (s == null || s.isEmpty()) continue;
                    activeRecipeItems.add(s.getItem());
                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(s.getItem());
                    if (id == null) continue;
                    if (s.hasTag()) nbtItemSamples.put(s.getItem(), s);
                    addAugment(collector, seenIds, s, id);
                }
            }

            try {
                for (Item item : ForgeRegistries.ITEMS) {
                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                    if (id == null) continue;
                    // Once recipes are scanned, only items that some recipe makes.
                    if (!activeRecipeItems.isEmpty() && !activeRecipeItems.contains(item)) continue;
                    String ns = id.getNamespace();
                    String path = id.getPath();
                    if (!Augments.isThermalNamespace(ns) && !ns.equals("kubejs")
                            && Arrays.stream(CANDIDATE_PATH_PARTS).noneMatch(path::contains)) continue;
                    try {
                        if (CoreCatalogCrawler.isItemDisabledOrHidden(item, activeRecipeItems)) continue;
                    } catch (Throwable ignored) {
                        continue;
                    }
                    addAugment(collector, seenIds, nbtItemSamples.getOrDefault(item, new ItemStack(item)), id);
                }
            } catch (Throwable ignored) {}
        }

        /** Reads the stack by reflection on its item, so anything can fail. */
        private static void addAugment(List<CoreCatalogAddon> collector, Set<String> seenIds, ItemStack stack, ResourceLocation id) {
            try {
                CoreCatalogAddon aug = Augments.parseThermalAugment(stack, id);
                if (aug != null && seenIds.add(aug.getId())) collector.add(aug);
            } catch (Throwable ignored) {}
        }
    }

    /** Thermal's saved node settings. The key name is saved in boards. */
    public static final class Properties {

        public static final CoreModelProps.Key<Double> THERMAL_BASE_ENERGY_RF = CoreModelProps.register(CoreModelProps.Key.ofDouble("thermal_base_energy_rf", 0.0));

        private Properties() {}

        /** Loading the class registers the key. */
        public static void init() {}
    }

    /** Thermal recipe details: dynamos make RF, machines use it. */
    public static class Recipes {

        public static boolean adaptRecipeDetails(Object emiRecipeObj, Object backing, CoreModelRecipe.Details details) {
            ResourceLocation catId = CoreUtil.ModCompat.isEmiLoaded() ? Compat.EmiCategory.of(emiRecipeObj) : null;
            if (catId != null) {
                String ns = catId.getNamespace();
                if (!ns.equals("thermal") && !ns.equals("thermal_expansion") && !ns.equals("cofh_core") && !ns.equals("systeams")) return false;
            } else if (backing != null) {
                String clsName = backing.getClass().getName().toLowerCase();
                if (!clsName.contains("thermal") && !clsName.contains("cofh") && !clsName.contains("systeams")) return false;
            }

            long energyRF = extractEnergyRF(backing);
            if (energyRF <= 0) return false;

            boolean isDynamo = Augments.isDynamoRecipe(backing) || (catId != null && Augments.isDynamoItem(catId));
            double basePowerRF = isDynamo ? Augments.getThermalDynamoBasePowerRF() : Augments.getThermalMachineBasePowerRF();
            details.isGenerator = isDynamo;
            details.energyType = CoreModelTypes.Energy.ELECTRIC_FE;
            details.eut = basePowerRF;
            details.durationTicks = Math.max(1.0, (double) energyRF / basePowerRF);
            details.tier = CoreModelTypes.Voltage.LV;
            return true;
        }
    }

    /** A Thermal augment or upgrade kit. Kits scale the machine; augments change power and fuel. */
    public static class AugmentAddon extends CoreCatalogAddon {

        public enum AugmentTarget { ALL, DYNAMO, MACHINE }

        private boolean isUpgradeKit = false;
        private AugmentTarget target = AugmentTarget.ALL;

        public AugmentAddon(String id, String name, String description, ResourceLocation itemIcon, int parallel, double durationMultiplier, double eutMultiplier, boolean isUpgradeKit, AugmentTarget target) {
            this(id, name, description, itemIcon);
            this.isUpgradeKit = isUpgradeKit;
            setUpgradeTierKit(isUpgradeKit);
            this.target = target != null ? target : AugmentTarget.ALL;
            setParallelMultiplier(parallel);
            setDurationMultiplier(durationMultiplier);
            setEutMultiplier(eutMultiplier);
            setPowerConstant(true); // Thermal keeps its scaled base power instead of GregTech overclocking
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

    /** Reads augments, recognises dynamos and machines, and installs augments with Thermal's slot rules. */
    public static class Augments {

        private static final Class<?> DYNAMO_BLOCK_ENTITY_CLS = optionalClass("cofh.thermal.expansion.block.entity.dynamo.DynamoBlockEntity");
        private static final Class<?> MACHINE_BLOCK_ENTITY_CLS = optionalClass("cofh.thermal.expansion.block.entity.machine.MachineBlockEntity");
        private static final Class<?> THERMAL_CORE_CONFIG_CLS = optionalClass("cofh.thermal.core.config.ThermalCoreConfig");

        private static final int MAX_AUGMENTS = 3;

        private static final String[] AUGMENT_KEYS = {"Scale", "BaseMod", "DynScale", "DynamoScale", "Parallel", "Factor", "Tier", "Level",
                "DynamoPower", "DynPower", "PowerMod", "EnergyMod", "ProcessPower", "MachinePower", "SteamMod", "DynamoEnergy", "DynEnergy",
                "SpeedMod", "FuelMod", "EfficiencyMod", "ProcessEnergy", "MachineEnergy", "ProcessSpeed", "Type", "AugmentData"};

        private static final Set<String> DYNAMO_AUGMENT_TYPES = Set.of("dynamo", "fuel");
        private static final Set<String> MACHINE_AUGMENT_TYPES = Set.of("machine", "process");
        private static final Set<String> DYNAMO_AUGMENT_PATHS = Set.of("dynamo", "reaction_chamber", "injector", "flux_linkage");
        private static final Set<String> MACHINE_AUGMENT_PATHS = Set.of("machine", "sieve", "reclamation", "catalyst", "filter");

        private static final Set<ResourceLocation> KNOWN_DYNAMO_CATEGORIES = Set.of(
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
                ResourceLocation.tryParse("systeams:steam_dynamo"));

        private static Class<?> optionalClass(String name) {
            try {
                return Class.forName(name, false, Augments.class.getClassLoader());
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return null;
            }
        }

        private static CoreCatalogAddon parseThermalAugment(ItemStack stack, ResourceLocation id) {
            if (stack == null || stack.isEmpty()) return null;
            CompoundTag augTag = extractAugmentTag(stack);
            if (augTag == null) return null;
            CoreCatalogAddon addon = parseThermalAugmentTag(augTag, stack.getHoverName().getString(), id);
            if (addon != null) {
                addon.setItemStackSample(stack);
                addon.setDiscoverySource((stack.hasTag() ? "Active Recipe Output NBT (AugmentData)" : "Thermal IAugmentItem Reflection") + " [" + id + "]");
            }
            return addon;
        }

        /** The augment data from the stack's NBT, else from an augment-looking method or field on its item. */
        private static CompoundTag extractAugmentTag(ItemStack stack) {
            if (stack.hasTag()) {
                CompoundTag tag = stack.getTag();
                if (tag.contains("AugmentData")) return tag.getCompound("AugmentData");
                if (hasAnyAugmentKey(tag)) return tag;
            }

            Item item = stack.getItem();
            for (Method m : item.getClass().getMethods()) {
                String mn = m.getName().toLowerCase(Locale.ROOT);
                if (!mn.contains("augment") && !mn.contains("data")) continue;
                try {
                    Object res = null;
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0].isAssignableFrom(ItemStack.class)) {
                        res = m.invoke(item, stack);
                    } else if (m.getParameterCount() == 0) {
                        res = m.invoke(item);
                    }
                    if (res instanceof CompoundTag ct && hasAnyAugmentKey(ct)) return ct;
                } catch (ReflectiveOperationException ignored) {}
            }

            for (Class<?> cl = item.getClass(); cl != null && cl != Object.class; cl = cl.getSuperclass()) {
                for (Field f : cl.getDeclaredFields()) {
                    try {
                        f.setAccessible(true);
                        if (f.get(item) instanceof CompoundTag ct) {
                            if (ct.contains("AugmentData")) return ct.getCompound("AugmentData");
                            if (hasAnyAugmentKey(ct)) return ct;
                        }
                    } catch (ReflectiveOperationException ignored) {}
                }
            }
            return null;
        }

        private static boolean hasAnyAugmentKey(CompoundTag tag) {
            if (tag == null || tag.isEmpty()) return false;
            for (String key : AUGMENT_KEYS) {
                if (tag.contains(key)) return true;
            }
            return false;
        }

        private static CoreCatalogAddon parseThermalAugmentTag(CompoundTag augTag, String name, ResourceLocation id) {
            if (augTag.contains("AugmentData")) augTag = augTag.getCompound("AugmentData");

            int parallel = extractTagInt(augTag, "Scale", "BaseMod", "Factor", "Tier", "Level", "DynScale", "DynamoScale", "MachineScale", "Parallel");
            double eutMult = calculateEutMultiplier(augTag);
            double durMult = calculateDurationMultiplier(augTag);
            if (parallel <= 1 && eutMult == 1.0 && durMult == 1.0) return null;

            boolean isKit = parallel > 1;
            String addonId = id.toString() + (isKit ? "_scale_" + parallel : "");
            AugmentAddon addon = new AugmentAddon(addonId, name == null || name.isEmpty() ? id.getPath() : name,
                    formatAugmentDescription(isKit, parallel, eutMult, durMult), id, parallel, durMult, eutMult, isKit,
                    resolveAugmentTarget(augTag, id, isKit));
            addon.setDiscoverySource("AugmentData NBT Tag [" + id + "]");
            return addon;
        }

        private static double calculateEutMultiplier(CompoundTag augTag) {
            if (augTag.contains("DynamoPower") || augTag.contains("DynPower")) {
                return 1.0 + tagNumber(augTag, 0.0, "DynamoPower", "DynPower");
            } else if (augTag.contains("MachinePower") || augTag.contains("ProcessPower")) {
                return 1.0 + tagNumber(augTag, 0.0, "MachinePower", "ProcessPower");
            } else if (augTag.contains("PowerMod") || augTag.contains("EnergyMod")) {
                return tagNumber(augTag, 1.0, "PowerMod", "EnergyMod");
            }
            return 1.0;
        }

        private static double calculateDurationMultiplier(CompoundTag augTag) {
            if (augTag.contains("DynamoEnergy") || augTag.contains("DynEnergy")) {
                return tagNumber(augTag, 1.0, "DynamoEnergy", "DynEnergy");
            } else if (augTag.contains("MachineSpeed") || augTag.contains("ProcessSpeed")) {
                double spd = tagNumber(augTag, 0.0, "MachineSpeed", "ProcessSpeed");
                return spd > 0 ? 1.0 / (1.0 + spd) : 1.0;
            } else if (augTag.contains("SpeedMod")) {
                double spdMod = tagNumber(augTag, 1.0, "SpeedMod");
                return spdMod > 0 ? 1.0 / spdMod : 1.0;
            } else if (augTag.contains("FuelMod")) {
                return tagNumber(augTag, 1.0, "FuelMod");
            } else if (augTag.contains("EfficiencyMod") || augTag.contains("ProcessEnergy") || augTag.contains("MachineEnergy")) {
                return tagNumber(augTag, 1.0, "EfficiencyMod", "ProcessEnergy", "MachineEnergy");
            }
            return 1.0;
        }

        private static AugmentAddon.AugmentTarget resolveAugmentTarget(CompoundTag augTag, ResourceLocation id, boolean isKit) {
            if (isKit) return AugmentAddon.AugmentTarget.ALL;

            String typeStr = augTag.getString("Type").toLowerCase(Locale.ROOT);
            String path = id != null ? id.getPath().toLowerCase(Locale.ROOT) : "";
            boolean hasDynamoKeys = augTag.contains("DynamoPower") || augTag.contains("DynPower") || augTag.contains("DynamoEnergy") || augTag.contains("DynEnergy") || augTag.contains("FuelMod");
            boolean hasMachineKeys = augTag.contains("MachinePower") || augTag.contains("ProcessPower") || augTag.contains("MachineSpeed") || augTag.contains("ProcessSpeed") || augTag.contains("MachineEnergy");

            if (hasDynamoKeys || DYNAMO_AUGMENT_TYPES.contains(typeStr) || path.startsWith("dynamo") || DYNAMO_AUGMENT_PATHS.contains(path)) {
                return AugmentAddon.AugmentTarget.DYNAMO;
            }
            if (hasMachineKeys || MACHINE_AUGMENT_TYPES.contains(typeStr) || path.startsWith("machine") || MACHINE_AUGMENT_PATHS.contains(path)) {
                return AugmentAddon.AugmentTarget.MACHINE;
            }
            return AugmentAddon.AugmentTarget.ALL;
        }

        private static String formatAugmentDescription(boolean isKit, int parallel, double eutMult, double durMult) {
            if (isKit) return String.format(Locale.ROOT, "⚡ %dx Scale", parallel);
            if (eutMult != 1.0 && durMult != 1.0) {
                return String.format(Locale.ROOT, "⚡%+d%% · ⏱%+d%%", (int) Math.round((eutMult - 1.0) * 100), (int) Math.round((durMult - 1.0) * 100));
            }
            if (durMult != 1.0) return String.format(Locale.ROOT, "⏱ Fuel: %+d%%", (int) Math.round((durMult - 1.0) * 100));
            if (eutMult != 1.0) return String.format(Locale.ROOT, "⚡ Output: %+d%%", (int) Math.round((eutMult - 1.0) * 100));
            return "";
        }

        private static boolean isDynamoNode(CoreModelNode node) {
            if (node == null) return false;
            if (node.isGenerator() || node.getBaseEUt() < 0) return true;
            if (node.getRecipeCategoryId() != null && KNOWN_DYNAMO_CATEGORIES.contains(node.getRecipeCategoryId())) return true;
            ResourceLocation icon = node.getMachineIcon();
            return icon != null && (KNOWN_DYNAMO_CATEGORIES.contains(icon) || isDynamoItem(icon));
        }

        /** The first of these numeric tags, or the default. */
        private static double tagNumber(CompoundTag tag, double def, String... keys) {
            for (String k : keys) {
                if (tag.contains(k) && tag.get(k) instanceof NumericTag num) return num.getAsDouble();
            }
            return def;
        }

        /** The first of these numeric tags that rounds above 0, or 1. */
        private static int extractTagInt(CompoundTag tag, String... keys) {
            for (String k : keys) {
                if (tag.contains(k) && tag.get(k) instanceof NumericTag num) {
                    int val = (int) Math.round(num.getAsDouble());
                    if (val > 0) return val;
                }
            }
            return 1;
        }

        public static boolean isThermalMachine(CoreModelNode node) {
            if (node == null) return false;
            ResourceLocation icon = node.getMachineIcon();
            if (icon != null && (isThermalNamespace(icon.getNamespace())
                    || hasItemTag(icon, "thermal:dynamos", "systeams:dynamos", "thermal:machines", "systeams:machines", "systeams:boilers"))) {
                return true;
            }
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null && isThermalNamespace(catId.getNamespace())) return true;
            return node.getAddons().stream().anyMatch(a -> a instanceof AugmentAddon || a.getCategory() == CoreCatalogAddon.Category.THERMAL_AUGMENT || "thermal".equals(a.getModId()));
        }

        private static boolean isThermalNamespace(String ns) {
            return switch (ns.toLowerCase(Locale.ROOT)) {
                case "thermal", "thermal_expansion", "thermal_foundation", "thermal_innovation", "thermal_extra", "cofh_core", "systeams" -> true;
                default -> false;
            };
        }

        public static boolean isDynamoItem(ResourceLocation id) {
            return hasItemTag(id, "thermal:dynamos", "systeams:dynamos", "forge:dynamos") || itemClassNameContains(id, "Dynamo");
        }

        public static boolean isBoilerItem(ResourceLocation id) {
            return hasItemTag(id, "systeams:boilers", "thermal:boilers", "forge:boilers") || itemClassNameContains(id, "Boiler");
        }

        /** Whether the item's class, a superclass, or one of their interfaces has the text in its simple name. */
        private static boolean itemClassNameContains(ResourceLocation id, String searchName) {
            if (id == null) return false;
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null) return false;
            for (Class<?> cur = item.getClass(); cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                if (cur.getSimpleName().contains(searchName)) return true;
                for (Class<?> iface : cur.getInterfaces()) {
                    if (iface.getSimpleName().contains(searchName)) return true;
                }
            }
            return false;
        }

        private static boolean hasItemTag(ResourceLocation id, String... tagIds) {
            if (id == null) return false;
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null) return false;
            var holder = ForgeRegistries.ITEMS.getHolder(item);
            if (holder.isEmpty()) return false;
            for (String t : tagIds) {
                if (holder.get().containsTag(TagKey.create(Registries.ITEM, ResourceLocation.tryParse(t)))) return true;
            }
            return false;
        }

        /** A fuel recipe: Thermal's or Systeams' fuel class, or a class or interface named like a fuel or dynamo recipe. */
        public static boolean isDynamoRecipe(Object backing) {
            if (backing == null) return false;
            for (Class<?> cl = backing.getClass(); cl != null && cl != Object.class; cl = cl.getSuperclass()) {
                String name = cl.getName();
                String simpleName = cl.getSimpleName();
                if (name.equals("cofh.thermal.lib.util.recipes.ThermalFuel") || name.equals("chiefarug.mods.systeams.recipe.SteamFuel")
                        || simpleName.endsWith("Fuel") || simpleName.endsWith("FuelRecipe")) {
                    return true;
                }
                for (Class<?> iface : cl.getInterfaces()) {
                    String iname = iface.getSimpleName();
                    if (iname.endsWith("Fuel") || iname.endsWith("FuelRecipe") || iname.contains("Dynamo")) return true;
                }
            }
            return false;
        }

        public static double getThermalDynamoBasePowerRF() {
            double power = readStaticDoubleField(DYNAMO_BLOCK_ENTITY_CLS, name ->
                    name.equalsIgnoreCase("BASE_POWER") || name.equalsIgnoreCase("DEFAULT_POWER"));
            if (power > 0) return power;
            power = readStaticDoubleField(THERMAL_CORE_CONFIG_CLS, name -> {
                String lower = name.toLowerCase(Locale.ROOT);
                return lower.contains("dynamopower") || lower.contains("defaultpower");
            });
            return power > 0 ? power : 200.0;
        }

        private static double getThermalMachineBasePowerRF() {
            double power = readStaticDoubleField(MACHINE_BLOCK_ENTITY_CLS, name ->
                    name.equalsIgnoreCase("BASE_POWER") || name.equalsIgnoreCase("DEFAULT_POWER"));
            return power > 0 ? power : 20.0;
        }

        private static double readStaticDoubleField(Class<?> cls, Predicate<String> nameFilter) {
            if (cls == null) return 0.0;
            for (Field f : cls.getDeclaredFields()) {
                if (!nameFilter.test(f.getName())) continue;
                try {
                    f.setAccessible(true);
                    if (f.get(null) instanceof Number num && num.doubleValue() > 0) return num.doubleValue();
                } catch (ReflectiveOperationException ignored) {}
            }
            return 0.0;
        }

        private static boolean isThermalUpgradeKit(CoreCatalogAddon addon) {
            if (addon == null) return false;
            if ((addon instanceof AugmentAddon ta && ta.isUpgradeKit()) || addon.isUpgradeTierKit()) return true;
            return addon.getCategory() == CoreCatalogAddon.Category.THERMAL_AUGMENT && addon.getParallelMultiplier() > 1;
        }

        private static long augmentCount(CoreModelNode node) {
            return node.getAddons().stream().filter(a -> !isThermalUpgradeKit(a)).count();
        }

        private static int countOf(CoreModelNode node, CoreCatalogAddon addon) {
            return (int) node.getAddons().stream().filter(a -> a.getId().equals(addon.getId())).count();
        }

        /** One upgrade kit of each kind, and up to three augments. */
        public static boolean canInstallThermalAddon(CoreModelNode node, CoreCatalogAddon addon, BiPredicate<CoreModelNode, CoreCatalogAddon> compatibilityChecker) {
            if (node == null || addon == null || !compatibilityChecker.test(node, addon)) return false;
            if (isThermalUpgradeKit(addon)) return countOf(node, addon) == 0;
            return augmentCount(node) < MAX_AUGMENTS;
        }

        /** A new upgrade kit replaces the old one. */
        public static void onThermalAddonInstalled(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null) return;
            if (isThermalUpgradeKit(addon)) node.getAddons().removeIf(Augments::isThermalUpgradeKit);
            node.getAddons().add(addon);
        }

        /** Shift-click fills the free augment slots. */
        public static void handleInstallThermalAddon(CoreModelNode node, CoreCatalogAddon addon, boolean shiftClick) {
            if (node == null || addon == null) return;
            if (isThermalUpgradeKit(addon)) {
                onThermalAddonInstalled(node, addon.copy());
                return;
            }
            long free = MAX_AUGMENTS - augmentCount(node);
            for (long k = 0; k < (shiftClick ? free : Math.min(1, free)); k++) {
                onThermalAddonInstalled(node, addon.copy());
            }
        }

        public static void handleUninstallThermalAddon(CoreModelNode node, CoreCatalogAddon addon, BiConsumer<CoreModelNode, CoreCatalogAddon> onRemovedCallback) {
            if (node == null || addon == null) return;
            if (isThermalUpgradeKit(addon)) {
                node.getAddons().removeIf(a -> a.getId().equals(addon.getId()) || isThermalUpgradeKit(a));
                onRemovedCallback.accept(node, addon);
            } else {
                node.removeSingleAddon(addon.getId());
            }
        }

        private static Component line(String prefix, String key, Object... args) {
            return Component.literal(prefix).append(Component.translatable("gui.gtcalcboard.addon.thermal." + key, args));
        }

        public static void buildThermalAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isActiveAddon, List<Component> tooltip) {
            if (addon == null || tooltip == null) return;
            if (isThermalUpgradeKit(addon)) {
                tooltip.add(line("§6", "upgrade_desc", addon.getParallelMultiplier()));
                boolean installed = isActiveAddon || (node != null && countOf(node, addon) > 0);
                tooltip.add(installed ? line("§c", "remove_kit") : line("§a", "install_kit"));
                return;
            }

            boolean isGenerator = node != null && (node.isGenerator() || isDynamoNode(node));
            double eutMult = addon.getEutMultiplier();
            double durMult = addon.getDurationMultiplier();
            int parallel = addon.getParallelMultiplier();

            if (parallel > 1) {
                tooltip.add(line("§d⚡ ", "scale_factor", parallel));
            }
            if (eutMult != 1.0) {
                tooltip.add(line("§b⚡ ", isGenerator ? "power_output" : "machine_power",
                        String.format(Locale.ROOT, "%+d%%", (int) Math.round((eutMult - 1.0) * 100)), String.format(Locale.ROOT, "%.2fx", eutMult)));
            }
            if (durMult != 1.0) {
                tooltip.add(line("§e⏱ ", isGenerator ? "fuel_energy" : "process_duration",
                        String.format(Locale.ROOT, "%.2fx", durMult), String.format(Locale.ROOT, "%+d%%", (int) Math.round((durMult - 1.0) * 100))));
            }

            long totalRegAugs = node != null ? augmentCount(node) : 0;
            int targetCount = node != null ? countOf(node, addon) : 0;

            if (targetCount > 1 && (eutMult != 1.0 || durMult != 1.0 || parallel > 1)) {
                StringBuilder sb = new StringBuilder();
                if (parallel > 1) sb.append(String.format(Locale.ROOT, "⚡%dx ", (int) Math.pow(parallel, targetCount)));
                if (eutMult != 1.0) sb.append(String.format(Locale.ROOT, "⚡%.2fx ", Math.pow(eutMult, targetCount)));
                if (durMult != 1.0) sb.append(String.format(Locale.ROOT, "⏱%.2fx ", Math.pow(durMult, targetCount)));
                tooltip.add(line("§a  ↳ ", "combined_effect", targetCount, sb.toString().trim()));
            }

            tooltip.add(line("§7", "slots", totalRegAugs));
            if (targetCount > 0) {
                tooltip.add(line("§a", "installed", targetCount));
                if (!isActiveAddon) {
                    if (totalRegAugs < MAX_AUGMENTS) tooltip.add(line("§a", "add_copy"));
                    tooltip.add(line("§c", "remove_copy"));
                }
            } else {
                tooltip.add(totalRegAugs < MAX_AUGMENTS ? line("§a", "install") : line("§e", "slots_full"));
            }
        }
    }
}
