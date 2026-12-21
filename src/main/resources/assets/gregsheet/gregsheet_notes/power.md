---
position: 10
---

# Power by Stage

## What to Build When

flow:
| {grey Build} | :lv: [{yellow Steam}](open:power:lv:steam)<br>:gtceu:bronze_large_boiler: Large Bronze Boiler<br>and 12 :gtceu:lv_steam_turbine: Steam Turbines | :mv: [{green Benzene}](open:power:mv:benzene)<br>in :gtceu:mv_gas_turbine: Gas Turbines | :hv: [{green Nitrobenzene}](open:power:hv:nitrobenzene)<br>in :gtceu:hv_gas_turbine: Gas Turbines | :ev: [{green Nitrobenzene}](open:power:ev:nitrobenzene)<br>in a :gtceu:gas_large_turbine: Large Gas Turbine: 4,096 EU/t | :iv: [{green Wither-Doped Gas}](open:power:iv:wither)<br>and better Rotor Holders: each tier doubles the output | :luv: :zpm: [{purple Plasma}](open:power:luv:plasma)<br>from fusion, in a :gtceu:plasma_large_turbine: Large Plasma Turbine | Late game<br>[{red Naquadah}](open:power:uv:naquadah) Reactors, then the Antimatter Collider |
| {grey Or} | [:methane: Methane](open:power:lv:methane) from Rubber Logs<br>in :gtceu:lv_gas_turbine: Gas Turbines | [:lpg: LPG](open:power:mv:lpg)<br>in Gas Turbines | Lapotronic Generators burn gems, once Microminers bring them in | | :gtceu:large_combustion_engine: Large Combustion Engine<br>with :oxygen: Oxygen | :gtceu:extreme_combustion_engine: Extreme Combustion Engine | |

How each fuel is made is on [Oil and Gas](monifactory/oil).

## What a Fuel Is Worth

graph: bars
| Fuel | EU/mB |
| --- | --- |
| :nitrobenzene: {green Nitrobenzene} | 3,200 |
| :high_octane_gasoline: {orange High Octane Gasoline} | 3,200 |
| :gasoline: {orange Gasoline} | 1,600 |
| :cetane_boosted_diesel: {orange Cetane-Boosted Diesel} | 1,440 |
| :diesel: {orange Diesel} | 480 |
| :benzene: {green Benzene} | 352 |
| :lpg: {green LPG} | 320 |
| :methane: {green Methane} | 112 |

From :iv: on:

graph: bars
| Fuel | EU/mB |
| --- | --- |
| :jean_gasoline: {orange JEAN Gasoline} | 20,480 |
| :wither_gas: {green Wither-Doped Gas} | 16,384 |
| :nitrobenzene: {green Nitrobenzene} | 3,200 |

{orange Orange} burns in Combustion Generators, {green green} in Gas Turbines.

## How Power Moves

flow:
| {green Generator}<br>gives 1 amp of its tier | [Wire](monifactory/wires)<br>every block takes some voltage off each amp | Transformer<br>1 amp of a tier is 4 amps of the one below | {orange Machine}<br>a higher tier's voltage blows it up |

One amp of each tier, 4 times the one below:

graph: bars
| Tier | EU/t |
| --- | --- |
| :lv: | 32 |
| :mv: | 128 |
| :hv: | 512 |
| :ev: | 2,048 |
| :iv: | 8,192 |

## What Overclocking Costs

A recipe of 30 EU/t and 10 seconds. Each tier up runs it twice as fast on 4 times the power:

graph: bars
| Machine | EU for one |
| --- | --- |
| :lv: {blue 10 s} | 6,000 |
| :mv: {blue 5 s} | 12,000 |
| :hv: {blue 2.5 s} | 24,000 |
| :ev: {blue 1.25 s} | 48,000 |
