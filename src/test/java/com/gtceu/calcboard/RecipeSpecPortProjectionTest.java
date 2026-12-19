package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;

@ExtendWith(TestMinecraftBootstrap.class)
public class RecipeSpecPortProjectionTest {

    private static final ResourceLocation ROCKET_FUEL_ID = ResourceLocation.tryParse("gtceu:rocket_fuel");
    private static final ResourceLocation COMBUSTION_CAT = ResourceLocation.tryParse("gtceu:combustion_generator");
    private static final ResourceLocation MACERATOR_ID = ResourceLocation.tryParse("gtceu:macerator");
    private static final ResourceLocation COPPER_ORE = ResourceLocation.tryParse("minecraft:copper_ore");
    private static final ResourceLocation COPPER_DUST = ResourceLocation.tryParse("gtceu:copper_dust");

    @BeforeEach
    public void setUp() {
        TestGTEnvironment.setupFullEnvironment();
        CompatGregtechCombustion.setForceStarTForTesting(true);
    }

    @AfterEach
    public void tearDown() {
        CompatGregtechCombustion.setForceStarTForTesting(false);
        TestGTEnvironment.tearDownEnvironment();
    }

    @Test
    public void testRecipeSpecImmutability() {
        List<ApiModelRecipe.Stack> inputs = new ArrayList<>();
        inputs.add(ApiModelRecipe.Stack.fluid(ROCKET_FUEL_ID, "Rocket Fuel", 1000));
        List<ApiModelRecipe.Stack> outputs = new ArrayList<>();

        ApiModelRecipe.Spec spec = new ApiModelRecipe.Spec(
                "recipe_rocket_fuel",
                COMBUSTION_CAT,
                72.0,
                160.0,
                inputs,
                outputs
        );

        inputs.add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:lubricant"), "Lubricant", 500));
        Assertions.assertEquals(1, spec.baseInputs().size());

        Assertions.assertThrows(UnsupportedOperationException.class, () ->
                spec.baseInputs().add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:oxygen"), "Oxygen", 200))
        );
        Assertions.assertThrows(UnsupportedOperationException.class, () ->
                spec.baseOutputs().add(ApiModelRecipe.Stack.item(COPPER_DUST, "Copper Dust", 1))
        );
    }

    @Test
    public void testUS01AndUS02_MCFTransitionPreservesAndRestoresBaseRecipe() {
        ApiModelNode node = new ApiModelNode("combustion_node", "Combustion Generator", 72.0, 160.0, ApiModelTypes.Voltage.HV);
        node.setMachineIcon(CompatGregtechCombustion.HV_COMBUSTION);
        node.setRecipeCategoryId(COMBUSTION_CAT);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setGenerator(true);

        ApiModelRecipe.Stack rocketFuel = ApiModelRecipe.Stack.fluid(ROCKET_FUEL_ID, "Rocket Fuel", 1000);
        ApiModelRecipe.Spec originalSpec = new ApiModelRecipe.Spec(
                "rocket_fuel_recipe",
                COMBUSTION_CAT,
                72.0,
                160.0,
                List.of(rocketFuel),
                List.of()
        );
        node.setBaseSpec(originalSpec);
        node.syncProjectedPorts();

        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertEquals(ROCKET_FUEL_ID, node.getInputs().get(0).getId());

        node.setMachineIcon(CompatGregtechCombustion.START_MCF);
        node.setMultiblock(true);
        CompatGregtechMcf.SlotConfig cfg = new CompatGregtechMcf.SlotConfig();
        cfg.applyPreset8xUCM();
        cfg.saveToNode(node);
        CompatGregtechCombustion.setMCFCoolantType(node, "deionized_water");

        node.syncProjectedPorts();

        boolean hasRocketFuelInInputs = node.getInputs().stream()
                .anyMatch(in -> ROCKET_FUEL_ID.equals(in.getId()));
        Assertions.assertFalse(hasRocketFuelInInputs, "MCF frame projected inputs should not contain base rocket fuel");

        ApiModelRecipe.Spec preservedSpec = node.getBaseSpec();
        Assertions.assertNotNull(preservedSpec);
        Assertions.assertEquals(1, preservedSpec.baseInputs().size());
        Assertions.assertEquals(ROCKET_FUEL_ID, preservedSpec.baseInputs().get(0).getId());

        node.setMachineIcon(CompatGregtechCombustion.HV_COMBUSTION);
        node.setMultiblock(false);
        node.restoreBaseRecipe();
        node.syncProjectedPorts();

        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertEquals(ROCKET_FUEL_ID, node.getInputs().get(0).getId());
        Assertions.assertEquals(ApiModelPorts.Role.CORE_RECIPE, node.getProjectedInput(0).role());
    }

    @Test
    public void testUS03AndUS04_LCEOxygenBoostAuxiliaryPortNonShifting() {
        ApiModelNode node = new ApiModelNode("lce_node", "Large Combustion Engine", 72.0, 160.0, ApiModelTypes.Voltage.EV);
        node.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        node.setRecipeCategoryId(COMBUSTION_CAT);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setGenerator(true);
        node.setMultiblock(true);

        ApiModelRecipe.Stack rocketFuel = ApiModelRecipe.Stack.fluid(ROCKET_FUEL_ID, "Rocket Fuel", 1000);
        ApiModelRecipe.Spec spec = new ApiModelRecipe.Spec(
                "lce_fuel_recipe",
                COMBUSTION_CAT,
                72.0,
                160.0,
                List.of(rocketFuel),
                List.of()
        );
        node.setBaseSpec(spec);
        node.syncProjectedPorts();

        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertFalse(node.isAuxiliaryInputPort(0));

        node.getProperties().set(CompatGregtech.Properties.OXYGEN_BOOST, true);
        node.syncProjectedPorts();

        Assertions.assertEquals(2, node.getInputs().size());

        ApiModelPorts.Projected corePort = node.getProjectedInput(0);
        Assertions.assertNotNull(corePort);
        Assertions.assertEquals(ApiModelPorts.Role.CORE_RECIPE, corePort.role());
        Assertions.assertEquals(0, corePort.coreIndex());
        Assertions.assertEquals(ROCKET_FUEL_ID, corePort.stack().getId());
        Assertions.assertFalse(node.isAuxiliaryInputPort(0));

        ApiModelPorts.Projected auxPort = node.getProjectedInput(1);
        Assertions.assertNotNull(auxPort);
        Assertions.assertEquals(ApiModelPorts.Role.AUXILIARY_INPUT, auxPort.role());
        Assertions.assertEquals(-1, auxPort.coreIndex());
        Assertions.assertTrue(node.isAuxiliaryInputPort(1));
        Assertions.assertEquals("gtceu:oxygen_boost", auxPort.sourceAddonId());

        node.getProperties().set(CompatGregtech.Properties.OXYGEN_BOOST, false);
        node.syncProjectedPorts();

        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertEquals(ROCKET_FUEL_ID, node.getInputs().get(0).getId());
        Assertions.assertFalse(node.isAuxiliaryInputPort(0));
    }

    @Test
    public void testUS05_SwitchRecipeCommandUndoRedoFidelity() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode node = ApiModelNode.create(MACERATOR_ID, "Copper Ore Crushing", 200.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setRecipeCategoryId(MACERATOR_ID);
        ApiModelRecipe.Stack inCopper = ApiModelRecipe.Stack.item(COPPER_ORE, "Copper Ore", 1);
        ApiModelRecipe.Stack outCopper = ApiModelRecipe.Stack.item(COPPER_DUST, "Copper Dust", 1);
        ApiModelRecipe.Spec spec1 = new ApiModelRecipe.Spec("copper_recipe", MACERATOR_ID, 200.0, 30.0, List.of(inCopper), List.of(outCopper));
        node.setBaseSpec(spec1);
        node.syncProjectedPorts();
        graph.addNode(node);

        ApiModelNode template2 = ApiModelNode.create(MACERATOR_ID, "Iron Ore Crushing", 300.0, 30.0, ApiModelTypes.Voltage.LV);
        template2.setRecipeCategoryId(MACERATOR_ID);
        ApiModelRecipe.Stack inIron = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ore"), "Iron Ore", 1);
        ApiModelRecipe.Stack outIron = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:iron_dust"), "Iron Dust", 1);
        ApiModelRecipe.Spec spec2 = new ApiModelRecipe.Spec("iron_recipe", MACERATOR_ID, 300.0, 30.0, List.of(inIron), List.of(outIron));
        template2.setBaseSpec(spec2);
        template2.syncProjectedPorts();

        ApiHistoryCommands.SwitchRecipe cmd = graph.switchNodeRecipe(node, template2);
        Assertions.assertNotNull(cmd);

        Assertions.assertEquals("iron_recipe", node.getBaseSpec().recipeId());
        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertEquals(ResourceLocation.tryParse("minecraft:iron_ore"), node.getInputs().get(0).getId());

        cmd.undo(graph);

        Assertions.assertEquals("copper_recipe", node.getBaseSpec().recipeId());
        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertEquals(COPPER_ORE, node.getInputs().get(0).getId());

        cmd.redo(graph);

        Assertions.assertEquals("iron_recipe", node.getBaseSpec().recipeId());
        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertEquals(ResourceLocation.tryParse("minecraft:iron_ore"), node.getInputs().get(0).getId());
    }

    @Test
    public void testSteamModeDynamicProjection() {
        ApiModelNode node = ApiModelNode.create(MACERATOR_ID, "Crushing", 100.0, 16.0, ApiModelTypes.Voltage.LV);
        node.setRecipeCategoryId(MACERATOR_ID);
        ApiModelRecipe.Stack itemIn = ApiModelRecipe.Stack.item(COPPER_ORE, "Copper Ore", 1);
        ApiModelRecipe.Stack itemOut = ApiModelRecipe.Stack.item(COPPER_DUST, "Copper Dust", 1);
        ApiModelRecipe.Spec spec = new ApiModelRecipe.Spec("macerator_copper", MACERATOR_ID, 100.0, 16.0, List.of(itemIn), List.of(itemOut));
        node.setBaseSpec(spec);
        node.syncProjectedPorts();

        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertFalse(node.isAuxiliaryInputPort(0));

        node.setSteamMode(ApiModelTypes.SteamMode.LOW_PRESSURE);
        node.syncProjectedPorts();

        Assertions.assertEquals(2, node.getInputs().size());
        Assertions.assertEquals(COPPER_ORE, node.getInputs().get(0).getId());
        Assertions.assertEquals(ApiModelPorts.Role.CORE_RECIPE, node.getProjectedInput(0).role());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:steam"), node.getInputs().get(1).getId());
        Assertions.assertEquals(ApiModelPorts.Role.AUXILIARY_INPUT, node.getProjectedInput(1).role());
        Assertions.assertTrue(node.isAuxiliaryInputPort(1));

        node.setSteamMode(ApiModelTypes.SteamMode.NONE);
        node.syncProjectedPorts();

        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertEquals(COPPER_ORE, node.getInputs().get(0).getId());
        Assertions.assertFalse(node.isAuxiliaryInputPort(0));
    }

    @Test
    public void testNbtSerializationDualWriteAndMigration() {
        ApiModelNode node = new ApiModelNode("test_nbt_node", "Smelting Node", 120.0, 32.0, ApiModelTypes.Voltage.LV);
        node.setRecipeCategoryId(MACERATOR_ID);
        ApiModelRecipe.Stack inStack = ApiModelRecipe.Stack.item(COPPER_ORE, "Copper Ore", 2);
        ApiModelRecipe.Stack outStack = ApiModelRecipe.Stack.item(COPPER_DUST, "Copper Dust", 2);
        ApiModelRecipe.Spec spec = new ApiModelRecipe.Spec("nbt_recipe_id", MACERATOR_ID, 120.0, 32.0, List.of(inStack), List.of(outStack));
        node.setBaseSpec(spec);
        node.syncProjectedPorts();

        CompoundTag tag = ApiStorageNodes.serialize(node);

        Assertions.assertTrue(tag.contains("baseSpec"));
        Assertions.assertTrue(tag.contains("inputs"));
        Assertions.assertTrue(tag.contains("outputs"));

        CompoundTag baseSpecTag = tag.getCompound("baseSpec");
        Assertions.assertEquals("nbt_recipe_id", baseSpecTag.getString("recipeId"));

        ApiModelNode loadedNode = ApiStorageNodes.deserialize(tag);
        Assertions.assertNotNull(loadedNode);
        Assertions.assertNotNull(loadedNode.getBaseSpec());
        Assertions.assertEquals("nbt_recipe_id", loadedNode.getBaseSpec().recipeId());
        Assertions.assertEquals(1, loadedNode.getInputs().size());
        Assertions.assertEquals(COPPER_ORE, loadedNode.getInputs().get(0).getId());

        CompoundTag legacyTag = tag.copy();
        legacyTag.remove("baseSpec");

        ApiModelNode legacyNode = ApiStorageNodes.deserialize(legacyTag);
        Assertions.assertNotNull(legacyNode);
        Assertions.assertNotNull(legacyNode.getBaseSpec());
        Assertions.assertEquals(1, legacyNode.getBaseSpec().baseInputs().size());
        Assertions.assertEquals(COPPER_ORE, legacyNode.getBaseSpec().baseInputs().get(0).getId());
    }

    @Test
    public void testLegacyMigrationWithSteamMode() {
        CompoundTag legacyTag = new CompoundTag();
        legacyTag.putString("id", "legacy_steam_node");
        legacyTag.putString("name", "Macerator");
        legacyTag.putDouble("baseDurationTicks", 100.0);
        legacyTag.putDouble("baseEUt", 16.0);
        legacyTag.putString("recipeTier", "LV");
        legacyTag.putString("roleType", "MACHINE");

        CompoundTag roleData = new CompoundTag();
        roleData.putString("recipeCategoryId", "gtceu:macerator");
        roleData.putString("machineIcon", "gtceu:lp_steam_macerator");
        legacyTag.put("roleData", roleData);

        net.minecraft.nbt.ListTag inputs = new net.minecraft.nbt.ListTag();
        inputs.add(ApiModelRecipe.Stack.item(COPPER_ORE, "Copper Ore", 1).serializeNBT());
        inputs.add(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:steam"), "Steam", 3200).serializeNBT());
        legacyTag.put("inputs", inputs);

        legacyTag.putString("steamMode", "LOW_PRESSURE");

        ApiModelNode migratedNode = ApiStorageNodes.deserialize(legacyTag);
        Assertions.assertNotNull(migratedNode);
        Assertions.assertNotNull(migratedNode.getBaseSpec());

        // Core baseSpec MUST NOT have the steam auxiliary input!
        Assertions.assertEquals(1, migratedNode.getBaseSpec().baseInputs().size(), "Legacy migration should clean auxiliary steam from baseSpec");
        Assertions.assertEquals(COPPER_ORE, migratedNode.getBaseSpec().baseInputs().get(0).getId());

        // Runtime projected inputs should have both Copper Ore and projected Steam
        Assertions.assertEquals(2, migratedNode.getInputs().size());
        Assertions.assertEquals(COPPER_ORE, migratedNode.getInputs().get(0).getId());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:steam"), migratedNode.getInputs().get(1).getId());
        Assertions.assertTrue(migratedNode.isAuxiliaryInputPort(1));

        // When switching steam mode off, steam should disappear cleanly
        migratedNode.setSteamMode(ApiModelTypes.SteamMode.NONE);
        Assertions.assertEquals(1, migratedNode.getInputs().size());
        Assertions.assertEquals(COPPER_ORE, migratedNode.getInputs().get(0).getId());
    }

    @Test
    public void testAddInputPreservesRecipeIdAndCategoryId() {
        ApiModelNode node = ApiModelNode.create(MACERATOR_ID, "Crushing", 100.0, 16.0, ApiModelTypes.Voltage.LV);
        node.setRecipeCategoryId(MACERATOR_ID);
        ApiModelRecipe.Stack itemIn = ApiModelRecipe.Stack.item(COPPER_ORE, "Copper Ore", 1);
        ApiModelRecipe.Stack itemOut = ApiModelRecipe.Stack.item(COPPER_DUST, "Copper Dust", 1);
        ApiModelRecipe.Spec spec = new ApiModelRecipe.Spec("my_custom_recipe", MACERATOR_ID, 100.0, 16.0, List.of(itemIn), List.of(itemOut));
        node.setBaseSpec(spec);

        node.setSteamMode(ApiModelTypes.SteamMode.LOW_PRESSURE);
        node.syncProjectedPorts();

        ApiModelRecipe.Stack extraInput = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:sand"), "Sand", 1);
        node.addInput(extraInput);

        Assertions.assertEquals("my_custom_recipe", node.getBaseSpec().recipeId(), "addInput must not overwrite recipeId with node UUID");
        Assertions.assertEquals(MACERATOR_ID, node.getBaseSpec().categoryId());
    }

    @Test
    public void testSetIdPreservesRecipeId() {
        ApiModelNode node = ApiModelNode.create(MACERATOR_ID, "Crushing", 100.0, 16.0, ApiModelTypes.Voltage.LV);
        ApiModelRecipe.Stack itemIn = ApiModelRecipe.Stack.item(COPPER_ORE, "Copper Ore", 1);
        ApiModelRecipe.Stack itemOut = ApiModelRecipe.Stack.item(COPPER_DUST, "Copper Dust", 1);
        ApiModelRecipe.Spec spec = new ApiModelRecipe.Spec("my_recipe_123", MACERATOR_ID, 100.0, 16.0, List.of(itemIn), List.of(itemOut));
        node.setBaseSpec(spec);

        node.setId("new-uuid-999");
        Assertions.assertEquals("my_recipe_123", node.getBaseSpec().recipeId(), "setId must not overwrite recipeId with node UUID");
    }

    @Test
    public void testReactiveSyncWithoutManualSyncProjectedPorts() {
        ApiModelNode node = new ApiModelNode("lce_test", "Large Combustion Engine", 72.0, 160.0, ApiModelTypes.Voltage.EV);
        node.setMachineIcon(CompatGregtechCombustion.LARGE_COMBUSTION_ENGINE);
        node.setRecipeCategoryId(COMBUSTION_CAT);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setGenerator(true);
        node.setMultiblock(true);

        ApiModelRecipe.Stack rocketFuel = ApiModelRecipe.Stack.fluid(ROCKET_FUEL_ID, "Rocket Fuel", 1000);
        ApiModelRecipe.Spec spec = new ApiModelRecipe.Spec("lce_rf", COMBUSTION_CAT, 72.0, 160.0, List.of(rocketFuel), List.of());
        node.setBaseSpec(spec);

        Assertions.assertEquals(1, node.getProjectedInputs().size());

        // Modifying property directly without calling syncProjectedPorts()
        node.getProperties().set(CompatGregtech.Properties.OXYGEN_BOOST, true);

        // Reactive: node.getProjectedInputs() should automatically reflect the projected auxiliary port!
        Assertions.assertEquals(2, node.getProjectedInputs().size(), "node.getProjectedInputs() should lazily project ports when dirty without manual syncProjectedPorts()");
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:oxygen"), node.getProjectedInputs().get(1).stack().getId());

        node.getProperties().set(CompatGregtech.Properties.OXYGEN_BOOST, false);
        Assertions.assertEquals(1, node.getProjectedInputs().size(), "node.getProjectedInputs() should lazily project removal when dirty");
    }

    @Test
    public void testSwitchRecipeCommandClearsBaseSpecWhenNullInSnapshot() {
        ApiModelNode node = ApiModelNode.create(MACERATOR_ID, "Crushing", 100.0, 16.0, ApiModelTypes.Voltage.LV);
        ApiModelRecipe.Stack itemIn = ApiModelRecipe.Stack.item(COPPER_ORE, "Copper Ore", 1);
        ApiModelRecipe.Stack itemOut = ApiModelRecipe.Stack.item(COPPER_DUST, "Copper Dust", 1);
        ApiModelRecipe.Spec spec = new ApiModelRecipe.Spec("initial_recipe", MACERATOR_ID, 100.0, 16.0, List.of(itemIn), List.of(itemOut));
        node.setBaseSpec(spec);

        // Snapshot of a node with no baseSpec (e.g. legacy or dynamically constructed node)
        ApiHistoryCommands.SwitchRecipe.RecipeSnapshot snapshotWithoutSpec = new ApiHistoryCommands.SwitchRecipe.RecipeSnapshot(
                "Simple Machine",
                50.0,
                8.0,
                ApiModelTypes.Voltage.LV,
                null,
                List.of(itemIn),
                List.of(itemOut),
                ResourceLocation.tryParse("gtceu:basic_machine"),
                false,
                ApiModelTypes.Voltage.LV,
                List.of(),
                List.of(),
                1,
                0,
                ApiModelTypes.SteamMode.NONE,
                com.gtceu.calcboard.ApiModelTypes.Overclock.STANDARD,
                false,
                new com.gtceu.calcboard.ApiModelProps.Store(),
                null // baseSpec is null
        );

        snapshotWithoutSpec.applyTo(node);

        // Node must not retain the previous "initial_recipe" baseSpec!
        Assertions.assertNotEquals("initial_recipe", node.getBaseSpec().recipeId(),
                "applyTo with null baseSpec should not retain stale previous recipeId");
    }
}
