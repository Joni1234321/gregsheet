package com.gregsheet.client
import com.gregsheet.GregsheetMod
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.viewer.*
import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.vertex.*
import dev.emi.emi.api.EmiApi
import dev.emi.emi.runtime.EmiReloadManager
import java.nio.file.*
import java.util.UUID
import java.util.concurrent.*
import java.util.function.Supplier
import kotlin.reflect.KFunction0
import net.minecraft.CrashReport
import net.minecraft.client.Minecraft
import net.minecraft.client.Screenshot
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.*
import net.minecraft.nbt.*
import net.minecraft.network.chat.Component
import net.minecraft.world.SimpleContainer
import net.minecraft.world.inventory.*
import net.minecraft.world.item.ItemStack
import net.minecraftforge.client.event.ScreenEvent
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import org.lwjgl.glfw.GLFW
import org.lwjgl.opengl.GL11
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

        /** What the task gives, on the game's main thread. Already there it runs at once: the game would wait for itself. */
        fun <T> get(task: () -> T): T {
            val mc = Minecraft.getInstance()
            if (mc.isSameThread) { return task() }
            return try { mc.submit(Supplier { task() }).get(20, TimeUnit.SECONDS) } catch (e: ExecutionException) { throw e.cause as? Exception ?: e }
        }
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
        ::noteFolders, ::chart, ::reasons, ::buildTier, ::drag, ::routing, ::tasks, ::typing, ::backups, ::tiles, ::formulas, ::icons, ::nonrecipe, ::details, ::slow, ::export, ::gregtech,
        ::recipes, ::search, ::families, ::generic, ::products, ::multiblock, ::oreRoutes, ::powerOptions, ::veins,
        ::templates, ::pins, ::push, ::crash, ::water, ::molecules, ::cost, ::overlap, ::orePage, ::settings, ::cables, ::windows, ::structure, ::walls)

    fun run(): String {
        val check = checks.firstOrNull { lower(it.name) == name } ?: return "FAILED: no check called '$name'. Checks: ${checks.joinToString { lower(it.name) }}"
        Files.createDirectories(out)
        // One that breaks off still reports what it found, and the lines it was at
        try { check() } catch (e: Throwable) {
            val lines = e.stackTrace.filter { it.className.startsWith(ClientCheck::class.java.name) }.map { it.lineNumber }
            say("WRONG: stopped by $e in ${e.stackTrace.firstOrNull()}, ClientCheck lines $lines")
        }
        return "${report.lines().count { it.startsWith("WRONG") }.let { if (it == 0) "OK" else "$it WRONG" }}: pictures ${pictures.joinToString()}\n$report"
    }

    fun say(line: String) { report.append(line).append('\n') }
    /** Says whether something is as it should be. The two are compared as text. */
    fun expect(what: String, found: Any?, wanted: Any? = true) { say(if ("$found" == "$wanted") "OK: $what: $found" else "WRONG: $what: $found, expected $wanted") }

    /** Does something in the game and gives it time to show, without a picture. */
    fun step(action: () -> Unit) {
        onGame(action)
        Thread.sleep(250)
    }

    /** Waits until it is so, that many seconds at most. */
    fun waitFor(seconds: Int = 10, ready: () -> Boolean) {
        for (i in 1..seconds * 50) {
            if (get(ready)) { return }
            Thread.sleep(20)
        }
    }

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

    /** The windows of three kinds of GregTech machines that stand near the player: dark, with the machine's inside as the progress bar and coloured corners on the slots. */
    fun windows() {
        val mc = Minecraft.getInstance()
        for (n in 0..2) {
            say(CompatGregtechGui.Windows.open(n) ?: break)
            shot("window$n", 1000)
            step { mc.player!!.closeContainer() }
        }
        if (pictures.isEmpty()) { say("WRONG: no machine of GregTech's near the player") }
        say("Recipes with GregTech's own bar: ${get { CompatGregtechGui.Windows.plain() }}")
        CompatGregtechWatch.room.answers.let { all -> say("${all.size} idle machines, no room for what they make: ${all.filterValues { it == OFF }.keys.joinToString { it.pos().toShortString() }}") }
        say("drums: " + CompatGregtechWatch.drums.answers.entries.joinToString { (at, held) -> "${at.pos().toShortString()} ${keyOf(held.fluid)} ${held.height}" })
    }

    /** Why multiblocks are not assembled, on the assembled ones of the world, which stay as they are: nothing is wrong with them, and one block is when it is taken as air or stone. */
    fun structure() {
        val mc = Minecraft.getInstance()
        val part = CompatGregtechStructure
        fun List<CompatGregtechStructure.Problem>.told() = joinToString { "${it.kind} ${it.name} at ${it.at?.toShortString()}" }
        val trials = CompatGregtechMultiblocks.Assembled.blocks.keys.toList().mapNotNull { at -> part.trial(at)?.let { at to it } }
        expect("problems of the ${trials.size} assembled ones", trials.filter { it.second.whole.problems.isNotEmpty() }.joinToString { (_, t) -> "${t.name}: ${t.whole.problems.told()}" }, "")
        for ((_, t) in trials.distinctBy { it.second.name }) {
            val place = t.place ?: continue
            for ((found, kind) in listOf(t.air to CompatGregtechStructure.Kind.MISSING, t.stone to CompatGregtechStructure.Kind.WRONG)) {
                val one = found!!.problems.singleOrNull()
                expect("${t.name}, ${found.problems.take(3).told()}", "${one?.kind} ${one?.at} ${found.left}", "$kind $place 1")
            }
        }
        trials.maxByOrNull { it.second.millis }?.let { (_, t) -> say("slowest: ${t.name}, ${t.millis} ms") }
        val (at, near) = trials.filter { it.first.dimension() == mc.level!!.dimension() }.minByOrNull { it.first.pos().distSqr(mc.player!!.blockPosition()) } ?: return say("WRONG: no assembled multiblock near the player")
        val (turn, tilt) = mc.player!!.yRot to mc.player!!.xRot
        shot("panel", 1500) { part.open(at, near) }
        shot("lights", 800) {
            part.show(at)
            mc.player!!.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, net.minecraft.world.phys.Vec3.atCenterOf(near.many.problems.first { it.at != null }.at!!))
        }
        step {
            part.shown = null
            part.found.asked.remove(at)
            mc.player!!.yRot = turn
            mc.player!!.xRot = tilt
        }
    }

    /** Four Electric Blast Furnaces sharing walls: their layers and 3D picture, the blocks the Parts List then counts, and the same in a task and on the game screen. */
    fun walls() = onPage({ searchDialog.show("ebf") }) {
        onGame { openFirst() }
        val dialog = get { dialogs.machineConfigDialog!! }
        val node = get { dialog.node!! }
        waitFor { CoreCatalogParts.Structures.load.state == Load.DONE }
        shot("two-rows") {
            node.machineCount = 4.0
            node.walls = Walls.TWO_ROWS
            dialog.setSelectedCategory(CoreCatalogAddon.Category.STRUCTURE)
            dialog.changed()
        }
        expect("Assembled in 3D, two rows", get { dialog.structureView.picture?.assembled?.size }, 4)
        shot("one-row") {
            node.walls = Walls.ONE_ROW
            dialog.changed()
        }
        expect("Assembled in 3D, one row", get { dialog.structureView.picture?.assembled?.size }, 4)
        fun counted(walls: Walls?) = get {
            node.walls = walls
            val all = CoreCatalogParts.calculateBOM(g, OFF, CoreCatalogParts.HatchTierMode.AUTO_MINIMUM).aggregatedItems
            say("$walls: " + all.joinToString { "${it.totalAmount}× ${it.itemId.path}" })
            CoreCatalogParts.Category.entries.take(3).joinToString { c -> "${all.filter { it.category == c }.sumOf { it.totalAmount }}" }
        }
        expect("Casings, coils and hatches of four apart", counted(null), "36, 64, 32")
        expect("In a row", counted(Walls.ONE_ROW), "21, 46, 29")
        expect("In two rows", counted(Walls.TWO_ROWS), "16, 42, 30")
        try {
            shot("task-blocks") {
                dialog.close()
                ClientDialogTasks.make(board, node.machineDisplayName, CoreTasks.cards(listOf(node)))
                dialogs.tasksDialog!!.tab = ClientDialogTasks.Companion.Tab.BLOCKS
                CoreTasks.tickBlock(CoreTasks.tasks.last(), CoreTasks.blocks(CoreTasks.tasks.last()).first())
            }
            shot("game", 1500) { Minecraft.getInstance().setScreen(null) }
            fun rows() = ClientPinned.lists.flatMap { it.rows }.filter { row -> row.task?.things.orEmpty().any { node.id in it.nodeIds } }
            expect("On the game screen: furnaces, coils and hatches", get { rows().run { "${first().text}, ${sumOf { it.left }}" } }, "4× ${node.machineDisplayName}, 76")
            val coils = get {
                ClientPinned.hovered = rows()[1]
                ClientPinned.click()
                rows().sumOf { it.left }
            }
            expect("Without the coils, clicked", coils, 34)
            say("The list takes ${get { System.nanoTime().let { ClientPinned.refresh(); (System.nanoTime() - it) / 1000 } }} us, once a second")
        } finally {
            onGame {
                CoreTasks.tasks.filter { t -> t.things.any { node.id in it.nodeIds } }.forEach(CoreTasks::delete)
                CoreStorage.saveForCurrentContext()
            }
        }
    }

    /** Two cards on top of each other: no picture or formula of the Ore Washer shows through the Assembler over it. */
    fun overlap() {
        machine("gtceu:lv_ore_washer", "Purified Iron", 1.0, 0.0, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        machine("gtceu:lv_assembler", "Circuit Board", 1.0, W * 0.45, 24.0, "gtceu:copper_plate", "gtceu:resistor")
        onPage { shot("overlap") }
    }

    /** The Ore Processing Diagram in EMI: what a raw iron makes on the washed line, then an ore with a Chemical Bath, one with the Separator and one with the Sifter. */
    fun orePage() {
        val mc = Minecraft.getInstance()
        val before = get { mc.screen }
        fun page(ore: String) = attempt { EmiApi.getRecipeManager().getRecipe(id("gtceu:$ore")) } as? ViewerEmiOres
        // EMI asks us for the pages when it loads its recipes, so a live push does not bring them yet.
        if (get { page("iron") } == null) {
            onGame { EmiReloadManager.reload() }
            waitFor(60) { page("iron") != null && ViewerEmi.Lifecycle.isEmiRecipeBakingComplete() }
        }
        expect("Washed iron", get { page("iron")!!.products.total(2, 8, 14, 15, 16).joinToString { (dust, n) -> trim(n) + " " + dust.name.string } }, "2 Iron Dust, 0.81 Nickel Dust, 0.5 Tin Dust")
        try {
            for (ore in listOf("iron", "basaltic_mineral_sand", "ruby")) shot(ore) {
                mc.setScreen(InventoryScreen(mc.player!!))
                EmiApi.displayRecipe(page(ore)!!)
            }
        } finally { onGame { mc.setScreen(before) } }
    }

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
                // The Pages tab: New Page with no folder picked, its name typed in the row, then the search.
                val tab = board.pageBrowserDrawer
                val folder = pages.activePage.folderPath
                step { board.dock.show(ClientGuiDock.Tab.PAGES) }
                step { press(tab.x + 6.0 + tab.searchW() + 11, tab.top + 12.0, 0) }
                shot("pages-new") { type("Check: new (temporary)") }
                step {
                    type("\n")
                    expect("New page, in the same folder", pages.activePage.name to pages.activePage.folderPath, "Check: new (temporary)" to folder)
                    press(tab.x + 20.0, tab.top + 12.0, 0)
                    type("check: new")
                }
                step {
                    expect("Search shows", tab.visibleRows().mapNotNull { it.page?.name }, "[Check: new (temporary)]")
                    tab.searchBox.value = ""
                    tab.clearSearchFocus()
                    board.openPage(pages.pages.first { it.graph === g }.id)
                    board.dock.show(ClientGuiDock.Tab.OVERVIEW)
                }
                step { dialogs.openSlotRateDialog(Port(mac, Side.OUTPUT, 0)) }
                step { retype("2/s") }
                step { type("\n") }
                expect("Rate typed, a second", fmt("%.3f", mac.getOutputSlotRate(0, RateBasis.NOMINAL)), "2.000")
                expect("Enter closes it", !dialogs.isAnyModalOpen)
                step { dialogs.openJunctionSupplyDialog(source) }
                step { dialogs.junctionSupplyDialog!!.rateEditBox.let { press(it.x + 5.0, it.y + 4.0, 0) } }
                step { retype("0.9/s") }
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
                step { type("gold") }
                waitFor { ores.results.size == 1 }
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
                step { type(" now\nn") }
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

    /** Two LV Assemblers share a machine next to a Macerator: the tag, hovered, the Overview count, and typing in two counts. */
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
            pointAt(a.posX + 20, a.posY + a.displayHeight + 5)
            shot("shared-hover")
            // A click on another card's count finishes the first one.
            val mac = g.nodes.first { it !== a && it !== b }
            fun clickCount(node: CoreModelNode) = bounds(node).countBoxBounds.let { click(board.toScreenX(it.x + it.width / 2.0), board.toScreenY(it.y + it.height / 2.0)) }
            fun open() = board.nodeWidgets.count { it.isAnyEditorActive }
            onGame {
                clickCount(a)
                "0,2".forEach { board.charTyped(it, 0) }
            }
            shot("shared-count")
            onGame {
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
            val row = bounds(moduleCard).insideBounds[0]
            pointAt(row.x + 80.0, row.y + 6.0)
            shot("inside-hover")
            // The number at the row's end: 1 Macerator, and the page balanced around it.
            step { board.findWidgetForNode(moduleCard)!!.mouseClicked(Mouse(row.x + row.width - 10.0, row.y + 6.0)) }
            onGame {
                dialogs.insideCountDialog!!.enter()
                expect("1 Macerator: the card and what comes after it", moduleCard.machineCount to after.machineCount, 0.5 to 1.0)
                board.actionHandler.undo()
                expect("Undone", moduleCard.machineCount to after.machineCount, 0.26 to 5.0)
            }
            step { board.findWidgetForNode(moduleCard)!!.mouseClicked(Mouse(row.x + 80.0, row.y + 6.0)) }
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
            val row = bounds(moduleCard).insideBounds[2]
            pointAt(row.x + 80.0, row.y + 6.0)
            shot("nested-hover")
            step { board.findWidgetForNode(moduleCard)!!.mouseClicked(Mouse(row.x + 80.0, row.y + 6.0)) }
            onGame { expect("Selected on the inner module's page", board.selectionModel.selectedNodeIds == setOf(mac.id)) }
        }
    }

    /** A wired Macerator and Ore Washer packed into a module: a second card, dragging it in, its name, tier and rate, its page and tab, unpacking, and a new one. */
    fun module() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val wash = machine("gtceu:lv_ore_washer", "Purified Iron", 1.0, W + 100, 0.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        wire(mac, wash)
        onPage({
            group(mac, wash)
            board.actionHandler.fitToView()
        }) {
            onGame {
                say("Module ${moduleCard.name}, in ${moduleCard.inputs.map { it.displayName }}, out ${moduleCard.outputs.map { it.displayName }} (expected Raw Iron → Purified Iron Ore)")
            }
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
                expect("Cards after dragging one in", g.nodes.count { it.isModule }, 3)
                say("Its top middle is at ${Math.round(board.toScreenX(card.posX + card.cardWidth / 2) - dropX)}, ${Math.round(board.toScreenY(card.posY + ClientGuiDock.GRAB_Y) - dropY)} from the mouse (expected 0, 0, more with the grid on or cards in the way)")
                board.actionHandler.undo()
                board.dock.modules.searchBox.value = ""
            }
            // Renaming it in the Modules tab.
            step { board.dock.modules.startRename(moduleCard.dedicatedSubPage!!) }
            onGame {
                board.dock.modules.renameBox!!.value = "My Module"
                board.dock.modules.finishRename(ON)
                expect("Renamed cards", g.nodes.filter { it.isModule }.map { it.name }, "[My Module, My Module]")
            }
            // The module's tier moves the machines inside, and undo puts them back.
            fun tiers() = moduleCard.dedicatedSubPage!!.graph.nodes.map { it.targetTier }
            val before = get { tiers() }
            shot("module-tiers") {
                menu.openForModuleTier(board.width / 2.0, 60.0, moduleCard)
                for (row in menu.items) say("  ${row.tier ?: ""} ${row.label} ${row.shortcut ?: ""}")
                expect("Tiers inside after the list", tiers(), before)
            }
            step {
                menu.close()
                board.actionHandler.setModuleTier(moduleCard, Voltage.HV)
                expect("After picking HV, inside and the card", (tiers() + moduleCard.targetTier).distinct(), "[HV]")
                say("It makes ${moduleCard.outputs.map { it.amount }}/s with ${moduleCard.baseEUt} EU/t (expected the list's HV row)")
                board.actionHandler.undo()
                expect("Undone", tiers(), before)
            }
            step {
                board.openModuleSubPage(moduleCard)
                board.actionHandler.fitToView()
            }
            // ×1 = 1 per second: both cards keep their rate, Balance brings the page back to it, and so does undo.
            shot("module-per-second") {
                val page = CoreStorage.pageManager.activePage
                val cards = g.nodes.filter { it.isModule }
                fun atOne() = cards.map { fmt("%.3f", it.outputs[0].amount) }
                fun rates() = cards.map { fmt("%.3f", it.outputs[0].amount * it.machineCount) }
                val wanted = cards.map { "1.000" } to rates()
                board.actionHandler.togglePerSecond(page)
                expect("At 1 per second: at ×1, and the cards as before", atOne() to rates(), wanted)
                page.graph.nodes[0].machineCount = 7.0
                board.toolbarWidget.actionHandler.performBalance(CoreSolverBalance.Round.UP)
                CoreSolverModules.syncParentModule(page)
                expect("The same after a wrong count and Balance", atOne() to rates(), wanted)
                board.rebuildWidgets()
            }
            // Its cards show the rate, and take a typed one.
            step {
                board.returnToParentPage()
                val card = moduleCard
                val editor = board.findWidgetForNode(card)!!.countEditor
                editor.startEditing()
                editor.editor.stopEditing()
                editor.apply("2.5/s")
                expect("Typed 2.5/s, count", card.machineCount, 2.5)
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
                expect("After closing its tab: on its page, tabs", (pages.activeGraph === g) to pages.openPages.size, true to tabs - 1)
            }
            step {
                val cards = g.nodes.filter { it.isModule }
                expect("Cards of the module", cards.size, 2)
                expect("On one page", cards.map { it.subPageId }.distinct().size == 1)
                expect("Both make the same", cards.map { it.outputs.map { o -> o.amount } }.distinct().size, 1)
                expect("Placing it on its own page is refused", CoreSolverModules.holds(cards[0].dedicatedSubPage!!, cards[0].dedicatedSubPage!!))
                val copies = CoreSolverModules.expandModule(g, cards[1])
                expect("Unpack gives copies", copies?.size, 2)
                expect("Module still listed", cards[0].dedicatedSubPage != null)
                board.rebuildWidgets()
                board.actionHandler.fitToView()
            }
            // New Module: an empty module page; a machine placed there names it on the way back, and it can then go on the page.
            step { board.actionHandler.newModule() }
            step {
                val page = CoreStorage.pageManager.activePage
                expect("New module: a module page, cards", page.isModuleSubPage to CoreSolverModules.users(page.id).size, true to 0)
                machine("gtceu:lv_macerator", "Crushed Iron", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore", page.graph)
                board.returnToParentPage()
                say("After Back: \"${page.name}\" (expected Raw Iron and Crushed Iron Ore)")
                expect("On the page it came from", board.graph === g)
                board.actionHandler.placeModule(page)
                expect("Slots of the placed ${g.nodes.last().name}", g.nodes.last().inputs.size to g.nodes.last().outputs.size, 1 to 1)
            }
        }
    }

    /**
     * A Macerator into two Ore Washers, one level with it and as close as Arrange puts it (its rate sits on top of the wire), and a fluid that has to cross
     * over: as drawn, then in Right Angles with GT pipes a hovered wire, and the gap between the cards close up.
     */
    fun wires() {
        val mac = machine("gtceu:lv_macerator", "Crushed Iron", 2.0, 0.0, 80.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore")
        val a = machine("gtceu:lv_ore_washer", "Purified Iron", 1.0, W + CoreLayout.COLUMN_GAP, 80.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        val b = machine("gtceu:lv_ore_washer", "Purified Iron", 1.0, W + CoreLayout.COLUMN_GAP, 240.0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore")
        wire(mac, a)
        wire(mac, b)
        val split = machine("gtceu:hv_electrolyzer", "Water", 3.0, 0.0, 240.0, "minecraft:stick", "minecraft:stick").apply {
            targetTier = Voltage.HV
            clearOutputs()
            addOutput(Stack.fluid(id("gtceu:hydrogen"), "Hydrogen", 2000.0))
        }
        val plant = machine("gtceu:iv_chemical_reactor", "Hydrogen", 3.0, W + 160, 0.0, "minecraft:stick", "minecraft:stick").apply {
            targetTier = Voltage.IV
            clearInputs()
            addInput(Stack.fluid(id("gtceu:hydrogen"), "Hydrogen", 3000.0))
        }
        wire(split, plant)
        onPage {
            shot("wires")
            step {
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
            shot("wires-close")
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
            for (s in WireStyle.values()) {
                step { CoreStorage.settings.wireStyle = s }
                say("$s: ${get { wireAgainst(middle) }} (expected clear of the card, more than 2 points)")
            }
            shot("routing")
            step { middle.setPos(middle.posX, middle.posY + 220) }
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
     * A boiler, three steam Macerators in a line and a turbine sharing the page's steam with no wires: after Arrange, with the Overview's Power and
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
            shot("power", 600) {
                board.dock.show(ClientGuiDock.Tab.OVERVIEW)
                board.actionHandler.arrangeBoard()
            }
        }
    }

    /** The level it takes to build every multiblock, with the recipe parts it comes from. */
    fun buildTier() = onPage({ searchDialog.show("ebf") }) {
        onGame {
            for (id in CompatGregtechReflection.machines!!.map { it.id }.filter { CoreCatalogMultiblocks.isMultiblock(it) }.sortedBy { it.toString() }) {
                say(ViewerEmi.BuildLevel.describe(id))
            }
        }
    }

    /**
     * Why cards run slow: a short Ore Washer, a Centrifuge whose count is only rounded up, a dead loop of two machines and a machine it
     * starves; with the tooltip of a loop, and zoomed far out.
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
            val bar = bounds(b).reasonBarBounds
            pointAt(bar.x + 40.0, bar.y + 5.0)
            shot("reasons-loop")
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
            step { input.mouseReleased(at(hx + mac.posX + 30 - startX, hy + mac.posY + 10 - startY)) }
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
            step { input.mouseReleased(at(ex, ey)) }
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
                step { CoreTasks.tick(centrifuge, centrifuge.things[0]) }
                expect("After the tick", centrifuge.status, "DONE")
                step {
                    dialogs.closeAllDialogs()
                    for (node in g.nodes) board.selectNode(node.id, ON)
                    menu.openForSelection(500.0, 60.0)
                }
                step {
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
     * counts by itself, the task, the list on the game screen behind the chat, a click on its first row, which ticks the Furnaces, and their frame in EMI's list.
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
                expect("Furnaces left in EMI", get { ViewerEmi.Pins.left[net.minecraft.world.item.Items.FURNACE] }, 3)
                val search = get { EmiApi.getSearchText() }
                try {
                    shot("emi", 1500) {
                        mc.setScreen(InventoryScreen(mc.player!!))
                        EmiApi.setSearchText("@minecraft furnace")
                    }
                } finally { onGame { EmiApi.setSearchText(search) } }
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

    /** Labels on Items and Bright Machines, and in the last row what cells, drums and tanks hold and two multiblocks, on a chest that only this screen knows of. */
    fun icons() {
        val items = listOf("lv_input_bus", "mv_output_bus", "hv_input_hatch", "ev_output_hatch_4x", "ev_energy_input_hatch", "iv_energy_input_hatch_16a", "lv_macerator",
            "mv_extractor", "electric_blast_furnace", "vacuum_tube", "good_electronic_circuit", "nano_processor", "quantum_processor_mainframe", "hv_electric_motor",
            "ev_emitter", "lv_lithium_battery", "mv_sodium_battery", "epoxy_circuit_board", "ram_chip", "ram_wafer", "highly_advanced_soc", "uhpic_chip", "naquadah_wafer",
            "silicon_boule", "gear_casting_mold", "gear_extruder_mold", "copper_dust").map { id("gtceu:$it")!! }
        onPage({ CoreStorage.settings.brightIcons = ON }) {
            pointInGame(2.0, 200.0)
            shot("icons") {
                val chest = SimpleContainer(36)
                items.forEachIndexed { i, it -> chest.setItem(i, ItemStack(item(it)!!, if (i % 2 == 0) 1 else 16)) }
                fun full(name: String, fluid: String, amount: Int, count: Int = 1) = ItemStack(item(id("gtceu:$name"))!!).also {
                    it.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).resolve().get().fill(FluidStack(fluid(id(fluid))!!, amount), IFluidHandler.FluidAction.EXECUTE)
                    it.count = count
                }
                listOf(full("fluid_cell", "gtceu:hydrochloric_acid", 1000), full("fluid_cell", "gtceu:sulfuric_acid", 1000, 16),
                    full("universal_fluid_cell", "gtceu:oxygen", 144), full("steel_fluid_cell", "gtceu:benzene", 2500), full("steel_drum", "minecraft:water", 16000),
                    full("lv_super_tank", "gtceu:ethylene", 4_000_000), ItemStack(item(id("gtceu:hydrochloric_acid_bucket"))!!),
                    ItemStack(item(id("gtceu:coke_oven"))!!), ItemStack(item(id("gtceu:luv_fusion_reactor"))!!))
                    .forEachIndexed { i, it -> chest.setItem(27 + i, it) }
                val inventory = Minecraft.getInstance().player!!.inventory
                Minecraft.getInstance().setScreen(ContainerScreen(ChestMenu(MenuType.GENERIC_9x4, 0, inventory, chest, 4), inventory, Component.literal("Check: icons")))
            }
        }
        say(items.joinToString { "${it.path}=${ClientItemMarks.of(it).run { "${tier ?: ""} $text" }}" })
        expect("tier of a Nanoprocessor", ClientItemMarks.of(id("gtceu:nano_processor")!!).tier, Voltage.HV)
        for ((name, text) in listOf("electric_blast_furnace" to "3×3×4", "coke_oven" to "3×3×3", "luv_fusion_reactor" to "15×15×3", "lv_macerator" to "")) {
            expect("text on $name", ClientItemMarks.of(id("gtceu:$name")!!).text, text)
        }
    }

    /** Chemical formulas On the Picture and Beside the Name on fluids, items, a long formula and a source. */
    fun formulas() {
        fun fluid(name: String) = Stack.fluid(id("gtceu:$name"), null, 1000.0)
        val card = machine("gtceu:mv_chemical_reactor", "Formulas", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:calcium_chloride_dust")
        for (name in listOf("air", "dimethylbenzene")) card.addInput(fluid(name))
        for (name in listOf("sulfuric_acid", "benzene")) card.addOutput(fluid(name))
        g.addConnection(supplyTile(fluid("air"), Supply.INFINITE, -200.0, 43.0).id, 0, card.id, 1)
        onPage {
            for (look in listOf(FormulaLook.PICTURE, FormulaLook.NAME))
                shot("formulas-${lower(look.name)}") { CoreStorage.settings.formulas = look }
        }
    }

    /** Settings: its samples with the setting under the mouse outlined in them, a choice and a slider set in the list, and a click on the wire in the sample. */
    fun settings() {
        onPage({}) {
            step { dialogs.openSettingsDialog() }
            val dialog = dialogs.settingsDialog!!
            val kept = CoreStorage.settings
            /** Near its left end: the middle of the wire has its rate. */
            fun place(key: String) = get { dialog.sample!!.marks.last { it.second == key }.first.let { it.x + 4.0 to it.y + it.height / 2.0 } }
            fun rowY(key: String) = dialog.scroll.y - dialog.scroll.offset + dialog.rows.getValue(key).top
            onGame { kept.wireStyle = WireStyle.CURVED }
            place("tier_labels").let { (x, y) -> pointTo(x, y) }
            shot("settings")
            expect("Under the mouse", dialog.lit, "tier_labels")
            place("wire_style").let { (x, y) -> onGame { click(x, y) } }
            expect("A click on the wire", kept.wireStyle, WireStyle.RIGHT_ANGLES)
            step { dialog.scroll.show(dialog.rows.getValue("count_size").top, 160) }
            shot("settings-inventory") {
                val left = dialog.x() + 12 + ClientDialogSettings.LIST_W - 26 - ClientDialogSettings.TRACK_W - 34
                fun mouse(percent: Int) = Mouse(left + (percent - 30) * 1.5, rowY("count_size") + 9.0)
                dialog.mouseClicked(mouse(40))
                dialog.mouseDragged(mouse(100))
                dialog.mouseReleased(mouse(100))
                kept.outsideCard = OutsideCard.ALWAYS
                pointTo(mouse(100).x, mouse(100).y)
            }
            expect("Count Size slid to", kept.countSize, 100)
            onGame { kept.showDebugInfo = ON }
            Thread.sleep(3000)
            say(get { fmt("With its samples it takes %.1f ms to draw", ClientGui.Profiler.timers.getValue("Overlays / Modals").emaDurationMs) })
            shot("settings-end") { dialog.scroll.offset = 9999 }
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
            // Real clicks on the tier labels: the HV machine's power tier to LV, then the LV Macerator's to MV, which upgrades it.
            fun pick(node: CoreModelNode, tier: Voltage, name: String) {
                val b = bounds(node).powerTierBounds
                shot(name) { click(board.toScreenX(b.x + b.width / 2.0), board.toScreenY(b.y + b.height / 2.0)) }
                val row = menu.items.indexOfFirst { it.tier == tier }
                onGame { click(menu.left() + 20.0, menu.top(menu.menuHeight()) + 3 + row * 18 + 9.0) }
            }
            pick(asm, Voltage.LV, "tiles-menu")
            expect("Assembler", "${asm.targetTier} on ${asm.powerTier}", "HV on LV")
            onGame { board.actionHandler.showNodes(listOf(mac.id)) }
            Thread.sleep(400)
            pick(mac, Voltage.MV, "tiles-upgrade-menu")
            expect("Macerator", "${mac.machineIcon} ${mac.targetTier} on ${mac.powerTier}", "gtceu:mv_macerator MV on MV")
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
            val button = seek((get { board.dock.width() } downTo 60 step 6).map { it.toDouble() to top }) { row()?.onButton == ON }
            shot("overview-void")
            expect("The Overview's power for the selected Macerator, now MV", get { board.activeSummary!!.totalEUt }, 120.0)
            onGame { click(button.first, button.second) }
            expect("Voided in the Overview", get { mac.voidedOutputs.contains(0) })
            zoomFarOut()
            shot("tiles-far")
        }
    }

    /** Slow rates as "1/15s": a Compressor feeding a slower Macerator with the wire's tooltip, and a few numbers. */
    fun slow() {
        val press = machine("gtceu:lv_compressor", "Compressor", 0.5, 0.0, 0.0, "minecraft:moss_block", "gtceu:plant_ball")
        val mac = machine("gtceu:lv_macerator", "Macerator", 0.1, W + 100, 0.0, "gtceu:plant_ball", "gtceu:bio_chaff")
        wire(press, mac)
        onPage {
            onGame {
                ClientGuiFormat.activeTimeUnit = RateUnit.PER_SECOND
                fun shown(setting: Toggle): String {
                    CoreStorage.settings.slowRatesAsTime = setting
                    return listOf(0.2, 1.0 / 48, 8.0 / 15, 32.0, 1.0 / 7200, -0.1).joinToString { ClientGuiFormat.formatRate(it, StackType.ITEM) } +
                        " · fluid ${ClientGuiFormat.formatRate(0.5, StackType.FLUID)}"
                }
                say("Off: ${shown(OFF)}")
                expect("On", shown(ON), "1/5s, 1/48s, 1/1.88s, 32/s, 1/2h, -1/10s · fluid 1 mB/2s")
                board.markSummaryDirty()
            }
            pointAt(W + 50, (CoreModelNode.CARD_HEAD + CoreModelNode.TILE_H / 2).toDouble())
            shot("slow")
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
            /** The source shows only its rate; the drain, set to more than it gets, "of 1/s" too. */
            shot("nonrecipe") { drain.externalDrainRate = 1.0 }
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
            fun type(hit: Int, text: String) {
                step {
                    val h = panel.kit.hits[if (hit < 0) panel.kit.hits.size + hit else hit]
                    click(h.x + h.w / 2.0, h.y + h.h / 2.0)
                    text.forEach { board.charTyped(it, 0) }
                }
                onGame { board.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0) }
            }
            step { board.selectNode(hub.id, OFF) }
            type(-1, "100")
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
            type(0, " Two")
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

    /** Every module template built and balanced, with what it takes and gives a second, then the pop-up, and the note of one put on the board. */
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
        shot("epoxy") { dialog.pick(dialog.templates!!.shown.first { it.name == "Epoxy" }) }
        step { dialog.enter() }
        val module = g.nodes.first { it.isModule }
        shot("note") { dialogs.openModuleNote(module.dedicatedSubPage!!) }
    }

    /** Fluid Veins, opened from the oil page: in a small window, and a half empty vein with more power. */
    fun veins() = onPage({
        dialogs.openNotes("monifactory/oil")
        dialogs.notesDialog!!.follow(ClientNoteText.VEINS)
    }) {
        val dialog = dialogs.veinsDialog!!
        // As big as it gets in a small game window.
        shot("small") { dialog.fitSize(325, 240) }
        shot("half") { dialog.fitSize(620, 350); dialog.pick(dialog.veins.first { it.fluid.id?.path == "oil_heavy" }); dialog.percentBox.value = "50"; dialog.boost = ON; dialog.rig = Voltage.EV }
        onGame { dialog.close(); dialogs.notesDialog!!.close() }
    }

    /** Power Options: the lines that give no power, the pop-up on oak logs at EV, and a line put down on a page with Benzene left over. */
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
                for (way in PowerLines.ways.filter { PowerLines.plan(it, 1000.0, it.tier) == null }) say("NO POWER ${way.tier} ${way.from.id}: uses ${way.uses}")
            }
            val dialog = dialogs.powerDialog!!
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

    /** Ore Routes: iron at LV and HV (the byproducts per ore are in our ore notes), what gives gallium, and a route put on the board and undone. */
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
        onGame {
            dialog.searchBox.value = "gallium"
            say("Gallium comes from: ${dialog.shownOres().map { it.name }}")
            dialog.searchBox.value = ""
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
     * Recipe search for "benzene": each row's time, power and tier label, and what is Later at MV; then Benzene for two wires: a template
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
            val dialog = searchDialog
            onGame {
                for (sr in dialog.rows.mapNotNull { dialog.recipeOf(it) }.take(6)) {
                    say("${sr.displayName}: ${dialog.rowInfo(sr).text} [${dialog.rowInfo(sr).tier ?: "no tier"}]")
                }
                say("Expected: a tier on every row with EU/t (64 EU/t is MV, 1.92k EU/t is EV)")
                val macerating = ClientSearch.Cache.globalRecipes.filter { it.categoryId == "macerator" }.take(500)
                expect("Macerator recipes labelled ULV, which has no Macerator", macerating.count { dialog.rowInfo(it).tier == Voltage.ULV }, 0)
                val all = ClientSearch.Cache.globalRecipes.filter { it.isSupported == ON }
                say("Decoration hides ${all.count { ClientSearchFilter.Decoration.hides(it) }} of ${all.size} recipes (expected about 25,000)")
            }
            shot("search")
            /** A material's name lists how it is made first, and what only reshapes it after its parts. */
            shot("bronze") {
                for ((name, made) in listOf("polyethylene" to "Liquid Polyethylene", "steel" to "Steel Ingot", "bronze" to "Bronze Dust")) {
                    dialog.openAt(0.0, 0.0)
                    dialog.searchBox.value = name
                    dialog.updateSearchResultsSynchronously(name)
                    val found = dialog.rows.mapNotNull { row -> dialog.recipeOf(row)?.let { "${it.displayName} (${it.categoryName})" } ?: (row as? ClientSearch.Query.FamilyRow)?.family?.title }
                    expect("First recipe for $name", dialog.rows.firstNotNullOfOrNull { dialog.recipeOf(it) }?.displayName, made)
                    say("$name: ${found.take(14).joinToString()} ... ${found.takeLast(4).joinToString()}")
                }
            }
            /** Show All on the Greenhouse: its table, two picks that stay and close, and Esc back to the search. */
            step {
                dialog.openAt(0.0, 0.0)
                dialog.searchBox.value = "greenhouse"
                dialog.updateSearchResultsSynchronously("greenhouse")
            }
            val greenhouse = get { dialog.rows.firstNotNullOf { it as? ClientSearch.Query.Machine } }
            shot("search-table") { dialogs.openRecipeTable(greenhouse) }
            onGame {
                val table = dialogs.recipeTable!!
                val rows = table.rows.filterIsInstance<ClientSearchDialog.OptionRow>()
                val recipes = rows.flatMap { row -> row.options.map { it.recipe } }
                val before = g.nodes.toList()
                expect("${table.title}: listed", recipes.distinct().size, greenhouse.recipes.size)
                expect("${rows.size} rows, the most options in one", rows.maxOf { it.options.size }, 3)
                expect("Rows of three that don't start with the plain recipe", rows.count { it.options.size == 3 && it.options[0].modifier != null }, 0)
                expect("Recipes with a kept item, like the sapling", recipes.count { dialog.rowInfo(it).kept.isNotEmpty() }, recipes.size)
                table.pick(recipes.first(), ON)
                expect("Open after Shift+click", table.isVisible)
                table.pick(recipes.last(), OFF)
                expect("Open after a click", table.isVisible, false)
                val cards = g.nodes - before.toSet()
                expect("Cards added", cards.size, 2)
                expect("The second one is under the first", cards.last().posY >= cards.first().posY + cards.first().displayHeight)
                dialogs.openRecipeTable(greenhouse)
                table.keyPressed(Key(GLFW.GLFW_KEY_ESCAPE))
                expect("Esc goes back to the search", "${table.isVisible} ${dialog.isVisible} ${dialog.searchBox.value}", "false true greenhouse")
                cards.forEach(g::removeNode)
            }
            /** Show All on the Alloy Smelter, with the mouse on the second copper for Bronze: a button that stands among the ingredients. */
            step {
                dialog.updateSearchResultsSynchronously("alloy smelter")
                dialogs.openRecipeTable(dialog.rows.firstNotNullOf { it as? ClientSearch.Query.Machine })
            }
            val table = dialogs.recipeTable!!
            val at = get { table.rows.indexOfFirst { it is ClientSearchDialog.OptionRow && it.all.size > 1 && it.first.recipe.displayName == "Bronze Ingot" } }
            val bronze = table.rows[at] as ClientSearchDialog.OptionRow
            step { table.scroll.show(at + 8) }
            table.scroll.let { pointTo(it.x + 36.0 + get { table.takes(bronze.first).size } * ClientSearchTable.SLOT, it.y + at * it.step - it.offset + 11.0) }
            shot("search-table-ingredient")
            onGame {
                expect("${table.title}: under the mouse", bronze.pointed?.modifier, bronze.options[1].modifier)
                table.keyPressed(Key(GLFW.GLFW_KEY_ESCAPE))
            }
            /** Any copper for Bronze takes the same time, so it is an ingredient: its four buttons stand before the arrow, Copper Ingot first. */
            shot("search-ingredient") { dialog.show("bronze ingot") }
            onGame {
                val row = dialog.rows.firstNotNullOf { row -> (row as? ClientSearchDialog.OptionRow)?.takeIf { it.first.recipe.categoryId == "alloy_smelter" } }
                expect("Bronze's buttons are about speed", row.changesSpeed(), false)
                expect("Bronze's buttons", row.options.joinToString { it.modifier!!.path },
                    "copper_ingot, copper_dust, annealed_copper_dust, annealed_copper_ingot")
                val before = g.nodes.toSet()
                row.pointed = row.options[1]
                dialog.pick(row)
                val card = (g.nodes - before).single()
                expect("The card takes the option picked", card.inputs.any { it.id == row.options[1].modifier })
                g.removeNode(card)
                say("Rows with their buttons before the arrow: " + CoreModelRecipe.Modifiers.members.values.distinct().groupBy { it[0].recipe.categoryName }
                    .mapValues { (_, all) -> "${all.count { !dialog.OptionRow(it).changesSpeed() }} of ${all.size}" })
            }
            step { dialog.show("benzene") }
            /** A recipe with EMI's heart comes first when what it makes is typed. */
            onGame {
                val hearted = ClientSearch.Cache.heartedRecipeIds
                val one = ClientSearch.Cache.globalRecipes.firstOrNull {
                    it.recipeId in hearted && it.isSupported == ON && !ClientSearchFilter.Decoration.hides(it) && dialog.queryEngine.later(it) == null
                }
                if (one == null) { say("No hearted recipe to look for") }
                else {
                    dialog.updateSearchResultsSynchronously(one.displayName)
                    expect("\"${one.displayName}\" starts with a hearted recipe", dialog.rows.firstNotNullOf { dialog.recipeOf(it) }.recipeId in hearted)
                }
            }
            /** With My tier on MV: what can be built first, the rest under Later with its reason. */
            val mine = CoreStorage.myTier
            onGame { CoreStorage.myTier = Voltage.MV }
            waitFor(40) { ViewerEmi.Progression.known != null }
            shot("search-later") {
                dialog.updateSearchResultsSynchronously("benzene")
                val split = dialog.rows.indexOf(ClientSearch.Query.Later)
                say("My tier MV: $split rows, then Later with ${dialog.rows.size - split - 1} (expected some under Later)")
                for (row in dialog.rows.drop(split + 1).mapNotNull { dialog.recipeOf(it) }.take(4)) {
                    say("  ${row.recipeId}: ${dialog.queryEngine.later(row)?.let { "${it.tier} ${it.input ?: "power"}" }}")
                }
                expect("Above the line but over MV", dialog.rows.take(maxOf(split, 0)).mapNotNull { dialog.recipeOf(it) }.count { Voltage.MV < (dialog.rowInfo(it).tier ?: Voltage.LV) }, 0)
                dialog.scroll.show(minOf(split + 2, dialog.rows.size - 1))
            }
            step { dialog.mouseClicked(Mouse(dialog.layout().x + dialog.layout().w - 40.0, dialog.layout().y + 8.0, 0)) }
            onGame {
                expect("Tiers to pick, list open", dialog.menu.items.size to dialog.menu.open, 16 to ON)
                CoreStorage.myTier = mine
                dialog.hide()
            }
            for ((i, taker) in takers.withIndex()) {
                step {
                    dialog.openForWire(OpenWire(Port(taker, Side.INPUT, 0), taker.posX - 80, taker.posY + 60, toggle(i == 1)))
                    val lines = dialog.rows.takeWhile { dialog.recipeOf(it) == null }.map {
                        when (it) {
                            is ClientSearch.Query.ModuleRow -> "Module ${it.page.name}"
                            is ClientSearch.Query.TemplateRow -> "Template ${it.template.name} ${it.template.tier}"
                            else -> it.javaClass.simpleName
                        }
                    }
                    say("Wire ${i + 1}: ${lines.joinToString()}; lit row ${dialog.cursorIndex()}")
                }
                onGame {
                    val wanted = dialog.rows.firstOrNull { if (i == 0) it is ClientSearch.Query.TemplateRow else it is ClientSearch.Query.ModuleRow }
                    if (wanted == null) { say("NOTHING TO PICK") } else { dialog.pick(wanted) }
                    val card = g.connections.firstOrNull { it.toNodeId == taker.id }?.let { g.findNodeById(it.fromNodeId) }
                    report.append("Picked: ${card?.name}, module ${card?.isModule}, ×${card?.machineCount}, " +
                        "wires ${g.connections.size}, search ${dialog.visible}\n")
                }
            }
            say("Expected: a template first, its module second and balanced to the wire; ${takers.size} wires, search OFF")
        }
    }

    /** The blocks that make Water without a recipe (Compat.WaterMakers): "water collect" typed for a wire that wants Water, and the Water Collector picked. */
    fun water() {
        val user = machine("gtceu:lv_ore_washer", "Water user", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:crushed_iron_ore").apply {
            clearInputs()
            addInput(Stack.fluid(id("minecraft:water"), "Water", 1000.0))
        }
        onPage({
            /** A game that got the makers by a live push has neither the adapter nor its cards in recipe search. */
            if (CoreMods.getAdapterForModId("gregsheet_water") !is Compat.WaterMakers) {
                CoreMods.register(Compat.WaterMakers())
                ClientSearch.Cache.clearGlobalCache()
                ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null)
            }
        }) {
            waitFor(60) { ClientSearch.Cache.GLOBAL_CACHED == ON }
            shot("water-search") {
                searchDialog.openForWire(OpenWire(Port(user, Side.INPUT, 0), user.posX - 80, user.posY + 60, ON))
                searchDialog.searchBox.value = "water collect"
                searchDialog.updateSearchResultsSynchronously("water collect")
                val makers = ClientSearch.Cache.globalRecipes.filter { it.categoryId == Compat.WaterMakers.CATEGORY.toString() }
                expect("Water made in a second", makers.associate { it.displayName to (it.recipe as CoreModelNode).outputs[0].amount },
                    "{Water Collector=80.0, Aqueous Accumulator=5000.0, Infinite Water Cover=16000.0}")
                expect("First row", (searchDialog.rows.firstOrNull() as? Searchable)?.displayName, "Water Collector")
            }
            shot("water-card") {
                searchDialog.rows.firstOrNull()?.let { searchDialog.pick(it) }
                board.actionHandler.fitToView()
                val card = g.nodes.last()
                expect("The card, wired to the slot", card.machineIcon to g.connections.map { it.fromNodeId == card.id && it.toNodeId == user.id },
                    "(watercollector:watercollector, [true])")
                expect("Its adapter and energy", card.adapter.modId to card.energyType, "(gregsheet_water, NONE)")
                say("x${card.machineCount} for 200 mB/s (2.5 make that much)")
            }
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
                say(if (row is ClientSearch.Query.FamilyRow) "Family: ${row.family.title} [${row.family.members[0].categoryName}], ${row.materials} of ${row.family.materialCount} materials" else "Row: ${dialog.recipeOf(row)?.displayName ?: row}")
            }
            say("Families in all: ${CoreModelRecipe.Families.members.values.distinctBy { it.family }.size} over ${CoreModelRecipe.Families.members.size} recipes, from ${CoreModelRecipe.Families.materials.size} material names")
            say("Expected: family rows such as Crushed Ore → Purified Ore [Ore Washer]")
            dialog.rows.firstNotNullOfOrNull { dialog.recipeOf(it) }?.let { sr ->
                say("First plain row: in ${sr.inputIds?.joinToString()}, out ${sr.outputIds?.joinToString()}, material ${CoreModelRecipe.Families.material(sr) { CoreModelRecipe.Families.materialsIn(it) }}")
            }
        }
        val dialog = searchDialog
        val washing = dialog.rows.first {
            it is ClientSearch.Query.FamilyRow && it.family.title.startsWith("Crushed") && it.family.title.contains("Purified")
        }
        shot("families-open") { dialog.pick(washing) }
        step {
            say("Opened: ${dialog.openFamily?.title}, ${dialog.rows.size} rows listed")
            dialog.searchBox.value = "iron"
            dialog.updateSearchResultsSynchronously("iron")
            say("After typing iron: ${dialog.rows.mapNotNull { dialog.recipeOf(it) }.take(4).joinToString { it.displayName }}")
        }
        onGame {
            dialog.pick(dialog.rows.firstNotNullOf { dialog.recipeOf(it) })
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

    /**
     * Switch Recipe on a Distillery: the products it can make, then the ways to make Benzene with their rate and power per unit, and a pick. Then Charcoal in a
     * Pyrolyse Oven, whose slot takes any log.
     */
    fun products() = onPage({ searchDialog.show("distillery") }) {
        onGame {
            val dialog = searchDialog
            dialog.pick(dialog.rows.first { it is ClientSearch.Query.Machine })
            expect("Switch Recipe is open for the placed machine", dialog.switchTargetNode === g.nodes.first())
            say("Rows: ${dialog.rows.take(6).joinToString { (it as? ClientSearch.Query.ProductRow)?.let { p -> "${p.name} (${p.recipes})" } ?: it.javaClass.simpleName }}")
            say("Expected: product rows with their recipe counts")
        }
        val dialog = searchDialog
        val benzene = dialog.rows.first { it is ClientSearch.Query.ProductRow && it.name == "Benzene" }
        shot("products-benzene") {
            dialog.pick(benzene)
            val ways = dialog.rows.mapNotNull { dialog.recipeOf(it) }
            for (sr in ways.take(6)) say("${dialog.rowInfo(sr).inputs.joinToString(" + ")} -> ${dialog.rowInfo(sr).outputs.joinToString(" + ")}: ${dialog.productInfo(sr).text}")
            expect("Fastest first", ways.map { dialog.productInfo(it).rate }.let { it == it.sortedDescending() })
        }
        onGame {
            val first = dialog.rows.firstNotNullOf { dialog.recipeOf(it) }
            val told = dialog.productInfo(first).rate
            val node = dialog.switchTargetNode!!
            dialog.pick(first)
            dialog.openForSwitch(node, Port(node, Side.INPUT, 0))
            say("Input tile clicked: \"${dialog.searchBox.value}\" gives ${dialog.rows.take(5).joinToString { (it as? ClientSearch.Query.ProductRow)?.name ?: it.javaClass.simpleName }} (expected what the first input makes)")
            dialog.openForSwitch(node, Port(node, Side.OUTPUT, node.outputs.indexOfFirst { it.displayName == "Benzene" }))
            say("Output tile clicked: product ${dialog.openProduct?.name}, ${dialog.rows.size} ways (expected Benzene and its ways)")
            dialog.hide()
            say("Picked ${node.name}: the row said ${fmt("%.3f", told)}/s for one machine, the card makes ${fmt("%.3f", node.getOutputSlotRate(node.outputs.indexOfFirst { it.displayName == "Benzene" }, RateBasis.NOMINAL) / node.machineCount)}/s (expected the same)")
            dialog.show("pyrolyse oven")
            dialog.pick(dialog.rows.first { it is ClientSearch.Query.Machine })
        }
        shot("products-logs") { dialog.pick(dialog.rows.first { it is ClientSearch.Query.ProductRow && it.name == "Charcoal" }) }
        onGame {
            val first = dialog.rows.firstNotNullOf { dialog.recipeOf(it) }
            val named = dialog.rowInfo(first).inputs
            val node = dialog.switchTargetNode!!
            dialog.pick(first)
            say("The row says \"${named.joinToString(" + ")}\", the card \"${CoreSolverOres.cardName(g, node)}\" (expected any log as one name)")
            expect("One name for each slot", named.size, node.inputs.size)
            expect("Any log starts on", node.inputs.first { it.hasAlternatives() }.displayName, "Oak Log")
            /** A Greenhouse, which has no hatches yet: a log plain, with Fertilizer or with Phyto-Gro is one row. */
            dialog.show("greenhouse")
            dialog.pick(dialog.rows.first { it is ClientSearch.Query.Machine })
        }
        shot("products-options") { dialog.pick(dialog.rows.first { it is ClientSearch.Query.ProductRow && it.name == "Acacia Log" }) }
        onGame {
            val row = dialog.rows.single() as ClientSearchDialog.OptionRow
            val rates = row.options.map { dialog.productInfo(it.recipe).rate }
            say("Acacia Log: ${row.options.map { "${it.modifier?.path ?: "plain"} ${dialog.stats(it.recipe)}" }}")
            expect("Three options, each faster than the one before", rates.size == 3 && rates[0] > 0 && rates == rates.sorted())
            expect("The row starts on the fastest", row.first === row.options.last())
            val node = dialog.switchTargetNode!!
            row.pointed = row.options[1]
            dialog.pick(row)
            expect("The card takes the option picked", node.inputs.any { it.id == row.options[1].modifier })
        }
        shot("search-options") { dialog.show("acacia log") }
    }

    /** The note pages with something to click: a GTNH map's tooltip, picks on the veins page, and the production lines, whose buttons must all lead somewhere. */
    fun chart() = onPage({ dialogs.openNotes("gtnh/flowcharts/platinum-group") }) {
        val notes = dialogs.notesDialog!!
        val hover = { name: String, tip: (String) -> Boolean ->
            val on = notes.laidOut!!.placed.first { tip(it.word.tip.orEmpty()) }
            onGame { notes.pageScroll.moveTo(on.y - 80) }
            Thread.sleep(300)
            notes.pageScroll.let { pointTo(it.x + on.x + 20.0, it.y - it.offset + on.y + 14.0) }
            shot(name)
        }
        hover("map-tooltip") { "EU/t" in it }
        onGame { notes.go("monifactory/veins") }
        Thread.sleep(300)
        shot("veins-places") {
            notes.follow(notes.laidOut!!.placed.first { it.word.link.orEmpty().startsWith(ClientNoteText.PICK) && "Iron" in it.word.link!! }.word.link!!)
            for (place in listOf("Overworld", "Nether")) notes.follow(ClientNoteText.PICK + "Where+=" + place)
        }
        onGame { notes.go("monifactory/lines") }
        Thread.sleep(300)
        val buttons = notes.laidOut!!.placed.filter { it.word.height == ClientNoteText.ENTRY_H }
        expect("Of ${buttons.size} buttons, leading nowhere", buttons.count { it.word.link == null }, 0)
        hover("lines-epoxy") { it.startsWith("Epoxy") }
        onGame { notes.close() }
    }

    /** Notes: a link into Power Options, and a note of the player's with a link and a ticked box, read, edited, and with the symbols. */
    fun notes() {
        machine("gtceu:pyrolyse_oven", "Pyrolyse Oven", 1.0, 0.0, 0.0, "minecraft:dark_oak_log", "minecraft:charcoal")
        val file = ClientNotebook.Shelf.write(null, "Check note", "At 10:30:15 a < b.\n\n- [ ] :mv: **Build** the :gtceu:pyrolyse_oven: oven\n- [x] {orange done}, see [power](power)")
        try {
            onPage {
                onGame { dialogs.openNotes("power") }
                val notes = dialogs.notesDialog!!
                shot("power-link") {
                    notes.follow("open:power:hv:nitrobenzene")
                    val power = dialogs.powerDialog!!
                    if (PowerLines.load()) { power.refresh() }
                    expect("Power link", "${power.tier}, ${power.searchBox.value}, 2 or more rows: ${power.plans.size > 1}", "HV, nitrobenzene, 2 or more rows: true")
                }
                shot("mine") {
                    dialogs.powerDialog!!.close()
                    notes.go(ClientNotebook.Shelf.keyOf(file))
                    notes.follow(ClientNoteText.TICK + 2)
                    expect("Ticked", "- [x] :mv:" in notes.page.text)
                }
                onGame { notes.edit() }
                Thread.sleep(300)
                shot("symbols") {
                    notes.type("Typed :benzene: ")
                    notes.picking = ON
                    notes.symbolBox.value = "turbine"
                }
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
                step { dialogs.openNotes(shelf.keyOf(note)) }
                step {
                    notes.newFolder()
                    made.add(notes.renaming!!.file!!)
                }
                step {
                    notes.renameBox.value = "Check: Steel?"
                    notes.keyPressed(Key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER))
                    made.add(shelf.folder.resolve("Check Steel"))
                }
                // The player's own notes are the last in the list
                step { notes.listScroll.moveTo(notes.listScroll.max()) }
                val steel = shelf.folderKey(made[1])
                expect("Named", notes.pages.any { it.key == steel })
                val x = notes.listScroll.x + 60.0
                shot("dragging") {
                    notes.mouseClicked(Mouse(x, rowY(shelf.keyOf(note))))
                    notes.mouseDragged(Mouse(x + 10, rowY(steel)))
                }
                // A click while the drag still hangs, as when its release went missing: this crashed the game once.
                onGame { notes.mouseClicked(Mouse(x, rowY(shelf.keyOf(note)))) }
                Thread.sleep(200)
                expect("A click ends a stuck drag", notes.dragging == OFF)
                onGame {
                    notes.mouseClicked(Mouse(x, rowY(shelf.keyOf(note))))
                    notes.mouseDragged(Mouse(x + 10, rowY(steel)))
                }
                step { notes.mouseReleased(Mouse(x + 10, rowY(steel))) }
                expect("In the folder", "Check Steel/check-dragged-note.md" in files())
                say("Still open: ${notes.page.title}")
                shot("folded") {
                    notes.mouseClicked(Mouse(x, rowY(steel)))
                    notes.openFolderMenu(notes.ownFolder(steel)!!)
                }
                step {
                    notes.menu.open = OFF
                    notes.deleteFolder(notes.ownFolder(steel)!!)
                }
                onGame { dialogs.confirmDialog!!.enter() }
                expect("Back in My Notes", "check-dragged-note.md" in files())
                expect("Folder gone", "Check Steel" !in files())
                step { notes.go("manual") }
                expect("The manual opens on", notes.page.key, "manual/basics")
                onGame { notes.go("manual/search") }
                Thread.sleep(200)
                val third = notes.laidOut!!.sections[2]
                step { notes.mouseClicked(Mouse(notes.sectionScroll.x + 40.0, notes.sectionScroll.y + 2 * ClientNotebook.ROW_H + 8.0, 0)) }
                expect("Of ${notes.laidOut!!.sections.size} sections, a click lights", notes.jumped?.title, third.title)
                say("Page scrolled to ${notes.pageScroll.offset} of ${third.y}")
                onGame { notes.close() }
            }
        } finally {
            // Never "made + note": a Path is a list of its folder names, and those would be deleted.
            for (file in listOfNotNull(note, made.getOrNull(1)?.resolve(note.fileName)) + made) Files.deleteIfExists(file)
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
            shot("inputrate-dialog") {
                menu.items[0].action!!()
                menu.close()
                dialogs.targetOutputRateDialog!!.rateEditBox.value = "8/s"
            }
            step {
                dialogs.targetOutputRateDialog!!.applyRate(ON)
                expect("The module takes, a second", fmt("%.3f", moduleCard.getInputSlotRate(0, RateBasis.NOMINAL)), "8.000")
                say("The grower makes ${fmt("%.4f", grower.getOutputSlotRate(0, RateBasis.NOMINAL))}/s with ×${grower.machineCount} (expected 8 or just over)")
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
            step {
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
            say("Search \"${dialog.searchBox.value}\": ${dialog.rows.size} rows: ${dialog.rows.take(12).joinToString { row -> dialog.recipeOf(row)?.inputNames?.joinToString("+") ?: row.javaClass.simpleName }} (expected the fuels)")
        }
        val dialog = searchDialog
        shot("fuels")
        onGame {
            val node = dialog.switchTargetNode!!
            dialog.pick(dialog.rows.last { dialog.recipeOf(it) != null })
            say("Picked the last one: ${node.name}, burns ${node.inputs.map { it.displayName }}")
            dialog.openForSwitch(node, Port(node, Side.INPUT, 0))
            say("Input tile clicked: \"${dialog.searchBox.value}\" gives ${dialog.rows.size} rows (expected 1 or more)")
            dialog.hide()
        }
    }

    /**
     * Machine settings, worked with real clicks: an EBF's part boxes and their pickers with the power they give, its pattern, the scrolling columns of a
     * distillation tower, a single block's Tier row, and a machine with a parallel hatch.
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
            // The parts it needs are read in the background the first time
            waitFor { CoreCatalogParts.Structures.load.state == Load.DONE }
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
            // Until the pop-up is drawn again, twice so scrolling has settled: a game in the background draws only a few times a second
            val drawn = {
                repeat(2) {
                    onGame { dialog.kit.hits.clear() }
                    waitFor { dialog.kit.hits.isNotEmpty() }
                }
            }
            val click = { button: Int, find: (List<ClientDialog.Kit.Hit>) -> ClientDialog.Kit.Hit ->
                drawn()
                onGame {
                    middle(find).let { (x, y) -> dialog.mouseClicked(Mouse(x, y, button)) }
                    dialog.mouseReleased(Mouse(0.0, 0.0))
                }
                drawn()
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
                click(0) { hits ->
                    hits.filter { it.h == ClientDialogAddons.Parts.KIND_H }[parts.picker!!.rows.indexOfFirst { it.addon!!.id.contains(word) }]
                }
            }
            say("Nothing chosen: ${stats(node)}\n  boxes: ${list()}\n  parts list: ${get { node.adapter.resolveStructureParts(node, OFF).joinToString { "${it.amount}x ${it.itemId?.path}" } }}")
            click(0) { hits -> hits.first { it.h == 18 && it.y >= parts.scroll.y } }
            say("An energy hatch added: ${stats(node)}\n  boxes: ${list()}")
            setKind(ClientDialogAddons.PartSlot.COIL, "naquadah")
            expect("One coil", get { node.addons.filter { it.category == CoreCatalogAddon.Category.COIL }.map { it.id } }, listOf("gtceu:naquadah_coil_block"))
            // Picks the energy hatches' type, then how many
            val setEnergy = { count: Int, amps: Int ->
                for (i in 1..2) {
                    energyField(i)
                    click(0) { hits ->
                        hits.filter { it.h == if (i == 1) ClientDialogAddons.Parts.KIND_H else ClientDialogAddons.Parts.TIER_H }[parts.picker!!.rows.indexOfFirst {
                            it.lead == if (i == 1) "${amps}A" else "$count"
                        }]
                    }
                }
            }
            setEnergy(1, 2)
            setEnergy(2, 2)
            energyField(1)
            shot("picker")
            onGame { dialog.keyPressed(Key(GLFW.GLFW_KEY_ESCAPE)) }
            expect("Esc closed only the picker", get { dialog.isVisible && parts.picker == null })
            setTier(ClientDialogAddons.PartSlot.ENERGY, 0, Voltage.HV)
            expect("Two HV hatches of 2A", get { "${parts.energyHatches(node).size}, ${node.targetTier}, ${node.overclockResult.overclocks} OC" }, "2, EV, 2 OC")
            setKind(ClientDialogAddons.PartSlot.ITEM_IN, "me_input_bus")
            setKind(ClientDialogAddons.PartSlot.MAINTENANCE, "configurable")
            setTier(ClientDialogAddons.PartSlot.MUFFLER, 0, Voltage.IV)
            say("ME input bus, configurable maintenance, IV muffler: ${stats(node)}\n  boxes: ${list()}\n  tabs: ${get { dialog.addonCatalogView.categories(node).joinToString { it?.name() ?: "PARTS" } }}")
            shot("parts")
            // The mouse rests on the coils of the 3D model beside the pop-up
            get { dialog.frame(0.0, 0.0) }.let { pointTo(it.x + it.w + 128.0, it.y + 140.0) }
            shot("structure") {
                dialog.setSelectedCategory(CoreCatalogAddon.Category.STRUCTURE)
                val plan = CompatGregtechMultiblocks.Patterns.plan(node.machineIcon)
                say("Layers: ${plan?.layers?.joinToString(" | ") { it.joinToString("/") }}")
                for (l in plan?.legend.orEmpty()) { say("  ${l.letter} ${l.role} x${l.count}: ${ClientDialogMachineViews.Structure.describe(l).joinToString("; ")}") }
            }
            expect("Hovering the 3D model lights the letter of the coils", get { dialog.structureView.lit }, "B")
            val open = { name: String ->
                onGame {
                    dialog.close()
                    searchDialog.show(name)
                }
                Thread.sleep(1000)
                onGame { openFirst() }
            }
            open("distillation tower")
            shot("distillation_tower") {
                for (i in 1..12) dialog.node!!.addOutput(Stack.fluid(id("minecraft:water"), "Water", 10.0 * i))
                dialog.changed()
            }
            onGame {
                dialog.mouseScrolled(Mouse(board.width / 2.0, board.height / 2.0, scroll = -3.0))
                expect("The wheel scrolls the columns", parts.scroll.offset > 0)
            }
            open("macerator")
            // The macerator's Tier row: steam can't run the HV recipe it comes with, so LP is only there once that is an LV one
            val macerator = get { dialog.node!! }
            val tab = dialog.machinesView
            for ((label, wanted) in listOf("LP" to null, "LV" to "gtceu:lv_macerator", "HP" to "gtceu:hp_steam_macerator")) {
                val at = get {
                    if (label == "LV") {
                        macerator.baseEUt = 16.0
                        macerator.recipeTier = Voltage.LV
                    }
                    dialogs.openMachineConfigDialog(macerator, CoreCatalogAddon.Category.MACHINE)
                    tab.current()!!.choices.indexOfFirst { (it.tier?.name ?: ClientDialogMachine.Machines.steamLabel(it.id)) == label }
                }
                if (at >= 0) { click(0) { hits -> hits.filter { it.h == 16 && it.w != 12 && it.y == dialog.frame(0.0, 0.0).y + 48 }[at] } }
                expect("Tier row to $label", macerator.machineIcon.takeIf { at >= 0 }, wanted)
            }
            shot("machines")
            click(0) { hits ->
                hits.filter { it.h == ClientDialogMachine.Machines.ROW_HEIGHT }[tab.entries.indexOfFirst { it.id.path == "large_maceration_tower" }]
            }
            expect("Clicked its row", "${macerator.machineIcon}, multiblock ${macerator.isMultiblock}", "gtceu:large_maceration_tower, multiblock true")
            onGame { dialog.setSelectedCategory(null) }
            Thread.sleep(300)
            shot("parallel") {
                val n = dialog.node!!
                val biggest = parts.options(n)[ClientDialogAddons.PartSlot.PARALLEL].orEmpty().last()
                parts.add(n, ClientDialogAddons.PartSlot.PARALLEL)
                dialog.changed()
                parts.change(n, parts.boxes(n).first { it.slot == ClientDialogAddons.PartSlot.PARALLEL }, biggest)
                dialog.changed()
                expect("Parallel with ${biggest.id}", n.totalParallel, biggest.parallelMultiplier)
            }
            // The EBF's card: a double click opens its settings, IV in its tier menu changes both hatches, and undo works for the menu and the pop-up
            onGame {
                dialog.close()
                val widget = board.findWidgetForNode(node)!!
                val b = widget.layoutBounds
                val y = (1..200).map { b.cardBounds.y + b.cardBounds.height - it.toDouble() }.first { b.isGrabArea(b.cardBounds.x + b.cardBounds.width / 2.0, it) }
                repeat(2) { widget.checkDoubleClick(b.cardBounds.x + b.cardBounds.width / 2.0, y) }
                expect("Double-click on the card opens its settings", dialog.isVisible && dialog.node === node)
                dialog.close()
                fun hatches() = parts.energyHatches(g.findNodeById(node.id)!!).map(ClientDialogAddons::tierOf)
                menu.openForMachineTier(board.width / 3.0, 60.0, widget)
                val iv = menu.items.first { it.tier == Voltage.IV }
                menu.close()
                iv.action!!()
                expect("Picked IV, hatches", hatches(), "[IV, IV]")
                board.actionHandler.undo()
                expect("Undone", hatches(), "[HV, HV]")
                dialogs.openMachineConfigDialog(g.findNodeById(node.id))
                dialog.node!!.addons.clear()
                dialog.changed()
                dialog.close()
                board.actionHandler.undo()
                expect("Undone after closing the pop-up", hatches(), "[HV, HV]")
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
                // What it did may have saved the board, with its page and settings.
                CoreStorage.saveForCurrentContext()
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

    /**
     * What the card of a tooltip costs, in microseconds a frame with the graphics card's part: an item's tooltip without it, with the line about Alt, and with the
     * card. Then the formulas on a full chest, what runs each tick with every screen closed, and what is only done once.
     */
    fun cost() {
        val found = ArrayList<String>()
        onPage({}) {
            step {
                Minecraft.getInstance().setScreen(object : Screen(Component.empty()) {
                    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
                        // What goes wrong while drawing would take the game down.
                        if (found.isEmpty()) { try { measure(graphics, found) } catch (e: Throwable) { found.add("WRONG: $e") } }
                    }
                })
            }
            step {}
        }
        found.forEach(::say)
    }

    /** What the lines on cables and wires and the lights on pipes cost in the player's own base, for 30 seconds from where they stand, and what they look at. */
    fun cables() {
        // Paused, no power flows and FPS Reducer holds the frames down.
        if (get { Minecraft.getInstance().isPaused }) { return say("WRONG: the game is paused, so there is nothing to measure") }
        val loads = CompatGregtechPipes.Loads
        // The world drawn before a push still has the old look.
        onGame { Minecraft.getInstance().levelRenderer.allChanged() }
        Thread.sleep(8000)
        val (looks, nanos, redrawn) = get { Triple(loads.looks, loads.nanos, loads.redrawn) }
        val frames = (1..30).map {
            Thread.sleep(1000)
            get { Minecraft.getInstance().fps }
        }
        // Only fluids have a colour of their own.
        val (pipes, cables) = get { loads.seen.values.partition { it.fluid != 0 } }
        say("Cables and wires that carry something: ${cables.groupingBy { it.load }.eachCount().toSortedMap()}")
        say("Fluid pipes with something in them: ${pipes.groupingBy { it.load }.eachCount().toSortedMap()}")
        say("Their colours: ${pipes.map { fmt("%06X", it.fluid and 0xFFFFFF) }.toSortedSet()}")
        say(get { fmt("%d looks, %.2f ms each, on the server's thread", loads.looks - looks, (loads.nanos - nanos) / 1e6 / maxOf(1, loads.looks - looks)) })
        say("Parts of the world drawn again in 30 seconds: ${get { loads.redrawn } - redrawn}")
        say("Frames a second: ${frames.min()} to ${frames.max()}, ${frames.average().toInt()} on average")
        shot("world", 0)
    }

    fun measure(graphics: GuiGraphics, found: ArrayList<String>) {
        /** The middle of seven tries. */
        fun time(task: () -> Unit): Long {
            repeat(100) { task() }
            return (1..7).map {
                GL11.glFinish()
                val from = System.nanoTime()
                repeat(10) { task() }
                graphics.flush()
                GL11.glFinish()
                (System.nanoTime() - from) / 10_000
            }.sorted()[3]
        }
        fun once(task: () -> Unit) = System.nanoTime().let { task(); (System.nanoTime() - it) / 1_000_000 }
        val items = listOf("minecraft:bucket", "gtceu:nickel_dust", "gtceu:stainless_steel_ingot", "gtceu:calcium_chloride_dust", "gtceu:malachite_dust", "gtceu:benzene_bucket")
        for (name in items) {
            val item = ItemStack(item(id(name))!!)
            val (off, alt, always) = listOf(OutsideCard.OFF, OutsideCard.ALT, OutsideCard.ALWAYS).map {
                CoreStorage.settings.outsideCard = it
                time { graphics.renderTooltip(Minecraft.getInstance().font, item, 0, 20) }
            }
            val worked = time { ClientRenderTooltips.Tip().about(Stack.item(id(name), name, 1.0)) }
            found.add("$name: tooltip $off us, with the line about Alt +${alt - off}, with the card +${always - off}; working out what is in it $worked")
        }
        val slots = time {
            graphics.drawManaged { for (i in 0 until 90) ClientFormulas.onScreen(graphics, StackType.ITEM, id(items[1 + i % 4]), i % 9 * 18, i / 9 * 18, 300f, 10.5f) }
        }
        found.add("formulas on 90 slots: $slots us")
        found.add("a tick with every screen closed: ${time { ClientPinned.tick() }} us")
        val read = once {
            ClientRenderTooltips.Molecules.list = null
            ClientRenderTooltips.Flavours.list = null
            ClientRenderTooltips.Elements.list = null
            ClientRenderTooltips.Alloys.list = null
            ClientRenderTooltips.Crystals.list = null
            ClientRenderTooltips.Crystals.shapes = null
            ClientRenderTooltips.Tip().about(Stack.item(id(items[1]), "", 1.0))
        }
        val shown = ClientRenderTooltips.Molecules.all.values.distinct().map { it.shown }
        found.add("once: reading the lists $read ms, painting benzene ${once { ClientRenderTooltips.Molecules.all["benzene"]!!.shown.forEach { it.picture() } }} ms")
        val bytes = shown.flatten().sumOf { it.width.toLong() * it.height * ClientRenderTooltips.Molecules.RES * ClientRenderTooltips.Molecules.RES * 4 } * 4 / 3
        found.add("all ${shown.size} molecules, had each been looked at: ${bytes / 1_000_000} MB")
    }

    /**
     * Every molecule of `molecules.txt` belongs to a material, and its atoms add up to that material's own formula. The names in `flavour.txt` are materials too.
     * A cold gas, an element, a ring, a fluid without a drawing, an alloy, a salt and a mineral without a crystal are hovered on the board.
     */
    fun molecules() {
        val formulas = CompatPipes.registered()!!.associate { Reflect.call(it, "getName").toString() to Reflect.call(it, "getChemicalFormula").toString() }
        fun atoms(formula: String) = ClientFormulas.Formula(formula, 0).atoms.associate { (element, n) -> element.substringBefore('-') to n }
        val drawings = get { Stack.fluid(id("gtceu:benzene"), "Benzene", 1.0).let { ClientRenderTooltips.Tip().about(it) }.let { ClientRenderTooltips.Molecules.list!! } }
        say("${drawings.size} materials have a drawing")
        for ((name, drawing) in drawings) {
            val formula = formulas[name]
            if (formula == null || atoms(formula) != atoms(drawing.formula)) { say("DIFFERS: $name is ${drawing.formula}, the game says $formula") }
        }
        say("${ClientRenderTooltips.Flavours.list!!.size} materials have a flavour text")
        for (name in ClientRenderTooltips.Flavours.list!!.keys - formulas.keys) { say("NOT IN THE GAME: $name") }
        val crystals = get { ClientRenderTooltips.Crystals.of(Stack.fluid(id("gtceu:benzene"), "Benzene", 1.0)).let { ClientRenderTooltips.Crystals.list!! } }
        for ((name, crystal) in crystals) {
            if (formulas[name]?.let { atoms(it).keys } != crystal.lit.map { it.formula }.toSet()) { say("CRYSTAL DIFFERS: $name is ${crystal.lit.map { it.formula }}, the game says ${formulas[name]}") }
        }
        val elements = get { ClientRenderTooltips.Elements.all() }
        for (e in elements.values) if (e.structure != "-" && attempt { ClientRenderTooltips.Crystals.one(e, null) } == null) {
            say("NO CRYSTAL: ${e.name}, ${e.structure}")
        }
        for ((name, formula) in formulas) if (formula in elements && name !in ClientRenderTooltips.Flavours.list!!) { say("NO TEXT: $name, $formula") }
        val mac = machine("gtceu:lv_chemical_reactor", "Phenol", 1.0, 0.0, 0.0, "minecraft:raw_iron", "gtceu:iron_dust")
        mac.inputs[0] = Stack.fluid(id("gtceu:liquid_oxygen"), "Liquid Oxygen", 1000.0)
        mac.addInput(Stack.item(id("gtceu:nickel_dust"), "gtceu:nickel_dust", 1.0))
        mac.outputs[0] = Stack.fluid(id("gtceu:dimethylbenzene"), "Dimethylbenzene", 1000.0)
        mac.addOutput(Stack.fluid(id("gtceu:sulfuric_light_fuel"), "Sulfuric Light Fuel", 1000.0))
        for (name in listOf("stainless_steel_ingot", "calcium_chloride_dust", "malachite_dust")) mac.addOutput(Stack.item(id("gtceu:$name"), "gtceu:$name", 1.0))
        expect("Liquid Oxygen", "${CompatPipes.matter(mac.inputs[0])} ${CompatPipes.temperature(mac.inputs[0])}", "LIQUID 85")
        onPage({ board.actionHandler.fitToView() }) {
            for (port in get { bounds(mac).ports(Side.INPUT) + bounds(mac).ports(Side.OUTPUT) }) {
                pointAt(port.slotBounds.x + 10.0, port.slotBounds.y + 10.0)
                shot("molecule-" + (pictures.size + 1))
            }
            // The same card in the game's own tooltips, and in EMI's of a fluid.
            get { CoreStorage.settings.outsideCard = OutsideCard.ALWAYS }
            val benzene = ViewerEmi.Stacks.toEmiStack(Stack.fluid(id("gtceu:benzene"), "Benzene", 1.0))
            expect("cards in EMI's tooltip of Benzene", get { (Reflect.call(benzene, "getTooltip") as List<*>).count { it is ClientRenderTooltips.Outside } }, 1)
            shot("outside") {
                Minecraft.getInstance().setScreen(object : Screen(Component.empty()) {
                    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
                        renderBackground(graphics)
                        graphics.renderTooltip(font, ItemStack(item(id("gtceu:malachite_dust"))!!), 0, 20)
                        graphics.renderTooltip(font, ItemStack(item(id("gtceu:benzene_bucket"))!!), width / 2, 20)
                        graphics.renderTooltip(font, ItemStack(item(id("gtceu:red_alloy_octal_wire"))!!), 0, height * 2 / 3)
                    }
                })
            }
        }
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
