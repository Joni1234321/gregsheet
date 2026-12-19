package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Registers the built-in mod adapters. Loaded by name at run time. */
public final class Compat {

    private Compat() {}

    public static void registerBuiltinAdapters() {
        CoreMods.register(new CompatSteam());     // Priority 110
        CoreMods.register(new CompatStarTech());  // Priority 105
        CoreMods.register(new CompatNewAge());    // Priority 105
        CoreMods.register(new CompatThermal());   // Priority 100
        CoreMods.register(new CompatGregtech());  // Priority 100
        CoreMods.register(new CompatDiesel());    // Priority 95
        CoreMods.register(new CompatCreate());    // Priority 90
        Vanilla vanilla = new Vanilla();
        CoreMods.register(vanilla);               // Priority 0
        CoreMods.setFallbackAdapter(vanilla);
    }

    /** Whether one of the mods is loaded, or with orDev also in a dev run. Tests have no mod list and count as loaded. */
    static boolean anyModLoaded(boolean orDev, String... modIds) {
        try {
            net.minecraftforge.fml.ModList list = net.minecraftforge.fml.ModList.get();
            if (list == null) return true;
            for (String id : modIds) {
                if (list.isLoaded(id)) return true;
            }
            return orDev && !net.minecraftforge.fml.loading.FMLLoader.isProduction();
        } catch (Throwable t) {
            return true;
        }
    }

    /** Reads an EMI recipe's category. Its own class, so EMI classes load only when it is used. */
    static final class EmiCategory {
        static ResourceLocation of(Object emiRecipe) {
            if (emiRecipe instanceof dev.emi.emi.api.recipe.EmiRecipe recipe && recipe.getCategory() != null) {
                return recipe.getCategory().getId();
            }
            return null;
        }
    }

    public static final class Categories {

        private Categories() {}

        /** Generator categories whose path does not end in _generator, _turbine or _dynamo. */
        private static final Set<ResourceLocation> OTHER_GENERATOR_CATEGORIES = Set.of(
                ResourceLocation.tryParse("thermal:stirling_fuel"),
                ResourceLocation.tryParse("thermal:compression_fuel"),
                ResourceLocation.tryParse("thermal:magmatic_fuel"),
                ResourceLocation.tryParse("thermal:numismatic_fuel"),
                ResourceLocation.tryParse("thermal:lapidary_fuel"),
                ResourceLocation.tryParse("thermal:disenchantment_fuel"),
                ResourceLocation.tryParse("thermal:gourmand_fuel"),
                ResourceLocation.tryParse("createdieselgenerators:diesel_engine"),
                ResourceLocation.tryParse("createdieselgenerators:large_diesel_engine"),
                ResourceLocation.tryParse("create_new_age:generator_coil"),
                ResourceLocation.tryParse("create_new_age:motor"),
                ResourceLocation.tryParse("gtcalcboard:kinetic_generation")
        );

        private static final Set<ResourceLocation> KINETIC_SEARCH_IDS = Set.of(
                ResourceLocation.tryParse("create:stress_units"),
                ResourceLocation.tryParse("create:cogwheel"),
                ResourceLocation.tryParse("create:large_cogwheel"),
                ResourceLocation.tryParse("create:shaft")
        );

        public static boolean isGeneratorOrBoilerCategory(ResourceLocation categoryId) {
            if (CompatGregtechPower.Boilers.isBoilerCategory(categoryId)) return true;
            if (categoryId == null) return false;
            if (OTHER_GENERATOR_CATEGORIES.contains(categoryId)) return true;
            String path = categoryId.getPath();
            return path.endsWith("_generator") || path.equals("generator")
                    || path.endsWith("_turbine") || path.equals("turbine")
                    || path.endsWith("_dynamo") || path.equals("dynamo");
        }

        public static boolean isKineticUnitOrGear(ResourceLocation id) {
            return id != null && KINETIC_SEARCH_IDS.contains(id);
        }
    }

    /** Fallback adapter for vanilla Minecraft and mods without their own adapter. */
    public static class Vanilla implements CoreMods.Adapter {

        private static final Set<String> VANILLA_CATEGORIES = Set.of(
                "crafting", "smelting", "blasting", "smoking", "campfire_cooking",
                "stonecutting", "smithing", "brewing", "composting", "anvil"
        );

        @Override
        public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
            return Set.of(CoreMods.EnergySimulation.class);
        }

        @Override public String getModId() { return "minecraft"; }
        @Override public int getPriority() { return 0; }
        @Override public boolean isGenericFallback() { return true; }
        @Override public boolean isLoaded() { return true; }
        @Override public boolean handlesNode(CoreModelNode node) { return true; }
        @Override public CoreModelTypes.Energy getEnergyType(CoreModelNode node) { return CoreModelTypes.Energy.NONE; }
        @Override public double computeSingleMachinePower(CoreModelNode node) { return 0.0; }

        @Override
        public boolean handlesCategory(ResourceLocation categoryId) {
            if (categoryId == null) return false;
            return categoryId.getNamespace().toLowerCase(Locale.ROOT).equals("minecraft")
                    || VANILLA_CATEGORIES.contains(categoryId.getPath().toLowerCase(Locale.ROOT));
        }

        @Override
        public int computeEffectiveParallel(CoreModelNode node) {
            return node != null ? Math.max(1, node.getParallel()) : 1;
        }

        @Override
        public String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
            return Component.translatable("gui.gtcalcboard.energy_passive_stat").getString();
        }

        @Override
        public List<Component> buildEnergyTooltip(CoreModelNode node) {
            return List.of(
                    Component.literal("§a~ " + Component.translatable("gui.gtcalcboard.energy_passive_stat").getString()),
                    Component.literal(String.format(Locale.ROOT, "§7Duration: §f%.2fs §7(§f%,.4f cycles/s§7)", node.role.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
        }
    }

    /** Base adapter for Create-style kinetic (SU) machines: RPM-based speed, SU formatting and tooltips. */
    public abstract static class KineticAdapter implements CoreMods.Adapter {

        private static final Set<String> FAN_PROCESSING_PATHS = Set.of("splashing", "washing", "haunting", "smoking", "blasting");
        private static final Set<String> FAN_ICON_PATHS = Set.of("encased_fan", "fan");

        @Override
        public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
            return Set.of(CoreMods.EnergySimulation.class);
        }

        public static boolean isFanProcessingRecipe(CoreModelNode node) {
            if (node == null) return false;
            ResourceLocation catId = node.getRecipeCategoryId();
            ResourceLocation icon = node.getMachineIcon();
            return (catId != null && FAN_PROCESSING_PATHS.contains(catId.getPath().toLowerCase(Locale.ROOT)))
                    || (icon != null && FAN_ICON_PATHS.contains(icon.getPath().toLowerCase(Locale.ROOT)));
        }

        @Override
        public CoreModelTypes.Energy getEnergyType(CoreModelNode node) {
            return CoreModelTypes.Energy.KINETIC_SU;
        }

        @Override
        public double computeSingleMachinePower(CoreModelNode node) {
            return node == null ? 0.0 : node.getOverclockResult().eut();
        }

        @Override
        public int computeEffectiveParallel(CoreModelNode node) {
            return node != null ? Math.max(1, node.getParallel()) : 1;
        }

        @Override
        public CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
            int rpm = node.getRpm();
            double baseDuration = node.getBaseDurationTicks();
            double basePower = node.getBaseEUt();
            double speedFactor = Math.max(0.01, rpm / 32.0);

            double durationTicks;
            double batchesPerTick = 1.0;
            if (isGenerator || isFanProcessingRecipe(node)) {
                durationTicks = Math.max(1.0, baseDuration);
            } else {
                double rawDuration = baseDuration / speedFactor;
                durationTicks = Math.max(1.0, rawDuration);
                if (rawDuration < 1.0 && rawDuration > 0.0) batchesPerTick = 1.0 / rawDuration;
            }

            double effectivePower = basePower * speedFactor;
            if (isGenerator) {
                int baseGenRpm = node.properties.get(CompatCreate.Properties.BASE_GENERATOR_RPM);
                effectivePower = baseGenRpm > 0 && rpm > 0 ? basePower * ((double) rpm / baseGenRpm) : basePower;
            }
            return new CoreModelTypes.Overclock.OverclockResult(durationTicks, effectivePower, batchesPerTick, 0);
        }

        @Override
        public String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
            if (node == null) return "";
            return String.format(Locale.ROOT, node.isGenerator() ? "§6+%,.0f SU" : "§e%,.0f SU", node.getEffectiveTotalEUt());
        }

        @Override
        public List<Component> buildEnergyTooltip(CoreModelNode node) {
            List<Component> lines = new ArrayList<>();
            if (node == null) return lines;
            double totSU = node.getEffectiveTotalEUt();
            if (node.isGenerator()) {
                lines.add(Component.literal("§6⚙ " + Component.translatable("gui.gtcalcboard.total_gen").getString()));
                lines.add(Component.literal(String.format(Locale.ROOT, "§7Total Capacity: §6+%,.0f SU", totSU)));
            } else {
                lines.add(Component.literal("§e⚙ " + Component.translatable("gui.gtcalcboard.total_power").getString()));
                lines.add(Component.literal(String.format(Locale.ROOT, "§7Total Stress Impact: §e%,.0f SU", totSU)));
            }
            lines.add(Component.literal(String.format(Locale.ROOT, "§7Rotation Speed: §6%d RPM", node.getRpm())));
            lines.add(Component.literal(String.format(Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.role.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
            if (isFanProcessingRecipe(node)) {
                lines.add(Component.translatable("gui.gtcalcboard.tooltip.fan_fixed_duration_hint"));
            }
            return lines;
        }
    }
}
