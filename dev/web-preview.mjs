// Shows the web board straight from the source folder, and reloads the browser when a file is saved.
// No build, no packages, no game restart.
//
//   node dev/web-preview.mjs            uses the running game (Settings > Web Dashboard must be on)
//   node dev/web-preview.mjs --sample   uses a made-up board, no game needed. Edits are faked,
//                                       and Add Recipe offers copies of the sample's own machines.
//                                       The Task board tab shows the sample's tasks and takes changes in memory.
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
/** The sample's Task board, kept apart from the board so undo leaves it alone (as in the game). */
let sampleTasks = sample.tasks || [];
delete sample.tasks;
/** The fake recipe list: one recipe per machine on the sample board. */
const sampleRecipes = sample.nodes.filter((n) => n.type === "MACHINE").map((n) => JSON.parse(JSON.stringify(n)));
let addedCount = 0;

/** /api/recipes for the sample: by name, and for a dragged wire only the recipes that make or use its item. */
function sampleRecipeSearch(params) {
    const q = (params.get("q") || "").toLowerCase();
    const from = sample.nodes.find((n) => n.id === params.get("node"));
    const side = params.get("side");
    const slot = from ? (side === "in" ? from.inputs : from.outputs)[Number(params.get("port"))] : null;
    const icons = (stacks) => stacks.map((s) => ({ id: s.id, type: s.type }));
    return {
        loading: false,
        recipes: sampleRecipes
            .filter((r) => !q || r.title.toLowerCase().includes(q))
            .filter((r) => !slot || (side === "in" ? r.outputs : r.inputs).some((s) => s.id === slot.id))
            .map((r) => ({ id: r.id, name: r.title, machine: r.machineId, supported: true, inputs: icons(r.inputs), outputs: icons(r.outputs) }))
    };
}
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
                x += n.width + 60;
            }
            message = "Arrange";
            break;
        }
        case "add": {
            const recipe = sampleRecipes.find((r) => r.id === edit.recipe);
            if (!recipe) throw new Error("That recipe is not in the game's recipe list.");
            const added = JSON.parse(JSON.stringify(recipe));
            added.id = recipe.id + "_" + ++addedCount;
            added.posX = edit.x;
            added.posY = edit.y;
            sample.nodes.push(added);
            if (edit.node) {
                const from = node(edit.node);
                const slot = (edit.side === "in" ? from.inputs : from.outputs).find((s) => s.portId === (edit.side === "in" ? "in_" : "out_") + edit.port);
                const match = (edit.side === "in" ? added.outputs : added.inputs).find((s) => s.id === slot.id);
                if (match) {
                    sample.connections.push(edit.side === "in"
                        ? { fromNode: added.id, fromPort: match.portId, toNode: from.id, toPort: slot.portId, flowRate: 0, unit: "items/s", priority: 0, weight: 1 }
                        : { fromNode: from.id, fromPort: slot.portId, toNode: added.id, toPort: match.portId, flowRate: 0, unit: "items/s", priority: 0, weight: 1 });
                }
            }
            message = "Add " + added.title;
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

// ---- The made-up Task board, by the game's rules (CoreTasks) ----

const findTask = (id) => sampleTasks.find((t) => t.id === id);
/** True when task waits on other, directly or through other tasks. */
const waitsOn = (task, other, seen = new Set()) => task.waitingOn.some((id) => id === other.id || (!seen.has(id) && seen.add(id) && findTask(id) && waitsOn(findTask(id), other, seen)));
const candidates = (task) => sampleTasks.filter((o) => o !== task && !task.waitingOn.includes(o.id) && !waitsOn(o, task));

/** /api/tasks: counts follow the sample board, and a thing whose machines were deleted is gone. */
function sampleTasksJson() {
    for (const t of sampleTasks) {
        t.waiting = t.waitingOn.some((id) => findTask(id) && findTask(id).status !== "DONE");
        t.candidates = candidates(t).map((o) => o.id);
        for (const th of t.things.filter((x) => x.pageId === sample.pageId)) {
            const nodes = sample.nodes.filter((n) => th.nodeIds.includes(n.id));
            th.gone = nodes.length === 0 ? "MACHINES" : null;
            th.count = nodes.length === 0 ? null : Math.ceil(nodes.reduce((sum, n) => sum + n.metrics.machineCount, 0) - 1e-9);
        }
    }
    return { tasks: sampleTasks };
}

/** Moves a task to the end of that column. */
function moveTask(t, status) {
    if (t.status !== status) t.statusSince = Date.now();
    t.status = status;
    sampleTasks = sampleTasks.filter((x) => x !== t).concat(t);
}

function sampleTaskEdit(edit) {
    if (edit.task === "create") {
        const t = { id: "t_" + Date.now(), title: edit.title, status: edit.status, priority: "MEDIUM", notes: "", made: Date.now(), statusSince: Date.now(), waitingOn: [], things: [] };
        sampleTasks.push(t);
        return t.id;
    }
    const t = findTask(edit.id);
    if (!t) throw new Error("That task is gone. Reload the page.");
    switch (edit.task) {
        case "rename":
            if (edit.title.trim()) t.title = edit.title.trim();
            break;
        case "notes":
            t.notes = edit.notes;
            break;
        case "status":
            moveTask(t, edit.status);
            break;
        case "priority":
            t.priority = edit.priority;
            break;
        case "tick": {
            const th = t.things[edit.thing];
            th.ticked = !th.ticked;
            if (th.ticked && t.things.every((x) => x.ticked)) moveTask(t, "DONE");
            break;
        }
        case "wait":
            if (!candidates(t).includes(findTask(edit.other))) throw new Error("It can't wait on that task: that one waits on it.");
            t.waitingOn.push(edit.other);
            break;
        case "unwait":
            t.waitingOn = t.waitingOn.filter((id) => id !== edit.other);
            break;
        case "delete":
            sampleTasks = sampleTasks.filter((x) => x !== t);
            for (const o of sampleTasks) o.waitingOn = o.waitingOn.filter((id) => id !== t.id);
            break;
        default:
            throw new Error("Unknown task change: " + edit.task);
    }
    return t.id;
}

function serveSample(req, res) {
    const route = new URL(req.url, "http://localhost").pathname;
    if (route === "/api/board") return sendJson(res, 200, sample);
    if (route === "/api/pages") {
        return sendJson(res, 200, {
            activePageId: sample.pageId,
            pages: [{ id: sample.pageId, title: sample.pageTitle, folder: "", nodeCount: sample.nodes.length, isActive: true, isModule: false }]
        });
    }
    if (route === "/api/session") return sendJson(res, 200, { editKey: "sample" });
    if (route === "/api/tasks") return sendJson(res, 200, sampleTasksJson());
    if (route === "/api/recipes") return sendJson(res, 200, sampleRecipeSearch(new URL(req.url, "http://localhost").searchParams));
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
                const edit = JSON.parse(body);
                if (edit.task) return sendJson(res, 200, { ok: true, id: sampleTaskEdit(edit), tasks: sampleTasksJson() });
                const message = sampleEdit(edit);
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
