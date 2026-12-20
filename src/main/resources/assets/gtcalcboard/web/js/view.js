// Positions on the board, slot positions, and fitting the view.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

function findNode(id) {
    return (boardData.nodes || []).find(n => n.id === id);
}

function findFrame(id) {
    return (boardData.frames || []).find(f => f.id === id);
}

function parsePortIndex(portStr) {
    if (!portStr) return 0;
    const parts = portStr.split("_");
    return parts.length > 1 ? parseInt(parts[1], 10) || 0 : 0;
}

/** Machine card layout, the same as the game's: a name strip, then one 18px row per slot. */
const CARD = { width: 120, top: 18, row: 18 };

function resolveNodeDimensions(n) {
    if (n.type === "JUNCTION") return { w: n.width || 32, h: n.height || 32 };
    const rows = Math.max((n.inputs || []).length - (n.powerRow && n.powerRow.port >= 0 ? 1 : 0), (n.outputs || []).length);
    return { w: n.width || CARD.width, h: n.height || Math.max(74, CARD.top + rows * CARD.row + 6) + (n.powerRow ? 20 : 0) + (n.reason ? 11 : 0) };
}

/** Where a wire meets a slot. Inputs sit on the left edge and outputs on the right, swapped when flipped. */
function portPos(node, portIdx, isInput) {
    const dims = resolveNodeDimensions(node);
    const onLeft = isInput !== !!node.isFlipped;
    const x = onLeft ? node.posX : node.posX + dims.w;
    if (node.type === "JUNCTION") return { x, y: node.posY + dims.h / 2 };
    // A steam machine's steam slot sits in the power row at the bottom, above the reason bar; the slots after it move up one.
    const steam = isInput && node.powerRow ? node.powerRow.port : -1;
    if (portIdx === steam) return { x, y: node.posY + dims.h - 10 - (node.reason ? 11 : 0) };
    return { x, y: node.posY + CARD.top + (portIdx - (steam >= 0 && portIdx > steam ? 1 : 0)) * CARD.row + 8 };
}

function getNodeInputPortPos(node, portIdx) {
    return portPos(node, portIdx, true);
}

function getNodeOutputPortPos(node, portIdx) {
    return portPos(node, portIdx, false);
}

function screenToCanvas(sx, sy) {
    return {
        x: (sx - panX) / zoom,
        y: (sy - panY) / zoom
    };
}

function fitView() {
    const nodes = boardData.nodes || [];
    const frames = boardData.frames || [];
    const notes = boardData.stickyNotes || [];

    if (nodes.length === 0 && frames.length === 0 && notes.length === 0) {
        resetView();
        return;
    }

    let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;

    for (const n of nodes) {
        const dims = resolveNodeDimensions(n);
        minX = Math.min(minX, n.posX);
        minY = Math.min(minY, n.posY);
        maxX = Math.max(maxX, n.posX + dims.w);
        maxY = Math.max(maxY, n.posY + dims.h);
    }
    for (const f of frames) {
        minX = Math.min(minX, f.posX);
        minY = Math.min(minY, f.posY);
        maxX = Math.max(maxX, f.posX + f.width);
        maxY = Math.max(maxY, f.posY + f.height);
    }
    for (const n of notes) {
        minX = Math.min(minX, n.posX);
        minY = Math.min(minY, n.posY);
        maxX = Math.max(maxX, n.posX + n.width);
        maxY = Math.max(maxY, n.posY + n.height);
    }

    // Room for the slot tags beside the cards, and the buttons over the top.
    const padX = 90;
    const padY = 60;
    const dpr = window.devicePixelRatio || 1;
    const viewW = canvas.width / dpr;
    const viewH = canvas.height / dpr;

    const boundsW = Math.max(100, maxX - minX);
    const boundsH = Math.max(100, maxY - minY);

    const zoomX = (viewW - padX * 2) / boundsW;
    const zoomY = (viewH - padY * 2) / boundsH;
    zoom = Math.min(1.5, Math.max(0.15, Math.min(zoomX, zoomY)));

    panX = (viewW - boundsW * zoom) / 2 - minX * zoom;
    panY = (viewH - boundsH * zoom) / 2 - minY * zoom + 12;

    updateZoomUI();
    requestRender();
}

function resetView() {
    panX = 40.0;
    panY = 40.0;
    zoom = 1.0;
    updateZoomUI();
    requestRender();
}

function updateZoomUI() {
    zoomLevelElem.textContent = Math.round(zoom * 100) + "%";
}
