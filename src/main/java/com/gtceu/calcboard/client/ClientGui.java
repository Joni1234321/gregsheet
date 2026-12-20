package com.gtceu.calcboard.client;
import com.gtceu.calcboard.CalcBoardMod;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import net.minecraft.Util;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.commands.*;
import net.minecraft.world.level.storage.LevelResource;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.lwjgl.opengl.*;
import com.google.gson.*;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.*;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
import net.minecraft.sounds.*;
public final class ClientGui {
    private ClientGui() {}
    /** How far, in GUI pixels, a press must move before it drags instead of clicking: cards, Boxes, notes, the marquee, right-click panning, wires and page rows. */
    public static final int DRAG_SLOP = 6;
    /** Whether the mouse has gone {@link #DRAG_SLOP} GUI pixels from where it was pressed. */
    public static boolean pastSlop(double startX, double startY, double x, double y) { return Math.max(Math.abs(x - startX), Math.abs(y - startY)) >= DRAG_SLOP; }

    public static final class Scissor {
        private Scissor() {}

        public static void enableScissor(GuiGraphics graphics, int minX, int minY, int maxX, int maxY) {
            ViewportTransform transform = ClientGuiScreen.getCurrentTransform();
            if (transform != null && transform.isScaled()) {
                int gx1 = (int) Math.floor(transform.toGameX(minX));
                int gy1 = (int) Math.floor(transform.toGameY(minY));
                int gx2 = (int) Math.ceil(transform.toGameX(maxX));
                int gy2 = (int) Math.ceil(transform.toGameY(maxY));
                graphics.enableScissor(gx1, gy1, Math.max(gx1, gx2), Math.max(gy1, gy2));
            }
            else { graphics.enableScissor(minX, minY, Math.max(minX, maxX), Math.max(minY, maxY)); }
        }
    }

    /** Viewport transformation engine decoupling the Calculator Board coordinate space from Minecraft's global GUI scale. */
    /** Screen pixels per GUI unit where the pose stands now. */
    public static double pixels(GuiGraphics graphics) { return Minecraft.getInstance().getWindow().getGuiScale() * graphics.pose().last().pose().m00(); }

    /** The text scale nearest s at which each pixel of Minecraft's font covers whole screen pixels, so it stays sharp; s itself when that is under one pixel. */
    public static float crisp(GuiGraphics graphics, float s) { double px = pixels(graphics); return px * s < 1 ? s : (float) (Math.round(px * s) / px); }

    public static class ViewportTransform {
        private double scaleRatio = 1.0;
        public int virtualWidth;
        public int virtualHeight;

        public void update(Minecraft mc) {
            if (mc == null || mc.getWindow() == null) return;
            int windowW = mc.getWindow().getWidth();
            int windowH = mc.getWindow().getHeight();
            int gameGuiScale = Math.max(1, (int) Math.round(mc.getWindow().getGuiScale()));
            int boardScale = CoreStorage.getInstance().getBoardGuiScale().resolveEffectiveScale(gameGuiScale, windowW, windowH);
            this.scaleRatio = (double) boardScale / gameGuiScale;
            this.virtualWidth = Math.max(320, (int) Math.floor((double) windowW / boardScale));
            this.virtualHeight = Math.max(240, (int) Math.floor((double) windowH / boardScale));
        }

        /** Screen pixels per board GUI unit: the board's whole-number UI scale. */
        public double pixels() { return Minecraft.getInstance().getWindow().getGuiScale() * scaleRatio; }
        public boolean isScaled() { return Math.abs(scaleRatio - 1.0) > EPS; }
        public double toVirtualX(double rawX) { return rawX / scaleRatio; }
        public double toVirtualY(double rawY) { return rawY / scaleRatio; }
        public double toGameX(double virtualX) { return virtualX * scaleRatio; }
        public double toGameY(double virtualY) { return virtualY * scaleRatio; }

        public void applyPose(PoseStack pose) {
            if (isScaled()) { pose.scale((float) scaleRatio, (float) scaleRatio, 1.0f); }
        }
    }

    /** Utility helper to safely prompt a confirmation screen before opening external URIs in the platform browser. */
    public static final class ConfirmLink {
        private ConfirmLink() {}

        public static void openExternalLink(Screen parent, String url) {
            Minecraft mc = Minecraft.getInstance();
            Screen returnScreen = parent != null ? parent : mc.screen;
            mc.setScreen(new ConfirmLinkScreen(confirmed -> {
                if (confirmed) { Util.getPlatform().openUri(URI.create(url)); }
                mc.setScreen(returnScreen);
            }, url, true));
        }
    }

    public static final class RateParser {
        private static final Pattern FRACTION_PATTERN = Pattern.compile("^([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*/\\s*([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*([a-zA-Z]+)?$");
        private static final Pattern STANDARD_PATTERN = Pattern.compile("^([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*(mb|b|su)?\\s*(?:/\\s*([a-zA-Z]+))?$");
        private RateParser() {}

        public static OptionalDouble parseRate(String input, Toggle isFluid, CoreModelTypes.RateUnit defaultUnit) {
            if (input == null) return OptionalDouble.empty();
            String trimmed = lower(input.trim());
            if (trimmed.isEmpty()) return OptionalDouble.empty();
            Matcher fraction = FRACTION_PATTERN.matcher(trimmed);
            if (fraction.matches()) {
                double numerator = Double.parseDouble(fraction.group(1));
                double denominator = Double.parseDouble(fraction.group(2));
                if (denominator > 0.00001 && numerator > 0.0) { return OptionalDouble.of(Math.max(EPS, numerator / (denominator * resolveTimeFactor(fraction.group(3), defaultUnit)))); }
            }
            Matcher standard = STANDARD_PATTERN.matcher(trimmed);
            if (!standard.matches()) return OptionalDouble.empty();
            double value = Double.parseDouble(standard.group(1));
            if (value <= 0.0) return OptionalDouble.empty();
            double multiplier = "b".equals(standard.group(2)) ? 1000.0 : 1.0;
            return OptionalDouble.of(Math.max(EPS, value * multiplier / resolveTimeFactor(standard.group(3), defaultUnit)));
        }

        private static double resolveTimeFactor(String timeUnitStr, CoreModelTypes.RateUnit defaultUnit) {
            if (blank(timeUnitStr)) {
                if (defaultUnit == null || defaultUnit.isRecipeBatchMode()) { return 1.0; }
                return defaultUnit.factor;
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

    /** The board's colours, matching the web board's (web/style.css and C in web/js/draw.js). */
    public static final class Theme {
        public static final int CANVAS = 0xFF1C1C1E;
        public static final int DOT = 0xFF2C2C31;
        public static final int PANEL = 0xFF202023;
        public static final int BAR = 0xFF18181A;
        public static final int LINE = 0xFF2E2E33;
        public static final int ROW_HOVER = 0xFF333339;
        public static final int CARD = 0xFF26272B;
        public static final int CARD_LINE = 0xFF3A3B41;
        public static final int HOVER_LINE = 0xFF5A5C64;
        public static final int SELECTED = 0xFFE0A84A;
        public static final int SLOT = 0xFF1D1D20;
        public static final int SLOT_LINE = 0xFF34353A;
        public static final int TEXT = 0xFFE6E6E9;
        public static final int MUTED = 0xFF9B9BA3;
        public static final int FAINT = 0xFF6C6C74;
        public static final int INPUT = 0xFF7AA7FF;
        public static final int OUTPUT = 0xFFF2A65A;
        public static final int POWER = 0xFF7FCF6A;
        public static final int PROBLEM = 0xFFE5534B;
        public static final int MODULE = 0xFFA58BD8;
        public static final int VOIDED = 0xFFC084FC;
        public static final int WIRE_ITEM = 0xFF8A8F99;
        public static final int WIRE_FLUID = 0xFF5FA8C8;
        /** Power wires and their rail: steam to steam machines and turbines. */
        public static final int WIRE_POWER = 0xFFF2D03B;
        /** Dims what is behind a pop-up. */
        public static final int SHADE = 0x77000000;
        public static final int FUSION = 0xFFD07CE6;
        /** Runs, but not at full speed all the time. */
        public static final int CAUTION = 0xFFE6D05A;
        /** Card and box fill of a machine that can't run. */
        public static final int PROBLEM_FILL = 0xFF2E2426;
        private Theme() {}

        /** Hover look for anything clickable: a lighter fill with a light outline. Draw it before the thing's text or icon. */
        public static void hoverBox(GuiGraphics g, int x, int y, int w, int h) {
            g.fill(x, y, x + w, y + h, ROW_HOVER);
            g.renderOutline(x, y, w, h, HOVER_LINE);
        }

        /** The same colour with a new alpha, 0 to 255. */
        public static int alpha(int color, int alpha) { return (alpha << 24) | (color & 0x00FFFFFF); }

        /** Tier colours as on the GTNH wiki's tier labels. */
        public static int tier(CoreModelTypes.Voltage tier) {
            if (tier == null) return MUTED;
            return switch (tier) {
                case ULV -> 0xFFC8C8C8;
                case LV -> 0xFF8C8C8C;
                case MV -> 0xFFFF8C1A;
                case HV -> 0xFFFFD21E;
                case EV -> 0xFF555555;
                case IV -> 0xFF3D5AFE;
                case LuV -> 0xFFF02CF0;
                case ZPM -> 0xFF2EC8C8;
                case UV -> 0xFF1E8C1E;
                case UHV -> 0xFF8B1A1A;
                case UEV -> 0xFF7A1F8C;
                case UIV -> 0xFF1A1AB4;
                case UXV -> 0xFFFF5A1F;
                case OpV -> 0xFFD22828;
                case MAX -> 0xFFBDB76B;
            };
        }
    }

    /**
     * Tier labels that look like the GTNH wiki's: light body with a thin grey border, a shaded stripe of the tier
     * colour on the left, and the name in bold dark text. Each tier's label is drawn once as a picture with Java's
     * own 2D drawing, then shown as plain coloured blocks. Not as text or a texture: the Dark Mode Everywhere mod
     * recolours both, which turned the dark name white. A null tier is "Auto", striped with every tier's colour.
     */
    public static final class TierLabel {
        public static final int HEIGHT = 10;
        /** Picture pixels per board pixel, so the label stays sharp when the board is zoomed or scaled up. */
        private static final int RES = 4;
        private record Run(int y, int x0, int x1, int argb) {}
        private record Picture(int width, List<Run> runs) {}
        private static final Map<String, Picture> CACHE = new java.util.concurrent.ConcurrentHashMap<>();
        private TierLabel() {}
        /** Width in board pixels. */
        public static int width(CoreModelTypes.Voltage tier) { return picture(tier).width(); }

        /** Draws the label with its top left at x, y. Returns its width. */
        public static int draw(net.minecraft.client.gui.GuiGraphics graphics, CoreModelTypes.Voltage tier, int x, int y) {
            Picture picture = picture(tier);
            graphics.pose().pushPose();
            graphics.pose().translate(x, y, 0);
            graphics.pose().scale(1.0f / RES, 1.0f / RES, 1.0f);
            graphics.drawManaged(() -> { for (Run run : picture.runs()) graphics.fill(run.x0(), run.y(), run.x1(), run.y() + 1, run.argb()); });
            graphics.pose().popPose();
            return picture.width();
        }

        private static Picture picture(CoreModelTypes.Voltage tier) { return CACHE.computeIfAbsent(tier == null ? "Auto" : tier.name(), n -> make(tier)); }

        private static Picture make(CoreModelTypes.Voltage tier) {
            String name = tier == null ? "Auto" : tier.name();
            java.awt.Font font = new java.awt.Font("Arial", java.awt.Font.BOLD, 8 * RES);
            java.awt.image.BufferedImage probe = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D measure = probe.createGraphics();
            measure.setRenderingHint(java.awt.RenderingHints.KEY_FRACTIONALMETRICS, java.awt.RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            java.awt.FontMetrics metrics = measure.getFontMetrics(font);
            int textW = metrics.stringWidth(name);
            measure.dispose();
            int stripe = 3 * RES;
            int width = (stripe + 2 * RES + textW + 3 * RES + RES - 1) / RES;
            int w = width * RES, h = HEIGHT * RES;
            java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            java.awt.Graphics2D g = image.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(java.awt.RenderingHints.KEY_FRACTIONALMETRICS, java.awt.RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            java.awt.Shape body = new java.awt.geom.RoundRectangle2D.Float(0.5f, 0.5f, w - 1f, h - 1f, 2.5f * RES, 2.5f * RES);
            g.setColor(new java.awt.Color(0xF8F9FA));
            g.fill(body);
            // The tier-coloured stripe, darker to the left. Auto runs LV to UV top to bottom.
            g.setClip(body);
            if (tier == null) {
                CoreModelTypes.Voltage[] all = CoreModelTypes.Voltage.values();
                java.awt.Color[] colors = new java.awt.Color[8];
                float[] stops = new float[colors.length];
                for (int i = 0; i < colors.length; i++) {
                    colors[i] = new java.awt.Color(Theme.tier(all[i + 1]) & 0xFFFFFF);
                    stops[i] = i / (colors.length - 1f);
                }
                g.setPaint(new java.awt.LinearGradientPaint(0, 0, 0, h, stops, colors));
            } else {
                java.awt.Color base = new java.awt.Color(Theme.tier(tier) & 0xFFFFFF);
                g.setPaint(new java.awt.GradientPaint(0, 0, base.darker(), stripe, 0, base));
            }
            g.fillRect(0, 0, stripe, h);
            g.setClip(null);
            g.setStroke(new java.awt.BasicStroke(RES * 0.5f));
            g.setColor(new java.awt.Color(0xA2A9B1));
            g.draw(body);
            g.setFont(font);
            g.setColor(new java.awt.Color(0x202122));
            int textX = stripe + (w - stripe - textW) / 2;
            int textY = (h - metrics.getHeight()) / 2 + metrics.getAscent() - RES / 4;
            g.drawString(name, textX, textY);
            g.dispose();
            // Row by row, one block for each stretch of the same colour.
            List<Run> runs = new java.util.ArrayList<>();
            for (int py = 0; py < h; py++) {
                int start = 0;
                int current = image.getRGB(0, py);
                for (int px = 1; px <= w; px++) {
                    int argb = px < w ? image.getRGB(px, py) : 0;
                    if (px < w && argb == current) continue;
                    if ((current >>> 24) != 0) runs.add(new Run(py, start, px, current));
                    start = px;
                    current = argb;
                }
            }
            return new Picture(width, List.copyOf(runs));
        }
    }

    public static final class Colors {
        private Colors() {}
        public record Oklab(float L, float a, float b) {}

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

        private static float sRgbToLinear(float c) { return (c <= 0.04045f) ? (c / 12.92f) : (float) Math.pow((c + 0.055f) / 1.055f, 2.4); }
        private static float linearToSRgb(float c) { return (c <= 0.0031308f) ? (12.92f * c) : (1.055f * (float) Math.pow(c, 1.0f / 2.4f) - 0.055f); }
        private static int clampChannel(float c) { return Math.min(255, Math.max(0, Math.round(c * 255.0f))); }
    }

    /** Render Profiler (debug setting): smoothed time per part of the board. */
    public static class Profiler {
        public static final Profiler INSTANCE = new Profiler();
        private final Map<String, SubsystemTimer> timers = new LinkedHashMap<>();
        private long frameStartNano = 0;
        private long currentSectionStartNano = 0;
        private String currentSectionName = null;
        private double totalFrameTimeMs = 0.0;
        private double lastBoardMs = 0.0;
        private double restOfGameMs = 0.0;
        private double slowestMs = 0.0;
        private double slowestThisSecondMs = 0.0;
        private int fps = 60;
        private int frameCounter = 0;
        private long lastFpsUpdateNano = 0;
        private static class SubsystemTimer { double emaDurationMs; }

        public void startFrame() {
            long now = System.nanoTime();
            if (frameStartNano != 0) {
                // Whole game frame since the last board frame; what the board did not use went to the world and the rest of the game.
                double gameFrameMs = (now - frameStartNano) / 1_000_000.0;
                if (gameFrameMs < 1000.0) {
                    restOfGameMs = restOfGameMs * 0.85 + Math.max(0.0, gameFrameMs - lastBoardMs) * 0.15;
                    slowestThisSecondMs = Math.max(slowestThisSecondMs, gameFrameMs);
                }
            }
            frameStartNano = now;
            currentSectionStartNano = now;
            currentSectionName = null;
            frameCounter++;
            if (now - lastFpsUpdateNano >= 1_000_000_000L) {
                fps = frameCounter;
                frameCounter = 0;
                lastFpsUpdateNano = now;
                slowestMs = slowestThisSecondMs;
                slowestThisSecondMs = 0.0;
            }
        }

        public void startSection(String sectionName) {
            long now = System.nanoTime();
            if (currentSectionName != null) { recordSection(currentSectionName, now - currentSectionStartNano); }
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
            lastBoardMs = frameMs;
            totalFrameTimeMs = totalFrameTimeMs == 0.0 ? frameMs : (totalFrameTimeMs * 0.85 + frameMs * 0.15);
        }

        private void recordSection(String name, long elapsedNano) {
            double ms = elapsedNano / 1_000_000.0;
            SubsystemTimer timer = timers.computeIfAbsent(name, k -> new SubsystemTimer());
            timer.emaDurationMs = timer.emaDurationMs == 0.0 ? ms : (timer.emaDurationMs * 0.85 + ms * 0.15);
        }

        public void render(GuiGraphics graphics, Font font, int screenWidth, int screenHeight, int bottomOffset) {
            int panelW = 184;
            int rowH = 11;
            int headerH = 16;
            int panelH = headerH + (timers.size() + 3) * rowH + 6;
            int x = screenWidth - panelW - 8;
            int y = screenHeight - bottomOffset - panelH - 4;
            graphics.fill(x, y, x + panelW, y + panelH, Theme.PANEL);
            graphics.fill(x, y, x + panelW, y + 15, Theme.BAR);
            graphics.renderOutline(x, y, panelW, panelH, Theme.LINE);
            String title = text("gui.gtcalcboard.debug.profiler_title");
            // The game's Max Framerate (260 means unlimited); at the cap, Rest of Game is mostly waiting.
            int maxFps = Minecraft.getInstance().options.framerateLimit().get();
            String fpsStr = fps + (maxFps < 260 ? " / " + maxFps : "") + " FPS";
            graphics.drawString(font, title, x + 6, y + 4, Theme.TEXT, false);
            graphics.drawString(font, fpsStr, x + panelW - font.width(fpsStr) - 6, y + 4, Theme.MUTED, false);
            int curY = y + headerH + 2;
            for (var entry : timers.entrySet()) {
                renderMetricRow(graphics, font, x, curY, panelW, entry.getKey(), entry.getValue().emaDurationMs, 1.0, 4.0);
                curY += rowH;
            }
            graphics.fill(x + 4, curY + 1, x + panelW - 4, curY + 2, Theme.LINE);
            renderMetricRow(graphics, font, x, curY + 3, panelW, text("gui.gtcalcboard.debug.total_frame"), totalFrameTimeMs, 8.0, 16.0);
            renderMetricRow(graphics, font, x, curY + 3 + rowH, panelW, text("gui.gtcalcboard.debug.rest_of_game"), restOfGameMs, 8.0, 16.0);
            renderMetricRow(graphics, font, x, curY + 3 + 2 * rowH, panelW, text("gui.gtcalcboard.debug.slowest_frame"), slowestMs, 8.0, 16.0);
        }

        /** Green below greenMs, yellow below yellowMs, red above. Whole frames are judged against 60 FPS. */
        private void renderMetricRow(GuiGraphics graphics, Font font, int x, int y, int w, String label, double ms, double greenMs, double yellowMs) {
            int color = ms < greenMs ? Theme.POWER : ms < yellowMs ? Theme.CAUTION : Theme.PROBLEM;
            String valStr = fmt("%.2f ms", ms);
            graphics.drawString(font, label, x + 6, y, Theme.MUTED, false);
            graphics.drawString(font, valStr, x + w - font.width(valStr) - 6, y, color, false);
        }
    }

    /** Identifies one slot of a machine. */
    public record PortRef(String nodeId, Side side, int portIndex) {
        public PortRef { Objects.requireNonNull(nodeId, "nodeId cannot be null"); }
        public static PortRef of(String nodeId, Side side, int portIndex) { return new PortRef(nodeId, side, portIndex); }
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
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(width) || !Double.isFinite(height) || width < 0 || height < 0 || !Double.isFinite(x + width) || !Double.isFinite(y + height)) { throw new IllegalArgumentException("Invalid flow geometry"); }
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
            if (w > maxTextureSize || h > maxTextureSize || w * h > MAX_PIXELS || w < 1 || h < 1) throw new IllegalArgumentException("too_large");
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
            Runtime.getRuntime().addShutdownHook(new Thread(() -> { if (owner != null) owner.destroy(); }, "gtcalcboard-clipboard-shutdown"));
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
            Process next = new ProcessBuilder(java.toString(), "-Xmx256m", "-Djava.awt.headless=false", "-jar", helper.toString(), Long.toString(ProcessHandle.current().pid())).redirectError(ProcessBuilder.Redirect.DISCARD).start();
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
            } finally { if (!ready) next.destroyForcibly(); }
        }
    }

    /** Off-screen full-page export. The live screen is never panned, resized, or deselected. */
    public static final class PngExporter {
        // Accessed only on the Minecraft thread; also prevents queued captures retaining large images.
        private static Toggle busy = Toggle.OFF;
        private PngExporter() {}

        public static void request(ClientGuiScreen screen) {
            if (busy == Toggle.ON) { toast("gui.gtcalcboard.png.busy"); return; }
            // Run at the start of a subsequent frame, outside the toolbar's active render batch.
            screen.requestPngCapture();
            toast("gui.gtcalcboard.png.working");
        }

        public static void capture(ClientGuiScreen screen) {
            if (busy == Toggle.ON) return;
            busy = Toggle.ON;
            try {
                RenderSystem.assertOnRenderThread();
                var graph = screen.getGraph();
                var nodes = graph.getNodes().stream().map(n -> new ClientGuiCard(n, screen)).toList();
                var widgets = nodes.stream().collect(java.util.stream.Collectors.toMap(n -> n.node.id, n -> n));
                ImageBounds bounds = new ImageBounds();
                for (ClientGuiCard node : nodes) { bounds.include(node.node.posX, node.node.posY, node.node.getCardWidth(), node.getHeight()); }
                for (var box : graph.getBoxes()) { bounds.include(box.posX, box.posY, box.width, box.height); }
                for (var note : graph.getStickyNotes()) { bounds.include(note.posX, note.posY, note.width, note.height); }
                float[] path = new float[ClientRender.Connections.PATH_SIZE];
                for (var edge : graph.getConnections()) {
                    var p = ClientRender.Wires.resolveWireEndpointsForWidgets(graph, n -> widgets.get(n.id), edge);
                    if (p == null) continue;
                    int points = ClientRender.Connections.path(p.x1(), p.y1(), p.x2(), p.y2(), p.fromDirX(), p.toDirX(), Float.NaN, path);
                    for (int i = 0; i < points; i++) bounds.include(path[2 * i], path[2 * i + 1], 0, 0);
                }
                var plan = bounds.plan(RenderSystem.maxSupportedTextureSize());
                NativeImage image = render(screen, nodes, widgets, plan);
                String code = CoreStorageBlueprints.Codec.exportToString(graph, CoreStorage.getInstance().pageManager.getActivePage().name, "", ClientDialogBlueprints.author(), screen.panX, screen.panY, screen.zoom);
                CompletableFuture.runAsync(() -> finish(image, plan, code));
            } catch (IllegalArgumentException e) {
                busy = Toggle.OFF;
                if ("empty".equals(e.getMessage()) || "too_large".equals(e.getMessage())) { toast("empty".equals(e.getMessage()) ? "gui.gtcalcboard.png.empty" : "gui.gtcalcboard.png.too_large"); }
                else {
                    CalcBoardMod.LOGGER.error("Invalid flow geometry during PNG capture", e);
                    toast("gui.gtcalcboard.png.failed");
                }
            } catch (Exception | OutOfMemoryError e) {
                busy = Toggle.OFF;
                CalcBoardMod.LOGGER.error("Flow PNG capture failed", e);
                toast("gui.gtcalcboard.png.failed");
            }
        }

        private static NativeImage render(ClientGuiScreen screen, List<ClientGuiCard> nodes, Map<String, ClientGuiCard> widgets, ImageBounds.Plan plan) {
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
                ClientRenderBox.renderBoxes(graphics, graph, mouse, mouse, null, Set.of(), left, right, top, bottom);
                ClientRender.Notes.renderNotes(graphics, graph, mouse, mouse, Set.of(), left, right, top, bottom);
                new ClientRender.Wires().renderWires(graphics, screen, graph, mouse, mouse, left, right, top, bottom, ImageBounds.SCALE, n -> widgets.get(n.id));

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

        /** Saves the picture with the page's blueprint code in it, so it opens again as a page, then copies it. */
        private static void finish(NativeImage image, ImageBounds.Plan plan, String code) {
            try (image) {
                byte[] png = CoreStorageBlueprints.Png.embed(image.asByteArray(), code);
                Path directory = CoreStorageBlueprints.Disk.getPicturesDirectory().toPath();
                Files.createDirectories(directory);
                Path file = Files.createTempFile(directory, "flow-", ".png");
                Files.write(file, png);
                try {
                    PngClipboard.copy(png);
                    notifyResult("gui.gtcalcboard.png.copied", plan.width(), plan.height());
                } catch (Exception | LinkageError e) {
                    // Headless launchers, clipboard ownership, and unsupported desktop backends can fail.
                    CalcBoardMod.LOGGER.warn("Image clipboard unavailable; saved flow to {}", file, e);
                    notifyResult("gui.gtcalcboard.png.saved", file.toAbsolutePath().toString());
                }
            } catch (Exception | OutOfMemoryError e) {
                CalcBoardMod.LOGGER.error("Flow PNG encoding/copy failed", e);
                notifyResult("gui.gtcalcboard.png.failed");
            } finally { Minecraft.getInstance().execute(() -> busy = Toggle.OFF); }
        }

        private static void toast(String key, Object... args) { ClientGuiWidgets.Notice.show(Component.translatable(key, args)); }
        private static void notifyResult(String key, Object... args) { Minecraft.getInstance().execute(() -> toast(key, args)); }
    }

    /** Manages persistent client-wide preferences and one-time state flags across worlds and servers. */
    public static final class Prefs {
        public static final Prefs INSTANCE = new Prefs();
        private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
        private Toggle hasSeenWelcomeMessage = Toggle.OFF;
        private Toggle preserveUnitPreferences = Toggle.ON;
        private CoreModelTypes.RateUnit preferredTimeUnit = CoreModelTypes.RateUnit.PER_SECOND;
        private CoreModelTypes.FluidUnit preferredFluidUnitMode = CoreModelTypes.FluidUnit.AUTO;
        private Toggle loaded = Toggle.OFF;
        private Prefs() {}
        public synchronized void ensureLoaded() { if (loaded == Toggle.OFF) load(); }

        public synchronized boolean isWelcomeMessageSeen() {
            ensureLoaded();
            return hasSeenWelcomeMessage == Toggle.ON;
        }

        public synchronized void markWelcomeMessageSeen() {
            ensureLoaded();
            if (hasSeenWelcomeMessage == Toggle.OFF) {
                hasSeenWelcomeMessage = Toggle.ON;
                save();
            }
        }

        public synchronized boolean isPreserveUnitPreferences() {
            ensureLoaded();
            return preserveUnitPreferences == Toggle.ON;
        }

        public synchronized void setPreserveUnitPreferences(Toggle preserve) {
            ensureLoaded();
            preserveUnitPreferences = preserve;
            save();
        }

        public synchronized void onTimeUnitChanged(CoreModelTypes.RateUnit unit) {
            ensureLoaded();
            if (preserveUnitPreferences == Toggle.ON && unit != null) {
                preferredTimeUnit = unit;
                save();
            }
        }

        public synchronized void onFluidUnitModeChanged(CoreModelTypes.FluidUnit mode) {
            ensureLoaded();
            if (preserveUnitPreferences == Toggle.ON && mode != null) {
                preferredFluidUnitMode = mode;
                save();
            }
        }

        public synchronized void applyPreferencesTo(CoreStorage bm) {
            ensureLoaded();
            if (preserveUnitPreferences == Toggle.ON) {
                bm.setTimeUnit(preferredTimeUnit);
                bm.setFluidUnitMode(preferredFluidUnitMode);
            }
            ClientGuiFormat.setActiveTimeUnit(bm.getTimeUnit());
            ClientGuiFormat.setActiveFluidUnitMode(bm.getFluidUnitMode());
        }

        private void load() {
            loaded = Toggle.ON;
            File file = preferencesFile();
            if (!file.exists()) return;
            try (FileReader reader = new FileReader(file, StandardCharsets.UTF_8)) {
                JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                if (json.has("hasSeenWelcomeMessage")) { hasSeenWelcomeMessage = json.get("hasSeenWelcomeMessage").getAsBoolean() ? Toggle.ON : Toggle.OFF; }
                if (json.has("preserveUnitPreferences")) { preserveUnitPreferences = json.get("preserveUnitPreferences").getAsBoolean() ? Toggle.ON : Toggle.OFF; }
                try { preferredTimeUnit = CoreModelTypes.RateUnit.valueOf(json.get("preferredTimeUnit").getAsString()); } catch (Exception ignored) {}
                try { preferredFluidUnitMode = CoreModelTypes.FluidUnit.valueOf(json.get("preferredFluidUnitMode").getAsString()); } catch (Exception ignored) {}
            } catch (Throwable t) {
                CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to load client preferences: {}", t.getMessage());
            }
        }

        private void save() {
            JsonObject json = new JsonObject();
            json.addProperty("hasSeenWelcomeMessage", hasSeenWelcomeMessage == Toggle.ON);
            json.addProperty("preserveUnitPreferences", preserveUnitPreferences == Toggle.ON);
            json.addProperty("preferredTimeUnit", preferredTimeUnit.name());
            json.addProperty("preferredFluidUnitMode", preferredFluidUnitMode.name());
            try (FileWriter writer = new FileWriter(preferencesFile(), StandardCharsets.UTF_8)) { GSON.toJson(json, writer); } catch (Throwable t) {
                CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to save client preferences: {}", t.getMessage());
            }
        }

        /** getSaveDirectory() creates the folder, so save() needs no mkdirs. */
        private File preferencesFile() { return new File(CoreStorage.getInstance().getSaveDirectory(), "client_preferences.json"); }
    }

    /** Selection, marquee selection, and delete / copy / cut / paste / duplicate. */
    public static class Selection {
        public final Set<String> selectedNodeIds = new HashSet<>();
        public final Set<String> selectedNoteIds = new HashSet<>();
        public final Set<String> selectedBoxIds = new HashSet<>();
        public final Set<ClientGui.PortRef> selectedPorts = new HashSet<>();
        private ClientGui.PortRef lastSelectedPort = null;
        public boolean isSelected(String id) { return id != null && (selectedNodeIds.contains(id) || selectedNoteIds.contains(id) || selectedBoxIds.contains(id)); }
        public boolean isNodeSelected(String id) { return id != null && selectedNodeIds.contains(id); }
        public boolean isNoteSelected(String id) { return id != null && selectedNoteIds.contains(id); }
        public boolean isBoxSelected(String id) { return id != null && selectedBoxIds.contains(id); }
        public boolean isPortSelected(String nodeId, Side side, int portIndex) { return nodeId != null && selectedPorts.contains(ClientGui.PortRef.of(nodeId, side, portIndex)); }
        public boolean isPortSelected(ClientGui.PortRef port) { return port != null && selectedPorts.contains(port); }
        public boolean hasSelectedPorts() { return !selectedPorts.isEmpty(); }
        public boolean isEmpty() { return selectedNodeIds.isEmpty() && selectedNoteIds.isEmpty() && selectedBoxIds.isEmpty() && selectedPorts.isEmpty(); }
        public int size() { return selectedNodeIds.size() + selectedNoteIds.size() + selectedBoxIds.size() + selectedPorts.size(); }
        public void select(String id, Toggle multi) { addAfterClear(selectedNodeIds, id, multi); }
        public void selectNote(String id, Toggle multi) { addAfterClear(selectedNoteIds, id, multi); }
        public void selectBox(String id, Toggle multi) { addAfterClear(selectedBoxIds, id, multi); }

        private void addAfterClear(Set<String> set, String id, Toggle multi) {
            if (multi == Toggle.OFF) clear();
            if (id != null) set.add(id);
        }

        public void deselectNode(String id) {
            if (id == null) return;
            selectedNodeIds.remove(id);
            selectedPorts.removeIf(p -> p.nodeId().equals(id));
        }

        public void toggle(String id) { flip(selectedNodeIds, id); }
        public void toggleNote(String id) { flip(selectedNoteIds, id); }
        public void toggleBox(String id) { flip(selectedBoxIds, id); }
        private static void flip(Set<String> set, String id) { if (id != null && !set.remove(id)) set.add(id); }

        public void selectPort(String nodeId, Side side, int portIndex, Toggle multi) {
            if (multi == Toggle.OFF) clear();
            if (nodeId != null) {
                lastSelectedPort = ClientGui.PortRef.of(nodeId, side, portIndex);
                selectedPorts.add(lastSelectedPort);
            }
        }

        public void togglePort(String nodeId, Side side, int portIndex) {
            if (nodeId == null) return;
            ClientGui.PortRef ref = ClientGui.PortRef.of(nodeId, side, portIndex);
            if (selectedPorts.remove(ref)) { if (ref.equals(lastSelectedPort)) lastSelectedPort = null; }
            else {
                selectedPorts.add(ref);
                lastSelectedPort = ref;
            }
        }

        public void selectPortRange(String nodeId, Side side, int targetPortIndex) {
            if (nodeId == null) return;
            if (lastSelectedPort != null && lastSelectedPort.nodeId().equals(nodeId) && lastSelectedPort.side() == side) {
                int start = Math.min(lastSelectedPort.portIndex(), targetPortIndex);
                int end = Math.max(lastSelectedPort.portIndex(), targetPortIndex);
                for (int i = start; i <= end; i++) { selectedPorts.add(ClientGui.PortRef.of(nodeId, side, i)); }
            }
            else { selectPort(nodeId, side, targetPortIndex, Toggle.ON); }
        }

        public void clearPorts() {
            selectedPorts.clear();
            lastSelectedPort = null;
        }

        public void clear() {
            selectedNodeIds.clear();
            selectedNoteIds.clear();
            selectedBoxIds.clear();
            selectedPorts.clear();
            lastSelectedPort = null;
        }

        public void selectAll(ClientGuiScreen screen) {
            clear();
            CoreModelGraph graph = screen.getGraph();
            if (graph != null) {
                for (CoreModelNode n : graph.getNodes()) selectedNodeIds.add(n.id);
                graph.getStickyNotes().forEach(note -> selectedNoteIds.add(note.id));
                graph.getBoxes().forEach(box -> selectedBoxIds.add(box.id));
            }
            ClientTutorial.INSTANCE.onSelectAll();
        }

        public void deleteSelection(ClientGuiScreen screen) {
            if (isEmpty()) return;
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return;
            int count = size();
            CoreHistory.Deleter.Result result = CoreHistory.Deleter.delete(graph, selectedNodeIds, selectedNoteIds, selectedBoxIds);
            if (result.command() != null) screen.recordCommand(result.command());
            clear();
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            result.removedNodes().forEach(ClientTutorial.INSTANCE::onNodeRemoved);
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.deleted_components", String.valueOf(count)));
        }

        public void copySelection(ClientGuiScreen screen) {
            if (isEmpty()) {
                screen.dialogManager.openBlueprints(ClientDialogBlueprints.Tab.EXPORT);
                return;
            }
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return;
            int count = size();
            CoreStorageNodes.Clipboard.INSTANCE.copy(graph, selectedNodeIds, selectedNoteIds, selectedBoxIds);
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.copied_components", String.valueOf(count)));
        }

        public void pasteSelection(ClientGuiScreen screen, double canvasX, double canvasY) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return;
            if (!CoreStorageNodes.Clipboard.INSTANCE.hasContent()) {
                screen.dialogManager.openBlueprints(ClientDialogBlueprints.Tab.IMPORT);
                return;
            }
            CoreStorageNodes.Clipboard.PasteResult res = CoreStorageNodes.Clipboard.INSTANCE.paste(graph, canvasX, canvasY);
            if (res.isEmpty()) return;
            var commands = new ArrayList<CoreHistory.Command>();
            if (!res.nodes().isEmpty() || !res.edges().isEmpty()) { commands.add(new CoreHistory.AddNodes(res.nodes(), res.edges(), "Paste nodes")); }
            if (!res.notes().isEmpty()) { commands.add(new CoreHistory.AddNotes(res.notes(), "Paste sticky notes")); }
            if (!res.boxes().isEmpty()) { commands.add(new CoreHistory.AddBoxes(res.boxes(), "Paste frames")); }
            recordAll(screen, commands, "Paste " + res.size() + " components");
            clear();
            res.nodes().forEach(n -> selectedNodeIds.add(n.id));
            res.notes().forEach(note -> selectedNoteIds.add(note.id));
            res.boxes().forEach(box -> selectedBoxIds.add(box.id));
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            ClientTutorial.INSTANCE.onPasted();
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.pasted_components", String.valueOf(res.size())));
        }

        public void cutSelection(ClientGuiScreen screen) {
            if (isEmpty()) return;
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return;
            int count = size();
            CoreStorageNodes.Clipboard.INSTANCE.copy(graph, selectedNodeIds, selectedNoteIds, selectedBoxIds);
            var removedNodes = graph.getNodes().stream().filter(n -> selectedNodeIds.contains(n.id)).toList();
            var removedEdges = graph.getConnections().stream().filter(e -> selectedNodeIds.contains(e.fromNodeId()) || selectedNodeIds.contains(e.toNodeId())).toList();
            var removedNotes = graph.getStickyNotes().stream().filter(note -> selectedNoteIds.contains(note.id)).toList();
            var removedBoxes = graph.getBoxes().stream().filter(box -> selectedBoxIds.contains(box.id)).toList();
            for (CoreModelNode n : removedNodes) {
                graph.removeNode(n.id);
                if (n.isModule() && n.getSubPageId() != null) { CoreSolverModules.removeModuleSubPageSafely(n.getSubPageId()); }
            }
            removedEdges.forEach(graph::removeConnection);
            removedNotes.forEach(graph::removeStickyNote);
            removedBoxes.forEach(graph::removeBox);
            var commands = new ArrayList<CoreHistory.Command>();
            if (!removedNodes.isEmpty() || !removedEdges.isEmpty()) { commands.add(new CoreHistory.RemoveNodes(removedNodes, removedEdges, "Cut nodes")); }
            if (!removedNotes.isEmpty()) { commands.add(new CoreHistory.RemoveNotes(removedNotes, "Cut sticky notes")); }
            if (!removedBoxes.isEmpty()) { commands.add(new CoreHistory.RemoveBoxes(removedBoxes, "Cut frames")); }
            recordAll(screen, commands, "Cut " + count + " components");
            clear();
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            ClientTutorial.INSTANCE.onCut();
            ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.cut_components", String.valueOf(count)));
        }

        public void duplicateSelection(ClientGuiScreen screen, double mouseX, double mouseY) {
            if (isEmpty()) return;
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return;
            CoreStorageNodes.Clipboard.INSTANCE.copy(graph, selectedNodeIds, selectedNoteIds, selectedBoxIds);
            pasteSelection(screen, screen.toCanvasX(mouseX) + 30.0, screen.toCanvasY(mouseY) + 30.0);
        }

        private static void recordAll(ClientGuiScreen screen, List<CoreHistory.Command> commands, String label) {
            if (commands.size() == 1) { screen.recordCommand(commands.get(0)); }
            else if (!commands.isEmpty()) { screen.recordCommand(new CoreHistory.Compound(commands, label)); }
        }
    }

    public static final class ChatCommands {
        public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
            dispatcher.register(Commands.literal("gtcalcboard")
                    .then(Commands.literal("open").executes(ctx -> {
                        ClientGui.Prefs.INSTANCE.markWelcomeMessageSeen();
                        Minecraft mc = Minecraft.getInstance();
                        mc.tell(() -> ClientGuiScreen.openScreen(mc.screen));
                        return 1;
                    }))
                    .then(Commands.literal("web").executes(ctx -> openWeb())));
        }

        private static int openWeb() {
            Minecraft mc = Minecraft.getInstance();
            if (!CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER.get()) {
                tell(mc, Component.literal("§e⚠ ").append(Component.translatable("gui.gtcalcboard.web.disabled_hint")));
                return 0;
            }
            var daemon = ClientWeb.INSTANCE;
            if (daemon.running == Toggle.OFF) daemon.start();
            if (daemon.running == Toggle.OFF) {
                tell(mc, Component.literal("§c⚠ ").append(Component.translatable("gui.gtcalcboard.web.bind_failed")));
                return 0;
            }
            String url = daemon.getUrl();
            mc.tell(() -> {
                try { net.minecraft.Util.getPlatform().openUri(java.net.URI.create(url)); } catch (Throwable ignored) {}
                mc.keyboardHandler.setClipboard(url);
                tell(mc, Component.translatable("gui.gtcalcboard.web.opened", url));
            });
            return 1;
        }

        private static void tell(Minecraft mc, Component msg) { if (mc.player != null) mc.player.sendSystemMessage(msg); }
    }

    public static final class Saves {
        public static File getClientSaveFile(File defaultSaveDir) {
            Minecraft mc = Minecraft.getInstance();
            var server = mc.getSingleplayerServer();
            if (server != null) {
                try { return boardFile(new File(server.getWorldPath(LevelResource.ROOT).toFile(), "gtcalcboard")); } catch (Throwable ignored) {}
            }
            var current = mc.getCurrentServer();
            if (current != null && !blank(current.ip)) { return boardFile(new File(defaultSaveDir, "servers/" + current.ip.replaceAll("[^a-zA-Z0-9.-]", "_"))); }
            return null;
        }

        private static File boardFile(File dir) {
            if (!dir.exists()) dir.mkdirs();
            return new File(dir, "personal_board.nbt");
        }
    }

    /** Key, window and sound helpers. */
    public static final class Safety {
        public static boolean isShiftDown() { return Screen.hasShiftDown(); }
        public static boolean isControlDown() { return Screen.hasControlDown(); }
        public static long getWindowHandleSafely() { return Minecraft.getInstance().getWindow().getWindow(); }

        public static void playSound(SoundEvent sound, float pitch) { Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch)); }

        public static void clickSound(float pitch) { playSound(SoundEvents.UI_BUTTON_CLICK.get(), pitch); }

        public static void clickSound() { clickSound(1.0F); }
    }
}
