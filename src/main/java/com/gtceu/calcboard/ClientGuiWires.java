package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.common.MinecraftForge;

public final class ClientGuiWires {
    private ClientGuiWires() {}

    private static void playSound(SoundEvent sound, float pitch) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }

    /** The stack in a slot, or null when the slot does not exist. */
    private static ApiModelRecipe.Stack stackAt(ApiModelNode node, boolean isInput, int idx) {
        List<ApiModelRecipe.Stack> stacks = isInput ? node.getInputs() : node.getOutputs();
        return idx >= 0 && idx < stacks.size() ? stacks.get(idx) : null;
    }

    private static boolean isEmbeddedPanel(ApiModelBox frame) {
        return frame.isSharedMachineFrame() && frame.getViewMode() == ApiModelTypes.PoolView.EMBEDDED_PANEL;
    }

    /** Dropping a wire dragged from several selected slots at once. */
    public static final class Bundle {

        private Bundle() {}

        static void handleBundleDrop(double canvasMouseX, double canvasMouseY, ClientGuiNode wireStartNode, ClientGuiScreen screen) {
            Set<ClientGui.PortRef> bundlePorts = new HashSet<>(screen.getSelectedPorts());
            ApiModelBox targetFrame = findTargetFrame(canvasMouseX, canvasMouseY, screen.getGraph());
            if (targetFrame != null) {
                handleBundleConnectToFrame(targetFrame, bundlePorts, screen);
            } else {
                ClientGuiNode targetWidget = null;
                for (ClientGuiNode w : screen.getNodeWidgets()) {
                    if (w != wireStartNode && w.isPointInside(canvasMouseX, canvasMouseY)) {
                        targetWidget = w;
                        break;
                    }
                }
                if (targetWidget != null) {
                    handleBundleConnectToNode(targetWidget, bundlePorts, screen);
                } else {
                    handleBundleCreateJunctions(canvasMouseX, canvasMouseY, bundlePorts, screen);
                }
            }
            screen.clearPortSelection();
        }

        private static ApiModelBox findTargetFrame(double canvasMouseX, double canvasMouseY, ApiModelGraph graph) {
            if (graph == null) return null;
            for (ApiModelBox f : graph.getFrames()) {
                if (canvasMouseX >= f.getPosX() && canvasMouseX <= f.getPosX() + f.getWidth() &&
                        canvasMouseY >= f.getPosY() && canvasMouseY <= f.getPosY() + f.getHeight()) {
                    return f;
                }
            }
            return null;
        }

        /** Dropped on empty canvas: one junction per slot, stacked in the slots' top-to-bottom order. */
        private static void handleBundleCreateJunctions(double canvasX, double canvasY, Set<ClientGui.PortRef> ports, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || ports.isEmpty()) return;

            List<ApiModelNode> createdNodes = new ArrayList<>();
            List<ApiModelGraph.ConnectionEdge> createdEdges = new ArrayList<>();

            List<ClientGui.PortRef> sortedPorts = new ArrayList<>(ports);
            sortedPorts.sort(Comparator.<ClientGui.PortRef>comparingDouble(p -> {
                        ApiModelNode n = graph.findNodeById(p.nodeId());
                        return n != null ? n.getPosY() : 0.0;
                    })
                    .thenComparing(ClientGui.PortRef::nodeId)
                    .thenComparingInt(ClientGui.PortRef::portIndex));
            int count = sortedPorts.size();
            double startY = canvasY - ((count - 1) * 36.0 / 2.0);
            screen.clearSelection();

            for (int i = 0; i < count; i++) {
                ClientGui.PortRef pref = sortedPorts.get(i);
                ApiModelNode srcNode = graph.findNodeById(pref.nodeId());
                ApiModelRecipe.Stack stack = srcNode == null ? null : stackAt(srcNode, pref.isInput(), pref.portIndex());
                if (stack == null) continue;

                ApiModelNode junction = ApiModelNode.createReroute(canvasX - 16, startY + (i * 36.0) - 16);
                junction.bindRerouteIngredient(stack);
                graph.addNode(junction);
                ApiModelGraph.ConnectionEdge edge = pref.isInput()
                        ? new ApiModelGraph.ConnectionEdge(junction.getId(), 0, srcNode.getId(), pref.portIndex())
                        : new ApiModelGraph.ConnectionEdge(srcNode.getId(), pref.portIndex(), junction.getId(), 0);
                graph.addConnection(edge);
                createdNodes.add(junction);
                createdEdges.add(edge);
            }

            if (!createdNodes.isEmpty()) {
                screen.rebuildWidgets();
                for (ApiModelNode junction : createdNodes) {
                    screen.selectNode(junction.getId(), true);
                }
                screen.recordCommand(new ApiHistoryCommands.AddNodes(createdNodes, createdEdges, "Create " + count + " Junction Hubs"));
                screen.markSummaryDirty();
                ClientGuiWidgets.Notice.show(Component.literal("§a🔀 ").append(Component.translatable("gui.gtcalcboard.toast.bundle_junctions_created", count)));
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            }
        }

        /**
         * Wires each slot to a matching free slot in the box. Outputs with no match get a new recipe made like the
         * box's machines, when one uses that output.
         */
        private static boolean handleBundleConnectToFrame(ApiModelBox frame, Set<ClientGui.PortRef> ports, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || ports.isEmpty()) return false;

            List<ApiModelNode> frameNodes = new ArrayList<>(frame.getEnclosedNodes(graph));
            if (frameNodes.isEmpty()) {
                for (String nid : frame.getContainedNodeIds()) {
                    ApiModelNode n = graph.findNodeById(nid);
                    if (n != null && !n.isReroute()) frameNodes.add(n);
                }
            }
            if (frameNodes.isEmpty() && !frame.isSharedMachineFrame()) return false;

            ApiModelNode templateNode = frame.getFirstOperationalNode(graph);
            if (templateNode == null && !frameNodes.isEmpty()) templateNode = frameNodes.get(0);
            if (templateNode == null && frame.isSharedMachineFrame() && frame.getSharedMachineId() != null) {
                templateNode = ApiModelNode.create("Template", 1, 1, frame.getSharedTier() != null ? frame.getSharedTier() : ApiModelTypes.Voltage.LV);
                templateNode.setMachineIcon(frame.getSharedMachineId());
            }
            if (templateNode == null && frameNodes.isEmpty()) return false;

            double origFrameX = frame.getPosX();
            double origFrameY = frame.getPosY();
            double origFrameW = frame.getWidth();
            double origFrameH = frame.getHeight();

            // New recipes go below the lowest card.
            double curMaxY = -Double.MAX_VALUE;
            for (ApiModelNode n : frameNodes) {
                double nh = n.getCardHeight() > 0 ? n.getCardHeight() : (n.isReroute() ? 32 : 160);
                curMaxY = Math.max(curMaxY, n.getPosY() + nh);
            }
            curMaxY = curMaxY <= -100000 ? frame.getPosY() + ApiModelBox.HEADER_HEIGHT + 16 : curMaxY + 16;
            double targetPosX = frameNodes.isEmpty() ? frame.getPosX() + 16.0 : frameNodes.get(0).getPosX();

            List<ApiModelNode> createdNodes = new ArrayList<>();
            List<ApiModelGraph.ConnectionEdge> createdEdges = new ArrayList<>();
            List<ApiHistory.Command> subCmds = new ArrayList<>();
            int connectedCount = 0;
            boolean shiftDown = CalcBoardClient.Safety.isShiftDown();

            for (ClientGui.PortRef pref : ports) {
                ApiModelNode srcNode = graph.findNodeById(pref.nodeId());
                if (srcNode == null) continue;
                List<ApiModelRecipe.Stack> srcStacks = pref.isInput() ? srcNode.getInputs() : srcNode.getOutputs();
                if (pref.portIndex() >= srcStacks.size()) continue;

                int linked = 0;
                for (ApiModelNode tn : frameNodes) {
                    if (tn.getId().equals(srcNode.getId())) continue;
                    linked = linkFirstMatch(graph, screen, srcNode, pref.portIndex(), pref.isInput(), tn, null, shiftDown, subCmds);
                    if (linked > 0) break;
                }
                if (linked == 0 && !pref.isInput() && templateNode != null) {
                    linked = spawnAndConnectRecipe(srcNode, pref.portIndex(), srcStacks.get(pref.portIndex()), templateNode, targetPosX, curMaxY, frame, frameNodes, graph, shiftDown, subCmds, createdNodes, createdEdges);
                }
                connectedCount += linked;
            }

            if (!createdNodes.isEmpty()) {
                if (isEmbeddedPanel(frame)) {
                    frame.relayoutEmbeddedCards(screen.getGraph());
                } else {
                    frame.recomputeBounds(frameNodes, ApiModelBox.DEFAULT_PADDING);
                    if (origFrameX != frame.getPosX() || origFrameY != frame.getPosY() || origFrameW != frame.getWidth() || origFrameH != frame.getHeight()) {
                        subCmds.add(new ApiHistoryCommands.ResizeFrame(
                                frame.getId(), origFrameX, origFrameY, origFrameW, origFrameH, frame.getPosX(), frame.getPosY(), frame.getWidth(), frame.getHeight(), "Auto-fit Frame"
                        ));
                    }
                }
                screen.rebuildWidgets();
                subCmds.add(0, new ApiHistoryCommands.AddNodes(createdNodes, createdEdges, "Spawn " + createdNodes.size() + " Missing Recipes"));
            }

            if (!subCmds.isEmpty()) {
                screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, "Batch connect " + connectedCount + " wires to " + frame.getTitle()));
                screen.markSummaryDirty();
                for (ClientGuiNode nw : screen.getNodeWidgets()) {
                    nw.invalidateCache();
                }
                ClientGuiWidgets.Notice.show(Component.literal("§a🔗 ").append(
                        Component.translatable("gui.gtcalcboard.toast.bundle_frame_connected", connectedCount, frame.getTitle())));
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2F);
            }
            return connectedCount > 0 || !createdNodes.isEmpty();
        }

        /**
         * Wires the slot to the first matching, not yet wired slot of tn on the other side. Returns 1 if wired.
         * tnWidget is only a shortcut for tn's card and may be null.
         */
        private static int linkFirstMatch(ApiModelGraph graph, ClientGuiScreen screen, ApiModelNode src, int portIdx, boolean srcIsInput,
                                          ApiModelNode tn, ClientGuiNode tnWidget, boolean shiftDown, List<ApiHistory.Command> subCmds) {
            ApiModelRecipe.Stack srcStack = (srcIsInput ? src.getInputs() : src.getOutputs()).get(portIdx);
            List<ApiModelRecipe.Stack> tnStacks = srcIsInput ? tn.getOutputs() : tn.getInputs();
            for (int i = 0; i < tnStacks.size(); i++) {
                if (srcIsInput) {
                    if (Connection.matchesIngredient(tnStacks.get(i), srcStack) && !Connection.isAlreadyConnected(graph, tn.getId(), i, src.getId(), portIdx)) {
                        linkWire(graph, tn, i, src, portIdx, shiftDown, screen.findWidgetForNode(src), subCmds);
                        return 1;
                    }
                } else if (Connection.matchesIngredient(srcStack, tnStacks.get(i)) && !Connection.isAlreadyConnected(graph, src.getId(), portIdx, tn.getId(), i)) {
                    linkWire(graph, src, portIdx, tn, i, shiftDown, tnWidget != null ? tnWidget : screen.findWidgetForNode(tn), subCmds);
                    return 1;
                }
            }
            return 0;
        }

        /** Adds the wire; with Shift the receiving machine count is set to use exactly what arrives. */
        private static ApiModelGraph.ConnectionEdge linkWire(ApiModelGraph graph, ApiModelNode from, int outIdx, ApiModelNode to, int inIdx,
                                                             boolean shiftDown, ClientGuiNode toWidget, List<ApiHistory.Command> subCmds) {
            ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(from.getId(), outIdx, to.getId(), inIdx);
            graph.addConnection(edge);
            Double oldMachineCount = shiftDown ? to.getMachineCount() : null;
            Double newMachineCount = null;
            if (shiftDown) {
                double matchedCount = ApiSolver.calculateConsumerMatchCount(graph, from, outIdx, to, inIdx);
                newMachineCount = matchedCount;
                to.setMachineCount(matchedCount);
                if (toWidget != null) {
                    toWidget.updateCountBuffer();
                    toWidget.invalidateCache();
                }
            }
            subCmds.add(new ApiHistoryCommands.ConnectWire(edge, shiftDown ? to.getId() : null, oldMachineCount, newMachineCount));
            return edge;
        }

        private static int spawnAndConnectRecipe(ApiModelNode srcNode, int srcPortIdx, ApiModelRecipe.Stack srcOut, ApiModelNode templateNode,
                                                 double targetPosX, double curMaxY, ApiModelBox frame, List<ApiModelNode> frameNodes, ApiModelGraph graph,
                                                 boolean shiftDown, List<ApiHistory.Command> subCmds, List<ApiModelNode> createdNodes, List<ApiModelGraph.ConnectionEdge> createdEdges) {
            ApiModelRecipe.Searchable sr = ClientSearch.findRecipeForInput(templateNode, srcOut.getId());
            if (sr == null || sr.recipe() == null) return 0;

            ApiModelNode newNode = Integration.getActiveAdapter().convertToNode(sr.recipe());
            if (newNode == null) return 0;

            // Same machine settings as the template.
            if (templateNode.getMachineIcon() != null) newNode.setMachineIcon(templateNode.getMachineIcon());
            newNode.setMultiblock(templateNode.isMultiblock());
            newNode.setTargetTier(templateNode.getTargetTier());
            newNode.setSteamMode(templateNode.getSteamMode());
            newNode.setOverclockMode(templateNode.getOverclockMode());
            newNode.setParallel(templateNode.getParallel());
            newNode.getAddons().clear();
            for (var addon : templateNode.getAddons()) {
                if (addon != null) newNode.getAddons().add(addon.copy());
            }
            newNode.getProperties().copyFrom(templateNode.getProperties());
            newNode.setPosX(targetPosX);
            newNode.setPosY(curMaxY);

            graph.addNode(newNode);
            if (isEmbeddedPanel(frame)) {
                frame.addRecipeInline(newNode, graph);
            } else {
                frame.addNode(newNode.getId());
            }
            frameNodes.add(newNode);
            createdNodes.add(newNode);

            for (int inIdx = 0; inIdx < newNode.getInputs().size(); inIdx++) {
                if (Connection.matchesIngredient(srcOut, newNode.getInputs().get(inIdx))) {
                    createdEdges.add(linkWire(graph, srcNode, srcPortIdx, newNode, inIdx, shiftDown, null, subCmds));
                    return 1;
                }
            }
            return 0;
        }

        private static void handleBundleConnectToNode(ClientGuiNode targetWidget, Set<ClientGui.PortRef> ports, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || ports.isEmpty()) return;

            ApiModelNode tn = targetWidget.getNode();
            List<ApiHistory.Command> subCmds = new ArrayList<>();
            int connectedCount = 0;
            boolean shiftDown = Screen.hasShiftDown();

            for (ClientGui.PortRef pref : ports) {
                ApiModelNode srcNode = graph.findNodeById(pref.nodeId());
                if (srcNode == null || srcNode.getId().equals(tn.getId())) continue;
                boolean isInput = pref.isInput();
                int idx = pref.portIndex();
                List<ApiModelRecipe.Stack> srcStacks = isInput ? srcNode.getInputs() : srcNode.getOutputs();
                if (idx >= srcStacks.size()) continue;

                if (tn.isReroute()) {
                    // A junction takes the slot's ingredient.
                    tn.bindRerouteIngredient(srcStacks.get(idx));
                    ApiModelGraph.ConnectionEdge edge = isInput
                            ? new ApiModelGraph.ConnectionEdge(tn.getId(), 0, srcNode.getId(), idx)
                            : new ApiModelGraph.ConnectionEdge(srcNode.getId(), idx, tn.getId(), 0);
                    if (!Connection.isAlreadyConnected(graph, edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex())) {
                        graph.addConnection(edge);
                        subCmds.add(new ApiHistoryCommands.ConnectWire(edge));
                        connectedCount++;
                    }
                } else {
                    connectedCount += linkFirstMatch(graph, screen, srcNode, idx, isInput, tn, targetWidget, shiftDown, subCmds);
                }
            }

            if (!subCmds.isEmpty()) {
                screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, "Batch connect " + connectedCount + " wires to " + tn.getName()));
                screen.markSummaryDirty();
                targetWidget.invalidateCache();
                for (ClientGuiNode nw : screen.getNodeWidgets()) {
                    nw.invalidateCache();
                }
                ClientGuiWidgets.Notice.show(Component.literal("§a🔗 ").append(
                        Component.translatable("gui.gtcalcboard.toast.bundle_node_connected", connectedCount, tn.getName())));
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            }
        }
    }

    /** Dropping a wire dragged from one slot. */
    public static final class Single {

        private Single() {}

        static void handleSingleWireDrop(ClientGuiNode wireStartNode, int wireStartPortIdx, boolean wireStartIsInput,
                                         double canvasMouseX, double canvasMouseY, ClientGuiScreen screen, ApiModelGraph graph,
                                         ClientGuiCanvas.QuickAdd quickAddMarkerHandler) {
            boolean connected = false;
            for (ClientGuiNode targetWidget : screen.getNodeWidgets()) {
                if (targetWidget == wireStartNode || !targetWidget.isPointInside(canvasMouseX, canvasMouseY)) continue;
                if (graph != null && graph.isNodeInFoldedOrEmbeddedFrame(targetWidget.getNode().getId())) continue;
                if (wireStartPortIdx >= 0) {
                    int idx = wireStartIsInput
                            ? targetWidget.getHoveredOutputPortIndex(canvasMouseX, canvasMouseY)
                            : targetWidget.getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
                    if (idx >= 0) {
                        connectWire(wireStartNode, wireStartPortIdx, wireStartIsInput, targetWidget, idx, graph, screen);
                        connected = true;
                        break;
                    }
                }
            }

            if (!connected && graph != null) {
                connected = tryConnectToFoldedPort(wireStartNode, wireStartPortIdx, wireStartIsInput, canvasMouseX, canvasMouseY, graph, screen)
                        || tryConnectToEmbeddedPort(wireStartNode, wireStartPortIdx, wireStartIsInput, canvasMouseX, canvasMouseY, graph, screen)
                        || tryDropWireOnSharedFrame(wireStartNode, wireStartPortIdx, wireStartIsInput, canvasMouseX, canvasMouseY, graph, screen);
            }

            if (!connected && screen.getSearchDialog() != null) {
                handleContextualWireDrag(wireStartNode, wireStartPortIdx, wireStartIsInput, canvasMouseX, canvasMouseY, screen, quickAddMarkerHandler);
            }
            screen.clearPortSelection();
        }

        /**
         * Wires the dragged slot to a slot on another card. With Shift the other card's machine count is set to
         * match: as consumer when the drag started on an output, as producer when it started on an input.
         */
        private static void connectWire(ClientGuiNode startWidget, int startIdx, boolean startIsInput, ClientGuiNode targetWidget, int targetIdx,
                                        ApiModelGraph graph, ClientGuiScreen screen) {
            if (startIdx < 0 || targetIdx < 0) return;
            ApiModelNode fromNode = startIsInput ? targetWidget.getNode() : startWidget.getNode();
            ApiModelNode toNode = startIsInput ? startWidget.getNode() : targetWidget.getNode();
            int outIdx = startIsInput ? targetIdx : startIdx;
            int inIdx = startIsInput ? startIdx : targetIdx;

            bindRerouteStacks(fromNode, toNode, outIdx, inIdx);
            alignAlternativeFluids(fromNode, toNode, outIdx, inIdx, targetWidget, startWidget);

            ApiModelGraph.ConnectionEdge newEdge = new ApiModelGraph.ConnectionEdge(fromNode.getId(), outIdx, toNode.getId(), inIdx);
            graph.addConnection(newEdge);

            boolean shiftDown = CalcBoardClient.Safety.isShiftDown();
            ApiModelNode adjusted = targetWidget.getNode();
            Double oldMachineCount = shiftDown ? adjusted.getMachineCount() : null;
            Double newMachineCount = null;

            if (shiftDown && outIdx < fromNode.getOutputs().size() && inIdx < toNode.getInputs().size()) {
                double matchedCount = startIsInput
                        ? ApiSolver.calculateProducerMatchCount(graph, fromNode, outIdx, toNode, inIdx)
                        : ApiSolver.calculateConsumerMatchCount(graph, fromNode, outIdx, toNode, inIdx);
                newMachineCount = matchedCount;
                adjusted.setMachineCount(matchedCount);
                targetWidget.updateCountBuffer();
                targetWidget.invalidateCache();
                ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(
                        Component.translatable("message.gtcalcboard.shift_connect_matched", adjusted.getName(), ClientGuiEditors.Count.formatCount(matchedCount))));
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
            } else {
                CalcBoardClient.Safety.playSoundSafely(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
            }

            screen.recordCommand(new ApiHistoryCommands.ConnectWire(newEdge, shiftDown ? adjusted.getId() : null, oldMachineCount, newMachineCount));
            screen.markSummaryDirty();
            MinecraftForge.EVENT_BUS.post(new ApiModelEvents.Graph.WireConnected(graph, newEdge, shiftDown));
        }

        public static void bindRerouteStacks(ApiModelNode fromNode, ApiModelNode toNode, int outIdx, int inIdx) {
            if (fromNode.isReroute() && inIdx >= 0 && inIdx < toNode.getInputs().size()) {
                fromNode.bindRerouteIngredient(toNode.getInputs().get(inIdx));
            } else if (toNode.isReroute() && outIdx >= 0 && outIdx < fromNode.getOutputs().size()) {
                toNode.bindRerouteIngredient(fromNode.getOutputs().get(outIdx));
            }
        }

        public static void alignAlternativeFluids(ApiModelNode fromNode, ApiModelNode toNode, int outIdx, int inIdx, ClientGuiNode w1, ClientGuiNode w2) {
            ApiModelRecipe.Stack outStack = stackAt(fromNode, false, outIdx);
            ApiModelRecipe.Stack inStack = stackAt(toNode, true, inIdx);
            if (outStack == null || inStack == null) return;

            // A dynamo that can run as a boiler accepts any boiling fluid.
            boolean boiler = inStack.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(toNode);
            if (boiler) {
                inStack.setAlternatives(CompatSteam.Recipes.getAllBoilingFluidInputs());
            }
            if (Connection.matchesIngredient(outStack, inStack)) {
                if (inStack.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(toNode)) {
                    CompatSteam.Recipes.updateBoilerFluidRecipe(toNode, inStack.getId());
                }
                if (w1 != null) w1.invalidateCache();
                if (w2 != null) w2.invalidateCache();
            }
        }

        /** Dropped on nothing: opens recipe search for the slot, or with Ctrl the small junction / drain / void popup. */
        private static void handleContextualWireDrag(ClientGuiNode wireStartNode, int wireStartPortIdx, boolean wireStartIsInput,
                                                     double canvasMouseX, double canvasMouseY, ClientGuiScreen screen, ClientGuiCanvas.QuickAdd quickAddMarkerHandler) {
            ApiModelNode srcNode = wireStartNode.getNode();
            ApiModelGraph graph = srcNode != null ? srcNode.getParentGraph() : null;
            double[] startPort;
            if (graph != null && graph.isNodeInEmbeddedPanel(srcNode.getId())) {
                startPort = ClientRenderPanel.getEmbeddedPortAnchor(graph.getEmbeddedFrameForNode(srcNode.getId()), srcNode, wireStartPortIdx, wireStartIsInput);
            } else {
                startPort = wireStartIsInput
                        ? new double[]{wireStartNode.getInputPortX(wireStartPortIdx), wireStartNode.getInputPortY(wireStartPortIdx)}
                        : new double[]{wireStartNode.getOutputPortX(wireStartPortIdx), wireStartNode.getOutputPortY(wireStartPortIdx)};
            }
            if (Math.hypot(canvasMouseX - startPort[0], canvasMouseY - startPort[1]) < 15.0) return;

            boolean shiftDown = CalcBoardClient.Safety.isShiftDown();
            ApiModelRecipe.Stack stack = stackAt(srcNode, wireStartIsInput, wireStartPortIdx);
            if (CalcBoardClient.Safety.isControlDown()) {
                quickAddMarkerHandler.triggerContextualMarker(canvasMouseX, canvasMouseY, srcNode, wireStartPortIdx, wireStartIsInput, stack, shiftDown);
            } else {
                screen.getSearchDialog().openForContextualWire(srcNode, wireStartPortIdx, wireStartIsInput, stack, canvasMouseX, canvasMouseY, shiftDown);
            }
        }

        /** Dropped on a slot of a folded card: wires to the best matching recipe inside it. */
        private static boolean tryConnectToFoldedPort(ClientGuiNode wireStartNode, int wireStartPortIdx, boolean wireStartIsInput,
                                                      double canvasMouseX, double canvasMouseY, ApiModelGraph graph, ClientGuiScreen screen) {
            var hit = ClientRenderBox.findHoveredFoldedPort(graph, canvasMouseX, canvasMouseY);
            if (hit == null || hit.port().internalOrigins().isEmpty() || hit.isInput() == wireStartIsInput) return false;

            ApiModelNode startNode = wireStartNode.getNode();
            ApiModelNode.PortOrigin origin = findBestMatchingOrigin(graph, startNode, wireStartPortIdx, wireStartIsInput, hit.port());
            ApiModelNode internal = graph.findNodeById(origin.internalNodeId());
            if (internal == null) return false;

            ApiModelNode from = wireStartIsInput ? internal : startNode;
            ApiModelNode to = wireStartIsInput ? startNode : internal;
            int outIdx = wireStartIsInput ? origin.internalPortIndex() : wireStartPortIdx;
            int inIdx = wireStartIsInput ? wireStartPortIdx : origin.internalPortIndex();
            bindRerouteStacks(from, to, outIdx, inIdx);
            graph.addConnection(from.getId(), outIdx, to.getId(), inIdx);
            screen.recordCommand(new ApiHistoryCommands.ConnectWire(new ApiModelGraph.ConnectionEdge(from.getId(), outIdx, to.getId(), inIdx)));
            screen.markSummaryDirty();
            screen.getWireRenderer().markDirty();
            playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F);
            return true;
        }

        /** The recipe slot inside the folded port whose ingredient matches, else the first one. */
        private static ApiModelNode.PortOrigin findBestMatchingOrigin(ApiModelGraph graph, ApiModelNode otherNode, int otherPortIdx, boolean otherIsInput,
                                                                     ApiSolverTopology.AggregatedFoldedPort foldedPort) {
            ApiModelRecipe.Stack otherStack = stackAt(otherNode, otherIsInput, otherPortIdx);
            for (ApiModelNode.PortOrigin origin : foldedPort.internalOrigins()) {
                ApiModelNode internalNode = graph.findNodeById(origin.internalNodeId());
                if (internalNode == null) continue;
                ApiModelRecipe.Stack internalStack = stackAt(internalNode, foldedPort.isInput(), origin.internalPortIndex());
                if (otherStack != null && internalStack != null && otherStack.matchesOrAlternative(internalStack)) {
                    return origin;
                }
            }
            return foldedPort.internalOrigins().get(0);
        }

        private static boolean tryConnectToEmbeddedPort(ClientGuiNode wireStartNode, int wireStartPortIdx, boolean wireStartIsInput,
                                                        double canvasMouseX, double canvasMouseY, ApiModelGraph graph, ClientGuiScreen screen) {
            var hit = ClientRenderPanel.findHoveredEmbeddedPort(graph, canvasMouseX, canvasMouseY);
            if (hit == null || hit.isInput() == wireStartIsInput) return false;
            ClientGuiNode targetWidget = screen.findWidgetForNode(hit.subNode());
            if (targetWidget == null) return false;
            connectWire(wireStartNode, wireStartPortIdx, wireStartIsInput, targetWidget, hit.portIndex(), graph, screen);
            return true;
        }

        /** Dropped inside a box: wires into it like a bundle; a shared machine box otherwise opens recipe search. */
        private static boolean tryDropWireOnSharedFrame(ClientGuiNode wireStartNode, int wireStartPortIdx, boolean wireStartIsInput,
                                                        double canvasMouseX, double canvasMouseY, ApiModelGraph graph, ClientGuiScreen screen) {
            if (wireStartPortIdx < 0) return false;

            ApiModelBox targetFrame = null;
            for (int i = graph.getFrames().size() - 1; i >= 0 && targetFrame == null; i--) {
                ApiModelBox f = graph.getFrames().get(i);
                if (f != null && f.isPointInside(canvasMouseX, canvasMouseY)) {
                    targetFrame = f;
                }
            }
            if (targetFrame == null) return false;

            ApiModelNode srcNode = wireStartNode.getNode();
            Set<ClientGui.PortRef> singlePortSet = Collections.singleton(new ClientGui.PortRef(srcNode.getId(), wireStartIsInput, wireStartPortIdx));
            if (Bundle.handleBundleConnectToFrame(targetFrame, singlePortSet, screen)) {
                return true;
            }
            if (targetFrame.isSharedMachineFrame()) {
                screen.openRecipeSearchForSharedFrameWithWireContext(targetFrame, srcNode, wireStartPortIdx, wireStartIsInput,
                        stackAt(srcNode, wireStartIsInput, wireStartPortIdx), CalcBoardClient.Safety.isShiftDown());
                return true;
            }
            return false;
        }
    }

    public static final class Connection {

        private Connection() {}

        /** Same ingredient, or a shared alternative; a matching alternative becomes the selected one. */
        public static boolean matchesIngredient(ApiModelRecipe.Stack out, ApiModelRecipe.Stack in) {
            if (out == null || in == null) return false;
            if (out.getId().equals(in.getId())) return true;
            if (in.getAlternatives() != null && in.getAlternatives().contains(out.getId())) {
                in.selectAlternative(out.getId());
                return true;
            }
            if (out.getAlternatives() != null && out.getAlternatives().contains(in.getId())) {
                out.selectAlternative(in.getId());
                return true;
            }
            if (in.getAlternatives() != null && out.getAlternatives() != null) {
                for (ResourceLocation alt : in.getAlternatives()) {
                    if (out.getAlternatives().contains(alt)) {
                        in.selectAlternative(alt);
                        out.selectAlternative(alt);
                        return true;
                    }
                }
            }
            return false;
        }

        public static boolean isAlreadyConnected(ApiModelGraph graph, String fromNodeId, int outIdx, String toNodeId, int inIdx) {
            return graph.getConnections().stream().anyMatch(e -> e.fromNodeId().equals(fromNodeId) && e.outputIndex() == outIdx
                    && e.toNodeId().equals(toNodeId) && e.inputIndex() == inIdx);
        }
    }

    /** Mouse handling for slots and wires: starting and dropping drags, junctions, cutting, and priority. */
    public static class Interaction {

        private ClientGuiNode wireStartNode = null;
        private int wireStartPortIdx = -1;
        private boolean wireStartIsInput = false;
        private long lastWireClickTime = 0;
        private ApiModelGraph.ConnectionEdge lastClickedEdge = null;

        public ClientGuiNode getWireStartNode() {
            return wireStartNode;
        }

        public int getWireStartPortIdx() {
            return wireStartPortIdx;
        }

        public boolean isWireStartInput() {
            return wireStartIsInput;
        }

        public boolean isDraggingWire() {
            return wireStartNode != null;
        }

        public void cancelWireDrag() {
            startWire(null, -1, false);
        }

        public void startWire(ClientGuiNode widget, int portIdx, boolean isInput) {
            this.wireStartNode = widget;
            this.wireStartPortIdx = portIdx;
            this.wireStartIsInput = isInput;
        }

        public void startWireFromFolded(ClientGuiNode widget, int portIdx, boolean isInput, ApiModelBox frame, int portRow) {
            startWire(widget, portIdx, isInput);
        }

        public void startWireFromEmbedded(ClientGuiNode widget, int portIdx, boolean isInput, ApiModelBox frame) {
            startWire(widget, portIdx, isInput);
        }

        public boolean handlePortClick(ClientGuiNode widget, double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen) {
            int outPortIdx = widget.getHoveredOutputPortIndex(canvasMouseX, canvasMouseY);
            if (outPortIdx >= 0) {
                return handleSlotClick(widget, outPortIdx, false, button, screen);
            }
            int inPortIdx = widget.getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
            if (inPortIdx >= 0) {
                return handleSlotClick(widget, inPortIdx, true, button, screen);
            }
            return false;
        }

        private boolean handleSlotClick(ClientGuiNode widget, int idx, boolean isInput, int button, ClientGuiScreen screen) {
            if (button == 1) {
                if (isInput && CalcBoardClient.Safety.isShiftDown()) {
                    // Shift+right-click on a loop input scales the loop to its steady state.
                    ApiModelGraph graph = screen.getGraph();
                    if (graph != null) {
                        var stats = graph.getInputPortStats(widget.getNode(), idx);
                        if ((stats != null && stats.isSteadyStateRecirculating())
                                || ApiSolverLinear.Matrix.findDampedLoopMetaForNode(graph, widget.getNode()) != null) {
                            screen.scaleLoopToSteadyState(widget.getNode().getId());
                        }
                    }
                    return true;
                }
                if (!isInput && ClientGuiNode.isVoidToggleModifier()) {
                    widget.toggleOutputPortVoid(idx);
                    return true;
                }
                widget.handlePortRightClick(isInput, idx);
                return true;
            }
            if (button != 0) return false;

            String nodeId = widget.getNode().getId();
            if (CalcBoardClient.Safety.isControlDown()) {
                if (isInput) {
                    screen.toggleSelectPort(nodeId, true, idx);
                } else {
                    screen.openTargetOutputRateDialog(widget.getNode(), idx);
                }
                return true;
            }
            if (CalcBoardClient.Safety.isShiftDown()) {
                screen.selectPortRange(nodeId, isInput, idx);
                return true;
            }
            if (!screen.isPortSelected(nodeId, isInput, idx) || screen.getSelectedPorts().size() <= 1) {
                screen.clearPortSelection();
                screen.selectPort(nodeId, isInput, idx, false);
            }
            startWire(widget, idx, isInput);
            return true;
        }

        /** Left double-click on a wire inserts a junction; right-click cuts it. */
        public boolean handleWireClick(double canvasMouseX, double canvasMouseY, int button, ClientGuiScreen screen) {
            ApiModelGraph.ConnectionEdge edge = screen.findHoveredWire(canvasMouseX, canvasMouseY, 8.0);
            if (edge == null) return false;
            ApiModelGraph graph = screen.getGraph();

            if (button == 0) {
                if (graph == null) return false;
                ApiModelNode fromNode = graph.findNodeById(edge.fromNodeId());
                ApiModelNode toNode = graph.findNodeById(edge.toNodeId());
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
                screen.recordCommand(new ApiHistoryCommands.DisconnectWire(edge));
                screen.markSummaryDirty();
                ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable("message.gtcalcboard.disconnect_wire")));
                playSound(SoundEvents.ITEM_BREAK, 1.2F);
                MinecraftForge.EVENT_BUS.post(new ApiModelEvents.Graph.WireDisconnected(graph, edge));
                return true;
            }
            return false;
        }

        private void insertJunctionNode(ApiModelGraph.ConnectionEdge clickedEdge, ApiModelNode fromNode, ApiModelNode toNode,
                                        double canvasMouseX, double canvasMouseY, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            ApiModelNode reroute = ApiModelNode.createReroute(canvasMouseX - 16, canvasMouseY - 16);
            if (clickedEdge.outputIndex() < fromNode.getOutputs().size()) {
                reroute.bindRerouteIngredient(fromNode.getOutputs().get(clickedEdge.outputIndex()));
            }
            graph.addNode(reroute);
            graph.removeConnection(clickedEdge);
            graph.addConnection(fromNode.getId(), clickedEdge.outputIndex(), reroute.getId(), 0, clickedEdge.fixedFlowLimit(), clickedEdge.priority());
            graph.addConnection(reroute.getId(), 0, toNode.getId(), clickedEdge.inputIndex(), clickedEdge.fixedFlowLimit(), clickedEdge.priority());

            screen.rebuildWidgets();
            screen.markSummaryDirty();
            MinecraftForge.EVENT_BUS.post(new ApiModelEvents.Graph.JunctionInserted(graph, clickedEdge, reroute));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }

        /** Scrolling over a wire changes its priority (0 to 99). */
        public boolean handleWireScroll(double canvasMouseX, double canvasMouseY, double delta, ClientGuiScreen screen) {
            ApiModelGraph.ConnectionEdge hoveredEdge = screen.findHoveredWire(canvasMouseX, canvasMouseY, 8.0);
            if (hoveredEdge == null) return false;

            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return true;

            int currentPri = hoveredEdge.priority();
            int newPri = Math.max(0, Math.min(99, currentPri + (delta > 0 ? 1 : -1)));
            if (newPri != currentPri) {
                graph.setConnectionPriority(hoveredEdge.fromNodeId(), hoveredEdge.outputIndex(), hoveredEdge.toNodeId(), hoveredEdge.inputIndex(), newPri);
                screen.markSummaryDirty();
                screen.getWireRenderer().markDirty();
                ClientTutorial.getInstance().onWirePriorityChanged(hoveredEdge, newPri);
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, (float) Math.min(2.0, 1.0 + (newPri * 0.05))));
                ClientGuiWidgets.Notice.show(Component.literal("§6★ ").append(
                        Component.translatable("gui.gtcalcboard.toast.priority_changed", String.valueOf(newPri))));
            }
            return true;
        }

        public boolean handleWireReleased(double mouseX, double mouseY, int button, ClientGuiScreen screen, ClientGuiCanvas.QuickAdd quickAddMarkerHandler) {
            if (wireStartNode == null || button != 0) return false;

            double canvasMouseX = screen.toCanvasX(mouseX);
            double canvasMouseY = screen.toCanvasY(mouseY);
            boolean isBundle = screen.hasSelectedPorts()
                    && screen.isPortSelected(wireStartNode.getNode().getId(), wireStartIsInput, wireStartPortIdx)
                    && screen.getSelectedPorts().size() > 1;
            if (isBundle) {
                Bundle.handleBundleDrop(canvasMouseX, canvasMouseY, wireStartNode, screen);
            } else {
                Single.handleSingleWireDrop(wireStartNode, wireStartPortIdx, wireStartIsInput, canvasMouseX, canvasMouseY, screen, screen.getGraph(), quickAddMarkerHandler);
            }
            cancelWireDrag();
            return true;
        }
    }
}
