---
parent: manual
position: 9
---

# Writing Notes

Press **New Note** under the list. The buttons over the text put things in for you, and the page beside it shows how it will look. **Done**, Esc or Ctrl+S saves; so does closing Notes.

## Folders and Sections

**New Folder** makes a folder to keep notes in. Drag a note onto it, or right-click the note. A click folds it, a right-click renames or deletes it; its notes then go to My Notes.

Every heading in a note is a section. **On This Page**, under the list of pages, shows those of the open page: a click goes there.

## Text

| You type | It shows |
| --- | --- |
| `**bold**` | **bold** |
| `*italic*` | *italic* |
| `~~struck~~` | ~~struck~~ |
| `{orange colour}` | {red red}, {orange orange}, {yellow yellow}, {green green}, {blue blue}, {purple purple}, {grey grey} |
| `{#FF66CC any colour}` | {#FF66CC any colour} |
| `[a page](power)` | [a page](power) |
| `[a site](https://...)` | a link that opens in your browser |

## Symbols

A name between two colons is a picture. The **Symbol** button lists them and finds any item or fluid.

| You type | It shows |
| --- | --- |
| `:mv:` | :mv: :hv: :ev: and so on, your tier labels |
| `:benzene:` | :benzene: a fluid |
| `:gtceu:pyrolyse_oven:` | :gtceu:pyrolyse_oven: an item, by its full id |
| `:my_mark:` | your own picture `my_mark.png` |

For symbols of your own, put a PNG in the folder `gregsheet/notes` of the game. `![](my_mark.png)` on a line of its own shows it large.

## Lines

- `# Heading`, `## Smaller`, `### Smallest`
- `- point` makes a list, two spaces before it put it deeper
  - like this
- `1. step` makes a numbered list
- [ ] `- [ ] to do` makes a box to tick, with a click on the page
- `> quote` makes a box like this one:

> A quote, for the one thing to remember.

- `| a | b |` makes a table; the **Table** button writes one. `<br>` in a cell starts a new line, and `{green}` in front of a row's first cell colours the row, like on the [Wires](monifactory/wires) page
- In the line under a table's headings, `---:` sets a column's text to the right, and `===` draws a bar after its number, or from one number to the other in `10 to 60`. Rows that start with the same text, or with an empty cell, join up into a group:

| Where | Vein | How often | Height |
| --- | --- | === | === |
| Overworld | :gtceu:raw_goethite: Iron | 13% | -10 to 60 |
| Overworld | :minecraft:raw_copper: Copper | 24% | -40 to 10 |
| Nether | :gtceu:raw_sulfur: Sulfur | 17% | 10 to 30 |

- `---` draws a line across
- `filter: Stage, Kind` right above a table lets you narrow it down by those two columns, like the [Multiblocks](monifactory/multiblocks) page
- `pick: Where+, Item` does the same with buttons only, like the [Ore Veins](monifactory/veins) page: of a column with a `+` you can pick several, which leaves fewer of the others, and rows show once you pick one without
- `chart:` right above a table frames its items, in the colour of their text, like the [Circuits](monifactory/circuits) page
- `buttons:` right above a table makes its texts buttons, with `;` between two and the steps in brackets for the tooltip, like the [Production Lines](monifactory/lines) page

## Flowcharts

`flow:` right above a table joins its cells with arrows, every row a way from left to right. A `^` makes the box above reach down to that row, so ways split and meet. An empty cell lets the arrow pass, `<br>` starts a new line, and a box takes the colour of its text. The [Oil and Gas](monifactory/oil) page has a big one.

flow:
| :oil: Oil | :gtceu:distillation_tower: Distillation Tower | :light_fuel: Light Fuel | :gtceu:lv_mixer: Mixer | :diesel: {orange Diesel} |
| ^ | ^ | :heavy_fuel: Heavy Fuel | ^ | ^ |

`map:` right above a table draws boxes at fixed places, with arrows in every direction, like the [Flowcharts](gtnh/flowcharts/wood-and-plants) of GTNH. A row is a box: its place (`1,0` is one to the right, `0,1` one up), its text, the places its arrows go to with a space between, and a tooltip. A `*` in front of an arrow's place is the main way, a `?` one you can leave out, and `~0.3` behind it bends it.

map:
| 0,0 | {green :minecraft:spruce_log: Log} | *1,0 |
| 1,1 | {green :nitrogen: Nitrogen} | ?1,0 |
| 1,0 | {blue :gtceu:pyrolyse_oven: Pyrolyse Oven} | *2,0 1,-1 | 60 EU/t |
| 1,-1 | :minecraft:charcoal: Charcoal | 2,-1 |
| 2,-1 | {blue :gtceu:lv_extractor: Extractor} | 2,0 |
| 2,0 | {orange :wood_tar: Wood Tar} | |

## Graphs

`graph: line` right above a table draws its columns as lines, with the first column along the bottom:

graph: line
| Stage | {yellow Made} | {red Used} |
| --- | --- | --- |
| :lv: | 90 EU | 60 EU |
| :mv: | 300 EU | 380 EU |
| :hv: | 1200 EU | 700 EU |

`graph: grid` colours the cells that hold something: an `x` just fills one, other text is written in it. The [Stages](gtnh/stages) page has both.

graph: grid
| Fuel | :lv: | :mv: | :hv: |
| --- | --- | --- | --- |
| :benzene: Benzene | | x | x |
| :nitrobenzene: Nitrobenzene | | | best |

`graph: bars` draws a bar per row, as long as its number and in the colour of its text. [Power by Stage](power) has some. One more column adds to the bars, in its own colour: [Ore Processing](monifactory/ores).

graph: bars
| Fuel | EU/mB |
| --- | --- |
| :nitrobenzene: {green Nitrobenzene} | 3,200 |
| :diesel: {orange Diesel} | 480 |
| :benzene: {green Benzene} | 352 |

## Tools

A link to `open:ores`, `open:power` or `open:veins` opens that tool: [Ore Routes](open:ores:iron), [Power Options](open:power:hv:nitrobenzene), [Fluid Veins](open:veins). The ore, and the tier and fuel, can be left out. In a flowchart the whole box is the link.

## Outside the Game

Every note is a small text file in `gregsheet/notes`, and every folder a folder there. Change it in any text editor and the page here follows within a second.
