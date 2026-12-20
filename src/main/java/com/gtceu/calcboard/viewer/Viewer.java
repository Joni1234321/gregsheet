package com.gtceu.calcboard.viewer;
import com.gtceu.calcboard.CalcBoardMod;
import com.gtceu.calcboard.client.*;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow;
import java.util.*;
import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import static com.gtceu.calcboard.core.CoreUtil.blank;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
/** Picks EMI, then JEI, then vanilla. EMI and JEI adapters load by name, so a missing mod is never touched. */
public final class Viewer {
    private static final Adapter FALLBACK_ADAPTER = new Vanilla();
    private static volatile List<Adapter> adapters;
    private Viewer() {}

    private static List<Adapter> adapters() {
        if (adapters == null) {
            synchronized (Viewer.class) {
                if (adapters == null) {
                    var list = new ArrayList<Adapter>();
                    if (CoreUtil.ModCompat.isEmiLoaded()) load(list, "com.gtceu.calcboard.viewer.ViewerEmiAdapter");
                    if (CoreUtil.ModCompat.isJeiLoaded()) load(list, "com.gtceu.calcboard.viewer.ViewerJeiAdapter");
                    list.add(FALLBACK_ADAPTER);
                    adapters = List.copyOf(list);
                }
            }
        }
        return adapters;
    }

    private static void load(List<Adapter> list, String className) {
        try { list.add((Adapter) Class.forName(className).getConstructor().newInstance()); } catch (Throwable t) {
            CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to instantiate {}: {}", className, t.getMessage());
        }
    }

    public static Adapter getActiveAdapter() {
        for (Adapter adapter : adapters()) { if (adapter.isAvailable()) return adapter; }
        return FALLBACK_ADAPTER;
    }

    public static boolean isAnySearchFocused() {
        for (Adapter adapter : adapters()) {
            try { if (adapter.isAvailable() && adapter.isSearchFieldFocused()) return true; } catch (Throwable ignored) {}
        }
        return false;
    }

    /** Puts a recipe on the page as one undo step (with its EMI cluster if any). Returns the new machines. */
    public static List<CoreModelNode> placeRecipe(Object recipe, double x, double y) {
        CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getActivePage();
        CoreModelRecipe.CompoundBuilder.CompoundCluster cluster = CoreUtil.ModCompat.isEmiLoaded() ? ViewerEmi.StepDetector.tryDetectAndBuild(recipe, null, x, y) : null;
        List<CoreModelNode> nodes;
        List<CoreModelGraph.ConnectionEdge> edges = List.of();
        if (cluster != null) {
            nodes = cluster.nodes();
            edges = cluster.internalEdges();
        } else {
            CoreModelNode node = ClientSearchDialog.Spawner.convertRecipeToNode(recipe);
            if (node == null) return List.of();
            node.posX = x;
            node.posY = y;
            nodes = List.of(node);
        }
        for (CoreModelNode n : nodes) {
            ClientGuiActions.Provisioning.provision(n, page);
            page.graph.addNode(n);
            ClientTutorial.INSTANCE.onNodeAdded(n);
            ClientWebIcons.Prewarmer.INSTANCE.enqueue(n);
        }
        page.graph.addConnections(edges);
        CoreHistory.Command add = new CoreHistory.AddNodes(nodes, edges, "Add " + nodes.get(0).name);
        if (cluster != null && cluster.box() != null) {
            page.graph.addBox(cluster.box());
            add = new CoreHistory.Compound(List.of(add, new CoreHistory.AddBoxes(cluster.box(), "")), add.getDescription());
        }
        page.historyManager.record(add);
        return nodes;
    }

    /** "Recipe added" notice and sound; refreshes the board if it is open. */
    static void announceRecipeAdded(String name) {
        Minecraft mc = Minecraft.getInstance();
        ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.recipe_added", name));
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
        if (mc.screen instanceof ClientGuiScreen boardScreen) {
            boardScreen.rebuildWidgets();
            boardScreen.markSummaryDirty();
        }
    }

    /** Search row icon for a recipe already turned into a board node: inputs, arrow, outputs. */
    static int renderNodeRowIcon(GuiGraphics graphics, Font font, CoreModelNode rn, int listX, int rowY, ResourceLocation matchedId, String matchedName) { return renderRowIcon(graphics, font, listX, rowY, rn.inputs, rn.isGenerator() ? PowerFlow.GENERATOR : PowerFlow.CONSUMER, rn.outputs, s -> (matchedId != null && matchedId.equals(s.id)) || (matchedName != null && matchedName.equalsIgnoreCase(s.getDisplayName())), (s, x) -> ClientRender.Ingredients.render(graphics, s, x, rowY + 8)); }

    /**
     * Draws a search row icon and returns its width. Up to four inputs and three outputs are shown (two outputs
     * for generators, which get a ⚡), the matched output first, with a "+n" badge for the rest.
     */
    static <T> int renderRowIcon(GuiGraphics graphics, Font font, int listX, int rowY, List<T> inputs, PowerFlow powerFlow, List<T> outputs, Predicate<T> matched, ObjIntConsumer<T> draw) {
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
        if (powerFlow == PowerFlow.GENERATOR) {
            graphics.drawString(font, "⚡", x + 2, rowY + 12, 0xFFFFD700, false);
            x += 16;
        }
        if (blank(outputs)) return x - listX;
        List<T> sorted = new ArrayList<>(outputs);
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i) != null && matched.test(sorted.get(i))) {
                sorted.add(0, sorted.remove(i));
                break;
            }
        }
        int max = powerFlow == PowerFlow.GENERATOR ? 2 : 3;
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
        default CoreModelRecipe.Fingerprint computeFingerprint() { return CoreModelRecipe.Fingerprint.EMPTY; }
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
                if (searchBox != null && !blank(name)) {
                    searchBox.setValue(ClientSearch.stripFormatting(name).trim());
                    searchBox.setFocused(true);
                    return true;
                }
            }
            return false;
        }

        boolean handleHoveredIngredientLookup(Object hoveredIngredient, Toggle isRecipes);
        int renderRowIcon(GuiGraphics graphics, Font font, Object viewerRecipe, int listX, int rowY, ResourceLocation matchedOutputId, String matchedOutputName);
        boolean isBoMGoalRegistrationSupported();
        void registerBoMGoal(CoreCatalogParts.Summary summary);
        default boolean isSearchFieldFocused() { return false; }
        /** The earliest voltage tier this item or fluid can be made at, or null when unknown. */
        default CoreModelTypes.Voltage earliestTier(ResourceLocation id) { return null; }
    }

    public static class Vanilla implements Adapter {
        @Override public String getViewerId() { return "vanilla"; }
        @Override public boolean isAvailable() { return true; }

        @Override public boolean isRecipeBakingComplete() {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.level != null;
        }

        @Override public void runWhenReady(Runnable callback) { if (callback != null) callback.run(); }

        @Override public CoreModelRecipe.Fingerprint computeFingerprint() {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.level == null) return CoreModelRecipe.Fingerprint.EMPTY;
            var recipes = mc.level.getRecipeManager().getRecipes();
            long hash = 1125899906842597L;
            for (var r : recipes) { if (r != null && r.getId() != null) hash = hash * 31L + r.getId().hashCode(); }
            return new CoreModelRecipe.Fingerprint(getViewerId(), recipes.size(), hash);
        }

        @Override public List<CoreModelRecipe.Searchable> collectSearchableRecipes() { return Collections.emptyList(); }

        @Override public CoreModelNode convertToNode(Object viewerRecipe) {
            if (!(viewerRecipe instanceof CoreModelNode rn)) return null;
            CoreModelNode copy = rn.copy();
            CoreModelTypes.Presets.INSTANCE.applyPresetIfPresent(copy);
            return copy;
        }

        @Override public boolean displayRecipes(CoreModelRecipe.Stack ingredient) { return false; }
        @Override public boolean displayUses(CoreModelRecipe.Stack ingredient) { return false; }
        @Override public Set<ResourceLocation> getFavoriteRecipeIds() { return Collections.emptySet(); }
        @Override public boolean isFavorite(Object viewerRecipe) { return false; }
        @Override public void toggleFavorite(Object viewerRecipe) {}
        @Override public boolean handleHoveredIngredientLookup(Object hoveredIngredient, Toggle isRecipes) { return false; }
        @Override public int renderRowIcon(GuiGraphics graphics, Font font, Object viewerRecipe, int listX, int rowY, ResourceLocation matchedOutputId, String matchedOutputName) { return viewerRecipe instanceof CoreModelNode rn ? renderNodeRowIcon(graphics, font, rn, listX, rowY, matchedOutputId, matchedOutputName) : 58; }
        @Override public boolean isBoMGoalRegistrationSupported() { return false; }
        @Override public void registerBoMGoal(CoreCatalogParts.Summary summary) {}
    }

    static void usePreferredMultiblockIcon(CoreModelNode node) {
        var preferredWs = CoreMods.getAdapterForNode(node).getPreferredMultiblockWorkstation(node, node.getAvailableWorkstations());
        if (preferredWs != null) node.setMachineIcon(preferredWs);
    }
}
