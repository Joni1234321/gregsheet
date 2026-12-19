# Our version of GregTech Calculator Board

A personal fork of Amvermain's Minecraft mod (MIT license, keep the author credit) used in the Monifactory modpack.
`main` is the author's untouched 2.4.4. Our work is on `our-calcboard`.

## Working with the user
- They play Monifactory on this PC and test changes in the game. Keep answers short and in plain words, and use the button names shown in the game.
- Never touch the mods folder or push into the running game without telling them. Ask them to save their world before the first live push of a session.

## Commands (PowerShell, from this folder)
- Install (game closed): `powershell -ExecutionPolicy Bypass -File dev\install.ps1`
- Back to the author's mod: the same command with `-Original`
- Live update (game open, our version already installed): `powershell -ExecutionPolicy Bypass -File dev\push.ps1`
- Tests: set `JAVA_HOME` to the `.tools\jbrsdk-17*` folder, then `.\gradlew.bat test`

## Good to know
- Live updates swap code only. Button text (lang files) needs a restart. With the game's normal Java, so do new methods or fields; that limit goes away if CurseForge runs the game with the JDK in `.tools` and `-XX:+AllowEnhancedClassRedefinition`.
- Live updates have been tested on a stand-in program, not yet on the real game.
- Do not use the Gradle daemon in the scripts. It keeps the output open and the script never finishes.
- `.tools` (JDK) and `libs` (mod jars copied from the Star Technology modpack, needed to compile) are git-ignored. A fresh clone needs both again.
- `StructuralCoilProtectionTest` fails when the whole suite runs but passes alone. The author's original code does the same.
- Every lang key must exist in all four files in `assets/gtcalcboard/lang`, or a test fails.
- The original mod and a backup of the user's boards are in `gtcalcboard-original` inside the Monifactory folder.

## What we changed
- Undoing a shared machine frame restores machine positions (`FrameLayoutSnapshot`, `RestoreLayoutOnUndoCommand`). The panel restacks machines while drawing, so the old layout has to be captured first.
- Inputs and outputs can be added to a module after grouping (`ModuleBoundaryPins`). Parent wires follow their pin when ports move.
- Right-clicking a slot opens a menu instead of hiding the slot.
- Plainer English button names, and no Copy button on the selection bar.
