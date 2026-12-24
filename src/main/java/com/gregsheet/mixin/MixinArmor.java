package com.gregsheet.mixin;
import com.gregsheet.compat.CompatGregtechArmor;
import com.gregsheet.core.ModCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** The light on GregTech's suits, and the tanks of its jetpacks, over the armor the game has just drawn. */
@Mixin(HumanoidArmorLayer.class)
public abstract class MixinArmor {
    @Inject(method = "renderArmorPiece", at = @At("TAIL"), require = 0)
    private void gregsheet$light(PoseStack pose, MultiBufferSource buffers, LivingEntity entity, EquipmentSlot slot, int light,
        HumanoidModel<?> model, CallbackInfo ci) {
        if (ModCompat.INSTANCE.isGTLoaded()) { CompatGregtechArmor.INSTANCE.draw(pose, buffers, entity, slot, light, model); }
    }
}
