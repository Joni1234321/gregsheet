package com.gtceu.calcboard;

import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(GregTechCalcBoard.MOD_ID)
public class GregTechCalcBoard {
    public static final String MOD_ID = "gtcalcboard";
    public static final String GITHUB_ISSUES_URL = "https://github.com/Amvermain/GregTechCalculatorBoard/issues";
    public static final String DISCORD_INVITE_URL = "https://discord.gg/NaJWk3UjJN";
    public static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    public GregTechCalcBoard(FMLJavaModLoadingContext context) {
        // Register DisplayTest to make the mod completely optional on both client and server sides
        context.registerExtensionPoint(
                IExtensionPoint.DisplayTest.class,
                () -> new IExtensionPoint.DisplayTest(
                        () -> IExtensionPoint.DisplayTest.IGNORESERVERONLY,
                        (remoteVersion, isServer) -> true
                )
        );

        var modBus = context.getModEventBus();
        com.gtceu.calcboard.integration.emi.ModMenus.MENUS.register(modBus);

        context.registerConfig(
                net.minecraftforge.fml.config.ModConfig.Type.CLIENT,
                com.gtceu.calcboard.config.CalcBoardClientConfig.SPEC,
                "gtcalcboard-client.toml"
        );
    }
}
