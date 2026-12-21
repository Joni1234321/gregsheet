---
parent: gtnh
position: 4
---

# Logistics

## Moving It Faster

| Stage | Do this | Why |
| --- | --- | --- |
| {#C08A4A Steam} | :minecraft:hopper: Hopper under a machine | Nothing else pulls items out yet. GregTech pipes only take what is pushed into them. |
| :lv: | :gtceu:iron_screwdriver: Screwdriver on the machine's front or output side | Without it that side takes no input, not even from a Conveyor or Pump on it. |
| | :gtceu:lv_output_bus: Output bus right against the next machine's input bus | Output buses and hatches empty themselves at once: good for Large Chemical Reactors in a row. |
| :mv: | :gtceu:mv_conveyor_module: Conveyor or :gtceu:mv_electric_pump: Pump pushing into an :pipez:item_pipe: Ender IO conduit | A conduit limits what it pulls far more than what is pushed into it, and the two add up. An Ender Fluid Conduit pulls 200 L/t but moves 800. |
| :ev: | :ae2:interface: ME Interface where a machine pushes out by itself | An :ae2:import_bus: Import Bus only counts its own pulling; an Interface takes all that is pushed. |
| | :ae2:storage_bus: Storage Bus instead of Import and Export Buses | The network reads and writes without a limit. Write-only on an input bus, read-only on an output bus. |
| | :gtceu:me_stocking_input_bus: Stocking Input Bus | It pulls without a limit. The Hatch for fluids comes at :uv:. |

**Room to never stop:** an input buffer holds at least 1 full run of the machine, an output buffer 2. More if deliveries come in bursts, as from an ME Interface.

**A subnet for one line** needs up to 6 Storage Buses: what the main network reads from it, what it reads from the main network and what it writes back, each for items and for fluids. Set the filter on every one; a bus without one breaks the network later.

## Voiding

{red All} destroys everything it gets, {green overflow} only what no longer fits.

| Stage | With | Of | Destroys | |
| --- | --- | --- | --- | --- |
| {#C08A4A Steam} | :trashcans:item_trash_can: Trash Can, Void Chest | Items | {red All} | |
| | :functionalstorage:void_upgrade: Void Upgrade (JABBA barrel) | Items | {green Overflow} | Cheaper than the one for drawers |
| :lv: | :trashcans:liquid_trash_can: Trash Can (Fluid) | Fluids | {red All} | The first way to get rid of Creosote |
| | :gtceu:lv_output_bus: Void Bus, :gtceu:lv_output_hatch: Void Hatch | Both | {red All} | On a multiblock, for the outputs set in its filter |
| | :gtceu:advanced_fluid_voiding_cover: Overflow Valve, :lv: to :iv: | Fluids | {green Overflow} | A cover: destroys what is over the amount you set |
| | :gtceu:electric_blast_furnace: The multiblock's own voiding button | Both | {green Overflow} | |
| :mv: | :gtceu:mv_super_chest: Super and :gtceu:iv_quantum_chest: Quantum Chests | Items | {green Overflow} | Turned on with a screwdriver |
| | :gtceu:mv_super_tank: Super and :gtceu:iv_quantum_tank: Quantum Tanks | Fluids | {red All} or {green overflow} | |
| | :functionalstorage:void_upgrade: Void Upgrade (Storage Drawers) | Items | {green Overflow} | |
| :ev: | :ae2:item_storage_cell_1k: :ae2:fluid_storage_cell_1k: ME Void Storage Cells | Both | {red All} | One for items, one for fluids. Set the filter before it goes in. |
| | :ae2:void_card: Overflow Destruction Card | Both | {green Overflow} | In an ME cell |

## Filtering

| Stage | With | Of | |
| --- | --- | --- | --- |
| {grey Stone} | :minecraft:barrel: JABBA barrel | Items | Shift + right-click locks it to its item |
| {#C08A4A Steam} | :functionalstorage:oak_1: Storage Drawers | Items | Locked with the :functionalstorage:configuration_tool: Drawer Key, which needs steel |
| :lv: | :gtceu:lv_macerator: Machine, shift + screwdriver | Items | Takes only what one of its recipes uses |
| | :gtceu:lv_input_bus: :gtceu:lv_input_hatch: Input bus or hatch, screwdriver | Both | The same for a multiblock |
| | :gtceu:lv_macerator: Machine, shift + soldering iron | Items | Whether one item may fill several slots |
| | :gtceu:lv_input_bus: Input bus, shift + screwdriver | Items | The same for a multiblock |
| | :gtceu:lv_conveyor_module: Conveyor Filter cover | Items | Pulls and pushes too |
| | :laserio:laser_node: Translocator | Items | 9 filter slots. A diamond nugget makes it keep an amount, glowstone makes it faster. |
| | :gtceu:item_filter: Item Filter | Items | 9 items, and sends them in set amounts |
| | :gtceu:lv_robot_arm: Regulator | Items | 9 items, set amounts, each to a slot you choose |
| | :gtceu:item_tag_filter: Type Filter | Items | By kind: hot ingots, impure dusts, centrifuged ores |
| | :gtceu:item_smart_filter: Recipe Filter | Items | What a chosen machine can process |
| :mv: | :gtceu:fluid_filter: Fluid Filter cover | Fluids | The first for fluids. Does not pull or push. |
| | :laserio:filter_basic: Ender IO item filters | Items | In an Item Conduit. The better ones also tell NBT and damage values apart. |
| :hv: | :pipez:fluid_pipe: Ender Fluid Conduit | Fluids | Filters several fluids by itself |
| :ev: | :ae2:interface: Interfaces, :ae2:import_bus: buses and :ae2:item_storage_cell_1k: cells of AE2 | Both | |
| :iv: | :laserio:filter_tag: Ore Dictionary Filter Card | Both | By a pattern of names |

## Which Goes First

| Stage | With | |
| --- | --- | --- |
| {grey Stone} | :gtceu:brass_normal_item_pipe: GregTech item pipe | Always fills the nearest first |
| :mv: | :pipez:item_pipe: Item Conduit | Its priority counts before its round robin |
| :ev: | :ae2:storage_bus: Storage Bus, :ae2:drive: ME Drive, :ae2:chest: ME Chest | {yellow Writes to the highest priority first, but reads from the lowest first} |

Use it to spend byproducts before fresh material: Hydrochloric Acid and Ammonia in the platinum line, or Biocells that go back to the Bacterial Vat before anything else gets them.

## Sending Set Amounts

For the Dissolution Tank, Grade 3 water and the Eye of Harmony, and to collect enough for one full run of a machine with many parallels.

| Stage | With | |
| --- | --- | --- |
| :lv: | :gtceu:item_filter: Item Filter, :gtceu:lv_robot_arm: Regulator | Items, in batches |
| | :gtceu:lv_fluid_regulator: Fluid Regulator, :lv: to :uxv: | On a :gtceu:mv_super_tank: Super Tank with a :gtceu:fluid_detector_cover: Fluid Detector and a :gtceu:machine_controller_cover: Machine Controller cover, joined by Red Alloy wire |
| | :gtceu:fluid_cell: Volumetric Flask | Up to 1,000 L, carried back and forth |
| :mv: | :gtceu:steel_fluid_cell: Large Volumetric Flask | Up to 16,000 L |
| :ev: | :ae2:interface: ME Interface with a pattern | Sends exactly the pattern. Turn on blocking mode; an Advanced Blocking Card if that is not enough. |
| | Two :ae2:io_port: ME IO Ports | Pass a cell to and fro whose size was limited in the Cell Workbench |
| :iv: | :gtceu:tungsten_steel_fluid_cell: Gigantic Volumetric Flask | Up to 256,000 L |
| :uiv: | :minecraft:glass_bottle: Klein Bottle | Up to 2,147,483,647 L |

## Splitting by Ratio

For lines that copy their own product (Nether Stars, Crystal Chips, Ce:LuAG, phonon medium), and to feed several machines of one kind evenly.

| Stage | With | |
| --- | --- | --- |
| :lv: | Item Distributor | Any ratio, set per side with a screwdriver. {yellow Set 18 and 126 instead of 1 and 7: the same ratio, 18 times faster.} |
| :mv: | :pipez:item_pipe: Item Conduit, round robin | Even only |
| :hv: | :laserio:laser_connector: Transfer Node with a round robin upgrade | Even only. When it runs dry it starts over, so the far end can get nothing. |
| :ev: | :ae2:fluid_p2p_tunnel: Fluid P2P Tunnel | Even, from one input. Several outputs to one place make a ratio. Item tunnels do not split evenly. |
| | :ae2:interface: ME Interface with a pattern | Any ratio |

Timing and choices, as in water from Grade 5 up, the Black Hole Containment Field and the Antimatter Sequencer, need redstone (Project Red), OpenComputers or Steve's Factory Manager.

{grey From the} [Logistics page of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E7%89%A9%E6%B5%81%E7%B3%BB%E7%BB%9F) {grey (for GTNH 2.8.0), read in December 2026, translated and shortened. Shared under} [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}
