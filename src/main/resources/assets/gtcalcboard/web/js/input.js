// Mouse and keyboard: panning, zooming, clicks and toolbar buttons.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

let clickStartX = 0;
let clickStartY = 0;

canvas.addEventListener("mousedown", (e) => {
    if (e.button === 0) {
        clickStartX = e.clientX;
        clickStartY = e.clientY;
        if (beginEditDrag(e)) return;
        isDragging = true;
        dragStartX = e.clientX - panX;
        dragStartY = e.clientY - panY;
        clickStartX = e.clientX;
        clickStartY = e.clientY;
    }
});

window.addEventListener("mousemove", (e) => {
    const rect = canvas.getBoundingClientRect();
    mouseX = e.clientX - rect.left;
    mouseY = e.clientY - rect.top;

    if (editDrag) {
        updateEditDrag();
        return;
    }
    if (isDragging) {
        panX = e.clientX - dragStartX;
        panY = e.clientY - dragStartY;
        requestRender();
        return;
    }

    checkHover(mouseX, mouseY);
});

window.addEventListener("mouseup", (e) => {
    if (e.button === 0) {
        isDragging = false;
        if (editDrag) finishEditDrag();
    }
});

canvas.addEventListener("click", (e) => {
    const dist = Math.hypot(e.clientX - clickStartX, e.clientY - clickStartY);
    if (dist > 5) return;

    const rect = canvas.getBoundingClientRect();
    const sx = e.clientX - rect.left;
    const sy = e.clientY - rect.top;
    const pt = screenToCanvas(sx, sy);

    if (boardData.nodes) {
        for (const n of boardData.nodes) {
            if (n.linkedSource && n.linkedSource.pageId && !n.linkedSource.isBroken) {
                const bBounds = getLinkedBadgeBounds(n);
                if (bBounds && pt.x >= bBounds.x && pt.x <= bBounds.x + bBounds.w && pt.y >= bBounds.y && pt.y <= bBounds.y + bBounds.h) {
                    selectPage(n.linkedSource.pageId, true);
                    return;
                }
            }
        }
    }
    clearSelectionOnEmptyClick(pt);
});

canvas.addEventListener("wheel", (e) => {
    e.preventDefault();
    const factor = e.deltaY < 0 ? 1.15 : 0.87;
    const newZoom = Math.min(4.0, Math.max(0.15, zoom * factor));

    const pt = screenToCanvas(mouseX, mouseY);
    panX = mouseX - pt.x * newZoom;
    panY = mouseY - pt.y * newZoom;
    zoom = newZoom;

    updateZoomUI();
    requestRender();
    checkHover(mouseX, mouseY);
}, { passive: false });

window.addEventListener("keydown", (e) => {
    if (e.target && (e.target.tagName === "INPUT" || e.target.tagName === "TEXTAREA")) return;
    if (handleEditKey(e)) return;
    if (e.key === "f" || e.key === "F") {
        fitView();
    } else if (e.key === "Home") {
        resetView();
    } else if (e.key === "r" || e.key === "R") {
        fetchBoardData();
    } else if (e.key === "+" || e.key === "=") {
        zoom = Math.min(4.0, zoom * 1.2);
        updateZoomUI();
        requestRender();
    } else if (e.key === "-" || e.key === "_") {
        zoom = Math.max(0.15, zoom / 1.2);
        updateZoomUI();
        requestRender();
    }
});

document.getElementById("btnFit").addEventListener("click", fitView);
document.getElementById("btnReset").addEventListener("click", resetView);
document.getElementById("btnRefresh").addEventListener("click", fetchBoardData);
document.getElementById("btnZoomIn").addEventListener("click", () => {
    zoom = Math.min(4.0, zoom * 1.2);
    updateZoomUI();
    requestRender();
});
document.getElementById("btnZoomOut").addEventListener("click", () => {
    zoom = Math.max(0.15, zoom / 1.2);
    updateZoomUI();
    requestRender();
});
