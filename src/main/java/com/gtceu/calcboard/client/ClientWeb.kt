package com.gtceu.calcboard.client
import com.google.gson.*
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.client.ClientWeb.obj
import com.gtceu.calcboard.compat.CompatPipes
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Facing
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreTasks.Priority
import com.gtceu.calcboard.core.CoreTasks.Status
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.block
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.or
import com.mojang.blaze3d.pipeline.TextureTarget
import com.mojang.blaze3d.platform.*
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.VertexSorting
import com.sun.net.httpserver.*
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.*
import java.net.*
import java.nio.file.*
import java.security.*
import java.util.HexFormat
import java.util.concurrent.*
import java.util.function.Supplier
import javax.imageio.ImageIO
import kotlin.math.abs
import net.minecraft.Util
import net.minecraft.client.*
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.nbt.TagParser
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraftforge.registries.ForgeRegistries
import org.joml.Matrix4f
import org.lwjgl.opengl.*
/**
 * Small web server on 127.0.0.1 for the board web dashboard.
 *
 * Only this PC can connect. Requests must name 127.0.0.1 or localhost as their host, which stops other
 * websites reaching it through DNS tricks, and no website but our own page may read the answers.
 * Edits also need the key from `/api/session`, which only our own page can read.
 */
object ClientWeb {
    val GSON = Gson()
    const val JSON = "application/json; charset=UTF-8"
    const val EDIT_KEY_HEADER = "X-Edit-Key"
    const val MAX_EDIT_BYTES = 64 * 1024
    const val MAX_RECIPE_RESULTS = 50
    var server: HttpServer? = null
    var boundPort = 0
    @Volatile var running = Toggle.OFF
    var executor: ExecutorService? = null
    /** Needed for edits. Made new each time the server starts. */
    @Volatile var editKey = ""
    val url get() = "http://127.0.0.1:$boundPort/"

    @Synchronized fun start() {
        var port = 8080
        try { if (CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER?.get() == false) return } catch (ignored: Throwable) {}
        try { CalcBoardMod.Config.LOCAL_WEB_SERVER_PORT?.let { port = it.get() } } catch (ignored: Throwable) {}
        if (running == Toggle.ON) return
        val bound = (port..port + 9).firstNotNullOfOrNull { p -> try { HttpServer.create(InetSocketAddress("127.0.0.1", p), 0).also { boundPort = p } } catch (ignored: IOException) { null } }
        if (bound == null) {
            CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to bind local web server on ports {}-{}", port, port + 9)
            return
        }
        server = bound
        executor = Executors.newCachedThreadPool { runnable -> Thread(runnable, "GTCalcBoard-WebDaemon").apply { isDaemon = true } }.also { bound.executor = it }
        editKey = HexFormat.of().formatHex(ByteArray(24).also { SecureRandom().nextBytes(it) })
        val assets = get(::serveAsset)
        bound.createContext("/", assets)
        bound.createContext("/assets", assets)
        bound.createContext("/api/board", get { ex -> queryParams(ex)["pageId"].let { pageId -> sendFromGame(ex) { boardJson(pageId) } } })
        bound.createContext("/api/pages", get { sendFromGame(it, ::pagesJson) })
        bound.createContext("/api/tasks", get { sendFromGame(it) { GSON.toJson(ClientWebJson.tasks()) } })
        bound.createContext("/api/events", get(SyncBus::handleSseConnection))
        bound.createContext("/api/icon/item", get { ex -> queryParams(ex).let { sendIcon(ex, ClientWebIcons.DiskCache.getOrRenderItemIconResult(it["id"], it["nbt"])) } })
        bound.createContext("/api/icon/fluid", get { ex -> queryParams(ex).let { sendIcon(ex, ClientWebIcons.DiskCache.getOrRenderFluidIconResult(it["id"], parseTint(it["tint"]))) } })
        bound.createContext("/api/session", get { sendJson(it, 200, obj("editKey" to editKey)) })
        bound.createContext("/api/recipes", get(::serveRecipes))
        bound.createContext("/api/edit") { ex -> if (checkRequest(ex, "POST")) handleEdit(ex) }
        bound.start()
        running = Toggle.ON
        CalcBoardMod.LOGGER.info("[GTCalcBoard] Local Web Server started at http://127.0.0.1:{}/", boundPort)
    }

    @Synchronized fun stop() {
        if (running == Toggle.OFF) return
        running = Toggle.OFF
        SyncBus.reset()
        server?.stop(0)
        server = null
        executor?.shutdownNow()
        executor = null
        boundPort = 0
        CalcBoardMod.LOGGER.info("[GTCalcBoard] Local Web Server stopped.")
    }

    fun get(handler: (HttpExchange) -> Unit) = HttpHandler { if (checkRequest(it, "GET")) handler(it) }

    /** Lets a request through only if it comes for this PC and uses the expected method. */
    fun checkRequest(exchange: HttpExchange, method: String): Boolean {
        when {
            !isLocalHost(exchange.requestHeaders.getFirst("Host")) -> sendError(exchange, 403, "Forbidden")
            !method.equals(exchange.requestMethod, ignoreCase = true) -> sendError(exchange, 405, "Method Not Allowed")
            else -> return true
        }
        return false
    }

    fun isLocalHost(host: String?): Boolean {
        if (host == null) return false
        var name = lower(host.trim { it <= ' ' })
        if (name.startsWith("[")) {
            val end = name.indexOf(']')
            if (end < 0) return false
            name = name.substring(0, end + 1)
        }
        else if (name.indexOf(':') >= 0) { name = name.substring(0, name.indexOf(':')) }
        return name == "127.0.0.1" || name == "localhost" || name == "[::1]"
    }

    /** Browsers name the page that sent a request. Only our own page may edit. */
    fun isOwnPage(origin: String?) = origin == null || lower(origin).let { it.startsWith("http://") && it.substring("http://".length).let { host -> !host.contains("/") && isLocalHost(host) } }

    fun sendError(exchange: HttpExchange, status: Int, message: String) {
        sendResponse(exchange, status, "text/plain; charset=UTF-8", message.toByteArray())
        exchange.close()
    }

    fun sendResponse(exchange: HttpExchange, statusCode: Int, contentType: String, data: ByteArray?) {
        exchange.responseHeaders.set("Content-Type", contentType)
        if (data == null || data.isEmpty()) {
            exchange.sendResponseHeaders(statusCode, -1)
            return
        }
        exchange.sendResponseHeaders(statusCode, data.size.toLong())
        exchange.responseBody.use { it.write(data) }
    }

    fun sendJson(exchange: HttpExchange, status: Int, body: JsonObject) {
        exchange.responseHeaders.set("Cache-Control", "no-store")
        sendResponse(exchange, status, JSON, GSON.toJson(body).toByteArray())
    }

    /** Answers with JSON made on the game thread: reading a board works out its totals, so it must not race the game. */
    fun sendFromGame(exchange: HttpExchange, work: () -> String) {
        val json = try { GameThread.call(work) } catch (ignored: Exception) { return sendError(exchange, 503, "The game is busy. Try again.") }
        sendResponse(exchange, 200, JSON, json.toByteArray())
    }

    /** A JSON object with these keys in this order. A null value is left out when written (GSON does not write nulls). */
    fun obj(vararg entries: Pair<String, Any?>) = JsonObject().apply {
        for ((key, value) in entries) {
            when (value) {
                is JsonElement -> add(key, value)
                is Number -> addProperty(key, value)
                is Boolean -> addProperty(key, value)
                else -> addProperty(key, value as String?)
            }
        }
    }

    fun queryParams(exchange: HttpExchange): Map<String, String> {
        val map = HashMap<String, String>()
        for (pair in (exchange.requestURI.query ?: return map).split("&")) {
            val idx = pair.indexOf('=')
            if (idx > 0) { map[URLDecoder.decode(pair.substring(0, idx), Charsets.UTF_8)] = URLDecoder.decode(pair.substring(idx + 1), Charsets.UTF_8) }
            else if (pair.isNotEmpty()) { map[URLDecoder.decode(pair, Charsets.UTF_8)] = "" }
        }
        return map
    }

    fun serveAsset(exchange: HttpExchange) {
        val path: String? = exchange.requestURI.path
        val name = if (path == null || path == "/" || path == "/index.html") "index.html" else if (path.startsWith("/assets/")) path.substring("/assets/".length) else if (path.startsWith("/")) path.substring(1) else null
        // Read through the resource packs, so a push (dev/push.ps1) shows web changes without a restart.
        val content = name?.takeIf { !it.contains("..") }?.let { ResourceLocation.tryBuild(CalcBoardMod.MOD_ID, "web/$it") }?.let { location -> Minecraft.getInstance().resourceManager.getResource(location).orElse(null)?.let { resource -> try { resource.open().use { it.readAllBytes() } } catch (ignored: IOException) { null } } }
        if (name == null || content == null) return sendResponse(exchange, 404, "text/plain; charset=UTF-8", "404 Not Found".toByteArray())
        sendResponse(exchange, 200, if (name.endsWith(".html")) "text/html; charset=UTF-8" else if (name.endsWith(".css")) "text/css; charset=UTF-8" else if (name.endsWith(".js")) "application/javascript; charset=UTF-8" else if (name.endsWith(".png")) "image/png" else if (name.endsWith(".svg")) "image/svg+xml" else if (name.endsWith(".json")) JSON else "text/plain; charset=UTF-8", content)
    }

    /** ?pageId= for that page, else the open one (with the board's view when it is on screen). */
    fun boardJson(pageId: String?): String {
        val pages = CoreStorage.getInstance().pageManager
        pages.getPage(pageId).orElse(null)?.let { return ClientWebJson.serialize(it) }
        val page = pages.activePage
        return (GameThread.gameOrNull()?.screen as? ClientGuiScreen)?.let { ClientWebJson.serialize(page.graph, page.id, page.name, it.panX, it.panY, it.zoom) } ?: ClientWebJson.serialize(page)
    }

    fun pagesJson(): String {
        val pages = CoreStorage.getInstance().pageManager
        val activeId = pages.activePage.id
        return GSON.toJson(obj("activePageId" to activeId, "pages" to JsonArray().apply { for (p in pages.pages) add(obj("id" to p.id, "title" to p.name, "folder" to p.folderPath, "nodeCount" to p.graph.nodes.size, "isActive" to (p.id == activeId), "isModule" to p.isModuleSubPage)) }))
    }

    /**
     * Recipe search for the web board: ?q=text, and optionally page, node, port and side ("in" or "out")
     * for the slot a wire was dragged from, which puts the recipes that make or use its item first.
     */
    fun serveRecipes(exchange: HttpExchange) {
        val params = queryParams(exchange)
        val context = try { GameThread.call { searchContext(params) } } catch (ignored: Exception) { return sendError(exchange, 503, "The game is busy. Try again.") }
        val recipes = JsonArray()
        ClientSearch.Query().computeSearchResults(params["q"] ?: "", context, Toggle.OFF, null).recipes.asSequence().filter { it.recipeId != null }.take(MAX_RECIPE_RESULTS).forEach { sr -> recipes.add(obj("id" to sr.recipeId.toString(), "name" to sr.displayName, "machine" to (if (sr.categoryName.isEmpty()) sr.categoryId else sr.categoryName), "supported" to (sr.isSupported == Toggle.ON), "inputs" to stackIcons(sr.inputIds), "outputs" to stackIcons(sr.outputIds))) }
        sendJson(exchange, 200, obj("loading" to (ClientSearch.Cache.cachedRecipeCount == 0), "recipes" to recipes))
    }

    fun searchContext(params: Map<String, String>): ClientSearchDialog.ContextualWireTarget? {
        val node = CoreStorage.getInstance().pageManager.getPage(params["page"] ?: "").orElse(null)?.graph?.findNodeById(params["node"] ?: "") ?: return null
        val side = if ("in" == params["side"]) Side.INPUT else Side.OUTPUT
        val port = params["port"]?.toIntOrNull() ?: return null
        return (if (side == Side.INPUT) node.inputs else node.outputs).getOrNull(port)?.let { ClientSearchDialog.ContextualWireTarget(node, port, side, it, 0.0, 0.0, Toggle.OFF) }
    }

    /** Up to six different ids, each marked fluid or item so the page asks for the right icon. */
    fun stackIcons(ids: Array<ResourceLocation>?) = JsonArray().apply { ids?.filterNotNull()?.distinct()?.take(6)?.forEach { id -> add(obj("id" to id.toString(), "type" to if (!ForgeRegistries.ITEMS.containsKey(id) && ForgeRegistries.FLUIDS.containsKey(id)) "FLUID" else "ITEM")) } }

    fun sendIcon(exchange: HttpExchange, result: ClientWebIcons.DiskCache.IconResult) {
        val headers = exchange.responseHeaders
        if (result.isPlaceholder == Toggle.ON) {
            headers.set("X-Icon-Placeholder", "true")
            headers.set("Cache-Control", "no-cache")
        }
        else { headers.set("Cache-Control", "public, max-age=86400, immutable") }
        sendResponse(exchange, 200, "image/png", result.data)
    }

    fun parseTint(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim { it <= ' ' }
        val (digits, radix) = if (clean.startsWith("#")) clean.substring(1) to 16 else if (clean.startsWith("0x") || clean.startsWith("0X")) clean.substring(2) to 16 else clean to 10
        return digits.toLongOrNull(radix)?.toInt()
    }

    /** Applies one web board edit ({"page", "action", ...}; see Edits) and answers ok, message and board. */
    fun handleEdit(exchange: HttpExchange) {
        val headers = exchange.requestHeaders
        if (!isOwnPage(headers.getFirst("Origin"))) return sendError(exchange, 403, "Forbidden")
        val given = headers.getFirst(EDIT_KEY_HEADER)
        val expected = editKey
        if (given == null || expected.isEmpty() || !MessageDigest.isEqual(given.toByteArray(), expected.toByteArray())) return sendError(exchange, 403, "The edit key is missing or old. Reload the page.")
        val edit = try {
            exchange.requestBody.use {
                val body = it.readNBytes(MAX_EDIT_BYTES + 1)
                if (body.size > MAX_EDIT_BYTES) return sendError(exchange, 413, "Too much at once.")
                JsonParser.parseString(String(body)).asJsonObject
            }
        } catch (ignored: RuntimeException) { return sendJson(exchange, 400, editAnswer(Toggle.OFF, "That edit could not be read.")) }
        val answer = try { GameThread.call { applyEdit(edit) } } catch (e: Exception) {
            CalcBoardMod.LOGGER.warn("[GTCalcBoard] Web edit failed", e)
            return sendJson(exchange, 500, editAnswer(Toggle.OFF, "The game could not make this change. See the game log."))
        }
        sendJson(exchange, if (answer.get("ok").asBoolean) 200 else 400, answer)
    }

    /** A Task board edit has "task" and no page; see Edits.task. */
    fun applyEdit(edit: JsonObject): JsonObject {
        if (edit.has("task")) return applyTaskEdit(edit)
        val page = CoreStorage.getInstance().pageManager.getPage(edit.get("page")?.takeIf { it.isJsonPrimitive }?.asString ?: "").orElse(null) ?: return editAnswer(Toggle.OFF, "That page no longer exists. Reload the page.")
        val message = try { Edits.apply(page, edit) } catch (e: Edits.EditException) { return editAnswer(Toggle.OFF, e.message) }
        // Show the change on the in-game board if it is open, save, and tell other open web pages.
        val screen = GameThread.gameOrNull()?.screen as? ClientGuiScreen
        if (screen != null && screen.graph === page.graph) {
            screen.rebuildWidgets()
            screen.markSummaryDirty()
        }
        CoreStorage.getInstance().saveForCurrentContext()
        SyncBus.publishPageChanged(page.id)
        return editAnswer(Toggle.ON, message).apply { add("board", ClientWebJson.serializeToJson(page.graph, page.id, page.name, page.panX, page.panY, page.zoom)) }
    }

    /** Answers with the new Task board, and the task's id (a new one's, to open it). */
    fun applyTaskEdit(edit: JsonObject): JsonObject {
        val task = try { Edits.task(edit) } catch (e: Edits.EditException) { return editAnswer(Toggle.OFF, e.message) }
        CoreStorage.getInstance().saveForCurrentContext()
        SyncBus.publishTasksChanged()
        return editAnswer(Toggle.ON, null).apply {
            addProperty("id", task.id)
            add("tasks", ClientWebJson.tasks())
        }
    }

    fun editAnswer(ok: Toggle, message: String?) = obj("ok" to (ok == Toggle.ON), "message" to message)

    /** Applies one web edit to a page and records it in the page's undo history. Main thread only. */
    object Edits {
        /** A request the board cannot carry out. The message is shown in the browser. */
        class EditException(message: String) : Exception(message)
        /** What the web page can ask for; sent as the lower-case name. */
        enum class Action { UNDO, REDO, MOVE, CONNECT, DISCONNECT, DELETE, COUNT, ARRANGE, ADD }
        /** What the web Task board can ask for; sent as the lower-case name under "task". */
        enum class TaskAction { CREATE, RENAME, NOTES, STATUS, PRIORITY, TICK, WAIT, UNWAIT, DELETE }
        /** Machine counts above this are almost certainly typos. */
        const val MAX_MACHINE_COUNT = 1_000_000.0

        /** Returns what was done, for example "Move 2 components". */
        fun apply(page: CoreStoragePages.Page, edit: JsonObject): String {
            val graph = page.graph
            val history = page.historyManager
            val command = when (text(edit, "action").let { id -> Action.entries.firstOrNull { lower(it.name) == id } ?: throw EditException("Unknown action: $id") }) {
                Action.UNDO -> return "Undo: " + (history.undo(graph) ?: throw EditException("Nothing to undo.")).description
                Action.REDO -> return "Redo: " + (history.redo(graph) ?: throw EditException("Nothing to redo.")).description
                Action.MOVE -> move(graph, edit)
                Action.CONNECT -> connect(graph, edit)
                Action.DISCONNECT -> disconnect(graph, edit)
                Action.DELETE -> delete(graph, edit)
                Action.COUNT -> setCount(graph, edit)
                Action.ARRANGE -> arrange(graph)
                Action.ADD -> add(page, edit)
            }
            history.record(command)
            return command.description
        }

        /** Changes the Task board by the rules the game's Tasks pop-up uses (CoreTasks). Not undoable, as in the game. Returns the task. */
        fun task(edit: JsonObject): CoreTasks.Task {
            val action = text(edit, "task").let { id -> TaskAction.entries.firstOrNull { lower(it.name) == id } ?: throw EditException("Unknown task change: $id") }
            if (action == TaskAction.CREATE) return CoreTasks.newTask(choice<Status>(edit, "status"), text(edit, "title"))
            val t = CoreTasks.find(text(edit, "id")) ?: throw EditException("That task is gone. Reload the page.")
            when (action) {
                TaskAction.CREATE -> {}
                TaskAction.RENAME -> CoreTasks.rename(t, text(edit, "title"))
                TaskAction.NOTES -> t.notes = text(edit, "notes").take(2000)
                TaskAction.STATUS -> CoreTasks.move(t, choice<Status>(edit, "status"))
                TaskAction.PRIORITY -> t.priority = choice<Priority>(edit, "priority")
                TaskAction.TICK -> CoreTasks.tick(t, t.things[index(edit, "thing", t.things.size)])
                TaskAction.WAIT -> { if (!CoreTasks.waitOn(t, CoreTasks.find(text(edit, "other")) ?: throw EditException("That task is gone. Reload the page."))) throw EditException("It can't wait on that task: that one waits on it.") }
                TaskAction.UNWAIT -> t.waitingOn.remove(text(edit, "other"))
                TaskAction.DELETE -> CoreTasks.delete(t)
            }
            return t
        }

        inline fun <reified E : Enum<E>> choice(edit: JsonObject, key: String) = text(edit, key).let { v -> enumValues<E>().firstOrNull { it.name == v } ?: throw EditException("Unknown $key: $v") }

        fun move(graph: CoreModelGraph, edit: JsonObject): CoreHistory.Command {
            val deltas = HashMap<String, DoubleArray>()
            for ((key, value) in field(edit, "nodes") { it.isJsonObject }.asJsonObject.entrySet()) {
                val node = node(graph, key)
                val xy = value.takeIf { it.isJsonArray }?.asJsonArray
                if (xy == null || xy.size() != 2) throw EditException("A move needs [x, y] for each machine.")
                val dx = finite(xy[0])
                val dy = finite(xy[1])
                if (dx != 0.0 || dy != 0.0) deltas[node.id] = doubleArrayOf(dx, dy)
            }
            if (deltas.isEmpty()) throw EditException("Nothing moved.")
            for ((id, d) in deltas) {
                val node = graph.findNodeById(id)!!
                node.posX += d[0]
                node.posY += d[1]
            }
            return CoreHistory.MoveComponents(deltas)
        }

        fun connect(graph: CoreModelGraph, edit: JsonObject): CoreHistory.Command {
            val wanted = wire(graph, edit)
            if (findWire(graph, wanted) != null) throw EditException("These slots are already wired.")
            addWire(graph, wanted)
            return CoreHistory.ConnectWire(wanted)
        }

        fun disconnect(graph: CoreModelGraph, edit: JsonObject): CoreHistory.Command {
            val existing = findWire(graph, wire(graph, edit)) ?: throw EditException("There is no such wire.")
            graph.removeConnection(existing)
            return CoreHistory.DisconnectWire(existing)
        }

        fun delete(graph: CoreModelGraph, edit: JsonObject): CoreHistory.Command {
            val ids = field(edit, "nodes") { it.isJsonArray }.asJsonArray.mapTo(LinkedHashSet()) { node(graph, if (it.isJsonPrimitive) it.asString else "").id }
            return (if (ids.isEmpty()) null else CoreHistory.Deleter.delete(graph, ids, setOf(), setOf()).command) ?: throw EditException("Nothing to delete.")
        }

        fun setCount(graph: CoreModelGraph, edit: JsonObject): CoreHistory.Command {
            val node = node(graph, text(edit, "node"))
            if (!node.isMachine && !node.isModule) throw EditException("Only machines and modules have a count.")
            val count = finite(edit.get("count"))
            if (count <= 0.0 || count > MAX_MACHINE_COUNT) throw EditException("The count must be above 0.")
            val old = node.machineCount
            if (old == count) throw EditException("The count is already $count.")
            node.machineCount = count
            return CoreHistory.ModifyProperty.machineCount(node.id, old, count)
        }

        fun arrange(graph: CoreModelGraph): CoreHistory.Command {
            if (graph.nodes.isEmpty()) throw EditException("Nothing to arrange.")
            val storage = CoreStorage.getInstance()
            return CoreLayout.arrange(graph, CoreLayout::savedSize, if (storage.isGridSnapEnabled) Math.max(16, storage.gridSnapSize) else 0)
        }

        /**
         * Adds a machine for a recipe from `/api/recipes` at x, y, the way the in-game search does.
         * With node, port and side ("in" or "out") it is also wired to that slot. One undo removes both.
         */
        fun add(page: CoreStoragePages.Page, edit: JsonObject): CoreHistory.Command {
            val graph = page.graph
            val recipeId = text(edit, "recipe")
            val recipe = ClientSearch.Cache.globalRecipes.firstOrNull { it.recipeId != null && it.recipeId.toString() == recipeId } ?: throw EditException("That recipe is not in the game's recipe list.")
            val x = finite(edit.get("x"))
            val y = finite(edit.get("y"))
            val source = if (edit.has("node")) node(graph, text(edit, "node")) else null
            val side = if (source != null && "in" == text(edit, "side")) Side.INPUT else Side.OUTPUT
            val port = if (source == null) -1 else index(edit, "port", (if (side == Side.INPUT) source.inputs else source.outputs).size)
            val node = ClientSearchDialog.Spawner.convertRecipeToNode(recipe.recipe) ?: throw EditException("The game could not turn this recipe into a machine.")
            node.posX = x
            node.posY = y
            ClientGuiActions.Provisioning.provision(node, page)
            graph.addNode(node)
            ClientWebIcons.Prewarmer.enqueue(node)
            val edges = ArrayList<CoreModelGraph.ConnectionEdge>()
            if (source != null) {
                val stack = (if (side == Side.INPUT) source.inputs else source.outputs)[port]
                val match = if (side == Side.INPUT) ClientSearchDialog.Spawner.findMatchedOutputIndex(node, stack) else ClientSearchDialog.Spawner.findMatchedInputIndex(node, stack)
                if (match >= 0) {
                    val edge = if (side == Side.INPUT) CoreModelGraph.ConnectionEdge(node.id, match, source.id, port) else CoreModelGraph.ConnectionEdge(source.id, port, node.id, match)
                    addWire(graph, edge)
                    edges.add(edge)
                }
            }
            return CoreHistory.AddNodes(listOf(node), edges, "Add ${node.name}")
        }

        /** Wires two slots the way dropping a wire on the board does. */
        fun addWire(graph: CoreModelGraph, edge: CoreModelGraph.ConnectionEdge) {
            val from = graph.findNodeById(edge.fromNodeId)!!
            val to = graph.findNodeById(edge.toNodeId)!!
            ClientGuiWires.Single.bindJunctionStacks(from, to, edge.outputIndex, edge.inputIndex)
            ClientGuiWires.Single.alignAlternativeFluids(from, to, edge.outputIndex, edge.inputIndex, null, null)
            graph.addConnection(edge)
        }

        fun wire(graph: CoreModelGraph, edit: JsonObject): CoreModelGraph.ConnectionEdge {
            val from = node(graph, text(edit, "from"))
            val to = node(graph, text(edit, "to"))
            val output = index(edit, "out", from.outputs.size)
            val input = index(edit, "in", to.inputs.size)
            if (from === to) throw EditException("A machine cannot be wired to itself.")
            return CoreModelGraph.ConnectionEdge(from.id, output, to.id, input)
        }

        fun findWire(graph: CoreModelGraph, wanted: CoreModelGraph.ConnectionEdge) = graph.connections.firstOrNull { it.fromNodeId == wanted.fromNodeId && it.outputIndex == wanted.outputIndex && it.toNodeId == wanted.toNodeId && it.inputIndex == wanted.inputIndex }
        fun node(graph: CoreModelGraph, id: String) = graph.findNodeById(id) ?: throw EditException("That machine is no longer on this page. Reload the page.")
        fun field(edit: JsonObject, key: String, valid: (JsonElement) -> Boolean): JsonElement = edit.get(key)?.takeIf(valid) ?: throw EditException("Missing '$key'.")
        fun text(edit: JsonObject, key: String): String = field(edit, key) { it.isJsonPrimitive }.asString

        fun index(edit: JsonObject, key: String, size: Int): Int {
            val value = finite(edit.get(key))
            if (value != Math.rint(value) || value < 0 || value >= size) throw EditException("That slot does not exist.")
            return value.toInt()
        }

        fun finite(value: JsonElement?): Double = (try { value?.asDouble } catch (ignored: RuntimeException) { null })?.takeIf { it.isFinite() } ?: throw EditException("Expected a number.")
    }

    /** Runs work on the game's main thread, or on this thread when there is no game (tests). */
    object GameThread {
        fun <T> call(work: () -> T): T {
            val mc = gameOrNull()
            if (mc == null || mc.isSameThread) return work()
            return try { mc.submit(Supplier { work() }).get(5, TimeUnit.SECONDS) } catch (e: ExecutionException) { throw (e.cause as? Exception) ?: e }
        }

        fun gameOrNull(): Minecraft? = try { if (java.awt.GraphicsEnvironment.isHeadless()) null else Minecraft.getInstance() } catch (notInGame: Throwable) { null }
    }

    /** Sends live board updates to open web pages (Server-Sent Events). */
    object SyncBus {
        class SseClient(val exchange: HttpExchange, val queue: BlockingQueue<String>)
        val clients = CopyOnWriteArrayList<SseClient>()
        @Volatile var active = Toggle.ON
        /** When the board first changed since open web pages last heard of it; 0 when they are up to date. Game thread only. */
        var changedAt = 0L

        /** Tells open web pages that the Task board changed; they fetch it again. */
        fun publishTasksChanged() { for (client in clients) client.queue.offer("event: tasks_updated\ndata: {}\n\n") }

        /** Tells open web pages that a page changed; they fetch it again. */
        fun publishPageChanged(pageId: String) {
            val msg = "event: board_updated\ndata: {\"pageId\":${JsonPrimitive(pageId)},\"timestamp\":${System.currentTimeMillis()}}\n\n"
            for (client in clients) client.queue.offer(msg)
        }

        @JvmStatic fun publishCurrentBoard() {
            changedAt = 0
            if (ClientWeb.running == Toggle.OFF) return
            val page = CoreStorage.getInstance().pageManager.activePage
            ClientWebIcons.Prewarmer.enqueue(page.graph)
            publishPageChanged(page.id)
        }

        /** Called on every change to the open board; open web pages hear of it at most about three times a second (see tick). */
        fun boardChanged() { if (changedAt == 0L) { changedAt = System.currentTimeMillis() } }
        fun tick() { if (changedAt != 0L && System.currentTimeMillis() - changedAt > 300) { publishCurrentBoard() } }

        fun handleSseConnection(exchange: HttpExchange) {
            active = Toggle.ON
            exchange.responseHeaders.apply {
                set("Content-Type", "text/event-stream; charset=UTF-8")
                set("Cache-Control", "no-cache, no-transform")
                set("Connection", "keep-alive")
                set("X-Accel-Buffering", "no")
            }
            exchange.sendResponseHeaders(200, 0)
            val os = exchange.responseBody
            val client = SseClient(exchange, LinkedBlockingQueue(100))
            clients.add(client)
            os.write("event: connected\ndata: {\"status\":\"connected\",\"timestamp\":${System.currentTimeMillis()}}\n\n".toByteArray())
            os.flush()
            try {
                while (active == Toggle.ON) {
                    val msg = client.queue.poll(10, TimeUnit.SECONDS)
                    if ("__CLOSE__" == msg) break
                    os.write((msg ?: ": ping\n\n").toByteArray())
                    os.flush()
                }
            } catch (ignored: IOException) {
            } catch (ignored: InterruptedException) {
            } finally {
                clients.remove(client)
                try { exchange.close() } catch (ignored: Throwable) {}
            }
        }

        @JvmStatic fun reset() {
            active = Toggle.OFF
            for (client in clients) {
                client.queue.offer("__CLOSE__")
                try { client.exchange.close() } catch (ignored: Throwable) {}
            }
            clients.clear()
            ClientWebIcons.Prewarmer.clear()
            ClientWebIcons.Renderer.releaseSharedTarget()
        }
    }
}

/** Turns a board page into the JSON the web dashboard reads. */
object ClientWebJson {
    val GSON: Gson = GsonBuilder().setPrettyPrinting().create()
    fun serialize(page: CoreStoragePages.Page?) = if (page == null) "{}" else serialize(page.graph, page.id, page.name, page.panX, page.panY, page.zoom)
    fun serialize(graph: CoreModelGraph?, pageId: String?, pageTitle: String?, panX: Double, panY: Double, zoom: Double): String = GSON.toJson(serializeToJson(graph, pageId, pageTitle, panX, panY, zoom))

    fun serializeToJson(graph: CoreModelGraph?, pageId: String?, pageTitle: String?, panX: Double, panY: Double, zoom: Double): JsonObject {
        val root = obj("version" to 1, "pageId" to or(pageId, "default"), "pageTitle" to or(pageTitle, "Untitled Page"), "timestamp" to System.currentTimeMillis(), "wireStyle" to CoreStorage.getInstance().wireStyle.name, "cardWidth" to CoreModelNode.DEFAULT_CARD_WIDTH, "viewport" to obj("panX" to panX, "panY" to panY, "zoom" to zoom))
        val wired = HashSet<String>()
        graph?.connections?.forEach { wired += "${it.fromNodeId}|out|${it.outputIndex}"; wired += "${it.toNodeId}|in|${it.inputIndex}" }
        root.add("nodes", JsonArray().apply { graph?.nodes?.forEach { add(node(it, graph, wired)) } })
        root.add("connections", JsonArray().apply { graph?.connections?.forEach { add(connection(it, graph)) } })
        root.add("frames", JsonArray().apply { graph?.boxes?.forEach { add(obj("id" to it.id, "title" to it.title, "color" to it.color, "posX" to it.posX, "posY" to it.posY, "width" to it.width, "height" to it.height)) } })
        root.add("stickyNotes", JsonArray().apply { graph?.stickyNotes?.forEach { add(obj("id" to it.id, "title" to it.title, "content" to it.content, "color" to it.color, "posX" to it.posX, "posY" to it.posY, "width" to it.width, "height" to it.height)) } })
        if (graph != null) {
            val overview = overview(CoreSolverSummary.computeSummaryPreservingEfficiencies(graph))
            overview.add("power", JsonArray().apply { for (row in CoreSolverSummary.powerRows(graph)) add(obj("node" to row.node.id, "name" to row.node.machineDisplayName, "maker" to (row.flow == PowerFlow.GENERATOR), "eut" to round3(row.eut), "amps" to round3(row.eut / or(row.node.targetTier, Voltage.LV).voltage), "tier" to or(row.node.targetTier, Voltage.LV).name, "steamPerSec" to row.steam?.let { round3(row.steamRate) })) })
            CoreSolverSummary.steam(graph)?.let { overview.add("steam", obj("made" to round3(it.made), "burned" to round3(it.burned))) }
            root.add("overview", overview)
        }
        return root
    }

    /** The page totals shown in the web Overview panel. Rates are per second. */
    fun overview(balance: CoreSolverSummary.Balance) = obj("inputs" to totals(balance.rawInputs, -1), "outputs" to totals(balance.netOutputs, 1), "inside" to totals(balance.usedInside(), 1), "voided" to totals(balance.voidedOutputs, 1), "totalEUt" to round3(balance.totalEUt))
    fun totals(rates: Map<CoreModelRecipe.Stack, Double>, sign: Int) = JsonArray().apply { rates.entries.sortedByDescending { abs(it.value) }.forEach { add(stack(it.key, sign * abs(it.value))) } }

    fun node(node: CoreModelNode, graph: CoreModelGraph, wired: Set<String>): JsonObject {
        val size = CoreLayout.savedSize(node)
        val group = graph.sharedGroup(node)
        val o = obj("id" to node.id, "type" to if (node.isJunction) "JUNCTION" else if (node.isModule) "COMPOUND" else node.role.roleType.name, "title" to node.name, "machineId" to machineId(node), "tier" to (node.targetTier?.name ?: "LV"), "posX" to node.posX, "posY" to node.posY, "width" to size[0], "height" to size[1], "isFlipped" to (node.facing == Facing.FLIPPED))
        if (group.size > 1) { o.add("shared", obj("index" to group.indexOf(node) + 1, "size" to group.size, "busy" to round3(graph.sharedBusy(group)), "group" to node.properties.get(CoreModelProps.SHARED_GROUP))) }
        o.add("metrics", obj("eut" to round3(if (node.isGenerator) node.role.totalPower else -node.role.totalPower), "durationSec" to round3(node.role.effectiveDurationSeconds), "parallel" to node.totalParallel, "efficiency" to node.efficiency, "machineCount" to node.machineCount, "overclockMode" to node.overclockMode.name, "isGenerator" to node.isGenerator))
        /** The card's parts, from its top left, laid out as in the game. Hidden slots are left out. */
        val layout = ClientGuiLayout.compute(node, 0, 0, 0, Toggle.OFF)
        val card = layout.cardBounds
        for (side in listOf(Side.INPUT, Side.OUTPUT)) {
            val stacks = if (side == Side.INPUT) node.inputs else node.outputs
            val dir = if (side == Side.INPUT) "in" else "out"
            o.add(if (side == Side.INPUT) "inputs" else "outputs", JsonArray().apply {
                for (port in layout.ports(side)) {
                    val i = port.portIndex
                    if (i >= stacks.size) continue
                    val p = stack(stacks[i], if (side == Side.INPUT) CoreModelNodeLogic.Rates.getInputSlotRate(node, i, RateBasis.EFFECTIVE) else CoreModelNodeLogic.Rates.getOutputSlotRate(node, i, RateBasis.EFFECTIVE))
                    p.addProperty("portId", "${dir}_$i")
                    p.addProperty("wired", "${node.id}|$dir|$i" in wired)
                    if (side == Side.OUTPUT && node.portVisibility.isOutputPortVoided(i)) p.addProperty("voided", true)
                    // Steam goes through the page's steam pool: no wire, a power tile, and the pipe its rate needs.
                    if (node.isPowerPort(side, i)) {
                        p.addProperty("power", true)
                        CompatPipes.fit(stacks[i], p.get("ratePerSec").asDouble)?.tag?.let { p.addProperty("pipeTag", it) }
                    }
                    p.add("tile", rect(port.slotBounds, card))
                    p.add("anchor", JsonArray().apply { add(port.anchorX - card.x); add(port.anchorY - card.y) })
                    add(p)
                }
            })
        }
        if (!node.isJunction) o.addProperty("middleY", layout.countBoxBounds.y - 34 - card.y)
        if (node.hasPowerTile()) { o.add("powerTile", obj("port" to node.powerSlot(), "tile" to rect(layout.powerTileBounds, card), "eut" to round3(abs(node.effectiveTotalEUt)), "amps" to round3(abs(node.effectiveTotalEUt) / or(node.targetTier, Voltage.LV).voltage))) }
        CoreSolver.reason(graph, node)?.let { o.add("reason", obj("kind" to it.kind.name, "port" to it.port, "text" to it.text(node))) }
        if (node.isJunction) {
            o.addProperty("supplyMode", node.supplyMode.name)
            /** A source or sink tile: the rate over its one slot, and the fixed supply or drain it is set to. */
            if (node.isSupplyTile()) {
                o.addProperty("tileRate", round3(CoreSolver.tileFlow(graph, node)))
                o.addProperty("setRate", round3(if (node.isFixedDrain) node.externalDrainRate else node.externalSupplyRate))
            }
            o.addProperty("allocatedInputRate", round3(node.allocatedInputRate))
            o.addProperty("allocatedExportRate", round3(node.allocatedExportRate))
            if (node.isLinkedJunction) o.add("linkedSource", linkedSource(node, graph))
            if (node.exportTargets.isNotEmpty()) { o.add("exportTargets", JsonArray().apply { for (t in node.exportTargets) add(obj("targetPageId" to t.targetPageId, "targetPageName" to pageName(CoreStorage.PageRegistry.resolvePage(t.targetPageId), t.targetPageId), "priority" to t.priority, "fixedLimit" to round3(t.fixedLimit))) }) }
        }
        return o
    }

    /** A tile {x, y, w, h} from the card's top left. */
    fun rect(r: ClientGuiLayout.Bounds.RectBounds, card: ClientGuiLayout.Bounds.RectBounds) = JsonArray().apply { for (v in intArrayOf(r.x - card.x, r.y - card.y, r.width, r.height)) add(v) }

    fun linkedSource(node: CoreModelNode, graph: CoreModelGraph): JsonObject {
        val srcPageId = node.linkedSourcePageId
        val srcNodeId = node.linkedSourceNodeId
        val srcPage = if (!blank(srcPageId)) CoreStorage.PageRegistry.resolvePage(srcPageId) else null
        val srcNode = srcPage?.graph?.findNodeById(srcNodeId)
        val demand = CoreSolver.portDemand(graph, node, 0, RateBasis.NOMINAL)
        val link = obj("pageId" to srcPageId, "nodeId" to srcNodeId, "pageName" to pageName(srcPage, srcPageId), "nodeName" to (srcNode?.name?.takeIf { !blank(it) } ?: srcNodeId), "isBroken" to (srcPage == null || srcNode == null), "isCircular" to CoreSolverWorkspace.lastResult.isCircular(node.id), "demandRate" to round3(demand), "isStarved" to (demand > EPS && node.allocatedInputRate < demand - EPS), "priority" to CoreSolverWorkspace.getOutgoingMaxPriority(graph, node))
        if (srcPage != null && srcNode != null) { CoreSolverWorkspace.calculateSourceJunctionMetrics(srcPage, srcNode).let { link.add("metrics", obj("totalProduction" to round3(it.totalProduction), "totalUsage" to round3(it.totalUsage), "availableSurplus" to round3(it.availableSurplus))) } }
        return link
    }

    fun pageName(page: CoreStoragePages.Page?, fallbackId: String?): String = page?.name?.takeIf { !blank(it) } ?: or(fallbackId, "")

    fun machineId(node: CoreModelNode): String {
        if (node.isModule) return CoreSolverModules.main(node.outputs).filter { !it.isFluid && it.id != null }.map { it.id.toString() }.orElse("")
        node.machineIcon?.let { return it.toString() }
        if (!blank(node.availableWorkstations)) { return node.availableWorkstations[0].toString() }
        return node.recipeCategoryId?.toString() ?: ""
    }

    fun stack(stack: CoreModelRecipe.Stack, rate: Double) = obj("type" to if (stack.isFluid) "FLUID" else if (stack.isStressUnit) "STRESS" else "ITEM", "id" to (stack.id?.toString() ?: ""), "displayName" to stack.displayName, "amount" to stack.amount, "ratePerSec" to round3(rate))

    fun connection(edge: CoreModelGraph.ConnectionEdge, graph: CoreModelGraph): JsonObject {
        val out = graph.findNodeById(edge.fromNodeId)?.outputs?.getOrNull(edge.outputIndex)
        val rate = if (out != null) flowRate(graph, edge) else 0.0
        val o = obj("fromNode" to edge.fromNodeId, "fromPort" to "out_${edge.outputIndex}", "toNode" to edge.toNodeId, "toPort" to "in_${edge.inputIndex}", "flowRate" to round3(rate))
        out?.let { CompatPipes.fit(it, rate) }?.let { o.add("pipe", obj("step" to it.step, "count" to it.count, "text" to it.text, "tag" to it.tag)) }
        o.addProperty("unit", if (out?.isFluid == true) "L/s" else if (out?.isStressUnit == true) "su" else "items/s")
        o.addProperty("priority", edge.priority)
        o.addProperty("weight", edge.weight)
        return o
    }

    /** What a wire carries, as the rate math shares it out; into a machine, no more than the machine uses. */
    fun flowRate(graph: CoreModelGraph, edge: CoreModelGraph.ConnectionEdge): Double {
        val flow = CoreSolver.edgeFlow(graph, edge)
        val to = graph.findNodeById(edge.toNodeId)
        return if (to != null && !to.isJunction) minOf(flow, CoreSolver.demand(graph, to, edge.inputIndex)) else flow
    }

    /** The Task board for the web: each thing with its live count, page name, machine icon and why it is gone; waiting and the tasks it may wait on come from CoreTasks too. */
    fun tasks(): JsonObject {
        CoreTasks.reloadIfOld()
        return obj("tasks" to JsonArray().apply {
            for (t in CoreTasks.tasks) add(obj("id" to t.id, "title" to t.title, "status" to t.status.name, "priority" to t.priority.name, "notes" to t.notes, "made" to t.made, "statusSince" to t.statusSince, "waiting" to CoreTasks.waiting(t), "waitingOn" to strings(t.waitingOn), "candidates" to strings(CoreTasks.candidates(t).map { it.id }), "things" to JsonArray().apply { for (th in t.things) add(obj("pageId" to th.pageId, "pageName" to CoreStorage.PageRegistry.resolvePage(th.pageId)?.name, "machine" to th.machine, "icon" to CoreTasks.firstNode(th)?.let(::machineId), "count" to CoreTasks.count(th), "gone" to CoreTasks.gone(th)?.name, "ticked" to (th.ticked == Toggle.ON), "nodeIds" to strings(th.nodeIds))) }))
        })
    }

    fun strings(list: List<String>) = JsonArray().apply { list.forEach { add(it) } }
    fun round3(v: Double) = Math.round(v * 1000.0) / 1000.0
}

/** Item and fluid icons for the web dashboard, as 32x32 PNGs. */
object ClientWebIcons {
    /** Icon PNGs kept in memory and in a folder on disk. */
    object DiskCache {
        class IconResult(val data: ByteArray, val isPlaceholder: Toggle)
        val memoryCache = ConcurrentHashMap<String, ByteArray>()
        var diskCacheDir = defaultCacheDir()

        /** Before the game is ready the folder is a stand-in under "build"; switch once the game folder is known. */
        fun cacheDir(): Path {
            if (diskCacheDir.startsWith("build")) { defaultCacheDir().takeIf { !it.startsWith("build") }?.let { diskCacheDir = it } }
            return diskCacheDir
        }

        fun defaultCacheDir(): Path = Minecraft.getInstance()?.gameDirectory?.toPath()?.resolve("calcboard_cache")?.resolve("icons_v2") ?: Path.of("build", "calcboard_cache", "icons_v2")
        fun isPng(data: ByteArray?) = data != null && data.size >= 4 && data[0] == 0x89.toByte() && data[1] == 0x50.toByte() && data[2] == 0x4E.toByte() && data[3] == 0x47.toByte()
        fun itemKey(itemId: String?, nbt: String?) = "item:" + (itemId ?: "unknown") + (if (nbt.isNullOrEmpty()) "" else ":$nbt")
        fun itemFile(itemId: String?, nbt: String?) = fileName("item", itemId, nbt?.let { Integer.toHexString(it.hashCode()) })
        fun fluidKey(fluidId: String?, tint: Int?) = "fluid:" + (fluidId ?: "unknown") + (if (tint != null) ":$tint" else "")
        fun fluidFile(fluidId: String?, tint: Int?) = fileName("fluid", fluidId, tint?.let { Integer.toHexString(it) })
        fun fileName(prefix: String, id: String?, extra: String?) = prefix + "_" + (id?.let(::safe) ?: "unknown") + (if (extra.isNullOrEmpty()) "" else "_" + safe(extra)) + ".png"
        fun safe(text: String) = text.replace(Regex("[^a-zA-Z0-9._-]"), "_")

        fun save(key: String, fileName: String, data: ByteArray?) {
            if (data == null || data.isEmpty()) return
            memoryCache[key] = data
            writeToDisk(fileName, data)
        }

        /** True if the icon is in memory or a valid PNG is on disk. A broken file is deleted. */
        fun isCached(key: String, fileName: String): Boolean {
            if (memoryCache.containsKey(key)) return true
            val file = cacheDir().resolve(fileName)
            if (!Files.isRegularFile(file)) return false
            try {
                Files.newInputStream(file).use {
                    if (isPng(it.readNBytes(4))) return true
                    Files.deleteIfExists(file)
                }
            } catch (ignored: Throwable) {}
            return false
        }

        fun getOrRenderItemIconResult(itemId: String?, nbt: String?) = getOrRender(itemKey(itemId, nbt), itemFile(itemId, nbt), { Renderer.renderItem(itemId, nbt) }) { placeholderIcon(initials(itemId), 0xFF1E293B.toInt(), 0xFF38BDF8.toInt()) }
        fun getOrRenderFluidIconResult(fluidId: String?, tint: Int?) = getOrRender(fluidKey(fluidId, tint), fluidFile(fluidId, tint), { Renderer.renderFluid(fluidId) }) { placeholderIcon("~", if (tint != null && tint != 0) tint or 0xFF000000.toInt() else 0xFF06B6D4.toInt(), 0xFFFFFFFF.toInt()) }

        fun getOrRender(key: String, fileName: String, render: () -> ByteArray?, placeholder: () -> ByteArray): IconResult {
            val data = memoryCache[key] ?: readFromDisk(fileName)?.also { memoryCache[key] = it } ?: (render() ?: return IconResult(placeholder(), Toggle.ON)).also {
                memoryCache[key] = it
                writeToDisk(fileName, it)
            }
            return IconResult(data, Toggle.OFF)
        }

        fun placeholderIcon(label: String, bgColor: Int, fgColor: Int): ByteArray {
            val image = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
            image.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                color = Color(bgColor, true)
                fillRoundRect(2, 2, 28, 28, 6, 6)
                color = Color(fgColor, true)
                drawRoundRect(2, 2, 28, 28, 6, 6)
                font = Font(Font.SANS_SERIF, Font.BOLD, if (label.length > 2) 10 else 13)
                val fm = fontMetrics
                drawString(label, (32 - fm.stringWidth(label)) / 2, (32 - fm.height) / 2 + fm.ascent)
                dispose()
            }
            return try { ByteArrayOutputStream().also { ImageIO.write(image, "PNG", it) }.toByteArray() } catch (e: IOException) { ByteArray(0) }
        }

        fun readFromDisk(fileName: String): ByteArray? {
            try {
                val file = cacheDir().resolve(fileName)
                if (Files.isRegularFile(file)) {
                    val bytes = Files.readAllBytes(file)
                    if (bytes.size >= 8 && isPng(bytes)) return bytes
                    Files.deleteIfExists(file)
                }
            } catch (ignored: Throwable) {}
            return null
        }

        fun writeToDisk(fileName: String, data: ByteArray) {
            if (data.isEmpty()) return
            try { Files.write(cacheDir().also { Files.createDirectories(it) }.resolve(fileName), data) } catch (ignored: Throwable) {}
        }

        fun initials(id: String?): String {
            if (id.isNullOrEmpty()) return "?"
            val name = id.substring(id.indexOf(':') + 1)
            /** Java's split: trailing empty parts are dropped. */
            val words = name.split("_").dropLastWhile { it.isEmpty() }
            if (words.size >= 2) return (words[0].substring(0, 1) + words[1].substring(0, 1)).uppercase()
            return (if (name.length >= 2) name.substring(0, 2) else name).uppercase()
        }
    }

    /** Renders icons the web page will need a few per tick, so the game does not stall. */
    object Prewarmer {
        class Request(val id: String, val fluid: Toggle) {
            val key = if (fluid == Toggle.ON) DiskCache.fluidKey(id, null) else DiskCache.itemKey(id, null)
            val file = if (fluid == Toggle.ON) DiskCache.fluidFile(id, null) else DiskCache.itemFile(id, null)
        }

        val queue = ConcurrentLinkedQueue<Request>()
        val queuedKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val failedKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()

        fun enqueue(graph: CoreModelGraph?) {
            if (graph == null || ClientWeb.running == Toggle.OFF) return
            for (node in graph.nodes) enqueue(node)
        }

        fun enqueue(node: CoreModelNode?) {
            if (node == null || ClientWeb.running == Toggle.OFF) return
            enqueue(ClientWebJson.machineId(node), Toggle.OFF)
            for (stack in node.inputs + node.outputs) enqueue(stack)
        }

        fun enqueue(stack: CoreModelRecipe.Stack?) { if (stack?.id != null) enqueue(stack.id.toString(), if (stack.isFluid) Toggle.ON else Toggle.OFF) }

        fun enqueue(id: String, fluid: Toggle) {
            if (id.isBlank()) return
            val req = Request(id, fluid)
            if (failedKeys.contains(req.key) || DiskCache.isCached(req.key, req.file)) return
            if (queuedKeys.add(req.key)) queue.offer(req)
        }

        fun tick() {
            if (ClientWeb.running == Toggle.OFF) {
                if (!queue.isEmpty()) clear()
                return
            }
            if (queue.isEmpty() || !Renderer.isClientRenderAvailable) return
            val mc = Minecraft.getInstance()
            if (mc.level == null || mc.player == null) return
            var processed = 0
            var checked = 0
            while (processed < 2 && checked++ < 50) {
                val req = queue.poll() ?: break
                queuedKeys.remove(req.key)
                if (DiskCache.isCached(req.key, req.file)) continue
                processed++
                val image = if (req.fluid == Toggle.ON) Renderer.renderFluidImageDirect(mc, req.id) else Renderer.renderItemImageDirect(mc, req.id, null)
                if (image == null) {
                    CalcBoardMod.LOGGER.warn("[Prewarmer] Render failed (null image) for {}", req.key)
                    failedKeys.add(req.key)
                    continue
                }
                try {
                    // PNG compression is slow, so it runs off the game thread.
                    Util.ioPool().execute { try { image.use { DiskCache.save(req.key, req.file, it.asByteArray()) } } catch (ignored: Throwable) {} }
                } catch (t: Throwable) { image.close() }
            }
        }

        fun clear() {
            queue.clear()
            queuedKeys.clear()
            failedKeys.clear()
        }
    }

    /** Draws an item or fluid into a small off-screen buffer and reads it back as an image. */
    object Renderer {
        var sharedTarget: TextureTarget? = null
        val isClientRenderAvailable: Boolean get() = Minecraft.getInstance()?.let { it.level != null && it.itemRenderer != null } ?: false
        fun renderItem(itemId: String?, nbt: String?) = renderOnGameThread("item: $itemId") { renderItemImageDirect(it, itemId, nbt) }
        fun renderFluid(fluidId: String?) = renderOnGameThread("fluid: $fluidId") { renderFluidImageDirect(it, fluidId) }

        fun renderOnGameThread(what: String, render: (Minecraft) -> NativeImage?): ByteArray? {
            if (!isClientRenderAvailable) return null
            val mc = Minecraft.getInstance()
            if (RenderSystem.isOnRenderThread()) return toPng(render(mc), what)
            val future = CompletableFuture<ByteArray?>()
            mc.execute {
                try { future.complete(toPng(render(mc), what)) } catch (t: Throwable) {
                    CalcBoardMod.LOGGER.error("[IconRenderer] mc.execute failed for $what", t)
                    future.complete(null)
                }
            }
            return try { future.get(5000, TimeUnit.MILLISECONDS) } catch (t: Throwable) {
                CalcBoardMod.LOGGER.error("[IconRenderer] future.get timed out or failed for $what", t)
                null
            }
        }

        fun toPng(image: NativeImage?, what: String): ByteArray? {
            if (image == null) {
                CalcBoardMod.LOGGER.warn("[IconRenderer] image is null for $what")
                return null
            }
            return try { image.use { it.asByteArray() } } catch (t: Throwable) {
                CalcBoardMod.LOGGER.error("[IconRenderer] image.asByteArray failed for $what", t)
                null
            }
        }

        fun releaseSharedTarget() {
            if (RenderSystem.isOnRenderThread()) { destroySharedTargetNow() }
            else { Minecraft.getInstance()?.execute { destroySharedTargetNow() } }
        }

        fun destroySharedTargetNow() {
            sharedTarget?.destroyBuffers()
            sharedTarget = null
        }

        fun renderItemImageDirect(mc: Minecraft, itemId: String?, nbt: String?): NativeImage? {
            try {
                val stack = resolveItemStack(itemId, nbt)
                if (stack == null || stack.isEmpty) {
                    CalcBoardMod.LOGGER.warn("[IconRenderer] resolveItemStack returned empty/null for: $itemId")
                    return null
                }
                return renderOffscreen(mc, "item: $itemId", Toggle.ON) {
                    ClientRender.Ingredients.renderItemStack(it, stack, 0, 0)
                    true
                }
            } catch (t: Throwable) {
                CalcBoardMod.LOGGER.error("[IconRenderer] renderItemImageDirect exception for: $itemId", t)
                return null
            }
        }

        fun renderFluidImageDirect(mc: Minecraft, fluidId: String?): NativeImage? {
            if (fluidId.isNullOrBlank()) return null
            return id(fluidId)?.let { location -> renderOffscreen(mc, "fluid: $fluidId", Toggle.OFF) { ClientRender.Ingredients.renderFluid(it, location, 0, 0, 16) } }
        }

        /** Draws at 2x into the shared 32x32 buffer, then puts every bit of GL state back as it was. */
        fun renderOffscreen(mc: Minecraft, what: String, itemLighting: Toggle, draw: (GuiGraphics) -> Boolean): NativeImage? {
            val viewport = IntArray(4)
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport)
            val drawTarget = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)
            val readTarget = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
            val blend = GL11.glIsEnabled(GL11.GL_BLEND)
            val srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB)
            val dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB)
            val srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA)
            val dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA)
            val scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
            val scissorBox = IntArray(4)
            if (scissor) GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox)
            val depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST)
            val depthFunction = GL11.glGetInteger(GL11.GL_DEPTH_FUNC)
            val depthWrite = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK)
            val shaderColor = RenderSystem.getShaderColor().clone()
            val projection = Matrix4f(RenderSystem.getProjectionMatrix())
            val sorting = RenderSystem.getVertexSorting()
            val modelView = RenderSystem.getModelViewStack()
            RenderSystem.disableScissor()
            val target = sharedTarget ?: TextureTarget(32, 32, true, Minecraft.ON_OSX).also { sharedTarget = it }
            target.setClearColor(0.0f, 0.0f, 0.0f, 0.0f)
            target.clear(Minecraft.ON_OSX)
            target.bindWrite(true)
            var graphics: GuiGraphics? = null
            modelView.pushPose()
            try {
                RenderSystem.viewport(0, 0, 32, 32)
                modelView.setIdentity()
                modelView.translate(0f, 0f, -11000f)
                RenderSystem.applyModelViewMatrix()
                RenderSystem.setProjectionMatrix(Matrix4f().setOrtho(0f, 32f, 32f, 0f, 1000f, 21000f), VertexSorting.ORTHOGRAPHIC_Z)
                RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
                RenderSystem.depthMask(true)
                RenderSystem.enableDepthTest()
                RenderSystem.depthFunc(GL11.GL_LEQUAL)
                if (itemLighting == Toggle.ON) Lighting.setupFor3DItems()
                graphics = GuiGraphics(mc, mc.renderBuffers().bufferSource())
                graphics.pose().scale(2.0f, 2.0f, 1.0f)
                val drawn = draw(graphics)
                graphics.flush()
                return if (drawn) Screenshot.takeScreenshot(target) else null
            } catch (t: Throwable) {
                CalcBoardMod.LOGGER.error("Renderer failed to render $what", t)
                return null
            } finally {
                try { graphics?.flush() } finally {
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawTarget)
                    GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readTarget)
                    RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3])
                    modelView.popPose()
                    RenderSystem.applyModelViewMatrix()
                    RenderSystem.setProjectionMatrix(projection, sorting)
                    RenderSystem.setShaderColor(shaderColor[0], shaderColor[1], shaderColor[2], shaderColor[3])
                    RenderSystem.depthFunc(depthFunction)
                    RenderSystem.depthMask(depthWrite)
                    RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha)
                    if (blend) RenderSystem.enableBlend() else RenderSystem.disableBlend()
                    if (depth) RenderSystem.enableDepthTest() else RenderSystem.disableDepthTest()
                    if (scissor) RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3])
                    else RenderSystem.disableScissor()
                    if (itemLighting == Toggle.ON) Lighting.setupForFlatItems()
                }
            }
        }

        fun resolveItemStack(itemId: String?, nbt: String?): ItemStack? {
            if (itemId.isNullOrBlank()) return null
            if ("create:stress_units" == itemId || "create:stress" == itemId) { item(id("create:cogwheel"))?.takeIf { it !== Items.AIR }?.let { return ItemStack(it) } }
            val location = id(itemId) ?: return null
            val item = item(location)?.takeIf { it !== Items.AIR } ?: block(location)?.asItem()?.takeIf { it !== Items.AIR } ?: return null
            val stack = ItemStack(item)
            if (!nbt.isNullOrEmpty()) { try { stack.tag = TagParser.parseTag(nbt) } catch (ignored: Throwable) {} }
            return stack
        }
    }
}
