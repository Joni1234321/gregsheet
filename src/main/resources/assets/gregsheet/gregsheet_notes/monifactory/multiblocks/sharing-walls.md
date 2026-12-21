---
parent: monifactory/multiblocks
position: 1
---

# Sharing Walls

Two multiblocks side by side can share a wall, with the buses and hatches in it. If the wall holds a part that only one machine can own, the second one does not form.

| Can be shared | One machine only |
| --- | --- |
| Casings, coils, glass, frames | :gtceu:maintenance_hatch: Maintenance Hatch |
| Input and output buses | Parallel Control Hatch |
| Input and output hatches | Laser hatches |
| Energy and dynamo hatches | Rotor Holder |
| Muffler hatches | Data Access Hatch, optical and computation hatches |
| | Tank Valve, Coke Oven Hatch |
| | Sensor hatches, Sculk XP Draining Hatch |

- **Shared output bus:** both machines fill it, so one pipe empties both.
- **Shared input bus:** both machines take from it. Best when they run the same recipe.
- **Shared energy hatch:** both machines draw through it, so it needs the amps for both.
- **Shared muffler:** it still needs open air in front.

{grey Read from the code of GregTech 7.5.3 and MoniLabs 0.24.7. One quest says muffler hatches can't be shared; the code allows it.}
