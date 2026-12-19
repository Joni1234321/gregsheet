package com.gtceu.calcboard;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class MCFRocketModuleFuelRegressionTest {

    @Test
    @DisplayName("BUG-FIX: Dense Hydrazine is removed and legacy IDs safely fallback")
    void testDenseHydrazineRemovedAndFallback() {
        assertNull(CompatGregtechMcf.Fuel.fromFluidId(net.minecraft.resources.ResourceLocation.tryParse("gtceu:dense_hydrazine_fuel_mixture")));
        assertEquals(CompatGregtechMcf.Fuel.CETANE_DIESEL, CompatGregtechMcf.Fuel.fromIdOrDefault("DENSE_HYDRAZINE", CompatGregtechMcf.ModuleType.UCM));
        assertEquals(CompatGregtechMcf.Fuel.ROCKET_FUEL, CompatGregtechMcf.Fuel.fromIdOrDefault("DENSE_HYDRAZINE", CompatGregtechMcf.ModuleType.SRM));

        JsonObject legacyJson = new JsonObject();
        legacyJson.addProperty("slot", 0);
        legacyJson.addProperty("enabled", true);
        legacyJson.addProperty("type", "SRM");
        legacyJson.addProperty("fuel", "DENSE_HYDRAZINE");
        legacyJson.addProperty("oxBoost", true);

        CompatGregtechMcf.Slot deserializedSlot = CompatGregtechMcf.Slot.fromJson(legacyJson);
        assertEquals(CompatGregtechMcf.ModuleType.SRM, deserializedSlot.getModuleType());
        assertEquals(CompatGregtechMcf.Fuel.ROCKET_FUEL, deserializedSlot.getFuel());
    }

    @Test
    @DisplayName("BUG-FIX: Combustion modules (UCM, SCM) only allow combustion generator fuels")
    void testCombustionModuleFuels() {
        List<CompatGregtechMcf.Fuel> ucmFuels = CompatGregtechMcf.ModuleType.UCM.getAvailableFuels();
        assertTrue(ucmFuels.contains(CompatGregtechMcf.Fuel.CETANE_DIESEL));
        assertTrue(ucmFuels.contains(CompatGregtechMcf.Fuel.HIGH_OCTANE_GASOLINE));
        assertTrue(ucmFuels.contains(CompatGregtechMcf.Fuel.GASOLINE));
        assertTrue(ucmFuels.contains(CompatGregtechMcf.Fuel.DIESEL));
        assertTrue(ucmFuels.contains(CompatGregtechMcf.Fuel.BIO_DIESEL));

        assertFalse(ucmFuels.contains(CompatGregtechMcf.Fuel.ROCKET_FUEL));
        assertFalse(ucmFuels.contains(CompatGregtechMcf.Fuel.RP_1));
        assertFalse(ucmFuels.contains(CompatGregtechMcf.Fuel.MONOMETHYLHYDRAZINE));
        assertFalse(ucmFuels.contains(CompatGregtechMcf.Fuel.SORBITOL_HYPERGOLIC_FUEL));

        assertEquals(CompatGregtechMcf.Fuel.CETANE_DIESEL, CompatGregtechMcf.ModuleType.UCM.getDefaultFuel());
        assertEquals(CompatGregtechMcf.Fuel.CETANE_DIESEL, CompatGregtechMcf.ModuleType.SCM.getDefaultFuel());
    }

    @Test
    @DisplayName("BUG-FIX: Rocket modules (SRM, NRM) only allow Star Technology modular rocket fuels")
    void testRocketModuleFuels() {
        List<CompatGregtechMcf.Fuel> srmFuels = CompatGregtechMcf.ModuleType.SRM.getAvailableFuels();
        assertTrue(srmFuels.contains(CompatGregtechMcf.Fuel.ROCKET_FUEL));
        assertTrue(srmFuels.contains(CompatGregtechMcf.Fuel.RP_1));
        assertTrue(srmFuels.contains(CompatGregtechMcf.Fuel.MONOMETHYLHYDRAZINE));
        assertTrue(srmFuels.contains(CompatGregtechMcf.Fuel.SORBITOL_HYPERGOLIC_FUEL));

        assertFalse(srmFuels.contains(CompatGregtechMcf.Fuel.CETANE_DIESEL));
        assertFalse(srmFuels.contains(CompatGregtechMcf.Fuel.HIGH_OCTANE_GASOLINE));
        assertFalse(srmFuels.contains(CompatGregtechMcf.Fuel.GASOLINE));
        assertFalse(srmFuels.contains(CompatGregtechMcf.Fuel.DIESEL));
        assertFalse(srmFuels.contains(CompatGregtechMcf.Fuel.BIO_DIESEL));

        assertEquals(CompatGregtechMcf.Fuel.ROCKET_FUEL, CompatGregtechMcf.ModuleType.SRM.getDefaultFuel());
        assertEquals(CompatGregtechMcf.Fuel.ROCKET_FUEL, CompatGregtechMcf.ModuleType.NRM.getDefaultFuel());
    }

    @Test
    @DisplayName("BUG-FIX: Switching slot module type auto-coerces incompatible fuel to type default")
    void testSlotModuleTypeCoercion() {
        CompatGregtechMcf.Slot slot = new CompatGregtechMcf.Slot(0, true, CompatGregtechMcf.ModuleType.UCM, CompatGregtechMcf.Fuel.CETANE_DIESEL, false);
        assertEquals(CompatGregtechMcf.Fuel.CETANE_DIESEL, slot.getFuel());

        slot.setModuleType(CompatGregtechMcf.ModuleType.SRM);
        assertEquals(CompatGregtechMcf.Fuel.ROCKET_FUEL, slot.getFuel());

        slot.setFuel(CompatGregtechMcf.Fuel.SORBITOL_HYPERGOLIC_FUEL);
        assertEquals(CompatGregtechMcf.Fuel.SORBITOL_HYPERGOLIC_FUEL, slot.getFuel());

        slot.setModuleType(CompatGregtechMcf.ModuleType.SCM);
        assertEquals(CompatGregtechMcf.Fuel.CETANE_DIESEL, slot.getFuel());
    }

    @Test
    @DisplayName("BUG-FIX: Rocket fuel energy density and consumption matches Star Technology specification")
    void testRocketFuelEnergyDensity() {
        assertEquals(5120.0, CompatGregtechMcf.Fuel.ROCKET_FUEL.getEnergyPerMb(), 0.001);
        assertEquals(7680.0, CompatGregtechMcf.Fuel.RP_1.getEnergyPerMb(), 0.001);
        assertEquals(12800.0, CompatGregtechMcf.Fuel.MONOMETHYLHYDRAZINE.getEnergyPerMb(), 0.001);
        assertEquals(20480.0, CompatGregtechMcf.Fuel.SORBITOL_HYPERGOLIC_FUEL.getEnergyPerMb(), 0.001);
    }

    @Test
    @DisplayName("BUG-FIX: SRM node does not duplicate Tungsten Disulfide port across Core and Aux")
    void testSRMNoDuplicateTungstenDisulfidePort() {
        com.gtceu.calcboard.TestGTEnvironment.setupFullEnvironment();
        try {
            ApiModelNode node = new ApiModelNode("srm-test", "Supreme Rocket Module", 640.0, -32.0, com.gtceu.calcboard.ApiModelTypes.Voltage.UV);
            node.setMachineIcon(CompatGregtechCombustion.START_T3_ROCKET);
            node.setRecipeCategoryId(net.minecraft.resources.ResourceLocation.tryParse("start_core:modular_rocket_module"));
            node.setGenerator(true);
            node.setMultiblock(true);

            com.gtceu.calcboard.ApiModelRecipe.Stack fuel = com.gtceu.calcboard.ApiModelRecipe.Stack.fluid(net.minecraft.resources.ResourceLocation.tryParse("gtceu:sorbitol_hypergolic_fuel"), "Sorbitol Hypergolic Fuel", 1.0);
            com.gtceu.calcboard.ApiModelRecipe.Stack corruptedLube = com.gtceu.calcboard.ApiModelRecipe.Stack.fluid(CompatGregtechCombustion.TUNGSTEN_DISULFIDE, "Tungsten Disulfide", 200.0);
            node.setBaseSpec(com.gtceu.calcboard.ApiModelRecipe.Spec.of(
                    "srm-test",
                    net.minecraft.resources.ResourceLocation.tryParse("start_core:modular_rocket_module"),
                    640.0,
                    -32.0,
                    List.of(fuel, corruptedLube),
                    List.of()
            ));

            List<com.gtceu.calcboard.ApiModelPorts.Projected> projected = node.getProjectedInputs();

            long ws2Count = projected.stream()
                    .filter(p -> CompatGregtechCombustion.TUNGSTEN_DISULFIDE.equals(p.stack().getId()))
                    .count();
            assertEquals(1, ws2Count, "Tungsten Disulfide port must exist exactly ONCE");

            boolean hasCoreWs2 = projected.stream()
                    .anyMatch(p -> CompatGregtechCombustion.TUNGSTEN_DISULFIDE.equals(p.stack().getId()) && p.isCore());
            assertFalse(hasCoreWs2, "Tungsten Disulfide must NOT be projected as a CORE_RECIPE input");

            boolean hasAuxWs2 = projected.stream()
                    .anyMatch(p -> CompatGregtechCombustion.TUNGSTEN_DISULFIDE.equals(p.stack().getId()) && p.isAuxiliary());
            assertTrue(hasAuxWs2, "Tungsten Disulfide must only be projected as an AUXILIARY input");
        } finally {
            com.gtceu.calcboard.TestGTEnvironment.tearDownEnvironment();
        }
    }
}
