package com.gregsheet.mixin;
import com.gregsheet.viewer.ViewerEmi;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.screen.StackBatcher;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Chemical formulas on the pictures in EMI's side lists. */
@Pseudo
@Mixin(value = StackBatcher.class, remap = false)
public abstract class MixinEmiLists {
    @Inject(method = "render(Ldev/emi/emi/api/stack/EmiIngredient;Lnet/minecraft/client/gui/GuiGraphics;IIFI)V", at = @At("HEAD"), require = 0)
    private void gregsheet$formulaLater(EmiIngredient stack, GuiGraphics graphics, int x, int y, float delta, int flags, CallbackInfo ci) {
        ViewerEmi.Formulas.INSTANCE.later(graphics, stack, x, y);
    }

    @Inject(method = "draw", at = @At("RETURN"), require = 0)
    private void gregsheet$drawFormulas(CallbackInfo ci) { ViewerEmi.Formulas.INSTANCE.drawWaiting(); }
}
