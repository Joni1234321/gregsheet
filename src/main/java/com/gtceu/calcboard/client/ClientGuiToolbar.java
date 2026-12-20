package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.gtceu.calcboard.client.ClientGui.Theme;
import com.gtceu.calcboard.compat.CompatPipes;
import com.gtceu.calcboard.viewer.Viewer;
import com.gtceu.calcboard.core.CoreModelRecipe.Stack.Type;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import java.util.*;
import static com.gtceu.calcboard.core.CoreUtil.*;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
/** Top horizontal toolbar widget managing quick access buttons, layout modes, tools, and dropdown menus. */
public class ClientGuiToolbar {
    private final ClientGuiScreen screen;
    public final ClientGuiActions.Toolbar actionHandler;
    /** A button on the bar, with an item drawn before its label when the icon is not empty. Positions are worked out each frame. */
    private record Button(String label, String tooltipKey, int color, Runnable action, int x, int w, ItemStack icon) {}

    /** A row in a menu. A null label draws a dividing line. A selected row is lit up. A tier, when given, is drawn before the shortcut. */
    private record MenuItem(String label, String shortcut, String tooltipKey, Runnable action, Toggle keepOpen, Toggle selected, ItemStack icon, CoreModelTypes.Voltage tier) {
        MenuItem(String label, String shortcut, String tooltipKey, Runnable action, Toggle keepOpen, Toggle selected, ItemStack icon) { this(label, shortcut, tooltipKey, action, keepOpen, selected, icon, null); }
        MenuItem(String label, String shortcut, String tooltipKey, Runnable action, Toggle keepOpen, Toggle selected) { this(label, shortcut, tooltipKey, action, keepOpen, selected, ItemStack.EMPTY); }
        MenuItem(String label, String shortcut, String tooltipKey, Runnable action, Toggle keepOpen) { this(label, shortcut, tooltipKey, action, keepOpen, Toggle.OFF); }
        static MenuItem divider() { return new MenuItem(null, null, null, null, Toggle.OFF); }
        int height() { return label == null ? 5 : ROW_H; }
    }

    private static final int ROW_H = 14;
    private static final int GAP = 3;
    /** Width an item icon takes in a button or menu row. */
    private static final int ICON_W = 13;
    /** The item shown for each Pipes choice: the first of its ids the pack has. */
    private static final Map<CoreModelTypes.PipeMod, ItemStack> PIPE_ICONS = new EnumMap<>(CoreModelTypes.PipeMod.class);
    private final List<Button> buttons = new ArrayList<>();
    private final List<MenuItem> menuItems = new ArrayList<>();
    public Toggle menuOpen = Toggle.OFF;
    /** The dropdowns on the bar. */
    private enum Menu { RATE, PIPES, MORE }
    private Menu openMenu = Menu.MORE;
    /** In the Pipes menu: the GT material list for fluid or item pipes, or null for the main rows. */
    private Type pipePick;
    private Toggle fitInMenu = Toggle.OFF;
    /** Each dropdown button's x and width, by Menu. */
    private final int[] menuBtnX = new int[3], menuBtnW = new int[3];
    private int menuX, menuW, menuH, menuScroll;
    private int tbX, tbY, tbW, tbH = 18;

    public ClientGuiToolbar(ClientGuiScreen screen) {
        this.screen = screen;
        this.actionHandler = new ClientGuiActions.Toolbar(screen);
    }

    public void closeDropdown() { this.menuOpen = Toggle.OFF; }

    public void render(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 300.0f);
        com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
        Font font = Minecraft.getInstance().font;
        this.tbX = screen.getDynamicLeftMargin();
        this.tbY = screen.getToolbarY();
        this.tbW = Math.max(200, screen.width - tbX - 8);
        graphics.fill(tbX, tbY, tbX + tbW, tbY + tbH, Theme.BAR);
        graphics.renderOutline(tbX, tbY, tbW, tbH, Theme.LINE);
        layoutButtons(font);
        for (Button b : buttons) drawButton(graphics, font, b, mouseX, mouseY);
        if (menuOpen == Toggle.ON) renderMenu(graphics, font, mouseX, mouseY);
        graphics.pose().popPose();
    }

    /** Lays out the bar. On a narrow window Fit View and Tasks move into More (Tasks is always there too). */
    private void layoutButtons(Font font) {
        String more = text("gui.gtcalcboard.toolbar.more") + " ▼";
        int rightStart = tbX + tbW - 70;
        for (int hide = 0; hide <= 1; hide++) {
            buttons.clear();
            fitInMenu = hide >= 1 ? Toggle.ON : Toggle.OFF;
            int x = tbX + 2;
            x = add(font, x, text("gui.gtcalcboard.arrange"), "gui.gtcalcboard.tooltip.btn_arrange", Theme.TEXT, screen.actionHandler::arrangeBoard);
            x = add(font, x, text("gui.gtcalcboard.auto_ratio"), "gui.gtcalcboard.tooltip.btn_auto_ratio", Theme.TEXT, this.actionHandler::performDefaultBalance);
            if (fitInMenu == Toggle.OFF) x = add(font, x, text("gui.gtcalcboard.fit_view"), "gui.gtcalcboard.tooltip.btn_fit_view", Theme.TEXT, screen.actionHandler::fitToView);
            x = addMenu(font, x, Menu.RATE, ClientGuiFormat.getActiveTimeUnit().suffix + " ▼", "gui.gtcalcboard.tooltip.btn_time_unit");
            CoreModelTypes.PipeMod pipes = CoreStorage.getInstance().getPipeMod();
            x = addMenu(font, x, Menu.PIPES, (pipes == CoreModelTypes.PipeMod.OFF ? text("gui.gtcalcboard.settings.pipes") : pipes.getDisplayName()) + " ▼", "gui.gtcalcboard.tooltip.btn_pipes", pipes == CoreModelTypes.PipeMod.OFF ? ItemStack.EMPTY : pipeIcon(pipes));
            if (fitInMenu == Toggle.OFF) x = add(font, x, text("gui.gtcalcboard.toolbar.tasks"), "gui.gtcalcboard.tooltip.btn_tasks", Theme.TEXT, screen.dialogManager::openTasks);
            x = add(font, x, text("gui.gtcalcboard.toolbar.settings"), "gui.gtcalcboard.tooltip.btn_settings", Theme.TEXT, screen.dialogManager::openSettingsDialog);
            x = addMenu(font, x, Menu.MORE, more, "gui.gtcalcboard.toolbar.more_tooltip");
            if (x <= rightStart) break;
        }
        int x = rightStart + 6;
        x = add(font, x, "↶", "gui.gtcalcboard.tooltip.btn_undo", Theme.MUTED, screen.actionHandler::undo) - GAP + 2;
        x = add(font, x, "↷", "gui.gtcalcboard.tooltip.btn_redo", Theme.MUTED, screen.actionHandler::redo) - GAP + 6;
        add(font, x, "✕", "gui.gtcalcboard.tooltip.btn_close", Theme.MUTED, screen::onClose);
    }

    private int addMenu(Font font, int x, Menu menu, String label, String tooltipKey) { return addMenu(font, x, menu, label, tooltipKey, ItemStack.EMPTY); }

    private int addMenu(Font font, int x, Menu menu, String label, String tooltipKey, ItemStack icon) {
        menuBtnX[menu.ordinal()] = x;
        int end = add(font, x, label, tooltipKey, menuOpen == Toggle.ON && openMenu == menu ? Theme.SELECTED : Theme.TEXT, () -> toggleMenu(menu), icon);
        menuBtnW[menu.ordinal()] = end - GAP - x;
        return end;
    }

    private int add(Font font, int x, String label, String tooltipKey, int color, Runnable action) { return add(font, x, label, tooltipKey, color, action, ItemStack.EMPTY); }

    private int add(Font font, int x, String label, String tooltipKey, int color, Runnable action, ItemStack icon) {
        int w = Math.max(18, font.width(label) + 10 + (icon.isEmpty() ? 0 : ICON_W));
        buttons.add(new Button(label, tooltipKey, color, action, x, w, icon));
        return x + w + GAP;
    }

    private static ItemStack pipeIcon(CoreModelTypes.PipeMod mod) {
        return PIPE_ICONS.computeIfAbsent(mod, m -> {
            String[] ids = switch (m) {
                case OFF -> new String[] {"minecraft:barrier"};
                case GT -> new String[] {"gtceu:steel_normal_fluid_pipe", "gtceu:bronze_normal_fluid_pipe", "gtceu:wood_normal_fluid_pipe"};
                case PIPEZ -> new String[] {"pipez:universal_pipe", "pipez:item_pipe"};
                case AE2 -> new String[] {"ae2:import_bus"};
            };
            for (String id : ids) {
                Item item = item(ResourceLocation.tryParse(id));
                if (item != null && item != Items.AIR) return new ItemStack(item);
            }
            return ItemStack.EMPTY;
        });
    }

    /** An item drawn at 12 or 10 pixels, so it fits a bar button or a menu row. */
    private static void drawIcon(GuiGraphics graphics, ItemStack icon, int x, int y, float scale) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, scale);
        graphics.renderItem(icon, 0, 0);
        graphics.pose().popPose();
    }

    private void drawButton(GuiGraphics graphics, Font font, Button b, int mouseX, int mouseY) {
        boolean hovered = isHovered(mouseX, mouseY, b.x(), b.w()) || (menuOpen == Toggle.ON && b.x() == anchorX());
        boolean close = "✕".equals(b.label());
        int fill = hovered ? (close ? 0xFF4A2224 : 0xFF29292D) : Theme.PANEL;
        int outline = hovered ? (close ? Theme.PROBLEM : Theme.HOVER_LINE) : Theme.LINE;
        graphics.fill(b.x(), tbY + 1, b.x() + b.w(), tbY + tbH - 1, fill);
        graphics.renderOutline(b.x(), tbY + 1, b.w(), tbH - 2, outline);
        int iconW = b.icon().isEmpty() ? 0 : ICON_W;
        if (iconW > 0) drawIcon(graphics, b.icon(), b.x() + 4, tbY + 3, 0.75f);
        graphics.drawCenteredString(font, b.label(), b.x() + iconW + (b.w() - iconW) / 2, tbY + 5, hovered ? Theme.TEXT : b.color());
    }

    private void setTimeUnit(CoreModelTypes.RateUnit unit) {
        ClientGuiFormat.setActiveTimeUnit(unit);
        CoreStorage.getInstance().setTimeUnit(unit);
        CoreStorage.getInstance().saveForCurrentContext();
        screen.markSummaryDirty();
        hintIfTiny(unit);
    }

    /** Whether most of these rates (per second) would show as less than 0.1 in this unit. */
    private static boolean mostlyTiny(List<Double> rates, CoreModelTypes.RateUnit unit) {
        long tiny = rates.stream().filter(r -> Math.abs(r) * unit.factor < 0.1).count();
        return tiny * 2 > rates.size();
    }

    private void hintIfTiny(CoreModelTypes.RateUnit unit) {
        CoreSolverSummary.Balance summary = screen.cachedSummary;
        if (summary == null || unit == CoreModelTypes.RateUnit.PER_RECIPE) return;
        var rates = new ArrayList<Double>(summary.rawInputs().values());
        rates.addAll(summary.netOutputs().values());
        if (rates.isEmpty() || !mostlyTiny(rates, unit)) return;
        for (CoreModelTypes.RateUnit bigger : CoreModelTypes.RateUnit.values()) {
            if (bigger != CoreModelTypes.RateUnit.PER_RECIPE && bigger.factor > unit.factor && !mostlyTiny(rates, bigger)) {
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.small_numbers", unit.suffix, bigger.suffix));
                return;
            }
        }
    }

    /** Opens a dropdown, or closes it when it is already open. */
    private void toggleMenu(Menu menu) {
        menuOpen = !(menuOpen == Toggle.ON && openMenu == menu) ? Toggle.ON : Toggle.OFF;
        openMenu = menu;
        menuScroll = 0;
        pipePick = null;
        if (menuOpen == Toggle.ON) buildMenu();
    }

    private int anchorX() { return menuBtnX[openMenu.ordinal()]; }

    // ---------------------------------------------------------------- the menus
    private void buildMenu() {
        menuItems.clear();
        switch (openMenu) {
            case RATE -> {
                CoreModelTypes.RateUnit active = ClientGuiFormat.getActiveTimeUnit();
                for (CoreModelTypes.RateUnit unit : CoreModelTypes.RateUnit.values()) { menuItems.add(new MenuItem(text(unit.translationKey), unit.suffix, null, () -> setTimeUnit(unit), Toggle.OFF, unit == active ? Toggle.ON : Toggle.OFF)); }
            }
            case PIPES -> {
                if (pipePick != null) { buildPipeMaterials(); }
                else { buildPipesMenu(); }
            }
            case MORE -> buildMoreMenu();
        }
        Font font = Minecraft.getInstance().font;
        menuW = openMenu == Menu.MORE ? 160 : 0;
        for (MenuItem it : menuItems) {
            if (it.label() != null) { menuW = Math.max(menuW, font.width(it.label()) + (it.icon().isEmpty() ? 0 : ICON_W) + (it.shortcut() != null ? font.width(it.shortcut()) + 16 : 0) + (it.tier() != null ? ClientGui.TierLabel.width(it.tier()) + 8 : 0) + 20); }
        }
        int contentH = contentHeight();
        menuH = Math.min(contentH, Math.max(60, screen.height - menuTop() - 24));
        menuX = clamp(anchorX(), tbX, screen.width - menuW - 8);
        menuScroll = clamp(contentH - menuH, 0, menuScroll);
    }

    private void buildPipesMenu() {
        CoreStorage storage = CoreStorage.getInstance();
        for (CoreModelTypes.PipeMod mod : CoreModelTypes.PipeMod.values()) {
            menuItems.add(new MenuItem(mod.getDisplayName(), null, "gui.gtcalcboard.tooltip.pipes_" + lower(mod.name()), () -> {
                storage.setPipeMod(mod);
                storage.saveForCurrentContext();
            }, mod == CoreModelTypes.PipeMod.GT ? Toggle.ON : Toggle.OFF, mod == storage.getPipeMod() ? Toggle.ON : Toggle.OFF, pipeIcon(mod)));
        }
        if (storage.getPipeMod() != CoreModelTypes.PipeMod.GT) return;
        menuItems.add(MenuItem.divider());
        for (Type type : Type.values()) {
            String id = storage.getGtPipe(type);
            var picked = CompatPipes.materials(type).stream().filter(m -> m.id().equals(id)).findFirst();
            String label = text(type == Type.FLUID ? "gui.gtcalcboard.pipes.gt_fluid" : "gui.gtcalcboard.pipes.gt_item", picked.map(CompatPipes.Material::name).orElse(text("gui.gtcalcboard.pipes.auto")));
            menuItems.add(new MenuItem(label, "▸", "gui.gtcalcboard.tooltip.pipes_pick_material", () -> pipePick = type, Toggle.ON, Toggle.OFF, picked.map(m -> CompatPipes.icon(m, type)).orElse(ItemStack.EMPTY)));
        }
    }

    /** The GT materials for the fluid or item pipe, weakest first, after Back and Auto. */
    private void buildPipeMaterials() {
        Type type = pipePick;
        String picked = CoreStorage.getInstance().getGtPipe(type);
        menuItems.add(new MenuItem(text("gui.gtcalcboard.pipes.back"), null, null, () -> pipePick = null, Toggle.ON));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.pipes.gt_auto"), null, "gui.gtcalcboard.tooltip.pipes_gt_auto", () -> pickPipe(type, ""), Toggle.ON, picked.isEmpty() ? Toggle.ON : Toggle.OFF));
        for (CompatPipes.Material m : CompatPipes.materials(type)) { menuItems.add(new MenuItem(m.name(), CompatPipes.normalRate(m, type), "gui.gtcalcboard.tooltip.pipes_material", () -> pickPipe(type, m.id()), Toggle.ON, m.id().equals(picked) ? Toggle.ON : Toggle.OFF, CompatPipes.icon(m, type), Viewer.getActiveAdapter().earliestTier(CompatPipes.pipeId(m, type)))); }
    }

    private void pickPipe(Type type, String material) {
        CoreStorage storage = CoreStorage.getInstance();
        storage.setGtPipe(type, material);
        storage.saveForCurrentContext();
        pipePick = null;
    }

    private void buildMoreMenu() {
        CoreStorage storage = CoreStorage.getInstance();
        menuItems.add(new MenuItem(text("gui.gtcalcboard.auto_connect"), "Shift+C", "gui.gtcalcboard.tooltip.btn_auto_connect", this.actionHandler::performAutoConnect, Toggle.OFF));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.auto_ratio_fractional"), "Shift+Alt+R", "gui.gtcalcboard.tooltip.btn_auto_ratio_exact", () -> actionHandler.performBalance(CoreSolverBalance.Mode.FRACTIONAL), Toggle.OFF));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.max_flow"), null, "gui.gtcalcboard.tooltip.btn_max_flow", actionHandler::performMaxThroughputOptimization, Toggle.OFF));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.dialog.batch_run.title"), null, "gui.gtcalcboard.tooltip.btn_batch_run", () -> screen.dialogManager.openBatchRunCalculator(null, Side.INPUT), Toggle.OFF));
        menuItems.add(MenuItem.divider());
        if (fitInMenu == Toggle.ON) { menuItems.add(new MenuItem(text("gui.gtcalcboard.fit_view"), "Home", "gui.gtcalcboard.tooltip.btn_fit_view", screen.actionHandler::fitToView, Toggle.OFF)); }
        var fluidMode = ClientGuiFormat.getActiveFluidUnitMode();
        menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.fluid_unit") + ": " + fluidMode.label, "Shift+T", "gui.gtcalcboard.tooltip.btn_fluid_unit", () -> {
            var next = fluidMode.next();
            ClientGuiFormat.setActiveFluidUnitMode(next);
            storage.setFluidUnitMode(next);
            storage.saveForCurrentContext();
            screen.markSummaryDirty();
        }, Toggle.ON));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.grid_snap") + ": " + (storage.isGridSnapEnabled() ? "ON" : "OFF"), "G", "gui.gtcalcboard.tooltip.btn_grid_snap", () -> {
            storage.setGridSnapEnabled(storage.isGridSnapEnabled() ? Toggle.OFF : Toggle.ON);
            storage.saveForCurrentContext();
        }, Toggle.ON));
        menuItems.add(MenuItem.divider());
        menuItems.add(new MenuItem(text("gui.gtcalcboard.png.copy"), null, "gui.gtcalcboard.tooltip.btn_png", screen::copyFlowAsPng, Toggle.OFF));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.export"), null, "gui.gtcalcboard.tooltip.btn_export", () -> screen.dialogManager.openBlueprints(ClientDialogBlueprints.Tab.EXPORT), Toggle.OFF));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.import"), null, "gui.gtcalcboard.tooltip.btn_import", () -> screen.dialogManager.openBlueprints(ClientDialogBlueprints.Tab.IMPORT), Toggle.OFF));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.web.open"), null, "gui.gtcalcboard.web.open.tooltip", screen::openWebDashboard, Toggle.OFF));
        if (CoreUtil.ModCompat.isAe2Loaded()) {
            CoreStoragePages.Page activePage = CoreStorage.getInstance().pageManager.getActivePage();
            menuItems.add(new MenuItem(text("gui.gtcalcboard.ae2.btn_bind"), null, "gui.gtcalcboard.tooltip.btn_ae2_bind", () -> { if (screen.dialogManager.patternBindingDialog != null) screen.dialogManager.patternBindingDialog.open(activePage); }, Toggle.OFF));
        }
        menuItems.add(MenuItem.divider());
        menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.tasks"), "K", "gui.gtcalcboard.tooltip.btn_tasks", screen.dialogManager::openTasks, Toggle.OFF));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.blueprints"), null, "gui.gtcalcboard.tooltip.btn_blueprints", () -> screen.dialogManager.openBlueprints(ClientDialogBlueprints.Tab.FILES), Toggle.OFF));
        if (CoreUtil.ModCompat.isBoMSupported()) { menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.parts_list"), "M", "gui.gtcalcboard.tooltip.btn_parts_list", () -> screen.dialogManager.openAllPages(ClientDialogAllPages.Tab.PARTS), Toggle.OFF)); }
        menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.totals"), "B", "gui.gtcalcboard.tooltip.btn_totals", () -> screen.dialogManager.openAllPages(ClientDialogAllPages.Tab.TOTALS), Toggle.OFF));
        menuItems.add(MenuItem.divider());
        menuItems.add(new MenuItem(text("gui.gtcalcboard.guide.modal_title"), null, "gui.gtcalcboard.tooltip.btn_guide", () -> { if (screen.dialogManager.guideDialog != null) screen.dialogManager.guideDialog.open(); }, Toggle.OFF));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.tutorial_btn"), null, "gui.gtcalcboard.tooltip.btn_tutorial", screen.dialogManager::openTutorialLauncher, Toggle.OFF));
        menuItems.add(new MenuItem(text("gui.gtcalcboard.toolbar.hotkeys"), "H", "gui.gtcalcboard.tooltip.btn_hotkeys", screen.hotkeyHudWidget::toggle, Toggle.OFF));
    }

    private int menuTop() { return tbY + tbH + 2; }

    private int contentHeight() {
        int h = 4;
        for (MenuItem it : menuItems) h += it.height();
        return h;
    }

    private boolean overMenu(double mouseX, double mouseY) { return mouseX >= menuX && mouseX <= menuX + menuW && mouseY >= menuTop() && mouseY <= menuTop() + menuH; }

    /** The menu row under the mouse, or -1. */
    private int rowAt(double mouseX, double mouseY) {
        if (menuOpen == Toggle.OFF || !overMenu(mouseX, mouseY)) return -1;
        int y = menuTop() + 2 - menuScroll;
        for (int i = 0; i < menuItems.size(); i++) {
            int h = menuItems.get(i).height();
            if (mouseY >= y && mouseY < y + h) return menuItems.get(i).label() != null ? i : -1;
            y += h;
        }
        return -1;
    }

    private void renderMenu(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        int top = menuTop();
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 420.0f);
        graphics.fill(menuX, top, menuX + menuW, top + menuH, Theme.PANEL);
        graphics.renderOutline(menuX, top, menuW, menuH, Theme.CARD_LINE);
        ClientGui.Scissor.enableScissor(graphics, menuX + 1, top + 1, menuX + menuW - 1, top + menuH - 1);
        int hoveredRow = rowAt(mouseX, mouseY);
        int y = top + 2 - menuScroll;
        for (int i = 0; i < menuItems.size(); i++) {
            MenuItem it = menuItems.get(i);
            if (it.label() == null) { graphics.fill(menuX + 4, y + 2, menuX + menuW - 4, y + 3, Theme.LINE); }
            else {
                if (i == hoveredRow) Theme.hoverBox(graphics, menuX + 2, y, menuW - 4, ROW_H);
                if (!it.icon().isEmpty()) drawIcon(graphics, it.icon(), menuX + 5, y + 2, 0.625f);
                graphics.drawString(font, it.label(), menuX + 6 + (it.icon().isEmpty() ? 0 : ICON_W), y + 3, it.selected() == Toggle.ON ? Theme.SELECTED : i == hoveredRow ? Theme.TEXT : Theme.MUTED, false);
                if (it.shortcut() != null) { graphics.drawString(font, it.shortcut(), menuX + menuW - font.width(it.shortcut()) - 6, y + 3, Theme.FAINT, false); }
                if (it.tier() != null) { ClientGui.TierLabel.draw(graphics, it.tier(), menuX + menuW - (it.shortcut() != null ? font.width(it.shortcut()) + 12 : 6) - ClientGui.TierLabel.width(it.tier()), y + 2); }
            }
            y += it.height();
        }
        graphics.disableScissor();
        int contentH = contentHeight();
        if (contentH > menuH) {
            int barH = Math.max(12, menuH * menuH / contentH);
            int barY = top + (menuH - barH) * menuScroll / Math.max(1, contentH - menuH);
            graphics.fill(menuX + menuW - 3, barY, menuX + menuW - 1, barY + barH, Theme.HOVER_LINE);
        }
        graphics.pose().popPose();
    }

    public void renderTooltips(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        if (menuOpen == Toggle.ON) {
            int row = rowAt(mouseX, mouseY);
            if (row < 0 || menuItems.get(row).tooltipKey() == null) return;
            // Beside the menu rather than at the cursor, so it does not cover the other rows.
            ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable(menuItems.get(row).tooltipKey()), menuX + menuW - 6, mouseY + 8, screen.width, screen.height);
            return;
        }
        for (Button b : buttons) {
            if (isHovered(mouseX, mouseY, b.x(), b.w())) {
                ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.translatable(b.tooltipKey()), mouseX, mouseY, screen.width, screen.height);
                return;
            }
        }
    }

    private boolean isHovered(double mouseX, double mouseY, int x, int width) { return mouseX >= x && mouseX <= x + width && mouseY >= tbY + 1 && mouseY <= tbY + tbH - 1; }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return false;
        if (menuOpen == Toggle.ON) {
            int row = rowAt(mouseX, mouseY);
            if (row >= 0) {
                MenuItem it = menuItems.get(row);
                clickSound();
                if (it.keepOpen() == Toggle.OFF) menuOpen = Toggle.OFF;
                it.action().run();
                if (menuOpen == Toggle.ON) buildMenu();
                return true;
            }
            if (overMenu(mouseX, mouseY)) return true;
            if (!isHovered(mouseX, mouseY, anchorX(), menuBtnW[openMenu.ordinal()])) menuOpen = Toggle.OFF;
        }
        for (Button b : buttons) {
            if (isHovered(mouseX, mouseY, b.x(), b.w())) {
                clickSound();
                b.action().run();
                return true;
            }
        }
        return mouseX >= tbX && mouseX <= tbX + tbW && mouseY >= tbY && mouseY <= tbY + tbH;
    }
    public boolean mouseReleased(double mouseX, double mouseY, int button) { return false; }
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) { return false; }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (menuOpen == Toggle.OFF || !overMenu(mouseX, mouseY)) return false;
        menuScroll = clamp(menuScroll - (int) Math.signum(delta) * ROW_H * 2, 0, contentHeight() - menuH);
        return true;
    }
}
