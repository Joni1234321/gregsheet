package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import java.util.Optional
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Consumer
import net.minecraft.nbt.*
import net.minecraft.world.item.ItemStack
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.listTag
import com.gtceu.calcboard.core.CoreUtil.or
import com.gtceu.calcboard.core.CoreUtil.readEnum
/** Manages pages, open tabs, folders, and page lifecycle events for the Calculator Board. */
class CoreStoragePages {
    val pageList = ArrayList<Page>()
    var activeIndex = 0
    val openPageIds = ArrayList<String>()
    val folderChangeListeners = CopyOnWriteArrayList<CoreStorage.FolderListener>()
    val pageLifecycleListeners = CopyOnWriteArrayList<CoreStorage.PageListener>()
    @JvmField var pageRemovalListener: Consumer<Page>? = null
    init { resetToDefault() }

    fun resetToDefault() {
        pageList.clear()
        pageList.add(Page.createDefault("Page 1"))
        activeIndex = 0
        openPageIds.clear()
        openPageIds.add(pageList[0].id)
    }

    val pages: List<Page> get() {
        if (pageList.isEmpty()) pageList.add(Page.createDefault("Page 1"))
        if (pageList.any { it.isModuleSubPage }) cleanupOrphanSubpages()
        return pageList
    }

    val activePageIndex: Int get() {
        if (activeIndex < 0 || activeIndex >= pageList.size) activeIndex = 0
        return activeIndex
    }

    val activePage: Page get() {
        if (pageList.isEmpty()) pageList.add(Page.createDefault("Page 1"))
        return pageList[activePageIndex]
    }

    val activeGraph: CoreModelGraph get() = activePage.graph
    fun addPage(name: String?): Page = addPage(name, "")

    fun addPage(name: String?, folderPath: String?): Page {
        return Page.createDefault(name?.trim()?.ifEmpty { null } ?: "Page ${pageList.size + 1}").also {
            it.setFolderPath(folderPath)
            addPage(it)
        }
    }

    fun addPage(page: Page?) {
        if (page == null) return
        if (!page.isModuleSubPage && page.folderPath.isEmpty()) page.setFolderPath(UNSORTED)
        pageList.add(page)
        val idx = pageList.size - 1
        if (!page.isModuleSubPage) {
            activeIndex = idx
            openTab(page)
        }
        firePage { it.onPageAdded(page, idx) }
    }

    fun openTab(page: Page) {
        if (openPageIds.contains(page.id)) return
        openPageIds.add(page.id)
        firePage { it.onTabOpened(page, page.id) }
    }

    fun removePage(index: Int): Boolean {
        if (index < 0 || index >= pageList.size) return false
        if (pageList.size == 1) {
            if (pageList[0].isModuleSubPage) {
                cleanupOrphanSubpages()
                return true
            }
            pageList[0].graph.clear()
            return false
        }
        val removed = pageList.removeAt(index)
        openPageIds.remove(removed.id)
        if (activeIndex >= pageList.size) activeIndex = pageList.size - 1
        if (removed.isModuleSubPage) { getPage(removed.parentPageId).ifPresent { parent -> activeIndex = pageList.indexOf(parent) } }
        if (openPageIds.isEmpty()) openPageIds.add(rootOf(activePage).id)
        notifyRemoved(removed, index)
        cleanupOrphanSubpages()
        return true
    }

    fun notifyRemoved(removed: Page, index: Int) {
        pageRemovalListener?.accept(removed)
        firePage { it.onPageRemoved(removed, index) }
    }

    /** Drops module subpages whose parent chain no longer reaches a normal page, then repairs the active page and tabs. */
    fun cleanupOrphanSubpages() {
        val valid = HashSet<String>()
        for (p in pageList) { if (!p.isModuleSubPage) valid.add(p.id) }
        var grew: Boolean
        do {
            grew = false
            for (p in pageList) {
                val parentId = p.parentPageId
                if (p.isModuleSubPage && !parentId.isEmpty() && valid.contains(parentId)) grew = grew or valid.add(p.id)
            }
        } while (grew)
        for (orphan in ArrayList(pageList)) {
            if (valid.contains(orphan.id)) continue
            val idx = pageList.indexOf(orphan)
            pageList.removeAt(idx)
            openPageIds.remove(orphan.id)
            notifyRemoved(orphan, idx)
        }
        // Without a normal page every subpage is an orphan, so the list is empty here.
        if (pageList.isEmpty()) {
            resetToDefault()
            return
        }
        if (activeIndex < 0 || activeIndex >= pageList.size) activeIndex = 0
        // Module pages are never tabs; older saves could have them open as one.
        openPageIds.removeIf { id -> getPage(id).map { it.isModuleSubPage }.orElse(true) }
        if (openPageIds.isEmpty()) openPageIds.add(rootOf(activePage).id)
    }

    /** The normal page a module page sits in, through any modules in between; a normal page is its own. */
    fun rootOf(page: Page): Page {
        var p = page
        for (i in 0 until 16) {
            if (!p.isModuleSubPage) break
            p = getPage(p.parentPageId).orElse(null) ?: break
        }
        return p
    }

    fun removePage(pageId: String?): Boolean = getPage(pageId).map { removePage(pageList.indexOf(it)) }.orElse(false)
    fun removePage(page: Page?): Boolean = removePage(pageList.indexOf(page))

    fun switchPage(index: Int) {
        if (index < 0 || index >= pageList.size || index == activeIndex) return
        val prev = activePage
        activeIndex = index
        val cur = pageList[index]
        if (!cur.isModuleSubPage) openTab(cur)
        firePage { it.onPageSwitched(prev, cur, index) }
    }

    fun renamePage(index: Int, newName: String?) { if (index >= 0 && index < pageList.size) pageList[index].setName(newName) }
    fun setFolderPath(index: Int, folderPath: String?) { if (index >= 0 && index < pageList.size) pageList[index].setFolderPath(folderPath) }
    fun getPage(pageId: String?): Optional<Page> = if (blank(pageId)) Optional.empty() else Optional.ofNullable(pageList.firstOrNull { it.id == pageId })

    val openPages: List<Page> get() {
        val list = openPageIds.mapNotNullTo(ArrayList()) { getPage(it).orElse(null) }
        if (list.isEmpty()) {
            val active = rootOf(activePage)
            list.add(active)
            if (!openPageIds.contains(active.id)) openPageIds.add(active.id)
        }
        return list
    }

    fun openPage(pageId: String?): Boolean {
        val page = getPage(pageId).orElse(null) ?: return false
        if (!page.isModuleSubPage) openTab(page)
        switchPage(pageList.indexOf(page))
        return true
    }

    fun openPage(page: Page?): Boolean = page != null && openPage(page.id)

    fun closeTab(pageId: String) {
        val idx = openPageIds.indexOf(pageId)
        if (idx < 0) return
        openPageIds.removeAt(idx)
        getPage(pageId).ifPresent { p -> firePage { it.onTabClosed(p, pageId) } }
        if (openPageIds.isEmpty()) { if (!pageList.isEmpty()) openPage(pageList.firstOrNull { !it.isModuleSubPage && !isArchived(it) } ?: pageList[0]) }
        else if (activePage.id == pageId) { openPage(openPageIds[Math.min(idx, openPageIds.size - 1)]) }
    }

    val allFolders: List<String> get() = pageList.map { it.folderPath.trim() }.filter { !it.isEmpty() }.distinct().sorted().toCollection(ArrayList())

    fun renameFolder(oldFolderPath: String?, newFolderPath: String?) {
        if (oldFolderPath == null || oldFolderPath.trim().isEmpty()) return
        val oldP = oldFolderPath.trim()
        val newP = newFolderPath?.trim() ?: ""
        for (page in pageList) {
            val cur = page.folderPath.trim()
            if (cur == oldP || cur.startsWith("$oldP/")) page.setFolderPath(newP + cur.substring(oldP.length))
        }
        fireFolder(CoreStorage.FolderListener.FolderAction.RENAMED, oldP, newP)
    }

    fun moveFolder(sourceFolderPath: String?, targetParentFolderPath: String?): Boolean {
        if (sourceFolderPath == null || sourceFolderPath.trim().isEmpty()) return false
        val src = sourceFolderPath.trim()
        val tgt = targetParentFolderPath?.trim() ?: ""
        if (tgt == src || tgt.startsWith("$src/")) return false
        val simpleName = src.substring(src.lastIndexOf('/') + 1)
        val newFolderPath = if (tgt.isEmpty()) simpleName else "$tgt/$simpleName"
        if (newFolderPath == src) return true
        renameFolder(src, newFolderPath)
        fireFolder(CoreStorage.FolderListener.FolderAction.MOVED, src, tgt)
        return true
    }

    /** Moves pages into the Archive folder and closes their tabs. */
    fun archive(pageIds: Collection<String>) {
        for (id in pageIds.toList()) {
            getPage(id).filter { !it.isModuleSubPage }.ifPresent { p ->
                p.setFolderPath(ARCHIVE)
                closeTab(p.id)
            }
        }
    }

    fun addFolderChangeListener(listener: CoreStorage.FolderListener?) { if (listener != null) folderChangeListeners.add(listener) }
    fun addPageLifecycleListener(listener: CoreStorage.PageListener?) { if (listener != null) pageLifecycleListeners.add(listener) }

    fun notifyFolderCreated(folderPath: String?) {
        if (folderPath != null && !folderPath.trim().isEmpty()) { fireFolder(CoreStorage.FolderListener.FolderAction.CREATED, "", folderPath.trim()) }
    }

    fun fireFolder(action: CoreStorage.FolderListener.FolderAction, oldPath: String, newPath: String) {
        val event = CoreStorage.FolderListener.FolderChangeEvent(action, oldPath, newPath)
        for (listener in folderChangeListeners) { listener.onFolderChanged(event) }
    }

    fun firePage(call: (CoreStorage.PageListener) -> Unit) {
        for (listener in pageLifecycleListeners) {
            try { call(listener) } catch (t: Throwable) { t.printStackTrace() }
        }
    }

    fun serializeNBT(rootTag: CompoundTag) {
        rootTag.put("pages", listTag(pageList) { it.serializeNBT() })
        rootTag.putInt("activePageIndex", activePageIndex)
        if (openPageIds.isEmpty()) openPageIds.add(activePage.id)
        rootTag.put("openTabs", listTag(openPageIds) { id -> CompoundTag().apply { putString("id", id) } })
    }

    fun deserializeNBT(rootTag: CompoundTag) {
        if (rootTag.contains("pages", Tag.TAG_LIST.toInt())) {
            val saved = rootTag.getList("pages", Tag.TAG_COMPOUND.toInt())
            pageList.clear()
            for (i in saved.indices) pageList.add(Page.deserializeNBT(saved.getCompound(i)))
            if (pageList.isEmpty()) pageList.add(Page.createDefault("Page 1"))
            activeIndex = clamp(rootTag.getInt("activePageIndex"), 0, pageList.size - 1)
        } else {
            // Old single-board save: the graph sits in the root tag.
            val loaded = CoreModelGraph.deserializeNBT(rootTag)
            pageList.clear()
            val p = Page.createDefault("Page 1")
            p.graph.copyFrom(loaded)
            if (rootTag.contains("panX")) p.panX = rootTag.getDouble("panX")
            if (rootTag.contains("panY")) p.panY = rootTag.getDouble("panY")
            if (rootTag.contains("zoom")) p.setZoom(rootTag.getDouble("zoom"))
            pageList.add(p)
            activeIndex = 0
        }
        openPageIds.clear()
        val openTabsList = rootTag.getList("openTabs", Tag.TAG_COMPOUND.toInt())
        openTabsList.indices.map { openTabsList.getCompound(it).getString("id") }.filterTo(openPageIds) { getPage(it).isPresent }
        cleanupOrphanSubpages()
        upgradePinModules()
        for (sub in pageList) {
            if (!sub.isModuleSubPage) continue
            val module = getPage(sub.parentPageId).map { it.graph.findNodeById(sub.parentModuleNodeId) }.orElse(null) ?: continue
            // The card and its page share one graph, as when the module was made; the card's saved copy is dropped.
            module.subGraph = sub.graph
            CoreSolverModules.applyAutoName(module, sub)
        }
        // Pages no longer sit at the top level: the ones saved there go to the Archive.
        archive(pageList.filter { !it.isModuleSubPage && it.folderPath.isEmpty() }.map { it.id })
    }

    /** Modules saved with pin cards get their slots worked out again, innermost first. */
    fun upgradePinModules() {
        val byId = pageList.associateBy { it.id }
        val subPages = pageList.filter { it.isModuleSubPage }.sortedByDescending { p ->
            var depth = 0
            var q: Page? = p
            while (q != null && q.isModuleSubPage && depth < 16) {
                depth++
                q = byId[q.parentPageId]
            }
            depth
        }
        for (sub in subPages) {
            val parent = byId[sub.parentPageId] ?: continue
            val module = parent.graph.findNodeById(sub.parentModuleNodeId)
            if (module != null && CoreSolverModules.pointsAtMissingNodes(module, sub.graph)) { CoreSolverModules.syncModule(parent.graph, module, sub.graph) }
        }
    }

    /** One page on the board: its graph, name, folder, icon and its own view position. */
    class Page(id: String?, name: String?, graph: CoreModelGraph?) {
        @JvmField val id: String = id ?: UUID.randomUUID().toString()
        @JvmField var name: String = "Page"
        @JvmField var folderPath = ""
        @JvmField var representativeIcon: ItemStack = ItemStack.EMPTY
        var isFolderCollapsed = Toggle.OFF
        @JvmField var pageType = CoreStorage.PageType.STANDARD
        @JvmField var parentPageId = ""
        @JvmField var parentModuleNodeId = ""
        @JvmField var defaultVoltageTier: CoreModelTypes.Voltage? = null
        @JvmField var autoEquipEnergyHatches = Toggle.ON
        @JvmField val graph: CoreModelGraph = graph ?: CoreModelGraph()
        @JvmField var panX = 40.0
        @JvmField var panY = 40.0
        @JvmField var zoom = 1.0
        @JvmField val historyManager = CoreHistory()
        init { setName(name) }
        constructor(name: String?) : this(UUID.randomUUID().toString(), name, CoreModelGraph())
        fun setName(name: String?) { this.name = if (name.isNullOrEmpty()) "Page" else name }
        fun setFolderPath(folderPath: String?) { this.folderPath = folderPath?.trim() ?: "" }
        fun setRepresentativeIcon(icon: ItemStack?) { this.representativeIcon = or(icon, ItemStack.EMPTY) }
        fun setPageType(pageType: CoreStorage.PageType?) { this.pageType = or(pageType, CoreStorage.PageType.STANDARD) }
        val isModuleSubPage get() = pageType == CoreStorage.PageType.MODULE
        fun setParentPageId(parentPageId: String?) { this.parentPageId = or(parentPageId, "") }
        fun setParentModuleNodeId(id: String?) { this.parentModuleNodeId = or(id, "") }
        fun setZoom(zoom: Double) { this.zoom = clamp(zoom, 0.2, 3.0) }

        /** The chosen icon, else the first output of the base machine, else of the first machine. */
        val effectiveRepresentativeIcon: ItemStack get() {
            if (!representativeIcon.isEmpty()) return representativeIcon
            val base = firstOutputItem(graph.findBaseNode())
            if (!base.isEmpty() || graph.nodes.isEmpty()) return base
            return firstOutputItem(graph.nodes[0])
        }

        /** Steps through the tiers, with "none" (null) between the last and the first. */
        fun cycleVoltageTier(forward: Toggle) {
            val tiers = CoreModelTypes.Voltage.values()
            val next = (defaultVoltageTier?.ordinal ?: if (forward == Toggle.ON) -1 else tiers.size) + (if (forward == Toggle.ON) 1 else -1)
            defaultVoltageTier = if (next >= 0 && next < tiers.size) tiers[next] else null
        }

        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            tag.putString("id", id)
            tag.putString("name", name)
            tag.putString("folderPath", folderPath)
            tag.putBoolean("isFolderCollapsed", isFolderCollapsed == Toggle.ON)
            tag.putString("pageType", pageType.name)
            if (isModuleSubPage) {
                tag.putString("parentPageId", parentPageId)
                tag.putString("parentModuleNodeId", parentModuleNodeId)
            }
            if (!representativeIcon.isEmpty()) tag.put("icon", representativeIcon.save(CompoundTag()))
            defaultVoltageTier?.let { tag.putString("defaultVoltageTier", it.name) }
            tag.putBoolean("autoEquipEnergyHatches", autoEquipEnergyHatches == Toggle.ON)
            tag.putDouble("panX", panX)
            tag.putDouble("panY", panY)
            tag.putDouble("zoom", zoom)
            tag.put("graph", graph.serializeNBT(panX, panY, zoom))
            return tag
        }

        companion object {
            @JvmStatic fun createDefault(name: String?): Page = Page(name).also { it.folderPath = UNSORTED }

            fun firstOutputItem(node: CoreModelNode?): ItemStack {
                if (node == null || node.outputs.isEmpty()) return ItemStack.EMPTY
                val out = node.outputs[0]
                if (out == null || !out.isItem || out.id == null) return ItemStack.EMPTY
                val item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(out.id)
                return if (item == null || item === net.minecraft.world.item.Items.AIR) ItemStack.EMPTY else ItemStack(item)
            }

            @JvmStatic fun deserializeNBT(tag: CompoundTag): Page {
                val page = Page(tag.getString("id"), tag.getString("name"), if (tag.contains("graph")) CoreModelGraph.deserializeNBT(tag.getCompound("graph")) else CoreModelGraph())
                if (tag.contains("pageType")) { page.pageType = readEnum(tag, "pageType", CoreStorage.PageType::class.java, page.pageType) }
                page.parentPageId = tag.getString("parentPageId")
                page.parentModuleNodeId = tag.getString("parentModuleNodeId")
                page.folderPath = tag.getString("folderPath")
                page.isFolderCollapsed = if (tag.getBoolean("isFolderCollapsed")) Toggle.ON else Toggle.OFF
                if (tag.contains("icon", Tag.TAG_COMPOUND.toInt())) page.representativeIcon = ItemStack.of(tag.getCompound("icon"))
                if (tag.contains("defaultVoltageTier")) { page.defaultVoltageTier = readEnum(tag, "defaultVoltageTier", CoreModelTypes.Voltage::class.java, page.defaultVoltageTier) }
                if (tag.contains("autoEquipEnergyHatches")) page.autoEquipEnergyHatches = if (tag.getBoolean("autoEquipEnergyHatches")) Toggle.ON else Toggle.OFF
                if (tag.contains("panX")) page.panX = tag.getDouble("panX")
                if (tag.contains("panY")) page.panY = tag.getDouble("panY")
                if (tag.contains("zoom")) page.setZoom(tag.getDouble("zoom"))
                return page
            }
        }
    }

    companion object {
        /** Where deleted pages go. Deleting a page in here removes it for good. */
        const val ARCHIVE = "Archive"
        /** Where a page goes when nothing gives it a folder: no page sits at the top level. */
        const val UNSORTED = "Unsorted"
        @JvmStatic fun isArchived(page: Page) = page.folderPath == ARCHIVE || page.folderPath.startsWith("$ARCHIVE/")
    }
}
