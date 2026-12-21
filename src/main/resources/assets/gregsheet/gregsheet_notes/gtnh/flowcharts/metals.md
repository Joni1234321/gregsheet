---
parent: gtnh/flowcharts
position: 5
---

# Metals

## Ruby Juice (Chromium)

map:
| 3,2 | {blue :gtceu:mv_centrifuge: Centrifuge :mv:} | 1,1 2,1 3,1 4,1 5,1 4,2.5 | Circuit 1<br>1000 mB Ruby Juice<br>→ 2 Aluminium Hydroxide Dust<br>→ Chrome Dust<br>→ Iron Dust<br>→ Vanadium Dust<br>→ Magnesium Dust<br>→ 1000 mB Hydrochloric Acid<br>100 EU/t, 2.25 s |
| 3,3 | {blue :gtceu:lv_mixer: Mixer} | 2,2.5 | Impure Pile of Ruby Dust<br>Tiny Pile of Sodium Hydroxide Dust<br>Circuit 1<br>1000 mB Hydrochloric Acid<br>→ 1000 mB Ruby Juice<br>120 EU/t, 2 s |
| 1,1 | {orange Aluminium Hydroxide Dust} |  |  |
| 2,1 | {orange :gtceu:chromium_dust: Chrome Dust} |  |  |
| 3,1 | {orange :gtceu:iron_dust: Iron Dust} |  |  |
| 4,1 | {orange :gtceu:vanadium_dust: Vanadium Dust} |  |  |
| 5,1 | {orange :gtceu:magnesium_dust: Magnesium Dust} |  |  |
| 2,2.5 | Ruby Juice | 3,2 |  |
| 4,2.5 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 3,3 |  |
| 1,4 | {green :gtceu:crushed_ruby_ore: Crushed Ruby Ore} | ?3,3 |  |
| 2,4 | {green :gtceu:purified_ruby_ore: Purified Ruby Ore} | ?3,3 |  |
| 3,4 | {green Tiny Pile of Sodium Hydroxide Dust} | 3,3 |  |
| 4,4 | {green Impure Pile of Ruby Dust} | ?3,3 |  |
| 5,4 | {green Purified Pile of Ruby Dust} | ?3,3 |  |

## Rutile (Titanium)

map:
| 2,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 2.25,0~0.2 *3,1 | 3 Rutile Dust<br>2 Carbon Dust<br>4000 mB Chlorine<br>→ 2000 mB Carbon Monoxide<br>→ 1000 mB Titaniumtetrachloride<br>480 EU/t, 20 s |
| 4,1 | {blue :gtceu:electric_blast_furnace: Blast Furnace :hv:} | *5,1 3.75,2~0.2 | 2 Magnesium Dust<br>Circuit 12<br>1000 mB Titaniumtetrachloride<br>→ Hot Titanium Ingot<br>→ 6 Magnesiumchloride Dust<br>480 EU/t, 40 s |
| 4,3 | {blue :gtceu:hv_chemical_reactor: Chemical Reactor :hv:} | 4.25,2~0.2 3,2.5~0.1 | 4 Sodium Dust<br>6 Magnesiumchloride Dust<br>→ 2 Magnesium Dust<br>→ 8 Salt<br>480 EU/t, 20 s |
| 2,3 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 2,2 3,3.5~0.1 | 2 Salt<br>→ Sodium Dust<br>→ 1000 mB Chlorine<br>30 EU/t, 16 s |
| 2,-1 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 2,-2 1.75,0~0.2 | Circuit 1<br>1000 mB Carbon Monoxide<br>→ Carbon Dust<br>→ 1000 mB Oxygen<br>120 EU/t, 15 s |
| 5,0 | {blue :gtceu:vacuum_freezer: Vacuum Freezer :hv:} | *5,-1 | Hot Titanium Ingot<br>→ Titanium Ingot<br>480 EU/t, 7.2 s |
| 1,1 | {green :gtceu:rutile_dust: Rutile Dust} | *2,1 |  |
| 1.75,0 | :gtceu:carbon_dust: Carbon Dust | 2,1~0.2 |  |
| 2,2 | :gtceu:chlorine: Chlorine | 2,1 |  |
| 2.25,0 | :gtceu:carbon_monoxide: Carbon Monoxide | 2,-1~0.2 |  |
| 3,1 | :gtceu:titanium_tetrachloride: Titaniumtetrachloride | *4,1 |  |
| 4.25,2 | :gtceu:magnesium_dust: Magnesium Dust | 4,1~0.2 |  |
| 3.75,2 | :gtceu:magnesium_chloride_dust: Magnesiumchloride Dust | 4,3~0.2 |  |
| 3,3.5 | :gtceu:sodium_dust: Sodium Dust | 4,3~0.1 |  |
| 3,2.5 | :gtceu:salt: Salt | 2,3~0.1 |  |
| 5,1 | :gtceu:hot_titanium_ingot: Hot Titanium Ingot | *5,0 |  |
| 5,-1 | {orange :gtceu:titanium_ingot: Titanium Ingot} |  |  |
| 2,-2 | {orange :gtceu:oxygen: Oxygen} |  |  |

## Ilmenite

map:
| 2,2 | {blue :gtceu:ev_chemical_bath: Chemical Bath :ev:} | 3,3 3,2 2,1 | Crushed Ilmenite Ore<br>1000 mB Sulfuric Acid<br>→ 2 Rutile Dust<br>→ Ilmenite Slag Dust<br>→ 2000 mB Green Vitriol Water Solution<br>1,000 EU/t, 21 s |
| 4,2 | {blue :gtceu:mv_centrifuge: Centrifuge :mv:} | 3,1 4,1 5,1 5,2 5,3 | Ilmenite Slag Dust<br>→ Iron Dust<br>→ Niobium Dust<br>→ Tantalum Dust<br>→ Manganese Dust<br>→ Magnesium Dust<br>120 EU/t, 2 s |
| 3,4 | {blue :gtceu:lv_electrolyzer: Electrolyzer :lv:} | 2,3 5,4 5,3 | 2000 mB Green Vitriol Water Solution<br>→ Iron Dust<br>→ 1000 mB Oxygen<br>→ 1000 mB Sulfuric Acid<br>30 EU/t, 45 s |
| 1,1.4 | {green :gtceu:crushed_ilmenite_ore: Crushed Ilmenite Ore} | ?2,2 |  |
| 1,2.6 | {green :gtceu:purified_ilmenite_ore: Purified Ilmenite Ore} | ?2,2 |  |
| 2,1 | {orange :gtceu:rutile_dust: Rutile Dust} |  |  |
| 3,1 | {orange :gtceu:magnesium_dust: Magnesium Dust} |  |  |
| 4,1 | {orange :gtceu:niobium_dust: Niobium Dust} |  |  |
| 5,1 | {orange :gtceu:tantalum_dust: Tantalum Dust} |  |  |
| 3,2 | :gtceu:ilmenite_slag_dust: Ilmenite Slag Dust | 4,2 |  |
| 5,2 | {orange :gtceu:manganese_dust: Manganese Dust} |  |  |
| 2,3 | :gtceu:sulfuric_acid: Sulfuric Acid | 2,2 |  |
| 3,3 | Green Vitriol Water Solution | 3,4 |  |
| 5,3 | {orange :gtceu:iron_dust: Iron Dust} |  |  |
| 5,4 | {orange :gtceu:oxygen: Oxygen} |  |  |

## Bauxite

map:
| 3,11 | {blue :gtceu:mv_mixer: Mixer :mv:} | *5,11 |  |
| 9,7 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 10,6 *9,5 7,7 7,9 7,3 |  |
| 9,3 | {blue :gtceu:mv_centrifuge: Centrifuge :mv:} | 11,4 11,3 11,2 9,2 7,2 |  |
| 1,7 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 2,8 1,10 |  |
| 5,7 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 3,7 5,6 5,8 |  |
| 5,9 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 3,9 5,10 |  |
| 7,5 | {blue :gtceu:lv_distillery: Distillery :lv:} | 5,5 7,6 |  |
| 3,3 | {blue :gtceu:mv_centrifuge: Centrifuge :mv:} | 5,2 1,4 3,4 1,3 3,2 1,2 |  |
| 3,5 | {blue :gtceu:hv_electromagnetic_separator: Electromagnetic Separator :hv:} | 3,4 1,5 3,6 |  |
| 7,11 | {blue :gtceu:hv_fluid_heater: Fluid Heater :hv:} | *9,11 |  |
| 4,12 | {green :gtceu:purified_bauxite_ore: Purified Bauxite Ore} | ?3,11 |  |
| 2,12 | {green :gtceu:crushed_bauxite_ore: Crushed Bauxite Ore} | ?3,11 |  |
| 5,10 | :gtceu:quicklime_dust: Quicklime Dust | 3,11 |  |
| 5,11 | :gtceu:bauxite_slurry: Bauxite Slurry | *7,11 |  |
| 9,11 | Heated Bauxite Slurry | *9,7 |  |
| 10,8 | {green :gtceu:carbon_dioxide: Carbon Dioxide} | 9,7 |  |
| 11,7 | {green Aluminium Hydroxide Dust} | 9,7 |  |
| 7,3 | Sluice Juice | ?7,5 ?3,3 |  |
| 10,6 | {orange Alumina Dust} |  |  |
| 9,5 | :gtceu:bauxite_slag_dust: Bauxite Slag Dust | *9,3 |  |
| 7,9 | :gtceu:calcite_dust: Calcite Dust | 5,9 |  |
| 7,7 | Sodium Carbonate Dust | 5,7 |  |
| 9,2 | {orange :gtceu:rutile_dust: Rutile Dust} |  |  |
| 11,2 | {orange :gtceu:silicon_dioxide_dust: Silicon Dioxide Dust} |  |  |
| 11,4 | {orange :gtceu:gallium_dust: Gallium Dust} |  |  |
| 3,7 | :gtceu:sodium_dust: Sodium Dust | 1,7 |  |
| 1,11 | {green :minecraft:water: Water} | 3,11 |  |
| 2,8 | {orange :gtceu:hydrogen: Hydrogen} |  |  |
| 5,8 | {orange :gtceu:carbon_dust: Carbon Dust} |  |  |
| 5,6 | {orange :gtceu:oxygen: Oxygen} |  |  |
| 1,10 | :gtceu:sodium_hydroxide_dust: Sodium Hydroxide Dust | 3,11 |  |
| 3,9 | {orange :gtceu:carbon_dioxide: Carbon Dioxide} |  |  |
| 1,3 | {orange :gtceu:stone_dust: Stone Dust} |  |  |
| 1,2 | {orange :gtceu:antimony_dust: Antimony Dust} |  |  |
| 3,2 | {orange :gtceu:nickel_dust: Nickel Dust} |  |  |
| 1,4 | {orange :gtceu:copper_dust: Copper Dust} |  |  |
| 3,4 | {orange :gtceu:iron_dust: Iron Dust} |  |  |
| 7,6 | {orange :minecraft:water: Water} |  |  |
| 5,2 | {orange :gtceu:tin_dust: Tin Dust} |  |  |
| 1,6 | {green :minecraft:water: Water} | 1,7 |  |
| 5,5 | Sluice Sand Dust | 3,5 |  |
| 11,3 | {orange :gtceu:quicklime_dust: Quicklime Dust} |  |  |
| 3,6 | {orange :gtceu:chromium_dust: Chrome Dust} |  |  |
| 1,5 | {orange :gtceu:neodymium_dust: Neodymium Dust} |  |  |
| 7,2 | {orange :gtceu:iron_dust: Iron Dust} |  |  |

## Tungsten

map:
| 2,2 | {blue :gtceu:ev_autoclave: Autoclave :ev:} | 2,1 *3,2 | 7 Tungstate Dust<br>2 Sodium Dust<br>4000 mB Water<br>→ 2 Lithium Dust<br>→ 1000 mB Sodium Tungstate<br>1,920 EU/t, 5 s |
| 4,2 | {blue :gtceu:hv_chemical_reactor: Chemical Reactor :hv:} | *5,2 4,3 | 3 Calcium Chloride Dust<br>1000 mB Sodium Tungstate<br>→ 6 Scheelite Dust<br>→ 4 Salt<br>480 EU/t, 5 s |
| 6,2 | {blue :gtceu:ev_chemical_reactor: Chemical Reactor :ev:} | *7,2 ?5,1 ?6.5,3 | 6 Scheelite Dust<br>2000 mB Hydrochloric Acid<br>→ 7 Tungstic Acid Dust<br>→ 3 Calcium Chloride Dust<br>1,920 EU/t, 2.5 s |
| 3,3 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 5.5,5~0.5 2,3 | 2 Salt<br>→ Sodium Dust<br>→ 1000 mB Chlorine<br>30 EU/t, 16 s |
| 6.5,4 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 6.5,5 5.5,5 | 3 Calcium Chloride Dust<br>→ Calcium Dust<br>→ 2000 mB Chlorine<br>60 EU/t, 18 ticks |
| 7,1 | {blue :gtceu:electric_blast_furnace: Blast Furnace :hv:} | *7,0 | 7 Tungstic Acid Dust<br>→ 4 Tungsten Trioxide Dust<br>480 EU/t, 10 s |
| 5.5,4 | {blue Chemical Reactor :ulv:} | 5.5,3 | Circuit 1<br>1000 mB Hydrogen<br>1000 mB Chlorine<br>→ 1000 mB Hydrochloric Acid<br>7 EU/t, 3 s |
| 5,1 | :gtceu:calcium_chloride_dust: Calcium Chloride Dust | 4,2 |  |
| 1,2 | {green :gtceu:tungstate_dust: Tungstate Dust} | *2,2 |  |
| 1,1 | {green :minecraft:water: Water} | 2,2 |  |
| 3,2 | Sodium Tungstate | *4,2 |  |
| 2,1 | {orange :gtceu:lithium_dust: Lithium Dust} |  |  |
| 5,2 | {green :gtceu:scheelite_dust: Scheelite Dust} | *6,2 |  |
| 7,2 | :gtceu:tungstic_acid_dust: Tungstic Acid Dust | *7,1 |  |
| 7,0 | {orange Tungsten Trioxide Dust} |  |  |
| 2,3 | :gtceu:sodium_dust: Sodium Dust | 2,2 |  |
| 4,3 | :gtceu:salt: Salt | 3,3 |  |
| 5.5,3 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 6,2 |  |
| 6.5,3 | :gtceu:calcium_chloride_dust: Calcium Chloride Dust | 6.5,4 |  |
| 6.5,5 | {orange :gtceu:calcium_dust: Calcium Dust} |  |  |
| 5.5,5 | :gtceu:chlorine: Chlorine | 5.5,4 |  |
| 4.5,4 | {green :gtceu:hydrogen: Hydrogen} | 5.5,4 |  |

## Indium

map:
| 2,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *3,2 | 3 Purified Galena Ore<br>Purified Sphalerite Ore<br>Circuit 1<br>4000 mB Sulfuric Acid<br>→ 8000 mB Indium Concentrate<br>150 EU/t, 3 s |
| 4,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *5,2 4,3 | 36 Aluminium Dust<br>Circuit 9<br>72,000 mB Indium Concentrate<br>→ Indium Dust<br>→ 72,000 mB Lead-Zinc Solution<br>480 EU/t, 22.5 s |
| 4,4 | {blue :gtceu:hv_electrolyzer: Electrolyzer :hv:} | 5,5 5,4 5,3 3,4 | 8000 mB Lead-Zinc Solution<br>→ 3 Lead Dust<br>→ Silver Dust<br>→ Zinc Dust<br>→ 4 Sulfur Dust<br>→ 2000 mB Water<br>192 EU/t, 15 s |
| 1,1 | {green :gtceu:purified_galena_ore: Purified Galena Ore} | *2,2 |  |
| 3,1 | {green :gtceu:aluminium_dust: Aluminium Dust} | *4,2 |  |
| 4,1 | {green Indium Comb} | ?4,2 |  |
| 1,2 | {green :gtceu:purified_sphalerite_ore: Purified Sphalerite Ore} | *2,2 |  |
| 3,2 | :gtceu:indium_concentrate: Indium Concentrate | *4,2 |  |
| 5,2 | {orange :gtceu:indium_dust: Indium Dust} |  |  |
| 2,3 | {green :gtceu:sulfuric_acid: Sulfuric Acid} | 2,2 |  |
| 4,3 | :gtceu:lead_zinc_solution: Lead-Zinc Solution | 4,4 |  |
| 5,3 | {orange :gtceu:silver_dust: Silver Dust} |  |  |
| 3,4 | {orange :gtceu:sulfur_dust: Sulfur Dust} |  |  |
| 5,4 | {orange :gtceu:lead_dust: Lead Dust} |  |  |
| 5,5 | {orange :gtceu:zinc_dust: Zinc Dust} |  |  |

## Fluorophlogopite

map:
| 2,4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *2,5 | Circuit 1<br>1000 mB Hydrogen<br>1000 mB Fluorine<br>→ 1000 mB Hydrofluoric Acid<br>7 EU/t, 3 s |
| 2,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | *3,6 1,4 | Raw Silicon Dust<br>6000 mB Hydrofluoric Acid<br>→ 1000 mB Hexafluorosilicic Acid<br>→ 4000 mB Hydrogen<br>120 EU/t, 20 s |
| 4,6 | {blue Mixer :ulv:} | *5,6 4,5 | 4 Rock Salt<br>1000 mB Hexafluorosilicic Acid<br>→ 9 Potassiumfluorosilicate Dust<br>→ 2000 mB Hydrochloric Acid<br>7 EU/t, 20 ticks |
| 6,6 | {blue Industrial Mixer :mv:} | *7,6 |  |
| 6,4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ulv:} | 6,5 | 2 Potassium Dust<br>1000 mB Oxygen<br>1000 mB Carbon Dioxide<br>→ 6 Potassium Carbonate Dust<br>30 EU/t, 10 s |
| 8,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ulv:} | 8,3 | Magnesium Dust<br>1000 mB Oxygen<br>→ 2 Magnesia Dust<br>7 EU/t, 2 s |
| 8,4 | {blue Fluid Extractor :mv:} | 8,5 | Magnesia Dust<br>→ 144 mB Molten Magnesia<br>120 EU/t, 20 ticks |
| 8,6 | {blue :gtceu:electric_blast_furnace: Blast Furnace :hv:} | *9,6 8,7 | 27 Raw Fluorophlogopite Dust<br>720 mB Molten Magnesia<br>→ Glass Dust<br>→ 4608 mB Unformed Fluorophlogopite<br>480 EU/t, 30 s |
| 9,5 | {blue :gtceu:vacuum_freezer: Vacuum Freezer :mv:} | 9,4 | Mold (Plate)<br>144 mB Unformed Fluorophlogopite<br>→ Fluorophlogopite Plate<br>120 EU/t, 10 ticks |
| 1,4 | {yellow :gtceu:hydrogen: Hydrogen} | 2,4 |  |
| 2,3 | {green :gtceu:fluorine: Fluorine} | 2,4 |  |
| 2,5 | :gtceu:hydrofluoric_acid: Hydrofluoric Acid | 2,6 |  |
| 2,7 | {green :gtceu:silicon_dust: Raw Silicon Dust} | 2,6 |  |
| 3,6 | :gtceu:hexafluorosilicic_acid: Hexafluorosilicic Acid | 4,6 |  |
| 4,5 | {orange :gtceu:hydrochloric_acid: Hydrochloric Acid} |  |  |
| 4,7 | {green :gtceu:rock_salt: Rock Salt} | 4,6 |  |
| 5,4 | {green :gtceu:potassium_dust: Potassium Dust} | 6,4 |  |
| 5,5 | {green Certus Quartz Dust} | ?6,6 |  |
| 5,6 | Potassiumfluorosilicate Dust | 6,6 |  |
| 5,7 | {green :gtceu:nether_quartz_dust: Nether Quartz Dust} | ?6,6 |  |
| 6,2 | {green :gtceu:oxygen: Oxygen} | 6,4 8,2 |  |
| 6,5 | :gtceu:potassium_carbonate_dust: Potassium Carbonate Dust | 6,6 |  |
| 6,7 | {green Alumina Dust} | 6,6 |  |
| 7,4 | {green :gtceu:carbon_dioxide: Carbon Dioxide} | 6,4 |  |
| 7,5 | {green Quartz Sand 8} | ?6,6 |  |
| 7,6 | Raw Fluorophlogopite Dust | 8,6 |  |
| 7,7 | {green :gtceu:quartzite_dust: Quartzite Dust} | ?6,6 |  |
| 8,1 | {green :gtceu:magnesium_dust: Magnesium Dust} | 8,2 |  |
| 8,3 | :gtceu:magnesia_dust: Magnesia Dust | 8,4 |  |
| 8,5 | Molten Magnesia | 8,6 |  |
| 8,7 | {orange :gtceu:glass_dust: Glass Dust} |  |  |
| 9,4 | {orange Fluorophlogopite Plate} |  |  |
| 9,6 | Unformed Fluorophlogopite | 9,5 |  |

## Zn-Th Alloy

map:
| 6,14 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | 5,14 *6,13 | Thorium Dust<br>100 mB Hydrofluoric Acid<br>8000 mB Nitric Acid<br>→ 1000 mB Thorium Nitrate<br>→ 4000 mB Nitrogen Dioxide<br>120 EU/t, 2 s |
| 4,11 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 5,11 3,11 | Sodium Dust<br>Circuit 1<br>1000 mB Water<br>→ 3 Sodium Hydroxide Dust<br>→ 1000 mB Hydrogen<br>30 EU/t, 10 s |
| 6,12 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | 5,12 *6,11 | 12 Sodium Hydroxide Dust<br>Circuit 1<br>1000 mB Thorium Nitrate<br>→ 9 Thorium Hydroxide Dust<br>→ 20 Sodium Nitrate Dust<br>120 EU/t, 10 s |
| 6,10 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *6,9 | 9 Thorium Hydroxide Dust<br>Circuit 1<br>4000 mB Hydrofluoric Acid<br>→ 1000 mB Thorium Tetrafluoride<br>30 EU/t, 20 s |
| 6,8 | {blue Industrial Centrifuge :hv:} | *6,7 | Circuit 1<br>4000 mB Thorium Tetrafluoride<br>→ Thorium Dust<br>→ 3000 mB Thorium-232 Tetrafluoride<br>480 EU/t, 20 s |
| 4,14 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 5,13 | Circuit 24<br>2000 mB Nitrogen Dioxide<br>1000 mB Oxygen<br>1000 mB Water<br>→ 2000 mB Nitric Acid<br>30 EU/t, 16 s |
| 4,12 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 5,13 3,13~-0.35 | 10 Sodium Nitrate Dust<br>Circuit 1<br>1000 mB Sulfuric Acid<br>→ 7 Sodium Sulfate Dust<br>→ 2000 mB Nitric Acid<br>480 EU/t, 10 s |
| 2,12 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 3,12 2,10 | 7 Sodium Sulfate Dust<br>2000 mB Hydrogen<br>→ 2 Sodium Dust<br>→ 1000 mB Sulfuric Acid<br>30 EU/t, 1.5 s |
| 4,8 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 5,8 | Zinc Dust<br>Circuit 1<br>2000 mB Chlorine<br>→ 3 Zinc Chloride Dust<br>30 EU/t, 5 s |
| 6,6 | {blue :gtceu:electric_blast_furnace: Blast Furnace :mv:} | *6,5 7,7 5,6 | 3 Zinc Chloride Dust<br>3 Calcium Dust<br>1000 mB Thorium-232 Tetrafluoride<br>→ Zn-Th Alloy Ingot<br>→ 6 Fluorspar Dust<br>→ 3000 mB Calcium Chloride<br>120 EU/t, 15 s |
| 6,4 | {blue :gtceu:electric_blast_furnace: Blast Furnace} | *7,4 5,4 | Zn-Th Alloy Ingot<br>Circuit 11<br>25 mB Oganesson<br>→ Thorium 232 Dust<br>→ 144 mB Molten Zinc<br>480 EU/t, 2.25 s |
| 4,6 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 5,7 4,7 | 3000 mB Calcium Chloride<br>→ Calcium Dust<br>→ 2000 mB Chlorine<br>120 EU/t, 2 s |
| 4,4 | {blue Fluid Solidifier :ulv:} | 3,4 | Mold (Ingot)<br>144 mB Molten Zinc<br>→ Zinc Ingot<br>8 EU/t, 1.6 s |
| 3,5 | {blue Macerator :ulv:} | 3,8 | Zinc Ingot<br>→ Zinc Dust<br>4 EU/t, 3.25 s |
| 7,14 | {green :gtceu:thorium_dust: Thorium Dust} | *6,14 |  |
| 7,12 | {green :gtceu:hydrofluoric_acid: Hydrofluoric Acid} | 6,14 6,10 |  |
| 5,13 | :gtceu:nitric_acid: Nitric Acid | 6,14~-0.35 |  |
| 5,14 | :gtceu:nitrogen_dioxide: Nitrogen Dioxide | 4,14 |  |
| 6,13 | Thorium Nitrate | *6,12 |  |
| 5,11 | :gtceu:sodium_hydroxide_dust: Sodium Hydroxide Dust | 6,12 |  |
| 5,12 | Sodium Nitrate Dust | 4,12 |  |
| 6,11 | Thorium Hydroxide Dust | *6,10 |  |
| 6,9 | Thorium Tetrafluoride | *6,8 |  |
| 6,7 | Thorium-232 Tetrafluoride | *6,6 |  |
| 3,14 | {green :gtceu:oxygen: Oxygen} | 4,14 |  |
| 3,12 | :gtceu:sulfuric_acid: Sulfuric Acid | 4,12 |  |
| 3,13 | Sodium Sulfate Dust | 2,12~-0.35 |  |
| 3,11 | :gtceu:hydrogen: Hydrogen | 2,12~0.35 |  |
| 2,10 | :gtceu:sodium_dust: Sodium Dust | 4,11 |  |
| 4,10 | {green :minecraft:water: Water} | 4,11 |  |
| 3,8 | :gtceu:zinc_dust: Zinc Dust | 4,8 |  |
| 4,7 | :gtceu:chlorine: Chlorine | 4,8 |  |
| 5,8 | Zinc Chloride Dust | 6,6 |  |
| 5,7 | :gtceu:calcium_dust: Calcium Dust | 6,6 |  |
| 5,6 | Calcium Chloride | 4,6 |  |
| 7,7 | Fluorspar Dust |  |  |
| 6,5 | Zn-Th Alloy Ingot | *6,4 |  |
| 7,4 | {orange Thorium 232 Dust} |  |  |
| 5,4 | Molten Zinc | 4,4 |  |
| 3,4 | :gtceu:zinc_ingot: Zinc Ingot | 3,5 |  |

## Francium

map:
| 2,3 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | 1,3 | Chrome Dust<br>Circuit 1<br>2000 mB Oxygen<br>→ 3 Chromium Dioxide Dust<br>30 EU/t, 40 s |
| 0,3 | {blue :gtceu:mv_chemical_reactor: Chemical Reactor :mv:} | 0,2 | 3 Chromium Dioxide Dust<br>Circuit 1<br>1000 mB Oxygen<br>→ 4 Chromium Trioxide Dust<br>120 EU/t, 5 s |
| 0,1 | {blue :gtceu:hv_mixer: Mixer :hv:} | 1,1 | 4 Thorium Dust<br>2 Chromium Trioxide Dust<br>2000 mB Ammonium Chloride<br>→ 2000 mB Thorium Elution Adsorbent<br>480 EU/t, 15 s |
| 2,1 | {blue :gtceu:luv_electrolyzer: Electrolyzer :luv:} | 2,2 2,0 3,1 | 8000 mB Thorium Elution Adsorbent<br>→ 4 Chrome Dust<br>→ 4500 mB Impure Francium Solution<br>→ 3500 mB Ammonia<br>30,720 EU/t, 30 s |
| 4,1 | {blue :gtceu:ev_mixer: Mixer :ev:} | 5,1 | 4 Silicon dioxide<br>4 Silicon Dioxide Dust<br>Barite Dust<br>5000 mB Impure Francium Solution<br>→ 4000 mB Francium Slurry<br>600 EU/t, 15 s |
| 6,1 | {blue :gtceu:hv_sifter: Sifter :hv:} | 6,0 6,2 | 4000 mB Francium Slurry<br>→ Francium Dust<br>→ Lead Dust<br>480 EU/t, 5 s |
| -1,1 | {green :gtceu:thorium_dust: Thorium Dust} | 0,1 |  |
| 1,4 | {green :gtceu:oxygen: Oxygen} | 2,3 0,3 |  |
| 1,3 | Chromium Dioxide Dust | 0,3 |  |
| 0,2 | :gtceu:chromium_trioxide_dust: Chromium Trioxide Dust | 0,1 |  |
| 0,0 | {green Ammonium Chloride} | 0,1 |  |
| 1,1 | Thorium Elution Adsorbent | 2,1 |  |
| 2,2 | {yellow :gtceu:chromium_dust: Chrome Dust} | 2,3 |  |
| 2,0 | {orange :gtceu:ammonia: Ammonia} |  |  |
| 4,0 | {green :gtceu:silicon_dioxide_dust: Silicon Dioxide Dust} | 4,1 |  |
| 4,2 | {green :gtceu:barite_dust: Barite Dust} | 4,1 |  |
| 3,1 | Impure Francium Solution | 4,1 |  |
| 5,1 | Francium Slurry | 6,1 |  |
| 6,0 | {orange Francium Dust} |  |  |
| 6,2 | {orange :gtceu:lead_dust: Lead Dust} |  |  |

## Netherite

map:
| 7,11 | {blue IsaMill :iv:} | 8,11 | 256 Netherrack<br>Alumina Milling Ball<br>Circuit 10<br>→ 32 Milled Netherrack<br>7,680 EU/t, 60 s |
| 2,10 | {blue :gtceu:vacuum_freezer: Vacuum Freezer :lv:} | *3,10 | 1000 mB Nether Air<br>→ 100 mB Nether Semifluid<br>30 EU/t, 10 s |
| 4,10 | {blue :gtceu:distillation_tower: Distillation Tower :iv:} | *3,8 *5,10 | 100,000 mB Nether Semifluid<br>→ 8 Heavy Hellish Mud<br>→ 8000 mB Nefarious Gas<br>→ 16,000 mB Coal Gas<br>→ 66,000 mB Anthracene<br>→ 210,000 mB Sulfur Trioxide<br>→ 380,000 mB Sulfur Dioxide<br>→ 140,000 mB Nitrogen Dioxide<br>→ 36,000 mB Neon<br>7,680 EU/t, 24 s |
| 6,10 | {blue :gtceu:cracker: Oil Cracker :iv:} | *7,10 | Circuit 1<br>1000 mB Ozonated Water (Grade 2)<br>16,000 mB Nefarious Gas<br>→ 18,000 mB Nefarious Oil<br>7,680 EU/t, 6 s |
| 8,10 | {blue Flotation :luv:} | *8,9 | 64 Milled Netherrack<br>8000 mB Nefarious Oil<br>→ 8000 mB Netherrack Froth<br>30,720 EU/t, 120 s |
| 7,9 | {blue Utupu-Tanuri :luv:} | *7,8 | 3000 mB Netherrack Froth<br>→ 64 Sulfur Dust<br>→ 55 Antimony Dust<br>→ 40 Certus Quartz Dust<br>→ 40 Nether Quartz Dust<br>→ 32 Ardite Dust<br>→ 32 Cobalt Dust<br>→ 16,000 mB Poor Nether Waste<br>30,720 EU/t, 60 s |
| 3,7 | {blue :gtceu:uhv_chemical_bath: Chemical Bath :uhv:} | *5,4~-0.5 4,5 | 16 Hot Netherite Scrap<br>16 Heavy Hellish Mud<br>8000 mB Poor Nether Waste<br>→ 3 Brittle Netherite Scrap<br>→ 16 Netherite Scrap<br>1,966,080 EU/t, 10 s |
| 7,7 | {blue :gtceu:zpm_mixer: Mixer :zpm:} | 7,6 | 32 Heavy Hellish Mud<br>16,000 mB Poor Nether Waste<br>→ 16,000 mB Rich Nether Waste<br>122,880 EU/t, 15 s |
| 5,6 | {blue :gtceu:mv_chemical_bath: Chemical Bath :mv:} | 5,7 | Netherite Scrap<br>100 mB Lava<br>→ Hot Netherite Scrap<br>120 EU/t, 25 s |
| 6,5 | {blue :gtceu:iv_autoclave: Autoclave :iv:} | 7,5 4,5 | 2 Hot Netherite Scrap<br>2000 mB Rich Nether Waste<br>→ Netherite Scrap Seed<br>→ 2 Netherite Scrap<br>7,680 EU/t, 60 s |
| 8,6 | {blue :gtceu:iv_chemical_bath: Chemical Bath :iv:} | 7,5~0.2 *5,4~0.5 | Netherite Scrap Seed<br>16,000 mB Poor Nether Waste<br>→ 3 Brittle Netherite Scrap<br>→ Netherite Scrap Seed<br>7,680 EU/t, 60 s |
| 3,4 | {blue :gtceu:luv_macerator: Macerator :luv:} | *2,4 | Brittle Netherite Scrap<br>→ Netherite Nanoparticles<br>30,720 EU/t, 16 s |
| 2,5 | {blue :gtceu:electric_blast_furnace: Blast Furnace :zpm:} | *2,6 | Netherite Nanoparticles<br>Circuit 1<br>144 mB Molten Hellish Metal<br>→ Intensely Bonded Netherite Nanoparticles<br>→ 32 mB Molten Thaumium<br>122,880 EU/t, 15 s |
| 6,11 | {green :minecraft:netherrack: Netherrack} | 7,11 |  |
| 6,12 | {green Alumina Milling Ball} | 7,11 |  |
| 1,10 | {green :gtceu:nether_air: Nether Air} | *2,10 |  |
| 3,10 | Nether Semifluid | *4,10 |  |
| 5,10 | {yellow Nefarious Gas} | *6,10 |  |
| 5,9 | {green Ozonated Water (Grade 2)} | 6,10 |  |
| 7,10 | Nefarious Oil | *8,10 |  |
| 8,11 | Milled Netherrack | 8,10 |  |
| 8,9 | Netherrack Froth | *7,9 |  |
| 7,8 | Poor Nether Waste | ?3,7~-0.2 ?7,7 8,6~0.5 |  |
| 3,8 | Heavy Hellish Mud | ?3,7 ?7,7~0.2 |  |
| 4,6 | {green :minecraft:lava: Lava} | 5,6 |  |
| 5,7 | Hot Netherite Scrap | 3,7 6,5 |  |
| 4,5 | :gtceu:netherite_scrap: Netherite Scrap | 5,6 |  |
| 7,5 | Netherite Scrap Seed | 8,6~0.2 |  |
| 7,6 | Rich Nether Waste | 6,5 |  |
| 5,4 | Brittle Netherite Scrap | *3,4 |  |
| 2,4 | Netherite Nanoparticles | *2,5 |  |
| 1,5 | {green Molten Hellish Metal} | 2,5 |  |
| 2,6 | {orange Intensely Bonded Netherite Nanoparticles} |  |  |

## Lanthanum Hexaboride

map:
| 0,3 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 0,4 | Circuit 1<br>1000 mB Hydrogen<br>1000 mB Chlorine<br>→ 1000 mB Hydrochloric Acid<br>7 EU/t, 3 s |
| 1,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 2,6 | Circuit 2<br>1000 mB Carbon Monoxide<br>2000 mB Chlorine<br>→ 1000 mB Phosgene<br>480 EU/t, 2.5 s |
| 1,5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 1,4 1,3~-0.5 | 23 Borax Dust<br>Circuit 1<br>2000 mB Hydrochloric Acid<br>→ 4 Salt<br>→ 4000 mB Boric Acid<br>→ 5000 mB Water<br>480 EU/t, 40 s |
| 1,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *2,1 0,2 | Lanthanum Dust<br>Circuit 1<br>3000 mB Hydrochloric Acid<br>→ 4 Lanthanum Chloride Dust<br>→ 3000 mB Hydrogen<br>480 EU/t, 10 s |
| 2,4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 2,5 |  |
| 2,3 | {blue :gtceu:lv_electrolyzer: Electrolyzer :lv:} | 2,2 1,2 | 2 Salt<br>→ Sodium Dust<br>→ 1000 mB Chlorine<br>30 EU/t, 16 s |
| 3,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 3,5 0,7 |  |
| 3,4 | {blue :gtceu:iv_autoclave: Autoclave :iv:} | *4,4 1,4~0.3 | Lanthanum Oxide Dust<br>8000 mB Boron Trichloride<br>→ Flawless Lanthanum Hexaboride<br>→ 1000 mB Boric Acid<br>7,680 EU/t, 60 s |
| 3,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *3,2 0,0 | 8 Lanthanum Chloride Dust<br>3000 mB Water<br>→ Lanthanum Oxide Dust<br>→ 6000 mB Hydrochloric Acid<br>480 EU/t, 10 s |
| 0,7 | :gtceu:carbon_monoxide: Carbon Monoxide | 1,6 |  |
| 0,6 | {green :gtceu:chlorine: Chlorine} | 1,6 |  |
| 0,5 | {green :gtceu:borax_dust: Borax Dust} | 1,5 |  |
| 0,4 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 1,5 |  |
| 0,2 | :gtceu:hydrogen: Hydrogen | 0,3 |  |
| 0,1 | {green :gtceu:lanthanum_dust: Lanthanum Dust} | *1,1 |  |
| 0,0 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 1,1 |  |
| 1,4 | {yellow Boric Acid} | 2,4 |  |
| 1,3 | :gtceu:salt: Salt | 2,3 |  |
| 1,2 | :gtceu:chlorine: Chlorine | 0,3 |  |
| 2,6 | Phosgene | 3,6 |  |
| 2,5 | Boron Oxide Dust | 3,6 |  |
| 2,2 | {orange :gtceu:sodium_dust: Sodium Dust} |  |  |
| 2,1 | Lanthanum Chloride Dust | *3,1 |  |
| 3,5 | Boron Trichloride | *3,4 |  |
| 3,2 | Lanthanum Oxide Dust | *3,4 |  |
| 4,4 | {orange Flawless Lanthanum Hexaboride} |  |  |

{grey From the} [flowcharts of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E6%A8%A1%E6%9D%BF:FlowChart){grey , December 2026, redrawn. Shared under} [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}
