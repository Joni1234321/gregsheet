package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;

/**
 * Test mock fixtures and helpers for registering multiblock capabilities
 * in headless JUnit test environments without a live Minecraft/GTCEu runtime.
 */
public final class TestMultiblockFixtures {

    private TestMultiblockFixtures() {}

    public static void initTestEnvironmentDefaults() {
        initTurbineDefaults();
        initCoilDefaults();
        initStandardMultiblockDefaults();
        initSteamMultiblockDefaults();
        initThreadingMultiblockDefaults();
    }

    private static void initTurbineDefaults() {
        ResourceLocation lst1 = ResourceLocation.tryParse("gtceu:large_steam_turbine");
        ResourceLocation lst2 = ResourceLocation.tryParse("gtceu:steam_large_turbine");
        ResourceLocation lgt1 = ResourceLocation.tryParse("gtceu:large_gas_turbine");
        ResourceLocation lgt2 = ResourceLocation.tryParse("gtceu:gas_large_turbine");
        ResourceLocation lpt1 = ResourceLocation.tryParse("gtceu:large_plasma_turbine");
        ResourceLocation lpt2 = ResourceLocation.tryParse("gtceu:plasma_large_turbine");
        ResourceLocation spt = ResourceLocation.tryParse("gtceu:supreme_plasma_turbine");
        ResourceLocation sptStart = ResourceLocation.tryParse("start_core:supreme_plasma_turbine");
        ResourceLocation npt = ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine");
        ResourceLocation nptStart = ResourceLocation.tryParse("start_core:nyinsane_plasma_turbine");
        ResourceLocation plasmaGen = ResourceLocation.tryParse("gtceu:plasma_generator");

        ResourceLocation st = ResourceLocation.tryParse("gtceu:steam_turbine");
        ResourceLocation gt = ResourceLocation.tryParse("gtceu:gas_turbine");
        ResourceLocation pt = ResourceLocation.tryParse("gtceu:plasma_turbine");

        ApiCatalogMultiblocks.registerTurbine(lst1, st, ApiModelTypes.Voltage.HV, 1024.0);
        ApiCatalogMultiblocks.registerTurbine(lst2, st, ApiModelTypes.Voltage.HV, 1024.0);
        ApiCatalogMultiblocks.registerTurbine(null, ResourceLocation.tryParse("gtceu:steam_turbine_superheated"), ApiModelTypes.Voltage.HV, 1024.0);
        ApiCatalogMultiblocks.registerTurbine(lgt1, gt, ApiModelTypes.Voltage.EV, 4096.0);
        ApiCatalogMultiblocks.registerTurbine(lgt2, gt, ApiModelTypes.Voltage.EV, 4096.0);
        ApiCatalogMultiblocks.registerTurbine(lpt1, pt, ApiModelTypes.Voltage.IV, 16384.0);
        ApiCatalogMultiblocks.registerTurbine(lpt2, pt, ApiModelTypes.Voltage.IV, 16384.0);
        ApiCatalogMultiblocks.registerTurbine(null, plasmaGen, ApiModelTypes.Voltage.IV, 16384.0);
        ApiCatalogMultiblocks.registerTurbine(spt, null, ApiModelTypes.Voltage.IV, 98304.0);
        ApiCatalogMultiblocks.registerTurbine(sptStart, null, ApiModelTypes.Voltage.IV, 98304.0);
        ApiCatalogMultiblocks.registerTurbine(npt, null, ApiModelTypes.Voltage.IV, 196608.0);
        ApiCatalogMultiblocks.registerTurbine(nptStart, null, ApiModelTypes.Voltage.IV, 196608.0);

        ApiCatalogMultiblocks.registerLaserHatchController(spt);
        ApiCatalogMultiblocks.registerLaserHatchController(sptStart);
        ApiCatalogMultiblocks.registerLaserHatchController(npt);
        ApiCatalogMultiblocks.registerLaserHatchController(nptStart);
        ApiCatalogMultiblocks.registerDefaultParallel(spt, 6);
        ApiCatalogMultiblocks.registerDefaultParallel(sptStart, 6);
        ApiCatalogMultiblocks.registerDefaultParallel(npt, 12);
        ApiCatalogMultiblocks.registerDefaultParallel(nptStart, 12);
    }

    private static void initCoilDefaults() {
        ResourceLocation lcr = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ResourceLocation ecr = ResourceLocation.tryParse("gtceu:extreme_chemical_reactor");
        ResourceLocation icr = ResourceLocation.tryParse("gtceu:incomprehensible_chemical_reactor");
        ResourceLocation cr = ResourceLocation.tryParse("gtceu:chemical_reactor");
        ResourceLocation ebf = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ResourceLocation pyrolyse = ResourceLocation.tryParse("gtceu:pyrolyse_oven");
        ResourceLocation cracker = ResourceLocation.tryParse("gtceu:cracker");
        ResourceLocation multiSmelter = ResourceLocation.tryParse("gtceu:multi_smelter");

        ApiCatalogMultiblocks.registerCoilMultiblock(lcr, cr);
        ApiCatalogMultiblocks.registerCoilMultiblock(ecr, cr);
        ApiCatalogMultiblocks.registerCoilMultiblock(icr, cr);
        ApiCatalogMultiblocks.registerCoilMultiblock(ebf, ebf);
        ApiCatalogMultiblocks.registerCoilMultiblock(pyrolyse, pyrolyse);
        ApiCatalogMultiblocks.registerCoilMultiblock(cracker, cracker);
        ApiCatalogMultiblocks.registerCoilMultiblock(multiSmelter, multiSmelter);

        ResourceLocation rhf = ResourceLocation.tryParse("gtceu:mega_blast_furnace");
        ResourceLocation rhfAlt = ResourceLocation.tryParse("gtceu:rotary_hearth_furnace");
        ResourceLocation rhfStart = ResourceLocation.tryParse("start_core:rotary_hearth_furnace");
        ResourceLocation hif = ResourceLocation.tryParse("gtceu:hardened_industrial_furnace");
        ResourceLocation hifStart = ResourceLocation.tryParse("start_core:hardened_industrial_furnace");
        ResourceLocation chef = ResourceLocation.tryParse("gtceu:catalytic_hellfire_energized_furnace");
        ResourceLocation chefStart = ResourceLocation.tryParse("start_core:catalytic_hellfire_energized_furnace");

        ResourceLocation abs = ResourceLocation.tryParse("gtceu:alloy_blast_smelter");
        ResourceLocation superAbs = ResourceLocation.tryParse("gtceu:super_abs");
        ResourceLocation megaAbs = ResourceLocation.tryParse("gtceu:mega_abs");
        ResourceLocation ultimateAbs = ResourceLocation.tryParse("gtceu:ultimate_abs");
        ResourceLocation superCracker = ResourceLocation.tryParse("gtceu:super_cracker");
        ResourceLocation superCrackerStart = ResourceLocation.tryParse("start_core:super_cracker");

        ApiCatalogMultiblocks.registerCoilMultiblock(abs, abs);
        ApiCatalogMultiblocks.registerCoilMultiblock(superAbs, abs);
        ApiCatalogMultiblocks.registerCoilMultiblock(megaAbs, abs);
        ApiCatalogMultiblocks.registerCoilMultiblock(ultimateAbs, abs);
        ApiCatalogMultiblocks.registerCoilMultiblock(superCracker, cracker);
        ApiCatalogMultiblocks.registerCoilMultiblock(superCrackerStart, cracker);

        ApiCatalogMultiblocks.registerCoilMultiblock(rhf, ebf);
        ApiCatalogMultiblocks.registerCoilMultiblock(rhfAlt, ebf);
        ApiCatalogMultiblocks.registerCoilMultiblock(rhfStart, ebf);
        ApiCatalogMultiblocks.registerCoilMultiblock(hif, ebf);
        ApiCatalogMultiblocks.registerCoilMultiblock(hifStart, ebf);
        ApiCatalogMultiblocks.registerCoilMultiblock(chef, ebf);
        ApiCatalogMultiblocks.registerCoilMultiblock(chefStart, ebf);
    }

    private static void initStandardMultiblockDefaults() {
        ResourceLocation lcr = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
        ResourceLocation ecr = ResourceLocation.tryParse("gtceu:extreme_chemical_reactor");
        ResourceLocation icr = ResourceLocation.tryParse("gtceu:incomprehensible_chemical_reactor");
        ResourceLocation ebf = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ResourceLocation rhf = ResourceLocation.tryParse("gtceu:mega_blast_furnace");
        ResourceLocation rhfAlt = ResourceLocation.tryParse("gtceu:rotary_hearth_furnace");
        ResourceLocation rhfStart = ResourceLocation.tryParse("start_core:rotary_hearth_furnace");
        ResourceLocation hif = ResourceLocation.tryParse("gtceu:hardened_industrial_furnace");
        ResourceLocation hifStart = ResourceLocation.tryParse("start_core:hardened_industrial_furnace");
        ResourceLocation chef = ResourceLocation.tryParse("gtceu:catalytic_hellfire_energized_furnace");
        ResourceLocation chefStart = ResourceLocation.tryParse("start_core:catalytic_hellfire_energized_furnace");
        ResourceLocation pyrolyse = ResourceLocation.tryParse("gtceu:pyrolyse_oven");
        ResourceLocation cracker = ResourceLocation.tryParse("gtceu:cracker");
        ResourceLocation multiSmelter = ResourceLocation.tryParse("gtceu:multi_smelter");
        ResourceLocation abs = ResourceLocation.tryParse("gtceu:alloy_blast_smelter");
        ResourceLocation superAbs = ResourceLocation.tryParse("gtceu:super_abs");
        ResourceLocation megaAbs = ResourceLocation.tryParse("gtceu:mega_abs");
        ResourceLocation ultimateAbs = ResourceLocation.tryParse("gtceu:ultimate_abs");
        ResourceLocation superCracker = ResourceLocation.tryParse("gtceu:super_cracker");
        ResourceLocation superCrackerStart = ResourceLocation.tryParse("start_core:super_cracker");

        ApiCatalogMultiblocks.registerMultiblock(lcr);
        ApiCatalogMultiblocks.registerMultiblock(ecr);
        ApiCatalogMultiblocks.registerMultiblock(icr);
        ApiCatalogMultiblocks.registerMultiblock(ebf);
        ApiCatalogMultiblocks.registerMultiblock(rhf);
        ApiCatalogMultiblocks.registerMultiblock(rhfAlt);
        ApiCatalogMultiblocks.registerMultiblock(rhfStart);
        ApiCatalogMultiblocks.registerMultiblock(hif);
        ApiCatalogMultiblocks.registerMultiblock(hifStart);
        ApiCatalogMultiblocks.registerMultiblock(chef);
        ApiCatalogMultiblocks.registerMultiblock(chefStart);
        ApiCatalogMultiblocks.registerMultiblock(pyrolyse);
        ApiCatalogMultiblocks.registerMultiblock(cracker);
        ApiCatalogMultiblocks.registerMultiblock(multiSmelter);
        ApiCatalogMultiblocks.registerMultiblock(abs);
        ApiCatalogMultiblocks.registerMultiblock(superAbs);
        ApiCatalogMultiblocks.registerMultiblock(megaAbs);
        ApiCatalogMultiblocks.registerMultiblock(ultimateAbs);
        ApiCatalogMultiblocks.registerMultiblock(superCracker);
        ApiCatalogMultiblocks.registerMultiblock(superCrackerStart);
        ApiCatalogMultiblocks.registerMultiblock(ResourceLocation.tryParse("gtceu:large_macerator"));

        ApiCatalogMultiblocks.registerParallelHatchController(lcr);
        ApiCatalogMultiblocks.registerParallelHatchController(ecr);
        ApiCatalogMultiblocks.registerParallelHatchController(icr);
        ApiCatalogMultiblocks.registerParallelHatchController(rhf);
        ApiCatalogMultiblocks.registerParallelHatchController(rhfAlt);
        ApiCatalogMultiblocks.registerParallelHatchController(rhfStart);
        ApiCatalogMultiblocks.registerParallelHatchController(hif);
        ApiCatalogMultiblocks.registerParallelHatchController(hifStart);
        ApiCatalogMultiblocks.registerParallelHatchController(chef);
        ApiCatalogMultiblocks.registerParallelHatchController(chefStart);
        ApiCatalogMultiblocks.registerParallelHatchController(megaAbs);
        ApiCatalogMultiblocks.registerParallelHatchController(ultimateAbs);
        ApiCatalogMultiblocks.registerParallelHatchController(ResourceLocation.tryParse("gtceu:processing_array"));
        ApiCatalogMultiblocks.registerParallelHatchController(ResourceLocation.tryParse("start_core:star_forge"));
        ApiCatalogMultiblocks.registerParallelHatchController(ResourceLocation.tryParse("start_core:supreme_assembly_line"));

        ApiCatalogMultiblocks.registerBatchModeMultiblock(lcr);
        ApiCatalogMultiblocks.registerBatchModeMultiblock(ecr);
        ApiCatalogMultiblocks.registerBatchModeMultiblock(icr);
        ApiCatalogMultiblocks.registerBatchModeMultiblock(superAbs);
        ApiCatalogMultiblocks.registerBatchModeMultiblock(megaAbs);
        ApiCatalogMultiblocks.registerBatchModeMultiblock(ultimateAbs);


        ApiCatalogMultiblocks.registerThroughputBoostingMultiblock(pyrolyse);
        ApiCatalogMultiblocks.registerThroughputBoostingMultiblock(superAbs);
        ApiCatalogMultiblocks.registerThroughputBoostingMultiblock(ultimateAbs);
        ApiCatalogMultiblocks.registerThroughputBoostingMultiblock(superCracker);
        ApiCatalogMultiblocks.registerThroughputBoostingMultiblock(superCrackerStart);
        ApiCatalogMultiblocks.registerThroughputBoostingMultiblock(ResourceLocation.tryParse("gtceu:mega_electric_blast_furnace"));
        ApiCatalogMultiblocks.registerBulkProcessingMultiblock(ultimateAbs);
        ResourceLocation largeAutoclave = ResourceLocation.tryParse("gtceu:large_autoclave");
        ApiCatalogMultiblocks.registerMultiblock(largeAutoclave);
        ApiCatalogMultiblocks.registerOverpressureMultiblock(largeAutoclave);

        ResourceLocation hellforge = ResourceLocation.tryParse("start_core:hellforge");
        ResourceLocation fornax = ResourceLocation.tryParse("start_core:fornaxs_infernal_rotary_engine");
        ApiCatalogMultiblocks.registerMultiblock(hellforge);
        ApiCatalogMultiblocks.registerMultiblock(fornax);
        ApiCatalogMultiblocks.registerThroughputBoostingMultiblock(fornax);
    }

    private static void initSteamMultiblockDefaults() {
        ApiCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_grinder"), 8);
        ApiCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_oven"), 8);
        ApiCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_compressor"), 8);
        ApiCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_ore_factory"), 6);
        ApiCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_hammer"), 8);
        ApiCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_alloy_smelter"), 8);
        ApiCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_purifier"), 8);
        ApiCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_rock_breaker"), 8);
        ApiCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_kiln"), 8);
    }

    private static void initThreadingMultiblockDefaults() {
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:fermenting_arboreal_rejuvenation_monstrosity"), 8);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:multithreaded_component_synthesis_forge"), 24);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:aqueous_transformation_processing_center"), 8);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:ascendant_engraving_matrix"), 9);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:byteforce_unified_incomparable_logistics_depot"), 12);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:electro_magnetic_material_ripper"), 10);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:gravitational_compression_chamber"), 12);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:material_annihilation_array"), 8);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:molecular_inducing_xanadu"), 8);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:subatomic_particle_lattice_isolation_terminal"), 12);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:superior_particulate_isolation_nexus"), 8);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:yielding_excression_advanced_seperation_transformator"), 8);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("start:threading_processing_plant"), 8);
        ApiCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("start_core:threading_processing_plant"), 8);

        for (String idStr : new String[]{
                "gtceu:fermenting_arboreal_rejuvenation_monstrosity",
                "gtceu:multithreaded_component_synthesis_forge",
                "gtceu:aqueous_transformation_processing_center",
                "gtceu:ascendant_engraving_matrix",
                "gtceu:byteforce_unified_incomparable_logistics_depot",
                "gtceu:electro_magnetic_material_ripper",
                "gtceu:gravitational_compression_chamber",
                "gtceu:material_annihilation_array",
                "gtceu:molecular_inducing_xanadu",
                "gtceu:subatomic_particle_lattice_isolation_terminal",
                "gtceu:superior_particulate_isolation_nexus",
                "gtceu:yielding_excression_advanced_seperation_transformator"
        }) {
            ResourceLocation rl = ResourceLocation.tryParse(idStr);
            ApiCatalogMultiblocks.registerMultiblock(rl);
            ApiCatalogMultiblocks.registerParallelHatchController(rl);
            ApiCatalogMultiblocks.registerBatchModeController(rl);
        }
    }
}
