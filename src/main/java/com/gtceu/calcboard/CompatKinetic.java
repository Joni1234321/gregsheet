package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Base adapter for Create-style kinetic (SU) machines: RPM-based speed, SU formatting and tooltips. */
public abstract class CompatKinetic implements CoreMods.Adapter {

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
            int baseGenRpm = node.getProperties().get(CompatCreate.Properties.BASE_GENERATOR_RPM);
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
        lines.add(Component.literal(String.format(Locale.ROOT, "§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
        if (isFanProcessingRecipe(node)) {
            lines.add(Component.translatable("gui.gtcalcboard.tooltip.fan_fixed_duration_hint"));
        }
        return lines;
    }
}
