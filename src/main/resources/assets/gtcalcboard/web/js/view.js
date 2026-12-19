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

function getNodeInputPortPos(node, portIdx) {
    const dims = resolveNodeDimensions(node);
    if (node.isEmbedded) {
        return {
            x: node.posX + 4,
            y: node.posY + 16 + portIdx * 16 + 8
        };
    }
    if (node.type === "JUNCTION" || node.type === "PIN") {
        return {
            x: node.posX + (node.isFlipped ? dims.w : 0),
            y: node.posY + dims.h / 2
        };
    }
    const isModule = node.type === "COMPOUND";
    const startY = node.posY + (isModule ? 62 : 80);
    const px = node.isFlipped ? (node.posX + dims.w) : node.posX;
    return { x: px, y: startY + portIdx * 18 + 8 };
}

function getNodeOutputPortPos(node, portIdx) {
    const dims = resolveNodeDimensions(node);
    if (node.isEmbedded) {
        return {
            x: node.posX + dims.w - 4,
            y: node.posY + 16 + portIdx * 16 + 8
        };
    }
    if (node.type === "JUNCTION" || node.type === "PIN") {
        return {
            x: node.posX + (node.isFlipped ? 0 : dims.w),
            y: node.posY + dims.h / 2
        };
    }
    const isModule = node.type === "COMPOUND";
    const startY = node.posY + (isModule ? 62 : 80);
    const px = node.isFlipped ? node.posX : (node.posX + dims.w);
    return { x: px, y: startY + portIdx * 18 + 8 };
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

    const padding = 60;
    const dpr = window.devicePixelRatio || 1;
    const viewW = canvas.width / dpr;
    const viewH = canvas.height / dpr;

    const boundsW = Math.max(100, maxX - minX);
    const boundsH = Math.max(100, maxY - minY);

    const zoomX = (viewW - padding * 2) / boundsW;
    const zoomY = (viewH - padding * 2) / boundsH;
    zoom = Math.min(1.5, Math.max(0.15, Math.min(zoomX, zoomY)));

    panX = (viewW - boundsW * zoom) / 2 - minX * zoom;
    panY = (viewH - boundsH * zoom) / 2 - minY * zoom;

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
