package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * Unit tests for RFC-004: ApiMods and ApiMods.Adapter SPI routing.
 */
public class ModAdapterRegistryTest {

    @BeforeAll
    public static void setup() {
        ApiMods.init();
    }

    @Test
    public void testRegistryInitializationAndPriority() {
        List<ApiMods.Adapter> adapters = ApiMods.getAllLoadedAdapters();
        Assertions.assertFalse(adapters.isEmpty());

        // Verify priority sorting: Systeams (110) > Thermal (100) / GTCEu (100) > Vanilla (0)
        ApiMods.Adapter first = adapters.get(0);
        Assertions.assertEquals("systeams", first.getModId());
        Assertions.assertEquals(110, first.getPriority());

        ApiMods.Adapter fallback = ApiMods.getFallbackAdapter();
        Assertions.assertNotNull(fallback);
        Assertions.assertEquals("minecraft", fallback.getModId());
    }

    @Test
    public void testCategoryRouting() {
        // 1. GTCEu category routing
        ApiMods.Adapter gtAdapter = ApiMods.getAdapterForCategory(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        Assertions.assertInstanceOf(CompatGregtech.class, gtAdapter);

        // 2. Thermal category routing
        ApiMods.Adapter thAdapter = ApiMods.getAdapterForCategory(ResourceLocation.tryParse("thermal:lapidary_fuel"));
        Assertions.assertInstanceOf(CompatThermal.class, thAdapter);

        // 3. Systeams category routing
        ApiMods.Adapter sysAdapter = ApiMods.getAdapterForCategory(ResourceLocation.tryParse("systeams:boiling"));
        Assertions.assertInstanceOf(CompatSteam.class, sysAdapter);

        // 4. Vanilla / unknown category routing
        ApiMods.Adapter vanAdapter = ApiMods.getAdapterForCategory(ResourceLocation.tryParse("minecraft:smelting"));
        Assertions.assertInstanceOf(CompatVanilla.class, vanAdapter);
    }

    @Test
    public void testNodeRouting() {
        // 1. GTCEu Node
        ApiModelNode gtNode = ApiModelNode.create("EBF", 20.0, 120.0, ApiModelTypes.Voltage.MV);
        gtNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        ApiMods.Adapter gtAdapter = ApiMods.getAdapterForNode(gtNode);
        Assertions.assertInstanceOf(CompatGregtech.class, gtAdapter);
        Assertions.assertEquals("gtceu", gtAdapter.getModId());
        Assertions.assertFalse(gtAdapter instanceof CompatStart);

        // 2. Thermal Dynamo Node
        ApiModelNode dynNode = ApiModelNode.create("Lapidary Dynamo", 1500.0, 50.0, ApiModelTypes.Voltage.LV);
        dynNode.setRecipeCategoryId(ResourceLocation.tryParse("thermal:lapidary_fuel"));
        dynNode.setMachineIcon(ResourceLocation.tryParse("thermal:dynamo_lapidary"));
        dynNode.setGenerator(true);
        ApiMods.Adapter thAdapter = ApiMods.getAdapterForNode(dynNode);
        Assertions.assertInstanceOf(CompatThermal.class, thAdapter);

        // 3. Systeams Boiler Node
        ApiModelNode boilerNode = ApiModelNode.create("Lapidary Boiler", 1500.0, 0.0, ApiModelTypes.Voltage.LV);
        boilerNode.setRecipeCategoryId(ResourceLocation.tryParse("thermal:lapidary_fuel"));
        boilerNode.setMachineIcon(ResourceLocation.tryParse("systeams:lapidary_boiler"));
        ApiMods.Adapter sysAdapter = ApiMods.getAdapterForNode(boilerNode);
        Assertions.assertInstanceOf(CompatSteam.class, sysAdapter);

        // 4. Star Technology Gravitational Compression Chamber (GCC) - routes to CompatStart
        ApiModelNode gccNode = ApiModelNode.create("Gravitational Compression Chamber [GCC]", 200.0, 1920.0, ApiModelTypes.Voltage.EV);
        gccNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:compressor"));
        gccNode.setMachineIcon(ResourceLocation.tryParse("start_core:gravitational_compression_chamber"));
        ApiMods.Adapter gccAdapter = ApiMods.getAdapterForNode(gccNode);
        Assertions.assertInstanceOf(CompatStart.class, gccAdapter);
        Assertions.assertEquals("start_core", gccAdapter.getModId());
        Assertions.assertFalse(com.gtceu.calcboard.CompatThermal.Augments.isThermalMachine(gccNode));

        // 5. Plasma Turbines (LPT, SPT, NPT)
        ApiModelNode nptNode = ApiModelNode.create("Nyinsane Plasma Turbine", 10.0, 196608.0, ApiModelTypes.Voltage.MAX);
        nptNode.setGenerator(true);
        nptNode.setMultiblock(true);
        nptNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:plasma_turbine"));
        nptNode.setMachineIcon(ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine"));

        ApiMods.Adapter nptAdapter = ApiMods.getAdapterForNode(nptNode);
        Assertions.assertInstanceOf(CompatStart.class, nptAdapter);
        Assertions.assertTrue(nptAdapter.getApplicableAddonCategories(nptNode).contains(com.gtceu.calcboard.ApiCatalogAddon.Category.MULTIBLOCK_TRAIT));

        com.gtceu.calcboard.ApiCatalogAddon nptCoolant = new com.gtceu.calcboard.ApiCatalogAddon(
                "gtceu:npt_coolant_boosting", "NPT Coolant", com.gtceu.calcboard.ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "+150% EU/t", null
        );
        com.gtceu.calcboard.ApiCatalogAddon sptCoolant = new com.gtceu.calcboard.ApiCatalogAddon(
                "gtceu:spt_coolant_boosting", "SPT Coolant", com.gtceu.calcboard.ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, "+75% EU/t", null
        );

        // NPT node must accept NPT coolant, reject SPT coolant
        Assertions.assertTrue(nptAdapter.isAddonCompatible(nptNode, nptCoolant));
        Assertions.assertFalse(nptAdapter.isAddonCompatible(nptNode, sptCoolant));
    }

    @Test
    public void testThermalCentrifugeAndCraftingNodeDisambiguation() {
        // 1. GT Thermal Centrifuge should route to CompatGregtech and have ELECTRIC_EU energy type
        ApiModelNode tcNode = ApiModelNode.create("Thermal Centrifuge (Crushed Copper Ore)", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        tcNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:thermal_centrifuge"));
        tcNode.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_thermal_centrifuge"));

        ApiMods.Adapter tcAdapter = ApiMods.getAdapterForNode(tcNode);
        Assertions.assertInstanceOf(CompatGregtech.class, tcAdapter);
        Assertions.assertEquals(ApiModelTypes.Energy.ELECTRIC_EU, tcNode.getEnergyType());
        Assertions.assertFalse(com.gtceu.calcboard.CompatThermal.Augments.isThermalMachine(tcNode));

        // 2. Minecraft Vanilla Crafting Table recipe with thermal secondary workstations should route to CompatVanilla and have NONE energy type
        ApiModelNode craftNode = ApiModelNode.create("Crafting (Small Pile of Blaze Powder)", 20.0, 0.0, ApiModelTypes.Voltage.ULV);
        craftNode.setRecipeCategoryId(ResourceLocation.tryParse("minecraft:crafting"));
        craftNode.setMachineIcon(ResourceLocation.tryParse("minecraft:crafting_table"));
        craftNode.getAvailableWorkstations().add(ResourceLocation.tryParse("minecraft:crafting_table"));
        craftNode.getAvailableWorkstations().add(ResourceLocation.tryParse("thermal:tinker_bench"));

        ApiMods.Adapter craftAdapter = ApiMods.getAdapterForNode(craftNode);
        Assertions.assertInstanceOf(com.gtceu.calcboard.CompatVanilla.class, craftAdapter);
        Assertions.assertEquals(ApiModelTypes.Energy.NONE, craftNode.getEnergyType());
        Assertions.assertFalse(com.gtceu.calcboard.CompatThermal.Augments.isThermalMachine(craftNode));
    }
}



