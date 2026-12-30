package com.gregsheet.compat
import com.google.gson.*
import com.gregtechceu.gtceu.api.gui.widget.PatternPreviewWidget
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity
import com.gregtechceu.gtceu.api.machine.MachineDefinition
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition
import com.gregtechceu.gtceu.api.machine.feature.*
import com.gregtechceu.gtceu.api.machine.feature.multiblock.*
import com.gregtechceu.gtceu.api.machine.multiblock.PartAbility
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic
import com.gregtechceu.gtceu.api.pattern.*
import com.gregtechceu.gtceu.api.pattern.predicates.*
import com.gregtechceu.gtceu.api.pattern.util.RelativeDirection
import com.gregtechceu.gtceu.common.block.*
import com.gregsheet.GregsheetMod
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.CompatGregtechHardware.CoilModifiers.CoilMachineKind
import com.gregsheet.core.*
import com.gregsheet.core.CoreCatalogParts.Category
import com.gregsheet.core.CoreCatalogParts.StructureDef
import com.gregsheet.core.CoreCatalogParts.StructurePart
import com.gregsheet.viewer.ViewerEmi
import com.lowdragmc.lowdraglib.client.model.custommodel.ICTMPredicate
import com.lowdragmc.lowdraglib.gui.widget.SceneWidget
import com.lowdragmc.lowdraglib.utils.DummyWorld
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.*
import com.mojang.math.Axis
import dev.emi.emi.api.EmiApi
import dev.emi.emi.api.recipe.*
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Supplier
import kotlin.math.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.*
import net.minecraft.core.*
import net.minecraft.network.chat.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.FastColor
import net.minecraft.world.item.*
import net.minecraft.world.level.BlockAndTintGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.levelgen.structure.BoundingBox
import net.minecraft.world.phys.*
import net.minecraftforge.registries.ForgeRegistries
import org.joml.Vector3f
object CompatGregtechMultiblocks {
    /**
     * Casings run together into one machine only once their multiblock is assembled; before that each is a block of its own. GregTech joins equal casings
     * wherever they touch and tells the client nothing about them, so the blocks come from the world's server, which runs in the same game
     * (`MixinMultiblocks`). On someone else's server they join as GregTech does it. Glass and lamps, which people build with, always join.
     * Inside a multiblock a casing joins with every full block beside it, also of another kind, so the edge runs once around the whole machine and not
     * around each section (the user asked for it). Only coils and fusion casings keep to their own kind: a coil's tube and the lines of light between
     * fusion casings end there.
     */
    object Assembled {
        /** By controller. */
        val blocks = ConcurrentHashMap<GlobalPos, Set<BlockPos>>()

        /** Whether GregTech alone decides how a block joins. */
        fun untouched(state: BlockState) = !Minecraft.getInstance().hasSingleplayerServer() || !state.canOcclude() || state.block is LampBlock

        /** In a 3D preview, which has a small world of its own, a multiblock is always assembled. */
        fun together(level: BlockAndTintGetter, state: BlockState, a: BlockPos, b: BlockPos): Boolean {
            if (level is DummyWorld || untouched(state)) { return true }
            val here = Minecraft.getInstance().level?.dimension()
            return blocks.any { (controller, all) -> controller.dimension() == here && a in all && b in all }
        }

        fun join(same: ICTMPredicate, level: BlockAndTintGetter, state: BlockState, pos: BlockPos, other: BlockState, otherPos: BlockPos,
            side: Direction): Boolean {
            if (!together(level, state, pos, otherPos)) { return false }
            if (same.isConnected(level, state, pos, other, otherPos, side)) { return true }
            if (untouched(state) || !other.isCollisionShapeFullBlock(level, otherPos)) { return false }
            val looks = keyOf(state.getAppearance(level, pos, side, other, otherPos).block)?.path ?: return false
            return !has(looks, "coil") && !looks.startsWith("fusion_casing")
        }

        fun assembled(machine: MultiblockState) {
            val all = machine.getCache().toHashSet()
            blocks[at(machine)] = all
            Reports.apart.remove(at(machine))
            redraw(all)
        }

        fun broken(machine: MultiblockState) {
            val all = blocks.remove(at(machine)) ?: return
            Reports.apart[at(machine)] = all
            redraw(all)
        }

        fun at(machine: MultiblockState): GlobalPos = GlobalPos.of(machine.world.dimension(), machine.controllerPos)

        fun redraw(all: Set<BlockPos>) = Minecraft.getInstance().execute {
            BoundingBox.encapsulatingPositions(all).ifPresent {
                Minecraft.getInstance().levelRenderer.setBlocksDirty(it.minX(), it.minY(), it.minZ(), it.maxX(), it.maxY(), it.maxZ())
            }
        }
    }

    /**
     * The plasma of a running fusion reactor (`MixinFusionRing`): three strands wound around a white core, turning, in a soft glow. The user picked it over one
     * plain tube, pulses that race around, and lightning.
     */
    object Plasma {
        const val TURNS = 14
        val core = Tube(.07, 40, 4)
        val strands = List(3) { Tube(.07, 140, 5, .24, it * 2 * PI / 3) }
        /** With how strong each is. */
        val glow = listOf(Tube(.34, 40, 8) to .13f, Tube(.46, 40, 8) to .08f, Tube(.6, 40, 8) to .045f)

        /** A tube along a circle around the y axis, or wound around that circle so far away from it. Every four points are one of its faces, seen from outside. */
        class Tube(width: Double, steps: Int, sides: Int, away: Double = 0.0, from: Double = 0.0) {
            val points = (0 until steps).flatMap { i -> (0 until sides).flatMap { j -> listOf(i to j, i to j + 1, i + 1 to j + 1, i + 1 to j) } }.map { (i, j) ->
                val at = 2 * PI * i / steps
                val ahead = middle(at + .001, away, from).subtract(middle(at, away, from)).normalize()
                val out = Vec3(0.0, 1.0, 0.0).cross(ahead).normalize()
                val round = 2 * PI * j / sides
                middle(at, away, from).add(out.scale(cos(round) * width)).add(ahead.cross(out).scale(sin(round) * width)).toVector3f()
            }

            fun draw(pose: PoseStack, to: VertexConsumer, color: Int, alpha: Float) {
                val matrix = pose.last().pose()
                val (red, green, blue) = listOf(FastColor.ARGB32.red(color), FastColor.ARGB32.green(color), FastColor.ARGB32.blue(color))
                points.forEach { to.vertex(matrix, it.x, it.y, it.z).color(red, green, blue, (alpha * 255).toInt()).endVertex() }
            }
        }

        fun middle(at: Double, away: Double, from: Double): Vec3 {
            val turn = at * TURNS + from
            val radius = 6 + away * cos(turn)
            return Vec3(cos(at) * radius, away * sin(turn), sin(at) * radius)
        }

        fun draw(pose: PoseStack, axis: Direction.Axis, color: Int, alpha: Float, seconds: Float) {
            when (axis) {
                Direction.Axis.X -> pose.mulPose(Axis.ZP.rotationDegrees(90f))
                Direction.Axis.Z -> pose.mulPose(Axis.XP.rotationDegrees(90f))
                Direction.Axis.Y -> {}
            }
            pose.mulPose(Axis.YP.rotation(seconds / 2))
            val buffers = Minecraft.getInstance().renderBuffers().bufferSource()
            val solid = buffers.getBuffer(RenderType.debugQuads())
            core.draw(pose, solid, -1, alpha)
            strands.forEachIndexed { i, strand -> strand.draw(pose, solid, if (i == 0) FastColor.ARGB32.lerp(.35f, color, -1) else color, alpha) }
            val light = buffers.getBuffer(RenderType.lightning())
            glow.forEach { (tube, strong) -> tube.draw(pose, light, color, strong * alpha) }
        }
    }

    /**
     * How a multiblock is doing, for a look at any of its blocks, as the controller may be out of sight. Only the machine on the server knows, so each look
     * asks for the next look.
     */
    object Reports {
        /** The tier comes from the energy hatches. One without recipes says nothing. */
        class Report(val tier: Voltage?, val says: List<Component>)
        val latest = ConcurrentHashMap<GlobalPos, Report>()
        /** The blocks of multiblocks that came apart, by controller, until they are assembled again: GregTech forgets them. */
        val apart = ConcurrentHashMap<GlobalPos, Set<BlockPos>>()

        /** Null when there is no controller (any more). */
        fun of(controller: GlobalPos): Report? {
            val server = Minecraft.getInstance().singleplayerServer ?: return null
            server.execute {
                val level = server.getLevel(controller.dimension())?.takeIf { it.isLoaded(controller.pos()) }
                val machine = (level?.getBlockEntity(controller.pos()) as? IMachineBlockEntity)?.metaMachine as? IMultiController
                latest.compute(controller) { _, _ -> machine?.let { report(it) } }
            }
            return latest[controller]
        }

        fun report(machine: IMultiController): Report {
            if (!machine.isFormed) { return Report(null, listOf(coloured(label("jade.apart"), Theme.PROBLEM))) }
            val broken = machine.parts.any { it is IMaintenanceMachine && it.hasMaintenanceProblems() }
            // Without energy hatches the tier is 0, which would be ULV.
            return Report((machine as? ITieredMachine)?.tier?.takeIf { it > 0 }?.let { Voltage.getByIndex(it) },
                listOfNotNull((machine as? IRecipeLogicMachine)?.recipeLogic?.let { work(it) },
                    if (broken) coloured(label("jade.maintenance"), Theme.CAUTION) else null))
        }

        fun work(logic: RecipeLogic): Component {
            // Why it waits, or why a recipe it has the items for does not start; nothing when it has nothing to do.
            val reason = logic.fancyTooltip.firstOrNull()
            return when {
                logic.isSuspend -> label("jade.off")
                logic.isWorking -> coloured(label("jade.running", (logic.progressPercent * 100).toInt()), Theme.POWER)
                reason != null -> coloured(Component.empty().append(reason), Theme.PROBLEM)
                logic.isWaiting -> coloured(label("jade.stuck"), Theme.PROBLEM)
                else -> label("jade.idle")
            }
        }

        fun coloured(text: MutableComponent, color: Int): Component = text.withStyle { it.withColor(color) }

        /** The tier of the controller under the crosshair; null for any other block. */
        fun lookedAt(): Voltage? {
            val hit = Minecraft.getInstance().hitResult as? BlockHitResult ?: return null
            return of(GlobalPos.of(Minecraft.getInstance().level!!.dimension(), hit.blockPos).takeIf(Assembled.blocks::containsKey) ?: return null)?.tier
        }
    }

    object Scanner {
        fun scan(emiRecipeManager: Any?) {
            if (!ModCompat.isGTLoaded()) return
            try {
                for (def in CompatGregtechReflection.machines ?: listOf()) {
                    try {
                        processScannedMachineDefinition(def)
                    } catch (t: Throwable) { GregsheetMod.LOGGER.debug("[Gregsheet] [Scanner] Failed to process machine definition: {}", t.message) }
                }
            } catch (t: Throwable) {
                GregsheetMod.LOGGER.warn("[Gregsheet] [Scanner] GTCEu Registry scan failed: {}", t.message)
            }
            if (ModCompat.isEmiLoaded()) EmiGTCEuScanner.scan(emiRecipeManager)
        }

        fun processScannedMachineDefinition(def: MachineDefinition) {
            val id = def.id
            val caps = CompatGregtechMachines.Analyzer.analyze(id, def)
            if (caps.build == Build.MULTIBLOCK) CoreCatalogMultiblocks.registerMultiblock(id)
            if (caps.isCoilWorkable) CoreCatalogMultiblocks.registerCoilMultiblock(id, null)
            if (caps.isTurbine) CoreCatalogMultiblocks.registerTurbine(id, null, caps.turbineTier, caps.turbineBaseEnergy)
            if (caps.isSteam) { CoreCatalogMultiblocks.registerSteamMultiblock(id, caps.defaultParallel, caps.steamDrainRate) }
            else if (caps.defaultParallel > 1) { CoreCatalogMultiblocks.registerDefaultParallel(id, caps.defaultParallel) }
            if (caps.supportsParallelHatch == ON) CoreCatalogMultiblocks.registerParallelHatchMultiblock(id)
            if (caps.supportsBatchMode == ON) CoreCatalogMultiblocks.registerBatchModeMultiblock(id)
            if (caps.supportsThroughputBoosting == ON) CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(id)
            if (caps.supportsBulkProcessing == ON) CoreCatalogMultiblocks.registerBulkProcessingMultiblock(id)
            if (caps.supportsOverpressure == ON) CoreCatalogMultiblocks.registerOverpressureMultiblock(id)
            if (caps.supportsLaserHatch == ON) CoreCatalogMultiblocks.registerLaserHatchMultiblock(id)
            if (caps.hasNativePerfectOverclock == ON) CoreCatalogMultiblocks.registerPerfectOverclockMachine(id)
            // Register the machine for each of its recipe types, and for the related category of each.
            for (rt in def.recipeTypes.orEmpty()) {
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
                attempt {
                    val manager = rm ?: (if (ViewerEmi.Lifecycle.isEmiRecipeBakingComplete()) attempt { EmiApi.getRecipeManager() } else null) ?: return
                    if (manager is EmiRecipeManager) {
                        for (cat in manager.categories ?: return) {
                            if (!isMultiblockCategoryPath(cat?.id?.path)) continue
                            manager.getRecipes(cat)?.forEach { processGTCEuEmiMultiblockRecipe(it) }
                        }
                        return
                    }
                    val recipes = if (manager is Iterable<*>) manager else Reflect.call(manager, "getRecipes")
                    if (recipes !is Iterable<*>) return
                    for (recipe in recipes) {
                        if (recipe is EmiRecipe && isMultiblockCategoryPath(recipe.category?.id?.path)) processGTCEuEmiMultiblockRecipe(recipe)
                    }
                }
            }

            fun isMultiblockCategoryPath(catPath: String?) = catPath != null
                && (catPath == "multiblock_info" || catPath == "multiblock" || catPath.startsWith("multiblock_") || catPath.endsWith("_multiblock"))

            fun processGTCEuEmiMultiblockRecipe(recipe: EmiRecipe?) {
                if (recipe == null) return
                val controllerId = recipe.id
                    ?.let { rid -> if (rid.path.contains("/")) id(rid.namespace + ":" + rid.path.substring(rid.path.lastIndexOf('/') + 1)) else rid } ?: recipe.outputs
                    ?.firstOrNull { it?.id != null }?.id ?: return
                var helixCount = 0
                for (ei in recipe.inputs ?: return) {
                    for (es in ei?.emiStacks ?: continue) {
                        if (es == null) continue
                        val stack = es.itemStack
                        if (blank(stack)) continue
                        val itemId = keyOf(stack.item)
                        if (itemId != null && (ThreadingHelix.fromId(itemId) != null || ThreadingHelix.fromId(itemId.toString()) != null)) {
                            helixCount = maxOf(helixCount, es.amount.toInt())
                        }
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

        fun scanSingle(controllerId: ResourceLocation): StructureDef? {
            if (!ModCompat.isGTLoaded()) return null
            CoreCatalogParts.Structures.getStructureCached(controllerId)?.let { return it }
            val def = CompatGregtechReflection.getMachineDefinition(controllerId) ?: return null
            return attempt { scanDefinition(controllerId, def) }
        }

        fun scan() {
            if (!ModCompat.isGTLoaded()) return
            var count = 0
            for (def in CompatGregtechReflection.machines ?: return) { attempt { if (scanDefinition(def.id, def) != null && ++count % 3 == 0) Thread.yield() } }
        }

        /** Builds and registers the structure of a multiblock definition from its preview shapes; null if it has none. */
        fun scanDefinition(controllerId: ResourceLocation, def: MachineDefinition): StructureDef? {
            if (def !is MultiblockMachineDefinition) return null
            val variants = def.matchingShapes.orEmpty().mapNotNullTo(ArrayList()) { shape ->
                (Reflect.call(shape, "getBlocks") as? Array<Array<Array<Any?>?>?>)?.let { parseShapeToDef(controllerId, it) }
            }
            return if (variants.isEmpty()) null else finalizeAndRegisterStructure(controllerId, def, variants)
        }

        fun parseShapeToDef(controllerId: ResourceLocation, blockGrid: Array<Array<Array<Any?>?>?>): StructureDef? {
            try {
                val partCounts = LinkedHashMap<ResourceLocation, Int>()
                val partNames = HashMap<ResourceLocation, String>()
                for (plane in blockGrid) {
                    for (row in plane ?: continue) { for (bInfo in row ?: continue) { if (bInfo != null) countBlockInfo(bInfo, partCounts, partNames) } }
                }
                if (partCounts.isEmpty()) return null
                val parts = ArrayList<StructurePart>()
                val slots = CoreCatalogParts.Structures.StructureSlotCounts()
                for ((pId, amount) in partCounts) {
                    val category = CoreMods.classifyBOMPart(pId)
                    PartsResolver.accumulateStructureSlots(pId, category, amount, slots)
                    if (pId != controllerId) {
                        parts.add(StructurePart(pId,
                            partNames[pId]?.takeIf { isValidDisplayName(it) } ?: CoreCatalogParts.Structures.formatMachineName(pId.path), amount, category))
                    }
                }
                val controllerName = CoreCatalogParts.Structures.formatMachineName(controllerId.path)
                parts.add(0, StructurePart(controllerId, controllerName, 1, Category.CONTROLLER))
                return StructureDef(controllerId, controllerName, parts, slots.coilSlots, slots.energyHatchSlots, slots.inputBusSlots, slots.outputBusSlots,
                    slots.inputHatchSlots, slots.outputHatchSlots, slots.maintenanceSlots)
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
            attempt {
                val hn = stack?.hoverName?.string
                if (hn != null && isValidDisplayName(hn)) {
                    cache[key] = hn
                    return hn
                }
            }
            return if (id != null) CoreCatalogParts.Structures.formatMachineName(id.path) else ""
        }

        fun invalidateTextCaches() {
            ITEM_NAME_CACHE.clear()
            BLOCK_NAME_CACHE.clear()
        }

        fun isValidDisplayName(name: String?) =
            name != null && !name.isBlank() && !name.startsWith("block.") && !name.startsWith("item.") && !name.startsWith("tagprefix.")

        fun finalizeAndRegisterStructure(controllerId: ResourceLocation, def: MachineDefinition, rawVariants: MutableList<StructureDef>): StructureDef {
            rawVariants.sortBy { d -> d.parts.sumOf { it.amount } }
            val largest = rawVariants.last()
            val patternRes = Patterns.scanPattern(def)
            val supportsCoilAbility = "HEATING_COILS" in patternRes.allowedAbilities
                || CompatGregtechHardware.CoilModifiers.getCoilMachineKind(controllerId) != CoilMachineKind.GENERIC
            val maxCoil = if (supportsCoilAbility) rawVariants.maxOf { it.coilSlotCount } else 0
            val maxEnergy = when {
                patternRes.maxEnergyHatches > 0 -> patternRes.maxEnergyHatches
                "INPUT_ENERGY" in patternRes.allowedAbilities -> 2
                else -> rawVariants.maxOf { it.energyHatchSlotCount }
            }
            val maxMaint = if (patternRes.maxMaintenanceHatches > 0) patternRes.maxMaintenanceHatches else rawVariants.maxOf { it.maintenanceSlotCount }
            val finalAbilities = HashSet(patternRes.allowedAbilities)
            if (supportsCoilAbility && maxCoil > 0) {
                finalAbilities.add("HEATING_COILS")
                CoreCatalogMultiblocks.registerCoilMultiblock(controllerId, null)
            }
            else { finalAbilities.remove("HEATING_COILS") }
            val sanitizedParts = if (supportsCoilAbility) largest.parts else coilsAsCasings(largest.parts)
            // Coil-looking blocks of a machine without coil bonuses are plain casings.
            val sanitizedVariants = if (supportsCoilAbility) rawVariants else rawVariants.map { v ->
                    StructureDef(v.controllerId, v.controllerName, coilsAsCasings(v.parts), 0, v.energyHatchSlotCount, v.inputBusSlotCount,
                        v.outputBusSlotCount, v.inputHatchSlotCount, v.outputHatchSlotCount, v.maintenanceSlotCount,
                        Collections.unmodifiableSet(HashSet(v.allowedAbilities).apply { remove("HEATING_COILS") }), v.candidateBlocks)
                }
            val allCandidates = HashSet(patternRes.candidateBlocks)
            for (p in sanitizedParts) p.itemId?.let { allCandidates.add(it) }
            val canonicalDef = StructureDef(largest.controllerId, largest.controllerName, sanitizedParts, maxCoil, maxEnergy,
                rawVariants.maxOf { it.inputBusSlotCount }, rawVariants.maxOf { it.outputBusSlotCount }, rawVariants.maxOf { it.inputHatchSlotCount },
                rawVariants.maxOf { it.outputHatchSlotCount }, maxMaint, Collections.unmodifiableSet(finalAbilities),
                Collections.unmodifiableSet(allCandidates))
            CoreCatalogParts.Structures.registerStructure(canonicalDef, sanitizedVariants)
            return canonicalDef
        }

        fun coilsAsCasings(parts: List<StructurePart>) =
            parts.map { if (it.category == Category.COIL) StructurePart(it.itemId, it.displayName, it.amount, Category.CASING) else it }
    }

    object Patterns {
        /** GTCEu's PartAbility constants (the hatch kinds) with their names. */
        val KNOWN_PART_ABILITIES: Map<PartAbility, String> = IdentityHashMap<PartAbility, String>().apply {
            for (f in PartAbility::class.java.fields) {
                if (Modifier.isStatic(f.modifiers)) (Reflect.getStatic(PartAbility::class.java, f.name) as? PartAbility)?.let { put(it, f.name.uppercase()) }
            }
        }

        val STAR_T_THREADING_PRESENT = toggle(Reflect.field(Reflect.cls("com.startechnology.start_core.machine.threading.StarTThreadingStatBlocks"),
            "statBlocks") != null)

        /** Recipe modifier name -> abilities it gives the multiblock. */
        val MODIFIER_ABILITIES = HashMap<String, List<String>>().apply {
            fun gives(abilities: List<String>, vararg modifierNames: String) { for (name in modifierNames) put(name, abilities) }
            gives(listOf("PARALLEL_HATCH"), "PARALLEL_HATCH", "ABSOLUTE_PARALLEL")
            gives(listOf("BATCH_MODE"), "BATCH_MODE")
            gives(listOf("HEATING_COILS"), "EBF_OC", "EBF_OVERCLOCK", "ELECTRIC_BLAST_FURNACE", "HELL_FORGE_OC", "CRACKER_OC", "CRACKER_OVERCLOCK",
                "CRACKING_UNIT", "PYROLYSE_OVEN_OC", "PYROLYSE_OVEN_OVERCLOCK", "PYROLYSE_OVEN", "CHEMICAL_REACTOR_OC", "CHEMICAL_REACTOR_OVERCLOCK",
                "CHEMICAL_PLANT", "VACUUM_CHEMICAL_REACTION_CHAMBER", "LIQUEFACTION", "LIQUEFACTION_TOWER")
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
        /** What there is more of when a part of the multiblock repeats: layers (a tower), rows of a layer, or columns (the Assembly Line). */
        enum class Grows { LAYERS, ROWS, COLUMNS }
        /**
         * A multiblock the way it is built: its layers from the lowest up, each seen from above with the front at the bottom (rows from the back to the front,
         * letters from left to right for a player before the controller). [repeats] has the layers, rows or columns that may repeat, and how often.
         */
        data class Plan(val layers: List<List<String>>, val grows: Grows, val repeats: Map<Int, IntRange>, val legend: List<Legend>) {
            /** Which letter each rule of GregTech's pattern got. */
            var letters: Map<TraceabilityPredicate, Char> = mapOf()
        }

        object Plans {
            /** Worked out once per controller; an empty Optional when it has no pattern. */
            val KNOWN = ConcurrentHashMap<ResourceLocation, java.util.Optional<Plan>>()
        }

        fun plan(controllerId: ResourceLocation?): Plan? {
            if (controllerId == null || !ModCompat.isGTLoaded()) return null
            // GregTech builds the pattern with its own code, which may fail.
            return Plans.KNOWN.computeIfAbsent(controllerId) { java.util.Optional.ofNullable(attempt { buildPlan(it) }) }.orElse(null)
        }

        /** Width, depth and height of the smallest one that can be built; null for what is no multiblock. Much less work than its [plan]. */
        fun size(controllerId: ResourceLocation): List<Int>? = attempt {
            val pattern = (CompatGregtechReflection.getMachineDefinition(controllerId) as MultiblockMachineDefinition).patternFactory.get()
            val grid = Reflect.get(pattern, "blockMatches") as Array<Array<Array<TraceabilityPredicate?>>>
            val along = listOf(grid[0][0].size, grid[0].size, pattern.aisleRepetitions.sumOf { it[0] })
            listOf(RelativeDirection.LEFT, RelativeDirection.FRONT, RelativeDirection.UP).map { way -> along[pattern.structureDir.indexOfFirst { it.isSameAxis(way) }] }
        }

        /** GregTech's own letters are gone once the pattern is built: each different predicate gets one, the controller S and air a dot. */
        fun buildPlan(controllerId: ResourceLocation): Plan? {
            val def = CompatGregtechReflection.getMachineDefinition(controllerId) as? MultiblockMachineDefinition ?: return null
            val pattern = def.patternFactory?.get() ?: return null
            val grid = Reflect.get(pattern, "blockMatches") as? Array<Array<Array<TraceabilityPredicate?>>> ?: return null
            val letters = IdentityHashMap<TraceabilityPredicate, Char>()
            val counts = HashMap<Char, Int>()
            var next = 'A'
            // A pattern is slices of rows of letters, and each multiblock says which way those three go. A slice with a fixed number of repeats is written out.
            val ways = pattern.structureDir
            val times = pattern.aisleRepetitions.map { it[0]..it[1] }
            val places = listOf(grid[0][0].indices.toList(), grid[0].indices.toList(),
                grid.indices.flatMap { i -> List(if (times[i].first == times[i].last) times[i].first else 1) { i } })
            fun along(i: Int, vararg forward: RelativeDirection) = if (ways[i] in forward) places[i] else places[i].reversed()
            val at = IntArray(3)
            fun <T> each(way: RelativeDirection, make: () -> T): List<T> {
                val i = ways.indexOfFirst { it.isSameAxis(way) }
                return along(i, way).map {
                    at[i] = it
                    make()
                }
            }
            // The machine's left is the right of a player who looks at its front
            val layers = each(RelativeDirection.UP) {
                each(RelativeDirection.FRONT) {
                    each(RelativeDirection.LEFT) {
                        val p = grid[at[2]][at[1]][at[0]]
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
                    legend.add(Legend(c, counts[c] ?: 0, Role.CONTROLLER, ItemStack(item(controllerId) ?: Items.AIR),
                        listOf(Choice(listOf(def.descriptionId?.let { net.minecraft.network.chat.Component.translatable(it).string } ?: controllerId.path), listOf(), 0, 0))))
                    continue
                }
                legend.add(legend(c, counts[c] ?: 0, p.common + p.limited))
            }
            if (counts.containsKey('·')) legend.add(Legend('·', counts['·'] ?: 0, Role.AIR, ItemStack.EMPTY, listOf()))
            val grows = when {
                ways[2].isSameAxis(RelativeDirection.UP) -> Grows.LAYERS
                ways[2].isSameAxis(RelativeDirection.FRONT) -> Grows.ROWS
                else -> Grows.COLUMNS
            }
            val slices = along(2, RelativeDirection.UP, RelativeDirection.FRONT, RelativeDirection.LEFT)
            return Plan(layers, grows, slices.indices.associateWith { times[slices[it]] }.filterValues { it.first != it.last }, legend).also { it.letters = letters }
        }

        /** What any of these rules allows: the plain blocks (casings) first, then the hatches that may stand in for them. */
        fun legend(letter: Char, count: Int, rules: List<SimplePredicate>): Legend {
            val choices = ArrayList<Choice>()
            var icon = ItemStack.EMPTY
            var coil = OFF
            for ((rule, blocks) in rules.map { it to collectPredicateBlocks(it).distinct() }.filter { it.second.isNotEmpty() }
                .sortedBy { (_, blocks) -> partAbilitiesOf(blocks[0]).isNotEmpty() }) {
                if (blocks.any { it is CoilBlock }) coil = ON
                // A hatch predicate lists every tier: the kinds all its blocks share name it
                val kinds = blocks.map { partAbilitiesOf(it) }.reduce { a, b -> a.intersect(b).toHashSet() }
                if (icon.isEmpty) icon = ItemStack(blocks[0].asItem())
                choices.add(Choice(if (kinds.isEmpty()) blocks.map { it.name.string }.distinct() else listOf(), kinds.sorted(), rule.minCount, rule.maxCount))
            }
            val role = when {
                coil == ON -> Role.COIL
                choices.all { it.names.isEmpty() } -> Role.PART
                choices.any { it.names.isEmpty() } -> Role.HATCH
                else -> Role.CASING
            }
            return Legend(letter, count, role, icon, choices)
        }

        data class PatternScanResult(val allowedAbilities: Set<String>, val candidateBlocks: Set<ResourceLocation>, val maxEnergyHatches: Int,
            val maxMaintenanceHatches: Int) {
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

        fun scanPattern(machineDef: MachineDefinition): PatternScanResult {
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
            val finalMaxEnergy = if (ctx.maxEnergyHatches == 0 && ("INPUT_ENERGY" in ctx.abilities || "OUTPUT_ENERGY" in ctx.abilities)) 2
                else ctx.maxEnergyHatches
            return PatternScanResult(Collections.unmodifiableSet(ctx.abilities), Collections.unmodifiableSet(ctx.candidateBlocks), finalMaxEnergy,
                ctx.maxMaintenanceHatches)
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
        fun isFunctionalCoilMultiblock(multiDef: MultiblockMachineDefinition) =
            !multiDef.isGenerator && (CompatGregtechHardware.CoilModifiers.getCoilMachineKind(multiDef.id) != CoilMachineKind.GENERIC)
        fun isEnergyHatchAbility(typeUpper: String) =
            typeUpper.contains("INPUT_ENERGY") || typeUpper == "INPUT_LASER" || typeUpper.contains("OUTPUT_ENERGY") || typeUpper == "OUTPUT_LASER"
        /** Names of the GregTech part abilities (hatch kinds) that accept this block. */
        fun partAbilitiesOf(b: Block) = KNOWN_PART_ABILITIES.mapNotNullTo(HashSet()) { (ability, name) -> name.takeIf { ability.isApplicable(b) } }

        fun collectPredicateBlocks(sp: SimplePredicate): List<Block> {
            val list = ArrayList<Block>()
            if (sp is PredicateBlocks && sp.blocks != null) { sp.blocks.filterNotNullTo(list) }
            else if (sp is PredicateStates && sp.states != null) { sp.states.mapNotNullTo(list) { it?.block } }
            else {
                (Reflect.get(sp, "candidates") as? Supplier<*>)?.let { supplier ->
                    // The candidates are built by GTCEu code and may fail.
                    attempt { (supplier.get() as? Array<*>)?.mapNotNullTo(list) { extractBlockFromCandidate(it) } }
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
            if (STAR_T_THREADING_PRESENT == ON && multiDef.javaClass.name.lowercase().contains("threading")) abilities.add("THREADING")
        }
    }

    /** Several of one multiblock with one wall between neighbours: a casing, a coil and most hatches may belong to two at once ([IMultiPart.canShared]). */
    object SharedWalls {
        /** Where one of them stands: its left corner at the back, and whether it looks the other way. */
        class Spot(val x: Int, val z: Int, val facing: Facing) {
            /** The letter of that layer at a place counted from the corner. */
            fun of(layer: List<String>, x: Int, z: Int) = if (facing == Facing.NORMAL) layer[z][x] else layer[layer.size - 1 - z][layer[0].length - 1 - x]
        }

        /** The card's machines built together: all layers as one plan, how many blocks that saves, and how many buses and hatches two of them must share ([double]). */
        class Joined(val plan: Patterns.Plan, val saves: Int, val double: Int)

        /** Every way to build [count] of the card's machine that shares walls; none for a machine whose walls cannot be shared. */
        fun choices(node: CoreModelNode, count: Int): Map<Walls, Joined> {
            if (count < 2) return mapOf()
            val parts = node.adapter.resolveStructureParts(node, OFF)
            val one = written(Patterns.plan(node.machineIcon) ?: return mapOf(), parts.sumOf { it.amount })
            return Walls.entries.associateWith {
                val all = join(one, it, count)
                Joined(all, blocks(one.layers) * count - blocks(all.layers), double(one, spots(one, it, count), hatches(one, parts)))
            }.filterValues { it.saves > 0 }
        }

        /** How many of each block the card's shared walls save: the casings and coils first, and a hatch only where nothing else may stand. */
        fun saved(node: CoreModelNode, parts: List<StructurePart>, count: Int): Map<ResourceLocation, Int> {
            val plan = Patterns.plan(node.machineIcon) ?: return mapOf()
            val one = written(plan, parts.sumOf { it.amount })
            val spots = spots(one, node.walls!!, count)
            val all = join(one, node.walls!!, count).legend.associate { it.letter to it.count }
            val saved = HashMap<ResourceLocation, Int>()
            var casing: ResourceLocation? = null
            for (l in one.legend) {
                var spare = l.count * count - all.getValue(l.letter)
                if (spare == 0) continue
                val rules = plan.letters.filterValues { it == l.letter }.keys.flatMap { it.common + it.limited }
                val fits = rules.flatMap { Patterns.collectPredicateBlocks(it) }.mapTo(HashSet()) { keyOf(it) }
                for (part in parts.sortedByDescending { it.amount }) {
                    if (part.itemId !in fits || (part.category == Category.HATCH_BUS) != (l.role == Patterns.Role.PART)) continue
                    val n = minOf(spare, part.amount * count - (saved[part.itemId!!] ?: 0))
                    if (n > 0) saved.merge(part.itemId, n, Int::plus)
                    if (casing == null && l.role == Patterns.Role.HATCH) casing = part.itemId
                    spare -= n
                }
            }
            // One bus or hatch for two machines: a casing stands where the second one would have been
            var double = double(one, spots, hatches(one, parts))
            for (part in parts) {
                val path = part.itemId!!.path
                if (casing == null || part.category != Category.HATCH_BUS || !has(path, "input", "output") || has(path, "energy", "laser")) continue
                val n = minOf(double, part.amount * count / 2)
                saved.merge(part.itemId, n, Int::plus)
                saved.merge(casing, -n, Int::plus)
                double -= n
            }
            return saved
        }

        /** How many of one machine's parts are hatches that stand among its casings, and not in a place of their own like the muffler. */
        fun hatches(one: Patterns.Plan, parts: List<StructurePart>) =
            parts.filter { it.category == Category.HATCH_BUS }.sumOf { it.amount } - one.legend.filter { it.role == Patterns.Role.PART }.sumOf { it.count }

        /**
         * How many buses and hatches must stand in a shared wall and work for both machines, when each needs [hatches] of them. Every machine has to keep a number
         * of casings, and one in a shared wall takes a casing's place in both, so with many hatches there is no room for all.
         */
        fun double(one: Patterns.Plan, spots: List<Spot>, hatches: Int): Int {
            val places = one.legend.filter { it.role == Patterns.Role.HATCH }
            val room = places.sumOf { l -> l.count - l.choices.filter { it.names.isNotEmpty() }.sumOf { it.min } }
            val each = minOf(hatches, room)
            val letters = places.map { it.letter }
            val (wide, deep) = one.layers[0][0].length to one.layers[0].size
            // The hatches that find room where no other machine is
            val own = spots.sumOf { s ->
                val others = spots.filter { it !== s }
                val alone = (0 until deep).flatMap { z -> (0 until wide).map { x -> x to z } }.filter { (x, z) ->
                    others.none { s.x + x - it.x in 0 until wide && s.z + z - it.z in 0 until deep }
                }
                minOf(each, alone.sumOf { (x, z) -> one.layers.count { s.of(it, x, z) in letters } })
            }
            return maxOf(0, (2 * spots.size * each - own - spots.size * room + 1) / 2)
        }

        fun blocks(layers: List<List<String>>) = layers.sumOf { layer -> layer.sumOf { row -> row.count { it != ' ' && it != '·' } } }

        /** The plan with other layers, and its letters counted in them. */
        fun with(plan: Patterns.Plan, layers: List<List<String>>) = plan.copy(layers = layers, repeats = mapOf(),
            legend = plan.legend.map { l -> l.copy(count = layers.sumOf { layer -> layer.sumOf { row -> row.count { it == l.letter } } }) })

        /** The plan with the part that repeats written out, as often as it takes to come to [total] blocks. */
        fun written(plan: Patterns.Plan, total: Int): Patterns.Plan {
            fun layers(times: (Int) -> Int) = when (plan.grows) {
                Patterns.Grows.LAYERS -> plan.layers.flatMapIndexed { i, layer -> List(times(i)) { layer } }
                Patterns.Grows.ROWS -> plan.layers.map { it.flatMapIndexed { i, row -> List(times(i)) { row } } }
                Patterns.Grows.COLUMNS -> plan.layers.map { layer -> layer.map { row -> row.mapIndexed { i, c -> "$c".repeat(times(i)) }.joinToString("") } }
            }
            val least = layers { plan.repeats[it]?.first ?: 1 }
            val (at, often) = plan.repeats.entries.singleOrNull() ?: return with(plan, least)
            val more = blocks(layers { if (it == at) often.first + 1 else 1 }) - blocks(least)
            return with(plan, layers { if (it == at) (often.first + (total - blocks(least)) / maxOf(1, more)).coerceIn(often) else 1 })
        }

        /** [count] of them as one plan. */
        fun join(plan: Patterns.Plan, walls: Walls, count: Int) = with(plan, place(plan, spots(plan, walls, count))!!)

        /** Where [count] of them stand. If a side or a back has something of its own (its controller, a hatch for one machine only), those walls stay apart. */
        fun spots(plan: Patterns.Plan, walls: Walls, count: Int): List<Spot> {
            val (wide, deep) = plan.layers[0][0].length to plan.layers[0].size
            val front = if (walls == Walls.TWO_ROWS) (count + 1) / 2 else count
            return sequenceOf(1 to 1, 1 to 0, 0 to 1, 0 to 0).map { (side, back) ->
                List(count) { i ->
                    if (i < front) Spot(i * (wide - side), if (walls == Walls.TWO_ROWS) deep - back else 0, Facing.NORMAL)
                    else Spot((i - front) * (wide - side), 0, Facing.FLIPPED)
                }
            }.first { place(plan, it) != null }
        }

        /** The layers with a machine on every spot, or null when two of them want something else in the same place. */
        fun place(plan: Patterns.Plan, spots: List<Spot>): List<List<String>>? {
            val shared = plan.legend.filter { l ->
                when {
                    l.role == Patterns.Role.CONTROLLER -> false
                    l.role == Patterns.Role.PART -> l.choices.any { c -> c.abilities.any { has(it, "IMPORT", "EXPORT", "ENERGY", "MUFFLER", "STEAM") } }
                    else -> true
                }
            }.map { it.letter }
            val (wide, deep) = plan.layers[0][0].length to plan.layers[0].size
            return plan.layers.map { layer ->
                val all = Array(spots.maxOf { it.z } + deep) { CharArray(spots.maxOf { it.x } + wide) { ' ' } }
                for (s in spots) for (z in 0 until deep) for (x in 0 until wide) {
                    val here = s.of(layer, x, z)
                    val there = all[s.z + z][s.x + x]
                    all[s.z + z][s.x + x] = when { there == ' ' -> here; here == ' ' -> there; here == there && here in shared -> here; else -> return null }
                }
                all.map { String(it) }
            }
        }
    }

    /** A built multiblock in 3D: the picture out of GregTech's own preview in the recipe viewer, turned and placed by us. */
    class Model(preview: PatternPreviewWidget, plan: Patterns.Plan) {
        val scene = Reflect.get(preview, "sceneWidget") as SceneWidget
        val solid = scene.core.filter { !scene.getDummyWorld().getBlockState(it).isAir }
        /** Each block's letter in the plan, found by the rule GregTech checked the block with. */
        val letters = HashMap<BlockPos, Char>().apply {
            for ((pos, rule) in (Reflect.get(preview.patterns[0], "predicateMap") as? Map<BlockPos, TraceabilityPredicate>).orEmpty()) {
                plan.letters[rule]?.let { put(pos, it) }
            }
        }
        /** The letter whose blocks are lit, or null. */
        var lit: Char? = null
        /** Where it is seen from, in degrees round it and above it; its front and one side at first. */
        var turn = -135.0
        var tilt = 25.0
            set(value) { field = value.coerceIn(-89.0, 89.0) }
        var zoom = 1.0
            set(value) { field = value.coerceIn(0.5, 3.0) }
        /** Half of corner to corner, so that it fits however it is turned. */
        val radius = sqrt(Direction.Axis.values().sumOf { axis -> (scene.core.maxOf { it.get(axis) } - scene.core.minOf { it.get(axis) } + 1.0).pow(2) }) / 2

        init { scene.getRenderer().setAfterWorldRender { drawLit() } }

        fun draw(g: GuiGraphics, x: Int, y: Int, size: Int) {
            // It draws at once, so what lies under it has to be drawn first
            g.flush()
            val view = scene.getRenderer()
            view.setFov(FOV)
            view.setCameraLookAt(scene.getCenter(), radius / sin(Math.toRadians(FOV / 2.0)) / zoom, Math.toRadians(turn), Math.toRadians(tilt))
            view.render(g.pose(), x.toFloat(), y.toFloat(), size.toFloat(), size.toFloat(), 0, 0)
            // It leaves these switched off
            RenderSystem.depthMask(true)
            RenderSystem.enableDepthTest()
        }

        /** A light over the lit blocks, and a fainter one through whatever stands before them. */
        fun drawLit() {
            val blocks = letters.filterValues { it == lit }.keys.ifEmpty { return }
            RenderSystem.enableBlend()
            RenderSystem.defaultBlendFunc()
            RenderSystem.depthMask(false)
            RenderSystem.setShader(GameRenderer::getPositionColorShader)
            for (alpha in listOf(THROUGH, SEEN)) {
                if (alpha == SEEN) RenderSystem.enableDepthTest() else RenderSystem.disableDepthTest()
                val quads = Tesselator.getInstance().builder
                quads.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR)
                for (pos in blocks) {
                    for (side in Direction.values()) {
                        if (pos.relative(side) in blocks) continue
                        // The top of a block, turned to this side, just off its surface
                        for ((cx, cz) in listOf(-0.5f to -0.5f, -0.5f to 0.5f, 0.5f to 0.5f, 0.5f to -0.5f)) {
                            val corner = Vector3f(cx, 0.51f, cz).rotate(side.rotation)
                            quads.vertex(pos.x + 0.5 + corner.x, pos.y + 0.5 + corner.y, pos.z + 0.5 + corner.z).color(255, 255, 255, alpha).endVertex()
                        }
                    }
                }
                BufferUploader.drawWithShader(quads.end())
            }
            RenderSystem.depthMask(true)
        }

        /** The letter of the block seen at a point of the picture last drawn, from -1 to 1 rightwards and upwards; null beside the multiblock. */
        fun letterAt(right: Double, up: Double): Char? {
            val eye = Vec3(scene.getRenderer().eyePos)
            val ahead = Vec3(scene.getCenter()).subtract(eye)
            val across = ahead.cross(Vec3(0.0, 1.0, 0.0)).normalize()
            val edge = ahead.length() * tan(Math.toRadians(FOV / 2.0))
            val end = eye.add(ahead.add(across.scale(right * edge)).add(across.cross(ahead).normalize().scale(up * edge)).scale(2.0))
            return letters[solid.filter { AABB(it).clip(eye, end).isPresent }.minByOrNull { AABB(it).clip(eye, end).get().distanceToSqr(eye) }]
        }

        /** Lets go of its memory on the graphics card. */
        fun close() { scene.getRenderer().deleteCacheBuffer() }

        companion object {
            /** Narrow, so that it looks like the block icons rather than like standing right before it. */
            const val FOV = 30f
            /** How strong the light on a lit block is, of 255: where it is seen, and through others. */
            const val SEEN = 90
            const val THROUGH = 45

            /** Null when GregTech has no preview of it, or there is no world yet (the title screen). */
            fun of(controllerId: ResourceLocation, plan: Patterns.Plan) = attempt {
                Model(PatternPreviewWidget.getPatternWidget(CompatGregtechReflection.getMachineDefinition(controllerId) as MultiblockMachineDefinition), plan)
            }
        }
    }

    /** Multiblock structure scanning, part categories and parts-list (BOM) resolution for GTCEu. */
    object PartsResolver {
        fun classifyBOMPart(itemId: ResourceLocation): Category? {
            if (CompatGregtechHardware.Coils.isHeatingCoil(itemId)) return Category.COIL
            val ns = itemId.namespace.lowercase()
            if (ns != "gtceu" && ns != "gregsheet" && !ns.contains("start")) return null
            val path = itemId.path.lowercase()
            if (has(path, "maintenance", "parallel", "hatch", "bus", "target", "source", "import", "export", "augment", "upgrade")) return Category.HATCH_BUS
            return if (has(path, "casing", "pipe", "glass", "wall", "grate", "frame", "coil", "magnet")) Category.CASING else null
        }

        fun resolveStructureParts(node: CoreModelNode, dualLowerTierEnergyHatches: Toggle,
            hatchTierMode: CoreCatalogParts.HatchTierMode): List<StructurePart> = CompatGregtechParts.resolveGTMultiblockParts(node, dualLowerTierEnergyHatches, hatchTierMode)

        fun accumulateStructureSlots(itemId: ResourceLocation, category: Category, amount: Int, slots: CoreCatalogParts.Structures.StructureSlotCounts) {
            if (category == Category.COIL) {
                slots.coilSlots = maxOf(slots.coilSlots, amount)
                return
            }
            val path = itemId.path.lowercase()
            if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch"))
                || has(path, "laser_target", "laser_source")) {
                slots.energyHatchSlots = maxOf(slots.energyHatchSlots, amount)
            }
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
            CETANE_DIESEL("Cetane Diesel", "cetane_boosted_diesel", 720.0), DIESEL("Diesel", "diesel", 480.0), HIGH_OCTANE_GASOLINE("High Octane Gas", "high_octane_gasoline", 3200.0), GASOLINE("Gasoline", "gasoline", 1600.0), BIO_DIESEL("Bio Diesel", "bio_diesel", 256.0), ROCKET_FUEL("Rocket Fuel", "rocket_fuel", 5120.0), RP_1("RP-1", "rp_1", 7680.0), MONOMETHYLHYDRAZINE("Monomethylhydrazine", "monomethylhydrazine", 12800.0), SORBITOL_HYPERGOLIC_FUEL("Sorbitol Hypergolic Fuel",
                "sorbitol_hypergolic_fuel", 20480.0);
            val fluidId: ResourceLocation = id("gtceu:$fluid")!!

            companion object {
                fun fromIdOrDefault(id: String, moduleType: ModuleType) = entries.firstOrNull { it.fluidId.toString().equals(id,
                    ignoreCase = true) || it.name.equals(id, ignoreCase = true) || it.displayName.equals(id, ignoreCase = true) } ?: moduleType.defaultFuel
            }
        }

        /** One docked module slot of the Modular Combustion Frame. */
        class Slot(val slotIndex: Int, var enabled: Toggle, moduleType: ModuleType, chosenFuel: Fuel?, var oxidizerBoosted: Toggle) {
            /** A type that can't burn the fuel gets its own default. */
            var moduleType = moduleType
                set(value) {
                    field = value
                    fuel = fuel
                }

            var fuel = chosenFuel?.takeIf { it in moduleType.availableFuels } ?: moduleType.defaultFuel
                set(value) { field = if (value in moduleType.availableFuels) value else moduleType.defaultFuel }

            fun toJson() = JsonObject().apply {
                addProperty("slot", slotIndex)
                addProperty("enabled", enabled == ON)
                addProperty("type", moduleType.name)
                addProperty("fuel", fuel.name)
                addProperty("oxBoost", oxidizerBoosted == ON)
            }

            companion object {
                fun fromJson(json: JsonObject): Slot {
                    val type = ModuleType.fromNameOrDefault(if (json.has("type")) json.get("type").asString else "UCM")
                    return Slot(if (json.has("slot")) json.get("slot").asInt else 0, toggle(json.has("enabled") && json.get("enabled").asBoolean), type,
                        Fuel.fromIdOrDefault(if (json.has("fuel")) json.get("fuel").asString else "CETANE_DIESEL", type),
                        toggle(!json.has("oxBoost") || json.get("oxBoost").asBoolean))
                }
            }
        }

        /** Star Technology modular combustion and rocket modules. */
        enum class ModuleType(val displayName: String, val machineId: ResourceLocation?, val tier: Voltage, val baseAmps: Int, val boostAmps: Int,
            val lubricantFluid: ResourceLocation, val lubricantMbPerPeriod: Double, val oxidizerFluid: ResourceLocation, val oxidizerMbPerPeriod: Double) {
            UCM("UCM (LuV)", CompatGregtechCombustion.START_T1_COMBUSTION, Voltage.LuV, 1, 5, CompatGregtechCombustion.LUBRICANT, 100.0, CompatGregtechCombustion.WHITE_FUMING_NITRIC_ACID, 324.0), SCM("SCM (ZPM)", CompatGregtechCombustion.START_T2_COMBUSTION, Voltage.ZPM, 1, 6, CompatGregtechCombustion.LUBRICANT, 200.0, CompatGregtechCombustion.RED_FUMING_NITRIC_ACID, 432.0), SRM("SRM (UV)", CompatGregtechCombustion.START_T3_COMBUSTION, Voltage.UV, 2, 8, CompatGregtechCombustion.TUNGSTEN_DISULFIDE, 200.0, CompatGregtechCombustion.DIOXYGEN_DIFLUORIDE, 756.0), NRM("NRM (UEV)",
                CompatGregtechCombustion.START_T4_COMBUSTION, Voltage.UEV, 2, 12, CompatGregtechCombustion.TUNGSTEN_DISULFIDE, 400.0,
                CompatGregtechCombustion.FERROCENIUM_SUPEROXIDE, 864.0);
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
                fun fromNameOrDefault(name: String) =
                    entries.firstOrNull { it.name.equals(name, ignoreCase = true) || it.displayName.equals(name, ignoreCase = true) } ?: UCM
            }
        }

        /** The 8 docked module slots of a Modular Combustion Frame, saved as JSON in the node's properties. */
        class SlotConfig {
            val slots = Array(MAX_SLOTS) { Slot(it, OFF, ModuleType.UCM, Fuel.CETANE_DIESEL, ON) }
            fun getSlot(index: Int) = slots[index]
            val activeSlots: List<Slot> get() = slots.filter { it.enabled == ON }
            val activeSlotCount get() = activeSlots.size

            fun fillAll(type: ModuleType) {
                for (slot in slots) {
                    slot.enabled = ON
                    slot.moduleType = type
                    slot.fuel = Fuel.CETANE_DIESEL
                    slot.oxidizerBoosted = ON
                }
            }

            fun clearAll() { for (slot in slots) slot.enabled = OFF }
            fun saveToNode(node: CoreModelNode) {
                node.properties.set(CompatGregtech.Properties.MCF_SLOTS_DATA, JsonArray().apply { for (slot in slots) add(slot.toJson()) }.toString())
            }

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
