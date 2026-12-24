package com.gregsheet
import com.gregsheet.client.*
import com.gregsheet.core.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
/** A wire between two cards with a third card in the way goes round it, in every Wire Style. */
class WireRouteTest {
    @Test
    fun wireGoesRoundCardInTheWay() {
        val left = floatArrayOf(0f, 0f, 120f, 80f)
        val middle = floatArrayOf(200f, -20f, 120f, 120f)
        val right = floatArrayOf(400f, 0f, 120f, 80f)
        val cards = listOf(left, middle, right)
        for (style in WireStyle.entries) {
            // From the left card's output on its right edge to the right card's input on its left edge, level with each other.
            var p = CoreLayout.Router(style).route(120f, 40f, 1f, 400f, 40f, -1f, 12f, CoreLayout.Router.near(120f, 40f, 400f, 40f, cards), HashMap(), "a")
            assertNotNull(p, "$style: a way round")
            if (style == WireStyle.CURVED) p = CoreLayout.Router.smooth(p!!)
            p!!
            assertTrue(CoreLayout.Router.hits(floatArrayOf(120f, 40f, 400f, 40f), 2, listOf(middle)), "the straight wire runs through the middle card")
            assertFalse(CoreLayout.Router.hits(p, p.size / 2, cards), "$style: route ${p.contentToString()} crosses no card")
            assertArrayEquals(floatArrayOf(120f, 40f, 400f, 40f), floatArrayOf(p[0], p[1], p[p.size - 2], p[p.size - 1]), "$style: starts and ends on the slots")
            assertEquals(40f, p[3], 0.01f, "$style: leaves the slot sideways")
            assertEquals(40f, p[p.size - 3], 0.01f, "$style: enters the slot sideways")
        }
    }

    /** A belt that runs down at x = 150, between two columns of cells, keeps the next one a full belt away. */
    @Test
    fun wireKeepsClearOfBelt() {
        val cards = listOf(floatArrayOf(0f, 0f, 120f, 80f), floatArrayOf(180f, 0f, 120f, 80f), floatArrayOf(0f, 160f, 120f, 80f), floatArrayOf(180f, 160f, 120f, 80f))
        val taken = HashMap<Long, String>()
        CoreLayout.Router.mark(floatArrayOf(120f, 40f, 150f, 40f, 150f, 200f, 180f, 200f), "belt", taken, 4.9f)
        val p = CoreLayout.Router(WireStyle.RIGHT_ANGLES).route(120f, 200f, 1f, 340f, -60f, -1f, 12f, cards, taken, "pipe")!!
        val down = (1 until p.size / 2).filter { p[2 * it] == p[2 * it - 2] && minOf(p[2 * it + 1], p[2 * it - 1]) < 100f }.map { p[2 * it] }
        assertTrue(down.isNotEmpty() && down.all { Math.abs(it - 150f) >= 10f }, "runs up at $down in ${p.contentToString()}")
    }

    /** A machine that is slow because a wire brings too little: the wire is short, and says so by the same number as the card. */
    @Test
    fun wireOfStarvedMachineIsShort() {
        val g = CoreModelGraph()
        val from = g.machine("Electrolyzer", 20.0, outs = listOf(fluid("gtceu:hydrogen", 1000.0)))
        val to = g.machine("Reactor", 20.0, listOf(fluid("gtceu:hydrogen", 4000.0), item("minecraft:stick", 1.0)), listOf(item("minecraft:stone", 1.0)))
        g.addConnection(from.id, 0, to.id, 0)
        g.computeSummary()
        assertEquals(0.25, to.efficiency, 1e-6)
        assertEquals(0.25f, ClientRender.Wires.calculateSaturationRatio(g, to, 0), 1e-6f)
    }
}
