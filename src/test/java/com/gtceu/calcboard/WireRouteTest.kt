package com.gtceu.calcboard
import com.gtceu.calcboard.core.*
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
        for (style in CoreModelTypes.WireStyle.entries) {
            // From the left card's output on its right edge to the right card's input on its left edge, level with each other.
            var p = CoreLayout.Router(style).route(120f, 40f, 1f, 400f, 40f, -1f, 12f, CoreLayout.Router.near(120f, 40f, 400f, 40f, cards), HashMap(), "a")
            assertNotNull(p, "$style: a way round")
            if (style == CoreModelTypes.WireStyle.CURVED) p = CoreLayout.Router.smooth(p!!)
            p!!
            assertTrue(CoreLayout.Router.hits(floatArrayOf(120f, 40f, 400f, 40f), 2, listOf(middle)), "the straight wire runs through the middle card")
            assertFalse(CoreLayout.Router.hits(p, p.size / 2, cards), "$style: route ${p.contentToString()} crosses no card")
            assertArrayEquals(floatArrayOf(120f, 40f, 400f, 40f), floatArrayOf(p[0], p[1], p[p.size - 2], p[p.size - 1]), "$style: starts and ends on the slots")
            assertEquals(40f, p[3], 0.01f, "$style: leaves the slot sideways")
            assertEquals(40f, p[p.size - 3], 0.01f, "$style: enters the slot sideways")
        }
    }
}
