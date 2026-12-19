package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class RecipeNodeCompositionTest {

    @Test
    public void testDefaultMachineNodeRole() {
        ApiModelNode node = ApiModelNode.create("Test Macerator", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        Assertions.assertTrue(node.isMachine());
        Assertions.assertFalse(node.isJunction());
        Assertions.assertFalse(node.isModule());
        Assertions.assertFalse(node.isBoundaryPin());

        Assertions.assertNotNull(node.asMachine());
        Assertions.assertEquals(ApiModelRoles.Type.MACHINE, node.getRole().getRoleType());
        Assertions.assertThrows(IllegalStateException.class, node::asJunction);
        Assertions.assertThrows(IllegalStateException.class, node::asModule);
        Assertions.assertThrows(IllegalStateException.class, node::asBoundaryPin);
    }

    @Test
    public void testJunctionNodeRole() {
        ApiModelNode node = ApiModelNode.createReroute(15.0, 25.0);
        Assertions.assertTrue(node.isJunction());
        Assertions.assertTrue(node.isReroute());
        Assertions.assertFalse(node.isMachine());
        Assertions.assertEquals(32, node.getCardWidth());
        Assertions.assertEquals(32, node.getCardHeight());

        ApiModelRoles.Junction junctionRole = node.asJunction();
        Assertions.assertNotNull(junctionRole);
        Assertions.assertEquals(ApiModelRoles.Type.JUNCTION, junctionRole.getRoleType());

        junctionRole.setSupplyMode(ApiModelTypes.Supply.FIXED_RATE);
        junctionRole.setExternalSupplyRate(45.0);
        Assertions.assertTrue(node.isExternalSupply());
        Assertions.assertEquals(45.0, node.getExternalSupplyRate(), 0.001);

        junctionRole.setBuffer(true);
        junctionRole.setBufferSize(200.0);
        junctionRole.setSplitMode(ApiModelTypes.SplitMode.EQUAL);
        Assertions.assertTrue(node.isJunctionBuffer());
        Assertions.assertEquals(200.0, node.getJunctionBufferSize(), 0.001);
        Assertions.assertEquals(ApiModelTypes.SplitMode.EQUAL, node.getJunctionSplitMode());
    }

    @Test
    public void testSubPageModuleNodeRole() {
        ApiModelNode node = new ApiModelNode("mod-1", "Composite Module", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        node.setRole(new ApiModelRoles.SubPage("page-abc"));

        Assertions.assertTrue(node.isModule());
        Assertions.assertFalse(node.isMachine());

        ApiModelRoles.SubPage moduleRole = node.asModule();
        Assertions.assertNotNull(moduleRole);
        Assertions.assertEquals("page-abc", moduleRole.getSubPageId());
        Assertions.assertEquals("page-abc", node.getSubPageId());

        moduleRole.setContainedMachineCount(7);
        Assertions.assertEquals(7, node.getContainedMachineCount());

        moduleRole.setScaleMultiplier(2.5);
        Assertions.assertEquals(2.5, moduleRole.getScaleMultiplier(), 0.001);
    }

    @Test
    public void testBoundaryPinNodeRole() {
        ApiModelRecipe.Stack ing = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 4, 1.0);
        ApiModelPorts.ModuleInput inPin = new ApiModelPorts.ModuleInput("pin-in", "Input A", ing);
        Assertions.assertTrue(inPin.isBoundaryPin());
        Assertions.assertEquals(ApiModelPorts.BoundaryPin.PinDirection.INPUT, inPin.getDirection());
        Assertions.assertEquals(32, inPin.getCardWidth());
        Assertions.assertEquals(32, inPin.getCardHeight());
        Assertions.assertEquals("Input A", inPin.getPinLabel());

        ApiModelPorts.ModuleOutput outPin = new ApiModelPorts.ModuleOutput("pin-out", "Output B", ing);
        Assertions.assertTrue(outPin.isBoundaryPin());
        Assertions.assertEquals(ApiModelPorts.BoundaryPin.PinDirection.OUTPUT, outPin.getDirection());
        Assertions.assertEquals("Output B", outPin.getPinLabel());
    }

    @Test
    public void testRoleSwitchingAndLifecycle() {
        ApiModelNode node = ApiModelNode.create("Polymerizer", 50.0, 128.0, ApiModelTypes.Voltage.MV);
        Assertions.assertTrue(node.isMachine());
        Assertions.assertTrue(node.getRole(ApiModelRoles.Machine.class).isPresent());

        node.setReroute(true);
        Assertions.assertTrue(node.isJunction());
        Assertions.assertTrue(node.getRole(ApiModelRoles.Junction.class).isPresent());
        Assertions.assertFalse(node.getRole(ApiModelRoles.Machine.class).isPresent());

        node.setReroute(false);
        Assertions.assertTrue(node.isMachine());
        Assertions.assertTrue(node.getRole(ApiModelRoles.Machine.class).isPresent());
    }

    @Test
    public void testLegacyV20BlueprintLoading() {
        CompoundTag legacyTag = new CompoundTag();
        legacyTag.putString("id", "legacy-m1");
        legacyTag.putString("name", "Legacy EBF");
        legacyTag.putDouble("baseDuration", 200.0);
        legacyTag.putDouble("baseEUt", 120.0);
        legacyTag.putString("recipeTier", "MV");
        legacyTag.putString("targetTier", "HV");
        legacyTag.putDouble("machineCount", 3.5);
        legacyTag.putInt("parallel", 4);

        ApiModelNode loaded = ApiStorageNodes.deserialize(legacyTag);
        Assertions.assertNotNull(loaded);
        Assertions.assertTrue(loaded.isMachine());
        Assertions.assertEquals(ApiModelRoles.Type.MACHINE, loaded.getRole().getRoleType());
        Assertions.assertEquals("Legacy EBF", loaded.getName());
        Assertions.assertEquals(3.5, loaded.getMachineCount(), 0.001);
        Assertions.assertEquals(4, loaded.getParallel());
        Assertions.assertEquals(ApiModelTypes.Voltage.HV, loaded.getTargetTier());
    }

    @Test
    public void testLegacyRerouteNbtLoading() {
        CompoundTag legacyReroute = new CompoundTag();
        legacyReroute.putString("id", "legacy-r1");
        legacyReroute.putString("name", "Legacy Reroute");
        legacyReroute.putBoolean("isReroute", true);
        legacyReroute.putString("supplyMode", "FIXED_RATE");
        legacyReroute.putDouble("externalSupplyRate", 75.0);

        ApiModelNode loaded = ApiStorageNodes.deserialize(legacyReroute);
        Assertions.assertNotNull(loaded);
        Assertions.assertTrue(loaded.isJunction());
        Assertions.assertTrue(loaded.isReroute());
        Assertions.assertEquals(ApiModelRoles.Type.JUNCTION, loaded.getRole().getRoleType());
        Assertions.assertEquals(ApiModelTypes.Supply.FIXED_RATE, loaded.getSupplyMode());
        Assertions.assertEquals(75.0, loaded.getExternalSupplyRate(), 0.001);
    }

    @Test
    public void testLegacyModuleNbtLoading() {
        CompoundTag legacyModule = new CompoundTag();
        legacyModule.putString("id", "legacy-mod1");
        legacyModule.putString("name", "Legacy SubPage");
        legacyModule.putBoolean("isModule", true);
        legacyModule.putString("subPageId", "subpage-xyz");
        legacyModule.putInt("containedMachineCount", 12);

        ApiModelNode loaded = ApiStorageNodes.deserialize(legacyModule);
        Assertions.assertNotNull(loaded);
        Assertions.assertTrue(loaded.isModule());
        Assertions.assertEquals(ApiModelRoles.Type.MODULE, loaded.getRole().getRoleType());
        Assertions.assertEquals("subpage-xyz", loaded.getSubPageId());
        Assertions.assertEquals(12, loaded.getContainedMachineCount());
    }

    @Test
    public void testLegacyBoundaryPinNbtLoading() {
        CompoundTag legacyPin = new CompoundTag();
        legacyPin.putString("id", "legacy-pin1");
        legacyPin.putString("pinType", "OUTPUT");
        legacyPin.putString("pinLabel", "Exhaust Port");
        legacyPin.putInt("targetPortIndex", 3);

        ApiModelNode loaded = ApiStorageNodes.deserialize(legacyPin);
        Assertions.assertNotNull(loaded);
        Assertions.assertTrue(loaded.isBoundaryPin());
        Assertions.assertEquals(ApiModelRoles.Type.BOUNDARY_PIN, loaded.getRole().getRoleType());
        Assertions.assertEquals("Exhaust Port", loaded.getName());
        ApiModelPorts.BoundaryPin pinNode = (ApiModelPorts.BoundaryPin) loaded;
        Assertions.assertEquals(ApiModelPorts.BoundaryPin.PinDirection.OUTPUT, pinNode.getDirection());
        Assertions.assertEquals(3, pinNode.getTargetPortIndex());
    }

    @Test
    public void testDualWriteNbtRoundtrip() {
        ApiModelNode machine = ApiModelNode.create("Dual Machine", 80.0, 64.0, ApiModelTypes.Voltage.MV);
        machine.setMachineCount(2.0);
        machine.setParallel(8);

        CompoundTag machineTag = ApiStorageNodes.serialize(machine);
        Assertions.assertTrue(machineTag.contains("roleType"));
        Assertions.assertEquals("MACHINE", machineTag.getString("roleType"));
        Assertions.assertTrue(machineTag.contains("roleData"));
        Assertions.assertTrue(machineTag.contains("machineCount"));
        Assertions.assertEquals(2.0, machineTag.getDouble("machineCount"), 0.001);

        ApiModelNode roundtripMachine = ApiStorageNodes.deserialize(machineTag);
        Assertions.assertNotNull(roundtripMachine);
        Assertions.assertTrue(roundtripMachine.isMachine());
        Assertions.assertEquals(2.0, roundtripMachine.getMachineCount(), 0.001);
        Assertions.assertEquals(8, roundtripMachine.getParallel());

        ApiModelNode junction = ApiModelNode.createReroute(100.0, 200.0);
        junction.setSupplyMode(ApiModelTypes.Supply.FIXED_DRAIN);
        junction.setExternalDrainRate(12.5);

        CompoundTag junctionTag = ApiStorageNodes.serialize(junction);
        Assertions.assertTrue(junctionTag.contains("roleType"));
        Assertions.assertEquals("JUNCTION", junctionTag.getString("roleType"));
        Assertions.assertTrue(junctionTag.getBoolean("isReroute"));
        Assertions.assertEquals(12.5, junctionTag.getDouble("externalDrainRate"), 0.001);

        ApiModelNode roundtripJunction = ApiStorageNodes.deserialize(junctionTag);
        Assertions.assertNotNull(roundtripJunction);
        Assertions.assertTrue(roundtripJunction.isJunction());
        Assertions.assertEquals(ApiModelTypes.Supply.FIXED_DRAIN, roundtripJunction.getSupplyMode());
        Assertions.assertEquals(12.5, roundtripJunction.getExternalDrainRate(), 0.001);
    }

    @Test
    public void testNodeCalculationSnapshotImmutability() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode machine = ApiModelNode.create("Calc Machine", 100.0, 32.0, ApiModelTypes.Voltage.LV);
        machine.setMachineCount(1.0);
        machine.setParallel(1);
        graph.addNode(machine);

        ApiModelGraph.Snapshot initialSnapshot = graph.captureSnapshot();
        Assertions.assertNotNull(initialSnapshot);
        ApiModelRoles.CalcSnapshot initialNodeSnap = initialSnapshot.getNodeSnapshot(machine.getId());
        Assertions.assertNotNull(initialNodeSnap);
        Assertions.assertEquals(ApiModelRoles.Type.MACHINE, initialNodeSnap.roleType());
        double originalNominalCps = initialNodeSnap.nominalCyclesPerSecond();

        machine.setMachineCount(10.0);
        machine.markOverclockDirty();

        Assertions.assertEquals(originalNominalCps, initialNodeSnap.nominalCyclesPerSecond(), 0.0001);
        Assertions.assertEquals(originalNominalCps, graph.getSnapshot().getNodeSnapshot(machine.getId()).nominalCyclesPerSecond(), 0.0001);

        ApiModelGraph.Snapshot newSnapshot = graph.captureSnapshot();
        Assertions.assertNotEquals(originalNominalCps, newSnapshot.getNodeSnapshot(machine.getId()).nominalCyclesPerSecond(), 0.0001);
    }

    @Test
    public void testModuleSubGraphDualWriteRoundtrip() {
        ApiModelNode moduleNode = new ApiModelNode("mod-sub", "Composite Sub", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        ApiModelRoles.SubPage role = new ApiModelRoles.SubPage("subpage-1");
        ApiModelGraph sub = new ApiModelGraph();
        ApiModelNode innerMachine = ApiModelNode.create("Inner Machine", 40.0, 30.0, ApiModelTypes.Voltage.LV);
        sub.addNode(innerMachine);
        role.setSubGraph(sub);
        moduleNode.setRole(role);

        CompoundTag tag = ApiStorageNodes.serialize(moduleNode);
        Assertions.assertTrue(tag.contains("roleData"));
        Assertions.assertTrue(tag.contains("subGraph"));
        Assertions.assertTrue(tag.getCompound("roleData").contains("subGraph"));

        ApiModelNode loaded = ApiStorageNodes.deserialize(tag);
        Assertions.assertNotNull(loaded);
        Assertions.assertTrue(loaded.isModule());
        Assertions.assertNotNull(loaded.getSubGraph());
        Assertions.assertEquals(1, loaded.getSubGraph().getNodes().size());
        Assertions.assertEquals("Inner Machine", loaded.getSubGraph().getNodes().get(0).getName());
    }

    @Test
    public void testTwoStageLinearFlowSolverWithModuleNode() {
        ApiModelGraph graph = new ApiModelGraph();

        ApiModelNode module = new ApiModelNode("mod-prod", "Module Producer", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        ApiModelRoles.SubPage role = new ApiModelRoles.SubPage("subpage-2");
        module.setRole(role);
        ApiModelRecipe.Stack copper = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper", 4.0, 1.0);
        module.addOutput(copper);
        module.setMachineCount(1.0);
        graph.addNode(module);

        ApiModelNode consumer = ApiModelNode.create("Wiremill", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        consumer.addInput(ApiModelRecipe.Stack.item(copper.getId(), copper.getDisplayName(), 2.0, 1.0));
        consumer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_wire"), "Copper Wire", 4.0, 1.0));
        consumer.setMachineCount(4.0);
        graph.addNode(consumer);

        graph.addConnection(module.getId(), 0, consumer.getId(), 0);

        ApiSolverLinear.TwoStage.SolveResult result = ApiSolverLinear.TwoStage.solve(graph, consumer, true);
        Assertions.assertTrue(result.successful());
        Assertions.assertEquals(2.0, result.machineCounts().get(module.getId()), 1e-4);
        Assertions.assertEquals(4.0, result.machineCounts().get(consumer.getId()), 1e-4);
    }

    @Test
    public void testModuleOverclockResultCps() {
        ApiModelNode module = new ApiModelNode("mod-dur", "Module Duration", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        ApiModelRoles.SubPage role = new ApiModelRoles.SubPage("page-dur");
        role.setBaseDurationTicks(100.0);
        module.setRole(role);

        Assertions.assertEquals(0.2, module.getOverclockResult().getCyclesPerSecond(), 1e-4);
    }

    @Test
    public void testCanonicalRecipeNodeBoundaryPinHandling() {
        ApiModelNode pinNode = new ApiModelNode("pin-canonical", "Pin Output", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        ApiModelRoles.BoundaryPin role = new ApiModelRoles.BoundaryPin(ApiModelPorts.BoundaryPin.PinDirection.OUTPUT, "Out Slot", 0, ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 1.0, 1.0));
        pinNode.setRole(role);

        ApiModelGraph subGraph = new ApiModelGraph();
        subGraph.addNode(pinNode);

        ApiModelNode parentModule = new ApiModelNode("parent-mod", "Parent Mod", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        ApiModelRoles.SubPage modRole = new ApiModelRoles.SubPage("subpage-pin");
        modRole.setSubGraph(subGraph);
        parentModule.setRole(modRole);

        ApiSolverModules.syncModulePortsFromSubGraph(parentModule, subGraph);
        Assertions.assertEquals(1, parentModule.getOutputs().size());
        Assertions.assertEquals(1, modRole.getOutputPinNodeIds().size());
        Assertions.assertEquals("pin-canonical", modRole.getOutputPinNodeIds().get(0));
    }

    @Test
    public void testBoundaryPinNamePreservedOnDeserialization() {
        CompoundTag pinTag = new CompoundTag();
        pinTag.putString("id", "pin-named");
        pinTag.putString("name", "Custom Named Pin");
        pinTag.putString("pinType", "INPUT");
        pinTag.putInt("targetPortIndex", 1);

        ApiModelNode loaded = ApiStorageNodes.deserialize(pinTag);
        Assertions.assertNotNull(loaded);
        Assertions.assertTrue(loaded.isBoundaryPin());
        Assertions.assertEquals("Custom Named Pin", loaded.getName());
    }

    @Test
    public void testRoleTransitionResetsCardDimensions() {
        ApiModelNode node = ApiModelNode.createReroute(10.0, 20.0);
        Assertions.assertEquals(32, node.getCardWidth());
        Assertions.assertEquals(32, node.getCardHeight());

        node.setRole(new ApiModelRoles.Machine());
        Assertions.assertEquals(245, node.getCardWidth());
        Assertions.assertEquals(0, node.getCardHeight());

        node.setRole(new ApiModelRoles.Junction());
        Assertions.assertEquals(32, node.getCardWidth());
        Assertions.assertEquals(32, node.getCardHeight());
    }

    @Test
    public void testSubGraphSnapshotCapturedInAggregator() {
        ApiModelGraph root = new ApiModelGraph();
        ApiModelGraph sub = new ApiModelGraph();

        ApiModelNode innerMachine = ApiModelNode.create("Inner Machine", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        innerMachine.setMachineCount(1.0);
        sub.addNode(innerMachine);

        ApiModelNode module = new ApiModelNode("mod-agg", "Module Agg", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        ApiModelRoles.SubPage modRole = new ApiModelRoles.SubPage("sub-agg");
        modRole.setSubGraph(sub);
        module.setRole(modRole);
        root.addNode(module);

        ApiSolverSummary.computeSummary(root);

        Assertions.assertNotNull(root.getSnapshot());
        Assertions.assertNotNull(sub.getSnapshot());
        Assertions.assertNotNull(sub.getSnapshot().getNodeSnapshot(innerMachine.getId()));
    }

    @Test
    public void testSubPageModuleNodeRoleSnapshotDetails() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode module = new ApiModelNode("mod-snap", "Module Snapshot", 20.0, 0.0, ApiModelTypes.Voltage.LV);
        ApiModelRoles.SubPage modRole = new ApiModelRoles.SubPage("sub-snap");
        modRole.setBaseEUt(64.0);
        modRole.setBaseDurationTicks(40.0);
        modRole.setScaleMultiplier(2.0);
        module.setRole(modRole);
        module.setEfficiency(0.5);
        module.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron", 2.0, 1.0));
        module.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_plate"), "Plate", 1.0, 1.0));
        graph.addNode(module);

        ApiModelRoles.CalcSnapshot snap = modRole.captureSnapshot(graph);
        Assertions.assertNotNull(snap);
        Assertions.assertEquals(ApiModelRoles.Type.MODULE, snap.roleType());
        Assertions.assertTrue(snap.isStarved());
        Assertions.assertEquals(1.0, snap.nominalCyclesPerSecond(), 1e-4);
        Assertions.assertEquals(0.5, snap.effectiveCyclesPerSecond(), 1e-4);
        Assertions.assertEquals(64.0, snap.singleMachinePower(), 1e-4);
        Assertions.assertEquals(128.0, snap.totalPower(), 1e-4);
        Assertions.assertEquals(64.0, snap.effectiveTotalPower(), 1e-4);
        Assertions.assertEquals(1.0, snap.effectiveInputChances().get(0), 1e-4);
        Assertions.assertEquals(1.0, snap.effectiveOutputChances().get(0), 1e-4);
    }
}
