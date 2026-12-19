// Page elements, board data, view position and icon loading.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

const canvas = document.getElementById("boardCanvas");
const ctx = canvas.getContext("2d");
const tooltip = document.getElementById("tooltip");
const connectionBadge = document.getElementById("connectionBadge");
const connectionText = document.getElementById("connectionText");
const pageTitleBadge = document.getElementById("pageTitleBadge");
const pageTitleText = document.getElementById("pageTitleText");
const pageBrowserMenu = document.getElementById("pageBrowserMenu");
const pageSearchInput = document.getElementById("pageSearchInput");
const chkLiveFollow = document.getElementById("chkLiveFollow");
const pageListContainer = document.getElementById("pageListContainer");
const pageSelectorWrapper = pageTitleBadge ? pageTitleBadge.closest(".page-selector-wrapper") : null;
const nodeCountElem = document.getElementById("nodeCount");
const wireCountElem = document.getElementById("wireCount");
const powerBalanceElem = document.getElementById("powerBalance");
const zoomLevelElem = document.getElementById("zoomLevel");
const lastUpdatedElem = document.getElementById("lastUpdated");
const btnUnitMode = document.getElementById("btnUnitMode");

let currentPageId = "";
let liveFollow = true;
let availablePages = [];
let currentUnitMode = localStorage.getItem("gtcalcboard_unit_mode") || "auto";

function updateUnitModeUI() {
    if (!btnUnitMode) return;
    const labels = {
        auto: "Unit: Auto",
        b: "Unit: B",
        mb: "Unit: mB"
    };
    btnUnitMode.textContent = labels[currentUnitMode] || "Unit: Auto";
}

if (btnUnitMode) {
    updateUnitModeUI();
    btnUnitMode.addEventListener("click", () => {
        if (currentUnitMode === "auto") {
            currentUnitMode = "b";
        } else if (currentUnitMode === "b") {
            currentUnitMode = "mb";
        } else {
            currentUnitMode = "auto";
        }
        localStorage.setItem("gtcalcboard_unit_mode", currentUnitMode);
        updateUnitModeUI();
        requestRender();
    });
}

let boardData = {
    version: 1,
    pageId: "",
    pageTitle: "Untitled Page",
    timestamp: Date.now(),
    viewport: { panX: 40.0, panY: 40.0, zoom: 1.0 },
    nodes: [],
    connections: [],
    frames: [],
    stickyNotes: []
};

let panX = 40.0;
let panY = 40.0;
let zoom = 1.0;
let isDragging = false;
let dragStartX = 0;
let dragStartY = 0;
let mouseX = 0;
let mouseY = 0;
let hoveredObject = null;
const iconCache = new Map();

function resizeCanvas() {
    const dpr = window.devicePixelRatio || 1;
    const rect = canvas.getBoundingClientRect();
    canvas.width = Math.max(100, Math.floor(rect.width * dpr));
    canvas.height = Math.max(100, Math.floor(rect.height * dpr));
    ctx.scale(dpr, dpr);
    requestRender();
}

window.addEventListener("resize", resizeCanvas);

function requestRender() {
    requestAnimationFrame(render);
}

function getIconImage(type, id) {
    if (!id) return null;
    const key = type + ":" + id;
    if (iconCache.has(key)) {
        return iconCache.get(key);
    }
    const img = new Image();
    const endpoint = type === "fluid" ? "/api/icon/fluid?id=" : "/api/icon/item?id=";
    img.src = endpoint + encodeURIComponent(id);
    img.onload = () => requestRender();
    img.onerror = () => {
        img.failed = true;
        setTimeout(() => {
            iconCache.delete(key);
        }, 2000);
        requestRender();
    };
    iconCache.set(key, img);
    return img;
}
