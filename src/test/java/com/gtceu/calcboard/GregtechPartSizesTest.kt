package com.gtceu.calcboard
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import net.minecraft.resources.ResourceLocation
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
/** Coil, bus and hatch numbers as GregTech CEu works them out (GTRecipeModifiers, ItemBusPartMachine, FluidHatchPartMachine). */
@ExtendWith(TestMinecraftBootstrap::class)
class GregtechPartSizesTest {
    @Test
    fun coils() {
        val coils = listOf("cupronickel", "kanthal", "nichrome", "rtm_alloy", "hssg", "naquadah", "trinium", "tritanium")
        val smelter = listOf(32, 64, 64, 128, 128, 256, 256, 512)
        val pyrolyse = listOf(75, 100, 150, 200, 250, 300, 350, 400)
        val cracking = listOf(100, 90, 80, 70, 60, 50, 40, 30)
        val smelterEUt = listOf(16, 32, 16, 32, 16, 32, 16, 32)
        for (i in coils.indices) {
            val stats = CompatGregtechHardware.Coils.getCoilStats("gtceu:" + coils[i] + "_coil_block")!!
            assertEquals(listOf(smelter[i], pyrolyse[i], cracking[i], smelterEUt[i]), listOf(stats.smelterParallel, stats.pyrolyseSpeedPercent, stats.crackingEnergyPercent, stats.smelterEUt), coils[i])
        }
        assertEquals(1280, CompatGregtechHardware.Coils.getCoilStats("kubejs:abyssal_alloy_coil_block")!!.smelterParallel)
    }

    /** Ticks, EU/t and batches per tick: Cupronickel (16 EU/t) and Naquadah (32 EU/t) overclock once per tier up to the hatch, and only Star Technology's GregTech goes below 1 tick. */
    @Test
    fun multiSmelter() {
        assertEquals(listOf(128.0, 64.0, 1.0), smelter(16, Voltage.MV, Toggle.OFF))
        assertEquals(listOf(64.0, 256.0, 1.0), smelter(16, Voltage.HV, Toggle.OFF))
        assertEquals(listOf(8.0, 32768.0, 1.0), smelter(32, Voltage.LuV, Toggle.OFF))
        assertEquals(listOf(1.0, 2097152.0, 1.0), smelter(32, Voltage.UEV, Toggle.OFF))
        assertEquals(listOf(1.0, 8388608.0, 2.0), smelter(32, Voltage.UEV, Toggle.ON))
        CoreCatalogMultiblocks.registerCoilParallelMultiblock(ResourceLocation.tryParse("gtceu:multi_smelter")!!)
        val node = CoreModelNode("smelter", "Multi Smelter", 128.0, 4.0, Voltage.LV)
        node.setMultiblock(Build.MULTIBLOCK)
        node.machineIcon = ResourceLocation.tryParse("gtceu:multi_smelter")
        node.targetTier = Voltage.LuV
        node.addons.add(CompatGregtechAddons.EnergyHatch("gtceu:luv_energy_input_hatch", "LuV Energy Hatch", "", null, Voltage.LuV, 2))
        CompatGregtech().onAddonInstalled(node, CompatGregtechAddons.Coil("gtceu:naquadah_coil_block", "Naquadah Coil", "", null, CompatGregtechHardware.Coils.getCoilStats("gtceu:naquadah_coil_block")))
        assertEquals(listOf<Any>(8.0, 32768.0, 256), listOf<Any>(node.overclockResult.durationTicks, CompatGregtechPower.computeSingleMachinePower(node), node.totalParallel))
    }

    fun smelter(eut: Long, hatch: Voltage, subtick: Toggle) = CompatGregtechPower.multiSmelterOverclock(eut, hatch.voltage, subtick).let { listOf(it.durationTicks, it.eut, it.batchesPerTick) }

    @Test
    fun busesAndHatches() {
        assertEquals(listOf(1, 4, 9, 16, 25, 36, 100, 100), listOf(Voltage.ULV, Voltage.LV, Voltage.MV, Voltage.HV, Voltage.EV, Voltage.IV, Voltage.UHV, Voltage.MAX).map { CompatGregtechHatches.Hatches.getBusSlotCount(it) })
        assertEquals(16000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.LV, 1))
        assertEquals(32000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.EV, 4))
        assertEquals(32000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.IV, 9))
        assertEquals(4096000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.UEV, 1))
    }
}
