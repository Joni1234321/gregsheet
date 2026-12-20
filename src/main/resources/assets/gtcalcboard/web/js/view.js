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

/** A shown slot of a card by its index, or undefined when it is hidden. */
function findPort(node, portIdx, isInput) {
    return ((isInput ? node.inputs : node.outputs) || []).find(p => parsePortIndex(p.portId) === portIdx);
}

/**
 * Where a wire meets a slot: the game sends each shown slot's point from the card's top left (ClientWebJson.place).
 * A hidden slot's wire meets the card edge beside the head row: inputs left and outputs right, swapped when flipped.
 */
function portPos(node, portIdx, isInput) {
    const port = findPort(node, portIdx, isInput);
    if (port && port.anchor) return { x: node.posX + port.anchor[0], y: node.posY + port.anchor[1] };
    const onLeft = isInput !== !!node.isFlipped;
    return { x: onLeft ? node.posX : node.posX + node.width, y: node.posY + (node.type === "JUNCTION" ? node.height / 2 : 9) };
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
        minX = Math.min(minX, n.posX);
        minY = Math.min(minY, n.posY);
        maxX = Math.max(maxX, n.posX + n.width);
        maxY = Math.max(maxY, n.posY + n.height);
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

    // A margin round the cards.
    const padX = 40;
    const padY = 40;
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
