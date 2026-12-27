// Puts items in groups with a heading, for the Items tab. What comes in every material or tier shows one of each there; a search shows them all.

import { madeOf } from "./models.js";
import { pipeOf } from "./pipes.js";

const TIERS = "ulv lv mv hv ev iv luv zpm uv uhv uev uiv uxv opv max".split(" ");
/** What else comes in steps, from the first to the last. */
const STEPS = [...TIERS, "basic", "advanced", "elite", "ultimate", "epic", "wood", "copper", "iron", "gold", "diamond", "netherite", "bronze", "steel", "aluminium", "stainless_steel", "titanium", "tungsten_steel"];
/** The materials that stand for all others: the first of them that comes in a shape. */
const EXAMPLES = ["copper", "steel", "ruby", "rubber", "tungsten_steel", "bronze", "wood", "treated_wood"];
/** What is shown in every tier. */
const ALL_TIERS = /^((electric_(motor|piston|pump)|conveyor_module|robot_arm|sensor|emitter|field_generator|fluid_regulator)|(.*battery.*|solar_panel|lapotronic|universal_circuit)|(macerator|transformer_1a|machine_hull|fusion_reactor|hermetic_casing|voltage_coil))$/;
/** What an ingot is, by the shape Greg Pictures gives it. */
const INGOTS = { "": "Ingots", steel: "Ingots: Steels", alloy: "Ingots: Alloys", precious: "Ingots: Precious Metals", radioactive: "Ingots: Radioactive", superconductor: "Ingots: Superconductors", plastic: "Ingots: Plastics and Rubber", compound: "Ingots: Hard Compounds", special: "Ingots: The Rarest" };
const [SHAPES, KINDS, ORES, TOOLS, PIPES, REST] = ["Materials: Every Shape", "Gems: Every Kind", "Ores in the Ground", "Tools", "Pipes, Cables and Wires", "Everything Else"];

/** In the order they are shown. The first that fits an id takes it. */
const GROUPS = [
    [SHAPES], ...Object.values(INGOTS).map((title) => [title]), [KINDS], [ORES], [TOOLS],
    ["Buckets and Cells", /bucket|fluid_cell$/],
    ["Minecraft's and AE2's Own", /^(minecraft|ae2):/],
    ["Machine Parts", /^(?!laserio).*:(\w+_)?(electric_(motor|piston|pump)|conveyor_module|robot_arm|sensor|emitter|field_generator|fluid_regulator|turbine_rotor|power_unit)$/],
    ["Molds and Programmed Circuits", /_mold$|programmed_circuit/],
    ["Covers", /_cover$|(fluid|item)_(\w+_)?filter$/],
    ["Batteries, Power and Stars", /^(?!gtceu:\w*buffer|sophisticated).*(battery|solar_panel|_star$|heart_of_a|energy_(crystal|cluster|module|core)|energy_orb|zero_point|fuel_(rod|pellet)|:\w+_lapotronic$)/],
    ["Circuits and Chips", /^(gtceu|kubejs):(?!(?!\w*smd_)\w+_(diode|assembler)$).*(circuit(?!_assembler)|processor|processing_unit|_chip(_base|_parts)?$|_wafer$|_boule$|smd_|soc$|resistor|capacitor|diode|transistor|inductor|vacuum_tube|data_(stick|orb|module)$|crystal_cpu|lapotron_crystal|neuro|petri_dish|_cpu)/],
    ["Money", /_credit$|:moni_/],
    ["Suits, Jetpacks and Gadgets", /^(constructionwand|rehooked|gtexolegs):|^ad_astra:.*(suit|space_|gas_tank)|jetpack|nanomuscle|quarktech|_magnet$|terminal|prospector|night_vision|face_mask|rubber_(gloves|boots)|hazmat|lighter|exoskeleton|_exo/],
    ["Micro Miners and Rockets", /^ad_astra:.*(engine|tank)$|^kubejs:.*(miner|thruster|mining_laser|laser_array|drilling|navigator|warp_engine|guidance|heavy_plating)/],
    ["Extended Crafting and Packagers", /^(extendedcrafting|packaged\w+):/],
    ["Storage: Drawers, Barrels and Backpacks", /^(sophisticated\w+|functionalstorage|thermaldrawers|endertanks):/],
    ["Furnaces, Warp Cores and Projectors", /^ironfurnaces:|warp_co|projector$|prismatic_core/],
    ["Crates and Drums", /_(crate|drum)$/],
    ["Lamps, Glass and Signs", /_lamp$|_glass$|_hazard_sign_block$|yellow_stripes|^gtceu:(\w+_)?monitor$|plascrete/],
    ["Hatches, Buses, Tanks and Chests", /^(gtceu|gtmutils|monilabs):.*(hatch|_bus$|buffer|(?<!dis)charger|converter|diode$|(super|quantum|creative)_(chest|tank)|collector|accelerator|parallel|object_holder|rotor_holder|passthrough|multiblock_tank|tank_valve|web_|pipeline_endpoint)/],
    ["Casings, Coils and Walls", /casing|coil(_block)?$|gearbox|_vent$|grating|assembly_line_unit|bricks$|crushing_wheels|slicing_blades|machine_hull|implosion_collider|component$|electrolytic_cell|clean_?room|palladium_substation/],
    ["Machines", /^(gtceu|gtmutils|monilabs):([lmhei]v|luv|zpm|u[hvelix]*v|opv|max|[lh]p_steam)_/],
    ["Multiblocks and Boilers", /^(gtceu|gtmutils|monilabs|systeams):/],
    [PIPES], [REST]
];

const stepped = new RegExp(`^\\w+:(${STEPS.join("|")})_(\\w+)$`);

/** The heading an item goes under, and what it is one of many of: family, with the lowest rank standing for the rest. */
function place(id) {
    const [made, pipe] = [madeOf(id), pipeOf(id)];
    const example = (name) => { const at = EXAMPLES.indexOf(name); return at < 0 ? EXAMPLES.length : at; };
    if (made?.tool) { return { title: TOOLS, family: made.tool, rank: Math.abs(example(made.name) - 1), order: made.tool }; }
    if (made) {
        const { icon, name, pattern, material: [set] } = made;
        if (icon === "ore") { return { title: ORES, family: "ore " + set, rank: Number(id.includes("deepslate_")), order: set }; }
        if (/_bucket$/.test(pattern)) { return { title: GROUPS[4][0], family: `${icon} ${set}`, rank: 0, order: set }; }
        if (icon === "ingot") { return { title: INGOTS[shapes[id] ?? ""], order: `${set} ${name}` }; }
        return icon === "gem" && name !== "ruby" ? { title: KINDS, family: "kind " + set, rank: 0, order: set } : { title: SHAPES, family: pattern, rank: example(name), order: made.order };
    }
    if (pipe) { return { title: PIPES, family: `${pipe.kind} ${pipe.pixels} ${pipe.light}`, rank: example(pipe.name), order: `${pipe.kind} ${pipe.light} ${100 + pipe.pixels}` }; }
    const [title] = GROUPS.find(([, fits]) => fits?.test(id)) ?? [REST];
    const [, step, name] = stepped.exec(id) ?? [];
    const level = TIERS.indexOf(step);
    // One tier is enough for most machines. Hatches get their look with the tier, so there it is a higher one.
    const wanted = title.startsWith("Hatches") ? 4 : 1;
    return { title, order: `${name ?? id.split(":")[1]} ${100 + STEPS.indexOf(step)}`, ...level >= 0 && !ALL_TIERS.test(name) && { family: name, rank: Math.abs(level - wanted) } };
}

const places = new Map();
let shapes = {};
/** By id, for the ingots the ticked packs give a shape of their own. */
export function setShapes(found = {}) { shapes = found; places.clear(); }
const placeOf = (id) => { if (!places.has(id)) { places.set(id, place(id)); } return places.get(id); };

/** The groups with something in them: { title, ids, more }, more being how many are left out because another one stands for them. Every word of the search has to be in the id or the name. */
export function groupItems(ids, names, search) {
    const words = search.toLowerCase().split(/\s+/).filter(Boolean);
    const found = ids.filter((id) => words.every((word) => id.includes(word) || names.get(id).toLowerCase().includes(word)));
    const best = new Map();
    for (const id of words.length ? [] : found) {
        const { family, rank } = placeOf(id);
        if (family && (!best.has(family) || rank < placeOf(best.get(family)).rank)) { best.set(family, id); }
    }
    return GROUPS.map(([title]) => {
        const all = found.filter((id) => placeOf(id).title === title);
        const shown = all.filter((id) => !best.has(placeOf(id).family) || best.get(placeOf(id).family) === id);
        const compare = (a, b) => typeof a === "number" && typeof b === "number" ? a - b : String(a).localeCompare(String(b));
        return { title, ids: shown.sort((a, b) => compare(placeOf(a).order, placeOf(b).order)), more: all.length - shown.length };
    }).filter((group) => group.ids.length > 0);
}
