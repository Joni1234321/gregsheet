package com.gregsheet.client
import com.gregsheet.GregsheetMod
import com.gregsheet.client.ClientGui.Safety.playSound
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelRecipe.Modifiers.Option
import com.gregsheet.viewer.*
import dev.emi.emi.api.recipe.EmiRecipe
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.sign
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.*
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.registries.ForgeRegistries
import org.lwjgl.glfw.GLFW
/** Recipe search: search box, help/favourites/filter buttons, machine tabs and results. */
class ClientSearchDialog(val parent: ClientGuiScreen) : ClientDialog.Modal {
    /** Where the dialog goes on the screen; the machine tab row and the outside row only take room when shown. */
    class Layout(val x: Int, val y: Int, val w: Int, val h: Int, val hasTabs: Toggle, val hasOutside: Toggle, val helpW: Int, val filterW: Int) {
        val box get() = Box(x, y, w, h)
        val tabY get() = y + 51
        val listX get() = x + 12
        val outsideY get() = y + (if (hasTabs == ON) 70 else 52)
        val listY get() = outsideY + (if (hasOutside == ON) OUTSIDE_H + 2 else 0)
        val listW get() = w - 24
        val listH get() = h - 20 - listY + y
        val filterBtnX get() = x + w - 12 - filterW
        val favBtnX get() = filterBtnX - TOP_BTN_W - 3
        val helpBtnX get() = favBtnX - helpW - 3
        val searchW get() = helpBtnX - 3 - listX
    }

    val searchBox = ClientGuiDock.newField(label("search.search_help"), 256)
    val kit = ClientDialog.Kit()
    val scroll = ClientDialog.Scroll()
    val queryEngine = ClientSearch.Query()
    var showFavoritesOnly = OFF
    /** The list as shown: the matching machines first, then the recipes and the folded families. */
    val rows = ArrayList<Any>()
    /** Every module that can go on the open page, read when the search opens. */
    var modules = listOf<ClientSearch.Query.ModuleRow>()
    /** The family whose members are listed, after a click on its row; null for the normal results. */
    var openFamily: CoreModelRecipe.Families.Family? = null
    /** What was typed before the family was opened: Back puts it back. */
    var textBeforeFamily = ""
    /** Switch Recipe lists what the machine can make first; this is the product whose recipes are listed, after a click on its row. */
    var openProduct: ClientSearch.Query.ProductRow? = null
    /** What Switch Recipe opened with (the card's machine): kept in the box while a product is open, so only that machine's recipes are listed. */
    var prefill = ""
    /** A product row's icon. */
    val productStacks = HashMap<ResourceLocation, Stack>()
    /** Rate and power per unit of the open product for a recipe on the card being switched, worked out once. */
    val productInfo = IdentityHashMap<Searchable, ProductInfo>()
    /** rate: the product per second from one machine. */
    class ProductInfo(val rate: Double, val text: String, val tier: Voltage?)
    /** Each machine row's icon, read from its first recipe once. */
    val machineIcons = HashMap<String, ItemStack>()
    var tabs: List<ClientSearch.Query.Tab> = listOf()
    /** How many recipes the All tab has: fewer than the tabs together, when two machines share one. */
    var total = 0
    /** The chosen machine tab's category id, or null for All. */
    var selectedTab: String? = null
    var tabScroll = 0
    /** Time and power per result row, worked out once when the row is first shown. */
    val rowInfo = IdentityHashMap<Searchable, RowInfo>()
    /**
     * A row's "20 s · 2 EU/t", the lowest tier of machine that can run it, LV for a 4 EU/t recipe since there are no ULV machines (null without power), and the
     * names of what goes in and comes out, a slot with choices by its tag ("Logs"). node: the recipe as a board machine. kept: what it
     * needs but does not use up.
     */
    class RowInfo(val text: String, val tier: Voltage?, val inputs: List<String>, val outputs: List<String>, val node: CoreModelNode? = null,
        val kept: List<Stack> = listOf())
    /** Recipes that differ only in a modifier (Fertilizer, a coolant), as one row, here and in Show All. fitting: the options that fit the words typed. */
    inner class OptionRow(val all: List<Option>, val fitting: List<Option> = all) {
        /** Slowest first, so mostly from the plain recipe up; at the same time the most common first: Copper Ingot, not Annealed Copper Dust. */
        val options by lazy {
            all.sortedWith(compareByDescending<Option> { rowInfo(it.recipe).node?.baseDurationTicks ?: 0.0 }
                .thenBy(nullsFirst(CoreModelRecipe.Stack.ByCommon)) { it.modifier })
        }
        /** Of the options that can be built: the hearted one, else a favourite, else the fastest way to make the open product, else the slowest. */
        val first by lazy {
            val hearted = ClientSearch.Cache.heartedRecipeIds
            val fit = options.filter { it in fitting }.let { fit -> fit.filter { !isLater(it) }.ifEmpty { fit } }
            fit.firstOrNull { it.recipe.recipeId in hearted } ?: fit.firstOrNull { ClientSearch.Cache.isRecipeFavorite(it.recipe.recipe) }
                ?: if (makesProduct) fit.maxBy { productInfo(it.recipe).rate } else fit[0]
        }
        var pointed: Option? = null
        /** What the row shows and a click on it picks. */
        val shown get() = pointed ?: first
        /** Whether the buttons differ in time (or rate). If not, like the four coppers Bronze takes, they are ingredients and stand before the arrow. */
        fun changesSpeed() = options.distinctBy(::optionLabel).size > 1

        /** The button under the mouse is the one shown, for as long as the light is on the row. */
        fun point(k: ClientDialog.Kit, x: Int, y: Int, w: Int, h: Int, lit: Toggle) {
            val i = if (k.hover(x, y, w * options.size, h)) (k.mouseX - x) / w else -1
            pointed = options.getOrNull(i) ?: pointed.takeIf { lit == ON }
        }
    }

    fun isLater(option: Option) = queryEngine.later(option.recipe) != null
    fun Stack.isModifier(option: Option) = option.modifier != null && option.modifier in alternatives
    /** What an option uses up besides its modifier, which has a button of its own. */
    fun plainInputs(option: Option) = rowInfo(option.recipe).node?.inputs.orEmpty().filter { !it.isModifier(option) }
    /** The recipe a row stands for, null for a row that is no recipe. */
    fun recipeOf(row: Any) = if (row is OptionRow) row.shown.recipe else row as? Searchable
    /** Whether the recipes listed are ways to make the open product, for the card being switched. */
    val makesProduct get() = openProduct != null && openFamily == null && switchTargetNode != null
    /** How fast a way makes the open product and what a unit costs in power; for any other recipe its time and power. */
    fun stats(sr: Searchable) = if (makesProduct) productInfo(sr).text else rowInfo(sr).text
    val filterDialog = ClientSearchFilter(parent)
    /** The list under the My tier field. */
    val menu = ClientDialog.Menu()
    var visible = OFF
    var hasTargetSpawnPos = OFF
    var targetSpawnCanvasX = 0.0
    var targetSpawnCanvasY = 0.0
    var wire: OpenWire? = null
    var switchTargetNode: CoreModelNode? = null
    var stickyHoverRecipe: Searchable? = null
    var stickyHoverRowY = 0
    /** The lit row, by index into the results: what Enter picks. Up/Down move it, and so does the mouse once it moves. */
    var cursor = 0
    /** Whether the row under the mouse takes the light; off after typing or Up/Down until the mouse moves. */
    var mouseCursor = OFF
    var lastMouseX = 0
    var lastMouseY = 0
    var lastObservedGlobalVersion = -1L
    /** Re-runs the search while open; also the favorites listener and the "recipes loaded" callback. */
    val refreshIfVisible = Runnable { if (visible == ON) onSearchQueryChanged(searchBox.value) }

    init {
        searchBox.setResponder { onSearchQueryChanged(it) }
        filterDialog.onFilterChanged = { onSearchQueryChanged(searchBox.value) }
        ClientSearch.Cache.registerFavoritesListener(refreshIfVisible)
    }

    fun layout(): Layout {
        /** Room is left beside it for the preview card. */
        val w = minOf(parent.width - 24, clamp(parent.width * 9 / 16, 460, 720))
        val h = minOf(parent.height - 24, clamp(parent.height * 3 / 4, 300, 520))
        return Layout((parent.width - w) / 2, (parent.height - h) / 2, w, h, toggle(tabs.size >= 2 || openFamily != null || openProduct != null), toggle(outsideRow()),
            font.width(tr("search.help_btn")) + 12, font.width(tr("filter.btn")) + 12)
    }

    fun openForWire(wire: OpenWire) {
        this.wire = wire
        GregsheetMod.LOGGER.info("[Gregsheet] [UI] ClientSearchDialog opened (Contextual Drag & Search for stack: '{}', isInput: {}).",
            wire.port.stack?.displayName ?: "null", wire.port.side)
        showAt(wire.x, wire.y)
    }

    fun openAt(canvasX: Double, canvasY: Double) {
        wire = null
        GregsheetMod.LOGGER.info("[Gregsheet] [UI] ClientSearchDialog opened at canvas pos ({}, {}).", canvasX, canvasY)
        showAt(canvasX, canvasY)
    }

    fun showAt(canvasX: Double, canvasY: Double) {
        hasTargetSpawnPos = ON
        targetSpawnCanvasX = canvasX
        targetSpawnCanvasY = canvasY
        show("")
    }

    /**
     * clicked: the tile that was clicked; its item stays and the rest may change. An input lists what the machine makes with it ("m:mixer in:wood_pulp"), an
     * output the ways the machine makes it.
     */
    fun openForSwitch(targetNode: CoreModelNode, clicked: Port? = null) {
        switchTargetNode = targetNode
        wire = null
        hasTargetSpawnPos = OFF
        val machine = targetNode.machineIcon?.let { "m:${it.path} " } ?: targetNode.recipeCategoryId?.let { "[${it.path}] " } ?: ""
        val kept = clicked?.stack
        show(if (clicked?.side == Side.INPUT && kept?.id != null) "${machine}in:${kept.id!!.path} " else machine)
        if (clicked?.side == Side.OUTPUT && kept?.id != null) { pick(ClientSearch.Query.ProductRow(kept.id!!, kept.displayName, 0, 0)) }
    }

    override val isVisible get() = visible == ON

    fun show(prefill: String) {
        visible = ON
        openFamily = null
        openProduct = null
        this.prefill = prefill
        selectedTab = null
        tabScroll = 0
        stickyHoverRecipe = null
        lastObservedGlobalVersion = ClientSearch.Cache.GLOBAL_VERSION
        scroll.toTop()
        modules = CoreStorage.pageManager.pages.filter { it.isModuleSubPage && !CoreSolverModules.holds(it, CoreStorage.pageManager.activePage) }
            .map { ClientSearch.Query.ModuleRow(it, CoreSolverModules.card(it)) }
        searchBox.value = prefill
        searchBox.isFocused = true
        ClientSearch.Cache.ensureGlobalRecipesCachedAsync(refreshIfVisible)
        updateSearchResultsSynchronously(prefill)
    }

    fun hide() {
        queryEngine.cancelPendingSearch()
        visible = OFF
        wire = null
        switchTargetNode = null
        stickyHoverRecipe = null
        menu.clear()
        kit.release()
    }

    override fun close() { hide() }

    fun onSearchQueryChanged(query: String?) {
        scroll.toTop()
        queryEngine.scheduleSearch(query, wire, showFavoritesOnly, selectedTab, openFamily, toggle(switchTargetNode != null), openProduct?.id) { applyResults(it) }
    }

    fun updateSearchResultsSynchronously(query: String?) {
        applyResults(queryEngine.computeSearchResults(query, wire, showFavoritesOnly, selectedTab, openFamily, ON, toggle(switchTargetNode != null), openProduct?.id))
    }

    fun applyResults(results: ClientSearch.Query.Results) {
        rowInfo.clear()
        productInfo.clear()
        rows.clear()
        /** The ways to make the open product: hearted ones first, then the fastest. */
        val listed = results.rows.map { if (it is ClientSearch.Query.ModifierRow) OptionRow(it.options) else it }
        val found = if (!makesProduct) listed
            else ClientSearch.Cache.heartedRecipeIds.let { hearted ->
                listed.filter { recipeOf(it) != null }
                    .sortedWith(compareByDescending<Any> { recipeOf(it)!!.recipeId in hearted }.thenByDescending { productInfo(recipeOf(it)!!).rate })
            }
        val all = results.machines + findModules() + listOfNotNull(openFamily?.let { ClientSearch.Query.AnyMaterial(it) }) + found
        /** What can't be built yet goes to the bottom, in the same order. */
        val (later, now) = all.partition { queryEngine.later(it) != null }
        rows.addAll(now)
        if (later.isNotEmpty()) { rows.add(ClientSearch.Query.Later) }
        rows.addAll(later)
        tabs = results.tabs
        total = results.total
        if (selectedTab != null && tabs.none { it.categoryId == selectedTab }) selectedTab = null
        /** Enter should not add a whole line nobody looked at. */
        cursor = maxOf(0, rows.indexOfFirst { it !is ClientSearch.Query.TemplateRow && it !== ClientSearch.Query.Later })
        mouseCursor = OFF
    }

    /**
     * Up to three modules, then up to three templates, for the wire's slot and the plain words typed: what makes it, or from an output the modules that take
     * it (a template only says what it makes). A module that mainly makes it goes before one that has it left over.
     */
    fun findModules(): List<Any> {
        val typed = lower(searchBox.value.trim())
        val from = wire?.port
        val stack = from?.stack
        if (switchTargetNode != null || showFavoritesOnly == ON || selectedTab != null || openFamily != null || ClientTutorial.active == ON
            || stack == null && typed.length < 2 || typed.any { it in ":[]@#%|!<>^&\"" }) return listOf()
        fun makes(made: Stack) = if (stack != null) made == stack || stack.matchesOrAlternative(made) else typed in lower(made.displayName)
        val found = modules.filter { m ->
            typed in m.search && when {
                stack == null -> true
                from.side == Side.INPUT -> m.card.outputs.any(::makes)
                else -> m.card.inputs.any { it == stack || it.matchesOrAlternative(stack) }
            }
        }.sortedWith(compareByDescending<ClientSearch.Query.ModuleRow> { m -> m.main?.let(::makes) == true }.thenBy { it.page.name }).take(3)
        val names = modules.mapTo(HashSet()) { it.page.name }
        val lines = if (from?.side == Side.OUTPUT) listOf() else Templates.current()?.shown.orEmpty().filter {
            it.name !in names && typed in lower(it.name + " " + it.icon!!.displayName) && (stack == null || makes(it.icon))
        }
        return found + lines.sortedBy { it.tier }.take(3).map { ClientSearch.Query.TemplateRow(it) }
    }

    /** Whether the search came from a wire's slot, so the Take from Outside / Send Out row shows above the results. */
    fun outsideRow() = wire?.port?.stack != null
    /** The lit row, kept inside the results; -1 is the outside row. Only call with a row present. */
    fun cursorIndex() = clamp(cursor, if (outsideRow()) -1 else 0, rows.size - 1)

    /** Up/Down: moves the lit row past the Later line, scrolls it into view and shows its preview (its place is taken when drawn). */
    fun moveCursor(step: Int) {
        val next = cursorIndex() + step
        val to = if (rows.getOrNull(next) === ClientSearch.Query.Later) next + step else next
        cursor = if (to < (if (outsideRow()) -1 else 0) || to >= rows.size) cursorIndex() else to
        mouseCursor = OFF
        if (cursor < 0) { stickyHoverRecipe = null }
        else {
            scroll.show(cursor)
            stickyHoverRecipe = recipeOf(rows[cursor])
        }
    }

    /** Take from Outside / Send Out: a source or drain tile where the wire was dropped, wired to its slot. */
    fun addOutside() {
        val target = wire!!
        parent.actionHandler.addOutsideTile(target.port, target.x, target.y)
        hide()
    }

    override val focusedWidget: GuiEventListener? get() {
        if (filterDialog.visible == ON) { filterDialog.searchBox.takeIf { it.isFocused && it.isVisible }?.let { return it } }
        return if (searchBox.isFocused && searchBox.isVisible) searchBox else null
    }

    override fun mouseClicked(mouse: Mouse): Boolean {
        if (visible == OFF) return false
        if (filterDialog.visible == ON) return filterDialog.mouseClicked(mouse)
        if (menu.mouseClicked(mouse)) return true
        val l = layout()
        previewCard()?.let { card ->
            if (card.box.contains(mouse)) {
                val ingredient = card.ingredientAt(mouse.x.toInt(), mouse.y.toInt())
                if (ingredient != null && mouse.button == 0) Viewer.activeAdapter.handleHoveredIngredientClick(ingredient, searchBox)
                else if (ingredient != null && mouse.button == 1) Viewer.activeAdapter.handleHoveredIngredientLookup(ingredient, OFF)
                return true
            }
        }
        if (!ClientDialog.inside(mouse, l.x, l.y, l.w, l.h)) {
            hide()
            return true
        }
        kit.click(mouse)
        /** Typing always goes to the search box. */
        searchBox.isFocused = true
        return true
    }

    fun toggleFavorite(sr: Searchable) {
        if (sr.recipe == null) return
        ClientSearch.Cache.toggleFavoriteRecipe(sr.recipe)
        updateSearchResultsSynchronously(searchBox.value)
        /** The light stays on the row just clicked. */
        mouseCursor = ON
    }

    /** Back from a family's members, or a product's recipes, to the results it was picked from. */
    fun closeFamily() {
        if (openFamily == null) { openProduct = null }
        openFamily = null
        searchBox.value = textBeforeFamily
        updateSearchResultsSynchronously(textBeforeFamily)
    }

    /**
     * A machine row places the machine with its first recipe, then lists its recipes to switch to (Esc keeps the first). A family row lists its members, with
     * the search box emptied to narrow them.
     */
    fun pick(row: Any) {
        if (row === ClientSearch.Query.Later) return
        if (row is ClientSearch.Query.FamilyRow) {
            textBeforeFamily = searchBox.value
            openFamily = row.family
            scroll.toTop()
            searchBox.value = ""
            updateSearchResultsSynchronously("")
            return
        }
        if (row is ClientSearch.Query.ProductRow) {
            textBeforeFamily = searchBox.value
            openProduct = row
            scroll.toTop()
            searchBox.value = prefill
            updateSearchResultsSynchronously(prefill)
            return
        }
        if (row is ClientSearch.Query.Machine) {
            addRecipeAt(row.first, parent.width, parent.height).firstOrNull()?.let { parent.dialogManager.openRecipeSwitchDialog(it) }
            return
        }
        if (row is ClientSearch.Query.ModuleRow || row is ClientSearch.Query.TemplateRow) return addModule(row)
        if (row is ClientSearch.Query.AnyMaterial) {
            /** Iron stands in when the family has it, as the plainest material; the card is marked, so it shows no material until a wire brings one. */
            val members = CoreModelRecipe.Families.members
            val standIn = row.family.members.firstOrNull { members[it]?.material == "iron" } ?: row.family.members[0]
            val switched = switchTargetNode
            if (switched == null) { addRecipeAt(standIn, parent.width, parent.height).singleOrNull()?.let { it.genericMaterial = members[standIn]!!.material } }
            else {
                Viewer.activeAdapter.convertToNode(standIn.recipe)?.let { parent.actionHandler.switchNodeRecipe(switched, it) }
                switched.genericMaterial = members[standIn]!!.material
                hide()
            }
            parent.rebuildWidgets()
            return
        }
        val sr = recipeOf(row)!!
        val switchTarget = switchTargetNode
        if (switchTarget != null) {
            Viewer.activeAdapter.convertToNode(sr.recipe)?.let { parent.actionHandler.switchNodeRecipe(switchTarget, it) }
            /** A picked recipe is a real one, also on a card that was for any material. */
            switchTarget.genericMaterial = ""
            parent.rebuildWidgets()
            hide()
        }
        else { addRecipeAt(sr, parent.width, parent.height) }
    }

    /** Puts a card of a module, or of a template made a module, where a recipe would go, wired like one. */
    fun addModule(row: Any) {
        val at = spawnPoint(parent.width, parent.height).also { it[0] += CoreModelNode.DEFAULT_CARD_WIDTH / 2.0 }
        val card = if (row is ClientSearch.Query.ModuleRow) parent.actionHandler.placeModule(row.page, 1.0, at)
            else Templates.current()!!.build((row as ClientSearch.Query.TemplateRow).template)?.let {
                parent.actionHandler.placeTemplate(it, Templates.start(it.graph), at)
            }
        val target = wire
        if (card != null && target != null) { Spawner.linkContextualWire(parent, target, card) }
        parent.rebuildWidgets()
        hide()
    }

    /** Where a picked card goes: beside the wire's end, else where the search was opened. */
    fun spawnPoint(screenWidth: Int, screenHeight: Int): DoubleArray {
        val target = wire
        return when {
            target != null -> doubleArrayOf(if (target.port.side == Side.INPUT) target.x - CoreModelNode.DEFAULT_CARD_WIDTH else target.x, target.y - 30)
            hasTargetSpawnPos == ON -> doubleArrayOf(targetSpawnCanvasX - CoreModelNode.DEFAULT_CARD_WIDTH / 2.0, targetSpawnCanvasY - 30)
            else -> ClientGuiScreen.getNextNodeCenterPosition(screenWidth, screenHeight)
        }
    }

    fun addRecipeAt(sr: Searchable, screenWidth: Int, screenHeight: Int): List<CoreModelNode> {
        val target = wire
        val spawn = spawnPoint(screenWidth, screenHeight)
        val nodes = Viewer.placeRecipe(sr.recipe, spawn[0], spawn[1])
        if (nodes.isEmpty()) { GregsheetMod.LOGGER.warn("[Gregsheet] [UI] Failed to convert recipe to CoreModelNode: {}", sr.displayName) }
        else if (target != null) {
            Spawner.linkContextualWire(parent, target, if (target.port.side == Side.INPUT) nodes.last() else nodes.first())
            wire = null
        }
        parent.rebuildWidgets()
        hide()
        return nodes
    }

    override fun mouseScrolled(mouse: Mouse): Boolean {
        if (visible == OFF) return false
        if (filterDialog.visible == ON) return filterDialog.mouseScrolled(mouse)
        if (menu.open == ON) return true
        val l = layout()
        /** The upper bound is applied when drawing. */
        if (l.hasTabs == ON && ClientDialog.inside(mouse, l.listX, l.tabY, l.listW, TAB_H)) {
            tabScroll = maxOf(0, tabScroll - sign(mouse.scroll).toInt() * 40)
        }
        else if (kit.scroll(mouse, 2.0)) { mouseCursor = ON }
        return true
    }

    override fun keyPressed(key: Key): Boolean {
        if (visible == OFF) return false
        if (filterDialog.visible == ON) return filterDialog.keyPressed(key)
        if (key.isEscape && menu.open == ON) {
            menu.open = OFF
            return true
        }
        val any = rows.isNotEmpty() || outsideRow()
        /** Enter does what a click on the lit row does; Up/Down move the light */
        if (key.isEscape && openFamily == null && openProduct == null) hide()
        else if (key.isEscape || (key.code == GLFW.GLFW_KEY_BACKSPACE && openFamily != null && searchBox.value.isEmpty())) closeFamily()
        else if (key.isEnter && any) {
            if (cursorIndex() < 0) { addOutside() }
            else { pick(rows[cursorIndex()]) }
        }
        else if ((key.code == GLFW.GLFW_KEY_UP || key.code == GLFW.GLFW_KEY_DOWN) && any) moveCursor(if (key.code == GLFW.GLFW_KEY_DOWN) 1 else -1)
        else if (!lookUpPreviewIngredient(key.code)) searchBox.keyPressed(key)
        return true
    }

    /** R / U look up the recipes or uses of the ingredient hovered in the preview card. */
    fun lookUpPreviewIngredient(keyCode: Int): Boolean {
        if (keyCode != GLFW.GLFW_KEY_R && keyCode != GLFW.GLFW_KEY_U) return false
        val ingredient = previewCard()?.ingredientAt(lastMouseX, lastMouseY)
        return ingredient != null && Viewer.activeAdapter.handleHoveredIngredientLookup(ingredient, toggle(keyCode == GLFW.GLFW_KEY_R))
    }

    override fun charTyped(char: Char): Boolean {
        if (visible == OFF) return false
        if (filterDialog.visible == ON) return filterDialog.charTyped(char)
        return searchBox.charTyped(char)
    }

    override fun mouseDragged(mouse: Mouse) = visible == ON && (filterDialog.kit.drag(mouse.y) || kit.drag(mouse.y))
    override fun mouseReleased(mouse: Mouse) = filterDialog.kit.release() || kit.release()
    fun destroy() { ClientSearch.Cache.unregisterFavoritesListener(refreshIfVisible) }

    /** "20 s · 2 EU/t" and the tier for a result row; empty text when the recipe has neither. */
    fun rowInfo(sr: Searchable): RowInfo = rowInfo.computeIfAbsent(sr) { k ->
        val node = (try { Spawner.convertRecipeToNode(k.recipe) } catch (e: RuntimeException) { null })
            ?: return@computeIfAbsent RowInfo("", null, k.inputNames.orEmpty().distinct(), k.outputNames.orEmpty().distinct())
        fun names(side: Side) = node.slots(side).map { it.slotName }.distinct()
        val seconds = node.baseDurationTicks / TICKS_PER_SECOND
        val power = abs(node.baseEUt)
        RowInfo(listOfNotNull(if (seconds > 0) (if (seconds == Math.rint(seconds)) seconds.toLong().toString() else fmt("%.2f", seconds)) + " s" else null, if (power > 0) (if (node.isGenerator) "+" else "") + Numbers.formatCompactNumber(power) + " " + node.energyType.unitLabel else null).joinToString(" · "),
            if (power > 0) node.targetTier ?: node.recipeTier else null, names(Side.INPUT), names(Side.OUTPUT), node, Viewer.activeAdapter.kept(k.recipe))
    }

    override fun renderModal(context: ClientDialog.ModalContext) {
        if (visible == OFF) return
        val mouseX = context.mouseX
        val mouseY = context.mouseY
        /** Retry if the recipe viewer was not ready yet when the dialog opened */
        if (ClientSearch.Cache.GLOBAL_CACHED == OFF && ClientSearch.Cache.IS_CACHING == OFF) {
            ClientSearch.Cache.ensureGlobalRecipesCachedAsync(refreshIfVisible)
        }
        /** Refresh when background indexing finishes or the recipe cache changes */
        if (ClientSearch.Cache.GLOBAL_VERSION != lastObservedGlobalVersion) {
            lastObservedGlobalVersion = ClientSearch.Cache.GLOBAL_VERSION
            onSearchQueryChanged(searchBox.value)
        }
        if (mouseX != lastMouseX || mouseY != lastMouseY) mouseCursor = ON
        lastMouseX = mouseX
        lastMouseY = mouseY
        val g = context.graphics
        g.layer(600f) {
            val busy = filterDialog.visible == ON || menu.open == ON
            val k = kit.begin(g, if (busy) ClientDialog.OFF_SCREEN else mouseX, if (busy) ClientDialog.OFF_SCREEN else mouseY)
            val l = layout()
            /** Only EMI's recipes tell what comes at which tier. */
            val tierX = l.x + l.w - 22 - if (ModCompat.isEmiLoaded()) font.width(tr("search.my_tier")) + ClientGui.TierLabel.WIDTH + 26 else 0
            k.frame(l.x, l.y, l.w, l.h, k.fit(headerTitle(), tierX - l.x - 14))
            k.closeBox(l.x + l.w - 18, l.y + 3) { hide() }
            if (ModCompat.isEmiLoaded()) { renderMyTier(k, tierX, l.y + 3, l.x + l.w - 22 - tierX) }
            /** Search box and the help, favorites and filter buttons */
            val btnY = l.y + 30
            k.input(searchBox, l.listX, btnY, l.searchW, TOP_BTN_H)
            topButton(k, tr("search.help_btn"), l.helpBtnX, btnY, l.helpW, OFF, "gui.gregsheet.search.help_tooltip") {
                hide()
                parent.dialogManager.openNotes("manual/search")
            }
            topButton(k, if (showFavoritesOnly == ON) "★" else "☆", l.favBtnX, btnY, TOP_BTN_W, showFavoritesOnly, "gui.gregsheet.filter.favorites_tooltip") {
                showFavoritesOnly = showFavoritesOnly.other()
                updateSearchResultsSynchronously(searchBox.value)
            }
            topButton(k, tr("filter.btn"), l.filterBtnX, btnY, l.filterW, toggle(!ClientSearchFilter.Config.excludedCategories.isEmpty()),
                "gui.gregsheet.filter.btn_tooltip") {
                filterDialog.updateCategories(ClientSearch.discoverCategories(ClientSearch.Cache.globalRecipes))
                filterDialog.visible = ON
            }
            val family = openFamily
            val product = openProduct
            if (family != null || product != null) {
                val backW = font.width(tr("search.family_back")) + 12
                k.tab(tr("search.family_back"), l.listX, l.tabY, backW, TAB_H, OFF) { closeFamily() }
                val info = if (family != null) tr("search.family_info", family.materialCount)
                    else tr("search.product_info", rows.sumOf { if (it is OptionRow) it.fitting.size else if (it === ClientSearch.Query.Later) 0 else 1 },
                        product!!.name)
                k.text(k.fit(info, l.listW - backW - 6), l.listX + backW + 6, l.tabY + 3, Theme.MUTED)
            }
            else if (l.hasTabs == ON) { renderTabs(k, l) }
            if (l.hasOutside == ON) renderOutsideRow(k, l)
            k.list(scroll, rows, l.listX, l.listY, l.listW, l.listH, ROW_HEIGHT) { row, i, x, y, w ->
                /** Once the mouse moves, the row under it takes the light and shows its preview */
                val pointed = mouseCursor == ON && row !== ClientSearch.Query.Later && k.hover(x, y, w, ROW_HEIGHT)
                if (pointed) { cursor = i }
                val lit = toggle(i == cursorIndex())
                val need = queryEngine.later(row)
                when (row) {
                    ClientSearch.Query.Later -> k.g.fill(k.text(tr("search.later"), x + 8, y + 12, Theme.MUTED) + 8, y + 16, x + w - 8, y + 17, Theme.CARD_LINE)
                    is ClientSearch.Query.Machine -> renderMachineRow(k, row, x, y, w, lit)
                    is ClientSearch.Query.ModuleRow -> renderModuleRow(k, row, row.main, row.page.name, row.card.targetTier, tr("search.module_row",
                        row.page.graph.nodes.count { !it.isJunction }, row.card.inputs.joinToString { it.slotName }), null, x, y, w, lit)
                    is ClientSearch.Query.TemplateRow -> renderModuleRow(k, row, row.template.icon, row.template.name, row.template.tier,
                        tr("search.template_row", row.template.recipes.size), need, x, y, w, lit)
                    is ClientSearch.Query.FamilyRow -> renderFamilyRow(k, row.family,
                        tr("search.family_row", row.family.members[0].categoryName.ifEmpty { row.family.members[0].categoryId.orEmpty() }, row.materials),
                        need, x, y, w, lit) { pick(row) }
                    is ClientSearch.Query.ProductRow -> renderProductRow(k, row, x, y, w, lit)
                    is ClientSearch.Query.AnyMaterial -> renderFamilyRow(k, row.family, tr("search.family_any"), null, x, y, w, lit) { pick(row) }
                    else -> renderRow(k, row, need, x, y, w, lit)
                }
                if (pointed) { stickyHoverRecipe = recipeOf(row) }
                if (stickyHoverRecipe != null && recipeOf(row) === stickyHoverRecipe) { stickyHoverRowY = y }
                /** Greyed over its pictures too, until the light is on it. */
                if (need != null && lit == OFF) { k.g.layer(250f) { k.g.fill(x, y, x + w, y + ROW_HEIGHT, Theme.alpha(Theme.SLOT, 0x78)) } }
            }
            if (rows.isEmpty()) renderEmptyList(k, l)
            k.hint(text(if (family != null) "gui.gregsheet.search.hint_family" else if (product != null) "gui.gregsheet.search.hint_product" else if (switchTargetNode != null) "gui.gregsheet.search.hint_switch"
                else "gui.gregsheet.search.hint"), l.listX, l.y + l.h - 14, l.listW)
            renderPreview(g, l, mouseX, mouseY, context.screenWidth, context.screenHeight)
            menu.render(g, mouseX, mouseY)
            k.tooltip?.let { ClientRenderTooltips.Board.renderComponentTooltip(g, it, mouseX, mouseY) }
        }
        if (filterDialog.visible == ON) filterDialog.render(g, mouseX, mouseY)
    }

    /** The My tier field in the title bar: a click lists the tiers. */
    fun renderMyTier(k: ClientDialog.Kit, x: Int, y: Int, w: Int) {
        fun set(tier: Voltage?) {
            CoreStorage.myTier = tier
            scroll.toTop()
            updateSearchResultsSynchronously(searchBox.value)
        }
        val hover = k.hit(x, y, w, 14) {
            menu.clear().add(tr("search.my_tier_any"), null, toggle(CoreStorage.myTier == null)) { set(null) }
            for (tier in Voltage.entries) { menu.add("", ClientDialogPages.Settings.tierPicture(tier), toggle(CoreStorage.myTier == tier)) { set(tier) } }
            menu.openAt(x.toDouble(), y + 14.0, 4, parent.width - 4, parent.height - 4)
        }
        if (hover) { k.tooltip = tr("search.my_tier_tip").split("\n").map { Component.literal(it) } }
        val tier = CoreStorage.myTier
        k.box(x, y, w, 14, if (hover) Theme.CARD_LINE else Theme.SLOT, when { tier != null -> Theme.SELECTED; hover -> Theme.HOVER_LINE; else -> Theme.SLOT_LINE })
        val end = k.text(tr("search.my_tier"), x + 5, y + 3, Theme.MUTED) + 5
        if (tier == null) { k.text(tr("search.my_tier_any"), end, y + 3, Theme.TEXT) }
        else { ClientGui.TierLabel.draw(k.g, tier, end, y + 2) }
        k.textRight("▾", x + w - 4, y + 3, Theme.MUTED)
    }

    /** What a row under Later is missing: "needs HV power", "needs Toluene, from HV". */
    fun reason(k: ClientDialog.Kit, need: Viewer.Need?, w: Int): String {
        val missing = need?.input?.let { ClientNoteText.Symbols.itemOf(it) ?: ClientNoteText.Symbols.fluidOf(it) }?.displayName
        return when {
            need == null -> ""
            /** A long name is cut, never the tier. */
            missing != null -> tr("search.needs_input", k.fit(missing, w - font.width(tr("search.needs_input", "", need.tier.name))), need.tier.name)
            else -> tr("search.needs_power", need.tier.name)
        }
    }

    /** A row's note; under Later it says first what is missing. */
    fun renderNote(k: ClientDialog.Kit, note: String, need: Viewer.Need?, x: Int, y: Int, w: Int) {
        val reason = reason(k, need, w)
        val end = k.text(k.fit(reason, w), x, y, Theme.TEXT)
        if (reason.isEmpty() || x + w - end > 30) { k.text(k.fit(if (reason.isEmpty()) note else " · $note", x + w - end), end, y, Theme.MUTED) }
    }

    /** The preview card stays while the mouse is near the dialog or the card. */
    fun renderPreview(g: GuiGraphics, l: Layout, mouseX: Int, mouseY: Int, sw: Int, sh: Int) {
        val card = previewCard()
        if (card == null || !l.box.around(card.box).grow(16).contains(mouseX, mouseY)) { stickyHoverRecipe = null }
        else if (filterDialog.visible == OFF) { card.render(g, mouseX, mouseY) }
    }

    fun previewCard() = stickyHoverRecipe?.let { ClientSearchPreview.beside(it, layout().box, stickyHoverRowY, parent.width, parent.height) }

    fun headerTitle(): String {
        openFamily?.let { return it.title }
        openProduct?.let { return it.name }
        switchTargetNode?.let { return tr("switch_recipe.title", it.name) }
        val target = wire ?: return tr("hotkey_hud.add")
        return tr(if (target.port.side == Side.INPUT) "search.producers_for" else "search.consumers_for", target.port.stack?.displayName ?: "Item")
    }

    /**
     * The first row when the search came from a wire: Take from Outside for an input, Send Out for an output, with the item and the rate it would be set to.
     */
    fun renderOutsideRow(k: ClientDialog.Kit, l: Layout) {
        val target = wire!!
        val stack = target.port.stack!!
        val side = target.port.side
        if (mouseCursor == ON && k.hover(l.listX, l.outsideY, l.listW, OUTSIDE_H)) {
            cursor = -1
            stickyHoverRecipe = null
        }
        k.hit(l.listX, l.outsideY, l.listW, OUTSIDE_H) { addOutside() }
        val lit = cursorIndex() < 0
        k.box(l.listX, l.outsideY, l.listW, OUTSIDE_H, if (lit) Theme.ROW_HOVER else Theme.CARD, if (lit) Theme.HOVER_LINE else Theme.CARD_LINE)
        ClientRender.Ingredients.render(k.g, stack, l.listX + 4, l.outsideY + 4)
        val rate = parent.graph.missingRate(target.port)
        val end = k.text(tr(if (side == Side.INPUT) "menu.take_from_outside" else "menu.send_out"), l.listX + 26, l.outsideY + 8, Theme.of(side))
        val what = if (rate > EPS) ClientGuiFormat.formatRate(rate, stack) else tr(if (side == Side.INPUT) "search.outside_endless" else "search.outside_void")
        k.text(k.fit(stack.displayName + " · " + what, l.listX + l.listW - end - 12), end + 8, l.outsideY + 8, Theme.MUTED)
    }

    /** What a row says at the right of its second line. */
    fun note(k: ClientDialog.Kit, sr: Searchable, need: Viewer.Need?, w: Int) = listOf(reason(k, need, w), stats(sr)).filter { it.isNotEmpty() }.joinToString(" · ")

    /**
     * A button for each option of a row: the modifier's picture, none for the plain recipe, and in a wide one the time it takes (or how fast it makes the
     * open product). Returns the modifier under the mouse.
     */
    fun renderOptions(k: ClientDialog.Kit, row: OptionRow, x: Int, y: Int, w: Int, h: Int): Stack? {
        var over: Stack? = null
        row.options.forEachIndexed { i, option ->
            val left = x + i * w
            val hover = k.hover(left, y, w, h)
            val shown = toggle(option === row.shown)
            k.pickBox(left, y, w - 2, h, shown, toggle(hover))
            val stack = rowInfo(option.recipe).node?.inputs?.firstOrNull { it.isModifier(option) }
            if (stack != null) {
                val top = y + (h - 18) / 2
                Viewer.drawStack(k.g, stack, left + 1, top)
                if (hover) { over = stack }
            }
            else if (hover) { k.tooltip = listOf(ClientDialog.line(tr("search.no_modifier"), Theme.TEXT)) }
            if (w > SLIM_OPTION_W) { k.textRight(optionLabel(option), left + w - 6, y + (h - 8) / 2, if (shown == ON) Theme.TEXT else Theme.MUTED) }
            else if (stack == null) { k.textCenter("–", left + w / 2 - 1, y + (h - 8) / 2, Theme.MUTED) }
            if (!hover && isLater(option)) { k.g.layer(250f) { k.g.fill(left, y, left + w - 2, y + h, Theme.alpha(Theme.SLOT, 0x78)) } }
        }
        return over
    }

    fun optionLabel(option: Option) = stats(option.recipe).substringBefore(" · ")

    /**
     * A result row: the whole row adds the recipe, the star or a right-click makes it a favourite. One with options has a button for each: left of the
     * widest note any of them has, so that the buttons stand still, or before the arrow when they are ingredients.
     */
    fun renderRow(k: ClientDialog.Kit, row: Any, need: Viewer.Need?, x: Int, y: Int, w: Int, lit: Toggle) {
        val target = wire
        val starX = x + w - 20
        val starY = y + 7
        /** The recipe type is left out when it is the open tab's or the card's own. */
        val type = recipeOf(row)!!.let { it.categoryName.ifEmpty { it.categoryId.orEmpty() } }
            .takeIf { switchTargetNode == null && tabs.none { tab -> tab.categoryId == selectedTab && tab.name == it } }.orEmpty()
        val options = row as? OptionRow
        val atRight = options?.changesSpeed() == true
        var optionW = SLIM_OPTION_W
        var optionsX = starX
        if (options != null && atRight) {
            val widest = options.options.maxOf { font.width(note(k, it.recipe, need, w / 3)) }
            val noteW = minOf(w / 3, maxOf(font.width(type) + ClientGui.TierLabel.WIDTH + 6, widest))
            val wide = options.options.maxOf { font.width(optionLabel(it)) } + 28
            if (options.options.size * wide <= (w - noteW) / 2) { optionW = wide }
            optionsX = starX - 12 - noteW - options.options.size * optionW
        }
        else if (options != null) { optionsX = x + 5 + Viewer.sideWidth(plainInputs(options.first).size) }
        val textEnd = if (atRight) optionsX else starX
        options?.point(k, optionsX, y + 6, optionW, 20, lit)
        val sr = recipeOf(row)!!
        val query = searchBox.value.trim()
        val isDefault = ModCompat.isEmiLoaded()
            && ViewerEmi.Search.isDefaultRecipe(sr.recipe, toggle(target != null), queryEngine.currentContextualDefaultRecipeId, toggle(!query.isEmpty()),
                query)
        k.hit(x, y, w, ROW_HEIGHT) { pick(row) }
        k.rightHit(x, y, w, ROW_HEIGHT) { toggleFavorite(sr) }
        if (lit == ON) {
            k.g.fill(x, y, x + w, y + ROW_HEIGHT, Theme.ROW_HOVER)
            k.g.renderOutline(x, y, w, ROW_HEIGHT, Theme.HOVER_LINE)
        }
        /** The recipe EMI would pick gets an amber bar on its left edge. */
        if (isDefault) k.g.fill(x, y, x + 2, y + ROW_HEIGHT, Theme.SELECTED)
        val matched = ClientSearch.findMatchedOutput(sr, queryEngine.currentParsedQuery, target?.port?.stack?.id, target?.port?.stack?.displayName)
        val names = rowInfo(sr)
        val iconW = if (options == null || names.node == null) Viewer.activeAdapter.renderRowIcon(k.g, sr.recipe, x - 1, y - 1, matched?.id, matched?.name)
            else Viewer.renderNodeRowIcon(k.g, names.node, x - 1, y - 1, matched?.id, matched?.name, plainInputs(options.shown),
                if (atRight) 0 else options.options.size * optionW)
        if (options != null) {
            renderOptions(k, options, optionsX, y + 6, optionW, 20)?.let { k.tooltip = listOf(ClientDialog.line(it.slotName, Theme.TEXT)) }
        }
        val inputs = when {
            options == null -> names.inputs
            atRight -> plainInputs(options.shown).map { it.slotName }.distinct()
            /** In the order of the pictures: the one with the buttons last. */
            else -> names.node?.inputs.orEmpty().sortedBy { it.isModifier(options.shown) }.map { it.slotName }.distinct()
        }
        val tier = if (makesProduct) productInfo(sr).tier else names.tier
        val textX = x - 1 + maxOf(58, iconW + 4)
        val half = if (options == null) (starX - 4 - textX) / 2 else w / 3
        /** In a list of what makes one thing every row gives the same, so there what goes in is the big line. */
        val inputsBig = makesProduct || target?.port?.side == Side.INPUT
        /** The machine's name for one that needs nothing (a Water Collector). */
        val takes = inputs.joinToString(" + ").ifEmpty { sr.displayName }
        /** What was looked for first, like its icon. A generator's fuel makes no item, so its row is named by the fuel. */
        val gives = names.outputs.sortedByDescending { it.equals(matched?.name, ignoreCase = true) }.joinToString(" + ")
        /** First line: what comes out (or goes in), and at the right the recipe type and the tier label. */
        val tierX = starX - 4 - ClientGui.TierLabel.WIDTH
        if (tier != null) ClientGui.TierLabel.draw(k.g, tier, tierX, y + 4)
        val typeX = k.textRight(k.fit(type, half - ClientGui.TierLabel.WIDTH - 6), tierX - 6, y + 5, Theme.MUTED)
        k.text(k.fit((if (sr.isSupported == ON) "" else "[" + tr("search.badge.unsupported") + "] ") + if (inputsBig) takes else gives.ifEmpty { takes },
            minOf(typeX, textEnd) - 8 - textX), textX, y + 5, if (isDefault) Theme.SELECTED else Theme.TEXT)
        /** Second line: the other side, small, and at the right what is missing, time and power. */
        val noteW = minOf(half, font.width(note(k, sr, need, half)))
        renderNote(k, stats(sr), need, starX - 4 - noteW, y + 17, noteW)
        if (gives.isNotEmpty() && gives != takes) {
            val scale = ClientGui.crisp(k.g, 0.75f)
            k.g.at(textX.toFloat(), y + 24 - 7 * scale, scale) {
                k.text(k.fit(if (inputsBig) tr("search.makes", gives) else tr("search.from", takes),
                    ((minOf(starX - 4 - noteW, textEnd) - 8 - textX) / scale).toInt()), 0, 0, Theme.MUTED)
            }
        }
        /** Favourite star at the right edge: shown when it is a favourite or the row is lit */
        val isFav = ClientSearch.Cache.isRecipeFavorite(sr.recipe)
        val starHover = k.hit(starX, starY, 16, 18) { toggleFavorite(sr) }
        if (starHover) Theme.hoverBox(k.g, starX, starY, 16, 18)
        if (isFav || starHover || lit == ON) {
            k.text(if (isFav) "★" else "☆", starX + 4, starY + 5, when { isFav -> Theme.SELECTED; starHover -> Theme.TEXT; else -> Theme.FAINT })
        }
    }

    fun machineIcon(m: ClientSearch.Query.Machine): ItemStack =
        machineIcons.getOrPut(m.categoryId) { stackOf(Spawner.convertRecipeToNode(m.first.recipe)?.machineIcon) }

    /** A machine above the recipes: its icon, name and how many recipes it has; a click places it and lists its recipes, Show All lists them over the board. */
    fun renderMachineRow(k: ClientDialog.Kit, m: ClientSearch.Query.Machine, x: Int, y: Int, w: Int, lit: Toggle) {
        k.hit(x, y, w, ROW_HEIGHT) { pick(m) }
        if (lit == ON) {
            k.g.fill(x, y, x + w, y + ROW_HEIGHT, Theme.ROW_HOVER)
            k.g.renderOutline(x, y, w, ROW_HEIGHT, Theme.HOVER_LINE)
        }
        k.g.fill(x, y, x + 2, y + ROW_HEIGHT, Theme.INPUT)
        val icon = machineIcon(m)
        k.g.renderItem(icon, x + 6, y + 8)
        val allW = font.width(tr("search.show_all")) + 12
        val allX = x + w - allW - 8
        val tierX = allX - ClientGui.TierLabel.WIDTH - 8
        keyOf(icon.item)?.takeIf { CoreCatalogMultiblocks.isMultiblock(it) }?.let { Viewer.activeAdapter.buildTier(it) }?.let { ClientGui.TierLabel.draw(k.g, it, tierX, y + 4) }
        k.text(k.fit(m.name, tierX - x - 36), x + 28, y + 5, Theme.TEXT)
        k.text(k.fit(tr("search.machine_row", m.recipes.size), allX - x - 36), x + 28, y + 17, Theme.MUTED)
        k.button(tr("search.show_all"), allX, y + 8, allW, 16) { parent.dialogManager.openRecipeTable(m) }
    }

    /** A module or a template above the recipes: what it mainly makes, its name, the tier it needs and what it is; a click places it, wired. */
    fun renderModuleRow(k: ClientDialog.Kit, row: Any, main: Stack?, name: String, tier: Voltage?, note: String, need: Viewer.Need?,
        x: Int, y: Int, w: Int, lit: Toggle) {
        k.hit(x, y, w, ROW_HEIGHT) { pick(row) }
        if (lit == ON) {
            k.g.fill(x, y, x + w, y + ROW_HEIGHT, Theme.ROW_HOVER)
            k.g.renderOutline(x, y, w, ROW_HEIGHT, Theme.HOVER_LINE)
        }
        k.g.fill(x, y, x + 2, y + ROW_HEIGHT, Theme.MODULE)
        if (main != null) ClientRender.Ingredients.render(k.g, main, x + 6, y + 8)
        val textW = w - 56 - ClientGui.TierLabel.WIDTH
        if (tier != null) ClientGui.TierLabel.draw(k.g, tier, x + w - ClientGui.TierLabel.WIDTH - 24, y + 4)
        k.text(k.fit(name, textW), x + 28, y + 5, Theme.TEXT)
        renderNote(k, note, need, x + 28, y + 17, w - 40)
    }

    /** The machine tab row: All, then one chip per recipe type; the chosen one lit up. Scrolls sideways when too long. */
    /**
     * A recipe that repeats per material, folded into one row: "Crushed Ore → Purified Ore", its icons stepping through the materials each second; a click
     * lists them.
     */
    /** Something the card's machine can make, in Switch Recipe: its icon, name and how many recipes give it; a click lists them. */
    fun renderProductRow(k: ClientDialog.Kit, row: ClientSearch.Query.ProductRow, x: Int, y: Int, w: Int, lit: Toggle) {
        k.hit(x, y, w, ROW_HEIGHT) { pick(row) }
        if (lit == ON) {
            k.g.fill(x, y, x + w, y + ROW_HEIGHT, Theme.ROW_HOVER)
            k.g.renderOutline(x, y, w, ROW_HEIGHT, Theme.HOVER_LINE)
        }
        ClientRender.Ingredients.render(k.g, productStacks.getOrPut(row.id) { if (item(row.id).let { it != null && it !== Items.AIR }) Stack.item(row.id, row.name, 1.0) else Stack.fluid(row.id, row.name, 1.0) }, x + 6, y + 8)
        k.text(k.fit(row.name, w - 56), x + 28, y + 5, Theme.TEXT)
        k.text(k.fit(if (row.recipes == 1) tr("search.product_row_one") else tr("search.product_row", row.recipes), w - 56), x + 28, y + 17, Theme.MUTED)
        k.text("▶", x + w - 16, y + 12, if (lit == ON) Theme.TEXT else Theme.FAINT)
    }

    /**
     * How a recipe would do on the card being switched: a copy of the card, one machine, takes the recipe, and its full-speed rate of the open product and its
     * power give "87.5 mB/s · 0.73 EU/mB".
     */
    fun productInfo(sr: Searchable): ProductInfo = productInfo.computeIfAbsent(sr) { k ->
        val recipe = (try { Spawner.convertRecipeToNode(k.recipe) } catch (e: RuntimeException) { null }) ?: return@computeIfAbsent ProductInfo(0.0, "", null)
        val copy = CoreModelNode.deserializeNBT(switchTargetNode!!.serializeNBT())!!
        copy.machineCount = 1.0
        val scratch = CoreModelGraph()
        scratch.addNode(copy)
        scratch.switchNodeRecipe(copy, recipe)
        val index = copy.outputs.indexOfFirst { it.id == openProduct!!.id }
        /** As if it could run: a multiblock's card may not have its hatches yet. */
        val rate = if (index < 0) 0.0 else CoreModelNodeLogic.Rates.slotRate(copy, index, Side.OUTPUT, copy.nominalCyclesPerSecond, RateBasis.NOMINAL, ON)
        if (rate <= EPS) return@computeIfAbsent ProductInfo(0.0, "", null)
        val power = abs(copy.role.singleMachinePower.takeIf { it != 0.0 } ?: (copy.overclockResult.eut * com.gregsheet.compat.CompatGregtechPower.computePowerEffectiveParallel(copy)))
        ProductInfo(rate, listOfNotNull(ClientGuiFormat.formatRate(rate, copy.outputs[index]), if (power > 0) tr(if (copy.outputs[index].isFluid) "search.product_power_fluid" else "search.product_power_item", Numbers.formatCompactNumber(power * TICKS_PER_SECOND / rate)) else null).joinToString(" · "), if (power > 0) copy.recipeTier else null)
    }

    fun renderFamilyRow(k: ClientDialog.Kit, family: CoreModelRecipe.Families.Family, note: String, need: Viewer.Need?, x: Int, y: Int, w: Int, lit: Toggle,
        action: Runnable) {
        k.hit(x, y, w, ROW_HEIGHT, action)
        if (lit == ON) {
            k.g.fill(x, y, x + w, y + ROW_HEIGHT, Theme.ROW_HOVER)
            k.g.renderOutline(x, y, w, ROW_HEIGHT, Theme.HOVER_LINE)
        }
        k.g.fill(x, y, x + 2, y + ROW_HEIGHT, Theme.OUTPUT)
        val members = family.members
        val textX = x - 1 + maxOf(58,
            Viewer.activeAdapter.renderRowIcon(k.g, members[((System.currentTimeMillis() / 1000L) % members.size).toInt()].recipe, x - 1, y - 1, null, null) + 4)
        k.text(k.fit(family.title, x + w - 24 - textX), textX, y + 5, Theme.TEXT)
        renderNote(k, note, need, textX, y + 17, x + w - 24 - textX)
        k.text("▶", x + w - 16, y + 12, if (lit == ON) Theme.TEXT else Theme.FAINT)
    }

    fun renderTabs(k: ClientDialog.Kit, l: Layout) {
        val rowX = l.listX
        val rowW = l.listW
        val y = l.tabY
        val ids = listOf(null) + tabs.map { it.categoryId }
        val names = listOf(tr("search.tab_all")) + tabs.map { it.name }
        val counts = listOf(total.toString()) + tabs.map { it.count.toString() }
        val maxTabScroll = maxOf(0, ids.indices.sumOf { font.width(names[it]) + font.width(counts[it]) + 17 } - 3 - rowW)
        tabScroll = minOf(tabScroll, maxTabScroll)
        k.g.enableScissor(rowX, y, rowX + rowW, y + TAB_H)
        var cx = rowX - tabScroll
        for (i in ids.indices) {
            val id = ids[i]
            val cw = font.width(names[i]) + font.width(counts[i]) + 14
            if (cx + cw >= rowX && cx <= rowX + rowW) {
                val on = id == selectedTab
                val hover = k.hit(maxOf(cx, rowX), y, minOf(cx + cw, rowX + rowW) - maxOf(cx, rowX), TAB_H, if (on) null else Runnable {
                    selectedTab = id
                    scroll.toTop()
                    updateSearchResultsSynchronously(searchBox.value)
                })
                k.box(cx, y, cw, TAB_H, if (hover) Theme.ROW_HOVER else Theme.CARD, if (on) Theme.SELECTED
                    else if (hover) Theme.HOVER_LINE else Theme.CARD_LINE)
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
        fun linkContextualWire(parent: ClientGuiScreen, target: OpenWire, node: CoreModelNode) {
            val sourceNode = target.port.node
            val stack = target.port.stack ?: return
            /** From the source's output into the new node. */
            val forward = target.port.side == Side.OUTPUT
            val idx = if (forward) findMatchedInputIndex(node, stack) else findMatchedOutputIndex(node, stack)
            if (idx < 0) return
            val graph = parent.graph
            val fromId = if (forward) sourceNode.id else node.id
            val fromIdx = if (forward) target.port.index else idx
            val toId = if (forward) node.id else sourceNode.id
            val toIdx = if (forward) idx else target.port.index
            graph.addConnection(fromId, fromIdx, toId, toIdx)
            var oldMachineCount: Double? = null
            var newMachineCount: Double? = null
            if (target.shift == ON) {
                oldMachineCount = node.machineCount
                val matched = if (forward) CoreSolverBalance.calculateConsumerMatchCount(graph, sourceNode, target.port.index, node, idx)
                    else CoreSolverBalance.calculateProducerMatchCount(graph, node, idx, sourceNode, target.port.index)
                newMachineCount = matched
                node.machineCount = matched
                ClientGuiWidgets.Notice.show(Component.empty().append(Component.literal("⚡ ").withStyle { it.withColor(Theme.POWER) }).append(Component.translatable("message.gregsheet.shift_connect_matched",
                    node.name, fmt("%.0f", matched))))
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
            }
            else {
                ClientGuiWidgets.Notice.show(Component.empty().append(Component.literal("✔ ").withStyle { it.withColor(Theme.POWER) }).append(label("toast.drag_auto_connected",
                    (if (forward) sourceNode else node).name, (if (forward) node else sourceNode).name)))
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
            }
            parent.recordCommand(CoreHistory.ConnectWire(ConnectionEdge(fromId, fromIdx, toId, toIdx),
                if (target.shift == ON) node.id else null, oldMachineCount, newMachineCount))
            ClientTutorial.onWireConnected()
        }

        fun convertRecipeToNode(recipe: Any?): CoreModelNode? {
            if (recipe is CoreModelNode) { return recipe.copy() }
            return Viewer.activeAdapter.convertToNode(recipe) ?: (recipe as? ViewerJei.Wrapper<*>)?.let { ViewerJei.Converter.convert(it) }
        }

        fun findMatchedInputIndex(node: CoreModelNode, sourceStack: Stack): Int {
            for ((i, inp) in node.inputs.withIndex()) {
                if (inp == sourceStack || inp.matchesOrAlternative(sourceStack) || (inp.isStressUnit && sourceStack.isStressUnit)) {
                    if (inp != sourceStack && !inp.isStressUnit) { inp.selectAlternative(sourceStack.id) }
                    return i
                }
            }
            return -1
        }

        fun findMatchedOutputIndex(node: CoreModelNode, sourceStack: Stack): Int {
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
        /** An option's button with only its picture. */
        const val SLIM_OPTION_W = 20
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
            if (ClientSearch.Cache.cachedRecipeCount > 0 && ClientSearch.Cache.GLOBAL_CACHED == ON) {
                k.textCenter(tr("no_matching_recipes"), centerX, centerY - 4, Theme.MUTED)
                return
            }
            val progress = ClientSearch.Cache.CACHING_PROGRESS
            val phases = ClientSearch.Cache.LoadPhase.entries.size
            k.textCenter(tr("loading_recipes_phase", progress.phase.number(), phases, text(progress.phase.key())) + ".".repeat(((System.currentTimeMillis() / 400L) % 4).toInt()),
                centerX, centerY - 20, Theme.SELECTED)
            val barW = minOf(220, l.listW - 40)
            val barX = centerX - barW / 2
            val barY = centerY - 4
            k.box(barX, barY, barW, 6, Theme.PANEL, Theme.CARD_LINE)
            k.g.fill(barX + 1, barY + 1, barX + (barW * maxOf(0.15f, progress.phase.number().toFloat() / phases)).toInt() - 1, barY + 5, Theme.SELECTED)
            if (!blank(progress.detail)) k.textCenter(progress.detail, centerX, centerY + 8, Theme.MUTED)
            k.textCenter(tr("loading_recipe_phase_hint"), centerX, centerY + 20, Theme.FAINT)
        }

        fun tabArrow(k: ClientDialog.Kit, x: Int, y: Int, glyph: String, action: Runnable) {
            k.g.fill(x - 4, y, x + TAB_ARROW_W + 4, y + TAB_H, Theme.PANEL)
            k.tab(glyph, x, y, TAB_ARROW_W, TAB_H, OFF, action)
        }
    }
}

/**
 * Recipe preview card shown when hovering a search result: EMI's own recipe layout when EMI is present,
 * otherwise a simple card. EMI classes are only touched inside [EmiPreviewRendererImpl], so the game
 * does not crash without EMI.
 */
object ClientSearchPreview {
    /** One ingredient slot of the simple card, with the amount text drawn next to it. */
    data class Slot(val stack: Stack, val x: Int, val y: Int, val text: String, val textX: Int, val textW: Int, val color: Int) {
        fun hovered(mouseX: Int, mouseY: Int) = mouseX >= x && mouseX <= x + 16 && mouseY >= y && mouseY <= y + 16
    }

    fun isEmi(recipe: Any?) = ModCompat.isEmiLoaded() && EmiPreviewRendererImpl.isEmiRecipe(recipe)
    /** The recipe as a board machine, for recipes that are not EMI ones. */
    fun nodeOf(recipe: Any?) = recipe as? CoreModelNode ?: (recipe as? ViewerJei.Wrapper<*>)?.let { ViewerJei.Converter.convert(it) }

    fun title(sr: Searchable, name: String?) = title(sr.categoryName.ifEmpty { sr.categoryId.orEmpty() }, name)
    fun title(catName: String, name: String?) = (if (catName.isEmpty()) "" else "[$catName] ") + name

    fun twoColumns(rn: CoreModelNode) = !(rn.inputs.isEmpty() && rn.outputs.isNotEmpty()) && !(rn.outputs.isEmpty() && rn.inputs.isNotEmpty())
    fun amount(stack: Stack, withChance: Toggle) = fmt(if (stack.isFluid) "%.0f mB" else "%.0f",
        stack.amount) + if (withChance == ON && stack.chance < 0.999) fmt(" (%.0f%%)", stack.chance * 100.0) else ""

    /** A recipe's card beside the search window, kept on the screen. node is the recipe as a board machine; an EMI recipe draws itself. */
    class Card(val recipe: Any, val node: CoreModelNode?, val title: String, val box: Box, val isSupported: Toggle, val screenW: Int, val screenH: Int) {
        val contentX get() = box.x + 8
        val contentY get() = box.y + 22

        /** The recipe slot under the mouse: EMI's ingredient, or our stack. */
        fun ingredientAt(mouseX: Int, mouseY: Int): Any? =
            if (isEmi(recipe)) EmiPreviewRendererImpl.ingredientAt(this, mouseX, mouseY) else slots().firstOrNull { it.hovered(mouseX, mouseY) }?.stack

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            if (isEmi(recipe)) { EmiPreviewRendererImpl.render(this, graphics, mouseX, mouseY) }
            else if (node != null) { renderNode(graphics, node, mouseX, mouseY) }
        }

        /** The box with a title bar (recipe type first if it fits), and the warning for a recipe the planner can't use. */
        fun drawFrame(graphics: GuiGraphics) {
            graphics.fill(box, Theme.PANEL)
            graphics.outline(box, Theme.LINE)
            graphics.fill(box.x + 1, box.y + 1, box.x + box.width - 1, box.y + 18, Theme.BAR)
            val room = box.width - 12
            val typeEnd = title.indexOf("] ")
            val type = if (typeEnd < 0 || font.width(title) > room) "" else title.substring(0, typeEnd + 2)
            graphics.drawString(font, type, box.x + 6, box.y + 5, Theme.MUTED, false)
            graphics.drawString(font, font.plainSubstrByWidth(if (typeEnd < 0) title else title.substring(typeEnd + 2), room), box.x + 6 + font.width(type),
                box.y + 5, Theme.TEXT, false)
            if (isSupported == ON) return
            val warning = Box(box.x + 2, box.y + box.height - 24, box.width - 4, 22)
            graphics.fill(warning, Theme.CARD)
            graphics.outline(warning, Theme.SELECTED)
            graphics.drawString(font, font.plainSubstrByWidth("⚠ " + tr("search.preview.unsupported_title"), room), box.x + 6, warning.y + 3, Theme.SELECTED,
                false)
            graphics.drawString(font, font.plainSubstrByWidth(tr("search.preview.unsupported_desc"), room), box.x + 6, warning.y + 12, Theme.MUTED, false)
        }

        /** One column for only inputs or only outputs, else inputs left and outputs right of the arrow. */
        fun slots(): List<Slot> {
            val ins = node?.inputs ?: return listOf()
            val outs = node.outputs
            if (!twoColumns(node)) {
                val side = if (ins.isEmpty()) Side.OUTPUT else Side.INPUT
                val name = tr(if (side == Side.OUTPUT) "output" else "input")
                return node.slots(side).mapIndexed { i, s ->
                    Slot(s, box.x + 10, contentY + i * 18, amount(s, toggle(side == Side.OUTPUT)) + "  " + name, box.x + 30, box.width - 36, Theme.of(side))
                }
            }
            val outX = box.x + box.width / 2 + 8
            val slots = ArrayList<Slot>()
            for (i in 0 until maxOf(ins.size, outs.size)) {
                val rowY = contentY + i * 18
                if (i < ins.size) slots.add(Slot(ins[i], contentX, rowY, amount(ins[i], OFF), box.x + 26, 60, Theme.TEXT))
                if (i < outs.size) slots.add(Slot(outs[i], outX, rowY, amount(outs[i], ON), outX + 18, box.width - (outX + 18) - 4, Theme.TEXT))
            }
            return slots
        }

        fun renderNode(graphics: GuiGraphics, node: CoreModelNode, mouseX: Int, mouseY: Int) {
            val slots = slots()
            graphics.layer(300f) {
                drawFrame(graphics)
                if (twoColumns(node)) {
                    for (i in 0 until maxOf(1, node.inputs.size, node.outputs.size)) {
                        graphics.drawString(font, "➔", box.x + box.width / 2 - 4, contentY + i * 18 + 5, Theme.FAINT, false)
                    }
                }
                for (slot in slots) {
                    ClientRender.Ingredients.render(graphics, slot.stack, slot.x, slot.y)
                    if (slot.hovered(mouseX, mouseY)) { graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, Theme.alpha(Theme.TEXT, 80)) }
                    graphics.drawString(font, font.plainSubstrByWidth(slot.text, slot.textW), slot.textX, slot.y + 5, slot.color, false)
                }
                // Footer: "20.00 s · 30 EU/t"
                val footerY = box.y + box.height - 16 - (if (isSupported == ON) 0 else 24)
                graphics.fill(box.x, footerY - 2, box.x + box.width, footerY - 1, Theme.LINE)
                val stats = node.adapter.formatEnergyStats(node, CoreStorage.settings.powerDisplayMode)
                val energy = ChatFormatting.stripFormatting(stats).orEmpty()
                val footer = fmt("%.2f s", node.baseDurationTicks / TICKS_PER_SECOND) + (if (energy.isEmpty()) "" else " · $energy")
                graphics.drawString(font, font.plainSubstrByWidth(footer, box.width - 8), box.x + 6, footerY + 2, Theme.MUTED, false)
            }
            slots.lastOrNull { it.hovered(mouseX, mouseY) }?.let { renderIngredientTooltip(graphics, it.stack, mouseX, mouseY, screenW, screenH) }
        }
    }

    /** The card of a search row, beside the search window level with the row. */
    fun beside(sr: Searchable, dialog: Box, rowY: Int, screenW: Int, screenH: Int): Card? {
        val recipe = sr.recipe ?: return null
        val node = if (isEmi(recipe)) null else nodeOf(recipe)
        var contentW = 140
        var contentH = 80
        if (node != null) {
            contentW = if (node.inputs.isEmpty() || node.outputs.isEmpty()) 140 else 190
            contentH = maxOf(1, node.inputs.size, node.outputs.size) * 18 + 4
        }
        else if (isEmi(recipe)) {
            EmiPreviewRendererImpl.getEmiRecipeDimensions(recipe)?.let {
                contentW = it[0]
                contentH = it[1]
            }
        }
        val cardW = maxOf(140, contentW + 16)
        val cardH = contentH + 34 + (if (sr.isSupported == ON) 0 else 24)
        val toTheRight = dialog.x + dialog.width + 6
        val rightSpace = screenW - toTheRight
        val leftSpace = dialog.x - 6
        val cardX = when {
            rightSpace >= cardW -> toTheRight
            leftSpace >= cardW -> leftSpace - cardW
            rightSpace >= leftSpace -> minOf(screenW - cardW - 4, toTheRight)
            else -> maxOf(4, leftSpace - cardW)
        }
        val box = Box(cardX, clamp(screenH - cardH - 4, 4, rowY - 10), cardW, cardH)
        return Card(recipe, node, title(sr, if (node != null) node.name else sr.displayName), box, sr.isSupported, screenW, screenH)
    }

    fun renderIngredientTooltip(graphics: GuiGraphics, stack: Stack, mouseX: Int, mouseY: Int, screenW: Int, screenH: Int) {
        val id = stack.id ?: return
        val mc = Minecraft.getInstance()
        val lines = ArrayList<Component>()
        val amountLabel = tr("amount")
        if (stack.isFluid) {
            val fluid = ForgeRegistries.FLUIDS.getValue(id)
            lines.add(if (fluid != null && fluid !== Fluids.EMPTY) FluidStack(fluid, 1000).displayName else Component.literal(stack.displayName))
            lines.add(muted(fmt("%s %.0f mB", amountLabel, stack.amount)))
        }
        else {
            val item = ForgeRegistries.ITEMS.getValue(id)
            if (item != null && item !== Items.AIR) {
                lines.addAll(ItemStack(item).getTooltipLines(mc.player, if (mc.options.advancedItemTooltips) TooltipFlag.ADVANCED else TooltipFlag.NORMAL))
            }
            else { lines.add(Component.literal(stack.displayName)) }
            if (stack.amount > 0) { lines.add(muted(fmt("%s %.0f", amountLabel, stack.amount))) }
        }
        if (stack.chance < 0.999) { lines.add(muted(if (stack.chance == 0.0) tr("search.kept") else label("chance", fmt("%.1f", stack.chance * 100.0)).string)) }
        if (mc.options.advancedItemTooltips && stack.isFluid) { lines.add(Component.literal(id.toString()).withStyle { it.withColor(Theme.FAINT) }) }
        lines.add(label("tooltip.recipes_uses").withStyle { it.withColor(Theme.FAINT) })
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, lines, mouseX, mouseY, screenW, screenH)
    }

    fun muted(text: String): Component = Component.literal(text).withStyle { it.withColor(Theme.MUTED) }

    /** Only loaded when EMI is present. */
    object EmiPreviewRendererImpl {
        const val MAX_CACHE_SIZE = 40
        val WIDGET_CACHE = object : LinkedHashMap<Any, ViewerEmi.PreviewWidget>(MAX_CACHE_SIZE, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, ViewerEmi.PreviewWidget>?) = size > MAX_CACHE_SIZE
        }
        fun isEmiRecipe(recipe: Any?) = recipe is EmiRecipe
        fun getEmiRecipeDimensions(recipe: Any?): IntArray? = (recipe as? EmiRecipe)?.let { getOrCreateHolder(it).let { h -> intArrayOf(h.width, h.height) } }

        fun getOrCreateHolder(er: EmiRecipe): ViewerEmi.PreviewWidget = WIDGET_CACHE.computeIfAbsent(er) {
            try {
                ViewerEmi.PreviewWidget(er.displayWidth, er.displayHeight).also { er.addWidgets(it) }
            } catch (t: Throwable) { ViewerEmi.PreviewWidget(maxOf(120, er.displayWidth), maxOf(40, er.displayHeight)) }
        }

        fun ingredientAt(c: Card, mouseX: Int, mouseY: Int): Any? = WIDGET_CACHE[c.recipe]?.getHoveredIngredient(c.contentX, c.contentY, mouseX, mouseY)

        fun render(c: Card, graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            val holder = getOrCreateHolder(c.recipe as EmiRecipe)
            graphics.layer(300f) {
                c.drawFrame(graphics)
                holder.render(graphics, c.contentX, c.contentY, mouseX, mouseY)
            }
            holder.renderTooltips(graphics, c.contentX, c.contentY, mouseX, mouseY, c.screenW, c.screenH)
        }
    }
}

/** Every recipe of a machine over the whole board, a row of pictures each: Show All on the machine's row in recipe search. */
class ClientSearchTable(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 0, 0) {
    val searchBox = ClientGuiDock.newField(label("search.placeholder"), 256)
    val scroll = ClientDialog.Scroll()
    lateinit var machine: ClientSearch.Query.Machine
    /** All of them, in the order they are listed, those that differ only in a modifier (Fertilizer, a coolant) together. */
    var recipes = listOf<List<Option>>()
    /** An OptionRow for each that fits the words typed, with the Later line between them. */
    var rows = listOf<Any>()
    /** The most options seen in a row whose buttons are about speed: they get a column of that width. */
    var mostOptions = 1
    var title = ""
    /** What was typed in recipe search: Esc goes back to it. */
    var typed = ""
    /** The most a recipe was seen to take, so that all arrows stand in one column. */
    var columns = 1
    /** The picture under the mouse. */
    var hovered: Stack? = null
    val search get() = parent.dialogManager.searchDialog!!
    init { searchBox.setResponder { narrow() } }

    /** Hearted recipes first, and grinding or melting parts back into their material last, as in recipe search. */
    fun open(machine: ClientSearch.Query.Machine) {
        this.machine = machine
        typed = search.searchBox.value
        search.hide()
        val hearted = ClientSearch.Cache.heartedRecipeIds
        val sorted = machine.recipes.sortedWith(compareByDescending<Searchable> { it.recipeId in hearted }.thenBy { "recycling" in it.categoryId!! }
            .thenBy { it.displayName }.thenBy { it.recipeId.toString() })
        recipes = CoreModelRecipe.Modifiers.rows(sorted, CoreModelRecipe.Modifiers.current(ClientSearch.Cache.GLOBAL_VERSION, ClientSearch.Cache.globalRecipes))
        mostOptions = recipes.filter { it.size > 1 }.take(200).map { search.OptionRow(it) }.filter { it.changesSpeed() }.maxOfOrNull { it.all.size } ?: 1
        columns = recipes.take(200).maxOf { takes(it[0]).size }
        searchBox.value = ""
        searchBox.isFocused = false
        visible = ON
    }

    fun narrow() {
        val query = ClientSearch.parseQuery(searchBox.value)
        val found = recipes.map { options -> search.OptionRow(options, options.filter { ClientSearch.matches(it.recipe, query) }) }
            .filter { it.fitting.isNotEmpty() }
        val (later, now) = found.partition { search.queryEngine.later(it) != null }
        rows = if (later.isEmpty()) now else now + ClientSearch.Query.Later + later
        title = tr("search.table_title", machine.name, found.sumOf { it.fitting.size })
        scroll.toTop()
    }

    /** What goes in, without the modifier, which has a button of its own. */
    fun takes(option: Option) = search.rowInfo(option.recipe).kept + search.plainInputs(option)

    /** stay: the table stays open for the next one, whose card goes under this one's. */
    fun pick(sr: Searchable, stay: Toggle) {
        val cards = search.addRecipeAt(sr, parent.width, parent.height)
        if (stay == OFF || cards.isEmpty()) return close()
        Viewer.announceRecipeAdded(cards[0].name, parent)
        search.targetSpawnCanvasY = cards.maxOf { it.posY + it.displayHeight } + 60
    }

    override fun x() = parent.canvasLeft
    override fun y() = parent.headerBottomY
    override fun closesOnOutsideClick() = true

    override fun keyPressed(key: Key): Boolean {
        val stack = hovered.takeIf { !searchBox.isFocused }
        return when {
            key.isEscape -> {
                close()
                parent.dialogManager.show(search) { it.show(typed) }
                true
            }
            stack != null && key.code == GLFW.GLFW_KEY_R -> Viewer.activeAdapter.displayRecipes(stack)
            stack != null && key.code == GLFW.GLFW_KEY_U -> Viewer.activeAdapter.displayUses(stack)
            else -> super.keyPressed(key)
        }
    }

    override fun mouseScrolled(mouse: Mouse): Boolean {
        kit.scroll(mouse, 3.0)
        return true
    }

    override fun draw(k: ClientDialog.Kit, x: Int, y: Int) {
        w = parent.width - x
        h = parent.height - y
        hovered = null
        k.panel(x, y, w, h)
        k.box(x, y, w, 20, Theme.BAR, Theme.LINE)
        k.g.renderItem(search.machineIcon(machine), x + 5, y + 2)
        val boxW = minOf(260, w / 2)
        k.text(k.fit(title, w - boxW - 62), x + 26, y + 6, Theme.TEXT)
        k.input(searchBox, x + w - 24 - boxW, y + 2, boxW, 16)
        k.closeBox(x + w - 18, y + 3, ::close)
        val laterAt = rows.indexOf(ClientSearch.Query.Later)
        k.list(scroll, rows, x + 6, y + 25, w - 12, h - 43, ROW_H) { row, i, rx, ry, rw ->
            if (row is ClientSearchDialog.OptionRow) {
                val lit = renderRow(k, row, rx, ry, rw)
                if (laterAt in 0 until i && !lit) { k.g.layer(250f) { k.g.fill(rx, ry, rx + rw, ry + ROW_H, Theme.alpha(Theme.SLOT, 0x78)) } }
            }
            else { k.g.fill(k.text(tr("search.later"), rx + 8, ry + 7, Theme.MUTED) + 8, ry + 11, rx + rw - 8, ry + 12, Theme.CARD_LINE) }
        }
        if (rows.isEmpty()) { k.textCenter(tr("no_matching_recipes"), x + w / 2, y + h / 2, Theme.MUTED) }
        hint(k, tr("search.table_hint"))
        hovered?.let { ClientSearchPreview.renderIngredientTooltip(k.g, it, k.mouseX, k.mouseY, parent.width, parent.height) }
    }

    /**
     * What goes in, what comes out, a button for each modifier (after what goes in when they are ingredients), and at the right time, power and tier. With
     * the mouse on a button the row shows what that option takes and gives, and a click adds it. Returns whether the mouse is on the row.
     */
    fun renderRow(k: ClientDialog.Kit, row: ClientSearchDialog.OptionRow, x: Int, y: Int, w: Int): Boolean {
        val tierX = x + w - ClientGui.TierLabel.WIDTH - 6
        val space = tierX - 8 - STATS_W - x - 6
        /** How many slots the buttons take among the ingredients: one more than there are, since a button is a little wider than a picture. */
        val among = if (row.options.size == 1 || row.changesSpeed()) 0 else row.options.size + 1
        if (among == 0) { mostOptions = maxOf(mostOptions, row.options.size) }
        val columnW = if (mostOptions * OPTION_W <= space / 2) OPTION_W else ClientSearchDialog.SLIM_OPTION_W
        val room = if (mostOptions == 1) space else space - mostOptions * columnW
        val cells = (room - 18) / SLOT
        val taken = takes(row.first).size
        columns = maxOf(columns, taken + among)
        val left = minOf(columns, cells * 2 / 3)
        val optionW = if (among == 0) columnW else ClientSearchDialog.SLIM_OPTION_W
        val optionX = x + 6 + if (among == 0) room else minOf(taken, left - among) * SLOT
        row.point(k, optionX, y, optionW, ROW_H, toggle(k.hover(x, y, w, ROW_H)))
        val lit = k.row(x, y, w, ROW_H, OFF) { pick(row.shown.recipe, toggle(Screen.hasShiftDown())) }
        val info = search.rowInfo(row.shown.recipe)
        if (info.tier != null) { ClientGui.TierLabel.draw(k.g, info.tier, tierX, y + 6) }
        k.textRight(info.text, tierX - 8, y + 7, Theme.MUTED)
        if (row.options.size > 1) { search.renderOptions(k, row, optionX, y + 1, optionW, ROW_H - 2)?.let { hovered = it } }
        if (info.node == null) { k.text(k.fit(row.shown.recipe.displayName, room), x + 6, y + 7, Theme.TEXT) }
        else {
            renderSlots(k, takes(row.shown), info.node.circuitNumber, x + 6, y + 3, left - among)
            k.text("➔", x + 9 + left * SLOT, y + 7, Theme.FAINT)
            renderSlots(k, info.node.outputs, -1, x + 24 + left * SLOT, y + 3, cells - left)
        }
        return lit
    }

    /** As many pictures as fit, then "+3", with the names of those in its tooltip. circuit: the number on a programmed circuit among them. */
    fun renderSlots(k: ClientDialog.Kit, stacks: List<Stack>, circuit: Int, x: Int, y: Int, room: Int) {
        val shown = if (stacks.size > room) room - 1 else stacks.size
        for ((i, stack) in stacks.take(shown).withIndex()) {
            if (circuit >= 0 && RecipeConversion.isProgrammedCircuit(stack.id)) {
                ClientRender.Ingredients.renderItemStack(k.g, ClientRender.Ingredients.getProgrammedCircuitStack(circuit), x + i * SLOT, y)
            }
            else { Viewer.drawStack(k.g, stack, x + i * SLOT, y) }
            if (k.hover(x + i * SLOT, y, 16, 16)) { hovered = stack }
        }
        if (shown == stacks.size) return
        k.text("+${stacks.size - shown}", x + shown * SLOT + 2, y + 4, Theme.MUTED)
        if (k.hover(x + shown * SLOT, y, 16, 16)) { k.tooltip = stacks.drop(shown).map { ClientDialog.line(it.slotName, Theme.TEXT) } }
    }

    companion object {
        const val ROW_H = 22
        /** A picture and the gap to the next. */
        const val SLOT = 18
        /** A modifier's button: its picture and "102.4 s". */
        const val OPTION_W = 64
        /** Room for "102.4 s · 1.92k EU/t". */
        const val STATS_W = 124
    }
}
