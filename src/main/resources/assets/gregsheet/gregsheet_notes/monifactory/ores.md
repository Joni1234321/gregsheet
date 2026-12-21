---
parent: monifactory
position: 1
---

# Ore Processing

> **The one rule:** put ore through a Macerator before you smelt it. That doubles the metal. Every later step only adds byproducts, but some metals, like gallium and arsenic, come no other way.

## The Steps

| Item | Machine | Becomes | Byproduct |
| --- | --- | --- | --- |
| :minecraft:raw_iron: Raw ore | :gtceu:lv_macerator: Macerator | 2 :gtceu:crushed_iron_ore: Crushed ore | 14% first |
| :gtceu:crushed_iron_ore: Crushed ore | :gtceu:lv_ore_washer: Ore Washer | :gtceu:purified_iron_ore: Purified ore | 33% first |
| :gtceu:crushed_iron_ore: Crushed ore | :gtceu:lv_macerator: Macerator | :gtceu:impure_iron_dust: Impure pile | 14% first |
| :gtceu:purified_iron_ore: Purified ore | :gtceu:lv_macerator: Macerator | :gtceu:pure_iron_dust: Purified pile | 14% second |
| :gtceu:purified_iron_ore: Purified or crushed ore | :gtceu:lv_thermal_centrifuge: Thermal Centrifuge | :gtceu:refined_iron_ore: Refined ore | 33% second |
| :gtceu:refined_iron_ore: Refined ore | :gtceu:lv_macerator: Macerator | :gtceu:iron_dust: Dust | 14% third |
| :gtceu:impure_iron_dust: Impure pile | :gtceu:lv_centrifuge: Centrifuge | :gtceu:iron_dust: Dust | 11% first |
| :gtceu:pure_iron_dust: Purified pile | :gtceu:lv_centrifuge: Centrifuge | :gtceu:iron_dust: Dust | 11% second |

Each ore has up to three byproducts of its own; EMI shows which. A Macerator gives them only from :hv: on. The other machines give them at any tier.

## Which Route

All of them give 2 dust per ore. The numbers are the byproduct dust you get on top, per ore.

| Route | Macerators below :hv: | :hv: Macerators |
| --- | --- | --- |
| Macerator, Macerator, Centrifuge | 0.22 | 0.64 |
| {orange Macerator, Ore Washer, Macerator, Centrifuge} | 0.89 | 1.31 |
| Macerator, Thermal Centrifuge, Macerator | 0.67 | 1.09 |
| Macerator, Ore Washer, Thermal Centrifuge, Macerator | 1.33 | 1.75 |

- **Steam:** Steam Grinder twice, then the Steam Separator. That is the first route.
- **:lv: and :mv::** the orange route, with a :gtceu:lv_forge_hammer: **Forge Hammer** in place of the second Macerator. It takes half a second instead of 20 and loses nothing yet. Never hammer the raw ore itself: that gives half the crushed ore.
- **:hv: and up:** the orange route with :hv: Macerators.
- **Thermal Centrifuge:** slow and hungry, so send only the ores whose byproducts you need through it.

## Setting the Ore Washer

| Setting | Water for one ore | Time at :lv: | Byproduct |
| --- | --- | --- | --- |
| Circuit 1 | 1,000 mB | 20 s | 33% |
| Distilled water, no circuit | 100 mB | 10 s | 33% |
| Circuit 2 | 100 mB | 0.4 s | {red none} |

## For Some Ores Only

- :gtceu:lv_chemical_bath: **Chemical Bath:** washes with mercury, sodium persulfate or nitric acid, for a 70% chance of one certain byproduct.
- :gtceu:lv_electromagnetic_separator: **Electromagnetic Separator:** takes the purified pile of magnetic ores in place of the Centrifuge.
- :gtceu:lv_sifter: **Sifter:** turns purified gem ore into gems, up to exquisite ones.

At :iv: the [large machines](multiblocks/iv) run many recipes at once, and the slow steps stop mattering.

## On the Board

Place one Macerator card with your ore, then pull wires from its outputs to add the steps. **Balance** works out how many of each you need. **Swap Ore...** in a slot's menu turns the finished line into one for another ore.

{grey Chances and times from the code of GregTech 7.5.3, routes from the Monifactory 0.14.1 quest book, December 2026.}
