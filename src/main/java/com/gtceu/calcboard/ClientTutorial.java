package com.gtceu.calcboard;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.common.MinecraftForge;

/**
 * The tutorial: the step-by-step basic tutorial, the fast track and the academy chapters
 * ({@link ClientTutorialTracks}). Board actions report in through the on... methods, and the board asks
 * the is...Glowing methods which button or slot to highlight.
 */
public class ClientTutorial {
    private static final ResourceLocation ELECTRIC_BLAST_FURNACE_ID = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
    private static final ClientTutorial INSTANCE = new ClientTutorial();

    static {
        // Each event also looks up the tutorial page, which stops the tutorial if that page was deleted.
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener((CoreModelEvents.Graph.WireConnected e) -> {
            if (INSTANCE.isTutorialGraph(e.getGraph())) INSTANCE.onWireConnected(e.isShiftDown());
        });
        bus.addListener((CoreModelEvents.Graph.WireDisconnected e) -> {
            if (INSTANCE.isTutorialGraph(e.getGraph()) && INSTANCE.currentScreen != null) INSTANCE.currentScreen.rebuildBoardWidgets();
        });
        bus.addListener((CoreModelEvents.Graph.JunctionInserted e) -> {
            if (INSTANCE.isTutorialGraph(e.getGraph())) INSTANCE.onJunctionInserted();
        });
        bus.addListener((CoreModelEvents.Graph.JunctionConfigured e) -> INSTANCE.isTutorialGraph(e.getGraph()));
        bus.addListener((CoreModelEvents.Graph.PostSolve e) -> INSTANCE.isTutorialGraph(e.getGraph()));
    }

    private boolean active = false;
    private Step currentStep = Step.STEP_1_ADD_RECIPE;
    private ClientGui.ScreenContext currentScreen = null;
    private String tutorialPageId = null;

    private boolean fastTrackActive = false;
    private int fastTrackStepIndex = 0;
    private String activeChapterId = null;
    private int activeChapterStepIndex = 0;

    private String boilerNodeId = null;
    private String turbineNodeId = null;
    private String selectorNodeId = null;

    private boolean stepActionCompleted = false;
    private String stepResultDescKey = null;

    public static ClientTutorial getInstance() {
        return INSTANCE;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isStepActionCompleted() {
        return stepActionCompleted;
    }

    public String getStepResultDescKey() {
        return stepResultDescKey;
    }

    /** The user did what the step asks: show its result text, or move on when no board is open. */
    private void markStepActionCompleted(String resultDescKey) {
        if (!active || stepActionCompleted) return;
        if (currentScreen == null) {
            nextStep();
            return;
        }
        stepActionCompleted = true;
        stepResultDescKey = resultDescKey;
        playUiSound(1, 1.2f);
        currentScreen.rebuildBoardWidgets();
    }

    /** Completes the basic tutorial step if it is the current one. */
    private boolean complete(Step step) {
        if (currentStep != step) return false;
        markStepActionCompleted(step.getResultKey());
        return true;
    }

    private boolean inChapter(String chapterId, int index) {
        return chapterId.equals(activeChapterId) && activeChapterStepIndex == index;
    }

    /** Completes a chapter step if it is the current one. */
    private boolean completeChapter(String chapterId, int index) {
        if (!inChapter(chapterId, index)) return false;
        markStepActionCompleted(ClientTutorialTracks.getInstance().getChapterSteps(chapterId).get(index).resultDescKey());
        return true;
    }

    private boolean completeFastTrack(int index) {
        if (!fastTrackActive || fastTrackStepIndex != index) return false;
        markStepActionCompleted(ClientTutorialTracks.getInstance().getFastTrackSteps().get(index).resultDescKey());
        return true;
    }

    public Step getCurrentStep() {
        return currentStep;
    }

    public boolean isTutorialPage(String pageId) {
        return active && tutorialPageId != null && tutorialPageId.equals(pageId);
    }

    /** The tutorial's page. If it was deleted, the tutorial stops and this returns null. */
    private CoreStoragePages.Page getTutorialPage() {
        if (!active || tutorialPageId == null) return null;
        for (CoreStoragePages.Page p : CoreStorage.getInstance().getPages()) {
            if (tutorialPageId.equals(p.getId())) return p;
        }
        stopTutorial();
        return null;
    }

    private boolean isTutorialGraph(CoreModelGraph graph) {
        if (!active || graph == null) return false;
        CoreStoragePages.Page page = getTutorialPage();
        return page != null && page.getGraph() == graph;
    }

    public void startTutorial(ClientGui.ScreenContext screen) {
        begin(screen, false, null, Component.translatable("gui.gtcalcboard.tutorial.page_name").getString());
        onStepEnter(currentStep);
    }

    public void startFastTrack(ClientGui.ScreenContext screen) {
        begin(screen, true, null, Component.translatable("gui.gtcalcboard.tutorial.fast_track.page_name").getString());
        setupTrackStep(ClientTutorialTracks.getInstance().getFastTrackSteps(), 0);
    }

    public void startChapter(ClientGui.ScreenContext screen, String chapterId) {
        Chapter chapter = ClientTutorialTracks.getInstance().getChapter(chapterId);
        begin(screen, false, chapterId, chapter != null ? chapter.title().getString() : "Academy Chapter");
        setupTrackStep(ClientTutorialTracks.getInstance().getChapterSteps(chapterId), 0);
    }

    /** Resets progress and makes a new page for the tutorial, so the user's own pages are never touched. */
    private void begin(ClientGui.ScreenContext screen, boolean fastTrack, String chapterId, String pageName) {
        currentScreen = screen;
        active = true;
        fastTrackActive = fastTrack;
        fastTrackStepIndex = 0;
        activeChapterId = chapterId;
        activeChapterStepIndex = 0;
        currentStep = Step.STEP_1_ADD_RECIPE;
        stepActionCompleted = false;
        stepResultDescKey = null;
        tutorialPageId = CoreStorage.getInstance().addPage(pageName).getId();

        if (screen != null) {
            screen.getSummaryOverlay().setCollapsed(true);
            screen.setPanX(screen.getScreenWidth() / 2.0);
            screen.setPanY(screen.getScreenHeight() / 2.0);
            screen.setZoom(1.0);
            screen.rebuildBoardWidgets();
        }
        playUiSound(0, 1.0f);
    }

    public void stopTutorial() {
        active = false;
        fastTrackActive = false;
        fastTrackStepIndex = 0;
        activeChapterId = null;
        activeChapterStepIndex = 0;
        currentStep = Step.STEP_1_ADD_RECIPE;
        boilerNodeId = null;
        turbineNodeId = null;
        selectorNodeId = null;
        tutorialPageId = null;
        stepActionCompleted = false;
        stepResultDescKey = null;
    }

    public void nextStep() {
        stepActionCompleted = false;
        stepResultDescKey = null;

        if (fastTrackActive || activeChapterId != null) {
            List<StepDef> steps = trackSteps();
            int index = fastTrackActive ? ++fastTrackStepIndex : ++activeChapterStepIndex;
            if (index >= steps.size()) {
                completeTutorial();
            } else {
                playUiSound(1, 1.2f);
                setupTrackStep(steps, index);
            }
            return;
        }

        // The basic tutorial ends after the module step.
        if (currentStep == Step.STEP_9_COMPOUND_MODULE || currentStep == Step.COMPLETED) {
            completeTutorial();
            return;
        }
        currentStep = Step.values()[currentStep.ordinal() + 1];
        playUiSound(1, 1.2f);
        onStepEnter(currentStep);
    }

    private List<StepDef> trackSteps() {
        return fastTrackActive ? ClientTutorialTracks.getInstance().getFastTrackSteps()
                : ClientTutorialTracks.getInstance().getChapterSteps(activeChapterId);
    }

    public boolean hasPreviousStep() {
        if (!active || currentStep == Step.COMPLETED) return false;
        if (fastTrackActive) return fastTrackStepIndex > 0;
        if (activeChapterId != null) return activeChapterStepIndex > 0;
        return currentStep.ordinal() > Step.STEP_1_ADD_RECIPE.ordinal();
    }

    public void previousStep() {
        if (!hasPreviousStep()) return;
        stepActionCompleted = false;
        stepResultDescKey = null;
        playUiSound(1, 0.9f);
        if (fastTrackActive || activeChapterId != null) {
            setupTrackStep(trackSteps(), fastTrackActive ? --fastTrackStepIndex : --activeChapterStepIndex);
        } else {
            currentStep = Step.values()[currentStep.ordinal() - 1];
            onStepEnter(currentStep);
        }
    }

    private void completeTutorial() {
        stepActionCompleted = false;
        stepResultDescKey = null;
        currentStep = Step.COMPLETED;
        playUiSound(2, 1.0f);
    }

    private void setupTrackStep(List<StepDef> steps, int index) {
        CoreStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null || index < 0 || index >= steps.size()) return;
        steps.get(index).setupAction().accept(tutPage);
        if (currentScreen != null) currentScreen.rebuildBoardWidgets();
    }

    /** Switches to the tutorial page and builds the practice board for a basic tutorial step. */
    private void onStepEnter(Step step) {
        CoreStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null) return;

        CoreStorage bm = CoreStorage.getInstance();
        if (bm.getActivePage() != tutPage) {
            int idx = bm.getPages().indexOf(tutPage);
            if (idx >= 0) bm.switchPage(idx);
        }

        CoreModelGraph graph = tutPage.getGraph();
        if (step == Step.STEP_2_DRAG_TO_SEARCH) {
            // Reuse a boiler, else anything that makes steam, else the first card, else add a boiler.
            CoreModelNode boiler = boilerNodeId != null ? graph.findNodeById(boilerNodeId) : null;
            if (boiler == null) {
                boiler = graph.getNodes().stream()
                        .filter(n -> !n.isReroute() && n.getOutputs().stream().anyMatch(out -> "Steam".equalsIgnoreCase(out.getDisplayName())
                                || (out.getId() != null && "steam".equals(out.getId().getPath()))))
                        .findFirst().orElse(graph.getNodes().isEmpty() ? null : graph.getNodes().get(0));
            }
            if (boiler == null) {
                boiler = newBoiler(-180, -50);
                graph.addNode(boiler);
            }
            boilerNodeId = boiler.getId();
        } else if (step.ordinal() >= Step.STEP_3_JUNCTION.ordinal() && step.ordinal() <= Step.STEP_9_COMPOUND_MODULE.ordinal()) {
            ensureBoilerAndTurbineExist(graph);
            CoreModelNode boiler = graph.findNodeById(boilerNodeId);
            CoreModelNode turbine = graph.findNodeById(turbineNodeId);
            switch (step) {
                case STEP_3_JUNCTION -> {
                    // A direct wire for the user to double-click
                    if (!connected(graph, boiler.getId(), turbine.getId())) graph.addConnection(boiler.getId(), 0, turbine.getId(), 0);
                }
                case STEP_4_SHIFT_WIRING -> {
                    turbine.setMachineCount(1.0);
                    if (firstJunction(graph) == null) {
                        CoreModelNode junction = addJunctionAfter(graph, boiler);
                        graph.addConnection(junction.getId(), 0, turbine.getId(), 0);
                    }
                }
                case STEP_5_JUNCTION_ETA -> {
                    CoreModelNode junction = firstJunction(graph);
                    if (junction == null) junction = addJunctionAfter(graph, boiler);
                    junction.setTargetBatchAmount(1000.0);
                    turbine.setMachineCount(5.0);
                    if (!connected(graph, junction.getId(), turbine.getId())) graph.addConnection(junction.getId(), 0, turbine.getId(), 0);
                }
                case STEP_6_MACHINE_SELECTOR -> {
                    if (selectorNodeId == null || graph.findNodeById(selectorNodeId) == null) {
                        CoreModelNode furnace = CoreModelNode.create(ResourceLocation.tryParse("gtceu:lv_electric_blast_furnace"), "Iron Ingot to Steel", 200.0, 120.0, CoreModelTypes.Voltage.LV);
                        furnace.setRecipeCategoryId(ELECTRIC_BLAST_FURNACE_ID);
                        furnace.setAvailableWorkstations(List.of(ResourceLocation.tryParse("gtceu:lv_electric_blast_furnace"), ELECTRIC_BLAST_FURNACE_ID));
                        furnace.addInput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
                        furnace.addOutput(CoreModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:steel_ingot"), "Steel Ingot", 1.0));
                        furnace.setPos(340, -50);
                        furnace.setMachineCount(1.0);
                        furnace.setMultiblock(false);
                        selectorNodeId = furnace.getId();
                        graph.addNode(furnace);
                    }
                }
                case STEP_7_MACHINE_CONFIG -> turbine.setMachineCount(5.0);
                case STEP_8_GROUP_FRAME -> graph.clearFrames();
                case STEP_9_COMPOUND_MODULE -> {
                    if (graph.getFrames().isEmpty()) {
                        graph.addFrame(CoreModelBox.createFromNodes(Component.translatable("gui.gtcalcboard.default_frame_name").getString(),
                                List.of(boiler, turbine), CoreModelBox.COLOR_BLUE));
                    }
                    if (currentScreen != null) currentScreen.getSummaryOverlay().setCollapsed(false);
                }
                default -> { }
            }
        } else {
            return;
        }
        if (currentScreen != null) currentScreen.rebuildBoardWidgets();
    }

    private void ensureBoilerAndTurbineExist(CoreModelGraph graph) {
        if (boilerNodeId == null || graph.findNodeById(boilerNodeId) == null) {
            CoreModelNode boiler = newBoiler(-180, -50);
            boilerNodeId = boiler.getId();
            graph.addNode(boiler);
        }
        if (turbineNodeId == null || graph.findNodeById(turbineNodeId) == null) {
            CoreModelNode turbine = newTurbine(80, -50);
            turbineNodeId = turbine.getId();
            graph.addNode(turbine);
        }
    }

    /** A junction right of the boiler, carrying its first output and wired from it. */
    private static CoreModelNode addJunctionAfter(CoreModelGraph graph, CoreModelNode boiler) {
        CoreModelNode junction = CoreModelNode.createReroute(boiler.getPosX() + 180, boiler.getPosY() + 20);
        if (!boiler.getOutputs().isEmpty()) junction.bindRerouteIngredient(boiler.getOutputs().get(0).copy());
        graph.addNode(junction);
        graph.addConnection(boiler.getId(), 0, junction.getId(), 0);
        return junction;
    }

    static CoreModelNode newBoiler(double x, double y) {
        CoreModelNode boiler = CoreModelNode.create("Boiler (Tutorial)", 20.0, 0.0, CoreModelTypes.Voltage.LV);
        boiler.setEnergyType(CoreModelTypes.Energy.HEAT_OR_SELF);
        boiler.addOutput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
        boiler.setPos(x, y);
        boiler.setMachineCount(1.0);
        return boiler;
    }

    static CoreModelNode newTurbine(double x, double y) {
        CoreModelNode turbine = CoreModelNode.create("Steam Turbine (Tutorial)", 20.0, 64.0, CoreModelTypes.Voltage.LV);
        turbine.setGenerator(true);
        turbine.addInput(CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 100.0, 1.0));
        turbine.setPos(x, y);
        turbine.setMachineCount(1.0);
        return turbine;
    }

    static boolean connected(CoreModelGraph graph, String fromId, String toId) {
        return graph.getConnections().stream().anyMatch(c -> c.fromNodeId().equals(fromId) && c.toNodeId().equals(toId));
    }

    /** The first card (not a junction) with this name, or null. */
    static CoreModelNode findNode(CoreModelGraph graph, String name) {
        return graph.getNodes().stream().filter(n -> !n.isReroute() && name.equals(n.getName())).findFirst().orElse(null);
    }

    private static CoreModelNode firstJunction(CoreModelGraph graph) {
        return graph.getNodes().stream().filter(CoreModelNode::isReroute).findFirst().orElse(null);
    }

    // --- What the user did. Each may complete the current step. ---

    public void onPanOrZoom() {}

    public void onRecipeLookup() {}

    public void onNodeRenamed() {}

    public void onNodeRemoved(CoreModelNode node) {}

    public void onSubpageEntered() {}

    public void onSelectAll() {}

    public void onPasted() {}

    public void onCut() {}

    public void onUndo() {}

    public void onRedo() {}

    public void onNodeAdded(CoreModelNode node) {
        if (!active || stepActionCompleted || completeFastTrack(0)) return;
        if (currentStep == Step.STEP_1_ADD_RECIPE) {
            complete(Step.STEP_1_ADD_RECIPE);
        } else if (currentStep == Step.STEP_2_DRAG_TO_SEARCH) {
            // The card added next to the boiler becomes the turbine.
            if (node != null && !node.getId().equals(boilerNodeId)) turbineNodeId = node.getId();
        } else if (node != null && node.isReroute()) {
            complete(Step.STEP_3_JUNCTION);
        }
    }

    public void onWireConnected(boolean shiftDown) {
        if (!completeFastTrack(1) && !complete(Step.STEP_2_DRAG_TO_SEARCH)) complete(Step.STEP_4_SHIFT_WIRING);
    }

    private void onJunctionInserted() {
        if (!completeChapter("ch2_wiring", 0)) complete(Step.STEP_3_JUNCTION);
    }

    public void onAutoRatioTriggered() {
        if (!completeFastTrack(2) && !completeChapter("ch1_solver", 1) && !completeChapter("ch1_solver", 3)) complete(Step.STEP_4_SHIFT_WIRING);
    }

    public void onRateUnitToggled() {
        completeFastTrack(3);
    }

    public void onIntegerRatioTriggered() {
        completeChapter("ch1_solver", 2);
    }

    public void onFractionalRatioTriggered() {
        if (!completeChapter("ch1_solver", 2)) completeChapter("ch1_solver", 3);
    }

    public void onAnchorConfigured() {
        completeChapter("ch1_solver", 0);
    }

    public void onLoopScaled() {
        completeChapter("ch1_solver", 3);
    }

    public void onWirePriorityChanged(CoreModelGraph.ConnectionEdge edge, int priority) {
        completeChapter("ch2_wiring", 1);
    }

    public void onPortVoidConfigured() {
        completeChapter("ch2_wiring", 2);
    }

    public void onPortTagCycled() {
        completeChapter("ch2_wiring", 3);
    }

    public void onSubpageExited() {
        completeChapter("ch3_packaging", 2);
    }

    public void onPageSettingsConfigured() {
        completeChapter("ch4_workspace", 0);
    }

    public void onGlobalBalanceOpened() {
        completeChapter("ch4_workspace", 2);
    }

    public void onTargetBatchConfigured(CoreModelNode node, double amount) {
        complete(Step.STEP_5_JUNCTION_ETA);
    }

    public void onMachineSwitched(CoreModelNode node, ResourceLocation newWs) {
        if (node != null && (node.isMultiblock() || ELECTRIC_BLAST_FURNACE_ID.equals(newWs))) complete(Step.STEP_6_MACHINE_SELECTOR);
    }

    public void onMachineConfigOpened() {
        complete(Step.STEP_7_MACHINE_CONFIG);
    }

    public void onGroupFramed() {
        complete(Step.STEP_8_GROUP_FRAME);
    }

    public void onModuleGrouped() {
        if (!completeChapter("ch3_packaging", 1)) complete(Step.STEP_9_COMPOUND_MODULE);
    }

    public void onModuleExpanded() {
        complete(Step.STEP_9_COMPOUND_MODULE);
    }

    public void onSharedMachineFramed() {
        completeChapter("ch3_packaging", 0);
    }

    public void onBOMOpened() {
        completeChapter("ch3_packaging", 3);
    }

    public void onFolderBrowserOpened() {
        completeChapter("ch4_workspace", 1);
    }

    public boolean isFastTrackActive() {
        return active && fastTrackActive;
    }

    public boolean isChapterActive() {
        return active && activeChapterId != null;
    }

    public int getFastTrackStepIndex() {
        return fastTrackStepIndex;
    }

    public int getActiveChapterStepIndex() {
        return activeChapterStepIndex;
    }

    public String getActiveChapterId() {
        return activeChapterId;
    }

    public Chapter getActiveChapter() {
        return activeChapterId != null ? ClientTutorialTracks.getInstance().getChapter(activeChapterId) : null;
    }

    public String getBoilerNodeId() {
        return boilerNodeId;
    }

    public void setBoilerNodeId(String id) {
        boilerNodeId = id;
    }

    public String getTurbineNodeId() {
        return turbineNodeId;
    }

    public void setTurbineNodeId(String id) {
        turbineNodeId = id;
    }

    // --- Highlights ---

    private boolean waiting() {
        return active && !stepActionCompleted;
    }

    public boolean isNodeCloseButtonGlowing(String nodeId) {
        return false;
    }

    public boolean isNodeBaseTargetButtonGlowing(String nodeId) {
        if (!waiting() || nodeId == null || !inChapter("ch1_solver", 0)) return false;
        CoreStoragePages.Page tutPage = getTutorialPage();
        CoreModelNode target = tutPage != null ? findNode(tutPage.getGraph(), "Plate Bender") : null;
        return target != null && target.getId().equals(nodeId);
    }

    public boolean isMachineIconGlowing(String nodeId) {
        return waiting() && currentStep == Step.STEP_6_MACHINE_SELECTOR && selectorNodeId != null && selectorNodeId.equals(nodeId);
    }

    public boolean isMachineSelectorRowGlowing(ResourceLocation machineId) {
        return waiting() && currentStep == Step.STEP_6_MACHINE_SELECTOR && ELECTRIC_BLAST_FURNACE_ID.equals(machineId);
    }

    public boolean isMachineConfigButtonGlowing(String nodeId) {
        return waiting() && currentStep == Step.STEP_7_MACHINE_CONFIG && turbineNodeId != null && turbineNodeId.equals(nodeId);
    }

    /** The junction step of the old advanced tutorial no longer exists, so no junction glows. */
    public boolean isJunctionGlowing(String nodeId) {
        return false;
    }

    public boolean isFrameCollapseButtonGlowing(String frameId) {
        return waiting() && currentStep == Step.STEP_9_COMPOUND_MODULE;
    }

    public boolean isWireGlowing(String fromNodeId, String toNodeId) {
        if (!waiting()) return false;
        if (fastTrackActive && (fastTrackStepIndex == 2 || fastTrackStepIndex == 3)) return true;
        if (inChapter("ch2_wiring", 0) || inChapter("ch2_wiring", 1)) return true;
        boolean toTurbine = turbineNodeId != null && turbineNodeId.equals(toNodeId);
        if (currentStep == Step.STEP_3_JUNCTION) return toTurbine || (boilerNodeId != null && boilerNodeId.equals(fromNodeId));
        return currentStep == Step.STEP_4_SHIFT_WIRING && toTurbine;
    }

    public boolean isPortGlowing(String nodeId, boolean isInput, int portIdx) {
        if (!waiting() || nodeId == null) return false;
        boolean firstOutput = !isInput && portIdx == 0;
        boolean firstInput = isInput && portIdx == 0;
        if (fastTrackActive && fastTrackStepIndex == 1 && firstOutput && nodeId.equals(boilerNodeId)) return true;

        if (inChapter("ch1_solver", 3)) {
            CoreStoragePages.Page tutPage = getTutorialPage();
            if (tutPage != null) {
                CoreModelNode bath = findNode(tutPage.getGraph(), "Chemical Bath");
                CoreModelNode feed = findNode(tutPage.getGraph(), "Acid Supply Tank");
                if (bath != null && feed != null) {
                    if (firstInput && bath.getId().equals(nodeId)) return true;
                    // Until the tank is wired to the bath, its output glows too.
                    if (firstOutput && feed.getId().equals(nodeId) && !connected(tutPage.getGraph(), feed.getId(), bath.getId())) return true;
                }
            }
        }

        if ("ch2_wiring".equals(activeChapterId)) {
            CoreStoragePages.Page tutPage = getTutorialPage();
            if (tutPage != null) {
                String name = activeChapterStepIndex == 2 && !isInput && portIdx == 1 ? "Air Separator"
                        : activeChapterStepIndex == 3 && firstInput ? "Plate Extruder" : null;
                CoreModelNode target = name != null ? findNode(tutPage.getGraph(), name) : null;
                if (target != null && target.getId().equals(nodeId)) return true;
            }
        }

        if (currentStep == Step.STEP_2_DRAG_TO_SEARCH && firstOutput && nodeId.equals(boilerNodeId)) return true;

        if (currentStep != Step.STEP_4_SHIFT_WIRING) return false;
        CoreStoragePages.Page tutPage = getTutorialPage();
        CoreModelNode junction = tutPage != null ? firstJunction(tutPage.getGraph()) : null;
        String sourceId = junction != null ? junction.getId() : boilerNodeId;
        return (firstOutput && nodeId.equals(sourceId)) || (firstInput && nodeId.equals(turbineNodeId));
    }

    /** Pulsing border colour for highlighted buttons, between green and cyan. */
    public static int getGlowBorderColor(int defaultBorder) {
        float f = glowFactor();
        return 0xFF000000 | (lerp(0xEE, 0xFF, f) << 8) | lerp(0x76, 0xFF, f);
    }

    public static int getGlowBgColor(int defaultBg) {
        float f = glowFactor();
        return 0xFF000000 | (lerp(0x1C, 0x3A, f) << 16) | (lerp(0x35, 0x6A, f) << 8) | lerp(0x24, 0x4E, f);
    }

    private static float glowFactor() {
        float time = (System.currentTimeMillis() % 1200) / 600.0f;
        return (float) (0.5 + 0.5 * Math.sin(time * Math.PI));
    }

    private static int lerp(int a, int b, float f) {
        return (int) (a * (1 - f) + b * f);
    }

    private void playUiSound(int soundType, float pitch) {
        var sound = switch (soundType) {
            case 1 -> SoundEvents.EXPERIENCE_ORB_PICKUP;
            case 2 -> SoundEvents.UI_TOAST_CHALLENGE_COMPLETE;
            default -> SoundEvents.UI_TOAST_IN;
        };
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }

    /**
     * Steps of the basic tutorial. It ends after STEP_9; the later steps belonged to an advanced tutorial
     * that nothing starts any more, but they still count in the "Step n/13" shown on the card.
     */
    public enum Step {
        STEP_1_ADD_RECIPE(1, "step1"),
        STEP_2_DRAG_TO_SEARCH(2, "step2"),
        STEP_3_JUNCTION(3, "step3"),
        STEP_4_SHIFT_WIRING(4, "step4"),
        STEP_5_JUNCTION_ETA(5, "step5_junction"),
        STEP_6_MACHINE_SELECTOR(6, "step5_selector"),
        STEP_7_MACHINE_CONFIG(7, "step5"),
        STEP_8_GROUP_FRAME(8, "step6"),
        STEP_9_COMPOUND_MODULE(9, "step7"),
        STEP_10_SHARED_MACHINE(10, "step8"),
        STEP_11_BOM_INSPECTION(11, "step9"),
        STEP_12_JUNCTION_SUPPLY(12, "step10"),
        STEP_13_FOLDER_BROWSER(13, "step11"),
        COMPLETED(14, "completed");

        private final int stepNumber;
        private final String key;

        /** Lang keys are gui.gtcalcboard.tutorial.KEY_title, KEY_desc and KEY_result. */
        Step(int stepNumber, String key) {
            this.stepNumber = stepNumber;
            this.key = "gui.gtcalcboard.tutorial." + key;
        }

        public int getStepNumber() {
            return stepNumber;
        }

        public String getTitleKey() {
            return key + "_title";
        }

        public String getDescKey() {
            return key + "_desc";
        }

        /** COMPLETED has no result text of its own and uses its description. */
        public String getResultKey() {
            return this == COMPLETED ? getDescKey() : key + "_result";
        }
    }

    /** One-time tips shown while using the board outside the tutorial. Clicking one opens the matching chapter. */
    public static class Nudges {
        private static final Nudges INSTANCE = new Nudges();
        private static final long NUDGE_DISPLAY_DURATION_MS = 5000L;

        public static Nudges getInstance() {
            return INSTANCE;
        }

        private final List<Nudge> nudges = List.of(
                new Nudge("nudge_auto_connect", Component.translatable("gui.gtcalcboard.nudge.auto_connect"), "Shift+C", "ch2_wiring",
                        g -> g.getNodes().stream().filter(n -> !n.isReroute()).count() >= 2 && g.getConnections().isEmpty()),
                new Nudge("nudge_wire_reroute", Component.translatable("gui.gtcalcboard.nudge.wire_reroute"), "Double-Click", "ch2_wiring",
                        Nudges::hasLongWire),
                new Nudge("nudge_loop_damped", Component.translatable("gui.gtcalcboard.nudge.loop_damped"), "Shift+RClick", "ch1_solver",
                        Nudges::hasDampedLoop),
                new Nudge("nudge_byproduct_void", Component.translatable("gui.gtcalcboard.nudge.byproduct_void"), "Shift+RClick", "ch2_wiring",
                        Nudges::hasUnusedByproduct),
                new Nudge("nudge_module_subpage", Component.translatable("gui.gtcalcboard.nudge.module_subpage"), "Double-Click", "ch3_packaging",
                        g -> g.getNodes().stream().anyMatch(CoreModelNode::isModule)));
        private final Set<String> seenNudges = new HashSet<>();
        private boolean nudgesEnabled = true;
        private Nudge activeNudge = null;
        private long activeNudgeTimestamp = 0L;

        private Nudges() {}

        public boolean isNudgesEnabled() {
            return nudgesEnabled;
        }

        public void setNudgesEnabled(boolean enabled) {
            nudgesEnabled = enabled;
            if (!enabled) dismissActiveNudge();
        }

        private Nudge getActiveNudge() {
            if (activeNudge != null && System.currentTimeMillis() - activeNudgeTimestamp > NUDGE_DISPLAY_DURATION_MS) activeNudge = null;
            return activeNudge;
        }

        private void dismissActiveNudge() {
            activeNudge = null;
            activeNudgeTimestamp = 0L;
        }

        /** Shows the first tip not seen yet whose situation is on the page. */
        public void checkTriggers(CoreStoragePages.Page page) {
            if (!nudgesEnabled || page == null || page.getGraph() == null) return;
            if (ClientTutorial.getInstance().isActive() || getActiveNudge() != null) return;
            for (Nudge nudge : nudges) {
                if (!seenNudges.contains(nudge.id()) && nudge.trigger().test(page.getGraph())) {
                    seenNudges.add(nudge.id());
                    activeNudge = nudge;
                    activeNudgeTimestamp = System.currentTimeMillis();
                    return;
                }
            }
        }

        private static boolean hasLongWire(CoreModelGraph graph) {
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                CoreModelNode from = graph.findNodeById(edge.fromNodeId());
                CoreModelNode to = graph.findNodeById(edge.toNodeId());
                if (from != null && to != null && Math.hypot(to.getPosX() - from.getPosX(), to.getPosY() - from.getPosY()) >= 250.0) return true;
            }
            return false;
        }

        private static boolean hasDampedLoop(CoreModelGraph graph) {
            for (CoreModelNode n : graph.getNodes()) {
                if (n.isReroute()) continue;
                for (int i = 0; i < n.getInputs().size(); i++) {
                    var stats = graph.getInputPortStats(n, i);
                    if (stats != null && (stats.isUnfedDampedLoop() || stats.isSteadyStateRecirculating())) return true;
                }
            }
            return false;
        }

        private static boolean hasUnusedByproduct(CoreModelGraph graph) {
            for (CoreModelNode node : graph.getNodes()) {
                if (node.isReroute()) continue;
                for (int i = 0; i < node.getOutputs().size(); i++) {
                    var stats = graph.getOutputPortStats(node, i);
                    if (stats != null && stats.surplusRate() > 0.001 && !node.isOutputPortVoided(i)) return true;
                }
            }
            return false;
        }
    }

    /** The tip box in the bottom-right corner. */
    public static class NudgeToast {
        private static final int TOAST_WIDTH = 300;
        private static final int TOAST_HEIGHT = 48;

        public static void render(GuiGraphics graphics, Font font, int screenW, int screenH, int mouseX, int mouseY) {
            Nudge nudge = Nudges.getInstance().getActiveNudge();
            if (nudge == null) return;

            int x = screenW - TOAST_WIDTH - 16;
            int y = screenH - TOAST_HEIGHT - 16;
            boolean closeHover = mouseX >= x + TOAST_WIDTH - 16 && mouseX <= x + TOAST_WIDTH - 4 && mouseY >= y + 4 && mouseY <= y + 16;
            boolean bodyHover = !closeHover && mouseX >= x && mouseX <= x + TOAST_WIDTH && mouseY >= y && mouseY <= y + TOAST_HEIGHT;

            graphics.fill(x, y, x + TOAST_WIDTH, y + TOAST_HEIGHT, 0xF2161C26);
            graphics.renderOutline(x, y, TOAST_WIDTH, TOAST_HEIGHT, bodyHover ? 0xFF38BDF8 : 0xFF00E676);
            graphics.renderOutline(x + 1, y + 1, TOAST_WIDTH - 2, TOAST_HEIGHT - 2, bodyHover ? 0x6638BDF8 : 0x4400E676);
            graphics.drawString(font, "💡 " + Component.translatable("gui.gtcalcboard.nudge.tip_tag").getString(), x + 8, y + 6, 0xFFFFEE55, false);

            String badge = "[" + nudge.shortcut() + "]";
            graphics.drawString(font, badge, x + TOAST_WIDTH - font.width(badge) - 20, y + 6, 0xFF38BDF8, false);
            graphics.drawString(font, "✕", x + TOAST_WIDTH - 14, y + 6, closeHover ? 0xFFFFFFFF : 0xFF888888, false);

            List<net.minecraft.util.FormattedCharSequence> lines = font.split(nudge.message(), TOAST_WIDTH - 16);
            for (int i = 0; i < Math.min(2, lines.size()); i++) {
                graphics.drawString(font, lines.get(i), x + 8, y + 20 + i * 11, 0xFFDDDDDD, false);
            }
        }

        public static boolean mouseClicked(ClientGuiScreen screen, int screenW, int screenH, double mouseX, double mouseY, int button) {
            if (button != 0) return false;
            Nudge nudge = Nudges.getInstance().getActiveNudge();
            if (nudge == null) return false;

            int x = screenW - TOAST_WIDTH - 16;
            int y = screenH - TOAST_HEIGHT - 16;
            if (mouseX < x || mouseX > x + TOAST_WIDTH || mouseY < y || mouseY > y + TOAST_HEIGHT) return false;

            boolean closeClick = mouseX >= x + TOAST_WIDTH - 20 && mouseY <= y + 18;
            Nudges.getInstance().dismissActiveNudge();
            if (!closeClick) ClientTutorial.getInstance().startChapter(screen, nudge.chapterId());
            return true;
        }
    }

    /** A tip: its text, the shortcut shown on it, the chapter it opens, and when it shows. */
    private record Nudge(String id, Component message, String shortcut, String chapterId, Predicate<CoreModelGraph> trigger) {}

    /** An academy chapter, as listed in the tutorial launcher. */
    public record Chapter(String id, Component title, Component description) {}

    /** One step of the fast track or a chapter: its lang keys and what to put on the page first. */
    public record StepDef(String titleKey, String descKey, String resultDescKey, Consumer<CoreStoragePages.Page> setupAction) {
        public Component getTitle() {
            return Component.translatable(titleKey);
        }

        public Component getDescription() {
            return Component.translatable(descKey);
        }

        public Component getResultDescription() {
            return Component.translatable(resultDescKey);
        }
    }
}
