package com.gtceu.calcboard;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;

/**
 * Manages the state machine and progression of the 14-step interactive onboarding tutorial.
 */
public class ClientTutorial {
    private static final ResourceLocation ELECTRIC_BLAST_FURNACE_ID = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
    private static final ClientTutorial INSTANCE = new ClientTutorial();

    static {
        registerEventListeners();
    }

    public static void registerEventListeners() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((com.gtceu.calcboard.ApiModelEvents.Graph.WireConnected event) -> INSTANCE.onWireConnectedEvent(event));
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((com.gtceu.calcboard.ApiModelEvents.Graph.WireDisconnected event) -> INSTANCE.onWireDisconnectedEvent(event));
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((com.gtceu.calcboard.ApiModelEvents.Graph.JunctionInserted event) -> INSTANCE.onJunctionInsertedEvent(event));
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((com.gtceu.calcboard.ApiModelEvents.Graph.JunctionConfigured event) -> INSTANCE.onJunctionConfiguredEvent(event));
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((com.gtceu.calcboard.ApiModelEvents.Graph.PostSolve event) -> INSTANCE.onPostSolveEvent(event));
    }

    private boolean active = false;
    private Step currentStep = Step.STEP_1_ADD_RECIPE;
    private ClientGui.ScreenContext currentScreen = null;
    private String tutorialPageId = null;

    private TrackType trackType = null;
    private boolean fastTrackActive = false;
    private int fastTrackStepIndex = 0;
    private String activeChapterId = null;
    private int activeChapterStepIndex = 0;

    // Track user actions for step transitions
    private boolean pannedOrZoomed = false;
    private String practiceNodeId = null;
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

    public void markStepActionCompleted(String resultDescKey) {
        if (!active || stepActionCompleted) return;
        if (currentScreen == null) {
            nextStep();
            return;
        }
        this.stepActionCompleted = true;
        this.stepResultDescKey = resultDescKey;
        playUiSound(1, 1.2f);
        if (currentScreen != null) {
            currentScreen.rebuildBoardWidgets();
        }
    }

    public Step getCurrentStep() {
        return currentStep;
    }

    public String getTutorialPageId() {
        return tutorialPageId;
    }

    public boolean isTutorialPage(String pageId) {
        return active && tutorialPageId != null && tutorialPageId.equals(pageId);
    }

    public com.gtceu.calcboard.ApiStoragePages.Page getTutorialPage() {
        if (!active || tutorialPageId == null) return null;
        for (com.gtceu.calcboard.ApiStoragePages.Page p : com.gtceu.calcboard.ApiStorage.getInstance().getPages()) {
            if (tutorialPageId.equals(p.getId())) {
                return p;
            }
        }
        // If tutorial canvas was deleted, safely abort tutorial
        stopTutorial();
        return null;
    }

    public enum TutorialMode {
        BASIC,
        ADVANCED
    }

    private TutorialMode mode = TutorialMode.BASIC;

    public TutorialMode getMode() {
        return mode;
    }

    public void startTutorial(ClientGui.ScreenContext screen) {
        startTutorial(screen, TutorialMode.BASIC);
    }

    public void startAdvancedTutorial(ClientGui.ScreenContext screen) {
        startTutorial(screen, TutorialMode.ADVANCED);
    }

    public void startTutorial(ClientGui.ScreenContext screen, TutorialMode mode) {
        this.currentScreen = screen;
        this.active = true;
        this.trackType = null;
        this.fastTrackActive = false;
        this.fastTrackStepIndex = 0;
        this.activeChapterId = null;
        this.activeChapterStepIndex = 0;
        this.mode = mode;
        this.currentStep = (mode == TutorialMode.ADVANCED) ? Step.STEP_10_SHARED_MACHINE : Step.STEP_1_ADD_RECIPE;
        this.pannedOrZoomed = false;
        this.stepActionCompleted = false;
        this.stepResultDescKey = null;

        // Always create a dedicated new page for tutorial to protect user's existing work 100%!
        String pageName = (mode == TutorialMode.ADVANCED) ? "Advanced Tutorial" : "Tutorial";
        String langKey = (mode == TutorialMode.ADVANCED) ? "gui.gtcalcboard.tutorial.advanced_page_name" : "gui.gtcalcboard.tutorial.page_name";
        try {
            pageName = net.minecraft.network.chat.Component.translatable(langKey).getString();
        } catch (Throwable ignored) {}
        com.gtceu.calcboard.ApiStoragePages.Page newPage = com.gtceu.calcboard.ApiStorage.getInstance().addPage(pageName);
        this.tutorialPageId = newPage.getId();

        if (screen != null) {
            screen.getSummaryOverlay().setCollapsed(true);
            screen.setPanX(screen.getScreenWidth() / 2.0);
            screen.setPanY(screen.getScreenHeight() / 2.0);
            screen.setZoom(1.0);
            screen.rebuildBoardWidgets();
        }

        playUiSound(0, 1.0f);
        onStepEnter(this.currentStep);
    }

    public void startFastTrack(ClientGui.ScreenContext screen) {
        this.currentScreen = screen;
        this.active = true;
        this.trackType = TrackType.FAST_TRACK;
        this.fastTrackActive = true;
        this.fastTrackStepIndex = 0;
        this.activeChapterId = null;
        this.activeChapterStepIndex = 0;
        this.mode = TutorialMode.BASIC;
        this.currentStep = Step.STEP_1_ADD_RECIPE;
        this.pannedOrZoomed = false;
        this.stepActionCompleted = false;
        this.stepResultDescKey = null;

        String pageName = "Fast-Track Tutorial";
        try {
            pageName = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.tutorial.fast_track.page_name").getString();
        } catch (Throwable ignored) {}
        com.gtceu.calcboard.ApiStoragePages.Page newPage = com.gtceu.calcboard.ApiStorage.getInstance().addPage(pageName);
        this.tutorialPageId = newPage.getId();

        if (screen != null) {
            screen.getSummaryOverlay().setCollapsed(true);
            screen.setPanX(screen.getScreenWidth() / 2.0);
            screen.setPanY(screen.getScreenHeight() / 2.0);
            screen.setZoom(1.0);
            screen.rebuildBoardWidgets();
        }

        playUiSound(0, 1.0f);
        setupFastTrackStep(0);
    }

    public void startChapter(ClientGui.ScreenContext screen, String chapterId) {
        this.currentScreen = screen;
        this.active = true;
        this.trackType = TrackType.ACADEMY_CHAPTER;
        this.fastTrackActive = false;
        this.fastTrackStepIndex = 0;
        this.activeChapterId = chapterId;
        this.activeChapterStepIndex = 0;
        this.mode = TutorialMode.BASIC;
        this.currentStep = Step.STEP_1_ADD_RECIPE;
        this.pannedOrZoomed = false;
        this.stepActionCompleted = false;
        this.stepResultDescKey = null;

        Chapter chapter = ClientTutorialTracks.getInstance().getChapter(chapterId);
        String pageName = chapter != null ? chapter.getTitle().getString() : "Academy Chapter";
        com.gtceu.calcboard.ApiStoragePages.Page newPage = com.gtceu.calcboard.ApiStorage.getInstance().addPage(pageName);
        this.tutorialPageId = newPage.getId();

        if (screen != null) {
            screen.getSummaryOverlay().setCollapsed(true);
            screen.setPanX(screen.getScreenWidth() / 2.0);
            screen.setPanY(screen.getScreenHeight() / 2.0);
            screen.setZoom(1.0);
            screen.rebuildBoardWidgets();
        }

        playUiSound(0, 1.0f);
        setupChapterStep(chapterId, 0);
    }

    public void stopTutorial() {
        this.active = false;
        this.trackType = null;
        this.fastTrackActive = false;
        this.fastTrackStepIndex = 0;
        this.activeChapterId = null;
        this.activeChapterStepIndex = 0;
        this.mode = TutorialMode.BASIC;
        this.currentStep = Step.STEP_1_ADD_RECIPE;
        this.practiceNodeId = null;
        this.boilerNodeId = null;
        this.turbineNodeId = null;
        this.selectorNodeId = null;
        this.tutorialPageId = null;
        this.stepActionCompleted = false;
        this.stepResultDescKey = null;
    }

    public void nextStep() {
        this.stepActionCompleted = false;
        this.stepResultDescKey = null;

        if (fastTrackActive) {
            fastTrackStepIndex++;
            if (fastTrackStepIndex >= ClientTutorialTracks.getInstance().getFastTrackSteps().size()) {
                completeTutorial();
            } else {
                playUiSound(1, 1.2f);
                setupFastTrackStep(fastTrackStepIndex);
            }
            return;
        }

        if (activeChapterId != null) {
            activeChapterStepIndex++;
            var steps = ClientTutorialTracks.getInstance().getChapterSteps(activeChapterId);
            if (activeChapterStepIndex >= steps.size()) {
                completeTutorial();
            } else {
                playUiSound(1, 1.2f);
                setupChapterStep(activeChapterId, activeChapterStepIndex);
            }
            return;
        }

        if (mode == TutorialMode.BASIC && currentStep == Step.STEP_9_COMPOUND_MODULE) {
            completeTutorial();
            return;
        }
        if (mode == TutorialMode.ADVANCED && currentStep == Step.STEP_13_FOLDER_BROWSER) {
            completeTutorial();
            return;
        }

        int nextOrdinal = currentStep.ordinal() + 1;
        if (nextOrdinal < Step.values().length) {
            currentStep = Step.values()[nextOrdinal];
            playUiSound(1, 1.2f);
            onStepEnter(currentStep);
        } else {
            completeTutorial();
        }
    }

    public boolean hasPreviousStep() {
        if (!active || currentStep == Step.COMPLETED) return false;
        if (fastTrackActive) {
            return fastTrackStepIndex > 0;
        }
        if (activeChapterId != null) {
            return activeChapterStepIndex > 0;
        }
        if (mode == TutorialMode.ADVANCED) {
            return currentStep.ordinal() > Step.STEP_10_SHARED_MACHINE.ordinal();
        }
        return currentStep.ordinal() > Step.STEP_1_ADD_RECIPE.ordinal();
    }

    public void previousStep() {
        if (!hasPreviousStep()) return;
        this.stepActionCompleted = false;
        this.stepResultDescKey = null;

        if (fastTrackActive) {
            fastTrackStepIndex--;
            playUiSound(1, 0.9f);
            setupFastTrackStep(fastTrackStepIndex);
            return;
        }
        if (activeChapterId != null) {
            activeChapterStepIndex--;
            playUiSound(1, 0.9f);
            setupChapterStep(activeChapterId, activeChapterStepIndex);
            return;
        }
        int prevOrdinal = currentStep.ordinal() - 1;
        if (prevOrdinal >= 0) {
            currentStep = Step.values()[prevOrdinal];
            playUiSound(1, 0.9f);
            onStepEnter(currentStep);
        }
    }

    public void completeTutorial() {
        this.stepActionCompleted = false;
        this.stepResultDescKey = null;
        currentStep = Step.COMPLETED;
        playUiSound(2, 1.0f);
    }

    private void setupFastTrackStep(int index) {
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null) return;
        var steps = ClientTutorialTracks.getInstance().getFastTrackSteps();
        if (index >= 0 && index < steps.size()) {
            steps.get(index).setupAction().accept(tutPage);
            if (currentScreen != null) {
                currentScreen.rebuildBoardWidgets();
            }
        }
    }

    private void setupChapterStep(String chapterId, int index) {
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null) return;
        var steps = ClientTutorialTracks.getInstance().getChapterSteps(chapterId);
        if (index >= 0 && index < steps.size()) {
            steps.get(index).setupAction().accept(tutPage);
            if (currentScreen != null) {
                currentScreen.rebuildBoardWidgets();
            }
        }
    }

    private void onStepEnter(Step step) {
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null) return;

        // Ensure active page is tutorial page
        com.gtceu.calcboard.ApiStorage bm = com.gtceu.calcboard.ApiStorage.getInstance();
        if (bm.getActivePage() != tutPage) {
            int idx = bm.getPages().indexOf(tutPage);
            if (idx >= 0) {
                bm.switchPage(idx);
            }
        }

        if (step == Step.STEP_2_DRAG_TO_SEARCH) {
            setupStep2Exercise(tutPage);
        } else if (step == Step.STEP_3_JUNCTION) {
            setupStep3Exercise(tutPage);
        } else if (step == Step.STEP_4_SHIFT_WIRING) {
            setupStep4Exercise(tutPage);
        } else if (step == Step.STEP_5_JUNCTION_ETA) {
            setupStep5JunctionExercise(tutPage);
        } else if (step == Step.STEP_6_MACHINE_SELECTOR) {
            setupStep6SelectorExercise(tutPage);
        } else if (step == Step.STEP_7_MACHINE_CONFIG) {
            setupStep7Exercise(tutPage);
        } else if (step == Step.STEP_8_GROUP_FRAME) {
            setupStep8Exercise(tutPage);
        } else if (step == Step.STEP_9_COMPOUND_MODULE) {
            setupStep9Exercise(tutPage);
        } else if (step == Step.STEP_10_SHARED_MACHINE) {
            setupStep10Exercise(tutPage);
        } else if (step == Step.STEP_11_BOM_INSPECTION) {
            setupStep11Exercise(tutPage);
        } else if (step == Step.STEP_12_JUNCTION_SUPPLY) {
            setupStep12SupplyExercise(tutPage);
        } else if (step == Step.STEP_13_FOLDER_BROWSER) {
            setupStep13Exercise(tutPage);
        }
    }

    private void setupStep2Exercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;
        ApiModelNode existingBoiler = boilerNodeId != null ? tutPage.getGraph().findNodeById(boilerNodeId) : null;
        if (existingBoiler == null) {
            existingBoiler = tutPage.getGraph().getNodes().stream()
                    .filter(n -> !n.isReroute() && n.getOutputs().stream().anyMatch(out -> "Steam".equalsIgnoreCase(out.getDisplayName()) || (out.getId() != null && "steam".equals(out.getId().getPath()))))
                    .findFirst()
                    .orElse(null);
        }
        if (existingBoiler == null && !tutPage.getGraph().getNodes().isEmpty()) {
            existingBoiler = tutPage.getGraph().getNodes().get(0);
        }

        if (existingBoiler == null) {
            ApiModelNode boiler = ApiModelNode.create("Boiler (Tutorial)", 20.0, 0.0, ApiModelTypes.Voltage.LV);
            boiler.setEnergyType(com.gtceu.calcboard.ApiModelTypes.Energy.HEAT_OR_SELF);
            boiler.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
            boiler.setPosX(-180);
            boiler.setPosY(-50);
            boiler.setMachineCount(1.0);
            this.boilerNodeId = boiler.getId();
            tutPage.getGraph().addNode(boiler);
        } else {
            this.boilerNodeId = existingBoiler.getId();
        }

        if (currentScreen != null) currentScreen.rebuildBoardWidgets();
    }

    private void setupStep3Exercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;

        ensureBoilerAndTurbineExist(tutPage);

        // Ensure a direct connection exists between Boiler and Turbine for user to double-click
        ApiModelNode boiler = tutPage.getGraph().findNodeById(boilerNodeId);
        ApiModelNode turbine = tutPage.getGraph().findNodeById(turbineNodeId);
        if (boiler != null && turbine != null) {
            boolean hasConn = tutPage.getGraph().getConnections().stream()
                    .anyMatch(c -> c.fromNodeId().equals(boiler.getId()) && c.toNodeId().equals(turbine.getId()));
            if (!hasConn) {
                tutPage.getGraph().addConnection(boiler.getId(), 0, turbine.getId(), 0);
            }
        }
        if (currentScreen != null) currentScreen.rebuildBoardWidgets();
    }

    private void setupStep4Exercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;

        ensureBoilerAndTurbineExist(tutPage);

        ApiModelNode boiler = tutPage.getGraph().findNodeById(boilerNodeId);
        ApiModelNode turbine = tutPage.getGraph().findNodeById(turbineNodeId);
        if (turbine != null) {
            turbine.setMachineCount(1.0);
        }

        ApiModelNode junction = tutPage.getGraph().getNodes().stream()
                .filter(ApiModelNode::isReroute)
                .findFirst()
                .orElse(null);

        if (junction == null && boiler != null && turbine != null) {
            ApiModelRecipe.Stack outStack = !boiler.getOutputs().isEmpty() ? boiler.getOutputs().get(0) : null;
            junction = ApiModelNode.createReroute(boiler.getPosX() + 180, boiler.getPosY() + 20);
            if (outStack != null) {
                junction.bindRerouteIngredient(outStack.copy());
            }
            tutPage.getGraph().addNode(junction);
            tutPage.getGraph().addConnection(boiler.getId(), 0, junction.getId(), 0);
            tutPage.getGraph().addConnection(junction.getId(), 0, turbine.getId(), 0);
        }
        if (currentScreen != null) currentScreen.rebuildBoardWidgets();
    }

    private void setupStep5JunctionExercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;
        ensureBoilerAndTurbineExist(tutPage);

        ApiModelNode junction = tutPage.getGraph().getNodes().stream()
                .filter(ApiModelNode::isReroute)
                .findFirst()
                .orElse(null);

        if (junction == null) {
            ApiModelNode boiler = tutPage.getGraph().findNodeById(boilerNodeId);
            if (boiler != null) {
                ApiModelRecipe.Stack outStack = !boiler.getOutputs().isEmpty() ? boiler.getOutputs().get(0) : null;
                junction = ApiModelNode.createReroute(boiler.getPosX() + 180, boiler.getPosY() + 20);
                if (outStack != null) {
                    junction.bindRerouteIngredient(outStack.copy());
                }
                tutPage.getGraph().addNode(junction);
                tutPage.getGraph().addConnection(new com.gtceu.calcboard.ApiModelGraph.ConnectionEdge(
                        boiler.getId(), 0, junction.getId(), 0
                ));
            }
        }

        if (junction != null) {
            junction.setTargetBatchAmount(1000.0);
        }

        ApiModelNode turbine = tutPage.getGraph().findNodeById(turbineNodeId);
        if (turbine != null) {
            turbine.setMachineCount(5.0);
            if (junction != null) {
                final String juncId = junction.getId();
                final String turbId = turbine.getId();
                boolean hasConn = tutPage.getGraph().getConnections().stream()
                        .anyMatch(c -> c.fromNodeId().equals(juncId) && c.toNodeId().equals(turbId));
                if (!hasConn) {
                    tutPage.getGraph().addConnection(new com.gtceu.calcboard.ApiModelGraph.ConnectionEdge(
                            juncId, 0, turbId, 0
                    ));
                }
            }
        }
        if (currentScreen != null) currentScreen.rebuildBoardWidgets();
    }

    private void setupStep6SelectorExercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;

        ensureBoilerAndTurbineExist(tutPage);

        if (selectorNodeId == null || tutPage.getGraph().findNodeById(selectorNodeId) == null) {
            ResourceLocation sbIcon = ResourceLocation.tryParse("gtceu:lv_electric_blast_furnace");
            ApiModelNode furnaceNode = ApiModelNode.create(sbIcon, "Iron Ingot to Steel", 200.0, 120.0, ApiModelTypes.Voltage.LV);
            furnaceNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
            furnaceNode.setAvailableWorkstations(java.util.List.of(
                ResourceLocation.tryParse("gtceu:lv_electric_blast_furnace"),
                ResourceLocation.tryParse("gtceu:electric_blast_furnace")
            ));
            furnaceNode.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
            furnaceNode.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:steel_ingot"), "Steel Ingot", 1.0));
            furnaceNode.setPosX(340);
            furnaceNode.setPosY(-50);
            furnaceNode.setMachineCount(1.0);
            furnaceNode.setMultiblock(false);
            this.selectorNodeId = furnaceNode.getId();
            tutPage.getGraph().addNode(furnaceNode);
        }
        if (currentScreen != null) currentScreen.rebuildBoardWidgets();
    }

    private void setupStep7Exercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;

        ensureBoilerAndTurbineExist(tutPage);
        ApiModelNode turbine = tutPage.getGraph().findNodeById(turbineNodeId);
        if (turbine != null) {
            turbine.setMachineCount(5.0);
        }
        if (currentScreen != null) currentScreen.rebuildBoardWidgets();
    }

    private void setupStep8Exercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;

        ensureBoilerAndTurbineExist(tutPage);
        tutPage.getGraph().clearFrames();
        if (currentScreen != null) currentScreen.rebuildBoardWidgets();
    }

    private void setupStep9Exercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;

        ensureBoilerAndTurbineExist(tutPage);
        if (tutPage.getGraph().getFrames().isEmpty()) {
            ApiModelNode boiler = tutPage.getGraph().findNodeById(boilerNodeId);
            ApiModelNode turbine = tutPage.getGraph().findNodeById(turbineNodeId);
            if (boiler != null && turbine != null) {
                String defaultTitle = "Steam Power Group";
                try {
                    defaultTitle = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.default_frame_name").getString();
                } catch (Throwable ignored) {}
                com.gtceu.calcboard.ApiModelBox frame = com.gtceu.calcboard.ApiModelBox.createFromNodes(
                        defaultTitle, java.util.List.of(boiler, turbine), com.gtceu.calcboard.ApiModelBox.COLOR_BLUE);
                tutPage.getGraph().addFrame(frame);
            }
        }
        if (currentScreen != null) {
            currentScreen.getSummaryOverlay().setCollapsed(false);
            currentScreen.rebuildBoardWidgets();
        }
    }

    private void setupStep10Exercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;
        tutPage.getGraph().clear();

        ResourceLocation cutterIcon = ResourceLocation.tryParse("gtceu:lv_cutter");
        ApiModelNode cutter1 = ApiModelNode.create(cutterIcon, "Quartz Slicing (Tutorial)", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        cutter1.setMachineCount(0.15);
        cutter1.setPos(-280, -50);
        cutter1.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:quartz_block"), "Quartz Block", 1.0));
        cutter1.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:quartz"), "Quartz", 4.0));

        ApiModelNode cutter2 = ApiModelNode.create(cutterIcon, "Amethyst Slicing (Tutorial)", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        cutter2.setMachineCount(0.20);
        cutter2.setPos(0, -50);
        cutter2.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:amethyst_block"), "Amethyst Block", 1.0));
        cutter2.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:amethyst_shard"), "Amethyst Shard", 4.0));

        ApiModelNode cutter3 = ApiModelNode.create(cutterIcon, "Echo Slicing (Tutorial)", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        cutter3.setMachineCount(0.10);
        cutter3.setPos(280, -50);
        cutter3.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:echo_shard"), "Echo Shard", 1.0));
        cutter3.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:sculk"), "Sculk", 2.0));

        tutPage.getGraph().addNode(cutter1);
        tutPage.getGraph().addNode(cutter2);
        tutPage.getGraph().addNode(cutter3);

        if (currentScreen != null) {
            currentScreen.rebuildBoardWidgets();
        }
    }

    private void setupStep11Exercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;
        boolean hasSharedFrame = tutPage.getGraph().getFrames().stream().anyMatch(ApiModelBox::isSharedMachineFrame);
        if (!hasSharedFrame && tutPage.getGraph().getNodes().size() >= 2) {
            ApiModelBox frame = ApiModelBox.createFromNodes("Shared LV Cutter", tutPage.getGraph().getNodes(), ApiModelBox.COLOR_EMERALD);
            frame.setSharedMachineFrame(true);
            tutPage.getGraph().addFrame(frame);
        }
        if (currentScreen != null) {
            currentScreen.rebuildBoardWidgets();
        }
    }

    private void setupStep12SupplyExercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;
        ApiModelNode sourceNode = tutPage.getGraph().getNodes().stream()
                .filter(n -> !n.isReroute())
                .findFirst()
                .orElse(null);
        if (sourceNode == null) return;

        ApiModelNode junction = tutPage.getGraph().getNodes().stream()
                .filter(ApiModelNode::isReroute)
                .findFirst()
                .orElse(null);

        double targetX = sourceNode.getPosX() + 105;
        double targetY = sourceNode.getPosY() + 160;

        if (junction == null) {
            ApiModelRecipe.Stack outStack = !sourceNode.getOutputs().isEmpty() ? sourceNode.getOutputs().get(0) : null;
            if (outStack != null) {
                junction = ApiModelNode.createReroute(targetX, targetY);
                junction.bindRerouteIngredient(outStack.copy());
                junction.setTargetBatchAmount(100.0);
                tutPage.getGraph().addNode(junction);
                tutPage.getGraph().addConnection(new com.gtceu.calcboard.ApiModelGraph.ConnectionEdge(
                        sourceNode.getId(), 0, junction.getId(), 0
                ));
            }
        } else if (junction.getPosY() < sourceNode.getPosY() + 100) {
            junction.setPosX(targetX);
            junction.setPosY(targetY);
        }

        if (currentScreen != null) {
            currentScreen.rebuildBoardWidgets();
        }
    }

    private void setupStep13Exercise(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;
        tutPage.setFolderPath("Factory/Refining");
        if (currentScreen != null) {
            currentScreen.rebuildBoardWidgets();
        }
    }

    private void ensureBoilerAndTurbineExist(com.gtceu.calcboard.ApiStoragePages.Page tutPage) {
        if (tutPage == null) return;

        if (boilerNodeId == null || tutPage.getGraph().findNodeById(boilerNodeId) == null) {
            ApiModelNode boiler = ApiModelNode.create("Boiler (Tutorial)", 20.0, 0.0, ApiModelTypes.Voltage.LV);
            boiler.setEnergyType(com.gtceu.calcboard.ApiModelTypes.Energy.HEAT_OR_SELF);
            boiler.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
            boiler.setPosX(-180);
            boiler.setPosY(-50);
            boiler.setMachineCount(1.0);
            this.boilerNodeId = boiler.getId();
            tutPage.getGraph().addNode(boiler);
        }

        if (turbineNodeId == null || tutPage.getGraph().findNodeById(turbineNodeId) == null) {
            ApiModelNode turbine = ApiModelNode.create("Steam Turbine (Tutorial)", 20.0, 64.0, ApiModelTypes.Voltage.LV);
            turbine.setGenerator(true);
            turbine.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 100.0, 1.0));
            turbine.setPosX(80);
            turbine.setPosY(-50);
            turbine.setMachineCount(1.0);
            this.turbineNodeId = turbine.getId();
            tutPage.getGraph().addNode(turbine);
        }
    }

    // --- Action Event Triggers ---

    public void onPanOrZoom() {
    }

    public void onNodeAdded(ApiModelNode node) {
        if (!active || stepActionCompleted) return;
        if (fastTrackActive && fastTrackStepIndex == 0) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.fast_track.step1_result");
            return;
        }
        if (currentStep == Step.STEP_1_ADD_RECIPE) {
            this.practiceNodeId = node != null ? node.getId() : null;
            markStepActionCompleted("gui.gtcalcboard.tutorial.step1_result");
        } else if (currentStep == Step.STEP_2_DRAG_TO_SEARCH) {
            if (node != null && !node.getId().equals(boilerNodeId)) {
                this.turbineNodeId = node.getId();
            }
        } else if (currentStep == Step.STEP_3_JUNCTION) {
            if (node != null && node.isReroute()) {
                markStepActionCompleted("gui.gtcalcboard.tutorial.step3_result");
            }
        }
    }

    public void onRecipeLookup() {
    }

    public void onNodeRenamed() {
    }

    public void onNodeRemoved(ApiModelNode node) {
    }

    public void onWireConnected(boolean shiftDown) {
        if (!active || stepActionCompleted) return;
        if (fastTrackActive && fastTrackStepIndex == 1) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.fast_track.step2_result");
            return;
        }
        if (currentStep == Step.STEP_2_DRAG_TO_SEARCH) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step2_result");
        } else if (currentStep == Step.STEP_4_SHIFT_WIRING) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step4_result");
        }
    }

    public void onWireDisconnected() {
        if (!active) return;
        if (currentScreen != null) {
            currentScreen.rebuildBoardWidgets();
        }
    }

    public void onJunctionInserted() {
        if (!active || stepActionCompleted) return;
        if ("ch2_wiring".equals(activeChapterId) && activeChapterStepIndex == 0) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch2.step1_result");
            return;
        }
        if (currentStep == Step.STEP_3_JUNCTION) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step3_result");
        }
    }

    public void onWireConnectedEvent(com.gtceu.calcboard.ApiModelEvents.Graph.WireConnected event) {
        if (!active || event.getGraph() == null) return;
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null || tutPage.getGraph() != event.getGraph()) return;
        onWireConnected(event.isShiftDown());
    }

    public void onWireDisconnectedEvent(com.gtceu.calcboard.ApiModelEvents.Graph.WireDisconnected event) {
        if (!active || event.getGraph() == null) return;
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null || tutPage.getGraph() != event.getGraph()) return;
        onWireDisconnected();
    }

    public void onJunctionInsertedEvent(com.gtceu.calcboard.ApiModelEvents.Graph.JunctionInserted event) {
        if (!active || event.getGraph() == null) return;
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null || tutPage.getGraph() != event.getGraph()) return;
        onJunctionInserted();
    }

    public void onJunctionConfiguredEvent(com.gtceu.calcboard.ApiModelEvents.Graph.JunctionConfigured event) {
        if (!active || event.getGraph() == null) return;
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null || tutPage.getGraph() != event.getGraph()) return;
        if (currentStep == Step.STEP_12_JUNCTION_SUPPLY) {
            if (event.getMode() != null && event.getMode() != com.gtceu.calcboard.ApiModelTypes.Supply.NONE) {
                onJunctionSupplyConfigured();
            }
        }
    }

    public void onPostSolveEvent(com.gtceu.calcboard.ApiModelEvents.Graph.PostSolve event) {
        if (!active || event.getGraph() == null) return;
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null || tutPage.getGraph() != event.getGraph()) return;
        if (currentStep == Step.STEP_12_JUNCTION_SUPPLY) {
            boolean hasConfiguredSupply = tutPage.getGraph().getNodes().stream()
                    .anyMatch(n -> n.isReroute() && n.getSupplyMode() != com.gtceu.calcboard.ApiModelTypes.Supply.NONE);
            if (hasConfiguredSupply) {
                onJunctionSupplyConfigured();
            }
        }
    }

    public void onAutoRatioTriggered() {
        if (!active || stepActionCompleted) return;
        if (fastTrackActive && fastTrackStepIndex == 2) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.fast_track.step3_result");
            return;
        }
        if ("ch1_solver".equals(activeChapterId)) {
            if (activeChapterStepIndex == 1) {
                markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch1.step2_result");
                return;
            }
            if (activeChapterStepIndex == 3) {
                markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch1.step4_result");
                return;
            }
        }
        if (currentStep == Step.STEP_4_SHIFT_WIRING) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step4_result");
        }
    }

    public void onRateUnitToggled() {
        if (!active || stepActionCompleted) return;
        if (fastTrackActive && fastTrackStepIndex == 3) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.fast_track.step4_result");
        }
    }

    public void onIntegerRatioTriggered() {
        if (!active || stepActionCompleted) return;
        if ("ch1_solver".equals(activeChapterId) && activeChapterStepIndex == 2) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch1.step3_result");
        }
    }

    public void onFractionalRatioTriggered() {
        if (!active || stepActionCompleted) return;
        if ("ch1_solver".equals(activeChapterId)) {
            if (activeChapterStepIndex == 2) {
                markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch1.step3_result");
            } else if (activeChapterStepIndex == 3) {
                markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch1.step4_result");
            }
        }
    }

    public void onAnchorConfigured() {
        if (!active || stepActionCompleted) return;
        if ("ch1_solver".equals(activeChapterId) && activeChapterStepIndex == 0) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch1.step1_result");
        }
    }

    public void onLoopScaled() {
        if (!active || stepActionCompleted) return;
        if ("ch1_solver".equals(activeChapterId) && activeChapterStepIndex == 3) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch1.step4_result");
        }
    }

    public void onWirePriorityChanged(com.gtceu.calcboard.ApiModelGraph.ConnectionEdge edge, int priority) {
        if (!active || stepActionCompleted) return;
        if ("ch2_wiring".equals(activeChapterId) && activeChapterStepIndex == 1) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch2.step2_result");
        }
    }

    public void onPortVoidConfigured() {
        if (!active || stepActionCompleted) return;
        if ("ch2_wiring".equals(activeChapterId) && activeChapterStepIndex == 2) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch2.step3_result");
        }
    }

    public void onPortTagCycled() {
        if (!active || stepActionCompleted) return;
        if ("ch2_wiring".equals(activeChapterId) && activeChapterStepIndex == 3) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch2.step4_result");
        }
    }

    public void onSubpageEntered() {
    }

    public void onSubpageExited() {
        if (!active || stepActionCompleted) return;
        if ("ch3_packaging".equals(activeChapterId) && activeChapterStepIndex == 2) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch3.step3_result");
        }
    }

    public void onPageSettingsConfigured() {
        if (!active || stepActionCompleted) return;
        if ("ch4_workspace".equals(activeChapterId) && activeChapterStepIndex == 0) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch4.step1_result");
        }
    }

    public void onGlobalBalanceOpened() {
        if (!active || stepActionCompleted) return;
        if ("ch4_workspace".equals(activeChapterId) && activeChapterStepIndex == 2) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch4.step3_result");
        }
    }

    public void onTargetBatchConfigured(ApiModelNode node, double amount) {
        if (!active || stepActionCompleted) return;
        if (currentStep == Step.STEP_5_JUNCTION_ETA) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step5_junction_result");
        }
    }

    public void onMachineSwitched(ApiModelNode node, ResourceLocation newWs) {
        if (!active || stepActionCompleted) return;
        if (currentStep == Step.STEP_6_MACHINE_SELECTOR) {
            if (node != null && (node.isMultiblock() || ELECTRIC_BLAST_FURNACE_ID.equals(newWs))) {
                markStepActionCompleted("gui.gtcalcboard.tutorial.step5_selector_result");
            }
        }
    }

    public void onMachineConfigOpened() {
        if (!active || stepActionCompleted) return;
        if (currentStep == Step.STEP_7_MACHINE_CONFIG) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step5_result");
        }
    }

    public void onGroupFramed() {
        if (!active || stepActionCompleted) return;
        if (currentStep == Step.STEP_8_GROUP_FRAME) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step6_result");
        }
    }

    public void onSelectAll() {
    }

    public void onPasted() {
    }

    public void onCut() {
    }

    public void onUndo() {
    }

    public void onRedo() {
    }

    public void onModuleGrouped() {
        if (!active || stepActionCompleted) return;
        if ("ch3_packaging".equals(activeChapterId) && activeChapterStepIndex == 1) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch3.step2_result");
            return;
        }
        if (currentStep == Step.STEP_9_COMPOUND_MODULE) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step7_result");
        }
    }

    public void onModuleExpanded() {
        if (!active || stepActionCompleted) return;
        if (currentStep == Step.STEP_9_COMPOUND_MODULE) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step7_result");
        }
    }

    public void onSharedMachineFramed() {
        if (!active || stepActionCompleted) return;
        if ("ch3_packaging".equals(activeChapterId) && activeChapterStepIndex == 0) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch3.step1_result");
            return;
        }
        if (currentStep == Step.STEP_10_SHARED_MACHINE) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step8_result");
        }
    }

    public void onBOMOpened() {
        if (!active || stepActionCompleted) return;
        if ("ch3_packaging".equals(activeChapterId) && activeChapterStepIndex == 3) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch3.step4_result");
            return;
        }
        if (currentStep == Step.STEP_11_BOM_INSPECTION) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step9_result");
        }
    }

    public void onJunctionSupplyConfigured() {
        if (!active || stepActionCompleted) return;
        if (currentStep == Step.STEP_12_JUNCTION_SUPPLY) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step10_result");
        }
    }

    public void onFolderBrowserOpened() {
        if (!active || stepActionCompleted) return;
        if ("ch4_workspace".equals(activeChapterId) && activeChapterStepIndex == 1) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.chapter.ch4.step2_result");
            return;
        }
        if (currentStep == Step.STEP_13_FOLDER_BROWSER) {
            markStepActionCompleted("gui.gtcalcboard.tutorial.step11_result");
        }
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

    public TrackType getTrackType() {
        return trackType;
    }

    public String getBoilerNodeId() {
        return boilerNodeId;
    }

    public void setBoilerNodeId(String id) {
        this.boilerNodeId = id;
    }

    public String getTurbineNodeId() {
        return turbineNodeId;
    }

    public void setTurbineNodeId(String id) {
        this.turbineNodeId = id;
    }

    public String getSelectorNodeId() {
        return selectorNodeId;
    }

    // --- Dynamic Widget Glowing Helpers ---

    public boolean isToolbarButtonGlowing(String buttonKey) {
        if (!active || stepActionCompleted) return false;
        if (currentStep == Step.STEP_1_ADD_RECIPE && "add_recipe".equals(buttonKey) && !fastTrackActive && activeChapterId == null) {
            return true;
        }
        if (fastTrackActive && fastTrackStepIndex == 0 && "add_recipe".equals(buttonKey)) {
            return true;
        }
        if (fastTrackActive && fastTrackStepIndex == 2 && "auto_ratio".equals(buttonKey)) {
            return true;
        }
        if ("ch1_solver".equals(activeChapterId) && (activeChapterStepIndex == 1 || activeChapterStepIndex == 2) && "auto_ratio".equals(buttonKey)) {
            return true;
        }
        if (currentStep == Step.STEP_13_FOLDER_BROWSER && "page_browser".equals(buttonKey)) {
            return true;
        }
        if ("ch4_workspace".equals(activeChapterId) && activeChapterStepIndex == 1 && "page_browser".equals(buttonKey)) {
            return true;
        }
        return false;
    }

    public boolean isNodeCloseButtonGlowing(String nodeId) {
        return false;
    }

    public boolean isNodeBaseTargetButtonGlowing(String nodeId) {
        if (!active || stepActionCompleted || nodeId == null) return false;
        if ("ch1_solver".equals(activeChapterId) && activeChapterStepIndex == 0) {
            com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
            if (tutPage != null) {
                ApiModelNode target = tutPage.getGraph().getNodes().stream()
                        .filter(n -> !n.isReroute() && "Plate Bender".equals(n.getName()))
                        .findFirst()
                        .orElse(null);
                return target != null && target.getId().equals(nodeId);
            }
        }
        return false;
    }

    public boolean isMachineIconGlowing(String nodeId) {
        if (!active || stepActionCompleted) return false;
        if (currentStep == Step.STEP_6_MACHINE_SELECTOR) {
            return selectorNodeId != null && selectorNodeId.equals(nodeId);
        }
        return false;
    }

    public boolean isMachineSelectorRowGlowing(ResourceLocation machineId) {
        if (!active || stepActionCompleted || machineId == null) return false;
        if (currentStep == Step.STEP_6_MACHINE_SELECTOR) {
            return ELECTRIC_BLAST_FURNACE_ID.equals(machineId);
        }
        return false;
    }

    public boolean isNodeConfigButtonGlowing(String nodeId) {
        if (!active || stepActionCompleted) return false;
        if (currentStep == Step.STEP_7_MACHINE_CONFIG) {
            return turbineNodeId != null && turbineNodeId.equals(nodeId);
        }
        return false;
    }

    public boolean isMachineConfigButtonGlowing(String nodeId) {
        return isNodeConfigButtonGlowing(nodeId);
    }

    public boolean isJunctionGlowing(String nodeId) {
        if (!active || stepActionCompleted || nodeId == null) return false;
        if (currentStep == Step.STEP_12_JUNCTION_SUPPLY) {
            com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
            if (tutPage != null) {
                ApiModelNode junc = tutPage.getGraph().getNodes().stream().filter(ApiModelNode::isReroute).findFirst().orElse(null);
                return junc != null && junc.getId().equals(nodeId);
            }
        }
        return false;
    }

    public boolean isFrameCollapseButtonGlowing(String frameId) {
        if (!active || stepActionCompleted) return false;
        return currentStep == Step.STEP_9_COMPOUND_MODULE;
    }

    public boolean isWireGlowing(String fromNodeId, String toNodeId) {
        if (!active || stepActionCompleted) return false;
        if (fastTrackActive && (fastTrackStepIndex == 2 || fastTrackStepIndex == 3)) {
            return true;
        }
        if ("ch2_wiring".equals(activeChapterId) && (activeChapterStepIndex == 0 || activeChapterStepIndex == 1)) {
            return true;
        }
        if (currentStep == Step.STEP_3_JUNCTION) {
            return (boilerNodeId != null && boilerNodeId.equals(fromNodeId))
                    || (turbineNodeId != null && turbineNodeId.equals(toNodeId));
        }
        if (currentStep == Step.STEP_4_SHIFT_WIRING) {
            return turbineNodeId != null && turbineNodeId.equals(toNodeId);
        }
        return false;
    }

    public boolean isPortGlowing(String nodeId, boolean isInput, int portIdx) {
        if (!active || stepActionCompleted || nodeId == null) return false;
        if (isFastTrackPortGlowing(nodeId, isInput, portIdx)) return true;
        if (isChapter1PortGlowing(nodeId, isInput, portIdx)) return true;
        if (isChapter2PortGlowing(nodeId, isInput, portIdx)) return true;
        if (isLegacyStep2PortGlowing(nodeId, isInput, portIdx)) return true;
        return isLegacyStep4PortGlowing(nodeId, isInput, portIdx);
    }

    private boolean isChapter1PortGlowing(String nodeId, boolean isInput, int portIdx) {
        if (!"ch1_solver".equals(activeChapterId) || activeChapterStepIndex != 3) return false;
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null) return false;

        ApiModelNode bath = findNodeByName(tutPage, "Chemical Bath");
        ApiModelNode feed = findNodeByName(tutPage, "Acid Supply Tank");
        if (bath == null || feed == null) return false;

        boolean feedConnected = tutPage.getGraph().getConnections().stream()
                .anyMatch(c -> c.fromNodeId().equals(feed.getId()) && c.toNodeId().equals(bath.getId()));

        if (!feedConnected) {
            if (!isInput && portIdx == 0 && feed.getId().equals(nodeId)) return true;
            return isInput && portIdx == 0 && bath.getId().equals(nodeId);
        }
        return isInput && portIdx == 0 && bath.getId().equals(nodeId);
    }

    private ApiModelNode findNodeByName(com.gtceu.calcboard.ApiStoragePages.Page tutPage, String name) {
        return tutPage.getGraph().getNodes().stream()
                .filter(n -> !n.isReroute() && name.equals(n.getName()))
                .findFirst().orElse(null);
    }

    private boolean isFastTrackPortGlowing(String nodeId, boolean isInput, int portIdx) {
        return fastTrackActive && fastTrackStepIndex == 1 && !isInput && portIdx == 0 && nodeId.equals(boilerNodeId);
    }

    private boolean isChapter2PortGlowing(String nodeId, boolean isInput, int portIdx) {
        if (!"ch2_wiring".equals(activeChapterId)) return false;
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        if (tutPage == null) return false;

        if (activeChapterStepIndex == 2 && !isInput && portIdx == 1) {
            ApiModelNode separator = tutPage.getGraph().getNodes().stream()
                    .filter(n -> "Air Separator".equals(n.getName()))
                    .findFirst().orElse(null);
            return separator != null && separator.getId().equals(nodeId);
        }
        if (activeChapterStepIndex == 3 && isInput && portIdx == 0) {
            ApiModelNode extruder = tutPage.getGraph().getNodes().stream()
                    .filter(n -> "Plate Extruder".equals(n.getName()))
                    .findFirst().orElse(null);
            return extruder != null && extruder.getId().equals(nodeId);
        }
        return false;
    }

    private boolean isLegacyStep2PortGlowing(String nodeId, boolean isInput, int portIdx) {
        return currentStep == Step.STEP_2_DRAG_TO_SEARCH && !isInput && portIdx == 0 && nodeId.equals(boilerNodeId);
    }

    private boolean isLegacyStep4PortGlowing(String nodeId, boolean isInput, int portIdx) {
        if (currentStep != Step.STEP_4_SHIFT_WIRING) return false;
        com.gtceu.calcboard.ApiStoragePages.Page tutPage = getTutorialPage();
        ApiModelNode junction = tutPage != null ? tutPage.getGraph().getNodes().stream().filter(ApiModelNode::isReroute).findFirst().orElse(null) : null;
        String sourceId = junction != null ? junction.getId() : boilerNodeId;
        if (!isInput && portIdx == 0 && nodeId.equals(sourceId)) return true;
        return isInput && portIdx == 0 && nodeId.equals(turbineNodeId);
    }

    public static int getGlowBorderColor(int defaultBorder) {
        float time = (System.currentTimeMillis() % 1200) / 600.0f;
        float factor = (float) (0.5 + 0.5 * Math.sin(time * Math.PI));
        int r = (int) (0x00 * (1 - factor) + 0x00 * factor);
        int g = (int) (0xEE * (1 - factor) + 0xFF * factor);
        int b = (int) (0x76 * (1 - factor) + 0xFF * factor);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public static int getGlowBgColor(int defaultBg) {
        float time = (System.currentTimeMillis() % 1200) / 600.0f;
        float factor = (float) (0.5 + 0.5 * Math.sin(time * Math.PI));
        int r = (int) (0x1C * (1 - factor) + 0x3A * factor);
        int g = (int) (0x35 * (1 - factor) + 0x6A * factor);
        int b = (int) (0x24 * (1 - factor) + 0x4E * factor);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void playUiSound(int soundType, float pitch) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                net.minecraft.sounds.SoundEvent sound = switch (soundType) {
                    case 1 -> SoundEvents.EXPERIENCE_ORB_PICKUP;
                    case 2 -> SoundEvents.UI_TOAST_CHALLENGE_COMPLETE;
                    default -> SoundEvents.UI_TOAST_IN;
                };
                mc.getSoundManager().play(
                    SimpleSoundInstance.forUI(sound, pitch)
                );
            }
        } catch (Throwable ignored) {}
    }

    public enum Step {
        STEP_1_ADD_RECIPE(1, "gui.gtcalcboard.tutorial.step1_title", "gui.gtcalcboard.tutorial.step1_desc", "gui.gtcalcboard.tutorial.step1_result"),
        STEP_2_DRAG_TO_SEARCH(2, "gui.gtcalcboard.tutorial.step2_title", "gui.gtcalcboard.tutorial.step2_desc", "gui.gtcalcboard.tutorial.step2_result"),
        STEP_3_JUNCTION(3, "gui.gtcalcboard.tutorial.step3_title", "gui.gtcalcboard.tutorial.step3_desc", "gui.gtcalcboard.tutorial.step3_result"),
        STEP_4_SHIFT_WIRING(4, "gui.gtcalcboard.tutorial.step4_title", "gui.gtcalcboard.tutorial.step4_desc", "gui.gtcalcboard.tutorial.step4_result"),
        STEP_5_JUNCTION_ETA(5, "gui.gtcalcboard.tutorial.step5_junction_title", "gui.gtcalcboard.tutorial.step5_junction_desc", "gui.gtcalcboard.tutorial.step5_junction_result"),
        STEP_6_MACHINE_SELECTOR(6, "gui.gtcalcboard.tutorial.step5_selector_title", "gui.gtcalcboard.tutorial.step5_selector_desc", "gui.gtcalcboard.tutorial.step5_selector_result"),
        STEP_7_MACHINE_CONFIG(7, "gui.gtcalcboard.tutorial.step5_title", "gui.gtcalcboard.tutorial.step5_desc", "gui.gtcalcboard.tutorial.step5_result"),
        STEP_8_GROUP_FRAME(8, "gui.gtcalcboard.tutorial.step6_title", "gui.gtcalcboard.tutorial.step6_desc", "gui.gtcalcboard.tutorial.step6_result"),
        STEP_9_COMPOUND_MODULE(9, "gui.gtcalcboard.tutorial.step7_title", "gui.gtcalcboard.tutorial.step7_desc", "gui.gtcalcboard.tutorial.step7_result"),
        STEP_10_SHARED_MACHINE(10, "gui.gtcalcboard.tutorial.step8_title", "gui.gtcalcboard.tutorial.step8_desc", "gui.gtcalcboard.tutorial.step8_result"),
        STEP_11_BOM_INSPECTION(11, "gui.gtcalcboard.tutorial.step9_title", "gui.gtcalcboard.tutorial.step9_desc", "gui.gtcalcboard.tutorial.step9_result"),
        STEP_12_JUNCTION_SUPPLY(12, "gui.gtcalcboard.tutorial.step10_title", "gui.gtcalcboard.tutorial.step10_desc", "gui.gtcalcboard.tutorial.step10_result"),
        STEP_13_FOLDER_BROWSER(13, "gui.gtcalcboard.tutorial.step11_title", "gui.gtcalcboard.tutorial.step11_desc", "gui.gtcalcboard.tutorial.step11_result"),
        COMPLETED(14, "gui.gtcalcboard.tutorial.completed_title", "gui.gtcalcboard.tutorial.completed_desc", "gui.gtcalcboard.tutorial.completed_desc");

        private final int stepNumber;
        private final String titleKey;
        private final String descKey;
        private final String resultKey;

        Step(int stepNumber, String titleKey, String descKey, String resultKey) {
            this.stepNumber = stepNumber;
            this.titleKey = titleKey;
            this.descKey = descKey;
            this.resultKey = resultKey;
        }

        public int getStepNumber() {
            return stepNumber;
        }

        public String getTitleKey() {
            return titleKey;
        }

        public String getDescKey() {
            return descKey;
        }

        public String getResultKey() {
            return resultKey;
        }
    }

    /**
     * Detects contextual usage patterns and serves single-occurrence in-game hints.
     */
    public static class Nudges {
        private static final Nudges INSTANCE = new Nudges();
        private static final long NUDGE_DISPLAY_DURATION_MS = 5000L;

        public static Nudges getInstance() {
            return INSTANCE;
        }

        private final Map<String, Nudge> registry = new LinkedHashMap<>();
        private final Set<String> seenNudges = new HashSet<>();
        private boolean nudgesEnabled = true;
        private Nudge activeNudge = null;
        private long activeNudgeTimestamp = 0L;

        private Nudges() {
            registerNudge(new Nudge(
                    "nudge_auto_connect",
                    NudgeTrigger.AUTO_CONNECT,
                    Component.translatable("gui.gtcalcboard.nudge.auto_connect"),
                    "Shift+C",
                    "ch2_wiring"
            ));
            registerNudge(new Nudge(
                    "nudge_wire_reroute",
                    NudgeTrigger.WIRE_REROUTE,
                    Component.translatable("gui.gtcalcboard.nudge.wire_reroute"),
                    "Double-Click",
                    "ch2_wiring"
            ));
            registerNudge(new Nudge(
                    "nudge_loop_damped",
                    NudgeTrigger.LOOP_DAMPED,
                    Component.translatable("gui.gtcalcboard.nudge.loop_damped"),
                    "Shift+RClick",
                    "ch1_solver"
            ));
            registerNudge(new Nudge(
                    "nudge_byproduct_void",
                    NudgeTrigger.BYPRODUCT_VOID,
                    Component.translatable("gui.gtcalcboard.nudge.byproduct_void"),
                    "Shift+RClick",
                    "ch2_wiring"
            ));
            registerNudge(new Nudge(
                    "nudge_module_subpage",
                    NudgeTrigger.MODULE_SUBPAGE,
                    Component.translatable("gui.gtcalcboard.nudge.module_subpage"),
                    "Double-Click",
                    "ch3_packaging"
            ));
        }

        public void registerNudge(Nudge nudge) {
            if (nudge != null) {
                registry.put(nudge.nudgeId(), nudge);
            }
        }

        public boolean isNudgesEnabled() {
            return nudgesEnabled;
        }

        public void setNudgesEnabled(boolean enabled) {
            this.nudgesEnabled = enabled;
            if (!enabled) {
                dismissActiveNudge();
            }
        }

        public boolean hasSeenNudge(String nudgeId) {
            return seenNudges.contains(nudgeId);
        }

        public void resetSeenNudges() {
            seenNudges.clear();
            dismissActiveNudge();
        }

        public boolean triggerNudge(String nudgeId) {
            if (!nudgesEnabled || seenNudges.contains(nudgeId)) {
                return false;
            }
            if (getActiveNudge() != null) {
                return false;
            }
            Nudge nudge = registry.get(nudgeId);
            if (nudge == null) {
                return false;
            }
            seenNudges.add(nudgeId);
            activeNudge = nudge;
            activeNudgeTimestamp = System.currentTimeMillis();
            return true;
        }

        public Nudge getActiveNudge() {
            if (activeNudge == null) return null;
            if (System.currentTimeMillis() - activeNudgeTimestamp > NUDGE_DISPLAY_DURATION_MS) {
                activeNudge = null;
                return null;
            }
            return activeNudge;
        }

        public void dismissActiveNudge() {
            activeNudge = null;
            activeNudgeTimestamp = 0L;
        }

        public void checkTriggers(ApiStoragePages.Page page) {
            if (!nudgesEnabled || page == null || page.getGraph() == null) return;
            if (ClientTutorial.getInstance().isActive()) return;
            if (getActiveNudge() != null) return;

            ApiModelGraph graph = page.getGraph();
            checkAutoConnectTrigger(graph);
            if (getActiveNudge() != null) return;
            checkWireRerouteTrigger(graph);
            if (getActiveNudge() != null) return;
            checkLoopDampedTrigger(graph);
            if (getActiveNudge() != null) return;
            checkByproductVoidTrigger(graph);
            if (getActiveNudge() != null) return;
            checkModuleSubpageTrigger(graph);
        }

        private void checkAutoConnectTrigger(ApiModelGraph graph) {
            if (seenNudges.contains("nudge_auto_connect")) return;
            long nonRerouteCount = graph.getNodes().stream().filter(n -> !n.isReroute()).count();
            if (nonRerouteCount >= 2 && graph.getConnections().isEmpty()) {
                triggerNudge("nudge_auto_connect");
            }
        }

        private void checkWireRerouteTrigger(ApiModelGraph graph) {
            if (seenNudges.contains("nudge_wire_reroute")) return;
            for (ApiModelGraph.ConnectionEdge edge : graph.getConnections()) {
                ApiModelNode from = graph.findNodeById(edge.fromNodeId());
                ApiModelNode to = graph.findNodeById(edge.toNodeId());
                if (from != null && to != null) {
                    double dist = Math.hypot(to.getPosX() - from.getPosX(), to.getPosY() - from.getPosY());
                    if (dist >= 250.0) {
                        triggerNudge("nudge_wire_reroute");
                        return;
                    }
                }
            }
        }

        private void checkLoopDampedTrigger(ApiModelGraph graph) {
            if (seenNudges.contains("nudge_loop_damped")) return;
            boolean hasDamped = graph.getNodes().stream()
                    .filter(n -> !n.isReroute())
                    .anyMatch(n -> {
                        for (int i = 0; i < n.getInputs().size(); i++) {
                            var stats = graph.getInputPortStats(n, i);
                            if (stats != null && (stats.isUnfedDampedLoop() || stats.isSteadyStateRecirculating())) {
                                return true;
                            }
                        }
                        return false;
                    });
            if (hasDamped) {
                triggerNudge("nudge_loop_damped");
            }
        }

        private void checkByproductVoidTrigger(ApiModelGraph graph) {
            if (seenNudges.contains("nudge_byproduct_void")) return;
            for (ApiModelNode node : graph.getNodes()) {
                if (node.isReroute()) continue;
                for (int i = 0; i < node.getOutputs().size(); i++) {
                    var stats = graph.getOutputPortStats(node, i);
                    if (stats != null && stats.surplusRate() > 0.001 && !node.isOutputPortVoided(i)) {
                        triggerNudge("nudge_byproduct_void");
                        return;
                    }
                }
            }
        }

        private void checkModuleSubpageTrigger(ApiModelGraph graph) {
            if (seenNudges.contains("nudge_module_subpage")) return;
            boolean hasModule = graph.getNodes().stream().anyMatch(ApiModelNode::isModule);
            if (hasModule) {
                triggerNudge("nudge_module_subpage");
            }
        }
    }

    /**
     * Renders non-intrusive contextual toast notifications in the bottom-right corner.
     */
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
            int borderColor = bodyHover ? 0xFF38BDF8 : 0xFF00E676;

            graphics.fill(x, y, x + TOAST_WIDTH, y + TOAST_HEIGHT, 0xF2161C26);
            graphics.renderOutline(x, y, TOAST_WIDTH, TOAST_HEIGHT, borderColor);
            graphics.renderOutline(x + 1, y + 1, TOAST_WIDTH - 2, TOAST_HEIGHT - 2, bodyHover ? 0x6638BDF8 : 0x4400E676);

            String tag = "💡 " + Component.translatable("gui.gtcalcboard.nudge.tip_tag").getString();
            graphics.drawString(font, tag, x + 8, y + 6, 0xFFFFEE55, false);

            if (nudge.targetShortcutKey() != null && !nudge.targetShortcutKey().isEmpty()) {
                String badge = "[" + nudge.targetShortcutKey() + "]";
                int badgeW = font.width(badge);
                graphics.drawString(font, badge, x + TOAST_WIDTH - badgeW - 20, y + 6, 0xFF38BDF8, false);
            }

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

            if (mouseX >= x && mouseX <= x + TOAST_WIDTH && mouseY >= y && mouseY <= y + TOAST_HEIGHT) {
                boolean isCloseClick = mouseX >= x + TOAST_WIDTH - 20 && mouseY <= y + 18;
                Nudges.getInstance().dismissActiveNudge();
                if (!isCloseClick && nudge.relatedChapterId() != null) {
                    ClientTutorial.getInstance().startChapter(screen, nudge.relatedChapterId());
                }
                return true;
            }
            return false;
        }
    }

    /**
     * Encapsulates contextual mini-hint parameters.
     */
    public record Nudge(
        String nudgeId,
        NudgeTrigger triggerType,
        Component message,
        String targetShortcutKey,
        String relatedChapterId
    ) {}

    /**
     * Definition contract for modular topic-based academy chapters.
     */
    public interface Chapter {
        String getChapterId();

        Component getTitle();

        Component getDescription();

        ResourceLocation getIconTexture();

        List<Step> getSteps();

        void onChapterEnter(ApiStoragePages.Page tutorialPage);
    }

    /**
     * Triggers for contextual mini-hints during regular canvas gameplay.
     */
    public enum NudgeTrigger {
        AUTO_CONNECT,
        WIRE_REROUTE,
        LOOP_DAMPED,
        BYPRODUCT_VOID,
        MODULE_SUBPAGE
    }

    /**
     * Defines execution metadata and setup hook for a single step in a tutorial track or chapter.
     */
    public record StepDef(
        int stepNumber,
        String titleKey,
        String descKey,
        String resultDescKey,
        Consumer<ApiStoragePages.Page> setupAction
    ) {
        public StepDef(int stepNumber, String titleKey, String descKey, Consumer<ApiStoragePages.Page> setupAction) {
            this(stepNumber, titleKey, descKey, descKey, setupAction);
        }

        public Component getTitle() {
            return Component.translatable(titleKey);
        }

        public Component getDescription() {
            return Component.translatable(descKey);
        }

        public Component getResultDescription() {
            return Component.translatable(resultDescKey != null ? resultDescKey : descKey);
        }
    }

    /**
     * Categorizes tutorial progression track types.
     */
    public enum TrackType {
        FAST_TRACK,
        ACADEMY_CHAPTER
    }
}
