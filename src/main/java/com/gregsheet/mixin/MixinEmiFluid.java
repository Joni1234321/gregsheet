package com.gregsheet.mixin;
import com.gregsheet.client.ClientRenderTooltips;
import dev.emi.emi.api.stack.FluidEmiStack;
import java.util.List;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** The chemistry card in the tooltips of EMI's fluids. */
@Pseudo
@Mixin(value = FluidEmiStack.class, remap = false)
public abstract class MixinEmiFluid {
    @Inject(method = "getTooltip", at = @At("RETURN"), require = 0)
    private void gregsheet$addCard(CallbackInfoReturnable<List<ClientTooltipComponent>> cir) {
        ClientRenderTooltips.Outside.Companion.onEmiFluid(cir.getReturnValue(), ((FluidEmiStack) (Object) this).getId());
    }
}
