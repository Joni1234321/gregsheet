package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelBox.BoxKind
import com.gtceu.calcboard.core.CoreModelTypes.WireStyle
import java.util.ArrayDeque
import java.util.PriorityQueue
import java.util.function.Function
/**
 * Arrange: lays a page out left to right along its wires.
 *
 * Machines in a normal box are arranged inside it and the box is resized around them. Compound
 * boxes move as one piece. A note follows the machine beside it. Separate production lines are stacked, and
 * unwired things go in rows at the bottom. Nothing may overlap afterwards, because box membership is worked out
 * from position.
 */
object CoreLayout {
    /** Room for the wires between columns; the rates sit in the cards' tiles. */
    const val COLUMN_GAP = 60.0
    const val ROW_GAP = 30.0
    const val GROUP_GAP = 60.0
    const val NOTE_REACH = 120.0
    const val LOOSE_ROW_WIDTH = 1400.0
    const val SWEEPS = 8
    /** A card's saved size, for when the screen has not measured it. */
    @JvmStatic fun savedSize(node: CoreModelNode) = doubleArrayOf(node.getCardWidth().toDouble(), node.displayHeight.toDouble())
    /** Pages saved before the slot tiles were laid out for 120-wide cards with 18px rows. */
    const val OLD_CARD_WIDTH = 120.0
    const val SPREAD_X = 2.5
    const val SPREAD_Y = 1.4

    /**
     * Spreads a page saved for the old 120-wide cards round its top left corner, so the wider cards do not overlap,
     * and fits each Box round the machines it held. A machine stays in a Box it was listed in or whose area held its old card's top middle.
     */
    fun spreadOldLayout(nodes: List<CoreModelNode>, notes: List<CoreModelBox.Note>, boxes: List<CoreModelBox>) {
        val members = boxes.associateWith { b -> nodes.filter { b.containsNode(it.id) || b.isPointInside(it.posX + OLD_CARD_WIDTH / 2, it.posY + 20) } }
        val left = (nodes.map { it.posX } + notes.map { it.posX } + boxes.map { it.posX }).minOrNull() ?: return
        val top = (nodes.map { it.posY } + notes.map { it.posY } + boxes.map { it.posY }).min()
        for (n in nodes) n.setPos(left + (n.posX - left) * SPREAD_X, top + (n.posY - top) * SPREAD_Y)
        for (n in notes) n.setPos(left + (n.posX - left) * SPREAD_X, top + (n.posY - top) * SPREAD_Y)
        for (b in boxes) {
            b.setPos(left + (b.posX - left) * SPREAD_X, top + (b.posY - top) * SPREAD_Y)
            b.setWidth(b.width * SPREAD_X)
            b.setHeight(b.height * SPREAD_Y)
            val inside = members.getValue(b)
            if (inside.isEmpty()) continue
            b.recomputeBounds(inside, CoreModelBox.DEFAULT_PADDING)
            for (n in inside) b.addNode(n.id)
        }
    }

    /**
     * Arranges the page and returns the undo step.
     *
     * @param sizeOf a card's {width, height}
     * @param grid   grid size to round positions to, or 0 for none
     */
    @JvmStatic fun arrange(graph: CoreModelGraph, sizeOf: Function<CoreModelNode, DoubleArray>, grid: Int): CoreHistory.Command {
        val before = Positions.capture(graph)
        Arranger(graph, sizeOf, grid).run(before)
        return CoreHistory.ArrangeBoard(before, Positions.capture(graph))
    }

    /** Where every node, note and box sits, and how big each box is. */
    class Positions {
        val nodes = HashMap<String, DoubleArray>()
        val notes = HashMap<String, DoubleArray>()
        val boxes = HashMap<String, DoubleArray>()

        fun restore(graph: CoreModelGraph) {
            for (n in graph.nodes) { nodes[n.id]?.let { n.setPos(it[0], it[1]) } }
            for (n in graph.stickyNotes) { notes[n.id]?.let { n.setPos(it[0], it[1]) } }
            for (b in graph.boxes) {
                val v = boxes[b.id] ?: continue
                b.setPos(v[0], v[1])
                b.setWidth(v[2])
                b.setHeight(v[3])
            }
        }

        companion object {
            fun capture(graph: CoreModelGraph): Positions {
                val p = Positions()
                for (n in graph.nodes) p.nodes[n.id] = doubleArrayOf(n.posX, n.posY)
                for (n in graph.stickyNotes) p.notes[n.id] = doubleArrayOf(n.posX, n.posY)
                for (b in graph.boxes) p.boxes[b.id] = doubleArrayOf(b.posX, b.posY, b.width, b.height)
                return p
            }
        }
    }

    // ---------------------------------------------------------------- things that get placed
    abstract class Item(var x: Double, var y: Double, var w: Double, var h: Double) {
        val nodeIds = HashSet<String>()
        abstract fun shift(dx: Double, dy: Double)

        fun moveTo(nx: Double, ny: Double) {
            shift(nx - x, ny - y)
            x = nx
            y = ny
        }
    }

    class NodeItem(val node: CoreModelNode, size: DoubleArray) : Item(node.posX, node.posY, size[0], size[1]) {
        init { nodeIds.add(node.id) }
        override fun shift(dx: Double, dy: Double) { node.setPos(node.posX + dx, node.posY + dy) }
    }

    class NoteItem(val note: CoreModelBox.Note) : Item(note.posX, note.posY, note.width, note.height) {
        override fun shift(dx: Double, dy: Double) { note.setPos(note.posX + dx, note.posY + dy) }
    }

    /** A box that moves with everything in it: compound boxes, and empty ones. */
    class RigidBox(box: CoreModelBox) : Item(box.posX, box.posY, box.width, box.height) {
        val boxes = ArrayList<CoreModelBox>()
        val nodes = ArrayList<CoreModelNode>()

        override fun shift(dx: Double, dy: Double) {
            for (b in boxes) b.setPos(b.posX + dx, b.posY + dy)
            for (n in nodes) n.setPos(n.posX + dx, n.posY + dy)
        }
    }

    /** A normal box: what is inside gets arranged, then the box is fitted around it. */
    class LayoutBox(val box: CoreModelBox, val children: List<Item>) : Item(box.posX, box.posY, box.width, box.height) {
        init { for (c in children) nodeIds.addAll(c.nodeIds) }

        override fun shift(dx: Double, dy: Double) {
            box.setPos(box.posX + dx, box.posY + dy)
            for (c in children) c.moveTo(c.x + dx, c.y + dy)
        }
    }

    // ---------------------------------------------------------------- the arranging
    class Arranger(val graph: CoreModelGraph, val sizeOf: Function<CoreModelNode, DoubleArray>, val grid: Int) {
        val parentOf = HashMap<CoreModelBox, CoreModelBox>()
        val movesWith = HashMap<CoreModelBox, CoreModelBox>()
        val ownerOf = HashMap<CoreModelNode, CoreModelBox>()

        fun run(before: Positions) {
            if (graph.nodes.isEmpty() && graph.boxes.isEmpty() && graph.stickyNotes.isEmpty()) return
            findBoxParents()
            findNodeOwners()
            val noteFollows = HashMap<CoreModelBox.Note, Any>()
            val top = ArrayList<Item>()
            for (note in graph.stickyNotes) {
                val anchor = findNoteAnchor(note)
                if (anchor != null) { noteFollows[note] = anchor }
                else { top.add(NoteItem(note)) }
            }
            top.addAll(itemsInside(null))
            if (top.isEmpty()) return
            var left = Double.MAX_VALUE
            var topY = Double.MAX_VALUE
            for (i in top) {
                left = Math.min(left, i.x)
                topY = Math.min(topY, i.y)
            }
            place(top, snapDown(left), snapDown(topY))
            for ((note, anchor) in noteFollows) {
                val d = movedBy(before, anchor)
                note.setPos(note.posX + d[0], note.posY + d[1])
            }
        }

        // ------------------------------------------------ who belongs where
        fun isRigid(box: CoreModelBox) = box.boxKind == BoxKind.COMPOUND

        /** The smallest box around a point, or null. */
        fun smallestBoxAt(px: Double, py: Double): CoreModelBox? {
            var best: CoreModelBox? = null
            for (b in graph.boxes) { if (b.isPointInside(px, py) && (best == null || area(b) < area(best))) best = b }
            return best
        }

        fun area(box: CoreModelBox) = box.width * box.height

        /** The smallest larger box around each box's centre is its parent. */
        fun findBoxParents() {
            for (b in graph.boxes) {
                val cx = b.posX + b.width / 2
                val cy = b.posY + b.height / 2
                var best: CoreModelBox? = null
                for (c in graph.boxes) {
                    if (c === b || area(c) <= area(b) || !c.isPointInside(cx, cy)) continue
                    if (best == null || area(c) < area(best)) best = c
                }
                if (best != null) parentOf[b] = best
            }
            for (b in graph.boxes) { movesWith[b] = generateSequence(b) { parentOf[it] }.lastOrNull { isRigid(it) } ?: b }
        }

        /** Rigid boxes keep their own members. Anything else belongs to the smallest box around its centre. */
        fun findNodeOwners() {
            for (b in graph.boxes) {
                if (movesWith[b] !== b || !isRigid(b)) continue
                for (n in b.getEnclosedNodes(graph)) ownerOf[n] = b
            }
            for (n in graph.nodes) {
                if (ownerOf.containsKey(n)) continue
                val s = sizeOf.apply(n)
                val best = smallestBoxAt(n.posX + s[0] / 2, n.posY + s[1] / 2)
                if (best != null) ownerOf[n] = movesWith[best]!!
            }
        }

        /** A note goes with the nearest card within reach, otherwise with the box it sits in. */
        fun findNoteAnchor(note: CoreModelBox.Note): Any? {
            var nearest: CoreModelNode? = null
            var bestGap = NOTE_REACH
            for (n in graph.nodes) {
                val s = sizeOf.apply(n)
                val gap = Math.hypot(Math.max(0.0, Math.max(n.posX - (note.posX + note.width), note.posX - (n.posX + s[0]))), Math.max(0.0, Math.max(n.posY - (note.posY + note.height), note.posY - (n.posY + s[1]))))
                if (gap <= bestGap) {
                    bestGap = gap
                    nearest = n
                }
            }
            return nearest ?: smallestBoxAt(note.posX + note.width / 2, note.posY + note.height / 2)
        }

        fun movedBy(before: Positions, anchor: Any): DoubleArray {
            if (anchor is CoreModelNode) {
                val old = before.nodes[anchor.id]!!
                return doubleArrayOf(anchor.posX - old[0], anchor.posY - old[1])
            }
            val b = anchor as CoreModelBox
            val old = before.boxes[b.id]!!
            return doubleArrayOf(b.posX - old[0], b.posY - old[1])
        }

        /** The direct contents of a box, or of the page when [box] is null. Inner boxes are laid out first. */
        fun itemsInside(box: CoreModelBox?): List<Item> {
            val items = ArrayList<Item>()
            for (n in graph.nodes) { if (ownerOf[n] === box) items.add(NodeItem(n, sizeOf.apply(n))) }
            for (b in graph.boxes) {
                if (parentOf[b] !== box || movesWith[b] !== b) continue
                items.add(if (isRigid(b)) rigidItem(b) else boxItem(b))
            }
            return items
        }

        fun rigidItem(box: CoreModelBox): Item {
            val item = RigidBox(box)
            for (b in graph.boxes) { if (movesWith[b] === box) item.boxes.add(b) }
            for ((node, owner) in ownerOf) {
                if (owner !== box) continue
                item.nodes.add(node)
                item.nodeIds.add(node.id)
            }
            return item
        }

        fun boxItem(box: CoreModelBox): Item {
            val children = itemsInside(box)
            if (children.isEmpty()) { return RigidBox(box).also { it.boxes.add(box) } }
            val pad = CoreModelBox.DEFAULT_PADDING
            val size = place(children, box.posX + pad, box.posY + pad + CoreModelBox.HEADER_HEIGHT)
            box.setWidth(size[0] + pad * 2)
            box.setHeight(size[1] + pad * 2 + CoreModelBox.HEADER_HEIGHT)
            return LayoutBox(box, children)
        }

        // ------------------------------------------------ placing
        /** Places items from (left, top) and returns the {width, height} they take. */
        fun place(items: List<Item>, left: Double, top: Double): DoubleArray {
            val indexOfNode = HashMap<String, Int>()
            for (i in items.indices) { for (id in items[i].nodeIds) indexOfNode[id] = i }
            val outs: List<MutableSet<Int>> = items.map { LinkedHashSet<Int>() }
            val ins: List<MutableSet<Int>> = items.map { LinkedHashSet<Int>() }
            val onRail = HashSet<Int>()
            for (e in graph.connections) {
                val a = indexOfNode[e.fromNodeId]
                val b = indexOfNode[e.toNodeId]
                if (a == null || b == null || a == b) continue
                // Power wires run on their rail, so they don't pull a boiler into the line of machines.
                if (graph.isPowerWire(e)) {
                    onRail.addAll(listOf(a, b))
                    continue
                }
                outs[a].add(b)
                ins[b].add(a)
            }
            val groups = ArrayList<List<Int>>()
            val loose = ArrayList<Int>()
            val seen = BooleanArray(items.size)
            for (i in items.indices) {
                if (seen[i]) continue
                val group = ArrayList<Int>()
                val todo = ArrayDeque<Int>(listOf(i))
                seen[i] = true
                while (!todo.isEmpty()) {
                    val v = todo.pop()
                    group.add(v)
                    for (u in outs[v]) { if (!seen[u]) { seen[u] = true; todo.push(u) } }
                    for (u in ins[v]) { if (!seen[u]) { seen[u] = true; todo.push(u) } }
                }
                if (group.size == 1) { loose.add(i) }
                else { groups.add(group) }
            }
            groups.sortBy { g -> g.minOf { items[it].y } }
            loose.sortWith(compareBy<Int>({ items[it].y }, { items[it].x }))
            var width = 0.0
            var y = 0.0
            // Boilers and turbines wired by power alone go in a row on top, the rail under them.
            var makerX = 0.0
            var makerHeight = 0.0
            for (v in loose) {
                if (v !in onRail) continue
                items[v].moveTo(left + makerX, top)
                makerX = snapUp(makerX + items[v].w + ROW_GAP)
                makerHeight = Math.max(makerHeight, items[v].h)
            }
            loose.removeIf { it in onRail }
            if (makerX > 0) {
                width = makerX - ROW_GAP
                y = snapUp(makerHeight + GROUP_GAP)
            }
            for (group in groups) {
                val size = placeGroup(items, group, outs, ins, left, top + y)
                width = Math.max(width, size[0])
                y = snapUp(y + size[1] + GROUP_GAP)
            }
            val rowWidth = Math.max(LOOSE_ROW_WIDTH, width)
            var x = 0.0
            var rowHeight = 0.0
            for (v in loose) {
                val item = items[v]
                if (x > 0 && x + item.w > rowWidth) {
                    y = snapUp(y + rowHeight + ROW_GAP)
                    x = 0.0
                    rowHeight = 0.0
                }
                item.moveTo(left + x, top + y)
                x = snapUp(x + item.w + ROW_GAP)
                rowHeight = Math.max(rowHeight, item.h)
                width = Math.max(width, x - ROW_GAP)
            }
            return doubleArrayOf(width, if (loose.isEmpty()) Math.max(0.0, y - GROUP_GAP) else y + rowHeight)
        }

        /** Lays one wired group out in columns. Returns its {width, height}. */
        fun placeGroup(items: List<Item>, group: List<Int>, outs: List<MutableSet<Int>>, ins: List<MutableSet<Int>>, left: Double, top: Double): DoubleArray {
            val members = HashSet(group)
            // Wires that close a loop are ignored for the columns. Start from what nothing feeds, then from the left.
            val byX = group.sortedWith(compareBy<Int>({ ins[it].isNotEmpty() }, { items[it].x }))
            val forward = HashMap<Int, MutableSet<Int>>()
            val state = HashMap<Int, Int>()
            val finished = ArrayList<Int>()
            for (start in byX) {
                if (state.containsKey(start)) continue
                val stack = ArrayDeque<IntArray>()
                stack.push(intArrayOf(start, 0))
                state[start] = 1
                while (!stack.isEmpty()) {
                    val top2 = stack.peek()
                    val next = ArrayList(outs[top2[0]])
                    if (top2[1] < next.size) {
                        val u = next[top2[1]++]
                        if (!members.contains(u)) continue
                        val s = state[u]
                        if (s == null) {
                            forward.getOrPut(top2[0]) { HashSet() }.add(u)
                            state[u] = 1
                            stack.push(intArrayOf(u, 0))
                        }
                        else if (s == 2) { forward.getOrPut(top2[0]) { HashSet() }.add(u) }
                    } else {
                        state[top2[0]] = 2
                        finished.add(top2[0])
                        stack.pop()
                    }
                }
            }
            finished.reverse() // a topological order of the loop-free wires
            val backward = HashMap<Int, MutableSet<Int>>()
            forward.forEach { (a, bs) -> bs.forEach { b -> backward.getOrPut(b) { HashSet() }.add(a) } }
            val column = HashMap<Int, Int>()
            for (v in finished) {
                var c = 0
                for (p in backward[v].orEmpty()) c = Math.max(c, column[p]!! + 1)
                column[v] = c
            }
            // Pull starting machines up next to what they feed.
            for (i in finished.indices.reversed()) {
                val v = finished[i]
                if (backward.containsKey(v)) continue
                var c = Int.MAX_VALUE
                for (s in forward[v].orEmpty()) c = Math.min(c, column[s]!! - 1)
                if (c != Int.MAX_VALUE) column[v] = Math.max(0, c)
            }
            val columns = (0..(column.values.maxOrNull() ?: 0)).map { ArrayList<Int>() }
            for (v in group) columns[column[v]!!].add(v)
            for (col in columns) col.sortBy { items[it].y + items[it].h / 2 }
            orderColumns(columns, column, outs, ins)
            val colX = DoubleArray(columns.size)
            var x = 0.0
            for (c in columns.indices) {
                colX[c] = x
                x = snapUp(x + (columns[c].maxOfOrNull { items[it].w } ?: 0.0) + COLUMN_GAP)
            }
            // Cards line up by their top edge, so the first slots of a chain sit on one straight line.
            val topOf = HashMap<Int, Double>()
            for (c in columns.indices) { stackColumn(items, columns[c], topOf) { v -> neighbourTop(v, ins[v], outs[v], column, column[v]!!, Toggle.ON, topOf) } }
            for (c in columns.size - 2 downTo 0) { stackColumn(items, columns[c], topOf) { v -> if (ins[v].any { p -> column.containsKey(p) && column[p]!! < c }) topOf[v] else neighbourTop(v, ins[v], outs[v], column, c, Toggle.OFF, topOf) } }
            var minY = Double.MAX_VALUE
            var maxY = -Double.MAX_VALUE
            for (v in group) {
                val y = topOf[v]!!
                minY = Math.min(minY, y)
                maxY = Math.max(maxY, y + items[v].h)
            }
            var width = 0.0
            for (v in group) {
                val item = items[v]
                item.moveTo(left + colX[column[v]!!], top + (topOf[v]!! - minY))
                width = Math.max(width, colX[column[v]!!] + item.w)
            }
            return doubleArrayOf(width, maxY - minY)
        }

        /** Average-position sweeps that reorder each column to cut crossings. */
        fun orderColumns(columns: List<MutableList<Int>>, column: Map<Int, Int>, outs: List<Set<Int>>, ins: List<Set<Int>>) {
            for (sweep in 0 until SWEEPS) {
                val down = sweep % 2 == 0
                val rank = HashMap<Int, Double>()
                for (col in columns) { for (i in col.indices) rank[col[i]] = (i + 0.5) / col.size }
                for (c in if (down) 1 until columns.size else columns.size - 2 downTo 0) {
                    val key = HashMap<Int, Double>()
                    for (v in columns[c]) {
                        var sum = 0.0
                        var count = 0
                        for (side in listOf(ins[v], outs[v])) {
                            for (u in side) {
                                val uc = column[u]
                                if (uc == null || (if (down) uc >= c else uc <= c)) continue
                                sum += rank[u]!!
                                count++
                            }
                        }
                        key[v] = if (count > 0) sum / count else rank[v]!!
                    }
                    columns[c].sortBy { key[it]!! }
                    for (i in columns[c].indices) rank[columns[c][i]] = (i + 0.5) / columns[c].size
                }
            }
        }

        /** Where a card would like its top edge: level with the cards it is wired to on one side. Null if none are placed. */
        fun neighbourTop(v: Int, ins: Set<Int>, outs: Set<Int>, column: Map<Int, Int>, col: Int, earlier: Toggle, topOf: Map<Int, Double>): Double? {
            var sum = 0.0
            var count = 0
            for (side in listOf(ins, outs)) {
                for (u in side) {
                    val uc = column[u]
                    if (uc == null || !topOf.containsKey(u) || (if (earlier == Toggle.ON) uc >= col else uc <= col)) continue
                    sum += topOf[u]!!
                    count++
                }
            }
            return if (count > 0) sum / count else null
        }

        /** Stacks a column top to bottom in its order, each card as close to where it wants to be as the one above allows. */
        fun stackColumn(items: List<Item>, col: List<Int>, topOf: MutableMap<Int, Double>, wantedTop: (Int) -> Double?) {
            var floor = -Double.MAX_VALUE
            for (v in col) {
                var y = wantedTop(v) ?: if (floor == -Double.MAX_VALUE) 0.0 else floor
                if (floor != -Double.MAX_VALUE) y = Math.max(y, floor)
                y = snapUp(y)
                topOf[v] = y
                floor = y + items[v].h + ROW_GAP
            }
        }

        fun snapUp(v: Double) = if (grid > 0) Math.ceil(v / grid - 1e-9) * grid else v
        fun snapDown(v: Double) = if (grid > 0) Math.floor(v / grid + 1e-9) * grid else v
    }

    /**
     * Finds a way round the cards for a wire whose plain shape runs through one: A* on a 10-unit grid from just outside one slot to just outside the other,
     * leaving and entering sideways. Cards, grown by MARGIN, are walls. A step costs its length, a turn costs more (in Circuit a 45 degree turn costs less than
     * a right angle), and a cell another output's wire runs through costs extra, so wires spread out. Pure, so it is tested without the game. Make one per
     * rebuild of the board's wires: it caps how much searching one frame does.
     */
    class Router(val style: WireStyle) {
        /** Search steps left for this frame. */
        var steps = 4 * MAX_STEPS
        /** Whether this frame's searching is used up: later wires keep their plain shape until the next frame. */
        fun tired() = steps < MAX_STEPS

        /**
         * The corner points (x, y pairs) from the slot at (x1, y1) facing d1 (1 right, -1 left) to the slot at (x2, y2) facing d2, running straight out of
         * each slot for stub first, round the cards (x, y, w, h) from near, and off cells another output has in taken. Null when there is no way within the caps.
         */
        fun route(x1: Float, y1: Float, d1: Float, x2: Float, y2: Float, d2: Float, stub: Float, cards: List<FloatArray>, taken: Map<Long, String>, source: String): FloatArray? {
            val sx = cell(x1 + stub * d1)
            val sy = cell(y1)
            val ex = cell(x2 + stub * d2)
            val ey = cell(y2)
            var ox = Math.min(sx, ex) - PAD
            var oy = Math.min(sy, ey) - PAD
            var mx = Math.max(sx, ex) + PAD
            var my = Math.max(sy, ey) + PAD
            for (r in cards) {
                ox = Math.min(ox, cell(r[0]) - 2)
                oy = Math.min(oy, cell(r[1]) - 2)
                mx = Math.max(mx, cell(r[0] + r[2]) + 2)
                my = Math.max(my, cell(r[1] + r[3]) + 2)
            }
            val w = mx - ox + 1
            val h = my - oy + 1
            if (w * h > MAX_CELLS) return null
            // Per cell: 0 free, 1 another output's wire runs there, 2 inside a card.
            val kind = ByteArray(w * h)
            for (j in 0 until h) { for (i in 0 until w) { if (source != (taken[key(ox + i, oy + j)] ?: source)) kind[j * w + i] = 1 } }
            for (r in cards) {
                val i0 = Math.ceil(((r[0] - MARGIN) / CELL - 0.5f).toDouble()).toInt() - ox
                val i1 = Math.floor(((r[0] + r[2] + MARGIN) / CELL - 0.5f).toDouble()).toInt() - ox
                val j0 = Math.ceil(((r[1] - MARGIN) / CELL - 0.5f).toDouble()).toInt() - oy
                val j1 = Math.floor(((r[1] + r[3] + MARGIN) / CELL - 0.5f).toDouble()).toInt() - oy
                for (j in Math.max(0, j0)..Math.min(h - 1, j1)) { for (i in Math.max(0, i0)..Math.min(w - 1, i1)) kind[j * w + i] = 2 }
            }
            val start = (sy - oy) * w + sx - ox
            val goal = (ey - oy) * w + ex - ox
            val first = start * 8 + (if (d1 > 0) 0 else 4)
            val last = if (d2 > 0) 4 else 0
            kind[start] = 0
            kind[goal] = 0
            // Per cell and heading: the cheapest cost found, the state it came from, and whether it is done. Queued as cost estimate bits, then state.
            val g = FloatArray(w * h * 8) { Float.MAX_VALUE }
            val from = IntArray(w * h * 8)
            val done = BooleanArray(w * h * 8)
            g[first] = 0f
            val open = PriorityQueue<Long>()
            open.add(first.toLong())
            var left = MAX_STEPS
            while (!open.isEmpty() && left > 0) {
                val s = open.poll().toInt()
                val c = s / 8
                val hd = s % 8
                val cx = c % w
                val cy = c / w
                if (c == goal && hd == last) {
                    val cells = ArrayList<Int>()
                    var t = s
                    while (t != first) {
                        cells.add(t / 8)
                        t = from[t]
                    }
                    cells.add(start)
                    cells.reverse()
                    val p = FloatArray(2 * cells.size + 4)
                    p[0] = x1
                    p[1] = y1
                    for (k in cells.indices) {
                        p[2 * k + 2] = (cells[k] % w + ox + 0.5f) * CELL
                        p[2 * k + 3] = (cells[k] / w + oy + 0.5f) * CELL
                    }
                    p[p.size - 2] = x2
                    p[p.size - 1] = y2
                    return straighten(p, y1, y2)
                }
                if (!done[s]) {
                    done[s] = true
                    for (nh in 0 until 8 step (if (style == WireStyle.CIRCUIT) 1 else 2)) {
                        val turn = Math.min(Math.abs(nh - hd), 8 - Math.abs(nh - hd))
                        val nx = cx + DX[nh]
                        val ny = cy + DY[nh]
                        // No sharp turns, no cards, and no slant across a card's corner.
                        if (turn > 2 || nx < 0 || ny < 0 || nx >= w || ny >= h || kind[ny * w + nx].toInt() == 2 || nh % 2 == 1 && (kind[cy * w + nx].toInt() == 2 || kind[ny * w + cx].toInt() == 2)) continue
                        val n = (ny * w + nx) * 8 + nh
                        val dx = Math.abs(nx + ox - ex)
                        val dy = Math.abs(ny + oy - ey)
                        val cost = g[s] + (if (nh % 2 == 1) DIAGONAL else 1f) + (if (kind[ny * w + nx].toInt() == 1) TAKEN else 0f) + (if (turn == 1) TURN_45 else if (turn == 2) TURN_90 else 0f)
                        if (cost >= g[n]) continue
                        g[n] = cost
                        from[n] = s
                        val estimate = cost + (if (style == WireStyle.CIRCUIT) Math.max(dx, dy) + (DIAGONAL - 1) * Math.min(dx, dy) else (dx + dy).toFloat())
                        open.add((java.lang.Float.floatToIntBits(estimate).toLong() shl 32) or n.toLong())
                    }
                }
                left--
                steps--
            }
            return null
        }

        companion object {
            const val CELL = 10
            const val PAD = 12
            const val MAX_CELLS = 40_000
            const val MAX_STEPS = 20_000
            const val MARGIN = 5f
            const val TURN_45 = 1.5f
            const val TURN_90 = 4f
            const val TAKEN = 3f
            const val DIAGONAL = 1.4142f
            const val RADIUS = 14f
            /** Headings: east, then clockwise in 45 degree steps (y grows down). Right Angles and Curved use the even ones. */
            val DX = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1)
            val DY = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)
            fun cell(v: Float) = Math.floor((v / CELL).toDouble()).toInt()
            fun key(cx: Int, cy: Int) = (cx.toLong() shl 32) or (cy.toLong() and 0xFFFFFFFFL)
            /** The cards (x, y, w, h) near a wire between these two points: the ones a search between them can meet. */
            @JvmStatic fun near(x1: Float, y1: Float, x2: Float, y2: Float, cards: List<FloatArray>): List<FloatArray> = cards.filter { r -> r[0] < Math.max(x1, x2) + PAD * CELL && r[0] + r[2] > Math.min(x1, x2) - PAD * CELL && r[1] < Math.max(y1, y2) + PAD * CELL && r[1] + r[3] > Math.min(y1, y2) - PAD * CELL }
            /** Whether the first n points of the path (x, y pairs) run through the inside of any of the cards. Slots on a card's edge do not count. */
            @JvmStatic fun hits(p: FloatArray, n: Int, cards: List<FloatArray>) = cards.any { r -> (1 until n).any { k -> crosses(p[2 * k - 2], p[2 * k - 1], p[2 * k], p[2 * k + 1], r[0] + 1, r[1] + 1, r[0] + r[2] - 1, r[1] + r[3] - 1) } }

            /** Whether the piece a-b runs through the box (x0, y0)-(x1, y1), by clipping it to the box. */
            fun crosses(ax: Float, ay: Float, bx: Float, by: Float, x0: Float, y0: Float, x1: Float, y1: Float): Boolean {
                var t0 = 0f
                var t1 = 1f
                val dir = floatArrayOf(ax - bx, bx - ax, ay - by, by - ay)
                val room = floatArrayOf(ax - x0, x1 - ax, ay - y0, y1 - ay)
                for (i in 0 until 4) {
                    if (dir[i] == 0f) {
                        if (room[i] < 0) return false
                        continue
                    }
                    val t = room[i] / dir[i]
                    if (dir[i] < 0) { t0 = Math.max(t0, t) }
                    else { t1 = Math.min(t1, t) }
                    if (t0 > t1) return false
                }
                return true
            }

            /** Notes the cells the path runs through as taken by its output, where no other output has them yet. */
            @JvmStatic fun mark(p: FloatArray, source: String, taken: MutableMap<Long, String>) {
                for (k in 1 until p.size / 2) {
                    val dx = p[2 * k] - p[2 * k - 2]
                    val dy = p[2 * k + 1] - p[2 * k - 1]
                    val len = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                    var t = 0f
                    while (t < len) {
                        taken.putIfAbsent(key(cell(p[2 * k - 2] + dx * t / len), cell(p[2 * k - 1] + dy * t / len)), source)
                        t += CELL / 2f
                    }
                }
            }

            /**
             * Puts the first and last straight runs of a path through cell middles on the slots' own heights, keeping slants at 45 degrees, and keeps only the corners.
             * Null when the whole path is one run, which only a jog at the slot could fit.
             */
            fun straighten(p: FloatArray, y1: Float, y2: Float): FloatArray? {
                val n = p.size / 2
                var a = 1
                var b = n - 2
                while (a < n - 1 && p[2 * a + 1] == p[3]) a++
                while (b > 0 && p[2 * b + 1] == p[2 * n - 3]) b--
                if (a == n - 1) return null
                for (k in 1 until a) p[2 * k + 1] = y1
                for (k in b + 1 until n - 1) p[2 * k + 1] = y2
                if (p[2 * a] != p[2 * a - 2]) { p[2 * a - 2] = p[2 * a] - Math.signum(p[2 * a] - p[2 * a - 2]) * Math.abs(p[2 * a + 1] - y1) }
                if (p[2 * b + 2] != p[2 * b]) { p[2 * b + 2] = p[2 * b] + Math.signum(p[2 * b + 2] - p[2 * b]) * Math.abs(p[2 * b + 1] - y2) }
                val q = FloatArray(p.size)
                var m = 0
                for (k in 0 until n) {
                    val x = p[2 * k]
                    val y = p[2 * k + 1]
                    if (m > 0 && Math.abs(x - q[2 * m - 2]) < 0.01f && Math.abs(y - q[2 * m - 1]) < 0.01f) continue
                    // A point in line with the two before it replaces the middle one.
                    if (m > 1 && Math.abs((q[2 * m - 2] - q[2 * m - 4]) * (y - q[2 * m - 1]) - (q[2 * m - 1] - q[2 * m - 3]) * (x - q[2 * m - 2])) < 0.5f) m--
                    q[2 * m] = x
                    q[2 * m + 1] = y
                    m++
                }
                return q.copyOf(2 * m)
            }

            /** Rounds each corner of the path into a short curve, for the Curved style. */
            @JvmStatic fun smooth(p: FloatArray): FloatArray {
                val n = p.size / 2
                var m = 1
                val q = FloatArray(12 * n - 20)
                q[0] = p[0]
                q[1] = p[1]
                for (k in 1 until n - 1) {
                    val cx = p[2 * k]
                    val cy = p[2 * k + 1]
                    val la = Math.hypot((p[2 * k - 2] - cx).toDouble(), (p[2 * k - 1] - cy).toDouble()).toFloat()
                    val lb = Math.hypot((p[2 * k + 2] - cx).toDouble(), (p[2 * k + 3] - cy).toDouble()).toFloat()
                    val r = Math.min(RADIUS, Math.min(la, lb) / 2)
                    val ax = cx + (p[2 * k - 2] - cx) / la * r
                    val ay = cy + (p[2 * k - 1] - cy) / la * r
                    val bx = cx + (p[2 * k + 2] - cx) / lb * r
                    val by = cy + (p[2 * k + 3] - cy) / lb * r
                    for (i in 0..5) {
                        val t = i / 5f
                        val u = 1 - t
                        q[2 * m] = u * u * ax + 2 * u * t * cx + t * t * bx
                        q[2 * m + 1] = u * u * ay + 2 * u * t * cy + t * t * by
                        m++
                    }
                }
                q[2 * m] = p[2 * n - 2]
                q[2 * m + 1] = p[2 * n - 1]
                return q
            }
        }
    }
}
