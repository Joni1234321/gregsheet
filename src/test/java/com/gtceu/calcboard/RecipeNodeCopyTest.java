package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Set;

public class RecipeNodeCopyTest {

    @Test
    public void testMachineNodeCopyEquivalenceAndIndependence() {
        ApiModelNode original = ApiModelNode.create("High Voltage EBF", 120.0, 480.0, ApiModelTypes.Voltage.HV);
        original.setName("Custom EBF #1");
        original.setHasCustomName(true);
        original.setPos(100.5, 250.0);
        original.setFlipped(true);
        original.setOverclockMode(ApiModelTypes.Overclock.PERFECT);
        original.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        original.setMachineCount(4.5);
        original.setParallel(16);
        original.setBaseNode(true);
        original.setEfficiency(0.95);

        ApiModelRecipe.Stack inputOre = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ore"), "Iron Ore", 2.0);
        original.addInput(inputOre);
        ApiModelRecipe.Stack outputIngot = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 2.0);
        original.addOutput(outputIngot);

        ApiModelProps.Key<Double> testProp = ApiModelProps.TARGET_BATCH_AMOUNT;
        original.getProperties().set(testProp, 99.0);
        original.getPortVisibility().hideInputPort(0, 1);

        ApiModelNode copy = original.copy();

        Assertions.assertNotEquals(original.getId(), copy.getId());
        assertMachineNodePropertiesMatch(original, copy);

        mutateCopyAndVerifyIsolation(original, copy, testProp);
    }

    private void assertMachineNodePropertiesMatch(ApiModelNode original, ApiModelNode copy) {
        Assertions.assertEquals(original.getName(), copy.getName());
        Assertions.assertEquals(original.hasCustomName(), copy.hasCustomName());
        Assertions.assertEquals(original.getPosX(), copy.getPosX(), 0.001);
        Assertions.assertEquals(original.getPosY(), copy.getPosY(), 0.001);
        Assertions.assertEquals(original.isFlipped(), copy.isFlipped());
        Assertions.assertEquals(original.isBaseNode(), copy.isBaseNode());
        Assertions.assertEquals(original.getOverclockMode(), copy.getOverclockMode());
        Assertions.assertEquals(original.getEnergyType(), copy.getEnergyType());
        Assertions.assertEquals(original.getMachineCount(), copy.getMachineCount(), 0.001);
        Assertions.assertEquals(original.getParallel(), copy.getParallel());
        Assertions.assertEquals(original.getEfficiency(), copy.getEfficiency(), 0.001);
        Assertions.assertEquals(1, copy.getInputs().size());
        Assertions.assertEquals(1, copy.getOutputs().size());
        Assertions.assertTrue(copy.getPortVisibility().isInputPortHidden(0));
    }

    private void mutateCopyAndVerifyIsolation(ApiModelNode original, ApiModelNode copy, ApiModelProps.Key<Double> prop) {
        copy.setMachineCount(99.0);
        copy.getInputs().get(0).setChance(0.5);
        copy.getProperties().set(prop, 12345.0);
        copy.getPortVisibility().unhideInputPort(0);

        Assertions.assertEquals(4.5, original.getMachineCount(), 0.001);
        Assertions.assertEquals(1.0, original.getInputs().get(0).getChance(), 0.001);
        Assertions.assertEquals(99.0, original.getProperties().get(prop), 0.001);
        Assertions.assertTrue(original.getPortVisibility().isInputPortHidden(0));
    }

    @Test
    public void testJunctionNodeCopyEquivalenceAndIndependence() {
        ApiModelNode original = ApiModelNode.createReroute(50.0, 75.0);
        ApiModelRoles.Junction role = original.asJunction();
        role.setSupplyMode(ApiModelTypes.Supply.FIXED_RATE);
        role.setExternalSupplyRate(120.0);
        role.setExternalDrainRate(45.0);
        role.setBuffer(true);
        role.setBufferSize(500.0);
        role.setSplitMode(ApiModelTypes.SplitMode.EQUAL);

        ApiModelRecipe.Stack stack = ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0);
        role.setBoundIngredient(stack);

        ApiModelNode copy = original.copy();

        Assertions.assertTrue(copy.isJunction());
        Assertions.assertNotEquals(original.getId(), copy.getId());
        ApiModelRoles.Junction copyRole = copy.asJunction();
        Assertions.assertEquals(ApiModelTypes.Supply.FIXED_RATE, copyRole.getSupplyMode());
        Assertions.assertEquals(120.0, copyRole.getExternalSupplyRate(), 0.001);
        Assertions.assertEquals(45.0, copyRole.getExternalDrainRate(), 0.001);
        Assertions.assertTrue(copyRole.isBuffer());
        Assertions.assertEquals(500.0, copyRole.getBufferSize(), 0.001);
        Assertions.assertEquals(ApiModelTypes.SplitMode.EQUAL, copyRole.getSplitMode());
        Assertions.assertNotNull(copyRole.getBoundIngredient());
        Assertions.assertEquals("Water", copyRole.getBoundIngredient().getDisplayName());

        copyRole.setExternalSupplyRate(999.0);
        copyRole.getBoundIngredient().setChance(0.2);
        Assertions.assertEquals(120.0, role.getExternalSupplyRate(), 0.001);
        Assertions.assertEquals(1.0, role.getBoundIngredient().getChance(), 0.001);
    }

    @Test
    public void testBoundaryPinNodeCopyEquivalenceAndIndependence() {
        ApiModelRecipe.Stack ing = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold", 4.0);
        ApiModelPorts.ModuleInput original = new ApiModelPorts.ModuleInput("pin-1", "Input Pin", ing);
        original.setTargetPortIndex(2);

        ApiModelNode copy = original.copy();

        Assertions.assertTrue(copy.isBoundaryPin());
        ApiModelPorts.BoundaryPin pinCopy = (ApiModelPorts.BoundaryPin) copy;
        Assertions.assertEquals(ApiModelPorts.BoundaryPin.PinDirection.INPUT, pinCopy.getDirection());
        Assertions.assertEquals("Input Pin", pinCopy.getPinLabel());
        Assertions.assertEquals(2, pinCopy.getTargetPortIndex());

        pinCopy.setPinLabel("Modified Pin");
        Assertions.assertEquals("Input Pin", original.getPinLabel());
    }

    @Test
    public void testSubPageModuleNodeCopyWithCircularSubgraph() {
        ApiModelNode moduleA = new ApiModelNode("mod-a", "Module A", 0.0, 0.0, ApiModelTypes.Voltage.LV);
        ApiModelRoles.SubPage roleA = new ApiModelRoles.SubPage("page-a");
        moduleA.setRole(roleA);

        ApiModelNode moduleB = new ApiModelNode("mod-b", "Module B", 0.0, 0.0, ApiModelTypes.Voltage.LV);
        ApiModelRoles.SubPage roleB = new ApiModelRoles.SubPage("page-b");
        moduleB.setRole(roleB);

        ApiModelGraph graphA = new ApiModelGraph();
        graphA.addNode(moduleB);

        ApiModelGraph graphB = new ApiModelGraph();
        graphB.addNode(moduleA);

        roleA.setSubGraph(graphA);
        roleB.setSubGraph(graphB);

        ApiModelNode copiedA = Assertions.assertDoesNotThrow(() -> moduleA.copy());
        Assertions.assertNotNull(copiedA);
        Assertions.assertTrue(copiedA.isModule());
        Assertions.assertEquals("page-a", copiedA.asModule().getSubPageId());
        Assertions.assertNotNull(copiedA.asModule().getSubGraph());
    }

    @Test
    public void testNbtSerializationParityWithOriginal() {
        ApiModelNode original = ApiModelNode.create("Chemical Reactor", 60.0, 120.0, ApiModelTypes.Voltage.MV);
        original.setName("Reactor Alfa");
        original.setMachineCount(2.5);
        original.setParallel(4);
        original.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:hydrogen"), "Hydrogen", 2000.0));
        original.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:water"), "Water", 1000.0));

        ApiModelNode cloned = new ApiModelNode(original, original.getId());
        CompoundTag originalTag = original.serializeNBT();
        CompoundTag clonedTag = cloned.serializeNBT();

        Assertions.assertEquals(originalTag, clonedTag);
    }

    @Test
    public void testJunctionNodeCustomNamePreservedOnCopy() {
        ApiModelNode original = ApiModelNode.createReroute(50.0, 75.0);
        original.asJunction().setBoundIngredient(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("minecraft:water"), "Water", 1000.0));
        original.setName("Custom Buffer Water");
        original.setHasCustomName(true);

        ApiModelNode copy = original.copy();

        Assertions.assertEquals("Custom Buffer Water", copy.getName());
        Assertions.assertTrue(copy.hasCustomName());
    }

    @Test
    public void testMachineNodeAddonsDeepCopyAndMutationIsolation() {
        ApiModelNode original = ApiModelNode.create("Pyrolyse Oven", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        ApiCatalogAddon coil = new ApiCatalogAddon("cupronickel_coil", "Cupronickel Coil", ApiCatalogAddon.Category.COIL, "Coil", null);
        coil.setCoilTemperature(1800);
        original.addAddon(coil);

        ApiModelNode copy = original.copy();

        Assertions.assertEquals(1, copy.getAddons().size());
        ApiCatalogAddon copiedAddon = copy.getAddons().get(0);
        Assertions.assertEquals(1800, copiedAddon.getCoilTemperature());

        copiedAddon.setCoilTemperature(2700);
        Assertions.assertEquals(1800, original.getAddons().get(0).getCoilTemperature());
    }

    @Test
    public void testNodeClipboardPreservesBoundaryPinNodePolymorphism() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelRecipe.Stack inStack = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 2.0);
        ApiModelPorts.ModuleInput inputPin = new ApiModelPorts.ModuleInput("in-pin", "Input Port 1", inStack);
        ApiModelRecipe.Stack outStack = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:gold_ingot"), "Gold Ingot", 1.0);
        ApiModelPorts.ModuleOutput outputPin = new ApiModelPorts.ModuleOutput("out-pin", "Output Port 1", outStack);

        graph.addNode(inputPin);
        graph.addNode(outputPin);

        ApiStorageNodes.Clipboard.getInstance().copy(graph, Set.of(inputPin.getId(), outputPin.getId()));
        ApiModelGraph destGraph = new ApiModelGraph();
        ApiStorageNodes.Clipboard.PasteResult result = ApiStorageNodes.Clipboard.getInstance().paste(destGraph, 300.0, 300.0);

        Assertions.assertEquals(2, result.nodes().size());
        for (ApiModelNode pasted : result.nodes()) {
            Assertions.assertTrue(pasted instanceof ApiModelPorts.BoundaryPin);
            ApiModelPorts.BoundaryPin pin = (ApiModelPorts.BoundaryPin) pasted;
            Assertions.assertTrue(pin.getDirection() == ApiModelPorts.BoundaryPin.PinDirection.INPUT
                    || pin.getDirection() == ApiModelPorts.BoundaryPin.PinDirection.OUTPUT);
        }
    }

    @Test
    public void testFlowGraphDeepCopyAndMutationIsolation() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode n1 = ApiModelNode.create("Macerator", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        ApiModelNode n2 = ApiModelNode.create("Centrifuge", 40.0, 30.0, ApiModelTypes.Voltage.LV);
        graph.addNode(n1);
        graph.addNode(n2);
        graph.addConnection(n1.getId(), 0, n2.getId(), 0, 5.0);

        ApiModelGraph copy = graph.copy();

        Assertions.assertNotNull(copy);
        Assertions.assertEquals(2, copy.getNodes().size());
        Assertions.assertEquals(1, copy.getConnections().size());

        ApiModelNode n3 = ApiModelNode.create("Smelter", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        copy.addNode(n3);
        Assertions.assertEquals(3, copy.getNodes().size());
        Assertions.assertEquals(2, graph.getNodes().size());
    }

    @Test
    public void testSteamAndMultiblockPropertiesPreservedOnCopy() {
        ApiModelNode steamNode = ApiModelNode.create("Steam Macerator", 30.0, 0.0, ApiModelTypes.Voltage.LV);
        steamNode.setSteamMode(ApiModelTypes.SteamMode.HIGH_PRESSURE);

        ApiModelNode steamCopy = steamNode.copy();
        Assertions.assertEquals(ApiModelTypes.SteamMode.HIGH_PRESSURE, steamCopy.getSteamMode());

        steamCopy.setSteamMode(ApiModelTypes.SteamMode.NONE);
        Assertions.assertEquals(ApiModelTypes.SteamMode.HIGH_PRESSURE, steamNode.getSteamMode());

        ApiModelNode mbNode = ApiModelNode.create("Large Chemical Reactor", 60.0, 120.0, ApiModelTypes.Voltage.MV);
        mbNode.setMultiblock(true);

        ApiModelNode mbCopy = mbNode.copy();
        Assertions.assertTrue(mbCopy.isMultiblock());

        mbCopy.setMultiblock(false);
        Assertions.assertTrue(mbNode.isMultiblock());
    }
}
