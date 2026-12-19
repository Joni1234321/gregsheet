package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class GTGasTurbineDiscrepancyRegressionTest {

    @BeforeAll
    public static void setup() {
        ApiMods.init();
        com.gtceu.calcboard.ApiCatalogCapabilities.getInstance().reset();
        ApiCatalogMultiblocks.reinitialize();
        com.gtceu.calcboard.TestMultiblockFixtures.initTestEnvironmentDefaults();
    }

    @Test
    @DisplayName("Verify Large Gas Turbine Nitrobenzene Enderium EV Holder matches GTCEu and Web Calculator")
    void testNitrobenzeneLargeGasTurbineEnderiumEVHolder() {
        ApiModelNode node = ApiModelNode.create("Gas Turbine (Nitrobenzene)", 40.0, 32.0, ApiModelTypes.Voltage.EV);
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:gas_turbine"));
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:large_gas_turbine"));
        node.setGenerator(true);
        node.setMultiblock(true);
        node.setTargetTier(ApiModelTypes.Voltage.EV);

        ApiCatalogAddon enderiumRotor = new ApiCatalogAddon(
                "gtceu:rotor_enderium",
                "Enderium Turbine Rotor",
                ApiCatalogAddon.Category.ROTOR,
                "180%",
                null
        );
        enderiumRotor.setDurationMultiplier(1.80);
        enderiumRotor.setRotorEfficiency(180);
        enderiumRotor.setRotorPower(300);
        enderiumRotor.setRotorMaxEUt(264000.0);
        node.addAddon(enderiumRotor);

        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getTurbineBaseTier(node));
        assertEquals(4096.0, CompatGregtechTurbines.getTurbineBaseProduction(node), 0.001);
        assertEquals(0, CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node));
        assertEquals(180, CompatGregtechTurbines.getTotalTurbineEfficiency(node));
        assertEquals(12288.0, CompatGregtechTurbines.getNodeRotorHolderMaxEUt(node, ApiModelTypes.Voltage.EV, 300), 0.001);

        node.autoCalculateTurbineParallel();
        assertEquals(384, node.getTotalParallel());
        assertEquals(12288.0, node.getSingleMachineEUt(), 0.001);
        assertEquals(3.60, node.getEffectiveDurationSeconds(), 0.001);
        assertEquals(72.0, node.getEffectiveDurationSeconds() * 20.0, 0.001);

        double fuelConsumptionPerTick = 384.0 / 72.0;
        assertEquals(5.333, fuelConsumptionPerTick, 0.005);
        assertEquals(106.666, fuelConsumptionPerTick * 20.0, 0.05);
    }

    @Test
    @DisplayName("Verify EMI-imported singleblock gas turbine automatically syncs to multiblock on rotor equip")
    void testEmiImportedGasTurbinePromotesToMultiblock() {
        ApiModelNode node = ApiModelNode.create("Gas Turbine (Nitrobenzene)", 40.0, 32.0, ApiModelTypes.Voltage.LV);
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:gas_turbine"));
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:ev_gas_turbine"));
        node.setGenerator(true);
        node.setMultiblock(false);

        ApiCatalogAddon enderiumRotor = new ApiCatalogAddon(
                "gtceu:rotor_enderium",
                "Enderium Turbine Rotor",
                ApiCatalogAddon.Category.ROTOR,
                "180%",
                null
        );
        enderiumRotor.setDurationMultiplier(1.80);
        enderiumRotor.setRotorEfficiency(180);
        enderiumRotor.setRotorPower(300);
        enderiumRotor.setRotorMaxEUt(264000.0);
        node.addAddon(enderiumRotor);

        CompatGregtechTurbines.Physics.syncTurbineMachineIcon(node);
        assertTrue(node.isMultiblock(), "Node with rotor addon must become multiblock");
        assertTrue(ApiCatalogMultiblocks.isTurbineMachine(node.getMachineIcon()), "Machine icon must be a turbine controller");
        assertTrue(ApiCatalogMultiblocks.isMultiblock(node.getMachineIcon()), "Machine icon must be a multiblock controller");

        node.setTargetTier(ApiModelTypes.Voltage.EV);
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getTurbineBaseTier(node));
        assertEquals(384, node.getTotalParallel());
        assertEquals(12288.0, node.getSingleMachineEUt(), 0.001);
        assertEquals(3.60, node.getEffectiveDurationSeconds(), 0.001);
    }

    @Test
    @DisplayName("Verify IV Holder scaling: 24,576 EU/t, 768 parallel, 198% efficiency")
    void testNitrobenzeneLargeGasTurbineIvHolderScaling() {
        ApiModelNode node = ApiModelNode.create("Gas Turbine (Nitrobenzene)", 40.0, 32.0, ApiModelTypes.Voltage.EV);
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:gas_turbine"));
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:large_gas_turbine"));
        node.setGenerator(true);
        node.setMultiblock(true);
        node.setTargetTier(ApiModelTypes.Voltage.IV);

        ApiCatalogAddon enderiumRotor = new ApiCatalogAddon(
                "gtceu:rotor_enderium",
                "Enderium Turbine Rotor",
                ApiCatalogAddon.Category.ROTOR,
                "180%",
                null
        );
        enderiumRotor.setDurationMultiplier(1.80);
        enderiumRotor.setRotorEfficiency(180);
        enderiumRotor.setRotorPower(300);
        enderiumRotor.setRotorMaxEUt(264000.0);
        node.addAddon(enderiumRotor);

        assertEquals(10, CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node));
        assertEquals(198, CompatGregtechTurbines.getTotalTurbineEfficiency(node));
        assertEquals(24576.0, CompatGregtechTurbines.getNodeRotorHolderMaxEUt(node, ApiModelTypes.Voltage.IV, 300), 0.001);

        node.autoCalculateTurbineParallel();
        assertEquals(768, node.getTotalParallel());
        assertEquals(24576.0, node.getSingleMachineEUt(), 0.001);
        assertEquals(3.96, node.getEffectiveDurationSeconds(), 0.001);
        assertEquals(79.2, node.getEffectiveDurationSeconds() * 20.0, 0.001);
    }
}
