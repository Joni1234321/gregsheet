package com.gregsheet
import com.gregsheet.compat.FluidVeins
import com.gregsheet.core.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
class FluidVeinTest {
    /** Pumps a vein second by second, the way GregTech's rig does, and compares the time and the total with the formula. */
    @Test
    fun formulaMatchesPumping() {
        val vein = FluidVeins.Vein(CoreModelRecipe.Stack.fluid(id("gtceu:oil"), "Oil", 1.0), "overworld", 175, 300, 25, 100, 1)
        val rig = FluidVeins.Rig(Voltage.HV, 16, 2)
        var left = 80_000
        var seconds = 0
        var pumped = 0L
        while (275L * left / 100_000 > 25) {
            pumped += 275L * left / 100_000 * 16 * 3 / 2
            if (++seconds % 2 == 0) left--
        }
        val pump = vein.pump(275, 80.0, rig, Toggle.ON)
        assertEquals(220.0 * 24, pump.now, 1e-6)
        assertEquals(25.0 * 24, pump.lowest, 1e-6)
        assertEquals(seconds.toDouble(), pump.seconds, seconds * 0.01)
        assertEquals(pumped.toDouble(), pump.pumped, pumped * 0.01)
        assertEquals(0.0, vein.pump(275, 5.0, rig, Toggle.OFF).seconds, 1e-6)
    }
}
