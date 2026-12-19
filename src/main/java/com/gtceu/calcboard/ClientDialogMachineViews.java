package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/**
 * Special lower-body views of the machine settings dialog. Each view owns a Kit: the dialog calls render, then sends
 * clicks to mouseClicked, which runs the part drawn under the mouse.
 */
public final class ClientDialogMachineViews {
    private ClientDialogMachineViews() {}

    /** Star Technology Bacterial Hydrocarbon Harvester: production and metabolism tiers. */
    public static class Bacteria {

        private static final int LEFT_W = 210;
        private record Preset(String key, Kit.Style style, int prod, int meta) {}

        private static final Preset[] PRESETS = {
                new Preset("gui.gtcalcboard.bacteria_stats.preset_perfect", Kit.Style.PRIMARY, 5, 1),
                new Preset("gui.gtcalcboard.bacteria_stats.preset_default", Kit.Style.NORMAL, 5, 5),
                new Preset("gui.gtcalcboard.bacteria_stats.preset_initial", Kit.Style.DANGER, 1, 5),
        };

        private final Kit kit = new Kit();

        /** The dialog marks the summary dirty after each click, so this view needs nothing from it. */
        public Bacteria(ClientDialogMachine dialog) {}

        public void render(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            Kit k = kit.begin(g, mouseX, mouseY);
            k.panel(startX, startY, LEFT_W, height);
            k.text("✦ " + text("gui.gtcalcboard.bacteria_stats.title"), startX + 6, startY + 6, Theme.MODULE);

            int x = startX + 6;
            int w = LEFT_W - 12;
            int prod = CompatStarTech.Bacteria.getProduction(node);
            int meta = CompatStarTech.Bacteria.getMetabolism(node);

            statControl(k, "gui.gtcalcboard.bacteria_stats.production", prod, true, Theme.SELECTED, x, startY + 22, v -> setStats(node, v, meta));
            k.text(text("gui.gtcalcboard.bacteria_stats.production_desc", String.format(Locale.ROOT, "%,dx", prod)), x, startY + 50, Theme.MUTED);

            statControl(k, "gui.gtcalcboard.bacteria_stats.metabolism", meta, false, Theme.INPUT, x, startY + 64, v -> setStats(node, prod, v));
            String saving = meta == 1 ? "§a(-93.8%)" : (meta == 5 ? "§c(100%)" : "§e(2^" + meta + ")");
            String summary = String.format(Locale.ROOT, "%s: §e%d §7| %s: §a%,d mB %s",
                    text("gui.gtcalcboard.bacteria_stats.sugar"), 1 << meta,
                    text("gui.gtcalcboard.bacteria_stats.biomass"), 100L << meta, saving);
            k.text(font.plainSubstrByWidth(summary, w), x, startY + 92, Theme.MUTED);

            g.fill(x, startY + 112, startX + LEFT_W - 6, startY + 113, Theme.LINE);

            k.text("★ " + text("gui.gtcalcboard.bacteria_stats.presets"), x, startY + 118, Theme.SELECTED);
            for (int i = 0; i < PRESETS.length; i++) {
                Preset p = PRESETS[i];
                k.button(font.plainSubstrByWidth(text(p.key()), w - 4), x, startY + 130 + i * 17, w, 14, p.style(), () -> setStats(node, p.prod(), p.meta()));
            }

            renderPreview(k, node, startX + LEFT_W + 4, startY, width - LEFT_W - 4, height);
        }

        /** Title with a bar of filled squares, then [-] value / 5 [+]. */
        private static void statControl(Kit k, String titleKey, int stat, boolean highIsGood, int valueColor, int x, int y, IntConsumer set) {
            k.text(text(titleKey) + ": " + formatStatBar(stat, highIsGood), x, y, Theme.TEXT);
            k.button("-", x, y + 12, 20, 14, () -> set.accept(stat - 1));
            k.text(stat + " / 5", x + 30, y + 15, valueColor);
            k.button("+", x + 68, y + 12, 20, 14, () -> set.accept(stat + 1));
        }

        private static void renderPreview(Kit k, CoreModelNode node, int x, int y, int w, int h) {
            k.panel(x, y, w, h);
            k.text("▦ " + text("gui.gtcalcboard.bacteria_stats.preview_title"), x + 6, y + 6, Theme.INPUT);
            k.text("8.0s (160t) | ZPM 65.5k EU/t", x + 6, y + 18, Theme.MUTED);
            k.g.fill(x + 6, y + 29, x + w - 6, y + 30, Theme.LINE);
            int cy = stackList(k, "gui.gtcalcboard.bacteria_stats.inputs_header", Theme.INPUT, "§e", node.getProjectedInputs(), x, y + 34, w);
            k.g.fill(x + 6, cy + 2, x + w - 6, cy + 3, Theme.LINE);
            stackList(k, "gui.gtcalcboard.bacteria_stats.outputs_header", Theme.OUTPUT, "§a", node.getProjectedOutputs(), x, cy + 7, w);
        }

        /** A header and one line per stack; returns the y below the list. */
        private static int stackList(Kit k, String headerKey, int headerColor, String amountCode, List<CoreModelPorts.Projected> list, int x, int y, int w) {
            k.text("↳ " + text(headerKey) + ":", x + 6, y, headerColor);
            y += 12;
            for (CoreModelPorts.Projected p : list) {
                CoreModelRecipe.Stack s = p.stack();
                String line = String.format(Locale.ROOT, "  §7- §f%s: %s%,.0f%s", s.getDisplayName(), amountCode, s.amount, s.isFluid() ? " mB" : "x");
                k.text(k.font.plainSubstrByWidth(line, w - 12), x + 6, y, Theme.TEXT);
                y += 11;
            }
            return y;
        }

        public boolean mouseClicked(int startX, int startY, double mouseX, double mouseY, int button, CoreModelNode node) {
            return button == 0 && kit.click(mouseX, mouseY);
        }

        private static void setStats(CoreModelNode node, int prod, int meta) {
            CompatStarTech.Bacteria.setProduction(node, prod);
            CompatStarTech.Bacteria.setMetabolism(node, meta);
            node.syncProjectedPorts();
        }

        public static String formatStatBar(int stat, boolean highIsGood) {
            String codes = highIsGood ? "4ce2a" : "a2ec4";
            String color = stat >= 1 && stat <= 5 ? "§" + codes.charAt(stat - 1) : "§f";
            return color + "■".repeat(Math.max(0, stat)) + "□".repeat(Math.max(0, 5 - stat)) + "§r";
        }
    }

    /** GregTech Modular Combustion Frame: coolant, module slots and presets. */
    public static class Mcf {

        private static final int LEFT_W = 168;
        private static final String[][] COOLANTS = {
                {"none", "gui.gtcalcboard.mcf.coolant_none"},
                {"distilled_water", "gui.gtcalcboard.mcf.coolant_distilled"},
                {"deionized_water", "gui.gtcalcboard.mcf.coolant_deionized"},
        };

        private final ClientDialogMachine dialog;
        private final Kit kit = new Kit();
        private double scrollY = 0;
        /** The mouse button of the click being handled: right click steps module and fuel backwards. */
        private int button;

        public Mcf(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void render(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            Kit k = kit.begin(g, mouseX, mouseY);
            CompatGregtechMcf.SlotConfig cfg = CompatGregtechMcf.SlotConfig.readFromNode(node);
            renderLeftPanel(k, node, cfg.getActiveSlotCount(), startX, startY, height);
            int rightX = startX + LEFT_W + 4;
            int rightW = width - LEFT_W - 4;
            k.panel(rightX, startY, rightW, height);
            renderSlotRows(k, node, cfg, rightX, startY, rightW, height);
            // After the rows, so a half-hidden row under them cannot take their clicks
            k.button(text("gui.gtcalcboard.mcf.preset_8x_ucm"), rightX + 4, startY + 3, 86, 13, () -> edit(node, c -> c.fillAll(CompatGregtechMcf.ModuleType.UCM)));
            k.button(text("gui.gtcalcboard.mcf.preset_8x_scm"), rightX + 94, startY + 3, 86, 13, () -> edit(node, c -> c.fillAll(CompatGregtechMcf.ModuleType.SCM)));
            k.button(text("gui.gtcalcboard.mcf.preset_clear"), rightX + 184, startY + 3, 64, 13, () -> edit(node, CompatGregtechMcf.SlotConfig::clearAll));
            g.fill(rightX + 4, startY + 18, rightX + rightW - 4, startY + 19, Theme.LINE);
        }

        private static void renderLeftPanel(Kit k, CoreModelNode node, int activeModules, int startX, int startY, int height) {
            k.panel(startX, startY, LEFT_W, height);
            int x = startX + 4;
            int w = LEFT_W - 8;
            k.text("✦ " + text("gui.gtcalcboard.mcf.cooling_boost"), x, startY + 4, Theme.INPUT);

            String currentCoolant = CompatGregtechCombustion.getMCFCoolantType(node);
            for (int i = 0; i < COOLANTS.length; i++) {
                String id = COOLANTS[i][0];
                boolean selected = id.equalsIgnoreCase(currentCoolant);
                k.tab(k.font.plainSubstrByWidth((selected ? "● " : "○ ") + text(COOLANTS[i][1]), w - 4), x, startY + 16 + i * 15, w, 13, selected, () -> {
                    CompatGregtechCombustion.setMCFCoolantType(node, id);
                    CompatGregtechCombustion.syncCombustionInputs(node);
                });
            }

            String demandText = "none".equalsIgnoreCase(currentCoolant)
                    ? "0 B/hr"
                    : String.format(Locale.ROOT, "%,d B/hr (%.1f mB/s)", (long) activeModules * 500, CompatGregtechCombustion.getCentralCoolantDemandMbPerSec(node));
            k.text(k.font.plainSubstrByWidth(text("gui.gtcalcboard.mcf.coolant_demand", demandText), w), x, startY + 62, Theme.MUTED);

            k.g.fill(x, startY + 75, startX + LEFT_W - 4, startY + 76, Theme.LINE);

            double totalPower = CompatGregtechCombustion.computeMCFTotalPower(node);
            k.text("⚡ " + text("gui.gtcalcboard.mcf.net_generation", String.format(Locale.ROOT, "%,d EU/t", (long) totalPower)), x, startY + 79, Theme.SELECTED);
            k.text("↳ " + CompatGregtechCombustion.getLaserHatchRecommendation(totalPower).label(), x, startY + 91, Theme.MODULE);
            k.text(k.font.plainSubstrByWidth("▦ " + text("gui.gtcalcboard.mcf.bom_summary", String.valueOf(activeModules)), w), x, startY + 103, Theme.INPUT);

            int fy = startY + 115;
            for (Map.Entry<CompatGregtechMcf.Fuel, Double> entry : CompatGregtechCombustion.getMCFFuelDemandMbPerSec(node).entrySet()) {
                if (fy + 10 > startY + height) break;
                String fuelStr = String.format(Locale.ROOT, "§6⛽ %s: §e%.1f §7mB/t", entry.getKey().displayName, entry.getValue() / 20.0);
                k.text(k.font.plainSubstrByWidth(fuelStr, w), x, fy, Theme.TEXT);
                fy += 11;
            }
        }

        private void renderSlotRows(Kit k, CoreModelNode node, CompatGregtechMcf.SlotConfig cfg, int rightX, int startY, int rightW, int height) {
            int clipTop = startY + 20;
            int clipBottom = startY + height - 2;
            dialog.enableScaledScissor(k.g, rightX + 2, clipTop, rightX + rightW - 2, clipBottom);
            int typeX = rightX + 38;
            int fuelX = typeX + 71;
            int oxX = fuelX + 97;
            int oxW = rightW - (oxX - rightX) - 6;

            for (int i = 0; i < CompatGregtechMcf.SlotConfig.MAX_SLOTS; i++) {
                CompatGregtechMcf.Slot slot = cfg.getSlot(i);
                int rowY = clipTop + i * 14 - (int) scrollY;
                if (rowY + 13 < clipTop || rowY > clipBottom) continue;
                int idx = i;
                boolean boosted = slot.oxidizerBoosted;

                k.g.fill(rightX + 4, rowY, rightX + rightW - 4, rowY + 13, slot.enabled ? Theme.CARD : Theme.PANEL);
                k.checkbox("#" + (i + 1), rightX + 2, rowY, 34, 13, slot.enabled, () -> edit(node, c -> c.getSlot(idx).enabled = !c.getSlot(idx).enabled));
                k.button(k.font.plainSubstrByWidth(slot.moduleType.displayName, 66), typeX, rowY + 1, 68, 11,
                        () -> editSlot(node, idx, s -> s.setModuleType(button == 1 ? previous(s.moduleType) : s.moduleType.next())));
                boolean fuelHover = k.button(k.font.plainSubstrByWidth(slot.fuel.displayName, 92), fuelX, rowY + 1, 94, 11,
                        () -> editSlot(node, idx, s -> s.setFuel(s.moduleType.stepFuel(s.fuel, button == 1 ? -1 : 1))));
                k.tab(k.font.plainSubstrByWidth((boosted ? "⚡ Ox " + slot.moduleType.boostAmps : "○ Ox " + slot.moduleType.baseAmps) + "A", oxW - 2), oxX, rowY + 1, oxW, 11, boosted,
                        () -> editSlot(node, idx, s -> s.oxidizerBoosted = !s.oxidizerBoosted));

                if (slot.enabled && fuelHover) {
                    double demandPerTick = ((double) slot.moduleType.tier.voltage * (boosted ? 2.0 : 1.0)) / slot.fuel.energyPerMb;
                    dialog.deferredTooltip = List.of(
                            Component.literal("§6" + slot.fuel.displayName),
                            Component.literal(String.format(Locale.ROOT, "§7Demand: §e%.2f §7mB/t (§e%.1f §7mB/s)", demandPerTick, demandPerTick * 20.0)));
                }
            }
            k.g.disableScissor();
        }

        public boolean mouseClicked(int startX, int startY, int width, int height, double mX, double mY, int button, CoreModelNode node) {
            this.button = button;
            return kit.click(mX, mY);
        }

        private static void edit(CoreModelNode node, Consumer<CompatGregtechMcf.SlotConfig> change) {
            CompatGregtechMcf.SlotConfig cfg = CompatGregtechMcf.SlotConfig.readFromNode(node);
            change.accept(cfg);
            cfg.saveToNode(node);
            CompatGregtechCombustion.syncCombustionInputs(node);
        }

        /** Changes one slot and switches it on. */
        private static void editSlot(CoreModelNode node, int i, Consumer<CompatGregtechMcf.Slot> change) {
            edit(node, c -> {
                change.accept(c.getSlot(i));
                c.getSlot(i).enabled = true;
            });
        }

        private static CompatGregtechMcf.ModuleType previous(CompatGregtechMcf.ModuleType current) {
            CompatGregtechMcf.ModuleType[] vals = CompatGregtechMcf.ModuleType.values();
            return vals[(current.ordinal() - 1 + vals.length) % vals.length];
        }

        public boolean mouseScrolled(double mX, double mY, double delta, int startX, int startY, int width, int height) {
            int rightX = startX + LEFT_W + 4;
            if (!ClientDialog.inside(mX, mY, rightX, startY + 20, width - LEFT_W - 4, height - 20)) return false;
            double maxScroll = Math.max(0, CompatGregtechMcf.SlotConfig.MAX_SLOTS * 14 - (height - 22));
            scrollY = Math.max(0, Math.min(maxScroll, scrollY - delta * 14.0));
            return true;
        }
    }

    /** Manual override of recipe duration, base EU/t and ingredient amounts. */
    public static class RecipeOverride {

        private static final int DUR_BOX_W = 34;
        private static final int PWR_BOX_W = 36;
        private static final int GEN_W = 44;
        private static final int AMT_BOX_W = 42;
        private static final int RESET_W = 104;

        /** A small labelled button in a row, 2 apart from the one before. */
        private record Btn(String label, int w, Runnable action) {}

        private final ClientDialogMachine dialog;
        private final Kit kit = new Kit();
        private CoreModelNode node;

        private final EditBox durationBox;
        private final EditBox powerBox;
        private final EditBox amountBox;
        private final EditBox[] boxes;

        private boolean isInputSelected = true;
        private int selectedIngredientIndex = 0;
        private int inputScroll = 0;
        private int outputScroll = 0;
        private boolean isSyncing = false;

        private final Btn[] durationButtons = {
                new Btn("-20t", 24, () -> setDuration(Math.max(1.0, node.getBaseDurationTicks() - 20.0))),
                new Btn("+20t", 24, () -> setDuration(Math.max(1.0, node.getBaseDurationTicks() + 20.0))),
                new Btn("1s", 18, () -> setDuration(20.0)),
                new Btn("5s", 18, () -> setDuration(100.0)),
        };
        private final Btn[] powerButtons = {
                new Btn("0", 14, () -> setPower(0.0)),
                new Btn("32", 18, () -> setPower(32.0)),
                new Btn("128", 22, () -> setPower(128.0)),
                new Btn("512", 22, () -> setPower(512.0)),
        };
        private final Btn[] amountButtons = {
                new Btn("-1", 16, () -> stepAmount(isInputSelected, selectedIngredientIndex, -1.0)),
                new Btn("+1", 16, () -> stepAmount(isInputSelected, selectedIngredientIndex, 1.0)),
                new Btn("/2", 16, () -> scaleSelectedAmount(0.5)),
                new Btn("x2", 16, () -> scaleSelectedAmount(2.0)),
        };

        public RecipeOverride(ClientDialogMachine dialog) {
            this.dialog = dialog;
            Font font = Minecraft.getInstance().font;
            this.durationBox = numberBox(font, DUR_BOX_W, 8, "gui.gtcalcboard.config.override.duration", false, val -> node.overrideDurationTicks(val));
            this.powerBox = numberBox(font, PWR_BOX_W, 10, "gui.gtcalcboard.config.override.power", true, val -> node.overrideBaseEUt(val, node.isGenerator()));
            this.amountBox = numberBox(font, AMT_BOX_W, 10, "gui.gtcalcboard.config.override.amount", false, val -> {
                if (selectedIngredientIndex >= 0 && !isSelectedAuxiliary()) overrideAmount(isInputSelected, selectedIngredientIndex, val);
            });
            this.boxes = new EditBox[] {durationBox, powerBox, amountBox};
        }

        /** A number box that applies what is typed, if it is a number above zero (or zero itself when allowed). */
        private EditBox numberBox(Font font, int w, int maxLength, String key, boolean allowZero, java.util.function.DoubleConsumer onValue) {
            EditBox box = new EditBox(font, 0, 0, w, 14, Component.translatable(key));
            box.setMaxLength(maxLength);
            box.setResponder(typed -> {
                if (isSyncing) return;
                try {
                    double val = Double.parseDouble(typed.trim());
                    if (!(val > 0.0 || (allowZero && val == 0.0))) return;
                    onValue.accept(val);
                    notifyGraphChanged();
                } catch (NumberFormatException ignored) {}
            });
            return box;
        }

        public void init(CoreModelNode node) {
            this.node = node;
            inputScroll = outputScroll = 0;
            for (EditBox box : boxes) box.setFocused(false);
            selectDefaultIngredient();
            syncBoxesFromNode();
        }

        private void selectDefaultIngredient() {
            isInputSelected = !node.inputs.isEmpty();
            selectedIngredientIndex = node.inputs.isEmpty() && node.outputs.isEmpty() ? -1 : 0;
        }

        private void syncBoxesFromNode() {
            setQuietly(durationBox, formatNumber(node.getBaseDurationTicks()));
            setQuietly(powerBox, formatNumber(node.getBaseEUt()));
            syncAmountBox();
        }

        private void syncAmountBox() {
            CoreModelRecipe.Stack stack = getSelectedStack();
            setQuietly(amountBox, stack != null && !isSelectedAuxiliary() ? formatNumber(stack.amount) : "");
        }

        /** Sets a box without firing its responder. */
        private void setQuietly(EditBox box, String value) {
            isSyncing = true;
            box.setValue(value);
            isSyncing = false;
        }

        private CoreModelRecipe.Stack getSelectedStack() {
            List<CoreModelRecipe.Stack> list = isInputSelected ? node.inputs : node.outputs;
            return selectedIngredientIndex >= 0 && selectedIngredientIndex < list.size() ? list.get(selectedIngredientIndex) : null;
        }

        private boolean isAux(boolean isInput, int idx) {
            return isInput ? node.isAuxiliaryInputPort(idx) : node.isAuxiliaryOutputPort(idx);
        }

        private boolean isSelectedAuxiliary() {
            return selectedIngredientIndex >= 0 && isAux(isInputSelected, selectedIngredientIndex);
        }

        private void overrideAmount(boolean isInput, int idx, double amount) {
            if (isInput) node.overrideInputAmount(idx, amount);
            else node.overrideOutputAmount(idx, amount);
        }

        private void notifyGraphChanged() {
            dialog.parent.markSummaryDirty();
        }

        /** Moves a box to its place and draws it. */
        private static void placeBox(Kit k, EditBox box, int x, int y, int w) {
            box.setX(x);
            box.setY(y);
            box.setWidth(w);
            box.render(k.g, k.mouseX, k.mouseY, 0);
        }

        private static void buttons(Kit k, Btn[] btns, int x, int y) {
            for (Btn b : btns) {
                k.button(b.label(), x, y, b.w(), 14, b.action());
                x += b.w() + 2;
            }
        }

        public void render(GuiGraphics g, Font font, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            Kit k = kit.begin(g, mouseX, mouseY);
            renderHeaderControls(k, startX, startY, width);
            int colW = (width - 8) / 2;
            renderIngredientList(k, startX, startY + 24, colW, true);
            renderIngredientList(k, startX + colW + 8, startY + 24, colW, false);
            renderBottomBar(k, startX, startY + height - 26, width);
        }

        private void renderHeaderControls(Kit k, int startX, int startY, int width) {
            int by = startY + 2;
            int ty = startY + 4;

            String durLabel = "⏱ " + text("gui.gtcalcboard.config.override.duration");
            String secStr = String.format(Locale.ROOT, "%.2fs", node.getBaseDurationTicks() / 20.0);
            k.text(durLabel, startX + 4, ty, Theme.TEXT);
            int durBoxX = startX + 8 + k.font.width(durLabel);
            placeBox(k, durationBox, durBoxX, by, DUR_BOX_W);
            int secX = durBoxX + DUR_BOX_W + 4;
            k.text(secStr, secX, ty, Theme.MUTED);
            buttons(k, durationButtons, secX + k.font.width(secStr) + 6, by);

            String pwrLabel = "⚡ " + text("gui.gtcalcboard.config.override.power");
            int pwrX = startX + (width - 8) / 2 + 8;
            k.text(pwrLabel, pwrX, ty, Theme.SELECTED);
            int pwrBoxX = pwrX + 6 + k.font.width(pwrLabel);
            placeBox(k, powerBox, pwrBoxX, by, PWR_BOX_W);

            int genX = pwrBoxX + PWR_BOX_W + 4;
            boolean isGen = node.isGenerator();
            k.tab(k.font.plainSubstrByWidth(text(isGen ? "gui.gtcalcboard.config.override.generator" : "gui.gtcalcboard.config.override.consumer"), GEN_W - 4), genX, by, GEN_W, 14, isGen, () -> {
                node.overrideBaseEUt(node.getBaseEUt(), !node.isGenerator());
                notifyGraphChanged();
            });

            buttons(k, powerButtons, genX + GEN_W + 4, by);
        }

        private void renderIngredientList(Kit k, int x, int y, int width, boolean isInput) {
            String title = isInput ? "⬇ " + text("gui.gtcalcboard.config.override.inputs") : "⬆ " + text("gui.gtcalcboard.config.override.outputs");
            k.text(title, x + 2, y + 2, isInput ? Theme.INPUT : Theme.OUTPUT);

            List<CoreModelRecipe.Stack> list = isInput ? node.inputs : node.outputs;
            if (list.isEmpty()) {
                k.text(text(isInput ? "gui.gtcalcboard.config.override.no_inputs" : "gui.gtcalcboard.config.override.no_outputs"), x + 4, y + 18, Theme.FAINT);
                return;
            }
            int scroll = isInput ? inputScroll : outputScroll;
            for (int idx = scroll; idx < Math.min(list.size(), scroll + 3); idx++) {
                int index = idx;
                int ry = y + 14 + (idx - scroll) * 19;
                CoreModelRecipe.Stack stack = list.get(idx);
                boolean isAux = isAux(isInput, idx);

                boolean hover = k.row(x, ry, width, 18, isInputSelected == isInput && selectedIngredientIndex == idx, () -> select(isInput, index));
                k.g.renderOutline(x, ry, width, 18, Theme.CARD_LINE);
                ClientRender.Ingredients.render(k.g, stack, x + 1, ry + 1);
                k.text(k.font.plainSubstrByWidth(stack.getDisplayName(), width - 96), x + 20, ry + 5, Theme.TEXT);
                k.text(stack.isFluid() ? String.format(Locale.ROOT, "%.0fmB", stack.amount) : formatNumber(stack.amount) + "x", x + width - 72, ry + 5, Theme.INPUT);

                if (isAux) {
                    k.box(x + width - 36, ry + 2, 32, 14, Theme.SLOT, Theme.SLOT_LINE);
                    k.g.drawCenteredString(k.font, "Auto", x + width - 20, ry + 5, Theme.FAINT);
                } else {
                    k.button("-", x + width - 36, ry + 2, 14, 14, () -> stepAmount(isInput, index, -1.0));
                    k.button("+", x + width - 18, ry + 2, 14, 14, () -> stepAmount(isInput, index, 1.0));
                }

                if (hover && k.mouseX <= x + width - 40) {
                    List<Component> tooltip = new ArrayList<>(List.of(
                            Component.literal("§f" + stack.getDisplayName()),
                            Component.literal("§7ID: §8" + (stack.id != null ? stack.id.toString() : "unknown")),
                            Component.literal("§bAmount: §f" + formatNumber(stack.amount) + (stack.isFluid() ? " mB" : ""))));
                    if (isAux) tooltip.add(Component.literal("§e⚠ ").append(Component.translatable("gui.gtcalcboard.config.override.auxiliary_tooltip")));
                    dialog.deferredTooltip = tooltip;
                }
            }
        }

        private void renderBottomBar(Kit k, int startX, int y, int width) {
            CoreModelRecipe.Stack selected = getSelectedStack();
            boolean editable = selected != null && !isSelectedAuxiliary();
            amountBox.setVisible(editable);

            if (selected != null) {
                ClientRender.Ingredients.render(k.g, selected, startX + 4, y + 2);
                if (editable) {
                    String prefix = text("gui.gtcalcboard.config.override.amount");
                    k.text(prefix, startX + 24, y + 6, Theme.TEXT);
                    int amtBoxX = startX + 30 + k.font.width(prefix);
                    placeBox(k, amountBox, amtBoxX, y + 3, AMT_BOX_W);
                    buttons(k, amountButtons, amtBoxX + AMT_BOX_W + 6, y + 3);
                } else {
                    k.text("⚙ " + text("gui.gtcalcboard.config.override.auxiliary_notice"), startX + 24, y + 6, Theme.MUTED);
                }
            }

            boolean overridden = node.isManualOverride();
            int resetX = startX + width - RESET_W - 2;
            String reset = text("gui.gtcalcboard.config.override.reset");
            if (k.button(k.font.plainSubstrByWidth(reset, RESET_W - 6), resetX, y + 2, RESET_W, 16, overridden ? Kit.Style.DANGER : Kit.Style.NORMAL, this::resetRecipe)) {
                dialog.deferredTooltip = List.of(
                        Component.literal("§c↺ " + reset),
                        Component.translatable("gui.gtcalcboard.config.override.reset_tooltip"));
            }
            if (overridden && resetX - 140 > startX + 220) {
                k.text(text("gui.gtcalcboard.config.override.active_status"), resetX - 140, y + 6, Theme.INPUT);
            }
        }

        /** Edit boxes take the click first and keep focus only when hit; everything else is a Kit part. */
        public boolean mouseClicked(double mX, double mY, int startX, int startY, int width, int height) {
            boolean onBox = false;
            for (EditBox box : boxes) {
                boolean hit = box.mouseClicked(mX, mY, 0);
                box.setFocused(hit);
                onBox |= hit;
            }
            return onBox || kit.click(mX, mY);
        }

        private void resetRecipe() {
            if (!node.resetToOriginalRecipe()) return;
            selectDefaultIngredient();
            syncBoxesFromNode();
            notifyGraphChanged();
        }

        private void setDuration(double ticks) {
            node.overrideDurationTicks(ticks);
            setQuietly(durationBox, formatNumber(ticks));
            notifyGraphChanged();
        }

        private void setPower(double eut) {
            node.overrideBaseEUt(eut, node.isGenerator());
            setQuietly(powerBox, formatNumber(eut));
            notifyGraphChanged();
        }

        private void select(boolean isInput, int idx) {
            isInputSelected = isInput;
            selectedIngredientIndex = idx;
            syncAmountBox();
        }

        /** +/- one item, or 100 mB for fluids; also selects that ingredient. Only offered for non-auxiliary stacks. */
        private void stepAmount(boolean isInput, int idx, double step) {
            CoreModelRecipe.Stack stack = (isInput ? node.inputs : node.outputs).get(idx);
            double delta = stack.isFluid() ? step * 100.0 : step;
            overrideAmount(isInput, idx, Math.max(stack.isFluid() ? 1.0 : 0.01, stack.amount + delta));
            select(isInput, idx);
            notifyGraphChanged();
        }

        private void scaleSelectedAmount(double factor) {
            overrideAmount(isInputSelected, selectedIngredientIndex, Math.max(0.0001, getSelectedStack().amount * factor));
            syncAmountBox();
            notifyGraphChanged();
        }

        public boolean mouseScrolled(double mouseX, double mouseY, double delta, int startX, int startY, int width) {
            int colW = (width - 8) / 2;
            int step = (int) Math.signum(delta);
            if (ClientDialog.inside(mouseX, mouseY, startX, startY + 24, colW, 64)) {
                inputScroll = Math.max(0, Math.min(node.inputs.size() - 3, inputScroll - step));
            } else if (ClientDialog.inside(mouseX, mouseY, startX + colW + 8, startY + 24, width - colW - 8, 64)) {
                outputScroll = Math.max(0, Math.min(node.outputs.size() - 3, outputScroll - step));
            } else {
                return false;
            }
            return true;
        }

        private EditBox focusedBox() {
            for (EditBox box : boxes) if (box.isFocused()) return box;
            return null;
        }

        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            EditBox box = focusedBox();
            return box != null && box.keyPressed(keyCode, scanCode, modifiers);
        }

        public boolean charTyped(char codePoint, int modifiers) {
            EditBox box = focusedBox();
            return box != null && box.charTyped(codePoint, modifiers);
        }

        private static String formatNumber(double val) {
            return String.format(Locale.ROOT, val == Math.floor(val) ? "%.0f" : "%.2f", val);
        }
    }

    /** Star Technology threading helixes: helix counts on the left, stat allocation on the right. */
    public static class ThreadingHelix {

        private static final int LEFT_W = 212;
        private static final int PANEL_GAP = 6;
        private static final int ROW_HEIGHT = 28;

        /** One tab per helix family, in Category order; label key threading.tab.NAME, tooltip key threading.cat.NAME. */
        private static final String[] TAB_ICONS = {"⚛", "⚡", "⚙", "~"};
        private static final CoreModelTypes.ThreadingHelix.Category[] TABS = CoreModelTypes.ThreadingHelix.Category.values();

        /** A helix stat: icon, name key, value. */
        private record HelixStat(String icon, String key, ToIntFunction<CoreModelTypes.ThreadingHelix> value) {}

        private static final HelixStat[] HELIX_STATS = {
                new HelixStat("§b⚛", "gui.gtcalcboard.threading.stat.gen", t -> t.general),
                new HelixStat("§a⚡", "gui.gtcalcboard.threading.stat.spd", t -> t.speed),
                new HelixStat("§e★", "gui.gtcalcboard.threading.stat.eff", t -> t.efficiency),
                new HelixStat("§c⚙", "gui.gtcalcboard.threading.stat.par", t -> t.parallels),
                new HelixStat("§9~", "gui.gtcalcboard.threading.stat.thrd", t -> t.threading),
        };

        /** A stat that general points can be assigned to. */
        private record Allocation(String labelKey, Function<CompatStarTech.ThreadingConfig, String> effect,
                                  ToIntFunction<CompatStarTech.ThreadingConfig> get, ObjIntConsumer<CompatStarTech.ThreadingConfig> set) {}

        private static final Allocation[] ALLOCATIONS = {
                new Allocation("gui.gtcalcboard.threading.stat.velocitas",
                        c -> text("gui.gtcalcboard.threading.effect.speed", c.calculateDurationMultiplier(), 1.0 / Math.max(0.001, c.calculateDurationMultiplier())),
                        c -> c.assignedSpeed, CompatStarTech.ThreadingConfig::setAssignedSpeed),
                new Allocation("gui.gtcalcboard.threading.stat.efficienta",
                        c -> text("gui.gtcalcboard.threading.effect.efficiency", c.calculateEnergyMultiplier(), c.calculateEnergyMultiplier() * 100.0),
                        c -> c.assignedEfficiency, CompatStarTech.ThreadingConfig::setAssignedEfficiency),
                new Allocation("gui.gtcalcboard.threading.stat.parallelismus",
                        c -> text("gui.gtcalcboard.threading.effect.parallels", c.getEffectiveParallels(), (Math.sqrt(c.getEffectiveParallels()) - 1.0) * 100.0),
                        c -> c.assignedParallels, CompatStarTech.ThreadingConfig::setAssignedParallels),
                new Allocation("gui.gtcalcboard.threading.stat.filum",
                        c -> text("gui.gtcalcboard.threading.effect.threads", c.getEffectiveThreads()),
                        c -> c.assignedThreading, CompatStarTech.ThreadingConfig::setAssignedThreading),
        };
        private static final int[] ALLOC_STEPS = {-10, -1, 1, 10};
        private static final int[] ALLOC_W = {16, 14, 14, 20};

        /** Bottom buttons (threading.btn.NAME): reset, then put all free points into speed, efficiency or parallels. */
        private static final String[] ACTIONS = {"reset", "max_spd", "max_eff", "max_par"};

        private final ClientDialogMachine dialog;
        private final Kit kit = new Kit();
        private CoreModelTypes.ThreadingHelix.Category selectedTab = TABS[0];

        public ThreadingHelix(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        public void render(GuiGraphics g, Font font, CoreModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            Kit k = kit.begin(g, mouseX, mouseY);
            CompatStarTech.ThreadingConfig cfg = CompatStarTech.Threading.getThreadingConfig(node);
            int maxHelix = CoreCatalogMultiblocks.getMaxHelixCount(node);
            if (maxHelix > 0) cfg.setMaxHelixCapacity(maxHelix);

            k.panel(startX, startY, LEFT_W, height);

            int tabW = LEFT_W / 4;
            for (int i = 0; i < 4; i++) {
                CoreModelTypes.ThreadingHelix.Category tab = TABS[i];
                String name = tab.name().toLowerCase(Locale.ROOT);
                if (k.tab(TAB_ICONS[i] + " " + text("gui.gtcalcboard.threading.tab." + name), startX + i * tabW, startY, i == 3 ? LEFT_W - 3 * tabW : tabW, 14, selectedTab == tab, () -> selectedTab = tab)) {
                    dialog.deferredTooltip = List.of(Component.translatable("gui.gtcalcboard.threading.cat." + name));
                }
            }

            int totalInstalled = cfg.getTotalHelixCount();
            int maxTextW = LEFT_W - 76;
            int btnX = startX + LEFT_W - 68;
            int rowY = startY + 18;
            for (CoreModelTypes.ThreadingHelix helix : CoreModelTypes.ThreadingHelix.values()) {
                if (helix.category != selectedTab) continue;
                int count = cfg.getHelixCount(helix);
                k.text(font.plainSubstrByWidth(helix.tier.formatCode + helix.getDisplayName().getString(), maxTextW), startX + 4, rowY + 3, Theme.TEXT);

                StringBuilder sb = new StringBuilder();
                for (HelixStat s : HELIX_STATS) {
                    int v = s.value().applyAsInt(helix);
                    if (v > 0) sb.append(s.icon()).append('+').append(v).append(' ');
                }
                k.text(font.plainSubstrByWidth(sb.toString().trim(), maxTextW), startX + 4, rowY + 15, Theme.MUTED);

                int btnY = rowY + 6;
                k.button("-", btnX, btnY, 14, 14, () -> cfg.addHelixCount(helix, -1));
                g.drawCenteredString(font, String.valueOf(count), btnX + 22, btnY + 3, count > 0 ? Theme.POWER : Theme.MUTED);
                k.button("+", btnX + 30, btnY, 14, 14, () -> cfg.addHelixCount(helix, 1));
                k.button("+10", btnX + 46, btnY, 20, 14, () -> cfg.addHelixCount(helix, 10));

                if (k.hover(startX, rowY, btnX - startX - 1, ROW_HEIGHT - 1)) {
                    List<Component> tt = new ArrayList<>();
                    tt.add(helix.getDisplayName().copy().withStyle(net.minecraft.ChatFormatting.GOLD));
                    for (HelixStat s : HELIX_STATS) {
                        int v = s.value().applyAsInt(helix);
                        if (v > 0) tt.add(Component.literal(s.icon() + " ").append(Component.translatable(s.key())).append(": +" + v));
                    }
                    dialog.deferredTooltip = tt;
                }
                rowY += ROW_HEIGHT;
            }

            String helixCapStr = maxHelix > 0 ? text("gui.gtcalcboard.threading.helixes_cap", totalInstalled, maxHelix)
                    : text("gui.gtcalcboard.threading.helixes_count", totalInstalled);
            k.text(font.plainSubstrByWidth(helixCapStr, LEFT_W - 8), startX + 4, startY + height - 22, Theme.TEXT);
            String baseStatsStr = text("gui.gtcalcboard.threading.base_stats",
                    cfg.getBaseSpeed(), cfg.getBaseEfficiency(), cfg.getBaseParallels(), cfg.getBaseThreading());
            k.text(font.plainSubstrByWidth(baseStatsStr, LEFT_W - 8), startX + 4, startY + height - 11, Theme.MUTED);

            int rightX = startX + LEFT_W + PANEL_GAP;
            int rightW = width - LEFT_W - PANEL_GAP;
            k.panel(rightX, startY, rightW, height);
            String genBadge = text("gui.gtcalcboard.threading.stat.generalis", cfg.getRemainingGeneral(), cfg.getBaseGeneral());
            k.text(font.plainSubstrByWidth(genBadge, rightW - 8), rightX + 4, startY + 4, Theme.TEXT);

            for (int r = 0; r < ALLOCATIONS.length; r++) {
                Allocation a = ALLOCATIONS[r];
                int ry = startY + 16 + r * 22;
                k.text(text(a.labelKey()) + " §8(+" + a.get().applyAsInt(cfg) + ")", rightX + 4, ry + 1, Theme.TEXT);
                k.text(a.effect().apply(cfg), rightX + 4, ry + 10, Theme.MUTED);
                int bx = rightX + rightW - 72;
                for (int b = 0; b < ALLOC_STEPS.length; b++) {
                    int step = ALLOC_STEPS[b];
                    k.button((step > 0 ? "+" : "") + step, bx, ry + 2, ALLOC_W[b], 14, () -> {
                        int cur = a.get().applyAsInt(cfg);
                        a.set().accept(cfg, step < 0 ? Math.max(0, cur + step) : cur + Math.min(step, cfg.getRemainingGeneral()));
                    });
                    bx += ALLOC_W[b] + 2;
                }
            }

            int curBtnX = rightX + 4;
            for (int i = 0; i < ACTIONS.length; i++) {
                String label = text("gui.gtcalcboard.threading.btn." + ACTIONS[i]);
                int w = font.width(label) + 8;
                // Max speed / efficiency / parallels: the first three allocations
                Allocation a = i == 0 ? null : ALLOCATIONS[i - 1];
                k.button(label, curBtnX, startY + height - 15, w, 14,
                        a == null ? cfg::reset : () -> a.set().accept(cfg, a.get().applyAsInt(cfg) + cfg.getRemainingGeneral()));
                curBtnX += w + 4;
            }
        }

        public boolean mouseClicked(int startX, int startY, int width, int height, double mouseX, double mouseY, CoreModelNode node) {
            return kit.click(mouseX, mouseY);
        }
    }
}
