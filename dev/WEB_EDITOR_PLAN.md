# Plan: edit the board in a browser

For any AI picking this up. The user approved this plan on 2026-12-19.

**Status (2026-12-19):** steps 1 to 4 are done and in `dev`, tested with the sample board but **not yet in the game**. Next: step 5, the user tries one real line in the browser.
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
- `cleanup-unused` changes `CoreHistory` and `CoreModelGraph`. Read them again before using them. The notes below were written before that change.
- The clean-up chat was asked to stay out of the `ClientWeb*` files and `assets/gtcalcboard/web`, and to hold back its pop-up and hotkey clean-up (the `DialogFrame` helper, and step 4 items 3, 4, 5 and 7 in `dev/SIMPLIFY.md`) until the user has tried the browser board. Those screens may be replaced by it.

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
- Built as `ClientWeb.Edits` (the edits), `ClientWeb.GameThread` (main thread), and `/api/edit` and `/api/session` in `ClientWeb`. Deleting uses `CoreHistory.Deleter`, shared with the in-game Delete key.
- The rates are worked out when a board is sent (`ClientWebJson`), so no extra recalculation call was needed.

Original notes:
- Add `client/web/BoardEditApi.java` and register `POST /api/edit` in `ClientWeb.registerHandlers`. A request holds a page id and one action.
- Run edits on the game's main thread with `Minecraft.submit`, as `ClientWeb.SyncBus.getCurrentSnapshotJson` does.
- Reuse the commands in `CoreHistoryCommands`, and record them in that page's `CoreStoragePages.Page.getHistoryManager()`. Undo is then shared with the game.
- After each edit: recalculate with `CoreSolver.computeSummary`, save with `CoreStorage.saveForCurrentContext()`, and call `ClientWeb.SyncBus.publishCurrentBoard()`. If `ClientGuiScreen` is open on that page, also call `rebuildWidgets()` and `markSummaryDirty()`.
- **Safety:** every answer currently sends `Access-Control-Allow-Origin: *`, so any website the user visits can read their boards. Remove it, including in `ClientWeb.SyncBus.handleSseConnection`. Check the `Host` and `Origin` headers, and require a per-session key for edits. Keep the server on 127.0.0.1. Make sure the preview script still works with these checks.

### 3. First usable version (done)
Select, drag, wire, unwire, delete, change machine count, undo and redo. In `web/js/edit.js`.
- Click a machine to select it, Shift+click for more. Drag a machine to move it, drag empty space to pan.
- Drag from a slot to another machine's slot to wire. Click a wire, then Delete, to unwire.
- Double-click a machine to type its count. Ctrl+Z and Ctrl+Y undo and redo, shared with the game.
- The **Editing** button switches to view only, for a second screen.
- Not yet movable: boxes, notes, and machines inside a shared machine panel.

### 4. Add recipes (done)
- `GET /api/recipes?q=` runs the in-game search (`ClientSearch.Query.computeSearchResults`) and returns the first 50. With `page`, `node`, `port` and `side` it ranks the recipes that make or use that slot's item first, like **Find What Makes This**.
- The `add` edit in `ClientWeb.Edits` builds the machine as in-game search does (`ClientSearchDialog.Spawner.convertRecipeToNode`, then `ClientGuiActions.Provisioning.provision`) and can wire it to the slot. One `AddNodes` undo step removes both.
- In the browser (`web/js/search.js`): **Add Recipe**, A, a double-click on empty board, or dropping a wire on empty board.
- Not done: compound recipes (EMI's step detector), adding into a shared machine panel, and favourites.

### 5. Stop and let the user try it
They plan one real production line in the browser. Then ask which features come next (tier and machine settings, modules, shared machines, Swap Ore, Balance), and whether the in-game pop-ups are still worth tidying.

## Things to know in the code

Read on 2026-12-19, before the code clean-up. Check that they still hold.

- `CoreHistory.record` only stores a command. It does **not** apply it. Make the change first, then record it.
- `ClientGuiActions` has the in-game edit logic, but it needs an open `ClientGuiScreen`. Deleting has extra rules there (`removeNode`: grouped machines, their frame, wires, and a module's sub-page). Move such logic into shared code instead of copying it.
- `ClientGuiActions.undo` and `redo` always use the active page. The browser can show another page, so use the history of the page named in the request.
- Done: `/api/board?pageId=` now builds its answer on the game's main thread, because `ClientWebJson.serializeToJson` moves cards in shared machine panels (`relayoutEmbeddedCards`).
- `/api/board` without a page id returns a stored snapshot. In-game `undo` and `redo` do not publish a new one, so check that in-game edits reach the browser.
- `LocalWebServerDaemonTest.testMethodNotAllowedForPost` expects POST to be refused. Keep that true for the read-only addresses.
- The author's design notes (in `author/main`, `docs/`) kept the dashboard view-only on purpose, for security and thread safety. That is why edits need the session key, run on the game thread, and only this PC can connect.

## Checking it works

- **Automated:** extend `LocalWebServerDaemonTest` and add `BoardEditApiTest`. Cover each edit, undo of each edit, an unknown page or machine, a missing key, and a request from another website. Then run the full suite. Only `StructuralCoilProtectionTest` is known to fail in a full run.
- **Browser:** use the sample data to test dragging, wiring, deleting and undo, with screenshots.
- **In the game, with the user:** back up their boards (`gtcalcboard\calcboard_save.nbt` in the Monifactory folder) and tell them before any install or push. Edit in the browser, then compare positions, wires and numbers in the game. Undo in the game, restart, and check that everything was saved.
- **Speed:** saving a web file should show in the browser in about a second.

When done, add a short note to `CLAUDE.md` and delete this file.
