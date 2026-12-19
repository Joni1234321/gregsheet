# Live updates: changing the mod while Monifactory runs

For any AI or person working on this mod. `dev\push.ps1` builds the mod and swaps the changed code into the running game, in about 15 seconds.

## Which command to use

| Change | Game open: `push.ps1` | Game closed: `install.ps1` |
|---|---|---|
| Code inside existing methods (colors, positions, menu order, fixes) | Works, done several times on the real game | Works |
| New classes | Works, checked on the real game 2026-12-19 | Works |
| New or removed methods and fields | Works with the special Java below, checked on the real game 2026-12-19 | Works |
| Button text and hover text (lang files) | Works through a resource pack, see below. The user presses F3+T. | Works |
| Images | Needs a restart | Works |

A push lasts only until the game closes. Run `install.ps1` afterwards to keep the change.

## How to push

1. Tell the user first. Before the first push of a session, ask them to save their world, because a push could crash the game.
2. Check `git status` and what other AI chats are doing. The build uses everything in this folder, including someone else's half-finished work. Only one chat should push or install at a time.
3. Run the tests. The command is in `CLAUDE.md`.
4. Run `powershell -ExecutionPolicy Bypass -File dev\push.ps1`.
5. Read the result:

| Output | Meaning |
|---|---|
| `OK: swapped N classes and added M` | Done. The user closes and reopens the calculator to see it. |
| `NOTE: button text changed` | The user presses F3+T to load it, about 12 seconds in this pack. |
| `NOTE: images changed` | Those need an install and a restart. |
| `RESTART NEEDED` | The change adds or removes methods or fields and this Java cannot do that. No existing code was swapped. |
| `FAILED` | Read the error. Check that the game still responds before trying again. |
| `No code changes to push` | The game already has this code. |

6. Ask the user what they see. `OK` only means the game accepted the code.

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

## Button text

`push.ps1` copies the lang files into the resource pack `resourcepacks\Calcboard live text` in the Monifactory folder. The user switches it on once, under Options > Resource Packs, and the script says so if it is off.

Text in the pack wins over the text inside the mod. `install.ps1` therefore empties the pack's files, so old text cannot hide new text. If a button shows the wrong name after a restart, an earlier push without an install is the likely cause.

## Limits to expect

- Swapped code does not rerun setup. A new field is empty (`null`, `0` or `false`) in objects that already exist, and changed static values keep their old value. Reopening the calculator recreates the screen, but not long-lived objects such as `ApiStorage`.
- If the game behaves oddly after several pushes, install and restart before looking for a bug.
- Do not push a change that restructures many classes at once. On 2026-12-19 a push of all 48 Client files plus another change crashed the game inside the JVM (`VM_EnhancedRedefineClasses::do_topological_class_sorting`). Install with the game closed instead.

## How it works

- `dev\common.ps1` finds the game, the mods folder and the Java, and builds the mod.
- `dev\hotpush\HotPush.java` compares the new build with what this game session is running, and sends only the changed classes.
- `dev\hotpush\HotPushAgent.java` runs inside the game and swaps the changed classes all at once.
- `.tools\hotpush\running-*.jar` records what the current game session is running. Do not edit or delete it while the game is open.
