package com.gtceu.calcboard;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure headless calculation engine for computing finite batch run projections.
 * Given a steady-state balance summary and a reference ingredient target amount,
 * projects the total time required, raw material requirements, output yields, and energy deltas.
 */
public final class CoreSolverBatch {

    private static final double EPSILON = 1e-9;
    private static final double TICKS_PER_SECOND = 20.0;

    private CoreSolverBatch() {}

    public static Result calculate(
            CoreSolverSummary.Balance summary,
            CoreModelRecipe.Stack refStack,
            double amount,
            boolean isInputRef
    ) {
        if (summary == null || refStack == null || amount <= 0.0 || Double.isNaN(amount) || Double.isInfinite(amount)) {
            return createZeroResult(summary, refStack, amount, isInputRef);
        }

        double refRate = findReferenceRate(summary, refStack, isInputRef);
        if (refRate <= EPSILON || Double.isNaN(refRate) || Double.isInfinite(refRate)) {
            return createInfiniteResult(summary, refStack, amount, isInputRef);
        }

        double durationSeconds = amount / refRate;
        long durationTicks = Math.round(durationSeconds * TICKS_PER_SECOND);

        Map<CoreModelRecipe.Stack, Double> requiredInputs = scaleRates(
                summary.rawInputs(), durationSeconds, isInputRef ? refStack : null, amount
        );
        Map<CoreModelRecipe.Stack, Double> producedOutputs = scaleRates(
                summary.netOutputs(), durationSeconds, !isInputRef ? refStack : null, amount
        );
        Map<CoreModelRecipe.Stack, Double> voidedOutputs = scaleRates(
                summary.voidedOutputs(), durationSeconds, null, 0.0
        );

        double totalEnergyEU = durationSeconds * TICKS_PER_SECOND * summary.totalEUt();
        double totalEnergyFE = durationSeconds * TICKS_PER_SECOND * summary.totalFE();
        double totalEnergySU = durationSeconds * summary.totalSU();

        CoreModelTypes.Voltage highestTier = summary.highestVoltageTier() != null
                ? summary.highestVoltageTier()
                : CoreModelTypes.Voltage.ULV;

        return new Result(
                refStack,
                amount,
                isInputRef,
                durationSeconds,
                durationTicks,
                requiredInputs,
                producedOutputs,
                voidedOutputs,
                totalEnergyEU,
                totalEnergyFE,
                totalEnergySU,
                highestTier,
                summary.totalMachineCount()
        );
    }

    public static double findReferenceRate(CoreSolverSummary.Balance summary, CoreModelRecipe.Stack refStack, boolean isInputRef) {
        if (summary == null || refStack == null) {
            return 0.0;
        }
        Map<CoreModelRecipe.Stack, Double> pool = isInputRef ? summary.rawInputs() : summary.netOutputs();
        if (pool == null || pool.isEmpty()) {
            return 0.0;
        }

        Double exact = pool.get(refStack);
        if (exact != null) {
            return exact;
        }

        for (Map.Entry<CoreModelRecipe.Stack, Double> entry : pool.entrySet()) {
            CoreModelRecipe.Stack candidate = entry.getKey();
            if (candidate != null && matches(candidate, refStack)) {
                return entry.getValue();
            }
        }
        return 0.0;
    }

    private static boolean matches(CoreModelRecipe.Stack a, CoreModelRecipe.Stack b) {
        if (a == null || b == null) {
            return false;
        }
        return a.equals(b) || a.matchesOrAlternative(b) || b.matchesOrAlternative(a);
    }

    private static Map<CoreModelRecipe.Stack, Double> scaleRates(
            Map<CoreModelRecipe.Stack, Double> source,
            double durationSeconds,
            CoreModelRecipe.Stack exactRefStack,
            double exactAmount
    ) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<CoreModelRecipe.Stack, Double> result = new LinkedHashMap<>(source.size());
        boolean replacedExact = false;
        for (Map.Entry<CoreModelRecipe.Stack, Double> entry : source.entrySet()) {
            CoreModelRecipe.Stack stack = entry.getKey();
            if (stack == null) {
                continue;
            }
            if (!replacedExact && exactRefStack != null && matches(stack, exactRefStack)) {
                result.put(stack, exactAmount);
                replacedExact = true;
            } else {
                result.put(stack, entry.getValue() * durationSeconds);
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private static Result createZeroResult(
            CoreSolverSummary.Balance summary,
            CoreModelRecipe.Stack refStack,
            double amount,
            boolean isInputRef
    ) {
        CoreModelTypes.Voltage tier = (summary != null && summary.highestVoltageTier() != null)
                ? summary.highestVoltageTier()
                : CoreModelTypes.Voltage.ULV;
        int machineCount = summary != null ? summary.totalMachineCount() : 0;

        return new Result(
                refStack,
                amount,
                isInputRef,
                0.0,
                0L,
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                0.0,
                0.0,
                0.0,
                tier,
                machineCount
        );
    }

    private static Result createInfiniteResult(
            CoreSolverSummary.Balance summary,
            CoreModelRecipe.Stack refStack,
            double amount,
            boolean isInputRef
    ) {
        CoreModelTypes.Voltage tier = (summary != null && summary.highestVoltageTier() != null)
                ? summary.highestVoltageTier()
                : CoreModelTypes.Voltage.ULV;
        int machineCount = summary != null ? summary.totalMachineCount() : 0;

        return new Result(
                refStack,
                amount,
                isInputRef,
                Double.POSITIVE_INFINITY,
                Long.MAX_VALUE,
                Collections.emptyMap(),
                Collections.emptyMap(),
                Collections.emptyMap(),
                0.0,
                0.0,
                0.0,
                tier,
                machineCount
        );
    }

    /**
     * Immutable domain record representing the projected outcome of a finite batch process run.
     * Contains duration, raw material requirements, output yields, voided byproducts, and total energy deltas.
     */
    public record Result(
            CoreModelRecipe.Stack referenceIngredient,
            double referenceAmount,
            boolean isInputReference,
            double durationSeconds,
            long durationTicks,
            Map<CoreModelRecipe.Stack, Double> requiredInputs,
            Map<CoreModelRecipe.Stack, Double> producedOutputs,
            Map<CoreModelRecipe.Stack, Double> voidedOutputs,
            double totalEnergyEU,
            double totalEnergyFE,
            double totalEnergySU,
            CoreModelTypes.Voltage highestVoltageTier,
            int totalMachineCount
    ) {
        public static Result empty() {
            return new Result(
                    null,
                    0.0,
                    true,
                    0.0,
                    0L,
                    Collections.emptyMap(),
                    Collections.emptyMap(),
                    Collections.emptyMap(),
                    0.0,
                    0.0,
                    0.0,
                    CoreModelTypes.Voltage.ULV,
                    0
            );
        }

        public boolean isInfinite() {
            return Double.isInfinite(durationSeconds) || Double.isNaN(durationSeconds);
        }

        public boolean hasVoidedOutputs() {
            return voidedOutputs != null && !voidedOutputs.isEmpty();
        }
    }
}
