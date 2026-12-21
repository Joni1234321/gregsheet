package com.gregsheet.core
import java.util.Optional
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Consumer
import net.minecraft.nbt.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
/** Manages pages, open tabs, folders, and page lifecycle events for the board. */
class CoreStoragePages {
    val pageList = ArrayList<Page>()
    var activeIndex = 0
    val openPageIds = ArrayList<String>()
    val folderChangeListeners = CopyOnWriteArrayList<CoreStorage.FolderListener>()
    val pageLifecycleListeners = CopyOnWriteArrayList<CoreStorage.PageListener>()
    var pageRemovalListener: Consumer<Page>? = null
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
            it.folderPath = folderPath ?: ""
            addPage(it)
        }
    }

    fun addPage(page: Page) {
        if (!page.isModuleSubPage && page.folderPath.isEmpty()) page.folderPath = UNSORTED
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
        val active = activePage
        val removed = pageList.removeAt(index)
        val tab = openPageIds.indexOf(removed.id)
        openPageIds.remove(removed.id)
        // The open page stays open; when it was the one removed, the page after it in the tabs is next.
        activeIndex = pageList.indexOf(if (active !== removed) active else tabAfter(removed, tab))
        if (openPageIds.isEmpty()) openPageIds.add(activePage.id)
        notifyRemoved(removed, index)
        cleanupOrphanSubpages()
        return true
    }

    fun notifyRemoved(removed: Page, index: Int) {
        pageRemovalListener?.accept(removed)
        firePage { it.onPageRemoved(removed, index) }
    }

    /** Repairs the active page and tabs. Module pages stay until they are deleted in the Modules tab, whether a card uses them or not. */
    fun cleanupOrphanSubpages() {
        if (pageList.none { !it.isModuleSubPage }) pageList.add(Page.createDefault("Page 1").also { it.folderPath = UNSORTED })
        if (activeIndex < 0 || activeIndex >= pageList.size) activeIndex = 0
        openPageIds.removeIf { !getPage(it).isPresent }
        if (openPageIds.isEmpty()) openPageIds.add(activePage.id)
    }

    /** What to show once a page's tab, the [tab]-th, is gone: for a module the page it was opened from while that is open, else the tab now in its place. */
    fun tabAfter(gone: Page, tab: Int): Page =
        getPage(gone.parentPageId.takeIf { it in openPageIds } ?: openPageIds.getOrNull(clamp(tab, 0, openPageIds.size - 1)))
            .orElse(null) ?: pageList.firstOrNull { !it.isModuleSubPage && !isArchived(it) } ?: pageList[0]

    /** The normal page a module page was opened from, through any modules in between (else the first normal page); a normal page is its own. */
    fun rootOf(page: Page): Page {
        var p = page
        for (i in 0 until 16) {
            if (!p.isModuleSubPage) break
            p = getPage(p.parentPageId).orElse(null) ?: break
        }
        return if (p.isModuleSubPage) pageList.firstOrNull { !it.isModuleSubPage && !isArchived(it) } ?: pageList.firstOrNull { !it.isModuleSubPage } ?: p else p
    }

    fun removePage(pageId: String?): Boolean = getPage(pageId).map { removePage(pageList.indexOf(it)) }.orElse(false)
    fun removePage(page: Page): Boolean = removePage(pageList.indexOf(page))

    fun switchPage(index: Int) {
        if (index < 0 || index >= pageList.size || index == activeIndex) return
        val prev = activePage
        activeIndex = index
        val cur = pageList[index]
        openTab(cur)
        firePage { it.onPageSwitched(prev, cur, index) }
    }

    fun getPage(pageId: String?): Optional<Page> = if (blank(pageId)) Optional.empty() else Optional.ofNullable(pageList.firstOrNull { it.id == pageId })

    val openPages: List<Page> get() {
        val list = openPageIds.mapNotNullTo(ArrayList()) { getPage(it).orElse(null) }
        if (list.isEmpty()) {
            list.add(activePage)
            openPageIds.add(activePage.id)
        }
        return list
    }

    fun openPage(pageId: String?): Boolean {
        val page = getPage(pageId).orElse(null) ?: return false
        openTab(page)
        switchPage(pageList.indexOf(page))
        return true
    }

    fun openPage(page: Page): Boolean = openPage(page.id)

    fun closeTab(pageId: String) {
        val idx = openPageIds.indexOf(pageId)
        if (idx < 0) return
        openPageIds.removeAt(idx)
        getPage(pageId).ifPresent { p -> firePage { it.onTabClosed(p, pageId) } }
        if (openPageIds.isEmpty() || activePage.id == pageId) { openPage(tabAfter(getPage(pageId).orElse(activePage), idx)) }
    }

    val allFolders: List<String> get() = pageList.map { it.folderPath.trim() }.filter { !it.isEmpty() }.distinct().sorted().toCollection(ArrayList())

    fun renameFolder(oldFolderPath: String?, newFolderPath: String?) {
        if (oldFolderPath == null || oldFolderPath.trim().isEmpty()) return
        val oldP = oldFolderPath.trim()
        val newP = newFolderPath?.trim() ?: ""
        for (page in pageList) {
            val cur = page.folderPath.trim()
            if (cur == oldP || cur.startsWith("$oldP/")) page.folderPath = newP + cur.substring(oldP.length)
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
                p.folderPath = ARCHIVE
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
            if (rootTag.contains("zoom")) p.zoom = rootTag.getDouble("zoom")
            pageList.add(p)
            activeIndex = 0
        }
        openPageIds.clear()
        val openTabsList = rootTag.getList("openTabs", Tag.TAG_COMPOUND.toInt())
        openTabsList.indices.map { openTabsList.getCompound(it).getString("id") }.filterTo(openPageIds) { getPage(it).isPresent }
        cleanupOrphanSubpages()
        upgradePages()
        for (sub in pageList) { if (sub.isModuleSubPage) { for ((_, module) in CoreSolverModules.users(sub.id)) { CoreSolverModules.applyAutoName(module, sub) } } }
        // Pages no longer sit at the top level: the ones saved there go to the Archive.
        archive(pageList.filter { !it.isModuleSubPage && it.folderPath.isEmpty() }.map { it.id })
    }

    /** Double outputs become one slot; modules whose page that changed, or saved with pin cards, get their slots worked out again, innermost first. */
    fun upgradePages() {
        val merged = pageList.filter { it.graph.mergeDoubleOutputs() == Toggle.ON }
        for (sub in pageList.filter { it.isModuleSubPage }) {
            if (sub in merged || CoreSolverModules.users(sub.id).any { CoreSolverModules.pointsAtMissingNodes(it.second, sub.graph) }) { CoreSolverModules.syncParentModule(sub) }
        }
    }

    /** One page on the board: its graph, name, folder, icon and its own view position. */
    class Page(id: String?, name: String?, graph: CoreModelGraph?) {
        val id: String = id ?: UUID.randomUUID().toString()
        var name: String = if (name.isNullOrEmpty()) "Page" else name
            set(value) { field = value.ifEmpty { "Page" } }

        var folderPath = ""
            set(value) { field = value.trim() }

        var representativeIcon: ItemStack = ItemStack.EMPTY
        var isFolderCollapsed = Toggle.OFF
        var pageType = CoreStorage.PageType.STANDARD
        var parentPageId = ""
        var parentModuleNodeId = ""
        /** AUTO: a module's page is named after what it makes, also while no card of it is on a page. */
        var naming = CoreModelNode.Naming.CUSTOM
        /** The main input and product somebody picked for a module, by item or fluid id; null picks by itself ([CoreSolverModules.main]). */
        var mainInput: ResourceLocation? = null
        var mainOutput: ResourceLocation? = null
        /** A module kept at 1 a second (1 B for a fluid) of its main product for a card at ×1, so that a card's count is its rate ([CoreSolverModules.toOnePerSecond]). */
        var perSecond = Toggle.OFF
        /** What somebody wrote about a module, in Markdown; its card gets a button that shows it. */
        var note = ""
        fun mainSlot(side: Side) = if (side == Side.INPUT) mainInput else mainOutput
        var defaultVoltageTier: Voltage? = null
        var autoEquipEnergyHatches = Toggle.ON
        val graph: CoreModelGraph = graph ?: CoreModelGraph()
        var panX = 40.0
        var panY = 40.0

        var zoom = 1.0
            set(value) { field = clamp(value, 0.2, 3.0) }

        val historyManager = CoreHistory()
        constructor(name: String?) : this(UUID.randomUUID().toString(), name, CoreModelGraph())
        val isModuleSubPage get() = pageType == CoreStorage.PageType.MODULE

        /** The chosen icon, else the first output of the base machine, else of the first machine. */
        val effectiveRepresentativeIcon: ItemStack get() {
            if (!representativeIcon.isEmpty()) return representativeIcon
            val base = firstOutputItem(graph.findBaseNode())
            if (!base.isEmpty() || graph.nodes.isEmpty()) return base
            return firstOutputItem(graph.nodes[0])
        }

        /** Steps through the tiers, with "none" (null) between the last and the first. */
        fun cycleVoltageTier(forward: Toggle) {
            val tiers = Voltage.values()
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
                tag.putBoolean("autoName", naming == CoreModelNode.Naming.AUTO)
                tag.putBoolean("perSecond", perSecond == Toggle.ON)
                if (note.isNotEmpty()) tag.putString("note", note)
                mainInput?.let { tag.putString("mainInput", it.toString()) }
                mainOutput?.let { tag.putString("mainOutput", it.toString()) }
            }
            if (!representativeIcon.isEmpty()) tag.put("icon", representativeIcon.save(CompoundTag()))
            defaultVoltageTier?.let { tag.putString("defaultVoltageTier", it.name) }
            tag.putBoolean("autoEquipEnergyHatches", autoEquipEnergyHatches == Toggle.ON)
            tag.putDouble("panX", panX)
            tag.putDouble("panY", panY)
            tag.putDouble("zoom", zoom)
            tag.put("graph", graph.serializeNBT())
            return tag
        }

        companion object {
            fun createDefault(name: String?): Page = Page(name).also { it.folderPath = UNSORTED }

            fun firstOutputItem(node: CoreModelNode?): ItemStack {
                if (node == null || node.outputs.isEmpty()) return ItemStack.EMPTY
                val out = node.outputs[0]
                if (!out.isItem || out.id == null) return ItemStack.EMPTY
                val item = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(out.id)
                return if (item == null || item === net.minecraft.world.item.Items.AIR) ItemStack.EMPTY else ItemStack(item)
            }

            fun deserializeNBT(tag: CompoundTag): Page {
                val page = Page(tag.getString("id"), tag.getString("name"),
                    if (tag.contains("graph")) CoreModelGraph.deserializeNBT(tag.getCompound("graph")) else CoreModelGraph())
                if (tag.contains("pageType")) { page.pageType = readEnum(tag, "pageType", CoreStorage.PageType::class.java, page.pageType) }
                page.parentPageId = tag.getString("parentPageId")
                page.parentModuleNodeId = tag.getString("parentModuleNodeId")
                if (tag.getBoolean("autoName")) { page.naming = CoreModelNode.Naming.AUTO }
                page.perSecond = toggle(tag.getBoolean("perSecond"))
                page.note = tag.getString("note")
                if (tag.contains("mainInput")) { page.mainInput = id(tag.getString("mainInput")) }
                if (tag.contains("mainOutput")) { page.mainOutput = id(tag.getString("mainOutput")) }
                page.folderPath = tag.getString("folderPath")
                page.isFolderCollapsed = toggle(tag.getBoolean("isFolderCollapsed"))
                if (tag.contains("icon", Tag.TAG_COMPOUND.toInt())) page.representativeIcon = ItemStack.of(tag.getCompound("icon"))
                if (tag.contains("defaultVoltageTier")) {
                    page.defaultVoltageTier = readEnum(tag, "defaultVoltageTier", Voltage::class.java, page.defaultVoltageTier)
                }
                if (tag.contains("autoEquipEnergyHatches")) page.autoEquipEnergyHatches = toggle(tag.getBoolean("autoEquipEnergyHatches"))
                if (tag.contains("panX")) page.panX = tag.getDouble("panX")
                if (tag.contains("panY")) page.panY = tag.getDouble("panY")
                if (tag.contains("zoom")) page.zoom = tag.getDouble("zoom")
                return page
            }
        }
    }

    companion object {
        /** Where deleted pages go. Deleting a page in here removes it for good. */
        const val ARCHIVE = "Archive"
        /** Where a page goes when nothing gives it a folder: no page sits at the top level. */
        const val UNSORTED = "Unsorted"
        fun isArchived(page: Page) = page.folderPath == ARCHIVE || page.folderPath.startsWith("$ARCHIVE/")
    }
}

/** The Task board: build jobs made from the board's machines, in four columns. Saved in the board file under "tasks". */
object CoreTasks {
    enum class Status { BLOCKED, TODO, DOING, DONE }
    enum class Priority { LOW, MEDIUM, HIGH }
    /** Why a thing's machines can no longer be shown. */
    enum class Gone { PAGE, MACHINES }

    /**
     * Machines of one kind on one page. machine is the Overview's machine name (machineDisplayName); nodeIds are the cards that need it, a module's card for
     * the ones inside it. How many to build is not kept but worked out from those cards ([count]), so cards that grow ask for the extra ones. placed: where in
     * the world the ones counted by themselves stand ([spot]).
     */
    class Thing(val pageId: String, val machine: String, val nodeIds: MutableList<String>, var built: Int, val placed: MutableList<String>) {
        /** All of them are built; for machines that are gone, some were. */
        val ticked get() = toggle(built >= (count(this) ?: 1))
        /** What [count] found last, and the page's Overview and cards it was worked out from. */
        var counted: Int? = null
        var countedIn: CoreSolverSummary.Balance? = null
        var countedCards: List<String>? = null
    }

    /** One card. waitingOn holds the ids of tasks to finish first; made and statusSince are epoch millis. */
    class Task(val id: String, var title: String, var status: Status, var priority: Priority, var notes: String, val things: MutableList<Thing>,
        val waitingOn: MutableList<String>, val made: Long, var statusSince: Long) {
        /** The page all of whose machines this task is for, made by Make Task on that page; its things follow the page ([follow]). Empty for other tasks. */
        var pageId = ""
        /** Listed on the game screen while you play. */
        var pinned = Toggle.OFF
    }

    /** What a tick stands for when the count is not known. */
    const val ALL = 1_000_000

    /** In column order: a moved task goes to the end. */
    val tasks = ArrayList<Task>()
    fun newTask(status: Status, title: String) = System.currentTimeMillis()
        .let { Task(UUID.randomUUID().toString(), title, status, Priority.MEDIUM, "", ArrayList(), ArrayList(), it, it) }.also { tasks.add(it) }
    fun find(id: String) = tasks.firstOrNull { it.id == id }
    /** Up to n unfinished tasks, last moved or made first. */
    fun recent(n: Int) = tasks.filter { it.status != Status.DONE }.sortedByDescending { it.statusSince }.take(n)

    /** Adds machines of one kind on a page to the task: to its thing for that page and machine, or as a new thing. */
    fun addMachines(task: Task, pageId: String, machine: String, nodeIds: Collection<String>) {
        val thing = task.things.firstOrNull { it.pageId == pageId && it.machine == machine } ?: Thing(pageId, machine, ArrayList(),
            0, ArrayList()).also { task.things.add(it) }
        for (id in nodeIds) addUnique(thing.nodeIds, id)
    }

    /** The machines on these cards by kind, each with the cards that need it: its own, or the module it is in. */
    fun cards(nodes: Collection<CoreModelNode>): Map<String, List<String>> {
        val cards = LinkedHashMap<String, MutableList<String>>()
        for (node in nodes) {
            if (node.isJunction) continue
            val names = if (node.isModule) node.subGraph?.let(::machines)?.keys.orEmpty() else setOf(node.machineDisplayName)
            for (name in names) cards.getOrPut(name) { ArrayList() }.add(node.id)
        }
        return cards
    }

    fun ticked(task: Task) = task.things.count { it.ticked == Toggle.ON }

    /** By hand: all of them built, or none. Ticking the last thing moves the task to Done. */
    fun tick(task: Task, thing: Thing) {
        if (thing.ticked == Toggle.ON) {
            thing.built = 0
            thing.placed.clear()
            return
        }
        thing.built = count(thing) ?: ALL
        if (ticked(task) == task.things.size) move(task, Status.DONE)
    }

    // ---------------------------------------------------------------- tasks of a page, on the game screen, and placed machines
    /** A task made from the board, "Build Centrifuge": in Doing and on the game screen. */
    fun make(name: String) = newTask(Status.DOING, tr("tasks.build", name)).also { it.pinned = Toggle.ON }
    fun ofPage(pageId: String) = tasks.firstOrNull { it.pageId == pageId }
    /** On the game screen: pinned, not done, and its page not deleted. */
    fun shown(task: Task) = task.pinned == Toggle.ON && task.status != Status.DONE
        && (task.pageId.isEmpty() || CoreStorage.PageRegistry.resolvePage(task.pageId)?.let { !CoreStoragePages.isArchived(it) } == true)

    /** Pins the task, back in Doing if it was done, or takes it off the screen. */
    fun flipPin(task: Task) {
        task.pinned = toggle(!shown(task))
        if (task.pinned == Toggle.ON && task.status == Status.DONE) move(task, Status.DOING)
    }

    /** The page's own task, for all of its machines; made the first time. */
    fun forPage(page: CoreStoragePages.Page) = ofPage(page.id) ?: make(page.name).also {
        it.pageId = page.id
        follow(it)
    }

    /** Gives a page's task a thing for every kind of machine its Overview counts, with the cards that need it. */
    fun follow(task: Task) {
        val graph = CoreStorage.PageRegistry.resolvePage(task.pageId)?.graph ?: return
        val cards = cards(graph.nodes)
        for (name in machines(graph).keys) addMachines(task, task.pageId, name, listOf())
        for (thing in task.things) {
            if (thing.pageId != task.pageId) continue
            thing.nodeIds.clear()
            thing.nodeIds.addAll(cards[thing.machine].orEmpty())
        }
    }

    /** Drops the things of a page's task that the page no longer has. Not while the board is open: Undo may bring them back, and with them what is built. */
    fun forget(task: Task) {
        val page = CoreStorage.PageRegistry.resolvePage(task.pageId) ?: return
        task.things.removeIf { it.pageId == page.id && it.machine !in machines(page.graph) }
    }

    /** The Overview's machines and how many of each. */
    fun machines(graph: CoreModelGraph) = (graph.cachedSummary ?: graph.computeSummary()).machineBreakdown
    fun itemOf(thing: Thing) = firstNode(thing)?.machineIcon?.let { stackOf(it).item }
    fun spot(dimension: ResourceLocation, pos: Long) = "$dimension $pos"

    /** Counts a machine the player placed for the first unfinished task that still needs one, pinned tasks first; returns that task. The last one finishes it. */
    fun place(item: Item, spot: String): Task? {
        // Broken and placed again before that was noticed
        for (t in tasks) for (th in t.things) { if (spot in th.placed) takeAway(th, spot) }
        for (t in tasks.filter { it.status != Status.DONE }.sortedBy { it.pinned != Toggle.ON }) {
            val thing = t.things.firstOrNull { gone(it) == null && it.ticked == Toggle.OFF && itemOf(it) === item } ?: continue
            thing.built++
            thing.placed.add(spot)
            if (ticked(t) == t.things.size) move(t, Status.DONE)
            return t
        }
        return null
    }

    /** A counted machine is no longer there. */
    fun takeAway(thing: Thing, spot: String) {
        thing.placed.remove(spot)
        thing.built = Math.max(0, thing.built - 1)
    }

    /** Into that column, at its end. */
    fun move(task: Task, status: Status) {
        if (task.status != status) task.statusSince = System.currentTimeMillis()
        task.status = status
        tasks.remove(task)
        tasks.add(task)
    }

    fun delete(task: Task) {
        tasks.remove(task)
        for (t in tasks) t.waitingOn.remove(task.id)
    }

    /** A blank title keeps the old one. */
    fun rename(task: Task, title: String) { title.trim().takeIf { it.isNotEmpty() }?.let { task.title = it } }
    /** Tasks it may wait on: not itself, not one it already waits on, and none that waits on it, so there are no loops. */
    fun candidates(task: Task) = tasks.filter { o -> o !== task && o.id !in task.waitingOn && !waitsOn(o, task, HashSet()) }
    /** Returns false when other may not be waited on (see candidates). */
    fun waitOn(task: Task, other: Task) = (other in candidates(task)).also { if (it) task.waitingOn.add(other.id) }
    /** True when the task waits on a task that is not done yet. */
    fun waiting(task: Task) = task.waitingOn.any { find(it)?.let { o -> o.status != Status.DONE } ?: false }
    /** True when task waits on other, directly or through other tasks; other may then not wait on task. */
    fun waitsOn(task: Task, other: Task, seen: MutableSet<String>): Boolean =
        task.waitingOn.any { it == other.id || (seen.add(it) && find(it)?.let { o -> waitsOn(o, other, seen) } == true) }
    /** Tasks that wait on this one. */
    fun unblocks(task: Task) = tasks.filter { task.id in it.waitingOn }

    /** Null while the page and at least one of the thing's machines are there. */
    fun gone(thing: Thing): Gone? {
        val page = CoreStorage.PageRegistry.resolvePage(thing.pageId) ?: return Gone.PAGE
        return if (thing.nodeIds.none { page.graph.findNodeById(it) != null }) Gone.MACHINES else null
    }

    /** How many of the thing's machine its cards need (a shared group once), or null when it is gone. Worked out again when the page's Overview is. */
    fun count(thing: Thing): Int? {
        if (gone(thing) != null) return null
        val graph = CoreStorage.PageRegistry.resolvePage(thing.pageId)!!.graph
        val now = graph.cachedSummary ?: graph.computeSummary()
        if (thing.countedIn !== now || thing.countedCards != thing.nodeIds) {
            thing.counted = CoreSolverSummary.computeSubsetSummary(graph, thing.nodeIds.toSet()).machineBreakdown[thing.machine]
            thing.countedIn = now
            thing.countedCards = thing.nodeIds.toList()
        }
        return thing.counted
    }

    /** One of the thing's machines, for its icon: from its page or, for one inside a module, from any other. */
    fun firstNode(thing: Thing) = CoreStorage.PageRegistry.resolvePage(thing.pageId)?.let { sequenceOf(it) + CoreStorage.pageManager.pages }
        ?.flatMap { it.graph.nodes }?.firstOrNull { !it.isModule && it.machineDisplayName == thing.machine }

    /** 0 in a game this was pushed into while it ran: its tasks have the old shape, and are read again from the board file, whose load gives them the new one. */
    var shape = 1

    fun reloadIfOld() {
        if (shape == 1) return
        shape = 1
        val file = CoreStorage.defaultSaveFile
        load(if (file.exists()) NbtIo.readCompressed(file) else CompoundTag())
    }

    fun save(): ListTag {
        reloadIfOld()
        return listTag(tasks) { t ->
            CompoundTag().apply {
                putString("id", t.id)
                putString("title", t.title)
                putString("status", t.status.name)
                putString("priority", t.priority.name)
                putString("notes", t.notes)
                put("things", listTag(t.things) { th ->
                    CompoundTag().apply {
                        putString("pageId", th.pageId)
                        putString("machine", th.machine)
                        put("nodeIds", strings(th.nodeIds))
                        putInt("built", th.built)
                        put("placed", strings(th.placed))
                    }
                })
                put("waitingOn", strings(t.waitingOn))
                putLong("made", t.made)
                putLong("statusSince", t.statusSince)
                putString("wholePage", t.pageId)
                putBoolean("pinned", t.pinned == Toggle.ON)
            }
        }
    }

    fun strings(list: List<String>) = listTag(list) { StringTag.valueOf(it) }
    fun strings(tag: CompoundTag, key: String) = tag.getList(key, Tag.TAG_STRING.toInt()).let { l -> MutableList(l.size) { l.getString(it) } }

    /**
     * Boards saved before the Task board have no list, and load none. A task saved before things (pageId, machine, done, total) gets one thing, ticked if it
     * was all done, and is titled "Build machine" if it had no title. A thing saved before counts was only ticked or not. Pages pinned before pins were
     * tasks ("pins") get theirs; their names are read from the pages, so those load first.
     */
    fun load(board: CompoundTag) {
        tasks.clear()
        val list = board.getList("tasks", Tag.TAG_COMPOUND.toInt())
        val now = System.currentTimeMillis()
        for (i in list.indices) {
            val t = list.getCompound(i)
            val things = t.getList("things", Tag.TAG_COMPOUND.toInt()).mapTo(ArrayList()) {
                (it as CompoundTag).let { th -> Thing(th.getString("pageId"), th.getString("machine"), strings(th, "nodeIds"),
                    if (th.getBoolean("ticked")) ALL else th.getInt("built"), strings(th, "placed")) }
            }
            val machine = t.getString("machine")
            if (machine.isNotEmpty()) things.add(Thing(t.getString("pageId"), machine, strings(t, "nodeIds"),
                if (t.getInt("done") >= t.getInt("total")) ALL else 0, ArrayList()))
            val made = t.getLong("made").takeIf { it > 0 } ?: now
            tasks.add(Task(t.getString("id"), t.getString("title").ifEmpty { tr("tasks.build", machine) },
                readEnum(t, "status", Status::class.java, Status.TODO), readEnum(t, "priority", Priority::class.java, Priority.MEDIUM), t.getString("notes"),
                things, strings(t, "waitingOn"), made, t.getLong("statusSince").takeIf { it > 0 } ?: made).also {
                it.pageId = t.getString("wholePage")
                it.pinned = toggle(t.getBoolean("pinned"))
            })
        }
        for (pin in board.getList("pins", Tag.TAG_COMPOUND.toInt())) {
            pin as CompoundTag
            val page = CoreStorage.PageRegistry.resolvePage(pin.getString("pageId")) ?: continue
            val task = forPage(page)
            task.pinned = toggle(pin.getBoolean("shown"))
            for (thing in task.things) thing.built = pin.getCompound("built").getInt(thing.machine)
        }
    }
}
