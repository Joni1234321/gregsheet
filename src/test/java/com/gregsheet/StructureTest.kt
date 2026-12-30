package com.gregsheet
import com.gregsheet.compat.repeats
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
/** How high a tower was meant to be, told from the blocks that stand there. */
class StructureTest {
    /** A bottom, 1 to 11 layers and a top. A layer is hollow and the top is not, so one taken for the other has 1 wrong block, and air has 9. */
    fun wrong(built: String) = { slice: Int, at: Int -> if (built.getOrNull(at) == "BLT"[slice]) 0 else if (built.getOrNull(at) == null) 9 else 1 }
    val tower = listOf(1..1, 1..11, 1..1)
    fun count(built: String, how: List<Int>) = "B" .repeat(how[0]).plus("L".repeat(how[1])).plus("T".repeat(how[2])).indices.sumOf { at ->
        wrong(built)(if (at < how[0]) 0 else if (at < how[0] + how[1]) 1 else 2, at)
    }

    @Test
    fun oneBadLayerStaysOneProblem() {
        assertEquals(listOf(1, 5, 1), repeats(tower, wrong("BLLLLLT")))
        assertEquals(listOf(1, 5, 1), repeats(tower, wrong("BLLxLLT")))
        assertEquals(1, count("BLLxLLT", listOf(1, 5, 1)))
    }

    /** Nothing built yet: the smallest one. */
    @Test
    fun smallestWhenNothingStands() { assertEquals(listOf(1, 1, 1), repeats(tower, wrong(""))) }
}
