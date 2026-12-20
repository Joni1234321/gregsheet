package com.gtceu.calcboard.client
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.viewer.*
import java.util.IdentityHashMap
import java.util.function.Supplier
import kotlin.math.abs
import kotlin.math.sign
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.sounds.SoundEvents
import org.lwjgl.glfw.GLFW
/** Recipe search: search box, help/favourites/filter buttons, machine tabs and results. */
class ClientSearchDialog(val parent: ClientGuiScreen) : ClientDialog.Modal {
    data class ContextualWireTarget(val sourceNode: CoreModelNode, val sourcePortIdx: Int, val sourceSide: Side, val sourceStack: CoreModelRecipe.Stack?, val canvasX: Double, val canvasY: Double, val shiftBalance: Toggle)

    /** Where the dialog goes on the screen; the machine tab row and the outside row only take room when shown. */
    class Layout(val x: Int, val y: Int, val w: Int, val h: Int, val hasTabs: Toggle, val hasOutside: Toggle, val helpW: Int, val filterW: Int) {
        val tabY get() = y + 51
        val listX get() = x + 12
        val outsideY get() = y + (if (hasTabs == Toggle.ON) 70 else 52)
        val listY get() = outsideY + (if (hasOutside == Toggle.ON) OUTSIDE_H + 2 else 0)
        val listW get() = w - 24
        val listH get() = h - 20 - listY + y
        val filterBtnX get() = x + w - 12 - filterW
        val favBtnX get() = filterBtnX - TOP_BTN_W - 3
        val helpBtnX get() = favBtnX - helpW - 3
        val searchW get() = helpBtnX - 3 - listX
    }

    val searchBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.search.search_help"), 256)
    val kit = ClientDialog.Kit()
    val scroll = ClientDialog.Scroll()
    val queryEngine = ClientSearch.Query()
    var showFavoritesOnly = Toggle.OFF
    val filteredRecipes = ArrayList<CoreModelRecipe.Searchable>()
    /** The list as shown: the matching machines first, then the recipes. */
    val rows = ArrayList<Any>()
    /** Each machine row's icon, read from its first recipe once. */
    val machineIcons = HashMap<String, ItemStack>()
    var tabs: List<ClientSearch.Query.Tab> = listOf()
    /** The chosen machine tab's category id, or null for All. */
    var selectedTab: String? = null
    var tabScroll = 0
    /** Time and power per result row, worked out once when the row is first shown. */
    val rowInfo = IdentityHashMap<CoreModelRecipe.Searchable, RowInfo>()
    /** A row's "20 s · 2 EU/t" and the tier its power needs (null without power). */
    class RowInfo(val text: String, val tier: Voltage?)
    val filterDialog = ClientSearchFilter()
    var visible = Toggle.OFF
    var hasTargetSpawnPos = Toggle.OFF
    var targetSpawnCanvasX = 0.0
    var targetSpawnCanvasY = 0.0
    var contextualWireTarget: ContextualWireTarget? = null
    var switchTargetNode: CoreModelNode? = null
    var stickyHoverRecipe: CoreModelRecipe.Searchable? = null
    var stickyHoverRowY = 0
    /** The lit row, by index into the results: what Enter picks. Up/Down move it, and so does the mouse once it moves. */
    var cursor = 0
    /** Whether the row under the mouse takes the light; off after typing or Up/Down until the mouse moves. */
    var mouseCursor = Toggle.OFF
    var lastMouseX = 0
    var lastMouseY = 0
    var lastObservedGlobalVersion = -1L
    /** Re-runs the search while open; also the favorites listener and the "recipes loaded" callback. */
    val refreshIfVisible = Runnable { if (visible == Toggle.ON) onSearchQueryChanged(searchBox.value) }

    init {
        searchBox.setResponder { onSearchQueryChanged(it) }
        filterDialog.onFilterChanged = { onSearchQueryChanged(searchBox.value) }
        ClientSearch.Cache.registerFavoritesListener(refreshIfVisible)
    }

    fun layout(): Layout {
        val font = Minecraft.getInstance().font
        val w = minOf(460, parent.width - 24)
        val h = minOf(300, parent.height - 24)
        return Layout((parent.width - w) / 2, (parent.height - h) / 2, w, h, if (tabs.size >= 2) Toggle.ON else Toggle.OFF, if (outsideRow()) Toggle.ON else Toggle.OFF, font.width(text("gui.gtcalcboard.search.help_btn")) + 12, font.width(text("gui.gtcalcboard.filter.btn")) + 12)
    }

    fun openForContextualWire(sourceNode: CoreModelNode, sourcePortIdx: Int, sourceSide: Side, sourceStack: CoreModelRecipe.Stack?, canvasX: Double, canvasY: Double, shiftBalance: Toggle) {
        contextualWireTarget = ContextualWireTarget(sourceNode, sourcePortIdx, sourceSide, sourceStack, canvasX, canvasY, shiftBalance)
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [UI] ClientSearchDialog opened (Contextual Drag & Search for stack: '{}', isInput: {}).", sourceStack?.getDisplayName() ?: "null", sourceSide)
        showAt(canvasX, canvasY)
    }

    fun openAt(canvasX: Double, canvasY: Double) {
        contextualWireTarget = null
        CalcBoardMod.LOGGER.info("[GTCalcBoard] [UI] ClientSearchDialog opened at canvas pos ({}, {}).", canvasX, canvasY)
        showAt(canvasX, canvasY)
    }

    fun showAt(canvasX: Double, canvasY: Double) {
        hasTargetSpawnPos = Toggle.ON
        targetSpawnCanvasX = canvasX
        targetSpawnCanvasY = canvasY
        show("")
    }

    fun openForSwitch(targetNode: CoreModelNode?) {
        if (targetNode == null) return
        switchTargetNode = targetNode
        contextualWireTarget = null
        hasTargetSpawnPos = Toggle.OFF
        show(targetNode.machineIcon?.let { "m:${it.path} " } ?: targetNode.recipeCategoryId?.let { "[${it.path}] " } ?: "")
    }

    override val isVisible get() = visible == Toggle.ON

    fun show(prefill: String) {
        visible = Toggle.ON
        selectedTab = null
        tabScroll = 0
        stickyHoverRecipe = null
        lastObservedGlobalVersion = ClientSearch.Cache.GLOBAL_VERSION
        scroll.toTop()
        searchBox.value = prefill
        searchBox.isFocused = true
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(refreshIfVisible)
        updateSearchResultsSynchronously(prefill)
    }

    fun hide() {
        visible = Toggle.OFF
        contextualWireTarget = null
        switchTargetNode = null
        stickyHoverRecipe = null
        kit.release()
    }

    override fun close() { hide() }

    fun onSearchQueryChanged(query: String?) {
        scroll.toTop()
        queryEngine.scheduleSearch(query, contextualWireTarget, showFavoritesOnly, selectedTab) { applyResults(it) }
    }

    fun updateSearchResultsSynchronously(query: String?) { applyResults(queryEngine.computeSearchResults(query, contextualWireTarget, showFavoritesOnly, selectedTab)) }

    fun applyResults(results: ClientSearch.Query.Results) {
        filteredRecipes.clear()
        rowInfo.clear()
        filteredRecipes.addAll(results.recipes)
        rows.clear()
        rows.addAll(results.machines)
        rows.addAll(results.recipes)
        tabs = results.tabs
        if (selectedTab != null && tabs.none { it.categoryId == selectedTab }) selectedTab = null
        cursor = 0
        mouseCursor = Toggle.OFF
    }

    /** Whether the search came from a wire's slot, so the Take from Outside / Send Out row shows above the results. */
    fun outsideRow() = contextualWireTarget?.sourceStack != null
    /** The lit row, kept inside the results; -1 is the outside row. Only call with a row present. */
    fun cursorIndex() = clamp(cursor, if (outsideRow()) -1 else 0, rows.size - 1)

    /** Up/Down: moves the lit row, scrolls it into view and shows its preview (its place is taken when drawn). */
    fun moveCursor(step: Int) {
        cursor = clamp(cursorIndex() + step, if (outsideRow()) -1 else 0, rows.size - 1)
        mouseCursor = Toggle.OFF
        if (cursor < 0) { stickyHoverRecipe = null }
        else {
            scroll.show(cursor)
            stickyHoverRecipe = rows[cursor] as? CoreModelRecipe.Searchable
        }
    }

    /** Take from Outside / Send Out: a source or drain tile where the wire was dropped, wired to its slot. */
    fun addOutside() {
        val target = contextualWireTarget!!
        parent.actionHandler.addOutsideTile(target.sourceNode, target.sourceSide, target.sourcePortIdx, target.sourceStack!!, target.canvasX, target.canvasY)
        hide()
    }

    override val focusedWidget: GuiEventListener? get() {
        if (filterDialog.visible == Toggle.ON) { filterDialog.searchBox.takeIf { it.isFocused && it.isVisible }?.let { return it } }
        return if (searchBox.isFocused && searchBox.isVisible) searchBox else null
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) = mouseClicked(mouseX, mouseY, button, parent.width, parent.height)

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int, screenWidth: Int, screenHeight: Int): Boolean {
        if (visible == Toggle.OFF) return false
        if (filterDialog.visible == Toggle.ON) return filterDialog.mouseClicked(mouseX, mouseY, button, screenWidth, screenHeight)
        val l = layout()
        stickyHoverRecipe?.let { sticky ->
            val b = ClientSearchPreview.calculatePreviewBounds(sticky, l.x, l.y, l.w, l.h, stickyHoverRowY, screenWidth, screenHeight)
            if (b != null && ClientDialog.inside(mouseX, mouseY, b[0], b[1], b[2], b[3])) {
                val ingredient = ClientSearchPreview.getHoveredIngredient(sticky, l.x, l.y, l.w, l.h, stickyHoverRowY, mouseX.toInt(), mouseY.toInt(), screenWidth, screenHeight)
                if (ingredient != null && button == 0) Viewer.getActiveAdapter().handleHoveredIngredientClick(ingredient, searchBox)
                else if (ingredient != null && button == 1) Viewer.getActiveAdapter().handleHoveredIngredientLookup(ingredient, Toggle.OFF)
                return true
            }
        }
        if (!ClientDialog.inside(mouseX, mouseY, l.x, l.y, l.w, l.h)) {
            hide()
            return true
        }
        kit.click(mouseX, mouseY, button)
        /** Typing always goes to the search box. */
        searchBox.isFocused = true
        return true
    }

    fun toggleFavorite(sr: CoreModelRecipe.Searchable) {
        if (sr.recipe == null) return
        ClientSearch.Cache.toggleFavoriteRecipe(sr.recipe)
        updateSearchResultsSynchronously(searchBox.value)
        /** The light stays on the row just clicked. */
        mouseCursor = Toggle.ON
    }

    /** A machine row places the machine with its first recipe, then lists its recipes to switch to (Esc keeps the first). */
    fun pick(row: Any) {
        if (row is ClientSearch.Query.Machine) {
            addRecipeAt(row.first, parent.width, parent.height).firstOrNull()?.let { parent.dialogManager.openRecipeSwitchDialog(it) }
            return
        }
        val sr = row as CoreModelRecipe.Searchable
        val switchTarget = switchTargetNode
        if (switchTarget != null) {
            Viewer.getActiveAdapter().convertToNode(sr.recipe)?.let { parent.actionHandler.switchNodeRecipe(switchTarget, it) }
            hide()
        }
        else { addRecipeAt(sr, parent.width, parent.height) }
    }

    fun addRecipeAt(sr: CoreModelRecipe.Searchable, screenWidth: Int, screenHeight: Int): List<CoreModelNode> {
        val target = contextualWireTarget
        val spawn = if (target != null) doubleArrayOf(if (target.sourceSide == Side.INPUT) target.canvasX - CoreModelNode.DEFAULT_CARD_WIDTH else target.canvasX, target.canvasY - 30) else if (hasTargetSpawnPos == Toggle.ON) doubleArrayOf(targetSpawnCanvasX - CoreModelNode.DEFAULT_CARD_WIDTH / 2.0, targetSpawnCanvasY - 30) else ClientGuiScreen.getNextNodeCenterPosition(screenWidth, screenHeight)
        val nodes = Viewer.placeRecipe(sr.recipe, spawn[0], spawn[1])
        if (nodes.isEmpty()) { CalcBoardMod.LOGGER.warn("[GTCalcBoard] [UI] Failed to convert recipe to CoreModelNode: {}", sr.displayName) }
        else if (target != null) {
            Spawner.linkContextualWire(parent, target, if (target.sourceSide == Side.INPUT) nodes.last() else nodes.first())
            contextualWireTarget = null
        }
        parent.rebuildWidgets()
        hide()
        return nodes
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
        if (visible == Toggle.OFF) return false
        if (filterDialog.visible == Toggle.ON) return filterDialog.mouseScrolled(mouseX, mouseY, delta, parent.width, parent.height)
        val l = layout()
        /** The upper bound is applied when drawing. */
        if (l.hasTabs == Toggle.ON && ClientDialog.inside(mouseX, mouseY, l.listX, l.tabY, l.listW, TAB_H)) { tabScroll = maxOf(0, tabScroll - sign(delta).toInt() * 40) }
        else if (kit.scroll(mouseX, mouseY, delta * 2)) { mouseCursor = Toggle.ON }
        return true
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (visible == Toggle.OFF) return false
        if (filterDialog.visible == Toggle.ON) return filterDialog.keyPressed(keyCode, scanCode, modifiers)
        val any = rows.isNotEmpty() || outsideRow()
        /** Enter does what a click on the lit row does; Up/Down move the light */
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) hide()
        else if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && any) {
            if (cursorIndex() < 0) { addOutside() }
            else { pick(rows[cursorIndex()]) }
        }
        else if ((keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN) && any) moveCursor(if (keyCode == GLFW.GLFW_KEY_DOWN) 1 else -1)
        else if (!lookUpPreviewIngredient(keyCode)) searchBox.keyPressed(keyCode, scanCode, modifiers)
        return true
    }

    /** R / U look up the recipes or uses of the ingredient hovered in the preview card. */
    fun lookUpPreviewIngredient(keyCode: Int): Boolean {
        if ((keyCode != GLFW.GLFW_KEY_R && keyCode != GLFW.GLFW_KEY_U) || stickyHoverRecipe == null) return false
        val l = layout()
        val ingredient = ClientSearchPreview.getHoveredIngredient(stickyHoverRecipe, l.x, l.y, l.w, l.h, stickyHoverRowY, lastMouseX, lastMouseY, parent.width, parent.height)
        return ingredient != null && Viewer.getActiveAdapter().handleHoveredIngredientLookup(ingredient, if (keyCode == GLFW.GLFW_KEY_R) Toggle.ON else Toggle.OFF)
    }

    override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
        if (visible == Toggle.OFF) return false
        if (filterDialog.visible == Toggle.ON) return filterDialog.charTyped(codePoint, modifiers)
        return searchBox.charTyped(codePoint, modifiers)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double, screenWidth: Int, screenHeight: Int) = visible == Toggle.ON && (filterDialog.kit.drag(mouseY) || kit.drag(mouseY))
    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) = filterDialog.kit.release() || kit.release()
    fun destroy() { ClientSearch.Cache.unregisterFavoritesListener(refreshIfVisible) }

    /** "20 s · 2 EU/t" and the tier for a result row; empty text when the recipe has neither. */
    fun rowInfo(sr: CoreModelRecipe.Searchable): RowInfo = rowInfo.computeIfAbsent(sr) { k ->
        val node = (try { Spawner.convertRecipeToNode(k.recipe) } catch (e: RuntimeException) { null }) ?: return@computeIfAbsent RowInfo("", null)
        val seconds = node.baseDurationTicks / TICKS_PER_SECOND
        val power = abs(node.baseEUt)
        RowInfo(listOfNotNull(if (seconds > 0) (if (seconds == Math.rint(seconds)) seconds.toLong().toString() else fmt("%.2f", seconds)) + " s" else null, if (power > 0) (if (node.isGenerator) "+" else "") + CoreUtil.Numbers.formatCompactNumber(power) + " " + node.energyType.unitLabel else null).joinToString(" · "), if (power > 0) node.recipeTier else null)
    }

    override fun renderModal(context: ClientDialog.ModalContext) {
        if (visible == Toggle.OFF) return
        val mouseX = context.mouseX
        val mouseY = context.mouseY
        /** Retry if the recipe viewer was not ready yet when the dialog opened */
        if (ClientSearch.Cache.GLOBAL_CACHED == Toggle.OFF && ClientSearch.Cache.IS_CACHING == Toggle.OFF) ClientSearch.Cache.ensureGlobalRecipesCachedAsync(refreshIfVisible)
        /** Refresh when background indexing finishes or the recipe cache changes */
        if (ClientSearch.Cache.GLOBAL_VERSION != lastObservedGlobalVersion) {
            lastObservedGlobalVersion = ClientSearch.Cache.GLOBAL_VERSION
            onSearchQueryChanged(searchBox.value)
        }
        if (mouseX != lastMouseX || mouseY != lastMouseY) mouseCursor = Toggle.ON
        lastMouseX = mouseX
        lastMouseY = mouseY
        val g = context.graphics
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 600f)
        val busy = filterDialog.visible == Toggle.ON
        val k = kit.begin(g, if (busy) ClientDialog.OFF_SCREEN else mouseX, if (busy) ClientDialog.OFF_SCREEN else mouseY)
        val l = layout()
        k.frame(l.x, l.y, l.w, l.h, k.fit(headerTitle(), l.w - 36))
        k.closeBox(l.x + l.w - 18, l.y + 3) { hide() }
        /** Search box and the help, favorites and filter buttons */
        val btnY = l.y + 30
        k.input(searchBox, l.listX, btnY, l.searchW, TOP_BTN_H)
        topButton(k, text("gui.gtcalcboard.search.help_btn"), l.helpBtnX, btnY, l.helpW, Toggle.OFF, "gui.gtcalcboard.search.help_tooltip") {
            hide()
            parent.dialogManager.guideDialog?.openCategory(ClientTutorialUi.Guide.GuideCategory.SEARCH)
        }
        topButton(k, if (showFavoritesOnly == Toggle.ON) "★" else "☆", l.favBtnX, btnY, TOP_BTN_W, showFavoritesOnly, "gui.gtcalcboard.filter.favorites_tooltip") {
            showFavoritesOnly = showFavoritesOnly.other()
            updateSearchResultsSynchronously(searchBox.value)
        }
        topButton(k, text("gui.gtcalcboard.filter.btn"), l.filterBtnX, btnY, l.filterW, if (ClientSearchFilter.Config.getInstance().excludedCategories.isEmpty()) Toggle.OFF else Toggle.ON, "gui.gtcalcboard.filter.btn_tooltip") {
            filterDialog.updateCategories(ClientSearch.discoverCategories(ClientSearch.Cache.globalRecipes))
            filterDialog.visible = Toggle.ON
        }
        if (l.hasTabs == Toggle.ON) renderTabs(k, l)
        if (l.hasOutside == Toggle.ON) renderOutsideRow(k, l)
        k.list(scroll, rows, l.listX, l.listY, l.listW, l.listH, ROW_HEIGHT) { row, i, x, y, w ->
            /** Once the mouse moves, the row under it takes the light and shows its preview */
            if (mouseCursor == Toggle.ON && k.hover(x, y, w, ROW_HEIGHT)) {
                cursor = i
                stickyHoverRecipe = row as? CoreModelRecipe.Searchable
            }
            if (row === stickyHoverRecipe) stickyHoverRowY = y
            val lit = if (i == cursorIndex()) Toggle.ON else Toggle.OFF
            if (row is ClientSearch.Query.Machine) { renderMachineRow(k, row, x, y, w, lit) }
            else { renderRow(k, row as CoreModelRecipe.Searchable, x, y, w, lit) }
        }
        if (rows.isEmpty()) renderEmptyList(k, l)
        k.hint(text(if (switchTargetNode != null) "gui.gtcalcboard.search.hint_switch" else "gui.gtcalcboard.search.hint"), l.listX, l.y + l.h - 14, l.listW)
        renderPreview(g, l, mouseX, mouseY, context.screenWidth, context.screenHeight)
        k.tooltip?.let { ClientRenderTooltips.Board.renderComponentTooltip(g, k.font, it, mouseX, mouseY) }
        g.pose().popPose()
        if (filterDialog.visible == Toggle.ON) filterDialog.render(g, mouseX, mouseY, context.screenWidth, context.screenHeight)
    }

    /** The preview card stays while the mouse is near the dialog or the card. */
    fun renderPreview(g: GuiGraphics, l: Layout, mouseX: Int, mouseY: Int, sw: Int, sh: Int) {
        val sticky = stickyHoverRecipe ?: return
        val b = ClientSearchPreview.calculatePreviewBounds(sticky, l.x, l.y, l.w, l.h, stickyHoverRowY, sw, sh)
        if (b == null || mouseX < minOf(l.x, b[0]) - 16 || mouseX > maxOf(l.x + l.w, b[0] + b[2]) + 16 || mouseY < minOf(l.y, b[1]) - 16 || mouseY > maxOf(l.y + l.h, b[1] + b[3]) + 16) { stickyHoverRecipe = null }
        else if (filterDialog.visible == Toggle.OFF) { ClientSearchPreview.renderPreview(g, sticky, l.x, l.y, l.w, l.h, stickyHoverRowY, mouseX, mouseY, 0f, sw, sh) }
    }

    fun headerTitle(): String {
        switchTargetNode?.let { return text("gui.gtcalcboard.switch_recipe.title", it.name) }
        val target = contextualWireTarget ?: return text("gui.gtcalcboard.hotkey_hud.add")
        return text(if (target.sourceSide == Side.INPUT) "gui.gtcalcboard.search.producers_for" else "gui.gtcalcboard.search.consumers_for", target.sourceStack?.getDisplayName() ?: "Item")
    }

    /** The first row when the search came from a wire: Take from Outside for an input, Send Out for an output, with the item and the rate it would be set to. */
    fun renderOutsideRow(k: ClientDialog.Kit, l: Layout) {
        val target = contextualWireTarget!!
        val stack = target.sourceStack!!
        val side = target.sourceSide
        if (mouseCursor == Toggle.ON && k.hover(l.listX, l.outsideY, l.listW, OUTSIDE_H)) {
            cursor = -1
            stickyHoverRecipe = null
        }
        k.hit(l.listX, l.outsideY, l.listW, OUTSIDE_H) { addOutside() }
        val lit = cursorIndex() < 0
        k.box(l.listX, l.outsideY, l.listW, OUTSIDE_H, if (lit) Theme.ROW_HOVER else Theme.CARD, if (lit) Theme.HOVER_LINE else Theme.CARD_LINE)
        ClientRender.Ingredients.render(k.g, stack, l.listX + 4, l.outsideY + 4)
        val rate = ClientGuiActions.missingRate(parent.graph, target.sourceNode, side, target.sourcePortIdx)
        val end = k.text(text(if (side == Side.INPUT) "gui.gtcalcboard.menu.take_from_outside" else "gui.gtcalcboard.menu.send_out"), l.listX + 26, l.outsideY + 8, if (side == Side.INPUT) Theme.INPUT else Theme.OUTPUT)
        val what = if (rate > CoreUtil.Numbers.EPS) ClientGuiFormat.formatRate(rate, stack) else text(if (side == Side.INPUT) "gui.gtcalcboard.search.outside_endless" else "gui.gtcalcboard.search.outside_void")
        k.text(k.fit(stack.getDisplayName() + " · " + what, l.listX + l.listW - end - 12), end + 8, l.outsideY + 8, Theme.MUTED)
    }

    /** A result row: the whole row adds the recipe, the star or a right-click makes it a favourite. */
    fun renderRow(k: ClientDialog.Kit, sr: CoreModelRecipe.Searchable, x: Int, y: Int, w: Int, lit: Toggle) {
        val target = contextualWireTarget
        val query = searchBox.value.trim()
        val isDefault = CoreUtil.ModCompat.isEmiLoaded() && ViewerEmi.Search.isDefaultRecipe(sr.recipe, if (target != null) Toggle.ON else Toggle.OFF, queryEngine.currentContextualDefaultRecipeId, if (query.isEmpty()) Toggle.OFF else Toggle.ON, query)
        k.hit(x, y, w, ROW_HEIGHT) { pick(sr) }
        k.rightHit(x, y, w, ROW_HEIGHT) { toggleFavorite(sr) }
        if (lit == Toggle.ON) {
            k.g.fill(x, y, x + w, y + ROW_HEIGHT, Theme.ROW_HOVER)
            k.g.renderOutline(x, y, w, ROW_HEIGHT, Theme.HOVER_LINE)
        }
        /** The recipe EMI would pick gets an amber bar on its left edge. */
        if (isDefault) k.g.fill(x, y, x + 2, y + ROW_HEIGHT, Theme.SELECTED)
        val matched = ClientSearch.findMatchedOutput(sr, queryEngine.currentParsedQuery, target?.sourceStack?.id, target?.sourceStack?.getDisplayName())
        val iconW = Viewer.getActiveAdapter().renderRowIcon(k.g, k.font, sr.recipe, x - 1, y - 1, matched?.id, matched?.name)
        /** Name first. Second line: recipe type (unless its tab is open), time and power, matched output. */
        val name = sr.displayName
        val second = ArrayList<String>()
        val cat = sr.categoryName.ifEmpty { sr.categoryId.orEmpty() }
        if (selectedTab == null && cat.isNotEmpty()) second.add(cat)
        val info = rowInfo(sr)
        if (info.text.isNotEmpty()) second.add(info.text)
        matched?.name?.let { if (it.isNotEmpty() && !it.equals(name, ignoreCase = true)) second.add(it) }
        val starX = x + w - 20
        val starY = y + 7
        val textX = x - 1 + maxOf(58, iconW + 4)
        /** The tier label sits right of the text, left of the star, level with the name. */
        val tierX = if (info.tier != null) starX - 4 - ClientGui.TierLabel.width(info.tier) else starX
        if (info.tier != null) ClientGui.TierLabel.draw(k.g, info.tier, tierX, y + 4)
        val maxTextW = tierX - 4 - textX
        if (maxTextW > 20) {
            k.text(k.fit((if (sr.isSupported == Toggle.ON) "" else "[" + text("gui.gtcalcboard.search.badge.unsupported") + "] ") + name, maxTextW), textX, y + 5, if (isDefault) Theme.SELECTED else Theme.TEXT)
            k.text(k.fit(second.joinToString(" · "), maxTextW), textX, y + 17, Theme.MUTED)
        }
        /** Favourite star at the right edge: shown when it is a favourite or the row is lit */
        val isFav = ClientSearch.Cache.isRecipeFavorite(sr.recipe)
        val starHover = k.hit(starX, starY, 16, 18) { toggleFavorite(sr) }
        if (starHover) Theme.hoverBox(k.g, starX, starY, 16, 18)
        if (isFav || starHover || lit == Toggle.ON) k.text(if (isFav) "★" else "☆", starX + 4, starY + 5, if (isFav) Theme.SELECTED else if (starHover) Theme.TEXT else Theme.FAINT)
    }

    /** A machine above the recipes: its icon, name and how many recipes it has; a click places it and lists its recipes. */
    fun renderMachineRow(k: ClientDialog.Kit, m: ClientSearch.Query.Machine, x: Int, y: Int, w: Int, lit: Toggle) {
        k.hit(x, y, w, ROW_HEIGHT) { pick(m) }
        if (lit == Toggle.ON) {
            k.g.fill(x, y, x + w, y + ROW_HEIGHT, Theme.ROW_HOVER)
            k.g.renderOutline(x, y, w, ROW_HEIGHT, Theme.HOVER_LINE)
        }
        k.g.fill(x, y, x + 2, y + ROW_HEIGHT, Theme.INPUT)
        k.g.renderItem(machineIcons.getOrPut(m.categoryId) { CoreUtil.stackOf(Spawner.convertRecipeToNode(m.first.recipe)?.machineIcon) }, x + 6, y + 8)
        k.text(k.fit(m.name, w - 40), x + 28, y + 5, Theme.TEXT)
        k.text(k.fit(text("gui.gtcalcboard.search.machine_row", m.count), w - 40), x + 28, y + 17, Theme.MUTED)
    }

    /** The machine tab row: All, then one chip per recipe type; the chosen one lit up. Scrolls sideways when too long. */
    fun renderTabs(k: ClientDialog.Kit, l: Layout) {
        val rowX = l.listX
        val rowW = l.listW
        val y = l.tabY
        val ids = listOf(null) + tabs.map { it.categoryId }
        val names = listOf(text("gui.gtcalcboard.search.tab_all")) + tabs.map { it.name }
        val counts = listOf(tabs.sumOf { it.count }.toString()) + tabs.map { it.count.toString() }
        val maxTabScroll = maxOf(0, ids.indices.sumOf { k.font.width(names[it]) + k.font.width(counts[it]) + 17 } - 3 - rowW)
        tabScroll = minOf(tabScroll, maxTabScroll)
        k.g.enableScissor(rowX, y, rowX + rowW, y + TAB_H)
        var cx = rowX - tabScroll
        for (i in ids.indices) {
            val id = ids[i]
            val cw = k.font.width(names[i]) + k.font.width(counts[i]) + 14
            if (cx + cw >= rowX && cx <= rowX + rowW) {
                val on = id == selectedTab
                val hover = k.hit(maxOf(cx, rowX), y, minOf(cx + cw, rowX + rowW) - maxOf(cx, rowX), TAB_H, if (on) null else Runnable {
                    selectedTab = id
                    scroll.toTop()
                    updateSearchResultsSynchronously(searchBox.value)
                })
                k.box(cx, y, cw, TAB_H, if (hover) Theme.ROW_HOVER else Theme.CARD, if (on) Theme.SELECTED else if (hover) Theme.HOVER_LINE else Theme.CARD_LINE)
                val end = k.text(names[i], cx + 5, y + 3, if (on) Theme.SELECTED else Theme.TEXT)
                k.text(counts[i], end + 4, y + 3, Theme.FAINT)
            }
            cx += cw + 3
        }
        k.g.disableScissor()
        /** The arrows cover the cut-off tab at each end; a click scrolls the tabs. */
        if (tabScroll > 0) tabArrow(k, rowX, y, "<") { tabScroll = maxOf(0, tabScroll - 120) }
        if (tabScroll < maxTabScroll) tabArrow(k, rowX + rowW - TAB_ARROW_W, y, ">") { tabScroll += 120 }
    }

    object Spawner {
        /** Wires the new node to the slot the search was started from, with Balance when Shift was held. */
        fun linkContextualWire(parent: ClientGuiScreen, target: ContextualWireTarget, node: CoreModelNode) {
            val sourceNode = target.sourceNode
            val stack = target.sourceStack ?: return
            /** From the source's output into the new node. */
            val forward = target.sourceSide == Side.OUTPUT
            val idx = if (forward) findMatchedInputIndex(node, stack) else findMatchedOutputIndex(node, stack)
            if (idx < 0) return
            val graph = parent.graph
            val fromId = if (forward) sourceNode.id else node.id
            val fromIdx = if (forward) target.sourcePortIdx else idx
            val toId = if (forward) node.id else sourceNode.id
            val toIdx = if (forward) idx else target.sourcePortIdx
            graph.addConnection(fromId, fromIdx, toId, toIdx)
            var oldMachineCount: Double? = null
            var newMachineCount: Double? = null
            if (target.shiftBalance == Toggle.ON) {
                oldMachineCount = node.machineCount
                val matched = if (forward) CoreSolverBalance.calculateConsumerMatchCount(graph, sourceNode, target.sourcePortIdx, node, idx) else CoreSolverBalance.calculateProducerMatchCount(graph, node, idx, sourceNode, target.sourcePortIdx)
                newMachineCount = matched
                node.machineCount = matched
                ClientGuiWidgets.Notice.show(Component.empty().append(Component.literal("⚡ ").withStyle { it.withColor(Theme.POWER) }).append(Component.translatable("message.gtcalcboard.shift_connect_matched", node.name, fmt("%.0f", matched))))
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
            }
            else {
                ClientGuiWidgets.Notice.show(Component.empty().append(Component.literal("✔ ").withStyle { it.withColor(Theme.POWER) }).append(Component.translatable("gui.gtcalcboard.toast.drag_auto_connected", (if (forward) sourceNode else node).name, (if (forward) node else sourceNode).name)))
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
            }
            parent.recordCommand(CoreHistory.ConnectWire(CoreModelGraph.ConnectionEdge(fromId, fromIdx, toId, toIdx), if (target.shiftBalance == Toggle.ON) node.id else null, oldMachineCount, newMachineCount))
            ClientTutorial.onWireConnected(target.shiftBalance)
        }

        fun convertRecipeToNode(recipe: Any?): CoreModelNode? {
            if (recipe is Supplier<*>) { return recipe.get() as? CoreModelNode }
            if (recipe is CoreModelNode) { return recipe.copy() }
            return Viewer.getActiveAdapter().convertToNode(recipe) ?: (recipe as? ViewerJei.Wrapper<*>)?.let { ViewerJei.Converter.convert(it) }
        }

        fun findMatchedInputIndex(node: CoreModelNode, sourceStack: CoreModelRecipe.Stack): Int {
            for ((i, inp) in node.inputs.withIndex()) {
                if (inp == sourceStack || inp.matchesOrAlternative(sourceStack) || (inp.isStressUnit && sourceStack.isStressUnit)) {
                    if (inp != sourceStack && !inp.isStressUnit) { inp.selectAlternative(sourceStack.id) }
                    return i
                }
            }
            return -1
        }

        fun findMatchedOutputIndex(node: CoreModelNode, sourceStack: CoreModelRecipe.Stack): Int {
            for ((i, out) in node.outputs.withIndex()) {
                if (out == sourceStack || sourceStack.matchesOrAlternative(out) || (out.isStressUnit && sourceStack.isStressUnit)) {
                    if (out != sourceStack && !out.isStressUnit) { sourceStack.selectAlternative(out.id) }
                    return i
                }
            }
            return -1
        }
    }

    companion object {
        const val ROW_HEIGHT = 32
        const val TOP_BTN_W = 20
        const val TOP_BTN_H = 16
        const val TAB_H = 14
        const val TAB_ARROW_W = 12
        /** The Take from Outside / Send Out row above the results when the search came from a wire. */
        const val OUTSIDE_H = 24

        /** One of the small buttons beside the search box, with its tooltip (split into lines on "\n"). */
        fun topButton(k: ClientDialog.Kit, label: String, x: Int, y: Int, w: Int, on: Toggle, tooltipKey: String, action: Runnable) {
            if (k.tab(label, x, y, w, TOP_BTN_H, on, action)) { k.tooltip = text(tooltipKey).split("\n").map { Component.literal(it) } }
        }

        /** No results: the loading bar while recipes are still being read, else "no matching recipes". */
        fun renderEmptyList(k: ClientDialog.Kit, l: Layout) {
            val centerX = l.listX + l.listW / 2
            val centerY = l.listY + l.listH / 2
            if (ClientSearch.Cache.cachedRecipeCount > 0 && ClientSearch.Cache.GLOBAL_CACHED == Toggle.ON) {
                k.textCenter(text("gui.gtcalcboard.no_matching_recipes"), centerX, centerY - 4, Theme.MUTED)
                return
            }
            val progress = ClientSearch.Cache.CACHING_PROGRESS
            val phases = ClientSearch.Cache.LoadPhase.entries.size
            k.textCenter(text("gui.gtcalcboard.loading_recipes_phase", progress.phase.number(), phases, text(progress.phase.key())) + ".".repeat(((System.currentTimeMillis() / 400L) % 4).toInt()), centerX, centerY - 20, Theme.SELECTED)
            val barW = minOf(220, l.listW - 40)
            val barX = centerX - barW / 2
            val barY = centerY - 4
            k.box(barX, barY, barW, 6, Theme.PANEL, Theme.CARD_LINE)
            k.g.fill(barX + 1, barY + 1, barX + (barW * maxOf(0.15f, progress.phase.number().toFloat() / phases)).toInt() - 1, barY + 5, Theme.SELECTED)
            if (!blank(progress.detail)) k.textCenter(progress.detail, centerX, centerY + 8, Theme.MUTED)
            k.textCenter(text("gui.gtcalcboard.loading_recipe_phase_hint"), centerX, centerY + 20, Theme.FAINT)
        }

        fun tabArrow(k: ClientDialog.Kit, x: Int, y: Int, glyph: String, action: Runnable) {
            k.g.fill(x - 4, y, x + TAB_ARROW_W + 4, y + TAB_H, Theme.PANEL)
            k.tab(glyph, x, y, TAB_ARROW_W, TAB_H, Toggle.OFF, action)
        }
    }
}
