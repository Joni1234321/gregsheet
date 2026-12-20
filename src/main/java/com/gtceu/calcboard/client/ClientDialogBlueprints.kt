package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreStorageBlueprints.Bundle
import com.gtceu.calcboard.core.CoreStorageBlueprints.Codec
import com.gtceu.calcboard.core.CoreStorageBlueprints.Disk
import com.gtceu.calcboard.core.CoreStorageBlueprints.Disk.SavedBlueprintEntry
import com.gtceu.calcboard.core.CoreStorageBlueprints.FolderBundle
import com.gtceu.calcboard.core.CoreStorageBlueprints.FolderCodec
import com.gtceu.calcboard.core.CoreStorageBlueprints.Metadata
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.viewer.Viewer
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
/** The Blueprints pop-up: Files, Import and Export, for one page or a whole folder, and Backups of the board file. */
class ClientDialogBlueprints(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 440, 270) {
    enum class Tab { FILES, IMPORT, EXPORT, BACKUPS }

    companion object {
        val DATE_FORMAT = SimpleDateFormat("yyyy-MM-dd HH:mm")
        const val ROW_H = 20
        fun author(): String = Minecraft.getInstance().player!!.scoreboardName
        fun dlg(key: String, vararg args: Any?) = text("gui.gtcalcboard.dialog.$key", *args)
        fun notice(key: String, vararg args: Any?) { ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.$key", *args)) }
        fun count(n: Int, what: String) = "$n " + dlg("bp_" + what + (if (n == 1) "" else "s"))
        /** "6 cards, 23 machines": a card can stand for several machines. */
        fun counts(meta: Metadata) = count(meta.nodeCount, "card") + ", " + count(meta.getMachineCount(), "machine")

        /** Net power: EU first, then FE, then SU. A positive EU value is a drain. */
        fun drawPower(k: Kit, x: Int, y: Int, meta: Metadata) {
            val eu = Math.abs(meta.netEuPerTick) > 0.01
            val fe = Math.abs(meta.netFePerTick) > 0.01
            val su = Math.abs(meta.netSuPerTick) > 0.01
            val made = if (eu) -meta.netEuPerTick else if (fe) meta.netFePerTick else if (su) meta.netSuPerTick else 0.0
            val unit = if (eu || (!fe && !su)) "EU/t" else if (fe) "FE/t" else "SU"
            k.text(fmt("%s%,.1f %s", if (made > 0) "+" else "", made, unit), x, y, if (made > 0) Theme.POWER else if (made < 0) Theme.OUTPUT else Theme.MUTED)
        }

        /** A label and up to six item icons, with the rate in a tooltip. */
        fun drawIcons(k: Kit, label: String, stacks: List<CoreModelRecipe.Stack>, x: Int, y: Int) {
            k.text(label, x, y + 4, Theme.MUTED)
            var ix = x + 52
            if (stacks.isEmpty()) k.text(text("gui.gtcalcboard.none"), ix, y + 4, Theme.FAINT)
            for (stack in stacks) {
                k.box(ix - 1, y - 1, 18, 18, Theme.PANEL, Theme.SLOT_LINE)
                ClientRender.Ingredients.render(k.g, stack, ix, y)
                if (k.hover(ix, y, 16, 16)) k.tooltip = mutableListOf<Component>(ClientDialog.line(stack.getDisplayName(), ClientGuiFormat.formatRate(stack.amount, stack), Theme.TEXT))
                ix += 20
            }
        }

        fun copy(subject: Subject) {
            Minecraft.getInstance().keyboardHandler.clipboard = subject.code()
            notice("copy_success")
            playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.3F)
        }
    }

    /** One page or one folder: the other is null. */
    class Subject(val page: Bundle?, val folder: FolderBundle?) {
        companion object {
            fun of(page: Bundle?, folder: FolderBundle?) = if (page == null && folder == null) null else Subject(page, folder)
            fun fromFile(file: File) = Disk.loadFolderBlueprint(file).let { of(if (it == null) Disk.loadBlueprint(file) else null, it) }

            fun fromClipboard(): Subject? {
                val code = Minecraft.getInstance().keyboardHandler.clipboard
                return FolderCodec.importPackageFromString(code).let { of(if (it == null) Codec.importPackageFromString(code) else null, it) }
            }
        }

        val title: String get() = if (folder != null) folder.rootFolderName else page!!.metadata.title
        val author: String get() = if (folder != null) folder.author else page!!.metadata.author
        val description: String get() = if (folder != null) folder.description else page!!.metadata.description

        fun describe(title: String, description: String) {
            if (folder != null) {
                folder.setRootFolderName(title)
                folder.setDescription(description)
            } else {
                page!!.metadata.title = title
                page.metadata.description = description
            }
        }

        fun code() = if (folder != null) FolderCodec.exportToString(folder) else Codec.exportToString(page!!.graph, title, description, author, page.panX, page.panY, page.zoom)
        fun save() = if (folder != null) Disk.saveFolderBlueprint(title, folder) else Disk.saveBlueprint(title, page)
    }

    var tab = Tab.FILES
    val scroll = ClientDialog.Scroll()
    val searchBox: EditBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.dialog.disk_bp_search_hint"), 32)
    val titleBox: EditBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.dialog.bp_title_label"), 64)
    val descBox: EditBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.dialog.export_bp_desc_hint"), 120)
    var files: List<SavedBlueprintEntry> = listOf()
    var backups: List<File> = listOf()
    /** What the Import and Export tabs show; the import is null until there is something to import. */
    var importing: Subject? = null
    var exporting: Subject? = null
    init { searchBox.setResponder { scroll.toTop() } }

    // ---------------------------------------------------------------- opening
    fun open(t: Tab) {
        visible = Toggle.ON
        importing = null
        exporting = null
        searchBox.value = ""
        showTab(t)
    }

    /** Export, with every page of a folder; an empty path is the whole board. */
    fun openExportFolder(folderPath: String) {
        open(Tab.FILES)
        exporting = Subject(null, FolderCodec.createFolderPackage(folderPath, folderPath, "", author()))
        showTab(Tab.EXPORT)
    }

    fun showTab(t: Tab) {
        tab = t
        scroll.toTop()
        searchBox.isFocused = false
        if (t == Tab.FILES) files = Disk.listSavedBlueprints()
        if (t == Tab.BACKUPS) backups = CoreStorage.Backups.list(CoreStorage.getInstance().defaultSaveFile)
        if (t == Tab.IMPORT && importing == null) importing = Subject.fromClipboard()
        if (t == Tab.EXPORT) {
            val subject = exporting ?: Subject(Bundle(Metadata.fromGraph(parent.graph, CoreStorage.getInstance().pageManager.activePage.name, "", author()), parent.graph, parent.panX, parent.panY, parent.zoom), null).also { exporting = it }
            titleBox.value = subject.title
            titleBox.isFocused = true
            descBox.value = subject.description
            descBox.isFocused = false
        }
    }

    // ---------------------------------------------------------------- drawing
    override fun renderModal(context: ClientDialog.ModalContext) {
        fitSize(440, 270)
        super.renderModal(context)
    }

    override fun draw(k: Kit, x: Int, y: Int) {
        frame(k, x, y, dlg("blueprints_title"))
        for (t in Tab.entries) { k.tab(dlg("bp_tab_" + lower(t.name)), x + 10 + t.ordinal * 68, y + 24, 64, 16, if (t == tab) Toggle.ON else Toggle.OFF) { showTab(t) } }
        when (tab) {
            Tab.FILES -> drawFiles(k, x + 10, y + 46, w - 20)
            Tab.IMPORT -> drawImport(k, x + 10, y + 46, w - 20)
            Tab.EXPORT -> drawExport(k, x + 10, y + 46, w - 20)
            Tab.BACKUPS -> drawBackups(k, x + 10, y + 46, w - 20)
        }
        hint(k, dlg("bp_hint_" + lower(tab.name)))
    }

    /** Where the row of main buttons starts, above the hint line. */
    fun buttonY() = y() + h - 40

    fun drawFiles(k: Kit, x: Int, y: Int, w: Int) {
        val query = lower(searchBox.value.trim())
        val rows = files.filter { lower(it.metadata.title).contains(query) || lower(it.fileName).contains(query) }
        k.input(searchBox, x, y, w, 16)
        val listY = y + 20
        val listH = buttonY() - 6 - listY
        k.list(scroll, rows, x, listY, w, listH, ROW_H) { file, _, rx, ry, rw ->
            k.rightHit(rx, ry, rw, ROW_H) { openFileMenu(file) }
            k.row(rx, ry, rw, ROW_H, Toggle.OFF) { importFile(file) }
            val dateX = k.textRight(DATE_FORMAT.format(Date(file.lastModified)), rx + rw - 6, ry + 6, Theme.FAINT)
            var countX = k.textRight(counts(file.metadata), dateX - 12, ry + 6, Theme.MUTED)
            if (lower(file.fileName).endsWith(".png")) countX = k.textRight(dlg("bp_picture"), countX - 10, ry + 6, Theme.INPUT)
            k.text(k.fit(file.metadata.title, countX - rx - 14), rx + 6, ry + 6, Theme.TEXT)
        }
        if (rows.isEmpty()) k.textCenter(dlg("disk_bp_empty"), x + w / 2, listY + listH / 2 - 4, Theme.MUTED)
        val by = buttonY()
        k.button(dlg("btn_save_current_to_disk"), x, by, 150, 20, Kit.Style.PRIMARY) { showTab(Tab.EXPORT) }
        k.button(dlg("btn_open_folder"), x + w - 160, by, 80, 20) { Disk.openBlueprintsFolder() }
        k.button(dlg("btn_refresh"), x + w - 76, by, 76, 20) { showTab(Tab.FILES) }
    }

    fun openFileMenu(file: SavedBlueprintEntry) {
        openMenu { menu ->
            menu.add(dlg("bp_tab_import")) { importFile(file) }
            menu.add(dlg("btn_copy_clipboard")) { readFile(file)?.let { copy(it) } }
            menu.addDanger(text("gui.gtcalcboard.page_delete.confirm")) {
                parent.dialogManager.openConfirm(dlg("bp_delete_title"), dlg("bp_delete_desc", file.metadata.title), text("gui.gtcalcboard.page_delete.confirm")) {
                    Disk.deleteBlueprint(file.file)
                    files = Disk.listSavedBlueprints()
                    notice("blueprint_deleted", file.fileName)
                    playSound(SoundEvents.ITEM_BREAK, 1.0F)
                }
            }
        }
    }

    /** Null, with a message, if the file is not a blueprint. */
    fun readFile(file: SavedBlueprintEntry) = Subject.fromFile(file.file).also { if (it == null) notice("import_fail") }

    fun importFile(file: SavedBlueprintEntry) {
        importing = readFile(file) ?: return
        showTab(Tab.IMPORT)
    }

    /** A file dropped on the board comes in as a new page (or folder), as Import does. */
    fun importDropped(file: File) {
        importing = Subject.fromFile(file)
        if (importing == null) { notice(if (lower(file.name).endsWith(".png")) "png_no_board" else "drop_fail") }
        else {
            tab = Tab.IMPORT
            enter()
        }
    }

    fun drawImport(k: Kit, x: Int, y: Int, w: Int) {
        val by = buttonY()
        val subject = importing
        if (subject == null) {
            k.textCenter(dlg("bp_nothing_to_import"), x + w / 2, y + 50, Theme.TEXT)
            k.textCenter(dlg("bp_nothing_to_import_help"), x + w / 2, y + 64, Theme.MUTED)
            k.button(dlg("btn_paste_from_clipboard"), x + w / 2 - 70, y + 84, 140, 20, Kit.Style.PRIMARY, this::paste)
            return
        }
        val authorX = k.textRight(if (subject.author.isEmpty()) "" else dlg("bp_by", subject.author), x + w, y + 2, Theme.MUTED)
        k.text(k.fit(subject.title, authorX - x - 8), x, y + 2, Theme.TEXT)
        k.text(k.fit(subject.description, w), x, y + 14, Theme.FAINT)
        drawContents(k, subject, x, y + 28, w, by - y - 34)
        k.button(dlg("btn_paste_from_clipboard"), x, by, 124, 20, this::paste)
        if (subject.folder != null) { k.button(dlg("btn_import_folder"), x + w - 140, by, 140, 20, Kit.Style.PRIMARY, this::enter) }
        else {
            k.button(dlg("btn_import_overwrite"), x + w - 270, by, 134, 20, this::importOverPage)
            k.button(dlg("btn_import_new_page"), x + w - 130, by, 130, 20, Kit.Style.PRIMARY, this::enter)
        }
    }

    fun drawExport(k: Kit, x: Int, y: Int, w: Int) {
        k.text(dlg("bp_title_label"), x, y + 4, Theme.MUTED)
        k.input(titleBox, x + 76, y, w - 76, 16)
        k.text(dlg("bp_desc_label"), x, y + 24, Theme.MUTED)
        k.input(descBox, x + 76, y + 20, w - 76, 16)
        val by = buttonY()
        drawContents(k, exporting!!, x, y + 42, w, by - y - 48)
        k.button(dlg("btn_save_to_disk"), x, by, 130, 20, this::exportToFile)
        k.button(dlg("btn_copy_clipboard"), x + w - 130, by, 130, 20, Kit.Style.PRIMARY, this::enter)
    }

    /** What is in the blueprint: the list of pages of a folder, or the size, power and main items of one page. */
    fun drawContents(k: Kit, subject: Subject, x: Int, y: Int, w: Int, h: Int) {
        if (subject.folder != null) {
            k.list(scroll, subject.folder.pages, x, y, w, h, ROW_H) { page, _, rx, ry, rw ->
                k.row(rx, ry, rw, ROW_H, Toggle.OFF, null)
                if (!page.icon.isEmpty) k.g.renderItem(page.icon, rx + 5, ry + 2)
                val cardsX = k.textRight(count(page.graph.nodes.size, "card"), rx + rw - 6, ry + 6, Theme.MUTED)
                val end = k.text(k.fit(page.name, cardsX - rx - 34), rx + 26, ry + 6, Theme.TEXT)
                k.text(k.fit(page.relativeFolderPath, cardsX - end - 16), end + 8, ry + 6, Theme.FAINT)
            }
            return
        }
        val meta = subject.page!!.metadata
        k.box(x, y, w, h, Theme.SLOT, Theme.SLOT_LINE)
        k.text(counts(meta) + ", " + count(meta.connectionCount, "wire"), x + 8, y + 8, Theme.TEXT)
        drawPower(k, x + 8, y + 21, meta)
        drawIcons(k, dlg("bp_inputs"), meta.getPrimaryInputs(), x + 8, y + 36)
        drawIcons(k, dlg("bp_outputs"), meta.getPrimaryOutputs(), x + 8, y + 58)
    }

    fun drawBackups(k: Kit, x: Int, y: Int, w: Int) {
        val listH = buttonY() - 6 - y
        k.list(scroll, backups, x, y, w, listH, ROW_H) { file, _, rx, ry, rw ->
            k.rightHit(rx, ry, rw, ROW_H) { openMenu { menu -> menu.add(dlg("btn_open_folder")) { Util.getPlatform().openFile(file.parentFile) } } }
            k.row(rx, ry, rw, ROW_H, Toggle.OFF) { parent.dialogManager.openConfirm(dlg("backup_load_title"), dlg("backup_load_desc"), dlg("backup_load")) { restore(file) } }
            val sizeX = k.textRight(fmt("%.0f KB", Math.ceil(file.length() / 1024.0)), rx + rw - 6, ry + 6, Theme.FAINT)
            if (CoreStorage.Backups.pages(file) >= 0) k.textRight(count(CoreStorage.Backups.pages(file), "page"), sizeX - 12, ry + 6, Theme.MUTED)
            k.text(CoreStorage.Backups.`when`(file), rx + 6, ry + 6, Theme.TEXT)
        }
        if (backups.isEmpty()) k.textCenter(dlg("backup_empty"), x + w / 2, y + listH / 2 - 4, Theme.MUTED)
    }

    /** Loads a backup in place of the board (backing the board up first) and reopens the screen on it. */
    fun restore(backup: File) {
        try { CoreStorage.getInstance().restoreBackup(backup) } catch (e: Exception) {
            notice("backup_load_fail")
            return
        }
        ClientGui.Prefs.applyPreferencesTo(CoreStorage.getInstance())
        notice("backup_loaded", CoreStorage.Backups.`when`(backup))
        ClientGuiScreen.openScreen(parent)
    }

    // ---------------------------------------------------------------- actions
    override fun enter() {
        val subject = importing
        if (tab == Tab.IMPORT && subject != null) {
            if (subject.folder != null) importFolder(subject, subject.folder)
            else importAsPage(subject, subject.page!!)
        } else if (tab == Tab.EXPORT) {
            applyTitle()
            copy(exporting!!)
            close()
        }
    }

    fun paste() {
        val copied = Subject.fromClipboard()
        if (copied == null) notice("import_fail")
        else importing = copied
    }

    fun applyTitle() {
        val subject = exporting!!
        subject.describe(titleBox.value.trim().ifEmpty { subject.title }, descBox.value.trim())
    }

    fun exportToFile() {
        applyTitle()
        val saved = exporting!!.save()
        if (saved == null) {
            notice("disk_save_fail")
            return
        }
        notice("disk_save_success", saved.name)
        playSound(SoundEvents.PLAYER_LEVELUP, 1.2F)
        close()
    }

    fun importFolder(subject: Subject, folder: FolderBundle) {
        val first = FolderCodec.importFolderToBoardManager(folder, "")
        if (first >= 0) {
            CoreStorage.getInstance().pageManager.switchPage(first)
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.folder_import_success", subject.title, folder.pages.size))
            parent.rebuildWidgets()
        }
        close()
    }

    fun importAsPage(subject: Subject, pkg: Bundle) {
        val page = CoreStoragePages.Page(subject.title)
        page.graph.copyFrom(pkg.graph)
        page.panX = pkg.panX
        page.panY = pkg.panY
        page.setZoom(pkg.zoom)
        val pages = CoreStorage.getInstance().pageManager
        pages.addPage(page)
        pages.switchPage(pages.pages.size - 1)
        imported(pkg)
    }

    fun importOverPage() {
        val pkg = importing!!.page!!
        parent.graph.copyFrom(pkg.graph)
        imported(pkg)
    }

    fun imported(pkg: Bundle) {
        parent.setPanX(pkg.panX)
        parent.setPanY(pkg.panY)
        parent.setZoom(pkg.zoom)
        parent.rebuildWidgets()
        parent.markSummaryDirty()
        notice("import_success", pkg.graph.nodes.size)
        playSound(SoundEvents.PLAYER_LEVELUP, 1.1F)
        close()
    }

    /** Makes a new page from a recipe, set up like the base machine of a page. */
    class TemplateClone(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 380, 270) {
        val recipeSearchBox: EditBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.template_clone.search_hint"), 64)
        val folderBox: EditBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.template_clone.folder_hint"), 64)
        val pageNameBox: EditBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.template_clone.name_hint"), 64)
        lateinit var template: CoreCatalog.Template
        var selectedRecipe: CoreModelRecipe.Searchable? = null
        val searchResults = ArrayList<CoreModelRecipe.Searchable>()
        val scroll = ClientDialog.Scroll()
        init { recipeSearchBox.setResponder { updateRecipeSearch() } }

        /** Opens with the hardware of the page's base machine (or its first machine) as the template. */
        fun open(page: CoreStoragePages.Page?) {
            val basePage = page ?: CoreStorage.getInstance().pageManager.activePage
            template = (basePage.graph.findBaseNode() ?: basePage.graph.nodes.firstOrNull())?.let { CoreCatalog.Template.fromNode(it) } ?: CoreCatalog.Template(null, "Standard", null, null, null, 1, null, Build.SINGLEBLOCK)
            visible = Toggle.ON
            selectedRecipe = null
            scroll.toTop()
            recipeSearchBox.value = ""
            recipeSearchBox.isFocused = true
            folderBox.value = basePage.folderPath
            folderBox.isFocused = false
            pageNameBox.value = ""
            pageNameBox.isFocused = false
        }

        /** Up to 100 recipes whose name, category or mod contains the search text. */
        fun updateRecipeSearch() {
            searchResults.clear()
            scroll.toTop()
            val query = lower(recipeSearchBox.value.trim())
            ClientSearch.Cache.globalRecipes.asSequence().filter { query.isEmpty() || lower(it.displayName).contains(query) || lower(it.categoryName).contains(query) || lower(it.modId.orEmpty()).contains(query) }.take(100).toCollection(searchResults)
        }

        fun canCreate() = selectedRecipe != null && pageNameBox.value.trim().isNotEmpty()

        fun select(recipe: CoreModelRecipe.Searchable) {
            selectedRecipe = recipe
            if (pageNameBox.value.trim().isEmpty()) pageNameBox.value = recipe.displayName + " Line"
        }

        override fun closesOnOutsideClick() = true

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, text("gui.gtcalcboard.template_clone.title"))
            k.box(x + 14, y + 24, w - 28, 22, Theme.CARD, Theme.CARD_LINE)
            k.text(k.fit(template.displayName + " (" + template.hardwareSummary + ")", w - 40), x + 20, y + 31, Theme.TEXT)
            k.input(recipeSearchBox, x + 14, y + 52, w - 28, 16)
            k.list(scroll, searchResults, x + 14, y + 72, w - 28, 112, 20) { r, _, rx, ry, rw ->
                k.row(rx, ry, rw, 20, if (r === selectedRecipe) Toggle.ON else Toggle.OFF) { select(r) }
                r.outputIds?.firstOrNull()?.let { item(it) }?.let { k.g.renderItem(ItemStack(it), rx + 5, ry + 2) }
                val catX = k.textRight(r.categoryName, rx + rw - 6, ry + 6, Theme.FAINT)
                k.text(k.fit(r.displayName, catX - rx - 34), rx + 26, ry + 6, if (r === selectedRecipe) Theme.SELECTED else Theme.TEXT)
            }
            if (searchResults.isEmpty()) k.textCenter(text("gui.gtcalcboard.template_clone.no_recipes"), x + w / 2, y + 124, Theme.MUTED)
            val half = (w - 36) / 2
            val rightX = x + 22 + half
            k.text(text("gui.gtcalcboard.template_clone.folder_label"), x + 14, y + 192, Theme.MUTED)
            k.text(text("gui.gtcalcboard.template_clone.name_label"), rightX, y + 192, Theme.MUTED)
            k.input(folderBox, x + 14, y + 204, half, 16)
            k.input(pageNameBox, rightX, y + 204, half, 16)
            k.button(text("gui.gtcalcboard.cancel"), x + w - 204, y + h - 30, 90, 20, this::close)
            k.button(text("gui.gtcalcboard.template_clone.create_btn"), x + w - 108, y + h - 30, 94, 20, Kit.Style.PRIMARY, if (canCreate()) Runnable { performCreatePage() } else null)
        }

        override fun enter() { if (canCreate()) performCreatePage() }

        fun performCreatePage() {
            val pageName = pageNameBox.value.trim()
            val pages = CoreStorage.getInstance().pageManager
            val cur = pages.activePage
            cur.panX = parent.panX
            cur.panY = parent.panY
            cur.setZoom(parent.zoom)
            val newPage = pages.addPage(pageName, folderBox.value.trim())
            val templateNode = Viewer.getActiveAdapter().convertToNode(selectedRecipe!!.recipe)
            if (templateNode != null) {
                newPage.graph.addNode(template.applyToRecipe(templateNode, 40.0, 40.0))
                parent.setPanX(newPage.panX)
                parent.setPanY(newPage.panY)
                parent.setZoom(newPage.zoom)
                ClientGuiScreen.lastPanX = newPage.panX
                ClientGuiScreen.lastPanY = newPage.panY
                ClientGuiScreen.lastZoom = newPage.zoom
            }
            parent.rebuildWidgets()
            playSound(SoundEvents.PLAYER_LEVELUP, 1.2F)
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.template_cloned", pageName))
            close()
        }
    }
}
