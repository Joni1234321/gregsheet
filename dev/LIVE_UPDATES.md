# Live updates: changing the mod while Monifactory runs

For any AI or person working on this mod. `dev\push.ps1` builds the mod and swaps the changed code into the running game, in about 15 seconds. Most of that is Gradle starting up, which only the daemon would save, and the daemon makes the scripts hang.

## Which command to use

| Change | Game open: `push.ps1` | Game closed: `install.ps1` |
|---|---|---|
| Code inside existing methods (colors, positions, menu order, fixes) | Works, done several times on the real game | Works |
| New classes | Works, checked on the real game 2026-12-19 | Works |
| New or removed methods and fields | Works with the special Java below, checked on the real game 2026-12-19 | Works |
| Button text and hover text (lang files) | Works through a resource pack, see below. Loaded by itself. | Works |
| Web dashboard pages (`assets/gregsheet/web`) | Works through the same resource pack. The user refreshes the browser. | Works |
| Our pages in Notes (`assets/gregsheet/gregsheet_notes`) | Works through the same resource pack. Loaded by itself. | Works |
| Images | Needs a restart (the mod has none yet) | Works |
| Mixins (`mixin/`, `gregsheet.mixins.json`) | Needs an install and a restart: Mixin applies them only at startup | Works |

An open calculator is put away before the swap (`ClientGuiScreen.beforeHotPush` shows `PushScreen` instead) and reopens by itself after it (`afterHotPush`), both called by the agent. Before that, one frame of the old board could be drawn by the new code with its new fields still empty: on 2026-12-21 `ClientGuiSummary.machineIcons` crashed the game that way. If the push fails, the board comes back after 10 seconds. The check `push` tests this.

The first push of a game session also starts a hidden helper (`dev\install-on-exit.ps1`). When the game closes, it copies what the game was running into the mods folder and empties the pack, so the next start already has the pushed version. The user agreed to this on 2026-12-19. It writes to `.tools\hotpush\install-on-exit.log`. Run `install.ps1` only for changes that were never pushed.

## How to push

Push right after your change is merged into `main`, without asking, when it does something the user can see or use, or needs a check in the game. Leave out a push for instructions, tests and small code cleanups (agreed with the user on 2026-12-21, since every push makes the other chats wait about 20 seconds): the next push takes them along, because it sends everything the game does not have yet. A cleanup of many classes gets its own push: when much piles up, a push swaps many classes at once, which is what crashed the game (see Limits to expect). If the game is closed, offer an install instead.

1. Tell the user you are pushing. The push saves their world before it swaps anything, like Save and Quit (`ClientGuiScreen.beforeHotPush`), so they do not need to save it themselves. Its `OK` line says `World saved first.`; if it says the world was not saved, tell them.
2. Push only from `gregsheet` on a clean `main`, holding the lock (`.git/folder-lock`, see `CLAUDE.md`). The build uses everything in the folder, including someone else's half-finished work. Work folders under `gregsheet-work` cannot push: they have no `.tools`.
3. The tests have passed in your work folder on this same code (`CLAUDE.md`, Branches), so they are not run again here.
4. Run `powershell -ExecutionPolicy Bypass -File dev\push.ps1`.
5. Read the result:

| Output | Meaning |
|---|---|
| `OK: swapped N classes and added M. The calculator reopens by itself` | Done. Button text is loaded too, if it changed. |
| `OK: ... Close and reopen the calculator` | Done, but the reopen hook failed. The error is in brackets. |
| `NOTE: web page changed` | The user refreshes the browser. |
| `NOTE: images changed` | Those need an install and a restart. |
| `RESTART NEEDED` | Nothing was swapped, and the old button text is back. The line says why: new fields that would stay empty (see Limits to expect), a Java that cannot add or remove methods, or a game started without the push helper (see Why pushes crashed). |
| `FAILED` | Read the error. Check that the game still responds before trying again. |
| `No code or button text changes to push` | The game already has this code. |

6. Ask the user what they see. `OK` only means the game accepted the code.

## How to check a change in the game

`dev\check.ps1 <name>` runs a check from `ClientCheck` inside the running game, through the same agent as a push. The game must already run a version that has the check, so push first. A check opens the calculator on a temporary page, does what a player would (select, share, hover by moving the real mouse), saves pictures of the game window to `build\checks\<name>`, prints what it read (counts, tag texts; "OK" or "WRONG" where it knows the answer), and then removes the page and reopens what the user had. When to run one, and how small to keep it, is in `CLAUDE.md` under Commands. `screenshot` just saves what the game shows now.

## How to install

1. The user saves their world and closes Monifactory. The script refuses to run while the game is open.
2. Get the user's own yes in your chat, since this replaces a file in their mods folder.
3. Run `powershell -ExecutionPolicy Bypass -File dev\install.ps1`.

## The special Java

Normal Java can only swap the inside of existing methods. The JetBrains Java 17 in `.tools` can also add methods and fields. It was set up in CurseForge on 2026-12-19, and the game was confirmed to run on it:

- CurseForge settings > Minecraft > Java 17: `.tools\jbrsdk-17.0.14-windows-x64-b1367.22\bin\javaw.exe` in this folder, as a full path.
- Monifactory > Profile Options > Java Version: `Java 17`.
- Monifactory > Profile Options > Additional Arguments: `-XX:+IgnoreUnrecognizedVMOptions -XX:+AllowEnhancedClassRedefinition -javaagent:D:\active\gregsheet\.tools\hotpush\startup.jar`

The first argument matters: without it, normal Java refuses to start because it does not know the second one. The third is the push helper (`dev\hotpush\HotPushStartup.java`, built into `.tools\hotpush\startup.jar` by any script in `main`). It does nothing but be there from the start, which stops the crashes below. If that file is missing, the game does not start: remove the argument or run any `main` script to build it again.

**Do not move, rename or delete `.tools`.** The game starts from it. To go back to normal Java, click the round arrow on the Java 17 row.

To check which Java a running game uses:

```powershell
Get-CimInstance Win32_Process -Filter "Name='javaw.exe'" | Select-Object ProcessId, ExecutablePath, CommandLine
```

## Button text and web pages

`push.ps1` copies the lang files and the `web` folder into the resource pack `resourcepacks\Gregsheet live text` in the Monifactory folder. The user switches it on once, under Options > Resource Packs, and the script says so if it is off. The pack must be on when the game starts: the game only looks in packs that had `gregsheet` files at start, which is why the lang files are emptied and never deleted.

The push reloads only the language, which takes a moment, where F3+T reloads everything. The web server reads its files through the game's resource packs on every request (`ClientWeb.serveAsset`), so new web files show on the next browser refresh.

Files in the pack win over the files inside the mod. `install.ps1` and the helper that installs when the game closes therefore empty the lang files and remove the web folder, so old files cannot hide new ones. If a button or web page looks old after a restart, a push without an install is the likely cause.

## Limits to expect

- Swapped code does not rerun setup. A new field is empty (`null`, `0` or `false`) in objects that already exist, and changed static values keep their old value: on 2026-12-21 a changed `val FILTER = Regex(...)` threw the user out of their world, as the new code asked the old pattern for a group it did not have. Before a push, look through the diff for changed, new or renamed `val`s in an `object`, a `companion object` or an enum's values (a `const val` is fine): a field of the enum `PowerDisplay` with a new name was empty, which crashed the new Settings pop-up and threw the user out of their world. Reopening the calculator recreates the screen, but not long-lived objects such as `CoreStorage`. A new `static` field added to a class that is already loaded stays `null` too, even with `= new HashMap<>()`: the dragging change crashed the game this way on 2026-12-20. Put new static state in a new nested class (loaded fresh), or compute it without a cache. Since 2026-12-22, when a new `val SIZES` in `ClientFormulas` crashed the game, the push refuses what it can see: a new static field that a loaded class sets in its setup (a new enum value and the hidden `$WhenMappings` table are such fields), and a new field of an enum's values (`HotPush.leftEmpty`). It does not see a changed starting value of a field that was there before (`FILTER`), nor new fields of other long-lived objects: still look for those yourself.
- A new `when (x) { SomeEnum.A -> ... }` over an enum that class did not have a `when` for yet crashes after a push: Kotlin keeps its lookup table in a hidden `...$WhenMappings` class that is only filled at game start. On 2026-12-21 this threw the user out of their world. Write `when { x == SomeEnum.A -> ... }` instead, or install.
- Giving a function that is passed as `x::name` a parameter with a default value changes the parent class of that reference, and the push is refused (`attempted to change superclass or interfaces`). Add a second function with the parameter instead. The same happens when a lambda or `x::name` is added before others in one function, since they are numbered in order (`ClientGuiToolbar.addPageButtons`): put the new one in a function of its own.
- A new value in an enum the game already loaded is `null` there, and every `when` over that enum keeps its old numbers. Rename the enum, so that it is loaded fresh, and write those `when`s as above, or install.
- A value removed from an enum stays in its `entries` until the game restarts, so list the values by hand where that would show.
- Turning a class into an `object` (or back) cannot be pushed: what the game holds in the old one is lost and the new one is never set up. Install with the game closed.
- If the game behaves oddly after several pushes, install and restart before looking for a bug. The same after a crash that ended on the title screen: the Not Enough Crashes mod keeps the game running, and not everything half drawn is cleaned up. On 2026-12-21 the next crash, three minutes later, was in a drawing buffer (`BufferBuilder.putFloat`): that mod ends the open buffers without releasing them, so they never start over and fill up. `Compat.NotEnoughCrashes` now empties them when the crash screen opens (`check.ps1 crash`). The user also saw an invisible chest (not proven to be the same cause), so still tell them to restart the game.
- A new setting (`CoreStorage.Settings`) starts as null in the running game (a whole number as 0), and so does one whose type changed. `fillMissing` gives it its default after each push. On 2026-12-21, before it was there, a null setting stopped the board from loading, and the empty board was saved over the user's pages (a backup had them). A board file that was not read through is never saved over now (`CoreStorage.unread`).
- A push that added two settings in the middle of `CoreStorage.Settings`, with 156 classes swapped, broke the running game on 2026-12-24 although it said `OK`: the settings object still had the old layout (`Settings cannot be cast to Settings`, `OutsideCard cannot be cast to FormulaLook`), so saving the board failed (the file on disk stayed whole) and drawing it crashed. Earlier pushes with a new setting worked; the cause is not known. Install a change with a new setting with the game closed. Before a push, look whether `main` has a setting that the mods folder doesn't, as the push would bring it along: the newest is Belts and Pipes (`belts` in `CoreStorage$Settings` in the jar). Its push was refused on 2026-12-24 (`attempted to change superclass or interfaces`), and it was installed that afternoon.
- A new or renamed class inside a `sealed` interface or class that is already loaded cannot be pushed (`could not add [...]`, nothing is changed): the running game knows the old list of children. Keep the old class names, or install.
- `FAILED: java.lang.VerifyError` with no text can hide another error. On 2026-12-21 it was `attempted duplicate class definition` for `ClientRenderCard$Painter`: after many pushes the game held a stale entry for that class, so trying again never helps (nothing is swapped, the game goes on). Close, install and start again. To see the real error, turn on Java's log in the game for one try: `.tools\jbrsdk-17*\bin\jcmd <pid> VM.log output=file=<file> what=exceptions=info,redefine+class+load=info`, and off again with `what=all=off`.
- Do not push a change that restructures many classes at once. On 2026-12-19 a push of all 48 Client files plus another change crashed the game inside the JVM (`VM_EnhancedRedefineClasses::do_topological_class_sorting`, line 2384: one pushed class failed to parse and this Java reads the empty result instead of reporting the error). Install with the game closed instead.

- A push crashed the game in `ResolvedMethodTable::adjust_method_entries_dcevm` (`method_hash`, reading address 8) on 2026-12-21, right after the world was saved. It happened five times that day: at 17:37, 18:12, 19:39 and 20:00 on pushes that changed pop-ups and the rows of menus, and at 22:06 on new lines in the Overview. The cause was not found: the second time every method of the running version was compared with the new one, and none was missing. Pushes in between worked. Until it is understood, install a change like that with the game closed. After a crash `push.ps1` hangs instead of ending, so look whether `javaw` still runs.

## Why pushes crashed (`JvmtiClassFileReconstituter::write_method_infos`)

Found 2026-12-20 and reproduced outside the game with the Java in `.tools`. When a class is swapped, this Java also redefines every loaded subclass and implementor of it (a `Popup` subclass, a lambda of one of our interfaces), and rebuilds their bytes from memory. To do that it needs each class's original method order, which it only keeps once an agent has asked for redefinition. With no agent at startup, every class loaded before the first push has no order kept, so the rebuild reads past an empty array and writes to a wrong address: a crash at `jvmtiClassFileReconstituter.cpp:848`. It happened even for changes inside a method body, and in the test it crashed every time.

The push helper (`-javaagent`, above) asks for redefinition at startup, so every class keeps its order and the rebuild works. A game started without it still takes pushes that swap only classes with no loaded subclass; anything else gets `RESTART NEEDED` (`HotPushAgent.rebuiltByJava`).

## How it works

- `dev\common.ps1` finds the game, the mods folder and the Java, and builds the mod.
- `dev\hotpush\HotPush.java` compares the new build with what this game session is running, and sends only the changed classes.
- `dev\hotpush\HotPushAgent.java` runs inside the game and swaps the changed classes all at once.
- `dev\hotpush\HotPushStartup.java` is the push helper the game loads at startup.
- `.tools\hotpush\running-*.jar` records what the current game session is running. Do not edit or delete it while the game is open.
- `.tools\hotpush\agent-<hash>.jar` is named after the push tool's sources, so a changed agent reaches the next game session. A game that already loaded the agent keeps its old code until it restarts.
