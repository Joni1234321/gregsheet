package com.gregsheet.mixin;
import com.gregsheet.compat.CompatGregtechMultiblocks;
import com.gregtechceu.gtceu.client.renderer.machine.impl.FusionRingRender;
import com.gregtechceu.gtceu.common.machine.multiblock.electric.FusionReactorMachine;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
/** The plasma of a running fusion reactor is ours. GregTech still says where it is, its colour (the recipe's) and how far it has faded. */
@Pseudo
@Mixin(value = FusionRingRender.class, remap = false)
public abstract class MixinFusionRing {
    @Shadow protected int lastColor;
    @Redirect(method = "renderLightRing", require = 0, at = @At(value = "INVOKE", target = "Lcom/gregtechceu/gtceu/client/util/RenderBufferHelper;renderRing("
        + "Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFFIIFFFFLnet/minecraft/core/Direction$Axis;)V"))
    private void gregsheet$plasma(PoseStack pose, VertexConsumer out, float x, float y, float z, float radius, float width, int sides, int steps,
        float red, float green, float blue, float alpha, Direction.Axis axis, FusionReactorMachine reactor, float partial, PoseStack samePose, VertexConsumer sameOut) {
        pose.pushPose();
        pose.translate(x, y, z);
        CompatGregtechMultiblocks.Plasma.INSTANCE.draw(pose, axis, lastColor, alpha, (reactor.getOffsetTimer() % 100000 + partial) / 20);
        pose.popPose();
    }
}
