package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.function.Consumer;

/** The fast track and the academy chapters: their steps and the practice board each step starts with. */
public class ClientTutorialTracks {
    private static final ClientTutorialTracks INSTANCE = new ClientTutorialTracks();

    public static ClientTutorialTracks getInstance() {
        return INSTANCE;
    }

    private final Map<String, ClientTutorial.Chapter> chapters = new LinkedHashMap<>();
    private final Map<String, List<ClientTutorial.StepDef>> chapterStepDefs = new LinkedHashMap<>();
    private final List<ClientTutorial.StepDef> fastTrackSteps = steps("gui.gtcalcboard.tutorial.fast_track",
            page -> page.getGraph().clear(), this::setupFastTrackStep2, this::setupFastTrackStep3, this::setupFastTrackStep4);

    private ClientTutorialTracks() {
        chapter("ch1_solver", "gui.gtcalcboard.tutorial.chapter.ch1", Component.translatable("gui.gtcalcboard.tutorial.chapter.ch1.title"),
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch1.desc"),
                this::setupCh1Step1, this::setupCh1Step2, this::setupCh1Step3, this::setupCh1Step4);
        chapter("ch2_wiring", "gui.gtcalcboard.tutorial.chapter.ch2", Component.translatable("gui.gtcalcboard.tutorial.chapter.ch2.title"),
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch2.desc"),
                this::setupCh2Step1, this::setupCh2Step2, this::setupCh2Step3, this::setupCh2Step4);
        chapter("ch3_packaging", "gui.gtcalcboard.tutorial.chapter.ch3", Component.translatable("gui.gtcalcboard.tutorial.chapter.ch3.title"),
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch3.desc"),
                this::setupCh3Step1, this::setupCh3Step2, this::setupCh3Step3, this::setupCh3Step4);
        chapter("ch4_workspace", "gui.gtcalcboard.tutorial.chapter.ch4", Component.translatable("gui.gtcalcboard.tutorial.chapter.ch4.title"),
                Component.translatable("gui.gtcalcboard.tutorial.chapter.ch4.desc"),
                this::setupCh4Step1, page -> page.setFolderPath("Factory/Refining"), this::setupCh4Step3);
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
        return fastTrackSteps;
    }

    @SafeVarargs
    private void chapter(String id, String keyPrefix, Component title, Component description, Consumer<CoreStoragePages.Page>... setups) {
        chapterStepDefs.put(id, steps(keyPrefix, setups));
        chapters.put(id, new ClientTutorial.Chapter(id, title, description));
    }

    /** Step n uses the lang keys PREFIX.stepN_title, PREFIX.stepN_desc and PREFIX.stepN_result. */
    @SafeVarargs
    private static List<ClientTutorial.StepDef> steps(String keyPrefix, Consumer<CoreStoragePages.Page>... setups) {
        List<ClientTutorial.StepDef> steps = new ArrayList<>();
        for (int i = 0; i < setups.length; i++) {
            String key = keyPrefix + ".step" + (i + 1);
            steps.add(new ClientTutorial.StepDef(key + "_title", key + "_desc", key + "_result", setups[i]));
        }
        return List.copyOf(steps);
    }

    // --- Small builders for the practice boards ---

    private static CoreModelRecipe.Stack item(String id, String name, double amount) {
        return CoreModelRecipe.Stack.item(ResourceLocation.tryParse(id), name, amount);
    }

    private static CoreModelRecipe.Stack fluid(String id, String name, double amount) {
        return CoreModelRecipe.Stack.fluid(ResourceLocation.tryParse(id), name, amount, 1.0);
    }

    /** An LV machine at (x, y). Ports and machine count are set by the caller before it is added. */
    private static CoreModelNode machine(String name, double duration, double eut, double x, double y) {
        CoreModelNode node = CoreModelNode.create(name, duration, eut, CoreModelTypes.Voltage.LV);
        node.setPos(x, y);
        return node;
    }

    /** Empties the page and puts these machines on it. */
    private static CoreModelGraph fresh(CoreStoragePages.Page page, CoreModelNode... nodes) {
        CoreModelGraph graph = page.getGraph();
        graph.clear();
        for (CoreModelNode node : nodes) graph.addNode(node);
        return graph;
    }

    private static void wire(CoreModelGraph graph, CoreModelNode from, CoreModelNode to) {
        graph.addConnection(from.getId(), 0, to.getId(), 0);
    }

    // --- Fast track ---

    private void setupFastTrackStep2(CoreStoragePages.Page page) {
        CoreModelNode existingBoiler = page.getGraph().getNodes().stream()
                .filter(n -> !n.isReroute() && n.getOutputs().stream().anyMatch(o -> o.isFluid() && "Steam".equalsIgnoreCase(o.getDisplayName())))
                .findFirst().orElse(null);
        if (existingBoiler == null) {
            existingBoiler = ClientTutorial.newBoiler(-160, -40);
            fresh(page, existingBoiler);
        }
        ClientTutorial.getInstance().setBoilerNodeId(existingBoiler.getId());
    }

    private void setupFastTrackStep3(CoreStoragePages.Page page) {
        ClientTutorial tutorial = ClientTutorial.getInstance();
        CoreModelGraph graph = page.getGraph();
        String bId = tutorial.getBoilerNodeId();
        String tId = tutorial.getTurbineNodeId();
        if (bId != null && tId != null && graph.findNodeById(bId) != null && graph.findNodeById(tId) != null
                && ClientTutorial.connected(graph, bId, tId)) {
            return;
        }

        CoreModelNode boiler = ClientTutorial.newBoiler(-160, -40);
        CoreModelNode turbine = ClientTutorial.newTurbine(100, -40);
        wire(fresh(page, boiler, turbine), boiler, turbine);
        tutorial.setBoilerNodeId(boiler.getId());
        tutorial.setTurbineNodeId(turbine.getId());
    }

    private void setupFastTrackStep4(CoreStoragePages.Page page) {
        String tId = ClientTutorial.getInstance().getTurbineNodeId();
        CoreModelNode turbine = tId != null ? page.getGraph().findNodeById(tId) : null;
        if (turbine != null && Math.abs(turbine.getMachineCount() - 5.0) < 0.001) return;

        setupFastTrackStep3(page);
        page.getGraph().getNodes().stream().filter(n -> !n.isReroute() && n.isGenerator()).findFirst().ifPresent(t -> {
            t.setMachineCount(5.0);
            ClientTutorial.getInstance().setTurbineNodeId(t.getId());
        });
    }

    // --- Chapter 1: the solver ---

    private void setupCh1Step1(CoreStoragePages.Page page) {
        CoreModelNode smelter = machine("Iron Smelter", 20.0, 32.0, -160, -40);
        smelter.addInput(item("minecraft:iron_ore", "Iron Ore", 1.0));
        smelter.addOutput(item("minecraft:iron_ingot", "Iron Ingot", 1.0));
        smelter.setMachineCount(1.0);

        CoreModelNode bender = machine("Plate Bender", 20.0, 32.0, 120, -40);
        bender.addInput(item("minecraft:iron_ingot", "Iron Ingot", 1.0));
        bender.addOutput(item("gtceu:iron_plate", "Iron Plate", 1.0));
        bender.setMachineCount(2.0);

        wire(fresh(page, smelter, bender), smelter, bender);
    }

    private void setupCh1Step2(CoreStoragePages.Page page) {
        if (ClientTutorial.findNode(page.getGraph(), "Plate Bender") == null) setupCh1Step1(page);
        CoreModelNode bender = ClientTutorial.findNode(page.getGraph(), "Plate Bender");
        if (bender != null) bender.setBaseNode(true);
    }

    private void setupCh1Step3(CoreStoragePages.Page page) {
        CoreModelNode wiremill = machine("Wire Mill", 40.0, 30.0, -160, -40);
        wiremill.addInput(item("minecraft:copper_ingot", "Copper Ingot", 1.0));
        wiremill.addOutput(item("gtceu:copper_single_wire", "Copper Wire", 2.0));
        wiremill.setMachineCount(2.0);

        CoreModelNode assembler = machine("Cable Assembler", 40.0, 30.0, 120, -40);
        assembler.addInput(item("gtceu:copper_single_wire", "Copper Wire", 3.0));
        assembler.addOutput(item("gtceu:copper_single_cable", "Copper Cable", 1.0));
        assembler.setMachineCount(1.0);
        assembler.setBaseNode(true);

        wire(fresh(page, wiremill, assembler), wiremill, assembler);
    }

    private void setupCh1Step4(CoreStoragePages.Page page) {
        CoreModelNode feed = machine("Acid Supply Tank", 20.0, 30.0, -240, 40);
        feed.addOutput(fluid("gtceu:sulfuric_acid", "Sulfuric Acid", 10.0));
        feed.setMachineCount(1.0);

        CoreModelNode bath = machine("Chemical Bath", 20.0, 30.0, -20, -70);
        bath.addInput(fluid("gtceu:sulfuric_acid", "Sulfuric Acid", 100.0));
        bath.addInput(item("minecraft:raw_iron", "Raw Iron", 1.0));
        bath.addOutput(fluid("gtceu:iron_slurry", "Iron Slurry", 100.0));
        bath.addOutput(item("gtceu:purified_iron_ore", "Purified Iron", 1.0));
        bath.setMachineCount(1.0);

        CoreModelNode centrifuge = machine("Acid Centrifuge", 20.0, 30.0, 160, 40);
        centrifuge.addInput(fluid("gtceu:iron_slurry", "Iron Slurry", 100.0));
        centrifuge.addOutput(fluid("gtceu:sulfuric_acid", "Sulfuric Acid", 80.0));
        centrifuge.addOutput(item("gtceu:iron_dust", "Iron Dust", 1.0));
        centrifuge.setMachineCount(1.0);

        // The tank is left unwired: the user wires it into the loop.
        CoreModelGraph graph = fresh(page, feed, bath, centrifuge);
        wire(graph, bath, centrifuge);
        wire(graph, centrifuge, bath);
    }

    // --- Chapter 2: wiring ---

    private void setupCh2Step1(CoreStoragePages.Page page) {
        CoreModelNode pump = machine("Primary Pump", 20.0, 16.0, -240, -40);
        pump.addOutput(fluid("gtceu:water", "Water", 1000.0));
        CoreModelNode consumer = machine("Main Consumer", 20.0, 16.0, 200, -40);
        consumer.addInput(fluid("gtceu:water", "Water", 1000.0));
        wire(fresh(page, pump, consumer), pump, consumer);
    }

    private void setupCh2Step2(CoreStoragePages.Page page) {
        CoreModelNode pump = machine("Primary Pump", 20.0, 16.0, -200, -40);
        pump.addOutput(fluid("gtceu:water", "Water", 1000.0));
        CoreModelNode junction = CoreModelNode.createReroute(0, -40);
        junction.bindRerouteIngredient(fluid("gtceu:water", "Water", 1000.0));
        CoreModelNode lineA = machine("Line A (Priority)", 20.0, 16.0, 200, -90);
        lineA.addInput(fluid("gtceu:water", "Water", 600.0));
        CoreModelNode lineB = machine("Line B (Surplus)", 20.0, 16.0, 200, 30);
        lineB.addInput(fluid("gtceu:water", "Water", 600.0));

        CoreModelGraph graph = fresh(page, pump, junction, lineA, lineB);
        wire(graph, pump, junction);
        wire(graph, junction, lineA);
        wire(graph, junction, lineB);
    }

    private void setupCh2Step3(CoreStoragePages.Page page) {
        CoreModelNode separator = machine("Air Separator", 20.0, 30.0, -160, -40);
        separator.addInput(fluid("gtceu:air", "Air", 200.0));
        separator.addOutput(fluid("gtceu:nitrogen", "Nitrogen", 150.0));
        separator.addOutput(fluid("gtceu:oxygen", "Oxygen", 50.0));
        CoreModelNode consumer = machine("Nitrogen Consumer", 20.0, 30.0, 140, -40);
        consumer.addInput(fluid("gtceu:nitrogen", "Nitrogen", 150.0));
        wire(fresh(page, separator, consumer), separator, consumer);
    }

    private void setupCh2Step4(CoreStoragePages.Page page) {
        CoreModelNode extruder = machine("Plate Extruder", 20.0, 30.0, 0, -40);
        CoreModelRecipe.Stack ingot = item("minecraft:iron_ingot", "Iron Ingot", 1.0);
        ingot.addAlternative(ResourceLocation.tryParse("gtceu:aluminium_ingot"));
        ingot.addAlternative(ResourceLocation.tryParse("minecraft:copper_ingot"));
        extruder.addInput(ingot);
        extruder.addOutput(item("gtceu:iron_plate", "Plate", 1.0));
        fresh(page, extruder);
    }

    // --- Chapter 3: packaging ---

    private void setupCh3Step1(CoreStoragePages.Page page) {
        ResourceLocation icon = ResourceLocation.tryParse("gtceu:lv_cutter");
        CoreModelNode[] cutters = new CoreModelNode[3];
        double[] counts = {0.15, 0.20, 0.10};
        for (int i = 0; i < 3; i++) {
            cutters[i] = CoreModelNode.create(icon, "Cutter " + (i + 1), 20.0, 30.0, CoreModelTypes.Voltage.LV);
            cutters[i].setMachineCount(counts[i]);
            cutters[i].setPos(-240 + i * 240, -40);
        }
        fresh(page, cutters);
    }

    private void setupCh3Step2(CoreStoragePages.Page page) {
        if (!page.getGraph().getFrames().isEmpty()) return;
        CoreModelNode a = machine("Module Step A", 20.0, 30.0, -120, -40);
        CoreModelNode b = machine("Module Step B", 20.0, 30.0, 120, -40);
        fresh(page, a, b).addFrame(CoreModelBox.createFromNodes("Factory Block", List.of(a, b), CoreModelBox.COLOR_BLUE));
    }

    private void setupCh3Step3(CoreStoragePages.Page page) {
        page.getGraph().clear();
        CoreStoragePages.Page subPage = CoreStorage.getInstance().getPages().stream()
                .filter(p -> p.isModuleSubPage() && page.getId().equals(p.getParentPageId()))
                .findFirst().orElse(null);
        if (subPage == null) {
            subPage = CoreStorage.getInstance().addPage("Sub Module Page");
            subPage.setPageType(CoreStorage.PageType.MODULE);
            subPage.setParentPageId(page.getId());
        } else {
            subPage.getGraph().clear();
        }
        subPage.getGraph().addNode(machine("Sub Inner A", 20.0, 30.0, -100, -30));
        subPage.getGraph().addNode(machine("Sub Inner B", 20.0, 30.0, 100, -30));

        CoreModelNode moduleNode = machine("Compound Module Card", 20.0, 30.0, 0, 0);
        moduleNode.setModule(true);
        moduleNode.setSubPageId(subPage.getId());
        moduleNode.setCardWidth(230);
        subPage.setParentModuleNodeId(moduleNode.getId());
        page.getGraph().addNode(moduleNode);
    }

    private void setupCh3Step4(CoreStoragePages.Page page) {
        CoreModelNode furnace = CoreModelNode.create(ResourceLocation.tryParse("gtceu:electric_blast_furnace"), "Electric Blast Furnace", 200.0, 120.0, CoreModelTypes.Voltage.LV);
        furnace.setMultiblock(true);
        furnace.setMachineCount(1.0);
        furnace.setPos(0, -40);
        fresh(page, furnace);
    }

    // --- Chapter 4: workspace ---

    private void setupCh4Step1(CoreStoragePages.Page page) {
        page.getGraph().clear();
        page.setDefaultVoltageTier(CoreModelTypes.Voltage.LV);
        page.getGraph().addNode(machine("LV Wiremill", 20.0, 30.0, 0, -40));
    }

    private void setupCh4Step3(CoreStoragePages.Page page) {
        CoreModelNode gen = machine("Page A Generator", 20.0, 100.0, 0, -40);
        gen.addOutput(fluid("gtceu:steam", "Steam", 500.0));
        fresh(page, gen);
    }
}
