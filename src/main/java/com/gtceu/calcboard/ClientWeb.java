package com.gtceu.calcboard;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;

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
    public volatile boolean running = false;
    private ExecutorService executor;
    /** Needed for edits. Made new each time the server starts. */
    private volatile String editKey = "";

    static final String EDIT_KEY_HEADER = "X-Edit-Key";
    private static final int MAX_EDIT_BYTES = 64 * 1024;

    private ClientWeb() {}

    public synchronized void start() {
        int port = 8080;
        try {
            if (CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER != null && !CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get()) return;
        } catch (Throwable ignored) {}
        try {
            if (CalcBoard.Config.LOCAL_WEB_SERVER_PORT != null) port = CalcBoard.Config.LOCAL_WEB_SERVER_PORT.get();
        } catch (Throwable ignored) {}
        start(port);
    }

    public synchronized boolean start(int preferredPort) {
        if (running) return true;
        for (int p = preferredPort; p <= preferredPort + 9 && server == null; p++) {
            try {
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", p), 0);
                boundPort = p;
            } catch (IOException ignored) {}
        }
        if (server == null) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to bind local web server on ports {}-{}", preferredPort, preferredPort + 9);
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
            Map<String, String> params = queryParams(ex);
            sendIcon(ex, ClientWebIcons.DiskCache.INSTANCE.getOrRenderItemIconResult(params.get("id"), params.get("nbt")));
        }));
        server.createContext("/api/icon/fluid", get(ex -> {
            Map<String, String> params = queryParams(ex);
            sendIcon(ex, ClientWebIcons.DiskCache.INSTANCE.getOrRenderFluidIconResult(params.get("id"), parseTint(params.get("tint"))));
        }));
        server.createContext("/api/status", get(ClientWeb::serveStatus));
        server.createContext("/api/session", get(ex -> {
            JsonObject session = new JsonObject();
            session.addProperty("editKey", INSTANCE.editKey);
            sendJson(ex, 200, session);
        }));
        server.createContext("/api/recipes", get(ClientWeb::serveRecipes));
        server.createContext("/api/edit", ex -> {
            if (checkRequest(ex, "POST")) handleEdit(ex);
        });

        server.start();
        running = true;
        CalcBoard.LOGGER.info("[GTCalcBoard] Local Web Server started at http://127.0.0.1:{}/", boundPort);
        return true;
    }

    public synchronized void stop() {
        if (!running) return;
        running = false;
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
        CalcBoard.LOGGER.info("[GTCalcBoard] Local Web Server stopped.");
    }

    public String getUrl() {
        return "http://127.0.0.1:" + boundPort + "/";
    }

    private static HttpHandler get(HttpHandler handler) {
        return ex -> {
            if (checkRequest(ex, "GET")) handler.handle(ex);
        };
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
        String name = host.trim().toLowerCase(Locale.ROOT);
        if (name.startsWith("[")) {
            int end = name.indexOf(']');
            if (end < 0) return false;
            name = name.substring(0, end + 1);
        } else if (name.indexOf(':') >= 0) {
            name = name.substring(0, name.indexOf(':'));
        }
        return name.equals("127.0.0.1") || name.equals("localhost") || name.equals("[::1]");
    }

    /** Browsers name the page that sent a request. Only our own page may edit. */
    static boolean isOwnPage(String origin) {
        if (origin == null) return true;
        String lower = origin.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://")) return false;
        String host = lower.substring("http://".length());
        return !host.contains("/") && isLocalHost(host);
    }

    private static void sendError(HttpExchange exchange, int status, String message) throws IOException {
        byte[] msg = message.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=UTF-8");
        exchange.sendResponseHeaders(status, msg.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(msg);
        }
        exchange.close();
    }

    private static void sendResponse(HttpExchange exchange, int statusCode, String contentType, byte[] data) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        if (data == null || data.length == 0) {
            exchange.sendResponseHeaders(statusCode, -1);
            return;
        }
        exchange.sendResponseHeaders(statusCode, data.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(data);
        }
    }

    private static void sendJson(HttpExchange exchange, int status, JsonObject body) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        sendResponse(exchange, status, JSON, GSON.toJson(body).getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, String> queryParams(HttpExchange exchange) {
        String query = exchange.getRequestURI().getQuery();
        Map<String, String> map = new HashMap<>();
        if (query == null) return map;
        for (String pair : query.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                map.put(URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8));
            } else if (!pair.isEmpty()) {
                map.put(URLDecoder.decode(pair, StandardCharsets.UTF_8), "");
            }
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
        ResourceLocation location = name == null || name.contains("..") ? null : ResourceLocation.tryBuild(CalcBoard.MOD_ID, "web/" + name);
        if (location != null) {
            var resource = Minecraft.getInstance().getResourceManager().getResource(location);
            if (resource.isPresent()) {
                try (InputStream is = resource.get().open()) {
                    content = is.readAllBytes();
                } catch (IOException ignored) {}
            }
        }
        if (content == null) {
            sendResponse(exchange, 404, "text/plain; charset=UTF-8", "404 Not Found".getBytes(StandardCharsets.UTF_8));
            return;
        }
        String mime = name.endsWith(".html") ? "text/html; charset=UTF-8"
                : name.endsWith(".css") ? "text/css; charset=UTF-8"
                : name.endsWith(".js") ? "application/javascript; charset=UTF-8"
                : name.endsWith(".png") ? "image/png"
                : name.endsWith(".svg") ? "image/svg+xml"
                : name.endsWith(".json") ? JSON
                : "text/plain; charset=UTF-8";
        sendResponse(exchange, 200, mime, content);
    }

    private static void serveBoard(HttpExchange exchange) throws IOException {
        Map<String, String> params = queryParams(exchange);
        String pageId = params.get("pageId");
        CoreStorage bm = CoreStorage.getInstance();
        CoreStoragePages.Page found = pageId != null && !pageId.isEmpty() ? bm.pageManager.getPage(pageId).orElse(null)
                : "true".equals(params.get("live")) ? bm.pageManager.getActivePage() : null;
        String json;
        try {
            // Drawing a board moves cards in shared machine panels, so it must not race the game.
            json = found != null ? GameThread.call(() -> ClientWebJson.serialize(found)) : SyncBus.getCurrentSnapshotJson();
        } catch (Exception e) {
            sendError(exchange, 503, "The game is busy. Try again.");
            return;
        }
        sendResponse(exchange, 200, JSON, json.getBytes(StandardCharsets.UTF_8));
    }

    private static void servePages(HttpExchange exchange) throws IOException {
        CoreStorage bm = CoreStorage.getInstance();
        CoreStoragePages.Page active = bm.pageManager.getActivePage();
        String activeId = active != null ? active.id : "default";

        JsonArray pages = new JsonArray();
        for (CoreStoragePages.Page p : bm.pageManager.getPages()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", p.id);
            o.addProperty("title", p.name);
            o.addProperty("folder", p.folderPath);
            o.addProperty("nodeCount", p.graph.getNodes().size());
            o.addProperty("isActive", p.id.equals(activeId));
            o.addProperty("isPinned", p.isPinned);
            o.addProperty("isModule", p.isModuleSubPage());
            pages.add(o);
        }
        JsonObject answer = new JsonObject();
        answer.addProperty("activePageId", activeId);
        answer.add("pages", pages);
        sendResponse(exchange, 200, JSON, GSON.toJson(answer).getBytes(StandardCharsets.UTF_8));
    }

    private static void serveStatus(HttpExchange exchange) throws IOException {
        JsonObject status = new JsonObject();
        status.addProperty("status", "online");
        status.addProperty("serverPort", INSTANCE.boundPort);
        status.addProperty("serverUrl", INSTANCE.getUrl());
        status.addProperty("activeClients", SyncBus.clients.size());
        status.addProperty("timestamp", System.currentTimeMillis());

        CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
        status.addProperty("activePageId", active != null ? active.id : "default");
        status.addProperty("activePageTitle", active != null ? active.name : "Untitled Page");

        JsonArray pages = new JsonArray();
        for (CoreStoragePages.Page p : CoreStorage.getInstance().pageManager.getPages()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", p.id);
            o.addProperty("title", p.name);
            o.addProperty("nodeCount", p.graph.getNodes().size());
            pages.add(o);
        }
        status.add("pages", pages);
        sendResponse(exchange, 200, JSON, GSON.toJson(status).getBytes(StandardCharsets.UTF_8));
    }

    static final int MAX_RECIPE_RESULTS = 50;

    /**
     * Recipe search for the web board: ?q=text, and optionally page, node, port and side ("in" or "out")
     * for the slot a wire was dragged from, which puts the recipes that make or use its item first.
     */
    private static void serveRecipes(HttpExchange exchange) throws IOException {
        Map<String, String> params = queryParams(exchange);
        ClientSearchDialog.ContextualWireTarget context;
        try {
            context = GameThread.call(() -> searchContext(params));
        } catch (Exception e) {
            sendError(exchange, 503, "The game is busy. Try again.");
            return;
        }
        List<CoreModelRecipe.Searchable> found = new ClientSearch.Query()
                .computeSearchResults(params.getOrDefault("q", ""), context, false, null).recipes();
        JsonArray recipes = new JsonArray();
        for (CoreModelRecipe.Searchable sr : found) {
            if (sr.recipeId() == null) continue;
            JsonObject o = new JsonObject();
            o.addProperty("id", sr.recipeId().toString());
            o.addProperty("name", sr.displayName());
            o.addProperty("machine", sr.categoryName().isEmpty() ? sr.categoryId() : sr.categoryName());
            o.addProperty("supported", sr.isSupported());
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
        boolean fromInput = "in".equals(params.get("side"));
        List<CoreModelRecipe.Stack> stacks = fromInput ? node.inputs : node.outputs;
        int port;
        try {
            port = Integer.parseInt(params.getOrDefault("port", ""));
        } catch (NumberFormatException e) {
            return null;
        }
        if (port < 0 || port >= stacks.size()) return null;
        return new ClientSearchDialog.ContextualWireTarget(node, port, fromInput, stacks.get(port), 0, 0, false);
    }

    /** Up to six different ids, each marked fluid or item so the page asks for the right icon. */
    private static JsonArray stackIcons(ResourceLocation[] ids) {
        JsonArray list = new JsonArray();
        if (ids == null) return list;
        Set<ResourceLocation> seen = new LinkedHashSet<>();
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
        if (result.isPlaceholder()) {
            headers.set("X-Icon-Placeholder", "true");
            headers.set("Cache-Control", "no-cache");
        } else {
            headers.set("Cache-Control", "public, max-age=86400, immutable");
        }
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
        try {
            return (int) Long.parseLong(clean, radix);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * Applies one edit from the web board: {"page": id, "action": ...}. See {@link Edits}.
     * Answers {"ok": true, "message": ..., "board": ...} or {"ok": false, "message": ...}.
     */
    private static void handleEdit(HttpExchange exchange) throws IOException {
        Headers headers = exchange.getRequestHeaders();
        if (!isOwnPage(headers.getFirst("Origin"))) {
            sendError(exchange, 403, "Forbidden");
            return;
        }
        String given = headers.getFirst(EDIT_KEY_HEADER);
        String expected = INSTANCE.editKey;
        if (given == null || expected.isEmpty()
                || !MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8))) {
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
            sendJson(exchange, 400, editAnswer(false, "That edit could not be read."));
            return;
        }

        JsonObject answer;
        try {
            answer = GameThread.call(() -> applyEdit(edit));
        } catch (Exception e) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Web edit failed", e);
            sendJson(exchange, 500, editAnswer(false, "The game could not make this change. See the game log."));
            return;
        }
        sendJson(exchange, answer.get("ok").getAsBoolean() ? 200 : 400, answer);
    }

    private static JsonObject applyEdit(JsonObject edit) {
        String pageId = edit.has("page") && edit.get("page").isJsonPrimitive() ? edit.get("page").getAsString() : "";
        CoreStoragePages.Page page = CoreStorage.getInstance().pageManager.getPage(pageId).orElse(null);
        if (page == null) return editAnswer(false, "That page no longer exists. Reload the page.");
        String message;
        try {
            message = Edits.apply(page, edit);
        } catch (Edits.EditException e) {
            return editAnswer(false, e.getMessage());
        }
        // Show the change on the in-game board if it is open, save, and tell other open web pages.
        try {
            Minecraft mc = GameThread.gameOrNull();
            if (mc != null && mc.screen instanceof ClientGuiScreen screen && screen.getGraph() == page.graph) {
                screen.rebuildWidgets();
                screen.markSummaryDirty();
            }
        } catch (Throwable e) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Could not refresh the board screen after a web edit", e);
        }
        CoreStorage.getInstance().saveForCurrentContext();
        SyncBus.publishPageChanged(page.id);

        JsonObject answer = editAnswer(true, message);
        answer.add("board", ClientWebJson.serializeToJson(page.graph, page.id, page.name, page.panX, page.panY, page.zoom));
        return answer;
    }

    private static JsonObject editAnswer(boolean ok, String message) {
        JsonObject answer = new JsonObject();
        answer.addProperty("ok", ok);
        answer.addProperty("message", message);
        return answer;
    }

    /**
     * Applies one edit sent by the web board to a page, and records it in that page's undo history,
     * which the in-game board shares. Must run on the game's main thread.
     */
    public static final class Edits {

        /** A request the board cannot carry out. The message is shown in the browser. */
        public static final class EditException extends Exception {
            public EditException(String message) {
                super(message);
            }
        }

        /** Machine counts above this are almost certainly typos. */
        static final double MAX_MACHINE_COUNT = 1_000_000;

        private Edits() {}

        /** Returns what was done, for example "Move 2 components". */
        public static String apply(CoreStoragePages.Page page, JsonObject edit) throws EditException {
            CoreModelGraph graph = page.graph;
            CoreHistory history = page.historyManager;
            String action = text(edit, "action");
            if (action.equals("undo") || action.equals("redo")) {
                boolean undo = action.equals("undo");
                CoreHistory.Command done = undo ? history.undo(graph) : history.redo(graph);
                if (done == null) throw new EditException("Nothing to " + action + ".");
                return (undo ? "Undo: " : "Redo: ") + done.getDescription();
            }
            CoreHistory.Command command = switch (action) {
                case "move" -> move(graph, edit);
                case "connect" -> connect(graph, edit);
                case "disconnect" -> disconnect(graph, edit);
                case "delete" -> delete(graph, edit);
                case "count" -> setCount(graph, edit);
                case "arrange" -> arrange(graph);
                case "add" -> add(page, edit);
                default -> throw new EditException("Unknown action: " + action);
            };
            history.record(command);
            return command.getDescription();
        }

        private static CoreHistory.Command move(CoreModelGraph graph, JsonObject edit) throws EditException {
            Map<String, double[]> deltas = new HashMap<>();
            for (Map.Entry<String, JsonElement> entry : field(edit, "nodes", JsonElement::isJsonObject).getAsJsonObject().entrySet()) {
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
            return new CoreHistoryCommands.MoveComponents(deltas);
        }

        private static CoreHistory.Command connect(CoreModelGraph graph, JsonObject edit) throws EditException {
            CoreModelGraph.ConnectionEdge wanted = wire(graph, edit);
            if (findWire(graph, wanted) != null) throw new EditException("These slots are already wired.");
            CoreModelNode from = graph.findNodeById(wanted.fromNodeId());
            CoreModelNode to = graph.findNodeById(wanted.toNodeId());
            ClientGuiWires.Single.bindRerouteStacks(from, to, wanted.outputIndex(), wanted.inputIndex());
            ClientGuiWires.Single.alignAlternativeFluids(from, to, wanted.outputIndex(), wanted.inputIndex(), null, null);
            graph.addConnection(wanted);
            return new CoreHistoryCommands.ConnectWire(wanted);
        }

        private static CoreHistory.Command disconnect(CoreModelGraph graph, JsonObject edit) throws EditException {
            CoreModelGraph.ConnectionEdge existing = findWire(graph, wire(graph, edit));
            if (existing == null) throw new EditException("There is no such wire.");
            graph.removeConnection(existing);
            return new CoreHistoryCommands.DisconnectWire(existing);
        }

        private static CoreHistory.Command delete(CoreModelGraph graph, JsonObject edit) throws EditException {
            Set<String> ids = new LinkedHashSet<>();
            for (JsonElement id : field(edit, "nodes", JsonElement::isJsonArray).getAsJsonArray()) {
                ids.add(node(graph, id.isJsonPrimitive() ? id.getAsString() : "").id);
            }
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
            return CoreHistoryCommands.ModifyProperty.machineCount(node.id, old, count);
        }

        private static CoreHistory.Command arrange(CoreModelGraph graph) throws EditException {
            if (graph.getNodes().isEmpty()) throw new EditException("Nothing to arrange.");
            CoreStorage storage = CoreStorage.getInstance();
            int grid = storage.isGridSnapEnabled() ? Math.max(16, storage.getGridSnapSize()) : 0;
            return CoreLayout.arrange(graph, node -> ClientWebJson.cardSize(node, graph), grid);
        }

        /**
         * Adds a machine for a recipe from {@code /api/recipes} at x, y, the way the in-game search does.
         * With node, port and side ("in" or "out") it is also wired to that slot. One undo removes both.
         */
        private static CoreHistory.Command add(CoreStoragePages.Page page, JsonObject edit) throws EditException {
            CoreModelGraph graph = page.graph;
            String recipeId = text(edit, "recipe");
            CoreModelRecipe.Searchable recipe = ClientSearch.Cache.getGlobalRecipes().stream()
                    .filter(sr -> sr.recipeId() != null && sr.recipeId().toString().equals(recipeId))
                    .findFirst().orElseThrow(() -> new EditException("That recipe is not in the game's recipe list."));
            double x = finite(edit.get("x"));
            double y = finite(edit.get("y"));
            CoreModelNode source = edit.has("node") ? node(graph, text(edit, "node")) : null;
            boolean fromInput = source != null && "in".equals(text(edit, "side"));
            int port = source == null ? -1 : index(edit, "port", (fromInput ? source.inputs : source.outputs).size());

            CoreModelNode node = ClientSearchDialog.Spawner.convertRecipeToNode(recipe.recipe());
            if (node == null) throw new EditException("The game could not turn this recipe into a machine.");
            node.posX = x;
            node.posY = y;
            ClientGuiActions.Provisioning.provision(node, page);
            graph.addNode(node);
            ClientWebIcons.Prewarmer.INSTANCE.enqueue(node);

            List<CoreModelGraph.ConnectionEdge> edges = new java.util.ArrayList<>();
            if (source != null) {
                CoreModelRecipe.Stack stack = (fromInput ? source.inputs : source.outputs).get(port);
                int match = fromInput ? ClientSearchDialog.Spawner.findMatchedOutputIndex(node, stack)
                        : ClientSearchDialog.Spawner.findMatchedInputIndex(node, stack);
                if (match >= 0) {
                    CoreModelGraph.ConnectionEdge edge = fromInput
                            ? new CoreModelGraph.ConnectionEdge(node.id, match, source.id, port)
                            : new CoreModelGraph.ConnectionEdge(source.id, port, node.id, match);
                    CoreModelNode from = graph.findNodeById(edge.fromNodeId());
                    CoreModelNode to = graph.findNodeById(edge.toNodeId());
                    ClientGuiWires.Single.bindRerouteStacks(from, to, edge.outputIndex(), edge.inputIndex());
                    ClientGuiWires.Single.alignAlternativeFluids(from, to, edge.outputIndex(), edge.inputIndex(), null, null);
                    graph.addConnection(edge);
                    edges.add(edge);
                }
            }
            return new CoreHistoryCommands.AddNodes(List.of(node), edges, "Add " + node.name);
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
                if (edge.fromNodeId().equals(wanted.fromNodeId()) && edge.outputIndex() == wanted.outputIndex()
                        && edge.toNodeId().equals(wanted.toNodeId()) && edge.inputIndex() == wanted.inputIndex()) {
                    return edge;
                }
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

        private static String text(JsonObject edit, String key) throws EditException {
            return field(edit, key, JsonElement::isJsonPrimitive).getAsString();
        }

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

    /**
     * Runs web server work on the game's main thread, where boards may be read and changed safely.
     * Without a running game (in tests) the work runs on the calling thread.
     */
    static final class GameThread {

        private GameThread() {}

        static <T> T call(Callable<T> work) throws Exception {
            Minecraft mc = gameOrNull();
            if (mc == null || mc.isSameThread()) return work.call();
            CompletableFuture<T> result = mc.submit(() -> {
                try {
                    return work.call();
                } catch (Exception e) {
                    throw new WrappedException(e);
                }
            });
            try {
                return result.get(5, TimeUnit.SECONDS);
            } catch (ExecutionException e) {
                if (e.getCause() instanceof WrappedException wrapped) throw wrapped.inner;
                throw e;
            }
        }

        static Minecraft gameOrNull() {
            try {
                if (java.awt.GraphicsEnvironment.isHeadless()) return null;
                return Minecraft.getInstance();
            } catch (Throwable notInGame) {
                return null;
            }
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

        private static final AtomicReference<String> currentSnapshot = new AtomicReference<>("{}");
        private static final List<SseClient> clients = new CopyOnWriteArrayList<>();
        private static volatile boolean active = true;

        private SyncBus() {}

        public static void publishSnapshot(CoreModelGraph graph, String pageId, String pageTitle, double panX, double panY, double zoom) {
            currentSnapshot.set(ClientWebJson.serialize(graph, pageId, pageTitle, panX, panY, zoom));
            ClientWebIcons.Prewarmer.INSTANCE.enqueue(graph);
            broadcastPageUpdated(pageId != null ? pageId : "default");
        }

        /** Tells open web pages that a page changed. The active page's stored copy is refreshed too. */
        public static void publishPageChanged(String pageId) {
            CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
            if (active != null && active.id.equals(pageId)) {
                publishCurrentBoard();
            } else {
                broadcastPageUpdated(pageId != null ? pageId : "");
            }
        }

        private static void broadcastPageUpdated(String pageId) {
            broadcast("board_updated", "{\"pageId\":" + new com.google.gson.JsonPrimitive(pageId) + ",\"timestamp\":" + System.currentTimeMillis() + "}");
        }

        public static void publishCurrentBoard() {
            if (!ClientWeb.INSTANCE.running) return;

            CoreStoragePages.Page active = CoreStorage.getInstance().pageManager.getActivePage();
            try {
                Minecraft mc = GameThread.gameOrNull();
                if (mc != null && mc.screen instanceof ClientGuiScreen bs) {
                    publishSnapshot(bs.getGraph(), active != null ? active.id : "default",
                            active != null ? active.name : "Untitled Page", bs.panX, bs.panY, bs.zoom);
                    return;
                }
            } catch (Throwable ignored) {}

            if (active != null) {
                publishSnapshot(active.graph, active.id, active.name, active.panX, active.panY, active.zoom);
            } else {
                publishSnapshot(new CoreModelGraph(), "default", "Untitled Page", 40.0, 40.0, 1.0);
            }
        }

        public static String getCurrentSnapshotJson() {
            String json = currentSnapshot.get();
            if (!"{}".equals(json)) return json;
            try {
                Minecraft mc = GameThread.gameOrNull();
                if (mc != null && !mc.isSameThread()) {
                    mc.submit(SyncBus::publishCurrentBoard).get(500, TimeUnit.MILLISECONDS);
                    return currentSnapshot.get();
                }
            } catch (Throwable ignored) {}
            publishCurrentBoard();
            return currentSnapshot.get();
        }

        public static void handleSseConnection(HttpExchange exchange) throws IOException {
            active = true;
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
                while (active) {
                    String msg = client.queue().poll(10, TimeUnit.SECONDS);
                    if ("__CLOSE__".equals(msg)) break;
                    os.write((msg != null ? msg : ": ping\n\n").getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
            } catch (IOException | InterruptedException ignored) {
            } finally {
                clients.remove(client);
                try {
                    exchange.close();
                } catch (Throwable ignored) {}
            }
        }

        public static void broadcast(String eventType, String data) {
            String msg = "event: " + eventType + "\ndata: " + data + "\n\n";
            for (SseClient client : clients) client.queue().offer(msg);
        }

        public static void reset() {
            active = false;
            for (SseClient client : clients) {
                client.queue().offer("__CLOSE__");
                try {
                    client.exchange().close();
                } catch (Throwable ignored) {}
            }
            clients.clear();
            currentSnapshot.set("{}");
            ClientWebIcons.Prewarmer.INSTANCE.clear();
            ClientWebIcons.Renderer.releaseSharedTarget();
        }
    }
}
