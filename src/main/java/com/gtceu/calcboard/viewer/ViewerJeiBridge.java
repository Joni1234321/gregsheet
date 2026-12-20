package com.gtceu.calcboard.viewer;
import com.gtceu.calcboard.core.*;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import java.util.function.BiConsumer;
import static com.gtceu.calcboard.core.CoreUtil.keyOf;
/** JEI recipe viewer bridge; does nothing until the JEI runtime is up. */
public final class ViewerJeiBridge implements CoreMods.ViewerBridge {
    private static final ViewerJeiBridge INSTANCE = new ViewerJeiBridge();
    private ViewerJeiBridge() {}
    public static ViewerJeiBridge getInstance() { return INSTANCE; }
    @Override public String getViewerId() { return "jei"; }
    @Override public boolean isAvailable() { return CoreUtil.ModCompat.isJeiLoaded(); }
    @Override public boolean isRecipeBakingComplete() { return ViewerJeiAdapter.jeiRuntime != null; }

    @Override public void discoverCategoryWorkstations(BiConsumer<ResourceLocation, ResourceLocation> workstationConsumer) {
        IJeiRuntime runtime = isAvailable() ? ViewerJeiAdapter.jeiRuntime : null;
        if (runtime == null) return;
        try {
            IRecipeManager recipeManager = runtime.getRecipeManager();
            for (var cat : recipeManager.createRecipeCategoryLookup().get().toList()) {
                if (cat == null || cat.getRecipeType() == null) continue;
                ResourceLocation catId = cat.getRecipeType().getUid();
                var catalysts = recipeManager.createRecipeCatalystLookup(cat.getRecipeType());
                if (catalysts == null) continue;
                for (var typedIng : catalysts.get().toList()) {
                    if (typedIng == null) continue;
                    ItemStack is = typedIng.getItemStack().orElse(ItemStack.EMPTY);
                    if (is.isEmpty() && typedIng.getIngredient() instanceof ItemStack s) is = s;
                    if (is.isEmpty()) continue;
                    ResourceLocation ws = keyOf(is.getItem());
                    if (ws != null) workstationConsumer.accept(catId, ws);
                }
            }
        } catch (Throwable ignored) {}
    }

    @Override public void invalidateTextCaches() { ViewerJei.Indexer.clearCaches(); }
}
