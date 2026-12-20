package com.gtceu.calcboard.viewer

import com.gtceu.calcboard.client.*
import com.gtceu.calcboard.client.ClientGui.Safety.clickSound
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.text
import dev.emi.emi.api.EmiApi
import dev.emi.emi.api.recipe.*
import dev.emi.emi.api.stack.*
import dev.emi.emi.bom.BoM
import dev.emi.emi.runtime.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import org.lwjgl.glfw.GLFW
import java.util.UUID
import java.util.WeakHashMap
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The left dock's Favorites tab when EMI is loaded: EMI's favourites in a list, a flyout right of the dock with the
 * recipes of a hovered stack favourite, and a recipe preview card beside them. Rows can be clicked or dragged onto the board.
 */
class ViewerEmiFavorites(val screen: ClientGuiScreen) : ClientGuiWidgets.FavoritesDockHandler {
    /** The favourites list and the flyout each have their own scroll bar. */
    val scroll = Scroll()
    val subScroll = Scroll()
    var activeFlyoutFavorite: EmiFavorite? = null
    var activeFlyoutRecipes: List<EmiRecipe> = ArrayList()
    var draggingFavorite: EmiFavorite? = null
    var draggingFlyoutRecipe: EmiRecipe? = null
    var dragStartX = 0.0
    var dragStartY = 0.0
    var isDragging = Toggle.OFF
    var hoveredFavorite: EmiFavorite? = null
    var hoveredFavRowY = 0
    var activePreviewRecipe: EmiRecipe? = null
    var activePreviewRowY = 0

    init {
        ClientSearchFilter.Config.getInstance().addChangeListener {
            clearCache()
            activeFlyoutFavorite?.let { fav ->
                activeFlyoutRecipes = findRecipesForFavorite(fav)
                if (activeFlyoutRecipes.isEmpty()) closeFlyout()
                else subScroll.fit(activeFlyoutRecipes.size * SUB_ROW_HEIGHT, subListH)
            }
        }
    }

    // The list fills the dock's content area; the flyout opens right of the dock.
    val dockW get() = screen.dock.width() - 1
    val dockY get() = screen.dock.contentTop()
    val listY get() = dockY + 2
    val listH get() = screen.dock.bottom() - listY - 2
    val subX get() = screen.dock.width() + 3
    val subH get() = min(260, screen.dock.bottom() - dockY)
    val subListY get() = dockY + HEADER_HEIGHT + 2
    val subListH get() = subH - HEADER_HEIGHT - 4
    fun onFlyout(x: Double, y: Double) = activeFlyoutFavorite != null && hit(x, y, subX, dockY, SUB_WIDTH, subH)
    fun onRemoveButton(x: Double, y: Double, rowY: Int) = hit(x, y, dockW - 17, rowY + 5, 10, 12)
    fun onAddButton(x: Double, y: Double, rowY: Int) = hit(x, y, subX + SUB_WIDTH - ADD_W - 6, rowY + 6, ADD_W, 16)

    override fun onHidden() {
        closeFlyout()
        scroll.dragging = Toggle.OFF
        subScroll.dragging = Toggle.OFF
        draggingFavorite = null
        draggingFlyoutRecipe = null
        isDragging = Toggle.OFF
    }

    fun closeFlyout() {
        activeFlyoutFavorite = null
        activeFlyoutRecipes = emptyList()
        subScroll.y = 0.0
        subScroll.dragging = Toggle.OFF
        activePreviewRecipe = null
        hoveredFavorite = null
    }

    override fun isEmiLoading() = try { !EmiReloadManager.isLoaded() || EmiApi.getRecipeManager()?.recipes?.isEmpty() != false } catch (ignored: Throwable) { false }

    /** EMI's favourites sidebar (or its favourites list), without recipe favourites from filtered categories. */
    fun favorites(): List<EmiFavorite> = ((try { if (!blank(EmiFavorites.favoriteSidebar)) EmiFavorites.favoriteSidebar else EmiFavorites.favorites } catch (ignored: Throwable) { null }) ?: listOf()).filter { it != null && !isExcluded(it.recipe) }

    /** A recipe favourite: its recipe. A stack: recipes making it or run by it, EMI's default first. */
    fun findRecipesForFavorite(fav: EmiFavorite): List<EmiRecipe> = FAVORITE_RECIPES_CACHE.getOrPut(fav) {
        fav.recipe?.let { return@getOrPut if (isExcluded(it)) listOf() else listOf(it) }
        val found = LinkedHashSet<EmiRecipe>()
        val rm = EmiApi.getRecipeManager()
        if (rm == null || fav.emiStacks.isEmpty()) return@getOrPut listOf()
        val defaultRecipe = try { fav.emiStacks.firstNotNullOfOrNull { stack -> BoM.getRecipe(stack)?.takeIf { !isExcluded(it) } } } catch (ignored: Throwable) { null }
        for (stack in fav.emiStacks) {
            addRecipes(rm.getRecipesByOutput(stack), found)
            try {
                for (cat in rm.categories) {
                    val workstations = rm.getWorkstations(cat)
                    if (isExcluded(cat) || workstations == null) continue
                    if (workstations.any { ws -> ws?.emiStacks?.any { it != null && it.isEqual(stack) } == true }) addRecipes(rm.getRecipes(cat), found)
                }
            } catch (ignored: Throwable) {}
        }
        if (defaultRecipe != null && found.remove(defaultRecipe)) listOf(defaultRecipe) + found else found.toList()
    }

    // Preview card: a hovered flyout row, else a hovered recipe favourite.
    fun previewRecipe() = activePreviewRecipe ?: hoveredFavorite?.recipe
    fun previewRowY() = if (activePreviewRecipe != null) activePreviewRowY else hoveredFavRowY
    fun previewAnchorX() = if (activeFlyoutFavorite != null) subX + SUB_WIDTH + 6 else dockW + 6
    fun previewBounds(recipe: EmiRecipe): IntArray? = ClientSearchPreview.calculateEmiPreviewBounds(recipe, previewAnchorX(), previewRowY(), screen.width, screen.height)
    fun previewIngredientAt(recipe: EmiRecipe, mouseX: Double, mouseY: Double) = ClientSearchPreview.getEmiHoveredIngredient(recipe, previewAnchorX(), previewRowY(), mouseX.toInt(), mouseY.toInt(), screen.width, screen.height) as? EmiIngredient

    fun spawnAtCenter(recipe: EmiRecipe) {
        val pos = screen.screenCenterCanvasPosition
        spawnRecipeNode(recipe, pos[0], pos[1])
    }

    fun spawnRecipeNode(recipe: EmiRecipe, canvasX: Double, canvasY: Double) { if (Viewer.placeRecipe(recipe, canvasX, canvasY).isNotEmpty()) Viewer.announceRecipeAdded(extractRecipeDisplayName(recipe), screen) }

    /** Over the preview card: R / U look up the hovered ingredient, Space / Enter add the recipe. */
    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        val preview = previewRecipe()
        if (preview == null || !inside(previewBounds(preview), screen.lastMouseX, screen.lastMouseY)) return false
        val ing = previewIngredientAt(preview, screen.lastMouseX, screen.lastMouseY)
        when {
            ing != null && keyCode == GLFW.GLFW_KEY_R -> EmiApi.displayRecipes(ing)
            ing != null && keyCode == GLFW.GLFW_KEY_U -> EmiApi.displayUses(ing)
            keyCode == GLFW.GLFW_KEY_SPACE || keyCode == GLFW.GLFW_KEY_ENTER -> spawnAtCenter(preview)
            else -> return false
        }
        return true
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        // Preview card: left click looks up recipes for an ingredient (or adds the recipe), right click looks up uses.
        val preview = previewRecipe()
        if (preview != null && inside(previewBounds(preview), mouseX, mouseY)) {
            val ing = previewIngredientAt(preview, mouseX, mouseY)
            if (ing != null && (button == 0 || button == 1)) {
                if (button == 0) EmiApi.displayRecipes(ing)
                else EmiApi.displayUses(ing)
            }
            else if (button == 0) { spawnAtCenter(preview) }
            return true
        }
        if (activeFlyoutRecipes.isNotEmpty() && onFlyout(mouseX, mouseY)) {
            if (button == 0 && subScroll.click(mouseX, mouseY, subX + SUB_WIDTH, subListY, subListH, activeFlyoutRecipes.size * SUB_ROW_HEIGHT)) return true
            val row = rowAt(mouseX, mouseY, subX, SUB_WIDTH, subListY, subListH, SUB_ROW_HEIGHT, subScroll.y, activeFlyoutRecipes.size)
            if (row >= 0 && button == 0) {
                if (onAddButton(mouseX, mouseY, rowTop(subListY, row, SUB_ROW_HEIGHT, subScroll.y))) spawnAtCenter(activeFlyoutRecipes[row])
                else startDrag(null, activeFlyoutRecipes[row], mouseX, mouseY)
            }
            return true
        }
        val favorites = favorites()
        if (button == 0 && scroll.click(mouseX, mouseY, dockW, listY, listH, favorites.size * ROW_HEIGHT)) return true
        val row = rowAt(mouseX, mouseY, 0, dockW, listY, listH, ROW_HEIGHT, scroll.y, favorites.size)
        if (row < 0 || (button != 0 && button != 1)) return false
        if (button == 1 || onRemoveButton(mouseX, mouseY, rowTop(listY, row, ROW_HEIGHT, scroll.y))) {
            EmiFavorites.removeFavorite(favorites[row])
            clearCache()
            closeFlyout()
            clickSound(0.8f)
        }
        else { startDrag(favorites[row], null, mouseX, mouseY) }
        return true
    }

    fun startDrag(fav: EmiFavorite?, recipe: EmiRecipe?, mouseX: Double, mouseY: Double) {
        draggingFavorite = fav
        draggingFlyoutRecipe = recipe
        dragStartX = mouseX
        dragStartY = mouseY
        isDragging = Toggle.OFF
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
        if (button != 0) return false
        when {
            scroll.dragging == Toggle.ON -> scroll.drag(mouseY, listY, listH, favorites().size * ROW_HEIGHT)
            subScroll.dragging == Toggle.ON -> if (activeFlyoutFavorite != null) subScroll.drag(mouseY, subListY, subListH, activeFlyoutRecipes.size * SUB_ROW_HEIGHT)
            draggingFavorite != null || draggingFlyoutRecipe != null -> if (isDragging == Toggle.OFF && hypot(mouseX - dragStartX, mouseY - dragStartY) > 5) isDragging = Toggle.ON
            else -> return false
        }
        return true
    }

    /** Drop moves a dragged row; a click adds the recipe at screen centre, or opens a stack's flyout. */
    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == 0 && (scroll.dragging == Toggle.ON || subScroll.dragging == Toggle.ON)) {
            scroll.dragging = Toggle.OFF
            subScroll.dragging = Toggle.OFF
            return true
        }
        val fav = draggingFavorite
        val recipe = draggingFlyoutRecipe
        if (fav == null && recipe == null) return false
        val pos = if (isDragging == Toggle.ON) doubleArrayOf(screen.toCanvasX(mouseX), screen.toCanvasY(mouseY)) else screen.screenCenterCanvasPosition
        if (recipe != null) { spawnRecipeNode(recipe, pos[0], pos[1]) }
        else if (fav != null && (isDragging == Toggle.ON || fav.recipe != null)) {
            Viewer.placeRecipe(resolveRecipeNode(fav), pos[0], pos[1])
            Viewer.announceRecipeAdded(extractFavoriteName(fav), screen)
        }
        else if (fav != null) {
            activeFlyoutFavorite = fav
            activeFlyoutRecipes = findRecipesForFavorite(fav)
            subScroll.y = 0.0
        }
        draggingFlyoutRecipe = null
        draggingFavorite = null
        isDragging = Toggle.OFF
        return true
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
        if (activeFlyoutRecipes.isNotEmpty() && subScroll.max > 0 && onFlyout(mouseX, mouseY)) {
            subScroll.wheel(delta, SUB_ROW_HEIGHT)
            return true
        }
        if (scroll.max > 0 && hit(mouseX, mouseY, 0, dockY, dockW, screen.dock.bottom() - dockY)) {
            scroll.wheel(delta, ROW_HEIGHT)
            return true
        }
        return false
    }

    override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val font = Minecraft.getInstance().font
        val favorites = favorites()
        hoveredFavorite = null
        if (screen.dialogManager.isAnyModalOpen || activeFlyoutFavorite?.let { it !in favorites } == true) closeFlyout()
        graphics.pose().pushPose()
        graphics.pose().translate(0f, 0f, 10f)
        val mx = mouseX.toDouble()
        val my = mouseY.toDouble()
        // Close the flyout once the mouse leaves the dock, the flyout, the preview card and the gap between them.
        val previewBounds = previewRecipe()?.let { previewBounds(it) }
        val mouseInPreview = inside(previewBounds, mx, my)
        val mouseInDockArea = hit(mx, my, 0, dockY, if (activeFlyoutFavorite != null) subX + SUB_WIDTH else dockW, screen.dock.bottom() - dockY)
        val mouseInBridge = activeFlyoutFavorite != null && previewBounds != null && mouseX >= subX + SUB_WIDTH && mouseX <= previewBounds[0] && mouseY >= min(dockY, previewBounds[1]) && mouseY <= max(dockY + subH, previewBounds[1] + previewBounds[3])
        if (scroll.dragging == Toggle.OFF && subScroll.dragging == Toggle.OFF && isDragging == Toggle.OFF && !mouseInDockArea && !mouseInPreview && !mouseInBridge) closeFlyout()
        if (favorites.isEmpty()) {
            if (isEmiLoading()) { drawCenteredLines(graphics, font, Component.translatable("gui.gtcalcboard.favorites_dock.syncing"), listY + 16, ClientGui.Theme.MUTED) }
            else {
                drawCenteredLines(graphics, font, Component.translatable("gui.gtcalcboard.favorites_dock.empty"), listY + 16, ClientGui.Theme.MUTED)
                drawCenteredLines(graphics, font, Component.translatable("gui.gtcalcboard.favorites_dock.empty_hint"), listY + 30, ClientGui.Theme.FAINT)
            }
        }
        else { renderFavoritesList(graphics, font, favorites, if (mouseInPreview) Toggle.ON else Toggle.OFF, mx, my) }
        if (activeFlyoutRecipes.isNotEmpty()) activeFlyoutFavorite?.let { renderFlyout(graphics, font, it, mx, my) }
        if (isDragging == Toggle.ON && (draggingFavorite != null || draggingFlyoutRecipe != null)) {
            graphics.pose().pushPose()
            graphics.pose().translate(0f, 0f, 300f)
            drawIcon(graphics, draggingFlyoutRecipe?.let { recipeIcon(it, null) } ?: draggingFavorite?.let { favoriteIcon(it) }, mouseX - 8, mouseY - 8)
            graphics.pose().popPose()
        }
        graphics.pose().popPose()
    }

    fun drawCenteredLines(graphics: GuiGraphics, font: Font, text: Component, y: Int, color: Int) { font.split(text, dockW - 16).forEachIndexed { i, line -> graphics.drawString(font, line, (dockW - font.width(line)) / 2, y + 11 * i, color, false) } }

    fun renderFavoritesList(graphics: GuiGraphics, font: Font, favorites: List<EmiFavorite>, mouseInPreview: Toggle, mouseX: Double, mouseY: Double) {
        val totalH = favorites.size * ROW_HEIGHT
        scroll.fit(totalH, listH)
        val barDragging = scroll.dragging == Toggle.ON || subScroll.dragging == Toggle.ON
        ClientGui.Scissor.enableScissor(graphics, 0, listY, dockW, listY + listH)
        for ((i, fav) in favorites.withIndex()) {
            val rowY = rowTop(listY, i, ROW_HEIGHT, scroll.y)
            if (rowY + ROW_HEIGHT < listY || rowY > listY + listH) continue
            val rowHover = !barDragging && !(scroll.max > 0 && mouseX >= dockW - SCROLLBAR_HIT_WIDTH) && hit(mouseX, mouseY, 2, rowY, dockW - 4, ROW_HEIGHT)
            // Hovering a row opens its flyout, unless the mouse is on its way into the preview card.
            if (rowHover) {
                hoveredFavorite = fav
                hoveredFavRowY = rowY
                if (activeFlyoutFavorite !== fav && mouseInPreview == Toggle.OFF) {
                    activeFlyoutFavorite = fav
                    activeFlyoutRecipes = findRecipesForFavorite(fav)
                    subScroll.y = 0.0
                }
                ClientGui.Theme.hoverBox(graphics, 2, rowY, dockW - 4, ROW_HEIGHT - 1)
            }
            else if (activeFlyoutFavorite === fav) { graphics.fill(2, rowY, dockW - 2, rowY + ROW_HEIGHT - 1, ClientGui.Theme.CARD_LINE) }
            drawIcon(graphics, favoriteIcon(fav), 6, rowY + 3)
            val showRemove = rowHover || activeFlyoutFavorite === fav
            graphics.drawString(font, font.plainSubstrByWidth(extractFavoriteName(fav), dockW - 26 - (if (showRemove) 20 else 6)), 26, rowY + 7, ClientGui.Theme.TEXT, false)
            if (showRemove) graphics.drawString(font, "✕", dockW - 17, rowY + 6, if (!barDragging && onRemoveButton(mouseX, mouseY, rowY)) ClientGui.Theme.PROBLEM else ClientGui.Theme.FAINT, false)
        }
        graphics.disableScissor()
        scroll.render(graphics, dockW, listY, listH, totalH, mouseX, mouseY)
    }

    /** The recipes of the hovered stack favourite, EMI's default one starred. */
    fun renderFlyout(graphics: GuiGraphics, font: Font, fav: EmiFavorite, mouseX: Double, mouseY: Double) {
        graphics.fill(subX, dockY, subX + SUB_WIDTH, dockY + subH, ClientGui.Theme.PANEL)
        graphics.renderOutline(subX, dockY, SUB_WIDTH, subH, ClientGui.Theme.CARD_LINE)
        val count = activeFlyoutRecipes.size.toString()
        graphics.fill(subX + 1, dockY + 1, subX + SUB_WIDTH - 1, dockY + HEADER_HEIGHT, ClientGui.Theme.BAR)
        graphics.fill(subX + 1, dockY + HEADER_HEIGHT, subX + SUB_WIDTH - 1, dockY + HEADER_HEIGHT + 1, ClientGui.Theme.LINE)
        val title = font.plainSubstrByWidth(extractFavoriteName(fav), SUB_WIDTH - 16 - font.width(count))
        graphics.drawString(font, title, subX + 6, dockY + 5, ClientGui.Theme.TEXT, false)
        graphics.drawString(font, count, subX + 10 + font.width(title), dockY + 5, ClientGui.Theme.FAINT, false)
        val totalH = activeFlyoutRecipes.size * SUB_ROW_HEIGHT
        subScroll.fit(totalH, subListH)
        val barDragging = scroll.dragging == Toggle.ON || subScroll.dragging == Toggle.ON
        ClientGui.Scissor.enableScissor(graphics, subX, subListY, subX + SUB_WIDTH, subListY + subListH)
        val preferredWs = fav.emiStacks.firstOrNull()?.itemStack?.let { keyOf(it.item) }
        val textW = SUB_WIDTH - 31 - ADD_W - 6
        for ((i, recipe) in activeFlyoutRecipes.withIndex()) {
            val rowY = rowTop(subListY, i, SUB_ROW_HEIGHT, subScroll.y)
            if (rowY + SUB_ROW_HEIGHT < subListY || rowY > subListY + subListH) continue
            if (!barDragging && !(subScroll.max > 0 && mouseX >= subX + SUB_WIDTH - SCROLLBAR_HIT_WIDTH) && hit(mouseX, mouseY, subX + 2, rowY, SUB_WIDTH - 4, SUB_ROW_HEIGHT)) {
                activePreviewRecipe = recipe
                activePreviewRowY = rowY
                ClientGui.Theme.hoverBox(graphics, subX + 2, rowY, SUB_WIDTH - 4, SUB_ROW_HEIGHT - 1)
            }
            drawIcon(graphics, recipeIcon(recipe, preferredWs), subX + 5, rowY + 6)
            val textX = if (isDefaultRecipe(fav, recipe)) graphics.drawString(font, "★ ", subX + 25, rowY + 4, ClientGui.Theme.SELECTED, false) else subX + 25
            graphics.drawString(font, font.plainSubstrByWidth(recipeRowName(recipe, preferredWs), subX + 25 + textW - textX), textX, rowY + 4, ClientGui.Theme.TEXT, false)
            graphics.drawString(font, font.plainSubstrByWidth(workstationName(recipe), textW), subX + 25, rowY + 15, ClientGui.Theme.MUTED, false)
            val addBtnX = subX + SUB_WIDTH - ADD_W - 6
            val addHover = !barDragging && onAddButton(mouseX, mouseY, rowY)
            graphics.fill(addBtnX, rowY + 6, addBtnX + ADD_W, rowY + 22, if (addHover) ClientGui.Theme.CARD_LINE else ClientGui.Theme.CARD)
            graphics.renderOutline(addBtnX, rowY + 6, ADD_W, 16, if (addHover) ClientGui.Theme.HOVER_LINE else ClientGui.Theme.CARD_LINE)
            graphics.drawCenteredString(font, text("gui.gtcalcboard.favorites_dock.add"), addBtnX + ADD_W / 2, rowY + 10, ClientGui.Theme.TEXT)
        }
        graphics.disableScissor()
        subScroll.render(graphics, subX + SUB_WIDTH, subListY, subListH, totalH, mouseX, mouseY)
    }

    override fun renderTooltips(graphics: GuiGraphics, font: Font, mouseX: Int, mouseY: Int): Boolean {
        if (isDragging == Toggle.ON) return false
        val preview = activePreviewRecipe
        if (preview != null && activeFlyoutFavorite != null) {
            ClientSearchPreview.renderEmiPreviewDirect(graphics, preview, subX + SUB_WIDTH + 6, activePreviewRowY, mouseX, mouseY, 0f, screen.width, screen.height)
            return true
        }
        val hovered = hoveredFavorite ?: return onFlyout(mouseX.toDouble(), mouseY.toDouble())
        val recipe = hovered.recipe
        if (recipe != null) { ClientSearchPreview.renderEmiPreviewDirect(graphics, recipe, dockW + 6, hoveredFavRowY, mouseX, mouseY, 0f, screen.width, screen.height) }
        else { ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, ClientRenderTooltips.Tip().line(extractFavoriteName(hovered)).line(text("gui.gtcalcboard.recipes_count", findRecipesForFavorite(hovered).size)).hint(text("gui.gtcalcboard.favorites_dock.hover_flyout_hint")).hint(text("gui.gtcalcboard.favorites_dock.click_hint")).hint(text("gui.gtcalcboard.favorites_dock.remove_hint")), mouseX, mouseY, screen.width, screen.height) }
        return true
    }

    /** Scroll position of one list and its draggable scroll bar. */
    class Scroll {
        var y = 0.0
        var max = 0.0
        var dragging = Toggle.OFF
        var grabOffset = 0.0

        fun fit(contentH: Int, viewH: Int) {
            max = (contentH - viewH).coerceAtLeast(0).toDouble()
            y = clamp(y)
        }

        fun clamp(value: Double) = value.coerceAtMost(max).coerceAtLeast(0.0)
        fun wheel(delta: Double, step: Int) { y = clamp(y - delta * step) }
        fun thumbHeight(listH: Int, totalH: Int) = (listH.toFloat() / totalH * listH).toInt().coerceAtLeast(MIN_SCROLLBAR_HEIGHT)
        fun thumbY(listY: Int, listH: Int, thumbH: Int) = (listY + (y / max) * (listH - thumbH)).toInt()
        fun onBar(mouseX: Double, mouseY: Double, right: Int, listY: Int, listH: Int) = hit(mouseX, mouseY, right - SCROLLBAR_HIT_WIDTH, listY, SCROLLBAR_HIT_WIDTH, listH)

        /** A press in the bar column left of `right`: grab the thumb, or jump so the thumb centres on the mouse. */
        fun click(mouseX: Double, mouseY: Double, right: Int, listY: Int, listH: Int, totalH: Int): Boolean {
            if (max <= 0 || !onBar(mouseX, mouseY, right, listY, listH)) return false
            val thumbH = thumbHeight(listH, totalH)
            val top = thumbY(listY, listH, thumbH)
            if (mouseY >= top && mouseY <= top + thumbH) { grabOffset = mouseY - top }
            else {
                y = clamp((mouseY - listY - thumbH / 2.0) / (listH - thumbH).toDouble().coerceAtLeast(1.0) * max)
                grabOffset = thumbH / 2.0
            }
            dragging = Toggle.ON
            return true
        }

        fun drag(mouseY: Double, listY: Int, listH: Int, totalH: Int) { if (max > 0) y = clamp((mouseY - listY - grabOffset) / (listH - thumbHeight(listH, totalH)).toDouble().coerceAtLeast(1.0) * max) }

        fun render(graphics: GuiGraphics, right: Int, listY: Int, listH: Int, totalH: Int, mouseX: Double, mouseY: Double) {
            if (max <= 0) return
            val thumbH = thumbHeight(listH, totalH)
            val top = thumbY(listY, listH, thumbH)
            val trackX = right - SCROLLBAR_TRACK_WIDTH - 1
            graphics.fill(trackX, listY, trackX + SCROLLBAR_TRACK_WIDTH, listY + listH, ClientGui.Theme.BAR)
            graphics.fill(trackX, top, trackX + SCROLLBAR_TRACK_WIDTH, top + thumbH, if (dragging == Toggle.ON || onBar(mouseX, mouseY, right, listY, listH)) ClientGui.Theme.TEXT else ClientGui.Theme.HOVER_LINE)
        }
    }

    companion object {
        const val HEADER_HEIGHT = 18
        const val ROW_HEIGHT = 22
        const val ADD_W = 28
        const val SUB_WIDTH = 185
        const val SUB_ROW_HEIGHT = 28
        const val SCROLLBAR_TRACK_WIDTH = 3
        const val SCROLLBAR_HIT_WIDTH = 6
        const val MIN_SCROLLBAR_HEIGHT = 12
        val FAVORITE_RECIPES_CACHE: MutableMap<EmiFavorite, List<EmiRecipe>> = WeakHashMap()
        @JvmStatic fun clearCache() { FAVORITE_RECIPES_CACHE.clear() }

        /** Whether the point is inside the box, edges included. */
        fun hit(x: Double, y: Double, left: Int, top: Int, width: Int, height: Int) = x >= left && x <= left + width && y >= top && y <= top + height
        fun inside(b: IntArray?, x: Double, y: Double) = b != null && hit(x, y, b[0], b[1], b[2], b[3])

        /** Index of the visible row under the mouse in a list of the given x and width, or -1. */
        fun rowAt(mouseX: Double, mouseY: Double, x: Int, width: Int, listY: Int, listH: Int, rowHeight: Int, scrollY: Double, count: Int) = (0 until count).firstOrNull { i -> rowTop(listY, i, rowHeight, scrollY).let { rowY -> rowY + rowHeight >= listY && rowY <= listY + listH && hit(mouseX, mouseY, x + 2, rowY, width - 4, rowHeight) } } ?: -1
        fun rowTop(listY: Int, index: Int, rowHeight: Int, scrollY: Double) = (listY + index * rowHeight - scrollY).toInt()

        /** Hidden by the search filter settings. */
        fun isExcluded(category: EmiRecipeCategory?): Boolean {
            val id = category?.id ?: return false
            val config = ClientSearchFilter.Config.getInstance()
            return config.isCategoryExcluded(id.toString()) || config.isCategoryExcluded(id.path)
        }

        fun isExcluded(recipe: EmiRecipe?) = recipe != null && isExcluded(recipe.category)
        fun addRecipes(recipes: List<EmiRecipe?>?, into: MutableSet<EmiRecipe>) { recipes?.forEach { if (it != null && !isExcluded(it)) into.add(it) } }

        /** A favourite's recipe: its own, else EMI's default or first recipe for the stack, else an empty node. */
        fun resolveRecipeNode(fav: EmiFavorite): CoreModelNode {
            fav.recipe?.let { return ViewerEmi.Converter.convert(it) }
            EmiApi.getRecipeManager()?.let { rm ->
                for (stack in fav.emiStacks) {
                    try { BoM.getRecipe(stack)?.let { return ViewerEmi.Converter.convert(it) } } catch (ignored: Throwable) {}
                    rm.getRecipesByOutput(stack)?.firstOrNull()?.let { return ViewerEmi.Converter.convert(it) }
                }
            }
            val name = extractFavoriteName(fav)
            val fallback = CoreModelNode(UUID.randomUUID().toString(), name, 20.0, 100.0, CoreModelTypes.Voltage.ULV)
            fav.emiStacks.firstOrNull()?.itemStack?.takeIf { !blank(it) }?.let { keyOf(it.item) }?.let { fallback.outputs.add(CoreModelRecipe.Stack.item(it, name, 1.0)) }
            return fallback
        }

        fun extractFavoriteName(fav: EmiFavorite) = fav.recipe?.let { extractRecipeDisplayName(it) } ?: fav.emiStacks.firstOrNull()?.name?.string ?: "Favorite"
        fun extractRecipeDisplayName(recipe: EmiRecipe) = recipe.outputs.firstOrNull()?.emiStacks?.firstOrNull()?.name?.string ?: recipe.id?.path?.substringAfterLast('/') ?: "Recipe"

        /** The icon of a favourite: its recipe's first output, else its stack. */
        fun favoriteIcon(fav: EmiFavorite): EmiIngredient? = fav.recipe?.outputs?.firstOrNull() ?: fav.emiStacks.firstOrNull()

        /** First output, else first input, else the favourited machine, else the category's first machine. */
        fun recipeIcon(recipe: EmiRecipe, preferredWs: ResourceLocation?): EmiIngredient? = recipe.outputs.firstOrNull()?.takeIf { it.emiStacks.isNotEmpty() } ?: recipe.inputs.firstOrNull()?.takeIf { it.emiStacks.isNotEmpty() } ?: preferredWs?.let { item(it) }?.let { EmiStack.of(it) } ?: EmiApi.getRecipeManager().getWorkstations(recipe.category)?.firstOrNull()?.emiStacks?.firstOrNull()

        fun drawIcon(graphics: GuiGraphics, icon: EmiIngredient?, x: Int, y: Int) {
            if (icon != null) icon.render(graphics, x, y, 0f, EmiIngredient.RENDER_ICON)
            else graphics.fill(x, y, x + 16, y + 16, ClientGui.Theme.INPUT)
        }

        fun recipeRowName(recipe: EmiRecipe, preferredWs: ResourceLocation?) = listOf(recipe.outputs, recipe.inputs).firstNotNullOfOrNull { slots -> slots.firstOrNull()?.emiStacks?.firstOrNull()?.name?.string?.takeIf { it.isNotEmpty() } } ?: preferredWs?.let { CoreUtil.RecipeConversion.formatName(it.path) } ?: workstationName(recipe)
        fun workstationName(recipe: EmiRecipe) = recipe.category?.name?.string?.takeIf { it.isNotEmpty() } ?: recipe.id?.path?.substringBefore('/') ?: "Recipe"

        fun isDefaultRecipe(fav: EmiFavorite, recipe: EmiRecipe): Boolean {
            val stack = fav.emiStacks.firstOrNull() ?: return false
            return try { BoM.getRecipe(stack)?.id.let { it != null && it == recipe.id } } catch (ignored: Throwable) { false }
        }
    }
}
