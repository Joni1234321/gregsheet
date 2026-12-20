package com.gtceu.calcboard.client;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import static com.gtceu.calcboard.core.CoreUtil.*;
/**
 * Checks run inside the game by dev/check.ps1, from the agent's thread: each one sets up a board, takes pictures of the game window and reports what it finds.
 * Test boards go on a temporary page that is removed afterwards, and the screen and page the user had come back, so their own pages are never touched.
 */
final class ClientCheck {
    private ClientCheck() {}
    /** Card width, so the checks space their cards as wide as they are drawn. */
    private static final double W = CoreModelNode.DEFAULT_CARD_WIDTH;

    static String run(String name, Path out) throws Exception {
        Files.createDirectories(out);
        return switch (name) {
            case "screenshot" -> "OK: " + picture(out, "screen");
            case "shared" -> shared(out);
            case "module" -> module(out);
            case "wires" -> wires(out);
            case "power" -> power(out);
            case "reasons" -> reasons(out);
            case "drag" -> drag(out);
            case "routing" -> routing(out);
            case "tasks" -> tasks(out);
            case "tiles" -> tiles(out);
            case "nonrecipe" -> nonrecipe(out);
            default -> "FAILED: no check called '" + name + "'. Checks: screenshot, shared, module, wires, power, reasons, drag, routing, tasks, tiles, nonrecipe";
        };
    }

    /** Two LV Assemblers share a machine next to a Macerator: pictures before and on tag hover, and the Overview count. */
    private static String shared(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode a = machine(g, "gtceu:lv_assembler", "Circuit Board", 0.2, 0, 0, "gtceu:copper_plate", "gtceu:resistor");
        CoreModelNode b = machine(g, "gtceu:lv_assembler", "Vacuum Tube", 0.3, 0, 140, "gtceu:glass_tube", "gtceu:vacuum_tube");
        machine(g, "gtceu:lv_macerator", "Iron Dust", 0.4, W + 100, 60, "minecraft:iron_ingot", "gtceu:iron_dust");
        StringBuilder report = new StringBuilder();
        return onTempPage("Check: shared machine", g, board -> {
            board.selectNode(a.id, Toggle.OFF);
            board.selectNode(b.id, Toggle.ON);
            board.actionHandler.shareSelection();
            board.clearSelection();
            board.actionHandler.fitToView();
        }, board -> {
            report.append("Shared: A ").append(g.isShared(a)).append(", B ").append(g.isShared(b)).append('\n');
            report.append("Tags: ").append(ClientRenderCard.sharedTagText(g, a)).append(" / ").append(ClientRenderCard.sharedTagText(g, b)).append('\n');
            var summary = CoreSolverSummary.computeSummaryPreservingEfficiencies(g);
            report.append("Machines to build: ").append(summary.totalMachineCount()).append(' ').append(summary.machineBreakdown()).append(" (expected 2: one shared Assembler, one Macerator)\n");
        }, (board, pictures) -> {
            pictures.add(picture(out, "shared"));
            pointAt(board, a.posX + 20, a.posY + a.getDisplayHeight() + 5);
            Thread.sleep(500);
            pictures.add(picture(out, "shared-hover"));
        }, report);
    }

    /** A wired Macerator and Ore Washer packed into a module: its name, its slots and a picture of the card. */
    private static String module(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 1, 0, 0, "minecraft:raw_iron", "gtceu:crushed_iron_ore");
        CoreModelNode wash = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1, W + 100, 0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore");
        g.addConnection(mac.id, 0, wash.id, 0);
        StringBuilder report = new StringBuilder();
        return onTempPage("Check: module", g, board -> {
            board.selectNode(mac.id, Toggle.OFF);
            board.selectNode(wash.id, Toggle.ON);
            board.toolbarWidget.actionHandler.performGroupIntoModule();
            board.clearSelection();
            board.actionHandler.fitToView();
        }, board -> {
            for (CoreModelNode n : g.getNodes()) {
                if (!n.isModule()) continue;
                report.append("Module name: ").append(n.name).append(" (expected Raw Iron → Purified Iron Ore or similar)\n");
                report.append("Slots in: ").append(n.inputs.stream().map(CoreModelRecipe.Stack::getDisplayName).toList()).append(", out: ").append(n.outputs.stream().map(CoreModelRecipe.Stack::getDisplayName).toList()).append('\n');
                report.append("Page: ").append(n.getDedicatedSubPage() != null ? n.getDedicatedSubPage().name : "none").append('\n');
            }
        }, (board, pictures) -> pictures.add(picture(out, "module")), report);
    }

    /** A Macerator into two Ore Washers: as drawn, after a card moves, in Right Angles with GT pipes, and on wire hover. */
    private static String wires(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 2, 0, 80, "minecraft:raw_iron", "gtceu:crushed_iron_ore");
        CoreModelNode a = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1, W + 120, 0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore");
        CoreModelNode b = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1, W + 120, 160, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore");
        g.addConnection(mac.id, 0, a.id, 0);
        g.addConnection(mac.id, 0, b.id, 0);
        CoreStorage storage = CoreStorage.getInstance();
        CoreModelTypes.WireStyle style = storage.getWireStyle();
        CoreModelTypes.PipeMod pipes = storage.getPipeMod();
        StringBuilder report = new StringBuilder();
        try {
            return onTempPage("Check: wires", g, board -> board.actionHandler.fitToView(), board -> report.append("Wires: ").append(g.getConnections().size()).append('\n'), (board, pictures) -> {
                pictures.add(picture(out, "wires"));
                onGame(() -> b.setPos(b.posX + 40, b.posY + 60));
                Thread.sleep(300);
                pictures.add(picture(out, "wires-moved"));
                onGame(() -> {
                    while (storage.getWireStyle() != CoreModelTypes.WireStyle.RIGHT_ANGLES) storage.cycleWireStyle();
                    storage.setPipeMod(CoreModelTypes.PipeMod.GT);
                });
                Thread.sleep(300);
                pictures.add(picture(out, "wires-right-angles-pipes"));
                var ends = get(() -> ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.getConnections().get(0)));
                double mx = (ends.x1() + ends.x2()) / 2, my = (ends.y1() + ends.y2()) / 2;
                pointAt(board, mx, my);
                Thread.sleep(500);
                pictures.add(picture(out, "wires-hover"));
                report.append("Hovered wire found: ").append(get(() -> board.wireRenderer.findHoveredWire(mx, my, 8.0) != null)).append(" (expected true)\n");
            }, report);
        } finally {
            onGame(() -> {
                while (storage.getWireStyle() != style) storage.cycleWireStyle();
                storage.setPipeMod(pipes);
            });
        }
    }

    /** A Macerator wired to an Ore Washer with a Centrifuge in the way: the wire goes round it in each Wire Style, and runs straight again once the Centrifuge moves off. */
    private static String routing(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 1, 0, 0, "minecraft:raw_iron", "gtceu:crushed_iron_ore");
        CoreModelNode middle = machine(g, "gtceu:lv_centrifuge", "Stone Dust", 1, W + 80, -10, "gtceu:stone_dust", "gtceu:quartz_sand_dust");
        CoreModelNode wash = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1, 2 * W + 160, 0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore");
        g.addConnection(mac.id, 0, wash.id, 0);
        CoreStorage storage = CoreStorage.getInstance();
        CoreModelTypes.WireStyle style = storage.getWireStyle();
        StringBuilder report = new StringBuilder();
        try {
            return onTempPage("Check: routing", g, board -> board.actionHandler.fitToView(), board -> report.append("Wires: ").append(g.getConnections().size()).append('\n'), (board, pictures) -> {
                for (CoreModelTypes.WireStyle s : CoreModelTypes.WireStyle.values()) {
                    onGame(() -> { while (storage.getWireStyle() != s) storage.cycleWireStyle(); });
                    Thread.sleep(300);
                    pictures.add(picture(out, "routing-" + lower(s.name())));
                    report.append(s).append(": ").append(get(() -> wireAgainst(board, middle))).append(" (expected clear of the card, more than 2 points)\n");
                }
                onGame(() -> middle.setPos(middle.posX, middle.posY + 220));
                Thread.sleep(300);
                pictures.add(picture(out, "routing-moved"));
                report.append("Centrifuge moved off: ").append(get(() -> wireAgainst(board, middle))).append(" (expected the plain shape again)\n");
            }, report);
        } finally {
            onGame(() -> { while (storage.getWireStyle() != style) storage.cycleWireStyle(); });
        }
    }

    /** The first wire's point count on the board, and whether it runs through the card. */
    private static String wireAgainst(ClientGuiScreen board, CoreModelNode card) {
        var wire = board.wireRenderer.wires.get(0);
        var rect = new float[]{(float) card.posX, (float) card.posY, card.getCardWidth(), board.findWidgetForNode(card).getHeight()};
        return wire.n() + " points, " + (CoreLayout.Router.hits(wire.path(), wire.n(), List.of(rect)) ? "RUNS THROUGH the card" : "clear of the card");
    }

    /** A boiler's steam into three steam Macerators in a line and a turbine: the rail as placed, after Arrange, and the Overview's Power rows. */
    private static String power(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode boiler = machine(g, "gtceu:bronze_large_boiler", "Steam", 1, 0, 0, "minecraft:coal", "gtceu:tiny_ash_dust");
        boiler.addOutput(CoreModelRecipe.Stack.fluid(id("gtceu:steam"), "Steam", 16000));
        CoreModelNode turbine = machine(g, "gtceu:lv_steam_turbine", "Steam Turbine", 2, 0, 420, "minecraft:stick", "minecraft:stick");
        turbine.clearInputs();
        turbine.clearOutputs();
        turbine.addInput(CoreModelRecipe.Stack.fluid(id("gtceu:steam"), "Steam", 640));
        turbine.setGenerator(CoreModelTypes.PowerFlow.GENERATOR);
        var takers = new ArrayList<CoreModelNode>();
        String[] steps = {"minecraft:raw_iron", "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore", "gtceu:iron_dust"};
        for (int i = 0; i < 3; i++) {
            CoreModelNode n = machine(g, "gtceu:lv_macerator", "Step " + (i + 1), i + 1, W + 100 + (W + 80) * i, 120 + 70 * i, steps[i], steps[i + 1]);
            n.setSteamMode(CoreModelTypes.SteamMode.HIGH_PRESSURE);
            n.syncProjectedPorts();
            takers.add(n);
            if (i > 0) g.addConnection(takers.get(i - 1).id, 0, n.id, 0);
        }
        machine(g, "gtceu:lv_assembler", "Electric", 4, W + 100, 460, "gtceu:copper_plate", "gtceu:resistor");
        for (CoreModelNode n : takers) { for (int i = 0; i < n.inputs.size(); i++) if (n.isPowerInput(i)) g.addConnection(boiler.id, 1, n.id, i); }
        g.addConnection(boiler.id, 1, turbine.id, 0);
        StringBuilder report = new StringBuilder();
        return onTempPage("Check: power", g, board -> board.actionHandler.fitToView(), board -> {
            report.append("Power wires: ").append(g.getConnections().stream().filter(g::isPowerWire).count()).append(" (expected 4)\n");
            for (var row : CoreSolverSummary.powerRows(g)) report.append("Power row: ").append(row.node().name).append(' ').append(row.flow()).append(' ').append(fmt("%.2f EU/t", row.eut())).append(row.steam() != null ? fmt(" steam %.1f/s", row.steamRate()) : "").append('\n');
        }, (board, pictures) -> {
            pictures.add(picture(out, "power"));
            onGame(() -> board.actionHandler.arrangeBoard());
            Thread.sleep(600);
            pictures.add(picture(out, "power-arranged"));
        }, report);
    }

    /** Why cards run slow: a short Ore Washer, a dead loop of two machines and a machine it starves; close up, zoomed far out, and the Overview's Problems. */
    private static String reasons(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 2, 0, 0, "minecraft:raw_iron", "gtceu:crushed_iron_ore");
        CoreModelNode wash = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 3, W + 80, 0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore");
        g.addConnection(mac.id, 0, wash.id, 0);
        CoreModelNode a = machine(g, "gtceu:lv_electrolyzer", "Loop A", 1, 0, 180, "gtceu:iron_dust", "minecraft:iron_ingot");
        a.addOutput(CoreModelRecipe.Stack.item(id("gtceu:tiny_ash_dust"), "gtceu:tiny_ash_dust", 1));
        CoreModelNode b = machine(g, "gtceu:lv_macerator", "Loop B", 1, W + 80, 180, "minecraft:iron_ingot", "gtceu:iron_dust");
        b.clearInputs();
        b.addInput(CoreModelRecipe.Stack.item(id("minecraft:iron_ingot"), "minecraft:iron_ingot", 2));
        CoreModelNode starved = machine(g, "gtceu:lv_centrifuge", "After the loop", 1, 2 * W + 160, 260, "gtceu:tiny_ash_dust", "gtceu:tiny_carbon_dust");
        g.addConnection(a.id, 0, b.id, 0);
        g.addConnection(b.id, 0, a.id, 0);
        g.addConnection(a.id, 1, starved.id, 0);
        StringBuilder report = new StringBuilder();
        return onTempPage("Check: reasons", g, board -> {
            CoreSolverSummary.computeSummary(g, Toggle.ON);
            board.actionHandler.fitToView();
        }, board -> {
            for (CoreModelNode n : List.of(mac, wash, a, b, starved)) {
                CoreSolver.Reason r = CoreSolver.reason(g, n);
                report.append(n.name).append(": ").append(r == null ? "full speed" : r.kind() + " \"" + r.text(n) + "\"").append('\n');
            }
            report.append("Expected: Crushed Iron full speed, Purified Iron SHORT 67% short Crushed Iron Ore, Loop A and B DEAD_LOOP, After the loop STARVED no Tiny Ash Dust\n");
        }, (board, pictures) -> {
            pictures.add(picture(out, "reasons"));
            zoomFarOut(board);
            pictures.add(picture(out, "reasons-far"));
        }, report);
    }

    /** A 3-pixel press moves nothing; an Assembler dragged onto a Macerator stops beside it (one undo step); a wire held from the Macerator lights the Ore Washer and snaps to its slot. */
    private static String drag(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 1, 0, 0, "minecraft:raw_iron", "gtceu:crushed_iron_ore");
        CoreModelNode wash = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1, 2 * W + 140, 0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore");
        CoreModelNode asm = machine(g, "gtceu:lv_assembler", "Circuit Board", 1, W + 70, 160, "gtceu:copper_plate", "gtceu:resistor");
        StringBuilder report = new StringBuilder();
        return onTempPage("Check: drag", g, board -> board.actionHandler.fitToView(), board -> {}, (board, pictures) -> {
            ClientGuiInput input = board.canvasHandler;
            // A plain part of the head row, right of the name, picks the card up.
            double startX = asm.posX, startY = asm.posY, hx = asm.posX + W - 60, hy = asm.posY + 6;
            onGame(() -> {
                input.mouseClicked(board.toScreenX(hx), board.toScreenY(hy), 0);
                input.mouseDragged(board.toScreenX(hx) + 3, board.toScreenY(hy), 0, 3, 0);
                input.mouseReleased(board.toScreenX(hx) + 3, board.toScreenY(hy), 0);
            });
            report.append("3-pixel press moved the card: ").append(asm.posX != startX || asm.posY != startY).append(" (expected false)\n");
            Thread.sleep(700);
            onGame(() -> input.mouseClicked(board.toScreenX(hx), board.toScreenY(hy), 0));
            for (int i = 1; i <= 12; i++) {
                double t = i / 12.0, mx = hx + (mac.posX + 30 - startX) * t, my = hy + (mac.posY + 10 - startY) * t;
                onGame(() -> input.mouseDragged(board.toScreenX(mx), board.toScreenY(my), 0, 0, 0));
                Thread.sleep(40);
            }
            Thread.sleep(300);
            pictures.add(picture(out, "drag-held"));
            onGame(() -> input.mouseReleased(board.toScreenX(hx + mac.posX + 30 - startX), board.toScreenY(hy + mac.posY + 10 - startY), 0));
            Thread.sleep(300);
            pictures.add(picture(out, "drag-dropped"));
            report.append("Dragged card moved: ").append(asm.posX != startX || asm.posY != startY).append(", lands on the Macerator: ").append(asm.posX < mac.posX + mac.getCardWidth() && mac.posX < asm.posX + asm.getCardWidth() && asm.posY < mac.posY + mac.getDisplayHeight() && mac.posY < asm.posY + asm.getDisplayHeight()).append(" (expected true, false)\n");
            onGame(() -> CoreStorage.getInstance().pageManager.getActivePage().historyManager.undo(g));
            report.append("One undo puts it back: ").append(asm.posX == startX && asm.posY == startY).append(" (expected true)\n");
            onGame(() -> board.actionHandler.fitToView());
            Thread.sleep(200);
            var slot = get(() -> board.findWidgetForNode(mac).getLayoutBounds().findPort(CoreModelTypes.Side.OUTPUT, 0).slotBounds());
            var into = get(() -> board.findWidgetForNode(wash).getLayoutBounds().findPort(CoreModelTypes.Side.INPUT, 0).slotBounds());
            double sx = slot.x() + 9, sy = slot.y() + 9, ex = into.x() - 6, ey = into.y() + 12;
            onGame(() -> input.mouseClicked(board.toScreenX(sx), board.toScreenY(sy), 0));
            for (int i = 1; i <= 8; i++) {
                double t = i / 8.0, mx = sx + (ex - sx) * t, my = sy + (ey - sy) * t;
                onGame(() -> input.mouseDragged(board.toScreenX(mx), board.toScreenY(my), 0, 0, 0));
                Thread.sleep(30);
            }
            pointAt(board, ex, ey);
            Thread.sleep(500);
            pictures.add(picture(out, "wire-held"));
            var wires = input.ctx.wires;
            report.append("Cards that take the wire: ").append(get(() -> wires.takerCards.stream().map(c -> c.node.name).toList())).append(" (expected [Purified Iron])\n");
            report.append("Snaps to: ").append(get(() -> { var t = wires.target(ex, ey); return t == null ? "nothing" : t.card().node.name + " slot " + t.index(); })).append(" (expected Purified Iron slot 0)\n");
            onGame(() -> input.mouseReleased(board.toScreenX(ex), board.toScreenY(ey), 0));
            Thread.sleep(300);
            pictures.add(picture(out, "wire-dropped"));
            report.append("Wires after the drop: ").append(g.getConnections().size()).append(" (expected 1, Macerator to Ore Washer)\n");
        }, report);
    }

    /** Two shared Centrifuges and a Macerator: a new task for one Centrifuge, the other added to it (one thing), and a new task for the Macerator; the Task board, the Centrifuge task's page, and the page after its thing is ticked (the task moves to Done). The tasks are removed afterwards. */
    private static String tasks(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode a = machine(g, "gtceu:lv_centrifuge", "Stone Dust", 0.4, 0, 0, "gtceu:stone_dust", "gtceu:quartz_sand_dust");
        CoreModelNode b = machine(g, "gtceu:lv_centrifuge", "Glowstone", 0.3, 0, 160, "minecraft:glowstone_dust", "minecraft:redstone");
        CoreModelNode mac = machine(g, "gtceu:lv_macerator", "Iron Dust", 2.5, W + 100, 60, "minecraft:iron_ingot", "gtceu:iron_dust");
        Set<String> ids = Set.of(a.id, b.id, mac.id);
        StringBuilder report = new StringBuilder();
        try {
            return onTempPage("Check: tasks", g, board -> {
                board.selectNode(a.id, Toggle.OFF);
                board.selectNode(b.id, Toggle.ON);
                board.actionHandler.shareSelection();
                board.clearSelection();
                ClientDialogTasks.addToTasks(null, a.getMachineDisplayName(), List.of(a.id));
                CoreTasks.Task centrifuge = CoreTasks.tasks.get(CoreTasks.tasks.size() - 1);
                ClientDialogTasks.addToTasks(centrifuge, b.getMachineDisplayName(), List.of(b.id));
                ClientDialogTasks.addToTasks(null, mac.getMachineDisplayName(), List.of(mac.id));
                CoreTasks.tasks.get(CoreTasks.tasks.size() - 1).waitingOn.add(centrifuge.id);
                board.dialogManager.openTasks();
            }, board -> {
                for (CoreTasks.Task t : CoreTasks.tasks) {
                    if (t.things.stream().noneMatch(th -> th.nodeIds.stream().anyMatch(ids::contains))) continue;
                    report.append("Task: ").append(t.title).append(", ").append(t.status).append(", ✓ ").append(CoreTasks.ticked(t)).append('/').append(t.things.size());
                    for (CoreTasks.Thing th : t.things) report.append(", ").append(CoreTasks.count(th)).append("× ").append(th.machine).append(" (").append(th.nodeIds.size()).append(" machines)");
                    report.append(CoreTasks.waiting(t) ? ", waiting" : "").append('\n');
                }
                report.append("Expected: Build Centrifuge (1× Centrifuge, 2 machines, shared) and Build Macerator (3× Macerator, waiting), both TODO 0/1\n");
            }, (board, pictures) -> {
                pictures.add(picture(out, "tasks"));
                CoreTasks.Task centrifuge = get(() -> CoreTasks.tasks.stream().filter(t -> t.things.stream().anyMatch(th -> th.nodeIds.contains(a.id))).findFirst().orElseThrow());
                onGame(() -> board.dialogManager.tasksDialog.openTask(centrifuge));
                Thread.sleep(300);
                pictures.add(picture(out, "task-page"));
                onGame(() -> CoreTasks.tick(centrifuge, centrifuge.things.get(0)));
                Thread.sleep(300);
                pictures.add(picture(out, "task-ticked"));
                report.append("After the tick: ").append(centrifuge.status).append(" (expected DONE)\n");
            }, report);
        } finally {
            onGame(() -> {
                CoreTasks.tasks.stream().filter(t -> t.things.stream().anyMatch(th -> th.nodeIds.stream().anyMatch(ids::contains))).toList().forEach(CoreTasks::delete);
                CoreStorage.getInstance().saveForCurrentContext();
            });
        }
    }

    /** An Assembler fed by a Macerator: a wired and an unwired input, an unwired and a voided output, and its power tile; close up and zoomed far out. */
    private static String tiles(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode mac = machine(g, "gtceu:lv_macerator", "Copper Plate", 1, 0, 0, "minecraft:copper_ingot", "gtceu:copper_plate");
        CoreModelNode asm = machine(g, "gtceu:lv_assembler", "Circuit Board", 1, W + 80, 0, "gtceu:copper_plate", "gtceu:basic_circuit_board");
        asm.addInput(CoreModelRecipe.Stack.item(id("gtceu:resistor"), "gtceu:resistor", 2));
        asm.addOutput(CoreModelRecipe.Stack.item(id("gtceu:tiny_ash_dust"), "gtceu:tiny_ash_dust", 1));
        asm.setOutputPortVoided(1, Toggle.ON);
        g.addConnection(mac.id, 0, asm.id, 0);
        StringBuilder report = new StringBuilder();
        return onTempPage("Check: tiles", g, board -> board.actionHandler.fitToView(), board -> {
            var b = board.findWidgetForNode(asm).getLayoutBounds();
            report.append("Assembler: ").append(b.cardBounds.width()).append('x').append(b.cardBounds.height()).append(", input tiles ").append(b.ports(CoreModelTypes.Side.INPUT).size()).append(", output tiles ").append(b.ports(CoreModelTypes.Side.OUTPUT).size()).append(", power tile ").append(!b.powerTileBounds.isEmpty()).append(" (expected 300 wide, 2, 2, true)\n");
            var wire = ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.getConnections().get(0));
            report.append("Wire ends on the card edges: ").append(wire.x1() == mac.posX + W && wire.x2() == asm.posX).append(" (expected true)\n");
        }, (board, pictures) -> {
            pictures.add(picture(out, "tiles"));
            zoomFarOut(board);
            pictures.add(picture(out, "tiles-far"));
        }, report);
    }

    /** A fixed supply of Raw Iron into two Macerators whose Crushed Iron goes to a fixed drain, with the Overview open: the tiles' sizes, their wires and the Overview's rows. */
    private static String nonrecipe(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 2, 0, 0, "minecraft:raw_iron", "gtceu:crushed_iron_ore");
        double tileY = CoreModelNode.CARD_HEAD + CoreModelNode.TILE_H / 2.0 - CoreModelNode.SUPPLY_TILE_H / 2.0;
        CoreModelNode source = supplyTile(g, mac.inputs.get(0), CoreModelTypes.Supply.FIXED_RATE, -CoreModelNode.SUPPLY_TILE_W - 80, tileY);
        CoreModelNode drain = supplyTile(g, mac.outputs.get(0), CoreModelTypes.Supply.FIXED_DRAIN, W + 80, tileY);
        g.addConnection(source.id, 0, mac.id, 0);
        g.addConnection(mac.id, 0, drain.id, 0);
        StringBuilder report = new StringBuilder();
        return onTempPage("Check: non-recipe tiles", g, board -> {
            board.dock.show(ClientGuiDock.Tab.OVERVIEW);
            board.actionHandler.fitToView();
        }, board -> {
            for (CoreModelNode n : List.of(source, drain)) {
                var b = board.findWidgetForNode(n).getLayoutBounds();
                report.append(n.getSupplyMode()).append(" tile: ").append(b.cardBounds.width()).append('x').append(b.cardBounds.height()).append(", slots in ").append(b.ports(CoreModelTypes.Side.INPUT).size()).append(", out ").append(b.ports(CoreModelTypes.Side.OUTPUT).size()).append(", flow ").append(fmt("%.2f/s", CoreSolver.tileFlow(g, n))).append('\n');
            }
            report.append("Expected: both 112x30; the source has 1 output slot, the drain 1 input slot; both 0.40/s\n");
            var in = ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.getConnections().get(0));
            var outWire = ClientRender.Wires.resolveWireEndpointsForWidgets(g, board::findWidgetForNode, g.getConnections().get(1));
            report.append("Wires on the tile edges: ").append(in.x1() == source.posX + CoreModelNode.SUPPLY_TILE_W && outWire.x2() == drain.posX).append(" (expected true)\n");
            var summary = CoreSolverSummary.computeSummaryPreservingEfficiencies(g);
            report.append("Inputs: ").append(rows(summary.rawInputs())).append(" (expected Raw Iron 0.40/s)\n");
            report.append("Outputs: ").append(rows(summary.netOutputs())).append(" (expected Crushed Iron Ore 0.40/s)\n");
            report.append("Used inside: ").append(rows(summary.usedInside())).append(" (expected none)\n");
        }, (board, pictures) -> pictures.add(picture(out, "nonrecipe")), report);
    }

    /** A source or drain junction of one item at a fixed 0.4/s. */
    private static CoreModelNode supplyTile(CoreModelGraph g, CoreModelRecipe.Stack item, CoreModelTypes.Supply mode, double x, double y) {
        CoreModelNode n = CoreModelNode.createJunction(x, y);
        n.bindJunctionIngredient(item);
        n.setTargetBatchAmount(0.0);
        n.setSupplyMode(mode);
        if (mode == CoreModelTypes.Supply.FIXED_RATE) { n.setExternalSupplyRate(0.4); }
        else { n.setExternalDrainRate(0.4); }
        g.addNode(n);
        return n;
    }

    /** Overview rows as "Raw Iron 0.40/s". */
    private static List<String> rows(Map<CoreModelRecipe.Stack, Double> rates) { return rates.entrySet().stream().map(e -> e.getKey().getDisplayName() + " " + fmt("%.2f/s", e.getValue())).toList(); }

    // ---- Helpers ----
    /** Zooms the board to 0.25 round the window's middle, where cards show only their machine and count. */
    private static void zoomFarOut(ClientGuiScreen board) throws Exception {
        double[] view = get(() -> new double[]{board.panX, board.panY, board.zoom});
        onGame(() -> {
            double cx = board.width / 2.0, cy = board.height / 2.0, scale = 0.25 / view[2];
            board.setZoom(0.25);
            board.setPanX(cx - (cx - view[0]) * scale);
            board.setPanY(cy - (cy - view[1]) * scale);
        });
        Thread.sleep(400);
    }

    /** Opens the calculator on a temporary page, runs the steps a few frames apart, then puts everything back. */
    private static String onTempPage(String title, CoreModelGraph graph, Step setup, Step read, Shots shots, StringBuilder report) throws Exception {
        Minecraft mc = Minecraft.getInstance();
        var pages = CoreStorage.getInstance().pageManager;
        Object[] before = new Object[2];
        CoreStoragePages.Page temp = new CoreStoragePages.Page(UUID.randomUUID().toString(), title + " (temporary)", graph);
        try {
            onGame(() -> {
                before[0] = mc.screen;
                before[1] = pages.getActivePageIndex();
                pages.addPage(temp);
                ClientGuiScreen.openScreen(mc.screen instanceof ClientGuiScreen open ? open.previousScreen : mc.screen);
            });
            Thread.sleep(400);
            onGame(() -> setup.run(board()));
            Thread.sleep(800);
            onGame(() -> read.run(board()));
            var pictures = new ArrayList<String>();
            shots.take(get(ClientCheck::board), pictures);
            return "OK: pictures " + String.join(", ", pictures) + "\n" + report;
        } finally {
            onGame(() -> {
                pages.removePage(temp);
                pages.cleanupOrphanSubpages();
                pages.switchPage((int) before[1]);
                if (before[0] instanceof ClientGuiScreen open) ClientGuiScreen.openScreen(open.previousScreen);
                else mc.setScreen((Screen) before[0]);
            });
        }
    }

    private static ClientGuiScreen board() {
        if (Minecraft.getInstance().screen instanceof ClientGuiScreen board) return board;
        throw new IllegalStateException("the calculator did not open");
    }

    private static CoreModelNode machine(CoreModelGraph g, String machine, String name, double count, double x, double y, String in, String out) {
        CoreModelNode n = CoreModelNode.create(id(machine), name, 100, 30, CoreModelTypes.Voltage.LV);
        n.addInput(CoreModelRecipe.Stack.item(id(in), in, 1));
        n.addOutput(CoreModelRecipe.Stack.item(id(out), out, 1));
        n.setMachineCount(count);
        n.setPos(x, y);
        g.addNode(n);
        return n;
    }

    /** Moves the real mouse over a board position, so hover effects show in the next picture. */
    private static void pointAt(ClientGuiScreen board, double canvasX, double canvasY) throws Exception {
        onGame(() -> {
            var window = Minecraft.getInstance().getWindow();
            double x = board.viewportTransform.toGameX(board.toScreenX(canvasX)) * window.getGuiScale();
            double y = board.viewportTransform.toGameY(board.toScreenY(canvasY)) * window.getGuiScale();
            GLFW.glfwSetCursorPos(window.getWindow(), x, y);
        });
    }

    /** Saves what the game window showed in its last frame. */
    private static String picture(Path out, String name) throws Exception {
        Path file = out.resolve(name + ".png");
        try (NativeImage image = get(() -> Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget()))) { image.writeToFile(file); }
        return file.toString();
    }

    private interface Step { void run(ClientGuiScreen board) throws Exception; }
    private interface Shots { void take(ClientGuiScreen board, List<String> pictures) throws Exception; }
    private interface Action { void run() throws Exception; }
    /** Runs on the game's main thread and waits for it. */
    private static void onGame(Action action) throws Exception { get(() -> { action.run(); return null; }); }

    private static <T> T get(Callable<T> task) throws Exception {
        try { return Minecraft.getInstance().submit(() -> { try { return task.call(); } catch (Exception e) { throw new CompletionException(e); } }).get(20, TimeUnit.SECONDS); }
        catch (ExecutionException e) { throw e.getCause() instanceof Exception inner ? inner : e; }
    }
}
