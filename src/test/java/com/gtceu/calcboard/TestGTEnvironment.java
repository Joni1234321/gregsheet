package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class TestGTEnvironment {

    public static final ResourceLocation DISTILLATION_TOWER_ID = ResourceLocation.tryParse("gtceu:distillation_tower");
    public static final ResourceLocation STEAM_TURBINE_ID = ResourceLocation.tryParse("gtceu:large_steam_turbine");
    public static final ResourceLocation STEAM_TURBINE_CAT = ResourceLocation.tryParse("gtceu:steam_turbine");
    public static final ResourceLocation GAS_TURBINE_ID = ResourceLocation.tryParse("gtceu:large_gas_turbine");
    public static final ResourceLocation GAS_TURBINE_CAT = ResourceLocation.tryParse("gtceu:gas_turbine");
    public static final ResourceLocation PLASMA_TURBINE_ID = ResourceLocation.tryParse("gtceu:large_plasma_turbine");
    public static final ResourceLocation PLASMA_TURBINE_CAT = ResourceLocation.tryParse("gtceu:plasma_turbine");
    public static final ResourceLocation EBF_ID = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
    public static final ResourceLocation ROTOR_CASING_MACHINE_ID = ResourceLocation.tryParse("gtceu:rotor_casing_machine");
    public static final ResourceLocation LFD_ID = ResourceLocation.tryParse("gtceu:large_fractionating_distillery");

    private TestGTEnvironment() {}

    public static void setupFullEnvironment() {
        ApiMods.init();
        ApiCatalogParts.Structures.clear();
        ApiCatalogCapabilities.getInstance().reset();
        ApiCatalogMultiblocks.reinitialize();

        TestMultiblockFixtures.initTestEnvironmentDefaults();
        registerSimulatedStructures();
        registerSimulatedCapabilities();
    }

    public static void tearDownEnvironment() {
        ApiCatalogParts.Structures.clear();
        ApiCatalogCapabilities.getInstance().reset();
        ApiCatalogMultiblocks.reinitialize();
        TestMultiblockFixtures.initTestEnvironmentDefaults();
        com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().reset();
    }

    private static void registerSimulatedStructures() {
        ApiCatalogParts.Structures.registerManualStructure(buildDistillationTowerDef());
        ApiCatalogParts.Structures.registerManualStructure(buildLargeSteamTurbineDef());
        ApiCatalogParts.Structures.registerManualStructure(buildLargeGasTurbineDef());
        ApiCatalogParts.Structures.registerManualStructure(buildLargePlasmaTurbineDef());
        ApiCatalogParts.Structures.registerManualStructure(buildEbfDef());
        ApiCatalogParts.Structures.registerManualStructure(buildRotorCasingMachineDef());

        ApiCatalogMultiblocks.registerMultiblock(DISTILLATION_TOWER_ID);
        ApiCatalogMultiblocks.registerBatchModeMultiblock(DISTILLATION_TOWER_ID);

        ApiCatalogParts.Structures.registerManualStructure(buildLfdDef());
        ApiCatalogMultiblocks.registerMultiblock(LFD_ID);
        ApiCatalogMultiblocks.registerParallelHatchController(LFD_ID);
    }

    private static ApiCatalogParts.StructureDef buildDistillationTowerDef() {
        List<ApiCatalogParts.StructurePart> parts = new ArrayList<>();
        parts.add(new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:clean_stainless_steel_casing"), "Clean Stainless Steel Casing", 48, ApiCatalogParts.Category.CASING));
        parts.add(new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:ev_energy_input_hatch"), "EV Energy Input Hatch", 1, ApiCatalogParts.Category.HATCH_BUS));
        parts.add(new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:maintenance_hatch"), "Maintenance Hatch", 1, ApiCatalogParts.Category.HATCH_BUS));
        parts.add(new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:ev_input_hatch"), "EV Input Hatch", 1, ApiCatalogParts.Category.HATCH_BUS));
        parts.add(new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:ev_output_hatch"), "EV Output Hatch", 11, ApiCatalogParts.Category.HATCH_BUS));
        parts.add(new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:ev_output_bus"), "EV Output Bus", 1, ApiCatalogParts.Category.HATCH_BUS));

        Set<String> abilities = Set.of("IMPORT_FLUIDS", "EXPORT_FLUIDS", "EXPORT_FLUIDS_1X", "EXPORT_ITEMS", "INPUT_ENERGY", "MAINTENANCE", "BATCH_MODE");
        Set<ResourceLocation> candidates = Set.of(
                ResourceLocation.tryParse("gtceu:clean_stainless_steel_casing"),
                ResourceLocation.tryParse("gtceu:ev_energy_input_hatch"),
                ResourceLocation.tryParse("gtceu:maintenance_hatch"),
                ResourceLocation.tryParse("gtceu:ev_input_hatch"),
                ResourceLocation.tryParse("gtceu:ev_output_hatch"),
                ResourceLocation.tryParse("gtceu:ev_output_bus")
        );

        return new ApiCatalogParts.StructureDef(
                DISTILLATION_TOWER_ID,
                "Distillation Tower",
                parts,
                0, 2, 0, 1, 1, 11, 1,
                abilities,
                candidates
        );
    }

    private static ApiCatalogParts.StructureDef buildLargeSteamTurbineDef() {
        List<ApiCatalogParts.StructurePart> parts = new ArrayList<>();
        parts.add(new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:turbine_casing"), "Turbine Casing", 24, ApiCatalogParts.Category.CASING));
        parts.add(new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:rotor_holder"), "Rotor Holder", 1, ApiCatalogParts.Category.OTHER));
        parts.add(new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:hv_dynamo_hatch"), "HV Dynamo Hatch", 1, ApiCatalogParts.Category.HATCH_BUS));
        parts.add(new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:maintenance_hatch"), "Maintenance Hatch", 1, ApiCatalogParts.Category.HATCH_BUS));

        Set<String> abilities = Set.of("ROTOR_HOLDER", "MAINTENANCE", "OUTPUT_ENERGY");
        Set<ResourceLocation> candidates = Set.of(
                ResourceLocation.tryParse("gtceu:turbine_casing"),
                ResourceLocation.tryParse("gtceu:rotor_holder"),
                ResourceLocation.tryParse("gtceu:hv_dynamo_hatch"),
                ResourceLocation.tryParse("gtceu:maintenance_hatch")
        );

        return new ApiCatalogParts.StructureDef(
                STEAM_TURBINE_ID,
                "Large Steam Turbine",
                parts,
                0, 1, 0, 0, 1, 1, 1,
                abilities,
                candidates
        );
    }

    private static ApiCatalogParts.StructureDef buildLargeGasTurbineDef() {
        return new ApiCatalogParts.StructureDef(
                GAS_TURBINE_ID,
                "Large Gas Turbine",
                List.of(),
                0, 1, 0, 0, 1, 1, 1,
                Set.of("ROTOR_HOLDER", "MAINTENANCE", "OUTPUT_ENERGY"),
                Set.of()
        );
    }

    private static ApiCatalogParts.StructureDef buildLargePlasmaTurbineDef() {
        return new ApiCatalogParts.StructureDef(
                PLASMA_TURBINE_ID,
                "Large Plasma Turbine",
                List.of(),
                0, 1, 0, 0, 1, 1, 1,
                Set.of("ROTOR_HOLDER", "MAINTENANCE", "OUTPUT_ENERGY"),
                Set.of()
        );
    }

    private static ApiCatalogParts.StructureDef buildEbfDef() {
        return new ApiCatalogParts.StructureDef(
                EBF_ID,
                "Electric Blast Furnace",
                List.of(),
                16, 2, 1, 1, 1, 1, 1,
                Set.of("HEATING_COILS", "IMPORT_ITEMS", "EXPORT_ITEMS", "IMPORT_FLUIDS", "EXPORT_FLUIDS", "INPUT_ENERGY", "MAINTENANCE", "MUFFLER", "PARALLEL_HATCH"),
                Set.of()
        );
    }

    private static ApiCatalogParts.StructureDef buildRotorCasingMachineDef() {
        return new ApiCatalogParts.StructureDef(
                ROTOR_CASING_MACHINE_ID,
                "Rotor Casing Machine",
                List.of(),
                0, 2, 1, 1, 0, 0, 1,
                Set.of("ROTOR_HOLDER", "INPUT_ENERGY", "MAINTENANCE"),
                Set.of()
        );
    }

    private static ApiCatalogParts.StructureDef buildLfdDef() {
        Set<String> abilities = Set.of("IMPORT_FLUIDS", "EXPORT_FLUIDS", "INPUT_ENERGY", "MAINTENANCE", "BATCH_MODE", "PARALLEL_HATCH");
        return new ApiCatalogParts.StructureDef(
                LFD_ID,
                "Large Fractionating Distillery",
                List.of(),
                0, 2, 1, 1, 1, 1, 1,
                abilities,
                Set.of()
        );
    }

    private static void registerSimulatedCapabilities() {
        ApiCatalogCapabilities matrix = ApiCatalogCapabilities.getInstance();
        matrix.registerMockCategory(
                DISTILLATION_TOWER_ID,
                List.of(DISTILLATION_TOWER_ID, LFD_ID),
                DISTILLATION_TOWER_ID,
                false, true, false, false, false, false, false, null, null, null, 0.0
        );
        matrix.registerMockCategory(
                STEAM_TURBINE_CAT,
                List.of(
                        ResourceLocation.tryParse("gtceu:lv_steam_turbine"),
                        ResourceLocation.tryParse("gtceu:mv_steam_turbine"),
                        ResourceLocation.tryParse("gtceu:hv_steam_turbine"),
                        STEAM_TURBINE_ID
                ),
                STEAM_TURBINE_ID,
                false, true, false, true, false, false, false, null, null, ApiModelTypes.Voltage.HV, 1024.0
        );
        matrix.registerMockCategory(
                GAS_TURBINE_CAT,
                List.of(
                        ResourceLocation.tryParse("gtceu:mv_gas_turbine"),
                        ResourceLocation.tryParse("gtceu:hv_gas_turbine"),
                        ResourceLocation.tryParse("gtceu:ev_gas_turbine"),
                        GAS_TURBINE_ID
                ),
                GAS_TURBINE_ID,
                false, true, false, true, false, false, false, null, null, ApiModelTypes.Voltage.EV, 4096.0
        );
        matrix.registerMockCategory(
                PLASMA_TURBINE_CAT,
                List.of(
                        ResourceLocation.tryParse("gtceu:iv_plasma_turbine"),
                        ResourceLocation.tryParse("gtceu:luv_plasma_turbine"),
                        ResourceLocation.tryParse("gtceu:zpm_plasma_turbine"),
                        PLASMA_TURBINE_ID
                ),
                PLASMA_TURBINE_ID,
                false, true, false, true, false, false, false, null, null, ApiModelTypes.Voltage.IV, 16384.0
        );
    }

    public static ApiModelNode createDistillationTowerNode() {
        ApiModelNode node = ApiModelNode.create(DISTILLATION_TOWER_ID, "Distillation Tower (Crude Oil)", 320.0, 64.0, ApiModelTypes.Voltage.MV);
        node.setRecipeCategoryId(DISTILLATION_TOWER_ID);
        node.setMultiblock(true);
        node.setGenerator(false);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        return node;
    }

    public static ApiModelNode createLargeSteamTurbineNode() {
        ApiModelNode node = ApiModelNode.create(STEAM_TURBINE_ID, "Large Steam Turbine", 20.0, 1024.0, ApiModelTypes.Voltage.HV);
        node.setRecipeCategoryId(STEAM_TURBINE_CAT);
        node.setMultiblock(true);
        node.setGenerator(true);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        return node;
    }

    public static ApiModelNode createRotorCasingMachineNode() {
        ApiModelNode node = ApiModelNode.create(ROTOR_CASING_MACHINE_ID, "Rotor Casing Machine", 100.0, 128.0, ApiModelTypes.Voltage.MV);
        node.setRecipeCategoryId(ROTOR_CASING_MACHINE_ID);
        node.setMultiblock(true);
        node.setGenerator(false);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        return node;
    }
}
