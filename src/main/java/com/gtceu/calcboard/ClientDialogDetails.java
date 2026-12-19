package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

public final class ClientDialogDetails {

    private static final List<Supplier<ClientDialogDetailsSections.Section>> SECTION_FACTORIES = new ArrayList<>();

    static {
        registerSection(ClientDialogDetailsSections.Header::new);
        registerSection(ClientDialogDetailsSections.MachineCount::new);
        registerSection(ClientDialogDetailsSections.SingleblockTier::new);
        registerSection(ClientDialogDetailsSections.EnergyHatch::new);
        registerSection(ClientDialogDetailsSections.OverclockMode::new);
        registerSection(ClientDialogDetailsSections.SteamMode::new);
        registerSection(ClientDialogDetailsSections.BoilerThrottle::new);
        registerSection(com.gtceu.calcboard.ClientDialogDetailsSections.BacteriaStats::new);
        registerSection(com.gtceu.calcboard.ClientDialogDetailsSections.HellForgeHeat::new);
        registerSection(ClientDialogDetailsSections.SubPageModule::new);
        registerSection(ClientDialogDetailsSections.HardwareConfig::new);
        registerSection(ClientDialogDetailsSections.StatsSummary::new);
    }

    private ClientDialogDetails() {}

    public static synchronized void registerSection(Supplier<ClientDialogDetailsSections.Section> factory) {
        SECTION_FACTORIES.add(factory);
    }

    public static List<ClientDialogDetailsSections.Section> createSections() {
        List<ClientDialogDetailsSections.Section> sections = new ArrayList<>(SECTION_FACTORIES.size());
        for (Supplier<ClientDialogDetailsSections.Section> factory : SECTION_FACTORIES) {
            sections.add(factory.get());
        }
        return sections;
    }

    public static class BoundaryPin implements SubInspector {

        private final ClientGui.ScreenContext screen;
        private ClientGuiNode targetWidget;
        private Component pendingTooltip;

        public BoundaryPin(ClientGui.ScreenContext screen) {
            this.screen = screen;
        }

        @Override
        public void bind(ClientGuiNode targetWidget) {
            this.targetWidget = targetWidget;
        }

        public ClientGuiNode getTargetWidget() {
            return targetWidget;
        }

        @Override
        public int getContentHeight() {
            return 240;
        }

        @Override
        public Component getPendingTooltip() {
            return pendingTooltip;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY) {
            this.pendingTooltip = null;
            if (targetWidget == null || targetWidget.getNode() == null) {
                return;
            }
            ApiModelNode pin = targetWidget.getNode();
            renderBoundaryPinHeader(graphics, font, px, py, pin, mouseX, mouseY);

            int curY = py + 28;
            int x = px + 8;
            int contentW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;

            renderBoundaryPinDirectionSection(graphics, font, x, curY, contentW, pin);
            curY += 36;

            renderBoundaryPinFlipButton(graphics, font, x, curY, contentW, mouseX, mouseY);
            curY += 40;

            renderBoundaryPinIngredientSection(graphics, font, x, curY, contentW, pin);
            curY += 40;

            renderBoundaryPinFlowSection(graphics, font, x, curY, contentW, pin);
            curY += 56;

            renderBoundaryPinRenameButton(graphics, font, x, curY, contentW, mouseX, mouseY);
        }

        private void renderBoundaryPinHeader(GuiGraphics graphics, Font font, int px, int py, ApiModelNode pin, int mouseX, int mouseY) {
            graphics.fill(px, py, px + ClientGuiWidgets.DetailsPanel.PANEL_WIDTH, py + 22, 0xFF1E293B);
            graphics.renderOutline(px, py, ClientGuiWidgets.DetailsPanel.PANEL_WIDTH, 22, 0xFF475569);

            int titleX = px + 6;
            ApiModelRecipe.Stack bound = pin.asBoundaryPin().getBoundIngredient();
            if (bound != null) {
                ClientRender.Ingredients.render(graphics, bound, px + 4, py + 3);
                titleX = px + 24;
            }
            String title = pin.asBoundaryPin().getPinLabel().isEmpty() ? pin.getName() : pin.asBoundaryPin().getPinLabel();
            graphics.drawString(font, font.plainSubstrByWidth(title, ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 44), titleX, py + 7, 0xFFE2E8F0, false);

            int closeX = px + ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;
            int closeY = py + 5;
            boolean closeHov = mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12;
            graphics.drawString(font, "✕", closeX + 1, closeY + 1, closeHov ? 0xFFEF4444 : 0xFF94A3B8, false);
        }

        private void renderBoundaryPinDirectionSection(GuiGraphics graphics, Font font, int x, int y, int w, ApiModelNode pin) {
            boolean isInput = pin.asBoundaryPin().getDirection() == ApiModelPorts.BoundaryPin.PinDirection.INPUT;
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.boundary_pin.label").getString(), x, y, 0xFF94A3B8, false);
            int boxY = y + 12;
            graphics.fill(x, boxY, x + w, boxY + 20, isInput ? 0xFF042F2E : 0xFF331B05);
            graphics.renderOutline(x, boxY, w, 20, isInput ? 0xFF0D9488 : 0xFFD97706);

            String badge = isInput ? "» IN" : "« OUT";
            String dirText = Component.translatable(isInput ? "gui.gtcalcboard.boundary_pin.input" : "gui.gtcalcboard.boundary_pin.output").getString();
            graphics.drawString(font, badge + " - " + dirText, x + 6, boxY + 6, isInput ? 0xFF5EEAD4 : 0xFFFCD34D, false);
        }

        private void renderBoundaryPinFlipButton(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 32;
            graphics.fill(x, y, x + w, y + 32, hov ? 0xFF1E293B : 0xFF0F172A);
            graphics.renderOutline(x, y, w, 32, hov ? 0xFF38BDF8 : 0xFF334155);

            String title = "⇄ " + Component.translatable("gui.gtcalcboard.menu.flip_node").getString();
            graphics.drawString(font, font.plainSubstrByWidth(title, w - 20), x + 6, y + 6, 0xFF38BDF8, false);
            String sub = Component.translatable("gui.gtcalcboard.boundary_pin.toggle_side").getString();
            graphics.drawString(font, font.plainSubstrByWidth(sub, w - 20), x + 6, y + 18, 0xFF94A3B8, false);
            graphics.drawString(font, "»", x + w - 12, y + 11, hov ? 0xFF38BDF8 : 0xFF64748B, false);
        }

        private void renderBoundaryPinIngredientSection(GuiGraphics graphics, Font font, int x, int y, int w, ApiModelNode pin) {
            ApiModelRecipe.Stack bound = pin.asBoundaryPin().getBoundIngredient();
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.boundary_pin.bound_ingredient").getString(), x, y, 0xFF94A3B8, false);
            int boxY = y + 12;
            graphics.fill(x, boxY, x + w, boxY + 24, 0xFF0F172A);
            graphics.renderOutline(x, boxY, w, 24, 0xFF334155);

            if (bound != null) {
                ClientRender.Ingredients.render(graphics, bound, x + 4, boxY + 4);
                graphics.drawString(font, font.plainSubstrByWidth(bound.getDisplayName(), w - 26), x + 24, boxY + 8, 0xFFE2E8F0, false);
            } else {
                String unbound = Component.translatable("gui.gtcalcboard.junction.no_bound_ingredient").getString();
                graphics.drawString(font, unbound, x + 6, boxY + 8, 0xFF64748B, false);
            }
        }

        private void renderBoundaryPinFlowSection(GuiGraphics graphics, Font font, int x, int y, int w, ApiModelNode pin) {
            graphics.fill(x, y, x + w, y + 48, 0xFF0B1120);
            graphics.renderOutline(x, y, w, 48, 0xFF1E293B);

            boolean isInput = pin.asBoundaryPin().getDirection() == ApiModelPorts.BoundaryPin.PinDirection.INPUT;
            ApiModelRecipe.Stack bound = pin.asBoundaryPin().getBoundIngredient();
            var graph = screen != null ? screen.getGraph() : null;
            var stats = graph != null
                    ? (isInput ? graph.getOutputPortStats(pin, 0) : graph.getInputPortStats(pin, 0))
                    : null;

            double ratedAmount = bound != null ? bound.getAmount() : 0.0;
            double connectedAmount = (stats != null && stats.isConnected()) ? stats.connectedRate() : 0.0;

            String ratedLabel = isInput ? Component.translatable("gui.gtcalcboard.tooltip.supply").getString() : Component.translatable("gui.gtcalcboard.tooltip.demand").getString();
            String ratedVal = (isInput ? "+" : "-") + ClientGuiFormat.formatRate(ratedAmount, bound);
            graphics.drawString(font, ratedLabel, x + 6, y + 6, 0xFF64748B, false);
            graphics.drawString(font, ratedVal, x + w - font.width(ratedVal) - 6, y + 6, isInput ? 0xFF10B981 : 0xFFF59E0B, false);

            String flowLabel = isInput ? Component.translatable("gui.gtcalcboard.inspector.outflow_rate").getString() : Component.translatable("gui.gtcalcboard.inspector.inflow_rate").getString();
            String flowVal = ClientGuiFormat.formatRate(connectedAmount, bound);
            int flowCol = (stats != null && stats.isConnected() && stats.isBalanced()) ? 0xFF10B981 : 0xFF38BDF8;
            graphics.drawString(font, flowLabel, x + 6, y + 20, 0xFF64748B, false);
            graphics.drawString(font, flowVal, x + w - font.width(flowVal) - 6, y + 20, flowCol, false);

            String statLabel = Component.translatable("gui.gtcalcboard.boundary_pin.status").getString();
            String statVal = (stats != null && stats.isConnected())
                    ? (stats.isBalanced() ? Component.translatable("gui.gtcalcboard.boundary_pin.status_balanced").getString() : String.format(Locale.ROOT, "Flow: %.1f%%", stats.getPercent()))
                    : Component.translatable("gui.gtcalcboard.boundary_pin.status_unconnected").getString();
            int statCol = (stats != null && stats.isConnected()) ? (stats.isBalanced() ? 0xFF10B981 : 0xFFF59E0B) : 0xFF64748B;
            graphics.drawString(font, statLabel, x + 6, y + 34, 0xFF64748B, false);
            graphics.drawString(font, statVal, x + w - font.width(statVal) - 6, y + 34, statCol, false);
        }

        private void renderBoundaryPinRenameButton(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 32;
            graphics.fill(x, y, x + w, y + 32, hov ? 0xFF1E293B : 0xFF0F172A);
            graphics.renderOutline(x, y, w, 32, hov ? 0xFF38BDF8 : 0xFF334155);

            String title = "✎ " + Component.translatable("gui.gtcalcboard.menu.rename_pin").getString();
            graphics.drawString(font, font.plainSubstrByWidth(title, w - 20), x + 6, y + 6, 0xFF38BDF8, false);
            String sub = Component.translatable("gui.gtcalcboard.boundary_pin.rename_hint").getString();
            graphics.drawString(font, font.plainSubstrByWidth(sub, w - 20), x + 6, y + 18, 0xFF94A3B8, false);
            graphics.drawString(font, "»", x + w - 12, y + 11, hov ? 0xFF38BDF8 : 0xFF64748B, false);
        }

        @Override
        public boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button) {
            if (button != 0 || targetWidget == null || targetWidget.getNode() == null) {
                return false;
            }
            ApiModelNode pin = targetWidget.getNode();
            int contentW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;
            int x = px + 8;

            int flipY = py + 28 + 36;
            if (mouseX >= x && mouseX <= x + contentW && mouseY >= flipY && mouseY <= flipY + 32) {
                boolean oldFlipped = pin.isFlipped();
                boolean newFlipped = !oldFlipped;
                pin.setFlipped(newFlipped);
                if (screen != null) {
                    screen.recordCommand(new ApiHistoryCommands.FlipNodes(pin, oldFlipped, newFlipped));
                    if (screen.getGraph() != null) {
                        screen.getGraph().cleanupInvalidConnections();
                    }
                    screen.markSummaryDirty();
                }
                targetWidget.invalidateCache();
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }

            int renameY = flipY + 40 + 40 + 56;
            if (mouseX >= x && mouseX <= x + contentW && mouseY >= renameY && mouseY <= renameY + 32) {
                if (targetWidget.getNameEditor() != null) {
                    targetWidget.getNameEditor().startEditing();
                }
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }

            return true;
        }
    }

    public static class Composite implements SubInspector {

        protected final ClientGui.ScreenContext screen;
        protected final List<ClientDialogDetailsSections.Section> sections;
        protected ClientGuiNode targetWidget;
        protected Component pendingTooltip;

        public Composite(ClientGui.ScreenContext screen) {
            this.screen = screen;
            this.sections = ClientDialogDetails.createSections();
        }

        public Composite(ClientGui.ScreenContext screen, List<ClientDialogDetailsSections.Section> sections) {
            this.screen = screen;
            this.sections = new ArrayList<>(sections);
        }

        @Override
        public void bind(ClientGuiNode targetWidget) {
            this.targetWidget = targetWidget;
            ApiModelNode node = targetWidget != null ? targetWidget.getNode() : null;
            for (ClientDialogDetailsSections.Section section : sections) {
                section.bind(targetWidget, node, screen);
            }
        }

        public ClientGuiNode getTargetWidget() {
            return targetWidget;
        }

        public List<ClientDialogDetailsSections.Section> getApplicableSections(ApiModelNode node) {
            if (node == null) return List.of();
            List<ClientDialogDetailsSections.Section> applicable = new ArrayList<>();
            for (ClientDialogDetailsSections.Section s : sections) {
                if (s.isApplicable(node)) {
                    applicable.add(s);
                }
            }
            return applicable;
        }

        @Override
        public int getContentHeight() {
            if (targetWidget == null || targetWidget.getNode() == null) {
                return 0;
            }
            return calculateContentHeight(targetWidget.getNode());
        }

        public int calculateContentHeight(ApiModelNode node) {
            if (node == null) return 0;
            int total = 0;
            for (ClientDialogDetailsSections.Section s : sections) {
                if (s.isApplicable(node)) {
                    total += s.getHeight(node);
                }
            }
            return total;
        }

        @Override
        public Component getPendingTooltip() {
            return pendingTooltip;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY) {
            this.pendingTooltip = null;
            if (targetWidget == null || targetWidget.getNode() == null) {
                return;
            }
            ApiModelNode node = targetWidget.getNode();
            int curY = py;

            for (ClientDialogDetailsSections.Section section : sections) {
                if (!section.isApplicable(node)) continue;

                int sectionH = section.getHeight(node);
                int x = section.isFullWidth() ? px : px + 8;
                int w = section.isFullWidth() ? ClientGuiWidgets.DetailsPanel.PANEL_WIDTH : ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;

                section.render(graphics, font, x, curY, w, mouseX, mouseY);
                Component tip = section.getPendingTooltip();
                if (tip != null) {
                    this.pendingTooltip = tip;
                }
                curY += sectionH;
            }
        }

        @Override
        public boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button) {
            if (button != 0 || targetWidget == null || targetWidget.getNode() == null) {
                return false;
            }
            ApiModelNode node = targetWidget.getNode();
            int curY = py;

            for (ClientDialogDetailsSections.Section section : sections) {
                if (!section.isApplicable(node)) continue;

                int sectionH = section.getHeight(node);
                int x = section.isFullWidth() ? px : px + 8;
                int w = section.isFullWidth() ? ClientGuiWidgets.DetailsPanel.PANEL_WIDTH : ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;

                if (section.mouseClicked(x, curY, w, mouseX, mouseY, button)) {
                    syncCompoundNodeIfNeeded(node);
                    return true;
                }
                curY += sectionH;
            }
            return true;
        }

        private void syncCompoundNodeIfNeeded(ApiModelNode node) {
            if (node == null || !node.isCompoundNode() || screen == null || screen.getGraph() == null) return;
            screen.getGraph().syncCompoundParameters(node);
            screen.rebuildBoardWidgets();
            screen.markSummaryDirty();
        }
    }

    public interface SubInspector {

        void bind(ClientGuiNode targetWidget);

        void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY);

        boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button);

        int getContentHeight();

        Component getPendingTooltip();
    }

    public static class Junction implements SubInspector {

        private final ClientGui.ScreenContext screen;
        private ClientGuiNode targetWidget;
        private Component pendingTooltip;

        public Junction(ClientGui.ScreenContext screen) {
            this.screen = screen;
        }

        @Override
        public void bind(ClientGuiNode targetWidget) {
            this.targetWidget = targetWidget;
        }

        public ClientGuiNode getTargetWidget() {
            return targetWidget;
        }

        @Override
        public int getContentHeight() {
            return 240;
        }

        @Override
        public Component getPendingTooltip() {
            return pendingTooltip;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY) {
            this.pendingTooltip = null;
            if (targetWidget == null || targetWidget.getNode() == null) {
                return;
            }
            ApiModelNode node = targetWidget.getNode();
            renderJunctionHeader(graphics, font, px, py, node, mouseX, mouseY);

            int curY = py + 28;
            int x = px + 8;
            int contentW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;

            renderJunctionSupplySection(graphics, font, x, curY, contentW, node);
            curY += 36;

            renderJunctionBufferSection(graphics, font, x, curY, contentW, node);
            curY += 36;

            renderJunctionBatchSection(graphics, font, x, curY, contentW, node);
            curY += 40;

            renderJunctionConfigButton(graphics, font, x, curY, contentW, mouseX, mouseY);
            curY += 44;

            renderJunctionFlowStats(graphics, font, x, curY, contentW, node);
        }

        private void renderJunctionHeader(GuiGraphics graphics, Font font, int px, int py, ApiModelNode node, int mouseX, int mouseY) {
            graphics.fill(px, py, px + ClientGuiWidgets.DetailsPanel.PANEL_WIDTH, py + 22, 0xFF1E293B);
            graphics.renderOutline(px, py, ClientGuiWidgets.DetailsPanel.PANEL_WIDTH, 22, 0xFF475569);

            int titleX = px + 6;
            var boundStack = node.getRerouteIngredient();
            if (boundStack != null) {
                ClientRender.Ingredients.render(graphics, boundStack, px + 4, py + 3);
                titleX = px + 24;
            }
            String title = boundStack != null ? boundStack.getDisplayName() : Component.translatable("gui.gtcalcboard.inspector.junction_title").getString();
            graphics.drawString(font, font.plainSubstrByWidth(title, ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 44), titleX, py + 7, 0xFFE2E8F0, false);

            int closeX = px + ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;
            int closeY = py + 5;
            boolean closeHov = mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12;
            graphics.drawString(font, "✕", closeX + 1, closeY + 1, closeHov ? 0xFFEF4444 : 0xFF94A3B8, false);
        }

        private void renderJunctionSupplySection(GuiGraphics graphics, Font font, int x, int y, int w, ApiModelNode node) {
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.inspector.supply_mode").getString(), x, y, 0xFF94A3B8, false);
            int boxY = y + 12;
            graphics.fill(x, boxY, x + w, boxY + 20, 0xFF0F172A);
            graphics.renderOutline(x, boxY, w, 20, 0xFF334155);

            var mode = node.getSupplyMode();
            String label = Component.translatable(mode.getTranslationKey()).getString();
            var boundStack = node.getRerouteIngredient();
            int col = switch (mode) {
                case INFINITE -> 0xFF38BDF8;
                case FIXED_RATE -> {
                    label += " (+" + ClientGuiFormat.formatRate(node.getExternalSupplyRate(), boundStack) + ")";
                    yield 0xFFFBBF24;
                }
                case FIXED_DRAIN -> {
                    label += " (-" + ClientGuiFormat.formatRate(node.getExternalDrainRate(), boundStack) + ")";
                    yield 0xFFF97316;
                }
                case VOID_SINK -> 0xFFF87171;
                default -> 0xFFCBD5E1;
            };
            graphics.drawString(font, font.plainSubstrByWidth(label, w - 8), x + 5, boxY + 6, col, false);
        }

        private void renderJunctionBufferSection(GuiGraphics graphics, Font font, int x, int y, int w, ApiModelNode node) {
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.inspector.buffer_mode").getString(), x, y, 0xFF94A3B8, false);
            int boxY = y + 12;
            graphics.fill(x, boxY, x + w, boxY + 20, 0xFF0F172A);
            graphics.renderOutline(x, boxY, w, 20, 0xFF334155);

            boolean isBuffer = node.isJunctionBuffer();
            var boundStack = node.getRerouteIngredient();
            String label = isBuffer
                    ? Component.translatable("gui.gtcalcboard.junction.mode_buffer").getString() + " (" + ClientGuiFormat.formatBatchAmount(node.getJunctionBufferSize(), boundStack != null && boundStack.isFluid()) + ")"
                    : Component.translatable("gui.gtcalcboard.junction.mode_passthrough").getString();
            int col = isBuffer ? 0xFF38BDF8 : 0xFF94A3B8;
            graphics.drawString(font, font.plainSubstrByWidth(label, w - 8), x + 5, boxY + 6, col, false);
        }

        private void renderJunctionBatchSection(GuiGraphics graphics, Font font, int x, int y, int w, ApiModelNode node) {
            graphics.drawString(font, Component.translatable("gui.gtcalcboard.inspector.target_batch").getString(), x, y, 0xFF94A3B8, false);
            int boxY = y + 12;
            graphics.fill(x, boxY, x + w, boxY + 24, 0xFF0F172A);
            graphics.renderOutline(x, boxY, w, 24, 0xFF334155);

            double targetAmount = node.getTargetBatchAmount();
            var boundStack = node.getRerouteIngredient();
            boolean isFluid = boundStack != null && boundStack.isFluid();

            if (targetAmount <= 0.0) {
                String noGoal = Component.translatable("gui.gtcalcboard.inspector.no_target_batch").getString();
                graphics.drawString(font, noGoal, x + 6, boxY + 8, 0xFF64748B, false);
                return;
            }

            String amountStr = ClientGuiFormat.formatBatchAmount(targetAmount, isFluid);
            graphics.drawString(font, amountStr, x + 6, boxY + 8, 0xFFFCD34D, false);

            var graph = screen != null ? screen.getGraph() : null;
            if (graph != null) {
                boolean isInput = ClientRenderCard.isInputSourceJunction(graph, node);
                String timeBadge = isInput ? computeJunctionDepletionBadge(graph, node, targetAmount) : computeJunctionEtaBadge(graph, node, targetAmount);
                int timeCol = isInput ? 0xFF7DD3FC : 0xFF86EFAC;
                int badgeW = font.width(timeBadge);
                graphics.drawString(font, timeBadge, x + w - badgeW - 6, boxY + 8, timeCol, false);
            }
        }

        private String computeJunctionDepletionBadge(ApiModelGraph graph, ApiModelNode node, double targetAmount) {
            double drainRate = ApiSolverEta.calculateNetOutflowRate(graph, node);
            double dtSec = ApiSolverEta.calculateDepletionTime(graph, node, targetAmount, drainRate);
            return "DT: " + ClientGuiFormat.formatETA(dtSec);
        }

        private String computeJunctionEtaBadge(ApiModelGraph graph, ApiModelNode node, double targetAmount) {
            double netRate = ApiSolverEta.calculateNetInflowRate(graph, node, 0);
            double etaSec = ApiSolverEta.calculateETA(graph, node, targetAmount, netRate);
            return "ET: " + ClientGuiFormat.formatETA(etaSec);
        }

        private void renderJunctionConfigButton(GuiGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
            boolean hov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 36;
            graphics.fill(x, y, x + w, y + 36, hov ? 0xFF1E293B : 0xFF0F172A);
            graphics.renderOutline(x, y, w, 36, hov ? 0xFF38BDF8 : 0xFF334155);

            String btnTitle = "⚙ " + Component.translatable("gui.gtcalcboard.inspector.configure_junction_btn").getString();
            graphics.drawString(font, font.plainSubstrByWidth(btnTitle, w - 20), x + 6, y + 6, 0xFF38BDF8, false);

            String sub = Component.translatable("gui.gtcalcboard.inspector.configure_junction_sub").getString();
            graphics.drawString(font, font.plainSubstrByWidth(sub, w - 20), x + 6, y + 20, 0xFF94A3B8, false);
            graphics.drawString(font, "»", x + w - 12, y + 13, hov ? 0xFF38BDF8 : 0xFF64748B, false);
        }

        private void renderJunctionFlowStats(GuiGraphics graphics, Font font, int x, int y, int w, ApiModelNode node) {
            graphics.fill(x, y, x + w, y + 48, 0xFF0B1120);
            graphics.renderOutline(x, y, w, 48, 0xFF1E293B);

            var graph = screen != null ? screen.getGraph() : null;
            var boundStack = node.getRerouteIngredient();
            double inRate = graph != null ? ApiSolverEta.calculateNetInflowRate(graph, node, 0) : 0.0;
            double outRate = graph != null ? ApiSolverEta.calculateNetOutflowRate(graph, node) : 0.0;
            double netRate = inRate - outRate;

            String inLabel = Component.translatable("gui.gtcalcboard.inspector.inflow_rate").getString();
            String inVal = "+" + ClientGuiFormat.formatRate(inRate, boundStack);
            graphics.drawString(font, inLabel, x + 6, y + 6, 0xFF64748B, false);
            graphics.drawString(font, inVal, x + w - font.width(inVal) - 6, y + 6, 0xFF10B981, false);

            String outLabel = Component.translatable("gui.gtcalcboard.inspector.outflow_rate").getString();
            String outVal = "-" + ClientGuiFormat.formatRate(outRate, boundStack);
            graphics.drawString(font, outLabel, x + 6, y + 20, 0xFF64748B, false);
            graphics.drawString(font, outVal, x + w - font.width(outVal) - 6, y + 20, 0xFFF59E0B, false);

            String netLabel = Component.translatable("gui.gtcalcboard.inspector.net_rate").getString();
            String netVal = (netRate >= 0 ? "+" : "") + ClientGuiFormat.formatRate(netRate, boundStack);
            int netCol = Math.abs(netRate) < 1e-4 ? 0xFF94A3B8 : (netRate > 0 ? 0xFF38BDF8 : 0xFFEF4444);
            graphics.drawString(font, netLabel, x + 6, y + 34, 0xFF64748B, false);
            graphics.drawString(font, netVal, x + w - font.width(netVal) - 6, y + 34, netCol, false);
        }

        @Override
        public boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button) {
            if (button != 0 || targetWidget == null || targetWidget.getNode() == null) {
                return false;
            }
            ApiModelNode node = targetWidget.getNode();
            int contentW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;
            int x = px + 8;

            int batchY = py + 28 + 36 + 36;
            if (mouseX >= x && mouseX <= x + contentW && mouseY >= batchY + 12 && mouseY <= batchY + 36) {
                if (targetWidget.getTargetBatchEditor() != null) {
                    targetWidget.getTargetBatchEditor().startEditing();
                }
                return true;
            }

            int btnY = batchY + 40;
            if (mouseX >= x && mouseX <= x + contentW && mouseY >= btnY && mouseY <= btnY + 36) {
                if (screen != null) {
                    screen.openJunctionSupplyDialog(node);
                }
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }

            return true;
        }
    }

    public static class Machine extends Composite {

        public Machine(ClientGui.ScreenContext screen) {
            super(screen);
        }

        public boolean supportsVoltageTier(ApiModelNode node) {
            return ClientDialogDetailsSections.SingleblockTier.supportsVoltageTier(node);
        }

        public boolean supportsOverclockMode(ApiModelNode node) {
            return ClientDialogDetailsSections.OverclockMode.supportsOverclockMode(node);
        }

        public int getTierControlsHeight(ApiModelNode node) {
            return ClientDialogDetailsSections.SingleblockTier.getTierControlsHeight(node);
        }

        public List<ApiModelTypes.Voltage> getInspectorTiers(ApiModelNode node) {
            return ClientDialogDetailsSections.SingleblockTier.getInspectorTiers(node);
        }
    }

    public static class PageSettings implements SubInspector {

        private final ClientGui.ScreenContext screen;
        private final Runnable closeAction;
        private Component pendingTooltip;

        public PageSettings(ClientGui.ScreenContext screen, Runnable closeAction) {
            this.screen = screen;
            this.closeAction = closeAction;
        }

        @Override
        public void bind(ClientGuiNode targetWidget) {
        }

        @Override
        public int getContentHeight() {
            return 210;
        }

        @Override
        public Component getPendingTooltip() {
            return pendingTooltip;
        }

        private ApiStoragePages.Page getActivePage() {
            return screen != null ? screen.getActiveBoardPage() : ApiStorage.getInstance().getActivePage();
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY) {
            this.pendingTooltip = null;
            ApiStoragePages.Page page = getActivePage();
            if (page == null) return;

            String title = "📄 " + Component.translatable("gui.gtcalcboard.page_settings.title").getString();
            graphics.drawString(font, font.plainSubstrByWidth(title, ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 48), px + 6, py + 7, 0xFFE2E8F0, false);

            int popoutX = px + ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 30;
            int closeX = px + ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;
            int closeY = py + 5;
            boolean popoutHov = mouseX >= popoutX && mouseX <= popoutX + 12 && mouseY >= closeY && mouseY <= closeY + 12;
            boolean closeHov = mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12;
            graphics.drawString(font, "↗", popoutX + 1, closeY + 1, popoutHov ? 0xFF38BDF8 : 0xFF94A3B8, false);
            graphics.drawString(font, "✕", closeX + 1, closeY + 1, closeHov ? 0xFFEF4444 : 0xFF94A3B8, false);

            int curY = py + 28;
            int x = px + 8;
            int contentW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;

            renderPageInfoSection(graphics, font, x, curY, contentW, page);
            curY += 34;

            graphics.drawString(font, Component.translatable("gui.gtcalcboard.page_settings.target_voltage").getString(), x, curY, 0xFF94A3B8, false);
            curY += 12;

            renderVoltageTierGrid(graphics, font, x, curY, contentW, page, mouseX, mouseY);
            curY += 80;

            renderAutoHatchCheckbox(graphics, font, x, curY, contentW, page, mouseX, mouseY);
            curY += 22;

            renderBatchApplyButton(graphics, font, x, curY, contentW, page, mouseX, mouseY);
        }

        private void renderPageInfoSection(GuiGraphics graphics, Font font, int x, int y, int w, ApiStoragePages.Page page) {
            graphics.fill(x, y, x + w, y + 30, 0xFF0F172A);
            graphics.renderOutline(x, y, w, 30, 0xFF334155);
            graphics.drawString(font, font.plainSubstrByWidth(page.getName(), w - 12), x + 6, y + 4, 0xFFE2E8F0, false);
            String folder = page.getFolderPath().isEmpty() ? "/" : page.getFolderPath();
            graphics.drawString(font, "📁 " + font.plainSubstrByWidth(folder, w - 20), x + 6, y + 16, 0xFF94A3B8, false);
        }

        private void renderVoltageTierGrid(GuiGraphics graphics, Font font, int x, int y, int w, ApiStoragePages.Page page, int mouseX, int mouseY) {
            int cols = 4;
            int gap = 4;
            int rowGap = 4;
            int chipW = (w - gap * (cols - 1)) / cols;
            int chipH = 16;
            ApiModelTypes.Voltage currentTier = page.getDefaultVoltageTier();

            for (int i = 0; i < 16; i++) {
                int col = i % cols;
                int row = i / cols;
                int cx = x + col * (chipW + gap);
                int cy = y + row * (chipH + rowGap);
                boolean isCur = (i == 0) ? (currentTier == null) : (currentTier == ApiModelTypes.Voltage.getByIndex(i - 1));
                boolean hov = mouseX >= cx && mouseX <= cx + chipW && mouseY >= cy && mouseY <= cy + chipH;

                int bg = isCur ? 0xFF0284C7 : (hov ? 0xFF334155 : 0xFF1E293B);
                int border = isCur ? 0xFF38BDF8 : (hov ? 0xFF64748B : 0xFF334155);
                int textColor = isCur ? 0xFFFFFFFF : 0xFF94A3B8;

                graphics.fill(cx, cy, cx + chipW, cy + chipH, bg);
                graphics.renderOutline(cx, cy, chipW, chipH, border);

                String chipLabel = (i == 0) ? "Auto" : ApiModelTypes.Voltage.getByIndex(i - 1).name();
                graphics.drawCenteredString(font, chipLabel, cx + chipW / 2, cy + 4, textColor);

                if (hov) {
                    this.pendingTooltip = (i == 0)
                            ? Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto")
                            : Component.literal(ApiModelTypes.Voltage.getByIndex(i - 1).getFormatCode() + ApiModelTypes.Voltage.getByIndex(i - 1).getName() + " §7(" + String.format(Locale.ROOT, "%,d", ApiModelTypes.Voltage.getByIndex(i - 1).getVoltage()) + " EU/t)");
                }
            }
        }

        private void renderAutoHatchCheckbox(GuiGraphics graphics, Font font, int x, int y, int w, ApiStoragePages.Page page, int mouseX, int mouseY) {
            boolean autoHatch = page.isAutoEquipEnergyHatches();
            boolean checkHov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 16;
            graphics.fill(x, y + 1, x + 14, y + 15, autoHatch ? 0xFF0284C7 : (checkHov ? 0xFF334155 : 0xFF1E293B));
            graphics.renderOutline(x, y + 1, 14, 14, autoHatch ? 0xFF38BDF8 : 0xFF475569);
            if (autoHatch) {
                graphics.drawString(font, "✔", x + 3, y + 4, 0xFFFFFFFF, false);
            }
            String toggleText = font.plainSubstrByWidth(Component.translatable("gui.gtcalcboard.page_settings.autohatch_toggle").getString(), w - 20);
            graphics.drawString(font, toggleText, x + 18, y + 4, checkHov ? 0xFFFFFFFF : 0xFFCBD5E1, false);
            if (checkHov) {
                this.pendingTooltip = Component.translatable("gui.gtcalcboard.page_settings.autohatch_tooltip");
            }
        }

        private void renderBatchApplyButton(GuiGraphics graphics, Font font, int x, int y, int w, ApiStoragePages.Page page, int mouseX, int mouseY) {
            var graph = screen != null ? screen.getGraph() : null;
            int applicableCount = ClientGuiActions.countBatchApplicableNodes(graph, page.getDefaultVoltageTier());
            boolean canApply = page.getDefaultVoltageTier() != null && applicableCount > 0;
            boolean btnHov = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + 22;

            int btnBg = canApply ? (btnHov ? 0xFF0369A1 : 0xFF0C4A6E) : 0xFF1E293B;
            int btnBorder = canApply ? (btnHov ? 0xFF38BDF8 : 0xFF0284C7) : 0xFF334155;
            int btnTextCol = canApply ? 0xFFFFFFFF : 0xFF64748B;
            graphics.fill(x, y, x + w, y + 22, btnBg);
            graphics.renderOutline(x, y, w, 22, btnBorder);
            String btnLabel = "⚡ " + Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing", applicableCount).getString();
            graphics.drawCenteredString(font, font.plainSubstrByWidth(btnLabel, w - 8), x + w / 2, y + 7, btnTextCol);
            if (btnHov) {
                this.pendingTooltip = Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing_tooltip");
            }
        }

        @Override
        public boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button) {
            if (button != 0) return false;
            ApiStoragePages.Page page = getActivePage();
            if (page == null) return false;

            int popoutX = px + ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 30;
            int closeX = px + ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;
            int closeY = py + 5;
            if (mouseX >= popoutX && mouseX <= popoutX + 12 && mouseY >= closeY && mouseY <= closeY + 12) {
                if (closeAction != null) closeAction.run();
                if (screen != null) screen.openPageSettingsDialog(page);
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }
            if (mouseX >= closeX && mouseX <= closeX + 12 && mouseY >= closeY && mouseY <= closeY + 12) {
                if (closeAction != null) closeAction.run();
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }

            int curY = py + 28 + 34 + 12;
            int x = px + 8;
            int contentW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;
            int cols = 4;
            int gap = 4;
            int rowGap = 4;
            int chipW = (contentW - gap * (cols - 1)) / cols;
            int chipH = 16;

            for (int i = 0; i < 16; i++) {
                int col = i % cols;
                int row = i / cols;
                int cx = x + col * (chipW + gap);
                int cy = curY + row * (chipH + rowGap);
                if (mouseX >= cx && mouseX <= cx + chipW && mouseY >= cy && mouseY <= cy + chipH) {
                    if (i == 0) {
                        page.setDefaultVoltageTier(null);
                    } else {
                        page.setDefaultVoltageTier(ApiModelTypes.Voltage.getByIndex(i - 1));
                    }
                    ApiStorage.getInstance().saveForCurrentContext();
                    if (screen != null) {
                        screen.rebuildBoardWidgets();
                    }
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                    return true;
                }
            }
            curY += 80;

            if (mouseX >= x && mouseX <= x + contentW && mouseY >= curY && mouseY <= curY + 16) {
                page.setAutoEquipEnergyHatches(!page.isAutoEquipEnergyHatches());
                ApiStorage.getInstance().saveForCurrentContext();
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }
            curY += 22;

            if (mouseX >= x && mouseX <= x + contentW && mouseY >= curY && mouseY <= curY + 22) {
                ApiModelTypes.Voltage currentTier = page.getDefaultVoltageTier();
                var graph = screen != null ? screen.getGraph() : null;
                int applicableCount = ClientGuiActions.countBatchApplicableNodes(graph, currentTier);
                if (currentTier != null && applicableCount > 0 && screen != null) {
                    screen.batchApplyPageTargetVoltage();
                }
                return true;
            }

            return true;
        }
    }
}
