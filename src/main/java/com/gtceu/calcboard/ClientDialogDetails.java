package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialogDetailsSections.field;
import static com.gtceu.calcboard.ClientDialogDetailsSections.panelHeader;
import static com.gtceu.calcboard.ClientDialogDetailsSections.statRow;
import static com.gtceu.calcboard.ClientDialogDetailsSections.tierGrid;
import static com.gtceu.calcboard.ClientDialogDetailsSections.tr;
import static com.gtceu.calcboard.ClientDialogDetailsSections.wideButton;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.util.ArrayList;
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

    /** Grey caption with a box below it holding one coloured line. */
    private static void labeledValue(Kit k, int x, int y, String caption, String value, int color) {
        k.text(caption, x, y, Theme.MUTED);
        field(k, x, y + 12, CONTENT_W, 20, null);
        k.text(k.font.plainSubstrByWidth(value, CONTENT_W - 8), x + 5, y + 18, color);
    }

    /** An inspector that owns a Kit: it draws its parts with their click actions, and a left click runs the part under the mouse. */
    abstract static class Base implements SubInspector {
        protected final ClientGuiScreen screen;
        protected final Kit kit = new Kit();
        protected ClientGuiCard targetWidget;
        private Component pendingTooltip;

        Base(ClientGuiScreen screen) {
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

        @Override
        public void render(GuiGraphics graphics, Font font, int px, int py, int ph, int mouseX, int mouseY) {
            pendingTooltip = draw(kit.begin(graphics, mouseX, mouseY), px, py);
        }

        @Override
        public boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button) {
            return button == 0 && kit.click(mouseX, mouseY);
        }

        /** Draws the inspector and its click actions; returns the tooltip of the hovered part, or null. */
        abstract Component draw(Kit k, int px, int py);

        /** The bound node, or null when nothing is bound. */
        CoreModelNode node() {
            return targetWidget != null ? targetWidget.node : null;
        }
    }

    public static class BoundaryPin extends Base {

        public BoundaryPin(ClientGuiScreen screen) {
            super(screen);
        }

        @Override
        Component draw(Kit k, int px, int py) {
            CoreModelNode pin = node();
            if (pin == null) return null;
            var boundaryPin = pin.asBoundaryPin();
            CoreModelRecipe.Stack bound = boundaryPin.boundIngredient;
            String title = boundaryPin.pinLabel.isEmpty() ? pin.name : boundaryPin.pinLabel;
            panelHeader(k, px, py, PW, title, bound == null ? null : () -> ClientRender.Ingredients.render(k.g, bound, px + 4, py + 3));

            int x = px + 8;
            int y = py + 28;
            boolean isInput = boundaryPin.direction == CoreModelPorts.BoundaryPin.PinDirection.INPUT;
            int dirColor = isInput ? Theme.INPUT : Theme.OUTPUT;
            k.text(tr("boundary_pin.label"), x, y, Theme.MUTED);
            k.box(x, y + 12, CONTENT_W, 20, Theme.CARD, dirColor);
            k.text((isInput ? "» IN" : "« OUT") + " - " + tr(isInput ? "boundary_pin.input" : "boundary_pin.output"), x + 6, y + 18, dirColor);
            y += 36;

            wideButton(k, x, y, CONTENT_W, 32, "⇄ " + tr("menu.flip_node"), tr("boundary_pin.toggle_side"), "»", () -> flip(pin));
            y += 40;

            k.text(tr("boundary_pin.bound_ingredient"), x, y, Theme.MUTED);
            field(k, x, y + 12, CONTENT_W, 24, null);
            if (bound != null) {
                ClientRender.Ingredients.render(k.g, bound, x + 4, y + 16);
                k.text(k.font.plainSubstrByWidth(bound.getDisplayName(), CONTENT_W - 26), x + 24, y + 20, Theme.TEXT);
            } else {
                k.text(tr("junction.no_bound_ingredient"), x + 6, y + 20, Theme.FAINT);
            }
            y += 40;

            drawFlow(k, x, y, pin, isInput, bound);
            y += 56;

            wideButton(k, x, y, CONTENT_W, 32, "✎ " + tr("menu.rename_pin"), tr("boundary_pin.rename_hint"), "»", () -> {
                if (targetWidget.nameEditor != null) targetWidget.nameEditor.startEditing();
            });
            return null;
        }

        private void drawFlow(Kit k, int x, int y, CoreModelNode pin, boolean isInput, CoreModelRecipe.Stack bound) {
            field(k, x, y, CONTENT_W, 48, null);
            var graph = screen.getGraph();
            var stats = graph == null ? null : (isInput ? graph.getOutputPortStats(pin, 0) : graph.getInputPortStats(pin, 0));
            boolean connected = stats != null && stats.isConnected();
            boolean balanced = connected && stats.isBalanced();

            String ratedVal = (isInput ? "+" : "-") + ClientGuiFormat.formatRate(bound != null ? bound.amount : 0.0, bound);
            statRow(k, x, y + 6, CONTENT_W, tr(isInput ? "tooltip.supply" : "tooltip.demand"), ratedVal, isInput ? Theme.POWER : Theme.OUTPUT);
            String flowVal = ClientGuiFormat.formatRate(connected ? stats.connectedRate() : 0.0, bound);
            statRow(k, x, y + 20, CONTENT_W, tr(isInput ? "inspector.outflow_rate" : "inspector.inflow_rate"), flowVal, balanced ? Theme.POWER : Theme.INPUT);
            String statVal = !connected ? tr("boundary_pin.status_unconnected")
                    : balanced ? tr("boundary_pin.status_balanced") : String.format(Locale.ROOT, "Flow: %.1f%%", stats.getPercent());
            statRow(k, x, y + 34, CONTENT_W, tr("boundary_pin.status"), statVal, !connected ? Theme.FAINT : (balanced ? Theme.POWER : Theme.SELECTED));
        }

        private void flip(CoreModelNode pin) {
            boolean oldFlipped = pin.isFlipped;
            pin.isFlipped = !oldFlipped;
            screen.recordCommand(new CoreHistoryCommands.FlipNodes(pin, oldFlipped, !oldFlipped));
            if (screen.getGraph() != null) screen.getGraph().cleanupInvalidConnections();
            screen.markSummaryDirty();
            targetWidget.invalidateCache();
        }
    }

    /** A machine: see ClientDialogDetailsSections.MachineParts. */
    public static class Machine extends ClientDialogDetailsSections.MachineParts {

        public Machine(ClientGuiScreen screen) {
            super(screen);
        }
    }

    public static class Junction extends Base {

        public Junction(ClientGuiScreen screen) {
            super(screen);
        }

        @Override
        Component draw(Kit k, int px, int py) {
            CoreModelNode node = node();
            if (node == null) return null;
            var boundStack = node.getRerouteIngredient();
            String title = boundStack != null ? boundStack.getDisplayName() : tr("inspector.junction_title");
            panelHeader(k, px, py, PW, title, boundStack == null ? null : () -> ClientRender.Ingredients.render(k.g, boundStack, px + 4, py + 3));

            int x = px + 8;
            int y = py + 28;
            boolean isFluid = boundStack != null && boundStack.isFluid();

            var mode = node.getSupplyMode();
            String supply = ClientDialog.text(mode.translationKey);
            int supplyCol = switch (mode) {
                case INFINITE -> Theme.INPUT;
                case FIXED_RATE -> {
                    supply += " (+" + ClientGuiFormat.formatRate(node.getExternalSupplyRate(), boundStack) + ")";
                    yield Theme.SELECTED;
                }
                case FIXED_DRAIN -> {
                    supply += " (-" + ClientGuiFormat.formatRate(node.getExternalDrainRate(), boundStack) + ")";
                    yield Theme.OUTPUT;
                }
                case VOID_SINK -> Theme.PROBLEM;
                default -> Theme.TEXT;
            };
            labeledValue(k, x, y, tr("inspector.supply_mode"), supply, supplyCol);
            y += 36;

            boolean isBuffer = node.isJunctionBuffer();
            String buffer = isBuffer
                    ? tr("junction.mode_buffer") + " (" + ClientGuiFormat.formatBatchAmount(node.getJunctionBufferSize(), isFluid) + ")"
                    : tr("junction.mode_passthrough");
            labeledValue(k, x, y, tr("inspector.buffer_mode"), buffer, isBuffer ? Theme.INPUT : Theme.MUTED);
            y += 36;

            drawBatch(k, x, y, node, isFluid);
            y += 40;

            wideButton(k, x, y, CONTENT_W, 36, "⚙ " + tr("inspector.configure_junction_btn"), tr("inspector.configure_junction_sub"), "»",
                    () -> screen.dialogManager.openJunctionSupplyDialog(node));
            y += 44;

            field(k, x, y, CONTENT_W, 48, null);
            var graph = screen.getGraph();
            double inRate = graph != null ? CoreSolverEta.calculateNetInflowRate(graph, node, 0) : 0.0;
            double outRate = graph != null ? CoreSolverEta.calculateNetOutflowRate(graph, node) : 0.0;
            double netRate = inRate - outRate;
            statRow(k, x, y + 6, CONTENT_W, tr("inspector.inflow_rate"), "+" + ClientGuiFormat.formatRate(inRate, boundStack), Theme.POWER);
            statRow(k, x, y + 20, CONTENT_W, tr("inspector.outflow_rate"), "-" + ClientGuiFormat.formatRate(outRate, boundStack), Theme.OUTPUT);
            int netCol = Math.abs(netRate) < 1e-4 ? Theme.MUTED : (netRate > 0 ? Theme.INPUT : Theme.PROBLEM);
            statRow(k, x, y + 34, CONTENT_W, tr("inspector.net_rate"), (netRate >= 0 ? "+" : "") + ClientGuiFormat.formatRate(netRate, boundStack), netCol);
            return null;
        }

        private void drawBatch(Kit k, int x, int y, CoreModelNode node, boolean isFluid) {
            k.text(tr("inspector.target_batch"), x, y, Theme.MUTED);
            field(k, x, y + 12, CONTENT_W, 24, () -> {
                if (targetWidget.targetBatchEditor != null) targetWidget.targetBatchEditor.startEditing();
            });
            double targetAmount = node.getTargetBatchAmount();
            if (targetAmount <= 0.0) {
                k.text(tr("inspector.no_target_batch"), x + 6, y + 20, Theme.FAINT);
                return;
            }
            k.text(ClientGuiFormat.formatBatchAmount(targetAmount, isFluid), x + 6, y + 20, Theme.SELECTED);

            var graph = screen.getGraph();
            if (graph == null) return;
            // Source junctions show when the stock runs out, others when the target is reached.
            boolean isInput = ClientRenderCard.isInputSourceJunction(graph, node);
            String badge = isInput
                    ? "DT: " + ClientGuiFormat.formatETA(CoreSolverEta.calculateDepletionTime(graph, node, targetAmount, CoreSolverEta.calculateNetOutflowRate(graph, node)))
                    : "ET: " + ClientGuiFormat.formatETA(CoreSolverEta.calculateETA(graph, node, targetAmount, CoreSolverEta.calculateNetInflowRate(graph, node, 0)));
            k.textRight(badge, x + CONTENT_W - 6, y + 20, isInput ? Theme.INPUT : Theme.POWER);
        }
    }

    public static class PageSettings extends Base {

        private final Runnable closeAction;

        public PageSettings(ClientGuiScreen screen, Runnable closeAction) {
            super(screen);
            this.closeAction = closeAction;
        }

        @Override
        public int getContentHeight() {
            return 210;
        }

        @Override
        Component draw(Kit k, int px, int py) {
            CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getActivePage();
            if (page == null) return null;
            Component tooltip = null;

            panelHeader(k, px, py, PW, "📄 " + tr("page_settings.title"), null);
            boolean popHov = k.hit(px + PW - 30, py + 5, 12, 12, () -> {
                closeAction.run();
                screen.dialogManager.openPageSettingsDialog(page);
            });
            k.text("↗", px + PW - 29, py + 6, popHov ? Theme.TEXT : Theme.MUTED);

            int x = px + 8;
            int y = py + 28;
            field(k, x, y, CONTENT_W, 30, null);
            k.text(k.font.plainSubstrByWidth(page.name, CONTENT_W - 12), x + 6, y + 4, Theme.TEXT);
            String folder = page.folderPath.isEmpty() ? "/" : page.folderPath;
            k.text("📁 " + k.font.plainSubstrByWidth(folder, CONTENT_W - 20), x + 6, y + 16, Theme.MUTED);
            y += 34;

            k.text(tr("page_settings.target_voltage"), x, y, Theme.MUTED);
            y += 12;
            // The first chip is "Auto" (no default tier), then every voltage tier.
            List<CoreModelTypes.Voltage> tiers = new ArrayList<>();
            tiers.add(null);
            for (int i = 0; i < 15; i++) tiers.add(CoreModelTypes.Voltage.getByIndex(i));
            CoreModelTypes.Voltage currentTier = page.defaultVoltageTier;
            int hovered = tierGrid(k, tiers, x, y, CONTENT_W, currentTier, tier -> {
                page.defaultVoltageTier = tier;
                CoreStorage.getInstance().saveForCurrentContext();
                screen.rebuildWidgets();
            });
            if (hovered >= 0) {
                CoreModelTypes.Voltage tier = tiers.get(hovered);
                tooltip = tier == null
                        ? Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto")
                        : Component.literal(tier.formatCode + tier.name + " §7(" + String.format(Locale.ROOT, "%,d", tier.voltage) + " EU/t)");
            }
            y += 80;

            String autoHatch = k.font.plainSubstrByWidth(tr("page_settings.autohatch_toggle"), CONTENT_W - 24);
            if (k.checkbox(autoHatch, x, y, CONTENT_W, 16, page.autoEquipEnergyHatches, () -> {
                page.autoEquipEnergyHatches = !page.autoEquipEnergyHatches;
                CoreStorage.getInstance().saveForCurrentContext();
            })) {
                tooltip = Component.translatable("gui.gtcalcboard.page_settings.autohatch_tooltip");
            }
            y += 22;

            int applicableCount = ClientGuiActions.countBatchApplicableNodes(screen.getGraph(), currentTier);
            String label = k.font.plainSubstrByWidth("⚡ " + tr("page_settings.apply_to_existing", applicableCount), CONTENT_W - 8);
            boolean btnHov;
            if (currentTier != null && applicableCount > 0) {
                btnHov = k.button(label, x, y, CONTENT_W, 22, Kit.Style.PRIMARY, () -> screen.actionHandler.batchApplyPageTargetVoltage());
            } else {
                btnHov = k.hover(x, y, CONTENT_W, 22);
                k.box(x, y, CONTENT_W, 22, Theme.CARD, Theme.LINE);
                k.g.drawCenteredString(k.font, label, x + CONTENT_W / 2, y + 7, Theme.FAINT);
            }
            if (btnHov) tooltip = Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing_tooltip");
            return tooltip;
        }
    }
}
