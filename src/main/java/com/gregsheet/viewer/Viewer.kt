package com.gregsheet.viewer
import com.gregsheet.GregsheetMod
import com.gregsheet.client.*
import com.gregsheet.client.ClientGui.Safety.playSound
import com.gregsheet.compat.*
import com.gregsheet.core.*
import kotlin.math.min
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.components.EditBox
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.Item


/**
 * Picks EMI, then JEI, then vanilla. EMI and JEI adapters load by name, so a missing mod is never touched. Also the parts of turning a recipe into a card that
 * EMI and JEI share.
 */
object Viewer {
    val FALLBACK_ADAPTER: Adapter = Vanilla()

    val adapters: List<Adapter> by lazy {
        listOfNotNull(if (ModCompat.isEmiLoaded()) load("com.gregsheet.viewer.ViewerEmiAdapter") else null,
            if (ModCompat.isJeiLoaded()) load("com.gregsheet.viewer.ViewerJeiAdapter") else null, FALLBACK_ADAPTER)
    }

    fun load(className: String) = try { Class.forName(className).getConstructor().newInstance() as Adapter } catch (t: Throwable) {
        GregsheetMod.LOGGER.warn("[Gregsheet] Failed to instantiate {}: {}", className, t.message)
        null
    }

    val activeAdapter get() = adapters.firstOrNull { it.isAvailable } ?: FALLBACK_ADAPTER
    fun isAnySearchFocused() = adapters.any { attempt { it.isAvailable && it.isSearchFieldFocused } ?: false }

    /** Puts a recipe on the page as one undo step (a multi-step recipe is several cards). Returns the new machines. */
    fun placeRecipe(recipe: Any?, x: Double, y: Double): List<CoreModelNode> {
        val page = CoreStorage.pageManager.activePage
        val nodes = (if (ModCompat.isEmiLoaded()) ViewerEmi.StepDetector.tryDetectAndBuild(recipe, x, y)?.onEach { it.pickCommonChoices() } else null)
            ?: listOf(ClientSearchDialog.Spawner.convertRecipeToNode(recipe)?.apply { posX = x; posY = y } ?: return listOf())
        for (n in nodes) {
            ClientGuiActions.Provisioning.provision(n, page)
            page.graph.addNode(n)
            ClientTutorial.onNodeAdded(n)
            ClientWebIcons.Prewarmer.enqueue(n)
        }
        page.historyManager.record(CoreHistory.AddNodes(nodes, listOf(), "Add ${nodes[0].name}"))
        return nodes
    }

    /** "Recipe added" notice and sound; refreshes the board if it is open. */
    fun announceRecipeAdded(name: String?, screen: ClientGuiScreen? = Minecraft.getInstance().screen as? ClientGuiScreen) {
        notice("message.gregsheet.recipe_added", name)
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
        if (screen != null) { screen.rebuildWidgets() }
    }

    /** Search row icon for a recipe already turned into a board node: inputs (its machine when it needs none), arrow, outputs. room: see [renderRowIcon]. */
    fun renderNodeRowIcon(graphics: GuiGraphics, rn: CoreModelNode, listX: Int, rowY: Int, matchedId: ResourceLocation?, matchedName: String?,
        inputs: List<Stack> = rn.inputs, room: Int = 0) = renderRowIcon(graphics, listX, rowY, inputs.ifEmpty { listOf(Stack.item(rn.machineIcon, null, 1.0)) },
        if (rn.isGenerator) PowerFlow.GENERATOR else PowerFlow.CONSUMER, rn.outputs,
        { s -> (matchedId != null && matchedId == s.id) || (matchedName != null && matchedName.equals(s.displayName, ignoreCase = true)) },
        { s, x -> drawStack(graphics, s, x, rowY + 8) }, room)

    /** A recipe's item or fluid with its amount, and its formula above that. */
    fun drawStack(graphics: GuiGraphics, stack: Stack, x: Int, y: Int) {
        val counted = stack.isFluid || stack.amount > 1
        ClientRender.Ingredients.render(graphics, stack, x, y, if (counted) 10.5f else 16f)
        if (counted) { drawAmount(graphics, stack.amount, stack.type, x, y) }
    }

    /** The amount small in an icon's bottom right corner ("24B", "144mB"), shrunk to stay inside the icon. */
    fun drawAmount(graphics: GuiGraphics, amount: Double, type: StackType, x: Int, y: Int) {
        val label = ClientGuiFormat.formatRecipeBatchAmount(amount, type).replace(" ", "")
        graphics.at(x + 16, y + 16, min(0.75f, 16f / font.width(label)), 200f) {
            graphics.drawString(font, label, -font.width(label), -8, 0xFFFFFFFF.toInt(), true)
        }
    }

    /**
     * Draws a search row icon and returns its width. Up to four inputs and three outputs are shown (two outputs for generators, which get a ⚡), the matched
     * output first, with a "+n" badge for the rest. room: what is left free before the arrow, for the buttons of a row whose options are ingredients.
     */
    fun <T> renderRowIcon(graphics: GuiGraphics, listX: Int, rowY: Int, inputs: List<T>, powerFlow: PowerFlow, outputs: List<T>?, matched: (T) -> Boolean,
        draw: (T, Int) -> Unit, room: Int = 0): Int {
        var x = listX + 6
        fun side(stacks: List<T>, shown: Int) {
            stacks.take(shown).forEachIndexed { i, s -> if (s != null) draw(s, x + 18 * i) }
            if (stacks.size > shown) { graphics.drawString(font, "+${stacks.size - shown}", x + 18 * shown, rowY + 12, ClientGui.Theme.MUTED, false) }
            x += sideWidth(stacks.size, shown)
        }
        side(inputs, 4)
        x += room
        graphics.drawString(font, "➔", x + 2, rowY + 12, ClientGui.Theme.FAINT, false)
        x += 14
        if (powerFlow == PowerFlow.GENERATOR) {
            graphics.drawString(font, "⚡", x + 2, rowY + 12, 0xFFFFD700.toInt(), false)
            x += 16
        }
        if (outputs.isNullOrEmpty()) return x - listX
        val sorted = ArrayList(outputs)
        val first = sorted.indexOfFirst { it != null && matched(it) }
        if (first >= 0) sorted.add(0, sorted.removeAt(first))
        side(sorted, if (powerFlow == PowerFlow.GENERATOR) 2 else 3)
        return x - listX
    }

    /** How wide a search row's inputs or outputs are: the pictures shown and the "+n" for the rest. */
    fun sideWidth(count: Int, shown: Int = 4) = 18 * count.coerceIn(1, shown) + if (count > shown) font.width("+${count - shown}") + 2 else 0

    fun usePreferredMultiblockIcon(node: CoreModelNode) {
        node.adapter.getPreferredMultiblockWorkstation(node, node.availableWorkstations)?.let { node.machineIcon = it }
    }

    /** Recipe properties every viewer reads: mod-specific values, whether the category is supported, and temperature. */
    fun applyRecipeProperties(node: CoreModelNode, backing: Any?, catId: ResourceLocation?, details: CoreModelRecipe.Details) {
        CoreModelProps.Extractors.extractAll(backing, CompatGregtechRecipes.Details.extractRecipeDataTag(backing), catId, node.properties)
        if (!CoreMods.isCategorySupported(catId)) node.properties.set(CoreModelProps.IS_GENERIC_UNSUPPORTED, true)
        if (details.backingRecipeTemp > 0) node.recipeTemperature = details.backingRecipeTemp
    }

    /** Installs the heating coil and fusion reflector the recipe needs. */
    fun installCoilAndReflector(node: CoreModelNode) {
        val reqTemp = node.properties.get(CompatGregtech.Properties.EBF_TEMPERATURE).takeIf { it > 0 } ?: node.recipeTemperature
        if (reqTemp > 0) CompatGregtechHardware.Coils.installCoil(node, CompatGregtechHardware.Coils.getCoilForTemperature(reqTemp))
        val reqReflector = node.properties.get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER)
        if (reqReflector > 0) CompatGregtechHardware.Reflectors.installReflector(node, reqReflector)
    }

    /** The saved preset, the tier the machine runs at, the recipe as first made (for later resets), its choices and the fuel a combustion generator needs. */
    fun finishNode(node: CoreModelNode) {
        Presets.applyPresetIfPresent(node)
        node.targetTier = node.adapter.sanitizeTargetTier(node, node.targetTier ?: node.recipeTier)
        val pureInputs = node.adapter.sanitizeLegacyCoreInputs(node, node.inputs)
        node.setBaseSpec(CoreModelRecipe.Spec(node.id, node.recipeCategoryId, node.baseDurationTicks, node.baseEUt, pureInputs, node.outputs))
        node.pickCommonChoices()
        node.mergeDoubleOutputs()
        CompatGregtechCombustion.ensureCombustionInputs(node)
    }

    /** Gives the stack the unused chance for its slot index, else the first unused chance with the same id. */
    fun applySlotChance(stack: Stack, index: Int, chances: List<Stack?>, used: BooleanArray) {
        val id = stack.id ?: return
        val match = if (index < chances.size && !used[index] && id == chances[index]?.id) index
            else chances.indices.firstOrNull { !used[it] && id == chances[it]?.id } ?: return
        chances[match]?.let {
            stack.chance = it.chance
            stack.tierChanceBoost = it.tierChanceBoost
        }
        used[match] = true
    }

    /** Recipe count and a hash of the recipe (or category) ids, to tell when the recipes changed. */
    fun fingerprint(viewerId: String, count: Int, ids: Iterable<Any?>) =
        CoreModelRecipe.Fingerprint(viewerId, count, ids.fold(1125899906842597L) { hash, id -> if (id == null) hash else hash * 31L + id.hashCode() })

    /** " namespace:path path", lower case, for search text. */
    fun idText(id: ResourceLocation) = " " + lower(id.toString()) + " " + lower(id.path)

    /** One side (inputs or outputs) of a search index entry: its search text, ids and names. */
    class IndexSide {
        val text = StringBuilder()
        val ids = ArrayList<ResourceLocation>()
        val names = ArrayList<String>()

        /** A recipe viewer's stack: its search text and name are made once per id and cached. */
        fun add(id: ResourceLocation, cache: MutableMap<ResourceLocation, Pair<String, String>>, name: () -> String) {
            ids.add(id)
            val (n, searchText) = cache.computeIfAbsent(id) {
                name().let { n ->
                    n to idText(id) + (if (Compat.Categories.isKineticUnitOrGear(id)) " su stress units kinetic 스트레스" else "") + (if (n.isEmpty()) "" else " " + lower(n))
                }
            }
            text.append(searchText)
            if (n.isNotEmpty()) names.add(n)
        }

        /** A board stack added by a mod adapter. */
        fun addBoard(stack: Stack) {
            val id = stack.id ?: return
            ids.add(id)
            names.add(stack.displayName)
            text.append(' ').append(lower(stack.displayName)).append(idText(id))
        }

        /** Create recipes run on stress units. */
        fun addStressUnits() {
            text.append(" create:stress_units stress_units stress units su kinetic 스트레스")
            names.add("stress units")
            names.add("Stress Units")
            ids.add(id("create:stress_units")!!)
        }
    }

    /** The search index entry for a recipe from its two sides and its machines' search text. */
    fun searchable(recipe: Any, recipeId: ResourceLocation?, displayName: String, modId: String, categoryId: String, categoryName: String, inputs: IndexSide, outputs: IndexSide, wsText: String, catResId: ResourceLocation?) = Searchable(recipe,
        recipeId, displayName, modId, categoryId, categoryName, inputs.text.toString().trim(), outputs.text.toString().trim(),
        inputs.ids.takeIf { it.isNotEmpty() }?.toTypedArray(), outputs.ids.takeIf { it.isNotEmpty() }?.toTypedArray(),
        inputs.names.takeIf { it.isNotEmpty() }?.toTypedArray(), outputs.names.takeIf { it.isNotEmpty() }?.toTypedArray(),
        toggle(CoreMods.isCategorySupported(catResId)), wsText.trim())

    /** The earliest tier a recipe can be run at, and why not before: the input that is first made then, or its own power (null). */
    class Need(val tier: Voltage, val input: ResourceLocation?)

    /** What the board needs from a recipe viewer (EMI, JEI, or the vanilla fallback). */
    interface Adapter {
        val viewerId: String
        val isAvailable: Boolean
        val isRecipeBakingComplete: Boolean
        fun runWhenReady(callback: Runnable?)
        fun computeFingerprint(): CoreModelRecipe.Fingerprint = CoreModelRecipe.Fingerprint.EMPTY
        fun collectSearchableRecipes(): List<Searchable>
        fun convertToNode(viewerRecipe: Any?): CoreModelNode?
        /** What a recipe needs in the machine without using it up (chance 0), which its card does not list: a Greenhouse's sapling, a mold, a circuit. */
        fun kept(viewerRecipe: Any?): List<Stack> = listOf()
        fun displayRecipes(ingredient: Stack): Boolean
        fun displayUses(ingredient: Stack): Boolean
        val favoriteRecipeIds: Set<ResourceLocation>
        fun isFavorite(viewerRecipe: Any?): Boolean
        fun toggleFavorite(viewerRecipe: Any?)
        /** The recipes the player gave EMI's heart ("Set as default recipe"). */
        val heartedRecipeIds: Set<ResourceLocation> get() = emptySet()

        /** Clicking an ingredient in the search preview: put its name in the search box. */
        fun handleHoveredIngredientClick(hoveredIngredient: Any?, searchBox: EditBox?): Boolean {
            val name = (hoveredIngredient as? Stack)?.displayName
            if (searchBox == null || blank(name)) return false
            searchBox.value = ClientSearch.stripFormatting(name).trim()
            searchBox.isFocused = true
            return true
        }

        fun handleHoveredIngredientLookup(hoveredIngredient: Any?, isRecipes: Toggle): Boolean
        fun renderRowIcon(graphics: GuiGraphics, viewerRecipe: Any?, listX: Int, rowY: Int, matchedOutputId: ResourceLocation?, matchedOutputName: String?): Int
        val isBoMGoalRegistrationSupported: Boolean
        fun registerBoMGoal(summary: CoreCatalogParts.Summary?)
        /** Marks the machines still to build for pinned tasks in the item list, with how many are left. */
        fun showPinned(left: Map<Item, Int>) {}
        val isSearchFieldFocused: Boolean get() = false
        /** The earliest voltage tier this item or fluid can be made at, or null when unknown. */
        fun earliestTier(id: ResourceLocation?): Voltage? = null
        /** What a recipe has to wait for before it can be run, or null when unknown. */
        fun need(recipeId: ResourceLocation?): Need? = null
        /** The level it takes to build this multiblock, by the circuits and parts in its controller's recipe, or null when unknown. */
        fun buildTier(id: ResourceLocation): Voltage? = null
    }

    class Vanilla : Adapter {
        override val viewerId = "vanilla"
        override val isAvailable get() = true
        override val isRecipeBakingComplete get() = Minecraft.getInstance()?.level != null
        override fun runWhenReady(callback: Runnable?) { callback?.run() }

        override fun computeFingerprint(): CoreModelRecipe.Fingerprint {
            val recipes = Minecraft.getInstance()?.level?.recipeManager?.recipes ?: return CoreModelRecipe.Fingerprint.EMPTY
            return fingerprint(viewerId, recipes.size, recipes.map { it?.id })
        }

        override fun collectSearchableRecipes(): List<Searchable> = emptyList()
        override fun convertToNode(viewerRecipe: Any?) = (viewerRecipe as? CoreModelNode)?.copy()?.also { Presets.applyPresetIfPresent(it) }
        override fun displayRecipes(ingredient: Stack) = false
        override fun displayUses(ingredient: Stack) = false
        override val favoriteRecipeIds: Set<ResourceLocation> get() = emptySet()
        override fun isFavorite(viewerRecipe: Any?) = false
        override fun toggleFavorite(viewerRecipe: Any?) {}
        override fun handleHoveredIngredientLookup(hoveredIngredient: Any?, isRecipes: Toggle) = false
        override fun renderRowIcon(graphics: GuiGraphics, viewerRecipe: Any?, listX: Int, rowY: Int, matchedOutputId: ResourceLocation?,
            matchedOutputName: String?) =
            if (viewerRecipe is CoreModelNode) renderNodeRowIcon(graphics, viewerRecipe, listX, rowY, matchedOutputId, matchedOutputName)
            else 58
        override val isBoMGoalRegistrationSupported get() = false
        override fun registerBoMGoal(summary: CoreCatalogParts.Summary?) {}
    }
}
