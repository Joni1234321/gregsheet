package com.gtceu.calcboard.viewer

import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreUtil.keyOf
import net.minecraft.resources.ResourceLocation
import java.util.function.BiConsumer

/** JEI recipe viewer bridge; does nothing until the JEI runtime is up. */
object ViewerJeiBridge : CoreMods.ViewerBridge {
    @JvmStatic fun getInstance() = this
    override val viewerId = "jei"
    override val isAvailable get() = CoreUtil.ModCompat.isJeiLoaded()
    override val isRecipeBakingComplete get() = ViewerJeiAdapter.jeiRuntime != null

    override fun discoverCategoryWorkstations(workstationConsumer: BiConsumer<ResourceLocation, ResourceLocation>) {
        val runtime = (if (isAvailable) ViewerJeiAdapter.jeiRuntime else null) ?: return
        try {
            for (cat in runtime.recipeManager.createRecipeCategoryLookup().get().toList()) {
                val catId = cat?.recipeType?.uid ?: continue
                for (stack in ViewerJei.Converter.catalystItems(runtime, cat)) { keyOf(stack.item)?.let { workstationConsumer.accept(catId, it) } }
            }
        } catch (ignored: Throwable) {}
    }

    override fun invalidateTextCaches() { ViewerJei.Indexer.clearCaches() }
}
