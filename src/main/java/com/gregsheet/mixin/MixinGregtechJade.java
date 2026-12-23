package com.gregsheet.mixin;
import com.gregsheet.client.ClientGui;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
/** GregTech's "Producing 1 A @ LV (32 EU/t)" in Jade's box, without the tier when the machine's name above it has the label ({@link MixinJadeName}). */
@Pseudo
@Mixin(targets = "com.gregtechceu.gtceu.integration.jade.provider.RecipeLogicProvider", remap = false)
public abstract class MixinGregtechJade {
    @ModifyArg(method = "addTooltip", require = 0,
        at = @At(value = "INVOKE", target = "Lsnownee/jade/api/ITooltip;add(Lnet/minecraft/network/chat/Component;)V"))
    private Component gregsheet$dropTier(Component line) { return ClientGui.TierLabel.InText.INSTANCE.jadeLine(line); }
}
