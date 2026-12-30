package com.gregsheet
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Choice
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Grows
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Legend
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Plan
import com.gregsheet.compat.CompatGregtechMultiblocks.Patterns.Role
import com.gregsheet.compat.CompatGregtechMultiblocks.SharedWalls
import com.gregsheet.core.*
import net.minecraft.world.item.ItemStack
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
/** How many blocks several of one multiblock take when they share walls. */
@ExtendWith(TestMinecraftBootstrap::class)
class SharedWallsTest {
    fun plan(layers: List<List<String>>, grows: Grows = Grows.LAYERS, repeats: Map<Int, IntRange> = mapOf(), hatch: String = "MUFFLER") = Plan(layers, grows, repeats,
        listOf('S' to Role.CONTROLLER, 'A' to Role.HATCH, 'B' to Role.COIL, 'C' to Role.PART, '·' to Role.AIR).map { (letter, role) ->
            Legend(letter, 0, role, ItemStack.EMPTY, when (role) {
                Role.PART -> listOf(Choice(listOf(), listOf(hatch), 0, 0))
                Role.HATCH -> listOf(Choice(listOf("Casing"), listOf(), 9, 0), Choice(listOf(), listOf("IMPORT_ITEMS"), 0, 0))
                else -> listOf()
            })
        })
    val furnace = plan(listOf(listOf("AAA", "AAA", "ASA"), listOf("BBB", "B·B", "BBB"), listOf("BBB", "B·B", "BBB"), listOf("AAA", "ACA", "AAA")))
    fun counts(plan: Plan) = plan.legend.associate { it.letter to it.count }.filterKeys { it != '·' }

    @Test
    fun blastFurnaces() {
        val row = SharedWalls.join(furnace, Walls.ONE_ROW, 4)
        assertEquals(mapOf('S' to 4, 'A' to 46, 'B' to 46, 'C' to 4), counts(row))
        assertEquals(listOf("AAAAAAAAA", "AAAAAAAAA", "ASASASASA"), row.layers[0])
        val square = SharedWalls.join(furnace, Walls.TWO_ROWS, 4)
        assertEquals(mapOf('S' to 4, 'A' to 42, 'B' to 42, 'C' to 4), counts(square))
        assertEquals(listOf("ASASA", "AAAAA", "AAAAA", "AAAAA", "ASASA"), square.layers[0], "the back row faces the other way")
        assertEquals(listOf("ASA  ", "AAA  ", "AAAAA", "AAAAA", "ASASA"), SharedWalls.join(furnace, Walls.TWO_ROWS, 3).layers[0])
    }

    /** Each furnace keeps 9 of its 16 casings, so up to 7 hatches; of the 4 a corner one has for itself on each layer, one is the controller's and one the muffler's. */
    @Test
    fun hatchesForTwoMachines() {
        val one = SharedWalls.written(furnace, 34)
        fun double(walls: Walls, hatches: Int) = SharedWalls.double(one, SharedWalls.spots(one, walls, 4), hatches)
        assertEquals(listOf(0, 0, 2), listOf(5, 6, 7).map { double(Walls.TWO_ROWS, it) })
        assertEquals(listOf(0, 0, 3), listOf(5, 6, 7).map { double(Walls.ONE_ROW, it) })
    }

    /** A hatch that only one machine may use, or the controller itself, keeps that wall apart. */
    @Test
    fun wallsThatStayApart() {
        val laser = plan(listOf(listOf("AAA", "C·C", "ASA")), hatch = "INPUT_LASER")
        assertEquals(listOf("AAAAAA", "C·CC·C", "ASAASA"), SharedWalls.join(laser, Walls.ONE_ROW, 2).layers[0])
        assertEquals(listOf("ASA", "C·C", "AAA", "C·C", "ASA"), SharedWalls.join(laser, Walls.TWO_ROWS, 2).layers[0], "the backs still share theirs")
        assertEquals(listOf("AAAAA", "C·C·C", "ASASA"), SharedWalls.join(plan(laser.layers), Walls.ONE_ROW, 2).layers[0], "a muffler may be shared")
    }

    /** A tower is as high as the blocks of its parts list say, and a line that grows sideways as long. */
    @Test
    fun repeatsWrittenOut() {
        val tower = plan(listOf(listOf("AAA", "AAA", "ASA"), listOf("AAA", "A·A", "AAA"), listOf("AAA", "AAA", "AAA")), repeats = mapOf(1 to 1..11))
        assertEquals(7, SharedWalls.written(tower, 9 + 5 * 8 + 9).layers.size)
        assertEquals(3, SharedWalls.written(tower, 0).layers.size, "the lowest when the parts are not known")
        assertEquals(listOf("SAAAB"), SharedWalls.written(plan(listOf(listOf("SAB")), Grows.COLUMNS, mapOf(1 to 1..9)), 5).layers[0])
    }

    @Test
    fun savedWithTheCard() {
        val node = CoreModelNode.create("Electric Blast Furnace", 10.0, 120.0, Voltage.MV)
        node.walls = Walls.TWO_ROWS
        assertEquals(Walls.TWO_ROWS, CoreModelNode.deserializeNBT(node.serializeNBT())!!.walls)
        assertEquals(Walls.TWO_ROWS, node.copy().walls)
    }
}
