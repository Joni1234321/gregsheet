package com.gtceu.calcboard
import com.gtceu.calcboard.core.CoreCatalogMultiblocks as M
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import net.minecraft.resources.ResourceLocation
/** Registers the multiblocks the tests use, since there is no running GregTech to find them. */
object TestMultiblockFixtures {
    fun id(s: String) = ResourceLocation.tryParse(s)!!
    fun ids(vararg s: String) = s.map { id(it) }
    val LCR = id("gtceu:large_chemical_reactor")
    val ECR = id("gtceu:extreme_chemical_reactor")
    val ICR = id("gtceu:incomprehensible_chemical_reactor")
    val EBF = id("gtceu:electric_blast_furnace")
    val PYROLYSE = id("gtceu:pyrolyse_oven")
    val CRACKER = id("gtceu:cracker")
    val MULTI_SMELTER = id("gtceu:multi_smelter")
    val ABS = id("gtceu:alloy_blast_smelter")
    val SUPER_ABS = id("gtceu:super_abs")
    val MEGA_ABS = id("gtceu:mega_abs")
    val ULTIMATE_ABS = id("gtceu:ultimate_abs")
    val SUPER_CRACKERS = ids("gtceu:super_cracker", "start_core:super_cracker")
    /** Blast furnaces that take EBF recipes and parallel hatches. */
    val BIG_FURNACES = ids("gtceu:mega_blast_furnace", "gtceu:rotary_hearth_furnace", "start_core:rotary_hearth_furnace", "gtceu:hardened_industrial_furnace", "start_core:hardened_industrial_furnace", "gtceu:catalytic_hellfire_energized_furnace", "start_core:catalytic_hellfire_energized_furnace")
    val THREADING = mapOf("gtceu:fermenting_arboreal_rejuvenation_monstrosity" to 8, "gtceu:multithreaded_component_synthesis_forge" to 24, "gtceu:aqueous_transformation_processing_center" to 8, "gtceu:ascendant_engraving_matrix" to 9, "gtceu:byteforce_unified_incomparable_logistics_depot" to 12, "gtceu:electro_magnetic_material_ripper" to 10, "gtceu:gravitational_compression_chamber" to 12, "gtceu:material_annihilation_array" to 8, "gtceu:molecular_inducing_xanadu" to 8, "gtceu:subatomic_particle_lattice_isolation_terminal" to 12, "gtceu:superior_particulate_isolation_nexus" to 8, "gtceu:yielding_excression_advanced_seperation_transformator" to 8)

    fun initTestEnvironmentDefaults() {
        // Turbines: large ones by their small turbine's recipes, supreme and nyinsane ones on laser hatches with their own parallels.
        val st = id("gtceu:steam_turbine")
        val gt = id("gtceu:gas_turbine")
        val pt = id("gtceu:plasma_turbine")
        for (t in ids("gtceu:large_steam_turbine", "gtceu:steam_large_turbine")) M.registerTurbine(t, st, Voltage.HV, 1024.0)
        M.registerTurbine(null, id("gtceu:steam_turbine_superheated"), Voltage.HV, 1024.0)
        for (t in ids("gtceu:large_gas_turbine", "gtceu:gas_large_turbine")) M.registerTurbine(t, gt, Voltage.EV, 4096.0)
        for (t in ids("gtceu:large_plasma_turbine", "gtceu:plasma_large_turbine")) M.registerTurbine(t, pt, Voltage.IV, 16384.0)
        M.registerTurbine(null, id("gtceu:plasma_generator"), Voltage.IV, 16384.0)
        val supreme = ids("gtceu:supreme_plasma_turbine", "start_core:supreme_plasma_turbine")
        val nyinsane = ids("gtceu:nyinsane_plasma_turbine", "start_core:nyinsane_plasma_turbine")
        for (t in supreme) M.registerTurbine(t, null, Voltage.IV, 98304.0)
        for (t in nyinsane) M.registerTurbine(t, null, Voltage.IV, 196608.0)
        for (t in supreme + nyinsane) M.registerLaserHatchMultiblock(t)
        for (t in supreme) M.registerDefaultParallel(t, 6)
        for (t in nyinsane) M.registerDefaultParallel(t, 12)
        // Coils
        val cr = id("gtceu:chemical_reactor")
        for (m in listOf(LCR, ECR, ICR)) M.registerCoilMultiblock(m, cr)
        for (m in listOf(EBF, PYROLYSE, CRACKER, MULTI_SMELTER)) M.registerCoilMultiblock(m, m)
        for (m in listOf(ABS, SUPER_ABS, MEGA_ABS, ULTIMATE_ABS)) M.registerCoilMultiblock(m, ABS)
        for (m in SUPER_CRACKERS) M.registerCoilMultiblock(m, CRACKER)
        for (m in BIG_FURNACES) M.registerCoilMultiblock(m, EBF)
        // Plain multiblocks and their parallel, batch, throughput and bulk traits
        for (m in listOf(LCR, ECR, ICR, EBF) + BIG_FURNACES + listOf(PYROLYSE, CRACKER, MULTI_SMELTER, ABS, SUPER_ABS, MEGA_ABS, ULTIMATE_ABS) + SUPER_CRACKERS + id("gtceu:large_macerator")) M.registerMultiblock(m)
        for (m in listOf(LCR, ECR, ICR) + BIG_FURNACES + listOf(MEGA_ABS, ULTIMATE_ABS) + ids("gtceu:processing_array", "start_core:star_forge", "start_core:supreme_assembly_line")) M.registerParallelHatchMultiblock(m)
        for (m in listOf(LCR, ECR, ICR, SUPER_ABS, MEGA_ABS, ULTIMATE_ABS)) M.registerBatchModeMultiblock(m)
        for (m in listOf(PYROLYSE, SUPER_ABS, ULTIMATE_ABS) + SUPER_CRACKERS + id("gtceu:mega_electric_blast_furnace")) M.registerThroughputBoostingMultiblock(m)
        M.registerBulkProcessingMultiblock(ULTIMATE_ABS)
        val autoclave = id("gtceu:large_autoclave")
        M.registerMultiblock(autoclave)
        M.registerOverpressureMultiblock(autoclave)
        val fornax = id("start_core:fornaxs_infernal_rotary_engine")
        M.registerMultiblock(id("start_core:hellforge"))
        M.registerMultiblock(fornax)
        M.registerThroughputBoostingMultiblock(fornax)
        // Steam multiblocks
        for ((m, parallel) in mapOf("steam_grinder" to 8, "steam_oven" to 8, "steam_compressor" to 8, "steam_ore_factory" to 6, "steam_hammer" to 8, "steam_alloy_smelter" to 8, "steam_purifier" to 8, "steam_rock_breaker" to 8, "steam_kiln" to 8)) M.registerSteamMultiblock(id("gtceu:$m"), parallel)
        // Threading multiblocks
        for ((m, threads) in THREADING + mapOf("start:threading_processing_plant" to 8, "start_core:threading_processing_plant" to 8)) M.registerThreadingMultiblock(id(m), threads)
        for (m in THREADING.keys.map { id(it) }) {
            M.registerMultiblock(m)
            M.registerParallelHatchMultiblock(m)
            M.registerBatchModeMultiblock(m)
        }
    }
}
