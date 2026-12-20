package com.gtceu.calcboard;
import com.gtceu.calcboard.core.*;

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

        CoreCatalogMultiblocks.registerTurbine(lst1, st, CoreModelTypes.Voltage.HV, 1024.0);
        CoreCatalogMultiblocks.registerTurbine(lst2, st, CoreModelTypes.Voltage.HV, 1024.0);
        CoreCatalogMultiblocks.registerTurbine(null, ResourceLocation.tryParse("gtceu:steam_turbine_superheated"), CoreModelTypes.Voltage.HV, 1024.0);
        CoreCatalogMultiblocks.registerTurbine(lgt1, gt, CoreModelTypes.Voltage.EV, 4096.0);
        CoreCatalogMultiblocks.registerTurbine(lgt2, gt, CoreModelTypes.Voltage.EV, 4096.0);
        CoreCatalogMultiblocks.registerTurbine(lpt1, pt, CoreModelTypes.Voltage.IV, 16384.0);
        CoreCatalogMultiblocks.registerTurbine(lpt2, pt, CoreModelTypes.Voltage.IV, 16384.0);
        CoreCatalogMultiblocks.registerTurbine(null, plasmaGen, CoreModelTypes.Voltage.IV, 16384.0);
        CoreCatalogMultiblocks.registerTurbine(spt, null, CoreModelTypes.Voltage.IV, 98304.0);
        CoreCatalogMultiblocks.registerTurbine(sptStart, null, CoreModelTypes.Voltage.IV, 98304.0);
        CoreCatalogMultiblocks.registerTurbine(npt, null, CoreModelTypes.Voltage.IV, 196608.0);
        CoreCatalogMultiblocks.registerTurbine(nptStart, null, CoreModelTypes.Voltage.IV, 196608.0);

        CoreCatalogMultiblocks.registerLaserHatchMultiblock(spt);
        CoreCatalogMultiblocks.registerLaserHatchMultiblock(sptStart);
        CoreCatalogMultiblocks.registerLaserHatchMultiblock(npt);
        CoreCatalogMultiblocks.registerLaserHatchMultiblock(nptStart);
        CoreCatalogMultiblocks.registerDefaultParallel(spt, 6);
        CoreCatalogMultiblocks.registerDefaultParallel(sptStart, 6);
        CoreCatalogMultiblocks.registerDefaultParallel(npt, 12);
        CoreCatalogMultiblocks.registerDefaultParallel(nptStart, 12);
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

        CoreCatalogMultiblocks.registerCoilMultiblock(lcr, cr);
        CoreCatalogMultiblocks.registerCoilMultiblock(ecr, cr);
        CoreCatalogMultiblocks.registerCoilMultiblock(icr, cr);
        CoreCatalogMultiblocks.registerCoilMultiblock(ebf, ebf);
        CoreCatalogMultiblocks.registerCoilMultiblock(pyrolyse, pyrolyse);
        CoreCatalogMultiblocks.registerCoilMultiblock(cracker, cracker);
        CoreCatalogMultiblocks.registerCoilMultiblock(multiSmelter, multiSmelter);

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

        CoreCatalogMultiblocks.registerCoilMultiblock(abs, abs);
        CoreCatalogMultiblocks.registerCoilMultiblock(superAbs, abs);
        CoreCatalogMultiblocks.registerCoilMultiblock(megaAbs, abs);
        CoreCatalogMultiblocks.registerCoilMultiblock(ultimateAbs, abs);
        CoreCatalogMultiblocks.registerCoilMultiblock(superCracker, cracker);
        CoreCatalogMultiblocks.registerCoilMultiblock(superCrackerStart, cracker);

        CoreCatalogMultiblocks.registerCoilMultiblock(rhf, ebf);
        CoreCatalogMultiblocks.registerCoilMultiblock(rhfAlt, ebf);
        CoreCatalogMultiblocks.registerCoilMultiblock(rhfStart, ebf);
        CoreCatalogMultiblocks.registerCoilMultiblock(hif, ebf);
        CoreCatalogMultiblocks.registerCoilMultiblock(hifStart, ebf);
        CoreCatalogMultiblocks.registerCoilMultiblock(chef, ebf);
        CoreCatalogMultiblocks.registerCoilMultiblock(chefStart, ebf);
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

        CoreCatalogMultiblocks.registerMultiblock(lcr);
        CoreCatalogMultiblocks.registerMultiblock(ecr);
        CoreCatalogMultiblocks.registerMultiblock(icr);
        CoreCatalogMultiblocks.registerMultiblock(ebf);
        CoreCatalogMultiblocks.registerMultiblock(rhf);
        CoreCatalogMultiblocks.registerMultiblock(rhfAlt);
        CoreCatalogMultiblocks.registerMultiblock(rhfStart);
        CoreCatalogMultiblocks.registerMultiblock(hif);
        CoreCatalogMultiblocks.registerMultiblock(hifStart);
        CoreCatalogMultiblocks.registerMultiblock(chef);
        CoreCatalogMultiblocks.registerMultiblock(chefStart);
        CoreCatalogMultiblocks.registerMultiblock(pyrolyse);
        CoreCatalogMultiblocks.registerMultiblock(cracker);
        CoreCatalogMultiblocks.registerMultiblock(multiSmelter);
        CoreCatalogMultiblocks.registerMultiblock(abs);
        CoreCatalogMultiblocks.registerMultiblock(superAbs);
        CoreCatalogMultiblocks.registerMultiblock(megaAbs);
        CoreCatalogMultiblocks.registerMultiblock(ultimateAbs);
        CoreCatalogMultiblocks.registerMultiblock(superCracker);
        CoreCatalogMultiblocks.registerMultiblock(superCrackerStart);
        CoreCatalogMultiblocks.registerMultiblock(ResourceLocation.tryParse("gtceu:large_macerator"));

        CoreCatalogMultiblocks.registerParallelHatchMultiblock(lcr);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(ecr);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(icr);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(rhf);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(rhfAlt);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(rhfStart);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(hif);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(hifStart);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(chef);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(chefStart);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(megaAbs);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(ultimateAbs);
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(ResourceLocation.tryParse("gtceu:processing_array"));
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(ResourceLocation.tryParse("start_core:star_forge"));
        CoreCatalogMultiblocks.registerParallelHatchMultiblock(ResourceLocation.tryParse("start_core:supreme_assembly_line"));

        CoreCatalogMultiblocks.registerBatchModeMultiblock(lcr);
        CoreCatalogMultiblocks.registerBatchModeMultiblock(ecr);
        CoreCatalogMultiblocks.registerBatchModeMultiblock(icr);
        CoreCatalogMultiblocks.registerBatchModeMultiblock(superAbs);
        CoreCatalogMultiblocks.registerBatchModeMultiblock(megaAbs);
        CoreCatalogMultiblocks.registerBatchModeMultiblock(ultimateAbs);


        CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(pyrolyse);
        CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(superAbs);
        CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(ultimateAbs);
        CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(superCracker);
        CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(superCrackerStart);
        CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(ResourceLocation.tryParse("gtceu:mega_electric_blast_furnace"));
        CoreCatalogMultiblocks.registerBulkProcessingMultiblock(ultimateAbs);
        ResourceLocation largeAutoclave = ResourceLocation.tryParse("gtceu:large_autoclave");
        CoreCatalogMultiblocks.registerMultiblock(largeAutoclave);
        CoreCatalogMultiblocks.registerOverpressureMultiblock(largeAutoclave);

        ResourceLocation hellforge = ResourceLocation.tryParse("start_core:hellforge");
        ResourceLocation fornax = ResourceLocation.tryParse("start_core:fornaxs_infernal_rotary_engine");
        CoreCatalogMultiblocks.registerMultiblock(hellforge);
        CoreCatalogMultiblocks.registerMultiblock(fornax);
        CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(fornax);
    }

    private static void initSteamMultiblockDefaults() {
        CoreCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_grinder"), 8);
        CoreCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_oven"), 8);
        CoreCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_compressor"), 8);
        CoreCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_ore_factory"), 6);
        CoreCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_hammer"), 8);
        CoreCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_alloy_smelter"), 8);
        CoreCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_purifier"), 8);
        CoreCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_rock_breaker"), 8);
        CoreCatalogMultiblocks.registerSteamMultiblock(ResourceLocation.tryParse("gtceu:steam_kiln"), 8);
    }

    private static void initThreadingMultiblockDefaults() {
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:fermenting_arboreal_rejuvenation_monstrosity"), 8);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:multithreaded_component_synthesis_forge"), 24);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:aqueous_transformation_processing_center"), 8);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:ascendant_engraving_matrix"), 9);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:byteforce_unified_incomparable_logistics_depot"), 12);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:electro_magnetic_material_ripper"), 10);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:gravitational_compression_chamber"), 12);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:material_annihilation_array"), 8);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:molecular_inducing_xanadu"), 8);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:subatomic_particle_lattice_isolation_terminal"), 12);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:superior_particulate_isolation_nexus"), 8);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("gtceu:yielding_excression_advanced_seperation_transformator"), 8);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("start:threading_processing_plant"), 8);
        CoreCatalogMultiblocks.registerThreadingMultiblock(ResourceLocation.tryParse("start_core:threading_processing_plant"), 8);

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
            CoreCatalogMultiblocks.registerMultiblock(rl);
            CoreCatalogMultiblocks.registerParallelHatchMultiblock(rl);
            CoreCatalogMultiblocks.registerBatchModeMultiblock(rl);
        }
    }
}
