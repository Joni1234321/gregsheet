package com.gregsheet.mixin;
import com.gregsheet.compat.CompatGregtechMultiblocks;
import com.gregtechceu.gtceu.api.pattern.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Which multiblocks are assembled, from GregTech's own list on the server. */
@Pseudo
@Mixin(value = MultiblockWorldSavedData.class, remap = false)
public abstract class MixinMultiblocks {
    @Inject(method = "addMapping", at = @At("RETURN"), require = 0)
    private void gregsheet$assembled(MultiblockState machine, CallbackInfo ci) { CompatGregtechMultiblocks.Assembled.INSTANCE.assembled(machine); }
    @Inject(method = "removeMapping", at = @At("RETURN"), require = 0)
    private void gregsheet$broken(MultiblockState machine, CallbackInfo ci) { CompatGregtechMultiblocks.Assembled.INSTANCE.broken(machine); }
}
