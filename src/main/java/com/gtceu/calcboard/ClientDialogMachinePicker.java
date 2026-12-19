package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;
import java.util.*;

/**
 * Dialog for switching the machine (or multiblock controller) of a node. Machine presets are applied on selection.
 */
public class ClientDialogMachinePicker extends ClientDialog.Popup {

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

    public ClientDialogMachinePicker(ClientGuiScreen parent) {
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
        if (multi) b.add(new MachineBadge("🏛 " + text("gui.gtcalcboard.multiblock_badge"), Theme.MODULE));
        else if (steam) b.add(new MachineBadge("♨ " + text("gui.gtcalcboard.steam_badge"), Theme.OUTPUT));
        else if (tier != null) b.add(new MachineBadge(tier.name, 0, tier));
        if (coil) b.add(new MachineBadge("♨ Coil", Theme.OUTPUT));
        if (boost) b.add(new MachineBadge("⚡ " + text("gui.gtcalcboard.throughput_boosting_badge"), Theme.POWER));
        if (bulk) b.add(new MachineBadge("⚡ " + text("gui.gtcalcboard.bulk_processing_badge"), Theme.OUTPUT));
        if (batch) b.add(new MachineBadge("📦 " + text("gui.gtcalcboard.batch_mode_badge"), Theme.MODULE));
        if (helix > 0) b.add(new MachineBadge("🧬 " + text("gui.gtcalcboard.helix_badge", helix), Theme.INPUT));
        if (rotor) b.add(new MachineBadge("⚙ " + text("gui.gtcalcboard.rotor_badge"), Theme.SELECTED));
        if (laser) b.add(new MachineBadge("⚡ " + text("gui.gtcalcboard.laser_hatch_badge"), Theme.MODULE));
        if (parallelHatch) b.add(new MachineBadge("⚡ " + text("gui.gtcalcboard.parallel_hatch_badge"), Theme.POWER));
        if (parallel > 1) b.add(new MachineBadge("⚡ " + parallel + "x Par", Theme.INPUT));

        List<Component> t = new ArrayList<>();
        t.add(Component.literal((multi ? "§e🏛 " : "§b⚡ ") + name));
        t.add(Component.literal("§8ID: " + ws));
        if (parallel > 1) t.add(Component.literal("§7⚡ " + text("gui.gtcalcboard.tooltip.default_parallel", parallel)));
        if (parallelHatch) t.add(Component.literal("§a⚡ " + text("gui.gtcalcboard.tooltip.supports_parallel_hatch")));
        if (laser) t.add(Component.literal("§d⚡ " + text("gui.gtcalcboard.tooltip.supports_laser_hatch")));
        if (rotor) t.add(Component.literal("§6⚙ " + text("gui.gtcalcboard.tooltip.supports_turbine_rotor")));
        if (helix > 0) t.add(Component.literal("§b🧬 " + text("gui.gtcalcboard.tooltip.supports_threading_helix", helix)));
        if (batch) t.add(Component.literal("§d📦 " + text("gui.gtcalcboard.tooltip.supports_batch_mode")));
        if (boost) t.add(Component.literal("§a⚡ " + text("gui.gtcalcboard.tooltip.supports_throughput_boosting")));
        if (bulk) t.add(Component.literal("§6⚡ " + text("gui.gtcalcboard.tooltip.supports_bulk_processing")));
        if (coil) t.add(Component.literal("§6♨ " + text("gui.gtcalcboard.tooltip.requires_heating_coil")));
        if (multi) t.add(Component.literal("§d🏛 " + text("gui.gtcalcboard.tooltip.multiblock_structure")));
        t.add(Component.literal(current
                ? "§a✔ " + text("gui.gtcalcboard.tooltip.currently_selected_machine")
                : "§e[Click]: §f" + text("gui.gtcalcboard.tooltip.apply_machine_preset")));
        return new MachineEntry(ws, stack, name, multi, steam, tier, current, b, t);
    }

    @Override
    protected void draw(Kit k, int x, int y) {
        k.frame(x, y, w, h, "🏛 " + text("gui.gtcalcboard.machine_selector.title"));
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
            k.g.renderOutline(listX + 1, rowY - 1, listW - 8, ROW_HEIGHT, border & 0x77FFFFFF);
        }
        if (!e.itemStack().isEmpty()) k.g.renderItem(e.itemStack(), listX + 6, rowY + 3);

        List<MachineBadge> badges = e.badges();
        int badgesW = 0;
        for (MachineBadge b : badges) badgesW += b.width() + 3;
        String name = (e.isCurrent() ? "✔ " : "") + e.displayName();
        k.text(k.font.plainSubstrByWidth(name, Math.max(80, listW - 46 - badgesW)), listX + 26, rowY + 7,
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
