package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.common.MinecraftForge;

public final class ClientGuiWires {
    private ClientGuiWires() {}

    public static final class Bundle {

        private Bundle() {}

        public static void handleBundleDrop(double canvasMouseX, double canvasMouseY, ClientGuiNode wireStartNode, ClientGuiScreen screen) {
            Set<ClientGui.PortRef> bundlePorts = new HashSet<>(screen.getSelectedPorts());
            ApiModelGraph graph = screen.getGraph();

            ApiModelBox targetFrame = findTargetFrame(canvasMouseX, canvasMouseY, graph);
            if (targetFrame != null) {
                handleBundleConnectToFrame(targetFrame, bundlePorts, screen);
                screen.clearPortSelection();
                return;
            }

            ClientGuiNode targetWidget = findTargetNodeWidget(canvasMouseX, canvasMouseY, wireStartNode, screen);
            if (targetWidget != null) {
                handleBundleConnectToNode(targetWidget, bundlePorts, screen);
                screen.clearPortSelection();
                return;
            }

            handleBundleCreateJunctions(canvasMouseX, canvasMouseY, bundlePorts, screen);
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

        private static ClientGuiNode findTargetNodeWidget(double canvasMouseX, double canvasMouseY, ClientGuiNode wireStartNode, ClientGuiScreen screen) {
            for (ClientGuiNode targetWidget : screen.getNodeWidgets()) {
                if (targetWidget != wireStartNode && targetWidget.isPointInside(canvasMouseX, canvasMouseY)) {
                    return targetWidget;
                }
            }
            return null;
        }

        private static void handleBundleCreateJunctions(double canvasX, double canvasY, Set<ClientGui.PortRef> ports, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || ports == null || ports.isEmpty()) return;

            List<ApiModelNode> createdNodes = new ArrayList<>();
            List<ApiModelGraph.ConnectionEdge> createdEdges = new ArrayList<>();

            List<ClientGui.PortRef> sortedPorts = sortBundlePorts(ports, graph);
            int count = sortedPorts.size();
            double startY = canvasY - ((count - 1) * 36.0 / 2.0);
            screen.clearSelection();

            for (int i = 0; i < sortedPorts.size(); i++) {
                ClientGui.PortRef pref = sortedPorts.get(i);
                ApiModelNode srcNode = graph.findNodeById(pref.nodeId());
                if (srcNode == null) continue;

                double jy = startY + (i * 36.0);
                createSingleJunction(canvasX, jy, pref, srcNode, graph, createdNodes, createdEdges);
            }

            if (!createdNodes.isEmpty()) {
                screen.rebuildWidgets();
                for (ApiModelNode junction : createdNodes) {
                    screen.selectNode(junction.getId(), true);
                }
                screen.recordCommand(new ApiHistoryCommands.AddNodes(createdNodes, createdEdges, "Create " + count + " Junction Hubs"));
                screen.markSummaryDirty();
                ClientGuiWidgets.Notice.show(Component.literal("§a🔀 ").append(
                        Component.translatable("gui.gtcalcboard.toast.bundle_junctions_created", count)
                ));
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F)
                );
            }
        }

        private static List<ClientGui.PortRef> sortBundlePorts(Set<ClientGui.PortRef> ports, ApiModelGraph graph) {
            List<ClientGui.PortRef> sorted = new ArrayList<>(ports);
            sorted.sort((p1, p2) -> {
                ApiModelNode n1 = graph.findNodeById(p1.nodeId());
                ApiModelNode n2 = graph.findNodeById(p2.nodeId());
                double y1 = n1 != null ? n1.getPosY() : 0.0;
                double y2 = n2 != null ? n2.getPosY() : 0.0;
                int cmpY = Double.compare(y1, y2);
                if (cmpY != 0) return cmpY;
                int nodeCmp = p1.nodeId().compareTo(p2.nodeId());
                if (nodeCmp != 0) return nodeCmp;
                return Integer.compare(p1.portIndex(), p2.portIndex());
            });
            return sorted;
        }

        private static void createSingleJunction(
                double canvasX,
                double jy,
                ClientGui.PortRef pref,
                ApiModelNode srcNode,
                ApiModelGraph graph,
                List<ApiModelNode> createdNodes,
                List<ApiModelGraph.ConnectionEdge> createdEdges
        ) {
            ApiModelNode junction = ApiModelNode.createReroute(canvasX - 16, jy - 16);
            if (pref.isInput()) {
                if (pref.portIndex() < srcNode.getInputs().size()) {
                    ApiModelRecipe.Stack stack = srcNode.getInputs().get(pref.portIndex());
                    junction.bindRerouteIngredient(stack);
                    graph.addNode(junction);
                    graph.addConnection(junction.getId(), 0, srcNode.getId(), pref.portIndex());
                    createdNodes.add(junction);
                    createdEdges.add(new ApiModelGraph.ConnectionEdge(junction.getId(), 0, srcNode.getId(), pref.portIndex()));
                }
            } else {
                if (pref.portIndex() < srcNode.getOutputs().size()) {
                    ApiModelRecipe.Stack stack = srcNode.getOutputs().get(pref.portIndex());
                    junction.bindRerouteIngredient(stack);
                    graph.addNode(junction);
                    graph.addConnection(srcNode.getId(), pref.portIndex(), junction.getId(), 0);
                    createdNodes.add(junction);
                    createdEdges.add(new ApiModelGraph.ConnectionEdge(srcNode.getId(), pref.portIndex(), junction.getId(), 0));
                }
            }
        }

        public static boolean handleBundleConnectToFrame(ApiModelBox frame, Set<ClientGui.PortRef> ports, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || frame == null || ports == null || ports.isEmpty()) return false;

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
                templateNode = ApiModelNode.create("Template", 1, 1, frame.getSharedTier() != null ? frame.getSharedTier() : com.gtceu.calcboard.ApiModelTypes.Voltage.LV);
                templateNode.setMachineIcon(frame.getSharedMachineId());
            }
            if (templateNode == null && frameNodes.isEmpty()) return false;

            double origFrameX = frame.getPosX();
            double origFrameY = frame.getPosY();
            double origFrameW = frame.getWidth();
            double origFrameH = frame.getHeight();

            double curMaxY = calculateFrameMaxY(frame, frameNodes);
            double targetPosX = frameNodes.isEmpty() ? frame.getPosX() + 16.0 : frameNodes.get(0).getPosX();

            List<ApiModelNode> createdNodes = new ArrayList<>();
            List<ApiModelGraph.ConnectionEdge> createdEdges = new ArrayList<>();
            List<ApiHistory.Command> subCmds = new ArrayList<>();
            int connectedCount = 0;
            boolean shiftDown = CalcBoardClient.Safety.isShiftDown();

            for (ClientGui.PortRef pref : ports) {
                ApiModelNode srcNode = graph.findNodeById(pref.nodeId());
                if (srcNode == null) continue;

                if (!pref.isInput()) {
                    connectedCount += connectBundleOutputToFrame(pref, srcNode, frame, frameNodes, templateNode, targetPosX, curMaxY, graph, screen, shiftDown, subCmds, createdNodes, createdEdges);
                } else {
                    connectedCount += connectBundleInputToFrame(pref, srcNode, frameNodes, graph, screen, shiftDown, subCmds);
                }
            }

            finalizeBundleFrameConnection(frame, frameNodes, createdNodes, createdEdges, subCmds, connectedCount, createdNodes.size(), origFrameX, origFrameY, origFrameW, origFrameH, screen);
            return connectedCount > 0 || !createdNodes.isEmpty();
        }

        private static double calculateFrameMaxY(ApiModelBox frame, List<ApiModelNode> frameNodes) {
            double curMaxY = -Double.MAX_VALUE;
            for (ApiModelNode n : frameNodes) {
                double nh = n.getCardHeight() > 0 ? n.getCardHeight() : (n.isReroute() ? 32 : 160);
                curMaxY = Math.max(curMaxY, n.getPosY() + nh);
            }
            if (curMaxY <= -100000) {
                return frame.getPosY() + ApiModelBox.HEADER_HEIGHT + 16;
            }
            return curMaxY + 16;
        }

        private static int connectBundleOutputToFrame(
                ClientGui.PortRef pref,
                ApiModelNode srcNode,
                ApiModelBox frame,
                List<ApiModelNode> frameNodes,
                ApiModelNode templateNode,
                double targetPosX,
                double curMaxY,
                ApiModelGraph graph,
                ClientGuiScreen screen,
                boolean shiftDown,
                List<ApiHistory.Command> subCmds,
                List<ApiModelNode> createdNodes,
                List<ApiModelGraph.ConnectionEdge> createdEdges
        ) {
            if (pref.portIndex() >= srcNode.getOutputs().size()) return 0;
            ApiModelRecipe.Stack srcOut = srcNode.getOutputs().get(pref.portIndex());

            for (ApiModelNode tn : frameNodes) {
                if (tn.getId().equals(srcNode.getId())) continue;
                for (int inIdx = 0; inIdx < tn.getInputs().size(); inIdx++) {
                    ApiModelRecipe.Stack tnIn = tn.getInputs().get(inIdx);
                    if (Connection.matchesIngredient(srcOut, tnIn) && !Connection.isAlreadyConnected(graph, srcNode.getId(), pref.portIndex(), tn.getId(), inIdx)) {
                        connectDirectWire(srcNode, pref.portIndex(), tn, inIdx, graph, screen, shiftDown, subCmds);
                        return 1;
                    }
                }
            }

            if (templateNode != null) {
                return spawnAndConnectRecipe(srcNode, pref.portIndex(), srcOut, templateNode, targetPosX, curMaxY, frame, frameNodes, graph, shiftDown, subCmds, createdNodes, createdEdges);
            }
            return 0;
        }

        private static void connectDirectWire(
                ApiModelNode srcNode,
                int srcPortIdx,
                ApiModelNode tn,
                int inIdx,
                ApiModelGraph graph,
                ClientGuiScreen screen,
                boolean shiftDown,
                List<ApiHistory.Command> subCmds
        ) {
            graph.addConnection(srcNode.getId(), srcPortIdx, tn.getId(), inIdx);
            ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(srcNode.getId(), srcPortIdx, tn.getId(), inIdx);
            Double oldMachineCount = shiftDown ? tn.getMachineCount() : null;
            Double newMachineCount = null;

            if (shiftDown) {
                double matchedCount = ApiSolver.calculateConsumerMatchCount(graph, srcNode, srcPortIdx, tn, inIdx);
                newMachineCount = matchedCount;
                tn.setMachineCount(matchedCount);
                ClientGuiNode tw = screen.findWidgetForNode(tn);
                if (tw != null) {
                    tw.updateCountBuffer();
                    tw.invalidateCache();
                }
            }
            subCmds.add(new ApiHistoryCommands.ConnectWire(edge, shiftDown ? tn.getId() : null, oldMachineCount, newMachineCount));
        }

        private static int spawnAndConnectRecipe(
                ApiModelNode srcNode,
                int srcPortIdx,
                ApiModelRecipe.Stack srcOut,
                ApiModelNode templateNode,
                double targetPosX,
                double curMaxY,
                ApiModelBox frame,
                List<ApiModelNode> frameNodes,
                ApiModelGraph graph,
                boolean shiftDown,
                List<ApiHistory.Command> subCmds,
                List<ApiModelNode> createdNodes,
                List<ApiModelGraph.ConnectionEdge> createdEdges
        ) {
            ApiModelRecipe.Searchable sr = ClientSearch.findRecipeForInput(templateNode, srcOut.getId());
            if (sr == null || sr.recipe() == null) return 0;

            ApiModelNode newNode = Integration.getActiveAdapter().convertToNode(sr.recipe());
            if (newNode == null) return 0;

            copyTemplateProperties(templateNode, newNode);
            newNode.setPosX(targetPosX);
            newNode.setPosY(curMaxY);

            graph.addNode(newNode);
            if (frame.isSharedMachineFrame() && frame.getViewMode() == com.gtceu.calcboard.ApiModelTypes.PoolView.EMBEDDED_PANEL) {
                frame.addRecipeInline(newNode, graph);
            } else {
                frame.addNode(newNode.getId());
            }
            frameNodes.add(newNode);
            createdNodes.add(newNode);

            for (int inIdx = 0; inIdx < newNode.getInputs().size(); inIdx++) {
                ApiModelRecipe.Stack tnIn = newNode.getInputs().get(inIdx);
                if (Connection.matchesIngredient(srcOut, tnIn)) {
                    graph.addConnection(srcNode.getId(), srcPortIdx, newNode.getId(), inIdx);
                    ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(srcNode.getId(), srcPortIdx, newNode.getId(), inIdx);
                    Double oldMachineCount = shiftDown ? newNode.getMachineCount() : null;
                    Double newMachineCount = null;

                    if (shiftDown) {
                        double matchedCount = ApiSolver.calculateConsumerMatchCount(graph, srcNode, srcPortIdx, newNode, inIdx);
                        newMachineCount = matchedCount;
                        newNode.setMachineCount(matchedCount);
                    }

                    subCmds.add(new ApiHistoryCommands.ConnectWire(edge, shiftDown ? newNode.getId() : null, oldMachineCount, newMachineCount));
                    createdEdges.add(edge);
                    return 1;
                }
            }
            return 0;
        }

        private static void copyTemplateProperties(ApiModelNode template, ApiModelNode target) {
            if (template.getMachineIcon() != null) target.setMachineIcon(template.getMachineIcon());
            target.setMultiblock(template.isMultiblock());
            target.setTargetTier(template.getTargetTier());
            target.setSteamMode(template.getSteamMode());
            target.setOverclockMode(template.getOverclockMode());
            target.setParallel(template.getParallel());
            target.getAddons().clear();
            for (var addon : template.getAddons()) {
                if (addon != null) target.getAddons().add(addon.copy());
            }
            target.getProperties().copyFrom(template.getProperties());
        }

        private static int connectBundleInputToFrame(
                ClientGui.PortRef pref,
                ApiModelNode srcNode,
                List<ApiModelNode> frameNodes,
                ApiModelGraph graph,
                ClientGuiScreen screen,
                boolean shiftDown,
                List<ApiHistory.Command> subCmds
        ) {
            if (pref.portIndex() >= srcNode.getInputs().size()) return 0;
            ApiModelRecipe.Stack srcIn = srcNode.getInputs().get(pref.portIndex());

            for (ApiModelNode tn : frameNodes) {
                if (tn.getId().equals(srcNode.getId())) continue;
                for (int outIdx = 0; outIdx < tn.getOutputs().size(); outIdx++) {
                    ApiModelRecipe.Stack tnOut = tn.getOutputs().get(outIdx);
                    if (Connection.matchesIngredient(tnOut, srcIn) && !Connection.isAlreadyConnected(graph, tn.getId(), outIdx, srcNode.getId(), pref.portIndex())) {
                        connectDirectReverseWire(tn, outIdx, srcNode, pref.portIndex(), graph, screen, shiftDown, subCmds);
                        return 1;
                    }
                }
            }
            return 0;
        }

        private static void connectDirectReverseWire(
                ApiModelNode tn,
                int outIdx,
                ApiModelNode srcNode,
                int inPortIdx,
                ApiModelGraph graph,
                ClientGuiScreen screen,
                boolean shiftDown,
                List<ApiHistory.Command> subCmds
        ) {
            graph.addConnection(tn.getId(), outIdx, srcNode.getId(), inPortIdx);
            ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(tn.getId(), outIdx, srcNode.getId(), inPortIdx);
            Double oldMachineCount = shiftDown ? srcNode.getMachineCount() : null;
            Double newMachineCount = null;

            if (shiftDown) {
                double matchedCount = ApiSolver.calculateConsumerMatchCount(graph, tn, outIdx, srcNode, inPortIdx);
                newMachineCount = matchedCount;
                srcNode.setMachineCount(matchedCount);
                ClientGuiNode sw = screen.findWidgetForNode(srcNode);
                if (sw != null) {
                    sw.updateCountBuffer();
                    sw.invalidateCache();
                }
            }
            subCmds.add(new ApiHistoryCommands.ConnectWire(edge, shiftDown ? srcNode.getId() : null, oldMachineCount, newMachineCount));
        }

        private static void finalizeBundleFrameConnection(
                ApiModelBox frame,
                List<ApiModelNode> frameNodes,
                List<ApiModelNode> createdNodes,
                List<ApiModelGraph.ConnectionEdge> createdEdges,
                List<ApiHistory.Command> subCmds,
                int connectedCount,
                int spawnedCount,
                double origFrameX,
                double origFrameY,
                double origFrameW,
                double origFrameH,
                ClientGuiScreen screen
        ) {
            if (!createdNodes.isEmpty()) {
                if (frame.isSharedMachineFrame() && frame.getViewMode() == com.gtceu.calcboard.ApiModelTypes.PoolView.EMBEDDED_PANEL) {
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
                subCmds.add(0, new ApiHistoryCommands.AddNodes(createdNodes, createdEdges, "Spawn " + spawnedCount + " Missing Recipes"));
            }

            if (!subCmds.isEmpty()) {
                screen.recordCommand(new ApiHistoryCommands.Compound(subCmds, "Batch connect " + connectedCount + " wires to " + frame.getTitle()));
                screen.markSummaryDirty();
                for (ClientGuiNode nw : screen.getNodeWidgets()) {
                    nw.invalidateCache();
                }
                ClientGuiWidgets.Notice.show(Component.literal("§a🔗 ").append(
                        Component.translatable("gui.gtcalcboard.toast.bundle_frame_connected", connectedCount, frame.getTitle())
                ));
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.getSoundManager() != null) {
                    mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F));
                }
            }
        }

        private static void handleBundleConnectToNode(ClientGuiNode targetWidget, Set<ClientGui.PortRef> ports, ClientGuiScreen screen) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null || targetWidget == null || ports == null || ports.isEmpty()) return;

            ApiModelNode tn = targetWidget.getNode();
            List<ApiHistory.Command> subCmds = new ArrayList<>();
            int connectedCount = 0;
            boolean shiftDown = Screen.hasShiftDown();

            for (ClientGui.PortRef pref : ports) {
                ApiModelNode srcNode = graph.findNodeById(pref.nodeId());
                if (srcNode == null || srcNode.getId().equals(tn.getId())) continue;

                if (!pref.isInput()) {
                    connectedCount += connectBundleOutputToNode(pref, srcNode, tn, targetWidget, graph, shiftDown, subCmds);
                } else {
                    connectedCount += connectBundleInputToNode(pref, srcNode, tn, screen, graph, shiftDown, subCmds);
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
                        Component.translatable("gui.gtcalcboard.toast.bundle_node_connected", connectedCount, tn.getName())
                ));
                Minecraft.getInstance().getSoundManager().play(
                        SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F)
                );
            }
        }

        private static int connectBundleOutputToNode(
                ClientGui.PortRef pref,
                ApiModelNode srcNode,
                ApiModelNode tn,
                ClientGuiNode targetWidget,
                ApiModelGraph graph,
                boolean shiftDown,
                List<ApiHistory.Command> subCmds
        ) {
            if (pref.portIndex() >= srcNode.getOutputs().size()) return 0;
            ApiModelRecipe.Stack srcOut = srcNode.getOutputs().get(pref.portIndex());

            if (tn.isReroute()) {
                tn.bindRerouteIngredient(srcOut);
                if (!Connection.isAlreadyConnected(graph, srcNode.getId(), pref.portIndex(), tn.getId(), 0)) {
                    graph.addConnection(srcNode.getId(), pref.portIndex(), tn.getId(), 0);
                    subCmds.add(new ApiHistoryCommands.ConnectWire(new ApiModelGraph.ConnectionEdge(srcNode.getId(), pref.portIndex(), tn.getId(), 0)));
                    return 1;
                }
                return 0;
            }

            for (int inIdx = 0; inIdx < tn.getInputs().size(); inIdx++) {
                ApiModelRecipe.Stack tnIn = tn.getInputs().get(inIdx);
                if (!Connection.matchesIngredient(srcOut, tnIn) || Connection.isAlreadyConnected(graph, srcNode.getId(), pref.portIndex(), tn.getId(), inIdx)) {
                    continue;
                }
                return linkBundleOutputEdge(pref, srcNode, tn, targetWidget, graph, shiftDown, subCmds, inIdx);
            }
            return 0;
        }

        private static int linkBundleOutputEdge(
                ClientGui.PortRef pref,
                ApiModelNode srcNode,
                ApiModelNode tn,
                ClientGuiNode targetWidget,
                ApiModelGraph graph,
                boolean shiftDown,
                List<ApiHistory.Command> subCmds,
                int inIdx
        ) {
            graph.addConnection(srcNode.getId(), pref.portIndex(), tn.getId(), inIdx);
            ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(srcNode.getId(), pref.portIndex(), tn.getId(), inIdx);
            Double oldMachineCount = shiftDown ? tn.getMachineCount() : null;
            Double newMachineCount = null;

            if (shiftDown) {
                double matchedCount = ApiSolver.calculateConsumerMatchCount(graph, srcNode, pref.portIndex(), tn, inIdx);
                newMachineCount = matchedCount;
                tn.setMachineCount(matchedCount);
                targetWidget.updateCountBuffer();
                targetWidget.invalidateCache();
            }

            subCmds.add(new ApiHistoryCommands.ConnectWire(edge, shiftDown ? tn.getId() : null, oldMachineCount, newMachineCount));
            return 1;
        }

        private static int connectBundleInputToNode(
                ClientGui.PortRef pref,
                ApiModelNode srcNode,
                ApiModelNode tn,
                ClientGuiScreen screen,
                ApiModelGraph graph,
                boolean shiftDown,
                List<ApiHistory.Command> subCmds
        ) {
            if (pref.portIndex() >= srcNode.getInputs().size()) return 0;
            ApiModelRecipe.Stack srcIn = srcNode.getInputs().get(pref.portIndex());

            if (tn.isReroute()) {
                tn.bindRerouteIngredient(srcIn);
                if (!Connection.isAlreadyConnected(graph, tn.getId(), 0, srcNode.getId(), pref.portIndex())) {
                    graph.addConnection(tn.getId(), 0, srcNode.getId(), pref.portIndex());
                    subCmds.add(new ApiHistoryCommands.ConnectWire(new ApiModelGraph.ConnectionEdge(tn.getId(), 0, srcNode.getId(), pref.portIndex())));
                    return 1;
                }
                return 0;
            }

            for (int outIdx = 0; outIdx < tn.getOutputs().size(); outIdx++) {
                ApiModelRecipe.Stack tnOut = tn.getOutputs().get(outIdx);
                if (!Connection.matchesIngredient(tnOut, srcIn) || Connection.isAlreadyConnected(graph, tn.getId(), outIdx, srcNode.getId(), pref.portIndex())) {
                    continue;
                }
                return linkBundleInputEdge(pref, srcNode, tn, screen, graph, shiftDown, subCmds, outIdx);
            }
            return 0;
        }

        private static int linkBundleInputEdge(
                ClientGui.PortRef pref,
                ApiModelNode srcNode,
                ApiModelNode tn,
                ClientGuiScreen screen,
                ApiModelGraph graph,
                boolean shiftDown,
                List<ApiHistory.Command> subCmds,
                int outIdx
        ) {
            graph.addConnection(tn.getId(), outIdx, srcNode.getId(), pref.portIndex());
            ApiModelGraph.ConnectionEdge edge = new ApiModelGraph.ConnectionEdge(tn.getId(), outIdx, srcNode.getId(), pref.portIndex());
            Double oldMachineCount = shiftDown ? srcNode.getMachineCount() : null;
            Double newMachineCount = null;

            if (shiftDown) {
                double matchedCount = ApiSolver.calculateConsumerMatchCount(graph, tn, outIdx, srcNode, pref.portIndex());
                newMachineCount = matchedCount;
                srcNode.setMachineCount(matchedCount);
                ClientGuiNode sw = screen.findWidgetForNode(srcNode);
                if (sw != null) {
                    sw.updateCountBuffer();
                    sw.invalidateCache();
                }
            }

            subCmds.add(new ApiHistoryCommands.ConnectWire(edge, shiftDown ? srcNode.getId() : null, oldMachineCount, newMachineCount));
            return 1;
        }
    }

    public static final class Single {

        private Single() {}

        public static void handleSingleWireDrop(
                ClientGuiNode wireStartNode,
                int wireStartPortIdx,
                boolean wireStartIsInput,
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiScreen screen,
                ApiModelGraph graph,
                ClientGuiCanvas.QuickAdd quickAddMarkerHandler
        ) {
            boolean connected = false;
            for (ClientGuiNode targetWidget : screen.getNodeWidgets()) {
                if (targetWidget != wireStartNode && targetWidget.isPointInside(canvasMouseX, canvasMouseY)) {
                    if (graph != null && graph.isNodeInFoldedOrEmbeddedFrame(targetWidget.getNode().getId())) {
                        continue;
                    }
                    connected = tryConnectToPort(wireStartNode, wireStartPortIdx, wireStartIsInput, targetWidget, canvasMouseX, canvasMouseY, graph, screen);
                    if (connected) break;
                }
            }

            if (!connected && graph != null) {
                connected = tryConnectToFoldedPort(wireStartNode, wireStartPortIdx, wireStartIsInput, canvasMouseX, canvasMouseY, graph, screen);
            }

            if (!connected && graph != null) {
                connected = tryConnectToEmbeddedPort(wireStartNode, wireStartPortIdx, wireStartIsInput, canvasMouseX, canvasMouseY, graph, screen);
            }

            if (!connected && graph != null) {
                connected = tryDropWireOnSharedFrame(wireStartNode, wireStartPortIdx, wireStartIsInput, canvasMouseX, canvasMouseY, graph, screen);
            }

            if (!connected && screen.getSearchDialog() != null) {
                handleContextualWireDrag(wireStartNode, wireStartPortIdx, wireStartIsInput, canvasMouseX, canvasMouseY, screen, quickAddMarkerHandler);
            }
            screen.clearPortSelection();
        }

        private static boolean tryConnectToPort(
                ClientGuiNode wireStartNode,
                int wireStartPortIdx,
                boolean wireStartIsInput,
                ClientGuiNode targetWidget,
                double canvasMouseX,
                double canvasMouseY,
                ApiModelGraph graph,
                ClientGuiScreen screen
        ) {
            if (wireStartPortIdx < 0) return false;
            if (!wireStartIsInput) {
                int inPortIdx = targetWidget.getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
                if (inPortIdx >= 0) {
                    handleForwardWireConnect(wireStartNode, wireStartPortIdx, targetWidget, graph, inPortIdx, screen);
                    return true;
                }
            } else {
                int outPortIdx = targetWidget.getHoveredOutputPortIndex(canvasMouseX, canvasMouseY);
                if (outPortIdx >= 0) {
                    handleReverseWireConnect(wireStartNode, wireStartPortIdx, targetWidget, graph, outPortIdx, screen);
                    return true;
                }
            }
            return false;
        }

        private static void handleForwardWireConnect(ClientGuiNode wireStartNode, int wireStartPortIdx, ClientGuiNode targetWidget, ApiModelGraph graph, int inPortIdx, ClientGuiScreen screen) {
            if (wireStartPortIdx < 0 || inPortIdx < 0) return;
            ApiModelNode fromNode = wireStartNode.getNode();
            ApiModelNode toNode = targetWidget.getNode();

            bindRerouteStacks(fromNode, toNode, wireStartPortIdx, inPortIdx);
            alignAlternativeFluids(fromNode, toNode, wireStartPortIdx, inPortIdx, targetWidget, wireStartNode);

            ApiModelGraph.ConnectionEdge newEdge = new ApiModelGraph.ConnectionEdge(fromNode.getId(), wireStartPortIdx, toNode.getId(), inPortIdx);
            graph.addConnection(fromNode.getId(), wireStartPortIdx, toNode.getId(), inPortIdx);

            boolean shiftDown = CalcBoardClient.Safety.isShiftDown();
            Double oldMachineCount = shiftDown ? toNode.getMachineCount() : null;
            Double newMachineCount = null;

            if (shiftDown && wireStartPortIdx >= 0 && wireStartPortIdx < fromNode.getOutputs().size() && inPortIdx >= 0 && inPortIdx < toNode.getInputs().size()) {
                double matchedCount = ApiSolver.calculateConsumerMatchCount(graph, fromNode, wireStartPortIdx, toNode, inPortIdx);
                newMachineCount = matchedCount;
                toNode.setMachineCount(matchedCount);
                targetWidget.updateCountBuffer();
                targetWidget.invalidateCache();

                ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(
                        Component.translatable("message.gtcalcboard.shift_connect_matched", toNode.getName(), ClientGuiEditors.Count.formatCount(matchedCount))
                ));
                CalcBoardClient.Safety.playSoundSafely(
                        SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F)
                );
            } else {
                CalcBoardClient.Safety.playSoundSafely(
                        SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F)
                );
            }

            screen.recordCommand(new ApiHistoryCommands.ConnectWire(newEdge, shiftDown ? toNode.getId() : null, oldMachineCount, newMachineCount));
            screen.markSummaryDirty();
            MinecraftForge.EVENT_BUS.post(new ApiModelEvents.Graph.WireConnected(graph, newEdge, shiftDown));
        }

        private static void handleReverseWireConnect(ClientGuiNode wireStartNode, int wireStartPortIdx, ClientGuiNode targetWidget, ApiModelGraph graph, int outPortIdx, ClientGuiScreen screen) {
            if (wireStartPortIdx < 0 || outPortIdx < 0) return;
            ApiModelNode fromNode = targetWidget.getNode();
            ApiModelNode toNode = wireStartNode.getNode();

            bindRerouteStacks(fromNode, toNode, outPortIdx, wireStartPortIdx);
            alignAlternativeFluids(fromNode, toNode, outPortIdx, wireStartPortIdx, targetWidget, wireStartNode);

            ApiModelGraph.ConnectionEdge newEdge = new ApiModelGraph.ConnectionEdge(fromNode.getId(), outPortIdx, toNode.getId(), wireStartPortIdx);
            graph.addConnection(fromNode.getId(), outPortIdx, toNode.getId(), wireStartPortIdx);

            boolean shiftDown = CalcBoardClient.Safety.isShiftDown();
            Double oldMachineCount = shiftDown ? fromNode.getMachineCount() : null;
            Double newMachineCount = null;

            if (shiftDown && outPortIdx >= 0 && outPortIdx < fromNode.getOutputs().size() && wireStartPortIdx >= 0 && wireStartPortIdx < toNode.getInputs().size()) {
                double matchedCount = ApiSolver.calculateProducerMatchCount(graph, fromNode, outPortIdx, toNode, wireStartPortIdx);
                newMachineCount = matchedCount;
                fromNode.setMachineCount(matchedCount);
                targetWidget.updateCountBuffer();
                targetWidget.invalidateCache();

                ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(
                        Component.translatable("message.gtcalcboard.shift_connect_matched", fromNode.getName(), ClientGuiEditors.Count.formatCount(matchedCount))
                ));
                CalcBoardClient.Safety.playSoundSafely(
                        SimpleSoundInstance.forUI(SoundEvents.PLAYER_LEVELUP, 1.2F)
                );
            } else {
                CalcBoardClient.Safety.playSoundSafely(
                        SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F)
                );
            }

            screen.recordCommand(new ApiHistoryCommands.ConnectWire(newEdge, shiftDown ? fromNode.getId() : null, oldMachineCount, newMachineCount));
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

        public static void alignAlternativeFluids(
                ApiModelNode fromNode,
                ApiModelNode toNode,
                int outIdx,
                int inIdx,
                ClientGuiNode w1,
                ClientGuiNode w2
        ) {
            if (outIdx < 0 || outIdx >= fromNode.getOutputs().size() || inIdx < 0 || inIdx >= toNode.getInputs().size()) return;

            ApiModelRecipe.Stack outStack = fromNode.getOutputs().get(outIdx);
            ApiModelRecipe.Stack inStack = toNode.getInputs().get(inIdx);

            if (inStack.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(toNode)) {
                inStack.setAlternatives(CompatSteam.Recipes.getAllBoilingFluidInputs());
            }

            boolean matched = Connection.matchesIngredient(outStack, inStack);
            if (matched) {
                if (inStack.isFluid() && CompatSteam.Recipes.isDynamoToBoilerConvertible(toNode)) {
                    CompatSteam.Recipes.updateBoilerFluidRecipe(toNode, inStack.getId());
                }
                if (w1 != null) w1.invalidateCache();
                if (w2 != null) w2.invalidateCache();
            }
        }

        private static void handleContextualWireDrag(
                ClientGuiNode wireStartNode,
                int wireStartPortIdx,
                boolean wireStartIsInput,
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiScreen screen,
                ClientGuiCanvas.QuickAdd quickAddMarkerHandler
        ) {
            double[] startPort = getWireStartPortCoordinates(wireStartNode, wireStartPortIdx, wireStartIsInput);
            double dragDist = Math.hypot(canvasMouseX - startPort[0], canvasMouseY - startPort[1]);
            if (dragDist < 15.0) return;

            ApiModelNode srcNode = wireStartNode.getNode();
            boolean shiftDown = CalcBoardClient.Safety.isShiftDown();
            ApiModelRecipe.Stack stack = extractWireStartStack(wireStartNode, wireStartPortIdx, wireStartIsInput, srcNode);
            // Ctrl on release keeps the small popup, for junctions, drains and voiding.
            if (CalcBoardClient.Safety.isControlDown()) {
                quickAddMarkerHandler.triggerContextualMarker(canvasMouseX, canvasMouseY, srcNode, wireStartPortIdx, wireStartIsInput, stack, shiftDown);
            } else {
                screen.getSearchDialog().openForContextualWire(srcNode, wireStartPortIdx, wireStartIsInput, stack, canvasMouseX, canvasMouseY, shiftDown);
            }
        }

        private static double[] getWireStartPortCoordinates(ClientGuiNode wireStartNode, int wireStartPortIdx, boolean wireStartIsInput) {
            ApiModelNode srcNode = wireStartNode.getNode();
            ApiModelGraph graph = srcNode != null ? srcNode.getParentGraph() : null;
            if (graph != null && graph.isNodeInEmbeddedPanel(srcNode.getId())) {
                ApiModelBox frame = graph.getEmbeddedFrameForNode(srcNode.getId());
                return ClientRenderPanel.getEmbeddedPortAnchor(frame, srcNode, wireStartPortIdx, wireStartIsInput);
            }
            double x = wireStartIsInput ? wireStartNode.getInputPortX(wireStartPortIdx) : wireStartNode.getOutputPortX(wireStartPortIdx);
            double y = wireStartIsInput ? wireStartNode.getInputPortY(wireStartPortIdx) : wireStartNode.getOutputPortY(wireStartPortIdx);
            return new double[]{x, y};
        }

        private static ApiModelRecipe.Stack extractWireStartStack(ClientGuiNode wireStartNode, int wireStartPortIdx, boolean wireStartIsInput, ApiModelNode srcNode) {
            if (wireStartIsInput) {
                if (wireStartPortIdx >= 0 && wireStartPortIdx < srcNode.getInputs().size()) {
                    return srcNode.getInputs().get(wireStartPortIdx);
                }
            } else {
                if (wireStartPortIdx >= 0 && wireStartPortIdx < srcNode.getOutputs().size()) {
                    return srcNode.getOutputs().get(wireStartPortIdx);
                }
            }
            return null;
        }

        private static boolean tryConnectToFoldedPort(
                ClientGuiNode wireStartNode,
                int wireStartPortIdx,
                boolean wireStartIsInput,
                double canvasMouseX,
                double canvasMouseY,
                ApiModelGraph graph,
                ClientGuiScreen screen
        ) {
            var hit = com.gtceu.calcboard.ClientRenderBox.findHoveredFoldedPort(graph, canvasMouseX, canvasMouseY);
            if (hit == null || hit.port().internalOrigins().isEmpty()) return false;

            ApiModelNode startNode = wireStartNode.getNode();
            if (!wireStartIsInput) {
                if (!hit.isInput()) return false;
                ApiModelNode.PortOrigin targetOrigin = findBestMatchingOrigin(graph, startNode, wireStartPortIdx, false, hit.port());
                if (targetOrigin == null) return false;

                ApiModelNode toNode = graph.findNodeById(targetOrigin.internalNodeId());
                if (toNode == null) return false;

                int inPortIdx = targetOrigin.internalPortIndex();
                bindRerouteStacks(startNode, toNode, wireStartPortIdx, inPortIdx);
                graph.addConnection(startNode.getId(), wireStartPortIdx, toNode.getId(), inPortIdx);
                screen.recordCommand(new ApiHistoryCommands.ConnectWire(new ApiModelGraph.ConnectionEdge(startNode.getId(), wireStartPortIdx, toNode.getId(), inPortIdx)));
                screen.markSummaryDirty();
                if (screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
                return true;
            } else {
                if (hit.isInput()) return false;
                ApiModelNode.PortOrigin sourceOrigin = findBestMatchingOrigin(graph, startNode, wireStartPortIdx, true, hit.port());
                if (sourceOrigin == null) return false;

                ApiModelNode fromNode = graph.findNodeById(sourceOrigin.internalNodeId());
                if (fromNode == null) return false;

                int outPortIdx = sourceOrigin.internalPortIndex();
                bindRerouteStacks(fromNode, startNode, outPortIdx, wireStartPortIdx);
                graph.addConnection(fromNode.getId(), outPortIdx, startNode.getId(), wireStartPortIdx);
                screen.recordCommand(new ApiHistoryCommands.ConnectWire(new ApiModelGraph.ConnectionEdge(fromNode.getId(), outPortIdx, startNode.getId(), wireStartPortIdx)));
                screen.markSummaryDirty();
                if (screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
                return true;
            }
        }

        private static ApiModelNode.PortOrigin findBestMatchingOrigin(
                ApiModelGraph graph,
                ApiModelNode otherNode,
                int otherPortIdx,
                boolean otherIsInput,
                com.gtceu.calcboard.ApiSolverTopology.AggregatedFoldedPort foldedPort
        ) {
            ApiModelRecipe.Stack otherStack = otherIsInput
                    ? (otherPortIdx >= 0 && otherPortIdx < otherNode.getInputs().size() ? otherNode.getInputs().get(otherPortIdx) : null)
                    : (otherPortIdx >= 0 && otherPortIdx < otherNode.getOutputs().size() ? otherNode.getOutputs().get(otherPortIdx) : null);

            for (ApiModelNode.PortOrigin origin : foldedPort.internalOrigins()) {
                ApiModelNode internalNode = graph.findNodeById(origin.internalNodeId());
                if (internalNode == null) continue;
                ApiModelRecipe.Stack internalStack = foldedPort.isInput()
                        ? (origin.internalPortIndex() >= 0 && origin.internalPortIndex() < internalNode.getInputs().size() ? internalNode.getInputs().get(origin.internalPortIndex()) : null)
                        : (origin.internalPortIndex() >= 0 && origin.internalPortIndex() < internalNode.getOutputs().size() ? internalNode.getOutputs().get(origin.internalPortIndex()) : null);

                if (otherStack != null && internalStack != null && otherStack.matchesOrAlternative(internalStack)) {
                    return origin;
                }
            }
            return foldedPort.internalOrigins().get(0);
        }

        private static boolean tryConnectToEmbeddedPort(
                ClientGuiNode wireStartNode,
                int wireStartPortIdx,
                boolean wireStartIsInput,
                double canvasMouseX,
                double canvasMouseY,
                ApiModelGraph graph,
                ClientGuiScreen screen
        ) {
            var hit = com.gtceu.calcboard.ClientRenderPanel.findHoveredEmbeddedPort(graph, canvasMouseX, canvasMouseY);
            if (hit == null || hit.subNode() == null) return false;

            ClientGuiNode targetWidget = screen.findWidgetForNode(hit.subNode());
            if (targetWidget == null) return false;

            if (!wireStartIsInput) {
                if (!hit.isInput()) return false;
                handleForwardWireConnect(wireStartNode, wireStartPortIdx, targetWidget, graph, hit.portIndex(), screen);
                return true;
            } else {
                if (hit.isInput()) return false;
                handleReverseWireConnect(wireStartNode, wireStartPortIdx, targetWidget, graph, hit.portIndex(), screen);
                return true;
            }
        }

        private static boolean tryDropWireOnSharedFrame(
                ClientGuiNode wireStartNode,
                int wireStartPortIdx,
                boolean wireStartIsInput,
                double canvasMouseX,
                double canvasMouseY,
                ApiModelGraph graph,
                ClientGuiScreen screen
        ) {
            if (graph == null || wireStartNode == null || wireStartPortIdx < 0) return false;

            ApiModelBox targetFrame = null;
            for (int i = graph.getFrames().size() - 1; i >= 0; i--) {
                ApiModelBox f = graph.getFrames().get(i);
                if (f != null && f.isPointInside(canvasMouseX, canvasMouseY)) {
                    targetFrame = f;
                    break;
                }
            }
            if (targetFrame == null) return false;

            ClientGui.PortRef portRef = new ClientGui.PortRef(wireStartNode.getNode().getId(), wireStartIsInput, wireStartPortIdx);
            Set<ClientGui.PortRef> singlePortSet = Collections.singleton(portRef);

            boolean autoConnected = Bundle.handleBundleConnectToFrame(targetFrame, singlePortSet, screen);
            if (autoConnected) {
                return true;
            }

            if (targetFrame.isSharedMachineFrame()) {
                ApiModelNode srcNode = wireStartNode.getNode();
                ApiModelRecipe.Stack stack = extractWireStartStack(wireStartNode, wireStartPortIdx, wireStartIsInput, srcNode);
                boolean shiftDown = CalcBoardClient.Safety.isShiftDown();

                screen.openRecipeSearchForSharedFrameWithWireContext(
                        targetFrame,
                        srcNode,
                        wireStartPortIdx,
                        wireStartIsInput,
                        stack,
                        shiftDown
                );
                return true;
            }

            return false;
        }
    }

    public static final class Connection {

        private Connection() {}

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
            for (ApiModelGraph.ConnectionEdge e : graph.getConnections()) {
                if (e.fromNodeId().equals(fromNodeId) && e.outputIndex() == outIdx &&
                        e.toNodeId().equals(toNodeId) && e.inputIndex() == inIdx) {
                    return true;
                }
            }
            return false;
        }
    }

    public static class Interaction {

        private ClientGuiNode wireStartNode = null;
        private int wireStartPortIdx = -1;
        private boolean wireStartIsInput = false;
        private com.gtceu.calcboard.ApiModelBox wireStartFoldedFrame = null;
        private int wireStartFoldedPortRow = -1;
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
            this.wireStartNode = null;
            this.wireStartPortIdx = -1;
            this.wireStartIsInput = false;
            this.wireStartFoldedFrame = null;
            this.wireStartFoldedPortRow = -1;
        }

        public void startWire(ClientGuiNode widget, int portIdx, boolean isInput) {
            this.wireStartNode = widget;
            this.wireStartPortIdx = portIdx;
            this.wireStartIsInput = isInput;
            this.wireStartFoldedFrame = null;
            this.wireStartFoldedPortRow = -1;
        }

        public void startWireFromFolded(ClientGuiNode widget, int portIdx, boolean isInput, com.gtceu.calcboard.ApiModelBox frame, int portRow) {
            this.wireStartNode = widget;
            this.wireStartPortIdx = portIdx;
            this.wireStartIsInput = isInput;
            this.wireStartFoldedFrame = frame;
            this.wireStartFoldedPortRow = portRow;
        }

        public void startWireFromEmbedded(ClientGuiNode widget, int portIdx, boolean isInput, com.gtceu.calcboard.ApiModelBox frame) {
            this.wireStartNode = widget;
            this.wireStartPortIdx = portIdx;
            this.wireStartIsInput = isInput;
            this.wireStartFoldedFrame = null;
            this.wireStartFoldedPortRow = -1;
        }

        public boolean handlePortClick(
                ClientGuiNode widget,
                double canvasMouseX,
                double canvasMouseY,
                int button,
                ClientGuiScreen screen
        ) {
            int outPortIdx = widget.getHoveredOutputPortIndex(canvasMouseX, canvasMouseY);
            if (outPortIdx >= 0) {
                return handleOutputPortClick(widget, outPortIdx, button, screen);
            }

            int inPortIdx = widget.getHoveredInputPortIndex(canvasMouseX, canvasMouseY);
            if (inPortIdx >= 0) {
                return handleInputPortClick(widget, inPortIdx, button, screen);
            }

            return false;
        }

        private boolean handleOutputPortClick(ClientGuiNode widget, int outPortIdx, int button, ClientGuiScreen screen) {

            if (button == 1) {
                if (ClientGuiNode.isVoidToggleModifier()) {
                    widget.toggleOutputPortVoid(outPortIdx);
                    return true;
                }
                widget.handlePortRightClick(false, outPortIdx);
                return true;
            }

            if (button != 0) return false;

            boolean ctrl = CalcBoardClient.Safety.isControlDown();
            boolean shift = CalcBoardClient.Safety.isShiftDown();
            String nodeId = widget.getNode().getId();

            if (ctrl) {
                screen.openTargetOutputRateDialog(widget.getNode(), outPortIdx);
                return true;
            }
            if (shift) {
                screen.selectPortRange(nodeId, false, outPortIdx);
                return true;
            }

            if (!screen.isPortSelected(nodeId, false, outPortIdx) || screen.getSelectedPorts().size() <= 1) {
                screen.clearPortSelection();
                screen.selectPort(nodeId, false, outPortIdx, false);
            }

            wireStartNode = widget;
            wireStartPortIdx = outPortIdx;
            wireStartIsInput = false;
            return true;
        }

        private boolean handleInputPortClick(ClientGuiNode widget, int inPortIdx, int button, ClientGuiScreen screen) {

            if (button == 1) {
                if (CalcBoardClient.Safety.isShiftDown()) {
                    return scaleLoopOnShiftClick(widget, inPortIdx, screen);
                }
                widget.handlePortRightClick(true, inPortIdx);
                return true;
            }

            if (button != 0) return false;

            boolean ctrl = CalcBoardClient.Safety.isControlDown();
            boolean shift = CalcBoardClient.Safety.isShiftDown();
            String nodeId = widget.getNode().getId();

            if (ctrl) {
                screen.toggleSelectPort(nodeId, true, inPortIdx);
                return true;
            }
            if (shift) {
                screen.selectPortRange(nodeId, true, inPortIdx);
                return true;
            }

            if (!screen.isPortSelected(nodeId, true, inPortIdx) || screen.getSelectedPorts().size() <= 1) {
                screen.clearPortSelection();
                screen.selectPort(nodeId, true, inPortIdx, false);
            }

            wireStartNode = widget;
            wireStartPortIdx = inPortIdx;
            wireStartIsInput = true;
            return true;
        }

        public boolean handleWireClick(
                double canvasMouseX,
                double canvasMouseY,
                int button,
                ClientGuiScreen screen
        ) {
            ApiModelGraph.ConnectionEdge hoveredEdge = screen.findHoveredWire(canvasMouseX, canvasMouseY, 8.0);
            if (hoveredEdge == null) return false;

            if (button == 0) {
                return handleWireDoubleClick(hoveredEdge, canvasMouseX, canvasMouseY, screen);
            }
            if (button == 1) {
                return handleWireCut(hoveredEdge, screen);
            }
            return false;
        }

        private boolean handleWireDoubleClick(
                ApiModelGraph.ConnectionEdge clickedEdge,
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiScreen screen
        ) {
            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            ApiModelNode fromNode = graph.findNodeById(clickedEdge.fromNodeId());
            ApiModelNode toNode = graph.findNodeById(clickedEdge.toNodeId());
            if (fromNode == null || toNode == null) return false;

            long now = System.currentTimeMillis();
            if (now - lastWireClickTime < 350 && clickedEdge.equals(lastClickedEdge)) {
                insertJunctionNode(clickedEdge, fromNode, toNode, canvasMouseX, canvasMouseY, screen);
                lastWireClickTime = 0;
                lastClickedEdge = null;
                return true;
            }
            lastWireClickTime = now;
            lastClickedEdge = clickedEdge;
            return true;
        }

        private void insertJunctionNode(
                ApiModelGraph.ConnectionEdge clickedEdge,
                ApiModelNode fromNode,
                ApiModelNode toNode,
                double canvasMouseX,
                double canvasMouseY,
                ClientGuiScreen screen
        ) {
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
            Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)
            );
        }

        private boolean handleWireCut(ApiModelGraph.ConnectionEdge cutEdge, ClientGuiScreen screen) {

            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return false;

            graph.removeConnection(cutEdge);
            screen.recordCommand(new ApiHistoryCommands.DisconnectWire(cutEdge));
            notifyDisconnect("message.gtcalcboard.disconnect_wire", screen);
            MinecraftForge.EVENT_BUS.post(new ApiModelEvents.Graph.WireDisconnected(graph, cutEdge));
            return true;
        }

        private void notifyDisconnect(String translatableKey, ClientGuiScreen screen) {
            screen.markSummaryDirty();
            ClientGuiWidgets.Notice.show(Component.literal("§c✕ ").append(Component.translatable(translatableKey)));
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_BREAK, 1.2F));
            }
        }

        public boolean handleWireScroll(
                double canvasMouseX,
                double canvasMouseY,
                double delta,
                ClientGuiScreen screen
        ) {
            if (screen == null) return false;
            ApiModelGraph.ConnectionEdge hoveredEdge = screen.findHoveredWire(canvasMouseX, canvasMouseY, 8.0);
            if (hoveredEdge == null) return false;

            ApiModelGraph graph = screen.getGraph();
            if (graph == null) return true;

            int deltaPri = delta > 0 ? 1 : -1;
            int currentPri = hoveredEdge.priority();
            int newPri = Math.max(0, Math.min(99, currentPri + deltaPri));

            if (newPri != currentPri) {
                graph.setConnectionPriority(
                        hoveredEdge.fromNodeId(),
                        hoveredEdge.outputIndex(),
                        hoveredEdge.toNodeId(),
                        hoveredEdge.inputIndex(),
                        newPri
                );
                screen.markSummaryDirty();
                if (screen.getWireRenderer() != null) {
                    screen.getWireRenderer().markDirty();
                }
                ClientTutorial.getInstance().onWirePriorityChanged(hoveredEdge, newPri);
                playPriorityChangeFeedback(newPri);
            }
            return true;
        }

        private void playPriorityChangeFeedback(int newPri) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                float pitch = (float) Math.min(2.0, 1.0 + (newPri * 0.05));
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
            }
            ClientGuiWidgets.Notice.show(
                    Component.literal("§6★ ").append(
                            Component.translatable("gui.gtcalcboard.toast.priority_changed", String.valueOf(newPri))
                    )
            );
        }

        public boolean handleWireReleased(
                double mouseX,
                double mouseY,
                int button,
                ClientGuiScreen screen,
                ClientGuiCanvas.QuickAdd quickAddMarkerHandler
        ) {
            if (wireStartNode == null || button != 0) return false;

            double canvasMouseX = screen.toCanvasX(mouseX);
            double canvasMouseY = screen.toCanvasY(mouseY);
            ApiModelGraph graph = screen.getGraph();

            boolean isBundle = screen.hasSelectedPorts()
                    && screen.isPortSelected(wireStartNode.getNode().getId(), wireStartIsInput, wireStartPortIdx)
                    && screen.getSelectedPorts().size() > 1;

            if (isBundle) {
                Bundle.handleBundleDrop(canvasMouseX, canvasMouseY, wireStartNode, screen);
            } else {
                Single.handleSingleWireDrop(wireStartNode, wireStartPortIdx, wireStartIsInput, canvasMouseX, canvasMouseY, screen, graph, quickAddMarkerHandler);
            }

            cancelWireDrag();
            return true;
        }

        public void renderWireDrag(GuiGraphics graphics, ClientGuiScreen screen, double mouseX, double mouseY) {
            if (wireStartNode == null) return;

            double canvasMouseX = screen.toCanvasX(mouseX);
            double canvasMouseY = screen.toCanvasY(mouseY);

            double startX;
            double startY;
            if (wireStartFoldedFrame != null && wireStartFoldedPortRow >= 0) {
                startX = wireStartIsInput
                        ? (wireStartFoldedFrame.getPosX() + 6.0)
                        : (wireStartFoldedFrame.getPosX() + wireStartFoldedFrame.getWidth() - 6.0);
                startY = wireStartFoldedFrame.getPosY() + 64.0 + wireStartFoldedPortRow * 18.0 + 8.0;
            } else if (screen.getGraph() != null && screen.getGraph().isNodeInEmbeddedPanel(wireStartNode.getNode().getId())) {
                com.gtceu.calcboard.ApiModelBox embFrame = screen.getGraph().getEmbeddedFrameForNode(wireStartNode.getNode().getId());
                double[] anchor = com.gtceu.calcboard.ClientRenderPanel.getEmbeddedPortAnchor(embFrame, wireStartNode.getNode(), wireStartPortIdx, wireStartIsInput);
                startX = anchor[0];
                startY = anchor[1];
            } else {
                startX = wireStartIsInput ? wireStartNode.getInputPortX(wireStartPortIdx) : wireStartNode.getOutputPortX(wireStartPortIdx);
                startY = wireStartIsInput ? wireStartNode.getInputPortY(wireStartPortIdx) : wireStartNode.getOutputPortY(wireStartPortIdx);
            }

            int wireColor = 0xFF38BDF8;
            if (wireStartIsInput) {
                if (wireStartPortIdx >= 0 && wireStartPortIdx < wireStartNode.getNode().getInputs().size()) {
                    wireColor = wireStartNode.getNode().getInputs().get(wireStartPortIdx).isFluid() ? 0xFF0284C7 : 0xFFF59E0B;
                }
                ClientRender.Connections.renderBezier(graphics, (float) canvasMouseX, (float) canvasMouseY, (float) startX, (float) startY, wireColor, 2.5F);
            } else {
                if (wireStartPortIdx >= 0 && wireStartPortIdx < wireStartNode.getNode().getOutputs().size()) {
                    wireColor = wireStartNode.getNode().getOutputs().get(wireStartPortIdx).isFluid() ? 0xFF0284C7 : 0xFFF59E0B;
                }
                ClientRender.Connections.renderBezier(graphics, (float) startX, (float) startY, (float) canvasMouseX, (float) canvasMouseY, wireColor, 2.5F);
            }
        }

        private boolean scaleLoopOnShiftClick(ClientGuiNode widget, int inPortIdx, ClientGuiScreen screen) {
            if (screen == null || screen.getGraph() == null || widget == null) {
                return true;
            }
            var stats = screen.getGraph().getInputPortStats(widget.getNode(), inPortIdx);
            if (stats != null && stats.isSteadyStateRecirculating()) {
                screen.scaleLoopToSteadyState(widget.getNode().getId());
                return true;
            }
            var meta = com.gtceu.calcboard.ApiSolverLinear.Matrix.findDampedLoopMetaForNode(screen.getGraph(), widget.getNode());
            if (meta != null) {
                screen.scaleLoopToSteadyState(widget.getNode().getId());
                return true;
            }
            return true;
        }
    }
}
