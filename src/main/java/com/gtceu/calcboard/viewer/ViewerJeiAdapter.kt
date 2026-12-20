package com.gtceu.calcboard.viewer

import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.fluid
import com.gtceu.calcboard.core.CoreUtil.item
import mezz.jei.api.constants.VanillaTypes
import mezz.jei.api.forge.ForgeTypes
import mezz.jei.api.recipe.*
import mezz.jei.api.runtime.IJeiRuntime
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.fluids.FluidStack
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

/** Created by [Viewer] only when JEI is loaded. */
class ViewerJeiAdapter : Viewer.Adapter {
    override val viewerId = "jei"
    override val isAvailable get() = CoreUtil.ModCompat.isJeiLoaded()
    override val isRecipeBakingComplete get() = jeiRuntime != null

    override fun runWhenReady(callback: Runnable?) {
        if (callback == null) return
        synchronized(READY_CALLBACKS) {
            if (jeiRuntime == null) {
                READY_CALLBACKS.add(callback)
                return
            }
        }
        callback.run()
    }

    /** Recipe count, and a hash of the category ids. */
    override fun computeFingerprint(): CoreModelRecipe.Fingerprint {
        val runtime = jeiRuntime ?: return CoreModelRecipe.Fingerprint.EMPTY
        return try {
            val recipeManager = runtime.recipeManager
            val categories = recipeManager.createRecipeCategoryLookup()?.get()?.toList() ?: return CoreModelRecipe.Fingerprint.EMPTY
            var totalCount = 0
            val uids = ArrayList<ResourceLocation>()
            for (cat in categories) {
                if (cat?.recipeType == null) continue
                totalCount += (recipeManager.createRecipeLookup(cat.recipeType) ?: continue).get().toList().size
                uids.add(cat.recipeType.uid)
            }
            Viewer.fingerprint(viewerId, totalCount, uids)
        } catch (t: Throwable) { CoreModelRecipe.Fingerprint.EMPTY }
    }

    override fun collectSearchableRecipes(): List<CoreModelRecipe.Searchable> {
        val runtime = jeiRuntime ?: return emptyList()
        val list = ArrayList<CoreModelRecipe.Searchable>()
        try {
            val recipeManager = runtime.recipeManager
            val categories = recipeManager.createRecipeCategoryLookup()?.get()?.toList() ?: return list
            CalcBoardMod.LOGGER.info("[GTCalcBoard] [JEI] Discovered {} recipe categories in JEI.", categories.size)
            for (category in categories) {
                if (category?.recipeType == null) continue
                try {
                    for (recipe in (recipeManager.createRecipeLookup(category.recipeType) ?: continue).get().toList()) { ViewerJei.Indexer.buildIndex(category, recipe, runtime)?.let { list.add(it) } }
                } catch (t: Throwable) { CalcBoardMod.LOGGER.warn("[GTCalcBoard] [JEI] Failed to collect recipes for category '{}': {}", category.recipeType.uid, t.message) }
            }
        } catch (t: Throwable) { CalcBoardMod.LOGGER.error("Failed to collect searchable recipes from JEI", t) }
        return list
    }

    override fun convertToNode(viewerRecipe: Any?) = when (viewerRecipe) {
        is CoreModelNode -> viewerRecipe.copy()
        is ViewerJei.Wrapper<*> -> ViewerJei.Converter.convert(viewerRecipe)
        else -> null
    }

    override fun displayRecipes(ingredient: CoreModelRecipe.Stack?) = showFocus(ingredient, RecipeIngredientRole.OUTPUT)
    override fun displayUses(ingredient: CoreModelRecipe.Stack?) = showFocus(ingredient, RecipeIngredientRole.INPUT)

    /** Opens JEI on the recipes making (OUTPUT) or using (INPUT) the stack. */
    fun showFocus(ingredient: CoreModelRecipe.Stack?, role: RecipeIngredientRole): Boolean {
        val runtime = jeiRuntime
        if (ingredient == null || runtime == null) return false
        return try {
            val focusFactory = runtime.jeiHelpers.focusFactory
            val focus: IFocus<*> = if (ingredient.isFluid) {
                val f = fluid(ingredient.id)
                if (f == null || f === Fluids.EMPTY) return false
                focusFactory.createFocus(role, ForgeTypes.FLUID_STACK, FluidStack(f, max(1.0, ingredient.amount).toInt()))
            }
            else {
                val i = item(ingredient.id)
                if (i == null || i === Items.AIR) return false
                focusFactory.createFocus(role, VanillaTypes.ITEM_STACK, ItemStack(i, max(1L, Math.round(ingredient.amount)).toInt()))
            }
            runtime.recipesGui.show(listOf(focus))
            true
        } catch (ignored: Throwable) { false }
    }

    /** JEI has no recipe favourites of its own; these live only for the session. */
    override val favoriteRecipeIds: Set<ResourceLocation> get() = Collections.unmodifiableSet(FAVORITE_RECIPES)
    override fun isFavorite(viewerRecipe: Any?) = recipeId(viewerRecipe).let { it != null && FAVORITE_RECIPES.contains(it) }

    override fun toggleFavorite(viewerRecipe: Any?) {
        val id = recipeId(viewerRecipe)
        if (id != null && !FAVORITE_RECIPES.remove(id)) FAVORITE_RECIPES.add(id)
    }

    fun recipeId(viewerRecipe: Any?) = when (viewerRecipe) {
        is ViewerJei.Wrapper<*> -> viewerRecipe.recipeId
        is CoreModelNode -> viewerRecipe.recipeCategoryId
        else -> null
    }

    override fun handleHoveredIngredientLookup(hoveredIngredient: Any?, isRecipes: Toggle) = hoveredIngredient is CoreModelRecipe.Stack && showFocus(hoveredIngredient, if (isRecipes == Toggle.ON) RecipeIngredientRole.OUTPUT else RecipeIngredientRole.INPUT)

    override fun renderRowIcon(graphics: GuiGraphics, font: Font, viewerRecipe: Any?, listX: Int, rowY: Int, matchedOutputId: ResourceLocation?, matchedOutputName: String?): Int {
        val rn = when (viewerRecipe) {
            is CoreModelNode -> viewerRecipe
            is ViewerJei.Wrapper<*> -> ViewerJei.Converter.convert(viewerRecipe)
            else -> null
        }
        return if (rn != null) Viewer.renderNodeRowIcon(graphics, font, rn, listX, rowY, matchedOutputId, matchedOutputName) else 58
    }

    override val isBoMGoalRegistrationSupported get() = ViewerJei.PlusPlus.isJeiPlusPlusLoaded() || ViewerJei.Unofficial.isJeiUnofficialLoaded(jeiRuntime)

    override fun registerBoMGoal(summary: CoreCatalogParts.Summary?) {
        if (summary == null) return
        val success = if (ViewerJei.PlusPlus.isJeiPlusPlusLoaded()) ViewerJei.PlusPlus.registerBoMGoal(jeiRuntime, summary) else ViewerJei.Unofficial.isJeiUnofficialLoaded(jeiRuntime) && ViewerJei.Unofficial.registerBoMGroup(jeiRuntime, summary)
        if (success) Minecraft.getInstance().player?.displayClientMessage(Component.translatable("message.gtcalcboard.bom_registered_jei", summary.totalUniqueItemTypes), true)
    }

    /** Whether JEI's ingredient search or bookmark panel has the keyboard (its methods looked up by name). */
    override val isSearchFieldFocused: Boolean get() {
        val runtime = jeiRuntime ?: return false
        return try {
            val overlay = runtime.ingredientListOverlay
            CoreUtil.Reflect.call(overlay, "hasKeyboardFocus") == true || CoreUtil.Reflect.call(overlay, "isFilterFocused") == true || CoreUtil.Reflect.call(runtime.bookmarkOverlay, "hasKeyboardFocus") == true
        } catch (ignored: Throwable) { false }
    }

    companion object {
        @JvmField @Volatile var jeiRuntime: IJeiRuntime? = null
        val READY_CALLBACKS = ArrayList<Runnable>()
        val FAVORITE_RECIPES: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()

        fun setJeiRuntime(runtime: IJeiRuntime?) {
            synchronized(READY_CALLBACKS) {
                jeiRuntime = runtime
                if (runtime == null) return
                for (cb in READY_CALLBACKS) { try { cb.run() } catch (ignored: Throwable) {} }
                READY_CALLBACKS.clear()
            }
        }
    }
}
