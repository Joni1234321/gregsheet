package com.gregsheet.compat
import com.gregtechceu.gtceu.api.block.IMachineBlock
import com.gregtechceu.gtceu.api.gui.widget.PatternPreviewWidget
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity
import com.gregtechceu.gtceu.api.machine.feature.multiblock.*
import com.gregtechceu.gtceu.api.pattern.predicates.SimplePredicate
import com.gregsheet.compat.CompatGregtechMultiblocks.Model
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Grows
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Plan
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Role
import com.gregsheet.core.*
import com.gregsheet.core.CoreCatalogParts.Category
import com.gregsheet.core.CoreCatalogParts.StructurePart
import com.lowdragmc.lowdraglib.utils.BlockInfo
import it.unimi.dsi.fastutil.longs.LongSet
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.core.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.DirectionProperty
/** Several of one multiblock with one wall between neighbours: a casing, a coil and most hatches may belong to two at once ([IMultiPart.canShared]). */
object CompatGregtechWalls {
    /** Where one of them stands: its left corner at the back, and whether it looks the other way. */
    class Spot(val x: Int, val z: Int, val facing: Facing) {
        /** The letter of that layer at a place counted from the corner. */
        fun of(layer: List<String>, x: Int, z: Int) = if (facing == Facing.NORMAL) layer[z][x] else layer[layer.size - 1 - z][layer[0].length - 1 - x]
    }

    /** A place in the build: from the left, from below, and from the back. */
    data class Place(val x: Int, val y: Int, val z: Int)
    /** The ways a bus or hatch can look, the best first. */
    enum class Way(val x: Int, val y: Int, val z: Int) { FRONT(0, 0, 1), LEFT(-1, 0, 0), RIGHT(1, 0, 0), BACK(0, 0, -1), UP(0, 1, 0), DOWN(0, -1, 0) }
    class Hatch(val id: ResourceLocation, val looks: Way)
    /** One rule of GregTech's pattern for a letter: these blocks, at least and at most so many in a machine, and at most so many in one layer of it (0 is no limit). */
    class Rule(val blocks: Set<ResourceLocation>, val min: Int, val max: Int, val inLayer: Int)
    /** Where the buses and hatches of all machines stand among the casings, and how many of each work for two machines, so that one less is needed. */
    class Hatches(val at: Map<Place, Hatch>, val double: Map<ResourceLocation, Int>)

    /** Machines built together: [one] of them, where each stands, and all as one plan. [saved] is how many of each block that saves over machines that stand apart. */
    class Joined(val machine: ResourceLocation, val parts: List<StructurePart>, val one: Plan, val spots: List<Spot>, val plan: Plan, val hatches: Hatches,
        val saved: Map<ResourceLocation, Int>) {
        val saves get() = blocks(one.layers) * spots.size - blocks(plan.layers)
    }

    /** Worked out once: the lists ask again every second while a task is on the screen. */
    object Known {
        val joined = ConcurrentHashMap<List<Any>, Joined>()
        val rules = ConcurrentHashMap<ResourceLocation, Map<Char, List<Rule>>>()
    }

    /** Every way to build [count] of the card's machine that shares walls; none for a machine whose walls cannot be shared. */
    fun choices(node: CoreModelNode, count: Int): Map<Walls, Joined> {
        val machine = node.machineIcon ?: return mapOf()
        val parts = node.adapter.resolveStructureParts(node, OFF)
        return Walls.entries.mapNotNull { way -> join(machine, parts, way, count)?.let { way to it } }.toMap()
    }

    /** [count] machines made of these [parts] each; null when they cannot share a wall. */
    fun join(machine: ResourceLocation, parts: List<StructurePart>, walls: Walls, count: Int): Joined? {
        val plan = (if (count < 2) null else Patterns.plan(machine)) ?: return null
        if (Known.joined.size > 200) Known.joined.clear()
        return Known.joined.computeIfAbsent(listOf(machine, parts, walls, count)) {
            val one = written(plan, parts.sumOf { it.amount })
            val spots = spots(one, walls, count)
            val rules = Known.rules.computeIfAbsent(machine) { rules(plan) }
            val among = one.legend.filter { it.role == Role.HATCH }.flatMap { rules.getValue(it.letter) }.flatMapTo(HashSet()) { it.blocks }
            val needs = parts.filter { it.category == Category.HATCH_BUS && it.itemId in among }.flatMap { part -> List(part.amount) { part.itemId!! } }
            val hatches = arrange(one, spots, needs, rules)
            val all = with(one, place(one, spots)!!)
            Joined(machine, parts, one, spots, all, hatches, saved(one, all, rules, parts, count, hatches.double))
        }.takeIf { it.saves > 0 }
    }

    fun rules(plan: Plan): Map<Char, List<Rule>> {
        val known = IdentityHashMap<SimplePredicate, Rule>()
        return plan.letters.entries.associate { (rule, letter) ->
            letter to (rule.common + rule.limited).map {
                known.getOrPut(it) { Rule(Patterns.collectPredicateBlocks(it).mapNotNullTo(HashSet()) { b -> keyOf(b) }, it.minCount, it.maxCount, it.maxLayerCount) }
            }
        }
    }

    /** The casings and coils of the shared walls first, and a hatch only where nothing else may stand. */
    fun saved(one: Plan, all: Plan, rules: Map<Char, List<Rule>>, parts: List<StructurePart>, count: Int, double: Map<ResourceLocation, Int>): Map<ResourceLocation, Int> {
        val saved = HashMap<ResourceLocation, Int>()
        var casing: ResourceLocation? = null
        for ((l, together) in one.legend.zip(all.legend)) {
            var spare = l.count * count - together.count
            val fits = rules[l.letter].orEmpty().flatMapTo(HashSet()) { it.blocks }
            for (part in parts.sortedByDescending { it.amount }) {
                if (part.itemId !in fits || (part.category == Category.HATCH_BUS) != (l.role == Role.PART)) continue
                if (casing == null && l.role == Role.HATCH) casing = part.itemId
                val n = minOf(spare, part.amount * count - (saved[part.itemId!!] ?: 0))
                if (n > 0) saved.merge(part.itemId, n, Int::plus)
                spare -= n
            }
        }
        // One bus or hatch for two machines: a casing stands where the second one would have been
        for ((id, n) in double) {
            saved.merge(id, n, Int::plus)
            casing?.let { saved.merge(it, -n, Int::plus) }
        }
        return saved
    }

    /**
     * Gives every machine the buses and hatches it [needs], first where no other machine is. One in a shared wall takes a casing's place in both machines, and each
     * must keep a number of them: when there is no room for one more, both use the same bus or hatch.
     */
    fun arrange(one: Plan, spots: List<Spot>, needs: List<ResourceLocation>, rules: Map<Char, List<Rule>>): Hatches {
        val layers = place(one, spots)!!
        val (wide, deep) = one.layers[0][0].length to one.layers[0].size
        fun letter(x: Int, y: Int, z: Int) = layers.getOrNull(y)?.getOrNull(z)?.getOrNull(x) ?: ' '
        fun rules(p: Place) = rules.getValue(letter(p.x, p.y, p.z))
        val among = one.legend.filter { it.role == Role.HATCH }.map { it.letter }
        val ways = Way.entries.toList()
        val turned = listOf(Way.BACK, Way.RIGHT, Way.LEFT, Way.FRONT, Way.UP, Way.DOWN)
        val owners = HashMap<Place, MutableList<Int>>()
        // The places of each machine where a hatch has a way out, the best first: sideways, low, and near its front
        val places = spots.mapIndexed { m, s ->
            val own = LinkedHashMap<Place, Way?>()
            for (y in layers.indices) for (z in 0 until deep) for (x in 0 until wide) {
                if (s.of(one.layers[y], x, z) !in among) continue
                val p = Place(s.x + x, y, s.z + z)
                owners.getOrPut(p) { ArrayList() }.add(m)
                own[p] = (if (s.facing == Facing.NORMAL) ways else turned).firstOrNull { letter(p.x + it.x, y + it.y, p.z + it.z) == ' ' }
            }
            own.entries.sortedWith(compareBy({ it.value == Way.UP || it.value == Way.DOWN }, { it.key.y }, { if (s.facing == Facing.NORMAL) -it.key.z else it.key.z }))
                .associate { it.key to it.value }
        }
        val at = HashMap<Place, Hatch>()
        fun fits(id: ResourceLocation, p: Place): Boolean {
            val here = rules(p)
            val rule = here.firstOrNull { id in it.blocks }
            return p !in at && rule != null && owners.getValue(p).all { m ->
                val same = places[m].keys.filter { at[it]?.id in rule.blocks && rule in rules(it) }
                (rule.max <= 0 || same.size < rule.max) && (rule.inLayer <= 0 || same.count { it.y == p.y } < rule.inLayer)
                    && here.all { r -> r.min <= 0 || r === rule || places[m].keys.count { it !in at && r in rules(it) } > r.min }
            }
        }
        /** Puts it in the first of these places that has room for it. */
        fun put(id: ResourceLocation, m: Int, sharedBy: IntRange): Place? {
            val (p, way) = places[m].entries.firstOrNull { (p, way) -> way != null && owners.getValue(p).size in sharedBy && fits(id, p) } ?: return null
            at[p] = Hatch(id, way!!)
            return p
        }
        val used = HashSet<Pair<Int, Place>>()
        val double = HashMap<ResourceLocation, Int>()
        val left = spots.indices.flatMap { m -> needs.sortedBy { if (!mayShare(it)) 0 else 1 }.filter { put(it, m, 1..1) == null }.filter(::mayShare).map { m to it } }
        for ((m, id) in left) {
            val new = put(id, m, 2..4)
            if (new != null) {
                used.add(m to new)
                continue
            }
            val walls = places[m].keys.filter { owners.getValue(it).size > 1 }
            val there = walls.firstOrNull { at[it]?.id == id && (m to it) !in used } ?: walls.firstNotNullOfOrNull { p ->
                // A neighbour's own one moves into the wall
                owners.getValue(p).filter { it != m }.firstNotNullOfOrNull { n ->
                    val own = places[n].keys.firstOrNull { at[it]?.id == id && owners.getValue(it).size == 1 }
                    val moved = own?.let { at.remove(it) }
                    if (moved != null && fits(id, p) && places[m][p] != null) p.also {
                        at[p] = Hatch(id, places[m][p]!!)
                        used.add(n to p)
                    }
                    else null.also { if (moved != null) at[own] = moved }
                }
            } ?: continue
            used.add(m to there)
            double.merge(id, 1, Int::plus)
        }
        return Hatches(at, double)
    }

    /** Buses and hatches for items and fluids: two machines that do the same can use one. Energy stays each machine's own. */
    fun mayShare(id: ResourceLocation) = has(id.path, "input", "output", "import", "export") && !has(id.path, "energy", "laser")
    fun blocks(layers: List<List<String>>) = layers.sumOf { layer -> layer.sumOf { row -> row.count { it != ' ' && it != '·' } } }

    /** The plan with other layers, and its letters counted in them. */
    fun with(plan: Plan, layers: List<List<String>>) = plan.copy(layers = layers, repeats = mapOf(),
        legend = plan.legend.map { l -> l.copy(count = layers.sumOf { layer -> layer.sumOf { row -> row.count { it == l.letter } } }) })

    /** The plan with the part that repeats written out, as often as it takes to come to [total] blocks. */
    fun written(plan: Plan, total: Int): Plan {
        fun layers(times: (Int) -> Int) = when (plan.grows) {
            Grows.LAYERS -> plan.layers.flatMapIndexed { i, layer -> List(times(i)) { layer } }
            Grows.ROWS -> plan.layers.map { it.flatMapIndexed { i, row -> List(times(i)) { row } } }
            Grows.COLUMNS -> plan.layers.map { layer -> layer.map { row -> row.mapIndexed { i, c -> "$c".repeat(times(i)) }.joinToString("") } }
        }
        val least = layers { plan.repeats[it]?.first ?: 1 }
        val (at, often) = plan.repeats.entries.singleOrNull() ?: return with(plan, least)
        val more = blocks(layers { if (it == at) often.first + 1 else 1 }) - blocks(least)
        return with(plan, layers { if (it == at) (often.first + (total - blocks(least)) / maxOf(1, more)).coerceIn(often) else 1 })
    }

    /** Where [count] of them stand. If a side or a back has something of its own (its controller, a hatch for one machine only), those walls stay apart. */
    fun spots(plan: Plan, walls: Walls, count: Int): List<Spot> {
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
    fun place(plan: Plan, spots: List<Spot>): List<List<String>>? {
        val shared = plan.legend.filter { l ->
            when {
                l.role == Role.CONTROLLER -> false
                l.role == Role.PART -> l.choices.any { c -> c.abilities.any { has(it, "IMPORT", "EXPORT", "ENERGY", "MUFFLER", "STEAM") } }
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

    /** All machines in 3D, built in the little world of GregTech's preview, with the coils, buses and hatches of the parts list. */
    class Picture(val all: Joined) {
        val preview: PatternPreviewWidget = Model.preview(all.machine)
        val scene = Model.scene(preview)
        val world = scene.getDummyWorld()
        /** Which way the preview's machine looks, and its right for a player before it. */
        lateinit var front: Direction
        lateinit var right: Direction
        /** The preview's machine by the places of [Joined.one]. */
        val single = preview.patterns.firstNotNullOf(::read)
        val corner: BlockPos = PatternPreviewWidget.locateNextRegion()
        val blocks = build().mapKeys { (p, _) -> corner.relative(right, p.x).above(p.y).relative(front, p.z) }
        /** The machines GregTech itself calls assembled. */
        val assembled: List<IMultiController>
        val model: Model

        init {
            world.addBlocks(blocks.mapValues { BlockInfo.fromBlockState(it.value) })
            assembled = blocks.keys.mapNotNull { (world.getBlockEntity(it) as? IMachineBlockEntity)?.metaMachine as? IMultiController }.filter {
                it.pattern.checkPatternAt(it.multiblockState, true).also { ok -> if (ok) it.onStructureFormed() }
            }
            val hidden = assembled.mapNotNull { it.multiblockState.matchContext.get<Any?>("renderMask") as? LongSet }
            scene.setRenderedCore(blocks.keys.filter { pos -> hidden.none { it.contains(pos.asLong()) } }, null)
            model = Model(scene, blocks.keys.associateWith { pos ->
                val d = pos.subtract(corner)
                all.plan.layers[d.y][along(d, front)][along(d, right)]
            })
        }

        fun along(p: Vec3i, way: Direction) = p.x * way.stepX + p.y * way.stepY + p.z * way.stepZ

        /** The preview has the multiblock in every size it can have: null for those of another size than the card's. */
        fun read(pattern: Any): Map<Place, BlockState>? {
            front = (Reflect.get(pattern, "controllerBase") as IMultiController).self().frontFacing
            right = front.counterClockWise
            val there = Reflect.get(pattern, "blockMap") as Map<BlockPos, BlockInfo>
            val (x, y, z) = listOf(right, Direction.UP, front).map { way -> there.keys.minOf { along(it, way) } }
            val places = there.entries.associate { (pos, info) -> Place(along(pos, right) - x, pos.y - y, along(pos, front) - z) to info.blockState }
            return places.takeIf { all.one.layers.run { size == places.maxOf { it.key.y } + 1 && this[0].size == places.maxOf { it.key.z } + 1
                && this[0][0].length == places.maxOf { it.key.x } + 1 } }
        }

        /** Every machine as in the preview, but only casings where a hatch may stand, and then the hatches of the list. */
        fun build(): Map<Place, BlockState> {
            val layers = all.one.layers
            val roles = all.one.legend.associate { it.letter to it.role }
            val rules = Known.rules.getValue(all.machine)
            fun letter(p: Place) = layers[p.y][p.z][p.x]
            val casings = single.entries.filter { it.value.block !is IMachineBlock }.groupBy({ letter(it.key) }, { it.value })
                .mapValues { (_, states) -> states.groupingBy { it }.eachCount().maxBy { it.value }.key }
            // The coil or the muffler of the list, in place of the preview's
            val own = roles.keys.associateWith { l -> all.parts.firstOrNull { part -> rules[l].orEmpty().any { part.itemId in it.blocks } }?.itemId?.let(::block)?.defaultBlockState() }
            val built = HashMap<Place, BlockState>()
            for (s in all.spots) for ((p, there) in single) {
                if (there.isAir) continue
                val l = letter(p)
                val state = when (roles[l]) {
                    Role.HATCH -> casings[l] ?: there
                    Role.COIL -> own[l] ?: there
                    Role.PART -> own[l]?.let { facing(it, facing(there) ?: front) } ?: there
                    else -> there
                }
                if (s.facing == Facing.NORMAL) { built.putIfAbsent(Place(s.x + p.x, p.y, s.z + p.z), state) }
                else {
                    val back = Place(s.x + layers[0][0].length - 1 - p.x, p.y, s.z + layers[0].size - 1 - p.z)
                    built.putIfAbsent(back, facing(state)?.takeIf { it.axis.isHorizontal }?.let { facing(state, it.opposite) } ?: state)
                }
            }
            for ((p, hatch) in all.hatches.at) {
                val looks = when (hatch.looks) {
                    Way.FRONT -> front
                    Way.BACK -> front.opposite
                    Way.RIGHT -> right
                    Way.LEFT -> right.opposite
                    Way.UP -> Direction.UP
                    Way.DOWN -> Direction.DOWN
                }
                built[p] = facing(block(hatch.id)!!.defaultBlockState(), looks)
            }
            return built
        }

        fun property(state: BlockState) = state.properties.firstOrNull { it is DirectionProperty && it.name == "facing" } as DirectionProperty?
        fun facing(state: BlockState) = property(state)?.let { state.getValue(it) }
        fun facing(state: BlockState, to: Direction): BlockState = property(state)?.takeIf { to in it.possibleValues }?.let { state.setValue(it, to) } ?: state

        fun close() {
            model.close()
            blocks.keys.forEach { world.removeBlock(it) }
        }
    }
}
