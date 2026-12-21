---
parent: gtnh
position: 4
---

# Transport

## How Fast

| Stage | With | Of | Speed |
| --- | --- | --- | --- |
| {grey Stone} | :minecraft:hopper: Hopper | Items | 2.5/s |
| | Faucet (Tinkers' Construct) | Fluids | 144 L/s, at a right-click or redstone pulse. The only thing that pulls fluids out before :lv:. |
| :lv: | Output bus | Items | {green Everything in it, every 8 ticks} |
| | Output hatch | Fluids | {green Everything in it, every tick} |
| | Conveyor Filter cover | Items | {green 64 stacks per tick}, for :lv: parts. Low Conveyors wait long between two moves. |
| :mv: | Translocators, in pairs | Both | Fast for :mv: once they have glowstone |
| | Ender IO Item Conduit | Items | No limit on what is pushed in. Upgrades raise what it pulls and pushes. |
| :ev: | :ae2:import_bus: ME Import and Export Bus | Items | 4/s, with 4 Acceleration Cards 384/s |
| | ME Fluid Import and Export Bus | Fluids | 200 L/t, with 4 Acceleration Cards 19,200 L/t, with 4 Super Acceleration Cards 9,830,400 L/t |
| | :ae2:storage_bus: Storage Bus, or a crafting order | Both | {green No limit} |
| :luv: | Ender Fluid Link cover | Fluids | About 8,000 L/t, to any dimension |

## Sides of Machines

| Stage | Machine | In | Out |
| --- | --- | --- | --- |
| {grey Stone} | Coke Oven Hatch | Pulls | Pushes. A screwdriver switches it. |
| | Water Tank (Railcraft) | Any side | Pushes from a valve at the bottom only |
| {#C08A4A Steam} | Bricked Blast Furnace | Yes | {red Never, not even with a Hopper} |
| | Boiler | Not the steam side | Pushes steam from the steam side |
| | Boiler (Railcraft) | Firebox, which pulls fuel from a container beside it | Pushes steam once it is more than half full |
| | Steam machine | Not the front or the vent | The same sides, never pushes |
| | Input bus | {yellow Front only} | Front only |
| :lv: | Electric machine | Not the front or the output side | Pushes from the output side |
| | Input hatch | Fluids on any side, cells on the front | The same |
| | Output bus | | Pushes from the front |
| | Output hatch | | Fluids from any side, but {yellow pushes only from the front} |
| :mv: | Ender IO machine | As you set it | As you set it |
| :uiv: | Antimatter Hatch | Not the front, until a screwdriver allows it | Pushes from the front |

A soft mallet or a Machine Controller cover stops an output bus or hatch from pushing.

## Buses and Hatches on the ME Network

| Stage | Hatch | |
| --- | --- | --- |
| :ev: | :gtceu:me_stocking_input_bus: Stocking Input Bus | Items, with no limit |
| | Output Bus and Output Hatch (ME) | Write to the network at once. An ME cell inside makes room for more. |
| :iv: | Linked Input Bus | 18 slots, shared by all on the same channel, without wires |
| :luv: | Advanced Stocking Input Bus | Finds its items by itself |
| | Crafting Input Bus | Takes patterns, items only |
| :uv: | :gtceu:me_stocking_input_hatch: Stocking Input Hatch | The same for fluids |
| :uhv: | Advanced Stocking Input Hatch | Finds its fluids by itself |
| :uev: | Crafting Input Buffer | Takes patterns with fluids too |
| :uiv: | Crafting Input Proxy | Copies a Crafting Input Bus or Buffer, with no wire or power |

## Covers

{yellow A cover does nothing on a side that takes no input or gives no output.}

| Stage | Cover | |
| --- | --- | --- |
| :lv: | Conveyor, :lv: to :uev: | |
| | Robot Arm, :lv: to :iv: | Picks the slots |
| | Pump, :lv: to :uev: | On an output hatch it adds to the hatch's own pushing |
| | Fluid Regulator, :lv: to :uxv: | Set the amount and how often. On an output hatch it replaces the hatch's own pushing. |
| | Steam Valve, :lv: to :iv: | Steam only |
| :mv: | Shutter, :gtceu:fluid_filter: Fluid Filter | Close or filter a side, move nothing |

## Pipes, Conduits and ME

| Stage | With | |
| --- | --- | --- |
| {grey Stone} | Item pipe | Never pulls, holds a little |
| | Fluid pipe | Never pulls, and a second fluid blocks it. Shift + right-click on a joint makes it one-way. |
| :mv: | Fluid Conduit | No filter, no upgrades, slowed by thick fluids and height |
| :hv: | Ender Fluid Conduit | Several fluids, filters, upgrades |
| :ev: | :ae2:interface: ME Interface | Pipes can take out what is set in it |
| | :ae2:fluid_p2p_tunnel: Fluid P2P Tunnel | Splits evenly until an output is nearly full |

## Without Wires

| Stage | With | Of | Dimensions | |
| --- | --- | --- | --- | --- |
| :mv: | Transvector Interface | Both | {red Same} | Stands in for a block nearby |
| :hv: | Magic Mirrors | Items | {green Any} | Items dropped into one fall out of the other |
| :ev: | Wireless Connector | ME network | {red Same} | |
| | Quantum Ring | ME network | {green Any} | Big, and needs power |
| | Dimensional Transceiver | Both, and power | {green Any} | Named channels, the easiest to keep track of. Needs power. |
| :iv: | Remote Interface | Both | {green Any} | Small, stands in for a block anywhere |
| | Ender Chest, Ender Tank | Items, fluids | {green Any} | By colour, no power. {yellow A tank also pulls from and pushes into its neighbours.} |
| :luv: | Ender Fluid Link cover | Fluids | {green Any} | The smallest and simplest |

## Blocks and Dropped Items

| Stage | Break | Place | Collect | Drop |
| --- | --- | --- | --- | --- |
| {grey Stone} | | | :minecraft:hopper: Hopper | :minecraft:dropper: Dropper, Open Crate (Botania) |
| :lv: | Block Breaker (Project Red, OpenBlocks) | Deployer (Project Red), which also uses buckets; Block Placer (OpenBlocks) | Vacuum Hopper | Item Dropper (OpenBlocks) |
| :mv: | | Filler (BuildCraft) | Ender Collector | |
| :hv: | | Builder (BuildCraft), from a blueprint | | |
| :ev: | Annihilation Plane, with Silk Touch too | Formation Plane | Annihilation Plane | Formation Plane |

Project Red's Block Breaker stops at mining level 2. For clicks: the Animation Tablet at :lv:, and at :hv: the Infusion Claw, which clicks an altar like a wand and uses vis.

## Moving Yourself

| Stage | With | Dimensions | |
| --- | --- | --- | --- |
| :mv: | Elevator | {red Same} | Straight up and down |
| :hv: | Travel Anchor | {red Same} | Look at another one and jump |
| | Staff of Traveling | {red Same} | Short hops, or from anchor to anchor |
| :ev: | Teleposer (Blood Magic) | {green Any} | {yellow The best of its stage.} Its target can be swapped by machines. |
| | Waystone and circle (Witchery) | {green Any} | Uses up a Waystone each time |
| | Infusion of Otherwhere (Witchery) | {green Any} | Back to a set point from anywhere, or to where you look in the same dimension |
| | Launch Controller | {green Any} | A rocket flight with a fixed target |
| | Spatial IO | {green Any} | You can get stuck in it |
| :zpm: | Telepad (Ender IO) | {green Any} | One way |
| :uv: | Relocator | {green Any} | Uses a lot of power: keep enough for the way back |
| :uhv: | Advanced Dislocator | {green Any} | Only uses Ender Pearls |
| :uxv: | Stargate | {green Any} | |

{grey From the} [Transport Methods page of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E7%89%A9%E6%B5%81%E6%96%B9%E5%BC%8F%E4%B8%80%E8%A7%88){grey , December 2026, translated and shortened. Shared under} [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}
