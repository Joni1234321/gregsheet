package com.gregsheet.mixin;
import com.gregsheet.viewer.ViewerEmi;
import dev.emi.emi.api.widget.SlotWidget;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Chemical formulas on the slots of recipes in EMI, GregTech's too: it puts one of EMI's slots over each of its own. */
@Pseudo
@Mixin(value = SlotWidget.class, remap = false)
public abstract class MixinEmiSlot {
    @Inject(method = "drawOverlay", at = @At("HEAD"), require = 0)
    private void gregsheet$drawFormula(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        ViewerEmi.Formulas.INSTANCE.onSlot(graphics, (SlotWidget) (Object) this);
    }
}
