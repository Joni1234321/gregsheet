# Our version of GregTech Calculator Board

A personal fork of Amvermain's Minecraft mod (MIT license, keep the author credit) used in the Monifactory modpack.
The author's untouched 2.4.4 is `author/main`.

## What this project is
A sandbox. The user forked the mod to rewrite it quickly for fun, not to ship it.
- Move fast. Make big changes in one go, and don't stop to ask after every small step.
- Don't ask the user to test each change in the game. They play and say what breaks; fixing it afterwards is fine.
- Keep tests few: only for numbers that are hard to check by eye (Balance math, GregTech overclock math, saving and loading). Don't add tests that just repeat the code.
- Less code is better. Remove checks for things that can't happen, layers with only one user, and copy-paste. A method whose body is one statement goes on one line.

## Branches
Like GitHub's "squash and merge, then delete branch", done locally because there is no GitHub repo of our own. Only `dev` and `stable` are permanent.
1. Never commit directly on `dev`. Start each change with `git switch -c <short-name> dev`, and commit there as often as you like.
2. When it is done and the tests pass, run `git rebase dev` if `dev` has moved. Then `git switch dev`, `git merge --squash <short-name>` and `git commit`: one commit per change, no merge commits.
3. Check that `git diff dev..<short-name> --` is empty (the dots and dashes matter, because there is also a `dev` folder), then delete the branch with `git branch -D <short-name>` (`-d` refuses after a squash).
- Other AI chats share the folder `gtcb`, so switching branches changes the files under them. Small changes take turns in `gtcb`; big ones get their own work folder.
  - **Small change** (a few files, quick): take the lock before `git switch -c`: `mkdir .git/folder-lock` (fails if another chat has it), then write your chat's name, branch and the time into `.git/folder-lock/owner.txt`. If `mkdir` fails, read `owner.txt` and wait, checking about once a minute; meanwhile don't switch branches, edit files or run gradle in `gtcb` (reading is fine). Release it as the very last step, with your branch deleted and `gtcb` clean on `dev`: `rm -r .git/folder-lock`.
  - **Big change** (many files, renames or long work): no lock while working. `git worktree add ../gtcb-work/<name> -b <name> dev` and work and test there (`JAVA_HOME` = the `.tools\jbrsdk-17*` folder in `gtcb`; `libs` is found in `gtcb` by itself). To finish, `git rebase dev` in the work folder, then take the lock and do steps 2 and 3 in `gtcb`. Then `git worktree remove ../gtcb-work/<name>`, delete the branch and release the lock.
  - Push to the game and install only from `gtcb` on `dev`, with the lock.
  - A lock over an hour old whose branch no longer exists is stale: ask the user before removing it. `git worktree list` shows the open work folders.
- Never delete a branch or work folder you did not make.
- `stable` is the last version the user confirmed in the game, and moves only when they say so.

## Working with the user
- They play Monifactory on this PC and test changes in the game. Keep answers short and in plain words, and use the button names shown in the game.
- Never touch the mods folder or push into the running game without telling them. A push saves their world first by itself (`ClientGuiScreen.beforeHotPush`), so there is no need to ask them to save.

## Where the code is
- All Java is in one folder, `src/main/java/com/gtceu/calcboard/`, in one package. Tests are in one folder too. The one exception is `mixin/`: Mixin needs its classes in a package of their own (`gtcalcboard.mixins.json`).
- The start of a file name says its area: `Core` (graph, rate math, undo, saving, catalogs; no screen code and no optional mod), `Client` (screen, drawing, pop-ups, search, tutorial, web board), `Compat` (one mod each, AE2 included; `...Gui` files are its screen parts), `Viewer` (the recipe viewers EMI and JEI), `CalcBoard` (mod start, events).
- Small classes sit inside a bigger file as nested classes: `CoreHistoryCommands.AddNodes` is in `CoreHistoryCommands.java`. Keep new code this way: add to the matching file, and start a new file only for a big new part.
- Keep these as their own top-level files, because they are found by name at run time: `Compat`, `ViewerEmiBridge`, `ViewerJeiBridge`, `ViewerEmiAdapter`, `ViewerJeiAdapter`, `ClientGuiScreen`, `ViewerEmiMenu`, the mixin classes, and the `@Mod`, EMI and JEI entry classes.
- Code that uses an optional mod (EMI, JEI, AE2, Create, Thermal...) stays in that mod's files, never mixed into `Api` or `Client` files.
- Look up another mod by name only through `CoreUtil.Reflect` (`cls`, `call`, `get`...): it remembers what it found and gives null on a miss, so no `try`/`catch` is needed.
- Imports use `import pkg.*;` when a file takes two or more classes from one package. If two packages share a class name, add the one explicit import that settles it.
- `dev/RENAMES.md` lists every old class name and where it went, for notes and author updates that use the old names.

## Commands (PowerShell, from this folder)
- Install (game closed): `powershell -ExecutionPolicy Bypass -File dev\install.ps1`
- Back to the author's mod: the same command with `-Original`
- Live update (game open, our version already installed): `powershell -ExecutionPolicy Bypass -File dev\push.ps1`. Covers code, button text and web pages, and installs itself when the game closes.
- Tests: set `JAVA_HOME` to the `.tools\jbrsdk-17*` folder, then `.\gradlew.bat test`

## Good to know
- Read `dev/LIVE_UPDATES.md` before pushing to the running game or installing. It covers what can change live, the special Java, and working alongside other AI chats.
- The game runs on the Java in `.tools`, so never move or delete that folder.
- The user's Windows writes decimals with a comma. Use `Locale.ROOT` when formatting numbers that get trimmed or read back.
- Do not use the Gradle daemon in the scripts. It keeps the output open and the script never finishes.
- `.tools` (JDK) and `libs` (mod jars copied from the Star Technology modpack, needed to compile) are git-ignored. A fresh clone needs both again.
- Button text is English only: `assets/gtcalcboard/lang/en_us.json`. A test fails if the code names a key that is missing there.
- The original mod and a backup of the user's boards are in `gtcalcboard-original` inside the Monifactory folder.

## What we changed
- Undoing a shared machine frame restores machine positions (`CoreHistoryCommands.LayoutSnapshot`, `CoreHistoryCommands.RestoreLayoutOnUndo`). The panel restacks machines while drawing, so the old layout has to be captured first.
- A module's slots are worked out from its page, with no pin cards: what the page needs from outside comes in, what is left over (not voided) goes out, the same lists as its Overview (`CoreSolverModules.syncModulePortsFromSubGraph`). Slots update when you leave the page, and parent wires stay on the slot with their item. Old saves drop their pins on load and get worked-out slots (`CoreStoragePages.upgradePinModules`).
- Right-clicking a slot opens a menu instead of hiding the slot.
- Dropping a wire on empty board opens recipe search, and the pick comes in wired; Ctrl on release gives the old popup (`ClientGuiWires.Single`). The slot menu starts with **Find What Makes This** / **Find What Uses This**.
- The summary panel is called **Overview**: Inputs, Outputs, Used inside, Voided and Machines, each folding on click (`ClientGuiSummary`). Used inside is the smaller of made and used (`CoreSolverSummary.Balance.usedInside`). A **Problems** section shows on top when a machine can't run or an input gets less than it needs. Hovering a row lights up its machines on the board (`highlightIds`), a click moves the view to them (`ClientGuiActions.showNodes`), right-click opens Batch Run, and a click on a **Machines** row selects all of that type. It is the first tab of the left dock (next bullet).
- The left edge is one dock (`ClientGuiDock`) under the top bar with three tabs: **Overview** (`ClientGuiSummary`), **Pages** (`ClientGuiPages.Browser`: a tree like VS Code's file list, sorted by name: one-line rows with indent lines, module pages listed under the page they are in (with a fold arrow; never tabs, so closing a tab never lands in a module), New Page / New Folder / Collapse All Folders as small icons beside the search box, renaming in the row, drag and drop, right-click menus, and arrows, Enter, F2 and Delete after a click in it) and **Favorites** (`ClientGuiWidgets.FavoritesDock`, EMI only, `ViewerEmiFavorites`; its recipe flyout opens right of the dock). Clicking the open tab folds the dock to a thin strip; Tab switches to Pages and back. The board, the hotkey panel and the selection bar start right of it (`getCanvasLeft`). The open tab and folded state are saved (`dockTab`, `summaryOverlayCollapsed`). The old icon strip is gone: Saved Blueprints, Parts List, All-Page Totals and Board Settings are in **More**.
- **Arrange** (empty-board right-click menu and top bar) lays the page out left to right along its wires, lining cards up by their top edge, then fits the view (`CoreLayout`). Normal Boxes are arranged inside and refitted; shared, folded and compound Boxes move as one piece; notes follow the nearest card. One undo step (`CoreHistoryCommands.ArrangeBoard`).
- The top bar is Search, Arrange, Balance, Fit View, a rate dropdown showing the unit in use (/s ▼, listing /t /s /min /h /d 1x) and one **More** menu that opens on click and scrolls (`ClientGuiToolbar`). On a narrow window Fit View moves into More.
- **Swap Ore...** in that menu moves a whole ore line to another ore (`CoreSolverOres`). Ores are recognised by item name (`CoreSolverOres.Items`), because GregTech is not on the compile path.
- Plainer English button names, and no Copy button on the selection bar. Words used on screen: Balance (auto ratio), Box (frame), Slot (port), Details (inspector), All-Page Totals (global balance), parts list (BOM).
- Alt+R and the Balance menu items follow the Default Ratio Mode setting (`performDefaultAutoRatio`). The no-argument `performAutoRatio` reads held keys, so Alt would force the exact mode.
- The board looks like GTNH Planner, in game and on the web, with one palette (`ClientGui.Theme`, the same colours as `web/style.css`). Machine cards are compact and 120 wide (`ClientGuiLayout.computeStandardLayout`, height from `CoreModelNode.getAutoCardHeight`): tier and name on top, slots down the edges, the machine and a big count in the middle, and amber/blue rate tags beside unwired slots. Wires are grey (items) or blue (fluids), shade to red when short, and show their rate when zoomed in. **Straight Wires** (Board Settings, Screen tab; web board too) draws them as straight lines by putting the curve's control points on its ends (`ClientRender.Connections.computeControlPoints`). The Slim Cards and wire colour settings were removed.
- Tier labels look like the GTNH wiki's (`ClientGui.TierLabel`: drawn once per tier with Java 2D, shown as plain coloured blocks) everywhere a tier is shown on its own: cards, page tabs and rows, tier choice grids, the machine picker, shared machine boxes, and the web board. Not drawn as text or a texture: the Dark Mode Everywhere mod in Monifactory turns dark text light and recolours textures.
- The board's UI size setting on Auto follows the game's GUI scale (it used to draw one step smaller on big screens). Ctrl+W closes the page tab in use. Page tabs are all one width (`ClientGuiPages.Tabs.TAB_W`): tier on the left, name cut with ".." (full name on hover), x on the right.
- Clicking a machine selects it and opens the Details panel, which has its tier, overclock and other settings. Click the machine icon to pick another machine (the author's picker, multiblocks included). Scroll on the count to change it.
- Small card buttons show only while the card is hovered.
- Anything clickable lights up on hover with a lighter fill and outline (`ClientGui.Theme.hoverBox`; pop-ups get it from the dialog kit). New buttons should too.
- Settings, hotkeys and the page list each have one place (More, More / H, the Pages tab). Max Flow, Web Dashboard and AE2 Link were kept: the user has not decided yet whether to hide them. The author's Report Bug and Discord links are gone from **More**, and menu items and button names have no symbols in front (warning marks stay).
- The hotkey list starts hidden every time; **H** shows it. An empty page shows three start rows in the middle: Search recipes, Import Blueprint, Tutorial (`ClientRender.Hud.renderEmptyStart`).
- The manual and tutorial text describe today's screen. When a button moves or is renamed, update `guide.*` and `tutorial.*` in the lang file too.
- The Web Dashboard can edit: move, wire, unwire, delete, machine count, undo and redo (`ClientWeb.Edits`, `web/js/edit.js`), and add machines from a recipe search, wired when a wire is dropped on empty board (`/api/recipes`, `web/js/search.js`). Only this PC can reach it, and edits need a key from `/api/session`. `dev/WEB_EDITOR_PLAN.md` has what is next. Try web page changes with `node dev/web-preview.mjs --sample`, which reloads on save.
- The Web Dashboard looks like GTNH Planner: graphite colours, page tab, a folding **Overview** panel on the left (from `overview` in `ClientWebJson`), floating Arrange / Fit buttons and a rate-unit dropdown, and compact 120px cards (`ClientWebJson.cardSize`, `CARD` in `web/js/view.js`) with slot icons on the edges and amber/blue rate tags on unwired slots. Details are in the hover tooltip.
- Recipe search uses the board colours (`ClientGui.Theme`), and so does its preview card. A result row shows every input (fluids and circuits too), and under the name its time and power (`ClientSearchDialog.rowInfo`); the recipe type shows there only on the All tab. The title reads "Uses X" or "Makes X". The row is the button (no Add button): a click or Enter adds it, or switches it in Switch Recipe; Up/Down move the lit row; a right-click or the star makes it a favourite. A hint line at the bottom says so.
- On the board: a wire shows its priority badge only where one output feeds several wires; a card name that does not fit loses its "(recipe)" part; a voided output has a purple "Voided" tag; picking a rate unit that makes most numbers tiny shows a hint with a better one (`ClientGuiToolbar.hintIfTiny`).
- Recipe search has machine tabs under the search box (All, then one per recipe type with its count; `ClientSearch.Query.Results`). The Prefix Guide side panel is gone: the **Help** tooltip lists the prefixes. GregTech info pages (`*_diagram`, `multiblock_info`) count as unsupported, so they are hidden by default, and vanilla crafting and furnace recipes sort after machine recipes.
- The world is not drawn while the board is open, since the board covers it (`mixin.MixinGameRenderer`). Changing mixins needs a game restart, not a live push. The Render Profiler (debug setting) shows **Rest of Game** and **Slowest Frame (1 s)**, so drops from the world or the modpack show up next to the board's own time.
- All-Page Totals and the Parts List are one pop-up, **All Pages** (`ClientDialogAllPages`), with the tabs Totals (B) and Parts (M) and one column of pages to tick. Until a page is ticked, Totals counts every page and Parts the open one; after that both tabs use the ticked pages until the game closes.
- **Blueprints** (`ClientDialogBlueprints`) is one pop-up with the tabs Files, Import and Export, for one page or a whole folder. In Files a click imports and a right-click copies or deletes.
- Pop-ups and the Details panel are drawn with one kit, `ClientDialog.Kit`: a button, tab, checkbox or row is drawn and given its click action in one call, in the `ClientGui.Theme` colours, and `Kit.click` runs it. A centred pop-up extends `ClientDialog.Popup`, which also does the keys (Esc closes, Enter runs `enter()`), text boxes (`Kit.input`), tooltips (`Kit.tooltip`), the hint line and a right-click menu (`openMenu`). Lists use `Kit.list` with a `ClientDialog.Scroll`: striped rows, wheel and a draggable bar. The row is the button, and the hint line says what right-click does. Ask before deleting with `dialogManager.openConfirm`. Button names have no symbol in front, and code uses no `§` colours. Do not hand-draw buttons or repeat their positions in `mouseClicked`. Recipe search (`ClientSearchDialog`) uses the kit too, without `Popup`, because of its preview card and filter pop-up.
- The selection bar, hidden slots, hotkeys, status bar, tips, right-click menus and the All-Page Totals breakdown use the same kit. Tooltips are drawn by `ClientRenderTooltips.Board` (first line bright, the rest grey); build their lines with `ClientRenderTooltips.Tip`, not `§` codes, and give a line a colour only when it means something. Short messages go through `ClientGuiWidgets.Notice`: `show`, or `problem` for red with a warning mark.
- Removed: team sharing, the update checker, and Greate and TerraFirmaGreg support. `dev/SIMPLIFY.md` lists what is left to clean up and what must stay.
