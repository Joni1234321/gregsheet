package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import java.nio.file.*;
import java.util.*;
import net.minecraftforge.api.distmarker.*;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

/**
 * Picks the client {@link Handler} that draws a machine's header in the machine settings dialog.
 */
@OnlyIn(Dist.CLIENT)
public final class CompatGui {

    private static final Map<String, Handler> HANDLERS = new HashMap<>();
    private static final Handler FALLBACK_HANDLER = new Generic();

    static {
        // Diesel Generators machines have no extra controls; Systeams boilers share Thermal's header.
        for (Handler h : new Handler[]{new CompatCreateGui(), () -> "createdieselgenerators", new NewAge(), new Thermal(), new Vanilla()}) {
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
        public String getModId() {
            return "generic";
        }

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
        public String getModId() {
            return "minecraft";
        }

        @Override
        public void drawHeader(ClientDialogMachine dialog, Kit k, CoreModelNode node, int x, int y, int w) {
            singleblockNote(k, x, y);
        }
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
        public String getModId() {
            return "thermal";
        }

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
        public String getModId() {
            return "create_new_age";
        }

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
}
