// The Overview panel on the left: what the page takes in, gives out, uses inside, voids, and its machines.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

const overviewPanel = document.getElementById("overview");
const overviewBody = document.getElementById("overviewBody");
const overviewFilter = document.getElementById("overviewFilter");
const btnOverviewFold = document.getElementById("btnOverviewFold");
const foldedSections = new Set(JSON.parse(localStorage.getItem("gregsheet_ov_folded") || "[\"inside\"]"));

function el(tag, className, text) {
    const e = document.createElement(tag);
    if (className) e.className = className;
    if (text !== undefined) e.textContent = text;
    return e;
}

function iconImg(type, id) {
    const img = el("img", "ov-icon");
    img.alt = "";
    img.src = (type === "FLUID" ? "/api/icon/fluid?id=" : "/api/icon/item?id=") + encodeURIComponent(id || "");
    img.onerror = () => { img.style.visibility = "hidden"; };
    return img;
}

function tierImg(tier) {
    const img = el("img", "tier");
    img.alt = tier;
    img.src = tierLabelUrl(tier);
    return img;
}

function renderOverview() {
    const ov = boardData.overview || {};
    const query = overviewFilter.value.trim().toLowerCase();
    const matches = name => !query || stripFormatting(name).toLowerCase().includes(query);
    overviewBody.replaceChildren();

    powerSection(ov, matches);
    stackSection("inputs", "INPUTS", C.input, ov.inputs, matches);
    stackSection("outputs", "OUTPUTS", C.output, ov.outputs, matches);
    stackSection("inside", "USED INSIDE", C.muted, ov.inside, matches);
    if (ov.voided && ov.voided.length > 0) stackSection("voided", "VOIDED", C.problem, ov.voided, matches);
    machineSection(ov, matches);
}

/** A folding section header. Returns whether the section is open. */
function sectionHeader(key, title, color, count, right) {
    const head = el("div", "ov-section-head");
    const open = !foldedSections.has(key);
    head.append(el("span", "ov-caret", open ? "▼" : "▶"));
    const name = el("span", "ov-name", title);
    name.style.color = color;
    head.append(name, el("span", "ov-count", String(count)), el("span", "ov-unit", right));
    head.addEventListener("click", () => {
        if (open) foldedSections.add(key);
        else foldedSections.delete(key);
        localStorage.setItem("gregsheet_ov_folded", JSON.stringify([...foldedSections]));
        renderOverview();
    });
    overviewBody.append(head);
    return open;
}

function stackSection(key, title, color, stacks, matches) {
    stacks = (stacks || []).filter(s => matches(s.displayName || s.id));
    if (!sectionHeader(key, title, color, stacks.length, rateUnit[0])) return;
    if (stacks.length === 0) {
        overviewBody.append(el("div", "ov-empty", "None"));
        return;
    }
    for (const s of stacks) {
        const row = el("div", "ov-row clickable");
        row.title = "Show the machines with this slot";
        const rate = el("span", "ov-rate", (s.ratePerSec > 0 ? "+" : "") + shortRate(s.ratePerSec, s.type));
        rate.style.color = color;
        row.append(iconImg(s.type, s.id), el("span", "ov-label", stripFormatting(s.displayName || s.id)), rate);
        row.addEventListener("click", () => focusNodes((boardData.nodes || []).filter(n =>
            [...(n.inputs || []), ...(n.outputs || [])].some(p => p.id === s.id))));
        overviewBody.append(row);
    }
}

/** Two rows, Power ("+6 EU/t · 0.19A" and the highest tier) and Steam ("+96 mB/t"): what is left over, or below 0 what is used from outside; then a line per voltage when there is more than one, and Made, Used and Ratio when the page does both. Like ClientGuiSummary.renderPowerSection. */
function powerSection(ov, matches) {
    const pools = (ov.power || []).filter(p => matches(p.steam ? "Steam" : "Power") || p.machines.some(m => matches(m.name)));
    if (pools.length === 0 || !sectionHeader("power", "POWER", C.wirePower, "", "")) return;
    for (const p of pools) {
        const amount = v => (v > 0 ? "+" : v < 0 ? "-" : "") + (p.steam ? formatRate(Math.abs(v), "FLUID") : compactNumber(Math.abs(v)) + " EU/t");
        const row = el("div", "ov-row clickable");
        row.title = p.machines.map(m => stripFormatting(m.name) + ": " + amount(m.amount)).join("\n");
        const value = el("span", "ov-rate", amount(p.left) + (p.steam ? "" : " · " + trimZeros((Math.abs(p.left) / ov.tierVoltage).toFixed(2)) + "A"));
        value.style.color = p.left >= 0 ? C.power : p.made > 0 ? C.problem : C.output;
        row.append(el("span", "ov-label", p.steam ? "Steam" : "Power"), value);
        if (!p.steam) row.append(tierImg(ov.tier));
        row.addEventListener("click", () => focusNodes((boardData.nodes || []).filter(n => p.nodes.includes(n.id))));
        overviewBody.append(row);
        for (const t of p.steam ? [] : ov.powerTiers || []) {
            const line = el("div", "ov-row clickable"), name = el("span", "ov-label");
            const number = el("span", "ov-rate", amount(t.left) + " · " + trimZeros((Math.abs(t.left) / t.voltage).toFixed(2)) + "A");
            line.title = t.machines.map(m => stripFormatting(m.name) + ": " + amount(m.amount)).join("\n");
            name.style.paddingLeft = "10px";
            name.append(tierImg(t.tier));
            number.style.color = t.left >= 0 ? C.power : C.output;
            line.append(name, number);
            line.addEventListener("click", () => focusNodes((boardData.nodes || []).filter(n => t.nodes.includes(n.id))));
            overviewBody.append(line);
        }
        const used = p.made - p.left, ratio = p.made / used;
        if (p.made <= 1e-4 || used <= 1e-4) continue;
        const share = Math.round((ratio >= 1 ? p.left / p.made : ratio) * 100) + (ratio >= 1 ? "% kept" : "% covered");
        for (const [label, text, color] of [["Made", amount(p.made), C.power], ["Used", amount(-used), C.output],
            ["Ratio", compactNumber(ratio) + " : 1 · " + share, ratio >= 1 ? C.text : C.problem]]) {
            const line = el("div", "ov-row"), name = el("span", "ov-label", label), number = el("span", "ov-rate", text);
            name.style.paddingLeft = "10px";
            name.style.color = C.muted;
            number.style.color = color;
            line.append(name, number);
            overviewBody.append(line);
        }
    }
}

/** Machines grouped by kind and tier, with their total count. */
function machineSection(ov, matches) {
    const groups = new Map();
    for (const n of boardData.nodes || []) {
        if (n.type === "JUNCTION" || !matches(n.title || "")) continue;
        const key = n.machineId + "|" + n.tier + "|" + n.title;
        if (!groups.has(key)) groups.set(key, { node: n, count: 0, eut: 0, nodes: [] });
        const g = groups.get(key);
        g.count += n.metrics && typeof n.metrics.machineCount === "number" ? n.metrics.machineCount : 1;
        g.eut += n.metrics && typeof n.metrics.eut === "number" ? n.metrics.eut : 0;
        g.nodes.push(n);
    }
    const total = [...groups.values()].reduce((sum, g) => sum + Math.ceil(g.count - 1e-9), 0);
    if (!sectionHeader("machines", "MACHINES", C.text, total, "")) return;

    for (const g of [...groups.values()].sort((a, b) => b.count - a.count)) {
        const row = el("div", "ov-row clickable");
        row.title = formatPower(g.eut) + " in total";
        row.append(iconImg("ITEM", g.node.machineId), el("span", "ov-label", stripFormatting(g.node.title || "Machine")));
        if (g.node.tier && g.node.type !== "COMPOUND") row.append(tierImg(g.node.tier));
        row.append(el("span", "ov-rate", formatCount(g.count)));
        row.addEventListener("click", () => focusNodes(g.nodes));
        overviewBody.append(row);
    }
}

/** Selects these machines and centres the view on them, keeping the zoom. */
function focusNodes(nodes) {
    if (nodes.length === 0) return;
    selectedNodeIds.clear();
    let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
    for (const n of nodes) {
        selectedNodeIds.add(n.id);
        minX = Math.min(minX, n.posX);
        minY = Math.min(minY, n.posY);
        maxX = Math.max(maxX, n.posX + n.width);
        maxY = Math.max(maxY, n.posY + n.height);
    }
    panX = canvas.clientWidth / 2 - (minX + maxX) / 2 * zoom;
    panY = canvas.clientHeight / 2 - (minY + maxY) / 2 * zoom;
    requestRender();
}

overviewFilter.addEventListener("input", renderOverview);

function setOverviewFolded(folded) {
    overviewPanel.classList.toggle("folded", folded);
    btnOverviewFold.textContent = folded ? "»" : "«";
    btnOverviewFold.title = folded ? "Show the Overview" : "Hide the Overview";
    localStorage.setItem("gregsheet_ov_hidden", folded ? "1" : "0");
    resizeCanvas();
}

btnOverviewFold.addEventListener("click", () => setOverviewFolded(!overviewPanel.classList.contains("folded")));
setOverviewFolded(localStorage.getItem("gregsheet_ov_hidden") === "1");
