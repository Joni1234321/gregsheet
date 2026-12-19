package com.gtceu.calcboard.mixin;

import com.gtceu.calcboard.ClientGuiScreen;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The board covers the whole screen, so the world behind it is not drawn while it is open. */
@Mixin(GameRenderer.class)
public abstract class MixinGameRenderer {
    @Inject(method = "renderLevel", at = @At("HEAD"), cancellable = true)
    private void gtcalcboard$skipWorldBehindBoard(float partialTicks, long finishNanoTime, PoseStack poseStack, CallbackInfo ci) {
        if (Minecraft.getInstance().screen instanceof ClientGuiScreen) ci.cancel();
    }
}
