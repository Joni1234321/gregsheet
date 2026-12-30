# How to design something new for Greg Pictures

Read this before drawing a component, machine or multiblock. `pack.md` says what is there already, why, and what was turned down.

## The idea
GregTech as a real factory: solid machines you can look into, where everything you see tells you something. The pack shows the way from rust to stars: first you see the bolts, then the precision, then the energy, and at the end the universe.

1. **Show, don't label.** No names and no numbers for a tier, and no strip in its colour. The picture says it.
2. **A tier is built, not painted.** Better metal and one feature that gets wider. Never only a new colour, never a bigger size, never another build for every tier.
3. **Calm first.** One or two details, the rest plain. The plain space carries the colour of the tier.
4. **Light and movement mean something:** it works, it is stuck, or it is ZPM or higher.
5. **Real before invented.** Start from GregTech's shape or a photo of the real thing.
6. **Clear from far away.** The outline says what it is, the colour which tier.
7. **Every sign has one meaning,** the same everywhere.

## Before drawing: answer these in a line each
1. What does it do, what is it made of, and what is made with it?
2. What do GregTech's picture and the real thing look like? Which pieces do both have?
3. What will it lie beside, and which outline tells it apart there?
4. What carries the tier (the big plain surface)?
5. Which one feature grows with the tier?
6. What glows or moves, and what does that say? "Nothing" is a good answer.

| | Pump | Macerator |
|---|---|---|
| 1. Does | moves fluid | breaks ore into dust |
| 2. Shape from | GregTech's: a short body between two dark rings, a pipe on both sides | a real crusher: two toothed wheels |
| 3. Told apart by | the round pipe ends | lumps that fall in and dust that comes out |
| 4. Tier is in | the metal of the body | the box, not the window |
| 5. Grows | the copper ends | the box, with its window frame and roof |
| 6. Glows or moves | the ends glow from ZPM | the wheels turn, only while it runs |

## The tiers
Use what is there: `TIER` (colour of the box), `p.hull(tier)` (the same for every tier, also those above UV), `LABEL` and `shine()` (its light), `surface`, `armour`, `roof` and `front` in `tiers.py`; `metal`, `calm` and `WIDE` in `parts.py`.

| Tier | Feels like | Box | Roof | Window frame | Detail |
|---|---|---|---|---|---|
| ULV | scrap | brown with rust | a lid | none | copper |
| LV | workshop | light grey plates | slits | four clips | copper |
| MV | factory | steel blue, rivets | twice the slits | six clips | copper |
| HV | polished | pale lilac with bands of shine | one fan | a steel frame | copper |
| EV | armoured | purple slats in a raised frame | a large fan | brackets | copper |
| IV | fortress | deep blue studs | four fans | brackets with bolts | copper |
| LuV | laboratory | white porcelain, corner plates | fins, copper pipes and a fan | bigger, darker brackets | gold |
| ZPM | reactor | almost black carbon fibre | a small glowing core | short turquoise lights | turquoise light |
| UV | high-tech | dark green hexagons | a core in a copper ring | longer lights | green light |
| UHV | creature | bright violet scales | a bigger core | a closed ring of light | red light |
| UEV | mind | green with glowing circuits | a core in a broken ring of light | the same | pink light |
| UIV | jewel | gold, cut crystal | a bigger core | a double ring | blue light |
| UXV | volcano | dark red, cracks with lava | a core in a closed ring of light | a double ring | orange light |
| OpV | space | purple night sky with stars | a black hole | with lit corners | crimson light |
| MAX | star | blue with rings of a force field | a star | with lit corners and sides | pale yellow light |

- Four chapters: **heavy industry** (ULV to IV), **precision** (LuV, the turning point), **energy** (ZPM, UV), **beyond technology** (UHV and up). A step between chapters must be bigger than one inside a chapter.
- The colours tell the chapters too: muted up to UV, with none at all at LuV and ZPM, and from UHV strong ones with a light that stands out against them (red on violet, pink on green, blue on gold).
- Nothing glows with its tier before ZPM. That is what makes ZPM special.
- LV, MV and HV are the hardest to tell apart: their colours lie closest and their copper is the same. Test a new thing on those three first. IV and MAX have almost the same blue; only copper or light tells them apart, so that detail must be easy to see.
- On something small the pattern of the metal must be faint (`calm`), or it hides the colour.

## What says what, by kind of thing
| Kind | What it is | Which tier or grade | Where |
|---|---|---|---|
| Machine parts | outline | metal of the tier's machine, and copper that gets wider | `parts.py` |
| Circuits | shape of the board | colour of the chip, and how far it runs into the wires | `circuits.py` |
| Processor, assembly, computer, mainframe | the same board, bigger each time | the same | `circuits.py` |
| Resistor to transistor | outline of the real part, and its symbol | the metal: silver, gold, light blue | `electronics.py` |
| Wafers and chips | the sign in the window, and its colour | the colour of what it is cut from | `electronics.py` |
| Materials | shape | the game's tint; the set is the look | `materials.py` |
| Steps of a process | the same thing, with one sign for its state | what is finished has no sign | `HEAPS` in `materials.py` |
| Batteries | the band is what is inside, the bar its charge | metal of the case | `parts.py` |
| Voltage Coils, Solar Panels | outline | metal of the plates or the frame; the winding covers more of the rod, the lines between the cells are silver, then gold, then light | `parts.py` |
| Transformers | outline | more turns; copper, then gold, then light | `tiers.py` |
| Power units, and the drills, chainsaws and wrenches with one | outline | colour of the body and the battery | `tools.py` |
| Hatches and covers | a sign in one colour, arrows for in or out | more slots, a wider tank, a number of amps | `hatches.py`, `tiers.py` |
| Upgrades of other mods | a sign in colour | a gold frame when it is Advanced | `SIGNS` in `storage.py` |

The robot arm, emitter and sensor get more pieces with every tier. The user likes those three that way; do not copy it to others.

## Colours that already mean something
- Orange is items, blue is fluids, yellow is energy. An arrow, or a disc and a ring, shows the way: out or in.
- That is for signs. On machine parts the detail shows the tier instead: the arrow of a conveyor is copper, gold or light, not the orange of items.
- A green lamp is running, a grey one idle.
- Stuck (`STUCK`): amber for no power or steam, red-orange for no room, pale blue for paused, green for a generator whose power nobody takes.
- Copper, then gold at LuV, then light from ZPM: the detail that shows the tier.
- A brown drop is not washed yet, a blue drop is washed. A sign that must be seen in a full slot sits in the top right corner: the amount covers the bottom.
- A patch in another colour on an ore is the crust the real one gets (rust, verdigris...): less of it at every step, none on what is finished, and none on an ore that has none in real life. A line, bands or specks are what the real ore sits in or is mixed with (quartz in gold, pyrite in lapis), and get less the same way.
- Take the numbers from the code (`basics.py`, `tiers.py`, `machines.py`), and never use one of these colours for something else.

## A new component
- Parts, circuits, electronics and materials are 80 x 80, in units of which 32 make a picture; other items are 32 x 32.
- A solid thing that lies or stands at an angle, as GregTech's do, and fills its slot. No flat sign seen from the front, and nothing thin.
- One big surface for the tier, the rest grey or dark, and copper in one or two places, which gets wider.
- A clean tone for each side, a thin light edge, light from the upper left and a dark outline.
- A streak of light (`glare`) is for items only. A block that also stands in the world has it on its icon at most: there shaders make the shine.
- Part of a series: first write down what each machine in it does. Every step must show where it comes from.

## A new machine
- One function in `insides.py`, named as the machine: what goes in, one clear action, what comes out. Two or three things in the room, not more.
- `room(tint)` comes first, everything stays inside the opening (14 to 49 across, 12 to 45 down), and what moves is back where it was after `N` pictures.
- At rest (`REST`) there is no fire, no sparks, bubbles or beams, and what was hot is dull.
- `icon` is its picture in the inventory, which stands still: pick the moment that shows what it does.
- Its folder goes in `FRONTS` in `machines.py` (`NEW` when GregTech has no picture of it), and a single machine needs the colour of the glass in its sides in `PANE`. The box, roof, window frame and stuck signs come by themselves.
- Never put the tier in the window: the same one goes on the box of every tier.

## A new multiblock
- The controller shows the inside of the small machine that does the same job, or one of its own (`FRONTS`, `MULTIS`).
- Its casing gets a tier (`SOLID`) and two metals, one for the edge and one for the inside (`PAIRS`; `STRONG` when it has one strong colour).
- Assembled it is one machine, with one heavy edge around all of it. Loose casings look loose.
- What does something shows a painted inside: gears, pipes, fire. Walls stay calm.

## Before showing it
1. Make a picture and look at it, large, beside GregTech's own and a photo. The code alone does not tell how it looks. Name what is missing or off, and fix that first.
2. At the size of a slot, and in grey: can you still say what it is?
3. All tiers in a row: can you tell each from the one beside it?
4. In a chest among its neighbours: is it taken for something else?
5. Cover each detail in turn. If nothing is lost, leave it out.

Then show about three versions beside GregTech's own, at the same size, on all tiers, with Gregsheet's tier labels. What the user picks and turns down goes in `pack.md`; a new rule goes here.

## What went wrong before
| Mistake | What the user said | So |
|---|---|---|
| Invented shapes | "the pump is still weird" | GregTech's shape or a photo |
| A detail in every spot | they want "space designed for nothing" | one or two details |
| Growing with the tier | "grow sucks" | the same size, better metal |
| Another build for every tier | "too risky and weird" | one build |
| Flat signs seen from the front | a downgrade from GregTech | solid things at an angle |
| Soft light | "too pretty" | clean tones, clear edges |
| Not knowing the real thing | "do you know what you are drawing?" | look it up first |
| One colour for a whole casing | a downgrade from GregTech | two metals |
| A step that makes no sense | "how does it become 1 stone?" | ask what the machine does |
