package com.gtceu.calcboard.core
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.nio.file.*
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer
import java.util.function.Function
import kotlin.reflect.KMutableProperty0
import kotlin.reflect.KProperty
import net.minecraft.nbt.*
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.listTag
import com.gtceu.calcboard.core.CoreUtil.or
/** Singleton Coordinator managing Board persistence, active session state, display settings, and pages. */
class CoreStorage {
    val settings = Settings()
    @JvmField val pageManager = CoreStoragePages()
    val storageExtensions = ConcurrentHashMap<String, Extension>()
    val pendingExtensionTags = ConcurrentHashMap<String, CompoundTag>()
    var autoLoaded = Toggle.OFF

    init {
        // Keep the collapsed-folder list in step when folders are renamed or deleted.
        pageManager.addFolderChangeListener(FolderListener { event ->
            if (event.action != FolderListener.FolderAction.RENAMED && event.action != FolderListener.FolderAction.DELETED) return@FolderListener
            val old = event.oldPath
            if (blank(old)) return@FolderListener
            val collapsed = settings.collapsedFolders
            val hit = collapsed.filterTo(HashSet()) { it == old || it.startsWith("$old/") }
            collapsed.removeAll(hit)
            val newPath = event.newPath
            if (event.action == FolderListener.FolderAction.RENAMED && !blank(newPath)) { for (f in hit) collapsed.add(newPath + f.substring(old.length)) }
        })
    }

    fun registerStorageExtension(key: String?, extension: Extension?) {
        if (key == null || extension == null) return
        storageExtensions[key] = extension
        pendingExtensionTags.remove(key)?.let { extension.deserialize(it) }
    }

    fun ensureLoaded() {
        if (autoLoaded == Toggle.ON) return
        autoLoaded = Toggle.ON
        defaultSaveFile.let { if (it.exists()) loadFromFile(it) }
    }

    fun resetToDefault() {
        pageManager.resetToDefault()
        settings.resetToDefault()
        CoreModelTypes.Presets.INSTANCE.clearAll()
        CoreTasks.tasks.clear()
        for (ext in storageExtensions.values) ext.onReset()
        autoLoaded = Toggle.ON
    }

    fun reloadForCurrentContext() {
        resetToDefault()
        autoLoaded = Toggle.OFF
        ensureLoaded()
    }

    fun saveForCurrentContext() { if (autoLoaded == Toggle.ON) saveToFile(defaultSaveFile) }
    // Settings
    val powerDisplayMode get() = settings.powerDisplayMode
    fun cyclePowerDisplayMode() = settings.powerDisplayMode.next().also { settings.powerDisplayMode = it }
    var fluidUnitMode: CoreModelTypes.FluidUnit
        get() = settings.fluidUnitMode
        set(mode) { settings.fluidUnitMode = or(mode, CoreModelTypes.FluidUnit.AUTO) }
    fun cycleFluidUnitMode() = settings.fluidUnitMode.next().also { settings.fluidUnitMode = it }
    var timeUnit: CoreModelTypes.RateUnit
        get() = settings.timeUnit
        set(unit) { settings.timeUnit = or(unit, CoreModelTypes.RateUnit.PER_SECOND) }
    fun cycleTimeUnit() = settings.timeUnit.next().also { settings.timeUnit = it }
    fun hasSeenWelcomePrompt() = settings.hasSeenWelcomePrompt == Toggle.ON
    fun setHasSeenWelcomePrompt(seen: Toggle) { settings.hasSeenWelcomePrompt = seen }
    val isPauseGameInSingleplayer get() = settings.pauseGameInSingleplayer == Toggle.ON
    fun setPauseGameInSingleplayer(pause: Toggle) { settings.pauseGameInSingleplayer = pause }
    val isSummaryOverlayCollapsed get() = settings.summaryOverlayCollapsed == Toggle.ON
    fun setSummaryOverlayCollapsed(collapsed: Toggle) { settings.summaryOverlayCollapsed = collapsed }
    val collapsedFolders: MutableSet<String> get() = settings.collapsedFolders
    var dockTab: String
        get() = settings.dockTab
        set(tab) { settings.dockTab = tab }
    val wireAnimationMode get() = settings.wireAnimationMode
    fun cycleWireAnimationMode() { settings.wireAnimationMode = settings.wireAnimationMode.next() }
    val isShowWirePulseAnimation get() = settings.wireAnimationMode != CoreModelTypes.WireAnimation.DISABLED
    var maxHarmonizeScale: Int
        get() = settings.maxHarmonizeScale
        set(scale) { settings.maxHarmonizeScale = clamp(scale, 1, 256) }
    var harmonizeSurplusTolerance: Double
        get() = settings.harmonizeSurplusTolerance
        set(tolerance) { settings.harmonizeSurplusTolerance = clamp(tolerance, 0.0, 0.5) }

    fun cycleHarmonizeSurplusTolerance(): Double {
        val steps = doubleArrayOf(0.0, 0.01, 0.02, 0.05, 0.10, 0.20)
        val i = steps.indexOfFirst { Math.abs(it - settings.harmonizeSurplusTolerance) < EPS }
        return (if (i < 0) steps[0] else steps[(i + 1) % steps.size]).also { harmonizeSurplusTolerance = it }
    }

    val wireStyle get() = settings.wireStyle
    fun cycleWireStyle() { settings.wireStyle = settings.wireStyle.next() }
    var pipeMod: CoreModelTypes.PipeMod
        get() = settings.pipeMod
        set(mod) { settings.pipeMod = mod }
    /** The GregTech material picked for fluid or item pipes, or "" for the weakest that fits. */
    fun getGtPipe(type: CoreModelRecipe.Stack.Type): String = if (type == CoreModelRecipe.Stack.Type.FLUID) settings.gtFluidPipe else settings.gtItemPipe

    fun setGtPipe(type: CoreModelRecipe.Stack.Type, material: String) {
        if (type == CoreModelRecipe.Stack.Type.FLUID) { settings.gtFluidPipe = material }
        else { settings.gtItemPipe = material }
    }
    val isGridSnapEnabled get() = settings.gridSnapEnabled == Toggle.ON
    fun setGridSnapEnabled(enabled: Toggle) { settings.gridSnapEnabled = enabled }
    val gridSnapSize get() = settings.gridSnapSize
    val isShowDebugInfo get() = settings.showDebugInfo == Toggle.ON
    fun setShowDebugInfo(show: Toggle) { settings.showDebugInfo = show }
    fun toggleDebugInfo() { settings.showDebugInfo = settings.showDebugInfo.other() }
    val isBalanceFractionalDefault get() = settings.balanceFractionalDefault == Toggle.ON
    fun setBalanceFractionalDefault(fractional: Toggle) { settings.balanceFractionalDefault = fractional }
    val isPreserveFractionalAnchor get() = settings.preserveFractionalAnchor == Toggle.ON
    fun setPreserveFractionalAnchor(preserve: Toggle) { settings.preserveFractionalAnchor = preserve }
    val boardGuiScale get() = settings.boardGuiScale

    fun cycleBoardGuiScale(): CoreModelTypes.GuiScale {
        settings.boardGuiScale = settings.boardGuiScale.next()
        saveForCurrentContext()
        return settings.boardGuiScale
    }

    val isAddonCatalogListView get() = settings.addonCatalogListView == Toggle.ON
    fun setAddonCatalogListView(listView: Toggle) { settings.addonCatalogListView = listView }
    fun setPageRemovalListener(listener: Consumer<CoreStoragePages.Page>?) { pageManager.pageRemovalListener = listener }

    // Saving and loading
    fun saveToFile(file: File?): Boolean {
        val active = pageManager.activePage
        return saveToFile(file, active.panX, active.panY, active.zoom)
    }

    fun saveToFile(file: File?, panX: Double, panY: Double, zoom: Double): Boolean {
        try {
            if (file == null) return false
            val parent = file.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val active = pageManager.activePage
            active.panX = panX
            active.panY = panY
            active.setZoom(zoom)
            val rootTag = CompoundTag()
            settings.serializeNBT(rootTag)
            pageManager.serializeNBT(rootTag)
            rootTag.put("categoryPresets", CoreModelTypes.Presets.INSTANCE.serializeNBT())
            rootTag.put("tasks", CoreTasks.save())
            for ((key, ext) in storageExtensions) { ext.serialize()?.let { rootTag.put(key, it) } }
            Backups.beforeSave(file, rootTag.getList("pages", Tag.TAG_COMPOUND.toInt()).size)
            // Write a temp file first, so a crash mid-save never leaves a broken board file.
            val tempFile = File(file.parentFile, file.name + ".tmp")
            NbtIo.writeCompressed(rootTag, tempFile)
            try { Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) } catch (e: AtomicMoveNotSupportedException) { Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING) }
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
    }

    fun loadFromFile(file: File?): Boolean {
        try {
            if (file == null || !file.exists()) return false
            val rootTag = NbtIo.readCompressed(file)
            Backups.pagesOnDisk[file] = rootTag.getList("pages", Tag.TAG_COMPOUND.toInt()).size
            settings.deserializeNBT(rootTag)
            if (rootTag.contains("categoryPresets", Tag.TAG_COMPOUND.toInt())) { CoreModelTypes.Presets.INSTANCE.deserializeNBT(rootTag.getCompound("categoryPresets")) }
            else { CoreModelTypes.Presets.INSTANCE.clearAll() }
            CoreTasks.load(rootTag.getList("tasks", Tag.TAG_COMPOUND.toInt()))
            for ((key, ext) in storageExtensions) {
                if (rootTag.contains(key, Tag.TAG_COMPOUND.toInt())) { ext.deserialize(rootTag.getCompound(key)) }
                else { ext.onReset() }
            }
            // The AE2 part registers later; hand it its data when it does.
            if (rootTag.contains("ae2Bindings", Tag.TAG_COMPOUND.toInt()) && !storageExtensions.containsKey("ae2Bindings")) { pendingExtensionTags["ae2Bindings"] = rootTag.getCompound("ae2Bindings") }
            pageManager.deserializeNBT(rootTag)
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
    }

    /** Saves the board, backs it up, and loads the backup in its place. The backup is read first, since backing up may prune it. */
    @Throws(IOException::class)
    fun restoreBackup(backup: File) {
        saveForCurrentContext()
        val board = defaultSaveFile
        val data = Files.readAllBytes(backup.toPath())
        Backups.copy(board, Backups.pagesOnDisk.remove(board))
        Files.write(board.toPath(), data)
        reloadForCurrentContext()
    }

    val saveDirectory: File get() = File(try { net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().toFile() } catch (t: Throwable) { File("build/tmp") }, "gtcalcboard").also { if (!it.exists()) it.mkdirs() }

    val defaultSaveFile: File get() {
        try { customSaveDirectoryProvider?.apply(saveDirectory)?.let { return it } } catch (ignored: Throwable) {}
        return File(saveDirectory, "calcboard_save.nbt")
    }

    /** Copies of a board file in a "backups" folder beside it, named by time and page count: before the first save over it in a game session, before a save that drops pages, and before a restore. Keeps the newest KEEP. */
    object Backups {
        const val KEEP = 20
        val NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS", Locale.ROOT)
        val backedUp = HashSet<File>()
        /** Page count of each board file as last read or written. */
        @JvmField val pagesOnDisk = ConcurrentHashMap<File, Int>()

        @Synchronized fun beforeSave(board: File, pages: Int) {
            val before = pagesOnDisk.put(board, pages)
            if (backedUp.add(board) || before != null && pages < before) { copy(board, before) }
        }

        /** Never throws: a failed backup must not stop a save. */
        fun copy(board: File, pages: Int?) {
            if (!board.exists()) return
            try {
                val dir = File(board.parentFile, "backups")
                dir.mkdirs()
                Files.copy(board.toPath(), File(dir, LocalDateTime.now().format(NAME) + (if (pages == null) "" else "_${pages}p") + ".nbt").toPath(), StandardCopyOption.REPLACE_EXISTING)
                list(board).drop(KEEP).forEach { it.delete() }
            } catch (e: Exception) { CalcBoardMod.LOGGER.warn("[GTCalcBoard] Board backup failed: {}", e.toString()) }
        }

        /** The backups of a board file, newest first. */
        @JvmStatic fun list(board: File): List<File> = File(board.parentFile, "backups").listFiles { _, name -> Regex("""\d{4}-\d\d-\d\d_\d\d-\d\d-\d\d-\d{3}(_\d+p)?\.nbt""").matches(name) }?.sortedByDescending { it.name } ?: listOf()
        /** "2026-12-20 14:03:05" from a backup's name. */
        @JvmStatic fun `when`(backup: File) = backup.name.substring(0, 10) + " " + backup.name.substring(11, 19).replace('-', ':')
        /** The page count in a backup's name, or -1 when it was not known. */
        @JvmStatic fun pages(backup: File) = if (backup.name.length > 27) backup.name.substring(24, backup.name.length - 5).toInt() else -1
    }

    /** Lets an optional part (AE2) keep its own data in the board save without the core knowing about it. */
    interface Extension {
        fun onReset()
        /** @return the data to save, or null for none */
        fun serialize(): CompoundTag?
        fun deserialize(tag: CompoundTag)
    }

    fun interface FolderListener {
        enum class FolderAction { CREATED, RENAMED, MOVED, DELETED }
        /** CREATED has an empty oldPath, DELETED an empty newPath; MOVED gives the source and the target parent. */
        @JvmRecord data class FolderChangeEvent(val action: FolderAction, val oldPath: String, val newPath: String)
        fun onFolderChanged(event: FolderChangeEvent)
    }

    interface PageListener {
        fun onPageAdded(page: CoreStoragePages.Page, index: Int) {}
        /** previousPage is null when there was none. */
        fun onPageSwitched(previousPage: CoreStoragePages.Page?, newPage: CoreStoragePages.Page, newIndex: Int) {}
        fun onPageRemoved(removedPage: CoreStoragePages.Page, oldIndex: Int) {}
        fun onPageFolderChanged(page: CoreStoragePages.Page, oldFolderPath: String?, newFolderPath: String?) {}
        fun onTabOpened(page: CoreStoragePages.Page, pageId: String) {}
        /** The tab was closed; the page itself still exists. */
        fun onTabClosed(page: CoreStoragePages.Page, pageId: String) {}
    }

    enum class PageType { STANDARD, MODULE }

    /** Looks up board pages and manages the subpages that hold module contents. */
    object PageRegistry {
        /** @return the page with this ID, or null if there is none */
        @JvmStatic fun resolvePage(pageId: String?): CoreStoragePages.Page? = CoreStorage.getInstance().pageManager.getPage(pageId).orElse(null)

        /** @return the page that owns the graph, or the active page if none does */
        @JvmStatic fun findPageForGraph(graph: CoreModelGraph?): CoreStoragePages.Page? {
            if (graph == null) return null
            val bm = CoreStorage.getInstance()
            return bm.pageManager.pages.stream().filter { it.graph === graph }.findFirst().orElse(bm.pageManager.activePage)
        }

        @JvmStatic fun addModuleSubPage(subPageId: String?, title: String?, subGraph: CoreModelGraph?, parentPageId: String?, parentModuleNodeId: String?) {
            val subPage = CoreStoragePages.Page(subPageId, title, subGraph)
            subPage.setPageType(PageType.MODULE)
            subPage.setParentPageId(parentPageId)
            subPage.setParentModuleNodeId(parentModuleNodeId)
            CoreStorage.getInstance().pageManager.addPage(subPage)
        }

        @JvmStatic fun removeModuleSubPage(subPageId: String?) { CoreStorage.getInstance().pageManager.removePage(subPageId) }

        /** Puts a removed subpage back, for undo. */
        @JvmStatic fun restoreModuleSubPage(page: CoreStoragePages.Page?) {
            if (page != null && CoreStorage.getInstance().pageManager.getPage(page.id).isEmpty()) { CoreStorage.getInstance().pageManager.addPage(page) }
        }
    }

    /** User preferences and display settings for the Calculator Board. [CoreStorage] reads and writes the fields. */
    class Settings {
        var hasSeenWelcomePrompt = Toggle.OFF
        var powerDisplayMode = CoreModelTypes.PowerDisplay.EUT
        var fluidUnitMode = CoreModelTypes.FluidUnit.AUTO
        var timeUnit = CoreModelTypes.RateUnit.PER_SECOND
        var pauseGameInSingleplayer = Toggle.OFF
        var summaryOverlayCollapsed = Toggle.OFF
        /** The left dock's open tab (a ClientGuiDock.Tab name). Folded or not is summaryOverlayCollapsed. */
        var dockTab = "OVERVIEW"
        var boardGuiScale = CoreModelTypes.GuiScale.AUTO
        var toolbarDisplayMode = CoreModelTypes.ToolbarMode.AUTO
        var addonCatalogListView = Toggle.OFF
        var showGuideButton = Toggle.ON
        var showTutorialButton = Toggle.ON
        var showTimeUnitButton = Toggle.ON
        var showFluidUnitButton = Toggle.ON
        var showMultiblockBomButton = Toggle.ON
        var wireAnimationMode = CoreModelTypes.WireAnimation.RATE_MODULATED
        var maxHarmonizeScale = 16
        var harmonizeSurplusTolerance = 0.02
        var gridSnapEnabled = Toggle.OFF
        var wireStyle = CoreModelTypes.WireStyle.CURVED
        var pipeMod = CoreModelTypes.PipeMod.OFF
        var gtFluidPipe = ""
        var gtItemPipe = ""
        var gridSnapSize = 16
        var showDebugInfo = Toggle.OFF
        var balanceFractionalDefault = Toggle.OFF
        var preserveFractionalAnchor = Toggle.ON
        /** Kept as one set for good: the page list screen holds on to it. */
        val collapsedFolders = LinkedHashSet<String>()

        fun resetToDefault() {
            // A fresh instance writes every field (and no collapsed folders), so reading it back restores all defaults.
            deserializeNBT(CompoundTag().also { Settings().serializeNBT(it) })
        }

        /** Every saved setting, in save order, each under its own name. */
        val saved get() = listOf<KMutableProperty0<*>>(::hasSeenWelcomePrompt, ::powerDisplayMode, ::fluidUnitMode, ::timeUnit, ::pauseGameInSingleplayer, ::summaryOverlayCollapsed, ::dockTab, ::boardGuiScale, ::toolbarDisplayMode, ::addonCatalogListView, ::showGuideButton, ::showTutorialButton, ::showTimeUnitButton, ::showFluidUnitButton, ::showMultiblockBomButton, ::wireAnimationMode, ::maxHarmonizeScale, ::harmonizeSurplusTolerance, ::gridSnapEnabled, ::wireStyle, ::pipeMod, ::gtFluidPipe, ::gtItemPipe, ::gridSnapSize, ::showDebugInfo, ::balanceFractionalDefault, ::preserveFractionalAnchor)
        /** Balance was called AutoRatio when its key was named. */
        fun key(p: KProperty<*>) = if (p.name == "balanceFractionalDefault") "autoRatioFractionalDefault" else p.name

        fun serializeNBT(tag: CompoundTag) {
            for (p in saved) {
                when (val v = p.get()) {
                    is Toggle -> tag.putBoolean(key(p), v == Toggle.ON)
                    is Enum<*> -> tag.putString(key(p), v.name)
                    is String -> tag.putString(key(p), v)
                    is Int -> tag.putInt(key(p), v)
                    is Double -> tag.putDouble(key(p), v)
                }
            }
            if (!collapsedFolders.isEmpty()) { tag.put("collapsedFolders", listTag(collapsedFolders) { StringTag.valueOf(it) }) }
        }

        /** Missing keys and unknown enum names leave the current value. */
        @Suppress("UNCHECKED_CAST")
        fun deserializeNBT(t: CompoundTag) {
            for (p in saved) {
                val k = key(p)
                if (!t.contains(k)) continue
                (p as KMutableProperty0<Any>).set(when (val v = p.get()) {
                    is Toggle -> if (t.getBoolean(k)) Toggle.ON else Toggle.OFF
                    is Enum<*> -> v.declaringJavaClass.enumConstants.firstOrNull { it.name == t.getString(k) } ?: v
                    is String -> t.getString(k)
                    is Int -> t.getInt(k)
                    else -> t.getDouble(k)
                })
            }
            if (!t.contains("wireAnimationMode") && t.contains("showWirePulseAnimation")) { wireAnimationMode = if (t.getBoolean("showWirePulseAnimation")) CoreModelTypes.WireAnimation.RATE_MODULATED else CoreModelTypes.WireAnimation.DISABLED }
            collapsedFolders.clear()
            val collapsedList = t.getList("collapsedFolders", Tag.TAG_STRING.toInt())
            for (i in collapsedList.indices) collapsedFolders.add(collapsedList.getString(i))
        }
    }

    companion object {
        val INSTANCE = CoreStorage()
        @JvmField @Volatile var customSaveDirectoryProvider: Function<File, File>? = null

        @JvmStatic fun getInstance(): CoreStorage {
            INSTANCE.ensureLoaded()
            return INSTANCE
        }

        @JvmStatic fun setCustomSaveDirectoryProvider(provider: Function<File, File>?) { customSaveDirectoryProvider = provider }
    }
}
