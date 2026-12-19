package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import com.gtceu.calcboard.CoreSolverOres.OreChoice;
import com.gtceu.calcboard.CoreSolverOres.OreSlot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;

public final class ClientDialogEdit {
    private ClientDialogEdit() {}

    private static EditBox input(int w, int h, int maxLength, String value) {
        EditBox box = new EditBox(Minecraft.getInstance().font, 0, 0, w, h, Component.empty());
        box.setMaxLength(maxLength);
        box.setValue(value);
        return box;
    }

    /** Moves a text box to where it is drawn this frame, so its clicks land there too. */
    private static void place(AbstractWidget box, Kit k, int x, int y) {
        box.setX(x);
        box.setY(y);
        box.render(k.g, k.mouseX, k.mouseY, 0);
    }

    private static void focus(GuiEventListener on, GuiEventListener off) {
        on.setFocused(true);
        off.setFocused(false);
    }

    private static boolean isEnter(int keyCode) {
        return keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER;
    }

    /** Pop-up frame with a strip in the colour being picked under the title. */
    private static void editorFrame(Kit k, int x, int y, int w, int h, int color, String titleKey) {
        k.frame(x, y, w, h, text(titleKey));
        k.g.fill(x, y + 18, x + w, y + 20, color | 0xFF000000);
    }

    private static void swatches(Kit k, int[] palette, int x, int y, int selected, IntConsumer pick) {
        for (int i = 0; i < palette.length; i++) {
            int color = palette[i], sx = x + i * 19;
            boolean hover = k.hit(sx, y, 14, 14, () -> pick.accept(color));
            k.box(sx, y, 14, 14, color, color == selected ? Theme.TEXT : hover ? Theme.HOVER_LINE : Theme.LINE);
            if (color == selected) k.g.renderOutline(sx - 1, y - 1, 16, 16, Theme.SELECTED);
        }
    }

    /** The [Save] [Cancel] pair in the bottom-right corner. */
    private static void saveCancel(Kit k, int right, int y, Runnable save, Runnable cancel) {
        k.button("✔ " + text("gui.gtcalcboard.save"), right - 158, y, 70, 18, Kit.Style.PRIMARY, save);
        k.button("✕ " + text("gui.gtcalcboard.cancel"), right - 82, y, 70, 18, cancel);
    }

    /** Pop-up for a Box's title, colour and shared machine pool. */
    public static class Box extends ClientDialog.Popup {
        private CoreModelBox targetFrame;
        private EditBox titleInput;
        private EditBox capacityInput;
        private int selectedColor;
        private boolean sharedMachineMode;
        private String initialTitle;
        private int initialColor;
        private boolean initialSharedMode;
        private double initialTargetCapacity;

        public Box(ClientGuiScreen parent) {
            super(parent, 300, 158);
        }

        public void open(CoreModelBox frame) {
            targetFrame = frame;
            selectedColor = initialColor = frame.color;
            setShared(initialSharedMode = frame.isSharedMachineFrame);
            initialTitle = frame.title != null ? frame.title : "";
            initialTargetCapacity = frame.targetPoolCapacity;
            visible = true;
            titleInput = input(w - 32, 18, 64, initialTitle);
            capacityInput = input(45, 16, 8, String.format(Locale.ROOT, "%.1f", initialTargetCapacity));
            focus(titleInput, capacityInput);
        }

        private void setShared(boolean shared) {
            sharedMachineMode = shared;
            h = shared ? 186 : 158;
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            editorFrame(k, x, y, w, h, selectedColor, "gui.gtcalcboard.frame_edit_title");
            k.text(text("gui.gtcalcboard.frame_label_title"), x + 16, y + 31, Theme.MUTED);
            k.text(text("gui.gtcalcboard.frame_label_color"), x + 16, y + 68, Theme.MUTED);
            swatches(k, CoreModelBox.PALETTE, x + 16, y + 80, selectedColor, c -> selectedColor = c);
            k.checkbox(text("gui.gtcalcboard.frame_label_shared_machine"), x + 12, y + 102, w - 28, 16, sharedMachineMode, () -> setShared(!sharedMachineMode));
            if (sharedMachineMode) {
                String label = text("gui.gtcalcboard.frame.target_capacity");
                k.text(label, x + 16, y + 128, Theme.MUTED);
                // The capacity box starts after its label, or at x + 120 when the label is short.
                int inputX = Math.max(x + 22 + k.font.width(label), x + 120);
                place(capacityInput, k, inputX, y + 125);
                int buttonX = inputX + 48;
                k.button("⚖ " + text("gui.gtcalcboard.frame.btn_auto_ratio"), buttonX, y + 124, x + w - 16 - buttonX, 16, this::saveAndBalance);
            }
            place(titleInput, k, x + 16, y + 42);
            saveCancel(k, x + w, y + h - 26, this::commitSave, this::close);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (titleInput.mouseClicked(mouseX, mouseY, button)) focus(titleInput, capacityInput);
            else if (sharedMachineMode && capacityInput.mouseClicked(mouseX, mouseY, button)) focus(capacityInput, titleInput);
            else return super.mouseClicked(mouseX, mouseY, button);
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
            else if (isEnter(keyCode)) commitSave();
            else if (keyCode == GLFW.GLFW_KEY_TAB && sharedMachineMode) {
                if (titleInput.isFocused()) focus(capacityInput, titleInput);
                else focus(titleInput, capacityInput);
            } else if (titleInput.isFocused()) titleInput.keyPressed(keyCode, scanCode, modifiers);
            else if (capacityInput.isFocused()) capacityInput.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (titleInput.isFocused()) titleInput.charTyped(codePoint, modifiers);
            else if (capacityInput.isFocused()) capacityInput.charTyped(codePoint, modifiers);
            return true;
        }

        private void commitSave() {
            String newTitle = titleInput.getValue().trim();
            if (newTitle.isEmpty()) newTitle = initialTitle;
            double newCapacity = parseTargetCapacity();
            if (!initialTitle.equals(newTitle) || initialColor != selectedColor || initialSharedMode != sharedMachineMode
                    || Math.abs(initialTargetCapacity - newCapacity) > 0.0001) {
                CoreHistoryCommands.LayoutSnapshot layoutBefore = CoreHistoryCommands.LayoutSnapshot.capture(parent.getGraph(), targetFrame);
                targetFrame.setTitle(newTitle);
                targetFrame.color = selectedColor;
                targetFrame.setSharedMachineFrame(sharedMachineMode);
                targetFrame.setTargetPoolCapacity(newCapacity);
                CoreHistory.Command command = new CoreHistoryCommands.ModifyFrame(targetFrame.id,
                        initialTitle, newTitle, initialColor, selectedColor,
                        initialSharedMode, sharedMachineMode, initialTargetCapacity, newCapacity);
                // Turning the shared machine layout on or off restacks the machines, so undo must restore their positions.
                parent.recordCommand(initialSharedMode != sharedMachineMode
                        ? new CoreHistoryCommands.RestoreLayoutOnUndo(command, layoutBefore)
                        : command);
                parent.markSummaryDirty();
            }
            close();
        }

        private double parseTargetCapacity() {
            try {
                return Math.max(0.01, Double.parseDouble(capacityInput.getValue().trim()));
            } catch (NumberFormatException ignored) {
                return initialTargetCapacity;
            }
        }

        /** Saves, then sets the machine counts in the Box so the pool runs at the typed capacity. */
        private void saveAndBalance() {
            double targetCapacity = parseTargetCapacity();
            commitSave();
            CoreModelGraph graph = parent.getGraph();
            if (graph == null) return;

            Map<String, Double> oldCounts = new HashMap<>();
            for (CoreModelNode n : graph.getNodes()) oldCounts.put(n.id, n.getMachineCount());

            CoreSolverBalance.Mode mode = Screen.hasAltDown() ? CoreSolverBalance.Mode.FRACTIONAL
                    : (Screen.hasShiftDown() ? CoreSolverBalance.Mode.HARMONIZED
                    : (CoreStorage.getInstance().isAutoRatioFractionalDefault() ? CoreSolverBalance.Mode.FRACTIONAL : CoreSolverBalance.Mode.INTEGER_CEIL));

            int changed = CoreSolverHarmonize.autoRatioFromSharedPool(graph, targetFrame, targetCapacity, mode);
            if (changed <= 0) {
                ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable("message.gtcalcboard.pool_auto_ratio_empty")));
                return;
            }

            List<CoreHistory.Command> subCmds = new ArrayList<>();
            for (CoreModelNode n : graph.getNodes()) {
                double oldC = oldCounts.getOrDefault(n.id, 1.0);
                double newC = n.getMachineCount();
                if (Math.abs(oldC - newC) > 0.0001) subCmds.add(CoreHistoryCommands.ModifyProperty.machineCount(n.id, oldC, newC));
            }
            if (!subCmds.isEmpty()) {
                parent.recordCommand(new CoreHistoryCommands.Compound(subCmds, "Pool Auto Ratio: " + targetFrame.title));
            }

            String capStr = String.format(Locale.ROOT, "%.1f", targetCapacity);
            ClientGuiWidgets.Notice.show(Component.literal("§a⚖ ").append(Component.translatable("message.gtcalcboard.pool_auto_ratio_success", changed, targetFrame.title, capStr)));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
            parent.rebuildWidgets();
        }
    }

    /** Pop-up for a note's title, text and colour. */
    public static class Note extends ClientDialog.Popup {
        private CoreModelBox.Note targetNote;
        private EditBox titleInput;
        private ClientGuiWidgets.BoardEditBox contentInput;
        private int selectedColor;
        private int initialColor;
        private String initialTitle;
        private String initialContent;

        public Note(ClientGuiScreen parent) {
            super(parent, 320, 240);
        }

        public void open(CoreModelBox.Note note) {
            targetNote = note;
            selectedColor = initialColor = note.color;
            initialTitle = note.title != null ? note.title : "";
            initialContent = note.content != null ? note.content : "";
            visible = true;
            titleInput = input(w - 32, 18, 64, initialTitle);
            contentInput = new ClientGuiWidgets.BoardEditBox(Minecraft.getInstance().font, 0, 0, w - 32, 90, Component.empty(), Component.empty());
            contentInput.setCharacterLimit(1024);
            contentInput.setValue(initialContent);
            focus(contentInput, titleInput);
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            editorFrame(k, x, y, w, h, selectedColor, "gui.gtcalcboard.note_edit_title");
            k.text(text("gui.gtcalcboard.note_label_title"), x + 16, y + 31, Theme.MUTED);
            k.text(text("gui.gtcalcboard.note_label_content"), x + 16, y + 71, Theme.MUTED);
            k.text(text("gui.gtcalcboard.frame_label_color"), x + 16, y + 180, Theme.MUTED);
            swatches(k, CoreModelBox.Note.PALETTE, x + 16, y + 192, selectedColor, c -> selectedColor = c);
            place(titleInput, k, x + 16, y + 42);
            place(contentInput, k, x + 16, y + 82);
            saveCancel(k, x + w, y + h - 28, this::commitSave, this::close);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (titleInput.mouseClicked(mouseX, mouseY, button)) focus(titleInput, contentInput);
            else if (contentInput.mouseClicked(mouseX, mouseY, button)) focus(contentInput, titleInput);
            else return super.mouseClicked(mouseX, mouseY, button);
            return true;
        }

        @Override
        public boolean mouseReleased(double mouseX, double mouseY, int button) {
            return contentInput.mouseReleased(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
            return contentInput.mouseDragged(mouseX, mouseY, button, dragX, dragY);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            contentInput.mouseScrolled(mouseX, mouseY, delta);
            return true;
        }

        @Override
        public void tick() {
            titleInput.tick();
            contentInput.tick();
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close();
            else if (isEnter(keyCode) && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) commitSave();
            else if (titleInput.isFocused()) {
                if (isEnter(keyCode)) focus(contentInput, titleInput);
                else titleInput.keyPressed(keyCode, scanCode, modifiers);
            } else if (contentInput.isFocused()) contentInput.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            if (titleInput.isFocused()) titleInput.charTyped(codePoint, modifiers);
            else if (contentInput.isFocused()) contentInput.charTyped(codePoint, modifiers);
            return true;
        }

        private void commitSave() {
            String newTitle = titleInput.getValue().trim();
            if (newTitle.isEmpty()) newTitle = initialTitle;
            String newContent = contentInput.getValue();
            if (!initialTitle.equals(newTitle) || !initialContent.equals(newContent) || initialColor != selectedColor) {
                targetNote.setTitle(newTitle);
                targetNote.setContent(newContent);
                targetNote.color = selectedColor;
                parent.recordCommand(new CoreHistoryCommands.ModifyNote(targetNote.id,
                        initialTitle, newTitle, initialContent, newContent, initialColor, selectedColor));
                parent.markSummaryDirty();
            }
            close();
        }
    }

    /** Searchable list of the ores a processing line can be swapped to. */
    public static class SwapOre extends ClientDialog.Popup {
        private static final int ROW_HEIGHT = 20;
        private static final int LIST_TOP = 50;
        private static final int LIST_HEIGHT = 142;
        private static final int VISIBLE_ROWS = (LIST_HEIGHT - 4) / ROW_HEIGHT;

        private record Row(OreChoice choice, ItemStack icon, String name) {}

        private final List<Row> ores = new ArrayList<>();
        private final List<Row> results = new ArrayList<>();
        private boolean loading;
        private OreSlot slot;
        private EditBox searchBox;
        private int selectedIndex;
        private int scroll;

        public SwapOre(ClientGuiScreen parent) {
            super(parent, 260, 210);
        }

        public void open(OreSlot slot) {
            this.slot = slot;
            visible = true;
            ores.clear();
            searchBox = input(w - 24, 16, 64, "");
            searchBox.setHint(Component.translatable("gui.gtcalcboard.swap_ore.hint"));
            searchBox.setFocused(true);
            loading = true;
            ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null);
            loadWhenReady();
        }

        @Override
        public void tick() {
            if (loading) loadWhenReady();
        }

        private void loadWhenReady() {
            if (ClientSearch.Cache.GLOBAL_CACHED) {
                loading = false;
                for (OreChoice choice : new CoreSolverOres(parent.getGraph(), new ClientSearch.Source()).listOres(slot)) {
                    var item = ForgeRegistries.ITEMS.getValue(choice.itemId());
                    ItemStack icon = item != null && item != Items.AIR ? new ItemStack(item) : ItemStack.EMPTY;
                    String name = icon.isEmpty() ? choice.material().replace('_', ' ') : icon.getHoverName().getString();
                    ores.add(new Row(choice, icon, name));
                }
                ores.sort(Comparator.comparing(Row::name, String.CASE_INSENSITIVE_ORDER));
            }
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
        public boolean closesOnOutsideClick() {
            return true;
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, text("gui.gtcalcboard.swap_ore.title"));
            k.closeBox(x + w - 18, y + 3, this::close);
            place(searchBox, k, x + 12, y + 28);

            int listX = x + 10, listY = y + LIST_TOP, listW = w - 20;
            k.box(listX, listY, listW, LIST_HEIGHT, Theme.SLOT, Theme.LINE);
            if (results.isEmpty()) {
                String key = loading ? "gui.gtcalcboard.swap_ore.loading" : "gui.gtcalcboard.swap_ore.no_results";
                k.g.drawCenteredString(k.font, text(key), listX + listW / 2, listY + LIST_HEIGHT / 2 - 4, Theme.MUTED);
            }
            for (int i = 0; i < VISIBLE_ROWS && scroll + i < results.size(); i++) {
                int index = scroll + i, rowY = listY + 2 + i * ROW_HEIGHT;
                Row row = results.get(index);
                k.row(listX + 2, rowY, listW - 4, ROW_HEIGHT - 1, index == selectedIndex, () -> {
                    selectedIndex = index;
                    confirm();
                });
                if (!row.icon().isEmpty()) k.g.renderItem(row.icon(), listX + 5, rowY + 1);
                k.text(row.name(), listX + 26, rowY + 6, Theme.TEXT);
            }
            if (results.size() > VISIBLE_ROWS) {
                int track = LIST_HEIGHT - 4;
                int bar = Math.max(12, track * VISIBLE_ROWS / results.size());
                int barY = listY + 2 + (track - bar) * scroll / (results.size() - VISIBLE_ROWS);
                k.g.fill(listX + listW - 4, barY, listX + listW - 2, barY + bar, Theme.CARD_LINE);
            }

            k.text("[↑/↓] " + text("gui.gtcalcboard.quick_switcher.nav_hint")
                    + "  [Enter] " + text("gui.gtcalcboard.swap_ore.select_hint"), x + 12, y + h - 12, Theme.FAINT);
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
            close();
            parent.actionHandler.swapOre(slot, row.choice(), row.name());
        }
    }

    public static class TargetRate extends ClientDialog.Popup {
        private CoreModelNode targetNode;
        private int outputIndex = -1;
        private EditBox rateEditBox;

        public TargetRate(ClientGuiScreen parent) {
            super(parent, 280, 155);
        }

        public void open(CoreModelNode node, int outputIndex) {
            if (node == null || outputIndex < 0 || outputIndex >= node.outputs.size()) return;
            this.targetNode = node;
            this.outputIndex = outputIndex;
            this.visible = true;
            this.rateEditBox = new EditBox(Minecraft.getInstance().font, x() + 16, y() + 80, w - 32, 16,
                    Component.translatable("gui.gtcalcboard.editor.target_rate_title"));
            this.rateEditBox.setMaxLength(32);
            this.rateEditBox.setFocused(true);
            CoreModelRecipe.Stack outStack = node.outputs.get(outputIndex);
            double currentRate = singleMachineRate(node, outStack) * node.getMachineCount();
            this.rateEditBox.setValue(currentRate <= 0.0001 ? "1.0/s" : ClientGuiFormat.formatRate(currentRate, outStack).replace("§r", "").trim());
        }

        @Override
        public void close() {
            super.close();
            this.targetNode = null;
            this.rateEditBox = null;
        }

        private static double singleMachineRate(CoreModelNode node, CoreModelRecipe.Stack stack) {
            double singleCps = node.getEffectiveCyclesPerSecond() / Math.max(0.0001, node.getMachineCount());
            return stack.amount * stack.chance * singleCps;
        }

        /** Machine count that gives the typed rate, rounded to 4 decimals; empty when the text is not a rate. */
        private OptionalDouble requiredCount(CoreModelRecipe.Stack stack) {
            OptionalDouble parsed = ClientGui.RateParser.parseRate(rateEditBox.getValue(), stack.isFluid(), ClientGuiFormat.getActiveTimeUnit());
            double singleRate = singleMachineRate(targetNode, stack);
            if (parsed.isEmpty() || singleRate <= 0.00001) return OptionalDouble.empty();
            return OptionalDouble.of(Math.max(0.0001, Math.round(parsed.getAsDouble() / singleRate * 10000.0) / 10000.0));
        }

        @Override
        protected void draw(ClientDialog.Kit k, int x, int y) {
            k.frame(x, y, w, h, "🎯 " + ClientDialog.text("gui.gtcalcboard.editor.target_rate_title"));
            CoreModelRecipe.Stack stack = targetNode.outputs.get(outputIndex);
            ClientRender.Ingredients.render(k.g, stack, x + 16, y + 26);
            k.text(stack.getDisplayName(), x + 38, y + 30, Theme.TEXT);
            String singleStr = ClientGuiFormat.formatRate(singleMachineRate(targetNode, stack), stack);
            k.text(ClientDialog.text("gui.gtcalcboard.editor.target_rate_single", singleStr), x + 16, y + 48, Theme.MUTED);
            k.text(ClientDialog.text("gui.gtcalcboard.editor.target_rate_current", String.format(Locale.ROOT, "%.4f", targetNode.getMachineCount())), x + 16, y + 60, Theme.MUTED);
            rateEditBox.render(k.g, k.mouseX, k.mouseY, 0);
            OptionalDouble count = requiredCount(stack);
            if (count.isPresent()) {
                k.text("✔ " + ClientDialog.text("gui.gtcalcboard.editor.target_rate_preview", String.format(Locale.ROOT, "%.4f", count.getAsDouble())), x + 16, y + 102, Theme.POWER);
            } else {
                k.text(ClientDialog.text("gui.gtcalcboard.editor.target_rate_hint"), x + 16, y + 102, Theme.FAINT);
            }
            k.button(ClientDialog.text("gui.gtcalcboard.apply_btn"), x + w - 120, y + h - 26, 54, 18, ClientDialog.Kit.Style.PRIMARY, this::apply);
            k.button(ClientDialog.text("gui.gtcalcboard.cancel_btn"), x + w - 60, y + h - 26, 48, 18, this::close);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            return visible && (rateEditBox.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button));
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (isEnter(keyCode)) {
                apply();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            return rateEditBox.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            return visible && rateEditBox.charTyped(codePoint, modifiers);
        }

        private void apply() {
            OptionalDouble count = requiredCount(targetNode.outputs.get(outputIndex));
            if (count.isEmpty()) return;
            double finalCount = count.getAsDouble();

            double oldC = targetNode.getMachineCount();
            targetNode.setMachineCount(finalCount);
            targetNode.isBaseNode = true;
            if (targetNode.isCompoundNode() && parent.getGraph() != null) {
                parent.getGraph().syncCompoundParameters(targetNode);
            }
            parent.recordCommand(CoreHistoryCommands.ModifyProperty.machineCount(targetNode.id, oldC, finalCount));
            parent.markSummaryDirty();

            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            String msg = Component.translatable("gui.gtcalcboard.editor.target_rate_applied",
                    targetNode.name, String.format(Locale.ROOT, "%.4f", finalCount)).getString();
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ " + msg));
            close();
        }
    }
}
