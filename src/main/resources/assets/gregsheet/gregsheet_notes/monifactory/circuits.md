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
| SoC from |  |  | :ev: :iv: | :luv: | :zpm: | :uv: | :uhv: |  |  |

- {orange Orange} is the one to automate.
- **SoC from:** the cheaper System on Chip recipe. On Micro, :ev: is for Microchips and :iv: for Processors.
- The normal :gtceu:hv_assembler: :hv: Assembler makes SMD parts. The :hv: Circuit Assembler only adds the Micro Mainframe.
- A :gtceu:mv_atomic_reconstructor: Atomic Reconstructor turns any circuit into the Universal Circuit of its tier.
