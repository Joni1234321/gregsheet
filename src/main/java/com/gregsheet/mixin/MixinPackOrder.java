package com.gregsheet.mixin;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackResources;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** KubeJS puts the modpack's pictures below the player's first zip, and above a pack that is a folder. A folder counts too: it can be updated while the game runs. */
@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.client.GeneratedClientResourcePack", remap = false)
public abstract class MixinPackOrder {
    @Inject(method = "inject", at = @At("RETURN"), require = 0)
    private static void gregsheet$foldersOnTop(Minecraft game, List<PackResources> given, CallbackInfoReturnable<List<PackResources>> result) {
        List<PackResources> packs = result.getReturnValue();
        List<String> ids = packs.stream().map(PackResources::packId).toList();
        int modpack = ids.indexOf("KubeJS Resource Pack [assets]");
        int first = (int) ids.stream().takeWhile(id -> !id.startsWith("file/")).count();
        if (modpack > first) { packs.add(first, packs.remove(modpack)); }
    }
}
