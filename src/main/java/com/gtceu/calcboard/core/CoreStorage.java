package com.gtceu.calcboard.core;
import com.gtceu.calcboard.CalcBoardMod;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;
import net.minecraft.nbt.*;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.*;
/** Singleton Coordinator managing Board persistence, active session state, display settings, and pages. */
public class CoreStorage {
    private static final CoreStorage INSTANCE = new CoreStorage();
    private final CoreStorage.Settings settings = new CoreStorage.Settings();
    public final CoreStoragePages pageManager = new CoreStoragePages();
    private final Map<String, Extension> storageExtensions = new ConcurrentHashMap<>();
    private final Map<String, CompoundTag> pendingExtensionTags = new ConcurrentHashMap<>();
    private static volatile Function<File, File> customSaveDirectoryProvider = null;
    private Toggle autoLoaded = Toggle.OFF;

    private CoreStorage() {
        // Keep the collapsed-folder list in step when folders are renamed or deleted.
        pageManager.addFolderChangeListener(event -> {
            if (event.action() != FolderListener.FolderAction.RENAMED && event.action() != FolderListener.FolderAction.DELETED) return;
            String old = event.oldPath();
            if (blank(old)) return;
            Set<String> collapsed = settings.collapsedFolders;
            Set<String> hit = new HashSet<>();
            for (String f : collapsed) if (f.equals(old) || f.startsWith(old + "/")) hit.add(f);
            collapsed.removeAll(hit);
            String newPath = event.newPath();
            if (event.action() == FolderListener.FolderAction.RENAMED && !blank(newPath)) { for (String f : hit) collapsed.add(newPath + f.substring(old.length())); }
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
        if (autoLoaded == Toggle.ON) return;
        autoLoaded = Toggle.ON;
        File defaultFile = getDefaultSaveFile();
        if (defaultFile.exists()) loadFromFile(defaultFile);
    }

    public void resetToDefault() {
        pageManager.resetToDefault();
        settings.resetToDefault();
        CoreModelTypes.Presets.INSTANCE.clearAll();
        for (Extension ext : storageExtensions.values()) ext.onReset();
        autoLoaded = Toggle.ON;
    }

    public void reloadForCurrentContext() {
        resetToDefault();
        autoLoaded = Toggle.OFF;
        ensureLoaded();
    }

    public void saveForCurrentContext() { if (autoLoaded == Toggle.ON) saveToFile(getDefaultSaveFile()); }
    // Settings
    public CoreModelTypes.PowerDisplay getPowerDisplayMode() { return settings.powerDisplayMode; }
    public CoreModelTypes.PowerDisplay cyclePowerDisplayMode() { return settings.powerDisplayMode = settings.powerDisplayMode.next(); }
    public CoreModelTypes.FluidUnit getFluidUnitMode() { return settings.fluidUnitMode; }
    public void setFluidUnitMode(CoreModelTypes.FluidUnit mode) { settings.fluidUnitMode = or(mode, CoreModelTypes.FluidUnit.AUTO); }
    public CoreModelTypes.FluidUnit cycleFluidUnitMode() { return settings.fluidUnitMode = settings.fluidUnitMode.next(); }
    public CoreModelTypes.RateUnit getTimeUnit() { return settings.timeUnit; }
    public void setTimeUnit(CoreModelTypes.RateUnit unit) { settings.timeUnit = or(unit, CoreModelTypes.RateUnit.PER_SECOND); }
    public CoreModelTypes.RateUnit cycleTimeUnit() { return settings.timeUnit = settings.timeUnit.next(); }
    public boolean hasSeenWelcomePrompt() { return settings.hasSeenWelcomePrompt == Toggle.ON; }
    public void setHasSeenWelcomePrompt(Toggle seen) { settings.hasSeenWelcomePrompt = seen; }
    public boolean isPauseGameInSingleplayer() { return settings.pauseGameInSingleplayer == Toggle.ON; }
    public void setPauseGameInSingleplayer(Toggle pause) { settings.pauseGameInSingleplayer = pause; }
    public boolean isSummaryOverlayCollapsed() { return settings.summaryOverlayCollapsed == Toggle.ON; }
    public void setSummaryOverlayCollapsed(Toggle collapsed) { settings.summaryOverlayCollapsed = collapsed; }
    public Set<String> getCollapsedFolders() { return settings.collapsedFolders; }
    public String getDockTab() { return settings.dockTab; }
    public void setDockTab(String tab) { settings.dockTab = tab; }
    public CoreModelTypes.WireAnimation getWireAnimationMode() { return settings.wireAnimationMode; }
    public void cycleWireAnimationMode() { settings.wireAnimationMode = settings.wireAnimationMode.next(); }
    public boolean isShowWirePulseAnimation() { return settings.wireAnimationMode != CoreModelTypes.WireAnimation.DISABLED; }
    public int getMaxHarmonizeScale() { return settings.maxHarmonizeScale; }
    public void setMaxHarmonizeScale(int scale) { settings.maxHarmonizeScale = clamp(scale, 1, 256); }
    public double getHarmonizeSurplusTolerance() { return settings.harmonizeSurplusTolerance; }
    public void setHarmonizeSurplusTolerance(double tolerance) { settings.harmonizeSurplusTolerance = clamp(tolerance, 0.0, 0.5); }

    public double cycleHarmonizeSurplusTolerance() {
        double[] steps = {0.0, 0.01, 0.02, 0.05, 0.10, 0.20};
        double next = steps[0];
        for (int i = 0; i < steps.length; i++) {
            if (Math.abs(steps[i] - settings.harmonizeSurplusTolerance) < EPS) {
                next = steps[(i + 1) % steps.length];
                break;
            }
        }
        setHarmonizeSurplusTolerance(next);
        return next;
    }

    public CoreModelTypes.WireStyle getWireStyle() { return settings.wireStyle; }
    public void cycleWireStyle() { settings.wireStyle = settings.wireStyle.next(); }
    public CoreModelTypes.PipeMod getPipeMod() { return settings.pipeMod; }
    public void setPipeMod(CoreModelTypes.PipeMod mod) { settings.pipeMod = mod; }
    /** The GregTech material picked for fluid or item pipes, or "" for the weakest that fits. */
    public String getGtPipe(CoreModelRecipe.Stack.Type type) { return type == CoreModelRecipe.Stack.Type.FLUID ? settings.gtFluidPipe : settings.gtItemPipe; }

    public void setGtPipe(CoreModelRecipe.Stack.Type type, String material) {
        if (type == CoreModelRecipe.Stack.Type.FLUID) { settings.gtFluidPipe = material; }
        else { settings.gtItemPipe = material; }
    }

    public boolean isGridSnapEnabled() { return settings.gridSnapEnabled == Toggle.ON; }
    public void setGridSnapEnabled(Toggle enabled) { settings.gridSnapEnabled = enabled; }
    public int getGridSnapSize() { return settings.gridSnapSize; }
    public boolean isShowDebugInfo() { return settings.showDebugInfo == Toggle.ON; }
    public void setShowDebugInfo(Toggle show) { settings.showDebugInfo = show; }
    public void toggleDebugInfo() { settings.showDebugInfo = settings.showDebugInfo.other(); }
    public boolean isBalanceFractionalDefault() { return settings.balanceFractionalDefault == Toggle.ON; }
    public void setBalanceFractionalDefault(Toggle fractional) { settings.balanceFractionalDefault = fractional; }
    public boolean isPreserveFractionalAnchor() { return settings.preserveFractionalAnchor == Toggle.ON; }
    public void setPreserveFractionalAnchor(Toggle preserve) { settings.preserveFractionalAnchor = preserve; }
    public CoreModelTypes.GuiScale getBoardGuiScale() { return settings.boardGuiScale; }

    public CoreModelTypes.GuiScale cycleBoardGuiScale() {
        settings.boardGuiScale = settings.boardGuiScale.next();
        saveForCurrentContext();
        return settings.boardGuiScale;
    }

    public boolean isAddonCatalogListView() { return settings.addonCatalogListView == Toggle.ON; }
    public void setAddonCatalogListView(Toggle listView) { settings.addonCatalogListView = listView; }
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
            rootTag.put("categoryPresets", CoreModelTypes.Presets.INSTANCE.serializeNBT());
            for (var entry : storageExtensions.entrySet()) {
                CompoundTag extTag = entry.getValue().serialize();
                if (extTag != null) rootTag.put(entry.getKey(), extTag);
            }
            Backups.beforeSave(file, rootTag.getList("pages", Tag.TAG_COMPOUND).size());
            // Write a temp file first, so a crash mid-save never leaves a broken board file.
            File tempFile = new File(file.getParentFile(), file.getName() + ".tmp");
            NbtIo.writeCompressed(rootTag, tempFile);
            try { Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); } catch (AtomicMoveNotSupportedException e) { Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING); }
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
            Backups.pagesOnDisk.put(file, rootTag.getList("pages", Tag.TAG_COMPOUND).size());
            settings.deserializeNBT(rootTag);
            if (rootTag.contains("categoryPresets", Tag.TAG_COMPOUND)) { CoreModelTypes.Presets.INSTANCE.deserializeNBT(rootTag.getCompound("categoryPresets")); }
            else { CoreModelTypes.Presets.INSTANCE.clearAll(); }
            for (var entry : storageExtensions.entrySet()) {
                if (rootTag.contains(entry.getKey(), Tag.TAG_COMPOUND)) { entry.getValue().deserialize(rootTag.getCompound(entry.getKey())); }
                else { entry.getValue().onReset(); }
            }
            // The AE2 part registers later; hand it its data when it does.
            if (rootTag.contains("ae2Bindings", Tag.TAG_COMPOUND) && !storageExtensions.containsKey("ae2Bindings")) { pendingExtensionTags.put("ae2Bindings", rootTag.getCompound("ae2Bindings")); }
            pageManager.deserializeNBT(rootTag);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    /** Saves the board, backs it up, and loads the backup in its place. The backup is read first, since backing up may prune it. */
    public void restoreBackup(File backup) throws IOException {
        saveForCurrentContext();
        File board = getDefaultSaveFile();
        byte[] data = Files.readAllBytes(backup.toPath());
        Backups.copy(board, Backups.pagesOnDisk.remove(board));
        Files.write(board.toPath(), data);
        reloadForCurrentContext();
    }

    public File getSaveDirectory() {
        File gameDir;
        try { gameDir = net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().toFile(); } catch (Throwable t) { gameDir = new File("build/tmp"); }
        File dir = new File(gameDir, "gtcalcboard");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    public static void setCustomSaveDirectoryProvider(Function<File, File> provider) { customSaveDirectoryProvider = provider; }

    public File getDefaultSaveFile() {
        if (customSaveDirectoryProvider != null) {
            try {
                File clientFile = customSaveDirectoryProvider.apply(getSaveDirectory());
                if (clientFile != null) return clientFile;
            } catch (Throwable ignored) {}
        }
        return new File(getSaveDirectory(), "calcboard_save.nbt");
    }

    /** Copies of a board file in a "backups" folder beside it, named by time and page count: before the first save over it in a game session, before a save that drops pages, and before a restore. Keeps the newest KEEP. */
    public static final class Backups {
        public static final int KEEP = 20;
        private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS", Locale.ROOT);
        private static final Set<File> backedUp = new HashSet<>();
        /** Page count of each board file as last read or written. */
        static final Map<File, Integer> pagesOnDisk = new ConcurrentHashMap<>();

        static synchronized void beforeSave(File board, int pages) {
            Integer before = pagesOnDisk.put(board, pages);
            if (backedUp.add(board) || before != null && pages < before) copy(board, before);
        }

        /** Never throws: a failed backup must not stop a save. */
        static void copy(File board, Integer pages) {
            if (!board.exists()) return;
            try {
                File dir = new File(board.getParentFile(), "backups");
                dir.mkdirs();
                Files.copy(board.toPath(), new File(dir, LocalDateTime.now().format(NAME) + (pages == null ? "" : "_" + pages + "p") + ".nbt").toPath(), StandardCopyOption.REPLACE_EXISTING);
                List<File> all = list(board);
                for (File old : all.subList(Math.min(KEEP, all.size()), all.size())) old.delete();
            } catch (Exception e) { CalcBoardMod.LOGGER.warn("[GTCalcBoard] Board backup failed: {}", e.toString()); }
        }

        /** The backups of a board file, newest first. */
        public static List<File> list(File board) {
            File[] files = new File(board.getParentFile(), "backups").listFiles((dir, name) -> name.matches("\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d-\\d{3}(_\\d+p)?\\.nbt"));
            return files == null ? List.of() : Arrays.stream(files).sorted(Comparator.comparing(File::getName).reversed()).toList();
        }

        /** "2026-12-20 14:03:05" from a backup's name. */
        public static String when(File backup) { return backup.getName().substring(0, 10) + " " + backup.getName().substring(11, 19).replace('-', ':'); }
        /** The page count in a backup's name, or -1 when it was not known. */
        public static int pages(File backup) { return backup.getName().length() > 27 ? Integer.parseInt(backup.getName().substring(24, backup.getName().length() - 5)) : -1; }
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
        public static CoreStoragePages.Page resolvePage(String pageId) { return CoreStorage.getInstance().pageManager.getPage(pageId).orElse(null); }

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

        public static void removeModuleSubPage(String subPageId) { CoreStorage.getInstance().pageManager.removePage(subPageId); }

        /** Puts a removed subpage back, for undo. */
        public static void restoreModuleSubPage(CoreStoragePages.Page page) {
            if (page != null && CoreStorage.getInstance().pageManager.getPage(page.id).isEmpty()) { CoreStorage.getInstance().pageManager.addPage(page); }
        }
    }

    /** User preferences and display settings for the Calculator Board. {@link CoreStorage} reads and writes the fields. */
    public static class Settings {
        Toggle hasSeenWelcomePrompt = Toggle.OFF;
        CoreModelTypes.PowerDisplay powerDisplayMode = CoreModelTypes.PowerDisplay.EUT;
        CoreModelTypes.FluidUnit fluidUnitMode = CoreModelTypes.FluidUnit.AUTO;
        CoreModelTypes.RateUnit timeUnit = CoreModelTypes.RateUnit.PER_SECOND;
        Toggle pauseGameInSingleplayer = Toggle.OFF;
        Toggle summaryOverlayCollapsed = Toggle.OFF;
        /** The left dock's open tab (a ClientGuiDock.Tab name). Folded or not is summaryOverlayCollapsed. */
        String dockTab = "OVERVIEW";
        CoreModelTypes.GuiScale boardGuiScale = CoreModelTypes.GuiScale.AUTO;
        CoreModelTypes.ToolbarMode toolbarDisplayMode = CoreModelTypes.ToolbarMode.AUTO;
        Toggle addonCatalogListView = Toggle.OFF;
        Toggle showGuideButton = Toggle.ON;
        Toggle showTutorialButton = Toggle.ON;
        Toggle showTimeUnitButton = Toggle.ON;
        Toggle showFluidUnitButton = Toggle.ON;
        Toggle showMultiblockBomButton = Toggle.ON;
        CoreModelTypes.WireAnimation wireAnimationMode = CoreModelTypes.WireAnimation.RATE_MODULATED;
        int maxHarmonizeScale = 16;
        double harmonizeSurplusTolerance = 0.02;
        Toggle gridSnapEnabled = Toggle.OFF;
        CoreModelTypes.WireStyle wireStyle = CoreModelTypes.WireStyle.CURVED;
        CoreModelTypes.PipeMod pipeMod = CoreModelTypes.PipeMod.OFF;
        String gtFluidPipe = "", gtItemPipe = "";
        int gridSnapSize = 16;
        Toggle showDebugInfo = Toggle.OFF;
        Toggle balanceFractionalDefault = Toggle.OFF;
        Toggle preserveFractionalAnchor = Toggle.ON;
        /** Kept as one set for good: the page list screen holds on to it. */
        final Set<String> collapsedFolders = new LinkedHashSet<>();

        public void resetToDefault() {
            // A fresh instance writes every field (and no collapsed folders), so reading it back restores all defaults.
            CompoundTag defaults = new CompoundTag();
            new Settings().serializeNBT(defaults);
            deserializeNBT(defaults);
        }

        public void serializeNBT(CompoundTag tag) {
            tag.putBoolean("hasSeenWelcomePrompt", hasSeenWelcomePrompt == Toggle.ON);
            tag.putString("powerDisplayMode", powerDisplayMode.name());
            tag.putString("fluidUnitMode", fluidUnitMode.name());
            tag.putString("timeUnit", timeUnit.name());
            tag.putBoolean("pauseGameInSingleplayer", pauseGameInSingleplayer == Toggle.ON);
            tag.putBoolean("summaryOverlayCollapsed", summaryOverlayCollapsed == Toggle.ON);
            tag.putString("dockTab", dockTab);
            tag.putString("boardGuiScale", boardGuiScale.name());
            tag.putString("toolbarDisplayMode", toolbarDisplayMode.name());
            tag.putBoolean("addonCatalogListView", addonCatalogListView == Toggle.ON);
            tag.putBoolean("showGuideButton", showGuideButton == Toggle.ON);
            tag.putBoolean("showTutorialButton", showTutorialButton == Toggle.ON);
            tag.putBoolean("showTimeUnitButton", showTimeUnitButton == Toggle.ON);
            tag.putBoolean("showFluidUnitButton", showFluidUnitButton == Toggle.ON);
            tag.putBoolean("showMultiblockBomButton", showMultiblockBomButton == Toggle.ON);
            tag.putString("wireAnimationMode", wireAnimationMode.name());
            tag.putInt("maxHarmonizeScale", maxHarmonizeScale);
            tag.putDouble("harmonizeSurplusTolerance", harmonizeSurplusTolerance);
            tag.putBoolean("gridSnapEnabled", gridSnapEnabled == Toggle.ON);
            tag.putString("wireStyle", wireStyle.name());
            tag.putString("pipeMod", pipeMod.name());
            tag.putString("gtFluidPipe", gtFluidPipe);
            tag.putString("gtItemPipe", gtItemPipe);
            tag.putInt("gridSnapSize", gridSnapSize);
            tag.putBoolean("showDebugInfo", showDebugInfo == Toggle.ON);
            tag.putBoolean("autoRatioFractionalDefault", balanceFractionalDefault == Toggle.ON);
            tag.putBoolean("preserveFractionalAnchor", preserveFractionalAnchor == Toggle.ON);
            if (!collapsedFolders.isEmpty()) {
                tag.put("collapsedFolders", listTag(collapsedFolders, StringTag::valueOf));
            }
        }

        /** Missing keys and unknown enum names leave the current value. */
        public void deserializeNBT(CompoundTag t) {
            hasSeenWelcomePrompt = toggle(t, "hasSeenWelcomePrompt", hasSeenWelcomePrompt);
            powerDisplayMode = enumOf(t, "powerDisplayMode", powerDisplayMode);
            fluidUnitMode = enumOf(t, "fluidUnitMode", fluidUnitMode);
            timeUnit = enumOf(t, "timeUnit", timeUnit);
            pauseGameInSingleplayer = toggle(t, "pauseGameInSingleplayer", pauseGameInSingleplayer);
            summaryOverlayCollapsed = toggle(t, "summaryOverlayCollapsed", summaryOverlayCollapsed);
            if (t.contains("dockTab")) dockTab = t.getString("dockTab");
            boardGuiScale = enumOf(t, "boardGuiScale", boardGuiScale);
            toolbarDisplayMode = enumOf(t, "toolbarDisplayMode", toolbarDisplayMode);
            addonCatalogListView = toggle(t, "addonCatalogListView", addonCatalogListView);
            showGuideButton = toggle(t, "showGuideButton", showGuideButton);
            showTutorialButton = toggle(t, "showTutorialButton", showTutorialButton);
            showTimeUnitButton = toggle(t, "showTimeUnitButton", showTimeUnitButton);
            showFluidUnitButton = toggle(t, "showFluidUnitButton", showFluidUnitButton);
            showMultiblockBomButton = toggle(t, "showMultiblockBomButton", showMultiblockBomButton);
            if (t.contains("wireAnimationMode")) { wireAnimationMode = enumOf(t, "wireAnimationMode", wireAnimationMode); }
            else if (t.contains("showWirePulseAnimation")) { wireAnimationMode = t.getBoolean("showWirePulseAnimation") ? CoreModelTypes.WireAnimation.RATE_MODULATED : CoreModelTypes.WireAnimation.DISABLED; }
            if (t.contains("maxHarmonizeScale")) maxHarmonizeScale = t.getInt("maxHarmonizeScale");
            if (t.contains("harmonizeSurplusTolerance")) harmonizeSurplusTolerance = t.getDouble("harmonizeSurplusTolerance");
            gridSnapEnabled = toggle(t, "gridSnapEnabled", gridSnapEnabled);
            wireStyle = enumOf(t, "wireStyle", wireStyle);
            pipeMod = enumOf(t, "pipeMod", pipeMod);
            gtFluidPipe = t.getString("gtFluidPipe");
            gtItemPipe = t.getString("gtItemPipe");
            if (t.contains("gridSnapSize")) gridSnapSize = t.getInt("gridSnapSize");
            showDebugInfo = toggle(t, "showDebugInfo", showDebugInfo);
            balanceFractionalDefault = toggle(t, "autoRatioFractionalDefault", balanceFractionalDefault);
            preserveFractionalAnchor = toggle(t, "preserveFractionalAnchor", preserveFractionalAnchor);
            collapsedFolders.clear();
            ListTag collapsedList = t.getList("collapsedFolders", Tag.TAG_STRING);
            for (int i = 0; i < collapsedList.size(); i++) collapsedFolders.add(collapsedList.getString(i));
        }

        private static Toggle toggle(CompoundTag t, String key, Toggle current) { return !t.contains(key) ? current : t.getBoolean(key) ? Toggle.ON : Toggle.OFF; }

        private static <E extends Enum<E>> E enumOf(CompoundTag t, String key, E current) {
            if (!t.contains(key)) return current;
            try { return Enum.valueOf(current.getDeclaringClass(), t.getString(key)); } catch (Exception e) { return current; }
        }
    }
}
