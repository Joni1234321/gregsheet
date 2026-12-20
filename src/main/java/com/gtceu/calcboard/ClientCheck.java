package com.gtceu.calcboard;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;
/**
 * Checks run inside the game by dev/check.ps1, from the agent's thread: each one sets up a board, takes pictures of the game window and reports what it finds.
 * Test boards go on a temporary page that is removed afterwards, and the screen and page the user had come back, so their own pages are never touched.
 */
final class ClientCheck {
    private ClientCheck() {}

    static String run(String name, Path out) throws Exception {
        Files.createDirectories(out);
        return switch (name) {
            case "screenshot" -> "OK: " + picture(out, "screen");
            case "shared" -> shared(out);
            case "module" -> module(out);
            case "wires" -> wires(out);
            default -> "FAILED: no check called '" + name + "'. Checks: screenshot, shared, module, wires";
        };
    }

    /** Two LV Assembler recipes share one machine next to a Macerator of its own; pictures before and while hovering a tag, and the machine count the Overview uses. */
    private static String shared(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode a = machine(g, "gtceu:lv_assembler", "Circuit Board", 0.2, 0, 0, "gtceu:copper_plate", "gtceu:resistor");
        CoreModelNode b = machine(g, "gtceu:lv_assembler", "Vacuum Tube", 0.3, 0, 140, "gtceu:glass_tube", "gtceu:vacuum_tube");
        machine(g, "gtceu:lv_macerator", "Iron Dust", 0.4, 240, 60, "minecraft:iron_ingot", "gtceu:iron_dust");
        StringBuilder report = new StringBuilder();
        return onTempPage("Check: shared machine", g, board -> {
            board.selectNode(a.id, false);
            board.selectNode(b.id, true);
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
        CoreModelNode wash = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1, 200, 0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore");
        g.addConnection(mac.id, 0, wash.id, 0);
        StringBuilder report = new StringBuilder();
        return onTempPage("Check: module", g, board -> {
            board.selectNode(mac.id, false);
            board.selectNode(wash.id, true);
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

    /** A Macerator split into two Ore Washers: pictures as drawn, after a card moves (the wires must follow), in Right Angles with GT pipes, and with a wire hovered. */
    private static String wires(Path out) throws Exception {
        CoreModelGraph g = new CoreModelGraph();
        CoreModelNode mac = machine(g, "gtceu:lv_macerator", "Crushed Iron", 2, 0, 80, "minecraft:raw_iron", "gtceu:crushed_iron_ore");
        CoreModelNode a = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1, 240, 0, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore");
        CoreModelNode b = machine(g, "gtceu:lv_ore_washer", "Purified Iron", 1, 240, 160, "gtceu:crushed_iron_ore", "gtceu:purified_iron_ore");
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

    // ---- Helpers ----
    /** Puts the board on a temporary page and opens the calculator on it, runs the steps a few frames apart, then puts everything back however it ends. */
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
            List<String> pictures = new ArrayList<>();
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
        CoreModelNode n = CoreModelNode.create(ResourceLocation.tryParse(machine), name, 100, 30, CoreModelTypes.Voltage.LV);
        n.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse(in), in, 1));
        n.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse(out), out, 1));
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
