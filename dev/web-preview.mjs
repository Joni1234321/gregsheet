// Shows the web board straight from the source folder, and reloads the browser when a file is saved.
// No build, no packages, no game restart.
//
//   node dev/web-preview.mjs            uses the running game (Settings > Web Dashboard must be on)
//   node dev/web-preview.mjs --sample   uses a made-up board, no game needed. Edits are faked.
//
// Options: --port 5173 (this preview), --game 8080 (the game's web dashboard port).
// Then open http://localhost:5173/

import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const webDir = path.resolve(here, "../src/main/resources/assets/gtcalcboard/web");
const sampleFile = path.join(here, "web-sample.json");

const args = process.argv.slice(2);
const option = (name, fallback) => {
    const i = args.indexOf(name);
    return i >= 0 && args[i + 1] ? args[i + 1] : fallback;
};
const port = Number(option("--port", "5173"));
const gamePort = Number(option("--game", "8080"));
const useSample = args.includes("--sample");

const types = {
    ".html": "text/html; charset=utf-8",
    ".css": "text/css; charset=utf-8",
    ".js": "application/javascript; charset=utf-8",
    ".json": "application/json; charset=utf-8",
    ".png": "image/png",
    ".svg": "image/svg+xml"
};

const reloadScript = `<script>new EventSource("/__reload").onmessage = () => location.reload();</script>`;

// ---- Reload the browser when a file changes ----

const reloadClients = new Set();
let reloadTimer = null;
fs.watch(webDir, { recursive: true }, () => {
    clearTimeout(reloadTimer);
    reloadTimer = setTimeout(() => {
        for (const res of reloadClients) res.write("data: reload\n\n");
    }, 80);
});

function serveReloadStream(req, res) {
    res.writeHead(200, { "Content-Type": "text/event-stream", "Cache-Control": "no-cache" });
    res.write(": connected\n\n");
    reloadClients.add(res);
    req.on("close", () => reloadClients.delete(res));
}

// ---- Files ----

function serveFile(req, res) {
    const urlPath = decodeURIComponent(new URL(req.url, "http://localhost").pathname);
    const relative = urlPath === "/" ? "index.html" : urlPath.replace(/^\/(assets\/)?/, "");
    const file = path.resolve(webDir, relative);
    if (!file.startsWith(webDir + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) {
        res.writeHead(404, { "Content-Type": "text/plain" });
        res.end("Not found");
        return;
    }
    let body = fs.readFileSync(file);
    if (file.endsWith(".html")) {
        body = Buffer.from(body.toString("utf8").replace("</body>", reloadScript + "\n</body>"));
    }
    res.writeHead(200, { "Content-Type": types[path.extname(file)] || "application/octet-stream", "Cache-Control": "no-store" });
    res.end(body);
}

// ---- The game ----

function proxyToGame(req, res) {
    const headers = { ...req.headers, host: `127.0.0.1:${gamePort}` };
    if (headers.origin) headers.origin = `http://127.0.0.1:${gamePort}`;
    delete headers.referer;
    const upstream = http.request({ host: "127.0.0.1", port: gamePort, method: req.method, path: req.url, headers }, (answer) => {
        res.writeHead(answer.statusCode, answer.headers);
        answer.pipe(res);
    });
    upstream.on("error", () => {
        if (res.headersSent) {
            res.end();
            return;
        }
        res.writeHead(502, { "Content-Type": "application/json; charset=utf-8" });
        res.end(JSON.stringify({
            ok: false,
            message: `Cannot reach the game on port ${gamePort}. Is Minecraft running with Settings > Web Dashboard on?`
        }));
    });
    req.pipe(upstream);
}

// ---- The made-up board (--sample) ----

let sample = JSON.parse(fs.readFileSync(sampleFile, "utf8"));
const undoStack = [];
const redoStack = [];

function sendJson(res, status, value) {
    res.writeHead(status, { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" });
    res.end(JSON.stringify(value));
}

/** Sets each slot's "wired" flag from the wires, as the game does. */
function markWiredSlots() {
    const wired = new Set(sample.connections.flatMap((c) => [c.fromNode + "|" + c.fromPort, c.toNode + "|" + c.toPort]));
    for (const n of sample.nodes) {
        for (const p of [...(n.inputs || []), ...(n.outputs || [])]) p.wired = wired.has(n.id + "|" + p.portId);
    }
}

function sampleEdit(edit) {
    if (edit.action === "undo" || edit.action === "redo") {
        const from = edit.action === "undo" ? undoStack : redoStack;
        const to = edit.action === "undo" ? redoStack : undoStack;
        if (from.length === 0) throw new Error("Nothing to " + edit.action + ".");
        to.push(JSON.stringify(sample));
        sample = JSON.parse(from.pop());
        return edit.action === "undo" ? "Undo" : "Redo";
    }
    const before = JSON.stringify(sample);
    const node = (id) => {
        const n = sample.nodes.find((x) => x.id === id);
        if (!n) throw new Error("That machine is no longer on this page. Reload the page.");
        return n;
    };
    let message;
    switch (edit.action) {
        case "move":
            for (const [id, [dx, dy]] of Object.entries(edit.nodes || {})) {
                const n = node(id);
                n.posX += dx;
                n.posY += dy;
            }
            message = "Move " + Object.keys(edit.nodes || {}).length + " components";
            break;
        case "connect": {
            node(edit.from);
            node(edit.to);
            const wire = { fromNode: edit.from, fromPort: "out_" + edit.out, toNode: edit.to, toPort: "in_" + edit.in, flowRate: 0, unit: "items/s", priority: 0, weight: 1 };
            if (sample.connections.some((c) => c.fromNode === wire.fromNode && c.fromPort === wire.fromPort && c.toNode === wire.toNode && c.toPort === wire.toPort)) {
                throw new Error("These slots are already wired.");
            }
            sample.connections.push(wire);
            message = "Connect wire";
            break;
        }
        case "disconnect": {
            const count = sample.connections.length;
            sample.connections = sample.connections.filter((c) => !(c.fromNode === edit.from && c.fromPort === "out_" + edit.out && c.toNode === edit.to && c.toPort === "in_" + edit.in));
            if (sample.connections.length === count) throw new Error("There is no such wire.");
            message = "Disconnect wire";
            break;
        }
        case "delete": {
            const ids = new Set(edit.nodes || []);
            ids.forEach(node);
            sample.nodes = sample.nodes.filter((n) => !ids.has(n.id));
            sample.connections = sample.connections.filter((c) => !ids.has(c.fromNode) && !ids.has(c.toNode));
            message = "Delete nodes";
            break;
        }
        case "count": {
            if (!(edit.count > 0)) throw new Error("The count must be above 0.");
            node(edit.node).metrics.machineCount = edit.count;
            message = "Change machine count";
            break;
        }
        case "arrange": {
            // The game lays pages out along their wires. Here, a plain row in the current order is enough.
            let x = 0;
            for (const n of [...sample.nodes].sort((a, b) => a.posX - b.posX)) {
                n.posX = x;
                n.posY = 0;
                x += (n.width || 120) + 80;
            }
            message = "Arrange";
            break;
        }
        default:
            throw new Error("Unknown action: " + edit.action);
    }
    markWiredSlots();
    undoStack.push(before);
    redoStack.length = 0;
    return message + " (sample, rates not recalculated)";
}

function serveSample(req, res) {
    const route = new URL(req.url, "http://localhost").pathname;
    if (route === "/api/board") return sendJson(res, 200, sample);
    if (route === "/api/pages") {
        return sendJson(res, 200, {
            activePageId: sample.pageId,
            pages: [{ id: sample.pageId, title: sample.pageTitle, folder: "", nodeCount: sample.nodes.length, isActive: true, isPinned: false, isModule: false }]
        });
    }
    if (route === "/api/session") return sendJson(res, 200, { editKey: "sample" });
    if (route === "/api/events") {
        res.writeHead(200, { "Content-Type": "text/event-stream", "Cache-Control": "no-cache" });
        res.write("event: connected\ndata: {}\n\n");
        return;
    }
    if (route === "/api/edit" && req.method === "POST") {
        let body = "";
        req.on("data", (chunk) => { body += chunk; });
        req.on("end", () => {
            try {
                const message = sampleEdit(JSON.parse(body));
                sendJson(res, 200, { ok: true, message, board: sample });
            } catch (e) {
                sendJson(res, 400, { ok: false, message: e.message });
            }
        });
        return;
    }
    res.writeHead(404, { "Content-Type": "text/plain" });
    res.end("Not in the sample");
}

// ---- Start ----

const server = http.createServer((req, res) => {
    if (req.url === "/__reload") return serveReloadStream(req, res);
    if (req.url.startsWith("/api/")) return useSample ? serveSample(req, res) : proxyToGame(req, res);
    return serveFile(req, res);
});
server.on("error", (e) => {
    console.error(e.code === "EADDRINUSE" ? `Port ${port} is in use. Try --port 5174.` : e.message);
    process.exit(1);
});
server.listen(port, "127.0.0.1", () => {
    console.log(`Web board preview: http://localhost:${port}/`);
    console.log(useSample ? "Using the made-up sample board. Edits are faked." : `Using the game on port ${gamePort}.`);
    console.log("Saving a file in the web folder reloads the page. Press Ctrl+C to stop.");
});
