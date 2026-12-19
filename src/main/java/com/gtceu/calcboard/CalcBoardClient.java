package com.gtceu.calcboard;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.storage.LevelResource;

/** Client-only access to the level's recipes, the language and the save file. */
public final class CalcBoardClient implements CoreCatalog.LevelRecipes {

    public static final CalcBoardClient INSTANCE = new CalcBoardClient();

    private CalcBoardClient() {}

    @Override
    public boolean isRecipeBakingComplete() {
        return Minecraft.getInstance().level != null && Viewer.getActiveAdapter().isRecipeBakingComplete();
    }

    @Override
    public void collectClientRecipes(Consumer<ItemStack> collector) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        RegistryAccess access = level.registryAccess();
        for (Recipe<?> r : level.getRecipeManager().getRecipes()) {
            try {
                List<ItemStack> outputs = new ArrayList<>();
                CoreCatalogCrawler.extractRecipeOutputs(r, outputs);
                if (outputs.isEmpty()) outputs.add(r.getResultItem(access));
                for (ItemStack is : outputs) {
                    if (is != null && !is.isEmpty()) collector.accept(is);
                }
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public ItemStack getRecipeResultItem(Recipe<?> r) {
        var level = Minecraft.getInstance().level;
        try {
            return r.getResultItem(level != null ? level.registryAccess() : RegistryAccess.EMPTY);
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
        return Minecraft.getInstance().getLanguageManager().getSelected();
    }

    @Override
    public RegistryAccess getRegistryAccess() {
        var level = Minecraft.getInstance().level;
        return level != null ? level.registryAccess() : null;
    }

    public static final class Saves {
        public static File getClientSaveFile(File defaultSaveDir) {
            Minecraft mc = Minecraft.getInstance();
            var server = mc.getSingleplayerServer();
            if (server != null) {
                try {
                    return boardFile(new File(server.getWorldPath(LevelResource.ROOT).toFile(), "gtcalcboard"));
                } catch (Throwable ignored) {}
            }
            var current = mc.getCurrentServer();
            if (current != null && current.ip != null && !current.ip.isEmpty()) {
                return boardFile(new File(defaultSaveDir, "servers/" + current.ip.replaceAll("[^a-zA-Z0-9.-]", "_")));
            }
            return null;
        }

        private static File boardFile(File dir) {
            if (!dir.exists()) dir.mkdirs();
            return new File(dir, "personal_board.nbt");
        }
    }

    /** Key and sound helpers that stay quiet when there is no game window (tests). */
    public static final class Safety {
        public static boolean isShiftDown() {
            try {
                return Screen.hasShiftDown();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static boolean isControlDown() {
            try {
                return Screen.hasControlDown();
            } catch (Throwable ignored) {
                return false;
            }
        }

        public static long getWindowHandleSafely() {
            try {
                return Minecraft.getInstance().getWindow().getWindow();
            } catch (Throwable ignored) {
                return 0L;
            }
        }

        public static void playSoundSafely(SoundInstance sound) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) mc.getSoundManager().play(sound);
        }
    }
}
