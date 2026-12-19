package com.gtceu.calcboard;

import java.io.File;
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
public class ApiStorage {
    private static final ApiStorage INSTANCE = new ApiStorage();

    private final ApiStorageSettings settings = new ApiStorageSettings();
    private final ApiStoragePages pageManager = new ApiStoragePages();

    private final Map<String, Extension> storageExtensions = new ConcurrentHashMap<>();
    private final Map<String, CompoundTag> pendingExtensionTags = new ConcurrentHashMap<>();
    private static volatile Function<File, File> customSaveDirectoryProvider = null;

    private boolean autoLoaded = false;

    private ApiStorage() {
        this.pageManager.addFolderChangeListener(this::handleFolderLifecycleForCollapsedFolders);
    }

    private void handleFolderLifecycleForCollapsedFolders(FolderListener.FolderChangeEvent event) {
        if (event == null || event.action() == null) return;
        Set<String> collapsed = settings.getCollapsedFolders();
        if (collapsed.isEmpty()) return;

        if (event.action() == FolderListener.FolderAction.RENAMED) {
            handleFolderRenamed(collapsed, event.oldPath(), event.newPath());
        } else if (event.action() == FolderListener.FolderAction.DELETED) {
            handleFolderDeleted(collapsed, event.oldPath());
        }
    }

    private void handleFolderRenamed(Set<String> collapsed, String oldPath, String newPath) {
        if (oldPath == null || oldPath.isEmpty()) return;
        Set<String> toUpdate = new HashSet<>();
        for (String f : collapsed) {
            if (f.equals(oldPath) || f.startsWith(oldPath + "/")) {
                toUpdate.add(f);
            }
        }
        for (String f : toUpdate) {
            collapsed.remove(f);
            if (newPath != null && !newPath.isEmpty()) {
                String updated = f.equals(oldPath) ? newPath : (newPath + f.substring(oldPath.length()));
                collapsed.add(updated);
            }
        }
    }

    private void handleFolderDeleted(Set<String> collapsed, String target) {
        if (target == null || target.isEmpty()) return;
        collapsed.removeIf(f -> f.equals(target) || f.startsWith(target + "/"));
    }

    public static ApiStorage getInstance() {
        INSTANCE.ensureLoaded();
        return INSTANCE;
    }

    public ApiStoragePages getPageManager() {
        return pageManager;
    }

    public void registerStorageExtension(String key, Extension extension) {
        if (key == null || extension == null) return;
        this.storageExtensions.put(key, extension);
        CompoundTag pending = this.pendingExtensionTags.remove(key);
        if (pending != null) {
            extension.deserialize(pending);
        }
    }

    public void ensureLoaded() {
        if (!autoLoaded) {
            autoLoaded = true;
            try {
                File defaultFile = getDefaultSaveFile();
                if (defaultFile != null && defaultFile.exists()) {
                    loadFromFile(defaultFile);
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    public void resetToDefault() {
        this.pageManager.resetToDefault();
        this.settings.resetToDefault();
        com.gtceu.calcboard.ApiModelPresets.getInstance().clearAll();
        for (Extension ext : this.storageExtensions.values()) {
            ext.onReset();
        }
        this.autoLoaded = true;
    }

    public void reloadForCurrentContext() {
        resetToDefault();
        this.autoLoaded = false;
        ensureLoaded();
    }

    public void saveForCurrentContext() {
        if (!autoLoaded) return;
        try {
            File saveFile = getDefaultSaveFile();
            if (saveFile != null) {
                saveToFile(saveFile);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // Settings delegates
    public ApiModelTypes.PowerDisplay getPowerDisplayMode() { return settings.getPowerDisplayMode(); }
    public void setPowerDisplayMode(ApiModelTypes.PowerDisplay mode) { settings.setPowerDisplayMode(mode); }
    public ApiModelTypes.PowerDisplay cyclePowerDisplayMode() { return settings.cyclePowerDisplayMode(); }

    public ApiModelTypes.FluidUnit getFluidUnitMode() { return settings.getFluidUnitMode(); }
    public void setFluidUnitMode(ApiModelTypes.FluidUnit mode) { settings.setFluidUnitMode(mode); }
    public ApiModelTypes.FluidUnit cycleFluidUnitMode() { return settings.cycleFluidUnitMode(); }

    public ApiModelTypes.RateUnit getTimeUnit() { return settings.getTimeUnit(); }
    public void setTimeUnit(ApiModelTypes.RateUnit unit) { settings.setTimeUnit(unit); }
    public ApiModelTypes.RateUnit cycleTimeUnit() { return settings.cycleTimeUnit(); }

    public boolean hasSeenWelcomePrompt() { return settings.hasSeenWelcomePrompt(); }
    public void setHasSeenWelcomePrompt(boolean seen) { settings.setHasSeenWelcomePrompt(seen); }

    public boolean isPauseGameInSingleplayer() { return settings.isPauseGameInSingleplayer(); }
    public void setPauseGameInSingleplayer(boolean pause) { settings.setPauseGameInSingleplayer(pause); }

    public boolean isSummaryOverlayCollapsed() { return settings.isSummaryOverlayCollapsed(); }
    public void setSummaryOverlayCollapsed(boolean collapsed) { settings.setSummaryOverlayCollapsed(collapsed); }

    public Set<String> getCollapsedFolders() { return settings.getCollapsedFolders(); }
    public boolean isFolderCollapsed(String folderPath) { return settings.isFolderCollapsed(folderPath); }
    public void setFolderCollapsed(String folderPath, boolean collapsed) { settings.setFolderCollapsed(folderPath, collapsed); }

    public boolean isHotkeyHudExpanded() { return settings.isHotkeyHudExpanded(); }
    public void setHotkeyHudExpanded(boolean expanded) { settings.setHotkeyHudExpanded(expanded); }

    public boolean isFavoritesDockExpanded() { return settings.isFavoritesDockExpanded(); }
    public void setFavoritesDockExpanded(boolean expanded) { settings.setFavoritesDockExpanded(expanded); }

    public boolean isShowGuideButton() { return settings.isShowGuideButton(); }
    public void setShowGuideButton(boolean show) { settings.setShowGuideButton(show); }

    public boolean isShowTutorialButton() { return settings.isShowTutorialButton(); }
    public void setShowTutorialButton(boolean show) { settings.setShowTutorialButton(show); }

    public boolean isShowTimeUnitButton() { return settings.isShowTimeUnitButton(); }
    public void setShowTimeUnitButton(boolean show) { settings.setShowTimeUnitButton(show); }

    public boolean isShowFluidUnitButton() { return settings.isShowFluidUnitButton(); }
    public void setShowFluidUnitButton(boolean show) { settings.setShowFluidUnitButton(show); }

    public boolean isShowMultiblockBomButton() { return settings.isShowMultiblockBomButton(); }
    public void setShowMultiblockBomButton(boolean show) { settings.setShowMultiblockBomButton(show); }

    public boolean isShowHotkeyHud() { return settings.isShowHotkeyHud(); }
    public void setShowHotkeyHud(boolean show) { settings.setShowHotkeyHud(show); }

    public ApiModelTypes.WireAnimation getWireAnimationMode() { return settings.getWireAnimationMode(); }
    public void setWireAnimationMode(ApiModelTypes.WireAnimation mode) { settings.setWireAnimationMode(mode); }
    public void cycleWireAnimationMode() { settings.cycleWireAnimationMode(); }

    public boolean isShowWirePulseAnimation() { return settings.isShowWirePulseAnimation(); }
    public void setShowWirePulseAnimation(boolean show) { settings.setShowWirePulseAnimation(show); }

    public ApiModelTypes.WireColors getWireColorPreset() { return settings.getWireColorPreset(); }
    public void setWireColorPreset(ApiModelTypes.WireColors preset) { settings.setWireColorPreset(preset); }

    public ApiModelTypes.WireColors getMatchedWireColorPreset() { return settings.getMatchedWireColorPreset(); }
    public void setMatchedWireColorPreset(ApiModelTypes.WireColors preset) { settings.setMatchedWireColorPreset(preset); }

    public int getWireColor() { return getWireColorPreset().getArgb(); }
    public int getMatchedWireColor() { return getMatchedWireColorPreset().getArgb(); }

    public int getMaxHarmonizeScale() { return settings.getMaxHarmonizeScale(); }
    public void setMaxHarmonizeScale(int scale) { settings.setMaxHarmonizeScale(scale); }
    public int cycleMaxHarmonizeScale() { return settings.cycleMaxHarmonizeScale(); }

    public double getHarmonizeSurplusTolerance() { return settings.getHarmonizeSurplusTolerance(); }
    public void setHarmonizeSurplusTolerance(double tolerance) { settings.setHarmonizeSurplusTolerance(tolerance); }
    public double cycleHarmonizeSurplusTolerance() { return settings.cycleHarmonizeSurplusTolerance(); }

    public boolean isGridSnapEnabled() { return settings.isGridSnapEnabled(); }
    public void setGridSnapEnabled(boolean enabled) { settings.setGridSnapEnabled(enabled); }

    public int getGridSnapSize() { return settings.getGridSnapSize(); }
    public void setGridSnapSize(int size) { settings.setGridSnapSize(size); }

    public boolean isShowDebugInfo() { return settings.isShowDebugInfo(); }
    public void setShowDebugInfo(boolean show) { settings.setShowDebugInfo(show); }
    public void toggleDebugInfo() { setShowDebugInfo(!isShowDebugInfo()); }

    public boolean isAutoRatioFractionalDefault() { return settings.isAutoRatioFractionalDefault(); }
    public void setAutoRatioFractionalDefault(boolean fractional) { settings.setAutoRatioFractionalDefault(fractional); }

    public boolean isPreserveFractionalAnchor() { return settings.isPreserveFractionalAnchor(); }
    public void setPreserveFractionalAnchor(boolean preserve) { settings.setPreserveFractionalAnchor(preserve); }

    public boolean isSlimCardMode() { return settings.isSlimCardMode(); }
    public void setSlimCardMode(boolean slim) { settings.setSlimCardMode(slim); }

    public ApiModelTypes.GuiScale getBoardGuiScale() { return settings.getBoardGuiScale(); }
    public void setBoardGuiScale(ApiModelTypes.GuiScale scale) { settings.setBoardGuiScale(scale); }
    public ApiModelTypes.GuiScale cycleBoardGuiScale() {
        ApiModelTypes.GuiScale next = settings.cycleBoardGuiScale();
        saveForCurrentContext();
        return next;
    }

    public ApiModelTypes.ToolbarMode getToolbarDisplayMode() { return settings.getToolbarDisplayMode(); }
    public void setToolbarDisplayMode(ApiModelTypes.ToolbarMode mode) { settings.setToolbarDisplayMode(mode); }
    public ApiModelTypes.ToolbarMode cycleToolbarDisplayMode() {
        ApiModelTypes.ToolbarMode next = settings.cycleToolbarDisplayMode();
        saveForCurrentContext();
        return next;
    }

    public boolean isAddonCatalogListView() { return settings.isAddonCatalogListView(); }
    public void setAddonCatalogListView(boolean listView) { settings.setAddonCatalogListView(listView); }

    public CompoundTag serializePreferencesNBT() { return settings.serializePreferencesNBT(); }
    public void deserializePreferencesNBT(CompoundTag rootTag) { settings.deserializePreferencesNBT(rootTag); }

    // Page Manager delegates
    public List<ApiStoragePages.Page> getPages() { return pageManager.getPages(); }
    public int getActivePageIndex() { return pageManager.getActivePageIndex(); }
    public void setActivePageIndex(int index) { pageManager.setActivePageIndex(index); }
    public ApiStoragePages.Page getActivePage() { return pageManager.getActivePage(); }
    public ApiModelGraph getActiveGraph() { return pageManager.getActiveGraph(); }

    public ApiStoragePages.Page addPage(String name) { return pageManager.addPage(name); }
    public ApiStoragePages.Page addPage(String name, String folderPath) { return pageManager.addPage(name, folderPath); }
    public void addPage(ApiStoragePages.Page page) { pageManager.addPage(page); }
    public boolean removePage(int index) { return pageManager.removePage(index); }
    public boolean removePage(ApiStoragePages.Page page) { return pageManager.removePage(page); }
    public boolean removePage(String pageId) { return pageManager.removePage(pageId); }
    public void switchPage(int index) { pageManager.switchPage(index); }
    public void renamePage(int index, String newName) { pageManager.renamePage(index, newName); }
    public void setFolderPath(int index, String folderPath) { pageManager.setFolderPath(index, folderPath); }
    public Optional<ApiStoragePages.Page> getPage(String pageId) { return pageManager.getPage(pageId); }

    public List<ApiStoragePages.Page> getOpenPages() { return pageManager.getOpenPages(); }
    public List<String> getOpenPageIds() { return pageManager.getOpenPageIds(); }
    public boolean openPage(String pageId) { return pageManager.openPage(pageId); }
    public boolean openPage(ApiStoragePages.Page page) { return pageManager.openPage(page); }
    public void closeTab(String pageId) { pageManager.closeTab(pageId); }
    public void closeOtherTabs(String keepPageId) { pageManager.closeOtherTabs(keepPageId); }
    public void closeAllTabs() { pageManager.closeAllTabs(); }
    public boolean isTabOpen(String pageId) { return pageManager.isTabOpen(pageId); }

    public List<String> getAllFolders() { return pageManager.getAllFolders(); }
    public List<ApiStoragePages.Page> getPagesInFolder(String folderPath) { return pageManager.getPagesInFolder(folderPath); }
    public void movePageToFolder(int pageIndex, String newFolderPath) { pageManager.movePageToFolder(pageIndex, newFolderPath); }
    public void renameFolder(String oldPath, String newPath) { pageManager.renameFolder(oldPath, newPath); }
    public boolean moveFolder(String srcPath, String destPath) { return pageManager.moveFolder(srcPath, destPath); }
    public void deleteFolder(String folderPath) { pageManager.deleteFolder(folderPath); }

    public void addFolderChangeListener(FolderListener listener) { pageManager.addFolderChangeListener(listener); }
    public void removeFolderChangeListener(FolderListener listener) { pageManager.removeFolderChangeListener(listener); }
    public void addPageLifecycleListener(PageListener listener) { pageManager.addPageLifecycleListener(listener); }
    public void removePageLifecycleListener(PageListener listener) { pageManager.removePageLifecycleListener(listener); }
    public void setPageRemovalListener(Consumer<ApiStoragePages.Page> listener) { pageManager.setPageRemovalListener(listener); }
    public void notifyFolderCreated(String folderPath) { pageManager.notifyFolderCreated(folderPath); }
    public void cleanupOrphanSubpages() { pageManager.cleanupOrphanSubpages(); }

    // Persistence & File I/O
    public boolean saveToFile(File file) {
        ApiStoragePages.Page active = getActivePage();
        double px = active != null ? active.getPanX() : 40.0;
        double py = active != null ? active.getPanY() : 40.0;
        double zm = active != null ? active.getZoom() : 1.0;
        return saveToFile(file, px, py, zm);
    }

    public boolean saveToFile(File file, double panX, double panY, double zoom) {
        try {
            if (file == null) return false;
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }

            ApiStoragePages.Page active = getActivePage();
            if (active != null) {
                active.setPanX(panX);
                active.setPanY(panY);
                active.setZoom(zoom);
            }

            CompoundTag rootTag = new CompoundTag();
            settings.serializeNBT(rootTag);
            pageManager.serializeNBT(rootTag);

            rootTag.put("categoryPresets", com.gtceu.calcboard.ApiModelPresets.getInstance().serializeNBT());
            for (Map.Entry<String, Extension> entry : this.storageExtensions.entrySet()) {
                CompoundTag extTag = entry.getValue().serialize();
                if (extTag != null) {
                    rootTag.put(entry.getKey(), extTag);
                }
            }

            File tempFile = new File(file.getParentFile(), file.getName() + ".tmp");
            NbtIo.writeCompressed(rootTag, tempFile);
            try {
                java.nio.file.Files.move(tempFile.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                java.nio.file.Files.move(tempFile.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public boolean loadFromFile(File file) {
        try {
            if (file != null && file.exists()) {
                CompoundTag rootTag = NbtIo.readCompressed(file);
                settings.deserializeNBT(rootTag);

                if (rootTag.contains("categoryPresets", Tag.TAG_COMPOUND)) {
                    com.gtceu.calcboard.ApiModelPresets.getInstance().deserializeNBT(rootTag.getCompound("categoryPresets"));
                } else {
                    com.gtceu.calcboard.ApiModelPresets.getInstance().clearAll();
                }

                for (Map.Entry<String, Extension> entry : this.storageExtensions.entrySet()) {
                    if (rootTag.contains(entry.getKey(), Tag.TAG_COMPOUND)) {
                        entry.getValue().deserialize(rootTag.getCompound(entry.getKey()));
                    } else {
                        entry.getValue().onReset();
                    }
                }
                if (rootTag.contains("ae2Bindings", Tag.TAG_COMPOUND) && !this.storageExtensions.containsKey("ae2Bindings")) {
                    this.pendingExtensionTags.put("ae2Bindings", rootTag.getCompound("ae2Bindings"));
                }

                pageManager.deserializeNBT(rootTag);
                return true;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return false;
    }

    public File getSaveDirectory() {
        File gameDir;
        try {
            gameDir = net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().toFile();
        } catch (Throwable t) {
            gameDir = new File("build/tmp");
        }
        File dir = new File(gameDir, "gtcalcboard");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public File getBlueprintsDirectory() {
        return ApiStorageBlueprints.Disk.getBlueprintsDirectory();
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

    /**
     * Storage extension SPI interface allowing external integration modules (e.g. AE2)
     * to hook into ApiStorage lifecycle and NBT persistence without introducing compile-time
     * or runtime hard couplings into the core layer.
     */
    public interface Extension {

        /**
         * Invoked when ApiStorage resets workspace data to its default state.
         */
        void onReset();

        /**
         * Serializes extension-specific data into a CompoundTag.
         *
         * @return serializable CompoundTag containing extension data, or null if empty
         */
        CompoundTag serialize();

        /**
         * Deserializes extension-specific data from the persisted CompoundTag.
         *
         * @param tag the persisted CompoundTag
         */
        void deserialize(CompoundTag tag);
    }

    /**
     * Public API lifecycle listener interface for monitoring folder modifications, movements, and deletions.
     * Third-party addons and external mods can register listeners via {@link ApiStorage#addFolderChangeListener(FolderListener)}.
     */
    @FunctionalInterface
    public interface FolderListener {

        enum FolderAction {
            CREATED,
            RENAMED,
            MOVED,
            DELETED
        }

        record FolderChangeEvent(
                FolderAction action,
                String oldPath,
                String newPath
        ) {
            public static FolderChangeEvent created(String folderPath) {
                return new FolderChangeEvent(FolderAction.CREATED, "", folderPath);
            }

            public static FolderChangeEvent renamed(String oldPath, String newPath) {
                return new FolderChangeEvent(FolderAction.RENAMED, oldPath, newPath);
            }

            public static FolderChangeEvent moved(String sourcePath, String targetParentPath) {
                return new FolderChangeEvent(FolderAction.MOVED, sourcePath, targetParentPath);
            }

            public static FolderChangeEvent deleted(String folderPath) {
                return new FolderChangeEvent(FolderAction.DELETED, folderPath, "");
            }
        }

        /**
         * Invoked immediately when a folder is created, renamed, moved, or deleted in ApiStorage.
         *
         * @param event the event payload containing action type, old path, and new path
         */
        void onFolderChanged(FolderChangeEvent event);
    }

    /**
     * Public API lifecycle listener interface for monitoring page creation, deletion, switching, and folder relocation.
     * Third-party addons and extensions can register listeners via {@link ApiStorage#addPageLifecycleListener(PageListener)}.
     */
    public interface PageListener {

        /**
         * Invoked when a new page is added to the board.
         *
         * @param page  the newly created page
         * @param index the index in the page list
         */
        default void onPageAdded(ApiStoragePages.Page page, int index) {}

        /**
         * Invoked when the user switches to a different active page.
         *
         * @param previousPage the previously active page, or null if none
         * @param newPage      the newly selected active page
         * @param newIndex     the index of the newly active page
         */
        default void onPageSwitched(ApiStoragePages.Page previousPage, ApiStoragePages.Page newPage, int newIndex) {}

        /**
         * Invoked when a page is removed from the board.
         *
         * @param removedPage the page that was removed
         * @param oldIndex    the index the page previously occupied
         */
        default void onPageRemoved(ApiStoragePages.Page removedPage, int oldIndex) {}

        /**
         * Invoked when a page is relocated to a different folder.
         *
         * @param page          the target page
         * @param oldFolderPath the previous folder path
         * @param newFolderPath the new folder path
         */
        default void onPageFolderChanged(ApiStoragePages.Page page, String oldFolderPath, String newFolderPath) {}

        /**
         * Invoked when a page is docked into the active open tabs bar.
         *
         * @param page   the opened page
         * @param pageId the page ID
         */
        default void onTabOpened(ApiStoragePages.Page page, String pageId) {}

        /**
         * Invoked when a page tab is undocked/closed from the top bar (not deleted).
         *
         * @param page   the closed page
         * @param pageId the page ID
         */
        default void onTabClosed(ApiStoragePages.Page page, String pageId) {}
    }

    /**
     * Represents the functional type and structural isolation mode of a board page.
     */
    public enum PageType {
        STANDARD,
        MODULE;
    }

    /**
     * Looks up board pages and manages the subpages that hold module contents.
     */
    public static final class PageRegistry {

        private PageRegistry() {}

        /**
         * @return the page with this ID, or null if there is none
         */
        public static ApiStoragePages.Page resolvePage(String pageId) {
            if (pageId == null || pageId.isEmpty()) return null;
            return ApiStorage.getInstance().getPage(pageId).orElse(null);
        }

        /**
         * @return the page that owns the graph, or the active page if none does
         */
        public static ApiStoragePages.Page findPageForGraph(ApiModelGraph graph) {
            if (graph == null) return null;
            ApiStorage bm = ApiStorage.getInstance();
            for (ApiStoragePages.Page page : bm.getPages()) {
                if (page.getGraph() == graph) {
                    return page;
                }
            }
            return bm.getActivePage();
        }

        public static void addModuleSubPage(String subPageId, String title, ApiModelGraph subGraph, String parentPageId, String parentModuleNodeId) {
            ApiStoragePages.Page subPage = new ApiStoragePages.Page(subPageId, title, subGraph);
            subPage.setPageType(PageType.MODULE);
            subPage.setParentPageId(parentPageId);
            subPage.setParentModuleNodeId(parentModuleNodeId);
            ApiStorage.getInstance().getPageManager().addPage(subPage);
        }

        public static void removeModuleSubPage(String subPageId) {
            if (subPageId != null && !subPageId.isEmpty()) {
                ApiStorage.getInstance().removePage(subPageId);
            }
        }

        /**
         * Puts a removed subpage back, for undo.
         */
        public static void restoreModuleSubPage(ApiStoragePages.Page page) {
            if (page == null) return;
            if (ApiStorage.getInstance().getPage(page.getId()).isEmpty()) {
                ApiStorage.getInstance().getPageManager().addPage(page);
            }
        }
    }
}
