package com.gregsheet.viewer
import com.gregsheet.GregsheetMod
import com.gregsheet.client.*
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.ClientSearch.ParsedQuery
import com.gregsheet.compat.*
import com.gregsheet.core.*
import dev.emi.emi.api.*
import dev.emi.emi.api.recipe.*
import dev.emi.emi.api.recipe.EmiRecipe
import dev.emi.emi.api.recipe.handler.*
import dev.emi.emi.api.recipe.handler.EmiRecipeHandler
import dev.emi.emi.api.stack.*
import dev.emi.emi.api.widget.*
import dev.emi.emi.bom.BoM
import dev.emi.emi.config.*
import dev.emi.emi.runtime.EmiReloadManager
import dev.emi.emi.screen.*
import java.util.ArrayDeque
import java.util.Collections
import java.util.concurrent.*
import java.util.concurrent.atomic.*
import kotlin.jvm.optionals.getOrNull
import kotlin.math.abs
import kotlin.math.max
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.*
import net.minecraft.world.item.crafting.*
import net.minecraft.world.level.material.*
import net.minecraftforge.client.event.ScreenEvent
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.eventbus.api.*
import net.minecraftforge.registries.ForgeRegistries


/** EMI plugin entry, plus the EMI-only helpers. Only loaded when EMI is present. */
@EmiEntrypoint
class ViewerEmi : EmiPlugin {
    override fun register(registry: EmiRegistry) {
        registry.addDragDropHandler(ClientGuiScreen::class.java, DragDrop())
        if (ViewerEmiMenu.Types.BOARD_MENU.isPresent) { attempt { registry.addRecipeHandler(ViewerEmiMenu.Types.BOARD_MENU.get(), RecipeHandler()) } }
        CoreCatalogAddon.Catalog.markDirty()
        ClientSearch.Cache.clearGlobalCache()
        if (ModCompat.isGTLoaded()) { ViewerEmiOres.register(registry) }
    }

    /** Dropping a Create kinetic source from EMI onto the board adds it as a generator. */
    class DragDrop : EmiDragDropHandler<ClientGuiScreen> {
        override fun dropStack(screen: ClientGuiScreen?, ingredient: EmiIngredient?, x: Int, y: Int): Boolean {
            if (ingredient == null || ingredient.emiStacks.isEmpty() || screen == null) return false
            val itemStack = ingredient.emiStacks[0].itemStack
            if (blank(itemStack)) return false
            val node = CompatCreate.createKineticGeneratorNode(itemStack) ?: return false
            node.posX = screen.toCanvasX(x.toDouble())
            node.posY = screen.toCanvasY(y.toDouble())
            CoreStorage.pageManager.activeGraph.addNode(node)
            Viewer.announceRecipeAdded(node.name, screen)
            return true
        }
    }

    /** EMI's [+] button on recipes opened from the board adds the recipe (or the multi-step cluster it starts) to the active page. */
    class RecipeHandler : EmiRecipeHandler<ViewerEmiMenu> {
        override fun getInventory(screen: AbstractContainerScreen<ViewerEmiMenu>?) = EmiPlayerInventory(listOf())
        override fun supportsRecipe(recipe: EmiRecipe?) = recipe != null
        override fun alwaysDisplaySupport(recipe: EmiRecipe?) = true
        override fun canCraft(recipe: EmiRecipe?, context: EmiCraftContext<ViewerEmiMenu>?) = true

        override fun craft(recipe: EmiRecipe?, context: EmiCraftContext<ViewerEmiMenu>?): Boolean {
            if (recipe == null) return true
            val pos = ClientGuiScreen.nextNodeCenterPosition
            if (Viewer.placeRecipe(recipe, pos[0], pos[1]).isNotEmpty()) Viewer.announceRecipeAdded((recipe.id?.path ?: "Recipe").substringAfterLast('/'))
            return true
        }

        override fun getTooltip(recipe: EmiRecipe?, context: EmiCraftContext<ViewerEmiMenu>?): List<ClientTooltipComponent> =
            listOf(ClientTooltipComponent.create(label("emi.add_button").visualOrderText))
    }

    /** Frames the machines still to build for pinned tasks where they are in EMI's item list, with how many are left. */
    object Pins {
        var left = mapOf<Item, Int>()

        /** Signs up here, not at mod start, so that a live push can bring it: the first time the pinned list is worked out. */
        init { MinecraftForge.EVENT_BUS.register(this) }

        /** Ahead of EMI's own listener, which draws its tooltips. */
        @SubscribeEvent(priority = EventPriority.HIGH)
        fun render(event: ScreenEvent.Render.Post) {
            if (left.isEmpty() || EmiScreenBase.of(event.screen).isEmpty) return
            for (panel in SidebarSide.values().mapNotNull { EmiScreenManager.getPanelFor(it) }) {
                if (!panel.isVisible) continue
                for (space in panel.getSpaces()) {
                    if (space.type != SidebarType.INDEX && space.type != SidebarType.CRAFTABLES) continue
                    space.getPage(if (space === panel.space) panel.page else 0).forEachIndexed { i, entry ->
                        left[entry.emiStacks.firstOrNull()?.key]?.let { frame(event.guiGraphics, space.getRawX(i), space.getRawY(i), "$it") }
                    }
                }
            }
        }

        /** In front of the items and behind the tooltips. */
        fun frame(graphics: GuiGraphics, x: Int, y: Int, count: String) = graphics.layer(250f) {
            graphics.fill(x, y, x + 18, y + 18, Theme.alpha(Theme.SELECTED, 0x40))
            graphics.renderOutline(x, y, 18, 18, Theme.SELECTED)
            graphics.drawString(font, count, x + 18 - font.width(count), y + 10, Theme.TEXT)
        }
    }

    /** Indexes only after EMI baked its recipes, polling on a background thread. */
    object Lifecycle {
        val PENDING_ACTIONS: MutableList<Runnable> = CopyOnWriteArrayList()
        val WATCHER_RUNNING = AtomicBoolean(false)
        val SCHEDULER: ScheduledExecutorService by lazy {
            Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "Gregsheet-EmiWatcher").apply { isDaemon = true } }
        }
        var CURRENT_POLL_TASK: ScheduledFuture<*>? = null
        fun isEmiRecipeBakingComplete() = attempt { EmiReloadManager.isLoaded() && !blank(EmiApi.getRecipeManager()?.recipes) } ?: false

        /** Runs the action on a background thread now if EMI is ready, else once it is (the same action is queued once). */
        fun runWhenEmiReady(action: Runnable?) {
            if (action == null) return
            if (isEmiRecipeBakingComplete()) {
                CompletableFuture.runAsync(action, Util.backgroundExecutor())
                return
            }
            if (!PENDING_ACTIONS.contains(action)) PENDING_ACTIONS.add(action)
            ensureWatcherRunning()
        }

        @Synchronized fun reset() {
            CURRENT_POLL_TASK?.cancel(true)
            CURRENT_POLL_TASK = null
            WATCHER_RUNNING.set(false)
            PENDING_ACTIONS.clear()
        }

        /** Polls every 250 ms for up to 60 s; gives up after 5 s outside a world. */
        fun ensureWatcherRunning() {
            if (!WATCHER_RUNNING.compareAndSet(false, true)) return
            val attempts = AtomicInteger(0)
            CURRENT_POLL_TASK = SCHEDULER.scheduleAtFixedRate({
                try {
                    when {
                        Minecraft.getInstance().level == null && attempts.incrementAndGet() > 20 -> reset()
                        isEmiRecipeBakingComplete() -> {
                            GregsheetMod.LOGGER.info("[Gregsheet] [Lifecycle] EMI recipe baking verified complete. Dispatching deferred indexing actions ({} tasks)...",
                                PENDING_ACTIONS.size)
                            val actions = ArrayList(PENDING_ACTIONS)
                            reset()
                            for (act in actions) {
                                CompletableFuture.runAsync({ try { act.run() } catch (t: Throwable) { GregsheetMod.LOGGER.error("[Gregsheet] [Lifecycle] Error executing post-EMI action: ", t) } },
                                    Util.backgroundExecutor())
                            }
                        }
                        attempts.incrementAndGet() >= 240 -> {
                            GregsheetMod.LOGGER.warn("[Gregsheet] [Lifecycle] EMI recipe baking wait timed out (60s). Discarding {} pending actions.",
                                PENDING_ACTIONS.size)
                            reset()
                        }
                        else -> {}
                    }
                } catch (t: Throwable) { reset() }
            }, 100, 250, TimeUnit.MILLISECONDS)
        }
    }

    /** EMI's default recipes (the ones set in its recipe tree) for the search list. */
    object Search {
        fun resolveContextualDefaultRecipeId(sourceStack: Stack): ResourceLocation? {
            try {
                val id = sourceStack.id ?: return null
                return BoM.getRecipe(if (sourceStack.isFluid) EmiStack.of(fluid(id) ?: return null) else EmiStack.of(item(id) ?: return null))?.id
            } catch (ignored: Throwable) { return null }
        }

        /** Default for an output matching any positive term of the query. */
        fun isDefaultRecipe(recipeObj: Any?, hasContext: Toggle, finalContextualDefaultId: ResourceLocation?, hasQuery: Toggle,
            parsedQuery: ParsedQuery?) = isDefault(recipeObj, hasContext, finalContextualDefaultId) { out ->
            hasQuery == OFF || parsedQuery == null || parsedQuery.orGroups.any { group ->
                group.terms.any { it.negated == OFF && matches(out, it.text) }
            }
        }

        /** Default for an output matching the search box text. */
        fun isDefaultRecipe(recipeObj: Any?, hasContext: Toggle, finalContextualDefaultId: ResourceLocation?, hasQuery: Toggle,
            searchBoxValue: String?): Boolean {
            val q = searchBoxValue?.let { lower(it.trim()) } ?: ""
            return isDefault(recipeObj, hasContext, finalContextualDefaultId) { q.isEmpty() || matches(it, q) }
        }

        fun isDefault(recipeObj: Any?, hasContext: Toggle, contextualDefaultId: ResourceLocation?, queryMatch: (EmiStack) -> Boolean): Boolean {
            if (recipeObj !is EmiRecipe) return false
            if (hasContext == ON && contextualDefaultId != null) return recipeObj.id == contextualDefaultId
            return attempt {
                recipeObj.outputs.any { out ->
                    val def = BoM.getRecipe(out)
                    ((def != null && (def == recipeObj || (def.id != null && def.id == recipeObj.id))) || BoM.isDefaultRecipe(out, recipeObj))
                        && queryMatch(out)
                }
            } ?: false
        }

        /** Name or ID contains the (lower-case) text. */
        fun matches(out: EmiStack, text: String) =
            (out.name?.let { lower(it.string) } ?: "").contains(text) || (out.id?.let { lower(it.toString()) } ?: "").contains(text)
    }

    /** Chemical formulas on EMI's own pictures (Formulas Outside the Board in Settings), as On the Picture writes them on the board. The mixins call it. */
    object Formulas {
        class Spot(val graphics: GuiGraphics, val shown: EmiIngredient, val x: Int, val y: Int)
        val waiting = ArrayList<Spot>()

        /** A side list draws all its pictures at once at the end, so its formulas wait for that. */
        fun later(graphics: GuiGraphics, shown: EmiIngredient, x: Int, y: Int) { waiting.add(Spot(graphics, shown, x, y)) }
        fun drawWaiting() {
            if (waiting.isEmpty()) return
            waiting[0].graphics.drawManaged {
                for (s in waiting) {
                    // Over the machine that EMI drew with all the others, and under its amount.
                    val picture = s.shown.emiStacks.singleOrNull()?.let { ClientItemMarks.picture(it.itemStack) }
                    if (picture != null) { s.graphics.layer(185f) { s.graphics.picture(picture, s.x, s.y, 16, 16) } }
                    write(s.graphics, s.shown, s.x, s.y, 16f)
                }
            }
            waiting.clear()
        }

        /**
         * On a recipe's slot, over the amount in its bottom corner. GregTech writes a chance ("14%") there, so beside one it stands in the bottom corner, or
         * nowhere when the amount has that.
         */
        fun onSlot(graphics: GuiGraphics, slot: SlotWidget) {
            val b = slot.bounds
            if (b.width() !in 18..26 || b.height() !in 18..26) return
            val chance = slot.stack.chance != 1f
            if (chance && slot.stack.amount > 1) return
            write(graphics, slot.stack, b.x() + (b.width() - 16) / 2, b.y() + (b.height() - 16) / 2, if (chance) 16f else 10.5f)
        }

        /** Not where several things take turns in one picture, but for circuits: any LV one is still LV. */
        fun write(graphics: GuiGraphics, shown: EmiIngredient, x: Int, y: Int, high: Float, z: Float = 300f) {
            if (shown is TagEmiIngredient && CoreStorage.itemLabels == ON && shown.emiStacks.size > 1) {
                Voltage.fromName(shown.key.location.path.substringAfter("circuits/", ""))?.let { ClientItemMarks.drawTier(graphics, it, x, y, z) }
            }
            val one = shown.emiStacks.singleOrNull()?.takeIf { !it.isEmpty } ?: return
            ClientFormulas.onScreen(graphics, if (one.key is Fluid) StackType.FLUID else StackType.ITEM, one.id, x, y, z, high)
        }
    }

    object Stacks {
        val ITEM_EMI_CACHE: MutableMap<ResourceLocation, EmiStack> = ConcurrentHashMap()
        val FLUID_EMI_CACHE: MutableMap<ResourceLocation, EmiStack> = ConcurrentHashMap()

        /** The choice a slot is shown with, the same one a card starts on: Oak Log for any log, where EMI shows the tag's first, Dark Oak Log. */
        fun common(slot: EmiIngredient): EmiStack {
            val all = slot.emiStacks
            if (all.size < 2 || all[0].key is Fluid) return all.firstOrNull() ?: EmiStack.EMPTY
            return all.minWith { a, b -> CoreModelRecipe.Stack.ByCommon.compare(a.id, b.id) }
        }

        /** EMI stack for a board stack; Create stress units show as a cogwheel. */
        fun toEmiStack(ingredient: Stack): EmiStack {
            val stackId = ingredient.id ?: return EmiStack.EMPTY
            if (ingredient.isFluid) {
                FLUID_EMI_CACHE[stackId]?.let { return it }
                // GregTech fluids may live under another namespace in some packs.
                val found = sequenceOf(stackId, id("gtceu:" + stackId.path), id("start_core:" + stackId.path), id("gtceu_start:" + stackId.path))
                    .map { fluid(it) }.firstOrNull { it != null && it !== Fluids.EMPTY } ?: return EmiStack.EMPTY
                return EmiStack.of(found, max(1L, ingredient.amount.toLong())).also { FLUID_EMI_CACHE[stackId] = it }
            }
            attempt {
                if (ingredient.isStressUnit) {
                    val cog = item(id("create:cogwheel"))
                    if (cog != null && cog !== Items.AIR) return EmiStack.of(cog, 1)
                }
                ITEM_EMI_CACHE[stackId]?.let { return it }
                val found = item(stackId)
                if (found != null && found !== Items.AIR) return EmiStack.of(found, max(1L, Math.round(ingredient.amount))).also {
                    ITEM_EMI_CACHE[stackId] = it
                }
            }
            return EmiStack.EMPTY
        }
    }

    /** Multi-step recipes (Create sequenced assembly and the like), built by the mod adapter that knows them. */
    object StepDetector {
        /** The cluster of nodes for a multi-step recipe, or null for an ordinary one. */
        fun tryDetectAndBuild(recipeObj: Any?, startX: Double, startY: Double): List<CoreModelNode>? {
            if (recipeObj !is EmiRecipe) return null
            val backing = Details.unwrapBackingRecipe(recipeObj)
            val catId = recipeObj.category?.id
            return CoreMods.allLoadedAdapters.firstNotNullOfOrNull {
                if (it.isLoaded
                    && (catId == null || it.handlesCategory(catId))) it.buildCompoundRecipe(recipeObj, backing, null, startX, startY)?.takeIf { nodes ->
                    nodes.isNotEmpty()
                }
                else null
            }
        }
    }

    /** Collects an EMI recipe's widgets so the search preview can draw them and find the hovered slot. */
    class PreviewWidget(width: Int, height: Int) : WidgetHolder {
        val displayWidth = max(1, width)
        val displayHeight = max(1, height)
        val widgets = ArrayList<Widget>()
        override fun getWidth() = displayWidth
        override fun getHeight() = displayHeight
        override fun <T : Widget?> add(widget: T): T = widget.also { if (it != null) widgets.add(it) }
        fun getHoveredIngredient(originX: Int, originY: Int, mouseX: Int, mouseY: Int) =
            (widgets.lastOrNull { it is SlotWidget && it.bounds?.contains(mouseX - originX, mouseY - originY) == true } as SlotWidget?)?.stack

        fun render(graphics: GuiGraphics, originX: Int, originY: Int, mouseX: Int, mouseY: Int) {
            val localMouseX = mouseX - originX
            val localMouseY = mouseY - originY
            graphics.pose().pushPose()
            graphics.pose().translate(originX.toFloat(), originY.toFloat(), 0f)
            for (widget in widgets) {
                attempt {
                    val b = widget.bounds
                    if (widget is SlotWidget && widget.stack.emiStacks.size > 1 && widget.stack.emiStacks[0].key !is Fluid) {
                        /** The most common choice, with the slot's own amount and mark for a choice. */
                        widget.drawBackground(graphics, localMouseX, localMouseY, 0f)
                        val x = b.x() + (b.width() - 16) / 2
                        val y = b.y() + (b.height() - 16) / 2
                        Stacks.common(widget.stack).render(graphics, x, y, 0f, EmiIngredient.RENDER_ICON)
                        widget.stack.render(graphics, x, y, 0f,
                            EmiIngredient.RENDER_AMOUNT or EmiIngredient.RENDER_INGREDIENT or EmiIngredient.RENDER_REMAINDER)
                        widget.drawOverlay(graphics, localMouseX, localMouseY, 0f)
                    }
                    else { widget.render(graphics, localMouseX, localMouseY, 0f) }
                    if (widget is SlotWidget && b != null && b.contains(localMouseX, localMouseY)) {
                        graphics.fill(b.x(), b.y(), b.x() + b.width(), b.y() + b.height(), 0x55FFFFFF)
                    }
                } // Other mods' widgets can throw while drawing outside their own screen.
            }
            graphics.pose().popPose()
        }

        fun renderTooltips(graphics: GuiGraphics, originX: Int, originY: Int, mouseX: Int, mouseY: Int, screenW: Int, screenH: Int) {
            widgets.asReversed().asSequence().filter { it.bounds?.contains(mouseX - originX, mouseY - originY) == true }.map { tooltipFor(it) }
                .firstOrNull { it.isNotEmpty() }?.let {
                ClientRenderTooltips.Board.renderComponentTooltip(graphics, it, mouseX, mouseY, screenW, screenH)
            }
        }

        /** A slot's most common choice: its item tooltip, else EMI's tooltip text, else its name and amount. */
        fun tooltipFor(widget: Widget): List<Component> {
            val stack = (widget as? SlotWidget)?.stack?.takeIf { !it.isEmpty }?.let { Stacks.common(it) } ?: return listOf()
            val itemStack = stack.itemStack
            if (!blank(itemStack)) itemStack.getTooltipLines(Minecraft.getInstance().player, TooltipFlag.Default.NORMAL).let { if (!blank(it)) return it }
            stack.tooltipText.let { if (!blank(it)) return it }
            return listOfNotNull(stack.name, if (stack.amount > 0) Component.literal("§7" + stack.amount + " mB") else null)
        }
    }

    /** A made-up EMI recipe holding every part of the parts list, set as EMI's craft goal. */
    class PartsRecipe(summary: CoreCatalogParts.Summary) : EmiRecipe {
        val parts: List<EmiIngredient> = summary.aggregatedItems.mapNotNull { item ->
            item.resolveItemStack().takeIf { !it.isEmpty }?.let { EmiStack.of(it, item.totalAmount.toLong()) }
        }
        val project: List<EmiStack> = listOf(EmiStack.of(ItemStack(Items.COMPASS).apply { setHoverName(Component.literal("§6Factory Multiblock BOM (" + summary.totalMultiblockCount + " Multiblocks, " + summary.totalUniqueItemTypes + " Items)")) },
            1))
        override fun getCategory(): EmiRecipeCategory = VanillaEmiRecipeCategories.CRAFTING
        override fun getId(): ResourceLocation? = ID
        override fun getInputs(): List<EmiIngredient> = Collections.unmodifiableList(parts)
        override fun getOutputs(): List<EmiStack> = project
        override fun getDisplayWidth() = 160
        override fun getDisplayHeight() = 120
        override fun addWidgets(widgets: WidgetHolder) { parts.forEachIndexed { i, part -> widgets.addSlot(part, (i % 8) * 18, (i / 8) * 18) } }
        override fun supportsRecipeTree() = true
        override fun hideCraftable() = false
        override fun getBackingRecipe(): Recipe<*>? = null
        companion object { val ID = id("gregsheet:factory_bom_project") }
    }

    /** Duration, power and other recipe details, read by the mod adapters from the recipe behind the EMI recipe. */
    object Details {
        val GENERATOR_CATEGORY_PATHS = setOf("generator", "combustion_generator", "semi_fluid_generator", "gas_turbine", "steam_turbine", "plasma_generator")

        fun extractRecipeDetails(recipe: EmiRecipe): CoreModelRecipe.Details {
            val details = CoreModelRecipe.Details()
            val catId = recipe.category?.id
            attempt {
                val backing = unwrapBackingRecipe(recipe)
                val adapter = CoreMods.getAdapterForCategory(catId)
                if (!adapter.adaptRecipeDetails(recipe, backing, details) && backing != null) {
                    when {
                        CompatGregtechRecipes.Handler.isGTRecipe(backing) -> { CompatGregtechRecipes.Details.extractGTRecipeDetails(backing, details) }
                        // Before the other mods are asked: GregTech says yes to any recipe, without reading its time.
                        backing is AbstractCookingRecipe -> { details.durationTicks = backing.cookingTime.toDouble() }
                        else -> { CoreMods.allLoadedAdapters.any { it !== adapter && it.adaptRecipeDetails(recipe, backing, details) } }
                    }
                }
            }
            if (details.powerFlow == PowerFlow.CONSUMER && catId != null && isGeneratorCategory(catId)) details.powerFlow = PowerFlow.GENERATOR
            return details
        }

        /** Dynamos, turbines, generators and Thermal fuel categories. */
        fun isGeneratorCategory(catId: ResourceLocation): Boolean {
            val path = catId.path
            return path.startsWith("dynamo") || path.endsWith("dynamo") || path.startsWith("turbine") || path.endsWith("turbine") || path.endsWith("_generator")
                || GENERATOR_CATEGORY_PATHS.contains(path)
                || (catId.namespace in setOf("thermal", "thermal_expansion", "systeams") && (path.endsWith("fuel") || path.endsWith("fuels")))
        }

        /** The game recipe behind an EMI recipe: backing recipe, a field or getter, else the same id. */
        fun unwrapBackingRecipe(recipe: EmiRecipe?): Any? {
            if (recipe == null) return null
            val found = recipe.backingRecipe ?: generateSequence<Class<*>>(recipe.javaClass) { it.superclass }.takeWhile { it != Any::class.java }
                .firstNotNullOfOrNull {
                scanClass(recipe, it)
            }
            if (found != null) return unwrapInnerRecipe(found)
            val recipeId = recipe.id ?: return null
            val rm = Minecraft.getInstance().level?.recipeManager ?: return null
            // EMI's auto-generated packing recipes: try the plain recipe ID.
            val plainId = if (recipeId.path.contains("automatic_packing/")) id(recipeId.namespace + ":" + recipeId.path.replace("automatic_packing/", ""))
                else null
            return (rm.byKey(recipeId).getOrNull() ?: plainId?.let { rm.byKey(it).getOrNull() })?.let { unwrapInnerRecipe(it) }
        }

        fun scanClass(recipe: EmiRecipe, cur: Class<*>): Any? {
            for (name in arrayOf("recipe", "gtRecipe", "backingRecipe", "originalRecipe", "target", "source", "value", "delegate")) {
                attempt {
                    cur.getDeclaredField(name).also { it.setAccessible(true) }.get(recipe)?.let { if (it !== recipe) return it }
                }
            }
            for (name in arrayOf("getRecipe", "recipe", "getGTRecipe", "gtRecipe", "getOriginalRecipe", "originalRecipe", "getValue", "value")) {
                attempt {
                    cur.getDeclaredMethod(name).also { it.setAccessible(true) }.invoke(recipe)?.let { if (it !== recipe) return it }
                }
            }
            for (f in cur.declaredFields) { attempt { f.also { it.setAccessible(true) }.get(recipe).let { if (it !== recipe && it is Recipe<*>) return it } } }
            return null
        }

        /** Follows up to three getRecipe() / value() / recipe() wrappers. */
        fun unwrapInnerRecipe(obj: Any): Any {
            var cur = obj
            repeat(3) {
                cur = arrayOf("getRecipe", "value", "recipe").firstNotNullOfOrNull { name -> Reflect.call(cur, name)?.takeIf { it !== cur } } ?: return cur
            }
            return cur
        }
    }

    /**
     * Output chances (and GregTech's per-tier chance boost) for each slot, read from the recipe behind the EMI recipe, as stacks for [Viewer.applySlotChance].
     */
    object Chances {
        fun extractSlotChances(recipe: EmiRecipe, side: Side): List<Stack> {
            val list = ArrayList<Stack>()
            val backing = Details.unwrapBackingRecipe(recipe) ?: return list
            val key = if (side == Side.INPUT) "inputs" else "outputs"
            if (ModCompat.isGTLoaded() && CompatGregtechRecipes.Handler.isGTRecipe(backing)) {
                for (k in arrayOf(key, if (side == Side.INPUT) "tickInputs" else "tickOutputs")) {
                    CompatGregtechRecipes.Ingredients.extractGTRecipeContents(backing, k)?.forEach { if (it?.id != null) list.add(it) }
                }
                if (list.isNotEmpty()) return list
            }
            // Create: getRollableResults() gives ProcessingOutputs with a stack and a chance.
            val rollables = if (side == Side.OUTPUT) Reflect.call(backing, "getRollableResults") as? List<*> else null
            if (rollables != null) {
                for (po in rollables) {
                    val stack = Reflect.call(po, "getStack") as? ItemStack ?: continue
                    val chance = Reflect.call(po, "getChance") as? Number ?: continue
                    keyOf(stack.item)?.let { list.add(Stack.item(it, null, 1.0, clamp(chance.toDouble(), 0.0, 1.0))) }
                }
                if (list.isNotEmpty()) return list
            }
            // GregTech recipe that the handler did not recognise: read its content map by reflection.
            val slotMap = if (ModCompat.isGTLoaded() && backing.javaClass.name.contains("GTRecipe")) Reflect.get(backing, key) as? Map<*, *> else null
            for (contentList in slotMap?.values ?: listOf()) {
                if (contentList !is List<*>) continue
                for (content in contentList) {
                    if (content == null) continue
                    val chance = readNumber(content, "chance", 1.0).let { if (it > 1.0) it / 10000.0 else it }
                    val boost = readNumber(content, "tierChanceBoost", 0.0).let { if (abs(it) > 1.0) it / 10000.0 else it }
                    contentResourceId(content)?.let {
                        list.add(Stack.item(it, null, 1.0, clamp(chance, 0.0, 1.0)).apply { tierChanceBoost = boost })
                    }
                }
            }
            return list
        }

        /** Field `name`, else `name()` or `name`, when it is a number. */
        fun readNumber(obj: Any, name: String, fallback: Double) = ((Reflect.get(obj, name) as? Number) ?: (Reflect.call(obj, name) as? Number) ?: (Reflect.call(obj,
            "get" + name.replaceFirstChar { it.uppercaseChar() }) as? Number))?.toDouble() ?: fallback

        /** Digs through content wrappers (up to five levels) for the item or fluid ID. */
        fun contentResourceId(content: Any): ResourceLocation? {
            attempt {
                var inner: Any = content
                for (depth in 0 until 5) {
                    directResourceId(inner)?.let { return it }
                    inner = (if (inner is List<*> && inner.isNotEmpty()) inner[0] else probe(inner)) ?: break
                }
            }
            return null
        }

        fun directResourceId(inner: Any): ResourceLocation? = when {
            inner is ItemStack -> if (inner.isEmpty) null else keyOf(inner.item)
            inner is Item -> keyOf(inner)
            inner is Ingredient && inner.items?.firstOrNull()?.isEmpty == false -> keyOf(inner.items[0].item)
            inner is Fluid -> keyOf(inner)
            inner is Array<*> && inner.isArrayOf<ItemStack>() && (inner.firstOrNull() as ItemStack?)?.isEmpty == false -> keyOf((inner[0] as ItemStack).item)
            inner.javaClass.name.contains("FluidStack") -> (Reflect.call(inner, "getFluid") as? Fluid)?.let { keyOf(it) }
            else -> null
        }

        fun probe(inner: Any): Any? = arrayOf("content", "getContent", "getInner", "getStack", "getItems", "getMatchingStacks", "getItemStack", "getFluid",
            "getRawFluid", "getIngredient", "inner")
            .firstNotNullOfOrNull { name -> Reflect.call(inner, name)?.takeIf { it !== inner } } ?: arrayOf("content", "inner", "stack", "itemStack",
                "ingredient", "fluid")
            .firstNotNullOfOrNull { name ->
            Reflect.get(inner, name)?.takeIf { it !== inner }
        }
    }

    /** Search index entries for EMI recipes. */
    object Indexer {
        val STACK_NAME_CACHE: MutableMap<ResourceLocation, String> = ConcurrentHashMap(4096)
        val STACK_DATA_CACHE: MutableMap<ResourceLocation, Pair<String, String>> = ConcurrentHashMap(4096)
        val CATEGORY_WS_TEXT_CACHE: MutableMap<EmiRecipeCategory, String> = ConcurrentHashMap()
        val CATEGORY_NAME_CACHE: MutableMap<EmiRecipeCategory, String> = ConcurrentHashMap()

        fun buildIndex(recipe: Any?): Searchable? {
            if (recipe !is EmiRecipe) return null
            val recipeId = recipe.id
            val cat = recipe.category
            val catResId = cat?.id
            val ins = Viewer.IndexSide()
            val outs = Viewer.IndexSide()
            recipe.outputs?.forEach { indexStack(it, outs) }
            recipe.inputs?.forEach { input -> input?.emiStacks?.forEach { indexStack(it, ins) } }
            if (catResId != null && ModCompat.isCreateFamilyNamespace(catResId.namespace)) ins.addStressUnits()
            // Generators and boilers: index the fuel and output that their mod adapter adds.
            if (catResId != null && Compat.Categories.isGeneratorOrBoilerCategory(catResId)) {
                attempt {
                    val details = Details.extractRecipeDetails(recipe)
                    if (details.overrideOutputs == ON) details.customOutputs.forEach { outs.addBoard(it) }
                    details.extraInputs.forEach { ins.addBoard(it) }
                }
            }
            val wsText = if (cat != null) workstationText(cat) else ""
            ins.text.append(wsText)
            val categoryName = if (cat == null) "" else CATEGORY_NAME_CACHE.computeIfAbsent(cat) { c -> attempt { c.name?.string?.intern() } ?: "" }
            val displayName = attempt { recipe.outputs?.firstOrNull()?.let { stackName(it) }?.takeIf { it.isNotEmpty() } } ?: recipe.id?.let { RecipeConversion.formatName(it.path.substringAfterLast('/')) } ?: "Unknown Recipe"
            return Viewer.searchable(recipe, recipeId, displayName, (recipeId ?: catResId)?.let { lower(it.namespace).intern() } ?: "",
                catResId?.let { lower(it.path).intern() } ?: "", categoryName, ins, outs, wsText, catResId)
        }

        /** IDs and names of the category's machines, so searching a machine finds its recipes. */
        fun workstationText(cat: EmiRecipeCategory): String = CATEGORY_WS_TEXT_CACHE.computeIfAbsent(cat) { c ->
            val sb = StringBuilder()
            attempt {
                EmiApi.getRecipeManager()?.getWorkstations(c)?.forEach { wsIng ->
                    wsIng?.emiStacks?.forEach { ws ->
                        if (ws != null) {
                            ws.id?.let { sb.append(Viewer.idText(it)) }
                            attempt { ws.name?.let { sb.append(' ').append(lower(it.string)) } }
                        }
                    }
                }
            }
            sb.toString()
        }

        fun stackName(stack: EmiStack): String {
            val id = stack.id ?: return ""
            return STACK_NAME_CACHE.computeIfAbsent(id) { attempt { stack.name?.string } ?: id.path }
        }

        fun indexStack(stack: EmiStack?, side: Viewer.IndexSide) {
            val id = stack?.id ?: return
            side.add(id, STACK_DATA_CACHE) { stackName(stack) }
        }
    }

    /** Turns an EMI recipe into a board node. */
    object Converter {
        fun convert(recipe: EmiRecipe): CoreModelNode {
            val details = Details.extractRecipeDetails(recipe)
            val catId = recipe.category?.id
            val node = CoreModelNode.create(recipeName(recipe), details.durationTicks, details.eut, details.tier)
            node.setGenerator(details.powerFlow)
            if (details.energyType != Energy.ELECTRIC_EU) node.energyType = details.energyType
            if (catId != null) {
                node.recipeCategoryId = catId
                val cap = CoreCatalogCapabilities.getCapability(catId)
                if (cap.hasMultiblockOption == ON && cap.hasSingleblockOption == OFF) node.setMultiblock(Build.MULTIBLOCK)
            }
            assignWorkstationsAndIcon(node, recipe, details)
            val backing = Details.unwrapBackingRecipe(recipe)
            Viewer.applyRecipeProperties(node, backing, catId, details)
            if (details.energyType == Energy.ELECTRIC_FE || (catId != null && (catId.namespace == "thermal" || catId.namespace == "systeams"))) {
                val energyRF = CompatThermal.extractEnergyRF(backing)
                if (energyRF > 0) { node.properties.set(CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, energyRF.toDouble()) }
                else if (details.durationTicks > 0 && details.eut > 0) {
                    node.properties.set(CompatThermal.Properties.THERMAL_BASE_ENERGY_RF, details.durationTicks * details.eut)
                }
            }
            if (details.circuitNumber >= 0) node.circuitNumber = details.circuitNumber
            addIngredients(node, recipe, details, backing)
            chooseMachineKind(node, recipe, catId)
            Viewer.installCoilAndReflector(node)
            node.autoCalculateTurbineParallel()
            CompatGregtechMachines.Lifecycle.ensureDefaultMachineTraits(node, node.machineIcon)
            Viewer.finishNode(node)
            return node
        }

        /** "Category (First Input)", falling back to the recipe ID or the first input. */
        fun recipeName(recipe: EmiRecipe): String {
            val catName = recipe.category?.id?.path?.takeIf { it != "default" && it.isNotEmpty() }?.let { RecipeConversion.formatName(it) }
                ?.takeIf { it.isNotEmpty() }
            val inputName = recipe.inputs.firstOrNull()?.let { Stacks.common(it) }?.name?.string
            if (catName != null) return if (blank(inputName)) catName else "$catName ($inputName)"
            val idPath = recipe.id?.path?.substringAfterLast('/') ?: ""
            val isHash = idPath.length > 16 && !idPath.contains("_") && idPath.matches(Regex("^[a-zA-Z0-9]+$"))
            if (!isHash && idPath.isNotEmpty()) return RecipeConversion.formatName(idPath)
            return if (blank(inputName)) "Recipe" else "$inputName Recipe"
        }

        /** Lists the machines that can run the recipe and picks the one shown on the card. */
        fun assignWorkstationsAndIcon(node: CoreModelNode, recipe: EmiRecipe, details: CoreModelRecipe.Details) {
            val workstations = node.availableWorkstations
            workstations.clear()
            workstations.addAll(findAllWorkstations(recipe).filter { !RecipeConversion.isIgnoredWorkstation(it) })
            val tieredWs = node.getWorkstationForTier(node.adapter.sanitizeTargetTier(node, details.tier))
            val icon = if (tieredWs != null && (workstations.contains(tieredWs) || ForgeRegistries.ITEMS.containsKey(tieredWs))) tieredWs
                else findMachineIcon(recipe)
            if (icon != null && !RecipeConversion.isIgnoredWorkstation(icon)) {
                node.machineIcon = icon
                if (!workstations.contains(icon)) workstations.add(0, icon)
            }
            else if (workstations.isNotEmpty()) { node.machineIcon = workstations[0] }
        }

        /** Inputs and outputs, including per-tick GregTech ingredients and extras added by mod adapters. */
        fun addIngredients(node: CoreModelNode, recipe: EmiRecipe, details: CoreModelRecipe.Details, backing: Any?) {
            val gtRecipe = backing?.takeIf { CompatGregtechRecipes.Handler.isGTRecipe(it) }
            val tickInputs = gtRecipe?.let { CompatGregtechRecipes.Ingredients.extractTickIngredients(it, "tickInputs", details.durationTicks) }
            val tickOutputs = gtRecipe?.let { CompatGregtechRecipes.Ingredients.extractTickIngredients(it, "tickOutputs", details.durationTicks) }
            val inputChances = Chances.extractSlotChances(recipe, Side.INPUT)
            val usedInputChances = BooleanArray(inputChances.size)
            for ((i, input) in recipe.inputs.withIndex()) {
                val stack = convertInput(node, input, tickInputs) ?: continue
                Viewer.applySlotChance(stack, i, inputChances, usedInputChances)
                node.addInput(stack)
            }
            addMissingTickIngredients(tickInputs, node.inputs, node::addInput)
            val outputChances = Chances.extractSlotChances(recipe, Side.OUTPUT)
            val usedOutputChances = BooleanArray(outputChances.size)
            for ((i, out) in recipe.outputs.withIndex()) {
                if (out == null || out.isEmpty || RecipeConversion.isDummyConditionMarker(out.id)) continue
                val stack = scaleToTickIngredient(convertEmiStack(out, out.amount.toDouble(), out.chance.toDouble())?.takeIf { !RecipeConversion.isDummyConditionMarker(it.id) } ?: continue,
                    tickOutputs)
                Viewer.applySlotChance(stack, i, outputChances, usedOutputChances)
                node.addOutput(stack)
            }
            addMissingTickIngredients(tickOutputs, node.outputs, node::addOutput)
            // Composite recipes from mod adapters (e.g. Systeams water + fuel -> steam)
            if (details.overrideOutputs == ON && details.customOutputs.isNotEmpty()) {
                node.outputs.clear()
                details.customOutputs.forEach { node.addOutput(it.copy()) }
            }
            details.extraInputs.forEach { node.addInput(it.copy()) }
            details.extraOutputs.forEach { node.addOutput(it.copy()) }
        }

        fun addMissingTickIngredients(tick: List<Stack?>?, existing: List<Stack?>, add: (Stack) -> Unit) {
            for (t in tick ?: return) { if (t?.id != null && existing.none { it != null && it.id == t.id && it.isFluid == t.isFluid }) add(t.copy()) }
        }

        /**
         * One input slot: the first usable stack, scaled to its per-tick GregTech amount, with every usable stack (and fluid tag member) as an alternative.
         * Also picks up the programmed circuit number.
         */
        fun convertInput(node: CoreModelNode, input: EmiIngredient, tickInputs: List<Stack>?): Stack? {
            val reqAmount = input.amount
            val reqChance = input.chance
            var primary: Stack? = null
            val altIds = ArrayList<ResourceLocation>()
            for (stack in input.emiStacks) {
                if (stack == null || stack.isEmpty) continue
                if (RecipeConversion.isProgrammedCircuit(stack.id) && node.circuitNumber < 0) {
                    val circuit = listOfNotNull(stack.nbt, stack.itemStack?.tag).firstOrNull { it.contains("Configuration") }?.getInt("Configuration") ?: -1
                    if (circuit >= 0) node.circuitNumber = circuit
                }
                if (RecipeConversion.isIgnoredInput(stack.id, (if (reqChance > 0) reqChance else stack.chance).toDouble())) continue
                val converted = convertEmiStack(stack, (if (reqAmount > 0) reqAmount else max(1L, stack.amount)).toDouble(), (if (reqChance > 0) reqChance
                    else if (stack.chance > 0) stack.chance else 1.0f).toDouble())
                if (converted?.id == null || RecipeConversion.isIgnoredInput(converted.id, converted.chance)) continue
                addUnique(altIds, converted.id)
                if (primary == null) primary = converted
            }
            if (primary == null) return null
            if (primary.isFluid) {
                val tagKey = TagKey.create(Registries.FLUID, primary.id)
                ForgeRegistries.FLUIDS.tags()?.let { tags -> if (tags.isKnownTagName(tagKey)) { for (f in tags.getTag(tagKey)) addUnique(altIds, keyOf(f)) } }
            }
            return scaleToTickIngredient(primary, tickInputs).also { it.setAlternatives(altIds) }
        }

        /** Decides between single-block and multiblock machines, and handles fusion reactors. */
        fun chooseMachineKind(node: CoreModelNode, recipe: EmiRecipe, catId: ResourceLocation?) {
            if (catId != null) {
                val cap = CoreCatalogCapabilities.getCapability(catId)
                if (cap.availableWorkstations.isNotEmpty()) {
                    node.availableWorkstations = ArrayList(cap.availableWorkstations)
                    if (cap.hasMultiblockOption == ON && cap.hasSingleblockOption == OFF) {
                        node.setMultiblock(Build.MULTIBLOCK)
                        node.availableWorkstations.removeIf { !CoreCatalogMultiblocks.isMultiblock(it) }
                    }
                }
            }
            if (node.availableWorkstations.isEmpty()) node.availableWorkstations = findAllWorkstations(recipe)
            if (node.availableWorkstations.let { ws -> ws.isNotEmpty() && ws.all { CoreCatalogMultiblocks.isMultiblock(it) } }) {
                node.setMultiblock(Build.MULTIBLOCK)
                Viewer.usePreferredMultiblockIcon(node)
            }
            if (node.isFusion) {
                node.setMultiblock(Build.MULTIBLOCK)
                node.targetTier = node.minFusionVoltageTier
                Viewer.usePreferredMultiblockIcon(node)
            }
        }

        /** Machines EMI lists for the recipe: the recipe's own, its category's, and the recipe manager's, without repeats. */
        fun findAllWorkstations(recipe: EmiRecipe): MutableList<ResourceLocation> {
            val list = ArrayList<ResourceLocation>()
            addWorkstations(Reflect.call(recipe, "getWorkstations"), list)
            val cat = recipe.category ?: return list
            addWorkstations(Reflect.call(cat, "getWorkstations"), list)
            attempt { EmiApi.getRecipeManager()?.let { addWorkstations(it.getWorkstations(cat), list) } }
            return list
        }

        fun addWorkstations(workstations: Any?, list: MutableList<ResourceLocation>) {
            for (ws in workstations as? List<*> ?: return) {
                if (ws !is EmiIngredient) continue
                for (es in ws.emiStacks) { if (es != null && !es.isEmpty) addUnique(list, es.id) }
            }
        }

        /** The machine to show: a listed single-block, else any listed machine, else an item named like the category. */
        fun findMachineIcon(recipe: EmiRecipe): ResourceLocation? {
            val allWs = findAllWorkstations(recipe).filter { !RecipeConversion.isDummyConditionMarker(it) && !RecipeConversion.isIgnoredWorkstation(it) }
            (allWs.firstOrNull { !CoreCatalogMultiblocks.isMultiblock(it) } ?: allWs.firstOrNull())?.let { return it }
            val catId = recipe.category?.id ?: return null
            if (ForgeRegistries.ITEMS.containsKey(catId)) return catId
            return listOf(catId.namespace + ":lv_" + catId.path, catId.namespace + ":" + catId.path + "_lv", "gtceu:lv_" + catId.path,
                "gtceu:" + catId.path).firstNotNullOfOrNull { name ->
                id(name)?.takeIf { ForgeRegistries.ITEMS.containsKey(it) }
            }
        }

        fun convertEmiStack(stack: EmiStack, amount: Double, chance: Double): Stack? {
            if (stack.isEmpty) return null
            val id = stack.id
            val displayName = stack.name.string
            val key = stack.key
            if (key is Fluid && key !== Fluids.EMPTY) return Stack.fluid(keyOf(key) ?: id, displayName, amount, chance)
            if (key != null && key.javaClass.name.contains("FluidStack")) {
                return Stack.fluid((Reflect.call(key, "getFluid") as? Fluid)?.takeIf { it !== Fluids.EMPTY }?.let { keyOf(it) } ?: id,
                    displayName, amount, chance)
            }
            val fluidId = when {
                id == null -> null
                ForgeRegistries.FLUIDS.containsKey(id) -> id
                else -> firstFluidInTag(id)
            }
            return if (fluidId != null) Stack.fluid(fluidId, displayName, amount, chance) else Stack.item(id, displayName, amount, chance)
        }

        /** The first fluid of the fluid tag with this id (the tag id itself if that is the empty fluid), or null when there is no such tag or it is empty. */
        fun firstFluidInTag(tagId: ResourceLocation): ResourceLocation? {
            val tagKey = TagKey.create(Registries.FLUID, tagId)
            val tags = ForgeRegistries.FLUIDS.tags() ?: return null
            if (!tags.isKnownTagName(tagKey)) return null
            val first = tags.getTag(tagKey).firstOrNull() ?: return null
            return if (first !== Fluids.EMPTY) keyOf(first) else tagId
        }

        fun scaleToTickIngredient(stack: Stack, tickList: List<Stack>?): Stack {
            if (tickList.isNullOrEmpty()) return stack
            val matchingTick = CompatGregtechRecipes.Handler.findMatchingTickIngredient(tickList, stack) ?: return stack
            return stack.withAmount(matchingTick.amount).apply {
                perTicks = matchingTick.perTicks
                if (matchingTick.chance > 0) {
                    chance = matchingTick.chance
                    tierChanceBoost = matchingTick.tierChanceBoost
                }
            }
        }
    }

    /** The level it takes to build a multiblock: the highest tiered part of its controller's recipe (circuit, hull, pump...), or of the easiest one. */
    object BuildLevel {
        val known = HashMap<ResourceLocation, Voltage?>()

        /** Null while EMI is loading, and for a controller made without tiered parts (Coke Oven). */
        fun of(id: ResourceLocation): Voltage? {
            if (id in known || !Lifecycle.isEmiRecipeBakingComplete()) return known[id]
            val controller = EmiStack.of(item(id) ?: return null)
            return recipesFor(controller).mapNotNull(::levelOf).minOrNull().also { known[id] = it }
        }

        /** Without the scanner and research station, which only write down how to make it. */
        fun recipesFor(controller: EmiStack) = EmiApi.getRecipeManager().getRecipesByOutput(controller).filter { r ->
            r.category?.id?.path !in setOf("scanner", "research_station") && r.inputs.none { slot -> slot.emiStacks.any { it.id == controller.id } }
        }

        /** Its level and what each recipe asks for, for dev/check.ps1 buildtier. */
        fun describe(id: ResourceLocation) = "$id: ${of(id)}" + recipesFor(EmiStack.of(item(id))).joinToString("") { r ->
            " | ${r.category.id.path} ${levelOf(r)}: " +
                r.inputs.filter { !it.isEmpty }.map { slot -> "${slot.emiStacks[0].id.path}=${slotLevel(slot)}" }.distinct()
        }

        /** The recipe's own voltage counts too, when it is made in a GregTech machine. */
        fun levelOf(r: EmiRecipe): Voltage? {
            val category = r.category?.id
            val machine = if (category == null || !CompatGregtechRecipes.Handler.isGTCategoryNamespace(category.namespace)) null
                else CoreModelRecipe.Details().also { CompatGregtechRecipes.Details.extractGTRecipeDetails(Details.unwrapBackingRecipe(r), it) }.tier
            return (r.inputs.mapNotNull(::slotLevel) + listOfNotNull(machine)).maxOrNull()
        }

        /** The lowest tier that fits the slot, circuits first; null when something without a tier fits, like a wrench beside the powered ones. */
        fun slotLevel(slot: EmiIngredient): Voltage? = slot.emiStacks.mapNotNull { ClientItemMarks.circuitTier(it.itemStack) }.minOrNull()
            ?: slot.emiStacks.map { part -> Voltage.entries.firstOrNull { hasWord(part.id.path, lower(it.name)) } ?: return null }.minOrNull()
    }

    /**
     * The earliest voltage tier each item or fluid can be made at and each recipe run at, from EMI's recipes. What no recipe makes is ULV; a recipe runs
     * at the highest of its own tier (GregTech's EU/t; ULV for others) and its inputs' tiers, taking the earliest choice of each input. Worked out once, in
     * the background.
     */
    object Progression {
        class Known(val items: Map<ResourceLocation, Voltage>, val recipes: Map<ResourceLocation, Viewer.Need>)
        @Volatile var known: Known? = null
        val STARTED = AtomicBoolean()

        /** Null while it is still being worked out; an open recipe search lists again once it is done. */
        fun known(): Known? {
            if (STARTED.compareAndSet(false, true)) {
                Lifecycle.runWhenEmiReady {
                    known = work()
                    Minecraft.getInstance().execute { (Minecraft.getInstance().screen as? ClientGuiScreen)?.dialogManager?.searchDialog?.refreshIfVisible?.run() }
                }
            }
            return known
        }
        /** The tier, or null while it is still being worked out or when nothing makes it. */
        fun of(id: ResourceLocation?): Voltage? = known()?.items?.get(id)

        fun work(): Known {
            val recipeTier = ArrayList<Int>()
            val recipeIds = ArrayList<ResourceLocation?>()
            val recipeOutputs = ArrayList<List<ResourceLocation>>()
            val missing = ArrayList<Int>()
            /** Each id's uses: recipe index and input slot. */
            val uses = HashMap<ResourceLocation, MutableList<IntArray>>()
            val slotDone = ArrayList<BooleanArray>()
            val made = HashSet<ResourceLocation>()
            for (r in EmiApi.getRecipeManager().recipes) {
                val cat = r.category?.id
                if (cat == null || cat.path.endsWith("_diagram") || cat.path.startsWith("multiblock")) continue
                val outs = r.outputs.mapNotNull { it.id }
                val index = recipeTier.size
                val slots = r.inputs.filter { it != null && !it.isEmpty }
                slots.forEachIndexed { j, slot ->
                    for (st in slot.emiStacks) { st.id?.let { uses.computeIfAbsent(it) { ArrayList() }.add(intArrayOf(index, j)) } }
                }
                recipeIds.add(r.id)
                /** A generator's fuel makes nothing but power, so it only waits for what goes in. */
                recipeTier.add(if (outs.isNotEmpty() && CompatGregtechRecipes.Handler.isGTCategoryNamespace(cat.namespace)) CoreModelRecipe.Details().also { CompatGregtechRecipes.Details.extractGTRecipeDetails(Details.unwrapBackingRecipe(r),
                    it) }.tier.ordinal else 0)
                recipeOutputs.add(outs)
                missing.add(slots.size)
                slotDone.add(BooleanArray(slots.size))
                made.addAll(outs)
            }
            val best = HashMap<ResourceLocation, Voltage>()
            val needs = HashMap<ResourceLocation, Viewer.Need>()
            val voltages = Voltage.values()
            val later = List(voltages.size) { ArrayList<Int>() }
            val now = ArrayDeque<ResourceLocation>()
            for (id in uses.keys) { if (!made.contains(id)) now.add(id) }
            for (i in missing.indices) {
                if (missing[i] > 0) continue
                later[recipeTier[i]].add(i)
                recipeIds[i]?.let { needs[it] = Viewer.Need(voltages[recipeTier[i]], null) }
            }
            for (t in later.indices) {
                val ready = ArrayDeque(later[t])
                while (!now.isEmpty() || !ready.isEmpty()) {
                    if (!ready.isEmpty()) now.addAll(recipeOutputs[ready.poll()])
                    val id = now.poll()
                    if (id == null || best.putIfAbsent(id, voltages[t]) != null) continue
                    for (use in uses[id] ?: listOf()) {
                        val i = use[0]
                        if (slotDone[i][use[1]]) continue
                        slotDone[i][use[1]] = true
                        missing[i]--
                        if (missing[i] > 0) continue
                        recipeIds[i]?.let { needs[it] = if (recipeTier[i] >= t) Viewer.Need(voltages[recipeTier[i]], null) else Viewer.Need(voltages[t], id) }
                        if (recipeTier[i] <= t) ready.add(i)
                        else later[recipeTier[i]].add(i)
                    }
                }
            }
            return Known(best, needs)
        }
    }
}
