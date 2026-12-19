package com.gtceu.calcboard;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

public class CompatStarTech extends CompatGregtech {

    @Override
    public <T> Optional<T> getExtension(Class<T> extensionClass) {
        if (CoreMods.Boosters.class.equals(extensionClass)) {
            return Optional.empty();
        }
        if (com.gtceu.calcboard.CoreMods.PortProjection.class.equals(extensionClass)) {
            return Optional.of(extensionClass.cast(com.gtceu.calcboard.CompatStarTech.Ports.getInstance()));
        }
        return super.getExtension(extensionClass);
    }

    @Override
    public List<com.gtceu.calcboard.CoreModelPorts.Projected> projectInputPorts(CoreModelNode node, com.gtceu.calcboard.CoreModelRecipe.Spec baseSpec) {
        return com.gtceu.calcboard.CompatStarTech.Ports.getInstance().projectInputPorts(node, baseSpec);
    }

    @Override
    public List<com.gtceu.calcboard.CoreModelPorts.Projected> projectOutputPorts(CoreModelNode node, com.gtceu.calcboard.CoreModelRecipe.Spec baseSpec) {
        return com.gtceu.calcboard.CompatStarTech.Ports.getInstance().projectOutputPorts(node, baseSpec);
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
            if (ModList.get() != null) {
                return ModList.get().isLoaded("start_core") || ModList.get().isLoaded("gtceu_start")
                        || ModList.get().isLoaded("start") || ModList.get().isLoaded("star_technology");
            }
        } catch (Throwable ignored) {}
        return true;
    }

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        return Reflection.isStarTRecipeType(categoryId);
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        if (node == null) return false;
        if (node.getEnergyTypeOverride() == com.gtceu.calcboard.CoreModelTypes.Energy.KINETIC_SU) return false;

        if (Reflection.isBacterialHarvester(node)) {
            return true;
        }

        if (node.getRecipeCategoryId() != null && handlesCategory(node.getRecipeCategoryId())) {
            return true;
        }

        if (node.getMachineIcon() != null && Reflection.isStarTMachine(node.getMachineIcon())) {
            return true;
        }

        if (Turbines.isStarTTurbine(node) || HellForge.isHellForge(node)) {
            return true;
        }

        return Threading.hasThreading(node);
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

        if (Turbines.isStarTTrait(addon)) {
            return Turbines.isCompatibleStarTTrait(node, addon);
        }

        return super.isAddonCompatible(node, addon);
    }

    @Override
    public List<CoreCatalogAddon.Category> getApplicableAddonCategories(CoreModelNode node) {
        List<CoreCatalogAddon.Category> mutable = new ArrayList<>(super.getApplicableAddonCategories(node));
        if (HellForge.isHellForge(node)) {
            mutable.remove(CoreCatalogAddon.Category.COIL);
        }
        if (com.gtceu.calcboard.CompatStarTech.Ports.isBacterialHarvester(node)) {
            if (!mutable.contains(CoreCatalogAddon.Category.BACTERIA_STATS)) {
                mutable.add(0, CoreCatalogAddon.Category.BACTERIA_STATS);
            }
        }
        if (node.isTurbine() && node.isMultiblock() && Turbines.isStarTTurbine(node)) {
            if (!mutable.contains(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT)) {
                mutable.add(CoreCatalogAddon.Category.MULTIBLOCK_TRAIT);
            }
        }
        if (node.hasThreading() && !mutable.contains(CoreCatalogAddon.Category.THREADING)) {
            mutable.add(CoreCatalogAddon.Category.THREADING);
        }

        return mutable;
    }

    @Override
    public void onAddonRemoved(CoreModelNode node, CoreCatalogAddon addon) {
        super.onAddonRemoved(node, addon);
        if (node != null && addon != null && addon.getCategory().equals(CoreCatalogAddon.Category.THREADING)) {
            CoreModelTypes.ThreadingHelix helix = CoreModelTypes.ThreadingHelix.fromId(addon.getId());
            if (helix != null) {
                Threading.getThreadingConfig(node).setHelixCount(helix, 0);
            }
        }
    }

    @Override
    public String formatAddonBadge(CoreModelNode node, CoreCatalogAddon addon) {
        if (addon != null && addon.getCategory().equals(CoreCatalogAddon.Category.THREADING)) {
            CoreModelTypes.ThreadingHelix helix = CoreModelTypes.ThreadingHelix.fromId(addon.getId());
            if (helix != null) {
                int count = 1;
                if (addon.getItemStackSample() != null && addon.getItemStackSample().getCount() > 0) {
                    count = addon.getItemStackSample().getCount();
                } else if (node != null) {
                    count = Threading.getThreadingConfig(node).getHelixCount(helix);
                }
                return count > 1 ? (count + "x " + helix.getTier().name()) : helix.getTier().name();
            }
        }
        return super.formatAddonBadge(node, addon);
    }

    @Override
    public void buildAddonTooltip(CoreModelNode node, CoreCatalogAddon addon, boolean isInstalled, List<Component> tooltip) {
        if (addon != null && addon.getCategory().equals(CoreCatalogAddon.Category.THREADING)) {
            CoreModelTypes.ThreadingHelix helix = CoreModelTypes.ThreadingHelix.fromId(addon.getId());
            if (helix != null) {
                int count = 1;
                if (addon.getItemStackSample() != null && addon.getItemStackSample().getCount() > 0) {
                    count = addon.getItemStackSample().getCount();
                } else if (node != null) {
                    count = Threading.getThreadingConfig(node).getHelixCount(helix);
                }
                tooltip.clear();
                tooltip.add(Component.literal("§f" + count + "x ").append(helix.getDisplayName()));
                if (addon.getDescription() != null && !addon.getDescription().isEmpty()) {
                    tooltip.add(Component.literal("§7" + addon.getDescription()));
                }
                return;
            }
        }
        super.buildAddonTooltip(node, addon, isInstalled, tooltip);
    }

    @Override
    public String formatAddonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
        if (addon != null && addon.getCategory().equals(CoreCatalogAddon.Category.THREADING)) {
            return addon.getDescription();
        }
        return super.formatAddonSubtitle(node, addon);
    }

    public static void syncThreadingAddons(CoreModelNode node) {
        if (node == null) return;
        ThreadingConfig cfg = Threading.getThreadingConfig(node);
        if (cfg == null) return;

        // Remove existing THREADING addons from the active list
        node.getAddons().removeIf(a -> a.getCategory().equals(CoreCatalogAddon.Category.THREADING));

        // For each helix with count > 0, create a representative CoreCatalogAddon
        for (java.util.Map.Entry<CoreModelTypes.ThreadingHelix, Integer> entry : cfg.getHelixCounts().entrySet()) {
            CoreModelTypes.ThreadingHelix helix = entry.getKey();
            int count = entry.getValue();
            if (helix == null || count <= 0) continue;

            String id = helix.getId() != null ? helix.getId().toString() : "start_core:" + helix.name().toLowerCase(java.util.Locale.ROOT);
            String name = count + "x " + helix.getEnglishName();

            StringBuilder desc = new StringBuilder();
            if (helix.getGeneral() > 0) desc.append("+").append(helix.getGeneral() * count).append(" ").append(Component.translatable("gui.gtcalcboard.threading.stat.gen").getString()).append(" ");
            if (helix.getSpeed() > 0) desc.append("+").append(helix.getSpeed() * count).append(" ").append(Component.translatable("gui.gtcalcboard.threading.stat.spd").getString()).append(" ");
            if (helix.getEfficiency() > 0) desc.append("+").append(helix.getEfficiency() * count).append(" ").append(Component.translatable("gui.gtcalcboard.threading.stat.eff").getString()).append(" ");
            if (helix.getParallels() > 0) desc.append("+").append(helix.getParallels() * count).append(" ").append(Component.translatable("gui.gtcalcboard.threading.stat.par").getString()).append(" ");
            if (helix.getThreading() > 0) desc.append("+").append(helix.getThreading() * count).append(" ").append(Component.translatable("gui.gtcalcboard.threading.stat.thrd").getString()).append(" ");

            CoreCatalogAddon addon = new CoreCatalogAddon(id, name, CoreCatalogAddon.Category.THREADING, desc.toString().trim(), helix.getId());
            addon.setParallelMultiplier(1);
            try {
                if (net.minecraftforge.registries.ForgeRegistries.ITEMS != null && helix.getId() != null) {
                    net.minecraft.world.item.Item item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(helix.getId());
                    if (item != null) {
                        ItemStack s = new ItemStack(item, count);
                        addon.setItemStackSample(s);
                    }
                }
            } catch (Throwable ignored) {}
            addon.setDiscoverySource("Star Technology Threading Helix [" + helix.getTier().name() + "]");
            node.getAddons().add(addon);
        }
    }

    @Override
    public boolean supportsBoosterControl(CoreModelNode node) {
        return Turbines.supportsBoost(node);
    }

    @Override
    public net.minecraft.network.chat.Component getBoosterDisplayComponent(CoreModelNode node) {
        if (!Turbines.supportsBoost(node)) return null;
        com.gtceu.calcboard.CompatGregtechTurbines.Plasma curModel = com.gtceu.calcboard.CompatGregtechTurbines.Plasma.getModel(node);
        boolean lub = Boolean.TRUE.equals(node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.LUBRICANT_BOOST));
        boolean cool = Boolean.TRUE.equals(node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.COOLANT_BOOST));
        String activeFluid = curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "Og" : "He3";
        String fullMult = curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "3.0x" : "2.0x";
        String passMult = curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "+50%" : "+25%";
        String noneMult = curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "0.8x" : "0.9x";

        if (lub && cool) {
            return net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.config.turbine_boost_full", activeFluid, fullMult);
        } else if (lub) {
            return net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.config.turbine_boost_passive", passMult);
        } else {
            return net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.config.turbine_boost_none", noneMult);
        }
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
        boolean lub = Boolean.TRUE.equals(node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.LUBRICANT_BOOST));
        boolean cool = Boolean.TRUE.equals(node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.COOLANT_BOOST));
        if (lub && cool) return isHovered ? 0xFF284456 : 0xFF1C3240;
        if (lub) return isHovered ? 0xFF60501D : 0xFF4A3E16;
        return isHovered ? 0xFF3D2424 : 0xFF2A1818;
    }

    @Override
    public int getBoosterBorderColor(CoreModelNode node, boolean isHovered) {
        if (!Turbines.supportsBoost(node)) return super.getBoosterBorderColor(node, isHovered);
        boolean lub = Boolean.TRUE.equals(node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.LUBRICANT_BOOST));
        boolean cool = Boolean.TRUE.equals(node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.COOLANT_BOOST));
        if (lub && cool) return 0xFF38BDF8;
        if (lub) return 0xFFFFD700;
        return isHovered ? 0xFFFF7777 : 0xFFAA4444;
    }

    @Override
    public int getBoosterTextColor(CoreModelNode node, boolean isHovered) {
        if (!Turbines.supportsBoost(node)) return super.getBoosterTextColor(node, isHovered);
        boolean lub = Boolean.TRUE.equals(node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.LUBRICANT_BOOST));
        boolean cool = Boolean.TRUE.equals(node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.COOLANT_BOOST));
        if (lub && cool) return 0xFF38BDF8;
        if (lub) return 0xFFFFD700;
        return isHovered ? 0xFFFF7777 : 0xFFAA6666;
    }

    @Override
    public void buildBoosterTooltip(CoreModelNode node, List<net.minecraft.network.chat.Component> tt) {
        if (!Turbines.supportsBoost(node) || tt == null) return;
        boolean lub = Boolean.TRUE.equals(node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.LUBRICANT_BOOST));
        boolean cool = Boolean.TRUE.equals(node.getProperties().get(com.gtceu.calcboard.CompatGregtech.Properties.COOLANT_BOOST));
        com.gtceu.calcboard.CompatGregtechTurbines.Plasma curModel = com.gtceu.calcboard.CompatGregtechTurbines.Plasma.getModel(node);
        String activeFluid = curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "BEC-Og" : "SS-He3";
        String fullMult = curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "3.0x" : "2.0x";
        String passMult = curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "+50%" : "+25%";
        String noneMult = curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "0.8x" : "0.9x";

        if (lub && cool) {
            tt.add(net.minecraft.network.chat.Component.literal("§b" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.tooltip.turbine_boost_full_desc", activeFluid, fullMult).getString()));
            tt.add(net.minecraft.network.chat.Component.literal("§7• " + (curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "BEC-Og (800 B/hr)" : "SS-He3 (2,500 B/hr)") + " + WS₂ (" + (curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "2,500" : "1,000") + " B/hr)"));
        } else if (lub) {
            tt.add(net.minecraft.network.chat.Component.literal("§e" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.tooltip.turbine_boost_passive_desc", passMult).getString()));
            tt.add(net.minecraft.network.chat.Component.literal("§7• WS₂ (" + (curModel == com.gtceu.calcboard.CompatGregtechTurbines.Plasma.NPT ? "2,500" : "1,000") + " B/hr)"));
            tt.add(net.minecraft.network.chat.Component.literal("§a★ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.tooltip.turbine_boost_hint_full", activeFluid, fullMult).getString()));
        } else {
            tt.add(net.minecraft.network.chat.Component.literal("§c" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.tooltip.turbine_boost_none_desc", noneMult).getString()));
            tt.add(net.minecraft.network.chat.Component.literal("§7• " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.tooltip.turbine_boost_none_warn").getString()));
        }
    }

    @Override
    public void onMachineIconChanged(CoreModelNode node, ResourceLocation oldIcon, ResourceLocation newIcon) {
        super.onMachineIconChanged(node, oldIcon, newIcon);
        if (HellForge.isHellForge(node)) {
            HellForge.ensureDefaultHeat(node);
        }
        boolean wasPlasmaTurbine = Turbines.isPlasmaTurbineIcon(oldIcon);
        boolean isPlasmaTurbine = Turbines.supportsBoost(node);
        if (wasPlasmaTurbine || isPlasmaTurbine) {
            if (wasPlasmaTurbine && !isPlasmaTurbine) {
                Turbines.removeBoosterInputs(node);
            } else {
                Turbines.syncBoosterInputs(node);
            }
        }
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

    @Override
    public double computeEffectiveIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        if (isInput && stack != null && stack.isFluid() && stack.getId() != null && Turbines.supportsBoost(node) && Turbines.isBoosterFluid(stack)) {
            if (!node.isOperational()) {
                return 0.0;
            }
            return Turbines.getBoosterRatePerSec(node, stack.getId()) * node.getMachineCount();
        }
        return super.computeEffectiveIngredientRate(node, stack, isInput, defaultRate);
    }

    @Override
    public double computeSingleMachineIngredientRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean isInput, double defaultRate) {
        if (isInput && stack != null && stack.isFluid() && stack.getId() != null && Turbines.supportsBoost(node) && Turbines.isBoosterFluid(stack)) {
            if (!node.isOperational()) {
                return 0.0;
            }
            return Turbines.getBoosterRatePerSec(node, stack.getId());
        }
        return super.computeSingleMachineIngredientRate(node, stack, isInput, defaultRate);
    }

    @Override
    public boolean canUseCoils(CoreModelNode node) {
        if (HellForge.isHellForge(node)) {
            return false;
        }
        return super.canUseCoils(node);
    }

    @Override
    public boolean isCoilMultiblock(ResourceLocation machineId) {
        if (HellForge.isHellForgeMachine(machineId)) {
            return false;
        }
        return super.isCoilMultiblock(machineId);
    }

    public static class Crawler {

        public static final Set<ResourceLocation> STAR_T_MAINTENANCE_IDS = Set.of(
                ResourceLocation.tryParse("start_core:sterile_cleaning_maintenance_hatch"),
                ResourceLocation.tryParse("start_core:auto_maintenance_hatch"),
                ResourceLocation.tryParse("start_core:cleaning_maintenance_hatch")
        );

        public static void discoverAddons(List<CoreCatalogAddon> collector, List<ItemStack> recipeOutputStacks) {
            java.util.Set<String> seenIds = new java.util.HashSet<>();
            for (CoreCatalogAddon a : collector) {
                if (a != null && a.getId() != null) seenIds.add(a.getId());
            }

            addBuiltinStarTTraits(collector, seenIds);

            java.util.Set<Item> activeRecipeItems = new java.util.HashSet<>();
            if (recipeOutputStacks != null) {
                for (ItemStack s : recipeOutputStacks) {
                    if (s != null && !s.isEmpty()) {
                        activeRecipeItems.add(s.getItem());
                    }
                }
            }

            try {
                if (ForgeRegistries.ITEMS != null) {
                    for (Item item : ForgeRegistries.ITEMS) {
                        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                        if (id == null) continue;
                        String ns = id.getNamespace();
                        if (!ns.equals("start_core") && !ns.equals("gtceu_start")) continue;

                        if (!isAddonCandidate(id)) {
                            continue;
                        }

                        if (CoreCatalogCrawler.isItemDisabledOrHidden(item, activeRecipeItems)) {
                            continue;
                        }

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

                        CoreCatalogAddon maint = parseStarTMaintenanceHatch(stack, id);
                        if (maint != null && seenIds.add(maint.getId())) {
                            collector.add(maint);
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        private static void tryAddTrait(List<CoreCatalogAddon> list, java.util.Set<String> seenIds, CoreCatalogAddon addon) {
            if (addon == null || addon.getId() == null) return;
            if (seenIds != null) {
                if (seenIds.add(addon.getId())) list.add(addon);
            } else if (!containsAddonId(list, addon.getId())) {
                list.add(addon);
            }
        }

        public static void addBuiltinStarTTraits(List<CoreCatalogAddon> list) {
            addBuiltinStarTTraits(list, null);
        }

        public static void addBuiltinStarTTraits(List<CoreCatalogAddon> list, java.util.Set<String> seenIds) {
            // Sterile Cleaning Maintenance Hatch (Star Technology Core)
            CoreCatalogAddon sterileMaint = new CoreCatalogAddon(
                    "start_core:sterile_cleaning_maintenance_hatch",
                    "gui.gtcalcboard.addon.sterile_cleaning_maintenance_hatch",
                    CoreCatalogAddon.Category.MAINTENANCE,
                    "gui.gtcalcboard.addon.sterile_cleaning_maintenance_hatch.desc",
                    ResourceLocation.tryParse("start_core:sterile_cleaning_maintenance_hatch")
            );
            sterileMaint.setDurationMultiplier(1.0);
            sterileMaint.setEutMultiplier(1.0);
            sterileMaint.setDiscoverySource("Star Technology Sterile Cleaning Maintenance Hatch Specification");
            tryAddTrait(list, seenIds, sterileMaint);

            CoreCatalogAddon distilledWater = new CoreCatalogAddon(
                    "start_core:distilled_water_coolant",
                    "gui.gtcalcboard.addon.distilled_water_coolant",
                    CoreCatalogAddon.Category.MULTIBLOCK_TRAIT,
                    "gui.gtcalcboard.addon.distilled_water_coolant.desc",
                    CompatGregtechCombustion.START_MCF
            );
            distilledWater.setEutMultiplier(1.2);
            distilledWater.setDiscoverySource("Star Technology MCF Distilled Water Cooling Boost (+20%)");
            tryAddTrait(list, seenIds, distilledWater);

            CoreCatalogAddon deionizedWater = new CoreCatalogAddon(
                    "start_core:deionized_water_coolant",
                    "gui.gtcalcboard.addon.deionized_water_coolant",
                    CoreCatalogAddon.Category.MULTIBLOCK_TRAIT,
                    "gui.gtcalcboard.addon.deionized_water_coolant.desc",
                    CompatGregtechCombustion.START_MCF
            );
            deionizedWater.setEutMultiplier(1.4);
            deionizedWater.setDiscoverySource("Star Technology MCF Deionized Water Cooling Boost (+40%)");
            tryAddTrait(list, seenIds, deionizedWater);

            CoreCatalogAddon t1Oxidizer = new CoreCatalogAddon(
                    "start_core:t1_oxidizer_boost",
                    "gui.gtcalcboard.addon.t1_oxidizer_boost",
                    CoreCatalogAddon.Category.MULTIBLOCK_TRAIT,
                    "gui.gtcalcboard.addon.t1_oxidizer_boost.desc",
                    CompatGregtechCombustion.START_T1_COMBUSTION
            );
            t1Oxidizer.setParallelMultiplier(2);
            t1Oxidizer.setEutMultiplier(5.0);
            t1Oxidizer.setDiscoverySource("Star Technology T1 Combustion Module WFNA Boost (5x EU/t, 2x fuel)");
            tryAddTrait(list, seenIds, t1Oxidizer);

            CoreCatalogAddon t2Oxidizer = new CoreCatalogAddon(
                    "start_core:t2_oxidizer_boost",
                    "gui.gtcalcboard.addon.t2_oxidizer_boost",
                    CoreCatalogAddon.Category.MULTIBLOCK_TRAIT,
                    "gui.gtcalcboard.addon.t2_oxidizer_boost.desc",
                    CompatGregtechCombustion.START_T2_COMBUSTION
            );
            t2Oxidizer.setParallelMultiplier(2);
            t2Oxidizer.setEutMultiplier(6.0);
            t2Oxidizer.setDiscoverySource("Star Technology T2 Combustion Module RFNA Boost (6x EU/t, 2x fuel)");
            tryAddTrait(list, seenIds, t2Oxidizer);

            CoreCatalogAddon t3Oxidizer = new CoreCatalogAddon(
                    "start_core:t3_oxidizer_boost",
                    "gui.gtcalcboard.addon.t3_oxidizer_boost",
                    CoreCatalogAddon.Category.MULTIBLOCK_TRAIT,
                    "gui.gtcalcboard.addon.t3_oxidizer_boost.desc",
                    CompatGregtechCombustion.START_T3_COMBUSTION
            );
            t3Oxidizer.setParallelMultiplier(2);
            t3Oxidizer.setEutMultiplier(4.0);
            t3Oxidizer.setDiscoverySource("Star Technology T3 Rocket Module O2F2 Boost (8A UV, 2x fuel)");
            tryAddTrait(list, seenIds, t3Oxidizer);

            CoreCatalogAddon t4Oxidizer = new CoreCatalogAddon(
                    "start_core:t4_oxidizer_boost",
                    "gui.gtcalcboard.addon.t4_oxidizer_boost",
                    CoreCatalogAddon.Category.MULTIBLOCK_TRAIT,
                    "gui.gtcalcboard.addon.t4_oxidizer_boost.desc",
                    CompatGregtechCombustion.START_T4_COMBUSTION
            );
            t4Oxidizer.setParallelMultiplier(2);
            t4Oxidizer.setEutMultiplier(6.0);
            t4Oxidizer.setDiscoverySource("Star Technology T4 Rocket Module FCSO Boost (12A UEV, 2x fuel)");
            tryAddTrait(list, seenIds, t4Oxidizer);
        }

        public static CoreCatalogAddon parseStarTMaintenanceHatch(ItemStack stack, ResourceLocation id) {
            if (id == null || !STAR_T_MAINTENANCE_IDS.contains(id)) return null;
            String path = id.getPath();
            String nameKey = "gui.gtcalcboard.addon." + path;
            String descKey = "gui.gtcalcboard.addon." + path + ".desc";
            CoreCatalogAddon addon = new CoreCatalogAddon(id.toString(), nameKey, CoreCatalogAddon.Category.MAINTENANCE, descKey, id);
            addon.setDurationMultiplier(1.0);
            addon.setEutMultiplier(1.0);
            addon.setDiscoverySource("Star Technology Maintenance Hatch Specification [" + id + "]");
            return addon;
        }

        private static boolean isAddonCandidate(ResourceLocation id) {
            if (id == null) return false;
            if (STAR_T_MAINTENANCE_IDS.contains(id)) return true;
            String[] tokens = id.getPath().toLowerCase(java.util.Locale.ROOT).split("[._/-]");
            for (String token : tokens) {
                if ("parallel".equals(token) || "reflector".equals(token) || "hatch".equals(token)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean containsAddonId(List<CoreCatalogAddon> list, String id) {
            if (id == null) return false;
            for (CoreCatalogAddon a : list) {
                if (a.getId().equals(id)) return true;
            }
            return false;
        }
    }

    /**
     * Node property keys and helpers for Star Technology Bacterial Hydrocarbon Harvester colony stats.
     */
    public static final class Bacteria {

        public static final int MIN_STAT = 1;
        public static final int MAX_STAT = 5;
        public static final int DEFAULT_STAT = 5;

        public static final CoreModelProps.Key<Integer> BACTERIA_PRODUCTION = CoreModelProps.register(
                CoreModelProps.Key.ofInt("start_bacteria_production", DEFAULT_STAT)
        );

        public static final CoreModelProps.Key<Integer> BACTERIA_METABOLISM = CoreModelProps.register(
                CoreModelProps.Key.ofInt("start_bacteria_metabolism", DEFAULT_STAT)
        );

        private Bacteria() {}

        public static int clampStat(int value) {
            return Math.max(MIN_STAT, Math.min(MAX_STAT, value));
        }

        public static int getProduction(CoreModelNode node) {
            if (node == null) return DEFAULT_STAT;
            Integer val = node.getProperties().get(BACTERIA_PRODUCTION);
            return val != null ? clampStat(val) : DEFAULT_STAT;
        }

        public static void setProduction(CoreModelNode node, int production) {
            if (node == null) return;
            node.getProperties().set(BACTERIA_PRODUCTION, clampStat(production));
        }

        public static int getMetabolism(CoreModelNode node) {
            if (node == null) return DEFAULT_STAT;
            Integer val = node.getProperties().get(BACTERIA_METABOLISM);
            return val != null ? clampStat(val) : DEFAULT_STAT;
        }

        public static void setMetabolism(CoreModelNode node, int metabolism) {
            if (node == null) return;
            node.getProperties().set(BACTERIA_METABOLISM, clampStat(metabolism));
        }
    }

    /**
     * Helper for Star Technology Hellforge and Fornax's Infernal Rotary Engine crucible heat and infernal parallel mechanics.
     */
    public static final class HellForge {

        public enum HeatingFluid {
            FLAMEWAKE_SOLVENT(
                    900,
                    ResourceLocation.tryParse("start_core:flamewake_solvent"),
                    ResourceLocation.tryParse("gtceu:flamewake_solvent"),
                    "Flamewake Solvent",
                    "🔥",
                    50,
                    0xFFFF9933
            ),
            CINDERBREW_SOLVENT(
                    1350,
                    ResourceLocation.tryParse("start_core:cinderbrew_solvent"),
                    ResourceLocation.tryParse("gtceu:cinderbrew_solvent"),
                    "Cinderbrew Solvent",
                    "🔥+",
                    10,
                    0xFFDD7208
            ),
            EMBERHEART_NECTAR(
                    1800,
                    ResourceLocation.tryParse("start_core:emberheart_nectar"),
                    ResourceLocation.tryParse("gtceu:emberheart_nectar"),
                    "Emberheart Nectar",
                    "🔥🔥",
                    75,
                    0xFFFF3C28
            ),
            COREFIRE_NECTAR(
                    2250,
                    ResourceLocation.tryParse("start_core:corefire_nectar"),
                    ResourceLocation.tryParse("gtceu:corefire_nectar"),
                    "Corefire Nectar",
                    "🔥🔥+",
                    15,
                    0xFFBA2312
            ),
            IGNIFEROUS_ELIXIR(
                    2700,
                    ResourceLocation.tryParse("start_core:igniferous_elixir"),
                    ResourceLocation.tryParse("gtceu:igniferous_elixir"),
                    "Igniferous Elixir",
                    "🔥🔥🔥",
                    100,
                    0xFFFF6E40
            ),
            INFERNUM_ELIXIR(
                    3150,
                    ResourceLocation.tryParse("start_core:infernum_elixir"),
                    ResourceLocation.tryParse("gtceu:infernum_elixir"),
                    "Infernum Elixir",
                    "🔥🔥🔥+",
                    20,
                    0xFFBE502F
            ),
            BLAZING_PHLOGISTON(
                    3600,
                    ResourceLocation.tryParse("start_core:blazing_phlogiston"),
                    ResourceLocation.tryParse("gtceu:blazing_phlogiston"),
                    "Blazing Phlogiston",
                    "🔥🔥🔥🔥",
                    125,
                    0xFFFF4500
            ),
            HELLFIRE_ESSENCE(
                    4050,
                    ResourceLocation.tryParse("start_core:hellfire_essence"),
                    ResourceLocation.tryParse("gtceu:hellfire_essence"),
                    "Hellfire Essence",
                    "🔥🔥🔥🔥+",
                    25,
                    0xFFCE3700
            );

            private final int maxTempMK;
            private final ResourceLocation primaryFluidId;
            private final ResourceLocation fallbackFluidId;
            private final String englishName;
            private final String formulaSymbol;
            private final int heatPerBucketMK;
            private final int color;

            HeatingFluid(int maxTempMK, ResourceLocation primaryFluidId, ResourceLocation fallbackFluidId,
                         String englishName, String formulaSymbol, int heatPerBucketMK, int color) {
                this.maxTempMK = maxTempMK;
                this.primaryFluidId = primaryFluidId;
                this.fallbackFluidId = fallbackFluidId;
                this.englishName = englishName;
                this.formulaSymbol = formulaSymbol;
                this.heatPerBucketMK = heatPerBucketMK;
                this.color = color;
            }

            public int maxTempMK() {
                return maxTempMK;
            }

            public ResourceLocation primaryFluidId() {
                return primaryFluidId;
            }

            public ResourceLocation fallbackFluidId() {
                return fallbackFluidId;
            }

            public String englishName() {
                return englishName;
            }

            public String formulaSymbol() {
                return formulaSymbol;
            }

            public int heatPerBucketMK() {
                return heatPerBucketMK;
            }

            public int color() {
                return color;
            }

            public String getDisplayName() {
                String localized = resolveFluidLocalizedName(primaryFluidId);
                if (localized != null) return localized;
                localized = resolveFluidLocalizedName(fallbackFluidId);
                if (localized != null) return localized;
                return englishName;
            }

            public String getShortChipLabel() {
                return String.format(Locale.ROOT, "%s %,dMK", formulaSymbol, maxTempMK);
            }
        }

        private static final List<HeatingFluid> ALL_FLUIDS = List.of(HeatingFluid.values());

        private static final Set<ResourceLocation> HELLFORGE_CATEGORIES = Set.of(
                Reflection.HELLFORGE_RECIPE_ID,
                Reflection.HELLFORGE_HEATING_RECIPE_ID,
                Reflection.HELLFORGE_START_RECIPE_ID,
                Reflection.HELLFORGE_START_HEATING_RECIPE_ID
        );

        private static final Set<ResourceLocation> HELLFORGE_MACHINES = Set.of(
                Reflection.HELLFORGE_START_MACHINE_ID,
                Reflection.HELLFORGE_GT_MACHINE_ID,
                Reflection.BOOSTED_HELLFORGE_START_MACHINE_ID,
                Reflection.BOOSTED_HELLFORGE_GT_MACHINE_ID
        );

        private static final Set<ResourceLocation> BOOSTED_HELLFORGE_MACHINES = Set.of(
                Reflection.BOOSTED_HELLFORGE_START_MACHINE_ID,
                Reflection.BOOSTED_HELLFORGE_GT_MACHINE_ID
        );

        static {
            registerBaselineCapabilities();
        }

        private HellForge() {}

        public static void registerBaselineCapabilities() {
            for (ResourceLocation id : HELLFORGE_MACHINES) {
                CoreCatalogMultiblocks.registerMultiblock(id);
                CoreCatalogMultiblocks.registerBatchModeMultiblock(id);
            }
            for (ResourceLocation id : BOOSTED_HELLFORGE_MACHINES) {
                CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(id);
            }
        }

        public static List<HeatingFluid> getAllHeatingFluids() {
            return ALL_FLUIDS;
        }

        public static boolean isHellForgeCategory(ResourceLocation categoryId) {
            return categoryId != null && HELLFORGE_CATEGORIES.contains(categoryId);
        }

        public static boolean isHellForgeMachine(ResourceLocation machineId) {
            return machineId != null && HELLFORGE_MACHINES.contains(machineId);
        }

        public static boolean isHellForge(CoreModelNode node) {
            if (node == null) return false;
            if (isHellForgeCategory(node.getRecipeCategoryId())) return true;
            if (isHellForgeMachine(node.getMachineIcon())) return true;
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (isHellForgeMachine(ws)) return true;
            }
            return false;
        }

        public static int getRequiredTemperature(CoreModelNode node) {
            if (node == null) return 0;
            int propTemp = node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE);
            if (propTemp > 0) return propTemp;
            return Math.max(0, node.getRecipeTemperature());
        }

        public static HeatingFluid getFluidForTemperature(int requiredTempMK) {
            for (HeatingFluid fluid : ALL_FLUIDS) {
                if (fluid.maxTempMK() >= requiredTempMK) {
                    return fluid;
                }
            }
            return HeatingFluid.HELLFIRE_ESSENCE;
        }

        public static HeatingFluid getSelectedFluid(CoreModelNode node) {
            int temp = getOperatingTemperature(node);
            return getFluidForTemperature(temp);
        }

        public static int normalizeTemperature(int tempMK) {
            if (tempMK <= 0) return HeatingFluid.FLAMEWAKE_SOLVENT.maxTempMK();
            return getFluidForTemperature(tempMK).maxTempMK();
        }

        public static int getOperatingTemperature(CoreModelNode node) {
            if (node == null) return HeatingFluid.FLAMEWAKE_SOLVENT.maxTempMK();
            int stored = node.getProperties().get(Properties.HELLFORGE_TEMP);
            if (stored > 0) {
                return normalizeTemperature(stored);
            }
            int req = getRequiredTemperature(node);
            return getFluidForTemperature(req).maxTempMK();
        }

        public static void setOperatingTemperature(CoreModelNode node, int tempMK) {
            if (node == null) return;
            int normalized = normalizeTemperature(tempMK);
            node.getProperties().set(Properties.HELLFORGE_TEMP, normalized);
            purgeLegacyCoilAddons(node);
            node.markOverclockDirty();
            node.markOperationalDirty();
        }

        public static void ensureDefaultHeat(CoreModelNode node) {
            if (!isHellForge(node)) return;
            purgeLegacyCoilAddons(node);
            int stored = node.getProperties().get(Properties.HELLFORGE_TEMP);
            int req = getRequiredTemperature(node);
            if (stored <= 0 && req > 0) {
                setOperatingTemperature(node, getFluidForTemperature(req).maxTempMK());
            }
        }

        public static void purgeLegacyCoilAddons(CoreModelNode node) {
            if (node == null || node.getAddons().isEmpty()) return;
            boolean removed = node.getAddons().removeIf(a -> a != null && a.getCategory() == CoreCatalogAddon.Category.COIL);
            if (removed) {
                node.markOverclockDirty();
                node.markOperationalDirty();
            }
        }

        public static void cycleTemperature(CoreModelNode node, int direction) {
            if (!isHellForge(node)) return;
            HeatingFluid current = getSelectedFluid(node);
            int idx = ALL_FLUIDS.indexOf(current);
            if (idx < 0) idx = 0;
            int nextIdx = (idx + direction) % ALL_FLUIDS.size();
            if (nextIdx < 0) nextIdx += ALL_FLUIDS.size();
            setOperatingTemperature(node, ALL_FLUIDS.get(nextIdx).maxTempMK());
        }

        public static int computeInfernalParallel(CoreModelNode node) {
            if (!isHellForge(node)) return 1;
            int reqTemp = getRequiredTemperature(node);
            if (reqTemp <= 0) return 1;
            int curTemp = getOperatingTemperature(node);
            return computeInfernalParallelForTemp(reqTemp, curTemp);
        }

        public static int computeInfernalParallelForTemp(int requiredTempMK, int operatingTempMK) {
            if (requiredTempMK <= 0) return 1;
            if (operatingTempMK < requiredTempMK) return 1;
            int tiersAbove = (operatingTempMK - requiredTempMK) / 450;
            int clampedTiers = Math.min(20, Math.max(0, tiersAbove));
            return 1 << clampedTiers;
        }

        public static int computeExcessTiers(int requiredTempMK, int operatingTempMK) {
            if (requiredTempMK <= 0 || operatingTempMK < requiredTempMK) return 0;
            return Math.max(0, (operatingTempMK - requiredTempMK) / 450);
        }

        private static String resolveFluidLocalizedName(ResourceLocation fluidId) {
            if (fluidId == null) return null;
            try {
                var reg = ForgeRegistries.FLUIDS;
                if (reg == null || reg.isEmpty()) return null;
                Fluid fluid = reg.getValue(fluidId);
                if (fluid == null) return null;
                FluidStack stack = new FluidStack(fluid, 1000);
                if (stack.isEmpty()) return null;
                String name = stack.getDisplayName().getString();
                if (name == null || name.isBlank() || name.startsWith("fluid.") || name.startsWith("block.")) {
                    return null;
                }
                return name.replaceAll("§[0-9a-fk-or]", "").trim();
            } catch (RuntimeException | LinkageError ignored) {
                return null;
            }
        }
    }

    /**
     * Node property keys for Star Technology machine configurations such as Threading helix assignments.
     */
    public static final class Properties {
        private Properties() {}

        public static final CoreModelProps.Key<Integer> HELLFORGE_TEMP = CoreModelProps.register(
                CoreModelProps.Key.ofInt("start_hellforge_temp", 0)
        );

        public static final CoreModelProps.Key<ThreadingConfig> THREADING_CONFIG = CoreModelProps.register(
                new CoreModelProps.Key<>(
                        "threading_config",
                        ThreadingConfig.class,
                        null,
                        (tag, cfg) -> {
                            if (cfg != null && cfg.isActive()) {
                                tag.putString("threading_config", cfg.toJson().toString());
                            }
                        },
                        tag -> {
                            ThreadingConfig cfg = new ThreadingConfig();
                            String jsonStr = tag.contains("threading_config") ? tag.getString("threading_config") : tag.getString("threadingJson");
                            if (jsonStr != null && !jsonStr.isEmpty()) {
                                try {
                                    JsonObject json = JsonParser.parseString(jsonStr).getAsJsonObject();
                                    cfg.fromJson(json);
                                } catch (Throwable ignored) {}
                            }
                            return cfg;
                        },
                        tag -> tag != null && (tag.contains("threading_config") || tag.contains("threadingJson"))
                )
        );
    }

    /**
     * Reflection bridge for Star Technology Core recipe modifiers, recipe types, and machine capabilities.
     */
    public static final class Reflection {

        public static final ResourceLocation BACTERIAL_HARVESTER_RECIPE_ID = ResourceLocation.tryParse("gtceu:bacterial_hydrocarbon_harvester");
        public static final ResourceLocation BACTERIAL_HARVESTER_START_MACHINE_ID = ResourceLocation.tryParse("start_core:bacterial_hydrocarbon_harvester");
        public static final ResourceLocation BACTERIAL_HARVESTER_GT_MACHINE_ID = ResourceLocation.tryParse("gtceu:bacterial_hydrocarbon_harvester");

        public static final ResourceLocation HELLFORGE_RECIPE_ID = ResourceLocation.tryParse("gtceu:hellforge");
        public static final ResourceLocation HELLFORGE_HEATING_RECIPE_ID = ResourceLocation.tryParse("gtceu:hellforge_heating");
        public static final ResourceLocation HELLFORGE_START_RECIPE_ID = ResourceLocation.tryParse("start_core:hellforge");
        public static final ResourceLocation HELLFORGE_START_HEATING_RECIPE_ID = ResourceLocation.tryParse("start_core:hellforge_heating");
        public static final ResourceLocation HELLFORGE_START_MACHINE_ID = ResourceLocation.tryParse("start_core:hellforge");
        public static final ResourceLocation HELLFORGE_GT_MACHINE_ID = ResourceLocation.tryParse("gtceu:hellforge");
        public static final ResourceLocation BOOSTED_HELLFORGE_START_MACHINE_ID = ResourceLocation.tryParse("start_core:fornaxs_infernal_rotary_engine");
        public static final ResourceLocation BOOSTED_HELLFORGE_GT_MACHINE_ID = ResourceLocation.tryParse("gtceu:fornaxs_infernal_rotary_engine");

        private static final Set<String> START_NAMESPACES = Set.of(
                "start_core", "gtceu_start", "start", "star_technology"
        );

        private static final Set<ResourceLocation> KNOWN_START_RECIPE_TYPES = Set.of(
                ResourceLocation.tryParse("gtceu:hellforge"),
                ResourceLocation.tryParse("gtceu:hellforge_heating"),
                ResourceLocation.tryParse("start_core:hellforge"),
                ResourceLocation.tryParse("start_core:hellforge_heating"),
                ResourceLocation.tryParse("gtceu:bacterial_hydrocarbon_harvester"),
                ResourceLocation.tryParse("gtceu:large_rotor_machine"),
                ResourceLocation.tryParse("gtceu:gate_construction"),
                ResourceLocation.tryParse("gtceu:stargate_component_assembly"),
                ResourceLocation.tryParse("gtceu:reflector_fusion_reactor"),
                ResourceLocation.tryParse("gtceu:bacterial_breeding_vat"),
                ResourceLocation.tryParse("gtceu:bacterial_runic_mutator"),
                ResourceLocation.tryParse("gtceu:abyssal_containment"),
                ResourceLocation.tryParse("gtceu:gcrop_mutator"),
                ResourceLocation.tryParse("gtceu:gcrop_breeder"),
                ResourceLocation.tryParse("gtceu:gcrop_harvester"),
                ResourceLocation.tryParse("gtceu:void_mesh"),
                ResourceLocation.tryParse("gtceu:void_gas_collector"),
                ResourceLocation.tryParse("gtceu:genome_gathering"),
                ResourceLocation.tryParse("gtceu:genome_mixing"),
                ResourceLocation.tryParse("gtceu:genome_separating"),
                ResourceLocation.tryParse("gtceu:genome_insertion"),
                ResourceLocation.tryParse("gtceu:vacuum_chemical_reaction_chamber")
        );

        private static final Map<Object, String> START_RECIPE_MODIFIER_NAMES;
        private static final Set<ResourceLocation> START_RECIPE_TYPE_IDS;
        private static final boolean STAR_T_LOADED;
        private static final Class<?> I_BULKING_CLASS;

        static {
            Map<Object, String> modNames = new IdentityHashMap<>();
            Class<?> startTModifiersCls = loadClassQuietly("com.startechnology.start_core.recipe.StarTRecipeModifiers");
            STAR_T_LOADED = startTModifiersCls != null;

            collectModifiers(startTModifiersCls, modNames);
            START_RECIPE_MODIFIER_NAMES = Collections.unmodifiableMap(modNames);
            I_BULKING_CLASS = loadClassQuietly("com.startechnology.start_core.machine.bulking.IBulking");

            Set<ResourceLocation> recipeTypes = new HashSet<>(KNOWN_START_RECIPE_TYPES);
            Class<?> recipeTypesCls = loadClassQuietly("com.startechnology.start_core.recipe.StarTRecipeTypes");
            collectRecipeTypeIds(recipeTypesCls, recipeTypes);
            START_RECIPE_TYPE_IDS = Collections.unmodifiableSet(recipeTypes);
        }

        private Reflection() {}

        public static boolean isStarTLoaded() {
            return STAR_T_LOADED;
        }

        public static boolean isStarTNamespace(String namespace) {
            if (namespace == null) return false;
            return START_NAMESPACES.contains(namespace.toLowerCase(Locale.ROOT));
        }

        public static boolean isStarTRecipeType(ResourceLocation categoryId) {
            if (categoryId == null) return false;
            if (isStarTNamespace(categoryId.getNamespace())) {
                return true;
            }
            return START_RECIPE_TYPE_IDS.contains(categoryId);
        }

        public static boolean isStarTMachine(ResourceLocation icon) {
            if (icon == null) return false;
            if (isStarTNamespace(icon.getNamespace())) {
                return true;
            }
            if (isBacterialHarvesterIcon(icon)) {
                return true;
            }
            return CoreCatalogMultiblocks.isThreadingMultiblock(icon);
        }

        public static boolean isBacterialHarvester(CoreModelNode node) {
            if (node == null) return false;
            if (BACTERIAL_HARVESTER_RECIPE_ID.equals(node.getRecipeCategoryId())) {
                return true;
            }
            return isBacterialHarvesterIcon(node.getMachineIcon());
        }

        public static boolean isBacterialHarvesterIcon(ResourceLocation icon) {
            if (icon == null) return false;
            return BACTERIAL_HARVESTER_START_MACHINE_ID.equals(icon) || BACTERIAL_HARVESTER_GT_MACHINE_ID.equals(icon);
        }

        public static boolean isBulkingMachineClass(Class<?> cls) {
            if (cls == null) return false;
            if (I_BULKING_CLASS != null && I_BULKING_CLASS.isAssignableFrom(cls)) {
                return true;
            }
            Class<?> current = cls;
            while (current != null && current != Object.class) {
                String name = current.getName();
                if ("com.startechnology.start_core.machine.bulking.BulkingMachine".equals(name)
                        || "com.startechnology.start_core.machine.bulking.BulkingCoiledMachine".equals(name)
                        || "com.startechnology.start_core.machine.bulking.BulkingThreadedMachine".equals(name)) {
                    return true;
                }
                for (Class<?> iface : current.getInterfaces()) {
                    if ("com.startechnology.start_core.machine.bulking.IBulking".equals(iface.getName())) {
                        return true;
                    }
                }
                current = current.getSuperclass();
            }
            return false;
        }

        public static String getRecipeModifierName(Object modifier) {
            if (modifier == null) return null;
            String name = START_RECIPE_MODIFIER_NAMES.get(modifier);
            if (name != null) return name;
            try {
                Method mGetId = findMethod(modifier.getClass(), "getId");
                if (mGetId != null) {
                    Object id = mGetId.invoke(modifier);
                    if (id != null) return id.toString().toUpperCase(Locale.ROOT);
                }
                Field idField = CompatGregtechReflection.findField(modifier.getClass(), "id");
                if (idField != null) {
                    idField.setAccessible(true);
                    Object id = idField.get(modifier);
                    if (id != null) return id.toString().toUpperCase(Locale.ROOT);
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static void collectRecipeTypeIds(Class<?> recipeTypesClass, Set<ResourceLocation> target) {
            if (recipeTypesClass == null) return;
            for (Field f : recipeTypesClass.getFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                try {
                    Object val = f.get(null);
                    if (val != null) {
                        ResourceLocation id = extractResourceLocation(val);
                        if (id != null) {
                            target.add(id);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }

        private static ResourceLocation extractResourceLocation(Object obj) {
            if (obj instanceof ResourceLocation rl) return rl;
            try {
                Field regNameField = CompatGregtechReflection.findField(obj.getClass(), "registryName");
                if (regNameField != null) {
                    regNameField.setAccessible(true);
                    Object id = regNameField.get(obj);
                    if (id instanceof ResourceLocation rl) return rl;
                }
                Method mGetId = findMethod(obj.getClass(), "getId");
                if (mGetId != null) {
                    Object id = mGetId.invoke(obj);
                    if (id instanceof ResourceLocation rl) return rl;
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static void collectModifiers(Class<?> modifiersClass, Map<Object, String> modNames) {
            if (modifiersClass == null) return;
            for (Field f : modifiersClass.getFields()) {
                registerStaticModifier(f, modNames);
            }
        }

        private static void registerStaticModifier(Field field, Map<Object, String> modNames) {
            if (!Modifier.isStatic(field.getModifiers())) return;
            try {
                Object mod = field.get(null);
                if (mod != null) {
                    modNames.put(mod, field.getName().toUpperCase(Locale.ROOT));
                }
            } catch (Throwable ignored) {}
        }

        private static Class<?> loadClassQuietly(String className) {
            try {
                return Class.forName(className);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static Method findMethod(Class<?> targetClass, String methodName) {
            if (targetClass == null || methodName == null) return null;
            Class<?> current = targetClass;
            while (current != null && current != Object.class) {
                try {
                    Method m = current.getDeclaredMethod(methodName);
                    m.setAccessible(true);
                    return m;
                } catch (NoSuchMethodException e) {
                    current = current.getSuperclass();
                } catch (Throwable ignored) {
                    break;
                }
            }
            return null;
        }

    }

    public static class Turbines {

        public static final ResourceLocation SUPREME_PLASMA_TURBINE_ID = ResourceLocation.tryParse("start_core:supreme_plasma_turbine");
        public static final ResourceLocation GTCEU_SUPREME_PLASMA_TURBINE_ID = ResourceLocation.tryParse("gtceu:supreme_plasma_turbine");
        public static final ResourceLocation NYINSANE_PLASMA_TURBINE_ID = ResourceLocation.tryParse("start_core:nyinsane_plasma_turbine");
        public static final ResourceLocation GTCEU_NYINSANE_PLASMA_TURBINE_ID = ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine");

        public static boolean isSptIcon(ResourceLocation icon) {
            return SUPREME_PLASMA_TURBINE_ID.equals(icon) || GTCEU_SUPREME_PLASMA_TURBINE_ID.equals(icon);
        }

        public static boolean isNptIcon(ResourceLocation icon) {
            return NYINSANE_PLASMA_TURBINE_ID.equals(icon) || GTCEU_NYINSANE_PLASMA_TURBINE_ID.equals(icon);
        }

        public static boolean isPlasmaTurbineIcon(ResourceLocation icon) {
            if (icon == null) return false;
            return isSptIcon(icon) || isNptIcon(icon);
        }

        public static boolean isStarTTurbine(CoreModelNode node) {
            if (node == null) return false;
            CompatGregtechTurbines.Plasma model = CompatGregtechTurbines.Plasma.getModel(node);
            if (model == CompatGregtechTurbines.Plasma.SPT || model == CompatGregtechTurbines.Plasma.NPT) {
                return true;
            }
            ResourceLocation icon = node.getMachineIcon();
            if (icon != null) {
                return isSptIcon(icon) || isNptIcon(icon);
            }
            return false;
        }

        public static boolean supportsBoost(CoreModelNode node) {
            if (node == null || !node.isTurbine()) return false;
            if (!CompatGregtechTurbines.Plasma.isPlasmaTurbine(node)) return false;
            CompatGregtechTurbines.Plasma model = CompatGregtechTurbines.Plasma.getModel(node);
            return model == CompatGregtechTurbines.Plasma.SPT || model == CompatGregtechTurbines.Plasma.NPT;
        }

        /**
         * Calculates the deterministic boost multiplier based on StarT Core BoostedPlasmaTurbine.java:
         * - SPT (Supreme):
         *     WS2 + SS-He3 (Active): 2.0x (+100%)
         *     WS2 Only (Passive): 1.25x (+25%)
         *     No WS2 (Unboosted): 0.9x (-10% penalty)
         * - NPT (Nyinsane):
         *     WS2 + BEC-Og (Active): 3.0x (+200%)
         *     WS2 Only (Passive): 1.50x (+50%)
         *     No WS2 (Unboosted): 0.8x (-20% penalty)
         */
        public static double getTurbineBoostMultiplier(CoreModelNode node) {
            if (!supportsBoost(node)) return 1.0;
            CompatGregtechTurbines.Plasma model = CompatGregtechTurbines.Plasma.getModel(node);
            boolean lub = Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.LUBRICANT_BOOST));
            boolean cool = Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.COOLANT_BOOST));

            if (model == CompatGregtechTurbines.Plasma.SPT) {
                if (lub && cool) return 2.0;
                if (lub) return 1.25;
                return 0.9;
            } else if (model == CompatGregtechTurbines.Plasma.NPT) {
                if (lub && cool) return 3.0;
                if (lub) return 1.50;
                return 0.8;
            }
            return 1.0;
        }

        public static void cycleTurbineBoost(CoreModelNode node, int direction) {
            if (!supportsBoost(node)) return;
            boolean lub = Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.LUBRICANT_BOOST));
            boolean cool = Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.COOLANT_BOOST));
            // 0: Unboosted (No WS2) -> 1: Passive (WS2) -> 2: Full (WS2 + Active)
            int cur = (lub && cool) ? 2 : (lub ? 1 : 0);
            int next = (cur + direction + 3) % 3;
            if (next == 1) {
                node.getProperties().set(CompatGregtech.Properties.LUBRICANT_BOOST, true);
                node.getProperties().set(CompatGregtech.Properties.COOLANT_BOOST, false);
            } else if (next == 2) {
                node.getProperties().set(CompatGregtech.Properties.LUBRICANT_BOOST, true);
                node.getProperties().set(CompatGregtech.Properties.COOLANT_BOOST, true);
            } else {
                node.getProperties().set(CompatGregtech.Properties.LUBRICANT_BOOST, false);
                node.getProperties().set(CompatGregtech.Properties.COOLANT_BOOST, false);
            }
            syncBoosterInputs(node);
        }

        public static final ResourceLocation TUNGSTEN_DISULFIDE = ResourceLocation.tryParse("gtceu:tungsten_disulfide");
        public static final ResourceLocation SUPERSTATE_HELIUM_3 = ResourceLocation.tryParse("gtceu:superstate_helium_3");
        public static final ResourceLocation BEC_OG = ResourceLocation.tryParse("gtceu:bec_og");

        private static final java.util.Set<ResourceLocation> STAR_T_BOOSTER_FLUIDS = java.util.Set.of(
                TUNGSTEN_DISULFIDE,
                SUPERSTATE_HELIUM_3,
                BEC_OG
        );

        public static boolean isBoosterFluid(com.gtceu.calcboard.CoreModelRecipe.Stack in) {
            if (in == null || !in.isFluid() || in.getId() == null) return false;
            return STAR_T_BOOSTER_FLUIDS.contains(in.getId());
        }

        public static double getBoosterRatePerSec(CoreModelNode node, ResourceLocation fluidId) {
            if (node == null || fluidId == null || !supportsBoost(node)) {
                return 0.0;
            }
            CompatGregtechTurbines.Plasma model = CompatGregtechTurbines.Plasma.getModel(node);
            boolean lub = Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.LUBRICANT_BOOST));
            boolean cool = Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.COOLANT_BOOST));

            if (model == CompatGregtechTurbines.Plasma.SPT) {
                if (lub && TUNGSTEN_DISULFIDE.equals(fluidId)) {
                    return 1000.0 / 3.6;
                }
                if (lub && cool && SUPERSTATE_HELIUM_3.equals(fluidId)) {
                    return 2500.0 / 3.6;
                }
            } else if (model == CompatGregtechTurbines.Plasma.NPT) {
                if (lub && TUNGSTEN_DISULFIDE.equals(fluidId)) {
                    return 2500.0 / 3.6;
                }
                if (lub && cool && BEC_OG.equals(fluidId)) {
                    return 800.0 / 3.6;
                }
            }
            return 0.0;
        }

        public static void removeBoosterInputs(CoreModelNode node) {
            if (node == null) return;
            node.getInputs().removeIf(Turbines::isBoosterFluid);
        }

        public static void syncBoosterInputs(CoreModelNode node) {
            if (node == null || !supportsBoost(node)) return;
            removeBoosterInputs(node);

            CompatGregtechTurbines.Plasma model = CompatGregtechTurbines.Plasma.getModel(node);
            boolean lub = Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.LUBRICANT_BOOST));
            boolean cool = Boolean.TRUE.equals(node.getProperties().get(CompatGregtech.Properties.COOLANT_BOOST));

            int parallel = Math.max(1, node.getTotalParallel());
            double durationSec = Math.max(0.05, node.getEffectiveDurationSeconds());

            if (model == CompatGregtechTurbines.Plasma.SPT) {
                if (lub) {
                    double perRecipeAmount = (1000.0 / 3.6) * durationSec / parallel;
                    node.getInputs().add(com.gtceu.calcboard.CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:tungsten_disulfide"), "Tungsten Disulfide", perRecipeAmount, 1.0));
                }
                if (lub && cool) {
                    double perRecipeAmount = (2500.0 / 3.6) * durationSec / parallel;
                    node.getInputs().add(com.gtceu.calcboard.CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:superstate_helium_3"), "Superstate Helium 3", perRecipeAmount, 1.0));
                }
            } else if (model == CompatGregtechTurbines.Plasma.NPT) {
                if (lub) {
                    double perRecipeAmount = (2500.0 / 3.6) * durationSec / parallel;
                    node.getInputs().add(com.gtceu.calcboard.CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:tungsten_disulfide"), "Tungsten Disulfide", perRecipeAmount, 1.0));
                }
                if (lub && cool) {
                    double perRecipeAmount = (800.0 / 3.6) * durationSec / parallel;
                    node.getInputs().add(com.gtceu.calcboard.CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:bec_og"), "Oganesson Stabilized BEC", perRecipeAmount, 1.0));
                }
            }
        }

        public static boolean isStarTTrait(CoreCatalogAddon addon) {
            if (addon == null || addon.getId() == null) return false;
            String id = addon.getId();
            return isSptTraitId(id) || isNptTraitId(id);
        }

        private static boolean isSptTraitId(String id) {
            return id.startsWith("start_core:spt_") || id.startsWith("gtceu:spt_");
        }

        private static boolean isNptTraitId(String id) {
            return id.startsWith("start_core:npt_") || id.startsWith("gtceu:npt_");
        }

        public static boolean isCompatibleStarTTrait(CoreModelNode node, CoreCatalogAddon addon) {
            if (node == null || addon == null || !isStarTTrait(addon)) {
                return false;
            }
            ResourceLocation icon = node.getMachineIcon();
            if (icon != null) {
                if (isSptIcon(icon)) {
                    return isSptTraitId(addon.getId());
                } else if (isNptIcon(icon)) {
                    return isNptTraitId(addon.getId());
                }
            }
            return false;
        }
    }

    /**
     * Encapsulates multiblock threading and helix configuration logic for CoreModelNode.
     */
    public static final class Threading {

        private Threading() {}

        public static ThreadingConfig getThreadingConfig(CoreModelNode node) {
            if (node == null) return new ThreadingConfig();
            ThreadingConfig cfg = node.getProperties().get(Properties.THREADING_CONFIG);
            if (cfg == null) {
                cfg = new ThreadingConfig();
                node.getProperties().set(Properties.THREADING_CONFIG, cfg);
            }
            int max = node.getMachineIcon() != null ? CoreCatalogMultiblocks.getMaxHelixCount(node.getMachineIcon()) : 0;
            if (max > 0 && cfg.getMaxHelixCapacity() <= 0) {
                cfg.setMaxHelixCapacity(max);
            }
            return cfg;
        }

        public static ThreadingConfig getOrCreateThreadingConfig(CoreModelNode node) {
            return getThreadingConfig(node);
        }

        public static void setThreadingConfig(CoreModelNode node, ThreadingConfig cfg) {
            if (node == null) return;
            node.getProperties().set(Properties.THREADING_CONFIG, cfg);
        }

        public static boolean isThreadingAvailable(CoreModelNode node) {
            if (node == null) return false;
            return CoreCatalogMultiblocks.getMaxHelixCount(node) > 0;
        }

        public static boolean isExplicitThreadingMachine(CoreModelNode node) {
            if (node == null) return false;
            ResourceLocation icon = node.getMachineIcon();
            return icon != null && CoreCatalogMultiblocks.isThreadingMultiblock(icon);
        }

        public static boolean hasThreading(CoreModelNode node) {
            if (node == null) return false;
            if (isExplicitThreadingMachine(node)) return true;
            ThreadingConfig cfg = node.getProperties().get(Properties.THREADING_CONFIG);
            return cfg != null && cfg.isActive();
        }

        public static void setThreadingActive(CoreModelNode node, boolean active) {
            if (node == null) return;
            if (active) {
                getThreadingConfig(node).setActive(true);
                for (ResourceLocation ws : node.getAvailableWorkstations()) {
                    if (ws != null && CoreCatalogMultiblocks.isThreadingMultiblock(ws)) {
                        node.setMachineIcon(ws);
                        break;
                    }
                }
            } else {
                ThreadingConfig cfg = node.getProperties().get(Properties.THREADING_CONFIG);
                if (cfg != null) {
                    cfg.reset();
                    cfg.setActive(false);
                }
                node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.THREADING);
                ResourceLocation icon = node.getMachineIcon();
                if (icon != null && CoreCatalogMultiblocks.isThreadingMultiblock(icon)) {
                    ResourceLocation mbWs = node.getMultiblockWorkstation();
                    if (mbWs != null && !CoreCatalogMultiblocks.isThreadingMultiblock(mbWs)) {
                        node.setMachineIcon(mbWs);
                    }
                }
            }
        }
    }

    /**
     * Configuration model for Star Technology threading helices and stats assignment on multiblock nodes.
     */
    public static class ThreadingConfig {
        private final Map<CoreModelTypes.ThreadingHelix, Integer> helixCounts = new EnumMap<>(CoreModelTypes.ThreadingHelix.class);
        private int maxHelixCapacity = 0;
        private int assignedSpeed = 0;
        private int assignedEfficiency = 0;
        private int assignedParallels = 0;
        private int assignedThreading = 0;

        public ThreadingConfig() {
        }

        public int getMaxHelixCapacity() {
            return maxHelixCapacity;
        }

        public void setMaxHelixCapacity(int maxHelixCapacity) {
            this.maxHelixCapacity = Math.max(0, maxHelixCapacity);
        }

        public int getTotalHelixCount() {
            int sum = 0;
            for (int c : helixCounts.values()) {
                sum += c;
            }
            return sum;
        }

        public int getHelixCount(CoreModelTypes.ThreadingHelix helix) {
            return helixCounts.getOrDefault(helix, 0);
        }

        public void setHelixCount(CoreModelTypes.ThreadingHelix helix, int count) {
            if (count <= 0) {
                helixCounts.remove(helix);
            } else {
                helixCounts.put(helix, count);
            }
            clampAssignments();
        }

        public void addHelixCount(CoreModelTypes.ThreadingHelix helix, int delta) {
            int current = getHelixCount(helix);
            if (delta > 0 && maxHelixCapacity > 0) {
                int total = getTotalHelixCount();
                int allowed = Math.min(delta, maxHelixCapacity - total);
                if (allowed <= 0) return;
                setHelixCount(helix, current + allowed);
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

        public int getBaseGeneral() {
            int total = 0;
            for (Map.Entry<CoreModelTypes.ThreadingHelix, Integer> entry : helixCounts.entrySet()) {
                total += entry.getKey().getGeneral() * entry.getValue();
            }
            return total;
        }

        public int getBaseSpeed() {
            int total = 0;
            for (Map.Entry<CoreModelTypes.ThreadingHelix, Integer> entry : helixCounts.entrySet()) {
                total += entry.getKey().getSpeed() * entry.getValue();
            }
            return total;
        }

        public int getBaseEfficiency() {
            int total = 0;
            for (Map.Entry<CoreModelTypes.ThreadingHelix, Integer> entry : helixCounts.entrySet()) {
                total += entry.getKey().getEfficiency() * entry.getValue();
            }
            return total;
        }

        public int getBaseParallels() {
            int total = 0;
            for (Map.Entry<CoreModelTypes.ThreadingHelix, Integer> entry : helixCounts.entrySet()) {
                total += entry.getKey().getParallels() * entry.getValue();
            }
            return total;
        }

        public int getBaseThreading() {
            int total = 0;
            for (Map.Entry<CoreModelTypes.ThreadingHelix, Integer> entry : helixCounts.entrySet()) {
                total += entry.getKey().getThreading() * entry.getValue();
            }
            return total;
        }

        public int getTotalAssignedGeneral() {
            return assignedSpeed + assignedEfficiency + assignedParallels + assignedThreading;
        }

        public int getRemainingGeneral() {
            return Math.max(0, getBaseGeneral() - getTotalAssignedGeneral());
        }

        public int getTotalSpeed() {
            return getBaseSpeed() + assignedSpeed;
        }

        public int getTotalEfficiency() {
            return getBaseEfficiency() + assignedEfficiency;
        }

        public int getTotalParallels() {
            return getBaseParallels() + assignedParallels;
        }

        public int getTotalThreading() {
            return getBaseThreading() + assignedThreading;
        }

        private void clampAssignments() {
            int maxGen = getBaseGeneral();
            int currentAssigned = getTotalAssignedGeneral();
            if (currentAssigned > maxGen && currentAssigned > 0) {
                int over = currentAssigned - maxGen;
                if (assignedThreading >= over) {
                    assignedThreading -= over;
                } else {
                    over -= assignedThreading;
                    assignedThreading = 0;
                    if (assignedParallels >= over) {
                        assignedParallels -= over;
                    } else {
                        over -= assignedParallels;
                        assignedParallels = 0;
                        if (assignedEfficiency >= over) {
                            assignedEfficiency -= over;
                        } else {
                            over -= assignedEfficiency;
                            assignedEfficiency = 0;
                            assignedSpeed = Math.max(0, assignedSpeed - over);
                        }
                    }
                }
            }
        }

        public double calculateDurationMultiplier() {
            int totalSpeed = getTotalSpeed();
            if (totalSpeed <= 0) return 1.0;
            double points = (double) totalSpeed / 100.0;
            double n = (-1.0 + Math.sqrt(1.0 + 8.0 * points)) / 2.0;
            return Math.pow(0.5, n);
        }

        public double calculateEnergyMultiplier() {
            int totalEfficiency = getTotalEfficiency();
            if (totalEfficiency <= 0) return 1.0;
            return 30.0 / (30.0 + totalEfficiency);
        }

        public int getEffectiveParallels() {
            int totalParallels = getTotalParallels();
            return 1 + (totalParallels / 20);
        }

        public int getEffectiveThreads() {
            int totalThreading = getTotalThreading();
            return 1 + (totalThreading / 5);
        }

        public double getFinalDurationMultiplier() {
            return calculateDurationMultiplier() * Math.sqrt(getEffectiveParallels());
        }

        public double getFinalPowerMultiplier() {
            return calculateEnergyMultiplier();
        }

        private boolean active = false;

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

        public ThreadingConfig copy() {
            ThreadingConfig copy = new ThreadingConfig();
            copy.helixCounts.putAll(this.helixCounts);
            copy.assignedSpeed = this.assignedSpeed;
            copy.assignedEfficiency = this.assignedEfficiency;
            copy.assignedParallels = this.assignedParallels;
            copy.assignedThreading = this.assignedThreading;
            copy.active = this.active;
            return copy;
        }

        public JsonObject toJson() {
            JsonObject json = new JsonObject();
            if (active) json.addProperty("active", true);
            if (!helixCounts.isEmpty()) {
                JsonObject counts = new JsonObject();
                for (Map.Entry<CoreModelTypes.ThreadingHelix, Integer> entry : helixCounts.entrySet()) {
                    counts.addProperty(entry.getKey().name(), entry.getValue());
                }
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
                readHelixesFromJson(json.getAsJsonObject("helixes"));
            }
            if (json.has("speed")) assignedSpeed = json.get("speed").getAsInt();
            if (json.has("efficiency")) assignedEfficiency = json.get("efficiency").getAsInt();
            if (json.has("parallels")) assignedParallels = json.get("parallels").getAsInt();
            if (json.has("threading")) assignedThreading = json.get("threading").getAsInt();
            clampAssignments();
        }

        private void readHelixesFromJson(JsonObject counts) {
            for (String key : counts.keySet()) {
                readSingleHelixFromJson(counts, key);
            }
        }

        private void readSingleHelixFromJson(JsonObject counts, String key) {
            CoreModelTypes.ThreadingHelix helix = CoreModelTypes.ThreadingHelix.fromId(key);
            if (helix == null) return;
            int c = counts.get(key).getAsInt();
            if (c > 0) {
                helixCounts.put(helix, c);
            }
        }
    }

    /**
     * Dynamic port projection provider for Star Technology machines, scaling Bacterial Hydrocarbon Harvester
     * input and output ports according to colony production and metabolism stats.
     */
    public static final class Ports implements CoreMods.PortProjection {

        private static final Ports INSTANCE = new Ports();

        private static final ResourceLocation SUGAR_ID = ResourceLocation.tryParse("minecraft:sugar");
        private static final ResourceLocation BIOMASS_ID = ResourceLocation.tryParse("gtceu:biomass");

        private Ports() {}

        public static Ports getInstance() {
            return INSTANCE;
        }

        public static boolean isBacterialHarvester(CoreModelNode node) {
            return com.gtceu.calcboard.CompatStarTech.Reflection.isBacterialHarvester(node);
        }

        @Override
        public List<CoreModelPorts.Projected> projectInputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (!isBacterialHarvester(node)) {
                return CompatGregtech.Ports.getInstance().projectInputPorts(node, baseSpec);
            }

            List<CoreModelRecipe.Stack> source = resolveBaseInputs(node, baseSpec);
            if (source.isEmpty()) return Collections.emptyList();

            int metabolism = Bacteria.getMetabolism(node);
            List<CoreModelPorts.Projected> projected = new ArrayList<>(source.size());

            for (int i = 0; i < source.size(); i++) {
                CoreModelRecipe.Stack original = source.get(i);
                CoreModelRecipe.Stack scaled = scaleHarvesterInput(original, metabolism);
                projected.add(CoreModelPorts.Projected.ofCore(scaled, i));
            }

            return Collections.unmodifiableList(projected);
        }

        @Override
        public List<CoreModelPorts.Projected> projectOutputPorts(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (!isBacterialHarvester(node)) {
                return CompatGregtech.Ports.getInstance().projectOutputPorts(node, baseSpec);
            }

            List<CoreModelRecipe.Stack> source = resolveBaseOutputs(node, baseSpec);
            if (source.isEmpty()) return Collections.emptyList();

            int production = Bacteria.getProduction(node);
            List<CoreModelPorts.Projected> projected = new ArrayList<>(source.size());

            for (int i = 0; i < source.size(); i++) {
                CoreModelRecipe.Stack original = source.get(i);
                CoreModelRecipe.Stack scaled = scaleHarvesterOutput(original, production);
                projected.add(CoreModelPorts.Projected.ofCore(scaled, i));
            }

            return Collections.unmodifiableList(projected);
        }

        private static List<CoreModelRecipe.Stack> resolveBaseInputs(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (baseSpec != null && baseSpec.baseInputs() != null && !baseSpec.baseInputs().isEmpty()) {
                return baseSpec.baseInputs();
            }
            return node != null ? node.getInputs() : Collections.emptyList();
        }

        private static List<CoreModelRecipe.Stack> resolveBaseOutputs(CoreModelNode node, CoreModelRecipe.Spec baseSpec) {
            if (baseSpec != null && baseSpec.baseOutputs() != null && !baseSpec.baseOutputs().isEmpty()) {
                return baseSpec.baseOutputs();
            }
            return node != null ? node.getOutputs() : Collections.emptyList();
        }

        private static CoreModelRecipe.Stack scaleHarvesterInput(CoreModelRecipe.Stack original, int metabolism) {
            if (original == null) return null;

            if (isSugar(original)) {
                return original.withAmount(1 << metabolism);
            }
            if (isBiomass(original)) {
                return original.withAmount(100 << metabolism);
            }
            return original.copy();
        }

        private static CoreModelRecipe.Stack scaleHarvesterOutput(CoreModelRecipe.Stack original, int production) {
            if (original == null) return null;
            double baseUnit = original.getAmount() / 5.0;
            return original.withAmount(baseUnit * production);
        }

        private static boolean isSugar(CoreModelRecipe.Stack stack) {
            if (stack == null || stack.getType() != CoreModelRecipe.Stack.Type.ITEM) return false;
            ResourceLocation id = stack.getId();
            return id != null && id.equals(SUGAR_ID);
        }

        private static boolean isBiomass(CoreModelRecipe.Stack stack) {
            if (stack == null || stack.getType() != CoreModelRecipe.Stack.Type.FLUID) return false;
            ResourceLocation id = stack.getId();
            return id != null && id.equals(BIOMASS_ID);
        }
    }
}
