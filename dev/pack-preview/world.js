// Draws blocks: the scenes of the World tab, and items as they stand in a slot.

import { turn, parseBlock, cuboid, rgb, DIRECTIONS } from "./models.js";
import { pipeOf, pipeBlock, pipeIcon } from "./pipes.js";

// ---- Matrices (column by column, as WebGL takes them) ----

const times = (a, b) => Array.from({ length: 16 }, (_, i) => [0, 1, 2, 3].reduce((sum, k) => sum + a[k * 4 + i % 4] * b[Math.floor(i / 4) * 4 + k], 0));
const dot = (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
const unit = (a) => a.map((x) => x / Math.hypot(...a));
const cross = (a, b) => [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]];

function perspective(degrees, aspect, near, far) {
    const f = 1 / Math.tan(degrees * Math.PI / 360);
    return [f / aspect, 0, 0, 0, 0, f, 0, 0, 0, 0, (far + near) / (near - far), -1, 0, 0, 2 * far * near / (near - far), 0];
}

function lookAt(eye, target) {
    const z = unit(eye.map((x, i) => x - target[i]));
    const x = unit(cross([0, 1, 0], z));
    const y = cross(z, x);
    return [x[0], y[0], z[0], 0, x[1], y[1], z[1], 0, x[2], y[2], z[2], 0, -dot(x, eye), -dot(y, eye), -dot(z, eye), 1];
}

// ---- WebGL ----

/** What the game draws first: ore lies on the stone, not under it. */
const ORDER = ["solid", "cutout", "blend"];

export class Painter {
    textures = new WeakMap();

    constructor(size = 64) {
        this.canvas = new OffscreenCanvas(size, size);
        const gl = this.gl = this.canvas.getContext("webgl2", { antialias: false, preserveDrawingBuffer: true });
        if (!gl) { throw new Error("This browser cannot draw in 3D (WebGL 2 is off)."); }
        const shader = (type, source) => {
            const s = gl.createShader(type);
            gl.shaderSource(s, "#version 300 es\nprecision highp float;\n" + source);
            gl.compileShader(s);
            return s;
        };
        const program = gl.createProgram();
        gl.attachShader(program, shader(gl.VERTEX_SHADER, `layout(location=0) in vec3 p; layout(location=1) in vec2 uv; layout(location=2) in vec3 colour;
            uniform mat4 view; out vec2 at; out vec3 tint; void main() { gl_Position = view * vec4(p, 1.0); at = uv; tint = colour; }`));
        gl.attachShader(program, shader(gl.FRAGMENT_SHADER, `in vec2 at; in vec3 tint; uniform sampler2D image; uniform bool blend; out vec4 result;
            void main() { vec4 c = texture(image, at); if (c.a < (blend ? 0.02 : 0.1)) discard; result = vec4(c.rgb * tint, blend ? c.a : 1.0); }`));
        gl.linkProgram(program);
        if (!gl.getProgramParameter(program, gl.LINK_STATUS)) { throw new Error(gl.getProgramInfoLog(program) || "The 3D drawing code did not compile."); }
        gl.useProgram(program);
        this.view = gl.getUniformLocation(program, "view");
        this.blend = gl.getUniformLocation(program, "blend");
        gl.enable(gl.DEPTH_TEST);
        gl.depthFunc(gl.LEQUAL);
        gl.enable(gl.CULL_FACE);
        gl.blendFuncSeparate(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA, gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
        [0, 1, 2].forEach((i) => gl.enableVertexAttribArray(i));
    }

    /** Uploads corners grouped by texture. colourOf gives each corner its colour. */
    mesh(quads, colourOf) {
        const gl = this.gl;
        const groups = new Map();
        for (const q of quads) {
            const colours = q.p.map((_, i) => colourOf(q, i));
            // The seam between the two triangles runs along the lighter corners, or corner shadows would look bent.
            const order = colours[0][1] + colours[2][1] >= colours[1][1] + colours[3][1] ? [0, 1, 2, 0, 2, 3] : [1, 2, 3, 1, 3, 0];
            const list = groups.get(q.image) ?? groups.set(q.image, []).get(q.image);
            for (const i of order) { list.push(...q.p[i], ...q.uv[i], ...colours[i]); }
        }
        return [...groups].map(([image, list]) => {
            const buffer = gl.createBuffer();
            gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
            gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(list), gl.STATIC_DRAW);
            return { image, buffer, count: list.length / 8 };
        }).sort((a, b) => ORDER.indexOf(a.image.kind) - ORDER.indexOf(b.image.kind));
    }

    free(mesh) { mesh.forEach((group) => this.gl.deleteBuffer(group.buffer)); }

    texture(image) {
        const gl = this.gl;
        const known = this.textures.get(image) ?? { texture: gl.createTexture(), version: -1 };
        gl.bindTexture(gl.TEXTURE_2D, known.texture);
        if (known.version !== image.version) {
            const mips = image.kind === "solid" && image.width === image.height;
            // As far as the game goes, so the pieces of a joined casing do not run into each other.
            gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAX_LEVEL, 4);
            gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, image.data);
            gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
            gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, mips ? gl.NEAREST_MIPMAP_LINEAR : gl.NEAREST);
            gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
            gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
            if (mips) { gl.generateMipmap(gl.TEXTURE_2D); }
            known.version = image.version;
            this.textures.set(image, known);
        }
    }

    draw(mesh, view, width, height) {
        const gl = this.gl;
        if (this.canvas.width !== width || this.canvas.height !== height) { Object.assign(this.canvas, { width, height }); }
        gl.viewport(0, 0, width, height);
        gl.depthMask(true);
        gl.clearColor(0, 0, 0, 0);
        gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
        gl.uniformMatrix4fv(this.view, false, view);
        for (const { image, buffer, count } of mesh) {
            const blend = image.kind === "blend";
            (blend ? gl.enable : gl.disable).call(gl, gl.BLEND);
            gl.depthMask(!blend);
            gl.uniform1i(this.blend, Number(blend));
            this.texture(image);
            gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
            gl.vertexAttribPointer(0, 3, gl.FLOAT, false, 32, 0);
            gl.vertexAttribPointer(1, 2, gl.FLOAT, false, 32, 12);
            gl.vertexAttribPointer(2, 3, gl.FLOAT, false, 32, 20);
            gl.drawArrays(gl.TRIANGLES, 0, count);
        }
        return this.canvas;
    }
}

// ---- Scenes ----

/** A small build, written with boxes of blocks. Machines face south, towards the camera. */
class Build {
    blocks = new Map();
    /** The blocks of assembled multiblocks: each place with the number of its multiblock. */
    assembled = new Map();

    /** Everything in this box is one assembled multiblock. */
    assemble([x0, y0, z0], [x1, y1, z1]) {
        const number = new Set(this.assembled.values()).size;
        for (const at of this.blocks.keys()) {
            const [x, y, z] = at.split(",").map(Number);
            if (x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1) { this.assembled.set(at, number); }
        }
        return this;
    }

    put(x, y, z, block) {
        if (block) { this.blocks.set([x, y, z].join(), block); }
        else { this.blocks.delete([x, y, z].join()); }
        return this;
    }

    fill([x0, y0, z0], [x1, y1, z1], block) {
        for (let x = x0; x <= x1; x++) { for (let y = y0; y <= y1; y++) { for (let z = z0; z <= z1; z++) { this.put(x, y, z, block); } } }
        return this;
    }

    row(x, y, z, blocks, step = 1) { blocks.forEach((b, i) => this.put(x + i * step, y, z, b)); return this; }

    /** Fences and panes reach out to what stands beside them. */
    joined() {
        for (const [at, block] of this.blocks) {
            if (!/(_fence|_pane|iron_bars)$/.test(block)) { continue; }
            const [x, y, z] = at.split(",").map(Number);
            const near = Object.entries({ north: [0, -1], south: [0, 1], west: [-1, 0], east: [1, 0] })
                .filter(([, [dx, dz]]) => /planks|log|_fence|_pane|bars|bricks|stone$/.test(this.blocks.get([x + dx, y, z + dz].join()) ?? "")).map(([name]) => name + "=true");
            this.blocks.set(at, `${block}[${near}]`);
        }
        return this;
    }
}

const TIERS = ["lv", "mv", "hv", "ev", "iv"];
const front = (id, more = "") => `gtceu:${id}[facing=south${more}]`;

/** The electric blast furnace: 3 wide, 4 high, hollow, with its controller at (x, y, z) in the middle of the front. */
function blastFurnace(b, x, y, z, coil = "cupronickel") {
    const part = partOf("heatproof");
    b.fill([x - 1, y, z - 2], [x + 1, y + 3, z], "gtceu:heatproof_machine_casing").fill([x - 1, y + 1, z - 2], [x + 1, y + 2, z], `gtceu:${coil}_coil_block`).fill([x, y + 1, z - 1], [x, y + 2, z - 1], null);
    b.row(x - 1, y, z, [part("lv_input_bus"), front("electric_blast_furnace", ",is_formed=true"), part("lv_output_bus")]);
    b.put(x + 1, y, z - 1, part("lv_energy_input_hatch", "east")).put(x - 1, y, z - 1, part("maintenance_hatch", "west")).put(x, y + 3, z - 1, part("lv_muffler_hatch", "up"));
    b.assemble([x - 1, y, z - 2], [x + 1, y + 3, z]);
}

/** A hatch in the wall of an assembled multiblock wears its casing. */
const partOf = (casing) => (id, facing = "south") => `gtceu:${id}[facing=${facing},is_formed=true,casing=gtceu:block/casings/solid/machine_casing_${casing}]`;

/** A hollow multiblock of 3 x 3 x 3 with its controller in the middle of the front. */
function cube(b, x, y, z, controller, block, casing, parts) {
    const part = partOf(casing);
    b.fill([x - 1, y, z - 2], [x + 1, y + 2, z], "gtceu:" + block).put(x, y + 1, z - 1, null).put(x, y + 1, z, front(controller, ",is_formed=true"));
    parts.forEach((id, i) => b.put(x - 1 + i, y, z, id && part(id)));
    b.assemble([x - 1, y, z - 2], [x + 1, y + 2, z]);
}

/** Two rows of coils between a front and a back of casings, which are the ULV Machine Casing. */
function pyrolyseOven(b, x, y, z) {
    const part = (id) => `gtceu:${id}[facing=south,is_formed=true,casing=gtceu:block/casings/voltage/ulv/side]`;
    b.fill([x - 1, y, z - 3], [x + 1, y + 2, z], "gtceu:ulv_machine_casing").fill([x - 1, y, z - 2], [x + 1, y + 2, z - 1], "gtceu:cupronickel_coil_block").fill([x, y + 1, z - 2], [x, y + 1, z - 1], null);
    b.row(x - 1, y, z, [part("lv_input_bus"), "gtceu:ulv_machine_casing", part("lv_output_bus")]).put(x, y + 1, z, front("pyrolyse_oven", ",is_formed=true"));
    b.row(x - 1, y + 2, z, [part("lv_input_hatch"), part("maintenance_hatch"), part("lv_output_hatch")]).assemble([x - 1, y, z - 3], [x + 1, y + 2, z]);
}

const SCENES = {
    outside: {
        name: "Outside", target: [7.5, 2.2, 7.5], distance: 19, yaw: 28, pitch: 24,
        make: (b) => {
            b.fill([0, 0, 0], [15, 0, 15], "grass_block[snowy=false]").fill([0, 1, 0], [15, 3, 1], "stone").fill([0, 4, 0], [6, 4, 0], "stone").fill([0, 1, 2], [2, 2, 3], "stone");
            b.row(1, 1, 3, ["coal_ore", "iron_ore"]).row(3, 1, 1, ["copper_ore", "gold_ore", "stone", "redstone_ore[lit=false]", "lapis_ore", "diamond_ore", "emerald_ore"]).row(3, 2, 1, ["stone", "gtceu:tin_ore", "gtceu:galena_ore", "gtceu:nickel_ore", "andesite", "granite", "diorite"]).put(1, 2, 3, "mossy_cobblestone");
            b.fill([10, 1, 2], [15, 1, 6], "oak_planks").fill([10, 2, 2], [15, 4, 2], "oak_planks").fill([15, 2, 3], [15, 4, 6], "bricks").fill([10, 5, 2], [15, 5, 6], "spruce_planks");
            b.fill([10, 2, 6], [10, 4, 6], "oak_log[axis=y]").put(10, 2, 2, "bookshelf").put(10, 3, 2, "bookshelf");
            b.row(11, 2, 3, ["crafting_table", "furnace[facing=south]", "chest[facing=south,type=right]", "chest[facing=south,type=left]"]).put(12, 3, 3, "lantern[hanging=false]").put(13, 4, 3, "glass_pane").put(12, 4, 3, "glass_pane");
            b.fill([11, 1, 7], [15, 1, 7], "oak_stairs[facing=north,half=bottom,shape=straight]");
            b.fill([8, 0, 9], [12, 0, 13], "sand").fill([9, 0, 10], [11, 0, 12], "water").fill([9, -1, 10], [11, -1, 12], "sand");
            b.fill([1, 4, 8], [5, 5, 12], "oak_leaves").fill([2, 6, 9], [4, 6, 11], "oak_leaves").fill([3, 1, 10], [3, 5, 10], "oak_log[axis=y]");
            for (const [x, z] of [[1, 8], [5, 8], [1, 12], [5, 12]]) { b.put(x, 5, z, null); }
            b.put(7, 1, 5, "poppy").put(4, 1, 6, "dandelion").put(14, 1, 12, "cornflower").put(3, 1, 7, "grass").put(6, 1, 6, "grass").put(14, 1, 10, "grass").put(9, 1, 8, "fern").put(7, 1, 9, "grass");
            b.put(8, 1, 3, "cobblestone").put(7, 1, 3, "gravel").put(8, 2, 3, "torch").fill([0, 1, 15], [4, 1, 15], "oak_fence").row(6, 1, 13, ["pumpkin", "carved_pumpkin[facing=south]"]).put(6, 2, 13, "hay_block[axis=y]").put(7, 1, 7, "oak_sapling");
        }
    },
    machines: {
        name: "Machine room", target: [7.5, 2, 4.5], distance: 16, yaw: 18, pitch: 22,
        make: (b) => {
            b.fill([0, 0, 0], [15, 0, 10], "gtceu:light_concrete").fill([0, 0, 9], [15, 0, 10], "gtceu:light_concrete_bricks").fill([0, 1, 0], [15, 5, 0], "gtceu:solid_machine_casing");
            b.fill([0, 2, 0], [10, 2, 0], "gtceu:clean_machine_casing");
            b.row(0, 1, 2, ["macerator", "ore_washer", "centrifuge", "electrolyzer", "chemical_reactor", "mixer", "assembler", "bender", "wiremill", "lathe"].map((m) => front("lv_" + m)));
            b.row(0, 2, 2, ["electric_furnace", "alloy_smelter", "compressor", "extractor", "forge_hammer", "cutter", "arc_furnace", "autoclave", "canner", "packer"].map((m, i) => front(TIERS[Math.floor(i / 2)] + "_" + m)));
            b.row(0, 1, 5, ["lp_steam_macerator", "hp_steam_furnace", "lp_steam_solid_boiler"].map((m) => front(m)));
            b.row(4, 1, 5, [front("lv_battery_buffer_4x"), front("lv_transformer_1a"), front("lv_super_chest"), front("lv_super_tank"), "gtceu:bronze_drum", "gtceu:steel_crate"]);
            blastFurnace(b, 13, 1, 5);
            b.row(1, 1, 8, ["chest[facing=south,type=right]", "chest[facing=south,type=left]"]).put(4, 1, 8, "crafting_table").put(5, 1, 8, front("lv_combustion")).put(6, 1, 8, front("lv_steam_turbine")).put(8, 1, 8, "gtceu:steel_block").put(9, 1, 8, "copper_block");
        }
    },
    blocks: {
        name: "Ores and casings", target: [6, 3.1, 4.4], distance: 18, yaw: 20, pitch: 34,
        make: (b) => {
            const ores = ["tin", "nickel", "silver", "galena", "cinnabar", "ruby", "sapphire", "lazurite", "uraninite"];
            const gt = (names, ending = "") => names.map((n) => `gtceu:${n}${ending}`);
            // Rows on steps, the back one highest, so none hides another.
            const rows = [
                ["ulv", ...TIERS, "luv", "zpm", "uv"].map((t) => front(t + "_machine_hull")),
                gt(["ulv", ...TIERS, "luv", "zpm", "uv", "uhv"], "_machine_casing"),
                ["deepslate[axis=y]", ...ores.map((m) => `gtceu:deepslate_${m}_ore`)],
                ["stone", ...gt(ores, "_ore"), "iron_ore", "diamond_ore", "gtceu:raw_tin_block"],
                ["copper_block", "gtceu:tin_block", "iron_block", "gtceu:bronze_block", "gtceu:steel_block", "gold_block", ...gt(["silver", "stainless_steel", "titanium", "ruby"], "_block"), "gtceu:steel_frame"],
                gt(["cupronickel", "kanthal", "nichrome", "rtm_alloy", "hssg", "naquadah", "trinium", "tritanium"], "_coil_block"),
                gt(["coke_oven_bricks", "firebricks", "bronze_brick_casing", "steel_firebox_casing", "solid_machine_casing", "frostproof_machine_casing", "stainless_steel_gearbox", "titanium_pipe_casing", "tempered_glass", "assembly_line_grating", "filter_casing"]),
                gt(["marble", "marble_bricks", "red_granite", "red_granite_bricks", "rubber_log[axis=y]", "rubber_planks", "treated_wood_planks", "white_lamp[active=true,inverted=false]", "orange_lamp[active=true,inverted=false]", "yellow_studs"])
            ];
            rows.forEach((blocks, z) => b.fill([0, 0, z], [12, rows.length - 1 - z, z], "smooth_stone").row(0, rows.length - z, z, blocks));
        }
    },
    multiblocks: {
        name: "Multiblocks", target: [9, 2.6, 6], distance: 25, yaw: 14, pitch: 24,
        make: (b) => {
            const own = (id) => `${id.includes(":") ? id : "gtceu:" + id}[facing=south,is_formed=true]`;
            const rows = [
                ["luv_fusion_reactor", "zpm_fusion_reactor", "uv_fusion_reactor", "assembly_line", "research_station", "high_performance_computation_array", "data_bank", "network_switch", "active_transformer", "power_substation", "luv_large_miner", "mv_fluid_drilling_rig", "mv_bedrock_ore_miner", "greenhouse"],
                ["large_maceration_tower", "large_arc_smelter", "large_assembler", "large_autoclave", "large_brewer", "large_centrifuge", "large_chemical_bath", "large_circuit_assembler", "large_cutter", "large_electrolyzer", "large_engraving_laser", "large_extruder", "large_mixer", "large_wiremill"],
                ["alloy_blast_smelter", "mega_blast_furnace", "mega_vacuum_freezer", "multi_smelter", "pyrolyse_oven", "cracker", "distillation_tower", "steam_large_turbine", "gas_large_turbine", "plasma_large_turbine", "large_combustion_engine", "bronze_large_boiler", "coke_oven", "primitive_blast_furnace"],
                ["simulation_supercomputer", "omnic_synthesizer", "naquadah_reactor", "helical_fusion_reactor", "antimatter_manipulator", "atmospheric_accumulator", "dimensional_superassembler", "quintessence_infuser", "rock_cycle_simulator", "loot_superfabricator", "monilabs:sculk_vat", "monilabs:prismatic_crucible", "monilabs:basic_microverse_projector", "monilabs:hyperbolic_microverse_projector"]
            ];
            rows.forEach((ids, z) => b.fill([0, 0, z], [13, 6 - z, z], "gtceu:light_concrete").row(0, 7 - z, z, ids.map(own)));
            b.fill([0, 0, 4], [18, 0, 10], "gtceu:light_concrete");
            blastFurnace(b, 1, 1, 9, "kanthal");
            cube(b, 5, 1, 9, "vacuum_freezer", "frostproof_machine_casing", "frost_proof", ["mv_input_hatch", "mv_energy_input_hatch", "mv_output_hatch"]);
            cube(b, 9, 1, 9, "large_chemical_reactor", "inert_machine_casing", "inert_ptfe", ["mv_input_bus", "maintenance_hatch", "mv_output_hatch"]);
            cube(b, 13, 1, 9, "implosion_compressor", "solid_machine_casing", "solid_steel", ["lv_input_bus", "lv_energy_input_hatch", "lv_output_bus"]);
            pyrolyseOven(b, 17, 1, 9);
        }
    },
    pipes: {
        name: "Pipes and cables", target: [6.4, 1.2, 9], distance: 21, yaw: 20, pitch: 36,
        make: (b) => {
            const kinds = [
                ["tiny", "small", "normal", "large", "huge", "quadruple", "nonuple"].map((size, i) => `gtceu:${["bronze", "steel", "copper", "stainless_steel", "titanium", "bronze", "aluminium"][i]}_${size}_fluid_pipe[fluid=${["#3f76e4", "#e77c1e", "#d8d8e0", "#7bdc4a", "#c04ae0", "#3f76e4", "#e0b040"][i]}]`),
                ["small", "normal", "large", "huge", "small_restrictive", "normal_restrictive", "large_restrictive"].map((size, i) => `gtceu:${["cobalt", "brass", "electrum", "platinum", "cobalt", "brass", "electrum"][i]}_${size}_item_pipe`),
                ["single", "double", "quadruple", "octal", "hex"].map((size, i) => `gtceu:${["tin", "copper", "gold", "aluminium", "platinum"][i]}_${size}_cable`),
                ["single", "double", "quadruple", "octal", "hex"].map((size, i) => `gtceu:${["tin", "copper", "gold", "aluminium", "platinum"][i]}_${size}_wire`)
            ];
            // Each kind on a step of its own: a straight run to the front, a turn up at the back and an arm to the side.
            kinds.forEach((ids, n) => {
                const [top, z] = [3 - n, n * 3];
                b.fill([-1, 0, z], [13, top, z + 2], "gtceu:light_concrete");
                ids.forEach((id, i) => b.fill([i * 2, top + 1, z], [i * 2, top + 1, z + 2], id).put(i * 2, top + 2, z, id));
            });
            b.fill([-1, 0, 12], [13, 0, 15], "gtceu:light_concrete_bricks");
            // At work between machines.
            b.put(0, 1, 13, "gtceu:bronze_drum").fill([1, 1, 13], [2, 1, 13], "gtceu:bronze_normal_fluid_pipe[fluid=#e77c1e]").put(3, 1, 13, front("lv_chemical_reactor")).put(2, 1, 14, "gtceu:bronze_normal_fluid_pipe[fluid=#e77c1e]");
            b.put(5, 1, 13, "gtceu:steel_crate").fill([6, 1, 13], [7, 1, 13], "gtceu:brass_normal_item_pipe").put(8, 1, 13, front("lv_macerator")).put(6, 1, 14, "gtceu:brass_normal_item_pipe");
            b.put(10, 1, 13, front("lv_battery_buffer_4x")).fill([11, 1, 13], [12, 1, 13], "gtceu:tin_quadruple_cable").put(13, 1, 13, front("lv_mixer")).put(12, 1, 14, "gtceu:tin_quadruple_cable");
        }
    }
};
/** What a pipe reaches out to, besides pipes of its kind. */
const TAKES_PIPES = /\[facing=|_drum|_crate/;
export const sceneList = Object.entries(SCENES).map(([id, s]) => [id, s.name]);
/** Where the camera starts: a scene's own place, or one close to a single block. */
export const startCamera = (id) => { const { target, distance, yaw, pitch } = SCENES[id] ?? { target: [0.5, 0.5, 0.5], distance: 2.8, yaw: 28, pitch: 24 }; return { target: [...target], distance, yaw, pitch }; };

const SIDE_LIGHT = [0.6, 1, 0.8];
/** The game's fixed brightness of a side: top 1, bottom 0.5, north and south 0.8, east and west 0.6. */
const sideLight = (normal) => {
    const axis = normal.reduce((best, n, i) => Math.abs(n) > Math.abs(normal[best]) ? i : best, 0);
    return axis === 1 && normal[1] < 0 ? 0.5 : SIDE_LIGHT[axis];
};

/**
 * One side of a casing in an assembled multiblock, in four quarters. Each takes its part of the joined picture by which neighbours it goes on into: that
 * picture holds the middle of a wall, its left and right edge, its top and bottom edge, and an inner corner.
 */
function quarters(q, joined, same) {
    const corner = (u, v) => q.uv.findIndex(([a, b]) => Math.abs(a - u) < 0.01 && Math.abs(b - v) < 0.01);
    const [first, right, down, last] = [corner(0, 0), corner(1, 0), corner(0, 1), corner(1, 1)];
    if (Math.min(first, right, down, last) < 0) { return [q]; }
    const step = (to) => q.p[to].map((x, i) => x - q.p[first][i]);
    const [across, along] = [step(right), step(down)];
    const way = (one, two) => across.map((x, i) => Math.round(x) * one + Math.round(along[i]) * two);
    const light = (u, v) => (q.corners[first] * (1 - u) + q.corners[right] * u) * (1 - v) + (q.corners[down] * (1 - u) + q.corners[last] * u) * v;
    return [[0, 0], [1, 0], [0, 1], [1, 1]].map(([u, v]) => {
        const [beside, above, between] = [same(way(u * 2 - 1, 0)), same(way(0, v * 2 - 1)), same(way(u * 2 - 1, v * 2 - 1))];
        const tile = beside && above ? (between ? [0, 0] : [1, 1]) : above ? [1, 0] : beside ? [0, 1] : null;
        const at = q.uv.map(([a, b]) => [(u + Math.round(a)) / 2, (v + Math.round(b)) / 2]);
        return {
            ...q, image: tile ? joined : q.image, uv: tile ? at.map(([a, b]) => [(tile[0] + a) / 2, (tile[1] + b) / 2]) : at,
            p: at.map(([a, b]) => q.p[first].map((x, i) => x + across[i] * a + along[i] * b)), corners: at.map(([a, b]) => light(a, b))
        };
    });
}

/** Builds a scene (or one block) for these packs: the sides that touch a full block are left out, and corners get their shadow. */
export async function buildWorld(painter, assets, id, running) {
    const b = new Build();
    if (SCENES[id]) { SCENES[id].make(b); }
    else { b.put(0, 0, 0, id); }
    b.joined();
    const near = (at, dir) => at.split(",").map((x, i) => Number(x) + DIRECTIONS[dir][i]).join();
    const quadsOf = async (at, text) => {
        const { id, props } = parseBlock(text);
        const pipe = pipeOf(id);
        if (!pipe) { return assets.block(text, running); }
        const beside = (dir) => { const other = b.blocks.get(near(at, dir)); return other && parseBlock(other).id; };
        const to = Object.keys(DIRECTIONS).filter((dir) => pipeOf(beside(dir)) ? pipeOf(beside(dir)).joins === pipe.joins : TAKES_PIPES.test(b.blocks.get(near(at, dir)) ?? ""));
        return pipeBlock(assets, id, { load: running ? 3 : 0, ...props }, to, to.filter((dir) => beside(dir) === id));
    };
    const placed = new Map(await Promise.all([...b.blocks].map(async ([at, text]) => {
        const quads = await quadsOf(at, text);
        const joined = !b.assembled.has(at) ? null : new Map(await Promise.all([...new Set(quads.map((q) => q.image))].map(async (image) => [image, await assets.joined(image)])));
        return [at, { text, quads, joined, whole: b.assembled.get(at) }];
    })));
    for (const block of placed.values()) {
        const full = block.quads.filter((q) => q.cull && q.image.kind === "solid" && !q.fluid && q.p.every((c) => c.every((x) => x < 0.001 || x > 0.999)));
        block.solid = new Set(full.map((q) => q.cull.join())).size === 6;
    }
    const at = (x, y, z) => placed.get([x, y, z].join());
    const quads = [];
    for (const [key, block] of placed) {
        const [x, y, z] = key.split(",").map(Number);
        for (const q of block.quads) {
            const beside = q.cull && at(x + q.cull[0], y + q.cull[1], z + q.cull[2]);
            const same = beside && parseBlock(beside.text).id === parseBlock(block.text).id && (q.fluid || /glass/.test(block.text));
            if (beside?.solid || same) { continue; }
            const light = !q.shade || q.glow ? 1 : sideLight(q.normal);
            const corners = q.p.map((p) => {
                if (!q.cull || q.glow || q.fluid) { return light; }
                const axes = [0, 1, 2].filter((i) => !q.cull[i]);
                const step = (axis, on) => [0, 1, 2].map((i) => on && i === axis ? (p[axis] > 0.5 ? 1 : -1) : 0);
                const covered = (one, two) => { const [s, t] = [step(axes[0], one), step(axes[1], two)]; return Boolean(at(x + q.cull[0] + s[0] + t[0], y + q.cull[1] + s[1] + t[1], z + q.cull[2] + s[2] + t[2])?.solid); };
                const [one, two] = [covered(true, false), covered(false, true)];
                return light * (1 - 0.2 * (one + two + ((one && two) || covered(true, true))));
            });
            const joined = block.joined?.get(q.image);
            // As Assembled.join does it in the game: into every full block of the multiblock, but a coil, a fusion casing and glass only into their own kind.
            const goesOn = ([dx, dy, dz]) => {
                const other = at(x + dx, y + dy, z + dz);
                return other?.whole === block.whole && (other.quads.some((o) => o.image === q.image) || (!/coil|fusion_casing|glass/.test(q.image.id) && (other.solid || /glass/.test(other.text))));
            };
            for (const part of joined ? quarters({ ...q, corners }, joined, goesOn) : [{ ...q, corners }]) { quads.push({ ...part, p: part.p.map((p) => [p[0] + x, p[1] + y, p[2] + z]) }); }
        }
    }
    const mesh = painter.mesh(quads, (q, i) => (q.colour ?? [1, 1, 1]).map((c) => c * q.corners[i]));
    return { mesh, images: mesh.map((group) => group.image) };
}

export function drawWorld(painter, world, camera, context, width, height) {
    const sky = context.createLinearGradient(0, 0, 0, height);
    sky.addColorStop(0, "#78a7ff");
    sky.addColorStop(1, "#c0d8ff");
    context.fillStyle = sky;
    context.fillRect(0, 0, width, height);
    const [yaw, pitch] = [camera.yaw * Math.PI / 180, camera.pitch * Math.PI / 180];
    const eye = [Math.sin(yaw) * Math.cos(pitch), Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)].map((d, i) => camera.target[i] + d * camera.distance);
    context.drawImage(painter.draw(world.mesh, times(perspective(50, width / height, 0.05, 200), lookAt(eye, camera.target)), width, height), 0, 0);
}

// ---- Items and the player ----

/** The game's two lamps for things drawn in a slot, turned as it turns them. */
const LAMPS = [[0.2, 1, -0.7], [-0.2, 1, 0.7]].map((lamp) => {
    const deg = 180 / Math.PI;
    return turn(turn(turn(turn(unit(lamp), 0, 135), 1, -22.5), 0, 3.2375858 * deg), 1, 1.0821041 * deg);
});
const lampLight = (n) => Math.min(1, LAMPS.reduce((sum, lamp) => sum + Math.max(0, dot(lamp, n)), 0) * 0.6 + 0.4);

function drawModel(painter, quads, place, normalPlace, size, [across, up], shaded) {
    const mesh = painter.mesh(quads.map((q) => ({ ...q, p: q.p.map(place) })), (q) => (q.colour ?? [1, 1, 1]).map((c) => c * (shaded && q.shade && !q.glow ? lampLight(normalPlace(q.normal)) : 1)));
    // Looking straight on, across x up units, nearer things having a larger z.
    const picture = painter.draw(mesh, [2 / across, 0, 0, 0, 0, 2 / up, 0, 0, 0, 0, -0.05, 0, 0, 0, 0, 1], ...size);
    painter.free(mesh);
    const copy = new OffscreenCanvas(...size);
    copy.getContext("2d").drawImage(picture, 0, 0);
    return copy;
}

/** A canvas that knows which of the pictures on it move, whether they show another frame by now, and whether one is missing. */
export function stamped(canvas, images) {
    const moving = images.filter((image) => image.moves);
    const sum = () => moving.reduce((all, image) => all + image.version, 0);
    const then = sum();
    return Object.assign(canvas, { moving, isOld: () => sum() !== then, isWhole: !images.some((image) => image.missing) });
}

/** An item as in a slot, on a canvas of size x size pixels. */
export async function icon(painter, assets, id, size) {
    const key = `icon ${id} ${size}`;
    if ((await assets.kept.get(key))?.isOld()) { assets.kept.delete(key); }
    return assets.keep(key, async () => {
        const item = pipeOf(id) ? { quads: await pipeIcon(assets, id), display: (await assets.model("block/block")).display.gui } : await assets.item(id);
        if (item.layers) {
            const canvas = new OffscreenCanvas(size, size);
            const context = canvas.getContext("2d");
            context.imageSmoothingEnabled = false;
            for (const { image, colour } of item.layers) { context.drawImage(colour ? coloured(image.picture, colour) : image.picture, 0, 0, size, size); }
            return stamped(canvas, item.layers.map(({ image }) => image));
        }
        const { rotation = [0, 0, 0], translation = [0, 0, 0], scale = [1, 1, 1] } = item.display ?? {};
        const spin = (p) => turn(turn(turn(p, 2, rotation[2]), 1, rotation[1]), 0, rotation[0]);
        const place = (p) => spin(p.map((x, i) => (x - 0.5) * scale[i])).map((x, i) => x + translation[i] / 16);
        return stamped(drawModel(painter, item.quads, place, spin, [size, size], [1, 1], item.light !== "front"), [...new Set(item.quads.map(({ image }) => image))]);
    });
}

/** A picture multiplied with a colour, pixel by pixel as the game does it: the canvas's own "multiply" makes half clear pixels lighter. */
export function coloured(picture, colour) {
    const canvas = new OffscreenCanvas(picture.width, picture.height);
    const context = canvas.getContext("2d", { willReadFrequently: true });
    context.drawImage(picture, 0, 0);
    const pixels = context.getImageData(0, 0, canvas.width, canvas.height);
    const tint = [...rgb(colour), 1];
    pixels.data.forEach((value, i) => { pixels.data[i] = value * tint[i % 4]; });
    context.putImageData(pixels, 0, 0);
    return canvas;
}

/** The player of the inventory screen, on a canvas of the given pixels that is 49 x 70 GUI pixels. */
export async function player(painter, assets, size) {
    const skin = await assets.image("entity/player/wide/steve");
    const box = (u, v, dimensions, corner, at, grow = 0) => cuboid(skin, u, v, dimensions, corner.map((c, i) => c + at[i]), grow);
    const quads = [
        box(0, 0, [8, 8, 8], [-4, -8, -4], [0, 0, 0]), box(16, 16, [8, 12, 4], [-4, 0, -2], [0, 0, 0]), box(40, 16, [4, 12, 4], [-3, -2, -2], [-5, 2, 0]), box(32, 48, [4, 12, 4], [-1, -2, -2], [5, 2, 0]),
        box(0, 16, [4, 12, 4], [-2, 0, -2], [-1.9, 12, 0]), box(16, 48, [4, 12, 4], [-2, 0, -2], [1.9, 12, 0]), box(32, 0, [8, 8, 8], [-4, -8, -4], [0, 0, 0], 0.5)
    ].flat();
    // Models of living things are kept upside down and facing away: half a turn puts them upright, another turns them to us.
    const spin = (p) => turn(turn(turn(p, 2, 180), 1, 160), 0, 8);
    return drawModel(painter, quads, (p) => spin([p[0], p[1] - 0.5, p[2]]), spin, size, [49 / 30, 70 / 30], true);
}
