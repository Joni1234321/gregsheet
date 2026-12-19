package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.resources.ResourceLocation;

/**
 * Registry for managing and selecting the active Adapter based on priority and mod availability.
 * Adapters for optional mods (EMI, JEI) are lazily loaded via reflection to prevent NoClassDefFoundError.
 */
public final class Integration {

    private static final List<Adapter> ADAPTERS = new ArrayList<>();
    private static final Adapter FALLBACK_ADAPTER = new Vanilla();
    private static volatile boolean initialized = false;

    private Integration() {}

    public static synchronized void init() {
        if (initialized) return;
        ADAPTERS.clear();

        if (ApiUtil.ModCompat.isEmiLoaded()) {
            try {
                Class<?> emiAdapterClass = Class.forName("com.gtceu.calcboard.IntegrationEmiAdapter");
                Adapter emiAdapter = (Adapter) emiAdapterClass.getConstructor().newInstance();
                register(emiAdapter);
            } catch (Throwable t) {
                com.gtceu.calcboard.CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to instantiate IntegrationEmiAdapter: {}", t.getMessage());
            }
        }

        if (ApiUtil.ModCompat.isJeiLoaded()) {
            try {
                Class<?> jeiAdapterClass = Class.forName("com.gtceu.calcboard.IntegrationJeiAdapter");
                Adapter jeiAdapter = (Adapter) jeiAdapterClass.getConstructor().newInstance();
                register(jeiAdapter);
            } catch (Throwable t) {
                com.gtceu.calcboard.CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to instantiate IntegrationJeiAdapter: {}", t.getMessage());
            }
        }

        register(FALLBACK_ADAPTER);
        ADAPTERS.sort(Comparator.comparingInt(Adapter::getPriority).reversed());
        initialized = true;
    }

    public static synchronized void register(Adapter adapter) {
        if (adapter == null) return;
        ADAPTERS.removeIf(a -> a.getViewerId().equals(adapter.getViewerId()));
        ADAPTERS.add(adapter);
        ADAPTERS.sort(Comparator.comparingInt(Adapter::getPriority).reversed());
    }

    public static synchronized void unregister(String viewerId) {
        if (viewerId == null) return;
        ADAPTERS.removeIf(a -> a.getViewerId().equals(viewerId));
    }

    public static synchronized void reset() {
        initialized = false;
        ADAPTERS.clear();
        init();
    }

    public static Adapter getActiveAdapter() {
        if (!initialized) {
            init();
        }
        for (Adapter adapter : ADAPTERS) {
            try {
                if (adapter.isAvailable()) {
                    return adapter;
                }
            } catch (Throwable ignored) {}
        }
        return FALLBACK_ADAPTER;
    }

    public static boolean isAnySearchFocused() {
        if (!initialized) {
            init();
        }
        for (Adapter adapter : ADAPTERS) {
            try {
                if (adapter.isAvailable() && adapter.isSearchFieldFocused()) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    public static boolean tryAddHoveredRecipeToBoard(net.minecraft.client.gui.screens.Screen screen, double mouseX, double mouseY) {
        if (!initialized) {
            init();
        }
        for (Adapter adapter : ADAPTERS) {
            try {
                if (adapter.isAvailable() && adapter.tryAddHoveredRecipeToBoard(screen, mouseX, mouseY)) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    public static boolean isAnyViewerScreen(net.minecraft.client.gui.screens.Screen screen) {
        if (screen == null) return false;
        if (!initialized) {
            init();
        }
        for (Adapter adapter : ADAPTERS) {
            try {
                if (adapter.isAvailable() && adapter.isViewerScreen(screen)) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        return false;
    }

    /**
     * Service Provider Interface for external recipe viewers (EMI, JEI, REI, and Vanilla Fallback).
     */
    public interface Adapter {

        String getViewerId();

        int getPriority();

        boolean isAvailable();

        boolean isRecipeBakingComplete();

        void runWhenReady(Runnable callback);

        default ApiModelRecipe.Fingerprint computeFingerprint() {
            return ApiModelRecipe.Fingerprint.EMPTY;
        }

        // 1. Recipe Discovery & Indexing
        List<ApiModelRecipe.Searchable> collectSearchableRecipes();

        // 2. Conversion
        ApiModelNode convertToNode(Object viewerRecipe);

        // 3. Hotkey Lookup ([R] / [U])
        boolean displayRecipes(ApiModelRecipe.Stack ingredient);

        boolean displayUses(ApiModelRecipe.Stack ingredient);

        // 4. Favorites & Bookmarks
        Set<ResourceLocation> getFavoriteRecipeIds();

        boolean isFavorite(Object viewerRecipe);

        void toggleFavorite(Object viewerRecipe);

        // 5. Preview & UI Rendering
        int[] calculatePreviewBounds(ApiModelRecipe.Searchable sr, int dialogX, int dialogY, int dialogW, int dialogH, int hoveredRowY, int screenW, int screenH);

        void renderPreviewCard(GuiGraphics graphics, Font font, ApiModelRecipe.Searchable sr, int dialogX, int dialogY, int dialogW, int dialogH, int hoveredRowY, int mouseX, int mouseY, float partialTick, int screenW, int screenH);

        Object getHoveredPreviewIngredient(ApiModelRecipe.Searchable sr, int dialogX, int dialogY, int dialogW, int dialogH, int hoveredRowY, int mouseX, int mouseY, int screenW, int screenH);

        boolean handleHoveredIngredientClick(Object hoveredIngredient, EditBox searchBox);

        boolean handleHoveredIngredientLookup(Object hoveredIngredient, boolean isRecipes);

        default int renderRowIcon(GuiGraphics graphics, Font font, Object viewerRecipe, int listX, int rowY) {
            return renderRowIcon(graphics, font, viewerRecipe, listX, rowY, null, null);
        }

        int renderRowIcon(GuiGraphics graphics, Font font, Object viewerRecipe, int listX, int rowY, ResourceLocation matchedOutputId, String matchedOutputName);

        // 6. Multiblock BoM Integration
        boolean isBoMGoalRegistrationSupported();

        void registerBoMGoal(ApiCatalogParts.Summary summary);

        // 7. Search Focus
        default boolean isSearchFieldFocused() {
            return false;
        }

        // 8. Hotkey Node Addition (Shift + A)
        default boolean tryAddHoveredRecipeToBoard(net.minecraft.client.gui.screens.Screen screen, double mouseX, double mouseY) {
            return false;
        }

        default boolean isViewerScreen(net.minecraft.client.gui.screens.Screen screen) {
            return false;
        }
    }

    public static class Vanilla implements Adapter {

        @Override
        public String getViewerId() {
            return "vanilla";
        }

        @Override
        public int getPriority() {
            return 0;
        }

        @Override
        public boolean isAvailable() {
            return true;
        }

        @Override
        public boolean isRecipeBakingComplete() {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.level != null;
        }

        @Override
        public void runWhenReady(Runnable callback) {
            if (callback != null) {
                callback.run();
            }
        }

        @Override
        public ApiModelRecipe.Fingerprint computeFingerprint() {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.level == null) return ApiModelRecipe.Fingerprint.EMPTY;
            try {
                var recipes = mc.level.getRecipeManager().getRecipes();
                int size = recipes.size();
                long hash = 1125899906842597L;
                for (var r : recipes) {
                    if (r != null && r.getId() != null) {
                        hash = hash * 31L + r.getId().hashCode();
                    }
                }
                return new ApiModelRecipe.Fingerprint(getViewerId(), size, hash);
            } catch (Throwable t) {
                return ApiModelRecipe.Fingerprint.EMPTY;
            }
        }

        @Override
        public List<ApiModelRecipe.Searchable> collectSearchableRecipes() {
            return Collections.emptyList();
        }

        @Override
        public ApiModelNode convertToNode(Object viewerRecipe) {
            if (viewerRecipe instanceof ApiModelNode rn) {
                ApiModelNode copy = rn.copy();
                com.gtceu.calcboard.ApiModelPresets.getInstance().applyPresetIfPresent(copy);
                return copy;
            }
            return null;
        }

        @Override
        public boolean displayRecipes(ApiModelRecipe.Stack ingredient) {
            return false;
        }

        @Override
        public boolean displayUses(ApiModelRecipe.Stack ingredient) {
            return false;
        }

        @Override
        public Set<ResourceLocation> getFavoriteRecipeIds() {
            return Collections.emptySet();
        }

        @Override
        public boolean isFavorite(Object viewerRecipe) {
            return false;
        }

        @Override
        public void toggleFavorite(Object viewerRecipe) {}

        @Override
        public int[] calculatePreviewBounds(ApiModelRecipe.Searchable sr, int dialogX, int dialogY, int dialogW, int dialogH, int hoveredRowY, int screenW, int screenH) {
            return ClientSearchPreview.calculatePreviewBounds(sr, dialogX, dialogY, dialogW, dialogH, hoveredRowY, screenW, screenH);
        }

        @Override
        public void renderPreviewCard(GuiGraphics graphics, Font font, ApiModelRecipe.Searchable sr, int dialogX, int dialogY, int dialogW, int dialogH, int hoveredRowY, int mouseX, int mouseY, float partialTick, int screenW, int screenH) {
            ClientSearchPreview.renderPreview(graphics, sr, dialogX, dialogY, dialogW, dialogH, hoveredRowY, mouseX, mouseY, partialTick, screenW, screenH);
        }

        @Override
        public Object getHoveredPreviewIngredient(ApiModelRecipe.Searchable sr, int dialogX, int dialogY, int dialogW, int dialogH, int hoveredRowY, int mouseX, int mouseY, int screenW, int screenH) {
            return ClientSearchPreview.getHoveredIngredient(sr, dialogX, dialogY, dialogW, dialogH, hoveredRowY, mouseX, mouseY, screenW, screenH);
        }

        @Override
        public boolean handleHoveredIngredientClick(Object hoveredIngredient, EditBox searchBox) {
            if (hoveredIngredient instanceof ApiModelRecipe.Stack is) {
                String name = is.getDisplayName();
                if (searchBox != null && name != null && !name.isEmpty()) {
                    searchBox.setValue(com.gtceu.calcboard.ClientSearch.stripFormatting(name).trim());
                    searchBox.setFocused(true);
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean handleHoveredIngredientLookup(Object hoveredIngredient, boolean isRecipes) {
            return false;
        }

        @Override
        public int renderRowIcon(GuiGraphics graphics, Font font, Object viewerRecipe, int listX, int rowY, ResourceLocation matchedOutputId, String matchedOutputName) {
            if (viewerRecipe instanceof ApiModelNode rn) {
                int currentX = listX + 6;
                if (!rn.getInputs().isEmpty()) {
                    com.gtceu.calcboard.ClientRender.Ingredients.render(graphics, rn.getInputs().get(0), currentX, rowY + 8);
                }
                currentX += 18;

                graphics.drawString(font, "➔", currentX + 2, rowY + 12, 0xFF657595, false);
                currentX += 14;

                if (rn.isGenerator()) {
                    graphics.drawString(font, "⚡", currentX + 2, rowY + 12, 0xFFFFD700, false);
                    currentX += 16;
                }

                var outputs = rn.getOutputs();
                if (outputs != null && !outputs.isEmpty()) {
                    currentX = renderOutputIngredients(graphics, font, rn, outputs, matchedOutputId, matchedOutputName, currentX, rowY);
                }
                return currentX - listX;
            }
            return 58;
        }

        @Override
        public boolean isBoMGoalRegistrationSupported() {
            return false;
        }

        @Override
        public void registerBoMGoal(ApiCatalogParts.Summary summary) {}

        private int renderOutputIngredients(
                GuiGraphics graphics,
                Font font,
                ApiModelNode rn,
                List<ApiModelRecipe.Stack> outputs,
                ResourceLocation matchedOutputId,
                String matchedOutputName,
                int currentX,
                int rowY
        ) {
            List<ApiModelRecipe.Stack> sortedOutputs = prioritizeMatchedOutput(outputs, matchedOutputId, matchedOutputName);
            int maxDisplay = rn.isGenerator() ? 2 : 3;
            int count = Math.min(sortedOutputs.size(), maxDisplay);

            for (int i = 0; i < count; i++) {
                ApiModelRecipe.Stack out = sortedOutputs.get(i);
                if (out != null) {
                    com.gtceu.calcboard.ClientRender.Ingredients.render(graphics, out, currentX, rowY + 8);
                }
                currentX += 18;
            }

            if (sortedOutputs.size() > maxDisplay) {
                int remaining = sortedOutputs.size() - maxDisplay;
                String badge = "+" + remaining;
                graphics.drawString(font, badge, currentX, rowY + 12, 0xFF94A3B8, false);
                currentX += font.width(badge) + 2;
            }
            return currentX;
        }

        private List<ApiModelRecipe.Stack> prioritizeMatchedOutput(
                List<ApiModelRecipe.Stack> outputs,
                ResourceLocation matchedOutputId,
                String matchedOutputName
        ) {
            var sorted = new java.util.ArrayList<>(outputs);
            if (matchedOutputId == null && matchedOutputName == null) return sorted;
            int matchIdx = findMatchedOutputIndex(sorted, matchedOutputId, matchedOutputName);
            if (matchIdx > 0) {
                var matched = sorted.remove(matchIdx);
                sorted.add(0, matched);
            }
            return sorted;
        }

        private int findMatchedOutputIndex(
                List<ApiModelRecipe.Stack> outputs,
                ResourceLocation matchedOutputId,
                String matchedOutputName
        ) {
            for (int i = 0; i < outputs.size(); i++) {
                var stack = outputs.get(i);
                if (stack == null) continue;
                if (matchedOutputId != null && matchedOutputId.equals(stack.getId())) {
                    return i;
                }
                if (matchedOutputName != null && matchedOutputName.equalsIgnoreCase(stack.getDisplayName())) {
                    return i;
                }
            }
            return -1;
        }
    }
}
