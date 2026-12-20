package com.gtceu.calcboard.client;
import com.gtceu.calcboard.CalcBoardMod;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.viewer.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.gtceu.calcboard.client.ClientGui.Theme;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND;
import static com.gtceu.calcboard.core.CoreUtil.*;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
/** Recipe search: search box, help/favourites/filter buttons, machine tabs and results. */
public class ClientSearchDialog implements ClientDialog.Modal {
    private final ClientGuiScreen parent;
    private final EditBox searchBox;
    private final ClientDialog.Kit kit = new ClientDialog.Kit();
    private final ClientDialog.Scroll scroll = new ClientDialog.Scroll();
    public record ContextualWireTarget(CoreModelNode sourceNode, int sourcePortIdx, Side sourceSide, CoreModelRecipe.Stack sourceStack,
                                       double canvasX, double canvasY, Toggle shiftBalance) {}
    private final ClientSearch.Query queryEngine = new ClientSearch.Query();
    private Toggle showFavoritesOnly = Toggle.OFF;
    private final List<CoreModelRecipe.Searchable> filteredRecipes = new ArrayList<>();
    private List<ClientSearch.Query.Tab> tabs = List.of();
    /** The chosen machine tab's category id, or null for All. */
    private String selectedTab = null;
    private int tabScroll = 0;
    /** Time and power per result row, worked out once when the row is first shown. */
    private final Map<CoreModelRecipe.Searchable, String> rowInfo = new IdentityHashMap<>();
    private final ClientSearchFilter filterDialog = new ClientSearchFilter();
    private Toggle visible = Toggle.OFF;
    private Toggle hasTargetSpawnPos = Toggle.OFF;
    private double targetSpawnCanvasX = 0;
    private double targetSpawnCanvasY = 0;
    private ContextualWireTarget contextualWireTarget = null;
    private CoreModelNode switchTargetNode = null;
    private CoreModelRecipe.Searchable stickyHoverRecipe = null;
    private int stickyHoverRowY = 0;
    /** The lit row, by index into the results: what Enter picks. Up/Down move it, and so does the mouse once it moves. */
    private int cursor = 0;
    /** Whether the row under the mouse takes the light; off after typing or Up/Down until the mouse moves. */
    private Toggle mouseCursor = Toggle.OFF;
    private int lastMouseX = 0;
    private int lastMouseY = 0;
    private long lastObservedGlobalVersion = -1;
    /** Re-runs the search while open; also the favorites listener and the "recipes loaded" callback. */
    private final Runnable refreshIfVisible;
    private static final int ROW_HEIGHT = 32;
    private static final int TOP_BTN_W = 20;
    private static final int TOP_BTN_H = 16;
    private static final int TAB_H = 14;
    private static final int TAB_ARROW_W = 12;
    /** The Take from Outside / Send Out row above the results when the search came from a wire. */
    private static final int OUTSIDE_H = 24;

    /** Where the dialog goes on the screen; the machine tab row and the outside row only take room when shown. */
    private record Layout(int x, int y, int w, int h, Toggle hasTabs, Toggle hasOutside, int helpW, int filterW) {
        int tabY() { return y + 51; }
        int listX() { return x + 12; }
        int outsideY() { return y + (hasTabs == Toggle.ON ? 70 : 52); }
        int listY() { return outsideY() + (hasOutside == Toggle.ON ? OUTSIDE_H + 2 : 0); }
        int listW() { return w - 24; }
        int listH() { return h - 20 - listY() + y; }
        int filterBtnX() { return x + w - 12 - filterW; }
        int favBtnX() { return filterBtnX() - TOP_BTN_W - 3; }
        int helpBtnX() { return favBtnX() - helpW - 3; }
        int searchW() { return helpBtnX() - 3 - listX(); }
    }

    private Layout layout() {
        Font font = Minecraft.getInstance().font;
        int w = Math.min(460, parent.width - 24), h = Math.min(300, parent.height - 24);
        return new Layout((parent.width - w) / 2, (parent.height - h) / 2, w, h, tabs.size() >= 2 ? Toggle.ON : Toggle.OFF, outsideRow() ? Toggle.ON : Toggle.OFF, font.width(text("gui.gtcalcboard.search.help_btn")) + 12, font.width(text("gui.gtcalcboard.filter.btn")) + 12);
    }

    public ClientSearchDialog(ClientGuiScreen parent) {
        this.parent = parent;
        this.searchBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.search.search_help"), 256);
        this.searchBox.setResponder(this::onSearchQueryChanged);
        this.filterDialog.onFilterChanged = () -> onSearchQueryChanged(searchBox.getValue());
        this.refreshIfVisible = () -> { if (this.visible == Toggle.ON) onSearchQueryChanged(searchBox.getValue()); };
        ClientSearch.Cache.registerFavoritesListener(refreshIfVisible);
    }

    public void openForContextualWire(CoreModelNode sourceNode, int sourcePortIdx, Side sourceSide, CoreModelRecipe.Stack sourceStack, double canvasX, double canvasY, Toggle shiftBalance) {
        this.contextualWireTarget = new ContextualWireTarget(sourceNode, sourcePortIdx, sourceSide, sourceStack, canvasX, canvasY, shiftBalance);
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [UI] ClientSearchDialog opened (Contextual Drag & Search for stack: '{}', isInput: {}).", sourceStack != null ? sourceStack.getDisplayName() : "null", sourceSide);
        showAt(canvasX, canvasY);
    }

    public void openAt(double canvasX, double canvasY) {
        this.contextualWireTarget = null;
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [UI] ClientSearchDialog opened at canvas pos ({}, {}).", canvasX, canvasY);
        showAt(canvasX, canvasY);
    }

    private void showAt(double canvasX, double canvasY) {
        this.hasTargetSpawnPos = Toggle.ON;
        this.targetSpawnCanvasX = canvasX;
        this.targetSpawnCanvasY = canvasY;
        show("");
    }

    public void openForSwitch(CoreModelNode targetNode) {
        if (targetNode == null) return;
        this.switchTargetNode = targetNode;
        this.contextualWireTarget = null;
        this.hasTargetSpawnPos = Toggle.OFF;
        String prefill = "";
        if (targetNode.getMachineIcon() != null) { prefill = "m:" + targetNode.getMachineIcon().getPath() + " "; }
        else if (targetNode.getRecipeCategoryId() != null) { prefill = "[" + targetNode.getRecipeCategoryId().getPath() + "] "; }
        show(prefill);
    }

    public boolean isVisible() { return visible == Toggle.ON; }

    private void show(String prefill) {
        this.visible = Toggle.ON;
        this.selectedTab = null;
        this.tabScroll = 0;
        this.stickyHoverRecipe = null;
        this.lastObservedGlobalVersion = ClientSearch.Cache.GLOBAL_VERSION;
        scroll.toTop();
        searchBox.setValue(prefill);
        searchBox.setFocused(true);
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(refreshIfVisible);
        updateSearchResultsSynchronously(prefill);
    }

    private void hide() {
        this.visible = Toggle.OFF;
        this.contextualWireTarget = null;
        this.switchTargetNode = null;
        this.stickyHoverRecipe = null;
        kit.release();
    }

    @Override public void close() { hide(); }

    private void onSearchQueryChanged(String query) {
        scroll.toTop();
        queryEngine.scheduleSearch(query, contextualWireTarget, showFavoritesOnly, selectedTab, this::applyResults);
    }

    private void updateSearchResultsSynchronously(String query) { applyResults(queryEngine.computeSearchResults(query, contextualWireTarget, showFavoritesOnly, selectedTab)); }

    private void applyResults(ClientSearch.Query.Results results) {
        filteredRecipes.clear();
        rowInfo.clear();
        filteredRecipes.addAll(results.recipes());
        tabs = results.tabs();
        if (selectedTab != null && tabs.stream().noneMatch(t -> t.categoryId().equals(selectedTab))) selectedTab = null;
        cursor = 0;
        mouseCursor = Toggle.OFF;
    }

    /** Whether the search came from a wire's slot, so the Take from Outside / Send Out row shows above the results. */
    private boolean outsideRow() { return contextualWireTarget != null && contextualWireTarget.sourceStack() != null; }
    /** The lit row, kept inside the results; -1 is the outside row. Only call with a row present. */
    private int cursorIndex() { return clamp(cursor, outsideRow() ? -1 : 0, filteredRecipes.size() - 1); }

    /** Up/Down: moves the lit row, scrolls it into view and shows its preview (its place is taken when drawn). */
    private void moveCursor(int step) {
        cursor = clamp(cursorIndex() + step, outsideRow() ? -1 : 0, filteredRecipes.size() - 1);
        mouseCursor = Toggle.OFF;
        if (cursor < 0) { stickyHoverRecipe = null; }
        else {
            scroll.show(cursor);
            stickyHoverRecipe = filteredRecipes.get(cursor);
        }
    }

    /** Take from Outside / Send Out: a source or drain tile where the wire was dropped, wired to its slot. */
    private void addOutside() {
        ContextualWireTarget target = contextualWireTarget;
        parent.actionHandler.addOutsideTile(target.sourceNode(), target.sourceSide(), target.sourcePortIdx(), target.sourceStack(), target.canvasX(), target.canvasY());
        hide();
    }

    @Override public GuiEventListener getFocusedWidget() {
        if (filterDialog.visible == Toggle.ON) {
            EditBox fb = filterDialog.searchBox;
            if (fb != null && fb.isFocused() && fb.isVisible()) return fb;
        }
        return searchBox.isFocused() && searchBox.isVisible() ? searchBox : null;
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) { return mouseClicked(mouseX, mouseY, button, parent.width, parent.height); }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (visible == Toggle.OFF) return false;
        if (filterDialog.visible == Toggle.ON) return filterDialog.mouseClicked(mouseX, mouseY, button, screenWidth, screenHeight);
        Layout l = layout();
        if (stickyHoverRecipe != null) {
            int[] b = ClientSearchPreview.calculatePreviewBounds(stickyHoverRecipe, l.x(), l.y(), l.w(), l.h(), stickyHoverRowY, screenWidth, screenHeight);
            if (b != null && ClientDialog.inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                Object ingredient = ClientSearchPreview.getHoveredIngredient(stickyHoverRecipe, l.x(), l.y(), l.w(), l.h(), stickyHoverRowY, (int) mouseX, (int) mouseY, screenWidth, screenHeight);
                if (ingredient != null && button == 0) Viewer.getActiveAdapter().handleHoveredIngredientClick(ingredient, searchBox);
                else if (ingredient != null && button == 1) Viewer.getActiveAdapter().handleHoveredIngredientLookup(ingredient, Toggle.OFF);
                return true;
            }
        }
        if (!ClientDialog.inside(mouseX, mouseY, l.x(), l.y(), l.w(), l.h())) {
            hide();
            return true;
        }
        kit.click(mouseX, mouseY, button);
        searchBox.setFocused(true); // typing always goes to the search box
        return true;
    }

    private void toggleFavorite(CoreModelRecipe.Searchable sr) {
        if (sr.recipe() == null) return;
        ClientSearch.Cache.toggleFavoriteRecipe(sr.recipe());
        updateSearchResultsSynchronously(searchBox.getValue());
        mouseCursor = Toggle.ON; // the light stays on the row just clicked
    }

    private void pick(CoreModelRecipe.Searchable sr) {
        if (switchTargetNode != null) {
            CoreModelNode template = Viewer.getActiveAdapter().convertToNode(sr.recipe());
            if (template != null) parent.actionHandler.switchNodeRecipe(switchTargetNode, template);
            hide();
        }
        else { addRecipeAt(sr, parent.width, parent.height); }
    }

    private void addRecipeAt(CoreModelRecipe.Searchable sr, int screenWidth, int screenHeight) {
        ContextualWireTarget target = contextualWireTarget;
        double spawnX, spawnY;
        if (target != null) {
            spawnX = target.sourceSide() == Side.INPUT ? target.canvasX() - CoreModelNode.DEFAULT_CARD_WIDTH : target.canvasX();
            spawnY = target.canvasY() - 30;
        } else if (hasTargetSpawnPos == Toggle.ON) {
            spawnX = targetSpawnCanvasX - CoreModelNode.DEFAULT_CARD_WIDTH / 2.0;
            spawnY = targetSpawnCanvasY - 30;
        } else {
            double[] center = ClientGuiScreen.getNextNodeCenterPosition(screenWidth, screenHeight);
            spawnX = center[0];
            spawnY = center[1];
        }
        var nodes = Viewer.placeRecipe(sr.recipe(), spawnX, spawnY);
        if (nodes.isEmpty()) { CalcBoardMod.LOGGER.warn("[GTCalcBoard] [UI] Failed to convert recipe to CoreModelNode: {}", sr.displayName()); }
        else if (target != null) {
            Spawner.linkContextualWire(parent, target, target.sourceSide() == Side.INPUT ? nodes.get(nodes.size() - 1) : nodes.get(0));
            contextualWireTarget = null;
        }
        parent.rebuildWidgets();
        hide();
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (visible == Toggle.OFF) return false;
        if (filterDialog.visible == Toggle.ON) return filterDialog.mouseScrolled(mouseX, mouseY, delta, parent.width, parent.height);
        Layout l = layout();
        if (l.hasTabs() == Toggle.ON && ClientDialog.inside(mouseX, mouseY, l.listX(), l.tabY(), l.listW(), TAB_H)) {
            tabScroll = Math.max(0, tabScroll - (int) Math.signum(delta) * 40); // the upper bound is applied when drawing
        }
        else if (kit.scroll(mouseX, mouseY, delta * 2)) { mouseCursor = Toggle.ON; }
        return true;
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (visible == Toggle.OFF) return false;
        if (filterDialog.visible == Toggle.ON) return filterDialog.keyPressed(keyCode, scanCode, modifiers);
        boolean any = !filteredRecipes.isEmpty() || outsideRow();
        // Enter does what a click on the lit row does; Up/Down move the light
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) hide();
        else if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && any) {
            if (cursorIndex() < 0) { addOutside(); }
            else { pick(filteredRecipes.get(cursorIndex())); }
        }
        else if ((keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) && any) moveCursor(keyCode == GLFW.GLFW_KEY_DOWN ? 1 : -1);
        else if (!lookUpPreviewIngredient(keyCode)) searchBox.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    /** R / U look up the recipes or uses of the ingredient hovered in the preview card. */
    private boolean lookUpPreviewIngredient(int keyCode) {
        if ((keyCode != GLFW.GLFW_KEY_R && keyCode != GLFW.GLFW_KEY_U) || stickyHoverRecipe == null) return false;
        Layout l = layout();
        var ingredient = ClientSearchPreview.getHoveredIngredient(stickyHoverRecipe, l.x(), l.y(), l.w(), l.h(), stickyHoverRowY, lastMouseX, lastMouseY, parent.width, parent.height);
        return ingredient != null && Viewer.getActiveAdapter().handleHoveredIngredientLookup(ingredient, keyCode == GLFW.GLFW_KEY_R ? Toggle.ON : Toggle.OFF);
    }

    @Override public boolean charTyped(char codePoint, int modifiers) {
        if (visible == Toggle.OFF) return false;
        if (filterDialog.visible == Toggle.ON) return filterDialog.charTyped(codePoint, modifiers);
        return searchBox.charTyped(codePoint, modifiers);
    }

    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) { return visible == Toggle.ON && (filterDialog.kit.drag(mouseY) || kit.drag(mouseY)); }
    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) { return filterDialog.kit.release() || kit.release(); }
    public void destroy() { ClientSearch.Cache.unregisterFavoritesListener(refreshIfVisible); }

    /** "20 s · 2 EU/t" for a result row; empty when the recipe has neither. */
    private String rowInfo(CoreModelRecipe.Searchable sr) {
        return rowInfo.computeIfAbsent(sr, k -> {
            CoreModelNode node;
            try { node = Spawner.convertRecipeToNode(k.recipe()); } catch (RuntimeException e) { return ""; }
            if (node == null) return "";
            var parts = new ArrayList<String>();
            double seconds = node.getBaseDurationTicks() / TICKS_PER_SECOND;
            if (seconds > 0) { parts.add((seconds == Math.rint(seconds) ? String.valueOf((long) seconds) : fmt("%.2f", seconds)) + " s"); }
            double power = Math.abs(node.getBaseEUt());
            if (power > 0) {
                String unit = node.getEnergyType() != null ? node.getEnergyType().unitLabel : "EU/t";
                parts.add((node.isGenerator() ? "+" : "") + CoreUtil.Numbers.formatCompactNumber(power) + " " + unit);
            }
            return String.join(" · ", parts);
        });
    }

    // ---- Rendering ----
    @Override public void renderModal(ClientDialog.ModalContext context) {
        if (visible == Toggle.OFF) return;
        int sw = context.screenWidth(), sh = context.screenHeight();
        int mouseX = context.mouseX(), mouseY = context.mouseY();
        // Retry if the recipe viewer was not ready yet when the dialog opened
        if (ClientSearch.Cache.GLOBAL_CACHED == Toggle.OFF && ClientSearch.Cache.IS_CACHING == Toggle.OFF) ClientSearch.Cache.ensureGlobalRecipesCachedAsync(refreshIfVisible);
        // Refresh when background indexing finishes or the recipe cache changes
        if (ClientSearch.Cache.GLOBAL_VERSION != lastObservedGlobalVersion) {
            lastObservedGlobalVersion = ClientSearch.Cache.GLOBAL_VERSION;
            onSearchQueryChanged(searchBox.getValue());
        }
        if (mouseX != lastMouseX || mouseY != lastMouseY) mouseCursor = Toggle.ON;
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        GuiGraphics g = context.graphics();
        g.pose().pushPose();
        g.pose().translate(0, 0, 600);
        boolean busy = filterDialog.visible == Toggle.ON;
        ClientDialog.Kit k = kit.begin(g, busy ? -10_000 : mouseX, busy ? -10_000 : mouseY);
        Layout l = layout();
        k.frame(l.x(), l.y(), l.w(), l.h(), k.fit(headerTitle(), l.w() - 36));
        k.closeBox(l.x() + l.w() - 18, l.y() + 3, this::hide);
        // Search box and the help, favorites and filter buttons
        int btnY = l.y() + 30;
        k.input(searchBox, l.listX(), btnY, l.searchW(), TOP_BTN_H);
        topButton(k, text("gui.gtcalcboard.search.help_btn"), l.helpBtnX(), btnY, l.helpW(), Toggle.OFF, "gui.gtcalcboard.search.help_tooltip", () -> {
            hide();
            if (parent.dialogManager.guideDialog != null) parent.dialogManager.guideDialog.openCategory(ClientTutorialUi.Guide.GuideCategory.SEARCH);
        });
        topButton(k, showFavoritesOnly == Toggle.ON ? "★" : "☆", l.favBtnX(), btnY, TOP_BTN_W, showFavoritesOnly, "gui.gtcalcboard.filter.favorites_tooltip", () -> {
            showFavoritesOnly = showFavoritesOnly.other();
            updateSearchResultsSynchronously(searchBox.getValue());
        });
        topButton(k, text("gui.gtcalcboard.filter.btn"), l.filterBtnX(), btnY, l.filterW(),
                ClientSearchFilter.Config.getInstance().getExcludedCategories().isEmpty() ? Toggle.OFF : Toggle.ON, "gui.gtcalcboard.filter.btn_tooltip", () -> {
            filterDialog.updateCategories(ClientSearch.discoverCategories(ClientSearch.Cache.getGlobalRecipes()));
            filterDialog.setVisible(Toggle.ON);
        });
        if (l.hasTabs() == Toggle.ON) renderTabs(k, l);
        if (l.hasOutside() == Toggle.ON) renderOutsideRow(k, l);
        k.list(scroll, filteredRecipes, l.listX(), l.listY(), l.listW(), l.listH(), ROW_HEIGHT, (sr, i, x, y, w) -> {
            // Once the mouse moves, the row under it takes the light and shows its preview
            if (mouseCursor == Toggle.ON && k.hover(x, y, w, ROW_HEIGHT)) {
                cursor = i;
                stickyHoverRecipe = sr;
            }
            if (sr == stickyHoverRecipe) stickyHoverRowY = y;
            renderRow(k, sr, x, y, w, i == cursorIndex() ? Toggle.ON : Toggle.OFF);
        });
        if (filteredRecipes.isEmpty()) renderEmptyList(k, l);
        k.hint(text(switchTargetNode != null ? "gui.gtcalcboard.search.hint_switch" : "gui.gtcalcboard.search.hint"), l.listX(), l.y() + l.h() - 14, l.listW());
        renderPreview(g, l, mouseX, mouseY, sw, sh);
        if (k.tooltip != null) ClientRenderTooltips.Board.renderComponentTooltip(g, k.font, k.tooltip, mouseX, mouseY);
        g.pose().popPose();
        if (filterDialog.visible == Toggle.ON) filterDialog.render(g, mouseX, mouseY, sw, sh);
    }

    /** One of the small buttons beside the search box, with its tooltip (split into lines on "\n"). */
    private static void topButton(ClientDialog.Kit k, String label, int x, int y, int w, Toggle on, String tooltipKey, Runnable action) {
        if (k.tab(label, x, y, w, TOP_BTN_H, on, action)) { k.tooltip = Arrays.stream(text(tooltipKey).split("\n")).<Component>map(Component::literal).toList(); }
    }

    /** The preview card stays while the mouse is near the dialog or the card. */
    private void renderPreview(GuiGraphics g, Layout l, int mouseX, int mouseY, int sw, int sh) {
        if (stickyHoverRecipe == null) return;
        int[] b = ClientSearchPreview.calculatePreviewBounds(stickyHoverRecipe, l.x(), l.y(), l.w(), l.h(), stickyHoverRowY, sw, sh);
        if (b == null || mouseX < Math.min(l.x(), b[0]) - 16 || mouseX > Math.max(l.x() + l.w(), b[0] + b[2]) + 16 || mouseY < Math.min(l.y(), b[1]) - 16 || mouseY > Math.max(l.y() + l.h(), b[1] + b[3]) + 16) { stickyHoverRecipe = null; }
        else if (filterDialog.visible == Toggle.OFF) { ClientSearchPreview.renderPreview(g, stickyHoverRecipe, l.x(), l.y(), l.w(), l.h(), stickyHoverRowY, mouseX, mouseY, 0, sw, sh); }
    }

    private String headerTitle() {
        if (switchTargetNode != null) return text("gui.gtcalcboard.switch_recipe.title", switchTargetNode.name);
        ContextualWireTarget target = contextualWireTarget;
        if (target == null) return text("gui.gtcalcboard.hotkey_hud.add");
        String stackName = target.sourceStack() != null ? target.sourceStack().getDisplayName() : "Item";
        return text(target.sourceSide() == Side.INPUT ? "gui.gtcalcboard.search.producers_for" : "gui.gtcalcboard.search.consumers_for", stackName);
    }

    /** The first row when the search came from a wire: Take from Outside for an input, Send Out for an output, with the item and the rate it would be set to. */
    private void renderOutsideRow(ClientDialog.Kit k, Layout l) {
        ContextualWireTarget target = contextualWireTarget;
        int x = l.listX(), y = l.outsideY(), w = l.listW();
        if (mouseCursor == Toggle.ON && k.hover(x, y, w, OUTSIDE_H)) {
            cursor = -1;
            stickyHoverRecipe = null;
        }
        k.hit(x, y, w, OUTSIDE_H, this::addOutside);
        boolean lit = cursorIndex() < 0;
        k.box(x, y, w, OUTSIDE_H, lit ? Theme.ROW_HOVER : Theme.CARD, lit ? Theme.HOVER_LINE : Theme.CARD_LINE);
        Side side = target.sourceSide();
        ClientRender.Ingredients.render(k.g, target.sourceStack(), x + 4, y + 4);
        double rate = ClientGuiActions.missingRate(parent.getGraph(), target.sourceNode(), side, target.sourcePortIdx());
        int end = k.text(text(side == Side.INPUT ? "gui.gtcalcboard.menu.take_from_outside" : "gui.gtcalcboard.menu.send_out"), x + 26, y + 8, side == Side.INPUT ? Theme.INPUT : Theme.OUTPUT);
        String what = rate > CoreUtil.Numbers.EPS ? ClientGuiFormat.formatRate(rate, target.sourceStack()) : text(side == Side.INPUT ? "gui.gtcalcboard.search.outside_endless" : "gui.gtcalcboard.search.outside_void");
        k.text(k.fit(target.sourceStack().getDisplayName() + " · " + what, x + w - end - 12), end + 8, y + 8, Theme.MUTED);
    }

    /** No results: the loading bar while recipes are still being read, else "no matching recipes". */
    private static void renderEmptyList(ClientDialog.Kit k, Layout l) {
        int centerX = l.listX() + l.listW() / 2, centerY = l.listY() + l.listH() / 2;
        if (ClientSearch.Cache.getCachedRecipeCount() > 0 && ClientSearch.Cache.GLOBAL_CACHED == Toggle.ON) {
            k.textCenter(text("gui.gtcalcboard.no_matching_recipes"), centerX, centerY - 4, Theme.MUTED);
            return;
        }
        var progress = ClientSearch.Cache.CACHING_PROGRESS;
        String dots = ".".repeat((int) ((System.currentTimeMillis() / 400L) % 4));
        k.textCenter(text("gui.gtcalcboard.loading_recipes_phase", progress.phase().number(), ClientSearch.Cache.LoadPhase.values().length, text(progress.phase().key())) + dots, centerX, centerY - 20, Theme.SELECTED);
        int barW = Math.min(220, l.listW() - 40), barX = centerX - barW / 2, barY = centerY - 4;
        k.box(barX, barY, barW, 6, Theme.PANEL, Theme.CARD_LINE);
        float fillRatio = Math.max(0.15f, (float) progress.phase().number() / ClientSearch.Cache.LoadPhase.values().length);
        k.g.fill(barX + 1, barY + 1, barX + (int) (barW * fillRatio) - 1, barY + 5, Theme.SELECTED);
        if (!blank(progress.detail())) k.textCenter(progress.detail(), centerX, centerY + 8, Theme.MUTED);
        k.textCenter(text("gui.gtcalcboard.loading_recipe_phase_hint"), centerX, centerY + 20, Theme.FAINT);
    }

    /** A result row: the whole row adds the recipe, the star or a right-click makes it a favourite. */
    private void renderRow(ClientDialog.Kit k, CoreModelRecipe.Searchable sr, int x, int y, int w, Toggle lit) {
        ContextualWireTarget target = contextualWireTarget;
        String query = searchBox.getValue().trim();
        boolean isDefault = CoreUtil.ModCompat.isEmiLoaded() && ViewerEmi.Search.isDefaultRecipe(sr.recipe(), target != null ? Toggle.ON : Toggle.OFF, queryEngine.currentContextualDefaultRecipeId, query.isEmpty() ? Toggle.OFF : Toggle.ON, query);
        k.hit(x, y, w, ROW_HEIGHT, () -> pick(sr));
        k.rightHit(x, y, w, ROW_HEIGHT, () -> toggleFavorite(sr));
        if (lit == Toggle.ON) {
            k.g.fill(x, y, x + w, y + ROW_HEIGHT, Theme.ROW_HOVER);
            k.g.renderOutline(x, y, w, ROW_HEIGHT, Theme.HOVER_LINE);
        }
        // The recipe EMI would pick gets an amber bar on its left edge.
        if (isDefault) k.g.fill(x, y, x + 2, y + ROW_HEIGHT, Theme.SELECTED);
        boolean hasStack = target != null && target.sourceStack() != null;
        ClientSearch.MatchedOutputResult matched = ClientSearch.findMatchedOutput(sr, queryEngine.currentParsedQuery, hasStack ? target.sourceStack().id : null, hasStack ? target.sourceStack().getDisplayName() : null);
        ResourceLocation matchedId = matched != null ? matched.id() : null;
        String matchedName = matched != null ? matched.name() : null;
        int iconW = Viewer.getActiveAdapter().renderRowIcon(k.g, k.font, sr.recipe(), x - 1, y - 1, matchedId, matchedName);
        // Name first. Second line: recipe type (unless its tab is open), time and power, matched output.
        String name = sr.displayName();
        var second = new ArrayList<String>();
        String cat = !sr.categoryName().isEmpty() ? sr.categoryName() : sr.categoryId();
        if (selectedTab == null && !cat.isEmpty()) second.add(cat);
        String info = rowInfo(sr);
        if (!info.isEmpty()) second.add(info);
        if (!blank(matchedName) && !matchedName.equalsIgnoreCase(name)) second.add(matchedName);
        String line1 = (sr.isSupported() == Toggle.ON ? "" : "[" + text("gui.gtcalcboard.search.badge.unsupported") + "] ") + name;
        int starX = x + w - 20, starY = y + 7;
        int textX = x - 1 + Math.max(58, iconW + 4), maxTextW = starX - 4 - textX;
        if (maxTextW > 20) {
            k.text(k.fit(line1, maxTextW), textX, y + 5, isDefault ? Theme.SELECTED : Theme.TEXT);
            k.text(k.fit(String.join(" · ", second), maxTextW), textX, y + 17, Theme.MUTED);
        }
        // Favourite star at the right edge: shown when it is a favourite or the row is lit
        boolean isFav = ClientSearch.Cache.isRecipeFavorite(sr.recipe());
        boolean starHover = k.hit(starX, starY, 16, 18, () -> toggleFavorite(sr));
        if (starHover) Theme.hoverBox(k.g, starX, starY, 16, 18);
        if (isFav || starHover || lit == Toggle.ON) k.text(isFav ? "★" : "☆", starX + 4, starY + 5, isFav ? Theme.SELECTED : starHover ? Theme.TEXT : Theme.FAINT);
    }

    /** The machine tab row: All, then one chip per recipe type; the chosen one lit up. Scrolls sideways when too long. */
    private void renderTabs(ClientDialog.Kit k, Layout l) {
        int rowX = l.listX(), rowW = l.listW(), y = l.tabY();
        List<String> ids = new ArrayList<>(), names = new ArrayList<>(), counts = new ArrayList<>();
        ids.add(null);
        names.add(text("gui.gtcalcboard.search.tab_all"));
        counts.add(String.valueOf(tabs.stream().mapToInt(ClientSearch.Query.Tab::count).sum()));
        for (ClientSearch.Query.Tab t : tabs) {
            ids.add(t.categoryId());
            names.add(t.name());
            counts.add(String.valueOf(t.count()));
        }
        int total = -3;
        for (int i = 0; i < ids.size(); i++) total += k.font.width(names.get(i)) + k.font.width(counts.get(i)) + 17;
        int maxTabScroll = Math.max(0, total - rowW);
        tabScroll = Math.min(tabScroll, maxTabScroll);
        k.g.enableScissor(rowX, y, rowX + rowW, y + TAB_H);
        for (int i = 0, cx = rowX - tabScroll; i < ids.size(); i++) {
            String id = ids.get(i);
            int cw = k.font.width(names.get(i)) + k.font.width(counts.get(i)) + 14;
            if (cx + cw >= rowX && cx <= rowX + rowW) {
                boolean on = Objects.equals(id, selectedTab);
                boolean hover = k.hit(Math.max(cx, rowX), y, Math.min(cx + cw, rowX + rowW) - Math.max(cx, rowX), TAB_H, on ? null : () -> {
                    selectedTab = id;
                    scroll.toTop();
                    updateSearchResultsSynchronously(searchBox.getValue());
                });
                k.box(cx, y, cw, TAB_H, hover ? Theme.ROW_HOVER : Theme.CARD, on ? Theme.SELECTED : hover ? Theme.HOVER_LINE : Theme.CARD_LINE);
                int end = k.text(names.get(i), cx + 5, y + 3, on ? Theme.SELECTED : Theme.TEXT);
                k.text(counts.get(i), end + 4, y + 3, Theme.FAINT);
            }
            cx += cw + 3;
        }
        k.g.disableScissor();
        // The arrows cover the cut-off tab at each end; a click scrolls the tabs.
        if (tabScroll > 0) tabArrow(k, rowX, y, "<", () -> tabScroll = Math.max(0, tabScroll - 120));
        if (tabScroll < maxTabScroll) tabArrow(k, rowX + rowW - TAB_ARROW_W, y, ">", () -> tabScroll += 120);
    }

    private static void tabArrow(ClientDialog.Kit k, int x, int y, String glyph, Runnable action) {
        k.g.fill(x - 4, y, x + TAB_ARROW_W + 4, y + TAB_H, Theme.PANEL);
        k.tab(glyph, x, y, TAB_ARROW_W, TAB_H, Toggle.OFF, action);
    }

    public static final class Spawner {
        private Spawner() {}

        /** Wires the new node to the slot the search was started from, with Balance when Shift was held. */
        public static void linkContextualWire(ClientGuiScreen parent, ContextualWireTarget target, CoreModelNode node) {
            CoreModelNode sourceNode = target.sourceNode();
            boolean forward = target.sourceSide() == Side.OUTPUT; // from the source's output into the new node
            int idx = forward ? findMatchedInputIndex(node, target.sourceStack()) : findMatchedOutputIndex(node, target.sourceStack());
            if (idx < 0) return;
            CoreModelGraph graph = parent.getGraph();
            String fromId = forward ? sourceNode.id : node.id;
            int fromIdx = forward ? target.sourcePortIdx() : idx;
            String toId = forward ? node.id : sourceNode.id;
            int toIdx = forward ? idx : target.sourcePortIdx();
            CoreModelGraph.ConnectionEdge newEdge = new CoreModelGraph.ConnectionEdge(fromId, fromIdx, toId, toIdx);
            graph.addConnection(fromId, fromIdx, toId, toIdx);
            Double oldMachineCount = null;
            Double newMachineCount = null;
            if (target.shiftBalance() == Toggle.ON) {
                oldMachineCount = node.getMachineCount();
                double matched = forward ? CoreSolverBalance.calculateConsumerMatchCount(graph, sourceNode, target.sourcePortIdx(), node, idx) : CoreSolverBalance.calculateProducerMatchCount(graph, node, idx, sourceNode, target.sourcePortIdx());
                newMachineCount = matched;
                node.setMachineCount(matched);
                ClientGuiWidgets.Notice.show(Component.empty().append(Component.literal("⚡ ").withStyle(s -> s.withColor(Theme.POWER))).append(Component.translatable("message.gtcalcboard.shift_connect_matched", node.name, fmt("%.0f", matched))));
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
            } else {
                CoreModelNode from = forward ? sourceNode : node;
                CoreModelNode to = forward ? node : sourceNode;
                ClientGuiWidgets.Notice.show(Component.empty().append(Component.literal("✔ ").withStyle(s -> s.withColor(Theme.POWER))).append(Component.translatable("gui.gtcalcboard.toast.drag_auto_connected", from.name, to.name)));
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            }
            parent.recordCommand(new CoreHistory.ConnectWire(newEdge, target.shiftBalance() == Toggle.ON ? node.id : null, oldMachineCount, newMachineCount));
            ClientTutorial.INSTANCE.onWireConnected(target.shiftBalance());
        }

        public static CoreModelNode convertRecipeToNode(Object recipe) {
            if (recipe instanceof Supplier<?> supp) { return supp.get() instanceof CoreModelNode rn ? rn : null; }
            if (recipe instanceof CoreModelNode rn) { return rn.copy(); }
            CoreModelNode node = Viewer.getActiveAdapter().convertToNode(recipe);
            if (node == null && recipe instanceof ViewerJei.Wrapper<?> jrw) { return ViewerJei.Converter.convert(jrw); }
            return node;
        }

        static int findMatchedInputIndex(CoreModelNode node, CoreModelRecipe.Stack sourceStack) {
            for (int inIdx = 0; inIdx < node.inputs.size(); inIdx++) {
                CoreModelRecipe.Stack in = node.inputs.get(inIdx);
                if (in.equals(sourceStack) || in.matchesOrAlternative(sourceStack) || (in.isStressUnit() && sourceStack.isStressUnit())) {
                    if (!in.equals(sourceStack) && !in.isStressUnit()) { in.selectAlternative(sourceStack.id); }
                    return inIdx;
                }
            }
            return -1;
        }

        static int findMatchedOutputIndex(CoreModelNode node, CoreModelRecipe.Stack sourceStack) {
            for (int outIdx = 0; outIdx < node.outputs.size(); outIdx++) {
                CoreModelRecipe.Stack out = node.outputs.get(outIdx);
                if (out.equals(sourceStack) || sourceStack.matchesOrAlternative(out) || (out.isStressUnit() && sourceStack.isStressUnit())) {
                    if (!out.equals(sourceStack) && !out.isStressUnit()) { sourceStack.selectAlternative(out.id); }
                    return outIdx;
                }
            }
            return -1;
        }
    }
}
