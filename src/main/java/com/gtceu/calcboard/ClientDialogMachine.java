package com.gtceu.calcboard;

import static com.gtceu.calcboard.ClientDialog.inside;
import static com.gtceu.calcboard.ClientDialog.text;

import com.gtceu.calcboard.ClientDialog.Kit;
import com.gtceu.calcboard.ClientGui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.*;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/**
 * Machine settings dialog. Top to bottom: title bar buttons, the machine's own header controls (from {@link CompatGui}),
 * the installed add-ons tray, the category chips, and a lower body that shows the add-on catalog or a special view
 * (custom add-on, recipe override, threading helix, Create boiler, MCF modules, bacteria stats).
 * The whole dialog is drawn scaled by the font scale, so mouse positions are turned into dialog space first.
 */
public class ClientDialogMachine implements ClientDialog.Modal {

    private static final int DIALOG_WIDTH = 500;
    private static final int DIALOG_HEIGHT = 295;

    public final ClientGuiScreen parent;
    private CoreModelNode node;
    private boolean visible = false;
    private final Kit kit = new Kit();
    /** The mouse button of the click being handled: right click steps the font scale back, opens the machine picker or clears the preset. */
    private int button;

    public CoreCatalogAddon.Category selectedCategory = null;
    public boolean isCustomBuilderActive = false;

    private final ClientDialogAddons.ActiveAddons activeAddonsView;
    public final ClientDialogAddons.CatalogView addonCatalogView;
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
    public List<Component> deferredTooltip = null;
    private Runnable onCloseCallback = null;

    /** Dialog zoom; each step's name is in the lang files under font_scale. */
    private enum FontScale {
        MINI(0.75f), COMPACT(0.85f), NORMAL(1.0f), LARGE(1.15f), HUGE(1.30f);

        private final float scale;

        FontScale(float scale) {
            this.scale = scale;
        }

        String label() {
            return String.format(Locale.ROOT, "%.2fx", scale);
        }

        String key() {
            return "gui.gtcalcboard.font_scale." + name().toLowerCase(Locale.ROOT);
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
    private record Frame(int mX, int mY, int x, int y, int w, int h) {
        int bodyX() { return x + 10; }
        int bodyY() { return y + 156; }
        int bodyW() { return w - 20; }
        int bodyH() { return h - 166; }
    }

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
        this.parallelBox.setResponder(s -> {
            if (isSyncingParallelBox || node == null || node.isMultiblock() || CompatGregtechCombustion.isCombustionEngine(node)) return;
            try {
                int p = Integer.parseInt(s.trim());
                if (p >= 1 && p <= 100000) {
                    node.setParallel(p);
                    node.setCustomParallel(p);
                    syncCompoundIfApplicable();
                    parent.markSummaryDirty();
                }
            } catch (NumberFormatException ignored) {}
        });
    }

    public void setSelectedCategory(CoreCatalogAddon.Category category) {
        this.selectedCategory = category;
        this.isCustomBuilderActive = (category == CoreCatalogAddon.Category.CUSTOM);
        addonCatalogView.invalidateCache();
        addonCatalogView.ensureCategoryVisible(node, category, DIALOG_WIDTH);
    }

    public void open(CoreModelNode node, CoreCatalogAddon.Category initialCategory, Runnable onCloseCallback) {
        this.node = node;
        this.onCloseCallback = onCloseCallback;
        this.visible = true;
        this.selectedCategory = initialCategory != null ? initialCategory : getDefaultCategoryForNode(node);
        this.isCustomBuilderActive = (selectedCategory == CoreCatalogAddon.Category.CUSTOM);

        CoreCatalogAddon.Catalog catalog = CoreCatalogAddon.Catalog.getInstance();
        this.lastObservedCatalogVersion = catalog.catalogVersion;
        this.wasReady = catalog.isFastLoaded && CoreCatalogCapabilities.INSTANCE.isBaked();
        this.wasExhaustiveComplete = catalog.isExhaustiveScanComplete;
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
        CompatStarTech.syncThreadingAddons(node);
    }

    private static CoreCatalogAddon.Category getDefaultCategoryForNode(CoreModelNode node) {
        if (Boolean.TRUE.equals(node.properties.get(CoreModelProps.IS_GENERIC_UNSUPPORTED))) return CoreCatalogAddon.Category.MANUAL_OVERRIDE;
        if (CompatCreate.Properties.isCreateBoiler(node)) return CoreCatalogAddon.Category.HEATER;
        if (CoreCatalogAddon.isTurbineMachine(node) && node.isMultiblock()) return CoreCatalogAddon.Category.ROTOR;
        if (CompatGregtechCombustion.isModularCombustionFrame(node)) return CoreCatalogAddon.Category.MCF_MODULE;
        if (CompatStarTech.Reflection.isBacterialHarvester(node)) return CoreCatalogAddon.Category.BACTERIA_STATS;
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
        parallelBox.setValue(String.valueOf(isCombustion ? 1 : Math.max(1, node.getParallel())));
        isSyncingParallelBox = false;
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
        parent.rebuildWidgets();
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

    private Body body() {
        if (isCustomBuilderActive) return Body.CUSTOM;
        if (selectedCategory == CoreCatalogAddon.Category.MANUAL_OVERRIDE) return Body.OVERRIDE;
        if (selectedCategory == CoreCatalogAddon.Category.THREADING) return Body.THREADING;
        if (selectedCategory == CoreCatalogAddon.Category.HEATER && CompatCreate.Properties.isCreateBoiler(node)) return Body.BOILER;
        if (selectedCategory == CoreCatalogAddon.Category.MCF_MODULE && CompatGregtechCombustion.isModularCombustionFrame(node)) return Body.MCF;
        if (selectedCategory == CoreCatalogAddon.Category.BACTERIA_STATS && CompatStarTech.Reflection.isBacterialHarvester(node)) return Body.BACTERIA;
        return Body.CATALOG;
    }

    /** Rebuilds the add-on lists once the catalog changes or finishes loading. */
    private void watchCatalog() {
        CoreCatalogAddon.Catalog catalog = CoreCatalogAddon.Catalog.getInstance();
        boolean ready = !wasReady && catalog.isFastLoaded && CoreCatalogCapabilities.INSTANCE.isBaked();
        boolean exhaustive = !wasExhaustiveComplete && catalog.isExhaustiveScanComplete;
        if (catalog.catalogVersion != lastObservedCatalogVersion || ready || exhaustive) addonCatalogView.invalidateCache();
        lastObservedCatalogVersion = catalog.catalogVersion;
        wasReady |= ready;
        wasExhaustiveComplete |= exhaustive;
    }

    @Override
    public void renderModal(ClientDialog.ModalContext context) {
        if (!visible || node == null) return;
        GuiGraphics g = context.graphics();
        int screenWidth = context.screenWidth(), screenHeight = context.screenHeight();
        this.deferredTooltip = null;
        watchCatalog();

        g.fill(0, 0, screenWidth, screenHeight, 0x99000000);
        float scale = currentFontScale.scale;
        int cx = screenWidth / 2;
        int cy = screenHeight / 2;
        g.pose().pushPose();
        g.pose().translate(0, 0, 600);
        g.pose().translate(cx, cy, 0);
        g.pose().scale(scale, scale, 1.0f);
        g.pose().translate(-cx, -cy, 0);

        Frame f = frame(context.mouseX(), context.mouseY(), screenWidth, screenHeight);
        int mX = f.mX(), mY = f.mY(), x = f.x(), y = f.y(), dialogW = f.w();
        Kit k = kit.begin(g, mX, mY);
        k.panel(x, y, dialogW, f.h());
        k.box(x, y, dialogW, 23, Theme.BAR, Theme.LINE);
        drawTitleBar(k, f);

        // The machine's own header controls
        k.box(x + 6, y + 26, dialogW - 12, 40, Theme.CARD, Theme.LINE);
        CompatGui.getHandlerForNode(node).renderDialogHeader(this, g, k.font, node, x, y, dialogW, mX, mY, context.partialTicks(), parallelBox, parent);

        activeAddonsView.render(g, k.font, node, x, y, dialogW, mX, mY);

        k.box(x + 6, y + 128, dialogW - 12, 20, Theme.CARD, Theme.LINE);
        addonCatalogView.renderCategoryFilterChips(g, k.font, node, x + 10, y + 130, dialogW, mX, mY);
        chipHits(k, x, y, dialogW);

        k.box(x + 6, y + 152, dialogW - 12, f.h() - 158, Theme.SLOT, Theme.LINE);
        int bodyX = f.bodyX(), bodyY = f.bodyY(), bodyW = f.bodyW(), bodyH = f.bodyH();
        switch (body()) {
            case CUSTOM -> customAddonBuilderView.render(g, k.font, bodyX, bodyY, bodyW, mX, mY);
            case OVERRIDE -> recipeOverrideView.render(g, k.font, bodyX, bodyY, bodyW, bodyH, mX, mY);
            case THREADING -> threadingHelixView.render(g, k.font, node, bodyX, bodyY, bodyW, bodyH, mX, mY);
            case BOILER -> createBoilerConfigView.render(g, k.font, node, bodyX, bodyY, bodyW, bodyH, mX, mY);
            case MCF -> mcfConfigView.render(g, k.font, node, bodyX, bodyY, bodyW, bodyH, mX, mY);
            case BACTERIA -> bacteriaStatsConfigView.render(g, k.font, node, bodyX, bodyY, bodyW, bodyH, mX, mY);
            case CATALOG -> addonCatalogView.renderCatalogGrid(g, k.font, node, bodyX, bodyY, bodyW, bodyH, mX, mY);
        }
        g.pose().popPose();

        if (deferredTooltip != null && !deferredTooltip.isEmpty()) {
            g.flush();
            com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            com.mojang.blaze3d.systems.RenderSystem.disableDepthTest();
            g.pose().pushPose();
            g.pose().translate(0, 0, 1000);
            ClientRenderTooltips.Board.renderComponentTooltip(g, k.font, deferredTooltip, context.mouseX(), context.mouseY(), screenWidth, screenHeight);
            g.pose().popPose();
        }
    }

    /** Machine name, then from the right: close, font scale, block mode toggle, switch recipe, category preset. */
    private void drawTitleBar(Kit k, Frame f) {
        int x = f.x(), y = f.y();
        int closeX = x + f.w() - 20;
        k.closeBox(closeX + 1, y + 4, this::close);

        int fontX = closeX - 48;
        if (k.button("Aa " + currentFontScale.label(), fontX, y + 4, 44, 14, () -> currentFontScale = currentFontScale.step(button == 1 ? -1 : 1))) {
            deferredTooltip = List.of(
                    Component.translatable("gui.gtcalcboard.config.font_scale", text(currentFontScale.key())),
                    Component.translatable("gui.gtcalcboard.config.font_scale.tooltip"));
        }

        int switchX = fontX - 78;
        if (node.hasMultiblockOption()) {
            int toggleX = fontX - 88;
            switchX = toggleX - 78;
            boolean isMb = node.isMultiblock();
            String modeKey = isMb ? "gui.gtcalcboard.config.multiblock_mode" : "gui.gtcalcboard.config.singleblock_mode";
            if (k.tab(k.font.plainSubstrByWidth(text(modeKey), 80), toggleX, y + 3, 84, 16, isMb, () -> {
                if (button == 1) parent.dialogManager.openMachineSelectorDialog(node);
                else toggleMultiblock();
            })) {
                deferredTooltip = List.of(
                        Component.literal(isMb ? "§a▦ " : "§7▦ ").append(Component.translatable(modeKey)),
                        Component.literal("§7[Click]: §f" + text(isMb ? "gui.gtcalcboard.tooltip.switch_to_singleblock" : "gui.gtcalcboard.tooltip.switch_to_multiblock")),
                        Component.literal("§e[Right-Click]: §f" + text("gui.gtcalcboard.tooltip.switch_machine_hint")));
            }
        }

        k.button(k.font.plainSubstrByWidth("⟲ " + text("gui.gtcalcboard.switch_recipe.short_btn"), 70), switchX, y + 3, 74, 16,
                () -> parent.dialogManager.openRecipeSwitchDialog(node));

        int presetX = switchX - 80;
        ResourceLocation catId = node.getRecipeCategoryId() != null ? node.getRecipeCategoryId() : node.getMachineIcon();
        boolean hasPreset = catId != null && CoreModelTypes.Presets.INSTANCE.hasPreset(catId);
        String presetLabel = "★ " + text(hasPreset ? "gui.gtcalcboard.config.preset.active" : "gui.gtcalcboard.config.preset.set");
        if (k.tab(k.font.plainSubstrByWidth(presetLabel, 72), presetX, y + 3, 76, 16, hasPreset, () -> {
            if (catId != null) handlePresetButtonClick(catId);
        })) {
            deferredTooltip = presetTooltip(catId, hasPreset);
        }

        String title = "⚙ " + node.name;
        int maxTitleW = presetX - (x + 8) - 6;
        if (k.font.width(title) > maxTitleW) {
            title = k.font.plainSubstrByWidth(title, Math.max(16, maxTitleW - k.font.width("..."))) + "...";
        }
        k.text(title, x + 8, y + 7, Theme.TEXT);
        if (k.hover(x + 8, y + 4, presetX - 6 - (x + 8), 16)) {
            List<Component> tt = new ArrayList<>();
            tt.add(Component.literal("⚙ ").append(Component.translatable("gui.gtcalcboard.config_dialog_title", node.name)));
            CoreModelGraph graph = parent.getGraph();
            if (!node.role.isOperational(graph)) {
                tt.add(Component.literal("§c⚠ " + text("gui.gtcalcboard.node_warning.inactive")));
                for (Component w : node.getOperationalWarnings(graph)) tt.add(Component.literal("§c❌ ").append(w));
            }
            deferredTooltip = tt;
        }
    }

    private static List<Component> presetTooltip(ResourceLocation catId, boolean hasPreset) {
        Component catLine = Component.translatable("gui.gtcalcboard.config.preset.category", "§b" + (catId != null ? catId.toString() : "Unknown"));
        Component rule = Component.literal("§8§m------------------------");
        if (hasPreset) {
            return List.of(
                    Component.literal("§6★ ").append(Component.translatable("gui.gtcalcboard.config.preset.tooltip_active_title")),
                    catLine, rule,
                    Component.translatable("gui.gtcalcboard.config.preset.tooltip_update"),
                    Component.translatable("gui.gtcalcboard.config.preset.tooltip_reapply"),
                    Component.translatable("gui.gtcalcboard.config.preset.tooltip_clear"));
        }
        return List.of(
                Component.literal("§f★ ").append(Component.translatable("gui.gtcalcboard.config.preset.tooltip_set_title")),
                catLine, rule,
                Component.translatable("gui.gtcalcboard.config.preset.tooltip_set_desc"),
                Component.translatable("gui.gtcalcboard.config.preset.tooltip_click_save"));
    }

    /**
     * Click areas for the category chips, which ClientDialogAddons draws without actions. Same geometry as there:
     * when the chips scroll they sit 8px in from each side, and a chip is clickable only where it shows.
     */
    private void chipHits(Kit k, int x, int y, int dialogW) {
        List<CoreCatalogAddon.Category> cats = addonCatalogView.getAllCategoriesForFilter(node);
        int availW = dialogW - 20;
        int totalW = -4;
        for (CoreCatalogAddon.Category cat : cats) totalW += k.font.width(ClientDialogAddons.categoryLabel(cat)) + 16;
        int inset = totalW > availW ? 8 : 0;
        int left = x + 10 + inset, right = x + 10 + availW - inset;
        int chipX = left - (int) addonCatalogView.categoryScrollX;
        for (CoreCatalogAddon.Category cat : cats) {
            int bw = k.font.width(ClientDialogAddons.categoryLabel(cat)) + 12;
            int l = Math.max(chipX, left), r = Math.min(chipX + bw, right);
            if (r > l) k.hit(l, y + 130, r - l, 16, () -> setSelectedCategory(cat));
            chipX += bw + 4;
        }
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
        if (addon.parallelMultiplier > 1) sb.append("§a⚡").append(addon.parallelMultiplier).append("x ");
        if (addon.durationMultiplier != 1.0) sb.append("§b⏱").append(CoreUtil.Numbers.formatMultiplier(addon.durationMultiplier)).append("x ");
        if (addon.eutMultiplier != 1.0) sb.append("§e⚡").append(CoreUtil.Numbers.formatMultiplier(addon.eutMultiplier)).append("x ");
        String res = sb.toString().trim();
        return !res.isEmpty() ? res : "§7" + text("gui.gtcalcboard.addon.subtitle.default");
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
        tooltip.add(Component.literal("§7[Debug] §8ID: §7" + addon.id));
        if (addon.itemIcon != null) tooltip.add(Component.literal("§7[Debug] §8Icon: §e" + addon.itemIcon));
        if (addon.category != null) tooltip.add(Component.literal("§7[Debug] §8Category: §d" + addon.category.name()));
        if (addon.discoverySource != null && !addon.discoverySource.isEmpty()) {
            tooltip.add(Component.literal("§7[Debug] §8Provenance / Origin:"));
            tooltip.add(Component.literal(" §b↳ " + addon.discoverySource));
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

    /** Any mouse button reaches the title bar buttons and chips, as before; their actions read {@link #button}. */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button, int screenWidth, int screenHeight) {
        if (!visible || node == null) return false;
        this.button = button;
        Frame f = frame(mouseX, mouseY, screenWidth, screenHeight);
        boolean handled = kit.click(f.mX(), f.mY()) || clickViews(f, button);
        syncCompoundIfApplicable();
        return handled;
    }

    private boolean clickViews(Frame f, int button) {
        int mX = f.mX(), mY = f.mY();
        if (CompatGui.getHandlerForNode(node).handleDialogHeaderClick(this, node, f.x(), f.y(), f.w(), mX, mY, button, parallelBox, parent)) {
            addonCatalogView.invalidateCache();
            return true;
        }
        if (activeAddonsView.mouseClicked(mX, mY, node, f.x(), f.y(), f.w())) return true;

        int bodyX = f.bodyX(), bodyY = f.bodyY(), bodyW = f.bodyW(), bodyH = f.bodyH();
        switch (body()) {
            case CUSTOM:
                return customAddonBuilderView.mouseClicked(mX, mY, button, bodyX, bodyY, bodyW, node);
            case OVERRIDE:
                return recipeOverrideView.mouseClicked(mX, mY, bodyX, bodyY, bodyW, bodyH);
            case THREADING:
                if (threadingHelixView.mouseClicked(bodyX, bodyY, bodyW, bodyH, mX, mY, node)) {
                    CompatStarTech.syncThreadingAddons(node);
                    addonCatalogView.invalidateCache();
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
        if (inside(mX, mY, x + 6, y + 26, dialogW - 12, 42)
                && CompatGui.getHandlerForNode(node).handleDialogHeaderScroll(this, node, x, y, dialogW, mX, mY, delta)) {
            return true;
        }
        if (inside(mX, mY, x + 10, y + 128, dialogW - 20, 20)) {
            addonCatalogView.scrollCategories(delta);
            return true;
        }
        if (mY >= y + 70 && mY <= y + 124) {
            activeAddonsView.scroll(delta);
            return true;
        }
        return switch (body()) {
            case OVERRIDE -> recipeOverrideView.mouseScrolled(mX, mY, delta, f.bodyX(), f.bodyY(), f.bodyW());
            case CUSTOM, THREADING -> false;
            case MCF -> mcfConfigView.mouseScrolled(mX, mY, delta, f.bodyX(), f.bodyY(), f.bodyW(), f.bodyH());
            default -> addonCatalogView.mouseScrolled(delta, node, f.bodyW(), f.bodyH());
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
        if (!visible || node == null) return false;
        Frame f = frame(mouseX, mouseY, parent.width, parent.height);
        if (CompatGui.getHandlerForNode(node).handleDialogHeaderRelease(this, node, f.x(), f.y(), f.w(), f.mX(), f.mY(), button, parallelBox, parent)) {
            addonCatalogView.invalidateCache();
        }
        syncCompoundIfApplicable();
        return true;
    }

    /** Click saves this machine as the preset for its recipe type, Shift/Alt-click applies it again, right click clears it. */
    private void handlePresetButtonClick(ResourceLocation catId) {
        CoreModelTypes.Presets presets = CoreModelTypes.Presets.INSTANCE;
        boolean hasPreset = presets.hasPreset(catId);
        String catDisplayName = catId.getPath();
        if (button == 1) {
            if (!hasPreset) return;
            presets.removePreset(catId);
            CoreStorage.getInstance().saveForCurrentContext();
            ClientGuiWidgets.Notice.show(Component.literal("§e↺ ").append(Component.translatable("message.gtcalcboard.preset_cleared", catDisplayName)));
            return;
        }
        if ((Screen.hasAltDown() || Screen.hasShiftDown()) && hasPreset) {
            presets.getPreset(catId).applyTo(node);
            syncParallelBox();
            addonCatalogView.invalidateCache();
            parent.markSummaryDirty();
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.preset_reapplied", catDisplayName)));
        } else {
            presets.setPreset(CoreModelTypes.Presets.Preset.fromNode(node));
            CoreStorage.getInstance().saveForCurrentContext();
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.preset_saved", catDisplayName)));
        }
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
    }

    /**
     * Dialog for switching the machine (or multiblock controller) of a node. Machine presets are applied on selection.
     */
    public static class Picker extends ClientDialog.Popup {

        /** A machine row, with its tags and tooltip worked out once when the list is built. */
        private record MachineEntry(ResourceLocation id, ItemStack itemStack, String displayName, boolean isMultiblock, boolean isSteam,
                                    CoreModelTypes.Voltage tier, boolean isCurrent, List<MachineBadge> badges, List<Component> tooltip) {}

        /** A tag after a machine's name. A tier tag is drawn as the tier label instead of text. */
        private record MachineBadge(String text, int color, CoreModelTypes.Voltage tier) {
            MachineBadge(String text, int color) {
                this(text, color, null);
            }

            int width() {
                return tier != null ? ClientGui.TierLabel.width(tier) : Minecraft.getInstance().font.width(text) + 6;
            }
        }

        private static final int ROW_HEIGHT = 24;
        private static final int SEARCH_W = 140;
        private static final int LIST_Y = 44;

        private CoreModelNode node;
        private final EditBox searchBox;
        private final List<MachineEntry> allEntries = new ArrayList<>();
        private final List<MachineEntry> filteredEntries = new ArrayList<>();
        private double scrollY = 0.0;
        private double maxScrollY = 0.0;

        public Picker(ClientGuiScreen parent) {
            super(parent, 540, 280);
            this.searchBox = new EditBox(Minecraft.getInstance().font, 0, 0, SEARCH_W, 14,
                    Component.translatable("gui.gtcalcboard.search.placeholder"));
            this.searchBox.setHint(Component.translatable("gui.gtcalcboard.search.placeholder"));
            this.searchBox.setMaxLength(30);
            this.searchBox.setResponder(s -> {
                this.scrollY = 0.0;
                updateFilteredList(s.trim().toLowerCase(Locale.ROOT));
            });
        }

        public void open(CoreModelNode node) {
            if (node == null) return;
            this.node = node;
            this.visible = true;
            searchBox.setValue("");
            searchBox.setFocused(false);
            this.scrollY = 0.0;
            populateEntries();
            updateFilteredList("");
        }

        @Override
        public void close() {
            super.close();
            searchBox.setFocused(false);
        }

        @Override
        public boolean closesOnOutsideClick() {
            return true;
        }

        private void populateEntries() {
            allEntries.clear();

            Set<ResourceLocation> wsSet = new LinkedHashSet<>(CoreModelNodeLogic.Workstations.getMultiblockWorkstations(node));
            boolean multiblockOnly = CoreModelNodeLogic.Workstations.isMultiblockOnly(node);
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws != null && (!multiblockOnly || CoreCatalogMultiblocks.isMultiblock(ws))) wsSet.add(ws);
            }
            ResourceLocation currentIcon = node.getMachineIcon();
            if (currentIcon != null && (!multiblockOnly || CoreCatalogMultiblocks.isMultiblock(currentIcon))) {
                wsSet.add(currentIcon);
            }

            boolean isLiveRegistry = !ForgeRegistries.ITEMS.isEmpty();
            for (ResourceLocation ws : wsSet) {
                if (ws == null || (multiblockOnly && !CoreCatalogMultiblocks.isMultiblock(ws))) continue;
                var item = ForgeRegistries.ITEMS.getValue(ws);
                ItemStack stack = (item != null && item != Items.AIR) ? new ItemStack(item) : ItemStack.EMPTY;
                if (stack.isEmpty()) {
                    var block = ForgeRegistries.BLOCKS.getValue(ws);
                    if (block != null && block.asItem() != Items.AIR) stack = new ItemStack(block.asItem());
                }
                // In the live game, skip IDs with no registered item or block (unmapped placeholders)
                if (isLiveRegistry && stack.isEmpty()) continue;
                allEntries.add(entry(ws, stack, !stack.isEmpty() ? stack.getHoverName().getString() : CoreModelNodeLogic.Workstations.formatId(ws), currentIcon));
            }

            // Fallback when nothing resolved (e.g. empty registries): list the raw IDs
            if (allEntries.isEmpty()) {
                for (ResourceLocation ws : wsSet) {
                    if (ws != null) allEntries.add(entry(ws, ItemStack.EMPTY, CoreModelNodeLogic.Workstations.formatId(ws), currentIcon));
                }
            }

            allEntries.sort(Comparator.comparing((MachineEntry e) -> !e.isMultiblock())
                    .thenComparing(e -> !e.isSteam())
                    .thenComparingInt(e -> e.tier() != null ? e.tier().ordinal() : -1)
                    .thenComparing(MachineEntry::displayName, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(e -> e.id().toString()));
        }

        private void updateFilteredList(String query) {
            filteredEntries.clear();
            for (MachineEntry entry : allEntries) {
                if (query.isEmpty()
                        || entry.displayName().toLowerCase(Locale.ROOT).contains(query)
                        || entry.id().getPath().toLowerCase(Locale.ROOT).contains(query)) {
                    filteredEntries.add(entry);
                }
            }
        }

        private static CoreModelTypes.Voltage extractTier(ResourceLocation ws) {
            String path = ws.getPath().toLowerCase(Locale.ROOT);
            for (CoreModelTypes.Voltage tier : CoreModelTypes.Voltage.values()) {
                String name = tier.name().toLowerCase(Locale.ROOT);
                if (path.startsWith(name + "_") || path.contains("_" + name + "_") || path.endsWith("_" + name)) return tier;
            }
            return null;
        }

        private static MachineEntry entry(ResourceLocation ws, ItemStack stack, String name, ResourceLocation currentIcon) {
            boolean multi = CoreCatalogMultiblocks.isMultiblock(ws), steam = CoreCatalogMultiblocks.isSteamMultiblock(ws);
            boolean coil = CoreCatalogMultiblocks.isCoilMultiblock(ws), parallelHatch = CoreCatalogMultiblocks.supportsParallelHatch(ws, null, null);
            boolean batch = CoreCatalogMultiblocks.supportsBatchMode(ws, null), boost = CoreCatalogMultiblocks.supportsThroughputBoosting(ws);
            boolean bulk = CoreCatalogMultiblocks.supportsBulkProcessing(ws), laser = CoreCatalogMultiblocks.supportsLaserHatch(ws, null);
            boolean rotor = CoreCatalogMultiblocks.supportsTurbineRotor(ws, null), current = ws.equals(currentIcon);
            int helix = CoreCatalogMultiblocks.getMaxHelixCount(ws), parallel = CoreCatalogMultiblocks.getDefaultParallel(ws);
            CoreModelTypes.Voltage tier = extractTier(ws);

            List<MachineBadge> b = new ArrayList<>();
            if (multi) b.add(new MachineBadge("🏛 " + text("gui.gtcalcboard.multiblock_badge"), Theme.MODULE));
            else if (steam) b.add(new MachineBadge("♨ " + text("gui.gtcalcboard.steam_badge"), Theme.OUTPUT));
            else if (tier != null) b.add(new MachineBadge(tier.name, 0, tier));
            if (coil) b.add(new MachineBadge("♨ Coil", Theme.OUTPUT));
            if (boost) b.add(new MachineBadge("⚡ " + text("gui.gtcalcboard.throughput_boosting_badge"), Theme.POWER));
            if (bulk) b.add(new MachineBadge("⚡ " + text("gui.gtcalcboard.bulk_processing_badge"), Theme.OUTPUT));
            if (batch) b.add(new MachineBadge("📦 " + text("gui.gtcalcboard.batch_mode_badge"), Theme.MODULE));
            if (helix > 0) b.add(new MachineBadge("🧬 " + text("gui.gtcalcboard.helix_badge", helix), Theme.INPUT));
            if (rotor) b.add(new MachineBadge("⚙ " + text("gui.gtcalcboard.rotor_badge"), Theme.SELECTED));
            if (laser) b.add(new MachineBadge("⚡ " + text("gui.gtcalcboard.laser_hatch_badge"), Theme.MODULE));
            if (parallelHatch) b.add(new MachineBadge("⚡ " + text("gui.gtcalcboard.parallel_hatch_badge"), Theme.POWER));
            if (parallel > 1) b.add(new MachineBadge("⚡ " + parallel + "x Par", Theme.INPUT));

            List<Component> t = new ArrayList<>();
            t.add(Component.literal((multi ? "§e🏛 " : "§b⚡ ") + name));
            t.add(Component.literal("§8ID: " + ws));
            if (parallel > 1) t.add(Component.literal("§7⚡ " + text("gui.gtcalcboard.tooltip.default_parallel", parallel)));
            if (parallelHatch) t.add(Component.literal("§a⚡ " + text("gui.gtcalcboard.tooltip.supports_parallel_hatch")));
            if (laser) t.add(Component.literal("§d⚡ " + text("gui.gtcalcboard.tooltip.supports_laser_hatch")));
            if (rotor) t.add(Component.literal("§6⚙ " + text("gui.gtcalcboard.tooltip.supports_turbine_rotor")));
            if (helix > 0) t.add(Component.literal("§b🧬 " + text("gui.gtcalcboard.tooltip.supports_threading_helix", helix)));
            if (batch) t.add(Component.literal("§d📦 " + text("gui.gtcalcboard.tooltip.supports_batch_mode")));
            if (boost) t.add(Component.literal("§a⚡ " + text("gui.gtcalcboard.tooltip.supports_throughput_boosting")));
            if (bulk) t.add(Component.literal("§6⚡ " + text("gui.gtcalcboard.tooltip.supports_bulk_processing")));
            if (coil) t.add(Component.literal("§6♨ " + text("gui.gtcalcboard.tooltip.requires_heating_coil")));
            if (multi) t.add(Component.literal("§d🏛 " + text("gui.gtcalcboard.tooltip.multiblock_structure")));
            t.add(Component.literal(current
                    ? "§a✔ " + text("gui.gtcalcboard.tooltip.currently_selected_machine")
                    : "§e[Click]: §f" + text("gui.gtcalcboard.tooltip.apply_machine_preset")));
            return new MachineEntry(ws, stack, name, multi, steam, tier, current, b, t);
        }

        @Override
        protected void draw(Kit k, int x, int y) {
            k.frame(x, y, w, h, "🏛 " + text("gui.gtcalcboard.machine_selector.title"));
            k.closeBox(x + w - 18, y + 3, this::close);
            k.text(text("gui.gtcalcboard.machine_selector.for_node", node.name), x + 12, y + 28, Theme.MUTED);
            searchBox.setX(x + w - 30 - SEARCH_W);
            searchBox.setY(y + 24);
            searchBox.render(k.g, k.mouseX, k.mouseY, 0);

            int listX = x + 10, listY = y + LIST_Y, listW = w - 20, listH = h - LIST_Y - 10;
            k.box(listX, listY, listW, listH, Theme.SLOT, Theme.SLOT_LINE);
            int totalH = filteredEntries.size() * ROW_HEIGHT;
            maxScrollY = Math.max(0, totalH - listH);
            scrollY = Math.max(0, Math.min(scrollY, maxScrollY));

            MachineEntry hovered = null;
            ClientGui.Scissor.enableScissor(k.g, listX, listY + 1, listX + listW, listY + listH - 1);
            for (int i = 0; i < filteredEntries.size(); i++) {
                int rowY = listY + 2 + i * ROW_HEIGHT - (int) scrollY;
                int top = Math.max(rowY, listY + 1), bottom = Math.min(rowY + ROW_HEIGHT - 2, listY + listH - 1);
                if (bottom > top && drawRow(k, filteredEntries.get(i), listX, rowY, listW, top, bottom)) hovered = filteredEntries.get(i);
            }
            k.g.disableScissor();

            if (maxScrollY > 0) {
                int barX = listX + listW - 6, barH = listH - 2;
                k.g.fill(barX, listY + 1, barX + 4, listY + 1 + barH, Theme.PANEL);
                int thumbH = Math.max(16, (int) ((double) listH / totalH * barH));
                int thumbY = listY + 1 + (int) (scrollY / maxScrollY * (barH - thumbH));
                k.g.fill(barX, thumbY, barX + 4, thumbY + thumbH, Theme.HOVER_LINE);
            }
            if (hovered != null) ClientRenderTooltips.Board.renderComponentTooltip(k.g, k.font, hovered.tooltip(), k.mouseX, k.mouseY);
        }

        /** One machine row; top and bottom are the part inside the list. Returns whether it is hovered. */
        private boolean drawRow(Kit k, MachineEntry e, int listX, int rowY, int listW, int top, int bottom) {
            boolean hov = k.row(listX + 2, top, listW - 10, bottom - top, e.isCurrent(), () -> select(e));
            if (ClientTutorial.INSTANCE.isMachineSelectorRowGlowing(e.id())) {
                int border = ClientTutorial.getGlowBorderColor(Theme.SELECTED);
                k.box(listX + 2, rowY, listW - 10, ROW_HEIGHT - 2, ClientTutorial.getGlowBgColor(Theme.CARD), border);
                k.g.renderOutline(listX + 1, rowY - 1, listW - 8, ROW_HEIGHT, border & 0x77FFFFFF);
            }
            if (!e.itemStack().isEmpty()) k.g.renderItem(e.itemStack(), listX + 6, rowY + 3);

            List<MachineBadge> badges = e.badges();
            int badgesW = 0;
            for (MachineBadge b : badges) badgesW += b.width() + 3;
            String name = (e.isCurrent() ? "✔ " : "") + e.displayName();
            k.text(k.font.plainSubstrByWidth(name, Math.max(80, listW - 46 - badgesW)), listX + 26, rowY + 7,
                    e.isCurrent() ? Theme.POWER : hov ? Theme.TEXT : Theme.MUTED);

            int badgeRight = listX + listW - 14;
            for (int i = badges.size() - 1; i >= 0; i--) {
                MachineBadge b = badges.get(i);
                badgeRight -= b.width() + 3;
                if (b.tier() != null) {
                    ClientGui.TierLabel.draw(k.g, b.tier(), badgeRight, rowY + 6);
                } else {
                    k.box(badgeRight, rowY + 4, b.width(), 14, Theme.CARD, Theme.CARD_LINE);
                    k.text(b.text(), badgeRight + 3, rowY + 7, b.color());
                }
            }
            return hov;
        }

        private void select(MachineEntry selected) {
            parent.actionHandler.switchMachineWorkstation(node, selected.id(), selected.displayName());
            close();
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (!visible) return false;
            boolean inSearch = searchBox.isMouseOver(mouseX, mouseY);
            if (inSearch || button == 0) searchBox.setFocused(inSearch);
            return (inSearch && searchBox.mouseClicked(mouseX, mouseY, button)) || super.mouseClicked(mouseX, mouseY, button);
        }

        @Override
        public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
            if (!visible || !ClientDialog.inside(mouseX, mouseY, x(), y(), w, h)) return false;
            scrollY = Math.max(0, Math.min(scrollY - delta * ROW_HEIGHT, maxScrollY));
            return true;
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (!visible) return false;
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close();
                return true;
            }
            if (!searchBox.isFocused()) return false;
            if (keyCode == GLFW.GLFW_KEY_ENTER && !filteredEntries.isEmpty()) {
                ClientDialog.clickSound(1.1F);
                select(filteredEntries.get(0));
                return true;
            }
            return searchBox.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        public boolean charTyped(char codePoint, int modifiers) {
            return visible && searchBox.isFocused() && searchBox.charTyped(codePoint, modifiers);
        }

        @Override
        public GuiEventListener getFocusedWidget() {
            return searchBox.isFocused() ? searchBox : null;
        }

        @Override
        public void tick() {
            searchBox.tick();
        }
    }
}
