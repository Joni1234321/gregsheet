package com.gtceu.calcboard;

import java.io.File;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;

/**
 * Singleton Coordinator managing Board persistence, active session state, display settings, and pages.
 */
public class CoreStorage {
    private static final CoreStorage INSTANCE = new CoreStorage();

    private final CoreStorageSettings settings = new CoreStorageSettings();
    public final CoreStoragePages pageManager = new CoreStoragePages();

    private final Map<String, Extension> storageExtensions = new ConcurrentHashMap<>();
    private final Map<String, CompoundTag> pendingExtensionTags = new ConcurrentHashMap<>();
    private static volatile Function<File, File> customSaveDirectoryProvider = null;

    private boolean autoLoaded = false;

    private CoreStorage() {
        // Keep the collapsed-folder list in step when folders are renamed or deleted.
        pageManager.addFolderChangeListener(event -> {
            boolean renamed = event.action() == FolderListener.FolderAction.RENAMED;
            if (!renamed && event.action() != FolderListener.FolderAction.DELETED) return;
            String old = event.oldPath();
            if (old == null || old.isEmpty()) return;
            Set<String> collapsed = settings.collapsedFolders;
            Set<String> hit = new HashSet<>();
            for (String f : collapsed) if (f.equals(old) || f.startsWith(old + "/")) hit.add(f);
            collapsed.removeAll(hit);
            String newPath = event.newPath();
            if (renamed && newPath != null && !newPath.isEmpty()) {
                for (String f : hit) collapsed.add(newPath + f.substring(old.length()));
            }
        });
    }

    public static CoreStorage getInstance() {
        INSTANCE.ensureLoaded();
        return INSTANCE;
    }

    public void registerStorageExtension(String key, Extension extension) {
        if (key == null || extension == null) return;
        storageExtensions.put(key, extension);
        CompoundTag pending = pendingExtensionTags.remove(key);
        if (pending != null) extension.deserialize(pending);
    }

    public void ensureLoaded() {
        if (autoLoaded) return;
        autoLoaded = true;
        File defaultFile = getDefaultSaveFile();
        if (defaultFile.exists()) loadFromFile(defaultFile);
    }

    public void resetToDefault() {
        pageManager.resetToDefault();
        settings.resetToDefault();
        CoreModelPresets.INSTANCE.clearAll();
        for (Extension ext : storageExtensions.values()) ext.onReset();
        autoLoaded = true;
    }

    public void reloadForCurrentContext() {
        resetToDefault();
        autoLoaded = false;
        ensureLoaded();
    }

    public void saveForCurrentContext() {
        if (autoLoaded) saveToFile(getDefaultSaveFile());
    }

    // Settings
    public CoreModelTypes.PowerDisplay getPowerDisplayMode() { return settings.powerDisplayMode; }
    public CoreModelTypes.PowerDisplay cyclePowerDisplayMode() { return settings.powerDisplayMode = settings.powerDisplayMode.next(); }

    public CoreModelTypes.FluidUnit getFluidUnitMode() { return settings.fluidUnitMode; }
    public void setFluidUnitMode(CoreModelTypes.FluidUnit mode) { settings.fluidUnitMode = mode != null ? mode : CoreModelTypes.FluidUnit.AUTO; }
    public CoreModelTypes.FluidUnit cycleFluidUnitMode() { return settings.fluidUnitMode = settings.fluidUnitMode.next(); }

    public CoreModelTypes.RateUnit getTimeUnit() { return settings.timeUnit; }
    public void setTimeUnit(CoreModelTypes.RateUnit unit) { settings.timeUnit = unit != null ? unit : CoreModelTypes.RateUnit.PER_SECOND; }
    public CoreModelTypes.RateUnit cycleTimeUnit() { return settings.timeUnit = settings.timeUnit.next(); }

    public boolean hasSeenWelcomePrompt() { return settings.hasSeenWelcomePrompt; }
    public void setHasSeenWelcomePrompt(boolean seen) { settings.hasSeenWelcomePrompt = seen; }

    public boolean isPauseGameInSingleplayer() { return settings.pauseGameInSingleplayer; }
    public void setPauseGameInSingleplayer(boolean pause) { settings.pauseGameInSingleplayer = pause; }

    public boolean isSummaryOverlayCollapsed() { return settings.summaryOverlayCollapsed; }
    public void setSummaryOverlayCollapsed(boolean collapsed) { settings.summaryOverlayCollapsed = collapsed; }

    public Set<String> getCollapsedFolders() { return settings.collapsedFolders; }

    public boolean isHotkeyHudExpanded() { return settings.hotkeyHudExpanded; }
    public void setHotkeyHudExpanded(boolean expanded) { settings.hotkeyHudExpanded = expanded; }

    public boolean isFavoritesDockExpanded() { return settings.favoritesDockExpanded; }
    public void setFavoritesDockExpanded(boolean expanded) { settings.favoritesDockExpanded = expanded; }

    public boolean isShowHotkeyHud() { return settings.showHotkeyHud; }
    public void setShowHotkeyHud(boolean show) { settings.showHotkeyHud = show; }

    public CoreModelTypes.WireAnimation getWireAnimationMode() { return settings.wireAnimationMode; }
    public void cycleWireAnimationMode() { settings.wireAnimationMode = settings.wireAnimationMode.next(); }
    public boolean isShowWirePulseAnimation() { return settings.wireAnimationMode != CoreModelTypes.WireAnimation.DISABLED; }

    public int getMaxHarmonizeScale() { return settings.maxHarmonizeScale; }
    public void setMaxHarmonizeScale(int scale) { settings.maxHarmonizeScale = Math.max(1, Math.min(256, scale)); }

    public double getHarmonizeSurplusTolerance() { return settings.harmonizeSurplusTolerance; }
    public void setHarmonizeSurplusTolerance(double tolerance) { settings.harmonizeSurplusTolerance = Math.max(0.0, Math.min(0.5, tolerance)); }
    public double cycleHarmonizeSurplusTolerance() {
        double[] steps = {0.0, 0.01, 0.02, 0.05, 0.10, 0.20};
        double next = steps[0];
        for (int i = 0; i < steps.length; i++) {
            if (Math.abs(steps[i] - settings.harmonizeSurplusTolerance) < 1e-4) {
                next = steps[(i + 1) % steps.length];
                break;
            }
        }
        setHarmonizeSurplusTolerance(next);
        return next;
    }

    public boolean isGridSnapEnabled() { return settings.gridSnapEnabled; }
    public void setGridSnapEnabled(boolean enabled) { settings.gridSnapEnabled = enabled; }
    public int getGridSnapSize() { return settings.gridSnapSize; }

    public boolean isShowDebugInfo() { return settings.showDebugInfo; }
    public void setShowDebugInfo(boolean show) { settings.showDebugInfo = show; }
    public void toggleDebugInfo() { settings.showDebugInfo = !settings.showDebugInfo; }

    public boolean isAutoRatioFractionalDefault() { return settings.autoRatioFractionalDefault; }
    public void setAutoRatioFractionalDefault(boolean fractional) { settings.autoRatioFractionalDefault = fractional; }

    public boolean isPreserveFractionalAnchor() { return settings.preserveFractionalAnchor; }
    public void setPreserveFractionalAnchor(boolean preserve) { settings.preserveFractionalAnchor = preserve; }

    public CoreModelTypes.GuiScale getBoardGuiScale() { return settings.boardGuiScale; }
    public CoreModelTypes.GuiScale cycleBoardGuiScale() {
        settings.boardGuiScale = settings.boardGuiScale.next();
        saveForCurrentContext();
        return settings.boardGuiScale;
    }

    public boolean isAddonCatalogListView() { return settings.addonCatalogListView; }
    public void setAddonCatalogListView(boolean listView) { settings.addonCatalogListView = listView; }

    public void setPageRemovalListener(Consumer<CoreStoragePages.Page> listener) { pageManager.pageRemovalListener = listener; }

    // Saving and loading
    public boolean saveToFile(File file) {
        CoreStoragePages.Page active = pageManager.getActivePage();
        return saveToFile(file, active.panX, active.panY, active.zoom);
    }

    public boolean saveToFile(File file, double panX, double panY, double zoom) {
        try {
            if (file == null) return false;
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();

            CoreStoragePages.Page active = pageManager.getActivePage();
            active.panX = panX;
            active.panY = panY;
            active.setZoom(zoom);

            CompoundTag rootTag = new CompoundTag();
            settings.serializeNBT(rootTag);
            pageManager.serializeNBT(rootTag);
            rootTag.put("categoryPresets", CoreModelPresets.INSTANCE.serializeNBT());
            for (Map.Entry<String, Extension> entry : storageExtensions.entrySet()) {
                CompoundTag extTag = entry.getValue().serialize();
                if (extTag != null) rootTag.put(entry.getKey(), extTag);
            }

            // Write a temp file first, so a crash mid-save never leaves a broken board file.
            File tempFile = new File(file.getParentFile(), file.getName() + ".tmp");
            NbtIo.writeCompressed(rootTag, tempFile);
            try {
                Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean loadFromFile(File file) {
        try {
            if (file == null || !file.exists()) return false;
            CompoundTag rootTag = NbtIo.readCompressed(file);
            settings.deserializeNBT(rootTag);
            if (rootTag.contains("categoryPresets", Tag.TAG_COMPOUND)) {
                CoreModelPresets.INSTANCE.deserializeNBT(rootTag.getCompound("categoryPresets"));
            } else {
                CoreModelPresets.INSTANCE.clearAll();
            }
            for (Map.Entry<String, Extension> entry : storageExtensions.entrySet()) {
                if (rootTag.contains(entry.getKey(), Tag.TAG_COMPOUND)) {
                    entry.getValue().deserialize(rootTag.getCompound(entry.getKey()));
                } else {
                    entry.getValue().onReset();
                }
            }
            // The AE2 part registers later; hand it its data when it does.
            if (rootTag.contains("ae2Bindings", Tag.TAG_COMPOUND) && !storageExtensions.containsKey("ae2Bindings")) {
                pendingExtensionTags.put("ae2Bindings", rootTag.getCompound("ae2Bindings"));
            }
            pageManager.deserializeNBT(rootTag);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public File getSaveDirectory() {
        File gameDir;
        try {
            gameDir = net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().toFile();
        } catch (Throwable t) {
            gameDir = new File("build/tmp");
        }
        File dir = new File(gameDir, "gtcalcboard");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static void setCustomSaveDirectoryProvider(Function<File, File> provider) {
        customSaveDirectoryProvider = provider;
    }

    public File getDefaultSaveFile() {
        if (customSaveDirectoryProvider != null) {
            try {
                File clientFile = customSaveDirectoryProvider.apply(getSaveDirectory());
                if (clientFile != null) return clientFile;
            } catch (Throwable ignored) {}
        }
        return new File(getSaveDirectory(), "calcboard_save.nbt");
    }

    /** Lets an optional part (AE2) keep its own data in the board save without the core knowing about it. */
    public interface Extension {
        void onReset();

        /** @return the data to save, or null for none */
        CompoundTag serialize();

        void deserialize(CompoundTag tag);
    }

    @FunctionalInterface
    public interface FolderListener {
        enum FolderAction { CREATED, RENAMED, MOVED, DELETED }

        /** CREATED has an empty oldPath, DELETED an empty newPath; MOVED gives the source and the target parent. */
        record FolderChangeEvent(FolderAction action, String oldPath, String newPath) {}

        void onFolderChanged(FolderChangeEvent event);
    }

    public interface PageListener {
        default void onPageAdded(CoreStoragePages.Page page, int index) {}

        /** previousPage is null when there was none. */
        default void onPageSwitched(CoreStoragePages.Page previousPage, CoreStoragePages.Page newPage, int newIndex) {}

        default void onPageRemoved(CoreStoragePages.Page removedPage, int oldIndex) {}

        default void onPageFolderChanged(CoreStoragePages.Page page, String oldFolderPath, String newFolderPath) {}

        default void onTabOpened(CoreStoragePages.Page page, String pageId) {}

        /** The tab was closed; the page itself still exists. */
        default void onTabClosed(CoreStoragePages.Page page, String pageId) {}
    }

    public enum PageType { STANDARD, MODULE }

    /** Looks up board pages and manages the subpages that hold module contents. */
    public static final class PageRegistry {
        private PageRegistry() {}

        /** @return the page with this ID, or null if there is none */
        public static CoreStoragePages.Page resolvePage(String pageId) {
            return CoreStorage.getInstance().pageManager.getPage(pageId).orElse(null);
        }

        /** @return the page that owns the graph, or the active page if none does */
        public static CoreStoragePages.Page findPageForGraph(CoreModelGraph graph) {
            if (graph == null) return null;
            CoreStorage bm = CoreStorage.getInstance();
            return bm.pageManager.getPages().stream().filter(p -> p.graph == graph).findFirst().orElse(bm.pageManager.getActivePage());
        }

        public static void addModuleSubPage(String subPageId, String title, CoreModelGraph subGraph, String parentPageId, String parentModuleNodeId) {
            CoreStoragePages.Page subPage = new CoreStoragePages.Page(subPageId, title, subGraph);
            subPage.setPageType(PageType.MODULE);
            subPage.setParentPageId(parentPageId);
            subPage.setParentModuleNodeId(parentModuleNodeId);
            CoreStorage.getInstance().pageManager.addPage(subPage);
        }

        public static void removeModuleSubPage(String subPageId) {
            CoreStorage.getInstance().pageManager.removePage(subPageId);
        }

        /** Puts a removed subpage back, for undo. */
        public static void restoreModuleSubPage(CoreStoragePages.Page page) {
            if (page != null && CoreStorage.getInstance().pageManager.getPage(page.id).isEmpty()) {
                CoreStorage.getInstance().pageManager.addPage(page);
            }
        }
    }
}
