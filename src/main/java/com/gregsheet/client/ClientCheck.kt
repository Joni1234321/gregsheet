package com.gregsheet.client
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.viewer.ViewerEmi
import com.mojang.blaze3d.platform.NativeImage
import java.nio.file.*
import java.util.UUID
import java.util.concurrent.*
import java.util.function.Supplier
import net.minecraft.client.Minecraft
import net.minecraft.client.Screenshot
import net.minecraft.client.gui.screens.Screen
import net.minecraft.nbt.*
import org.lwjgl.glfw.GLFW
/**
 * Checks run inside the game by dev/check.ps1, from the agent's thread: each one sets up a board, takes pictures of the game window and reports what it finds.
 * Test boards go on a temporary page that is removed afterwards, and the screen and page the user had come back, so their own pages are never touched.
 */
object ClientCheck {
    /** Card width, so the checks space their cards as wide as they are drawn. */
    val W = CoreModelNode.DEFAULT_CARD_WIDTH.toDouble()

    fun run(name: String, out: Path): String {
        Files.createDirectories(out)
        return when (name) {
            "screenshot" -> "OK: " + picture(out, "screen")
            "shared" -> shared(out)
            "module" -> module(out)
            "modulemain" -> modulemain(out)
            "inputrate" -> inputrate(out)
            "fuels" -> fuels(out)
            "moduleinside" -> moduleInside(out)
            "modulenested" -> moduleNested(out)
            "wires" -> wires(out)
            "power" -> power(out)
            "notes" -> notes(out)
            "notefolders" -> noteFolders(out)
            "chart" -> chart(out)
            "reasons" -> reasons(out)
            "buildtier" -> buildTier(out)
            "drag" -> drag(out)
            "routing" -> routing(out)
            "tasks" -> tasks(out)
            "typing" -> typing(out)
            "backups" -> backups(out)
            "tiles" -> tiles(out)
            "nonrecipe" -> nonrecipe(out)
            "slow" -> slow(out)
            "export" -> export(out)
            "gregtech" -> gregtech(out)
            "recipes" -> recipes(out)
            "search" -> search(out)
            "machine" -> machine(out)
            "families" -> families(out)
            "generic" -> generic(out)
            "products" -> products(out)
            "switch" -> switch(out)
            "multiblock" -> multiblock(out)
            "oreroutes" -> oreRoutes(out)
            "poweroptions" -> powerOptions(out)
            "veins" -> veins(out)
            "templates" -> templates(out)
            "pins" -> pins(out)
            else -> "FAILED: no check called '$name'. Checks: screenshot, shared, module, moduleinside, modulenested, wires, power, reasons, buildtier, drag, routing, tasks, typing, backups, tiles, nonrecipe, slow, export, gregtech, recipes, search, machine, multiblock, oreroutes, poweroptions, templates, pins"
        }
    }

    /** The game's own mouse and key events: the wheel, panning, another page and back, and typing into every kind of pop-up text box. */
    fun typing(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val source = supplyTile(g, mac.inputs[0], Supply.FIXED_RATE, -300.0, 0.0)
        val report = StringBuilder()
        val pages = CoreStorage.pageManager
        val other = CoreStoragePages.Page(UUID.randomUUID().toString(), "Check: typing, other page (temporary)", CoreModelGraph())
        val file = ClientNotebook.Shelf.write(null, "Check typing", "Start")
        try {
            return onTempPage("Check: typing", g, report, { it.actionHandler.fitToView() }, {}) { board, pictures ->
                val at = { x: Double, y: Double -> board.viewportTransform.let { v -> v.toGameX(x) to v.toGameY(y) } }
                val press = { x: Double, y: Double, button: Int -> at(x, y).let { (gx, gy) -> board.mouseClicked(gx, gy, button) } }
                val release = { x: Double, y: Double, button: Int -> at(x, y).let { (gx, gy) -> board.mouseReleased(gx, gy, button) } }
                val type = { s: String -> s.forEach { if (it == '\n') board.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0) else board.charTyped(it, 0) } }
                // Puts the text in the box that has the keyboard in place of what is there
                val retype = { s: String ->
                    board.keyPressed(GLFW.GLFW_KEY_END, 0, 0)
                    repeat(20) { board.keyPressed(GLFW.GLFW_KEY_BACKSPACE, 0, 0) }
                    type(s)
                }
                val step = { action: () -> Unit ->
                    onGame(action)
                    Thread.sleep(250)
                }
                val view = { listOf(board.panX, board.panY, board.zoom) }
                val mx = board.width / 2.0
                val my = board.height - 80.0
                step {
                    val before = board.toCanvasX(mx) to board.zoom
                    at(mx, my).let { (gx, gy) -> board.mouseScrolled(gx, gy, -1.0) }
                    report.append("Wheel zooms: ${board.zoom < before.second}, round the mouse: ${Math.abs(board.toCanvasX(mx) - before.first) < 0.01} (expected true, true)\n")
                    val (x, y) = board.panX to board.panY
                    press(mx, my, 1)
                    at(mx + 30, my - 20).let { (gx, gy) -> board.mouseDragged(gx, gy, 1, 30.0, -20.0) }
                    release(mx + 30, my - 20, 1)
                    report.append("Right drag pans by ${Math.round(board.panX - x)}, ${Math.round(board.panY - y)} (expected 30, -20)\n")
                }
                step {
                    val mine = pages.activePage.id
                    val left = view()
                    pages.addPage(other)
                    val fresh = view()
                    board.setView(7.0, 8.0)
                    board.openPage(mine)
                    val back = view() == left
                    board.openPage(other.id)
                    report.append("New page starts at ${fresh.take(2)} (expected 40, 40), back as left: $back, the other too: ${view().take(2) == listOf(7.0, 8.0)} (expected true, true)\n")
                    board.openPage(mine)
                }
                // The Pages tab: New Page with no folder picked, its name typed in the row, then the search.
                val tab = board.pageBrowserDrawer
                val folder = pages.activePage.folderPath
                step { board.dock.show(ClientGuiDock.Tab.PAGES) }
                pointTo(board, 60.0, tab.listTop() + 10.0)
                Thread.sleep(300)
                pictures.add(picture(out, "pages"))
                step { press(tab.x + 6.0 + tab.searchW() + 11, tab.top + 12.0, 0) }
                step { type("Check: new (temporary)") }
                pictures.add(picture(out, "pages-new"))
                step {
                    type("\n")
                    report.append("New page: ${pages.activePage.name}, in $folder: ${pages.activePage.folderPath == folder} (expected Check: new (temporary), true)\n")
                    press(tab.x + 20.0, tab.top + 12.0, 0)
                    type("check: new")
                }
                pictures.add(picture(out, "pages-search"))
                step {
                    report.append("Search shows ${tab.visibleRows().mapNotNull { it.page?.name }} (expected only the new page)\n")
                    tab.searchBox.value = ""
                    tab.clearSearchFocus()
                    board.openPage(pages.pages.first { it.graph === g }.id)
                    board.dock.show(ClientGuiDock.Tab.OVERVIEW)
                }
                step { board.dialogManager.openSlotRateDialog(Port(mac, Side.OUTPUT, 0)) }
                step { retype("2/s") }
                pictures.add(picture(out, "rate"))
                step { type("\n") }
                report.append("Rate typed: ${fmt("%.3f", mac.getOutputSlotRate(0, RateBasis.NOMINAL))}/s, closed: ${!board.dialogManager.isAnyModalOpen} (expected 2.000/s, true)\n")
                step { board.dialogManager.openJunctionSupplyDialog(source) }
                step { board.dialogManager.junctionSupplyDialog!!.rateEditBox.let { press(it.x + 5.0, it.y + 4.0, 0) } }
                step { retype("0.9/s") }
                pictures.add(picture(out, "junction"))
                step { type("\n") }
                report.append("Source typed: ${fmt("%.3f", source.externalSupplyRate)}/s, closed: ${!board.dialogManager.isAnyModalOpen} (expected 0.900/s, true)\n")
                val ores = board.dialogManager.swapOreDialog!!
                step {
                    val real = ClientSearch.Cache.globalRecipes.first { it.recipeId?.namespace == "gtceu" && it.recipeId.path.contains("macerate_raw_iron") }
                    val grinder = ClientSearchDialog.Spawner.convertRecipeToNode(real.recipe)!!
                    board.graph.addNode(grinder)
                    board.dialogManager.openSwapOreDialog(CoreSolverOres.OreSlot(grinder, 0), null)
                }
                Thread.sleep(500)
                step { type("gold") }
                pictures.add(picture(out, "ores"))
                report.append("Ores found: ${ores.results.map { it.name }} of ${ores.ores.size} (expected only gold)\n")
                step { board.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0) }
                step {
                    ClientDialogTasks.make(board, mac.machineDisplayName, CoreTasks.cards(listOf(mac)))
                }
                val task = CoreTasks.tasks.last()
                step { board.dialogManager.tasksDialog!!.notes!!.let { press(it.x + 10.0, it.y + 10.0, 0) } }
                step { type("Hi k\nthere") }
                pictures.add(picture(out, "task"))
                step { board.dialogManager.tasksDialog!!.let { press(it.notes!!.x + 10.0, it.y() + it.h - 30.0, 0) } }
                report.append("Task notes: \"${task.notes.replace("\n", " / ")}\" (expected \"Hi k / there\")\n")
                step { board.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0) }
                report.append("Esc goes to the task board: ${board.dialogManager.tasksDialog!!.shown == null && board.dialogManager.isAnyModalOpen} (expected true)\n")
                step { board.dialogManager.tasksDialog!!.close() }
                val notes = board.dialogManager.notesDialog!!
                step { board.dialogManager.openNotes(ClientNotebook.Shelf.keyOf(file)) }
                step { notes.edit() }
                step { notes.text!!.let { press(it.x + it.width - 20.0, it.y + 8.0, 0) } }
                step { type(" now\nn") }
                pictures.add(picture(out, "note"))
                step { board.keyPressed(GLFW.GLFW_KEY_S, 0, GLFW.GLFW_MOD_CONTROL) }
                report.append("Note saved: \"${Files.readString(file).trim().replace("\n", " / ")}\", still open: ${notes.isVisible} (expected Start now / n, true)\n")
                step { board.keyPressed(GLFW.GLFW_KEY_N, 0, 0) }
                report.append("N closes Notes: ${!notes.isVisible} (expected true)\n")
            }
        } finally {
            onGame {
                CoreTasks.tasks.filter { task -> task.things.any { mac.id in it.nodeIds } }.forEach(CoreTasks::delete)
                pages.pages.filter { it === other || it.name == "Check: new (temporary)" }.forEach(pages::removePage)
            }
            Files.deleteIfExists(file)
        }
    }

    /** The two start rows of an empty page (a click on the second opens the tutorial list), then the Backups pop-up. */
    fun backups(out: Path): String {
        val report = StringBuilder()
        return onTempPage("Check: backups", CoreModelGraph(), report, {}, {}) { board, pictures ->
            pictures.add(picture(out, "empty-page"))
            onGame {
                board.emptyStartClicked(Mouse((board.canvasLeft + board.width) / 2.0, board.height / 2 + ClientRender.Hud.EMPTY_ROW_H + 5.0))
                report.append("Tutorial row opens the tutorial list: ${board.dialogManager.tutorialLauncherDialog.isVisible} (expected true)\n")
                board.dialogManager.closeAllDialogs()
                board.dialogManager.openBackups()
                report.append("Backups listed: ${board.dialogManager.backupsDialog!!.files.size}\n")
            }
            Thread.sleep(500)
            pictures.add(picture(out, "backups"))
            onGame { board.dialogManager.closeAllDialogs() }
        }
    }

    /** Two LV Assemblers share a machine next to a Macerator: pictures before and on tag hover, and the Overview count. */
    fun shared(out: Path): String {
        val g = CoreModelGraph()
        val a = machine(g, "gtceu:lv_assembler", "Circuit Board", 0.2, 0.0, 0.0, "gtceu:copper_plate", "gtceu:resistor")
        val b = machine(g, "gtceu:lv_assembler", "Vacuum Tube", 0.3, 0.0, 140.0, "gtceu:glass_tube", "gtceu:vacuum_tube")
        machine(g, "gtceu:lv_macerator", "Iron Dust", 0.4, W + 100, 60.0, "minecraft:iron_ingot", "gtceu:iron_dust")
        val report = StringBuilder()
        return onTempPage("Check: shared machine", g, report, { board ->
            board.selectNode(a.id, Toggle.OFF)
            board.selectNode(b.id, Toggle.ON)
            board.actionHandler.shareSelection()
            board.clearSelection()
            board.actionHandler.fitToView()
        }, {
            report.append("Shared: A ${g.isShared(a)}, B ${g.isShared(b)}\n")
            report.append("Tags: ${ClientRenderCard.sharedTagText(g, a)} / ${ClientRenderCard.sharedTagText(g, b)}\n")
            val summary = CoreSolverSummary.computeSummaryPreservingEfficiencies(g)
            report.append("Machines to build: ${summary.totalMachineCount} ${summary.machineBreakdown} (expected 2: one shared Assembler, one Macerator)\n")
        }) { board, pictures ->
            pictures.add(picture(out, "shared"))
            pointAt(board, a.posX + 20, a.posY + a.displayHeight + 5)
            Thread.sleep(500)
            pictures.add(picture(out, "shared-hover"))
            // A click on another card's count finishes the first one.
            onGame {
                val mac = g.nodes.first { it !== a && it !== b }
                fun clickCount(node: CoreModelNode) = board.findWidgetForNode(node)!!.layoutBounds.countBoxBounds.let {
                    val x = board.viewportTransform.toGameX(board.toScreenX(it.x + it.width / 2.0))
                    val y = board.viewportTransform.toGameY(board.toScreenY(it.y + it.height / 2.0))
                    board.mouseClicked(x, y, 0)
                    board.mouseReleased(x, y, 0)
                }
                fun open() = board.nodeWidgets.count { it.isAnyEditorActive }
                clickCount(a)
                board.keyPressed(GLFW.GLFW_KEY_END, 0, 0)
                board.charTyped('5', 0)
                clickCount(mac)
                report.append("Counts open after clicking a second one: ${open()} (expected 1), the first is now ${a.machineCount} (expected 0.25)\n")
                board.mouseClicked(board.viewportTransform.toGameX(board.canvasLeft + 5.0), board.viewportTransform.toGameY(board.height / 2.0), 0)
                board.mouseReleased(board.viewportTransform.toGameX(board.canvasLeft + 5.0), board.viewportTransform.toGameY(board.height / 2.0), 0)
                report.append("After a click on empty board: ${open()} (expected 0)\n")
            }
        }
    }

    /** Two Macerators and an Ore Washer in a module at ×0.26: its list of machines, a hovered row, and a click on it. */
    fun moduleInside(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine(g, "gtceu:mv_ore_washer", "Purified Iron", 1.0, W + 100, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        g.addConnection(mac.id, 0, wash.id, 0)
        val after = machine(g, "gtceu:lv_centrifuge", "After the module", 5.0, 2 * W + 200, 0.0, "gtceu:purified_iron_ore", "gtceu:iron_dust")
        g.addConnection(wash.id, 0, after.id, 0)
        val report = StringBuilder()
        return onTempPage("Check: machines inside", g, report, { board ->
            for (n in listOf(mac, wash)) { board.selectNode(n.id, Toggle.ON) }
            board.toolbarWidget.actionHandler.performGroupIntoModule()
            g.nodes.first { it.isModule }.machineCount = 0.26
            board.markSummaryDirty()
            board.clearSelection()
            board.actionHandler.fitToView()
        }, { report.append("Inside: ${CoreSolverModules.inside(g.nodes.first { it.isModule }).map { it.name to it.count }} (expected 2 Macerators, 1 Ore Washer)\n")
            report.append("Overview: ${CoreSolverSummary.computeSummary(g).machineBreakdown} (expected 1 of each: 0.52 and 0.26 rounded up)\n")
        }) {
            board, pictures ->
            pictures.add(picture(out, "inside"))
            val row = board.findWidgetForNode(g.nodes.first { it.isModule })!!.layoutBounds.insideBounds[0]
            pointAt(board, row.x + 80.0, row.y + 6.0)
            Thread.sleep(500)
            pictures.add(picture(out, "inside-hover"))
            // The number at the row's end: 1 Macerator, and the page balanced around it.
            onGame { board.findWidgetForNode(g.nodes.first { it.isModule })!!.mouseClicked(Mouse(row.x + row.width - 10.0, row.y + 6.0)) }
            Thread.sleep(400)
            pictures.add(picture(out, "inside-count"))
            onGame {
                val module = g.nodes.first { it.isModule }
                board.dialogManager.insideCountDialog!!.enter()
                report.append("1 Macerator: card ×${module.machineCount}, ${after.name} ×${after.machineCount} (expected 0.5 and 1)\n")
                board.actionHandler.undo()
                report.append("Undone: card ×${module.machineCount}, ${after.name} ×${after.machineCount} (expected 0.26 and 5)\n")
            }
            onGame { board.findWidgetForNode(g.nodes.first { it.isModule })!!.mouseClicked(Mouse(row.x + 80.0, row.y + 6.0)) }
            Thread.sleep(500)
            pictures.add(picture(out, "inside-clicked"))
            onGame { report.append("Selected on the module's page: ${board.selectionModel.selectedNodeIds == setOf(mac.id)} (expected true)\n") }
        }
    }

    /** A module of two Macerators and an Ore Washer, ×3, in a module with a Centrifuge, ×0.5: the list with both, and a click on the inner Macerators. */
    fun moduleNested(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine(g, "gtceu:mv_ore_washer", "Purified Iron", 1.0, W + 100, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        val spin = machine(g, "gtceu:lv_centrifuge", "Iron Dust", 4.0, 2 * W + 200, 0.0, "gtceu:purified_iron_ore", "gtceu:iron_dust")
        g.addConnection(mac.id, 0, wash.id, 0)
        g.addConnection(wash.id, 0, spin.id, 0)
        val report = StringBuilder()
        return onTempPage("Check: module in a module", g, report, { board ->
            for (n in listOf(mac, wash)) { board.selectNode(n.id, Toggle.ON) }
            board.toolbarWidget.actionHandler.performGroupIntoModule()
            board.clearSelection()
            g.nodes.first { it.isModule }.machineCount = 3.0
            for (n in g.nodes) { board.selectNode(n.id, Toggle.ON) }
            board.toolbarWidget.actionHandler.performGroupIntoModule()
            g.nodes.first { it.isModule }.machineCount = 0.5
            board.markSummaryDirty()
            board.clearSelection()
            board.actionHandler.fitToView()
        }, {
            report.append("Inside: ${CoreSolverModules.inside(g.nodes.first { it.isModule }).map { Triple(it.path.size, it.name, it.count) }}")
            report.append(" (expected 4 Centrifuges, 3 modules, and in them 6 Macerators and 3 Ore Washers)\n")
        }) { board, pictures ->
            pictures.add(picture(out, "nested"))
            val row = board.findWidgetForNode(g.nodes.first { it.isModule })!!.layoutBounds.insideBounds[2]
            pointAt(board, row.x + 80.0, row.y + 6.0)
            Thread.sleep(500)
            pictures.add(picture(out, "nested-hover"))
            onGame { board.findWidgetForNode(g.nodes.first { it.isModule })!!.mouseClicked(Mouse(row.x + 80.0, row.y + 6.0)) }
            Thread.sleep(500)
            pictures.add(picture(out, "nested-clicked"))
            onGame { report.append("Selected on the inner module's page: ${board.selectionModel.selectedNodeIds == setOf(mac.id)} (expected true)\n") }
        }
    }

    /** A wired Macerator and Ore Washer packed into a module: its name, its slots and a picture of the card. */
    fun module(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1.0, W + 100, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        g.addConnection(mac.id, 0, wash.id, 0)
        val report = StringBuilder()
        return onTempPage("Check: module", g, report, { board ->
            board.selectNode(mac.id, Toggle.OFF)
            board.selectNode(wash.id, Toggle.ON)
            board.toolbarWidget.actionHandler.performGroupIntoModule()
            board.clearSelection()
            board.actionHandler.fitToView()
        }, {
            for (n in g.nodes) {
                if (!n.isModule) continue
                report.append("Module name: ${n.name} (expected Raw Iron â†’ Purified Iron Ore or similar)\n")
                report.append("Slots in: ${n.inputs.map { it.displayName }}, out: ${n.outputs.map { it.displayName }}\n")
                report.append("Page: ${n.dedicatedSubPage?.name ?: "none"}\n")
            }
        }) { board, pictures ->
            pictures.add(picture(out, "module"))
            // A second card of the same module, from the Modules tab: both show one page, so a change inside reaches both.
            onGame {
                val page = g.nodes.first { it.isModule }.dedicatedSubPage!!
                // After a live push the tab is not there yet: a new tab needs a game restart.
                ClientGuiDock.Tab.entries.firstOrNull { it.name == "MODULES" }?.let { board.dock.show(it) }
                board.actionHandler.placeModule(page)
                page.graph.nodes.forEach { it.machineCount = 3.0 }
                page.graph.markSummaryDirty()
                CoreSolverModules.syncParentModule(page)
                board.rebuildWidgets()
                board.markSummaryDirty()
                board.actionHandler.fitToView()
            }
            Thread.sleep(500)
            pictures.add(picture(out, "module-linked"))
            // Searched for in the Modules tab, then dragged from its row onto the board.
            val at = { x: Double, y: Double, action: (Double, Double) -> Unit -> onGame { board.viewportTransform.let { action(it.toGameX(x), it.toGameY(y)) } } }
            val rowY = board.dock.contentTop() + 52.0
            val dropX = (board.canvasLeft + board.width) / 2.0
            val dropY = board.height - 100.0
            at(20.0, board.dock.contentTop() + 12.0) { x, y ->
                board.mouseClicked(x, y, 0)
                "purified iron ore".forEach { board.charTyped(it, 0) }
            }
            Thread.sleep(300)
            at(60.0, rowY) { x, y -> board.mouseClicked(x, y, 0) }
            at(dropX, dropY) { x, y -> board.mouseDragged(x, y, 0, dropX - 60, dropY - rowY) }
            pointTo(board, dropX, dropY)
            Thread.sleep(300)
            pictures.add(picture(out, "module-drag"))
            at(dropX, dropY) { x, y -> board.mouseReleased(x, y, 0) }
            onGame {
                val card = g.nodes.last()
                report.append("Dragged in: ${g.nodes.count { it.isModule }} cards (expected 3), the last with its top middle at ")
                report.append("${Math.round(board.toScreenX(card.posX + card.cardWidth / 2) - dropX)}, ${Math.round(board.toScreenY(card.posY + ClientGuiDock.GRAB_Y) - dropY)} from the mouse (expected 0, 0, more with the grid on or cards in the way)\n")
                board.actionHandler.undo()
                board.dock.modules.searchBox.value = ""
            }
            // Renaming it in the Modules tab.
            onGame { board.dock.modules.startRename(g.nodes.first { it.isModule }.dedicatedSubPage!!) }
            Thread.sleep(300)
            pictures.add(picture(out, "module-rename"))
            onGame {
                board.dock.modules.renameBox!!.value = "My Module"
                board.dock.modules.finishRename(Toggle.ON)
                report.append("Renamed cards: ${g.nodes.filter { it.isModule }.map { it.name }} (expected My Module twice)\n")
            }
            // The module's tier moves the machines inside, and undo puts them back.
            onGame {
                val card = g.nodes.first { it.isModule }
                fun tiers() = card.dedicatedSubPage!!.graph.nodes.map { it.targetTier }
                report.append("Tiers inside: ${tiers()}, card ${card.targetTier}\n")
                val menu = board.canvasHandler.ctx.contextMenu
                menu.openForModuleTier(board.width / 2.0, 60.0, card)
                for (row in menu.items) report.append("  ${row.tier ?: ""} ${row.label} ${row.shortcut ?: ""}\n")
                report.append("After the list: ${tiers()} (expected unchanged)\n")
            }
            Thread.sleep(300)
            pictures.add(picture(out, "module-tiers"))
            onGame {
                val card = g.nodes.first { it.isModule }
                fun tiers() = card.dedicatedSubPage!!.graph.nodes.map { it.targetTier }
                board.canvasHandler.ctx.contextMenu.close()
                board.actionHandler.setModuleTier(card, Voltage.HV)
                report.append("After picking HV: ${tiers()}, card ${card.targetTier} (expected all HV), makes ${card.outputs.map { it.amount }}/s, ${card.baseEUt} EU/t (expected the list's HV row)\n")
            }
            Thread.sleep(500)
            pictures.add(picture(out, "module-tier"))
            onGame {
                board.actionHandler.undo()
                report.append("After undo: ${g.nodes.first { it.isModule }.dedicatedSubPage!!.graph.nodes.map { it.targetTier }} (expected as at first)\n")
            }
            onGame {
                board.openModuleSubPage(g.nodes.first { it.isModule })
                board.actionHandler.fitToView()
            }
            Thread.sleep(500)
            pictures.add(picture(out, "module-inside"))
            // ×1 = 1 per second: both cards keep their rate, Balance brings the page back to it, and so does undo.
            onGame {
                val page = CoreStorage.pageManager.activePage
                val cards = g.nodes.filter { it.isModule }
                fun rates() = cards.map { it.outputs[0].amount to it.outputs[0].amount * it.machineCount }
                report.append("Rate at ×1 and of each card: ${rates()}\n")
                board.actionHandler.togglePerSecond(page)
                report.append("At 1 per second: ${rates()} (expected 1 at ×1, the cards as before)\n")
                page.graph.nodes[0].machineCount = 7.0
                board.toolbarWidget.actionHandler.performDefaultBalance()
                CoreSolverModules.syncParentModule(page)
                report.append("After a wrong count and Balance: ${rates()} (expected the same), counts inside ${page.graph.nodes.map { it.machineCount }}\n")
                board.rebuildWidgets()
            }
            Thread.sleep(500)
            pictures.add(picture(out, "module-per-second"))
            // Its cards show the rate, and take a typed one.
            onGame {
                board.returnToParentPage()
                val card = g.nodes.first { it.isModule }
                val editor = board.findWidgetForNode(card)!!.countEditor
                editor.startEditing()
                report.append("The card says ${editor.idleText()}, to edit: ${editor.editor.text}")
                editor.editor.stopEditing()
                editor.apply("2.5/s")
                report.append(", after typing 2.5/s: ${board.findWidgetForNode(card)!!.countEditor.idleText()}, count ${card.machineCount} (expected 2.5)\n")
                board.clearSelection()
                board.actionHandler.fitToView()
            }
            Thread.sleep(500)
            pictures.add(picture(out, "module-rate"))
            onGame {
                board.actionHandler.undo()
                board.openPage(g.nodes.first { it.isModule }.subPageId)
            }
            onGame {
                board.actionHandler.undo()
                board.actionHandler.undo()
                val pages = CoreStorage.pageManager
                val module = pages.activePage
                val tabs = pages.openPages.size
                board.returnToParentPage()
                report.append("After Esc: on its page ${pages.activeGraph === g} (expected true), the tab still there: ${module in pages.openPages} (expected true)\n")
                board.openPage(module.id)
                board.pageTabBar.closeActiveTab()
                report.append("After closing its tab: on its page ${pages.activeGraph === g} (expected true), tabs ${pages.openPages.size} (expected ${tabs - 1})\n")
            }
            onGame {
                val cards = g.nodes.filter { it.isModule }
                report.append("Cards of the module: ${cards.size} (expected 2), on one page: ${cards.map { it.subPageId }.distinct().size == 1} (expected true)\n")
                report.append("Output rates after tripling inside: ${cards.map { it.outputs.map { o -> o.amount } }} (expected both the same, 3x before)\n")
                report.append("Placing it on its own page is refused: ${CoreSolverModules.holds(cards[0].dedicatedSubPage!!, cards[0].dedicatedSubPage!!)} (expected true)\n")
                val copies = CoreSolverModules.expandModule(g, cards[1])
                report.append("Unpack gives copies: ${copies?.size} (expected 2), module still listed: ${cards[0].dedicatedSubPage != null} (expected true)\n")
                board.rebuildWidgets()
                board.actionHandler.fitToView()
            }
            Thread.sleep(500)
            pictures.add(picture(out, "module-unpacked"))
            // New Module: an empty module page; a machine placed there names it on the way back, and it can then go on the page.
            onGame { board.actionHandler.newModule() }
            Thread.sleep(500)
            pictures.add(picture(out, "module-new"))
            onGame {
                val page = CoreStorage.pageManager.activePage
                report.append("New module: \"${page.name}\", a module page: ${page.isModuleSubPage} (expected true), cards: ${CoreSolverModules.users(page.id).size} (expected 0)\n")
                machine(page.graph, "gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
                board.returnToParentPage()
                report.append("After Back: \"${page.name}\" (expected Raw Iron and Crushed Iron Ore), on the page it came from: ${board.graph === g} (expected true)\n")
                board.actionHandler.placeModule(page)
                report.append("Placed: ${g.nodes.last().name}, slots ${g.nodes.last().inputs.size} in, ${g.nodes.last().outputs.size} out (expected 1 and 1)\n")
                board.actionHandler.fitToView()
            }
            Thread.sleep(500)
            pictures.add(picture(out, "module-new-placed"))
        }
    }

    /**
     * A Macerator into two Ore Washers, one level with it and as close as Arrange puts it (its rate sits on top of the wire): as drawn, after a card moves, in
     * Right Angles with GT pipes, on wire hover, and the gap between the cards close up.
     */
    fun wires(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 80.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val a = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1.0, W + CoreLayout.COLUMN_GAP, 80.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        val b = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1.0, W + CoreLayout.COLUMN_GAP, 240.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        g.addConnection(mac.id, 0, a.id, 0)
        g.addConnection(mac.id, 0, b.id, 0)
        val style = CoreStorage.settings.wireStyle
        val pipes = CoreStorage.settings.pipeMod
        val report = StringBuilder()
        return try {
            onTempPage("Check: wires", g, report, { it.actionHandler.fitToView() }, { report.append("Wires: ${g.connections.size}\n") }) { board, pictures ->
                pictures.add(picture(out, "wires"))
                onGame { b.setPos(b.posX + 40, b.posY + 60) }
                Thread.sleep(300)
                pictures.add(picture(out, "wires-moved"))
                onGame {
                    CoreStorage.settings.wireStyle = WireStyle.RIGHT_ANGLES
                    CoreStorage.settings.pipeMod = PipeMod.GT
                }
                Thread.sleep(300)
                pictures.add(picture(out, "wires-right-angles-pipes"))
                val ends = get { ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.connections[0])!! }
                val mx = ((ends.x1 + ends.x2) / 2).toDouble()
                val my = ((ends.y1 + ends.y2) / 2).toDouble()
                pointAt(board, mx, my)
                Thread.sleep(500)
                pictures.add(picture(out, "wires-hover"))
                report.append("Hovered wire found: ${get { board.wireRenderer.findHoveredWire(mx, my, 8.0) != null }} (expected true)\n")
                // The gap between the cards close up, where the rates show.
                onGame { board.actionHandler.fitBounds(doubleArrayOf(W - 20, 80.0, W + 80, 200.0), 1.0) }
                for (close in listOf(WireStyle.RIGHT_ANGLES, WireStyle.CURVED)) {
                    onGame { CoreStorage.settings.wireStyle = close }
                    Thread.sleep(400)
                    pictures.add(picture(out, "wires-close-" + lower(close.name)))
                }
            }
        } finally {
            onGame {
                CoreStorage.settings.wireStyle = style
                CoreStorage.settings.pipeMod = pipes
            }
        }
    }

    /**
     * A Macerator wired to an Ore Washer with a Centrifuge in the way: the wire goes round it in each Wire Style, and runs straight again once the Centrifuge
     * moves off.
     */
    fun routing(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val middle = machine(g, "gtceu:lv_centrifuge", "Stone Dust", 1.0, W + 80, -10.0, "gtceu:stone_dust", "gtceu:quartz_sand_dust")
        val wash = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1.0, 2 * W + 160, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        g.addConnection(mac.id, 0, wash.id, 0)
        val style = CoreStorage.settings.wireStyle
        val report = StringBuilder()
        return try {
            onTempPage("Check: routing", g, report, { it.actionHandler.fitToView() }, { report.append("Wires: ${g.connections.size}\n") }) { board, pictures ->
                for (s in WireStyle.values()) {
                    onGame { CoreStorage.settings.wireStyle = s }
                    Thread.sleep(300)
                    pictures.add(picture(out, "routing-${lower(s.name)}"))
                    report.append("$s: ${get { wireAgainst(board, middle) }} (expected clear of the card, more than 2 points)\n")
                }
                onGame { middle.setPos(middle.posX, middle.posY + 220) }
                Thread.sleep(300)
                pictures.add(picture(out, "routing-moved"))
                report.append("Centrifuge moved off: ${get { wireAgainst(board, middle) }} (expected the plain shape again)\n")
            }
        } finally {
            onGame { CoreStorage.settings.wireStyle = style }
        }
    }

    /** The first wire's point count on the board, and whether it or its rate runs through the card. */
    fun wireAgainst(board: ClientGuiScreen, card: CoreModelNode): String {
        val wire = board.wireRenderer.wires[0]
        val box = floatArrayOf(card.posX.toFloat(), card.posY.toFloat(), card.cardWidth.toFloat(), board.findWidgetForNode(card)!!.height.toFloat())
        val covered = wire.labelY + 10 > box[1] && wire.labelY - 2 < box[1] + box[3] && wire.labelX > box[0] && wire.labelX < box[0] + box[2]
        return "${wire.n} points, ${if (CoreLayout.Router.hits(wire.path, wire.n, listOf(box))) "RUNS THROUGH the card" else "clear of the card"}, rate " +
            if (covered) "UNDER THE CARD" else "clear of it"
    }

    /**
     * A boiler, three steam Macerators in a line and a turbine sharing the page's steam with no wires: as placed, after Arrange, and the Overview's Power and
     * Steam rows.
     */
    fun power(out: Path): String {
        val g = CoreModelGraph()
        val boiler = machine(g, "gtceu:bronze_large_boiler", "Steam", 1.0, 0.0, 0.0, "minecraft:coal", "gtceu:tiny_ash_dust")
        boiler.addOutput(CoreModelRecipe.Stack.fluid(id("gtceu:steam"), "Steam", 16000.0))
        val turbine = machine(g, "gtceu:lv_steam_turbine", "Steam Turbine", 2.0, 0.0, 420.0, "minecraft:stick", "minecraft:stick")
        turbine.clearInputs()
        turbine.clearOutputs()
        turbine.addInput(CoreModelRecipe.Stack.fluid(id("gtceu:steam"), "Steam", 640.0))
        turbine.setGenerator(PowerFlow.GENERATOR)
        val takers = ArrayList<CoreModelNode>()
        val steps = arrayOf("minecraft:raw_iron", "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore", "gtceu:iron_dust")
        for (i in 0 until 3) {
            val n = machine(g, "gtceu:lv_macerator", "Step ${i + 1}", (i + 1).toDouble(), W + 100 + (W + 80) * i, (120 + 70 * i).toDouble(), steps[i],
                steps[i + 1])
            // Its tier from before it ran on steam must not show or count
            n.targetTier = Voltage.UEV
            n.steamMode = SteamMode.HIGH_PRESSURE
            n.syncProjectedPorts()
            takers.add(n)
            if (i > 0) g.addConnection(takers[i - 1].id, 0, n.id, 0)
        }
        machine(g, "gtceu:lv_assembler", "Electric", 4.0, W + 100, 460.0, "gtceu:copper_plate", "gtceu:resistor")
        machine(g, "gtceu:mv_assembler", "Electric MV", 2.0, 2 * W + 180, 460.0, "gtceu:copper_plate", "gtceu:resistor").targetTier = Voltage.MV
        // Steam takes no wire: these are refused.
        for (n in takers) { for (i in n.inputs.indices) if (n.isPowerInput(i)) g.addConnection(boiler.id, 1, n.id, i) }
        g.addConnection(boiler.id, 1, turbine.id, 0)
        val report = StringBuilder()
        return onTempPage("Check: power", g, report, { it.actionHandler.fitToView() }, {
            report.append("Steam cards with a tier label: ${takers.count(ClientGuiLayout::showsTier)} (expected 0)\n")
            report.append("Steam wires: ${g.connections.count(g::isPowerWire)} (expected 0)\n")
            report.append("By tier: ${CoreSolverSummary.powerByTier(g.nodes).joinToString { "${it.tier} ${fmt("%.2f", it.left)}" }} (adds up to Power left)\n")
            for (pool in CoreSolverSummary.powerPools(g.nodes)) {
                report.append("${if (pool.steam == null) "Power" else "Steam"}: ${fmt("%.2f left, %.2f made, %.2f used", pool.left, pool.made, pool.used)}; ${pool.byMachine().joinToString { (name, amount) -> name + fmt(" %.2f", amount) }}\n")
            }
        }) { board, pictures ->
            onGame { board.dock.show(ClientGuiDock.Tab.OVERVIEW) }
            Thread.sleep(400)
            pictures.add(picture(out, "power"))
            onGame { board.actionHandler.arrangeBoard() }
            Thread.sleep(600)
            pictures.add(picture(out, "power-arranged"))
        }
    }

    /** The level it takes to build every multiblock, with the recipe parts it comes from, and the Machine tab of a blast furnace recipe. */
    fun buildTier(out: Path): String {
        val report = StringBuilder()
        return onTempPage("Check: build tier", CoreModelGraph(), report, { it.dialogManager.searchDialog!!.show("ebf") }, { board ->
            for (id in CompatGregtechReflection.machines!!.map { it.id }.filter { CoreCatalogMultiblocks.isMultiblock(it) }.sortedBy { it.toString() }) {
                report.append(ViewerEmi.BuildLevel.describe(id) + "\n")
            }
        }) { board, pictures ->
            pictures.add(picture(out, "search"))
            onGame {
                openFirst(board)
                board.dialogManager.openMachineConfigDialog(board.graph.nodes.first(), CoreCatalogAddon.Category.MACHINE)
            }
            Thread.sleep(500)
            pictures.add(picture(out, "machines"))
        }
    }

    /**
     * Why cards run slow: a short Ore Washer, a Centrifuge whose count is only rounded up, a dead loop of two machines and a machine it
     * starves; close up, with the tooltips of a loop, a short slot and a machine, zoomed far out, and the Overview's Not Running and Underused.
     */
    fun reasons(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 3.0, W + 80, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        g.addConnection(mac.id, 0, wash.id, 0)
        val a = machine(g, "gtceu:lv_electrolyzer", "Loop A", 1.0, 0.0, 180.0, "gtceu:iron_dust", "minecraft:iron_ingot")
        a.addOutput(CoreModelRecipe.Stack.item(id("gtceu:tiny_ash_dust"), "gtceu:tiny_ash_dust", 1.0))
        val spare = machine(g, "gtceu:lv_centrifuge", "Rounded up", 2.0, 2 * W + 160, 0.0, "gtceu:purified_iron_ore", "gtceu:iron_dust")
        spare.clearInputs()
        spare.addInput(CoreModelRecipe.Stack.item(id("gtceu:purified_iron_ore"), "gtceu:purified_iron_ore", 1.25))
        g.addConnection(wash.id, 0, spare.id, 0)
        val b = machine(g, "gtceu:lv_macerator", "Loop B", 1.0, W + 80, 180.0, "minecraft:iron_ingot", "gtceu:iron_dust")
        b.clearInputs()
        b.addInput(CoreModelRecipe.Stack.item(id("minecraft:iron_ingot"), "minecraft:iron_ingot", 2.0))
        val starved = machine(g, "gtceu:lv_centrifuge", "After the loop", 1.0, 2 * W + 160, 260.0, "gtceu:tiny_ash_dust", "gtceu:tiny_carbon_dust")
        g.addConnection(a.id, 0, b.id, 0)
        g.addConnection(b.id, 0, a.id, 0)
        g.addConnection(a.id, 1, starved.id, 0)
        val report = StringBuilder()
        return onTempPage("Check: reasons", g, report, { board ->
            CoreSolverSummary.computeSummary(g, Toggle.ON)
            board.actionHandler.fitToView()
        }, {
            for (n in listOf(mac, wash, spare, a, b, starved)) {
                report.append("${n.name}: ${CoreSolver.reason(g, n)?.let { "${it.kind} \"${it.text(n)}\"" } ?: "full speed"}\n")
            }
            report.append("Expected: Crushed Iron full speed, Purified Iron SHORT 67% short Crushed Iron Ore, Rounded up 0.4 machines spare, " +
                "Loop A and B DEAD_LOOP gives back only 50%, After the loop STARVED no Tiny Ash Dust\n")
        }) { board, pictures ->
            pictures.add(picture(out, "reasons"))
            val bar = board.findWidgetForNode(b)!!.layoutBounds.reasonBarBounds
            pointAt(board, bar.x + 40.0, bar.y + 5.0)
            Thread.sleep(500)
            pictures.add(picture(out, "reasons-loop"))
            val short = board.findWidgetForNode(wash)!!.layoutBounds
            for ((name, spot) in listOf("reasons-slot" to short.findPort(Side.INPUT, 0)!!.slotBounds, "reasons-machine" to short.machineIconBounds)) {
                pointAt(board, spot.x + spot.width / 2.0, spot.y + spot.height / 2.0)
                Thread.sleep(300)
                pictures.add(picture(out, name))
            }
            zoomFarOut(board)
            pictures.add(picture(out, "reasons-far"))
        }
    }

    /**
     * A 3-pixel press moves nothing; an Assembler dragged onto a Macerator stops beside it (one undo step); a wire held from the Macerator lights the Ore
     * Washer and snaps to its slot.
     */
    fun drag(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1.0, 2 * W + 140, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        val asm = machine(g, "gtceu:lv_assembler", "Circuit Board", 1.0, W + 70, 160.0, "gtceu:copper_plate", "gtceu:resistor")
        val report = StringBuilder()
        return onTempPage("Check: drag", g, report, { it.actionHandler.fitToView() }, {}) { board, pictures ->
            val input = board.canvasHandler
            // A plain part of the head row, right of the name, picks the card up.
            val startX = asm.posX
            val startY = asm.posY
            val hx = asm.posX + W - 60
            val hy = asm.posY + 6
            onGame {
                input.mouseClicked(Mouse(board.toScreenX(hx), board.toScreenY(hy)))
                input.mouseDragged(Mouse(board.toScreenX(hx) + 3, board.toScreenY(hy), 0, 3.0))
                input.mouseReleased(Mouse(board.toScreenX(hx) + 3, board.toScreenY(hy)))
            }
            report.append("3-pixel press moved the card: ${asm.posX != startX || asm.posY != startY} (expected false)\n")
            Thread.sleep(700)
            onGame { input.mouseClicked(Mouse(board.toScreenX(hx), board.toScreenY(hy))) }
            for (i in 1..12) {
                val t = i / 12.0
                val mx = hx + (mac.posX + 30 - startX) * t
                val my = hy + (mac.posY + 10 - startY) * t
                onGame { input.mouseDragged(Mouse(board.toScreenX(mx), board.toScreenY(my))) }
                Thread.sleep(40)
            }
            Thread.sleep(300)
            pictures.add(picture(out, "drag-held"))
            onGame { input.mouseReleased(Mouse(board.toScreenX(hx + mac.posX + 30 - startX), board.toScreenY(hy + mac.posY + 10 - startY))) }
            Thread.sleep(300)
            pictures.add(picture(out, "drag-dropped"))
            report.append("Dragged card moved: ${asm.posX != startX || asm.posY != startY}, lands on the Macerator: ${asm.posX < mac.posX + mac.cardWidth && mac.posX < asm.posX + asm.cardWidth && asm.posY < mac.posY + mac.displayHeight && mac.posY < asm.posY + asm.displayHeight} (expected true, false)\n")
            onGame { CoreStorage.pageManager.activePage.historyManager.undo(g) }
            report.append("One undo puts it back: ${asm.posX == startX && asm.posY == startY} (expected true)\n")
            onGame { board.actionHandler.fitToView() }
            Thread.sleep(200)
            val slot = get { board.findWidgetForNode(mac)!!.layoutBounds.findPort(Side.OUTPUT, 0)!!.slotBounds }
            val into = get { board.findWidgetForNode(wash)!!.layoutBounds.findPort(Side.INPUT, 0)!!.slotBounds }
            val sx = slot.x + 9.0
            val sy = slot.y + 9.0
            val ex = into.x - 6.0
            val ey = into.y + 12.0
            onGame { input.mouseClicked(Mouse(board.toScreenX(sx), board.toScreenY(sy))) }
            for (i in 1..8) {
                val t = i / 8.0
                val mx = sx + (ex - sx) * t
                val my = sy + (ey - sy) * t
                onGame { input.mouseDragged(Mouse(board.toScreenX(mx), board.toScreenY(my))) }
                Thread.sleep(30)
            }
            pointAt(board, ex, ey)
            Thread.sleep(500)
            pictures.add(picture(out, "wire-held"))
            val wires = input.ctx.wires
            report.append("Cards that take the wire: ${get { wires.takerCards.map { it.node.name } }} (expected [Purified Iron])\n")
            report.append("Snaps to: ${get { wires.target(ex, ey)?.let { "${it.card.node.name} slot ${it.index}" } ?: "nothing" }} (expected Purified Iron slot 0)\n")
            onGame { input.mouseReleased(Mouse(board.toScreenX(ex), board.toScreenY(ey))) }
            Thread.sleep(300)
            pictures.add(picture(out, "wire-dropped"))
            report.append("Wires after the drop: ${g.connections.size} (expected 1, Macerator to Ore Washer)\n")
        }
    }

    /**
     * Two shared Centrifuges and a Macerator: a new task for one Centrifuge, the other added to it (one thing), and a new task for the Macerator; the Task
     * board, the Centrifuge task's page, and the page after its thing is ticked (the task moves to Done). The tasks are removed afterwards.
     */
    fun tasks(out: Path): String {
        val g = CoreModelGraph()
        val a = machine(g, "gtceu:lv_centrifuge", "Stone Dust", 0.4, 0.0, 0.0, "gtceu:stone_dust", "gtceu:quartz_sand_dust")
        val b = machine(g, "gtceu:lv_centrifuge", "Glowstone", 0.3, 0.0, 160.0, "minecraft:glowstone_dust", "minecraft:redstone")
        val mac = machine(g, "gtceu:lv_macerator", "Iron Dust", 2.5, W + 100, 60.0, "minecraft:iron_ingot", "gtceu:iron_dust")
        val ids = setOf(a.id, b.id, mac.id)
        val report = StringBuilder()
        return try {
            onTempPage("Check: tasks", g, report, { board ->
                board.selectNode(a.id, Toggle.OFF)
                board.selectNode(b.id, Toggle.ON)
                board.actionHandler.shareSelection()
                board.clearSelection()
                ClientDialogTasks.make(board, a.machineDisplayName, CoreTasks.cards(listOf(a)))
                val centrifuge = CoreTasks.tasks.last()
                ClientDialogTasks.addToTask(centrifuge, CoreTasks.cards(listOf(b)))
                ClientDialogTasks.make(board, mac.machineDisplayName, CoreTasks.cards(listOf(mac)))
                CoreTasks.tasks.last().waitingOn.add(centrifuge.id)
                board.dialogManager.openTasks()
            }, {
                for (t in CoreTasks.tasks) {
                    if (t.things.none { th -> th.nodeIds.any(ids::contains) }) continue
                    report.append("Task: ${t.title}, ${t.status}, ✓ ${CoreTasks.ticked(t)}/${t.things.size}")
                    for (th in t.things) report.append(", ${CoreTasks.count(th)}× ${th.machine} (${th.nodeIds.size} machines)")
                    report.append(if (CoreTasks.waiting(t)) ", waiting" else "").append('\n')
                }
                report.append("Expected: Build Centrifuge (1× Centrifuge, 2 machines, shared) and Build Macerator (3× Macerator, waiting), both DOING 0/1\n")
            }) { board, pictures ->
                pictures.add(picture(out, "tasks"))
                val centrifuge = get { CoreTasks.tasks.first { t -> t.things.any { th -> th.nodeIds.contains(a.id) } } }
                onGame { board.dialogManager.tasksDialog!!.openTask(centrifuge) }
                Thread.sleep(300)
                pictures.add(picture(out, "task-page"))
                onGame { CoreTasks.tick(centrifuge, centrifuge.things[0]) }
                Thread.sleep(300)
                pictures.add(picture(out, "task-ticked"))
                report.append("After the tick: ${centrifuge.status} (expected DONE)\n")
                onGame {
                    board.dialogManager.closeAllDialogs()
                    for (node in g.nodes) board.selectNode(node.id, Toggle.ON)
                    board.canvasHandler.ctx.contextMenu.openForSelection(500.0, 60.0)
                }
                Thread.sleep(300)
                pictures.add(picture(out, "selection-menu"))
                onGame {
                    val make = board.canvasHandler.ctx.contextMenu.items.first { it.label == tr("tasks.make") }
                    board.canvasHandler.ctx.contextMenu.close()
                    make.action!!()
                }
                Thread.sleep(300)
                pictures.add(picture(out, "selection-task"))
                val made = get { CoreTasks.tasks.last().things.map { "${CoreTasks.count(it)}× ${it.machine}" } }
                report.append("From the selection: $made (expected 1× Centrifuge, 3× Macerator)\n")
            }
        } finally {
            onGame {
                CoreTasks.tasks.filter { t -> t.things.any { th -> th.nodeIds.any(ids::contains) } }.forEach(CoreTasks::delete)
                CoreStorage.saveForCurrentContext()
            }
        }
    }

    /**
     * A page made a task: the Overview with one machine ticked, a Furnace placed in the air above the player (only on this side, and taken away again) that
     * counts by itself, the task, the list on the game screen behind the chat, and a click on its first row, which ticks the Furnaces.
     */
    fun pins(out: Path): String {
        val g = CoreModelGraph()
        machine(g, "minecraft:furnace", "Iron Ingot", 3.0, 0.0, 0.0, "minecraft:raw_iron", "minecraft:iron_ingot")
        val mac = machine(g, "gtceu:lv_macerator", "Iron Dust", 2.0, W + 100, 60.0, "minecraft:iron_ingot", "gtceu:iron_dust")
        val report = StringBuilder()
        val mc = Minecraft.getInstance()
        var task: CoreTasks.Task? = null
        try {
            return onTempPage("Check: pins", g, report, { board ->
                board.dock.show(ClientGuiDock.Tab.OVERVIEW)
                val page = CoreStorage.pageManager.activePage
                ClientDialogTasks.openForPage(board, page)
                board.dialogManager.closeAllDialogs()
                task = CoreTasks.ofPage(page.id)
                ClientPinned.tick(task!!, task!!.things.first { it.machine == mac.machineDisplayName })
            }, { report.append("Task: ${task!!.title}, ${task!!.status} (expected DOING), ${ClientPinned.progress(task!!)} built (expected 2/5)\n") }) { board, pictures ->
                val level = mc.level!!
                val pos = get { generateSequence(mc.player!!.blockPosition().above(3)) { it.above() }.first { level.getBlockState(it).isAir } }
                val furnace = net.minecraft.world.level.block.Blocks.FURNACE
                val hit = net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false)
                val air = get { level.getBlockState(pos) }
                try {
                    onGame {
                        ClientPlaced.watch(net.minecraft.world.item.context.BlockPlaceContext(mc.player!!, net.minecraft.world.InteractionHand.MAIN_HAND,
                            net.minecraft.world.item.ItemStack(furnace), hit))
                        level.setBlock(pos, furnace.defaultBlockState(), 3)
                    }
                    Thread.sleep(1500)
                    report.append("Furnace placed: ${get { ClientPinned.progress(task!!) }} (expected 3/5)\n")
                    pictures.add(picture(out, "overview"))
                    onGame {
                        board.dialogManager.openTasks()
                        board.dialogManager.tasksDialog!!.openTask(task!!)
                    }
                    Thread.sleep(400)
                    pictures.add(picture(out, "task"))
                    onGame { mc.setScreen(net.minecraft.client.gui.screens.ChatScreen("")) }
                    Thread.sleep(400)
                    // The middle of the first row, under the lists of the user's own pinned tasks
                    val y = get {
                        ClientPinned.lists.takeWhile { list -> list.rows.none { it.task === task } }.sumOf { ClientPinned.ROW_H * (it.rows.size + 1) + 2 * ClientPinned.PAD }
                    } + ClientPinned.TOP + ClientPinned.ROW_H * 1.5
                    pointInGame(20.0, y)
                    Thread.sleep(500)
                    val at = get { "${mc.mouseHandler.xpos()}, ${mc.mouseHandler.ypos()} in ${mc.window.screenWidth} x ${mc.window.screenHeight}, scale ${mc.window.guiScale}" }
                    report.append("Mouse at $at, on: ${get { ClientPinned.hovered?.text }} (expected 2× Furnace)\n")
                    pictures.add(picture(out, "game"))
                    val done = get {
                        val event = net.minecraftforge.client.event.ScreenEvent.MouseButtonPressed.Pre(mc.screen!!, 20.0, y, 0)
                        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event)
                        "${ClientPinned.progress(task!!)}, ${task!!.status}"
                    }
                    report.append("Clicked in the list: $done (expected 5/5, DONE)\n")
                    onGame {
                        CoreTasks.move(task!!, CoreTasks.Status.DOING)
                        task!!.things.first { it.placed.isNotEmpty() }.built = 1
                    }
                } finally { onGame { level.setBlock(pos, air, 3) } }
                Thread.sleep(2000)
                report.append("Furnace gone: ${get { ClientPinned.progress(task!!) }} (expected 2/5)\n")
                val listeners = Reflect.get(net.minecraftforge.common.MinecraftForge.EVENT_BUS, "listeners") as? Map<*, *>
                report.append("Listening for clicks: ${(listeners?.get(ClientPlaced) as? List<*>)?.size} (expected 1)\n")
            }
        } finally {
            onGame {
                task?.let(CoreTasks::delete)
                ClientPinned.changed()
            }
        }
    }

    /** An Assembler fed by a Macerator: a wired and an unwired input, an unwired and a voided output, and its power tile; close up and zoomed far out. */
    fun tiles(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Copper Plate", 1.0, 0.0, 0.0, "minecraft:copper_ingot", "gtceu:copper_plate")
        val asm = machine(g, "gtceu:lv_assembler", "Circuit Board", 1.0, W + 80, 0.0, "gtceu:copper_plate", "gtceu:basic_circuit_board")
        asm.addInput(CoreModelRecipe.Stack.item(id("gtceu:resistor"), "gtceu:resistor", 2.0))
        asm.addOutput(CoreModelRecipe.Stack.item(id("gtceu:tiny_ash_dust"), "gtceu:tiny_ash_dust", 1.0))
        asm.setOutputPortVoided(1, Toggle.ON)
        g.addConnection(mac.id, 0, asm.id, 0)
        // An HV machine on MV power, and its power tier menu.
        asm.targetTier = Voltage.HV
        asm.powerTier = Voltage.MV
        val report = StringBuilder()
        return onTempPage("Check: tiles", g, report, { it.actionHandler.fitToView() }, { board ->
            val b = board.findWidgetForNode(asm)!!.layoutBounds
            report.append("Assembler: ${b.cardBounds.width}x${b.cardBounds.height}, input tiles ${b.ports(Side.INPUT).size}, output tiles ${b.ports(Side.OUTPUT).size}, power tile ${!b.powerTileBounds.isEmpty} (expected 300 wide, 2, 2, true)\n")
            val wire = ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.connections[0])!!
            report.append("Wire ends on the card edges: ${wire.x1.toDouble() == mac.posX + W && wire.x2.toDouble() == asm.posX} (expected true)\n")
        }) { board, pictures ->
            pictures.add(picture(out, "tiles"))
            // Close up on one card, for a small game window.
            onGame { board.actionHandler.showNodes(listOf(asm.id)) }
            Thread.sleep(400)
            pictures.add(picture(out, "tiles-close"))
            // The card in every tier label design, the dropdown they are picked from (a real click on its last row), then back
            fun click(x: Double, y: Double) =
                onGame { val s = board.viewportTransform.toVirtualX(1.0); board.mouseClicked(x / s, y / s, 0); board.mouseReleased(x / s, y / s, 0) }
            val labels = CoreStorage.tierLabels
            for (design in TierDesign.entries) {
                onGame {
                    CoreStorage.settings.tierLabels = design
                    for (w in board.nodeWidgets) w.invalidateCache()
                }
                Thread.sleep(150)
                pictures.add(picture(out, "labels-" + lower(design.name)))
            }
            onGame {
                CoreStorage.settings.tierLabels = labels
                board.dialogManager.openSettingsDialog(ClientDialogTools.Settings.SettingsTab.HUD)
            }
            Thread.sleep(200)
            val settings = board.dialogManager.settingsDialog!!
            onGame { settings.openMenu(board.width / 2, board.height / 2 - 60, settings.hudChoices.last().fill) }
            Thread.sleep(200)
            pictures.add(picture(out, "labels-dropdown"))
            click(settings.menu.x + 20.0, settings.menu.y + settings.menu.height() - 8.0)
            report.append("Picked the last design in the dropdown: ${CoreStorage.tierLabels} (expected ${TierDesign.entries.last()})\n")
            onGame {
                settings.close()
                CoreStorage.settings.tierLabels = labels
                CoreStorage.saveForCurrentContext()
                for (w in board.nodeWidgets) w.invalidateCache()
            }
            // Real clicks on the tier labels: the HV machine's power tier to LV, then the LV Macerator's to MV, which upgrades it.
            fun pick(node: CoreModelNode, tier: Voltage, name: String) {
                val menu = board.canvasHandler.ctx.contextMenu
                val b = board.findWidgetForNode(node)!!.layoutBounds.powerTierBounds
                click(board.toScreenX(b.x + b.width / 2.0), board.toScreenY(b.y + b.height / 2.0))
                Thread.sleep(200)
                pictures.add(picture(out, name))
                val row = menu.items.indexOfFirst { it.tier == tier }
                report.append("$name: menu ${menu.open}, tiers ${menu.items.map { it.tier }}\n")
                click(menu.left() + 20.0, menu.top(menu.menuHeight()) + 3 + row * 18 + 9.0)
                report.append("  after picking $tier: machine ${node.targetTier} (${node.machineIcon}), power ${node.powerTier}\n")
            }
            pick(asm, Voltage.LV, "tiles-menu")
            onGame { board.actionHandler.showNodes(listOf(mac.id)) }
            Thread.sleep(400)
            pick(mac, Voltage.MV, "tiles-upgrade-menu")
            report.append("Expected: Assembler HV on LV power; Macerator gtceu:mv_macerator, MV on MV power\n")
            zoomFarOut(board)
            pictures.add(picture(out, "tiles-far"))
        }
    }

    /** Slow rates as "1/15s": a Compressor feeding a slower Macerator with the setting on and off, the rate dropdown, the wire's tooltip, and a few numbers. */
    fun slow(out: Path): String {
        val g = CoreModelGraph()
        val press = machine(g, "gtceu:lv_compressor", "Compressor", 0.5, 0.0, 0.0, "minecraft:moss_block", "gtceu:plant_ball")
        val mac = machine(g, "gtceu:lv_macerator", "Macerator", 0.1, W + 100, 0.0, "gtceu:plant_ball", "gtceu:bio_chaff")
        g.addConnection(press.id, 0, mac.id, 0)
        val report = StringBuilder()
        val unit = ClientGuiFormat.activeTimeUnit
        val slow = CoreStorage.settings.slowRatesAsTime
        fun show(board: ClientGuiScreen, units: RateUnit, setting: Toggle) {
            ClientGuiFormat.activeTimeUnit = units
            CoreStorage.settings.slowRatesAsTime = setting
            board.markSummaryDirty()
            report.append("${units.suffix}, setting $setting: ")
            report.append(listOf(0.2, 1.0 / 48, 8.0 / 15, 32.0, 1.0 / 7200, -0.1).joinToString { ClientGuiFormat.formatRate(it, CoreModelRecipe.Stack.Type.ITEM) })
            report.append(" · fluid ${ClientGuiFormat.formatRate(0.5, CoreModelRecipe.Stack.Type.FLUID)}\n")
        }
        try {
            return onTempPage("Check: slow rates", g, report, { it.actionHandler.fitToView() }, { show(it, RateUnit.PER_SECOND, Toggle.ON) }) { board, pictures ->
                report.append("Expected: 1/5s, 1/48s, 1/1.88s, 32/s, 1/2h, -1/10s · fluid 1 mB/2s\n")
                pointAt(board, W + 50, (CoreModelNode.CARD_HEAD + CoreModelNode.TILE_H / 2).toDouble())
                Thread.sleep(400)
                pictures.add(picture(out, "slow-on"))
                onGame {
                    show(board, RateUnit.PER_MINUTE, Toggle.ON)
                    board.toolbarWidget.toggleMenu(ClientGuiToolbar.Menu.RATE)
                }
                Thread.sleep(400)
                pictures.add(picture(out, "slow-minute-menu"))
                onGame {
                    board.toolbarWidget.toggleMenu(ClientGuiToolbar.Menu.RATE)
                    show(board, RateUnit.PER_SECOND, Toggle.OFF)
                }
                Thread.sleep(400)
                pictures.add(picture(out, "slow-off"))
            }
        } finally {
            onGame {
                ClientGuiFormat.activeTimeUnit = unit
                CoreStorage.settings.slowRatesAsTime = slow
            }
        }
    }

    /**
     * A fixed supply of Raw Iron into two Macerators whose Crushed Iron goes to a fixed drain, with the Overview open: the tiles' sizes, their wires and the
     * Overview's rows.
     */
    fun nonrecipe(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val tileY = CoreModelNode.CARD_HEAD + CoreModelNode.TILE_H / 2.0 - CoreModelNode.SUPPLY_TILE_H / 2.0
        val source = supplyTile(g, mac.inputs[0], Supply.FIXED_RATE, (-CoreModelNode.SUPPLY_TILE_W - 80).toDouble(), tileY)
        val drain = supplyTile(g, mac.outputs[0], Supply.FIXED_DRAIN, W + 80, tileY)
        g.addConnection(source.id, 0, mac.id, 0)
        g.addConnection(mac.id, 0, drain.id, 0)
        val report = StringBuilder()
        return onTempPage("Check: non-recipe tiles", g, report, { board ->
            board.dock.show(ClientGuiDock.Tab.OVERVIEW)
            board.actionHandler.fitToView()
        }, { board ->
            for (n in listOf(source, drain)) {
                val b = board.findWidgetForNode(n)!!.layoutBounds
                report.append("${n.supplyMode} tile: ${b.cardBounds.width}x${b.cardBounds.height}, slots in ${b.ports(Side.INPUT).size}, out ${b.ports(Side.OUTPUT).size}, flow ${fmt("%.2f/s", CoreSolver.tileFlow(g, n))}\n")
            }
            report.append("Expected: both 112x30; the source has 1 output slot, the drain 1 input slot; both 0.40/s\n")
            report.append("Wires on the tile edges: ${ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.connections[0])!!.x1.toDouble() == source.posX + CoreModelNode.SUPPLY_TILE_W && ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.connections[1])!!.x2.toDouble() == drain.posX} (expected true)\n")
            val summary = CoreSolverSummary.computeSummaryPreservingEfficiencies(g)
            report.append("Inputs: ${rows(summary.rawInputs)} (expected Raw Iron 0.40/s)\n")
            report.append("Outputs: ${rows(summary.netOutputs)} (expected Crushed Iron Ore 0.40/s)\n")
            report.append("Used inside: ${rows(summary.usedInside())} (expected none)\n")
        }) { _, pictures -> pictures.add(picture(out, "nonrecipe")) }
    }

    /**
     * The page as the PNG export draws it, and an icon as the web board gets it (nothing goes to the clipboard); then the game's own window, which must look
     * normal.
     */
    fun export(out: Path): String {
        val g = CoreModelGraph()
        val mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1.0, W + 100, 60.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        g.addConnection(mac.id, 0, wash.id, 0)
        return onTempPage("Check: export", g, StringBuilder(), { it.actionHandler.fitToView() }, {}) { board, pictures ->
            for ((name, draw) in listOf<Pair<String,
                () -> NativeImage>>("export" to { ClientGui.PngExporter.draw(board).first }, "icon" to { ClientWebIcons.Renderer.renderItemImageDirect(Minecraft.getInstance(), "gtceu:lv_macerator", null)!! })) {
                val file = out.resolve("$name.png")
                get(draw).use { it.writeToFile(file) }
                pictures.add(file.toString())
            }
            Thread.sleep(300)
            pictures.add(picture(out, "after"))
        }
    }

    /**
     * Writes down what the mod knows about GregTech, sorted, one line each: every machine, category, structure and add-on, and three recipes per category as cards.
     * Compare the file from before a change to the GregTech code with the one from after it.
     */
    fun gregtech(out: Path): String {
        val lines = ArrayList<String>()
        fun line(kind: String, key: Any?, value: () -> Any?) {
            lines.add("$kind $key = " + (try { value().toString() } catch (e: Throwable) { "threw $e" }).replace("\n", "\\n"))
        }
        fun sorted(tag: Tag?): String = when (tag) {
            is CompoundTag -> tag.allKeys.sorted().joinToString(",", "{", "}") { it + ":" + sorted(tag.get(it)) }
            is ListTag -> tag.joinToString(",", "[", "]") { sorted(it) }
            else -> tag.toString()
        }
        val reflection = CompatGregtechReflection
        /** Per recipe type, how many recipes each voltage has. */
        val voltages = Minecraft.getInstance().level!!.recipeManager.recipes.groupBy { it.type }.mapValues { (_, all) ->
            all.mapNotNull { Reflect.call(Reflect.call(it, "getInputEUt"), "voltage") as? Long }.filter { it > 0 }.groupingBy(Voltage::getTierForVoltage).eachCount().toSortedMap()
        }
        for (def in reflection.machines!!) {
            val id = def.id
            line("voltages", id) { def.recipeTypes.orEmpty().map { voltages[it] } }
            line("machine", id) { CompatGregtechMachines.Analyzer.analyze(id, def) }
            line("traits", id) {
                listOf(reflection.getMachineTier(def), reflection.isGenerator(def), reflection.isSteamMachine(def), reflection.hasTurbineSignature(def),
                    reflection.deductTurbineSpecs(def), reflection.getRecipeModifiers(def).map { reflection.getRecipeModifierName(it) },
                    def.recipeTypes.orEmpty().map { CoreCatalogMultiblocks.extractRecipeTypeId(it) })
            }
            line("coils", id) { CompatGregtechHardware.CoilModifiers.getCoilMachineKind(id) }
            line("energy hatch", id) { CompatGregtechHatches.EnergyHatches.getEnergyHatchStats(id) }
            line("hatch", id) {
                CompatGregtechHatches.Hatches.statsOf(id)?.let {
                    listOf(it.hatchType, it.tier, it.slotCapacity, it.tankCapacityMB, it.isME, it.abilities.sorted())
                }
            }
            line("structure", id) {
                CoreCatalogParts.Structures.getStructure(id)?.let {
                    listOf(it.copy(allowedAbilities = emptySet(), candidateBlocks = emptySet()), it.allowedAbilities.sorted(),
                        it.candidateBlocks.map { b -> b.toString() }.sorted())
                }
            }
            line("pattern", id) { CompatGregtechMultiblocks.Patterns.layout(id) }
        }
        for ((id, capability) in CoreCatalogCapabilities.capabilities) line("category", id) { capability }
        for (field in CoreCatalogMultiblocks::class.java.declaredFields) {
            field.isAccessible = true
            when (val known = field.get(null)) {
                is Set<*> -> line("known", field.name) { known.map { it.toString() }.sorted() }
                is Map<*, *> -> line("known", field.name) { known.map { it.toString() }.sorted() }
            }
        }
        for (addon in CoreCatalogAddon.Catalog.allAddons) line("addon", addon.javaClass.simpleName + " " + addon.id) { sorted(addon.serializeNBT()) }
        for ((category, recipes) in ClientSearch.Cache.globalRecipes.groupBy { it.categoryId }) {
            for (recipe in recipes.sortedBy { it.recipeId.toString() }.let { all -> listOf(0, all.size / 2, all.size - 1).distinct().map(all::get) }) {
                line("recipe", "$category ${recipe.recipeId}") {
                    ClientSearchDialog.Spawner.convertRecipeToNode(recipe.recipe)?.serializeNBT()?.let {
                        sorted(it).replace(Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"), "ID")
                    }
                }
            }
        }
        val file = out.resolve("gregtech.txt")
        java.nio.file.Files.write(file, lines.sorted())
        return "OK: ${lines.size} lines in $file\nLines that threw: ${lines.count { " = threw " in it }}\n"
    }

    /** Every recipe that search knows, one a line (type, id, name, inputs, outputs, the EU/t of GregTech's), to see which ones crowd the list or need which tier. */
    fun recipes(out: Path): String {
        val all = ClientSearch.Cache.globalRecipes
        val file = out.resolve("recipes.txt")
        Files.write(file, all.map { r ->
            val power = if (r.recipeId?.namespace == "gtceu") { ClientSearchDialog.Spawner.convertRecipeToNode(r.recipe)?.baseEUt } else null
            listOf(r.categoryId, r.categoryName, r.isSupported, r.recipeId, r.displayName, r.inputIds.orEmpty().joinToString(","), r.outputIds.orEmpty().joinToString(","),
                power ?: "").joinToString("\t")
        })
        return "OK: ${all.size} recipes in $file\n"
    }

    /** Every module template built and balanced, with what it takes and gives a second, then the pop-up, a card of one on the board and its note. */
    fun templates(out: Path): String {
        val report = StringBuilder()
        return onTempPage("Check: templates", CoreModelGraph(), report, { it.dialogManager.openTemplates() }, { board ->
            val templates = board.dialogManager.templatesDialog!!.templates!!
            report.append("${templates.works.size} of ${templates.all.size} templates work\n")
            for (t in templates.all - templates.works.toSet()) report.append("HIDDEN ${t.name}: ${templates.missing(t).ifEmpty { listOf("no ${t.makes}") }.joinToString()}\n")
            for (t in templates.works) {
                val graph = templates.build(t)?.graph
                if (graph == null) { report.append("FAILED ${t.name}: a recipe makes no card\n"); continue }
                val sum = CoreSolverSummary.computeSummary(graph)
                fun list(stacks: Map<CoreModelRecipe.Stack, Double>) = stacks.entries.joinToString { (stack, rate) -> fmt("%.4g", rate) + " " + stack.id!!.path }
                val alone = graph.nodes.filter { node -> graph.nodes.size > 1 && graph.connections.none { it.fromNodeId == node.id || it.toNodeId == node.id } }
                val slow = graph.nodes.filter { !it.isJunction && it.efficiency < 0.999 }
                val dropped = t.recipes.size - graph.nodes.count { !it.isJunction }
                report.append("${t.tier} ${t.name} | ${list(sum.rawInputs)} -> ${list(sum.netOutputs)} | ${fmt("%.0f", sum.totalEUt)} EU/t | " +
                    graph.nodes.filter { !it.isJunction }.joinToString { "${it.targetTier} ${it.machineDisplayName} x${fmt("%.3g", it.machineCount)}" } +
                    graph.nodes.filter { it.isJunction }.joinToString("") { " | TOPPED UP ${it.junctionIngredient?.id?.path} ${fmt("%.4g", it.externalSupplyRate)}" } +
                    (if (alone.isEmpty()) "" else " | NOT WIRED: " + alone.joinToString { it.machineDisplayName }) + (if (slow.isEmpty()) "" else " | SLOW: " + slow.joinToString { it.machineDisplayName + fmt(" %.3f", it.efficiency) }) + (if (dropped == 0) "" else " | DROPPED $dropped") +
                    (if (sum.netOutputs.none { it.key.id == t.makes }) " | MAKES NOTHING" else "") + "\n")
            }
        }) { board, pictures ->
            val dialog = board.dialogManager.templatesDialog!!
            for (name in listOf("Benzene from Wood", "Epoxy", "Platinum Group")) {
                onGame { dialog.pick(dialog.templates!!.shown.first { it.name == name }) }
                Thread.sleep(300)
                pictures.add(picture(out, lower(name.substringBefore(' '))))
            }
            onGame { dialog.pick(dialog.templates!!.shown.first { it.name == "Epoxy" }); dialog.enter() }
            Thread.sleep(400)
            pictures.add(picture(out, "card"))
            val module = board.graph.nodes.first { it.isModule }
            onGame { board.dialogManager.openModuleNote(module.dedicatedSubPage!!) }
            Thread.sleep(300)
            pictures.add(picture(out, "note"))
            onGame { board.dialogManager.moduleNoteDialog!!.edit() }
            Thread.sleep(300)
            pictures.add(picture(out, "note-edit"))
            onGame { board.dialogManager.moduleNoteDialog!!.close(); board.openModuleSubPage(module) }
            Thread.sleep(500)
            pictures.add(picture(out, "inside"))
        }
    }

    /** Fluid Veins, opened from the oil page: every vein of the pack with each rig, and pictures of a full one, a half empty one with more power and one that runs dry. */
    fun veins(out: Path): String {
        val report = StringBuilder()
        return onTempPage("Check: veins", CoreModelGraph(), report, { board ->
            board.dialogManager.openNotes("monifactory/oil")
            board.dialogManager.notesDialog!!.follow(ClientNoteText.VEINS)
        }, { board ->
            val dialog = board.dialogManager.veinsDialog!!
            for (v in dialog.veins) {
                report.append("${v.place} ${v.fluid.displayName} ${v.min}-${v.max}, lowest ${v.lowest}: " + FluidVeins.rigs().joinToString { rig ->
                    v.pump(v.max, 100.0, rig, Toggle.OFF).let { "${rig.tier} ${fmt("%.0f", it.now)} mB/s for ${fmt("%.1f", it.seconds / 3600)} h" }
                } + dialog.ways(v).joinToString("") { (plan, worth) -> " | ${plan.fuels} ${plan.way.tier}: ${fmt("%.2f", worth)} EU/t for 1 mB/s" } + "\n")
            }
        }) { board, pictures ->
            val dialog = board.dialogManager.veinsDialog!!
            pictures.add(picture(out, "full"))
            // As big as it gets in a small game window.
            onGame { dialog.fitSize(325, 240) }
            Thread.sleep(300)
            pictures.add(picture(out, "small"))
            onGame { dialog.fitSize(620, 350); dialog.pick(dialog.veins.first { it.fluid.id?.path == "oil_heavy" }); dialog.percentBox.value = "50"; dialog.boost = Toggle.ON; dialog.rig = Voltage.EV }
            Thread.sleep(300)
            pictures.add(picture(out, "half"))
            onGame { dialog.boost = Toggle.OFF; dialog.rig = Voltage.MV; dialog.veins.firstOrNull { it.lowest == 0 }?.let(dialog::pick) }
            Thread.sleep(300)
            pictures.add(picture(out, "dry"))
            onGame { dialog.close(); board.dialogManager.notesDialog!!.close() }
        }
    }

    /** Power Options: every line that makes a fuel with what it takes and leaves for 1,000 EU/t, the pop-up on a page with Benzene left over, and a line put down. */
    fun powerOptions(out: Path): String {
        val g = CoreModelGraph()
        val maker = machine(g, "gtceu:hv_distillery", "Benzene", 1.0, 0.0, 0.0, "gtceu:wood_dust", "gtceu:iron_dust")
        maker.clearOutputs()
        maker.addOutput(CoreModelRecipe.Stack.fluid(id("gtceu:benzene"), "Benzene", 400.0))
        val report = StringBuilder()
        return onTempPage("Check: power options", g, report, { board ->
            val start = System.nanoTime()
            PowerLines.version = -1
            PowerLines.load()
            report.append("${PowerLines.ways.size} lines and ${PowerLines.plain.size} fuels read in ${(System.nanoTime() - start) / 1_000_000} ms\n")
            board.dialogManager.openPowerOptions(Voltage.MV)
        }, {
            fun rates(stacks: Map<CoreModelRecipe.Stack, Double>, scale: Double) = stacks.entries.joinToString { (stack, rate) -> fmt("%.4g", rate * scale) + " " + stack.id!!.path }
            for (way in PowerLines.ways) {
                val plan = PowerLines.plan(way, 1000.0, way.tier)
                if (plan == null) { report.append("NO POWER ${way.tier} ${way.from.id}: uses ${way.uses}, gives ${rates(way.gives, 1.0)}\n"); continue }
                report.append("${way.tier} ${rates(way.takes, plan.scale)} -> ${rates(way.gives, plan.scale)} | makes ${fmt("%.0f", plan.made)}, uses ${fmt("%.0f", plan.made - 1000)} | " +
                    (plan.machines + plan.generators).entries.joinToString { (icon, count) -> "${icon.path} x$count" } + "\n")
            }
            for (tier in listOf(Voltage.LV, Voltage.HV, Voltage.EV, Voltage.LuV, Voltage.UHV)) {
                report.append("$tier: ${PowerLines.optionsAt(tier).groupBy { it.machine }.entries.joinToString { (machine, list) -> "${machine.path} ${fmt("%.0f", list.maxOf { it.eut })} EU/t, ${list.size} fuels" }}\n")
            }
        }) { board, pictures ->
            val dialog = board.dialogManager.powerDialog!!
            onGame { dialog.wantedBox.value = "500" }
            Thread.sleep(400)
            pictures.add(picture(out, "mv"))
            onGame { dialog.planScroll.moveTo(dialog.planScroll.max()) }
            Thread.sleep(300)
            pictures.add(picture(out, "mv-next-tier"))
            for ((name, shelf) in listOf("mine" to ClientDialogPower.Shelf.MINE, "fuels" to ClientDialogPower.Shelf.FUELS)) {
                onGame { dialog.picked = ClientDialogPower.Pick(shelf, null) }
                Thread.sleep(300)
                pictures.add(picture(out, name))
            }
            onGame { dialog.tier = Voltage.EV; dialog.wantedBox.value = "8000"; dialog.picked = ClientDialogPower.Pick(ClientDialogPower.Shelf.FROM, PowerLines.ways.first { it.from.id?.path == "oak_log" }.from) }
            Thread.sleep(300)
            pointTo(board, dialog.planScroll.x + 150.0, dialog.planScroll.y + 12.0)
            Thread.sleep(300)
            pictures.add(picture(out, "ev-logs"))
            onGame {
                val plan = dialog.plans[0]
                dialog.place(plan)
                val sum = CoreSolverSummary.computeSummary(board.graph)
                report.append("Placed ${plan.fuels} from ${plan.way.from.id?.path}: ${board.graph.nodes.size - 1} cards, ${board.graph.connections.size} wires, page uses ${fmt("%.0f", sum.totalEUt)} EU/t (expected -8000 and what the Distillery uses)\n")
                for (n in board.graph.nodes) { if (!n.isJunction && n.efficiency < 0.999) report.append("SLOW ${n.machineDisplayName} ${fmt("%.3f", n.efficiency)}\n") }
            }
            Thread.sleep(600)
            pictures.add(picture(out, "placed"))
            onGame {
                board.actionHandler.undo()
                report.append("After undo: ${board.graph.nodes.size} cards, ${board.graph.connections.size} wires (expected 1 and 0)\n")
            }
        }
    }

    /** Ore Routes: iron at LV and HV (the byproducts per ore are in our ore notes), ruby's gems, what gives gallium, and a route put on the board and undone. */
    fun oreRoutes(out: Path): String {
        val report = StringBuilder()
        return onTempPage("Check: ore routes", CoreModelGraph(), report, { it.dialogManager.openOreRoutes("iron") }, { board ->
            val dialog = board.dialogManager.oreRoutesDialog!!
            report.append("Ores: ${dialog.ores.size}; without a route: ${dialog.ores.filter { o -> OreRoutes.MOVES.none { m -> m.from == OreRoutes.Stage.RAW && OreRoutes.recipes(ClientSearch.Source(), m).any { sr -> sr.inputIds!!.any { m.from.isStage(it, o.material) } } } }.map { it.name }}\n")
            for (tier in listOf(Voltage.LV, Voltage.HV)) {
                report.append("Iron at $tier\n")
                for (r in OreRoutes(ClientSearch.Source(), "iron", tier).routes(1.0)) {
                    report.append("  ${r.graph.nodes.joinToString(" > ") { "${it.machineDisplayName} x${fmt("%.2f", it.machineCount)}" }}: byproducts ${fmt("%.2f", r.byproducts)}, ${r.machines} machines, ${fmt("%.0f", r.eut)} EU/t; ")
                    report.append("${r.perOre.joinToString { "${it.first.displayName} ${fmt("%.2f", it.second)}" }}; uses ${r.uses.joinToString { "${it.first.displayName} ${fmt("%.0f", it.second)}" }}\n")
                }
            }
            report.append("Expected byproducts, LV then HV: Macerator, Macerator, Centrifuge 0.22 / 0.64; with an Ore Washer 0.89 / 1.31; Thermal Centrifuge 0.67 / 1.09; both 1.33 / 1.75. Always 2 Iron Dust.\n")
        }) { board, pictures ->
            val dialog = board.dialogManager.oreRoutesDialog!!
            pictures.add(picture(out, "iron-lv"))
            onGame { dialog.tier = Voltage.HV; dialog.pick(dialog.ores.first { it.material == "ruby" }) }
            Thread.sleep(400)
            pictures.add(picture(out, "ruby-hv"))
            onGame {
                dialog.searchBox.value = "gallium"
                report.append("Gallium comes from: ${dialog.shownOres().map { it.name }}\n")
                dialog.pick(dialog.shownOres().first())
            }
            Thread.sleep(400)
            pictures.add(picture(out, "gallium"))
            onGame {
                val route = dialog.sorted().first()
                dialog.place(route)
                val summary = CoreSolverSummary.computeSummary(board.graph)
                report.append("Placed: ${board.graph.nodes.size} cards, ${board.graph.connections.size} wires, speeds ${board.graph.nodes.map { fmt("%.3f", it.efficiency) }} (expected 1 each); ")
                report.append("page makes ${summary.netOutputs.map { "${it.key.displayName} ${fmt("%.2f", it.value)}" }}, the row said ${route.perOre.map { "${it.first.displayName} ${fmt("%.2f", it.second)}" }}\n")
            }
            Thread.sleep(800)
            pictures.add(picture(out, "placed"))
            onGame {
                board.actionHandler.undo()
                report.append("After undo: ${board.graph.nodes.size} cards (expected 0)\n")
            }
        }
    }

    /**
     * Recipe search for "benzene": each row's time, power and tier label; then "oak log": fluid amounts on the icons; then Benzene for two wires: a template
     * picked from the first is a module of the player's for the second.
     */
    fun search(out: Path): String {
        val report = StringBuilder()
        val g = CoreModelGraph()
        val takers = List(2) { i ->
            machine(g, "gtceu:hv_chemical_reactor", "Benzene user", 1.0, 0.0, 400.0 * i, "gtceu:wood_dust", "gtceu:iron_dust").apply {
                clearInputs()
                addInput(CoreModelRecipe.Stack.fluid(id("gtceu:benzene"), "Benzene", 1000.0))
            }
        }
        return onTempPage("Check: search", g, report, { it.dialogManager.searchDialog!!.show("benzene") }, { board ->
            val dialog = board.dialogManager.searchDialog!!
            for (sr in dialog.rows.filterIsInstance<CoreModelRecipe.Searchable>().take(6)) {
                report.append("${sr.displayName}: ${dialog.rowInfo(sr).text} [${dialog.rowInfo(sr).tier ?: "no tier"}]\n")
            }
            report.append("Expected: a tier on every row with EU/t (64 EU/t is MV, 1.92k EU/t is EV)\n")
        }) { board, pictures ->
            pictures.add(picture(out, "search"))
            /** Greenhouse recipes: the water shows its amount like the logs do. */
            onGame {
                board.dialogManager.searchDialog!!.searchBox.value = "oak log"
                board.dialogManager.searchDialog!!.updateSearchResultsSynchronously("oak log")
            }
            pictures.add(picture(out, "search-fluids"))
            onGame {
                val dialog = board.dialogManager.searchDialog!!
                val tiers = ClientSearch.Cache.globalRecipes.filter { it.categoryId == "macerator" }.take(500).mapNotNull { dialog.rowInfo(it).tier }.groupingBy { it }.eachCount()
                report.append("Macerator recipes by tier label: ${tiers.toSortedMap()} (expected no ULV: the lowest Macerator is LV)\n")
                report.append("oak log: ${dialog.queryEngine.computeSearchResults("oak log", null, Toggle.OFF, null, null, Toggle.ON).tabs.joinToString { "${it.name} ${it.count}" }}\n")
                val all = ClientSearch.Cache.globalRecipes.filter { it.isSupported == Toggle.ON }
                report.append("Decoration hides ${all.count { ClientSearchFilter.Decoration.hides(it) }} of ${all.size} recipes (expected about 25,000, none of them for a real product)\n")
                val (hidden, kept) = all.partition { ClientSearchFilter.Decoration.hides(it) }
                val made = kept.flatMapTo(HashSet()) { it.outputIds.orEmpty().asList() }
                val lost = hidden.flatMap { it.outputIds.orEmpty().asList() }.filter { it !in made }.distinct()
                report.append("Things only hidden recipes make, by mod: ${lost.groupingBy { it.namespace }.eachCount()}\n")
                dialog.filterDialog.visible = Toggle.ON
            }
            Thread.sleep(300)
            pictures.add(picture(out, "search-filters"))
            onGame { board.dialogManager.searchDialog!!.filterDialog.visible = Toggle.OFF }
            /** With My tier on MV: what can be built first, the rest under Later with its reason. */
            val mine = CoreStorage.myTier
            for ((words, tier) in listOf("benzene" to Voltage.MV, "purified ore" to Voltage.ULV)) {
                onGame {
                    CoreStorage.myTier = tier
                    board.dialogManager.searchDialog!!.show(words)
                }
                val start = System.currentTimeMillis()
                while (ViewerEmi.Progression.known == null && System.currentTimeMillis() - start < 40_000) { Thread.sleep(100) }
                report.append("Tiers known after ${System.currentTimeMillis() - start} ms\n")
                onGame {
                    val dialog = board.dialogManager.searchDialog!!
                    dialog.updateSearchResultsSynchronously(words)
                    val split = dialog.rows.indexOf(ClientSearch.Query.Later)
                    report.append("My tier $tier, \"$words\": $split rows, then Later with ${dialog.rows.size - split - 1} (expected some under Later)\n")
                    for (row in dialog.rows.drop(split + 1).take(8)) {
                        val need = dialog.queryEngine.later(row)
                        val name = (row as? CoreModelRecipe.Searchable)?.let { "${it.recipeId} [${dialog.rowInfo(it).tier}]" }
                            ?: (row as? ClientSearch.Query.FamilyRow)?.family?.title ?: row.javaClass.simpleName
                        report.append("  $name: ${need?.tier} ${need?.input ?: "power"}\n")
                    }
                    val wrong = dialog.rows.take(maxOf(split, 0)).filterIsInstance<CoreModelRecipe.Searchable>()
                        .filter { maxOf(Voltage.LV, tier) < (dialog.rowInfo(it).tier ?: Voltage.LV) }
                    report.append("  Above the line but over $tier: ${wrong.size} (expected 0) ${wrong.take(3).joinToString { it.recipeId.toString() }}\n")
                    dialog.scroll.show(minOf(split + 2, dialog.rows.size - 1))
                }
                Thread.sleep(300)
                pictures.add(picture(out, "search-tier-${words.substringBefore(' ')}"))
            }
            onGame { board.dialogManager.searchDialog!!.let { it.mouseClicked(Mouse(it.layout().x + it.layout().w - 40.0, it.layout().y + 8.0, 0)) } }
            Thread.sleep(300)
            pictures.add(picture(out, "search-tier-list"))
            onGame {
                val menu = board.dialogManager.searchDialog!!.menu
                report.append("Tiers to pick: ${menu.items.size}, list open: ${menu.open} (expected 16, ON)\n")
            }
            val needs = ViewerEmi.Progression.known?.recipes.orEmpty().values
            report.append("Recipes with a known tier: ${needs.size}: ${needs.groupingBy { it.tier }.eachCount().toSortedMap()}\n")
            onGame {
                CoreStorage.myTier = mine
                board.dialogManager.searchDialog!!.hide()
            }
            for ((i, taker) in takers.withIndex()) {
                onGame {
                    val dialog = board.dialogManager.searchDialog!!
                    dialog.openForWire(OpenWire(Port(taker, Side.INPUT, 0), taker.posX - 80, taker.posY + 60, toggle(i == 1)))
                    val lines = dialog.rows.takeWhile { it !is CoreModelRecipe.Searchable }.map {
                        when (it) {
                            is ClientSearch.Query.ModuleRow -> "Module ${it.page.name}"
                            is ClientSearch.Query.TemplateRow -> "Template ${it.template.name} ${it.template.tier}"
                            else -> it.javaClass.simpleName
                        }
                    }
                    report.append("Wire ${i + 1}: ${lines.joinToString()}; lit row ${dialog.cursorIndex()}\n")
                }
                Thread.sleep(300)
                pictures.add(picture(out, "search-wire-${i + 1}"))
                onGame {
                    val dialog = board.dialogManager.searchDialog!!
                    val wanted = dialog.rows.firstOrNull { if (i == 0) it is ClientSearch.Query.TemplateRow else it is ClientSearch.Query.ModuleRow }
                    if (wanted == null) { report.append("NOTHING TO PICK\n") } else { dialog.pick(wanted) }
                    val card = board.graph.connections.firstOrNull { it.toNodeId == taker.id }?.let { board.graph.findNodeById(it.fromNodeId) }
                    report.append("Picked: ${card?.name}, module ${card?.isModule}, ×${card?.machineCount}, " +
                        "wires ${board.graph.connections.size}, search ${dialog.visible}\n")
                }
            }
            report.append("Expected: a template first, its module second and balanced to the wire; ${takers.size} wires, search OFF\n")
            onGame { board.actionHandler.fitToView() }
            Thread.sleep(400)
            pictures.add(picture(out, "search-wired"))
        }
    }

    /**
     * Recipe search for "crushed ore": recipes that repeat per material are one row each; a click lists the materials, "iron" narrows them and the pick lands
     * on the board.
     */
    fun families(out: Path): String {
        val report = StringBuilder()
        return onTempPage("Check: families", CoreModelGraph(), report, {
            /** A live push keeps the families the old code worked out. */
            CoreModelRecipe.Families.builtFor = -1
            it.dialogManager.searchDialog!!.show("crushed ore")
        }, { board ->
            val dialog = board.dialogManager.searchDialog!!
            for (row in dialog.rows.take(8)) {
                report.append(if (row is ClientSearch.Query.FamilyRow) "Family: ${row.family.title} [${row.family.members[0].categoryName}], ${row.materials} of ${row.family.materialCount} materials\n" else "Row: ${(row as? CoreModelRecipe.Searchable)?.displayName ?: row}\n")
            }
            report.append("Families in all: ${CoreModelRecipe.Families.members.values.distinctBy { it.family }.size} over ${CoreModelRecipe.Families.members.size} recipes, from ${CoreModelRecipe.Families.materials.size} material names\n")
            report.append("Expected: family rows such as Crushed Ore → Purified Ore [Ore Washer]\n")
            (dialog.rows.firstOrNull { it is CoreModelRecipe.Searchable } as? CoreModelRecipe.Searchable)?.let { sr ->
                report.append("First plain row: in ${sr.inputIds?.joinToString()}, out ${sr.outputIds?.joinToString()}, material ${CoreModelRecipe.Families.material(sr) { CoreModelRecipe.Families.materialsIn(it) }}\n")
            }
        }) { board, pictures ->
            val dialog = board.dialogManager.searchDialog!!
            pictures.add(picture(out, "families-folded"))
            val washing = dialog.rows.firstOrNull {
                it is ClientSearch.Query.FamilyRow && it.family.title.startsWith("Crushed") && it.family.title.contains("Purified")
            }
            if (washing == null) {
                report.append("No Crushed Ore → Purified Ore family row: stopped\n")
                onGame { dialog.hide() }
                return@onTempPage
            }
            onGame { dialog.pick(washing) }
            pictures.add(picture(out, "families-open"))
            onGame {
                report.append("Opened: ${dialog.openFamily?.title}, ${dialog.rows.size} rows listed\n")
                dialog.searchBox.value = "iron"
                dialog.updateSearchResultsSynchronously("iron")
                report.append("After typing iron: ${dialog.rows.filterIsInstance<CoreModelRecipe.Searchable>().take(4).joinToString { it.displayName }}\n")
            }
            pictures.add(picture(out, "families-iron"))
            onGame {
                dialog.pick(dialog.rows.first { it is CoreModelRecipe.Searchable })
                report.append("Placed: ${board.graph.nodes.joinToString { it.name + ": " + it.inputs.joinToString { s -> s.displayName } }} (expected one card taking Crushed Iron Ore)\n")
            }
        }
    }

    /** A card for any material from recipe search, then a source of Crushed Gold Ore wired into it: the card's names before and after. */
    fun generic(out: Path): String {
        val report = StringBuilder()
        val names = { n: CoreModelNode ->
            "${CoreSolverOres.cardName(n.parentGraph, n)}: in ${n.inputs.joinToString { CoreSolverOres.slotName(n, it, Side.INPUT) }}, out ${n.outputs.joinToString { CoreSolverOres.slotName(n, it, Side.OUTPUT) }}"
        }
        return onTempPage("Check: generic", CoreModelGraph(), report, {
            CoreModelRecipe.Families.builtFor = -1
            it.dialogManager.searchDialog!!.show("crushed ore")
        }, { board ->
            val dialog = board.dialogManager.searchDialog!!
            dialog.pick(dialog.rows.first { it is ClientSearch.Query.FamilyRow && it.family.title == "Crushed Ore → Purified Ore" })
            dialog.pick(dialog.rows.first { it is ClientSearch.Query.AnyMaterial })
            report.append("Placed: ${names(board.graph.nodes.first())}\n")
            report.append("Expected: Ore Washer (any Crushed Ore), in Crushed Ore and Water, out Purified Ore and byproducts\n")
        }) { board, pictures ->
            pictures.add(picture(out, "generic-any"))
            onGame {
                val node = board.graph.nodes.first()
                val source = supplyTile(board.graph, CoreModelRecipe.Stack.item(id("gtceu:crushed_gold_ore"), "Crushed Gold Ore", 1.0), Supply.FIXED_RATE,
                    node.posX - 260, node.posY + 40)
                board.rebuildWidgets()
                report.append("Slot takes the wire: ${ClientGuiWires.Connection.canWire(board.graph, source, 0, node, node.inputs.indexOfFirst { CoreSolverOres.Items.mentions(it.id, node.genericMaterial) })} (expected true)\n")
                board.actionHandler.wireIntoGeneric(source, 0, node, node.inputs.indexOfFirst { CoreSolverOres.Items.mentions(it.id, node.genericMaterial) },
                    "Crushed Gold Ore")
                report.append("After the wire: ${names(node)}; wires ${board.graph.connections.size} (expected the gold recipe with its own byproducts, 1 wire)\n")
            }
            pictures.add(picture(out, "generic-gold"))
        }
    }

    /** Switch Recipe on a Distillery: the products it can make, then the ways to make Benzene with their rate and power per unit, and a pick. */
    fun products(out: Path): String {
        val report = StringBuilder()
        return onTempPage("Check: products", CoreModelGraph(), report, { it.dialogManager.searchDialog!!.show("distillery") }, { board ->
            val dialog = board.dialogManager.searchDialog!!
            dialog.pick(dialog.rows.first { it is ClientSearch.Query.Machine })
            report.append("Switch Recipe open: ${dialog.switchTargetNode != null}; rows: ${dialog.rows.take(6).joinToString { (it as? ClientSearch.Query.ProductRow)?.let { p -> "${p.name} (${p.recipes})" } ?: it.javaClass.simpleName }}\n")
            report.append("Expected: product rows with their recipe counts\n")
        }) { board, pictures ->
            val dialog = board.dialogManager.searchDialog!!
            pictures.add(picture(out, "products-list"))
            val benzene = dialog.rows.firstOrNull { it is ClientSearch.Query.ProductRow && it.name == "Benzene" }
            if (benzene == null) {
                report.append("No Benzene row: stopped\n")
                onGame { dialog.hide() }
                return@onTempPage
            }
            onGame {
                dialog.pick(benzene)
                val ways = dialog.rows.filterIsInstance<CoreModelRecipe.Searchable>()
                for (sr in ways.take(6)) report.append("${sr.inputNames?.joinToString(" + ")}: ${dialog.productInfo(sr).text}\n")
                report.append("Fastest first: ${ways.map { dialog.productInfo(it).rate }.let { it == it.sortedDescending() }} (expected true)\n")
            }
            pictures.add(picture(out, "products-benzene"))
            onGame {
                val first = dialog.rows.first { it is CoreModelRecipe.Searchable } as CoreModelRecipe.Searchable
                val told = dialog.productInfo(first).rate
                val node = dialog.switchTargetNode!!
                dialog.pick(first)
                dialog.openForSwitch(node, Port(node, Side.INPUT, 0))
                report.append("Input tile clicked: \"${dialog.searchBox.value}\" gives ${dialog.rows.take(5).joinToString { (it as? ClientSearch.Query.ProductRow)?.name ?: it.javaClass.simpleName }} (expected what the first input makes)\n")
                dialog.openForSwitch(node, Port(node, Side.OUTPUT, node.outputs.indexOfFirst { it.displayName == "Benzene" }))
                report.append("Output tile clicked: product ${dialog.openProduct?.name}, ${dialog.rows.size} ways (expected Benzene and its ways)\n")
                dialog.hide()
                report.append("Picked ${node.name}: the row said ${fmt("%.3f", told)}/s for one machine, the card makes ${fmt("%.3f", node.getOutputSlotRate(node.outputs.indexOfFirst { it.displayName == "Benzene" }, RateBasis.NOMINAL) / node.machineCount)}/s (expected the same)\n")
            }
        }
    }

    /** The circuits note, which is a chart, and the production lines, which are buttons: each has to lead somewhere, so a misspelled :name: shows. */
    fun chart(out: Path): String {
        val report = StringBuilder()
        return onTempPage("Check: chart", CoreModelGraph(), report, { it.dialogManager.openNotes("monifactory/circuits") }, {}) { board, pictures ->
            val notes = board.dialogManager.notesDialog!!
            Thread.sleep(300)
            pictures.add(picture(out, "circuits"))
            for (page in get { notes.pages.filter { it.key.startsWith("monifactory/") && it.kind != ClientNotebook.PageKind.FOLDER }.map { it.key } }) {
                onGame { notes.go(page) }
                Thread.sleep(300)
                val name = page.removePrefix("monifactory/").replace('/', '-')
                pictures.add(picture(out, name))
                for (screen in 1..3) {
                    if (get { notes.pageScroll.max() } <= notes.pageScroll.h * (screen - 1)) break
                    onGame { notes.pageScroll.moveTo(notes.pageScroll.h * screen) }
                    Thread.sleep(300)
                    pictures.add(picture(out, "$name-$screen"))
                }
            }
            for (page in listOf("wood-and-plants", "late-game", "platinum-group")) {
                onGame { notes.go("gtnh/flowcharts/$page") }
                Thread.sleep(300)
                pictures.add(picture(out, page))
                onGame { notes.pageScroll.moveTo(400) }
                Thread.sleep(300)
                pictures.add(picture(out, "$page-lower"))
            }
            val arrow = notes.laidOut!!.placed.first { "EU/t" in it.word.tip.orEmpty() }
            onGame { notes.pageScroll.moveTo(arrow.y - 80) }
            Thread.sleep(300)
            notes.pageScroll.let { pointTo(board, it.x + arrow.x + 20.0, it.y - it.offset + arrow.y + 14.0) }
            Thread.sleep(300)
            pictures.add(picture(out, "map-tooltip"))
            onGame { notes.go("monifactory/veins") }
            Thread.sleep(300)
            pictures.add(picture(out, "veins"))
            val material = notes.laidOut!!.placed.first { it.word.link.orEmpty().startsWith(ClientNoteText.PICK) && "Iron" in it.word.link!! }
            onGame { notes.follow(material.word.link!!) }
            Thread.sleep(300)
            pictures.add(picture(out, "veins-iron"))
            onGame {
                notes.follow(material.word.link!!)
                for (place in listOf("Overworld", "Nether")) notes.follow(ClientNoteText.PICK + "Where+=" + place)
            }
            Thread.sleep(300)
            pictures.add(picture(out, "veins-places"))
            val copper = get { notes.laidOut!!.placed.first { it.word.link.orEmpty().startsWith(ClientNoteText.PICK) && "Copper" in it.word.link!! }.word.link!! }
            onGame { notes.follow(copper) }
            Thread.sleep(300)
            pictures.add(picture(out, "veins-places-copper"))
            onGame { notes.go("monifactory/lines") }
            Thread.sleep(300)
            pictures.add(picture(out, "lines"))
            val buttons = notes.laidOut!!.placed.filter { it.word.height == ClientNoteText.ENTRY_H }
            report.append("Buttons: ${buttons.size}, leading nowhere: ${buttons.count { it.word.link == null }} (expected 0)\n")
            val button = buttons.first { it.word.tip.orEmpty().startsWith("Epoxy") }
            onGame { notes.pageScroll.moveTo(button.y - 80) }
            Thread.sleep(300)
            notes.pageScroll.let { pointTo(board, it.x + button.x + 20.0, it.y - it.offset + button.y + 14.0) }
            Thread.sleep(300)
            pictures.add(picture(out, "lines-epoxy"))
            onGame { notes.pageScroll.moveTo(notes.pageScroll.max()) }
            Thread.sleep(300)
            pictures.add(picture(out, "lines-automation"))
            onGame { notes.go("gtnh/lines") }
            Thread.sleep(300)
            pictures.add(picture(out, "lines-gtnh"))
            onGame { notes.pageScroll.moveTo(notes.pageScroll.max()) }
            Thread.sleep(300)
            pictures.add(picture(out, "lines-gtnh-automation"))
            onGame { notes.close() }
        }
    }

    /** Notes: the power guide, how to write, a manual page, and a note of the player's with a link and a ticked box, read, edited, and with the symbols. */
    fun notes(out: Path): String {
        val g = CoreModelGraph()
        machine(g, "gtceu:pyrolyse_oven", "Pyrolyse Oven", 1.0, 0.0, 0.0, "minecraft:dark_oak_log", "minecraft:charcoal")
        val report = StringBuilder()
        val file = ClientNotebook.Shelf.write(null, "Check note", "At 10:30:15 a < b.\n\n- [ ] :mv: **Build** the :gtceu:pyrolyse_oven: oven\n- [x] {orange done}, see [power](power)")
        try {
            return onTempPage("Check: notes", g, report, {}, {}) { board, pictures ->
                val notes = board.dialogManager.notesDialog!!
                val shots = listOf<Pair<String, () -> Unit>>("power" to { board.dialogManager.openNotes("power") }, "power-bars" to { notes.pageScroll.offset = 230 },
                    "power-link" to {
                        notes.follow("open:power:hv:nitrobenzene")
                        val power = board.dialogManager.powerDialog!!
                        if (PowerLines.load()) power.refresh()
                        report.append("Power link: ${power.tier}, \"${power.searchBox.value}\", ${power.plans.size} rows (expected HV, nitrobenzene, 2 or more)\n")
                    }, "writing" to { board.dialogManager.powerDialog!!.close(); notes.go("writing") }, "oil" to { notes.go("monifactory/oil") }, "ores" to { notes.go("monifactory/ores") },
                    "ores-routes" to { notes.pageScroll.offset = 200 }, "parts" to { notes.go("monifactory/parts") },
                    "manual" to { notes.go("manual/wiring") }, "multiblocks" to { notes.go("monifactory/multiblocks") },
                    "multiblocks-power" to { notes.follow(ClientNoteText.PICK + "Kind={yellow Power}") },
                    "multiblocks-ev" to { notes.follow(ClientNoteText.PICK + "Stage=:ev:") }, "multiblocks-typed" to {
                        notes.follow(ClientNoteText.PICK + "=")
                        notes.filterBox.value = "ore wash"
                    },
                    "stages" to { notes.go("gtnh/stages") }, "stages-grids" to { notes.pageScroll.offset = 300 }, "stages-milestones" to { notes.pageScroll.offset = 640 },
                    "stages-credit" to { notes.pageScroll.offset = 9999 }, "mods" to { notes.go("gtnh/mods") }, "logistics" to { notes.go("gtnh/logistics") },
                    "logistics-middle" to { notes.pageScroll.offset = 330 }, "logistics-end" to { notes.pageScroll.offset = 9999 },
                    "transport" to { notes.go("gtnh/transport") }, "transport-2" to { notes.pageScroll.offset = 520 },
                    "transport-3" to { notes.pageScroll.offset = 1040 }, "transport-end" to { notes.pageScroll.offset = 9999 }, "mine" to {
                        notes.go(ClientNotebook.Shelf.keyOf(file))
                        notes.follow(ClientNoteText.TICK + 2)
                        report.append("Ticked: ${"- [x] :mv:" in notes.page.text} (expected true)\n")
                    }, "editor" to {
                        notes.edit()
                    }, "symbols" to {
                        notes.type("Typed :benzene: ")
                        notes.picking = Toggle.ON
                    }, "symbols-found" to { notes.symbolBox.value = "turbine" })
                for ((name, step) in shots) {
                    onGame { step() }
                    Thread.sleep(500)
                    pictures.add(picture(out, name))
                }
                onGame {
                    notes.stopEditing()
                    report.append("Saved: ${"Typed :benzene:" in java.nio.file.Files.readString(file)} (expected true)\n")
                    notes.follow("power")
                    report.append("Link leads to: ${notes.page.key} (expected power)\n")
                    notes.close()
                }
            }
        } finally { java.nio.file.Files.deleteIfExists(file) }
    }

    /** Notes' folders: a note is dragged into a new one, which is then renamed and deleted; the note ends in My Notes. */
    fun noteFolders(out: Path): String {
        val report = StringBuilder()
        val shelf = ClientNotebook.Shelf
        val note = shelf.write(null, "Check dragged note", "- [ ] one")
        val made = ArrayList<Path>()
        fun files() = java.nio.file.Files.walk(shelf.folder).use { all -> all.map { shelf.folder.relativize(it).toString().replace('\\', '/') }.toList() }
        try {
            return onTempPage("Check: note folders", CoreModelGraph(), report, {}, {}) { board, pictures ->
                val notes = board.dialogManager.notesDialog!!
                fun shot(name: String) {
                    Thread.sleep(400)
                    pictures.add(picture(out, name))
                }
                fun rowY(key: String) = notes.listScroll.let { it.y - it.offset + notes.rows().indexOfFirst { row -> row.first.key == key } * ClientNotebook.ROW_H + 8.0 }
                onGame {
                    board.dialogManager.openNotes(shelf.keyOf(note))
                    notes.newFolder()
                    made.add(notes.renaming!!.file!!)
                }
                shot("naming")
                onGame {
                    notes.renameBox.value = "Check: Steel?"
                    notes.keyPressed(Key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER))
                    made.add(shelf.folder.resolve("Check Steel"))
                }
                val steel = shelf.folderKey(made[1])
                report.append("Named: ${notes.pages.any { it.key == steel }} (expected true)\n")
                shot("named")
                val x = notes.listScroll.x + 60.0
                onGame {
                    notes.mouseClicked(Mouse(x, rowY(shelf.keyOf(note))))
                    notes.mouseDragged(Mouse(x + 10, rowY(steel)))
                }
                shot("dragging")
                // A click while the drag still hangs, as when its release went missing: this crashed the game once.
                onGame { notes.mouseClicked(Mouse(x, rowY("monifactory/ores"))) }
                Thread.sleep(200)
                report.append("A click ends a stuck drag: ${notes.dragging == Toggle.OFF} (expected true)\n")
                onGame {
                    notes.mouseClicked(Mouse(x, rowY(shelf.keyOf(note))))
                    notes.mouseDragged(Mouse(x + 10, rowY(steel)))
                }
                onGame { notes.mouseReleased(Mouse(x + 10, rowY(steel))) }
                shot("dropped")
                report.append("In the folder: ${"Check Steel/check-dragged-note.md" in files()} (expected true), still open: ${notes.page.title}\n")
                onGame {
                    notes.mouseClicked(Mouse(x, rowY(steel)))
                    notes.openFolderMenu(notes.ownFolder(steel)!!)
                }
                shot("folded")
                onGame {
                    notes.menu.open = Toggle.OFF
                    notes.deleteFolder(notes.ownFolder(steel)!!)
                }
                shot("delete")
                onGame { board.dialogManager.confirmDialog!!.enter() }
                report.append("Back in My Notes: ${"check-dragged-note.md" in files()} (expected true), folder gone: ${"Check Steel" !in files()} (expected true)\n")
                onGame { notes.go("manual") }
                shot("manual")
                report.append("The manual opens on: ${notes.page.key} (expected manual/basics)\n")
                onGame { notes.go("manual/search") }
                Thread.sleep(200)
                val third = notes.laidOut!!.sections[2]
                onGame { notes.mouseClicked(Mouse(notes.sectionScroll.x + 40.0, notes.sectionScroll.y + 2 * ClientNotebook.ROW_H + 8.0, 0)) }
                shot("sections")
                report.append("Sections: ${notes.laidOut!!.sections.size}, a click lights ${notes.jumped?.title} (expected ${third.title}), page scrolled to ${notes.pageScroll.offset} of ${third.y}\n")
                onGame { notes.close() }
            }
        } finally {
            // Never "made + note": a Path is a list of its folder names, and those would be deleted.
            for (file in listOfNotNull(note, made.getOrNull(1)?.resolve(note.fileName)) + made) java.nio.file.Files.deleteIfExists(file)
        }
    }

    /** Switch Recipe as the first pop-up of a new screen: the whole machine name shows in the search box. */
    fun switch(out: Path): String {
        val g = CoreModelGraph()
        val oven = machine(g, "gtceu:pyrolyse_oven", "Pyrolyse Oven", 1.0, 0.0, 0.0, "minecraft:dark_oak_log", "minecraft:charcoal")
        val report = StringBuilder()
        return onTempPage("Check: switch", g, report, { it.dialogManager.searchDialog!!.openForSwitch(oven) }, {
            report.append("The box holds \"${it.dialogManager.searchDialog!!.searchBox.value}\": the picture must show all of it\n")
        }) { board, pictures ->
            pictures.add(picture(out, "switch"))
            onGame { board.dialogManager.searchDialog!!.hide() }
        }
    }

    /** Set How Much to Take: a module short of logs is set to 8 logs/s, and Balance fits the machine before it to that. */
    fun inputrate(out: Path): String {
        val g = CoreModelGraph()
        val grower = machine(g, "gtceu:lv_chemical_reactor", "Grower", 1.0, 0.0, 0.0, "minecraft:bone_meal", "minecraft:oak_log")
        val oven = machine(g, "gtceu:lv_chemical_reactor", "Oven", 65.3, W + 100, 0.0, "minecraft:oak_log", "minecraft:charcoal")
        val press = machine(g, "gtceu:lv_chemical_reactor", "Press", 65.3, 2 * W + 200, 0.0, "minecraft:charcoal", "minecraft:diamond")
        g.addConnection(grower.id, 0, oven.id, 0)
        g.addConnection(oven.id, 0, press.id, 0)
        val report = StringBuilder()
        return onTempPage("Check: inputrate", g, report, { board ->
            board.selectNode(oven.id, Toggle.OFF)
            board.selectNode(press.id, Toggle.ON)
            board.toolbarWidget.actionHandler.performGroupIntoModule()
            board.clearSelection()
            board.actionHandler.fitToView()
        }, { board ->
            val module = g.nodes.first { it.isModule }
            report.append("Module takes ${fmt("%.3f", module.getInputSlotRate(0, RateBasis.NOMINAL))}/s at ×${module.machineCount}, short\n")
            val menu = board.canvasHandler.ctx.contextMenu
            menu.openForPort(board.width / 2.0, 60.0, board.findWidgetForNode(grower)!!, Side.OUTPUT, 0)
            report.append("Output menu starts with \"${menu.items[0].label}\"\n")
            menu.openForPort(board.width / 2.0, 60.0, board.findWidgetForNode(module)!!, Side.INPUT, 0)
            report.append("Input menu starts with \"${menu.items[0].label}\"\n")
        }) { board, pictures ->
            pictures.add(picture(out, "inputrate-menu"))
            onGame {
                val menu = board.canvasHandler.ctx.contextMenu
                menu.items[0].action!!()
                menu.close()
                board.dialogManager.targetOutputRateDialog!!.rateEditBox.value = "8/s"
            }
            Thread.sleep(300)
            pictures.add(picture(out, "inputrate-dialog"))
            onGame {
                val module = g.nodes.first { it.isModule }
                board.dialogManager.targetOutputRateDialog!!.applyRate(Toggle.ON)
                report.append("After: takes ${fmt("%.4f", module.getInputSlotRate(0, RateBasis.NOMINAL))}/s (expected 8), ×${module.machineCount}; the grower makes ")
                report.append("${fmt("%.4f", grower.getOutputSlotRate(0, RateBasis.NOMINAL))}/s with ×${grower.machineCount} (expected 8 or just over)\n")
            }
            Thread.sleep(400)
            pictures.add(picture(out, "inputrate-after"))
            onGame {
                board.actionHandler.undo()
                report.append("After undo: ${g.nodes.map { it.machineCount }} (expected 1 and 1)\n")
            }
        }
    }

    /** What a module is named after: the end of its line by itself, another slot when picked in the slot menu, on its card and on its page. */
    fun modulemain(out: Path): String {
        val g = CoreModelGraph()
        // Not a Macerator: its second output is locked at LV.
        val oven = machine(g, "gtceu:lv_chemical_reactor", "Oven", 1.0, 0.0, 0.0, "minecraft:oak_log", "minecraft:charcoal")
        oven.addOutput(CoreModelRecipe.Stack.fluid(id("gtceu:wood_tar"), "Wood Tar", 100.0))
        val still = CoreModelNode.create(id("gtceu:lv_ore_washer"), "Still", 100.0, 30.0, Voltage.LV)
        still.addInput(CoreModelRecipe.Stack.fluid(id("gtceu:wood_tar"), "Wood Tar", 100.0))
        still.addOutput(CoreModelRecipe.Stack.fluid(id("gtceu:benzene"), "Benzene", 40.0))
        still.setPos(W + 100, 0.0)
        g.addNode(still)
        g.addConnection(oven.id, 1, still.id, 0)
        val report = StringBuilder()
        return onTempPage("Check: modulemain", g, report, { board ->
            board.selectNode(oven.id, Toggle.OFF)
            board.selectNode(still.id, Toggle.ON)
            board.toolbarWidget.actionHandler.performGroupIntoModule()
            board.clearSelection()
            board.actionHandler.fitToView()
        }, {
            report.append("By itself: ${g.nodes.single().name} (expected -> Benzene)\n")
            report.append("All modules: ${CoreStorage.pageManager.pages.filter { it.isModuleSubPage }.map { it.name }}\n")
        }) { board, pictures ->
            val menu = board.canvasHandler.ctx.contextMenu
            val card = g.nodes.single()
            fun open(node: CoreModelNode, item: String) = menu.openForPort(board.width / 2.0, 60.0, board.findWidgetForNode(node)!!, Side.OUTPUT, node.outputs.indexOfFirst { it.id?.path == item })
            fun pick(): String = menu.items.last { it.label?.contains("Main") == true }.let { row -> row.action!!(); menu.close(); row.label!! }
            onGame { open(card, "charcoal") }
            Thread.sleep(300)
            pictures.add(picture(out, "modulemain-menu"))
            onGame {
                report.append("\"${pick()}\" on Charcoal: ${card.name} (expected -> Charcoal)\n")
                open(card, "charcoal")
                report.append("\"${pick()}\": ${card.name} (expected -> Benzene)\n")
                board.openModuleSubPage(card)
                board.actionHandler.fitToView()
                open(oven, "charcoal")
            }
            Thread.sleep(300)
            pictures.add(picture(out, "modulemain-page"))
            onGame {
                report.append("On its page \"${pick()}\": ${CoreStorage.pageManager.activePage.name}, card ${card.name} (expected -> Charcoal)\n")
                board.returnToParentPage()
            }
        }
    }

    /** Switch Recipe on a Combustion Generator, whose recipes make only power: a row per fuel, and a click on an input tile keeps its fuel. */
    fun fuels(out: Path): String {
        val report = StringBuilder()
        return onTempPage("Check: fuels", CoreModelGraph(), report, { it.dialogManager.searchDialog!!.show("combustion generator") }, { board ->
            val dialog = board.dialogManager.searchDialog!!
            dialog.pick(dialog.rows.first { it is ClientSearch.Query.Machine })
            report.append("Search \"${dialog.searchBox.value}\": ${dialog.rows.size} rows: ${dialog.rows.take(12).joinToString { (it as? CoreModelRecipe.Searchable)?.inputNames?.joinToString("+") ?: it.javaClass.simpleName }} (expected the fuels)\n")
        }) { board, pictures ->
            val dialog = board.dialogManager.searchDialog!!
            pictures.add(picture(out, "fuels"))
            onGame {
                val node = dialog.switchTargetNode!!
                dialog.pick(dialog.rows.last { it is CoreModelRecipe.Searchable })
                report.append("Picked the last one: ${node.name}, burns ${node.inputs.map { it.displayName }}\n")
                dialog.openForSwitch(node, Port(node, Side.INPUT, 0))
                report.append("Input tile clicked: \"${dialog.searchBox.value}\" gives ${dialog.rows.size} rows (expected 1 or more)\n")
                dialog.hide()
            }
        }
    }

    /** Recipe search for "ebf": the machine rows, then a click on the first places the machine and lists its recipes. */
    fun machine(out: Path): String {
        val report = StringBuilder()
        return onTempPage("Check: machine", CoreModelGraph(), report, { it.dialogManager.searchDialog!!.show("ebf") }, { board ->
            val dialog = board.dialogManager.searchDialog!!
            for (row in dialog.rows.take(4)) {
                report.append(if (row is ClientSearch.Query.Machine) "Machine: ${row.name} (${row.count} recipes, first ${row.first.displayName})\n"
                    else "Recipe: ${(row as CoreModelRecipe.Searchable).displayName}\n")
            }
            report.append("Expected: Electric Blast Furnace as the first row\n")
            dialog.pick(dialog.rows[0])
            val node = board.graph.nodes.first()
            report.append("Placed: ${node.name}; recipe list open for it: ${dialog.switchTargetNode === node} (expected true), ${dialog.rows.size} rows listed\n")
            report.append("Head row name: ${CoreSolverOres.headName(node)} (expected the machine alone)\n")
        }) { board, pictures ->
            pictures.add(picture(out, "machine"))
            onGame { board.dialogManager.searchDialog!!.hide() }
        }
    }

    /**
     * Machine settings, worked with real clicks: an EBF's part boxes and both pickers, its pattern, a machine with a parallel hatch, a distillation tower and a
     * single block.
     */
    fun multiblock(out: Path): String {
        val report = StringBuilder()
        val stats = { n: CoreModelNode ->
            "tier ${n.targetTier}, ${n.overclockResult.overclocks} OC, ${fmt("%.2f s", n.role.effectiveDurationSeconds)}, ${fmt("%.0f EU/t", n.overclockResult.eut)}"
        }
        return onTempPage("Check: multiblock", CoreModelGraph(), report, { it.dialogManager.searchDialog!!.show("ebf") },
            { openFirst(it) }) { board, pictures ->
            val dialog = get { board.dialogManager.machineConfigDialog!! }
            val parts = dialog.partsView
            val node = get { dialog.node!! }
            val shot = { name: String ->
                Thread.sleep(300)
                pictures.add(picture(out, name))
            }
            val list = {
                get {
                    parts.boxes(node).joinToString(", ") {
                        "${it.addon.id.substringAfter(':')}${if (it.origin == ClientDialogAddons.Parts.Origin.AUTO) " (auto)" else ""}${if (it.carries.isEmpty()) "" else " [${it.carries.joinToString { s -> s.displayName }}]"}"
                    }
                }
            }
            // Clicks what was drawn there last: find gets the clickable areas, in the pop-up's own coordinates. It runs on the game thread, where get would
            // wait for itself
            val click = { button: Int, find: (List<ClientDialog.Kit.Hit>) -> ClientDialog.Kit.Hit ->
                Thread.sleep(300)
                onGame {
                    val h = find(dialog.kit.hits)
                    val zoom = dialog.zoom
                    dialog.mouseClicked(Mouse((h.x + h.w / 2.0 - board.width / 2) * zoom + board.width / 2,
                        (h.y + h.h / 2.0 - board.height / 2) * zoom + board.height / 2, button))
                }
                Thread.sleep(300)
            }
            // The box of the nth part of a slot; it knows where it was drawn
            val boxOf = { slot: ClientDialogAddons.Slot, nth: Int -> parts.boxes(node).filter { it.slot == slot }[nth] }
            // Scrolls the columns so that box is whole
            val reveal = { slot: ClientDialogAddons.Slot, nth: Int ->
                onGame { boxOf(slot, nth).let { parts.scroll.show(it.y - parts.scroll.y + parts.scroll.offset(), parts.heightOf(it)) } }
            }
            // Opens the energy box's dropdown: 0 tier, 1 type, 2 amount
            val energyField = { i: Int ->
                reveal(ClientDialogAddons.Slot.ENERGY, 0)
                click(0) { hits ->
                    boxOf(ClientDialogAddons.Slot.ENERGY, 0).let { b -> hits.first {
                        it.x == b.x + ClientDialogAddons.Parts.FIELDS_X && it.y == b.y + ClientDialogAddons.Parts.FIELDS_Y + i * ClientDialogAddons.Parts.FIELD_STEP
                    } }
                }
            }
            val setTier = { slot: ClientDialogAddons.Slot, nth: Int, tier: Voltage ->
                reveal(slot, nth)
                if (slot == ClientDialogAddons.Slot.ENERGY) { energyField(0) }
                else { click(0) { hits -> boxOf(slot, nth).let { b -> hits.first { it.h == 14 && it.x == b.x + 4 && it.y == b.y + 3 } } } }
                click(0) { hits ->
                    hits.filter { it.h == ClientDialogAddons.Parts.TIER_H }[parts.picker!!.rows.indexOfFirst { it.tier == tier }]
                }
            }
            val setKind = { slot: ClientDialogAddons.Slot, word: String ->
                reveal(slot, 0)
                click(1) { hits -> boxOf(slot, 0).let { b -> hits.first { it.x == b.x && it.y == b.y } } }
                if (word == "me_input_bus") shot("kinds")
                click(0) { hits ->
                    hits.filter { it.h == ClientDialogAddons.Parts.KIND_H }[parts.picker!!.rows.indexOfFirst { it.addon!!.id.contains(word) }]
                }
            }
            shot("before")
            report.append("Nothing chosen: ${stats(node)}\n  boxes: ${list()}\n  parts list: ${get { CoreMods.getAdapterForNode(node).resolveStructureParts(node, Toggle.OFF).joinToString { "${it.amount}x ${it.itemId?.path}" } }}\n")
            click(0) { hits -> hits.first { it.h == 18 && it.y >= parts.scroll.y } }
            report.append("An energy hatch added: ${stats(node)}\n  boxes: ${list()}\n")
            // Picks the energy hatches' type, then how many
            val setEnergy = { count: Int, amps: Int, name: String ->
                for (i in 1..2) {
                    energyField(i)
                    shot(name + (if (i == 1) "_type" else "_amount"))
                    onGame { for (r in parts.picker!!.rows) report.append("  ${r.tier} ${r.lead} ${r.name}: ${r.info}\n") }
                    click(0) { hits ->
                        hits.filter { it.h == if (i == 1) ClientDialogAddons.Parts.KIND_H else ClientDialogAddons.Parts.TIER_H }[parts.picker!!.rows.indexOfFirst {
                            it.lead == if (i == 1) "${amps}A" else "$count"
                        }]
                    }
                }
            }
            setEnergy(2, 2, "energy")
            report.append("Two of 2A: ${stats(node)}\n  boxes: ${list()}\n")
            energyField(0)
            shot("tiers")
            onGame { dialog.keyPressed(Key(GLFW.GLFW_KEY_ESCAPE)) }
            report.append("Esc closed only the picker: ${get { dialog.isVisible && parts.picker == null }} (expected true)\n")
            setTier(ClientDialogAddons.Slot.ENERGY, 0, Voltage.HV)
            report.append("Both HV: ${stats(node)} (expected EV, 2 OC, 1920 EU/t)\n")
            setEnergy(1, 2, "energy_hv")
            report.append("Back to one: ${stats(node)}, ${get { parts.energyHatches(node).size }} hatch (expected HV, 1)\n")
            setEnergy(2, 2, "energy_hv2")
            setKind(ClientDialogAddons.Slot.ITEM_IN, "me_input_bus")
            setKind(ClientDialogAddons.Slot.MAINTENANCE, "configurable")
            setTier(ClientDialogAddons.Slot.MUFFLER, 0, Voltage.IV)
            report.append("ME input bus, configurable maintenance, IV muffler: ${stats(node)}\n  boxes: ${list()}\n  tabs: ${get { dialog.addonCatalogView.categories(node).joinToString { it?.name() ?: "PARTS" } }}\n")
            shot("after")
            for ((i, name) in listOf("Lowest", "HV").withIndex()) {
                onGame { parts.picker = ClientDialogAddons.Parts.Picker("", 60, 60, parts.groupRows(node, ClientDialogAddons.Column.OUTPUT)) }
                shot("group_$name")
                click(0) { hits ->
                    hits.filter { it.h == ClientDialogAddons.Parts.TIER_H }[parts.picker!!.rows.indexOfFirst { if (i == 0) it.tier == null else it.tier == Voltage.HV }]
                }
                report.append("Outputs to $name: ${list()}\n")
            }
            onGame {
                dialog.setSelectedCategory(CoreCatalogAddon.Category.STRUCTURE)
                val layout = CompatGregtechMultiblocks.Patterns.layout(node.machineIcon)
                report.append("Pattern slices: ${layout?.slices?.joinToString(" | ") { it.joinToString("/") }}\n")
                for (l in layout?.legend.orEmpty()) {
                    report.append("  ${l.letter} ${l.role} x${l.count}: ${dialog.structureView.describe(l).joinToString("; ")}\n")
                }
            }
            shot("structure")
            for (name in listOf("distillation tower", "centrifuge", "macerator")) {
                onGame {
                    dialog.close()
                    board.dialogManager.searchDialog!!.show(name)
                }
                Thread.sleep(1000)
                onGame {
                    openFirst(board)
                    val n = dialog.node!!
                    if (n.isMultiblock) {
                        for (i in 1..12) n.addOutput(CoreModelRecipe.Stack.fluid(id("minecraft:water"), "Water", 10.0 * i))
                        dialog.changed()
                    }
                    report.append("${n.name}: multiblock ${n.isMultiblock}, ${if (parts.shows(n)) parts.boxes(n).size else 0} boxes, steam single block ${n.supportsSteamMode()} (expected only for the macerator), tabs ${dialog.addonCatalogView.categories(n).joinToString { it?.name() ?: "PARTS/ALL" }.ifEmpty { "none" }}\n")
                }
                shot(name.replace(' ', '_'))
                onGame {
                    val n = dialog.node!!
                    if (name == "macerator") {
                        n.steamMode = SteamMode.HIGH_PRESSURE
                        report.append("  HP steam: ${n.machineIcon}, multiblock ${n.isMultiblock} (expected hp_steam_macerator, false)\n")
                        n.steamMode = SteamMode.NONE
                    }
                    if (n.isMultiblock) {
                        dialog.mouseScrolled(Mouse(board.width / 2.0, board.height / 2.0, scroll = -3.0))
                        report.append("  the wheel scrolls the columns: ${parts.scroll.offset > 0} (expected true)\n")
                    }
                }
            }
            // The Machine tab: one row for the macerator, whose tier and steam labels are clicked; then on to the multiblock
            val macerator = get { dialog.node!! }
            val tab = dialog.machinesView
            for (label in listOf("LP", "LV", "EV", "HP", "LP", "LV")) {
                val at = get {
                    // The first LP is asked of the HV recipe, which steam can't run; then it becomes an LV one
                    if (label == "LV") {
                        macerator.baseEUt = 16.0
                        macerator.recipeTier = Voltage.LV
                    }
                    board.dialogManager.openMachineConfigDialog(macerator, CoreCatalogAddon.Category.MACHINE)
                    tab.entries.first { it.choices.isNotEmpty() }.choices.indexOfFirst {
                        (it.tier?.name ?: ClientDialogMachine.Machines.steamLabel(it.id)) == label
                    }
                }
                if (at < 0) {
                    report.append("The Machine tab has no $label (recipe is ${macerator.recipeTier})\n")
                    continue
                }
                // Drawn from the right, after the title's own buttons
                click(0) { hits -> hits.filter { it.h == 14 }.takeLast(tab.entries.first { it.choices.isNotEmpty() }.choices.size).sortedBy { it.x }[at] }
                report.append("Machine tab to $label: ${macerator.machineIcon}, tier ${macerator.targetTier}, steam ${macerator.steamMode}, ${fmt("%.2f s", macerator.role.effectiveDurationSeconds)}, still open ${dialog.isVisible}\n")
            }
            shot("machines")
            onGame {
                for (e in tab.entries) {
                    report.append("  ${e.tier ?: "-"} ${e.displayName}${e.choices.joinToString(" ", " [", "]") { c -> c.tier?.name ?: ClientDialogMachine.Machines.steamLabel(c.id)!! }}: ${e.tooltip.drop(2).dropLast(1).joinToString("; ") { it.string }}\n")
                }
            }
            click(0) { hits ->
                hits.filter { it.h == ClientDialogMachine.Machines.ROW_HEIGHT }[tab.entries.indexOfFirst { it.id.path == "large_maceration_tower" }]
            }
            report.append("Clicked its row: ${macerator.machineIcon}, multiblock ${macerator.isMultiblock}, tab ${dialog.selectedCategory?.name()}\n")
            onGame { dialog.setSelectedCategory(null) }
            Thread.sleep(300)
            onGame {
                val n = dialog.node!!
                val hatches = parts.options(n)[ClientDialogAddons.Slot.PARALLEL].orEmpty()
                parts.add(n, ClientDialogAddons.Slot.PARALLEL)
                dialog.changed()
                report.append("${n.machineIcon}: parallel hatches ${hatches.joinToString(" ") { "${ClientDialogAddons.tierOf(it)}=${it.parallelMultiplier}x" }}; the + row put in ${n.addons.lastOrNull()?.id}, parallel ${n.totalParallel}\n")
                parts.boxes(n).firstOrNull { it.slot == ClientDialogAddons.Slot.PARALLEL }?.let { b -> parts.change(n, b, hatches.last()) }
                dialog.changed()
                report.append("  changed to ${hatches.lastOrNull()?.id}: parallel ${n.totalParallel}\n")
            }
            shot("parallel")
            onGame {
                dialog.close()
                val widget = board.findWidgetForNode(node)!!
                val b = widget.layoutBounds
                val spot = (0..200).map { Pair(b.cardBounds.x + b.cardBounds.width / 2.0, b.cardBounds.y + b.cardBounds.height - 1.0 - it) }.first {
                    b.isGrabArea(it.first, it.second)
                }
                widget.checkDoubleClick(spot.first, spot.second)
                widget.checkDoubleClick(spot.first, spot.second)
                report.append("Double-click on the card opens its settings: ${dialog.isVisible && dialog.node === node} (expected true)\n")
                dialog.close()
                board.canvasHandler.ctx.contextMenu.openForMachineTier(board.width / 3.0, 60.0, widget)
            }
            shot("card_tiers")
            onGame {
                val page = CoreStorage.pageManager.activePage
                board.canvasHandler.ctx.contextMenu.openForPageTier(board.width / 3.0, 40.0, page)
            }
            shot("page_tiers")
            onGame {
                board.canvasHandler.ctx.contextMenu.close()
                board.dialogManager.openPageSettingsDialog(CoreStorage.pageManager.activePage)
            }
            shot("page_settings")
            onGame {
                board.dialogManager.closeAllDialogs()
                board.canvasHandler.ctx.contextMenu.openForMachineTier(board.width / 3.0, 60.0, board.findWidgetForNode(node)!!)
            }
            onGame {
                val menu = board.canvasHandler.ctx.contextMenu
                report.append("Tier list on the card, now ${stats(node)}:\n")
                for (i in menu.items) report.append("  ${i.tier ?: "title"} ${i.label} ${i.shortcut.orEmpty()}\n")
                val iv = menu.items.first { it.tier == Voltage.IV }
                menu.close()
                iv.action!!()
                report.append("Picked IV, which said ${iv.label}: ${stats(node)}, hatches ${parts.energyHatches(node).joinToString { it.id }} (expected two of IV)\n")
                board.actionHandler.undo()
                report.append("Undone: ${stats(node)}\n")
                board.selectNode(macerator.id, Toggle.OFF)
                report.append("Side panel for a machine: ${board.detailsPanel.isVisible} (expected false)\n")
                val single = machine(board.graph, "gtceu:lv_combustion_generator", "Combustion", 3.0, 0.0, 0.0, "minecraft:coal", "minecraft:charcoal")
                single.setGenerator(PowerFlow.GENERATOR)
                val steam = board.graph.nodes.first { it.name.orEmpty().startsWith("Centrifuge") || it.name.orEmpty().contains("Centrifuge") }
                board.actionHandler.switchMachineWorkstation(steam,
                    CoreModelNodeLogic.Workstations.getMultiblockWorkstations(steam).first { CoreCatalogMultiblocks.isSteamMultiblock(it) })
                steam.machineCount = 3.0
                board.dialogManager.openMachineConfigDialog(steam)
                report.append("Steam Separator: ${steam.machineIcon}, ${steam.steamMode}, ${dialog.steamPerTick(steam)} mB/t; ")
                steam.steamMode = SteamMode.LOW_PRESSURE
                dialog.changed()
                report.append("at LP ${dialog.steamPerTick(steam)} mB/t, multiblock ${steam.isMultiblock}\n")
                dialog.close()
                board.actionHandler.undo()
                report.append("Undo after closing: ${board.graph.findNodeById(steam.id)!!.steamMode} (expected HIGH_PRESSURE)\n")
                board.dialogManager.openMachineConfigDialog(board.graph.findNodeById(steam.id))
            }
            shot("steam")
            onGame {
                dialog.close()
                val generator = board.graph.nodes.last { it.name == "Combustion" }
                board.dialogManager.openMachineConfigDialog(generator)
                CompatGregtechCombustion.syncCombustionMachine(generator, Voltage.HV)
                dialog.changed()
                report.append("Combustion generator to HV: ${generator.machineIcon}, tier ${generator.targetTier}\n")
                val furnace = machine(board.graph, "gtceu:lv_electric_furnace", "Smelting", 1.0, 0.0, 0.0, "minecraft:raw_iron", "minecraft:iron_ingot")
                furnace.recipeCategoryId = id("minecraft:smelting")
                report.append("Furnace tiers: ${ClientDialogMachine.findTierMachines(furnace).keys.joinToString(" ")}, steam ${furnace.supportsSteamMode()}, header ${com.gregsheet.compat.CompatGui.getHandlerForNode(furnace).getModId()}\n")
            }
            shot("combustion")
            // Clicks in the window's corner, beside the pop-up: with a part list open the first one closes only that
            onGame { board.dialogManager.openMachineConfigDialog(board.graph.findNodeById(node.id)) }
            Thread.sleep(300)
            onGame {
                val n = dialog.node!!
                val b = parts.boxes(n).first { it.slot == ClientDialogAddons.Slot.ENERGY }
                parts.picker = ClientDialogAddons.Parts.Picker("", 0, 0, parts.kindRows(n, b, b.slot!!))
            }
            Thread.sleep(300)
            for (n in 1..2) {
                onGame {
                    board.dialogManager.handleMouseClicked(Mouse(1.0, board.height - 1.0))
                    report.append("Click $n outside: pop-up open ${dialog.isVisible}, part list open ${parts.picker != null}\n")
                }
                Thread.sleep(300)
            }
            report.append("  expected: true and false, then false and false\n")
        }
    }

    /** Places the first search result and opens its machine settings. */
    fun openFirst(board: ClientGuiScreen) {
        val search = board.dialogManager.searchDialog!!
        search.pick(search.rows[0])
        search.hide()
        board.dialogManager.openMachineConfigDialog(board.graph.nodes.last())
    }

    /** A source or drain junction of one item at a fixed 0.4/s. */
    fun supplyTile(g: CoreModelGraph, item: CoreModelRecipe.Stack, mode: Supply, x: Double, y: Double) = CoreModelNode.createJunction(x, y).also {
        it.bindJunctionIngredient(item)
        it.targetBatchAmount = 0.0
        it.supplyMode = mode
        if (mode == Supply.FIXED_RATE) { it.externalSupplyRate = 0.4 }
        else { it.externalDrainRate = 0.4 }
        g.addNode(it)
    }

    /** Overview rows as "Raw Iron 0.40/s". */
    fun rows(rates: Map<CoreModelRecipe.Stack, Double>) = rates.map { (stack, rate) -> "${stack.displayName} ${fmt("%.2f/s", rate)}" }

    // ---- Helpers ----
    /** Zooms the board to 0.25 round the window's middle, where cards show only their machine and count. */
    fun zoomFarOut(board: ClientGuiScreen) {
        onGame {
            val cx = board.width / 2.0
            val cy = board.height / 2.0
            board.setView(cx - board.toCanvasX(cx) * 0.25, cy - board.toCanvasY(cy) * 0.25, 0.25)
        }
        Thread.sleep(400)
    }

    /** Opens the calculator on a temporary page, runs the steps a few frames apart, then puts everything back. */
    fun onTempPage(title: String, graph: CoreModelGraph, report: StringBuilder, setup: (ClientGuiScreen) -> Unit, read: (ClientGuiScreen) -> Unit,
        shots: (ClientGuiScreen, MutableList<String>) -> Unit): String {
        val mc = Minecraft.getInstance()
        val pages = CoreStorage.pageManager
        var screenBefore: Screen? = null
        var pageBefore = 0
        val dockBefore = CoreStorage.settings.dockTab
        val foldedBefore = CoreStorage.settings.summaryOverlayCollapsed
        val temp = CoreStoragePages.Page(UUID.randomUUID().toString(), "$title (temporary)", graph)
        // Modules stay in the Modules list when their cards go, so the ones a check makes are taken out again.
        val modulesBefore = get { pages.pages.filter { it.isModuleSubPage }.map { it.id } }
        val filtersBefore = HashMap(ClientNotebook.Kept.filters)
        try {
            onGame {
                screenBefore = mc.screen
                // A check cut short, by a crash say, leaves its page on the board.
                pages.pages.filter { it.name.startsWith("Check: ") && it.name.endsWith(" (temporary)") }.forEach(pages::removePage)
                pageBefore = pages.activePageIndex
                pages.addPage(temp)
                ClientGuiScreen.openScreen(mc.screen.let { if (it is ClientGuiScreen) it.previousScreen else it })
            }
            Thread.sleep(400)
            onGame { setup(board()) }
            Thread.sleep(800)
            onGame { read(board()) }
            val pictures = ArrayList<String>()
            shots(get { board() }, pictures)
            return "OK: pictures ${pictures.joinToString(", ")}\n$report"
        } finally {
            onGame {
                ClientNotebook.Kept.filters.clear()
                ClientNotebook.Kept.filters.putAll(filtersBefore)
                pages.removePage(temp)
                for (made in pages.pages.filter { it.isModuleSubPage && it.id !in modulesBefore }) pages.removePage(made)
                pages.switchPage(pageBefore)
                // The left panel as it was: the new screen reads it as it opens, and the old one writes its own as it closes.
                repeat(2) {
                    CoreStorage.settings.dockTab = dockBefore
                    CoreStorage.settings.summaryOverlayCollapsed = foldedBefore
                    if (it == 0) { screenBefore.let { s -> if (s is ClientGuiScreen) ClientGuiScreen.openScreen(s.previousScreen) else mc.setScreen(s) } }
                }
            }
        }
    }

    fun board() = Minecraft.getInstance().screen as? ClientGuiScreen ?: throw IllegalStateException("the calculator did not open")

    fun machine(g: CoreModelGraph, machine: String, name: String, count: Double, x: Double, y: Double, input: String,
        output: String) = CoreModelNode.create(id(machine), name, 100.0, 30.0, Voltage.LV).also {
        it.addInput(CoreModelRecipe.Stack.item(id(input), input, 1.0))
        it.addOutput(CoreModelRecipe.Stack.item(id(output), output, 1.0))
        it.machineCount = count
        it.setPos(x, y)
        g.addNode(it)
    }

    /** Moves the real mouse over a board position, so hover effects show in the next picture. */
    fun pointAt(board: ClientGuiScreen, canvasX: Double, canvasY: Double) = get { board.toScreenX(canvasX) to board.toScreenY(canvasY) }.let { (x, y) -> pointTo(board, x, y) }

    /** The same over a position on the screen, in GUI pixels. */
    fun pointTo(board: ClientGuiScreen, screenX: Double, screenY: Double) {
        get { board.viewportTransform.toGameX(screenX) to board.viewportTransform.toGameY(screenY) }.let { (x, y) -> pointInGame(x, y) }
    }

    /** The same on the game screen, in the game's own GUI pixels. */
    fun pointInGame(gameX: Double, gameY: Double) {
        onGame {
            val window = Minecraft.getInstance().window
            val x = gameX * window.guiScale
            val y = gameY * window.guiScale
            GLFW.glfwSetCursorPos(window.window, x, y)
            // The mouse only moves while the game has focus, so without it the game is just told where the mouse is.
            if (GLFW.glfwGetWindowAttrib(window.window, GLFW.GLFW_FOCUSED) == GLFW.GLFW_FALSE) {
                GLFW.glfwSetCursorPosCallback(window.window, null)?.let {
                    GLFW.glfwSetCursorPosCallback(window.window, it)
                    it.invoke(window.window, x, y)
                }
            }
        }
    }

    /** Saves what the game window showed in its last frame. */
    fun picture(out: Path, name: String): String {
        val file = out.resolve("$name.png")
        get { Screenshot.takeScreenshot(Minecraft.getInstance().mainRenderTarget) }.use { it.writeToFile(file) }
        return file.toString()
    }

    /** Runs on the game's main thread and waits for it. */
    fun onGame(action: () -> Unit) { get(action) }
    fun <T> get(task: () -> T): T =
        try { Minecraft.getInstance().submit(Supplier { task() }).get(20, TimeUnit.SECONDS) } catch (e: ExecutionException) { throw e.cause as? Exception ?: e }
}
