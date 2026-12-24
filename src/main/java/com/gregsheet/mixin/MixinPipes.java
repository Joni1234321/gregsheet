package com.gregsheet.mixin;
import com.gregsheet.compat.CompatGregtechPipes;
import java.util.Map;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** The pieces of a pipe or cable can have the look of Greg Pictures. Not through Forge's event for models: ModernFix loads them one by one, when they are first drawn. */
@Pseudo
@Mixin(targets = "com.gregtechceu.gtceu.client.model.pipe.BakedPipeModel", remap = false)
public abstract class MixinPipes {
    @Shadow @Final private Map<Direction, BakedModel> parts;
    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void gregsheet$pieces(CallbackInfo ci) { parts.replaceAll((side, part) -> new CompatGregtechPipes.Piece(part, side)); }
}
