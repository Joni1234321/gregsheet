// Pages to scroll through, without and with the packs beside each other: all items with their names, and chests full of what belongs together.

import { icon, stamped } from "./world.js";
import { Gui } from "./screens.js";
import { full, nameIn } from "./models.js";

const TIERS = ["lv", "mv", "hv", "ev", "iv", "luv", "zpm", "uv", "uhv"];
/** The rows (with / between them) for each name, % standing for it. */
const each = (names, rows) => names.flatMap((name) => rows.replaceAll("%", name).split(" / "));
/** A name with a * is a processor and what is made of it. */
const steps = (...rows) => rows.map((row) => row.replace(/\S+(?=\*)/, (name) => ["", "_assembly", "_computer", "_mainframe"].map((step) => name + step).join(" ")).replace("*", ""));
const boards = "resin phenolic plastic epoxy fiber_reinforced multilayer_fiber_reinforced wetware".split(" ");
const small = (name) => ["resistor", "capacitor", "diode", "transistor", "inductor"].map((part) => name + part).join(" ");

const ORE_STEPS = "%_ore raw_% crushed_%_ore purified_%_ore refined_%_ore impure_%_dust pure_%_dust %_dust -";

/** Nine slots to a row, - is an empty one, and gtceu: goes without saying. */
const CHESTS = [
    { title: "From Ore to Ingot", name: "Ores", text: "One metal per row: ore, raw ore, crushed, purified, refined, impure dust, pure dust, dust, ingot. Under it three gems: ore, raw, crushed, purified, refined, dust, gem, flawless, exquisite. Last row: other ingots.", rows: [
        ...each(["copper", "iron", "gold"], "minecraft:%_ore minecraft:raw_% crushed_%_ore purified_%_ore refined_%_ore impure_%_dust pure_%_dust %_dust minecraft:%_ingot"),
        ...each(["tin", "aluminium", "cobalt"], "%_ore raw_% crushed_%_ore purified_%_ore refined_%_ore impure_%_dust pure_%_dust %_dust %_ingot"),
        ...each(["diamond", "emerald"], "minecraft:%_ore raw_% crushed_%_ore purified_%_ore refined_%_ore %_dust minecraft:% flawless_%_gem exquisite_%_gem"),
        "ruby_ore raw_ruby crushed_ruby_ore purified_ruby_ore refined_ruby_ore ruby_dust ruby_gem flawless_ruby_gem exquisite_ruby_gem",
        "bronze_ingot steel_ingot stainless_steel_ingot hot_titanium_ingot titanium_ingot hot_tungsten_steel_ingot tungsten_steel_ingot platinum_ingot naquadah_ingot"] },
    { title: "Ores That Rust", name: "Ore crusts", text: "One ore per row: ore, raw ore, crushed, purified, refined, impure dust, pure dust, dust. The crust gets less from step to step.", rows:
        each(["nickel", "silver", "lead", "thorium", "magnetite", "bornite", "azurite", "realgar", "olivine", "chromite"], ORE_STEPS) },
    { title: "How Ores Break", name: "Ore shapes", text: "The same steps. Cubes: galena, pyrite. Blocks: salt, rock salt. Flakes: mica, graphite, molybdenite. Needles: stibnite, asbestos, zeolite.", rows:
        each(["galena", "pyrite", "salt", "rock_salt", "mica", "graphite", "molybdenite", "stibnite", "asbestos", "zeolite"], ORE_STEPS) },
    { title: "Veins and Specks", name: "Ore veins", text: "The same steps: what the real ore sits in or is mixed with, less of it from step to step.", rows: [
        ...each(["gold"], ORE_STEPS.replace("%_ore raw_%", "minecraft:%_ore minecraft:raw_%")), ...each(["lapis"], ORE_STEPS.replace("%_ore", "minecraft:%_ore")),
        ...each(["sodalite", "cinnabar", "zincite", "bauxite", "malachite", "hematite"], ORE_STEPS)] },
    { title: "What an Ingot Becomes", name: "Ingots", text: "Two rows per metal: copper, steel and tungsten steel, with aluminium under them. A slot is empty where GregTech has no such part. Then wires, cables and pipes, and tools.", rows: [
        "minecraft:copper_ingot copper_nugget minecraft:copper_block - copper_plate double_copper_plate - copper_foil copper_rod", "long_copper_rod copper_bolt copper_screw copper_ring - - copper_spring fine_copper_wire copper_rotor",
        ...each(["steel", "tungsten_steel"], "%_ingot %_nugget %_block %_frame %_plate double_%_plate dense_%_plate %_foil %_rod / long_%_rod %_bolt %_screw %_ring %_gear small_%_gear %_spring fine_%_wire %_rotor"),
        ...each(["aluminium"], "%_ingot %_nugget %_block %_frame %_plate double_%_plate - %_foil %_rod / long_%_rod %_bolt %_screw %_ring %_gear small_%_gear %_spring fine_%_wire -"),
        ["single_wire", "quadruple_wire", "hex_wire", "single_cable", "quadruple_cable", "hex_cable", "small_fluid_pipe", "normal_fluid_pipe", "large_fluid_pipe"].map((s) => "copper_" + s).join(" "),
        ["hammer", "wrench", "file", "screwdriver", "saw", "wire_cutter", "crowbar", "mortar", "pickaxe"].map((s) => "steel_" + s).join(" ")] },
    { title: "Circuits by Tier", name: "Circuits", text: "Left to right LV, MV, HV, EV, IV, LuV, ZPM, UV, UHV. Rows: electronic, micro, nano, quantum, crystal, wetware. Under it the ULV ones, integrated, optical and extradimensional circuits, and the universal circuits.", rows: [
        "basic_electronic_circuit good_electronic_circuit",
        ...steps("microchip_processor micro_processor*", "- - nano_processor*", "- - - quantum_processor*", "- - - - crystal_processor*", "- - - - - wetware_processor*"),
        "vacuum_tube nand_chip - basic_integrated_circuit good_integrated_circuit advanced_integrated_circuit", ...steps("kubejs:optical_processor*", "kubejs:extradimensional_processor*"),
        TIERS.map((t) => `kubejs:${t}_universal_circuit`).join(" ")] },
    { title: "What Circuits Are Made Of", name: "Circuit parts", text: "Boards and the same boards printed, then resistor, capacitor, diode, transistor and inductor in four steps, with boules, wafers and crystals beside them. Under it each wafer over its chip.", rows: [
        boards.map((b) => b + "_circuit_board").join(" "), boards.map((b) => b + "_printed_circuit_board").join(" "),
        small("") + " silicon_boule phosphorus_boule naquadah_boule neutronium_boule", small("smd_") + " silicon_wafer phosphorus_wafer naquadah_wafer neutronium_wafer",
        small("advanced_smd_") + " raw_crystal_chip engraved_crystal_chip crystal_cpu crystal_soc", small("kubejs:complex_smd_") + " lapotron_crystal data_stick data_orb data_module",
        ...["wafer", "chip"].map((s) => ["ilc", "ram", "cpu", "nand_memory", "nor_memory", "lpic", "mpic", "hpic", "uhpic"].map((c) => `${c}_${s}`).join(" ")),
        "nano_cpu_wafer qbit_cpu_wafer simple_soc_wafer soc_wafer advanced_soc_wafer highly_advanced_soc_wafer kubejs:uxpic_wafer kubejs:hyperdynamic_ram_wafer kubejs:multidimensional_cpu_wafer",
        "nano_cpu_chip qbit_cpu_chip simple_soc soc advanced_soc highly_advanced_soc kubejs:uxpic_chip kubejs:hyperdynamic_ram_chip kubejs:multidimensional_cpu_chip"] },
    { title: "Machine Parts by Tier", name: "Machine parts", text: "Left to right LV to UHV. Rows: motor, piston, pump, conveyor, robot arm, sensor, then emitter, field generator, fluid regulator and machine hull.", rows:
        ["electric_motor", "electric_piston", "electric_pump", "conveyor_module", "robot_arm", "sensor", "emitter", "field_generator", "fluid_regulator", "machine_hull"].map((part) => TIERS.map((t) => `${t}_${part}`).join(" ")) }
];
/** What lies in it: [id, x, y], in GUI pixels as in a Large Chest. */
const slotsOf = ({ rows }) => rows.flatMap((row, i) => row.split(" ").map((id, x) => [full(id.replace(/^(?!.*:)/, "gtceu:")), 8 + 18 * x, i < 6 ? 18 + 18 * i : i < 9 ? 139 + 18 * (i - 6) : 197]).filter(([id]) => id !== "gtceu:-"));

export const chestList = CHESTS.map(({ title }) => title);

const [BACK, HOVER, LINE, EDGE, TEXT, MUTED] = ["#1c1c1e", "#303136", "#2e2e33", "#5a5c64", "#e6e6e9", "#9b9ba3"];
const FONT = '"Segoe UI", system-ui, sans-serif';

const inside = (box, mouse) => Boolean(mouse) && mouse.x >= box.x && mouse.y >= box.y && mouse.x < box.x + box.w && mouse.y < box.y + box.h;

/** Parts under each other: { title, y, height, draw(top) }, of which only what is in view is drawn. unit is how many pixels one of the page's is on this screen. */
export class Sheet {
    parts = [];
    height = 0;
    hits = [];
    loading = new Set();
    ready = new Map();
    used = new Set();

    /** sides are the packs' pictures shown beside each other, one or two. later is called when more of them are ready. */
    constructor(context, painter, sides, names, unit, later) { Object.assign(this, { context, painter, sides, names, unit, later }); }

    add(title, height, draw) {
        this.parts.push({ title, y: this.height, height, draw });
        this.height += height;
    }

    /** What make gives if it is there, and otherwise what it gave last, or nothing. */
    now(key, make) {
        const old = this.ready.get(key);
        if (!old || (old.picture && !old.busy && old.picture.isOld())) {
            const entry = { picture: old?.picture, busy: true };
            this.ready.set(key, entry);
            const work = make().catch((e) => { console.error(key, e); return null; }).then((picture) => { Object.assign(entry, { picture, busy: false }); this.loading.delete(work); this.later(); });
            this.loading.add(work);
        }
        const { picture } = this.ready.get(key);
        if (picture) { this.used.add(picture); }
        return picture;
    }

    /** The pictures in view that change with time. */
    get images() { return [...new Set([...this.used].flatMap((picture) => picture.moving))]; }

    item(side, id, size) { return this.now(`${side} ${id}`, () => icon(this.painter, this.sides[side], id, size)); }

    /** Draws an item's picture once it is there. The game makes the models of Monifactory's own machines while it starts, so without the pack there is none to read. */
    put(picture, x, y, size) {
        const { context, unit } = this;
        if (!picture) { return; }
        if (picture.isWhole) { context.drawImage(picture, x, y); return; }
        context.strokeStyle = EDGE;
        context.lineWidth = unit;
        context.setLineDash([4 * unit, 4 * unit]);
        context.strokeRect(x + 6 * unit, y + 6 * unit, size - 12 * unit, size - 12 * unit);
        context.setLineDash([]);
        context.textAlign = "center";
        this.text("none", x + size / 2, y + size / 2 - 7 * unit, MUTED);
        context.textAlign = "left";
    }

    text(text, x, y, colour, size = 12, weight = 400) {
        this.context.font = `${weight} ${size * this.unit}px ${FONT}`;
        this.context.fillStyle = colour;
        this.context.fillText(text, x, y);
        return this.context.measureText(text).width;
    }

    /** The text in lines of this width, at most so many. */
    lines(text, width, most, size = 12) {
        this.context.font = `400 ${size * this.unit}px ${FONT}`;
        const fits = (line) => this.context.measureText(line).width <= width;
        const lines = [""];
        for (const word of text.split(" ")) {
            const longer = `${lines.at(-1)} ${word}`.trim();
            if (fits(longer) || !lines.at(-1)) { lines[lines.length - 1] = longer; }
            else { lines.push(word); }
        }
        const cut = (line, more) => { if (!more && fits(line)) { return line; } while (line && !fits(line + "...")) { line = line.slice(0, -1); } return line + "..."; };
        return lines.slice(0, most).map((line, i) => cut(line, i === most - 1 && lines.length > most));
    }

    /** Draws what is in view from this height on. mouse is where it points, or null. */
    draw(top, mouse) {
        const { context, unit } = this;
        const { width, height } = context.canvas;
        Object.assign(this, { hits: [], top });
        this.used.clear();
        context.imageSmoothingEnabled = false;
        context.fillStyle = BACK;
        context.fillRect(0, 0, width, height);
        context.textBaseline = "top";
        for (const part of this.parts.filter((p) => p.y < top + height && p.y + p.height > top)) { part.draw(part.y - top, mouse); }
        // What comes next is made ready, so it is there when the wheel gets to it.
        if (this.loading.size === 0) { for (const part of this.parts.filter((p) => p.ahead && p.y < top + 2 * height && p.y + p.height > top + height)) { part.ahead(part.y - top); } }
        if (this.height > height) {
            const [y, h] = this.bar();
            context.fillStyle = mouse?.x >= width - 12 * unit ? MUTED : EDGE;
            context.fillRect(width - 9 * unit, y, 6 * unit, h);
        }
    }

    /** Where the bar on the right is, and how long. */
    bar() {
        const { height } = this.context.canvas;
        const long = Math.max(24 * this.unit, height * height / this.height);
        return [this.top / Math.max(1, this.height - height) * (height - long), long];
    }

    hitAt(mouse) { return this.hits.find((hit) => inside(hit, mouse)); }
}

const said = (sides) => sides.length > 1 ? "Left without the pack, right with it." : "";

/** All items in their groups. */
export function itemSheet(sheet, groups, width, scale) {
    const { sides, unit, names } = sheet;
    // At 5, the user's own GUI scale, an item is as large as Greg Pictures draws it.
    const size = 16 * (scale || 5);
    const [left, between, head] = [16 * unit, 8 * unit, 44 * unit];
    const across = Math.max(1, Math.floor((width - 2 * left) / (Math.max(size * sides.length + between * (sides.length - 1), 100 * unit) + 24 * unit)));
    const wide = Math.floor((width - 2 * left) / across);
    const tall = size + 52 * unit;
    sheet.add(null, 26 * unit, (y) => sheet.text(groups.length ? `${said(sides)} Click an item to see it large.`.trim() : "Nothing here is called that.", left, y + 14 * unit, MUTED));
    for (const { title, ids, more } of groups) {
        const place = (i) => [left + i % across * wide, head + Math.floor(i / across) * tall];
        /** Those whose row is between these heights, with their number. */
        const inView = (y, from, to) => [...ids.entries()].slice(Math.max(0, Math.floor((from - y - head) / tall)) * across, Math.max(0, Math.ceil((to - y - head) / tall)) * across);
        sheet.add(title, head + Math.ceil(ids.length / across) * tall, (y, mouse) => {
            const { context } = sheet;
            const after = sheet.text(title, left, y + 14 * unit, TEXT, 15, 600);
            sheet.text(more ? `${ids.length} examples of ${(ids.length + more).toLocaleString("en")}. Search to see the others.` : `${ids.length}`, left + after + 10 * unit, y + 17 * unit, MUTED);
            context.fillStyle = LINE;
            context.fillRect(left, y + 37 * unit, width - 2 * left, unit);
            for (const [at, id] of inView(y, 0, context.canvas.height)) {
                const [x, down] = place(at);
                const hit = { id, x, y: y + down, w: wide - 6 * unit, h: tall - 6 * unit };
                sheet.hits.push(hit);
                const over = inside(hit, mouse);
                if (over) {
                    context.fillStyle = HOVER;
                    context.fillRect(hit.x, hit.y, hit.w, hit.h);
                    context.strokeStyle = EDGE;
                    context.lineWidth = unit;
                    context.strokeRect(hit.x + unit / 2, hit.y + unit / 2, hit.w - unit, hit.h - unit);
                }
                const start = Math.round(hit.x + (hit.w - size * sides.length - between * (sides.length - 1)) / 2);
                for (const i of sides.keys()) { sheet.put(sheet.item(i, id, size), start + i * (size + between), Math.round(hit.y + 5 * unit), size); }
                context.textAlign = "center";
                for (const [i, line] of sheet.lines(nameIn(names, id), hit.w - 6 * unit, 2).entries()) { sheet.text(line, hit.x + hit.w / 2, hit.y + size + (9 + 15 * i) * unit, over ? TEXT : MUTED); }
                context.textAlign = "left";
            }
        });
        sheet.parts.at(-1).ahead = (y) => { const { height } = sheet.context.canvas; for (const [, id] of inView(y, height, 2 * height)) { for (const i of sides.keys()) { sheet.item(i, id, size); } } };
    }
    return sheet;
}

/** The chests under each other. */
export function chestSheet(sheet, width, scale) {
    const { sides, unit } = sheet;
    const left = 16 * unit;
    const s = Math.max(1, Math.min(scale || 4, Math.floor((width - left * (sides.length + 1)) / sides.length / 176)));
    for (const chest of CHESTS) {
        const slots = slotsOf(chest);
        const lines = sheet.lines(chest.text, Math.min(width - 2 * left, 720 * unit), 5, 13);
        const head = (44 + 19 * lines.length + (sides.length > 1 ? 24 : 6)) * unit;
        const draw = async (assets) => {
            const canvas = new OffscreenCanvas(176 * s, 222 * s);
            const context = canvas.getContext("2d");
            context.imageSmoothingEnabled = false;
            const gui = new Gui(context, assets, sheet.painter, s, 0, 0);
            await gui.sheet("gui/container/generic_54", 0, 0, 176, 125, 0, 0);
            await gui.sheet("gui/container/generic_54", 0, 126, 176, 96, 0, 125);
            await gui.text(chest.name, 8, 6);
            await gui.text("Inventory", 8, 128);
            await Promise.all(slots.map(([id, x, y]) => gui.item(id, x, y)));
            return stamped(canvas, [...gui.moving]);
        };
        sheet.add(chest.title, head + 222 * s + 28 * unit, (y, mouse) => {
            const { context } = sheet;
            sheet.text(chest.title, left, y + 16 * unit, TEXT, 15, 600);
            for (const [i, line] of lines.entries()) { sheet.text(line, left, y + (41 + 19 * i) * unit, MUTED, 13); }
            const place = (i) => [Math.round(left + i * (176 * s + left)), Math.round(y + head)];
            for (const [i, assets] of sides.entries()) {
                const [x, down] = place(i);
                if (sides.length > 1) { sheet.text(i ? "With pack" : "Without pack", x, down - 19 * unit, MUTED); }
                const picture = sheet.now(`${i} ${chest.title}`, () => draw(assets));
                if (picture) { context.drawImage(picture, x, down); }
                sheet.hits.push(...slots.map(([id, sx, sy]) => ({ id, slot: [sx, sy], x: x + (sx - 1) * s, y: down + (sy - 1) * s, w: 18 * s, h: 18 * s, tip: true })));
            }
            // The slot under the mouse lights up in both.
            const over = mouse && sheet.hits.slice(-slots.length * sides.length).find((hit) => inside(hit, mouse));
            context.fillStyle = "rgba(255, 255, 255, 0.5)";
            for (const i of over ? sides.keys() : []) { context.fillRect(place(i)[0] + over.slot[0] * s, place(i)[1] + over.slot[1] * s, 16 * s, 16 * s); }
        });
    }
    return sheet;
}
