package com.gtceu.calcboard;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GaussJordanEliminatorTest {

    @Test
    @DisplayName("Solves a 3x3 material balance conservation system")
    void testSolve3x3Conservation() {
        // Node 0 produces 4.0 A
        // Node 1 consumes 2.0 A and produces 1.0 B
        // Node 2 consumes 2.0 B
        // Anchor: Node 2 count = 2.0 (needs 4.0 B)
        // x2 = 2.0
        // - 1.0 x1 + 2.0 x2 = 0 => x1 = 4.0
        // - 4.0 x0 + 2.0 x1 = 0 => x0 = 2.0
        double[][] a = {
                {0.0, 0.0, 1.0},
                {0.0, -1.0, 2.0},
                {-4.0, 2.0, 0.0}
        };
        double[] b = {2.0, 0.0, 0.0};

        CoreSolverLinear.GaussJordan.Solution sol = CoreSolverLinear.GaussJordan.solve(a, b);
        assertEquals(CoreSolverLinear.GaussJordan.ResultStatus.SOLVED, sol.status());
        assertEquals(2.0, sol.values()[0], 1e-6);
        assertEquals(4.0, sol.values()[1], 1e-6);
        assertEquals(2.0, sol.values()[2], 1e-6);
    }

    @Test
    @DisplayName("Detects contradictory infeasible systems accurately")
    void testDetectInfeasibleSystem() {
        // x + y = 2
        // x + y = 5  (Contradiction: 0 = 3)
        double[][] a = {
                {1.0, 1.0},
                {1.0, 1.0}
        };
        double[] b = {2.0, 5.0};

        CoreSolverLinear.GaussJordan.Solution sol = CoreSolverLinear.GaussJordan.solve(a, b);
        assertEquals(CoreSolverLinear.GaussJordan.ResultStatus.INFEASIBLE, sol.status());
    }
}
