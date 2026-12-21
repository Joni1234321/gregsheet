---
parent: monifactory
position: 2
---

# Oil and Gas

## From Oil to Fuel

flow:
| :oil: Oil | :gtceu:distillation_tower: Distillation Tower :mv: | :gtceu:lv_chemical_reactor: Chemical Reactor :lv:<br>+ :hydrogen: Hydrogen | :light_fuel: Light Fuel | :gtceu:lv_mixer: Mixer :lv:<br>5 Light, 1 Heavy | :diesel: {orange Diesel}<br>480 EU/mB | :gtceu:hv_mixer: Mixer :hv:<br>+ :tetranitromethane: | :cetane_boosted_diesel: {orange Cetane-Boosted Diesel}<br>1,440 EU/mB |
| ^ | ^ | ^ | :heavy_fuel: Heavy Fuel | ^ | ^ | | |
| ^ | ^ | ^ | ^ | :gtceu:lv_distillery: Distillery :lv: | :benzene: {green Benzene}<br>352 EU/mB | :gtceu:hv_chemical_reactor: Chemical Reactor :hv:<br>+ :nitration_mixture: | :nitrobenzene: {green Nitrobenzene}<br>3,200 EU/mB |
| ^ | ^ | ^ | :naphtha: Naphtha | :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:<br>+ :refinery_gas: :methanol: :acetone:, then :toluene: | :gasoline: {orange Gasoline}<br>1,600 EU/mB | :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:<br>+ :octane: :nitrous_oxide: :toluene: :ethyl_tertbutyl_ether: | :high_octane_gasoline: {orange High Octane Gasoline}<br>3,200 EU/mB |
| ^ | ^ | ^ | ^ | :gtceu:cracker: Cracker :hv:<br>+ :steam: | :gtceu:distillation_tower: Distillation Tower | :ethylene: Ethylene for plastics | |
| ^ | ^ | ^ | :refinery_gas: Refinery Gas | :gtceu:lv_centrifuge: Centrifuge :lv: | :lpg: {green LPG}<br>320 EU/mB | | |
| :natural_gas: Natural Gas | | ^ | ^ | ^ | :methane: {green Methane}<br>112 EU/mB | | |

{orange Orange} burns in Combustion Generators, {green green} in Gas Turbines.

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

| Rig | Pumps | A 275 mB/s vein is at its lowest after |
| --- | --- | --- |
| :gtceu:mv_fluid_drilling_rig: :mv: | 1× | about 1 day |
| :gtceu:hv_fluid_drilling_rig: :hv: | 16× | about 2 days |
| :gtceu:ev_fluid_drilling_rig: :ev: | 64× | about 8 days |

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

| Combustion Generator | EU/mB | Gas Turbine | EU/mB |
| --- | --- | --- | --- |
| Light Oil, Raw Oil | 5, 7.5 | :methane: Methane | 112 |
| :diesel: Diesel | 480 | :lpg: LPG | 320 |
| :cetane_boosted_diesel: Cetane-Boosted Diesel | 1,440 | :benzene: Benzene | 352 |
| :gasoline: Gasoline | 1,600 | :nitrobenzene: **Nitrobenzene** | 3,200 |
| :high_octane_gasoline: High Octane Gasoline | 3,200 | | |
| :jean_gasoline: JEAN Gasoline | 20,480 | | |
