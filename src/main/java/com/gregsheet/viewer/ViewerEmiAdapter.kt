package com.gregsheet.viewer
import com.gregsheet.client.ClientSearch
import com.gregsheet.core.*
import dev.emi.emi.api.EmiApi
import dev.emi.emi.api.recipe.*
import dev.emi.emi.api.stack.*
import dev.emi.emi.bom.BoM
import dev.emi.emi.config.SidebarType
import dev.emi.emi.runtime.*
import dev.emi.emi.screen.EmiScreenManager
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.Item
import net.minecraft.world.level.material.Fluid


/** Created by [Viewer] only when EMI is loaded. */
class ViewerEmiAdapter : Viewer.Adapter {
    override val viewerId = "emi"
    override val isAvailable get() = ModCompat.isEmiLoaded()
    override val isRecipeBakingComplete get() = ViewerEmi.Lifecycle.isEmiRecipeBakingComplete()
    override fun runWhenReady(callback: Runnable?) { ViewerEmi.Lifecycle.runWhenEmiReady(callback) }
    override fun earliestTier(id: ResourceLocation?) = ViewerEmi.Progression.of(id)
    override fun need(recipeId: ResourceLocation?) = ViewerEmi.Progression.known()?.recipes?.get(recipeId)
    override fun buildTier(id: ResourceLocation) = ViewerEmi.BuildLevel.of(id)

    /** EMI's recipes once it has baked them, else none. */
    fun bakedRecipes(): List<EmiRecipe?> = if (!ViewerEmi.Lifecycle.isEmiRecipeBakingComplete()) listOf() else EmiApi.getRecipeManager()?.recipes ?: listOf()

    override fun computeFingerprint() =
        attempt { bakedRecipes().takeIf { it.isNotEmpty() }?.let { Viewer.fingerprint(viewerId, it.size, it.map { r -> r?.id }) } } ?: CoreModelRecipe.Fingerprint.EMPTY

    override fun collectSearchableRecipes(): List<Searchable> =
        attempt { bakedRecipes().mapNotNull { r -> attempt { ClientSearch.buildIndex(r) } } } ?: emptyList()

    override fun convertToNode(viewerRecipe: Any?) = when (viewerRecipe) {
        is EmiRecipe -> ViewerEmi.Converter.convert(viewerRecipe)
        is CoreModelNode -> viewerRecipe.copy()
        else -> null
    }

    override fun kept(viewerRecipe: Any?) = (viewerRecipe as? EmiRecipe)?.catalysts.orEmpty().mapNotNull {
        ViewerEmi.Converter.convertEmiStack(ViewerEmi.Stacks.common(it), it.amount.toDouble(), 0.0)
    }.filter { !RecipeConversion.isDummyConditionMarker(it.id) }

    override fun displayRecipes(ingredient: Stack) = display(ingredient, ON)
    override fun displayUses(ingredient: Stack) = display(ingredient, OFF)
    fun display(ingredient: Stack, recipes: Toggle) = attempt { lookUp(ViewerEmi.Stacks.toEmiStack(ingredient), recipes) } ?: false
    override fun handleHoveredIngredientLookup(hoveredIngredient: Any?, isRecipes: Toggle) = lookUp(hoveredIngredient as? EmiIngredient, isRecipes)

    /** Opens EMI on the recipes making the ingredient (recipes on), or using it. */
    fun lookUp(ingredient: EmiIngredient?, recipes: Toggle): Boolean {
        if (ingredient == null || ingredient.isEmpty) return false
        if (recipes == ON) EmiApi.displayRecipes(ingredient)
        else EmiApi.displayUses(ingredient)
        return true
    }

    /** Recipes favourited in EMI, plus every recipe making a favourited stack. */
    override val favoriteRecipeIds: Set<ResourceLocation> get() {
        val ids = HashSet<ResourceLocation>()
        attempt {
            val rm = EmiApi.getRecipeManager()
            for (favs in listOf(EmiFavorites.favorites, EmiFavorites.favoriteSidebar)) {
                for (fav in favs ?: continue) {
                    if (fav == null) continue
                    val id = fav.recipe?.id
                    if (id != null) { ids.add(id) }
                    else if (rm != null) { for (stack in fav.emiStacks) { rm.getRecipesByOutput(stack)?.forEach { r -> r?.id?.let { ids.add(it) } } } }
                }
            }
        }
        return ids
    }

    /** Only the player's own hearts, not the defaults a pack brings. */
    override val heartedRecipeIds: Set<ResourceLocation> get() = BoM.addedRecipes.values.mapNotNullTo(HashSet()) { it?.id }

    override fun isFavorite(viewerRecipe: Any?) = (viewerRecipe as? EmiRecipe)?.id.let { it != null && favoriteRecipeIds.contains(it) }

    override fun toggleFavorite(viewerRecipe: Any?) {
        if (viewerRecipe !is EmiRecipe) return
        attempt {
            val stack = viewerRecipe.outputs.firstOrNull()
            val favorites = EmiFavorites.favorites
            if (stack == null || favorites == null) return
            val existing = favorites.firstOrNull { it.recipe != null && viewerRecipe.id != null && viewerRecipe.id == it.recipe.id }
            if (existing != null) EmiFavorites.removeFavorite(existing)
            else EmiFavorites.addFavorite(stack, viewerRecipe)
            ClientSearch.Cache.notifyFavoritesChanged()
        }
    }

    override fun handleHoveredIngredientClick(hoveredIngredient: Any?, searchBox: EditBox?): Boolean {
        if (hoveredIngredient !is EmiIngredient || hoveredIngredient.isEmpty || hoveredIngredient.emiStacks.isEmpty()) return false
        if (searchBox != null) {
            searchBox.value = hoveredIngredient.emiStacks[0].name.string
            searchBox.isFocused = true
        }
        return true
    }

    override fun renderRowIcon(graphics: GuiGraphics, viewerRecipe: Any?, listX: Int, rowY: Int, matchedOutputId: ResourceLocation?,
        matchedOutputName: String?) = when (viewerRecipe) {
        is EmiRecipe -> Viewer.renderRowIcon(graphics, listX, rowY,
            viewerRecipe.inputs.filter { !it.isEmpty && it.emiStacks.isNotEmpty() }.map { ViewerEmi.Stacks.common(it).copy().setAmount(it.amount) },
            PowerFlow.CONSUMER, viewerRecipe.outputs,
            { s -> (matchedOutputId != null && matchedOutputId == s.id) || (matchedOutputName != null && s.name != null && matchedOutputName.equals(s.name.string,
                ignoreCase = true)) },
            { s, x ->
                s.render(graphics, x, rowY + 8, 0f)
                /** EMI draws a count on items only. */
                if (s.key is Fluid && s.amount > 0) Viewer.drawAmount(graphics, s.amount.toDouble(), StackType.FLUID, x, rowY + 8)
                ViewerEmi.Formulas.write(graphics, s, x, rowY + 8, if (s.amount > 1) 10.5f else 16f, 200f)
            })
        is CoreModelNode -> Viewer.renderNodeRowIcon(graphics, viewerRecipe, listX, rowY, matchedOutputId, matchedOutputName)
        else -> 58
    }

    override val isBoMGoalRegistrationSupported get() = true

    /** Sets the parts list as EMI's craft goal, resolving each part to its first known recipe. */
    @Suppress("DEPRECATION")
    override fun registerBoMGoal(summary: CoreCatalogParts.Summary?) {
        val mc = Minecraft.getInstance()
        if (summary == null || mc.player == null) return
        try {
            BoM.setGoal(ViewerEmi.PartsRecipe(summary))
            BoM.craftingMode = true
            BoM.tree?.let { tree ->
                val recipeManager = EmiApi.getRecipeManager()
                for (item in summary.aggregatedItems) {
                    val itemStack = item.resolveItemStack()
                    if (itemStack.isEmpty) continue
                    val stack = EmiStack.of(itemStack, 1)
                    (BoM.getRecipe(stack) ?: recipeManager?.getRecipesByOutput(stack)?.firstOrNull())?.let { tree.addResolution(stack, it) }
                }
                tree.recalculate()
                val inv = EmiPlayerInventory(mc.player)
                tree.calculateProgress(inv)
                EmiFavorites.updateSynthetic(inv)
            }
            EmiPersistentData.save()
            EmiScreenManager.repopulatePanels(SidebarType.FAVORITES)
            mc.player!!.displayClientMessage(Component.translatable("message.gregsheet.bom_registered_emi", summary.totalUniqueItemTypes), true)
        } catch (t: Throwable) { mc.player?.displayClientMessage(Component.literal("§c[Gregsheet] Failed to register EMI BoM: " + t.message), false) }
    }

    override fun showPinned(left: Map<Item, Int>) { ViewerEmi.Pins.left = left }

    /** Not the search box's `highlight`: a double-click on it turns that on, to light up matching items, and it stays on while nobody types. */
    override val isSearchFieldFocused: Boolean get() = EmiApi.isSearchFocused()
}
