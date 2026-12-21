// Page elements, board data, view position and icon loading.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

/** Settings the browser kept under the mod's old id. */
for (const key of Object.keys(localStorage).filter(k => k.startsWith("gtcalcboard_"))) {
    localStorage.setItem(key.replace("gtcalcboard", "gregsheet"), localStorage.getItem(key));
    localStorage.removeItem(key);
}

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
const rateUnitSelect = document.getElementById("rateUnitSelect");
const btnSlowRates = document.getElementById("btnSlowRates");

let currentPageId = "";
let liveFollow = true;
let availablePages = [];
let currentUnitMode = localStorage.getItem("gregsheet_unit_mode") || "auto";

/** The same rate units as the in-game top bar. Rates arrive per second. */
const RATE_UNITS = [["/t", 0.05], ["/s", 1], ["/min", 60], ["/h", 3600], ["/d", 86400]];
let rateUnit = RATE_UNITS.find(u => u[0] === localStorage.getItem("gregsheet_rate_unit")) || RATE_UNITS[1];
/** A rate below one per time unit shows as "1/15s" instead of "0.067/s". */
let slowRatesAsTime = localStorage.getItem("gregsheet_slow_rates") !== "off";

function updateUnitModeUI() {
    btnUnitMode.textContent = { auto: "Fluid: Auto", b: "Fluid: B", mb: "Fluid: mB" }[currentUnitMode] || "Fluid: Auto";
    rateUnitSelect.value = rateUnit[0];
    btnSlowRates.textContent = slowRatesAsTime ? "Slow: 1/15s" : "Slow: 0.067/s";
}

btnUnitMode.addEventListener("click", () => {
    currentUnitMode = { auto: "b", b: "mb" }[currentUnitMode] || "auto";
    localStorage.setItem("gregsheet_unit_mode", currentUnitMode);
    unitsChanged();
});

for (const unit of RATE_UNITS) rateUnitSelect.add(new Option(unit[0], unit[0]));
rateUnitSelect.addEventListener("change", () => {
    rateUnit = RATE_UNITS.find(u => u[0] === rateUnitSelect.value);
    localStorage.setItem("gregsheet_rate_unit", rateUnit[0]);
    unitsChanged();
});

btnSlowRates.addEventListener("click", () => {
    slowRatesAsTime = !slowRatesAsTime;
    localStorage.setItem("gregsheet_slow_rates", slowRatesAsTime ? "on" : "off");
    unitsChanged();
});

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
    connections: []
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
