---
parent: gtnh/flowcharts
position: 3
---

# Plastics

## Polyethylene

map:
| 1,0.5 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | *2,1 *2,0 | Steam Cell<br>Circuit 3<br>1000 mB Light Fuel<br>→ Empty Cell<br>→ 800 mB Severely Steam-Cracked Light Fuel<br>30 EU/t, 16 s |
| 3,0.5 | {blue :gtceu:lv_distillery: Distillery :lv:} | *4,0.5 | Circuit 10<br>1000 mB Severely Steam-Cracked Light Fuel<br>→ 3 Tiny Pile of Carbon Dust<br>→ 250 mB Ethylene<br>30 EU/t, 12 s |
| 5,0.5 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:} | *6,0.5 | Oxygen Cell<br>Circuit 1<br>144 mB Ethylene<br>→ Empty Cell<br>→ 216 mB Molten Polyethylene<br>30 EU/t, 8 s |
| 0,1 | {green :gtceu:light_fuel: Light Fuel} | *1,0.5 |  |
| 0,0 | {green :gtceu:refinery_gas: Refinery Gas} | *1,0.5 |  |
| 1,2 | {green Steam Cell} | 1,0.5 |  |
| 2,1 | :gtceu:severely_steam_cracked_light_fuel: Severely Steam-Cracked Light Fuel | *3,0.5 |  |
| 2,0 | Severely Steam-Cracked Refinery Gas | *3,0.5 |  |
| 4,0.5 | :gtceu:ethylene: Ethylene | *5,0.5 |  |
| 6,0.5 | {orange :gtceu:polyethylene: Molten Polyethylene} |  |  |
| 5,2 | {green Oxygen Cell} | 5,0.5 |  |

## Polytetrafluoroethylene

map:
| 2,3 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 3,3 | Circuit 1<br>1000 mB Hydrogen<br>1000 mB Fluorine<br>→ 1000 mB Hydrofluoric Acid<br>7 EU/t, 3 s |
| 6,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *6,1 | Circuit 2<br>2160 mB Tetrafluoroethylene<br>7500 mB Oxygen<br>100 mB Titaniumtetrachloride<br>→ 4320 mB Molten Polytetrafluoroethylene<br>30 EU/t, 40 s |
| 4,0 | {blue :gtceu:lv_electrolyzer: Electrolyzer :lv:} | 1,2~0.4 4,1 | Circuit 1<br>1000 mB Hydrochloric Acid<br>→ 1000 mB Hydrogen<br>→ 1000 mB Chlorine<br>30 EU/t, 36 s |
| 2,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 3,1 | Carbon Dust<br>Circuit 1<br>4000 mB Hydrogen<br>→ 1000 mB Methane<br>30 EU/t, 100 s |
| 4,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | *5,2 5,1 | Circuit 24<br>4000 mB Hydrofluoric Acid<br>2000 mB Methane<br>12,000 mB Chlorine<br>→ 1000 mB Tetrafluoroethylene<br>→ 12,000 mB Hydrochloric Acid<br>120 EU/t, 27 s |
| 1,3 | {green :gtceu:fluorine: Fluorine} | 2,3 |  |
| 2,2 | {green :gtceu:carbon_dust: Carbon Dust} | 2,1 |  |
| 6,1 | {orange :gtceu:polytetrafluoroethylene: Molten Polytetrafluoroethylene} |  |  |
| 1,2 | :gtceu:hydrogen: Hydrogen | 2,3 2,1 |  |
| 3,1 | :gtceu:methane: Methane | *4,2 |  |
| 3,3 | :gtceu:hydrofluoric_acid: Hydrofluoric Acid | *4,2 |  |
| 5,1 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 4,0 |  |
| 6,3 | {green :gtceu:oxygen: Oxygen} | *6,2 |  |
| 5,3 | {green :gtceu:titanium_tetrachloride: Titaniumtetrachloride} | ?6,2 |  |
| 5,2 | :gtceu:tetrafluoroethylene: Tetrafluoroethylene | *6,2 |  |
| 4,1 | :gtceu:chlorine: Chlorine | *4,2 |  |

## Epoxy

map:
| 1,0 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 2,3.5~0.15 *2,-0.5 *2,0.5 | 3 Sodium Hydroxide Dust<br>Circuit 23<br>1000 mB Propene<br>4000 mB Chlorine<br>1000 mB Water<br>→ 1000 mB Epichlorohydrin<br>→ 1000 mB Salt Water<br>→ 2000 mB Hydrochloric Acid<br>30 EU/t, 32 s |
| 3,0 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *3.5,0 2,3.5~-0.15 | 6 Sodium Hydroxide Dust<br>Circuit 24<br>1000 mB Acetone<br>2000 mB Phenol<br>1000 mB Hydrochloric Acid<br>2000 mB Epichlorohydrin<br>→ 1000 mB Molten Epoxid<br>→ 2000 mB Salt Water<br>→ 2000 mB Diluted Hydrochloric Acid<br>30 EU/t, 24 s |
| 2,2.5 | {blue :gtceu:lv_electrolyzer: Electrolyzer :lv:} | 2.6,1 2,1.25 1.4,1 | Circuit 1<br>1000 mB Salt Water<br>→ 3 Sodium Hydroxide Dust<br>→ 1000 mB Hydrogen<br>→ 1000 mB Chlorine<br>30 EU/t, 36 s |
| 0.5,0 | {green :gtceu:propene: Propene} | *1,0 |  |
| 1,-1 | {green :minecraft:water: Water} | *1,0 |  |
| 1.4,1 | {yellow :gtceu:chlorine: Chlorine} | *1,0 |  |
| 2,0.5 | {yellow :gtceu:hydrochloric_acid: Hydrochloric Acid} | *3,0 |  |
| 2,-0.5 | :gtceu:epichlorohydrin: Epichlorohydrin | *3,0 |  |
| 2.75,-1 | {green :gtceu:acetone: Acetone} | *3,0 |  |
| 3.25,-1 | {green :gtceu:phenol: Phenol} | *3,0 |  |
| 3.5,0 | {orange :gtceu:epoxy: Molten Epoxid} |  |  |
| 2,1.25 | :gtceu:sodium_hydroxide_dust: Sodium Hydroxide Dust | 1,0 3,0 |  |
| 2,3.5 | :gtceu:salt_water: Salt Water | 2,2.5 |  |
| 2.6,1 | {orange :gtceu:hydrogen: Hydrogen} |  |  |

## Polybenzimidazole

map:
| 0,1 | {blue Industrial Mixer :ulv:} | 0,2 | Circuit 1<br>1000 mB Sulfuric Acid<br>1000 mB Nitric Acid<br>→ 2000 mB Nitration Mixture<br>2 EU/t, 24 s |
| 1,1 | {blue :gtceu:distillation_tower: Distillation Tower :mv:} | 1,0 | 3000 mB Diluted Sulfuric Acid<br>→ 2000 mB Sulfuric Acid<br>→ 1000 mB Water<br>120 EU/t, 30 s |
| 1,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 1,3 | Circuit 1<br>2000 mB Nitration Mixture<br>1000 mB Chlorobenzene<br>→ 1000 mB Diluted Sulfuric Acid<br>→ 1000 mB 2-Nitrochlorobenzene<br>480 EU/t, 5 s |
| 2,3 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 2,2 3,4 | Circuit 1<br>2000 mB Chlorine<br>1000 mB Benzene<br>→ 1000 mB Hydrochloric Acid<br>→ 1000 mB Chlorobenzene<br>30 EU/t, 12 s |
| 0,4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 1,4 | Copper Dust<br>Circuit 9<br>18,000 mB 2-Nitrochlorobenzene<br>→ 9000 mB 3,3-Dichlorobenzidine<br>1,920 EU/t, 90 s |
| 4,4 | {blue :gtceu:lv_electrolyzer: Electrolyzer :lv:} | 3,3 | Circuit 1<br>1000 mB Hydrochloric Acid<br>→ 1000 mB Hydrogen<br>→ 1000 mB Chlorine<br>30 EU/t, 36 s |
| 2,5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :iv:} | 3,5 3,4 | Zinc Dust<br>1000 mB 3,3-Dichlorobenzidine<br>2000 mB Ammonia<br>→ 2000 mB Hydrochloric Acid<br>→ 1000 mB 3,3-Diaminobenzidine<br>7,680 EU/t, 5 s |
| 1,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :iv:} | *2,6 0,5 | 2000 mB Phenol<br>1000 mB Sulfuric Acid<br>1000 mB Phthalic Acid<br>→ 1000 mB Diluted Sulfuric Acid<br>→ 1000 mB Diphenyl Isophthalate<br>7,680 EU/t, 5 s |
| 0,6 | {blue :gtceu:distillation_tower: Distillation Tower :mv:} | 0,7 | 3000 mB Diluted Sulfuric Acid<br>→ 2000 mB Sulfuric Acid<br>→ 1000 mB Water<br>120 EU/t, 30 s |
| 3,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :iv:} | *4,6 2,7 | 1000 mB 3,3-Diaminobenzidine<br>1000 mB Diphenyl Isophthalate<br>→ 1000 mB Molten Polybenzimidazole<br>→ 2000 mB Phenol<br>7,680 EU/t, 5 s |
| 1,8 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 1,7 | Potassium Dichromate Dust<br>54,000 mB Oxygen<br>9000 mB 1,2-Dimethylbenzene<br>→ 18,000 mB Water<br>→ 9000 mB Phthalic Acid<br>1,920 EU/t, 45 s |
| 0,0 | {green :gtceu:nitric_acid: Nitric Acid} | 0,1 |  |
| 1,0 | {yellow :gtceu:sulfuric_acid: Sulfuric Acid} | 0,1 |  |
| 2,1 | {green :gtceu:diluted_sulfuric_acid: Diluted Sulfuric Acid} | 1,1 |  |
| 0,2 | :gtceu:nitration_mixture: Nitration Mixture | 1,2 |  |
| 2,2 | :gtceu:chlorobenzene: Chlorobenzene | 1,2 |  |
| 3,2 | {green :gtceu:benzene: Benzene} | 2,3 |  |
| 0,3 | {green :gtceu:copper_dust: Copper Dust} | 0,4 |  |
| 1,3 | 2-Nitrochlorobenzene | 0,4 |  |
| 3,3 | :gtceu:chlorine: Chlorine | 2,3 |  |
| 1,4 | 3,3-Dichlorobenzidine | 2,5 |  |
| 2,4 | {green :gtceu:ammonia: Ammonia} | 2,5 |  |
| 3,4 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 4,4 |  |
| 0,5 | :gtceu:diluted_sulfuric_acid: Diluted Sulfuric Acid | 0,6 |  |
| 1,5 | {green :gtceu:zinc_dust: Zinc Dust} | 2,5 |  |
| 3,5 | 3,3-Diaminobenzidine | *3,6 |  |
| 2,6 | :gtceu:diphenyl_isophthalate: Diphenyl Isophthalate | *3,6 |  |
| 4,6 | {orange :gtceu:polybenzimidazole: Molten Polybenzimidazole} |  |  |
| 0,7 | {yellow :gtceu:sulfuric_acid: Sulfuric Acid} | *1,6 |  |
| 1,7 | :gtceu:phthalic_acid: Phthalic Acid | *1,6 |  |
| 2,7 | :gtceu:phenol: Phenol | 1,6 |  |
| 0,8 | {green :gtceu:potassium_dichromate_dust: Potassium Dichromate Dust} | 1,8 |  |
| 0,9 | {green :gtceu:oxygen: Oxygen} | 1,8 |  |
| 1,9 | {green :gtceu:dimethylbenzene: 1,2-Dimethylbenzene} | 1,8 |  |

## Ethyl Cyanoacrylate

map:
| 5,1 | {blue :gtceu:hv_fluid_heater: Fluid Heater :hv:} | *7,1 | 100 mB Cyanoacrylate Polymer<br>→ 100 mB Ethyl Cyanoacrylate (Super Glue)<br>480 EU/t, 45 s |
| 3,3 | {blue Chemical Plant :mv:} | 4,3 | Formaldehyde Catalyst<br>Circuit 21<br>32,000 mB Oxygen<br>32,000 mB Methanol<br>→ 32,000 mB Formaldehyde<br>120 EU/t, 90 s |
| 5,3 | {blue Chemical Plant :iv:} | *5,2 | Solid-Acid Catalyst<br>Circuit 22<br>100 mB Ethyl Cyanoacetate<br>100 mB Formaldehyde<br>→ 100 mB Cyanoacrylate Polymer<br>→ 1000 mB Water<br>7,680 EU/t, 10 s |
| 5,5 | {blue Chemical Plant (faster with Copper Sulfate)} | *5,4 ?6,4.5 | Solid-Acid Catalyst<br>6 Copper(II) Sulfate Dust<br>45 Cyanoacetic Acid Dust<br>Circuit 20<br>5000 mB Ethanol<br>→ 11 Copper(II) Sulfate Pentahydrate Dust<br>→ 5000 mB Ethyl Cyanoacetate<br>6,000 EU/t, 500 s |
| 7,5 | {blue Dehydrator :lv:} | ?6,5.5 | 11 Copper(II) Sulfate Pentahydrate Dust<br>→ 6 Copper(II) Sulfate Dust<br>→ 5000 mB Water<br>10 EU/t, 300 s |
| 3,6 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 4,6 | 40 Brown Algae Biomass<br>2000 mB Distilled Water<br>→ 20 Sodium Carbonate Dust<br>30 EU/t, 30 s |
| 1,7 | {blue Chemical Plant :hv:} | 2,7 | Pink Metal Catalyst<br>Circuit 23<br>2000 mB Methane<br>2000 mB Ammonia<br>6000 mB Oxygen<br>→ 2000 mB Hydrogen Cyanide<br>→ 6000 mB Water<br>480 EU/t, 10 s |
| 3,7 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 4,7 | 3 Sodium Hydroxide Dust<br>Circuit 17<br>1000 mB Hydrogen Cyanide<br>→ 3 Sodium Cyanide Dust<br>→ 1000 mB Water<br>30 EU/t, 10 s |
| 5,7 | {blue Chemical Plant :ev:} | 5,6 7,7 6,8~-0.5 | 6 Sodium Carbonate Dust<br>3 Sodium Cyanide Dust<br>Circuit 19<br>1000 mB Chloroacetic Acid<br>2000 mB Hydrochloric Acid<br>→ 9 Cyanoacetic Acid Dust<br>→ 6 Salt<br>→ 1000 mB Carbon Dioxide<br>→ 1000 mB Water<br>1,000 EU/t, 20 s |
| 3,9 | {blue :gtceu:mv_mixer: Mixer :mv:} | 5,10~0.4 | Circuit 1<br>1000 mB Dichloroacetic Acid<br>1000 mB Trichloroacetic Acid<br>→ 2000 mB Chloroacetic Mixture<br>100 EU/t, 5 s |
| 5,9 | {blue :gtceu:distillation_tower: Distillation Tower :iv:} | *5,8 4,8.5 4,9.5 | 1000 mB Chloroacetic Mixture<br>→ 100 mB Chloroacetic Acid<br>→ 450 mB Dichloroacetic Acid<br>→ 450 mB Trichloroacetic Acid<br>7,680 EU/t, 4 s |
| 6,9 | {blue :gtceu:lv_electrolyzer: Electrolyzer :lv:} | 7,9 6,10 | 2 Salt<br>→ Sodium Dust<br>→ 1000 mB Chlorine<br>30 EU/t, 16 s |
| 3,11 | {blue Dehydrator :hv:} | 4,11 | 2000 mB Acetic Acid<br>→ 1000 mB Water<br>→ 1000 mB Acetic Anhydride<br>480 EU/t, 30 s |
| 5,11 | {blue Chemical Plant :ev:} | *5,10 4,11~-0.3 | Circuit 18<br>1000 mB Acetic Acid<br>1000 mB Chlorine<br>1000 mB Acetic Anhydride<br>→ 1000 mB Chloroacetic Mixture<br>→ 950 mB Acetic Anhydride<br>1,000 EU/t, 150 s |
| 2,12 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor} | ?3,12 | Circuit 1<br>1000 mB Methanol<br>1000 mB Acetic Acid<br>→ 1000 mB Methyl Acetate<br>→ 1000 mB Water<br>30 EU/t, 12 s |
| 4,12 | {blue Chemical Plant :hv:} | ?4,11 | Blue Metal Catalyst<br>Circuit 17<br>1000 mB Carbon Monoxide<br>1000 mB Methyl Acetate<br>→ 1000 mB Acetic Anhydride<br>480 EU/t, 10 s |
| 7,1 | {orange Ethyl Cyanoacrylate (Super Glue)} |  |  |
| 5,2 | Cyanoacrylate Polymer | *5,1 |  |
| 2,3 | {green :gtceu:methanol: Methanol} | 3,3 |  |
| 4,3 | :gtceu:formaldehyde: Formaldehyde | 5,3 |  |
| 5,4 | Ethyl Cyanoacetate | *5,3 |  |
| 6,4.5 | Copper(II) Sulfate Pentahydrate Dust | ?7,5 |  |
| 6,5.5 | Copper(II) Sulfate Dust | ?5,5 |  |
| 2,5 | {green :gtceu:oxygen: Oxygen} | 3,3 1,7 |  |
| 4,5 | {green :gtceu:ethanol: Ethanol} | 5,5 |  |
| 1,6 | {green :gtceu:methane: Methane} | 1,7 |  |
| 2,6 | {green Brown Algae Biomass} | 3,6 |  |
| 4,6 | Sodium Carbonate Dust | 5,7 |  |
| 5,6 | :gtceu:cyanoacetic_acid_dust: Cyanoacetic Acid Dust | *5,5 |  |
| 2,7 | :gtceu:hydrogen_cyanide: Hydrogen Cyanide | 3,7 |  |
| 4,7 | :gtceu:sodium_cyanide_dust: Sodium Cyanide Dust | 5,7 |  |
| 7,7 | {orange :gtceu:carbon_dioxide: Carbon Dioxide} |  |  |
| 1,8 | {green :gtceu:ammonia: Ammonia} | 1,7 |  |
| 3,8 | {green :gtceu:sodium_hydroxide_dust: Sodium Hydroxide Dust} | 3,7 |  |
| 4,7.75 | {green :gtceu:hydrochloric_acid: Hydrochloric Acid} | 5,7 |  |
| 5,8 | Chloroacetic Acid | *5,7 |  |
| 6,8 | Salt | 6,9 |  |
| 4,8.5 | Dichloroacetic Acid | 3,9 |  |
| 4,9.5 | Trichloroacetic Acid | 3,9 |  |
| 7,9 | {orange :gtceu:sodium_dust: Sodium Dust} |  |  |
| 5,10 | :gtceu:chloroacetic_mixture: Chloroacetic Mixture | *5,9 |  |
| 6,10 | {yellow :gtceu:chlorine: Chlorine} | 5,11~-0.5 |  |
| 2,11 | {green :gtceu:acetic_acid: Acetic Acid} | 3,11 5,11~-0.3 ?2,12 |  |
| 4,11 | :gtceu:acetic_anhydride: Acetic Anhydride | *5,11 |  |
| 2,13 | {green :gtceu:methanol: Methanol} | ?2,12 |  |
| 4,13 | {green :gtceu:carbon_monoxide: Carbon Monoxide} | ?4,12 |  |
| 3,12 | :gtceu:methyl_acetate: Methyl Acetate | ?4,12 |  |

## Radox Polymer

map:
| 6,1 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :uv:} | *5,1 | Circuit 2<br>2160 mB Radox Gas<br>7500 mB Oxygen Plasma<br>100 mB Titanium Plasma<br>→ 720 mB Molten Radox Polymer<br>491,520 EU/t, 30 s |
| 3,2 | {blue :gtceu:distillation_tower: Distillation Tower :uv:} | 4,3 2,3 | 1000 mB Diluted Xenoxene<br>→ Ashes<br>→ 250 mB Xenoxene<br>→ 300 mB Light Radox<br>491,520 EU/t, 30 s |
| 5,3 | {blue :gtceu:cracker: Oil Cracker :uv:} | *5,4 | Circuit 24<br>100 mB Light Radox<br>1 mB Silver Plasma<br>→ 50 mB Super Light Radox<br>491,520 EU/t, 25 s |
| 7,3 | {blue :gtceu:distillation_tower: Distillation Tower :uv:} | *7,1 | 1000 mB Cracked Radox<br>→ Ashes<br>→ 100 mB Radox Gas<br>→ 200 mB Light Radox<br>491,520 EU/t, 30 s |
| 1,4 | {blue Industrial Coke Oven :uv:} | *2,4 | 64 Barnarda C Wood<br>Circuit 24<br>1000 mB Xenoxene<br>→ 8 Ashes<br>→ 1000 mB Raw Radox<br>491,520 EU/t, 144 s |
| 3,4 | {blue :gtceu:distillation_tower: Distillation Tower :uhv:} | *5,4 *4,3 3,3 2.5,5 3.5,5 | 5000 mB Raw Radox<br>→ 5 Ashes<br>→ 600 mB Heavy Oil<br>→ 300 mB Oil<br>→ 1000 mB Creosote Oil<br>→ 1400 mB Water<br>→ 50 mB Fermented Bacterial Sludge<br>→ 50 mB Fermented Biomass<br>→ 100 mB Super Heavy Radox<br>→ 150 mB Heavy Radox<br>→ 50 mB Diluted Xenoxene<br>→ 300 mB Light Radox<br>→ 500 mB Super Light Radox<br>1,966,080 EU/t, 40 s |
| 6,4 | {blue :gtceu:cracker: Oil Cracker :uv:} | *7,4 | Circuit 24<br>100 mB Super Light Radox<br>1 mB Silver Plasma<br>→ 100 mB Cracked Radox<br>491,520 EU/t, 25 s |
| 5,1 | {orange Molten Radox Polymer} |  |  |
| 7,1 | Radox Gas | *6,1 |  |
| 5.5,2 | {green Titanium Plasma} | 6,1 |  |
| 6.5,2 | {green :gtceu:oxygen_plasma: Oxygen Plasma} | 6,1 |  |
| 1,3 | {green Barnarda C Wood} | *1,4 |  |
| 2,3 | {yellow Xenoxene} | 1,4 |  |
| 3,3 | Diluted Xenoxene | 3,2 |  |
| 4,3 | Light Radox | *5,3 |  |
| 6,3 | {green Silver Plasma} | 5,3 6,4 |  |
| 2,4 | Raw Radox | *3,4 |  |
| 5,4 | Super Light Radox | *6,4 |  |
| 7,4 | Cracked Radox | *7,3 |  |
| 2.5,5 | {orange Super Heavy Radox} |  |  |
| 3.5,5 | {orange Heavy Radox} |  |  |

{grey From the} [flowcharts of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E6%A8%A1%E6%9D%BF:FlowChart){grey , December 2026, redrawn. Shared under} [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}
