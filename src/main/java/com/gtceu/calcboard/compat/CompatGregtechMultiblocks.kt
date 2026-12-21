package com.gtceu.calcboard.compat
import com.google.gson.*
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition
import com.gregtechceu.gtceu.api.pattern.TraceabilityPredicate
import com.gregtechceu.gtceu.api.pattern.predicates.*
import com.gregtechceu.gtceu.common.block.CoilBlock
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.compat.CompatGregtechHardware.CoilModifiers.CoilMachineKind
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogParts.Category
import com.gtceu.calcboard.core.CoreCatalogParts.StructureDef
import com.gtceu.calcboard.core.CoreCatalogParts.StructurePart
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.ThreadingHelix
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.viewer.ViewerEmi
import dev.emi.emi.api.EmiApi
import dev.emi.emi.api.recipe.*
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Supplier
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.registries.ForgeRegistries
object CompatGregtechMultiblocks {
    object Scanner {
        fun scan(emiRecipeManager: Any?) {
            if (!CoreUtil.ModCompat.isGTLoaded()) return
            try {
                for (def in CompatGregtechReflection.getMachinesRegistryIterable() ?: listOf<Any>()) {
                    if (def == null) continue
                    try { processScannedMachineDefinition(def) } catch (t: Throwable) { CalcBoardMod.LOGGER.debug("[GTCalcBoard] [Scanner] Failed to process machine definition: {}", t.message) }
                }
            } catch (t: Throwable) {
                CalcBoardMod.LOGGER.warn("[GTCalcBoard] [Scanner] GTCEu Registry scan failed: {}", t.message)
            }
            if (CoreUtil.ModCompat.isEmiLoaded()) EmiGTCEuScanner.scan(emiRecipeManager)
        }

        fun processScannedMachineDefinition(def: Any) {
            val id = CompatGregtechReflection.getMachineId(def) ?: return
            val caps = CompatGregtechMachines.Analyzer.analyze(id, def)
            if (caps.build == Build.MULTIBLOCK) CoreCatalogMultiblocks.registerMultiblock(id)
            if (caps.isCoilWorkable) CoreCatalogMultiblocks.registerCoilMultiblock(id, null)
            if (caps.isTurbine) CoreCatalogMultiblocks.registerTurbine(id, null, caps.turbineTier, caps.turbineBaseEnergy)
            if (caps.isSteam) { CoreCatalogMultiblocks.registerSteamMultiblock(id, caps.defaultParallel, caps.steamDrainRate) }
            else if (caps.defaultParallel > 1) { CoreCatalogMultiblocks.registerDefaultParallel(id, caps.defaultParallel) }
            if (caps.supportsParallelHatch == Toggle.ON) CoreCatalogMultiblocks.registerParallelHatchMultiblock(id)
            if (caps.supportsBatchMode == Toggle.ON) CoreCatalogMultiblocks.registerBatchModeMultiblock(id)
            if (caps.supportsThroughputBoosting == Toggle.ON) CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(id)
            if (caps.supportsBulkProcessing == Toggle.ON) CoreCatalogMultiblocks.registerBulkProcessingMultiblock(id)
            if (caps.supportsOverpressure == Toggle.ON) CoreCatalogMultiblocks.registerOverpressureMultiblock(id)
            if (caps.supportsLaserHatch == Toggle.ON) CoreCatalogMultiblocks.registerLaserHatchMultiblock(id)
            if (caps.hasNativePerfectOverclock == Toggle.ON) CoreCatalogMultiblocks.registerPerfectOverclockMachine(id)
            // Register the machine for each of its recipe types, and for the related category of each.
            for (rt in CompatGregtechReflection.getRecipeTypes(def)) {
                val rl = CoreCatalogMultiblocks.extractRecipeTypeId(rt) ?: continue
                val relRl = CompatGregtechMachines.Capabilities.getRelatedRecipeCategory(rl)
                for (cat in if (relRl != null && relRl != rl) listOf(rl, relRl) else listOf(rl)) {
                    CoreCatalogMultiblocks.inspectAndRegisterMachine(id, def, cat)
                    if (caps.isCoilWorkable) CoreCatalogMultiblocks.registerCoilMultiblock(id, cat)
                    if (caps.isTurbine) CoreCatalogMultiblocks.registerTurbine(id, cat, caps.turbineTier, caps.turbineBaseEnergy)
                }
            }
        }

        /** Reads the threading helix count of StarT multiblocks from EMI's multiblock preview recipes. */
        object EmiGTCEuScanner {
            fun scan(rm: Any?) {
                try {
                    val manager = rm ?: (if (ViewerEmi.Lifecycle.isEmiRecipeBakingComplete()) try { EmiApi.getRecipeManager() } catch (ignored: Throwable) { null } else null) ?: return
                    if (manager is EmiRecipeManager) {
                        for (cat in manager.categories ?: return) {
                            if (!isMultiblockCategoryPath(cat?.id?.path)) continue
                            manager.getRecipes(cat)?.forEach { processGTCEuEmiMultiblockRecipe(it) }
                        }
                        return
                    }
                    val recipes = if (manager is Iterable<*>) manager else Reflect.call(manager, "getRecipes")
                    if (recipes !is Iterable<*>) return
                    for (recipe in recipes) { if (recipe is EmiRecipe && isMultiblockCategoryPath(recipe.category?.id?.path)) processGTCEuEmiMultiblockRecipe(recipe) }
                } catch (ignored: Throwable) {}
            }

            fun isMultiblockCategoryPath(catPath: String?) = catPath != null && (catPath == "multiblock_info" || catPath == "multiblock" || catPath.startsWith("multiblock_") || catPath.endsWith("_multiblock"))

            fun processGTCEuEmiMultiblockRecipe(recipe: EmiRecipe?) {
                if (recipe == null) return
                val controllerId = recipe.id?.let { rid -> if (rid.path.contains("/")) id(rid.namespace + ":" + rid.path.substring(rid.path.lastIndexOf('/') + 1)) else rid } ?: recipe.outputs?.firstOrNull { it?.id != null }?.id ?: return
                var helixCount = 0
                for (ei in recipe.inputs ?: return) {
                    for (es in ei?.emiStacks ?: continue) {
                        if (es == null) continue
                        val stack = es.itemStack
                        if (blank(stack)) continue
                        val itemId = keyOf(stack.item)
                        if (itemId != null && (ThreadingHelix.fromId(itemId) != null || ThreadingHelix.fromId(itemId.toString()) != null)) { helixCount = maxOf(helixCount, es.amount.toInt()) }
                    }
                }
                if (helixCount > 0) CoreCatalogMultiblocks.registerThreadingMultiblock(controllerId, helixCount)
            }
        }
    }

    object StructureScanner {
        val ITEM_NAME_CACHE: MutableMap<Item, String> = ConcurrentHashMap()
        val BLOCK_NAME_CACHE: MutableMap<Block, String> = ConcurrentHashMap()
        val ITEM_ID_CACHE: MutableMap<Item, ResourceLocation?> = ConcurrentHashMap()
        val BLOCK_ID_CACHE: MutableMap<Block, ResourceLocation?> = ConcurrentHashMap()

        fun scanSingle(controllerId: ResourceLocation?): StructureDef? {
            if (!CoreUtil.ModCompat.isGTLoaded() || controllerId == null) return null
            CoreCatalogParts.Structures.getStructureCached(controllerId)?.let { return it }
            val def = Reflect.call(CompatGregtechHatches.machines(), "get", controllerId) ?: return null
            return try { scanDefinition(controllerId, def) } catch (ignored: Throwable) { null }
        }

        fun scan() {
            if (!CoreUtil.ModCompat.isGTLoaded()) return
            val machines = Reflect.call(CompatGregtechHatches.machines(), "iterator") as? Iterator<*> ?: return
            var count = 0
            for (def in machines) {
                if (def == null) continue
                try {
                    val controllerId = CompatGregtechReflection.getMachineId(def)
                    if (controllerId != null && scanDefinition(controllerId, def) != null && ++count % 3 == 0) Thread.yield()
                } catch (ignored: Throwable) {}
            }
        }

        /** Builds and registers the structure of a multiblock definition from its preview shapes; null if it has none. */
        fun scanDefinition(controllerId: ResourceLocation, def: Any): StructureDef? {
            if (!def.javaClass.name.contains("MultiblockMachineDefinition")) return null
            val shapes = Reflect.call(def, "getMatchingShapes") as? List<*> ?: return null
            val variants = shapes.mapNotNullTo(ArrayList()) { shape -> (Reflect.call(shape, "getBlocks") as? Array<Array<Array<Any?>?>?>)?.let { parseShapeToDef(controllerId, it) } }
            return if (variants.isEmpty()) null else finalizeAndRegisterStructure(controllerId, def, variants)
        }

        fun parseShapeToDef(controllerId: ResourceLocation, blockGrid: Array<Array<Array<Any?>?>?>): StructureDef? {
            try {
                val partCounts = LinkedHashMap<ResourceLocation, Int>()
                val partNames = HashMap<ResourceLocation, String>()
                for (plane in blockGrid) {
                    for (row in plane ?: continue) {
                        for (bInfo in row ?: continue) { if (bInfo != null) countBlockInfo(bInfo, partCounts, partNames) }
                    }
                }
                if (partCounts.isEmpty()) return null
                val parts = ArrayList<StructurePart>()
                val slots = CoreCatalogParts.Structures.StructureSlotCounts()
                for ((pId, amount) in partCounts) {
                    val category = CoreMods.classifyBOMPart(pId)
                    PartsResolver.accumulateStructureSlots(pId, category, amount, slots)
                    if (pId != controllerId) parts.add(StructurePart(pId, partNames[pId]?.takeIf { isValidDisplayName(it) } ?: CoreCatalogParts.Structures.formatMachineName(pId.path), amount, category))
                }
                val controllerName = CoreCatalogParts.Structures.formatMachineName(controllerId.path)
                parts.add(0, StructurePart(controllerId, controllerName, 1, Category.CONTROLLER))
                return StructureDef(controllerId, controllerName, parts, slots.coilSlots, slots.energyHatchSlots, slots.inputBusSlots, slots.outputBusSlots, slots.inputHatchSlots, slots.outputHatchSlots, slots.maintenanceSlots)
            } catch (ignored: Throwable) { return null }
        }

        fun countBlockInfo(bInfo: Any, partCounts: MutableMap<ResourceLocation, Int>, partNames: MutableMap<ResourceLocation, String>) {
            var id: ResourceLocation? = null
            var name = ""
            val itemStack = Reflect.call(bInfo, "getItemStackForm") as? ItemStack
            if (itemStack != null && !itemStack.isEmpty) {
                id = ITEM_ID_CACHE.computeIfAbsent(itemStack.item) { ForgeRegistries.ITEMS.getKey(it) }
                name = cachedName(ITEM_NAME_CACHE, itemStack.item, itemStack, id)
            } else {
                (Reflect.call(bInfo, "getBlockState") as? BlockState)?.block?.let { blk ->
                    id = BLOCK_ID_CACHE.computeIfAbsent(blk) { ForgeRegistries.BLOCKS.getKey(it) }
                    name = cachedName(BLOCK_NAME_CACHE, blk, blk.asItem().takeIf { it !== Items.AIR }?.let { ItemStack(it) }, id)
                }
            }
            val partId = id
            if (partId == null || partId.path == "air") return
            partCounts.merge(partId, 1) { a, b -> a + b }
            if (!name.isEmpty()) partNames.putIfAbsent(partId, name)
        }

        /** The hover name of [stack], cached under [key]; the formatted id if there is no usable name. */
        fun <K : Any> cachedName(cache: MutableMap<K, String>, key: K, stack: ItemStack?, id: ResourceLocation?): String {
            cache[key]?.let { return it }
            try {
                val hn = stack?.hoverName?.string
                if (hn != null && isValidDisplayName(hn)) {
                    cache[key] = hn
                    return hn
                }
            } catch (ignored: Throwable) {}
            return if (id != null) CoreCatalogParts.Structures.formatMachineName(id.path) else ""
        }

        fun invalidateTextCaches() {
            ITEM_NAME_CACHE.clear()
            BLOCK_NAME_CACHE.clear()
        }

        fun isValidDisplayName(name: String?) = name != null && !name.isBlank() && !name.startsWith("block.") && !name.startsWith("item.") && !name.startsWith("tagprefix.")

        fun finalizeAndRegisterStructure(controllerId: ResourceLocation, def: Any, rawVariants: MutableList<StructureDef>): StructureDef {
            rawVariants.sortBy { d -> d.parts.sumOf { it.amount } }
            val largest = rawVariants.last()
            val patternRes = Patterns.scanPattern(def)
            val supportsCoilAbility = "HEATING_COILS" in patternRes.allowedAbilities || CompatGregtechReflection.isCoilWorkableClass(CompatGregtechReflection.getMachineClass(def)) || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(controllerId).kind != CoilMachineKind.GENERIC
            val maxCoil = if (supportsCoilAbility) rawVariants.maxOf { it.coilSlotCount } else 0
            val maxEnergy = if (patternRes.maxEnergyHatches > 0) patternRes.maxEnergyHatches else if ("INPUT_ENERGY" in patternRes.allowedAbilities) 2 else rawVariants.maxOf { it.energyHatchSlotCount }
            val maxMaint = if (patternRes.maxMaintenanceHatches > 0) patternRes.maxMaintenanceHatches else rawVariants.maxOf { it.maintenanceSlotCount }
            val finalAbilities = HashSet(patternRes.allowedAbilities)
            if (supportsCoilAbility && maxCoil > 0) {
                finalAbilities.add("HEATING_COILS")
                CoreCatalogMultiblocks.registerCoilMultiblock(controllerId, null)
            }
            else { finalAbilities.remove("HEATING_COILS") }
            val sanitizedParts = if (supportsCoilAbility) largest.parts else coilsAsCasings(largest.parts)
            // Coil-looking blocks of a machine without coil bonuses are plain casings.
            val sanitizedVariants = if (supportsCoilAbility) rawVariants else rawVariants.map { v -> StructureDef(v.controllerId, v.controllerName, coilsAsCasings(v.parts), 0, v.energyHatchSlotCount, v.inputBusSlotCount, v.outputBusSlotCount, v.inputHatchSlotCount, v.outputHatchSlotCount, v.maintenanceSlotCount, Collections.unmodifiableSet(HashSet(v.allowedAbilities).apply { remove("HEATING_COILS") }), v.candidateBlocks) }
            val allCandidates = HashSet(patternRes.candidateBlocks)
            for (p in sanitizedParts) p.itemId?.let { allCandidates.add(it) }
            val canonicalDef = StructureDef(largest.controllerId, largest.controllerName, sanitizedParts, maxCoil, maxEnergy, rawVariants.maxOf { it.inputBusSlotCount }, rawVariants.maxOf { it.outputBusSlotCount }, rawVariants.maxOf { it.inputHatchSlotCount }, rawVariants.maxOf { it.outputHatchSlotCount }, maxMaint, Collections.unmodifiableSet(finalAbilities), Collections.unmodifiableSet(allCandidates))
            CoreCatalogParts.Structures.registerStructure(canonicalDef, sanitizedVariants)
            return canonicalDef
        }

        fun coilsAsCasings(parts: List<StructurePart>) = parts.map { if (it.category == Category.COIL) StructurePart(it.itemId, it.displayName, it.amount, Category.CASING) else it }
    }

    object Patterns {
        /** GTCEu's PartAbility constants (the hatch kinds) with their names. */
        val KNOWN_PART_ABILITIES: Map<Any, String> = IdentityHashMap<Any, String>().apply {
            Reflect.cls("com.gregtechceu.gtceu.api.machine.multiblock.PartAbility")?.let { cls ->
                for (f in cls.fields) {
                    if (!Modifier.isStatic(f.modifiers) || !cls.isAssignableFrom(f.type)) continue
                    Reflect.getStatic(cls, f.name)?.let { put(it, f.name.uppercase()) }
                }
            }
        }

        val STAR_T_THREADING_PRESENT = if (Reflect.field(Reflect.cls("com.startechnology.start_core.machine.threading.StarTThreadingStatBlocks"), "statBlocks") != null) Toggle.ON else Toggle.OFF

        /** Recipe modifier name -> abilities it gives the multiblock. */
        val MODIFIER_ABILITIES = HashMap<String, List<String>>().apply {
            fun gives(abilities: List<String>, vararg modifierNames: String) { for (name in modifierNames) put(name, abilities) }
            gives(listOf("PARALLEL_HATCH"), "PARALLEL_HATCH", "ABSOLUTE_PARALLEL")
            gives(listOf("BATCH_MODE"), "BATCH_MODE")
            gives(listOf("HEATING_COILS"), "EBF_OC", "EBF_OVERCLOCK", "ELECTRIC_BLAST_FURNACE", "HELL_FORGE_OC", "CRACKER_OC", "CRACKER_OVERCLOCK", "CRACKING_UNIT", "PYROLYSE_OVEN_OC", "PYROLYSE_OVEN_OVERCLOCK", "PYROLYSE_OVEN", "CHEMICAL_REACTOR_OC", "CHEMICAL_REACTOR_OVERCLOCK", "CHEMICAL_PLANT", "VACUUM_CHEMICAL_REACTION_CHAMBER", "LIQUEFACTION", "LIQUEFACTION_TOWER")
            gives(listOf("COIL_PARALLEL", "HEATING_COILS"), "MULTI_SMELLTER_PARALLEL", "MULTI_SMELTER_PARALLEL", "MULTI_SMELTER")
            gives(listOf("THROUGHPUT_BOOSTING"), "THROUGHPUT_BOOSTING")
            gives(listOf("OVERPRESSURE"), "OVERPRESSURE")
            gives(listOf("BULK_PROCESSING"), "BULK_PROCESSING", "BULKING")
            gives(listOf("THREADING"), "THREADING", "THREADING_MACHINE")
            gives(listOf("REFLECTOR"), "REFLECTOR_FUSION_REACTOR")
        }

        /** What a letter of the pattern stands for, which decides its colour. */
        enum class Role { CONTROLLER, AIR, COIL, HATCH, CASING, PART }
        /** One choice for a letter: blocks by name, or hatch kinds (part ability names), with GregTech's count limits (0 is none). */
        data class Choice(val names: List<String>, val abilities: List<String>, val min: Int, val max: Int)
        /** One letter of the pattern: how often it is in the pattern, an icon, and what may go there. */
        data class Legend(val letter: Char, val count: Int, val role: Role, val icon: ItemStack, val choices: List<Choice>)
        /** A multiblock's pattern as GregTech's code writes it: one slice per aisle with its rows bottom to top, each slice's repeat range, and the letters. */
        data class Layout(val slices: List<List<String>>, val repeats: List<IntArray>, val legend: List<Legend>)
        /** Worked out once per controller; an empty Optional when it has no pattern. */
        val LAYOUTS = ConcurrentHashMap<ResourceLocation, java.util.Optional<Layout>>()

        fun layout(controllerId: ResourceLocation?): Layout? {
            if (controllerId == null || !CoreUtil.ModCompat.isGTLoaded()) return null
            // GregTech builds the pattern with its own code, which may fail.
            return LAYOUTS.computeIfAbsent(controllerId) { java.util.Optional.ofNullable(try { buildLayout(it) } catch (t: Throwable) { null }) }.orElse(null)
        }

        /** GregTech's own letters are gone once the pattern is built: each different predicate gets one, the controller S and air a dot. */
        fun buildLayout(controllerId: ResourceLocation): Layout? {
            val def = Reflect.call(CompatGregtechHatches.machines(), "get", controllerId) as? MultiblockMachineDefinition ?: return null
            val pattern = def.patternFactory?.get() ?: return null
            val grid = Reflect.get(pattern, "blockMatches") as? Array<Array<Array<TraceabilityPredicate?>?>?> ?: return null
            val letters = IdentityHashMap<TraceabilityPredicate, Char>()
            val counts = HashMap<Char, Int>()
            var next = 'A'
            val slices = grid.map { plane ->
                plane.orEmpty().map { row ->
                    row.orEmpty().map { p ->
                        val c = when {
                            p == null || p.isAny -> ' '
                            p.isAir -> '·'
                            else -> letters.getOrPut(p) { if (p.isController) 'S' else next.also { next = if (next + 1 == 'S') next + 2 else next + 1 } }
                        }
                        counts.merge(c, 1, Int::plus)
                        c
                    }.joinToString("")
                }
            }
            val legend = ArrayList<Legend>()
            for ((p, c) in letters.entries.sortedBy { if (it.value == 'S') ' ' else it.value }) {
                if (c == 'S') {
                    legend.add(Legend(c, counts[c] ?: 0, Role.CONTROLLER, ItemStack(item(controllerId) ?: Items.AIR), listOf(Choice(listOf(def.descriptionId?.let { net.minecraft.network.chat.Component.translatable(it).string } ?: controllerId.path), listOf(), 0, 0))))
                    continue
                }
                val choices = ArrayList<Choice>()
                var icon = ItemStack.EMPTY
                var coil = Toggle.OFF
                // The plain blocks (casings) first, then the hatches that may stand in for them
                for ((sp, blocks) in (p.common + p.limited).map { it to collectPredicateBlocks(it).distinct() }.filter { it.second.isNotEmpty() }.sortedBy { (_, blocks) -> partAbilitiesOf(blocks[0]).isNotEmpty() }) {
                    if (blocks.any { it is CoilBlock }) coil = Toggle.ON
                    // A hatch predicate lists every tier: the kinds all its blocks share name it
                    val kinds = blocks.map { partAbilitiesOf(it) }.reduce { a, b -> a.intersect(b).toHashSet() }
                    if (icon.isEmpty) icon = ItemStack(blocks[0].asItem())
                    choices.add(Choice(if (kinds.isEmpty()) blocks.map { it.name.string }.distinct() else listOf(), kinds.sorted(), sp.minCount, sp.maxCount))
                }
                val role = when {
                    coil == Toggle.ON -> Role.COIL
                    choices.all { it.names.isEmpty() } -> Role.PART
                    choices.any { it.names.isEmpty() } -> Role.HATCH
                    else -> Role.CASING
                }
                legend.add(Legend(c, counts[c] ?: 0, role, icon, choices))
            }
            if (counts.containsKey('·')) legend.add(Legend('·', counts['·'] ?: 0, Role.AIR, ItemStack.EMPTY, listOf()))
            val reps = Reflect.get(pattern, "aisleRepetitions") as? Array<IntArray>
            return Layout(slices, slices.indices.map { reps?.getOrNull(it) ?: intArrayOf(1, 1) }, legend)
        }

        data class PatternScanResult(val allowedAbilities: Set<String>, val candidateBlocks: Set<ResourceLocation>, val maxEnergyHatches: Int, val maxMaintenanceHatches: Int) {
            companion object { val EMPTY = PatternScanResult(setOf(), setOf(), 0, 0) }
        }

        class ScanContext {
            val abilities = HashSet<String>()
            val candidateBlocks = HashSet<ResourceLocation>()
            val coilBlocks = HashSet<Block>()
            val visitedPredicates: MutableSet<SimplePredicate> = Collections.newSetFromMap(IdentityHashMap())
            var maxEnergyHatches = 0
            var maxMaintenanceHatches = 0
        }

        fun scanPattern(machineDef: Any?): PatternScanResult {
            if (machineDef !is MultiblockMachineDefinition) return PatternScanResult.EMPTY
            val ctx = ScanContext()
            val grid = machineDef.patternFactory?.let { Reflect.get(it.get(), "blockMatches") } as? Array<Array<Array<TraceabilityPredicate?>?>?>
            for (plane in grid ?: arrayOf()) {
                for (row in plane ?: continue) {
                    for (pred in row ?: continue) {
                        if (pred == null) continue
                        scanSimpleList(pred.common, ctx)
                        scanSimpleList(pred.limited, ctx)
                    }
                }
            }
            enrichFromMachineDefinition(machineDef, ctx.abilities)
            if (ctx.coilBlocks.size > 1 && isFunctionalCoilMultiblock(machineDef)) ctx.abilities.add("HEATING_COILS")
            val finalMaxEnergy = if (ctx.maxEnergyHatches == 0 && ("INPUT_ENERGY" in ctx.abilities || "OUTPUT_ENERGY" in ctx.abilities)) 2 else ctx.maxEnergyHatches
            return PatternScanResult(Collections.unmodifiableSet(ctx.abilities), Collections.unmodifiableSet(ctx.candidateBlocks), finalMaxEnergy, ctx.maxMaintenanceHatches)
        }

        fun scanSimpleList(list: List<SimplePredicate?>?, ctx: ScanContext) {
            for (sp in list ?: return) {
                if (sp == null || !ctx.visitedPredicates.add(sp)) continue
                val maxCount = sp.maxCount
                val type = sp.type
                if (type != null && !type.isBlank()) {
                    val typeUpper = type.uppercase()
                    ctx.abilities.add(typeUpper)
                    if (maxCount > 0) applyHatchLimits(ctx, maxCount, setOf(typeUpper))
                }
                val blockAbilities = HashSet<String>()
                for (b in collectPredicateBlocks(sp)) {
                    val id = keyOf(b)
                    if (id != null && id.path != "air") ctx.candidateBlocks.add(id)
                    if (b is CoilBlock) ctx.coilBlocks.add(b)
                    blockAbilities.addAll(partAbilitiesOf(b))
                }
                ctx.abilities.addAll(blockAbilities)
                if (maxCount > 0) applyHatchLimits(ctx, maxCount, blockAbilities)
            }
        }

        /** Keeps the smallest positive hatch limit seen for each hatch kind the abilities name. */
        fun applyHatchLimits(ctx: ScanContext, maxCount: Int, abilities: Set<String>) {
            if (abilities.any { isEnergyHatchAbility(it) }) ctx.maxEnergyHatches = tighter(ctx.maxEnergyHatches, maxCount)
            if ("MAINTENANCE" in abilities) ctx.maxMaintenanceHatches = tighter(ctx.maxMaintenanceHatches, maxCount)
        }

        fun tighter(current: Int, maxCount: Int) = if (current == 0) maxCount else minOf(current, maxCount)
        fun isFunctionalCoilMultiblock(multiDef: MultiblockMachineDefinition) = !CompatGregtechReflection.isGenerator(multiDef) && (CompatGregtechReflection.isCoilWorkableClass(CompatGregtechReflection.getMachineClass(multiDef)) || CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(multiDef.id).kind != CoilMachineKind.GENERIC)
        fun isEnergyHatchAbility(typeUpper: String) = typeUpper.contains("INPUT_ENERGY") || typeUpper == "INPUT_LASER" || typeUpper.contains("OUTPUT_ENERGY") || typeUpper == "OUTPUT_LASER"
        /** Names of the GregTech part abilities (hatch kinds) that accept this block. */
        fun partAbilitiesOf(b: Block) = KNOWN_PART_ABILITIES.mapNotNullTo(HashSet()) { (ability, name) -> name.takeIf { Reflect.call(ability, "isApplicable", b) == true } }

        fun collectPredicateBlocks(sp: SimplePredicate): List<Block> {
            val list = ArrayList<Block>()
            if (sp is PredicateBlocks && sp.blocks != null) { sp.blocks.filterNotNullTo(list) }
            else if (sp is PredicateStates && sp.states != null) { sp.states.mapNotNullTo(list) { it?.block } }
            else {
                (Reflect.get(sp, "candidates") as? Supplier<*>)?.let { supplier ->
                    // The candidates are built by GTCEu code and may fail.
                    try { (supplier.get() as? Array<*>)?.mapNotNullTo(list) { extractBlockFromCandidate(it) } } catch (ignored: Throwable) {}
                }
            }
            return list
        }

        fun extractBlockFromCandidate(item: Any?): Block? {
            (Reflect.call(item, "getBlockState") as? BlockState)?.let { return it.block }
            (Reflect.get(item, "blockState") as? BlockState)?.let { return it.block }
            val stack = Reflect.call(item, "getItemStackForm") as? ItemStack
            return if (stack != null && !stack.isEmpty) Block.byItem(stack.item) else null
        }

        fun enrichFromMachineDefinition(multiDef: MultiblockMachineDefinition, abilities: MutableSet<String>) {
            val mCls = CompatGregtechReflection.getMachineClass(multiDef)
            if (CompatGregtechReflection.isCoilWorkableClass(mCls)) abilities.add("HEATING_COILS")
            for (mod in CompatGregtechReflection.getRecipeModifiers(multiDef)) {
                val modId = CompatGregtechReflection.getRecipeModifierName(mod) ?: continue
                abilities.addAll(MODIFIER_ABILITIES[modId] ?: listOf())
                if (modId.contains("STEAM")) abilities.add("STEAM")
            }
            if (!multiDef.recipeTypes.isNullOrEmpty()) {
                abilities.addAll(listOf("IMPORT_ITEMS", "EXPORT_ITEMS", "IMPORT_FLUIDS", "EXPORT_FLUIDS"))
                if (!("STEAM" in abilities || "STEAM_IMPORT_ITEMS" in abilities || CoreCatalogMultiblocks.isSteamMultiblock(multiDef.id))) {
                    abilities.add("MAINTENANCE")
                    abilities.add(if (multiDef.isGenerator()) "OUTPUT_ENERGY" else "INPUT_ENERGY")
                }
            }
            if (STAR_T_THREADING_PRESENT == Toggle.ON && multiDef.javaClass.name.lowercase().contains("threading")) abilities.add("THREADING")
            if (CompatStarTech.Reflection.isBulkingMachineClass(mCls)) abilities.add("BULK_PROCESSING")
        }
    }

    /** Multiblock structure scanning, part categories and parts-list (BOM) resolution for GTCEu. */
    object PartsResolver {
        fun classifyBOMPart(itemId: ResourceLocation?): Category? {
            if (itemId == null) return null
            if (CompatGregtechHardware.Coils.isHeatingCoil(itemId)) return Category.COIL
            val ns = itemId.namespace.lowercase()
            if (ns != "gtceu" && ns != "gtcalcboard" && !ns.contains("start")) return null
            val path = itemId.path.lowercase()
            if (has(path, "maintenance", "parallel", "hatch", "bus", "target", "source", "import", "export", "augment", "upgrade")) return Category.HATCH_BUS
            return if (has(path, "casing", "pipe", "glass", "wall", "grate", "frame", "coil", "magnet")) Category.CASING else null
        }

        fun resolveStructureParts(node: CoreModelNode?, dualLowerTierEnergyHatches: Toggle?, hatchTierMode: CoreCatalogParts.HatchTierMode?): List<StructurePart> = if (node == null) listOf() else CompatGregtechParts.resolveGTMultiblockParts(node, dualLowerTierEnergyHatches, hatchTierMode)

        fun accumulateStructureSlots(itemId: ResourceLocation?, category: Category?, amount: Int, slots: CoreCatalogParts.Structures.StructureSlotCounts?) {
            if (itemId == null || slots == null) return
            if (category == Category.COIL) {
                slots.coilSlots = maxOf(slots.coilSlots, amount)
                return
            }
            val path = itemId.path.lowercase()
            if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch")) || has(path, "laser_target", "laser_source")) { slots.energyHatchSlots = maxOf(slots.energyHatchSlots, amount) }
            else if (has(path, "input_bus", "import_bus")) { slots.inputBusSlots = maxOf(slots.inputBusSlots, amount) }
            else if (has(path, "output_bus", "export_bus")) { slots.outputBusSlots = maxOf(slots.outputBusSlots, amount) }
            else if (has(path, "input_hatch", "fluid_import")) { slots.inputHatchSlots = maxOf(slots.inputHatchSlots, amount) }
            else if (has(path, "output_hatch", "fluid_export")) { slots.outputHatchSlots = maxOf(slots.outputHatchSlots, amount) }
            else if (path.contains("maintenance")) { slots.maintenanceSlots = maxOf(slots.maintenanceSlots, amount) }
        }
    }

    object Mcf {
        /** Fuels for GTCEu combustion engines and the Star Technology modular combustion frame. */
        enum class Fuel(val displayName: String, fluid: String, val energyPerMb: Double) {
            CETANE_DIESEL("Cetane Diesel", "cetane_boosted_diesel", 720.0), DIESEL("Diesel", "diesel", 480.0), HIGH_OCTANE_GASOLINE("High Octane Gas", "high_octane_gasoline", 3200.0), GASOLINE("Gasoline", "gasoline", 1600.0), BIO_DIESEL("Bio Diesel", "bio_diesel", 256.0), ROCKET_FUEL("Rocket Fuel", "rocket_fuel", 5120.0), RP_1("RP-1", "rp_1", 7680.0), MONOMETHYLHYDRAZINE("Monomethylhydrazine", "monomethylhydrazine", 12800.0), SORBITOL_HYPERGOLIC_FUEL("Sorbitol Hypergolic Fuel", "sorbitol_hypergolic_fuel", 20480.0);
            val fluidId: ResourceLocation = id("gtceu:$fluid")!!

            companion object {
                fun fromIdOrDefault(id: String, moduleType: ModuleType) = entries.firstOrNull { it.fluidId.toString().equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true) || it.displayName.equals(id, ignoreCase = true) } ?: moduleType.defaultFuel
            }
        }

        /** One docked module slot of the Modular Combustion Frame. */
        class Slot(val slotIndex: Int, @JvmField var enabled: Toggle, @JvmField var moduleType: ModuleType, chosenFuel: Fuel?, @JvmField var oxidizerBoosted: Toggle) {
            @JvmField var fuel = moduleType.defaultFuel
            init { setFuel(chosenFuel) }

            fun setModuleType(moduleType: ModuleType?) {
                this.moduleType = moduleType ?: ModuleType.UCM
                setFuel(fuel)
            }

            fun setFuel(fuel: Fuel?) { this.fuel = if (fuel != null && fuel in moduleType.availableFuels) fuel else moduleType.defaultFuel }

            fun toJson() = JsonObject().apply {
                addProperty("slot", slotIndex)
                addProperty("enabled", enabled == Toggle.ON)
                addProperty("type", moduleType.name)
                addProperty("fuel", fuel.name)
                addProperty("oxBoost", oxidizerBoosted == Toggle.ON)
            }

            companion object {
                fun fromJson(json: JsonObject): Slot {
                    val type = ModuleType.fromNameOrDefault(if (json.has("type")) json.get("type").asString else "UCM")
                    return Slot(if (json.has("slot")) json.get("slot").asInt else 0, if (json.has("enabled") && json.get("enabled").asBoolean) Toggle.ON else Toggle.OFF, type, Fuel.fromIdOrDefault(if (json.has("fuel")) json.get("fuel").asString else "CETANE_DIESEL", type), if (!json.has("oxBoost") || json.get("oxBoost").asBoolean) Toggle.ON else Toggle.OFF)
                }
            }
        }

        /** Star Technology modular combustion and rocket modules. */
        enum class ModuleType(val displayName: String, val machineId: ResourceLocation?, val tier: Voltage, val baseAmps: Int, val boostAmps: Int, val lubricantFluid: ResourceLocation, val lubricantMbPerPeriod: Double, val oxidizerFluid: ResourceLocation, val oxidizerMbPerPeriod: Double) {
            UCM("UCM (LuV)", CompatGregtechCombustion.START_T1_COMBUSTION, Voltage.LuV, 1, 5, CompatGregtechCombustion.LUBRICANT, 100.0, CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID, 324.0), SCM("SCM (ZPM)", CompatGregtechCombustion.START_T2_COMBUSTION, Voltage.ZPM, 1, 6, CompatGregtechCombustion.LUBRICANT, 200.0, CompatGregtechCombustion.RED_FUMING_NITRIC_ACID, 432.0), SRM("SRM (UV)", CompatGregtechCombustion.START_T3_COMBUSTION, Voltage.UV, 2, 8, CompatGregtechCombustion.TUNGSTEN_DISULFIDE, 200.0, CompatGregtechCombustion.DIOXYGEN_DIFLUORIDE, 756.0), NRM("NRM (UEV)", CompatGregtechCombustion.START_T4_COMBUSTION, Voltage.UEV, 2, 12, CompatGregtechCombustion.TUNGSTEN_DISULFIDE, 400.0, CompatGregtechCombustion.FERROCENIUM_SUPEROXIDE, 864.0);
            /** The addon that turns on this module's oxidizer boost: t1 for UCM up to t4 for NRM. */
            val oxidizerAddonId get() = "start_core:t" + (ordinal + 1) + "_oxidizer_boost"
            val availableFuels get() = if (this == SRM || this == NRM) ROCKET_FUELS else COMBUSTION_FUELS
            val defaultFuel get() = availableFuels[0]
            fun next() = entries[(ordinal + 1) % entries.size]

            fun stepFuel(current: Fuel?, step: Int): Fuel {
                val fuels = availableFuels
                val idx = fuels.indexOf(current)
                return if (idx < 0) defaultFuel else fuels[(idx + step + fuels.size) % fuels.size]
            }

            companion object {
                val COMBUSTION_FUELS = listOf(Fuel.CETANE_DIESEL, Fuel.HIGH_OCTANE_GASOLINE, Fuel.GASOLINE, Fuel.DIESEL, Fuel.BIO_DIESEL)
                val ROCKET_FUELS = listOf(Fuel.ROCKET_FUEL, Fuel.RP_1, Fuel.MONOMETHYLHYDRAZINE, Fuel.SORBITOL_HYPERGOLIC_FUEL)
                fun fromMachineId(id: ResourceLocation?) = entries.firstOrNull { it.machineId == id }
                fun fromNameOrDefault(name: String) = entries.firstOrNull { it.name.equals(name, ignoreCase = true) || it.displayName.equals(name, ignoreCase = true) } ?: UCM
            }
        }

        /** The 8 docked module slots of a Modular Combustion Frame, saved as JSON in the node's properties. */
        class SlotConfig {
            val slots = Array(MAX_SLOTS) { Slot(it, Toggle.OFF, ModuleType.UCM, Fuel.CETANE_DIESEL, Toggle.ON) }
            fun getSlot(index: Int) = slots[index]
            val activeSlots: List<Slot> get() = slots.filter { it.enabled == Toggle.ON }
            val activeSlotCount get() = activeSlots.size

            fun fillAll(type: ModuleType) {
                for (slot in slots) {
                    slot.enabled = Toggle.ON
                    slot.setModuleType(type)
                    slot.setFuel(Fuel.CETANE_DIESEL)
                    slot.oxidizerBoosted = Toggle.ON
                }
            }

            fun clearAll() { for (slot in slots) slot.enabled = Toggle.OFF }
            fun saveToNode(node: CoreModelNode) { node.properties.set(CompatGregtech.Properties.MCF_SLOTS_DATA, JsonArray().apply { for (slot in slots) add(slot.toJson()) }.toString()) }

            companion object {
                const val MAX_SLOTS = 8

                fun readFromNode(node: CoreModelNode): SlotConfig {
                    try {
                        val config = SlotConfig()
                        for (elem in JsonParser.parseString(node.properties.get(CompatGregtech.Properties.MCF_SLOTS_DATA)).asJsonArray) {
                            if (!elem.isJsonObject) continue
                            val slot = Slot.fromJson(elem.asJsonObject)
                            if (slot.slotIndex in 0 until MAX_SLOTS) config.slots[slot.slotIndex] = slot
                        }
                        return config
                    } catch (e: Exception) { return SlotConfig() }
                }
            }
        }
    }
}
