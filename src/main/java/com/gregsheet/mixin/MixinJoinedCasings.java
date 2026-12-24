package com.gregsheet.mixin;
import com.gregsheet.compat.CompatGregtechMultiblocks;
import com.lowdragmc.lowdraglib.client.model.custommodel.*;
import net.minecraft.core.*;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
/** GregTech's casings join with their neighbours only inside an assembled multiblock. */
@Pseudo
@Mixin(value = Connections.class, remap = false)
public abstract class MixinJoinedCasings {
    @Redirect(method = "checkConnections", require = 0, at = @At(value = "INVOKE", target = "Lcom/lowdragmc/lowdraglib/client/model/custommodel/ICTMPredicate;"
        + "isConnected(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;"
        + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z"))
    private static boolean gregsheet$onlyAssembled(ICTMPredicate same, BlockAndTintGetter level, BlockState state, BlockPos pos, BlockState other, BlockPos otherPos,
        Direction side) {
        return same.isConnected(level, state, pos, other, otherPos, side) && CompatGregtechMultiblocks.Assembled.INSTANCE.together(state, pos, otherPos);
    }
}
