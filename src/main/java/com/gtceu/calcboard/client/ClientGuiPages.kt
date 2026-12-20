package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGui.Safety.clickSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.CompatAe2
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreStoragePages.Page
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import com.mojang.blaze3d.systems.RenderSystem
import java.util.Objects
import java.util.TreeMap
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import org.lwjgl.glfw.GLFW
object ClientGuiPages {
    fun hit(mouseX: Double, mouseY: Double, x: Int, y: Int, w: Int, h: Int) = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h
    fun pages() = CoreStorage.getInstance().pageManager

    /** The voltage-tier label on page rows and tabs, in the GTNH wiki style. "Auto" when the page has no tier. */
    fun drawTierBadge(graphics: GuiGraphics, tier: Voltage?, x: Int, y: Int, w: Int, hover: Toggle) {
        ClientGui.TierLabel.draw(graphics, tier, x, y + 1)
        if (hover == Toggle.ON) graphics.renderOutline(x - 1, y, w + 2, 12, Theme.HOVER_LINE)
    }

    fun renderTierTooltip(graphics: GuiGraphics, font: Font, page: Page, mouseX: Int, mouseY: Int, screen: ClientGuiScreen) { ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, listOf<Component>(Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_title", page.defaultVoltageTier?.name ?: "Auto"), Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_cycle"), Component.translatable("gui.gtcalcboard.page_settings.badge_tooltip_settings")), mouseX, mouseY, screen.width, screen.height) }

    fun cycleTier(screen: ClientGuiScreen, page: Page, forward: Toggle) {
        page.cycleVoltageTier(forward)
        CoreStorage.getInstance().saveForCurrentContext()
        screen.rebuildWidgets()
    }

    /**
     * The Pages tab of the left dock ([ClientGuiDock]), laid out like the file list in VS Code: one-line rows,
     * folders that fold, indent lines, renaming in the row itself, and New Page / New Folder / Collapse All beside the search box.
     */
    class Browser(val screen: ClientGuiScreen) {
        data class TreeItemRef(val isFolder: Toggle, val idOrPath: String)

        /** A row: a folder (page == null) or a page; a module page sits [sub] levels under its page. */
        class Row(val node: FolderTreeNode, val page: Page?, val sub: Int) {
            fun depth() = if (page == null) node.depth - 1 else node.depth + sub
            val isModule get() = page != null && page.isModuleSubPage
            fun ref() = if (page == null) TreeItemRef(Toggle.ON, node.folderPath) else TreeItemRef(Toggle.OFF, page.id)
        }

        class FolderTreeNode(val folderPath: String, val simpleName: String, val depth: Int) {
            /** By name, with the Archive last. */
            val subFolders = TreeMap<String, FolderTreeNode>(compareBy<String>({ it == CoreStoragePages.ARCHIVE }, { it }))
            val pages = ArrayList<Page>()
        }

        /** One scrolling part of the list: the pages, or the Archive below them. */
        class Section(val rows: List<Row>, val top: Int, val bottom: Int, val scroll: ClientDialog.Scroll)

        val kit = ClientDialog.Kit()
        val menu = ClientDialog.Menu()
        val collapsedFolders: MutableSet<String> = CoreStorage.getInstance().collapsedFolders
        val selectedPageIds = LinkedHashSet<String>()
        val selectedFolderPaths = LinkedHashSet<String>()
        /** The Archive sits at the bottom edge of the panel with its own scroll, up to a third of the panel high. */
        val scroll = ClientDialog.Scroll()
        val archiveScroll = ClientDialog.Scroll()
        val searchBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.browser.search_hint"), 64).apply { setResponder { this@Browser.scroll.toTop() } }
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
        /** The tree's rows and the module pages by parent, as last worked out, and what they were worked out for. */
        var treeRows: List<Row>? = null
        var treeModules: Map<String, List<Page>> = mapOf()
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
        fun searchW() = w - 12 - 3 * 17
        fun searchQuery() = lower(searchBox.value.trim())
        fun badgeX(page: Page) = x + w - 8 - ClientGui.TierLabel.width(page.defaultVoltageTier)

        // ---------------------------------------------------------------- tree
        fun addRows(node: FolderTreeNode, searching: Toggle, modules: Map<String, List<Page>>, rows: MutableList<Row>) {
            if (node.depth > 0) {
                rows.add(Row(node, null, 0))
                if (collapsedFolders.contains(node.folderPath) && searching == Toggle.OFF) return
            }
            for (sub in node.subFolders.values) addRows(sub, searching, modules, rows)
            for (page in node.pages) addPageRows(node, page, 0, searching, modules, rows)
        }

        /** A page, then the modules inside it unless it is folded. Folding is kept by page id with the folders. */
        fun addPageRows(node: FolderTreeNode, page: Page, sub: Int, searching: Toggle, modules: Map<String, List<Page>>, rows: MutableList<Row>) {
            rows.add(Row(node, page, sub))
            if (collapsedFolders.contains(page.id) && searching == Toggle.OFF) return
            for (m in modules[page.id].orEmpty()) addPageRows(node, m, sub + 1, searching, modules, rows)
        }

        /** The tree's rows, worked out again only when a page's name, folder or parent, the search or a fold changed. */
        fun visibleRows(): List<Row> {
            val query = searchQuery()
            var key = query.hashCode() * 31 + collapsedFolders.hashCode()
            for (p in pages().pages) key = key * 31 + Objects.hash(p, p.name, p.folderPath, p.parentPageId, p.isModuleSubPage)
            val cached = treeRows
            if (cached != null && key == treeKey) return cached
            treeModules = modulesByParent()
            val rows = ArrayList<Row>()
            addRows(buildFolderTree(query, treeModules), if (query.isEmpty()) Toggle.OFF else Toggle.ON, treeModules, rows)
            treeKey = key
            treeRows = rows
            return rows
        }

        fun hasModules(page: Page) = treeModules.containsKey(page.id)
        /** Where a page row's fold arrow is drawn. */
        fun chevronX(row: Row) = x + 5 + row.depth() * INDENT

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
            val font = Minecraft.getInstance().font
            val mx = if (menu.open == Toggle.ON) -1 else mouseX
            val my = if (menu.open == Toggle.ON) -1 else mouseY
            kit.begin(graphics, mx, my)
            ClientGuiDock.field(graphics, searchBox, x + 6, top + 4, searchW(), 16, mouseX, mouseY, partialTicks)
            val bx = x + 6 + searchW() + 3
            var color = headerButton(bx, "gui.gtcalcboard.browser.new_page") { newPage(selectedFolder()) }
            drawPageIcon(graphics, bx + 3, top + 7, color)
            drawPlus(graphics, bx + 8, top + 12, color)
            color = headerButton(bx + 17, "gui.gtcalcboard.browser.new_folder") { newFolder(selectedFolder()) }
            drawFolderIcon(graphics, bx + 19, top + 8, color)
            drawPlus(graphics, bx + 26, top + 12, color)
            color = headerButton(bx + 34, "gui.gtcalcboard.browser.collapse_all") { collapseAll() }
            graphics.renderOutline(bx + 37, top + 7, 8, 8, Theme.FAINT)
            graphics.fill(bx + 39, top + 9, bx + 47, top + 17, Theme.PANEL)
            graphics.renderOutline(bx + 39, top + 9, 8, 8, color)
            graphics.fill(bx + 41, top + 12, bx + 45, top + 13, color)
            renderTree(graphics, font, mx, my, partialTicks)
            renderDragGhost(graphics, font, mouseX, mouseY)
            menu.render(graphics, font, mouseX, mouseY)
        }

        /** One 16x16 button beside the search box. Returns the colour for its icon. */
        fun headerButton(bx: Int, key: String, action: () -> Unit): Int {
            if (!kit.hit(bx, top + 4, 16, 16) { action() }) return Theme.MUTED
            Theme.hoverBox(kit.g, bx, top + 4, 16, 16)
            tip = Component.translatable(key)
            return Theme.TEXT
        }

        fun renderTree(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int, partialTicks: Float) {
            val sections = sections()
            if (sections.all { it.rows.isEmpty() }) {
                graphics.drawString(font, text("gui.gtcalcboard.none"), x + 10, listTop() + 4, Theme.FAINT, false)
                return
            }
            val active = pages().activePage
            val overList = inList(mouseX.toDouble(), mouseY.toDouble())
            val under = if (overList) rowAt(mouseY.toDouble()) else null
            val dropFolder = if (isDragging == Toggle.ON && overList) folderOf(under) else null
            for (sec in sections) {
                if (sec.scroll === archiveScroll) graphics.fill(x, sec.top - 1, x + w, sec.top, Theme.LINE)
                // The pages end in one free row, where a dragged page lands at the top level.
                kit.area(sec.scroll, x, sec.top, w, sec.bottom - sec.top, 2 * ROW_H) { rowsTop ->
                    if (dropFolder == "" && sec.scroll === scroll) graphics.fill(x, sec.top, x + w, sec.bottom, Theme.ROW_HOVER)
                    var i = sec.scroll.offset() / ROW_H
                    while (i < sec.rows.size && rowsTop + i * ROW_H <= sec.bottom) {
                        val row = sec.rows[i]
                        val drop = !blank(dropFolder) && (row.node.folderPath + "/").startsWith("$dropFolder/")
                        renderRow(graphics, font, row, rowsTop + i * ROW_H, if (row.page != null && row.page === active) Toggle.ON else Toggle.OFF, if (drop) Toggle.ON else Toggle.OFF, if (dragging == null && row === under) Toggle.ON else Toggle.OFF, mouseX, mouseY, partialTicks)
                        i++
                    }
                    rowsTop + (sec.rows.size + (if (sec.scroll === scroll) 1 else 0)) * ROW_H
                }
            }
        }

        fun renderRow(graphics: GuiGraphics, font: Font, row: Row, y: Int, active: Toggle, drop: Toggle, hover: Toggle, mouseX: Int, mouseY: Int, partialTicks: Float) {
            val ref = row.ref()
            val page = row.page
            if (drop == Toggle.ON || isSelected(ref)) { graphics.fill(x, y, x + w, y + ROW_H, Theme.CARD_LINE) }
            else if (active == Toggle.ON || hover == Toggle.ON) { graphics.fill(x, y, x + w, y + ROW_H, Theme.ROW_HOVER) }
            if (active == Toggle.ON) graphics.fill(x, y, x + 2, y + ROW_H, Theme.SELECTED)
            if (listFocused == Toggle.ON && ref == cursor) graphics.renderOutline(x, y, w, ROW_H, Theme.HOVER_LINE)
            val left = x + 5
            for (d in 0 until row.depth()) { graphics.fill(left + d * INDENT + 2, y, left + d * INDENT + 3, y + ROW_H, Theme.HOVER_LINE) }
            val cx = left + row.depth() * INDENT
            val ix = cx + 8
            var nameX = ix + 14
            var right = x + w - 6
            val chevronColor = if (hover == Toggle.ON) Theme.TEXT else Theme.MUTED
            if (page == null || hasModules(page)) drawChevron(graphics, cx, y + 4, if (collapsedFolders.contains(ref.idOrPath) && searchQuery().isEmpty()) Toggle.ON else Toggle.OFF, chevronColor)
            if (page == null) {
                val iconColor = if (hover == Toggle.ON) Theme.MUTED else Theme.FAINT
                if (ref.idOrPath == CoreStoragePages.ARCHIVE) { drawArchiveIcon(graphics, ix, y + 3, iconColor) }
                else { drawFolderIcon(graphics, ix, y + 3, iconColor) }
            }
            else if (row.isModule) { drawModuleIcon(graphics, ix + 1, y + 3, if (active == Toggle.ON || hover == Toggle.ON) Theme.POWER else Theme.FAINT) }
            else {
                val icon = page.effectiveRepresentativeIcon
                if (icon.isEmpty) { drawPageIcon(graphics, ix + 2, y + 2, Theme.FAINT) }
                else {
                    graphics.pose().pushPose()
                    graphics.pose().translate(ix.toFloat(), (y + 2).toFloat(), 0f)
                    graphics.pose().scale(ICON_SCALE, ICON_SCALE, ICON_SCALE)
                    graphics.renderItem(icon, 0, 0)
                    graphics.pose().popPose()
                }
            }
            val box = renameBox
            if (ref == renaming && box != null) return ClientGuiDock.field(graphics, box, nameX - 3, y, right - nameX + 3, ROW_H, mouseX, mouseY, partialTicks)
            // The tier shows when the page has one; "Auto" only on hover, where a click sets it.
            if (page != null && !row.isModule && (page.defaultVoltageTier != null || hover == Toggle.ON)) {
                val badgeX = badgeX(page)
                val badgeW = ClientGui.TierLabel.width(page.defaultVoltageTier)
                val badgeHover = hover == Toggle.ON && hit(mouseX.toDouble(), mouseY.toDouble(), badgeX, y, badgeW, ROW_H)
                drawTierBadge(graphics, page.defaultVoltageTier, badgeX, y + 1, badgeW, if (badgeHover) Toggle.ON else Toggle.OFF)
                if (badgeHover) hoveredBadgePage = page
                right = badgeX - 4
            }
            if (page != null && CompatAe2.Patterns.isPageBound(page.id) && !page.name.startsWith("[AE2]")) nameX = graphics.drawString(font, "AE2 ", nameX, y + 3, Theme.INPUT, false)
            val full = page?.name ?: row.node.simpleName
            val name = if (font.width(full) <= right - nameX) full else font.plainSubstrByWidth(full, right - nameX - font.width("..")) + ".."
            if (hover == Toggle.ON && name != full) tip = Component.literal(full)
            graphics.drawString(font, name, nameX, y + 3, if (page == null || active == Toggle.ON || hover == Toggle.ON) Theme.TEXT else Theme.MUTED, false)
        }

        fun renderDragGhost(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
            val d = dragging
            if (isDragging == Toggle.OFF || d == null) return
            val total = selectedCount()
            val ghost = if (total > 1 && isSelected(d)) text("gui.gtcalcboard.browser.drag_multiple_ghost", nameOf(d), total - 1, total) else nameOf(d)
            val gw = font.width(ghost) + 12
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 420.0f)
            graphics.fill(mouseX + 8, mouseY + 4, mouseX + 8 + gw, mouseY + 18, Theme.PANEL)
            graphics.renderOutline(mouseX + 8, mouseY + 4, gw, 14, Theme.HOVER_LINE)
            graphics.drawString(font, ghost, mouseX + 14, mouseY + 7, Theme.TEXT, false)
            graphics.pose().popPose()
        }

        // ---------------------------------------------------------------- actions
        fun openRowMenu(mouseX: Double, mouseY: Double, row: Row) {
            menu.clear()
            val ref = row.ref()
            val folder = row.node.folderPath
            val page = row.page
            if (selectedCount() > 1) { menu.addDanger(Component.translatable("gui.gtcalcboard.browser.delete_multiple_pages", selectedCount()).string) { deleteSelected() } }
            else if (row.isModule) { menu.add(text("gui.gtcalcboard.subpage.open_canvas")) { screen.openPage(page!!.id) } }
            else if (page != null) {
                menu.add(text("gui.gtcalcboard.browser.rename_page")) { startRename(ref) }
                    .add(text("gui.gtcalcboard.browser.clone_recipe")) { screen.dialogManager.openTemplateCloneDialog(page) }
                    .add(text("gui.gtcalcboard.browser.page_settings")) {
                        screen.openPage(page.id)
                        screen.dialogManager.openPageSettingsDialog(page)
                    }
                    .addDanger(text(if (CoreStoragePages.isArchived(page)) "gui.gtcalcboard.browser.delete_forever" else "gui.gtcalcboard.browser.delete_page")) { deleteSelected() }
            }
            else if (folder == CoreStoragePages.ARCHIVE) { menu.addDanger(text("gui.gtcalcboard.browser.empty_archive")) { deleteSelected() } }
            else { menu.add(text("gui.gtcalcboard.browser.new_page")) { newPage(folder) }.add(text("gui.gtcalcboard.browser.new_subfolder")) { newFolder(folder) }.add(text("gui.gtcalcboard.browser.export_folder")) { screen.dialogManager.openExportFolder(folder) }.add(text("gui.gtcalcboard.browser.rename_folder")) { startRename(ref) }.addDanger(text("gui.gtcalcboard.browser.delete_folder")) { deleteSelected() } }
            menu.openAt(mouseX, mouseY, x + 4, x + w - 4, bottom - 4)
        }

        /** Right-click on the empty part of the list. */
        fun openListMenu(mouseX: Double, mouseY: Double) { menu.clear().add(text("gui.gtcalcboard.browser.new_folder")) { newFolder("") }.add(text("gui.gtcalcboard.browser.import_folder")) { screen.dialogManager.openBlueprints(ClientDialogBlueprints.Tab.IMPORT) }.openAt(mouseX, mouseY, x + 4, x + w - 4, bottom - 4) }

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

        /** Pages live in folders, so a new page needs one that isn't the Archive. */
        fun newPage(folder: String) {
            if (folder.isEmpty() || folder == CoreStoragePages.ARCHIVE) return ClientGuiWidgets.Notice.problem(Component.translatable("gui.gtcalcboard.browser.pick_folder"))
            searchBox.value = ""
            collapsedFolders.remove(folder)
            screen.pageTabBar.addPage(folder)
            startRename(TreeItemRef(Toggle.OFF, pages().activePage.id))
        }

        /** A folder only exists while it holds a page, so a new folder starts with one. */
        fun newFolder(parent: String) {
            searchBox.value = ""
            collapsedFolders.remove(parent)
            val base = (if (parent.isEmpty()) "" else "$parent/") + text("gui.gtcalcboard.browser.new_folder")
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
            if (ref == TreeItemRef(Toggle.ON, CoreStoragePages.ARCHIVE) || (ref.isFolder == Toggle.OFF && CoreStorage.PageRegistry.resolvePage(ref.idOrPath)?.isModuleSubPage == true)) return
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
                val page = CoreStorage.PageRegistry.resolvePage(id)!!
                val module = if (page.isModuleSubPage) pages().getPage(page.parentPageId).orElse(null)?.graph?.findNodeById(page.parentModuleNodeId) else null
                if (module != null) { CoreSolverModules.rename(module, name) }
                else { page.setName(name) }
                return
            }
            val path = id.substring(0, id.lastIndexOf('/') + 1) + name
            if (path == id) return
            pages().renameFolder(id, path)
            for (f in collapsedFolders.toList()) { if ("$f/".startsWith("$id/") && collapsedFolders.remove(f)) collapsedFolders.add(path + f.substring(id.length)) }
            selectOnly(TreeItemRef(Toggle.ON, path))
        }

        // ---------------------------------------------------------------- mouse and keys
        /** Takes clicks inside the tab's content, and any click while the menu is open. */
        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            val box = renameBox
            if (box != null) {
                if (box.mouseClicked(mouseX, mouseY, button)) return true
                finishRename(Toggle.ON)
            }
            if (menu.mouseClicked(mouseX, mouseY)) return true
            searchBox.setFocused(false)
            listFocused = if (inList(mouseX, mouseY)) Toggle.ON else Toggle.OFF
            if (!inArea(mouseX, mouseY)) return false
            if (button == 0 && kit.click(mouseX, mouseY)) return true
            if (hit(mouseX, mouseY, x + 6, top + 4, searchW(), 16)) {
                if (button == 1) { searchBox.value = "" }
                else { searchBox.mouseClicked(mouseX, mouseY, button) }
                searchBox.setFocused(true)
            }
            else if (listFocused == Toggle.ON) {
                val row = rowAt(mouseY)
                if (row != null) { clickRow(row, mouseX, mouseY, button) }
                else {
                    selectedFolderPaths.clear()
                    selectedPageIds.clear()
                    if (button == 1) openListMenu(mouseX, mouseY)
                }
            }
            return true
        }

        fun clickRow(row: Row, mouseX: Double, mouseY: Double, button: Int) {
            val ref = row.ref()
            val page = row.page
            if (page != null && button == 0 && mouseX >= chevronX(row) - 1 && mouseX < chevronX(row) + 7 && hasModules(page)) {
                flip(collapsedFolders, page.id)
                clickSound()
            }
            else if (page != null && !row.isModule && button <= 1 && mouseX >= badgeX(page) && mouseX <= x + w - 8) {
                if (button == 0) { cycleTier(screen, page, Toggle.ON) }
                else { screen.dialogManager.openPageSettingsDialog(page) }
                clickSound()
            }
            else if (button == 1) {
                if (!isSelected(ref)) selectOnly(ref)
                openRowMenu(mouseX, mouseY, row)
            }
            else if (button == 0) {
                if (Screen.hasControlDown()) {
                    flip(if (ref.isFolder == Toggle.ON) selectedFolderPaths else selectedPageIds, ref.idOrPath)
                    cursor = ref
                }
                else if (Screen.hasShiftDown() && cursor != null) { selectRange(ref) }
                else {
                    if (!isSelected(ref)) selectOnly(ref)
                    cursor = ref
                    if (page != null) screen.openPage(page.id)
                    if (!row.isModule) dragging = ref
                    dragStartX = mouseX
                    dragStartY = mouseY
                }
                clickSound()
            }
        }

        fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
            if (kit.drag(mouseY)) return true
            if (dragging == null) return false
            if (ClientGui.pastSlop(dragStartX, dragStartY, mouseX, mouseY)) isDragging = Toggle.ON
            return true
        }

        /** Drops a dragged selection into the folder under the mouse. Folders may go to the top level, pages may not. */
        fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (kit.release()) return true
            val d = dragging ?: return false
            if (isDragging == Toggle.OFF) {
                // A plain click selects just that row once the mouse is released, and folds or unfolds a folder.
                selectOnly(d)
                if (d.isFolder == Toggle.ON) flip(collapsedFolders, d.idOrPath)
            }
            else if (inList(mouseX, mouseY)) {
                val target = folderOf(rowAt(mouseY))
                if (!isSelected(d)) selectOnly(d)
                for (f in selectedFolderPaths) { if (f != CoreStoragePages.ARCHIVE) pages().moveFolder(f, target) }
                // Pages can't go to the top level, and dropped into the Archive their tabs close.
                if (target == CoreStoragePages.ARCHIVE) { pages().archive(selectedPageIds) }
                else if (target.isNotEmpty()) { pages().pages.filter { it.id in selectedPageIds && !it.isModuleSubPage }.forEach { it.setFolderPath(target) } }
                selectedFolderPaths.clear()
                clickSound()
            }
            dragging = null
            isDragging = Toggle.OFF
            return true
        }

        fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double) {
            val page = hoveredBadgePage
            if (page == null) {
                kit.scroll(mouseX, mouseY, delta)
                return
            }
            cycleTier(screen, page, if (delta > 0) Toggle.ON else Toggle.OFF)
            clickSound()
        }

        fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            val enter = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER
            val box = renameBox
            if (box != null) {
                if (enter || keyCode == GLFW.GLFW_KEY_ESCAPE) { finishRename(if (enter) Toggle.ON else Toggle.OFF) }
                else { box.keyPressed(keyCode, scanCode, modifiers) }
                return true
            }
            if (menu.open == Toggle.ON && keyCode == GLFW.GLFW_KEY_ESCAPE) {
                menu.open = Toggle.OFF
                return true
            }
            if (searchBox.isFocused) {
                if (enter || keyCode == GLFW.GLFW_KEY_ESCAPE) { searchBox.setFocused(false) }
                else { searchBox.keyPressed(keyCode, scanCode, modifiers) }
                return true
            }
            return listFocused == Toggle.ON && modifiers == 0 && listKey(keyCode, if (enter) Toggle.ON else Toggle.OFF)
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

        fun charTyped(codePoint: Char, modifiers: Int) = renameBox?.charTyped(codePoint, modifiers) ?: (searchBox.isFocused && searchBox.charTyped(codePoint, modifiers))

        fun tick() {
            searchBox.tick()
            renameBox?.tick()
        }

        fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
            val page = hoveredBadgePage
            val t = tip
            if (page != null) { renderTierTooltip(graphics, font, page, mouseX, mouseY, screen) }
            else if (t != null && isDragging == Toggle.OFF) { ClientRenderTooltips.Board.renderTooltip(graphics, font, t, mouseX, mouseY) }
        }

        companion object {
            const val ROW_H = 14
            const val INDENT = 8
            const val ICON_SCALE = 0.625f
            val NUMBER = Regex("\\d+")

            /** By name, with "Page 10" after "Page 9". */
            fun byName(list: List<Page>): List<Page> {
                val keys = list.associateWith { p -> NUMBER.replace(lower(p.name)) { m -> "0".repeat(Math.max(0, 9 - m.value.length)) + m.value } }
                return list.sortedBy { keys[it] }
            }

            /** The module pages inside each page, by the parent page's id. */
            fun modulesByParent() = byName(pages().pages).filter { it.isModuleSubPage }.groupBy { it.parentPageId }

            /** A page matches a search by its name, its folder, or the name of a module inside it. */
            fun matches(p: Page, query: String, modules: Map<String, List<Page>>): Boolean = lower(p.name).contains(query) || lower(p.folderPath).contains(query) || modules[p.id].orEmpty().any { matches(it, query, modules) }

            /** Folders and normal pages; module pages are listed under their page by [addRows]. */
            fun buildFolderTree(query: String, modules: Map<String, List<Page>>): FolderTreeNode {
                val root = FolderTreeNode("", "", 0)
                for (p in byName(pages().pages)) {
                    if (p.isModuleSubPage || (query.isNotEmpty() && !matches(p, query, modules))) continue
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
            fun nameOf(ref: TreeItemRef) = if (ref.isFolder == Toggle.ON) ref.idOrPath.substring(ref.idOrPath.lastIndexOf('/') + 1) else CoreStorage.PageRegistry.resolvePage(ref.idOrPath)!!.name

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
     * (cut with ".." when long), a close x on the right, inline renaming and horizontal scrolling.
     * On a module's page it shows a back link and the parent page's name instead.
     */
    class Tabs(val screen: ClientGuiScreen) {
        /** One tab as laid out this frame; x is before horizontal scrolling. */
        class Tab(val index: Int, val name: String, val ae2: Toggle, val tier: Voltage?, val active: Toggle, val x: Int, val w: Int)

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
            val pm = CoreStorage.getInstance().pageManager
            val active = pm.rootOf(pm.activePage)
            return Math.max(0, pm.openPages.indexOfFirst { it.id == active.id })
        }

        /** With no open pages a single placeholder tab "Page 1" is shown. */
        fun layoutTabs(): List<Tab> {
            val open = CoreStorage.getInstance().pageManager.openPages
            val activeIdx = activeIndex()
            return (0 until Math.max(1, open.size)).map { i ->
                val page = open.getOrNull(i)
                Tab(i, page?.name ?: "Page 1", if (page != null && CompatAe2.Patterns.isPageBound(page.id)) Toggle.ON else Toggle.OFF, page?.defaultVoltageTier, if (i == activeIdx) Toggle.ON else Toggle.OFF, screen.dynamicLeftMargin + i * (TAB_W + 3), TAB_W)
            }
        }

        fun updateScroll(tabs: List<Tab>) {
            maxScrollX = Math.max(0, endX(tabs) + 16 - screen.width).toDouble()
            scrollX = clamp(scrollX, 0.0, maxScrollX)
        }

        fun overBadge(tab: Tab, virtualMouseX: Double, mouseY: Double, tabY: Int) = editingPageIndex != tab.index && hit(virtualMouseX, mouseY, tab.x + 4, tabY + 3, ClientGui.TierLabel.width(tab.tier), 12)

        /** A module page whose parent is gone is cleaned up instead of being shown. */
        fun cleanUpOrphan(page: Page): Boolean {
            if (page.parentPageId.isNotEmpty() && CoreStorage.PageRegistry.resolvePage(page.parentPageId) != null) return false
            CoreStorage.getInstance().pageManager.cleanupOrphanSubpages()
            screen.rebuildWidgets()
            return true
        }

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) {
            val font = Minecraft.getInstance().font
            val tabY = screen.pageTabY
            tip = null
            val activePage = CoreStorage.getInstance().pageManager.activePage
            if (activePage.isModuleSubPage) {
                if (!cleanUpOrphan(activePage)) renderBreadcrumbBar(graphics, font, activePage, mouseX, mouseY, tabY)
                return
            }
            val tabs = layoutTabs()
            updateScroll(tabs)
            val leftMargin = screen.dynamicLeftMargin
            val hasLeftBtn = maxScrollX > 0 && scrollX > 1
            val hasRightBtn = maxScrollX > 0 && scrollX < maxScrollX - 1
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 300.0f)
            RenderSystem.disableDepthTest()
            ClientGui.Scissor.enableScissor(graphics, if (hasLeftBtn) leftMargin + NAV_W + 2 else leftMargin - 2, tabY - 2, if (hasRightBtn) screen.width - NAV_W - 2 else screen.width, tabY + TAB_HEIGHT + 4)
            graphics.pose().pushPose()
            graphics.pose().translate(-scrollX.toFloat(), 0f, 0f)
            val virtualMouseX = mouseX + scrollX
            for (tab in tabs) renderTab(graphics, font, tab, tabs.size, tabY, virtualMouseX, mouseY, partialTicks)
            val addX = endX(tabs)
            val addHover = virtualMouseX >= addX && virtualMouseX <= addX + 18 && mouseY >= tabY && mouseY <= tabY + TAB_HEIGHT
            graphics.fill(addX, tabY, addX + 18, tabY + TAB_HEIGHT, if (addHover) Theme.ROW_HOVER else Theme.BAR)
            graphics.drawCenteredString(font, "+", addX + 9, tabY + 5, if (addHover) Theme.TEXT else Theme.MUTED)
            graphics.pose().popPose()
            graphics.disableScissor()
            if (hasLeftBtn) renderNavButton(graphics, font, leftMargin, tabY, mouseX, mouseY, "«")
            if (hasRightBtn) renderNavButton(graphics, font, screen.width - NAV_W - 2, tabY, mouseX, mouseY, "»")
            graphics.pose().popPose()
        }

        fun renderTab(graphics: GuiGraphics, font: Font, tab: Tab, count: Int, tabY: Int, virtualMouseX: Double, mouseY: Int, partialTicks: Float) {
            val x = tab.x
            val w = tab.w
            val hover = hit(virtualMouseX, mouseY.toDouble(), x, tabY, w, TAB_HEIGHT)
            // Active tab: a raised panel joined to the bar below, amber along its top. Others are flat text.
            if (tab.active == Toggle.ON) {
                graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT + 2, Theme.PANEL)
                graphics.fill(x, tabY, x + 1, tabY + TAB_HEIGHT + 2, Theme.LINE)
                graphics.fill(x + w - 1, tabY, x + w, tabY + TAB_HEIGHT + 2, Theme.LINE)
                graphics.fill(x, tabY, x + w, tabY + 2, Theme.SELECTED)
            }
            else if (hover) { graphics.fill(x, tabY, x + w, tabY + TAB_HEIGHT, Theme.ROW_HOVER) }
            val box = renameBox
            if (editingPageIndex == tab.index && box != null) return ClientGuiDock.field(graphics, box, x + 2, tabY + 2, Math.max(w - 4, 70), TAB_HEIGHT - 3, virtualMouseX.toInt(), mouseY, partialTicks)
            drawTierBadge(graphics, tab.tier, x + 4, tabY + 3, ClientGui.TierLabel.width(tab.tier), if (overBadge(tab, virtualMouseX, mouseY.toDouble(), tabY)) Toggle.ON else Toggle.OFF)
            if (drawName(graphics, font, tab, x + w - (if (count > 1) 15 else 4), tabY + 5, if (tab.active == Toggle.ON || hover) Theme.TEXT else Theme.MUTED) && hover) tip = tab.name
            if (count > 1) {
                val closeX = x + w - 12
                val closeHover = hit(virtualMouseX, mouseY.toDouble(), closeX, tabY + 4, 10, 10)
                if (closeHover) Theme.hoverBox(graphics, closeX - 2, tabY + 2, 11, 12)
                graphics.drawString(font, "x", closeX + 1, tabY + 4, if (closeHover) Theme.PROBLEM else Theme.FAINT, false)
            }
        }

        fun renderNavButton(graphics: GuiGraphics, font: Font, x: Int, tabY: Int, mouseX: Int, mouseY: Int, label: String) {
            val hover = hit(mouseX.toDouble(), mouseY.toDouble(), x, tabY, NAV_W, TAB_HEIGHT)
            graphics.fill(x, tabY, x + NAV_W, tabY + TAB_HEIGHT, if (hover) Theme.ROW_HOVER else Theme.BAR)
            graphics.renderOutline(x, tabY, NAV_W, TAB_HEIGHT, if (hover) Theme.HOVER_LINE else Theme.LINE)
            graphics.drawCenteredString(font, label, x + NAV_W / 2, tabY + 5, if (hover) Theme.TEXT else Theme.MUTED)
        }

        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            val tabY = screen.pageTabY
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) {
                commitRename()
                return false
            }
            val activePage = CoreStorage.getInstance().pageManager.activePage
            if (activePage.isModuleSubPage) return cleanUpOrphan(activePage) || handleBreadcrumbClick(activePage, mouseX, button)
            val tabs = layoutTabs()
            updateScroll(tabs)
            val leftMargin = screen.dynamicLeftMargin
            if (button == 0 && maxScrollX > 0) {
                val left = scrollX > 1 && mouseX <= leftMargin + NAV_W + 2
                if (left || (scrollX < maxScrollX - 1 && mouseX >= screen.width - NAV_W - 4 && mouseX <= screen.width)) {
                    commitRename()
                    scrollX = if (left) Math.max(0.0, scrollX - 80) else Math.min(maxScrollX, scrollX + 80)
                    clickSound()
                    return true
                }
            }
            val virtualMouseX = mouseX + scrollX
            tabs.firstOrNull { virtualMouseX >= it.x && virtualMouseX <= it.x + it.w }?.let { return handleTabClick(it, button, virtualMouseX, mouseY, tabY) }
            val addX = endX(tabs)
            if (virtualMouseX >= addX && virtualMouseX <= addX + 18 && button == 0) {
                addPage()
                return true
            }
            if (maxScrollX > 0 && mouseX <= addX + 38 && (button == 0 || button == 2)) {
                commitRename()
                resetCanvasInteraction()
                isDraggingTabBar = Toggle.ON
                dragStartX = mouseX
                initialScrollX = scrollX
                return true
            }
            commitRename()
            return false
        }

        fun handleTabClick(tab: Tab, button: Int, virtualMouseX: Double, mouseY: Double, tabY: Int): Boolean {
            val index = tab.index
            val open = CoreStorage.getInstance().pageManager.openPages
            if ((open.size > 1 && button == 0 && virtualMouseX >= tab.x + tab.w - 14 && virtualMouseX <= tab.x + tab.w - 2) || button == 2) return handleCloseTabClick(index)
            val page = open.getOrNull(index)
            if (overBadge(tab, virtualMouseX, mouseY, tabY)) {
                if (page == null || (button != 0 && button != 1)) return false
                if (button == 0) { cycleTier(screen, page, Toggle.ON) }
                else {
                    performTabSwitch(index)
                    screen.dialogManager.openPageSettingsDialog(page)
                }
                clickSound()
                return true
            }
            if (button == 1 && page != null) {
                if (Screen.hasShiftDown()) {
                    screen.dialogManager.openTemplateCloneDialog(page)
                    return true
                }
                performTabSwitch(index)
                screen.dialogManager.openPageSettingsDialog(page)
                clickSound()
                return true
            }
            if (button != 0) return true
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
            val pm = CoreStorage.getInstance().pageManager
            val open = pm.openPages
            val index = open.indexOf(pm.activePage)
            return index >= 0 && open.size >= 2 && handleCloseTabClick(index)
        }

        fun handleCloseTabClick(index: Int): Boolean {
            commitRename()
            val pm = CoreStorage.getInstance().pageManager
            val target = pm.openPages.getOrNull(index) ?: return false
            if (Screen.hasShiftDown()) {
                screen.dialogManager.openDeletePagesDialog(listOf(target.id))
                return true
            }
            resetCanvasInteraction()
            pm.closeTab(target.id)
            applyView(pm.activePage)
            screen.rebuildWidgets()
            clickSound()
            return true
        }

        fun applyView(page: Page) {
            screen.setPanX(page.panX)
            screen.setPanY(page.panY)
            screen.setZoom(page.zoom)
        }

        fun resetCanvasInteraction() {
            screen.canvasHandler.stateMachine.returnToIdle()
            screen.canvasHandler.ctx.wires.cancelWireDrag()
        }

        fun performTabSwitch(index: Int): Boolean {
            resetCanvasInteraction()
            if (ClientTutorial.active == Toggle.ON && index != activeIndex()) {
                screen.dialogManager.openTutorialExitDialog(index)
                return true
            }
            val pm = CoreStorage.getInstance().pageManager
            val target = pm.openPages.getOrNull(index)
            if (target != null && target.id != pm.activePage.id) {
                screen.openPage(target.id)
                clickSound()
            }
            return true
        }

        /** A new page in the open page's folder (else Unsorted), opened in a new tab. */
        fun addPage() {
            val pm = CoreStorage.getInstance().pageManager
            val cur = pm.rootOf(pm.activePage)
            addPage(if (CoreStoragePages.isArchived(cur)) "" else cur.folderPath)
        }

        fun addPage(folder: String) {
            commitRename()
            resetCanvasInteraction()
            val pm = CoreStorage.getInstance().pageManager
            val cur = pm.activePage
            cur.panX = screen.panX
            cur.panY = screen.panY
            cur.setZoom(screen.zoom)
            pm.addPage("Page " + (pm.pages.size + 1), folder)
            applyView(pm.activePage)
            screen.rebuildWidgets()
            clickSound()
        }

        fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (isDraggingTabBar == Toggle.OFF) return false
            isDraggingTabBar = Toggle.OFF
            return true
        }

        fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
            if (isDraggingTabBar == Toggle.OFF || maxScrollX <= 0) return false
            scrollX = clamp(initialScrollX + dragStartX - mouseX, 0.0, maxScrollX)
            return true
        }

        fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
            val tabY = screen.pageTabY
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) return false
            val page = hoveredBadgePage(mouseX, mouseY)
            if (page != null) {
                cycleTier(screen, page, if (delta > 0) Toggle.ON else Toggle.OFF)
                clickSound()
                return true
            }
            if (maxScrollX <= 0) return false
            commitRename()
            scrollX = clamp(scrollX - delta * 30, 0.0, maxScrollX)
            return true
        }

        val isEditing get() = editingPageIndex >= 0 && renameBox != null

        fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (!isEditing) return false
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { commitRename() }
            else if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                editingPageIndex = -1
                renameBox = null
            }
            else { renameBox?.keyPressed(keyCode, scanCode, modifiers) }
            return true
        }

        fun charTyped(codePoint: Char, modifiers: Int) = isEditing && renameBox?.charTyped(codePoint, modifiers) == true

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
                val pm = CoreStorage.getInstance().pageManager
                val actualIndex = pm.openPages.getOrNull(pageIdx)?.let { pm.pages.indexOf(it) } ?: -1
                if (actualIndex >= 0) pm.renamePage(actualIndex, newName)
            }
            screen.rebuildWidgets()
        }

        // ---------------------------------------------------------------- module page bar
        fun renderBreadcrumbBar(graphics: GuiGraphics, font: Font, activePage: Page, mouseX: Int, mouseY: Int, tabY: Int) {
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 300.0f)
            RenderSystem.disableDepthTest()
            var curX = screen.dynamicLeftMargin
            val backLabel = text("gui.gtcalcboard.subpage.back")
            val backW = font.width(backLabel) + 10
            val backHover = hit(mouseX.toDouble(), mouseY.toDouble(), curX, tabY, backW, TAB_HEIGHT)
            graphics.fill(curX, tabY, curX + backW, tabY + TAB_HEIGHT, if (backHover) Theme.CARD_LINE else Theme.CARD)
            graphics.renderOutline(curX, tabY, backW, TAB_HEIGHT, if (backHover) Theme.HOVER_LINE else Theme.CARD_LINE)
            graphics.drawString(font, backLabel, curX + 5, tabY + 5, Theme.TEXT, false)
            curX += backW + 8
            val parentText = parentText(activePage)
            val parentW = font.width(parentText)
            val parentHover = hit(mouseX.toDouble(), mouseY.toDouble(), curX, tabY, parentW, TAB_HEIGHT)
            if (parentHover) graphics.fill(curX, tabY + 14, curX + parentW, tabY + 15, Theme.TEXT)
            graphics.drawString(font, parentText, curX, tabY + 5, if (parentHover) Theme.TEXT else Theme.MUTED, false)
            graphics.drawString(font, activePage.name, curX + parentW, tabY + 5, Theme.TEXT, false)
            graphics.pose().popPose()
        }

        fun handleBreadcrumbClick(activePage: Page, mouseX: Double, button: Int): Boolean {
            if (button != 0) return false
            // The back link and the parent's name both go back to the parent page.
            val font = Minecraft.getInstance().font
            val backX = screen.dynamicLeftMargin
            val backW = font.width(text("gui.gtcalcboard.subpage.back")) + 10
            val parentX = backX + backW + 8
            if ((mouseX < backX || mouseX > backX + backW) && (mouseX < parentX || mouseX > parentX + font.width(parentText(activePage)))) return false
            screen.returnToParentPage()
            return true
        }

        fun hoveredBadgePage(mouseX: Double, mouseY: Double): Page? {
            val tabY = screen.pageTabY
            if (mouseY < tabY || mouseY > tabY + TAB_HEIGHT + 2) return null
            val tab = layoutTabs().firstOrNull { overBadge(it, mouseX + scrollX, mouseY, tabY) } ?: return null
            return CoreStorage.getInstance().pageManager.openPages.getOrNull(tab.index)
        }

        fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int) {
            val page = hoveredBadgePage(mouseX.toDouble(), mouseY.toDouble())
            val t = tip
            if (page != null) { renderTierTooltip(graphics, font, page, mouseX, mouseY, screen) }
            else if (t != null) { ClientRenderTooltips.Board.renderTooltip(graphics, font, Component.literal(t), mouseX, mouseY) }
        }

        companion object {
            const val TAB_HEIGHT = 18
            const val NAV_W = 16
            const val TAB_W = 120
            /** As wide as the widest tier label, so the name starts at the same spot whatever the tier. */
            val tierSlot by lazy { Voltage.entries.fold(ClientGui.TierLabel.width(null)) { m, v -> Math.max(m, ClientGui.TierLabel.width(v)) } }

            /** Where the "+" button starts, right after the last tab. */
            fun endX(tabs: List<Tab>) = tabs.last().let { it.x + it.w + 3 }

            /** The name after the tier, "AE2" first when linked to a pattern, cut with ".." to fit. True if cut. */
            fun drawName(graphics: GuiGraphics, font: Font, tab: Tab, maxX: Int, y: Int, color: Int): Boolean {
                var x = tab.x + 4 + tierSlot + 4
                if (tab.ae2 == Toggle.ON) x = graphics.drawString(font, "AE2 ", x, y, Theme.INPUT, false)
                val cut = font.width(tab.name) > maxX - x
                graphics.drawString(font, if (cut) font.plainSubstrByWidth(tab.name, maxX - x - font.width("..")) + ".." else tab.name, x, y, color, false)
                return cut
            }

            fun parentText(activePage: Page) = (CoreStorage.PageRegistry.resolvePage(activePage.parentPageId)?.name ?: "").ifEmpty { "Main" } + "  >  "
        }
    }
}
