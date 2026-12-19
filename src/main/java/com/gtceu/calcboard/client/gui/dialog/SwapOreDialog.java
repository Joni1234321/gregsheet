package com.gtceu.calcboard.client.gui.dialog;

import com.gtceu.calcboard.api.solver.OreLineSwapper;
import com.gtceu.calcboard.api.solver.OreLineSwapper.OreChoice;
import com.gtceu.calcboard.api.solver.OreLineSwapper.OreSlot;
import com.gtceu.calcboard.client.gui.BoardScreen;
import com.gtceu.calcboard.client.gui.dialog.modal.IBoardModal;
import com.gtceu.calcboard.client.gui.dialog.modal.ModalRenderContext;
import com.gtceu.calcboard.client.gui.search.IndexedRecipeSource;
import com.gtceu.calcboard.client.gui.search.RecipeSearchCacheManager;
import com.gtceu.calcboard.client.gui.util.BoardScissorHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Searchable list of the ores a processing line can be swapped to.
 */
public class SwapOreDialog implements IBoardModal {

    private static final int WIDTH = 260;
    private static final int HEIGHT = 210;
    private static final int ROW_HEIGHT = 20;
    private static final int LIST_TOP = 50;
    private static final int LIST_HEIGHT = HEIGHT - LIST_TOP - 18;
    private static final int VISIBLE_ROWS = (LIST_HEIGHT - 4) / ROW_HEIGHT;

    private record Row(OreChoice choice, ItemStack icon, String name) {}

    private final BoardScreen screen;
    private final List<Row> ores = new ArrayList<>();
    private final List<Row> results = new ArrayList<>();
    private boolean visible = false;
    private boolean loading = false;
    private OreSlot slot;
    private EditBox searchBox;
    private int selectedIndex = 0;
    private int scroll = 0;

    public SwapOreDialog(BoardScreen screen) {
        this.screen = screen;
    }

    public void open(OreSlot slot) {
        this.slot = slot;
        this.visible = true;
        this.ores.clear();
        this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, WIDTH - 24, 16, Component.translatable("gui.gtcalcboard.swap_ore.hint"));
        this.searchBox.setMaxLength(64);
        this.searchBox.setHint(Component.translatable("gui.gtcalcboard.swap_ore.hint"));
        this.searchBox.setFocused(true);
        this.loading = true;
        RecipeSearchCacheManager.ensureGlobalRecipesCachedAsync(null);
        loadWhenReady();
    }

    @Override
    public void tick() {
        if (visible && loading) loadWhenReady();
    }

    private void loadWhenReady() {
        if (!RecipeSearchCacheManager.isGlobalCached()) {
            updateResults();
            return;
        }
        loading = false;
        for (OreChoice choice : new OreLineSwapper(screen.getGraph(), new IndexedRecipeSource()).listOres(slot)) {
            var item = ForgeRegistries.ITEMS.getValue(choice.itemId());
            ItemStack icon = item != null && item != Items.AIR ? new ItemStack(item) : ItemStack.EMPTY;
            String name = icon.isEmpty() ? choice.material().replace('_', ' ') : icon.getHoverName().getString();
            ores.add(new Row(choice, icon, name));
        }
        ores.sort(Comparator.comparing(Row::name, String.CASE_INSENSITIVE_ORDER));
        updateResults();
    }

    private void updateResults() {
        String query = searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        results.clear();
        for (Row row : ores) {
            if (row.name().toLowerCase(Locale.ROOT).contains(query)) results.add(row);
        }
        selectedIndex = 0;
        scroll = 0;
    }

    @Override
    public boolean isVisible() {
        return visible;
    }

    @Override
    public void close() {
        visible = false;
        slot = null;
    }

    @Override
    public void renderModal(ModalRenderContext context) {
        GuiGraphics graphics = context.graphics();
        Font font = Minecraft.getInstance().font;
        int x = (context.screenWidth() - WIDTH) / 2;
        int y = (context.screenHeight() - HEIGHT) / 2;

        graphics.fill(0, 0, context.screenWidth(), context.screenHeight(), 0x99000000);
        graphics.fill(x, y, x + WIDTH, y + HEIGHT, 0xF0161A22);
        graphics.renderOutline(x, y, WIDTH, HEIGHT, 0xFF353C4D);

        String close = "[ESC] " + Component.translatable("gui.gtcalcboard.dialog.btn_close").getString();
        graphics.drawString(font, Component.translatable("gui.gtcalcboard.swap_ore.title"), x + 12, y + 10, 0xFFFFAA00, false);
        graphics.drawString(font, close, x + WIDTH - 12 - font.width(close), y + 10, 0xFFAAAAAA, false);

        searchBox.setX(x + 12);
        searchBox.setY(y + 28);
        searchBox.render(graphics, context.mouseX(), context.mouseY(), 0.0f);

        renderList(graphics, font, x + 10, y + LIST_TOP, context.mouseX(), context.mouseY());

        String help = "[↑/↓] " + Component.translatable("gui.gtcalcboard.quick_switcher.nav_hint").getString()
                + "  [Enter] " + Component.translatable("gui.gtcalcboard.swap_ore.select_hint").getString();
        graphics.drawString(font, help, x + 12, y + HEIGHT - 12, 0xFF777777, false);
    }

    private void renderList(GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        int width = WIDTH - 20;
        graphics.fill(x, y, x + width, y + LIST_HEIGHT, 0xFF0F131A);
        graphics.renderOutline(x, y, width, LIST_HEIGHT, 0xFF2A303C);
        if (results.isEmpty()) {
            String key = loading ? "gui.gtcalcboard.swap_ore.loading" : "gui.gtcalcboard.swap_ore.no_results";
            graphics.drawCenteredString(font, Component.translatable(key), x + width / 2, y + LIST_HEIGHT / 2 - 4, 0xFF888888);
            return;
        }

        BoardScissorHelper.enableScissor(graphics, x + 1, y + 1, x + width - 1, y + LIST_HEIGHT - 1);
        for (int i = 0; i < VISIBLE_ROWS && scroll + i < results.size(); i++) {
            Row row = results.get(scroll + i);
            int rowY = y + 2 + i * ROW_HEIGHT;
            boolean hovered = rowAt(mouseX, mouseY, x, y) == scroll + i;
            if (scroll + i == selectedIndex) {
                graphics.fill(x + 2, rowY, x + width - 2, rowY + ROW_HEIGHT - 1, 0xFF26334D);
            } else if (hovered) {
                graphics.fill(x + 2, rowY, x + width - 2, rowY + ROW_HEIGHT - 1, 0xFF1C2433);
            }
            if (!row.icon().isEmpty()) graphics.renderItem(row.icon(), x + 5, rowY + 1);
            graphics.drawString(font, row.name(), x + 26, rowY + 6, 0xFFFFFFFF, false);
        }
        BoardScissorHelper.disableScissor(graphics);

        if (results.size() > VISIBLE_ROWS) {
            int track = LIST_HEIGHT - 4;
            int bar = Math.max(12, track * VISIBLE_ROWS / results.size());
            int barY = y + 2 + (track - bar) * scroll / (results.size() - VISIBLE_ROWS);
            graphics.fill(x + width - 4, barY, x + width - 2, barY + bar, 0xFF4B5563);
        }
    }

    /** Index of the row under the mouse, or -1. */
    private int rowAt(double mouseX, double mouseY, int listX, int listY) {
        if (mouseX < listX || mouseX > listX + WIDTH - 20 || mouseY < listY + 2) return -1;
        int offset = (int) (mouseY - listY - 2) / ROW_HEIGHT;
        int index = scroll + offset;
        return offset < VISIBLE_ROWS && index < results.size() ? index : -1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        int x = (screenWidth - WIDTH) / 2;
        int y = (screenHeight - HEIGHT) / 2;
        if (mouseX < x || mouseX > x + WIDTH || mouseY < y || mouseY > y + HEIGHT) {
            close();
            return true;
        }
        int row = button == 0 ? rowAt(mouseX, mouseY, x + 10, y + LIST_TOP) : -1;
        if (row >= 0) {
            selectedIndex = row;
            confirm();
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        scrollTo(scroll - (int) Math.signum(delta));
        return true;
    }

    private void scrollTo(int row) {
        scroll = Math.max(0, Math.min(Math.max(0, results.size() - VISIBLE_ROWS), row));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_ESCAPE -> close();
            case GLFW.GLFW_KEY_UP -> moveSelection(-1);
            case GLFW.GLFW_KEY_DOWN -> moveSelection(1);
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> confirm();
            default -> {
                String query = searchBox.getValue();
                searchBox.keyPressed(keyCode, scanCode, modifiers);
                if (!query.equals(searchBox.getValue())) updateResults();
            }
        }
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (searchBox.charTyped(codePoint, modifiers)) updateResults();
        return true;
    }

    private void moveSelection(int step) {
        if (results.isEmpty()) return;
        selectedIndex = Math.floorMod(selectedIndex + step, results.size());
        if (selectedIndex < scroll) scrollTo(selectedIndex);
        else if (selectedIndex >= scroll + VISIBLE_ROWS) scrollTo(selectedIndex - VISIBLE_ROWS + 1);
    }

    private void confirm() {
        if (selectedIndex >= results.size()) return;
        Row row = results.get(selectedIndex);
        OreSlot target = slot;
        close();
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        screen.swapOre(target, row.choice(), row.name());
    }
}
