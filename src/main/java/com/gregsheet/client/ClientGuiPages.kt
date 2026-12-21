package com.gregsheet.client
import com.gregsheet.client.ClientGui.Safety.clickSound
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.CompatAe2
import com.gregsheet.core.*
import com.gregsheet.core.CoreStoragePages.Page
import com.mojang.blaze3d.systems.RenderSystem
import java.util.Objects
import java.util.TreeMap
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
object ClientGuiPages {
    fun hit(mouseX: Double, mouseY: Double, x: Int, y: Int, w: Int, h: Int) = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h
    fun pages() = CoreStorage.pageManager

    /** The voltage-tier label on page rows and tabs, in the GTNH wiki style. "Auto" when the page has no tier. */
    fun drawTierBadge(graphics: GuiGraphics, tier: Voltage?, x: Int, y: Int, w: Int, hover: Toggle) {
        ClientGui.TierLabel.draw(graphics, tier, x, y + 1)
        if (hover == Toggle.ON) graphics.renderOutline(x - 1, y, w + 2, 12, Theme.HOVER_LINE)
    }

    fun renderTierTooltip(graphics: GuiGraphics, page: Page, mouseX: Int, mouseY: Int, screen: ClientGuiScreen) {
        ClientRenderTooltips.Board.renderComponentTooltip(graphics,
            listOf<Component>(label("page_settings.badge_tooltip_title", page.defaultVoltageTier?.name ?: "Auto"), label("page_settings.badge_tooltip_cycle"),
                label("page_settings.badge_tooltip_settings")),
            mouseX, mouseY, screen.width, screen.height)
    }

    fun cycleTier(screen: ClientGuiScreen, page: Page, forward: Toggle) {
        page.cycleVoltageTier(forward)
        setTier(screen, page, page.defaultVoltageTier)
    }

    fun setTier(screen: ClientGuiScreen, page: Page, tier: Voltage?) {
        page.defaultVoltageTier = tier
        CoreStorage.saveForCurrentContext()
        screen.rebuildWidgets()
        ClientTutorial.onPageSettingsConfigured()
    }

    /** What a tier list says next to the tier's label. */
    fun tierText(tier: Voltage?) = if (tier == null) tr("page_settings.target_voltage_auto") else Numbers.formatCompactNumber(tier.voltage.toDouble()) + " EU/t"

    /**
     * The Pages tab of the left dock ([ClientGuiDock]), in the look of its Modules tab: folders are headings that fold, with their pages under them, not
     * moved in; only a folder in a folder is, with a line. Names are typed in the row itself, and New Page and New Folder stand beside the search box.
     */
    class Browser(val screen: ClientGuiScreen) {
        data class TreeItemRef(val isFolder: Toggle, val idOrPath: String)

        /** A row: a folder (page == null) or a page. */
        class Row(val node: FolderTreeNode, val page: Page?) {
            fun ref() = if (page == null) TreeItemRef(Toggle.ON, node.folderPath) else TreeItemRef(Toggle.OFF, page.id)
        }

        class FolderTreeNode(val folderPath: String, val simpleName: String, val depth: Int) {
            /** By name, capitals or not, with the Archive last. */
            val subFolders = TreeMap<String, FolderTreeNode>(compareBy<String>({ it == CoreStoragePages.ARCHIVE }, { lower(it) }, { it }))
            val pages = ArrayList<Page>()
            /** The pages in it and in the folders inside it. */
            fun count(): Int = pages.size + subFolders.values.sumOf { it.count() }
        }

        /** One scrolling part of the list: the pages, or the Archive below them. */
        class Section(val rows: List<Row>, val top: Int, val bottom: Int, val scroll: ClientDialog.Scroll)

        val kit = ClientDialog.Kit()
        val menu = ClientDialog.Menu()
        val collapsedFolders: MutableSet<String> = CoreStorage.settings.collapsedFolders
        val selectedPageIds = LinkedHashSet<String>()
        val selectedFolderPaths = LinkedHashSet<String>()
        /** The Archive sits at the bottom edge of the panel with its own scroll, up to a third of the panel high. */
        val scroll = ClientDialog.Scroll()
        val archiveScroll = ClientDialog.Scroll()
        val searchBox = ClientGuiDock.newField(label("dock.search"), 64).apply { setResponder { this@Browser.scroll.toTop() } }
        /** Where the dock last drew this tab. */
        var x = 0
        var top = 0
        var w = 0
        var bottom = 0
        /** The row being renamed and its text box, else null. */
        var renaming: TreeItemRef? = null
        var renameBox: EditBox? = null
        /** The row the keyboard is on. The list takes keys after a click in it, until a click somewhere else. */
        var cursor: TreeItemRef? = null
        var listFocused = Toggle.OFF
        var dragging: TreeItemRef? = null
        var dragStartX = 0.0
        var dragStartY = 0.0
        var isDragging = Toggle.OFF
        var hoveredBadgePage: Page? = null
        var tip: Component? = null
        /** The tree's rows as last worked out, and what they were worked out for. */
        var treeRows: List<Row>? = null
        var treeKey = 0

        /** The dock switched to another tab or folded. */
        fun onHidden() {
            finishRename(Toggle.ON)
            searchBox.setFocused(false)
            listFocused = Toggle.OFF
            menu.clear()
            dragging = null
            isDragging = Toggle.OFF
        }

        val focusedEditBox: EditBox? get() = renameBox ?: if (searchBox.isFocused) searchBox else null
        fun clearSearchFocus() { searchBox.setFocused(false) }

        fun onPagesDeleted(pageIds: Collection<String>) {
            selectedPageIds.removeAll(pageIds)
            val c = cursor
            if (c != null && c.isFolder == Toggle.OFF && c.idOrPath in pageIds) cursor = null
        }

        fun inArea(mouseX: Double, mouseY: Double) = hit(mouseX, mouseY, x, top, w, bottom - top)
        fun listTop() = top + 24
        fun inList(mouseX: Double, mouseY: Double) = hit(mouseX, mouseY, x, listTop(), w, bottom - listTop())
        fun searchW() = w - 48
        fun searchQuery() = lower(searchBox.value.trim())
        /** Where a row's tier or + ends, clear of the scroll bar. */
        fun right() = x + w - 5 - ClientDialog.Scroll.BAR_W
        fun badgeX() = right() - ClientGui.TierLabel.WIDTH

        // ---------------------------------------------------------------- tree
        fun addRows(node: FolderTreeNode, searching: Toggle, rows: MutableList<Row>) {
            if (node.depth > 0) {
                rows.add(Row(node, null))
                if (collapsedFolders.contains(node.folderPath) && searching == Toggle.OFF) return
            }
            for (sub in node.subFolders.values) addRows(sub, searching, rows)
            for (page in node.pages) rows.add(Row(node, page))
        }

        /** The tree's rows, worked out again only when a page's name or folder, the search or a fold changed. */
        fun visibleRows(): List<Row> {
            val query = searchQuery()
            var key = query.hashCode() * 31 + collapsedFolders.hashCode()
            for (p in pages().pages) key = key * 31 + Objects.hash(p, p.name, p.folderPath, p.isModuleSubPage)
            val cached = treeRows
            if (cached != null && key == treeKey) return cached
            val rows = ArrayList<Row>()
            addRows(buildFolderTree(query), toggle(!query.isEmpty()), rows)
            treeKey = key
            treeRows = rows
            return rows
        }

        /** The pages on top, and the Archive pinned to the bottom edge when there is one. */
        fun sections(): List<Section> {
            val rows = visibleRows()
            val archive = rows.filter { inArchive(it) }
            if (archive.isEmpty()) return listOf(Section(rows, listTop(), bottom, scroll))
            val split = bottom - Math.min(archive.size * ROW_H, Math.max(ROW_H, (bottom - listTop()) / 3))
            return listOf(Section(rows.filter { !inArchive(it) }, listTop(), split - 1, scroll), Section(archive, split, bottom, archiveScroll))
        }

        fun rowAt(mouseY: Double): Row? {
            val s = sections().firstOrNull { mouseY >= it.top && mouseY < it.bottom } ?: return null
            return s.rows.getOrNull(Math.floor((mouseY - s.top + s.scroll.offset()) / ROW_H).toInt())
        }

        fun isSelected(ref: TreeItemRef) = (if (ref.isFolder == Toggle.ON) selectedFolderPaths else selectedPageIds).contains(ref.idOrPath)
        fun selectedCount() = selectedFolderPaths.size + selectedPageIds.size
        fun addToSelection(ref: TreeItemRef) { (if (ref.isFolder == Toggle.ON) selectedFolderPaths else selectedPageIds).add(ref.idOrPath) }

        fun selectOnly(ref: TreeItemRef) {
            selectedFolderPaths.clear()
            selectedPageIds.clear()
            addToSelection(ref)
            cursor = ref
        }

        /** Shift-click: selects every visible row between the last clicked one and this one. */
        fun selectRange(end: TreeItemRef) {
            val items = visibleRows().map { it.ref() }
            val a = items.indexOf(cursor)
            val b = items.indexOf(end)
            if (a < 0 || b < 0) return addToSelection(end)
            for (i in Math.min(a, b)..Math.max(a, b)) addToSelection(items[i])
        }

        /** Selects a row and scrolls it into view. */
        fun reveal(ref: TreeItemRef) {
            selectOnly(ref)
            for (s in sections()) {
                val y = s.rows.map { it.ref() }.indexOf(ref) * ROW_H
                if (y >= 0) s.scroll.show(y, ROW_H)
            }
        }

        // ---------------------------------------------------------------- drawing
        /** Draws the tab in the dock's content area: x, top and width w, down to bottom. */
        fun render(graphics: GuiGraphics, x: Int, top: Int, w: Int, bottom: Int, mouseX: Int, mouseY: Int, partialTicks: Float) {
            this.x = x
            this.top = top
            this.w = w
            this.bottom = bottom
            hoveredBadgePage = null
            tip = null
            val mx = if (menu.open == Toggle.ON) -1 else mouseX
            val my = if (menu.open == Toggle.ON) -1 else mouseY
            kit.begin(graphics, mx, my)
            ClientGuiDock.field(graphics, searchBox, x + 6, top + 4, searchW(), 16, mouseX, mouseY, partialTicks)
            val bx = x + 6 + searchW() + 3
            val color = headerButton(bx, "gui.gregsheet.browser.new_page") { newPage(selectedFolder()) }
            drawPageIcon(graphics, bx + 3, top + 7, color)
            drawPlus(graphics, bx + 8, top + 12, color)
            val folderColor = headerButton(bx + 17, "gui.gregsheet.browser.new_folder") { newFolder(selectedFolder()) }
            drawFolderIcon(graphics, bx + 19, top + 8, folderColor)
            drawPlus(graphics, bx + 26, top + 12, folderColor)
            renderTree(graphics, mx, my, partialTicks)
            renderDragGhost(graphics, mouseX, mouseY)
            menu.render(graphics, mouseX, mouseY)
        }

        /** One 16x16 button beside the search box. Returns the colour for its icon. */
        fun headerButton(bx: Int, key: String, action: () -> Unit): Int {
            if (!kit.hit(bx, top + 4, 16, 16) { action() }) return Theme.MUTED
            Theme.hoverBox(kit.g, bx, top + 4, 16, 16)
            tip = Component.translatable(key)
            return Theme.TEXT
        }

        fun renderTree(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
            val sections = sections()
            if (sections.all { it.rows.isEmpty() }) {
                graphics.drawString(font, tr("none"), x + 10, listTop() + 4, Theme.FAINT, false)
                return
            }
            val active = pages().activePage
            val overList = inList(mouseX.toDouble(), mouseY.toDouble())
            val under = if (overList) rowAt(mouseY.toDouble()) else null
            val dropFolder = if (isDragging == Toggle.ON && overList) folderOf(under) else null
            for (sec in sections) {
                if (sec.scroll === archiveScroll) graphics.fill(x, sec.top - 1, x + w, sec.top, Theme.LINE)
                // The pages end in one free row, where a dragged page lands at the top level.
                kit.area(sec.scroll, x, sec.top, w, sec.bottom - sec.top, ROW_H) { rowsTop ->
                    if (dropFolder == "" && sec.scroll === scroll) graphics.fill(x, sec.top, x + w, sec.bottom, Theme.ROW_HOVER)
                    var i = sec.scroll.offset() / ROW_H
                    while (i < sec.rows.size && rowsTop + i * ROW_H <= sec.bottom) {
                        val row = sec.rows[i]
                        val drop = !blank(dropFolder) && (row.node.folderPath + "/").startsWith("$dropFolder/")
                        renderRow(graphics, row, rowsTop + i * ROW_H, toggle(row.page != null && row.page === active), toggle(drop),
                            toggle(dragging == null && row === under), mouseX, mouseY, partialTicks)
                        i++
                    }
                    rowsTop + (sec.rows.size + (if (sec.scroll === scroll) 1 else 0)) * ROW_H
                }
            }
        }

        /** A folder is a heading with how many pages it holds, and a + under the mouse; a page is its icon, its bright name and its tier, faded in the Archive. */
        fun renderRow(graphics: GuiGraphics, row: Row, y: Int, active: Toggle, drop: Toggle, hover: Toggle, mouseX: Int, mouseY: Int, partialTicks: Float) {
            val ref = row.ref()
            val page = row.page
            val lit = hover == Toggle.ON
            if (drop == Toggle.ON || active == Toggle.ON || isSelected(ref)) { graphics.fill(x, y, x + w, y + ROW_H, Theme.CARD_LINE) }
            else if (lit) { graphics.fill(x, y, x + w, y + ROW_H, Theme.ROW_HOVER) }
            if (active == Toggle.ON) graphics.fill(x, y, x + 2, y + ROW_H, Theme.SELECTED)
            if (listFocused == Toggle.ON && ref == cursor) graphics.renderOutline(x, y, w, ROW_H, Theme.HOVER_LINE)
            for (d in 0 until row.node.depth - 1) { graphics.fill(x + 8 + d * INDENT, y, x + 9 + d * INDENT, y + ROW_H, Theme.HOVER_LINE) }
            val left = x + 6 + Math.max(0, row.node.depth - 1) * INDENT
            val color = if (lit || page != null && !inArchive(row)) Theme.TEXT else Theme.MUTED
            val archive = ref.isFolder == Toggle.ON && ref.idOrPath == CoreStoragePages.ARCHIVE
            var nameX = left + when { page != null -> 22; archive -> 24; else -> 10 }
            var right = right()
            if (page != null) { drawIcon(graphics, page, left, y + 2) }
            else { drawChevron(graphics, left, y + 7, toggle(ref.idOrPath in collapsedFolders && searchQuery().isEmpty()), if (lit) Theme.TEXT else Theme.FAINT) }
            if (archive) drawArchiveIcon(graphics, left + 10, y + 6, color)
            val box = renameBox
            if (ref == renaming && box != null) {
                return ClientGuiDock.field(graphics, box, nameX - 4, y + 1, right - nameX + 4, ROW_H - 2, mouseX, mouseY, partialTicks)
            }
            // The tier shows when the page has one; "Auto" only on hover, where a click sets it.
            if (page != null && (page.defaultVoltageTier != null || lit)) {
                val badgeHover = lit && hit(mouseX.toDouble(), mouseY.toDouble(), badgeX(), y, ClientGui.TierLabel.WIDTH, ROW_H)
                drawTierBadge(graphics, page.defaultVoltageTier, badgeX(), y + 4, ClientGui.TierLabel.WIDTH, toggle(badgeHover))
                if (badgeHover) hoveredBadgePage = page
                right = badgeX() - 6
            }
            if (page == null && lit && !inArchive(row)) {
                if (kit.hit(right - 16, y + 2, 16, ROW_H - 4) { newPage(ref.idOrPath) }) {
                    Theme.hoverBox(graphics, right - 16, y + 2, 16, ROW_H - 4)
                    tip = label("browser.new_page")
                }
                graphics.drawString(font, "+", right - 11, y + 6, Theme.TEXT, false)
                right -= 20
            }
            if (page != null && CompatAe2.Patterns.isPageBound(page.id) && !page.name.startsWith("[AE2]")) {
                nameX = graphics.drawString(font, "AE2 ", nameX, y + 6, Theme.INPUT, false)
            }
            val count = if (page == null) row.node.count().toString() else ""
            val full = page?.name ?: row.node.simpleName
            val name = kit.fit(full, right - nameX - font.width(count) - 4)
            if (lit && name != full && tip == null) tip = Component.literal(full)
            graphics.drawString(font, count, graphics.drawString(font, name, nameX, y + 6, color, false) + 4, y + 6, Theme.FAINT, false)
        }

        fun renderDragGhost(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            val d = dragging
            if (isDragging == Toggle.OFF || d == null) return
            val total = selectedCount()
            val ghost = if (total > 1 && isSelected(d)) tr("browser.drag_multiple_ghost", nameOf(d), total - 1, total) else nameOf(d)
            val gw = font.width(ghost) + 12
            graphics.layer(420.0f) {
                graphics.fill(mouseX + 8, mouseY + 4, mouseX + 8 + gw, mouseY + 18, Theme.PANEL)
                graphics.renderOutline(mouseX + 8, mouseY + 4, gw, 14, Theme.HOVER_LINE)
                graphics.drawString(font, ghost, mouseX + 14, mouseY + 7, Theme.TEXT, false)
            }
        }

        // ---------------------------------------------------------------- actions
        fun openRowMenu(mouseX: Double, mouseY: Double, row: Row) {
            menu.clear()
            val ref = row.ref()
            val folder = row.node.folderPath
            val page = row.page
            if (selectedCount() > 1) { menu.addDanger(label("browser.delete_multiple_pages", selectedCount()).string) { deleteSelected() } }
            else if (page != null) {
                menu.add(tr("browser.rename_page")) { startRename(ref) }
                    .add(tr("browser.clone_recipe")) { screen.dialogManager.openTemplateCloneDialog(page) }
                    .add(tr("browser.page_settings")) {
                        screen.openPage(page.id)
                        screen.dialogManager.openPageSettingsDialog(page)
                    }
                addTask(page)
                menu.addDanger(tr(if (CoreStoragePages.isArchived(page)) "browser.delete_forever" else "browser.delete_page")) { deleteSelected() }
            }
            else if (folder == CoreStoragePages.ARCHIVE) { menu.addDanger(tr("browser.empty_archive")) { deleteSelected() } }
            else {
                menu.add(tr("browser.new_page")) { newPage(folder) }.add(tr("browser.new_subfolder")) { newFolder(folder) }
                    .add(tr("browser.rename_folder")) { startRename(ref) }
                    .add(tr("browser.collapse_all")) { collapseAll() }.addDanger(tr("browser.delete_folder")) { deleteSelected() }
            }
            menu.openAt(mouseX, mouseY, x + 4, x + w - 4, bottom - 4)
        }

        fun addTask(page: CoreStoragePages.Page) { menu.add(ClientDialogTasks.buttonName(page)) { ClientDialogTasks.openForPage(screen, page) } }

        /** Right-click on the empty part of the list. */
        fun openListMenu(mouseX: Double, mouseY: Double) {
            menu.clear().add(tr("browser.new_folder")) { newFolder("") }.add(tr("browser.collapse_all")) { collapseAll() }
                .openAt(mouseX, mouseY, x + 4, x + w - 4, bottom - 4)
        }

        /** Archives the selected pages and folders; those already archived are deleted, after asking. */
        fun deleteSelected() {
            val ids = LinkedHashSet(selectedPageIds)
            for (f in selectedFolderPaths) {
                for (p in pages().pages) { if (!p.isModuleSubPage && (p.folderPath == f || p.folderPath.startsWith("$f/"))) ids.add(p.id) }
            }
            selectedFolderPaths.clear()
            ids.removeIf { CoreStorage.PageRegistry.resolvePage(it)?.isModuleSubPage == true }
            if (ids.isNotEmpty()) screen.dialogManager.openDeletePagesDialog(ArrayList(ids))
        }

        /** The folder of the selected row, where a new page or folder goes. */
        fun selectedFolder(): String {
            val c = cursor ?: return ""
            return if (isSelected(c)) visibleRows().firstOrNull { it.ref() == c }?.let { folderOf(it) } ?: "" else ""
        }

        /** A page in that folder; without one, or with the Archive, in the open page's. */
        fun newPage(folder: String) {
            searchBox.value = ""
            if (folder.isEmpty() || folder == CoreStoragePages.ARCHIVE) { screen.pageTabBar.addPage() }
            else { screen.pageTabBar.addPage(folder) }
            val made = pages().activePage
            collapsedFolders.removeIf { "${made.folderPath}/".startsWith("$it/") }
            startRename(TreeItemRef(Toggle.OFF, made.id))
        }

        /** A folder only exists while it holds a page, so a new folder starts with one. */
        fun newFolder(parent: String) {
            searchBox.value = ""
            collapsedFolders.remove(parent)
            val base = (if (parent.isEmpty()) "" else "$parent/") + tr("browser.new_folder")
            val taken = pages().allFolders
            var path = base
            var n = 2
            while (path in taken) path = base + " " + n++
            pages().notifyFolderCreated(path)
            screen.pageTabBar.addPage(path)
            startRename(TreeItemRef(Toggle.ON, path))
        }

        fun collapseAll() {
            for (folder in pages().allFolders) {
                var i = folder.indexOf('/')
                while (i > 0) {
                    collapsedFolders.add(folder.substring(0, i))
                    i = folder.indexOf('/', i + 1)
                }
                collapsedFolders.add(folder)
            }
        }

        fun startRename(ref: TreeItemRef) {
            if (ref == TreeItemRef(Toggle.ON, CoreStoragePages.ARCHIVE)) return
            renaming = ref
            renameBox = ClientGuiDock.newField(Component.empty(), 64).apply {
                value = nameOf(ref)
                moveCursorToEnd()
                setHighlightPos(0)
                setFocused(true)
            }
            searchBox.setFocused(false)
            listFocused = Toggle.ON
            reveal(ref)
        }

        fun finishRename(keep: Toggle) {
            val ref = renaming ?: return
            val name = renameBox!!.value.trim()
            renaming = null
            renameBox = null
            if (keep == Toggle.OFF || name.isEmpty()) return
            val id = ref.idOrPath
            if (ref.isFolder == Toggle.OFF) {
                CoreStorage.PageRegistry.resolvePage(id)!!.name = name
                return
            }
            val path = id.substring(0, id.lastIndexOf('/') + 1) + name
            if (path == id) return
            pages().renameFolder(id, path)
            for (f in collapsedFolders.toList()) {
                if ("$f/".startsWith("$id/") && collapsedFolders.remove(f)) collapsedFolders.add(path + f.substring(id.length))
            }
            selectOnly(TreeItemRef(Toggle.ON, path))
        }

        // ---------------------------------------------------------------- mouse and keys
        /** Takes clicks inside the tab's content, and any click while the menu is open. */
        fun mouseClicked(mouse: Mouse): Boolean {
            val box = renameBox
            if (box != null) {
                if (box.mouseClicked(mouse)) return true
                finishRename(Toggle.ON)
            }
            if (menu.mouseClicked(mouse)) return true
            searchBox.setFocused(false)
            listFocused = toggle(inList(mouse.x, mouse.y))
            if (!inArea(mouse.x, mouse.y)) return false
            if (mouse.button == 0 && kit.click(mouse)) return true
            if (hit(mouse.x, mouse.y, x + 6, top + 4, searchW(), 16)) {
                if (mouse.button == 1) { searchBox.value = "" }
                else { searchBox.mouseClicked(mouse) }
                searchBox.setFocused(true)
            }
            else if (listFocused == Toggle.ON) {
                val row = rowAt(mouse.y)
                if (row != null) { clickRow(row, mouse) }
                else {
                    selectedFolderPaths.clear()
                    selectedPageIds.clear()
                    if (mouse.button == 1) openListMenu(mouse.x, mouse.y)
                }
            }
            return true
        }

        fun clickRow(row: Row, mouse: Mouse) {
            val ref = row.ref()
            val page = row.page
            if (page != null && mouse.button <= 1 && mouse.x >= badgeX() && mouse.x <= right()) {
                if (mouse.button == 0) { screen.canvasHandler.ctx.contextMenu.openForPageTier(mouse.x, mouse.y, page) }
                else { screen.dialogManager.openPageSettingsDialog(page) }
                clickSound()
            }
            else if (mouse.button == 1) {
                if (!isSelected(ref)) selectOnly(ref)
                openRowMenu(mouse.x, mouse.y, row)
            }
            else if (mouse.button == 0) {
                if (Screen.hasControlDown()) {
                    flip(if (ref.isFolder == Toggle.ON) selectedFolderPaths else selectedPageIds, ref.idOrPath)
                    cursor = ref
                }
                else if (Screen.hasShiftDown() && cursor != null) { selectRange(ref) }
                else {
                    if (!isSelected(ref)) selectOnly(ref)
                    cursor = ref
                    if (page != null) screen.openPage(page.id)
                    dragging = ref
                    dragStartX = mouse.x
                    dragStartY = mouse.y
                }
                clickSound()
            }
        }

        fun mouseDragged(mouse: Mouse): Boolean {
            if (kit.drag(mouse.y)) return true
            if (dragging == null) return false
            if (ClientGui.pastSlop(dragStartX, dragStartY, mouse.x, mouse.y)) isDragging = Toggle.ON
            return true
        }

        /** Drops a dragged selection into the folder under the mouse. Folders may go to the top level, pages may not. */
        fun mouseReleased(mouse: Mouse): Boolean {
            if (kit.release()) return true
            val d = dragging ?: return false
            if (isDragging == Toggle.OFF) {
                // A plain click selects just that row once the mouse is released, and folds or unfolds a folder.
                selectOnly(d)
                if (d.isFolder == Toggle.ON) flip(collapsedFolders, d.idOrPath)
            }
            else if (inList(mouse.x, mouse.y)) {
                val target = folderOf(rowAt(mouse.y))
                if (!isSelected(d)) selectOnly(d)
                for (f in selectedFolderPaths) { if (f != CoreStoragePages.ARCHIVE) pages().moveFolder(f, target) }
                // Pages can't go to the top level, and dropped into the Archive their tabs close.
                if (target == CoreStoragePages.ARCHIVE) { pages().archive(selectedPageIds) }
                else if (target.isNotEmpty()) { pages().pages.filter { it.id in selectedPageIds && !it.isModuleSubPage }.forEach { it.folderPath = target } }
                selectedFolderPaths.clear()
                clickSound()
            }
            dragging = null
            isDragging = Toggle.OFF
            return true
        }

        fun mouseScrolled(mouse: Mouse) {
            val page = hoveredBadgePage
            if (page == null) {
                kit.scroll(mouse)
                return
            }
            cycleTier(screen, page, toggle(mouse.scroll > 0))
            clickSound()
        }

        fun keyPressed(key: Key): Boolean {
            val enter = key.isEnter
            val box = renameBox
            if (box != null) {
                if (enter || key.isEscape) { finishRename(toggle(enter)) }
                else { box.keyPressed(key) }
                return true
            }
            if (menu.open == Toggle.ON && key.isEscape) {
                menu.open = Toggle.OFF
                return true
            }
            if (searchBox.isFocused) {
                if (enter || key.isEscape) { searchBox.setFocused(false) }
                else { searchBox.keyPressed(key) }
                return true
            }
            return listFocused == Toggle.ON && key.modifiers == 0 && listKey(key.code, toggle(enter))
        }

        /** Arrows move through the rows and fold folders, Enter opens, F2 renames and Delete deletes. */
        fun listKey(keyCode: Int, enter: Toggle): Boolean {
            val c = cursor ?: return false
            val rows = visibleRows()
            val i = rows.map { it.ref() }.indexOf(c)
            if (i < 0) return false
            val folder = rows[i].node.folderPath
            val onFolder = c.isFolder == Toggle.ON
            when (keyCode) {
                GLFW.GLFW_KEY_UP -> reveal(rows[Math.max(0, i - 1)].ref())
                GLFW.GLFW_KEY_DOWN -> reveal(rows[Math.min(rows.size - 1, i + 1)].ref())
                GLFW.GLFW_KEY_RIGHT -> { if (onFolder) collapsedFolders.remove(folder) }
                GLFW.GLFW_KEY_LEFT -> {
                    if (onFolder && !collapsedFolders.contains(folder)) { collapsedFolders.add(folder) }
                    else if (onFolder && folder.contains("/")) { reveal(TreeItemRef(Toggle.ON, folder.substring(0, folder.lastIndexOf('/')))) }
                    else if (!onFolder && folder.isNotEmpty()) { reveal(TreeItemRef(Toggle.ON, folder)) }
                }
                GLFW.GLFW_KEY_F2 -> startRename(c)
                GLFW.GLFW_KEY_DELETE -> {
                    // Machines selected on the board come first.
                    if (!screen.selectionModel.isEmpty || selectedCount() == 0) return false
                    deleteSelected()
                }
                else -> {
                    if (enter == Toggle.OFF || rows[i].page === pages().activePage) return false
                    if (onFolder) { flip(collapsedFolders, folder) }
                    else { screen.openPage(c.idOrPath) }
                }
            }
            return true
        }

        fun charTyped(char: Char) =
            renameBox?.charTyped(char) ?: (searchBox.isFocused && searchBox.charTyped(char))

        fun tick() {
            searchBox.tick()
            renameBox?.tick()
        }

        fun renderTooltips(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            val page = hoveredBadgePage
            val t = tip
            if (page != null) { renderTierTooltip(graphics, page, mouseX, mouseY, screen) }
            else if (t != null && isDragging == Toggle.OFF) { ClientRenderTooltips.Board.renderTooltip(graphics, t, mouseX, mouseY) }
        }

        companion object {
            const val ROW_H = ClientGuiDock.ROW_H
            const val INDENT = 10
            val NUMBER = Regex("\\d+")

            /** By name, with "Page 10" after "Page 9". */
            fun byName(list: List<Page>): List<Page> {
                val keys = list.associateWith { p -> NUMBER.replace(lower(p.name)) { m -> "0".repeat(Math.max(0, 9 - m.value.length)) + m.value } }
                return list.sortedBy { keys[it] }
            }

            /** Folders and pages. Modules belong to no page: they have their own tab. */
            fun buildFolderTree(query: String): FolderTreeNode {
                val root = FolderTreeNode("", "", 0)
                for (p in byName(pages().pages)) {
                    if (p.isModuleSubPage || !lower(p.name).contains(query) && !lower(p.folderPath).contains(query)) continue
                    var node = root
                    if (p.folderPath.isNotEmpty()) {
                        var path = ""
                        var depth = 0
                        for (part in p.folderPath.split("/").dropLastWhile { it.isEmpty() }) {
                            path = if (path.isEmpty()) part else "$path/$part"
                            depth++
                            node = node.subFolders.computeIfAbsent(part) { FolderTreeNode(path, part, depth) }
                        }
                    }
                    node.pages.add(p)
                }
                return root
            }

            fun inArchive(row: Row) = (row.node.folderPath + "/").startsWith(CoreStoragePages.ARCHIVE + "/")
            fun flip(set: MutableSet<String>, id: String) { if (!set.remove(id)) set.add(id) }
            /** The folder a new or dropped page goes in when it lands on this row. */
            fun folderOf(row: Row?) = row?.node?.folderPath ?: ""
            fun nameOf(ref: TreeItemRef) =
                if (ref.isFolder == Toggle.ON) ref.idOrPath.substring(ref.idOrPath.lastIndexOf('/') + 1)
                else CoreStorage.PageRegistry.resolvePage(ref.idOrPath)!!.name

            /**
             * The icon picked for the page, else its biggest generator when most of the power it makes leaves the page, else what it makes, found as for a
             * module; a drawn sheet when that is nothing.
             */
            fun drawIcon(graphics: GuiGraphics, page: Page, x: Int, y: Int) {
                val card = CoreSolverModules.sample(page)
                val made = CoreSolverModules.main(card, Side.OUTPUT)
                val power = if (card.isGenerator) CoreSolverSummary.powerPools(page.graph.nodes).firstOrNull { it.steam == null && it.left > it.made / 2 } else null
                val generator = power?.shares?.filterKeys { !it.isModule }?.maxByOrNull { it.value }?.key
                when {
                    !page.representativeIcon.isEmpty -> graphics.renderItem(page.representativeIcon, x, y)
                    generator != null -> graphics.renderItem(ClientRenderCard.getOrCreateMachineIcon(generator.machineIcon), x, y)
                    made != null -> ClientRender.Ingredients.render(graphics, made, x, y)
                    else -> drawPageIcon(graphics, x + 5, y + 4, Theme.FAINT)
                }
            }

            fun drawPageIcon(g: GuiGraphics, ix: Int, iy: Int, color: Int) {
                g.renderOutline(ix, iy, 7, 9, color)
                g.fill(ix + 2, iy + 3, ix + 5, iy + 4, color)
                g.fill(ix + 2, iy + 5, ix + 5, iy + 6, color)
            }

            /** A module: a box holding two machines. */
            fun drawModuleIcon(g: GuiGraphics, ix: Int, iy: Int, color: Int) {
                g.renderOutline(ix, iy, 9, 8, color)
                g.fill(ix + 2, iy + 2, ix + 4, iy + 6, color)
                g.fill(ix + 5, iy + 2, ix + 7, iy + 6, color)
            }

            fun drawFolderIcon(g: GuiGraphics, ix: Int, iy: Int, color: Int) {
                g.fill(ix, iy, ix + 4, iy + 1, color)
                g.fill(ix, iy + 1, ix + 10, iy + 8, color)
            }

            /** A storage box with a lid and a handle, so the Archive stands out from the folders. */
            fun drawArchiveIcon(g: GuiGraphics, ix: Int, iy: Int, color: Int) {
                g.fill(ix, iy, ix + 10, iy + 2, color)
                g.fill(ix + 1, iy + 3, ix + 9, iy + 8, color)
                g.fill(ix + 3, iy + 4, ix + 7, iy + 5, Theme.PANEL)
            }

            fun drawPlus(g: GuiGraphics, ix: Int, iy: Int, color: Int) {
                g.fill(ix - 1, iy - 1, ix + 6, iy + 6, Theme.PANEL)
                g.fill(ix, iy + 2, ix + 5, iy + 3, color)
                g.fill(ix + 2, iy, ix + 3, iy + 5, color)
            }

            /** The small arrow before a folder: pointing right when folded, down when open. */
            fun drawChevron(g: GuiGraphics, cx: Int, cy: Int, folded: Toggle, color: Int) {
                for (i in 0 until 5) {
                    val d = 2 - Math.abs(i - 2)
                    if (folded == Toggle.ON) { g.fill(cx + 1 + d, cy + i, cx + 2 + d, cy + i + 1, color) }
                    else { g.fill(cx + i, cy + 1 + d, cx + i + 1, cy + 2 + d, color) }
                }
            }
        }
    }

    /**
     * The tab bar above the board: one tab per open page, all the same width, with the tier on the left, the name
     * (cut with ".." when long), a close x on the right, inline renaming and horizontal scrolling. A module's tab is purple, with an icon for the tier.
     */
    class Tabs(val screen: ClientGuiScreen) {
        /** One tab as laid out this frame; x is before horizontal scrolling. */
        class Tab(val index: Int, val name: String, val ae2: Toggle, val tier: Voltage?, val module: Page?, val active: Toggle, val x: Int, val w: Int)

        var editingPageIndex = -1
        var renameBox: EditBox? = null
        var scrollX = 0.0
        var maxScrollX = 0.0
        var isDraggingTabBar = Toggle.OFF
        var dragStartX = 0.0
        var initialScrollX = 0.0
        var lastClickTime = 0L
        var lastClickedTabIdx = -1
        /** The full name of the hovered tab when it was cut, else null. */
        var tip: String? = null

        fun activeIndex(): Int {
            val pm = CoreStorage.pageManager
            return Math.max(0, pm.openPages.indexOf(pm.activePage))
        }

        /** With no open pages a single placeholder tab "Page 1" is shown. */
        fun layoutTabs(): List<Tab> {
            val open = CoreStorage.pageManager.openPages
            val activeIdx = activeIndex()
            return (0 until Math.max(1, open.size)).map { i ->
                val page = open.getOrNull(i)
                Tab(i, page?.name ?: "Page 1", toggle(page != null && CompatAe2.Patterns.isPageBound(page.id)), page?.defaultVoltageTier,
                    page?.takeIf { it.isModuleSubPage }, toggle(i == activeIdx), screen.dynamicLeftMargin + i * (TAB_W + 3), TAB_W)
            }
        }

        fun updateScroll(tabs: List<Tab>) {
            maxScrollX = Math.max(0, endX(tabs) + 16 - screen.width).toDouble()
            scrollX = clamp(scrollX, 0.0, maxScrollX)
        }

        fun overBadge(tab: Tab, virtualMouseX: Double, mouseY: Double, tabY: Int) =
            tab.module == null && editingPageIndex != tab.index && hit(virtualMouseX, mouseY, tab.x + 4, tabY + 3, ClientGui.TierLabel.WIDTH, 12)


        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
            val tabY = screen.pageTabY
            tip = null
            val tabs = layoutTabs()
            updateScroll(tabs)
            val leftMargin = screen.dynamicLeftMargin
            val hasLeftBtn = maxScrollX > 0 && scrollX > 1
            val hasRightBtn = maxScrollX > 0 && scrollX < maxScrollX - 1
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 300.0f)
            RenderSystem.disableDepthTest()
            ClientGui.Scissor.enableScissor(graphics, if (hasLeftBtn) leftMargin + NAV_W + 2 else leftMargin - 2, tabY - 2,
                if (hasRightBtn) screen.width - NAV_W - 2 else screen.width, tabY + TAB_HEIGHT + 4)
            graphics.pose().pushPose()
            graphics.pose().translate(-scrollX.toFloat(), 0f, 0f)
            val virtualMouseX = mouseX + scrollX
            for (tab in tabs) renderTab(graphics, tab, tabs.size, tabY, virtualMouseX, mouseY, partialTicks)
            val addX = endX(tabs)
            val addHover = virtualMouseX >= addX && virtualMouseX <= addX + 18 && mouseY >= tabY && mouseY <= tabY + TAB_HEIGHT
            graphics.fill(addX, tabY, addX + 18, tabY + TAB_HEIGHT, if (addHover) Theme.ROW_HOVER else Theme.BAR)
            graphics.drawCenteredString(font, "+", addX + 9, tabY + 5, if (addHover) Theme.TEXT else Theme.MUTED)
            graphics.pose().popPose()
            graphics.disableScissor()
            if (hasLeftBtn) renderNavButton(graphics, leftMargin, tabY, mouseX, mouseY, "«")
            if (hasRightBtn) renderNavButton(graphics, screen.width - NAV_W - 2, tabY, mouseX, mouseY, "»")
            graphics.pose().popPose()
        }

        fun renderTab(graphics: GuiGraphics, tab: Tab, count: Int, tabY: Int, virtualMouseX: Double, mouseY: Int, partialTicks: Float) {
            val x = tab.x
            val w = tab.w
            val hover = hit(virtualMouseX, mouseY.toDouble(), x, tabY, w, TAB_HEIGHT)
            // Active tab: a raised panel joined to the bar below, amber (a module's purple) along its top. Others are flat text.
            if (tab.active == Toggle.ON) {
                graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT + 2, Theme.PANEL)
                graphics.fill(x, tabY, x + 1, tabY + TAB_HEIGHT + 2, Theme.LINE)
                graphics.fill(x + w - 1, tabY, x + w, tabY + TAB_HEIGHT + 2, Theme.LINE)
                graphics.fill(x, tabY, x + w, tabY + 2, if (tab.module != null) Theme.MODULE else Theme.SELECTED)
            }
            else if (hover) { graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT, Theme.ROW_HOVER) }
            if (tab.module != null) { graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT, Theme.alpha(Theme.MODULE, if (tab.active == Toggle.ON) 0x38 else 0x1C)) }
            val box = renameBox
            if (editingPageIndex == tab.index && box != null) {
                return ClientGuiDock.field(graphics, box, x + 2, tabY + 2, Math.max(w - 4, 70), TAB_HEIGHT - 3, virtualMouseX.toInt(), mouseY, partialTicks)
            }
            if (tab.module != null) { Browser.drawModuleIcon(graphics, x + 5, tabY + 5, Theme.MODULE) }
            else { drawTierBadge(graphics, tab.tier, x + 4, tabY + 3, ClientGui.TierLabel.WIDTH, toggle(overBadge(tab, virtualMouseX, mouseY.toDouble(), tabY))) }
            val cut = drawName(graphics, tab, x + w - (if (count > 1) 15 else 4), tabY + 5, if (tab.active == Toggle.ON || hover) Theme.TEXT else Theme.MUTED)
            if (hover) {
                val cards = tab.module?.let { CoreSolverModules.users(it.id).size } ?: 0
                tip = if (cards > 1) tab.name + " · " + tr("subpage.linked", cards) else tab.name.takeIf { cut }
            }
            if (count > 1) {
                val closeX = x + w - 12
                val closeHover = hit(virtualMouseX, mouseY.toDouble(), closeX, tabY + 4, 10, 10)
                if (closeHover) Theme.hoverBox(graphics, closeX - 2, tabY + 2, 11, 12)
                graphics.drawString(font, "x", closeX + 1, tabY + 4, if (closeHover) Theme.PROBLEM else Theme.FAINT, false)
            }
        }

        fun renderNavButton(graphics: GuiGraphics, x: Int, tabY: Int, mouseX: Int, mouseY: Int, label: String) {
            val hover = hit(mouseX.toDouble(), mouseY.toDouble(), x, tabY, NAV_W, TAB_HEIGHT)
            graphics.fill(x, tabY, x + NAV_W, tabY + TAB_HEIGHT, if (hover) Theme.ROW_HOVER else Theme.BAR)
            graphics.renderOutline(x, tabY, NAV_W, TAB_HEIGHT, if (hover) Theme.HOVER_LINE else Theme.LINE)
            graphics.drawCenteredString(font, label, x + NAV_W / 2, tabY + 5, if (hover) Theme.TEXT else Theme.MUTED)
        }

        fun mouseClicked(mouse: Mouse): Boolean {
            val tabY = screen.pageTabY
            if (mouse.y < tabY || mouse.y > tabY + TAB_HEIGHT + 2) {
                commitRename()
                return false
            }
            val tabs = layoutTabs()
            updateScroll(tabs)
            val leftMargin = screen.dynamicLeftMargin
            if (mouse.button == 0 && maxScrollX > 0) {
                val left = scrollX > 1 && mouse.x <= leftMargin + NAV_W + 2
                if (left || (scrollX < maxScrollX - 1 && mouse.x >= screen.width - NAV_W - 4 && mouse.x <= screen.width)) {
                    commitRename()
                    scrollX = if (left) Math.max(0.0, scrollX - 80) else Math.min(maxScrollX, scrollX + 80)
                    clickSound()
                    return true
                }
            }
            val virtualMouseX = mouse.x + scrollX
            tabs.firstOrNull { virtualMouseX >= it.x && virtualMouseX <= it.x + it.w }?.let { return handleTabClick(it, mouse.at(virtualMouseX, mouse.y)) }
            val addX = endX(tabs)
            if (virtualMouseX >= addX && virtualMouseX <= addX + 18 && mouse.button == 0) {
                addPage()
                return true
            }
            if (maxScrollX > 0 && mouse.x <= addX + 38 && (mouse.button == 0 || mouse.button == 2)) {
                commitRename()
                resetCanvasInteraction()
                isDraggingTabBar = Toggle.ON
                dragStartX = mouse.x
                initialScrollX = scrollX
                return true
            }
            commitRename()
            return false
        }

        /** The mouse is in the row of tabs, which scrolls. */
        fun handleTabClick(tab: Tab, mouse: Mouse): Boolean {
            val tabY = screen.pageTabY
            val index = tab.index
            val open = CoreStorage.pageManager.openPages
            if ((open.size > 1 && mouse.button == 0 && mouse.x >= tab.x + tab.w - 14 && mouse.x <= tab.x + tab.w - 2) || mouse.button == 2) {
                return handleCloseTabClick(index)
            }
            val page = open.getOrNull(index)
            if (overBadge(tab, mouse.x, mouse.y, tabY)) {
                if (page == null || (mouse.button != 0 && mouse.button != 1)) return false
                if (mouse.button == 0) { screen.canvasHandler.ctx.contextMenu.openForPageTier(screen.lastMouseX, tabY + TAB_HEIGHT + 2.0, page) }
                else {
                    performTabSwitch(index)
                    screen.dialogManager.openPageSettingsDialog(page)
                }
                clickSound()
                return true
            }
            if (mouse.button == 1 && page != null && page.isModuleSubPage) {
                screen.canvasHandler.ctx.contextMenu.openForModule(screen.lastMouseX, tabY + TAB_HEIGHT + 2.0, page) { startRename(index, page.name) }
                return true
            }
            if (mouse.button == 1 && page != null) {
                if (Screen.hasShiftDown()) {
                    screen.dialogManager.openTemplateCloneDialog(page)
                    return true
                }
                performTabSwitch(index)
                screen.dialogManager.openPageSettingsDialog(page)
                clickSound()
                return true
            }
            if (mouse.button != 0) return true
            val now = System.currentTimeMillis()
            if (now - lastClickTime < 350 && lastClickedTabIdx == index) {
                startRename(index, tab.name)
                lastClickTime = 0
                lastClickedTabIdx = -1
                return true
            }
            lastClickTime = now
            lastClickedTabIdx = index
            commitRename()
            return performTabSwitch(index)
        }

        /** Closes the page tab in use, as its x does (Ctrl+W). The last open tab stays. */
        fun closeActiveTab(): Boolean {
            val pm = CoreStorage.pageManager
            val open = pm.openPages
            val index = open.indexOf(pm.activePage)
            return index >= 0 && open.size >= 2 && handleCloseTabClick(index)
        }

        fun handleCloseTabClick(index: Int): Boolean {
            commitRename()
            val pm = CoreStorage.pageManager
            val target = pm.openPages.getOrNull(index) ?: return false
            if (Screen.hasShiftDown()) {
                if (target.isModuleSubPage) { screen.actionHandler.deleteModule(target) }
                else { screen.dialogManager.openDeletePagesDialog(listOf(target.id)) }
                return true
            }
            resetCanvasInteraction()
            if (target === pm.activePage) { screen.leaveModule(target) }
            pm.closeTab(target.id)
            screen.rebuildWidgets()
            clickSound()
            return true
        }

        fun resetCanvasInteraction() {
            screen.canvasHandler.stateMachine.returnToIdle()
            screen.canvasHandler.ctx.wires.cancelWireDrag()
        }

        fun performTabSwitch(index: Int): Boolean {
            resetCanvasInteraction()
            val pm = CoreStorage.pageManager
            val target = pm.openPages.getOrNull(index)
            // Going in and out of a module is part of the tutorial.
            if (ClientTutorial.active == Toggle.ON && index != activeIndex() && !pm.activePage.isModuleSubPage && target?.isModuleSubPage != true) {
                screen.dialogManager.openTutorialExitDialog(index)
                return true
            }
            if (target != null && target.id != pm.activePage.id) {
                screen.openPage(target.id)
                clickSound()
            }
            return true
        }

        /** A new page in the open page's folder (else Unsorted), opened in a new tab. */
        fun addPage() {
            val pm = CoreStorage.pageManager
            val cur = pm.rootOf(pm.activePage)
            addPage(if (CoreStoragePages.isArchived(cur)) "" else cur.folderPath)
        }

        fun addPage(folder: String) {
            commitRename()
            resetCanvasInteraction()
            val pm = CoreStorage.pageManager
            pm.addPage("Page " + (pm.pages.size + 1), folder)
            screen.rebuildWidgets()
            clickSound()
        }

        fun mouseReleased(mouse: Mouse): Boolean {
            if (isDraggingTabBar == Toggle.OFF) return false
            isDraggingTabBar = Toggle.OFF
            return true
        }

        fun mouseDragged(mouse: Mouse): Boolean {
            if (isDraggingTabBar == Toggle.OFF || maxScrollX <= 0) return false
            scrollX = clamp(initialScrollX + dragStartX - mouse.x, 0.0, maxScrollX)
            return true
        }

        fun mouseScrolled(mouse: Mouse): Boolean {
            val tabY = screen.pageTabY
            if (mouse.y < tabY || mouse.y > tabY + TAB_HEIGHT + 2) return false
            val page = hoveredBadgePage(mouse.x, mouse.y)
            if (page != null) {
                cycleTier(screen, page, toggle(mouse.scroll > 0))
                clickSound()
                return true
            }
            if (maxScrollX <= 0) return false
            commitRename()
            scrollX = clamp(scrollX - mouse.scroll * 30, 0.0, maxScrollX)
            return true
        }

        val isEditing get() = editingPageIndex >= 0 && renameBox != null

        fun keyPressed(key: Key): Boolean {
            if (!isEditing) return false
            if (key.isEnter) { commitRename() }
            else if (key.isEscape) {
                editingPageIndex = -1
                renameBox = null
            }
            else { renameBox?.keyPressed(key) }
            return true
        }

        fun charTyped(char: Char) = isEditing && renameBox?.charTyped(char) == true

        fun startRename(index: Int, currentName: String) {
            screen.pageBrowserDrawer.clearSearchFocus()
            editingPageIndex = index
            renameBox = ClientGuiDock.newField(Component.empty(), 64).apply {
                value = currentName
                setFocused(true)
            }
        }

        fun commitRename() {
            if (!isEditing) return
            val newName = renameBox!!.value.trim()
            val pageIdx = editingPageIndex
            editingPageIndex = -1
            renameBox = null
            if (newName.isNotEmpty()) {
                val pm = CoreStorage.pageManager
                val page = pm.openPages.getOrNull(pageIdx)
                if (page != null && page.isModuleSubPage) { CoreSolverModules.rename(page, newName) }
                else if (page != null) { page.name = newName }
            }
            screen.rebuildWidgets()
        }

        fun hoveredBadgePage(mouseX: Double, mouseY: Double): Page? {
            val tabY = screen.pageTabY
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) return null
            val tab = layoutTabs().firstOrNull { overBadge(it, mouseX + scrollX, mouseY, tabY) } ?: return null
            return CoreStorage.pageManager.openPages.getOrNull(tab.index)
        }

        fun renderTooltips(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            val page = hoveredBadgePage(mouseX.toDouble(), mouseY.toDouble())
            val t = tip
            // Under the header, so it covers no other tab or button.
            val y = screen.headerBottomY + 16
            if (page != null) { renderTierTooltip(graphics, page, mouseX, y, screen) }
            else if (t != null) { ClientRenderTooltips.Board.renderTooltip(graphics, Component.literal(t), mouseX, y) }
        }

        companion object {
            const val TAB_HEIGHT = 18
            const val NAV_W = 16
            const val TAB_W = 120

            /** Where the "+" button starts, right after the last tab. */
            fun endX(tabs: List<Tab>) = tabs.last().let { it.x + it.w + 3 }

            /** The name after the tier, "AE2" first when linked to a pattern, cut with ".." to fit. True if cut. */
            fun drawName(graphics: GuiGraphics, tab: Tab, maxX: Int, y: Int, color: Int): Boolean {
                var x = tab.x + (if (tab.module != null) 18 else 8 + ClientGui.TierLabel.WIDTH)
                if (tab.ae2 == Toggle.ON) x = graphics.drawString(font, "AE2 ", x, y, Theme.INPUT, false)
                val cut = font.width(tab.name) > maxX - x
                graphics.drawString(font, if (cut) font.plainSubstrByWidth(tab.name, maxX - x - font.width("..")) + ".." else tab.name, x, y, color, false)
                return cut
            }
        }
    }
}
