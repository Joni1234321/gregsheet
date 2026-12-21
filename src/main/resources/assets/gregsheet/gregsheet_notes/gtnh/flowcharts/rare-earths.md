---
parent: gtnh/flowcharts
position: 7
---

# Rare Earths

## Overview

map:
| 2,3 | {purple :gtceu:monazite: Monazite} | 3,2 1,2 2,2 |  |
| 2,1 | {purple Hafnium and Zirconium} | 1.67,0 2.33,0 |  |
| 1,1 | {purple Europium, Samarium and Gadolinium} | 3,-2~-0.5 3,-1~-0.5 0.33,0 |  |
| 3,3 | {purple Samarium Ore Concentrate} | 3,2 4,2 3,-1~-0.35 |  |
| 3,1 | {purple :gtceu:cerium: Cerium} | 3,0 |  |
| 4,1 | {purple Neodymium Rare Earth Concentrate} | 3.67,0 4.33,0 |  |
| 5,1 | {purple Samaric Rare Earth Concentrate} | 3,-2~0.5 3,-1~0.5 5.67,0 |  |
| 4,3 | {purple :gtceu:bastnasite: Bastnasite} | 3,2 4,2 5,2 |  |
| 3,4 | {green Samarium Ore Concentrate Dust} | 3,3 |  |
| 2,4 | {green :gtceu:crushed_monazite_ore: Crushed Monazite Ore} | 2,3 |  |
| 4,4 | {green :gtceu:crushed_bastnasite_ore: Crushed Bastnasite Ore} | 4,3 |  |
| 2,2 | Hafnia-Zirconia Blend Dust | 2,1 |  |
| 1,2 | Nitric Monazite Leached Concentrate | 1,1 |  |
| 3,2 | Cerium Dioxide Dust | 3,1 |  |
| 4,2 | Neodymium Rare Earth Concentrate Dust | 4,1 |  |
| 5,2 | Samaric Rare Earth Concentrate Dust | 5,1 |  |
| 3,0 | {orange :gtceu:cerium_dust: Cerium Dust} |  |  |
| 3,-1 | {orange :gtceu:samarium_dust: Samarium Dust} |  |  |
| 3,-2 | {orange Gadolinium Dust} |  |  |
| 1.67,0 | {orange Hafnia Dust} |  |  |
| 2.33,0 | {orange Zirconium Dust} |  |  |
| 3.67,0 | {orange :gtceu:neodymium_dust: Neodymium Dust} |  |  |
| 4.33,0 | {orange :gtceu:lanthanum_dust: Lanthanum Dust} |  |  |
| 0.33,0 | {orange Europium III Oxide Dust} |  |  |
| 5.67,0 | {orange Holmium Dust} |  |  |

## Monazite

map:
| 2,13 | {blue Digester :ev:} | *3,13 2,12 | 2 Crushed Monazite Ore<br>700 mB Nitric Acid<br>→ Silicon Dioxide Dust<br>→ 400 mB Muddy Monazite Rare Earth Solution<br>1,920 EU/t, 20 s |
| 4,13 | {blue Dissolution Tank :hv:} | *5,13 4,12 | 9 Saltpeter Dust<br>Circuit 9<br>90,000 mB Water<br>9000 mB Muddy Monazite Rare Earth Solution<br>→ 4 Hafnia-Zirconia Blend Dust<br>→ 9 Thorianite Dust<br>→ 2 Monazite Dust<br>→ 99,000 mB Diluted Monazite Rare Earth Mud<br>480 EU/t, 405 s |
| 5,12 | {purple Hafnium and Zirconium} |  |  |
| 6,13 | {blue :gtceu:hv_sifter: Sifter :hv:} | *7,13 5,14 6,14 7,14 | 1000 mB Diluted Monazite Rare Earth Mud<br>→ Monazite Sulfate Dust<br>→ Silicon Dioxide Dust<br>→ Rutile Dust<br>→ Red Zircon Dust<br>→ Ilmenite Dust<br>240 EU/t, 20 s |
| 7,12 | {blue :gtceu:hv_mixer: Mixer :hv:} | *7,11 | Monazite Sulfate Dust<br>6000 mB Water<br>→ 7000 mB Diluted Monazite Sulfate<br>400 EU/t, 24 s |
| 7,10 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *6,10 | Circuit 14<br>9000 mB Diluted Monazite Sulfate<br>1800 mB Ammonium Nitrate Solution<br>→ 3 Acidic Monazite Powder Dust<br>480 EU/t, 216 s |
| 5,10 | {blue :gtceu:hv_sifter: Sifter :hv:} | 5,11 *4,10 | Acidic Monazite Powder Dust<br>→ Monazite Rare Earth Filtrate Dust<br>→ Thorium-Phosphate Cake Dust<br>240 EU/t, 30 s |
| 3,10 | {blue :gtceu:hv_chemical_bath: Chemical Bath :hv:} | *2,10 | Monazite Rare Earth Filtrate Dust<br>320 mB Ammonium Nitrate Solution<br>→ Neutralized Monazite Rare Earth Filtrate Dust<br>240 EU/t, 6 s |
| 4,11 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | 3,11 | Thorium-Phosphate Cake Dust<br>→ Thorium-Phosphate Concentrate Dust<br>120 EU/t, 15 s |
| 2,11 | {blue :gtceu:hv_thermal_centrifuge: Thermal Centrifuge :hv:} | 1,11 1,12 | Thorium-Phosphate Concentrate Dust<br>→ Thorium Dust<br>→ Phosphate Dust<br>480 EU/t, 10 s |
| 2,9 | {blue :gtceu:hv_sifter: Sifter :hv:} | *2,8 1,9 | Neutralized Monazite Rare Earth Filtrate Dust<br>→ Monazite Rare Earth Hydroxide Concentrate Dust<br>→ Uranium Filtrate Dust<br>480 EU/t, 40 s |
| 1,8 | {blue :gtceu:mv_chemical_bath: Chemical Bath :mv:} | 1,7 | Uranium Filtrate Dust<br>100 mB Hydrofluoric Acid<br>→ Neutralized Uranium Filtrate Dust<br>120 EU/t, 18 s |
| 1,6 | {blue :gtceu:lv_sifter: Sifter :lv:} | 2,6 1,5 | Neutralized Uranium Filtrate Dust<br>→ Uranium 238 Dust<br>→ Uranium 235 Dust<br>30 EU/t, 50 s |
| 2,7 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | *3,7 | Monazite Rare Earth Hydroxide Concentrate Dust<br>→ Dried Monazite Rare Earth Concentrate Dust<br>120 EU/t, 15 s |
| 4,7 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *5,7 | Dried Monazite Rare Earth Concentrate Dust<br>500 mB Nitric Acid<br>→ 1000 mB Nitrogenated Monazite Rare Earth Concentrate<br>480 EU/t, 25 s |
| 6,7 | {blue :gtceu:mv_mixer: Mixer :mv:} | *7,7 | 3 Cerium-Rich Mixture Dust<br>1000 mB Nitrogenated Monazite Rare Earth Concentrate<br>→ 2000 mB Nitric-Leached Monazite Mixture<br>120 EU/t, 11 s |
| 7,5 | {blue :gtceu:hv_sifter: Sifter :hv:} | *6,4 *6,6 | 1000 mB Nitric-Leached Monazite Mixture<br>→ Cerium Dioxide Dust<br>→ 1000 mB Nitric Monazite Leached Concentrate<br>240 EU/t, 20 s |
| 5,6 | {purple :gtceu:cerium: Cerium} | 4,6 |  |
| 5,4 | {purple Europium, Samarium and Gadolinium} | 4,5 4,4 4,3 |  |
| 1,13 | {green :gtceu:crushed_monazite_ore: Crushed Monazite Ore} | *2,13 |  |
| 2,14 | {green :gtceu:nitric_acid: Nitric Acid} | 2,13 |  |
| 3,13 | Muddy Monazite Rare Earth Solution | *4,13 |  |
| 2,12 | {orange :gtceu:silicon_dioxide_dust: Silicon Dioxide Dust} |  |  |
| 4,14 | {green :gtceu:saltpeter_dust: Saltpeter Dust} | 4,13 |  |
| 5,13 | Diluted Monazite Rare Earth Mud | *6,13 |  |
| 4,12 | Hafnia-Zirconia Blend Dust | 5,12 |  |
| 5,14 | {orange :gtceu:ilmenite_dust: Ilmenite Dust} |  |  |
| 6,14 | {orange :gtceu:rutile_dust: Rutile Dust} |  |  |
| 7,14 | {orange Red Zircon Dust} |  |  |
| 7,13 | Monazite Sulfate Dust | *7,12 |  |
| 7,11 | Diluted Monazite Sulfate | *7,10 |  |
| 6,10 | Acidic Monazite Powder Dust | *5,10 |  |
| 5,9 | {green Ammonium Nitrate Solution} | 7,10 3,10 |  |
| 5,11 | Thorium-Phosphate Cake Dust | 4,11 |  |
| 4,10 | Monazite Rare Earth Filtrate Dust | *3,10 |  |
| 2,10 | Neutralized Monazite Rare Earth Filtrate Dust | *2,9 |  |
| 3,11 | Thorium-Phosphate Concentrate Dust | 2,11 |  |
| 1,12 | {orange :gtceu:phosphate_dust: Phosphate Dust} |  |  |
| 1,11 | {orange :gtceu:thorium_dust: Thorium Dust} |  |  |
| 1,9 | Uranium Filtrate Dust | 1,8 |  |
| 1,7 | Neutralized Uranium Filtrate Dust | 1,6 |  |
| 1,5 | {orange :gtceu:uranium_dust: Uranium 238 Dust} |  |  |
| 2,6 | {orange :gtceu:uranium_235_dust: Uranium 235 Dust} |  |  |
| 2,8 | Monazite Rare Earth Hydroxide Concentrate Dust | *2,7 |  |
| 3,7 | Dried Monazite Rare Earth Concentrate Dust | *4,7 |  |
| 5,7 | Nitrogenated Monazite Rare Earth Concentrate | *6,7 |  |
| 6,8 | {green Cerium-Rich Mixture Dust} | ?6,7 |  |
| 7,7 | Nitric-Leached Monazite Mixture | *7,5 |  |
| 6,6 | Cerium Dioxide Dust | 5,6 |  |
| 4,6 | {orange :gtceu:cerium_dust: Cerium Dust} |  |  |
| 6,4 | Nitric Monazite Leached Concentrate | 5,4 |  |
| 4,5 | {orange :gtceu:europium_dust: Europium Dust} |  |  |
| 4,4 | {orange :gtceu:samarium_dust: Samarium Dust} |  |  |
| 4,8 | {green :gtceu:nitric_acid: Nitric Acid} | 4,7 |  |
| 4,3 | {orange Gadolinium Dust} |  |  |
| 0,8 | {green :gtceu:hydrofluoric_acid: Hydrofluoric Acid} | *1,8 |  |

## Hafnium and Zirconium

map:
| -12,4 | {purple :gtceu:monazite: Monazite} | -12,3 |  |
| -11,3 | {blue :gtceu:ev_centrifuge: Centrifuge :ev:} | *-11,2 *-11,4 | Hafnia-Zirconia Blend Dust<br>→ 3 Hafnia Dust<br>→ 3 Zirconia Dust<br>1,920 EU/t, 30 s |
| -9,3 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor} | -10,3 | Circuit 1<br>1000 mB Hydrogen<br>1000 mB Chlorine<br>→ 1000 mB Hydrochloric Acid<br>7 EU/t, 3 s |
| -11,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *-9,1 | 3 Hafnia Dust<br>Circuit 1<br>4000 mB Hydrochloric Acid<br>→ 5 Hafnium Tetrachloride Dust<br>→ 2000 mB Water<br>30 EU/t, 15 s |
| -11,5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *-9,5 | 3 Zirconia Dust<br>Circuit 1<br>4000 mB Hydrochloric Acid<br>→ 5 Zirconium Tetrachloride Dust<br>→ 2000 mB Water<br>30 EU/t, 15 s |
| -8,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *-7,1 | 5 Hafnium Tetrachloride Dust<br>Circuit 1<br>1000 mB Water<br>→ 1000 mB Hafnium Tetrachloride Solution<br>30 EU/t, 10 s |
| -8,5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *-7,5 | 5 Zirconium Tetrachloride Dust<br>Circuit 1<br>1000 mB Water<br>→ 1000 mB Zirconium Tetrachloride Solution<br>30 EU/t, 10 s |
| -6,5 | {blue :gtceu:electric_blast_furnace: Blast Furnace :ev:} | *-5,5 -4.3,3~0.2 | 2 Magnesium Dust<br>Circuit 2<br>1000 mB Zirconium Tetrachloride Solution<br>→ Hot Zirconium Ingot<br>→ 6 Magnesiumchloride Dust<br>1,920 EU/t, 30 s |
| -6,1 | {blue :gtceu:electric_blast_furnace: Blast Furnace :ev:} | *-5,1 -4.3,3~-0.2 | 2 Magnesium Dust<br>Circuit 2<br>1000 mB Hafnium Tetrachloride Solution<br>→ Low-Purity Hafnium Dust<br>→ 6 Magnesiumchloride Dust<br>1,920 EU/t, 30 s |
| -6,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | -7.7,3~0.2 -6.7,3~0.2 | 4 Sodium Dust<br>6 Magnesiumchloride Dust<br>→ 2 Magnesium Dust<br>→ 8 Salt<br>480 EU/t, 20 s |
| -5,0 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | *-5,-1 | Low-Purity Hafnium Dust<br>Circuit 1<br>4000 mB Iodine<br>→ 5 Hafnium Iodide Dust<br>30 EU/t, 15 s |
| -6,4 | {blue :gtceu:lv_electrolyzer: Electrolyzer :lv:} | -5.3,3~0.2 -9,4 | 2 Salt<br>→ Sodium Dust<br>→ 1000 mB Chlorine<br>30 EU/t, 16 s |
| -6,-1 | {blue :gtceu:electric_blast_furnace: Blast Furnace} | *-7,-1 -6,0 | 5 Hafnium Iodide Dust<br>Circuit 12<br>→ Hot Hafnium Ingot<br>→ Tiny Pile of Hafnium Runoff Dust<br>→ 4000 mB Iodine<br>480 EU/t, 30 s |
| -12,3 | Hafnia-Zirconia Blend Dust | *-11,3 |  |
| -11,2 | Hafnia Dust | *-11,1 |  |
| -11,4 | Zirconia Dust | *-11,5 |  |
| -10,3 | :gtceu:hydrochloric_acid: Hydrochloric Acid | -11,1 -11,5 |  |
| -9,2 | {green :gtceu:hydrogen: Hydrogen} | -9,3 |  |
| -9,1 | Hafnium Tetrachloride Dust | *-8,1 |  |
| -9,5 | Zirconium Tetrachloride Dust | *-8,5 |  |
| -7,1 | Hafnium Tetrachloride Solution | *-6,1 |  |
| -7,5 | Zirconium Tetrachloride Solution | *-6,5 |  |
| -5,1 | Low-Purity Hafnium Dust | *-5,0 |  |
| -5,5 | {orange Hot Zirconium Ingot} |  |  |
| -6,0 | Iodine | -5,0 |  |
| -5,-1 | Hafnium Iodide Dust | *-6,-1 |  |
| -6.7,3 | :gtceu:salt: Salt | -6,4~0.2 |  |
| -5.3,3 | :gtceu:sodium_dust: Sodium Dust | -6,2~0.2 |  |
| -4.3,3 | :gtceu:magnesium_chloride_dust: Magnesiumchloride Dust | -6,2~0.2 |  |
| -7.7,3 | :gtceu:magnesium_dust: Magnesium Dust | -6,5~0.2 -6,1~-0.2 |  |
| -9,4 | :gtceu:chlorine: Chlorine | -9,3 |  |
| -7,-1 | {orange Hot Hafnium Ingot} |  |  |

## Cerium

map:
| 4,-2 | {purple :gtceu:monazite: Monazite} | 4,-3 |  |
| 3,-2 | {purple :gtceu:bastnasite: Bastnasite} | 4,-3 |  |
| 5,-2 | {purple Samarium Ore Concentrate} | 4,-3 |  |
| 2.5,-5.5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor} | 2.5,-4 | Circuit 1<br>1000 mB Hydrochloric Acid<br>1000 mB Ammonia<br>→ 1000 mB Ammonium Chloride<br>30 EU/t, 15 ticks |
| 4,-4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 3.25,-5 *4,-5 | 3 Cerium Dioxide Dust<br>1000 mB Hydrogen<br>3000 mB Ammonium Chloride<br>→ 4 Cerium Chloride Dust<br>→ 2000 mB Steam<br>→ 3000 mB Ammonia<br>450 EU/t, 15 s |
| 5,-6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | 4.5,-6 5,-7 | 24 Sugar<br>Vanadium Pentoxide Dust<br>Circuit 1<br>6000 mB Nitric Acid<br>→ 3000 mB Oxalic Acid<br>→ 6000 mB Nitric Oxide<br>120 EU/t, 30 s |
| 4,-6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 3.25,-6 *4,-7 | 8 Cerium Chloride Dust<br>Circuit 1<br>3000 mB Oxalic Acid<br>→ 5 Cerium Oxalate Dust<br>→ 6000 mB Hydrochloric Acid<br>450 EU/t, 15 s |
| 4,-8 | {blue :gtceu:electric_blast_furnace: Blast Furnace :hv:} | 4.25,-8.75~0.5 *3.5,-8 | 5 Cerium Oxalate Dust<br>3 Carbon Dust<br>→ 5 Cerium (III) Oxide Dust<br>→ 9000 mB Carbon Monoxide<br>480 EU/t, 10 s |
| 4,-9.5 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 5,-10 3.75,-8.75~0.5 | Circuit 1<br>1000 mB Carbon Monoxide<br>→ Carbon Dust<br>→ 1000 mB Oxygen<br>120 EU/t, 15 s |
| 3,-8 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 5,-10~-0.45 *2.5,-8 | 5 Cerium (III) Oxide Dust<br>→ 2 Cerium Dust<br>→ 3000 mB Oxygen<br>60 EU/t, 1.6 s |
| 4.5,-8 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor} | 5,-8 | Circuit 1<br>1000 mB Oxygen<br>1000 mB Nitric Oxide<br>→ 1000 mB Nitrogen Dioxide<br>30 EU/t, 8 s |
| 5.5,-8 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 5.5,-6 | Circuit 24<br>2000 mB Nitrogen Dioxide<br>1000 mB Oxygen<br>1000 mB Water<br>→ 2000 mB Nitric Acid<br>30 EU/t, 16 s |
| 4.5,-4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | ?4,-5 | 15 Cerium-Rich Mixture Dust<br>750 mB Hydrochloric Acid<br>→ Cerium Chloride Dust<br>→ Monazite Dust<br>→ 750 mB Water<br>450 EU/t, 25 s |
| 5,-3 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 5,-4 | 6 Bastnasite Dust<br>→ Cerium-Rich Mixture Dust<br>→ Carbon Dust<br>→ 3000 mB Oxygen<br>→ 1000 mB Fluorine<br>90 EU/t, 9.6 s |
| 4,-3 | {green Cerium Dioxide Dust} | *4,-4 |  |
| 3.25,-6 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 2.5,-5.5 |  |
| 2.5,-4 | Ammonium Chloride | 4,-4 |  |
| 3.25,-3 | {green :gtceu:hydrogen: Hydrogen} | 4,-4 |  |
| 3.25,-5 | :gtceu:ammonia: Ammonia | 2.5,-5.5 |  |
| 4,-5 | Cerium Chloride Dust | *4,-6 |  |
| 5.5,-6 | :gtceu:nitric_acid: Nitric Acid | 5,-6 |  |
| 5,-5 | {green :minecraft:sugar: Sugar} | 5,-6 |  |
| 4.5,-6 | Oxalic Acid | 4,-6 |  |
| 4,-7 | Cerium Oxalate Dust | *4,-8 |  |
| 3.75,-8.75 | {yellow :gtceu:carbon_dust: Carbon Dust} | 4,-8~0.5 |  |
| 4.25,-8.75 | :gtceu:carbon_monoxide: Carbon Monoxide | 4,-9.5~0.5 |  |
| 5,-10 | {yellow :gtceu:oxygen: Oxygen} | 4.5,-8 5.5,-8 |  |
| 5.5,-10 | {green :minecraft:water: Water} | 5.5,-8 |  |
| 3.5,-8 | Cerium (III) Oxide Dust | *3,-8 |  |
| 2.5,-8 | {orange :gtceu:cerium_dust: Cerium Dust} |  |  |
| 5,-7 | :gtceu:nitric_oxide: Nitric Oxide | 4.5,-8 |  |
| 5,-8 | :gtceu:nitrogen_dioxide: Nitrogen Dioxide | 5.5,-8 |  |
| 5.5,-3 | {green :gtceu:bastnasite_dust: Bastnasite Dust} | 5,-3 |  |
| 5,-4 | Cerium-Rich Mixture Dust | 4.5,-4 |  |

## Europium, Samarium and Gadolinium

map:
| 2,16 | {blue :gtceu:vacuum_freezer: Vacuum Freezer :hv:} | *3,16 | 1000 mB Nitric Monazite Leached Concentrate<br>→ Cooled Monazite Rare Earth Concentrate Dust<br>240 EU/t, 5 s |
| 4,16 | {blue :gtceu:ev_electromagnetic_separator: Electromagnetic Separator :ev:} | *5,16 *2,15 | Cooled Monazite Rare Earth Concentrate Dust<br>→ Monazite Rarer Earth Sediment Dust<br>→ 5 Europium III Oxide Dust<br>1,920 EU/t, 30 s |
| 1,15 | {blue :gtceu:luv_chemical_reactor: Chemical Reactor :luv:} | *2,14 | 5 Europium III Oxide Dust<br>Europium Dust<br>→ 6 Europium Oxide Dust<br>8,400 EU/t, 15 s |
| 6,16 | {blue :gtceu:electric_blast_furnace: Blast Furnace :hv:} | *6,15 | Monazite Rarer Earth Sediment Dust<br>1000 mB Chlorine<br>→ Heterogenous Halogenic Monazite Rare Earth Mixture Dust<br>480 EU/t, 25 s |
| 6,14 | {blue :gtceu:lv_mixer: Mixer} | *6,13 | Salt<br>Heterogenous Halogenic Monazite Rare Earth Mixture Dust<br>1000 mB Acetone<br>→ Saturated Monazite Rare Earth Dust<br>240 EU/t, 10 s |
| 1,13 | {blue :gtceu:zpm_electrolyzer: Electrolyzer :zpm:} | *1,14 2,13 | 2 Europium Oxide Dust<br>→ Europium Dust<br>→ 1000 mB Oxygen<br>33,000 EU/t, 15 s |
| 6,12 | {blue :gtceu:ev_centrifuge: Centrifuge :ev:} | *5,12 5,13 | 4 Saturated Monazite Rare Earth Dust<br>→ 3 Samaric Residue Dust<br>→ 400 mB Chloromethane<br>1,920 EU/t, 157.5 s |
| 4,12 | {blue :gtceu:ev_sifter: Sifter :ev:} | *3,13 *3,12 | 3 Samaric Residue Dust<br>→ 2 Samarium Dust<br>→ Gadolinium Dust<br>1,920 EU/t, 6.65 s |
| 1,16 | {green Nitric Monazite Leached Concentrate} | *2,16 |  |
| 3,16 | Cooled Monazite Rare Earth Concentrate Dust | *4,16 |  |
| 5,16 | Monazite Rarer Earth Sediment Dust | *6,16 |  |
| 2,15 | Europium III Oxide Dust | *1,15 |  |
| 1,14 | {yellow :gtceu:europium_dust: Europium Dust} | *1,15 |  |
| 2,14 | :gtceu:europium_oxide_dust: Europium Oxide Dust | *1,13 |  |
| 7,16 | {green :gtceu:chlorine: Chlorine} | 6,16 |  |
| 6,15 | Heterogenous Halogenic Monazite Rare Earth Mixture Dust | *6,14 |  |
| 5,15 | {green :gtceu:salt: Salt} | ?6,14 |  |
| 5,14 | {green Samarium Ore Concentrate Dust} | ?6,14 |  |
| 7,15 | {green :gtceu:acetone: Acetone} | 6,14 |  |
| 6,13 | Saturated Monazite Rare Earth Dust | *6,12 |  |
| 2,13 | {orange :gtceu:oxygen: Oxygen} |  |  |
| 5,12 | Samaric Residue Dust | *4,12 |  |
| 5,13 | {orange :gtceu:chloromethane: Chloromethane} |  |  |
| 3,13 | {orange :gtceu:samarium_dust: Samarium Dust} |  |  |
| 3,12 | {orange Gadolinium Dust} |  |  |

## Bastnasite

map:
| 2,13 | {blue Digester :ev:} | *3,13 3,14 |  |
| 4,13 | {blue :gtceu:cracker: Oil Cracker :hv:} | *5,13 |  |
| 6,13 | {blue Industrial Mixer :mv:} | *7,13 |  |
| 7,12 | {blue Dissolution Tank :ev:} | *7,10.5 8,12 |  |
| 7,9 | {blue :gtceu:hv_sifter: Sifter :hv:} | *6,9 7,8 8,9 8,10 8,8 |  |
| 7,7 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 8,7 8,8 |  |
| 5,9 | {blue :gtceu:electric_blast_furnace: Blast Furnace :ev:} | *4,9 |  |
| 4,12 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 5,12 4.5,11 |  |
| 2,12 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | 3,12 2.5,11 |  |
| 3,9 | {blue :gtceu:lv_chemical_bath: Chemical Bath :lv:} | *2,9 |  |
| 1,9 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | *1,8 1,10 |  |
| 1,7 | {blue :gtceu:lv_mixer: Mixer :lv:} | *1,6 |  |
| 2,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *3,6 |  |
| 4,6 | {blue :gtceu:hv_centrifuge: Centrifuge :hv:} | 4,7 *5,6 |  |
| 5,7 | {purple :gtceu:cerium: Cerium} | 6,7 |  |
| 6,6 | {blue :gtceu:hv_mixer: Mixer :hv:} | *7,6 |  |
| 7,5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *7,4 |  |
| 7,3 | {blue :gtceu:hv_centrifuge: Centrifuge :hv:} | 8,3 6,4 6,2 |  |
| 8,4 | {blue :gtceu:mv_fluid_heater: Fluid Heater :mv:} | 8,5 |  |
| 5,4 | {purple Samaric Rare Earth Concentrate} | 4,4 4,5 5,3 5,5 |  |
| 5,2 | {purple Neodymium Rare Earth Concentrate} | 4,2 4,3 |  |
| 1,13 | {green :gtceu:crushed_bastnasite_ore: Crushed Bastnasite Ore} | *2,13 |  |
| 1,14 | {green :gtceu:nitric_acid: Nitric Acid} | 2,13 |  |
| 3,13 | Muddy Bastnasite Rare Earth Solution | *4,13 |  |
| 3,14 | {orange :gtceu:silicon_dioxide_dust: Silicon Dioxide Dust} |  |  |
| 4,14 | {green :gtceu:steam: Steam} | 4,13 |  |
| 5,13 | Steam-Cracked Bastnasite Mud | *6,13 |  |
| 5,12 | Sodiumfluorosilicate | 6,13 |  |
| 7,13 | Conditioned Bastnasite Mud | *7,12 |  |
| 6,12 | {green :gtceu:saltpeter_dust: Saltpeter Dust} | 7,12 |  |
| 7,10.5 | Diluted Bastnasite Mud | *7,9 |  |
| 8,12 | {orange Gangue Dust} |  |  |
| 6,9 | Filtered Bastnasite Mud | *5,9 |  |
| 8,8 | {orange :gtceu:silicon_dioxide_dust: Silicon Dioxide Dust} |  |  |
| 8,9 | {orange :gtceu:ilmenite_dust: Ilmenite Dust} |  |  |
| 8,10 | {orange :gtceu:rutile_dust: Rutile Dust} |  |  |
| 7,8 | Red Zircon Dust | 7,7 |  |
| 8,7 | {orange Zirconium Dust} |  |  |
| 4,9 | Bastnasite Rare Earth Oxides Dust | *3,9 |  |
| 3.5,11 | {green :gtceu:salt: Salt} | 4,12 |  |
| 4.5,11 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 3,9~0.3 |  |
| 3,12 | :gtceu:hexafluorosilicic_acid: Hexafluorosilicic Acid | 4,12 |  |
| 1,12 | {green :gtceu:silicon_dust: Raw Silicon Dust} | 2,12 |  |
| 1.5,11 | {yellow :gtceu:hydrofluoric_acid: Hydrofluoric Acid} | 2,12 |  |
| 2.5,11 | {yellow :gtceu:hydrogen: Hydrogen} |  |  |
| 2,9 | Acid-Leached Bastnasite Rare Earth Oxides Dust | *1,9 |  |
| 1,8 | Roasted Rare Earth Oxides Dust | *1,7 |  |
| 1,10 | {yellow :gtceu:fluorine: Fluorine} |  |  |
| 2,7 | {green :gtceu:fluorine: Fluorine} | 2,6 |  |
| 2,8 | {green :gtceu:oxygen: Oxygen} | 1,9 |  |
| 1,6 | Wet Rare Earth Oxides Dust | *2,6 |  |
| 3,6 | Cerium-Oxidised Rare Earth Oxides Dust | *4,6 |  |
| 5,6 | Bastnasite Rarer Earth Oxides Dust | *6,6 |  |
| 4,7 | Cerium Dioxide Dust | 5,7 |  |
| 6,7 | {orange :gtceu:cerium_dust: Cerium Dust} |  |  |
| 7,6 | Nitrogenated Bastnasite Rarer Earth Oxides | *7,5 |  |
| 8,5 | {yellow :gtceu:acetone: Acetone} | 7,5 |  |
| 7,4 | Bastnasite Rarer Earth Oxide Suspension | *7,3 |  |
| 8,3 | Diluted Acetone | 8,4 |  |
| 6,4 | Samaric Rare Earth Concentrate Dust | 5,4 |  |
| 6,2 | Neodymium Rare Earth Concentrate Dust | 5,2 |  |
| 4,4 | {orange Holmium Dust} |  |  |
| 4,5 | {orange :gtceu:samarium_dust: Samarium Dust} |  |  |
| 5,3 | {orange :gtceu:terbium_dust: Terbium Dust} |  |  |
| 5,5 | {orange Gadolinium Dust} |  |  |
| 4,2 | {orange :gtceu:lanthanum_dust: Lanthanum Dust} |  |  |
| 4,3 | {orange :gtceu:neodymium_dust: Neodymium Dust} |  |  |

## Bastnasite Ore

map:
| 3,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 4,2 4,1 |  |
| 5,1 | {blue :gtceu:ev_sifter: Sifter :ev:} | 6,2 6,1 |  |
| 5,2 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 5,3 6,3 |  |
| 3,3 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 3,2 |  |
| 4.5,4 | {blue :gtceu:lv_fluid_solidifier: Fluid Solidifier :lv:} | 5.5,4 |  |
| 5,5 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 4,5 |  |
| 3,5 | {blue :gtceu:electric_blast_furnace: Blast Furnace :ev:} | 2,5 2.5,4 3.5,4 |  |
| 4,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 3,6 |  |
| 7,4 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 7,3 |  |
| 8,4 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 8,3 |  |
| 7,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 7,5 8,5 |  |
| 6,8 | {blue :gtceu:hv_centrifuge: Centrifuge :hv:} | 5.5,8.75 *5,7 *7,7 |  |
| 5,9.25 | {blue :gtceu:mv_fluid_heater: Fluid Heater :mv:} | 4.5,8.75 |  |
| 4,8 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *5,8 |  |
| 2,8 | {blue :gtceu:hv_mixer: Mixer :hv:} | *3,8 |  |
| 1,9 | {blue :gtceu:hv_centrifuge: Centrifuge :hv:} | *1,8 3,9 |  |
| 3,10 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 3,11 4,10.5 |  |
| 3,12 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 4,11.5 3,13 |  |
| 5,11 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor} | 5,10 |  |
| 4,13 | {blue :gtceu:electric_blast_furnace: Blast Furnace :hv:} | 5,13 |  |
| 6,13 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 8,13 |  |
| 1,11 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *1,10 |  |
| 1,13 | {blue :gtceu:lv_mixer: Mixer :lv:} | *1,12 |  |
| 1,15 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | *1,14 1,16 |  |
| 3,15 | {blue :gtceu:lv_chemical_bath: Chemical Bath :lv:} | *2,15 |  |
| 5,15 | {blue :gtceu:electric_blast_furnace: Blast Furnace :ev:} | *4,15 |  |
| 7,14 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 8,14 8,15 |  |
| 7,16 | {blue :gtceu:hv_sifter: Sifter :hv:} | *6,15 7,15 8,16 8,17 8,15 |  |
| 7,18 | {blue Dissolution Tank :ev:} | *7,17 8,18 |  |
| 6,19 | {blue :gtceu:mv_mixer: Mixer :mv:} | *7,19 |  |
| 4,18 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 5,18 4.5,17 |  |
| 2,18 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | 3,18 2.5,17 |  |
| 2,16 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor} | 1.5,17 |  |
| 4,19 | {blue :gtceu:cracker: Oil Cracker :hv:} | *5,19 |  |
| 2,19 | {blue Digester :ev:} | *3,19 3,20 |  |
| 2,1 | {green :gtceu:copper_dust: Copper Dust} | 3,1 |  |
| 4,1 | Samaric Residue Dust | 5,1 |  |
| 6,1 | {orange Gadolinium Dust} |  |  |
| 3,2 | Nitrogenated Samarium-Terbium Mixture Dust | 3,1 |  |
| 4,2 | Terbium Nitrate Dust | 5,2 |  |
| 6,2 | {orange :gtceu:samarium_dust: Samarium Dust} |  |  |
| 2,3 | {green Ammonium Nitrate Dust} | 3,3 |  |
| 5,3 | {orange :gtceu:nitrogen: Nitrogen} |  |  |
| 6,3 | {orange :gtceu:terbium_dust: Terbium Dust} |  |  |
| 7,3 | {orange :gtceu:lanthanum_dust: Lanthanum Dust} |  |  |
| 8,3 | {orange :gtceu:neodymium_dust: Neodymium Dust} |  |  |
| 2.5,4 | Samarium-Terbium Mixture Dust | 3,3 |  |
| 3.5,4 | Calcium Fluoride | 4.5,4 |  |
| 5.5,4 | Calcium Fluoride Dust | 5,5 |  |
| 2,5 | {orange Holmium Dust} |  |  |
| 4,5 | :gtceu:calcium_dust: Calcium Dust | 3,5 |  |
| 6,5 | {green :gtceu:hydrochloric_acid: Hydrochloric Acid} | 7,6 |  |
| 7,5 | Lanthanum Chloride Dust | 7,4 |  |
| 8,5 | Neodymium Oxide Dust | 8,4 |  |
| 3,6 | Fluorinated Samaric Concentrate Dust | 3,5 |  |
| 5,6 | {green Samarium Ore Concentrate Dust} | ?4,6 |  |
| 2,7 | {green :gtceu:nitric_acid: Nitric Acid} | 2,8 |  |
| 3,7 | {green :gtceu:hydrofluoric_acid: Hydrofluoric Acid} | 4,6 |  |
| 5,7 | Samaric Rare Earth Concentrate Dust | 4,6 |  |
| 7,7 | Neodymium Rare Earth Concentrate Dust | 7,6 |  |
| 1,8 | Bastnasite Rarer Earth Oxides Dust | *2,8 |  |
| 3,8 | Nitrogenated Bastnasite Rarer Earth Oxides | *4,8 |  |
| 5,8 | Bastnasite Rarer Earth Oxide Suspension | *6,8 |  |
| 4.5,8.75 | {yellow :gtceu:acetone: Acetone} | 4,8 |  |
| 5.5,8.75 | Diluted Acetone | 5,9.25 |  |
| 3,9 | Cerium Dioxide Dust | 3,10 |  |
| 1,10 | Cerium-Oxidised Rare Earth Oxides Dust | *1,9 |  |
| 2,10 | {green :gtceu:hydrogen: Hydrogen} | 3,10 |  |
| 5,10 | Ammonium Chloride | 3,10 |  |
| 2,11 | {green :gtceu:fluorine: Fluorine} | 1,11 |  |
| 3,11 | Cerium Chloride Dust | 3,12 |  |
| 4,10.5 | :gtceu:ammonia: Ammonia | 5,11 |  |
| 4,11.5 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 5,11 |  |
| 1,12 | Wet Rare Earth Oxides Dust | *1,11 |  |
| 2,12 | {green Oxalic Acid} | 3,12 |  |
| 3,13 | Cerium Oxalate Dust | 4,13 |  |
| 5,13 | Cerium (III) Oxide Dust | 6,13 |  |
| 8,13 | {orange :gtceu:cerium_dust: Cerium Dust} |  |  |
| 1,14 | Roasted Rare Earth Oxides Dust | *1,13 |  |
| 2,14 | {yellow :gtceu:oxygen: Oxygen} | 1,15 |  |
| 4,14 | {green :gtceu:carbon_dust: Carbon Dust} | 4,13 |  |
| 8,14 | {orange Zirconium Dust} |  |  |
| 2,15 | Acid-Leached Bastnasite Rare Earth Oxides Dust | *1,15 |  |
| 4,15 | Bastnasite Rare Earth Oxides Dust | *3,15 |  |
| 6,15 | Filtered Bastnasite Mud | *5,15 |  |
| 7,15 | Red Zircon Dust | 7,14 |  |
| 8,15 | {orange :gtceu:silicon_dioxide_dust: Silicon Dioxide Dust} |  |  |
| 1,16 | {yellow :gtceu:fluorine: Fluorine} | 2,16 |  |
| 8,16 | {orange :gtceu:ilmenite_dust: Ilmenite Dust} |  |  |
| 1.5,17 | :gtceu:hydrofluoric_acid: Hydrofluoric Acid | 2,18 |  |
| 2.5,17 | {yellow :gtceu:hydrogen: Hydrogen} | 2,16 |  |
| 3.5,17 | {green :gtceu:salt: Salt} | 4,18 |  |
| 4.5,17 | {orange :gtceu:hydrochloric_acid: Hydrochloric Acid} |  |  |
| 7,17 | Diluted Bastnasite Mud | *7,16 |  |
| 8,17 | {orange :gtceu:rutile_dust: Rutile Dust} |  |  |
| 1,18 | {green :gtceu:silicon_dust: Raw Silicon Dust} | 2,18 |  |
| 3,18 | :gtceu:hexafluorosilicic_acid: Hexafluorosilicic Acid | 4,18 |  |
| 5,18 | Sodiumfluorosilicate | 6,19 |  |
| 6,18 | {green :gtceu:saltpeter_dust: Saltpeter Dust} | 7,18 |  |
| 8,18 | {orange Gangue Dust} |  |  |
| 1,19 | {green :gtceu:crushed_bastnasite_ore: Crushed Bastnasite Ore} | *2,19 |  |
| 3,19 | Muddy Bastnasite Rare Earth Solution | *4,19 |  |
| 5,19 | Steam-Cracked Bastnasite Mud | *6,19 |  |
| 7,19 | Conditioned Bastnasite Mud | *7,18 |  |
| 1,20 | {green :gtceu:nitric_acid: Nitric Acid} | 2,19 |  |
| 3,20 | {orange :gtceu:silicon_dioxide_dust: Silicon Dioxide Dust} |  |  |
| 4,20 | {green :gtceu:steam: Steam} | 4,19 |  |

## Samaric Rare Earth Concentrate

map:
| 3,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 4,2 4,1 | 4 Nitrogenated Samarium-Terbium Mixture Dust<br>Copper Dust<br>→ 2 Terbium Nitrate Dust<br>→ 2 Samaric Residue Dust<br>1,920 EU/t, 160 s |
| 5,1 | {blue :gtceu:ev_sifter: Sifter :ev:} | 6,2 6,1 | 3 Samaric Residue Dust<br>→ 2 Samarium Dust<br>→ Gadolinium Dust<br>1,920 EU/t, 6.65 s |
| 5,2 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 5,3 6,3 4,3 | 5 Terbium Nitrate Dust<br>→ Terbium Dust<br>→ 3000 mB Oxygen<br>→ 1000 mB Nitrogen<br>90 EU/t, 14 ticks |
| 3,3 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 3,2 | Samarium-Terbium Mixture Dust<br>9 Ammonium Nitrate Dust<br>→ Nitrogenated Samarium-Terbium Mixture Dust<br>480 EU/t, 30 s |
| 4.5,4 | {blue :gtceu:lv_fluid_solidifier: Fluid Solidifier :lv:} | 5.5,4 | Circuit 1<br>1000 mB Calcium Fluoride<br>→ Calcium Fluoride Dust<br>30 EU/t, 1.25 s |
| 5,5 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 4,5 6,5 | 3 Calcium Fluoride Dust<br>→ Calcium Dust<br>→ 2000 mB Fluorine<br>60 EU/t, 12 ticks |
| 3,5 | {blue :gtceu:electric_blast_furnace: Blast Furnace :ev:} | 2,5 2.5,4 3.5,4 | 8 Fluorinated Samaric Concentrate Dust<br>4 Calcium Dust<br>→ Holmium Dust<br>→ 4 Samarium-Terbium Mixture Dust<br>→ 12,000 mB Calcium Fluoride<br>1,920 EU/t, 61 s |
| 4,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 3,6 | Samaric Rare Earth Concentrate Dust<br>Samarium Ore Concentrate Dust<br>2000 mB Hydrofluoric Acid<br>→ 2 Fluorinated Samaric Concentrate Dust<br>480 EU/t, 17.5 s |
| 6,7 | {purple :gtceu:bastnasite: Bastnasite} | 5,7 |  |
| 2,1 | {green :gtceu:copper_dust: Copper Dust} | 3,1 |  |
| 4,1 | Samaric Residue Dust | 5,1 |  |
| 6,1 | {orange Gadolinium Dust} |  |  |
| 3,2 | Nitrogenated Samarium-Terbium Mixture Dust | 3,1 |  |
| 4,2 | Terbium Nitrate Dust | 5,2 |  |
| 6,2 | {orange :gtceu:samarium_dust: Samarium Dust} |  |  |
| 2,3 | {green Ammonium Nitrate Dust} | 3,3 |  |
| 5,3 | {orange :gtceu:nitrogen: Nitrogen} |  |  |
| 6,3 | {orange :gtceu:terbium_dust: Terbium Dust} |  |  |
| 4,3 | {orange :gtceu:oxygen: Oxygen} |  |  |
| 2.5,4 | Samarium-Terbium Mixture Dust | 3,3 |  |
| 3.5,4 | Calcium Fluoride | 4.5,4 |  |
| 5.5,4 | Calcium Fluoride Dust | 5,5 |  |
| 2,5 | {orange Holmium Dust} |  |  |
| 4,5 | :gtceu:calcium_dust: Calcium Dust | 3,5 |  |
| 3,6 | Fluorinated Samaric Concentrate Dust | 3,5 |  |
| 5,6 | {green Samarium Ore Concentrate Dust} | ?4,6 |  |
| 3,7 | {green :gtceu:hydrofluoric_acid: Hydrofluoric Acid} | 4,6 |  |
| 5,7 | {green Samaric Rare Earth Concentrate Dust} | 4,6 |  |
| 6,5 | {orange :gtceu:fluorine: Fluorine} |  |  |

## Neodymium Rare Earth Concentrate

map:
| 7.5,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 7,5 8,5 | 2 Neodymium Rare Earth Concentrate Dust<br>2000 mB Hydrochloric Acid<br>→ Lanthanum Chloride Dust<br>→ Neodymium Oxide Dust<br>800 EU/t, 45 s |
| 7,4 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 6.75,3 7.25,3 | 4 Lanthanum Chloride Dust<br>→ Lanthanum Dust<br>→ 3000 mB Chlorine<br>60 EU/t, 1.5 s |
| 8,4 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 7.75,3 8.25,3 | 5 Neodymium Oxide Dust<br>→ 2 Neodymium Dust<br>→ 3000 mB Oxygen<br>60 EU/t, 1.65 s |
| 7.25,8 | {purple :gtceu:bastnasite: Bastnasite} | 7.5,7 |  |
| 7.75,8 | {purple Samarium Ore Concentrate} | 7.5,7 |  |
| 6.5,5 | {purple Beam Etching} |  |  |
| 6.75,3 | {orange :gtceu:lanthanum_dust: Lanthanum Dust} |  |  |
| 7.25,3 | {orange :gtceu:chlorine: Chlorine} |  |  |
| 7.75,3 | {orange :gtceu:neodymium_dust: Neodymium Dust} |  |  |
| 8.25,3 | {orange :gtceu:oxygen: Oxygen} |  |  |
| 7,6 | {green :gtceu:hydrochloric_acid: Hydrochloric Acid} | 7.5,6 |  |
| 7,5 | Lanthanum Chloride Dust | ?7,4 ?6.5,5 |  |
| 8,5 | Neodymium Oxide Dust | 8,4 |  |
| 7.5,7 | {green Neodymium Rare Earth Concentrate Dust} | 7.5,6 |  |

## Samarium Ore Concentrate

map:
| 4.5,1 | {blue :gtceu:iv_electrolyzer: Electrolyzer :iv:} | 3,1 3,2 4,3 | 6 Samarium Chloride-Sodium Chloride Blend Dust<br>Circuit 1<br>→ Samarium Dust<br>→ Sodium Dust<br>→ 2 Tiny Pile of Rarest Earth Residue Dust<br>→ 4000 mB Chlorine<br>7,680 EU/t, 20 ticks |
| 6.5,1 | {blue :gtceu:lv_mixer: Mixer :lv:} | 5.5,1 | 2 Samarium(III)-Chloride Dust<br>Salt<br>→ 3 Samarium Chloride-Sodium Chloride Blend Dust<br>30 EU/t, 5 s |
| 7,3 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | *7,2 5,3 | 5 Samarium(III) Oxalate Dust<br>6000 mB Hydrochloric Acid<br>→ 8 Samarium(III)-Chloride Dust<br>→ 6000 mB Carbon Monoxide<br>960 EU/t, 10 s |
| 2,4 | {blue :gtceu:hv_thermal_centrifuge: Thermal Centrifuge :hv:} | 3,4 3,3 | Thorium-Phosphate Concentrate Dust<br>→ Thorium Dust<br>→ Phosphate Dust<br>480 EU/t, 10 s |
| 5,4 | {blue :gtceu:ev_centrifuge: Centrifuge :ev:} | 4,4 4,3 | 6 Dephosphated Samarium Concentrate Dust<br>→ Samarium Dust<br>→ 2 Thorianite Dust<br>1,920 EU/t, 10 s |
| 7,5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 6,4 *7,4 3,6~0.2 | Circuit 13<br>2000 mB Diluted Samarium Rare Earth Solution<br>3000 mB Oxalic Acid<br>→ 5 Samarium(III) Oxalate Dust<br>→ 3 Dephosphated Samarium Concentrate Dust<br>→ 50 mB Muddy Samarium Rare Earth Solution<br>1,920 EU/t, 10 s |
| 6,6 | {blue Dissolution Tank :ev:} | *7,6 6,7 | Circuit 1<br>9000 mB Water<br>1000 mB Samarium Rare Earth Mud<br>→ Neodymium Rare Earth Concentrate Dust<br>→ 10,000 mB Diluted Samarium Rare Earth Solution<br>1,920 EU/t, 30 s |
| 4,6 | {blue Dissolution Tank :ev:} | *5,6 4,7 | Circuit 1<br>1000 mB Nitric Acid<br>1000 mB Muddy Samarium Rare Earth Solution<br>→ Cerium Dioxide Dust<br>→ Cerium-Rich Mixture Dust<br>→ 2000 mB Samarium Rare Earth Mud<br>1,920 EU/t, 10 s |
| 2,6 | {blue Digester :ev:} | *3,6 2,5 | 16 Samarium Ore Concentrate Dust<br>200 mB Nitric Acid<br>→ Thorium-Phosphate Concentrate Dust<br>→ 800 mB Muddy Samarium Rare Earth Solution<br>1,920 EU/t, 10 s |
| 7.5,1 | {blue Fluid Extractor :ulv:} | 7.5,-1 | Samarium(III)-Chloride Dust<br>→ 144 mB Molten Samarium(III)-Chloride<br>2 EU/t, 15 s |
| 6.5,-1 | {blue :gtceu:distillation_tower: Distillation Tower :zpm:} | 7,0 5.5,-1 | 9 Lanthanum Dust<br>5184 mB Molten Samarium(III)-Chloride<br>→ 36 Impure Lanthanum Chloride Dust<br>→ 2304 mB Molten Samarium<br>122,880 EU/t, 5 s |
| 4.5,-1 | {blue Industrial Centrifuge :ev:} | 3,-1 | 36 Impure Lanthanum Chloride Dust<br>→ 36 Lanthanum Chloride Dust<br>→ 5 Rarest Earth Residue Dust<br>1,920 EU/t, 5 s |
| 3,0 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 3,1 6,0 | 4 Lanthanum Chloride Dust<br>→ Lanthanum Dust<br>→ 3000 mB Chlorine<br>60 EU/t, 1.5 s |
| 5,7 | {purple :gtceu:cerium: Cerium} |  |  |
| 7,7 | {purple Neodymium Rare Earth Concentrate} |  |  |
| 3,1 | {orange :gtceu:chlorine: Chlorine} |  |  |
| 5.5,1 | Samarium Chloride-Sodium Chloride Blend Dust | 4.5,1 |  |
| 6,2 | {green :gtceu:salt: Salt} | 6.5,1 |  |
| 3,2 | {orange :gtceu:sodium_dust: Sodium Dust} |  |  |
| 7,2 | Samarium(III)-Chloride Dust | ?6.5,1 ?7.5,1 |  |
| 3,3 | {orange :gtceu:phosphate_dust: Phosphate Dust} |  |  |
| 4,3 | {orange :gtceu:samarium_dust: Samarium Dust} |  |  |
| 8,3 | {green :gtceu:hydrochloric_acid: Hydrochloric Acid} | 7,3 |  |
| 3,4 | {orange :gtceu:thorium_dust: Thorium Dust} |  |  |
| 4,4 | {orange Thorianite Dust} |  |  |
| 6,4 | Dephosphated Samarium Concentrate Dust | 5,4 |  |
| 7,4 | Samarium(III) Oxalate Dust | *7,3 |  |
| 5,3 | {orange :gtceu:carbon_monoxide: Carbon Monoxide} |  |  |
| 2,5 | Thorium-Phosphate Concentrate Dust | 2,4 |  |
| 8,5 | {green Oxalic Acid} | 7,5 |  |
| 1,6 | {green Samarium Ore Concentrate Dust} | *2,6 |  |
| 3,6 | Muddy Samarium Rare Earth Solution | *4,6 |  |
| 5,6 | Samarium Rare Earth Mud | *6,6 |  |
| 7,6 | Diluted Samarium Rare Earth Solution | *7,5 |  |
| 3,7 | {green :gtceu:nitric_acid: Nitric Acid} | 4,6 2,6 |  |
| 4,7 | Cerium Dioxide Dust | 5,7 |  |
| 6,7 | Neodymium Rare Earth Concentrate Dust | 7,7 |  |
| 7.5,-1 | Molten Samarium(III)-Chloride | 6.5,-1 |  |
| 5.5,-1 | Impure Lanthanum Chloride Dust | 4.5,-1 |  |
| 7,0 | {orange Molten Samarium} |  |  |
| 6,0 | :gtceu:lanthanum_dust: Lanthanum Dust | 6.5,-1 |  |
| 3,-1 | Lanthanum Chloride Dust | 3,0 |  |

## Samarium Ore Concentrate, the Simple Way

map:
| 2,1 | {blue :gtceu:lv_centrifuge: Centrifuge :lv:} | 1.5,2 3,1 | 5 Tricalcium Phosphate Dust<br>→ 3 Calcium Dust<br>→ 2 Phosphate Dust<br>10 EU/t, 31 s |
| 2,3 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 3,3 2.5,2 | 2 Samarium Ore Concentrate Dust<br>3 Calcium Dust<br>→ Dephosphated Samarium Concentrate Dust<br>→ 5 Tricalcium Phosphate Dust<br>1,920 EU/t, 15 s |
| 4,3 | {blue :gtceu:ev_centrifuge: Centrifuge :ev:} | 4,2 5,3 | 6 Dephosphated Samarium Concentrate Dust<br>→ Samarium Dust<br>→ 2 Thorianite Dust<br>1,920 EU/t, 10 s |
| 3,1 | {orange :gtceu:phosphate_dust: Phosphate Dust} |  |  |
| 1.5,2 | :gtceu:calcium_dust: Calcium Dust | 2,3 |  |
| 2.5,2 | :gtceu:tricalcium_phosphate_dust: Tricalcium Phosphate Dust | 2,1 |  |
| 4,2 | {orange Thorianite Dust} |  |  |
| 1,3 | {green Samarium Ore Concentrate Dust} | 2,3 |  |
| 3,3 | Dephosphated Samarium Concentrate Dust | 4,3 |  |
| 5,3 | {orange :gtceu:samarium_dust: Samarium Dust} |  |  |

{grey From the} [flowcharts of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E6%A8%A1%E6%9D%BF:FlowChart){grey , December 2026, redrawn. Shared under} [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}
