package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialogDetails.Sections.field;
import static com.gtceu.calcboard.ClientDialogDetails.Sections.panelHeader;
import static com.gtceu.calcboard.ClientDialogDetails.Sections.statRow;
import static com.gtceu.calcboard.ClientDialogDetails.Sections.tierGrid;
import static com.gtceu.calcboard.ClientDialogDetails.Sections.tr;
import static com.gtceu.calcboard.ClientDialogDetails.Sections.wideButton;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.util.*;
import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;
import java.util.function.*;
import net.minecraft.world.item.*;
import net.minecraftforge.registries.ForgeRegistries;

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
            boolean isInput = boundaryPin.direction == CoreModelTypes.Ports.BoundaryPin.PinDirection.INPUT;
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

    /** A machine: see ClientDialogDetails.Sections.MachineParts. */
    public static class Machine extends ClientDialogDetails.Sections.MachineParts {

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

    public static final class Sections {
        private Sections() {}

        // ---- Drawing helpers shared by the sections and ClientDialogDetails ----

        static String tr(String key, Object... args) {
            return ClientDialog.text("gui.gtcalcboard." + key, args);
        }

        /** A tier choice: the tier label in the middle of a chip. Null is "Auto". Locked choices are dimmed. */
        static void tierChip(GuiGraphics g, Font font, CoreModelTypes.Voltage tier, int x, int y, int w, int h, boolean cur, boolean hov, boolean locked) {
            boolean lit = hov && !locked;
            g.fill(x, y, x + w, y + h, cur || lit ? Theme.CARD_LINE : Theme.CARD);
            g.renderOutline(x, y, w, h, cur ? Theme.SELECTED : lit ? Theme.HOVER_LINE : Theme.CARD_LINE);
            if (tier == null) {
                g.drawCenteredString(font, "Auto", x + w / 2, y + (h - 8) / 2, cur ? Theme.SELECTED : lit ? Theme.TEXT : Theme.MUTED);
            } else {
                ClientGui.TierLabel.draw(g, tier, x + (w - ClientGui.TierLabel.width(tier)) / 2, y + (h - ClientGui.TierLabel.HEIGHT) / 2);
            }
            if (locked && !cur) g.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xAA000000 | (Theme.PANEL & 0xFFFFFF));
        }

        /** Four columns of 16-high tier chips, 4 apart. A null pick locks them. Returns the hovered chip's index, or -1. */
        static int tierGrid(Kit k, List<CoreModelTypes.Voltage> tiers, int x, int y, int w, CoreModelTypes.Voltage current, Consumer<CoreModelTypes.Voltage> pick) {
            int cw = (w - 12) / 4;
            int hovered = -1;
            for (int i = 0; i < tiers.size(); i++) {
                CoreModelTypes.Voltage t = tiers.get(i);
                int cx = x + (i % 4) * (cw + 4);
                int cy = y + (i / 4) * 20;
                boolean hov = k.hit(cx, cy, cw, 16, pick == null ? null : () -> pick.accept(t));
                tierChip(k.g, k.font, t, cx, cy, cw, 16, t == current, hov, pick == null);
                if (hov) hovered = i;
            }
            return hovered;
        }

        /** A dark value box. With an action it is clickable and lights up when hovered. */
        static void field(Kit k, int x, int y, int w, int h, Runnable action) {
            boolean hov = k.hit(x, y, w, h, action) && action != null;
            k.box(x, y, w, h, Theme.SLOT, hov ? Theme.HOVER_LINE : Theme.SLOT_LINE);
        }

        /** Full-width button with a title, an optional grey hint below it and an arrow on the right. */
        static void wideButton(Kit k, int x, int y, int w, int h, String title, String hint, String arrow, Runnable action) {
            boolean hov = k.hit(x, y, w, h, action);
            k.box(x, y, w, h, hov ? Theme.CARD_LINE : Theme.CARD, hov ? Theme.HOVER_LINE : Theme.CARD_LINE);
            k.text(k.font.plainSubstrByWidth(title, w - 20), x + 6, hint == null ? y + (h - 8) / 2 : y + 6, Theme.TEXT);
            if (hint != null) k.text(k.font.plainSubstrByWidth(hint, w - 20), x + 6, y + h / 2 + 2, Theme.MUTED);
            k.text(arrow, x + w - 12, y + (h - 8) / 2, hov ? Theme.TEXT : Theme.FAINT);
        }

        /** Grey label on the left, coloured value on the right. */
        static void statRow(Kit k, int x, int y, int w, String label, String value, int color) {
            k.text(label, x + 6, y, Theme.FAINT);
            k.textRight(value, x + w - 6, y, color);
        }

        /** Title bar of the Details panel with an optional icon and the close cross (the panel itself handles that click). */
        static void panelHeader(Kit k, int x, int y, int w, String title, Runnable icon) {
            k.box(x, y, w, 22, Theme.BAR, Theme.LINE);
            if (icon != null) icon.run();
            k.text(k.font.plainSubstrByWidth(title, w - 44), icon != null ? x + 24 : x + 6, y + 7, Theme.TEXT);
            k.closeBox(x + w - 17, y + 4, null);
        }

        /**
         * The Details panel of a machine: a title bar, then the parts that apply to the machine, top to bottom.
         * Each part draws itself with its click actions, which run on the next click.
         */
        static class MachineParts extends ClientDialogDetails.Base {
            private static final int PW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH;
            private static final String[] BACTERIA_LABELS = {"★ 5/1", "5/5", "1/5"};
            private static final int[][] BACTERIA_PRESETS = {{5, 1}, {5, 5}, {1, 5}};
            private static final int[] THROTTLE_PRESETS = {25, 50, 75, 100};
            private static final CoreModelTypes.SteamMode[] STEAM_MODES = {CoreModelTypes.SteamMode.LOW_PRESSURE, CoreModelTypes.SteamMode.HIGH_PRESSURE};

            private interface Draw {
                Component draw(Kit k, int x, int y, int w);
            }

            private record Part(Predicate<CoreModelNode> applies, ToIntFunction<CoreModelNode> height, Draw draw) {}

            private final List<Part> parts = List.of(
                    new Part(n -> true, n -> 34, this::count),
                    new Part(MachineParts::showsTier, n -> 18 + tierControlsHeight(n), this::tier),
                    new Part(MachineParts::needsEnergyHatch, n -> 42 + tierControlsHeight(n), this::energyHatch),
                    new Part(MachineParts::showsOverclock, n -> 32, this::overclock),
                    new Part(MachineParts::isSteamNode, n -> 52, this::steamMode),
                    new Part(MachineParts::isBoiler, n -> 68, this::boiler),
                    new Part(CompatStarTech.Reflection::isBacterialHarvester, n -> 74, this::bacteria),
                    new Part(CompatStarTech.HellForge::isHellForge, n -> 54, this::hellForge),
                    new Part(CoreModelNode::isModule, n -> 86, this::subPage),
                    new Part(n -> !n.isModule(), n -> 44, this::machineConfig),
                    new Part(n -> true, n -> 56, this::stats));
            /** The node being drawn; set at the start of every draw. */
            private CoreModelNode node;

            MachineParts(ClientGuiScreen screen) {
                super(screen);
            }

            @Override
            public int getContentHeight() {
                return calculateContentHeight(node());
            }

            public int calculateContentHeight(CoreModelNode node) {
                if (node == null) return 0;
                return 28 + parts.stream().filter(p -> p.applies.test(node)).mapToInt(p -> p.height.applyAsInt(node)).sum();
            }

            @Override
            Component draw(Kit k, int px, int py) {
                node = node();
                if (node == null) return null;
                Item item = iconItem();
                panelHeader(k, px, py, PW, node.name, item == null ? null : () -> k.g.renderItem(new ItemStack(item), px + 4, py + 3));
                Component tooltip = null;
                int y = py + 28;
                for (Part part : parts) {
                    if (!part.applies.test(node)) continue;
                    Component tip = part.draw.draw(k, px + 8, y, PW - 16);
                    if (tip != null) tooltip = tip;
                    y += part.height.applyAsInt(node);
                }
                return tooltip;
            }

            @Override
            public boolean mouseClicked(int px, int py, double mouseX, double mouseY, int button) {
                if (!super.mouseClicked(px, py, mouseX, mouseY, button)) return false;
                if (node != null && node.isCompoundNode() && screen.getGraph() != null) {
                    screen.getGraph().syncCompoundParameters(node);
                    screen.rebuildWidgets();
                    screen.markSummaryDirty();
                }
                return true;
            }

            // ---- Keeping the board in step after a change ----

            /** Copies a compound node's settings to its children. */
            private void syncCompound() {
                if (node.isCompoundNode() && screen.getGraph() != null) {
                    screen.getGraph().syncCompoundParameters(node);
                    screen.rebuildWidgets();
                }
            }

            private void refresh() {
                targetWidget.invalidateCache();
                syncCompound();
                screen.markSummaryDirty();
            }

            /** The change, followed by refresh(). */
            private Runnable edit(Runnable change) {
                return () -> {
                    change.run();
                    refresh();
                };
            }

            /** Also copies the change to the other machines of a shared machine box. */
            private void syncSharedFrame() {
                if (screen.getGraph() == null) return;
                syncCompound();
                var frame = screen.getGraph().findFrameEnclosingNode(node);
                if (frame != null && frame.isSharedMachineFrame) {
                    frame.syncHardwareConfig(node, screen.getGraph());
                    screen.rebuildWidgets();
                }
            }

            // ---- Which parts apply ----

            static boolean isBoiler(CoreModelNode node) {
                if (node.isLiquidBoilerRecipe()) return true;
                var adapter = CoreMods.getAdapterForNode(node);
                return adapter != null && adapter.isBoilerRecipe(node);
            }

            static boolean isSteamNode(CoreModelNode node) {
                if (isBoiler(node)) return false;
                if (node.isMultiblock()) return CoreCatalogMultiblocks.isSteamMultiblock(node);
                return node.getSteamMode() != null && node.getSteamMode().isSteam();
            }

            private static boolean needsEnergyHatch(CoreModelNode node) {
                return !isSteamNode(node) && !isBoiler(node) && node.isMultiblock() && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node);
            }

            private static boolean showsTier(CoreModelNode node) {
                if (node.getTargetTier() == null || node.isModule() || isSteamNode(node) || isBoiler(node)) return false;
                return node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU
                        && !(node.isMultiblock() && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node));
            }

            private static boolean showsOverclock(CoreModelNode node) {
                if (node.getOverclockMode() == null || node.isModule()) return false;
                if (node.isGenerator() || isSteamNode(node) || isBoiler(node)) return false;
                return node.getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU;
            }

            // ---- The parts ----

            private Item iconItem() {
                if (node.getMachineIcon() == null) return null;
                Item item = ForgeRegistries.ITEMS.getValue(node.getMachineIcon());
                if (item == null || item == Items.AIR) {
                    var block = ForgeRegistries.BLOCKS.getValue(node.getMachineIcon());
                    if (block != null && block.asItem() != Items.AIR) item = block.asItem();
                }
                return item != null && item != Items.AIR ? item : null;
            }

            private Component count(Kit k, int x, int y, int w) {
                k.text(tr("inspector.count"), x, y, Theme.MUTED);
                int cy = y + 12;
                ClientGuiCard widget = targetWidget;
                k.button("-", x, cy, 16, 16, () -> ClientGuiCard.Interaction.adjustMachineCount(widget, screen, node, -1, CalcBoardClient.Safety.isShiftDown()));
                field(k, x + 18, cy, 56, 16, () -> editCount(k, x + 20));
                ClientGuiEditors.Count editor = widget.countEditor;
                String countStr = editor != null && editor.editor.isEditing ? editor.getDisplayText() : ClientGuiEditors.Count.formatCount(node.getMachineCount());
                k.g.drawCenteredString(k.font, countStr, x + 46, cy + 4, Theme.SELECTED);
                k.button("+", x + 76, cy, 16, 16, () -> ClientGuiCard.Interaction.adjustMachineCount(widget, screen, node, 1, CalcBoardClient.Safety.isShiftDown()));
                k.button("/2", x + 94, cy, 22, 16, () -> ClientGuiCard.Interaction.scaleMachineCount(widget, screen, node, 0.5));
                k.button("x2", x + 118, cy, 22, 16, () -> ClientGuiCard.Interaction.scaleMachineCount(widget, screen, node, 2.0));
                k.tab("⌖", x + 142, cy, 18, 16, node.isBaseNode, () -> ClientGuiCard.Interaction.handleTargetBaseToggle(screen, node));
                return null;
            }

            private void editCount(Kit k, int textX) {
                ClientGuiEditors.Count editor = targetWidget.countEditor;
                if (editor == null) return;
                if (!editor.editor.isEditing) editor.startEditing();
                else editor.onClick(k.font, k.mouseX, textX, CalcBoardClient.Safety.isShiftDown());
            }

            static int tierControlsHeight(CoreModelNode node) {
                if (node.getTargetTier() == null) return 0;
                int count = inspectorTiers(node).size();
                return count == 0 ? 0 : ((count + 3) / 4) * 20 - 4;
            }

            static List<CoreModelTypes.Voltage> inspectorTiers(CoreModelNode node) {
                if (CompatGregtechCombustion.isCombustionFamily(node)) {
                    return CompatGregtechCombustion.getAvailableCombustionTiers();
                }
                if (node.isTurbine()) {
                    if (!node.isMultiblock()) {
                        return List.of(CoreModelTypes.Voltage.LV, CoreModelTypes.Voltage.MV, CoreModelTypes.Voltage.HV);
                    }
                    CoreModelTypes.Voltage baseTier = CompatGregtechTurbines.getTurbineBaseTier(node);
                    return tierRange(node, (baseTier != null ? baseTier : CoreModelTypes.Voltage.EV).ordinal());
                }
                int minIdx = node.getRecipeTier() != null ? node.getRecipeTier().ordinal() : CoreModelTypes.Voltage.LV.ordinal();
                if (node.isGenerator() && node.isMultiblock()) {
                    minIdx = CoreModelTypes.Voltage.LV.ordinal();
                }
                var adapter = CoreMods.getAdapterForNode(node);
                if (node.isMultiblock()) {
                    minIdx = Math.max(minIdx, CoreModelTypes.Voltage.LV.ordinal());
                    if (adapter != null && adapter.isFusion(node)) {
                        var minFusion = adapter.getMinFusionVoltageTier(node);
                        if (minFusion != null) minIdx = Math.max(minIdx, minFusion.ordinal());
                    }
                }
                boolean isVanillaCooking = node.getRecipeCategoryId() != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.getRecipeCategoryId());
                if (adapter != null && !isVanillaCooking) {
                    CoreModelTypes.Voltage minWsTier = adapter.getMinimumWorkstationTier(node);
                    if (minWsTier != null) minIdx = Math.max(minIdx, minWsTier.ordinal());
                }
                return tierRange(node, minIdx);
            }

            /** Tiers from minIdx up to MAX, widened to include the node's current tier. */
            private static List<CoreModelTypes.Voltage> tierRange(CoreModelNode node, int minIdx) {
                int maxIdx = CoreModelTypes.Voltage.MAX.ordinal();
                if (node.getTargetTier() != null) {
                    minIdx = Math.min(minIdx, node.getTargetTier().ordinal());
                    maxIdx = Math.max(maxIdx, node.getTargetTier().ordinal());
                }
                List<CoreModelTypes.Voltage> list = new ArrayList<>();
                for (int i = minIdx; i <= maxIdx; i++) {
                    list.add(CoreModelTypes.Voltage.getByIndex(i));
                }
                return list;
            }

            private Component tier(Kit k, int x, int y, int w) {
                k.text(tr("inspector.tier"), x, y, Theme.MUTED);
                CoreModelTypes.Voltage currentTier = node.getTargetTier();
                // An energy hatch decides the tier, so the chips are locked.
                boolean locked = CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node);
                int i = tierGrid(k, inspectorTiers(node), x, y + 12, w, currentTier, locked ? null : this::applyTier);
                if (!locked || i < 0) return null;
                return Component.translatable("gui.gtcalcboard.inspector.tier_locked_by_energy_hatch", currentTier != null ? currentTier.name : "Unknown");
            }

            private void applyTier(CoreModelTypes.Voltage tier) {
                CoreModelTypes.Voltage oldTier;
                if (CompatGregtechCombustion.isCombustionFamily(node)) {
                    oldTier = node.getTargetTier();
                    if (!CompatGregtechCombustion.syncCombustionMachine(node, tier)) return;
                } else {
                    if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                        node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                    }
                    oldTier = node.getTargetTier();
                    node.setTargetTier(tier);
                    if (node.isLargeTurbine()) {
                        CompatGregtechTurbines.setRotorHolderTier(node, tier);
                    }
                    if (!node.isMultiblock()) {
                        var ws = CoreModelNodeLogic.Workstations.getWorkstationForTier(node, tier);
                        if (ws != null) node.setMachineIcon(ws);
                    }
                    CompatGregtechTurbines.syncTurbineMachineIcon(node);
                }
                screen.recordCommand(CoreHistoryCommands.ModifyProperty.targetTier(node.id, oldTier, tier));
                syncSharedFrame();
                targetWidget.invalidateCache();
                screen.markSummaryDirty();
            }

            private Component energyHatch(Kit k, int x, int y, int w) {
                k.text("⚡ " + tr("inspector.energy_hatch"), x, y, Theme.MUTED);
                CompatGregtechAddons.EnergyHatch hatch = primaryEnergyHatch(node);
                String banner = tr("inspector.hatch_missing");
                if (hatch != null) {
                    long capacity = CompatGregtechHatches.EnergyCalculator.getMaxEUtCapacity(node);
                    long count = node.getAddons().stream().filter(a -> a instanceof CompatGregtechAddons.EnergyHatch).count();
                    banner = String.format(Locale.ROOT, "⚡ %s%s %dA (%,d EU/t)", count > 1 ? count + "x " : "", hatch.tier.name, hatch.amperage, capacity);
                }
                int color = hatch != null ? Theme.INPUT : Theme.PROBLEM;
                k.box(x, y + 12, w, 20, Theme.CARD, color);
                k.text(k.font.plainSubstrByWidth(banner, w - 8), x + 6, y + 18, color);

                List<CoreModelTypes.Voltage> tiers = inspectorTiers(node);
                CoreModelTypes.Voltage current = hatch != null ? hatch.tier : null;
                int i = tierGrid(k, tiers, x, y + 36, w, current, t -> {
                    if (t != current && CompatGregtechHatches.EnergyHatches.installDefaultEnergyHatch(node, t)) {
                        targetWidget.invalidateCache();
                        screen.markSummaryDirty();
                        syncSharedFrame();
                    }
                });
                if (i < 0) return null;
                CoreModelTypes.Voltage t = tiers.get(i);
                return Component.translatable("gui.gtcalcboard.inspector.hatch_install_tooltip", t.name, 2, (long) t.voltage * 2L);
            }

            private static CompatGregtechAddons.EnergyHatch primaryEnergyHatch(CoreModelNode node) {
                CompatGregtechAddons.EnergyHatch primary = null;
                for (CoreCatalogAddon addon : node.getAddons()) {
                    if (addon instanceof CompatGregtechAddons.EnergyHatch hatch && (primary == null || hatch.tier.ordinal() > primary.tier.ordinal())) {
                        primary = hatch;
                    }
                }
                return primary;
            }

            private Component overclock(Kit k, int x, int y, int w) {
                k.text(tr("inspector.overclock"), x, y, Theme.MUTED);
                wideButton(k, x, y + 12, w, 16, node.getOverclockMode().displayName, null, "▼", () -> {
                    var curMode = node.getOverclockMode();
                    var vals = CoreModelTypes.Overclock.values();
                    var nextMode = vals[(curMode.ordinal() + 1) % vals.length];
                    node.setOverclockMode(nextMode);
                    targetWidget.invalidateCache();
                    syncSharedFrame();
                    screen.recordCommand(CoreHistoryCommands.ModifyProperty.overclockMode(node.id, curMode, nextMode));
                    screen.markSummaryDirty();
                });
                return null;
            }

            private Component steamMode(Kit k, int x, int y, int w) {
                k.text("♨ " + tr("inspector.steam_mode"), x, y, Theme.MUTED);
                int btnW = (w - 4) / 2;
                CoreModelTypes.SteamMode curMode = node.getSteamMode() != null && node.getSteamMode().isSteam() ? node.getSteamMode() : CoreModelTypes.SteamMode.HIGH_PRESSURE;
                for (int i = 0; i < STEAM_MODES.length; i++) {
                    CoreModelTypes.SteamMode mode = STEAM_MODES[i];
                    k.tab(mode.displayName, x + i * (btnW + 4), y + 12, btnW, 18, curMode == mode, edit(() -> node.setSteamMode(mode)));
                }

                field(k, x, y + 34, w, 18, null);
                double ratePerTick = node.isMultiblock() || CoreCatalogMultiblocks.isSteamMultiblock(node.getMachineIcon())
                        ? CoreCatalogMultiblocks.getSteamMultiblockConsumption(node.getMachineIcon(), curMode)
                        : (node.getBaseEUt() > 0 ? node.getBaseEUt() : 4.0) * 2.0;
                String flowText = tr("inspector.steam_flow", String.format(Locale.ROOT, "%.1f", ratePerTick), String.format(Locale.ROOT, "%,.0f", ratePerTick * 20.0));
                k.g.drawCenteredString(k.font, flowText, x + w / 2, y + 39, Theme.SELECTED);
                return null;
            }

            private Component boiler(Kit k, int x, int y, int w) {
                k.text("♨ " + tr("inspector.boiler_control"), x, y, Theme.MUTED);
                ClientGuiCard widget = targetWidget;
                wideButton(k, x, y + 12, w, 20, CoreModelTypes.BoilerTier.getBoilerTier(node).displayName, null, "»",
                        () -> ClientGuiCard.TierChange.changeTier(widget, node, screen, 1));
                int cur = node.getBoilerThrottle();
                k.text(tr("inspector.boiler_throttle", cur), x, y + 36, Theme.MUTED);
                int cw = (w - 12) / 4;
                for (int i = 0; i < THROTTLE_PRESETS.length; i++) {
                    int pct = THROTTLE_PRESETS[i];
                    k.tab(pct + "%", x + i * (cw + 4), y + 48, cw, 16, pct == cur, edit(() -> node.setBoilerThrottle(pct)));
                }
                return null;
            }

            /** Bacterial Hydrocarbon Harvester colony stats. */
            private Component bacteria(Kit k, int x, int y, int w) {
                k.text("✦ " + tr("bacteria_stats.title"), x, y, Theme.MODULE);
                int p = CompatStarTech.Bacteria.getProduction(node);
                int m = CompatStarTech.Bacteria.getMetabolism(node);
                stepper(k, "P", p, true, x, y + 12, d -> setBacteria(p + d, m));
                stepper(k, "M", m, false, x, y + 30, d -> setBacteria(p, m + d));
                int btnW = (w - 6) / 3;
                for (int i = 0; i < 3; i++) {
                    int[] preset = BACTERIA_PRESETS[i];
                    k.button(BACTERIA_LABELS[i], x + i * (btnW + 3), y + 48, btnW, 14, () -> setBacteria(preset[0], preset[1]));
                }
                return null;
            }

            private static void stepper(Kit k, String label, int val, boolean highIsGood, int x, int y, IntConsumer change) {
                k.text(label + ":", x, y + 2, Theme.MUTED);
                k.button("-", x + 16, y, 14, 12, () -> change.accept(-1));
                k.text(String.valueOf(val), x + 32, y + 2, Theme.SELECTED);
                k.button("+", x + 40, y, 14, 12, () -> change.accept(1));
                k.text(ClientDialogMachineViews.Bacteria.formatStatBar(val, highIsGood), x + 58, y + 2, Theme.TEXT);
            }

            private void setBacteria(int production, int metabolism) {
                CompatStarTech.Bacteria.setProduction(node, production);
                CompatStarTech.Bacteria.setMetabolism(node, metabolism);
                node.syncProjectedPorts();
                refresh();
            }

            /** Star Technology Hellforge crucible heating fluid and infernal parallels. */
            private Component hellForge(Kit k, int x, int y, int w) {
                CompatStarTech.HellForge.ensureDefaultHeat(node);
                k.text("🔥 " + tr("hellforge.crucible_heat"), x, y, Theme.OUTPUT);

                int curTemp = CompatStarTech.HellForge.getOperatingTemperature(node);
                int reqTemp = CompatStarTech.HellForge.getRequiredTemperature(node);
                var fluid = CompatStarTech.HellForge.getSelectedFluid(node);
                boolean deficit = reqTemp > 0 && curTemp < reqTemp;

                int rowY = y + 12;
                k.button("-", x, rowY, 16, 14, edit(() -> CompatStarTech.HellForge.cycleTemperature(node, -1)));
                // Clicking the temperature resets it to the minimum the recipe needs.
                boolean hov = k.hit(x + 19, rowY, 68, 14, edit(() -> CompatStarTech.HellForge.setOperatingTemperature(node,
                        CompatStarTech.HellForge.getFluidForTemperature(CompatStarTech.HellForge.getRequiredTemperature(node)).maxTempMK)));
                k.box(x + 19, rowY, 68, 14, hov ? Theme.CARD_LINE : Theme.CARD, deficit ? Theme.PROBLEM : hov ? Theme.HOVER_LINE : Theme.OUTPUT);
                k.g.drawCenteredString(k.font, String.format(Locale.ROOT, "%,d MK", curTemp), x + 53, rowY + 3, deficit ? Theme.PROBLEM : Theme.OUTPUT);
                k.button("+", x + 90, rowY, 16, 14, edit(() -> CompatStarTech.HellForge.cycleTemperature(node, 1)));

                if (deficit) k.text(String.format(Locale.ROOT, "⚠ <%,d", reqTemp), x + 110, rowY + 3, Theme.PROBLEM);
                else k.text(String.format(Locale.ROOT, "⚡ %dx", CompatStarTech.HellForge.computeInfernalParallel(node)), x + 110, rowY + 3, Theme.POWER);
                k.text(k.font.plainSubstrByWidth(fluid.formulaSymbol + " " + fluid.getDisplayName(), w), x, y + 30, Theme.OUTPUT);
                return null;
            }

            private Component subPage(Kit k, int x, int y, int w) {
                k.text(tr("inspector.subpage_module"), x, y, Theme.MUTED);
                field(k, x, y + 12, w, 20, null);
                var subPage = node.getDedicatedSubPage();
                String path = subPage != null ? subPage.name : (node.getSubPageId().isEmpty() ? "/" : node.getSubPageId());
                k.text("📁 " + k.font.plainSubstrByWidth(path, w - 20), x + 6, y + 18, Theme.TEXT);

                k.button(tr("inspector.open_subpage"), x, y + 36, w, 22, node.getSubPageId().isEmpty() ? null : () -> screen.openModuleSubPage(node));

                field(k, x, y + 62, w, 20, null);
                String pinsLabel = tr("inspector.module_pins", node.getInputPinNodeIds().size(), node.getOutputPinNodeIds().size());
                k.g.drawCenteredString(k.font, pinsLabel, x + w / 2, y + 68, Theme.MUTED);
                return null;
            }

            private Component machineConfig(Kit k, int x, int y, int w) {
                wideButton(k, x, y, w, 36, "⚙ " + tr("inspector.machine_config"), tr(node.isMultiblock() ? "inspector.multiblock" : "inspector.singleblock"), "»", () -> {
                    targetWidget.commitCountEdit();
                    screen.dialogManager.openMachineConfigDialog(node);
                });
                return null;
            }

            private Component stats(Kit k, int x, int y, int w) {
                field(k, x, y, w, 48, null);
                double power = node.role.getSingleMachinePower();
                statRow(k, x, y + 6, w, tr("inspector.single_power"), formatPower(power), powerColor(power));
                double totalPower = node.role.getTotalPower();
                statRow(k, x, y + 20, w, tr("inspector.total_power"), formatPower(totalPower), powerColor(totalPower));
                statRow(k, x, y + 34, w, tr("inspector.duration"), String.format(Locale.ROOT, "%.2f s", node.role.getEffectiveDurationSeconds()), Theme.TEXT);
                return null;
            }

            private static int powerColor(double power) {
                return power > 0 ? Theme.POWER : (power < 0 ? Theme.OUTPUT : Theme.MUTED);
            }

            private String formatPower(double power) {
                CoreModelTypes.Energy type = node.getEnergyType();
                if (type == CoreModelTypes.Energy.NONE) return tr("energy_passive_stat");
                String unit = switch (type) {
                    case KINETIC_SU -> "SU";
                    case ELECTRIC_FE -> "FE/t";
                    default -> "EU/t";
                };
                if (power > 0 || node.isGenerator()) return String.format(Locale.ROOT, "+%,.0f %s", Math.abs(power), unit);
                return String.format(Locale.ROOT, "%,.0f %s", power, unit);
            }
        }
    }
}
