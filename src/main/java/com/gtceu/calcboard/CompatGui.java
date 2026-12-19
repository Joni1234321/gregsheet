package com.gtceu.calcboard;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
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
        for (Handler h : new Handler[]{new CompatCreateGui(), new CompatDieselGui(), new CompatNewAgeGui(), new CompatSteamGui(), new CompatThermalGui(), new Vanilla()}) {
            HANDLERS.put(h.getModId(), h);
        }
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

    /**
     * Client side of a mod's machines. Only the dialog header methods are still called; the card control
     * methods stay so the other mods' handlers keep compiling.
     */
    @OnlyIn(Dist.CLIENT)
    public interface Handler {

        String getModId();

        default void renderCardControls(GuiGraphics graphics, Font font, CoreModelNode node, int x, int row2Y, int cardW, int mouseX, int mouseY, boolean isGlowing) {}

        default boolean handleControlClick(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, int button) {
            return false;
        }

        default boolean handleControlScroll(ClientGuiCard widget, CoreModelNode node, double mouseX, double mouseY, double delta) {
            return false;
        }

        default boolean isTierOrSpeedControlHovered(CoreModelNode node, double mouseX, double mouseY) {
            return false;
        }

        default boolean isSecondaryControlHovered(CoreModelNode node, double mouseX, double mouseY) {
            return false;
        }

        default boolean isMachineConfigHovered(CoreModelNode node, double mouseX, double mouseY) {
            return false;
        }

        /** Draws the machine's own controls at the top of the machine settings dialog. */
        default void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int dialogW,
                                        int mouseX, int mouseY, float partialTicks, EditBox parallelBox, ClientGuiScreen parent) {
            renderDialogHeader(graphics, font, node, x, y, dialogW, mouseX, mouseY, partialTicks, parallelBox, parent);
        }

        default void renderDialogHeader(GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int dialogW,
                                        int mouseX, int mouseY, float partialTicks, EditBox parallelBox, ClientGuiScreen parent) {}

        default boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                                double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
            return false;
        }

        default boolean handleDialogHeaderDrag(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                               double mouseX, double mouseY, int button, double dragX, double dragY) {
            return false;
        }

        default boolean handleDialogHeaderRelease(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                                  double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
            return false;
        }

        default boolean handleDialogHeaderScroll(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                                 double mouseX, double mouseY, double delta) {
            return false;
        }
    }

    private static final int[] QUICK_PARALLELS = {1, 4, 16, 64, 256};

    /** Fallback: a base parallel box with quick buttons, or a note that a single block can't run in parallel. */
    @OnlyIn(Dist.CLIENT)
    public static class Generic implements Handler {

        @Override
        public String getModId() {
            return "generic";
        }

        private static boolean fixedParallel(CoreModelNode node) {
            return !node.isMultiblock() && !CoreMods.getAdapterForNode(node).supportsAddons(node);
        }

        @Override
        public void renderDialogHeader(GuiGraphics g, Font font, CoreModelNode node, int x, int y, int dialogW,
                                       int mouseX, int mouseY, float partialTicks, EditBox parallelBox, ClientGuiScreen parent) {
            if (fixedParallel(node)) {
                CompatGregtechGui.drawSingleblockNote(g, font, x, y);
                return;
            }
            int curPar = node.getParallel();
            g.drawString(font, "§b" + CompatGregtechGui.tr("gui.gtcalcboard.config.base_parallel", String.valueOf(curPar))
                    + " §7(" + CompatGregtechGui.tr("gui.gtcalcboard.config.total_effective", String.valueOf(node.getTotalParallel())) + "§7)", x + 10, y + 30, 0xFFFFFFFF, false);
            if (parallelBox != null) {
                parallelBox.setX(x + 10);
                parallelBox.setY(y + 44);
                parallelBox.render(g, mouseX, mouseY, partialTicks);
            }
            for (int i = 0; i < QUICK_PARALLELS.length; i++) {
                int qp = QUICK_PARALLELS[i];
                int bx = x + 64 + i * 38;
                boolean active = curPar == qp;
                boolean hov = CompatGregtechGui.in(mouseX, mouseY, bx, y + 44, 34, 16);
                CompatGregtechGui.button(g, font, qp + "x", bx, y + 44, 34, 16, active ? 0xFF285078 : hov ? 0xFF3D4558 : 0xFF282D3B, active ? 0xFF589CFF : 0xFF3F4658, active ? 0xFF58D3FF : 0xFFB0B8C8);
            }
            if (node.isGenerator()) {
                boolean hov = CompatGregtechGui.in(mouseX, mouseY, x + dialogW - 98, y + 44, 90, 16);
                CompatGregtechGui.button(g, font, "⚡ " + CompatGregtechGui.tr("gui.gtcalcboard.config.auto_parallel"), x + dialogW - 98, y + 44, 90, 16,
                        hov ? 0xFF285078 : 0xFF282D3B, hov ? 0xFF589CFF : 0xFF3F4658, 0xFF58D3FF);
            }
        }

        @Override
        public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                               double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
            if (fixedParallel(node)) return false;
            int picked = -1;
            for (int i = 0; i < QUICK_PARALLELS.length; i++) {
                if (CompatGregtechGui.in(mouseX, mouseY, x + 64 + i * 38, y + 44, 34, 16)) picked = QUICK_PARALLELS[i];
            }
            if (picked > 0) {
                node.setParallel(picked);
            } else if (node.isGenerator() && CompatGregtechGui.in(mouseX, mouseY, x + dialogW - 98, y + 44, 90, 16)) {
                node.autoCalculateTurbineParallel();
                picked = node.getParallel();
            } else {
                return false;
            }
            if (parallelBox != null) parallelBox.setValue(String.valueOf(picked));
            parent.markSummaryDirty();
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
            return true;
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
        public void renderDialogHeader(GuiGraphics g, Font font, CoreModelNode node, int x, int y, int dialogW,
                                       int mouseX, int mouseY, float partialTicks, EditBox parallelBox, ClientGuiScreen parent) {
            CompatGregtechGui.drawSingleblockNote(g, font, x, y);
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
}
