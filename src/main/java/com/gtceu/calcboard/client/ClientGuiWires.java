package com.gtceu.calcboard.client;
import com.gtceu.calcboard.compat.CompatSteam;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.viewer.Viewer;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Build;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import java.util.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraftforge.common.MinecraftForge;
import static com.gtceu.calcboard.core.CoreUtil.clamp;
import static com.gtceu.calcboard.client.ClientGui.Safety.*;
public final class ClientGuiWires {
    private ClientGuiWires() {}

    /** The stack in a slot, or null when the slot does not exist. */
    private static CoreModelRecipe.Stack stackAt(CoreModelNode node, Side side, int idx) {
        List<CoreModelRecipe.Stack> stacks = side == Side.INPUT ? node.inputs : node.outputs;
        return idx >= 0 && idx < stacks.size() ? stacks.get(idx) : null;
    }

    /** Dropping a wire dragged from several selected slots at once. */
    public static final class Bundle {
        private Bundle() {}

        static void handleBundleDrop(double canvasMouseX, double canvasMouseY, ClientGuiCard wireStartNode, ClientGuiScreen screen) {
            var bundlePorts = new HashSet<ClientGui.PortRef>(screen.selectionModel.selectedPorts);
            CoreModelBox targetBox = findTargetBox(canvasMouseX, canvasMouseY, screen.getGraph());
            if (targetBox != null) { handleBundleConnectToBox(targetBox, bundlePorts, screen); }
            else {
                ClientGuiCard targetWidget = null;
                for (ClientGuiCard w : screen.nodeWidgets) {
                    if (w != wireStartNode && w.isPointInside(canvasMouseX, canvasMouseY)) {
                        targetWidget = w;
                        break;
                    }
                }
                if (targetWidget != null) { handleBundleConnectToNode(targetWidget, bundlePorts, screen); }
                else { handleBundleCreateJunctions(canvasMouseX, canvasMouseY, bundlePorts, screen); }
            }
            screen.selectionModel.clearPorts();
        }

        private static CoreModelBox findTargetBox(double canvasMouseX, double canvasMouseY, CoreModelGraph graph) {
            if (graph == null) return null;
            for (CoreModelBox f : graph.getBoxes()) {
                if (canvasMouseX >= f.posX && canvasMouseX <= f.posX + f.width && canvasMouseY >= f.posY && canvasMouseY <= f.posY + f.height) { return f; }
            }
            return null;
        }

        /** Dropped on empty canvas: one junction per slot, stacked in the slots' top-to-bottom order. */
        private static void handleBundleCreateJunctions(double canvasX, double canvasY, Set<ClientGui.PortRef> ports, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null || ports.isEmpty()) return;
            var createdNodes = new ArrayList<CoreModelNode>();
            var createdEdges = new ArrayList<CoreModelGraph.ConnectionEdge>();
            var sortedPorts = new ArrayList<ClientGui.PortRef>(ports);
            sortedPorts.sort(Comparator.<ClientGui.PortRef>comparingDouble(p -> {
                        CoreModelNode n = graph.findNodeById(p.nodeId());
                        return n != null ? n.posY : 0.0;
                    })
                    .thenComparing(ClientGui.PortRef::nodeId)
                    .thenComparingInt(ClientGui.PortRef::portIndex));
            int count = sortedPorts.size();
            double startY = canvasY - ((count - 1) * 36.0 / 2.0);
            screen.clearSelection();
            for (int i = 0; i < count; i++) {
                ClientGui.PortRef pref = sortedPorts.get(i);
                CoreModelNode srcNode = graph.findNodeById(pref.nodeId());
                CoreModelRecipe.Stack stack = srcNode == null ? null : stackAt(srcNode, pref.side(), pref.portIndex());
                if (stack == null) continue;
                CoreModelNode junction = CoreModelNode.createJunction(canvasX - 16, startY + (i * 36.0) - 16);
                junction.bindJunctionIngredient(stack);
                graph.addNode(junction);
                CoreModelGraph.ConnectionEdge edge = pref.side() == Side.INPUT ? new CoreModelGraph.ConnectionEdge(junction.id, 0, srcNode.id, pref.portIndex()) : new CoreModelGraph.ConnectionEdge(srcNode.id, pref.portIndex(), junction.id, 0);
                graph.addConnection(edge);
                createdNodes.add(junction);
                createdEdges.add(edge);
            }
            if (!createdNodes.isEmpty()) {
                screen.rebuildWidgets();
                for (CoreModelNode junction : createdNodes) { screen.selectNode(junction.id, Toggle.ON); }
                screen.recordCommand(new CoreHistory.AddNodes(createdNodes, createdEdges, "Create " + count + " Junction Hubs"));
                screen.markSummaryDirty();
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.bundle_junctions_created", count));
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            }
        }

        /** Wires each slot to a free match in the box; unmatched outputs get a new recipe if one uses them. */
        private static boolean handleBundleConnectToBox(CoreModelBox box, Set<ClientGui.PortRef> ports, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null || ports.isEmpty()) return false;
            var boxNodes = new ArrayList<CoreModelNode>(box.getEnclosedNodes(graph));
            if (boxNodes.isEmpty()) {
                for (String nid : box.containedNodeIds) {
                    CoreModelNode n = graph.findNodeById(nid);
                    if (n != null && !n.isJunction()) boxNodes.add(n);
                }
            }
            if (boxNodes.isEmpty()) return false;
            CoreModelNode templateNode = boxNodes.stream().filter(n -> !n.isJunction()).findFirst().orElse(boxNodes.get(0));
            double origBoxX = box.posX;
            double origBoxY = box.posY;
            double origBoxW = box.width;
            double origBoxH = box.height;
            // New recipes go below the lowest card.
            double curMaxY = -Double.MAX_VALUE;
            for (CoreModelNode n : boxNodes) {
                double nh = n.getCardHeight() > 0 ? n.getCardHeight() : (n.isJunction() ? 32 : 160);
                curMaxY = Math.max(curMaxY, n.posY + nh);
            }
            curMaxY = curMaxY <= -100000 ? box.posY + CoreModelBox.HEADER_HEIGHT + 16 : curMaxY + 16;
            double targetPosX = boxNodes.isEmpty() ? box.posX + 16.0 : boxNodes.get(0).posX;
            var createdNodes = new ArrayList<CoreModelNode>();
            var createdEdges = new ArrayList<CoreModelGraph.ConnectionEdge>();
            var subCmds = new ArrayList<CoreHistory.Command>();
            int connectedCount = 0;
            boolean shiftDown = ClientGui.Safety.isShiftDown();
            for (ClientGui.PortRef pref : ports) {
                CoreModelNode srcNode = graph.findNodeById(pref.nodeId());
                if (srcNode == null) continue;
                List<CoreModelRecipe.Stack> srcStacks = pref.side() == Side.INPUT ? srcNode.inputs : srcNode.outputs;
                if (pref.portIndex() >= srcStacks.size()) continue;
                int linked = 0;
                for (CoreModelNode tn : boxNodes) {
                    if (tn.id.equals(srcNode.id)) continue;
                    linked = linkFirstMatch(graph, screen, srcNode, pref.portIndex(), pref.side(), tn, null, shiftDown ? Toggle.ON : Toggle.OFF, subCmds);
                    if (linked > 0) break;
                }
                if (linked == 0 && pref.side() == Side.OUTPUT) { linked = spawnAndConnectRecipe(srcNode, pref.portIndex(), srcStacks.get(pref.portIndex()), templateNode, targetPosX, curMaxY, box, boxNodes, graph, shiftDown ? Toggle.ON : Toggle.OFF, subCmds, createdNodes, createdEdges); }
                connectedCount += linked;
            }
            if (!createdNodes.isEmpty()) {
                box.recomputeBounds(boxNodes, CoreModelBox.DEFAULT_PADDING);
                if (origBoxX != box.posX || origBoxY != box.posY || origBoxW != box.width || origBoxH != box.height) { subCmds.add(new CoreHistory.ResizeBox(box.id, origBoxX, origBoxY, origBoxW, origBoxH, box.posX, box.posY, box.width, box.height, "Auto-fit Frame")); }
                screen.rebuildWidgets();
                subCmds.add(0, new CoreHistory.AddNodes(createdNodes, createdEdges, "Spawn " + createdNodes.size() + " Missing Recipes"));
            }
            if (!subCmds.isEmpty()) {
                screen.recordCommand(new CoreHistory.Compound(subCmds, "Batch connect " + connectedCount + " wires to " + box.title));
                screen.markSummaryDirty();
                for (ClientGuiCard nw : screen.nodeWidgets) { nw.invalidateCache(); }
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.bundle_frame_connected", connectedCount, box.title));
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
            }
            return connectedCount > 0 || !createdNodes.isEmpty();
        }

        /** Wires the slot to tn's first free matching slot. Returns 1 if wired. tnWidget may be null. */
        private static int linkFirstMatch(CoreModelGraph graph, ClientGuiScreen screen, CoreModelNode src, int portIdx, Side srcSide, CoreModelNode tn, ClientGuiCard tnWidget, Toggle shiftDown, List<CoreHistory.Command> subCmds) {
            CoreModelRecipe.Stack srcStack = (srcSide == Side.INPUT ? src.inputs : src.outputs).get(portIdx);
            List<CoreModelRecipe.Stack> tnStacks = srcSide == Side.INPUT ? tn.outputs : tn.inputs;
            for (int i = 0; i < tnStacks.size(); i++) {
                if (srcSide == Side.INPUT) {
                    if (Connection.matchesIngredient(tnStacks.get(i), srcStack) && !Connection.isAlreadyConnected(graph, tn.id, i, src.id, portIdx)) {
                        linkWire(graph, tn, i, src, portIdx, shiftDown, screen.findWidgetForNode(src), subCmds);
                        return 1;
                    }
                } else if (Connection.matchesIngredient(srcStack, tnStacks.get(i)) && !Connection.isAlreadyConnected(graph, src.id, portIdx, tn.id, i)) {
                    linkWire(graph, src, portIdx, tn, i, shiftDown, tnWidget != null ? tnWidget : screen.findWidgetForNode(tn), subCmds);
                    return 1;
                }
            }
            return 0;
        }

        /** Adds the wire; with Shift the receiving machine count is set to use exactly what arrives. */
        private static CoreModelGraph.ConnectionEdge linkWire(CoreModelGraph graph, CoreModelNode from, int outIdx, CoreModelNode to, int inIdx, Toggle shiftDown, ClientGuiCard toWidget, List<CoreHistory.Command> subCmds) {
            CoreModelGraph.ConnectionEdge edge = new CoreModelGraph.ConnectionEdge(from.id, outIdx, to.id, inIdx);
            graph.addConnection(edge);
            Double oldMachineCount = shiftDown == Toggle.ON ? to.getMachineCount() : null;
            Double newMachineCount = null;
            if (shiftDown == Toggle.ON) {
                double matchedCount = CoreSolverBalance.calculateConsumerMatchCount(graph, from, outIdx, to, inIdx);
                newMachineCount = matchedCount;
                to.setMachineCount(matchedCount);
                if (toWidget != null) {
                    toWidget.invalidateCache();
                    toWidget.invalidateCache();
                }
            }
            subCmds.add(new CoreHistory.ConnectWire(edge, shiftDown == Toggle.ON ? to.id : null, oldMachineCount, newMachineCount));
            return edge;
        }

        private static int spawnAndConnectRecipe(CoreModelNode srcNode, int srcPortIdx, CoreModelRecipe.Stack srcOut, CoreModelNode templateNode, double targetPosX, double curMaxY, CoreModelBox box, List<CoreModelNode> boxNodes, CoreModelGraph graph, Toggle shiftDown, List<CoreHistory.Command> subCmds, List<CoreModelNode> createdNodes, List<CoreModelGraph.ConnectionEdge> createdEdges) {
            CoreModelRecipe.Searchable sr = ClientSearch.findRecipeForInput(templateNode, srcOut.id);
            if (sr == null || sr.recipe() == null) return 0;
            CoreModelNode newNode = Viewer.getActiveAdapter().convertToNode(sr.recipe());
            if (newNode == null) return 0;
            // Same machine settings as the template.
            if (templateNode.getMachineIcon() != null) newNode.setMachineIcon(templateNode.getMachineIcon());
            newNode.setMultiblock(templateNode.isMultiblock() ? Build.MULTIBLOCK : Build.SINGLEBLOCK);
            newNode.setTargetTier(templateNode.getTargetTier());
            newNode.setSteamMode(templateNode.getSteamMode());
            newNode.setOverclockMode(templateNode.getOverclockMode());
            newNode.setParallel(templateNode.getParallel());
            newNode.getAddons().clear();
            for (var addon : templateNode.getAddons()) { if (addon != null) newNode.getAddons().add(addon.copy()); }
            newNode.properties.copyFrom(templateNode.properties);
            newNode.properties.set(CoreModelProps.SHARED_GROUP, "");
            newNode.posX = targetPosX;
            newNode.posY = curMaxY;
            graph.addNode(newNode);
            box.addNode(newNode.id);
            boxNodes.add(newNode);
            createdNodes.add(newNode);
            for (int inIdx = 0; inIdx < newNode.inputs.size(); inIdx++) {
                if (Connection.matchesIngredient(srcOut, newNode.inputs.get(inIdx))) {
                    createdEdges.add(linkWire(graph, srcNode, srcPortIdx, newNode, inIdx, shiftDown, null, subCmds));
                    return 1;
                }
            }
            return 0;
        }

        private static void handleBundleConnectToNode(ClientGuiCard targetWidget, Set<ClientGui.PortRef> ports, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null || ports.isEmpty()) return;
            CoreModelNode tn = targetWidget.node;
            var subCmds = new ArrayList<CoreHistory.Command>();
            int connectedCount = 0;
            boolean shiftDown = Screen.hasShiftDown();
            for (ClientGui.PortRef pref : ports) {
                CoreModelNode srcNode = graph.findNodeById(pref.nodeId());
                if (srcNode == null || srcNode.id.equals(tn.id)) continue;
                Side side = pref.side();
                int idx = pref.portIndex();
                List<CoreModelRecipe.Stack> srcStacks = side == Side.INPUT ? srcNode.inputs : srcNode.outputs;
                if (idx >= srcStacks.size()) continue;
                if (tn.isJunction()) {
                    // A junction takes the slot's ingredient.
                    tn.bindJunctionIngredient(srcStacks.get(idx));
                    CoreModelGraph.ConnectionEdge edge = side == Side.INPUT ? new CoreModelGraph.ConnectionEdge(tn.id, 0, srcNode.id, idx) : new CoreModelGraph.ConnectionEdge(srcNode.id, idx, tn.id, 0);
                    if (!Connection.isAlreadyConnected(graph, edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex())) {
                        graph.addConnection(edge);
                        subCmds.add(new CoreHistory.ConnectWire(edge));
                        connectedCount++;
                    }
                }
                else { connectedCount += linkFirstMatch(graph, screen, srcNode, idx, side, tn, targetWidget, shiftDown ? Toggle.ON : Toggle.OFF, subCmds); }
            }
            if (!subCmds.isEmpty()) {
                screen.recordCommand(new CoreHistory.Compound(subCmds, "Batch connect " + connectedCount + " wires to " + tn.name));
                screen.markSummaryDirty();
                targetWidget.invalidateCache();
                for (ClientGuiCard nw : screen.nodeWidgets) { nw.invalidateCache(); }
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.bundle_node_connected", connectedCount, tn.name));
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            }
        }
    }

    /** Dropping a wire dragged from one slot. */
    public static final class Single {
        private Single() {}

        /** Wires to the slot the wire snapped to, else into the Box under the mouse, else opens recipe search when let go off every card. */
        static void handleSingleWireDrop(Interaction wire, double canvasMouseX, double canvasMouseY, ClientGuiScreen screen, CoreModelGraph graph, ClientGuiCanvas.QuickAdd quickAddMarkerHandler) {
            Interaction.Taker target = wire.target(canvasMouseX, canvasMouseY);
            boolean connected = target != null;
            if (connected) { connectWire(wire.wireStartNode, wire.wireStartPortIdx, wire.wireStartSide, target.card(), target.index(), graph, screen); }
            if (!connected && graph != null) { connected = tryDropWireOnBox(wire.wireStartNode, wire.wireStartPortIdx, wire.wireStartSide, canvasMouseX, canvasMouseY, graph, screen); }
            if (!connected && screen.dialogManager.searchDialog != null && screen.nodeWidgets.stream().noneMatch(w -> w.isPointInside(canvasMouseX, canvasMouseY))) { handleContextualWireDrag(wire.wireStartNode, wire.wireStartPortIdx, wire.wireStartSide, canvasMouseX, canvasMouseY, screen, quickAddMarkerHandler); }
            screen.selectionModel.clearPorts();
        }

        /**
         * Wires the dragged slot to a slot on another card. With Shift the other card's machine count is set to
         * match: as consumer when the drag started on an output, as producer when it started on an input.
         */
        private static void connectWire(ClientGuiCard startWidget, int startIdx, Side startSide, ClientGuiCard targetWidget, int targetIdx, CoreModelGraph graph, ClientGuiScreen screen) {
            if (startIdx < 0 || targetIdx < 0) return;
            CoreModelNode fromNode = startSide == Side.INPUT ? targetWidget.node : startWidget.node;
            CoreModelNode toNode = startSide == Side.INPUT ? startWidget.node : targetWidget.node;
            int outIdx = startSide == Side.INPUT ? targetIdx : startIdx;
            int inIdx = startSide == Side.INPUT ? startIdx : targetIdx;
            bindJunctionStacks(fromNode, toNode, outIdx, inIdx);
            alignAlternativeFluids(fromNode, toNode, outIdx, inIdx, targetWidget, startWidget);
            CoreModelGraph.ConnectionEdge newEdge = new CoreModelGraph.ConnectionEdge(fromNode.id, outIdx, toNode.id, inIdx);
            graph.addConnection(newEdge);
            boolean shiftDown = ClientGui.Safety.isShiftDown();
            CoreModelNode adjusted = targetWidget.node;
            Double oldMachineCount = shiftDown ? adjusted.getMachineCount() : null;
            Double newMachineCount = null;
            if (shiftDown && outIdx < fromNode.outputs.size() && inIdx < toNode.inputs.size()) {
                double matchedCount = startSide == Side.INPUT ? CoreSolverBalance.calculateProducerMatchCount(graph, fromNode, outIdx, toNode, inIdx) : CoreSolverBalance.calculateConsumerMatchCount(graph, fromNode, outIdx, toNode, inIdx);
                newMachineCount = matchedCount;
                adjusted.setMachineCount(matchedCount);
                targetWidget.invalidateCache();
                targetWidget.invalidateCache();
                ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.shift_connect_matched", adjusted.name, ClientGuiEditors.Count.formatCount(matchedCount)));
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
            }
            else { playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F); }
            screen.recordCommand(new CoreHistory.ConnectWire(newEdge, shiftDown ? adjusted.id : null, oldMachineCount, newMachineCount));
            screen.markSummaryDirty();
            MinecraftForge.EVENT_BUS.post(new CoreModelTypes.Events.Graph.WireConnected(graph, newEdge, shiftDown ? Toggle.ON : Toggle.OFF));
        }

        public static void bindJunctionStacks(CoreModelNode fromNode, CoreModelNode toNode, int outIdx, int inIdx) {
            if (fromNode.isJunction() && inIdx >= 0 && inIdx < toNode.inputs.size()) { fromNode.bindJunctionIngredient(toNode.inputs.get(inIdx)); }
            else if (toNode.isJunction() && outIdx >= 0 && outIdx < fromNode.outputs.size()) { toNode.bindJunctionIngredient(fromNode.outputs.get(outIdx)); }
        }

        public static void alignAlternativeFluids(CoreModelNode fromNode, CoreModelNode toNode, int outIdx, int inIdx, ClientGuiCard w1, ClientGuiCard w2) {
            CoreModelRecipe.Stack outStack = stackAt(fromNode, Side.OUTPUT, outIdx);
            CoreModelRecipe.Stack inStack = stackAt(toNode, Side.INPUT, inIdx);
            if (outStack == null || inStack == null) return;
            // A dynamo that can run as a boiler accepts any boiling fluid.
            boolean boiler = inStack.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(toNode);
            if (boiler) { inStack.setAlternatives(CompatSteam.Recipes.getAllBoilingFluidInputs()); }
            if (Connection.matchesIngredient(outStack, inStack)) {
                if (inStack.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(toNode)) { CompatSteam.Recipes.updateBoilerFluidRecipe(toNode, inStack.id); }
                if (w1 != null) w1.invalidateCache();
                if (w2 != null) w2.invalidateCache();
            }
        }

        /** Dropped on nothing: opens recipe search for the slot, or with Ctrl the small junction / drain / void popup. */
        private static void handleContextualWireDrag(ClientGuiCard wireStartNode, int wireStartPortIdx, Side wireStartSide, double canvasMouseX, double canvasMouseY, ClientGuiScreen screen, ClientGuiCanvas.QuickAdd quickAddMarkerHandler) {
            CoreModelNode srcNode = wireStartNode.node;
            boolean shiftDown = ClientGui.Safety.isShiftDown();
            CoreModelRecipe.Stack stack = stackAt(srcNode, wireStartSide, wireStartPortIdx);
            if (ClientGui.Safety.isControlDown()) { quickAddMarkerHandler.triggerContextualMarker(canvasMouseX, canvasMouseY, srcNode, wireStartPortIdx, wireStartSide, stack, shiftDown ? Toggle.ON : Toggle.OFF); }
            else { screen.dialogManager.searchDialog.openForContextualWire(srcNode, wireStartPortIdx, wireStartSide, stack, canvasMouseX, canvasMouseY, shiftDown ? Toggle.ON : Toggle.OFF); }
        }

        /** Dropped inside a box: wires into it like a bundle. */
        private static boolean tryDropWireOnBox(ClientGuiCard wireStartNode, int wireStartPortIdx, Side wireStartSide, double canvasMouseX, double canvasMouseY, CoreModelGraph graph, ClientGuiScreen screen) {
            if (wireStartPortIdx < 0) return false;
            CoreModelBox targetBox = null;
            for (int i = graph.getBoxes().size() - 1; i >= 0 && targetBox == null; i--) {
                CoreModelBox f = graph.getBoxes().get(i);
                if (f != null && f.isPointInside(canvasMouseX, canvasMouseY)) { targetBox = f; }
            }
            if (targetBox == null) return false;
            CoreModelNode srcNode = wireStartNode.node;
            var singlePortSet = Collections.singleton(new ClientGui.PortRef(srcNode.id, wireStartSide, wireStartPortIdx));
            return Bundle.handleBundleConnectToBox(targetBox, singlePortSet, screen);
        }
    }

    public static final class Connection {
        private Connection() {}

        /** Same ingredient, or a shared alternative; a matching alternative becomes the selected one. */
        public static boolean matchesIngredient(CoreModelRecipe.Stack out, CoreModelRecipe.Stack in) {
            if (out == null || in == null) return false;
            if (out.id.equals(in.id)) return true;
            if (in.alternatives != null && in.alternatives.contains(out.id)) {
                in.selectAlternative(out.id);
                return true;
            }
            if (out.alternatives != null && out.alternatives.contains(in.id)) {
                out.selectAlternative(in.id);
                return true;
            }
            if (in.alternatives != null && out.alternatives != null) {
                for (ResourceLocation alt : in.alternatives) {
                    if (out.alternatives.contains(alt)) {
                        in.selectAlternative(alt);
                        out.selectAlternative(alt);
                        return true;
                    }
                }
            }
            return false;
        }

        /**
         * Whether a wire dropped from this output onto this input is made and kept: not wired yet, and the same ingredient
         * (or an alternative, both stress, or any boiling fluid into a boiler-capable dynamo). A junction end is rebound to
         * the other end's ingredient when the wire is made, so an unwired junction takes anything. The glow while a wire is
         * held and the drop both use this.
         */
        public static boolean canWire(CoreModelGraph graph, CoreModelNode from, int outIdx, CoreModelNode to, int inIdx) {
            if (from == to || isAlreadyConnected(graph, from.id, outIdx, to.id, inIdx)) return false;
            CoreModelRecipe.Stack out = stackAt(from, Side.OUTPUT, outIdx), in = stackAt(to, Side.INPUT, inIdx);
            // The same order as Single.bindJunctionStacks: the output end rebinds first.
            if (from.isJunction() && in != null) return unwired(graph, from) || out == null || fits(out, in, to);
            if (to.isJunction() && out != null) return unwired(graph, to) || in == null || fits(out, in, to);
            return out == null || in == null ? from.isJunction() && to.isJunction() : fits(out, in, to);
        }

        private static boolean unwired(CoreModelGraph graph, CoreModelNode node) { return graph.getConnections().stream().noneMatch(e -> e.fromNodeId().equals(node.id) || e.toNodeId().equals(node.id)); }

        /** matchesIngredient without picking the alternative, plus stress and the boiler case. */
        private static boolean fits(CoreModelRecipe.Stack out, CoreModelRecipe.Stack in, CoreModelNode to) {
            if (out.isFluid() != in.isFluid()) return false;
            if (Objects.equals(out.id, in.id) || (out.isStressUnit() && in.isStressUnit()) || in.alternatives.contains(out.id) || out.alternatives.contains(in.id) || in.alternatives.stream().anyMatch(out.alternatives::contains)) return true;
            return in.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(to) && CompatSteam.Recipes.getAllBoilingFluidInputs().contains(out.id);
        }

        public static boolean isAlreadyConnected(CoreModelGraph graph, String fromNodeId, int outIdx, String toNodeId, int inIdx) { return graph.getConnections().stream().anyMatch(e -> e.fromNodeId().equals(fromNodeId) && e.outputIndex() == outIdx && e.toNodeId().equals(toNodeId) && e.inputIndex() == inIdx); }
    }

    /** Mouse handling for slots and wires: starting and dropping drags, junctions, cutting, and priority. */
    public static class Interaction {
        /** How near (board pixels) the mouse must come to a slot's middle for the wire to snap to it from off its card. */
        private static final double SNAP_RADIUS = 18;
        public ClientGuiCard wireStartNode = null;
        public int wireStartPortIdx = -1;
        public Side wireStartSide = Side.OUTPUT;
        /** A slot that takes the wire in hand, and the cards they are on; worked out once when the drag starts. */
        public record Taker(ClientGuiCard card, int index) {}
        public final List<Taker> takers = new ArrayList<>();
        public final Set<ClientGuiCard> takerCards = new HashSet<>();
        private long lastWireClickTime = 0;
        private CoreModelGraph.ConnectionEdge lastClickedEdge = null;
        public boolean isDraggingWire() { return wireStartNode != null; }
        public void cancelWireDrag() { startWire(null, -1, Side.OUTPUT); }

        public void startWire(ClientGuiCard widget, int portIdx, Side side) {
            this.wireStartNode = widget;
            this.wireStartPortIdx = portIdx;
            this.wireStartSide = side;
            takers.clear();
            takerCards.clear();
        }

        /** The side the wire in hand plugs into. */
        public Side targetSide() { return wireStartSide == Side.INPUT ? Side.OUTPUT : Side.INPUT; }

        /** Every visible slot on another card that a single wire from the start slot could go to (bundles drop their own way). */
        private void findTakers(ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            if (graph == null || screen.selectionModel.selectedPorts.size() > 1) return;
            CoreModelNode start = wireStartNode.node;
            for (ClientGuiCard w : screen.nodeWidgets) {
                if (w == wireStartNode) continue;
                for (ClientGuiLayout.Bounds.PortBounds p : w.getLayoutBounds().ports(targetSide())) {
                    if (!(wireStartSide == Side.OUTPUT ? Connection.canWire(graph, start, wireStartPortIdx, w.node, p.portIndex()) : Connection.canWire(graph, w.node, p.portIndex(), start, wireStartPortIdx))) continue;
                    takers.add(new Taker(w, p.portIndex()));
                    takerCards.add(w);
                }
            }
        }

        /** The slot the wire goes to if let go here: the nearest taker within SNAP_RADIUS, else the nearest taker on the card under the mouse, else null. */
        public Taker target(double canvasX, double canvasY) {
            Taker best = null;
            double bestDist = Double.MAX_VALUE;
            for (Taker t : takers) {
                var p = t.card().getLayoutBounds().findPort(targetSide(), t.index());
                if (p == null) continue;
                double dist = Math.hypot(p.slotBounds().x() + p.slotBounds().width() / 2.0 - canvasX, p.slotBounds().y() + p.slotBounds().height() / 2.0 - canvasY);
                if ((dist <= SNAP_RADIUS || t.card().isPointInside(canvasX, canvasY)) && dist < bestDist) {
                    best = t;
                    bestDist = dist;
                }
            }
            return best;
        }

        public boolean handlePortClick(ClientGuiCard widget, double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen) {
            int outPortIdx = widget.getHoveredOutputPortIndex(canvasMouseX, canvasMouseY);
            if (outPortIdx >= 0) { return handleSlotClick(widget, outPortIdx, Side.OUTPUT, button, screen); }
            int inPortIdx = widget.getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
            if (inPortIdx >= 0) { return handleSlotClick(widget, inPortIdx, Side.INPUT, button, screen); }
            return false;
        }

        private boolean handleSlotClick(ClientGuiCard widget, int idx, Side side, int button, ClientGuiScreen screen) {
            if (button == 1) {
                if (side == Side.INPUT && ClientGui.Safety.isShiftDown()) {
                    // Shift+right-click on a loop input scales the loop to its steady state.
                    CoreModelGraph graph = screen.getGraph();
                    if (graph != null) {
                        var stats = graph.getInputPortStats(widget.node, idx);
                        if ((stats != null && stats.recirculating() == Toggle.ON) || CoreSolver.loopOf(graph, widget.node) != null) { screen.actionHandler.scaleLoopToSteadyState(widget.node.id); }
                    }
                    return true;
                }
                if (side == Side.OUTPUT && ClientGuiCard.isVoidToggleModifier()) {
                    widget.toggleOutputPortVoid(idx);
                    return true;
                }
                widget.handlePortRightClick(side, idx);
                return true;
            }
            if (button != 0) return false;
            String nodeId = widget.node.id;
            if (ClientGui.Safety.isControlDown()) {
                if (side == Side.INPUT) { screen.selectionModel.togglePort(nodeId, side, idx); }
                else { screen.dialogManager.openTargetOutputRateDialog(widget.node, idx); }
                return true;
            }
            if (ClientGui.Safety.isShiftDown()) {
                screen.selectionModel.selectPortRange(nodeId, side, idx);
                return true;
            }
            if (!screen.selectionModel.isPortSelected(nodeId, side, idx) || screen.selectionModel.selectedPorts.size() <= 1) {
                screen.selectionModel.clearPorts();
                screen.selectionModel.selectPort(nodeId, side, idx, Toggle.OFF);
            }
            startWire(widget, idx, side);
            findTakers(screen);
            return true;
        }

        /** Left double-click on a wire inserts a junction; right-click cuts it. */
        public boolean handleWireClick(double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen) {
            CoreModelGraph.ConnectionEdge edge = screen.wireRenderer.findHoveredWire(canvasMouseX, canvasMouseY, 8.0);
            if (edge == null) return false;
            CoreModelGraph graph = screen.getGraph();
            if (button == 0) {
                if (graph == null) return false;
                CoreModelNode fromNode = graph.findNodeById(edge.fromNodeId());
                CoreModelNode toNode = graph.findNodeById(edge.toNodeId());
                if (fromNode == null || toNode == null) return false;
                long now = System.currentTimeMillis();
                if (now - lastWireClickTime < 350 && edge.equals(lastClickedEdge)) {
                    insertJunctionNode(edge, fromNode, toNode, canvasMouseX, canvasMouseY, screen);
                    lastWireClickTime = 0;
                    lastClickedEdge = null;
                } else {
                    lastWireClickTime = now;
                    lastClickedEdge = edge;
                }
                return true;
            }
            if (button == 1) {
                if (graph == null) return false;
                graph.removeConnection(edge);
                screen.recordCommand(new CoreHistory.DisconnectWire(edge));
                screen.markSummaryDirty();
                ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.disconnect_wire"));
                playSound(SoundEvents.ITEM_BREAK, 1.2F);
                MinecraftForge.EVENT_BUS.post(new CoreModelTypes.Events.Graph.WireDisconnected(graph, edge));
                return true;
            }
            return false;
        }

        private void insertJunctionNode(CoreModelGraph.ConnectionEdge clickedEdge, CoreModelNode fromNode, CoreModelNode toNode, double canvasMouseX, double canvasMouseY, ClientGuiScreen screen) {
            CoreModelGraph graph = screen.getGraph();
            CoreModelNode junction = CoreModelNode.createJunction(canvasMouseX - 16, canvasMouseY - 16);
            if (clickedEdge.outputIndex() < fromNode.outputs.size()) { junction.bindJunctionIngredient(fromNode.outputs.get(clickedEdge.outputIndex())); }
            graph.addNode(junction);
            graph.removeConnection(clickedEdge);
            graph.addConnection(fromNode.id, clickedEdge.outputIndex(), junction.id, 0, clickedEdge.fixedFlowLimit(), clickedEdge.priority());
            graph.addConnection(junction.id, 0, toNode.id, clickedEdge.inputIndex(), clickedEdge.fixedFlowLimit(), clickedEdge.priority());
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            MinecraftForge.EVENT_BUS.post(new CoreModelTypes.Events.Graph.JunctionInserted(graph, clickedEdge, junction));
            clickSound();
        }

        /** Scrolling over a wire changes its priority (0 to 99). */
        public boolean handleWireScroll(double canvasMouseX, double canvasMouseY, double delta, ClientGuiScreen screen) {
            CoreModelGraph.ConnectionEdge hoveredEdge = screen.wireRenderer.findHoveredWire(canvasMouseX, canvasMouseY, 8.0);
            if (hoveredEdge == null) return false;
            CoreModelGraph graph = screen.getGraph();
            if (graph == null) return true;
            int currentPri = hoveredEdge.priority();
            int newPri = clamp(currentPri + (delta > 0 ? 1 : -1), 0, 99);
            if (newPri != currentPri) {
                graph.setConnectionPriority(hoveredEdge.fromNodeId(), hoveredEdge.outputIndex(), hoveredEdge.toNodeId(), hoveredEdge.inputIndex(), newPri);
                screen.markSummaryDirty();
                screen.wireRenderer.markDirty();
                ClientTutorial.INSTANCE.onWirePriorityChanged(hoveredEdge, newPri);
                clickSound((float) Math.min(2.0, 1.0 + (newPri * 0.05)));
                ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.priority_changed", String.valueOf(newPri)));
            }
            return true;
        }

        public boolean handleWireReleased(double mouseX, double mouseY, int button, ClientGuiScreen screen, ClientGuiCanvas.QuickAdd quickAddMarkerHandler) {
            if (wireStartNode == null || button != 0) return false;
            double canvasMouseX = screen.toCanvasX(mouseX);
            double canvasMouseY = screen.toCanvasY(mouseY);
            boolean isBundle = screen.selectionModel.hasSelectedPorts() && screen.selectionModel.isPortSelected(wireStartNode.node.id, wireStartSide, wireStartPortIdx) && screen.selectionModel.selectedPorts.size() > 1;
            if (isBundle) { Bundle.handleBundleDrop(canvasMouseX, canvasMouseY, wireStartNode, screen); }
            else { Single.handleSingleWireDrop(this, canvasMouseX, canvasMouseY, screen, screen.getGraph(), quickAddMarkerHandler); }
            cancelWireDrag();
            return true;
        }
    }
}
