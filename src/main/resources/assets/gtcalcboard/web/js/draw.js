// Draws the board: boxes, notes, wires, machines, slots, and number formats.
// The files in js/ are plain scripts loaded in order by index.html and share their top-level names.
"use strict";

/** The board's colours. The same values are in style.css. */
const C = {
    canvas: "#1c1c1e",
    dot: "#2c2c31",
    card: "#26272b",
    cardLine: "#3a3b41",
    hoverLine: "#5a5c64",
    slot: "#1d1d20",
    slotLine: "#34353a",
    text: "#e6e6e9",
    muted: "#9b9ba3",
    faint: "#6c6c74",
    input: "#7aa7ff",
    output: "#f2a65a",
    power: "#7fcf6a",
    problem: "#e5534b",
    module: "#a58bd8",
    wireItem: "#8a8f99",
    wireFluid: "#5fa8c8",
    wireStress: "#a58bd8"
};

/** Below this zoom, cards show only their machine and count. */
const LOD_ZOOM = 0.35;
/** From this zoom up, wires show their rate. */
const WIRE_LABEL_ZOOM = 0.6;

function font(px, weight) {
    return (weight || 400) + " " + px + "px \"Segoe UI\", system-ui, sans-serif";
}

function render() {
    const dpr = window.devicePixelRatio || 1;
    const w = canvas.width / dpr;
    const h = canvas.height / dpr;

    ctx.save();
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.fillStyle = C.canvas;
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.scale(dpr, dpr);
    drawGrid(w, h);

    ctx.translate(panX, panY);
    ctx.scale(zoom, zoom);
    ctx.imageSmoothingEnabled = false;
    ctx.textBaseline = "middle";

    drawFrames();
    drawStickyNotes();
    drawConnections();
    drawNodes();
    drawEditOverlay();

    ctx.restore();
}

function drawGrid(w, h) {
    let step = 24 * zoom;
    while (step < 12) step *= 2;
    const startX = (panX % step + step) % step;
    const startY = (panY % step + step) % step;
    ctx.fillStyle = C.dot;
    for (let x = startX; x < w; x += step) {
        for (let y = startY; y < h; y += step) {
            ctx.fillRect(Math.round(x), Math.round(y), 1.5, 1.5);
        }
    }
}

// ---- Small parts ----

function drawIcon(type, id, x, y, size) {
    const icon = getIconImage(type, id);
    if (icon && icon.complete && icon.naturalWidth > 0) {
        ctx.drawImage(icon, x, y, size, size);
        return true;
    }
    return false;
}

/** The machine's picture, or its initials when there is none. */
function drawMachineIcon(n, x, y, size) {
    if (drawIcon("item", n.machineId, x, y, size)) return;
    ctx.fillStyle = "#303036";
    roundRect(ctx, x, y, size, size, 3);
    ctx.fill();
    const initials = stripFormatting(n.title || "?").split(/\s+/).map(word => word[0]).join("").slice(0, 2).toUpperCase();
    drawText(initials, x + size / 2, y + size / 2 + 1, C.faint, size * 0.4, 700, "center");
}

function drawText(text, x, y, color, px, weight, align) {
    ctx.font = font(px, weight);
    ctx.fillStyle = color;
    ctx.textAlign = align || "left";
    ctx.fillText(text, x, y);
}

function hexToRgb(hex) {
    const v = parseInt(hex.slice(1), 16);
    return [(v >> 16) & 255, (v >> 8) & 255, v & 255];
}

function rgba(hex, alpha) {
    const [r, g, b] = hexToRgb(hex);
    return "rgba(" + r + "," + g + "," + b + "," + alpha + ")";
}

function colorOf(intColor, fallback) {
    return intColor ? "#" + (intColor & 0x00FFFFFF).toString(16).padStart(6, "0") : fallback;
}

/** A tier label like the GTNH wiki's: light body, thin grey border, shaded stripe of the tier colour, bold dark name. Returns its width. */
function drawTierChip(tier, x, yMid) {
    ctx.font = "700 8.5px Arial, \"Segoe UI\", sans-serif";
    const w = ctx.measureText(tier).width + 11;
    const y = yMid - 5.5;
    roundRect(ctx, x + 0.5, y + 0.5, w - 1, 11, 2);
    ctx.fillStyle = "#f8f9fa";
    ctx.fill();
    ctx.save();
    ctx.clip();
    const color = getTierColor(tier);
    const shade = ctx.createLinearGradient(x, 0, x + 3, 0);
    shade.addColorStop(0, shadeColor(color, 0.7));
    shade.addColorStop(1, color);
    ctx.fillStyle = shade;
    ctx.fillRect(x, y, 3, 12);
    ctx.restore();
    ctx.strokeStyle = "#a2a9b1";
    ctx.lineWidth = 0.75;
    ctx.stroke();
    ctx.fillStyle = "#202122";
    ctx.textAlign = "center";
    ctx.fillText(tier, x + 3 + (w - 3) / 2, yMid + 0.5);
    return w;
}

/** The colour made darker: 0.7 keeps 70%. */
function shadeColor(hex, keep) {
    const [r, g, b] = hexToRgb(hex);
    return "rgb(" + Math.round(r * keep) + "," + Math.round(g * keep) + "," + Math.round(b * keep) + ")";
}

function drawSlot(port, x, y) {
    ctx.fillStyle = C.slot;
    ctx.strokeStyle = C.slotLine;
    ctx.lineWidth = 1;
    ctx.fillRect(x, y, 16, 16);
    ctx.strokeRect(x + 0.5, y + 0.5, 15, 15);
    const isFluid = port.type === "FLUID";
    if (!drawIcon(isFluid ? "fluid" : "item", port.id, x + 1, y + 1, 14)) {
        ctx.fillStyle = isFluid ? C.wireFluid : C.faint;
        ctx.fillRect(x + 5, y + 5, 6, 6);
    }
}

function portColor(port) {
    if (port.type === "FLUID") return C.wireFluid;
    if (port.type === "STRESS") return C.wireStress;
    return C.wireItem;
}

function drawPortPin(x, y, color) {
    ctx.fillStyle = C.canvas;
    ctx.beginPath();
    ctx.arc(x, y, 3.5, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = color;
    ctx.beginPath();
    ctx.arc(x, y, 2.2, 0, Math.PI * 2);
    ctx.fill();
}

/** A rate without its time unit, for slot tags. */
function shortRate(rate, type) {
    const text = formatRate(rate, type);
    return text.endsWith(rateUnit[0]) ? text.slice(0, -rateUnit[0].length) : text;
}

/**
 * The tag next to an unwired slot: what the machine still needs (blue, minus) or makes too much of (amber, plus).
 * Drawn outside the card, pointing away from it.
 */
function drawSlotTag(port, isInput, pinX, pinY, outward) {
    const rate = Math.abs(port.ratePerSec || 0);
    if (rate < 1e-9) return;
    const text = (isInput ? "−" : "+") + shortRate(rate, port.type);
    const color = isInput ? C.input : C.output;
    ctx.font = font(10, 600);
    const w = ctx.measureText(text).width + 8;
    const x = outward > 0 ? pinX + 6 : pinX - 6 - w;
    roundRect(ctx, x, pinY - 7, w, 14, 2);
    ctx.fillStyle = C.canvas;
    ctx.fill();
    ctx.fillStyle = rgba(color, 0.12);
    ctx.fill();
    ctx.strokeStyle = rgba(color, 0.5);
    ctx.lineWidth = 1;
    ctx.stroke();
    ctx.fillStyle = color;
    ctx.textAlign = "left";
    ctx.fillText(text, x + 4, pinY + 0.5);
}

function isHoveredNode(n) {
    return hoveredObject && hoveredObject.type === "node" && hoveredObject.node.id === n.id;
}

function cardOutline(n, x, y, w, h) {
    const selected = isSelected(n.id);
    ctx.strokeStyle = selected ? SELECTED_COLOR : (isHoveredNode(n) ? C.hoverLine : C.cardLine);
    ctx.lineWidth = selected ? 1.5 : 1;
    roundRect(ctx, x + 0.5, y + 0.5, w - 1, h - 1, 2);
    ctx.stroke();
}

function formatCount(count) {
    return "×" + (Number.isInteger(count) ? count : trimZeros(count.toFixed(2)));
}

// ---- Boxes ----

function drawFrames() {
    for (const f of boardData.frames || []) {
        const color = colorOf(f.color, "#6c8ebf");
        ctx.save();
        if (f.isSharedMachine && f.viewMode === "EMBEDDED_PANEL") {
            drawSharedPanel(f, color);
        } else if (f.isSharedMachine && f.viewMode === "FOLDED_CARD") {
            drawSharedFoldedCard(f, color);
        } else {
            ctx.fillStyle = rgba(color, 0.06);
            ctx.strokeStyle = rgba(color, 0.45);
            ctx.lineWidth = 1;
            roundRect(ctx, f.posX + 0.5, f.posY + 0.5, f.width - 1, f.height - 1, 3);
            ctx.fill();
            ctx.stroke();
            drawText(truncateText(ctx, f.title || "Box", f.width - 16), f.posX + 8, f.posY + 12, rgba(color, 0.95), 11, 600);
        }
        ctx.restore();
    }
}

/** The header of a shared machine: icon, name, tier, count, how busy it is, and power. */
function drawSharedHeader(f, color, h) {
    ctx.fillStyle = C.card;
    roundRect(ctx, f.posX, f.posY, f.width, h, 2);
    ctx.fill();
    ctx.fillStyle = color;
    ctx.fillRect(f.posX, f.posY, 2, h);

    drawIcon("item", f.sharedMachineId, f.posX + 8, f.posY + 6, 16);
    let x = f.posX + 30;
    if (f.sharedTier) x += drawTierChip(f.sharedTier, x, f.posY + 14) + 6;
    ctx.font = font(11, 600);
    drawText(truncateText(ctx, f.sharedMachineName || f.title || "Shared machine", f.posX + f.width - x - 8), x, f.posY + 14, C.text, 11, 600);

    const duty = f.totalDuty || 0;
    const cap = f.targetCapacity || 1.0;
    const busy = (duty * 100).toFixed(0) + "% busy";
    drawText(formatCount(f.requiredMachines || 1), f.posX + 8, f.posY + 33, C.text, 12, 700);
    drawText(busy, f.posX + 44, f.posY + 33, duty > cap + 0.001 ? C.problem : C.muted, 10.5);
    drawText(formatPower(-(f.totalEUt || 0)), f.posX + f.width - 8, f.posY + 33, C.muted, 10.5, 400, "right");
}

function drawSharedPanel(f, color) {
    ctx.fillStyle = rgba(color, 0.05);
    ctx.strokeStyle = rgba(color, 0.5);
    ctx.lineWidth = 1;
    roundRect(ctx, f.posX + 0.5, f.posY + 0.5, f.width - 1, f.height - 1, 3);
    ctx.fill();
    ctx.stroke();
    drawSharedHeader(f, color, 44);
}

function drawSharedFoldedCard(f, color) {
    ctx.fillStyle = C.card;
    roundRect(ctx, f.posX, f.posY, f.width, f.height, 2);
    ctx.fill();
    ctx.strokeStyle = rgba(color, 0.7);
    ctx.lineWidth = 1;
    roundRect(ctx, f.posX + 0.5, f.posY + 0.5, f.width - 1, f.height - 1, 2);
    ctx.stroke();
    drawSharedHeader(f, color, 44);

    const ports = f.foldedPorts || {};
    (ports.inputs || []).forEach((port, i) => {
        const py = f.posY + 44 + i * 18 + 8;
        drawSlot(port, f.posX + 8, py - 8);
        drawText(formatRate(port.ratePerSec, port.type), f.posX + 28, py, C.muted, 10);
        drawPortPin(f.posX + 5, py, portColor(port));
    });
    (ports.outputs || []).forEach((port, i) => {
        const py = f.posY + 44 + i * 18 + 8;
        drawSlot(port, f.posX + f.width - 24, py - 8);
        drawText(formatRate(port.ratePerSec, port.type), f.posX + f.width - 28, py, C.muted, 10, 400, "right");
        drawPortPin(f.posX + f.width - 5, py, portColor(port));
    });
}

function drawStickyNotes() {
    for (const n of boardData.stickyNotes || []) {
        const color = colorOf(n.color, "#e0c060");
        ctx.save();
        ctx.fillStyle = "#26251f";
        ctx.fillRect(n.posX, n.posY, n.width, n.height);
        ctx.fillStyle = color;
        ctx.fillRect(n.posX, n.posY, 2, n.height);
        drawText(truncateText(ctx, n.title || "Note", n.width - 16), n.posX + 10, n.posY + 14, color, 12, 600);
        ctx.font = font(11);
        let lineY = n.posY + 32;
        for (const line of (n.content || "").split("\n")) {
            if (lineY > n.posY + n.height - 8) break;
            drawText(truncateText(ctx, line, n.width - 16), n.posX + 10, lineY, C.text, 11);
            lineY += 15;
        }
        ctx.restore();
    }
}

// ---- Wires ----

/** The wire as a list of points, in the board's Wire Style. Null if either end is missing. */
function wirePath(c) {
    let p1, fromDirX;
    if (c.fromFoldedFrame) {
        const frame = findFrame(c.fromFoldedFrame);
        if (!frame) return null;
        p1 = { x: frame.posX + frame.width - 5, y: frame.posY + 44 + (c.fromFoldedPortIndex || 0) * 18 + 8 };
        fromDirX = 1;
    } else {
        const node = findNode(c.fromNode);
        if (!node) return null;
        p1 = getNodeOutputPortPos(node, parsePortIndex(c.fromPort));
        fromDirX = node.isFlipped ? -1 : 1;
    }

    let p2, toDirX;
    if (c.toFoldedFrame) {
        const frame = findFrame(c.toFoldedFrame);
        if (!frame) return null;
        p2 = { x: frame.posX + 5, y: frame.posY + 44 + (c.toFoldedPortIndex || 0) * 18 + 8 };
        toDirX = -1;
    } else {
        const node = findNode(c.toNode);
        if (!node) return null;
        p2 = getNodeInputPortPos(node, parsePortIndex(c.toPort));
        toDirX = node.isFlipped ? 1 : -1;
    }

    return wirePoints(p1, p2, fromDirX, toDirX);
}

/** A sampled curve, or straight pieces with 90 (RIGHT_ANGLES) or 45 degree (CIRCUIT) bends, like ClientRender.Connections.path. */
function wirePoints(p1, p2, d1, d2) {
    const style = boardData.wireStyle || "CURVED";
    if (style === "CURVED") {
        const dx = Math.max(40, Math.abs(p2.x - p1.x) * 0.5);
        const c1 = p1.x + d1 * dx, c2 = p2.x + d2 * dx;
        const pts = [];
        for (let i = 0; i <= 24; i++) {
            const t = i / 24, u = 1 - t;
            const a = u * u * u, b = 3 * u * u * t, c = 3 * u * t * t, d = t * t * t;
            pts.push({ x: a * p1.x + b * c1 + c * c2 + d * p2.x, y: (a + b) * p1.y + (c + d) * p2.y });
        }
        return pts;
    }
    const STUB = 12, a = p1.x + STUB * d1, b = p2.x + STUB * d2;
    const pts = [p1];
    if (d1 === -d2 && (b - a) * d1 >= 0) {
        const m = (p1.x + p2.x) / 2, dy = Math.abs(p2.y - p1.y), span = (p2.x - p1.x) * d1;
        if (style !== "CIRCUIT") {
            pts.push({ x: m, y: p1.y }, { x: m, y: p2.y });
        } else if (dy <= span) {
            pts.push({ x: m - d1 * dy / 2, y: p1.y }, { x: m + d1 * dy / 2, y: p2.y });
        } else {
            const h = (b - a) * d1 / 2, s = Math.sign(p2.y - p1.y);
            pts.push({ x: a, y: p1.y }, { x: m, y: p1.y + s * h }, { x: m, y: p2.y - s * h }, { x: b, y: p2.y });
        }
    } else if (d1 === d2) {
        const x = d1 > 0 ? Math.max(a, b) : Math.min(a, b);
        pts.push({ x, y: p1.y }, { x, y: p2.y });
    } else {
        const ym = (p1.y + p2.y) / 2;
        pts.push({ x: a, y: p1.y }, { x: a, y: ym }, { x: b, y: ym }, { x: b, y: p2.y });
    }
    pts.push(p2);
    return pts;
}

/** The point a fraction f of the way along a list of points. */
function pointAlong(pts, f) {
    const lengths = pts.slice(1).map((p, i) => Math.hypot(p.x - pts[i].x, p.y - pts[i].y));
    let left = f * lengths.reduce((sum, l) => sum + l, 0);
    for (let i = 0; i < lengths.length; i++) {
        if (left <= lengths[i] || i === lengths.length - 1) {
            const t = lengths[i] > 0 ? Math.min(1, left / lengths[i]) : 0;
            return { x: pts[i].x + (pts[i + 1].x - pts[i].x) * t, y: pts[i].y + (pts[i + 1].y - pts[i].y) * t };
        }
        left -= lengths[i];
    }
}

function wireType(c) {
    if (c.unit === "L/s" || c.unit === "mB/s" || c.unit === "B/s") return "FLUID";
    if (c.unit === "su") return "STRESS";
    return "ITEM";
}

function drawConnections() {
    for (const c of boardData.connections || []) {
        if (c.isInternalFolded) continue;
        const pts = wirePath(c);
        if (!pts) continue;
        const selected = isWireSelected(c);
        const type = wireType(c);

        ctx.beginPath();
        ctx.moveTo(pts[0].x, pts[0].y);
        for (const p of pts.slice(1)) ctx.lineTo(p.x, p.y);
        ctx.strokeStyle = selected ? SELECTED_COLOR : portColor({ type });
        ctx.lineWidth = selected ? 2.5 : 1.5;
        ctx.stroke();

        if (zoom >= WIRE_LABEL_ZOOM || selected) {
            const mid = pointAlong(pts, 0.5);
            drawWireLabel(mid.x, mid.y, formatRate(c.flowRate, type), selected);
        }
    }
}

function drawWireLabel(x, y, text, selected) {
    ctx.font = font(10, 500);
    const w = ctx.measureText(text).width + 8;
    ctx.fillStyle = C.canvas;
    ctx.fillRect(x - w / 2, y - 7, w, 14);
    ctx.fillStyle = selected ? SELECTED_COLOR : C.muted;
    ctx.textAlign = "center";
    ctx.fillText(text, x, y + 0.5);
}

// ---- Machines ----

function drawNodes() {
    for (const n of boardData.nodes || []) {
        if (n.isFoldedInFrame) continue;
        ctx.save();
        if (n.isEmbedded) drawEmbeddedSubCard(n);
        else if (n.type === "JUNCTION") drawJunctionNode(n);
        else drawNodeCard(n);
        ctx.restore();
    }
}

function drawNodeCard(n) {
    const { w, h } = resolveNodeDimensions(n);
    const x = n.posX, y = n.posY;
    const count = n.metrics && typeof n.metrics.machineCount === "number" ? n.metrics.machineCount : 1;
    const isModule = n.type === "COMPOUND";

    ctx.fillStyle = C.card;
    roundRect(ctx, x, y, w, h, 2);
    ctx.fill();
    if (isModule || (n.metrics && n.metrics.isGenerator)) {
        ctx.fillStyle = isModule ? C.module : C.power;
        ctx.fillRect(x + 1, y + 1, w - 2, 2);
    }
    cardOutline(n, x, y, w, h);

    if (zoom < LOD_ZOOM) {
        const size = Math.min(40, h - 26);
        drawMachineIcon(n, x + (w - size) / 2, y + (h - size) / 2 - 8, size);
        drawText(formatCount(count), x + w / 2, y + h - 12, C.text, 16, 700, "center");
        return;
    }

    // Top strip: tier and name.
    let tx = x + 5;
    if (n.tier && !isModule) tx += drawTierChip(n.tier, tx, y + 10) + 5;
    ctx.font = font(10);
    drawText(truncateText(ctx, stripFormatting(n.title || "Machine"), x + w - 5 - tx), tx, y + 10, C.muted, 10);

    // Middle: the machine and how many.
    const middleTop = y + CARD.top;
    const iconY = middleTop + Math.max(1, (h - CARD.top - 56) / 2);
    drawMachineIcon(n, x + (w - 32) / 2, iconY, 32);
    drawText(formatCount(count), x + w / 2, iconY + 44, C.text, 18, 700, "center");

    // Slots on the edges, and tags for the unwired ones.
    const ports = [[n.inputs || [], true], [n.outputs || [], false]];
    for (const [list, isInput] of ports) {
        list.forEach((port, i) => {
            const pin = isInput ? getNodeInputPortPos(n, i) : getNodeOutputPortPos(n, i);
            const onLeft = pin.x === x;
            drawSlot(port, onLeft ? x + 3 : x + w - 19, pin.y - 8);
            drawPortPin(pin.x, pin.y, portColor(port));
            if (!port.wired) drawSlotTag(port, isInput, pin.x, pin.y, onLeft ? -1 : 1);
        });
    }
}

/** A recipe inside a shared machine panel: a slim row with its slots and rates. */
function drawEmbeddedSubCard(n) {
    const { w, h } = resolveNodeDimensions(n);
    const x = n.posX, y = n.posY;
    ctx.fillStyle = C.card;
    roundRect(ctx, x, y, w, h, 2);
    ctx.fill();
    cardOutline(n, x, y, w, h);

    ctx.font = font(10);
    drawText(truncateText(ctx, stripFormatting(n.recipeName || n.title || "Recipe"), w - 60), x + 6, y + 8, C.muted, 10);
    const count = n.metrics && typeof n.metrics.machineCount === "number" ? n.metrics.machineCount : 1;
    drawText(formatCount(count), x + w - 6, y + 8, C.text, 10, 700, "right");

    (n.inputs || []).forEach((port, i) => {
        const pin = getNodeInputPortPos(n, i);
        drawIcon(port.type === "FLUID" ? "fluid" : "item", port.id, x + 8, pin.y - 7, 14);
        drawText(formatRate(port.ratePerSec, port.type), x + 25, pin.y, C.muted, 9.5);
        drawPortPin(pin.x, pin.y, portColor(port));
    });
    (n.outputs || []).forEach((port, i) => {
        const pin = getNodeOutputPortPos(n, i);
        drawIcon(port.type === "FLUID" ? "fluid" : "item", port.id, x + w - 22, pin.y - 7, 14);
        drawText(formatRate(port.ratePerSec, port.type), x + w - 25, pin.y, C.muted, 9.5, 400, "right");
        drawPortPin(pin.x, pin.y, portColor(port));
    });
}

function drawJunctionNode(n) {
    const { w, h } = resolveNodeDimensions(n);
    ctx.fillStyle = C.card;
    roundRect(ctx, n.posX, n.posY, w, h, 2);
    ctx.fill();
    cardOutline(n, n.posX, n.posY, w, h);

    const stack = (n.outputs && n.outputs[0]) || (n.inputs && n.inputs[0]);
    if (!stack || !drawIcon(stack.type === "FLUID" ? "fluid" : "item", stack.id, n.posX + (w - 20) / 2, n.posY + (h - 20) / 2, 20)) {
        drawText("↔", n.posX + w / 2, n.posY + h / 2, C.muted, 13, 600, "center");
    }
    const color = stack ? portColor(stack) : C.wireItem;
    const pIn = getNodeInputPortPos(n, 0);
    const pOut = getNodeOutputPortPos(n, 0);
    drawPortPin(pIn.x, pIn.y, color);
    drawPortPin(pOut.x, pOut.y, color);

    if (n.linkedSource) drawLinkedBadge(n);
}

function resolveLinkedBadgeVisual(n) {
    const ls = n.linkedSource;
    if (!ls) return null;
    if (ls.isBroken) return { text: "Broken link", color: C.problem };
    if (ls.isCircular) return { text: "Link loop", color: C.module };
    if (ls.isStarved) {
        const bound = (n.outputs && n.outputs[0]) || (n.inputs && n.inputs[0]);
        return { text: formatRate(ls.allocatedInputRate || 0, bound?.type) + " / " + formatRate(ls.demandRate || 0, bound?.type), color: C.output };
    }
    return { text: "→ " + (ls.pageName || ls.pageId || "Page"), color: C.input };
}

function getLinkedBadgeBounds(n) {
    if (!n || !n.linkedSource) return null;
    const visual = resolveLinkedBadgeVisual(n);
    if (!visual) return null;
    ctx.save();
    ctx.font = font(10, 600);
    const tw = ctx.measureText(visual.text).width;
    ctx.restore();
    const badgeW = Math.max(36, tw + 8);
    return { x: n.posX + (n.width || 32) / 2 - badgeW / 2, y: n.posY - 17, w: badgeW, h: 14, visual };
}

function drawLinkedBadge(n) {
    const b = getLinkedBadgeBounds(n);
    if (!b) return;
    const hovered = hoveredObject && hoveredObject.type === "linked_badge" && hoveredObject.node.id === n.id;
    ctx.fillStyle = rgba(b.visual.color, hovered ? 0.25 : 0.12);
    ctx.strokeStyle = rgba(b.visual.color, hovered ? 0.9 : 0.5);
    ctx.lineWidth = 1;
    roundRect(ctx, b.x, b.y, b.w, b.h, 2);
    ctx.fill();
    ctx.stroke();
    drawText(b.visual.text, b.x + 4, b.y + 7.5, b.visual.color, 10, 600);
}

// ---- Numbers ----

function trimZeros(valStr) {
    if (!valStr || !valStr.includes(".")) return valStr;
    return valStr.replace(/(\.\d*?[1-9])0+$/g, "$1").replace(/\.0+$/g, "");
}

/** 1234 → 1.23k, 0.25 → 0.25. */
function compactNumber(abs) {
    if (abs >= 1e9) return trimZeros((abs / 1e9).toFixed(2)) + "G";
    if (abs >= 1e6) return trimZeros((abs / 1e6).toFixed(2)) + "M";
    if (abs >= 1e4) return trimZeros((abs / 1e3).toFixed(2)) + "k";
    if (abs >= 100) return trimZeros(abs.toFixed(1));
    if (abs >= 1) return trimZeros(abs.toFixed(2));
    return trimZeros(abs.toFixed(3));
}

/** A fluid amount in mB, in the chosen fluid unit, without a time unit. */
function formatFluidAmount(mb, mode = currentUnitMode) {
    if (typeof mb !== "number" || isNaN(mb)) mb = 0;
    const sign = mb < 0 ? "-" : "";
    const abs = Math.abs(mb);
    if (mode === "b" || (mode !== "mb" && abs >= 1000)) return sign + compactNumber(abs / 1000) + " B";
    return sign + compactNumber(abs) + " mB";
}

function formatFluidRate(val) {
    return formatFluidAmount((val || 0) * rateUnit[1]) + rateUnit[0];
}

function formatItemRate(val) {
    if (typeof val !== "number" || isNaN(val)) val = 0;
    const scaled = val * rateUnit[1];
    return (scaled < 0 ? "-" : "") + compactNumber(Math.abs(scaled)) + rateUnit[0];
}

function formatStressRate(val) {
    if (typeof val !== "number" || isNaN(val)) val = 0;
    return (val < 0 ? "-" : "") + compactNumber(Math.abs(val)) + " SU";
}

function formatRate(val, type) {
    if (type === "FLUID") return formatFluidRate(val);
    if (type === "STRESS") return formatStressRate(val);
    return formatItemRate(val);
}

/** What one recipe run takes or makes of a slot. */
function formatAmount(port) {
    return port.type === "FLUID" ? formatFluidAmount(port.amount) : String(port.amount);
}

function formatPower(eut) {
    if (typeof eut !== "number" || isNaN(eut) || eut === 0) return "0 EU/t";
    return (eut < 0 ? "-" : "+") + compactNumber(Math.abs(eut)) + " EU/t";
}

// ---- Helpers ----

function roundRect(ctx, x, y, width, height, radius) {
    if (typeof radius === "undefined") radius = 2;
    if (typeof radius === "number") radius = [radius, radius, radius, radius];
    ctx.beginPath();
    ctx.moveTo(x + radius[0], y);
    ctx.lineTo(x + width - radius[1], y);
    ctx.quadraticCurveTo(x + width, y, x + width, y + radius[1]);
    ctx.lineTo(x + width, y + height - radius[2]);
    ctx.quadraticCurveTo(x + width, y + height, x + width - radius[2], y + height);
    ctx.lineTo(x + radius[3], y + height);
    ctx.quadraticCurveTo(x, y + height, x, y + height - radius[3]);
    ctx.lineTo(x, y + radius[0]);
    ctx.quadraticCurveTo(x, y, x + radius[0], y);
    ctx.closePath();
}

function stripFormatting(text) {
    if (!text) return "";
    return String(text).replace(/§\s*[0-9a-fk-or]/gi, "").replace(/\s{2,}/g, " ").trim();
}

/** Uses the current ctx.font. */
function truncateText(ctx, text, maxW) {
    if (!text) return "";
    if (ctx.measureText(text).width <= maxW) return text;
    let truncated = text;
    while (truncated.length > 1 && ctx.measureText(truncated + "…").width > maxW) {
        truncated = truncated.slice(0, -1);
    }
    return truncated + "…";
}

/** Tier colours as on the GTNH wiki's tier labels. The game uses the same (ClientGui.Theme.tier). */
function getTierColor(tier) {
    return {
        ULV: "#c8c8c8", LV: "#8c8c8c", MV: "#ff8c1a", HV: "#ffd21e", EV: "#555555",
        IV: "#3d5afe", LuV: "#f02cf0", ZPM: "#2ec8c8", UV: "#1e8c1e", UHV: "#8b1a1a",
        UEV: "#7a1f8c", UIV: "#1a1ab4", UXV: "#ff5a1f", OpV: "#d22828", MAX: "#bdb76b"
    }[tier] || "#9b9ba3";
}
