package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Generic fallback compatibility adapter for Vanilla Minecraft and non-specialized mods.
 */
public class CompatVanilla implements CoreMods.Adapter {

    private static final Set<Class<? extends CoreMods.Extension>> SUPPORTED_EXTENSIONS = Set.of(
            CoreMods.EnergySimulation.class
    );

    @Override
    public Set<Class<? extends CoreMods.Extension>> getSupportedExtensions() {
        return SUPPORTED_EXTENSIONS;
    }

    @Override
    public String getModId() {
        return "minecraft";
    }

    @Override
    public int getPriority() {
        return 0;
    }

    @Override
    public boolean isGenericFallback() {
        return true;
    }

    @Override
    public boolean isLoaded() {
        return true;
    }

    private static final Set<String> VANILLA_CATEGORIES = Set.of(
            "crafting", "smelting", "blasting", "smoking", "campfire_cooking",
            "stonecutting", "smithing", "brewing", "composting", "anvil"
    );

    @Override
    public boolean handlesCategory(ResourceLocation categoryId) {
        if (categoryId == null) return false;
        String ns = categoryId.getNamespace().toLowerCase(Locale.ROOT);
        String path = categoryId.getPath().toLowerCase(Locale.ROOT);
        return ns.equals("minecraft") || VANILLA_CATEGORIES.contains(path);
    }

    @Override
    public boolean handlesNode(CoreModelNode node) {
        return true;
    }

    @Override
    public CoreModelTypes.Energy getEnergyType(CoreModelNode node) {
        return CoreModelTypes.Energy.NONE;
    }

    @Override
    public double computeSingleMachinePower(CoreModelNode node) {
        return 0.0;
    }

    @Override
    public int computeEffectiveParallel(CoreModelNode node) {
        return node != null ? Math.max(1, node.getParallel()) : 1;
    }

    @Override
    public CoreModelTypes.Overclock.OverclockResult computeOverclock(CoreModelNode node, CoreModelTypes.Voltage targetTier, boolean isGenerator) {
        if (isGenerator) {
            return new CoreModelTypes.Overclock.OverclockResult(node.getBaseDurationTicks(), node.getBaseEUt(), 1.0, 0);
        }
        return node.getOverclockMode().calculate(node.getBaseDurationTicks(), node.getBaseEUt(), node.getTierDelta());
    }

    @Override
    public String formatEnergyStats(CoreModelNode node, CoreModelTypes.PowerDisplay displayMode) {
        return Component.translatable("gui.gtcalcboard.energy_passive_stat").getString();
    }

    @Override
    public List<Component> buildEnergyTooltip(CoreModelNode node) {
        List<Component> tooltipLines = new ArrayList<>();
        tooltipLines.add(Component.literal("§a~ " + Component.translatable("gui.gtcalcboard.energy_passive_stat").getString()));
        tooltipLines.add(Component.literal(String.format(Locale.ROOT, "§7Duration: §f%.2fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
        return tooltipLines;
    }
}
