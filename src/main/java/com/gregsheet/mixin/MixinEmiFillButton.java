package com.gregsheet.mixin;
import com.gregsheet.viewer.ViewerEmiMenu;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.widget.RecipeFillButtonWidget;
import java.util.List;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** On recipes opened from the board, EMI's + button says only "Add to Gregsheet", without EMI's own "Fill Recipe" above it. */
@Pseudo
@Mixin(value = RecipeFillButtonWidget.class, remap = false)
public abstract class MixinEmiFillButton {
    @Inject(method = "getTooltip", at = @At("RETURN"), require = 0)
    private void gregsheet$dropFillRecipe(int mouseX, int mouseY, CallbackInfoReturnable<List<ClientTooltipComponent>> cir) {
        var board = EmiApi.getHandledScreen();
        if (board != null && board.getMenu() instanceof ViewerEmiMenu && cir.getReturnValue().size() > 1) cir.getReturnValue().remove(0);
    }
}
