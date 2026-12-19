package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialogDetailsSections.box;
import static com.gtceu.calcboard.ClientDialogDetailsSections.chip;
import static com.gtceu.calcboard.ClientDialogDetailsSections.chipAt;
import static com.gtceu.calcboard.ClientDialogDetailsSections.chipW;
import static com.gtceu.calcboard.ClientDialogDetailsSections.chipX;
import static com.gtceu.calcboard.ClientDialogDetailsSections.chipY;
import static com.gtceu.calcboard.ClientDialogDetailsSections.hoverBox;
import static com.gtceu.calcboard.ClientDialogDetailsSections.panelHeader;
import static com.gtceu.calcboard.ClientDialogDetailsSections.statRow;
import static com.gtceu.calcboard.ClientDialogDetailsSections.tr;

import com.gtceu.calcboard.ClientDialogDetailsSections.Section;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

public final class ClientDialogDetails {
    private static final int PW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH;
    private static final int CONTENT_W = PW - 16;

    private ClientDialogDetails() {}

    public interface SubInspector {

        void bind(ClientGuiCard targetWidget);

        void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY);

        boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button);

        int getContentHeight();

        Component getPendingTooltip();
    }

    /** Full-width button with a title, a grey hint line and a » arrow. */
    private static void actionButton(GuiGraphics g, Font font, int x, int y, int h, String title, String sub, int mouseX, int mouseY) {
        boolean hov = hoverBox(g, x, y, CONTENT_W, h, mouseX, mouseY);
        g.drawString(font, font.plainSubstrByWidth(title, CONTENT_W - 20), x + 6, y + 6, 0xFF38BDF8, false);
        g.drawString(font, font.plainSubstrByWidth(sub, CONTENT_W - 20), x + 6, y + h / 2 + 2, 0xFF94A3B8, false);
        g.drawString(font, "»", x + CONTENT_W - 12, y + h / 2 - 5, hov ? 0xFF38BDF8 : 0xFF64748B, false);
    }

    /** Grey caption with a box below it holding one coloured line. */
    private static void labeledValue(GuiGraphics g, Font font, int x, int y, String caption, String value, int color) {
        g.drawString(font, caption, x, y, 0xFF94A3B8, false);
        box(g, x, y + 12, CONTENT_W, 20, 0xFF0F172A, 0xFF334155);
        g.drawString(font, font.plainSubstrByWidth(value, CONTENT_W - 8), x + 5, y + 18, color, false);
    }

    /** Inspector with a fixed layout. */
    abstract static class Fixed implements SubInspector {
        protected final ClientGui.ScreenContext screen;
        protected ClientGuiCard targetWidget;
        protected Component pendingTooltip;

        Fixed(ClientGui.ScreenContext screen) {
            this.screen = screen;
        }

        @Override
        public void bind(ClientGuiCard targetWidget) {
            this.targetWidget = targetWidget;
        }

        @Override
        public int getContentHeight() {
            return 240;
        }

        @Override
        public Component getPendingTooltip() {
            return pendingTooltip;
        }

        /** The bound node, or null when nothing is bound. */
        CoreModelNode node() {
            return targetWidget != null ? targetWidget.getNode() : null;
        }
    }

    public static class BoundaryPin extends Fixed {

        public BoundaryPin(ClientGui.ScreenContext screen) {
            super(screen);
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY) {
            pendingTooltip = null;
            CoreModelNode pin = node();
            if (pin == null) return;
            var boundaryPin = pin.asBoundaryPin();
            CoreModelRecipe.Stack bound = boundaryPin.getBoundIngredient();
            String title = boundaryPin.getPinLabel().isEmpty() ? pin.getName() : boundaryPin.getPinLabel();
            panelHeader(graphics, font, px, py, PW, title, bound == null ? null : () -> ClientRender.Ingredients.render(graphics, bound, px + 4, py + 3), mouseX, mouseY);

            int x = px + 8;
            int y = py + 28;
            boolean isInput = boundaryPin.getDirection() == CoreModelPorts.BoundaryPin.PinDirection.INPUT;
            graphics.drawString(font, tr("boundary_pin.label"), x, y, 0xFF94A3B8, false);
            box(graphics, x, y + 12, CONTENT_W, 20, isInput ? 0xFF042F2E : 0xFF331B05, isInput ? 0xFF0D9488 : 0xFFD97706);
            String dirText = (isInput ? "» IN" : "« OUT") + " - " + tr(isInput ? "boundary_pin.input" : "boundary_pin.output");
            graphics.drawString(font, dirText, x + 6, y + 18, isInput ? 0xFF5EEAD4 : 0xFFFCD34D, false);
            y += 36;

            actionButton(graphics, font, x, y, 32, "⇄ " + tr("menu.flip_node"), tr("boundary_pin.toggle_side"), mouseX, mouseY);
            y += 40;

            graphics.drawString(font, tr("boundary_pin.bound_ingredient"), x, y, 0xFF94A3B8, false);
            box(graphics, x, y + 12, CONTENT_W, 24, 0xFF0F172A, 0xFF334155);
            if (bound != null) {
                ClientRender.Ingredients.render(graphics, bound, x + 4, y + 16);
                graphics.drawString(font, font.plainSubstrByWidth(bound.getDisplayName(), CONTENT_W - 26), x + 24, y + 20, 0xFFE2E8F0, false);
            } else {
                graphics.drawString(font, tr("junction.no_bound_ingredient"), x + 6, y + 20, 0xFF64748B, false);
            }
            y += 40;

            renderFlow(graphics, font, x, y, pin, isInput, bound);
            y += 56;

            actionButton(graphics, font, x, y, 32, "✎ " + tr("menu.rename_pin"), tr("boundary_pin.rename_hint"), mouseX, mouseY);
        }

        private void renderFlow(GuiGraphics graphics, Font font, int x, int y, CoreModelNode pin, boolean isInput, CoreModelRecipe.Stack bound) {
            box(graphics, x, y, CONTENT_W, 48, 0xFF0B1120, 0xFF1E293B);
            var graph = screen.getGraph();
            var stats = graph == null ? null : (isInput ? graph.getOutputPortStats(pin, 0) : graph.getInputPortStats(pin, 0));
            boolean connected = stats != null && stats.isConnected();
            boolean balanced = connected && stats.isBalanced();

            String ratedVal = (isInput ? "+" : "-") + ClientGuiFormat.formatRate(bound != null ? bound.getAmount() : 0.0, bound);
            statRow(graphics, font, x, y + 6, CONTENT_W, tr(isInput ? "tooltip.supply" : "tooltip.demand"), ratedVal, isInput ? 0xFF10B981 : 0xFFF59E0B);
            String flowVal = ClientGuiFormat.formatRate(connected ? stats.connectedRate() : 0.0, bound);
            statRow(graphics, font, x, y + 20, CONTENT_W, tr(isInput ? "inspector.outflow_rate" : "inspector.inflow_rate"), flowVal, balanced ? 0xFF10B981 : 0xFF38BDF8);
            String statVal = !connected ? tr("boundary_pin.status_unconnected")
                    : balanced ? tr("boundary_pin.status_balanced") : String.format(Locale.ROOT, "Flow: %.1f%%", stats.getPercent());
            statRow(graphics, font, x, y + 34, CONTENT_W, tr("boundary_pin.status"), statVal, !connected ? 0xFF64748B : (balanced ? 0xFF10B981 : 0xFFF59E0B));
        }

        @Override
        public boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button) {
            CoreModelNode pin = node();
            if (button != 0 || pin == null) return false;
            int x = px + 8;
            int flipY = py + 64;
            if (ClientDialog.inside(mouseX, mouseY, x, flipY, CONTENT_W, 32)) {
                boolean oldFlipped = pin.isFlipped();
                pin.setFlipped(!oldFlipped);
                screen.recordCommand(new CoreHistoryCommands.FlipNodes(pin, oldFlipped, !oldFlipped));
                if (screen.getGraph() != null) screen.getGraph().cleanupInvalidConnections();
                screen.markSummaryDirty();
                targetWidget.invalidateCache();
                ClientDialog.clickSound(1.0F);
                return true;
            }
            if (ClientDialog.inside(mouseX, mouseY, x, flipY + 136, CONTENT_W, 32)) {
                if (targetWidget.getNameEditor() != null) targetWidget.getNameEditor().startEditing();
                ClientDialog.clickSound(1.0F);
            }
            return true;
        }
    }

    public static class Composite implements SubInspector {

        private final ClientGui.ScreenContext screen;
        private final List<Section> sections = List.of(
                new ClientDialogDetailsSections.Header(),
                new ClientDialogDetailsSections.MachineCount(),
                new ClientDialogDetailsSections.SingleblockTier(),
                new ClientDialogDetailsSections.EnergyHatch(),
                new ClientDialogDetailsSections.OverclockMode(),
                new ClientDialogDetailsSections.SteamMode(),
                new ClientDialogDetailsSections.BoilerThrottle(),
                new ClientDialogDetailsSections.BacteriaStats(),
                new ClientDialogDetailsSections.HellForgeHeat(),
                new ClientDialogDetailsSections.SubPageModule(),
                new ClientDialogDetailsSections.HardwareConfig(),
                new ClientDialogDetailsSections.StatsSummary());
        private ClientGuiCard targetWidget;
        private Component pendingTooltip;

        public Composite(ClientGui.ScreenContext screen) {
            this.screen = screen;
        }

        @Override
        public void bind(ClientGuiCard targetWidget) {
            this.targetWidget = targetWidget;
            CoreModelNode node = targetWidget != null ? targetWidget.getNode() : null;
            for (Section section : sections) {
                section.bind(targetWidget, node, screen);
            }
        }

        @Override
        public int getContentHeight() {
            return targetWidget == null ? 0 : calculateContentHeight(targetWidget.getNode());
        }

        public int calculateContentHeight(CoreModelNode node) {
            if (node == null) return 0;
            return sections.stream().filter(s -> s.isApplicable(node)).mapToInt(s -> s.getHeight(node)).sum();
        }

        @Override
        public Component getPendingTooltip() {
            return pendingTooltip;
        }

        private interface SectionAction {
            boolean apply(Section section, int x, int y, int w);
        }

        /** Walks the shown sections top to bottom and stops when the action returns true. */
        private boolean forEachSection(int px, int py, SectionAction action) {
            CoreModelNode node = targetWidget.getNode();
            int curY = py;
            for (Section section : sections) {
                if (!section.isApplicable(node)) continue;
                int sectionH = section.getHeight(node);
                boolean full = section.isFullWidth();
                if (action.apply(section, full ? px : px + 8, curY, full ? PW : CONTENT_W)) return true;
                curY += sectionH;
            }
            return false;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY) {
            pendingTooltip = null;
            if (targetWidget == null || targetWidget.getNode() == null) return;
            forEachSection(px, py, (section, x, y, w) -> {
                section.render(graphics, font, x, y, w, mouseX, mouseY);
                if (section.getPendingTooltip() != null) pendingTooltip = section.getPendingTooltip();
                return false;
            });
        }

        @Override
        public boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button) {
            if (button != 0 || targetWidget == null || targetWidget.getNode() == null) return false;
            CoreModelNode node = targetWidget.getNode();
            boolean handled = forEachSection(px, py, (section, x, y, w) -> section.mouseClicked(x, y, w, mouseX, mouseY, button));
            if (handled && node.isCompoundNode() && screen.getGraph() != null) {
                screen.getGraph().syncCompoundParameters(node);
                screen.rebuildBoardWidgets();
                screen.markSummaryDirty();
            }
            return true;
        }
    }

    public static class Junction extends Fixed {

        public Junction(ClientGui.ScreenContext screen) {
            super(screen);
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY) {
            pendingTooltip = null;
            CoreModelNode node = node();
            if (node == null) return;
            var boundStack = node.getRerouteIngredient();
            String title = boundStack != null ? boundStack.getDisplayName() : tr("inspector.junction_title");
            panelHeader(graphics, font, px, py, PW, title, boundStack == null ? null : () -> ClientRender.Ingredients.render(graphics, boundStack, px + 4, py + 3), mouseX, mouseY);

            int x = px + 8;
            int y = py + 28;
            boolean isFluid = boundStack != null && boundStack.isFluid();

            var mode = node.getSupplyMode();
            String supply = Component.translatable(mode.getTranslationKey()).getString();
            int supplyCol = switch (mode) {
                case INFINITE -> 0xFF38BDF8;
                case FIXED_RATE -> {
                    supply += " (+" + ClientGuiFormat.formatRate(node.getExternalSupplyRate(), boundStack) + ")";
                    yield 0xFFFBBF24;
                }
                case FIXED_DRAIN -> {
                    supply += " (-" + ClientGuiFormat.formatRate(node.getExternalDrainRate(), boundStack) + ")";
                    yield 0xFFF97316;
                }
                case VOID_SINK -> 0xFFF87171;
                default -> 0xFFCBD5E1;
            };
            labeledValue(graphics, font, x, y, tr("inspector.supply_mode"), supply, supplyCol);
            y += 36;

            boolean isBuffer = node.isJunctionBuffer();
            String buffer = isBuffer
                    ? tr("junction.mode_buffer") + " (" + ClientGuiFormat.formatBatchAmount(node.getJunctionBufferSize(), isFluid) + ")"
                    : tr("junction.mode_passthrough");
            labeledValue(graphics, font, x, y, tr("inspector.buffer_mode"), buffer, isBuffer ? 0xFF38BDF8 : 0xFF94A3B8);
            y += 36;

            renderBatch(graphics, font, x, y, node, isFluid);
            y += 40;

            actionButton(graphics, font, x, y, 36, "⚙ " + tr("inspector.configure_junction_btn"), tr("inspector.configure_junction_sub"), mouseX, mouseY);
            y += 44;

            box(graphics, x, y, CONTENT_W, 48, 0xFF0B1120, 0xFF1E293B);
            var graph = screen.getGraph();
            double inRate = graph != null ? CoreSolverEta.calculateNetInflowRate(graph, node, 0) : 0.0;
            double outRate = graph != null ? CoreSolverEta.calculateNetOutflowRate(graph, node) : 0.0;
            double netRate = inRate - outRate;
            statRow(graphics, font, x, y + 6, CONTENT_W, tr("inspector.inflow_rate"), "+" + ClientGuiFormat.formatRate(inRate, boundStack), 0xFF10B981);
            statRow(graphics, font, x, y + 20, CONTENT_W, tr("inspector.outflow_rate"), "-" + ClientGuiFormat.formatRate(outRate, boundStack), 0xFFF59E0B);
            int netCol = Math.abs(netRate) < 1e-4 ? 0xFF94A3B8 : (netRate > 0 ? 0xFF38BDF8 : 0xFFEF4444);
            statRow(graphics, font, x, y + 34, CONTENT_W, tr("inspector.net_rate"), (netRate >= 0 ? "+" : "") + ClientGuiFormat.formatRate(netRate, boundStack), netCol);
        }

        private void renderBatch(GuiGraphics graphics, Font font, int x, int y, CoreModelNode node, boolean isFluid) {
            graphics.drawString(font, tr("inspector.target_batch"), x, y, 0xFF94A3B8, false);
            box(graphics, x, y + 12, CONTENT_W, 24, 0xFF0F172A, 0xFF334155);
            double targetAmount = node.getTargetBatchAmount();
            if (targetAmount <= 0.0) {
                graphics.drawString(font, tr("inspector.no_target_batch"), x + 6, y + 20, 0xFF64748B, false);
                return;
            }
            graphics.drawString(font, ClientGuiFormat.formatBatchAmount(targetAmount, isFluid), x + 6, y + 20, 0xFFFCD34D, false);

            var graph = screen.getGraph();
            if (graph == null) return;
            // Source junctions show when the stock runs out, others when the target is reached.
            boolean isInput = ClientRenderCard.isInputSourceJunction(graph, node);
            String badge = isInput
                    ? "DT: " + ClientGuiFormat.formatETA(CoreSolverEta.calculateDepletionTime(graph, node, targetAmount, CoreSolverEta.calculateNetOutflowRate(graph, node)))
                    : "ET: " + ClientGuiFormat.formatETA(CoreSolverEta.calculateETA(graph, node, targetAmount, CoreSolverEta.calculateNetInflowRate(graph, node, 0)));
            graphics.drawString(font, badge, x + CONTENT_W - font.width(badge) - 6, y + 20, isInput ? 0xFF7DD3FC : 0xFF86EFAC, false);
        }

        @Override
        public boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button) {
            CoreModelNode node = node();
            if (button != 0 || node == null) return false;
            int x = px + 8;
            int batchY = py + 100;
            if (ClientDialog.inside(mouseX, mouseY, x, batchY + 12, CONTENT_W, 24)) {
                if (targetWidget.getTargetBatchEditor() != null) targetWidget.getTargetBatchEditor().startEditing();
                return true;
            }
            if (ClientDialog.inside(mouseX, mouseY, x, batchY + 40, CONTENT_W, 36)) {
                screen.openJunctionSupplyDialog(node);
                ClientDialog.clickSound(1.0F);
            }
            return true;
        }
    }

    public static class Machine extends Composite {

        public Machine(ClientGui.ScreenContext screen) {
            super(screen);
        }

        public int getTierControlsHeight(CoreModelNode node) {
            return ClientDialogDetailsSections.SingleblockTier.getTierControlsHeight(node);
        }

        public List<CoreModelTypes.Voltage> getInspectorTiers(CoreModelNode node) {
            return ClientDialogDetailsSections.SingleblockTier.getInspectorTiers(node);
        }
    }

    public static class PageSettings extends Fixed {

        private final Runnable closeAction;

        public PageSettings(ClientGui.ScreenContext screen, Runnable closeAction) {
            super(screen);
            this.closeAction = closeAction;
        }

        @Override
        public int getContentHeight() {
            return 210;
        }

        @Override
        public void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY) {
            pendingTooltip = null;
            CoreStoragePages.Page page = screen.getActiveBoardPage();
            if (page == null) return;

            graphics.drawString(font, font.plainSubstrByWidth("📄 " + tr("page_settings.title"), PW - 48), px + 6, py + 7, 0xFFE2E8F0, false);
            int popoutX = px + PW - 30;
            int closeX = px + PW - 16;
            int closeY = py + 5;
            graphics.drawString(font, "↗", popoutX + 1, closeY + 1, ClientDialog.inside(mouseX, mouseY, popoutX, closeY, 12, 12) ? 0xFF38BDF8 : 0xFF94A3B8, false);
            graphics.drawString(font, "✕", closeX + 1, closeY + 1, ClientDialog.inside(mouseX, mouseY, closeX, closeY, 12, 12) ? 0xFFEF4444 : 0xFF94A3B8, false);

            int x = px + 8;
            int y = py + 28;
            box(graphics, x, y, CONTENT_W, 30, 0xFF0F172A, 0xFF334155);
            graphics.drawString(font, font.plainSubstrByWidth(page.getName(), CONTENT_W - 12), x + 6, y + 4, 0xFFE2E8F0, false);
            String folder = page.getFolderPath().isEmpty() ? "/" : page.getFolderPath();
            graphics.drawString(font, "📁 " + font.plainSubstrByWidth(folder, CONTENT_W - 20), x + 6, y + 16, 0xFF94A3B8, false);
            y += 34;

            graphics.drawString(font, tr("page_settings.target_voltage"), x, y, 0xFF94A3B8, false);
            y += 12;
            // Chip 0 is "Auto" (no default tier), chip i is voltage tier i - 1.
            CoreModelTypes.Voltage currentTier = page.getDefaultVoltageTier();
            int chipW = chipW(CONTENT_W);
            for (int i = 0; i < 16; i++) {
                CoreModelTypes.Voltage tier = i == 0 ? null : CoreModelTypes.Voltage.getByIndex(i - 1);
                int cx = chipX(x, CONTENT_W, i);
                int cy = chipY(y, i);
                boolean hov = ClientDialog.inside(mouseX, mouseY, cx, cy, chipW, 16);
                chip(graphics, font, tier == null ? "Auto" : tier.name(), cx, cy, chipW, 16, tier == currentTier, hov);
                if (hov) {
                    pendingTooltip = tier == null
                            ? Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto")
                            : Component.literal(tier.getFormatCode() + tier.getName() + " §7(" + String.format(Locale.ROOT, "%,d", tier.getVoltage()) + " EU/t)");
                }
            }
            y += 80;

            boolean autoHatch = page.isAutoEquipEnergyHatches();
            boolean checkHov = ClientDialog.inside(mouseX, mouseY, x, y, CONTENT_W, 16);
            box(graphics, x, y + 1, 14, 14, autoHatch ? 0xFF0284C7 : (checkHov ? 0xFF334155 : 0xFF1E293B), autoHatch ? 0xFF38BDF8 : 0xFF475569);
            if (autoHatch) graphics.drawString(font, "✔", x + 3, y + 4, 0xFFFFFFFF, false);
            graphics.drawString(font, font.plainSubstrByWidth(tr("page_settings.autohatch_toggle"), CONTENT_W - 20), x + 18, y + 4, checkHov ? 0xFFFFFFFF : 0xFFCBD5E1, false);
            if (checkHov) pendingTooltip = Component.translatable("gui.gtcalcboard.page_settings.autohatch_tooltip");
            y += 22;

            int applicableCount = ClientGuiActions.countBatchApplicableNodes(screen.getGraph(), currentTier);
            boolean canApply = currentTier != null && applicableCount > 0;
            boolean btnHov = ClientDialog.inside(mouseX, mouseY, x, y, CONTENT_W, 22);
            box(graphics, x, y, CONTENT_W, 22, canApply ? (btnHov ? 0xFF0369A1 : 0xFF0C4A6E) : 0xFF1E293B, canApply ? (btnHov ? 0xFF38BDF8 : 0xFF0284C7) : 0xFF334155);
            String btnLabel = "⚡ " + tr("page_settings.apply_to_existing", applicableCount);
            graphics.drawCenteredString(font, font.plainSubstrByWidth(btnLabel, CONTENT_W - 8), x + CONTENT_W / 2, y + 7, canApply ? 0xFFFFFFFF : 0xFF64748B);
            if (btnHov) pendingTooltip = Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing_tooltip");
        }

        @Override
        public boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button) {
            if (button != 0) return false;
            CoreStoragePages.Page page = screen.getActiveBoardPage();
            if (page == null) return false;

            int closeY = py + 5;
            boolean popout = ClientDialog.inside(mouseX, mouseY, px + PW - 30, closeY, 12, 12);
            if (popout || ClientDialog.inside(mouseX, mouseY, px + PW - 16, closeY, 12, 12)) {
                closeAction.run();
                if (popout) screen.openPageSettingsDialog(page);
                ClientDialog.clickSound(1.0F);
                return true;
            }

            int x = px + 8;
            int gridY = py + 74;
            int idx = chipAt(mouseX, mouseY, x, gridY, CONTENT_W, 16);
            if (idx >= 0) {
                page.setDefaultVoltageTier(idx == 0 ? null : CoreModelTypes.Voltage.getByIndex(idx - 1));
                CoreStorage.getInstance().saveForCurrentContext();
                screen.rebuildBoardWidgets();
                ClientDialog.clickSound(1.0F);
                return true;
            }

            int checkY = gridY + 80;
            if (ClientDialog.inside(mouseX, mouseY, x, checkY, CONTENT_W, 16)) {
                page.setAutoEquipEnergyHatches(!page.isAutoEquipEnergyHatches());
                CoreStorage.getInstance().saveForCurrentContext();
                ClientDialog.clickSound(1.0F);
                return true;
            }

            if (ClientDialog.inside(mouseX, mouseY, x, checkY + 22, CONTENT_W, 22)) {
                CoreModelTypes.Voltage currentTier = page.getDefaultVoltageTier();
                if (currentTier != null && ClientGuiActions.countBatchApplicableNodes(screen.getGraph(), currentTier) > 0) {
                    screen.batchApplyPageTargetVoltage();
                }
            }
            return true;
        }
    }
}
