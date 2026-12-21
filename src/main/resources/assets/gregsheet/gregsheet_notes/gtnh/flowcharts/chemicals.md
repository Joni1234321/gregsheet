---
parent: gtnh/flowcharts
position: 4
---

# Chemicals

## Iron III Chloride

map:
| 1,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor} | 2,1.5~-0.2 | Circuit 1<br>1000 mB Hydrogen<br>1000 mB Chlorine<br>→ 1000 mB Hydrochloric Acid<br>7 EU/t, 3 s |
| 3,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | 2,2.5~-0.2 4,2 | Iron Dust<br>3000 mB Hydrochloric Acid<br>→ 1000 mB Iron III Chloride<br>→ 3000 mB Hydrogen<br>30 EU/t, 20 s |
| 2,1.5 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 3,2~-0.2 |  |
| 4,2 | {orange :gtceu:iron_iii_chloride: Iron III Chloride} |  |  |
| 1,3 | {green :gtceu:chlorine: Chlorine} | 1,2 |  |
| 2,2.5 | :gtceu:hydrogen: Hydrogen | 1,2~-0.2 |  |
| 3,3 | {green :gtceu:iron_dust: Iron Dust} | 3,2 |  |

## Sodium Persulfate

map:
| 2,2 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor} | ?2,3 3,2 | 2 Salt<br>Circuit 1<br>1000 mB Sulfuric Acid<br>→ 7 Sodium Bisulfate Dust<br>→ 1000 mB Hydrochloric Acid<br>30 EU/t, 3 s |
| 4,2 | {blue :gtceu:lv_electrolyzer: Electrolyzer} | 4,3 5,2 | 14 Sodium Bisulfate Dust<br>2 Empty Cell<br>→ 2 Hydrogen Cell<br>→ 1000 mB Sodium Persulfate<br>30 EU/t, 30 s |
| 2,1 | {green :gtceu:sulfuric_acid: Sulfuric Acid} | 2,2 |  |
| 1,1.5 | {green :gtceu:sodium_hydroxide_dust: Sodium Hydroxide Dust} | ?2,2 |  |
| 1,2.5 | {green Salt} | ?2,2 |  |
| 2,3 | {orange :gtceu:hydrochloric_acid: Hydrochloric Acid} |  |  |
| 3,2 | :gtceu:sodium_bisulfate_dust: Sodium Bisulfate Dust | 4,2 |  |
| 4,3 | {orange :gtceu:hydrogen: Hydrogen} |  |  |
| 5,2 | {orange :gtceu:sodium_persulfate: Sodium Persulfate} |  |  |

## Hydrogen Peroxide

map:
| 1,2 | {blue Chemical Plant single use :mv:} | 2,2 | 15 Phthalic Anhydride Dust<br>Circuit 4<br>1000 mB Ethylbenzene<br>→ 1000 mB 2-Ethylanthraquinone<br>120 EU/t, 15 s |
| 3,2 | {blue Chemical Plant :mv:} | 4,2 | Orange Metal Catalyst<br>Circuit 4<br>1000 mB 2-Ethylanthraquinone<br>2000 mB Hydrogen<br>→ 1000 mB 2-Ethylanthrahydroquinone<br>120 EU/t, 40 s |
| 5,2 | {blue Chemical Plant} | 6,2 2,2~-0.3 | Circuit 4<br>10,000 mB Oxygen<br>5000 mB 2-Ethylanthrahydroquinone<br>50 mB Anthracene<br>→ 5000 mB 2-Ethylanthraquinone<br>→ 5000 mB Hydrogen Peroxide<br>240 EU/t, 5 s |
| 2,3 | {blue Dehydrator :mv:} | 1,3 | 1000 mB Phthalic Acid<br>→ 15 Phthalic Anhydride Dust<br>120 EU/t, 60 s |
| 2,4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | ?3,3 | Potassium Dichromate Dust<br>54,000 mB Oxygen<br>9000 mB 1,2-Dimethylbenzene<br>→ 18,000 mB Water<br>→ 9000 mB Phthalic Acid<br>1,920 EU/t, 45 s |
| 4,4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | ?3,3 | 5 Lithium Dust<br>2000 mB Naphthalene<br>→ 2500 mB Phthalic Acid<br>30 EU/t, 16 s |
| 1,1 | {green :gtceu:ethylbenzene: Ethylbenzene} | 1,2 |  |
| 3,1 | {green :gtceu:hydrogen: Hydrogen} | 3,2 |  |
| 4.5,1 | {green :gtceu:oxygen: Oxygen} | ?5,2 |  |
| 5.5,1 | {green :gtceu:air: Air} | ?5,2 |  |
| 2,2 | 2-Ethylanthraquinone | 3,2 |  |
| 6,2 | {orange :gtceu:hydrogen_peroxide: Hydrogen Peroxide} |  |  |
| 4,2 | 2-Ethylanthrahydroquinone | 5,2 |  |
| 1,3 | Phthalic Anhydride Dust | 1,2 |  |
| 3,3 | :gtceu:phthalic_acid: Phthalic Acid | 2,3 |  |
| 5,3 | {green Anthracene} | 5,2 |  |
| 1,4 | {green :gtceu:oxygen: Oxygen} | 2,4 |  |
| 1,5 | {green :gtceu:dimethylbenzene: 1,2-Dimethylbenzene} | 2,4 |  |
| 2,5 | {green :gtceu:potassium_dichromate_dust: Potassium Dichromate Dust} | 2,4 |  |
| 4,5 | {green :gtceu:lithium_dust: Lithium Dust} | 4,4 |  |
| 5,5 | {green :gtceu:naphthalene: Naphthalene} | 4,4 |  |

## Industrial Strength Hydrofluoric Acid

map:
| 3,1 | {blue :gtceu:distillation_tower: Distillation Tower :mv:} | 4,1 | 1000 mB Sulfurous Acid<br>→ 500 mB Sulfur Dioxide<br>→ 500 mB Water<br>60 EU/t, 10 s |
| 1,3 | {blue :gtceu:lv_chemical_reactor: Chemical Reactor :lv:}<br>{blue small machine} | 1,2 2,3 | 32 Apatite Dust<br>Circuit 2<br>4000 mB Sulfuric Acid<br>→ 2 Sulfur Dust<br>→ 8000 mB Sulfuric Apatite Mix<br>30 EU/t, 20 s |
| 3,3 | {blue :gtceu:distillation_tower: Distillation Tower :mv:} | 3,2 4,2 4,3 | 5200 mB Sulfuric Apatite Mix<br>→ 3800 mB Sulfurous Acid<br>→ 1000 mB Industrial Strength Hydrogen Chloride<br>→ 400 mB Industrial Strength Hydrofluoric Acid<br>120 EU/t, 45 s |
| 5,3 | {blue Chemical Plant makes more :hv:} | 4,3~0.5 | Circuit 22<br>2000 mB Industrial Strength Hydrofluoric Acid<br>5000 mB Hydrofluoric Acid<br>→ 4500 mB Industrial Strength Hydrofluoric Acid<br>480 EU/t, 30 s |
| 4,1 | {orange :gtceu:sulfur_dioxide: Sulfur Dioxide} |  |  |
| 1,2 | {orange :gtceu:sulfur_dust: Sulfur Dust} |  |  |
| 3,2 | Sulfurous Acid | 3,1 |  |
| 4,2 | {orange Industrial Strength Hydrogen Chloride} |  |  |
| 2,3 | Sulfuric Apatite Mix | 3,3 |  |
| 4,3 | {orange Industrial Strength Hydrofluoric Acid} | 5,3 |  |
| 1,4 | {green :gtceu:apatite_dust: Apatite Dust} | 1,3 |  |
| 2,4 | {green :gtceu:sulfuric_acid: Sulfuric Acid} | 1,3 |  |
| 5,4 | {green :gtceu:hydrofluoric_acid: Hydrofluoric Acid} | 5,3 |  |

## Fluoroantimonic Acid

map:
| 6,7 | {blue :gtceu:distillation_tower: Distillation Tower :mv:} | 4,8 *6,6 | 1000 mB Antimony Pentachloride Solution<br>→ 1000 mB Ether<br>→ 1000 mB Antimony Pentachloride<br>120 EU/t, 30 s |
| 4,7 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | *5,7 | Circuit 1<br>1000 mB Antimony Trichloride Solution<br>2000 mB Chlorine<br>→ 1000 mB Antimony Pentachloride Solution<br>480 EU/t, 9 s |
| 2,7 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | *3,7 | Antimony Dust<br>Circuit 1<br>1000 mB Ether<br>3000 mB Chlorine<br>→ 1000 mB Antimony Trichloride Solution<br>30 EU/t, 3 s |
| 4,6 | {blue :gtceu:lv_electrolyzer: Electrolyzer :lv:} | 3,5 3,6 | Circuit 1<br>1000 mB Hydrochloric Acid<br>→ 1000 mB Hydrogen<br>→ 1000 mB Chlorine<br>30 EU/t, 36 s |
| 6,5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :lv:} | ?6,3 5,6 | Circuit 1<br>1000 mB Antimony Pentachloride<br>5000 mB Hydrofluoric Acid<br>→ 1000 mB Antimony Pentafluoride<br>→ 5000 mB Hydrochloric Acid<br>30 EU/t, 21 s |
| 4,5 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 5,5 | Circuit 1<br>1000 mB Hydrogen<br>1000 mB Fluorine<br>→ 1000 mB Hydrofluoric Acid<br>7 EU/t, 3 s |
| 5,3 | {blue :gtceu:distillation_tower: Distillation Tower :mv:} | 4,2 ?6,3 | 4000 mB Antimony Pentafluoride Solution<br>→ 4000 mB Antimony Pentafluoride<br>→ 500 mB Ether<br>120 EU/t, 5 s |
| 3,3 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :iv:} | *4,3 | 8 Antimony Dust<br>Circuit 24<br>1000 mB Ether<br>40,000 mB Fluorine<br>8000 mB Crushed Ice<br>→ 8000 mB Antimony Pentafluoride Solution<br>7,680 EU/t, 40 s |
| 1,3 | {blue :gtceu:vacuum_freezer: Vacuum Freezer :mv:} | *2,3 | 1000 mB Water<br>→ 1000 mB Crushed Ice<br>120 EU/t, 2.5 s |
| 6,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | *6,1 | Circuit 1<br>1000 mB Antimony Pentafluoride<br>1000 mB Hydrofluoric Acid<br>→ 1000 mB Fluoroantimonic Acid<br>1,920 EU/t, 42 s |
| 4,8 | Ether | 2,7 |  |
| 5,7 | Antimony Pentachloride Solution | *6,7 |  |
| 3,7 | Antimony Trichloride Solution | *4,7 |  |
| 6,6 | Antimony Pentachloride | *6,5 |  |
| 5,6 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 4,6 |  |
| 3,6 | :gtceu:chlorine: Chlorine | 4,7 2,7 |  |
| 2,4 | {green :gtceu:antimony_dust: Antimony Dust} | ?2,7 ?3,3 |  |
| 5,5 | :gtceu:hydrofluoric_acid: Hydrofluoric Acid | 6,5 |  |
| 3,5 | :gtceu:hydrogen: Hydrogen | 4,5 |  |
| 1,2 | {green :minecraft:water: Water} | *1,3 |  |
| 4,4 | {green :gtceu:fluorine: Fluorine} | ?4,5 ?3,3 |  |
| 6,3 | Antimony Pentafluoride | *6,2 |  |
| 4,3 | Antimony Pentafluoride Solution | *5,3 |  |
| 2,3 | Crushed Ice | *3,3 |  |
| 5,2 | {green :gtceu:hydrofluoric_acid: Hydrofluoric Acid} | 6,2 |  |
| 4,2 | Ether | 3,3 |  |
| 6,1 | {orange :gtceu:fluoroantimonic_acid: Fluoroantimonic Acid} |  |  |

## Iodine

map:
| 1,0 | {blue Industrial Furnace :lv:} | *3,-1 |  |
| 0,1 | {blue Zhuhai Fishing Pond :lv:} | 0,0 | Circuit 15<br>→ Leather Boots<br>→ Leather<br>→ Bone<br>→ Water Bottle<br>→ String<br>→ Fishing Rod<br>→ Bowl<br>→ Stick<br>→ 10 Ink Sac<br>→ Tripwire Hook<br>→ Rotten Flesh<br>→ Seaweed<br>15 EU/t, 10 s |
| 0,-1 | {blue Extreme Industrial Greenhouse} | 0,0 |  |
| 3,-2 | {blue :gtceu:hv_mixer: Mixer :hv:} | *2,-2 3,-3 | 8 Seaweed Ash Dust<br>1200 mB Diluted Sulfuric Acid<br>→ Calcite Dust<br>→ 1200 mB Seaweed Concentrate<br>240 EU/t, 30 s |
| 1,-2 | {blue Industrial Centrifuge :hv:} | 1,-3 *0,-2 | 2000 mB Seaweed Concentrate<br>2000 mB Chlorobenzene<br>→ Iodine Dust<br>→ 200 mB Seaweed Byproducts<br>480 EU/t, 30 s |
| 0,0 | {green Seaweed} | *1,0 |  |
| 1,-3 | {orange Seaweed Byproducts} |  |  |
| 0,-2 | {orange :gtceu:iodine_dust: Iodine Dust} |  |  |
| 2,-1 | {green :gtceu:diluted_sulfuric_acid: Diluted Sulfuric Acid} | *3,-2 |  |
| 1,-1 | {green :gtceu:chlorobenzene: Chlorobenzene} | *1,-2 |  |
| 2,-2 | Seaweed Concentrate | *1,-2 |  |
| 3,-3 | {orange :gtceu:calcite_dust: Calcite Dust} |  |  |
| 3,-1 | Seaweed Ash Dust | *3,-2 |  |

## Activated Carbon Filter

map:
| 2,16 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :luv:} | *3,16 | Carbon Dust<br>1000 mB Phosphoric Acid<br>→ Pre-Activated Carbon Dust<br>30,720 EU/t, 5 s |
| 4,16 | {blue :gtceu:electric_blast_furnace: Blast Furnace :ev:} | *5,16 | Pre-Activated Carbon Dust<br>→ Dirty Activated Carbon Dust<br>1,920 EU/t, 10 s |
| 6,16 | {blue :gtceu:iv_chemical_bath: Chemical Bath :iv:} | *7,16 *4,15 | Dirty Activated Carbon Dust<br>1000 mB Water<br>→ Activated Carbon Dust<br>→ 1000 mB Phosphoric Acid<br>7,680 EU/t, 2 s |
| 7,15 | {blue Assembling Machine :iv:} | *7,14 | 64 Activated Carbon Dust<br>16 Zinc Foil<br>→ Activated Carbon Filter Mesh<br>7,680 EU/t, 10 s |
| 1,16 | {green :gtceu:carbon_dust: Carbon Dust} | *2,16 |  |
| 4,15 | :gtceu:phosphoric_acid: Phosphoric Acid | *2,16 |  |
| 3,16 | Pre-Activated Carbon Dust | *4,16 |  |
| 5,16 | Dirty Activated Carbon Dust | *6,16 |  |
| 7,16 | :gtceu:activated_carbon_dust: Activated Carbon Dust | *7,15 |  |
| 6,15 | {green :gtceu:zinc_foil: Zinc Foil} | *7,15 |  |
| 7,14 | {orange Activated Carbon Filter Mesh} |  |  |

## Polyaluminium Chloride

map:
| 2,2 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :hv:} | 2,1 1.75,3~0.3 | 16 Aluminium Dust<br>48 Sodium Hydroxide Dust<br>Circuit 24<br>16,000 mB Water<br>→ 64 Sodium Aluminate Dust<br>→ 48,000 mB Hydrogen<br>480 EU/t, 20 s |
| 4,2 | {blue :gtceu:distillation_tower: Distillation Tower :ev:} | 4,3 3,2 4,1 | 10,000 mB Flocculation Waste Liquid<br>→ 20 Aluminium Dust<br>→ 30,000 mB Oxygen<br>→ 30,000 mB Hydrochloric Acid<br>1,920 EU/t, 20 ticks |
| 5,3 | {blue Flocculation Purification Unit :zpm:} | 5,2 | → Clay<br>→ Quartz Sand<br>→ Polyvinyl Chloride Chip<br>→ 1000 mB Ozonated Water (Grade 2)<br>→ 100,000 mB Polyaluminium Chloride<br>→ 900 mB Flocculated Water (Grade 3)<br>→ 100,000 mB Flocculation Waste Liquid<br>122,880 EU/t, 120 s |
| 2,4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :mv:} | 2.25,3~0.3 3,4 | 4 Sodium Aluminate Dust<br>Circuit 1<br>2000 mB Water<br>→ 4 Aluminium Hydroxide Dust<br>→ 3 Sodium Hydroxide Dust<br>120 EU/t, 2.5 s |
| 4,4 | {blue :gtceu:large_chemical_reactor: Large Chemical Reactor :ev:} | 5,4 | 8 Aluminium Hydroxide Dust<br>3000 mB Hydrochloric Acid<br>→ 1000 mB Polyaluminium Chloride<br>→ 3000 mB Water<br>1,920 EU/t, 4 s |
| 2,1 | {orange :gtceu:hydrogen: Hydrogen} |  |  |
| 4,1 | {orange :gtceu:oxygen: Oxygen} |  |  |
| 3,2 | :gtceu:aluminium_dust: Aluminium Dust | 2,2 |  |
| 5,2 | Flocculation Waste Liquid | 4,2 |  |
| 1.75,3 | Sodium Aluminate Dust | 2,4~0.3 |  |
| 1,4 | {green :minecraft:water: Water} | 2,4 |  |
| 2.25,3 | :gtceu:sodium_hydroxide_dust: Sodium Hydroxide Dust | 2,2~0.3 |  |
| 4,3 | :gtceu:hydrochloric_acid: Hydrochloric Acid | 4,4 |  |
| 3,4 | Aluminium Hydroxide Dust | 4,4 |  |
| 5,4 | Polyaluminium Chloride | 5,3 |  |

## Purified Water

map:
| 1,0 | {blue Clarifier Purification Unit :luv:} | *2,0 | → Activated Carbon Filter Mesh<br>→ Stick<br>→ Stone Dust<br>→ Gold Nugget<br>→ 1000 mB Water<br>→ 900 mB Filtered Water (Grade 1)<br>30,720 EU/t, 120 s |
| 3,0 | {blue Ozonation Purification Unit :luv:} | *4,0 | → Manganese Dust<br>→ Iron Dust<br>→ Sulfur Dust<br>→ 1000 mB Filtered Water (Grade 1)<br>→ 128,000 mB Ozone<br>→ 900 mB Ozonated Water (Grade 2)<br>30,720 EU/t, 120 s |
| 5,0 | {blue Flocculation Purification Unit :zpm:} | *6,0 | → Clay<br>→ Quartz Sand<br>→ Polyvinyl Chloride Chip<br>→ 1000 mB Ozonated Water (Grade 2)<br>→ 100,000 mB Polyaluminium Chloride<br>→ 900 mB Flocculated Water (Grade 3)<br>→ 100,000 mB Flocculation Waste Liquid<br>122,880 EU/t, 120 s |
| 6,-1 | {blue PH Neutralization Purification Unit :zpm:} | *6,-2 | → 64 Sodium Hydroxide Dust<br>→ 1000 mB Flocculated Water (Grade 3)<br>→ 1000 mB Hydrochloric Acid<br>→ 900 mB pH Neutralized Water (Grade 4)<br>122,880 EU/t, 120 s |
| 6,-3 | {blue Extreme Temperature Purification Unit :uv:} | *6,-4 | → 1000 mB pH Neutralized Water (Grade 4)<br>→ 10 mB Helium Plasma<br>→ 100 mB Super Coolant<br>→ 900 mB Extreme-Temperature Treated Water (Grade 5)<br>491,520 EU/t, 120 s |
| 5,-4 | {blue High Energy Laser Purification Unit :uv:} | *4,-4 | → Orundum Lens<br>→ Amber Lens<br>→ Aer Lens<br>→ Emerald Lens<br>→ Mana Diamond Lens<br>→ Blue Topaz Lens<br>→ Amethyst Lens<br>→ Fluor-Buergerite Lens<br>→ Dilithium Lens<br>→ 1000 mB Extreme-Temperature Treated Water (Grade 5)<br>→ 900 mB Ultraviolet Treated Electrically Neutral Water (Grade 6)<br>491,520 EU/t, 120 s |
| 3,-4 | {blue Residuel Decontaminant Degasser Purification Unit :uhv:} | *2,-4 | 1000 mB Ultraviolet Treated Electrically Neutral Water (Grade 6)<br>→ 900 mB Degassed Decontaminant-Free Water (Grade 7)<br>1,966,080 EU/t, 120 s |
| 1,-4 | {blue Absolute Baryonic Perfection Purification Unit :uev:} | *0,-4 0,-5 | Up Quark Releasing Catalyst<br>Down Quark Releasing Catalyst<br>Bottom Quark Releasing Catalyst<br>Top Quark Releasing Catalyst<br>Strange Quark Releasing Catalyst<br>Charm Quark Releasing Catalyst<br>1000 mB Degassed Decontaminant-Free Water (Grade 7)<br>→ 2 Unaligned Quark Releasing Catalyst<br>→ Unknown Particle<br>→ 900 mB Subatomically Perfect Water (Grade 8)<br>→ 500 mB Stabilised Baryonic Matter<br>7,864,320 EU/t, 120 s |
| 0,0 | {green :minecraft:water: Water} | *1,0 |  |
| 1,1 | {green Activated Carbon Filter Mesh} | 1,0 |  |
| 2,0 | Filtered Water (Grade 1) | *3,0 |  |
| 3,1 | {green Ozone} | 3,0 |  |
| 4,0 | Ozonated Water (Grade 2) | *5,0 |  |
| 5,1 | {green Polyaluminium Chloride} | 5,0 |  |
| 6,0 | Flocculated Water (Grade 3) | *6,-1 |  |
| 5,-1 | {green :gtceu:sodium_hydroxide_dust: Sodium Hydroxide Dust} | 6,-1 |  |
| 7,-1 | {green :gtceu:hydrochloric_acid: Hydrochloric Acid} | 6,-1 |  |
| 6,-2 | pH Neutralized Water (Grade 4) | *6,-3 |  |
| 5,-3 | {green :gtceu:helium_plasma: Helium Plasma} | 6,-3 |  |
| 7,-3 | {green Super Coolant} | 6,-3 |  |
| 6,-4 | Extreme-Temperature Treated Water (Grade 5) | *5,-4 |  |
| 5,-5 | {green Dilithium Lens} | ?5,-4 |  |
| 4,-4 | Ultraviolet Treated Electrically Neutral Water (Grade 6) | *3,-4 |  |
| 2.5,-3 | {green :gtceu:krypton: Krypton} | ?3,-4 |  |
| 3.5,-3 | {green Molten Superconductor Base UV} | ?3,-4 |  |
| 2.5,-5 | {green Molten Neutronium} | ?3,-4 |  |
| 3.5,-5 | {green Super Coolant} | ?3,-4 |  |
| 2,-4 | Degassed Decontaminant-Free Water (Grade 7) | *1,-4 |  |
| 1,-3 | {green Up Quark Releasing Catalyst} | ?1,-4 |  |
| 1,-5 | {green Molten Infinity} | 1,-4 |  |
| 0,-4 | {orange Subatomically Perfect Water (Grade 8)} |  |  |
| 0,-5 | {orange Stabilised Baryonic Matter} |  |  |

{grey From the} [flowcharts of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E6%A8%A1%E6%9D%BF:FlowChart){grey , December 2026, redrawn. Shared under} [CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}
