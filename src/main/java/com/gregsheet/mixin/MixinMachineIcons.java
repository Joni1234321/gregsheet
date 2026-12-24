package com.gregsheet.mixin;
import com.gregsheet.client.ClientItemMarks;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** GregTech's machines and hatches in slots from the front, not as a tilted cube. The front is a block's north side, which looks away from the player here. */
@Mixin(ItemRenderer.class)
public abstract class MixinMachineIcons {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void gregsheet$fromTheFront(ItemStack stack, ItemDisplayContext context, boolean leftHand, PoseStack pose, MultiBufferSource buffer, int light,
        int overlay, BakedModel model, CallbackInfo ci) {
        if (context != ItemDisplayContext.GUI || !ClientItemMarks.INSTANCE.fromTheFront(stack)) return;
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180));
        ((ItemRenderer) (Object) this).render(stack, ItemDisplayContext.NONE, leftHand, pose, buffer, light, overlay, model);
        pose.popPose();
        ci.cancel();
    }
}
