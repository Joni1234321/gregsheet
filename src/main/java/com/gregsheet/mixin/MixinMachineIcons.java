package com.gregsheet.mixin;
import com.gregsheet.client.*;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/**
 * GregTech's machines and hatches in slots as our brighter pictures. Not on drawers in the world, which have the world's light, nor in EMI's lists, which are
 * drawn all together.
 */
@Mixin(ItemRenderer.class)
public abstract class MixinMachineIcons {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void gregsheet$brightPicture(ItemStack stack, ItemDisplayContext context, boolean leftHand, PoseStack pose, MultiBufferSource buffer, int light,
        int overlay, BakedModel model, CallbackInfo ci) {
        if (context != ItemDisplayContext.GUI || light != LightTexture.FULL_BRIGHT || !(buffer instanceof MultiBufferSource.BufferSource)) return;
        ResourceLocation picture = ClientItemMarks.INSTANCE.picture(stack);
        if (picture == null) return;
        ClientGuiKt.picture(buffer, pose, picture, -0.5f, 0.5f, 1f, -1f);
        ci.cancel();
    }
}
