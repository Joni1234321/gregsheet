package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.*;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import java.util.function.*;
import java.util.stream.IntStream;

/**
 * Machine settings dialog. Top to bottom: title bar buttons, the machine's own header controls (from {@link CompatGui}),
 * the installed add-ons tray, the category chips, and a lower body that shows the add-on catalog or a special view
 * (custom add-on, recipe override, threading helix, Create boiler, MCF modules, bacteria stats).
 * Everything is drawn with one Kit, so a click runs the part under the mouse and then {@link #changed()}.
 * The whole dialog is drawn scaled by the font scale, so mouse positions are turned into dialog space first.
 */
public class ClientDialogMachine implements ClientDialog.Modal {

    private static final int DIALOG_WIDTH = 500;
    private static final int DIALOG_HEIGHT = 295;

    public final ClientGuiScreen parent;
    private CoreModelNode node;
    private boolean visible = false;
    private final Kit kit = new Kit();
    /** The mouse button of the click being handled: a right click steps back, removes, or opens the machine picker. */
    int button;
    /** What the wheel does over the part under the mouse; set while drawing. */
    DoubleConsumer wheel;
    /** The text boxes drawn last frame: only these take clicks and keys. */
    private final List<EditBox> boxes = new ArrayList<>();

    public CoreCatalogAddon.Category selectedCategory = null;

    private final ClientDialogAddons.ActiveAddons activeAddonsView = new ClientDialogAddons.ActiveAddons(this);
    private final ClientDialogAddons.CatalogView addonCatalogView = new ClientDialogAddons.CatalogView(this);
    private final ClientDialogAddons.CustomAddon customAddonBuilderView = new ClientDialogAddons.CustomAddon(this);
    private final ClientDialogMachineViews.ThreadingHelix threadingHelixView = new ClientDialogMachineViews.ThreadingHelix(this);
    private final ClientDialogMachineViews.Mcf mcfConfigView = new ClientDialogMachineViews.Mcf(this);
    private final ClientDialogMachineViews.RecipeOverride recipeOverrideView = new ClientDialogMachineViews.RecipeOverride(this);

    private final ChipRow categoryChips = new ChipRow();
    /** Two rows for the machine's header: controllers, then coils, reflectors or heating fluids. */
    final ChipRow[] headerChips = {new ChipRow(), new ChipRow()};
    private ChipRow pressedRow;
    private Runnable pressedChip;
    private double dragged;

    private boolean wasReady = false;
    private boolean wasExhaustiveComplete = false;
    private long lastObservedCatalogVersion = -1;
    public List<Component> deferredTooltip = null;
    private Runnable onCloseCallback = null;

    /** Dialog zoom; each step's name is in the lang files under font_scale. */
    private enum FontScale {
        MINI(0.75f), COMPACT(0.85f), NORMAL(1.0f), LARGE(1.15f), HUGE(1.30f);

        private final float scale;

        FontScale(float scale) {
            this.scale = scale;
        }

        String label() {
            return String.format(Locale.ROOT, "%.2fx", scale);
        }

        String key() {
            return "gui.gtcalcboard.font_scale." + name().toLowerCase(Locale.ROOT);
        }

        FontScale step(int by) {
            FontScale[] vals = values();
            return vals[(ordinal() + by + vals.length) % vals.length];
        }
    }

    private static FontScale currentFontScale = FontScale.NORMAL;

    /** Which view fills the lower body of the dialog. */
    private enum Body { CUSTOM, OVERRIDE, THREADING, BOILER, MCF, BACTERIA, CATALOG }

    /** Mouse position in the scaled dialog space, and the dialog rectangle. */
    private record Frame(int mX, int mY, int x, int y, int w, int h) {}

    /**
     * A row of chips that scrolls sideways with the wheel, by dragging, or with the arrows at its ends.
     * A chip is picked when the mouse is released, so that dragging does not pick one.
     */
    static final class ChipRow {

        /** problem chips are red: they can't run the recipe. The tooltip may be null. */
        record Chip(String label, boolean selected, boolean problem, Runnable pick, Supplier<List<Component>> tooltip) {}

        private double scroll, max;
        /** Scroll to the selected chip at the next draw. */
        private boolean reveal;

        void scrollBy(double by) {
            scroll = Math.max(0, Math.min(max, scroll + by));
        }

        void draw(ClientDialogMachine d, Kit k, List<Chip> chips, int x, int y, int w, int h, int minW) {
            int[] widths = chips.stream().mapToInt(c -> Math.max(minW, k.font.width(c.label()) + 12)).toArray();
            int total = IntStream.of(widths).sum() + 4 * (widths.length - 1);
            boolean arrows = total > w;
            int left = x + (arrows ? 14 : 0), areaW = w - (arrows ? 28 : 0);
            max = Math.max(0, total - areaW);
            if (reveal) {
                int at = 0;
                for (int i = 0; i < widths.length; i++) {
                    if (chips.get(i).selected()) scroll = Math.max(at + widths[i] - areaW, Math.min(scroll, at));
                    at += widths[i] + 4;
                }
                reveal = false;
            }
            scrollBy(0);
            if (arrows) {
                k.button("◀", x, y, 12, h, scroll > 0 ? () -> scrollBy(-areaW * 0.75) : null);
                k.button("▶", x + w - 12, y, 12, h, scroll < max ? () -> scrollBy(areaW * 0.75) : null);
            }
            if (k.hover(x, y, w, h)) d.wheel = delta -> scrollBy(-delta * 24);

            d.enableScaledScissor(k.g, left, y, left + areaW, y + h);
            int cx = left - (int) scroll;
            for (int i = 0; i < widths.length; i++) {
                Chip c = chips.get(i);
                int from = Math.max(cx, left), to = Math.min(cx + widths[i], left + areaW);
                if (to > from) {
                    boolean hov = k.hit(from, y, to - from, h, () -> d.press(this, c.pick()));
                    if (c.problem()) {
                        k.box(cx, y, widths[i], h, hov ? Theme.CARD_LINE : Theme.CARD, c.selected() ? Theme.SELECTED : Theme.PROBLEM);
                        k.textCenter(c.label(), cx + widths[i] / 2, y + (h - 8) / 2, Theme.PROBLEM);
                    } else {
                        k.tab(c.label(), cx, y, widths[i], h, c.selected(), null);
                    }
                    if (hov && c.tooltip() != null) d.deferredTooltip = c.tooltip().get();
                }
                cx += widths[i] + 4;
            }
            k.g.disableScissor();
        }
    }

    public ClientDialogMachine(ClientGuiScreen parent) {
        this.parent = parent;
    }

    /** One tooltip or message line in a Theme colour. */
    static MutableComponent line(int color, String text) {
        return Component.literal(text).withStyle(s -> s.withColor(color));
    }

    public void setSelectedCategory(CoreCatalogAddon.Category category) {
        this.selectedCategory = category;
        addonCatalogView.invalidateCache();
        categoryChips.reveal = true;
    }

    public void open(CoreModelNode node, CoreCatalogAddon.Category initialCategory, Runnable onCloseCallback) {
        this.onCloseCallback = onCloseCallback;
        this.visible = true;
        this.selectedCategory = initialCategory != null ? initialCategory : getDefaultCategoryForNode(node);
        this.pressedRow = null;
        this.pressedChip = null;

        CoreCatalogAddon.Catalog catalog = CoreCatalogAddon.Catalog.getInstance();
        this.lastObservedCatalogVersion = catalog.catalogVersion;
        this.wasReady = catalog.isFastLoaded && CoreCatalogCapabilities.INSTANCE.isBaked();
        this.wasExhaustiveComplete = catalog.isExhaustiveScanComplete;
        rebind(node);
    }

    public void rebind(CoreModelNode node) {
        this.node = node;
        if (node == null) return;

        addonCatalogView.invalidateCache();
        // Keep the selected category only if this machine offers it
        List<CoreCatalogAddon.Category> validCats = addonCatalogView.categories(node);
        if (selectedCategory != null && !validCats.contains(selectedCategory)) {
            selectedCategory = getDefaultCategoryForNode(node);
            if (selectedCategory != null && !validCats.contains(selectedCategory)) selectedCategory = null;
        }
        resetCombustionParallel();

        activeAddonsView.resetScroll();
        addonCatalogView.init();
        customAddonBuilderView.init();
        recipeOverrideView.init(node);
        categoryChips.reveal = true;
        for (ChipRow row : headerChips) row.reveal = true;
        CompatStarTech.syncThreadingAddons(node);
    }

    private static CoreCatalogAddon.Category getDefaultCategoryForNode(CoreModelNode node) {
        if (Boolean.TRUE.equals(node.properties.get(CoreModelProps.IS_GENERIC_UNSUPPORTED))) return CoreCatalogAddon.Category.MANUAL_OVERRIDE;
        if (CompatCreate.Properties.isCreateBoiler(node)) return CoreCatalogAddon.Category.HEATER;
        if (CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock()) return CoreCatalogAddon.Category.ROTOR;
        if (CompatGregtechCombustion.isModularCombustionFrame(node)) return CoreCatalogAddon.Category.MCF_MODULE;
        if (CompatStarTech.Reflection.isBacterialHarvester(node)) return CoreCatalogAddon.Category.BACTERIA_STATS;
        if (CoreCatalogAddon.isCombustionMachine(node) && node.isMultiblock()) return CoreCatalogAddon.Category.MULTIBLOCK_TRAIT;
        return null;
    }

    /** Combustion engines never run in parallel. */
    private void resetCombustionParallel() {
        if (!CompatGregtechCombustion.isCombustionEngine(node)) return;
        node.setParallel(1);
        node.setCustomParallel(0);
    }

    public void close() {
        syncCompoundIfApplicable();
        this.visible = false;
        if (onCloseCallback != null) {
            onCloseCallback.run();
            this.onCloseCallback = null;
        }
        parent.markSummaryDirty();
        parent.rebuildWidgets();
    }

    public boolean isVisible() {
        return visible;
    }

    private static Frame frame(double mouseX, double mouseY, int screenWidth, int screenHeight) {
        float scale = currentFontScale.scale;
        int cx = screenWidth / 2;
        int cy = screenHeight / 2;
        int w = Math.min(680, Math.max(DIALOG_WIDTH, screenWidth - 24));
        int h = Math.min(480, Math.max(DIALOG_HEIGHT, screenHeight - 24));
        return new Frame((int) Math.round((mouseX - cx) / scale + cx), (int) Math.round((mouseY - cy) / scale + cy),
                (screenWidth - w) / 2, (screenHeight - h) / 2, w, h);
    }

    private Body body() {
        if (selectedCategory == CoreCatalogAddon.Category.CUSTOM) return Body.CUSTOM;
        if (selectedCategory == CoreCatalogAddon.Category.MANUAL_OVERRIDE) return Body.OVERRIDE;
        if (selectedCategory == CoreCatalogAddon.Category.THREADING) return Body.THREADING;
        if (selectedCategory == CoreCatalogAddon.Category.HEATER && CompatCreate.Properties.isCreateBoiler(node)) return Body.BOILER;
        if (selectedCategory == CoreCatalogAddon.Category.MCF_MODULE && CompatGregtechCombustion.isModularCombustionFrame(node)) return Body.MCF;
        if (selectedCategory == CoreCatalogAddon.Category.BACTERIA_STATS && CompatStarTech.Reflection.isBacterialHarvester(node)) return Body.BACTERIA;
        return Body.CATALOG;
    }

    /** Rebuilds the add-on lists once the catalog changes or finishes loading. */
    private void watchCatalog() {
        CoreCatalogAddon.Catalog catalog = CoreCatalogAddon.Catalog.getInstance();
        boolean ready = !wasReady && catalog.isFastLoaded && CoreCatalogCapabilities.INSTANCE.isBaked();
        boolean exhaustive = !wasExhaustiveComplete && catalog.isExhaustiveScanComplete;
        if (catalog.catalogVersion != lastObservedCatalogVersion || ready || exhaustive) addonCatalogView.invalidateCache();
        lastObservedCatalogVersion = catalog.catalogVersion;
        wasReady |= ready;
        wasExhaustiveComplete |= exhaustive;
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        if (!visible || node == null) return;
        GuiGraphics g = context.graphics();
        int screenWidth = context.screenWidth(), screenHeight = context.screenHeight();
        deferredTooltip = null;
        wheel = null;
        boxes.clear();
        watchCatalog();

        g.fill(0, 0, screenWidth, screenHeight, Theme.alpha(Theme.BAR, 150));
        float scale = currentFontScale.scale;
        int cx = screenWidth / 2;
        int cy = screenHeight / 2;
        g.pose().pushPose();
        g.pose().translate(0, 0, 600);
        g.pose().translate(cx, cy, 0);
        g.pose().scale(scale, scale, 1.0f);
        g.pose().translate(-cx, -cy, 0);

        Frame f = frame(context.mouseX(), context.mouseY(), screenWidth, screenHeight);
        int x = f.x(), y = f.y(), w = f.w(), innerX = x + 10, innerW = w - 20;
        Kit k = kit.begin(g, f.mX(), f.mY());
        k.panel(x, y, w, f.h());
        k.box(x, y, w, 23, Theme.BAR, Theme.LINE);
        drawTitleBar(k, f);

        k.box(x + 6, y + 26, w - 12, 40, Theme.CARD, Theme.LINE);
        CompatGui.getHandlerForNode(node).drawHeader(this, k, node, innerX, y + 26, innerW);

        k.panel(x + 6, y + 70, w - 12, 54);
        activeAddonsView.draw(k, node, innerX, y + 70, innerW);

        k.box(x + 6, y + 128, w - 12, 20, Theme.CARD, Theme.LINE);
        categoryChips.draw(this, k, addonCatalogView.categories(node).stream().map(cat -> new ChipRow.Chip(
                text(cat == null ? "gui.gtcalcboard.addon_cat.all" : cat.translatableKey), selectedCategory == cat, false,
                () -> setSelectedCategory(cat), null)).toList(), innerX, y + 130, innerW, 16, 0);

        k.box(x + 6, y + 152, w - 12, f.h() - 158, Theme.SLOT, Theme.LINE);
        int bodyY = y + 156, bodyH = f.h() - 166;
        switch (body()) {
            case CUSTOM -> customAddonBuilderView.draw(k, node, innerX, bodyY, innerW);
            case OVERRIDE -> recipeOverrideView.draw(k, innerX, bodyY, innerW, bodyH);
            case THREADING -> threadingHelixView.draw(k, node, innerX, bodyY, innerW, bodyH);
            case BOILER -> CompatCreateGui.BoilerView.draw(k, node, innerX, bodyY, innerW);
            case MCF -> mcfConfigView.draw(k, node, innerX, bodyY, innerW, bodyH);
            case BACTERIA -> ClientDialogMachineViews.Bacteria.draw(k, node, innerX, bodyY, innerW, bodyH);
            case CATALOG -> addonCatalogView.draw(k, node, innerX, bodyY, innerW, bodyH);
        }
        g.pose().popPose();

        if (deferredTooltip != null && !deferredTooltip.isEmpty()) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 1000);
            ClientRenderTooltips.Board.renderComponentTooltip(g, k.font, deferredTooltip, context.mouseX(), context.mouseY(), screenWidth, screenHeight);
            g.pose().popPose();
        }
    }

    /** Machine name, then from the right: close, font scale, block mode toggle, switch recipe, category preset. */
    private void drawTitleBar(Kit k, Frame f) {
        int x = f.x(), y = f.y();
        int closeX = x + f.w() - 20;
        k.closeBox(closeX + 1, y + 4, this::close);

        int fontX = closeX - 48;
        if (k.button("Aa " + currentFontScale.label(), fontX, y + 4, 44, 14, () -> currentFontScale = currentFontScale.step(button == 1 ? -1 : 1))) {
            deferredTooltip = List.of(
                    line(Theme.TEXT, text("gui.gtcalcboard.config.font_scale", text(currentFontScale.key()))),
                    line(Theme.MUTED, text("gui.gtcalcboard.config.font_scale.tooltip")));
        }

        int switchX = fontX - 84;
        if (node.hasMultiblockOption()) {
            int toggleX = fontX - 76;
            switchX = toggleX - 84;
            boolean isMb = node.isMultiblock();
            String mode = text(isMb ? "gui.gtcalcboard.config.multiblock_mode" : "gui.gtcalcboard.config.singleblock_mode");
            if (k.tab(mode, toggleX, y + 3, 72, 16, isMb, () -> {
                if (button == 1) parent.dialogManager.openMachineSelectorDialog(node);
                else toggleMultiblock();
            })) {
                deferredTooltip = List.of(line(Theme.TEXT, mode),
                        line(Theme.MUTED, text(isMb ? "gui.gtcalcboard.config.click_to_singleblock" : "gui.gtcalcboard.config.click_to_multiblock")),
                        line(Theme.MUTED, text("gui.gtcalcboard.config.right_click_pick_machine")));
            }
        }
        k.button(text("gui.gtcalcboard.switch_recipe.button"), switchX, y + 3, 80, 16, () -> parent.dialogManager.openRecipeSwitchDialog(node));

        int presetX = switchX - 70;
        ResourceLocation catId = node.getRecipeCategoryId() != null ? node.getRecipeCategoryId() : node.getMachineIcon();
        boolean hasPreset = catId != null && CoreModelTypes.Presets.INSTANCE.hasPreset(catId);
        if (k.tab(text(hasPreset ? "gui.gtcalcboard.config.preset.active" : "gui.gtcalcboard.config.preset.set"), presetX, y + 3, 66, 16, hasPreset, () -> {
            if (catId != null) handlePresetButtonClick(catId);
        })) {
            deferredTooltip = presetTooltip(catId, hasPreset);
        }

        int titleW = presetX - x - 14;
        k.text(ClientDialogAddons.ellipsize(k.font, node.name, titleW), x + 8, y + 7, Theme.TEXT);
        if (k.hover(x + 8, y + 4, titleW, 16)) {
            List<Component> tt = new ArrayList<>(List.of(line(Theme.TEXT, text("gui.gtcalcboard.config_dialog_title", node.name))));
            CoreModelGraph graph = parent.getGraph();
            if (!node.role.isOperational(graph)) {
                tt.add(line(Theme.PROBLEM, "⚠ " + text("gui.gtcalcboard.node_warning.inactive")));
                for (Component warning : node.getOperationalWarnings(graph)) tt.add(line(Theme.PROBLEM, warning.getString()));
            }
            deferredTooltip = tt;
        }
    }

    private static List<Component> presetTooltip(ResourceLocation catId, boolean hasPreset) {
        String[] keys = hasPreset ? new String[]{"tooltip_update", "tooltip_reapply", "tooltip_clear"} : new String[]{"tooltip_set_desc", "tooltip_click_save"};
        List<Component> tt = new ArrayList<>(List.of(
                line(Theme.TEXT, text(hasPreset ? "gui.gtcalcboard.config.preset.tooltip_active_title" : "gui.gtcalcboard.config.preset.tooltip_set_title")),
                line(Theme.FAINT, text("gui.gtcalcboard.config.preset.category", String.valueOf(catId)))));
        for (String key : keys) tt.add(line(Theme.MUTED, text("gui.gtcalcboard.config.preset." + key)));
        return tt;
    }

    /** Clips drawing to a box given in dialog space. */
    void enableScaledScissor(GuiGraphics graphics, int x1, int y1, int x2, int y2) {
        float scale = currentFontScale.scale;
        int screenW = parent.width;
        int screenH = parent.height;
        int cx = screenW / 2;
        int cy = screenH / 2;
        int sx1 = (int) Math.floor((x1 - cx) * scale + cx);
        int sy1 = (int) Math.floor((y1 - cy) * scale + cy);
        int sx2 = (int) Math.ceil((x2 - cx) * scale + cx);
        int sy2 = (int) Math.ceil((y2 - cy) * scale + cy);
        ClientGui.Scissor.enableScissor(graphics, Math.max(0, sx1), Math.max(0, sy1), Math.min(screenW, sx2), Math.min(screenH, sy2));
    }

    /** Puts a text box in its place, draws it, and lets it take clicks and keys this frame. */
    void place(EditBox box, int x, int y, int w) {
        box.setX(x);
        box.setY(y);
        box.setWidth(w);
        box.render(kit.g, kit.mouseX, kit.mouseY, 0);
        boxes.add(box);
    }

    private EditBox focusedBox() {
        return boxes.stream().filter(EditBox::isFocused).findFirst().orElse(null);
    }

    /** What an add-on does, in a few letters. The mods' own badges come with colour codes, which are dropped. */
    static String addonBadge(CoreModelNode node, CoreCatalogAddon addon) {
        String badge = CoreMods.getAdapterForNode(node).formatAddonBadge(node, addon);
        if (!badge.isEmpty()) return ChatFormatting.stripFormatting(badge);

        List<String> parts = new ArrayList<>();
        if (addon.parallelMultiplier > 1) parts.add(text("gui.gtcalcboard.addon.badge.parallel", addon.parallelMultiplier));
        if (addon.durationMultiplier != 1.0) parts.add(text("gui.gtcalcboard.addon.badge.time", CoreUtil.Numbers.formatMultiplier(addon.durationMultiplier)));
        if (addon.eutMultiplier != 1.0) parts.add(text("gui.gtcalcboard.addon.badge.power", CoreUtil.Numbers.formatMultiplier(addon.eutMultiplier)));
        return parts.isEmpty() ? text("gui.gtcalcboard.addon.subtitle.default") : String.join(" ", parts);
    }

    static String addonSubtitle(CoreModelNode node, CoreCatalogAddon addon) {
        String sub = CoreMods.getAdapterForNode(node).formatAddonSubtitle(node, addon);
        if (sub.isEmpty()) sub = addon.getDescription() != null && !addon.getDescription().isEmpty() ? addon.getDescription() : addon.getName();
        return ChatFormatting.stripFormatting(sub);
    }

    static void addDebugInfo(List<Component> tooltip, CoreCatalogAddon addon) {
        if (!CoreStorage.getInstance().isShowDebugInfo()) return;
        tooltip.add(line(Theme.FAINT, "ID: " + addon.id));
        if (addon.itemIcon != null) tooltip.add(line(Theme.FAINT, "Icon: " + addon.itemIcon));
        if (addon.category != null) tooltip.add(line(Theme.FAINT, "Category: " + addon.category.name()));
        if (addon.discoverySource != null && !addon.discoverySource.isEmpty()) tooltip.add(line(Theme.FAINT, "Found by: " + addon.discoverySource));
        ItemStack sample = addon.getRenderItemStack();
        if (sample != null && !sample.isEmpty() && sample.hasTag()) tooltip.add(line(Theme.FAINT, "NBT: " + sample.getTag()));
    }

    private void syncCompoundIfApplicable() {
        if (node != null && node.isCompoundNode() && parent.getGraph() != null) {
            parent.getGraph().syncCompoundParameters(node);
        }
    }

    /** Call after anything that may have changed the machine; clicks do it by themselves. */
    void changed() {
        addonCatalogView.invalidateCache();
        syncCompoundIfApplicable();
        parent.markSummaryDirty();
    }

    private void press(ChipRow row, Runnable pick) {
        pressedRow = row;
        pressedChip = pick;
        dragged = 0;
    }

    /** Any mouse button reaches the parts drawn; their actions read {@link #button}. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (!visible || node == null) return false;
        this.button = button;
        Frame f = frame(mouseX, mouseY, screenWidth, screenHeight);
        for (EditBox box : boxes) box.setFocused(box.mouseClicked(f.mX(), f.mY(), button));
        if (kit.click(f.mX(), f.mY())) changed();
        return true;
    }

    private void toggleMultiblock() {
        boolean nextMb = !node.isMultiblock();
        node.setMultiblock(nextMb);
        var adapter = CoreMods.getAdapterForNode(node);
        if (nextMb) {
            if (node.getSteamMode().isSteam()) node.setSteamMode(CoreModelTypes.SteamMode.NONE);
            var mbWs = adapter.getPreferredMultiblockWorkstation(node, node.getAvailableWorkstations());
            if (mbWs != null) node.setMachineIcon(mbWs);
            int defPar = adapter.getDefaultParallel(node);
            if (defPar > 1 && node.getParallel() <= 1) node.setParallel(defPar);
        } else {
            var sbWs = adapter.getWorkstationForTier(node, node.getTargetTier());
            if (sbWs == null) sbWs = node.getSingleblockWorkstation();
            if (sbWs != null) node.setMachineIcon(sbWs);
        }
        CoreModelNodeLogic.HardwareSync.purgeIncompatibleAddons(node);
        CoreModelNodeLogic.HardwareSync.clampParallel(node);
        rebind(node);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (wheel != null) wheel.accept(delta);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        EditBox box = focusedBox();
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
        else if (box != null) box.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        EditBox box = focusedBox();
        return box != null && box.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
        if (pressedRow != null && pressedRow.max > 0) {
            double by = dragX / currentFontScale.scale;
            dragged += Math.abs(by);
            pressedRow.scrollBy(-by);
            if (dragged > 2) pressedChip = null;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        Runnable pick = pressedChip;
        pressedRow = null;
        pressedChip = null;
        if (pick != null) {
            pick.run();
            changed();
        }
        return true;
    }

    /** Click saves this machine as the preset for its recipe type, Shift/Alt-click applies it again, right click clears it. */
    private void handlePresetButtonClick(ResourceLocation catId) {
        CoreModelTypes.Presets presets = CoreModelTypes.Presets.INSTANCE;
        boolean hasPreset = presets.hasPreset(catId);
        String catDisplayName = catId.getPath();
        if (button == 1) {
            if (!hasPreset) return;
            presets.removePreset(catId);
            CoreStorage.getInstance().saveForCurrentContext();
            ClientGuiWidgets.Notice.show(line(Theme.TEXT, text("message.gtcalcboard.preset_cleared", catDisplayName)));
            return;
        }
        if ((Screen.hasAltDown() || Screen.hasShiftDown()) && hasPreset) {
            presets.getPreset(catId).applyTo(node);
            resetCombustionParallel();
            ClientGuiWidgets.Notice.show(line(Theme.POWER, text("message.gtcalcboard.preset_reapplied", catDisplayName)));
        } else {
            presets.setPreset(CoreModelTypes.Presets.Preset.fromNode(node));
            CoreStorage.getInstance().saveForCurrentContext();
            ClientGuiWidgets.Notice.show(line(Theme.POWER, text("message.gtcalcboard.preset_saved", catDisplayName)));
        }
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
    }

    /**
     * Dialog for switching the machine (or multiblock controller) of a node. Machine presets are applied on selection.
     */
    public static class Picker extends ClientDialog.Popup {

        /** A machine row, with its tags and tooltip worked out once when the list is built. */
        private record MachineEntry(ResourceLocation id, ItemStack itemStack, String displayName, boolean isMultiblock, boolean isSteam,
                                    CoreModelTypes.Voltage tier, boolean isCurrent, List<MachineBadge> badges, List<Component> tooltip) {}

        /** A tag after a machine's name. A tier tag is drawn as the tier label instead of text. */
        private record MachineBadge(String text, int color, CoreModelTypes.Voltage tier) {
            MachineBadge(String text, int color) {
                this(text, color, null);
            }

            int width() {
                return tier != null ? ClientGui.TierLabel.width(tier) : Minecraft.getInstance().font.width(text) + 6;
            }
        }

        private static final int ROW_HEIGHT = 24;
        private static final int SEARCH_W = 140;
        private static final int LIST_Y = 44;

        private CoreModelNode node;
        private final EditBox searchBox;
        private final List<MachineEntry> allEntries = new ArrayList<>();
        private final List<MachineEntry> filteredEntries = new ArrayList<>();
        private double scrollY = 0.0;
        private double maxScrollY = 0.0;

        public Picker(ClientGuiScreen parent) {
            super(parent, 540, 280);
            this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, SEARCH_W, 14,
                    Component.translatable("gui.gtcalcboard.search.placeholder"));
            this.searchBox.setHint(Component.translatable("gui.gtcalcboard.search.placeholder"));
            this.searchBox.setMaxLength(30);
            this.searchBox.setResponder(s -> {
                this.scrollY = 0.0;
                updateFilteredList(s.trim().toLowerCase(Locale.ROOT));
            });
        }

        public void open(CoreModelNode node) {
            if (node == null) return;
            this.node = node;
            this.visible = true;
            searchBox.setValue("");
            searchBox.setFocused(false);
            this.scrollY = 0.0;
            populateEntries();
            updateFilteredList("");
        }

        @Override
        public void close() {
            super.close();
            searchBox.setFocused(false);
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        private void populateEntries() {
            allEntries.clear();

            Set<ResourceLocation> wsSet = new LinkedHashSet<>(CoreModelNodeLogic.Workstations.getMultiblockWorkstations(node));
            boolean multiblockOnly = CoreModelNodeLogic.Workstations.isMultiblockOnly(node);
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws != null && (!multiblockOnly || CoreCatalogMultiblocks.isMultiblock(ws))) wsSet.add(ws);
            }
            ResourceLocation currentIcon = node.getMachineIcon();
            if (currentIcon != null && (!multiblockOnly || CoreCatalogMultiblocks.isMultiblock(currentIcon))) {
                wsSet.add(currentIcon);
            }

            boolean isLiveRegistry = !ForgeRegistries.ITEMS.isEmpty();
            for (ResourceLocation ws : wsSet) {
                if (ws == null || (multiblockOnly && !CoreCatalogMultiblocks.isMultiblock(ws))) continue;
                var item = ForgeRegistries.ITEMS.getValue(ws);
                ItemStack stack = (item != null && item != Items.AIR) ? new ItemStack(item) : ItemStack.EMPTY;
                if (stack.isEmpty()) {
                    var block = ForgeRegistries.BLOCKS.getValue(ws);
                    if (block != null && block.asItem() != Items.AIR) stack = new ItemStack(block.asItem());
                }
                // In the live game, skip IDs with no registered item or block (unmapped placeholders)
                if (isLiveRegistry && stack.isEmpty()) continue;
                allEntries.add(entry(ws, stack, !stack.isEmpty() ? stack.getHoverName().getString() : CoreModelNodeLogic.Workstations.formatId(ws), currentIcon));
            }

            // Fallback when nothing resolved (e.g. empty registries): list the raw IDs
            if (allEntries.isEmpty()) {
                for (ResourceLocation ws : wsSet) {
                    if (ws != null) allEntries.add(entry(ws, ItemStack.EMPTY, CoreModelNodeLogic.Workstations.formatId(ws), currentIcon));
                }
            }

            allEntries.sort(Comparator.comparing((MachineEntry e) -> !e.isMultiblock())
                    .thenComparing(e -> !e.isSteam())
                    .thenComparingInt(e -> e.tier() != null ? e.tier().ordinal() : -1)
                    .thenComparing(MachineEntry::displayName, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(e -> e.id().toString()));
        }

        private void updateFilteredList(String query) {
            filteredEntries.clear();
            for (MachineEntry entry : allEntries) {
                if (query.isEmpty()
                        || entry.displayName().toLowerCase(Locale.ROOT).contains(query)
                        || entry.id().getPath().toLowerCase(Locale.ROOT).contains(query)) {
                    filteredEntries.add(entry);
                }
            }
        }

        private static CoreModelTypes.Voltage extractTier(ResourceLocation ws) {
            String path = ws.getPath().toLowerCase(Locale.ROOT);
            for (CoreModelTypes.Voltage tier : CoreModelTypes.Voltage.values()) {
                String name = tier.name().toLowerCase(Locale.ROOT);
                if (path.startsWith(name + "_") || path.contains("_" + name + "_") || path.endsWith("_" + name)) return tier;
            }
            return null;
        }

        private static MachineEntry entry(ResourceLocation ws, ItemStack stack, String name, ResourceLocation currentIcon) {
            boolean multi = CoreCatalogMultiblocks.isMultiblock(ws), steam = CoreCatalogMultiblocks.isSteamMultiblock(ws);
            boolean coil = CoreCatalogMultiblocks.isCoilMultiblock(ws), parallelHatch = CoreCatalogMultiblocks.supportsParallelHatch(ws, null, null);
            boolean batch = CoreCatalogMultiblocks.supportsBatchMode(ws, null), boost = CoreCatalogMultiblocks.supportsThroughputBoosting(ws);
            boolean bulk = CoreCatalogMultiblocks.supportsBulkProcessing(ws), laser = CoreCatalogMultiblocks.supportsLaserHatch(ws, null);
            boolean rotor = CoreCatalogMultiblocks.supportsTurbineRotor(ws, null), current = ws.equals(currentIcon);
            int helix = CoreCatalogMultiblocks.getMaxHelixCount(ws), parallel = CoreCatalogMultiblocks.getDefaultParallel(ws);
            CoreModelTypes.Voltage tier = extractTier(ws);

            List<MachineBadge> b = new ArrayList<>();
            List<Component> t = new ArrayList<>(List.of(line(Theme.TEXT, name), line(Theme.FAINT, ws.toString())));
            if (multi) b.add(new MachineBadge(text("gui.gtcalcboard.multiblock_badge"), Theme.MODULE));
            else if (steam) b.add(new MachineBadge(text("gui.gtcalcboard.steam_badge"), Theme.MUTED));
            else if (tier != null) b.add(new MachineBadge(tier.name, 0, tier));
            if (multi) t.add(line(Theme.MUTED, text("gui.gtcalcboard.tooltip.multiblock_structure")));
            tag(b, t, coil, text("gui.gtcalcboard.coil_badge"), text("gui.gtcalcboard.tooltip.requires_heating_coil"));
            tag(b, t, boost, text("gui.gtcalcboard.throughput_boosting_badge"), text("gui.gtcalcboard.tooltip.supports_throughput_boosting"));
            tag(b, t, bulk, text("gui.gtcalcboard.bulk_processing_badge"), text("gui.gtcalcboard.tooltip.supports_bulk_processing"));
            tag(b, t, batch, text("gui.gtcalcboard.batch_mode_badge"), text("gui.gtcalcboard.tooltip.supports_batch_mode"));
            tag(b, t, helix > 0, text("gui.gtcalcboard.helix_badge", helix), text("gui.gtcalcboard.tooltip.supports_threading_helix", helix));
            tag(b, t, rotor, text("gui.gtcalcboard.rotor_badge"), text("gui.gtcalcboard.tooltip.supports_turbine_rotor"));
            tag(b, t, laser, text("gui.gtcalcboard.laser_hatch_badge"), text("gui.gtcalcboard.tooltip.supports_laser_hatch"));
            tag(b, t, parallelHatch, text("gui.gtcalcboard.parallel_hatch_badge"), text("gui.gtcalcboard.tooltip.supports_parallel_hatch"));
            tag(b, t, parallel > 1, text("gui.gtcalcboard.parallel_badge", parallel), text("gui.gtcalcboard.tooltip.default_parallel", parallel));
            t.add(current ? line(Theme.POWER, text("gui.gtcalcboard.tooltip.currently_selected_machine"))
                    : line(Theme.MUTED, text("gui.gtcalcboard.tooltip.apply_machine_preset")));
            return new MachineEntry(ws, stack, name, multi, steam, tier, current, b, t);
        }

        /** A tag after the name, with what it means as a tooltip line. */
        private static void tag(List<MachineBadge> badges, List<Component> tooltip, boolean applies, String label, String meaning) {
            if (!applies) return;
            badges.add(new MachineBadge(label, Theme.MUTED));
            tooltip.add(line(Theme.MUTED, meaning));
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, text("gui.gtcalcboard.machine_selector.title"));
            k.closeBox(x + w - 18, y + 3, this::close);
            k.text(text("gui.gtcalcboard.machine_selector.for_node", node.name), x + 12, y + 28, Theme.MUTED);
            searchBox.setX(x + w - 30 - SEARCH_W);
            searchBox.setY(y + 24);
            searchBox.render(k.g, k.mouseX, k.mouseY, 0);

            int listX = x + 10, listY = y + LIST_Y, listW = w - 20, listH = h - LIST_Y - 10;
            k.box(listX, listY, listW, listH, Theme.SLOT, Theme.SLOT_LINE);
            int totalH = filteredEntries.size() * ROW_HEIGHT;
            maxScrollY = Math.max(0, totalH - listH);
            scrollY = Math.max(0, Math.min(scrollY, maxScrollY));

            MachineEntry hovered = null;
            ClientGui.Scissor.enableScissor(k.g, listX, listY + 1, listX + listW, listY + listH - 1);
            for (int i = 0; i < filteredEntries.size(); i++) {
                int rowY = listY + 2 + i * ROW_HEIGHT - (int) scrollY;
                int top = Math.max(rowY, listY + 1), bottom = Math.min(rowY + ROW_HEIGHT - 2, listY + listH - 1);
                if (bottom > top && drawRow(k, filteredEntries.get(i), listX, rowY, listW, top, bottom)) hovered = filteredEntries.get(i);
            }
            k.g.disableScissor();

            if (maxScrollY > 0) {
                int barX = listX + listW - 6, barH = listH - 2;
                k.g.fill(barX, listY + 1, barX + 4, listY + 1 + barH, Theme.PANEL);
                int thumbH = Math.max(16, (int) ((double) listH / totalH * barH));
                int thumbY = listY + 1 + (int) (scrollY / maxScrollY * (barH - thumbH));
                k.g.fill(barX, thumbY, barX + 4, thumbY + thumbH, Theme.HOVER_LINE);
            }
            if (hovered != null) ClientRenderTooltips.Board.renderComponentTooltip(k.g, k.font, hovered.tooltip(), k.mouseX, k.mouseY);
        }

        /** One machine row; top and bottom are the part inside the list. Returns whether it is hovered. */
        private boolean drawRow(Kit k, MachineEntry e, int listX, int rowY, int listW, int top, int bottom) {
            boolean hov = k.row(listX + 2, top, listW - 10, bottom - top, e.isCurrent(), () -> select(e));
            if (ClientTutorial.INSTANCE.isMachineSelectorRowGlowing(e.id())) {
                int border = ClientTutorial.getGlowBorderColor(Theme.SELECTED);
                k.box(listX + 2, rowY, listW - 10, ROW_HEIGHT - 2, ClientTutorial.getGlowBgColor(Theme.CARD), border);
                k.g.renderOutline(listX + 1, rowY - 1, listW - 8, ROW_HEIGHT, Theme.alpha(border, 119));
            }
            if (!e.itemStack().isEmpty()) k.g.renderItem(e.itemStack(), listX + 6, rowY + 3);

            List<MachineBadge> badges = e.badges();
            int badgesW = 0;
            for (MachineBadge b : badges) badgesW += b.width() + 3;
            k.text(ClientDialogAddons.ellipsize(k.font, e.displayName(), listW - 46 - badgesW), listX + 26, rowY + 7,
                    e.isCurrent() ? Theme.POWER : hov ? Theme.TEXT : Theme.MUTED);

            int badgeRight = listX + listW - 14;
            for (int i = badges.size() - 1; i >= 0; i--) {
                MachineBadge b = badges.get(i);
                badgeRight -= b.width() + 3;
                if (b.tier() != null) {
                    ClientGui.TierLabel.draw(k.g, b.tier(), badgeRight, rowY + 6);
                } else {
                    k.box(badgeRight, rowY + 4, b.width(), 14, Theme.CARD, Theme.CARD_LINE);
                    k.text(b.text(), badgeRight + 3, rowY + 7, b.color());
                }
            }
            return hov;
        }

        private void select(MachineEntry selected) {
            parent.actionHandler.switchMachineWorkstation(node, selected.id(), selected.displayName());
            close();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;
            boolean inSearch = searchBox.isMouseOver(mouseX, mouseY);
            if (inSearch || button == 0) searchBox.setFocused(inSearch);
            return (inSearch && searchBox.mouseClicked(mouseX, mouseY, button)) || super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible || !ClientDialog.inside(mouseX, mouseY, x(), y(), w, h)) return false;
            scrollY = Math.max(0, Math.min(scrollY - delta * ROW_HEIGHT, maxScrollY));
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (!searchBox.isFocused()) return false;
            if (keyCode == GLFW.GLFW_KEY_ENTER && !filteredEntries.isEmpty()) {
                ClientDialog.clickSound(1.1F);
                select(filteredEntries.get(0));
                return true;
            }
            return searchBox.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            return visible && searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers);
        }

        @Override
        public GuiEventListener getFocusedWidget() {
            return searchBox.isFocused() ? searchBox : null;
        }

        @Override
        public void tick() {
            searchBox.tick();
        }
    }
}
