# Simplifying the code: what is done and what is left

For the next person or AI chat that continues this cleanup. Started 2026-12-19.

We are going our own way from the author's version, so later author updates are copied over by hand. The mod must keep working in both Monifactory and Star Technology.

## Done

| Change | What went |
|---|---|
| Update checker, Greate, TerraFirmaGreg | `client/update`, `compat/greate`, `compat/tfg`, `compat/extension` |
| Team sharing | `client/team`, `server`, `network`, `api/team`, the team dialogs, and the team half of every screen |

Mod code went from 143,527 to 132,942 lines. Tests went from 55,338 to 52,363. Personal boards are stored as before.

Things that look or act differently on purpose:
- The Personal/Team row at the top is gone, so the tabs and toolbar sit higher.
- Settings has a **Web Dashboard** tab where **Updates** was.
- The parts list shows pages without the Personal/Team headings.
- The guide lost its team chapter, and later chapters moved up one number.
- Heated Diesel Generators recipes (Star Technology) no longer show a Greate "stress tier".

## Not checked yet

Nothing here has been tried in the game. Before moving `stable`, check:
- old boards open with the same numbers
- page tabs, the page browser, and linking a source from another page
- adding a recipe from EMI, and machine settings
- the parts list, importing and exporting a blueprint, and hotkeys
- the Web Dashboard, if it is used
- Star Technology (this mod is not installed there yet)

## Left to do

### Step 3: leftovers and copy-paste
- A name search on the old code found 173 functions that nothing calls. Search again, since some are gone. Check each for use by reflection, Minecraft/Forge or tests before deleting.
- About 180 lang entries looked unused. Some names are built while the game runs, so delete only proven ones.
- Every pop-up draws its own dimmed background, title bar and close button. Add one `DialogFrame` helper. Start with `ImportBlueprintDialog` and `ExportBlueprintDialog`.
- Biggest copy-paste pairs: `SysteamsModAdapter`/`ThermalModAdapter`, `EnergyHatchHelper`/`ParallelHelper`, `BoundaryPinNodeRole`/`JunctionNodeRole`, `CrossPageSourceSearchDialog`/`QuickPageSwitcherDialog`.

### Step 4: split the longest functions
Move code into smaller named functions, one change per function, with no change in behaviour:
1. `GTCEuBOMHelper.resolveMachineParts` (424 lines)
2. `EmiRecipeConverter.convert` (about 270)
3. `MultiblockBOMDialog.mouseClicked` (about 230) and `render`
4. `BoardHotkeyHandler.handleKeyPressed` (about 230)
5. `MachineSelectorDialog.render` (about 225)
6. `GTBadgeProvider.registerAll` (about 225)
7. `MachineConfigDialog.render` (about 215) and `mouseClickedInternal`

For 1 and 2, first add tests that record today's results where the existing ones do not. Stop after this list: splitting every long function adds risk for little gain.

## Traps

- **Keep JEI support.** It looks unused because EMI handles recipes, but Too Many Recipe Viewers switches it on in Monifactory, and `CategoryCapabilityMatrix` uses it to learn which machines run which recipes.
- **Keep the booster controls** (`IBoosterProvider`). They look like TerraFirmaGreg leftovers, but Star Technology turbines use them.
- Do not run the tests in parallel groups. Some share leftover state and fail at random. One normal run takes about 20 seconds.
- Leave `api/solver`, the rate calculations, alone.
- The author's docs in `docs/` and the changelogs still describe the removed features.
