package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreUtil.listTag
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import net.minecraft.nbt.*
/** A box on the board around machines: a plain group or a compound machine. */
class CoreModelBox(@JvmField val id: String, @JvmField var title: String, color: Int, @JvmField var posX: Double, @JvmField var posY: Double, width: Double, height: Double) {
    @JvmField var color = if (color != 0) color else COLOR_BLUE
    @JvmField var width = max(MIN_WIDTH, width)
    @JvmField var height = max(MIN_HEIGHT, height)
    @JvmField var note = ""
    @JvmField val containedNodeIds: MutableSet<String> = LinkedHashSet()
    /** A normal Box, or a compound one that moves as one piece. */
    enum class BoxKind { NORMAL, COMPOUND }
    @JvmField var boxKind = BoxKind.NORMAL
    @JvmField var compoundGroupId = ""
    /** Read from old saves only: the page turns such a box into a shared group (see CoreModelGraph.deserializeNBT). */
    @Transient @JvmField var legacySharedMachine = false

    fun fitAround(b: DoubleArray, padding: Double) {
        if (b[0] == Double.MAX_VALUE) return
        posX = b[0] - padding
        posY = b[1] - padding - HEADER_HEIGHT
        width = max(MIN_WIDTH, (b[2] - b[0]) + padding * 2)
        height = max(MIN_HEIGHT, (b[3] - b[1]) + padding * 2 + HEADER_HEIGHT)
    }

    fun getEnclosedNodes(nodes: Collection<CoreModelNode>): MutableList<CoreModelNode> {
        val result = ArrayList<CoreModelNode>()
        for (n in nodes) { if (isPointInside(n.posX + n.getCardWidth() / 2.0, n.posY + n.displayHeight / 2.0)) result.add(n) }
        return result
    }

    /** Whatever sits inside the box. */
    fun getEnclosedNodes(graph: CoreModelGraph?): List<CoreModelNode> = if (graph == null) listOf() else getEnclosedNodes(graph.nodes)

    fun getEnclosedNotes(graph: CoreModelGraph): MutableList<Note> {
        val result = ArrayList<Note>()
        for (note in graph.stickyNotes) { if (isPointInside(note.posX + note.width / 2.0, note.posY + note.height / 2.0)) result.add(note) }
        return result
    }

    fun recomputeBounds(nodes: Collection<CoreModelNode>, padding: Double) {
        val bounds = emptyBounds()
        for (n in nodes) grow(bounds, n.posX, n.posY, n.getCardWidth().toDouble(), n.displayHeight.toDouble())
        fitAround(bounds, padding)
    }

    fun autoFit(graph: CoreModelGraph, padding: Double): Boolean {
        val targets = ArrayList<CoreModelNode>()
        for (nid in containedNodeIds) {
            val n = graph.findNodeById(nid)
            if (n != null && !targets.contains(n)) targets.add(n)
        }
        for (n in graph.nodes) {
            if (targets.contains(n)) continue
            val w = n.getCardWidth()
            val h = n.displayHeight
            // Its centre is inside, or it overlaps the box at all.
            if (isPointInside(n.posX + w / 2.0, n.posY + h / 2.0) || (n.posX < posX + width && n.posX + w > posX && n.posY < posY + height && n.posY + h > posY)) { targets.add(n) }
        }
        if (targets.isEmpty()) return false
        recomputeBounds(targets, padding)
        for (n in targets) containedNodeIds.add(n.id)
        return true
    }

    fun moveBy(dx: Double, dy: Double) {
        posX += dx
        posY += dy
    }

    fun isPointInside(canvasX: Double, canvasY: Double) = inside(canvasX, canvasY, posX, posY, width, height)
    fun isPointInHeader(canvasX: Double, canvasY: Double) = inside(canvasX, canvasY, posX, posY, width, HEADER_HEIGHT)
    fun containsNode(nodeId: String) = containedNodeIds.contains(nodeId)
    fun addNode(nodeId: String) { containedNodeIds.add(nodeId) }
    fun removeNode(nodeId: String) { containedNodeIds.remove(nodeId) }
    fun cycleColor() { color = nextColor(PALETTE, color) }

    // ---------------------------------------------------------------- saving
    fun serializeNBT(): CompoundTag {
        val tag = CompoundTag()
        tag.putString("id", id)
        tag.putString("title", title)
        tag.putInt("color", color)
        tag.putDouble("posX", posX)
        tag.putDouble("posY", posY)
        tag.putDouble("width", width)
        tag.putDouble("height", height)
        tag.putString("note", note)
        if (boxKind == BoxKind.COMPOUND) {
            tag.putBoolean("isCompoundFrame", true)
            if (compoundGroupId.isNotEmpty()) tag.putString("compoundGroupId", compoundGroupId)
        }
        tag.put("nodes", listTag(containedNodeIds) { StringTag.valueOf(it) })
        return tag
    }

    fun copy() = deserializeNBT(serializeNBT())
    // ---------------------------------------------------------------- getters and setters
    fun setTitle(title: String) { this.title = title }

    fun setPos(posX: Double, posY: Double) {
        this.posX = posX
        this.posY = posY
    }

    fun setWidth(width: Double) { this.width = max(MIN_WIDTH, width) }
    fun setHeight(height: Double) { this.height = max(MIN_HEIGHT, height) }
    fun setNote(note: String) { this.note = note }
    fun setCompoundGroupId(compoundGroupId: String) { this.compoundGroupId = compoundGroupId }

    /** A sticky note on the board. */
    class Note(@JvmField val id: String, @JvmField var title: String, @JvmField var content: String, color: Int, @JvmField var posX: Double, @JvmField var posY: Double, width: Double, height: Double) {
        @JvmField var color = if (color != 0) color else COLOR_AMBER
        @JvmField var width = max(MIN_WIDTH, width)
        @JvmField var height = max(MIN_HEIGHT, height)

        fun moveBy(dx: Double, dy: Double) {
            posX += dx
            posY += dy
        }

        fun isPointInside(canvasX: Double, canvasY: Double) = inside(canvasX, canvasY, posX, posY, width, height)
        fun isPointInHeader(canvasX: Double, canvasY: Double) = inside(canvasX, canvasY, posX, posY, width, HEADER_HEIGHT)
        fun cycleColor() { color = nextColor(PALETTE, color) }

        fun serializeNBT(): CompoundTag {
            val tag = CompoundTag()
            tag.putString("id", id)
            tag.putString("title", title)
            tag.putString("content", content)
            tag.putInt("color", color)
            tag.putDouble("posX", posX)
            tag.putDouble("posY", posY)
            tag.putDouble("width", width)
            tag.putDouble("height", height)
            return tag
        }

        fun copy() = deserializeNBT(serializeNBT())
        fun setTitle(title: String) { this.title = title }
        fun setContent(content: String) { this.content = content }
        fun setPos(posX: Double, posY: Double) { this.posX = posX; this.posY = posY }
        fun setWidth(width: Double) { this.width = max(MIN_WIDTH, width) }
        fun setHeight(height: Double) { this.height = max(MIN_HEIGHT, height) }

        companion object {
            const val COLOR_AMBER = 0xFFF59E0B.toInt()
            // amber, emerald, cyan, purple, rose, slate
            @JvmField val PALETTE = intArrayOf(COLOR_AMBER, 0xFF10B981.toInt(), 0xFF06B6D4.toInt(), 0xFF8B5CF6.toInt(), 0xFFF43F5E.toInt(), 0xFF64748B.toInt())
            const val MIN_WIDTH = 100.0
            const val MIN_HEIGHT = 60.0
            const val HEADER_HEIGHT = 18.0
            @JvmStatic fun create(title: String, content: String, color: Int, posX: Double, posY: Double) = Note(UUID.randomUUID().toString(), title, content, color, posX, posY, 160.0, 100.0)
            @JvmStatic fun deserializeNBT(tag: CompoundTag) = Note(tag.getString("id"), tag.getString("title"), tag.getString("content"), tag.getInt("color"), tag.getDouble("posX"), tag.getDouble("posY"), tag.getDouble("width"), tag.getDouble("height"))
        }
    }

    companion object {
        const val COLOR_BLUE = 0xFF3B82F6.toInt()
        const val COLOR_EMERALD = 0xFF10B981.toInt()
        const val COLOR_PURPLE = 0xFF8B5CF6.toInt()
        // blue, emerald, purple, amber, rose, slate, cyan, lime
        @JvmField val PALETTE = intArrayOf(COLOR_BLUE, COLOR_EMERALD, COLOR_PURPLE, 0xFFF59E0B.toInt(), 0xFFF43F5E.toInt(), 0xFF64748B.toInt(), 0xFF06B6D4.toInt(), 0xFF84CC16.toInt())
        const val HEADER_HEIGHT = 24.0
        const val MIN_WIDTH = 120.0
        const val MIN_HEIGHT = 80.0
        const val DEFAULT_PADDING = 24.0
        fun inside(x: Double, y: Double, left: Double, top: Double, w: Double, h: Double) = x >= left && x <= left + w && y >= top && y <= top + h

        fun nextColor(palette: IntArray, color: Int): Int {
            for (i in palette.indices) { if (palette[i] == color) return palette[(i + 1) % palette.size] }
            return palette[0]
        }

        @JvmStatic fun createFromNodes(title: String, nodes: Collection<CoreModelNode>, color: Int) = createFromElements(title, nodes, listOf(), color)

        @JvmStatic fun createFromElements(title: String, nodes: Collection<CoreModelNode>, notes: Collection<Note>, color: Int): CoreModelBox {
            val box = CoreModelBox(UUID.randomUUID().toString(), title, color, 0.0, 0.0, MIN_WIDTH, MIN_HEIGHT)
            val bounds = emptyBounds()
            for (n in nodes) {
                box.addNode(n.id)
                grow(bounds, n.posX, n.posY, n.getCardWidth().toDouble(), n.displayHeight.toDouble())
            }
            for (note in notes) grow(bounds, note.posX, note.posY, note.width, note.height)
            box.fitAround(bounds, DEFAULT_PADDING)
            return box
        }

        /** {minX, minY, maxX, maxY}; minX stays at MAX_VALUE while nothing was added. */
        fun emptyBounds() = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)

        @JvmStatic fun grow(b: DoubleArray, x: Double, y: Double, w: Double, h: Double) {
            b[0] = min(b[0], x)
            b[1] = min(b[1], y)
            b[2] = max(b[2], x + w)
            b[3] = max(b[3], y + h)
        }

        @JvmStatic fun deserializeNBT(tag: CompoundTag): CoreModelBox {
            val box = CoreModelBox(tag.getString("id"), tag.getString("title"), tag.getInt("color"), tag.getDouble("posX"), tag.getDouble("posY"), tag.getDouble("width"), tag.getDouble("height"))
            box.setNote(tag.getString("note"))
            if (tag.getBoolean("isCompoundFrame")) {
                box.boxKind = BoxKind.COMPOUND
                box.setCompoundGroupId(tag.getString("compoundGroupId"))
            }
            box.legacySharedMachine = tag.getBoolean("isSharedMachineFrame")
            if (tag.contains("nodes", Tag.TAG_LIST.toInt())) {
                val list = tag.getList("nodes", Tag.TAG_STRING.toInt())
                for (i in 0 until list.size) box.addNode(list.getString(i))
            }
            return box
        }
    }
}
