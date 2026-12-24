---
parent: monifactory
position: 3
---

# Circuits

chart:
|  | Electronic | Integrated | Micro | Nano | Quantum | Crystal | Wetware | Optical | Extradimensional |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Assembler | :lv: | :lv: | :mv: | :ev: | :iv: | :luv: | :zpm: | :uv: | Assembly Line |
| Board | :gtceu:resin_printed_circuit_board: :gtceu:phenolic_printed_circuit_board: Resin, Phenolic | :gtceu:resin_printed_circuit_board: :gtceu:phenolic_printed_circuit_board: Resin, Phenolic | :gtceu:plastic_printed_circuit_board: Plastic | :gtceu:epoxy_printed_circuit_board: Epoxy | :gtceu:fiber_reinforced_printed_circuit_board: Fiber | :gtceu:multilayer_fiber_reinforced_printed_circuit_board: Multi-layer | :gtceu:wetware_printed_circuit_board: Wetware | :kubejs:optical_processing_unit: Optical Unit | :kubejs:null_infused_printed_circuit_board: Null Infused |
| :lv: | :gtceu:basic_electronic_circuit: Basic | :gtceu:basic_integrated_circuit: Basic | {orange :gtceu:microchip_processor: Microchip} |  |  |  |  |  |  |
| :mv: | :gtceu:good_electronic_circuit: Good | :gtceu:good_integrated_circuit: Good | {orange :gtceu:micro_processor: Processor} |  |  |  |  |  |  |
| :hv: |  | :gtceu:advanced_integrated_circuit: Advanced | :gtceu:micro_processor_assembly: Assembly | {orange :gtceu:nano_processor: Processor} |  |  |  |  |  |
| :ev: |  |  | :gtceu:micro_processor_computer: Supercomputer | :gtceu:nano_processor_assembly: Assembly | {orange :gtceu:quantum_processor: Processor} |  |  |  |  |
| :iv: |  |  | :gtceu:micro_processor_mainframe: Mainframe | :gtceu:nano_processor_computer: Supercomputer | :gtceu:quantum_processor_assembly: Assembly | {orange :gtceu:crystal_processor: Processor} |  |  |  |
| :luv: |  |  |  | :gtceu:nano_processor_mainframe: Mainframe | :gtceu:quantum_processor_computer: Supercomputer | :gtceu:crystal_processor_assembly: Assembly | {orange :gtceu:wetware_processor: Processor} |  |  |
| :zpm: |  |  |  |  | :gtceu:quantum_processor_mainframe: Mainframe | :gtceu:crystal_processor_computer: Supercomputer | :gtceu:wetware_processor_assembly: Assembly | {orange :kubejs:optical_processor: Processor} |  |
| :uv: |  |  |  |  |  | :gtceu:crystal_processor_mainframe: Mainframe | :gtceu:wetware_processor_computer: Supercomputer | :kubejs:optical_processor_assembly: Assembly | {orange :kubejs:extradimensional_processor: Processor} |
| :uhv: |  |  |  |  |  |  | :gtceu:wetware_processor_mainframe: Mainframe | :kubejs:optical_processor_computer: Supercomputer | {orange :kubejs:extradimensional_processor_assembly: Assembly} |
| :uev: |  |  |  |  |  |  |  | :kubejs:optical_processor_mainframe: Mainframe | {orange :kubejs:extradimensional_processor_computer: Supercomputer} |
| :uiv: |  |  |  |  |  |  |  |  | {orange :kubejs:extradimensional_processor_mainframe: Mainframe} |
| Small parts | SMD or plain | SMD or plain | SMD or plain | SMD | SMD | Advanced SMD | Advanced SMD | Advanced SMD | Complex SMD |
| Solder | Tin | Tin | Tin | Soldering Alloy | Advanced | Advanced | Advanced | Living | Living |
| SoC from |  |  | :ev: :iv: | :luv: | :zpm: | :uv: | :uhv: |  |  |

- {orange Orange} is the one to automate.
- **Solder:** the least that works, but the Micro Mainframe already takes Soldering Alloy. Each better one takes half as much.
- **SoC from:** the cheaper System on Chip recipe. On Micro, :ev: is for Microchips and :iv: for Processors.
- The :hv: Circuit Assembler only adds the Micro Mainframe.
- A :gtceu:mv_atomic_reconstructor: Atomic Reconstructor turns any circuit into the Universal Circuit of its tier.

## Parts by Tier

chart:
|  | Chips | Small parts | Wafer |
| --- | --- | --- | --- |
| :lv: | :gtceu:vacuum_tube: Vacuum Tube | :gtceu:resistor: :gtceu:diode: Resistor, Diode |  |
| :mv: | :gtceu:ilc_chip: :gtceu:ram_chip: :gtceu:cpu_chip: :gtceu:ulpic_chip: :gtceu:simple_soc: :gtceu:nand_chip: IC, RAM, CPU, ULPIC, Simple SoC, NAND | :gtceu:transistor: :gtceu:capacitor: :gtceu:inductor: Transistor, Capacitor, Inductor | :gtceu:silicon_wafer: Silicon |
| :hv: | :gtceu:nand_memory_chip: :gtceu:nor_memory_chip: :gtceu:soc: :gtceu:lpic_chip: NAND Memory, NOR Memory, SoC, LPIC | :gtceu:smd_resistor: :gtceu:smd_diode: :gtceu:smd_transistor: :gtceu:smd_capacitor: :gtceu:smd_inductor: All SMD | :gtceu:phosphorus_wafer: Phosphorus |
| :ev: | :gtceu:nano_cpu_chip: :gtceu:qbit_cpu_chip: :gtceu:mpic_chip: Nano CPU, Qubit CPU, MPIC |  |  |
| :iv: | :gtceu:advanced_soc: :gtceu:hpic_chip: ASoC, HPIC | :gtceu:advanced_smd_resistor: :gtceu:advanced_smd_diode: :gtceu:advanced_smd_transistor: :gtceu:advanced_smd_capacitor: :gtceu:advanced_smd_inductor: All Advanced SMD | :gtceu:naquadah_wafer: Naquadah |
| :luv: | :gtceu:crystal_cpu: :gtceu:uhpic_chip: Crystal CPU, UHPIC |  |  |
| :zpm: | :gtceu:highly_advanced_soc: :gtceu:crystal_soc: :kubejs:uxpic_chip: HASoC, Crystal SoC, UXPIC |  | :gtceu:neutronium_wafer: Neutronium |
| :uv: | :kubejs:photonic_soc_active: :kubejs:hyperdynamic_ram_chip: :kubejs:multidimensional_cpu_chip: Photonic SoC, Hyperdynamic RAM, Multidimensional CPU | :kubejs:complex_smd_resistor: :kubejs:complex_smd_diode: :kubejs:complex_smd_transistor: :kubejs:complex_smd_capacitor: :kubejs:complex_smd_inductor: All Complex SMD | :kubejs:null_wafer: Null |

- A :gtceu:cleanroom: Cleanroom is needed for chips from :hv: on, every wafer but Silicon, all SoC recipes, and Circuit Assemblers from the Micro Supercomputer on.
- A NAND Chip counts as a :ulv: circuit. One Simple SoC makes 4 on a Phenolic board, 6 on a Plastic one.
- Fine Annealed Copper Wire doubles Resistors, Diodes and Inductors. Tantalum doubles every SMD part but the Diode.

## Wafers per Engraving

chart:
|  | :gtceu:silicon_wafer: Silicon | :gtceu:phosphorus_wafer: Phosphorus | :gtceu:naquadah_wafer: Naquadah | :gtceu:neutronium_wafer: Neutronium | :kubejs:null_wafer: Null |
| --- | --- | --- | --- | --- | --- |
| Laser Engraver | :mv: | :hv: | :ev: | :iv: | :luv: |
| IC, RAM, CPU, ULPIC, LPIC, Simple SoC | 1 | 4 | 8 | 16 | 32 |
| NAND Memory, NOR Memory, SoC, MPIC |  | 1 | 4 | 8 | 16 |
| ASoC |  |  | 1 | 2 | 8 |
| HASoC |  |  |  | 1 | 4 |

Naquadah Ingots need an :iv: blast furnace and Neutronium :zpm: fusion, so those two wafers come later than their engraver.
