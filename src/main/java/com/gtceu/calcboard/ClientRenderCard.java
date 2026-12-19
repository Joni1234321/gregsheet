package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

/** Draws recipe cards, junctions and module pins on the board. */
public class ClientRenderCard {
    private static final Component COUNT_LABEL = Component.translatable("gui.gtcalcboard.count");
    private static final Map<ResourceLocation, ItemStack> MACHINE_ICON_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    public static ItemStack getOrCreateMachineIcon(ResourceLocation iconId) {
        if (iconId == null) return ItemStack.EMPTY;
        return MACHINE_ICON_CACHE.computeIfAbsent(iconId, id -> {
            var item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null || item == Items.AIR) {
                var block = ForgeRegistries.BLOCKS.getValue(id);
                if (block != null && block.asItem() != Items.AIR) {
                    item = block.asItem();
                }
            }
            return item != null && item != Items.AIR ? item.getDefaultInstance() : ItemStack.EMPTY;
        });
    }

    private static ApiModelGraph graphOf(ClientGuiNode widget) {
        if (widget.getParent() != null) return widget.getParent().getGraph();
        return Minecraft.getInstance().screen instanceof ClientGuiScreen bs ? bs.getGraph() : null;
    }

    private static boolean isNodeSelected(ApiModelNode node) {
        return !ClientRender.ExportScope.isActive() && Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.isNodeSelected(node.getId());
    }

    public static void render(ClientGuiNode widget, GuiGraphics graphics, int mouseX, int mouseY, float partialTicks) {
        ApiModelNode node = widget.getNode();
        Font font = Minecraft.getInstance().font;
        int x = (int) node.getPosX();
        int y = (int) node.getPosY();
        int cardW = widget.getWidth();
        int height = widget.getHeight();

        if (node.isReroute()) {
            renderRerouteNode(widget, graphics, font, x, y, mouseX, mouseY);
            return;
        }
        if (node.isBoundaryPin()) {
            renderBoundaryPinNode(widget, graphics, font, node, x, y, mouseX, mouseY);
            return;
        }

        boolean exporting = ClientRender.ExportScope.isActive();
        boolean isModalOpen = Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.isAnyModalOpen();
        double zoom = Minecraft.getInstance().screen instanceof ClientGuiScreen bs ? bs.getZoom() : ClientGuiScreen.lastZoom;
        if (!exporting && (isModalOpen || zoom < 0.28)) {
            renderLOD(widget, graphics, font, x, y, cardW, height, node);
            return;
        }

        ApiModelGraph graph = graphOf(widget);
        boolean isOperational = node.isOperational(graph);

        // Hover effects only follow the mouse while it is over this card.
        boolean isCardHovered = mouseX >= x && mouseX <= x + cardW && mouseY >= y && mouseY <= y + height;
        int activeMouseX = exporting ? Integer.MIN_VALUE : (isCardHovered ? mouseX : -9999);
        int activeMouseY = exporting ? Integer.MIN_VALUE : (isCardHovered ? mouseY : -9999);

        int titleX = (node.getMachineIcon() != null) ? (x + 22) : (x + 6);
        boolean showSmallButtons = isCardHovered && !exporting;
        boolean reserveAllButtons = showSmallButtons || ClientTutorial.getInstance().isActive()
                || (widget.getNameEditor() != null && widget.getNameEditor().isEditing());
        int headerBtnMargin = reserveAllButtons ? 76 : (node.isBaseNode() ? 40 : 6);
        TextCache textCache = widget.getTextCache();
        textCache.update(widget, font, graph, node, cardW);

        renderCardBackground(widget, graphics, node, x, y, cardW, height, isOperational, activeMouseX, activeMouseY);
        renderCardOutline(graphics, node, x, y, cardW, height, isOperational, textCache.starved);
        renderMachineIcon(graphics, node, x, y);
        renderCardTitle(widget, graphics, font, x, y, cardW, titleX, headerBtnMargin, textCache);
        renderHeaderButtons(widget, graphics, font, node, x, y, cardW, activeMouseX, activeMouseY, showSmallButtons);

        int ctrlY = y + ClientGuiNode.HEADER_HEIGHT + 6;
        renderCountControls(widget, graphics, font, x, ctrlY, isCardHovered, mouseX, mouseY, activeMouseX, activeMouseY, isOperational, showSmallButtons);

        if (node.isModule()) {
            String machinesBadge = String.format("§d▦ %d%s", node.getContainedMachineCount(), Component.translatable("gui.gtcalcboard.machine_unit").getString());
            graphics.drawString(font, machinesBadge, x + cardW - 6 - font.width(machinesBadge), ctrlY + 3, 0xFFFFFFFF, false);
        } else if (!node.getAddons().isEmpty()) {
            renderAddonTray(graphics, font, node, x, cardW, ctrlY, isCardHovered, mouseX, mouseY);
        }

        if (!ApiStorage.getInstance().isSlimCardMode()) {
            int row2Y = ctrlY + 18;
            if (!node.isModule()) {
                boolean isGlowing = !exporting && ClientTutorial.getInstance().isMachineConfigButtonGlowing(node.getId());
                CompatGui.getHandlerForNode(node).renderCardControls(widget, graphics, font, node, x, row2Y, cardW, activeMouseX, activeMouseY, isGlowing);
            }
            int infoY = node.isModule() ? (ctrlY + 18) : (row2Y + 18);
            graphics.drawString(font, textCache.rightInfoStr, x + cardW - 6 - textCache.rightInfoW, infoY, 0xFFFFFFFF, false);
            graphics.drawString(font, textCache.fittedPowerStr, x + 6, infoY, 0xFFFFFFFF, false);
        }

        var bounds = widget.getLayoutBounds();
        int sepY = bounds.getSeparatorY();
        graphics.fill(x + 4, sepY, x + cardW - 4, sepY + 1, !isOperational ? 0xFF5A2228 : 0xFF353C4D);

        renderPortRows(widget, graphics, font, node, x, cardW, bounds.getContentStartY(), isCardHovered, mouseX, mouseY, textCache);
        if (node.getTotalHiddenCount() > 0) {
            renderHiddenPortsBadge(widget, graphics, font, node, x, y, cardW, height, isCardHovered, mouseX, mouseY);
        }
        widget.getHiddenPortsPopup().render(graphics, mouseX, mouseY);
        if (!exporting) {
            boolean handleHover = isCardHovered && widget.isResizeHandleHovered(mouseX, mouseY);
            graphics.drawString(font, "⤡", x + cardW - 10, y + height - 11, handleHover ? 0xFF55FFFF : 0x88657595, false);
        }
    }

    private static void renderCardBackground(ClientGuiNode widget, GuiGraphics graphics, ApiModelNode node, int x, int y, int cardW, int height, boolean isOperational, int activeMouseX, int activeMouseY) {
        int cardBg = !isOperational ? 0xFF251417 : (node.isModule() ? 0xFF1D172E : (node.isFusion() ? 0xFF22132D : (node.isGenerator() ? 0xFF122218 : 0xFF1E222B)));
        graphics.fill(x, y, x + cardW, y + height, cardBg);

        boolean hover = widget.isHeaderHovered(activeMouseX, activeMouseY);
        int headerColor;
        if (!isOperational) headerColor = hover ? 0xFF521C22 : 0xFF3D1419;
        else if (node.isModule()) headerColor = hover ? 0xFF3D2A5E : 0xFF2A1C42;
        else if (node.isFusion()) headerColor = hover ? 0xFF4A1E6D : 0xFF35154E;
        else if (node.isGenerator()) headerColor = hover ? 0xFF1E482E : 0xFF163824;
        else headerColor = hover ? 0xFF353C4D : 0xFF2A2E39;
        graphics.fill(x, y, x + cardW, y + ClientGuiNode.HEADER_HEIGHT, headerColor);
    }

    /** Outer outline plus a fainter inner one; selected, inactive and starved cards pulse or glow. */
    private static void renderCardOutline(GuiGraphics graphics, ApiModelNode node, int x, int y, int cardW, int height, boolean isOperational, boolean starvedCache) {
        boolean isSelected = isNodeSelected(node);
        int outlineColor;
        int innerColor = 0;
        if (isSelected) {
            outlineColor = 0xFF00FFFF;
            innerColor = 0x8800FFFF;
        } else if (!isOperational) {
            float pulse = (float) (0.60 + 0.40 * Math.sin(System.currentTimeMillis() / 200.0));
            int red = (int) (170 + 85 * pulse);
            outlineColor = 0xFF000000 | (red << 16) | (0x33 << 8) | 0x33;
            innerColor = (outlineColor & 0x00FFFFFF) | 0x88000000;
        } else if (ApiStorage.getInstance().getWireAnimationMode() == ApiModelTypes.WireAnimation.RATE_MODULATED && starvedCache) {
            float pulse = (float) (0.65 + 0.35 * Math.sin(System.currentTimeMillis() / 240.0));
            outlineColor = 0xFF000000 | ((int) (245 * pulse) << 16) | ((int) (158 * pulse) << 8) | 0x0B;
            innerColor = 0x66F59E0B;
        } else if (node.isModule()) {
            outlineColor = 0xFF9955FF;
            innerColor = 0x559955FF;
        } else if (node.isFusion()) {
            outlineColor = 0xFFCC44FF;
            innerColor = 0x66CC44FF;
        } else if (node.isBaseNode()) {
            outlineColor = 0xFFFFD700;
            innerColor = 0x88FFD700;
        } else if (node.isGenerator()) {
            outlineColor = 0xFF33AA66;
            innerColor = 0x4433AA66;
        } else {
            outlineColor = 0xFF3D4455;
        }
        graphics.renderOutline(x, y, cardW, height, outlineColor);
        if (isSelected) {
            graphics.renderOutline(x - 1, y - 1, cardW + 2, height + 2, 0x8800FFFF);
        }
        if (innerColor != 0) {
            graphics.renderOutline(x + 1, y + 1, cardW - 2, height - 2, innerColor);
        }
    }

    private static void renderMachineIcon(GuiGraphics graphics, ApiModelNode node, int x, int y) {
        ItemStack iconStack = getOrCreateMachineIcon(node.getMachineIcon());
        if (iconStack.isEmpty()) return;
        if (ClientTutorial.getInstance().isMachineIconGlowing(node.getId())) {
            int glowBorder = ClientTutorial.getGlowBorderColor(0xFFFFD700);
            graphics.fill(x + 2, y + 1, x + 20, y + 19, 0x4400E676);
            graphics.renderOutline(x + 2, y + 1, 18, 18, glowBorder);
            graphics.renderOutline(x + 1, y, 20, 20, glowBorder & 0x77FFFFFF);
        }
        ClientRender.Ingredients.renderItemStack(graphics, iconStack, x + 3, y + 2);
    }

    /** Draws the editor text with its selection highlighted. */
    private static void drawSelectedText(GuiGraphics graphics, Font font, String fullTxt, int selStart, int selEnd, int textX, int selTop, int selBottom, int textY) {
        int beforeW = font.width(fullTxt.substring(0, selStart));
        int selW = font.width(fullTxt.substring(selStart, selEnd));
        graphics.fill(textX + beforeW, selTop, textX + beforeW + selW, selBottom, 0xFF0055AA);
        graphics.drawString(font, fullTxt, textX, textY, 0xFFFFFFFF, false);
    }

    private static void renderCardTitle(ClientGuiNode widget, GuiGraphics graphics, Font font, int x, int y, int cardW, int titleX, int headerBtnMargin, TextCache textCache) {
        ClientGuiEditors.Name nameEditor = widget.getNameEditor();
        if (nameEditor != null && nameEditor.isEditing()) {
            int editW = Math.max(60, cardW - (titleX - x) - headerBtnMargin);
            graphics.fill(titleX - 2, y + 2, titleX + editW, y + 18, 0xFF0D1B2A);
            graphics.renderOutline(titleX - 2, y + 2, editW, 16, 0xFF55FFFF);

            var editor = nameEditor.getEditor();
            if (editor != null && editor.hasSelection()) {
                drawSelectedText(graphics, font, editor.getText(), editor.getSelectionStart(), editor.getSelectionEnd(), titleX + 2, y + 5, y + 15, y + 6);
            } else {
                graphics.drawString(font, nameEditor.getDisplayText(), titleX + 2, y + 6, 0xFF55FFFF, false);
            }
        } else {
            String title = textCache.title;
            int availableW = cardW - (titleX - x) - headerBtnMargin;
            if (font.width(title) > availableW) {
                int textW = Math.max(0, availableW - font.width("..."));
                title = font.getSplitter().formattedHeadByWidth(title, textW, net.minecraft.network.chat.Style.EMPTY) + "...";
            }
            graphics.drawString(font, title, titleX, y + 6, textCache.titleColor, false);
        }
    }

    private static void drawHeaderButton(GuiGraphics graphics, Font font, int bx, int by, int bg, int border, String icon, int textDx, int textDy, int textColor) {
        graphics.fill(bx, by, bx + 16, by + 16, bg);
        graphics.renderOutline(bx, by, 16, 16, border);
        graphics.drawString(font, icon, bx + textDx, by + textDy, textColor, false);
    }

    /** Buttons appear while the card is hovered. The balance marker and tutorial highlights always show. */
    private static void renderHeaderButtons(ClientGuiNode widget, GuiGraphics graphics, Font font, ApiModelNode node, int x, int y, int cardW, int activeMouseX, int activeMouseY, boolean showAll) {
        boolean exporting = ClientRender.ExportScope.isActive();
        boolean inTutorial = !exporting && ClientTutorial.getInstance().isActive();
        int by = y + 2;
        if (showAll) {
            int sx = x + cardW - 72;
            if (node.isModule()) {
                boolean hover = widget.isExpandButtonHovered(activeMouseX, activeMouseY);
                drawHeaderButton(graphics, font, sx, by, hover ? 0xFF5A3A8A : 0xFF352055, hover ? 0xFFCC88FF : 0xFF7744AA, "⤢", 4, 3, hover ? 0xFFFFFFFF : 0xFFDDAAFF);
            } else if (!node.isReroute()) {
                boolean hover = widget.isSwitchButtonHovered(activeMouseX, activeMouseY);
                drawHeaderButton(graphics, font, sx, by, hover ? 0xFF2A4866 : 0xFF1D2F44, hover ? 0xFF5B9BD5 : 0xFF35587A, "⟲", 4, 4, hover ? 0xFFFFFFFF : 0xFF88CCFF);
            }
            boolean flipHover = widget.isFlipButtonHovered(activeMouseX, activeMouseY);
            drawHeaderButton(graphics, font, x + cardW - 54, by, flipHover ? 0xFF3A4456 : 0xFF222834, flipHover ? 0xFF88AAFF : 0xFF4A5568,
                    node.isFlipped() ? "⬅" : "➔", 5, 4, flipHover ? 0xFFFFFFFF : 0xFFAAAAAA);
        }

        if (showAll || node.isBaseNode() || (inTutorial && ClientTutorial.getInstance().isNodeBaseTargetButtonGlowing(node.getId()))) {
            int tx = x + cardW - 36;
            boolean glowing = !exporting && ClientTutorial.getInstance().isNodeBaseTargetButtonGlowing(node.getId());
            boolean hover = widget.isTargetButtonHovered(activeMouseX, activeMouseY);
            int bg = node.isBaseNode() ? 0xFF886600 : (glowing ? ClientTutorial.getGlowBgColor(0xFF222834) : (hover ? 0xFF3A4456 : 0xFF222834));
            int border = node.isBaseNode() ? 0xFFFFD700 : (glowing ? ClientTutorial.getGlowBorderColor(0xFF4A5568) : (hover ? 0xFF88AAFF : 0xFF4A5568));
            graphics.fill(tx, by, tx + 16, by + 16, bg);
            graphics.renderOutline(tx, by, 16, 16, border);
            if (glowing) {
                graphics.renderOutline(tx - 1, by - 1, 18, 18, border & 0x77FFFFFF);
            }
            graphics.drawString(font, "⌖", tx + 5, by + 4, (node.isBaseNode() || glowing) ? 0xFFFFEE55 : 0xFFAAAAAA, false);
        }

        if (showAll || (inTutorial && ClientTutorial.getInstance().isNodeCloseButtonGlowing(node.getId()))) {
            int cx = x + cardW - 18;
            boolean glowing = !exporting && ClientTutorial.getInstance().isNodeCloseButtonGlowing(node.getId());
            boolean hover = widget.isCloseButtonHovered(activeMouseX, activeMouseY);
            graphics.fill(cx, by, cx + 16, by + 16, (hover || glowing) ? 0xFFFF4444 : 0x44FF4444);
            if (glowing) {
                graphics.renderOutline(cx - 1, by - 1, 18, 18, 0xFFFF5555);
            }
            graphics.drawString(font, "x", cx + 5, by + 3, 0xFFFFFFFF, false);
        }
    }

    private static void renderCountControls(ClientGuiNode widget, GuiGraphics graphics, Font font, int x, int ctrlY, boolean isCardHovered, int mouseX, int mouseY, int activeMouseX, int activeMouseY, boolean isOperational, boolean showScaleButtons) {
        ClientGuiEditors.Count countEditor = widget.getCountEditor();
        String countText = countEditor.getDisplayText();

        graphics.drawString(font, COUNT_LABEL, x + 6, ctrlY + 3, !isOperational ? 0xFFFF8888 : 0xFFAAAAAA, false);

        int btnCol = !isOperational ? 0xFFFF8888 : 0xFFFFFFFF;
        int countMinusX = x + 36;
        drawBtn(graphics, font, "-", 5, countMinusX, ctrlY, 14, 14, activeMouseX, activeMouseY, btnCol, !isOperational, false);

        int countTextW = font.width(countText);
        int countBoxW = Math.max(28, countTextW + 6);
        int countBoxX = countMinusX + 16;

        boolean countHover = isCardHovered && mouseX >= countBoxX && mouseX <= countBoxX + countBoxW && mouseY >= ctrlY && mouseY <= ctrlY + 14;
        boolean isEditing = countEditor.isEditing();
        int countBg = isEditing ? 0xFF0D1B2A : (!isOperational ? (countHover ? 0xFF36161A : 0xFF220E12) : (countHover ? 0xFF252A36 : 0xFF14171E));
        int countBorder = isEditing ? 0xFF55FFFF : (!isOperational ? (countHover ? 0xFFFF6666 : 0xFF993333) : (countHover ? 0xFF5577AA : 0xFF3D4455));
        graphics.fill(countBoxX, ctrlY, countBoxX + countBoxW, ctrlY + 14, countBg);
        graphics.renderOutline(countBoxX, ctrlY, countBoxW, 14, countBorder);
        if (isEditing && countEditor.getEditor() != null && countEditor.getEditor().hasSelection()) {
            var editor = countEditor.getEditor();
            String fullTxt = editor.getText();
            drawSelectedText(graphics, font, fullTxt, editor.getSelectionStart(), editor.getSelectionEnd(),
                    countBoxX + (countBoxW - font.width(fullTxt)) / 2, ctrlY + 2, ctrlY + 12, ctrlY + 3);
        } else {
            graphics.drawString(font, countText, countBoxX + (countBoxW - countTextW) / 2, ctrlY + 3, isEditing ? 0xFF55FFFF : (!isOperational ? 0xFFFFB3B3 : 0xFFFFFFAA), false);
        }

        int afterCountX = countBoxX + countBoxW + 2;
        drawBtn(graphics, font, "+", 7, afterCountX, ctrlY, 14, 14, activeMouseX, activeMouseY, btnCol, !isOperational, false);
        if (showScaleButtons) {
            drawBtn(graphics, font, "/2", 10, afterCountX + 16, ctrlY, 16, 14, activeMouseX, activeMouseY, btnCol, !isOperational, false);
            drawBtn(graphics, font, "x2", 11, afterCountX + 34, ctrlY, 16, 14, activeMouseX, activeMouseY, btnCol, !isOperational, false);
        }

        var circuitBounds = widget.getLayoutBounds().getCircuitIconBounds();
        int circuit = widget.getNode().getCircuitNumber();
        if (!circuitBounds.isEmpty() && circuit >= 0) {
            renderCircuitIcon(graphics, font, circuit, circuitBounds, isCardHovered, mouseX, mouseY);
        }
    }

    private static void renderCircuitIcon(GuiGraphics graphics, Font font, int circuit, ClientGuiLayout.Bounds.RectBounds bounds, boolean isCardHovered, int mouseX, int mouseY) {
        int cx = bounds.x();
        int cy = bounds.y();
        ItemStack stack = ClientRender.Ingredients.getProgrammedCircuitStack(circuit);
        if (!stack.isEmpty()) {
            graphics.renderItem(stack, cx, cy);
            // Without GregTech the fallback item gets the number drawn on it.
            if (stack.is(Items.REPEATER)) {
                String numStr = String.valueOf(circuit);
                graphics.pose().pushPose();
                graphics.pose().translate(cx + 8, cy + 8, 200.0f);
                graphics.pose().scale(0.7f, 0.7f, 1.0f);
                graphics.drawString(font, numStr, -font.width(numStr) / 2, -4, 0xFF55FF55, true);
                graphics.pose().popPose();
            }
        }
        if (isCardHovered && bounds.contains(mouseX, mouseY)) {
            graphics.renderOutline(cx - 1, cy - 1, bounds.width() + 2, bounds.height() + 2, 0x8055FFFF);
        }
    }

    /** Up to three add-on icons right-aligned on the count row, then "+n" for the rest. */
    private static void renderAddonTray(GuiGraphics graphics, Font font, ApiModelNode node, int x, int cardW, int ctrlY, boolean isCardHovered, int mouseX, int mouseY) {
        List<ApiCatalogAddon> addons = node.getAddons();
        int trayX = x + cardW - 6;
        for (int a = Math.min(addons.size(), 3) - 1; a >= 0; a--) {
            ApiCatalogAddon addon = addons.get(a);
            trayX -= 15;
            boolean iconHover = isCardHovered && mouseX >= trayX && mouseX <= trayX + 14 && mouseY >= ctrlY - 1 && mouseY <= ctrlY + 13;
            graphics.fill(trayX, ctrlY - 1, trayX + 14, ctrlY + 13, iconHover ? 0xFF2F3B4D : 0xFF181D26);
            graphics.renderOutline(trayX, ctrlY - 1, 14, 14, iconHover ? 0xFF58D3FF : 0xFF354054);

            ItemStack sample = addon.getRenderItemStack();
            if (sample != null && !sample.isEmpty()) {
                graphics.pose().pushPose();
                graphics.pose().translate(trayX + 2.0, ctrlY + 1.0, 0.0);
                graphics.pose().scale(0.625f, 0.625f, 1.0f);
                ClientRender.Ingredients.renderItemStack(graphics, sample, 0, 0);
                if (sample.getCount() > 1) {
                    graphics.renderItemDecorations(font, sample, 0, 0);
                }
                graphics.pose().popPose();
            }
            if (addon.getCategory() == ApiCatalogAddon.Category.REFLECTOR && !node.hasValidReflector()) {
                graphics.fill(trayX + 7, ctrlY - 2, trayX + 15, ctrlY + 6, 0xFFFF2222);
                graphics.drawString(font, "!", trayX + 9, ctrlY - 3, 0xFFFFFFFF, false);
            }
        }
        if (addons.size() > 3) {
            String extraStr = "+" + (addons.size() - 3);
            trayX -= (font.width(extraStr) + 3);
            graphics.drawString(font, "§b" + extraStr, trayX, ctrlY + 2, 0xFFFFFFFF, false);
        }
    }

    /** Inputs on the left and outputs on the right, swapped on flipped cards. */
    private static void renderPortRows(ClientGuiNode widget, GuiGraphics graphics, Font font, ApiModelNode node, int x, int cardW, int contentY, boolean isCardHovered, int mouseX, int mouseY, TextCache textCache) {
        List<Integer> visInputs = node.getVisibleInputIndices();
        List<Integer> visOutputs = node.getVisibleOutputIndices();
        boolean flipped = node.isFlipped();
        boolean hasBoth = !node.getInputs().isEmpty() && !node.getOutputs().isEmpty();

        for (int r = 0; r < Math.max(visInputs.size(), visOutputs.size()); r++) {
            int rowY = contentY + r * 18;
            int inIdx = r < visInputs.size() ? visInputs.get(r) : -1;
            int outIdx = r < visOutputs.size() ? visOutputs.get(r) : -1;
            int leftIdx = flipped ? outIdx : inIdx;
            int rightIdx = flipped ? inIdx : outIdx;
            if (leftIdx >= 0) {
                renderSlot(widget, graphics, font, node, x, cardW, rowY, textCache.leftPortTexts.get(r), leftIdx, !flipped, true, hasBoth, isCardHovered, mouseX, mouseY);
            }
            if (rightIdx >= 0) {
                renderSlot(widget, graphics, font, node, x, cardW, rowY, textCache.rightPortTexts.get(r), rightIdx, flipped, false, hasBoth, isCardHovered, mouseX, mouseY);
            }
        }
    }

    private static void renderSlot(ClientGuiNode widget, GuiGraphics graphics, Font font, ApiModelNode node, int x, int cardW, int rowY, TextCache.PortText text,
                                   int idx, boolean isInput, boolean onLeft, boolean hasBoth, boolean isCardHovered, int mouseX, int mouseY) {
        ApiModelRecipe.Stack stack = (isInput ? node.getInputs() : node.getOutputs()).get(idx);
        int portX = onLeft ? x + 4 : x + cardW - 10;
        int portY = rowY + 5;
        boolean exporting = ClientRender.ExportScope.isActive();

        boolean isPortGlowing = !exporting && ClientTutorial.getInstance().isPortGlowing(node.getId(), isInput, idx);
        boolean isPortSelected = !exporting && Minecraft.getInstance().screen instanceof ClientGuiScreen bs && bs.isPortSelected(node.getId(), isInput, idx);
        if (isPortSelected) {
            int slotW = hasBoth ? ((cardW / 2) - 4) : (cardW - 4);
            int startX = (!onLeft && hasBoth) ? (x + (cardW / 2) + 2) : (x + 2);
            graphics.fill(startX, rowY - 2, startX + slotW, rowY + 16, 0x4438BDF8);
        }
        boolean isVoided = !isInput && node.isOutputPortVoided(idx);
        int baseColor = isInput ? 0xFF5599FF : 0xFF55FF88;
        int portColor = isPortSelected ? 0xFF38BDF8 : (isVoided ? 0xFFA855F7 : (isPortGlowing ? ClientTutorial.getGlowBorderColor(baseColor) : (text != null ? text.portColor() : baseColor)));
        var port = widget.getLayoutBounds().findPort(isInput, idx);
        boolean portHover = isCardHovered && port != null && port.hitBox().contains(mouseX, mouseY);
        graphics.fill(portX, portY, portX + 6, portY + 6, portHover ? 0xFFFFFFFF : portColor);
        if (isPortGlowing || isPortSelected) {
            graphics.renderOutline(portX - 2, portY - 2, 10, 10, isPortSelected ? 0xFF38BDF8 : portColor);
        } else if (isVoided) {
            graphics.renderOutline(portX - 1, portY - 1, 8, 8, 0xFFA855F7);
        }

        int iconX = onLeft ? x + 12 : x + cardW - 28;
        if (text != null && !onLeft) {
            graphics.drawString(font, text.text(), x + cardW - 30 - text.width(), rowY + 4, isVoided ? 0xFFC084FC : text.textColor(), false);
        }
        ClientRender.Ingredients.render(graphics, stack, iconX, rowY - 1);
        if (isInput && stack.hasAlternatives()) {
            renderAlternativeBadge(graphics, font, iconX, rowY - 1);
        }
        if (text != null && onLeft) {
            graphics.drawString(font, text.text(), x + 30, rowY + 4, isVoided ? 0xFFC084FC : text.textColor(), false);
        }
    }

    private static void renderHiddenPortsBadge(ClientGuiNode widget, GuiGraphics graphics, Font font, ApiModelNode node, int x, int y, int cardW, int height, boolean isCardHovered, int mouseX, int mouseY) {
        int hiddenIn = node.getHiddenInputCount();
        int hiddenOut = node.getHiddenOutputCount();
        String hiddenText;
        if (hiddenIn > 0 && hiddenOut == 0) {
            hiddenText = hiddenIn == 1
                    ? Component.translatable("gui.gtcalcboard.hidden_port_single_input", 1).getString()
                    : Component.translatable("gui.gtcalcboard.hidden_port_multi_inputs", hiddenIn).getString();
        } else if (hiddenOut > 0 && hiddenIn == 0) {
            hiddenText = hiddenOut == 1
                    ? Component.translatable("gui.gtcalcboard.hidden_port_single_output", 1).getString()
                    : Component.translatable("gui.gtcalcboard.hidden_port_multi_outputs", hiddenOut).getString();
        } else {
            hiddenText = Component.translatable("gui.gtcalcboard.hidden_port_mixed", node.getTotalHiddenCount()).getString();
        }

        int textW = font.width(hiddenText);
        int badgeX = x + cardW - textW - 14;
        int badgeY = y + height - 13;
        boolean badgeHover = isCardHovered && widget.isHiddenPortsBadgeHovered(mouseX, mouseY);
        if (badgeHover) {
            graphics.fill(badgeX - 3, badgeY - 2, badgeX + textW + 3, badgeY + 10, 0x443388FF);
            graphics.renderOutline(badgeX - 3, badgeY - 2, textW + 6, 12, 0xFF55AAFF);
        }
        graphics.drawString(font, hiddenText, badgeX, badgeY, badgeHover ? 0xFFFFFFFF : 0xFFB0B0C0, false);
    }

    private static void renderAlternativeBadge(GuiGraphics graphics, Font font, int itemX, int itemY) {
        int bx = itemX + 8;
        int by = itemY + 8;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.fill(bx, by, bx + 9, by + 9, 0xF00D1626);
        graphics.renderOutline(bx, by, 9, 9, 0xFFFFD700);
        graphics.drawString(font, "§e⟲", bx + 2, by, 0xFFFFFFFF, false);
        graphics.pose().popPose();
    }

    public static void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textColor) {
        drawBtn(graphics, font, text, -1, bx, by, bw, bh, mx, my, textColor, false, false);
    }

    public static void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textColor, boolean isGlowing) {
        drawBtn(graphics, font, text, -1, bx, by, bw, bh, mx, my, textColor, false, isGlowing);
    }

    public static void drawBtn(GuiGraphics graphics, Font font, String text, int bx, int by, int bw, int bh, int mx, int my, int textColor, boolean isAlert, boolean isGlowing) {
        drawBtn(graphics, font, text, -1, bx, by, bw, bh, mx, my, textColor, isAlert, isGlowing);
    }

    /** textW < 0 measures the text. Alert buttons are red. */
    public static void drawBtn(GuiGraphics graphics, Font font, String text, int textW, int bx, int by, int bw, int bh, int mx, int my, int textColor, boolean isAlert, boolean isGlowing) {
        boolean hover = mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
        int defaultBg = isAlert ? 0xFF351818 : 0xFF282E3B;
        int defaultBorder = isAlert ? 0xFFFF4444 : 0xFF3D4455;
        int bg = isGlowing ? ClientTutorial.getGlowBgColor(defaultBg) : (hover ? (isAlert ? 0xFF4D2222 : 0xFF3E475A) : defaultBg);
        int border = isGlowing ? ClientTutorial.getGlowBorderColor(defaultBorder) : (hover ? (isAlert ? 0xFFFF7777 : 0xFF657595) : defaultBorder);
        graphics.fill(bx, by, bx + bw, by + bh, bg);
        graphics.renderOutline(bx, by, bw, bh, border);
        int actualW = textW >= 0 ? textW : font.width(text);
        graphics.drawString(font, text, bx + (bw - actualW) / 2, by + (bh - 8) / 2, isAlert ? 0xFFFF8888 : textColor, false);
    }

    public static String formatRate(double rate, boolean isFluid) {
        return ClientGuiFormat.formatRate(rate, isFluid);
    }

    /** Simple card drawn when zoomed far out or behind a dialog. */
    private static void renderLOD(ClientGuiNode widget, GuiGraphics graphics, Font font, int x, int y, int cardW, int height, ApiModelNode node) {
        graphics.fill(x, y, x + cardW, y + height, node.isModule() ? 0xF01D172E : (node.isGenerator() ? 0xF0122218 : 0xF01E222B));
        graphics.fill(x, y, x + cardW, y + ClientGuiNode.HEADER_HEIGHT, node.isModule() ? 0xFF3D2A5E : (node.isGenerator() ? 0xFF1E482E : 0xFF353C4D));
        graphics.renderOutline(x, y, cardW, height, node.isModule() ? 0xFF9955FF : (node.isBaseNode() ? 0xFFFFD700 : (node.isGenerator() ? 0xFF33AA66 : 0xFF3D4455)));

        String title = (node.isModule() ? "▦ " : (node.isBaseNode() ? "★ " : (node.isGenerator() ? "⚡ " : ""))) + node.getName();
        int maxTitleChars = Math.max(6, (cardW - 12) / 6);
        if (title.length() > maxTitleChars) title = title.substring(0, Math.max(2, maxTitleChars - 2)) + "...";
        graphics.drawString(font, title, x + 6, y + 6, node.isModule() ? 0xFFFFB3FF : (node.isBaseNode() ? 0xFFFFE066 : (node.isGenerator() ? 0xFF77FFAA : 0xFFE0E0E0)), false);
        graphics.drawString(font, String.format("Count: %.2f", node.getMachineCount()), x + 6, y + ClientGuiNode.HEADER_HEIGHT + 6, 0xFF55FFFF, false);

        for (int i = 0; i < node.getInputs().size(); i++) {
            int px = Math.round(widget.getInputPortX(i));
            int py = Math.round(widget.getInputPortY(i));
            graphics.fill(px - 3, py - 3, px + 3, py + 3, 0xFF5599FF);
        }
        for (int i = 0; i < node.getOutputs().size(); i++) {
            int px = Math.round(widget.getOutputPortX(i));
            int py = Math.round(widget.getOutputPortY(i));
            graphics.fill(px - 3, py - 3, px + 3, py + 3, node.isOutputPortVoided(i) ? 0xFFA855F7 : 0xFF55FF88);
        }
    }

    /** Slot dot on a junction or module pin. */
    private static void renderSmallDot(GuiGraphics graphics, int dotX, int y, boolean hover) {
        graphics.fill(dotX, y + 14, dotX + 4, y + 18, hover ? 0xFF00FFFF : 0xFF38BDF8);
        graphics.renderOutline(dotX - 1, y + 13, 6, 6, hover ? 0xFFFFFFFF : 0x88000000);
    }

    /** Small rate text centred above a junction. */
    private static void renderSmallRate(GuiGraphics graphics, Font font, String rateStr, int x, int y, int color) {
        int rw = font.width(rateStr);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.pose().scale(0.7f, 0.7f, 1.0f);
        graphics.drawString(font, rateStr, (int) ((x + 16) / 0.7f - rw / 2), (int) ((y + 1) / 0.7f), color, true);
        graphics.pose().popPose();
    }

    private static void renderRerouteNode(ClientGuiNode widget, GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        ApiModelNode node = widget.getNode();
        boolean isSelected = isNodeSelected(node);
        boolean isHovered = widget.isPointInside(mouseX, mouseY);
        boolean isFlipped = node.isFlipped();

        graphics.fill(x + 2, y + 2, x + 30, y + 30, isHovered ? 0xF0334155 : 0xF01E293B);

        // Border by role; most roles also get a fainter second ring.
        int border;
        int ring;
        boolean isGlow = ClientTutorial.getInstance().isJunctionGlowing(node.getId());
        if (isGlow) {
            border = ClientTutorial.getGlowBorderColor(0xFF00FF88);
            ring = border;
        } else if (isSelected) {
            border = 0xFF00FFFF;
            ring = 0x8800FFFF;
        } else if (node.isBaseNode()) {
            border = 0xFFFFD700;
            ring = 0x88FFD700;
        } else if (node.isVoidSink()) {
            border = 0xFFA855F7;
            ring = 0x44A855F7;
        } else if (node.isFixedDrain()) {
            border = 0xFFF97316;
            ring = 0x44F97316;
        } else if (node.isInfiniteSupply()) {
            border = 0xFF38BDF8;
            ring = 0x4438BDF8;
        } else if (node.isExternalSupply()) {
            border = 0xFF34D399;
            ring = 0x4434D399;
        } else {
            border = isHovered ? 0xFF94A3B8 : 0xFF64748B;
            ring = 0;
        }
        graphics.renderOutline(x + 2, y + 2, 28, 28, border);
        if (isGlow || ring != 0) {
            graphics.renderOutline(x + 1, y + 1, 30, 30, ring);
        }

        ApiModelRecipe.Stack stack = !node.getInputs().isEmpty() ? node.getInputs().get(0) : null;
        boolean isFluid = stack != null && stack.isFluid();
        if (node.isInfiniteSupply()) {
            graphics.fill(x + 19, y + 1, x + 31, y + 10, 0xEE0B132B);
            graphics.renderOutline(x + 19, y + 1, 12, 9, 0xFF38BDF8);
            graphics.drawString(font, "∞", x + 22, y + 1, 0xFF38BDF8, false);
        } else if (node.isVoidSink()) {
            graphics.fill(x + 13, y + 1, x + 31, y + 10, 0xEE1E1035);
            graphics.renderOutline(x + 13, y + 1, 18, 9, 0xFFA855F7);
            graphics.drawString(font, "VOID", x + 15, y + 1, 0xFFA855F7, false);
        } else if (node.isFixedDrain()) {
            renderSmallRate(graphics, font, "-" + ClientGuiFormat.formatRate(node.getExternalDrainRate(), isFluid), x, y, 0xFFF87171);
        } else if (node.isExternalSupply()) {
            renderSmallRate(graphics, font, "+" + ClientGuiFormat.formatRate(node.getExternalSupplyRate(), isFluid), x, y, 0xFF34D399);
        }

        if (node.isBaseNode()) {
            graphics.fill(x + 1, y + 21, x + 11, y + 31, 0xEE2A2005);
            graphics.renderOutline(x + 1, y + 21, 10, 10, 0xFFFFD700);
            graphics.drawString(font, "⌖", x + 3, y + 22, 0xFFFFEE55, false);
        }

        renderSmallDot(graphics, isFlipped ? x + 28 : x, y, widget.getHoveredInputPortIndex(mouseX, mouseY) >= 0);
        renderSmallDot(graphics, isFlipped ? x : x + 28, y, widget.getHoveredOutputPortIndex(mouseX, mouseY) >= 0);

        if (stack != null) {
            ClientRender.Ingredients.render(graphics, stack, x + 8, y + 8);
        } else {
            graphics.drawString(font, isFlipped ? "⬅" : "➔", x + 12, y + 12, 0xFF94A3B8, false);
        }

        // Target amount: the inline editor, or the amount (shrunk when wide).
        ClientGuiEditors.TargetBatch batchEditor = widget.getTargetBatchEditor();
        if (batchEditor.isEditing()) {
            String editStr = batchEditor.getDisplayText();
            int textW = font.width(editStr);
            int boxW = Math.max(28, textW + 6);
            int boxX = x + 16 - boxW / 2;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300);
            graphics.fill(boxX, y + 19, boxX + boxW, y + 29, 0xF00F172A);
            graphics.renderOutline(boxX, y + 19, boxW, 10, 0xFF38BDF8);
            graphics.drawString(font, editStr, boxX + (boxW - textW) / 2, y + 20, 0xFFFFFFFF, false);
            graphics.pose().popPose();
        } else if (node.hasTargetBatch()) {
            String amountStr = ClientGuiFormat.formatBatchAmount(node.getTargetBatchAmount(), isFluid);
            int textW = font.width(amountStr);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200);
            if (textW > 26) {
                graphics.pose().scale(0.8f, 0.8f, 1.0f);
                graphics.drawString(font, amountStr, (int) ((x + 16) / 0.8f - textW / 2), (int) ((y + 21) / 0.8f), 0xFFFFEE55, true);
            } else {
                graphics.drawString(font, amountStr, x + 16 - textW / 2, y + 21, 0xFFFFEE55, true);
            }
            graphics.pose().popPose();
        }

        if (node.hasTargetBatch() || batchEditor.isEditing()) {
            renderJunctionTimeBadge(graphics, font, graphOf(widget), node, x, y);
        }
        if (node.isLinkedJunction()) {
            renderLinkedJunctionBadge(widget, graphics, font, x, y, mouseX, mouseY);
        }
    }

    /** Badge above a junction linked to another page: link, broken link, loop, or short supply. */
    private static void renderLinkedJunctionBadge(ClientGuiNode widget, GuiGraphics graphics, Font font, int x, int y, int mouseX, int mouseY) {
        ApiModelNode node = widget.getNode();
        String srcPageId = node.getLinkedSourcePageId();
        String srcNodeId = node.getLinkedSourceNodeId();
        ApiStoragePages.Page srcPage = (srcPageId != null && !srcPageId.isEmpty()) ? ApiStorage.PageRegistry.resolvePage(srcPageId) : null;
        ApiModelNode srcNode = (srcPage != null && srcNodeId != null) ? srcPage.getGraph().findNodeById(srcNodeId) : null;
        ApiSolverWorkspace.WorkspaceFlowResult flowResult = ApiSolverWorkspace.getLastResult();

        String text;
        int border, bg, textCol;
        if (srcPage == null || srcNode == null) {
            text = "\u26A0 " + Component.translatable("gui.gtcalcboard.junction.badge_broken_link").getString();
            border = 0xFFEF4444;
            bg = 0xEE3B0707;
            textCol = 0xFFFCA5A5;
        } else if (flowResult != null && flowResult.isCircular(node.getId())) {
            text = "\u26A0 " + Component.translatable("gui.gtcalcboard.junction.badge_circular_loop").getString();
            border = 0xFFA855F7;
            bg = 0xEE2E0854;
            textCol = 0xFFE9D5FF;
        } else {
            ApiModelGraph graph = graphOf(widget);
            double demand = graph != null ? ApiSolverLinear.Matrix.calculateTotalConnectedPortDemand(graph, node, 0, null) : 0.0;
            double effectiveDemand = graph != null ? ApiSolverLinear.Matrix.calculateTotalConnectedPortEffectiveDemand(graph, node, 0) : demand;
            double alloc = node.getAllocatedInputRate();
            if (effectiveDemand > 0.0001 && alloc < effectiveDemand - 0.0001) {
                ApiModelRecipe.Stack rStack = node.getRerouteIngredient();
                text = "\u26A0 " + ClientGuiFormat.formatRate(alloc, rStack) + " / " + ClientGuiFormat.formatRate(effectiveDemand, rStack);
                border = 0xFFF97316;
                bg = 0xEE431407;
                textCol = 0xFFFED7AA;
            } else {
                text = "\uD83D\uDD17 " + (srcPage.getName() != null && !srcPage.getName().isEmpty() ? srcPage.getName() : "Page");
                border = 0xFF38BDF8;
                bg = 0xEE082F49;
                textCol = 0xFFBAE6FD;
            }
        }

        int badgeW = Math.max(36, font.width(text) + 8);
        int badgeX = x + 16 - badgeW / 2;
        int badgeY = y - 13;
        graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, bg);
        graphics.renderOutline(badgeX, badgeY, badgeW, 11, widget.isLinkedBadgeHovered(mouseX, mouseY) ? 0xFFFFFFFF : border);
        graphics.drawString(font, text, badgeX + 4, badgeY + 2, textCol, false);
    }

    /** Below a junction with a target amount: time to drain it (source junction) or to fill it. */
    private static void renderJunctionTimeBadge(GuiGraphics graphics, Font font, ApiModelGraph graph, ApiModelNode node, int x, int y) {
        double targetAmount = node.getTargetBatchAmount();
        String badgeStr;
        int badgeBorder;
        int textColor;
        if (isInputSourceJunction(graph, node)) {
            double drainRate = ApiSolverEta.calculateNetOutflowRate(graph, node);
            double depletionSec = ApiSolverEta.calculateDepletionTime(graph, node, targetAmount, drainRate);
            badgeStr = "DT: " + ClientGuiFormat.formatETA(depletionSec);
            badgeBorder = Double.isInfinite(depletionSec) ? 0xFF475569 : 0xFF0284C7;
            textColor = Double.isInfinite(depletionSec) ? 0xFF94A3B8 : 0xFF7DD3FC;
        } else {
            double netRate = ApiSolverEta.calculateNetInflowRate(graph, node, 0);
            double etaSec = ApiSolverEta.calculateETA(graph, node, targetAmount, netRate);
            badgeStr = "ET: " + ClientGuiFormat.formatETA(etaSec);
            badgeBorder = Double.isInfinite(etaSec) ? 0xFF7F1D1D : (netRate > 0 ? 0xFF15803D : 0xFF475569);
            textColor = Double.isInfinite(etaSec) ? 0xFFFCA5A5 : (netRate > 0 ? 0xFF86EFAC : 0xFFCBD5E1);
        }

        int textW = font.width(badgeStr);
        int badgeW = Math.max(32, textW + 6);
        int badgeX = x + 16 - badgeW / 2;
        int badgeY = y + 33;
        graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, 0xEE0B132B);
        graphics.renderOutline(badgeX, badgeY, badgeW, 11, badgeBorder);
        graphics.drawString(font, badgeStr, badgeX + (badgeW - textW) / 2, badgeY + 2, textColor, false);
    }

    /** A plain junction with outgoing wires and none coming in. */
    public static boolean isInputSourceJunction(ApiModelGraph graph, ApiModelNode node) {
        if (graph == null || node == null || !node.isReroute()) return false;
        if (node.isExternalSupply() || node.isInfiniteSupply() || node.isVoidSink() || node.isFixedDrain()) return false;
        boolean hasIncoming = false;
        boolean hasOutgoing = false;
        for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
            hasIncoming |= edge.toNodeId().equals(node.getId());
            hasOutgoing |= edge.fromNodeId().equals(node.getId());
        }
        return !hasIncoming && hasOutgoing;
    }

    /** A module's input or output pin: IN/OUT tag, ingredient, rate, one slot dot, and a remove button on hover. */
    private static void renderBoundaryPinNode(ClientGuiNode widget, GuiGraphics graphics, Font font, ApiModelNode pin, int x, int y, int mouseX, int mouseY) {
        boolean isSelected = isNodeSelected(pin);
        boolean isHovered = widget.isPointInside(mouseX, mouseY);
        boolean isInput = pin.asBoundaryPin().getDirection() == ApiModelPorts.BoundaryPin.PinDirection.INPUT;
        boolean isFlipped = pin.isFlipped();
        int edgeCol = isInput ? 0xFF0D9488 : 0xFFD97706;
        int textCol = isInput ? 0xFF5EEAD4 : 0xFFFCD34D;

        graphics.fill(x + 2, y + 2, x + 30, y + 30, isHovered ? (isInput ? 0xF0133E3A : 0xF03D280A) : (isInput ? 0xF00D2825 : 0xF02A1A07));
        int border = isSelected ? 0xFF00FFFF : (isHovered ? (isInput ? 0xFF2DD4BF : 0xFFFBBF24) : edgeCol);
        graphics.renderOutline(x + 2, y + 2, 28, 28, border);
        if (isSelected) {
            graphics.renderOutline(x + 1, y + 1, 30, 30, 0x8800FFFF);
        }

        String dirText = isInput ? "IN" : "OUT";
        int dirBadgeW = font.width(dirText) + 6;
        int dirBadgeX = x + 16 - dirBadgeW / 2;
        int dirBadgeY = y - 8;
        graphics.fill(dirBadgeX, dirBadgeY, dirBadgeX + dirBadgeW, dirBadgeY + 9, isInput ? 0xEE042F2E : 0xEE331B05);
        graphics.renderOutline(dirBadgeX, dirBadgeY, dirBadgeW, 9, edgeCol);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.drawString(font, dirText, dirBadgeX + 3, dirBadgeY + 1, textCol, false);
        graphics.pose().popPose();

        ApiModelRecipe.Stack stack = pin.asBoundaryPin().getBoundIngredient();
        if (stack == null) {
            List<ApiModelRecipe.Stack> stacks = isInput ? pin.getOutputs() : pin.getInputs();
            stack = !stacks.isEmpty() ? stacks.get(0) : null;
        }
        if (stack != null) {
            ClientRender.Ingredients.render(graphics, stack, x + 8, y + 8);
        } else {
            graphics.drawString(font, isInput ? "»" : "«", x + 13, y + 12, textCol, false);
        }

        // Rate: what flows through the wire, else the pin's own amount.
        ApiModelGraph graph = graphOf(widget);
        ApiSolver.PortFlowStats stats = graph != null ? (isInput ? graph.getOutputPortStats(pin, 0) : graph.getInputPortStats(pin, 0)) : null;
        double rate = (stats != null && stats.isConnected() && stats.connectedRate() > 0.0001)
                ? stats.connectedRate()
                : (stack != null ? stack.getAmount() : 0.0);
        String rateStr = (isInput ? "+" : "-") + ClientGuiFormat.formatRate(rate, stack);
        int rateTextW = font.width(rateStr);
        int rateBadgeW = Math.max(26, rateTextW + 6);
        int rateBadgeX = x + 16 - rateBadgeW / 2;
        int rateBadgeY = y + 31;
        graphics.fill(rateBadgeX, rateBadgeY, rateBadgeX + rateBadgeW, rateBadgeY + 9, 0xEE0B132B);
        graphics.renderOutline(rateBadgeX, rateBadgeY, rateBadgeW, 9, edgeCol);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.drawString(font, rateStr, rateBadgeX + (rateBadgeW - rateTextW) / 2, rateBadgeY + 1,
                (stats != null && stats.isConnected() && stats.isBalanced()) ? 0xFF4ADE80 : textCol, false);
        graphics.pose().popPose();

        // An input pin feeds the module, so its slot is an output.
        if (isInput) {
            renderSmallDot(graphics, isFlipped ? x : x + 28, y, widget.getHoveredOutputPortIndex(mouseX, mouseY) >= 0);
        } else {
            renderSmallDot(graphics, isFlipped ? x + 28 : x, y, widget.getHoveredInputPortIndex(mouseX, mouseY) >= 0);
        }

        if (isHovered) {
            int closeX = (isInput != isFlipped) ? x + 2 : x + 21;
            int closeY = y + 2;
            boolean closeHover = widget.isCloseButtonHovered(mouseX, mouseY);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 250);
            graphics.fill(closeX, closeY, closeX + 9, closeY + 9, closeHover ? 0xFF7F1D1D : 0xEE0F172A);
            graphics.renderOutline(closeX, closeY, 9, 9, closeHover ? 0xFFEF4444 : 0xFF475569);
            graphics.pose().scale(0.7f, 0.7f, 1.0f);
            graphics.drawString(font, "✕", (int) ((closeX + 2) / 0.7f), (int) ((closeY + 1) / 0.7f), closeHover ? 0xFFFCA5A5 : 0xFF94A3B8, false);
            graphics.pose().popPose();
        }

        ClientGuiEditors.Name nameEditor = widget.getNameEditor();
        if (nameEditor != null && nameEditor.isEditing()) {
            String editTxt = nameEditor.getDisplayText();
            int editW = Math.max(48, font.width(editTxt) + 8);
            int editX = x + 16 - editW / 2;
            int editY = y - 24;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300);
            graphics.fill(editX, editY, editX + editW, editY + 14, 0xF00F172A);
            graphics.renderOutline(editX, editY, editW, 14, 0xFF55FFFF);
            graphics.drawString(font, editTxt, editX + 4, editY + 3, 0xFF55FFFF, false);
            graphics.pose().popPose();
        }
    }

    /** Card texts that only change when the board changes, rebuilt after markDirty(). */
    public static class TextCache {

        public record PortText(String text, int width, int textColor, int portColor) {}

        public record Row2Button(
            int relX,
            int width,
            String text,
            int textWidth,
            int color,
            boolean isAlert,
            boolean isGlowing,
            ButtonRole role,
            ApiModelProps.Badge badge
        ) {
            public enum ButtonRole {
                TIER,
                BADGE,
                GEN,
                OC,
                CONFIG,
                BANNER
            }
        }

        private boolean dirty = true;
        private String title = "";
        private int titleColor = 0xFFFFFFFF;
        private String rightInfoStr = "";
        private int rightInfoW = 0;
        private String fittedPowerStr = "";
        private final List<PortText> leftPortTexts = new ArrayList<>();
        private final List<PortText> rightPortTexts = new ArrayList<>();
        private final List<Row2Button> row2Buttons = new ArrayList<>();
        private boolean starved = false;

        public void markDirty() {
            this.dirty = true;
        }

        public List<Row2Button> getRow2Buttons() {
            return row2Buttons;
        }

        void update(ClientGuiNode widget, Font font, ApiModelGraph graph, ApiModelNode node, int cardW) {
            if (!dirty) return;

            ApiModelRoles.CalcSnapshot snapshot = (graph != null) ? graph.getNodeSnapshot(node.getId()) : ApiModelRoles.CalcSnapshot.EMPTY;
            boolean hasSnapshot = snapshot != ApiModelRoles.CalcSnapshot.EMPTY;
            boolean isOperational = hasSnapshot ? snapshot.isOperational() : node.isOperational(graph);

            title = (!isOperational ? "§c⚠ " : "")
                    + (node.isModule() ? "§d▦ " : (node.isFusion() ? "§d⚛ " : (node.isBaseNode() ? "§6★ " : (node.isGenerator() ? "§a⚡ " : ""))))
                    + node.getName();
            titleColor = !isOperational ? 0xFFFF7777 : (node.isModule() || node.isFusion() ? 0xFFFFB3FF : (node.isBaseNode() ? 0xFFFFE066 : (node.isGenerator() ? 0xFF77FFAA : 0xFFE0E0E0)));

            updatePowerAndDuration(font, node, cardW, isOperational, hasSnapshot ? snapshot : null);
            updatePorts(widget, font, graph, node, cardW, isOperational);

            if (hasSnapshot) {
                starved = snapshot.isStarved();
            } else {
                starved = false;
                if (graph != null) {
                    for (int i = 0; i < node.getInputs().size() && !starved; i++) {
                        var stats = graph.getInputPortStats(node, i);
                        starved = stats != null && stats.isInputDeficit();
                    }
                }
            }

            row2Buttons.clear();
            if (!ApiStorage.getInstance().isSlimCardMode()) {
                var handler = CompatGui.getHandlerForNode(node);
                if (handler != null) {
                    handler.populateRow2Buttons(widget, font, node, cardW, isOperational, row2Buttons);
                }
            }
            this.dirty = false;
        }

        private void updatePowerAndDuration(Font font, ApiModelNode node, int cardW, boolean isOperational, ApiModelRoles.CalcSnapshot snapshot) {
            double durationSec = snapshot != null ? snapshot.durationSeconds() : node.getEffectiveDurationSeconds();
            double effCps = snapshot != null ? snapshot.effectiveCyclesPerSecond() : node.getEffectiveCyclesPerSecond();

            boolean isBatch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            if (!isOperational) {
                rightInfoStr = String.format(Locale.ROOT, isBatch ? "§c%.2fs §7(§c1x§7)" : "§c%.2fs §7(§c0/s§7)", durationSec);
            } else if (node.isModule()) {
                rightInfoStr = "§d§l[▦ " + Component.translatable("gui.gtcalcboard.module").getString() + "]";
            } else if (isBatch) {
                rightInfoStr = String.format(Locale.ROOT, "§b%.2fs §7(§f1x§7)", durationSec);
            } else {
                rightInfoStr = String.format(Locale.ROOT, "§b%.2fs §7(§f%s/s§7)", durationSec, ApiUtil.Numbers.formatCompactNumber(effCps));
            }
            rightInfoW = font.width(rightInfoStr);

            int maxPowerW = Math.max(20, (cardW - 12) - rightInfoW - 4);
            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            String powerStr;
            ApiModelTypes.Energy energyType = node.getEnergyType();
            if (energyType == ApiModelTypes.Energy.NONE) {
                powerStr = Component.translatable("gui.gtcalcboard.energy_passive_stat").getString();
            } else if (isOperational) {
                powerStr = adapter.formatEnergyStats(node, ApiStorage.getInstance().getPowerDisplayMode());
            } else if (energyType == ApiModelTypes.Energy.KINETIC_SU) {
                powerStr = "§c0 SU";
            } else if (energyType == ApiModelTypes.Energy.ELECTRIC_FE) {
                powerStr = "§c0 FE/t";
            } else if (energyType == ApiModelTypes.Energy.HEAT_OR_SELF || (node.getSteamMode() != null && node.getSteamMode().isSteam()) || ApiCatalogMultiblocks.isSteamMultiblock(node)) {
                powerStr = "§c0 mB/t Steam";
            } else {
                ApiModelTypes.Voltage tier = node.getTargetTier();
                powerStr = "§c0.0 EU/t §7(0A " + (tier != null ? tier.getName() : "LV") + ")";
            }
            fittedPowerStr = font.plainSubstrByWidth(powerStr, maxPowerW);
        }

        private record RawPortData(String rateStr, int textColor, int portColor) {}

        private void updatePorts(ClientGuiNode widget, Font font, ApiModelGraph graph, ApiModelNode node, int cardW, boolean isOperational) {
            leftPortTexts.clear();
            rightPortTexts.clear();

            List<Integer> visInputs = node.getVisibleInputIndices();
            List<Integer> visOutputs = node.getVisibleOutputIndices();
            boolean flipped = node.isFlipped();
            for (int r = 0; r < Math.max(visInputs.size(), visOutputs.size()); r++) {
                RawPortData inData = r < visInputs.size() ? inputData(widget, graph, node, visInputs.get(r), isOperational) : null;
                RawPortData outData = r < visOutputs.size() ? outputData(widget, graph, node, visOutputs.get(r), isOperational) : null;
                RawPortData leftData = flipped ? outData : inData;
                RawPortData rightData = flipped ? inData : outData;

                int[] allocatedW = allocatePortWidths(font, leftData, rightData, cardW);
                leftPortTexts.add(createPortText(font, leftData, allocatedW[0]));
                rightPortTexts.add(createPortText(font, rightData, allocatedW[1]));
            }
        }

        /** Splits the row between the two texts: a short one keeps its width, otherwise in proportion. */
        private int[] allocatePortWidths(Font font, RawPortData leftData, RawPortData rightData, int cardW) {
            if (leftData == null || rightData == null) {
                return new int[]{leftData != null ? cardW - 36 : 0, rightData != null ? cardW - 36 : 0};
            }

            int totalAvailableW = Math.max(40, cardW - 68);
            int rawLeftW = font.width(leftData.rateStr());
            int rawRightW = font.width(rightData.rateStr());
            if (rawLeftW + rawRightW <= totalAvailableW) {
                return new int[]{rawLeftW, rawRightW};
            }
            int halfW = totalAvailableW / 2;
            if (rawLeftW <= halfW) {
                return new int[]{rawLeftW, totalAvailableW - rawLeftW};
            }
            if (rawRightW <= halfW) {
                return new int[]{totalAvailableW - rawRightW, rawRightW};
            }
            int maxLeftW = (int) Math.round(totalAvailableW * ((double) rawLeftW / (rawLeftW + rawRightW)));
            return new int[]{maxLeftW, totalAvailableW - maxLeftW};
        }

        private PortText createPortText(Font font, RawPortData data, int maxTextW) {
            if (data == null) return null;
            String text = data.rateStr();
            if (font.width(text) > maxTextW) {
                text = font.plainSubstrByWidth(text, maxTextW);
            }
            return new PortText(text, font.width(text), data.textColor(), data.portColor());
        }

        private static String amountText(double amount, ApiModelRecipe.Stack stack, boolean batch) {
            return batch ? ClientGuiFormat.formatRecipeBatchAmount(amount, stack) : ClientGuiFormat.formatRate(amount, stack);
        }

        /** Input slot text and dot colour. In per-recipe mode amounts are per craft and buffers are ignored. */
        private RawPortData inputData(ClientGuiNode widget, ApiModelGraph graph, ApiModelNode node, int idx, boolean isOperational) {
            ApiModelRecipe.Stack in = node.getInputs().get(idx);
            boolean batch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            double amount = batch ? in.getAmount() : widget.getInputRate(idx);
            ApiSolver.PortFlowStats stats = graph == null ? null : (batch ? graph.getBatchInputPortStats(node, idx) : graph.getInputPortStats(node, idx));
            boolean isConnected = stats != null && stats.isConnected();
            boolean isBalanced = stats != null && stats.isBalanced();
            boolean isDeficit = stats != null && stats.isInputDeficit();
            boolean isThrottled = !batch && stats != null && stats.isUpstreamThrottled();
            boolean isBuffered = !batch && graph != null && graph.findConnectedBufferNode(node, idx) != null;
            boolean isSteadyRecirc = stats != null && stats.isSteadyStateRecirculating();

            int portColor = !isOperational ? 0xFF77333B
                    : (!isConnected ? 0xFF5599FF
                    : (isBalanced ? 0xFF55FF88
                    : (isSteadyRecirc ? 0xFF55FFFF
                    : (isDeficit ? (isBuffered ? 0xFFFFD700 : 0xFFFFAA33)
                    : (isThrottled ? 0xFF5599FF : 0xFF55FFFF)))));

            if (!isOperational) {
                return new RawPortData("§c-" + amountText(0.0, in, batch), 0xFFFF7777, portColor);
            }
            if (!isConnected) {
                return new RawPortData("§7-" + amountText(amount, in, batch), 0xFFFFAAAA, portColor);
            }
            if (isBalanced) {
                return new RawPortData("§a" + amountText(amount, in, batch) + " §2✔", 0xFFFFFFFF, portColor);
            }
            String text = batch
                    ? ClientGuiFormat.formatBatchConnectedInput(stats.connectedRate(), amount, in, isDeficit, isSteadyRecirc)
                    : ClientGuiFormat.formatConnectedInput(stats.connectedRate(), isDeficit ? stats.requiredOrProducedRate() : amount, in, isDeficit, isBuffered, isThrottled, isSteadyRecirc);
            return new RawPortData(text, 0xFFFFFFFF, portColor);
        }

        private RawPortData outputData(ClientGuiNode widget, ApiModelGraph graph, ApiModelNode node, int idx, boolean isOperational) {
            ApiModelRecipe.Stack out = node.getOutputs().get(idx);
            boolean batch = ClientGuiFormat.getActiveTimeUnit().isRecipeBatchMode();
            double amount = batch ? out.getAmount() * out.getChance() : widget.getOutputRate(idx);
            ApiSolver.PortFlowStats stats = graph == null ? null : (batch ? graph.getBatchOutputPortStats(node, idx) : graph.getOutputPortStats(node, idx));
            boolean isConnected = stats != null && stats.isConnected();
            boolean isBalanced = stats != null && stats.isBalanced();
            boolean isDeficit = stats != null && stats.isOutputDeficit();
            boolean isInactive = !batch && amount <= 0.00001;

            int portColor = !isOperational ? 0xFF77333B : (!isConnected ? (isInactive ? 0xFF444B5A : 0xFF55FF88) : (isBalanced ? 0xFF55FF88 : (isDeficit ? 0xFFFFAA33 : 0xFF55FFFF)));

            if (!isOperational) {
                return new RawPortData("§c" + amountText(0.0, out, batch) + " §4⏸", 0xFFFF7777, portColor);
            }
            if (!isConnected) {
                return isInactive
                        ? new RawPortData("§8+0/s §7(0%)", 0xFF778092, portColor)
                        : new RawPortData("§a+" + amountText(amount, out, batch), 0xFFAAFFAA, portColor);
            }
            if (isBalanced) {
                return new RawPortData("§a" + amountText(amount, out, batch) + " §2✔", 0xFFFFFFFF, portColor);
            }
            String text = batch
                    ? ClientGuiFormat.formatBatchConnectedOutput(amount, stats.connectedRate(), out, isDeficit)
                    : ClientGuiFormat.formatConnectedOutput(amount, stats.connectedRate(), out, isDeficit);
            return new RawPortData(text, 0xFFFFFFFF, portColor);
        }
    }
}
