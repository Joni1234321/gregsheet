package com.gregsheet.mixin;
import com.gregsheet.client.ClientGui;
import net.minecraft.network.chat.Style;
import net.minecraft.util.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Tier labels wherever GregTech writes a coloured tier: all text of the game comes through here on its way to the screen. */
@Mixin(StringDecomposer.class)
public abstract class MixinStringDecomposer {
    @Inject(method = "iterateFormatted(Ljava/lang/String;ILnet/minecraft/network/chat/Style;Lnet/minecraft/network/chat/Style;Lnet/minecraft/util/FormattedCharSink;)Z",
        at = @At("HEAD"), cancellable = true, require = 0)
    private static void gregsheet$tierLabels(String text, int from, Style style, Style plain, FormattedCharSink sink, CallbackInfoReturnable<Boolean> cir) {
        String shown = ClientGui.TierLabel.InText.INSTANCE.shown(text);
        if (shown != text) cir.setReturnValue(StringDecomposer.iterateFormatted(shown, from, style, plain, ClientGui.TierLabel.InText.INSTANCE.sink(sink)));
    }
}
