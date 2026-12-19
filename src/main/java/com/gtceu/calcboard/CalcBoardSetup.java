package com.gtceu.calcboard;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(modid = CalcBoard.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class CalcBoardSetup {

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            CoreStorage.setCustomSaveDirectoryProvider(CalcBoardClient.Saves::getClientSaveFile);
            CoreCatalogCrawler.setLevelRecipeProvider(CalcBoardClient.INSTANCE);
            if (CoreUtil.ModCompat.isAe2Loaded()) {
                CompatAe2.Patterns.getInstance();
                MinecraftForge.EVENT_BUS.register(CompatAe2Gui.CraftConfirm.class);
            }
            CoreModelProps.Badges.setLoopScaledListener(node -> ClientTutorial.getInstance().onLoopScaled());
            ClientWeb.getInstance().start();
        });
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(CalcBoard.Keys.OPEN_BOARD);
        event.register(CalcBoard.Keys.ADD_RECIPE_TO_BOARD);
    }

    @SubscribeEvent
    public static void onRegisterReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) resourceManager -> {
            CoreCatalogAddon.Catalog.getInstance().markDirty();
            CoreCatalogParts.Structures.invalidateTextCaches();
            CoreMods.ViewerBridges.invalidateAllTextCaches();
            ClientSearchDialog.clearGlobalCache();
        });
    }
}
