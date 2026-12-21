---
parent: monifactory
position: 2
---

# Oil and Gas

> **The short version:** find a vein with a Prospector, pump it with a Fluid Drilling Rig, distill, take the sulfur out with hydrogen, then burn Diesel and gas. Oil burned as it is gives almost nothing.

## Finding a Vein

- Sneak and right-click with a :gtceu:prospector.lv: **Prospector's Scanner** to set it to fluid mode, then right-click to scan.
- Every square is one vein of 8 by 8 chunks. A rig anywhere inside pumps it.
- "Raw Oil --- 275 (100%)" means: a full vein gives an :mv: rig 275 mB/s, and this one is full.
- A vein gives less as it empties, but never less than its lowest rate, so it never runs dry.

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
| :gtceu:mv_fluid_drilling_rig: :mv: | 1× | about 1 day of pumping |
| :gtceu:hv_fluid_drilling_rig: :hv: | 16× | about 2 days |
| :gtceu:ev_fluid_drilling_rig: :ev: | 64× | about 8 days |

The rates in the table above count for the :mv: rig. Power from one tier above the rig's own gives 50% more.

## From Oil to Fuel

1. **Distill** the oil in a :gtceu:distillation_tower: Distillation Tower. All four outputs come out sulfuric.
2. **Take the sulfur out** in a :gtceu:lv_chemical_reactor: Chemical Reactor with :hydrogen: hydrogen. The hydrogen sulfide left over makes sulfuric acid.
3. **Mix** 5 :light_fuel: Light Fuel with 1 :heavy_fuel: Heavy Fuel into 6 :diesel: **Diesel**.
4. **Split the gas:** a :gtceu:lv_centrifuge: Centrifuge turns 2 :refinery_gas: Refinery Gas into 1 :methane: Methane and 1 :lpg: LPG, both for Gas Turbines.
5. **At :hv::** 50 Diesel with 1 Tetranitromethane makes :cetane_boosted_diesel: **Cetane-Boosted Diesel**, 3 times the power.

What 1,000 mB of each oil gives, and the power in it with these steps:

| Oil | Heavy Fuel | Light Fuel | Naphtha | Gas | Power |
| --- | --- | --- | --- | --- | --- |
| :oil: Oil | 300 | 1,000 | 400 | 1,200 | {green 850 EU/mB} |
| :oil_heavy: Heavy Oil | 2,500 | 450 | 150 | 600 | 730 EU/mB |
| :oil_medium: Raw Oil | 150 | 750 | 1,200 | 600 | 560 EU/mB |
| :oil_light: Light Oil | 67 | 133 | 200 | 1,600 | 430 EU/mB |

- Spare Heavy Fuel becomes :benzene: Benzene in a :gtceu:lv_distillery: Distillery, 10 into 4. **Heavy Oil** gives the most by far, so it is the one for Nitrobenzene. It needs :hv: power to distill.
- :naphtha: Naphtha is no fuel in this pack. Keep it for gasoline and plastics; Raw Oil has the most.

## Natural Gas

It does not burn as it is in this pack. Take the sulfur out, 16 gas with 2 hydrogen, and you have Refinery Gas. Then choose:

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

[Power by Stage](/power) says which of them to build when.

{grey From the recipes, scripts and code of Monifactory 0.14.1 and GregTech 7.5.3, December 2026. The power needed for the processing itself is not taken off.}
