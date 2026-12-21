package com.gregsheet.core
import com.gregsheet.GregsheetMod
import com.gregsheet.core.CoreModelNode.Anchoring
import com.gregsheet.core.CoreModelNode.Facing
import com.gregsheet.core.CoreModelNode.Naming
import java.io.*
import java.nio.file.*
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.reflect.*
import net.minecraft.nbt.*
/** The open board: its pages, settings, saving and loading. The board file is read the first time anything here is used. */
object CoreStorage {
    val settings = Settings()
    val pageManager = CoreStoragePages()
    val storageExtensions = ConcurrentHashMap<String, Extension>()
    val pendingExtensionTags = ConcurrentHashMap<String, CompoundTag>()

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

    fun resetToDefault() {
        pageManager.resetToDefault()
        settings.resetToDefault()
        Presets.clearAll()
        CoreTasks.tasks.clear()
        for (ext in storageExtensions.values) ext.onReset()
    }

    /** A board file that is there but has not been read through: never saved over, since the board in memory is not the one in it. */
    var unread: File? = null

    fun reloadForCurrentContext() {
        val file = defaultSaveFile
        unread = file.takeIf { it.exists() }
        resetToDefault()
        loadFromFile(file)
    }

    fun saveForCurrentContext() { saveToFile(defaultSaveFile) }
    // Settings
    fun hasSeenWelcomePrompt() = settings.hasSeenWelcomePrompt == Toggle.ON
    val isPauseGameInSingleplayer get() = settings.pauseGameInSingleplayer == Toggle.ON
    val isSummaryOverlayCollapsed get() = settings.summaryOverlayCollapsed == Toggle.ON

    val tierLabels get() = or(settings.tierLabels, TierDesign.WIKI)
    /** The settings of a game this was pushed into have none yet. */
    val typeface get() = or(settings.typeface, Typeface.CONSOLAS)
    val wireStyle get() = settings.wireStyle
    /** The GregTech material picked for fluid or item pipes, or "" for the weakest that fits. */
    fun getGtPipe(type: CoreModelRecipe.Stack.Type): String = if (type == CoreModelRecipe.Stack.Type.FLUID) settings.gtFluidPipe else settings.gtItemPipe

    fun setGtPipe(type: CoreModelRecipe.Stack.Type, material: String) {
        if (type == CoreModelRecipe.Stack.Type.FLUID) { settings.gtFluidPipe = material }
        else { settings.gtItemPipe = material }
    }
    val isGridSnapEnabled get() = settings.gridSnapEnabled == Toggle.ON
    val isShowDebugInfo get() = settings.showDebugInfo == Toggle.ON
    fun toggleDebugInfo() { settings.showDebugInfo = settings.showDebugInfo.other() }
    val isBalanceFractionalDefault get() = settings.balanceFractionalDefault == Toggle.ON
    val isPreserveFractionalAnchor get() = settings.preserveFractionalAnchor == Toggle.ON

    // Saving and loading
    fun saveToFile(file: File): Boolean {
        val active = pageManager.activePage
        return saveToFile(file, active.panX, active.panY, active.zoom)
    }

    fun saveToFile(file: File, panX: Double, panY: Double, zoom: Double): Boolean {
        if (file == unread) {
            GregsheetMod.LOGGER.warn("[Gregsheet] Not saved: {} could not be read, and saving would lose what is in it", file)
            return false
        }
        try {
            val parent = file.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val active = pageManager.activePage
            active.panX = panX
            active.panY = panY
            active.zoom = zoom
            val rootTag = CompoundTag()
            settings.serializeNBT(rootTag)
            pageManager.serializeNBT(rootTag)
            rootTag.put("categoryPresets", Presets.serializeNBT())
            rootTag.put("tasks", CoreTasks.save())
            for ((key, ext) in storageExtensions) { ext.serialize()?.let { rootTag.put(key, it) } }
            Backups.beforeSave(file, rootTag.getList("pages", Tag.TAG_COMPOUND.toInt()).size)
            // Write a temp file first, so a crash mid-save never leaves a broken board file.
            val tempFile = File(file.parentFile, file.name + ".tmp")
            NbtIo.writeCompressed(rootTag, tempFile)
            try {
                Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: AtomicMoveNotSupportedException) { Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING) }
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
    }

    fun loadFromFile(file: File): Boolean {
        try {
            if (!file.exists()) return false
            unread = file
            val rootTag = withNewId(NbtIo.readCompressed(file)) as CompoundTag
            Backups.pagesOnDisk[file] = rootTag.getList("pages", Tag.TAG_COMPOUND.toInt()).size
            settings.deserializeNBT(rootTag)
            if (rootTag.contains("categoryPresets", Tag.TAG_COMPOUND.toInt())) { Presets.deserializeNBT(rootTag.getCompound("categoryPresets")) }
            else { Presets.clearAll() }
            CoreTasks.load(rootTag.getList("tasks", Tag.TAG_COMPOUND.toInt()))
            for ((key, ext) in storageExtensions) {
                if (rootTag.contains(key, Tag.TAG_COMPOUND.toInt())) { ext.deserialize(rootTag.getCompound(key)) }
                else { ext.onReset() }
            }
            // The AE2 part registers later; hand it its data when it does.
            if (rootTag.contains("ae2Bindings", Tag.TAG_COMPOUND.toInt()) && !storageExtensions.containsKey("ae2Bindings")) {
                pendingExtensionTags["ae2Bindings"] = rootTag.getCompound("ae2Bindings")
            }
            pageManager.deserializeNBT(rootTag)
            unread = null
            return true
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        }
    }

    /** Boards and backups saved under an earlier mod id hold it in the text keys of their machine parts. */
    fun withNewId(tag: Tag): Tag = when (tag) {
        is StringTag -> StringTag.valueOf(tag.asString.replace(Regex("""^gui\.\w+\.addon\."""), "gui.gregsheet.addon."))
        is CompoundTag -> tag.also { it.allKeys.toList().forEach { key -> it.put(key, withNewId(it.get(key)!!)) } }
        is ListTag -> tag.also { it.replaceAll(::withNewId) }
        else -> tag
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

    val saveDirectory: File get() = File(try { net.minecraftforge.fml.loading.FMLPaths.GAMEDIR.get().toFile() } catch (t: Throwable) { File("build/tmp") },
        "gregsheet").also {
        if (!it.exists()) it.mkdirs()
    }

    /** The board file of the world being played, from joining to leaving it. After a crash the world is gone before the board is saved, too late to ask it. */
    var worldFile: File? = null

    val defaultSaveFile: File get() {
        worldFile?.let { return it }
        try { SaveFile.provider?.invoke(saveDirectory)?.let { return it } } catch (ignored: Throwable) {}
        return File(saveDirectory, "gregsheet_save.nbt")
    }

    /**
     * Copies of a board file in a "backups" folder beside it, named by time and page count: before the first save over it in a game session, before a save that
     * drops pages, and before a restore. Keeps the newest KEEP.
     */
    object Backups {
        const val KEEP = 20
        val NAME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS", Locale.ROOT)
        val backedUp = HashSet<File>()
        /** Page count of each board file as last read or written. */
        val pagesOnDisk = ConcurrentHashMap<File, Int>()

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
                Files.copy(board.toPath(), File(dir, LocalDateTime.now().format(NAME) + (if (pages == null) "" else "_${pages}p") + ".nbt").toPath(),
                    StandardCopyOption.REPLACE_EXISTING)
                list(board).drop(KEEP).forEach { it.delete() }
            } catch (e: Exception) { GregsheetMod.LOGGER.warn("[Gregsheet] Board backup failed: {}", e.toString()) }
        }

        /** The backups of a board file, newest first. */
        fun list(board: File): List<File> = File(board.parentFile, "backups").listFiles { _, name -> Regex("""\d{4}-\d\d-\d\d_\d\d-\d\d-\d\d-\d{3}(_\d+p)?\.nbt""").matches(name) }?.sortedByDescending { it.name } ?: listOf()
        /** "2026-12-20 14:03:05" from a backup's name. */
        fun `when`(backup: File) = backup.name.substring(0, 10) + " " + backup.name.substring(11, 19).replace('-', ':')
        /** The page count in a backup's name, or -1 when it was not known. */
        fun pages(backup: File) = if (backup.name.length > 27) backup.name.substring(24, backup.name.length - 5).toInt() else -1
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
        data class FolderChangeEvent(val action: FolderAction, val oldPath: String, val newPath: String)
        fun onFolderChanged(event: FolderChangeEvent)
    }

    interface PageListener {
        fun onPageAdded(page: CoreStoragePages.Page, index: Int) {}
        /** previousPage is null when there was none. */
        fun onPageSwitched(previousPage: CoreStoragePages.Page, newPage: CoreStoragePages.Page, newIndex: Int) {}
        fun onPageRemoved(removedPage: CoreStoragePages.Page, oldIndex: Int) {}
        fun onTabOpened(page: CoreStoragePages.Page, pageId: String) {}
        /** The tab was closed; the page itself still exists. */
        fun onTabClosed(page: CoreStoragePages.Page, pageId: String) {}
    }

    enum class PageType { STANDARD, MODULE }

    /** Looks up board pages and manages the subpages that hold module contents. */
    object PageRegistry {
        /** @return the page with this ID, or null if there is none */
        fun resolvePage(pageId: String?): CoreStoragePages.Page? = CoreStorage.pageManager.getPage(pageId).orElse(null)

        /** @return the page that owns the graph, or the active page if none does */
        fun findPageForGraph(graph: CoreModelGraph): CoreStoragePages.Page? {
            return CoreStorage.pageManager.pages.stream().filter { it.graph === graph }.findFirst().orElse(CoreStorage.pageManager.activePage)
        }

        fun addModuleSubPage(subPageId: String?, title: String?, subGraph: CoreModelGraph?, parentPageId: String?, parentModuleNodeId: String?) {
            val subPage = CoreStoragePages.Page(subPageId, title, subGraph)
            subPage.pageType = PageType.MODULE
            subPage.parentPageId = parentPageId ?: ""
            subPage.parentModuleNodeId = parentModuleNodeId ?: ""
            CoreStorage.pageManager.addPage(subPage)
        }

        fun removeModuleSubPage(subPageId: String?) { CoreStorage.pageManager.removePage(subPageId) }

        /** Puts a removed subpage back, for undo. */
        fun restoreModuleSubPage(page: CoreStoragePages.Page?) {
            if (page != null && CoreStorage.pageManager.getPage(page.id).isEmpty()) { CoreStorage.pageManager.addPage(page) }
        }
    }

    /** User preferences and display settings for the board. [CoreStorage] reads and writes the fields. */
    class Settings {
        var hasSeenWelcomePrompt = Toggle.OFF
        var powerDisplayMode = PowerDisplay.EUT
        var fluidUnitMode = FluidUnit.AUTO
        var timeUnit = RateUnit.PER_SECOND
        /** A rate below one per time unit shows as "1/15s" instead of "0.067/s". */
        var slowRatesAsTime = Toggle.ON
        var pauseGameInSingleplayer = Toggle.OFF
        var summaryOverlayCollapsed = Toggle.OFF
        /** The left dock's open tab (a ClientGuiDock.Tab name). Folded or not is summaryOverlayCollapsed. */
        var dockTab = "OVERVIEW"
        var boardGuiScale = GuiScale.AUTO
        var wireAnimationMode = WireAnimation.RATE_MODULATED

        var maxHarmonizeScale = 16
            set(value) { field = clamp(value, 1, 256) }

        var harmonizeSurplusTolerance = 0.02
            set(value) { field = clamp(value, 0.0, 0.5) }

        var gridSnapEnabled = Toggle.OFF
        var typeface = Typeface.CONSOLAS
        var tierLabels = TierDesign.WIKI
        var wireStyle = WireStyle.CURVED
        var pipeMod = PipeMod.OFF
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
        val saved get() = listOf<KMutableProperty0<*>>(::hasSeenWelcomePrompt, ::powerDisplayMode, ::fluidUnitMode, ::timeUnit, ::pauseGameInSingleplayer,
            ::summaryOverlayCollapsed, ::dockTab, ::boardGuiScale, ::wireAnimationMode, ::maxHarmonizeScale, ::harmonizeSurplusTolerance, ::gridSnapEnabled,
            ::typeface, ::tierLabels, ::wireStyle, ::pipeMod, ::gtFluidPipe, ::gtItemPipe, ::gridSnapSize, ::showDebugInfo, ::balanceFractionalDefault,
            ::preserveFractionalAnchor, ::slowRatesAsTime)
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

        /** Gives a setting that is still null its default: one that a push into the running game added to these older settings. */
        @Suppress("UNCHECKED_CAST")
        fun fillMissing() { for ((p, default) in saved zip Settings().saved) { if (p.get() == null) (p as KMutableProperty0<Any?>).set(default.get()) } }

        /** Missing keys and unknown enum names leave the current value. */
        @Suppress("UNCHECKED_CAST")
        fun deserializeNBT(t: CompoundTag) {
            fillMissing()
            for (p in saved) {
                val k = key(p)
                if (!t.contains(k)) continue
                (p as KMutableProperty0<Any>).set(when (val v = p.get()) {
                    is Toggle -> toggle(t.getBoolean(k))
                    is Enum<*> -> v.declaringJavaClass.enumConstants.firstOrNull { it.name == t.getString(k) } ?: v
                    is String -> t.getString(k)
                    is Int -> t.getInt(k)
                    else -> t.getDouble(k)
                })
            }
            if (!t.contains("wireAnimationMode") && t.contains("showWirePulseAnimation")) {
                wireAnimationMode = if (t.getBoolean("showWirePulseAnimation")) WireAnimation.RATE_MODULATED else WireAnimation.DISABLED
            }
            collapsedFolders.clear()
            val collapsedList = t.getList("collapsedFolders", Tag.TAG_STRING.toInt())
            for (i in collapsedList.indices) collapsedFolders.add(collapsedList.getString(i))
        }
    }

    /** Picks the board file for the open world. Its own object, since setting it must not load the board yet. */
    object SaveFile { @Volatile var provider: ((File) -> File?)? = null }

    // Last, so every field above is ready before the board is read.
    init { loadFromFile(defaultSaveFile) }
}

object CoreStorageNodes {
    fun serialize(node: CoreModelNode): CompoundTag = serialize(node, Collections.newSetFromMap(IdentityHashMap<CoreModelGraph, Boolean>()), 0)

    fun serialize(node: CoreModelNode, visitedGraphs: MutableSet<CoreModelGraph>, depth: Int): CompoundTag {
        val tag = CompoundTag()
        tag.putString("id", node.id)
        if (!blank(node.name)) tag.putString("name", node.name)
        if (node.naming == Naming.CUSTOM) tag.putBoolean("hasCustomName", true)
        tag.putDouble("posX", node.posX)
        tag.putDouble("posY", node.posY)
        if (node.cardWidth != CoreModelNode.DEFAULT_CARD_WIDTH) tag.putInt("cardWidth", node.cardWidth)
        if (node.cardHeight > 0) tag.putInt("cardHeight", node.cardHeight)
        if (node.facing == Facing.FLIPPED) tag.putBoolean("isFlipped", true)
        if (node.anchoring == Anchoring.ANCHOR) tag.putBoolean("isBaseNode", true)
        val propTag = node.properties.serializeNBT()
        if (!propTag.isEmpty()) tag.put("properties", propTag)
        if (!node.isJunction) tag.put("baseSpec", node.baseSpec.serializeNBT())
        if (!node.inputs.isEmpty()) tag.put("inputs", listTag(node.inputs) { it.serializeNBT() })
        if (!node.outputs.isEmpty()) tag.put("outputs", listTag(node.outputs) { it.serializeNBT() })
        if (node.voidedOutputs.isNotEmpty()) tag.putIntArray("voidedOutputs", node.voidedOutputs.toIntArray())
        val role = node.role
        tag.putString("roleType", role.roleType.name)
        // Written flat on the node tag. Older saves also have a "roleData" copy, still read on load.
        role.serializeRoleNBT(tag, visitedGraphs, depth)
        node.steamMode?.let { if (it != SteamMode.NONE) { tag.putString("steamMode", it.name) } }
        return tag
    }


    fun deserialize(tag: CompoundTag): CoreModelNode? {
        val baseDuration = tag.getDouble("baseDuration")
        val baseEUt = tag.getDouble("baseEUt")
        val recipeTier = (if (tag.contains("recipeTier")) readEnum(tag, "recipeTier", Voltage::class.java,
            null as Voltage?) else null) ?: Voltage.getTierForVoltage(baseEUt.toLong())
        val node = createNode(tag.getString("id"), tag.getString("name"), baseDuration, baseEUt, recipeTier, tag) ?: return null
        node.naming = if (tag.getBoolean("hasCustomName")) Naming.CUSTOM else Naming.AUTO
        if (tag.contains("properties", Tag.TAG_COMPOUND.toInt())) { node.properties.deserializeNBT(tag.getCompound("properties")) }
        else if (tag.contains("threadingJson")) {
            node.properties.deserializeNBT(CompoundTag().apply { putString("threadingJson", tag.getString("threadingJson")) })
        }
        // Old saves kept these machine settings as loose tags; properties saved since then win.
        val props = node.properties
        if (tag.contains("recipeTemperature") && !props.hasById("ebf_temperature")) node.recipeTemperature = tag.getInt("recipeTemperature")
        if (tag.contains("rpm") && !props.hasById("kinetic_rpm")) node.rpm = tag.getInt("rpm")
        if (tag.contains("rotorEfficiency") && !props.hasById("rotor_efficiency")) node.rotorEfficiency = tag.getInt("rotorEfficiency")
        if (tag.contains("rotorPower") && !props.hasById("rotor_power")) node.rotorPower = tag.getInt("rotorPower")
        if (tag.contains("rotorName") && !props.hasById("rotor_name")) node.rotorName = tag.getString("rotorName")
        if (!props.hasById("fusion_start_eu")) {
            if (tag.contains("fusionStartEU")) { node.euToStart = tag.getLong("fusionStartEU") }
            else if (tag.contains("euToStart")) { node.euToStart = tag.getLong("euToStart") }
        }
        node.anchoring = if (tag.getBoolean("isBaseNode")) Anchoring.ANCHOR else Anchoring.FREE
        if (tag.contains("cardWidth")) node.cardWidth = tag.getInt("cardWidth")
        if (tag.contains("cardHeight")) node.cardHeight = tag.getInt("cardHeight")
        node.facing = if (tag.getBoolean("isFlipped")) Facing.FLIPPED else Facing.NORMAL
        node.posX = tag.getDouble("posX")
        node.posY = tag.getDouble("posY")
        readStacks(tag, "inputs", node.inputs)
        readStacks(tag, "outputs", node.outputs)
        if (tag.contains("steamMode")) {
            try { node.steamMode = SteamMode.valueOf(tag.getString("steamMode")) } catch (ignored: Throwable) {}
        }
        if (node.isJunction) {
            val bound = node.asJunction()?.boundIngredient
            if (bound != null) { CoreModelNodeLogic.Junction.bindJunctionIngredient(node, bound) }
            else if (!node.inputs.isEmpty()) { node.bindJunctionIngredient(node.inputs[0]) }
            else if (!node.outputs.isEmpty()) { node.bindJunctionIngredient(node.outputs[0]) }
        } else {
            if (tag.contains("baseSpec", Tag.TAG_COMPOUND.toInt())) { node.setBaseSpecOnly(CoreModelRecipe.Spec.deserializeNBT(tag.getCompound("baseSpec"))) }
            else {
                val provider: CoreMods.PortProjection? = CoreMods.findExtension(node,
                    CoreMods.PortProjection::class.java).orElse(null) ?: CoreMods.getAdapterForNode(node)
                node.setBaseSpecOnly(CoreModelRecipe.Spec(node.id, node.recipeCategoryId, node.baseDurationTicks, node.baseEUt,
                    provider?.sanitizeLegacyCoreInputs(node, node.inputs) ?: ArrayList(node.inputs), node.outputs.map { it.copy() }))
            }
            node.syncProjectedPorts()
        }
        for (idx in tag.getIntArray("voidedOutputs")) node.setOutputPortVoided(idx, Toggle.ON)
        // Machine cards could be renamed once: they get their machine's name back.
        if (node.isMachine && node.naming == Naming.CUSTOM) {
            node.naming = Naming.AUTO
            node.name = node.machineDisplayName + (node.outputs.firstOrNull()?.let { " (" + it.displayName + ")" } ?: "")
        }
        return node
    }

    fun createNode(id: String, name: String, baseDuration: Double, baseEUt: Double, recipeTier: Voltage, tag: CompoundTag): CoreModelNode? {
        // Modules used to have pin cards on their page; their slots are worked out now, so old pins are dropped.
        if (tag.contains("pinType") || "BOUNDARY_PIN" == tag.getString("roleType")) return null
        var type = if (tag.contains("roleType")) readEnum(tag, "roleType", CoreModelRoles.Type::class.java, null as CoreModelRoles.Type?) else null
        val roleData = if (type != null && tag.contains("roleData", Tag.TAG_COMPOUND.toInt())) tag.getCompound("roleData") else null
        // Saves from before roles mark the node kind with flags.
        if (type == null && tag.getBoolean("isReroute")) { type = CoreModelRoles.Type.JUNCTION }
        else if (type == null && tag.getBoolean("isModule")) { type = CoreModelRoles.Type.MODULE }
        return when (type) {
            null -> CoreModelNode(id, name, baseDuration, baseEUt, recipeTier).also { if (it.isMachine) it.asMachine()?.deserializeRoleNBT(tag) }
            CoreModelRoles.Type.JUNCTION -> withRole(CoreModelNode(id, name, 0.0, 0.0, Voltage.ULV), CoreModelRoles.Junction(), tag, roleData).also {
                it.cardWidth = 32
                it.cardHeight = 32
            }
            CoreModelRoles.Type.MODULE -> withRole(CoreModelNode(id, name, baseDuration, baseEUt, recipeTier), CoreModelRoles.SubPage(), tag, roleData)
            CoreModelRoles.Type.MACHINE -> withRole(CoreModelNode(id, name, baseDuration, baseEUt, recipeTier),
                CoreModelRoles.Machine(baseDuration, baseEUt, recipeTier), tag, roleData)
        }
    }

    fun withRole(node: CoreModelNode, role: CoreModelRoles.Role, tag: CompoundTag, roleData: CompoundTag?): CoreModelNode {
        role.deserializeRoleNBT(tag)
        if (roleData != null) role.deserializeRoleNBT(roleData)
        node.setRole(role)
        return node
    }

    fun readStacks(tag: CompoundTag, key: String, into: MutableList<CoreModelRecipe.Stack>) {
        if (!tag.contains(key, Tag.TAG_LIST.toInt())) return
        into.clear()
        val list = tag.getList(key, Tag.TAG_COMPOUND.toInt())
        for (i in list.indices) into.add(CoreModelRecipe.Stack.deserializeNBT(list.getCompound(i)))
    }

    object Clipboard {
        class PasteResult(val nodes: List<CoreModelNode>, val edges: List<CoreModelGraph.ConnectionEdge>)
        var clipboardData: CompoundTag? = null

        /** Selecting one layer of a compound machine copies all its layers. */
        fun copy(graph: CoreModelGraph, selectedNodeIds: Set<String>) {
            val nodeIds = HashSet(selectedNodeIds)
            for (n in graph.nodes) {
                if (selectedNodeIds.contains(n.id) && n.isCompoundNode) graph.findCompoundSiblingNodes(n.compoundGroupId).mapTo(nodeIds) { it.id }
            }
            clipboardData = pack(graph, nodeIds)
        }

        fun pack(graph: CoreModelGraph, nodeIds: Set<String>): CompoundTag? {
            val nodes = graph.nodes.filter { nodeIds.contains(it.id) }
            if (nodes.isEmpty()) { return null }
            val tag = CompoundTag()
            tag.putDouble("centerX", nodes.sumOf { it.posX } / nodes.size)
            tag.putDouble("centerY", nodes.sumOf { it.posY } / nodes.size)
            tag.put("nodes", listTag(nodes) { it.serializeNBT() })
            tag.put("connections", listTag(graph.connections.filter { nodeIds.contains(it.fromNodeId) && nodeIds.contains(it.toNodeId) }) { it.serializeNBT() })
            return tag
        }

        /** Copies of every machine and wire of [from], with ids of their own, put into [into]: round x, y, or where they were. In the order of [from]'s nodes. */
        fun copyInto(from: CoreModelGraph, into: CoreModelGraph, x: Double? = null, y: Double? = null): PasteResult? {
            val data = pack(from, from.nodes.mapTo(HashSet()) { it.id }) ?: return null
            return paste(data, into, x ?: data.getDouble("centerX"), y ?: data.getDouble("centerY"))
        }

        fun paste(graph: CoreModelGraph, targetCanvasX: Double, targetCanvasY: Double) = clipboardData?.let { paste(it, graph, targetCanvasX, targetCanvasY) }

        fun paste(data: CompoundTag, graph: CoreModelGraph, targetCanvasX: Double, targetCanvasY: Double): PasteResult {
            val offsetX = targetCanvasX - data.getDouble("centerX")
            val offsetY = targetCanvasY - data.getDouble("centerY")
            val nodeList = data.getList("nodes", Tag.TAG_COMPOUND.toInt())
            val edgeList = data.getList("connections", Tag.TAG_COMPOUND.toInt())
            val idMap = HashMap<String, CoreModelNode>()
            val newNodes = ArrayList<CoreModelNode>()
            // Pasted compound machines get a new group, keeping their master layer.
            val compoundGroupRemap = HashMap<String, String>()
            val compoundMasterRemap = HashMap<String, String>()
            // Pasted shared machines share a new machine of their own.
            val sharedGroupRemap = HashMap<String, String>()
            for (i in nodeList.indices) {
                val origNode = CoreModelNode.deserializeNBT(nodeList.getCompound(i)) ?: continue
                val newId = UUID.randomUUID().toString()
                val newNode = origNode.copy(newId)
                newNode.setPos(origNode.posX + offsetX, origNode.posY + offsetY)
                if (origNode.isCompoundNode) {
                    val newGroupId = compoundGroupRemap.getOrPut(origNode.compoundGroupId) { UUID.randomUUID().toString() }
                    if (origNode.isCompoundMaster) compoundMasterRemap[newGroupId] = newId
                }
                val shared = origNode.properties.get(CoreModelProps.SHARED_GROUP)
                if (!shared.isEmpty()) {
                    newNode.properties.set(CoreModelProps.SHARED_GROUP, sharedGroupRemap.getOrPut(shared) { UUID.randomUUID().toString() })
                }
                idMap[origNode.id] = newNode
                newNodes.add(newNode)
            }
            for (newNode in newNodes) {
                if (newNode.isCompoundNode) {
                    val newGroupId = compoundGroupRemap[newNode.compoundGroupId]!!
                    newNode.setCompoundMetadata(newGroupId, newNode.compoundLayerIndex, newNode.compoundTotalLayers,
                        compoundMasterRemap[newGroupId] ?: newNode.id)
                }
                graph.addNode(newNode)
            }
            val newEdges = ArrayList<CoreModelGraph.ConnectionEdge>()
            for (i in edgeList.indices) {
                val orig = CoreModelGraph.ConnectionEdge.deserializeNBT(edgeList.getCompound(i))
                val newFrom = idMap[orig.fromNodeId]
                val newTo = idMap[orig.toNodeId]
                if (newFrom == null || newTo == null) continue
                val edge = CoreModelGraph.ConnectionEdge(newFrom.id, orig.outputIndex, newTo.id, orig.inputIndex, orig.fixedFlowLimit, orig.priority,
                    orig.weight)
                graph.addConnection(edge)
                newEdges.add(edge)
            }
            return PasteResult(newNodes, newEdges)
        }
    }
}
