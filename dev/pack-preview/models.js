// Reads textures, models and block states from the packs, the way Minecraft 1.20.1 does.
// A model becomes a list of quads: { p: 4 corners, uv, image, tint, normal, cull, shade, glow }, one block being 1 wide.

export const full = (id) => id.includes(":") ? id : "minecraft:" + id;
/** kubejs has the items and blocks Monifactory's scripts make: a name, and the layers (picture and colour) or the cube's picture, where they are not what the id says. */
export const { parents, materials, kubejs } = await (await fetch("materials.json")).json();
/** A white second colour means the material has none, and the game then takes its first: GregTech's Material.getLayerARGB, and IGTTool for tools. */
for (const material of Object.values(materials)) { if (material[2] === "#ffffff") { material[2] = material[1]; } }

export const DIRECTIONS = { down: [0, -1, 0], up: [0, 1, 0], north: [0, 0, -1], south: [0, 0, 1], west: [-1, 0, 0], east: [1, 0, 0] };
/** The corners of each face in the game's order: 0 takes the element's "from", 1 its "to". */
export const CORNERS = {
    down: [[0, 0, 1], [0, 0, 0], [1, 0, 0], [1, 0, 1]], up: [[0, 1, 0], [0, 1, 1], [1, 1, 1], [1, 1, 0]],
    north: [[1, 1, 0], [1, 0, 0], [0, 0, 0], [0, 1, 0]], south: [[0, 1, 1], [0, 0, 1], [1, 0, 1], [1, 1, 1]],
    west: [[0, 1, 0], [0, 0, 0], [0, 0, 1], [0, 1, 1]], east: [[1, 1, 1], [1, 0, 1], [1, 0, 0], [1, 1, 0]]
};
const faceUv = (dir, [x0, y0, z0], [x1, y1, z1]) => ({
    down: [x0, 16 - z1, x1, 16 - z0], up: [x0, z0, x1, z1], north: [16 - x1, 16 - y1, 16 - x0, 16 - y0],
    south: [x0, 16 - y1, x1, 16 - y0], west: [z0, 16 - y1, z1, 16 - y0], east: [16 - z1, 16 - y1, 16 - z0, 16 - y0]
})[dir];

/** Turns a point round an axis (0 x, 1 y, 2 z) through a centre. */
export function turn(p, axis, degrees, centre = [0, 0, 0]) {
    if (!degrees) { return p; }
    const [a, b] = [(axis + 1) % 3, (axis + 2) % 3];
    const [cos, sin] = [Math.cos(degrees * Math.PI / 180), Math.sin(degrees * Math.PI / 180)];
    const out = [...p];
    out[a] = centre[a] + (p[a] - centre[a]) * cos - (p[b] - centre[b]) * sin;
    out[b] = centre[b] + (p[a] - centre[a]) * sin + (p[b] - centre[b]) * cos;
    return out;
}

const minus = (a, b) => [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
function normalOf([a, b, c]) {
    const [u, v] = [minus(b, a), minus(c, b)];
    const n = [u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0]];
    const length = Math.hypot(...n) || 1;
    return n.map((x) => x / length);
}

/** "minecraft:oak_log[axis=y]" as its id and its properties. */
export function parseBlock(text) {
    const [id, list] = text.replace("]", "").split("[");
    return { id: full(id), props: Object.fromEntries((list ?? "").split(",").filter(Boolean).map((p) => p.split("="))) };
}

/** The variant that agrees with most of the properties; one a block does not name counts as off. */
function pickVariant(variants, props) {
    const misses = (key) => key.split(",").filter((p) => p.includes("=")).filter((p) => (props[p.split("=")[0]] ?? "false") !== p.split("=")[1]).length;
    const best = Object.keys(variants).sort((a, b) => misses(a) - misses(b))[0];
    return [variants[best]].flat()[0];
}

function matches(when, props) {
    if (!when) { return true; }
    if (when.OR) { return when.OR.some((w) => matches(w, props)); }
    if (when.AND) { return when.AND.every((w) => matches(w, props)); }
    return Object.entries(when).every(([k, v]) => String(v).split("|").includes(props[k] ?? "false"));
}

/** What GregTech makes of a material, by the words in materials.json: the ids, with % for its name, and the picture of its set each one has. */
const SHAPES = {
    ingot: { "%_ingot": "ingot", "%_nugget": "nugget", "%_block": "block" }, gem: { "%_gem": "gem", "flawless_%_gem": "gem_flawless", "exquisite_%_gem": "gem_exquisite", "%_block": "block" },
    dust: { "%_dust": "dust", "small_%_dust": "dust_small", "tiny_%_dust": "dust_tiny" }, hot: { "hot_%_ingot": "ingot_hot" },
    ore: { "raw_%": "raw_ore", "crushed_%_ore": "crushed", "purified_%_ore": "crushed_purified", "refined_%_ore": "crushed_refined", "impure_%_dust": "dust_impure", "pure_%_dust": "dust_pure", "%_ore": "ore", "deepslate_%_ore": "ore", "raw_%_block": "raw_ore_block" },
    plate: { "%_plate": "plate", "double_%_plate": "plate_double" }, dense: { "dense_%_plate": "plate_dense" }, foil: { "%_foil": "foil" }, rod: { "%_rod": "rod" }, long: { "long_%_rod": "rod_long" }, bolt: { "%_bolt": "bolt", "%_screw": "screw" },
    gear: { "%_gear": "gear" }, smallgear: { "small_%_gear": "gear_small" }, ring: { "%_ring": "ring" }, round: { "%_round": "round" }, rotor: { "%_rotor": "rotor" }, spring: { "%_spring": "spring" }, smallspring: { "small_%_spring": "spring_small" },
    finewire: { "fine_%_wire": "wire_fine" }, lens: { "%_lens": "lens" }, blade: { "%_turbine_blade": "turbine_blade" }, frame: { "%_frame": "frame_gt" }, liquid: { "%_bucket": "liquid" }, gas: { "%_bucket": "gas" }, molten: { "%_bucket": "molten" }, plasma: { "%_bucket": "plasma" },
    tools: { "%_buzz_saw_blade": "tool_head_buzz_saw", "%_screwdriver_tip": "tool_head_screwdriver", "%_drill_head": "tool_head_drill", "%_chainsaw_head": "tool_head_chainsaw", "%_wrench_tip": "tool_head_wrench", "%_wire_cutter_head": "tool_head_wire_cutter" }
};
const BLOCKS = ["block", "ore", "raw_ore_block", "frame_gt"];
const TOOLS = "axe butchery_knife buzzsaw crowbar file hammer hoe knife mining_hammer mortar pickaxe saw screwdriver scythe shovel spade sword wire_cutter wrench lv_chainsaw hv_chainsaw iv_chainsaw lv_drill mv_drill hv_drill ev_drill iv_drill lv_screwdriver hv_screwdriver iv_screwdriver lv_wirecutter hv_wirecutter iv_wirecutter lv_wrench hv_wrench iv_wrench".split(" ");
/** Minecraft has these itself, so GregTech makes none. */
const VANILLA = /^(raw_)?(iron|gold|copper|netherite|coal|diamond|emerald|lapis|redstone|nether_quartz|amethyst|flint|glowstone|obsidian|bone|glass)_(ingot|gem|block|ore)$|^deepslate_(iron|gold|copper|coal|diamond|emerald|lapis|redstone)_ore$|^raw_(iron|gold|copper)$|^(iron|gold)_nugget$|^(redstone|glowstone)_dust$/;

/** GregTech makes double plates only of ingots that can be hammered, which plastics cannot. */
const isDoubled = (name, words) => /\bingot\b/.test(words) && !/rubber|poly|epoxy|kapton/.test(name);

/** Every pattern of an id in the order above. */
const PATTERNS = Object.values(SHAPES).flatMap(Object.keys);

/** What an item is called, without the game's colour codes. */
export function nameIn(names, id) {
    const key = full(id).replace(":", ".").replaceAll("/", ".");
    return (kubejs[id]?.name ?? names["block." + key] ?? names["item." + key] ?? names["material." + key] ?? names["fluid." + key] ?? id.split(":").pop().split("_").map((w) => w.charAt(0).toUpperCase() + w.slice(1)).join(" ")).replace(/§./g, "");
}

/** By id: { material, icon } for what has a picture in its material's set, { material, tool } for a tool. */
const MADE = new Map();
for (const [name, material] of Object.entries(materials)) {
    for (const word of material[3].split(" ")) {
        const soft = /rubber|poly|^wood$/.test(name);
        for (const [pattern, icon] of Object.entries(word === "tools" && soft ? {} : SHAPES[word] ?? {})) { if (!VANILLA.test(pattern.replace("%", name)) && (icon !== "plate_double" || isDoubled(name, material[3]))) { MADE.set("gtceu:" + pattern.replace("%", name), { name, material, icon, pattern, order: PATTERNS.indexOf(pattern) }); } }
        if (word !== "tools") { continue; }
        for (const tool of soft ? ["mallet", "plunger"] : TOOLS) { MADE.set("gtceu:" + (/^[lmhei]v_/.test(tool) ? tool.replace("_", `_${name}_`) : `${name}_${tool}`), { name, material, tool }); }
    }
}
export const materialItems = () => [...MADE.keys()];
export const madeOf = (id) => MADE.get(id);
/** Whether a pack changes what a material's item looks like. looks has every model of GregTech's sets and tools, and whether it is changed. */
export function isRestyled(id, looks) {
    const { material: [own], icon, tool } = MADE.get(id);
    if (tool) { return looks["item/tools/" + tool]; }
    if (/_bucket$/.test(id)) { return looks["item/bucket/bucket"]; }
    for (let set = own; set; set = parents[set]) {
        const look = `${BLOCKS.includes(icon) ? "block" : "item"}/material_sets/${set}/${icon}`;
        if (look in looks) { return looks[look]; }
    }
    return false;
}
const materialBlock = (id) => BLOCKS.includes(MADE.get(id)?.icon) ? MADE.get(id) : null;

/** Everything the page reads for one set of ticked packs. */
export class Assets {
    kept = new Map();

    constructor(layers) { this.layers = layers; }

    keep(key, make) {
        if (!this.kept.has(key)) { this.kept.set(key, make()); }
        return this.kept.get(key);
    }

    url(id, folder, ending) {
        const [space, name] = full(id).split(":");
        return `/r/${this.layers}/assets/${space}/${folder}/${name}${ending}`;
    }

    json(id, folder, ending = ".json") {
        const url = this.url(id, folder, ending);
        return this.keep(url, async () => {
            const answer = await fetch(url);
            // Packs hold JSON with comments and trailing commas, which the game accepts.
            return answer.ok ? JSON.parse((await answer.text()).replace(/^\uFEFF/, "").replace(/("(?:\\.|[^"\\])*")|\/\/.*|\/\*[\s\S]*?\*\//g, "$1").replace(/,(\s*[}\]])/g, "$1")) : null;
        });
    }

    /** A texture: its picture (the frame now shown), its pixels and whether it has holes ("cutout") or see-through parts ("blend"). */
    image(id) {
        return this.keep("image " + full(id), async () => {
            const answer = await fetch(this.url(id, "textures", ".png"));
            const bitmap = answer.ok ? await createImageBitmap(await answer.blob(), { colorSpaceConversion: "none" }).catch(() => null) : null;
            if (!bitmap) { return this.missing(id); }
            const about = bitmap.height > bitmap.width ? (await this.json(id, "textures", ".png.mcmeta"))?.animation : null;
            const width = about?.width ?? bitmap.width;
            const height = about ? about.height ?? bitmap.width : bitmap.height;
            const picture = new OffscreenCanvas(width, height);
            const context = picture.getContext("2d", { willReadFrequently: true });
            const count = Math.max(1, Math.floor(bitmap.height / height));
            const frames = (about?.frames ?? [...Array(count).keys()]).map((f) => typeof f === "number" ? { index: f, time: about?.frametime ?? 1 } : { index: f.index, time: f.time ?? about.frametime ?? 1 });
            const image = { id, picture, width, height, version: 0, frame: -1, data: null, kind: "solid" };
            image.show = (tick) => {
                let left = tick % frames.reduce((sum, f) => sum + f.time, 0);
                const frame = frames.findIndex((f) => (left -= f.time) < 0);
                if (frame === image.frame) { return; }
                image.frame = frame;
                image.version++;
                context.clearRect(0, 0, width, height);
                context.drawImage(bitmap, 0, -frames[frame].index * height);
                image.data = context.getImageData(0, 0, width, height);
            };
            image.show(0);
            for (let i = 3; i < image.data.data.length; i += 4) {
                const alpha = image.data.data[i];
                if (alpha > 25 && alpha < 230) { image.kind = "blend"; break; }
                if (alpha <= 25) { image.kind = "cutout"; }
            }
            image.moves = frames.length > 1;
            return image;
        });
    }

    /** What a casing shows in an assembled multiblock, a picture named beside its plain one (LDLib's "connection"). Null when it has none. */
    joined(image) {
        return this.keep("joined " + image.id, async () => {
            const name = image.missing ? null : (await this.json(image.id, "textures", ".png.mcmeta"))?.ldlib?.connection;
            const found = name && await this.image(name);
            return found && !found.missing ? found : null;
        });
    }

    /** The game's purple and black squares. */
    missing(id) {
        const picture = new OffscreenCanvas(16, 16);
        const context = picture.getContext("2d");
        context.fillRect(0, 0, 16, 16);
        context.fillStyle = "#f800f8";
        context.fillRect(8, 0, 8, 8);
        context.fillRect(0, 8, 8, 8);
        return { id, picture, width: 16, height: 16, version: 0, data: context.getImageData(0, 0, 16, 16), kind: "solid", missing: true, show() { } };
    }

    /** Those of all mods in one. */
    names() { return this.json("all:en_us", "lang"); }

    async nameOf(id) { return nameIn(await this.names(), id); }

    // ---- Models ----

    /** A model with everything it takes from its parents. spec is an id or a model written in place. */
    model(spec) {
        if (typeof spec !== "string") { return this.withParents(spec); }
        return this.keep("model " + full(spec), async () => {
            if (/^(minecraft:)?builtin\//.test(spec)) { return { root: spec.split("/")[1], textures: {}, display: {} }; }
            const json = await this.json(spec, "models");
            return json ? this.withParents(json) : null;
        });
    }

    async withParents(json) {
        const parent = (json.parent && await this.model(json.parent)) || { textures: {}, display: {} };
        return {
            root: parent.root, textures: { ...parent.textures, ...json.textures }, display: { ...parent.display, ...json.display },
            elements: json.elements ?? parent.elements, guiLight: json.gui_light ?? parent.guiLight, special: json.loader ? json : parent.special,
            // A barrel's model names only the parts that differ from the plain barrel's.
            parts: json.model_parts ? { ...parent.parts, ...Object.fromEntries(Object.entries(json.model_parts).map(([name, part]) => [name, { ...parent.parts?.[name], ...part, textures: { ...parent.parts?.[name]?.textures, ...part.textures } }])) } : parent.parts
        };
    }

    textureId(model, name) {
        for (let i = 0; i < 20 && name?.startsWith("#"); i++) { name = model.textures[name.slice(1)]; }
        return !name || name.startsWith("#") ? "missing" : name;
    }

    /** The quads of a model, turned as its block state says. */
    async quads(model, props = {}, state = {}) {
        if (!model) { return this.quads(await this.model({ parent: "minecraft:block/cube_all", textures: { all: "missing" } })); }
        const special = model.special;
        if (special?.loader === "gtceu:machine") { return this.machineQuads(special, props, state); }
        if (special?.loader === "forge:composite") {
            const children = await Promise.all(Object.values(special.children).filter((c) => c.parent || c.elements).map((c) => this.withParents(c)));
            return (await Promise.all(children.map((c) => this.quads({ ...c, textures: { ...model.textures, ...c.textures } }, props, state)))).flat();
        }
        if (special?.loader === "forge:separate_transforms") { return this.quads(await this.withParents(state.icon && special.perspectives.gui || special.base), props, state); }
        if (special?.loader === "sophisticatedstorage:simple_composite") { return (await Promise.all(Object.values(special.parts).map(async (c) => this.quads(await this.withParents({ ...c, textures: model.textures }), props, state)))).flat(); }
        if (special?.loader === "sophisticatedbackpacks:backpack") {
            const bag = await this.model("sophisticatedbackpacks:block/backpack_base");
            return this.tinted(await this.quads({ ...bag, textures: { ...bag.textures, clips: special.clipsTexture } }, props, state), ["#cc613a", "#622e1a"]);
        }
        if (model.parts) { return (await Promise.all([model.parts.base, model.parts.tier].map(async (part) => this.quads(await this.withParents({ parent: part.model, textures: part.textures }), props, state)))).flat(); }
        const out = [];
        for (const element of model.elements ?? []) {
            for (const [dir, face] of Object.entries(element.faces)) {
                const image = await this.image(this.textureId(model, face.texture.startsWith("#") ? face.texture : "#" + face.texture));
                if (image.id.endsWith("block/void")) { continue; }
                out.push(this.quad(element, dir, face, image, state));
            }
        }
        return out;
    }

    quad(element, dir, face, image, state) {
        const uv = face.uv ?? faceUv(dir, element.from, element.to);
        const shift = (face.rotation ?? 0) / 90;
        let p = CORNERS[dir].map((c) => c.map((end, i) => (end ? element.to : element.from)[i]));
        if (element.rotation) {
            const { axis, angle, origin, rescale } = element.rotation;
            const along = "xyz".indexOf(axis);
            const grow = rescale ? 1 / Math.cos(angle * Math.PI / 180) : 1;
            p = p.map((c) => turn(c, along, angle, origin).map((x, i) => i === along ? x : origin[i] + (x - origin[i]) * grow));
        }
        const rotate = (c, centre) => turn(turn(c, 0, -(state.x ?? 0), centre), 1, -(state.y ?? 0), centre);
        p = p.map((c) => rotate(c.map((x) => x / 16), [0.5, 0.5, 0.5]));
        const quad = {
            p, image, tint: face.tintindex ?? -1, normal: normalOf(p), cull: face.cullface && rotate(DIRECTIONS[face.cullface] ?? DIRECTIONS[dir]).map(Math.round),
            shade: element.shade !== false, glow: Boolean(element.forge_data?.block_light ?? face.forge_data?.block_light),
            uv: [0, 1, 2, 3].map((i) => (i + shift) % 4).map((i) => [uv[i < 2 ? 0 : 2] / 16, uv[i === 0 || i === 3 ? 1 : 3] / 16])
        };
        if (state.uvlock && (state.x || state.y)) {
            const [name] = Object.entries(DIRECTIONS).find(([, d]) => d.every((x, i) => Math.round(quad.normal[i]) === x)) ?? [];
            if (name) { quad.uv = p.map((c) => c.map((x) => x * 16)).map((c) => faceUv(name, c, c)).map((c) => [c[0] / 16, c[1] / 16]); }
        }
        return quad;
    }

    /** GregTech's machines: one model per state (working, formed...), and parts of a formed multiblock wear its casing. */
    async machineQuads(json, props, state) {
        const wanted = { recipe_logic_status: "idle", working_enabled: "true", ...props };
        const parts = (json.multipart ?? []).filter((part) => matches(part.when, wanted)).map((part) => [part.apply].flat()[0]);
        if (json.variants && Object.keys(json.variants).length > 0 && (!json.multipart || wanted.has_rotor === "true")) { parts.push(pickVariant(json.variants, wanted)); }
        const out = [];
        for (const part of parts) {
            const model = await this.model(part.model);
            if (!model) { continue; }
            const casing = props.casing ? Object.fromEntries((json.replaceable_textures ?? []).map((name) => [name, props.casing])) : {};
            out.push(...await this.quads({ ...model, textures: { ...model.textures, ...casing } }, props, state));
        }
        return out;
    }

    /** The quads of a block as it stands in the world, a machine or coil at work or not; or as an icon in a slot, for which a model may have another look. */
    block(text, running = false, icon = false) {
        return this.keep(`block ${running} ${icon} ${text}`, async () => {
            const { id, props: given } = parseBlock(text);
            const props = { ...running && { recipe_logic_status: "working", active: "true", lit: "true" }, ...given };
            if (/^minecraft:(water|lava)$/.test(id)) { return fluid(await this.image(id.replace(":", ":block/") + "_still")); }
            if (/^minecraft:(trapped_|ender_)?chest$/.test(id)) { return this.chest(id, props); }
            const material = materialBlock(id);
            const states = await this.json(id, "blockstates");
            if (material && !states) {
                const model = await this.materialModel(material, "block/material_sets");
                const base = material.icon === "ore" ? await this.quads(await this.model("block/" + (id.includes("deepslate_") ? "deepslate" : "stone"))) : [];
                return this.tinted([...base, ...await this.quads(model, props, { icon })], await this.coloursOf(material));
            }
            // Machines that Monifactory's scripts add have no list of states in any pack, but Greg Pictures has their models.
            const machine = states ? null : await this.model(id.replace(":", ":block/machine/"));
            if (machine) { return this.quads(machine, props, { y: { north: 0, east: 90, south: 180, west: 270 }[props.facing] ?? 0 }); }
            const parts = states?.multipart ? states.multipart.filter((part) => matches(part.when, props)).map((part) => [part.apply].flat()[0]) : [states?.variants ? pickVariant(states.variants, props) : { model: "missing" }];
            const quads = await Promise.all(parts.map(async (part) => this.quads(await this.model(part.model), props, part)));
            return this.tintedBlock(id, quads.flat());
        });
    }

    async isBlock(id) { return Boolean(materialBlock(full(id)) || /^(minecraft:)?(\w+_)?chest$/.test(id) || await this.json(id, "blockstates") || await this.model(full(id).replace(":", ":block/machine/"))); }

    async materialModel({ material, icon }, folder) {
        for (let set = material[0]; set; set = parents[set]) {
            const model = await this.model(`gtceu:${folder}/${set}/${icon}`);
            if (model) { return model; }
        }
        return null;
    }

    /** The two colours of what is made of a material. The pack may bring the first, as CompatGregtechGui.Metals does it; molten metal keeps its own. */
    async coloursOf({ name, material: [, main, second] }) { return [(await this.json("gregsheet:metals", "look"))?.[name] ?? main, second]; }

    tinted(quads, [main, second]) { return quads.map((q) => ({ ...q, colour: q.tint === 0 ? rgb(main) : q.tint === 1 ? rgb(second) : q.colour })); }

    /** The colours the game gives grass, leaves and water: those of a plains biome. */
    async tintedBlock(id, quads) {
        const name = id.split(":")[1];
        const map = /leaves$|^vine$/.test(name) ? "foliage" : /grass|fern|sugar_cane/.test(name) ? "grass" : null;
        const colour = name === "birch_leaves" ? rgb("#80a755") : name === "spruce_leaves" ? rgb("#619961") : name === "lily_pad" ? rgb("#208030") : name === "redstone_wire" ? rgb("#fc3100") : map && await this.biomeColour(map);
        return colour ? quads.map((q) => q.tint >= 0 ? { ...q, colour } : q) : quads;
    }

    async biomeColour(map) {
        const { data, width, height } = await this.image("colormap/" + map);
        const at = (Math.floor(0.68 * (height - 1)) * width + Math.floor(0.2 * (width - 1))) * 4;
        return [...data.data.slice(at, at + 3)].map((c) => c / 255);
    }

    async chest(id, { facing = "south", type = "single" }) {
        const kind = id.endsWith("ender_chest") ? "ender" : id.includes("trapped") ? "trapped" : "normal";
        const image = await this.image(`entity/chest/${kind}${type === "single" ? "" : "_" + type}`);
        const [x, w, lock] = { single: [1, 14, [7, 2]], left: [0, 15, [0, 1]], right: [1, 15, [15, 1]] }[type];
        const boxes = [cuboid(image, 0, 19, [w, 10, 14], [x, 0, 1]), cuboid(image, 0, 0, [w, 5, 14], [x, 9, 1]), cuboid(image, 0, 0, [lock[1], 4, 1], [lock[0], 7, 15])].flat();
        const degrees = { south: 0, east: 90, north: 180, west: 270 }[facing];
        return boxes.map((q) => ({ ...q, p: q.p.map((c) => turn(c, 1, degrees, [0.5, 0.5, 0.5])), normal: turn(q.normal, 1, degrees) }));
    }

    // ---- Items ----

    /** How an item is drawn in a slot: flat layers, or quads with the turn its model gives them there. */
    item(id) {
        return this.keep("item " + full(id), async () => {
            const [space, name] = full(id).split(":");
            const made = MADE.get(full(id));
            const model = await this.model(`${space}:item/${name}`);
            const colours = made && await this.coloursOf(made);
            if (!model && made?.tool) { return { layers: await this.layersOf(await this.model("gtceu:item/tools/" + made.tool), [null, ...colours]) }; }
            if (!model && /^(liquid|gas|molten|plasma)$/.test(made?.icon)) { return { layers: await this.bucket(await this.model("gtceu:item/bucket/bucket"), full(id).replace(/_bucket$/, "")) }; }
            if (!model && made && !materialBlock(full(id))) { return { layers: await this.layersOf(await this.materialModel(made, "item/material_sets"), colours) }; }
            if (!model && materialBlock(full(id))) { return { quads: await this.block(full(id), false, true), display: (await this.model("block/block")).display.gui, light: "side" }; }
            const block = (await this.model("block/block")).display.gui;
            // KubeJS makes an item's model from its picture alone, and a block's from one for all its sides.
            const own = kubejs[full(id)];
            if (!model && own?.cube) { return { quads: await this.quads(await this.withParents({ parent: "block/cube_all", textures: { all: own.cube } })), display: block, light: "side" }; }
            if (!model) { return { layers: await Promise.all((own?.layers ?? [`${space}:item/${name}`]).map((layer) => layer.split(" ")).map(async ([picture, colour]) => ({ image: await this.image(picture), colour }))) }; }
            if (model.special?.loader === "forge:fluid_container") { return { layers: await this.bucket(model, model.special.fluid) }; }
            if (model.root === "generated") { return { layers: await this.layersOf(model, /potion$/.test(name) ? ["#385dc6"] : made && !made.tool ? colours : []) }; }
            if (/chest$/.test(name) && model.root === "entity") { return { quads: await this.chest(full(id), {}), display: model.display.gui, light: "side" }; }
            if (model.root === "entity") {
                // Drawers are drawn as they stand in the world.
                const quads = await this.json(id, "blockstates") ? await this.block(full(id)) : [];
                return quads.length > 0 ? { quads, display: block, light: "side" } : { layers: [{ image: await this.image(this.textureId(model, "#particle")) }] };
            }
            const display = /backpack$/.test(model.special?.loader) ? { rotation: [30, 225, 0], translation: [0, 1.25, 0], scale: [0.9, 0.9, 0.9] } : model.display.gui ?? (model.parts && block);
            return { quads: await this.tintedBlock(full(id), await this.quads(model, {}, { icon: true })), display, light: model.guiLight ?? "side" };
        });
    }

    /** A bucket with a fluid in it: the fluid's own picture, cut out with a mask. A gas has it upside down. */
    async bucket(model, fluid) {
        const [base, mask] = await Promise.all(["#base", "#fluid"].map((name) => this.image(this.textureId(model, name))));
        const { image, colour, gas } = await this.fluidPicture(full(fluid ?? "water"));
        const size = Math.max(base.width, mask.width);
        const [whole, part] = [new OffscreenCanvas(size, size), new OffscreenCanvas(size, size)];
        const [on, under] = [whole.getContext("2d"), part.getContext("2d")];
        for (const c of [on, under]) { c.imageSmoothingEnabled = false; }
        under.drawImage(image.picture, 0, 0, size, size);
        if (colour) {
            under.globalCompositeOperation = "multiply";
            under.fillStyle = colour;
            under.fillRect(0, 0, size, size);
        }
        under.globalCompositeOperation = "destination-in";
        under.drawImage(mask.picture, 0, 0, size, size);
        if (gas) { on.setTransform(-1, 0, 0, -1, size, size); }
        on.drawImage(base.picture, 0, 0, size, size);
        if (!mask.missing) { on.drawImage(part, 0, 0); }
        const cover = model.textures.cover && await this.image(this.textureId(model, "#cover"));
        // Forge's own cover is only a mask for the bucket's picture, which lies there already.
        if (cover && !cover.missing && model.special.cover_is_mask === false) { on.drawImage(cover.picture, 0, 0, size, size); }
        return [{ image: { picture: whole } }];
    }

    async fluidPicture(id) {
        const [space, name] = id.split(":");
        // Beside its plain one a material may have liquid_x, molten_x and x_plasma.
        const [, before, melted, boiled, after] = /^(liquid|molten)_(.+)$|^(.+)_(gas|plasma)$/.exec(name) ?? [];
        const other = space === "gtceu" && materials[melted ?? boiled];
        const made = MADE.get(id + "_bucket") ?? (other ? { material: other, icon: before ?? after } : null);
        const kube = space === "kubejs" ? [`kubejs:block/antimatter/${name.replace(/_?antimatter_?/, "")}`, `kubejs:block/mod/thermal/elemental_dusts/${name.replace("molten_", "")}_still`] : [];
        const own = made ? ["gtceu:block/fluids/fluid." + name] : [...kube, `${space}:block/fluids/fluid.${name}`, `${space}:block/fluid_${name}_still`, `${space}:block/${name}_still`, `${space}:block/fluid/${name}_still`, `${space}:block/fluids/${name}_still`, `${space}:block/fluids/${name}`, `${space}:block/${name}`];
        for (const file of own) {
            const image = await this.image(file);
            if (!image.missing) { return { image, colour: id === "minecraft:water" ? "#3f76e4" : null, gas: made?.icon === "gas" }; }
        }
        for (let set = made?.material[0]; set; set = parents[set]) {
            const image = await this.image(`gtceu:block/material_sets/${set}/${made.icon}`);
            if (!image.missing) { return { image, colour: made.material[1], gas: made.icon === "gas" }; }
        }
        return { image: await this.image("block/water_still"), colour: "#8a8f99", gas: false };
    }

    async layersOf(model, colours) {
        const out = [];
        for (let i = 0; model?.textures["layer" + i]; i++) { out.push({ image: await this.image(this.textureId(model, "#layer" + i)), colour: colours[i] }); }
        return out;
    }
}

export const rgb = (hex) => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255);

/** Water or lava standing in a block, a little lower than full. */
function fluid(image) {
    const element = { from: [0, 0, 0], to: [16, 14.2, 16] };
    const colour = image.id.includes("water") ? rgb("#3f76e4") : null;
    return Object.keys(CORNERS).map((dir) => ({ ...Assets.prototype.quad(element, dir, { cullface: dir }, image, {}), colour, fluid: true }));
}

/** A box of an entity's model, with the game's way of laying its six sides out on the texture from (u, v). */
export function cuboid(image, u, v, [w, h, d], [x, y, z], grow = 0, [across, down] = [64, 64]) {
    const [x0, y0, z0, x1, y1, z1] = [x - grow, y - grow, z - grow, x + w + grow, y + h + grow, z + d + grow];
    const at = [[x1, y0, z0], [x1, y1, z0], [x0, y1, z0], [x0, y0, z1], [x1, y0, z1], [x1, y1, z1], [x0, y1, z1], [x0, y0, z0]];
    const [a, b, c, e, f, g] = [u, u + d, u + d + w, u + d + w + w, u + d + w + d, u + d + w + d + w];
    const [i, j, k] = [v, v + d, v + d + h];
    return [
        [[4, 3, 7, 0], b, i, c, j], [[1, 2, 6, 5], c, j, e, i], [[7, 3, 6, 2], a, j, b, k], [[0, 7, 2, 1], b, j, c, k], [[4, 0, 1, 5], c, j, f, k], [[3, 4, 5, 6], f, j, g, k]
    ].map(([corners, u0, v0, u1, v1]) => {
        const p = corners.map((n) => at[n].map((t) => t / 16));
        const normal = normalOf(p);
        return { p, image, tint: -1, normal, shade: true, uv: [[u1, v0], [u0, v0], [u0, v1], [u1, v1]].map(([s, t]) => [s / across, t / down]) };
    });
}
