package com.gtceu.calcboard;
import com.gtceu.calcboard.compat.*;
import com.gtceu.calcboard.core.*;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Build;
import com.gtceu.calcboard.core.CoreModelTypes.Voltage;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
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
        int[] smelterEUt = {16, 32, 16, 32, 16, 32, 16, 32};
        for (int i = 0; i < coils.length; i++) {
            CompatGregtechHardware.Coils.CoilStats stats = CompatGregtechHardware.Coils.getCoilStats("gtceu:" + coils[i] + "_coil_block");
            assertEquals(List.of(smelter[i], pyrolyse[i], cracking[i], smelterEUt[i]), List.of(stats.smelterParallel(), stats.pyrolyseSpeedPercent(), stats.crackingEnergyPercent(), stats.smelterEUt()), coils[i]);
        }
        assertEquals(1280, CompatGregtechHardware.Coils.getCoilStats("kubejs:abyssal_alloy_coil_block").smelterParallel());
    }

    /** Ticks, EU/t and batches per tick: Cupronickel (16 EU/t) and Naquadah (32 EU/t) overclock once per tier up to the hatch, and only Star Technology's GregTech goes below 1 tick. */
    @Test void multiSmelter() {
        assertEquals(List.of(128.0, 64.0, 1.0), smelter(16, Voltage.MV, false));
        assertEquals(List.of(64.0, 256.0, 1.0), smelter(16, Voltage.HV, false));
        assertEquals(List.of(8.0, 32768.0, 1.0), smelter(32, Voltage.LuV, false));
        assertEquals(List.of(1.0, 2097152.0, 1.0), smelter(32, Voltage.UEV, false));
        assertEquals(List.of(1.0, 8388608.0, 2.0), smelter(32, Voltage.UEV, true));
        CoreCatalogMultiblocks.registerCoilParallelMultiblock(ResourceLocation.tryParse("gtceu:multi_smelter"));
        CoreModelNode node = new CoreModelNode("smelter", "Multi Smelter", 128.0, 4.0, Voltage.LV);
        node.setMultiblock(Build.MULTIBLOCK);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:multi_smelter"));
        node.setTargetTier(Voltage.LuV);
        node.getAddons().add(new CompatGregtechAddons.EnergyHatch("gtceu:luv_energy_input_hatch", "LuV Energy Hatch", "", null, Voltage.LuV, 2, Toggle.OFF, Toggle.OFF, Toggle.OFF));
        new CompatGregtech().onAddonInstalled(node, new CompatGregtechAddons.Coil("gtceu:naquadah_coil_block", "Naquadah Coil", "", null, CompatGregtechHardware.Coils.getCoilStats("gtceu:naquadah_coil_block")));
        assertEquals(List.of(8.0, 32768.0, 256), List.of(node.getOverclockResult().durationTicks(), CompatGregtechPower.computeSingleMachinePower(node), node.getTotalParallel()));
    }

    private static List<Double> smelter(long eut, Voltage hatch, boolean subtick) {
        var oc = CompatGregtechPower.multiSmelterOverclock(eut, hatch.voltage, subtick ? Toggle.ON : Toggle.OFF);
        return List.of(oc.durationTicks(), oc.eut(), oc.batchesPerTick());
    }

    @Test void busesAndHatches() {
        assertEquals(List.of(1, 4, 9, 16, 25, 36, 100, 100), Stream.of(Voltage.ULV, Voltage.LV, Voltage.MV, Voltage.HV, Voltage.EV, Voltage.IV, Voltage.UHV, Voltage.MAX).map(CompatGregtechHatches.Hatches::getBusSlotCount).toList());
        assertEquals(16000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.LV, 1));
        assertEquals(32000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.EV, 4));
        assertEquals(32000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.IV, 9));
        assertEquals(4096000L, CompatGregtechHatches.Hatches.tankPerSlotMB(Voltage.UEV, 1));
    }
}
