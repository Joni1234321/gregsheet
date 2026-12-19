# Plan: edit the board in a browser

For any AI picking this up. The user approved this plan on 2026-12-19.

**Status (2026-12-19):** steps 1 to 3 are done and in `dev`, tested with the sample board but **not yet in the game**. Next: try it in the game with the user, then step 4 (adding recipes).
Read `CLAUDE.md` first (branch rules, how to work with the user), then `dev/LIVE_UPDATES.md` before any push or install.

## Goal

The user wants the fastest way to keep changing the calculator. They chose a browser board **with the game open**:

- The browser draws the board and sends edits.
- The game keeps the recipes, maths, undo and saving.
- The in-game board keeps working.

Not chosen: a fully separate web app. It would need 126,686 recipes exported and the machine maths rebuilt, then kept matching the modpack.

The mod already has a view-only web dashboard (`/gtcalcboard web`, port 8080, switched on in the user's config). This plan adds editing to it.

## When to start

The code is being simplified alongside this, as described in `dev/SIMPLIFY.md`. Steps 1 and 2 of that are in `dev`, so the web code no longer uses team sharing.

**Start as soon as the clean-up branch `cleanup-unused` is squashed into `dev`.** Do not wait for the rest of the clean-up. The user left this timing to Claude on 2026-12-19. After that, the clean-up and this work take turns, one short-lived branch at a time in this folder, as `CLAUDE.md` requires. Do not open a second folder.

```bash
git status -sb                               # no other chat's branch or unsaved work open
git branch --list                            # only dev and stable left
git log --oneline -10 refs/heads/dev --      # write refs/heads/dev, because there is also a folder called dev
```

Then make a branch `web-editor` from `dev`. Squash each usable piece into `dev`, so clean-up branches can go in between.

- The user has not yet checked the clean-up in the game. That blocks moving `stable`, not starting this work.
- `cleanup-unused` changes `HistoryManager` and `FlowGraph`. Read them again before using them. The notes below were written before that change.
- The clean-up chat was asked to stay out of `client/web` and `assets/gtcalcboard/web`, and to hold back its pop-up and hotkey clean-up (the `DialogFrame` helper, and step 4 items 3, 4, 5 and 7 in `dev/SIMPLIFY.md`) until the user has tried the browser board. Those screens may be replaced by it.

## Steps

Java paths are under `src/main/java/com/gtceu/calcboard/`. Web files are in `src/main/resources/assets/gtcalcboard/web/`.

### 1. Fast preview (done)
- `node dev/web-preview.mjs --sample` for a made-up board (`dev/web-sample.json`, edits faked), or without `--sample` for the running game. Then open http://localhost:5173/.
- The page script is split into `web/js/*.js`: plain scripts that share their top-level names, loaded in order by `index.html`.

Original notes:
- Add `dev/web-preview.mjs`: plain Node (v24 is installed), no packages. It serves the web folder from disk, reloads the page on save, and passes `/api` to the game on port 8080. `/api/events` is a live stream, so do not buffer it.
- The game tries ports 8080 to 8089, so let the port be set.
- Add a `--sample` option using recorded answers from `/api/board` and `/api/pages`, so the screen can be tested without the game. Ask before saving the user's real boards into the repo, or make up a sample board.
- Split `app.js` (2,055 lines, one wrapped function with shared variables) into drawing, mouse and keyboard, game connection, and page list. No framework and no build step.

### 2. Accept edits (done)
- Built as `client/web/BoardEdits.java` (the edits), `GameThread.java` (main thread), and `/api/edit` and `/api/session` in `LocalWebServerDaemon`. Deleting uses `api/history/ComponentDeleter`, shared with the in-game Delete key.
- The rates are worked out when a board is sent (`BoardJsonSerializer`), so no extra recalculation call was needed.

Original notes:
- Add `client/web/BoardEditApi.java` and register `POST /api/edit` in `LocalWebServerDaemon.registerHandlers`. A request holds a page id and one action.
- Run edits on the game's main thread with `Minecraft.submit`, as `WebSyncEventBus.getCurrentSnapshotJson` does.
- Reuse the commands in `api/history/command`, and record them in that page's `BoardPage.getHistoryManager()`. Undo is then shared with the game.
- After each edit: recalculate with `FlowGraphSolver.computeSummary`, save with `BoardManager.saveForCurrentContext()`, and call `WebSyncEventBus.publishCurrentBoard()`. If `BoardScreen` is open on that page, also call `rebuildWidgets()` and `markSummaryDirty()`.
- **Safety:** every answer currently sends `Access-Control-Allow-Origin: *`, so any website the user visits can read their boards. Remove it, including in `WebSyncEventBus.handleSseConnection`. Check the `Host` and `Origin` headers, and require a per-session key for edits. Keep the server on 127.0.0.1. Make sure the preview script still works with these checks.

### 3. First usable version (done)
Select, drag, wire, unwire, delete, change machine count, undo and redo. In `web/js/edit.js`.
- Click a machine to select it, Shift+click for more. Drag a machine to move it, drag empty space to pan.
- Drag from a slot to another machine's slot to wire. Click a wire, then Delete, to unwire.
- Double-click a machine to type its count. Ctrl+Z and Ctrl+Y undo and redo, shared with the game.
- The **Editing** button switches to view only, for a second screen.
- Not yet movable: boxes, notes, and machines inside a shared machine panel.

### 4. Add recipes
- Add `GET /api/recipes?q=`, limited to the best 50 results. Recipes come from `RecipeSearchCacheManager.getGlobalRecipes()`. Look at `RecipeSearchQueryEngine.computeSearchResults` first, since it already does the in-game search.
- To add one, use `RecipeViewerRegistry.getActiveAdapter().convertToNode(recipe)`, then `NodeProvisioningPipeline.provision(node, page)`, as the game does.

### 5. Stop and let the user try it
They plan one real production line in the browser. Then ask which features come next (tier and machine settings, modules, shared machines, Swap Ore, Balance), and whether the in-game pop-ups are still worth tidying.

## Things to know in the code

Read on 2026-12-19, before the code clean-up. Check that they still hold.

- `HistoryManager.record` only stores a command. It does **not** apply it. Make the change first, then record it.
- `BoardActionHandler` has the in-game edit logic, but it needs an open `BoardScreen`. Deleting has extra rules there (`removeNode`: grouped machines, their frame, wires, and a module's sub-page). Move such logic into shared code instead of copying it.
- `BoardActionHandler.undo` and `redo` always use the active page. The browser can show another page, so use the history of the page named in the request.
- Done: `/api/board?pageId=` now builds its answer on the game's main thread, because `BoardJsonSerializer.serializeToJson` moves cards in shared machine panels (`relayoutEmbeddedCards`).
- `/api/board` without a page id returns a stored snapshot. In-game `undo` and `redo` do not publish a new one, so check that in-game edits reach the browser.
- `LocalWebServerDaemonTest.testMethodNotAllowedForPost` expects POST to be refused. Keep that true for the read-only addresses.
- `docs/adr/ADR_059_LOCAL_WEB_BOARD_DASHBOARD.md` (Korean) and `docs/ARCHITECTURE.md` describe the dashboard as view-only on purpose, for security and thread safety. This plan changes that, so update `ARCHITECTURE.md`.

## Checking it works

- **Automated:** extend `LocalWebServerDaemonTest` and add `BoardEditApiTest`. Cover each edit, undo of each edit, an unknown page or machine, a missing key, and a request from another website. Then run the full suite. Only `StructuralCoilProtectionTest` is known to fail in a full run.
- **Browser:** use the sample data to test dragging, wiring, deleting and undo, with screenshots.
- **In the game, with the user:** back up their boards (`gtcalcboard\calcboard_save.nbt` in the Monifactory folder) and tell them before any install or push. Edit in the browser, then compare positions, wires and numbers in the game. Undo in the game, restart, and check that everything was saved.
- **Speed:** saving a web file should show in the browser in about a second.

When done, add a short note to `CLAUDE.md` and delete this file.
