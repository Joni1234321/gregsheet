---
parent: gtnh/flowcharts
position: 6
---

# Platinum Group

## Overview

map:
| 1,0 | {purple :gtceu:platinum: Platinum} | 1,1 1,-1 *2,0 |  |
| 1,-2 | {purple :gtceu:palladium: Palladium} | 1,-3 |  |
| 3,0 | {purple Platinum Residue} | *2,-1 *3,-1 *4,-1 *5,-1 5,0 |  |
| 2,-2 | {purple :gtceu:rhodium: Rhodium} | 2,-3 |  |
| 3,-2 | {purple :gtceu:ruthenium: Ruthenium} | 3,-3 |  |
| 4,-2 | {purple :gtceu:osmium: Osmium} | 4,-3 |  |
| 5,-2 | {purple :gtceu:iridium: Iridium} | 5,-3 |  |
| 0,0 | {green Platinum Metallic Powder Dust} | *1,0 |  |
| 1,1 | {orange :gtceu:platinum_dust: Platinum Dust} |  |  |
| 1,-1 | Palladium Enriched Ammonia | 1,-2 |  |
| 2,0 | Platinum Residue Dust | *3,0 |  |
| 1,-3 | {orange :gtceu:palladium_dust: Palladium Dust} |  |  |
| 0,-2 | {green Palladium Metallic Powder Dust} | ?1,-2 |  |
| 2,-1 | Rhodium Sulfate Solution | 2,-2 |  |
| 3,-1 | Sodium Ruthenate Dust | 3,-2 |  |
| 4,-1 | :gtceu:acidic_osmium_solution: Acidic Osmium Solution | 4,-2 |  |
| 5,-1 | Iridium Dioxide Dust | 5,-2 |  |
| 2,-3 | {orange :gtceu:rhodium_dust: Rhodium Dust} |  |  |
| 3,-3 | {orange :gtceu:ruthenium_dust: Ruthenium Dust} |  |  |
| 4,-3 | {orange :gtceu:osmium_dust: Osmium Dust} |  |  |
| 5,-3 | {orange :gtceu:iridium_dust: Iridium Dust} |  |  |
| 3,1 | {green Leach Residue Dust} | ?3,0 |  |
| 4,1 | {green Rarest Metal Residue Dust} | ?3,0 |  |
| 5,1 | {green :gtceu:iridium_metal_residue_dust: Iridium Metal Residue Dust} | ?3,0 |  |
| 5,0 | {orange Sludge Dust Residue Dust} |  |  |

## Platinum

map:
| 3,6 | {blue :gtceu:lv_mixer: Mixer :lv:} | 4,6 | Circuit 1<br>3000 mB Hydrochloric Acid<br>1000 mB Nitric Acid<br>→ 4000 mB Aqua Regia<br>30 EU/t, 1.5 s |
| 5,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *5,5 6,6 | 9 Platinum Metallic Powder Dust<br>Circuit 9<br>18,000 mB Aqua Regia<br>→ Platinum Residue Dust<br>→ 18,000 mB Platinum Concentrate<br>30 EU/t, 112.5 s |
| 3,4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 3,5 | Circuit 24<br>2000 mB Nitrogen Dioxide<br>1000 mB Oxygen<br>1000 mB Water<br>→ 2000 mB Nitric Acid<br>30 EU/t, 16 s |
| 7,6 | {purple Platinum Residue} |  |  |
| 5,4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 4,3 *5,3 4,4 4,5 6,4 | Circuit 1<br>4000 mB Platinum Concentrate<br>400 mB Ammonium Chloride<br>→ 16 Tiny Pile of Platinum Salt Dust<br>→ 4 Tiny Pile of Reprecipitated Platinum Dust<br>→ 400 mB Palladium Enriched Ammonia<br>→ 1000 mB Nitrogen Dioxide<br>→ 3000 mB Hydrochloric Acid<br>30 EU/t, 64 s |
| 7,4 | {purple :gtceu:palladium: Palladium} |  |  |
| 1,3 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | 5,7~0.5 1,2 | Refined Platinum Salt Dust<br>Circuit 1<br>→ Platinum Metallic Powder Dust<br>→ 87 mB Chlorine<br>120 EU/t, 10 s |
| 3,3 | {blue :gtceu:lv_sifter: Sifter :lv:} | 2,3 | Platinum Salt Dust<br>→ Refined Platinum Salt Dust<br>30 EU/t, 30 s |
| 5,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *5,1 4,1 | 4 Reprecipitated Platinum Dust<br>Calcium Dust<br>→ 2 Platinum Dust<br>→ 3 Calcium Chloride Dust<br>30 EU/t, 1.5 s |
| 3,2 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 1,2 4,2 | 3 Calcium Chloride Dust<br>→ Calcium Dust<br>→ 2000 mB Chlorine<br>60 EU/t, 18 ticks |
| 5,7 | {yellow Platinum Metallic Powder Dust} | *5,6 |  |
| 4,6 | :gtceu:aqua_regia: Aqua Regia | 5,6 |  |
| 6,6 | {orange Platinum Residue Dust} | 7,6 |  |
| 2,5 | {green :gtceu:oxygen: Oxygen} | 3,4 |  |
| 3,5 | :gtceu:nitric_acid: Nitric Acid | 3,6 |  |
| 4,5 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 3,6 |  |
| 5,5 | Platinum Concentrate | *5,4 |  |
| 6,5 | {green Ammonium Chloride} | 5,4 |  |
| 2,4 | {green :minecraft:water: Water} | 3,4 |  |
| 4,4 | :gtceu:nitrogen_dioxide: Nitrogen Dioxide | 3,4 |  |
| 6,4 | {orange Palladium Enriched Ammonia} | 7,4 |  |
| 2,3 | Refined Platinum Salt Dust | 1,3 |  |
| 4,3 | Platinum Salt Dust | 3,3 |  |
| 5,3 | Reprecipitated Platinum Dust | *5,2 |  |
| 1,2 | {orange :gtceu:chlorine: Chlorine} |  |  |
| 4,2 | :gtceu:calcium_dust: Calcium Dust | 5,2 |  |
| 5,1 | {orange :gtceu:platinum_dust: Platinum Dust} |  |  |
| 4,1 | :gtceu:calcium_chloride_dust: Calcium Chloride Dust | 3,2 |  |

## Palladium

map:
| 2,5 | {purple :gtceu:platinum: Platinum} | *2,4 |  |
| 4,2 | {blue :gtceu:lv_sifter: Sifter :lv:} | 3,3 | Palladium Salt Dust<br>→ Palladium Metallic Powder Dust<br>30 EU/t, 30 s |
| 3,4 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | ?2,4 | Palladium Metallic Powder Dust<br>Circuit 1<br>1000 mB Ammonia<br>→ 1000 mB Palladium Enriched Ammonia<br>30 EU/t, 12.5 s |
| 2,3 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | *2,2 3,2 | 9 Palladium Metallic Powder Dust<br>Circuit 9<br>9000 mB Palladium Enriched Ammonia<br>→ 16 Palladium Salt Dust<br>→ 2 Reprecipitated Palladium Dust<br>30 EU/t, 112.5 s |
| 2,1 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | *2,0 1,0 0,0 | 4 Reprecipitated Palladium Dust<br>4000 mB Formic Acid<br>→ 2 Palladium Dust<br>→ 4000 mB Ammonia<br>→ 1000 mB Ethylene<br>→ 1000 mB Water<br>30 EU/t, 12.5 s |
| 0,2 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | 1,2 -1,1.6~0.3 | Circuit 1<br>1000 mB Sulfuric Acid<br>2000 mB Sodium Formate<br>→ 7 Sodium Sulfate Dust<br>→ 2000 mB Formic Acid<br>30 EU/t, 15 ticks |
| -2,2 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | -1,2.4~0.3 -1.6,3~-0.3 | 7 Sodium Sulfate Dust<br>2000 mB Hydrogen<br>→ 2 Sodium Dust<br>→ 1000 mB Sulfuric Acid<br>30 EU/t, 1.5 s |
| -2,4 | {blue Chemical Bath or Reactor} | -1,4 -2.4,3~-0.3 | Sodium Dust<br>1000 mB Water<br>→ 3 Sodium Hydroxide Dust<br>→ 1000 mB Hydrogen<br>4 EU/t, 5 s |
| 0,4 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | 0,3 | 3 Sodium Hydroxide Dust<br>1000 mB Carbon Monoxide<br>→ 1000 mB Sodium Formate<br>30 EU/t, 15 ticks |
| 2,4 | {green Palladium Enriched Ammonia} | *2,3 |  |
| 4,4 | {green :gtceu:ammonia: Ammonia} | ?3,4 |  |
| 3,3 | {yellow Palladium Metallic Powder Dust} | ?3,4 2,3 |  |
| 3,2 | Palladium Salt Dust | 4,2 |  |
| 2,2 | Reprecipitated Palladium Dust | *2,1 |  |
| 1,2 | :gtceu:formic_acid: Formic Acid | 2,1 |  |
| 0,0 | {orange :gtceu:ethylene: Ethylene} |  |  |
| 1,0 | {orange :gtceu:ammonia: Ammonia} |  |  |
| 2,0 | {orange :gtceu:palladium_dust: Palladium Dust} |  |  |
| 0,3 | Sodium Formate | 0,2 |  |
| -1,1.6 | Sodium Sulfate Dust | -2,2~0.3 |  |
| -1,2.4 | :gtceu:sulfuric_acid: Sulfuric Acid | 0,2~0.3 |  |
| -1.6,3 | :gtceu:sodium_dust: Sodium Dust | -2,4~-0.3 |  |
| -2.4,3 | :gtceu:hydrogen: Hydrogen | -2,2~-0.3 |  |
| -2,5 | {green :minecraft:water: Water} | -2,4 |  |
| -1,4 | :gtceu:sodium_hydroxide_dust: Sodium Hydroxide Dust | 0,4 |  |
| 0,5 | {green :gtceu:carbon_monoxide: Carbon Monoxide} | 0,4 |  |

## Platinum Residue

map:
| -11,0 | {purple :gtceu:platinum: Platinum} | *-10,0 |  |
| -9,-5 | {purple :gtceu:rhodium: Rhodium} |  |  |
| -5,0 | {purple :gtceu:ruthenium: Ruthenium} |  |  |
| -5,-2 | {purple :gtceu:osmium: Osmium} |  |  |
| -5,-4 | {purple :gtceu:iridium: Iridium} |  |  |
| -11,-1 | {blue Fluid Extractor :ulv:} | -10,-1 | Potassium Disulfate Dust<br>→ 144 mB Molten Potassium Disulfate<br>2 EU/t, 15 s |
| -12,-2 | {blue :gtceu:mv_chemical_reactor: Chemical Reactor :mv:} | -12,-1 | 2 Potassium Dust<br>2 Sulfur Dust<br>7000 mB Oxygen<br>→ 11 Potassium Disulfate Dust<br>90 EU/t, 2.1 s |
| -12,-4 | {blue Macerator :ulv:} | -12,-3 | Potassium Ingot<br>→ Potassium Dust<br>4 EU/t, 1.95 s |
| -10,-4 | {blue Fluid Solidifier :ulv:} | -11,-4 | Mold (Ingot)<br>144 mB Molten Potassium<br>→ Potassium Ingot<br>8 EU/t, 1.6 s |
| -9,-2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | -8,0 -10,-3 -9,-4 | Circuit 3<br>36,000 mB Water<br>39,600 mB Rhodium Sulfate<br>→ 4 Leach Residue Dust<br>→ 7200 mB Molten Potassium<br>→ 39,600 mB Rhodium Sulfate Solution<br>30 EU/t, 60 s |
| -9,0 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | *-8,0 -9,-1 | Platinum Residue Dust<br>Circuit 11<br>360 mB Molten Potassium Disulfate<br>→ Leach Residue Dust<br>→ 360 mB Rhodium Sulfate<br>120 EU/t, 10 s |
| -7,0 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | *-7,-1 -6,0 -6,-1 | 10 Leach Residue Dust<br>10 Saltpeter Dust<br>1000 mB Salt Water<br>→ 3 Sodium Ruthenate Dust<br>→ 6 Rarest Metal Residue Dust<br>→ 1000 mB Steam<br>120 EU/t, 10 s |
| -7,-2 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | *-7,-3 -6,-2 | 2 Rarest Metal Residue Dust<br>Circuit 11<br>500 mB Hydrochloric Acid<br>→ Iridium Metal Residue Dust<br>→ 1000 mB Acidic Osmium Solution<br>120 EU/t, 5 s |
| -7,-4 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | *-7,-5 -6,-4 | Iridium Metal Residue Dust<br>Circuit 1<br>→ Sludge Dust Residue Dust<br>→ Iridium Dioxide Dust<br>120 EU/t, 10 s |
| -7,-6 | {blue :gtceu:lv_centrifuge: Centrifuge :lv:} | -6,-5 *-6,-6 | 5 Sludge Dust Residue Dust<br>→ 3 Silicon Dioxide Dust<br>→ 2 Gold Dust<br>10 EU/t, 2.25 s |
| -10,0 | {green Platinum Residue Dust} | *-9,0 |  |
| -10,-1 | Molten Potassium Disulfate | -9,0 |  |
| -12,-1 | Potassium Disulfate Dust | -11,-1 |  |
| -9,-1 | :gtceu:rhodium_sulfate: Rhodium Sulfate | -9,-2 |  |
| -10,-2 | {green :minecraft:water: Water} | -9,-2 |  |
| -10,-3 | Molten Potassium | -10,-4 |  |
| -11,-4 | Potassium Ingot | -12,-4 |  |
| -12,-3 | :gtceu:potassium_dust: Potassium Dust | -12,-2 |  |
| -9,-4 | {orange Rhodium Sulfate Solution} | -9,-5 |  |
| -11,-3 | {green :gtceu:sulfur_dust: Sulfur Dust} | -12,-2 |  |
| -11,-2 | {green :gtceu:oxygen: Oxygen} | -12,-2 |  |
| -8,0 | Leach Residue Dust | *-7,0 |  |
| -8,1 | {green :gtceu:saltpeter_dust: Saltpeter Dust} | -7,0 |  |
| -7,1 | {green :gtceu:salt_water: Salt Water} | -7,0 |  |
| -6,-1 | {orange :gtceu:steam: Steam} |  |  |
| -6,0 | {orange Sodium Ruthenate Dust} | -5,0 |  |
| -8,-2 | {green :gtceu:hydrochloric_acid: Hydrochloric Acid} | -7,-2 |  |
| -7,-1 | Rarest Metal Residue Dust | *-7,-2 |  |
| -6,-2 | {orange :gtceu:acidic_osmium_solution: Acidic Osmium Solution} | -5,-2 |  |
| -7,-3 | :gtceu:iridium_metal_residue_dust: Iridium Metal Residue Dust | *-7,-4 |  |
| -6,-4 | {orange Iridium Dioxide Dust} | -5,-4 |  |
| -7,-5 | Sludge Dust Residue Dust | *-7,-6 |  |
| -6,-6 | {orange :gtceu:gold_dust: Gold Dust} |  |  |
| -6,-5 | {orange :gtceu:silicon_dioxide_dust: Silicon Dioxide Dust} |  |  |

## Rhodium

map:
| -3,0 | {purple Platinum Residue} | *-2,0 |  |
| -1,0 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | -1.67,1~0.4 *0,0 | Zinc Dust<br>1000 mB Rhodium Sulfate Solution<br>→ 6 Zinc Sulfate Dust<br>→ Crude Rhodium Metal Dust<br>30 EU/t, 15 s |
| -1,2 | {blue Chemical Reactor :ulv:} | -0.33,1~0.4 0,2 | 6 Zinc Sulfate Dust<br>2000 mB Hydrogen<br>→ Zinc Dust<br>→ 1000 mB Sulfuric Acid<br>7 EU/t, 1.5 s |
| 1,0 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | *2,0 | Crude Rhodium Metal Dust<br>Salt<br>1000 mB Chlorine<br>→ 3 Rhodium Salt Dust<br>120 EU/t, 15 s |
| 3,0 | {blue :gtceu:lv_mixer: Mixer :lv:} | *4,0 | Rhodium Salt Dust<br>200 mB Water<br>→ 200 mB Rhodium Salt Solution<br>30 EU/t, 1.5 s |
| 5,0 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | *5,-1 3,1~-0.2 | 5 Sodium Nitrate Dust<br>Circuit 1<br>1000 mB Rhodium Salt Solution<br>→ Rhodium Nitrate Dust<br>→ 2 Salt<br>30 EU/t, 15 s |
| 5,-2 | {blue :gtceu:lv_sifter: Sifter :lv:} | *4,-2 | Rhodium Nitrate Dust<br>→ Rhodium Filter Cake Dust<br>30 EU/t, 30 s |
| 3,-2 | {blue :gtceu:lv_mixer: Mixer :lv:} | *2,-2 | Rhodium Filter Cake Dust<br>1000 mB Water<br>→ 1000 mB Rhodium Filter Cake Solution<br>30 EU/t, 15 s |
| 1,-2 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | *0,-2 | 1000 mB Rhodium Filter Cake Solution<br>→ Reprecipitated Rhodium Dust<br>30 EU/t, 15 s |
| -1,-2 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | *-2,-2 -2,-3 0,-1 | Reprecipitated Rhodium Dust<br>1000 mB Hydrochloric Acid<br>→ Rhodium Dust<br>→ 1000 mB Chlorine<br>→ 1000 mB Ammonia<br>30 EU/t, 15 s |
| 4,2 | {blue :gtceu:mv_chemical_reactor: Chemical Reactor :mv:} | 5,1 5,2 | Sodium Dust<br>1000 mB Nitric Acid<br>→ 5 Sodium Nitrate Dust<br>→ 1000 mB Hydrogen<br>60 EU/t, 8 ticks |
| -2,0 | {green Rhodium Sulfate Solution} | *-1,0 |  |
| -0.33,1 | :gtceu:zinc_dust: Zinc Dust | -1,0~0.4 |  |
| -1.67,1 | Zinc Sulfate Dust | -1,2~0.4 |  |
| -2,2 | {green :gtceu:hydrogen: Hydrogen} | -1,2 |  |
| 0,2 | {orange :gtceu:sulfuric_acid: Sulfuric Acid} |  |  |
| 0,0 | Crude Rhodium Metal Dust | *1,0 |  |
| 2,0 | Rhodium Salt Dust | *3,0 |  |
| 4,0 | Rhodium Salt Solution | *5,0 |  |
| 5,-1 | Rhodium Nitrate Dust | *5,-2 |  |
| 4,-2 | Rhodium Filter Cake Dust | *3,-2 |  |
| 2,-2 | Rhodium Filter Cake Solution | *1,-2 |  |
| 0,-2 | Reprecipitated Rhodium Dust | *-1,-2 |  |
| -2,-2 | {orange :gtceu:rhodium_dust: Rhodium Dust} |  |  |
| 3,1 | {yellow :gtceu:salt: Salt} | 1,0~-0.2 |  |
| 0,-1 | {yellow :gtceu:chlorine: Chlorine} | 1,0 |  |
| 3,-1 | {green :minecraft:water: Water} | 3,0 3,-2 |  |
| 3,3 | {green :gtceu:sodium_dust: Sodium Dust} | 4,2 |  |
| 3,2 | {green :gtceu:nitric_acid: Nitric Acid} | 4,2 |  |
| 5,2 | {orange :gtceu:hydrogen: Hydrogen} |  |  |
| 5,1 | Sodium Nitrate Dust | 5,0 |  |
| -2,-1 | {green :gtceu:hydrochloric_acid: Hydrochloric Acid} | -1,-2 |  |
| -2,-3 | {orange :gtceu:ammonia: Ammonia} |  |  |

## Ruthenium

map:
| -1,0 | {purple Platinum Residue} | *0,0 |  |
| 1,0 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *2,0 | 6 Sodium Ruthenate Dust<br>3000 mB Chlorine<br>→ 9000 mB Ruthenium Tetroxide Solution<br>30 EU/t, 15 s |
| 3,0 | {blue :gtceu:hv_fluid_heater: Fluid Heater :hv:} | *4,0 | 1000 mB Ruthenium Tetroxide Solution<br>→ 2000 mB Hot Ruthenium Tetroxide Solution<br>480 EU/t, 15 s |
| 4,-1 | {blue :gtceu:distillation_tower: Distillation Tower :hv:} | *4,-2 5,-1 | 9000 mB Hot Ruthenium Tetroxide Solution<br>→ 6 Salt<br>→ 1800 mB Water<br>→ 7200 mB Ruthenium Tetroxide<br>480 EU/t, 75 s |
| 1,-2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *0,-2 1,-1 | Ruthenium Tetroxide Dust<br>6000 mB Hydrochloric Acid<br>→ Ruthenium Dust<br>→ 2000 mB Water<br>→ 6000 mB Chlorine<br>30 EU/t, 15 s |
| 3,-2 | {blue :gtceu:lv_fluid_solidifier: Fluid Solidifier :lv:} | *2,-2 | Circuit 1<br>1000 mB Ruthenium Tetroxide<br>→ Ruthenium Tetroxide Dust<br>64 EU/t, 8.25 s |
| 0,0 | {green Sodium Ruthenate Dust} | *1,0 |  |
| 2,0 | Ruthenium Tetroxide Solution | *3,0 |  |
| 4,0 | Hot Ruthenium Tetroxide Solution | *4,-1 |  |
| 4,-2 | Ruthenium Tetroxide | *3,-2 |  |
| 5,-1 | {orange :gtceu:salt: Salt} |  |  |
| 2,-2 | :gtceu:ruthenium_tetroxide_dust: Ruthenium Tetroxide Dust | *1,-2 |  |
| 1,-3 | {green :gtceu:hydrochloric_acid: Hydrochloric Acid} | 1,-2 |  |
| 0,-2 | {orange :gtceu:ruthenium_dust: Ruthenium Dust} |  |  |
| 1,-1 | {yellow :gtceu:chlorine: Chlorine} | 1,0 |  |

## Osmium

map:
| -1,1 | {purple Platinum Residue} | *0,1 |  |
| 1,1 | {blue :gtceu:distillation_tower: Distillation Tower :iv:} | *2,1 2,0 | 1000 mB Acidic Osmium Solution<br>→ 100 mB Osmium Solution<br>→ 900 mB Water<br>7,680 EU/t, 7.5 s |
| 3,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *4,1 2,0 3,0 | 6000 mB Hydrochloric Acid<br>1000 mB Osmium Solution<br>→ Osmium Dust<br>→ 2000 mB Water<br>→ 7000 mB Chlorine<br>30 EU/t, 15 s |
| 0,1 | {green :gtceu:acidic_osmium_solution: Acidic Osmium Solution} | *1,1 |  |
| 2,1 | Osmium Solution | *3,1 |  |
| 2,0 | {orange :minecraft:water: Water} |  |  |
| 4,1 | {orange :gtceu:osmium_dust: Osmium Dust} |  |  |
| 3,2 | {green :gtceu:hydrochloric_acid: Hydrochloric Acid} | 3,1 |  |
| 3,0 | {orange :gtceu:chlorine: Chlorine} |  |  |

## Iridium

map:
| -1,2 | {purple Platinum Residue} | *0,2 |  |
| 5,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 5,1 *6,2 5.5,3~-0.3 | Iridium Chloride Dust<br>Calcium Dust<br>→ Metallic Sludge Dust Residue Dust<br>→ Iridium Dust<br>→ 3000 mB Calcium Chloride<br>1,920 EU/t, 15 s |
| 5,0 | {blue Industrial Centrifuge :lv:} | 6,0 6,1 | 2 Metallic Sludge Dust Residue Dust<br>→ Nickel Dust<br>→ Copper Dust<br>10 EU/t, 1.5 s |
| 3,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *4,2 2.5,1~-0.3 | 3000 mB Ammonium Chloride<br>1000 mB Acidic Iridium Solution<br>→ Iridium Chloride Dust<br>→ 3000 mB Ammonia<br>30 EU/t, 15 s |
| 1,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *2,2 | Iridium Dioxide Dust<br>1000 mB Hydrochloric Acid<br>→ 1000 mB Acidic Iridium Solution<br>30 EU/t, 15 s |
| 5,4 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 6,4 4.5,3~-0.3 | 3000 mB Calcium Chloride<br>→ Calcium Dust<br>→ 2000 mB Chlorine<br>120 EU/t, 2 s |
| 3,0 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 3.5,1~-0.3 | Circuit 1<br>1000 mB Hydrochloric Acid<br>1000 mB Ammonia<br>→ 1000 mB Ammonium Chloride<br>30 EU/t, 15 ticks |
| 6,2 | {orange :gtceu:iridium_dust: Iridium Dust} |  |  |
| 5,1 | Metallic Sludge Dust Residue Dust | 5,0 |  |
| 6,4 | {orange :gtceu:chlorine: Chlorine} |  |  |
| 5.5,3 | Calcium Chloride | 5,4~-0.3 |  |
| 4.5,3 | :gtceu:calcium_dust: Calcium Dust | 5,2~-0.3 |  |
| 4,2 | :gtceu:iridium_chloride_dust: Iridium Chloride Dust | *5,2 |  |
| 6,1 | {orange :gtceu:nickel_dust: Nickel Dust} |  |  |
| 6,0 | {orange :gtceu:copper_dust: Copper Dust} |  |  |
| 2.5,1 | :gtceu:ammonia: Ammonia | 3,0~-0.3 |  |
| 3.5,1 | Ammonium Chloride | 3,2~-0.3 |  |
| 2,2 | Acidic Iridium Solution | *3,2 |  |
| 1,0 | {green :gtceu:hydrochloric_acid: Hydrochloric Acid} | 1,2 3,0 |  |
| 0,2 | {green Iridium Dioxide Dust} | *1,2 |  |

{grey From the} [flowcharts of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E6%A8%A1%E6%9D%BF:FlowChart){grey , December 2026, redrawn. Shared under} [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}
