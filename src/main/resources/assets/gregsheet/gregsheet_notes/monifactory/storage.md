---
parent: monifactory
position: 7
---

# Storage and Transport

## Per Tier

chart:
|  | :lv: | :mv: | :hv: | :ev: | :iv: | :luv: | :zpm: | :uv: | :uhv: | :uev: |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Conveyor | :gtceu:lv_conveyor_module: 8/s | :gtceu:mv_conveyor_module: 32/s | :gtceu:hv_conveyor_module: 128/s | :gtceu:ev_conveyor_module: 512/s | :gtceu:iv_conveyor_module: 2,048/s | :gtceu:luv_conveyor_module: 8,192/s | :gtceu:zpm_conveyor_module: 8,192/s | :gtceu:uv_conveyor_module: 8,192/s | :gtceu:uhv_conveyor_module: 8,192/s | :gtceu:uev_conveyor_module: 8,192/s |
| Robot Arm | :gtceu:lv_robot_arm: 8/s | :gtceu:mv_robot_arm: 32/s | :gtceu:hv_robot_arm: 128/s | :gtceu:ev_robot_arm: 512/s | :gtceu:iv_robot_arm: 2,048/s | :gtceu:luv_robot_arm: 8,192/s | :gtceu:zpm_robot_arm: 8,192/s | :gtceu:uv_robot_arm: 8,192/s | :gtceu:uhv_robot_arm: 8,192/s | :gtceu:uev_robot_arm: 8,192/s |
| Pump | :gtceu:lv_electric_pump: 1.28 B/s | :gtceu:mv_electric_pump: 5.12 B/s | :gtceu:hv_electric_pump: 20.5 B/s | :gtceu:ev_electric_pump: 81.9 B/s | :gtceu:iv_electric_pump: 328 B/s | :gtceu:luv_electric_pump: 1,311 B/s | :gtceu:zpm_electric_pump: 1,311 B/s | :gtceu:uv_electric_pump: 1,311 B/s | :gtceu:uhv_electric_pump: 1,311 B/s | :gtceu:uev_electric_pump: 1,311 B/s |
| Regulator | :gtceu:lv_fluid_regulator: 1.28 B/s | :gtceu:mv_fluid_regulator: 5.12 B/s | :gtceu:hv_fluid_regulator: 20.5 B/s | :gtceu:ev_fluid_regulator: 81.9 B/s | :gtceu:iv_fluid_regulator: 328 B/s | :gtceu:luv_fluid_regulator: 1,311 B/s | :gtceu:zpm_fluid_regulator: 1,311 B/s | :gtceu:uv_fluid_regulator: 1,311 B/s | :gtceu:uhv_fluid_regulator: 1,311 B/s | :gtceu:uev_fluid_regulator: 1,311 B/s |
| Chest, items | :gtceu:lv_super_chest: 4M | :gtceu:mv_super_chest: 8M | :gtceu:hv_super_chest: 16M | :gtceu:ev_super_chest: 32M | :gtceu:iv_quantum_chest: 64M | :gtceu:luv_quantum_chest: 128M | :gtceu:zpm_quantum_chest: 256M | :gtceu:uv_quantum_chest: 512M | :gtceu:uhv_quantum_chest: 1 billion | :gtceu:uev_quantum_chest: 2 billion |
| Tank, buckets | :gtceu:lv_super_tank: 4k | :gtceu:mv_super_tank: 8k | :gtceu:hv_super_tank: 16k | :gtceu:ev_super_tank: 32k | :gtceu:iv_quantum_tank: 64k | :gtceu:luv_quantum_tank: 128k | :gtceu:zpm_quantum_tank: 256k | :gtceu:uv_quantum_tank: 512k | :gtceu:uhv_quantum_tank: 1.02M | :gtceu:uev_quantum_tank: 2.05M |

Conveyors and pumps stop getting faster at :luv:. One :lv: Super Chest holds about twice what a full 256k cell does. Steam machines never push their products out, but the Coke Oven Hatch does.

## Crates and Drums

chart:
|  | Wood | Bronze | Steel | Aluminium | Stainless | Titanium | Tungstensteel |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Crate | :gtceu:wood_crate: 27 slots | :gtceu:bronze_crate: 54 slots | :gtceu:steel_crate: 72 slots | :gtceu:aluminium_crate: 90 slots | :gtceu:stainless_steel_crate: 108 slots | :gtceu:titanium_crate: 126 slots | :gtceu:tungsten_steel_crate: 144 slots |
| Drum | :gtceu:wood_drum: 16 B | :gtceu:bronze_drum: 32 B | :gtceu:steel_drum: 64 B | :gtceu:aluminium_drum: 128 B | :gtceu:stainless_steel_drum: 256 B | :gtceu:titanium_drum: 512 B | :gtceu:tungsten_steel_drum: 1,024 B |

## Pipez

chart:
|  | None | Basic | Improved | Advanced | Ultimate |
| --- | --- | --- | --- | --- | --- |
| Upgrade |  | :pipez:basic_upgrade: | :pipez:improved_upgrade: | :pipez:advanced_upgrade: | :pipez:ultimate_upgrade: |
| Item Pipe | 16/s | 32/s | 64/s | 128/s | 256/s |
| Fluid Pipe | 1 B/s | 2 B/s | 5 B/s | 10 B/s | 20 B/s |

A small, early GregTech item pipe already moves 64/s, but it needs a conveyor to pull.

## Far Apart

| | Reach | Moves | Catch |
| --- | --- | --- | --- |
| :laserio:laser_node: LaserIO | 10 blocks between nodes | items, fluids, power, redstone | faster with Overclockers |
| :gtceu:ender_item_link_cover: Ender Item Link | anywhere, other dimensions too | 160/s | one item per channel |
| :gtceu:ender_fluid_link_cover: Ender Fluid Link | anywhere, other dimensions too | 160 B/s | one fluid per channel |
| :gtceu:hv_item_passthrough_hatch: Passthrough Hatch | through a wall | items or fluids | the way into a Cleanroom |
