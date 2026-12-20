package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelBox.BoxKind
import java.util.ArrayDeque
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
    /** Wide enough for the rate tags beside unwired slots. */
    const val COLUMN_GAP = 120.0
    const val ROW_GAP = 30.0
    const val GROUP_GAP = 60.0
    const val NOTE_REACH = 120.0
    const val LOOSE_ROW_WIDTH = 1400.0
    const val SWEEPS = 8
    /** A card's saved size, for when the screen has not measured it. */
    @JvmStatic fun savedSize(node: CoreModelNode) = doubleArrayOf(node.getCardWidth().toDouble(), node.displayHeight.toDouble())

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
            @JvmStatic fun capture(graph: CoreModelGraph): Positions {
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
}
