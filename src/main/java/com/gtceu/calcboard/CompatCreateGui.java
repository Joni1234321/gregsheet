package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;
import static com.gtceu.calcboard.CompatGui.*;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import com.gtceu.calcboard.CompatCreate.Properties;
import java.util.Locale;
import net.minecraftforge.api.distmarker.*;

/** Create machines in the machine settings dialog: RPM, windmill and steam boiler presets, and the boiler settings. */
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
        return level == 0 ? text("gui.gtcalcboard.create.boiler_passive") : text("gui.gtcalcboard.create.boiler_level", level);
    }

    /** What holds the boiler back, with a warning mark, or an empty text. */
    private static String bottleneckText(int size, int heat, int water) {
        return switch (Properties.getBottleneck(size, heat, water)) {
            case SIZE -> "⚠ " + text("gui.gtcalcboard.create.boiler_bn_size");
            case WATER -> "⚠ " + text("gui.gtcalcboard.create.boiler_bn_water");
            case HEAT -> "⚠ " + text("gui.gtcalcboard.create.boiler_bn_heat");
            case NONE, INACTIVE -> "";
        };
    }

    private static String stress(double su) {
        return String.format(Locale.ROOT, "+%,.0f SU", su);
    }

    @Override
    public void drawHeader(ClientDialogMachine dialog, Kit k, CoreModelNode node, int x, int y, int w) {
        if (CompatCreate.isFanProcessingRecipe(node)) {
            k.text(text("gui.gtcalcboard.encased_fan"), x, y + 6, Theme.TEXT);
            k.text(text("gui.gtcalcboard.tooltip.fan_fixed_duration_hint"), x, y + 22, Theme.MUTED);
            return;
        }
        int bx = x;
        if (Properties.isCreateBoiler(node)) {
            int cur = node.properties.get(Properties.BOILER_LEVEL);
            String problem = bottleneckText(node.properties.get(Properties.BOILER_SIZE_BLOCKS),
                    node.properties.get(Properties.BOILER_HEAT_LEVEL), node.properties.get(Properties.BOILER_WATER_MB_TICK));
            String title = text("gui.gtcalcboard.create.boiler_title") + ": " + boilerLevelName(cur);
            titleLine(k, title, stress(node.getBaseEUt()), x, y, w);
            k.text(problem, x + k.font.width(title) + 10, y + 4, Theme.PROBLEM);
            for (int lvl : BOILER_LEVEL_PRESETS) bx = option(k, boilerLevelName(lvl), bx, y, 32, cur == lvl, () -> Properties.applyBoilerLevel(node, lvl));
            bx = option(k, "-", bx, y, 20, false, () -> Properties.cycleBoilerLevel(node, -1));
            option(k, "+", bx, y, 20, false, () -> Properties.cycleBoilerLevel(node, 1));
        } else if (Properties.isWindmill(node)) {
            int stored = node.properties.get(Properties.WINDMILL_SAILS);
            int cur = stored <= 0 ? 8 : stored;
            titleLine(k, text("gui.gtcalcboard.create.windmill_title") + ": " + text("gui.gtcalcboard.create.sails", cur),
                    stress(node.getBaseEUt()) + ", " + node.getRpm() + " RPM", x, y, w);
            for (int s : WINDMILL_SAIL_PRESETS) {
                bx = option(k, text("gui.gtcalcboard.create.sails", s), bx, y, 38, cur == s, () -> Properties.applyWindmillSails(node, s));
            }
            bx = option(k, "-8", bx, y, 24, false, () -> Properties.applyWindmillSails(node, cur - 8));
            option(k, "+8", bx, y, 24, false, () -> Properties.applyWindmillSails(node, cur + 8));
        } else {
            boolean gen = node.isGenerator();
            titleLine(k, text(gen ? "gui.gtcalcboard.kinetic_generator" : "gui.gtcalcboard.rotation_speed_controller") + ": " + node.getRpm() + " RPM",
                    gen ? stress(node.getEffectiveTotalEUt()) : "", x, y, w);
            for (int rpm : gen ? GENERATOR_RPM_PRESETS : MACHINE_RPM_PRESETS) {
                bx = option(k, rpm + " RPM", bx, y, 44, node.getRpm() == rpm, () -> node.setRpm(rpm));
            }
        }
    }

    /** The steam boiler settings in the dialog's lower body: size, heat, water and blaze burners. */
    @OnlyIn(Dist.CLIENT)
    static final class BoilerView {

        private static final int[] SIZE_PRESETS = {4, 16, 36, 72};
        private static final int BUTTONS_W = 250;

        private BoilerView() {}

        static void draw(Kit k, CoreModelNode node, int x, int y, int w) {
            int size = node.properties.get(Properties.BOILER_SIZE_BLOCKS);
            int heat = node.properties.get(Properties.BOILER_HEAT_LEVEL);
            int water = node.properties.get(Properties.BOILER_WATER_MB_TICK);
            drawSummary(k, node, size, heat, water, x, y, w);

            int by = y + 38;
            int bx = row(k, text("gui.gtcalcboard.create.boiler_size_value", size, Properties.getSizeLevel(size)), x, by, w);
            bx = button(k, "-", bx, by, false, () -> Properties.setBoilerSize(node, size - 4));
            bx = button(k, "+", bx, by, false, () -> Properties.setBoilerSize(node, size + 4));
            for (int p : SIZE_PRESETS) bx = button(k, String.valueOf(p), bx, by, size == p, () -> Properties.setBoilerSize(node, p));

            by += 30;
            bx = row(k, text("gui.gtcalcboard.create.boiler_heat") + ": " + boilerLevelName(heat), x, by, w);
            bx = button(k, "-", bx, by, false, () -> Properties.setBoilerHeat(node, heat - 1));
            bx = button(k, "+", bx, by, false, () -> Properties.setBoilerHeat(node, heat + 1));
            for (int p : BOILER_LEVEL_PRESETS) bx = button(k, boilerLevelName(p), bx, by, heat == p, () -> Properties.setBoilerHeat(node, p));

            by += 30;
            bx = row(k, text("gui.gtcalcboard.create.boiler_water_supply") + String.format(Locale.ROOT, ": %d mB/t (%,d mB/s)", water, water * 20), x, by, w);
            bx = button(k, "-", bx, by, false, () -> Properties.setBoilerWater(node, water - 10));
            bx = button(k, "+", bx, by, false, () -> Properties.setBoilerWater(node, water + 10));
            button(k, text("gui.gtcalcboard.create.boiler_auto_match"), bx, by, false,
                    () -> Properties.setBoilerWater(node, Math.max(1, Math.min(Properties.getSizeLevel(size), heat > 0 ? heat : 1)) * 10));

            by += 30;
            long heated = burners(node, false), superheated = burners(node, true);
            boolean room = heated + superheated < 9, any = heated + superheated > 0;
            bx = row(k, text("gui.gtcalcboard.create.boiler_burners_value", heated + superheated, heated, superheated), x, by, w);
            bx = button(k, text("gui.gtcalcboard.create.add_heated"), bx, by, false, room ? () -> installHeater(node, false) : null);
            bx = button(k, text("gui.gtcalcboard.create.add_superheated"), bx, by, false, room ? () -> installHeater(node, true) : null);
            bx = button(k, "-1", bx, by, false, any ? () -> adapter(node).onAddonRemoved(node, node.getAddons().remove(node.getAddons().size() - 1)) : null);
            button(k, text("gui.gtcalcboard.create.clear_burners"), bx, by, false, any ? () -> {
                node.getAddons().clear();
                Properties.setBoilerHeat(node, 0);
            } : null);
        }

        /** A settings row with its label. Returns where its buttons start. */
        private static int row(Kit k, String label, int x, int y, int w) {
            k.panel(x, y, w, 26);
            k.text(label, x + 6, y + 9, Theme.TEXT);
            return x + w - BUTTONS_W;
        }

        /** A button in a settings row; without an action it is switched off. Returns where the next one starts. */
        private static int button(Kit k, String label, int x, int y, boolean selected, Runnable action) {
            int w = Math.max(18, k.font.width(label) + 8);
            if (selected) k.tab(label, x, y + 5, w, 16, true, action);
            else k.button(label, x, y + 5, w, 16, action);
            return x + w + 4;
        }

        private static long burners(CoreModelNode node, boolean superheated) {
            return node.getAddons().stream().filter(a -> a instanceof CompatCreate.HeaterAddon h && h.isSuperheated() == superheated).count();
        }

        private static CompatCreate adapter(CoreModelNode node) {
            return (CompatCreate) CoreMods.getAdapterForNode(node);
        }

        private static void installHeater(CoreModelNode node, boolean superheated) {
            CoreCatalogAddon heater = CompatCreate.newHeater(superheated);
            if (adapter(node).canInstallAddon(node, heater)) adapter(node).onAddonInstalled(node, heater);
        }

        private static void drawSummary(Kit k, CoreModelNode node, int size, int heat, int water, int x, int y, int w) {
            k.panel(x, y, w, 34);
            int level = Properties.calculateEffectiveLevel(size, heat, water);
            if (level < 0) {
                k.text(text("gui.gtcalcboard.create.boiler_inactive"), x + 6, y + 5, Theme.PROBLEM);
            } else {
                k.text(boilerLevelName(level) + " (" + stress(node.getBaseEUt()) + ")", x + 6, y + 5, Theme.TEXT);
                String problem = bottleneckText(size, heat, water);
                k.textRight(problem.isEmpty() ? text("gui.gtcalcboard.create.boiler_bn_balanced") : problem, x + w - 6, y + 5, problem.isEmpty() ? Theme.POWER : Theme.PROBLEM);
            }
            int barW = (w - 20) / 3;
            bar(k, text("gui.gtcalcboard.create.boiler_size"), size, 72, x + 6, y + 18, barW, Theme.MUTED);
            bar(k, text("gui.gtcalcboard.create.boiler_heat"), heat, 18, x + 10 + barW, y + 18, barW, Theme.OUTPUT);
            bar(k, text("gui.gtcalcboard.create.boiler_water_supply"), water, 180, x + 14 + barW * 2, y + 18, barW, Theme.WIRE_FLUID);
        }

        private static void bar(Kit k, String label, int current, int max, int x, int y, int w, int color) {
            k.box(x, y, w, 12, Theme.SLOT, Theme.SLOT_LINE);
            int fill = Math.max(0, Math.min(w - 2, (w - 2) * current / max));
            k.g.fill(x + 1, y + 1, x + 1 + fill, y + 11, Theme.alpha(color, 90));
            k.textCenter(label + ": " + current + "/" + max, x + w / 2, y + 2, Theme.TEXT);
        }
    }
}
