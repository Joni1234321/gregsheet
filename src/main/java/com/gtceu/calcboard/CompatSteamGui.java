package com.gtceu.calcboard;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Systeams boilers and steam dynamos: the same Details header as Thermal. */
@OnlyIn(Dist.CLIENT)
public class CompatSteamGui extends CompatThermalGui {

    @Override
    public String getModId() {
        return "systeams";
    }
}
