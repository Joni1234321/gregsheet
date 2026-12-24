package com.gregsheet.mixin;
import com.gregsheet.compat.CompatGregtechBatteries;
import com.gregtechceu.gtceu.client.model.machine.*;
import java.util.List;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** The window of a battery buffer shows the batteries that are in it. */
@Pseudo
@Mixin(value = MachineModel.class, remap = false)
public abstract class MixinBatteryBuffers {
    @Inject(method = "renderBaseModel", at = @At("RETURN"), require = 0)
    private void gregsheet$batteries(List<BakedQuad> faces, MachineRenderState look, BlockState state, Direction side, RandomSource random, ModelData data,
        RenderType layer, CallbackInfo ci) { CompatGregtechBatteries.INSTANCE.draw(faces, data); }
}
