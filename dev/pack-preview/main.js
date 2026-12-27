// The page: which packs are ticked, what is shown, and the mouse.

import { Assets, materialItems, isRestyled, nameIn } from "./models.js";
import { Painter, buildWorld, drawWorld, sceneList, startCamera } from "./world.js";
import { drawScreen, drawHotbar, drawPictures, drawItem, drawPicture, screenList } from "./screens.js";
import { pipeItems } from "./pipes.js";
import { readRecipes, findRecipes, kindList, drawRecipes } from "./recipes.js";
import { groupItems, setShapes } from "./groups.js";
import { Sheet, itemSheet, chestSheet, chestList } from "./sheets.js";

const $ = (id) => document.getElementById(id);
const stage = $("stage");
const context = stage.getContext("2d");
const start = new URLSearchParams(location.hash.slice(1));
const shot = start.get("shot")?.split("x").map(Number);

/** What is shown. view is "world:outside", "screen:chest", "item:<id>", "items:<search>", "picture:<id>" and "pictures:<search>" for the packs' own files,
 * "recipes:<search>", "chests:", or "history:" for the page with every step the machines went through. */
const state = {
    view: start.get("view") ?? "world:machines", modes: { items: "compare", chests: "compare" }, running: start.get("running") === "1", hotbar: start.get("hotbar") !== "0",
    scale: Number(start.get("scale") ?? 0), animate: false, changed: start.get("changed") !== "0", ticked: [], wipe: 0.5,
    /** How far down each list is, by its view, and the list an item was opened from. */
    scrolls: { [start.get("view")]: Number(start.get("scroll") ?? 0) }, from: null,
    get row() { return this.scrolls[this.view] ?? 0; },
    set row(row) { this.scrolls[this.view] = row; }
};
const camera = startCamera("machines");
const [painter, icons] = [new Painter(), new Painter()];

let packs = [];
let catalog = { items: [], changed: [], pictures: [], names: {} };
let assets = {};
let kindNames = null;
let shown = [];
let grid = null;
/** Where the mouse is on the canvas, in its pixels. */
let mouse = null;
/** The heading a click in the list on the left goes to, once it is there. */
let jump = null;
let running = 0;

const [kind, name] = [() => state.view.split(":")[0], () => state.view.slice(state.view.indexOf(":") + 1)];
const tab = () => ({ item: "items", picture: "pictures" })[kind()] ?? kind();
const isOne = () => kind() === "item" || kind() === "picture";
const isSearch = () => ["items", "pictures", "recipes"].includes(kind());
/** Items and chests start side by side, everything else with the pack. */
const mode = () => state.ticked.length === 0 ? "before" : state.modes[tab()] ?? "after";
const sheet = () => shown[0] instanceof Sheet ? shown[0] : null;
if (start.has("mode")) { state.modes[tab()] = start.get("mode"); }

function note(text, problem = false) {
    $("note").textContent = text;
    $("note").className = problem ? "problem" : "";
}

// ---- Drawing ----

/** Makes the view for one set of packs. What it gives back draws at once, so turning the camera stays quick. */
async function make(files, width, height) {
    const canvas = () => { const c = new OffscreenCanvas(width, height); return [c, c.getContext("2d")]; };
    const world = (id) => files.keep(`world ${state.running} ${id}`, () => buildWorld(painter, files, id, state.running));
    if (kind() === "world" || (kind() === "item" && await files.isBlock(name()))) {
        const scene = await world(kind() === "world" ? name() : `${name()}[facing=south,axis=y]`);
        const [bar, on] = canvas();
        if (kind() === "world" && state.hotbar) { await drawHotbar(on, files, icons, width, height, state.scale); }
        return { images: scene.images, draw: (to) => { drawWorld(painter, scene, camera, to, width, height); to.drawImage(bar, 0, 0); } };
    }
    const [picture, on] = canvas();
    let moving = [];
    if (kind() === "screen") {
        drawWorld(painter, await world("outside"), startCamera("outside"), on, width, height);
        moving = await drawScreen(on, files, icons, name(), width, height, state.scale);
    }
    else if (kind() === "pictures") {
        const ids = found();
        const drawn = await drawPictures(on, files, icons, ids, state.row, width, height, state.scale || 5);
        grid = { ids, ...drawn };
        moving = drawn.moving;
    }
    else if (kind() === "recipes") {
        const drawn = await drawRecipes(on, files, icons, found(), state.row, width, height, state.scale);
        state.row = drawn.page;
        grid = drawn;
        moving = drawn.moving;
    }
    else if (kind() === "picture") { moving = [await drawPicture(on, files, name(), width, height)]; }
    return { images: moving, flat: true, draw: (to) => to.drawImage(picture, 0, 0) };
}

/** One item that is no block. */
async function makeFlat(sides) {
    const picture = new OffscreenCanvas(stage.width, stage.height);
    const images = await drawItem(picture.getContext("2d"), sides, icons, name(), stage.width, stage.height);
    return { images, flat: true, draw: (to) => to.drawImage(picture, 0, 0) };
}

/** Items or chests in rows, from both sets of packs in one picture. */
async function makeSheet(sides) {
    const made = new Sheet(context, icons, sides, await assets.after.names(), devicePixelRatio, paintSoon);
    return kind() === "items" ? itemSheet(made, groups(), stage.width, state.scale) : chestSheet(made, stage.width, state.scale);
}

function paint() {
    const { width, height } = stage;
    const page = sheet();
    if (page) {
        // Where it is stays with the view it was made for, also while the next one loads.
        if (jump && page.view === state.view) { [state.scrolls[page.view], jump] = [page.parts.find((part) => part.title === jump)?.y, null]; }
        const top = state.scrolls[page.view] = Math.round(Math.max(0, Math.min(page.height - height, state.scrolls[page.view] ?? 0)));
        page.draw(top, held ? null : mouse);
        const now = page.parts.findLast((part) => part.title && part.y <= top + height / 4)?.title;
        for (const button of $("list").children) {
            if (!button.dataset.jump || (button.dataset.jump === now) === (button.className === "on")) { continue; }
            button.className = button.dataset.jump === now ? "on" : "";
            if (button.className) { button.scrollIntoView({ block: "nearest" }); }
        }
        if (stage.ariaBusy !== "true") { note(page.hitAt(held ? null : mouse)?.id ?? ""); }
        return showTip();
    }
    shown[0]?.draw(context);
    if (shown.length < 2) { return; }
    const x = Math.round(width * state.wipe);
    context.save();
    context.beginPath();
    context.rect(x, 0, width - x, height);
    context.clip();
    shown[1].draw(context);
    context.restore();
    context.fillStyle = "#e0a84a";
    context.fillRect(x - 1, 0, 2, height);
    context.font = `${Math.round(height / 45)}px sans-serif`;
    const tag = (text, right) => {
        const w = context.measureText(text).width + 16;
        const h = Math.round(height / 25);
        context.fillStyle = "rgba(24, 24, 26, 0.88)";
        context.fillRect(right ? x - w - 6 : x + 6, 8, w, h);
        context.fillStyle = "#e6e6e9";
        context.textBaseline = "middle";
        context.fillText(text, right ? x - w + 2 : x + 14, 8 + h / 2);
    };
    tag("Without pack", true);
    tag("With pack", false);
}

let waiting = false;
function paintSoon() {
    if (waiting) { return; }
    waiting = true;
    requestAnimationFrame(() => { waiting = false; paint(); });
}

/** Draws the view anew after any change but the camera's. The old picture stays until the new one is ready. */
async function refresh() {
    const mine = ++running;
    grid = null;
    stage.ariaBusy = "true";
    setTimeout(() => { if (mine === running && stage.ariaBusy === "true") { note("Loading..."); } }, 300);
    if (!shot) {
        const size = stage.getBoundingClientRect();
        Object.assign(stage, { width: Math.round(size.width * devicePixelRatio), height: Math.round(size.height * devicePixelRatio) });
        history.replaceState(null, "", "#" + new URLSearchParams({ view: state.view, mode: mode(), ...state.running && { running: 1 }, ...state.scale && { scale: state.scale }, ...!state.hotbar && { hotbar: 0 }, ...!state.changed && { changed: 0 } }));
    }
    paint();
    const view = state.view;
    const sides = (mode() === "compare" ? ["before", "after"] : [mode()]).map((side) => assets[side]);
    const together = kind() === "items" || kind() === "chests" ? makeSheet : kind() === "item" && !await assets.after.isBlock(name()) ? makeFlat : null;
    const made = kind() === "history" ? [] : together ? [Object.assign(await together(sides), { view })] : await Promise.all(sides.map((side) => make(side, stage.width, stage.height)));
    if (mine !== running) { return; }
    shown = made;
    showTip();
    paint();
    // A picture of the page waits for all of it.
    while (shot && sheet()?.loading.size) { await Promise.all(sheet().loading); paint(); }
    stage.ariaBusy = "false";
    note(await noteOf());
}
const show = () => refresh().catch((e) => { console.error(e); stage.ariaBusy = "false"; note(e.message, true); });

// ---- The bar and the panel ----

const noteOf = async () => {
    switch (kind()) {
        case "recipes": return pageNote();
        case "pictures": return `${found().length} found. Click one to see it large.`;
        case "item": return `${nameIn(await assets.after.names(), name())} (${name()})`;
        case "picture": return `${name()} (${(await assets.after.image(name())).width} pixels wide)`;
        default: return "";
    }
};
const pageNote = () => `Page ${grid.page + 1} of ${grid.pages}, ${found().length} recipes. The wheel turns the page. Click an item for what makes it, right-click for what uses it.`;
const found = () => {
    if (kind() === "recipes") { return findRecipes(name()); }
    const words = name().toLowerCase().split(/\s+/).filter(Boolean);
    return catalog.pictures.filter((id) => words.every((w) => id.includes(w)));
};
/** The list of items that is open, or that the open item came from. */
const itemList = () => kind() === "items" ? state.view : state.from?.startsWith("items:") ? state.from : "items:";
const groups = () => groupItems(state.changed && state.ticked.length > 0 ? catalog.changed : catalog.items, catalog.names, itemList().slice(6));

function setView(view) {
    if (/^(item|picture):/.test(view) && !isOne()) { state.from = state.view; }
    state.view = view;
    if (!isOne()) { $("search").value = isSearch() ? name() : ""; }
    Object.assign(camera, startCamera(kind() === "world" ? name() : ""));
    drawPanel();
    show();
}

function drawPanel() {
    const here = tab();
    for (const b of $("tabs").children) { b.className = b.dataset.tab === here ? "on" : ""; }
    for (const b of $("modes").children) { b.disabled = state.ticked.length === 0 || here === "history"; b.className = b.dataset.mode === mode() && here !== "history" ? "on" : ""; }
    $("back").hidden = !isOne();
    $("save").disabled = here === "history";
    $("history").hidden = here !== "history";
    if (here === "history" && !$("history").src) { $("history").src = "/history.html"; }
    for (const id of ["running", "hotbar", "animate", "changed"]) { $(id).checked = state[id]; }
    $("scale").value = state.scale;
    $("search").hidden = !["items", "pictures", "recipes"].includes(here);
    $("onlyChanged").hidden = here !== "items" || state.ticked.length === 0;
    const lists = {
        world: () => [["Scenes", sceneList]],
        screen: () => screenList,
        recipes: () => kindNames.map(([title, list]) => [title, list.map(([id, text, count]) => ["type:" + id, `${text} (${count})`])]),
        pictures: () => [["Examples", ["overlay_front_active", "gui/", "entity", "armor", "models/", "_ctm", "tier_", "gregsheet:", "sophisticated", "functionalstorage:"].map((s) => [s, s])]],
        // These two go to a heading on the page that is open.
        items: () => [["Go to", groups().map(({ title, ids }) => [title, `${title} (${ids.length})`])]],
        chests: () => [["Go to", chestList.map((title) => [title, title])]],
        history: () => []
    }[here]();
    $("list").replaceChildren(...lists.flatMap(([title, entries]) => {
        const head = Object.assign(document.createElement("h2"), { textContent: title });
        return [head, ...entries.map(([id, text]) => {
            const button = Object.assign(document.createElement("button"), { textContent: text, className: state.view === `${here}:${id}` ? "on" : "" });
            if (here === "items" || here === "chests") {
                button.dataset.jump = id;
                button.onclick = () => { jump = id; if (kind() === here) { paintSoon(); } else { setView(itemList()); } };
                return button;
            }
            button.onclick = () => setView(`${here}:${id}`);
            return button;
        })];
    }));
    const own = packs.filter((p) => p.kind === "pack");
    $("packs").replaceChildren(...own.map((p) => {
        const label = Object.assign(document.createElement("label"), { title: p.about.replace(/§./g, "") });
        const box = Object.assign(document.createElement("input"), { type: "checkbox", checked: state.ticked.includes(p.id) });
        box.onchange = () => { state.ticked = own.map((o) => o.id).filter((id) => id === p.id ? box.checked : state.ticked.includes(id)); usePacks(); };
        label.append(box, Object.assign(document.createElement("span"), { textContent: p.name }));
        return label;
    }), Object.assign(document.createElement("p"), { textContent: own.length ? "The upper one wins. Drop a .zip here to add one." : "Drop a resource pack's .zip on this page." }));
    const base = packs.filter((p) => p.kind === "base");
    $("under").textContent = `Under them: ${base.filter((p) => !p.mod).map((p) => p.name).join(", ")} and ${base.filter((p) => p.mod).length} more mods`;
    $("under").title = base.map((p) => p.name).join(", ");
}

/** From one item or picture to the list it was opened from, as it was left. */
const goBack = () => setView(state.from ?? `${tab()}:`);

/** Reads everything again for the ticked packs. */
async function usePacks() {
    for (const old of Object.values(assets)) { for (const [key, made] of old.kept) { if (key.startsWith("world ")) { made.then((world) => painter.free(world.mesh), () => { }); } } }
    const ticked = state.ticked.join();
    assets = { before: new Assets(""), after: new Assets(ticked) };
    if (!shot) { localStorage.setItem("packs", ticked); }
    catalog = await (await fetch("/api/catalog?packs=" + ticked)).json();
    setShapes(catalog.shapes);
    const own = new Set(catalog.items);
    // What is made of a material has no model of its own, but one many materials share. Pipes are drawn by Gregsheet, from the pack's own pictures.
    const made = materialItems().filter((id) => !own.has(id));
    catalog.items.push(...made, ...pipeItems());
    catalog.changed.push(...made.filter((id) => isRestyled(id, catalog.looks)), ...catalog.pictures.some((id) => id.startsWith("gregsheet:block/pipe")) ? pipeItems() : []);
    const names = await assets.after.names();
    catalog.names = new Map(catalog.items.map((id) => [id, nameIn(names, id)]));
    if (!kindNames) {
        await readRecipes(new Set(catalog.items));
        kindNames = await kindList(assets.after);
    }
    drawPanel();
    await show();
}

async function readPacks() {
    const news = await (await fetch("/api/packs")).json();
    packs = news.packs;
    $("tabs").querySelector("[data-tab=history]").hidden = !news.history;
    $("drawing").textContent = news.drawing ? "Drawing Greg Pictures from pack.py, a bit over a minute..." : news.failed ?? "";
    $("drawing").className = news.failed && !news.drawing ? "problem" : "";
    state.ticked = state.ticked.filter((id) => packs.some((p) => p.id === id));
}

$("tabs").onclick = (e) => {
    const to = e.target.dataset.tab;
    const search = tab() === "items" || tab() === "pictures" ? $("search").value : "";
    if (to) { setView({ world: "world:machines", screen: "screen:inventory", items: "items:" + search, pictures: "pictures:" + search, recipes: "recipes:type:assembler", chests: "chests:", history: "history:" }[to]); }
};
$("modes").onclick = (e) => { if (e.target.dataset.mode) { state.modes[tab()] = e.target.dataset.mode; drawPanel(); show(); } };
$("back").onclick = goBack;
$("running").onchange = (e) => { state.running = e.target.checked; show(); };
$("hotbar").onchange = (e) => { state.hotbar = e.target.checked; show(); };
$("scale").onchange = (e) => { state.scale = Number(e.target.value); show(); };
$("changed").onchange = (e) => { state.changed = e.target.checked; drawPanel(); show(); };
$("search").oninput = (e) => setView(`${tab()}:${e.target.value}`);
$("save").onclick = () => stage.toBlob((png) => { const link = Object.assign(document.createElement("a"), { href: URL.createObjectURL(png), download: state.view.replace(/\W+/g, "-") + ".png" }); link.click(); URL.revokeObjectURL(link.href); });

// Off by default: a still picture costs nothing, and this redraws ten times a second.
let ticks = 0;
let clock = null;
$("animate").onchange = (e) => {
    state.animate = e.target.checked;
    clearInterval(clock);
    clock = state.animate ? setInterval(() => {
        ticks += 2;
        const moving = [...new Set(shown.flatMap((s) => s.images))].filter((image) => image.moves);
        const before = moving.reduce((sum, image) => sum + image.version, 0);
        moving.forEach((image) => image.show(ticks));
        if (moving.reduce((sum, image) => sum + image.version, 0) === before) { return; }
        // A flat view has the picture as it was drawn, so it is drawn anew.
        if (!shown.some((s) => s.flat)) { paintSoon(); }
        else if (stage.ariaBusy !== "true") { show(); }
    }, 100) : null;
};

// ---- The mouse: drag turns, right-drag moves, the wheel zooms, and the line of Compare can be dragged ----

let held = null;
const cellAt = (e) => { const i = grid && (state.row + Math.floor(e.offsetY * devicePixelRatio / grid.cell)) * grid.across + Math.floor(e.offsetX * devicePixelRatio / grid.cell); return grid && e.offsetX * devicePixelRatio < grid.across * grid.cell ? grid.ids[i] : null; };
const onLine = (e) => shown.length > 1 && Math.abs(e.offsetX - stage.clientWidth * state.wipe) < 8;
stage.oncontextmenu = (e) => e.preventDefault();
const point = (e) => ({ x: e.offsetX * devicePixelRatio, y: e.offsetY * devicePixelRatio });
const onBar = (e) => sheet() && e.offsetX > stage.clientWidth - 12;
const scrollBy = (pixels) => { state.scrolls[sheet().view] += pixels; paintSoon(); };

/** The name of what the mouse is on, beside it as in the game. In a list of items the names are already there. */
function showTip(item = sheet()?.hitAt(held ? null : mouse)) {
    $("tip").hidden = !item?.id || !(item.tip || kind() === "recipes") || held !== null;
    if ($("tip").hidden) { return; }
    $("tip").textContent = item.fluid ? nameIn({}, item.id) : catalog.names.get(item.id) ?? nameIn({}, item.id);
    const [x, y] = [mouse.x / devicePixelRatio, mouse.y / devicePixelRatio];
    const { offsetWidth: w, offsetHeight: h } = $("tip");
    $("tip").style.transform = `translate(${x + 14 + w > stage.clientWidth ? x - w - 10 : x + 14}px, ${Math.max(4, Math.min(stage.clientHeight - h - 4, y - 18))}px)`;
}
const recipeItemAt = (e) => { const { x, y } = point(e); return grid?.hits?.find((h) => x >= h.x && y >= h.y && x < h.x + h.size && y < h.y + h.size); };
stage.onpointerdown = (e) => {
    if (kind() === "recipes" && !onLine(e)) {
        const item = recipeItemAt(e);
        const search = item && `${e.button === 2 ? "uses" : "makes"}:${item.id}`;
        if (search && findRecipes(search).length === 0) { note(`No recipe here ${search.replace(":", " ")}. The game makes those for every material (plates, rods, rings...) while it starts, and they are not here.`); }
        else if (search) { setView("recipes:" + search); }
        return;
    }
    if (onBar(e)) {
        const [top, long] = sheet().bar();
        // Beside the bar it jumps there first.
        if (point(e).y < top || point(e).y > top + long) { scrollBy((point(e).y - top - long / 2) * sheet().height / stage.height); }
        held = "bar";
        return stage.setPointerCapture(e.pointerId);
    }
    if (sheet()) { const hit = sheet().hitAt(point(e)); if (hit && e.button === 0) { setView("item:" + hit.id); } return; }
    if (kind() === "pictures" && !onLine(e)) { const id = cellAt(e); if (id) { setView("picture:" + id); } return; }
    held = onLine(e) ? "line" : e.button === 0 ? "turn" : "move";
    stage.setPointerCapture(e.pointerId);
};
stage.onpointerup = () => { held = null; };
stage.onpointerleave = () => { mouse = null; showTip(null); if (sheet()) { paintSoon(); } };
stage.onpointermove = (e) => {
    mouse = point(e);
    if (sheet()) {
        const hit = onBar(e) || held ? null : sheet().hitAt(mouse);
        stage.style.cursor = hit ? "pointer" : "default";
        if (held === "bar") { return scrollBy(e.movementY * devicePixelRatio * sheet().height / stage.height); }
        return paintSoon();
    }
    stage.style.cursor = onLine(e) || held === "line" ? "ew-resize" : kind() === "pictures" ? "pointer" : shown[0]?.flat ? "default" : held ? "grabbing" : "grab";
    if (kind() === "recipes" && !held && grid) {
        const item = recipeItemAt(e);
        stage.style.cursor = onLine(e) ? "ew-resize" : item ? "pointer" : "default";
        showTip(onLine(e) ? null : item ?? null);
        note(item ? `${item.count > 1 ? item.count + (item.fluid ? " mB " : "× ") : ""}${item.id}${item.tag ? `, any of ${item.tag}` : ""}${item.chance === 0 ? ", not used up" : item.chance < 100 ? `, ${item.chance}% chance` : ""}` : pageNote());
    }
    if (kind() === "pictures" && !held && grid) { note(cellAt(e) ?? `${found().length} found. Click one to see it large.`); }
    if (held === "line") { state.wipe = Math.min(0.98, Math.max(0.02, e.offsetX / stage.clientWidth)); }
    else if (held === "turn") {
        camera.yaw -= e.movementX * 0.4;
        camera.pitch = Math.min(89, Math.max(-89, camera.pitch + e.movementY * 0.4));
    }
    else if (held === "move") {
        const [step, yaw] = [camera.distance / stage.clientHeight, camera.yaw * Math.PI / 180];
        camera.target[0] -= e.movementX * step * Math.cos(yaw);
        camera.target[2] += e.movementX * step * Math.sin(yaw);
        camera.target[1] += e.movementY * step;
    }
    else { return; }
    paintSoon();
};
stage.addEventListener("wheel", (e) => {
    e.preventDefault();
    if (kind() === "recipes") {
        state.row = Math.max(0, state.row + Math.sign(e.deltaY));
        show();
        return;
    }
    if (sheet()) { return scrollBy(e.deltaY * devicePixelRatio * (e.deltaMode === 1 ? 33 : 1)); }
    if (kind() === "pictures") {
        const last = Math.max(0, Math.ceil(found().length / (grid?.across ?? 1)) - (grid?.down ?? 1) + 1);
        state.row = Math.min(last, Math.max(0, state.row + Math.sign(e.deltaY) * 3));
        show();
        return;
    }
    camera.distance = Math.min(60, Math.max(1.2, camera.distance * (e.deltaY > 0 ? 1.12 : 1 / 1.12)));
    paintSoon();
}, { passive: false });
addEventListener("keydown", (e) => {
    if (/^(INPUT|SELECT)$/.test(e.target.tagName) && e.target.type !== "checkbox") { return; }
    if (e.key === "Escape" && !$("back").hidden) { return goBack(); }
    const steps = { ArrowDown: 80, ArrowUp: -80, PageDown: 0.9 * stage.clientHeight, PageUp: -0.9 * stage.clientHeight, Home: -1e9, End: 1e9 };
    if (sheet() && steps[e.key]) { e.preventDefault(); scrollBy(steps[e.key] * devicePixelRatio); }
});
new ResizeObserver(() => { if (assets.before && !shot) { show(); } }).observe(stage);

// ---- Adding a pack, and following its files ----

addEventListener("dragover", (e) => { e.preventDefault(); document.body.classList.add("dropping"); });
addEventListener("dragleave", (e) => { if (!e.relatedTarget) { document.body.classList.remove("dropping"); } });
addEventListener("drop", async (e) => {
    e.preventDefault();
    document.body.classList.remove("dropping");
    for (const file of e.dataTransfer.files) {
        note(`Adding ${file.name}...`);
        const answer = await fetch("/api/pack?name=" + encodeURIComponent(file.name), { method: "POST", body: file });
        if (!answer.ok) { return note(await answer.text(), true); }
        state.ticked.unshift((await answer.json()).id);
    }
    await readPacks();
    await usePacks();
});

try {
    await readPacks();
    const own = packs.filter((p) => p.kind === "pack");
    const given = own.filter((p) => p.given);
    const kept = shot ? null : localStorage.getItem("packs");
    state.ticked = (given.length ? given : own.filter((p) => kept === null ? p.own : kept.split(",").includes(p.id))).map((p) => p.id);
    Object.assign(camera, startCamera(kind() === "world" ? name() : ""));
    $("search").value = isSearch() ? name() : "";
    if (shot) {
        document.body.className = "shot";
        Object.assign(stage, { width: shot[0], height: shot[1] });
    }
    await usePacks();
    if (shot) {
        const failed = $("note").className === "problem" ? $("note").textContent : null;
        await fetch("/api/shot", { method: "POST", body: failed ?? await new Promise((done) => stage.toBlob(done)) });
    }
    else {
        new EventSource("/api/changes").onmessage = async () => {
            const had = packs.some((p) => p.own);
            await readPacks();
            // Drawn for the first time while the page was open.
            if (!had) { state.ticked.unshift(...packs.filter((p) => p.own).map((p) => p.id)); }
            await usePacks();
        };
    }
}
catch (e) {
    note(e.message, true);
    if (shot) { await fetch("/api/shot", { method: "POST", body: String(e.stack) }); }
}
