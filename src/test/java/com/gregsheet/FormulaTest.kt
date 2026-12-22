package com.gregsheet
import com.gregsheet.client.ClientFormulas.Formula
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
class FormulaTest {
    /** Atoms are counted through brackets, brackets in brackets, isotopes and signs that are no element. */
    @Test
    fun countsAtoms() {
        for ((formula, atoms) in listOf("N₇₈O₂₁Ar₉" to "N78 O21 Ar9", "C₆H₄(CH₃)₂" to "C8 H10", "Fe" to "Fe1", "Ca₅(PO₄)₃(OH)" to "Ca5 P3 O13 H1",
            "((SiO₂)₅Fe)₂Mg" to "Si10 O20 Fe2 Mg1", "U-238F₆" to "U-2381 F6", "?" to ""))
            assertEquals(atoms, Formula(formula, 0xFF8100).atoms.joinToString(" ") { (element, n) -> "$element$n" }, formula)
        assertEquals(listOf("C₆", "H₄", "(CH₃)₂"), Formula("C₆H₄(CH₃)₂", 0).groups)
        assertEquals(listOf("C₈", "H₁₀"), Formula("C₆H₄(CH₃)₂", 0).boxes)
    }
}
