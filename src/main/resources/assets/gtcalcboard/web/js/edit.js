// Editing the board: selecting, moving, wiring, deleting, machine counts, undo and redo.
// Adding machines is in search.js.
// The game makes every change and sends back the new board, so the numbers always match the game.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

const SELECTED_COLOR = "#e0a84a";
const PORT_HIT_RADIUS = 7;
const WIRE_HIT_DISTANCE = 6;

let editKey = "";
let editingOn = localStorage.getItem("gtcalcboard_editing") !== "off";
const selectedNodeIds = new Set();
let selectedWireKey = null;
/** The drag in progress: { kind: "move" | "wire" | "none", ... }, or null. */
let editDrag = null;
/** A board that arrived during a drag. */
let pendingBoard = null;
let editMessageTimer = null;

const btnEditMode = document.getElementById("btnEditMode");
const btnUndo = document.getElementById("btnUndo");
const btnRedo = document.getElementById("btnRedo");
const btnArrange = document.getElementById("btnArrange");
const editMessage = document.getElementById("editMessage");

// ---- Talking to the game ----

async function loadEditKey() {
    try {
        const resp = await fetch("/api/session", { cache: "no-store" });
        if (resp.ok) editKey = (await resp.json()).editKey || "";
    } catch (e) {
        console.warn("Could not get the edit key:", e);
    }
}

/** Sends one edit for the shown page. On failure the game's own board is shown again. */
async function sendEdit(edit, retried) {
    if (!currentPageId) return null;
    const body = JSON.stringify(Object.assign({ page: currentPageId }, edit));
    let resp;
    try {
        resp = await fetch("/api/edit", {
            method: "POST",
            headers: { "Content-Type": "application/json", "X-Edit-Key": editKey },
            body
        });
    } catch (e) {
        showEditMessage("The game is not reachable. Is Minecraft running?", true);
        return null;
    }
    if (resp.status === 403 && !retried) {
        // The game was restarted, so its key changed.
        await loadEditKey();
        return sendEdit(edit, true);
    }
    let answer = null;
    try {
        answer = await resp.json();
    } catch (e) {
        answer = null;
    }
    if (!resp.ok || !answer || !answer.ok) {
        showEditMessage(answer && answer.message ? answer.message : "The game refused this change (" + resp.status + ").", true);
        await fetchBoardData(currentPageId);
        return null;
    }
    showEditMessage(answer.message, false);
    applyBoard(answer.board);
    return answer;
}

function showEditMessage(text, isError) {
    if (!editMessage || !text) return;
    editMessage.textContent = text;
    editMessage.className = "edit-message" + (isError ? " edit-message-error" : "");
    clearTimeout(editMessageTimer);
    editMessageTimer = setTimeout(() => editMessage.classList.add("hidden"), isError ? 5000 : 2000);
}

// ---- Selection ----

function isSelected(id) {
    return selectedNodeIds.has(id);
}

function wireKey(c) {
    return c.fromNode + "|" + c.fromPort + "|" + c.toNode + "|" + c.toPort;
}

function isWireSelected(c) {
    return selectedWireKey !== null && wireKey(c) === selectedWireKey;
}

function clearSelection() {
    selectedNodeIds.clear();
    selectedWireKey = null;
}

/** Forgets selected things that are no longer on the board. */
function pruneSelection() {
    for (const id of [...selectedNodeIds]) {
        if (!findNode(id)) selectedNodeIds.delete(id);
    }
    if (selectedWireKey !== null && !(boardData.connections || []).some(c => wireKey(c) === selectedWireKey)) {
        selectedWireKey = null;
    }
}

function clearSelectionOnEmptyClick(pt) {
    if (!editingOn) return;
    if (nodeAt(pt) || wireAt(pt)) return;
    if (selectedNodeIds.size === 0 && selectedWireKey === null) return;
    clearSelection();
    requestRender();
}

// ---- Finding what is under the mouse (board positions) ----

function canDrawOn(n) {
    return !n.isFoldedInFrame;
}

function nodeAt(pt) {
    const nodes = boardData.nodes || [];
    for (let i = nodes.length - 1; i >= 0; i--) {
        const n = nodes[i];
        if (!canDrawOn(n)) continue;
        const dims = resolveNodeDimensions(n);
        if (pt.x >= n.posX && pt.x <= n.posX + dims.w && pt.y >= n.posY && pt.y <= n.posY + dims.h) return n;
    }
    return null;
}

/** The slot under the mouse: { node, index, isInput }, or null. */
function portAt(pt) {
    const nodes = boardData.nodes || [];
    const radius = PORT_HIT_RADIUS / Math.min(1, zoom);
    for (let i = nodes.length - 1; i >= 0; i--) {
        const n = nodes[i];
        if (!canDrawOn(n)) continue;
        for (let j = 0; j < (n.outputs || []).length; j++) {
            const p = getNodeOutputPortPos(n, j);
            if (Math.hypot(pt.x - p.x, pt.y - p.y) <= radius) return { node: n, index: j, isInput: false };
        }
        for (let j = 0; j < (n.inputs || []).length; j++) {
            const p = getNodeInputPortPos(n, j);
            if (Math.hypot(pt.x - p.x, pt.y - p.y) <= radius) return { node: n, index: j, isInput: true };
        }
    }
    return null;
}

function bezierPoint(g, t) {
    const u = 1 - t;
    const a = u * u * u, b = 3 * u * u * t, c = 3 * u * t * t, d = t * t * t;
    return {
        x: a * g.p1.x + b * g.cp1.x + c * g.cp2.x + d * g.p2.x,
        y: a * g.p1.y + b * g.cp1.y + c * g.cp2.y + d * g.p2.y
    };
}

function distanceToSegment(pt, a, b) {
    const dx = b.x - a.x, dy = b.y - a.y;
    const lengthSq = dx * dx + dy * dy;
    const t = lengthSq === 0 ? 0 : Math.max(0, Math.min(1, ((pt.x - a.x) * dx + (pt.y - a.y) * dy) / lengthSq));
    return Math.hypot(pt.x - (a.x + t * dx), pt.y - (a.y + t * dy));
}

function wireAt(pt) {
    const limit = WIRE_HIT_DISTANCE / Math.min(1, zoom);
    for (const c of boardData.connections || []) {
        if (c.isInternalFolded || c.fromFoldedFrame || c.toFoldedFrame) continue;
        const g = wireGeometry(c);
        if (!g) continue;
        let prev = g.p1;
        for (let i = 1; i <= 24; i++) {
            const next = bezierPoint(g, i / 24);
            if (distanceToSegment(pt, prev, next) <= limit) return c;
            prev = next;
        }
    }
    return null;
}

function editCursor(pt) {
    if (!editingOn) return null;
    if (portAt(pt)) return "crosshair";
    const n = nodeAt(pt);
    if (n) return n.isEmbedded ? "pointer" : "grab";
    if (wireAt(pt)) return "pointer";
    return null;
}

// ---- Dragging ----

function mouseBoardPoint() {
    return screenToCanvas(mouseX, mouseY);
}

/** Starts moving or wiring. Returns false to let the board pan instead. */
function beginEditDrag(e) {
    if (!editingOn) return false;
    const rect = canvas.getBoundingClientRect();
    const pt = screenToCanvas(e.clientX - rect.left, e.clientY - rect.top);

    const port = portAt(pt);
    if (port) {
        editDrag = { kind: "wire", from: port, x: pt.x, y: pt.y };
        hideTooltip();
        return true;
    }

    const n = nodeAt(pt);
    if (n) {
        selectedWireKey = null;
        if (e.shiftKey) {
            if (isSelected(n.id)) selectedNodeIds.delete(n.id);
            else selectedNodeIds.add(n.id);
        } else if (!isSelected(n.id)) {
            selectedNodeIds.clear();
            selectedNodeIds.add(n.id);
        }
        // Machines in a shared machine panel are placed by the panel, so they do not move alone.
        const origin = new Map();
        for (const id of selectedNodeIds) {
            const sel = findNode(id);
            if (sel && !sel.isEmbedded && !sel.isFoldedInFrame) origin.set(id, [sel.posX, sel.posY]);
        }
        editDrag = origin.size > 0
            ? { kind: "move", startX: pt.x, startY: pt.y, origin, moved: false }
            : { kind: "none" };
        hideTooltip();
        requestRender();
        return true;
    }

    const wire = wireAt(pt);
    if (wire) {
        selectedNodeIds.clear();
        selectedWireKey = wireKey(wire);
        editDrag = { kind: "none" };
        requestRender();
        return true;
    }
    return false;
}

function updateEditDrag() {
    const pt = mouseBoardPoint();
    if (editDrag.kind === "move") {
        const dx = pt.x - editDrag.startX;
        const dy = pt.y - editDrag.startY;
        if (!editDrag.moved && Math.hypot(dx, dy) * zoom < 3) return;
        editDrag.moved = true;
        canvas.style.cursor = "grabbing";
        for (const [id, start] of editDrag.origin) {
            const n = findNode(id);
            if (n) {
                n.posX = start[0] + dx;
                n.posY = start[1] + dy;
            }
        }
        requestRender();
    } else if (editDrag.kind === "wire") {
        editDrag.x = pt.x;
        editDrag.y = pt.y;
        requestRender();
    }
}

function finishEditDrag() {
    const drag = editDrag;
    editDrag = null;
    if (drag.kind === "move" && drag.moved) {
        const nodes = {};
        for (const [id, start] of drag.origin) {
            const n = findNode(id);
            if (n) nodes[id] = [n.posX - start[0], n.posY - start[1]];
        }
        pendingBoard = null;
        sendEdit({ action: "move", nodes });
    } else if (drag.kind === "wire") {
        const pt = mouseBoardPoint();
        const target = portAt(pt);
        requestRender();
        if (target && target.isInput !== drag.from.isInput && target.node.id !== drag.from.node.id) {
            const out = drag.from.isInput ? target : drag.from;
            const inp = drag.from.isInput ? drag.from : target;
            pendingBoard = null;
            sendEdit({ action: "connect", from: out.node.id, out: out.index, to: inp.node.id, in: inp.index });
        } else if (!target && !nodeAt(pt)) {
            // Dropped on empty board: find a machine that makes or uses this slot's item.
            const start = drag.from.isInput ? getNodeInputPortPos(drag.from.node, drag.from.index) : getNodeOutputPortPos(drag.from.node, drag.from.index);
            if (Math.hypot(pt.x - start.x, pt.y - start.y) * zoom > 20) openRecipeSearch(pt, drag.from);
        }
    }
    if (pendingBoard) applyBoard(pendingBoard);
}

/** Draws the wire being dragged. Called while the board's zoom and pan apply. */
function drawEditOverlay() {
    if (!editDrag || editDrag.kind !== "wire") return;
    const from = editDrag.from;
    const p = from.isInput ? getNodeInputPortPos(from.node, from.index) : getNodeOutputPortPos(from.node, from.index);
    ctx.save();
    ctx.strokeStyle = SELECTED_COLOR;
    ctx.lineWidth = 1.5;
    ctx.setLineDash([5, 4]);
    ctx.beginPath();
    ctx.moveTo(p.x, p.y);
    ctx.lineTo(editDrag.x, editDrag.y);
    ctx.stroke();
    ctx.restore();
}

// ---- Keys, double-click and buttons ----

function deleteSelection() {
    if (selectedNodeIds.size > 0) {
        const nodes = [...selectedNodeIds];
        clearSelection();
        sendEdit({ action: "delete", nodes });
        return true;
    }
    if (selectedWireKey !== null) {
        const wire = (boardData.connections || []).find(c => wireKey(c) === selectedWireKey);
        selectedWireKey = null;
        if (wire) {
            sendEdit({
                action: "disconnect",
                from: wire.fromNode, out: parsePortIndex(wire.fromPort),
                to: wire.toNode, in: parsePortIndex(wire.toPort)
            });
        }
        return true;
    }
    return false;
}

/** Returns true when the key was an edit key. */
function handleEditKey(e) {
    if (!editingOn) return false;
    const ctrl = e.ctrlKey || e.metaKey;
    const key = e.key.toLowerCase();
    if (ctrl && key === "z" && !e.shiftKey) {
        e.preventDefault();
        sendEdit({ action: "undo" });
        return true;
    }
    if (ctrl && (key === "y" || (key === "z" && e.shiftKey))) {
        e.preventDefault();
        sendEdit({ action: "redo" });
        return true;
    }
    if (ctrl) return false;
    if (e.key === "Delete" || e.key === "Backspace") {
        e.preventDefault();
        return deleteSelection();
    }
    if (e.key === "Escape") {
        clearSelection();
        requestRender();
        return true;
    }
    if (key === "a" && !e.altKey) {
        e.preventDefault();
        openRecipeSearch(mouseBoardPoint(), null);
        return true;
    }
    return false;
}

canvas.addEventListener("dblclick", (e) => {
    if (!editingOn) return;
    const rect = canvas.getBoundingClientRect();
    const pt = screenToCanvas(e.clientX - rect.left, e.clientY - rect.top);
    const n = nodeAt(pt);
    if (!n && !portAt(pt) && !wireAt(pt)) {
        openRecipeSearch(pt, null);
        return;
    }
    if (!n || n.type === "JUNCTION" || n.type === "PIN") return;
    const current = n.metrics && typeof n.metrics.machineCount === "number" ? n.metrics.machineCount : 1;
    const typed = window.prompt("Machine count for " + stripFormatting(n.title || "this machine") + ":", String(current));
    if (typed === null) return;
    const count = Number(typed.trim().replace(",", "."));
    if (!Number.isFinite(count) || count <= 0) {
        showEditMessage("The count must be a number above 0.", true);
        return;
    }
    sendEdit({ action: "count", node: n.id, count });
});

function updateEditModeUI() {
    if (btnEditMode) {
        btnEditMode.textContent = editingOn ? "Editing" : "View only";
        btnEditMode.classList.toggle("btn-active", editingOn);
    }
    if (btnUndo) btnUndo.disabled = !editingOn;
    if (btnRedo) btnRedo.disabled = !editingOn;
    btnArrange.disabled = !editingOn;
    document.getElementById("btnAddRecipe").disabled = !editingOn;
}

if (btnEditMode) {
    btnEditMode.addEventListener("click", () => {
        editingOn = !editingOn;
        localStorage.setItem("gtcalcboard_editing", editingOn ? "on" : "off");
        if (!editingOn) clearSelection();
        updateEditModeUI();
        requestRender();
    });
}
if (btnUndo) btnUndo.addEventListener("click", () => sendEdit({ action: "undo" }));
if (btnRedo) btnRedo.addEventListener("click", () => sendEdit({ action: "redo" }));
btnArrange.addEventListener("click", async () => {
    if (await sendEdit({ action: "arrange" })) fitView();
});
updateEditModeUI();
