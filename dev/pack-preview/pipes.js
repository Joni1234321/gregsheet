// GregTech's pipes, cables and wires. With Greg Pictures they are put together as Gregsheet does it in the game (CompatGregtechPipes.kt),
// and without it plainly, from GregTech's own pictures. Numbers are sixteenths of a block.

import { CORNERS, DIRECTIONS, materials, rgb } from "./models.js";

const FLUID = { tiny: 8, small: 12, normal: 16, large: 20, huge: 24, quadruple: 28, nonuple: 28 };
const ITEM = { small: 12, normal: 16, large: 20, huge: 24 };
const WIRE = { single: 6, double: 10, quadruple: 14, octal: 18, hex: 26 };
const CABLE = { single: 8, double: 12, quadruple: 16, octal: 20, hex: 28 };
const [DRY, WHITE, YELLOW, INSULATION] = ["#2a2e36", "#ffffff", "#ffd040", "#404040"].map(rgb);

/** Every pipe, cable and wire: its material, kind, width in the pack's pixels, light, and what it joins with. */
const PIPES = new Map(Object.entries(materials).flatMap(([name, material]) => {
    const has = new Set(material[3].split(" "));
    const wood = name.includes("wood") ? "_wood" : "";
    const all = (sizes, make) => Object.entries(sizes).map(([size, pixels]) => make(size, pixels));
    return [
        ...has.has("fluidpipe") ? all(FLUID, (size, pixels) => [`${name}_${size}_fluid_pipe`, { kind: { quadruple: "fluid4", nonuple: "fluid9" }[size] ?? "fluid" + wood, pixels, light: "fluid", mark: "ring", joins: "fluid", plain: size }]) : [],
        ...has.has("itempipe") ? ["", "_restrictive"].flatMap((more) => all(ITEM, (size, pixels) => [`${name}_${size}${more}_item_pipe`, { kind: "item" + wood, pixels, light: more ? "restrictive" : "item", mark: "ring", joins: "item", plain: size }])) : [],
        ...has.has("wire") ? all(WIRE, (size, pixels) => [`${name}_${size}_wire`, { kind: "wire", pixels, light: "metal", mark: "none", joins: "power" }]) : [],
        ...has.has("cable") ? all(CABLE, (size, pixels) => [`${name}_${size}_cable`, { kind: "cable", pixels, light: "metal", mark: "line", joins: "power" }]) : []
    ].map(([id, pipe]) => ["gtceu:" + id, { ...pipe, name, material }]);
}));
export const pipeItems = () => [...PIPES.keys()];
export const pipeOf = (id) => PIPES.get(id);

const mix = (a, b, t) => a.map((x, i) => x + (b[i] - x) * t);
const times = (a, b) => a.map((x, i) => x * b[i]);
const axisOf = (dir) => DIRECTIONS[dir].findIndex((x) => x !== 0);
const across = (dir) => [0, 1, 2].filter((i) => i !== axisOf(dir));
/** Where this side of the pipe lies, so deep under the side of the block. */
const edge = (dir, depth) => DIRECTIONS[dir][axisOf(dir)] > 0 ? 16 - depth : depth;
const FACES = Object.keys(DIRECTIONS);

/** How a line, ring or light looks by how much the pipe carries, from 0 (nothing) to 4 (full). Null is the plain look. */
function shineOf(mark, load, fluid) {
    if (load === undefined) { return null; }
    const strong = ["#555555", "#999999", "#cccccc", "#ffffff", "#eb3830"].map(rgb)[load];
    const glow = load > 1;
    if (mark === "ring") { return { colour: load ? mix(DRY, fluid, 0.2 + 0.125 * load) : DRY, edge: DRY, glow }; }
    if (load === 4) { return { colour: strong, glow }; }
    if (mark === "line") { return { colour: strong, glow, onMetal: true }; }
    return load ? { colour: times(mix(strong, WHITE, 0.5), YELLOW), glow } : null;
}

/** A flat piece of one side, so far along the axes a and b. It shows the part u, v of the picture, which is where it lies in the block unless told otherwise. */
function tile(dir, a, aSpan, b, bSpan, at, image, colour, { u = aSpan, v = bSpan, glow = false } = {}) {
    const [low, high] = [[at, at, at], [at, at, at]];
    [low[a], high[a], low[b], high[b]] = [aSpan[0], aSpan[1], bSpan[0], bSpan[1]];
    const p = CORNERS[dir].map((corner) => corner.map((end, i) => (end ? high : low)[i] / 16));
    const on = (x, span, to) => Math.min(15.98, Math.max(0.02, to[0] + (x * 16 - span[0]) / (span[1] - span[0]) * (to[1] - to[0]))) / 16;
    return { p, image, tint: -1, normal: DIRECTIONS[dir], cull: null, shade: true, glow, colour, uv: p.map((c) => [on(c[a], aSpan, u), on(c[b], bSpan, v)]) };
}

/** One pipe with its pictures. */
class Look {
    constructor(pipe, [side, joint, end, light, white], shine) {
        Object.assign(this, { ...pipe, side, joint, end, light, white, shine });
        this.low = 8 - this.pixels / 4;
        this.span = [this.low, 16 - this.low];
        this.body = this.kind === "cable" ? INSULATION : this.metal;
        const start = this.low + (this.pixels === 12 || this.pixels === 20 ? 1 : 1.5);
        this.line = [start, start + (this.pixels < 20 ? 1 : 1.5)];
        this.ringWide = this.pixels < 14 ? 0.5 : 1;
    }

    shone() { return [this.shine.onMetal ? times(this.metal, this.shine.colour) : this.shine.colour, { glow: this.shine.glow }]; }

    /** The pipe's own side, from one end to the other of along. */
    run(dir, axis, along) {
        if (along[0] >= along[1]) { return []; }
        const over = [0, 1, 2].find((i) => i !== axis && i !== axisOf(dir));
        const strip = (span, image, colour, more) => tile(dir, over, span, axis, along, edge(dir, this.low), image, colour, more);
        const lit = this.mark === "line" ? this.line : !this.shine ? null : this.pixels < 18 ? [7.5, 8.5] : [7.25, 8.75];
        if (!lit) { return [strip(this.span, this.side, this.body)]; }
        return [strip([this.span[0], lit[0]], this.side, this.body), strip(lit, this.light, ...this.shine ? this.shone() : [this.metal]), strip([lit[1], this.span[1]], this.side, this.body)];
    }

    ring(dir, axis, along) {
        const over = [0, 1, 2].find((i) => i !== axis && i !== axisOf(dir));
        return tile(dir, over, this.span, axis, along, edge(dir, this.low), this.light, null, { u: [0, 16], v: [7, 9] });
    }

    /** A plate with a hole, and a light a little deeper behind it. */
    knot(dir) {
        const [a, b] = across(dir);
        const lamp = (x, y, depth, image, colour, glow) => tile(dir, a, [8 - x, 8 + x], b, [8 - y, 8 + y], edge(dir, this.low + depth), image, colour, { u: [7, 9], v: [7, 9], glow });
        const plate = tile(dir, a, this.span, b, this.span, edge(dir, this.low), this.joint, this.body);
        const hole = this.pixels * 0.13;
        if (this.mark !== "ring" || !this.shine) {
            const [colour, { glow } = {}] = this.shine ? this.shone() : [this.mark === "ring" ? null : this.metal];
            return [plate, lamp(hole, hole, 0.2, this.light, colour, glow)];
        }
        const wide = (Math.round(15 + this.pixels * 0.2) - 16) * 0.5;
        const less = wide > 0.5 ? wide - 0.5 : wide;
        return [plate, lamp(hole, hole, 0.2, this.white, this.shine.edge, false), lamp(wide, less, 0.1, this.white, this.shine.colour, this.shine.glow), lamp(less, wide, 0.1, this.white, this.shine.colour, this.shine.glow)];
    }

    /** GregTech's own picture of an end has only the rim and the hole, and lies on that of the side. */
    cap(dir) {
        const [a, b] = across(dir);
        const layer = (image, colour) => tile(dir, a, this.span, b, this.span, edge(dir, 0), image, colour);
        return [...this.joint ? [] : [layer(this.side, this.body)], layer(this.end, this.metal)];
    }

    arm(dir, to, ringed) {
        const axis = axisOf(to);
        const at = (near, far) => DIRECTIONS[to][axis] > 0 ? [16 - far, 16 - near] : [near, far];
        if (!ringed) { return this.run(dir, axis, at(0, this.low)); }
        if (!this.shine) { return [...this.run(dir, axis, at(this.ringWide, this.low)), this.ring(dir, axis, at(0, this.ringWide))]; }
        const all = this.ringWide + 0.5 <= this.low ? this.ringWide + 0.5 : this.ringWide;
        const over = [0, 1, 2].find((i) => i !== axis && i !== axisOf(dir));
        const band = (along, colour, glow) => tile(dir, over, this.span, axis, along, edge(dir, this.low), this.side, colour, { glow });
        return [...this.run(dir, axis, at(all, this.low)), band(at(0, all - 0.5), this.shine.colour, this.shine.glow), band(at(all - 0.5, all), this.shine.edge, false)];
    }

    /** The whole block. to holds the sides it reaches out to; goesOn those where the same pipe follows. */
    block(to, goesOn) {
        const axis = [0, 1, 2].find((i) => to.length > 0 && to.every((dir) => axisOf(dir) === i));
        const middle = FACES.filter((dir) => !to.includes(dir)).flatMap((dir) => !this.joint ? this.run(dir, axis ?? across(dir)[1], this.span) : axis === undefined || axisOf(dir) === axis ? this.knot(dir) : this.run(dir, axis, this.span));
        const arms = to.flatMap((dir) => FACES.filter((f) => axisOf(f) !== axisOf(dir)).flatMap((f) => this.arm(f, dir, this.joint && this.mark === "ring" && (!goesOn.includes(dir) || axis === undefined))));
        return [...middle, ...arms, ...to.filter((dir) => !goesOn.includes(dir)).flatMap((dir) => this.cap(dir))];
    }

    /** As an item: a whole block of straight pipe. */
    item() {
        const ringed = this.joint && this.mark === "ring";
        const wide = ringed ? this.ringWide : 0;
        return [...FACES.filter((dir) => axisOf(dir) !== 2).flatMap((dir) => [...this.run(dir, 2, [wide, 16 - wide]), ...ringed ? [this.ring(dir, 2, [0, wide]), this.ring(dir, 2, [16 - wide, 16])] : []]), ...this.cap("north"), ...this.cap("south")];
    }
}

/** A pipe with the ticked packs' pictures. load and fluid say what it carries, as Gregsheet shows it. */
async function lookOf(assets, id, load, fluid) {
    const known = PIPES.get(id);
    const pipe = { ...known, metal: rgb((await assets.coloursOf(known))[0]) };
    const own = (name) => assets.image(`gregsheet:block/pipe/${name}`);
    const pictures = await Promise.all([own(`${pipe.kind}_${pipe.pixels}`), own(`${pipe.kind}_${pipe.pixels}_joint`), own(`${pipe.kind}_${pipe.pixels}_end`), own("light_" + pipe.light), own("light_metal")]);
    if (!pictures[0].missing) { return new Look(pipe, pictures, pipe.joins === "item" ? null : shineOf(pipe.mark, load, rgb(fluid ?? "#3f76e4"))); }
    const wood = pipe.kind.endsWith("wood") ? "_wood" : "";
    const [side, end] = pipe.kind === "cable" ? ["cable/insulation_5", "cable/insulation_5"] : pipe.kind === "wire" ? ["material_sets/dull/wire_side", "material_sets/dull/wire_end"] : ["pipe/pipe_side" + wood, `pipe/pipe_${pipe.plain === "normal" || pipe.plain === "large" ? pipe.plain + "_in" + wood : pipe.plain + "_in"}`];
    return new Look({ ...pipe, mark: "none" }, [await assets.image("gtceu:block/" + side), null, await assets.image("gtceu:block/" + end)], null);
}

export const pipeBlock = async (assets, id, { load, fluid }, to, goesOn) => (await lookOf(assets, id, load === undefined ? undefined : Number(load), fluid)).block(to, goesOn);
export const pipeIcon = async (assets, id) => (await lookOf(assets, id)).item();
