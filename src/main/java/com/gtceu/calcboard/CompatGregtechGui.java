package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * GTCEu (and Star Technology) machine header in the machine settings dialog: drawing lives here,
 * clicks, drags and scrolling in {@link CompatGregtechGuiHeader}.
 */
@OnlyIn(Dist.CLIENT)
public class CompatGregtechGui implements CompatGui.Handler {

    private final DialogState state = new DialogState();
    private final CompatGregtechGuiHeader clicks = new CompatGregtechGuiHeader(state);

    @Override
    public String getModId() {
        return "gtceu";
    }

    @Override
    public void renderDialogHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node,
                                   int x, int y, int dialogW, int mouseX, int mouseY, float partialTicks,
                                   EditBox parallelBox, ClientGuiScreen parent) {
        if (CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock()) {
            renderTurbineHeader(dialog, g, font, node, x, y, dialogW, mouseX, mouseY);
        } else if (CompatGregtechCombustion.isCombustionEngine(node)) {
            renderCombustionHeader(dialog, g, font, node, x, y, dialogW, mouseX, mouseY);
        } else if (isBoiler(node)) {
            renderBoilerHeader(dialog, g, font, node, x, y, dialogW, mouseX, mouseY);
        } else if (!node.isMultiblock()) {
            renderSteamModeHeader(g, font, node, x, y, mouseX, mouseY);
        } else if (isFusion(node)) {
            renderFusionHeader(dialog, g, font, node, x, y, dialogW, mouseX, mouseY);
        } else if (CompatStarTech.HellForge.isHellForge(node)) {
            CompatStarTechGui.renderHellForgeHeader(dialog, g, font, node, x, y, dialogW, mouseX, mouseY, state);
        } else if (isCoilMultiblock(node)) {
            renderCoilHeader(dialog, g, font, node, x, y, dialogW, mouseX, mouseY);
        } else {
            renderGenericMultiblockHeader(dialog, g, font, node, x, y, dialogW, mouseX, mouseY);
        }
    }

    @Override
    public boolean handleDialogHeaderClick(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                           double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
        return clicks.handleDialogHeaderClick(dialog, node, x, y, dialogW, mouseX, mouseY, button, parallelBox, parent);
    }

    @Override
    public boolean handleDialogHeaderDrag(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                          double mouseX, double mouseY, int button, double dragX, double dragY) {
        return clicks.handleDialogHeaderDrag(mouseX, dragX);
    }

    @Override
    public boolean handleDialogHeaderRelease(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                             double mouseX, double mouseY, int button, EditBox parallelBox, ClientGuiScreen parent) {
        return clicks.handleDialogHeaderRelease(dialog, node, x, y, dialogW, mouseX, mouseY, parent);
    }

    @Override
    public boolean handleDialogHeaderScroll(ClientDialogMachine dialog, CoreModelNode node, int x, int y, int dialogW,
                                            double mouseX, double mouseY, double delta) {
        return clicks.handleDialogHeaderScroll(dialog, node, x, y, dialogW, mouseX, mouseY, delta);
    }

    /** Sideways scroll of the two chip rows, drag state, and the page of the plain controller row. */
    @OnlyIn(Dist.CLIENT)
    static final class DialogState {
        static int mbScroll;
        final double[] scroll = new double[3];
        final double[] max = new double[3];
        int dragRow; // 0 when not dragging
        double dragStartX;
        boolean dragged;

        void scrollBy(int row, double d) {
            scroll[row] = Math.max(0, Math.min(max[row], scroll[row] + d));
        }
    }

    // ---- shared helpers (also used by CompatGregtechGuiHeader and CompatStarTechGui) ----

    static final int[] GREEN = {0xFF1C3A2A, 0xFF45B074, 0xFF55FF88};

    static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    static MutableComponent lit(String text) {
        return Component.literal(text);
    }

    static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    static boolean has(String s, String... parts) {
        return Stream.of(parts).anyMatch(s::contains);
    }

    static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.get(), 1.0F));
    }

    static void box(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        g.fill(x, y, x + w, y + h, fill);
        g.renderOutline(x, y, w, h, border);
    }

    static void button(GuiGraphics g, Font font, String text, int x, int y, int w, int h, int fill, int border, int textColor) {
        box(g, x, y, w, h, fill, border);
        g.drawCenteredString(font, text, x + w / 2, y + (h - 8) / 2, textColor);
    }

    static void drawRight(GuiGraphics g, Font font, String text, int right, int y) {
        g.drawString(font, text, right - font.width(text), y, 0xFFFFFFFF, false);
    }

    static boolean isFusion(CoreModelNode node) {
        return node.isFusion() || CompatGregtechHardware.Fusion.isFusion(node);
    }

    static boolean isBoiler(CoreModelNode node) {
        return node.isLiquidBoilerRecipe() || CoreMods.getAdapterForNode(node).isBoilerRecipe(node);
    }

    static boolean isCoilMultiblock(CoreModelNode node) {
        if (!node.isMultiblock() || isFusion(node) || CompatStarTech.HellForge.isHellForge(node)) return false;
        ResourceLocation id = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
        if (id != null) {
            return CoreCatalogMultiblocks.isCoilMultiblock(id)
                    || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(id).kind() != CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC;
        }
        return CoreCatalogMultiblocks.isCoilRecipeCategory(node.getRecipeCategoryId()) || node.getRecipeTemperature() > 0
                || node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE) > 0;
    }

    /** Machines whose header has two sideways-scrolling chip rows. */
    static boolean hasChipRows(CoreModelNode node) {
        return isFusion(node) || isCoilMultiblock(node) || CompatStarTech.HellForge.isHellForge(node);
    }

    static List<ResourceLocation> workstations(CoreModelNode node) {
        List<ResourceLocation> ws = CoreMods.getAdapterForNode(node).getMultiblockWorkstations(node);
        return ws.isEmpty() && node.getMachineIcon() != null ? List.of(node.getMachineIcon()) : ws;
    }

    static boolean supportsParallelHatch(CoreModelNode node) {
        return CoreCatalogMultiblocks.supportsParallelHatch(node.getMachineIcon(), node.getAvailableWorkstations());
    }

    static CoreCatalogAddon parallelHatch(CoreModelNode node) {
        return node.getAddons().stream().filter(a -> a != null && a.getCategory() == CoreCatalogAddon.Category.PARALLEL).findFirst().orElse(null);
    }

    static String parSummary(CoreModelNode node) {
        int defPar = CoreMods.getAdapterForNode(node).getDefaultParallel(node);
        return "§7⚡ " + node.getTotalParallel() + "x Par" + (defPar > 1 ? " (Default " + defPar + "x)"
                : node.getTotalParallel() > 1 ? " (Base " + node.getParallel() + "x)" : " (Default 1x)");
    }

    static int requiredCoilTemp(CoreModelNode node) {
        int req = node.getProperties().get(CompatGregtech.Properties.EBF_TEMPERATURE);
        return req > 0 ? req : node.getRecipeTemperature();
    }

    static int coilTemp(CoreCatalogAddon coil) {
        return coil instanceof CompatGregtechAddons.Coil gt ? gt.getCoilTemperature() : 1800;
    }

    static List<String> controllerLabels(List<ResourceLocation> ws) {
        return ws.stream().map(CompatGregtechGui::getMultiblockShortLabel).toList();
    }

    static List<String> reflectorLabels(List<Integer> tiers) {
        return tiers.stream().map(t -> t == 0 ? tr("gui.gtcalcboard.reflector.none") : "✦ T" + t).toList();
    }

    static List<String> coilLabels(List<CoreCatalogAddon> coils) {
        return coils.stream().map(CompatGregtechHardware.Coils::getCoilShortLabel).toList();
    }

    static int[] widths(Font font, List<String> labels, int min, int pad) {
        return labels.stream().mapToInt(l -> Math.max(min, font.width(l) + pad)).toArray();
    }

    /** Index of the chip under the (scrolled) mouse x, or -1. */
    static int chipAt(int[] widths, int x, double vMouseX) {
        int curX = x + 10;
        for (int i = 0; i < widths.length; i++) {
            if (vMouseX >= curX && vMouseX <= curX + widths[i]) return i;
            curX += widths[i] + 3;
        }
        return -1;
    }

    /** Chip colours (fill, border, text). A chip that is not ok can't run the recipe. */
    static int[] chipColors(boolean selected, boolean hov, boolean ok, int[] selectedColors) {
        if (!ok) return new int[]{hov ? 0xFF4A1E24 : 0xFF3A1C22, 0xFFFF5555, 0xFFFF8888};
        if (selected) return selectedColors;
        return hov ? new int[]{0xFF3D4558, 0xFF589CFF, 0xFFFFFFFF} : new int[]{0xFF282D3B, 0xFF3F4658, 0xFFB0B8C8};
    }

    static List<String> crossOut(List<String> labels, IntPredicate ok) {
        return IntStream.range(0, labels.size()).mapToObj(i -> ok.test(i) ? labels.get(i) : "✕ " + labels.get(i)).toList();
    }

    interface ChipStyle {
        int[] colors(int i, boolean hov);
    }

    /** One sideways-scrolling chip row (row 1 at y+38, row 2 at y+52). Returns the hovered chip, or -1. */
    static int drawChips(GuiGraphics g, Font font, DialogState s, int row, int x, int y, int areaW,
                         List<String> labels, int[] widths, int mouseX, int mouseY, ChipStyle style) {
        int top = row == 1 ? y + 38 : y + 52;
        s.max[row] = Math.max(0, IntStream.of(widths).sum() + 3 * (widths.length - 1) - areaW);
        s.scrollBy(row, 0);
        double scroll = s.scroll[row];
        ClientGui.Scissor.enableScissor(g, x + 10, row == 1 ? y + 36 : y + 51, x + 10 + areaW, row == 1 ? y + 51 : y + 66);
        g.pose().pushPose();
        g.pose().translate((float) -scroll, 0, 0);
        boolean inRow = in(mouseX, mouseY, x + 10, top, areaW, 12);
        int hovered = -1;
        int curX = x + 10;
        for (int i = 0; i < widths.length; i++) {
            int w = widths[i];
            boolean hov = inRow && mouseX + scroll >= curX && mouseX + scroll <= curX + w;
            if (hov) hovered = i;
            int[] c = style.colors(i, hov);
            button(g, font, font.plainSubstrByWidth(labels.get(i), w - 4), curX, top, w, 12, c[0], c[1], c[2]);
            curX += w + 3;
        }
        g.pose().popPose();
        ClientGui.Scissor.disableScissor(g);
        return hovered;
    }

    static void drawArrows(GuiGraphics g, Font font, DialogState s, int row, int x, int y, int areaW) {
        if (s.max[row] <= 0) return;
        int top = row == 1 ? y + 38 : y + 52;
        if (s.scroll[row] > 2) {
            g.fill(x + 10, top, x + 18, top + 12, 0xCC181C26);
            g.drawCenteredString(font, "◀", x + 14, top + 2, 0xFF80D0FF);
        }
        if (s.scroll[row] < s.max[row] - 2) {
            g.fill(x + areaW + 2, top, x + areaW + 10, top + 12, 0xCC181C26);
            g.drawCenteredString(font, "▶", x + areaW + 6, top + 2, 0xFF80D0FF);
        }
    }

    /** Width of the controller row of a coil or Hellforge header, left of the parallel hatch button. */
    static int controllerAreaW(CoreModelNode node, int dialogW) {
        return supportsParallelHatch(node) ? dialogW - 146 : dialogW - 20;
    }

    /** Row 1 of the coil and Hellforge headers: controller chips plus the parallel hatch button. Returns the hovered controller. */
    static ResourceLocation drawControllerRow(GuiGraphics g, Font font, CoreModelNode node, int x, int y, int dialogW,
                                              int mouseX, int mouseY, DialogState s) {
        List<ResourceLocation> ws = workstations(node);
        List<String> labels = controllerLabels(ws);
        int areaW = controllerAreaW(node, dialogW);
        int hov = drawChips(g, font, s, 1, x, y, areaW, labels, widths(font, labels, 64, 12), mouseX, mouseY,
                (i, h) -> chipColors(ws.get(i).equals(node.getMachineIcon()), h, true, GREEN));
        drawArrows(g, font, s, 1, x, y, areaW);
        if (supportsParallelHatch(node)) drawParallelButton(g, font, node, x + dialogW - 130, y + 38, 120, 12, mouseX, mouseY);
        return hov < 0 ? null : ws.get(hov);
    }

    static void drawParallelButton(GuiGraphics g, Font font, CoreModelNode node, int bx, int by, int bw, int bh, int mouseX, int mouseY) {
        CoreCatalogAddon par = parallelHatch(node);
        boolean hov = in(mouseX, mouseY, bx, by, bw, bh);
        String text = par == null ? tr("gui.gtcalcboard.config.install_parallel_hatch")
                : hov ? "✕ " + tr("gui.gtcalcboard.config.remove")
                : "⚡ " + par.getParallelMultiplier() + "x " + tr("gui.gtcalcboard.addon_cat.parallel");
        if (par != null) {
            button(g, font, font.plainSubstrByWidth(text, bw - 4), bx, by, bw, bh, hov ? 0xFF3A1C22 : 0xFF202B38, hov ? 0xFFFF6B6B : 0xFF45B074, hov ? 0xFFFF8888 : 0xFF55FF88);
        } else {
            button(g, font, font.plainSubstrByWidth(text, bw - 4), bx, by, bw, bh, hov ? 0xFF2B3A50 : 0xFF202633, hov ? 0xFF589CFF : 0xFF3F506B, hov ? 0xFF80D0FF : 0xFF58A6FF);
        }
    }

    static List<Component> controllerTooltip(CoreModelNode node, ResourceLocation ws, String lockedReason) {
        var item = ForgeRegistries.ITEMS.getValue(ws);
        String name = item != null && item != Items.AIR ? item.getDescription().getString() : ws.getPath();
        List<Component> tt = new ArrayList<>(List.of(lit("§e▦ " + name), lit("§8" + ws)));
        if (lockedReason != null) tt.add(lit("§c❌ " + lockedReason));
        else if (ws.equals(node.getMachineIcon())) tt.add(lit("§a✔ " + tr("gui.gtcalcboard.config.active_controller")));
        else tt.add(lit("§7").append(Component.translatable("gui.gtcalcboard.action.click_to_select")));
        return tt;
    }

    static void drawSingleblockNote(GuiGraphics g, Font font, int x, int y) {
        g.drawString(font, "§b" + tr("gui.gtcalcboard.config.singleblock_parallel_fixed"), x + 10, y + 32, 0xFFFFFFFF, false);
        g.drawString(font, "§8" + tr("gui.gtcalcboard.config.singleblock_parallel_desc"), x + 10, y + 48, 0xFF888888, false);
    }

    /** "Reset" button that ends at right; returns its left edge. Clicks use a fixed 54 wide hit box. */
    private static int drawResetButton(GuiGraphics g, Font font, int right, int y, int mouseX, int mouseY) {
        String text = "↺ " + tr("gui.gtcalcboard.rotor.reset_btn");
        int w = Math.max(48, font.width(text) + 8);
        boolean hov = in(mouseX, mouseY, right - w, y + 28, w, 14);
        button(g, font, text, right - w, y + 28, w, 14, hov ? 0xFF3E485A : 0xFF242A35, hov ? 0xFF58D3FF : 0xFF4A556B, 0xFFFFFFFF);
        return right - w;
    }

    // ---- fusion ----

    private void renderFusionHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node,
                                           int x, int y, int dialogW, int mouseX, int mouseY) {
        List<ResourceLocation> ws = workstations(node);
        int curRefl = node.getInstalledReflectorTier();
        int reqRefl = node.getProperties().get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER);
        long startEU = node.getProperties().get(CompatGregtech.Properties.FUSION_START_EU);
        CoreModelTypes.Voltage minTier = node.getMinFusionVoltageTier();

        g.drawString(font, "§b⚛ " + tr("gui.gtcalcboard.config.multiblock_controller_title") + " & " + tr("gui.gtcalcboard.config.reflector_tier_title"), x + 10, y + 28, 0xFFFFFFFF, false);
        drawRight(g, font, startEU > 0 ? "§e⚡ " + ClientGuiFormat.formatCompactNumber(startEU) + " EU Start" : "§7⚡ " + node.getTotalParallel() + "x Par", x + dialogW - 10, y + 28);

        String[] locks = ws.stream().map(w -> fusionLock(w, minTier)).toArray(String[]::new);
        List<String> labels = controllerLabels(ws);
        int hc = drawChips(g, font, state, 1, x, y, dialogW - 20, labels, widths(font, labels, 68, 12), mouseX, mouseY, (i, hov) -> {
            boolean sel = ws.get(i).equals(node.getMachineIcon()), locked = locks[i] != null;
            return new int[]{
                    sel ? 0xFF2A5580 : hov ? (locked ? 0xFF352020 : 0xFF2A2D3A) : (locked ? 0xFF201818 : 0xFF1E2028),
                    sel ? 0xFF55AAFF : hov ? (locked ? 0xFF884444 : 0xFF4A5068) : (locked ? 0xFF442828 : 0xFF313545),
                    locked ? 0xFF776666 : sel ? 0xFFFFFFFF : hov ? 0xFFE0E0E0 : 0xFF888888};
        });

        List<Integer> tiers = CompatGregtechHardware.Reflectors.getAvailableReflectorTiers();
        List<String> rLabels = reflectorLabels(tiers);
        IntPredicate ok = i -> reqRefl <= 0 || tiers.get(i) >= reqRefl;
        int hr = drawChips(g, font, state, 2, x, y, dialogW - 20, crossOut(rLabels, ok), widths(font, rLabels, 48, 12), mouseX, mouseY,
                (i, hov) -> chipColors(tiers.get(i) == curRefl, hov, ok.test(i), GREEN));
        drawArrows(g, font, state, 2, x, y, dialogW - 20);

        if (hc >= 0) {
            dialog.setDeferredTooltip(controllerTooltip(node, ws.get(hc), locks[hc]));
        } else if (hr >= 0) {
            int t = tiers.get(hr);
            List<Component> tt = new ArrayList<>();
            if (t == 0) {
                tt.add(lit("§e✦ " + tr("gui.gtcalcboard.reflector.none")));
                tt.add(lit("§7" + tr("gui.gtcalcboard.reflector.none_desc")));
            } else {
                CoreCatalogAddon refl = CompatGregtechHardware.Reflectors.getReflectorForTier(t);
                tt.add(lit("§b✦ " + (refl != null ? refl.getName() : tr("gui.gtcalcboard.addon.reflector_tier_name", t))));
                if (refl != null && refl.getDescription() != null) {
                    for (String line : refl.getDescription().split("\n")) tt.add(lit("§7" + line));
                } else {
                    tt.add(lit("§7" + tr("gui.gtcalcboard.addon.reflector_desc", t)));
                }
            }
            if (!ok.test(hr)) tt.add(lit("§c❌ " + tr("gui.gtcalcboard.config.reflector_req_tooltip", reqRefl)));
            else if (t == curRefl) tt.add(lit("§a✔ " + tr("gui.gtcalcboard.reflector_met")));
            else tt.add(lit("§7").append(Component.translatable("gui.gtcalcboard.action.click_to_equip")));
            dialog.setDeferredTooltip(tt);
        }
    }

    /** Why a fusion controller is too weak for the recipe, or null when it is fine. */
    private static String fusionLock(ResourceLocation ws, CoreModelTypes.Voltage minTier) {
        if (minTier == null) return null;
        String path = ws.getPath().toLowerCase(Locale.ROOT);
        int mk = has(path, "mk2", "ii") ? 2 : has(path, "mk3", "iii") ? 3 : has(path, "mk4", "iv") ? 4 : has(path, "mk5", "v") ? 5 : 1;
        int need = switch (minTier) {
            case LuV -> 1;
            case ZPM -> 2;
            case UV -> 3;
            case UHV -> 4;
            default -> 5;
        };
        return mk < need ? "Requires Fusion MK" + need + " (" + minTier.getName() + "+)" : null;
    }

    // ---- coils ----

    private void renderCoilHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node,
                                  int x, int y, int dialogW, int mouseX, int mouseY) {
        int curTemp = CompatGregtechHardware.Coils.getInstalledCoilTemperature(node);
        int reqTemp = requiredCoilTemp(node);
        g.drawString(font, "§b▦ " + tr("gui.gtcalcboard.config.multiblock_controller_title") + " & " + tr("gui.gtcalcboard.config.coil_tier_title"), x + 10, y + 28, 0xFFFFFFFF, false);
        drawRight(g, font, parSummary(node), x + dialogW - 10, y + 28);

        ResourceLocation hc = drawControllerRow(g, font, node, x, y, dialogW, mouseX, mouseY, state);

        List<CoreCatalogAddon> coils = CompatGregtechHardware.Coils.getAllCoils();
        List<String> labels = coilLabels(coils);
        IntPredicate ok = i -> reqTemp <= 0 || coilTemp(coils.get(i)) >= reqTemp;
        int hk = drawChips(g, font, state, 2, x, y, dialogW - 20, crossOut(labels, ok), widths(font, labels, 54, 12), mouseX, mouseY,
                (i, hov) -> chipColors(coilTemp(coils.get(i)) == curTemp, hov, ok.test(i), GREEN));
        drawArrows(g, font, state, 2, x, y, dialogW - 20);

        if (hc != null) {
            dialog.setDeferredTooltip(controllerTooltip(node, hc, null));
        } else if (hk >= 0) {
            CoreCatalogAddon coil = coils.get(hk);
            List<Component> tt = new ArrayList<>();
            tt.add(lit("§6♨ " + coil.getName()));
            for (String line : coil.getDescription().split("\n")) tt.add(lit("§7" + line));
            if (!ok.test(hk)) tt.add(lit("§c❌ " + tr("gui.gtcalcboard.config.coil_req_tooltip", reqTemp)));
            else if (coil instanceof CompatGregtechAddons.Coil gt && gt.getCoilTemperature() == curTemp) tt.add(lit("§a✔ " + tr("gui.gtcalcboard.coil_met")));
            else tt.add(lit("§7").append(Component.translatable("gui.gtcalcboard.action.click_to_equip")));
            dialog.setDeferredTooltip(tt);
        }
    }

    // ---- combustion engines ----

    /** The oxygen toggle of a Large or Extreme Combustion Engine. */
    record Boost(String key, String addonId, CoreModelProps.Key<Boolean> prop, boolean on) {
        static Boost of(CoreModelNode node) {
            if (CompatGregtechCombustion.isLargeCombustionEngine(node)) {
                return new Boost("gui.gtcalcboard.addon.oxygen_boost", "gtceu:oxygen_boost", CompatGregtech.Properties.OXYGEN_BOOST, CompatGregtechCombustion.isOxygenBoosted(node));
            }
            if (CompatGregtechCombustion.isExtremeCombustionEngine(node)) {
                return new Boost("gui.gtcalcboard.addon.liquid_oxygen_boost", "gtceu:liquid_oxygen_boost", CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, CompatGregtechCombustion.isLiquidOxygenBoosted(node));
            }
            return null;
        }

        String label() {
            return (on ? "§b💨 " : "§7💨 ") + tr(key) + (on ? " §a[ON]" : " §7[OFF]");
        }
    }

    static boolean isStarTCombustion(CoreModelNode node) {
        return CompatGregtechCombustion.isStarTModule(node) || CompatGregtechCombustion.isModularCombustionFrame(node);
    }

    static boolean isSet(String s) {
        return s != null && !s.isEmpty() && !"none".equalsIgnoreCase(s);
    }

    static String oxidizerLabel(CoreModelNode node) {
        String ox = node.getProperties().get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE);
        return "💨 " + (isSet(ox) ? "§b" + CompatGregtechCombustion.getOxidizerDisplayName(ox) + " §a(2x Fuel, Amp Boost)" : "§7Oxidizer: None");
    }

    static String coolantLabel(CoreModelNode node) {
        String cl = CompatGregtechCombustion.getMCFCoolantType(node);
        return "❄ " + (isSet(cl) ? "§b" + CompatGregtechCombustion.getCoolantDisplayName(cl) : "§7Coolant: None");
    }

    private static void renderCombustionHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node,
                                               int x, int y, int dialogW, int mouseX, int mouseY) {
        double totEUt = node.getEffectiveTotalEUt();
        CoreModelTypes.Voltage tier = node.getTargetTier() != null ? node.getTargetTier() : CoreModelTypes.Voltage.EV;
        double amps = totEUt / (double) Math.max(1L, tier.getVoltage());
        String name = node.getName() != null && !node.getName().isEmpty() ? node.getName() : "Combustion Engine";
        drawResetButton(g, font, x + dialogW - 10, y, mouseX, mouseY);
        g.drawString(font, String.format(Locale.ROOT, "§6⚙ §f%s §7| §a⚡ +%,.1f EU/t §7(§e%.2fA %s§7)", name, totEUt, amps, tier.getName()), x + 10, y + 31, 0xFFFFFFFF, false);

        int bx = x + 10;
        int by = y + 46;
        String clickToggle = "§8* " + tr("gui.gtcalcboard.tooltip.click_toggle");
        List<Component> tt = List.of();
        Boost boost = Boost.of(node);
        if (boost != null) {
            boolean on = boost.on();
            String label = boost.label();
            int w = Math.max(140, font.width(label) + 12);
            boolean hov = in(mouseX, mouseY, bx, by, w, 16);
            button(g, font, label, bx, by, w, 16, on ? (hov ? 0xFF1C4535 : 0xFF143025) : (hov ? 0xFF2A3548 : 0xFF1E2430),
                    on ? (hov ? 0xFF55FFAA : 0xFF33CC88) : (hov ? 0xFF58D3FF : 0xFF3D4B60), on ? 0xFF55FFAA : 0xFF8FA0B8);
            if (hov) tt = List.of(lit("§b💨 " + tr(boost.key())), lit("§7" + tr(boost.key() + ".desc")), lit(clickToggle));
        } else if (isStarTCombustion(node)) {
            if (CompatGregtechCombustion.isStarTModule(node)) {
                boolean on = isSet(node.getProperties().get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE));
                String label = oxidizerLabel(node);
                int w = Math.max(120, font.width(label) + 12);
                boolean hov = in(mouseX, mouseY, bx, by, w, 16);
                button(g, font, label, bx, by, w, 16, on ? (hov ? 0xFF1C4535 : 0xFF143025) : (hov ? 0xFF2A3548 : 0xFF1E2430), on ? 0xFF33CC88 : 0xFF3D4B60, on ? 0xFF55FFAA : 0xFF8FA0B8);
                if (hov) tt = List.of(lit("§b💨 " + tr("gui.gtcalcboard.addon_cat.trait") + ": " + tr("gui.gtcalcboard.tooltip.oxidizer_boost")), lit(clickToggle));
                bx += w + 4;
            }
            if (CompatGregtechCombustion.isModularCombustionFrame(node)) {
                boolean on = isSet(CompatGregtechCombustion.getMCFCoolantType(node));
                String label = coolantLabel(node);
                int w = Math.max(110, font.width(label) + 12);
                boolean hov = in(mouseX, mouseY, bx, by, w, 16);
                button(g, font, label, bx, by, w, 16, on ? (hov ? 0xFF1B3854 : 0xFF14273D) : (hov ? 0xFF2A3548 : 0xFF1E2430), on ? 0xFF58D3FF : 0xFF3D4B60, on ? 0xFF58D3FF : 0xFF8FA0B8);
                if (hov && tt.isEmpty()) tt = List.of(lit("§b❄ " + tr("gui.gtcalcboard.tooltip.coolant_boost")), lit(clickToggle));
            }
        }
        if (!tt.isEmpty()) dialog.setDeferredTooltip(tt);
    }

    // ---- boilers and steam ----

    private static final String[] BOILER_SHORT = {"LP", "HP", "L-Brz", "L-Stl", "L-Ti", "L-W"};

    private static void renderBoilerHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node,
                                           int x, int y, int dialogW, int mouseX, int mouseY) {
        g.drawString(font, "§6♨ " + tr("gui.gtcalcboard.boiler_type_title"), x + 10, y + 30, 0xFFFFFFFF, false);
        CoreModelTypes.BoilerTier curTier = CoreModelTypes.BoilerTier.getBoilerTier(node);
        int throttle = node.getBoilerThrottle();

        if (curTier.isMultiblock()) {
            String title = "§e⚡ " + tr("gui.gtcalcboard.boiler_throttle") + ":";
            g.drawString(font, title, x + dialogW - 250, y + 30, 0xFFFFFFFF, false);
            int minusX = x + dialogW - 250 + font.width(title) + 6;
            for (int bx : new int[]{minusX, minusX + 50}) {
                boolean hov = in(mouseX, mouseY, bx, y + 28, 14, 12);
                button(g, font, bx == minusX ? "-" : "+", bx, y + 28, 14, 12, hov ? 0xFF3D4558 : 0xFF242A35, hov ? 0xFF58D3FF : 0xFF3F4658, 0xFFFFFFFF);
            }
            button(g, font, throttle + "%", minusX + 16, y + 28, 32, 12, 0xFF1B202A, 0xFF3F4658, 0xFF58D3FF);
            int preX = minusX + 68;
            for (int pre : THROTTLE_PRESETS) {
                int w = pre == 100 ? 28 : 24;
                boolean active = throttle == pre;
                boolean hov = in(mouseX, mouseY, preX, y + 28, w, 12);
                button(g, font, pre + "%", preX, y + 28, w, 12, active ? 0xFF2A5288 : hov ? 0xFF3D4558 : 0xFF242A35, active ? 0xFF589CFF : 0xFF3F4658, active ? 0xFF58D3FF : 0xFFB0B8C8);
                preX += w + 3;
            }
        }

        CoreModelTypes.BoilerTier[] tiers = CoreModelTypes.BoilerTier.values();
        boolean liquid = node.isLiquidBoilerRecipe();
        CoreModelTypes.BoilerTier hovered = null;
        for (int i = 0; i < tiers.length; i++) {
            CoreModelTypes.BoilerTier bt = tiers[i];
            int bx = x + 10 + i * 74;
            boolean active = curTier == bt;
            boolean hov = in(mouseX, mouseY, bx, y + 44, 70, 16);
            if (hov) hovered = bt;
            String speed = String.format(Locale.ROOT, "%.1fx", bt.getSpeedMultiplier(liquid)).replace(".0x", "x");
            String label = (bt.isMultiblock() ? "▦ " : "♨ ") + BOILER_SHORT[Math.min(i, 5)] + (i < 2 ? " (" + speed + ")" : "");
            button(g, font, label, bx, y + 44, 70, 16, active ? 0xFF5D3E1A : hov ? 0xFF3D4558 : 0xFF282D3B, active ? bt.getColor() : 0xFF3F4658, active ? bt.getColor() : 0xFFB0B8C8);
        }
        if (hovered != null) {
            double thrMult = hovered.isMultiblock() ? throttle / 100.0 : 1.0;
            double speed = hovered.getSpeedMultiplier(liquid) * thrMult;
            double steamRate = hovered.getSteamRatePerSec(liquid) * thrMult;
            String thrSuffix = hovered.isMultiblock() && throttle < 100 ? " §8(" + throttle + "% Throttle)" : "";
            dialog.setDeferredTooltip(List.of(
                    lit((hovered.isMultiblock() ? "§6▦ " : "§6♨ ") + hovered.getDisplayName()),
                    lit("§7").append(Component.translatable("gui.gtcalcboard.summary.fuel_burn_speed", String.format(Locale.ROOT, "§e%.2f", speed), thrSuffix)),
                    lit("§7").append(Component.translatable("gui.gtcalcboard.summary.steam_output", String.format(Locale.ROOT, "§b%,.0f", steamRate), String.format(Locale.ROOT, "%,.0f", steamRate / 20.0)))));
        }
    }

    static final int[] THROTTLE_PRESETS = {25, 50, 75, 100};

    /** The three steam mode buttons of a single-block machine, 116 apart. */
    record SteamButton(CoreModelTypes.SteamMode mode, int w, String label, int fill, int border, int text) {}

    static final List<SteamButton> STEAM_BUTTONS = List.of(
            new SteamButton(CoreModelTypes.SteamMode.LOW_PRESSURE, 110, "♨ LP Steam (0.5x)", 0xFF5D3E1A, 0xFFD28C38, 0xFFFFD28C),
            new SteamButton(CoreModelTypes.SteamMode.HIGH_PRESSURE, 110, "♨ HP Steam (1.0x)", 0xFF4A4A4A, 0xFFAAAAAA, 0xFFFFFFFF),
            new SteamButton(CoreModelTypes.SteamMode.NONE, 90, "⚡ Electric", 0xFF2A5288, 0xFF589CFF, 0xFF58D3FF));

    private static void renderSteamModeHeader(GuiGraphics g, Font font, CoreModelNode node, int x, int y, int mouseX, int mouseY) {
        if (!node.supportsSteamMode()) {
            drawSingleblockNote(g, font, x, y);
            return;
        }
        g.drawString(font, "§6♨ " + tr("gui.gtcalcboard.config.steam_mode_title"), x + 10, y + 30, 0xFFFFFFFF, false);
        for (int i = 0; i < STEAM_BUTTONS.size(); i++) {
            SteamButton b = STEAM_BUTTONS.get(i);
            int bx = x + 10 + i * 116;
            boolean active = node.getSteamMode() == b.mode();
            boolean hov = in(mouseX, mouseY, bx, y + 44, b.w(), 16);
            button(g, font, b.label(), bx, y + 44, b.w(), 16, active ? b.fill() : hov ? 0xFF3D4558 : 0xFF282D3B, active ? b.border() : 0xFF3F4658, active ? b.text() : 0xFFB0B8C8);
        }
    }

    // ---- other multiblocks: a paged row of controllers ----

    /** Layout of the paged controller row; parW is 0 when the machine takes no parallel hatch. */
    record Paging(int parW, int areaW, boolean nav, int visible, int maxScroll, int btnW) {
        static Paging of(CoreModelNode node, int count, int dialogW) {
            int parW = supportsParallelHatch(node) ? 130 : 0;
            int areaW = dialogW - 20 - (parW > 0 ? parW + 8 : 0);
            boolean nav = count > Math.max(1, (areaW + 4) / 84);
            int visible = nav ? Math.max(1, (areaW - 36) / 84) : count;
            return new Paging(parW, areaW, nav, visible, Math.max(0, count - visible), (areaW - (nav ? 40 : 0) - (visible - 1) * 4) / Math.max(1, visible));
        }
    }

    private static void renderGenericMultiblockHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node,
                                                      int x, int y, int dialogW, int mouseX, int mouseY) {
        List<ResourceLocation> ws = workstations(node);
        int total = ws.size();
        Paging p = Paging.of(node, total, dialogW);
        DialogState.mbScroll = Math.min(DialogState.mbScroll, p.maxScroll());
        int start = p.nav() ? DialogState.mbScroll : 0;
        int end = Math.min(total, start + p.visible());

        String nav = p.nav() ? " (" + (start + 1) + "-" + end + "/" + total + ")" : "";
        g.drawString(font, "§b▦ " + tr("gui.gtcalcboard.config.multiblock_controller_title") + "§7" + nav, x + 10, y + 30, 0xFFFFFFFF, false);
        drawRight(g, font, parSummary(node), x + dialogW - 10, y + 30);

        int bx = x + 10;
        if (p.nav()) {
            drawNavButton(g, font, "◀", bx, y, mouseX, mouseY, start > 0);
            bx += 20;
        }
        ResourceLocation hovered = null;
        for (int i = start; i < end; i++) {
            ResourceLocation w = ws.get(i);
            boolean hov = in(mouseX, mouseY, bx, y + 44, p.btnW(), 16);
            if (hov) hovered = w;
            int[] c = chipColors(w.equals(node.getMachineIcon()), hov, true, GREEN);
            button(g, font, font.plainSubstrByWidth(getMultiblockShortLabel(w), p.btnW() - 4), bx, y + 44, p.btnW(), 16, c[0], c[1], c[2]);
            bx += p.btnW() + 4;
        }
        if (p.nav()) drawNavButton(g, font, "▶", bx, y, mouseX, mouseY, start < p.maxScroll());
        if (p.parW() > 0) drawParallelButton(g, font, node, x + dialogW - 10 - p.parW(), y + 44, p.parW(), 16, mouseX, mouseY);
        if (hovered != null) dialog.setDeferredTooltip(controllerTooltip(node, hovered, null));
    }

    private static void drawNavButton(GuiGraphics g, Font font, String arrow, int bx, int y, int mouseX, int mouseY, boolean enabled) {
        boolean hov = in(mouseX, mouseY, bx, y + 44, 16, 16);
        button(g, font, arrow, bx, y + 44, 16, 16, hov ? 0xFF3D4558 : 0xFF282D3B, hov ? 0xFF58D3FF : 0xFF3F4658, enabled ? 0xFFFFFFFF : 0xFF666666);
    }

    static String getMultiblockShortLabel(ResourceLocation id) {
        if (id == null) return "▦ Multi";
        String path = id.getPath().toLowerCase(Locale.ROOT);
        if (has(path, "auxiliary_booster_fusion", "auxiliary_fusion", "aux_booster")) {
            if (has(path, "mk2", "mk_2", "ii", "aux2", "aux_2", "uiv")) return "⚡ Aux Mk2";
            if (has(path, "mk3", "mk_3", "iii", "aux3", "aux_3", "opv")) return "⚡ Aux Mk3";
            return "⚡ Aux Mk1";
        }
        if (path.contains("reflector_fusion")) return "⚛ Reflector";
        String[] fusionTiers = {"luv", "zpm", "uv", "uev", "uxv", "max"};
        for (int mk = 1; mk <= 6; mk++) {
            if (has(path, fusionTiers[mk - 1] + "_fusion", "mk_" + mk, "mk" + mk, "mk" + ROMAN[mk].toLowerCase(Locale.ROOT))) return "⚛ Fusion Mk" + mk;
        }
        if (path.contains("extreme_chemical_reactor") || path.equals("ecr")) return "⚡ ECR";
        if (path.contains("incomprehensible_chemical_reactor") || path.equals("icr")) return "⚡ ICR";
        if (path.contains("large_chemical_reactor") || path.equals("lcr")) return "▦ LCR";
        if (has(path, "super_cracker", "sdf")) return "⚡ SDF Cracker";
        if (path.contains("cracker")) return "▦ Cracker";
        if (path.contains("supreme")) return "⚡ Supreme";
        if (path.contains("nyinsane")) return "⚡ Nyinsane";
        if (has(path, "large_fluid_distillation", "large_distillation")) return "▦ Large DT";
        if (path.contains("distillation_tower")) return "▦ Distillation";
        if (has(path, "yielding_exhaustor", "yeast")) return "✦ Yeast";

        var item = ForgeRegistries.ITEMS.getValue(id);
        if (item == null || item == Items.AIR) return "▦ " + id.getPath();
        String name = item.getDescription().getString().replaceAll("\\[.*?\\]", "").trim();
        if (name.contains("Fusion Reactor")) {
            for (int mk = 6; mk >= 1; mk--) {
                if (has(name, ROMAN[mk], "Mk " + mk, "Mk." + mk, "MK " + mk)) return "⚛ Fusion Mk" + mk;
            }
            return "⚛ Fusion";
        }
        if (has(name, "Auxiliary Booster", "Auxiliary Fusion")) {
            if (has(name, "III", "3")) return "⚡ Aux Mk3";
            if (has(name, "II", "2")) return "⚡ Aux Mk2";
            return "⚡ Aux Mk1";
        }
        if (name.contains("Reflector Fusion")) return "⚛ Reflector";
        if (name.startsWith("Advanced ")) name = "Adv. " + name.substring(9);
        else if (name.startsWith("Ultimate ")) name = "Ult. " + name.substring(9);
        else if (name.startsWith("Material Processing ")) name = "Mat. Proc. " + name.substring(20);
        return "▦ " + name;
    }

    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI"};

    // ---- large turbines ----

    private static int warnBorder(boolean warn, boolean hov) {
        return warn ? (hov ? 0xFFFFCC00 : 0xFFFFAA00) : (hov ? 0xFF58D3FF : 0xFF3D4B60);
    }

    private static void renderTurbineHeader(ClientDialogMachine dialog, GuiGraphics g, Font font, CoreModelNode node,
                                            int x, int y, int dialogW, int mouseX, int mouseY) {
        String rName = node.getRotorName();
        if (rName == null || rName.isEmpty() || rName.startsWith("Standard")) rName = tr("gui.gtcalcboard.rotor.standard");
        int eff = node.getRotorEfficiency();
        int pwr = node.getRotorPower();
        int holderBonus = CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node);
        int totalEff = CompatGregtechTurbines.getTotalTurbineEfficiency(node);
        CoreModelTypes.Voltage holderTier = CompatGregtechTurbines.getRotorHolderTier(node);
        CoreModelTypes.Voltage dynamoTier = CompatGregtechTurbines.getDynamoTier(node);
        int pmax = CompatGregtechPower.getMaxParallelCapacity(node);
        boolean bottleneck = CompatGregtechTurbines.isDynamoBottleneck(node);

        String pmaxText = "⚡ Pmax: " + pmax + (bottleneck ? " ⚠" : "");
        int pmaxW = Math.max(70, font.width(pmaxText) + 8);
        int pmaxX = x + dialogW - 10 - pmaxW;
        boolean pmaxHover = in(mouseX, mouseY, pmaxX, y + 28, pmaxW, 14);
        button(g, font, pmaxText, pmaxX, y + 28, pmaxW, 14,
                bottleneck ? (pmaxHover ? 0xFF5A3C1A : 0xFF3D2A14) : (pmaxHover ? 0xFF2A5288 : 0xFF1C304A),
                bottleneck ? (pmaxHover ? 0xFFFFCC00 : 0xFFFFAA00) : (pmaxHover ? 0xFF58D3FF : 0xFF35587A),
                bottleneck ? (pmaxHover ? 0xFFFFF0A0 : 0xFFFFD080) : (pmaxHover ? 0xFF58D3FF : 0xFFB0D0FF));
        int resetX = drawResetButton(g, font, pmaxX - 4, y, mouseX, mouseY);

        int maxInfoW = resetX - (x + 10) - 6;
        String bonus = holderBonus > 0 ? " §a(+" + holderBonus + "% -> " + totalEff + "%)" : "";
        String info = "§6~ §f" + rName + " §7| §b⏱ " + eff + "% §e⚡ " + pwr + "%" + bonus + formatRotorLifespan(node, false);
        if (font.width(info) > maxInfoW) {
            bonus = holderBonus > 0 ? " §a(+" + holderBonus + "%→" + totalEff + "%)" : "";
            info = "§6~ §f" + rName.replace("Turbine Rotor", "Rotor") + " §7| §b⏱" + eff + "% §e⚡" + pwr + "%" + bonus + formatRotorLifespan(node, true);
            if (font.width(info) > maxInfoW) info = font.plainSubstrByWidth(info, Math.max(16, maxInfoW - font.width("..."))) + "...";
        }
        boolean infoHover = mouseX >= x + 10 && mouseX <= resetX - 4 && mouseY >= y + 28 && mouseY <= y + 42;
        g.drawString(font, info, x + 10, y + 31, 0xFFFFFFFF, false);

        int by = y + 46;
        int bx = x + 10;
        boolean holderHover = in(mouseX, mouseY, bx, by, 100, 16);
        button(g, font, tr("gui.gtcalcboard.config.turbine_holder_tier", holderTier.getFormatCode() + holderTier.getName()), bx, by, 100, 16,
                holderHover ? 0xFF2A3548 : 0xFF1E2430, warnBorder(false, holderHover), 0xFFFFFFFF);
        bx += 104;
        boolean dynamoHover = in(mouseX, mouseY, bx, by, 100, 16);
        button(g, font, tr("gui.gtcalcboard.config.turbine_dynamo_tier", dynamoTier.getFormatCode() + dynamoTier.getName()), bx, by, 100, 16,
                dynamoHover ? 0xFF2A3548 : 0xFF1E2430, warnBorder(bottleneck, dynamoHover), 0xFFFFFFFF);
        bx += 104;
        boolean ampsHover = in(mouseX, mouseY, bx, by, 70, 16);
        button(g, font, tr("gui.gtcalcboard.config.turbine_dynamo_amps", CompatGregtechTurbines.getDynamoAmperage(node)), bx, by, 70, 16,
                ampsHover ? 0xFF2A3548 : 0xFF1E2430, warnBorder(bottleneck, ampsHover), 0xFFFFE066);
        bx += 74;

        CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
        boolean boostHover = false;
        if (adapter.supportsBoosterControl(node)) {
            Component boost = adapter.getBoosterDisplayComponent(node);
            String text = boost != null ? boost.getString() : "";
            int w = Math.max(105, font.width(text) + 8);
            boostHover = in(mouseX, mouseY, bx, by, w, 16);
            button(g, font, text, bx, by, w, 16, adapter.getBoosterBackgroundColor(node, boostHover),
                    adapter.getBoosterBorderColor(node, boostHover), adapter.getBoosterTextColor(node, boostHover));
        }

        List<Component> tt = new ArrayList<>();
        if (pmaxHover) {
            tt.add(lit("§6⚡ " + tr("gui.gtcalcboard.config.pmax_title") + ": §f" + pmax + "x"));
            if (bottleneck) {
                tt.add(lit("§c" + tr("gui.gtcalcboard.tooltip.pmax_dynamo_limited")));
                tt.add(lit(String.format(Locale.ROOT, "§7" + tr("gui.gtcalcboard.tooltip.pmax_holder_cap"), ClientGuiFormat.formatCompactNumber(CompatGregtechTurbines.getRotorHolderCapacity(node)), CompatGregtechTurbines.getRotorHolderMaxParallel(node))));
                tt.add(lit(String.format(Locale.ROOT, "§7" + tr("gui.gtcalcboard.tooltip.pmax_dynamo_cap"), ClientGuiFormat.formatCompactNumber(CompatGregtechTurbines.getDynamoMaxCapacity(node)), pmax)));
                tt.add(lit("§a" + tr("gui.gtcalcboard.tooltip.pmax_dynamo_tip")));
            } else {
                tt.add(lit("§a" + tr("gui.gtcalcboard.tooltip.pmax_fully_utilized")));
                tt.add(lit(String.format(Locale.ROOT, "§7" + tr("gui.gtcalcboard.tooltip.pmax_max_cap"), ClientGuiFormat.formatCompactNumber(CompatGregtechTurbines.getGeneratorMaxEUt(node)))));
            }
        } else if ((dynamoHover || ampsHover) && bottleneck) {
            tt.add(lit(String.format(Locale.ROOT, "§c" + tr("gui.gtcalcboard.tooltip.pmax_dynamo_bottleneck_hatch"),
                    ClientGuiFormat.formatCompactNumber(CompatGregtechTurbines.getDynamoMaxCapacity(node)), ClientGuiFormat.formatCompactNumber(CompatGregtechTurbines.getRotorHolderCapacity(node)))));
        } else if (infoHover) {
            tt.add(lit("§6~ §f" + rName));
            tt.add(lit(String.format(Locale.ROOT, "§7" + tr("gui.gtcalcboard.addon.rotor.efficiency"), eff + "%")));
            tt.add(lit(String.format(Locale.ROOT, "§7" + tr("gui.gtcalcboard.addon.rotor.power"), pwr + "%")));
            if (holderBonus > 0) tt.add(lit("§a+ " + tr("gui.gtcalcboard.config.holder_bonus_tooltip", holderBonus + "%", totalEff + "%")));
            if (CompatGregtechTurbines.hasRotorAddon(node)) appendRotorLifespanTooltip(tt, node);
        } else if (boostHover) {
            adapter.buildBoosterTooltip(node, tt);
        }
        if (!tt.isEmpty()) dialog.setDeferredTooltip(tt);
    }

    private static String formatRotorLifespan(CoreModelNode node, boolean compact) {
        if (!CompatGregtechTurbines.hasRotorAddon(node)) return "";
        double hours = CompatGregtechTurbines.calculateRotorLifespanHours(node);
        if (Double.isInfinite(hours) || hours <= 0) return "";
        return String.format(Locale.ROOT, compact ? " §7| §6⌛%.1fh" : " §7| §6⌛ %.1fh", hours);
    }

    private static void appendRotorLifespanTooltip(List<Component> tt, CoreModelNode node) {
        double hours = CompatGregtechTurbines.calculateRotorLifespanHours(node);
        double replacementRate = CompatGregtechTurbines.calculateRotorReplacementRatePerHour(node);
        tt.add(lit("§8§m------------------------"));
        tt.add(lit(String.format(Locale.ROOT, "§7" + tr("gui.gtcalcboard.tooltip.rotor_wear_rate") + ": §c-%,.2f dmg/s", CompatGregtechTurbines.calculateRotorWearPerSecond(node))));
        if (Double.isInfinite(hours) || hours <= 0) return;
        tt.add(lit(String.format(Locale.ROOT, "§7" + tr("gui.gtcalcboard.tooltip.rotor_lifespan") + ": §e%,.2f h", hours)));
        if (replacementRate > 0) {
            tt.add(lit(String.format(Locale.ROOT, "§7" + tr("gui.gtcalcboard.tooltip.rotor_replacement_rate") + ": §6%,.4f /h", replacementRate)));
        }
    }
}
