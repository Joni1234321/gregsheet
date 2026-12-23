package com.gregsheet.compat
import com.gregtechceu.gtceu.api.registry.GTRegistries
import com.gregsheet.core.*
import com.gregsheet.core.CoreModelRecipe.CompoundBuilder
import dev.emi.emi.api.recipe.EmiRecipe
import dev.emi.emi.api.stack.EmiStack
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.valueproviders.IntProvider
import net.minecraft.world.item.BucketItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.registries.ForgeRegistries
object CompatGregtechRecipes {
    // GregTech is read by reflection, so its members are looked up by name. Only the first of the names the object
    // has is used, even when it gives null.
    /** The first of these methods the object has, else the first of these fields; null if none. */
    fun member(target: Any, methods: Array<out String>, vararg fields: String): Any? {
        for (name in methods) { if (Reflect.method(target.javaClass, name) != null) return Reflect.call(target, name) }
        for (name in fields) { if (Reflect.field(target.javaClass, name) != null) return Reflect.get(target, name) }
        return null
    }

    fun callFirst(target: Any, vararg methods: String) = member(target, methods)
    fun getFirst(target: Any, vararg fields: String) = member(target, arrayOf(), *fields)

    /** Handles GTCEu recipe reflection and detail extraction (EUt, duration, voltage tier, ebf temp, steam boilers). */
    object Handler {
        const val GT_RECIPE_CLASS_NAME = "com.gregtechceu.gtceu.api.recipe.GTRecipe"
        val RECIPE_BACKING_FIELDS = arrayOf("recipe", "gtRecipe", "backingRecipe", "backing", "originalRecipe", "delegate", "value")
        val GT_SHAPE_CACHE: ClassValue<Boolean> = object : ClassValue<Boolean>() { override fun computeValue(type: Class<*>) = computeGTRecipeShape(type) }
        fun isGTCategoryNamespace(namespace: String) = namespace.lowercase() in listOf("gtceu", "start_core", "gtceu_start", "start", "star_technology")
        fun isGTRecipe(backing: Any?) = matchesGTRecipeShape(unwrapRecipe(backing))
        /** A recipe category's path to the id path and name of the machine it belongs to: Ore Grinding and Part Grinding are the Macerator's. */
        val machineOfCategory: Map<String, Pair<String, String>> by lazy {
            GTRegistries.RECIPE_CATEGORIES.associate {
                it.registryKey.path to (it.recipeType.registryName.path to text(it.recipeType.registryName.toLanguageKey()))
            }
        }
        fun readRecipeTypeId(recipe: Any?) = CoreCatalogMultiblocks.extractRecipeTypeId(Reflect.get(recipe, "recipeType"))

        fun extractRecipeCategoryId(emiRecipeObj: Any?, backing: Any?): ResourceLocation? {
            if (ModCompat.isEmiLoaded()) EmiGTCEuHelper.getCategoryId(emiRecipeObj)?.let { return it }
            return readRecipeTypeId(unwrapRecipe(backing ?: emiRecipeObj))
        }

        fun adaptRecipeDetails(emiRecipeObj: Any?, rawBacking: Any?, details: CoreModelRecipe.Details): Boolean {
            val backing = unwrapRecipe(rawBacking)
            val emi = ModCompat.isEmiLoaded()
            val catId = if (emi) EmiGTCEuHelper.getCategoryId(emiRecipeObj) else null
            val recipeTypeId = if (isGTRecipe(backing)) readRecipeTypeId(backing) else null
            if (backing == null && (catId == null || !isGTCategoryNamespace(catId.namespace))) return false
            val isGTBoiler = CompatGregtechPower.Boilers.isBoilerCategory(catId) || CompatGregtechPower.Boilers.isBoilerCategory(recipeTypeId)
                || (emi && EmiGTCEuHelper.hasCategoryOrId(emiRecipeObj) { CompatGregtechPower.Boilers.isBoilerCategory(it) })
            if (!isGTBoiler) {
                if (backing == null) return false
                Details.extractGTRecipeDetails(backing, details)
                return true
            }
            // GregTech boilers make steam from water at a fixed rate: no EU, the steam and water are worked out here.
            if (backing != null) Details.extractGTRecipeDetails(backing, details)
            details.energyType = Energy.HEAT_OR_SELF
            details.powerFlow = PowerFlow.CONSUMER
            details.eut = 0.0
            details.tier = Voltage.ULV
            val isLiquidFuel = isLiquidFuelGTRecipe(backing) || (emi && EmiGTCEuHelper.isLiquidFuel(emiRecipeObj))
            val isLargeBoiler = CompatGregtechPower.Boilers.isLargeBoilerCategory(catId) || CompatGregtechPower.Boilers.isLargeBoilerCategory(recipeTypeId)
                || (emi && EmiGTCEuHelper.hasCategoryOrId(emiRecipeObj) { CompatGregtechPower.Boilers.isLargeBoilerCategory(it) })
            val totalSteam = (when { isLargeBoiler -> 800.0; isLiquidFuel -> 15.0; else -> 6.0 }) * maxOf(1.0, details.durationTicks)
            details.overrideOutputs = ON
            details.customOutputs.clear()
            details.customOutputs.add(Stack.fluid(id("gtceu:steam"), "Steam", totalSteam))
            if (emi) EmiGTCEuHelper.enrichBucketOutputs(emiRecipeObj, details)
            details.extraInputs.add(Stack.fluid(id("minecraft:water"), "Water", totalSteam / 160.0))
            return true
        }

        fun isLiquidFuelGTRecipe(backing: Any?): Boolean {
            if ((Reflect.get(backing, "inputs") as? Map<*,
                *>)?.keys?.any { it != null && (it.javaClass.simpleName == "FluidRecipeCapability" || it.toString().equals("fluid", ignoreCase = true)) } == true) {
                return true
            }
            return Ingredients.extractGTRecipeContents(backing, "inputs").any { it.isFluid }
        }

        fun findMatchingTickIngredient(tickIngredients: List<Stack>, target: Stack) = if (target.id == null) null
            else tickIngredients.firstOrNull { target.id == it.id && target.isFluid == it.isFluid }

        /** Follows non-static wrapper fields (up to 8 deep) to the GregTech recipe inside; the object itself if there is none. */
        fun unwrapRecipe(backing: Any?): Any? {
            if (backing == null) return null
            var cur: Any = backing
            val visited: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())
            for (i in 0 until 8) {
                if (!visited.add(cur)) break
                if (matchesGTRecipeShape(cur)) return cur
                cur = RECIPE_BACKING_FIELDS.firstNotNullOfOrNull { name -> Reflect.field(cur.javaClass,
                    name)?.takeIf { !Modifier.isStatic(it.modifiers) }?.let { Reflect.get(cur, name) }?.takeIf { it !== cur } } ?: break
            }
            return backing
        }

        fun matchesGTRecipeShape(candidate: Any?) = candidate != null && GT_SHAPE_CACHE.get(candidate.javaClass)

        /** A GTRecipe subclass, or a class with GTRecipe's fields, or one with a duration and an EU/t getter. */
        fun computeGTRecipeShape(type: Class<*>): Boolean {
            if (generateSequence<Class<*>>(type) { it.superclass }.takeWhile { it != Any::class.java }.any { it.name == GT_RECIPE_CLASS_NAME }) return true
            if (listOf("recipeType", "duration", "inputs", "outputs", "tickInputs", "tickOutputs").all { hasField(type, it) }) return true
            val hasDuration = hasField(type, "duration") || hasField(type, "durationTicks") || hasMethod(type, "getDuration", "duration", "getDurationTicks")
            return hasDuration && hasMethod(type, "getInputEUt", "getOutputEUt", "inputEUt", "outputEUt")
        }

        fun hasMethod(type: Class<*>, vararg names: String) = names.any { Reflect.method(type, it) != null }
        fun hasField(type: Class<*>, fieldName: String) = Reflect.field(type, fieldName) != null

        object EmiGTCEuHelper {
            fun getCategoryId(emiRecipeObj: Any?) = (emiRecipeObj as? EmiRecipe)?.category?.id

            fun hasCategoryOrId(emiRecipeObj: Any?, test: (ResourceLocation?) -> Boolean): Boolean {
                val er = emiRecipeObj as? EmiRecipe ?: return false
                return (er.category != null && test(er.category.id)) || (er.id != null && test(er.id))
            }

            fun inputStacks(emiRecipeObj: Any?): List<EmiStack?> = (emiRecipeObj as? EmiRecipe)?.inputs?.flatMap { it?.emiStacks ?: listOf() } ?: listOf()

            fun isLiquidFuel(emiRecipeObj: Any?) = inputStacks(emiRecipeObj).any { st ->
                if (st == null) return@any false
                val key = st.key
                key is Fluid || (key != null && key.javaClass.simpleName.endsWith("Fluid")) || (st.id != null && ForgeRegistries.FLUIDS.containsKey(st.id))
                    || (st.itemStack?.item as? BucketItem)?.fluid?.let { it !== Fluids.EMPTY } == true
            }

            /** A boiler burning fuel from a bucket gives the empty bucket back. */
            fun enrichBucketOutputs(emiRecipeObj: Any?, details: CoreModelRecipe.Details) {
                if (inputStacks(emiRecipeObj).any { it?.id?.path?.endsWith("_bucket") == true }) {
                    details.customOutputs.add(Stack.item(id("minecraft:bucket"), "Bucket", 1.0))
                }
            }
        }
    }

    /** Parses and extracts ingredient stacks and contents from GTCEu recipes. */
    object Ingredients {
        /** [fieldName] is one of inputs, outputs, tickInputs and tickOutputs. */
        fun extractGTRecipeContents(gtRecipe: Any?, fieldName: String): List<Stack> {
            val result = ArrayList<Stack>()
            val unwrapped = Handler.unwrapRecipe(gtRecipe) ?: return result
            // The content map sits on the recipe, or on its data object.
            val map = findMapOnObject(unwrapped, fieldName) ?: member(unwrapped, arrayOf("data", "getData", "getRecipeData"), "data", "recipeData",
                "mRecipeData")
                ?.takeIf { it !== unwrapped }?.let { findMapOnObject(it, fieldName) } ?: return result
            val side = if (fieldName.lowercase().contains("input")) Side.INPUT else Side.OUTPUT
            for (contentList in map.values) {
                for (contentObj in contentList as? List<*> ?: continue) {
                    val stack = parseGTContent(contentObj)
                    if (stack == null || stack.id == null) continue
                    if (side == Side.INPUT && RecipeConversion.isIgnoredInput(stack.id, stack.chance)) continue
                    if (side == Side.OUTPUT && RecipeConversion.isDummyConditionMarker(stack.id)) continue
                    result.add(stack)
                }
            }
            return result
        }

        /** The content map, from a getter ("inputs", "getInputs", "getInputsContents"...) or else the field. */
        fun findMapOnObject(target: Any, fieldName: String): Map<*, *>? {
            val cap = fieldName.replaceFirstChar { it.uppercaseChar() }
            return member(target, arrayOf(fieldName, "get$cap", "get${cap}Contents", fieldName + "Contents"), fieldName) as? Map<*, *>
        }

        /** Per-tick contents (fluids) added up over a run at the recipe's own speed. */
        fun extractTickIngredients(backing: Any?, fieldName: String, durationTicks: Double) = maxOf(1.0, durationTicks).let { ticks ->
            extractGTRecipeContents(backing, fieldName).map { it.withAmount(it.amount * ticks).apply { perTicks = ticks } }
        }

        fun parseGTContent(contentObj: Any?): Stack? {
            if (contentObj == null) return null
            val inner = member(contentObj,
                arrayOf("content", "getContent", "getInner", "getStack", "getItems", "getItemStack", "getFluid", "getIngredient", "inner"), "content", "inner",
                "stack", "itemStack", "ingredient", "fluid") ?: contentObj
            // GregTech's Content gives the chance and its per-tier boost out of maxChance (usually 10000).
            val maxChance = maxOf(1.0, readNumber(contentObj, "maxChance", 10000.0, "maxChance", "getMaxChance"))
            val chance = clamp(readNumber(contentObj, "chance", maxChance, "chance", "getChance") / maxChance, 0.0, 1.0)
            val tierChanceBoost = readNumber(contentObj, "tierChanceBoost", 0.0, "tierChanceBoost", "getTierChanceBoost", "tierBoost") / maxChance
            // The chance has always gone through a float here, so it keeps that rounding.
            val stack = convertToIngredientStack(inner, chance.toFloat().toDouble())
            if (stack != null && Math.abs(tierChanceBoost) > 0.00001) stack.tierChanceBoost = tierChanceBoost
            return stack
        }

        /** A number from the field, else from the first method; [fallback] if neither. */
        fun readNumber(target: Any, field: String, fallback: Double, vararg methods: String) =
            ((if (Reflect.field(target.javaClass, field) != null) Reflect.get(target, field) else member(target, methods)) as? Number)?.toDouble() ?: fallback

        fun convertToIngredientStack(inner: Any, chance: Double): Stack? {
            // "12 to 16" of something counts as 14. Its items are not asked for: that rolls a number, and none at all when it rolls 0.
            (Reflect.call(inner, "getCountProvider") as? IntProvider)?.let { range ->
                return convertToIngredientStack(Reflect.call(inner, "getInner")!!, chance)?.withAmount((range.minValue + range.maxValue) / 2.0)
            }
            if (inner is ItemStack) return if (inner.isEmpty) null else Stack.item(keyOf(inner.item), inner.hoverName.string, inner.count.toDouble(), chance)
            if (inner is FluidStack) return if (inner.isEmpty) null
                else Stack.fluid(keyOf(inner.fluid), inner.displayName.string, inner.amount.toDouble(), chance)
            if (inner is Ingredient) {
                val items = inner.items
                if (items == null || items.isEmpty() || items[0].isEmpty) return null
                val first = items[0]
                val stack = Stack.item(keyOf(first.item), first.hoverName.string, ((Reflect.call(inner, "getAmount") as? Number)?.toLong() ?: 1L).toDouble(),
                    chance)
                for (item in items.drop(1)) { if (item != null && !item.isEmpty) stack.addAlternative(keyOf(item.item)) }
                return stack
            }
            if (inner.javaClass.name.contains("FluidIngredient")) {
                val res = Reflect.call(inner, "getStacks")
                (res as? Array<FluidStack?>)?.takeIf { it.isNotEmpty() }?.let { return convertFluidStackArray(it, chance) }
                (res as? Array<*>)?.takeIf { it.isNotEmpty() }?.let { return convertFluidDescriptorArray(it, chance) }
                return null
            }
            return if (inner is Stack) inner.copy().apply { this.chance = chance } else null
        }

        fun convertFluidStackArray(fArray: Array<FluidStack?>, chance: Double): Stack {
            val first = fArray[0]!!
            val id = keyOf(first.fluid)
            var name = attempt { first.displayName.string } ?: ""
            if (name.isEmpty() && id != null) name = formatFallbackName(id)
            val stack = Stack.fluid(id, name, first.amount.toDouble(), chance)
            for (f in fArray.drop(1)) { if (f != null && !f.isEmpty) stack.addAlternative(keyOf(f.fluid)) }
            return stack
        }

        /** Fluid ingredients given as descriptor objects with getFluid / getAmount / getDisplayName. */
        fun convertFluidDescriptorArray(ldArray: Array<*>, chance: Double): Stack? {
            val first = ldArray[0]
            val id = descriptorFluidId(first) ?: return null
            val name = ((Reflect.call(first, "getDisplayName") as? Component)?.string ?: "").ifEmpty { formatFallbackName(id) }
            val stack = Stack.fluid(id, name, ((Reflect.call(first, "getAmount") as? Number)?.toLong() ?: 1L).toDouble(), chance)
            for (descriptor in ldArray.drop(1)) stack.addAlternative(descriptorFluidId(descriptor))
            return stack
        }

        fun descriptorFluidId(descriptor: Any?) = (Reflect.call(descriptor, "getFluid") as? Fluid)?.let { keyOf(it) }
        fun formatFallbackName(id: ResourceLocation) = CoreCatalogParts.Structures.formatMachineName(id.path).ifEmpty { id.path }
    }

    /** Splits GTCEu layered (multi-step) recipes into one machine card per layer, grouped as a compound cluster. */
    object Layered {
        // GregTech's LayeredRecipeHelper, looked up by hand: getLayeredSteps has a recipe and a tag overload, and
        // Reflect.call keeps whichever method fitted its first call.
        val HELPER_METHODS: List<Method> = attempt { Reflect.cls("com.gregtechceu.gtceu.api.recipe.LayeredRecipeHelper")?.methods?.filter { it.parameterCount == 1 } } ?: listOf()
        val HAS_LAYERED_STEPS = HELPER_METHODS.lastOrNull { it.name == "hasLayeredSteps" && !takesTag(it) }
        val GET_LAYERED_STEPS_RECIPE = HELPER_METHODS.lastOrNull { it.name == "getLayeredSteps" && !takesTag(it) }
        val GET_LAYERED_STEPS_TAG = HELPER_METHODS.lastOrNull { it.name == "getLayeredSteps" && takesTag(it) }
        val CALCULATE_RECIPE_STEPS = HELPER_METHODS.lastOrNull { it.name == "calculateRecipeSteps" }
        val GT_EMI_RECIPE = Reflect.cls("com.gregtechceu.gtceu.integration.emi.recipe.GTEmiRecipe")
        fun takesTag(m: Method) = CompoundTag::class.java.isAssignableFrom(m.parameterTypes[0])
        fun invokeHelper(m: Method?, arg: Any?): Any? = attempt { m?.invoke(null, arg) }

        fun isLayeredRecipe(backingRecipe: Any?, recipeObj: Any?): Boolean {
            val candidate = resolveBackingRecipe(backingRecipe, recipeObj) ?: return false
            if (invokeHelper(HAS_LAYERED_STEPS, candidate) == true) return true
            val dataTag = Details.extractRecipeDataTag(candidate)
            if (dataTag != null && (dataTag.contains("layered_steps") || dataTag.contains("layered_info") || dataTag.contains("is_layer"))) return true
            return Reflect.call(Reflect.get(candidate, "recipeType"), "isLayered") == true
        }

        /** Layer recipes: GregTech's helper, data tag, layer info, or the recipe itself. */
        fun extractLayeredSteps(candidate: Any?): List<Any?> {
            asList(invokeHelper(GET_LAYERED_STEPS_RECIPE, candidate)).let { if (it.isNotEmpty()) return it }
            val dataTag = Details.extractRecipeDataTag(candidate)
            if (dataTag != null) {
                asList(invokeHelper(GET_LAYERED_STEPS_TAG, dataTag)).let { if (it.isNotEmpty()) return it }
                if (dataTag.contains("layered_info")) asList(invokeHelper(CALCULATE_RECIPE_STEPS, candidate)).let { if (it.isNotEmpty()) return it }
            }
            return asList(Reflect.call(candidate, "getLayeredSteps"))
        }

        fun asList(result: Any?): List<Any?> = result as? List<*> ?: listOf()

        fun buildCompoundCluster(backingRecipe: Any?, recipeObj: Any?, machineName: String, machineIcon: ResourceLocation?,
            preferredWorkstation: ResourceLocation?, tier: Voltage, startX: Double, startY: Double): List<CoreModelNode>? {
            val resolvedRecipe = resolveBackingRecipe(backingRecipe, recipeObj)
            val stepRecipes = extractLayeredSteps(resolvedRecipe)
            if (stepRecipes.size < 2) return null
            val parentDetails = CoreModelRecipe.Details()
            Details.extractGTRecipeDetails(resolvedRecipe, parentDetails)
            val totalDurationTicks = parentDetails.durationTicks
            val baseEUt = parentDetails.eut
            val fallbackDurationPerStep = if (totalDurationTicks > 0.0) totalDurationTicks / stepRecipes.size else 20.0
            val layers = ArrayList<CompoundBuilder.LayerSpec>()
            val validSteps = ArrayList<Any>()
            var accumulatedDuration = 0.0
            for (stepObj in stepRecipes) {
                if (stepObj == null) continue
                val stepDetails = CoreModelRecipe.Details()
                Details.extractGTRecipeDetails(stepObj, stepDetails)
                val stepDuration = if (stepDetails.durationTicks > 0.0) stepDetails.durationTicks else fallbackDurationPerStep
                accumulatedDuration += stepDuration
                layers.add(CompoundBuilder.LayerSpec("Layer " + CompoundBuilder.formatRoman(layers.size + 1), stepDuration,
                    if (stepDetails.eut > 0.0) stepDetails.eut else baseEUt,
                    Ingredients.extractGTRecipeContents(stepObj, "inputs") + Ingredients.extractTickIngredients(stepObj, "tickInputs", stepDuration),
                    Ingredients.extractGTRecipeContents(stepObj, "outputs") + Ingredients.extractTickIngredients(stepObj, "tickOutputs", stepDuration)))
                validSteps.add(stepObj)
            }
            if (layers.size < 2) return null
            val nodes = CompoundBuilder.build(machineName, machineIcon, if (accumulatedDuration > 0.0) accumulatedDuration else totalDurationTicks, baseEUt,
                tier, layers, startX, startY)
            val categoryId = Handler.extractRecipeCategoryId(recipeObj, resolvedRecipe)
            val workstations = resolveLayeredWorkstations(categoryId, recipeObj, machineIcon)
            val multiblockOnly = toggle(isMultiblockOnly(categoryId, workstations))
            for (i in validSteps.indices) configureLayerNode(nodes[i], validSteps[i], categoryId, workstations, multiblockOnly, preferredWorkstation)
            return nodes
        }

        fun configureLayerNode(node: CoreModelNode, stepObj: Any, categoryId: ResourceLocation?, workstations: List<ResourceLocation>, multiblockOnly: Toggle,
            preferredWorkstation: ResourceLocation?) {
            if (categoryId != null) node.recipeCategoryId = categoryId
            if (!workstations.isEmpty()) node.availableWorkstations = ArrayList(workstations)
            if (multiblockOnly == ON) {
                node.setMultiblock(Build.MULTIBLOCK)
                (preferredWorkstation ?: CompatGregtechMachines.WorkstationSelector.getPreferredMultiblockWorkstation(node, node.availableWorkstations))?.let {
                    node.machineIcon = it
                }
            }
            CoreModelProps.Extractors.extractAll(stepObj, Details.extractRecipeDataTag(stepObj), categoryId, node.properties)
            // Fit the hardware each layer needs: coils for its temperature, a reflector for fusion.
            val reqTemp = node.properties.get(CompatGregtech.Properties.EBF_TEMPERATURE).let { if (it <= 0) node.recipeTemperature else it }
            if (reqTemp > 0) CompatGregtechHardware.Coils.installCoil(node, CompatGregtechHardware.Coils.getCoilForTemperature(reqTemp))
            val reqReflector = node.properties.get(CompatGregtech.Properties.REQUIRED_REFLECTOR_TIER)
            if (reqReflector > 0) CompatGregtechHardware.Reflectors.installReflector(node, reqReflector)
            CompatGregtechMachines.Lifecycle.ensureDefaultMachineTraits(node, node.machineIcon)
            if (preferredWorkstation == null) Presets.applyPresetIfPresent(node)
            node.targetTier = CompatGregtechMachines.Workstations.sanitizeTargetTier(node, node.targetTier ?: node.recipeTier)
            node.setBaseSpec(CoreModelRecipe.Spec(node.id, node.recipeCategoryId, node.baseDurationTicks, node.baseEUt, node.inputs, node.outputs))
        }

        fun resolveLayeredWorkstations(categoryId: ResourceLocation?, recipeObj: Any?, initialIcon: ResourceLocation?): List<ResourceLocation> {
            val workstations = ArrayList<ResourceLocation>()
            val cap = CoreCatalogCapabilities.getCapability(categoryId)
            cap.availableWorkstations.forEach { addUniqueWorkstation(workstations, it) }
            val bridge = CoreMods.ViewerBridges.activeBridge
            if (bridge != null && recipeObj != null) bridge.findAllWorkstations(recipeObj).forEach { addUniqueWorkstation(workstations, it) }
            if (categoryId != null) CompatGregtechMachines.Workstations.deductMultiblocksFromGTRegistries(categoryId).forEach {
                addUniqueWorkstation(workstations, it)
            }
            if (cap.hasMultiblockOption == ON && cap.hasSingleblockOption == OFF) workstations.removeIf { !CoreCatalogMultiblocks.isMultiblock(it) }
            if (workstations.isEmpty()) addUniqueWorkstation(workstations, initialIcon)
            return workstations
        }

        fun addUniqueWorkstation(workstations: MutableList<ResourceLocation>, ws: ResourceLocation?) {
            if (ws != null && !RecipeConversion.isIgnoredWorkstation(ws) && !workstations.contains(ws)) workstations.add(ws)
        }

        fun isMultiblockOnly(categoryId: ResourceLocation?, workstations: List<ResourceLocation>): Boolean {
            val cap = CoreCatalogCapabilities.getCapability(categoryId)
            if (cap.hasMultiblockOption == ON && cap.hasSingleblockOption == OFF) return true
            return !workstations.isEmpty() && workstations.all { CoreCatalogMultiblocks.isMultiblock(it) }
        }

        /** The GregTech recipe behind the backing object, else the one inside GregTech's EMI recipe. */
        fun resolveBackingRecipe(backingRecipe: Any?, recipeObj: Any?) = when {
            backingRecipe != null -> Handler.unwrapRecipe(backingRecipe)
            Reflect.`is`(GT_EMI_RECIPE, recipeObj) -> Handler.unwrapRecipe(Reflect.get(recipeObj, "recipe"))
            else -> null
        }
    }

    /** Extracts GTCEu recipe runtime details including duration, EU/t, voltage tier, and temperature. */
    object Details {
        fun extractGTRecipeDetails(rawBacking: Any?, details: CoreModelRecipe.Details) {
            val backing = Handler.unwrapRecipe(rawBacking) ?: return
            val duration = extractDuration(backing)
            if (duration > 0.0) details.durationTicks = duration
            val outputEUt = extractEUt(backing, arrayOf("getOutputEUt", "outputEUt", "getEUtOutput"), arrayOf("tickOutputs", "tick_outputs", "outputs"),
                "output_eut", "eut_output")
            val inputEUt = if (outputEUt > 0.0) 0.0
                else extractEUt(backing, arrayOf("getInputEUt", "inputEUt", "getEUtInput"), arrayOf("tickInputs", "tick_inputs", "inputs"), "eut", "EUt",
                    "eu_per_tick", "input_eut", "voltage")
            val eut = if (outputEUt > 0.0) outputEUt else inputEUt
            if (eut > 0.0) {
                details.eut = eut
                details.tier = Voltage.getTierForVoltage(eut.toLong())
                details.energyType = Energy.ELECTRIC_EU
                details.powerFlow = if (outputEUt > 0.0) PowerFlow.GENERATOR else PowerFlow.CONSUMER
            }
            val recipeTemp = extractRecipeTemperature(backing)
            if (recipeTemp > 0) details.backingRecipeTemp = recipeTemp
            val circuit = extractCircuitNumber(backing)
            if (circuit >= 0) details.circuitNumber = circuit
        }

        fun extractDuration(backing: Any): Double {
            (callFirst(backing, "getDuration", "duration", "getDurationTicks", "durationTicks", "getTime", "time", "getCookingTime", "cookingTime") as? Number)
                ?.toDouble()?.takeIf { it > 0 }?.let { return it }
            (getFirst(backing, "duration", "durationTicks", "time", "cookingTime", "mDuration") as? Number)?.toDouble()?.takeIf { it > 0 }?.let { return it }
            return tagDouble(extractRecipeDataTag(backing), "duration", "duration_ticks", "time") ?: 0.0
        }

        /** EU/t from the getter, else summed from the EU entries of the content maps, else from the data tag. */
        fun extractEUt(backing: Any, getters: Array<String>, mapNames: Array<String>, vararg tagKeys: String): Double {
            val v = parseEnergyValue(member(backing, getters))
            if (v > 0.0) return v
            for (mapName in mapNames) {
                val total = (readFieldOrMethod(backing, mapName) as? Map<*, *> ?: continue).entries.sumOf { energyEntryAmount(it) }
                if (total > 0.0) return total
            }
            return tagDouble(extractRecipeDataTag(backing), *tagKeys) ?: 0.0
        }

        fun tagDouble(tag: CompoundTag?, vararg keys: String) = tag?.let { t -> keys.firstOrNull { t.contains(it) }?.let { t.getDouble(it) } }
        fun tagInt(tag: CompoundTag?, vararg keys: String) = tag?.let { t -> keys.firstOrNull { t.contains(it) }?.let { t.getInt(it) } }

        fun parseEnergyValue(energyObj: Any?): Double {
            if (energyObj == null) return 0.0
            if (energyObj is Number) return maxOf(0.0, energyObj.toDouble())
            // Voltage times amperage, from the first getter pair the object has both of.
            val type = energyObj.javaClass
            val va = if (Reflect.method(type, "voltage") != null && Reflect.method(type, "amperage") != null) arrayOf("voltage", "amperage")
                else arrayOf("getVoltage", "getAmperage")
            val v = Reflect.call(energyObj, va[0]) as? Number
            if (v != null && v.toLong() > 0) (Reflect.call(energyObj, va[1]) as? Number)?.let { return v.toLong().toDouble() * maxOf(1L, it.toLong()) }
            return (callFirst(energyObj, "getEUt", "eut", "getAmount", "amount", "getContent", "content", "getValue", "value") as? Number)?.toDouble()
                ?.takeIf { it > 0 } ?: 0.0
        }

        /** The summed positive amounts of a content map entry whose capability key looks like EU or energy. */
        fun energyEntryAmount(entry: Map.Entry<*, *>): Double {
            val key = entry.key ?: return 0.0
            if (!has(key.toString().lowercase(), "eu", "energy") && !has(key.javaClass.name.lowercase(), "eu", "energy")) return 0.0
            return (entry.value as? List<*> ?: return 0.0).sumOf { parseContentAmount(it).takeIf { v -> v > 0 } ?: 0.0 }
        }

        fun readFieldOrMethod(target: Any, name: String) = member(target, arrayOf(name), name)

        fun parseContentAmount(contentObj: Any?): Double {
            if (contentObj == null) return 0.0
            if (contentObj is Number) return contentObj.toDouble()
            (callFirst(contentObj, "getContent", "content", "getAmount", "amount", "getValue", "value") as? Number)?.let { return it.toDouble() }
            return (getFirst(contentObj, "content", "amount", "value") as? Number)?.toDouble() ?: 0.0
        }

        fun extractRecipeTemperature(backing: Any): Int {
            tagInt(extractRecipeDataTag(backing), "ebf_temp", "temp", "temperature", "blast_furnace_temp")?.let { return it }
            (callFirst(backing, "getTemperature", "getTemp", "getEbfTemp", "temperature", "temp") as? Number)?.toInt()?.takeIf { it > 0 }?.let { return it }
            return (getFirst(backing, "temperature", "temp", "ebfTemp", "blastFurnaceTemp") as? Number)?.toInt()?.takeIf { it > 0 } ?: 0
        }

        fun extractRecipeDataTag(backing: Any?) = if (backing == null) null
            else callFirst(backing, "data", "getData") as? CompoundTag ?: getFirst(backing, "data") as? CompoundTag

        /** The programmed circuit number of a recipe, from its data tag or its circuit input; -1 if none. */
        fun extractCircuitNumber(backing: Any?): Int {
            if (backing == null) return -1
            tagInt(extractRecipeDataTag(backing), "circuit_config", "circuit_number", "circuit", "Configuration")?.let { return it }
            val map = readFieldOrMethod(backing, "inputs") as? Map<*, *> ?: return -1
            for (contentList in map.values) {
                for (contentObj in contentList as? List<*> ?: continue) {
                    if (contentObj == null) continue
                    val circuit = extractCircuitFromContent(contentObj)
                    if (circuit >= 0) return circuit
                }
            }
            return -1
        }

        fun extractCircuitFromContent(contentObj: Any): Int {
            val inner = readFieldOrMethod(contentObj, "content") ?: readFieldOrMethod(contentObj, "inner") ?: contentObj
            (Reflect.get(inner, "configuration") as? Number)?.let { return it.toInt() }
            if (inner is ItemStack) return extractCircuitFromItemStack(inner)
            if (inner is Ingredient && inner.items != null) {
                for (item in inner.items) {
                    val circuit = extractCircuitFromItemStack(item)
                    if (circuit >= 0) return circuit
                }
            }
            return -1
        }

        fun extractCircuitFromItemStack(stack: ItemStack) = stack.tag?.takeIf { it.contains("Configuration") }?.getInt("Configuration") ?: -1
    }
}
