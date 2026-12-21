---
parent: monifactory
position: 2
---

# Oil and Gas

## What to Do When

flow:
| {grey Burn} | :lv: {yellow Steam}<br>:gtceu:bronze_large_boiler: Large Bronze Boiler and 12 :gtceu:lv_steam_turbine: Steam Turbines | :mv: {green Benzene}<br>in :gtceu:mv_gas_turbine: Gas Turbines, from Oilsands or logs | :hv: {green Nitrobenzene}<br>5 Benzene make 8, each worth 9 times more | :ev: {green Nitrobenzene}<br>in a :gtceu:gas_large_turbine: Large Gas Turbine | :iv: {green Wither-Doped Gas}<br>Nitrobenzene and LPG, 5 times the power | :luv: {purple Plasma}<br>from fusion, in a :gtceu:plasma_large_turbine: Large Plasma Turbine |
| {grey Oil} | Mine :oilsands_dust: Oilsands and keep it. Don't burn oil as it is. | Oilsands into :oil_heavy: Heavy Oil, Heavy Fuel, then Benzene | :gtceu:distillation_tower: Distillation Tower, and the :mv: rig on a Heavy Oil vein | The :hv: rig: 16 times as much. Gasoline from spare Naphtha | Plastics, and LPG for the gas | The :ev: rig, for plastics |

**No Oilsands yet?** Benzene from logs: :gtceu:pyrolyse_oven: Pyrolyse Oven, then an :mv: :gtceu:mv_distillery: Distillery. An :gtceu:lv_extractor: Extractor turns the Charcoal into :wood_tar: Wood Tar too, which more than doubles it.

**Diesel** is for the Light Fuel that is left over. At :hv:, Tetranitromethane makes it worth 3 times as much.

## What a Source Is Worth

| From | As :benzene: Benzene | As :nitrobenzene: Nitrobenzene |
| --- | --- | --- |
| 1 Log | 12,000 EU | 170,000 EU |
| 1 Log, with its Charcoal | 27,000 EU | 390,000 EU |
| 1 :oilsands_dust: Oilsands Dust, as Heavy Oil | {green 700,000 EU} | {green 10,000,000 EU} |
| :mv: rig, Heavy Oil vein of 150 mB/s | 2,600 EU/t | 38,000 EU/t |
| The same vein at its lowest, forever | 350 EU/t | 5,100 EU/t |

Without what the processing uses. An :lv: Centrifuge makes any oil from Oilsands Dust, by its circuit:

| Circuit | From 1 Oilsands Dust | Power |
| --- | --- | --- |
| 2 | 2,000 mB :oil_heavy: Heavy Oil | {green 1,460,000 EU} |
| 3 | 1,000 mB :oil: Oil | 850,000 EU |
| 1 | 1,000 mB :oil_medium: Raw Oil | 560,000 EU |
| 4 | 500 mB :oil_light: Light Oil | 215,000 EU |

## From Oil to Fuel

flow:
| :oil: Oil | :gtceu:distillation_tower: Distillation Tower :mv: | :gtceu:lv_chemical_reactor: Chemical Reactor :lv:<br>+ :hydrogen: Hydrogen | :light_fuel: Light Fuel | :gtceu:lv_mixer: Mixer :lv:<br>5 Light, 1 Heavy | :diesel: {orange Diesel}<br>480 EU/mB | :gtceu:hv_mixer: Mixer :hv:<br>+ :tetranitromethane: | :cetane_boosted_diesel: {orange Cetane-Boosted Diesel}<br>1,440 EU/mB |
| ^ | ^ | ^ | :heavy_fuel: Heavy Fuel | ^ | ^ | | |
| ^ | ^ | ^ | ^ | :gtceu:lv_distillery: Distillery :lv: | :benzene: {green Benzene}<br>352 EU/mB | :gtceu:hv_chemical_reactor: Chemical Reactor :hv:<br>+ :nitration_mixture: | :nitrobenzene: {green Nitrobenzene}<br>3,200 EU/mB |
| ^ | ^ | ^ | :naphtha: Naphtha | :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:<br>+ :refinery_gas: :methanol: :acetone:, then :toluene: | :gasoline: {orange Gasoline}<br>1,600 EU/mB | :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:<br>+ :octane: :nitrous_oxide: :toluene: :ethyl_tertbutyl_ether: | :high_octane_gasoline: {orange High Octane Gasoline}<br>3,200 EU/mB |
| ^ | ^ | ^ | ^ | :gtceu:cracker: Cracker :hv:<br>+ :steam: | :gtceu:distillation_tower: Distillation Tower | :ethylene: Ethylene for plastics | |
| ^ | ^ | ^ | :refinery_gas: Refinery Gas | :gtceu:lv_centrifuge: Centrifuge :lv: | :lpg: {green LPG}<br>320 EU/mB | | |
| :natural_gas: Natural Gas | | ^ | ^ | ^ | :methane: {green Methane}<br>112 EU/mB | | |

{orange Orange} burns in Combustion Generators, {green green} in Gas Turbines. The Distillation Tower is made of :hv: parts; until then an :mv: Distillery does its step, one output at a time.

## Veins

Rates for an :mv: rig, the number the Prospector shows. A vein is 8 by 8 chunks. [Fluid Veins](open:veins) works out one vein for every rig.

| Where | Vein | Full, mB/s | Lowest, mB/s |
| --- | --- | --- | --- |
| Overworld | :oil: Oil | 175 to 300 | 25 |
| | :oil_medium: Raw Oil | 200 to 300 | 25 |
| | :oil_light: Light Oil | 175 to 300 | 25 |
| | :oil_heavy: Heavy Oil | 100 to 200 | 20 |
| | :natural_gas: Natural Gas | 100 to 175 | 20 |
| Nether | :natural_gas: Natural Gas | 150 to 300 | 40 |
| Void | :oil: Oil, :oil_medium: Raw Oil | 200 to 250 | 20 |
| | :natural_gas: Natural Gas | 75 to 125 | 15 |
| Mars | :ethylene: Ethylene, burns as it is | 150 to 400 | 10 |
| Glacio | :oil_heavy: Heavy Oil | 200 to 250 | 40 |

## The Rigs

Only the first is made of parts of its own tier.

| Rig | Made of | Pumps | A 275 mB/s vein is at its lowest after |
| --- | --- | --- | --- |
| :gtceu:mv_fluid_drilling_rig: :mv: | :mv: parts, Vanadium Steel | 1× | about 1 day |
| :gtceu:hv_fluid_drilling_rig: :hv: | :ev: parts, Titanium | 16× | about 2 days |
| :gtceu:ev_fluid_drilling_rig: :ev: | :luv: parts, Tungstensteel | 64× | about 8 days |

Power from one tier above the rig's own gives 50% more.

## What Each Oil Gives

Per 1,000 mB, after taking the sulfur out. Power counts Diesel, the gas split in a Centrifuge and spare Heavy Fuel as Benzene, without what the processing uses.

| Oil | Heavy Fuel | Light Fuel | Naphtha | Gas | Power |
| --- | --- | --- | --- | --- | --- |
| :oil: Oil | 300 | 1,000 | 400 | 1,200 | {green 850 EU/mB} |
| :oil_heavy: Heavy Oil | 2,500 | 450 | 150 | 600 | 730 EU/mB |
| :oil_medium: Raw Oil | 150 | 750 | 1,200 | 600 | 560 EU/mB |
| :oil_light: Light Oil | 67 | 133 | 200 | 1,600 | 430 EU/mB |

**Heavy Oil** gives by far the most Benzene, so it is the one for Nitrobenzene. It needs :hv: power to distill.

## Natural Gas

Neither it nor Naphtha burns as it is in this pack.

| Refinery Gas in a | Gives | Power |
| --- | --- | --- |
| :gtceu:lv_centrifuge: Centrifuge, :lv: | half Methane, half LPG | {green 216 EU/mB} |
| :gtceu:distillation_tower: Distillation Tower, :mv: | mostly Methane, with ethane, propane, butane and some helium | 135 EU/mB |

The tower is only worth it for the helium.

## What to Burn

[Power Options](open:power) counts the generators and the fuel for the power you need.

| Combustion Generator | EU/mB | Gas Turbine | EU/mB |
| --- | --- | --- | --- |
| Light Oil, Raw Oil | 5, 7.5 | :methane: Methane | 112 |
| :diesel: Diesel | 480 | :lpg: LPG | 320 |
| :cetane_boosted_diesel: Cetane-Boosted Diesel | 1,440 | :benzene: Benzene | 352 |
| :gasoline: Gasoline | 1,600 | :nitrobenzene: **Nitrobenzene** | 3,200 |
| :high_octane_gasoline: High Octane Gasoline | 3,200 | :wither_gas: Wither-Doped Gas | 16,384 |
| :jean_gasoline: JEAN Gasoline | 20,480 | | |
