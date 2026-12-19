package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

public class StructuralCoilProtectionTest {

    @Test
    @DisplayName("Structural fixed coil casing does not trigger functional coil multiblock detection")
    public void testStructuralFixedCoilNotTreatedAsCoilMultiblock() {
        ResourceLocation fixedControllerId = ResourceLocation.tryParse("gtceu:fixed_casing_machine");
        ApiCatalogParts.StructureDef def = createFixedCoilStructureDef(fixedControllerId);
        ApiCatalogParts.Structures.registerManualStructure(def);

        Assertions.assertFalse(ApiCatalogMultiblocks.isCoilMultiblock(fixedControllerId));
        Assertions.assertEquals(0, def.coilSlotCount());

        ApiModelNode node = new ApiModelNode("test_fixed", "Fixed Casing Machine", 100, 100, ApiModelTypes.Voltage.MV);
        node.setMachineIcon(fixedControllerId);
        node.setMultiblock(true);
        List<ApiCatalogAddon.Category> activeCategories = ApiCatalogCapabilities.Capability.DEFAULT.getActiveCategoriesForNode(node);
        Assertions.assertFalse(activeCategories.contains(ApiCatalogAddon.Category.COIL));
    }

    @Test
    @DisplayName("Structural fixed coil block remains untouched in BOM even if addon coil is attached")
    public void testStructuralFixedCoilPreservedInBOM() {
        ResourceLocation fixedControllerId = ResourceLocation.tryParse("gtceu:structural_kiln");
        ApiCatalogParts.StructureDef def = createFixedCoilStructureDef(fixedControllerId);
        ApiCatalogParts.Structures.registerManualStructure(def);

        ApiModelNode node = createNodeWithCoilAddon(fixedControllerId);
        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(List.of(node), false);

        ApiCatalogParts.Summary.BOMItemEntry cuproEntry = findBOMEntryById(summary, ResourceLocation.tryParse("gtceu:cupronickel_coil_block"));
        Assertions.assertNotNull(cuproEntry);
        Assertions.assertEquals(16, cuproEntry.totalAmount());
        Assertions.assertEquals("Cupronickel Coil Block", cuproEntry.displayName());

        ApiCatalogParts.Summary.BOMItemEntry kanthalEntry = findBOMEntryById(summary, ResourceLocation.tryParse("gtceu:kanthal_coil_block"));
        Assertions.assertNull(kanthalEntry);
    }

    @Test
    @DisplayName("Functional coil multiblock correctly substitutes coil in BOM")
    public void testFunctionalCoilReplacedInBOM() {
        ResourceLocation ebfId = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ApiCatalogParts.StructureDef def = createFunctionalCoilStructureDef(ebfId);
        ApiCatalogParts.Structures.registerManualStructure(def);

        ApiModelNode node = createNodeWithCoilAddon(ebfId);
        ApiCatalogParts.Summary summary = ApiCatalogParts.calculateBOM(List.of(node), false);

        ApiCatalogParts.Summary.BOMItemEntry kanthalEntry = findBOMEntryById(summary, ResourceLocation.tryParse("gtceu:kanthal_coil_block"));
        Assertions.assertNotNull(kanthalEntry);
        Assertions.assertEquals(16, kanthalEntry.totalAmount());
        Assertions.assertEquals("Kanthal Heating Coil", kanthalEntry.displayName());
    }

    @Test
    @DisplayName("Liquefaction Tower correctly detects coil capability and exposes coil tab")
    public void testLiquefactionTowerCoilCapability() {
        ResourceLocation towerId = ResourceLocation.tryParse("gtceu:liquefaction_tower");
        ApiCatalogParts.StructureDef def = createFunctionalCoilStructureDef(towerId);
        ApiCatalogParts.Structures.registerManualStructure(def);

        Assertions.assertTrue(ApiCatalogMultiblocks.isCoilMultiblock(towerId));

        ApiModelNode node = new ApiModelNode("test_tower", "Liquefaction Tower", 100, 100, ApiModelTypes.Voltage.MV);
        node.setMachineIcon(towerId);
        node.setMultiblock(true);
        List<ApiCatalogAddon.Category> activeCategories = ApiCatalogCapabilities.Capability.DEFAULT.getActiveCategoriesForNode(node);
        Assertions.assertTrue(activeCategories.contains(ApiCatalogAddon.Category.COIL));
    }

    @Test
    @DisplayName("Nuclear Fuel Factory correctly detects coil capability and exposes coil tab")
    public void testNuclearFuelFactoryCoilCapability() {
        ResourceLocation nffId = ResourceLocation.tryParse("gtceu:nuclear_fuel_factory");
        ApiCatalogParts.StructureDef def = createFunctionalCoilStructureDef(nffId);
        ApiCatalogParts.Structures.registerManualStructure(def);

        Assertions.assertTrue(ApiCatalogMultiblocks.isCoilMultiblock(nffId));

        ApiModelNode node = new ApiModelNode("test_nff", "Nuclear Fuel Factory", 100, 100, ApiModelTypes.Voltage.EV);
        node.setMachineIcon(nffId);
        node.setMultiblock(true);
        List<ApiCatalogAddon.Category> activeCategories = ApiCatalogCapabilities.Capability.DEFAULT.getActiveCategoriesForNode(node);
        Assertions.assertTrue(activeCategories.contains(ApiCatalogAddon.Category.COIL));
    }

    private ApiCatalogParts.StructureDef createFixedCoilStructureDef(ResourceLocation controllerId) {
        List<ApiCatalogParts.StructurePart> parts = List.of(
                new ApiCatalogParts.StructurePart(controllerId, "Fixed Casing Machine", 1, ApiCatalogParts.Category.CONTROLLER),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:solid_machine_casing"), "Solid Casing", 10, ApiCatalogParts.Category.CASING),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:cupronickel_coil_block"), "Cupronickel Coil Block", 16, ApiCatalogParts.Category.CASING),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lv_energy_input_hatch"), "LV Energy Hatch", 1, ApiCatalogParts.Category.HATCH_BUS)
        );
        return new ApiCatalogParts.StructureDef(
                controllerId,
                "Fixed Casing Machine",
                parts,
                0,
                1,
                0,
                0,
                0,
                0,
                0
        );
    }

    private ApiCatalogParts.StructureDef createFunctionalCoilStructureDef(ResourceLocation controllerId) {
        List<ApiCatalogParts.StructurePart> parts = List.of(
                new ApiCatalogParts.StructurePart(controllerId, "Electric Blast Furnace", 1, ApiCatalogParts.Category.CONTROLLER),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:heatproof_machine_casing"), "Heat Proof Casing", 10, ApiCatalogParts.Category.CASING),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:cupronickel_coil_block"), "Cupronickel Coil Block", 16, ApiCatalogParts.Category.COIL),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lv_energy_input_hatch"), "LV Energy Hatch", 1, ApiCatalogParts.Category.HATCH_BUS)
        );
        return new ApiCatalogParts.StructureDef(
                controllerId,
                "Electric Blast Furnace",
                parts,
                16,
                1,
                0,
                0,
                0,
                0,
                0
        );
    }

    private ApiModelNode createNodeWithCoilAddon(ResourceLocation controllerId) {
        ApiModelNode node = new ApiModelNode("test_node", controllerId.getPath(), 100, 100, ApiModelTypes.Voltage.MV);
        node.setMachineIcon(controllerId);
        node.setMultiblock(true);
        node.setMachineCount(1.0);

        ApiCatalogAddon kanthalAddon = new ApiCatalogAddon(
                "gtceu:kanthal_coil_block",
                "Kanthal Heating Coil",
                ApiCatalogAddon.Category.COIL,
                "Coil 2700K",
                ResourceLocation.tryParse("gtceu:kanthal_coil_block")
        );
        node.getAddons().add(kanthalAddon);
        return node;
    }

    private ApiCatalogParts.Summary.BOMItemEntry findBOMEntryById(ApiCatalogParts.Summary summary, ResourceLocation targetId) {
        return summary.aggregatedItems().stream()
                .filter(entry -> targetId.equals(entry.itemId()))
                .findFirst()
                .orElse(null);
    }
}
