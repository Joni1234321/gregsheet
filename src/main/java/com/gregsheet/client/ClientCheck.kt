package com.gregsheet.client
import com.gregsheet.GregsheetMod
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.viewer.ViewerEmi
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.vertex.*
import java.nio.file.*
import java.util.UUID
import java.util.concurrent.*
import java.util.function.Supplier
import kotlin.reflect.KFunction0
import net.minecraft.CrashReport
import net.minecraft.client.Minecraft
import net.minecraft.client.Screenshot
import net.minecraft.client.gui.screens.Screen
import net.minecraft.nbt.*
import net.minecraftforge.client.event.ScreenEvent
import org.lwjgl.glfw.GLFW
import org.lwjgl.system.MemoryUtil
/**
 * Checks run inside the game by dev/check.ps1, from the agent's thread: each one sets up a board, takes pictures of the game window and reports what it finds.
 * Test boards go on a temporary page that is removed afterwards, and the screen and page the user had come back, so their own pages are never touched.
 */
class ClientCheck(val name: String, val out: Path) {
    companion object {
        /** Card width, so the checks space their cards as wide as they are drawn. */
        val W = CoreModelNode.DEFAULT_CARD_WIDTH.toDouble()

        fun run(name: String, out: Path) = ClientCheck(name, out).run()

        fun <T> get(task: () -> T): T =
            try { Minecraft.getInstance().submit(Supplier { task() }).get(20, TimeUnit.SECONDS) } catch (e: ExecutionException) { throw e.cause as? Exception ?: e }
        /** Runs on the game's main thread and waits for it. */
        fun onGame(action: () -> Unit) { get(action) }
    }

    /** What the check puts on its page. */
    val g = CoreModelGraph()
    val report = StringBuilder()
    val pictures = ArrayList<String>()
    /** The calculator, open on the check's page. */
    lateinit var board: ClientGuiScreen

    /** Every check; dev/check.ps1 asks for one by its name in lower case. Listed anew each time, so a live push can add one. */
    val checks: List<KFunction0<Unit>> get() = listOf(::screenshot, ::shared, ::module, ::modulemain, ::inputrate, ::fuels, ::moduleInside, ::moduleNested, ::wires, ::power, ::notes,
        ::noteFolders, ::chart, ::reasons, ::buildTier, ::drag, ::routing, ::tasks, ::typing, ::backups, ::tiles, ::nonrecipe, ::details, ::slow, ::export, ::gregtech,
        ::recipes, ::search, ::machines, ::families, ::generic, ::products, ::switch, ::multiblock, ::oreRoutes, ::powerOptions, ::veins,
        ::templates, ::pins, ::push, ::crash)

    fun run(): String {
        val check = checks.firstOrNull { lower(it.name) == name } ?: return "FAILED: no check called '$name'. Checks: ${checks.joinToString { lower(it.name) }}"
        Files.createDirectories(out)
        check()
        return "${report.lines().count { it.startsWith("WRONG") }.let { if (it == 0) "OK" else "$it WRONG" }}: pictures ${pictures.joinToString()}\n$report"
    }

    fun say(line: String) { report.append(line).append('\n') }
    /** Says whether something is as it should be. The two are compared as text. */
    fun expect(what: String, found: Any?, wanted: Any? = true) { say(if ("$found" == "$wanted") "OK: $what: $found" else "WRONG: $what: $found, expected $wanted") }

    /** Does something in the game, gives it time to show, and takes a picture of the window. */
    fun shot(picture: String, wait: Long = 500, action: () -> Unit = {}) {
        onGame(action)
        Thread.sleep(wait)
        val file = out.resolve("$picture.png")
        get { Screenshot.takeScreenshot(Minecraft.getInstance().mainRenderTarget) }.use { it.writeToFile(file) }
        pictures.add(file.toString())
    }

    val moduleCard get() = g.nodes.first { it.isModule }
    val menu get() = board.canvasHandler.ctx.contextMenu
    val dialogs get() = board.dialogManager
    val searchDialog get() = dialogs.searchDialog!!
    fun bounds(node: CoreModelNode) = board.findWidgetForNode(node)!!.layoutBounds

    /** A click of the game's own, at a place on the screen in GUI pixels. */
    fun click(x: Double, y: Double) {
        board.mouseClicked(board.viewportTransform.toGameX(x), board.viewportTransform.toGameY(y), 0)
        board.mouseReleased(board.viewportTransform.toGameX(x), board.viewportTransform.toGameY(y), 0)
    }

    /** Wires each card's first output to the next one's first input. */
    fun wire(vararg line: CoreModelNode) { line.toList().zipWithNext { from, to -> g.addConnection(from.id, 0, to.id, 0) } }

    /** Makes a module of these cards. */
    fun group(vararg cards: CoreModelNode) {
        for (n in cards) board.selectNode(n.id, ON)
        board.toolbarWidget.actionHandler.performGroupIntoModule()
        board.clearSelection()
    }

    fun screenshot() { shot("screen", 0) }

    /** What a live push does around its swap: the open board makes way for a stand-in screen, and comes back afterwards. */
    fun push() = onPage {
        ClientGuiScreen.beforeHotPush()
        expect("The board is away while the code is swapped", get { Minecraft.getInstance().screen is ClientGuiScreen.PushScreen })
        ClientGuiScreen.afterHotPush(OFF)
        expect("The board is back after the push", get { Minecraft.getInstance().screen is ClientGuiScreen })
    }

    /** A drawing buffer left as Not Enough Crashes leaves it after a crash works again once its crash screen opens (Compat.NotEnoughCrashes). */
    fun crash() = onGame {
        val buffer = BufferBuilder(256)
        /** Draws a quad without releasing it, and gives where in memory it went. */
        fun draw(): Long {
            buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
            repeat(4) { buffer.vertex(0.0, 0.0, 0.0).color(-1).endVertex() }
            return MemoryUtil.memAddress(buffer.end().vertexBuffer())
        }
        val buffers = Compat.NotEnoughCrashes.buffers
        expect("Not Enough Crashes knows the buffer", buffers.any { it === buffer })
        say("Buffers: ${buffers.size}, open between two frames: ${buffers.count { it.building() }}")
        val start = draw()
        expect("The next quad goes behind the one not released", draw() - start, 64)
        val crashScreen = Class.forName("fudge.notenoughcrashes.gui.CrashScreen").getConstructor(CrashReport::class.java)
            .newInstance(CrashReport("Check", Throwable())) as Screen
        GregsheetMod.Events.onScreenOpening(ScreenEvent.Opening(Minecraft.getInstance().screen, crashScreen))
        expect("After the crash screen it starts over", draw() - start, 0)
        buffer.discard()
    }

    /** The game's own mouse and key events: the wheel, panning, another page and back, and typing into every kind of pop-up text box. */
    fun typing() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val source = supplyTile(mac.inputs[0], Supply.FIXED_RATE, -300.0, 0.0)
        val pages = CoreStorage.pageManager
        val other = Page(UUID.randomUUID().toString(), "Check: typing, other page (temporary)", CoreModelGraph())
        val file = ClientNotebook.Shelf.write(null, "Check typing", "Start")
        try {
            onPage {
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
                    expect("Wheel zooms", board.zoom < before.second)
                    expect("Round the mouse", Math.abs(board.toCanvasX(mx) - before.first) < 0.01)
                    val (x, y) = board.panX to board.panY
                    press(mx, my, 1)
                    at(mx + 30, my - 20).let { (gx, gy) -> board.mouseDragged(gx, gy, 1, 30.0, -20.0) }
                    release(mx + 30, my - 20, 1)
                    expect("Right drag pans by", "${Math.round(board.panX - x)}, ${Math.round(board.panY - y)}", "30, -20")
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
                    expect("New page starts at", fresh.take(2), "[40.0, 40.0]")
                    expect("Back as left", back)
                    expect("The other too", view().take(2) == listOf(7.0, 8.0))
                    board.openPage(mine)
                }
                // The Pages tab: New Page with no folder picked, its name typed in the row, then the searchDialog.
                val tab = board.pageBrowserDrawer
                val folder = pages.activePage.folderPath
                step { board.dock.show(ClientGuiDock.Tab.PAGES) }
                pointTo(60.0, tab.listTop() + 10.0)
                shot("pages")
                step { press(tab.x + 6.0 + tab.searchW() + 11, tab.top + 12.0, 0) }
                shot("pages-new") { type("Check: new (temporary)") }
                shot("pages-search") {
                    type("\n")
                    say("New page: ${pages.activePage.name}, in $folder: ${pages.activePage.folderPath == folder} (expected Check: new (temporary), true)")
                    press(tab.x + 20.0, tab.top + 12.0, 0)
                    type("check: new")
                }
                step {
                    say("Search shows ${tab.visibleRows().mapNotNull { it.page?.name }} (expected only the new page)")
                    tab.searchBox.value = ""
                    tab.clearSearchFocus()
                    board.openPage(pages.pages.first { it.graph === g }.id)
                    board.dock.show(ClientGuiDock.Tab.OVERVIEW)
                }
                step { dialogs.openSlotRateDialog(Port(mac, Side.OUTPUT, 0)) }
                shot("rate") { retype("2/s") }
                step { type("\n") }
                expect("Rate typed, a second", fmt("%.3f", mac.getOutputSlotRate(0, RateBasis.NOMINAL)), "2.000")
                expect("Enter closes it", !dialogs.isAnyModalOpen)
                step { dialogs.openJunctionSupplyDialog(source) }
                step { dialogs.junctionSupplyDialog!!.rateEditBox.let { press(it.x + 5.0, it.y + 4.0, 0) } }
                shot("junction") { retype("0.9/s") }
                step { type("\n") }
                expect("Source typed, a second", fmt("%.3f", source.externalSupplyRate), "0.900")
                expect("Enter closes it", !dialogs.isAnyModalOpen)
                val ores = dialogs.swapOreDialog!!
                step {
                    val real = ClientSearch.Cache.globalRecipes.first { it.recipeId?.namespace == "gtceu" && it.recipeId.path.contains("macerate_raw_iron") }
                    val grinder = ClientSearchDialog.Spawner.convertRecipeToNode(real.recipe)!!
                    g.addNode(grinder)
                    dialogs.openSwapOreDialog(CoreSolverOres.OreSlot(grinder, 0), null)
                }
                Thread.sleep(500)
                shot("ores") { type("gold") }
                expect("Ores found", ores.results.map { it.name }, "[Raw Gold]")
                step { board.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0) }
                step { ClientDialogTasks.make(board, mac.machineDisplayName, CoreTasks.cards(listOf(mac))) }
                val task = CoreTasks.tasks.last()
                step { dialogs.tasksDialog!!.notes!!.let { press(it.x + 10.0, it.y + 10.0, 0) } }
                shot("task") { type("Hi k\nthere") }
                step { dialogs.tasksDialog!!.let { press(it.notes!!.x + 10.0, it.y() + it.h - 30.0, 0) } }
                expect("Task notes", task.notes.replace("\n", " / "), "Hi k / there")
                step { board.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0) }
                expect("Esc goes to the task board", dialogs.tasksDialog!!.shown == null && dialogs.isAnyModalOpen)
                step { dialogs.tasksDialog!!.close() }
                val notes = dialogs.notesDialog!!
                step { dialogs.openNotes(ClientNotebook.Shelf.keyOf(file)) }
                step { notes.edit() }
                step { notes.text!!.let { press(it.x + it.width - 20.0, it.y + 8.0, 0) } }
                shot("note") { type(" now\nn") }
                step { board.keyPressed(GLFW.GLFW_KEY_S, 0, GLFW.GLFW_MOD_CONTROL) }
                expect("Note saved", Files.readString(file).trim().replace("\n", " / "), "# Check typing /  / Start now / n")
                expect("Still open", notes.isVisible)
                step { board.keyPressed(GLFW.GLFW_KEY_N, 0, 0) }
                expect("N closes Notes", !notes.isVisible)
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
    fun backups() = onPage {
        shot("empty-page")
        shot("backups") {
            board.emptyStartClicked(Mouse((board.canvasLeft + board.width) / 2.0, board.height / 2 + ClientRender.Hud.EMPTY_ROW_H + 5.0))
            expect("Tutorial row opens the tutorial list", dialogs.tutorialLauncherDialog.isVisible)
            dialogs.closeAllDialogs()
            dialogs.openBackups()
            say("Backups listed: ${dialogs.backupsDialog!!.files.size}")
        }
        onGame { dialogs.closeAllDialogs() }
    }

    /** Two LV Assemblers share a machine next to a Macerator: pictures before and on tag hover, and the Overview count. */
    fun shared() {
        val a = machine("gtceu:lv_assembler", "Circuit Board", 0.2, 0.0, 0.0, "gtceu:copper_plate", "gtceu:resistor")
        val b = machine("gtceu:lv_assembler", "Vacuum Tube", 0.3, 0.0, 140.0, "gtceu:glass_tube", "gtceu:vacuum_tube")
        machine("gtceu:lv_macerator", "Iron Dust", 0.4, W + 100, 60.0, "minecraft:iron_ingot", "gtceu:iron_dust")
        onPage({
            board.selectNode(a.id, OFF)
            board.selectNode(b.id, ON)
            board.actionHandler.shareSelection()
            board.clearSelection()
            board.actionHandler.fitToView()
        }) {
            onGame {
                say("Shared: A ${g.isShared(a)}, B ${g.isShared(b)}")
                say("Tags: ${ClientRenderCard.sharedTagText(g, a)} / ${ClientRenderCard.sharedTagText(g, b)}")
                val summary = CoreSolverSummary.computeSummaryPreservingEfficiencies(g)
                expect("Machines to build, one shared Assembler and one Macerator", summary.totalMachineCount, 2)
            }
            shot("shared")
            pointAt(a.posX + 20, a.posY + a.displayHeight + 5)
            shot("shared-hover")
            // A click on another card's count finishes the first one.
            onGame {
                val mac = g.nodes.first { it !== a && it !== b }
                fun clickCount(node: CoreModelNode) = bounds(node).countBoxBounds.let { click(board.toScreenX(it.x + it.width / 2.0), board.toScreenY(it.y + it.height / 2.0)) }
                fun open() = board.nodeWidgets.count { it.isAnyEditorActive }
                clickCount(a)
                board.keyPressed(GLFW.GLFW_KEY_END, 0, 0)
                board.charTyped('5', 0)
                clickCount(mac)
                expect("Counts open after clicking a second one", open(), 1)
                expect("The first is now", a.machineCount, 0.25)
                click(board.canvasLeft + 5.0, board.height / 2.0)
                expect("After a click on empty board", open(), 0)
            }
        }
    }

    /** Two Macerators and an Ore Washer in a module at ×0.26: its list of machines, a hovered row, and a click on it. */
    fun moduleInside() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine("gtceu:mv_ore_washer", "Purified Iron", 1.0, W + 100, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        wire(mac, wash)
        val after = machine("gtceu:lv_centrifuge", "After the module", 5.0, 2 * W + 200, 0.0, "gtceu:purified_iron_ore", "gtceu:iron_dust")
        wire(wash, after)
        onPage({
            group(mac, wash)
            moduleCard.machineCount = 0.26
            board.markSummaryDirty()
            board.actionHandler.fitToView()
        }) {
            onGame {
                say("Inside: ${CoreSolverModules.inside(moduleCard).map { it.name to it.count }} (expected 2 Macerators, 1 Ore Washer)")
                say("Overview: ${CoreSolverSummary.computeSummary(g).machineBreakdown} (expected 1 of each: 0.52 and 0.26 rounded up)")
            }
            shot("inside")
            val row = bounds(moduleCard).insideBounds[0]
            pointAt(row.x + 80.0, row.y + 6.0)
            shot("inside-hover")
            // The number at the row's end: 1 Macerator, and the page balanced around it.
            shot("inside-count") { board.findWidgetForNode(moduleCard)!!.mouseClicked(Mouse(row.x + row.width - 10.0, row.y + 6.0)) }
            onGame {
                dialogs.insideCountDialog!!.enter()
                expect("1 Macerator: the card and what comes after it", moduleCard.machineCount to after.machineCount, 0.5 to 1.0)
                board.actionHandler.undo()
                expect("Undone", moduleCard.machineCount to after.machineCount, 0.26 to 5.0)
            }
            shot("inside-clicked") { board.findWidgetForNode(moduleCard)!!.mouseClicked(Mouse(row.x + 80.0, row.y + 6.0)) }
            onGame { expect("Selected on the module's page", board.selectionModel.selectedNodeIds == setOf(mac.id)) }
        }
    }

    /** A module of two Macerators and an Ore Washer, ×3, in a module with a Centrifuge, ×0.5: the list with both, and a click on the inner Macerators. */
    fun moduleNested() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine("gtceu:mv_ore_washer", "Purified Iron", 1.0, W + 100, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        val spin = machine("gtceu:lv_centrifuge", "Iron Dust", 4.0, 2 * W + 200, 0.0, "gtceu:purified_iron_ore", "gtceu:iron_dust")
        wire(mac, wash, spin)
        onPage({
            group(mac, wash)
            moduleCard.machineCount = 3.0
            group(*g.nodes.toTypedArray())
            moduleCard.machineCount = 0.5
            board.markSummaryDirty()
            board.actionHandler.fitToView()
        }) {
            onGame {
                report.append("Inside: ${CoreSolverModules.inside(moduleCard).map { Triple(it.path.size, it.name, it.count) }}")
                say(" (expected 4 Centrifuges, 3 modules, and in them 6 Macerators and 3 Ore Washers)")
            }
            shot("nested")
            val row = bounds(moduleCard).insideBounds[2]
            pointAt(row.x + 80.0, row.y + 6.0)
            shot("nested-hover")
            shot("nested-clicked") { board.findWidgetForNode(moduleCard)!!.mouseClicked(Mouse(row.x + 80.0, row.y + 6.0)) }
            onGame { expect("Selected on the inner module's page", board.selectionModel.selectedNodeIds == setOf(mac.id)) }
        }
    }

    /** A wired Macerator and Ore Washer packed into a module: its name, its slots and a picture of the card. */
    fun module() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine("gtceu:lv_ore_washer", "Purified Iron", 1.0, W + 100, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        wire(mac, wash)
        onPage({
            group(mac, wash)
            board.actionHandler.fitToView()
        }) {
            onGame {
                for (n in g.nodes) {
                    if (!n.isModule) continue
                    say("Module name: ${n.name} (expected Raw Iron → Purified Iron Ore or similar)")
                    say("Slots in: ${n.inputs.map { it.displayName }}, out: ${n.outputs.map { it.displayName }}")
                    say("Page: ${n.dedicatedSubPage?.name ?: "none"}")
                }
            }
            shot("module")
            // A second card of the same module, from the Modules tab: both show one page, so a change inside reaches both.
            shot("module-linked") {
                val page = moduleCard.dedicatedSubPage!!
                // After a live push the tab is not there yet: a new tab needs a game restart.
                ClientGuiDock.Tab.entries.firstOrNull { it.name == "MODULES" }?.let { board.dock.show(it) }
                board.actionHandler.placeModule(page)
                page.graph.nodes.forEach { it.machineCount = 3.0 }
                page.graph.markSummaryDirty()
                CoreSolverModules.syncParentModule(page)
                board.rebuildWidgets()
                board.actionHandler.fitToView()
            }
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
            pointTo(dropX, dropY)
            shot("module-drag")
            at(dropX, dropY) { x, y -> board.mouseReleased(x, y, 0) }
            onGame {
                val card = g.nodes.last()
                report.append("Dragged in: ${g.nodes.count { it.isModule }} cards (expected 3), the last with its top middle at ")
                say("${Math.round(board.toScreenX(card.posX + card.cardWidth / 2) - dropX)}, ${Math.round(board.toScreenY(card.posY + ClientGuiDock.GRAB_Y) - dropY)} from the mouse (expected 0, 0, more with the grid on or cards in the way)")
                board.actionHandler.undo()
                board.dock.modules.searchBox.value = ""
            }
            // Renaming it in the Modules tab.
            shot("module-rename") { board.dock.modules.startRename(moduleCard.dedicatedSubPage!!) }
            onGame {
                board.dock.modules.renameBox!!.value = "My Module"
                board.dock.modules.finishRename(ON)
                expect("Renamed cards", g.nodes.filter { it.isModule }.map { it.name }, "[My Module, My Module]")
            }
            // The module's tier moves the machines inside, and undo puts them back.
            shot("module-tiers") {
                val card = moduleCard
                fun tiers() = card.dedicatedSubPage!!.graph.nodes.map { it.targetTier }
                say("Tiers inside: ${tiers()}, card ${card.targetTier}")
                menu.openForModuleTier(board.width / 2.0, 60.0, card)
                for (row in menu.items) say("  ${row.tier ?: ""} ${row.label} ${row.shortcut ?: ""}")
                say("After the list: ${tiers()} (expected unchanged)")
            }
            shot("module-tier") {
                val card = moduleCard
                fun tiers() = card.dedicatedSubPage!!.graph.nodes.map { it.targetTier }
                menu.close()
                board.actionHandler.setModuleTier(card, Voltage.HV)
                say("After picking HV: ${tiers()}, card ${card.targetTier} (expected all HV), makes ${card.outputs.map { it.amount }}/s, ${card.baseEUt} EU/t (expected the list's HV row)")
            }
            onGame {
                board.actionHandler.undo()
                say("After undo: ${moduleCard.dedicatedSubPage!!.graph.nodes.map { it.targetTier }} (expected as at first)")
            }
            shot("module-inside") {
                board.openModuleSubPage(moduleCard)
                board.actionHandler.fitToView()
            }
            // ×1 = 1 per second: both cards keep their rate, Balance brings the page back to it, and so does undo.
            shot("module-per-second") {
                val page = CoreStorage.pageManager.activePage
                val cards = g.nodes.filter { it.isModule }
                fun rates() = cards.map { it.outputs[0].amount to it.outputs[0].amount * it.machineCount }
                say("Rate at ×1 and of each card: ${rates()}")
                board.actionHandler.togglePerSecond(page)
                say("At 1 per second: ${rates()} (expected 1 at ×1, the cards as before)")
                page.graph.nodes[0].machineCount = 7.0
                board.toolbarWidget.actionHandler.performDefaultBalance()
                CoreSolverModules.syncParentModule(page)
                say("After a wrong count and Balance: ${rates()} (expected the same), counts inside ${page.graph.nodes.map { it.machineCount }}")
                board.rebuildWidgets()
            }
            // Its cards show the rate, and take a typed one.
            shot("module-rate") {
                board.returnToParentPage()
                val card = moduleCard
                val editor = board.findWidgetForNode(card)!!.countEditor
                editor.startEditing()
                report.append("The card says ${editor.idleText()}, to edit: ${editor.editor.text}")
                editor.editor.stopEditing()
                editor.apply("2.5/s")
                say(", after typing 2.5/s: ${board.findWidgetForNode(card)!!.countEditor.idleText()}, count ${card.machineCount} (expected 2.5)")
                board.clearSelection()
                board.actionHandler.fitToView()
            }
            onGame {
                board.actionHandler.undo()
                board.openPage(moduleCard.subPageId)
            }
            onGame {
                board.actionHandler.undo()
                board.actionHandler.undo()
                val pages = CoreStorage.pageManager
                val module = pages.activePage
                val tabs = pages.openPages.size
                board.returnToParentPage()
                expect("After Esc: on its page", pages.activeGraph === g)
                expect("The tab still there", module in pages.openPages)
                board.openPage(module.id)
                board.pageTabBar.closeActiveTab()
                say("After closing its tab: on its page ${pages.activeGraph === g} (expected true), tabs ${pages.openPages.size} (expected ${tabs - 1})")
            }
            shot("module-unpacked") {
                val cards = g.nodes.filter { it.isModule }
                expect("Cards of the module", cards.size, 2)
                expect("On one page", cards.map { it.subPageId }.distinct().size == 1)
                say("Output rates after tripling inside: ${cards.map { it.outputs.map { o -> o.amount } }} (expected both the same, 3x before)")
                expect("Placing it on its own page is refused", CoreSolverModules.holds(cards[0].dedicatedSubPage!!, cards[0].dedicatedSubPage!!))
                val copies = CoreSolverModules.expandModule(g, cards[1])
                expect("Unpack gives copies", copies?.size, 2)
                expect("Module still listed", cards[0].dedicatedSubPage != null)
                board.rebuildWidgets()
                board.actionHandler.fitToView()
            }
            // New Module: an empty module page; a machine placed there names it on the way back, and it can then go on the page.
            shot("module-new") { board.actionHandler.newModule() }
            shot("module-new-placed") {
                val page = CoreStorage.pageManager.activePage
                say("New module: \"${page.name}\", a module page: ${page.isModuleSubPage} (expected true), cards: ${CoreSolverModules.users(page.id).size} (expected 0)")
                machine("gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore", page.graph)
                board.returnToParentPage()
                say("After Back: \"${page.name}\" (expected Raw Iron and Crushed Iron Ore), on the page it came from: ${board.graph === g} (expected true)")
                board.actionHandler.placeModule(page)
                expect("Slots of the placed ${g.nodes.last().name}", g.nodes.last().inputs.size to g.nodes.last().outputs.size, 1 to 1)
                board.actionHandler.fitToView()
            }
        }
    }

    /**
     * A Macerator into two Ore Washers, one level with it and as close as Arrange puts it (its rate sits on top of the wire): as drawn, after a card moves, in
     * Right Angles with GT pipes, on wire hover, and the gap between the cards close up.
     */
    fun wires() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 80.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val a = machine("gtceu:lv_ore_washer", "Purified Iron", 1.0, W + CoreLayout.COLUMN_GAP, 80.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        val b = machine("gtceu:lv_ore_washer", "Purified Iron", 1.0, W + CoreLayout.COLUMN_GAP, 240.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        wire(mac, a)
        wire(mac, b)
        onPage {
            onGame { say("Wires: ${g.connections.size}") }
            shot("wires")
            shot("wires-moved") { b.setPos(b.posX + 40, b.posY + 60) }
            shot("wires-right-angles-pipes") {
                CoreStorage.settings.wireStyle = WireStyle.RIGHT_ANGLES
                CoreStorage.settings.pipeMod = PipeMod.GT
            }
            val ends = get { ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.connections[0])!! }
            val mx = ((ends.x1 + ends.x2) / 2).toDouble()
            val my = ((ends.y1 + ends.y2) / 2).toDouble()
            pointAt(mx, my)
            shot("wires-hover")
            expect("Hovered wire found", get { board.wireRenderer.findHoveredWire(mx, my, 8.0) != null })
            // The gap between the cards close up, where the rates show.
            onGame { board.actionHandler.fitBounds(doubleArrayOf(W - 20, 80.0, W + 80, 200.0), 1.0) }
            for (close in listOf(WireStyle.RIGHT_ANGLES, WireStyle.CURVED)) {
                shot("wires-close-" + lower(close.name)) { CoreStorage.settings.wireStyle = close }
            }
        }
    }

    /**
     * A Macerator wired to an Ore Washer with a Centrifuge in the way: the wire goes round it in each Wire Style, and runs straight again once the Centrifuge
     * moves off.
     */
    fun routing() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val middle = machine("gtceu:lv_centrifuge", "Stone Dust", 1.0, W + 80, -10.0, "gtceu:stone_dust", "gtceu:quartz_sand_dust")
        val wash = machine("gtceu:lv_ore_washer", "Purified Iron", 1.0, 2 * W + 160, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        wire(mac, wash)
        onPage {
            onGame { say("Wires: ${g.connections.size}") }
            for (s in WireStyle.values()) {
                shot("routing-${lower(s.name)}") { CoreStorage.settings.wireStyle = s }
                say("$s: ${get { wireAgainst(middle) }} (expected clear of the card, more than 2 points)")
            }
            shot("routing-moved") { middle.setPos(middle.posX, middle.posY + 220) }
            say("Centrifuge moved off: ${get { wireAgainst(middle) }} (expected the plain shape again)")
        }
    }

    /** The first wire's point count on the board, and whether it or its rate runs through the card. */
    fun wireAgainst(card: CoreModelNode): String {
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
    fun power() {
        val boiler = machine("gtceu:bronze_large_boiler", "Steam", 1.0, 0.0, 0.0, "minecraft:coal", "gtceu:tiny_ash_dust")
        boiler.addOutput(Stack.fluid(id("gtceu:steam"), "Steam", 16000.0))
        val turbine = machine("gtceu:lv_steam_turbine", "Steam Turbine", 2.0, 0.0, 420.0, "minecraft:stick", "minecraft:stick")
        turbine.clearInputs()
        turbine.clearOutputs()
        turbine.addInput(Stack.fluid(id("gtceu:steam"), "Steam", 640.0))
        turbine.setGenerator(PowerFlow.GENERATOR)
        val takers = ArrayList<CoreModelNode>()
        val steps = arrayOf("minecraft:raw_iron", "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore", "gtceu:iron_dust")
        for (i in 0 until 3) {
            val n = machine("gtceu:lv_macerator", "Step ${i + 1}", (i + 1).toDouble(), W + 100 + (W + 80) * i, (120 + 70 * i).toDouble(), steps[i],
                steps[i + 1])
            // Its tier from before it ran on steam must not show or count
            n.targetTier = Voltage.UEV
            n.steamMode = SteamMode.HIGH_PRESSURE
            n.syncProjectedPorts()
            takers.add(n)
            if (i > 0) g.addConnection(takers[i - 1].id, 0, n.id, 0)
        }
        machine("gtceu:lv_assembler", "Electric", 4.0, W + 100, 460.0, "gtceu:copper_plate", "gtceu:resistor")
        machine("gtceu:mv_assembler", "Electric MV", 2.0, 2 * W + 180, 460.0, "gtceu:copper_plate", "gtceu:resistor").targetTier = Voltage.MV
        // Steam takes no wire: these are refused.
        for (n in takers) { for (i in n.inputs.indices) if (n.isPowerInput(i)) g.addConnection(boiler.id, 1, n.id, i) }
        g.addConnection(boiler.id, 1, turbine.id, 0)
        onPage {
            onGame {
                expect("Steam cards with a tier label", takers.count(ClientGuiLayout::showsTier), 0)
                expect("Steam wires", g.connections.count(g::isPowerWire), 0)
                say("By tier: ${CoreSolverSummary.powerByTier(g.nodes).joinToString { "${it.tier} ${fmt("%.2f", it.left)}" }} (adds up to Power left)")
                for (pool in CoreSolverSummary.powerPools(g.nodes)) {
                    say("${if (pool.steam == null) "Power" else "Steam"}: ${fmt("%.2f left, %.2f made, %.2f used", pool.left, pool.made, pool.used)}; ${pool.byMachine().joinToString { (name, amount) -> name + fmt(" %.2f", amount) }}")
                }
            }
            shot("power") { board.dock.show(ClientGuiDock.Tab.OVERVIEW) }
            shot("power-arranged", 600) { board.actionHandler.arrangeBoard() }
        }
    }

    /** The level it takes to build every multiblock, with the recipe parts it comes from, and the Machine tab of a blast furnace recipe. */
    fun buildTier() = onPage({ searchDialog.show("ebf") }) {
        onGame {
            for (id in CompatGregtechReflection.machines!!.map { it.id }.filter { CoreCatalogMultiblocks.isMultiblock(it) }.sortedBy { it.toString() }) {
                say(ViewerEmi.BuildLevel.describe(id))
            }
        }
        shot("search")
        shot("machines") {
            openFirst()
            dialogs.openMachineConfigDialog(g.nodes.first(), CoreCatalogAddon.Category.MACHINE)
        }
    }

    /**
     * Why cards run slow: a short Ore Washer, a Centrifuge whose count is only rounded up, a dead loop of two machines and a machine it
     * starves; close up, with the tooltips of a loop, a short slot and a machine, zoomed far out, and the Overview's Not Running and Underused.
     */
    fun reasons() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine("gtceu:lv_ore_washer", "Purified Iron", 3.0, W + 80, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        wire(mac, wash)
        val a = machine("gtceu:lv_electrolyzer", "Loop A", 1.0, 0.0, 180.0, "gtceu:iron_dust", "minecraft:iron_ingot")
        a.addOutput(Stack.item(id("gtceu:tiny_ash_dust"), "gtceu:tiny_ash_dust", 1.0))
        val spare = machine("gtceu:lv_centrifuge", "Rounded up", 2.0, 2 * W + 160, 0.0, "gtceu:purified_iron_ore", "gtceu:iron_dust")
        spare.clearInputs()
        spare.addInput(Stack.item(id("gtceu:purified_iron_ore"), "gtceu:purified_iron_ore", 1.25))
        wire(wash, spare)
        val b = machine("gtceu:lv_macerator", "Loop B", 1.0, W + 80, 180.0, "minecraft:iron_ingot", "gtceu:iron_dust")
        b.clearInputs()
        b.addInput(Stack.item(id("minecraft:iron_ingot"), "minecraft:iron_ingot", 2.0))
        val starved = machine("gtceu:lv_centrifuge", "After the loop", 1.0, 2 * W + 160, 260.0, "gtceu:tiny_ash_dust", "gtceu:tiny_carbon_dust")
        wire(a, b, a)
        g.addConnection(a.id, 1, starved.id, 0)
        onPage({
            CoreSolverSummary.computeSummary(g, ON)
            board.actionHandler.fitToView()
        }) {
            onGame {
                for (n in listOf(mac, wash, spare, a, b, starved)) {
                    say("${n.name}: ${CoreSolver.reason(g, n)?.let { "${it.kind} \"${it.text(n)}\"" } ?: "full speed"}")
                }
                report.append("Expected: Crushed Iron full speed, Purified Iron SHORT 67% short Crushed Iron Ore, Rounded up 0.4 machines spare, " +
                    "Loop A and B DEAD_LOOP gives back only 50%, After the loop STARVED no Tiny Ash Dust\n")
            }
            shot("reasons")
            val bar = bounds(b).reasonBarBounds
            pointAt(bar.x + 40.0, bar.y + 5.0)
            shot("reasons-loop")
            val short = bounds(wash)
            for ((name, spot) in listOf("reasons-slot" to short.findPort(Side.INPUT, 0)!!.slotBounds, "reasons-machine" to short.machineIconBounds)) {
                pointAt(spot.x + spot.width / 2.0, spot.y + spot.height / 2.0)
                shot(name)
            }
            zoomFarOut()
            shot("reasons-far")
        }
    }

    /**
     * A 3-pixel press moves nothing; an Assembler dragged onto a Macerator stops beside it (one undo step); a wire held from the Macerator lights the Ore
     * Washer and snaps to its slot.
     */
    fun drag() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine("gtceu:lv_ore_washer", "Purified Iron", 1.0, 2 * W + 140, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        val asm = machine("gtceu:lv_assembler", "Circuit Board", 1.0, W + 70, 160.0, "gtceu:copper_plate", "gtceu:resistor")
        onPage {
            val input = board.canvasHandler
            fun at(x: Double, y: Double) = Mouse(board.toScreenX(x), board.toScreenY(y))
            fun dragBy(x: Double, y: Double, dx: Double, dy: Double) {
                onGame { input.mouseClicked(at(x, y)) }
                for (i in 1..12) {
                    onGame { input.mouseDragged(at(x + dx * i / 12, y + dy * i / 12)) }
                    Thread.sleep(40)
                }
            }
            // A plain part of the head row, right of the name, picks the card up.
            val startX = asm.posX
            val startY = asm.posY
            val hx = asm.posX + W - 60
            val hy = asm.posY + 6
            onGame {
                input.mouseClicked(at(hx, hy))
                input.mouseDragged(Mouse(board.toScreenX(hx) + 3, board.toScreenY(hy), 0, 3.0))
                input.mouseReleased(Mouse(board.toScreenX(hx) + 3, board.toScreenY(hy)))
            }
            expect("3-pixel press moved the card", asm.posX != startX || asm.posY != startY, false)
            Thread.sleep(700)
            dragBy(hx, hy, mac.posX + 30 - startX, mac.posY + 10 - startY)
            shot("drag-held")
            shot("drag-dropped") { input.mouseReleased(at(hx + mac.posX + 30 - startX, hy + mac.posY + 10 - startY)) }
            expect("Dragged card moved", asm.posX != startX || asm.posY != startY)
            expect("Lands on the Macerator", asm.posX < mac.posX + mac.cardWidth && mac.posX < asm.posX + asm.cardWidth && asm.posY < mac.posY + mac.displayHeight && mac.posY < asm.posY + asm.displayHeight, false)
            onGame { CoreStorage.pageManager.activePage.historyManager.undo(g) }
            expect("One undo puts it back", asm.posX == startX && asm.posY == startY)
            onGame { board.actionHandler.fitToView() }
            Thread.sleep(200)
            val slot = get { bounds(mac).findPort(Side.OUTPUT, 0)!!.slotBounds }
            val into = get { bounds(wash).findPort(Side.INPUT, 0)!!.slotBounds }
            val sx = slot.x + 9.0
            val sy = slot.y + 9.0
            val ex = into.x - 6.0
            val ey = into.y + 12.0
            dragBy(sx, sy, ex - sx, ey - sy)
            pointAt(ex, ey)
            shot("wire-held")
            val wires = input.ctx.wires
            expect("Cards that take the wire", get { wires.takerCards.map { it.node.name } }, "[Purified Iron]")
            expect("Snaps to", get { wires.target(ex, ey)?.let { "${it.card.node.name} slot ${it.index}" } ?: "nothing" }, "Purified Iron slot 0")
            shot("wire-dropped") { input.mouseReleased(at(ex, ey)) }
            expect("Wires after the drop, Macerator to Ore Washer", g.connections.size, 1)
        }
    }

    /**
     * Two shared Centrifuges and a Macerator: a new task for one Centrifuge, the other added to it (one thing), and a new task for the Macerator; the Task
     * board, the Centrifuge task's page, and the page after its thing is ticked (the task moves to Done). The tasks are removed afterwards.
     */
    fun tasks() {
        val a = machine("gtceu:lv_centrifuge", "Stone Dust", 0.4, 0.0, 0.0, "gtceu:stone_dust", "gtceu:quartz_sand_dust")
        val b = machine("gtceu:lv_centrifuge", "Glowstone", 0.3, 0.0, 160.0, "minecraft:glowstone_dust", "minecraft:redstone")
        val mac = machine("gtceu:lv_macerator", "Iron Dust", 2.5, W + 100, 60.0, "minecraft:iron_ingot", "gtceu:iron_dust")
        val ids = setOf(a.id, b.id, mac.id)
        try {
            onPage({
                board.selectNode(a.id, OFF)
                board.selectNode(b.id, ON)
                board.actionHandler.shareSelection()
                board.clearSelection()
                ClientDialogTasks.make(board, a.machineDisplayName, CoreTasks.cards(listOf(a)))
                val centrifuge = CoreTasks.tasks.last()
                ClientDialogTasks.addToTask(centrifuge, CoreTasks.cards(listOf(b)))
                ClientDialogTasks.make(board, mac.machineDisplayName, CoreTasks.cards(listOf(mac)))
                CoreTasks.tasks.last().waitingOn.add(centrifuge.id)
                dialogs.openTasks()
            }) {
                onGame {
                    for (t in CoreTasks.tasks) {
                        if (t.things.none { th -> th.nodeIds.any(ids::contains) }) continue
                        report.append("Task: ${t.title}, ${t.status}, ✓ ${CoreTasks.ticked(t)}/${t.things.size}")
                        for (th in t.things) report.append(", ${CoreTasks.count(th)}× ${th.machine} (${th.nodeIds.size} machines)")
                        report.append(if (CoreTasks.waiting(t)) ", waiting" else "").append('\n')
                    }
                    say("Expected: Build Centrifuge (1× Centrifuge, 2 machines, shared) and Build Macerator (3× Macerator, waiting), both DOING 0/1")
                }
                shot("tasks")
                val centrifuge = get { CoreTasks.tasks.first { t -> t.things.any { th -> th.nodeIds.contains(a.id) } } }
                shot("task-page") { dialogs.tasksDialog!!.openTask(centrifuge) }
                shot("task-ticked") { CoreTasks.tick(centrifuge, centrifuge.things[0]) }
                expect("After the tick", centrifuge.status, "DONE")
                shot("selection-menu") {
                    dialogs.closeAllDialogs()
                    for (node in g.nodes) board.selectNode(node.id, ON)
                    menu.openForSelection(500.0, 60.0)
                }
                shot("selection-task") {
                    val make = menu.items.first { it.label == tr("tasks.make") }
                    menu.close()
                    make.action!!()
                }
                val made = get { CoreTasks.tasks.last().things.map { "${CoreTasks.count(it)}× ${it.machine}" } }
                expect("From the selection", made, "[1× Basic Centrifuge, 3× Basic Macerator]")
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
    fun pins() {
        machine("minecraft:furnace", "Iron Ingot", 3.0, 0.0, 0.0, "minecraft:raw_iron", "minecraft:iron_ingot")
        val mac = machine("gtceu:lv_macerator", "Iron Dust", 2.0, W + 100, 60.0, "minecraft:iron_ingot", "gtceu:iron_dust")
        val mc = Minecraft.getInstance()
        var task: CoreTasks.Task? = null
        try {
            onPage({
                board.dock.show(ClientGuiDock.Tab.OVERVIEW)
                val page = CoreStorage.pageManager.activePage
                ClientDialogTasks.openForPage(board, page)
                dialogs.closeAllDialogs()
                task = CoreTasks.ofPage(page.id)
                ClientPinned.tick(task!!, task!!.things.first { it.machine == mac.machineDisplayName })
            }) {
                onGame { expect("Task ${task!!.title}", "${task!!.status}, ${ClientPinned.progress(task!!)} built", "DOING, 2/5 built") }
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
                    expect("Furnace placed", get { ClientPinned.progress(task!!) }, "3/5")
                    shot("overview")
                    shot("task") {
                        dialogs.openTasks()
                        dialogs.tasksDialog!!.openTask(task!!)
                    }
                    onGame { mc.setScreen(net.minecraft.client.gui.screens.ChatScreen("")) }
                    Thread.sleep(400)
                    // The middle of the first row, under the lists of the user's own pinned tasks
                    val y = get {
                        ClientPinned.lists.takeWhile { list -> list.rows.none { it.task === task } }.sumOf { ClientPinned.ROW_H * (it.rows.size + 1) + 2 * ClientPinned.PAD }
                    } + ClientPinned.TOP + ClientPinned.ROW_H * 1.5
                    pointInGame(20.0, y)
                    Thread.sleep(500)
                    val at = get { "${mc.mouseHandler.xpos()}, ${mc.mouseHandler.ypos()} in ${mc.window.screenWidth} x ${mc.window.screenHeight}, scale ${mc.window.guiScale}" }
                    say("Mouse at $at, on: ${get { ClientPinned.hovered?.text }} (expected 2× Furnace)")
                    shot("game")
                    val done = get {
                        val event = net.minecraftforge.client.event.ScreenEvent.MouseButtonPressed.Pre(mc.screen!!, 20.0, y, 0)
                        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event)
                        "${ClientPinned.progress(task!!)}, ${task!!.status}"
                    }
                    expect("Clicked in the list", done, "5/5, DONE")
                    onGame {
                        CoreTasks.move(task!!, CoreTasks.Status.DOING)
                        task!!.things.first { it.placed.isNotEmpty() }.built = 1
                    }
                } finally { onGame { level.setBlock(pos, air, 3) } }
                Thread.sleep(2000)
                expect("Furnace gone", get { ClientPinned.progress(task!!) }, "2/5")
                val listeners = Reflect.get(net.minecraftforge.common.MinecraftForge.EVENT_BUS, "listeners") as? Map<*, *>
                expect("Listening for clicks", (listeners?.get(ClientPlaced) as? List<*>)?.size, 1)
            }
        } finally {
            onGame {
                task?.let(CoreTasks::delete)
                ClientPinned.changed()
            }
        }
    }

    /** An Assembler fed by a Macerator: wired, unwired and voided slots, its power tile and the void button in the Overview; close up and zoomed far out. */
    fun tiles() {
        val mac = machine("gtceu:lv_macerator", "Copper Plate", 1.0, 0.0, 0.0, "minecraft:copper_ingot", "gtceu:copper_plate")
        val asm = machine("gtceu:lv_assembler", "Circuit Board", 1.0, W + 80, 0.0, "gtceu:copper_plate", "gtceu:basic_circuit_board")
        asm.addInput(Stack.item(id("gtceu:resistor"), "gtceu:resistor", 2.0))
        asm.addOutput(Stack.item(id("gtceu:tiny_ash_dust"), "gtceu:tiny_ash_dust", 1.0))
        asm.setOutputPortVoided(1, ON)
        wire(mac, asm)
        // An HV machine on MV power, and its power tier menu.
        asm.targetTier = Voltage.HV
        asm.powerTier = Voltage.MV
        onPage {
            onGame {
                val b = bounds(asm)
                say("Assembler: ${b.cardBounds.width}x${b.cardBounds.height}, input tiles ${b.ports(Side.INPUT).size}, output tiles ${b.ports(Side.OUTPUT).size}, power tile ${!b.powerTileBounds.isEmpty} (expected 300 wide, 2, 2, true)")
                val wire = ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.connections[0])!!
                expect("Wire ends on the card edges", wire.x1.toDouble() == mac.posX + W && wire.x2.toDouble() == asm.posX)
            }
            shot("tiles")
            // Close up on one card, for a small game window.
            shot("tiles-close") { board.actionHandler.showNodes(listOf(asm.id)) }
            // The card in every tier label design, the dropdown they are picked from (a real click on its last row), then back
            val labels = CoreStorage.tierLabels
            for (design in TierDesign.entries) {
                shot("labels-" + lower(design.name)) {
                    CoreStorage.settings.tierLabels = design
                    for (w in board.nodeWidgets) w.invalidateCache()
                }
            }
            onGame { CoreStorage.settings.tierLabels = labels }
            // Settings with two machine defaults that are only there for the picture; its fourth clickable part, after the ✕, is Tier Labels.
            shot("settings") {
                for (node in listOf(mac, asm)) Presets.setPreset(Presets.Preset.fromNode(node))
                dialogs.openSettingsDialog()
            }
            onGame { for (node in listOf(mac, asm)) Presets.removePreset(Presets.categoryOf(node)) }
            Thread.sleep(200)
            val settings = dialogs.settingsDialog!!
            shot("labels-dropdown") { settings.kit.hits[3].let { click(it.x + 20.0, it.y + 9.0) } }
            onGame { click(settings.menu.x + 20.0, settings.menu.y + settings.menu.height() - 8.0) }
            expect("Picked the last design in the dropdown", CoreStorage.tierLabels, TierDesign.entries.last())
            onGame {
                settings.close()
                CoreStorage.settings.tierLabels = labels
                CoreStorage.saveForCurrentContext()
                for (w in board.nodeWidgets) w.invalidateCache()
            }
            // Real clicks on the tier labels: the HV machine's power tier to LV, then the LV Macerator's to MV, which upgrades it.
            fun pick(node: CoreModelNode, tier: Voltage, name: String) {
                val b = bounds(node).powerTierBounds
                shot(name) { click(board.toScreenX(b.x + b.width / 2.0), board.toScreenY(b.y + b.height / 2.0)) }
                val row = menu.items.indexOfFirst { it.tier == tier }
                say("$name: menu ${menu.open}, tiers ${menu.items.map { it.tier }}")
                onGame { click(menu.left() + 20.0, menu.top(menu.menuHeight()) + 3 + row * 18 + 9.0) }
                say("  after picking $tier: machine ${node.targetTier} (${node.machineIcon}), power ${node.powerTier}")
            }
            pick(asm, Voltage.LV, "tiles-menu")
            onGame { board.actionHandler.showNodes(listOf(mac.id)) }
            Thread.sleep(400)
            pick(mac, Voltage.MV, "tiles-upgrade-menu")
            say("Expected: Assembler HV on LV power; Macerator gtceu:mv_macerator, MV on MV power")
            // The Overview's void button, which only shows on the row the mouse is on: down to the first output, then left to its button.
            onGame { board.dock.show(ClientGuiDock.Tab.OVERVIEW) }
            val overview = board.summaryOverlay
            fun row() = get { overview.hover as? ClientGuiSummary.Row }
            fun seek(places: List<Pair<Double, Double>>, found: () -> Boolean) = places.first { (x, y) ->
                pointTo(x, y)
                Thread.sleep(40)
                found()
            }
            val top = seek((40..board.height step 8).map { 60.0 to it.toDouble() }) { row()?.list == ClientGuiSummary.Items.OUTPUTS }.second + 6
            shot("overview-row")
            val button = seek((get { board.dock.width() } downTo 60 step 6).map { it.toDouble() to top }) { row()?.onButton == ON }
            shot("overview-void")
            onGame { click(button.first, button.second) }
            expect("Voided in the Overview", get { mac.voidedOutputs.contains(0) })
            zoomFarOut()
            shot("tiles-far")
        }
    }

    /** Slow rates as "1/15s": a Compressor feeding a slower Macerator with the setting on and off, the rate dropdown, the wire's tooltip, and a few numbers. */
    fun slow() {
        val press = machine("gtceu:lv_compressor", "Compressor", 0.5, 0.0, 0.0, "minecraft:moss_block", "gtceu:plant_ball")
        val mac = machine("gtceu:lv_macerator", "Macerator", 0.1, W + 100, 0.0, "gtceu:plant_ball", "gtceu:bio_chaff")
        wire(press, mac)
        fun show(units: RateUnit, setting: Toggle) {
            ClientGuiFormat.activeTimeUnit = units
            CoreStorage.settings.slowRatesAsTime = setting
            board.markSummaryDirty()
            report.append("${units.suffix}, setting $setting: ")
            report.append(listOf(0.2, 1.0 / 48, 8.0 / 15, 32.0, 1.0 / 7200, -0.1).joinToString { ClientGuiFormat.formatRate(it, StackType.ITEM) })
            say(" · fluid ${ClientGuiFormat.formatRate(0.5, StackType.FLUID)}")
        }
        onPage {
            onGame { show(RateUnit.PER_SECOND, ON) }
            say("Expected: 1/5s, 1/48s, 1/1.88s, 32/s, 1/2h, -1/10s · fluid 1 mB/2s")
            pointAt(W + 50, (CoreModelNode.CARD_HEAD + CoreModelNode.TILE_H / 2).toDouble())
            shot("slow-on")
            shot("slow-minute-menu") {
                show(RateUnit.PER_MINUTE, ON)
                board.toolbarWidget.toggleMenu(ClientGuiToolbar.Menu.RATE)
            }
            shot("slow-off") {
                board.toolbarWidget.toggleMenu(ClientGuiToolbar.Menu.RATE)
                show(RateUnit.PER_SECOND, OFF)
            }
        }
    }

    /**
     * A fixed supply of Raw Iron into two Macerators whose Crushed Iron goes to a fixed drain, with the Overview open: the tiles' sizes, their wires and the
     * Overview's rows.
     */
    fun nonrecipe() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val tileY = CoreModelNode.CARD_HEAD + CoreModelNode.TILE_H / 2.0 - CoreModelNode.SUPPLY_TILE_H / 2.0
        val source = supplyTile(mac.inputs[0], Supply.FIXED_RATE, (-CoreModelNode.SUPPLY_TILE_W - 80).toDouble(), tileY)
        val drain = supplyTile(mac.outputs[0], Supply.FIXED_DRAIN, W + 80, tileY)
        wire(source, mac, drain)
        onPage({
            board.dock.show(ClientGuiDock.Tab.OVERVIEW)
            board.actionHandler.fitToView()
        }) {
            onGame {
                for (n in listOf(source, drain)) {
                    val b = bounds(n)
                    say("${n.supplyMode} tile: ${b.cardBounds.width}x${b.cardBounds.height}, slots in ${b.ports(Side.INPUT).size}, out ${b.ports(Side.OUTPUT).size}, flow ${fmt("%.2f/s", CoreSolver.tileFlow(g, n))}")
                }
                say("Expected: both 112x30; the source has 1 output slot, the drain 1 input slot; both 0.40/s")
                expect("Wires on the tile edges", ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.connections[0])!!.x1.toDouble() == source.posX + CoreModelNode.SUPPLY_TILE_W && ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.connections[1])!!.x2.toDouble() == drain.posX)
                val summary = CoreSolverSummary.computeSummaryPreservingEfficiencies(g)
                expect("Inputs", rows(summary.rawInputs), "[Raw Iron 0.40/s]")
                expect("Outputs", rows(summary.netOutputs), "[Crushed Iron Ore 0.40/s]")
                expect("Used inside", rows(summary.usedInside()), "[]")
            }
            shot("nonrecipe")
        }
    }

    /**
     * The Details panel: a junction between two Macerators and two Ore Washers that want more, its target amount typed there; the same as a fixed supply; and a
     * module with a second card and a note, renamed there.
     */
    fun details() {
        val macs = listOf(0.0, 170.0).map { machine("gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, it, "minecraft:raw_iron", "gtceu:crushed_iron_ore") }
        val hub = supplyTile(macs[0].outputs[0], Supply.NONE, W + 60, 110.0)
        val takers = listOf(1.0, 2.0).map { machine("gtceu:lv_ore_washer", "Purified Iron", it, W + 160, 170.0 * (it - 1), "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore") }
        for (m in macs) wire(m, hub)
        for (t in takers) wire(hub, t)
        onPage({ board.actionHandler.fitToView() }) {
            val panel = board.detailsPanel
            /** Clicks what the panel drew at that place in its list of clickable parts, types and presses Enter. */
            fun type(hit: Int, text: String, picture: String) {
                onGame {
                    val h = panel.kit.hits[if (hit < 0) panel.kit.hits.size + hit else hit]
                    click(h.x + h.w / 2.0, h.y + h.h / 2.0)
                    text.forEach { board.charTyped(it, 0) }
                }
                shot(picture)
                onGame { board.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0) }
            }
            shot("details-junction") { board.selectNode(hub.id, OFF) }
            type(-1, "100", "details-typing")
            expect("Typed target amount", get { hub.targetBatchAmount }, 100.0)
            shot("details-supply") {
                hub.supplyMode = Supply.FIXED_RATE
                hub.externalSupplyRate = 2.0
                hub.setJunctionBuffer(ON)
                hub.junctionSplitMode = SplitMode.EQUAL
                board.rebuildWidgets()
            }
            onGame {
                hub.supplyMode = Supply.NONE
                group(*takers.toTypedArray())
                val page = moduleCard.dedicatedSubPage!!
                page.note = "Wash with distilled water, not with plain water: it gives more, and the machines need less power."
                board.actionHandler.placeModule(page)
                board.selectNode(moduleCard.id, OFF)
            }
            shot("details-module")
            type(0, " Two", "details-rename")
            say("Renamed: ${get { moduleCard.name }} (expected the old name and Two)")
        }
    }

    /**
     * The page as the PNG export draws it, and an icon as the web board gets it (nothing goes to the clipboard); then the game's own window, which must look
     * normal.
     */
    fun export() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine("gtceu:lv_ore_washer", "Purified Iron", 1.0, W + 100, 60.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        wire(mac, wash)
        onPage {
            for ((name, draw) in listOf<Pair<String,
                () -> NativeImage>>("export" to { ClientGui.PngExporter.draw(board).first }, "icon" to { ClientWebIcons.Renderer.renderItemImageDirect(Minecraft.getInstance(), "gtceu:lv_macerator", null)!! })) {
                val file = out.resolve("$name.png")
                get(draw).use { it.writeToFile(file) }
                pictures.add(file.toString())
            }
            shot("after")
        }
    }

    /**
     * Writes down what the mod knows about GregTech, sorted, one line each: every machine, category, structure and add-on, and three recipes per category as cards.
     * Compare the file from before a change to the GregTech code with the one from after it.
     */
    fun gregtech() {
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
            line("pattern", id) { CompatGregtechMultiblocks.Patterns.plan(id) }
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
        Files.write(file, lines.sorted())
        say("${lines.size} lines in $file")
        expect("Lines that threw", lines.count { " = threw " in it }, 0)
    }

    /** Every recipe that search knows, one a line (type, id, name, inputs, outputs, the EU/t of GregTech's), to see which ones crowd the list or need which tier. */
    fun recipes() {
        val all = ClientSearch.Cache.globalRecipes
        val file = out.resolve("recipes.txt")
        Files.write(file, all.map { r ->
            val power = if (r.recipeId?.namespace == "gtceu") { ClientSearchDialog.Spawner.convertRecipeToNode(r.recipe)?.baseEUt } else null
            listOf(r.categoryId, r.categoryName, r.isSupported, r.recipeId, r.displayName, r.inputIds.orEmpty().joinToString(","), r.outputIds.orEmpty().joinToString(","),
                power ?: "").joinToString("\t")
        })
        say("${all.size} recipes in $file")
    }

    /** Every module template built and balanced, with what it takes and gives a second, then the pop-up, a card of one on the board and its note. */
    fun templates() = onPage({ dialogs.openTemplates() }) {
        onGame {
            val templates = dialogs.templatesDialog!!.templates!!
            say("${templates.works.size} of ${templates.all.size} templates work")
            for (t in templates.all - templates.works.toSet()) say("HIDDEN ${t.name}: ${templates.missing(t).ifEmpty { listOf("no ${t.makes}") }.joinToString()}")
            for (t in templates.works) {
                val graph = templates.build(t)?.graph
                if (graph == null) { say("FAILED ${t.name}: a recipe makes no card"); continue }
                val sum = CoreSolverSummary.computeSummary(graph)
                fun list(stacks: Map<Stack, Double>) = stacks.entries.joinToString { (stack, rate) -> fmt("%.4g", rate) + " " + stack.id!!.path }
                val alone = graph.nodes.filter { node -> graph.nodes.size > 1 && graph.connections.none { it.fromNodeId == node.id || it.toNodeId == node.id } }
                val slow = graph.nodes.filter { !it.isJunction && it.efficiency < 0.999 }
                val dropped = t.recipes.size - graph.nodes.count { !it.isJunction }
                say("${t.tier} ${t.name} | ${list(sum.rawInputs)} -> ${list(sum.netOutputs)} | ${fmt("%.0f", sum.totalEUt)} EU/t | " +
                    graph.nodes.filter { !it.isJunction }.joinToString { "${it.targetTier} ${it.machineDisplayName} x${fmt("%.3g", it.machineCount)}" } +
                    graph.nodes.filter { it.isJunction }.joinToString("") { " | TOPPED UP ${it.junctionIngredient?.id?.path} ${fmt("%.4g", it.externalSupplyRate)}" } +
                    (if (alone.isEmpty()) "" else " | NOT WIRED: " + alone.joinToString { it.machineDisplayName }) + (if (slow.isEmpty()) "" else " | SLOW: " + slow.joinToString { it.machineDisplayName + fmt(" %.3f", it.efficiency) }) + (if (dropped == 0) "" else " | DROPPED $dropped") +
                    (if (sum.netOutputs.none { it.key.id == t.makes }) " | MAKES NOTHING" else ""))
            }
        }
        val dialog = dialogs.templatesDialog!!
        for (name in listOf("Benzene from Wood", "Epoxy", "Platinum Group")) {
            shot(lower(name.substringBefore(' '))) { dialog.pick(dialog.templates!!.shown.first { it.name == name }) }
        }
        shot("card") { dialog.pick(dialog.templates!!.shown.first { it.name == "Epoxy" }); dialog.enter() }
        val module = g.nodes.first { it.isModule }
        shot("note") { dialogs.openModuleNote(module.dedicatedSubPage!!) }
        shot("note-edit") { dialogs.moduleNoteDialog!!.edit() }
        shot("inside") { dialogs.moduleNoteDialog!!.close(); board.openModuleSubPage(module) }
    }

    /** Fluid Veins, opened from the oil page: every vein of the pack with each rig, and pictures of a full one, a half empty one with more power and one that runs dry. */
    fun veins() = onPage({
        dialogs.openNotes("monifactory/oil")
        dialogs.notesDialog!!.follow(ClientNoteText.VEINS)
    }) {
        onGame {
            val dialog = dialogs.veinsDialog!!
            for (v in dialog.veins) {
                say("${v.place} ${v.fluid.displayName} ${v.min}-${v.max}, lowest ${v.lowest}: " + FluidVeins.rigs().joinToString { rig ->
                    v.pump(v.max, 100.0, rig, OFF).let { "${rig.tier} ${fmt("%.0f", it.now)} mB/s for ${fmt("%.1f", it.seconds / 3600)} h" }
                } + dialog.ways(v).joinToString("") { (plan, worth) -> " | ${plan.fuels} ${plan.way.tier}: ${fmt("%.2f", worth)} EU/t for 1 mB/s" })
            }
        }
        val dialog = dialogs.veinsDialog!!
        shot("full")
        // As big as it gets in a small game window.
        shot("small") { dialog.fitSize(325, 240) }
        shot("half") { dialog.fitSize(620, 350); dialog.pick(dialog.veins.first { it.fluid.id?.path == "oil_heavy" }); dialog.percentBox.value = "50"; dialog.boost = ON; dialog.rig = Voltage.EV }
        shot("dry") { dialog.boost = OFF; dialog.rig = Voltage.MV; dialog.veins.firstOrNull { it.lowest == 0 }?.let(dialog::pick) }
        onGame { dialog.close(); dialogs.notesDialog!!.close() }
    }

    /** Power Options: every line that makes a fuel with what it takes and leaves for 1,000 EU/t, the pop-up on a page with Benzene left over, and a line put down. */
    fun powerOptions() {
        val maker = machine("gtceu:hv_distillery", "Benzene", 1.0, 0.0, 0.0, "gtceu:wood_dust", "gtceu:iron_dust")
        maker.clearOutputs()
        maker.addOutput(Stack.fluid(id("gtceu:benzene"), "Benzene", 400.0))
        onPage({
            val start = System.nanoTime()
            PowerLines.version = -1
            PowerLines.load()
            say("${PowerLines.ways.size} lines and ${PowerLines.plain.size} fuels read in ${(System.nanoTime() - start) / 1_000_000} ms")
            dialogs.openPowerOptions(Voltage.MV)
        }) {
            onGame {
                fun rates(stacks: Map<Stack, Double>, scale: Double) = stacks.entries.joinToString { (stack, rate) -> fmt("%.4g", rate * scale) + " " + stack.id!!.path }
                for (way in PowerLines.ways) {
                    val plan = PowerLines.plan(way, 1000.0, way.tier)
                    if (plan == null) { say("NO POWER ${way.tier} ${way.from.id}: uses ${way.uses}, gives ${rates(way.gives, 1.0)}"); continue }
                    say("${way.tier} ${rates(way.takes, plan.scale)} -> ${rates(way.gives, plan.scale)} | makes ${fmt("%.0f", plan.made)}, uses ${fmt("%.0f", plan.made - 1000)} | " +
                        (plan.machines + plan.generators).entries.joinToString { (icon, count) -> "${icon.path} x$count" })
                }
                for (tier in listOf(Voltage.LV, Voltage.HV, Voltage.EV, Voltage.LuV, Voltage.UHV)) {
                    say("$tier: ${PowerLines.optionsAt(tier).groupBy { it.machine }.entries.joinToString { (machine, list) -> "${machine.path} ${fmt("%.0f", list.maxOf { it.eut })} EU/t, ${list.size} fuels" }}")
                }
            }
            val dialog = dialogs.powerDialog!!
            shot("mv") { dialog.wantedBox.value = "500" }
            shot("mv-next-tier") { dialog.planScroll.moveTo(dialog.planScroll.max()) }
            for ((name, shelf) in listOf("mine" to ClientDialogPower.Shelf.MINE, "fuels" to ClientDialogPower.Shelf.FUELS)) {
                shot(name) { dialog.picked = ClientDialogPower.Pick(shelf, null) }
            }
            onGame { dialog.tier = Voltage.EV; dialog.wantedBox.value = "8000"; dialog.picked = ClientDialogPower.Pick(ClientDialogPower.Shelf.FROM, PowerLines.ways.first { it.from.id?.path == "oak_log" }.from) }
            Thread.sleep(300)
            pointTo(dialog.planScroll.x + 150.0, dialog.planScroll.y + 12.0)
            shot("ev-logs")
            shot("placed", 600) {
                val plan = dialog.plans[0]
                dialog.place(plan)
                val sum = CoreSolverSummary.computeSummary(g)
                say("Placed ${plan.fuels} from ${plan.way.from.id?.path}: ${g.nodes.size - 1} cards, ${g.connections.size} wires, page uses ${fmt("%.0f", sum.totalEUt)} EU/t (expected -8000 and what the Distillery uses)")
                for (n in g.nodes) { if (!n.isJunction && n.efficiency < 0.999) say("SLOW ${n.machineDisplayName} ${fmt("%.3f", n.efficiency)}") }
            }
            onGame {
                board.actionHandler.undo()
                expect("Cards and wires after undo", g.nodes.size to g.connections.size, 1 to 0)
            }
        }
    }

    /** Ore Routes: iron at LV and HV (the byproducts per ore are in our ore notes), ruby's gems, what gives gallium, and a route put on the board and undone. */
    fun oreRoutes() = onPage({ dialogs.openOreRoutes("iron") }) {
        onGame {
            val dialog = dialogs.oreRoutesDialog!!
            say("Ores: ${dialog.ores.size}; without a route: ${dialog.ores.filter { o -> OreRoutes.MOVES.none { m -> m.from == OreRoutes.Stage.RAW && OreRoutes.recipes(ClientSearch.Source(), m).any { sr -> sr.inputIds!!.any { m.from.isStage(it, o.material) } } } }.map { it.name }}")
            for (tier in listOf(Voltage.LV, Voltage.HV)) {
                say("Iron at $tier")
                for (r in OreRoutes(ClientSearch.Source(), "iron", tier).routes(1.0)) {
                    report.append("  ${r.graph.nodes.joinToString(" > ") { "${it.machineDisplayName} x${fmt("%.2f", it.machineCount)}" }}: byproducts ${fmt("%.2f", r.byproducts)}, ${r.machines} machines, ${fmt("%.0f", r.eut)} EU/t; ")
                    say("${r.perOre.joinToString { "${it.first.displayName} ${fmt("%.2f", it.second)}" }}; uses ${r.uses.joinToString { "${it.first.displayName} ${fmt("%.0f", it.second)}" }}")
                }
            }
            say("Expected byproducts, LV then HV: Macerator, Macerator, Centrifuge 0.22 / 0.64; with an Ore Washer 0.89 / 1.31; Thermal Centrifuge 0.67 / 1.09; both 1.33 / 1.75. Always 2 Iron Dust.")
        }
        val dialog = dialogs.oreRoutesDialog!!
        shot("iron-lv")
        shot("ruby-hv") { dialog.tier = Voltage.HV; dialog.pick(dialog.ores.first { it.material == "ruby" }) }
        shot("gallium") {
            dialog.searchBox.value = "gallium"
            say("Gallium comes from: ${dialog.shownOres().map { it.name }}")
            dialog.pick(dialog.shownOres().first())
        }
        shot("placed", 800) {
            val route = dialog.sorted().first()
            dialog.place(route)
            val summary = CoreSolverSummary.computeSummary(g)
            report.append("Placed: ${g.nodes.size} cards, ${g.connections.size} wires, speeds ${g.nodes.map { fmt("%.3f", it.efficiency) }} (expected 1 each); ")
            say("page makes ${summary.netOutputs.map { "${it.key.displayName} ${fmt("%.2f", it.value)}" }}, the row said ${route.perOre.map { "${it.first.displayName} ${fmt("%.2f", it.second)}" }}")
        }
        onGame {
            board.actionHandler.undo()
            expect("Cards after undo", g.nodes.size, 0)
        }
    }

    /**
     * Recipe search for "benzene": each row's time, power and tier label; then "oak log": fluid amounts on the icons; then Benzene for two wires: a template
     * picked from the first is a module of the player's for the second.
     */
    fun search() {
        val takers = List(2) { i ->
            machine("gtceu:hv_chemical_reactor", "Benzene user", 1.0, 0.0, 400.0 * i, "gtceu:wood_dust", "gtceu:iron_dust").apply {
                clearInputs()
                addInput(Stack.fluid(id("gtceu:benzene"), "Benzene", 1000.0))
            }
        }
        onPage({ searchDialog.show("benzene") }) {
            onGame {
                val dialog = searchDialog
                for (sr in dialog.rows.filterIsInstance<Searchable>().take(6)) {
                    say("${sr.displayName}: ${dialog.rowInfo(sr).text} [${dialog.rowInfo(sr).tier ?: "no tier"}]")
                }
                say("Expected: a tier on every row with EU/t (64 EU/t is MV, 1.92k EU/t is EV)")
            }
            shot("search")
            /** Greenhouse recipes: the water shows its amount like the logs do. */
            shot("search-fluids") {
                searchDialog.searchBox.value = "oak log"
                searchDialog.updateSearchResultsSynchronously("oak log")
            }
            shot("search-filters") {
                val dialog = searchDialog
                val tiers = ClientSearch.Cache.globalRecipes.filter { it.categoryId == "macerator" }.take(500).mapNotNull { dialog.rowInfo(it).tier }.groupingBy { it }.eachCount()
                say("Macerator recipes by tier label: ${tiers.toSortedMap()} (expected no ULV: the lowest Macerator is LV)")
                say("oak log: ${dialog.queryEngine.computeSearchResults("oak log", null, OFF, null, null, ON).tabs.joinToString { "${it.name} ${it.count}" }}")
                val all = ClientSearch.Cache.globalRecipes.filter { it.isSupported == ON }
                say("Decoration hides ${all.count { ClientSearchFilter.Decoration.hides(it) }} of ${all.size} recipes (expected about 25,000, none of them for a real product)")
                val (hidden, kept) = all.partition { ClientSearchFilter.Decoration.hides(it) }
                val made = kept.flatMapTo(HashSet()) { it.outputIds.orEmpty().asList() }
                val lost = hidden.flatMap { it.outputIds.orEmpty().asList() }.filter { it !in made }.distinct()
                say("Things only hidden recipes make, by mod: ${lost.groupingBy { it.namespace }.eachCount()}")
                dialog.filterDialog.visible = ON
            }
            onGame { searchDialog.filterDialog.visible = OFF }
            /** With My tier on MV: what can be built first, the rest under Later with its reason. */
            val mine = CoreStorage.myTier
            for ((words, tier) in listOf("benzene" to Voltage.MV, "purified ore" to Voltage.ULV)) {
                onGame {
                    CoreStorage.myTier = tier
                    searchDialog.show(words)
                }
                val start = System.currentTimeMillis()
                while (ViewerEmi.Progression.known == null && System.currentTimeMillis() - start < 40_000) { Thread.sleep(100) }
                say("Tiers known after ${System.currentTimeMillis() - start} ms")
                shot("search-tier-${words.substringBefore(' ')}") {
                    val dialog = searchDialog
                    dialog.updateSearchResultsSynchronously(words)
                    val split = dialog.rows.indexOf(ClientSearch.Query.Later)
                    say("My tier $tier, \"$words\": $split rows, then Later with ${dialog.rows.size - split - 1} (expected some under Later)")
                    for (row in dialog.rows.drop(split + 1).take(8)) {
                        val need = dialog.queryEngine.later(row)
                        val name = (row as? Searchable)?.let { "${it.recipeId} [${dialog.rowInfo(it).tier}]" }
                            ?: (row as? ClientSearch.Query.FamilyRow)?.family?.title ?: row.javaClass.simpleName
                        say("  $name: ${need?.tier} ${need?.input ?: "power"}")
                    }
                    val wrong = dialog.rows.take(maxOf(split, 0)).filterIsInstance<Searchable>()
                        .filter { maxOf(Voltage.LV, tier) < (dialog.rowInfo(it).tier ?: Voltage.LV) }
                    say("  Above the line but over $tier: ${wrong.size} (expected 0) ${wrong.take(3).joinToString { it.recipeId.toString() }}")
                    dialog.scroll.show(minOf(split + 2, dialog.rows.size - 1))
                }
            }
            shot("search-tier-list") { searchDialog.let { it.mouseClicked(Mouse(it.layout().x + it.layout().w - 40.0, it.layout().y + 8.0, 0)) } }
            onGame {
                val menu = searchDialog.menu
                say("Tiers to pick: ${menu.items.size}, list open: ${menu.open} (expected 16, ON)")
            }
            val needs = ViewerEmi.Progression.known?.recipes.orEmpty().values
            say("Recipes with a known tier: ${needs.size}: ${needs.groupingBy { it.tier }.eachCount().toSortedMap()}")
            onGame {
                CoreStorage.myTier = mine
                searchDialog.hide()
            }
            for ((i, taker) in takers.withIndex()) {
                shot("search-wire-${i + 1}") {
                    val dialog = searchDialog
                    dialog.openForWire(OpenWire(Port(taker, Side.INPUT, 0), taker.posX - 80, taker.posY + 60, toggle(i == 1)))
                    val lines = dialog.rows.takeWhile { it !is Searchable }.map {
                        when (it) {
                            is ClientSearch.Query.ModuleRow -> "Module ${it.page.name}"
                            is ClientSearch.Query.TemplateRow -> "Template ${it.template.name} ${it.template.tier}"
                            else -> it.javaClass.simpleName
                        }
                    }
                    say("Wire ${i + 1}: ${lines.joinToString()}; lit row ${dialog.cursorIndex()}")
                }
                onGame {
                    val dialog = searchDialog
                    val wanted = dialog.rows.firstOrNull { if (i == 0) it is ClientSearch.Query.TemplateRow else it is ClientSearch.Query.ModuleRow }
                    if (wanted == null) { say("NOTHING TO PICK") } else { dialog.pick(wanted) }
                    val card = g.connections.firstOrNull { it.toNodeId == taker.id }?.let { g.findNodeById(it.fromNodeId) }
                    report.append("Picked: ${card?.name}, module ${card?.isModule}, ×${card?.machineCount}, " +
                        "wires ${g.connections.size}, search ${dialog.visible}\n")
                }
            }
            say("Expected: a template first, its module second and balanced to the wire; ${takers.size} wires, search OFF")
            shot("search-wired") { board.actionHandler.fitToView() }
        }
    }

    /**
     * Recipe search for "crushed ore": recipes that repeat per material are one row each; a click lists the materials, "iron" narrows them and the pick lands
     * on the board.
     */
    fun families() = onPage({
        /** A live push keeps the families the old code worked out. */
        CoreModelRecipe.Families.builtFor = -1
        searchDialog.show("crushed ore")
    }) {
        onGame {
            val dialog = searchDialog
            for (row in dialog.rows.take(8)) {
                say(if (row is ClientSearch.Query.FamilyRow) "Family: ${row.family.title} [${row.family.members[0].categoryName}], ${row.materials} of ${row.family.materialCount} materials" else "Row: ${(row as? Searchable)?.displayName ?: row}")
            }
            say("Families in all: ${CoreModelRecipe.Families.members.values.distinctBy { it.family }.size} over ${CoreModelRecipe.Families.members.size} recipes, from ${CoreModelRecipe.Families.materials.size} material names")
            say("Expected: family rows such as Crushed Ore → Purified Ore [Ore Washer]")
            (dialog.rows.firstOrNull { it is Searchable } as? Searchable)?.let { sr ->
                say("First plain row: in ${sr.inputIds?.joinToString()}, out ${sr.outputIds?.joinToString()}, material ${CoreModelRecipe.Families.material(sr) { CoreModelRecipe.Families.materialsIn(it) }}")
            }
        }
        val dialog = searchDialog
        shot("families-folded")
        val washing = dialog.rows.firstOrNull {
            it is ClientSearch.Query.FamilyRow && it.family.title.startsWith("Crushed") && it.family.title.contains("Purified")
        }
        if (washing == null) {
            say("No Crushed Ore → Purified Ore family row: stopped")
            onGame { dialog.hide() }
            return@onPage
        }
        shot("families-open") { dialog.pick(washing) }
        shot("families-iron") {
            say("Opened: ${dialog.openFamily?.title}, ${dialog.rows.size} rows listed")
            dialog.searchBox.value = "iron"
            dialog.updateSearchResultsSynchronously("iron")
            say("After typing iron: ${dialog.rows.filterIsInstance<Searchable>().take(4).joinToString { it.displayName }}")
        }
        onGame {
            dialog.pick(dialog.rows.first { it is Searchable })
            say("Placed: ${g.nodes.joinToString { it.name + ": " + it.inputs.joinToString { s -> s.displayName } }} (expected one card taking Crushed Iron Ore)")
        }
    }

    /** A card for any material from recipe search, then a source of Crushed Gold Ore wired into it: the card's names before and after. */
    fun generic() {
        val names = { n: CoreModelNode ->
            "${CoreSolverOres.cardName(n.parentGraph, n)}: in ${n.inputs.joinToString { CoreSolverOres.slotName(n, it, Side.INPUT) }}, out ${n.outputs.joinToString { CoreSolverOres.slotName(n, it, Side.OUTPUT) }}"
        }
        onPage({
            CoreModelRecipe.Families.builtFor = -1
            searchDialog.show("crushed ore")
        }) {
            onGame {
                val dialog = searchDialog
                dialog.pick(dialog.rows.first { it is ClientSearch.Query.FamilyRow && it.family.title == "Crushed Ore → Purified Ore" })
                dialog.pick(dialog.rows.first { it is ClientSearch.Query.AnyMaterial })
                say("Placed: ${names(g.nodes.first())}")
                say("Expected: Ore Washer (any Crushed Ore), in Crushed Ore and Water, out Purified Ore and byproducts")
            }
            shot("generic-any")
            shot("generic-gold") {
                val node = g.nodes.first()
                val source = supplyTile(Stack.item(id("gtceu:crushed_gold_ore"), "Crushed Gold Ore", 1.0), Supply.FIXED_RATE, node.posX - 260, node.posY + 40)
                board.rebuildWidgets()
                expect("Slot takes the wire", ClientGuiWires.Connection.canWire(g, source, 0, node, node.inputs.indexOfFirst { CoreSolverOres.Items.mentions(it.id, node.genericMaterial) }))
                board.actionHandler.wireIntoGeneric(source, 0, node, node.inputs.indexOfFirst { CoreSolverOres.Items.mentions(it.id, node.genericMaterial) },
                    "Crushed Gold Ore")
                say("After the wire: ${names(node)}; wires ${g.connections.size} (expected the gold recipe with its own byproducts, 1 wire)")
            }
        }
    }

    /** Switch Recipe on a Distillery: the products it can make, then the ways to make Benzene with their rate and power per unit, and a pick. */
    fun products() = onPage({ searchDialog.show("distillery") }) {
        onGame {
            val dialog = searchDialog
            dialog.pick(dialog.rows.first { it is ClientSearch.Query.Machine })
            say("Switch Recipe open: ${dialog.switchTargetNode != null}; rows: ${dialog.rows.take(6).joinToString { (it as? ClientSearch.Query.ProductRow)?.let { p -> "${p.name} (${p.recipes})" } ?: it.javaClass.simpleName }}")
            say("Expected: product rows with their recipe counts")
        }
        val dialog = searchDialog
        shot("products-list")
        val benzene = dialog.rows.firstOrNull { it is ClientSearch.Query.ProductRow && it.name == "Benzene" }
        if (benzene == null) {
            say("No Benzene row: stopped")
            onGame { dialog.hide() }
            return@onPage
        }
        shot("products-benzene") {
            dialog.pick(benzene)
            val ways = dialog.rows.filterIsInstance<Searchable>()
            for (sr in ways.take(6)) say("${sr.inputNames?.joinToString(" + ")}: ${dialog.productInfo(sr).text}")
            expect("Fastest first", ways.map { dialog.productInfo(it).rate }.let { it == it.sortedDescending() })
        }
        onGame {
            val first = dialog.rows.first { it is Searchable } as Searchable
            val told = dialog.productInfo(first).rate
            val node = dialog.switchTargetNode!!
            dialog.pick(first)
            dialog.openForSwitch(node, Port(node, Side.INPUT, 0))
            say("Input tile clicked: \"${dialog.searchBox.value}\" gives ${dialog.rows.take(5).joinToString { (it as? ClientSearch.Query.ProductRow)?.name ?: it.javaClass.simpleName }} (expected what the first input makes)")
            dialog.openForSwitch(node, Port(node, Side.OUTPUT, node.outputs.indexOfFirst { it.displayName == "Benzene" }))
            say("Output tile clicked: product ${dialog.openProduct?.name}, ${dialog.rows.size} ways (expected Benzene and its ways)")
            dialog.hide()
            say("Picked ${node.name}: the row said ${fmt("%.3f", told)}/s for one machine, the card makes ${fmt("%.3f", node.getOutputSlotRate(node.outputs.indexOfFirst { it.displayName == "Benzene" }, RateBasis.NOMINAL) / node.machineCount)}/s (expected the same)")
        }
    }

    /** The circuits note, which is a chart, and the production lines, which are buttons: each has to lead somewhere, so a misspelled :name: shows. */
    fun chart() = onPage({ dialogs.openNotes("monifactory/circuits") }) {
        val notes = dialogs.notesDialog!!
        shot("circuits")
        for (page in get { notes.pages.filter { it.key.startsWith("monifactory/") && it.kind != ClientNotebook.PageKind.FOLDER }.map { it.key } }) {
            onGame { notes.go(page) }
            Thread.sleep(300)
            val name = page.removePrefix("monifactory/").replace('/', '-')
            shot(name)
            for (screen in 1..3) {
                if (get { notes.pageScroll.max() } <= notes.pageScroll.h * (screen - 1)) break
                shot("$name-$screen") { notes.pageScroll.moveTo(notes.pageScroll.h * screen) }
            }
        }
        for (page in listOf("wood-and-plants", "late-game", "platinum-group")) {
            shot(page) { notes.go("gtnh/flowcharts/$page") }
            shot("$page-lower") { notes.pageScroll.moveTo(400) }
        }
        val arrow = notes.laidOut!!.placed.first { "EU/t" in it.word.tip.orEmpty() }
        onGame { notes.pageScroll.moveTo(arrow.y - 80) }
        Thread.sleep(300)
        notes.pageScroll.let { pointTo(it.x + arrow.x + 20.0, it.y - it.offset + arrow.y + 14.0) }
        shot("map-tooltip")
        shot("veins") { notes.go("monifactory/veins") }
        val material = notes.laidOut!!.placed.first { it.word.link.orEmpty().startsWith(ClientNoteText.PICK) && "Iron" in it.word.link!! }
        shot("veins-iron") { notes.follow(material.word.link!!) }
        shot("veins-places") {
            notes.follow(material.word.link!!)
            for (place in listOf("Overworld", "Nether")) notes.follow(ClientNoteText.PICK + "Where+=" + place)
        }
        val copper = get { notes.laidOut!!.placed.first { it.word.link.orEmpty().startsWith(ClientNoteText.PICK) && "Copper" in it.word.link!! }.word.link!! }
        shot("veins-places-copper") { notes.follow(copper) }
        shot("lines") { notes.go("monifactory/lines") }
        val buttons = notes.laidOut!!.placed.filter { it.word.height == ClientNoteText.ENTRY_H }
        expect("Of ${buttons.size} buttons, leading nowhere", buttons.count { it.word.link == null }, 0)
        val button = buttons.first { it.word.tip.orEmpty().startsWith("Epoxy") }
        onGame { notes.pageScroll.moveTo(button.y - 80) }
        Thread.sleep(300)
        notes.pageScroll.let { pointTo(it.x + button.x + 20.0, it.y - it.offset + button.y + 14.0) }
        shot("lines-epoxy")
        shot("lines-automation") { notes.pageScroll.moveTo(notes.pageScroll.max()) }
        shot("lines-gtnh") { notes.go("gtnh/lines") }
        shot("lines-gtnh-automation") { notes.pageScroll.moveTo(notes.pageScroll.max()) }
        onGame { notes.close() }
    }

    /** Notes: the power guide, how to write, a manual page, and a note of the player's with a link and a ticked box, read, edited, and with the symbols. */
    fun notes() {
        machine("gtceu:pyrolyse_oven", "Pyrolyse Oven", 1.0, 0.0, 0.0, "minecraft:dark_oak_log", "minecraft:charcoal")
        val file = ClientNotebook.Shelf.write(null, "Check note", "At 10:30:15 a < b.\n\n- [ ] :mv: **Build** the :gtceu:pyrolyse_oven: oven\n- [x] {orange done}, see [power](power)")
        try {
            onPage {
                val notes = dialogs.notesDialog!!
                val shots = listOf<Pair<String, () -> Unit>>("power" to { dialogs.openNotes("power") }, "power-bars" to { notes.pageScroll.offset = 230 },
                    "power-link" to {
                        notes.follow("open:power:hv:nitrobenzene")
                        val power = dialogs.powerDialog!!
                        if (PowerLines.load()) power.refresh()
                        say("Power link: ${power.tier}, \"${power.searchBox.value}\", ${power.plans.size} rows (expected HV, nitrobenzene, 2 or more)")
                    }, "writing" to { dialogs.powerDialog!!.close(); notes.go("writing") }, "oil" to { notes.go("monifactory/oil") }, "ores" to { notes.go("monifactory/ores") },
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
                        expect("Ticked", "- [x] :mv:" in notes.page.text)
                    }, "editor" to {
                        notes.edit()
                    }, "symbols" to {
                        notes.type("Typed :benzene: ")
                        notes.picking = ON
                    }, "symbols-found" to { notes.symbolBox.value = "turbine" })
                for ((name, step) in shots) { shot(name) { step() } }
                onGame {
                    notes.stopEditing()
                    expect("Saved", "Typed :benzene:" in Files.readString(file))
                    notes.follow("power")
                    expect("Link leads to", notes.page.key, "power")
                    notes.close()
                }
            }
        } finally { Files.deleteIfExists(file) }
    }

    /** Notes' folders: a note is dragged into a new one, which is then renamed and deleted; the note ends in My Notes. */
    fun noteFolders() {
        val shelf = ClientNotebook.Shelf
        val note = shelf.write(null, "Check dragged note", "- [ ] one")
        val made = ArrayList<Path>()
        fun files() = Files.walk(shelf.folder).use { all -> all.map { shelf.folder.relativize(it).toString().replace('\\', '/') }.toList() }
        try {
            onPage {
                val notes = dialogs.notesDialog!!
                fun rowY(key: String) = notes.listScroll.let { it.y - it.offset + notes.rows().indexOfFirst { row -> row.first.key == key } * ClientNotebook.ROW_H + 8.0 }
                shot("naming") {
                    dialogs.openNotes(shelf.keyOf(note))
                    notes.newFolder()
                    made.add(notes.renaming!!.file!!)
                }
                onGame {
                    notes.renameBox.value = "Check: Steel?"
                    notes.keyPressed(Key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER))
                    made.add(shelf.folder.resolve("Check Steel"))
                }
                val steel = shelf.folderKey(made[1])
                expect("Named", notes.pages.any { it.key == steel })
                shot("named")
                val x = notes.listScroll.x + 60.0
                shot("dragging") {
                    notes.mouseClicked(Mouse(x, rowY(shelf.keyOf(note))))
                    notes.mouseDragged(Mouse(x + 10, rowY(steel)))
                }
                // A click while the drag still hangs, as when its release went missing: this crashed the game once.
                onGame { notes.mouseClicked(Mouse(x, rowY("monifactory/ores"))) }
                Thread.sleep(200)
                expect("A click ends a stuck drag", notes.dragging == OFF)
                onGame {
                    notes.mouseClicked(Mouse(x, rowY(shelf.keyOf(note))))
                    notes.mouseDragged(Mouse(x + 10, rowY(steel)))
                }
                shot("dropped") { notes.mouseReleased(Mouse(x + 10, rowY(steel))) }
                expect("In the folder", "Check Steel/check-dragged-note.md" in files())
                say("Still open: ${notes.page.title}")
                shot("folded") {
                    notes.mouseClicked(Mouse(x, rowY(steel)))
                    notes.openFolderMenu(notes.ownFolder(steel)!!)
                }
                shot("delete") {
                    notes.menu.open = OFF
                    notes.deleteFolder(notes.ownFolder(steel)!!)
                }
                onGame { dialogs.confirmDialog!!.enter() }
                expect("Back in My Notes", "check-dragged-note.md" in files())
                expect("Folder gone", "Check Steel" !in files())
                shot("manual") { notes.go("manual") }
                expect("The manual opens on", notes.page.key, "manual/basics")
                onGame { notes.go("manual/search") }
                Thread.sleep(200)
                val third = notes.laidOut!!.sections[2]
                shot("sections") { notes.mouseClicked(Mouse(notes.sectionScroll.x + 40.0, notes.sectionScroll.y + 2 * ClientNotebook.ROW_H + 8.0, 0)) }
                expect("Of ${notes.laidOut!!.sections.size} sections, a click lights", notes.jumped?.title, third.title)
                say("Page scrolled to ${notes.pageScroll.offset} of ${third.y}")
                onGame { notes.close() }
            }
        } finally {
            // Never "made + note": a Path is a list of its folder names, and those would be deleted.
            for (file in listOfNotNull(note, made.getOrNull(1)?.resolve(note.fileName)) + made) Files.deleteIfExists(file)
        }
    }

    /** Switch Recipe as the first pop-up of a new screen: the whole machine name shows in the search box. */
    fun switch() {
        val oven = machine("gtceu:pyrolyse_oven", "Pyrolyse Oven", 1.0, 0.0, 0.0, "minecraft:dark_oak_log", "minecraft:charcoal")
        onPage({ searchDialog.openForSwitch(oven) }) {
            onGame { say("The box holds \"${searchDialog.searchBox.value}\": the picture must show all of it") }
            shot("switch")
            onGame { searchDialog.hide() }
        }
    }

    /** Set How Much to Take: a module short of logs is set to 8 logs/s, and Balance fits the machine before it to that. */
    fun inputrate() {
        val grower = machine("gtceu:lv_chemical_reactor", "Grower", 1.0, 0.0, 0.0, "minecraft:bone_meal", "minecraft:oak_log")
        val oven = machine("gtceu:lv_chemical_reactor", "Oven", 65.3, W + 100, 0.0, "minecraft:oak_log", "minecraft:charcoal")
        val press = machine("gtceu:lv_chemical_reactor", "Press", 65.3, 2 * W + 200, 0.0, "minecraft:charcoal", "minecraft:diamond")
        wire(grower, oven, press)
        onPage({
            group(oven, press)
            board.actionHandler.fitToView()
        }) {
            onGame {
                say("Module takes ${fmt("%.3f", moduleCard.getInputSlotRate(0, RateBasis.NOMINAL))}/s at ×${moduleCard.machineCount}, short")
                menu.openForPort(board.width / 2.0, 60.0, board.findWidgetForNode(grower)!!, Side.OUTPUT, 0)
                say("Output menu starts with \"${menu.items[0].label}\"")
                menu.openForPort(board.width / 2.0, 60.0, board.findWidgetForNode(moduleCard)!!, Side.INPUT, 0)
                say("Input menu starts with \"${menu.items[0].label}\"")
            }
            shot("inputrate-menu")
            shot("inputrate-dialog") {
                menu.items[0].action!!()
                menu.close()
                dialogs.targetOutputRateDialog!!.rateEditBox.value = "8/s"
            }
            shot("inputrate-after") {
                dialogs.targetOutputRateDialog!!.applyRate(ON)
                report.append("After: takes ${fmt("%.4f", moduleCard.getInputSlotRate(0, RateBasis.NOMINAL))}/s (expected 8), ×${moduleCard.machineCount}; the grower makes ")
                say("${fmt("%.4f", grower.getOutputSlotRate(0, RateBasis.NOMINAL))}/s with ×${grower.machineCount} (expected 8 or just over)")
            }
            onGame {
                board.actionHandler.undo()
                expect("After undo", g.nodes.map { it.machineCount }, "[1.0, 1.0]")
            }
        }
    }

    /** What a module is named after: the end of its line by itself, another slot when picked in the slot menu, on its card and on its page. */
    fun modulemain() {
        // Not a Macerator: its second output is locked at LV.
        val oven = machine("gtceu:lv_chemical_reactor", "Oven", 1.0, 0.0, 0.0, "minecraft:oak_log", "minecraft:charcoal")
        oven.addOutput(Stack.fluid(id("gtceu:wood_tar"), "Wood Tar", 100.0))
        val still = CoreModelNode.create(id("gtceu:lv_ore_washer"), "Still", 100.0, 30.0, Voltage.LV)
        still.addInput(Stack.fluid(id("gtceu:wood_tar"), "Wood Tar", 100.0))
        still.addOutput(Stack.fluid(id("gtceu:benzene"), "Benzene", 40.0))
        still.setPos(W + 100, 0.0)
        g.addNode(still)
        g.addConnection(oven.id, 1, still.id, 0)
        onPage({
            group(oven, still)
            board.actionHandler.fitToView()
        }) {
            onGame {
                say("By itself: ${g.nodes.single().name} (expected -> Benzene)")
                say("All modules: ${CoreStorage.pageManager.pages.filter { it.isModuleSubPage }.map { it.name }}")
            }
            val card = g.nodes.single()
            fun open(node: CoreModelNode, item: String) = menu.openForPort(board.width / 2.0, 60.0, board.findWidgetForNode(node)!!, Side.OUTPUT, node.outputs.indexOfFirst { it.id?.path == item })
            fun pick(): String = menu.items.last { it.label?.contains("Main") == true }.let { row -> row.action!!(); menu.close(); row.label!! }
            shot("modulemain-menu") { open(card, "charcoal") }
            shot("modulemain-page") {
                say("\"${pick()}\" on Charcoal: ${card.name} (expected -> Charcoal)")
                open(card, "charcoal")
                say("\"${pick()}\": ${card.name} (expected -> Benzene)")
                board.openModuleSubPage(card)
                board.actionHandler.fitToView()
                open(oven, "charcoal")
            }
            onGame {
                say("On its page \"${pick()}\": ${CoreStorage.pageManager.activePage.name}, card ${card.name} (expected -> Charcoal)")
                board.returnToParentPage()
            }
        }
    }

    /** Switch Recipe on a Combustion Generator, whose recipes make only power: a row per fuel, and a click on an input tile keeps its fuel. */
    fun fuels() = onPage({ searchDialog.show("combustion generator") }) {
        onGame {
            val dialog = searchDialog
            dialog.pick(dialog.rows.first { it is ClientSearch.Query.Machine })
            say("Search \"${dialog.searchBox.value}\": ${dialog.rows.size} rows: ${dialog.rows.take(12).joinToString { (it as? Searchable)?.inputNames?.joinToString("+") ?: it.javaClass.simpleName }} (expected the fuels)")
        }
        val dialog = searchDialog
        shot("fuels")
        onGame {
            val node = dialog.switchTargetNode!!
            dialog.pick(dialog.rows.last { it is Searchable })
            say("Picked the last one: ${node.name}, burns ${node.inputs.map { it.displayName }}")
            dialog.openForSwitch(node, Port(node, Side.INPUT, 0))
            say("Input tile clicked: \"${dialog.searchBox.value}\" gives ${dialog.rows.size} rows (expected 1 or more)")
            dialog.hide()
        }
    }

    /** Recipe search for "ebf": the machine rows, then a click on the first places the machine and lists its recipes. */
    fun machines() = onPage({ searchDialog.show("ebf") }) {
        onGame {
            val dialog = searchDialog
            for (row in dialog.rows.take(4)) {
                say(if (row is ClientSearch.Query.Machine) "Machine: ${row.name} (${row.count} recipes, first ${row.first.displayName})"
                    else "Recipe: ${(row as Searchable).displayName}")
            }
            say("Expected: Electric Blast Furnace as the first row")
            dialog.pick(dialog.rows[0])
            val node = g.nodes.first()
            expect("Recipe list open for the placed ${node.name}", dialog.switchTargetNode === node)
            say("Head row name: ${CoreSolverOres.headName(node)} (expected the machine alone)")
        }
        shot("machine")
        onGame { searchDialog.hide() }
    }

    /**
     * Machine settings, worked with real clicks: an EBF's part boxes (its coil too) and both pickers, its pattern, a machine with a parallel hatch, a
     * distillation tower and a single block.
     */
    fun multiblock() {
        val stats = { n: CoreModelNode ->
            "tier ${n.targetTier}, ${n.overclockResult.overclocks} OC, ${fmt("%.2f s", n.role.effectiveDurationSeconds)}, ${fmt("%.0f EU/t", n.overclockResult.eut)}"
        }
        onPage({ searchDialog.show("ebf") }) {
            onGame { openFirst() }
            val dialog = get { dialogs.machineConfigDialog!! }
            val parts = dialog.partsView
            val node = get { dialog.node!! }
            val list = {
                get {
                    parts.boxes(node).joinToString(", ") {
                        "${it.addon.id.substringAfter(':')}${if (it.origin == ClientDialogAddons.Parts.Origin.AUTO) " (auto)" else ""}${if (it.carries.isEmpty()) "" else " [${it.carries.joinToString { s -> s.displayName }}]"}"
                    }
                }
            }
            // Clicks what was drawn there last: find gets the clickable areas, in the pop-up's own coordinates. It runs on the game thread, where get would
            // wait for itself
            val middle = { find: (List<ClientDialog.Kit.Hit>) -> ClientDialog.Kit.Hit ->
                val h = find(dialog.kit.hits)
                (h.x + h.w / 2.0 - board.width / 2) * dialog.zoom + board.width / 2 to (h.y + h.h / 2.0 - board.height / 2) * dialog.zoom + board.height / 2
            }
            val click = { button: Int, find: (List<ClientDialog.Kit.Hit>) -> ClientDialog.Kit.Hit ->
                Thread.sleep(300)
                onGame {
                    middle(find).let { (x, y) -> dialog.mouseClicked(Mouse(x, y, button)) }
                    dialog.mouseReleased(Mouse(0.0, 0.0))
                }
                Thread.sleep(300)
            }
            // The box of the nth part of a slot; it knows where it was drawn
            val boxOf = { slot: ClientDialogAddons.PartSlot, nth: Int -> parts.boxes(node).filter { it.slot == slot }[nth] }
            // Scrolls the columns so that box is whole
            val reveal = { slot: ClientDialogAddons.PartSlot, nth: Int ->
                onGame { boxOf(slot, nth).let { parts.scroll.show(it.y - parts.scroll.y + parts.scroll.offset(), parts.heightOf(it)) } }
            }
            // Opens the energy box's dropdown: 0 tier, 1 type, 2 amount
            val energyField = { i: Int ->
                reveal(ClientDialogAddons.PartSlot.ENERGY, 0)
                click(0) { hits ->
                    boxOf(ClientDialogAddons.PartSlot.ENERGY, 0).let { b -> hits.first {
                        it.x == b.x + ClientDialogAddons.Parts.FIELDS_X && it.y == b.y + ClientDialogAddons.Parts.FIELDS_Y + i * ClientDialogAddons.Parts.FIELD_STEP
                    } }
                }
            }
            val setTier = { slot: ClientDialogAddons.PartSlot, nth: Int, tier: Voltage ->
                reveal(slot, nth)
                if (slot == ClientDialogAddons.PartSlot.ENERGY) { energyField(0) }
                else { click(0) { hits -> boxOf(slot, nth).let { b -> hits.first { it.h == 14 && it.x > b.x && it.y == b.y + 3 } } } }
                click(0) { hits ->
                    hits.filter { it.h == ClientDialogAddons.Parts.TIER_H }[parts.picker!!.rows.indexOfFirst { it.tier == tier }]
                }
            }
            val setKind = { slot: ClientDialogAddons.PartSlot, word: String ->
                reveal(slot, 0)
                click(1) { hits -> boxOf(slot, 0).let { b -> hits.first { it.x == b.x && it.y == b.y } } }
                shot("kinds_" + slot.name.lowercase())
                click(0) { hits ->
                    hits.filter { it.h == ClientDialogAddons.Parts.KIND_H }[parts.picker!!.rows.indexOfFirst { it.addon!!.id.contains(word) }]
                }
            }
            shot("before")
            get { middle { hits -> boxOf(ClientDialogAddons.PartSlot.COIL, 0).let { b -> hits.first { it.x == b.x && it.y == b.y } } } }
                .let { (x, y) -> pointTo(x, y) }
            shot("coil")
            say("Nothing chosen: ${stats(node)}\n  boxes: ${list()}\n  parts list: ${get { node.adapter.resolveStructureParts(node, OFF).joinToString { "${it.amount}x ${it.itemId?.path}" } }}")
            click(0) { hits -> hits.first { it.h == 18 && it.y >= parts.scroll.y } }
            say("An energy hatch added: ${stats(node)}\n  boxes: ${list()}")
            for (coil in listOf("nichrome", "cupronickel", "naquadah")) {
                setKind(ClientDialogAddons.PartSlot.COIL, coil)
                expect("One coil, $coil", get { node.addons.filter { it.category == CoreCatalogAddon.Category.COIL }.map { it.id } },
                    listOf("gtceu:${coil}_coil_block"))
                say("  recipe needs ${node.recipeTemperature} K: ${stats(node)}\n  boxes: ${list()}")
                shot("coil_$coil")
            }
            // Picks the energy hatches' type, then how many
            val setEnergy = { count: Int, amps: Int, name: String ->
                for (i in 1..2) {
                    energyField(i)
                    shot(name + (if (i == 1) "_type" else "_amount"))
                    onGame { for (r in parts.picker!!.rows) say("  ${r.tier} ${r.lead} ${r.name}: ${r.info}") }
                    click(0) { hits ->
                        hits.filter { it.h == if (i == 1) ClientDialogAddons.Parts.KIND_H else ClientDialogAddons.Parts.TIER_H }[parts.picker!!.rows.indexOfFirst {
                            it.lead == if (i == 1) "${amps}A" else "$count"
                        }]
                    }
                }
            }
            setEnergy(2, 2, "energy")
            say("Two of 2A: ${stats(node)}\n  boxes: ${list()}")
            energyField(0)
            shot("tiers")
            onGame { dialog.keyPressed(Key(GLFW.GLFW_KEY_ESCAPE)) }
            expect("Esc closed only the picker", get { dialog.isVisible && parts.picker == null })
            setTier(ClientDialogAddons.PartSlot.ENERGY, 0, Voltage.HV)
            say("Both HV: ${stats(node)} (expected EV, 2 OC, 1920 EU/t)")
            setEnergy(1, 2, "energy_hv")
            expect("Hatches back to one", get { parts.energyHatches(node).size }, 1)
            setEnergy(2, 2, "energy_hv2")
            setKind(ClientDialogAddons.PartSlot.ITEM_IN, "me_input_bus")
            setKind(ClientDialogAddons.PartSlot.MAINTENANCE, "configurable")
            setTier(ClientDialogAddons.PartSlot.MUFFLER, 0, Voltage.IV)
            say("ME input bus, configurable maintenance, IV muffler: ${stats(node)}\n  boxes: ${list()}\n  tabs: ${get { dialog.addonCatalogView.categories(node).joinToString { it?.name() ?: "PARTS" } }}")
            shot("after")
            for ((i, name) in listOf("Lowest", "HV").withIndex()) {
                shot("group_$name") { parts.picker = ClientDialogAddons.Parts.Picker("", 60, 60, parts.groupRows(node, ClientDialogAddons.Column.OUTPUT)) }
                click(0) { hits ->
                    hits.filter { it.h == ClientDialogAddons.Parts.TIER_H }[parts.picker!!.rows.indexOfFirst { if (i == 0) it.tier == null else it.tier == Voltage.HV }]
                }
                say("Outputs to $name: ${list()}")
            }
            shot("structure") {
                dialog.setSelectedCategory(CoreCatalogAddon.Category.STRUCTURE)
                val plan = CompatGregtechMultiblocks.Patterns.plan(node.machineIcon)
                say("Layers: ${plan?.layers?.joinToString(" | ") { it.joinToString("/") }}")
                for (l in plan?.legend.orEmpty()) { say("  ${l.letter} ${l.role} x${l.count}: ${dialog.structureView.describe(l).joinToString("; ")}") }
            }
            // One that grows upwards, one that grows sideways and a big one: the tab only looks at the machine
            val furnace = get { node.machineIcon }
            for (name in listOf("distillation_tower", "assembly_line", "mega_blast_furnace")) {
                shot("structure_$name") {
                    node.machineIcon = id("gtceu:$name")
                    val plan = CompatGregtechMultiblocks.Patterns.plan(node.machineIcon)!!
                    say("$name grows in ${plan.grows} ${plan.repeats}: ${plan.layers.take(4).joinToString(" | ") { it.joinToString("/") }}")
                }
            }
            onGame { node.machineIcon = furnace }
            for (name in listOf("distillation tower", "centrifuge", "macerator")) {
                onGame {
                    dialog.close()
                    searchDialog.show(name)
                }
                Thread.sleep(1000)
                shot(name.replace(' ', '_')) {
                    openFirst()
                    val n = dialog.node!!
                    if (n.isMultiblock) {
                        for (i in 1..12) n.addOutput(Stack.fluid(id("minecraft:water"), "Water", 10.0 * i))
                        dialog.changed()
                    }
                    say("${n.name}: multiblock ${n.isMultiblock}, ${if (parts.shows(n)) parts.boxes(n).size else 0} boxes, steam single block ${n.supportsSteamMode()} (expected only for the macerator), tabs ${dialog.addonCatalogView.categories(n).joinToString { it?.name() ?: "PARTS/ALL" }.ifEmpty { "none" }}")
                }
                onGame {
                    val n = dialog.node!!
                    if (name == "macerator") {
                        n.steamMode = SteamMode.HIGH_PRESSURE
                        expect("  HP steam", "${n.machineIcon}, multiblock ${n.isMultiblock}", "gtceu:hp_steam_macerator, multiblock false")
                        n.steamMode = SteamMode.NONE
                    }
                    if (n.isMultiblock) {
                        dialog.mouseScrolled(Mouse(board.width / 2.0, board.height / 2.0, scroll = -3.0))
                        expect("  the wheel scrolls the columns", parts.scroll.offset > 0)
                    }
                }
            }
            // The macerator's Tier row, whose tier and steam labels are clicked; then its Machine tab, and on to the multiblock
            val macerator = get { dialog.node!! }
            val tab = dialog.machinesView
            for (label in listOf("LP", "LV", "EV", "HP", "LP", "LV")) {
                val at = get {
                    // The first LP is asked of the HV recipe, which steam can't run; then it becomes an LV one
                    if (label == "LV") {
                        macerator.baseEUt = 16.0
                        macerator.recipeTier = Voltage.LV
                    }
                    dialogs.openMachineConfigDialog(macerator, CoreCatalogAddon.Category.MACHINE)
                    tab.current()!!.choices.indexOfFirst {
                        (it.tier?.name ?: ClientDialogMachine.Machines.steamLabel(it.id)) == label
                    }
                }
                if (at < 0) {
                    say("The Tier row has no $label (recipe is ${macerator.recipeTier})")
                    continue
                }
                click(0) { hits -> hits.filter { it.h == 16 && it.w != 12 && it.y == dialog.frame(0.0, 0.0).y + 48 }[at] }
                say("Tier row to $label: ${macerator.machineIcon}, tier ${macerator.targetTier}, steam ${macerator.steamMode}, ${fmt("%.2f s", macerator.role.effectiveDurationSeconds)}, still open ${dialog.isVisible}")
            }
            shot("machines")
            onGame {
                for (e in tab.entries) {
                    say("  ${e.tier ?: "-"} ${e.displayName}${e.choices.joinToString(" ", " [", "]") { c -> c.tier?.name ?: ClientDialogMachine.Machines.steamLabel(c.id)!! }}: ${e.tooltip.drop(2).dropLast(1).joinToString("; ") { it.string }}")
                }
            }
            click(0) { hits ->
                hits.filter { it.h == ClientDialogMachine.Machines.ROW_HEIGHT }[tab.entries.indexOfFirst { it.id.path == "large_maceration_tower" }]
            }
            say("Clicked its row: ${macerator.machineIcon}, multiblock ${macerator.isMultiblock}, tab ${dialog.selectedCategory?.name()}")
            onGame { dialog.setSelectedCategory(null) }
            Thread.sleep(300)
            shot("parallel") {
                val n = dialog.node!!
                val hatches = parts.options(n)[ClientDialogAddons.PartSlot.PARALLEL].orEmpty()
                parts.add(n, ClientDialogAddons.PartSlot.PARALLEL)
                dialog.changed()
                say("${n.machineIcon}: parallel hatches ${hatches.joinToString(" ") { "${ClientDialogAddons.tierOf(it)}=${it.parallelMultiplier}x" }}; the + row put in ${n.addons.lastOrNull()?.id}, parallel ${n.totalParallel}")
                parts.boxes(n).firstOrNull { it.slot == ClientDialogAddons.PartSlot.PARALLEL }?.let { b -> parts.change(n, b, hatches.last()) }
                dialog.changed()
                say("  changed to ${hatches.lastOrNull()?.id}: parallel ${n.totalParallel}")
            }
            shot("card_tiers") {
                dialog.close()
                val widget = board.findWidgetForNode(node)!!
                val b = widget.layoutBounds
                val spot = (0..200).map { Pair(b.cardBounds.x + b.cardBounds.width / 2.0, b.cardBounds.y + b.cardBounds.height - 1.0 - it) }.first {
                    b.isGrabArea(it.first, it.second)
                }
                widget.checkDoubleClick(spot.first, spot.second)
                widget.checkDoubleClick(spot.first, spot.second)
                expect("Double-click on the card opens its settings", dialog.isVisible && dialog.node === node)
                dialog.close()
                menu.openForMachineTier(board.width / 3.0, 60.0, widget)
            }
            shot("page_tiers") {
                val page = CoreStorage.pageManager.activePage
                menu.openForPageTier(board.width / 3.0, 40.0, page)
            }
            shot("page_settings") {
                menu.close()
                dialogs.openPageSettingsDialog(CoreStorage.pageManager.activePage)
            }
            onGame {
                dialogs.closeAllDialogs()
                menu.openForMachineTier(board.width / 3.0, 60.0, board.findWidgetForNode(node)!!)
            }
            shot("steam") {
                say("Tier list on the card, now ${stats(node)}:")
                for (i in menu.items) say("  ${i.tier ?: "title"} ${i.label} ${i.shortcut.orEmpty()}")
                val iv = menu.items.first { it.tier == Voltage.IV }
                menu.close()
                iv.action!!()
                say("Picked IV, which said ${iv.label}: ${stats(node)}, hatches ${parts.energyHatches(node).joinToString { it.id }} (expected two of IV)")
                board.actionHandler.undo()
                say("Undone: ${stats(node)}")
                board.selectNode(macerator.id, OFF)
                expect("Side panel for a machine", board.detailsPanel.isVisible, false)
                val single = machine("gtceu:lv_combustion_generator", "Combustion", 3.0, 0.0, 0.0, "minecraft:coal", "minecraft:charcoal")
                single.setGenerator(PowerFlow.GENERATOR)
                val steam = g.nodes.first { it.name.orEmpty().startsWith("Centrifuge") || it.name.orEmpty().contains("Centrifuge") }
                board.actionHandler.switchMachineWorkstation(steam,
                    CoreModelNodeLogic.Workstations.getMultiblockWorkstations(steam).first { CoreCatalogMultiblocks.isSteamMultiblock(it) })
                steam.machineCount = 3.0
                dialogs.openMachineConfigDialog(steam)
                report.append("Steam Separator: ${steam.machineIcon}, ${steam.steamMode}, ${dialog.steamPerTick(steam)} mB/t; ")
                steam.steamMode = SteamMode.LOW_PRESSURE
                dialog.changed()
                say("at LP ${dialog.steamPerTick(steam)} mB/t, multiblock ${steam.isMultiblock}")
                dialog.close()
                board.actionHandler.undo()
                expect("Undo after closing", g.findNodeById(steam.id)!!.steamMode, "HIGH_PRESSURE")
                dialogs.openMachineConfigDialog(g.findNodeById(steam.id))
            }
            shot("combustion") {
                dialog.close()
                val generator = g.nodes.last { it.name == "Combustion" }
                dialogs.openMachineConfigDialog(generator)
                CompatGregtechCombustion.syncCombustionMachine(generator, Voltage.HV)
                dialog.changed()
                say("Combustion generator to HV: ${generator.machineIcon}, tier ${generator.targetTier}")
                val furnace = machine("gtceu:lv_electric_furnace", "Smelting", 1.0, 0.0, 0.0, "minecraft:raw_iron", "minecraft:iron_ingot")
                furnace.recipeCategoryId = id("minecraft:smelting")
                say("Furnace tiers: ${ClientDialogMachine.findTierMachines(furnace).keys.joinToString(" ")}, steam ${furnace.supportsSteamMode()}, header ${com.gregsheet.compat.CompatGui.getHandlerForNode(furnace).getModId()}")
            }
            // Clicks in the window's corner, beside the pop-up: with a part list open the first one closes only that
            onGame { dialogs.openMachineConfigDialog(g.findNodeById(node.id)) }
            Thread.sleep(300)
            onGame {
                val n = dialog.node!!
                val b = parts.boxes(n).first { it.slot == ClientDialogAddons.PartSlot.ENERGY }
                parts.picker = ClientDialogAddons.Parts.Picker("", 0, 0, parts.kindRows(n, b, b.slot!!))
            }
            Thread.sleep(300)
            for (n in 1..2) {
                onGame {
                    dialogs.handleMouseClicked(Mouse(1.0, board.height - 1.0))
                    expect("Click $n outside: pop-up and part list open", dialog.isVisible to (parts.picker != null), (n == 1) to false)
                }
                Thread.sleep(300)
            }
        }
    }

    /** Places the first search result and opens its machine settings. */
    fun openFirst() {
        searchDialog.pick(searchDialog.rows[0])
        searchDialog.hide()
        dialogs.openMachineConfigDialog(g.nodes.last())
    }

    /** A source or drain junction of one item at a fixed 0.4/s. */
    fun supplyTile(item: Stack, mode: Supply, x: Double, y: Double) = CoreModelNode.createJunction(x, y).also {
        it.bindJunctionIngredient(item)
        it.targetBatchAmount = 0.0
        it.supplyMode = mode
        if (mode == Supply.FIXED_RATE) { it.externalSupplyRate = 0.4 }
        else { it.externalDrainRate = 0.4 }
        g.addNode(it)
    }

    /** Overview rows as "Raw Iron 0.40/s". */
    fun rows(rates: Map<Stack, Double>) = rates.map { (stack, rate) -> "${stack.displayName} ${fmt("%.2f/s", rate)}" }

    // ---- Helpers ----
    /** Zooms the board to 0.25 round the window's middle, where cards show only their machine and count. */
    fun zoomFarOut() {
        onGame {
            val cx = board.width / 2.0
            val cy = board.height / 2.0
            board.setView(cx - board.toCanvasX(cx) * 0.25, cy - board.toCanvasY(cy) * 0.25, 0.25)
        }
        Thread.sleep(400)
    }

    /** Opens the calculator on a page of the check's own, sets it up, runs the steps, then puts everything back. */
    fun onPage(setup: () -> Unit = { if (g.nodes.isNotEmpty()) board.actionHandler.fitToView() }, steps: () -> Unit) {
        val mc = Minecraft.getInstance()
        val pages = CoreStorage.pageManager
        var screenBefore: Screen? = null
        var pageBefore = 0
        val settingsBefore = CoreStorage.Settings().also { copyFields(CoreStorage.settings.saved, it.saved) }
        val unitBefore = ClientGuiFormat.activeTimeUnit
        val temp = Page(UUID.randomUUID().toString(), "Check: $name (temporary)", g)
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
            onGame {
                board = mc.screen as? ClientGuiScreen ?: throw IllegalStateException("the calculator did not open")
                setup()
            }
            Thread.sleep(800)
            steps()
        } finally {
            onGame {
                ClientNotebook.Kept.filters.clear()
                ClientNotebook.Kept.filters.putAll(filtersBefore)
                pages.removePage(temp)
                for (made in pages.pages.filter { it.isModuleSubPage && it.id !in modulesBefore }) pages.removePage(made)
                pages.switchPage(pageBefore)
                ClientGuiFormat.activeTimeUnit = unitBefore
                // Twice, for the left panel: the new screen reads it as it opens, and the old one writes its own as it closes.
                repeat(2) {
                    copyFields(settingsBefore.saved, CoreStorage.settings.saved)
                    if (it == 0) { screenBefore.let { s -> if (s is ClientGuiScreen) ClientGuiScreen.openScreen(s.previousScreen) else mc.setScreen(s) } }
                }
            }
        }
    }

    fun machine(machine: String, name: String, count: Double, x: Double, y: Double, input: String, output: String, graph: CoreModelGraph = g) =
        CoreModelNode.create(id(machine), name, 100.0, 30.0, Voltage.LV).also {
            it.addInput(Stack.item(id(input), input, 1.0))
            it.addOutput(Stack.item(id(output), output, 1.0))
            it.machineCount = count
            it.setPos(x, y)
            graph.addNode(it)
        }

    /** Moves the real mouse over a board position, so hover effects show in the next picture. */
    fun pointAt(canvasX: Double, canvasY: Double) = get { board.toScreenX(canvasX) to board.toScreenY(canvasY) }.let { (x, y) -> pointTo(x, y) }

    /** The same over a position on the screen, in GUI pixels. */
    fun pointTo(screenX: Double, screenY: Double) {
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
}
