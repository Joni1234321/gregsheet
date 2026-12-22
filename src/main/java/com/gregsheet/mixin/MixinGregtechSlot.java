package com.gregsheet.mixin;
import com.gregsheet.compat.CompatGregtechGui;
import com.lowdragmc.lowdraglib.gui.widget.SlotWidget;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Chemical formulas on the item slots in GregTech's machine windows, which are LDLib's. */
@Pseudo
@Mixin(value = SlotWidget.class, remap = false)
public abstract class MixinGregtechSlot {
    @Inject(method = "drawInBackground", at = @At("RETURN"), require = 0)
    private void gregsheet$drawFormula(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        CompatGregtechGui.Formulas.INSTANCE.onSlot(graphics, (SlotWidget) (Object) this);
    }
}
