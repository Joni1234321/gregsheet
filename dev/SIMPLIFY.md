# Simplifying the code: what is done and what is left

For the next person or AI chat that continues this cleanup. Started 2026-12-19.

We are going our own way from the author's version, so later author updates are copied over by hand. The mod must keep working in both Monifactory and Star Technology.

## Done

| Change | What went |
|---|---|
| Update checker, Greate, TerraFirmaGreg | `client/update`, `compat/greate`, `compat/tfg`, `compat/extension` |
| Team sharing | `client/team`, `server`, `network`, `api/team`, the team dialogs, and the team half of every screen |
| Step 4: long functions | The parts list builder (`CompatGregtechParts.resolveMachineParts`), the EMI recipe converter and the badge setup (`CompatGregtech.Badges.registerAll`) are now short named steps. |
| Step 3 leftovers | 165 functions and values nothing used, 121 unused button texts in each language, and 15 helper functions that were copied word for word between files |
| Tests | Two cuts. Left: two or three tests per kind of Balance and overclock math, saving, and the lang check: 71 tests in 19 files, about 3,300 lines (was 195 tests and about 7,500 lines; before that about 51,000 lines) |
| One folder | About 100 folders and 564 files became one folder of 136 files (`dev/RENAMES.md` has the old names). Also removed: the copy of every undo command inside `BoardCommand`, the `MachineAddon.Category` copy of `AddonCategory`, and the two old `compat/IModAdapter` and `compat/ModAdapterRegistry` aliases |
| English only | The Korean, Russian and Chinese text files, 15 unused English keys, and the test that kept the four files in step |
| Author's documents | `docs/` (manual, design notes, old changelogs), the changelogs, the Korean README, the CurseForge and Modrinth pages and the GitHub issue templates. The README is now short and keeps the credit; the originals are in `author/main` |

| Pop-up kit | Hand-drawn buttons, tabs, rows and the second copy of every click position in all `ClientDialog*` files, `ClientTutorialUi` and recipe search (`ClientSearchDialog`) |

| Fewer files, star imports | 18 small files folded into their neighbours (133 files to 116, new names in `dev/RENAMES.md`), and `import pkg.*;` wherever a file took two or more classes from one package. Code lines after this: 63890 |

| One lookup helper | Classes, methods and fields of GregTech and other optional mods are looked up by name through `CoreUtil.Reflect`; the per-file copies of that code are gone. Code lines after this: 62872 |

| Second card row, machine screens | The last leftovers of the old second card row, `CompatGregtechGuiHeader`, the booster colours, and the second copy of every click position in the machine settings. A `CompatGui.Handler` now has one method, `drawHeader`, which draws its controls with their click actions; sideways rows of choices are `ClientDialogMachine.ChipRow` |

| Null checks that cannot fire | In the `CoreModel*`, `CoreCatalog*`, `CompatStarTech` and main `CompatGregtech*` files. Not worth doing for the rest: it removed about 400 lines for a lot of work. Code lines after this: 59999 |

| Recipe search on the kit, one-line methods | Recipe search draws and clicks through `ClientDialog.Kit`; the board shortcuts are one `switch`; 1,125 methods whose body is one statement are written on one line (`T name() { return x; }`). Plain data classes were already records. Code lines after this: 56494 |

| Seven more small files folded in | 113 files to 106: `CoreSolverBatch`, `CompatCreateGui`, `CompatDiesel`, both recipe-viewer converters and `CoreCatalogCrawler` are nested classes now, and `CoreHistoryCommands` is part of `CoreHistory` (new names in `dev/RENAMES.md`). `Viewer` stays: its only possible home is an EMI file. |

| Rate math rewritten | 11 `CoreSolver*` files (5,451 lines) became 4 (1,539). One flow model instead of five ways of working out a wire's flow, and one Balance instead of a linear solver plus fallback passes. On the 136 recorded boards Balance leaves 144 machines short instead of 172, and no board got worse. Code lines after this: 44309 |

| Packed formatting | Blocks with one statement on one line with their braces, `@Override` on the method's line, and wrapped statements joined when the whole statement fits in 150 characters (script, no code changed). Code lines after this: 52593 |

| Tighter formatting | No blank lines in Java files, short comments on one line, and the packing re-run at 200 characters wide. Code lines after this: 48240 |

| One word per thing, named numbers, shorter comments | Code names use the screen words (Box, Junction, Balance, Details section; `Port` stays), see `dev/RENAMES.md` and `dev/rename-words.mjs`. Near-zero checks use `CoreUtil.Numbers.EPS`, tick conversions `TICKS_PER_SECOND`, fractional counts `round4`. The 140 comments over 120 characters were cut to one short line. No number changed: the snapshot tests pass unchanged |

| Shared small helpers, fewer safety nets | `CoreUtil.id("mod:name")` for `ResourceLocation.tryParse` (334 places), `or(a, b)` for `a != null ? a : b` (89), `has(text, "a", "b")` for chains of `contains` (66), and `var` for about 655 locals with long generic types. 67 of 327 try/catch blocks went: the ones around our own code or plain Minecraft calls. The rest call other mods, read files, parse saved text or run on threads, and stay. 29 `tag.contains` guards went where a missing key already loads as the same default; the others protect a non-zero default or pick between save formats. 9 methods that only passed a call along were folded into their callers. Not done: storing a machine kind on the card (what a card is changes with its rotor, energy mode and tier, so it would go stale), and moving the `§` colours in the `Compat` and `Core` tooltips to `Tip` (it makes those lines longer). Code lines after this: 42883 |

| One copy of each repeated method, more short helpers | `CoreUtil` gained `lower` (194 places), `fmt` (182), `blank` (157), `clamp` (83), `text` (the one translate helper; 84 long forms and 6 private copies went), `item`/`fluid`/`block`/`keyOf` (119), `readEnum`, `listTag`, `hasWord` and `addUnique`. One copy now instead of several: UI sounds (11 private methods and 19 long calls became `playSound` / `clickSound` in `ClientGui.Safety`), `grow` (3), `readEnum` (2), the list-saving helper (3), the prefixed `tr` (3), point-in-box (3), same-stack check (2), `usePreferredMultiblockIcon` (2), `countOf` (2, now `node.countOf(addon)`). Each file has one `CoreUtil.*` import, and 75 unused imports went. Left alone: adapter methods that are the same in two mod files (`CompatSteam` and `CompatThermal`) but differ from the default, and the add-on `copy()` in `CompatCreate` and `CompatNewAge`. Code lines after this: about 45,300 with comments |

| Scrolling on the kit, flags into one state | The machine picker, Swap Ore, the recipe filter, the hotkey list, the per-page breakdown, the junction rows, the MCF slots and both recipe override lists use `Kit.list`; the Overview, the guide and both parts of the Pages tab use `Kit.area`, which scrolls content of any height. Five hand-drawn scroll bars and the "3/9" counters went, and every bar can be dragged. The guide's scrolling no longer stops at 300 pixels. The Overview keeps one `hover` value instead of 14 fields; the add-on scan is `Catalog.Scan`; the multiblock and shape scans share `CoreUtil.Once` (`Load`); `EnergyHatch` has `Kind` and `Direction` (saved as the same true / false tags; the unused `IsDualLowerTier` went); panning and the marquee are read from the input state; Boxes and notes share one carry (`ClientGuiCanvas.Carrying`); `CoreUtil.stackOf` turns an id into a stack |

| Nulls in `compat` | `?` on about 550 parameters nothing passes null to (node, addon, stack, most tiers and ids), the checks for it, and 109 of the 128 lines with `!!`. The compiler found each caller that does pass null; those keep their `?` |

| Fewer layers, shorter names (2026-12-22) | About 1,280 lines. Hooks nobody listened to (our own Forge events, adapter extensions, page and folder listeners); one base class for machines and modules; saved fields named once (`fields`); one way to finish an edit (`screen.edit`, `ModifyProperty` for any setting); in-game checks as one small class; and `dev/short-names.mjs` (`ON`, `Stack`, `Page`, `attempt { }`, `notice(...)`, wrapped lines joined at 160 characters). Left alone on purpose: undo by saving the whole board (a module card would come back with old slots after its page changed), and automatic layout for pop-ups (their positions are tuned by hand) |

| Greg Pictures scripts (2026-12-28) | `pack()` was one function of 589 lines with about 35 themes in it. Each theme now has its own file with a `place(p)`, the steps they shared are the class `Pack` in `files.py`, and drawings nothing used are gone. No picture changed: all 9,285 files of the pack are the same to the last byte. What was in `CLAUDE.md` about the pack is in `dev/features/pack.md` |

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
- the parts list and hotkeys
- the Web Dashboard, if it is used
- Star Technology (this mod is not installed there yet)

## Left to do

### Pop-ups: done, not tried in the game yet
Every pop-up, recipe search and the Details panel are drawn with `ClientDialog.Kit` (and `ClientDialog.Popup` for centred ones). Mod code is at about 64,000 code lines (no blank lines or comments), from 67,550 before the rewrite.
The kit has one scrolling list (`Kit.list`), used by every pop-up in `ClientDialogTools`, `ClientDialogAllPages` and `ClientDialogPages`. `Kit.area` scrolls content of any height (Overview, guide, Pages tab). Only the add-on tray and catalog grid in `ClientDialogAddons` still scroll by themselves.
All-Page Totals and the Parts List became one pop-up; blueprints were removed.
The board's plain-key shortcuts in `ClientGuiHotkeys.handleKeyPressed` are one `switch`.
The `ClientWeb*` files and `assets/gregsheet/web` belong to the browser board work.

### Step 3: what is left
- Nothing big. `Integration.Vanilla` no longer exists, and module pins are gone.
- **What could still be merged** (looked at 2026-12-21, every function compared with every other: copy-paste is nearly gone, so the old guess of 3,000 to 5,000 lines is off; about 1,000 is realistic):
  - (Done, about 460 lines) GregTech files: machines, coils and hatches are asked directly (`CompatGregtechReflection.machines`, `CoilBlock`, `PartAbility`). By name only where Monifactory's and Star Technology's versions differ (`getRecipeModifier`) or only Star Technology has it. GregTech 7 does not tell a machine's class, so everything that guessed by it was dead and is gone, and so are the hand-written hatch lists. To compare before and after such a change: `dev\check.ps1 gregtech`.
  - (Done, about 270 lines) Unused code, the page settings side panel, 6 settings nothing read, 18 button texts; one off-screen drawing (`ClientGui.OffScreen`); settings are read from `CoreStorage.settings`; Auto-Connect's pop-up uses the same matching as Auto-Connect itself (`AutoConnectGraphIndex`). `KINETIC_RPM`, `TURBINE_ROTOR_*` and the like look unused but keep those values when a board loads.
  - EMI and JEI recipe converters (`ViewerEmi.Converter`, `ViewerJei.Converter`), 60 to 80 lines: machine choice, icon and fusion steps.
  - Looked at and left: `CompatSteam` as a subclass of `CompatThermal` (they differ on purpose in five places), and the input / output pairs that look alike but follow different rules.
  - Not to remove: Create, New Age, Diesel Generators and Star Technology support (about 1,600 lines). Monifactory has none of those mods, but the user will play Star Technology (2026-12-21).
- The JEI `getSlotName` and EMI `getWidgets` were kept on purpose: other mods may call them. Our own events went: since the rename to `com.gregsheet` nothing outside knows them.

### Pieces that still look alike (looked for on 2026-12-28)
Written down on a PC that cannot compile the mod; each needs a look before it is merged. Near-copies are few, so expect order more than fewer lines.
- `ClientSearchDialog`: `renderMachineRow`, `renderModuleRow`, `renderProductRow` and `renderFamilyRow` start with the same click and hover lines. The comment about a recipe that repeats per material stands above `renderProductRow`, but belongs to `renderFamilyRow`.
- `ClientDialogEdit`: the Set and Balance buttons of `TargetRate` and `InsideCount`.
- `ClientDialogJunction`: `downstreamDemand` and the function after it, which does the same for the producers.
- `ClientRenderCard`: `inputView` and `outputView`, and `renderTile` and `renderSupplyTile`.
- `ClientRender`: the ends of `computeItem` and `computeFluid`.
- `ClientTutorial`: the `setup...` functions of the steps, and the text of its two pop-ups.
- `CompatGregtechPower.buildEnergyTooltip`: the lines for a turbine and for an engine.
- Files over the limit of about 1,200 lines: `ClientCheck` (2,352, with checks of up to 198 lines), `ClientRenderTooltips` (1,617), `ClientSearchDialog` (1,363) and `ClientRender` (1,291).
- Left on purpose: `copy()` in `CompatCreate` and `CompatNewAge`.

### Kotlin tightening: what is left (2026-12-21)
`core` and the nulls in `compat` are done. Left, in this order:
- (Done) One-of-a-kind classes are `object`s: `CoreStorage`, `CoreCatalogAddon.Catalog`, `CoreCatalogCapabilities`, `CoreModelTypes.Presets`, `ClientSearchFilter.Config`. `getInstance()` is left only on the two viewer bridges, which are found by name.
- (Done) `if (x) ON else OFF` is `toggle(x)`, and "is it a fluid" is passed as `StackType`.
- (Done) `getX()` without arguments and `setX(v)` are properties. Left as functions: `isX()` / `hasX()` (questions), what Minecraft, EMI, JEI and Forge call, and `ThreadingConfig` (its setters check each other).
- (Done) The same for our own types (node, graph, page, box, stack, tier...) in `core`, `client` and `viewer`. `ResourceLocation?` and `String?` were not gone through in `core` and `client`.

## Traps

- **Keep JEI support.** It looks unused because EMI handles recipes, but Too Many Recipe Viewers switches it on in Monifactory, and `CoreCatalogCapabilities` uses it to learn which machines run which recipes.
- **Keep the booster controls** (`CoreMods.Boosters`). They look like TerraFirmaGreg leftovers, but Star Technology turbines use them.
- Do not run the tests in parallel groups. Some share leftover state and fail at random. One normal run takes about 20 seconds.
- The rate math was rewritten (see the table). A change to it must keep `SolverSnapshotTest` and `BalanceQualityTest` passing, or re-record the snapshot on purpose.

## Enums instead of booleans

The rule is in `CLAUDE.md`. Done 2026-12-20: fields, parameters and record parts. Left:
- `isSteam` and `isMb` parameters are still a `Toggle`; `SteamMode` or `Build` would say more.
- `ViewerJei.CollectedSlot.setFluidRenderer` keeps its boolean: JEI's interface asks for it.
