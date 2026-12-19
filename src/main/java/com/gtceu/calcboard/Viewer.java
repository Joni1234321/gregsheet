package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.function.ObjIntConsumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

/**
 * Picks the recipe viewer adapter: EMI, then JEI, then the vanilla fallback.
 * The EMI and JEI adapters are loaded by name so their classes are never touched when the mod is missing.
 */
public final class Viewer {

    private static final Adapter FALLBACK_ADAPTER = new Vanilla();
    private static volatile List<Adapter> adapters;

    private Viewer() {}

    private static List<Adapter> adapters() {
        if (adapters == null) {
            synchronized (Viewer.class) {
                if (adapters == null) {
                    List<Adapter> list = new ArrayList<>();
                    if (CoreUtil.ModCompat.isEmiLoaded()) load(list, "com.gtceu.calcboard.ViewerEmiAdapter");
                    if (CoreUtil.ModCompat.isJeiLoaded()) load(list, "com.gtceu.calcboard.ViewerJeiAdapter");
                    list.add(FALLBACK_ADAPTER);
                    adapters = List.copyOf(list);
                }
            }
        }
        return adapters;
    }

    private static void load(List<Adapter> list, String className) {
        try {
            list.add((Adapter) Class.forName(className).getConstructor().newInstance());
        } catch (Throwable t) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to instantiate {}: {}", className, t.getMessage());
        }
    }

    public static Adapter getActiveAdapter() {
        for (Adapter adapter : adapters()) {
            if (adapter.isAvailable()) return adapter;
        }
        return FALLBACK_ADAPTER;
    }

    public static boolean isAnySearchFocused() {
        return anyAdapter(Adapter::isSearchFieldFocused);
    }

    public static boolean tryAddHoveredRecipeToBoard(Screen screen, double mouseX, double mouseY) {
        return anyAdapter(a -> a.tryAddHoveredRecipeToBoard(screen, mouseX, mouseY));
    }

    private static boolean anyAdapter(Predicate<Adapter> test) {
        for (Adapter adapter : adapters()) {
            try {
                if (adapter.isAvailable() && test.test(adapter)) return true;
            } catch (Throwable ignored) {}
        }
        return false;
    }

    /** Adds a node from a recipe viewer to the active page at {@code pos}, set up like a node from search. */
    static void addNodeToActivePage(CoreModelNode node, double[] pos) {
        node.posX = pos[0];
        node.posY = pos[1];
        ClientGuiActions.Provisioning.provision(node, CoreStorage.getInstance().pageManager.getActivePage());
        CoreStorage.getInstance().pageManager.getActiveGraph().addNode(node);
    }

    /** "Recipe added" notice and sound; refreshes the board if it is open, else opens it when asked. */
    static void announceRecipeAdded(String name, boolean openBoard) {
        Minecraft mc = Minecraft.getInstance();
        ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.recipe_added", name)));
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
        if (mc.screen instanceof ClientGuiScreen boardScreen) {
            boardScreen.rebuildWidgets();
            boardScreen.markSummaryDirty();
        } else if (openBoard) {
            ClientGuiScreen.openScreen(mc.screen);
        }
    }

    /** Search row icon for a recipe already turned into a board node: inputs, arrow, outputs. */
    static int renderNodeRowIcon(GuiGraphics graphics, Font font, CoreModelNode rn, int listX, int rowY,
                                 ResourceLocation matchedId, String matchedName) {
        return renderRowIcon(graphics, font, listX, rowY, rn.inputs,
                rn.isGenerator(), rn.outputs,
                s -> (matchedId != null && matchedId.equals(s.id)) || (matchedName != null && matchedName.equalsIgnoreCase(s.getDisplayName())),
                (s, x) -> ClientRender.Ingredients.render(graphics, s, x, rowY + 8));
    }

    /**
     * Draws a search row icon and returns its width. Up to four inputs and three outputs are shown (two outputs
     * for generators, which get a ⚡), the matched output first, with a "+n" badge for the rest.
     */
    static <T> int renderRowIcon(GuiGraphics graphics, Font font, int listX, int rowY, List<T> inputs, boolean generator,
                                 List<T> outputs, Predicate<T> matched, ObjIntConsumer<T> draw) {
        int x = listX + 6;
        int shownInputs = Math.min(inputs.size(), 4);
        for (int i = 0; i < shownInputs; i++) {
            draw.accept(inputs.get(i), x);
            x += 18;
        }
        if (inputs.isEmpty()) x += 18;
        if (inputs.size() > shownInputs) {
            String more = "+" + (inputs.size() - shownInputs);
            graphics.drawString(font, more, x, rowY + 12, ClientGui.Theme.MUTED, false);
            x += font.width(more) + 2;
        }
        graphics.drawString(font, "➔", x + 2, rowY + 12, ClientGui.Theme.FAINT, false);
        x += 14;
        if (generator) {
            graphics.drawString(font, "⚡", x + 2, rowY + 12, 0xFFFFD700, false);
            x += 16;
        }
        if (outputs == null || outputs.isEmpty()) return x - listX;

        List<T> sorted = new ArrayList<>(outputs);
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i) != null && matched.test(sorted.get(i))) {
                sorted.add(0, sorted.remove(i));
                break;
            }
        }
        int max = generator ? 2 : 3;
        for (int i = 0; i < Math.min(sorted.size(), max); i++) {
            if (sorted.get(i) != null) draw.accept(sorted.get(i), x);
            x += 18;
        }
        if (sorted.size() > max) {
            String badge = "+" + (sorted.size() - max);
            graphics.drawString(font, badge, x, rowY + 12, ClientGui.Theme.MUTED, false);
            x += font.width(badge) + 2;
        }
        return x - listX;
    }

    /** What the board needs from a recipe viewer (EMI, JEI, or the vanilla fallback). */
    public interface Adapter {

        String getViewerId();

        boolean isAvailable();

        boolean isRecipeBakingComplete();

        void runWhenReady(Runnable callback);

        default CoreModelRecipe.Fingerprint computeFingerprint() {
            return CoreModelRecipe.Fingerprint.EMPTY;
        }

        List<CoreModelRecipe.Searchable> collectSearchableRecipes();

        CoreModelNode convertToNode(Object viewerRecipe);

        boolean displayRecipes(CoreModelRecipe.Stack ingredient);

        boolean displayUses(CoreModelRecipe.Stack ingredient);

        Set<ResourceLocation> getFavoriteRecipeIds();

        boolean isFavorite(Object viewerRecipe);

        void toggleFavorite(Object viewerRecipe);

        /** Clicking an ingredient in the search preview: put its name in the search box. */
        default boolean handleHoveredIngredientClick(Object hoveredIngredient, EditBox searchBox) {
            if (hoveredIngredient instanceof CoreModelRecipe.Stack is) {
                String name = is.getDisplayName();
                if (searchBox != null && name != null && !name.isEmpty()) {
                    searchBox.setValue(ClientSearch.stripFormatting(name).trim());
                    searchBox.setFocused(true);
                    return true;
                }
            }
            return false;
        }

        boolean handleHoveredIngredientLookup(Object hoveredIngredient, boolean isRecipes);

        int renderRowIcon(GuiGraphics graphics, Font font, Object viewerRecipe, int listX, int rowY, ResourceLocation matchedOutputId, String matchedOutputName);

        boolean isBoMGoalRegistrationSupported();

        void registerBoMGoal(CoreCatalogParts.Summary summary);

        default boolean isSearchFieldFocused() {
            return false;
        }

        /** Shift+A over a recipe in the viewer. */
        default boolean tryAddHoveredRecipeToBoard(Screen screen, double mouseX, double mouseY) {
            return false;
        }
    }

    public static class Vanilla implements Adapter {

        @Override
        public String getViewerId() {
            return "vanilla";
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
            if (callback != null) callback.run();
        }

        @Override
        public CoreModelRecipe.Fingerprint computeFingerprint() {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.level == null) return CoreModelRecipe.Fingerprint.EMPTY;
            try {
                var recipes = mc.level.getRecipeManager().getRecipes();
                long hash = 1125899906842597L;
                for (var r : recipes) {
                    if (r != null && r.getId() != null) hash = hash * 31L + r.getId().hashCode();
                }
                return new CoreModelRecipe.Fingerprint(getViewerId(), recipes.size(), hash);
            } catch (Throwable t) {
                return CoreModelRecipe.Fingerprint.EMPTY;
            }
        }

        @Override
        public List<CoreModelRecipe.Searchable> collectSearchableRecipes() {
            return Collections.emptyList();
        }

        @Override
        public CoreModelNode convertToNode(Object viewerRecipe) {
            if (!(viewerRecipe instanceof CoreModelNode rn)) return null;
            CoreModelNode copy = rn.copy();
            CoreModelPresets.INSTANCE.applyPresetIfPresent(copy);
            return copy;
        }

        @Override
        public boolean displayRecipes(CoreModelRecipe.Stack ingredient) {
            return false;
        }

        @Override
        public boolean displayUses(CoreModelRecipe.Stack ingredient) {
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
        public boolean handleHoveredIngredientLookup(Object hoveredIngredient, boolean isRecipes) {
            return false;
        }

        @Override
        public int renderRowIcon(GuiGraphics graphics, Font font, Object viewerRecipe, int listX, int rowY, ResourceLocation matchedOutputId, String matchedOutputName) {
            return viewerRecipe instanceof CoreModelNode rn
                    ? renderNodeRowIcon(graphics, font, rn, listX, rowY, matchedOutputId, matchedOutputName)
                    : 58;
        }

        @Override
        public boolean isBoMGoalRegistrationSupported() {
            return false;
        }

        @Override
        public void registerBoMGoal(CoreCatalogParts.Summary summary) {}
    }
}
