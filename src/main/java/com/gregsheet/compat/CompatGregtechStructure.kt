package com.gregsheet.compat
import com.gregsheet.client.*
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientDialogMachine.Companion.line
import com.gregsheet.client.ClientDialogMachineViews.Structure
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Legend
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Role
import com.gregsheet.core.*
import com.gregtechceu.gtceu.api.gui.factory.MachineUIFactory
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity
import com.gregtechceu.gtceu.api.machine.feature.multiblock.*
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine
import com.gregtechceu.gtceu.api.pattern.*
import com.gregtechceu.gtceu.api.pattern.error.*
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate
import com.lowdragmc.lowdraglib.gui.modular.ModularUIGuiContainer
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.*
import java.util.function.Supplier
import net.minecraft.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.*
import net.minecraft.core.*
import net.minecraft.network.chat.Component
import net.minecraft.util.FastColor.ARGB32
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.*
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraftforge.client.event.*
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.eventbus.api.SubscribeEvent

/**
 * How often each slice of a multiblock is there, of slices one after the other away from the controller's: the numbers that leave the fewest wrong blocks,
 * or one bad block in a tower would make all above it look wrong; of equals the most, as that is how far it was built. [wrong] counts them for a slice that
 * far from the first place.
 */
fun repeats(times: List<IntRange>, wrong: (slice: Int, at: Int) -> Int): List<Int> {
    if (times.all { it.first == it.last }) return times.map { it.first }
    val best = HashMap<Pair<Int, Int>, Pair<Int, List<Int>>>()
    fun from(slice: Int, at: Int): Pair<Int, List<Int>> = if (slice == times.size) 0 to listOf() else best.getOrPut(slice to at) {
        times[slice].map { n ->
            val (rest, more) = from(slice + 1, at + n)
            (at until at + n).sumOf { wrong(slice, it) } + rest to listOf(n) + more
        }.asReversed().minBy { it.first }
    }
    return from(0, 0).second
}

/**
 * Why a multiblock is not assembled: GregTech only says "Invalid structure.", and stops at the first wrong block. This goes over all of them, on the world's
 * server, which runs in the same game, so there is nothing of it on someone else's server. A panel by the controller's window lists what is wrong, its button
 * lights the places up in the world, and Jade's box has it in a line. The user asked for it after GTNH 2.9, which shows one block at a time.
 */
object CompatGregtechStructure {
    enum class Kind { OTHER, WRONG, MANY, MISSING, FEW }
    /** [at] is null for what has no place of its own, [now] is the block that stands there, and [says] is GregTech's own reason. */
    class Problem(val kind: Kind, val wanted: Legend, val at: BlockPos?, val now: Block?, val count: Int = 1, val says: Component? = null) {
        val name get() = when {
            says != null -> ChatFormatting.stripFormatting(says.string)!!
            wanted.role == Role.AIR -> tr("structure.nothing")
            else -> wanted.choices.firstOrNull()?.let { Structure.name(wanted, it) } ?: tr("structure.other_block")
        }
        /** What to do about it, for the place under the crosshair. */
        val advice get() = when {
            kind == Kind.OTHER -> name
            kind == Kind.MANY -> tr("structure.too_many_here", name)
            wanted.role == Role.AIR -> tr("structure.air")
            else -> tr("structure.goes_here", name)
        }
        val color get() = if (kind == Kind.MISSING || kind == Kind.FEW) Theme.SELECTED else Theme.PROBLEM
    }

    /** One line of the panel: equal problems together. */
    class Row(val problem: Problem, val count: Int) {
        val name = problem.name
        val state = when {
            problem.kind == Kind.OTHER -> ""
            problem.kind == Kind.WRONG -> tr("structure.now", problem.now!!.name.string)
            problem.kind == Kind.MANY -> tr("structure.too_many")
            problem.kind == Kind.MISSING -> tr("structure.missing")
            else -> tr("structure.needed")
        }
    }

    /** [left] is how many blocks there are to place or change: a hatch that can go into an empty place counts once. */
    class Found(val problems: List<Problem>, val left: Int) {
        val rows by lazy {
            problems.groupBy { listOf(it.kind, it.name, it.now.takeIf { _ -> it.kind == Kind.WRONG }) }.values.map { all -> Row(all[0], all.sumOf { it.count }) }
                .sortedWith(compareBy({ it.problem.kind }, { -it.count }))
        }
        /** "2 missing · 1 wrong · 1 more needed", for Jade; null when nothing is wrong. */
        val summary by lazy {
            val parts = listOf(Kind.MISSING to "structure.n_missing", Kind.WRONG to "structure.n_wrong", Kind.MANY to "structure.n_too_many", Kind.FEW to "structure.n_needed")
                .mapNotNull { (kind, key) -> problems.filter { it.kind == kind }.sumOf { it.count }.takeIf { it > 0 }?.let { tr(key, it) } }
            parts.ifEmpty { problems.take(1).map { it.name } }.takeIf { it.isNotEmpty() }?.let { line(Theme.PROBLEM, it.joinToString(" · ")) }
        }
    }

    /** By controller: nothing wrong when it is assembled. */
    val found = CompatGregtechScenes.Asked { machine -> (machine as? IMultiController)?.let { if (it.isFormed) Found(listOf(), 0) else look(it.self()) } }

    init { MinecraftForge.EVENT_BUS.register(this) }
    /** Signs up at the first screen, like `ClientFormulas.InInventories`, so that a live push can bring it. */
    fun signUp() {}

    fun look(machine: MultiblockControllerMachine, state: (Level, BlockPos) -> MultiblockState = ::MultiblockState): Found {
        val fronts = if (machine.hasFrontFacing()) listOf(machine.frontFacing) else listOf(Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST)
        val ways = if (machine.allowFlip()) listOf(CoreModelNode.Facing.NORMAL, CoreModelNode.Facing.FLIPPED) else listOf(CoreModelNode.Facing.NORMAL)
        var best: Found? = null
        for (front in fronts) {
            for (way in ways) {
                val now = Walk(machine, state(machine.level!!, machine.pos), front, way).look()
                if (best == null || now.left < best.left) best = now
                if (now.problems.isEmpty()) return now
            }
        }
        return best!!
    }

    /** Over all blocks of a multiblock that looks this way, by GregTech's own rules but with a state of its own, so that GregTech's is left alone. */
    class Walk(val machine: MultiblockControllerMachine, val state: MultiblockState, front: Direction, way: CoreModelNode.Facing) {
        val pattern: BlockPattern = machine.pattern
        val grid = Reflect.get(pattern, "blockMatches") as Array<Array<Array<TraceabilityPredicate?>>>
        /** Where the controller is in it: in the row, which row, which slice. */
        val center = Reflect.get(pattern, "centerOffset") as IntArray
        /** One step along a row, to the next row and to the next slice. */
        val steps = Reflect.method(BlockPattern::class.java, "setActualRelativeOffset", 0, 0, 0, front, front, false)!!.let { offset ->
            List(3) { offset.invoke(pattern, if (it == 0) 1 else 0, if (it == 1) 1 else 0, if (it == 2) 1 else 0, front, machine.upwardsFacing, way == CoreModelNode.Facing.FLIPPED) as BlockPos }
        }
        val wrong = HashMap<Pair<Int, Int>, Int>()
        val legends = HashMap<Any, Legend>()
        val air = Legend(' ', 0, Role.AIR, ItemStack.EMPTY, listOf())
        var unloaded = OFF

        /** Goes over a slice that stands so many places from the controller's, and stops by at every block that is wrong. */
        fun slice(slice: Int, at: Int, wrong: (TraceabilityPredicate) -> Unit) {
            state.layerCount.clear()
            grid[slice].forEachIndexed { y, row ->
                row.forEachIndexed { x, rule ->
                    if (rule == null || rule.isAny || rule.isController) return@forEachIndexed
                    val (right, down) = x - center[0] to y - center[1]
                    if (!state.update(machine.pos.offset(steps[0].multiply(right)).offset(steps[1].multiply(down)).offset(steps[2].multiply(at)), rule)) { unloaded = ON }
                    // Both are asked, as the second one counts the hatches
                    else if (!rule.test(state) || taken()) { wrong(rule) }
                }
            }
        }

        /** A hatch of another multiblock, which it does not share. */
        fun taken() = ((state.tileEntity as? IMachineBlockEntity)?.metaMachine as? IMultiPart)?.let { it.isFormed && !it.canShared() && !it.hasController(machine.pos) } == true

        fun count(slice: Int, at: Int) = wrong.getOrPut(slice to at) {
            var n = 0
            state.clean()
            slice(slice, at) { n++ }
            n
        }

        /** Every slice with its place, the controller's at 0. */
        fun places(): List<Pair<Int, Int>> {
            val times = pattern.aisleRepetitions.map { it[0]..it[1] }
            val own = center[2]
            val before = repeats(times.take(own).reversed()) { i, at -> count(own - 1 - i, -1 - at) }.flatMapIndexed { i, n -> List(n) { own - 1 - i } }
            val after = repeats(times.drop(own + 1)) { i, at -> count(own + 1 + i, 1 + at) }.flatMapIndexed { i, n -> List(n) { own + 1 + i } }
            return before.mapIndexed { i, slice -> slice to -1 - i }.reversed() + (own to 0) + after.mapIndexed { i, slice -> slice to 1 + i }
        }

        fun look(): Found {
            val places = places()
            val spots = ArrayList<Pair<Problem, TraceabilityPredicate>>()
            val few = ArrayList<Pair<SimplePredicate, Int>>()
            unloaded = OFF
            state.clean()
            for ((slice, at) in places) {
                slice(slice, at) { spots.add(spot(it) to it) }
                state.layerCount.forEach { (rule, n) -> if (n < rule.minLayerCount) few.add(rule to rule.minLayerCount - n) }
            }
            state.globalCount.forEach { (rule, n) -> if (n < rule.minCount) few.add(rule to rule.minCount - n) }
            var left = spots.size
            val problems = spots.mapTo(ArrayList()) { it.first }
            for ((rule, n) in few) {
                val more = (n - spots.count { (_, all) -> rule in all.common || rule in all.limited }).coerceAtLeast(0)
                left += more
                val wanted = legend(rule, listOf(rule))
                // Casings that go into the empty places are listed there already
                val shown = if (wanted.role == Role.PART) n else more
                if (shown > 0) problems.add(Problem(Kind.FEW, wanted, null, null, shown))
            }
            if (unloaded == ON) problems.add(Problem(Kind.OTHER, air, null, null, says = label("structure.unloaded")))
            return Found(problems, left)
        }

        fun legend(key: Any, rules: List<SimplePredicate>) = legends.getOrPut(key) { Patterns.legend(' ', 0, rules) }

        /** What is wrong with the block the state is at. */
        fun spot(rule: TraceabilityPredicate): Problem {
            val at = state.pos.immutable()
            val block = state.blockState
            val error = state.error
            val wanted = if (rule.isAir) air else legend(rule, rule.common + rule.limited)
            // GregTech leaves this one behind for every block after the one too many
            val many = (error as? SinglePredicateError)?.predicate?.takeIf { it.predicate.test(state) }
            return when {
                taken() -> Problem(Kind.OTHER, wanted, at, block.block, says = label("structure.taken", block.block.name))
                many != null -> Problem(Kind.MANY, legend(many, listOf(many)), at, block.block)
                error is PatternStringError -> Problem(Kind.OTHER, wanted, at, block.block, says = error.errorInfo)
                !rule.isAir && block.canBeReplaced() -> Problem(Kind.MISSING, wanted, at, block.block)
                else -> Problem(Kind.WRONG, wanted, at, block.block)
            }
        }
    }

    // ---- the panel by the controller's window ----
    val kit = Kit()
    const val ROW_H = 11
    const val MIN_W = 200
    /** The title of GregTech's window stands this high over it. */
    const val TITLE_H = 24

    fun controller(screen: Screen): GlobalPos? =
        ((screen as? ModularUIGuiContainer)?.modularUI?.holder as? MultiblockControllerMachine)?.let { GlobalPos.of(it.level!!.dimension(), it.pos) }

    @SubscribeEvent
    fun drawPanel(event: ScreenEvent.Render.Post) {
        val at = controller(event.screen) ?: return
        val k = kit.begin(event.guiGraphics, event.mouseX, event.mouseY)
        val now = found.of(at)?.takeIf { it.problems.isNotEmpty() } ?: return
        val screen = event.screen as AbstractContainerScreen<*>
        val room = ((screen.guiTop - TITLE_H - 24) / ROW_H).coerceAtLeast(3)
        val rows = if (now.rows.size <= room) now.rows else now.rows.take(room - 1)
        val w = (rows.maxOf { 48 + font.width(it.name) + font.width(it.state) }).coerceIn(MIN_W, maxOf(MIN_W, screen.width / 2 - 40))
        val h = 22 + ROW_H * (rows.size + if (rows.size < now.rows.size) 1 else 0)
        val x = (screen.width - w) / 2
        var y = (screen.guiTop - TITLE_H - h).coerceAtLeast(2)
        k.panel(x, y, w, h)
        k.text(when { now.left == 0 -> tr("jade.apart"); now.left == 1 -> tr("structure.one_left"); else -> tr("structure.left", now.left) }, x + 6, y + 6, Theme.TEXT)
        if (now.problems.any { it.at != null }) {
            val label = tr(if (shown == at) "structure.hide" else "structure.show")
            val buttonW = font.width(label) + 12
            k.button(label, x + w - buttonW - 4, y + 3, buttonW, 14) { if (shown == at) shown = null else show(at) }
        }
        y += 19
        for (row in rows) {
            if (k.hover(x + 1, y, w - 2, ROW_H)) {
                k.g.fill(x + 1, y, x + w - 1, y + ROW_H, Theme.ROW_HOVER)
                if (row.problem.wanted.choices.size > 1) k.tooltip = Structure.describe(row.problem.wanted).map { line(Theme.TEXT, it) }
            }
            if (row.problem.kind != Kind.OTHER) k.textRight("${row.count}×", x + 24, y + 2, Theme.MUTED)
            k.g.at(x + 27, y, 0.625f) { k.g.renderItem(row.problem.wanted.icon, 0, 0) }
            k.text(k.fit(row.name, w - 48 - font.width(row.state)), x + 40, y + 2, if (row.problem.kind == Kind.OTHER) Theme.PROBLEM else Theme.TEXT)
            k.textRight(row.state, x + w - 5, y + 2, row.problem.color)
            y += ROW_H
        }
        if (rows.size < now.rows.size) k.text(tr("pins.more", now.rows.size - rows.size), x + 40, y + 2, Theme.FAINT)
        k.tooltip?.let { k.g.renderComponentTooltip(font, it, k.mouseX, k.mouseY) }
    }

    @SubscribeEvent
    fun clickPanel(event: ScreenEvent.MouseButtonPressed.Pre) {
        if (controller(event.screen) != null && kit.click(Mouse(event.mouseX, event.mouseY, event.button))) event.isCanceled = true
    }

    // ---- the lights in the world ----
    /** The controller whose problems are lit. */
    var shown: GlobalPos? = null
    /** How far away the crosshair finds a light. */
    const val REACH = 32.0

    fun show(controller: GlobalPos) {
        shown = controller
        Minecraft.getInstance().player?.closeContainer()
    }

    /** What is lit now; off once the machine is assembled. */
    fun lights(): List<Problem> {
        val at = shown?.takeIf { it.dimension() == Minecraft.getInstance().level?.dimension() } ?: return listOf()
        val now = found.of(at) ?: return listOf()
        if (now.problems.isEmpty()) shown = null
        return now.problems.filter { it.at != null }
    }

    /** Outlined and faintly filled, through whatever stands before them: amber where a block is missing, red where one is wrong. */
    fun drawLights(event: RenderLevelStageEvent) {
        if (event.stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return
        val lights = lights().ifEmpty { return }.sortedBy { it.color == Theme.PROBLEM }
        val eye = event.camera.position
        val pose = event.poseStack
        pose.pushPose()
        pose.translate(-eye.x, -eye.y, -eye.z)
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.disableDepthTest()
        RenderSystem.depthMask(false)
        RenderSystem.disableCull()
        val to = Tesselator.getInstance().builder
        RenderSystem.setShader(GameRenderer::getPositionColorShader)
        to.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR)
        for (light in lights) {
            val (red, green, blue) = parts(light.color)
            val box = AABB(light.at!!).inflate(.002)
            LevelRenderer.addChainedFilledBoxVertices(pose, to, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, red, green, blue, .16f)
        }
        BufferUploader.drawWithShader(to.end())
        RenderSystem.setShader(GameRenderer::getRendertypeLinesShader)
        RenderSystem.lineWidth(3f)
        to.begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL)
        for (light in lights) {
            val (red, green, blue) = parts(light.color)
            LevelRenderer.renderLineBox(pose, to, AABB(light.at!!).inflate(.002), red, green, blue, 1f)
        }
        BufferUploader.drawWithShader(to.end())
        RenderSystem.lineWidth(1f)
        RenderSystem.enableCull()
        RenderSystem.depthMask(true)
        RenderSystem.enableDepthTest()
        RenderSystem.disableBlend()
        pose.popPose()
    }

    fun parts(color: Int) = listOf(ARGB32.red(color) / 255f, ARGB32.green(color) / 255f, ARGB32.blue(color) / 255f)

    /** The nearest light in the player's line of sight. */
    fun lookedAt(): Problem? {
        val player = Minecraft.getInstance().player ?: return null
        val eye = player.getEyePosition(1f)
        val end = eye.add(player.getViewVector(1f).scale(REACH))
        return lights().mapNotNull { light -> AABB(light.at!!).clip(eye, end).orElse(null)?.let { light to it.distanceToSqr(eye) } }.minByOrNull { it.second }?.first
    }

    /** What belongs in the lit place under the crosshair. */
    @SubscribeEvent
    fun drawAdvice(event: RenderGuiEvent.Post) {
        if (shown == null || Minecraft.getInstance().screen != null) return
        val light = lookedAt() ?: return
        val advice = light.advice
        val w = font.width(advice) + 8
        val x = (event.window.guiScaledWidth - w) / 2
        val y = event.window.guiScaledHeight / 2 + 12
        event.guiGraphics.fill(x, y, x + w, y + 13, Theme.alpha(Theme.PANEL, 0xC0))
        event.guiGraphics.fill(x, y + 12, x + w, y + 13, light.color)
        event.guiGraphics.drawString(font, advice, x + 4, y + 2, Theme.TEXT, false)
    }

    // ---- for the check "structure" ----
    /** A multiblock as it would be with other blocks in some places. */
    class Pretend(level: Level, controller: BlockPos, val blocks: Map<BlockPos, BlockState>) : MultiblockState(level, controller) {
        override fun getBlockState(): BlockState = blocks[pos] ?: super.getBlockState()
        override fun getTileEntity() = if (pos in blocks) null else super.getTileEntity()
    }

    /**
     * An assembled multiblock looked at as it is, with its last casing taken as air ([place] is where) and as stone, and with four blocks wrong ([many]).
     * Nothing in the world changes.
     */
    class Trial(val machine: MultiblockControllerMachine) {
        val name = machine.definition.id.path
        val whole: Found
        val millis: Double
        val place: BlockPos?
        val air: Found?
        val stone: Found?
        val many: Found

        init {
            val start = System.nanoTime()
            whole = look(machine)
            millis = (System.nanoTime() - start) / 1e6
            val casings = machine.multiblockState.getCache().map { it.immutable() }.filter { !machine.level!!.getBlockState(it).let { block -> block.isAir || block.hasBlockEntity() } }.sorted()
            fun with(blocks: Map<BlockPos, BlockState>) = look(machine) { level, at -> Pretend(level, at, blocks) }
            place = casings.lastOrNull()
            air = place?.let { with(mapOf(it to Blocks.AIR.defaultBlockState())) }
            stone = place?.let { with(mapOf(it to Blocks.STONE.defaultBlockState())) }
            many = with(casings.takeLast(4).mapIndexed { i, at -> at to (if (i == 0) Blocks.STONE else Blocks.AIR).defaultBlockState() }.toMap())
        }
    }

    fun trial(controller: GlobalPos): Trial? = Minecraft.getInstance().singleplayerServer?.let { server ->
        server.submit(Supplier {
            val level = server.getLevel(controller.dimension())?.takeIf { it.isLoaded(controller.pos()) }
            ((level?.getBlockEntity(controller.pos()) as? IMachineBlockEntity)?.metaMachine as? MultiblockControllerMachine)?.takeIf { it.isFormed }?.let { Trial(it) }
        }).get()
    }

    /** Opens the controller's window as if those blocks were wrong. */
    fun open(controller: GlobalPos, trial: Trial) {
        found.known[controller] = trial.many
        found.asked[controller] = Util.getMillis() + 10_000
        val server = Minecraft.getInstance().singleplayerServer!!
        server.execute { MachineUIFactory.INSTANCE.openUI(trial.machine, server.playerList.getPlayer(Minecraft.getInstance().player!!.uuid)!!) }
    }
}
