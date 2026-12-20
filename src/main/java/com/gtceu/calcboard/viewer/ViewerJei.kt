package com.gtceu.calcboard.viewer

import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.addUnique
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.lower
import mezz.jei.api.*
import mezz.jei.api.constants.VanillaTypes
import mezz.jei.api.gui.builder.*
import mezz.jei.api.gui.drawable.IDrawable
import mezz.jei.api.gui.ingredient.IRecipeSlotTooltipCallback
import mezz.jei.api.ingredients.*
import mezz.jei.api.recipe.*
import mezz.jei.api.recipe.category.IRecipeCategory
import mezz.jei.api.runtime.*
import net.minecraft.client.Minecraft
import net.minecraft.core.RegistryAccess
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.*
import net.minecraft.world.level.material.*
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.registries.ForgeRegistries
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap
import java.util.stream.Stream
import kotlin.math.max

/** JEI plugin entry, plus the JEI-only helpers. Only loaded when JEI is present. */
@JeiPlugin
class ViewerJei : IModPlugin {
    override fun getPluginUid(): ResourceLocation = id("gtcalcboard:jei_plugin")!!

    override fun onRuntimeAvailable(jeiRuntime: IJeiRuntime) {
        ViewerJeiAdapter.setJeiRuntime(jeiRuntime)
        CoreCatalogCapabilities.INSTANCE.bake(jeiRuntime)
    }

    /** Puts the parts list into JEI++'s recipe tree, through reflection. */
    object PlusPlus {
        const val PKG = "com.lingmu0.JeiPlusPlusMod.client."
        fun isJeiPlusPlusLoaded() = CoreUtil.ModCompat.isModLoaded("jei_plus_plus") && CoreUtil.Reflect.cls(PKG + "RecipeTreeSession") != null

        fun registerBoMGoal(jeiRuntime: IJeiRuntime?, summary: CoreCatalogParts.Summary?): Boolean {
            if (!isJeiPlusPlusLoaded() || summary == null || jeiRuntime == null) return false
            return try {
                val recipeRefCls = Class.forName(PKG + "RecipeTreeData\$RecipeRef")
                val snapshotCls = Class.forName(PKG + "RecipeTreeData\$RecipeSnapshot")
                val treeCls = Class.forName(PKG + "RecipeTreeData\$Tree")
                val sessionCls = Class.forName(PKG + "RecipeTreeSession")
                val inputCtor = Class.forName(PKG + "RecipeTreeData\$RecipeInput").getConstructor(List::class.java, List::class.java)
                val inputList = ArrayList<Any>()
                for (item in summary.aggregatedItems) {
                    val stack = item.resolveItemStack()
                    if (stack.isEmpty) continue
                    inputList.add(inputCtor.newInstance(listOf(stack.copy().apply { count = Math.min(item.totalAmount, 64) }), listOf(inputList.size)))
                }
                if (inputList.isEmpty()) return false
                // The root is the first controller, else the first part.
                val rootOutput = summary.aggregatedItems.firstOrNull { it.category == CoreCatalogParts.Category.CONTROLLER }?.resolveItemStack()?.copy()?.takeIf { !it.isEmpty } ?: summary.aggregatedItems[0].resolveItemStack().copy()
                rootOutput.count = 1
                val primaryCategory = try { jeiRuntime.recipeManager?.createRecipeCategoryLookup()?.get()?.findFirst()?.orElse(null) } catch (ignored: Throwable) { null }
                val bomId = "gtcalcboard:multiblock_bom"
                val refObj = recipeRefCls.getConstructor(IRecipeCategory::class.java, Any::class.java, String::class.java, String::class.java).newInstance(primaryCategory, bomId, bomId, bomId)
                val snapshotObj = snapshotCls.getConstructor(recipeRefCls, List::class.java, Int::class.javaPrimitiveType, List::class.java).newInstance(refObj, inputList, inputList.size, arrayListOf(rootOutput))
                val treeCtor = treeCls.getDeclaredConstructor(snapshotCls, ItemStack::class.java)
                treeCtor.setAccessible(true)
                val treeObj = treeCtor.newInstance(snapshotObj, rootOutput)
                treeCls.getMethod("setCraftingMode", Boolean::class.javaPrimitiveType).invoke(treeObj, true)
                treeCls.getMethod("rebuild").invoke(treeObj)
                for (fieldName in arrayOf("tree", "craftingTree")) { sessionCls.getDeclaredField(fieldName).also { it.setAccessible(true) }.set(null, treeObj) }
                sessionCls.getMethod("setCraftingMode", Boolean::class.javaPrimitiveType).invoke(null, true)
                CoreUtil.Reflect.callStatic(CoreUtil.Reflect.cls(PKG + "RecipeTreeFavorites"), "refreshNow")
                CalcBoardMod.LOGGER.info("[GTCalcBoard] Successfully registered {} Multiblock BOM items to JEI++ Recipe Tree!", inputList.size)
                true
            } catch (t: Throwable) {
                CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to register Multiblock BOM into JEI++ Recipe Tree: {}", t.message, t)
                false
            }
        }
    }

    /** Puts the parts list into a bookmark group of JEI Unofficial (by StardustMINUS), through reflection. */
    object Unofficial {
        fun isJeiUnofficialLoaded(jeiRuntime: IJeiRuntime?) = try { bookmarkList(jeiRuntime)?.javaClass?.getMethod("createGroupForBookmarks", String::class.java, List::class.java) != null } catch (ignored: Throwable) { false }

        fun registerBoMGroup(jeiRuntime: IJeiRuntime?, summary: CoreCatalogParts.Summary?): Boolean {
            if (summary == null) return false
            return try {
                val bookmarkList = bookmarkList(jeiRuntime) ?: return false
                val ingredientManager = jeiRuntime?.ingredientManager ?: return false
                val createPreservingAmount = Class.forName("mezz.jei.gui.bookmarks.IngredientBookmark").getMethod("createPreservingAmount", ITypedIngredient::class.java, IIngredientManager::class.java)
                val addBookmark = bookmarkList.javaClass.getMethod("add", Class.forName("mezz.jei.gui.bookmarks.IBookmark"))
                val createGroup = bookmarkList.javaClass.getMethod("createGroupForBookmarks", String::class.java, List::class.java)
                val createdBookmarks = ArrayList<Any>()
                var primaryControllerStack = ItemStack.EMPTY
                for (item in summary.aggregatedItems) {
                    val stack = item.resolveItemStack()
                    if (stack.isEmpty) continue
                    if (primaryControllerStack.isEmpty && item.category == CoreCatalogParts.Category.CONTROLLER) primaryControllerStack = stack.copy()
                    val typed = ingredientManager.createTypedIngredient(VanillaTypes.ITEM_STACK, stack.copy().apply { count = item.totalAmount })
                    if (typed.isEmpty) continue
                    val bookmark = createPreservingAmount.invoke(null, typed.get(), ingredientManager) ?: continue
                    addBookmark.invoke(bookmarkList, bookmark)
                    createdBookmarks.add(bookmark)
                }
                if (createdBookmarks.isEmpty()) return false
                val groupTitle = if (!primaryControllerStack.isEmpty) "GTCalc: " + primaryControllerStack.hoverName.string else "GTCalc: Multiblock BOM (" + summary.totalUniqueItemTypes + ")"
                val groupId = createGroup.invoke(bookmarkList, groupTitle, createdBookmarks)
                // Crafting mode for the group, and opening the bookmark panel, where this JEI build has them.
                CoreUtil.Reflect.call(bookmarkList, "setGroupCraftingMode", groupId, true)
                CoreUtil.Reflect.call(jeiRuntime?.bookmarkOverlay, "showBookmarkPanel")
                CalcBoardMod.LOGGER.info("[GTCalcBoard] Successfully registered {} Multiblock BOM items to JEI Unofficial group '{}'!", createdBookmarks.size, groupTitle)
                true
            } catch (t: Throwable) {
                CalcBoardMod.LOGGER.warn("[GTCalcBoard] Failed to register Multiblock BOM into JEI Unofficial: {}", t.message, t)
                false
            }
        }

        fun bookmarkList(jeiRuntime: IJeiRuntime?) = jeiRuntime?.bookmarkOverlay.let { CoreUtil.Reflect.call(it, "getBookmarkList") ?: CoreUtil.Reflect.get(it, "bookmarkList") }
    }

    @JvmRecord data class Wrapper<T>(val category: IRecipeCategory<T>?, val recipe: T?) {
        val recipeId: ResourceLocation? get() {
            if (category != null && recipe != null) { try { category.getRegistryName(recipe)?.let { return it } } catch (ignored: Throwable) {} }
            return if (recipe is Recipe<*>) recipe.id else CoreUtil.Reflect.call(recipe, "getId") as? ResourceLocation
        }
    }

    /** Builds the search index entry for a JEI recipe. */
    object Indexer {
        val STACK_DATA_CACHE: MutableMap<ResourceLocation, Pair<String, String>> = ConcurrentHashMap()
        val CATEGORY_CATALYST_TEXT_CACHE: MutableMap<ResourceLocation, String> = ConcurrentHashMap()
        @JvmStatic fun buildIndex(wrapper: Wrapper<*>?, jeiRuntime: IJeiRuntime?) = if (wrapper == null) null else buildIndex(wrapper.category, wrapper.recipe, jeiRuntime)

        @Suppress("UNCHECKED_CAST")
        fun buildIndex(category: IRecipeCategory<*>?, recipe: Any?, jeiRuntime: IJeiRuntime?): CoreModelRecipe.Searchable? {
            if (category == null || recipe == null) return null
            val cat = category as IRecipeCategory<Any>
            val catResId = Converter.categoryId(cat)
            val categoryName = Converter.title(cat).intern()
            val recipeId = try { cat.getRegistryName(recipe) } catch (ignored: Throwable) { null }
            val collector = Layouts(cat, recipe)
            val inputs = ArrayList<CoreModelRecipe.Stack>()
            val outputs = ArrayList<CoreModelRecipe.Stack>()
            if (Converter.isGT(recipe, catResId)) {
                CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, "inputs")?.let { inputs.addAll(it) }
                CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, "outputs")?.let { outputs.addAll(it) }
            }
            if (inputs.isEmpty()) inputs.addAll(collector.extract(Side.INPUT))
            if (outputs.isEmpty()) outputs.addAll(collector.extract(Side.OUTPUT))
            if (inputs.isEmpty() || outputs.isEmpty()) Converter.extractVanillaRecipeContents(recipe, inputs, outputs)
            val ins = Viewer.IndexSide()
            val outs = Viewer.IndexSide()
            for (out in outputs) { out?.id?.let { outs.add(it, STACK_DATA_CACHE) { out.getDisplayName() } } }
            for (input in inputs) { input?.id?.let { ins.add(it, STACK_DATA_CACHE) { input.getDisplayName() } } }
            val wsText = if (catResId != null) catalystText(cat, catResId, jeiRuntime) else ""
            ins.text.append(wsText)
            if (catResId != null && CoreUtil.ModCompat.isCreateFamilyNamespace(catResId.namespace)) ins.addStressUnits()
            val modId = (recipeId ?: catResId)?.let { lower(it.namespace).intern() } ?: ""
            return Viewer.searchable(Wrapper(cat, recipe), recipeId, outputs.firstOrNull()?.getDisplayName() ?: categoryName.ifEmpty { "Recipe" }, modId, catResId?.let { lower(it.path).intern() } ?: "", categoryName, ins, outs, wsText, catResId)
        }

        /** Search text for the machines that run a category: its known workstations plus JEI's catalysts. */
        fun catalystText(category: IRecipeCategory<*>, catId: ResourceLocation, jeiRuntime: IJeiRuntime?): String = CATEGORY_CATALYST_TEXT_CACHE.computeIfAbsent(catId) {
            val sb = StringBuilder()
            for (wsId in CoreCatalogCapabilities.INSTANCE.getCapability(catId).availableWorkstations) sb.append(Viewer.idText(wsId))
            if (jeiRuntime != null) {
                for (stack in Converter.catalystItems(jeiRuntime, category)) {
                    sb.append(Viewer.idText(keyOf(stack.item) ?: continue))
                    val name = stack.hoverName.string
                    if (name.isNotEmpty()) sb.append(' ').append(lower(name))
                }
            }
            sb.toString()
        }

        fun clearCaches() {
            STACK_DATA_CACHE.clear()
            CATEGORY_CATALYST_TEXT_CACHE.clear()
        }
    }

    /** Records a JEI recipe's slots, laid out by its category. JEI gets a proxy, so other JEI versions cannot break it. */
    class Layouts(category: IRecipeCategory<Any>, recipe: Any) : IRecipeLayoutBuilder {
        val slots = ArrayList<CollectedSlot>()

        init { try { category.setRecipe(proxy(), recipe, EmptyFocusGroup) } catch (ignored: Throwable) {} }

        object EmptyFocusGroup : IFocusGroup {
            override fun isEmpty() = true
            override fun getAllFocuses(): List<IFocus<*>> = emptyList()
            override fun getFocuses(role: RecipeIngredientRole): Stream<IFocus<*>> = Stream.empty()
            override fun <T> getFocuses(ingredientType: IIngredientType<T>): Stream<IFocus<T>> = Stream.empty()
            override fun <T> getFocuses(ingredientType: IIngredientType<T>, role: RecipeIngredientRole): Stream<IFocus<T>> = Stream.empty()
        }

        class CollectedSlot(role: RecipeIngredientRole?) : IRecipeSlotBuilder {
            @JvmField val role: RecipeIngredientRole = role ?: RecipeIngredientRole.INPUT
            @JvmField val itemStacks = ArrayList<ItemStack>()
            @JvmField val fluidStacks = ArrayList<FluidStack>()

            /** Takes item and fluid stacks, vanilla ingredients and JEI typed ingredients; skips anything empty. */
            fun collect(ing: Any?) {
                when (ing) {
                    is ItemStack -> if (!ing.isEmpty) itemStacks.add(ing)
                    is FluidStack -> if (!ing.isEmpty) fluidStacks.add(ing)
                    is Ingredient -> if (!ing.isEmpty) ing.items?.forEach { collect(it) }
                    is ITypedIngredient<*> -> ing.ingredient.let { if (it is ItemStack || it is FluidStack) collect(it) }
                }
            }

            override fun addItemStack(stack: ItemStack): IRecipeSlotBuilder = apply { collect(stack) }
            override fun addItemStacks(stacks: List<ItemStack>): IRecipeSlotBuilder = addIngredientsUnsafe(stacks)
            override fun addFluidStack(fluid: Fluid?, amount: Long): IRecipeSlotBuilder = addFluidStack(fluid, amount, null)
            override fun addFluidStack(fluid: Fluid?, amount: Long, tag: CompoundTag?): IRecipeSlotBuilder = apply { if (fluid != null && fluid !== Fluids.EMPTY) fluidStacks.add(FluidStack(fluid, max(1L, amount).toInt()).also { if (tag != null) it.tag = tag }) }
            override fun addIngredients(ingredient: Ingredient): IRecipeSlotBuilder = apply { collect(ingredient) }
            override fun <I> addIngredients(ingredientType: IIngredientType<I>, ingredients: List<I?>): IRecipeSlotBuilder = addIngredientsUnsafe(ingredients)
            override fun <I> addIngredient(ingredientType: IIngredientType<I>, ingredient: I): IRecipeSlotBuilder = apply { collect(ingredient) }
            override fun addIngredientsUnsafe(ingredients: List<*>?): IRecipeSlotBuilder = apply { ingredients?.forEach { collect(it) } }
            override fun setBackground(background: IDrawable, xOffset: Int, yOffset: Int): IRecipeSlotBuilder = this
            override fun setOverlay(overlay: IDrawable, xOffset: Int, yOffset: Int): IRecipeSlotBuilder = this
            override fun setFluidRenderer(capacity: Long, showCapacity: Boolean, width: Int, height: Int): IRecipeSlotBuilder = this
            override fun <I> setCustomRenderer(ingredientType: IIngredientType<I>, ingredientRenderer: IIngredientRenderer<I>): IRecipeSlotBuilder = this
            override fun addTooltipCallback(tooltipCallback: IRecipeSlotTooltipCallback): IRecipeSlotBuilder = this
            override fun setSlotName(slotName: String): IRecipeSlotBuilder = this
        }

        fun newSlot(role: RecipeIngredientRole?) = CollectedSlot(role).also { slots.add(it) }
        override fun addSlot(role: RecipeIngredientRole, x: Int, y: Int): IRecipeSlotBuilder = newSlot(role)
        override fun addInvisibleIngredients(role: RecipeIngredientRole): IIngredientAcceptor<*> = newSlot(role)
        override fun moveRecipeTransferButton(x: Int, y: Int) {}
        override fun setShapeless() {}
        override fun setShapeless(x: Int, y: Int) {}
        override fun createFocusLink(vararg acceptors: IIngredientAcceptor<*>) {}

        /** One stack per slot (first fluid, else first item), the rest as alternatives. */
        fun extract(side: Side) = slots.filter { if (side == Side.OUTPUT) it.role == RecipeIngredientRole.OUTPUT else it.role == RecipeIngredientRole.INPUT || it.role == RecipeIngredientRole.CATALYST }.mapNotNull { slot ->
            val fs = slot.fluidStacks.firstOrNull()
            when {
                fs != null -> keyOf(fs.fluid)?.let { id -> CoreModelRecipe.Stack.fluid(id, Converter.displayName(fs.displayName, id), fs.amount.toDouble()).also { stack -> slot.fluidStacks.drop(1).forEach { addUnique(stack.alternatives, keyOf(it.fluid)) } } }
                slot.itemStacks.isNotEmpty() -> Converter.itemStack(slot.itemStacks, slot.itemStacks[0].count.toDouble())
                else -> null
            }
        }

        /** A builder forwarding to this collector, with harmless defaults for methods it lacks. */
        fun proxy(): IRecipeLayoutBuilder = try {
            Proxy.newProxyInstance(IRecipeLayoutBuilder::class.java.classLoader, arrayOf(IRecipeLayoutBuilder::class.java)) { _, method, args ->
                val name = method.name
                if (name == "addSlot" || name == "addInputSlot" || name == "addOutputSlot" || name == "addSlotToWidget") slotProxy(newSlot(slotRole(name, args)))
                else try { Layouts::class.java.getMethod(name, *method.parameterTypes).invoke(this, *(args ?: arrayOf())).let { if (it is CollectedSlot) slotProxy(it) else it } } catch (e: NoSuchMethodException) {
                    val ret = method.returnType
                    when {
                        IRecipeSlotBuilder::class.java.isAssignableFrom(ret) || IIngredientAcceptor::class.java.isAssignableFrom(ret) -> slotProxy(newSlot(RecipeIngredientRole.INPUT))
                        ret == Boolean::class.javaPrimitiveType -> false
                        ret == Int::class.javaPrimitiveType -> 0
                        else -> null
                    }
                }
            } as IRecipeLayoutBuilder
        } catch (t: Throwable) { this }

        fun slotProxy(slot: CollectedSlot): IRecipeSlotBuilder = try {
            Proxy.newProxyInstance(IRecipeSlotBuilder::class.java.classLoader, arrayOf(IRecipeSlotBuilder::class.java)) { proxy, method, args ->
                try { CollectedSlot::class.java.getMethod(method.name, *method.parameterTypes).invoke(slot, *(args ?: arrayOf())).let { if (it === slot) proxy else it } } catch (e: NoSuchMethodException) {
                    val ret = method.returnType
                    when {
                        IRecipeSlotBuilder::class.java.isAssignableFrom(ret) || IIngredientAcceptor::class.java.isAssignableFrom(ret) || ret.name.endsWith("IPlaceable") || ret.isAssignableFrom(proxy.javaClass) -> proxy
                        ret == Int::class.javaPrimitiveType -> 16
                        ret == Boolean::class.javaPrimitiveType -> false
                        else -> null
                    }
                }
            } as IRecipeSlotBuilder
        } catch (t: Throwable) { slot }

        /** Role of a slot added by an addSlot-like method: a role argument, else output for addOutputSlot, else input. */
        fun slotRole(methodName: String, args: Array<out Any?>?) = args?.lastOrNull { it is RecipeIngredientRole } as RecipeIngredientRole? ?: if (methodName == "addOutputSlot") RecipeIngredientRole.OUTPUT else RecipeIngredientRole.INPUT
    }

    /** Turns a JEI recipe into a board node. */
    object Converter {
        val VANILLA_CATEGORY_ICON_FALLBACKS = mapOf("smelting" to "furnace", "blasting" to "blast_furnace", "smoking" to "smoker", "crafting" to "crafting_table", "stonecutting" to "stonecutter", "smithing" to "smithing_table", "brewing" to "brewing_stand", "campfire_cooking" to "campfire", "anvil" to "anvil").entries.associate { id("minecraft:" + it.key) to id("minecraft:" + it.value) }
        fun categoryId(category: IRecipeCategory<*>): ResourceLocation? = category.recipeType?.uid
        fun title(category: IRecipeCategory<*>) = (try { category.title?.string } catch (ignored: Throwable) { null }) ?: ""
        fun isGT(recipe: Any, catId: ResourceLocation?) = CompatGregtechRecipes.Handler.isGTRecipe(recipe) || (catId != null && CompatGregtechRecipes.Handler.isGTCategoryNamespace(catId.namespace))

        @JvmStatic @Suppress("UNCHECKED_CAST")
        fun convert(wrapper: Wrapper<*>?): CoreModelNode? {
            if (wrapper == null) return null
            val recipe = wrapper.recipe ?: return null
            val category = wrapper.category as IRecipeCategory<Any>
            val catId = categoryId(category)
            val catName = title(category).ifEmpty { catId?.let { formatName(it.path) } ?: "" }
            val collector = Layouts(category, recipe)
            val inputs = ArrayList<CoreModelRecipe.Stack>()
            val outputs = ArrayList<CoreModelRecipe.Stack>()
            val isGT = isGT(recipe, catId)
            val details = CoreModelRecipe.Details()
            if (isGT) {
                CompatGregtechRecipes.Details.extractGTRecipeDetails(recipe, details)
                CompatGregtechRecipes.Handler.adaptRecipeDetails(null, recipe, details)
                CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, "inputs")?.let { inputs.addAll(it) }
                CompatGregtechRecipes.Ingredients.extractTickIngredients(recipe, "tickInputs", details.durationTicks)?.let { inputs.addAll(it) }
                CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, "outputs")?.let { outputs.addAll(it) }
                CompatGregtechRecipes.Ingredients.extractTickIngredients(recipe, "tickOutputs", details.durationTicks)?.let { outputs.addAll(it) }
            }
            if (inputs.isEmpty()) inputs.addAll(collector.extract(Side.INPUT))
            if (outputs.isEmpty()) outputs.addAll(collector.extract(Side.OUTPUT))
            if (isGT) {
                // GregTech chances onto matching stacks: same slot first, else the first unused stack with the same id.
                for ((list, key) in listOf(inputs to "inputs", outputs to "outputs")) {
                    val gt = CompatGregtechRecipes.Ingredients.extractGTRecipeContents(recipe, key) ?: continue
                    val used = BooleanArray(gt.size)
                    list.forEachIndexed { i, stack -> Viewer.applySlotChance(stack, i, gt, used) }
                }
            }
            if (inputs.isEmpty() || outputs.isEmpty()) extractVanillaRecipeContents(recipe, inputs, outputs)
            val ns = catId?.namespace
            when {
                isGT -> {}
                CoreUtil.ModCompat.isThermalLoaded() && ns == "thermal" -> CompatThermal.Recipes.adaptRecipeDetails(null, recipe, details)
                CoreUtil.ModCompat.isCreateLoaded() && ns != null && ns != "create_new_age" && CoreUtil.ModCompat.isCreateFamilyNamespace(ns) -> CompatCreate.Recipes.adaptRecipeDetails(null, recipe, details)
                CoreUtil.ModCompat.isCreateNewAgeLoaded() && ns == CompatNewAge.Recipes.MOD_ID -> CompatNewAge.Recipes.adaptRecipeDetails(null, recipe, details)
            }
            if (ns == "systeams") CoreMods.getAdapterForModId("systeams").adaptRecipeDetails(null, recipe, details)
            // Furnace-type recipes take their cooking time; crafting and stonecutting are instant. None use power.
            val vanillaTicks = when {
                recipe is AbstractCookingRecipe -> recipe.cookingTime.toDouble()
                catId == null -> null
                CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(catId) -> 200.0
                catId == id("minecraft:crafting") || catId == id("minecraft:stonecutting") -> 0.0
                else -> null
            }
            if (vanillaTicks != null) {
                details.durationTicks = vanillaTicks
                details.eut = 0.0
                details.energyType = CoreModelTypes.Energy.NONE
            }
            if (details.overrideOutputs == Toggle.ON && details.customOutputs.isNotEmpty()) {
                outputs.clear()
                outputs.addAll(details.customOutputs)
            }
            inputs.addAll(details.extraInputs)
            val inputItemName = (inputs.firstOrNull() ?: outputs.firstOrNull())?.getDisplayName()
            val node = CoreModelNode.create(catId, if (catName.isEmpty()) (if (inputItemName != null) "$inputItemName Recipe" else "Recipe") else if (inputItemName != null) "$catName ($inputItemName)" else catName, details.durationTicks, details.eut, details.tier)
            node.setGenerator(details.powerFlow)
            if (details.energyType != CoreModelTypes.Energy.ELECTRIC_EU) node.energyType = details.energyType
            val workstations = node.availableWorkstations
            workstations.clear()
            if (catId != null) {
                node.recipeCategoryId = catId
                val cap = CoreCatalogCapabilities.INSTANCE.getCapability(catId)
                if (cap.availableWorkstations.isNotEmpty()) {
                    workstations.addAll(cap.availableWorkstations)
                    if (cap.hasMultiblockOption == Toggle.ON && cap.hasSingleblockOption == Toggle.OFF) {
                        node.setMultiblock(Build.MULTIBLOCK)
                        workstations.removeIf { !CoreCatalogMultiblocks.isMultiblock(it) }
                    }
                }
            }
            val runtime = ViewerJeiAdapter.jeiRuntime
            if (runtime != null && category.recipeType != null) { for (stack in catalystItems(runtime, category)) addUnique(workstations, keyOf(stack.item)) }
            if (recipe is Recipe<*>) {
                try {
                    val toast = recipe.toastSymbol
                    if (!blank(toast)) addUnique(workstations, keyOf(toast.item))
                } catch (ignored: Throwable) {}
            }
            val icon = when {
                workstations.isNotEmpty() -> {
                    val tieredWs = if (node.isMultiblock) null else node.getWorkstationForTier(CoreMods.getAdapterForNode(node).sanitizeTargetTier(node, details.tier))
                    if (tieredWs != null && (workstations.contains(tieredWs) || ForgeRegistries.ITEMS.containsKey(tieredWs))) tieredWs else workstations.firstOrNull { !CoreCatalogMultiblocks.isMultiblock(it) } ?: workstations[0]
                }
                catId != null -> if (ForgeRegistries.ITEMS.containsKey(catId)) catId else VANILLA_CATEGORY_ICON_FALLBACKS[catId] ?: catId
                else -> null
            }
            if (icon != null) {
                node.machineIcon = icon
                if (!workstations.contains(icon)) workstations.add(0, icon)
            }
            if (workstations.isNotEmpty() && workstations.all { CoreCatalogMultiblocks.isMultiblock(it) }) {
                node.setMultiblock(Build.MULTIBLOCK)
                Viewer.usePreferredMultiblockIcon(node)
            }
            Viewer.applyRecipeProperties(node, recipe, catId, details)
            if (details.circuitNumber >= 0) node.circuitNumber = details.circuitNumber
            if (node.isFusion) {
                node.setMultiblock(Build.MULTIBLOCK)
                node.targetTier = node.minFusionVoltageTier
                Viewer.usePreferredMultiblockIcon(node)
            }
            for (input in inputs) { if (input?.id != null && !CoreUtil.RecipeConversion.isIgnoredInput(input.id, input.chance)) node.addInput(input) }
            for (out in outputs) { if (out?.id != null && !CoreUtil.RecipeConversion.isDummyConditionMarker(out.id)) node.addOutput(out) }
            Viewer.installCoilAndReflector(node)
            Viewer.finishNode(node)
            return node
        }

        /** Fills whichever of the lists is empty from a plain Minecraft recipe (smelting, crafting, stonecutting...). */
        fun extractVanillaRecipeContents(recipe: Any, inputs: MutableList<CoreModelRecipe.Stack>, outputs: MutableList<CoreModelRecipe.Stack>) {
            if (recipe !is Recipe<*>) return
            try {
                if (inputs.isEmpty()) {
                    for (ing in recipe.ingredients) {
                        if (ing == null || ing.isEmpty) continue
                        val items = ing.items
                        if (items.isNullOrEmpty()) continue
                        itemStack(items.asList(), max(1, items[0].count).toDouble())?.let { inputs.add(it) }
                    }
                }
                if (outputs.isEmpty()) {
                    val result = resultItem(recipe)
                    if (!result.isEmpty) itemStack(listOf(result), max(1, result.count).toDouble())?.let { outputs.add(it) }
                }
            } catch (ignored: Throwable) {}
        }

        /** The recipe's result for this world's registries, else the empty ones, else an old getResultItem() without them. */
        fun resultItem(recipe: Recipe<*>): ItemStack {
            try { Minecraft.getInstance().level?.let { level -> recipe.getResultItem(level.registryAccess()).let { if (!it.isEmpty) return it } } } catch (ignored: Throwable) {}
            try { recipe.getResultItem(RegistryAccess.EMPTY).let { if (!it.isEmpty) return it } } catch (ignored: Throwable) {}
            return CoreUtil.Reflect.call(recipe, "getResultItem") as? ItemStack ?: ItemStack.EMPTY
        }

        /** A stack for the first item, with the others as alternatives; null if the item has no id. */
        fun itemStack(items: List<ItemStack>, amount: Double): CoreModelRecipe.Stack? {
            val primary = items[0]
            val id = keyOf(primary.item) ?: return null
            return CoreModelRecipe.Stack.item(id, displayName(primary.hoverName, id), amount).also { stack -> items.drop(1).forEach { addUnique(stack.alternatives, keyOf(it.item)) } }
        }

        fun displayName(name: Component, id: ResourceLocation) = name.string.ifEmpty { formatName(id.path) }

        /** The item catalysts JEI lists for a category (the machines that run it). */
        fun catalystItems(runtime: IJeiRuntime, category: IRecipeCategory<*>): List<ItemStack> {
            val items = ArrayList<ItemStack>()
            try {
                for (typed in (runtime.recipeManager.createRecipeCatalystLookup(category.recipeType) ?: return items).get().toList()) {
                    if (typed == null) continue
                    val stack = typed.itemStack.orElse(ItemStack.EMPTY).let { if (it.isEmpty) typed.ingredient as? ItemStack ?: it else it }
                    if (!stack.isEmpty) items.add(stack)
                }
            } catch (ignored: Throwable) {}
            return items
        }

        /** "some_item-name" → "Some Item Name". */
        fun formatName(path: String) = path.split(Regex("[_\\-\\s]+")).filter { it.isNotEmpty() }.joinToString(" ") { it[0].uppercaseChar() + it.substring(1) }
    }
}
