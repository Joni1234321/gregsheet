package com.gregsheet.mixin;
import com.gregsheet.client.ClientGui;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
/** The tier label in the name of the machine you look at, in Jade's box. Jade takes the colours out of names, so {@link MixinStringDecomposer} can't know them. */
@Pseudo
@Mixin(targets = "snownee.jade.addon.core.ObjectNameProvider", remap = false)
public abstract class MixinJadeName {
    @ModifyArg(method = "appendTooltip(Lsnownee/jade/api/ITooltip;Lsnownee/jade/api/BlockAccessor;Lsnownee/jade/api/config/IPluginConfig;)V", require = 0,
        at = @At(value = "INVOKE", target = "Lsnownee/jade/api/theme/IThemeHelper;title(Ljava/lang/Object;)Lnet/minecraft/network/chat/MutableComponent;"))
    private Object gregsheet$tierLabel(Object name) { return name instanceof Component text ? ClientGui.TierLabel.InText.INSTANCE.named(text, text) : name; }
}
