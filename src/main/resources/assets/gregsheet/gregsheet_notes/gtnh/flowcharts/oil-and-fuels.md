---
parent: gtnh/flowcharts
position: 1
---

# Oil and Fuels

## Light Fuel

map:
| 1,2 | {blue :gtceu:lv_distillery: Distillery :lv:} | *2,2 | Circuit 2<br>50 mB Oil<br>→ 50 mB Sulfuric Light Fuel<br>24 EU/t, 1.5 s |
| 3,2 | {blue Canning Machine :ulv:} | *4,2 | Empty Cell<br>1000 mB Sulfuric Light Fuel<br>→ Sulfuric Light Fuel Cell<br>1 EU/t, 16 ticks |
| 5,2 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | *5,3 4.5,1 | 3 Sulfuric Light Fuel Cell<br>Circuit 4<br>500 mB Hydrogen<br>→ 3 Light Fuel Cell<br>→ 250 mB Hydrogen Sulfide<br>30 EU/t, 2 s |
| 5,0 | {blue :gtceu:mv_electrolyzer: Electrolyzer :mv:} | 5.5,1 6,0 | 1000 mB Hydrogen Sulfide<br>→ Sulfur Dust<br>→ 2000 mB Hydrogen<br>120 EU/t, 3.6 s |
| 5,4 | {blue Canning Machine :ulv:} | *6,4 3,4 | Light Fuel Cell<br>→ Empty Cell<br>→ 1000 mB Light Fuel<br>1 EU/t, 16 ticks |
| 4,0 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | 4,-1 3,-1 | Water Cell<br>1000 mB Hydrogen Sulfide<br>→ Empty Cell<br>→ 750 mB Diluted Sulfuric Acid<br>30 EU/t, 3 s |
| 5,-1 | {blue :gtceu:lv_distillery: Distillery :lv:} | 6,-1 | Circuit 1<br>60 mB Diluted Sulfuric Acid<br>→ 40 mB Sulfuric Acid<br>30 EU/t, 1.2 s |
| 2,0 | {blue Canning Machine :ulv:} | 3,0 | Empty Cell<br>1000 mB Water<br>→ Water Cell<br>1 EU/t, 16 ticks |
| 1,3 | {green :gtceu:oil: Oil} | *1,2 |  |
| 2,2 | :gtceu:sulfuric_light_fuel: Sulfuric Light Fuel | *3,2 |  |
| 4,2 | Sulfuric Light Fuel Cell | *5,2 |  |
| 5.5,1 | :gtceu:hydrogen: Hydrogen | 5,2 |  |
| 5,3 | Light Fuel Cell | *5,4 |  |
| 6,4 | {orange :gtceu:light_fuel: Light Fuel} |  |  |
| 4.5,1 | :gtceu:hydrogen_sulfide: Hydrogen Sulfide | ?5,0 ?4,0 |  |
| 4,-1 | :gtceu:diluted_sulfuric_acid: Diluted Sulfuric Acid | 5,-1 |  |
| 6,-1 | {orange :gtceu:sulfuric_acid: Sulfuric Acid} |  |  |
| 3,0 | Water Cell | 4,0 |  |
| 1,0 | {green :minecraft:water: Water} | 2,0 |  |
| 3,-1 | Empty Cell | 2,0 |  |
| 3,4 | Empty Cell | 3,2 |  |
| 6,0 | {orange :gtceu:sulfur_dust: Sulfur Dust} |  |  |

## Ethanol Gasoline

map:
| 1,0 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | ?2,0 | Circuit 24<br>1000 mB Ethylene<br>2000 mB Steam<br>→ 1000 mB Ethanol<br>480 EU/t, 20 s |
| 1,-1 | {purple Raw Gasoline} | *2,-1 |  |
| 2,1 | {purple Wood Distillation} | ?2,0 |  |
| 3,-0.5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *4,-0.5 | 1000 mB Ethanol<br>9000 mB Raw Gasoline<br>→ 10,000 mB Ethanol Gasoline<br>120 EU/t, 15 ticks |
| 0,0 | {green :gtceu:ethylene: Ethylene} | *1,0 |  |
| 1,1 | {green :gtceu:steam: Steam} | *1,0 |  |
| 2,0 | :gtceu:ethanol: Ethanol | *3,-0.5 |  |
| 2,-1 | :gtceu:raw_gasoline: Raw Gasoline | *3,-0.5 |  |
| 4,-0.5 | {orange Ethanol Gasoline} |  |  |

## Anti-Knock Agent

map:
| 9,0 | {purple High Octane Gasoline} |  |  |
| 1,-1 | {blue :gtceu:cracker: Oil Cracker :hv:} | *2,-1 | Circuit 1<br>1000 mB Naphtha<br>1000 mB Steam<br>→ 1200 mB Lightly Steam-Cracked Naphtha<br>240 EU/t, 20 ticks |
| 1,1 | {blue :gtceu:cracker: Oil Cracker :hv:} | *2,1 | Circuit 1<br>1000 mB Light Fuel<br>1600 mB Hydrogen<br>→ 1000 mB Lightly Hydro-Cracked Light Fuel<br>240 EU/t, 20 ticks |
| 3,-1 | {blue :gtceu:distillation_tower: Distillation Tower :hv:} | 3,-2 *4,-1 | 1000 mB Lightly Steam-Cracked Naphtha<br>→ Tiny Pile of Carbon Dust<br>→ 75 mB Heavy Fuel<br>→ 150 mB Light Fuel<br>→ 40 mB Toluene<br>→ 150 mB Benzene<br>→ 80 mB Butene<br>→ 150 mB Butadiene<br>→ 15 mB Propane<br>→ 200 mB Propene<br>→ 35 mB Ethane<br>→ 200 mB Ethylene<br>→ 200 mB Methane<br>120 EU/t, 6 s |
| 3,1 | {blue :gtceu:distillation_tower: Distillation Tower :hv:} | *4,1 3,2 | 1000 mB Lightly Hydro-Cracked Light Fuel<br>→ 800 mB Naphtha<br>→ 100 mB Octane<br>→ 150 mB Butane<br>→ 200 mB Propane<br>→ 125 mB Ethane<br>→ 125 mB Methane<br>120 EU/t, 6 s |
| 5,0 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *6,1 *6,-1 | Circuit 24<br>1000 mB Methanol<br>1000 mB Butane<br>→ 1000 mB MTBE Reaction Mixture (Butane)<br>480 EU/t, 20 ticks |
| 7,0 | {blue :gtceu:distillation_tower: Distillation Tower :hv:} | 6,0 4,1~-0.8 4,-1~0.8 *8,0 | 900 mB MTBE Reaction Mixture (Butane)<br>→ 400 mB Anti-Knock Agent<br>→ 500 mB Methanol<br>→ 400 mB Butane<br>120 EU/t, 2 s |
| 3,-2 | {orange :gtceu:toluene: Toluene} | 9,0~-0.3 |  |
| 3,2 | {orange :gtceu:octane: Octane} | 9,0~0.3 |  |
| 8,0 | {orange Anti-Knock Agent} | *9,0 |  |
| 0,-1 | {green :gtceu:naphtha: Naphtha} | *1,-1 |  |
| 1,-2 | {green :gtceu:steam: Steam} | 1,-1 |  |
| 2,-1 | :gtceu:lightly_steam_cracked_naphtha: Lightly Steam-Cracked Naphtha | *3,-1 |  |
| 0,1 | {green :gtceu:light_fuel: Light Fuel} | *1,1 |  |
| 1,2 | {green :gtceu:hydrogen: Hydrogen} | 1,1 |  |
| 2,1 | :gtceu:lightly_hydro_cracked_light_fuel: Lightly Hydro-Cracked Light Fuel | *3,1 |  |
| 4,-1 | {yellow :gtceu:butene: Butene} | ?5,0 |  |
| 4,1 | {yellow :gtceu:butane: Butane} | ?5,0 |  |
| 6,1 | MTBE Reaction Mixture (Butane) | ?7,0 |  |
| 6,-1 | MTBE Reaction Mixture (Butene) | ?7,0 |  |
| 6,0 | {yellow :gtceu:methanol: Methanol} | 5,0 |  |

## High Octane Gasoline

map:
| 0,0 | {purple Raw Gasoline} | *1,0 |  |
| 2,0 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *3,0 | Circuit 24<br>10,000 mB Raw Gasoline<br>1000 mB Toluene<br>→ 11,000 mB Gasoline<br>480 EU/t, 10 ticks |
| 4,0 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | *5,0 | Circuit 24<br>20,000 mB Gasoline<br>2000 mB Octane<br>6000 mB Nitrous Oxide<br>1000 mB Toluene<br>3000 mB Anti-Knock Agent<br>→ 32,000 mB High Octane Gasoline<br>1,920 EU/t, 2.5 s |
| 3,-1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 4,-1 | Circuit 24<br>20,000 mB Nitrogen<br>10,000 mB Oxygen<br>→ 10,000 mB Nitrous Oxide<br>480 EU/t, 2.5 s |
| 2,1 | {blue :gtceu:distillation_tower: Distillation Tower :hv:} | *3,1 | 1000 mB Heavy Fuel<br>→ 400 mB Toluene<br>→ 400 mB Benzene<br>→ 250 mB Phenol<br>480 EU/t, 6 s |
| 4,2 | {purple Anti-Knock Agent} | 4,1 *3,1 *5,1 |  |
| 1,0 | {green :gtceu:raw_gasoline: Raw Gasoline} | *2,0 |  |
| 3,0 | :gtceu:gasoline: Gasoline | *4,0 |  |
| 3,1 | :gtceu:toluene: Toluene | *2,0 *4,0 |  |
| 5,1 | {green :gtceu:octane: Octane} | *4,0 |  |
| 5,0 | {orange :gtceu:high_octane_gasoline: High Octane Gasoline} |  |  |
| 4,1 | {green Anti-Knock Agent} | 4,0 |  |
| 2,-1 | {green :gtceu:oxygen: Oxygen} | 3,-1 |  |
| 3,-2 | {green :gtceu:nitrogen: Nitrogen} | 3,-1 |  |
| 4,-1 | :gtceu:nitrous_oxide: Nitrous Oxide | 4,0 |  |
| 1,1 | {green :gtceu:heavy_fuel: Heavy Fuel} | *2,1 |  |

## Nitrobenzene

map:
| 2,0 | {blue Chemical Plant :hv:} | *3,0 | Circuit 12<br>5000 mB Benzene<br>1000 mB Sulfuric Acid<br>5000 mB Nitric Acid<br>10,000 mB Distilled Water<br>→ 5000 mB Nitrobenzene<br>480 EU/t, 30 s |
| 2,2 | {purple Benzene} | *2,1 |  |
| -2,-2 | {purple Netherite} |  |  |
| -4,0 | {blue :gtceu:vacuum_freezer: Vacuum Freezer :lv:} | -3,0 | 1000 mB Nether Air<br>→ 100 mB Nether Semifluid<br>30 EU/t, 10 s |
| -2,0 | {blue :gtceu:distillation_tower: Distillation Tower :iv:} | -2,-1 -1,1 -1,-1 -2,1 | 100,000 mB Nether Semifluid<br>→ 8 Heavy Hellish Mud<br>→ 8000 mB Nefarious Gas<br>→ 16,000 mB Coal Gas<br>→ 66,000 mB Anthracene<br>→ 210,000 mB Sulfur Trioxide<br>→ 380,000 mB Sulfur Dioxide<br>→ 140,000 mB Nitrogen Dioxide<br>→ 36,000 mB Neon<br>7,680 EU/t, 24 s |
| 0,0 | {blue :gtceu:distillation_tower: Distillation Tower :mv:} | 1,0 | 1000 mB Water<br>→ 1000 mB Distilled Water<br>120 EU/t, 1.6 s |
| 0,1 | {blue :gtceu:hv_chemical_reactor: Chemical Reactor :hv:} | 1,1 | Circuit 1<br>1000 mB Sulfur Trioxide<br>1000 mB Water<br>→ 1000 mB Sulfuric Acid<br>7 EU/t, 16 s |
| 0,-1 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | 1,-1 | Circuit 24<br>2000 mB Nitrogen Dioxide<br>1000 mB Oxygen<br>1000 mB Water<br>→ 2000 mB Nitric Acid<br>30 EU/t, 16 s |
| 2,1 | {green :gtceu:benzene: Benzene} | *2,0 |  |
| 1,1 | :gtceu:sulfuric_acid: Sulfuric Acid | 2,0 |  |
| 1,-1 | :gtceu:nitric_acid: Nitric Acid | 2,0 |  |
| 1,0 | :gtceu:distilled_water: Distilled Water | 2,0 |  |
| 3,0 | {orange :gtceu:nitrobenzene: Nitrobenzene} |  |  |
| -1,0 | {green :minecraft:water: Water} | 0,0 0,1 0,-1 |  |
| -2,1 | {orange :gtceu:neon: Neon} |  |  |
| -1,1 | :gtceu:sulfur_trioxide: Sulfur Trioxide | 0,1 |  |
| -1,-1 | :gtceu:nitrogen_dioxide: Nitrogen Dioxide | 0,-1 |  |
| -2,-1 | {orange Heavy Hellish Mud} | -2,-2 |  |
| 0,-2 | {green :gtceu:oxygen: Oxygen} | 0,-1 |  |
| -3,0 | Nether Semifluid | -2,0 |  |
| -4,1 | {green :gtceu:nether_air: Nether Air} | -4,0 |  |

## Rocket Fuels

map:
| 2,1 | {blue Chemical Plant :hv:} | 3,1 3,2 | Copper Dust<br>Orange Metal Catalyst<br>2000 mB Nitric Acid<br>→ 2 Cupric Oxide Dust<br>→ 1000 mB Nitrogen Tetroxide<br>480 EU/t, 30 s |
| 4,1 | {blue Chemical Plant :hv:} | *6,1 | Circuit 4<br>2000 mB 1,1-Dimethylhydrazine<br>2000 mB Nitrogen Tetroxide<br>→ 5000 mB H8N4C2O4 Rocket Fuel<br>480 EU/t, 60 s |
| 2,2 | {blue :gtceu:lv_electrolyzer: Electrolyzer :lv:} | 1,2 1,3 | 2 Cupric Oxide Dust<br>→ Copper Dust<br>→ 1000 mB Oxygen<br>30 EU/t, 3.6 s |
| 2,3 | {blue Chemical Plant :mv:} | 3,3 | Formaldehyde Catalyst<br>Circuit 21<br>32,000 mB Oxygen<br>32,000 mB Methanol<br>→ 32,000 mB Formaldehyde<br>120 EU/t, 90 s |
| 4,3 | {blue Chemical Plant :mv:} | *4,2 | Formaldehyde Catalyst<br>Circuit 21<br>2000 mB Hydrazine<br>2000 mB Formaldehyde<br>4000 mB Hydrogen<br>→ 2000 mB 1,1-Dimethylhydrazine<br>→ 2000 mB Water<br>120 EU/t, 60 s |
| 3,5 | {blue Chemical Plant :mv:} | *4,5 | Circuit 21<br>1000 mB Hydrogen Peroxide<br>2000 mB Ammonia<br>→ 1000 mB Hydrazine<br>120 EU/t, 30 s |
| 5,5 | {blue Chemical Plant :hv:} | *6,5 | Circuit 2<br>4000 mB Hydrazine<br>6000 mB Methanol<br>→ 10,000 mB Dense Hydrazine Fuel Mixture<br>240 EU/t, 30 s |
| 4,7 | {blue Chemical Plant :hv:} | *4,8 | Carbon Dust<br>Circuit 21<br>2000 mB Hydrogen<br>1000 mB Hydrazine<br>→ 1000 mB Monomethylhydrazine<br>240 EU/t, 48 s |
| 5,8 | {blue Chemical Plant :hv:} | *6,8 | Circuit 3<br>2000 mB Monomethylhydrazine<br>1000 mB Nitric Acid<br>→ 2000 mB CN3H7O3 Rocket Fuel<br>480 EU/t, 45 s |
| 1,1 | {green :gtceu:nitric_acid: Nitric Acid} | 2,1 |  |
| 3,1 | Nitrogen Tetroxide | 4,1 |  |
| 6,1 | {orange H8N4C2O4 Rocket Fuel} |  |  |
| 1,2 | :gtceu:copper_dust: Copper Dust | 2,1 |  |
| 3,2 | :gtceu:cupric_oxide_dust: Cupric Oxide Dust | 2,2 |  |
| 4,2 | :gtceu:dimethylhydrazine: 1,1-Dimethylhydrazine | *4,1 |  |
| 1,3 | :gtceu:oxygen: Oxygen | 2,3 |  |
| 3,3 | :gtceu:formaldehyde: Formaldehyde | 4,3 |  |
| 3,4 | {green :gtceu:methanol: Methanol} | 2,3 *5,5~-0.3 |  |
| 5,3 | {green :gtceu:hydrogen: Hydrogen} | 4,3 |  |
| 2,4.4 | {green :gtceu:ammonia: Ammonia} | *3,5 |  |
| 4,5 | Hydrazine | *4,3 *5,5 *4,7 |  |
| 6,5 | {orange Dense Hydrazine Fuel Mixture} |  |  |
| 2,5.6 | {green :gtceu:hydrogen_peroxide: Hydrogen Peroxide} | *3,5 |  |
| 3,6.4 | {green :gtceu:hydrogen: Hydrogen} | 4,7 |  |
| 5,7 | {green :gtceu:nitric_acid: Nitric Acid} | 5,8 |  |
| 3,7.6 | {green :gtceu:carbon_dust: Carbon Dust} | 4,7 |  |
| 4,8 | Monomethylhydrazine | *5,8 |  |
| 6,8 | {orange CN3H7O3 Rocket Fuel} |  |  |

## Petrochemicals

map:
| 2,2.5 | {blue :gtceu:distillation_tower: Distillation Tower :hv:} | *3,2 *3,4 *3,3 *3,1 2,1.5 |  |
| 4,2.5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *5,2 *5,3 *5,4 *5,1 4,1.5 |  |
| 6,2.5 | {blue :gtceu:cracker: Oil Cracker :hv:} | *7,2.5 |  |
| 8,2.5 | {blue :gtceu:distillation_tower: Distillation Tower :mv:} | *9,2.5 |  |
| 1,4 | {green Heavy Oil} | *2,2.5 |  |
| 1,3 | {green :gtceu:oil: Oil} | *2,2.5 |  |
| 1,2 | {green Raw Oil} | *2,2.5 |  |
| 1,1 | {green Light Oil} | *2,2.5 |  |
| 2,1.5 | {orange Naphthenic Acid} |  |  |
| 4,3.5 | {green :gtceu:hydrogen: Hydrogen} | 4,2.5 |  |
| 4,1.5 | {orange :gtceu:hydrogen_sulfide: Hydrogen Sulfide} |  |  |
| 3,4 | :gtceu:sulfuric_heavy_fuel: Sulfuric Heavy Fuel | *4,2.5 |  |
| 3,2 | :gtceu:sulfuric_light_fuel: Sulfuric Light Fuel | *4,2.5 |  |
| 3,3 | :gtceu:sulfuric_naphtha: Sulfuric Naphtha | *4,2.5 |  |
| 3,1 | :gtceu:sulfuric_gas: Sulfuric Gas | *4,2.5 |  |
| 5,2 | :gtceu:light_fuel: Light Fuel | *6,2.5 |  |
| 5,3 | :gtceu:heavy_fuel: Heavy Fuel | *6,2.5 |  |
| 5,1 | :gtceu:refinery_gas: Refinery Gas | *6,2.5 |  |
| 5,4 | :gtceu:naphtha: Naphtha | *6,2.5 |  |
| 6,3.5 | {green :gtceu:hydrogen: Hydrogen} | ?6,2.5 |  |
| 6,1.5 | {green :gtceu:steam: Steam} | ?6,2.5 |  |
| 7,2.5 | :gtceu:lightly_steam_cracked_light_fuel: Lightly Steam-Cracked Light Fuel | *8,2.5 |  |
| 9,2.5 | {orange :gtceu:methane: Methane} |  |  |

{grey From the} [flowcharts of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E6%A8%A1%E6%9D%BF:FlowChart){grey , December 2026, redrawn. Shared under} [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}
