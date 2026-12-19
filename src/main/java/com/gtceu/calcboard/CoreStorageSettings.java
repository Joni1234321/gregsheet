package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * User preferences and display settings for the Calculator Board. {@link CoreStorage} reads and writes the fields.
 */
public class CoreStorageSettings {

    boolean hasSeenWelcomePrompt = false;
    CoreModelTypes.PowerDisplay powerDisplayMode = CoreModelTypes.PowerDisplay.EUT;
    CoreModelTypes.FluidUnit fluidUnitMode = CoreModelTypes.FluidUnit.AUTO;
    CoreModelTypes.RateUnit timeUnit = CoreModelTypes.RateUnit.PER_SECOND;
    boolean pauseGameInSingleplayer = false;
    boolean summaryOverlayCollapsed = false;
    boolean hotkeyHudExpanded = true;
    boolean favoritesDockExpanded = true;
    CoreModelTypes.GuiScale boardGuiScale = CoreModelTypes.GuiScale.AUTO;
    CoreModelTypes.ToolbarMode toolbarDisplayMode = CoreModelTypes.ToolbarMode.AUTO;
    boolean addonCatalogListView = false;

    boolean showGuideButton = true;
    boolean showTutorialButton = true;
    boolean showTimeUnitButton = true;
    boolean showFluidUnitButton = true;
    boolean showMultiblockBomButton = true;
    boolean showHotkeyHud = true;
    CoreModelTypes.WireAnimation wireAnimationMode = CoreModelTypes.WireAnimation.RATE_MODULATED;
    int maxHarmonizeScale = 16;
    double harmonizeSurplusTolerance = 0.02;
    boolean gridSnapEnabled = false;
    int gridSnapSize = 16;
    boolean showDebugInfo = false;
    boolean autoRatioFractionalDefault = false;
    boolean preserveFractionalAnchor = true;
    /** Kept as one set for good: the page list screen holds on to it. */
    final Set<String> collapsedFolders = new LinkedHashSet<>();

    public void resetToDefault() {
        // A fresh instance writes every field (and no collapsed folders), so reading it back restores all defaults.
        CompoundTag defaults = new CompoundTag();
        new CoreStorageSettings().serializeNBT(defaults);
        deserializeNBT(defaults);
    }

    public void serializeNBT(CompoundTag tag) {
        tag.putBoolean("hasSeenWelcomePrompt", hasSeenWelcomePrompt);
        tag.putString("powerDisplayMode", powerDisplayMode.name());
        tag.putString("fluidUnitMode", fluidUnitMode.name());
        tag.putString("timeUnit", timeUnit.name());
        tag.putBoolean("pauseGameInSingleplayer", pauseGameInSingleplayer);
        tag.putBoolean("summaryOverlayCollapsed", summaryOverlayCollapsed);
        tag.putBoolean("hotkeyHudExpanded", hotkeyHudExpanded);
        tag.putBoolean("favoritesDockExpanded", favoritesDockExpanded);
        tag.putString("boardGuiScale", boardGuiScale.name());
        tag.putString("toolbarDisplayMode", toolbarDisplayMode.name());
        tag.putBoolean("addonCatalogListView", addonCatalogListView);
        tag.putBoolean("showGuideButton", showGuideButton);
        tag.putBoolean("showTutorialButton", showTutorialButton);
        tag.putBoolean("showTimeUnitButton", showTimeUnitButton);
        tag.putBoolean("showFluidUnitButton", showFluidUnitButton);
        tag.putBoolean("showMultiblockBomButton", showMultiblockBomButton);
        tag.putBoolean("showHotkeyHud", showHotkeyHud);
        tag.putString("wireAnimationMode", wireAnimationMode.name());
        tag.putInt("maxHarmonizeScale", maxHarmonizeScale);
        tag.putDouble("harmonizeSurplusTolerance", harmonizeSurplusTolerance);
        tag.putBoolean("gridSnapEnabled", gridSnapEnabled);
        tag.putInt("gridSnapSize", gridSnapSize);
        tag.putBoolean("showDebugInfo", showDebugInfo);
        tag.putBoolean("autoRatioFractionalDefault", autoRatioFractionalDefault);
        tag.putBoolean("preserveFractionalAnchor", preserveFractionalAnchor);
        if (!collapsedFolders.isEmpty()) {
            ListTag collapsedList = new ListTag();
            for (String folder : collapsedFolders) collapsedList.add(StringTag.valueOf(folder));
            tag.put("collapsedFolders", collapsedList);
        }
    }

    /** Missing keys and unknown enum names leave the current value. */
    public void deserializeNBT(CompoundTag t) {
        hasSeenWelcomePrompt = bool(t, "hasSeenWelcomePrompt", hasSeenWelcomePrompt);
        powerDisplayMode = enumOf(t, "powerDisplayMode", powerDisplayMode);
        fluidUnitMode = enumOf(t, "fluidUnitMode", fluidUnitMode);
        timeUnit = enumOf(t, "timeUnit", timeUnit);
        pauseGameInSingleplayer = bool(t, "pauseGameInSingleplayer", pauseGameInSingleplayer);
        summaryOverlayCollapsed = bool(t, "summaryOverlayCollapsed", summaryOverlayCollapsed);
        hotkeyHudExpanded = bool(t, "hotkeyHudExpanded", hotkeyHudExpanded);
        favoritesDockExpanded = bool(t, "favoritesDockExpanded", favoritesDockExpanded);
        boardGuiScale = enumOf(t, "boardGuiScale", boardGuiScale);
        toolbarDisplayMode = enumOf(t, "toolbarDisplayMode", toolbarDisplayMode);
        addonCatalogListView = bool(t, "addonCatalogListView", addonCatalogListView);
        showGuideButton = bool(t, "showGuideButton", showGuideButton);
        showTutorialButton = bool(t, "showTutorialButton", showTutorialButton);
        showTimeUnitButton = bool(t, "showTimeUnitButton", showTimeUnitButton);
        showFluidUnitButton = bool(t, "showFluidUnitButton", showFluidUnitButton);
        showMultiblockBomButton = bool(t, "showMultiblockBomButton", showMultiblockBomButton);
        showHotkeyHud = bool(t, "showHotkeyHud", showHotkeyHud);
        if (t.contains("wireAnimationMode")) {
            wireAnimationMode = enumOf(t, "wireAnimationMode", wireAnimationMode);
        } else if (t.contains("showWirePulseAnimation")) {
            wireAnimationMode = t.getBoolean("showWirePulseAnimation") ? CoreModelTypes.WireAnimation.RATE_MODULATED : CoreModelTypes.WireAnimation.DISABLED;
        }
        if (t.contains("maxHarmonizeScale")) maxHarmonizeScale = t.getInt("maxHarmonizeScale");
        if (t.contains("harmonizeSurplusTolerance")) harmonizeSurplusTolerance = t.getDouble("harmonizeSurplusTolerance");
        gridSnapEnabled = bool(t, "gridSnapEnabled", gridSnapEnabled);
        if (t.contains("gridSnapSize")) gridSnapSize = t.getInt("gridSnapSize");
        showDebugInfo = bool(t, "showDebugInfo", showDebugInfo);
        autoRatioFractionalDefault = bool(t, "autoRatioFractionalDefault", autoRatioFractionalDefault);
        preserveFractionalAnchor = bool(t, "preserveFractionalAnchor", preserveFractionalAnchor);
        collapsedFolders.clear();
        ListTag collapsedList = t.getList("collapsedFolders", Tag.TAG_STRING);
        for (int i = 0; i < collapsedList.size(); i++) collapsedFolders.add(collapsedList.getString(i));
    }

    private static boolean bool(CompoundTag t, String key, boolean current) {
        return t.contains(key) ? t.getBoolean(key) : current;
    }

    private static <E extends Enum<E>> E enumOf(CompoundTag t, String key, E current) {
        if (!t.contains(key)) return current;
        try {
            return Enum.valueOf(current.getDeclaringClass(), t.getString(key));
        } catch (Exception e) {
            return current;
        }
    }
}
