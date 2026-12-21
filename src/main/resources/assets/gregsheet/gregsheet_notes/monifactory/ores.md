---
parent: monifactory
position: 1
---

# Ore Processing

## The Steps

flow:
| [:minecraft:raw_iron: Raw ore](open:ores:iron) | :gtceu:lv_macerator: Macerator<br>{orange 14% first} | :gtceu:crushed_iron_ore: 2 Crushed ore | :gtceu:lv_ore_washer: Ore Washer<br>{orange 33% first} | :gtceu:purified_iron_ore: Purified ore | :gtceu:lv_macerator: Macerator<br>{orange 14% second} | :gtceu:pure_iron_dust: Purified pile | :gtceu:lv_centrifuge: Centrifuge<br>{orange 11% second} | :gtceu:iron_dust: {green Dust}<br>2 per ore |
| ^ | ^ | ^ | ^ | ^ | :gtceu:lv_thermal_centrifuge: Thermal Centrifuge<br>{orange 33% second}<br>takes crushed ore too | :gtceu:refined_iron_ore: Refined ore | :gtceu:lv_macerator: Macerator<br>{orange 14% third} | ^ |
| ^ | ^ | ^ | :gtceu:lv_macerator: Macerator<br>{orange 14% first} | :gtceu:impure_iron_dust: Impure pile | | | :gtceu:lv_centrifuge: Centrifuge<br>{orange 11% first} | ^ |

{orange Orange} is the chance of a byproduct, and which of the ore's three. Macerators give theirs only from :hv: on.

## Which Route

Byproduct dust per ore, on top of the 2.

graph: bars
| Route | per ore | :hv: |
| --- | --- | --- |
| Ore Washer, Thermal Centrifuge, Macerator | 1.33 | +0.42 |
| {orange Ore Washer, Macerator, Centrifuge} | 0.89 | +0.42 |
| Thermal Centrifuge, Macerator | 0.67 | +0.42 |
| Macerator, Centrifuge | 0.22 | +0.42 |

Before :hv:, use a :gtceu:lv_forge_hammer: **Forge Hammer** for the second Macerator: half a second instead of 20. Never on the raw ore, which gives half the crushed ore.

[Ore Routes](open:ores:iron) compares the routes for every ore.
