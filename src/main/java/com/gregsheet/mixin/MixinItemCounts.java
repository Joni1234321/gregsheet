package com.gregsheet.mixin;
import com.gregsheet.client.ClientFormulas;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Smaller numbers on items: in inventories, chests, the hotbar and machine windows. */
@Mixin(GuiGraphics.class)
public abstract class MixinItemCounts {
    @Inject(method = "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I"))
    private void gregsheet$shrinkCount(Font font, ItemStack stack, int x, int y, String text, CallbackInfo ci) {
        ClientFormulas.Counts.INSTANCE.shrink((GuiGraphics) (Object) this, x, y);
    }

    @Inject(method = "renderItemDecorations(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;IILjava/lang/String;)V", require = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)I", shift = At.Shift.AFTER))
    private void gregsheet$afterCount(Font font, ItemStack stack, int x, int y, String text, CallbackInfo ci) { ((GuiGraphics) (Object) this).pose().popPose(); }
}
