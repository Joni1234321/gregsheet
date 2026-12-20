package com.gtceu.calcboard;
import com.gtceu.calcboard.CoreModelTypes.Voltage;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.junit.jupiter.api.Assertions.*;
/** Coil, bus and hatch numbers as GregTech CEu works them out (GTRecipeModifiers, ItemBusPartMachine, FluidHatchPartMachine). */
@ExtendWith(TestMinecraftBootstrap.class)
class GregtechPartSizesTest {
    @Test void coils() {
        String[] coils = {"cupronickel", "kanthal", "nichrome", "rtm_alloy", "hssg", "naquadah", "trinium", "tritanium"};
        int[] smelter = {32, 64, 64, 128, 128, 256, 256, 512};
        int[] pyrolyse = {75, 100, 150, 200, 250, 300, 350, 400};
        int[] cracking = {100, 90, 80, 70, 60, 50, 40, 30};
        for (int i = 0; i < coils.length; i++) {
            CompatGregtechHardware.Coils.CoilStats stats = CompatGregtechHardware.Coils.getCoilStats("gtceu:" + coils[i] + "_coil_block");
            assertEquals(List.of(smelter[i], pyrolyse[i], cracking[i]), List.of(stats.smelterParallel(), stats.pyrolyseSpeedPercent(), stats.crackingEnergyPercent()), coils[i]);
        }
        assertEquals(1280, CompatGregtechHardware.Coils.getCoilStats("kubejs:abyssal_alloy_coil_block").smelterParallel());
    }

    @Test void busesAndHatches() {
        assertEquals(List.of(1, 4, 9, 16, 25, 36, 100, 100), Stream.of(Voltage.ULV, Voltage.LV, Voltage.MV, Voltage.HV, Voltage.EV, Voltage.IV, Voltage.UHV, Voltage.MAX).map(CompatGregtechHatches.Hatches::getBusSlotCount).toList());
        assertEquals(16000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.LV, 1));
        assertEquals(32000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.EV, 4));
        assertEquals(32000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.IV, 9));
        assertEquals(4096000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.UEV, 1));
    }
}
