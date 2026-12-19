package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class SteamHatchIsolationTest {

    private static final CompatGregtech ADAPTER = new CompatGregtech();

    @BeforeAll
    public static void setUp() {
        // Register Steam Grinder definition with strict PartAbilities and candidateBlocks
        ResourceLocation steamGrinderId = ResourceLocation.tryParse("gtceu:steam_grinder");
        List<ApiCatalogParts.StructurePart> steamParts = List.of(
                new ApiCatalogParts.StructurePart(steamGrinderId, "Steam Grinder", 1, ApiCatalogParts.Category.CONTROLLER),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:treated_wood_machine_casing"), "Treated Wood Casing", 20, ApiCatalogParts.Category.CASING),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lp_steam_input_bus"), "LP Steam Input Bus", 1, ApiCatalogParts.Category.HATCH_BUS),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lp_steam_output_bus"), "LP Steam Output Bus", 1, ApiCatalogParts.Category.HATCH_BUS),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lp_steam_input_hatch"), "LP Steam Input Hatch", 1, ApiCatalogParts.Category.HATCH_BUS)
        );

        ApiCatalogParts.StructureDef steamGrinderDef = new ApiCatalogParts.StructureDef(
                steamGrinderId,
                "Steam Grinder",
                steamParts,
                0, // coil
                0, // energy
                1, // in bus
                1, // out bus
                1, // in hatch
                0, // out hatch
                0, // maint
                Set.of("STEAM_IMPORT_ITEMS", "STEAM_EXPORT_ITEMS", "STEAM_IMPORT_FLUIDS"),
                Set.of(
                        ResourceLocation.tryParse("gtceu:treated_wood_machine_casing"),
                        ResourceLocation.tryParse("gtceu:lp_steam_input_bus"),
                        ResourceLocation.tryParse("gtceu:hp_steam_input_bus"),
                        ResourceLocation.tryParse("gtceu:lp_steam_output_bus"),
                        ResourceLocation.tryParse("gtceu:hp_steam_output_bus"),
                        ResourceLocation.tryParse("gtceu:lp_steam_input_hatch"),
                        ResourceLocation.tryParse("gtceu:hp_steam_input_hatch")
                )
        );
        ApiCatalogParts.Structures.registerManualStructure(steamGrinderDef);

        // Register Large Chemical Reactor definition (electric multiblock)
        ResourceLocation lcrId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        List<ApiCatalogParts.StructurePart> lcrParts = List.of(
                new ApiCatalogParts.StructurePart(lcrId, "Large Chemical Reactor", 1, ApiCatalogParts.Category.CONTROLLER),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:inert_machine_casing"), "Inert Casing", 20, ApiCatalogParts.Category.CASING),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lv_input_bus"), "LV Input Bus", 1, ApiCatalogParts.Category.HATCH_BUS),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lv_output_bus"), "LV Output Bus", 1, ApiCatalogParts.Category.HATCH_BUS),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:lv_energy_input_hatch"), "LV Energy Hatch", 1, ApiCatalogParts.Category.HATCH_BUS),
                new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:maintenance_hatch"), "Maintenance Hatch", 1, ApiCatalogParts.Category.HATCH_BUS)
        );

        ApiCatalogParts.StructureDef lcrDef = new ApiCatalogParts.StructureDef(
                lcrId,
                "Large Chemical Reactor",
                lcrParts,
                1, // coil
                1, // energy
                1, // in bus
                1, // out bus
                1, // in hatch
                1, // out hatch
                1, // maint
                Set.of("IMPORT_ITEMS", "EXPORT_ITEMS", "IMPORT_FLUIDS", "EXPORT_FLUIDS", "INPUT_ENERGY", "MAINTENANCE", "PARALLEL_HATCH"),
                Set.of(
                        ResourceLocation.tryParse("gtceu:inert_machine_casing"),
                        ResourceLocation.tryParse("gtceu:lv_input_bus"),
                        ResourceLocation.tryParse("gtceu:lv_output_bus"),
                        ResourceLocation.tryParse("gtceu:lv_input_hatch"),
                        ResourceLocation.tryParse("gtceu:lv_output_hatch"),
                        ResourceLocation.tryParse("gtceu:lv_energy_input_hatch"),
                        ResourceLocation.tryParse("gtceu:maintenance_hatch")
                )
        );
        ApiCatalogParts.Structures.registerManualStructure(lcrDef);
    }

    @Test
    @DisplayName("Steam Grinder strictly accepts only steam buses/hatches and rejects electric hatches")
    public void testSteamGrinderHatchIsolation() {
        ApiModelNode steamNode = ApiModelNode.create("Steam Grinder Recipe", 100.0, 10.0, ApiModelTypes.Voltage.ULV);
        steamNode.setMultiblock(true);
        steamNode.setMachineIcon(ResourceLocation.tryParse("gtceu:steam_grinder"));
        steamNode.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);

        // Discovery collector
        List<com.gtceu.calcboard.ApiCatalogAddon> allHatches = new ArrayList<>();
        CompatGregtechHatches.Hatches.discoverGTCEuHatches(allHatches);

        CompatGregtechAddons.Hatch steamInBus = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().contains("steam_input_bus"))
                .findFirst().orElseThrow();
        CompatGregtechAddons.Hatch steamOutBus = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().contains("steam_output_bus"))
                .findFirst().orElseThrow();
        CompatGregtechAddons.Hatch steamInHatch = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().contains("steam_input_hatch") || h.getId().contains("steam_hatch"))
                .findFirst().orElseThrow();

        CompatGregtechAddons.Hatch lvInBus = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().equals("gtceu:lv_input_bus"))
                .findFirst().orElseThrow();
        CompatGregtechAddons.Hatch lvOutBus = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().equals("gtceu:lv_output_bus"))
                .findFirst().orElseThrow();
        CompatGregtechAddons.Hatch meDualHatch = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().contains("me_dual"))
                .findFirst().orElseThrow();

        CompatGregtechAddons.EnergyHatch lvEnergyHatch = new CompatGregtechAddons.EnergyHatch("gtceu:lv_energy_input_hatch", "LV Energy Hatch", "",
                ResourceLocation.tryParse("gtceu:lv_energy_input_hatch"), ApiModelTypes.Voltage.LV, 2, false, false, false);
        ApiCatalogAddon maintHatch = new ApiCatalogAddon("gtceu:maintenance_hatch", "Maintenance Hatch", ApiCatalogAddon.Category.MAINTENANCE, "",
                ResourceLocation.tryParse("gtceu:maintenance_hatch"));
        CompatGregtechAddons.ParallelHatch parallelHatch = new CompatGregtechAddons.ParallelHatch("gtceu:parallel_hatch", "Parallel Hatch", "",
                ResourceLocation.tryParse("gtceu:parallel_hatch"), 4, false);

        // 1. Steam hatches MUST be compatible
        assertTrue(ADAPTER.isAddonCompatible(steamNode, steamInBus), "Steam In Bus should be compatible with Steam Grinder");
        assertTrue(ADAPTER.isAddonCompatible(steamNode, steamOutBus), "Steam Out Bus should be compatible with Steam Grinder");
        assertTrue(ADAPTER.isAddonCompatible(steamNode, steamInHatch), "Steam In Hatch should be compatible with Steam Grinder");

        // 2. Electric hatches MUST be strictly rejected
        assertFalse(ADAPTER.isAddonCompatible(steamNode, lvInBus), "Electric LV In Bus must be rejected by Steam Grinder");
        assertFalse(ADAPTER.isAddonCompatible(steamNode, lvOutBus), "Electric LV Out Bus must be rejected by Steam Grinder");
        assertFalse(ADAPTER.isAddonCompatible(steamNode, meDualHatch), "ME Dual Hatch must be rejected by Steam Grinder");
        assertFalse(ADAPTER.isAddonCompatible(steamNode, lvEnergyHatch), "Energy Hatch must be rejected by Steam Grinder");
        assertFalse(ADAPTER.isAddonCompatible(steamNode, maintHatch), "Maintenance Hatch must be rejected by Steam Grinder");
        assertFalse(ADAPTER.isAddonCompatible(steamNode, parallelHatch), "Parallel Hatch must be rejected by Steam Grinder");

        // 3. Category capability deduction check
        List<ApiCatalogAddon.Category> applicableCategories = ADAPTER.getApplicableAddonCategories(steamNode);
        assertTrue(applicableCategories.contains(ApiCatalogAddon.Category.HATCH_BUS), "Steam Grinder should have HATCH_BUS category");
        assertFalse(applicableCategories.contains(ApiCatalogAddon.Category.ENERGY_HATCH), "Steam Grinder should NOT have ENERGY_HATCH category");
        assertFalse(applicableCategories.contains(ApiCatalogAddon.Category.PARALLEL), "Steam Grinder should NOT have PARALLEL category");
        assertFalse(applicableCategories.contains(ApiCatalogAddon.Category.MAINTENANCE), "Steam Grinder should NOT have MAINTENANCE category");
    }

    @Test
    @DisplayName("Electric Large Chemical Reactor accepts electric hatches and rejects steam hatches")
    public void testElectricMultiblockHatchIsolation() {
        ApiModelNode lcrNode = ApiModelNode.create("LCR Recipe", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        lcrNode.setMultiblock(true);
        lcrNode.setMachineIcon(ResourceLocation.tryParse("gtceu:large_chemical_reactor"));
        lcrNode.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);

        List<com.gtceu.calcboard.ApiCatalogAddon> allHatches = new ArrayList<>();
        CompatGregtechHatches.Hatches.discoverGTCEuHatches(allHatches);

        CompatGregtechAddons.Hatch steamInBus = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().contains("steam_input_bus"))
                .findFirst().orElseThrow();
        CompatGregtechAddons.Hatch lvInBus = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().equals("gtceu:lv_input_bus"))
                .findFirst().orElseThrow();
        CompatGregtechAddons.Hatch meDualHatch = (CompatGregtechAddons.Hatch) allHatches.stream()
                .filter(h -> h.getId().contains("me_dual"))
                .findFirst().orElseThrow();

        // 1. Electric hatches compatible
        assertTrue(ADAPTER.isAddonCompatible(lcrNode, lvInBus), "LV In Bus should be compatible with LCR");
        assertTrue(ADAPTER.isAddonCompatible(lcrNode, meDualHatch), "ME Dual Hatch should be compatible with LCR");

        // 2. Steam hatches rejected
        assertFalse(ADAPTER.isAddonCompatible(lcrNode, steamInBus), "Steam In Bus must be rejected by LCR");

        // 3. Category checks
        List<ApiCatalogAddon.Category> applicableCategories = ADAPTER.getApplicableAddonCategories(lcrNode);
        assertTrue(applicableCategories.contains(ApiCatalogAddon.Category.HATCH_BUS));
        assertTrue(applicableCategories.contains(ApiCatalogAddon.Category.ENERGY_HATCH));
        assertTrue(applicableCategories.contains(ApiCatalogAddon.Category.PARALLEL));
        assertTrue(applicableCategories.contains(ApiCatalogAddon.Category.MAINTENANCE));
    }
}



