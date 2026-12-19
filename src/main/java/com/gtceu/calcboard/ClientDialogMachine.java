package com.gtceu.calcboard;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import java.util.ArrayList;
import java.util.List;

/**
 * Machine settings dialog. Top to bottom: title bar buttons, the machine's own header controls (from {@link CompatGui}),
 * the installed add-ons tray, the category chips, and a lower body that shows the add-on catalog or a special view
 * (custom add-on, recipe override, threading helix, Create boiler, MCF modules, bacteria stats).
 */
public class ClientDialogMachine implements ClientDialog.Modal {

    private static final int DIALOG_WIDTH = 500;
    private static final int DIALOG_HEIGHT = 295;

    private final ClientGuiScreen parent;
    private CoreModelNode node;
    private boolean visible = false;

    private CoreCatalogAddon.Category selectedCategory = null;
    private boolean isCustomBuilderActive = false;

    private final ClientDialogAddons.ActiveAddons activeAddonsView;
    private final ClientDialogAddons.CatalogView addonCatalogView;
    private final ClientDialogAddons.CustomAddon customAddonBuilderView;
    private final ClientDialogMachineViews.ThreadingHelix threadingHelixView;
    private final CompatCreateGui.BoilerView createBoilerConfigView;
    private final ClientDialogMachineViews.Mcf mcfConfigView;
    private final ClientDialogMachineViews.Bacteria bacteriaStatsConfigView;
    private final ClientDialogMachineViews.RecipeOverride recipeOverrideView;

    private final EditBox parallelBox;
    private boolean isSyncingParallelBox = false;

    private boolean wasReady = false;
    private boolean wasExhaustiveComplete = false;
    private long lastObservedCatalogVersion = -1;
    private List<Component> deferredTooltip = null;
    private Runnable onCloseCallback = null;

    private enum FontScale {
        MINI(0.75f, "0.75x", "gui.gtcalcboard.font_scale.mini"),
        COMPACT(0.85f, "0.85x", "gui.gtcalcboard.font_scale.compact"),
        NORMAL(1.0f, "1.0x", "gui.gtcalcboard.font_scale.normal"),
        LARGE(1.15f, "1.15x", "gui.gtcalcboard.font_scale.large"),
        HUGE(1.30f, "1.30x", "gui.gtcalcboard.font_scale.huge");

        private final float scale;
        private final String label;
        private final String translationKey;

        FontScale(float scale, String label, String translationKey) {
            this.scale = scale;
            this.label = label;
            this.translationKey = translationKey;
        }

        FontScale step(int by) {
            FontScale[] vals = values();
            return vals[(ordinal() + by + vals.length) % vals.length];
        }
    }

    private static FontScale currentFontScale = FontScale.NORMAL;

    /** Which view fills the lower body of the dialog. */
    private enum Body { CUSTOM, OVERRIDE, THREADING, BOILER, MCF, BACTERIA, CATALOG }

    /** Mouse position in the scaled dialog space, and the dialog rectangle. */
    private record Frame(int mX, int mY, int x, int y, int w, int h) {}

    public ClientDialogMachine(ClientGuiScreen parent) {
        this.parent = parent;
        this.activeAddonsView = new ClientDialogAddons.ActiveAddons(this);
        this.addonCatalogView = new ClientDialogAddons.CatalogView(this);
        this.customAddonBuilderView = new ClientDialogAddons.CustomAddon(this);
        this.threadingHelixView = new ClientDialogMachineViews.ThreadingHelix(this);
        this.createBoilerConfigView = new CompatCreateGui.BoilerView(this);
        this.mcfConfigView = new ClientDialogMachineViews.Mcf(this);
        this.bacteriaStatsConfigView = new ClientDialogMachineViews.Bacteria(this);
        this.recipeOverrideView = new ClientDialogMachineViews.RecipeOverride(this);

        this.parallelBox = new EditBox(Minecraft.getInstance().font, 0, 0, 48, 16, Component.translatable("gui.gtcalcboard.config.parallel"));
        this.parallelBox.setMaxLength(6);
        this.parallelBox.setResponder(text -> {
            if (isSyncingParallelBox || node == null || node.isMultiblock() || CompatGregtechCombustion.isCombustionEngine(node)) return;
            try {
                int p = Integer.parseInt(text.trim());
                if (p >= 1 && p <= 100000) {
                    node.setParallel(p);
                    node.setCustomParallel(p);
                    syncCompoundIfApplicable();
                    parent.markSummaryDirty();
                }
            } catch (NumberFormatException ignored) {}
        });
    }

    public ClientGuiScreen getParent() {
        return parent;
    }

    public boolean isCustomBuilderActive() {
        return isCustomBuilderActive;
    }

    public CoreCatalogAddon.Category getSelectedCategory() {
        return selectedCategory;
    }

    public void setSelectedCategory(CoreCatalogAddon.Category category) {
        this.selectedCategory = category;
        this.isCustomBuilderActive = (category == CoreCatalogAddon.Category.CUSTOM);
        invalidateFilteredCatalog();
        addonCatalogView.ensureCategoryVisible(node, category, DIALOG_WIDTH);
    }

    public void invalidateFilteredCatalog() {
        addonCatalogView.invalidateCache();
    }

    public void setDeferredTooltip(List<Component> tooltip) {
        this.deferredTooltip = tooltip;
    }

    public void open(CoreModelNode node, CoreCatalogAddon.Category initialCategory, Runnable onCloseCallback) {
        this.node = node;
        this.onCloseCallback = onCloseCallback;
        this.visible = true;
        this.selectedCategory = initialCategory != null ? initialCategory : getDefaultCategoryForNode(node);
        this.isCustomBuilderActive = (selectedCategory == CoreCatalogAddon.Category.CUSTOM);

        CoreCatalogAddon.Catalog catalog = CoreCatalogAddon.Catalog.getInstance();
        this.lastObservedCatalogVersion = catalog.getVersion();
        this.wasReady = catalog.isReady() && CoreCatalogCapabilities.getInstance().isBaked();
        this.wasExhaustiveComplete = catalog.isExhaustiveScanComplete();
        rebind(node);
    }

    public void rebind(CoreModelNode node) {
        this.node = node;
        if (node == null) return;

        addonCatalogView.invalidateCache();
        // Keep the selected category only if this machine offers it
        List<CoreCatalogAddon.Category> validCats = addonCatalogView.getAllCategoriesForFilter(node);
        if (selectedCategory != null && !validCats.contains(selectedCategory)) {
            selectedCategory = getDefaultCategoryForNode(node);
            if (selectedCategory != null && !validCats.contains(selectedCategory)) selectedCategory = null;
            isCustomBuilderActive = (selectedCategory == CoreCatalogAddon.Category.CUSTOM);
        }
        syncParallelBox();

        activeAddonsView.resetScroll();
        addonCatalogView.init();
        addonCatalogView.ensureCategoryVisible(node, selectedCategory, DIALOG_WIDTH);
        customAddonBuilderView.init();
        recipeOverrideView.init(node);
        invalidateFilteredCatalog();
        CompatStarTech.syncThreadingAddons(node);
    }

    private static CoreCatalogAddon.Category getDefaultCategoryForNode(CoreModelNode node) {
        if (Boolean.TRUE.equals(node.getProperties().get(CoreModelProps.IS_GENERIC_UNSUPPORTED))) return CoreCatalogAddon.Category.MANUAL_OVERRIDE;
        if (CompatCreate.Properties.isCreateBoiler(node)) return CoreCatalogAddon.Category.HEATER;
        if (CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock()) return CoreCatalogAddon.Category.ROTOR;
        if (CompatGregtechCombustion.isModularCombustionFrame(node)) return CoreCatalogAddon.Category.MCF_MODULE;
        if (CompatStarTech.Ports.isBacterialHarvester(node)) return CoreCatalogAddon.Category.BACTERIA_STATS;
        if (CoreCatalogAddon.isCombustionMachine(node) && node.isMultiblock()) return CoreCatalogAddon.Category.MULTIBLOCK_TRAIT;
        return null;
    }

    private void syncParallelBox() {
        boolean isCombustion = CompatGregtechCombustion.isCombustionEngine(node);
        if (isCombustion) {
            node.setParallel(1);
            node.setCustomParallel(0);
        }
        isSyncingParallelBox = true;
        try {
            parallelBox.setValue(String.valueOf(isCombustion ? 1 : Math.max(1, node.getParallel())));
        } finally {
            isSyncingParallelBox = false;
        }
        parallelBox.setEditable(!isCombustion && !node.isMultiblock());
    }

    public void close() {
        syncCompoundIfApplicable();
        this.visible = false;
        if (onCloseCallback != null) {
            onCloseCallback.run();
            this.onCloseCallback = null;
        }
        parent.markSummaryDirty();
        parent.rebuildBoardWidgets();
    }

    public boolean isVisible() {
        return visible;
    }

    private static Frame frame(double mouseX, double mouseY, int screenWidth, int screenHeight) {
        float scale = currentFontScale.scale;
        int cx = screenWidth / 2;
        int cy = screenHeight / 2;
        int w = Math.min(680, Math.max(DIALOG_WIDTH, screenWidth - 24));
        int h = Math.min(480, Math.max(DIALOG_HEIGHT, screenHeight - 24));
        return new Frame((int) Math.round((mouseX - cx) / scale + cx), (int) Math.round((mouseY - cy) / scale + cy),
                (screenWidth - w) / 2, (screenHeight - h) / 2, w, h);
    }

    /** x positions of the title bar buttons, right to left: close, font scale, block mode toggle, switch recipe, preset. */
    private int[] titleButtonsX(Frame f) {
        int closeX = f.x() + f.w() - 20;
        int fontX = closeX - 48;
        int toggleX = fontX - 88;
        int switchX = (node.hasMultiblockOption() ? toggleX : fontX) - 78;
        return new int[] {closeX, fontX, toggleX, switchX, switchX - 80};
    }

    private Body body() {
        if (isCustomBuilderActive) return Body.CUSTOM;
        if (selectedCategory == CoreCatalogAddon.Category.MANUAL_OVERRIDE) return Body.OVERRIDE;
        if (selectedCategory == CoreCatalogAddon.Category.THREADING) return Body.THREADING;
        if (selectedCategory == CoreCatalogAddon.Category.HEATER && CompatCreate.Properties.isCreateBoiler(node)) return Body.BOILER;
        if (selectedCategory == CoreCatalogAddon.Category.MCF_MODULE && CompatGregtechCombustion.isModularCombustionFrame(node)) return Body.MCF;
        if (selectedCategory == CoreCatalogAddon.Category.BACTERIA_STATS && CompatStarTech.Ports.isBacterialHarvester(node)) return Body.BACTERIA;
        return Body.CATALOG;
    }

    private static boolean in(int mX, int mY, int x, int y, int w, int h) {
        return mX >= x && mX <= x + w && mY >= y && mY <= y + h;
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        if (!visible || node == null) return;
        GuiGraphics g = context.graphics();
        int mouseX = context.mouseX(), mouseY = context.mouseY();
        int screenWidth = context.screenWidth(), screenHeight = context.screenHeight();
        this.deferredTooltip = null;
        Font font = Minecraft.getInstance().font;

        CoreCatalogAddon.Catalog catalog = CoreCatalogAddon.Catalog.getInstance();
        long currentVer = catalog.getVersion();
        if (currentVer != lastObservedCatalogVersion) {
            lastObservedCatalogVersion = currentVer;
            invalidateFilteredCatalog();
        }
        if (!wasReady && catalog.isReady() && CoreCatalogCapabilities.getInstance().isBaked()) {
            wasReady = true;
            invalidateFilteredCatalog();
        }
        if (!wasExhaustiveComplete && catalog.isExhaustiveScanComplete()) {
            wasExhaustiveComplete = true;
            invalidateFilteredCatalog();
        }

        g.fill(0, 0, screenWidth, screenHeight, 0x99000000);

        float scale = currentFontScale.scale;
        int cx = screenWidth / 2;
        int cy = screenHeight / 2;
        g.pose().pushPose();
        g.pose().translate(0, 0, 600);
        g.pose().translate(cx, cy, 0);
        g.pose().scale(scale, scale, 1.0f);
        g.pose().translate(-cx, -cy, 0);

        Frame f = frame(mouseX, mouseY, screenWidth, screenHeight);
        int mX = f.mX(), mY = f.mY(), x = f.x(), y = f.y(), dialogW = f.w(), dialogH = f.h();

        g.fill(x, y, x + dialogW, y + dialogH, 0xFF181A22);
        g.renderOutline(x, y, dialogW, dialogH, 0xFF4F5B73);
        g.fill(x + 1, y + 1, x + dialogW - 1, y + 22, 0xFF232734);

        int[] bx = titleButtonsX(f);

        // Close
        boolean closeHover = in(mX, mY, bx[0], y + 4, 16, 14);
        g.fill(bx[0], y + 4, bx[0] + 16, y + 18, closeHover ? 0xFF882222 : 0xFF442222);
        g.drawCenteredString(font, "✕", bx[0] + 8, y + 6, 0xFFFFFFFF);

        // Font scale
        int fontX = bx[1];
        boolean fontHover = in(mX, mY, fontX, y + 4, 44, 14);
        g.fill(fontX, y + 4, fontX + 44, y + 18, fontHover ? 0xFF35445C : 0xFF232B3A);
        g.renderOutline(fontX, y + 4, 44, 14, fontHover ? 0xFF58D3FF : 0xFF3D4C63);
        g.drawCenteredString(font, "Aa " + currentFontScale.label, fontX + 22, y + 7, fontHover ? 0xFF58D3FF : 0xFFB0C0D8);
        if (fontHover) {
            deferredTooltip = List.of(
                    Component.translatable("gui.gtcalcboard.config.font_scale", tr(currentFontScale.translationKey)),
                    Component.translatable("gui.gtcalcboard.config.font_scale.tooltip"));
        }

        // Multiblock / singleblock toggle
        if (node.hasMultiblockOption()) {
            int toggleX = bx[2];
            boolean toggleHover = in(mX, mY, toggleX, y + 3, 84, 16);
            boolean isMb = node.isMultiblock();
            g.fill(toggleX, y + 3, toggleX + 84, y + 19, isMb ? (toggleHover ? 0xFF245038 : 0xFF1B3D2B) : (toggleHover ? 0xFF353C4D : 0xFF252A36));
            g.renderOutline(toggleX, y + 3, 84, 16, isMb ? 0xFF45B074 : 0xFF434E62);
            String modeKey = isMb ? "gui.gtcalcboard.config.multiblock_mode" : "gui.gtcalcboard.config.singleblock_mode";
            g.drawCenteredString(font, font.plainSubstrByWidth((isMb ? "§a" : "§7") + tr(modeKey), 80), toggleX + 42, y + 7, 0xFFFFFFFF);
            if (toggleHover) {
                deferredTooltip = List.of(
                        Component.literal(isMb ? "§a▦ " : "§7▦ ").append(Component.translatable(modeKey)),
                        Component.literal("§7[Click]: §f" + tr(isMb ? "gui.gtcalcboard.tooltip.switch_to_singleblock" : "gui.gtcalcboard.tooltip.switch_to_multiblock")),
                        Component.literal("§e[Right-Click]: §f" + tr("gui.gtcalcboard.tooltip.switch_machine_hint")));
            }
        }

        // Switch recipe
        int switchX = bx[3];
        boolean switchHover = in(mX, mY, switchX, y + 3, 74, 16);
        g.fill(switchX, y + 3, switchX + 74, y + 19, switchHover ? 0xFF234B6E : 0xFF19344D);
        g.renderOutline(switchX, y + 3, 74, 16, switchHover ? 0xFF5B9BD5 : 0xFF35587A);
        g.drawCenteredString(font, font.plainSubstrByWidth("§b⟲ " + tr("gui.gtcalcboard.switch_recipe.short_btn"), 70), switchX + 37, y + 7, 0xFFFFFFFF);

        // Category default preset
        ResourceLocation catId = presetCategoryId();
        boolean hasPreset = catId != null && CoreModelPresets.getInstance().hasPreset(catId);
        int presetX = bx[4];
        boolean presetHover = in(mX, mY, presetX, y + 3, 76, 16);
        Component catLine = Component.translatable("gui.gtcalcboard.config.preset.category", "§b" + (catId != null ? catId.toString() : "Unknown"));
        Component rule = Component.literal("§8§m------------------------");
        if (hasPreset) {
            g.fill(presetX, y + 3, presetX + 76, y + 19, presetHover ? 0xFF554415 : 0xFF382C0E);
            g.renderOutline(presetX, y + 3, 76, 16, presetHover ? 0xFFFFD700 : 0xFFB8860B);
            g.drawCenteredString(font, font.plainSubstrByWidth("§e★ " + tr("gui.gtcalcboard.config.preset.active"), 72), presetX + 38, y + 7, 0xFFFFFFFF);
            if (presetHover) {
                deferredTooltip = List.of(
                        Component.literal("§6★ ").append(Component.translatable("gui.gtcalcboard.config.preset.tooltip_active_title")),
                        catLine, rule,
                        Component.translatable("gui.gtcalcboard.config.preset.tooltip_update"),
                        Component.translatable("gui.gtcalcboard.config.preset.tooltip_reapply"),
                        Component.translatable("gui.gtcalcboard.config.preset.tooltip_clear"));
            }
        } else {
            g.fill(presetX, y + 3, presetX + 76, y + 19, presetHover ? 0xFF2F3746 : 0xFF202632);
            g.renderOutline(presetX, y + 3, 76, 16, presetHover ? 0xFF6B7F9E : 0xFF3D4A5E);
            g.drawCenteredString(font, font.plainSubstrByWidth("§7★ " + tr("gui.gtcalcboard.config.preset.set"), 72), presetX + 38, y + 7, 0xFFB0C0D8);
            if (presetHover) {
                deferredTooltip = List.of(
                        Component.literal("§f★ ").append(Component.translatable("gui.gtcalcboard.config.preset.tooltip_set_title")),
                        catLine, rule,
                        Component.translatable("gui.gtcalcboard.config.preset.tooltip_set_desc"),
                        Component.translatable("gui.gtcalcboard.config.preset.tooltip_click_save"));
            }
        }

        // Title (machine name), with warnings in its tooltip
        String title = "⚙ " + node.getName();
        int maxTitleW = presetX - (x + 8) - 6;
        if (font.width(title) > maxTitleW) {
            title = font.plainSubstrByWidth(title, Math.max(16, maxTitleW - font.width("..."))) + "...";
        }
        g.drawString(font, title, x + 8, y + 7, 0xFFE0E6F0, false);
        if (mX >= x + 8 && mX <= presetX - 6 && mY >= y + 4 && mY <= y + 20) {
            List<Component> tt = new ArrayList<>();
            tt.add(Component.literal("⚙ ").append(Component.translatable("gui.gtcalcboard.config_dialog_title", node.getName())));
            CoreModelGraph graph = parent.getGraph();
            if (!node.isOperational(graph)) {
                tt.add(Component.literal("§c⚠ " + tr("gui.gtcalcboard.node_warning.inactive")));
                for (Component w : node.getOperationalWarnings(graph)) tt.add(Component.literal("§c❌ ").append(w));
            }
            deferredTooltip = tt;
        }

        // Section 1: the machine's own header controls
        g.fill(x + 6, y + 26, x + dialogW - 6, y + 66, 0xFF1E222D);
        g.renderOutline(x + 6, y + 26, dialogW - 12, 40, 0xFF353C4D);
        CompatGui.getHandlerForNode(node).renderDialogHeader(this, g, font, node, x, y, dialogW, mX, mY, context.partialTicks(), parallelBox, parent);

        // Section 2: installed add-ons
        activeAddonsView.render(g, font, node, x, y, dialogW, mX, mY);

        // Section 3: category chips
        g.fill(x + 6, y + 128, x + dialogW - 6, y + 148, 0xFF1E222D);
        g.renderOutline(x + 6, y + 128, dialogW - 12, 20, 0xFF353C4D);
        addonCatalogView.renderCategoryFilterChips(g, font, node, x + 10, y + 130, dialogW, mX, mY);

        // Section 4: lower body
        g.fill(x + 6, y + 152, x + dialogW - 6, y + dialogH - 6, 0xFF161820);
        g.renderOutline(x + 6, y + 152, dialogW - 12, dialogH - 158, 0xFF353C4D);
        int bodyX = x + 10, bodyY = y + 156, bodyW = dialogW - 20, bodyH = dialogH - 166;
        switch (body()) {
            case CUSTOM -> customAddonBuilderView.render(g, font, bodyX, bodyY, bodyW, mX, mY);
            case OVERRIDE -> recipeOverrideView.render(g, font, bodyX, bodyY, bodyW, bodyH, mX, mY);
            case THREADING -> threadingHelixView.render(g, font, node, bodyX, bodyY, bodyW, bodyH, mX, mY);
            case BOILER -> createBoilerConfigView.render(g, font, node, bodyX, bodyY, bodyW, bodyH, mX, mY);
            case MCF -> mcfConfigView.render(g, font, node, bodyX, bodyY, bodyW, bodyH, mX, mY);
            case BACTERIA -> bacteriaStatsConfigView.render(g, font, node, bodyX, bodyY, bodyW, bodyH, mX, mY);
            case CATALOG -> addonCatalogView.renderCatalogGrid(g, font, node, bodyX, bodyY, bodyW, bodyH, mX, mY);
        }

        g.pose().popPose();

        if (deferredTooltip != null && !deferredTooltip.isEmpty()) {
            g.flush();
            com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
            g.pose().pushPose();
            g.pose().translate(0, 0, 1000);
            ClientRenderTooltips.Board.renderComponentTooltip(g, font, deferredTooltip, mouseX, mouseY, screenWidth, screenHeight);
            g.pose().popPose();
        }
    }

    private ResourceLocation presetCategoryId() {
        return node.getRecipeCategoryId() != null ? node.getRecipeCategoryId() : node.getMachineIcon();
    }

    public void enableScaledScissor(GuiGraphics graphics, int x1, int y1, int x2, int y2) {
        float scale = currentFontScale.scale;
        int screenW = parent.width;
        int screenH = parent.height;
        int cx = screenW / 2;
        int cy = screenH / 2;
        int sx1 = (int) Math.floor((x1 - cx) * scale + cx);
        int sy1 = (int) Math.floor((y1 - cy) * scale + cy);
        int sx2 = (int) Math.ceil((x2 - cx) * scale + cx);
        int sy2 = (int) Math.ceil((y2 - cy) * scale + cy);
        ClientGui.Scissor.enableScissor(graphics, Math.max(0, sx1), Math.max(0, sy1), Math.min(screenW, sx2), Math.min(screenH, sy2));
    }

    public String formatAddonBadge(CoreCatalogAddon addon) {
        return formatAddonBadge(addon, this.node);
    }

    public static String formatAddonBadge(CoreCatalogAddon addon, CoreModelNode node) {
        if (addon == null) return "";
        String badge = CoreMods.getAdapterForNode(node).formatAddonBadge(node, addon);
        if (!badge.isEmpty()) return badge;

        StringBuilder sb = new StringBuilder();
        if (addon.getParallelMultiplier() > 1) sb.append("§a⚡").append(addon.getParallelMultiplier()).append("x ");
        if (addon.getDurationMultiplier() != 1.0) sb.append("§b⏱").append(CoreUtil.Numbers.formatMultiplier(addon.getDurationMultiplier())).append("x ");
        if (addon.getEutMultiplier() != 1.0) sb.append("§e⚡").append(CoreUtil.Numbers.formatMultiplier(addon.getEutMultiplier())).append("x ");
        String res = sb.toString().trim();
        return !res.isEmpty() ? res : "§7" + tr("gui.gtcalcboard.addon.subtitle.default");
    }

    public static String getAddonSubtitle(CoreCatalogAddon addon, CoreModelNode node) {
        if (addon == null) return "";
        String sub = CoreMods.getAdapterForNode(node).formatAddonSubtitle(node, addon);
        if (!sub.isEmpty()) return "§7" + sub;
        String desc = addon.getDescription();
        return "§7" + (desc != null && !desc.isEmpty() ? desc : addon.getName());
    }

    public static void appendAdvancedTooltipDebugInfo(List<Component> tooltip, CoreCatalogAddon addon) {
        if (!CoreStorage.getInstance().isShowDebugInfo()) return;
        tooltip.add(Component.literal("§8§m------------------------"));
        tooltip.add(Component.literal("§7[Debug] §8ID: §7" + addon.getId()));
        if (addon.getItemIcon() != null) tooltip.add(Component.literal("§7[Debug] §8Icon: §e" + addon.getItemIcon()));
        if (addon.getCategory() != null) tooltip.add(Component.literal("§7[Debug] §8Category: §d" + addon.getCategory().name()));
        if (addon.getDiscoverySource() != null && !addon.getDiscoverySource().isEmpty()) {
            tooltip.add(Component.literal("§7[Debug] §8Provenance / Origin:"));
            tooltip.add(Component.literal(" §b↳ " + addon.getDiscoverySource()));
        }
        ItemStack sample = addon.getRenderItemStack();
        if (sample != null && !sample.isEmpty() && sample.hasTag()) {
            tooltip.add(Component.literal("§7[Debug] §8NBT: §d" + sample.getTag().toString()));
        }
    }

    private void syncCompoundIfApplicable() {
        if (node != null && node.isCompoundNode() && parent.getGraph() != null) {
            parent.getGraph().syncCompoundParameters(node);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        boolean handled = visible && node != null && click(frame(mouseX, mouseY, screenWidth, screenHeight), button);
        syncCompoundIfApplicable();
        return handled;
    }

    private boolean click(Frame f, int button) {
        int mX = f.mX(), mY = f.mY(), x = f.x(), y = f.y(), dialogW = f.w();
        int[] bx = titleButtonsX(f);

        if (in(mX, mY, bx[0], y + 4, 16, 14)) {
            close();
            return true;
        }
        if (in(mX, mY, bx[1], y + 4, 44, 14)) {
            currentFontScale = currentFontScale.step(button == 1 ? -1 : 1);
            return true;
        }
        if (node.hasMultiblockOption() && in(mX, mY, bx[2], y + 3, 84, 16)) {
            if (button == 1) {
                // Right click opens the machine picker
                parent.openMachineSelectorDialog(node);
                playSound(SoundEvents.UI_BUTTON_CLICK.value(), 1.1F);
            } else {
                toggleMultiblock();
            }
            return true;
        }
        if (in(mX, mY, bx[3], y + 3, 74, 16)) {
            parent.openRecipeSwitchDialog(node);
            return true;
        }
        if (in(mX, mY, bx[4], y + 3, 76, 16)) {
            ResourceLocation catId = presetCategoryId();
            if (catId != null) handlePresetButtonClick(button, catId);
            return true;
        }

        if (CompatGui.getHandlerForNode(node).handleDialogHeaderClick(this, node, x, y, dialogW, mX, mY, button, parallelBox, parent)) {
            invalidateFilteredCatalog();
            return true;
        }
        if (activeAddonsView.mouseClicked(mX, mY, node, x, y, dialogW)) return true;

        // Category chips
        if (mY >= y + 128 && mY <= y + 148 && mX >= x + 10 && mX <= x + dialogW - 10) {
            Font font = Minecraft.getInstance().font;
            int chipX = x + 10 - (int) addonCatalogView.getCategoryScrollX();
            for (CoreCatalogAddon.Category cat : addonCatalogView.getAllCategoriesForFilter(node)) {
                int bw = font.width(ClientDialogAddons.categoryLabel(cat)) + 12;
                if (in(mX, mY, chipX, y + 130, bw, 16)) {
                    setSelectedCategory(cat);
                    return true;
                }
                chipX += bw + 4;
            }
        }

        int bodyX = x + 10, bodyY = y + 156, bodyW = dialogW - 20, bodyH = f.h() - 166;
        switch (body()) {
            case CUSTOM:
                return customAddonBuilderView.mouseClicked(mX, mY, button, bodyX, bodyY, bodyW, node);
            case OVERRIDE:
                return recipeOverrideView.mouseClicked(mX, mY, bodyX, bodyY, bodyW, bodyH);
            case THREADING:
                if (threadingHelixView.mouseClicked(bodyX, bodyY, bodyW, bodyH, mX, mY, node)) {
                    CompatStarTech.syncThreadingAddons(node);
                    invalidateFilteredCatalog();
                    parent.markSummaryDirty();
                }
                return true;
            case BOILER:
                return createBoilerConfigView.mouseClicked(node, bodyX, bodyY, bodyW, bodyH, mX, mY, button, parent);
            case MCF:
                if (mcfConfigView.mouseClicked(bodyX, bodyY, bodyW, bodyH, mX, mY, button, node)) parent.markSummaryDirty();
                return true;
            case BACTERIA:
                if (bacteriaStatsConfigView.mouseClicked(bodyX, bodyY, mX, mY, button, node)) parent.markSummaryDirty();
                return true;
            default:
                return addonCatalogView.mouseClicked(mX, mY, button, node, bodyX, bodyY, bodyW, bodyH);
        }
    }

    private void toggleMultiblock() {
        boolean nextMb = !node.isMultiblock();
        node.setMultiblock(nextMb);
        var adapter = CoreMods.getAdapterForNode(node);
        if (nextMb) {
            if (node.getSteamMode().isSteam()) node.setSteamMode(CoreModelTypes.SteamMode.NONE);
            var mbWs = adapter.getPreferredMultiblockWorkstation(node, node.getAvailableWorkstations());
            if (mbWs != null) node.setMachineIcon(mbWs);
            int defPar = adapter.getDefaultParallel(node);
            if (defPar > 1 && node.getParallel() <= 1) node.setParallel(defPar);
        } else {
            var sbWs = adapter.getWorkstationForTier(node, node.getTargetTier());
            if (sbWs == null) sbWs = node.getSingleblockWorkstation();
            if (sbWs != null) node.setMachineIcon(sbWs);
        }
        CoreModelNodeLogic.HardwareSync.purgeIncompatibleAddons(node);
        CoreModelNodeLogic.HardwareSync.clampParallel(node);
        rebind(node);
        parent.markSummaryDirty();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        boolean handled = visible && node != null && scroll(frame(mouseX, mouseY, parent.width, parent.height), delta);
        syncCompoundIfApplicable();
        return handled;
    }

    private boolean scroll(Frame f, double delta) {
        int mX = f.mX(), mY = f.mY(), x = f.x(), y = f.y(), dialogW = f.w();

        if (mY >= y + 26 && mY <= y + 68 && mX >= x + 6 && mX <= x + dialogW - 6
                && CompatGui.getHandlerForNode(node).handleDialogHeaderScroll(this, node, x, y, dialogW, mX, mY, delta)) {
            return true;
        }
        if (mY >= y + 128 && mY <= y + 148 && mX >= x + 10 && mX <= x + dialogW - 10) {
            addonCatalogView.scrollCategories(delta);
            return true;
        }
        if (mY >= y + 70 && mY <= y + 124) {
            activeAddonsView.scroll(delta);
            return true;
        }

        int bodyX = x + 10, bodyY = y + 156, bodyW = dialogW - 20, bodyH = f.h() - 166;
        return switch (body()) {
            case OVERRIDE -> recipeOverrideView.mouseScrolled(mX, mY, delta, bodyX, bodyY, bodyW);
            case CUSTOM, THREADING -> false;
            case MCF -> mcfConfigView.mouseScrolled(mX, mY, delta, bodyX, bodyY, bodyW, bodyH);
            default -> addonCatalogView.mouseScrolled(delta, node, bodyW, bodyH);
        };
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!visible) return false;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
        } else if (parallelBox.isFocused()) {
            parallelBox.keyPressed(keyCode, scanCode, modifiers);
        } else {
            switch (body()) {
                case CUSTOM -> customAddonBuilderView.keyPressed(keyCode, scanCode, modifiers);
                case OVERRIDE -> recipeOverrideView.keyPressed(keyCode, scanCode, modifiers);
                case THREADING -> { }
                default -> addonCatalogView.keyPressed(keyCode, scanCode, modifiers);
            }
        }
        return true;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!visible) return false;
        if (parallelBox.isFocused()) return parallelBox.charTyped(codePoint, modifiers);
        return switch (body()) {
            case CUSTOM -> customAddonBuilderView.charTyped(codePoint, modifiers);
            case OVERRIDE -> recipeOverrideView.charTyped(codePoint, modifiers);
            case THREADING -> false;
            default -> addonCatalogView.charTyped(codePoint, modifiers);
        };
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY, int screenWidth, int screenHeight) {
        if (!visible || node == null) return false;
        Frame f = frame(mouseX, mouseY, screenWidth, screenHeight);
        float scale = currentFontScale.scale;
        CompatGui.getHandlerForNode(node).handleDialogHeaderDrag(this, node, f.x(), f.y(), f.w(), f.mX(), f.mY(), button, dragX / scale, dragY / scale);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean handled = false;
        if (visible && node != null) {
            Frame f = frame(mouseX, mouseY, parent.width, parent.height);
            if (CompatGui.getHandlerForNode(node).handleDialogHeaderRelease(this, node, f.x(), f.y(), f.w(), f.mX(), f.mY(), button, parallelBox, parent)) {
                invalidateFilteredCatalog();
            }
            handled = true;
        }
        syncCompoundIfApplicable();
        return handled;
    }

    private void handlePresetButtonClick(int button, ResourceLocation catId) {
        CoreModelPresets presets = CoreModelPresets.getInstance();
        boolean hasPreset = presets.hasPreset(catId);
        String catDisplayName = catId.getPath();
        if (button == 1) {
            if (!hasPreset) return;
            presets.removePreset(catId);
            CoreStorage.getInstance().saveForCurrentContext();
            ClientGuiWidgets.Notice.show(Component.literal("§e↺ ").append(Component.translatable("message.gtcalcboard.preset_cleared", catDisplayName)));
            playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.9F);
        } else if ((Screen.hasAltDown() || Screen.hasShiftDown()) && hasPreset) {
            presets.getPreset(catId).applyTo(node);
            syncParallelBox();
            invalidateFilteredCatalog();
            parent.markSummaryDirty();
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.preset_reapplied", catDisplayName)));
            playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
        } else {
            presets.setPreset(CoreModelPresets.Preset.fromNode(node));
            CoreStorage.getInstance().saveForCurrentContext();
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.preset_saved", catDisplayName)));
            playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
        }
    }

    private static void playSound(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }
}
