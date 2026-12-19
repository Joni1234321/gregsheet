package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * Registry and coordinator for modular academy chapters and fast-track onboarding steps.
 */
public class ClientTutorialTracks {
    private static final ClientTutorialTracks INSTANCE = new ClientTutorialTracks();

    public static ClientTutorialTracks getInstance() {
        return INSTANCE;
    }

    private final Map<String, ClientTutorial.Chapter> chapters = new LinkedHashMap<>();
    private final Map<String, List<ClientTutorial.StepDef>> chapterStepDefs = new LinkedHashMap<>();
    private final List<ClientTutorial.StepDef> fastTrackSteps = new ArrayList<>();

    private ClientTutorialTracks() {
        initFastTrack();
        initChapter1();
        initChapter2();
        initChapter3();
        initChapter4();
    }

    public List<ClientTutorial.Chapter> getChapters() {
        return new ArrayList<>(chapters.values());
    }

    public ClientTutorial.Chapter getChapter(String chapterId) {
        return chapters.get(chapterId);
    }

    public List<ClientTutorial.StepDef> getChapterSteps(String chapterId) {
        return chapterStepDefs.getOrDefault(chapterId, Collections.emptyList());
    }

    public List<ClientTutorial.StepDef> getFastTrackSteps() {
        return Collections.unmodifiableList(fastTrackSteps);
    }

    private void initFastTrack() {
        fastTrackSteps.add(new ClientTutorial.StepDef(1,
                "gui.gtcalcboard.tutorial.fast_track.step1_title",
                "gui.gtcalcboard.tutorial.fast_track.step1_desc",
                "gui.gtcalcboard.tutorial.fast_track.step1_result",
                tutPage -> tutPage.getGraph().clear()));

        fastTrackSteps.add(new ClientTutorial.StepDef(2,
                "gui.gtcalcboard.tutorial.fast_track.step2_title",
                "gui.gtcalcboard.tutorial.fast_track.step2_desc",
                "gui.gtcalcboard.tutorial.fast_track.step2_result",
                this::setupFastTrackStep2));

        fastTrackSteps.add(new ClientTutorial.StepDef(3,
                "gui.gtcalcboard.tutorial.fast_track.step3_title",
                "gui.gtcalcboard.tutorial.fast_track.step3_desc",
                "gui.gtcalcboard.tutorial.fast_track.step3_result",
                this::setupFastTrackStep3));

        fastTrackSteps.add(new ClientTutorial.StepDef(4,
                "gui.gtcalcboard.tutorial.fast_track.step4_title",
                "gui.gtcalcboard.tutorial.fast_track.step4_desc",
                "gui.gtcalcboard.tutorial.fast_track.step4_result",
                this::setupFastTrackStep4));
    }

    private void setupFastTrackStep2(ApiStoragePages.Page page) {
        ApiModelNode existingBoiler = page.getGraph().getNodes().stream()
                .filter(n -> !n.isReroute() && n.getOutputs().stream().anyMatch(o -> o.isFluid() && "Steam".equalsIgnoreCase(o.getDisplayName())))
                .findFirst()
                .orElse(null);
        if (existingBoiler != null) {
            ClientTutorial.getInstance().setBoilerNodeId(existingBoiler.getId());
            return;
        }

        page.getGraph().clear();
        ApiModelNode boiler = ApiModelNode.create("Boiler (Tutorial)", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler.setEnergyType(com.gtceu.calcboard.ApiModelTypes.Energy.HEAT_OR_SELF);
        boiler.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
        boiler.setPosX(-160);
        boiler.setPosY(-40);
        boiler.setMachineCount(1.0);
        page.getGraph().addNode(boiler);
        ClientTutorial.getInstance().setBoilerNodeId(boiler.getId());
    }

    private void setupFastTrackStep3(ApiStoragePages.Page page) {
        String bId = ClientTutorial.getInstance().getBoilerNodeId();
        String tId = ClientTutorial.getInstance().getTurbineNodeId();
        ApiModelNode existingBoiler = (bId != null) ? page.getGraph().findNodeById(bId) : null;
        ApiModelNode existingTurbine = (tId != null) ? page.getGraph().findNodeById(tId) : null;
        if (existingBoiler != null && existingTurbine != null) {
            final String bFinalId = existingBoiler.getId();
            final String tFinalId = existingTurbine.getId();
            boolean hasConn = page.getGraph().getConnections().stream()
                    .anyMatch(c -> c.fromNodeId().equals(bFinalId) && c.toNodeId().equals(tFinalId));
            if (hasConn) {
                return;
            }
        }

        page.getGraph().clear();
        ApiModelNode boiler = ApiModelNode.create("Boiler (Tutorial)", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        boiler.setEnergyType(com.gtceu.calcboard.ApiModelTypes.Energy.HEAT_OR_SELF);
        boiler.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
        boiler.setPosX(-160);
        boiler.setPosY(-40);
        boiler.setMachineCount(1.0);

        ApiModelNode turbine = ApiModelNode.create("Steam Turbine (Tutorial)", 20.0, 64.0, ApiModelTypes.Voltage.LV);
        turbine.setGenerator(true);
        turbine.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 100.0, 1.0));
        turbine.setPosX(100);
        turbine.setPosY(-40);
        turbine.setMachineCount(1.0);

        page.getGraph().addNode(boiler);
        page.getGraph().addNode(turbine);
        page.getGraph().addConnection(boiler.getId(), 0, turbine.getId(), 0);
        ClientTutorial.getInstance().setBoilerNodeId(boiler.getId());
        ClientTutorial.getInstance().setTurbineNodeId(turbine.getId());
    }

    private void setupFastTrackStep4(ApiStoragePages.Page page) {
        String tId = ClientTutorial.getInstance().getTurbineNodeId();
        ApiModelNode turbine = (tId != null) ? page.getGraph().findNodeById(tId) : null;
        if (turbine != null && Math.abs(turbine.getMachineCount() - 5.0) < 0.001) {
            return;
        }

        setupFastTrackStep3(page);
        turbine = page.getGraph().getNodes().stream()
                .filter(n -> !n.isReroute() && n.isGenerator())
                .findFirst()
                .orElse(null);
        if (turbine != null) {
            turbine.setMachineCount(5.0);
            ClientTutorial.getInstance().setTurbineNodeId(turbine.getId());
        }
    }

    private void initChapter1() {
        String id = "ch1_solver";
        List<ClientTutorial.StepDef> steps = List.of(
                new ClientTutorial.StepDef(1,
                        "gui.gtcalcboard.tutorial.chapter.ch1.step1_title",
                        "gui.gtcalcboard.tutorial.chapter.ch1.step1_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch1.step1_result",
                        this::setupCh1Step1),
                new ClientTutorial.StepDef(2,
                        "gui.gtcalcboard.tutorial.chapter.ch1.step2_title",
                        "gui.gtcalcboard.tutorial.chapter.ch1.step2_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch1.step2_result",
                        this::setupCh1Step2),
                new ClientTutorial.StepDef(3,
                        "gui.gtcalcboard.tutorial.chapter.ch1.step3_title",
                        "gui.gtcalcboard.tutorial.chapter.ch1.step3_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch1.step3_result",
                        this::setupCh1Step3),
                new ClientTutorial.StepDef(4,
                        "gui.gtcalcboard.tutorial.chapter.ch1.step4_title",
                        "gui.gtcalcboard.tutorial.chapter.ch1.step4_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch1.step4_result",
                        this::setupCh1Step4)
        );
        chapterStepDefs.put(id, steps);
        chapters.put(id, new SimpleChapter(id,
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch1.title"),
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch1.desc"),
                ResourceLocation.tryParse("gtceu:textures/gui/icon/calculator.png"),
                List.of(ClientTutorial.Step.STEP_4_SHIFT_WIRING, ClientTutorial.Step.STEP_5_JUNCTION_ETA, ClientTutorial.Step.STEP_7_MACHINE_CONFIG),
                steps.get(0).setupAction()));
    }

    private void setupCh1Step1(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ApiModelNode oreSmelter = ApiModelNode.create("Iron Smelter", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        oreSmelter.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ore"), "Iron Ore", 1.0));
        oreSmelter.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
        oreSmelter.setMachineCount(1.0);
        oreSmelter.setPos(-160, -40);

        ApiModelNode plateBender = ApiModelNode.create("Plate Bender", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        plateBender.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0));
        plateBender.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_plate"), "Iron Plate", 1.0));
        plateBender.setMachineCount(2.0);
        plateBender.setPos(120, -40);

        page.getGraph().addNode(oreSmelter);
        page.getGraph().addNode(plateBender);
        page.getGraph().addConnection(oreSmelter.getId(), 0, plateBender.getId(), 0);
    }

    private void setupCh1Step2(ApiStoragePages.Page page) {
        ApiModelNode plateBender = page.getGraph().getNodes().stream()
                .filter(n -> !n.isReroute() && "Plate Bender".equals(n.getName()))
                .findFirst()
                .orElse(null);
        if (plateBender != null) {
            plateBender.setBaseNode(true);
            return;
        }

        setupCh1Step1(page);
        plateBender = page.getGraph().getNodes().stream()
                .filter(n -> !n.isReroute() && "Plate Bender".equals(n.getName()))
                .findFirst()
                .orElse(null);
        if (plateBender != null) {
            plateBender.setBaseNode(true);
        }
    }

    private void setupCh1Step3(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ApiModelNode wiremill = ApiModelNode.create("Wire Mill", 40.0, 30.0, ApiModelTypes.Voltage.LV);
        wiremill.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 1.0));
        wiremill.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_single_wire"), "Copper Wire", 2.0));
        wiremill.setMachineCount(2.0);
        wiremill.setPos(-160, -40);

        ApiModelNode assembler = ApiModelNode.create("Cable Assembler", 40.0, 30.0, ApiModelTypes.Voltage.LV);
        assembler.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_single_wire"), "Copper Wire", 3.0));
        assembler.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_single_cable"), "Copper Cable", 1.0));
        assembler.setMachineCount(1.0);
        assembler.setBaseNode(true);
        assembler.setPos(120, -40);

        page.getGraph().addNode(wiremill);
        page.getGraph().addNode(assembler);
        page.getGraph().addConnection(wiremill.getId(), 0, assembler.getId(), 0);
    }

    private void setupCh1Step4(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ApiModelNode feed = ApiModelNode.create("Acid Supply Tank", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        feed.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "Sulfuric Acid", 10.0, 1.0));
        feed.setMachineCount(1.0);
        feed.setPos(-240, 40);

        ApiModelNode bath = ApiModelNode.create("Chemical Bath", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        bath.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "Sulfuric Acid", 100.0, 1.0));
        bath.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:raw_iron"), "Raw Iron", 1.0));
        bath.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:iron_slurry"), "Iron Slurry", 100.0, 1.0));
        bath.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:purified_iron_ore"), "Purified Iron", 1.0));
        bath.setMachineCount(1.0);
        bath.setPos(-20, -70);

        ApiModelNode centrifuge = ApiModelNode.create("Acid Centrifuge", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        centrifuge.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:iron_slurry"), "Iron Slurry", 100.0, 1.0));
        centrifuge.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:sulfuric_acid"), "Sulfuric Acid", 80.0, 1.0));
        centrifuge.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_dust"), "Iron Dust", 1.0));
        centrifuge.setMachineCount(1.0);
        centrifuge.setPos(160, 40);

        page.getGraph().addNode(feed);
        page.getGraph().addNode(bath);
        page.getGraph().addNode(centrifuge);

        page.getGraph().addConnection(bath.getId(), 0, centrifuge.getId(), 0);
        page.getGraph().addConnection(centrifuge.getId(), 0, bath.getId(), 0);
    }

    private void initChapter2() {
        String id = "ch2_wiring";
        List<ClientTutorial.StepDef> steps = List.of(
                new ClientTutorial.StepDef(1,
                        "gui.gtcalcboard.tutorial.chapter.ch2.step1_title",
                        "gui.gtcalcboard.tutorial.chapter.ch2.step1_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch2.step1_result",
                        this::setupCh2Step1),
                new ClientTutorial.StepDef(2,
                        "gui.gtcalcboard.tutorial.chapter.ch2.step2_title",
                        "gui.gtcalcboard.tutorial.chapter.ch2.step2_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch2.step2_result",
                        this::setupCh2Step2),
                new ClientTutorial.StepDef(3,
                        "gui.gtcalcboard.tutorial.chapter.ch2.step3_title",
                        "gui.gtcalcboard.tutorial.chapter.ch2.step3_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch2.step3_result",
                        this::setupCh2Step3),
                new ClientTutorial.StepDef(4,
                        "gui.gtcalcboard.tutorial.chapter.ch2.step4_title",
                        "gui.gtcalcboard.tutorial.chapter.ch2.step4_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch2.step4_result",
                        this::setupCh2Step4)
        );
        chapterStepDefs.put(id, steps);
        chapters.put(id, new SimpleChapter(id,
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch2.title"),
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch2.desc"),
                ResourceLocation.tryParse("gtceu:textures/gui/icon/wiring.png"),
                List.of(ClientTutorial.Step.STEP_3_JUNCTION, ClientTutorial.Step.STEP_4_SHIFT_WIRING, ClientTutorial.Step.STEP_12_JUNCTION_SUPPLY),
                steps.get(0).setupAction()));
    }

    private void setupCh2Step1(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ApiModelNode pump = ApiModelNode.create("Primary Pump", 20.0, 16.0, ApiModelTypes.Voltage.LV);
        pump.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:water"), "Water", 1000.0, 1.0));
        pump.setPos(-240, -40);

        ApiModelNode consumer = ApiModelNode.create("Main Consumer", 20.0, 16.0, ApiModelTypes.Voltage.LV);
        consumer.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:water"), "Water", 1000.0, 1.0));
        consumer.setPos(200, -40);

        page.getGraph().addNode(pump);
        page.getGraph().addNode(consumer);
        page.getGraph().addConnection(pump.getId(), 0, consumer.getId(), 0);
    }

    private void setupCh2Step2(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ApiModelNode pump = ApiModelNode.create("Primary Pump", 20.0, 16.0, ApiModelTypes.Voltage.LV);
        pump.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:water"), "Water", 1000.0, 1.0));
        pump.setPos(-200, -40);

        ApiModelNode junc = ApiModelNode.createReroute(0, -40);
        junc.bindRerouteIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:water"), "Water", 1000.0, 1.0));

        ApiModelNode lineA = ApiModelNode.create("Line A (Priority)", 20.0, 16.0, ApiModelTypes.Voltage.LV);
        lineA.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:water"), "Water", 600.0, 1.0));
        lineA.setPos(200, -90);

        ApiModelNode lineB = ApiModelNode.create("Line B (Surplus)", 20.0, 16.0, ApiModelTypes.Voltage.LV);
        lineB.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:water"), "Water", 600.0, 1.0));
        lineB.setPos(200, 30);

        page.getGraph().addNode(pump);
        page.getGraph().addNode(junc);
        page.getGraph().addNode(lineA);
        page.getGraph().addNode(lineB);

        page.getGraph().addConnection(pump.getId(), 0, junc.getId(), 0);
        page.getGraph().addConnection(junc.getId(), 0, lineA.getId(), 0);
        page.getGraph().addConnection(junc.getId(), 0, lineB.getId(), 0);
    }

    private void setupCh2Step3(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ApiModelNode centrifuge = ApiModelNode.create("Air Separator", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        centrifuge.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:air"), "Air", 200.0, 1.0));
        centrifuge.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitrogen"), "Nitrogen", 150.0, 1.0));
        centrifuge.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen", 50.0, 1.0));
        centrifuge.setPos(-160, -40);

        ApiModelNode consumer = ApiModelNode.create("Nitrogen Consumer", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        consumer.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:nitrogen"), "Nitrogen", 150.0, 1.0));
        consumer.setPos(140, -40);

        page.getGraph().addNode(centrifuge);
        page.getGraph().addNode(consumer);
        page.getGraph().addConnection(centrifuge.getId(), 0, consumer.getId(), 0);
    }

    private void setupCh2Step4(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ApiModelNode extruder = ApiModelNode.create("Plate Extruder", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        ApiModelRecipe.Stack ing = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 1.0);
        ing.addAlternative(ResourceLocation.tryParse("gtceu:aluminium_ingot"));
        ing.addAlternative(ResourceLocation.tryParse("minecraft:copper_ingot"));
        extruder.addInput(ing);
        extruder.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_plate"), "Plate", 1.0));
        extruder.setPos(0, -40);

        page.getGraph().addNode(extruder);
    }

    private void initChapter3() {
        String id = "ch3_packaging";
        List<ClientTutorial.StepDef> steps = List.of(
                new ClientTutorial.StepDef(1,
                        "gui.gtcalcboard.tutorial.chapter.ch3.step1_title",
                        "gui.gtcalcboard.tutorial.chapter.ch3.step1_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch3.step1_result",
                        this::setupCh3Step1),
                new ClientTutorial.StepDef(2,
                        "gui.gtcalcboard.tutorial.chapter.ch3.step2_title",
                        "gui.gtcalcboard.tutorial.chapter.ch3.step2_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch3.step2_result",
                        this::setupCh3Step2),
                new ClientTutorial.StepDef(3,
                        "gui.gtcalcboard.tutorial.chapter.ch3.step3_title",
                        "gui.gtcalcboard.tutorial.chapter.ch3.step3_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch3.step3_result",
                        this::setupCh3Step3),
                new ClientTutorial.StepDef(4,
                        "gui.gtcalcboard.tutorial.chapter.ch3.step4_title",
                        "gui.gtcalcboard.tutorial.chapter.ch3.step4_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch3.step4_result",
                        this::setupCh3Step4)
        );
        chapterStepDefs.put(id, steps);
        chapters.put(id, new SimpleChapter(id,
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch3.title"),
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch3.desc"),
                ResourceLocation.tryParse("gtceu:textures/gui/icon/packaging.png"),
                List.of(ClientTutorial.Step.STEP_10_SHARED_MACHINE, ClientTutorial.Step.STEP_9_COMPOUND_MODULE, ClientTutorial.Step.STEP_11_BOM_INSPECTION),
                steps.get(0).setupAction()));
    }

    private void setupCh3Step1(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ResourceLocation icon = ResourceLocation.tryParse("gtceu:lv_cutter");
        ApiModelNode c1 = ApiModelNode.create(icon, "Cutter 1", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        c1.setMachineCount(0.15);
        c1.setPos(-240, -40);

        ApiModelNode c2 = ApiModelNode.create(icon, "Cutter 2", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        c2.setMachineCount(0.20);
        c2.setPos(0, -40);

        ApiModelNode c3 = ApiModelNode.create(icon, "Cutter 3", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        c3.setMachineCount(0.10);
        c3.setPos(240, -40);

        page.getGraph().addNode(c1);
        page.getGraph().addNode(c2);
        page.getGraph().addNode(c3);
    }

    private void setupCh3Step2(ApiStoragePages.Page page) {
        if (!page.getGraph().getFrames().isEmpty()) {
            return;
        }

        page.getGraph().clear();
        ApiModelNode n1 = ApiModelNode.create("Module Step A", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        n1.setPos(-120, -40);
        ApiModelNode n2 = ApiModelNode.create("Module Step B", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        n2.setPos(120, -40);

        page.getGraph().addNode(n1);
        page.getGraph().addNode(n2);
        ApiModelBox frame = ApiModelBox.createFromNodes("Factory Block", List.of(n1, n2), ApiModelBox.COLOR_BLUE);
        page.getGraph().addFrame(frame);
    }

    private void setupCh3Step3(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ApiModelNode subA = ApiModelNode.create("Sub Inner A", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        subA.setPos(-100, -30);
        ApiModelNode subB = ApiModelNode.create("Sub Inner B", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        subB.setPos(100, -30);

        ApiStoragePages.Page subPage = ApiStorage.getInstance().getPages().stream()
                .filter(p -> p.isModuleSubPage() && page.getId().equals(p.getParentPageId()))
                .findFirst()
                .orElse(null);
        if (subPage == null) {
            subPage = ApiStorage.getInstance().addPage("Sub Module Page");
            subPage.setPageType(ApiStorage.PageType.MODULE);
            subPage.setParentPageId(page.getId());
        } else {
            subPage.getGraph().clear();
        }
        subPage.getGraph().addNode(subA);
        subPage.getGraph().addNode(subB);

        ApiModelNode moduleNode = ApiModelNode.create("Compound Module Card", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        moduleNode.setModule(true);
        moduleNode.setSubPageId(subPage.getId());
        moduleNode.setPos(0, 0);
        moduleNode.setCardWidth(230);
        subPage.setParentModuleNodeId(moduleNode.getId());
        page.getGraph().addNode(moduleNode);
    }

    private void setupCh3Step4(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ApiModelNode furnace = ApiModelNode.create(ResourceLocation.tryParse("gtceu:electric_blast_furnace"), "Electric Blast Furnace", 200.0, 120.0, ApiModelTypes.Voltage.LV);
        furnace.setMultiblock(true);
        furnace.setMachineCount(1.0);
        furnace.setPos(0, -40);
        page.getGraph().addNode(furnace);
    }

    private void initChapter4() {
        String id = "ch4_workspace";
        List<ClientTutorial.StepDef> steps = List.of(
                new ClientTutorial.StepDef(1,
                        "gui.gtcalcboard.tutorial.chapter.ch4.step1_title",
                        "gui.gtcalcboard.tutorial.chapter.ch4.step1_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch4.step1_result",
                        this::setupCh4Step1),
                new ClientTutorial.StepDef(2,
                        "gui.gtcalcboard.tutorial.chapter.ch4.step2_title",
                        "gui.gtcalcboard.tutorial.chapter.ch4.step2_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch4.step2_result",
                        this::setupCh4Step2),
                new ClientTutorial.StepDef(3,
                        "gui.gtcalcboard.tutorial.chapter.ch4.step3_title",
                        "gui.gtcalcboard.tutorial.chapter.ch4.step3_desc",
                        "gui.gtcalcboard.tutorial.chapter.ch4.step3_result",
                        this::setupCh4Step3)
        );
        chapterStepDefs.put(id, steps);
        chapters.put(id, new SimpleChapter(id,
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch4.title"),
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch4.desc"),
                ResourceLocation.tryParse("gtceu:textures/gui/icon/workspace.png"),
                List.of(ClientTutorial.Step.STEP_13_FOLDER_BROWSER),
                steps.get(0).setupAction()));
    }

    private void setupCh4Step1(ApiStoragePages.Page page) {
        page.getGraph().clear();
        page.setDefaultVoltageTier(ApiModelTypes.Voltage.LV);
        ApiModelNode m = ApiModelNode.create("LV Wiremill", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        m.setPos(0, -40);
        page.getGraph().addNode(m);
    }

    private void setupCh4Step2(ApiStoragePages.Page page) {
        page.setFolderPath("Factory/Refining");
    }

    private void setupCh4Step3(ApiStoragePages.Page page) {
        page.getGraph().clear();
        ApiModelNode gen = ApiModelNode.create("Page A Generator", 20.0, 100.0, ApiModelTypes.Voltage.LV);
        gen.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 500.0, 1.0));
        gen.setPos(0, -40);
        page.getGraph().addNode(gen);
    }

    private record SimpleChapter(
            String id,
            Component title,
            Component description,
            ResourceLocation icon,
            List<ClientTutorial.Step> steps,
            java.util.function.Consumer<ApiStoragePages.Page> enterAction
    ) implements ClientTutorial.Chapter {
        @Override
        public String getChapterId() {
            return id;
        }

        @Override
        public Component getTitle() {
            return title;
        }

        @Override
        public Component getDescription() {
            return description;
        }

        @Override
        public ResourceLocation getIconTexture() {
            return icon;
        }

        @Override
        public List<ClientTutorial.Step> getSteps() {
            return steps;
        }

        @Override
        public void onChapterEnter(ApiStoragePages.Page tutorialPage) {
            if (enterAction != null && tutorialPage != null) {
                enterAction.accept(tutorialPage);
            }
        }
    }
}
