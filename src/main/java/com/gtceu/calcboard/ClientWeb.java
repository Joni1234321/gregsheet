package com.gtceu.calcboard;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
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

/**
 * Lightweight embedded HTTP server daemon running on local loopback (127.0.0.1)
 * providing REST and SSE APIs for the board web dashboard.
 * <p>
 * Only this PC can connect. Requests must name 127.0.0.1 or localhost as their host, which stops other
 * websites reaching it through DNS tricks, and no website but our own page may read the answers.
 * Edits also need the key from {@code /api/session}, which only our own page can read.
 */
public final class ClientWeb {

    private static final ClientWeb INSTANCE = new ClientWeb();
    private static final Gson GSON = new Gson();

    private HttpServer server;
    private int boundPort = 0;
    private volatile boolean running = false;
    private ExecutorService executor;
    /** Needed for edits. Made new each time the server starts. */
    private volatile String editKey = "";

    static final String EDIT_KEY_HEADER = "X-Edit-Key";
    private static final int MAX_EDIT_BYTES = 64 * 1024;

    private ClientWeb() {}

    public static ClientWeb getInstance() {
        return INSTANCE;
    }

    public synchronized void start() {
        try {
            if (CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER != null && !CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.get()) {
                return;
            }
        } catch (Throwable ignored) {}

        int defaultPort = 8080;
        try {
            if (CalcBoard.Config.LOCAL_WEB_SERVER_PORT != null) {
                defaultPort = CalcBoard.Config.LOCAL_WEB_SERVER_PORT.get();
            }
        } catch (Throwable ignored) {}
        start(defaultPort);
    }

    public synchronized boolean start(int preferredPort) {
        if (running) return true;

        HttpServer createdServer = null;
        int portToUse = preferredPort;

        for (int p = preferredPort; p <= preferredPort + 9; p++) {
            try {
                createdServer = HttpServer.create(new InetSocketAddress("127.0.0.1", p), 0);
                portToUse = p;
                break;
            } catch (IOException e) {
            }
        }

        if (createdServer == null) {
            CalcBoard.LOGGER.warn("[GTCalcBoard] Failed to bind local web server on ports {}-{}", preferredPort, preferredPort + 9);
            return false;
        }

        this.server = createdServer;
        this.boundPort = portToUse;

        this.executor = Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "GTCalcBoard-WebDaemon");
            thread.setDaemon(true);
            return thread;
        });
        this.server.setExecutor(this.executor);

        byte[] keyBytes = new byte[24];
        new SecureRandom().nextBytes(keyBytes);
        this.editKey = HexFormat.of().formatHex(keyBytes);

        registerHandlers(this.server);

        this.server.start();
        this.running = true;
        CalcBoard.LOGGER.info("[GTCalcBoard] Local Web Server started at http://127.0.0.1:{}/", boundPort);
        return true;
    }

    public synchronized void stop() {
        if (!running) return;
        this.running = false;

        SyncBus.reset();

        if (this.server != null) {
            this.server.stop(0);
            this.server = null;
        }

        if (this.executor != null) {
            this.executor.shutdownNow();
            this.executor = null;
        }

        this.boundPort = 0;
        CalcBoard.LOGGER.info("[GTCalcBoard] Local Web Server stopped.");
    }

    public boolean isRunning() {
        return running;
    }

    public int getPort() {
        return boundPort;
    }

    public String getUrl() {
        return "http://127.0.0.1:" + boundPort + "/";
    }

    private void registerHandlers(HttpServer target) {
        target.createContext("/", new StaticAssetHandler());
        target.createContext("/assets", new StaticAssetHandler());
        target.createContext("/api/board", new BoardApiHandler());
        target.createContext("/api/pages", new PagesApiHandler());
        target.createContext("/api/events", new EventStreamHandler());
        target.createContext("/api/icon/item", new ItemIconHandler());
        target.createContext("/api/icon/fluid", new FluidIconHandler());
        target.createContext("/api/status", new StatusApiHandler());
        target.createContext("/api/session", new SessionApiHandler());
        target.createContext("/api/edit", new EditApiHandler());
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
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", contentType);
        if (data == null || data.length == 0) {
            exchange.sendResponseHeaders(statusCode, -1);
            return;
        }
        exchange.sendResponseHeaders(statusCode, data.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(data);
        }
    }

    private static Map<String, String> parseQueryParams(String query) {
        Map<String, String> map = new HashMap<>();
        if (query == null || query.isEmpty()) return map;

        String[] pairs = query.split("&");
        for (String pair : pairs) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String key = java.net.URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String val = java.net.URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                map.put(key, val);
            } else if (!pair.isEmpty()) {
                map.put(java.net.URLDecoder.decode(pair, StandardCharsets.UTF_8), "");
            }
        }
        return map;
    }

    private static final class StaticAssetHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!checkRequest(exchange, "GET")) return;

            String path = exchange.getRequestURI().getPath();
            String resourceName = resolveResourceName(path);
            if (resourceName == null || resourceName.contains("..")) {
                send404(exchange);
                return;
            }

            byte[] content = loadClasspathResource("/assets/gtcalcboard/web/" + resourceName);
            if (content == null) {
                send404(exchange);
                return;
            }

            String mimeType = determineMimeType(resourceName);
            sendResponse(exchange, 200, mimeType, content);
        }

        private String resolveResourceName(String path) {
            if (path == null || path.equals("/") || path.equals("/index.html")) {
                return "index.html";
            }
            if (path.startsWith("/assets/")) {
                return path.substring("/assets/".length());
            }
            if (path.startsWith("/")) {
                return path.substring(1);
            }
            return null;
        }

        private byte[] loadClasspathResource(String classpath) {
            try (InputStream is = ClientWeb.class.getResourceAsStream(classpath)) {
                if (is == null) return null;
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) != -1) {
                    baos.write(buf, 0, n);
                }
                return baos.toByteArray();
            } catch (IOException e) {
                return null;
            }
        }

        private String determineMimeType(String name) {
            if (name.endsWith(".html")) return "text/html; charset=UTF-8";
            if (name.endsWith(".css")) return "text/css; charset=UTF-8";
            if (name.endsWith(".js")) return "application/javascript; charset=UTF-8";
            if (name.endsWith(".png")) return "image/png";
            if (name.endsWith(".svg")) return "image/svg+xml";
            if (name.endsWith(".json")) return "application/json; charset=UTF-8";
            return "text/plain; charset=UTF-8";
        }

        private void send404(HttpExchange exchange) throws IOException {
            byte[] msg = "404 Not Found".getBytes(StandardCharsets.UTF_8);
            sendResponse(exchange, 404, "text/plain; charset=UTF-8", msg);
        }
    }

    private static final class BoardApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!checkRequest(exchange, "GET")) return;

            Map<String, String> params = parseQueryParams(exchange.getRequestURI().getQuery());
            String pageId = params.get("pageId");

            ApiStorage bm = ApiStorage.getInstance();
            ApiStoragePages.Page page = null;
            if (pageId != null && !pageId.isEmpty()) {
                page = bm.getPage(pageId).orElse(null);
            } else if ("true".equals(params.get("live"))) {
                page = bm.getActivePage();
            }
            ApiStoragePages.Page found = page;
            String json;
            try {
                // Drawing a board moves cards in shared machine panels, so it must not race the game.
                json = found != null ? GameThread.call(() -> ClientWebJson.serialize(found)) : SyncBus.getCurrentSnapshotJson();
            } catch (Exception e) {
                sendError(exchange, 503, "The game is busy. Try again.");
                return;
            }

            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            sendResponse(exchange, 200, "application/json; charset=UTF-8", bytes);
        }
    }

    private static final class PagesApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!checkRequest(exchange, "GET")) return;

            ApiStorage bm = ApiStorage.getInstance();
            ApiStoragePages.Page active = bm.getActivePage();
            String activeId = active != null ? active.getId() : "default";

            JsonArray pages = new JsonArray();
            for (ApiStoragePages.Page p : bm.getPages()) {
                JsonObject pageObj = new JsonObject();
                pageObj.addProperty("id", p.getId());
                pageObj.addProperty("title", p.getName());
                pageObj.addProperty("folder", p.getFolderPath());
                pageObj.addProperty("nodeCount", p.getGraph().getNodes().size());
                pageObj.addProperty("isActive", p.getId().equals(activeId));
                pageObj.addProperty("isPinned", p.isPinned());
                pageObj.addProperty("isModule", p.isModuleSubPage());
                pages.add(pageObj);
            }

            JsonObject responseObj = new JsonObject();
            responseObj.addProperty("activePageId", activeId);
            responseObj.add("pages", pages);

            byte[] bytes = GSON.toJson(responseObj).getBytes(StandardCharsets.UTF_8);
            sendResponse(exchange, 200, "application/json; charset=UTF-8", bytes);
        }
    }

    private static final class EventStreamHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!checkRequest(exchange, "GET")) return;
            SyncBus.handleSseConnection(exchange);
        }
    }

    private static final class ItemIconHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!checkRequest(exchange, "GET")) return;

            Map<String, String> params = parseQueryParams(exchange.getRequestURI().getQuery());
            String itemId = params.get("id");
            String nbt = params.get("nbt");

            ClientWebIcons.DiskCache.IconResult result = ClientWebIcons.DiskCache.getInstance().getOrRenderItemIconResult(itemId, nbt);
            if (result.isPlaceholder()) {
                exchange.getResponseHeaders().set("X-Icon-Placeholder", "true");
                exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            } else {
                exchange.getResponseHeaders().set("Cache-Control", "public, max-age=86400, immutable");
            }
            sendResponse(exchange, 200, "image/png", result.data());
        }
    }

    private static final class FluidIconHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!checkRequest(exchange, "GET")) return;

            Map<String, String> params = parseQueryParams(exchange.getRequestURI().getQuery());
            String fluidId = params.get("id");
            Integer tint = parseTintParam(params.get("tint"));

            ClientWebIcons.DiskCache.IconResult result = ClientWebIcons.DiskCache.getInstance().getOrRenderFluidIconResult(fluidId, tint);
            if (result.isPlaceholder()) {
                exchange.getResponseHeaders().set("X-Icon-Placeholder", "true");
                exchange.getResponseHeaders().set("Cache-Control", "no-cache");
            } else {
                exchange.getResponseHeaders().set("Cache-Control", "public, max-age=86400, immutable");
            }
            sendResponse(exchange, 200, "image/png", result.data());
        }

        private static Integer parseTintParam(String raw) {
            if (raw == null || raw.isBlank()) return null;
            try {
                String clean = raw.trim();
                if (clean.startsWith("#")) {
                    clean = clean.substring(1);
                    return (int) Long.parseLong(clean, 16);
                }
                if (clean.startsWith("0x") || clean.startsWith("0X")) {
                    clean = clean.substring(2);
                    return (int) Long.parseLong(clean, 16);
                }
                return (int) Long.parseLong(clean);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }

    private static final class StatusApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!checkRequest(exchange, "GET")) return;

            JsonObject status = new JsonObject();
            status.addProperty("status", "online");
            status.addProperty("serverPort", INSTANCE.getPort());
            status.addProperty("serverUrl", INSTANCE.getUrl());
            status.addProperty("activeClients", SyncBus.getActiveClientCount());
            status.addProperty("timestamp", System.currentTimeMillis());

            ApiStoragePages.Page active = ApiStorage.getInstance().getActivePage();
            status.addProperty("activePageId", active != null ? active.getId() : "default");
            status.addProperty("activePageTitle", active != null ? active.getName() : "Untitled Page");

            JsonArray pagesArray = new JsonArray();
            for (ApiStoragePages.Page p : ApiStorage.getInstance().getPages()) {
                JsonObject pageObj = new JsonObject();
                pageObj.addProperty("id", p.getId());
                pageObj.addProperty("title", p.getName());
                pageObj.addProperty("nodeCount", p.getGraph().getNodes().size());
                pagesArray.add(pageObj);
            }
            status.add("pages", pagesArray);

            byte[] bytes = GSON.toJson(status).getBytes(StandardCharsets.UTF_8);
            sendResponse(exchange, 200, "application/json; charset=UTF-8", bytes);
        }
    }

    private static final class SessionApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!checkRequest(exchange, "GET")) return;
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            JsonObject session = new JsonObject();
            session.addProperty("editKey", INSTANCE.editKey);
            sendResponse(exchange, 200, "application/json; charset=UTF-8", GSON.toJson(session).getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * Applies one edit from the web board: {"page": id, "action": ...}. See {@link Edits}.
     * Answers {"ok": true, "message": ..., "board": ...} or {"ok": false, "message": ...}.
     */
    private static final class EditApiHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!checkRequest(exchange, "POST")) return;
            Headers headers = exchange.getRequestHeaders();
            if (!isOwnPage(headers.getFirst("Origin"))) {
                sendError(exchange, 403, "Forbidden");
                return;
            }
            if (!keyMatches(headers.getFirst(EDIT_KEY_HEADER))) {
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
                sendJson(exchange, 400, failure("That edit could not be read."));
                return;
            }

            JsonObject answer;
            try {
                answer = GameThread.call(() -> applyOnGameThread(edit));
            } catch (Exception e) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] Web edit failed", e);
                sendJson(exchange, 500, failure("The game could not make this change. See the game log."));
                return;
            }
            sendJson(exchange, answer.get("ok").getAsBoolean() ? 200 : 400, answer);
        }

        private static boolean keyMatches(String given) {
            String expected = INSTANCE.editKey;
            if (given == null || expected.isEmpty()) return false;
            return MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8));
        }

        private static JsonObject applyOnGameThread(JsonObject edit) {
            String pageId = edit.has("page") && edit.get("page").isJsonPrimitive() ? edit.get("page").getAsString() : "";
            ApiStoragePages.Page page = ApiStorage.getInstance().getPage(pageId).orElse(null);
            if (page == null) return failure("That page no longer exists. Reload the page.");
            String message;
            try {
                message = Edits.apply(page, edit);
            } catch (Edits.EditException e) {
                return failure(e.getMessage());
            }
            afterEdit(page);
            JsonObject answer = new JsonObject();
            answer.addProperty("ok", true);
            answer.addProperty("message", message);
            answer.add("board", ClientWebJson.serializeToJson(page.getGraph(), page.getId(), page.getName(), page.getPanX(), page.getPanY(), page.getZoom()));
            return answer;
        }

        /** Shows the change on the in-game board if it is open, saves, and tells other open web pages. */
        private static void afterEdit(ApiStoragePages.Page page) {
            try {
                net.minecraft.client.Minecraft mc = GameThread.gameOrNull();
                if (mc != null && mc.screen instanceof com.gtceu.calcboard.ClientGuiScreen screen && screen.getGraph() == page.getGraph()) {
                    screen.rebuildWidgets();
                    screen.markSummaryDirty();
                }
            } catch (Throwable e) {
                CalcBoard.LOGGER.warn("[GTCalcBoard] Could not refresh the board screen after a web edit", e);
            }
            ApiStorage.getInstance().saveForCurrentContext();
            SyncBus.publishPageChanged(page.getId());
        }

        private static JsonObject failure(String message) {
            JsonObject answer = new JsonObject();
            answer.addProperty("ok", false);
            answer.addProperty("message", message);
            return answer;
        }

        private static void sendJson(HttpExchange exchange, int status, JsonObject body) throws IOException {
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            sendResponse(exchange, status, "application/json; charset=UTF-8", GSON.toJson(body).getBytes(StandardCharsets.UTF_8));
        }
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
        public static String apply(ApiStoragePages.Page page, JsonObject edit) throws EditException {
            ApiModelGraph graph = page.getGraph();
            ApiHistory history = page.getHistoryManager();
            String action = text(edit, "action");
            switch (action) {
                case "move" -> {
                    return record(history, move(graph, edit));
                }
                case "connect" -> {
                    return record(history, connect(graph, edit));
                }
                case "disconnect" -> {
                    return record(history, disconnect(graph, edit));
                }
                case "delete" -> {
                    return record(history, delete(graph, edit));
                }
                case "count" -> {
                    return record(history, setCount(graph, edit));
                }
                case "undo" -> {
                    ApiHistory.Command done = history.undo(graph);
                    if (done == null) throw new EditException("Nothing to undo.");
                    return "Undo: " + done.getDescription();
                }
                case "redo" -> {
                    ApiHistory.Command done = history.redo(graph);
                    if (done == null) throw new EditException("Nothing to redo.");
                    return "Redo: " + done.getDescription();
                }
                default -> throw new EditException("Unknown action: " + action);
            }
        }

        private static String record(ApiHistory history, ApiHistory.Command command) {
            history.record(command);
            return command.getDescription();
        }

        private static ApiHistory.Command move(ApiModelGraph graph, JsonObject edit) throws EditException {
            Map<String, double[]> deltas = new HashMap<>();
            for (Map.Entry<String, JsonElement> entry : object(edit, "nodes").entrySet()) {
                ApiModelNode node = node(graph, entry.getKey());
                JsonArray xy = entry.getValue().isJsonArray() ? entry.getValue().getAsJsonArray() : null;
                if (xy == null || xy.size() != 2) throw new EditException("A move needs [x, y] for each machine.");
                double dx = finite(xy.get(0));
                double dy = finite(xy.get(1));
                if (dx != 0 || dy != 0) deltas.put(node.getId(), new double[]{dx, dy});
            }
            if (deltas.isEmpty()) throw new EditException("Nothing moved.");
            for (Map.Entry<String, double[]> entry : deltas.entrySet()) {
                ApiModelNode node = graph.findNodeById(entry.getKey());
                node.setPosX(node.getPosX() + entry.getValue()[0]);
                node.setPosY(node.getPosY() + entry.getValue()[1]);
            }
            return new ApiHistoryCommands.MoveComponents(deltas);
        }

        private static ApiHistory.Command connect(ApiModelGraph graph, JsonObject edit) throws EditException {
            ApiModelGraph.ConnectionEdge wanted = wire(graph, edit);
            if (findWire(graph, wanted) != null) throw new EditException("These slots are already wired.");
            ApiModelNode from = graph.findNodeById(wanted.fromNodeId());
            ApiModelNode to = graph.findNodeById(wanted.toNodeId());
            ClientGuiWires.Single.bindRerouteStacks(from, to, wanted.outputIndex(), wanted.inputIndex());
            ClientGuiWires.Single.alignAlternativeFluids(from, to, wanted.outputIndex(), wanted.inputIndex(), null, null);
            graph.addConnection(wanted);
            return new ApiHistoryCommands.ConnectWire(wanted);
        }

        private static ApiHistory.Command disconnect(ApiModelGraph graph, JsonObject edit) throws EditException {
            ApiModelGraph.ConnectionEdge existing = findWire(graph, wire(graph, edit));
            if (existing == null) throw new EditException("There is no such wire.");
            graph.removeConnection(existing);
            return new ApiHistoryCommands.DisconnectWire(existing);
        }

        private static ApiHistory.Command delete(ApiModelGraph graph, JsonObject edit) throws EditException {
            Set<String> ids = new LinkedHashSet<>();
            for (JsonElement id : array(edit, "nodes")) {
                ids.add(node(graph, id.isJsonPrimitive() ? id.getAsString() : "").getId());
            }
            if (ids.isEmpty()) throw new EditException("Nothing to delete.");
            ApiHistory.Deleter.Result result = ApiHistory.Deleter.delete(graph, ids, Set.of(), Set.of());
            if (result.command() == null) throw new EditException("Nothing to delete.");
            return result.command();
        }

        private static ApiHistory.Command setCount(ApiModelGraph graph, JsonObject edit) throws EditException {
            ApiModelNode node = node(graph, text(edit, "node"));
            if (!node.isMachine() && !node.isModule()) throw new EditException("Only machines and modules have a count.");
            double count = finite(edit.get("count"));
            if (count <= 0 || count > MAX_MACHINE_COUNT) throw new EditException("The count must be above 0.");
            double old = node.getMachineCount();
            if (old == count) throw new EditException("The count is already " + count + ".");
            node.setMachineCount(count);
            return ApiHistoryCommands.ModifyProperty.machineCount(node.getId(), old, count);
        }

        private static ApiModelGraph.ConnectionEdge wire(ApiModelGraph graph, JsonObject edit) throws EditException {
            ApiModelNode from = node(graph, text(edit, "from"));
            ApiModelNode to = node(graph, text(edit, "to"));
            int out = index(edit, "out", from.getOutputs().size());
            int in = index(edit, "in", to.getInputs().size());
            if (from == to) throw new EditException("A machine cannot be wired to itself.");
            return new ApiModelGraph.ConnectionEdge(from.getId(), out, to.getId(), in);
        }

        private static ApiModelGraph.ConnectionEdge findWire(ApiModelGraph graph, ApiModelGraph.ConnectionEdge wanted) {
            for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (edge.fromNodeId().equals(wanted.fromNodeId()) && edge.outputIndex() == wanted.outputIndex()
                        && edge.toNodeId().equals(wanted.toNodeId()) && edge.inputIndex() == wanted.inputIndex()) {
                    return edge;
                }
            }
            return null;
        }

        private static ApiModelNode node(ApiModelGraph graph, String id) throws EditException {
            ApiModelNode node = graph.findNodeById(id);
            if (node == null) throw new EditException("That machine is no longer on this page. Reload the page.");
            return node;
        }

        private static String text(JsonObject edit, String key) throws EditException {
            JsonElement value = edit.get(key);
            if (value == null || !value.isJsonPrimitive()) throw new EditException("Missing '" + key + "'.");
            return value.getAsString();
        }

        private static JsonObject object(JsonObject edit, String key) throws EditException {
            JsonElement value = edit.get(key);
            if (value == null || !value.isJsonObject()) throw new EditException("Missing '" + key + "'.");
            return value.getAsJsonObject();
        }

        private static JsonArray array(JsonObject edit, String key) throws EditException {
            JsonElement value = edit.get(key);
            if (value == null || !value.isJsonArray()) throw new EditException("Missing '" + key + "'.");
            return value.getAsJsonArray();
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

        private static final long TIMEOUT_SECONDS = 5;

        private GameThread() {}

        static <T> T call(Callable<T> work) throws Exception {
            net.minecraft.client.Minecraft mc = gameOrNull();
            if (mc == null || mc.isSameThread()) {
                return work.call();
            }
            CompletableFuture<T> result = mc.submit(() -> {
                try {
                    return work.call();
                } catch (Exception e) {
                    throw new WrappedException(e);
                }
            });
            try {
                return result.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (ExecutionException e) {
                if (e.getCause() instanceof WrappedException wrapped) throw wrapped.inner;
                throw e;
            }
        }

        static net.minecraft.client.Minecraft gameOrNull() {
            try {
                if (java.awt.GraphicsEnvironment.isHeadless()) return null;
                return net.minecraft.client.Minecraft.getInstance();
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

    /**
     * Event bus and state coordinator for broadcasting live board snapshots to connected
     * Server-Sent Events (SSE) web clients in real time.
     */
    public static final class SyncBus {

        public record SseClient(HttpExchange exchange, BlockingQueue<String> queue) {}

        private static final AtomicReference<String> currentSnapshot = new AtomicReference<>("{}");
        private static final List<SseClient> clients = new CopyOnWriteArrayList<>();
        private static volatile boolean active = true;

        private SyncBus() {}

        public static void publishSnapshot(ApiModelGraph graph, String pageId, String pageTitle, double panX, double panY, double zoom) {
            String json = ClientWebJson.serialize(graph, pageId, pageTitle, panX, panY, zoom);
            currentSnapshot.set(json);
            ClientWebIcons.Prewarmer.getInstance().enqueue(graph);
            broadcast("board_updated", "{\"pageId\":\"" + (pageId != null ? pageId : "default") + "\",\"timestamp\":" + System.currentTimeMillis() + "}");
        }

        /** Tells open web pages that a page changed. The active page's stored copy is refreshed too. */
        public static void publishPageChanged(String pageId) {
            ApiStoragePages.Page active = ApiStorage.getInstance().getActivePage();
            if (active != null && active.getId().equals(pageId)) {
                publishCurrentBoard();
            } else {
                broadcast("board_updated", "{\"pageId\":" + quote(pageId) + ",\"timestamp\":" + System.currentTimeMillis() + "}");
            }
        }

        private static String quote(String text) {
            return new com.google.gson.JsonPrimitive(text != null ? text : "").toString();
        }

        public static void publishCurrentBoard() {
            if (!ClientWeb.getInstance().isRunning()) {
                return;
            }

            ApiStoragePages.Page active = ApiStorage.getInstance().getActivePage();
            try {
                if (!java.awt.GraphicsEnvironment.isHeadless()) {
                    net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                    if (mc != null && mc.screen instanceof com.gtceu.calcboard.ClientGuiScreen bs) {
                        String pageId = active != null ? active.getId() : "default";
                        String pageTitle = active != null ? active.getName() : "Untitled Page";
                        publishSnapshot(bs.getGraph(), pageId, pageTitle, bs.getPanX(), bs.getPanY(), bs.getZoom());
                        return;
                    }
                }
            } catch (Throwable ignored) {}

            if (active != null) {
                publishSnapshot(active.getGraph(), active.getId(), active.getName(), active.getPanX(), active.getPanY(), active.getZoom());
            } else {
                publishSnapshot(new ApiModelGraph(), "default", "Untitled Page", 40.0, 40.0, 1.0);
            }
        }

        public static String getCurrentSnapshotJson() {
            String json = currentSnapshot.get();
            if (json == null || json.isEmpty() || "{}".equals(json)) {
                try {
                    if (!java.awt.GraphicsEnvironment.isHeadless()) {
                        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
                        if (mc != null && !mc.isSameThread()) {
                            mc.submit(SyncBus::publishCurrentBoard).get(500, TimeUnit.MILLISECONDS);
                            return currentSnapshot.get();
                        }
                    }
                } catch (Throwable ignored) {}
                publishCurrentBoard();
                return currentSnapshot.get();
            }
            return json;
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

            BlockingQueue<String> queue = new LinkedBlockingQueue<>(100);
            SseClient client = new SseClient(exchange, queue);
            clients.add(client);

            String initMsg = "event: connected\ndata: {\"status\":\"connected\",\"timestamp\":" + System.currentTimeMillis() + "}\n\n";
            os.write(initMsg.getBytes(StandardCharsets.UTF_8));
            os.flush();

            try {
                while (active) {
                    String msg = queue.poll(10, TimeUnit.SECONDS);
                    if (msg != null) {
                        if ("__CLOSE__".equals(msg)) break;
                        os.write(msg.getBytes(StandardCharsets.UTF_8));
                        os.flush();
                    } else {
                        os.write(": ping\n\n".getBytes(StandardCharsets.UTF_8));
                        os.flush();
                    }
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
            for (SseClient client : clients) {
                client.queue().offer(msg);
            }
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
            ClientWebIcons.Prewarmer.getInstance().clear();
            ClientWebIcons.Renderer.releaseSharedTarget();
        }

        public static int getActiveClientCount() {
            return clients.size();
        }
    }
}
