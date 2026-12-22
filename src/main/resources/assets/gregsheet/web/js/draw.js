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
    voided: "#c084fc",
    formula: "#7fd1c2",
    wireItem: "#8a8f99",
    wireFluid: "#5fa8c8",
    wirePower: "#f2d03b",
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
    if (n.machineFluid ? drawIcon("fluid", n.machineFluid, x, y, size) : drawIcon("item", n.machineId, x, y, size)) return;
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

/** The address of a tier label's picture, drawn by the game in the design picked in its Settings (ClientTierLabels). */
const tierLabelUrl = tier => "/api/tier?name=" + tier + "&design=" + (boardData.tierLabels || "WIKI");
const chipW = () => boardData.tierLabelWidth || 24;
const tierImages = new Map();

/** Draws a tier label. Returns its width. */
function drawTierChip(tier, x, yMid) {
    const url = tierLabelUrl(tier);
    if (!tierImages.has(url)) {
        const img = new Image();
        img.onload = requestRender;
        img.src = url;
        tierImages.set(url, img);
    }
    const img = tierImages.get(url);
    if (img.complete && img.naturalWidth) {
        ctx.save();
        ctx.imageSmoothingEnabled = true;
        ctx.imageSmoothingQuality = "high";
        ctx.drawImage(img, x, yMid - 5, chipW(), 10);
        ctx.restore();
    }
    return chipW();
}

function portColor(port) {
    if (port.type === "FLUID") return C.wireFluid;
    if (port.type === "POWER") return C.wirePower;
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

/** A rate without its time unit, for the Overview. */
function shortRate(rate, type) {
    const text = formatRate(rate, type);
    return text.endsWith(rateUnit[0]) ? text.slice(0, -rateUnit[0].length) : text;
}

function isHoveredNode(n) {
    return hoveredObject && hoveredObject.type === "node" && hoveredObject.node.id === n.id;
}

function cardOutline(n, x, y, w, h) {
    const selected = isSelected(n.id), stopped = n.reason && n.reason.kind !== "SHORT";
    ctx.strokeStyle = selected ? SELECTED_COLOR : stopped ? C.problem : (isHoveredNode(n) ? C.hoverLine : C.cardLine);
    ctx.lineWidth = selected ? 1.5 : 1;
    roundRect(ctx, x + 0.5, y + 0.5, w - 1, h - 1, 2);
    ctx.stroke();
    if (!n.reason || n.reason.kind !== "DEAD_LOOP") return;
    ctx.strokeStyle = C.problem;
    roundRect(ctx, x - 1.5, y - 1.5, w + 3, h + 3, 3);
    ctx.stroke();
}

/** The reason bar's colour: grey when only part of a machine is spare, amber when short, red when stopped. Like ClientRenderCard.reasonColor. */
function reasonColor(r) {
    return r.spare ? C.muted : r.kind === "SHORT" ? C.output : C.problem;
}

/** The bar along a slow card's foot, "62% · short Iron Dust" or "0.33 machines spare"; only the colour when zoomed far out. Like ClientRenderCard.renderReason. */
function drawReasonBar(n, x, y, w, lod) {
    const color = reasonColor(n.reason);
    ctx.globalAlpha = lod ? 1 : 0.19;
    ctx.fillStyle = color;
    ctx.fillRect(x + 1, y, w - 2, 10);
    ctx.globalAlpha = 1;
    if (lod) return;
    ctx.fillRect(x + 1, y, w - 2, 1);
    ctx.font = font(9.5);
    drawText(truncateText(ctx, n.reason.text, w - 8), x + 4, y + 5.5, color, 9.5);
}

/** Like Numbers.formatCount: 2 decimals, 4 below 0.1, so that a small count never reads 0. */
function formatCount(count) {
    return "×" + (Number.isInteger(count) ? count : trimZeros(count.toFixed(count < 0.1 ? 4 : 2)));
}

// ---- Wires ----

/** The wire's two slot positions and the sides they face. Null if either end is missing. */
function wireEnds(c) {
    const from = findNode(c.fromNode);
    const to = findNode(c.toNode);
    if (!from || !to) return null;
    return { p1: getNodeOutputPortPos(from, parsePortIndex(c.fromPort)), p2: getNodeInputPortPos(to, parsePortIndex(c.toPort)), d1: from.isFlipped ? -1 : 1, d2: to.isFlipped ? 1 : -1 };
}

/** The wire as a list of points, in the board's Wire Style, on the lane or round the cards as the last drawing gave it. Null if either end is missing. */
function wirePath(c) {
    if (c._route) return c._route;
    const e = wireEnds(c);
    return e && wirePoints(e.p1, e.p2, e.d1, e.d2, c._lane);
}

const STUB = 12, LANE_GAP = 6;

/** Wires from the same output share a source. */
function wireSource(c) { return c.fromNode + "#" + c.fromPort; }

/**
 * Gives each wire the x where it runs up or down (c._lane), so wires from different outputs never share a line:
 * halfway if that is free, else the nearest free spot to either side within the stubs. Like ClientRender.Connections.lanes.
 */
function assignLanes(conns) {
    const items = [];
    for (const c of conns) {
        c._lane = undefined;
        const e = (boardData.wireStyle || "CURVED") === "CURVED" ? null : wireEnds(c);
        if (!e) continue;
        const a = e.p1.x + STUB * e.d1, b = e.p2.x + STUB * e.d2;
        if (!(e.d1 === -e.d2 && (b - a) * e.d1 >= 0) || Math.abs(e.p2.y - e.p1.y) < 0.5) continue;
        items.push({ c, a, b, m: (e.p1.x + e.p2.x) / 2, y0: Math.min(e.p1.y, e.p2.y), y1: Math.max(e.p1.y, e.p2.y) });
    }
    items.sort((u, v) => u.m - v.m);
    const placed = [];
    for (const it of items) {
        const src = wireSource(it.c), lo = Math.min(it.a, it.b), hi = Math.max(it.a, it.b);
        it.c._lane = it.m;
        for (let k = 0; k <= 16; k++) {
            const x = it.m + Math.floor((k + 1) / 2) * LANE_GAP * (k % 2 ? 1 : -1);
            if (x < lo || x > hi) continue;
            if (placed.every(p => p.src === src || Math.abs(p.x - x) >= LANE_GAP || p.y0 >= it.y1 + 2 || p.y1 <= it.y0 - 2)) { it.c._lane = x; break; }
        }
        placed.push({ src, x: it.c._lane, y0: it.y0, y1: it.y1 });
    }
}

/** A sampled curve, or straight pieces with 90 (RIGHT_ANGLES) or 45 degree (CIRCUIT) bends, like ClientRender.Connections.path. lane is where it runs up or down. */
function wirePoints(p1, p2, d1, d2, lane) {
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
    const a = p1.x + STUB * d1, b = p2.x + STUB * d2;
    const pts = [p1];
    if (d1 === -d2 && (b - a) * d1 >= 0) {
        const m = lane ?? (p1.x + p2.x) / 2;
        if (style !== "CIRCUIT") {
            pts.push({ x: m, y: p1.y }, { x: m, y: p2.y });
        } else {
            // 45 degree slants into and out of the lane while there is room before the stubs, straight up or down between them.
            const s = Math.sign(p2.y - p1.y), h = Math.min(Math.abs(p2.y - p1.y) / 2, (m - a) * d1, (b - m) * d1);
            pts.push({ x: m - d1 * h, y: p1.y }, { x: m, y: p1.y + s * h }, { x: m, y: p2.y - s * h }, { x: m + d1 * h, y: p2.y });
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

// ---- Wires round cards: a wire whose plain shape runs through a card goes round it. Like CoreLayout.Router and ClientRender.Wires.shapes. ----

const CELL = 10, ROUTE_PAD = 12, MARGIN = 5, MAX_CELLS = 40000, MAX_STEPS = 20000;
/** Headings: east, then clockwise in 45 degree steps. Right Angles and Curved use the even ones. */
const DX = [1, 1, 0, -1, -1, -1, 0, 1], DY = [0, 1, 1, 1, 0, -1, -1, -1];
/** Routes kept between frames, by wire: what each was worked out for, and its points (null where no way was found). */
const routeCache = new Map();
const cellOf = v => Math.floor(v / CELL);

/** Whether piece a-b runs through the inside of card r (x, y, w, h), by clipping it to the card. Slots on its edge do not count. */
function crossesCard(a, b, r) {
    let t0 = 0, t1 = 1;
    const dir = [a.x - b.x, b.x - a.x, a.y - b.y, b.y - a.y], room = [a.x - r[0] - 1, r[0] + r[2] - 1 - a.x, a.y - r[1] - 1, r[1] + r[3] - 1 - a.y];
    for (let i = 0; i < 4; i++) {
        if (dir[i] === 0) {
            if (room[i] < 0) return false;
            continue;
        }
        const t = room[i] / dir[i];
        if (dir[i] < 0) t0 = Math.max(t0, t);
        else t1 = Math.min(t1, t);
        if (t0 > t1) return false;
    }
    return true;
}

/** Notes the cells a path runs through as taken by its output, where no other output has them yet. */
function markTaken(pts, src, taken) {
    for (let k = 1; k < pts.length; k++) {
        const a = pts[k - 1], b = pts[k], len = Math.hypot(b.x - a.x, b.y - a.y);
        for (let t = 0; t < len; t += CELL / 2) {
            const key = cellOf(a.x + (b.x - a.x) * t / len) + "," + cellOf(a.y + (b.y - a.y) * t / len);
            if (!taken.has(key)) taken.set(key, src);
        }
    }
}

function heapPush(h, f, s) {
    h.push([f, s]);
    for (let i = h.length - 1, p = (i - 1) >> 1; i > 0 && h[p][0] > h[i][0]; i = p, p = (i - 1) >> 1) [h[p], h[i]] = [h[i], h[p]];
}

function heapPop(h) {
    const top = h[0], last = h.pop();
    if (!h.length) return top;
    h[0] = last;
    for (let i = 0; ;) {
        const l = 2 * i + 1, r = l + 1;
        let m = i;
        if (l < h.length && h[l][0] < h[m][0]) m = l;
        if (r < h.length && h[r][0] < h[m][0]) m = r;
        if (m === i) return top;
        [h[m], h[i]] = [h[i], h[m]];
        i = m;
    }
}

/**
 * Corner points from slot p1 (facing d1: 1 right, -1 left) to slot p2 (facing d2), round the cards and off cells another output's wire runs through,
 * by A* on a 10-unit grid. Null when there is no way within the caps. Like CoreLayout.Router.route.
 */
function routeAround(p1, d1, p2, d2, cards, taken, src, budget, style) {
    const eight = style === "CIRCUIT", sx = cellOf(p1.x + STUB * d1), sy = cellOf(p1.y), ex = cellOf(p2.x + STUB * d2), ey = cellOf(p2.y);
    let ox = Math.min(sx, ex) - ROUTE_PAD, oy = Math.min(sy, ey) - ROUTE_PAD, mx = Math.max(sx, ex) + ROUTE_PAD, my = Math.max(sy, ey) + ROUTE_PAD;
    for (const r of cards) {
        ox = Math.min(ox, cellOf(r[0]) - 2);
        oy = Math.min(oy, cellOf(r[1]) - 2);
        mx = Math.max(mx, cellOf(r[0] + r[2]) + 2);
        my = Math.max(my, cellOf(r[1] + r[3]) + 2);
    }
    const w = mx - ox + 1, h = my - oy + 1;
    if (w * h > MAX_CELLS) return null;
    // Per cell: 0 free, 1 another output's wire runs there, 2 inside a card.
    const kind = new Uint8Array(w * h);
    for (let j = 0; j < h; j++) {
        for (let i = 0; i < w; i++) {
            const t = taken.get((ox + i) + "," + (oy + j));
            if (t !== undefined && t !== src) kind[j * w + i] = 1;
        }
    }
    for (const r of cards) {
        const i0 = Math.max(0, Math.ceil((r[0] - MARGIN) / CELL - 0.5) - ox), i1 = Math.min(w - 1, Math.floor((r[0] + r[2] + MARGIN) / CELL - 0.5) - ox);
        const j0 = Math.max(0, Math.ceil((r[1] - MARGIN) / CELL - 0.5) - oy), j1 = Math.min(h - 1, Math.floor((r[1] + r[3] + MARGIN) / CELL - 0.5) - oy);
        for (let j = j0; j <= j1; j++) for (let i = i0; i <= i1; i++) kind[j * w + i] = 2;
    }
    const start = (sy - oy) * w + sx - ox, goal = (ey - oy) * w + ex - ox, first = start * 8 + (d1 > 0 ? 0 : 4), last = d2 > 0 ? 4 : 0;
    kind[start] = kind[goal] = 0;
    const g = new Float64Array(w * h * 8).fill(Infinity), from = new Int32Array(w * h * 8), done = new Uint8Array(w * h * 8), open = [];
    g[first] = 0;
    heapPush(open, 0, first);
    for (let left = MAX_STEPS; open.length && left > 0; left--, budget.steps--) {
        const s = heapPop(open)[1], c = s >> 3, hd = s & 7, cx = c % w, cy = (c - cx) / w;
        if (c === goal && hd === last) {
            const cells = [];
            for (let t = s; t !== first; t = from[t]) cells.push(t >> 3);
            cells.push(start);
            cells.reverse();
            return straighten([p1, ...cells.map(k => ({ x: (k % w + ox + 0.5) * CELL, y: (Math.floor(k / w) + oy + 0.5) * CELL })), p2]);
        }
        if (done[s]) continue;
        done[s] = 1;
        for (let nh = 0; nh < 8; nh += eight ? 1 : 2) {
            const turn = Math.min(Math.abs(nh - hd), 8 - Math.abs(nh - hd)), nx = cx + DX[nh], ny = cy + DY[nh];
            // No sharp turns, no cards, and no slant across a card's corner.
            if (turn > 2 || nx < 0 || ny < 0 || nx >= w || ny >= h || kind[ny * w + nx] === 2 || nh % 2 && (kind[cy * w + nx] === 2 || kind[ny * w + cx] === 2)) continue;
            const n = (ny * w + nx) * 8 + nh, dx = Math.abs(nx + ox - ex), dy = Math.abs(ny + oy - ey);
            const cost = g[s] + (nh % 2 ? 1.4142 : 1) + (kind[ny * w + nx] === 1 ? 3 : 0) + [0, 1.5, 4][turn];
            if (cost >= g[n]) continue;
            g[n] = cost;
            from[n] = s;
            heapPush(open, cost + (eight ? Math.max(dx, dy) + 0.4142 * Math.min(dx, dy) : dx + dy), n);
        }
    }
    return null;
}

/** Puts the first and last runs of a path through cell middles on the slots' heights, keeps slants at 45 degrees and keeps only the corners. Null when it is one run. */
function straighten(p) {
    const n = p.length, y1 = p[0].y, y2 = p[n - 1].y, y0 = p[1].y, ym = p[n - 2].y;
    let a = 1, b = n - 2;
    while (a < n - 1 && p[a].y === y0) a++;
    while (b > 0 && p[b].y === ym) b--;
    if (a === n - 1) return null;
    for (let k = 1; k < a; k++) p[k].y = y1;
    for (let k = b + 1; k < n - 1; k++) p[k].y = y2;
    if (p[a].x !== p[a - 1].x) p[a - 1].x = p[a].x - Math.sign(p[a].x - p[a - 1].x) * Math.abs(p[a].y - y1);
    if (p[b + 1].x !== p[b].x) p[b + 1].x = p[b].x + Math.sign(p[b + 1].x - p[b].x) * Math.abs(p[b].y - y2);
    const q = [];
    for (const pt of p) {
        const m = q.length;
        if (m && Math.abs(pt.x - q[m - 1].x) < 0.01 && Math.abs(pt.y - q[m - 1].y) < 0.01) continue;
        // A point in line with the two before it replaces the middle one.
        if (m > 1 && Math.abs((q[m - 1].x - q[m - 2].x) * (pt.y - q[m - 1].y) - (q[m - 1].y - q[m - 2].y) * (pt.x - q[m - 1].x)) < 0.5) q.pop();
        q.push(pt);
    }
    return q;
}

/** Rounds each corner into a short curve, for the Curved style. */
function smoothCorners(p) {
    const q = [p[0]];
    for (let k = 1; k < p.length - 1; k++) {
        const c = p[k], A = p[k - 1], B = p[k + 1], la = Math.hypot(A.x - c.x, A.y - c.y), lb = Math.hypot(B.x - c.x, B.y - c.y), r = Math.min(14, la / 2, lb / 2);
        const ax = c.x + (A.x - c.x) / la * r, ay = c.y + (A.y - c.y) / la * r, bx = c.x + (B.x - c.x) / lb * r, by = c.y + (B.y - c.y) / lb * r;
        for (let i = 0; i <= 5; i++) {
            const t = i / 5, u = 1 - t;
            q.push({ x: u * u * ax + 2 * u * t * c.x + t * t * bx, y: u * u * ay + 2 * u * t * c.y + t * t * by });
        }
    }
    q.push(p[p.length - 1]);
    return q;
}

/**
 * Gives each wire whose plain shape runs through a card a way round the cards (c._route), kept until its ends or the cards near it change.
 * When one frame's searching runs out, the rest follow on the next frames. Like ClientRender.Wires.shapes.
 */
function assignRoutes(conns) {
    const style = boardData.wireStyle || "CURVED", pad = ROUTE_PAD * CELL;
    const cards = (boardData.nodes || []).map(n => [n.posX, n.posY, n.width, n.height]);
    const taken = new Map(), todo = [], seen = new Set(), budget = { steps: 4 * MAX_STEPS };
    for (const c of conns) {
        c._route = undefined;
        const e = wireEnds(c), pts = e && wirePath(c);
        if (!pts) continue;
        const near = cards.filter(r => r[0] < Math.max(e.p1.x, e.p2.x) + pad && r[0] + r[2] > Math.min(e.p1.x, e.p2.x) - pad && r[1] < Math.max(e.p1.y, e.p2.y) + pad && r[1] + r[3] > Math.min(e.p1.y, e.p2.y) - pad);
        if (near.some(r => pts.some((p, i) => i > 0 && crossesCard(pts[i - 1], p, r)))) todo.push({ c, e, near, pts, key: JSON.stringify([e, style, near]) });
        else markTaken(pts, wireSource(c), taken);
    }
    for (const t of todo) {
        const id = wireSource(t.c) + ">" + t.c.toNode + "#" + t.c.toPort;
        seen.add(id);
        let kept = routeCache.get(id);
        if (!kept || kept.key !== t.key) {
            if (budget.steps < MAX_STEPS) {
                kept = null;
                requestRender();
            } else {
                const found = routeAround(t.e.p1, t.e.d1, t.e.p2, t.e.d2, t.near, taken, wireSource(t.c), budget, style);
                routeCache.set(id, kept = { key: t.key, pts: found && style === "CURVED" ? smoothCorners(found) : found });
            }
        }
        if (kept && kept.pts) t.c._route = kept.pts;
        markTaken(t.c._route || t.pts, wireSource(t.c), taken);
    }
    for (const id of routeCache.keys()) if (!seen.has(id)) routeCache.delete(id);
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

/** Thicker with more flow, in five steps like GregTech's tiny to huge pipes, against the biggest flow of the same kind. Like ClientRender.Wires.thicknessFor. */
function wireThickness(rate, max) { return max <= 0 ? 1.5 : 1 + 0.5 * Math.round(4 * Math.sqrt(Math.min(1, Math.max(0, rate) / max))); }

function drawConnections() {
    const conns = boardData.connections || [];
    assignLanes(conns);
    assignRoutes(conns);
    const max = {};
    // An endless supply would make every other wire thin.
    for (const c of conns) { if (c.flowRate < 999999) max[wireType(c) === "FLUID"] = Math.max(max[wireType(c) === "FLUID"] || 0, c.flowRate || 0); }
    const drawn = [];
    for (const c of conns) {
        const pts = wirePath(c);
        if (!pts) continue;
        const selected = isWireSelected(c);
        const type = wireType(c);
        // With Pipes on in the game, the pipe size the flow needs.
        const base = c.pipe ? 1 + 0.5 * c.pipe.step : wireThickness(c.flowRate, max[type === "FLUID"] || 0);
        const color = selected ? SELECTED_COLOR : portColor({ type });
        const width = selected ? Math.max(2.5, base + 0.5) : base;
        ctx.beginPath();
        ctx.moveTo(pts[0].x, pts[0].y);
        for (const p of pts.slice(1)) ctx.lineTo(p.x, p.y);
        ctx.strokeStyle = color;
        ctx.lineWidth = width;
        ctx.stroke();
        drawn.push({ c, pts, color, width, selected, type, src: wireSource(c) });
    }
    if ((boardData.wireStyle || "CURVED") !== "CURVED") drawCrossingGaps(drawn);
    drawSplitDots(drawn);
    const blocked = (boardData.nodes || []).map(n => ({ x: n.posX, y: n.posY, w: n.width, h: n.height }));
    for (const w of drawn) {
        if (zoom >= WIRE_LABEL_ZOOM || w.selected) {
            const pipe = w.c.pipe;
            const extra = pipe ? (w.selected ? " · " + pipe.text : pipe.tag ? " " + pipe.tag : "") : "";
            drawWireLabel(w, formatRate(w.c.flowRate, w.type) + extra, blocked);
        }
    }
}

/** Where pieces a-b and c-d cross away from their ends, or null. */
function crossing(a, b, c, d) {
    const rx = b.x - a.x, ry = b.y - a.y, sx = d.x - c.x, sy = d.y - c.y, den = rx * sy - ry * sx;
    if (Math.abs(den) < 1e-4) return null;
    const t = ((c.x - a.x) * sy - (c.y - a.y) * sx) / den, u = ((c.x - a.x) * ry - (c.y - a.y) * rx) / den;
    const lr = Math.hypot(rx, ry), ls = Math.hypot(sx, sy);
    if (t * lr < 3 || (1 - t) * lr < 3 || u * ls < 3 || (1 - u) * ls < 3) return null;
    return { x: a.x + rx * t, y: a.y + ry * t };
}

/** A short stroke along piece a-b, centred on c, reaching half each way. */
function strokeAlong(c, a, b, half, color, width) {
    const len = Math.hypot(b.x - a.x, b.y - a.y), ux = (b.x - a.x) / len * half, uy = (b.y - a.y) / len * half;
    ctx.beginPath();
    ctx.moveTo(c.x - ux, c.y - uy);
    ctx.lineTo(c.x + ux, c.y + uy);
    ctx.strokeStyle = color;
    ctx.lineWidth = width;
    ctx.stroke();
}

/** Where wires from different outputs cross, the more upright one bridges a gap in the other. Like ClientRender.Connections.addCrossingGaps. */
function drawCrossingGaps(drawn) {
    ctx.save();
    ctx.lineCap = "square";
    for (let i = 0; i < drawn.length; i++) {
        for (let j = i + 1; j < drawn.length; j++) {
            const p = drawn[i], q = drawn[j];
            if (p.src === q.src) continue;
            for (let a = 1; a < p.pts.length; a++) {
                for (let b = 1; b < q.pts.length; b++) {
                    const pa = p.pts[a - 1], pb = p.pts[a], qa = q.pts[b - 1], qb = q.pts[b];
                    const hit = crossing(pa, pb, qa, qb);
                    if (!hit) continue;
                    const pOver = Math.abs(pb.y - pa.y) * Math.hypot(qb.x - qa.x, qb.y - qa.y) > Math.abs(qb.y - qa.y) * Math.hypot(pb.x - pa.x, pb.y - pa.y);
                    const over = pOver ? p : q, under = pOver ? q : p;
                    const gap = over.width / 2 + 2.5;
                    strokeAlong(hit, pOver ? qa : pa, pOver ? qb : pb, gap, C.canvas, under.width + 1.5);
                    strokeAlong(hit, pOver ? pa : qa, pOver ? pb : qb, gap + 1, over.color, over.width);
                }
            }
        }
    }
    ctx.restore();
}

/** Where two paths that leave the same slot stop running along the same line. */
function partWays(p, q) {
    let cx = p[0].x, cy = p[0].y, i = 1, j = 1;
    while (i < p.length && j < q.length) {
        const pdx = p[i].x - cx, pdy = p[i].y - cy, qdx = q[j].x - cx, qdy = q[j].y - cy;
        const pl = Math.hypot(pdx, pdy), ql = Math.hypot(qdx, qdy);
        if (pl < 0.01) { i++; continue; }
        if (ql < 0.01) { j++; continue; }
        if (Math.abs(pdx / pl - qdx / ql) > 0.01 || Math.abs(pdy / pl - qdy / ql) > 0.01) break;
        const step = Math.min(pl, ql);
        cx += pdx / pl * step;
        cy += pdy / pl * step;
        if (pl - step < 0.01) i++;
        if (ql - step < 0.01) j++;
    }
    return { x: cx, y: cy };
}

/** A dot where wires from the same output part ways, so a split never looks like a crossing. Like ClientRender.Connections.addSplitDots. */
function drawSplitDots(drawn) {
    const dots = [];
    for (let i = 0; i < drawn.length; i++) {
        for (let j = i + 1; j < drawn.length; j++) {
            const p = drawn[i], q = drawn[j];
            if (p.src !== q.src) continue;
            const at = partWays(p.pts, q.pts), start = p.pts[0], end = p.pts[p.pts.length - 1];
            if (Math.hypot(at.x - start.x, at.y - start.y) < 1 || Math.hypot(at.x - end.x, at.y - end.y) < 1) continue;
            if (dots.some(d => Math.abs(d.x - at.x) < 1 && Math.abs(d.y - at.y) < 1)) continue;
            dots.push(at);
            const r = Math.max(p.width, q.width) / 2 + 1.5;
            ctx.fillStyle = p.color;
            ctx.fillRect(at.x - r, at.y - r, 2 * r, 2 * r);
        }
    }
}

/** The highest and lowest point of a wire within half of mid's x, or null where it climbs too much there for a label on top of it. Like ClientRender.Connections.levelSpan. */
function levelSpan(pts, mid, half) {
    let top = mid.y, bottom = mid.y;
    for (let i = 1; i < pts.length; i++) {
        const a = pts[i - 1], b = pts[i], dx = b.x - a.x;
        if (Math.max(a.x, b.x) < mid.x - half || Math.min(a.x, b.x) > mid.x + half) continue;
        for (const side of [-1, 1]) {
            const t = dx === 0 ? (side + 1) / 2 : Math.max(0, Math.min(1, (mid.x + side * half - a.x) / dx)), y = a.y + (b.y - a.y) * t;
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }
    }
    return bottom - top > 28 ? null : { top, bottom };
}

/**
 * The box of a wire's rate: on top of its middle, else under it, else farther along, the first spot clear of the cards and the rates already drawn; in a gap
 * of a steep piece. Like ClientRender.Connections.labelSpot.
 */
function labelSpot(wire, w, blocked) {
    let first = null;
    for (const f of [0.5, 0.4, 0.6, 0.3, 0.7, 0.2, 0.8]) {
        const at = pointAlong(wire.pts, f), level = levelSpan(wire.pts, at, w / 2), lift = wire.width / 2 + 1;
        for (const y of level ? [level.top - lift - 12, level.bottom + lift] : [at.y - 6]) {
            const box = { x: at.x - w / 2, y, w, h: 12 };
            if (!blocked.some(b => b.x < box.x + w && b.x + b.w > box.x && b.y < y + 12 && b.y + b.h > y)) return box;
            first = first || box;
        }
    }
    return first;
}

function drawWireLabel(wire, text, blocked) {
    ctx.font = font(10, 500);
    const box = labelSpot(wire, ctx.measureText(text).width + 8, blocked);
    blocked.push(box);
    ctx.fillStyle = C.canvas;
    ctx.fillRect(box.x, box.y, box.w, box.h);
    ctx.fillStyle = wire.selected ? SELECTED_COLOR : C.muted;
    ctx.textAlign = "center";
    ctx.fillText(text, box.x + box.w / 2, box.y + 6.5);
}

// ---- Machines ----

function drawNodes() {
    for (const n of boardData.nodes || []) {
        ctx.save();
        if (n.type === "JUNCTION") drawJunctionNode(n);
        else drawNodeCard(n);
        ctx.restore();
    }
}

function drawNodeCard(n) {
    const w = n.width, h = n.height, x = n.posX, y = n.posY;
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

    if (n.reason && !n.reason.spare && zoom < LOD_ZOOM) {
        ctx.globalAlpha = 0.19;
        ctx.fillStyle = reasonColor(n.reason);
        ctx.fillRect(x, y, w, h);
        ctx.globalAlpha = 1;
    }
    if (n.reason && !(n.reason.spare && zoom < LOD_ZOOM)) drawReasonBar(n, x, y + h - 11, w, zoom < LOD_ZOOM);
    if (zoom < LOD_ZOOM) {
        const size = Math.min(40, h - 26);
        drawMachineIcon(n, x + (w - size) / 2, y + (h - size) / 2 - 8, size);
        drawText(formatCount(count), x + w / 2, y + h - 12, C.text, 16, 700, "center");
        return;
    }

    // Head row: the tier, then the name. Like ClientRenderCard.renderHead, without the game's menu button.
    const nameX = x + (n.tier ? drawTierChip(n.tier, x + 4, y + 10) + 8 : 6);
    ctx.font = font(10, 600);
    drawText(truncateText(ctx, stripFormatting(n.head || n.title || "Machine"), x + w - 5 - nameX), nameX, y + 10, C.text, 10, 600);

    // Middle: the machine and how many.
    const iconY = y + (n.middleY || 22);
    drawMachineIcon(n, x + (w - 32) / 2, iconY, 32);
    if (!n.inside || !n.inside.length) drawText(formatCount(count), x + w / 2, iconY + 44, C.text, 18, 700, "center");

    // Tiles down the edges, and the power tile when it is no slot.
    if (n.powerTile && n.powerTile.tile && !findPort(n, n.powerTile.port, true)) drawPowerTile(n, n.powerTile.tile, null, !n.isFlipped, true);
    for (const [list, isInput] of [[n.inputs || [], true], [n.outputs || [], false]]) {
        for (const port of list) if (port.tile) drawTile(n, port, isInput);
    }
    if (n.inside && n.inside.length) drawInside(n, count);
    if (n.shared) drawSharedTag(n, x, y + h);
}

/** A module's list of the machines inside it: tier, machine, name and how many the card stands for. A module inside is purple, its own machines
 * indented under it. Like ClientRenderCard.renderInside. */
function drawInside(n, cards) {
    const headY = n.posY + n.countTile[1];
    ctx.fillStyle = C.slotLine;
    ctx.fillRect(n.posX + 4, headY - 3, n.width - 8, 1);
    // A module kept at 1 a second shows its rate instead of a count.
    const rated = n.ratePerCount;
    drawText(rated ? "Machines for" : "Machines inside", n.posX + 6, headY + 9, C.faint, 9.5);
    drawText(rated ? formatRate(rated.amount * cards, rated.type) : formatCount(cards), n.posX + n.width - 8, headY + 9, C.text, 18, 700, "right");
    for (const m of n.inside) {
        const [tx, ty, tw, th] = m.tile, indent = (m.depth || 0) * 10, x = n.posX + tx + indent, mid = n.posY + ty + th / 2, iconX = x + 6 + chipW();
        ctx.fillStyle = C.module + "88";
        for (let d = 0; d < indent; d += 10) ctx.fillRect(n.posX + tx + d + 5, n.posY + ty, 1, th);
        if (m.tier) drawTierChip(m.tier, x + 2, mid);
        drawMachineIcon({ machineId: m.machineId, title: m.name }, iconX, mid - 6, 12);
        const count = "×" + trimZeros((m.count * cards).toFixed(4));
        ctx.font = font(9.5);
        const room = tw - indent - 6 - chipW() - 26 - ctx.measureText(count).width;
        drawText(truncateText(ctx, stripFormatting(m.name), room), iconX + 16, mid + 0.5, m.module ? C.module : C.muted, 9.5);
        drawText(count, x - indent + tw - 4, mid + 0.5, C.text, 9.5, 400, "right");
    }
}

/**
 * A slot tile like the game's (ClientRenderCard.renderTile): the item at the outer edge, the rate big and the name small.
 * Unwired inputs are tinted blue and unwired outputs amber; a voided output says so in purple; the input a reason names gets its colour.
 */
function drawTile(n, port, isInput) {
    const index = parsePortIndex(port.portId), pin = portPos(n, index, isInput);
    const [tx, ty, tw, th] = port.tile, x = n.posX + tx, y = n.posY + ty, iconLeft = pin.x <= x;
    if (port.power) drawPowerTile(n, port.tile, port, iconLeft, isInput);
    else {
        const tint = port.voided ? C.voided : port.wired || Math.abs(port.ratePerSec || 0) < 1e-9 ? null : isInput ? C.input : C.output;
        tileBox(x, y, tw, th, tint);
        const isFluid = port.type === "FLUID", ix = iconLeft ? x + 4 : x + tw - 20;
        if (!drawIcon(isFluid ? "fluid" : "item", port.id, ix, y + 4, 16)) {
            ctx.fillStyle = isFluid ? C.wireFluid : C.faint;
            ctx.fillRect(ix + 5, y + 9, 6, 6);
        }
        tileText(x, y, tw, th, iconLeft, formatRate(Math.abs(port.ratePerSec || 0), port.type), tint || C.text, port.voided ? "Voided" : stripFormatting(port.displayName || port.id || ""), port.voided ? C.voided : C.muted, port.formula);
    }
    if (isInput && n.reason && !n.reason.spare && n.reason.port === index) {
        ctx.fillStyle = reasonColor(n.reason);
        ctx.fillRect(iconLeft ? x : x + tw - 2, y + 1, 2, th - 2);
        ctx.globalAlpha = 0.15;
        ctx.fillRect(x + 1, y + 1, tw - 2, th - 2);
        ctx.globalAlpha = 1;
    }
    if (!port.power) drawPortPin(pin.x, pin.y, portColor(port));
}

/** A tile's dark rounded box, tinted when tint is given. */
function tileBox(x, y, w, h, tint) {
    roundRect(ctx, x + 0.5, y + 0.5, w - 1, h - 1, 2.5);
    ctx.fillStyle = C.slot;
    ctx.fill();
    if (tint) {
        ctx.fillStyle = rgba(tint, 0.12);
        ctx.fill();
    }
    ctx.strokeStyle = tint ? rgba(tint, 0.55) : C.slotLine;
    ctx.lineWidth = 1;
    ctx.stroke();
}

/** Pieces of text in their own colours, [{ text, color }], from x on. Returns their width; draw false only measures. */
function formulaText(parts, x, yMid, px, draw = true) {
    const start = x;
    for (const p of parts) {
        ctx.font = font(px);
        const w = ctx.measureText(p.text).width;
        if (draw) drawText(p.text, x, yMid, p.color, px, 400);
        x += w;
    }
    return x - start;
}

/**
 * A tile's chemical formula in the design picked in the game's Settings, at the far end of the first line with room for it: the rate's or, for Beside the
 * Name, the name's. top and bottom are how much of those lines is taken. Like ClientFormulas.Tile; the game sends the parts and colours (its json).
 */
function drawFormula(f, x, y, w, h, iconLeft, top, bottom) {
    const design = boardData.formulas || "CHIP", textY = y + (h - 24) / 2, teal = [{ text: f.text, color: C.formula }];
    const place = look => {
        const own = look === "OWN_COLOR", inBox = own || look === "CHIP" || look === "TAB", color = own ? f.color : C.formula;
        const parts = look === "ELEMENTS" || look === "SHARES" ? f.parts : own ? [{ text: f.text, color }] : teal;
        const boxes = look === "BOXES" ? f.atoms.map(a => [{ text: a.text, color: C.formula }]) : [];
        const wide = look === "BOXES" ? boxes.reduce((sum, b) => sum + formulaText(b, 0, 0, 6.5, false) + 3.25, -0.75)
            : formulaText(parts, 0, 0, inBox ? 6.5 : 7.2, false) + (inBox ? 5 : 0);
        const margin = look === "TAB" ? 0 : 3, fits = used => used + 1 + wide + margin <= w - 24;
        const upper = look === "NAME" ? !fits(bottom) && fits(top) : fits(top);
        if (!upper && !fits(bottom)) return false;
        let left = iconLeft ? x + w - margin - wide : x + margin;
        const boxY = look === "TAB" ? (upper ? y : y + h - 9) : textY + (upper ? 3 : 13);
        if (inBox) {
            roundRect(ctx, left, boxY, wide, 9, 1.5);
            ctx.fillStyle = look === "TAB" ? "#30443f" : rgba(color, own ? 0.25 : 0.15);
            ctx.fill();
            formulaText(parts, left + 2.5, boxY + 5, 6.5);
        } else if (look === "BOXES") {
            for (const b of boxes) {
                const boxW = formulaText(b, 0, 0, 6.5, false) + 2.5;
                ctx.fillStyle = rgba(C.formula, 0.11);
                ctx.fillRect(left, boxY, boxW, 9);
                ctx.strokeStyle = rgba(C.formula, 0.5);
                ctx.lineWidth = 0.4;
                ctx.strokeRect(left, boxY, boxW, 9);
                formulaText(b, left + 1.25, boxY + 5, 6.5);
                left += boxW + 0.75;
            }
        } else formulaText(parts, left, textY + (upper ? 8 : 17.5), 7.2);
        return true;
    };
    if (design === "SHARES") {
        const all = f.atoms.reduce((sum, a) => sum + a.count, 0);
        let left = x + 1;
        for (const a of f.atoms) {
            const share = (w - 2) * a.count / all;
            ctx.fillStyle = rgba(a.color, 0.85);
            ctx.fillRect(left, y + h - 2.5, Math.max(0.25, share - 0.5), 1.5);
            left += share;
        }
    }
    if (design === "PICTURE") return f.onPicture && formulaOnPicture(f, iconLeft ? x + 4 : x + w - 20, textY + 4) || place("PLAIN");
    return design === "BOXES" ? f.atoms.length && place("BOXES") || place("CHIP") : place(design);
}

/** Written on a fluid's plain square, as large as goes, or small in the corner of an item's picture; false where it can't be read there. Like ClientFormulas.Tile.onPicture. */
function formulaOnPicture(f, x, y) {
    const measure = (line, px) => formulaText([{ text: line }], 0, 0, px, false);
    if (f.onPicture === "CORNER") {
        if (measure(f.text, 7.2) > 16) return false;
        drawText(f.text, x + 16.6, y + 13.6, "#1a1a1c", 7.2, 400, "right");
        drawText(f.text, x + 16, y + 13, "#ffffff", 7.2, 400, "right");
        return true;
    }
    for (const px of [7.8, 7, 6.2, 5.4]) {
        const lines = [], high = px * 0.8;
        for (const group of [...f.groups].reverse()) {
            if (lines.length && measure(group + lines[0], px) <= 15) lines[0] = group + lines[0];
            else lines.unshift(group);
        }
        if (lines.length * high > 15.5 || lines.some(l => measure(l, px) > 15)) continue;
        lines.forEach((l, i) => drawText(l, x + 8, y + 8 + (i - (lines.length - 1) / 2) * high, f.ink, px, 400, "center"));
        return true;
    }
    return false;
}

/**
 * The big line and the small line beside a tile's icon, set against the icon's side, and the chemical formula where they leave room for it. markW is what
 * a mark at the far end of the big line takes, which has no formula beside it.
 */
function tileText(x, y, w, h, iconLeft, big, bigColor, small, smallColor, formula = null, markW = 0) {
    const room = w - 27, textX = iconLeft ? x + 23 : x + w - 23, textY = y + (h - 24) / 2, align = iconLeft ? "left" : "right";
    ctx.font = font(10, 600);
    const line = truncateText(ctx, big, room - markW), lineW = ctx.measureText(line).width;
    drawText(line, textX, textY + 8, bigColor, 10, 600, align);
    ctx.font = font(8);
    const under = truncateText(ctx, small, room), underW = ctx.measureText(under).width;
    drawText(under, textX, textY + 17.5, smallColor, 8, 400, align);
    if (formula) drawFormula(formula, x, y, w, h, iconLeft, markW ? w : lineW, underW);
}

/**
 * A power tile with a yellow bolt: last on the input side "4A" and the tier over "128 EU/t", the steam it burns, or for a generator the EU over its steam;
 * on the output side the steam a boiler makes. Steam rates end in their pipe size when Pipes is on in the game. Like ClientRenderCard.powerTile.
 */
function drawPowerTile(n, tile, steamPort, iconLeft, isInput) {
    const p = n.powerTile, [tx, ty, tw, th] = tile, x = n.posX + tx, y = n.posY + ty;
    const maker = !isInput || n.metrics && n.metrics.isGenerator;
    tileBox(x, y, tw, th, C.wirePower);
    const sx = iconLeft ? x + 4 : x + tw - 20, sy = y + 4;
    ctx.fillStyle = C.slot;
    ctx.fillRect(sx, sy, 16, 16);
    ctx.strokeStyle = C.wirePower;
    ctx.lineWidth = 1;
    ctx.strokeRect(sx + 0.5, sy + 0.5, 15, 15);
    ctx.fillStyle = C.wirePower;
    ctx.beginPath();
    for (const [i, [px, py]] of [[10, 3], [5, 9], [8, 9], [6, 14], [11, 7], [8, 7]].entries()) ctx[i ? "lineTo" : "moveTo"](sx + px, sy + py);
    ctx.fill();
    const steam = steamPort && (isInput ? "" : "+") + formatRate(steamPort.ratePerSec, "FLUID") + (steamPort.pipeTag ? " " + steamPort.pipeTag : "");
    const eu = p && (maker ? "+" : "") + compactNumber(p.eut) + " EU/t"; // a boiler only makes steam, so it has no power numbers
    const big = !steamPort ? (maker ? "+" : "") + trimZeros(p.amps.toFixed(2)) + "A" : maker && isInput ? eu : steam;
    const small = steamPort ? (maker && isInput ? steam + " " : "") + stripFormatting(steamPort.displayName || "Steam") : eu;
    tileText(x, y, tw, th, iconLeft, big, maker ? C.power : C.wirePower, small, C.muted);
    if (!steamPort && p.tier) {
        drawTierChip(p.tier, iconLeft ? x + tw - 3 - chipW() : x + 3, y + 7.5);
    }
}

/** "Shared 1/3 · 45%" under a card whose recipe takes turns in one machine with others. */
function drawSharedTag(n, x, y) {
    const build = Math.max(1, Math.ceil(n.shared.busy - 0.00001)), load = Math.round(n.shared.busy / build * 100);
    const text = `Shared ${n.shared.index}/${n.shared.size} · build ${build}` + (load < 100 ? ` · ${load}% busy` : "");
    ctx.font = font(9.5);
    const w = ctx.measureText(text).width + 8;
    ctx.fillStyle = C.slot;
    ctx.fillRect(x + 4, y, w, 12);
    ctx.strokeStyle = C.cardLine;
    ctx.lineWidth = 1;
    ctx.strokeRect(x + 4.5, y + 0.5, w - 1, 11);
    drawText(text, x + 8, y + 6.5, C.muted, 9.5);
}

/**
 * A source or sink junction as one slot tile, like ClientRenderCard.renderSupplyTile: the item at its wire's edge, the rate over it, its mark
 * at the far end (∞, "Fixed", "Void", "Drain"), and under them the item's name ("of 1/s" when less flows than is set) and its chemical formula. Sources are blue like unwired inputs, drains amber, voids purple.
 */
function drawSupplyTile(n) {
    const x = n.posX, y = n.posY, w = n.width, h = n.height, isInput = !(n.outputs && n.outputs.length);
    const port = isInput ? n.inputs[0] : n.outputs[0], pin = portPos(n, 0, isInput), iconLeft = pin.x <= x, iy = y + (h - 24) / 2;
    const tint = n.supplyMode === "VOID_SINK" ? C.voided : n.supplyMode === "FIXED_DRAIN" ? C.output : C.input;
    ctx.fillStyle = C.card;
    ctx.fillRect(x, y, w, h);
    tileBox(x, y, w, h, tint);
    if (isSelected(n.id) || isHoveredNode(n)) cardOutline(n, x, y, w, h);
    const isFluid = port.type === "FLUID", ix = iconLeft ? x + 4 : x + w - 20;
    if (!drawIcon(isFluid ? "fluid" : "item", port.id, ix, iy + 4, 16)) {
        ctx.fillStyle = isFluid ? C.wireFluid : C.faint;
        ctx.fillRect(ix + 5, iy + 9, 6, 6);
    }
    const mark = { INFINITE: "∞", FIXED_RATE: "Fixed", VOID_SINK: "Void" }[n.supplyMode] || "Drain";
    const flow = formatRate(n.tileRate || 0, port.type), set = mark === "Fixed" || mark === "Drain" ? formatRate(n.setRate, port.type) : flow;
    const under = set === flow ? stripFormatting(port.displayName || port.id || "") : "of " + set;
    ctx.font = font(8);
    const markW = ctx.measureText(mark).width;
    drawText(mark, iconLeft ? x + w - 4 : x + 4, iy + 8, tint, 8, 400, iconLeft ? "right" : "left");
    tileText(x, y, w, h, iconLeft, flow, C.text, under, set === flow ? C.muted : tint, port.formula, markW + 2);
    drawPortPin(pin.x, pin.y, tint);
}

function drawJunctionNode(n) {
    if (n.tileRate !== undefined) return drawSupplyTile(n);
    const w = n.width, h = n.height;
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
    return { x: n.posX + n.width / 2 - badgeW / 2, y: n.posY - 17, w: badgeW, h: 14, visual };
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

/** 12345 → 12.35k, 0.801 → 0.8, 0.0672 → 0.067. */
function compactNumber(abs) {
    if (abs >= 1e9) return trimZeros((abs / 1e9).toFixed(2)) + "G";
    if (abs >= 1e6) return trimZeros((abs / 1e6).toFixed(2)) + "M";
    if (abs >= 1e4) return trimZeros((abs / 1e3).toFixed(2)) + "k";
    if (abs >= 100) return trimZeros(abs.toFixed(1));
    if (abs >= 0.1) return trimZeros(abs.toFixed(2));
    return trimZeros(abs.toFixed(abs >= 0.01 ? 3 : 4));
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

/** How long one item, mB or bucket takes: "1/15s", "1 mB/2min". Null when the time unit in use gives at least one, or nothing moves. */
function formatSlowRate(val, type) {
    const unit = type !== "FLUID" ? "" : currentUnitMode === "b" ? " B" : " mB";
    const perSecond = Math.abs(val || 0) / (unit === " B" ? 1000 : 1);
    if (!slowRatesAsTime || type === "STRESS" || perSecond < 1e-9 || perSecond * rateUnit[1] > 0.995) return null;
    const s = 1 / perSecond;
    const [time, name] = s < 1 ? [s * 20, "t"] : s < 120 ? [s, "s"] : s < 7200 ? [s / 60, "min"] : s < 172800 ? [s / 3600, "h"] : [s / 86400, "d"];
    return (val < 0 ? "-1" : "1") + unit + "/" + trimZeros(time.toFixed(time < 10 ? 2 : 1)) + name;
}

function formatRate(val, type) {
    const slow = formatSlowRate(val, type);
    if (slow) return slow;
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
