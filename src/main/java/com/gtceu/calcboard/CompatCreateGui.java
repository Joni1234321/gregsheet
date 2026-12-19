package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import com.gtceu.calcboard.CompatCreate.Properties;

/** Create machines in the Details panel: RPM, windmill and steam boiler presets, and the boiler settings. */
@OnlyIn(Dist.CLIENT)
public class CompatCreateGui implements CompatGui.Handler {

    private static final int[] MACHINE_RPM_PRESETS = {16, 32, 64, 128, 256};
    private static final int[] GENERATOR_RPM_PRESETS = {4, 8, 16, 32, 64};
    private static final int[] BOILER_LEVEL_PRESETS = {0, 1, 4, 9, 18};
    private static final int[] WINDMILL_SAIL_PRESETS = {8, 16, 32, 64, 128};

    @Override
    public String getModId() {
        return "create";
    }

    private static String boilerLevelName(int level) {
        return level == 0
                ? Component.translatable("gui.gtcalcboard.create.boiler_passive").getString()
                : Component.translatable("gui.gtcalcboard.create.boiler_level", level).getString();
    }

    private static Properties.BoilerBottleneck bottleneck(CoreModelNode node) {
        return Properties.getBottleneck(
                node.getProperties().get(Properties.BOILER_SIZE_BLOCKS),
                node.getProperties().get(Properties.BOILER_HEAT_LEVEL),
                node.getProperties().get(Properties.BOILER_WATER_MB_TICK));
    }

    private static void playClickSound() {
        playClickSound(1.2F);
    }

    static void playClickSound(float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), pitch));
    }

    /** A Details header preset button. Also used by the New Age header. */
    static void drawPreset(GuiGraphics graphics, Font font, String label, int bx, int by, int w, boolean active, int mouseX, int mouseY) {
        boolean hov = mouseX >= bx && mouseX <= bx + w && mouseY >= by && mouseY <= by + 16;
        graphics.fill(bx, by, bx + w, by + 16, active ? 0xFF5D3E1A : (hov ? 0xFF3D4558 : 0xFF282D3B));
        graphics.renderOutline(bx, by, w, 16, active ? 0xFFFFAA00 : 0xFF3F4658);
        graphics.drawCenteredString(font, label, bx + w / 2, by + 4, active ? 0xFFFFD28C : 0xFFB0B8C8);
    }

    /** A button in the Details header preset row. */
    private record Preset(String label, int width, boolean active, Runnable action) {}

    private static int windmillSails(CoreModelNode node) {
        int sails = node.getProperties().get(Properties.WINDMILL_SAILS);
        return sails <= 0 ? 8 : sails;
    }

    private static List<Preset> headerPresets(Font font, CoreModelNode node) {
        List<Preset> row = new ArrayList<>();
        if (Properties.isCreateBoiler(node)) {
            int cur = node.getProperties().get(Properties.BOILER_LEVEL);
            for (int lvl : BOILER_LEVEL_PRESETS) {
                String label = lvl == 0 ? boilerLevelName(0) : "Lv." + lvl;
                row.add(new Preset(label, lvl == 0 ? Math.max(44, font.width(label) + 8) : 32, cur == lvl, () -> Properties.applyBoilerLevel(node, lvl)));
            }
            row.add(new Preset("-", 20, false, () -> Properties.cycleBoilerLevel(node, -1)));
            row.add(new Preset("+", 20, false, () -> Properties.cycleBoilerLevel(node, 1)));
        } else if (Properties.isWindmill(node)) {
            int cur = windmillSails(node);
            for (int s : WINDMILL_SAIL_PRESETS) {
                String label = s + " Sails";
                row.add(new Preset(label, Math.max(38, font.width(label) + 8), cur == s, () -> Properties.applyWindmillSails(node, s)));
            }
            row.add(new Preset("-8", 24, false, () -> Properties.applyWindmillSails(node, cur - 8)));
            row.add(new Preset("+8", 24, false, () -> Properties.applyWindmillSails(node, cur + 8)));
        } else {
            for (int r : node.isGenerator() ? GENERATOR_RPM_PRESETS : MACHINE_RPM_PRESETS) {
                row.add(new Preset(r + " RPM", 44, node.getRpm() == r, () -> node.setRpm(r)));
            }
        }
        return row;
    }

    private static String headerTitle(CoreModelNode node) {
        if (Properties.isCreateBoiler(node)) {
            String bnStr = switch (bottleneck(node)) {
                case SIZE -> " §e(⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_size").getString() + ")";
                case WATER -> " §9(⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_water").getString() + ")";
                case HEAT -> " §6(⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_heat").getString() + ")";
                case NONE, INACTIVE -> "";
            };
            return String.format(Locale.ROOT, "§6♨ %s: §e%s §7(+%,.0f SU)%s",
                    Component.translatable("gui.gtcalcboard.create.boiler_title").getString(),
                    boilerLevelName(node.getProperties().get(Properties.BOILER_LEVEL)), node.getBaseEUt(), bnStr);
        }
        if (Properties.isWindmill(node)) {
            return String.format(Locale.ROOT, "§a🌀 %s: §e+%,.0f SU §7(%d Sails, %d RPM)",
                    Component.translatable("gui.gtcalcboard.create.windmill_title").getString(),
                    node.getBaseEUt(), windmillSails(node), node.getRpm());
        }
        if (!node.isGenerator()) {
            return "§6⚙ " + Component.translatable("gui.gtcalcboard.rotation_speed_controller").getString() + ": §e" + node.getRpm() + " RPM";
        }
        return String.format(Locale.ROOT, "§a⚡ %s: §e+%,.0f SU §7(%d RPM)",
                Component.translatable("gui.gtcalcboard.kinetic_generator").getString(), node.getEffectiveTotalEUt(), node.getRpm());
    }

    @Override
    public void renderDialogHeader(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int dialogW,
                                   int mouseX, int mouseY, float partialTicks, EditBox parallelBox, ClientGuiScreen parent) {
        if (CompatCreate.isFanProcessingRecipe(node)) {
            graphics.drawString(font, "§6⚙ " + Component.translatable("gui.gtcalcboard.encased_fan").getString(), x + 10, y + 32, 0xFFFFFFFF, false);
            graphics.drawString(font, "§8" + Component.translatable("gui.gtcalcboard.tooltip.fan_fixed_duration_hint").getString(), x + 10, y + 48, 0xFF888888, false);
            return;
        }
        graphics.drawString(font, headerTitle(node), x + 10, y + 30, 0xFFFFFFFF, false);
        int bx = x + 10;
        int by = y + 44;
        for (Preset p : headerPresets(font, node)) {
            drawPreset(graphics, font, p.label(), bx, by, p.width(), p.active(), mouseX, mouseY);
            bx += p.width() + 4;
        }
    }

    @Override
    public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                           double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
        if (CompatCreate.isFanProcessingRecipe(node)) return false;
        int bx = x + 10;
        int by = y + 44;
        for (Preset p : headerPresets(Minecraft.getInstance().font, node)) {
            if (mouseX >= bx && mouseX <= bx + p.width() && mouseY >= by && mouseY <= by + 16) {
                p.action().run();
                if (parent != null) parent.markSummaryDirty();
                playClickSound();
                return true;
            }
            bx += p.width() + 4;
        }
        return false;
    }

    /** The steam boiler settings in the Details panel: size, heat, water and blaze burners. */
    @OnlyIn(Dist.CLIENT)
    public static class BoilerView {

        private static final int[] SIZE_PRESETS = {4, 16, 36, 72};
        private static final int[] HEAT_PRESETS = {0, 1, 4, 9, 18};
        private static final int ROW_TOP = 38;
        private static final int ROW_STEP = 30;

        private final ClientDialogMachine dialog;

        public BoilerView(ClientDialogMachine dialog) {
            this.dialog = dialog;
        }

        /** A button in a settings row. The action returns whether it changed anything. */
        private record Btn(String label, int width, boolean active, boolean enabled, BooleanSupplier action) {
            Btn(String label, int width, boolean active, BooleanSupplier action) {
                this(label, width, active, true, action);
            }
        }

        /** A settings row: background, label, and buttons starting this far left of the right edge. */
        private record Row(int bg, String label, int inset, List<Btn> buttons) {}

        private static BooleanSupplier run(Runnable r) {
            return () -> {
                r.run();
                return true;
            };
        }

        private static List<Row> rows(Font font, CoreModelNode node) {
            var props = node.getProperties();
            int size = props.get(Properties.BOILER_SIZE_BLOCKS);
            int heat = props.get(Properties.BOILER_HEAT_LEVEL);
            int water = props.get(Properties.BOILER_WATER_MB_TICK);

            List<Btn> sizeBtns = new ArrayList<>(List.of(
                    new Btn("-", 18, false, run(() -> Properties.setBoilerSize(node, size - 4))),
                    new Btn("+", 18, false, run(() -> Properties.setBoilerSize(node, size + 4)))));
            for (int p : SIZE_PRESETS) {
                sizeBtns.add(new Btn(String.valueOf(p), 30, size == p, run(() -> Properties.setBoilerSize(node, p))));
            }

            List<Btn> heatBtns = new ArrayList<>(List.of(
                    new Btn("-", 18, false, run(() -> Properties.setBoilerHeat(node, heat - 1))),
                    new Btn("+", 18, false, run(() -> Properties.setBoilerHeat(node, heat + 1)))));
            for (int p : HEAT_PRESETS) {
                heatBtns.add(new Btn(p == 0 ? "Pass" : "Lv." + p, p == 0 ? 36 : 30, heat == p, run(() -> Properties.setBoilerHeat(node, p))));
            }

            String matchLabel = Component.translatable("gui.gtcalcboard.create.boiler_auto_match").getString();
            int matchW = Math.max(50, font.width(matchLabel) + 8);
            List<Btn> waterBtns = List.of(
                    new Btn("-", 18, false, run(() -> Properties.setBoilerWater(node, water - 10))),
                    new Btn("+", 18, false, run(() -> Properties.setBoilerWater(node, water + 10))),
                    new Btn(matchLabel, matchW, false, run(() -> {
                        int sizeLvl = Properties.getSizeLevel(size);
                        Properties.setBoilerWater(node, Math.max(1, Math.min(sizeLvl, heat > 0 ? heat : 1)) * 10);
                    })));

            long heated = node.getAddons().stream().filter(a -> a instanceof CompatCreate.HeaterAddon h && !h.isSuperheated()).count();
            long superheated = node.getAddons().stream().filter(a -> a instanceof CompatCreate.HeaterAddon h && h.isSuperheated()).count();
            long burners = heated + superheated;
            List<Btn> burnerBtns = List.of(
                    new Btn("+ Heated", 54, false, burners < 9, () -> installHeater(node, false)),
                    new Btn("+ Super", 52, false, burners < 9, () -> installHeater(node, true)),
                    new Btn("- 1", 26, false, burners > 0, () -> {
                        CompatCreate adapter = adapter(node);
                        if (adapter == null || node.getAddons().isEmpty()) return false;
                        adapter.onAddonRemoved(node, node.getAddons().remove(node.getAddons().size() - 1));
                        return true;
                    }),
                    new Btn("Clr", 26, false, burners > 0, () -> {
                        if (node.getAddons().isEmpty()) return false;
                        node.getAddons().clear();
                        Properties.setBoilerHeat(node, 0);
                        return true;
                    }));

            return List.of(
                    new Row(0xFF181B24, String.format(Locale.ROOT, "§b📦 %s: §f%d §7(Lv.%d Cap)",
                            Component.translatable("gui.gtcalcboard.create.boiler_size").getString(), size, Properties.getSizeLevel(size)), 176, sizeBtns),
                    new Row(0xFF181B24, String.format(Locale.ROOT, "§6♨ %s: §f%s",
                            Component.translatable("gui.gtcalcboard.create.boiler_heat").getString(), boilerLevelName(heat)), 212, heatBtns),
                    new Row(0xFF181B24, String.format(Locale.ROOT, "§3💧 %s: §f%d mB/t §7(%,.0f/s)",
                            Component.translatable("gui.gtcalcboard.create.boiler_water_supply").getString(), water, water * 20.0), 48 + matchW, waterBtns),
                    new Row(0xFF161922, String.format(Locale.ROOT, "§e✦ %s: §f%d/9 §7(🔥%d / ⚡%d)",
                            Component.translatable("gui.gtcalcboard.create.boiler_burners").getString(), burners, heated, superheated), 212, burnerBtns));
        }

        private static CompatCreate adapter(CoreModelNode node) {
            return (CompatCreate) CoreMods.getAdapterForNode(node);
        }

        private static boolean installHeater(CoreModelNode node, boolean superheated) {
            CompatCreate adapter = adapter(node);
            CoreCatalogAddon heater = CompatCreate.newHeater(superheated);
            if (adapter == null || !adapter.canInstallAddon(node, heater)) return false;
            adapter.onAddonInstalled(node, heater);
            return true;
        }

        public void render(GuiGraphics graphics, Font font, CoreModelNode node, int startX, int startY, int width, int height, int mouseX, int mouseY) {
            renderHeaderSummary(graphics, font, node, startX, startY, width);
            int y = startY + ROW_TOP;
            for (Row row : rows(font, node)) {
                graphics.fill(startX, y, startX + width, y + 26, row.bg());
                graphics.renderOutline(startX, y, width, 26, 0xFF2D3342);
                graphics.drawString(font, row.label(), startX + 6, y + 9, 0xFFFFFFFF, false);
                int bx = startX + width - row.inset();
                for (Btn b : row.buttons()) {
                    renderButton(graphics, font, b, bx, y + 5, mouseX, mouseY);
                    bx += b.width() + 4;
                }
                y += ROW_STEP;
            }
        }

        private void renderHeaderSummary(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int w) {
            int size = node.getProperties().get(Properties.BOILER_SIZE_BLOCKS);
            int heat = node.getProperties().get(Properties.BOILER_HEAT_LEVEL);
            int water = node.getProperties().get(Properties.BOILER_WATER_MB_TICK);
            int eff = Properties.calculateEffectiveLevel(size, heat, water);

            graphics.fill(x, y, x + w, y + 34, 0xFF14161E);
            graphics.renderOutline(x, y, w, 34, 0xFF2D3342);

            String title;
            if (eff < 0) {
                title = "§c♨ " + Component.translatable("gui.gtcalcboard.create.boiler_inactive").getString();
            } else {
                String bnStr = switch (Properties.getBottleneck(size, heat, water)) {
                    case SIZE -> " §e⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_size").getString();
                    case WATER -> " §9⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_water").getString();
                    case HEAT -> " §6⚠ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_heat").getString();
                    case NONE, INACTIVE -> " §a✔ " + Component.translatable("gui.gtcalcboard.create.boiler_bn_balanced").getString();
                };
                title = String.format(Locale.ROOT, "§6♨ %s §7(+%,.0f SU) |%s", boilerLevelName(eff), node.getBaseEUt(), bnStr);
            }
            graphics.drawString(font, title, x + 6, y + 5, 0xFFFFFFFF, false);

            int barW = (w - 24) / 3;
            renderMiniStatusBar(graphics, font, "Size", size, 72, x + 6, y + 17, barW, 0xFF44AAFF);
            renderMiniStatusBar(graphics, font, "Heat", heat, 18, x + 10 + barW, y + 17, barW, 0xFFFF8822);
            renderMiniStatusBar(graphics, font, "Water", water, 180, x + 14 + barW * 2, y + 17, barW, 0xFF55DDFF);
        }

        private void renderMiniStatusBar(GuiGraphics graphics, Font font, String label, int current, int max, int bx, int by, int bw, int color) {
            graphics.fill(bx, by, bx + bw, by + 12, 0xFF1C202B);
            graphics.renderOutline(bx, by, bw, 12, 0xFF353C4D);
            int fillW = Math.max(0, Math.min(bw - 2, (bw - 2) * current / max));
            if (fillW > 0) {
                graphics.fill(bx + 1, by + 1, bx + 1 + fillW, by + 11, color | 0x88000000);
            }
            graphics.drawCenteredString(font, String.format(Locale.ROOT, "%s: %d/%d", label, current, max), bx + bw / 2, by + 2, 0xFFE0E6F0);
        }

        private void renderButton(GuiGraphics graphics, Font font, Btn b, int bx, int by, int mx, int my) {
            boolean hover = b.enabled() && mx >= bx && mx <= bx + b.width() && my >= by && my <= by + 16;
            int bg = !b.enabled() ? 0xFF1A1C24 : (b.active() ? 0xFF5D3E1A : (hover ? 0xFF3D4558 : 0xFF282D3B));
            int border = !b.enabled() ? 0xFF2A2D3A : (b.active() ? 0xFFFFAA00 : (hover ? 0xFF65728F : 0xFF3F4658));
            int txtColor = !b.enabled() ? 0xFF555A6A : (b.active() ? 0xFFFFD28C : (hover ? 0xFFFFFFFF : 0xFFB0B8C8));
            graphics.fill(bx, by, bx + b.width(), by + 16, bg);
            graphics.renderOutline(bx, by, b.width(), 16, border);
            graphics.drawCenteredString(font, b.label(), bx + b.width() / 2, by + 4, txtColor);
        }

        public boolean mouseClicked(CoreModelNode node, int startX, int startY, int width, int height, double mouseX, double mouseY, int button, ClientGuiScreen parent) {
            int y = startY + ROW_TOP;
            for (Row row : rows(Minecraft.getInstance().font, node)) {
                if (mouseY >= y && mouseY <= y + 26) {
                    int bx = startX + width - row.inset();
                    for (Btn b : row.buttons()) {
                        if (mouseX >= bx && mouseX <= bx + b.width() && mouseY >= y + 5 && mouseY <= y + 21) {
                            if (!b.action().getAsBoolean()) return false;
                            if (parent != null) parent.markSummaryDirty();
                            dialog.invalidateFilteredCatalog();
                            playClickSound();
                            return true;
                        }
                        bx += b.width() + 4;
                    }
                    return false;
                }
                y += ROW_STEP;
            }
            return false;
        }
    }
}
