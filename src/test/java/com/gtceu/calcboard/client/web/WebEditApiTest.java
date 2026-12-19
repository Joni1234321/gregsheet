package com.gtceu.calcboard.client.web;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtceu.calcboard.api.model.FlowGraph;
import com.gtceu.calcboard.api.model.RecipeNode;
import com.gtceu.calcboard.api.storage.BoardManager;
import com.gtceu.calcboard.api.storage.BoardPage;
import com.gtceu.calcboard.api.type.GTVoltageTier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The edit address and the checks that keep other websites out.
 * Uses plain sockets, because Java's HTTP clients refuse to send made-up Host and Origin headers.
 */
class WebEditApiTest {

    private static LocalWebServerDaemon daemon;
    private static BoardPage page;
    private static RecipeNode machine;

    @BeforeAll
    static void setUpAll() {
        daemon = LocalWebServerDaemon.getInstance();
        daemon.stop();
        assertTrue(daemon.start(19180), "Web server daemon should start");

        page = new BoardPage("web_edit_test_page", "Web Edit Test", new FlowGraph());
        machine = RecipeNode.create("Macerator", 100.0, 2.0, GTVoltageTier.LV);
        page.getGraph().addNode(machine);
        BoardManager.getInstance().addPage(page);
    }

    @AfterAll
    static void tearDownAll() {
        BoardManager.getInstance().removePage(page.getId());
        daemon.stop();
    }

    private record Answer(int status, String body) {}

    private Answer send(String method, String path, String host, String origin, String key, String body) throws Exception {
        byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        StringBuilder request = new StringBuilder()
                .append(method).append(' ').append(path).append(" HTTP/1.1\r\n")
                .append("Host: ").append(host).append("\r\n")
                .append("Connection: close\r\n");
        if (origin != null) request.append("Origin: ").append(origin).append("\r\n");
        if (key != null) request.append(LocalWebServerDaemon.EDIT_KEY_HEADER).append(": ").append(key).append("\r\n");
        if (body != null) {
            request.append("Content-Type: application/json\r\n")
                    .append("Content-Length: ").append(bytes.length).append("\r\n");
        }
        request.append("\r\n");

        try (Socket socket = new Socket("127.0.0.1", daemon.getPort())) {
            socket.setSoTimeout(5000);
            OutputStream out = socket.getOutputStream();
            out.write(request.toString().getBytes(StandardCharsets.US_ASCII));
            out.write(bytes);
            out.flush();
            InputStream in = socket.getInputStream();
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            in.transferTo(all);
            String text = all.toString(StandardCharsets.UTF_8);
            int status = Integer.parseInt(text.substring(9, 12));
            int split = text.indexOf("\r\n\r\n");
            return new Answer(status, split >= 0 ? text.substring(split + 4) : "");
        }
    }

    private String local() {
        return "127.0.0.1:" + daemon.getPort();
    }

    private String editKey() throws Exception {
        Answer answer = send("GET", "/api/session", local(), null, null, null);
        assertEquals(200, answer.status());
        return JsonParser.parseString(answer.body()).getAsJsonObject().get("editKey").getAsString();
    }

    private String countEdit(double count) {
        return "{\"page\":\"" + page.getId() + "\",\"action\":\"count\",\"node\":\"" + machine.getId() + "\",\"count\":" + count + "}";
    }

    @Test
    void editWithKeyChangesTheBoardAndReturnsIt() throws Exception {
        Answer answer = send("POST", "/api/edit", local(), "http://" + local(), editKey(), countEdit(3));
        assertEquals(200, answer.status(), answer.body());
        JsonObject json = JsonParser.parseString(answer.body()).getAsJsonObject();
        assertTrue(json.get("ok").getAsBoolean());
        assertEquals(page.getId(), json.getAsJsonObject("board").get("pageId").getAsString());
        assertEquals(3, machine.getMachineCount(), 1e-9);

        Answer undo = send("POST", "/api/edit", local(), null, editKey(), "{\"page\":\"" + page.getId() + "\",\"action\":\"undo\"}");
        assertEquals(200, undo.status(), undo.body());
        assertEquals(1, machine.getMachineCount(), 1e-9);
    }

    @Test
    void editWithoutKeyIsRefused() throws Exception {
        assertEquals(403, send("POST", "/api/edit", local(), null, null, countEdit(5)).status());
        assertEquals(403, send("POST", "/api/edit", local(), null, "wrong", countEdit(5)).status());
        assertEquals(1, machine.getMachineCount(), 1e-9);
    }

    @Test
    void editFromAnotherWebsiteIsRefused() throws Exception {
        Answer answer = send("POST", "/api/edit", local(), "https://evil.example", editKey(), countEdit(5));
        assertEquals(403, answer.status());
        assertEquals(1, machine.getMachineCount(), 1e-9);
    }

    @Test
    void requestsForAnotherHostNameAreRefused() throws Exception {
        // A website can point its own name at 127.0.0.1. The browser then still sends that name.
        assertEquals(403, send("GET", "/api/session", "evil.example:" + daemon.getPort(), null, null, null).status());
        assertEquals(403, send("GET", "/api/board", "evil.example", null, null, null).status());
        assertEquals(200, send("GET", "/api/pages", "localhost:" + daemon.getPort(), null, null, null).status());
    }

    @Test
    void editOnUnknownPageExplainsTheProblem() throws Exception {
        Answer answer = send("POST", "/api/edit", local(), null, editKey(), "{\"page\":\"missing\",\"action\":\"undo\"}");
        assertEquals(400, answer.status());
        assertFalse(JsonParser.parseString(answer.body()).getAsJsonObject().get("ok").getAsBoolean());
    }

    @Test
    void badEditIsRefusedWithAMessage() throws Exception {
        Answer answer = send("POST", "/api/edit", local(), null, editKey(), "not json");
        assertEquals(400, answer.status());
        Answer zero = send("POST", "/api/edit", local(), null, editKey(), countEdit(0));
        assertEquals(400, zero.status());
        assertTrue(zero.body().contains("above 0"), zero.body());
    }

    @Test
    void answersNoLongerInviteOtherWebsites() throws Exception {
        try (Socket socket = new Socket("127.0.0.1", daemon.getPort())) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(("GET /api/pages HTTP/1.1\r\nHost: " + local() + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            String text = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertFalse(text.toLowerCase().contains("access-control-allow-origin"), text);
        }
    }

    @Test
    void hostAndOriginRules() {
        assertTrue(LocalWebServerDaemon.isLocalHost("127.0.0.1:8080"));
        assertTrue(LocalWebServerDaemon.isLocalHost("LOCALHOST"));
        assertTrue(LocalWebServerDaemon.isLocalHost("[::1]:8080"));
        assertFalse(LocalWebServerDaemon.isLocalHost("127.0.0.1.evil.example"));
        assertFalse(LocalWebServerDaemon.isLocalHost(null));
        assertTrue(LocalWebServerDaemon.isOwnPage(null));
        assertTrue(LocalWebServerDaemon.isOwnPage("http://localhost:8081"));
        assertFalse(LocalWebServerDaemon.isOwnPage("null"));
        assertFalse(LocalWebServerDaemon.isOwnPage("http://localhost.evil.example"));
    }
}
