// Draws the game's screens from the packs' textures, with the positions Minecraft 1.20.1 and GregTech 7.5.3 use.

import { icon, player, coloured } from "./world.js";

export const machines = await (await fetch("machines.json")).json();

const COLOURS = { 0: "#000000", 1: "#0000aa", 2: "#00aa00", 3: "#00aaaa", 4: "#aa0000", 5: "#aa00aa", 6: "#ffaa00", 7: "#aaaaaa", 8: "#555555", 9: "#5555ff", a: "#55ff55", b: "#55ffff", c: "#ff5555", d: "#ff55ff", e: "#ffff55", f: "#ffffff" };
/** Titles, which are dark grey without Dark Mode Everywhere. */
const LABEL = "#ffffff";
const dimmed = new WeakMap();

/**
 * A picture of a window as Monifactory's Dark Mode Everywhere shows it at its setting Toasted Light, which the user plays with: greys half as bright, strong
 * colours nearly as they are (its dark_position_tex.fsh). Items, fluids and text stay as they are.
 */
function toasted(image) {
    if (dimmed.get(image)?.version === image.version) { return dimmed.get(image).picture; }
    const { data } = image.data;
    const pixels = new ImageData(new Uint8ClampedArray(data), image.width, image.height);
    for (let i = 0; i < data.length; i += 4) {
        const [r, g, b] = [data[i] / 255, data[i + 1] / 255, data[i + 2] / 255];
        const grey = 0.299 * r + 0.587 * g + 0.114 * b;
        const by = 2 - Math.hypot(Math.abs(r - grey) ** 0.701, Math.abs(g - grey) ** 0.413, Math.abs(b - grey) ** 0.886) ** 0.35;
        for (let k = 0; k < 3; k++) { pixels.data[i + k] = data[i + k] / by; }
    }
    const picture = new OffscreenCanvas(image.width, image.height);
    picture.getContext("2d").putImageData(pixels, 0, 0);
    dimmed.set(image, { version: image.version, picture });
    return picture;
}

/** Draws on one canvas in GUI pixels, each of them scale screen pixels wide. */
export class Gui {
    /** moving takes the pictures that change with time; look gives a window's picture as the game shows it. */
    constructor(context, assets, painter, scale, x, y, moving = new Set(), look = toasted) { Object.assign(this, { context, assets, painter, scale, x, y, moving, look }); }

    at(x, y) { return new Gui(this.context, this.assets, this.painter, this.scale, this.x + x, this.y + y, this.moving, this.look); }

    fill(x, y, w, h, colour) {
        const s = this.scale;
        this.context.fillStyle = colour;
        this.context.fillRect(Math.round((this.x + x) * s), Math.round((this.y + y) * s), Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)));
    }

    paint(picture, sx, sy, sw, sh, x, y, w, h) {
        if (sw <= 0 || sh <= 0) { return; }
        const s = this.scale;
        this.context.drawImage(picture, sx, sy, sw, sh, Math.round((this.x + x) * s), Math.round((this.y + y) * s), Math.round(w * s), Math.round(h * s));
    }

    /** A piece of a 256 x 256 sheet, as Minecraft cuts its screens. */
    async sheet(name, u, v, w, h, x, y) {
        const picture = this.look(await this.assets.image(name));
        const [a, b] = [picture.width / 256, picture.height / 256];
        this.paint(picture, u * a, v * b, w * a, h * b, x, y, w, h);
    }

    /** A picture, or the part of it from (u0, v0) to (u1, v1) counted 0 to 1. */
    async image(name, x, y, w, h, [u0, v0, u1, v1] = [0, 0, 1, 1]) {
        const picture = this.look(await this.assets.image(name));
        this.paint(picture, u0 * picture.width, v0 * picture.height, (u1 - u0) * picture.width, (v1 - v0) * picture.height, x, y, w, h);
    }

    /** A stretched picture whose border keeps its width. size is how big the picture counts as, whatever its resolution. */
    async frame(name, x, y, w, h, size = 16, border = 4) {
        const picture = this.look(await this.assets.image(name));
        const [a, b] = [picture.width / size, picture.height / size];
        const cuts = (length, at) => [[0, border, at, border], [border, size - 2 * border, at + border, length - 2 * border], [size - border, border, at + length - border, border]];
        for (const [u, uw, dx, dw] of cuts(w, x)) { for (const [v, vh, dy, dh] of cuts(h, y)) { this.paint(picture, u * a, v * b, uw * a, vh * b, dx, dy, dw, dh); } }
    }

    /** A picture of the pack as it is, as large as fits in 16 x 16. */
    async picture(id, x, y) {
        const image = await this.assets.image(id);
        const [w, h] = [image.width, image.height].map((n) => 16 * n / Math.max(image.width, image.height));
        this.paint(image.picture, 0, 0, image.width, image.height, x + (16 - w) / 2, y + (16 - h) / 2, w, h);
        this.moving.add(image);
    }

    async item(id, x, y, count, size = 16) {
        if (!id) { return; }
        const picture = await icon(this.painter, this.assets, id, size * this.scale);
        this.paint(picture, 0, 0, picture.width, picture.height, x, y, size, size);
        picture.moving.forEach((image) => this.moving.add(image));
        if (count > 1) { await this.text(String(count), x + 17 - await this.width(String(count)), y + 9, "#ffffff", true); }
    }

    async fluid(id, x, y) {
        const { image, colour } = await this.assets.fluidPicture(id);
        this.paint(colour ? coloured(image.picture, colour) : image.picture, 0, 0, image.width, image.height, x, y, 16, 16);
        this.moving.add(image);
    }

    // ---- Text, in the pack's own letters ----

    async glyphs() {
        const image = await this.assets.image("font/ascii");
        return this.assets.keep("glyphs", async () => {
            const cell = image.width / 16;
            const widths = Array.from({ length: 256 }, (_, i) => {
                for (let x = cell - 1; x >= 0; x--) {
                    for (let y = 0; y < cell; y++) { if (image.data.data[(((i >> 4) * cell + y) * image.width + (i % 16) * cell + x) * 4 + 3] > 0) { return Math.floor((x + 1) * 8 / cell + 0.5) + 1; } }
                }
                return 1;
            });
            widths[32] = 4;
            return { image, cell, widths, sheets: new Map() };
        });
    }

    async width(text) {
        const { widths } = await this.glyphs();
        return [...text.replace(/§./g, "")].reduce((sum, c) => sum + (widths[c.charCodeAt(0)] ?? 6), 0);
    }

    async text(text, x, y, colour = LABEL, shadow = false) {
        if (shadow) { await this.text(text.replace(/§./g, ""), x + 1, y + 1, "#" + [1, 3, 5].map((i) => (parseInt(colour.slice(i, i + 2), 16) >> 2).toString(16).padStart(2, "0")).join("")); }
        const { image, cell, widths, sheets } = await this.glyphs();
        for (let i = 0, now = colour; i < text.length; i++) {
            if (text[i] === "§") { now = COLOURS[text[++i]] ?? colour; continue; }
            const code = text.charCodeAt(i) < 256 ? text.charCodeAt(i) : 63;
            if (!sheets.has(now)) { sheets.set(now, coloured(image.picture, now)); }
            this.paint(sheets.get(now), (code % 16) * cell, (code >> 4) * cell, cell, cell, x, y, 8, 8);
            x += widths[code];
        }
    }

    async centred(text, x, y, colour, shadow) { await this.text(text, x - Math.floor(await this.width(text) / 2), y, colour, shadow); }
}

// ---- What lies in the slots ----

const BAG = [
    ["diamond_pickaxe"], ["iron_ingot", 48], ["gtceu:steel_ingot", 32], ["gtceu:copper_dust", 64], ["gtceu:lv_electric_motor", 12], ["gtceu:basic_electronic_circuit", 16], ["redstone", 64], ["gtceu:lv_machine_hull", 3], null,
    ["oak_log", 64], ["cobblestone", 64], ["gtceu:tin_plate", 24], ["gtceu:bronze_gear", 4], null, ["gtceu:vacuum_tube", 8], ["bread", 14], ["gtceu:crushed_nickel_ore", 40], ["glass", 32],
    ["gold_ingot", 9], ["coal", 64], ["gtceu:rubber_log", 21], null, ["gtceu:lv_conveyor_module", 2], ["water_bucket"], ["ender_pearl", 5], ["gtceu:silver_dust", 7], ["book"]
];
const HOTBAR = [["diamond_sword"], ["iron_pickaxe"], ["torch", 64], ["gtceu:lv_macerator", 2], ["cooked_beef", 32], ["furnace"], ["gtceu:cupronickel_coil_block", 16], ["bucket"], ["compass"]];
const LOOT = [
    ["gtceu:lv_robot_arm", 2], ["diamond", 5], ["gtceu:aluminium_crate"], ["emerald", 11], null, ["gtceu:good_electronic_circuit", 4], ["gtceu:titanium_ingot", 6], ["name_tag"], ["gtceu:gold_plate", 13],
    null, ["gtceu:lead_dust", 30], ["chest", 4], ["apple", 9], ["gtceu:heatproof_machine_casing", 11], ["quartz", 20], null, ["gtceu:stainless_steel_plate", 8], ["saddle"],
    ["iron_block", 3], ["gtceu:solid_machine_casing", 27], null, ["string", 17], ["gtceu:lv_electric_pump", 2], ["gtceu:iron_rod", 44], ["lapis_lazuli", 31], ["gtceu:coal_dust", 12], ["map"]
];

async function items(gui, list, x, y, across = 9) {
    for (let i = 0; i < list.length; i++) { if (list[i]) { await gui.item(list[i][0], x + i % across * 18, y + Math.floor(i / across) * 18, list[i][1]); } }
}

async function bag(gui, y) {
    await items(gui, BAG, 8, y);
    await items(gui, HOTBAR, 8, y + 58);
}

// ---- Minecraft's screens ----

/** Most of them: a 176 wide sheet with the player's things at the foot. more draws what is special about one. */
const vanilla = (title, sheet, height, more, titleAt = 8) => ({
    title, width: 176, height,
    draw: async (gui) => {
        await gui.sheet(`gui/container/${sheet}`, 0, 0, 176, height, 0, 0);
        if (titleAt === "middle") { await gui.centred(title, 88, 6); }
        else { await gui.text(title, titleAt, 6); }
        await gui.text("Inventory", 8, height - 94);
        await bag(gui, height - 82);
        await more?.(gui);
    }
});

const chest = (title, rows) => ({
    title, width: 176, height: 114 + rows * 18,
    draw: async (gui) => {
        await gui.sheet("gui/container/generic_54", 0, 0, 176, rows * 18 + 17, 0, 0);
        await gui.sheet("gui/container/generic_54", 0, 126, 176, 96, 0, rows * 18 + 17);
        await gui.text(title, 8, 6);
        await gui.text("Inventory", 8, rows * 18 + 20);
        await items(gui, rows > 3 ? [...LOOT, ...BAG.slice(9), ...LOOT.slice(9, 18)] : LOOT, 8, 18);
        await bag(gui, rows * 18 + 31);
    }
});

const smelter = (title, sheet) => vanilla(title, sheet, 166, async (gui) => {
    await gui.sheet(`gui/container/${sheet}`, 176, 4, 14, 10, 56, 40);
    await gui.sheet(`gui/container/${sheet}`, 176, 14, 15, 16, 79, 34);
    await items(gui, [["raw_iron", 24]], 56, 17);
    await items(gui, [["coal", 9]], 56, 53);
    await items(gui, [["iron_ingot", 7]], 116, 35);
}, "middle");

const SCREENS = {
    inventory: {
        title: "Inventory", width: 176, height: 166,
        draw: async (gui) => {
            await gui.sheet("gui/container/inventory", 0, 0, 176, 166, 0, 0);
            await gui.text("Crafting", 97, 8);
            const size = [49 * gui.scale, 70 * gui.scale];
            gui.paint(await player(gui.painter, gui.assets, size), 0, 0, ...size, 26, 8, 49, 70);
            for (const [i, part] of ["helmet", "chestplate", "leggings", "boots"].entries()) { await gui.image(`item/empty_armor_slot_${part}`, 8, 8 + i * 18, 16, 16); }
            await gui.image("item/empty_armor_slot_shield", 77, 62, 16, 16);
            await items(gui, [["oak_planks", 4], ["oak_planks", 4], ["oak_planks", 4], ["oak_planks", 4]], 98, 18, 2);
            await gui.item("crafting_table", 154, 28);
            await bag(gui, 84);
        }
    },
    chest: chest("Chest", 3),
    large_chest: chest("Large Chest", 6),
    crafting_table: vanilla("Crafting", "crafting_table", 166, async (gui) => {
        await items(gui, [["iron_ingot", 3], ["iron_ingot", 3], ["iron_ingot", 3], null, ["stick", 8], null, null, ["stick", 8], null], 30, 17, 3);
        await gui.item("iron_pickaxe", 124, 35);
    }, 29),
    furnace: smelter("Furnace", "furnace"),
    blast_furnace: smelter("Blast Furnace", "blast_furnace"),
    smoker: smelter("Smoker", "smoker"),
    shulker_box: vanilla("Shulker Box", "shulker_box", 166, (gui) => items(gui, LOOT, 8, 18)),
    dispenser: vanilla("Dispenser", "dispenser", 166, (gui) => items(gui, [["arrow", 32], null, ["fire_charge", 4], null, ["water_bucket"]], 62, 17, 3), "middle"),
    hopper: vanilla("Item Hopper", "hopper", 133, (gui) => items(gui, LOOT.slice(0, 4), 44, 20)),
    brewing_stand: vanilla("Brewing Stand", "brewing_stand", 166, async (gui) => {
        await gui.sheet("gui/container/brewing_stand", 176, 29, 12, 4, 60, 44);
        await items(gui, [["blaze_powder", 6]], 17, 17);
        await items(gui, [["nether_wart", 3]], 79, 17);
        for (const [x, y] of [[56, 51], [79, 58], [102, 51]]) { await gui.item("potion", x, y); }
    }, "middle"),
    anvil: vanilla("Repair & Name", "anvil", 166, async (gui) => {
        await gui.sheet("gui/container/anvil", 0, 166, 110, 16, 59, 20);
        await gui.text("Diamond Pickaxe", 62, 24, "#e0e0e0", true);
        await gui.item("diamond_pickaxe", 27, 47);
        await gui.item("diamond_pickaxe", 134, 47);
    }, 60),
    enchanting_table: vanilla("Enchant", "enchanting_table", 166, async (gui) => {
        for (let i = 0; i < 3; i++) { await gui.sheet("gui/container/enchanting_table", 0, 185, 108, 19, 60, 14 + 19 * i); }
        await gui.item("diamond_sword", 15, 47);
        await gui.item("lapis_lazuli", 35, 47, 12);
    }),
    stonecutter: vanilla("Stonecutter", "stonecutter", 166, async (gui) => {
        await gui.sheet("gui/container/stonecutter", 176, 0, 12, 15, 119, 15);
        for (const [i, id] of ["stone_slab", "stone_stairs", "stone_bricks", "chiseled_stone_bricks"].entries()) {
            await gui.sheet("gui/container/stonecutter", 0, i === 2 ? 184 : 166, 16, 18, 52 + i * 16, 14);
            await gui.item(id, 52 + i * 16, 16);
        }
        await gui.item("stone", 20, 33, 12);
        await gui.item("stone_bricks", 143, 33);
    })
};

// ---- GregTech's screens ----

const gt = (name) => "gtceu:gui/" + name;

// ---- What Gregsheet does to these windows in the game (CompatGregtechGui.Windows) ----

/** The panel in the metal of the machine's tier, where the pack has one: twice as sharp as the screen, a rim of 5 pixels around a middle of 40 that repeats. */
async function panel(gui, tier, w, h) {
    const image = await gui.assets.image(gt("base/tier_" + tier));
    const picture = gui.look(image);
    if (image.missing) { return gui.frame(gt("base/background"), 0, 0, w, h); }
    const parts = (size) => [[0, 5, 0], ...Array.from({ length: Math.ceil((size - 10) / 40) }, (_, i) => [5 + i * 40, Math.min(40, size - 10 - i * 40), 5]), [size - 5, 5, 45]];
    for (const [x, wide, u] of parts(2 * w)) { for (const [y, high, v] of parts(2 * h)) { gui.paint(picture, u, v, wide, high, x / 2, y / 2, wide / 2, high / 2); } }
}

/** Orange corners on a slot that takes items, green ones on a slot that gives them. */
function corners(gui, side, x, y) {
    for (const [left, top, right, bottom] of [[1, 1, 8, 2], [1, 1, 2, 8], [28, 34, 35, 35], [34, 28, 35, 35]]) { gui.fill(x + left / 2, y + top / 2, (right - left) / 2, (bottom - top) / 2, side ? "#5ce26e" : "#ff9632"); }
}

/** What the front of a machine shows at rest and at work, or its side for a generator. Null without Greg Pictures, whose fronts are 64 pixels wide. */
const inside = (assets, id) => assets.keep("inside " + id, async () => {
    const [rest, work] = await Promise.all([false, true].map((running) => assets.block(id + "[facing=south]", running)));
    const seen = (quads, side) => [...new Set(quads.filter((q) => Math.round(q.normal[side]) === (side === 2 ? 1 : -1) && q.image.width === 64 && /\/overlay_|\/projectors\//.test(q.image.id)).map((q) => q.image))];
    for (const side of [2, 0]) { if (seen(work, side).length > 0) { return [seen(rest, side), seen(work, side)]; } }
    return null;
});

/** The machine's inside as its progress bar: dark, and at work up to where the recipe is. Dark Mode Everywhere leaves it alone. */
function insideBar(gui, [rest, work], fill, x, y, w, h, done) {
    const draw = (picture, [u0, v0, u1, v1]) => gui.paint(picture, 12 + 40 * u0, 12 + 40 * v0, 40 * (u1 - u0), 40 * (v1 - v0), x + w * u0, y + h * v0, w * (u1 - u0), h * (v1 - v0));
    for (const image of rest) { draw(coloured(image.picture, "#808080"), [0, 0, 1, 1]); }
    for (const image of work) {
        draw(image.picture, fill === "UP_TO_DOWN" ? [0, 0, 1, done] : fill === "DOWN_TO_UP" ? [0, 1 - done, 1, 1] : [0, 0, done, 1]);
        gui.moving.add(image);
    }
    if (fill === "UP_TO_DOWN") { gui.fill(x + 1, y + done * h, w - 2, 0.5, "#ffecaa"); }
    else if (fill !== "DOWN_TO_UP") { gui.fill(x + done * w, y + 1, 0.5, h - 2, "#ffecaa"); }
}

/** A progress bar 65% done: the machine's inside, or else GregTech's picture, whose upper half is empty and lower half full. */
async function progress(gui, { picture, fill, x, y, w, h, own }, id) {
    const done = 0.65;
    const front = own && await inside(gui.assets, id);
    if (front) { return insideBar(gui, front, fill, x, y, w, h, done); }
    await gui.image(picture, x, y, w, h, [0, 0, 1, 0.5]);
    if (fill === "UP_TO_DOWN") { await gui.image(picture, x, y, w, h * done, [0, 0.5, 1, 0.5 + done / 2]); }
    else if (fill === "DOWN_TO_UP") { await gui.image(picture, x, y + h * (1 - done), w, h * done, [0, 1 - done / 2, 1, 1]); }
    else { await gui.image(picture, x, y, w * done, h, [0, 0.5, done, 1]); }
}

/** The slots and the bar of a recipe type, as GTRecipeTypeUI lays them out: rows of three, items before fluids. */
export function recipeLayout(type, steam) {
    const group = (side) => {
        const counts = [type.items[side], type.fluids[side]];
        const slots = [];
        let index = 0;
        counts.forEach((count, fluid) => {
            for (let i = 0; i < count; i++, index++) { slots.push({ x: index % 3 * 18 + 4, y: Math.floor(index / 3) * 18 + 4, fluid, index: i, side, overlay: type.slots[side * 2 + fluid + (i === count - 1 ? 4 : 0)] }); }
            index += (3 - index % 3) % 3;
        });
        return { slots, w: Math.max(...counts.map((c) => Math.min(c, 3))) * 18 + 8, h: counts.reduce((sum, c) => sum + Math.ceil(c / 3), 0) * 18 + 8 };
    };
    const [inputs, outputs] = [group(0), group(1)];
    const widest = Math.max(inputs.w, outputs.w);
    const [w, h] = [2 * widest + 40, Math.max(inputs.h, outputs.h)];
    const place = (g, x) => g.slots.map((s) => ({ ...s, x: s.x + x + Math.floor((widest - g.w) / 2), y: s.y + Math.floor((h - g.h) / 2) }));
    return {
        w, h, slots: [...place(inputs, 0), ...place(outputs, widest + 40)],
        bars: [{ x: widest + 10, y: Math.floor(h / 2) - 10, w: 20, h: 20, picture: gt("progress_bar/progress_bar_" + (steam && type.steamBar ? type.steamBar.replace("%s", steam) : type.bar)), fill: type.fill, own: true }], pictures: []
    };
}

/** fill gives what draws the thing in a slot; without it the first slots show ore, dust and water. */
export async function drawRecipe(gui, id, layout, steam, fill = (s) => s.index > 0 ? null : { draw: () => s.fluid ? gui.fluid("minecraft:water", s.x + 1, s.y + 1) : gui.item(s.side ? "gtceu:copper_dust" : "gtceu:crushed_copper_ore", s.x + 1, s.y + 1, s.side ? 6 : 24) }) {
    for (const s of layout.slots) {
        if (s.fluid) { await gui.frame(s.base ?? gt("base/fluid_slot"), s.x, s.y, 18, 18, 18, 1); }
        else { await gui.image(s.base ?? gt(steam ? `base/slot_${steam}` : "base/slot"), s.x, s.y, 18, 18); }
        if (s.overlay) { await gui.image(gt("overlay/" + s.overlay), s.x, s.y, 18, 18); }
        if (!s.fluid) { corners(gui, s.side, s.x, s.y); }
        await fill(s)?.draw();
    }
    for (const b of layout.bars) { await progress(gui, b, id); }
    for (const p of layout.pictures) { await gui.image(p.picture, p.x, p.y, p.w, p.h); }
}

/** A window of an electric machine: title and tabs outside it, its page on top and the player's things below. */
async function machineWindow(gui, id, tier, page, buttons, drawPage) {
    const [w, upper] = [Math.max(172, page.w + 8), Math.max(86, page.h + 8)];
    const h = upper + 86;
    const tabs = async (y, icon, chosen) => {
        await gui.image(gt("tab/tabs_left"), -20, y, 24, 24, [chosen ? 0.5 : 0, 1 / 3, chosen ? 1 : 0.5, 2 / 3]);
        await icon(-16, y + 4);
    };
    await tabs(32, (x, y) => gui.image(gt("overlay/tool_cover_settings"), x, y, 16, 16), false);
    await gui.frame(gt("base/title_bar_background"), 26, -16, w - 52, 16);
    await panel(gui, tier, w, h);
    await tabs(8, (x, y) => gui.item(id, x, y), true);
    const small = await icon(gui.painter, gui.assets, id, 11 * gui.scale);
    gui.paint(small, 0, 0, small.width, small.height, 30, -12, 11, 11);
    const [title, room] = [await gui.assets.nameOf(id), w - 52 - 19];
    // A name that is too long runs along in the game; here it is cut off.
    gui.context.save();
    gui.context.beginPath();
    gui.context.rect(Math.round((gui.x + 43) * gui.scale), (gui.y - 16) * gui.scale, room * gui.scale, 16 * gui.scale);
    gui.context.clip();
    await gui.text(title, 43 + Math.max(0, Math.floor((room - await gui.width(title)) / 2)), -11, "#000000");
    gui.context.restore();
    for (const [i, button] of buttons.entries()) {
        const y = h - 4 - (buttons.length - i) * 26 + 2;
        await gui.frame(gt("base/background"), -26, y, 24, 24);
        await button(gui.at(-22, y + 4));
    }
    await drawPage(gui.at(Math.floor((w - page.w) / 2), Math.floor((upper - page.h) / 2)));
    const x = Math.floor((w - 172) / 2) + 5;
    for (let i = 0; i < 36; i++) { await gui.image("ldlib:gui/slot", x + i % 9 * 18, upper + 5 + (i < 27 ? Math.floor(i / 9) * 18 : 58), 18, 18); }
    await items(gui, BAG, x + 1, upper + 6);
    await items(gui, HOTBAR, x + 1, upper + 64);
    return { w, h };
}

const power = (gui) => gui.image(gt("widget/button_power"), 0, 0, 16, 16, [0, 0.5, 1, 1]);
const autoOutput = (kind) => async (gui) => {
    await gui.image(gt("widget/toggle_button_background"), 0, 0, 16, 16, [0, 0, 1, 0.5]);
    await gui.image(gt(`icon/io_config/output_config_${kind}_modes`), 0, 0, 16, 16, [0, 1 / 3, 1, 2 / 3]);
};
const circuit = async (gui) => { await gui.item("gtceu:programmed_circuit", 0, 0); };

/** Reads one of GregTech's hand-made recipe screens (.rtui, Minecraft's NBT) into the same layout. */
export async function handMade(assets, recipe) {
    const answer = await fetch(assets.url("gtceu:recipe_type/" + recipe, "ui", ".rtui"));
    if (!answer.ok) { return null; }
    const view = new DataView(await answer.arrayBuffer());
    let at = 0;
    const number = (kind, size) => { at += size; return view["get" + kind](at - size); };
    const string = () => { const n = number("Uint16", 2); at += n; return new TextDecoder().decode(new Uint8Array(view.buffer, at - n, n)); };
    const list = (read) => Array.from({ length: number("Int32", 4) }, read);
    const value = (type) => [null, () => number("Int8", 1), () => number("Int16", 2), () => number("Int32", 4), () => Number(number("BigInt64", 8)), () => number("Float32", 4), () => number("Float64", 8), () => list(() => number("Int8", 1)), string,
        () => { const kind = number("Int8", 1); return list(() => value(kind)); },
        () => { const out = {}; for (let kind; (kind = number("Int8", 1)) !== 0;) { const key = string(); out[key] = value(kind); } return out; }, () => list(() => number("Int32", 4))][type]();
    at = 1;
    string();
    const { root, resources } = value(10);
    /** A picture may be one of the list the screen brings along. */
    const real = (texture) => texture?.type === "ui_resource" ? real(resources["ldlib.gui.editor.group.textures"][texture.key]) : texture;
    const name = (texture) => real(texture)?.data?.imageLocation?.replace("textures/", "").replace(".png", "");
    const layout = { w: root.size.width, h: root.size.height, slots: [], bars: [], pictures: [] };
    const walk = (children, x, y) => children?.forEach(({ type, data }) => {
        const box = { x: x + data.selfPosition.x, y: y + data.selfPosition.y, w: data.size.width, h: data.size.height };
        const slot = /^(item|fluid)_(in|out)_(\d+)$/.exec(data.id ?? "");
        if (type === "group" || type === "dual_progress") { walk(data.children, box.x, box.y); }
        else if (slot) {
            const back = real(data.backgroundTexture);
            const [base, overlay] = back?.data?.textures?.map((t) => name(t.p)) ?? [name(back)];
            layout.slots.push({ ...box, fluid: Number(slot[1] === "fluid"), side: Number(slot[2] === "out"), index: Number(slot[3]), base, overlay: overlay?.split("overlay/")[1] });
        }
        else if (type === "progress") {
            const bar = real(data.progressTexture)?.data;
            if (bar) { layout.bars.push({ ...box, picture: name(bar.emptyBarArea), fill: bar.fillDirection }); }
        }
        else if (type === "image") { layout.pictures.push({ ...box, picture: name(data.backgroundTexture) }); }
    });
    walk(root.children, 0, 0);
    return layout;
}

function machineScreen(id, tier, type) {
    return {
        width: 176, height: 172, machine: true,
        prepare: async (assets) => {
            const layout = await handMade(assets, type.recipe) ?? recipeLayout(type);
            const page = { w: layout.w, h: Math.max(layout.h, 78) };
            return { width: Math.max(172, page.w + 8), height: Math.max(86, page.h + 8) + 86, layout, page };
        },
        draw: async (gui, { layout, page }) => {
            const buttons = [power, type.fluids[1] && autoOutput("fluid"), type.items[1] && autoOutput("item"), circuit].filter(Boolean);
            await machineWindow(gui, id, tier, page, buttons, async (inner) => {
                await inner.image(gt("base/slot"), Math.floor(page.w / 2) - 9, page.h - 18, 18, 18);
                await inner.image(gt("overlay/charger_slot_overlay"), Math.floor(page.w / 2) - 9, page.h - 18, 18, 18);
                await drawRecipe(inner.at(0, Math.floor((page.h - layout.h) / 2)), id, layout);
            });
        }
    };
}

function steamScreen(id, type, metal) {
    return {
        width: 176, height: 166,
        draw: async (gui) => {
            await gui.image(gt(`base/background_${metal}`), 0, 0, 176, 166);
            const layout = recipeLayout(type, metal);
            await drawRecipe(gui.at(Math.floor((Math.max(layout.w + 12, 176) - 4 - layout.w) / 2) + 4, 32), id, layout, metal);
            await gui.text(await gui.assets.nameOf(id), 5, 5, "#ffffff", true);
            for (let i = 0; i < 36; i++) { await gui.image(gt(`base/slot_${metal}`), 7 + i % 9 * 18, 84 + (i < 27 ? Math.floor(i / 9) * 18 : 58), 18, 18); }
            await bag(gui, 85);
        }
    };
}

/** A multiblock's screen: a dark display with lines of text. */
function multiblockScreen(id) {
    const page = { w: 190, h: 125 };
    return {
        width: 198, height: 219, machine: true,
        draw: (gui) => machineWindow(gui, id, "mv", page, [power], async (inner) => {
            await inner.frame(gt("base/background_inverse"), 0, 0, 190, 125);
            await inner.image(gt("base/display"), 4, 4, 182, 117);
            await inner.text(await gui.assets.nameOf(id), 8, 9, "#ffffff", true);
            for (const [i, line] of ["§7Max EU/t: §f512 §7(§bMV§7)", "§7Heat Capacity: §c1,801 K", "§aRunning perfectly.", "§7Progress: §f12.4s / 25.0s (49%)"].entries()) { await inner.text(line, 8, 21 + i * 11, "#ffffff", true); }
        })
    };
}

const STEAM = ["alloy_smelter", "compressor", "extractor", "forge_hammer", "furnace", "macerator", "rock_crusher"];
const MULTIBLOCKS = ["electric_blast_furnace", "large_chemical_reactor", "vacuum_freezer", "pyrolyse_oven", "cracker", "distillation_tower", "assembly_line", "implosion_compressor"];

/** A screen by its name: one of Minecraft's, "macerator" or "hv_macerator", "lp_steam_macerator", or a multiblock. */
function find(name) {
    if (SCREENS[name]) { return SCREENS[name]; }
    const steam = /^(lp|hp)_steam_(\w+)$/.exec(name);
    if (steam) { return steamScreen("gtceu:" + name, machines[steam[2] === "furnace" ? "electric_furnace" : steam[2]], steam[1] === "hp" ? "steel" : "bronze"); }
    const type = machines[name] ?? machines[name.replace(/^[a-z]+_/, "")];
    return type ? machineScreen("gtceu:" + (machines[name] ? "lv_" : "") + name, machines[name] ? "lv" : name.split("_")[0], type) : multiblockScreen("gtceu:" + name);
}

const words = (id) => id.split("_").map((w) => w[0].toUpperCase() + w.slice(1)).join(" ");
export const screenList = [
    ["Minecraft", Object.entries(SCREENS).map(([id, s]) => [id, s.title])],
    ["By tier", Object.entries({ mv: "chemical_reactor", hv: "electrolyzer", ev: "mixer", iv: "assembler", luv: "autoclave", zpm: "laser_engraver", uv: "circuit_assembler" }).map(([tier, id]) => [`${tier}_${id}`, `${words(id)} (${tier === "luv" ? "LuV" : tier.toUpperCase()})`])],
    ["GregTech machines (LV)", Object.keys(machines).map((id) => [id, words(id)])],
    ["Steam machines", ["lp", "hp"].flatMap((p) => STEAM.map((id) => [`${p}_steam_${id}`, `${words(id)} (${p === "lp" ? "bronze" : "steel"})`]))],
    ["Multiblocks", MULTIBLOCKS.map((id) => [id, words(id)])]
];

/** The biggest GUI scale at which a screen of this size still fits, as Minecraft's Auto picks it. */
export const autoScale = (width, height, needsWidth = 320, needsHeight = 240) => Math.max(1, Math.floor(Math.min(width / needsWidth, height / needsHeight)));

export async function drawScreen(context, assets, painter, name, width, height, scale) {
    const screen = find(name);
    const ready = await screen.prepare?.(assets) ?? { width: screen.width, height: screen.height };
    const s = scale || autoScale(width, height, Math.max(320, ready.width + 60), Math.max(240, ready.height + 44));
    context.imageSmoothingEnabled = false;
    const shade = context.createLinearGradient(0, 0, 0, height);
    shade.addColorStop(0, "rgba(16, 16, 16, 0.75)");
    shade.addColorStop(1, "rgba(16, 16, 16, 0.82)");
    context.fillStyle = shade;
    context.fillRect(0, 0, width, height);
    const gui = new Gui(context, assets, painter, s, Math.floor((width / s - ready.width) / 2), Math.floor((height / s - ready.height) / 2) + (screen.machine ? 8 : 0));
    await screen.draw(gui, ready);
    return [...gui.moving];
}

/** Rows of slots with these pictures in them, from a row on. Gives back how many fit across and down. */
export async function drawPictures(context, assets, painter, ids, row, width, height, scale) {
    const s = scale || 5;
    context.imageSmoothingEnabled = false;
    context.fillStyle = "#8b8b8b";
    context.fillRect(0, 0, width, height);
    const [across, down] = [Math.floor(width / s / 18), Math.ceil(height / s / 18)];
    const gui = new Gui(context, assets, painter, s, 0, 0);
    await Promise.all(ids.slice(row * across, (row + down) * across).map((id, i) => gui.picture(id, i % across * 18 + 1, Math.floor(i / across) * 18 + 1)));
    return { across, down, cell: 18 * s, moving: [...gui.moving] };
}

/** One of the pack's pictures, as big as fits in whole steps. */
export async function drawPicture(context, assets, id, width, height) {
    context.imageSmoothingEnabled = false;
    context.fillStyle = "#8b8b8b";
    context.fillRect(0, 0, width, height);
    const image = await assets.image(id);
    const s = Math.max(1, Math.floor(Math.min(width / image.width, height / image.height) * 0.8));
    context.drawImage(image.picture, Math.floor((width - image.width * s) / 2), Math.floor((height - image.height * s) / 2), image.width * s, image.height * s);
    return image;
}

/** One item as big as fits, as it is in each of these sets of packs. Gives back the pictures that move. */
export async function drawItem(context, sides, painter, id, width, height) {
    context.imageSmoothingEnabled = false;
    context.fillStyle = "#8b8b8b";
    context.fillRect(0, 0, width, height);
    const wide = width / sides.length;
    const size = Math.max(1, Math.floor(Math.min(wide * 0.85, height * 0.7) / 16)) * 16;
    const pictures = await Promise.all(sides.map((assets) => icon(painter, assets, id, size)));
    const [x, y] = [Math.floor((wide - size) / 2), Math.floor((height - size) / 2)];
    for (const [i, picture] of pictures.entries()) { context.drawImage(picture, Math.floor(i * wide) + x, y); }
    context.font = `${Math.round(height / 45)}px "Segoe UI", system-ui, sans-serif`;
    context.fillStyle = "#1c1c1e";
    for (const [i, text] of sides.length > 1 ? ["Without pack", "With pack"].entries() : []) { context.fillText(text, Math.floor(i * wide) + x, y - height / 45); }
    return pictures.flatMap((picture) => picture.moving);
}

/** Hearts, food, experience and the hotbar at the foot of the world. */
export async function drawHotbar(context, assets, painter, width, height, scale) {
    const s = scale || autoScale(width, height);
    context.imageSmoothingEnabled = false;
    const gui = new Gui(context, assets, painter, s, 0, 0, new Set(), (image) => image.picture);
    const [w, h] = [Math.floor(width / s), Math.floor(height / s)];
    const middle = Math.floor(w / 2);
    await gui.sheet("gui/widgets", 0, 0, 182, 22, middle - 91, h - 22);
    await gui.sheet("gui/widgets", 0, 22, 24, 22, middle - 92 + 3 * 20, h - 23);
    for (let i = 0; i < 9; i++) { await gui.item(HOTBAR[i][0], middle - 88 + i * 20, h - 19, HOTBAR[i][1]); }
    await gui.sheet("gui/icons", 0, 64, 182, 5, middle - 91, h - 29);
    await gui.sheet("gui/icons", 0, 69, 110, 5, middle - 91, h - 29);
    for (let i = 0; i < 10; i++) {
        await gui.sheet("gui/icons", 16, 0, 9, 9, middle - 91 + i * 8, h - 39);
        if (i < 9) { await gui.sheet("gui/icons", i === 8 ? 61 : 52, 0, 9, 9, middle - 91 + i * 8, h - 39); }
        await gui.sheet("gui/icons", 16, 27, 9, 9, middle + 82 - i * 8, h - 39);
        if (i < 8) { await gui.sheet("gui/icons", 52, 27, 9, 9, middle + 82 - i * 8, h - 39); }
        await gui.sheet("gui/icons", i < 6 ? 34 : 16, 9, 9, 9, middle - 91 + i * 8, h - 49);
    }
    for (const [x, y] of [[1, 0], [-1, 0], [0, 1], [0, -1]]) { await gui.centred("27", middle + x, h - 35 + y, "#000000"); }
    await gui.centred("27", middle, h - 35, "#80ff20");
    await gui.sheet("gui/icons", 0, 0, 15, 15, Math.floor((w - 15) / 2), Math.floor((h - 15) / 2));
}
