package com.gtceu.calcboard.client
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreTasks.Priority
import com.gtceu.calcboard.core.CoreTasks.Status
import com.gtceu.calcboard.core.CoreUtil.lower
import com.google.gson.*
import com.sun.net.httpserver.*
import java.io.IOException
import java.net.*
import java.security.*
import java.util.HexFormat
import java.util.concurrent.*
import java.util.function.Supplier
import net.minecraft.client.Minecraft
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.registries.ForgeRegistries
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
