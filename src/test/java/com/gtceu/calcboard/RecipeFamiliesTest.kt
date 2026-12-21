package com.gtceu.calcboard
import com.gtceu.calcboard.core.CoreModelRecipe.Families
import com.gtceu.calcboard.core.CoreModelRecipe.Searchable
import com.gtceu.calcboard.core.CoreModelGraph
import com.gtceu.calcboard.core.CoreSolverOres
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.id
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
/** Recipes that repeat per material are one family, told by item names alone. */
@ExtendWith(TestMinecraftBootstrap::class)
class RecipeFamiliesTest {
    fun recipe(category: String, inputs: List<String>, outputs: List<String>) = Searchable(null, null, inputs[0], "gtceu", category, category, null, null, inputs.map { id("gtceu:$it")!! }.toTypedArray(), outputs.map { id("gtceu:$it")!! }.toTypedArray(), null, null, Toggle.ON)
    fun wash(material: String, water: String, byproduct: String) = recipe("ore_washer", listOf("crushed_${material}_ore", water), listOf("purified_${material}_ore", "${byproduct}_dust", "stone_dust"))

    @Test
    fun foldsPerMaterial() {
        Families.materials = setOf("iron", "gold", "copper", "tin", "platinum", "quartz", "nether_quartz", "nickel", "water", "distilled_water", "stone", "bronze", "granite", "granite_red", "almandine", "red_garnet")
        val washes = listOf(wash("iron", "water", "nickel"), wash("gold", "water", "copper"), wash("nether_quartz", "water", "quartz"), wash("platinum", "water", "nickel"))
        val distilled = listOf(wash("iron", "distilled_water", "nickel"), wash("gold", "distilled_water", "copper"), wash("tin", "distilled_water", "iron"))
        val loners = listOf(recipe("alloy_smelter", listOf("copper_ingot", "tin_dust"), listOf("bronze_ingot")), recipe("bender", listOf("iron_ingot"), listOf("iron_plate")), recipe("bender", listOf("gold_ingot"), listOf("gold_plate")))
        val grinds = listOf("almandine", "iron", "gold").map { recipe("macerator", listOf("red_granite_${it}_ore"), listOf("crushed_${it}_ore", "red_garnet_gem", "granite_red_dust")) }
        val anyRock = listOf(listOf("granite_iron_ore", "iron_ore"), listOf("gold_ore", "granite_gold_ore"), listOf("tin_ore", "granite_tin_ore")).map { recipe("macerator", it, listOf("crushed_${it[0].removePrefix("granite_").removeSuffix("_ore")}_ore", "${it[0].removePrefix("granite_").removeSuffix("_ore")}_gem")) }
        val members = Families.build(washes + distilled + loners + grinds + anyRock)
        assertEquals("Ore → Crushed Ore", members[anyRock[0]]?.family?.title, "a tag's choices fold in any order")
        assertSame(members[anyRock[0]]?.family, members[grinds[1]]?.family, "one family for an ore in any rock")
        assertEquals(listOf("almandine", "iron", "gold"), grinds.map { members[it]?.material }, "the ore counts, not the rock it sits in")
        assertEquals("Ore → Crushed Ore", members[grinds[0]]!!.family.title, "the rock is left out")
        val family = members[washes[0]]!!.family
        assertTrue(washes.all { members[it]?.family === family }, "washing with water is one family, whatever the byproduct")
        assertEquals(4, family.materialCount)
        assertEquals("Crushed Ore → Purified Ore", family.title)
        assertEquals("nether_quartz", members[washes[2]]!!.material, "the longest material name wins")
        assertEquals("platinum", members[washes[3]]!!.material, "tin is not found inside platinum")
        assertTrue(distilled.all { members[it] != null && members[it]!!.family !== family } && members[distilled[0]]!!.family === members[distilled[2]]!!.family, "distilled water is a family of its own")
        assertTrue(loners.none { it in members }, "an alloy has no material on both sides, and two materials are too few")
    }

    @Test
    fun genericCardTakesTheSameKindOfItem() {
        val washer = CoreModelGraph().machine("Ore Washer", 20.0, listOf(item("gtceu:crushed_iron_ore", 1.0), fluid("minecraft:water", 100.0)))
        val slot = washer.inputs[0]
        val gold = item("gtceu:crushed_gold_ore", 1.0)
        assertFalse(CoreSolverOres.adoptable(washer, slot, gold), "a normal card takes only its own item")
        washer.genericMaterial = "iron"
        assertTrue(CoreSolverOres.adoptable(washer, slot, gold))
        assertFalse(CoreSolverOres.adoptable(washer, slot, item("gtceu:purified_gold_ore", 1.0)), "another stage does not fit")
        assertFalse(CoreSolverOres.adoptable(washer, washer.inputs[1], fluid("gtceu:distilled_water", 100.0)), "a slot without the material stays as it is")
    }
}
