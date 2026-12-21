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

{orange Orange} is the chance of a byproduct, and which of the ore's three it is. A Macerator gives them only from :hv: on. The other machines give them at any tier. [Ore Routes](open:ores:iron) lists every ore's byproducts.

## Which Route

Byproduct dust on top of the 2 dust per ore. All start with a Macerator.

graph: bars
| Route | per ore |
| --- | --- |
| Ore Washer, Thermal Centrifuge, Macerator | 1.33 |
| {orange Ore Washer, Macerator, Centrifuge} | 0.89 |
| Thermal Centrifuge, Macerator | 0.67 |
| Macerator, Centrifuge | 0.22 |

With :hv: Macerators:

graph: bars
| Route | per ore |
| --- | --- |
| Ore Washer, Thermal Centrifuge, Macerator | 1.75 |
| {orange Ore Washer, Macerator, Centrifuge} | 1.31 |
| Thermal Centrifuge, Macerator | 1.09 |
| Macerator, Centrifuge | 0.64 |

- **Steam:** Steam Grinder twice, then the Steam Separator. That is the last route.
- **:lv: and :mv::** the orange route, with a :gtceu:lv_forge_hammer: **Forge Hammer** in place of the second Macerator. It takes half a second instead of 20 and loses nothing yet. Never hammer the raw ore itself: that gives half the crushed ore.
- **:hv: and up:** the orange route with :hv: Macerators.
- **Thermal Centrifuge:** slow and hungry, so send only the ores whose byproducts you need through it.

[Ore Routes](open:ores:iron) has the routes for every ore and tier, with machines and power.

## For Some Ores Only

- :gtceu:lv_chemical_bath: **Chemical Bath:** washes with mercury, sodium persulfate or nitric acid, for a 70% chance of one certain byproduct.
- :gtceu:lv_electromagnetic_separator: **Electromagnetic Separator:** takes the purified pile of magnetic ores in place of the Centrifuge.
- :gtceu:lv_sifter: **Sifter:** turns purified gem ore into gems, up to exquisite ones.

At :iv: the [large machines](multiblocks) run many recipes at once, and the slow steps stop mattering.
