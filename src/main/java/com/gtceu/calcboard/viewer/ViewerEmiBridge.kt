package com.gtceu.calcboard.viewer
import com.gtceu.calcboard.core.*
import dev.emi.emi.api.EmiApi
import dev.emi.emi.api.recipe.EmiRecipe
import dev.emi.emi.api.stack.EmiStack
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.function.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*


/** EMI catalog scans for CoreMods.ViewerBridge. Loaded by name: touch EMI only when loaded. */
object ViewerEmiBridge : CoreMods.ViewerBridge {
    val ITEM_NAME_CACHE: MutableMap<Item, String> = ConcurrentHashMap()
    @JvmStatic fun getInstance() = this
    override fun invalidateTextCaches() { ITEM_NAME_CACHE.clear() }
    override val viewerId = "emi"
    override val isAvailable get() = ModCompat.isEmiLoaded()
    override val isRecipeBakingComplete get() = ViewerEmi.Lifecycle.isEmiRecipeBakingComplete()
    fun ready() = isAvailable && isRecipeBakingComplete

    /** Recipes in EMI's multiblock preview categories (GregTech's "multiblock_info" and the like). */
    fun forEachMultiblockRecipe(action: (EmiRecipe) -> Unit) {
        try {
            val rm = EmiApi.getRecipeManager() ?: return
            for (cat in rm.categories ?: return) {
                if (cat?.id == null || !lower(cat.id.path).contains("multiblock")) continue
                for (r in rm.getRecipes(cat) ?: continue) { if (r != null) action(r) }
            }
        } catch (ignored: Throwable) {}
    }

    override fun discoverMultiblockStructures(consumer: Consumer<CoreCatalogParts.StructureDef>) {
        if (!isAvailable) return
        if (!isRecipeBakingComplete) {
            ViewerEmi.Lifecycle.runWhenEmiReady { discoverMultiblockStructures(consumer) }
            return
        }
        forEachMultiblockRecipe { recipe -> parseStructure(recipe)?.let { consumer.accept(it) } }
    }

    fun parseStructure(recipe: EmiRecipe): CoreCatalogParts.StructureDef? {
        val (controllerId, controllerName) = resolveController(recipe) ?: return null
        val hasName = controllerName.isNotBlank()
        // The first stack of each input is one part; the controller goes first.
        val slotCounts = CoreCatalogParts.Structures.StructureSlotCounts()
        val parts = ArrayList<CoreCatalogParts.StructurePart>()
        for (ing in recipe.inputs) {
            if (ing == null) continue
            for (stack in ing.emiStacks) {
                val itemStack = stack?.itemStack ?: continue
                if (itemStack.isEmpty) continue
                val itemId = keyOf(itemStack.item) ?: continue
                val amount = Math.max(1, stack.amount.toInt())
                val name = ITEM_NAME_CACHE.computeIfAbsent(itemStack.item) { itemStack.hoverName.string }
                val category = CoreMods.classifyBOMPart(itemId)
                CoreMods.accumulateStructureSlots(itemId, category, amount, slotCounts)
                if (itemId != controllerId) parts.add(CoreCatalogParts.StructurePart(itemId, name, amount, category))
                break
            }
        }
        parts.add(0, CoreCatalogParts.StructurePart(controllerId, if (hasName) controllerName else controllerId.path, 1, CoreCatalogParts.Category.CONTROLLER))
        val candidateBlocks = HashSet<ResourceLocation>()
        var isSteam = CoreCatalogMultiblocks.isSteamMultiblock(controllerId) || controllerId.path.startsWith("steam_")
        for (p in parts) {
            val itemId = p.itemId ?: continue
            candidateBlocks.add(itemId)
            val path = lower(itemId.path)
            if (listOf("steam_import_", "steam_export_", "steam_input_", "steam_output_").any { path.startsWith(it) } || path == "steam_bus"
                || path == "steam_hatch") {
                isSteam = true
            }
        }
        // Coils only count on machines that take coils; elsewhere they are plain casings.
        if (!CoreCatalogMultiblocks.isCoilMultiblock(controllerId)) {
            slotCounts.coilSlots = 0
            parts.replaceAll {
                if (it.category == CoreCatalogParts.Category.COIL) {
                    CoreCatalogParts.StructurePart(it.itemId, it.displayName, it.amount, CoreCatalogParts.Category.CASING)
                }
                else it
            }
        }
        val abilities = HashSet<String>()
        for ((count, ability) in listOf(slotCounts.inputBusSlots to "IMPORT_ITEMS", slotCounts.outputBusSlots to "EXPORT_ITEMS",
            slotCounts.inputHatchSlots to "IMPORT_FLUIDS", slotCounts.outputHatchSlots to "EXPORT_FLUIDS")) {
            if (count > 0 || !isSteam) abilities.add(if (isSteam) "STEAM_$ability" else ability)
        }
        if (!isSteam) {
            abilities.add("INPUT_ENERGY")
            abilities.add("MAINTENANCE")
        }
        if (slotCounts.coilSlots > 0) abilities.add("HEATING_COILS")
        return CoreCatalogParts.StructureDef(controllerId, if (hasName) controllerName else RecipeConversion.formatName(controllerId.path), parts,
            slotCounts.coilSlots, slotCounts.energyHatchSlots, slotCounts.inputBusSlots, slotCounts.outputBusSlots, slotCounts.inputHatchSlots,
            slotCounts.outputHatchSlots, slotCounts.maintenanceSlots, Collections.unmodifiableSet(abilities), Collections.unmodifiableSet(candidateBlocks))
    }

    /** The controller's id and name: the recipe's output item, else from its id ("gtceu:multiblock/ebf" gives "gtceu:ebf"). */
    fun resolveController(recipe: EmiRecipe): Pair<ResourceLocation, String>? {
        recipe.outputs.firstOrNull()?.itemStack?.takeIf { !blank(it) }?.let { stack ->
            keyOf(stack.item)?.let { return it to ITEM_NAME_CACHE.computeIfAbsent(stack.item) { itm -> itm.description.string } }
        }
        val recipeId = recipe.id ?: return null
        if (!recipeId.path.contains("/")) return recipeId to RecipeConversion.formatName(recipeId.path)
        val machineName = recipeId.path.substringAfterLast('/')
        return id(recipeId.namespace + ":" + machineName)?.let { it to RecipeConversion.formatName(machineName) }
    }

    override fun discoverCategoryWorkstations(workstationConsumer: BiConsumer<ResourceLocation, ResourceLocation>) {
        if (!ready()) return
        try {
            val rm = EmiApi.getRecipeManager() ?: return
            for (category in rm.categories ?: return) {
                if (category?.id == null) continue
                for (ingredient in rm.getWorkstations(category) ?: continue) {
                    for (stack in ingredient?.emiStacks ?: continue) {
                        if (stack != null && !stack.isEmpty && stack.id != null) workstationConsumer.accept(category.id, stack.id)
                    }
                }
            }
        } catch (ignored: Throwable) {}
    }

    override fun discoverRecipeOutputs(outputConsumer: Consumer<ItemStack>) {
        if (!ready()) return
        try {
            EmiApi.getRecipeManager()?.recipes?.forEach { if (it != null) addOutputs(it.outputs) { stack -> outputConsumer.accept(stack) } }
        } catch (ignored: Throwable) {}
    }

    override fun extractRecipeOutputs(recipe: Any?, outputs: MutableList<ItemStack>): Boolean {
        addOutputs(when (recipe) { is EmiRecipe -> recipe.outputs; is EmiStack -> listOf(recipe); else -> return false }) { outputs.add(it) }
        return true
    }

    /** Item outputs as ItemStacks, carrying the EMI stack's NBT when the ItemStack has none. */
    fun addOutputs(stacks: List<EmiStack?>?, consumer: (ItemStack) -> Unit) {
        for (es in stacks ?: return) {
            if (es == null || es.isEmpty) continue
            val stack = es.itemStack
            if (blank(stack)) continue
            consumer(if (!stack.hasTag() && es.nbt != null) stack.copy().apply { tag = es.nbt.copy() } else stack)
        }
    }

    override fun discoverMultiblockControllers(controllerConsumer: Consumer<ResourceLocation>) {
        if (!ready()) return
        forEachMultiblockRecipe { recipe ->
            val recipeId = recipe.id
            val controllerId = (when { recipeId == null -> null; recipeId.path.contains("/") -> id(recipeId.namespace + ":" + recipeId.path.substringAfterLast('/')); else -> recipeId }) ?: recipe.outputs?.firstNotNullOfOrNull { it?.id }
            if (controllerId != null) controllerConsumer.accept(controllerId)
        }
    }

    override fun findMachineIcon(recipe: Any?) = (recipe as? EmiRecipe)?.let { ViewerEmi.Converter.findMachineIcon(it) }
    override fun findAllWorkstations(recipe: Any?): List<ResourceLocation> =
        (recipe as? EmiRecipe)?.let { ViewerEmi.Converter.findAllWorkstations(it) } ?: listOf()
}
