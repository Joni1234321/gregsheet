package com.gtceu.calcboard;

import java.io.File;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Client-only helper for accessing client level, recipe manager, and language manager safely.
 */
public final class CalcBoardClient implements com.gtceu.calcboard.ApiCatalog.LevelRecipes {

    public static final CalcBoardClient INSTANCE = new CalcBoardClient();

    private CalcBoardClient() {}

    @Override
    public boolean isRecipeBakingComplete() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return false;
        return com.gtceu.calcboard.Integration.getActiveAdapter().isRecipeBakingComplete();
    }

    @Override
    public void collectClientRecipes(Consumer<ItemStack> collector) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return;
        RecipeManager recipeManager = mc.level.getRecipeManager();
        if (recipeManager == null) return;

        RegistryAccess access = mc.level.registryAccess();
        for (Recipe<?> r : recipeManager.getRecipes()) {
            collectRecipeOutputs(r, access, collector);
        }
    }

    private void collectRecipeOutputs(Recipe<?> r, RegistryAccess access, Consumer<ItemStack> collector) {
        try {
            List<ItemStack> temp = new java.util.ArrayList<>();
            com.gtceu.calcboard.ApiCatalogCrawler.extractRecipeOutputs(r, temp);
            if (temp.isEmpty()) {
                addFallbackRecipeResult(r, access, temp);
            }
            for (ItemStack is : temp) {
                acceptIfValid(is, collector);
            }
        } catch (Throwable ignored) {}
    }

    private void addFallbackRecipeResult(Recipe<?> r, RegistryAccess access, List<ItemStack> temp) {
        ItemStack res = r.getResultItem(access);
        if (res != null && !res.isEmpty()) {
            temp.add(res);
        }
    }

    private void acceptIfValid(ItemStack is, Consumer<ItemStack> collector) {
        if (is != null && !is.isEmpty()) {
            collector.accept(is);
        }
    }

    @Override
    public ItemStack getRecipeResultItem(Recipe<?> r) {
        if (r == null) return ItemStack.EMPTY;
        Minecraft mc = Minecraft.getInstance();
        try {
            return mc != null && mc.level != null ? r.getResultItem(mc.level.registryAccess()) : r.getResultItem(RegistryAccess.EMPTY);
        } catch (Throwable ignored) {
            try {
                return r.getResultItem(RegistryAccess.EMPTY);
            } catch (Throwable ignored2) {
                return ItemStack.EMPTY;
            }
        }
    }

    @Override
    public String getSelectedLanguage() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getLanguageManager() != null) {
            return mc.getLanguageManager().getSelected();
        }
        return null;
    }

    @Override
    public RegistryAccess getRegistryAccess() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null) {
            return mc.level.registryAccess();
        }
        return null;
    }

    /**
     * Client-only helper for resolving singleplayer and multiplayer save file paths.
     */
    public static final class Saves {

        private Saves() {}

        public static File getClientSaveFile(File defaultSaveDir) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                // Case 1: Singleplayer world
                if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
                    try {
                        File worldRoot = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toFile();
                        File dir = new File(worldRoot, "gtcalcboard");
                        if (!dir.exists()) dir.mkdirs();
                        return new File(dir, "personal_board.nbt");
                    } catch (Throwable ignored) {}
                }

                // Case 2: Dedicated multiplayer server connection
                if (mc.getCurrentServer() != null && mc.getCurrentServer().ip != null && !mc.getCurrentServer().ip.isEmpty()) {
                    String safeIp = mc.getCurrentServer().ip.replaceAll("[^a-zA-Z0-9.-]", "_");
                    File dir = new File(defaultSaveDir, "servers/" + safeIp);
                    if (!dir.exists()) dir.mkdirs();
                    return new File(dir, "personal_board.nbt");
                }
            }
            return null;
        }
    }

    /**
     * Centralized defensive helpers for client-side Minecraft resources,
     * ensuring safe execution across window resizing, focus shifts, and headless environments.
     */
    public static final class Safety {

        private Safety() {}

        public static boolean isShiftDown() {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return false;
            try {
                return Screen.hasShiftDown();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static boolean isControlDown() {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return false;
            try {
                return Screen.hasControlDown();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static long getWindowHandleSafely() {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getWindow() == null) return 0L;
            try {
                return mc.getWindow().getWindow();
            } catch (Throwable ignored) {
                return 0L;
            }
        }

        public static void playSoundSafely(SoundInstance sound) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getSoundManager() == null || sound == null) return;
            mc.getSoundManager().play(sound);
        }

        public static int getStringWidth(Font font, String text) {
            if (text == null || text.isEmpty()) return 0;
            if (font != null) {
                try {
                    return font.width(text);
                } catch (Throwable ignored) {
                    return text.length() * 6;
                }
            }
            return text.length() * 6;
        }
    }
}
