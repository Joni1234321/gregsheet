package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.nio.file.*;
import java.util.*;
import net.minecraftforge.api.distmarker.*;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import static com.gtceu.calcboard.CompatGui.*;
import com.gtceu.calcboard.CompatCreate.Properties;
import java.util.Locale;

/**
 * Picks the client {@link Handler} that draws a machine's header in the machine settings dialog.
 */
@OnlyIn(Dist.CLIENT)
public final class CompatGui {

    private static final Map<String, Handler> HANDLERS = new HashMap<>();
    private static final Handler FALLBACK_HANDLER = new Generic();

    static {
        // Diesel Generators machines have no extra controls; Systeams boilers share Thermal's header.
        for (Handler h : new Handler[]{new CompatGui.Create(), () -> "createdieselgenerators", new NewAge(), new Thermal(), new Vanilla()}) {
            HANDLERS.put(h.getModId(), h);
        }
        HANDLERS.put("systeams", HANDLERS.get("thermal"));
        Handler gt = new CompatGregtechGui();
        for (String modId : new String[]{"gtceu", "start_core", "gtceu_start", "start", "star_technology"}) {
            HANDLERS.put(modId, gt);
        }
    }

    private CompatGui() {}

    public static Handler getHandlerForNode(CoreModelNode node) {
        if (node == null) return FALLBACK_HANDLER;
        var adapter = CoreMods.getAdapterForNode(node);
        Handler handler = HANDLERS.get(adapter.getModId());
        if (handler != null) return handler;
        if (adapter instanceof CompatGregtech) return HANDLERS.get("gtceu");
        return node.getMachineIcon() != null ? HANDLERS.getOrDefault(node.getMachineIcon().getNamespace(), FALLBACK_HANDLER) : FALLBACK_HANDLER;
    }

    /** Client side of a mod's machines: the header of the machine settings dialog. */
    @OnlyIn(Dist.CLIENT)
    public interface Handler {

        String getModId();

        /**
         * Draws the machine's own controls with their click actions, in a box 40 high. The dialog refreshes itself
         * after every click; for the wheel and tooltips, set {@link ClientDialogMachine#wheel} and deferredTooltip.
         */
        default void drawHeader(ClientDialogMachine dialog, Kit k, CoreModelNode node, int x, int y, int w) {}
    }

    /** First line of a header: what it is, and on the right how it stands. */
    static void titleLine(Kit k, String title, String value, int x, int y, int w) {
        k.text(title, x, y + 4, Theme.TEXT);
        k.textRight(value, x + w, y + 4, Theme.MUTED);
    }

    /** A button of the header's second line, as wide as its text needs. Returns where the next one starts. */
    static int option(Kit k, String label, int x, int y, int minW, boolean selected, Runnable action) {
        int w = Math.max(minW, k.font.width(label) + 10);
        k.tab(label, x, y + 18, w, 16, selected, action);
        return x + w + 4;
    }

    static void singleblockNote(Kit k, int x, int y) {
        k.text(text("gui.gtcalcboard.config.singleblock_parallel_fixed"), x, y + 6, Theme.TEXT);
        k.text(text("gui.gtcalcboard.config.singleblock_parallel_desc"), x, y + 22, Theme.MUTED);
    }

    private static void parallelRow(Kit k, CoreModelNode node, int x, int y, int w) {
        titleLine(k, text("gui.gtcalcboard.config.base_parallel", node.getParallel()),
                text("gui.gtcalcboard.config.total_effective", node.getTotalParallel()), x, y, w);
        int bx = x;
        for (int p : new int[]{1, 4, 16, 64, 256}) bx = option(k, p + "x", bx, y, 34, node.getParallel() == p, () -> node.setParallel(p));
    }

    /** Fallback: base parallel buttons, or a note that a single block can't run in parallel. */
    @OnlyIn(Dist.CLIENT)
    public static class Generic implements Handler {

        @Override
        public String getModId() { return "generic"; }

        @Override
        public void drawHeader(ClientDialogMachine dialog, Kit k, CoreModelNode node, int x, int y, int w) {
            if (!node.isMultiblock() && !CoreMods.getAdapterForNode(node).supportsAddons(node)) {
                singleblockNote(k, x, y);
                return;
            }
            parallelRow(k, node, x, y, w);
            if (node.isGenerator()) k.button(text("gui.gtcalcboard.config.auto_parallel"), x + w - 90, y + 18, 90, 16, node::autoCalculateTurbineParallel);
        }
    }

    /** Vanilla machines run one at a time. */
    @OnlyIn(Dist.CLIENT)
    public static class Vanilla implements Handler {

        @Override
        public String getModId() { return "minecraft"; }

        @Override
        public void drawHeader(ClientDialogMachine dialog, Kit k, CoreModelNode node, int x, int y, int w) { singleblockNote(k, x, y); }
    }

    public static class InventoryProfiles {

        /** Tells Inventory Profiles Next to leave the board's screens alone. */
        public static final String HINT_JSON = "{\n"
                + "  \"com.gtceu.calcboard.ClientGuiScreen\": {\n"
                + "    \"ignore\": true\n"
                + "  },\n"
                + "  \"com.gtceu.calcboard.ViewerEmiMenu\": {\n"
                + "    \"ignore\": true\n"
                + "  }\n"
                + "}\n";

        public static void ensureIntegrationHintInstalled() {
            try {
                Path ipnDir = FMLPaths.CONFIGDIR.get().resolve("inventoryprofilesnext");
                if (!Files.exists(ipnDir) && !ModList.get().isLoaded("inventoryprofilesnext") && !ModList.get().isLoaded("inventoryprofiles")) return;
                Path target = Files.createDirectories(ipnDir.resolve("integrationHints")).resolve("gtcalcboard.json");
                if (!Files.exists(target) || !HINT_JSON.trim().equals(Files.readString(target).trim())) {
                    Files.writeString(target, HINT_JSON);
                    CalcBoard.LOGGER.info("[GTCalcBoard] Installed IPN integration hint at: {}", target);
                }
            } catch (Throwable t) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to write IPN integration hint: {}", t.getMessage());
            }
        }
    }

    /** Thermal and Systeams machines: a note for single blocks (with the augment scale), or base parallel buttons. */
    @OnlyIn(Dist.CLIENT)
    public static class Thermal implements Handler {

        @Override
        public String getModId() { return "thermal"; }

        @Override
        public void drawHeader(ClientDialogMachine dialog, Kit k, CoreModelNode node, int x, int y, int w) {
            if (node.isMultiblock()) {
                parallelRow(k, node, x, y, w);
                return;
            }
            singleblockNote(k, x, y);
            int scale = node.getCombinedParallelMultiplier();
            if (scale > 1) k.textRight(text("gui.gtcalcboard.config.augment_scale", scale), x + w, y + 6, Theme.POWER);
        }
    }

    /** Create: New Age machines: RPM presets and, on generators, the magnet count. */
    @OnlyIn(Dist.CLIENT)
    public static class NewAge implements Handler {

        @Override
        public String getModId() { return "create_new_age"; }

        @Override
        public void drawHeader(ClientDialogMachine dialog, Kit k, CoreModelNode node, int x, int y, int w) {
            if (node.isGenerator()) {
                titleLine(k, text("gui.gtcalcboard.config.magnet_count", node.getAddons().stream().filter(CompatNewAge::isMagnet).count()),
                        text("gui.gtcalcboard.config.magnet_force", CompatNewAge.calculateTotalMagnetStrength(node)), x, y, w);
                k.button(text("gui.gtcalcboard.config.clear_magnets"), x + w - 100, y + 18, 100, 16, Kit.Style.DANGER,
                        () -> node.getAddons().removeIf(CompatNewAge::isMagnet));
            } else {
                titleLine(k, text("gui.gtcalcboard.config.motor_speed"), node.getRpm() + " RPM", x, y, w);
            }
            int bx = x;
            for (int rpm : new int[]{16, 32, 64, 128, 256}) bx = option(k, rpm + " RPM", bx, y, 44, node.getRpm() == rpm, () -> node.setRpm(rpm));
        }
    }

    /** Create machines in the machine settings dialog: RPM, windmill and steam boiler presets, and the boiler settings. */
    @OnlyIn(Dist.CLIENT)
        public static class Create implements CompatGui.Handler {

        private static final int[] MACHINE_RPM_PRESETS = {16, 32, 64, 128, 256};
        private static final int[] GENERATOR_RPM_PRESETS = {4, 8, 16, 32, 64};
        private static final int[] BOILER_LEVEL_PRESETS = {0, 1, 4, 9, 18};
        private static final int[] WINDMILL_SAIL_PRESETS = {8, 16, 32, 64, 128};

        @Override
        public String getModId() { return "create"; }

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

        private static String stress(double su) { return String.format(Locale.ROOT, "+%,.0f SU", su); }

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

            private static CompatCreate adapter(CoreModelNode node) { return (CompatCreate) CoreMods.getAdapterForNode(node); }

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
}
