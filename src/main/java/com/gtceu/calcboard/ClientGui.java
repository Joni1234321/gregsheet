package com.gtceu.calcboard;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

public final class ClientGui {
    private ClientGui() {}

    /**
     * Dispatcher interface for command execution, modal dialog triggering, and graph actions.
     */
    public interface ActionDispatcher {

        void undo();

        void redo();

        void recordCommand(ApiHistory.Command cmd);

        void rebuildBoardWidgets();

        void markSummaryDirty();

        void showToast(Component message);

        boolean isAnyModalOpen();

        void closeScreen();

        void addNode(ApiModelNode node);

        void removeNode(ClientGuiNode widget);

        void flipSelectedNodes();

        void switchMachineWorkstation(ApiModelNode node, ResourceLocation newWs);

        void switchMachineWorkstation(ApiModelNode node, ResourceLocation newWs, String newMachineDisplayName);

        void switchNodeRecipe(ApiModelNode targetNode, ApiModelNode newRecipeTemplate);

        default void swapOre(ApiSolverOres.OreSlot slot, ApiSolverOres.OreChoice ore, String oreName) {}

        void createFrameFromSelection();

        void createSharedMachineFrameFromSelection();

        void createFrameAt(double canvasX, double canvasY);

        void createNoteAt(double canvasX, double canvasY);

        void addRerouteNodeAt(double canvasX, double canvasY);

        void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName);

        void groupNodesIntoModule(Set<String> targetNodeIds, String moduleName, ApiModelBox primaryFrame);

        void collapseFrameIntoModule(ApiModelBox frame);

        void bringNodeToFront(ApiModelNode node);

        void fitToView();

        default void arrangeBoard() {}

        void copyFlowAsPng();

        default void openWebDashboard() {}

        boolean scaleLoopToSteadyState(String targetNodeId);

        void openModuleSubPage(ApiModelNode moduleNode);

        void returnToParentPage();

        /**
         * Gives every unwired slot on a module sub-page its own module input or output pin.
         */
        default void addMissingModulePins() {}

        /**
         * Opens the right-click menu for a machine slot. Returns false when no menu is available.
         */
        default boolean openPortMenu(ClientGuiNode widget, boolean isInput, int portIndex) {
            return false;
        }

        void performAutoRatio();

        default void performAutoConnectForSelection() {}

        void performGroupIntoModule();

        void openSettingsDialog();

        void openQuickPageSwitcher();

        void openTemplateCloneDialog(ApiStoragePages.Page page);

        void openDeletePageDialog(int pageIndex, String pageName);

        void openDeleteMultiplePagesDialog(List<String> pageIds);

        void openTutorialExitDialog(int targetPageIndex);

        void openTutorialExitDialogForNewPage();

        void openExportFolderDialog(String folderPath);

        void openImportFolderDialog();

        void openImportFolderDialog(ApiStorageBlueprints.FolderBundle pkg);

        void openJunctionSupplyDialog(ApiModelNode node);

        default void openCrossPageSourceSearchDialog(ApiModelNode consumerNode, String initialPageId, String initialNodeId, java.util.function.BiConsumer<String, String> onSelect) {}

        void openMachineSelectorDialog(ApiModelNode node);

        void openMachineConfigDialog(ApiModelNode node);

        void openMachineConfigDialog(ApiModelNode node, ApiCatalogAddon.Category initialCategory);

        void openMachineConfigDialog(ApiModelNode node, ApiCatalogAddon.Category initialCategory, Runnable onCloseCallback);

        void openAutoConnectDialog();

        void openRecipeSwitchDialog(ApiModelNode node);

        default void openSwapOreDialog(ApiSolverOres.OreSlot slot) {}

        void openSharedFrameConfigDialog(ApiModelBox frame);

        void openFrameEditDialog(ApiModelBox frame);

        void openNoteEditDialog(ApiModelBox.Note note);

        void openTargetOutputRateDialog(ApiModelNode node, int outputIndex);

        void batchApplyPageTargetVoltage();

        default void openRecipeSearchForSharedFrame(ApiModelBox frame) {}

        default void openRecipeSearchForSharedFrameWithWireContext(ApiModelBox frame, ApiModelNode sourceNode, int sourcePortIdx, boolean sourceIsInput, com.gtceu.calcboard.ApiModelRecipe.Stack sourceStack, boolean shiftAutoRatio) {}
    }

    /**
     * Composite context interface aggregating viewport access, selection handling,
     * action dispatching, and component access for board sub-widgets.
     */
    public interface ScreenContext extends ViewportAccessor, SelectionHandler, ActionDispatcher {

        ApiModelGraph getGraph();

        ApiSolverSummary.Balance getCachedSummary();

        default ApiSolverSummary.Balance getActiveSummary() {
            return getCachedSummary();
        }

        List<ClientGuiNode> getNodeWidgets();

        ClientGuiNode findWidgetForNode(ApiModelNode node);

        ClientGuiNode findWidgetByNodeId(String nodeId);

        void openNodeInspector(ClientGuiNode widget);

        ClientGuiWidgets.FavoritesDock getFavoritesDockWidget();

        ClientGuiPages.Browser getPageBrowserDrawer();

        ClientGuiWidgets.HotkeyHud getHotkeyHudWidget();

        ClientGuiSummary getSummaryOverlay();

        ClientGuiToolbar getToolbarWidget();

        ClientGuiPages.Tabs getPageTabBar();

        ClientGuiWidgets.ActivityBar getLeftActivityBar();

        ClientGuiWidgets.StatusBar getStatusBar();

        ClientGuiWidgets.SelectionBar getSelectionToolbarWidget();

        ClientGuiWidgets.DetailsPanel getNodeInspectorPanel();

        ClientDialog getDialogManager();

        ClientGuiInput getCanvasHandler();

        ClientRender.Wires getWireRenderer();

        ClientSearchDialog getSearchDialog();

        ClientDialogBlueprints.Disk getDiskBlueprintsDialog();

        ClientDialogTotals getGlobalBalanceDialog();

        ClientDialogParts getMultiblockBOMDialog();

        ClientDialogBlueprints.Export getExportBlueprintDialog();

        ClientDialogBlueprints.Import getImportBlueprintDialog();

        ClientDialogPages.PatternBinding getPatternBindingDialog();

        ClientTutorialUi.Guide getGuideDialog();

        ClientDialogMachine getMachineConfigDialog();

        ClientDialogPages.Settings getPageSettingsDialog();

        default ApiStoragePages.Page getActiveBoardPage() {
            return com.gtceu.calcboard.ApiStorage.getInstance().getActivePage();
        }

        void openPageSettingsDialog(ApiStoragePages.Page page);

        void openPageSettingsDialog();

        default ClientDialogBatchRun getBatchRunDialog() { return null; }

        default void openBatchRunCalculator(com.gtceu.calcboard.ApiModelRecipe.Stack preselected, boolean isInput) {}

        default void openBatchRunCalculator() {
            openBatchRunCalculator(null, true);
        }

        default void openPage(String pageId) {}

        default void openPage(java.util.UUID pageId) {}

        default void openPageAndFocusNode(String pageId, String nodeId) {}

        void openTutorialLauncher();

        void onNodeInspectorOpened();

        void onNodeInspectorClosed();

        void onSummaryOverlayToggled();

        default Set<String> getEffectiveSelectedNodeIds() {
            return getEffectiveSelectedNodeIds(getGraph());
        }
    }

    /**
     * Handler interface managing element selection states, port selections, and clipboard operations.
     */
    public interface SelectionHandler {

        ClientGuiSelection getSelectionModel();

        Set<String> getSelectedNodeIds();

        Set<String> getSelectedNoteIds();

        Set<String> getSelectedFrameIds();

        boolean isNodeSelected(String id);

        boolean isNoteSelected(String id);

        boolean isFrameSelected(String id);

        void selectNode(String id, boolean multi);

        void deselectNode(String id);

        void selectNote(String id, boolean multi);

        void selectFrame(String id, boolean multi);

        void toggleSelectNode(String id);

        void toggleSelectNote(String id);

        void toggleSelectFrame(String id);

        Set<PortRef> getSelectedPorts();

        boolean isPortSelected(String nodeId, boolean isInput, int portIndex);

        boolean isPortSelected(PortRef port);

        boolean hasSelectedPorts();

        void selectPort(String nodeId, boolean isInput, int portIndex, boolean multi);

        void toggleSelectPort(String nodeId, boolean isInput, int portIndex);

        void selectPortRange(String nodeId, boolean isInput, int targetPortIndex);

        void clearPortSelection();

        void clearSelection();

        void selectAll();

        void deleteSelection();

        void copySelection();

        void pasteSelection(double canvasX, double canvasY);

        void cutSelection();

        void duplicateSelection();

        boolean isBoxSelecting();

        default Set<String> getEffectiveSelectedNodeIds(ApiModelGraph graph) {
            Set<String> result = new LinkedHashSet<>(getSelectedNodeIds());
            Set<String> frameIds = getSelectedFrameIds();
            if (graph == null || frameIds == null || frameIds.isEmpty()) {
                return result;
            }
            for (ApiModelBox frame : graph.getFrames()) {
                if (!frameIds.contains(frame.getId())) {
                    continue;
                }
                for (String nid : frame.getContainedNodeIds()) {
                    if (graph.getNode(nid) != null) {
                        result.add(nid);
                    }
                }
            }
            return result;
        }
    }

    /**
     * Accessor interface for board viewport geometry, panning, zooming, and coordinate transformations.
     */
    public interface ViewportAccessor {

        int getScreenWidth();

        int getScreenHeight();

        double getPanX();

        double getPanY();

        void setPanX(double panX);

        void setPanY(double panY);

        double getZoom();

        void setZoom(double zoom);

        double toCanvasX(double screenX);

        double toCanvasY(double screenY);

        double toScreenX(double canvasX);

        double toScreenY(double canvasY);

        double getLastMouseX();

        double getLastMouseY();

        double[] getScreenCenterCanvasPosition();

        int getDynamicLeftMargin();

        int getPageTabY();

        int getToolbarY();

        int getHeaderBottomY();

        int getFavoritesDockY();

        int getSummaryRightOffset();

        ViewportTransform getViewportTransform();
    }

    public static final class Scissor {

        private Scissor() {}

        public static void enableScissor(GuiGraphics graphics, int minX, int minY, int maxX, int maxY) {
            if (graphics == null) return;

            ViewportTransform transform = ClientGuiScreen.getCurrentTransform();
            if (transform != null && transform.isScaled()) {
                int gx1 = (int) Math.floor(transform.toGameX(minX));
                int gy1 = (int) Math.floor(transform.toGameY(minY));
                int gx2 = (int) Math.ceil(transform.toGameX(maxX));
                int gy2 = (int) Math.ceil(transform.toGameY(maxY));

                int clampedX2 = Math.max(gx1, gx2);
                int clampedY2 = Math.max(gy1, gy2);

                graphics.enableScissor(gx1, gy1, clampedX2, clampedY2);
                return;
            }

            int clampedMaxX = Math.max(minX, maxX);
            int clampedMaxY = Math.max(minY, maxY);
            graphics.enableScissor(minX, minY, clampedMaxX, clampedMaxY);
        }

        public static void disableScissor(GuiGraphics graphics) {
            if (graphics == null) return;
            graphics.disableScissor();
        }
    }

    /**
     * Viewport transformation engine decoupling the Calculator Board coordinate space
     * from Minecraft's global GUI scale.
     */
    public static class ViewportTransform {

        private int windowPhysW;
        private int windowPhysH;
        private int gameGuiScale;
        private int effectiveBoardScale;
        private double scaleRatio = 1.0;
        private int virtualWidth;
        private int virtualHeight;

        public ViewportTransform() {}

        public ViewportTransform(int gameGuiScale, int effectiveBoardScale, int windowPhysW, int windowPhysH) {
            this.gameGuiScale = Math.max(1, gameGuiScale);
            this.effectiveBoardScale = Math.max(1, effectiveBoardScale);
            this.windowPhysW = windowPhysW;
            this.windowPhysH = windowPhysH;
            this.scaleRatio = (double) this.effectiveBoardScale / (double) this.gameGuiScale;
            this.virtualWidth = Math.max(320, (int) Math.floor((double) windowPhysW / this.effectiveBoardScale));
            this.virtualHeight = Math.max(240, (int) Math.floor((double) windowPhysH / this.effectiveBoardScale));
        }

        public void update(Minecraft mc) {
            if (mc == null || mc.getWindow() == null) return;
            this.windowPhysW = mc.getWindow().getWidth();
            this.windowPhysH = mc.getWindow().getHeight();
            this.gameGuiScale = Math.max(1, (int) Math.round(mc.getWindow().getGuiScale()));

            ApiModelTypes.GuiScale pref = ApiStorage.getInstance().getBoardGuiScale();
            this.effectiveBoardScale = pref.resolveEffectiveScale(gameGuiScale, windowPhysW, windowPhysH);
            this.scaleRatio = (double) this.effectiveBoardScale / (double) this.gameGuiScale;

            this.virtualWidth = Math.max(320, (int) Math.floor((double) windowPhysW / this.effectiveBoardScale));
            this.virtualHeight = Math.max(240, (int) Math.floor((double) windowPhysH / this.effectiveBoardScale));
        }

        public boolean isScaled() {
            return Math.abs(scaleRatio - 1.0) > 1e-4;
        }

        public int getVirtualWidth() {
            return virtualWidth;
        }

        public int getVirtualHeight() {
            return virtualHeight;
        }

        public int getEffectiveBoardScale() {
            return effectiveBoardScale;
        }

        public int getGameGuiScale() {
            return gameGuiScale;
        }

        public double toVirtualX(double rawX) {
            return rawX / scaleRatio;
        }

        public double toVirtualY(double rawY) {
            return rawY / scaleRatio;
        }

        public float getRenderScale() {
            return (float) scaleRatio;
        }

        public double toGameX(double virtualX) {
            return toRawX(virtualX);
        }

        public double toGameY(double virtualY) {
            return toRawY(virtualY);
        }

        public double toRawX(double virtualX) {
            return virtualX * scaleRatio;
        }

        public double toRawY(double virtualY) {
            return virtualY * scaleRatio;
        }

        public void applyPose(PoseStack pose) {
            if (isScaled()) {
                pose.scale((float) scaleRatio, (float) scaleRatio, 1.0f);
            }
        }
    }

    /**
     * Utility helper to safely prompt a confirmation screen before opening external URIs in the platform browser.
     */
    public static final class ConfirmLink {

        private ConfirmLink() {}

        /**
         * Prompts the player with a confirmation dialog before opening an external URL.
         *
         * @param parent the parent screen to return to after confirmation or cancellation
         * @param url the external URL to open
         */
        public static void openExternalLink(Screen parent, String url) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return;

            Screen returnScreen = parent != null ? parent : mc.screen;
            mc.setScreen(new ConfirmLinkScreen(confirmed -> {
                if (confirmed) {
                    Util.getPlatform().openUri(URI.create(url));
                }
                mc.setScreen(returnScreen);
            }, url, true));
        }
    }

    public static final class RateParser {

        private static final Pattern FRACTION_PATTERN =
                Pattern.compile("^([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*/\\s*([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*([a-zA-Z]+)?$");

        private static final Pattern STANDARD_PATTERN =
                Pattern.compile("^([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*(mb|b|su)?\\s*(?:/\\s*([a-zA-Z]+))?$");

        private RateParser() {}

        public static OptionalDouble parseRate(String input, boolean isFluid, ApiModelTypes.RateUnit defaultUnit) {
            if (input == null) return OptionalDouble.empty();
            String trimmed = input.trim().toLowerCase(Locale.ROOT);
            if (trimmed.isEmpty()) return OptionalDouble.empty();

            OptionalDouble fractionResult = parseFraction(trimmed, defaultUnit);
            if (fractionResult.isPresent()) {
                return fractionResult;
            }

            return parseStandard(trimmed, isFluid, defaultUnit);
        }

        private static OptionalDouble parseFraction(String input, ApiModelTypes.RateUnit defaultUnit) {
            Matcher matcher = FRACTION_PATTERN.matcher(input);
            if (!matcher.matches()) return OptionalDouble.empty();

            double numerator = Double.parseDouble(matcher.group(1));
            double denominator = Double.parseDouble(matcher.group(2));
            if (denominator <= 0.00001 || numerator <= 0.0) return OptionalDouble.empty();

            String unitStr = matcher.group(3);
            double timeFactor = resolveTimeFactor(unitStr, defaultUnit);
            if (timeFactor <= 0.0) return OptionalDouble.empty();

            double ratePerSec = numerator / (denominator * timeFactor);
            return OptionalDouble.of(Math.max(0.0001, ratePerSec));
        }

        private static OptionalDouble parseStandard(String input, boolean isFluid, ApiModelTypes.RateUnit defaultUnit) {
            Matcher matcher = STANDARD_PATTERN.matcher(input);
            if (!matcher.matches()) return OptionalDouble.empty();

            double value = Double.parseDouble(matcher.group(1));
            if (value <= 0.0) return OptionalDouble.empty();

            String fluidUnit = matcher.group(2);
            double multiplier = resolveFluidMultiplier(fluidUnit, isFluid);

            String timeUnitStr = matcher.group(3);
            double timeFactor = resolveTimeFactor(timeUnitStr, defaultUnit);
            if (timeFactor <= 0.0) return OptionalDouble.empty();

            double ratePerSec = (value * multiplier) / timeFactor;
            return OptionalDouble.of(Math.max(0.0001, ratePerSec));
        }

        private static double resolveFluidMultiplier(String fluidUnit, boolean isFluid) {
            if (fluidUnit == null) return 1.0;
            return switch (fluidUnit) {
                case "b" -> 1000.0;
                case "mb" -> 1.0;
                default -> 1.0;
            };
        }

        private static double resolveTimeFactor(String timeUnitStr, ApiModelTypes.RateUnit defaultUnit) {
            if (timeUnitStr == null || timeUnitStr.isEmpty()) {
                if (defaultUnit == null || defaultUnit.isRecipeBatchMode()) {
                    return 1.0;
                }
                return defaultUnit.getFactor();
            }
            return switch (timeUnitStr) {
                case "s", "sec", "second" -> 1.0;
                case "min", "m", "minute" -> 60.0;
                case "h", "hr", "hour" -> 3600.0;
                case "d", "day" -> 86400.0;
                case "t", "tick" -> 0.05;
                default -> 1.0;
            };
        }
    }

    public static final class Colors {

        private static final int LUT_STEPS = 256;
        private static int cachedDefColor = 0;
        private static int cachedMatchedColor = 0;
        private static int[] cachedWireLut = null;

        private Colors() {}

        public record Oklab(float L, float a, float b) {}
        public record Oklch(float L, float C, float h) {}

        public static int interpolateOklab(int colorA, int colorB, float t) {
            if (t <= 0.0f) return colorA;
            if (t >= 1.0f) return colorB;
            if (colorA == colorB) return colorA;

            int a1 = (colorA >> 24) & 0xFF;
            int a2 = (colorB >> 24) & 0xFF;
            int alpha = Math.min(255, Math.max(0, Math.round((1.0f - t) * a1 + t * a2)));

            Oklab lab1 = sRgbToOklab(colorA);
            Oklab lab2 = sRgbToOklab(colorB);

            float l = (1.0f - t) * lab1.L() + t * lab2.L();
            float a = (1.0f - t) * lab1.a() + t * lab2.a();
            float b = (1.0f - t) * lab1.b() + t * lab2.b();

            return oklabToSRgb(alpha, l, a, b);
        }

        public static int interpolateOklch(int colorA, int colorB, float t) {
            if (t <= 0.0f) return colorA;
            if (t >= 1.0f) return colorB;
            if (colorA == colorB) return colorA;

            int a1 = (colorA >> 24) & 0xFF;
            int a2 = (colorB >> 24) & 0xFF;
            int alpha = Math.min(255, Math.max(0, Math.round((1.0f - t) * a1 + t * a2)));

            Oklch lch1 = oklabToOklch(sRgbToOklab(colorA));
            Oklch lch2 = oklabToOklch(sRgbToOklab(colorB));

            float l = (1.0f - t) * lch1.L() + t * lch2.L();
            float c = (1.0f - t) * lch1.C() + t * lch2.C();
            float h = interpolateHue(lch1, lch2, t);

            Oklab lab = oklchToOklab(l, c, h);
            return oklabToSRgb(alpha, lab.L(), lab.a(), lab.b());
        }

        public static int[] createOklabLut(int colorA, int colorB, int steps) {
            int safeSteps = Math.max(2, steps);
            int[] lut = new int[safeSteps];
            for (int i = 0; i < safeSteps; i++) {
                float t = (float) i / (float) (safeSteps - 1);
                lut[i] = interpolateOklab(colorA, colorB, t);
            }
            return lut;
        }

        public static synchronized int[] getWireColorLut(int defColor, int matchedColor) {
            if (cachedWireLut != null && cachedDefColor == defColor && cachedMatchedColor == matchedColor) {
                return cachedWireLut;
            }
            cachedDefColor = defColor;
            cachedMatchedColor = matchedColor;
            cachedWireLut = createOklabLut(defColor, matchedColor, LUT_STEPS);
            return cachedWireLut;
        }

        public static int getInterpolatedWireColor(int defColor, int matchedColor, float ratio) {
            if (ratio <= 0.0f) return defColor;
            if (ratio >= 1.0f) return matchedColor;
            int[] lut = getWireColorLut(defColor, matchedColor);
            int index = Math.min(LUT_STEPS - 1, Math.max(0, (int) (ratio * (LUT_STEPS - 1) + 0.5f)));
            return lut[index];
        }

        public static Oklab sRgbToOklab(int argb) {
            float r = ((argb >> 16) & 0xFF) / 255.0f;
            float g = ((argb >> 8) & 0xFF) / 255.0f;
            float b = (argb & 0xFF) / 255.0f;

            float rLin = sRgbToLinear(r);
            float gLin = sRgbToLinear(g);
            float bLin = sRgbToLinear(b);

            float l = 0.4122214708f * rLin + 0.5363325363f * gLin + 0.0514459929f * bLin;
            float m = 0.2119034982f * rLin + 0.6806995451f * gLin + 0.1073969566f * bLin;
            float s = 0.0883024619f * rLin + 0.2817188376f * gLin + 0.6299787005f * bLin;

            float lRoot = (float) Math.cbrt(l);
            float mRoot = (float) Math.cbrt(m);
            float sRoot = (float) Math.cbrt(s);

            float L = 0.2104542553f * lRoot + 0.7936177850f * mRoot - 0.0040720468f * sRoot;
            float a = 1.9779984951f * lRoot - 2.4285922050f * mRoot + 0.4505937099f * sRoot;
            float bLab = 0.0259040371f * lRoot + 0.7827717662f * mRoot - 0.8086757660f * sRoot;

            return new Oklab(L, a, bLab);
        }

        public static int oklabToSRgb(int alpha, float L, float a, float b) {
            float lRoot = L + 0.3963377774f * a + 0.2158037573f * b;
            float mRoot = L - 0.1055613458f * a - 0.0638541728f * b;
            float sRoot = L - 0.0894841775f * a - 1.2914855480f * b;

            float l = lRoot * lRoot * lRoot;
            float m = mRoot * mRoot * mRoot;
            float s = sRoot * sRoot * sRoot;

            float rLin = +4.0767439362f * l - 3.3077115913f * m + 0.2309699292f * s;
            float gLin = -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s;
            float bLin = -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s;

            int r = clampChannel(linearToSRgb(rLin));
            int g = clampChannel(linearToSRgb(gLin));
            int bChannel = clampChannel(linearToSRgb(bLin));

            return (alpha << 24) | (r << 16) | (g << 8) | bChannel;
        }

        public static Oklch oklabToOklch(Oklab lab) {
            float c = (float) Math.hypot(lab.a(), lab.b());
            float h = (float) Math.atan2(lab.b(), lab.a());
            return new Oklch(lab.L(), c, h);
        }

        public static Oklab oklchToOklab(float L, float C, float h) {
            float a = C * (float) Math.cos(h);
            float b = C * (float) Math.sin(h);
            return new Oklab(L, a, b);
        }

        private static float interpolateHue(Oklch c1, Oklch c2, float t) {
            if (c1.C() < 1e-4f) return c2.h();
            if (c2.C() < 1e-4f) return c1.h();

            float diff = c2.h() - c1.h();
            float twoPi = 2.0f * (float) Math.PI;
            if (diff > Math.PI) {
                diff -= twoPi;
            } else if (diff < -Math.PI) {
                diff += twoPi;
            }
            return c1.h() + t * diff;
        }

        private static float sRgbToLinear(float c) {
            return (c <= 0.04045f) ? (c / 12.92f) : (float) Math.pow((c + 0.055f) / 1.055f, 2.4);
        }

        private static float linearToSRgb(float c) {
            return (c <= 0.0031308f) ? (12.92f * c) : (1.055f * (float) Math.pow(c, 1.0f / 2.4f) - 0.055f);
        }

        private static int clampChannel(float c) {
            return Math.min(255, Math.max(0, Math.round(c * 255.0f)));
        }
    }

    /**
     * Real-time rendering and computation profiler for F3 Debug HUD.
     * Tracks per-subsystem frame times using Exponential Moving Average (EMA).
     */
    public static class Profiler {

        private static final Profiler INSTANCE = new Profiler();

        public static Profiler getInstance() {
            return INSTANCE;
        }

        private final Map<String, SubsystemTimer> timers = new LinkedHashMap<>();
        private long frameStartNano = 0;
        private long currentSectionStartNano = 0;
        private String currentSectionName = null;
        private double totalFrameTimeMs = 0.0;
        private int fps = 60;
        private int frameCounter = 0;
        private long lastFpsUpdateNano = 0;

        private static class SubsystemTimer {
            double emaDurationMs = 0.0;
        }

        public void startFrame() {
            frameStartNano = System.nanoTime();
            currentSectionStartNano = frameStartNano;
            currentSectionName = null;

            frameCounter++;
            if (frameStartNano - lastFpsUpdateNano >= 1_000_000_000L) {
                fps = frameCounter;
                frameCounter = 0;
                lastFpsUpdateNano = frameStartNano;
            }
        }

        public void startSection(String sectionName) {
            long now = System.nanoTime();
            if (currentSectionName != null) {
                recordSection(currentSectionName, now - currentSectionStartNano);
            }
            currentSectionName = sectionName;
            currentSectionStartNano = now;
        }

        public void endSection() {
            long now = System.nanoTime();
            if (currentSectionName != null) {
                recordSection(currentSectionName, now - currentSectionStartNano);
                currentSectionName = null;
            }
            currentSectionStartNano = now;
        }

        public void endFrame() {
            endSection();
            long now = System.nanoTime();
            double frameMs = (now - frameStartNano) / 1_000_000.0;
            totalFrameTimeMs = totalFrameTimeMs == 0.0 ? frameMs : (totalFrameTimeMs * 0.85 + frameMs * 0.15);
        }

        private void recordSection(String name, long elapsedNano) {
            double ms = elapsedNano / 1_000_000.0;
            SubsystemTimer timer = timers.computeIfAbsent(name, k -> new SubsystemTimer());
            timer.emaDurationMs = timer.emaDurationMs == 0.0 ? ms : (timer.emaDurationMs * 0.85 + ms * 0.15);
        }

        public void render(GuiGraphics graphics, Font font, int screenWidth, int screenHeight, int bottomOffset) {
            int panelW = 160;
            int rowH = 11;
            int headerH = 16;
            int panelH = headerH + (timers.size() + 1) * rowH + 6;

            int x = screenWidth - panelW - 8;
            int y = screenHeight - bottomOffset - panelH - 4;

            renderBackground(graphics, x, y, panelW, panelH);
            renderHeader(graphics, font, x, y, panelW);
            renderSectionRows(graphics, font, x, y + headerH + 2, panelW, rowH);
        }

        private void renderBackground(GuiGraphics graphics, int x, int y, int w, int h) {
            graphics.fill(x, y, x + w, y + h, 0xDD0B1120);
            graphics.renderOutline(x, y, w, h, 0xFF334155);
        }

        private void renderHeader(GuiGraphics graphics, Font font, int x, int y, int w) {
            graphics.fill(x + 1, y + 1, x + w - 1, y + 15, 0xEE1E293B);
            String title = "⚙ " + Component.translatable("gui.gtcalcboard.debug.profiler_title").getString();
            String fpsStr = fps + " FPS";
            graphics.drawString(font, title, x + 6, y + 4, 0xFF38BDF8, false);
            graphics.drawString(font, fpsStr, x + w - font.width(fpsStr) - 6, y + 4, 0xFF94A3B8, false);
        }

        private void renderSectionRows(GuiGraphics graphics, Font font, int startX, int startY, int w, int rowH) {
            int curY = startY;
            for (Map.Entry<String, SubsystemTimer> entry : timers.entrySet()) {
                renderMetricRow(graphics, font, startX, curY, w, entry.getKey(), entry.getValue().emaDurationMs);
                curY += rowH;
            }

            graphics.fill(startX + 4, curY + 1, startX + w - 4, curY + 2, 0xFF334155);
            curY += 3;
            String totalLabel = Component.translatable("gui.gtcalcboard.debug.total_frame").getString();
            renderMetricRow(graphics, font, startX, curY, w, totalLabel, totalFrameTimeMs);
        }

        private void renderMetricRow(GuiGraphics graphics, Font font, int x, int y, int w, String label, double ms) {
            int color = (ms < 1.0) ? 0xFF4ADE80 : ((ms < 4.0) ? 0xFFFACC15 : 0xFFF87171);
            String valStr = String.format(java.util.Locale.ROOT, "%.2f ms", ms);

            graphics.drawString(font, label, x + 6, y, 0xFFCBD5E1, false);
            graphics.drawString(font, valStr, x + w - font.width(valStr) - 6, y, color, false);
        }
    }

    /**
     * Immutable reference identifying a specific port on a node.
     *
     * @param nodeId     The ID of the owner node.
     * @param isInput    True for input port, false for output port.
     * @param portIndex  The zero-based index of the port.
     */
    public record PortRef(String nodeId, boolean isInput, int portIndex) {

        public PortRef {
            Objects.requireNonNull(nodeId, "nodeId cannot be null");
        }

        public static PortRef of(String nodeId, boolean isInput, int portIndex) {
            return new PortRef(nodeId, isInput, portIndex);
        }
    }

    /** Pure geometry and allocation policy, independent of the window's GUI scale. */
    public static final class ImageBounds {
        public static final int SCALE = 2;
        public static final int PADDING = 24;
        public static final long MAX_PIXELS = 16_777_216L;
        private double left = Double.POSITIVE_INFINITY;
        private double top = Double.POSITIVE_INFINITY;
        private double right = Double.NEGATIVE_INFINITY;
        private double bottom = Double.NEGATIVE_INFINITY;

        public void include(double x, double y, double width, double height) {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(width)
                    || !Double.isFinite(height) || width < 0 || height < 0
                    || !Double.isFinite(x + width) || !Double.isFinite(y + height)) {
                throw new IllegalArgumentException("Invalid flow geometry");
            }
            left = Math.min(left, x);
            top = Math.min(top, y);
            right = Math.max(right, x + width);
            bottom = Math.max(bottom, y + height);
        }

        public Plan plan(int maxTextureSize) {
            if (left == Double.POSITIVE_INFINITY) throw new IllegalArgumentException("empty");
            double x = Math.floor(left) - PADDING;
            double y = Math.floor(top) - PADDING;
            double w = (Math.ceil(right) + PADDING - x) * SCALE;
            double h = (Math.ceil(bottom) + PADDING - y) * SCALE;
            // Never silently shrink labels to fit an allocation limit.
            if (w > maxTextureSize || h > maxTextureSize || w * h > MAX_PIXELS
                    || w < 1 || h < 1) throw new IllegalArgumentException("too_large");
            return new Plan(x, y, (int) w, (int) h);
        }

        public record Plan(double left, double top, int width, int height) {}
    }

    /** Isolates desktop AWT from Minecraft's forced headless JVM, without external utilities. */
    public static final class PngClipboard {
        private static volatile Process owner;
        private static Path helper;
        private PngClipboard() {}

        static {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                if (owner != null) owner.destroy();
            }, "gtcalcboard-clipboard-shutdown"));
        }

        public static synchronized void copy(byte[] png) throws IOException, InterruptedException {
            if (helper == null) {
                Path directory = Files.createTempDirectory("gtcalcboard-clipboard-");
                directory.toFile().deleteOnExit();
                Path jar = directory.resolve("clipboard.jar");
                jar.toFile().deleteOnExit();
                try (InputStream resource = PngClipboard.class.getResourceAsStream("/gtcalcboard-clipboard.jar")) {
                    if (resource == null) throw new IOException("Clipboard helper missing from mod JAR");
                    Files.copy(resource, jar);
                }
                helper = jar;
            }
            String executable = System.getProperty("os.name", "").startsWith("Windows") ? "java.exe" : "java";
            Path java = Path.of(System.getProperty("java.home"), "bin", executable);
            Process next = new ProcessBuilder(java.toString(), "-Xmx256m", "-Djava.awt.headless=false",
                    "-jar", helper.toString(), Long.toString(ProcessHandle.current().pid()))
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            boolean ready = false;
            try {
                try (OutputStream input = next.getOutputStream()) { input.write(png); }
                BufferedReader output = new BufferedReader(new InputStreamReader(next.getInputStream(), StandardCharsets.UTF_8));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                while (System.nanoTime() < deadline && next.isAlive()) {
                    if (output.ready()) {
                        if ("READY".equals(output.readLine())) { ready = true; break; }
                    }
                    Thread.sleep(25);
                }
                if (!ready) throw new IOException("Desktop image clipboard helper failed or timed out");
                Process previous = owner;
                owner = next;
                if (previous != null) previous.destroy();
            } finally {
                if (!ready) next.destroyForcibly();
            }
        }
    }

    /** Off-screen full-page export. The live screen is never panned, resized, or deselected. */
    public static final class PngExporter {
        // Accessed only on the Minecraft thread; also prevents queued captures retaining large images.
        private static boolean busy;
        private PngExporter() {}

        public static void request(ClientGuiScreen screen) {
            if (busy) { toast("gui.gtcalcboard.png.busy"); return; }
            // Run at the start of a subsequent frame, outside the toolbar's active render batch.
            screen.requestPngCapture();
            toast("gui.gtcalcboard.png.working");
        }

        public static void capture(ClientGuiScreen screen) {
            if (busy) return;
            busy = true;
            try {
                RenderSystem.assertOnRenderThread();
                var graph = screen.getGraph();
                List<ClientGuiNode> nodes = graph.getNodes().stream()
                        .filter(n -> !graph.isNodeInFoldedOrEmbeddedFrame(n.getId()))
                        .map(n -> new ClientGuiNode(n, screen)).toList();
                var widgets = nodes.stream().collect(java.util.stream.Collectors.toMap(n -> n.getNode().getId(), n -> n));
                ImageBounds bounds = new ImageBounds();
                for (ClientGuiNode node : nodes) {
                    bounds.include(node.getNode().getPosX(), node.getNode().getPosY(), node.getWidth(), node.getHeight());
                }
                for (var frame : graph.getFrames()) {
                    double height = frame.getHeight();
                    if (frame.isSharedMachineFrame() && frame.isFolded()) {
                        height = 70 + Math.max(1, ApiSolverTopology.aggregateFoldedPorts(graph, frame).maxPortCount()) * 18;
                    }
                    bounds.include(frame.getPosX(), frame.getPosY(), frame.getWidth(), height);
                }
                for (var note : graph.getStickyNotes()) {
                    bounds.include(note.getPosX(), note.getPosY(), note.getWidth(), note.getHeight());
                }
                float[] cp = new float[4];
                for (var edge : graph.getConnections()) {
                    var p = ClientRender.Wires.resolveWireEndpointsForWidgets(graph, n -> widgets.get(n.getId()), edge);
                    if (p == null || p.isInternalCull()) continue;
                    ClientRender.Connections.computeControlPoints(p.x1(), p.y1(), p.x2(), p.y2(), p.fromDirX(), p.toDirX(), cp);
                    // A Bezier lies inside the convex hull of its endpoints and control points.
                    bounds.include(p.x1(), p.y1(), 0, 0);
                    bounds.include(p.x2(), p.y2(), 0, 0);
                    bounds.include(cp[0], cp[1], 0, 0);
                    bounds.include(cp[2], cp[3], 0, 0);
                }
                var plan = bounds.plan(RenderSystem.maxSupportedTextureSize());
                NativeImage image = render(screen, nodes, plan);
                CompletableFuture.runAsync(() -> finish(image, plan));
            } catch (IllegalArgumentException e) {
                busy = false;
                if ("empty".equals(e.getMessage()) || "too_large".equals(e.getMessage())) {
                    toast("empty".equals(e.getMessage()) ? "gui.gtcalcboard.png.empty" : "gui.gtcalcboard.png.too_large");
                } else {
                    CalcBoard.LOGGER.error("Invalid flow geometry during PNG capture", e);
                    toast("gui.gtcalcboard.png.failed");
                }
            } catch (Exception | OutOfMemoryError e) {
                busy = false;
                CalcBoard.LOGGER.error("Flow PNG capture failed", e);
                toast("gui.gtcalcboard.png.failed");
            }
        }

        private static NativeImage render(ClientGuiScreen screen, List<ClientGuiNode> nodes, ImageBounds.Plan plan) {
            Minecraft mc = Minecraft.getInstance();
            Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
            VertexSorting sorting = RenderSystem.getVertexSorting();
            var modelView = RenderSystem.getModelViewStack();
            int[] viewport = new int[4];
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            int drawTarget = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int readTarget = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
            int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
            int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
            float[] shaderColor = RenderSystem.getShaderColor().clone();
            int depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
            boolean depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
            boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
            boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            int[] scissorBox = new int[4];
            GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox);
            TextureTarget target = null;
            GuiGraphics graphics = null;
            modelView.pushPose();
            try (var scope = new ClientRender.ExportScope()) {
                RenderSystem.disableScissor();
                target = new TextureTarget(plan.width(), plan.height(), true, Minecraft.ON_OSX);
                target.setClearColor(0.055f, 0.065f, 0.085f, 1.0f);
                target.clear(Minecraft.ON_OSX);
                target.bindWrite(true);
                modelView.setIdentity();
                modelView.translate(0, 0, -11000);
                RenderSystem.applyModelViewMatrix();
                RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, plan.width(), plan.height(), 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
                graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
                RenderSystem.setShaderColor(1, 1, 1, 1);
                RenderSystem.depthMask(true);
                graphics.pose().scale(ImageBounds.SCALE, ImageBounds.SCALE, 1);
                graphics.pose().translate(-plan.left(), -plan.top(), 0);
                var graph = screen.getGraph();
                double left = plan.left(), top = plan.top();
                double right = left + plan.width() / (double) ImageBounds.SCALE;
                double bottom = top + plan.height() / (double) ImageBounds.SCALE;
                // Coordinates outside the content avoid hover effects, including negative-position boards.
                double mouse = -Double.MAX_VALUE;
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(GL11.GL_LEQUAL);
                ClientRenderBox.renderFrames(graphics, graph, mouse, mouse, null, Set.of(), left, right, top, bottom);
                ClientRender.Notes.renderNotes(graphics, graph, mouse, mouse, Set.of(), left, right, top, bottom);
                var widgets = nodes.stream().collect(java.util.stream.Collectors.toMap(n -> n.getNode().getId(), n -> n));
                new ClientRender.Wires().renderWires(graphics, screen, graph, mouse, mouse, left, right, top, bottom,
                        ImageBounds.SCALE, n -> widgets.get(n.getId()));
                for (int i = 0; i < nodes.size(); i++) {
                    graphics.pose().pushPose();
                    graphics.pose().translate(0, 0, 1 + i * Math.min(0.5f, 1000.0f / nodes.size()));
                    nodes.get(i).render(graphics, Integer.MIN_VALUE, Integer.MIN_VALUE, 0);
                    graphics.pose().popPose();
                }
                graphics.flush();
                return Screenshot.takeScreenshot(target);
            } finally {
                try {
                    // Do not leave partial export batches to be drawn into the next on-screen frame.
                    if (graphics != null) graphics.flush();
                } finally {
                    if (target != null) target.destroyBuffers();
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawTarget);
                    GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readTarget);
                    RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
                    modelView.popPose();
                    RenderSystem.applyModelViewMatrix();
                    RenderSystem.setProjectionMatrix(projection, sorting);
                    RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3]);
                    RenderSystem.depthFunc(depthFunction);
                    RenderSystem.depthMask(depthWrite);
                    RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
                    if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
                    if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
                    if (scissor) RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
                    else RenderSystem.disableScissor();
                }
            }
        }

        private static void finish(NativeImage image, ImageBounds.Plan plan) {
            try (image) {
                byte[] png = image.asByteArray();
                try {
                    PngClipboard.copy(png);
                    notifyResult("gui.gtcalcboard.png.copied", plan.width(), plan.height());
                } catch (Exception | LinkageError e) {
                    // Headless launchers, clipboard ownership, and unsupported desktop backends can fail.
                    Path directory = Minecraft.getInstance().gameDirectory.toPath().resolve("screenshots/gtcalcboard");
                    Files.createDirectories(directory);
                    Path file = Files.createTempFile(directory, "flow-", ".png");
                    Files.write(file, png);
                    CalcBoard.LOGGER.warn("Image clipboard unavailable; saved flow to {}", file, e);
                    notifyResult("gui.gtcalcboard.png.saved", file.toAbsolutePath().toString());
                }
            } catch (Exception | OutOfMemoryError e) {
                CalcBoard.LOGGER.error("Flow PNG encoding/copy failed", e);
                notifyResult("gui.gtcalcboard.png.failed");
            } finally {
                Minecraft.getInstance().execute(() -> busy = false);
            }
        }

        private static void toast(String key, Object... args) {
            ClientGuiWidgets.Notice.show(Component.translatable(key, args));
        }
        private static void notifyResult(String key, Object... args) {
            Minecraft.getInstance().execute(() -> toast(key, args));
        }
    }
}
