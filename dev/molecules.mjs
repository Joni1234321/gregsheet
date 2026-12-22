// Lays out the molecules of gregsheet_notes/molecules.txt and writes the result back into it: per line the atoms added up, grams per mole, width and height, the lines
// ("x y x y", with an r behind it where a circle in the ring can stand for it), the letters ("x y letter hydrogens side", the side is where the hydrogens go: L, R, U or D)
// and those circles ("x y radius"). A bond is 11 long, or 14 where nearly every atom is a letter.
// The other ways to draw them go into molecule-models.txt: with every atom as a letter (width and height, lines, with a d behind the dashed ones, letters; the hydrogens go
// beside their atom, CH₃, where they get too crowded; "-" where the lines already have every atom), and in 3D, facing the viewer (atoms "element x y z" in hundredths of an ångström, "-" where a plastic goes on, and sticks "atom atom order").
// It needs the npm package openchemlib, which stays out of this project: npm install openchemlib in an empty folder.
// Usage, from the project folder: node dev/molecules.mjs <that folder>
import fs from "node:fs";
import path from "node:path";
import { createRequire } from "node:module";

const { ConformerGenerator, Molecule, Resources } = createRequire(path.resolve(process.argv[2], "package.json"))("openchemlib");
const FILE = "src/main/resources/assets/gregsheet/gregsheet_notes/molecules.txt";
const MODELS = FILE.replace("molecules", "molecule-models");
Resources.registerFromNodejs();
/** Standard atomic weights; At is only the mark at the ends of a plastic's piece. */
const WEIGHTS = { H: 1.008, B: 10.81, C: 12.011, N: 14.007, O: 15.999, F: 18.998, Si: 28.085, P: 30.974, S: 32.06, Cl: 35.45, Br: 79.904, Ti: 47.867, Ru: 101.07, Sb: 121.76,
  W: 183.84, Os: 190.23, Pb: 207.2, U: 238.03, At: 0 };
const GAP = 1.1, LETTER = 2.1, TALL = 2.6;
/** The largest a drawing may be in a tooltip before it is made smaller. */
const WIDE = 120, HIGH = 64;
const low = n => n > 1 ? String(n).replace(/\d/g, d => "₀₁₂₃₄₅₆₇₈₉"[d]) : "";
const round = v => String(Math.round(v * 10) / 10 || 0);

/** Atoms { x, y, name, h, charge, end, next: [{ to, order }] }, with -NO2 as one atom. With [all] it is for a drawing with every atom: "H" for the hydrogens on their own, "C" for beside their atom. */
function read(smiles, all) {
  const m = Molecule.fromSmiles(smiles.replaceAll("*", "[At]"));
  const plastic = smiles.includes("*");
  const written = m.getMolecularFormula().formula;
  const formula = written.replace(/At\d*/, "").replace(/\d+/g, low);
  /** Of a plastic it is that of one piece, "n × 28.05". */
  const mass = (plastic ? "n × " : "") + ([...written.matchAll(/([A-Z][a-z]?)(\d*)/g)].reduce((sum, [, name, n]) => sum + WEIGHTS[name] * (n || 1), 0) + 1e-9).toFixed(2);
  const small = m.getAllAtoms() <= 2;
  if (all === "H" && !small) { m.addImplicitHydrogens(); }
  m.inventCoordinates({ keepHydrogens: all === "H" });
  const bond = all || small || !/C(?![lu])/.test(formula) || /^C[^\dH]*O/.test(formula) ? 14 : 11;
  const atoms = [];
  for (let i = 0; i < m.getAllAtoms(); i++) {
    atoms.push({ x: m.getAtomX(i) * bond, y: m.getAtomY(i) * bond, name: m.getAtomLabel(i), h: m.getImplicitHydrogens(i), charge: m.getAtomCharge(i), next: [] });
  }
  for (let i = 0; i < m.getAllBonds(); i++) {
    const [a, b] = [atoms[m.getBondAtom(0, i)], atoms[m.getBondAtom(1, i)]];
    a.next.push({ to: b, order: m.getBondOrder(i) });
    b.next.push({ to: a, order: m.getBondOrder(i) });
  }
  if (small) { addHydrogens(atoms, bond); }
  const rings = [];
  for (let r = 0; r < m.getRingSet().getSize(); r++) {
    const ring = [...m.getRingSet().getRingAtoms(r)].map(i => atoms[i]);
    /** A benzene ring shares its double bonds. */
    ring.shared = ring.length === 6 && m.getRingSet().isAromatic(r);
    rings.push(ring);
  }
  const gone = new Set();
  for (const a of atoms) {
    a.end = a.name === "At";
    const oxygens = a.next.filter(n => n.to.name === "O" && n.to.next.length === 1 && n.to.h === 0);
    if (all !== "H" && a.name === "N" && oxygens.length === 2 && atoms.some(c => c.name === "C")) {
      oxygens.forEach(o => gone.add(o.to));
      a.next = a.next.filter(n => !gone.has(n.to));
      Object.assign(a, { h: 0, charge: 0, more: "O₂" });
    }
  }
  return { atoms: atoms.filter(a => !gone.has(a)), rings, plastic, small, formula, mass };
}

/** One or two atoms, with every hydrogen as a letter of its own: the atoms side by side, the hydrogens where a textbook has them. */
function addHydrogens(atoms, bond) {
  atoms.forEach((a, i) => { [a.x, a.y] = [i * bond, 0]; });
  atoms.slice().forEach((a, i) => {
    const away = i === 0 ? 180 : 0;
    const angles = !a.next.length ? { 1: [180], 2: [38, 142], 3: [0, 90, 180], 4: [0, 90, 180, 270] }[a.h]
      : { 1: [a.next[0].order === 3 ? away : away + 60], 2: [away + 60, away - 60], 3: [away, 90, 270] }[a.h];
    for (const angle of angles ?? []) {
      const h = { x: a.x + Math.cos(angle * Math.PI / 180) * 12, y: a.y + Math.sin(angle * Math.PI / 180) * 12, name: "H", h: 0, charge: 0, next: [{ to: a, order: 1 }] };
      a.next.push({ to: h, order: 1 });
      atoms.push(h);
    }
    a.h = 0;
  });
}

const span = values => Math.max(...values) - Math.min(...values);
const angle = (a, b) => Math.atan2(b.y - a.y, b.x - a.x);
/** Every atom on b's side of the bond a-b, or null when a ring leads back. */
function beyond(a, b) {
  const found = new Set([b]);
  for (const c of found) {
    for (const { to } of c.next) {
      if (to === a) { if (c !== b) return null; }
      else { found.add(to); }
    }
  }
  return [...found];
}
function turn(atoms, by, at = { x: 0, y: 0 }) {
  for (const a of atoms) {
    const [x, y] = [a.x - at.x, a.y - at.y];
    a.x = at.x + x * Math.cos(by) - y * Math.sin(by);
    a.y = at.y + x * Math.sin(by) + y * Math.cos(by);
  }
}
/** Folds b's side over along the bond a-b. */
function flip(a, b) {
  const way = angle(a, b);
  for (const c of beyond(a, b)) {
    const [x, y] = [c.x - a.x, c.y - a.y];
    [c.x, c.y] = [a.x + x * Math.cos(2 * way) + y * Math.sin(2 * way), a.y + x * Math.sin(2 * way) - y * Math.cos(2 * way)];
  }
}

/** An atom with four neighbours becomes a cross: across from each other are the two sides of a plastic, two double bonds, or else the two largest parts. */
function cross({ atoms, rings }) {
  for (const a of atoms.filter(a => a.next.length === 4)) {
    const parts = a.next.map(n => ({ ...n, all: beyond(a, n.to) }));
    if (parts.some(p => !p.all)) continue;
    const weight = p => (p.all.some(c => c.end) ? 1000 : 0) + (p.order === 2 ? 500 : 0) + p.all.length;
    parts.sort((p, q) => weight(q) - weight(p));
    const from = angle(a, parts[0].to);
    [0, 180, 90, 270].forEach((to, i) => turn(parts[i].all, from + to * Math.PI / 180 - angle(a, parts[i].to), a));
    if (!rings.length) { turn(atoms, Math.round(from * 6 / Math.PI) * Math.PI / 6 - from); }
  }
}

/** Turns it so that it lies flat, with =O upright where it can. */
function layFlat(atoms) {
  let best = null;
  for (let degrees = 0; degrees < 360; degrees += 6) {
    const [w, h] = [span(atoms.map(a => a.x)) + 8, span(atoms.map(a => a.y)) + 8];
    const leaning = atoms.filter(a => a.name === "O" && a.next.length === 1 && a.next[0].order === 2 && a.y > a.next[0].to.y - 9).length;
    const askew = atoms.filter(a => a.next.length === 4 && Math.abs(Math.sin(2 * angle(a, a.next[0].to))) > 0.1).length;
    const cost = Math.max(w / WIDE, h / HIGH, 0.4) + h / 200 + leaning / 100 + askew / 10 + (degrees % 30 ? 0.08 : 0) + degrees / 1e6;
    if (!best || cost < best.cost - 1e-9) { best = { cost, degrees }; }
    turn(atoms, Math.PI / 30);
  }
  turn(atoms, best.degrees * Math.PI / 180);
}

const bracket = end => ({ x: end.x + (end.next[0].to.x - end.x) * 0.45, y: end.y + (end.next[0].to.y - end.y) * 0.45 });
/** Stretches a plastic from left to right, so that as much as possible fits between the brackets. Returns whether all of it does. */
function stretch(atoms) {
  const ends = atoms.filter(a => a.end);
  const inside = a => a.next.filter(n => n.to.name !== "H").length > 1;
  const folds = atoms.flatMap(a => a.next.filter(n => n.order === 1 && atoms.indexOf(a) < atoms.indexOf(n.to) && inside(a) && inside(n.to) && beyond(a, n.to)).map(n => [a, n.to]));
  let best = null;
  for (let way = 0; way < 2 ** folds.length; way++) {
    /** Counting this way (a Gray code), each step folds only one bond. */
    if (way) { flip(...folds[Math.log2(way & -way)]); }
    const near = atoms.some((a, i) => atoms.some((b, j) => i < j && !a.next.some(n => n.to === b) && Math.hypot(a.x - b.x, a.y - b.y) < 9));
    if (near) continue;
    for (let degrees = 6; degrees <= 360; degrees += 6) {
      turn(atoms, Math.PI / 30);
      const [l, r] = ends;
      if (l.x > r.x) continue;
      const [from, till] = [bracket(l).x + 4, bracket(r).x - 4];
      const over = atoms.filter(a => !a.end).reduce((sum, a) => {
        const out = Math.max(0, from - a.x, a.x - till);
        return sum + (out < 0.5 ? 0 : out * (Math.abs(a.y - (a.x < from ? l : r).y) < 10 ? 3 : 0.5));
      }, 0);
      const steep = ends.reduce((sum, e) => sum + Math.max(0, Math.abs(Math.sin(angle(e, e.next[0].to))) - 0.55), 0);
      const cost = over + steep * 60 + (degrees % 30 ? 4 : 0) + Math.abs(l.y - r.y) * 0.3 + span(atoms.map(a => a.y)) * 0.5 + span(atoms.map(a => a.x)) * 0.1;
      if (!best || cost < best.cost - 1e-6) { best = { cost, over, spots: atoms.map(a => [a.x, a.y]) }; }
    }
  }
  if (!best) return false;
  atoms.forEach((a, i) => { [a.x, a.y] = best.spots[i]; });
  return best.over === 0;
}

function draw(smiles, all) {
  const molecule = read(smiles, all);
  const { atoms, rings, plastic, small } = molecule;
  if (!small) { cross(molecule); }
  const fits = plastic && stretch(atoms);
  if (!plastic && !small) { layFlat(atoms); }
  const lines = [], letters = [];
  const crowded = atoms.some((a, i) => atoms.some((b, j) => i < j && !a.next.some(n => n.to === b) && Math.hypot(a.x - b.x, a.y - b.y) < 7.5));
  for (const a of atoms) {
    const dirs = a.next.map(n => [(n.to.x - a.x) / Math.hypot(n.to.x - a.x, n.to.y - a.y), (n.to.y - a.y) / Math.hypot(n.to.x - a.x, n.to.y - a.y)]);
    const straight = dirs.length === 2 && dirs[0][0] * dirs[1][0] + dirs[0][1] * dirs[1][1] < -0.98 && a.next.some(n => n.order > 1);
    if (a.end || a.name === "C" && !small && !all && !straight && dirs.length > 0) continue;
    const [left, right] = [dirs.some(d => d[0] < -0.3), dirs.some(d => d[0] > 0.3)];
    /** Not where a bond goes straight up or down. */
    const side = !right ? "R" : !left ? "L" : dirs.some(d => d[1] > 0.95) ? "U" : dirs.some(d => d[1] < -0.95) ? "D" : dirs.reduce((sum, d) => sum + d[1], 0) > 0 ? "U" : "D";
    a.letter = a.name;
    if (a.charge) {
      /** The charge stands on the side without a bond. */
      const sign = a.charge > 0 ? "⁺" : "⁻";
      a.letter = dirs.some(d => d[0] > 0.3 && d[1] < 0.3) && !dirs.some(d => d[0] < -0.3 && d[1] < 0.3) ? sign + a.name : a.name + sign;
    }
    a.half = a.name.length > 1 ? LETTER * (a.name[1] === "l" || a.name[1] === "i" ? 1.35 : 1.8) : LETTER;
    letters.push({ a, more: a.more ?? (a.h ? "H" + low(a.h) : ""), side });
  }
  /** How far a line stays away from the middle of an atom's letter, going (ux, uy). */
  const clear = (a, ux, uy) => a.letter ? Math.min((a.half + GAP) / Math.abs(ux), (TALL + GAP) / Math.abs(uy)) : 0;
  const seen = new Set();
  for (const a of atoms) {
    seen.add(a);
    for (const { to: b, order } of a.next) {
      if (seen.has(b)) continue;
      const length = Math.hypot(b.x - a.x, b.y - a.y);
      const [ux, uy] = [(b.x - a.x) / length, (b.y - a.y) / length];
      const [from, till] = [clear(a, ux, uy), length - clear(b, ux, uy)];
      /** A line beside the bond, this far to its left, shorter at both ends by [cut]. */
      const line = (off, cut = 0, mark = "") => {
        const [s, e] = [Math.max(from, a.letter ? 0 : cut), Math.min(till, b.letter ? length : length - cut)];
        lines.push([a.x + ux * s - uy * off, a.y + uy * s + ux * off, a.x + ux * e - uy * off, a.y + uy * e + ux * off, mark]);
      };
      const ring = rings.filter(r => r.includes(a) && r.includes(b)).sort((p, q) => (all ? q.shared - p.shared : 0) || p.length - q.length || doubles(q) - doubles(p))[0];
      const shared = rings.some(r => r.shared && r.includes(a) && r.includes(b));
      const open = a.next.length > 1 && b.next.length > 1 && !(a.letter && b.letter);
      if (order === 1 && !(all && shared)) { line(0); }
      else if (order === 3) { line(0); line(2.2, 1); line(-2.2, 1); }
      else if (ring || open) {
        const others = ring ?? [...a.next, ...b.next].map(n => n.to).filter(n => n !== a && n !== b);
        const middle = others.reduce((sum, o) => sum + (o.x - a.x) * -uy + (o.y - a.y) * ux, 0);
        line(0);
        line(middle >= 0 ? 2.3 : -2.3, 1.6, !shared ? "" : all ? "d" : "r");
      }
      else { line(1.15); line(-1.15); }
    }
  }
  let box = [Infinity, Infinity, -Infinity, -Infinity];
  const grow = (x, y, w = 0.5, h = 0.5) => { box = [Math.min(box[0], x - w), Math.min(box[1], y - h), Math.max(box[2], x + w), Math.max(box[3], y + h)]; };
  for (const l of lines) { grow(l[0], l[1]); grow(l[2], l[3]); }
  for (const { a, more, side } of letters) {
    const extra = more ? 5.6 + (more.length > 1 ? 3 : 0) : 0;
    grow(a.x, a.y, a.half + 0.6 + (a.charge ? 3 : 0), 4);
    if (more) { grow(a.x + (side === "L" ? -1 : side === "R" ? 1 : 0) * extra, a.y + (side === "U" ? -7.4 : side === "D" ? 7.4 : 0), 3.2, 4.4); }
  }
  if (plastic) {
    const marks = atoms.filter(a => a.end).map(bracket).sort((p, q) => p.x - q.x);
    /** As tall as the drawing, or short where something sticks out past them. */
    const all = [Math.min(...marks.map(m => m.y - 6), box[1]), Math.max(...marks.map(m => m.y + 6), box[3])];
    const reach = ({ y }) => fits ? all : [y - 6, y + 6];
    marks.forEach((mark, i) => {
      const { x } = mark, [top, bottom] = reach(mark);
      const foot = x + (i ? -2 : 2);
      lines.push([foot, top, x, top, ""], [x, top, x, bottom, ""], [x, bottom, foot, bottom, ""]);
      grow(x, top);
      grow(x, bottom);
    });
    const n = { x: marks[1].x + 3.6, y: reach(marks[1])[1] - 1, letter: "n" };
    letters.push({ a: n, more: "", side: "R" });
    grow(n.x, n.y, 2.6, 3);
  }
  const [w, h] = [box[2] - box[0], box[3] - box[1]];
  const place = `${round(w)} ${round(h)}`;
  const strokes = lines.map(([ax, ay, bx, by, mark]) => [ax - box[0], ay - box[1], bx - box[0], by - box[1]].map(round).join(" ") + (mark && " " + mark)).join(", ");
  const words = letters.map(({ a, more, side }) => `${round(a.x - box[0])} ${round(a.y - box[1])} ${a.letter} ${more || "-"} ${side}`).join(", ");
  if (all) return small ? "- | - | -" : crowded || Math.max(w / 160, h / 90) > 1.6 ? null : [place, strokes, words].join(" | ");
  const circles = rings.filter(ring => ring.shared).map(ring => {
    const [x, y] = ["x", "y"].map(k => ring.reduce((sum, a) => sum + a[k], 0) / 6);
    return [x - box[0], y - box[1], Math.hypot(ring[0].x - x, ring[0].y - y) * 0.6].map(round).join(" ");
  });
  return [molecule.formula, molecule.mass, place, strokes, words, circles.join(", ")].join(" | ").trim();
}

const doubles = ring => ring.reduce((sum, a) => sum + a.next.filter(n => n.order === 2 && ring.includes(n.to)).length, 0);

/** Where three around one stand, in degrees: the library puts these in a pyramid, but two are flat and one is a T. */
const FLAT = { B: [90, 210, 330], S: [90, 210, 330], Cl: [0, 90, 180] };

/**
 * The atoms and sticks of its real shape. The two atoms furthest apart lie from left to right, and the one furthest from that line lies up or down from it.
 * Where an atom would hide behind another it is tilted.
 */
function model(smiles) {
  const m = Molecule.fromSmiles(smiles.replaceAll("*", "C"));
  const marked = Molecule.fromSmiles(smiles.replaceAll("*", "[At]"));
  m.addImplicitHydrogens();
  /** It has no shapes for metals with four oxygens: those are tetrahedra. */
  const shape = new ConformerGenerator(42).getOneConformerAsMolecule(m);
  const corners = [[1, 1, 1], [1, -1, -1], [-1, 1, -1], [-1, -1, 1]];
  let atoms = [...Array(m.getAllAtoms()).keys()].map(i => ({ name: m.getAtomLabel(i), end: i < marked.getAllAtoms() && marked.getAtomLabel(i) === "At",
    at: shape ? [shape.getAtomX(i), shape.getAtomY(i), shape.getAtomZ(i)] : m.getAtomLabel(i) === "O" ? corners.pop() : [0, 0, 0] }));
  const hub = m.getAllAtoms() === 4 && atoms.find((a, i) => m.getAllConnAtoms(i) === 3);
  if (FLAT[hub?.name]) {
    atoms.filter(a => a !== hub).forEach((a, i) => {
      const [way, far] = [FLAT[hub.name][i] * Math.PI / 180, Math.hypot(...a.at.map((v, k) => v - hub.at[k]))];
      a.to = [Math.cos(way) * far, Math.sin(way) * far, 0];
    });
    atoms.forEach(a => { a.at = a.to ?? [0, 0, 0]; });
  }
  let sticks = [...Array(m.getAllBonds()).keys()].map(i => ({ a: atoms[m.getBondAtom(0, i)], b: atoms[m.getBondAtom(1, i)], order: m.getBondOrder(i) }));
  const hidden = new Set(sticks.flatMap(({ a, b }) => a.end && b.name === "H" ? [b] : b.end && a.name === "H" ? [a] : []));
  atoms = atoms.filter(a => !hidden.has(a));
  sticks = sticks.filter(s => !hidden.has(s.a) && !hidden.has(s.b));
  for (const { a, b } of sticks) {
    const [end, to] = a.end ? [a, b] : [b, a];
    if (end.end) { end.at = end.at.map((v, k) => to.at[k] + (v - to.at[k]) * 0.6); }
  }
  const minus = (p, q) => p.map((v, k) => v - q[k]), dot = (p, q) => p.reduce((sum, v, k) => sum + v * q[k], 0);
  const scaled = (p, by) => p.map(v => v * by), unit = p => scaled(p, 1 / (Math.sqrt(dot(p, p)) || 1));
  const times = (p, q) => [p[1] * q[2] - p[2] * q[1], p[2] * q[0] - p[0] * q[2], p[0] * q[1] - p[1] * q[0]];
  const longest = all => all.reduce((best, p) => dot(p, p) > dot(best, best) + 1e-6 ? p : best, [0, 0, 0]);
  const middle = scaled(atoms.reduce((sum, a) => sum.map((v, k) => v + a.at[k]), [0, 0, 0]), 1 / atoms.length);
  const right = unit(longest(atoms.flatMap(a => atoms.map(b => minus(a.at, b.at)))));
  const across = longest(atoms.map(a => { const from = minus(a.at, middle); return minus(from, scaled(right, dot(from, right))); }));
  const down = unit(dot(across, across) > 0.01 ? across : times(right, Math.abs(right[0]) < 0.9 ? [1, 0, 0] : [0, 1, 0]));
  const near = times(right, down);
  const spots = atoms.map(a => [right, down, near].map(way => dot(minus(a.at, middle), way)));
  const tilted = (up, side) => spots.map(([x, y, z]) => {
    const [cu, su, cs, ss] = [Math.cos(up), Math.sin(up), Math.cos(side), Math.sin(side)];
    const [x2, z2] = [x * cs + z * ss, z * cs - x * ss];
    return [x2, y * cu - z2 * su, y * su + z2 * cu];
  });
  /** How close two atoms come to standing behind each other; half an ångström apart is enough. */
  const clearance = all => Math.min(0.5, ...all.flatMap((p, i) => all.slice(0, i).map(q => Math.hypot(p[0] - q[0], p[1] - q[1]))));
  const steps = [0, 12, -12, 24, -24, 36, -36];
  const [best] = steps.flatMap(up => steps.map(side => {
    const all = tilted(up * Math.PI / 180, side * Math.PI / 180);
    return { all, worth: clearance(all) - (Math.abs(up) + Math.abs(side)) / 400 };
  })).sort((p, q) => q.worth - p.worth);
  return [atoms.map((a, i) => [a.end ? "-" : a.name, ...best.all[i].map(v => Math.round(v * 100) || 0)].join(" ")).join(", "),
    sticks.map(({ a, b, order }) => `${atoms.indexOf(a)} ${atoms.indexOf(b)} ${order}`).join(", ")].join(" | ");
}

/** The slow part: a molecule that has its shape already keeps it. */
const shapes = new Map((fs.existsSync(MODELS) ? fs.readFileSync(MODELS, "utf8") : "").split(/\r?\n/).filter(line => line && !line.startsWith("#"))
  .map(line => line.split(" | ")).map(parts => [parts[1], parts.slice(-2).join(" | ")]));
const models = ["# Written by dev/molecules.mjs from molecules.txt. A line is: the first name | the molecule in SMILES | with every atom: size | lines | letters | in 3D: atoms | sticks"];
const text = fs.readFileSync(FILE, "utf8").replaceAll("\r", "");
fs.writeFileSync(FILE, text.split("\n").map(line => {
  if (!line || line.startsWith("#")) return line;
  const [names, smiles, also] = line.split(" | ");
  const letters = draw(smiles, "H") ?? draw(smiles, "C");
  if (!letters) { console.log("too crowded with every atom:", names); }
  models.push([names.split(", ")[0], smiles, letters ?? "- | - | -", shapes.get(smiles) ?? model(smiles)].join(" | "));
  return `${names} | ${smiles} | ${also} | ${draw(smiles)}`;
}).join("\n"));
fs.writeFileSync(MODELS, models.join("\n") + "\n");
