package com.gtceu.calcboard;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Diesel Generators machines have no extra controls in the Details panel. */
@OnlyIn(Dist.CLIENT)
public class CompatDieselGui implements CompatGui.Handler {

    @Override
    public String getModId() {
        return "createdieselgenerators";
    }
}
