// Shows what a resource pack looks like, in the world and on the game's screens, without opening Minecraft.
// Minecraft 1.20.1, GregTech, Monifactory and the mods in pack-preview/mods.json lie underneath, and the pack goes on top, as in the game.
//
//   node dev/pack-preview.mjs                      then open http://localhost:5174/
//   node dev/pack-preview.mjs <folder or .zip>...  the same with these packs, the first one on top
//   node dev/pack-preview.mjs --shot out.png --view world:machines [pack]...   saves one picture and stops
//
// Greg Pictures, the user's own pack, is drawn here from resourcepack/pack.py (a bit over a minute; needs Python with Pillow) and again
// after each change to those scripts. It goes to .tools/pack-preview, never into the game: that is dev/pack.ps1.
// Packs are also found in the resourcepacks folder of this project and of Monifactory (or MONIFACTORY_DIR).
// Saving a file in an unzipped pack updates the page. The first start downloads about 190 MB of base textures
// to .tools/pack-preview (git-ignored: Minecraft's textures may not be passed on).
//
// --view: world:<scene>, screen:<name>, item:<id>, items:<search>, picture:<id>, pictures:<search>, chests:,
// recipes:<search> (type:assembler, makes:<id>, uses:<id> or a word). Names are the ones in the page's address.
// Options for --shot: --size 1280x720, --mode before|after|compare (items and chests start with compare), --scroll 900 (pixels down,
// for items and chests), --running (machines at work), --scale 3 (GUI scale).
// Other: --port 5174, --browser <program> (for --shot; Chrome, Chromium or Edge).

import http from "node:http";
import https from "node:https";
import tls from "node:tls";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import zlib from "node:zlib";
import crypto from "node:crypto";
import { spawn, spawnSync } from "node:child_process";
import { fileURLToPath } from "node:url";

const here = path.dirname(fileURLToPath(import.meta.url));
const root = path.resolve(here, "..");
const webDir = path.join(here, "pack-preview");
/** A git work folder uses the downloads of the main one. */
const mainRoot = (() => { try { return path.resolve(/^gitdir: (.+)[\\/]\.git[\\/]worktrees[\\/]/.exec(fs.readFileSync(path.join(root, ".git"), "utf8"))[1]); } catch { return root; } })();
const baseDir = path.join(mainRoot, ".tools/pack-preview/base");
const toolsDir = path.join(root, ".tools/pack-preview");
const scripts = path.join(root, "resourcepack");
const greg = path.join(toolsDir, "Greg Pictures.zip");
const ownPacks = path.join(root, "resourcepacks");
/** How the machines changed from version to version, a finished page of its own. It is only on the PC where it was made. */
const history = path.join(mainRoot, ".tools/pack-preview/history.html");
const game = process.env.MONIFACTORY_DIR || path.join(os.homedir(), "curseforge/minecraft/Instances/Monifactory");

const options = { port: "5174", view: "", size: "1280x720", mode: "", scale: "", scroll: "", browser: "", shot: "" };
const flags = new Set();
const givenPacks = [];
for (let args = process.argv.slice(2), i = 0; i < args.length; i++) {
    const name = args[i].replace(/^--/, "");
    if (!args[i].startsWith("--")) { givenPacks.push(path.resolve(args[i])); }
    else if (name in options) { options[name] = args[++i] ?? ""; }
    else { flags.add(name); }
}
const missing = givenPacks.find((p) => !fs.existsSync(p));
if (missing) { console.error(`There is no pack at ${missing}`); process.exit(1); }

// ---- Reading packs ----

/** A zip read in place: only its list of files is kept, and a file is unpacked when it is asked for. */
class Zip {
    constructor(file) {
        this.fd = fs.openSync(file, "r");
        const size = fs.fstatSync(this.fd).size;
        const tail = this.read(Math.max(0, size - 65557), Math.min(size, 65557));
        const end = tail.lastIndexOf(Buffer.from("PK\x05\x06", "latin1"));
        if (end < 0) { throw new Error(`${path.basename(file)} is not a zip file`); }
        const list = this.read(tail.readUInt32LE(end + 16), tail.readUInt32LE(end + 12));
        this.files = new Map();
        for (let p = 0; p + 46 <= list.length && list.readUInt32LE(p) === 0x02014b50;) {
            const [nameLength, extra, comment] = [list.readUInt16LE(p + 28), list.readUInt16LE(p + 30), list.readUInt16LE(p + 32)];
            const name = list.toString("utf8", p + 46, p + 46 + nameLength).replaceAll("\\", "/");
            if (!name.endsWith("/")) { this.files.set(name, { method: list.readUInt16LE(p + 10), size: list.readUInt32LE(p + 20), at: list.readUInt32LE(p + 42) }); }
            p += 46 + nameLength + extra + comment;
        }
    }

    read(at, length) {
        const buffer = Buffer.alloc(length);
        fs.readSync(this.fd, buffer, 0, length, at);
        return buffer;
    }

    get(name) {
        const f = this.files.get(name);
        if (!f) { return null; }
        const head = this.read(f.at, 30);
        const data = this.read(f.at + 30 + head.readUInt16LE(26) + head.readUInt16LE(28), f.size);
        return f.method === 0 ? data : zlib.inflateRawSync(data);
    }

    list() { return [...this.files.keys()]; }
    close() { fs.closeSync(this.fd); }
}

class Folder {
    constructor(dir) { this.dir = dir; }

    get(name) {
        const file = path.resolve(this.dir, name);
        return file.startsWith(this.dir + path.sep) && fs.existsSync(file) && fs.statSync(file).isFile() ? fs.readFileSync(file) : null;
    }

    list() {
        return fs.readdirSync(this.dir, { recursive: true, withFileTypes: true }).filter((e) => e.isFile())
            .map((e) => path.relative(this.dir, path.join(e.parentPath ?? e.path, e.name)).replaceAll("\\", "/"));
    }

    close() { }
}

/** One layer. Its files may lie one folder deeper, as in a pack zipped together with its folder. */
class Pack {
    constructor(file, name, kind) {
        this.file = file;
        this.kind = kind;
        this.id = crypto.createHash("sha1").update(file).digest("hex").slice(0, 8);
        this.name = name ?? path.basename(file).replace(/\.zip$/i, "");
        this.source = fs.statSync(file).isDirectory() ? new Folder(file) : new Zip(file);
        this.names = this.source.list();
        const first = this.names.filter((n) => /(^|\/)assets\//.test(n)).sort((a, b) => a.length - b.length)[0] ?? "";
        this.prefix = first.slice(0, first.search(/(^|\/)assets\//) + (/^assets\//.test(first) ? 0 : 1));
        try { this.about = JSON.parse(this.get("pack.mcmeta")).pack.description; } catch { this.about = ""; }
        if (typeof this.about !== "string") { this.about = this.about?.text ?? ""; }
    }

    get(name) { return this.source.get(this.prefix + name); }
    /** Its files by their names in the game. */
    files() { return this.known ??= new Set(this.names.map((n) => n.slice(this.prefix.length))); }
    has(name) { return this.files().has(name); }
    stamp() { return fs.statSync(this.file).mtimeMs; }
}

// ---- The base textures ----

const curse = (file) => { const [project, id] = file.split("/"); return `https://www.cursemaven.com/curse/maven/x-${project}/${id}/x-${project}-${id}.jar`; };
/** The upper one wins. pack.py finds the jars by the start of their names. */
const bases = [
    { name: "Monifactory", file: "monifactory", sha: null, url: "https://codeload.github.com/ThePansmith/Monifactory/zip/76c9b8e1278aace2e0048248987db614de25578a", keep: /^[^/]+\/kubejs\/(assets\/.*)$/ },
    { name: "GregTech 7.5.3", file: "gtceu-7.5.3.jar", sha: "d6560d8b695828a763389d3f45e0210ef70c1892c7b1633ac458544905df1a0d", url: "https://www.cursemaven.com/curse/maven/gregtechceu-modern-890405/7917773/gregtechceu-modern-890405-7917773.jar" },
    { name: "LDLib", file: "ldlib.jar", inside: ["gtceu-7.5.3.jar", /ldlib-forge.*\.jar$/], mod: true },
    ...JSON.parse(fs.readFileSync(path.join(webDir, "mods.json"), "utf8")).map(([name, file, sha]) => ({ name, file: `${name}-${file.split("/")[1]}.jar`, sha, url: curse(file), mod: true })),
    { name: "Forge", file: "forge-47.4.28.jar", sha: "9a6e4341cb5fc92ac6efdea4a9bc7e83cdec75c0f996f9af376c58af7ea7bf97", url: "https://maven.minecraftforge.net/net/minecraftforge/forge/1.20.1-47.4.28/forge-1.20.1-47.4.28-universal.jar", mod: true },
    { name: "Minecraft 1.20.1", file: "minecraft-1.20.1.jar", sha: "56b71336d2b4fdffd197f56595b0da93e32a946f78f382a299b8f4b92758bb0f", url: "https://piston-data.mojang.com/v1/objects/0c3ec587af28e5a785c0b4a7b8a30f9a8f78f838/client.jar" }
];

/** Checked against the certificates Node brings along: a Linux package of Node may look for the system's in the wrong place. */
function get(url) {
    return new Promise((resolve, reject) => {
        https.get(url, { ca: tls.rootCertificates }, (answer) => {
            if (answer.headers.location) { answer.resume(); return resolve(get(new URL(answer.headers.location, url))); }
            if (answer.statusCode !== 200) { answer.resume(); return reject(new Error(`${answer.statusCode} from ${url}`)); }
            const parts = [];
            answer.on("data", (part) => parts.push(part)).on("end", () => resolve(Buffer.concat(parts))).on("error", reject);
        }).on("error", reject);
    });
}

async function download(base) {
    const target = path.join(baseDir, base.file);
    if (fs.existsSync(target)) { return; }
    if (base.inside) {
        const jar = new Zip(path.join(baseDir, base.inside[0]));
        fs.writeFileSync(target, jar.get(jar.list().find((name) => base.inside[1].test(name))));
        return jar.close();
    }
    console.log(`Downloading ${base.name}...`);
    // The mods' server drops a download now and then.
    const data = await get(base.url).catch(() => get(base.url)).catch(() => get(base.url));
    const sha = crypto.createHash("sha256").update(data).digest("hex");
    if (base.sha && sha !== base.sha) { throw new Error(`${base.name} is not the file it should be (sha256 ${sha})`); }
    const part = `${target}.${process.pid}.part`;
    fs.rmSync(part, { recursive: true, force: true });
    fs.writeFileSync(part, data);
    if (base.keep) {
        const zip = new Zip(part);
        const folder = part + "s";
        fs.rmSync(folder, { recursive: true, force: true });
        for (const name of zip.list()) {
            const file = base.keep.exec(name)?.[1];
            if (!file || file.split("/").includes("..")) { continue; }
            fs.mkdirSync(path.dirname(path.join(folder, file)), { recursive: true });
            fs.writeFileSync(path.join(folder, file), zip.get(name));
        }
        zip.close();
        fs.rmSync(part);
        fs.renameSync(folder, target);
    }
    else { fs.renameSync(part, target); }
}

// ---- The layers ----

let packs = [];
/** Reads the pack list again. A pack that did not change keeps its open file. */
function findPacks() {
    const inFolder = (dir) => !fs.existsSync(dir) ? [] : fs.readdirSync(dir).sort().map((n) => path.join(dir, n))
        .filter((f) => /\.zip$/i.test(f) || fs.existsSync(path.join(f, "pack.mcmeta")) || fs.existsSync(path.join(f, "assets")));
    // The game's folder has Greg Pictures as it was last put there, which would only be the same pack twice.
    const drawn = fs.existsSync(greg) ? [greg] : [];
    const others = [...inFolder(ownPacks), ...inFolder(path.join(game, "resourcepacks"))].filter((f) => !drawn.length || !/^Greg Pictures(\.zip)?$/.test(path.basename(f)));
    const wanted = [...new Set([...givenPacks, ...drawn, ...others])].map((f) => [f, null, "pack"])
        .concat(bases.map((b) => [path.join(baseDir, b.file), b.name, "base"]));
    const old = packs;
    packs = wanted.flatMap(([file, name, kind]) => {
        const same = old.find((p) => p.file === file && p.source instanceof Zip && p.opened === p.stamp());
        if (same) { return [same]; }
        try {
            const pack = new Pack(file, name, kind);
            pack.opened = pack.stamp();
            return [pack];
        } catch (e) {
            console.error(`Skipped ${file}: ${e.message}`);
            return [];
        }
    });
    for (const p of old) { if (!packs.includes(p)) { p.source.close(); } }
}

/** What the page asks for with a list of pack ids: those packs, topmost first, over the base. */
const layersOf = (ids) => [...ids.split(",").map((id) => packs.find((p) => p.id === id && p.kind === "pack")).filter(Boolean), ...packs.filter((p) => p.kind === "base")];

/** The pictures of each item KubeJS makes. */
const kubejs = Object.fromEntries(Object.entries(JSON.parse(fs.readFileSync(path.join(webDir, "materials.json"), "utf8")).kubejs)
    .map(([id, { cube, layers }]) => [id, cube ? [cube] : layers?.map((layer) => layer.split(" ")[0]) ?? [id.replace(":", ":item/")]]));

/** Every item with a model, those that look different with the ticked packs, and all pictures in these packs. */
function catalog(ids) {
    const layers = layersOf(ids);
    const ticked = layers.filter((layer) => layer.kind === "pack");
    const [items, pictures, looks, shapes] = [new Set(Object.keys(kubejs)), new Set(), new Set(), {}];
    for (const layer of layers) {
        for (const name of layer.names) {
            const [, space, folder, file, ending] = /^assets\/([^/]+)\/(models\/item|textures)\/(.+)\.(json|png)$/.exec(name.slice(layer.prefix.length)) ?? [];
            const [, block] = /^assets\/gtceu\/models\/(block\/material_sets\/.+)\.json$/.exec(name.slice(layer.prefix.length)) ?? [];
            if (block) { looks.add(block); }
            if (folder === "models/item" && ending === "json" && !file.includes("/") && space !== "forge") {
                items.add(`${space}:${file}`);
                // The shape Greg Pictures gives an ingot is in the name of its picture: ingots/steel_shiny.
                if (layer.kind === "pack" && space === "gtceu" && file.endsWith("_ingot")) { shapes[`${space}:${file}`] ??= /item\/ingots\/([a-z]+)_/.exec(layer.get(name.slice(layer.prefix.length)))?.[1]; }
            }
            else if (folder === "models/item" && space === "gtceu") { looks.add("item/" + file); }
            else if (folder === "textures" && ending === "png" && layer.kind === "pack") { pictures.add(`${space}:${file}`); }
        }
    }
    const known = new Map();
    /** Whether a model, a picture in it or a model it builds on comes from a ticked pack. */
    const differs = (model) => {
        if (known.has(model)) { return known.get(model); }
        known.set(model, false);
        const file = `assets/${model.replace(":", "/models/")}.json`;
        const layer = layers.find((l) => l.has(file));
        const yes = layer?.kind === "pack" || Boolean(layer) && [...new Set(layer.get(file).toString().match(/"[\w.-]*:?[\w./-]+"/g))].map((s) => s.slice(1, -1)).some((s) => {
            const id = s.includes(":") ? s : "minecraft:" + s;
            return ticked.some((l) => l.has(`assets/${id.replace(":", "/textures/")}.png`)) || differs(id);
        });
        known.set(model, yes);
        return yes;
    };
    const changed = ticked.length === 0 ? [] : [...items].filter((id) => (kubejs[id] ?? [id.replace(":", ":item/")]).some((picture) => pictures.has(picture)) || differs(id.replace(":", ":item/")));
    return { shapes, items: [...items].sort(), changed: changed.sort(), pictures: [...pictures].sort(), looks: Object.fromEntries([...looks].map((look) => [look, differs("gtceu:" + look)])) };
}

// ---- Recipes ----

let recipes = null;

/**
 * Every recipe as a line: "assembler/name|items in|fluids in|items out|fluids out|ticks|EU per tick|notes", "shaped/name|rows|letters|out" and "smelting/name|in|out".
 * Those of GregTech and Monifactory are in recipes.json, read from their source; the game makes them while it starts, and more of them for every material, which are
 * not here. The mods' own come from their jars, without what Monifactory takes away. A tag in them stands for the first item it has.
 */
function readRecipes() {
    const { types, removed, recipes: lines } = JSON.parse(fs.readFileSync(path.join(webDir, "recipes.json"), "utf8"));
    const tags = new Map();
    const fits = (rule, text) => [rule].flat().some((r) => r.startsWith("/") ? new RegExp(r.slice(1)).test(text) : r === text);
    const idOf = (one) => Array.isArray(one) ? idOf(one[0]) : one?.item ?? (one?.tag ? "#" + one.tag : null);
    // Minecraft's and Forge's items come first in a tag.
    for (const layer of packs.filter((p) => p.kind === "base").reverse()) {
        for (const name of layer.names) {
            const [, space, kind, file] = /^data\/([^/]+)\/(recipes|tags\/items)\/(.+)\.json$/.exec(name) ?? [];
            if (!kind) { continue; }
            let json;
            try { json = JSON.parse(layer.source.get(name)); } catch { continue; }
            if (kind !== "recipes") { tags.set(`${space}:${file}`, [...tags.get(`${space}:${file}`) ?? [], ...json.values.map((v) => v.id ?? v)]); continue; }
            const { type = "", pattern, key, ingredients, ingredient, result, count } = json.type === "forge:conditional" ? json.recipes[0].recipe : json;
            const [simple] = /(smelting|blasting|smoking|stonecutting)$/.exec(type) ?? [];
            const [out, inputs] = [result?.item ?? result, pattern ? Object.values(key).map(idOf) : simple ? [idOf(ingredient)] : ingredients?.map(idOf)];
            if (typeof out !== "string" || !inputs?.every(Boolean) || !(pattern || simple || /shapeless/.test(type))) { continue; }
            const about = { id: [`${space}:${file}`], mod: [space], type: [type], output: [out], input: inputs };
            if (removed.some((rule) => Object.entries(rule).every(([part, want]) => about[part].some((text) => fits(want, text))))) { continue; }
            const made = `${result.count ?? count ?? 1}*${out}`;
            // The letters are named anew, as some are the signs that part a line.
            const rows = pattern?.map((row) => [...row].map((c) => c === " " ? " " : String.fromCharCode(65 + Object.keys(key).indexOf(c))).join(""));
            lines.push(pattern ? `${rows.length > 3 ? "table" : "shaped"}/${space}:${file}|${rows}|${inputs.map((id, i) => String.fromCharCode(65 + i) + "=" + id).join(" ")}|${made}` : `${simple ?? "shapeless"}/${space}:${file}|${inputs.join(" ")}|${made}`);
        }
    }
    const members = (tag, seen = new Set()) => seen.has(tag) ? [] : (seen.add(tag), (tags.get(tag) ?? []).flatMap((id) => id.startsWith("#") ? members(id.slice(1), seen) : [id]));
    const first = (tag) => { const all = members(tag); return all.find((id) => id.startsWith("minecraft:")) ?? all.find((id) => id.startsWith("gtceu:")) ?? all[0]; };
    const used = new Set(lines.flatMap((line) => line.match(/#[\w:./-]+/g) ?? []).map((tag) => tag.includes(":") ? tag.slice(1) : "gtceu:" + tag.slice(1)));
    return JSON.stringify({ types, tags: Object.fromEntries([...used].map((tag) => [tag, first(tag)])), recipes: lines });
}

// ---- Greg Pictures ----

let drawing = null;
/** Why the scripts, as they are now, gave no pack. */
let failed = null;
const pythons = ["python3", "python"];

/** Draws the pack when its scripts are not the ones it was last drawn with. The old one stays until the new one is done. */
function drawGreg() {
    if (!fs.existsSync(path.join(scripts, "pack.py"))) { return Promise.resolve(); }
    const hash = crypto.createHash("sha1");
    for (const name of fs.readdirSync(scripts).filter((n) => n.endsWith(".py")).sort()) { hash.update(name).update(fs.readFileSync(path.join(scripts, name))); }
    const stamp = hash.digest("hex");
    const note = path.join(toolsDir, "Greg Pictures.txt");
    if (drawing?.stamp === stamp) { return drawing.done; }
    if (!drawing && (failed?.stamp === stamp || (fs.existsSync(greg) && fs.existsSync(note) && fs.readFileSync(note, "utf8") === stamp))) { return Promise.resolve(); }
    drawing?.child?.kill();
    const mine = drawing = { stamp };
    // Another preview may be at it: a few --shot at once, or one beside the open page.
    const lock = path.join(toolsDir, "drawing.txt");
    const isBusy = () => {
        try {
            const [pid, its] = fs.readFileSync(lock, "utf8").split(" ");
            return Number(pid) !== process.pid && its === stamp && process.kill(Number(pid), 0);
        } catch { return false; }
    };
    if (isBusy()) {
        mine.done = new Promise((resolve) => {
            const wait = setInterval(() => {
                if (isBusy()) { return; }
                clearInterval(wait);
                if (drawing === mine) { drawing = null; }
                changed();
                resolve(drawGreg());
            }, 500);
        });
        return mine.done;
    }
    fs.writeFileSync(lock, `${process.pid} ${stamp}`);
    const python = pythons.find((name) => spawnSync(name, ["-c", "import PIL"]).status === 0);
    if (!python) {
        drawing = null;
        failed = { stamp, text: "Greg Pictures needs Python with Pillow to be drawn: python -m pip install pillow" };
        console.error(failed.text);
        return Promise.resolve();
    }
    console.log("Drawing Greg Pictures from pack.py, a bit over a minute...");
    const out = mine.out = fs.mkdtempSync(path.join(toolsDir, "drawing-"));
    const jar = (start) => path.join(baseDir, bases.find((b) => b.file.startsWith(start)).file);
    mine.child = spawn(python, [path.join(scripts, "pack.py"), out, jar("gtceu-"), path.join(baseDir, "monifactory/assets"), jar("monilabs-")], { env: { ...process.env, PYTHONDONTWRITEBYTECODE: "1" }, stdio: ["ignore", "ignore", "pipe"] });
    let trouble = "";
    mine.child.stderr.on("data", (text) => { trouble += text; });
    mine.done = new Promise((resolve) => mine.child.on("close", (code) => {
        if (drawing === mine) {
            drawing = null;
            failed = code === 0 ? null : { stamp, text: "pack.py stopped: " + trouble.trim().split("\n").slice(-1) };
            if (failed) { console.error(trouble); }
            else {
                // Windows does not replace a file that is open.
                for (const pack of packs.filter((p) => p.file === greg)) { pack.source.close(); packs.splice(packs.indexOf(pack), 1); }
                fs.renameSync(path.join(out, "Greg Pictures.zip"), greg);
                fs.writeFileSync(note, stamp);
                console.log("Greg Pictures is drawn.");
            }
            fs.rmSync(lock, { force: true });
            changed();
        }
        fs.rmSync(out, { recursive: true, force: true });
        resolve(drawing?.done);
    }));
    return mine.done;
}
process.on("exit", () => {
    if (!drawing?.child) { return; }
    drawing.child.kill();
    fs.rmSync(drawing.out, { recursive: true, force: true });
    fs.rmSync(path.join(toolsDir, "drawing.txt"), { force: true });
});
for (const signal of ["SIGINT", "SIGTERM"]) { process.on(signal, () => process.exit(1)); }

// ---- Telling the page about changes ----

const pages = new Set();
let changeTimer = null;
function changed() {
    clearTimeout(changeTimer);
    changeTimer = setTimeout(() => {
        watch();
        findPacks();
        drawGreg();
        for (const page of pages) { page.write("data: changed\n\n"); }
    }, 150);
}

/** Every folder has its own watch: Node before 20 cannot watch a whole tree on Linux. Called again after a change, for new folders. */
const watched = new Map();
function watch() {
    for (const [dir, watcher] of watched) { if (!fs.existsSync(dir)) { watcher.close(); watched.delete(dir); } }
    const inside = (dir) => fs.readdirSync(dir, { withFileTypes: true }).filter((e) => e.isDirectory()).flatMap((e) => tree(path.join(dir, e.name)));
    const tree = (dir) => [dir, ...inside(dir)];
    const places = [webDir, scripts, ownPacks, path.join(game, "resourcepacks"), ...givenPacks].filter((p) => fs.existsSync(p));
    for (const place of places.flatMap((p) => fs.statSync(p).isDirectory() ? tree(p) : [p])) {
        if (!watched.has(place)) { watched.set(place, fs.watch(place, changed).on("error", () => watched.delete(place))); }
    }
}

// ---- The page ----

const types = { ".html": "text/html; charset=utf-8", ".css": "text/css; charset=utf-8", ".js": "application/javascript; charset=utf-8", ".json": "application/json; charset=utf-8", ".png": "image/png" };

function send(res, status, type, body) {
    res.writeHead(status, { "Content-Type": type, "Cache-Control": "no-store" });
    res.end(body);
}

function readBody(req, limit) {
    return new Promise((resolve, reject) => {
        const parts = [];
        let size = 0;
        req.on("data", (part) => {
            size += part.length;
            if (size > limit) { reject(new Error("That file is too big.")); req.destroy(); }
            else { parts.push(part); }
        });
        req.on("end", () => resolve(Buffer.concat(parts)));
        req.on("error", reject);
    });
}

let takeShot = () => { };
let waiting = null;

async function serve(req, res) {
    const url = new URL(req.url, "http://localhost");
    const route = decodeURIComponent(url.pathname);
    // Only this PC, by its own name: another web page must not reach this server through a made-up address.
    if (!/^(localhost|127\.0\.0\.1):\d+$/.test(req.headers.host ?? "")) { return send(res, 403, "text/plain", "Not allowed"); }
    if (req.method === "POST") {
        // Only this page may send files: another web page open in the browser has a different origin.
        if (req.headers.origin !== `http://${req.headers.host}`) { return send(res, 403, "text/plain", "Not allowed"); }
        if (route === "/api/shot") { takeShot(await readBody(req, 1e8)); return send(res, 200, "text/plain", "ok"); }
        const name = path.basename(url.searchParams.get("name") ?? "").replace(/[^\w .()+-]/g, "_");
        if (route !== "/api/pack" || !/^[^.].*\.zip$/i.test(name)) { return send(res, 400, "text/plain", "Only a .zip resource pack can be added."); }
        const file = path.join(ownPacks, name);
        if (fs.existsSync(file)) { return send(res, 409, "text/plain", `${name} is already in the resourcepacks folder.`); }
        // Looked through beside the folder first, so a broken file never shows up in it.
        const part = path.join(toolsDir, "added.zip");
        fs.writeFileSync(part, await readBody(req, 1e9));
        try { new Pack(part).source.close(); }
        catch { fs.rmSync(part); return send(res, 400, "text/plain", `${name} could not be read as a .zip.`); }
        fs.mkdirSync(ownPacks, { recursive: true });
        fs.renameSync(part, file);
        findPacks();
        return send(res, 200, types[".json"], JSON.stringify({ id: packs.find((p) => p.file === file).id }));
    }
    if (route === "/api/packs") {
        const list = packs.map((p) => ({ id: p.id, name: p.name, about: p.about, kind: p.kind, mod: bases.find((b) => b.name === p.name)?.mod, given: givenPacks.includes(p.file), own: p.file === greg }));
        return send(res, 200, types[".json"], JSON.stringify({ packs: list, drawing: Boolean(drawing), failed: failed?.text, history: fs.existsSync(history) }));
    }
    if (route === "/api/catalog") { return send(res, 200, types[".json"], JSON.stringify(catalog(url.searchParams.get("packs") ?? ""))); }
    if (route === "/api/recipes") { return send(res, 200, types[".json"], recipes ??= readRecipes()); }
    if (route === "/history.html" && fs.existsSync(history)) { return send(res, 200, types[".html"], fs.readFileSync(history)); }
    if (route === "/api/wait") { waiting = res; return; }
    if (route === "/api/changes") {
        res.writeHead(200, { "Content-Type": "text/event-stream", "Cache-Control": "no-cache" });
        res.write(": connected\n\n");
        pages.add(res);
        req.on("close", () => pages.delete(res));
        return;
    }
    const asset = /^\/r\/([\w,]*)\/(assets\/.+)$/.exec(route);
    if (asset && /\/lang\/\w+\.json$/.test(asset[2])) {
        // The game adds up the names of all packs, where any other file comes from the topmost pack that has it.
        // "all" stands for every mod at once.
        const inAll = new RegExp(`^${asset[2].replace("/all/", "/[^/]+/")}$`);
        const names = layersOf(asset[1]).reverse().flatMap((layer) => [...layer.files()].filter((name) => inAll.test(name)).map((name) => { try { return JSON.parse(layer.get(name)); } catch { return {}; } }));
        return send(res, 200, types[".json"], JSON.stringify(Object.assign({}, ...names)));
    }
    if (asset) {
        for (const layer of layersOf(asset[1])) {
            const data = layer.get(asset[2]);
            if (data) { return send(res, 200, types[path.extname(asset[2])] ?? "application/octet-stream", data); }
        }
        return send(res, 404, "text/plain", "Not in any pack");
    }
    const file = path.resolve(webDir, "." + (route === "/" ? "/index.html" : route));
    if (!file.startsWith(webDir + path.sep) || !fs.existsSync(file)) { return send(res, 404, "text/plain", "Not found"); }
    send(res, 200, types[path.extname(file)] ?? "application/octet-stream", fs.readFileSync(file));
}

// ---- One picture, without a window ----

function findBrowser() {
    const windows = ["PROGRAMFILES", "PROGRAMFILES(X86)", "LOCALAPPDATA"].map((v) => process.env[v]).filter(Boolean)
        .flatMap((dir) => ["Google/Chrome/Application/chrome.exe", "Microsoft/Edge/Application/msedge.exe"].map((p) => path.join(dir, p)));
    const linux = (process.env.PATH ?? "").split(path.delimiter).flatMap((dir) => ["google-chrome", "chromium", "chromium-browser", "microsoft-edge"].map((n) => path.join(dir, n)));
    return options.browser || [...windows, ...linux].find((f) => fs.existsSync(f));
}

function shoot(port) {
    const browser = findBrowser();
    if (!browser) { console.error("--shot needs Chrome, Chromium or Edge. Give its place with --browser."); process.exit(1); }
    const [width, height] = options.size.split("x").map(Number);
    const wants = new URLSearchParams({ view: options.view || "world:machines", shot: `${width}x${height}` });
    if (options.mode) { wants.set("mode", options.mode); }
    if (options.scale) { wants.set("scale", options.scale); }
    if (options.scroll) { wants.set("scroll", options.scroll); }
    if (flags.has("running")) { wants.set("running", "1"); }
    // In build, not in .tools: a browser installed as a snap may not write to hidden folders.
    fs.mkdirSync(path.join(root, "build"), { recursive: true });
    const profile = fs.mkdtempSync(path.join(root, "build/pack-preview-"));
    // With --dump-dom the browser leaves by itself once the page is loaded, and the page counts as loading until /api/wait is
    // answered. Stopping it from here would not do: a browser installed as a snap may not be stopped by other programs.
    const child = spawn(browser, ["--headless=new", "--dump-dom", "--no-first-run", "--use-angle=swiftshader", "--enable-unsafe-swiftshader", `--user-data-dir=${profile}`, `http://localhost:${port}/#${wants}`], { stdio: "ignore" });
    let end = [1, "The browser closed without a picture."];
    child.on("error", (e) => { console.error(e.message); process.exit(1); });
    child.on("exit", () => {
        (end[0] ? console.error : console.log)(end[1]);
        fs.rmSync(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 100 });
        process.exit(end[0]);
    });
    const stop = (...how) => {
        clearTimeout(timer);
        end = how;
        waiting?.end();
        setTimeout(() => child.kill("SIGKILL"), 10000);
    };
    const timer = setTimeout(() => stop(1, "The picture took over a minute, so it was given up."), 60000);
    takeShot = (png) => {
        if (png.subarray(1, 4).toString() !== "PNG") { return stop(1, png.toString()); }
        fs.writeFileSync(options.shot, png);
        stop(0, `Saved ${path.resolve(options.shot)}`);
    };
}

// ---- Start ----

for (const dir of [baseDir, toolsDir]) { fs.mkdirSync(dir, { recursive: true }); }
try {
    await Promise.all(bases.filter((b) => !b.inside).map(download));
    await Promise.all(bases.filter((b) => b.inside).map(download));
}
catch (e) { console.error(`Could not download the base textures: ${e.message}`); process.exit(1); }
findPacks();
if (!options.shot) { drawGreg(); }
else if (givenPacks.length === 0 && options.mode !== "before") {
    await drawGreg();
    findPacks();
}
const server = http.createServer((req, res) => serve(req, res).catch((e) => { if (!res.headersSent) { send(res, 500, "text/plain", e.message); } }));
server.on("error", (e) => {
    console.error(e.code === "EADDRINUSE" ? `Port ${options.port} is in use. Try --port 5175.` : e.message);
    process.exit(1);
});
server.listen(options.shot ? 0 : Number(options.port), "127.0.0.1", () => {
    if (options.shot) { return shoot(server.address().port); }
    watch();
    console.log(`Pack preview: http://localhost:${options.port}/`);
    console.log(`Packs: ${packs.filter((p) => p.kind === "pack").map((p) => p.name).join(", ") || `none yet. Put one in ${ownPacks} or drop its .zip on the page.`}`);
});
