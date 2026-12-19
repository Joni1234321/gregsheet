# Live updates: changing the mod while Monifactory runs

For any AI or person working on this mod. `dev\push.ps1` builds the mod and swaps the changed code into the running game, in about 15 seconds. Most of that is Gradle starting up, which only the daemon would save, and the daemon makes the scripts hang.

## Which command to use

| Change | Game open: `push.ps1` | Game closed: `install.ps1` |
|---|---|---|
| Code inside existing methods (colors, positions, menu order, fixes) | Works, done several times on the real game | Works |
| New classes | Works, checked on the real game 2026-12-19 | Works |
| New or removed methods and fields | Works with the special Java below, checked on the real game 2026-12-19 | Works |
| Button text and hover text (lang files) | Works through a resource pack, see below. Loaded by itself. | Works |
| Web dashboard pages (`assets/gtcalcboard/web`) | Works through the same resource pack. The user refreshes the browser. | Works |
| Images | Needs a restart (the mod has none yet) | Works |
| Mixins (`mixin/`, `gtcalcboard.mixins.json`) | Needs an install and a restart: Mixin applies them only at startup | Works |

After a push the calculator reopens by itself if it was open (`ClientGuiScreen.afterHotPush`, called by the agent).

The first push of a game session also starts a hidden helper (`dev\install-on-exit.ps1`). When the game closes, it copies what the game was running into the mods folder and empties the pack, so the next start already has the pushed version. The user agreed to this on 2026-12-19. It writes to `.tools\hotpush\install-on-exit.log`. Run `install.ps1` only for changes that were never pushed.

## How to push

Push as soon as your change is merged into `dev`, without asking: the user said on 2026-12-20 to always push. Then each push holds one change: when merges pile up before a push, it swaps many classes at once, which is what crashed the game (see Limits to expect). If the game is closed, offer an install instead.

1. Tell the user you are pushing. The push saves their world before it swaps anything, like Save and Quit (`ClientGuiScreen.beforeHotPush`), so they do not need to save it themselves. Its `OK` line says `World saved first.`; if it says the world was not saved, tell them.
2. Push only from `gtcb` on a clean `dev`, holding the lock (`.git/folder-lock`, see `CLAUDE.md`). The build uses everything in the folder, including someone else's half-finished work. Work folders under `gtcb-work` cannot push: they have no `.tools`.
3. Run the tests. The command is in `CLAUDE.md`.
4. Run `powershell -ExecutionPolicy Bypass -File dev\push.ps1`.
5. Read the result:

| Output | Meaning |
|---|---|
| `OK: swapped N classes and added M. The calculator reopens by itself` | Done. Button text is loaded too, if it changed. |
| `OK: ... Close and reopen the calculator` | Done, but the reopen hook failed. The error is in brackets. |
| `NOTE: web page changed` | The user refreshes the browser. |
| `NOTE: images changed` | Those need an install and a restart. |
| `RESTART NEEDED` | The change adds or removes methods or fields and this Java cannot do that. No existing code was swapped. |
| `FAILED` | Read the error. Check that the game still responds before trying again. |
| `No code or button text changes to push` | The game already has this code. |

6. Ask the user what they see. `OK` only means the game accepted the code.

## How to check a change in the game

`dev\check.ps1 <name>` runs a check from `ClientCheck` inside the running game, through the same agent as a push. The game must already run a version that has the check, so push first. A check opens the calculator on a temporary page, does what a player would (select, share, hover by moving the real mouse), saves pictures of the game window to `build\checks\<name>`, prints what it read (counts, tag texts), and then removes the page and reopens what the user had. Open the pictures before telling the user a change works. `screenshot` just saves what the game shows now.

## How to install

1. The user saves their world and closes Monifactory. The script refuses to run while the game is open.
2. Get the user's own yes in your chat, since this replaces a file in their mods folder.
3. Run `powershell -ExecutionPolicy Bypass -File dev\install.ps1`.

## The special Java

Normal Java can only swap the inside of existing methods. The JetBrains Java 17 in `.tools` can also add methods and fields. It was set up in CurseForge on 2026-12-19, and the game was confirmed to run on it:

- CurseForge settings > Minecraft > Java 17: `.tools\jbrsdk-17.0.14-windows-x64-b1367.22\bin\javaw.exe` in this folder, as a full path.
- Monifactory > Profile Options > Java Version: `Java 17`.
- Monifactory > Profile Options > Additional Arguments: `-XX:+IgnoreUnrecognizedVMOptions -XX:+AllowEnhancedClassRedefinition`

The first argument matters: without it, normal Java refuses to start because it does not know the second one.

**Do not move, rename or delete `.tools`.** The game starts from it. To go back to normal Java, click the round arrow on the Java 17 row.

To check which Java a running game uses:

```powershell
Get-CimInstance Win32_Process -Filter "Name='javaw.exe'" | Select-Object ProcessId, ExecutablePath, CommandLine
```

## Button text and web pages

`push.ps1` copies the lang files and the `web` folder into the resource pack `resourcepacks\Calcboard live text` in the Monifactory folder. The user switches it on once, under Options > Resource Packs, and the script says so if it is off. The pack must be on when the game starts: the game only looks in packs that had `gtcalcboard` files at start, which is why the lang files are emptied and never deleted.

The push reloads only the language, which takes a moment, where F3+T reloads everything. The web server reads its files through the game's resource packs on every request (`ClientWeb.serveAsset`), so new web files show on the next browser refresh.

Files in the pack win over the files inside the mod. `install.ps1` and the helper that installs when the game closes therefore empty the lang files and remove the web folder, so old files cannot hide new ones. If a button or web page looks old after a restart, a push without an install is the likely cause.

## Limits to expect

- Swapped code does not rerun setup. A new field is empty (`null`, `0` or `false`) in objects that already exist, and changed static values keep their old value. Reopening the calculator recreates the screen, but not long-lived objects such as `CoreStorage`.
- If the game behaves oddly after several pushes, install and restart before looking for a bug.
- Do not push a change that restructures many classes at once. On 2026-12-19 a push of all 48 Client files plus another change crashed the game inside the JVM (`VM_EnhancedRedefineClasses::do_topological_class_sorting`). Install with the game closed instead.

## How it works

- `dev\common.ps1` finds the game, the mods folder and the Java, and builds the mod.
- `dev\hotpush\HotPush.java` compares the new build with what this game session is running, and sends only the changed classes.
- `dev\hotpush\HotPushAgent.java` runs inside the game and swaps the changed classes all at once.
- `.tools\hotpush\running-*.jar` records what the current game session is running. Do not edit or delete it while the game is open.
- `.tools\hotpush\agent-<hash>.jar` is named after the push tool's sources, so a changed agent reaches the next game session. A game that already loaded the agent keeps its old code until it restarts.
