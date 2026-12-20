package com.gtceu.calcboard.client;
import com.gtceu.calcboard.CalcBoardMod;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;
import static com.gtceu.calcboard.core.CoreUtil.*;
/**
 * Small web server on 127.0.0.1 for the board web dashboard.
 * <p>
 * Only this PC can connect. Requests must name 127.0.0.1 or localhost as their host, which stops other
 * websites reaching it through DNS tricks, and no website but our own page may read the answers.
 * Edits also need the key from {@code /api/session}, which only our own page can read.
 */
public final class ClientWeb {
    public static final ClientWeb INSTANCE = new ClientWeb();
    private static final Gson GSON = new Gson();
    private static final String JSON = "application/json; charset=UTF-8";
    private HttpServer server;
    public int boundPort = 0;
    public volatile Toggle running = Toggle.OFF;
    private ExecutorService executor;
    /** Needed for edits. Made new each time the server starts. */
    private volatile String editKey = "";
    static final String EDIT_KEY_HEADER = "X-Edit-Key";
    private static final int MAX_EDIT_BYTES = 64 * 1024;
    private ClientWeb() {}

    public synchronized void start() {
        int port = 8080;
        try { if (CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER != null && !CalcBoardMod.Config.ENABLE_LOCAL_WEB_SERVER.get()) return; } catch (Throwable ignored) {}
        try { if (CalcBoardMod.Config.LOCAL_WEB_SERVER_PORT != null) port = CalcBoardMod.Config.LOCAL_WEB_SERVER_PORT.get(); } catch (Throwable ignored) {}
        start(port);
    }

    public synchronized boolean start(int preferredPort) {
        if (running == Toggle.ON) return true;
        for (int p = preferredPort; p <= preferredPort + 9 && server == null; p++) {
            try {
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", p), 0);
                boundPort = p;
            } catch (IOException ignored) {}
        }
        if (server == null) {
            CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to bind local web server on ports {}-{}", preferredPort, preferredPort + 9);
            return false;
        }
        executor = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "GTCalcBoard-WebDaemon");
            thread.setDaemon(true);
            return thread;
        });
        server.setExecutor(executor);
        byte[] keyBytes = new byte[24];
        new SecureRandom().nextBytes(keyBytes);
        editKey = HexFormat.of().formatHex(keyBytes);
        HttpHandler assets = get(ClientWeb::serveAsset);
        server.createContext("/", assets);
        server.createContext("/assets", assets);
        server.createContext("/api/board", get(ClientWeb::serveBoard));
        server.createContext("/api/pages", get(ClientWeb::servePages));
        server.createContext("/api/events", get(SyncBus::handleSseConnection));
        server.createContext("/api/icon/item", get(ex -> {
            var params = queryParams(ex);
            sendIcon(ex, ClientWebIcons.DiskCache.INSTANCE.getOrRenderItemIconResult(params.get("id"), params.get("nbt")));
        }));
        server.createContext("/api/icon/fluid", get(ex -> {
            var params = queryParams(ex);
            sendIcon(ex, ClientWebIcons.DiskCache.INSTANCE.getOrRenderFluidIconResult(params.get("id"), parseTint(params.get("tint"))));
        }));
        server.createContext("/api/session", get(ex -> {
            JsonObject session = new JsonObject();
            session.addProperty("editKey", INSTANCE.editKey);
            sendJson(ex, 200, session);
        }));
        server.createContext("/api/recipes", get(ClientWeb::serveRecipes));
        server.createContext("/api/edit", ex -> { if (checkRequest(ex, "POST")) handleEdit(ex); });
        server.start();
        running = Toggle.ON;
        CalcBoardMod.LOGGER.info("[GTCalcBoard] Local Web Server started at http://127.0.0.1:{}/", boundPort);
        return true;
    }

    public synchronized void stop() {
        if (running == Toggle.OFF) return;
        running = Toggle.OFF;
        SyncBus.reset();
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        boundPort = 0;
        CalcBoardMod.LOGGER.info("[GTCalcBoard] Local Web Server stopped.");
    }

    public String getUrl() { return "http://127.0.0.1:" + boundPort + "/"; }

    private static HttpHandler get(HttpHandler handler) {
        return ex -> { if (checkRequest(ex, "GET")) handler.handle(ex); };
    }

    /** Lets a request through only if it comes for this PC and uses the expected method. */
    private static boolean checkRequest(HttpExchange exchange, String method) throws IOException {
        if (!isLocalHost(exchange.getRequestHeaders().getFirst("Host"))) {
            sendError(exchange, 403, "Forbidden");
            return false;
        }
        if (!method.equalsIgnoreCase(exchange.getRequestMethod())) {
            sendError(exchange, 405, "Method Not Allowed");
            return false;
        }
        return true;
    }

    static boolean isLocalHost(String host) {
        if (host == null) return false;
        String name = lower(host.trim());
        if (name.startsWith("[")) {
            int end = name.indexOf(']');
            if (end < 0) return false;
            name = name.substring(0, end + 1);
        }
        else if (name.indexOf(':') >= 0) { name = name.substring(0, name.indexOf(':')); }
        return name.equals("127.0.0.1") || name.equals("localhost") || name.equals("[::1]");
    }

    /** Browsers name the page that sent a request. Only our own page may edit. */
    static boolean isOwnPage(String origin) {
        if (origin == null) return true;
        String lower = lower(origin);
        if (!lower.startsWith("http://")) return false;
        String host = lower.substring("http://".length());
        return !host.contains("/") && isLocalHost(host);
    }

    private static void sendError(HttpExchange exchange, int status, String message) throws IOException {
        byte[] msg = message.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        exchange.sendResponseHeaders(status, msg.length);
        try (OutputStream os = exchange.getResponseBody()) { os.write(msg); }
        exchange.close();
    }

    private static void sendResponse(HttpExchange exchange, int statusCode, String contentType, byte[] data) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        if (data == null || data.length == 0) {
            exchange.sendResponseHeaders(statusCode, -1);
            return;
        }
        exchange.sendResponseHeaders(statusCode, data.length);
        try (OutputStream os = exchange.getResponseBody()) { os.write(data); }
    }

    private static void sendJson(HttpExchange exchange, int status, JsonObject body) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        sendResponse(exchange, status, JSON, GSON.toJson(body).getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, String> queryParams(HttpExchange exchange) {
        String query = exchange.getRequestURI().getQuery();
        var map = new HashMap<String, String>();
        if (query == null) return map;
        for (String pair : query.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) { map.put(URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8), URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8)); }
            else if (!pair.isEmpty()) { map.put(URLDecoder.decode(pair, StandardCharsets.UTF_8), ""); }
        }
        return map;
    }

    private static void serveAsset(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String name;
        if (path == null || path.equals("/") || path.equals("/index.html")) name = "index.html";
        else if (path.startsWith("/assets/")) name = path.substring("/assets/".length());
        else if (path.startsWith("/")) name = path.substring(1);
        else name = null;
        // Read through the resource packs, so a push (dev/push.ps1) shows web changes without a restart.
        byte[] content = null;
        ResourceLocation location = name == null || name.contains("..") ? null : ResourceLocation.tryBuild(CalcBoardMod.MOD_ID, "web/" + name);
        if (location != null) {
            var resource = Minecraft.getInstance().getResourceManager().getResource(location);
            if (resource.isPresent()) {
                try (InputStream is = resource.get().open()) { content = is.readAllBytes(); } catch (IOException ignored) {}
            }
        }
        if (content == null) {
            sendResponse(exchange, 404, "text/plain; charset=UTF-8", "404 Not Found".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String mime = name.endsWith(".html") ? "text/html; charset=UTF-8" : name.endsWith(".css") ? "text/css; charset=UTF-8" : name.endsWith(".js") ? "application/javascript; charset=UTF-8" : name.endsWith(".png") ? "image/png" : name.endsWith(".svg") ? "image/svg+xml" : name.endsWith(".json") ? JSON : "text/plain; charset=UTF-8";
        sendResponse(exchange, 200, mime, content);
    }

    /** ?pageId= for that page, else the open one (with the board's view when it is on screen). */
    private static void serveBoard(HttpExchange exchange) throws IOException {
        String pageId = queryParams(exchange).get("pageId");
        String json;
        // Reading a board works out its totals, so it must not race the game.
        try { json = GameThread.call(() -> boardJson(pageId)); } catch (Exception e) {
            sendError(exchange, 503, "The game is busy. Try again.");
            return;
        }
        sendResponse(exchange, 200, JSON, json.getBytes(StandardCharsets.UTF_8));
    }

    private static String boardJson(String pageId) {
        CoreStoragePages.Page page = pageId != null ? CoreStorage.getInstance().pageManager.getPage(pageId).orElse(null) : null;
        if (page != null) return ClientWebJson.serialize(page);
        page = CoreStorage.getInstance().pageManager.getActivePage();
        Minecraft mc = GameThread.gameOrNull();
        if (mc != null && mc.screen instanceof ClientGuiScreen bs) return ClientWebJson.serialize(page.graph, page.id, page.name, bs.panX, bs.panY, bs.zoom);
        return ClientWebJson.serialize(page);
    }

    private static void servePages(HttpExchange exchange) throws IOException {
        String json;
        try { json = GameThread.call(ClientWeb::pagesJson); } catch (Exception e) {
            sendError(exchange, 503, "The game is busy. Try again.");
            return;
        }
        sendResponse(exchange, 200, JSON, json.getBytes(StandardCharsets.UTF_8));
    }

    private static String pagesJson() {
        CoreStorage bm = CoreStorage.getInstance();
        CoreStoragePages.Page active = bm.pageManager.getActivePage();
        String activeId = active.id;
        JsonArray pages = new JsonArray();
        for (CoreStoragePages.Page p : bm.pageManager.getPages()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", p.id);
            o.addProperty("title", p.name);
            o.addProperty("folder", p.folderPath);
            o.addProperty("nodeCount", p.graph.getNodes().size());
            o.addProperty("isActive", p.id.equals(activeId));
            o.addProperty("isModule", p.isModuleSubPage());
            pages.add(o);
        }
        JsonObject answer = new JsonObject();
        answer.addProperty("activePageId", activeId);
        answer.add("pages", pages);
        return GSON.toJson(answer);
    }

    static final int MAX_RECIPE_RESULTS = 50;

    /**
     * Recipe search for the web board: ?q=text, and optionally page, node, port and side ("in" or "out")
     * for the slot a wire was dragged from, which puts the recipes that make or use its item first.
     */
    private static void serveRecipes(HttpExchange exchange) throws IOException {
        var params = queryParams(exchange);
        ClientSearchDialog.ContextualWireTarget context;
        try { context = GameThread.call(() -> searchContext(params)); } catch (Exception e) {
            sendError(exchange, 503, "The game is busy. Try again.");
            return;
        }
        var found = new ClientSearch.Query().computeSearchResults(params.getOrDefault("q", ""), context, Toggle.OFF, null).recipes();
        JsonArray recipes = new JsonArray();
        for (CoreModelRecipe.Searchable sr : found) {
            if (sr.recipeId() == null) continue;
            JsonObject o = new JsonObject();
            o.addProperty("id", sr.recipeId().toString());
            o.addProperty("name", sr.displayName());
            o.addProperty("machine", sr.categoryName().isEmpty() ? sr.categoryId() : sr.categoryName());
            o.addProperty("supported", sr.isSupported() == Toggle.ON);
            o.add("inputs", stackIcons(sr.inputIds()));
            o.add("outputs", stackIcons(sr.outputIds()));
            recipes.add(o);
            if (recipes.size() >= MAX_RECIPE_RESULTS) break;
        }
        JsonObject answer = new JsonObject();
        answer.addProperty("loading", ClientSearch.Cache.getCachedRecipeCount() == 0);
        answer.add("recipes", recipes);
        sendJson(exchange, 200, answer);
    }

    private static ClientSearchDialog.ContextualWireTarget searchContext(Map<String, String> params) {
        CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getPage(params.getOrDefault("page", "")).orElse(null);
        CoreModelNode node = page != null ? page.graph.findNodeById(params.getOrDefault("node", "")) : null;
        if (node == null) return null;
        Side side = "in".equals(params.get("side")) ? Side.INPUT : Side.OUTPUT;
        List<CoreModelRecipe.Stack> stacks = side == Side.INPUT ? node.inputs : node.outputs;
        int port;
        try { port = Integer.parseInt(params.getOrDefault("port", "")); } catch (NumberFormatException e) { return null; }
        if (port < 0 || port >= stacks.size()) return null;
        return new ClientSearchDialog.ContextualWireTarget(node, port, side, stacks.get(port), 0, 0, Toggle.OFF);
    }

    /** Up to six different ids, each marked fluid or item so the page asks for the right icon. */
    private static JsonArray stackIcons(ResourceLocation[] ids) {
        JsonArray list = new JsonArray();
        if (ids == null) return list;
        var seen = new LinkedHashSet<ResourceLocation>();
        for (ResourceLocation id : ids) {
            if (id == null || !seen.add(id)) continue;
            JsonObject o = new JsonObject();
            o.addProperty("id", id.toString());
            boolean fluid = !ForgeRegistries.ITEMS.containsKey(id) && ForgeRegistries.FLUIDS.containsKey(id);
            o.addProperty("type", fluid ? "FLUID" : "ITEM");
            list.add(o);
            if (list.size() >= 6) break;
        }
        return list;
    }

    private static void sendIcon(HttpExchange exchange, ClientWebIcons.DiskCache.IconResult result) throws IOException {
        Headers headers = exchange.getResponseHeaders();
        if (result.isPlaceholder() == Toggle.ON) {
            headers.set("X-Icon-Placeholder", "true");
            headers.set("Cache-Control", "no-cache");
        }
        else { headers.set("Cache-Control", "public, max-age=86400, immutable"); }
        sendResponse(exchange, 200, "image/png", result.data());
    }

    private static Integer parseTint(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String clean = raw.trim();
        int radix = 10;
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
            radix = 16;
        } else if (clean.startsWith("0x") || clean.startsWith("0X")) {
            clean = clean.substring(2);
            radix = 16;
        }
        try { return (int) Long.parseLong(clean, radix); } catch (NumberFormatException ignored) { return null; }
    }

    /** Applies one web board edit ({"page", "action", ...}; see Edits) and answers ok, message and board. */
    private static void handleEdit(HttpExchange exchange) throws IOException {
        Headers headers = exchange.getRequestHeaders();
        if (!isOwnPage(headers.getFirst("Origin"))) {
            sendError(exchange, 403, "Forbidden");
            return;
        }
        String given = headers.getFirst(EDIT_KEY_HEADER);
        String expected = INSTANCE.editKey;
        if (given == null || expected.isEmpty() || !MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8))) {
            sendError(exchange, 403, "The edit key is missing or old. Reload the page.");
            return;
        }
        JsonObject edit;
        try (InputStream in = exchange.getRequestBody()) {
            byte[] body = in.readNBytes(MAX_EDIT_BYTES + 1);
            if (body.length > MAX_EDIT_BYTES) {
                sendError(exchange, 413, "Too much at once.");
                return;
            }
            edit = com.google.gson.JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            sendJson(exchange, 400, editAnswer(Toggle.OFF, "That edit could not be read."));
            return;
        }
        JsonObject answer;
        try { answer = GameThread.call(() -> applyEdit(edit)); } catch (Exception e) {
            CalcBoardMod.LOGGER.warn("[GTCalcBoard] Web edit failed", e);
            sendJson(exchange, 500, editAnswer(Toggle.OFF, "The game could not make this change. See the game log."));
            return;
        }
        sendJson(exchange, answer.get("ok").getAsBoolean() ? 200 : 400, answer);
    }

    private static JsonObject applyEdit(JsonObject edit) {
        String pageId = edit.has("page") && edit.get("page").isJsonPrimitive() ? edit.get("page").getAsString() : "";
        CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getPage(pageId).orElse(null);
        if (page == null) return editAnswer(Toggle.OFF, "That page no longer exists. Reload the page.");
        String message;
        try { message = Edits.apply(page, edit); } catch (Edits.EditException e) { return editAnswer(Toggle.OFF, e.getMessage()); }
        // Show the change on the in-game board if it is open, save, and tell other open web pages.
        Minecraft mc = GameThread.gameOrNull();
        if (mc != null && mc.screen instanceof ClientGuiScreen screen && screen.getGraph() == page.graph) {
            screen.rebuildWidgets();
            screen.markSummaryDirty();
        }
        CoreStorage.getInstance().saveForCurrentContext();
        SyncBus.publishPageChanged(page.id);
        JsonObject answer = editAnswer(Toggle.ON, message);
        answer.add("board", ClientWebJson.serializeToJson(page.graph, page.id, page.name, page.panX, page.panY, page.zoom));
        return answer;
    }

    private static JsonObject editAnswer(Toggle ok, String message) {
        JsonObject answer = new JsonObject();
        answer.addProperty("ok", ok == Toggle.ON);
        answer.addProperty("message", message);
        return answer;
    }

    /** Applies one web edit to a page and records it in the page's undo history. Main thread only. */
    public static final class Edits {
        /** A request the board cannot carry out. The message is shown in the browser. */
        public static final class EditException extends Exception {
            public EditException(String message) { super(message); }
        }

        /** Machine counts above this are almost certainly typos. */
        static final double MAX_MACHINE_COUNT = 1_000_000;
        private Edits() {}

        /** Returns what was done, for example "Move 2 components". */
        public static String apply(CoreStoragePages.Page page, JsonObject edit) throws EditException {
            CoreModelGraph graph = page.graph;
            CoreHistory history = page.historyManager;
            return switch (Action.fromId(text(edit, "action"))) {
                case UNDO -> "Undo: " + stepped(history.undo(graph), "undo");
                case REDO -> "Redo: " + stepped(history.redo(graph), "redo");
                case MOVE -> record(history, move(graph, edit));
                case CONNECT -> record(history, connect(graph, edit));
                case DISCONNECT -> record(history, disconnect(graph, edit));
                case DELETE -> record(history, delete(graph, edit));
                case COUNT -> record(history, setCount(graph, edit));
                case ARRANGE -> record(history, arrange(graph));
                case ADD -> record(history, add(page, edit));
            };
        }

        /** What the web page can ask for; sent as the lower-case name. */
        private enum Action {
            UNDO, REDO, MOVE, CONNECT, DISCONNECT, DELETE, COUNT, ARRANGE, ADD;

            static Action fromId(String id) throws EditException {
                for (Action action : values()) { if (lower(action.name()).equals(id)) return action; }
                throw new EditException("Unknown action: " + id);
            }
        }

        private static String record(CoreHistory history, CoreHistory.Command command) {
            history.record(command);
            return command.getDescription();
        }

        private static String stepped(CoreHistory.Command done, String what) throws EditException {
            if (done == null) throw new EditException("Nothing to " + what + ".");
            return done.getDescription();
        }

        private static CoreHistory.Command move(CoreModelGraph graph, JsonObject edit) throws EditException {
            var deltas = new HashMap<String, double[]>();
            for (var entry : field(edit, "nodes", JsonElement::isJsonObject).getAsJsonObject().entrySet()) {
                CoreModelNode node = node(graph, entry.getKey());
                JsonArray xy = entry.getValue().isJsonArray() ? entry.getValue().getAsJsonArray() : null;
                if (xy == null || xy.size() != 2) throw new EditException("A move needs [x, y] for each machine.");
                double dx = finite(xy.get(0));
                double dy = finite(xy.get(1));
                if (dx != 0 || dy != 0) deltas.put(node.id, new double[]{dx, dy});
            }
            if (deltas.isEmpty()) throw new EditException("Nothing moved.");
            deltas.forEach((id, d) -> {
                CoreModelNode node = graph.findNodeById(id);
                node.posX = node.posX + d[0];
                node.posY = node.posY + d[1];
            });
            return new CoreHistory.MoveComponents(deltas);
        }

        private static CoreHistory.Command connect(CoreModelGraph graph, JsonObject edit) throws EditException {
            CoreModelGraph.ConnectionEdge wanted = wire(graph, edit);
            if (findWire(graph, wanted) != null) throw new EditException("These slots are already wired.");
            CoreModelNode from = graph.findNodeById(wanted.fromNodeId());
            CoreModelNode to = graph.findNodeById(wanted.toNodeId());
            ClientGuiWires.Single.bindJunctionStacks(from, to, wanted.outputIndex(), wanted.inputIndex());
            ClientGuiWires.Single.alignAlternativeFluids(from, to, wanted.outputIndex(), wanted.inputIndex(), null, null);
            graph.addConnection(wanted);
            return new CoreHistory.ConnectWire(wanted);
        }

        private static CoreHistory.Command disconnect(CoreModelGraph graph, JsonObject edit) throws EditException {
            CoreModelGraph.ConnectionEdge existing = findWire(graph, wire(graph, edit));
            if (existing == null) throw new EditException("There is no such wire.");
            graph.removeConnection(existing);
            return new CoreHistory.DisconnectWire(existing);
        }

        private static CoreHistory.Command delete(CoreModelGraph graph, JsonObject edit) throws EditException {
            Set<String> ids = new LinkedHashSet<>();
            for (JsonElement id : field(edit, "nodes", JsonElement::isJsonArray).getAsJsonArray()) { ids.add(node(graph, id.isJsonPrimitive() ? id.getAsString() : "").id); }
            CoreHistory.Command command = ids.isEmpty() ? null : CoreHistory.Deleter.delete(graph, ids, Set.of(), Set.of()).command();
            if (command == null) throw new EditException("Nothing to delete.");
            return command;
        }

        private static CoreHistory.Command setCount(CoreModelGraph graph, JsonObject edit) throws EditException {
            CoreModelNode node = node(graph, text(edit, "node"));
            if (!node.isMachine() && !node.isModule()) throw new EditException("Only machines and modules have a count.");
            double count = finite(edit.get("count"));
            if (count <= 0 || count > MAX_MACHINE_COUNT) throw new EditException("The count must be above 0.");
            double old = node.getMachineCount();
            if (old == count) throw new EditException("The count is already " + count + ".");
            node.setMachineCount(count);
            return CoreHistory.ModifyProperty.machineCount(node.id, old, count);
        }

        private static CoreHistory.Command arrange(CoreModelGraph graph) throws EditException {
            if (graph.getNodes().isEmpty()) throw new EditException("Nothing to arrange.");
            CoreStorage storage = CoreStorage.getInstance();
            int grid = storage.isGridSnapEnabled() ? Math.max(16, storage.getGridSnapSize()) : 0;
            return CoreLayout.arrange(graph, node -> ClientWebJson.cardSize(node), grid);
        }

        /**
         * Adds a machine for a recipe from {@code /api/recipes} at x, y, the way the in-game search does.
         * With node, port and side ("in" or "out") it is also wired to that slot. One undo removes both.
         */
        private static CoreHistory.Command add(CoreStoragePages.Page page, JsonObject edit) throws EditException {
            CoreModelGraph graph = page.graph;
            String recipeId = text(edit, "recipe");
            CoreModelRecipe.Searchable recipe = ClientSearch.Cache.getGlobalRecipes().stream().filter(sr -> sr.recipeId() != null && sr.recipeId().toString().equals(recipeId)).findFirst().orElseThrow(() -> new EditException("That recipe is not in the game's recipe list."));
            double x = finite(edit.get("x"));
            double y = finite(edit.get("y"));
            CoreModelNode source = edit.has("node") ? node(graph, text(edit, "node")) : null;
            Side side = source != null && "in".equals(text(edit, "side")) ? Side.INPUT : Side.OUTPUT;
            int port = source == null ? -1 : index(edit, "port", (side == Side.INPUT ? source.inputs : source.outputs).size());
            CoreModelNode node = ClientSearchDialog.Spawner.convertRecipeToNode(recipe.recipe());
            if (node == null) throw new EditException("The game could not turn this recipe into a machine.");
            node.posX = x;
            node.posY = y;
            ClientGuiActions.Provisioning.provision(node, page);
            graph.addNode(node);
            ClientWebIcons.Prewarmer.INSTANCE.enqueue(node);
            List<CoreModelGraph.ConnectionEdge> edges = new java.util.ArrayList<>();
            if (source != null) {
                CoreModelRecipe.Stack stack = (side == Side.INPUT ? source.inputs : source.outputs).get(port);
                int match = side == Side.INPUT ? ClientSearchDialog.Spawner.findMatchedOutputIndex(node, stack) : ClientSearchDialog.Spawner.findMatchedInputIndex(node, stack);
                if (match >= 0) {
                    CoreModelGraph.ConnectionEdge edge = side == Side.INPUT ? new CoreModelGraph.ConnectionEdge(node.id, match, source.id, port) : new CoreModelGraph.ConnectionEdge(source.id, port, node.id, match);
                    CoreModelNode from = graph.findNodeById(edge.fromNodeId());
                    CoreModelNode to = graph.findNodeById(edge.toNodeId());
                    ClientGuiWires.Single.bindJunctionStacks(from, to, edge.outputIndex(), edge.inputIndex());
                    ClientGuiWires.Single.alignAlternativeFluids(from, to, edge.outputIndex(), edge.inputIndex(), null, null);
                    graph.addConnection(edge);
                    edges.add(edge);
                }
            }
            return new CoreHistory.AddNodes(List.of(node), edges, "Add " + node.name);
        }

        private static CoreModelGraph.ConnectionEdge wire(CoreModelGraph graph, JsonObject edit) throws EditException {
            CoreModelNode from = node(graph, text(edit, "from"));
            CoreModelNode to = node(graph, text(edit, "to"));
            int out = index(edit, "out", from.outputs.size());
            int in = index(edit, "in", to.inputs.size());
            if (from == to) throw new EditException("A machine cannot be wired to itself.");
            return new CoreModelGraph.ConnectionEdge(from.id, out, to.id, in);
        }

        private static CoreModelGraph.ConnectionEdge findWire(CoreModelGraph graph, CoreModelGraph.ConnectionEdge wanted) {
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (edge.fromNodeId().equals(wanted.fromNodeId()) && edge.outputIndex() == wanted.outputIndex() && edge.toNodeId().equals(wanted.toNodeId()) && edge.inputIndex() == wanted.inputIndex()) { return edge; }
            }
            return null;
        }

        private static CoreModelNode node(CoreModelGraph graph, String id) throws EditException {
            CoreModelNode node = graph.findNodeById(id);
            if (node == null) throw new EditException("That machine is no longer on this page. Reload the page.");
            return node;
        }

        private static JsonElement field(JsonObject edit, String key, Predicate<JsonElement> valid) throws EditException {
            JsonElement value = edit.get(key);
            if (value == null || !valid.test(value)) throw new EditException("Missing '" + key + "'.");
            return value;
        }

        private static String text(JsonObject edit, String key) throws EditException { return field(edit, key, JsonElement::isJsonPrimitive).getAsString(); }

        private static int index(JsonObject edit, String key, int size) throws EditException {
            double value = finite(edit.get(key));
            if (value != Math.rint(value) || value < 0 || value >= size) throw new EditException("That slot does not exist.");
            return (int) value;
        }

        private static double finite(JsonElement value) throws EditException {
            try {
                double number = value.getAsDouble();
                if (Double.isFinite(number)) return number;
            } catch (RuntimeException ignored) {
                // falls through to the error below
            }
            throw new EditException("Expected a number.");
        }
    }

    /** Runs work on the game's main thread, or on this thread when there is no game (tests). */
    static final class GameThread {
        private GameThread() {}

        static <T> T call(Callable<T> work) throws Exception {
            Minecraft mc = gameOrNull();
            if (mc == null || mc.isSameThread()) return work.call();
            CompletableFuture<T> result = mc.submit(() -> {
                try { return work.call(); } catch (Exception e) { throw new WrappedException(e); }
            });
            try { return result.get(5, TimeUnit.SECONDS); } catch (ExecutionException e) {
                if (e.getCause() instanceof WrappedException wrapped) throw wrapped.inner;
                throw e;
            }
        }

        static Minecraft gameOrNull() {
            try {
                if (java.awt.GraphicsEnvironment.isHeadless()) return null;
                return Minecraft.getInstance();
            } catch (Throwable notInGame) { return null; }
        }

        private static final class WrappedException extends RuntimeException {
            private final Exception inner;

            WrappedException(Exception inner) {
                super(inner);
                this.inner = inner;
            }
        }
    }

    /** Sends live board updates to open web pages (Server-Sent Events). */
    public static final class SyncBus {
        public record SseClient(HttpExchange exchange, BlockingQueue<String> queue) {}
        private static final List<SseClient> clients = new CopyOnWriteArrayList<>();
        private static volatile Toggle active = Toggle.ON;
        /** When the board first changed since open web pages last heard of it; 0 when they are up to date. Game thread only. */
        private static long changedAt;
        private SyncBus() {}

        /** Tells open web pages that a page changed; they fetch it again. */
        public static void publishPageChanged(String pageId) { broadcast("board_updated", "{\"pageId\":" + new com.google.gson.JsonPrimitive(pageId) + ",\"timestamp\":" + System.currentTimeMillis() + "}"); }

        public static void publishCurrentBoard() {
            changedAt = 0;
            if (ClientWeb.INSTANCE.running == Toggle.OFF) return;
            CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
            ClientWebIcons.Prewarmer.INSTANCE.enqueue(active.graph);
            publishPageChanged(active.id);
        }

        /** Called on every change to the open board; open web pages hear of it at most about three times a second (see tick). */
        public static void boardChanged() { if (changedAt == 0) { changedAt = System.currentTimeMillis(); } }
        public static void tick() { if (changedAt != 0 && System.currentTimeMillis() - changedAt > 300) { publishCurrentBoard(); } }

        public static void handleSseConnection(HttpExchange exchange) throws IOException {
            active = Toggle.ON;
            Headers headers = exchange.getResponseHeaders();
            headers.set("Content-Type", "text/event-stream; charset=UTF-8");
            headers.set("Cache-Control", "no-cache, no-transform");
            headers.set("Connection", "keep-alive");
            headers.set("X-Accel-Buffering", "no");
            exchange.sendResponseHeaders(200, 0);
            OutputStream os = exchange.getResponseBody();
            SseClient client = new SseClient(exchange, new LinkedBlockingQueue<>(100));
            clients.add(client);
            os.write(("event: connected\ndata: {\"status\":\"connected\",\"timestamp\":" + System.currentTimeMillis() + "}\n\n").getBytes(StandardCharsets.UTF_8));
            os.flush();
            try {
                while (active == Toggle.ON) {
                    String msg = client.queue().poll(10, TimeUnit.SECONDS);
                    if ("__CLOSE__".equals(msg)) break;
                    os.write(or(msg, ": ping\n\n").getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
            } catch (IOException | InterruptedException ignored) {
            } finally {
                clients.remove(client);
                try { exchange.close(); } catch (Throwable ignored) {}
            }
        }

        public static void broadcast(String eventType, String data) {
            String msg = "event: " + eventType + "\ndata: " + data + "\n\n";
            for (SseClient client : clients) client.queue().offer(msg);
        }

        public static void reset() {
            active = Toggle.OFF;
            for (SseClient client : clients) {
                client.queue().offer("__CLOSE__");
                try { client.exchange().close(); } catch (Throwable ignored) {}
            }
            clients.clear();
            ClientWebIcons.Prewarmer.INSTANCE.clear();
            ClientWebIcons.Renderer.releaseSharedTarget();
        }
    }
}
