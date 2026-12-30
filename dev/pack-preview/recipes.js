// The recipe pages: crafting on Minecraft's grid, GregTech's as its page in the recipe viewer (EMI) shows them.

import { Gui, machines, recipeLayout, handMade, drawRecipe } from "./screens.js";
import { materialItems } from "./models.js";

const TIERS = ["ULV", "LV", "MV", "HV", "EV", "IV", "LuV", "ZPM", "UV", "UHV", "UEV", "UIV", "UXV", "OpV", "MAX"];
const TIER_COLOURS = "87b659dc34a2e9c";
/** The kinds that are no machine of GregTech's: their icon, what is cut from which of Minecraft's sheets, and where the inputs and the output lie in it. */
const PLAIN = {
    shaped: { name: "Crafting", icon: "crafting_table", sheet: "crafting_table", cut: [29, 16, 116, 54], out: [95, 19] },
    shapeless: { name: "Shapeless Crafting", icon: "crafting_table", sheet: "crafting_table", cut: [29, 16, 116, 54], out: [95, 19] },
    table: { name: "Extended Crafting", icon: "extendedcrafting:elite_table" },
    smelting: { name: "Smelting", icon: "furnace", sheet: "furnace", cut: [55, 16, 82, 54], out: [61, 19], fuel: true },
    blasting: { name: "Blasting", icon: "blast_furnace", sheet: "blast_furnace", cut: [55, 16, 82, 54], out: [61, 19], fuel: true },
    smoking: { name: "Smoking", icon: "smoker", sheet: "smoker", cut: [55, 16, 82, 54], out: [61, 19], fuel: true },
    stonecutting: { name: "Stonecutting", icon: "stonecutter" }
};

const full = (id) => id.includes(":") ? id : "gtceu:" + id;
/** "3*iron_plate@25" as { id, count, chance }; 0% is what a recipe needs but does not use up. */
const thing = (text) => {
    const [, count, id, chance] = /^(?:(\d+)\*)?([^@]+)(?:@(.+))?$/.exec(text);
    return { id: id[0] === "#" ? "#" + full(id.slice(1)) : full(id), count: Number(count ?? 1), chance: chance === undefined ? 100 : Number(chance) };
};
const things = (text) => text.split(" ").filter(Boolean).map(thing);

let kinds = {};
let recipes = [];

/** Reads them once: what lies in a recipe does not depend on the packs. known are the items the page can draw; a recipe with another one is left out. */
export async function readRecipes(known) {
    const { types, tags, recipes: lines } = await (await fetch("/api/recipes")).json();
    kinds = { ...PLAIN, ...Object.fromEntries(Object.entries(machines).map(([id, m]) => [m.recipe, { ...m, icon: "gtceu:lv_" + id }])), ...types };
    const made = new Set(materialItems());
    const TOOLS = { wrenches: "iron_wrench", knives: "iron_knife", mallets: "rubber_mallet" };
    /** A tag stands for its first item. GregTech gives its own to the tags of materials and tools while the game starts, "forge:small_dusts/iron" and "forge:tools/hammers". */
    const pick = (tag) => {
        const [, how, what, name] = /^#forge:(rods\/long|(?:(?:small|tiny|impure|pure|dense|double|fine|hot|flawless|exquisite|crushed|purified|refined)_)?)(\w*?)s?\/(\w+)$/.exec(tag) ?? [];
        const own = what === "tool" ? "gtceu:" + (TOOLS[name] ?? "iron_" + name.replace(/s$/, "")) : how === "rods/long" ? `gtceu:long_${name}_rod` : `gtceu:${how ?? ""}${name}_${what === "lense" ? "lens" : what}`;
        return made.has(own) ? own : tags[tag.slice(1)];
    };
    const real = (list) => list.map((t) => t.id[0] === "#" ? { ...t, tag: t.id, id: pick(t.id) } : t);
    recipes = lines.flatMap((line) => {
        const [head, ...f] = line.split("|");
        const type = head.slice(0, head.indexOf("/"));
        const recipe = { type, name: head.slice(type.length + 1) };
        if (type === "shaped" || type === "table") {
            const letters = Object.fromEntries(f[1].split(" ").map((k) => [k[0], real([thing(k.slice(2))])[0]]));
            Object.assign(recipe, { rows: f[0].split(","), letters, items: [Object.values(letters), things(f[2])], fluids: [[], []] });
        }
        else if (PLAIN[type]) { Object.assign(recipe, { items: [real(things(f[0])), things(f[1])], fluids: [[], []] }); }
        else { Object.assign(recipe, { items: [real(things(f[0])), things(f[2])], fluids: [things(f[1]), things(f[3])], ticks: Number(f[4]), power: Number(f[5]), notes: f[6]?.split("; ") ?? [] }); }
        return kinds[type] && recipe.items.flat().every((t) => known.has(t.id)) ? [recipe] : [];
    });
}

/** All kinds with how many recipes each has, crafting first, then the machines by name. */
export async function kindList(assets) {
    const names = await assets.names();
    const counts = new Map();
    for (const r of recipes) { counts.set(r.type, (counts.get(r.type) ?? 0) + 1); }
    const entry = (id) => [id, kindName(names, id), counts.get(id)];
    const own = [...counts.keys()].filter((id) => !PLAIN[id]).map(entry).sort((a, b) => a[1].localeCompare(b[1]));
    return [["Crafting and smelting", Object.keys(PLAIN).filter((id) => counts.has(id)).map(entry)], ["Machines", own]];
}
const kindName = (names, id) => kinds[id].name ?? names["gtceu." + id] ?? id.split("_").map((w) => w[0].toUpperCase() + w.slice(1)).join(" ");

/** "type:assembler", "makes:<id>" and "uses:<id>" pick by just that; any other word has to be in the id of something the recipe makes. */
export function findRecipes(search) {
    const words = search.toLowerCase().split(/\s+/).filter(Boolean);
    const rules = words.map((word) => {
        const [, key, value] = /^(type|makes|uses):(.+)$/.exec(word) ?? [];
        const has = (r, side) => [...r.items[side], ...r.fluids[side]].some((t) => t.id === value);
        return { type: (r) => r.type === value, makes: (r) => has(r, 1), uses: (r) => has(r, 0) }[key] ?? ((r) => [...r.items[1], ...r.fluids[1]].some((t) => t.id.includes(word)));
    });
    return recipes.filter((r) => rules.every((rule) => rule(r)));
}

// ---- Drawing ----

const number = (n, digits = 2) => n.toLocaleString("en-US", { maximumFractionDigits: digits });
/** "144mB", "2.5B", "16kB", at most five letters wide. */
function buckets(mB) {
    const step = mB < 1000 ? 0 : Math.floor(Math.log10(mB / 1000) / 3);
    const write = (digits) => number(mB < 1000 ? mB : mB / 1000 ** (step + 1), digits) + (mB < 1000 ? "m" : ["", "k", "M", "G"][step]) + "B";
    return [2, 1, 0].map(write).find((s) => s.length <= 5) ?? write(0);
}
/** Red at 0%, over yellow, to green. */
function chanceColour(chance) {
    const hue = chance === 0 ? 0 : 29 + 138 * chance / 100;
    const part = (n) => { const k = (n + hue / 30) % 12; return Math.round(255 * (0.5 - 0.5 * Math.max(-1, Math.min(k - 3, 9 - k, 1)))).toString(16).padStart(2, "0"); };
    return "#" + part(0) + part(8) + part(4);
}

/** The lines under a recipe of a machine. */
function linesOf(r) {
    const eu = Math.abs(r.power);
    const tier = TIERS[tierOf(eu)];
    return [`Duration: ${number(r.ticks / 20)} secs`, ...eu ? [`Total: ${number(eu * r.ticks)} EU`, `${r.power < 0 ? "Generation" : "Usage"}: ${number(eu / 8 / 4 ** tierOf(eu))} A @ ${tier}`] : [], ...r.notes];
}
const tierOf = (eu) => Math.max(0, TIERS.findIndex((_, i) => 8 * 4 ** i >= eu));

const PAD = 6;
const HEAD = 15;

/** What a recipe takes on the page, without its edge. */
async function measure(assets, r) {
    if (r.type === "table") { return { w: Math.max(...r.rows.map((row) => row.length)) * 18 + 54, h: r.rows.length * 18 }; }
    if (r.type === "stonecutting") { return { w: 82, h: 26 }; }
    if (PLAIN[r.type]) { return { w: PLAIN[r.type].cut[2] + (r.type === "shapeless" ? 12 : 0), h: 54 }; }
    const layout = await assets.keep("layout " + r.type, async () => await handMade(assets, r.type) ?? recipeLayout(kinds[r.type]));
    return { w: Math.max(150, layout.w), h: layout.h + 5 + 10 * linesOf(r).length, layout };
}

/** Puts them on pages: down a column, then the next one, each as wide as its widest. */
async function layOut(assets, list, width, height) {
    const pages = [[]];
    let [x, y, wide] = [PAD, PAD, 0];
    for (const recipe of list) {
        const size = await measure(assets, recipe);
        const [w, h] = [size.w + 2 * PAD, size.h + HEAD + PAD];
        if (y + h > height - PAD && y > PAD) { [x, y, wide] = [x + wide + PAD, PAD, 0]; }
        if (x + w > width - PAD && x > PAD) { [x, y, wide] = [PAD, PAD, 0]; pages.push([]); }
        pages.at(-1).push({ recipe, layout: size.layout, x, y, w, h });
        [y, wide] = [y + h + PAD, Math.max(wide, w)];
    }
    return pages;
}

/** One page of them. hits are the places of the items, for the mouse. */
export async function drawRecipes(context, assets, painter, list, page, width, height, scale) {
    const s = scale || Math.max(2, Math.min(4, Math.floor(height / 300)));
    context.imageSmoothingEnabled = false;
    context.fillStyle = "#1c1c1e";
    context.fillRect(0, 0, width, height);
    const pages = await layOut(assets, list, width / s, height / s);
    const now = Math.min(page, pages.length - 1);
    const gui = new Gui(context, assets, painter, s, 0, 0);
    const names = await assets.names();
    const hits = [];
    await Promise.all(pages[now].map(async ({ recipe: r, x, y, w, h, layout }) => {
        const box = gui.at(x, y);
        // EMI's greys, half as light with Dark Mode Everywhere.
        box.fill(0, 0, w, h, "#636363");
        for (const [bx, by, bw, bh, colour] of [[0, 0, w, 1, "#7f7f7f"], [0, 0, 1, h, "#7f7f7f"], [0, h - 1, w, 1, "#2a2a2a"], [w - 1, 0, 1, h, "#2a2a2a"]]) { box.fill(bx, by, bw, bh, colour); }
        // Monifactory's own machines have a model only in Greg Pictures.
        const icon = await assets.model(kinds[r.type].icon.replace(/^(?!.*:)/, "minecraft:").replace(":", ":item/")) ? kinds[r.type].icon : "gtceu:lv_machine_hull";
        await box.at(PAD, 3).item(icon, 0, 0, 1, 10);
        await box.text(kindName(names, r.type), PAD + 13, 4);
        const inner = box.at(PAD, HEAD);
        /** An item in a slot at 16 x 16, and its place for the mouse. */
        const put = async (t, ix, iy) => {
            if (!t) { return; }
            hits.push({ ...t, x: (inner.x + ix) * s, y: (inner.y + iy) * s, size: 16 * s });
            const circuit = t.id === "gtceu:programmed_circuit" && t.chance === 0;
            await inner.item(circuit ? `${t.id}/${t.count}` : t.id, ix, iy, circuit ? 1 : t.count);
        };
        if (PLAIN[r.type]) { return drawPlain(inner, r, put); }
        const left = Math.floor((w - 2 * PAD - layout.w) / 2);
        await drawRecipe(inner.at(left, 0), icon, layout, null, (slot) => {
            const t = (slot.fluid ? r.fluids : r.items)[slot.side][slot.index];
            return t && { draw: async () => {
                const [ix, iy] = [left + slot.x + 1, slot.y + 1];
                if (slot.fluid) {
                    hits.push({ ...t, x: (inner.x + ix) * s, y: (inner.y + iy) * s, size: 16 * s, fluid: true });
                    await inner.fluid(t.id, ix, iy);
                }
                else { await put(t, ix, iy); }
                // GregTech writes both at half the size: the chance above, a fluid's amount below.
                const small = async (text, down, colour) => { const half = new Gui(context, assets, painter, s / 2, 2 * (inner.x + ix), 2 * (inner.y + iy), gui.moving); await half.text(text, 32 - await half.width(text), down, colour, true); };
                if (t.chance < 100) { await small(t.chance === 0 ? "NC" : number(t.chance) + "%", 3, chanceColour(t.chance)); }
                if (slot.fluid) { await small(buckets(t.count), 22, "#ffffff"); }
            } };
        });
        for (const [i, line] of linesOf(r).entries()) { await inner.text(line, 0, layout.h + 5 + 10 * i, "#ffffff", true); }
        if (r.power > 0) {
            const tier = tierOf(r.power);
            await inner.text(`§${TIER_COLOURS[tier]}${TIERS[tier]}`, w - 2 * PAD - await inner.width(TIERS[tier]), h - HEAD - PAD - 9);
        }
    }));
    return { hits, pages: pages.length, page: now, moving: [...gui.moving] };
}

async function drawPlain(gui, r, put) {
    const [slot, arrow] = [(x, y) => gui.sheet("gui/container/crafting_table", 29, 16, 18, 18, x, y), (x, y) => gui.sheet("gui/container/crafting_table", 89, 34, 24, 17, x, y)];
    const result = async (x, y) => { await gui.sheet("gui/container/crafting_table", 119, 30, 26, 26, x, y); await put(r.items[1][0], x + 5, y + 5); };
    const { sheet, cut, out, fuel } = PLAIN[r.type];
    if (sheet) { await gui.sheet("gui/container/" + sheet, ...cut, 0, 0); }
    if (fuel) {
        await gui.sheet("gui/container/" + sheet, 176, 0, 14, 14, 1, 20);
        await gui.sheet("gui/container/" + sheet, 176, 14, 15, 16, 24, 18);
        await put(r.items[0][0], 1, 1);
        await gui.item("coal", 1, 37);
    }
    if (r.type === "shapeless") { for (const [i, t] of r.items[0].entries()) { await put(t, i % 3 * 18 + 1, Math.floor(i / 3) * 18 + 1); } }
    if (r.rows) {
        for (const [y, row] of r.rows.entries()) {
            for (const [x, letter] of [...row].entries()) {
                if (r.type === "table") { await slot(x * 18, y * 18); }
                await put(r.letters[letter], x * 18 + 1, y * 18 + 1);
            }
        }
    }
    if (out) { return put(r.items[1][0], ...out); }
    const [x, y] = r.rows ? [r.rows[0].length * 18, r.rows.length * 9] : [18, 13];
    if (!r.rows) { await slot(0, 4); await put(r.items[0][0], 1, 5); }
    await arrow(x + 2, y - 8);
    await result(x + 28, y - 13);
}
