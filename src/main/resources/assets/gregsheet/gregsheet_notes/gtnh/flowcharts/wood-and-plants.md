---
parent: gtnh/flowcharts
position: 2
---

# Wood and Plants

## Benzene

map:
| 1,0 | {blue :gtceu:pyrolyse_oven: Pyrolyse Oven :mv:} | *2,0 1,-1 | 16 Spruce Wood<br>Circuit 9<br>→ 20 Charcoal<br>→ 1500 mB Wood Tar<br>60 EU/t, 32 s |
| 2,-1 | {blue Fluid Extractor :lv:} | 2,0 2,-2 | Charcoal<br>→ Ashes<br>→ 100 mB Wood Tar<br>15 EU/t, 1.5 s |
| 3,0 | {blue :gtceu:mv_distillery: Distillery :mv:} | *4,0 | Circuit 3<br>100 mB Wood Tar<br>→ 40 mB Benzene<br>64 EU/t, 8 ticks |
| 0,0 | {green :minecraft:spruce_log: Spruce Wood} | *1,0 |  |
| 1,1 | {green :gtceu:nitrogen: Nitrogen} | ?1,0 |  |
| 1,-1 | :minecraft:charcoal: Charcoal | 2,-1 |  |
| 2,-2 | {orange :gtceu:ash_dust: Ashes} |  |  |
| 2,0 | :gtceu:wood_tar: Wood Tar | *3,0 |  |
| 4,0 | {orange :gtceu:benzene: Benzene} |  |  |

## Wood Distillation

map:
| 1,2 | {blue :gtceu:pyrolyse_oven: Pyrolyse Oven :mv:} | *2,2 2,1 | 16 Spruce Wood<br>Circuit 3<br>→ 20 Charcoal<br>→ 4000 mB Charcoal Byproducts<br>60 EU/t, 25.6 s |
| 3,1 | {blue Fluid Extractor :lv:} | 4,1 3,0 | Charcoal<br>→ Ashes<br>→ 100 mB Wood Tar<br>15 EU/t, 1.5 s |
| 3,2 | {blue :gtceu:distillation_tower: Distillation Tower :hv:} | *4,1 4,4 *4,3 *4,2 | Circuit 1<br>1000 mB Charcoal Byproducts<br>→ Small Pile of Charcoal Dust<br>→ 250 mB Wood Tar<br>→ 400 mB Wood Vinegar<br>→ 250 mB Wood Gas<br>→ 100 mB 1,2-Dimethylbenzene<br>256 EU/t, 2 s |
| 5,2 | {blue :gtceu:distillation_tower: Distillation Tower :hv:} | 6,3 *6,2 | Circuit 1<br>1000 mB Wood Tar<br>→ 250 mB Creosote Oil<br>→ 100 mB Phenol<br>→ 400 mB Benzene<br>→ 100 mB Toluene<br>→ 150 mB 1,2-Dimethylbenzene<br>256 EU/t, 2 s |
| 0,2 | {green :minecraft:spruce_log: Spruce Wood} | *1,2 |  |
| 1,3 | {green :gtceu:nitrogen: Nitrogen} | ?1,2 |  |
| 2,1 | :minecraft:charcoal: Charcoal | 3,1 |  |
| 2,2 | :gtceu:charcoal_byproducts: Charcoal Byproducts | *3,2 |  |
| 3,0 | {orange :gtceu:ash_dust: Ashes} |  |  |
| 4,1 | :gtceu:wood_tar: Wood Tar | *5,2 |  |
| 4,2 | :gtceu:wood_vinegar: Wood Vinegar | *5,2 |  |
| 4,3 | :gtceu:wood_gas: Wood Gas | *5,2 |  |
| 4,4 | {orange :gtceu:dimethylbenzene: 1,2-Dimethylbenzene} |  |  |
| 6,2 | {orange :gtceu:benzene: Benzene} |  |  |
| 6,3 | {orange :gtceu:ethanol: Ethanol} |  |  |

## Biodiesel

map:
| 1,0 | {blue Fluid Extractor :lv:} | *2,0 | Goldfish<br>→ Quicksilver Drop<br>→ 100 mB Fish Oil<br>7 EU/t, 16 ticks |
| 3,0 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *4,0 4,-1 | Sodium Hydroxide Dust<br>54,000 mB Fish Oil<br>9000 mB Methanol<br>→ 54,000 mB Bio Diesel<br>→ 9000 mB Glycerol<br>30 EU/t, 270 s |
| 4,-2 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 3,-2 3,-1 3,-3 | 1000 mB Glycerol<br>→ 3 Carbon Dust<br>→ 3000 mB Oxygen<br>→ 8000 mB Hydrogen<br>90 EU/t, 16.8 s |
| 2,-2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | 2,-1 | Carbon Dust<br>Circuit 23<br>4000 mB Hydrogen<br>1000 mB Oxygen<br>→ 1000 mB Methanol<br>96 EU/t, 16 s |
| -2,1 | {blue :gtceu:lv_chemical_bath: Chemical Bath :lv:} | -1,1 | Salty Root<br>Circuit 1<br>100 mB Water<br>→ Salt<br>→ Rock Salt<br>→ Saltpeter Dust<br>30 EU/t, 5 s |
| 0,1 | {blue :gtceu:lv_electrolyzer: Electrolyzer :lv:} | 1,1 | 2 Salt<br>→ Sodium Dust<br>→ 1000 mB Chlorine<br>30 EU/t, 16 s |
| 2,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 3,1 | Sodium Dust<br>Circuit 1<br>1000 mB Water<br>→ 3 Sodium Hydroxide Dust<br>→ 1000 mB Hydrogen<br>30 EU/t, 10 s |
| 0,0 | {green Goldfish} | *1,0 |  |
| 2,0 | :gtceu:fish_oil: Fish Oil | *3,0 |  |
| 2,-1 | :gtceu:methanol: Methanol | 3,0 |  |
| 3,1 | :gtceu:sodium_hydroxide_dust: Sodium Hydroxide Dust | 3,0 |  |
| 3,-1 | :gtceu:carbon_dust: Carbon Dust | 2,-2 |  |
| 3,-2 | :gtceu:hydrogen: Hydrogen | 2,-2 |  |
| 3,-3 | :gtceu:oxygen: Oxygen | 2,-2 |  |
| 4,0 | {orange :gtceu:bio_diesel: Bio Diesel} |  |  |
| 4,-1 | {yellow :gtceu:glycerol: Glycerol} | 4,-2 |  |
| -2,2 | {green Salty Root} | -2,1 |  |
| -1,1 | Salt | 0,1 |  |
| 1,1 | :gtceu:sodium_dust: Sodium Dust | 2,1 |  |
| 0,2 | {green :minecraft:water: Water} | -2,1 2,1 |  |

## Green Cetane-Boosted Diesel

map:
| 2,1 | {blue :gtceu:distillation_tower: Distillation Tower :hv:} | *3,2 3,3 3,0 *3,1 3,-1 | Circuit 1<br>1000 mB Wood Vinegar<br>→ 100 mB Acetic Acid<br>→ 500 mB Water<br>→ 10 mB Ethanol<br>→ 300 mB Methanol<br>→ 50 mB Acetone<br>→ 10 mB Methyl Acetate<br>256 EU/t, 2 s |
| 4,1.5 | {blue :gtceu:distillation_tower: Distillation Tower :ev:} | *5,1 5,2 | 1000 mB Acetone<br>→ 1000 mB Ethenone<br>→ 1000 mB Methane<br>640 EU/t, 4 s |
| 4,0.5 | {blue :gtceu:hv_distillery: Distillery :hv:} | *5,1 | Circuit 1<br>40 mB Acetone<br>→ 40 mB Ethenone<br>160 EU/t, 6 ticks |
| 6,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | *7,1 | 8000 mB Nitric Acid<br>1000 mB Ethenone<br>→ 9000 mB Water<br>→ 2000 mB Tetranitromethane<br>120 EU/t, 24 s |
| 8,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *9,1 | Circuit 24<br>10,000 mB Bio Diesel<br>400 mB Tetranitromethane<br>→ 9000 mB Cetane-Boosted Diesel<br>480 EU/t, 6 s |
| 6,3 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | *8,3 7,4 | Sodium Hydroxide Dust<br>54,000 mB Seed Oil<br>9000 mB Methanol<br>→ 54,000 mB Bio Diesel<br>→ 9000 mB Glycerol<br>30 EU/t, 270 s |
| 5,-0.5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | 5,1 6,-1.5 | Circuit 1<br>1000 mB Sulfuric Acid<br>1000 mB Acetic Acid<br>→ 1000 mB Diluted Sulfuric Acid<br>→ 1000 mB Ethenone<br>120 EU/t, 8 s |
| 5,-1.5 | {blue :gtceu:lv_distillery: Distillery :lv:} | 4,-1.5 | Circuit 1<br>60 mB Diluted Sulfuric Acid<br>→ 40 mB Sulfuric Acid<br>30 EU/t, 1.2 s |
| 1,1 | {green :gtceu:wood_vinegar: Wood Vinegar} | *2,1 |  |
| 3,1 | :gtceu:acetone: Acetone | *4,1.5 *4,0.5 |  |
| 3,0 | :gtceu:acetic_acid: Acetic Acid | 5,-0.5 |  |
| 3,-1 | {orange :gtceu:methyl_acetate: Methyl Acetate} |  |  |
| 3,2 | :gtceu:methanol: Methanol | *6,3 |  |
| 3,3 | :gtceu:ethanol: Ethanol | 6,3 |  |
| 5,1 | :gtceu:ethenone: Ethenone | *6,1 |  |
| 7,1 | :gtceu:tetranitromethane: Tetranitromethane | *8,1 |  |
| 9,1 | {orange :gtceu:cetane_boosted_diesel: Cetane-Boosted Diesel} |  |  |
| 5,2 | {orange :gtceu:methane: Methane} |  |  |
| 7,2 | {green :gtceu:nitric_acid: Nitric Acid} | *6,1 |  |
| 8,3 | :gtceu:bio_diesel: Bio Diesel | *8,1 |  |
| 5,4 | {green :gtceu:seed_oil: Seed Oil} | *6,3 |  |
| 6,4 | {green :gtceu:sodium_hydroxide_dust: Sodium Hydroxide Dust} | *6,3 |  |
| 7,4 | {orange :gtceu:glycerol: Glycerol} |  |  |
| 4,-1.5 | {yellow :gtceu:sulfuric_acid: Sulfuric Acid} | 5,-0.5 |  |
| 6,-1.5 | :gtceu:diluted_sulfuric_acid: Diluted Sulfuric Acid | 5,-1.5 |  |

## Fermented Biomass

map:
| 1,0 | {blue :gtceu:lv_compressor: Compressor :lv:} | *2,0 | 8 Spruce Sapling<br>→ Plant Ball<br>2 EU/t, 15 s |
| 3,0 | {blue :gtceu:lv_macerator: Macerator :lv:} | *4,0 | 2 Plant Ball<br>→ Plant Mass<br>30 EU/t, 10 s |
| 5,0 | {blue :gtceu:lv_centrifuge: Centrifuge :lv:} | *6,0 | Plant Mass<br>→ Bio Chaff<br>4 EU/t, 15 s |
| 9,0 | {blue Industrial Coke Oven :lv:} | *10,0 | Circuit 2<br>1000 mB Biomass<br>→ 1000 mB Fermented Biomass<br>10 EU/t, 4 s |
| 6,-1 | {blue :gtceu:lv_chemical_bath: Chemical Bath :lv:} | *7,-1 | Bio Chaff<br>750 mB Water<br>→ 8 Mulch<br>→ 4 Mulch<br>30 EU/t, 25 s |
| 4,-1.5 | {blue :gtceu:lv_mixer: Mixer :lv:} | 7,-2 | Dirt<br>Podzol<br>4 Wheat<br>Circuit 2<br>100 mB Water<br>→ Compost<br>15 EU/t, 10 s |
| 8,-1 | {blue Industrial Coke Oven :lv:} | *8,0 | 32 Mulch<br>Circuit 1<br>4000 mB Water<br>→ 5000 mB Biomass<br>10 EU/t, 36 s |
| 7,1 | {blue Industrial Coke Oven :lv:} | 10,0~0.3 | Bio Chaff<br>Circuit 2<br>1500 mB Water<br>→ 1500 mB Fermented Biomass<br>10 EU/t, 8 s |
| 1,1 | {green :minecraft:spruce_sapling: Spruce Sapling} | ?1,0 |  |
| 1,-1 | {green :minecraft:wheat: Wheat} | ?1,0 4,-1.5 |  |
| 2,0 | :gtceu:plant_ball: Plant Ball | *3,0 |  |
| 1,-2 | {green :minecraft:dirt: Dirt} | 4,-1.5 |  |
| 4,0 | Plant Mass | *5,0 |  |
| 5,-1 | {green :minecraft:water: Water} | 6,-1 4,-1.5 |  |
| 6,0 | :gtceu:bio_chaff: Bio Chaff | *6,-1 ?7,1 |  |
| 7,0 | {green :minecraft:water: Water} | 8,-1 7,1 |  |
| 8,0 | :gtceu:biomass: Biomass | *9,0 |  |
| 7,-1 | :gtceu:bio_chaff: Mulch | *8,-1 |  |
| 7,-2 | Compost | ?8,-1 |  |
| 10,0 | {orange :gtceu:fermented_biomass: Fermented Biomass} |  |  |

## Pine Oil

map:
| 0,1 | {blue Tree Growth Simulator} | 0,0 |  |
| 1,0 | {blue Chemical Plant :mv:} | 2,0 | Pine Log<br>Circuit 14<br>→ 64 Crushed Pine Materials<br>120 EU/t, 10 s |
| 3,0 | {blue Chemical Plant :mv:} | 4,0 | 64 Crushed Pine Materials<br>Circuit 16<br>5000 mB Steam<br>→ 5 Tiny Pile of Ashes<br>→ 5 Tiny Pile of Dark Ashes<br>→ 500 mB Pine Oil<br>120 EU/t, 60 s |
| 2,-1 | {blue :gtceu:lv_fluid_heater: Fluid Heater :lv:} | 3,-1 | Circuit 1<br>6 mB Water<br>→ 960 mB Steam<br>30 EU/t, 1.5 s |
| 0,2 | {green Pine Sapling} | 0,1 |  |
| 0,0 | Pine Wood | 1,0 |  |
| 2,0 | Crushed Pine Materials | 3,0 |  |
| 4,0 | {orange Pine Oil} |  |  |
| 3,-1 | :gtceu:steam: Steam | 3,0 |  |
| 1,-1 | {green :minecraft:water: Water} | 2,-1 |  |

{grey From the} [flowcharts of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E6%A8%A1%E6%9D%BF:FlowChart){grey , December 2026, redrawn. Shared under} [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}
