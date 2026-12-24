package com.gregsheet.client
import com.gregsheet.GregsheetMod
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import java.io.File
import java.util.function.Consumer
import kotlin.reflect.KMutableProperty0
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.resources.language.I18n
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
/** The smaller tool pop-ups: the Auto Connect filter and Backups. */
class ClientDialogTools {
    /** What auto-connect would wire, by resource, so common ones (water, steam...) can be left out. */
    class AutoConnect(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 360, 280) {
        class ResourceEntry(val stack: Stack) {
            var wires = 0
            var selected = ON
        }

        var entries: List<ResourceEntry> = listOf()
        val scroll = ClientDialog.Scroll()

        fun open() {
            val candidates = scanCandidates(parent.graph)
            if (candidates.isEmpty()) {
                notice("gui.gregsheet.dialog.auto_connect.no_connections")
                return
            }
            entries = candidates
            scroll.toTop()
            visible = ON
        }

        val selectedWireCount get() = entries.filter { it.selected == ON }.sumOf { it.wires }
        fun selectAll(selected: Toggle) { for (e in entries) e.selected = selected }

        override fun renderModal(context: ClientDialog.ModalContext) {
            fitSize(360, 280)
            super.renderModal(context)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr("dialog.auto_connect.title"))
            k.text(tr("dialog.auto_connect.desc"), x + 10, y + 30, Theme.MUTED)
            k.button(tr("dialog.auto_connect.select_all"), x + w - 170, y + 26, 74, 16) { selectAll(ON) }
            k.button(tr("dialog.auto_connect.deselect_all"), x + w - 92, y + 26, 82, 16) { selectAll(OFF) }
            k.list(scroll, entries, x + 10, y + 46, w - 20, h - 80, ROW_H) { entry, _, rx, ry, rw ->
                k.row(rx, ry, rw, ROW_H, OFF, null)
                k.checkbox("", rx, ry, rw, ROW_H, entry.selected) { entry.selected = entry.selected.other() }
                ClientRender.Ingredients.render(k.g, entry.stack, rx + 22, ry + 2)
                val wiresX = k.textRight(tr("dialog.auto_connect.wire_count", entry.wires), rx + rw - 6, ry + 6,
                    if (entry.selected == ON) Theme.MUTED else Theme.FAINT)
                k.text(k.fit(entry.stack.displayName, wiresX - rx - 50), rx + 42, ry + 6, if (entry.selected == ON) Theme.TEXT else Theme.FAINT)
            }
            val wires = selectedWireCount
            k.button(tr("cancel"), x + 10, y + h - 28, 80, 20, ::close)
            k.button(tr("dialog.auto_connect.connect_count", wires), x + 96, y + h - 28, w - 106, 20, Kit.Style.PRIMARY,
                if (wires > 0) Runnable { executeConnect() } else null)
        }

        override fun closesOnOutsideClick() = true
        override fun enter() { if (selectedWireCount > 0) executeConnect() }

        fun executeConnect() {
            val allowedIds = entries.filter { it.selected == ON }.mapNotNullTo(HashSet()) { it.stack.id }
            close()
            ClientGuiActions.Toolbar.performAutoConnectWithFilter(parent, allowedIds)
        }

        companion object {
            const val ROW_H = 20

            fun scanCandidates(graph: CoreModelGraph): List<ResourceEntry> {
                val byId = LinkedHashMap<ResourceLocation, ResourceEntry>()
                val index = ClientGuiActions.Toolbar.AutoConnectGraphIndex(graph)
                for (from in graph.nodes) {
                    for ((outIdx, out) in from.outputs.withIndex()) {
                        val fromFeedsJunction = !from.isJunction && index.isOutputFeedingJunction(graph, from.id, outIdx, null)
                        for (to in graph.nodes) {
                            if (from === to || (fromFeedsJunction && !to.isJunction)) continue
                            for ((inIdx, input) in to.inputs.withIndex()) {
                                if (!ClientGuiActions.Toolbar.canConnectPort(graph, index, from, out, to, inIdx, input)
                                    || index.isPortConnected(graph, from.id, outIdx, to.id, inIdx)) {
                                    continue
                                }
                                if (!from.isJunction && !to.isJunction) {
                                    val feedingJunction = index.findFeedingJunction(graph, to.id, inIdx)
                                    if (feedingJunction != null && index.isPortConnected(graph, from.id, outIdx, feedingJunction.id, 0)) continue
                                }
                                val key = out.id ?: input.id
                                if (key != null) byId.getOrPut(key) { ResourceEntry(out.copy()) }.wires++
                            }
                        }
                    }
                }
                return byId.values.sortedWith(compareBy<ResourceEntry> { -it.wires }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.stack.displayName })
            }
        }
    }

    /** The copies made of the board file, newest first: a click loads one in place of the board. */
    class Backups(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 340, 250) {
        val scroll = ClientDialog.Scroll()
        var files: List<File> = listOf()

        fun open() {
            visible = ON
            scroll.toTop()
            files = CoreStorage.Backups.list(CoreStorage.defaultSaveFile)
        }

        override fun closesOnOutsideClick() = true

        override fun renderModal(context: ClientDialog.ModalContext) {
            fitSize(340, 250)
            super.renderModal(context)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr("backups.title"))
            k.list(scroll, files, x + 10, y + 24, w - 20, h - 44, 20) { file, _, rx, ry, rw ->
                k.rightHit(rx, ry, rw, 20) { openMenu { menu -> menu.add(tr("backups.open_folder")) { Util.getPlatform().openFile(file.parentFile) } } }
                k.row(rx, ry, rw, 20, OFF) {
                    parent.dialogManager.openConfirm(tr("backups.load_title"), tr("backups.load_desc"), tr("backups.load")) { restore(file) }
                }
                val sizeX = k.textRight(fmt("%.0f KB", Math.ceil(file.length() / 1024.0)), rx + rw - 6, ry + 6, Theme.FAINT)
                val pages = CoreStorage.Backups.pages(file)
                if (pages >= 0) k.textRight(tr(if (pages == 1) "backups.page" else "backups.pages", pages), sizeX - 12, ry + 6, Theme.MUTED)
                k.text(CoreStorage.Backups.`when`(file), rx + 6, ry + 6, Theme.TEXT)
            }
            if (files.isEmpty()) k.textCenter(tr("backups.empty"), x + w / 2, y + h / 2 - 4, Theme.MUTED)
            hint(k, tr("backups.hint"))
        }

        /** Loads a backup in place of the board (backing the board up first) and reopens the screen on it. */
        fun restore(backup: File) {
            try { CoreStorage.restoreBackup(backup) } catch (e: Exception) {
                notice("message.gregsheet.backup_load_fail")
                return
            }
            ClientGui.Prefs.applyPreferences()
            notice("message.gregsheet.backup_loaded", CoreStorage.Backups.`when`(backup))
            ClientGuiScreen.openScreen(parent)
        }
    }
}
