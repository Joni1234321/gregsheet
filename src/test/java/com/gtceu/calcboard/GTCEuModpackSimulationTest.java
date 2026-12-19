package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class GTCEuModpackSimulationTest {

    @BeforeEach
    void setUp() {
        TestGTEnvironment.setupFullEnvironment();
    }

    @AfterEach
    void tearDown() {
        TestGTEnvironment.tearDownEnvironment();
    }

    @Test
    @DisplayName("Distillation Tower must never be detected as a turbine under full simulated modpack environment")
    void testDistillationTowerSimulation() {
        ApiModelNode node = TestGTEnvironment.createDistillationTowerNode();

        assertFalse(ApiCatalogMultiblocks.isTurbine(TestGTEnvironment.DISTILLATION_TOWER_ID),
                "Distillation Tower ID must not be classified as a turbine controller");
        assertFalse(ApiCatalogMultiblocks.isTurbineMachine(TestGTEnvironment.DISTILLATION_TOWER_ID),
                "Distillation Tower machine ID must not be classified as a turbine machine");
        assertFalse(ApiCatalogMultiblocks.isTurbineRecipeCategory(TestGTEnvironment.DISTILLATION_TOWER_ID),
                "Distillation Tower category ID must not be classified as a turbine recipe category");

        assertFalse(CompatGregtechTurbines.isTurbine(node),
                "CompatGregtechTurbines.isTurbine must return false for Distillation Tower");
        assertFalse(CompatGregtechTurbines.isLargeTurbine(node),
                "CompatGregtechTurbines.isLargeTurbine must return false for Distillation Tower");
        assertFalse(node.isTurbine(),
                "ApiModelNode.isTurbine must return false for Distillation Tower");
        assertFalse(node.isLargeTurbine(),
                "ApiModelNode.isLargeTurbine must return false for Distillation Tower");

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertFalse(cats.contains(ApiCatalogAddon.Category.ROTOR),
                "Distillation Tower must NOT have ROTOR addon category");
        assertFalse(cats.contains(ApiCatalogAddon.Category.COIL),
                "Distillation Tower must NOT have COIL addon category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.MAINTENANCE),
                "Distillation Tower must have MAINTENANCE addon category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.HATCH_BUS),
                "Distillation Tower must have HATCH_BUS addon category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.ENERGY_HATCH),
                "Distillation Tower must have ENERGY_HATCH addon category");
    }

    @Test
    @DisplayName("Large Steam Turbine must be properly detected with rotor category in simulated environment")
    void testLargeSteamTurbineSimulation() {
        ApiModelNode node = TestGTEnvironment.createLargeSteamTurbineNode();

        assertTrue(ApiCatalogMultiblocks.isTurbine(TestGTEnvironment.STEAM_TURBINE_ID),
                "Large Steam Turbine ID must be detected as a turbine controller");
        assertTrue(ApiCatalogMultiblocks.isTurbineRecipeCategory(TestGTEnvironment.STEAM_TURBINE_CAT),
                "Steam Turbine category ID must be detected as a turbine category");

        assertTrue(CompatGregtechTurbines.isTurbine(node),
                "CompatGregtechTurbines.isTurbine must return true for Large Steam Turbine");
        assertTrue(CompatGregtechTurbines.isLargeTurbine(node),
                "CompatGregtechTurbines.isLargeTurbine must return true for Large Steam Turbine");
        assertTrue(node.isTurbine());
        assertTrue(node.isLargeTurbine());

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertTrue(cats.contains(ApiCatalogAddon.Category.ROTOR),
                "Large Steam Turbine must have ROTOR addon category");
        assertTrue(cats.contains(ApiCatalogAddon.Category.MAINTENANCE),
                "Large Steam Turbine must have MAINTENANCE addon category");
        assertFalse(cats.contains(ApiCatalogAddon.Category.COIL),
                "Large Steam Turbine must NOT have COIL addon category");
    }

    @Test
    @DisplayName("Multiblock with rotor casing part but non-generator must not be classified as turbine")
    void testRotorCasingMachineIsNotTurbine() {
        ApiModelNode node = TestGTEnvironment.createRotorCasingMachineNode();

        assertFalse(ApiCatalogMultiblocks.isTurbine(TestGTEnvironment.ROTOR_CASING_MACHINE_ID));
        assertFalse(CompatGregtechTurbines.isTurbine(node));
        assertFalse(node.isTurbine());

        List<ApiCatalogAddon.Category> cats = ApiCatalogAddon.getRelevantCategories(node);
        assertFalse(cats.contains(ApiCatalogAddon.Category.ROTOR),
                "Non-generator machine with rotor casing must not have ROTOR category");
    }

    @Test
    @DisplayName("Category capability matrix must not pollute turbine flags for distillation tower")
    void testCapabilityMatrixPurity() {
        ApiCatalogCapabilities matrix = ApiCatalogCapabilities.getInstance();
        ApiCatalogCapabilities.Capability dtCap = matrix.getCapability(TestGTEnvironment.DISTILLATION_TOWER_ID);

        assertNotNull(dtCap);
        assertFalse(dtCap.isTurbine(), "Distillation tower capability must not have isTurbine=true");
        assertFalse(dtCap.supportedAddonCategories().contains(ApiCatalogAddon.Category.ROTOR),
                "Distillation tower capability must not contain ROTOR addon");

        ApiCatalogCapabilities.Capability stCap = matrix.getCapability(TestGTEnvironment.STEAM_TURBINE_CAT);
        assertNotNull(stCap);
        assertTrue(stCap.isTurbine(), "Steam turbine capability must have isTurbine=true");
        assertTrue(stCap.supportedAddonCategories().contains(ApiCatalogAddon.Category.ROTOR),
                "Steam turbine capability must contain ROTOR addon");
    }

    @Test
    @DisplayName("Verify that deductArchetype deterministically maps GTCEu machines to positive archetypes without cross-talk")
    void testMachineArchetypeClassification() {
        ResourceLocation dtId = TestGTEnvironment.DISTILLATION_TOWER_ID;
        Set<String> dtAbilities = Set.of("IMPORT_FLUIDS", "EXPORT_FLUIDS", "EXPORT_FLUIDS_1X", "EXPORT_ITEMS", "INPUT_ENERGY", "MAINTENANCE", "BATCH_MODE");
        com.gtceu.calcboard.CompatGregtech.Archetype dtArchetype =
                com.gtceu.calcboard.CompatGregtechMachines.Analyzer.deductArchetype(dtId, null, null, dtAbilities, true);
        assertEquals(com.gtceu.calcboard.CompatGregtech.Archetype.STANDARD_PROCESSING, dtArchetype,
                "Distillation Tower must be classified as STANDARD_PROCESSING");

        ResourceLocation ebfId = TestGTEnvironment.EBF_ID;
        Set<String> ebfAbilities = Set.of("HEATING_COILS", "IMPORT_ITEMS", "EXPORT_ITEMS", "INPUT_ENERGY", "MAINTENANCE");
        com.gtceu.calcboard.CompatGregtech.Archetype ebfArchetype =
                com.gtceu.calcboard.CompatGregtechMachines.Analyzer.deductArchetype(ebfId, null, null, ebfAbilities, true);
        assertEquals(com.gtceu.calcboard.CompatGregtech.Archetype.COIL_HEATED, ebfArchetype,
                "EBF must be classified as COIL_HEATED");

        ResourceLocation threadId = ResourceLocation.tryParse("gtceu:multithreaded_component_synthesis_forge");
        Set<String> threadAbilities = Set.of("THREADING", "INPUT_ENERGY", "MAINTENANCE");
        com.gtceu.calcboard.CompatGregtech.Archetype threadArchetype =
                com.gtceu.calcboard.CompatGregtechMachines.Analyzer.deductArchetype(threadId, null, null, threadAbilities, true);
        assertEquals(com.gtceu.calcboard.CompatGregtech.Archetype.THREADED_SYNTHESIS, threadArchetype,
                "Threading machine must be classified as THREADED_SYNTHESIS");

        ResourceLocation steamId = ResourceLocation.tryParse("gtceu:steam_grinder");
        com.gtceu.calcboard.CompatGregtech.Archetype steamArchetype =
                com.gtceu.calcboard.CompatGregtechMachines.Analyzer.deductArchetype(steamId, null, null, Set.of(), true);
        assertEquals(com.gtceu.calcboard.CompatGregtech.Archetype.STEAM_MACHINE, steamArchetype,
                "Steam grinder must be classified as STEAM_MACHINE");
    }

    @Test
    @DisplayName("Distillation Tower must strictly disallow parallel hatch and exclude PARALLEL category even when LFD is in availableWorkstations")
    void testDistillationTowerParallelHatchExclusion() {
        ApiModelNode dtNode = TestGTEnvironment.createDistillationTowerNode();
        dtNode.setMachineIcon(TestGTEnvironment.DISTILLATION_TOWER_ID);

        assertFalse(ApiCatalogMultiblocks.supportsParallelHatch(dtNode.getMachineIcon()),
                "Distillation Tower must not support parallel hatch");

        ApiCatalogCapabilities.Capability cap = ApiCatalogCapabilities.getInstance().getCapability(dtNode.getRecipeCategoryId());
        assertNotNull(cap);
        List<ApiCatalogAddon.Category> activeCats = cap.getActiveCategoriesForNode(dtNode);
        assertFalse(activeCats.contains(ApiCatalogAddon.Category.PARALLEL),
                "Active categories for Distillation Tower must NOT contain PARALLEL category");

        List<ApiCatalogAddon.Category> applicableCats = CompatGregtechAddons.Compatibility.getApplicableAddonCategories(dtNode);
        assertFalse(applicableCats.contains(ApiCatalogAddon.Category.PARALLEL),
                "Applicable categories for Distillation Tower must NOT contain PARALLEL category");

        ApiCatalogAddon mockParallelAddon = new CompatGregtechAddons.ParallelHatch(
                "gtceu:parallel_hatch_test",
                "Test Parallel Hatch",
                "Description",
                null,
                4,
                false
        );
        assertFalse(CompatGregtechAddons.Compatibility.isAddonCompatible(dtNode, mockParallelAddon),
                "Distillation Tower must reject parallel hatch addon installation");
    }

    @Test
    @DisplayName("Switching between Distillation Tower and LFD correctly toggles parallel hatch capabilities and purges installed hatch on downgrade")
    void testDistillationTowerAndLfdSwitchingLifecycle() {
        ApiModelNode node = TestGTEnvironment.createDistillationTowerNode();
        node.setMachineIcon(TestGTEnvironment.DISTILLATION_TOWER_ID);

        ApiCatalogCapabilities.Capability cap = ApiCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
        assertNotNull(cap);

        ApiCatalogAddon mockParallelAddon = new CompatGregtechAddons.ParallelHatch(
                "gtceu:parallel_hatch_test",
                "Test Parallel Hatch",
                "Description",
                null,
                4,
                false
        );

        // 1. Initially DT: no parallel hatch
        assertFalse(ApiCatalogMultiblocks.supportsParallelHatch(node.getMachineIcon()));
        assertFalse(cap.getActiveCategoriesForNode(node).contains(ApiCatalogAddon.Category.PARALLEL));
        assertFalse(CompatGregtechAddons.Compatibility.isAddonCompatible(node, mockParallelAddon));

        // 2. Switch to LFD: parallel hatch enabled
        node.setMachineIcon(TestGTEnvironment.LFD_ID);
        assertTrue(ApiCatalogMultiblocks.supportsParallelHatch(node.getMachineIcon()),
                "LFD must support parallel hatch");
        assertTrue(cap.getActiveCategoriesForNode(node).contains(ApiCatalogAddon.Category.PARALLEL),
                "LFD must expose PARALLEL category");
        assertTrue(CompatGregtechAddons.Compatibility.isAddonCompatible(node, mockParallelAddon),
                "LFD must accept parallel hatch addon");

        // 3. Install parallel hatch on LFD
        node.addAddon(mockParallelAddon);
        node.setParallel(4);
        assertTrue(node.getAddons().stream().anyMatch(a -> a.getCategory() == ApiCatalogAddon.Category.PARALLEL));
        assertEquals(4, node.getParallel());

        // 4. Switch back to DT: installed parallel hatch must be automatically purged and reset
        node.setMachineIcon(TestGTEnvironment.DISTILLATION_TOWER_ID);
        assertFalse(ApiCatalogMultiblocks.supportsParallelHatch(node.getMachineIcon()));
        assertFalse(cap.getActiveCategoriesForNode(node).contains(ApiCatalogAddon.Category.PARALLEL));
        assertFalse(node.getAddons().stream().anyMatch(a -> a.getCategory() == ApiCatalogAddon.Category.PARALLEL),
                "Switching back to DT must purge parallel hatch addon");
        assertEquals(1, node.getParallel(),
                "Switching back to DT must reset parallel multiplier to 1");
    }
}
