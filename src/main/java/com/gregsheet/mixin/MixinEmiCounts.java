package com.gregsheet.mixin;
import com.gregsheet.client.ClientFormulas;
import dev.emi.emi.EmiRenderHelper;
import dev.emi.emi.runtime.EmiDrawContext;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** The same smaller numbers in EMI, which writes its own. */
@Pseudo
@Mixin(value = EmiRenderHelper.class, remap = false)
public abstract class MixinEmiCounts {
    @Inject(method = "renderAmount", at = @At("HEAD"), require = 0)
    private static void gregsheet$shrinkCount(EmiDrawContext context, int x, int y, Component amount, CallbackInfo ci) {
        ClientFormulas.Counts.INSTANCE.shrink(context.raw(), x, y);
    }

    @Inject(method = "renderAmount", at = @At("RETURN"), require = 0)
    private static void gregsheet$afterCount(EmiDrawContext context, int x, int y, Component amount, CallbackInfo ci) { context.raw().pose().popPose(); }
}
