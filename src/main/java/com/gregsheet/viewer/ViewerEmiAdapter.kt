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

    override fun computeFingerprint() = try { bakedRecipes().let { if (it.isEmpty()) CoreModelRecipe.Fingerprint.EMPTY
        else Viewer.fingerprint(viewerId, it.size, it.map { r -> r?.id }) } } catch (t: Throwable) {
        CoreModelRecipe.Fingerprint.EMPTY
    }
    override fun collectSearchableRecipes(): List<CoreModelRecipe.Searchable> =
        try { bakedRecipes().mapNotNull { r -> try { ClientSearch.buildIndex(r) } catch (ignored: Throwable) { null } } } catch (t: Throwable) { emptyList() }

    override fun convertToNode(viewerRecipe: Any?) = when (viewerRecipe) {
        is EmiRecipe -> ViewerEmi.Converter.convert(viewerRecipe)
        is CoreModelNode -> viewerRecipe.copy()
        else -> null
    }

    override fun displayRecipes(ingredient: CoreModelRecipe.Stack) = display(ingredient, Toggle.ON)
    override fun displayUses(ingredient: CoreModelRecipe.Stack) = display(ingredient, Toggle.OFF)
    fun display(ingredient: CoreModelRecipe.Stack, recipes: Toggle) =
        try { lookUp(ViewerEmi.Stacks.toEmiStack(ingredient), recipes) } catch (ignored: Throwable) { false }
    override fun handleHoveredIngredientLookup(hoveredIngredient: Any?, isRecipes: Toggle) = lookUp(hoveredIngredient as? EmiIngredient, isRecipes)

    /** Opens EMI on the recipes making the ingredient (recipes on), or using it. */
    fun lookUp(ingredient: EmiIngredient?, recipes: Toggle): Boolean {
        if (ingredient == null || ingredient.isEmpty) return false
        if (recipes == Toggle.ON) EmiApi.displayRecipes(ingredient)
        else EmiApi.displayUses(ingredient)
        return true
    }

    /** Recipes favourited in EMI, plus every recipe making a favourited stack. */
    override val favoriteRecipeIds: Set<ResourceLocation> get() {
        val ids = HashSet<ResourceLocation>()
        try {
            val rm = EmiApi.getRecipeManager()
            for (favs in listOf(EmiFavorites.favorites, EmiFavorites.favoriteSidebar)) {
                for (fav in favs ?: continue) {
                    if (fav == null) continue
                    val id = fav.recipe?.id
                    if (id != null) { ids.add(id) }
                    else if (rm != null) { for (stack in fav.emiStacks) { rm.getRecipesByOutput(stack)?.forEach { r -> r?.id?.let { ids.add(it) } } } }
                }
            }
        } catch (ignored: Throwable) {}
        return ids
    }

    override fun isFavorite(viewerRecipe: Any?) = (viewerRecipe as? EmiRecipe)?.id.let { it != null && favoriteRecipeIds.contains(it) }

    override fun toggleFavorite(viewerRecipe: Any?) {
        if (viewerRecipe !is EmiRecipe) return
        try {
            val stack = viewerRecipe.outputs.firstOrNull()
            val favorites = EmiFavorites.favorites
            if (stack == null || favorites == null) return
            val existing = favorites.firstOrNull { it.recipe != null && viewerRecipe.id != null && viewerRecipe.id == it.recipe.id }
            if (existing != null) EmiFavorites.removeFavorite(existing)
            else EmiFavorites.addFavorite(stack, viewerRecipe)
            ClientSearch.Cache.notifyFavoritesChanged()
        } catch (ignored: Throwable) {}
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
            viewerRecipe.inputs.filter { !it.isEmpty && it.emiStacks.isNotEmpty() }.map { it.emiStacks[0].copy().setAmount(it.amount) }, PowerFlow.CONSUMER,
            viewerRecipe.outputs,
            { s -> (matchedOutputId != null && matchedOutputId == s.id) || (matchedOutputName != null && s.name != null && matchedOutputName.equals(s.name.string,
                ignoreCase = true)) },
            { s, x ->
                s.render(graphics, x, rowY + 8, 0f)
                /** EMI draws a count on items only. */
                if (s.key is Fluid && s.amount > 0) Viewer.drawAmount(graphics, s.amount.toDouble(), CoreModelRecipe.Stack.Type.FLUID, x, rowY + 8)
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

    override val isSearchFieldFocused: Boolean get() {
        try { if (EmiApi.isSearchFocused()) return true } catch (ignored: Throwable) {}
        return try {
            val search = EmiScreenManager.search
            search != null
                && (search.isFocused || search.canConsumeInput() || Reflect.get(search, "isFocused") == true || Reflect.get(search, "highlight") == true)
        } catch (ignored: Throwable) { false }
    }
}
