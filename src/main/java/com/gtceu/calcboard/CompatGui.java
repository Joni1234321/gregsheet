package com.gtceu.calcboard;

import java.nio.file.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.*;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import static com.gtceu.calcboard.CompatGregtechGui.*;
import com.gtceu.calcboard.CompatStarTech.HellForge;
import com.gtceu.calcboard.CompatStarTech.HellForge.HeatingFluid;
import net.minecraft.resources.ResourceLocation;

/**
 * Picks the client {@link Handler} that draws a machine's header in the machine settings dialog.
 */
@OnlyIn(Dist.CLIENT)
public final class CompatGui {

    private static final Map<String, Handler> HANDLERS = new HashMap<>();
    private static final Handler FALLBACK_HANDLER = new Generic();

    static {
        // Diesel Generators machines have no extra controls; Systeams boilers share Thermal's header.
        for (Handler h : new Handler[]{new CompatCreateGui(), () -> "createdieselgenerators", new CompatGui.NewAge(), new CompatGui.Thermal(), new Vanilla()}) {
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

        /** Draws the machine's own controls at the top of the machine settings dialog. */
        default void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node, int x, int y, int dialogW,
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
        public void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node, int x, int y, int dialogW,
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
        public void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node, int x, int y, int dialogW,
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

    /**
     * Header of the Star Technology Hellforge: controller row (shared with the coil header) and a row of heating fluids.
     */
    @OnlyIn(Dist.CLIENT)
    public static final class StarTech {

        private StarTech() {}

        static void renderHellForgeHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node,
                                          int x, int y, int dialogW, int mouseX, int mouseY, DialogState state) {
            HellForge.ensureDefaultHeat(node);
            g.drawString(font, "§6🔥 " + tr("gui.gtcalcboard.config.multiblock_controller_title") + " & " + tr("gui.gtcalcboard.hellforge.crucible_heat"), x + 10, y + 28, 0xFFFFFFFF, false);
            drawRight(g, font, String.format(Locale.ROOT, "§7⚡ %dx Par (§6🔥 %dx§7)", node.getTotalParallel(), HellForge.computeInfernalParallel(node)), x + dialogW - 10, y + 28);

            ResourceLocation hc = drawControllerRow(g, font, node, x, y, dialogW, mouseX, mouseY, state);

            int curTemp = HellForge.getOperatingTemperature(node);
            int reqTemp = HellForge.getRequiredTemperature(node);
            List<HeatingFluid> fluids = HellForge.ALL_FLUIDS;
            List<String> labels = fluids.stream().map(HeatingFluid::getShortChipLabel).toList();
            int hf = drawChips(g, font, state, 2, x, y, dialogW - 20, crossOut(labels, i -> ok(fluids.get(i), reqTemp)), widths(font, labels, 58, 14), mouseX, mouseY,
                    (i, hov) -> chipColors(fluids.get(i).maxTempMK == curTemp, hov, ok(fluids.get(i), reqTemp), new int[]{0xFF3A2416, 0xFFFF8833, 0xFFFFAA44}));
            drawArrows(g, font, state, 2, x, y, dialogW - 20);

            if (hc != null) {
                dialog.deferredTooltip = controllerTooltip(node, hc, null);
            } else if (hf >= 0) {
                HeatingFluid fluid = fluids.get(hf);
                List<Component> tt = new ArrayList<>();
                tt.add(lit("§6" + fluid.formulaSymbol + " " + fluid.getDisplayName()));
                tt.add(lit("§7").append(Component.translatable("gui.gtcalcboard.hellforge.fluid_max_temp", String.format(Locale.ROOT, "§e%,d", fluid.maxTempMK), fluid.heatPerBucketMK)));
                if (reqTemp > 0 && !ok(fluid, reqTemp)) {
                    tt.add(lit("§c❌ ").append(Component.translatable("gui.gtcalcboard.node_warning.hellforge_temp_deficit", fluid.maxTempMK, reqTemp)));
                } else if (reqTemp > 0) {
                    tt.add(lit("§a⚡ ").append(Component.translatable("gui.gtcalcboard.hellforge.infernal_parallel_tooltip",
                            HellForge.computeInfernalParallelForTemp(reqTemp, fluid.maxTempMK), HellForge.computeExcessTiers(reqTemp, fluid.maxTempMK))));
                }
                tt.add(fluid.maxTempMK == curTemp ? lit("§a✔ ").append(Component.translatable("gui.gtcalcboard.hellforge.active_fluid"))
                        : lit("§7").append(Component.translatable("gui.gtcalcboard.action.click_to_select")));
                dialog.deferredTooltip = tt;
            }
        }

        private static boolean ok(HeatingFluid fluid, int reqTemp) {
            return reqTemp <= 0 || fluid.maxTempMK >= reqTemp;
        }

        static boolean selectHellForgeFluid(CoreModelNode node, int x, double vMouseX, ClientGuiScreen parent) {
            List<HeatingFluid> fluids = HellForge.ALL_FLUIDS;
            int i = chipAt(widths(Minecraft.getInstance().font, fluids.stream().map(HeatingFluid::getShortChipLabel).toList(), 58, 14), x, vMouseX);
            if (i < 0) return false;
            HellForge.setOperatingTemperature(node, fluids.get(i).maxTempMK);
            parent.markSummaryDirty();
            playClick();
            return true;
        }
    }

    /**
     * Thermal machines in the Details panel: a note for single blocks (with the augment scale), or a parallel box
     * with quick buttons. Systeams machines show the same.
     */
    @OnlyIn(Dist.CLIENT)
    public static class Thermal implements CompatGui.Handler {

        private static final int[] QUICK_PARALLELS = {1, 4, 16, 64, 256};

        @Override
        public String getModId() {
            return "thermal";
        }

        @Override
        public void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                                       int x, int y, int dialogW, int mouseX, int mouseY, float partialTicks,
                                       EditBox parallelBox, ClientGuiScreen parent) {
            if (!node.isMultiblock()) {
                int scale = node.getCombinedParallelMultiplier();
                String scaleInfo = scale > 1 ? " §7(§d⚡ " + scale + "x Scale§7)" : "";
                graphics.drawString(font, "§b" + Component.translatable("gui.gtcalcboard.config.singleblock_parallel_fixed").getString() + scaleInfo, x + 10, y + 32, 0xFFFFFFFF, false);
                graphics.drawString(font, "§8" + Component.translatable("gui.gtcalcboard.config.singleblock_parallel_desc").getString(), x + 10, y + 48, 0xFF888888, false);
                return;
            }
            int curPar = node.getParallel();
            String parLabel = "§b" + Component.translatable("gui.gtcalcboard.config.base_parallel", String.valueOf(curPar)).getString()
                    + " §7(" + Component.translatable("gui.gtcalcboard.config.total_effective", String.valueOf(node.getTotalParallel())).getString() + "§7)";
            graphics.drawString(font, parLabel, x + 10, y + 30, 0xFFFFFFFF, false);

            if (parallelBox != null) {
                parallelBox.setX(x + 10);
                parallelBox.setY(y + 44);
                parallelBox.render(graphics, mouseX, mouseY, partialTicks);
            }

            int btnX = x + 64;
            for (int qp : QUICK_PARALLELS) {
                boolean active = curPar == qp;
                boolean hov = mouseX >= btnX && mouseX <= btnX + 34 && mouseY >= y + 44 && mouseY <= y + 60;
                graphics.fill(btnX, y + 44, btnX + 34, y + 60, active ? 0xFF285078 : (hov ? 0xFF3D4558 : 0xFF282D3B));
                graphics.renderOutline(btnX, y + 44, 34, 16, active ? 0xFF589CFF : 0xFF3F4658);
                graphics.drawCenteredString(font, qp + "x", btnX + 17, y + 48, active ? 0xFF58D3FF : 0xFFB0B8C8);
                btnX += 38;
            }
        }

        @Override
        public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                               double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
            if (!node.isMultiblock()) return false;
            int btnX = x + 64;
            for (int qp : QUICK_PARALLELS) {
                if (mouseX >= btnX && mouseX <= btnX + 34 && mouseY >= y + 44 && mouseY <= y + 60) {
                    node.setParallel(qp);
                    if (parallelBox != null) parallelBox.setValue(String.valueOf(qp));
                    if (parent != null) parent.markSummaryDirty();
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
                    return true;
                }
                btnX += 38;
            }
            return false;
        }
    }

    /** Create: New Age machines in the Details panel: RPM presets and, on generators, the magnet count. */
    @OnlyIn(Dist.CLIENT)
    public static class NewAge implements CompatGui.Handler {

        private static final int[] RPM_PRESETS = {16, 32, 64, 128, 256};

        @Override
        public String getModId() {
            return "create_new_age";
        }

        @Override
        public void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics graphics, Font font, CoreModelNode node,
                                       int x, int y, int dialogW, int mouseX, int mouseY, float partialTicks,
                                       EditBox parallelBox, ClientGuiScreen parent) {
            String title;
            if (node.isGenerator()) {
                long magnetCount = node.getAddons().stream().filter(CompatNewAge::isMagnet).count();
                title = String.format(Locale.ROOT, "§6⚡ %s: §e%d/12 §7- Total Force: §e%d",
                        Component.translatable("gui.gtcalcboard.addon_cat.magnet").getString(), magnetCount, CompatNewAge.calculateTotalMagnetStrength(node));
            } else {
                title = "§6⚡ Motor Speed: §e" + node.getRpm() + " RPM";
            }
            graphics.drawString(font, title, x + 10, y + 30, 0xFFFFFFFF, false);

            int btnX = x + 10;
            for (int r : RPM_PRESETS) {
                CompatCreateGui.drawPreset(graphics, font, r + " RPM", btnX, y + 44, 44, node.getRpm() == r, mouseX, mouseY);
                btnX += 48;
            }

            if (node.isGenerator()) {
                int clearX = x + dialogW - 108;
                boolean clearHov = mouseX >= clearX && mouseX <= clearX + 100 && mouseY >= y + 44 && mouseY <= y + 60;
                graphics.fill(clearX, y + 44, clearX + 100, y + 60, clearHov ? 0xFF882222 : 0xFF442222);
                graphics.renderOutline(clearX, y + 44, 100, 16, clearHov ? 0xFFFF5555 : 0xFF552222);
                graphics.drawCenteredString(font, "✕ Clear Magnets", clearX + 50, y + 48, 0xFFFFFFFF);
            }
        }

        @Override
        public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                               double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
            if (mouseY < y + 44 || mouseY > y + 60) return false;
            int btnX = x + 10;
            for (int r : RPM_PRESETS) {
                if (mouseX >= btnX && mouseX <= btnX + 44) {
                    node.setRpm(r);
                    return changed(parent);
                }
                btnX += 48;
            }
            int clearX = x + dialogW - 108;
            if (node.isGenerator() && mouseX >= clearX && mouseX <= clearX + 100) {
                node.getAddons().removeIf(CompatNewAge::isMagnet);
                return changed(parent);
            }
            return false;
        }

        private static boolean changed(ClientGuiScreen parent) {
            if (parent != null) parent.markSummaryDirty();
            CompatCreateGui.playClickSound(1.0F);
            return true;
        }
    }
}
