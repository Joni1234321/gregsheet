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
const zoomLevelElem = document.getElementById("zoomLevel");
const btnUnitMode = document.getElementById("btnUnitMode");
const rateTabs = document.getElementById("rateTabs");

let currentPageId = "";
let liveFollow = true;
let availablePages = [];
let currentUnitMode = localStorage.getItem("gtcalcboard_unit_mode") || "auto";

/** The same rate units as the in-game top bar. Rates arrive per second. */
const RATE_UNITS = [["/t", 0.05], ["/s", 1], ["/min", 60], ["/h", 3600], ["/d", 86400]];
let rateUnit = RATE_UNITS.find(u => u[0] === localStorage.getItem("gtcalcboard_rate_unit")) || RATE_UNITS[1];

function updateUnitModeUI() {
    btnUnitMode.textContent = { auto: "Fluid: Auto", b: "Fluid: B", mb: "Fluid: mB" }[currentUnitMode] || "Fluid: Auto";
    for (const tab of rateTabs.children) tab.classList.toggle("on", tab.textContent === rateUnit[0]);
}

btnUnitMode.addEventListener("click", () => {
    currentUnitMode = { auto: "b", b: "mb" }[currentUnitMode] || "auto";
    localStorage.setItem("gtcalcboard_unit_mode", currentUnitMode);
    unitsChanged();
});

for (const unit of RATE_UNITS) {
    const tab = document.createElement("button");
    tab.className = "tb";
    tab.textContent = unit[0];
    tab.addEventListener("click", () => {
        rateUnit = unit;
        localStorage.setItem("gtcalcboard_rate_unit", unit[0]);
        unitsChanged();
    });
    rateTabs.appendChild(tab);
}

function unitsChanged() {
    updateUnitModeUI();
    renderOverview();
    requestRender();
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
