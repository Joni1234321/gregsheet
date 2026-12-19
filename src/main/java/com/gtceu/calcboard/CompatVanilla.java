package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Fallback adapter for vanilla Minecraft and mods without their own adapter. */
public class CompatVanilla implements CoreMods.Adapter {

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
                Component.literal(String.format(Locale.ROOT, "§7Duration: §f%.2fs §7(§f%,.4f cycles/s§7)", node.getEffectiveDurationSeconds(), node.getEffectiveCyclesPerSecond())));
    }
}
