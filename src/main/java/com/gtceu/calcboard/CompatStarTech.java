package com.gtceu.calcboard;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtceu.calcboard.CompatGregtechTurbines.Plasma;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

/** Star Technology (a GregTech fork): Hellforge heat, threading helixes, plasma turbine boosters, bacteria stats. */
public class CompatStarTech extends CompatGregtech {

    /** Id sets for the nested classes; a holder so using one doesn't load the whole GregTech adapter. */
    private static final class Ids {
        static Set<ResourceLocation> of(String... ids) {
            return Stream.of(ids).map(ResourceLocation::tryParse).collect(Collectors.toUnmodifiableSet());
        }
    }

    @Override
    public <T> Optional<T> getExtension(Class<T> extensionClass) {
        if (CoreMods.Boosters.class.equals(extensionClass)) return Optional.empty();
        if (CoreMods.PortProjection.class.equals(extensionClass)) return Optional.of(extensionClass.cast(Ports.INSTANCE));
        return super.getExtension(extensionClass);
    }

    @Override
    public List<CoreModelPorts.Projected> projectInputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
        return Ports.INSTANCE.projectInputPorts(node, baseSpec);
    }

    @Override
    public List<CoreModelPorts.Projected> projectOutputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
        return Ports.INSTANCE.projectOutputPorts(node, baseSpec);
    }

    @Override
    public String getModId() {
        return "start_core";
    }

    @Override
    public int getPriority() {
        return 105;
    }

    @Override
    public boolean isLoaded() {
        try {
            ModList mods = ModList.get();
            if (mods != null) return Stream.of("start_core", "gtceu_start", "start", "star_technology").anyMatch(mods::isLoaded);
        } catch (Throwable ignored) {}
        return true;
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        return Reflection.isStarTRecipeType(categoryId);
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null || node.getEnergyTypeOverride() == CoreModelTypes.Energy.KINETIC_SU) return false;
        return Reflection.isBacterialHarvester(node)
                || handlesCategory(node.getRecipeCategoryId())
                || Reflection.isStarTMachine(node.getMachineIcon())
                || Turbines.isStarTTurbine(node)
                || HellForge.isHellForge(node)
                || Threading.hasThreading(node);
    }

    @Override
    public void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
        Crawler.discoverAddons(collector, recipeOutputStacks);
    }

    @Override
    public boolean isAddonCompatible(CoreModelNode node, CoreCatalogAddon addon) {
        if (node == null || addon == null) return false;
        if (addon.getCategory().equals(CoreCatalogAddon.Category.CUSTOM)) return true;
        if (HellForge.isHellForge(node) && addon.getCategory().equals(CoreCatalogAddon.Category.COIL)) return false;
        if (Turbines.isStarTTrait(addon)) return Turbines.isCompatibleStarTTrait(node, addon);
        return super.isAddonCompatible(node, addon);
    }

    @Override
    public List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
        List<CoreCatalogAddon.Category> list = new ArrayList<>(super.getApplicableAddonCategories(node));
        if (HellForge.isHellForge(node)) list.remove(CoreCatalogAddon.Category.COIL);
        if (Ports.isBacterialHarvester(node) && !list.contains(CoreCatalogAddon.Category.BACTERIA_STATS)) {
            list.add(0, CoreCatalogAddon.Category.BACTERIA_STATS);
        }
        if (node.isTurbine() && node.isMultiblock() && Turbines.isStarTTurbine(node) && !list.contains(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT)) {
            list.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
        }
        if (node.hasThreading() && !list.contains(CoreCatalogAddon.Category.THREADING)) list.add(CoreCatalogAddon.Category.THREADING);
        return list;
    }

    private static CoreModelTypes.ThreadingHelix helixOf(CoreCatalogAddon addon) {
        return addon != null && addon.getCategory().equals(CoreCatalogAddon.Category.THREADING) ? CoreModelTypes.ThreadingHelix.fromId(addon.getId()) : null;
    }

    /** How many of this helix the add-on stands for: its sample stack size, else the node's threading setup. */
    private static int helixCount(CoreModelNode node, CoreCatalogAddon addon, CoreModelTypes.ThreadingHelix helix) {
        ItemStack sample = addon.getItemStackSample();
        if (sample != null && sample.getCount() > 0) return sample.getCount();
        return node != null ? Threading.getThreadingConfig(node).getHelixCount(helix) : 1;
    }

    @Override
    public void onAddonRemoved(CoreModelNode node, CoreCatalogAddon addon) {
        super.onAddonRemoved(node, addon);
        CoreModelTypes.ThreadingHelix helix = helixOf(addon);
        if (node != null && helix != null) Threading.getThreadingConfig(node).setHelixCount(helix, 0);
    }

    @Override
    public String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
        CoreModelTypes.ThreadingHelix helix = helixOf(addon);
        if (helix == null) return super.formatAddonBadge(node, addon);
        int count = helixCount(node, addon, helix);
        return count > 1 ? count + "x " + helix.getTier().name() : helix.getTier().name();
    }

    @Override
    public void buildAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isInstalled, List<Component> tooltip) {
        CoreModelTypes.ThreadingHelix helix = helixOf(addon);
        if (helix == null) {
            super.buildAddonTooltip(node, addon, isInstalled, tooltip);
            return;
        }
        tooltip.clear();
        tooltip.add(Component.literal("§f" + helixCount(node, addon, helix) + "x ").append(helix.getDisplayName()));
        if (addon.getDescription() != null && !addon.getDescription().isEmpty()) tooltip.add(Component.literal("§7" + addon.getDescription()));
    }

    @Override
    public String formatAddonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
        if (addon != null && addon.getCategory().equals(CoreCatalogAddon.Category.THREADING)) return addon.getDescription();
        return super.formatAddonSubtitle(node, addon);
    }

    private static final String[] HELIX_STAT_KEYS = {"gen", "spd", "eff", "par", "thrd"};

    /** Rebuilds the node's THREADING add-ons (one per helix type) from its threading setup. */
    public static void syncThreadingAddons(CoreModelNode node) {
        if (node == null) return;
        ThreadingConfig cfg = Threading.getThreadingConfig(node);
        node.getAddons().removeIf(a -> a.getCategory().equals(CoreCatalogAddon.Category.THREADING));
        for (Map.Entry<CoreModelTypes.ThreadingHelix, Integer> entry : cfg.getHelixCounts().entrySet()) {
            CoreModelTypes.ThreadingHelix helix = entry.getKey();
            int count = entry.getValue();
            if (helix == null || count <= 0) continue;

            int[] stats = {helix.getGeneral(), helix.getSpeed(), helix.getEfficiency(), helix.getParallels(), helix.getThreading()};
            StringBuilder desc = new StringBuilder();
            for (int i = 0; i < stats.length; i++) {
                if (stats[i] > 0) {
                    desc.append("+").append(stats[i] * count).append(" ")
                            .append(Component.translatable("gui.gtcalcboard.threading.stat." + HELIX_STAT_KEYS[i]).getString()).append(" ");
                }
            }
            String id = helix.getId() != null ? helix.getId().toString() : "start_core:" + helix.name().toLowerCase(Locale.ROOT);
            CoreCatalogAddon addon = new CoreCatalogAddon(id, count + "x " + helix.getEnglishName(), CoreCatalogAddon.Category.THREADING, desc.toString().trim(), helix.getId());
            addon.setParallelMultiplier(1);
            try {
                Item item = helix.getId() != null ? ForgeRegistries.ITEMS.getValue(helix.getId()) : null;
                if (item != null) addon.setItemStackSample(new ItemStack(item, count));
            } catch (Throwable ignored) {} // the item registry isn't there in unit tests
            addon.setDiscoverySource("Star Technology Threading Helix [" + helix.getTier().name() + "]");
            node.getAddons().add(addon);
        }
    }

    // ---- plasma turbine boosters (Supreme and Nyinsane turbines) ----

    @Override
    public boolean supportsBoosterControl(CoreModelNode node) {
        return Turbines.supportsBoost(node);
    }

    @Override
    public Component getBoosterDisplayComponent(CoreModelNode node) {
        if (!Turbines.supportsBoost(node)) return null;
        boolean npt = Plasma.getModel(node) == Plasma.NPT;
        return switch (Turbines.boostLevel(node)) {
            case 2 -> Component.translatable("gui.gtcalcboard.config.turbine_boost_full", npt ? "Og" : "He3", npt ? "3.0x" : "2.0x");
            case 1 -> Component.translatable("gui.gtcalcboard.config.turbine_boost_passive", npt ? "+50%" : "+25%");
            default -> Component.translatable("gui.gtcalcboard.config.turbine_boost_none", npt ? "0.8x" : "0.9x");
        };
    }

    @Override
    public void cycleBooster(CoreModelNode node, int direction) {
        Turbines.cycleTurbineBoost(node, direction);
    }

    @Override
    public void syncBoosterInputs(CoreModelNode node) {
        Turbines.syncBoosterInputs(node);
    }

    @Override
    public int getBoosterBackgroundColor(CoreModelNode node, boolean isHovered) {
        if (!Turbines.supportsBoost(node)) return super.getBoosterBackgroundColor(node, isHovered);
        return switch (Turbines.boostLevel(node)) {
            case 2 -> isHovered ? 0xFF284456 : 0xFF1C3240;
            case 1 -> isHovered ? 0xFF60501D : 0xFF4A3E16;
            default -> isHovered ? 0xFF3D2424 : 0xFF2A1818;
        };
    }

    @Override
    public int getBoosterBorderColor(CoreModelNode node, boolean isHovered) {
        if (!Turbines.supportsBoost(node)) return super.getBoosterBorderColor(node, isHovered);
        return switch (Turbines.boostLevel(node)) {
            case 2 -> 0xFF38BDF8;
            case 1 -> 0xFFFFD700;
            default -> isHovered ? 0xFFFF7777 : 0xFFAA4444;
        };
    }

    @Override
    public int getBoosterTextColor(CoreModelNode node, boolean isHovered) {
        if (!Turbines.supportsBoost(node)) return super.getBoosterTextColor(node, isHovered);
        return switch (Turbines.boostLevel(node)) {
            case 2 -> 0xFF38BDF8;
            case 1 -> 0xFFFFD700;
            default -> isHovered ? 0xFFFF7777 : 0xFFAA6666;
        };
    }

    @Override
    public void buildBoosterTooltip(CoreModelNode node, List<Component> tt) {
        if (!Turbines.supportsBoost(node) || tt == null) return;
        boolean npt = Plasma.getModel(node) == Plasma.NPT;
        String activeFluid = npt ? "BEC-Og" : "SS-He3";
        String fullMult = npt ? "3.0x" : "2.0x";
        String ws2 = "WS₂ (" + (npt ? "2,500" : "1,000") + " B/hr)";
        switch (Turbines.boostLevel(node)) {
            case 2 -> {
                tt.add(Component.literal("§b" + Component.translatable("gui.gtcalcboard.tooltip.turbine_boost_full_desc", activeFluid, fullMult).getString()));
                tt.add(Component.literal("§7• " + (npt ? "BEC-Og (800 B/hr)" : "SS-He3 (2,500 B/hr)") + " + " + ws2));
            }
            case 1 -> {
                tt.add(Component.literal("§e" + Component.translatable("gui.gtcalcboard.tooltip.turbine_boost_passive_desc", npt ? "+50%" : "+25%").getString()));
                tt.add(Component.literal("§7• " + ws2));
                tt.add(Component.literal("§a★ " + Component.translatable("gui.gtcalcboard.tooltip.turbine_boost_hint_full", activeFluid, fullMult).getString()));
            }
            default -> {
                tt.add(Component.literal("§c" + Component.translatable("gui.gtcalcboard.tooltip.turbine_boost_none_desc", npt ? "0.8x" : "0.9x").getString()));
                tt.add(Component.literal("§7• " + Component.translatable("gui.gtcalcboard.tooltip.turbine_boost_none_warn").getString()));
            }
        }
    }

    @Override
    public void onMachineIconChanged(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {
        super.onMachineIconChanged(node, oldIcon, newIcon);
        HellForge.ensureDefaultHeat(node);
        boolean wasPlasmaTurbine = Turbines.isPlasmaTurbineIcon(oldIcon);
        boolean isPlasmaTurbine = Turbines.supportsBoost(node);
        if (wasPlasmaTurbine && !isPlasmaTurbine) Turbines.removeBoosterInputs(node);
        else if (isPlasmaTurbine) Turbines.syncBoosterInputs(node);
    }

    @Override
    public boolean isThreadingAvailable(CoreModelNode node) {
        return Threading.isThreadingAvailable(node);
    }

    @Override
    public boolean hasThreading(CoreModelNode node) {
        return Threading.hasThreading(node);
    }

    @Override
    public void setThreadingActive(CoreModelNode node, boolean active) {
        Threading.setThreadingActive(node, active);
    }

    private static boolean isBoosterInput(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput) {
        return isInput && stack != null && stack.isFluid() && stack.getId() != null && Turbines.supportsBoost(node) && Turbines.isBoosterFluid(stack);
    }

    @Override
    public double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        if (isBoosterInput(node, stack, isInput)) {
            return node.isOperational() ? Turbines.getBoosterRatePerSec(node, stack.getId()) * node.getMachineCount() : 0.0;
        }
        return super.computeEffectiveIngredientRate(node, stack, isInput, defaultRate);
    }

    @Override
    public double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        if (isBoosterInput(node, stack, isInput)) return node.isOperational() ? Turbines.getBoosterRatePerSec(node, stack.getId()) : 0.0;
        return super.computeSingleMachineIngredientRate(node, stack, isInput, defaultRate);
    }

    @Override
    public boolean canUseCoils(CoreModelNode node) {
        return !HellForge.isHellForge(node) && super.canUseCoils(node);
    }

    @Override
    public boolean isCoilMultiblock(ResourceLocation machineId) {
        return !HellForge.isHellForgeMachine(machineId) && super.isCoilMultiblock(machineId);
    }

    /** Finds Star Technology add-on items (parallel hatches, reflectors, maintenance hatches) and adds the built-in traits. */
    public static class Crawler {

        private static final Set<ResourceLocation> STAR_T_MAINTENANCE_IDS = Ids.of(
                "start_core:sterile_cleaning_maintenance_hatch", "start_core:auto_maintenance_hatch", "start_core:cleaning_maintenance_hatch");

        public static void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
            Set<String> seenIds = new HashSet<>();
            for (CoreCatalogAddon a : collector) {
                if (a != null && a.getId() != null) seenIds.add(a.getId());
            }
            addBuiltinStarTTraits(collector, seenIds);

            Set<Item> activeRecipeItems = new HashSet<>();
            if (recipeOutputStacks != null) {
                for (ItemStack s : recipeOutputStacks) {
                    if (s != null && !s.isEmpty()) activeRecipeItems.add(s.getItem());
                }
            }
            try {
                for (Item item : ForgeRegistries.ITEMS) {
                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                    if (id == null || (!id.getNamespace().equals("start_core") && !id.getNamespace().equals("gtceu_start"))) continue;
                    if (!isAddonCandidate(id) || CoreCatalogCrawler.isItemDisabledOrHidden(item, activeRecipeItems)) continue;
                    ItemStack stack = new ItemStack(item);
                    CoreCatalogAddon parallel = CompatGregtechHardware.Parallel.parseParallelHatch(stack, id);
                    if (parallel != null && seenIds.add(parallel.getId())) {
                        collector.add(parallel);
                        continue;
                    }
                    CoreCatalogAddon reflector = CompatGregtechHardware.Reflectors.parseReflectorItem(stack, id);
                    if (reflector != null && seenIds.add(reflector.getId())) {
                        collector.add(reflector);
                        continue;
                    }
                    CoreCatalogAddon maint = parseStarTMaintenanceHatch(id);
                    if (maint != null && seenIds.add(maint.getId())) collector.add(maint);
                }
            } catch (Throwable ignored) {}
        }

        /** A start_core add-on whose name and description are the lang keys gui.gtcalcboard.addon.[path](.desc). */
        private static CoreCatalogAddon builtin(String path, CoreCatalogAddon.Category category, ResourceLocation icon, String source) {
            CoreCatalogAddon addon = new CoreCatalogAddon("start_core:" + path, "gui.gtcalcboard.addon." + path, category, "gui.gtcalcboard.addon." + path + ".desc", icon);
            addon.setDiscoverySource(source);
            return addon;
        }

        private static void addTrait(List<CoreCatalogAddon> list, Set<String> seenIds, String path, ResourceLocation icon, int parallel, double eut, String source) {
            CoreCatalogAddon addon = builtin(path, CoreCatalogAddon.Category.MULTIBLOCK_TRAIT, icon, source);
            addon.setParallelMultiplier(parallel);
            addon.setEutMultiplier(eut);
            add(list, seenIds, addon);
        }

        private static void add(List<CoreCatalogAddon> list, Set<String> seenIds, CoreCatalogAddon addon) {
            String id = addon.getId();
            if (seenIds != null ? seenIds.add(id) : list.stream().noneMatch(a -> a.getId().equals(id))) list.add(addon);
        }

        public static void addBuiltinStarTTraits(List<CoreCatalogAddon> list) {
            addBuiltinStarTTraits(list, null);
        }

        public static void addBuiltinStarTTraits(List<CoreCatalogAddon> list, Set<String> seenIds) {
            add(list, seenIds, builtin("sterile_cleaning_maintenance_hatch", CoreCatalogAddon.Category.MAINTENANCE,
                    ResourceLocation.tryParse("start_core:sterile_cleaning_maintenance_hatch"), "Star Technology Sterile Cleaning Maintenance Hatch Specification"));
            addTrait(list, seenIds, "distilled_water_coolant", CompatGregtechCombustion.START_MCF, 1, 1.2, "Star Technology MCF Distilled Water Cooling Boost (+20%)");
            addTrait(list, seenIds, "deionized_water_coolant", CompatGregtechCombustion.START_MCF, 1, 1.4, "Star Technology MCF Deionized Water Cooling Boost (+40%)");
            addTrait(list, seenIds, "t1_oxidizer_boost", CompatGregtechCombustion.START_T1_COMBUSTION, 2, 5.0, "Star Technology T1 Combustion Module WFNA Boost (5x EU/t, 2x fuel)");
            addTrait(list, seenIds, "t2_oxidizer_boost", CompatGregtechCombustion.START_T2_COMBUSTION, 2, 6.0, "Star Technology T2 Combustion Module RFNA Boost (6x EU/t, 2x fuel)");
            addTrait(list, seenIds, "t3_oxidizer_boost", CompatGregtechCombustion.START_T3_COMBUSTION, 2, 4.0, "Star Technology T3 Rocket Module O2F2 Boost (8A UV, 2x fuel)");
            addTrait(list, seenIds, "t4_oxidizer_boost", CompatGregtechCombustion.START_T4_COMBUSTION, 2, 6.0, "Star Technology T4 Rocket Module FCSO Boost (12A UEV, 2x fuel)");
        }

        private static CoreCatalogAddon parseStarTMaintenanceHatch(ResourceLocation id) {
            if (!STAR_T_MAINTENANCE_IDS.contains(id)) return null;
            return builtin(id.getPath(), CoreCatalogAddon.Category.MAINTENANCE, id, "Star Technology Maintenance Hatch Specification [" + id + "]");
        }

        private static boolean isAddonCandidate(ResourceLocation id) {
            return STAR_T_MAINTENANCE_IDS.contains(id) || Arrays.stream(id.getPath().toLowerCase(Locale.ROOT).split("[._/-]"))
                    .anyMatch(t -> t.equals("parallel") || t.equals("reflector") || t.equals("hatch"));
        }
    }

    /** Colony stats (1 to 5) of the Bacterial Hydrocarbon Harvester. */
    public static final class Bacteria {

        private static final int DEFAULT_STAT = 5;
        private static final CoreModelProps.Key<Integer> BACTERIA_PRODUCTION = CoreModelProps.register(CoreModelProps.Key.ofInt("start_bacteria_production", DEFAULT_STAT));
        private static final CoreModelProps.Key<Integer> BACTERIA_METABOLISM = CoreModelProps.register(CoreModelProps.Key.ofInt("start_bacteria_metabolism", DEFAULT_STAT));

        private Bacteria() {}

        private static int get(CoreModelNode node, CoreModelProps.Key<Integer> key) {
            Integer val = node == null ? null : node.getProperties().get(key);
            return val != null ? Math.max(1, Math.min(5, val)) : DEFAULT_STAT;
        }

        private static void set(CoreModelNode node, CoreModelProps.Key<Integer> key, int value) {
            if (node != null) node.getProperties().set(key, Math.max(1, Math.min(5, value)));
        }

        public static int getProduction(CoreModelNode node) {
            return get(node, BACTERIA_PRODUCTION);
        }

        public static void setProduction(CoreModelNode node, int production) {
            set(node, BACTERIA_PRODUCTION, production);
        }

        public static int getMetabolism(CoreModelNode node) {
            return get(node, BACTERIA_METABOLISM);
        }

        public static void setMetabolism(CoreModelNode node, int metabolism) {
            set(node, BACTERIA_METABOLISM, metabolism);
        }
    }

    /**
     * The Hellforge and Fornax's Infernal Rotary Engine: a heating fluid sets the crucible heat, and every 450 MK
     * above the recipe's need doubles the parallel.
     */
    public static final class HellForge {

        public enum HeatingFluid {
            FLAMEWAKE_SOLVENT(900, "🔥", 50),
            CINDERBREW_SOLVENT(1350, "🔥+", 10),
            EMBERHEART_NECTAR(1800, "🔥🔥", 75),
            COREFIRE_NECTAR(2250, "🔥🔥+", 15),
            IGNIFEROUS_ELIXIR(2700, "🔥🔥🔥", 100),
            INFERNUM_ELIXIR(3150, "🔥🔥🔥+", 20),
            BLAZING_PHLOGISTON(3600, "🔥🔥🔥🔥", 125),
            HELLFIRE_ESSENCE(4050, "🔥🔥🔥🔥+", 25);

            private final int maxTempMK;
            private final String formulaSymbol;
            private final int heatPerBucketMK;

            HeatingFluid(int maxTempMK, String formulaSymbol, int heatPerBucketMK) {
                this.maxTempMK = maxTempMK;
                this.formulaSymbol = formulaSymbol;
                this.heatPerBucketMK = heatPerBucketMK;
            }

            public int maxTempMK() {
                return maxTempMK;
            }

            public String formulaSymbol() {
                return formulaSymbol;
            }

            public int heatPerBucketMK() {
                return heatPerBucketMK;
            }

            /** The in-game fluid name (Star Technology's id first, then GregTech's), else the English name. */
            public String getDisplayName() {
                String path = name().toLowerCase(Locale.ROOT);
                String localized = fluidName(ResourceLocation.tryParse("start_core:" + path));
                if (localized == null) localized = fluidName(ResourceLocation.tryParse("gtceu:" + path));
                return localized != null ? localized : Arrays.stream(path.split("_"))
                        .map(w -> Character.toUpperCase(w.charAt(0)) + w.substring(1)).collect(Collectors.joining(" "));
            }

            public String getShortChipLabel() {
                return String.format(Locale.ROOT, "%s %,dMK", formulaSymbol, maxTempMK);
            }
        }

        private static final List<HeatingFluid> ALL_FLUIDS = List.of(HeatingFluid.values());
        private static final Set<ResourceLocation> HELLFORGE_CATEGORIES = Ids.of(
                "gtceu:hellforge", "gtceu:hellforge_heating", "start_core:hellforge", "start_core:hellforge_heating");
        private static final Set<ResourceLocation> BOOSTED_HELLFORGE_MACHINES = Ids.of(
                "start_core:fornaxs_infernal_rotary_engine", "gtceu:fornaxs_infernal_rotary_engine");
        private static final Set<ResourceLocation> HELLFORGE_MACHINES = Ids.of(
                "start_core:hellforge", "gtceu:hellforge", "start_core:fornaxs_infernal_rotary_engine", "gtceu:fornaxs_infernal_rotary_engine");

        static {
            for (ResourceLocation id : HELLFORGE_MACHINES) {
                CoreCatalogMultiblocks.registerMultiblock(id);
                CoreCatalogMultiblocks.registerBatchModeMultiblock(id);
            }
            BOOSTED_HELLFORGE_MACHINES.forEach(CoreCatalogMultiblocks::registerThroughputBoostingMultiblock);
        }

        private HellForge() {}

        public static List<HeatingFluid> getAllHeatingFluids() {
            return ALL_FLUIDS;
        }

        public static boolean isHellForgeMachine(ResourceLocation machineId) {
            return machineId != null && HELLFORGE_MACHINES.contains(machineId);
        }

        public static boolean isHellForge(CoreModelNode node) {
            if (node == null) return false;
            ResourceLocation category = node.getRecipeCategoryId();
            return (category != null && HELLFORGE_CATEGORIES.contains(category)) || isHellForgeMachine(node.getMachineIcon())
                    || node.getAvailableWorkstations().stream().anyMatch(HellForge::isHellForgeMachine);
        }

        public static int getRequiredTemperature(CoreModelNode node) {
            if (node == null) return 0;
            int propTemp = node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE);
            return propTemp > 0 ? propTemp : Math.max(0, node.getRecipeTemperature());
        }

        /** The coolest fluid that reaches the temperature, or the hottest one. */
        public static HeatingFluid getFluidForTemperature(int requiredTempMK) {
            return ALL_FLUIDS.stream().filter(f -> f.maxTempMK() >= requiredTempMK).findFirst().orElse(HeatingFluid.HELLFIRE_ESSENCE);
        }

        public static HeatingFluid getSelectedFluid(CoreModelNode node) {
            return getFluidForTemperature(getOperatingTemperature(node));
        }

        private static int normalizeTemperature(int tempMK) {
            return tempMK <= 0 ? HeatingFluid.FLAMEWAKE_SOLVENT.maxTempMK() : getFluidForTemperature(tempMK).maxTempMK();
        }

        /** The chosen fluid's heat, or by default the coolest fluid hot enough for the recipe. */
        public static int getOperatingTemperature(CoreModelNode node) {
            if (node == null) return HeatingFluid.FLAMEWAKE_SOLVENT.maxTempMK();
            int stored = node.getProperties().get(Properties.HELLFORGE_TEMP);
            return normalizeTemperature(stored > 0 ? stored : getRequiredTemperature(node));
        }

        public static void setOperatingTemperature(CoreModelNode node, int tempMK) {
            if (node == null) return;
            node.getProperties().set(Properties.HELLFORGE_TEMP, normalizeTemperature(tempMK));
            purgeLegacyCoilAddons(node);
            node.markOverclockDirty();
            node.markOperationalDirty();
        }

        public static void ensureDefaultHeat(CoreModelNode node) {
            if (!isHellForge(node)) return;
            purgeLegacyCoilAddons(node);
            int req = getRequiredTemperature(node);
            if (node.getProperties().get(Properties.HELLFORGE_TEMP) <= 0 && req > 0) {
                setOperatingTemperature(node, getFluidForTemperature(req).maxTempMK());
            }
        }

        /** The Hellforge takes no coils; older boards may still have some. */
        public static void purgeLegacyCoilAddons(CoreModelNode node) {
            if (node == null || node.getAddons().isEmpty()) return;
            if (node.getAddons().removeIf(a -> a != null && a.getCategory() == CoreCatalogAddon.Category.COIL)) {
                node.markOverclockDirty();
                node.markOperationalDirty();
            }
        }

        public static void cycleTemperature(CoreModelNode node, int direction) {
            if (!isHellForge(node)) return;
            int idx = ALL_FLUIDS.indexOf(getSelectedFluid(node));
            setOperatingTemperature(node, ALL_FLUIDS.get(Math.floorMod(idx + direction, ALL_FLUIDS.size())).maxTempMK());
        }

        public static int computeInfernalParallel(CoreModelNode node) {
            if (!isHellForge(node)) return 1;
            int reqTemp = getRequiredTemperature(node);
            return reqTemp <= 0 ? 1 : computeInfernalParallelForTemp(reqTemp, getOperatingTemperature(node));
        }

        public static int computeInfernalParallelForTemp(int requiredTempMK, int operatingTempMK) {
            return 1 << Math.min(20, computeExcessTiers(requiredTempMK, operatingTempMK));
        }

        public static int computeExcessTiers(int requiredTempMK, int operatingTempMK) {
            if (requiredTempMK <= 0 || operatingTempMK < requiredTempMK) return 0;
            return (operatingTempMK - requiredTempMK) / 450;
        }

        private static String fluidName(ResourceLocation fluidId) {
            if (fluidId == null) return null;
            try {
                if (ForgeRegistries.FLUIDS.isEmpty()) return null;
                Fluid fluid = ForgeRegistries.FLUIDS.getValue(fluidId);
                if (fluid == null) return null;
                FluidStack stack = new FluidStack(fluid, 1000);
                if (stack.isEmpty()) return null;
                String name = stack.getDisplayName().getString();
                if (name == null || name.isBlank() || name.startsWith("fluid.") || name.startsWith("block.")) return null;
                return name.replaceAll("§[0-9a-fk-or]", "").trim();
            } catch (RuntimeException | LinkageError ignored) {
                return null;
            }
        }
    }

    /** Saved node properties: the Hellforge heat and the threading setup. */
    public static final class Properties {
        private Properties() {}

        public static final CoreModelProps.Key<Integer> HELLFORGE_TEMP = CoreModelProps.register(CoreModelProps.Key.ofInt("start_hellforge_temp", 0));

        public static final CoreModelProps.Key<ThreadingConfig> THREADING_CONFIG = CoreModelProps.register(new CoreModelProps.Key<>(
                "threading_config",
                ThreadingConfig.class,
                null,
                (tag, cfg) -> {
                    if (cfg != null && cfg.isActive()) tag.putString("threading_config", cfg.toJson().toString());
                },
                tag -> {
                    ThreadingConfig cfg = new ThreadingConfig();
                    String json = tag.contains("threading_config") ? tag.getString("threading_config") : tag.getString("threadingJson");
                    if (!json.isEmpty()) {
                        try {
                            cfg.fromJson(JsonParser.parseString(json).getAsJsonObject());
                        } catch (Throwable ignored) {}
                    }
                    return cfg;
                },
                tag -> tag != null && (tag.contains("threading_config") || tag.contains("threadingJson"))));
    }

    /** Star Technology classes and recipe types, looked up by reflection (the mod is not on the compile path). */
    public static final class Reflection {

        private static final ResourceLocation BACTERIAL_HARVESTER_RECIPE_ID = ResourceLocation.tryParse("gtceu:bacterial_hydrocarbon_harvester");
        private static final Set<ResourceLocation> BACTERIAL_HARVESTER_MACHINES = Ids.of("start_core:bacterial_hydrocarbon_harvester", "gtceu:bacterial_hydrocarbon_harvester");
        private static final Set<String> START_NAMESPACES = Set.of("start_core", "gtceu_start", "start", "star_technology");
        private static final Set<String> BULKING_CLASSES = Set.of(
                "com.startechnology.start_core.machine.bulking.BulkingMachine",
                "com.startechnology.start_core.machine.bulking.BulkingCoiledMachine",
                "com.startechnology.start_core.machine.bulking.BulkingThreadedMachine");

        private static final Map<Object, String> START_RECIPE_MODIFIER_NAMES = new IdentityHashMap<>();
        private static final Set<ResourceLocation> START_RECIPE_TYPE_IDS = new HashSet<>(Ids.of(
                "gtceu:hellforge", "gtceu:hellforge_heating", "start_core:hellforge", "start_core:hellforge_heating",
                "gtceu:bacterial_hydrocarbon_harvester", "gtceu:large_rotor_machine", "gtceu:gate_construction",
                "gtceu:stargate_component_assembly", "gtceu:reflector_fusion_reactor", "gtceu:bacterial_breeding_vat",
                "gtceu:bacterial_runic_mutator", "gtceu:abyssal_containment", "gtceu:gcrop_mutator", "gtceu:gcrop_breeder",
                "gtceu:gcrop_harvester", "gtceu:void_mesh", "gtceu:void_gas_collector", "gtceu:genome_gathering",
                "gtceu:genome_mixing", "gtceu:genome_separating", "gtceu:genome_insertion", "gtceu:vacuum_chemical_reaction_chamber"));
        private static final boolean STAR_T_LOADED;
        private static final Class<?> I_BULKING_CLASS = loadClassQuietly("com.startechnology.start_core.machine.bulking.IBulking");

        static {
            // StarTRecipeModifiers' public static fields are the modifiers; their field names are the display names.
            Class<?> modifiers = loadClassQuietly("com.startechnology.start_core.recipe.StarTRecipeModifiers");
            STAR_T_LOADED = modifiers != null;
            for (Field f : staticFields(modifiers)) {
                try {
                    Object mod = f.get(null);
                    if (mod != null) START_RECIPE_MODIFIER_NAMES.put(mod, f.getName().toUpperCase(Locale.ROOT));
                } catch (Throwable ignored) {}
            }
            for (Field f : staticFields(loadClassQuietly("com.startechnology.start_core.recipe.StarTRecipeTypes"))) {
                try {
                    ResourceLocation id = recipeTypeId(f.get(null));
                    if (id != null) START_RECIPE_TYPE_IDS.add(id);
                } catch (Throwable ignored) {}
            }
        }

        private Reflection() {}

        private static List<Field> staticFields(Class<?> cls) {
            return cls == null ? List.of() : Stream.of(cls.getFields()).filter(f -> Modifier.isStatic(f.getModifiers())).toList();
        }

        public static boolean isStarTLoaded() {
            return STAR_T_LOADED;
        }

        private static boolean isStarTNamespace(String namespace) {
            return namespace != null && START_NAMESPACES.contains(namespace.toLowerCase(Locale.ROOT));
        }

        static boolean isStarTRecipeType(ResourceLocation categoryId) {
            return categoryId != null && (isStarTNamespace(categoryId.getNamespace()) || START_RECIPE_TYPE_IDS.contains(categoryId));
        }

        static boolean isStarTMachine(ResourceLocation icon) {
            return icon != null && (isStarTNamespace(icon.getNamespace()) || BACTERIAL_HARVESTER_MACHINES.contains(icon) || CoreCatalogMultiblocks.isThreadingMultiblock(icon));
        }

        static boolean isBacterialHarvester(CoreModelNode node) {
            if (node == null) return false;
            return BACTERIAL_HARVESTER_RECIPE_ID.equals(node.getRecipeCategoryId()) || (node.getMachineIcon() != null && BACTERIAL_HARVESTER_MACHINES.contains(node.getMachineIcon()));
        }

        public static boolean isBulkingMachineClass(Class<?> cls) {
            if (cls == null) return false;
            if (I_BULKING_CLASS != null && I_BULKING_CLASS.isAssignableFrom(cls)) return true;
            for (Class<?> current = cls; current != null && current != Object.class; current = current.getSuperclass()) {
                if (BULKING_CLASSES.contains(current.getName())) return true;
                for (Class<?> iface : current.getInterfaces()) {
                    if ("com.startechnology.start_core.machine.bulking.IBulking".equals(iface.getName())) return true;
                }
            }
            return false;
        }

        /** Display name of a Star Technology recipe modifier, or null when it isn't one. */
        public static String getRecipeModifierName(Object modifier) {
            if (modifier == null) return null;
            String name = START_RECIPE_MODIFIER_NAMES.get(modifier);
            if (name != null) return name;
            try {
                Method getId = findMethod(modifier.getClass(), "getId");
                Object id = getId != null ? getId.invoke(modifier) : null;
                if (id == null) {
                    Field idField = CompatGregtechReflection.findField(modifier.getClass(), "id");
                    if (idField != null) {
                        idField.setAccessible(true);
                        id = idField.get(modifier);
                    }
                }
                if (id != null) return id.toString().toUpperCase(Locale.ROOT);
            } catch (Throwable ignored) {}
            return null;
        }

        private static ResourceLocation recipeTypeId(Object obj) {
            if (obj == null) return null;
            if (obj instanceof ResourceLocation rl) return rl;
            try {
                Field regName = CompatGregtechReflection.findField(obj.getClass(), "registryName");
                if (regName != null) {
                    regName.setAccessible(true);
                    if (regName.get(obj) instanceof ResourceLocation rl) return rl;
                }
                Method getId = findMethod(obj.getClass(), "getId");
                if (getId != null && getId.invoke(obj) instanceof ResourceLocation rl) return rl;
            } catch (Throwable ignored) {}
            return null;
        }

        private static Class<?> loadClassQuietly(String className) {
            try {
                return Class.forName(className);
            } catch (Throwable ignored) {
                return null;
            }
        }

        /** A no-argument method declared on the class or a superclass, made accessible. */
        private static Method findMethod(Class<?> targetClass, String methodName) {
            for (Class<?> current = targetClass; current != null && current != Object.class; current = current.getSuperclass()) {
                try {
                    Method m = current.getDeclaredMethod(methodName);
                    m.setAccessible(true);
                    return m;
                } catch (NoSuchMethodException e) {
                    // try the superclass
                } catch (Throwable ignored) {
                    return null;
                }
            }
            return null;
        }
    }

    /**
     * Supreme (SPT) and Nyinsane (NPT) plasma turbines. Booster levels, from StarT Core's BoostedPlasmaTurbine:
     * 0 no tungsten disulfide (SPT 0.9x, NPT 0.8x), 1 tungsten disulfide only (1.25x, 1.5x),
     * 2 plus superstate helium-3 or BEC-Og (2x, 3x).
     */
    public static class Turbines {

        private static final Set<ResourceLocation> SPT_ICONS = Ids.of("start_core:supreme_plasma_turbine", "gtceu:supreme_plasma_turbine");
        private static final Set<ResourceLocation> NPT_ICONS = Ids.of("start_core:nyinsane_plasma_turbine", "gtceu:nyinsane_plasma_turbine");
        private static final ResourceLocation TUNGSTEN_DISULFIDE = ResourceLocation.tryParse("gtceu:tungsten_disulfide");
        private static final ResourceLocation SUPERSTATE_HELIUM_3 = ResourceLocation.tryParse("gtceu:superstate_helium_3");
        private static final ResourceLocation BEC_OG = ResourceLocation.tryParse("gtceu:bec_og");
        private static final Set<ResourceLocation> STAR_T_BOOSTER_FLUIDS = Set.of(TUNGSTEN_DISULFIDE, SUPERSTATE_HELIUM_3, BEC_OG);

        private static boolean isSptIcon(ResourceLocation icon) {
            return icon != null && SPT_ICONS.contains(icon);
        }

        private static boolean isNptIcon(ResourceLocation icon) {
            return icon != null && NPT_ICONS.contains(icon);
        }

        static boolean isPlasmaTurbineIcon(ResourceLocation icon) {
            return isSptIcon(icon) || isNptIcon(icon);
        }

        static boolean isStarTTurbine(CoreModelNode node) {
            if (node == null) return false;
            Plasma model = Plasma.getModel(node);
            return model == Plasma.SPT || model == Plasma.NPT;
        }

        static boolean supportsBoost(CoreModelNode node) {
            return node != null && node.isTurbine() && Plasma.isPlasmaTurbine(node) && isStarTTurbine(node);
        }

        static int boostLevel(CoreModelNode node) {
            boolean lub = Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.LUBRICANT_BOOST));
            boolean cool = Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.COOLANT_BOOST));
            return lub && cool ? 2 : lub ? 1 : 0;
        }

        public static double getTurbineBoostMultiplier(CoreModelNode node) {
            if (!supportsBoost(node)) return 1.0;
            int level = boostLevel(node);
            return Plasma.getModel(node) == Plasma.NPT ? new double[]{0.8, 1.50, 3.0}[level] : new double[]{0.9, 1.25, 2.0}[level];
        }

        static void cycleTurbineBoost(CoreModelNode node, int direction) {
            if (!supportsBoost(node)) return;
            int next = Math.floorMod(boostLevel(node) + direction, 3);
            node.getProperties().set(CompatGregtech.Properties.LUBRICANT_BOOST, next >= 1);
            node.getProperties().set(CompatGregtech.Properties.COOLANT_BOOST, next == 2);
            syncBoosterInputs(node);
        }

        static boolean isBoosterFluid(CoreModelRecipe.Stack in) {
            return in != null && in.isFluid() && in.getId() != null && STAR_T_BOOSTER_FLUIDS.contains(in.getId());
        }

        /** mB per second: tungsten disulfide from level 1, the active fluid only at level 2. */
        static double getBoosterRatePerSec(CoreModelNode node, ResourceLocation fluidId) {
            if (node == null || fluidId == null || !supportsBoost(node)) return 0.0;
            boolean npt = Plasma.getModel(node) == Plasma.NPT;
            int level = boostLevel(node);
            if (level >= 1 && TUNGSTEN_DISULFIDE.equals(fluidId)) return (npt ? 2500.0 : 1000.0) / 3.6;
            if (level == 2 && (npt ? BEC_OG : SUPERSTATE_HELIUM_3).equals(fluidId)) return (npt ? 800.0 : 2500.0) / 3.6;
            return 0.0;
        }

        static void removeBoosterInputs(CoreModelNode node) {
            if (node != null) node.getInputs().removeIf(Turbines::isBoosterFluid);
        }

        /** Replaces the booster fluid inputs with the ones the current level uses, per recipe run. */
        static void syncBoosterInputs(CoreModelNode node) {
            if (node == null || !supportsBoost(node)) return;
            removeBoosterInputs(node);
            boolean npt = Plasma.getModel(node) == Plasma.NPT;
            int level = boostLevel(node);
            int parallel = Math.max(1, node.getTotalParallel());
            double durationSec = Math.max(0.05, node.getEffectiveDurationSeconds());
            if (level >= 1) {
                node.getInputs().add(CoreModelRecipe.Stack.fluid(TUNGSTEN_DISULFIDE, "Tungsten Disulfide", getBoosterRatePerSec(node, TUNGSTEN_DISULFIDE) * durationSec / parallel, 1.0));
            }
            if (level == 2) {
                ResourceLocation fluid = npt ? BEC_OG : SUPERSTATE_HELIUM_3;
                node.getInputs().add(CoreModelRecipe.Stack.fluid(fluid, npt ? "Oganesson Stabilized BEC" : "Superstate Helium 3", getBoosterRatePerSec(node, fluid) * durationSec / parallel, 1.0));
            }
        }

        private static boolean isSptTraitId(String id) {
            return id.startsWith("start_core:spt_") || id.startsWith("gtceu:spt_");
        }

        private static boolean isNptTraitId(String id) {
            return id.startsWith("start_core:npt_") || id.startsWith("gtceu:npt_");
        }

        public static boolean isStarTTrait(CoreCatalogAddon addon) {
            return addon != null && addon.getId() != null && (isSptTraitId(addon.getId()) || isNptTraitId(addon.getId()));
        }

        /** SPT traits fit only Supreme turbines, NPT traits only Nyinsane ones. */
        public static boolean isCompatibleStarTTrait(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || !isStarTTrait(addon)) return false;
            ResourceLocation icon = node.getMachineIcon();
            return isSptIcon(icon) ? isSptTraitId(addon.getId()) : isNptIcon(icon) && isNptTraitId(addon.getId());
        }
    }

    /** Threading on Star Technology multiblocks. */
    public static final class Threading {

        private Threading() {}

        /** The node's threading setup, created when missing; picks up the machine's helix slots. */
        public static ThreadingConfig getThreadingConfig(CoreModelNode node) {
            if (node == null) return new ThreadingConfig();
            ThreadingConfig cfg = node.getProperties().get(Properties.THREADING_CONFIG);
            if (cfg == null) {
                cfg = new ThreadingConfig();
                node.getProperties().set(Properties.THREADING_CONFIG, cfg);
            }
            int max = node.getMachineIcon() != null ? CoreCatalogMultiblocks.getMaxHelixCount(node.getMachineIcon()) : 0;
            if (max > 0 && cfg.maxHelixCapacity <= 0) cfg.setMaxHelixCapacity(max);
            return cfg;
        }

        public static void setThreadingConfig(CoreModelNode node, ThreadingConfig cfg) {
            if (node != null) node.getProperties().set(Properties.THREADING_CONFIG, cfg);
        }

        public static boolean isThreadingAvailable(CoreModelNode node) {
            return node != null && CoreCatalogMultiblocks.getMaxHelixCount(node) > 0;
        }

        public static boolean hasThreading(CoreModelNode node) {
            if (node == null) return false;
            ResourceLocation icon = node.getMachineIcon();
            if (icon != null && CoreCatalogMultiblocks.isThreadingMultiblock(icon)) return true;
            ThreadingConfig cfg = node.getProperties().get(Properties.THREADING_CONFIG);
            return cfg != null && cfg.isActive();
        }

        /** Turning on switches to a threading controller; turning off clears helixes and switches back. */
        public static void setThreadingActive(CoreModelNode node, boolean active) {
            if (node == null) return;
            if (active) {
                getThreadingConfig(node).setActive(true);
                node.getAvailableWorkstations().stream().filter(ws -> ws != null && CoreCatalogMultiblocks.isThreadingMultiblock(ws))
                        .findFirst().ifPresent(node::setMachineIcon);
                return;
            }
            ThreadingConfig cfg = node.getProperties().get(Properties.THREADING_CONFIG);
            if (cfg != null) cfg.reset();
            node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.THREADING);
            ResourceLocation icon = node.getMachineIcon();
            ResourceLocation mbWs = node.getMultiblockWorkstation();
            if (icon != null && CoreCatalogMultiblocks.isThreadingMultiblock(icon) && mbWs != null && !CoreCatalogMultiblocks.isThreadingMultiblock(mbWs)) {
                node.setMachineIcon(mbWs);
            }
        }
    }

    /**
     * Helixes fitted to a threading multiblock, and the general points assigned to speed, efficiency,
     * parallels and threads.
     */
    public static class ThreadingConfig {
        private final Map<CoreModelTypes.ThreadingHelix, Integer> helixCounts = new EnumMap<>(CoreModelTypes.ThreadingHelix.class);
        private int maxHelixCapacity = 0;
        private int assignedSpeed = 0;
        private int assignedEfficiency = 0;
        private int assignedParallels = 0;
        private int assignedThreading = 0;
        private boolean active = false;

        public void setMaxHelixCapacity(int maxHelixCapacity) {
            this.maxHelixCapacity = Math.max(0, maxHelixCapacity);
        }

        public int getTotalHelixCount() {
            return helixCounts.values().stream().mapToInt(Integer::intValue).sum();
        }

        public int getHelixCount(CoreModelTypes.ThreadingHelix helix) {
            return helixCounts.getOrDefault(helix, 0);
        }

        public void setHelixCount(CoreModelTypes.ThreadingHelix helix, int count) {
            if (count <= 0) helixCounts.remove(helix);
            else helixCounts.put(helix, count);
            clampAssignments();
        }

        /** Adds helixes up to the machine's slot count; negative deltas remove. */
        public void addHelixCount(CoreModelTypes.ThreadingHelix helix, int delta) {
            int current = getHelixCount(helix);
            if (delta > 0 && maxHelixCapacity > 0) {
                int allowed = Math.min(delta, maxHelixCapacity - getTotalHelixCount());
                if (allowed > 0) setHelixCount(helix, current + allowed);
            } else {
                setHelixCount(helix, Math.max(0, current + delta));
            }
        }

        public Map<CoreModelTypes.ThreadingHelix, Integer> getHelixCounts() {
            return helixCounts;
        }

        public int getAssignedSpeed() {
            return assignedSpeed;
        }

        public void setAssignedSpeed(int assignedSpeed) {
            this.assignedSpeed = Math.max(0, assignedSpeed);
            clampAssignments();
        }

        public int getAssignedEfficiency() {
            return assignedEfficiency;
        }

        public void setAssignedEfficiency(int assignedEfficiency) {
            this.assignedEfficiency = Math.max(0, assignedEfficiency);
            clampAssignments();
        }

        public int getAssignedParallels() {
            return assignedParallels;
        }

        public void setAssignedParallels(int assignedParallels) {
            this.assignedParallels = Math.max(0, assignedParallels);
            clampAssignments();
        }

        public int getAssignedThreading() {
            return assignedThreading;
        }

        public void setAssignedThreading(int assignedThreading) {
            this.assignedThreading = Math.max(0, assignedThreading);
            clampAssignments();
        }

        private int sum(ToIntFunction<CoreModelTypes.ThreadingHelix> stat) {
            return helixCounts.entrySet().stream().mapToInt(e -> stat.applyAsInt(e.getKey()) * e.getValue()).sum();
        }

        public int getBaseGeneral() {
            return sum(CoreModelTypes.ThreadingHelix::getGeneral);
        }

        public int getBaseSpeed() {
            return sum(CoreModelTypes.ThreadingHelix::getSpeed);
        }

        public int getBaseEfficiency() {
            return sum(CoreModelTypes.ThreadingHelix::getEfficiency);
        }

        public int getBaseParallels() {
            return sum(CoreModelTypes.ThreadingHelix::getParallels);
        }

        public int getBaseThreading() {
            return sum(CoreModelTypes.ThreadingHelix::getThreading);
        }

        private int getTotalAssignedGeneral() {
            return assignedSpeed + assignedEfficiency + assignedParallels + assignedThreading;
        }

        public int getRemainingGeneral() {
            return Math.max(0, getBaseGeneral() - getTotalAssignedGeneral());
        }

        /** Takes back over-assigned general points: threads first, then parallels, efficiency, speed. */
        private void clampAssignments() {
            int over = getTotalAssignedGeneral() - getBaseGeneral();
            if (over <= 0) return;
            int take = Math.min(over, assignedThreading);
            assignedThreading -= take;
            over -= take;
            take = Math.min(over, assignedParallels);
            assignedParallels -= take;
            over -= take;
            take = Math.min(over, assignedEfficiency);
            assignedEfficiency -= take;
            over -= take;
            assignedSpeed = Math.max(0, assignedSpeed - over);
        }

        /** Each speed level n (triangular: 100, 300, 600... points) halves the duration. */
        public double calculateDurationMultiplier() {
            int totalSpeed = getBaseSpeed() + assignedSpeed;
            if (totalSpeed <= 0) return 1.0;
            double n = (-1.0 + Math.sqrt(1.0 + 8.0 * (totalSpeed / 100.0))) / 2.0;
            return Math.pow(0.5, n);
        }

        public double calculateEnergyMultiplier() {
            int totalEfficiency = getBaseEfficiency() + assignedEfficiency;
            return totalEfficiency <= 0 ? 1.0 : 30.0 / (30.0 + totalEfficiency);
        }

        public int getEffectiveParallels() {
            return 1 + (getBaseParallels() + assignedParallels) / 20;
        }

        public int getEffectiveThreads() {
            return 1 + (getBaseThreading() + assignedThreading) / 5;
        }

        public double getFinalDurationMultiplier() {
            return calculateDurationMultiplier() * Math.sqrt(getEffectiveParallels());
        }

        public double getFinalPowerMultiplier() {
            return calculateEnergyMultiplier();
        }

        public boolean isActive() {
            return active || !helixCounts.isEmpty() || getTotalAssignedGeneral() > 0;
        }

        public void setActive(boolean active) {
            this.active = active;
        }

        public void reset() {
            helixCounts.clear();
            assignedSpeed = 0;
            assignedEfficiency = 0;
            assignedParallels = 0;
            assignedThreading = 0;
            active = false;
        }

        public JsonObject toJson() {
            JsonObject json = new JsonObject();
            if (active) json.addProperty("active", true);
            if (!helixCounts.isEmpty()) {
                JsonObject counts = new JsonObject();
                helixCounts.forEach((helix, count) -> counts.addProperty(helix.name(), count));
                json.add("helixes", counts);
            }
            if (assignedSpeed > 0) json.addProperty("speed", assignedSpeed);
            if (assignedEfficiency > 0) json.addProperty("efficiency", assignedEfficiency);
            if (assignedParallels > 0) json.addProperty("parallels", assignedParallels);
            if (assignedThreading > 0) json.addProperty("threading", assignedThreading);
            return json;
        }

        public void fromJson(JsonObject json) {
            reset();
            if (json == null) return;
            if (json.has("active")) active = json.get("active").getAsBoolean();
            if (json.has("helixes") && json.get("helixes").isJsonObject()) {
                JsonObject counts = json.getAsJsonObject("helixes");
                for (String key : counts.keySet()) {
                    CoreModelTypes.ThreadingHelix helix = CoreModelTypes.ThreadingHelix.fromId(key);
                    int c = helix != null ? counts.get(key).getAsInt() : 0;
                    if (c > 0) helixCounts.put(helix, c);
                }
            }
            if (json.has("speed")) assignedSpeed = json.get("speed").getAsInt();
            if (json.has("efficiency")) assignedEfficiency = json.get("efficiency").getAsInt();
            if (json.has("parallels")) assignedParallels = json.get("parallels").getAsInt();
            if (json.has("threading")) assignedThreading = json.get("threading").getAsInt();
            clampAssignments();
        }
    }

    /**
     * Port scaling for the Bacterial Hydrocarbon Harvester: sugar and biomass inputs grow with metabolism
     * (2^m and 100 * 2^m), outputs with production (amount / 5 per point). Other machines use GregTech's ports.
     */
    public static final class Ports implements CoreMods.PortProjection {

        private static final Ports INSTANCE = new Ports();
        private static final ResourceLocation SUGAR_ID = ResourceLocation.tryParse("minecraft:sugar");
        private static final ResourceLocation BIOMASS_ID = ResourceLocation.tryParse("gtceu:biomass");

        private Ports() {}

        public static boolean isBacterialHarvester(CoreModelNode node) {
            return Reflection.isBacterialHarvester(node);
        }

        @Override
        public List<CoreModelPorts.Projected> projectInputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (!isBacterialHarvester(node)) return CompatGregtech.Ports.getInstance().projectInputPorts(node, baseSpec);
            int metabolism = Bacteria.getMetabolism(node);
            return project(baseSpec != null ? baseSpec.baseInputs() : null, node.getInputs(), s -> s == null ? null
                    : is(s, CoreModelRecipe.Stack.Type.ITEM, SUGAR_ID) ? s.withAmount(1 << metabolism)
                    : is(s, CoreModelRecipe.Stack.Type.FLUID, BIOMASS_ID) ? s.withAmount(100 << metabolism)
                    : s.copy());
        }

        @Override
        public List<CoreModelPorts.Projected> projectOutputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (!isBacterialHarvester(node)) return CompatGregtech.Ports.getInstance().projectOutputPorts(node, baseSpec);
            int production = Bacteria.getProduction(node);
            return project(baseSpec != null ? baseSpec.baseOutputs() : null, node.getOutputs(), s -> s == null ? null : s.withAmount(s.getAmount() / 5.0 * production));
        }

        private static List<CoreModelPorts.Projected> project(List<CoreModelRecipe.Stack> fromSpec, List<CoreModelRecipe.Stack> fromNode, UnaryOperator<CoreModelRecipe.Stack> scale) {
            List<CoreModelRecipe.Stack> source = fromSpec != null && !fromSpec.isEmpty() ? fromSpec : fromNode;
            if (source.isEmpty()) return Collections.emptyList();
            return Collections.unmodifiableList(IntStream.range(0, source.size())
                    .mapToObj(i -> CoreModelPorts.Projected.ofCore(scale.apply(source.get(i)), i)).collect(Collectors.toList()));
        }

        private static boolean is(CoreModelRecipe.Stack stack, CoreModelRecipe.Stack.Type type, ResourceLocation id) {
            return stack.getType() == type && id.equals(stack.getId());
        }
    }
}
