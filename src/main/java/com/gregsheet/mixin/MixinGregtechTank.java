package com.gregsheet.mixin;
import com.gregsheet.compat.CompatGregtechGui;
import com.gregtechceu.gtceu.api.gui.widget.TankWidget;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Chemical formulas on the tanks in GregTech's machine windows. */
@Pseudo
@Mixin(value = TankWidget.class, remap = false)
public abstract class MixinGregtechTank {
    @Inject(method = "drawInBackground", at = @At("RETURN"), require = 0)
    private void gregsheet$drawFormula(GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        CompatGregtechGui.Formulas.INSTANCE.onTank(graphics, (TankWidget) (Object) this);
    }
}
