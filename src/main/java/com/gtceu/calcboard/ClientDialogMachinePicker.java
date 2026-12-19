package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/**
 * Dialog for switching the machine (or multiblock controller) of a node. Machine presets are applied on selection.
 */
public class ClientDialogMachinePicker implements ClientDialog.Modal {

    private record MachineEntry(
            ResourceLocation id,
            ItemStack itemStack,
            String displayName,
            boolean isMultiblock,
            boolean isCoil,
            boolean isSteam,
            boolean supportsParallelHatch,
            boolean supportsBatchMode,
            boolean supportsThroughputBoosting,
            boolean supportsBulkProcessing,
            boolean supportsLaserHatch,
            boolean supportsRotor,
            int helixCapacity,
            int defaultParallel,
            CoreModelTypes.Voltage tier,
            boolean isCurrent
    ) {}

    /** A tag after a machine's name. A tier tag is drawn as the tier label instead of text. */
    private record MachineBadge(String text, int fgColor, int bgColor, int borderColor, CoreModelTypes.Voltage tier) {
        MachineBadge(String text, int fgColor, int bgColor, int borderColor) {
            this(text, fgColor, bgColor, borderColor, null);
        }

        int width(Font font) {
            return tier != null ? ClientGui.TierLabel.width(tier) : font.width(text) + 6;
        }
    }

    private static final int DIALOG_WIDTH = 540;
    private static final int DIALOG_HEIGHT = 280;
    private static final int ROW_HEIGHT = 24;
    private static final int CLOSE_SIZE = 12;
    // Offsets from the dialog's top-left corner
    private static final int CLOSE_X = DIALOG_WIDTH - 24;
    private static final int CLOSE_Y = 8;
    private static final int SEARCH_W = 140;
    private static final int SEARCH_H = 14;
    private static final int SEARCH_X = CLOSE_X - 6 - SEARCH_W;
    private static final int SEARCH_Y = 24;
    private static final int LIST_X = 10;
    private static final int LIST_Y = SEARCH_Y + SEARCH_H + 6;
    private static final int LIST_W = DIALOG_WIDTH - 20;
    private static final int LIST_H = DIALOG_HEIGHT - LIST_Y - 10;

    private final ClientGuiScreen parent;
    private CoreModelNode node;
    private boolean visible = false;

    private String searchQuery = "";
    private final EditBox searchBox;

    private final List<MachineEntry> allEntries = new ArrayList<>();
    private final List<MachineEntry> filteredEntries = new ArrayList<>();

    private double scrollY = 0.0;
    private double maxScrollY = 0.0;

    public ClientDialogMachinePicker(ClientGuiScreen parent) {
        this.parent = parent;
        this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, SEARCH_W, SEARCH_H,
                Component.translatable("gui.gtcalcboard.search.placeholder"));
        this.searchBox.setHint(Component.translatable("gui.gtcalcboard.search.placeholder"));
        this.searchBox.setMaxLength(30);
        this.searchBox.setResponder(text -> {
            this.searchQuery = text.trim().toLowerCase(Locale.ROOT);
            this.scrollY = 0.0;
            updateFilteredList();
        });
    }

    public boolean isVisible() {
        return visible;
    }

    public void open(CoreModelNode node) {
        if (node == null) return;
        this.node = node;
        this.visible = true;
        searchBox.setValue("");
        searchBox.setFocused(false);
        this.searchQuery = "";
        this.scrollY = 0.0;
        populateEntries();
        updateFilteredList();
    }

    public void close() {
        this.visible = false;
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

    private static MachineEntry entry(ResourceLocation ws, ItemStack stack, String name, ResourceLocation currentIcon) {
        return new MachineEntry(
                ws, stack, name,
                CoreCatalogMultiblocks.isMultiblock(ws),
                CoreCatalogMultiblocks.isCoilMultiblock(ws),
                CoreCatalogMultiblocks.isSteamMultiblock(ws),
                CoreCatalogMultiblocks.supportsParallelHatch(ws, null, null),
                CoreCatalogMultiblocks.supportsBatchMode(ws, null),
                CoreCatalogMultiblocks.supportsThroughputBoosting(ws),
                CoreCatalogMultiblocks.supportsBulkProcessing(ws),
                CoreCatalogMultiblocks.supportsLaserHatch(ws, null),
                CoreCatalogMultiblocks.supportsTurbineRotor(ws, null),
                CoreCatalogMultiblocks.getMaxHelixCount(ws),
                CoreCatalogMultiblocks.getDefaultParallel(ws),
                extractTier(ws),
                ws.equals(currentIcon));
    }

    private void updateFilteredList() {
        filteredEntries.clear();
        for (MachineEntry entry : allEntries) {
            if (searchQuery.isEmpty()
                    || entry.displayName().toLowerCase(Locale.ROOT).contains(searchQuery)
                    || entry.id().getPath().toLowerCase(Locale.ROOT).contains(searchQuery)) {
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

    private static List<MachineBadge> badges(MachineEntry e) {
        List<MachineBadge> badges = new ArrayList<>();
        if (e.isMultiblock()) {
            badges.add(new MachineBadge("🏛 " + tr("gui.gtcalcboard.multiblock_badge"), 0xFFDDAAFF, 0xFF2D1B44, 0xFF6C3E9A));
        } else if (e.isSteam()) {
            badges.add(new MachineBadge("♨ " + tr("gui.gtcalcboard.steam_badge"), 0xFFFFBB66, 0xFF3A2814, 0xFF7A4E1B));
        } else if (e.tier() != null) {
            badges.add(new MachineBadge(e.tier().name, 0, 0, 0, e.tier()));
        }
        if (e.isCoil()) badges.add(new MachineBadge("♨ Coil", 0xFFFF9944, 0xFF3D2314, 0xFF8A481B));
        if (e.supportsThroughputBoosting()) badges.add(new MachineBadge("⚡ " + tr("gui.gtcalcboard.throughput_boosting_badge"), 0xFF88FFDD, 0xFF142E28, 0xFF2A7865));
        if (e.supportsBulkProcessing()) badges.add(new MachineBadge("⚡ " + tr("gui.gtcalcboard.bulk_processing_badge"), 0xFFFFCC88, 0xFF352010, 0xFF855025));
        if (e.supportsBatchMode()) badges.add(new MachineBadge("📦 " + tr("gui.gtcalcboard.batch_mode_badge"), 0xFFEEAAFF, 0xFF2A1535, 0xFF6A3585));
        if (e.helixCapacity() > 0) badges.add(new MachineBadge("🧬 " + Component.translatable("gui.gtcalcboard.helix_badge", e.helixCapacity()).getString(), 0xFF66EEFF, 0xFF112D33, 0xFF227885));
        if (e.supportsRotor()) badges.add(new MachineBadge("⚙ " + tr("gui.gtcalcboard.rotor_badge"), 0xFFFFD255, 0xFF382A0F, 0xFF9A7B1C));
        if (e.supportsLaserHatch()) badges.add(new MachineBadge("⚡ " + tr("gui.gtcalcboard.laser_hatch_badge"), 0xFFE8B3FF, 0xFF2B163E, 0xFF7D3C98));
        if (e.supportsParallelHatch()) badges.add(new MachineBadge("⚡ " + tr("gui.gtcalcboard.parallel_hatch_badge"), 0xFF55FFAA, 0xFF0E2E20, 0xFF2A855E));
        if (e.defaultParallel() > 1) badges.add(new MachineBadge("⚡ " + e.defaultParallel() + "x Par", 0xFF7BB3FF, 0xFF1C2D44, 0xFF3E659A));
        return badges;
    }

    private static List<Component> tooltip(MachineEntry e) {
        List<Component> t = new ArrayList<>();
        t.add(Component.literal((e.isMultiblock() ? "§e🏛 " : "§b⚡ ") + e.displayName()));
        t.add(Component.literal("§8ID: " + e.id()));
        if (e.defaultParallel() > 1) t.add(Component.literal("§7⚡ " + Component.translatable("gui.gtcalcboard.tooltip.default_parallel", e.defaultParallel()).getString()));
        if (e.supportsParallelHatch()) t.add(Component.literal("§a⚡ " + tr("gui.gtcalcboard.tooltip.supports_parallel_hatch")));
        if (e.supportsLaserHatch()) t.add(Component.literal("§d⚡ " + tr("gui.gtcalcboard.tooltip.supports_laser_hatch")));
        if (e.supportsRotor()) t.add(Component.literal("§6⚙ " + tr("gui.gtcalcboard.tooltip.supports_turbine_rotor")));
        if (e.helixCapacity() > 0) t.add(Component.literal("§b🧬 " + Component.translatable("gui.gtcalcboard.tooltip.supports_threading_helix", e.helixCapacity()).getString()));
        if (e.supportsBatchMode()) t.add(Component.literal("§d📦 " + tr("gui.gtcalcboard.tooltip.supports_batch_mode")));
        if (e.supportsThroughputBoosting()) t.add(Component.literal("§a⚡ " + tr("gui.gtcalcboard.tooltip.supports_throughput_boosting")));
        if (e.supportsBulkProcessing()) t.add(Component.literal("§6⚡ " + tr("gui.gtcalcboard.tooltip.supports_bulk_processing")));
        if (e.isCoil()) t.add(Component.literal("§6♨ " + tr("gui.gtcalcboard.tooltip.requires_heating_coil")));
        if (e.isMultiblock()) t.add(Component.literal("§d🏛 " + tr("gui.gtcalcboard.tooltip.multiblock_structure")));
        t.add(Component.literal(e.isCurrent()
                ? "§a✔ " + tr("gui.gtcalcboard.tooltip.currently_selected_machine")
                : "§e[Click]: §f" + tr("gui.gtcalcboard.tooltip.apply_machine_preset")));
        return t;
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        if (!visible) return;
        GuiGraphics g = context.graphics();
        int screenWidth = context.screenWidth(), screenHeight = context.screenHeight();
        int mouseX = context.mouseX(), mouseY = context.mouseY();
        Font font = Minecraft.getInstance().font;
        int dialogX = (screenWidth - DIALOG_WIDTH) / 2;
        int dialogY = (screenHeight - DIALOG_HEIGHT) / 2;

        g.fill(0, 0, screenWidth, screenHeight, 0x77000000);
        g.fill(dialogX, dialogY, dialogX + DIALOG_WIDTH, dialogY + DIALOG_HEIGHT, 0xF0121722);
        g.renderOutline(dialogX, dialogY, DIALOG_WIDTH, DIALOG_HEIGHT, 0xFF35425E);
        g.renderOutline(dialogX + 1, dialogY + 1, DIALOG_WIDTH - 2, DIALOG_HEIGHT - 2, 0xFF1B2332);

        g.drawString(font, "§b🏛 " + tr("gui.gtcalcboard.machine_selector.title"), dialogX + 12, dialogY + 10, 0xFFFFFFFF, false);
        String nodeSub = "§7" + Component.translatable("gui.gtcalcboard.machine_selector.for_node", node.name).getString();
        g.drawString(font, nodeSub, dialogX + 12, dialogY + 13 + font.lineHeight, 0xFF8FA0BA, false);

        int closeX = dialogX + CLOSE_X, closeY = dialogY + CLOSE_Y;
        boolean closeHover = in(mouseX, mouseY, closeX, closeY, CLOSE_SIZE, CLOSE_SIZE);
        g.fill(closeX, closeY, closeX + CLOSE_SIZE, closeY + CLOSE_SIZE, closeHover ? 0xFF9E2A2B : 0xFF2A344A);
        g.renderOutline(closeX, closeY, CLOSE_SIZE, CLOSE_SIZE, closeHover ? 0xFFFF5555 : 0xFF425170);
        g.drawCenteredString(font, "✕", closeX + CLOSE_SIZE / 2, closeY + 2, closeHover ? 0xFFFFFFFF : 0xFF8FA0BA);

        placeSearchBox(dialogX, dialogY);
        searchBox.render(g, mouseX, mouseY, 0);

        int listX = dialogX + LIST_X, listY = dialogY + LIST_Y;
        g.fill(listX, listY, listX + LIST_W, listY + LIST_H, 0xFF0D121B);
        g.renderOutline(listX, listY, LIST_W, LIST_H, 0xFF263044);

        int totalItemsHeight = filteredEntries.size() * ROW_HEIGHT;
        maxScrollY = Math.max(0, totalItemsHeight - LIST_H);
        scrollY = Math.max(0, Math.min(scrollY, maxScrollY));

        MachineEntry hoveredEntry = null;
        ClientGui.Scissor.enableScissor(g, listX, listY + 1, listX + LIST_W, listY + LIST_H - 1);
        g.pose().pushPose();
        g.pose().translate(0, -scrollY, 0);

        for (int i = 0; i < filteredEntries.size(); i++) {
            MachineEntry entry = filteredEntries.get(i);
            int rowY = listY + 2 + i * ROW_HEIGHT;
            double vMouseY = mouseY + scrollY;
            boolean hov = mouseX >= listX + 2 && mouseX <= listX + LIST_W - 8 && vMouseY >= rowY && vMouseY < rowY + ROW_HEIGHT - 2
                    && mouseY >= listY && mouseY <= listY + LIST_H;
            if (hov) hoveredEntry = entry;

            boolean isGlowing = ClientTutorial.INSTANCE.isMachineSelectorRowGlowing(entry.id());
            int bg = isGlowing ? ClientTutorial.getGlowBgColor(entry.isCurrent() ? 0xFF1C3A2A : 0xFF26334D)
                    : (entry.isCurrent() ? 0xFF1C3A2A : (hov ? 0xFF26334D : ((i % 2 == 0) ? 0xFF131A26 : 0xFF101622)));
            int border = isGlowing ? ClientTutorial.getGlowBorderColor(0xFFFFD700)
                    : (entry.isCurrent() ? 0xFF45B074 : (hov ? 0xFF589CFF : 0x00000000));
            g.fill(listX + 2, rowY, listX + LIST_W - 8, rowY + ROW_HEIGHT - 2, bg);
            if (border != 0) {
                g.renderOutline(listX + 2, rowY, LIST_W - 10, ROW_HEIGHT - 2, border);
                if (isGlowing) g.renderOutline(listX + 1, rowY - 1, LIST_W - 8, ROW_HEIGHT, border & 0x77FFFFFF);
            }

            if (!entry.itemStack().isEmpty()) g.renderItem(entry.itemStack(), listX + 6, rowY + 3);

            List<MachineBadge> badges = badges(entry);
            int totalBadgeWidth = 0;
            for (MachineBadge b : badges) totalBadgeWidth += b.width(font) + 3;

            int maxNameWidth = Math.max(80, LIST_W - 46 - totalBadgeWidth);
            String nameText = (entry.isCurrent() ? "§a✔ " : "") + entry.displayName();
            int textColor = entry.isCurrent() ? 0xFF55FF88 : (hov ? 0xFFFFFFFF : 0xFFCFD6E4);
            g.drawString(font, font.plainSubstrByWidth(nameText, maxNameWidth), listX + 26, rowY + 7, textColor, false);

            // Badges, right to left
            int badgeRight = listX + LIST_W - 14;
            for (int bi = badges.size() - 1; bi >= 0; bi--) {
                MachineBadge b = badges.get(bi);
                int bW = b.width(font);
                badgeRight -= bW + 3;
                if (b.tier() != null) {
                    ClientGui.TierLabel.draw(g, b.tier(), badgeRight, rowY + 6);
                    continue;
                }
                g.fill(badgeRight, rowY + 4, badgeRight + bW, rowY + 18, b.bgColor());
                g.renderOutline(badgeRight, rowY + 4, bW, 14, b.borderColor());
                g.drawString(font, b.text(), badgeRight + 3, rowY + 7, b.fgColor(), false);
            }
        }

        g.pose().popPose();
        g.disableScissor();

        if (maxScrollY > 0) {
            int scrollbarX = listX + LIST_W - 6;
            int scrollbarH = LIST_H - 2;
            g.fill(scrollbarX, listY + 1, scrollbarX + 4, listY + 1 + scrollbarH, 0xFF18202D);
            int thumbH = Math.max(16, (int) ((double) LIST_H / totalItemsHeight * scrollbarH));
            int thumbY = listY + 1 + (int) (scrollY / maxScrollY * (scrollbarH - thumbH));
            g.fill(scrollbarX, thumbY, scrollbarX + 4, thumbY + thumbH, 0xFF4F6385);
        }

        if (hoveredEntry != null && in(mouseX, mouseY, listX, listY, LIST_W, LIST_H)) {
            ClientRenderTooltips.Board.renderComponentTooltip(g, font, tooltip(hoveredEntry), mouseX, mouseY, screenWidth, screenHeight);
        }
    }

    private void placeSearchBox(int dialogX, int dialogY) {
        searchBox.setX(dialogX + SEARCH_X);
        searchBox.setY(dialogY + SEARCH_Y);
        searchBox.setWidth(SEARCH_W);
    }

    private void select(MachineEntry selected) {
        parent.actionHandler.switchMachineWorkstation(node, selected.id(), selected.displayName());
        playClick(1.1F);
        close();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (!visible) return false;
        int dialogX = (screenWidth - DIALOG_WIDTH) / 2;
        int dialogY = (screenHeight - DIALOG_HEIGHT) / 2;

        placeSearchBox(dialogX, dialogY);
        if (in(mouseX, mouseY, dialogX + SEARCH_X, dialogY + SEARCH_Y, SEARCH_W, SEARCH_H)) {
            searchBox.setFocused(true);
            searchBox.mouseClicked(mouseX, mouseY, button);
            return true;
        } else if (button == 0) {
            searchBox.setFocused(false);
        }

        if (in(mouseX, mouseY, dialogX + CLOSE_X, dialogY + CLOSE_Y, CLOSE_SIZE, CLOSE_SIZE)) {
            close();
            playClick(0.9F);
            return true;
        }

        int listY = dialogY + LIST_Y;
        if (in(mouseX, mouseY, dialogX + LIST_X, listY, LIST_W, LIST_H)) {
            int clickedIdx = (int) ((mouseY - listY - 2 + scrollY) / ROW_HEIGHT);
            if (clickedIdx >= 0 && clickedIdx < filteredEntries.size()) {
                select(filteredEntries.get(clickedIdx));
                return true;
            }
        }
        return in(mouseX, mouseY, dialogX, dialogY, DIALOG_WIDTH, DIALOG_HEIGHT);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (!visible) return false;
        if (!in(mouseX, mouseY, (parent.width - DIALOG_WIDTH) / 2, (parent.height - DIALOG_HEIGHT) / 2, DIALOG_WIDTH, DIALOG_HEIGHT)) return false;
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

    private static boolean in(double mouseX, double mouseY, int x, int y, int w, int h) {
        return mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    private static void playClick(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
    }
}
