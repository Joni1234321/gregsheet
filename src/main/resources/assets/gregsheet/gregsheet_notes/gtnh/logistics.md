---
parent: gtnh
position: 4
---

# Logistics

## Moving It Faster

| Stage | Do this | Why |
| --- | --- | --- |
| {#C08A4A Steam} | :minecraft:hopper: Hopper under a machine | Nothing else pulls items out yet. GregTech pipes only take what is pushed into them. |
| :lv: | Screwdriver on the machine's front or output side | Without it that side takes no input, not even from a Conveyor or Pump on it. |
| | Output bus right against the next machine's input bus | Output buses and hatches empty themselves at once: good for Large Chemical Reactors in a row. |
| :mv: | Conveyor or Pump pushing into an Ender IO conduit | A conduit limits what it pulls far more than what is pushed into it, and the two add up. An Ender Fluid Conduit pulls 200 L/t but moves 800. |
| :ev: | :ae2:interface: ME Interface where a machine pushes out by itself | An :ae2:import_bus: Import Bus only counts its own pulling; an Interface takes all that is pushed. |
| | :ae2:storage_bus: Storage Bus instead of Import and Export Buses | The network reads and writes without a limit. Write-only on an input bus, read-only on an output bus. |
| | :gtceu:me_stocking_input_bus: Stocking Input Bus | It pulls without a limit. The Hatch for fluids comes at :uv:. |

**Room to never stop:** an input buffer holds at least 1 full run of the machine, an output buffer 2. More if deliveries come in bursts, as from an ME Interface.

**A subnet for one line** needs up to 6 Storage Buses: what the main network reads from it, what it reads from the main network and what it writes back, each for items and for fluids. Set the filter on every one; a bus without one breaks the network later.

## Voiding

{red All} destroys everything it gets, {green overflow} only what no longer fits.

| Stage | With | Of | Destroys | |
| --- | --- | --- | --- | --- |
| {#C08A4A Steam} | Trash Can, Void Chest | Items | {red All} | |
| | Void Upgrade (JABBA barrel) | Items | {green Overflow} | Cheaper than the one for drawers |
| :lv: | Trash Can (Fluid) | Fluids | {red All} | The first way to get rid of Creosote |
| | Void Bus, Void Hatch | Both | {red All} | On a multiblock, for the outputs set in its filter |
| | Overflow Valve, :lv: to :iv: | Fluids | {green Overflow} | A cover: destroys what is over the amount you set |
| | The multiblock's own voiding button | Both | {green Overflow} | |
| :mv: | Super and Quantum Chests | Items | {green Overflow} | Turned on with a screwdriver |
| | Super and Quantum Tanks | Fluids | {red All} or {green overflow} | |
| | Void Upgrade (Storage Drawers) | Items | {green Overflow} | |
| :ev: | ME Void Storage Cells | Both | {red All} | One for items, one for fluids. Set the filter before it goes in. |
| | Overflow Destruction Card | Both | {green Overflow} | In an ME cell |

## Filtering

| Stage | With | Of | |
| --- | --- | --- | --- |
| {grey Stone} | JABBA barrel | Items | Shift + right-click locks it to its item |
| {#C08A4A Steam} | Storage Drawers | Items | Locked with the Drawer Key, which needs steel |
| :lv: | Machine, shift + screwdriver | Items | Takes only what one of its recipes uses |
| | Input bus or hatch, screwdriver | Both | The same for a multiblock |
| | Machine, shift + soldering iron | Items | Whether one item may fill several slots |
| | Input bus, shift + screwdriver | Items | The same for a multiblock |
| | Conveyor Filter cover | Items | Pulls and pushes too |
| | Translocator | Items | 9 filter slots. A diamond nugget makes it keep an amount, glowstone makes it faster. |
| | Item Filter | Items | 9 items, and sends them in set amounts |
| | Regulator | Items | 9 items, set amounts, each to a slot you choose |
| | Type Filter | Items | By kind: hot ingots, impure dusts, centrifuged ores |
| | Recipe Filter | Items | What a chosen machine can process |
| :mv: | :gtceu:fluid_filter: Fluid Filter cover | Fluids | The first for fluids. Does not pull or push. |
| | Ender IO item filters | Items | In an Item Conduit. The better ones also tell NBT and damage values apart. |
| :hv: | Ender Fluid Conduit | Fluids | Filters several fluids by itself |
| :ev: | Interfaces, buses and cells of AE2 | Both | |
| :iv: | Ore Dictionary Filter Card | Both | By a pattern of names |

## Which Goes First

| Stage | With | |
| --- | --- | --- |
| {grey Stone} | GregTech item pipe | Always fills the nearest first |
| :mv: | Item Conduit | Its priority counts before its round robin |
| :ev: | :ae2:storage_bus: Storage Bus, :ae2:drive: ME Drive, ME Chest | {yellow Writes to the highest priority first, but reads from the lowest first} |

Use it to spend byproducts before fresh material: Hydrochloric Acid and Ammonia in the platinum line, or Biocells that go back to the Bacterial Vat before anything else gets them.

## Sending Set Amounts

For the Dissolution Tank, Grade 3 water and the Eye of Harmony, and to collect enough for one full run of a machine with many parallels.

| Stage | With | |
| --- | --- | --- |
| :lv: | Item Filter, Regulator | Items, in batches |
| | Fluid Regulator, :lv: to :uxv: | On a Super Tank with a Fluid Detector and a Machine Controller cover, joined by Red Alloy wire |
| | Volumetric Flask | Up to 1,000 L, carried back and forth |
| :mv: | Large Volumetric Flask | Up to 16,000 L |
| :ev: | :ae2:interface: ME Interface with a pattern | Sends exactly the pattern. Turn on blocking mode; an Advanced Blocking Card if that is not enough. |
| | Two :ae2:io_port: ME IO Ports | Pass a cell to and fro whose size was limited in the Cell Workbench |
| :iv: | Gigantic Volumetric Flask | Up to 256,000 L |
| :uiv: | Klein Bottle | Up to 2,147,483,647 L |

## Splitting by Ratio

For lines that copy their own product (Nether Stars, Crystal Chips, Ce:LuAG, phonon medium), and to feed several machines of one kind evenly.

| Stage | With | |
| --- | --- | --- |
| :lv: | Item Distributor | Any ratio, set per side with a screwdriver. {yellow Set 18 and 126 instead of 1 and 7: the same ratio, 18 times faster.} |
| :mv: | Item Conduit, round robin | Even only |
| :hv: | Transfer Node with a round robin upgrade | Even only. When it runs dry it starts over, so the far end can get nothing. |
| :ev: | :ae2:fluid_p2p_tunnel: Fluid P2P Tunnel | Even, from one input. Several outputs to one place make a ratio. Item tunnels do not split evenly. |
| | :ae2:interface: ME Interface with a pattern | Any ratio |

Timing and choices, as in water from Grade 5 up, the Black Hole Containment Field and the Antimatter Sequencer, need redstone (Project Red), OpenComputers or Steve's Factory Manager.

{grey From the} [Logistics page of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E7%89%A9%E6%B5%81%E7%B3%BB%E7%BB%9F) {grey (for GTNH 2.8.0), read in December 2026, translated and shortened. Shared under} [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}
