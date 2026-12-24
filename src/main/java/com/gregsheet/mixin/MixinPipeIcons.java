package com.gregsheet.mixin;
import com.gregsheet.compat.CompatGregtechPipes;
import com.gregsheet.core.ModCompat;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Pipes and cables look the same in an inventory, in the hand and in EMI as in the world. */
@Mixin(ItemRenderer.class)
public abstract class MixinPipeIcons {
    @Inject(method = "getModel", at = @At("RETURN"), cancellable = true)
    private void gregsheet$pipe(ItemStack stack, Level level, LivingEntity holder, int seed, CallbackInfoReturnable<BakedModel> result) {
        if (!ModCompat.INSTANCE.isGTLoaded()) { return; }
        BakedModel icon = CompatGregtechPipes.INSTANCE.icon(stack.getItem(), result.getReturnValue());
        if (icon != null) { result.setReturnValue(icon); }
    }
}
