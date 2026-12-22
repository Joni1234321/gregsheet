// Works out the atoms of a piece of each crystal structure, for the turning crystal in a slot's tooltip: node dev/crystals.mjs
// Writes gregsheet_notes/crystal-shapes.txt and prints the bond lengths and density of each, to hold against the real ones.
// A shape is: the cell (a b c in ångström, then its angles where they aren't 90) | the piece of it to show, from and to in cells, or "" for one cell |
// what the crystal repeats by, as x,y,z rules | its atoms, a letter for each kind of place | which places are joined, up to how long, with ! where the second
// goes with the first as a group that stays whole (the oxygens of a sulfate) | formula units in a cell and a weight, for the density.
import { writeFileSync } from 'node:fs';

const F = 'x,y+1/2,z+1/2; x+1/2,y,z+1/2', I = 'x+1/2,y+1/2,z+1/2', R = 'x+2/3,y+1/3,z+1/3; -y,x-y,z', TURN = 'z,x,y', FLIP = '-x,-y,-z';
const SHAPES = {
    'rock salt': ['5.64 5.64 5.64', '', `${F}`, 'A 0 0 0; B .5 .5 .5', 'AB 2.9', 4, 58.44],
    'fluorite': ['5.463 5.463 5.463', '', `${F}; ${FLIP}`, 'A 0 0 0; B .25 .25 .25', 'AB 2.4', 4, 78.07],
    'zinc blende': ['5.409 5.409 5.409', '', `${F}; ${TURN}; -x,-y,z`, 'A 0 0 0; B .25 .25 .25', 'AB 2.4', 4, 97.45],
    'wurtzite': ['3.25 3.25 5.207 90 90 120', '0 0 0 2 2 1', '-y,x-y,z; -x,-y,z+1/2', 'A 1/3 2/3 0; B 1/3 2/3 .382', 'AB 2.1', 2, 81.38],
    'rutile': ['4.594 4.594 2.959', '0 0 0 1 1 2', `-x,-y,z; -y+1/2,x+1/2,z+1/2; ${FLIP}`, 'A 0 0 0; B .305 .305 0', 'AB 2.1', 2, 79.87],
    'calcium chloride': ['6.259 6.444 4.17', '0 0 0 1 1 2', `-x,-y,z; -x+1/2,y+1/2,-z+1/2; ${FLIP}`, 'A 0 0 0; B .275 .325 0', 'AB 2.9', 2, 110.98],
    'corundum': ['4.759 4.759 12.991 90 90 120', '0 0 0 1 1 .5', `${R}; y,x,-z+1/2; ${FLIP}`, 'A 0 0 .3521; B .3063 0 .25', 'AB 2.1', 6, 101.96],
    'ilmenite': ['5.088 5.088 14.086 90 90 120', '0 0 0 1 1 .5', `${R}; ${FLIP}`, 'A 0 0 .3554; B 0 0 .1464; C .3174 .0233 .2451', 'AC 2.3; BC 2.2', 6, 151.71],
    'calcite': ['4.99 4.99 17.061 90 90 120', '0 0 0 1 1 .5', `${R}; y,x,-z+1/2; ${FLIP}`, 'A 0 0 0; B 0 0 .25; C .2568 0 .25', 'AC 2.5; BC! 1.4', 6, 100.09],
    'pyrite': ['5.418 5.418 5.418', '', `${TURN}; -x+1/2,-y,z+1/2; -x,y+1/2,-z+1/2; ${FLIP}`, 'A 0 0 0; B .385 .385 .385', 'AB 2.4; BB 2.3', 4, 119.98],
    'spinel': ['8.396 8.396 8.396', '', `${F}; ${TURN}; -x+3/4,-y+1/4,z+1/2; -x+1/4,y+1/2,-z+3/4; y+3/4,x+1/4,-z+1/2; ${FLIP}`,
        'A .125 .125 .125; B .5 .5 .5; C .2547 .2547 .2547', 'AC 2.1; BC 2.2', 8, 231.53],
    'chalcopyrite': ['5.289 5.289 10.423', '', `${I}; -x,-y,z; y,-x,-z; -x+1/2,y,-z+3/4`, 'A 0 0 0; B 0 0 .5; C .2575 .25 .125', 'AC 2.4; BC 2.4', 4, 183.53],
    'cuprite': ['4.27 4.27 4.27', '', '', 'A .25 .25 .25; A .75 .75 .25; A .75 .25 .75; A .25 .75 .75; B 0 0 0; B .5 .5 .5', 'AB 1.9', 2, 143.09],
    'tenorite': ['4.684 3.423 5.129 90 99.54 90', '0 0 0 1 2 1', `x+1/2,y+1/2,z; -x,y,-z+1/2; ${FLIP}`, 'A .25 .25 0; B 0 .4184 .25', 'AB 2.1', 4, 79.55],
    'cinnabar': ['4.145 4.145 9.496 90 90 120', '', '-y,x-y,z+1/3; y,x,-z', 'A .7198 0 1/3; B .4889 0 5/6', 'AB 2.5', 3, 232.66],
    'quartz': ['4.913 4.913 5.405 90 90 120', '0 0 0 2 2 1', '-y,x-y,z+1/3; y,x,-z', 'A .4697 0 1/3; B .4135 .2669 .2142', 'AB 1.7', 3, 60.08],
    'molybdenite': ['3.16 3.16 12.294 90 90 120', '0 0 0 2 2 1', `-y,x-y,z; -x,-y,z+1/2; ${FLIP}`, 'A 1/3 2/3 .25; B 1/3 2/3 .621', 'AB 2.5', 2, 160.07],
    'cadmium chloride': ['3.636 3.636 17.666 90 90 120', '0 0 -.1 2 2 .434', `${R}; ${FLIP}`, 'A 0 0 0; B 0 0 .2578', 'AB 2.6', 3, 95.21],
    'bismuth iodide': ['6.056 6.056 17.407 90 90 120', '0 0 -.1 1 1 .434', `${R}; ${FLIP}`, 'A 0 0 1/3; B 1/3 0 .0793', 'AB 2.6', 6, 162.2],
    'brucite': ['3.589 3.589 4.911 90 90 120', '0 0 -.5 2 2 1.5', `-y,x-y,z; ${FLIP}`, 'A 0 0 0; B 1/3 2/3 .234; C 1/3 2/3 .427', 'AB 2.5; BC 1.1', 1, 74.09],
    'cooperite': ['3.47 3.47 6.11', '', '', 'A 0 .5 0; A .5 0 .5; B 0 0 .25; B 0 0 .75', 'AB 2.4', 2, 227.14],
    'scheelite': ['5.243 5.243 11.376', '', `${I}; -x+1/2,-y,z+1/2; -y+3/4,x+1/4,z+1/4; ${FLIP}`, 'A 0 .25 .625; B 0 .25 .125; C .1507 .0086 .2106', 'BC! 1.9', 4, 287.92],
    'zircon': ['6.882 6.882 6.018', '', `${I}; -x+1/2,-y,z+1/2; -y+1/4,x+3/4,z+1/4; -x+1/2,y,-z+1/2; ${FLIP}`, 'A 0 .75 .125; B 0 .25 .375; C 0 .076 .2158', 'AC 2.5; BC 1.7', 4, 183.88],
    'ammonium chloride': ['3.876 3.876 3.876', '', `${TURN}; -x,-y,z`, 'A 0 0 0; B .5 .5 .5; C .6535 .6535 .6535', 'BC 1.1', 1, 53.49],
    'rhenium trioxide': ['3.8 3.8 3.8', '-.5 -.5 -.5 1.5 1.5 1.5', TURN, 'A 0 0 0; B .5 0 0', 'AB 2', 1, 231.84],
    'sodium hydroxide': ['3.401 11.378 3.398', '0 0 0 2 1 2', `x+1/2,y+1/2,z; -x,-y,z+1/2; -x,y,-z+1/2; ${FLIP}`, 'A 0 .1634 .25; B 0 .3676 .25; C 0 .4522 .25', 'AB 2.5; BC 1.1', 4, 40],
    'niter': ['5.414 9.166 6.431', '', `-x+1/2,-y+1/2,z+1/2; -x+1/2,y,z; ${FLIP}`, 'A .25 .4166 .7568; B .25 .7548 -.0848; C .25 .8903 -.0893; C .4492 .6866 -.0848', 'BC! 1.4', 4, 101.1],
    'barite': ['8.884 5.457 7.157', '', `-x+1/2,-y,z+1/2; -x,y+1/2,-z; ${FLIP}`, 'A .1845 .25 .1585; B .437 .25 .691; C .587 .25 .607; C .3176 .25 .5497; C .4194 .0296 .812', 'BC! 1.6', 4, 233.39],
    // Elements: the name of the crystal system, and whose own structure it is. A 'molecule' is shown alone, without a box.
    'diamond cubic': ['3.567 3.567 3.567', '', F, 'A 0 0 0; A .25 .25 .25', 'AA 1.6', 8, 12.01],
    'simple cubic': ['3.359 3.359 3.359', '', '', 'A 0 0 0', 'AA 3.4', 1, 208.98],
    'BC cubic/Mn': ['8.913 8.913 8.913', '', `${I}; ${TURN}; -x,-y,z; y,x,z`, 'A 0 0 0; A .317 .317 .317; A .357 .357 .034; A .089 .089 .282', 'AA 2.45', 58, 54.94],
    'hexagonal/C': ['2.461 2.461 6.708 90 90 120', '0 0 .25 2 2 1.25', `-y,x-y,z; -x,-y,z+1/2; ${FLIP}`, 'A 0 0 .25; A 1/3 2/3 .25', 'AA 1.5', 4, 12.01],
    'hexagonal/La': ['3.774 3.774 12.171 90 90 120', '0 0 0 2 2 1', `-y,x-y,z; -x,-y,z+1/2; ${FLIP}`, 'A 0 0 0; A 1/3 2/3 .25', 'AA 3.76', 4, 138.91],
    'hexagonal/Se': ['4.366 4.366 4.954 90 90 120', '0 0 0 2 2 2', '-y,x-y,z+1/3; y,x,-z', 'A .2254 0 1/3', 'AA 2.4', 3, 78.97],
    'rhombohedral/As': ['3.76 3.76 10.441 90 90 120', '0 0 0 2 2 .5', `${R}; ${FLIP}`, 'A 0 0 .2271', 'AA 2.6', 6, 74.92],
    'rhombohedral/Sm': ['3.629 3.629 26.207 90 90 120', '0 0 0 2 2 .45', `${R}; ${FLIP}`, 'A 0 0 0; A 0 0 .2222', 'AA 3.61', 9, 150.36],
    'tetragonal/In': ['3.253 3.253 4.947', '', I, 'A 0 0 0', 'AA 3.38', 2, 114.82],
    'tetragonal/Sn': ['5.831 5.831 3.182', '0 0 0 1 1 2', I, 'A 0 0 0; A 0 .5 .25', 'AA 3.1', 4, 118.71],
    'tetragonal/Pa': ['3.925 3.925 3.238', '', I, 'A 0 0 0', 'AA 3.22', 2, 231.04],
    'orthorhombic/Ga': ['4.519 7.658 4.526', '', `x+1/2,y+1/2,z; -x,-y+1/2,z+1/2; ${FLIP}; -x,y,z`, 'A 0 .1549 .081', 'AA 2.72', 8, 69.72],
    'orthorhombic/I': ['7.136 4.686 9.784', '-.2 -.3 -.25 .8 .7 .75', `x+1/2,y+1/2,z; -x,-y+1/2,z+1/2; ${FLIP}; -x,y,z`, 'A 0 .1543 .1174', 'AA 2.8', 8, 126.9],
    'orthorhombic/U': ['2.854 5.869 4.955', '0 -.2 0 2 .8 1', `x+1/2,y+1/2,z; -x,-y,z+1/2; ${FLIP}`, 'A 0 .1025 .25', 'AA 2.86', 4, 238.03],
    'orthorhombic/Np': ['6.663 4.723 4.887', '', `-x+1/2,-y,z+1/2; -x,y+1/2,-z; ${FLIP}`, 'A .036 .25 .208; A .319 .25 .842', 'AA 2.7', 8, 237.05],
    'monoclinic/Pu': ['6.183 4.822 10.963 90 101.79 90', '', `-x,y+1/2,-z; ${FLIP}`, 'A .345 .25 .162; A .767 .25 .168; A .128 .25 .34; A .657 .25 .457; ' +
        'A .025 .25 .618; A .473 .25 .653; A .328 .25 .926; A .869 .25 .894', 'AA 2.8', 16, 244.06],
    'icosahedra': ['10 10 10', 'molecule', `${TURN}; -x,y,z; x,-y,z`, 'A .5 .5875 .6416', 'AA 1.8', 12, 10.81],
    'P₄ tetrahedra': ['10 10 10', 'molecule', `${TURN}; -x,-y,z`, 'A .5781 .5781 .5781', 'AA 2.3', 4, 30.97],
    'S₈ rings': ['10 10 10', 'molecule', '-y,x,z', 'A .7345 .5 .5495; A .6658 .6658 .4505', 'AA 2.1', 8, 32.06],
};

const number = text => text.includes('/') ? text.split('/')[0] / text.split('/')[1] : +text;
const near = (a, b) => a.every((v, i) => Math.abs(v - b[i]) < 1e-3);
const wrap = v => { const w = ((v % 1) + 1) % 1; return w > 0.9995 ? 0 : w; };
const lines = [];
for (const [name, [cell, piece, rules, sites, joined, units, weight]] of Object.entries(SHAPES)) {
    const [a, b, c, al = 90, be = 90, ga = 90] = cell.split(' ').map(Number);
    const [ca, cb, cg, sg] = [Math.cos(al * Math.PI / 180), Math.cos(be * Math.PI / 180), Math.cos(ga * Math.PI / 180), Math.sin(ga * Math.PI / 180)];
    const cz = Math.sqrt(1 - cb * cb - ((ca - cb * cg) / sg) ** 2);
    const real = ([x, y, z]) => [a * x + b * cg * y + c * cb * z, b * sg * y + c * (ca - cb * cg) / sg * z, c * cz * z];
    const moves = rules.split('; ').filter(r => r).map(r => new Function('x', 'y', 'z', `return [${r}]`));
    // Every place in the cell that the rules lead to
    const all = [];
    for (const site of sites.split('; ')) {
        const [kind, ...at] = site.split(' ');
        const found = [at.map(number).map(wrap)];
        for (const spot of found) for (const move of moves) {
            const next = move(...spot).map(wrap);
            if (!found.some(f => near(f, next))) { found.push(next); }
        }
        found.forEach(f => all.push([kind, f]));
    }
    // The piece, with the atoms on all its sides
    const [x0, y0, z0, x1, y1, z1] = piece && piece !== 'molecule' ? piece.split(' ').map(Number) : [0, 0, 0, 1, 1, 1];
    const far = (p, q) => Math.hypot(...p.map((v, i) => v - q[i]));
    const group = joined.split('; ').find(j => j.includes('!'));
    const around = [], atoms = [];
    for (const [kind, [x, y, z]] of all) for (let i = -2; i < 4; i++) for (let j = -2; j < 4; j++) for (let k = -2; k < 4; k++) {
        const s = [x + i, y + j, z + k];
        if (group && kind === group[1]) { around.push([kind, real(s)]); }
        else if (s.every((v, n) => v > [x0, y0, z0][n] - 1e-3 && v < [x1, y1, z1][n] + 1e-3)) { atoms.push([kind, real(s)]); }
    }
    if (group) { atoms.push(...around.filter(([, p]) => atoms.some(([k, q]) => k === group[0] && far(p, q) < +group.split(' ')[1]))); }
    const bonds = [], lengths = {};
    for (const rule of joined.split('; ')) {
        const [pair, most] = rule.split(' ');
        atoms.forEach(([ka, p], i) => atoms.forEach(([kb, q], j) => {
            if (ka === pair[0] && kb === pair[1] && (ka !== kb || i < j) && i !== j && far(p, q) < +most) { bonds.push([i, j]); (lengths[pair] ??= new Set()).add(far(p, q).toFixed(2)); }
        }));
    }
    const corners = [0, 1, 2, 3, 4, 5, 6, 7].map(n => real([n & 1 ? x1 : x0, n & 2 ? y1 : y0, n & 4 ? z1 : z0]));
    // Its middle at 0, and as large as a cube with its corners at -1 and 1
    const mid = [0, 1, 2].map(i => corners.reduce((s, p) => s + p[i], 0) / 8);
    const size = Math.max(...(piece === 'molecule' ? atoms.map(([, p]) => p) : corners).map(p => far(p, mid)));
    const tall = b > 1.5 * a && !piece.startsWith('0 0 0 1 2') ? 1 : 2;
    const shown = p => { const q = p.map((v, i) => Math.round((v - mid[i]) / size * 1000 * Math.sqrt(3))); return tall === 1 ? `${q[2]} ${q[1]} ${q[0]}` : `${q[0]} ${q[2]} ${q[1]}`; };
    lines.push([name, piece === 'molecule' ? '-' : corners.map(shown).join(', '), atoms.map(([k, p]) => k + ' ' + shown(p)).join(', '), bonds.map(p => p.join(' ')).join(', ')].join(' | '));
    const count = {}; all.forEach(([k]) => count[k] = (count[k] ?? 0) + 1);
    console.log(name.padEnd(18), JSON.stringify(count).padEnd(24), `${atoms.length} atoms, ${bonds.length} bonds`.padEnd(22),
        `${(units * weight * 1.66054 / (a * b * sg * c * cz)).toFixed(2)} g/cm³`.padEnd(12), Object.entries(lengths).map(([k, v]) => k + ' ' + [...v].sort().join(' ')).join('; '));
}
writeFileSync(new URL('../src/main/resources/assets/gregsheet/gregsheet_notes/crystal-shapes.txt', import.meta.url),
    `# Pieces of crystal structures, worked out by dev/crystals.mjs: do not edit. A line is: its name | its eight corners | its atoms, each with a letter for its kind
# of place, which crystals.txt says the elements of | which atoms are joined. Places are x y z in thousandths, y up, those of a cube from -1000 to 1000.
${lines.join('\n')}
`);
