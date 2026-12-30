package com.gregsheet.mixin;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
/**
 * The Crafting Station hides the slots of a chest that do not fit at the largest number there is. EMI's highlight mode (a double click on its search box)
 * darkens them too, and the number overflows into strips from the top of the screen to the bottom. -10000 is where that mod puts them when it scrolls.
 */
@Pseudo
@Mixin(targets = "tfar.craftingstation.CraftingStationMenu", remap = false)
public abstract class MixinCraftingStation {
    @ModifyConstant(method = "hideSlot", constant = @Constant(intValue = Integer.MAX_VALUE), require = 0)
    private int gregsheet$hideNearer(int y) { return -10000; }
}
