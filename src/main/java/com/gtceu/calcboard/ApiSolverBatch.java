package com.gtceu.calcboard;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure headless calculation engine for computing finite batch run projections.
 * Given a steady-state balance summary and a reference ingredient target amount,
 * projects the total time required, raw material requirements, output yields, and energy deltas.
 */
public final class ApiSolverBatch {

    private static final double EPSILON = 1e-9;
    private static final double TICKS_PER_SECOND = 20.0;

    private ApiSolverBatch() {}

    public static Result calculate(
            ApiSolverSummary.Balance summary,
            ApiModelRecipe.Stack refStack,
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

        Map<ApiModelRecipe.Stack, Double> requiredInputs = scaleRates(
                summary.rawInputs(), durationSeconds, isInputRef ? refStack : null, amount
        );
        Map<ApiModelRecipe.Stack, Double> producedOutputs = scaleRates(
                summary.netOutputs(), durationSeconds, !isInputRef ? refStack : null, amount
        );
        Map<ApiModelRecipe.Stack, Double> voidedOutputs = scaleRates(
                summary.voidedOutputs(), durationSeconds, null, 0.0
        );

        double totalEnergyEU = durationSeconds * TICKS_PER_SECOND * summary.totalEUt();
        double totalEnergyFE = durationSeconds * TICKS_PER_SECOND * summary.totalFE();
        double totalEnergySU = durationSeconds * summary.totalSU();

        ApiModelTypes.Voltage highestTier = summary.highestVoltageTier() != null
                ? summary.highestVoltageTier()
                : ApiModelTypes.Voltage.ULV;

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

    public static double findReferenceRate(ApiSolverSummary.Balance summary, ApiModelRecipe.Stack refStack, boolean isInputRef) {
        if (summary == null || refStack == null) {
            return 0.0;
        }
        Map<ApiModelRecipe.Stack, Double> pool = isInputRef ? summary.rawInputs() : summary.netOutputs();
        if (pool == null || pool.isEmpty()) {
            return 0.0;
        }

        Double exact = pool.get(refStack);
        if (exact != null) {
            return exact;
        }

        for (Map.Entry<ApiModelRecipe.Stack, Double> entry : pool.entrySet()) {
            ApiModelRecipe.Stack candidate = entry.getKey();
            if (candidate != null && matches(candidate, refStack)) {
                return entry.getValue();
            }
        }
        return 0.0;
    }

    private static boolean matches(ApiModelRecipe.Stack a, ApiModelRecipe.Stack b) {
        if (a == null || b == null) {
            return false;
        }
        return a.equals(b) || a.matchesOrAlternative(b) || b.matchesOrAlternative(a);
    }

    private static Map<ApiModelRecipe.Stack, Double> scaleRates(
            Map<ApiModelRecipe.Stack, Double> source,
            double durationSeconds,
            ApiModelRecipe.Stack exactRefStack,
            double exactAmount
    ) {
        if (source == null || source.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<ApiModelRecipe.Stack, Double> result = new LinkedHashMap<>(source.size());
        boolean replacedExact = false;
        for (Map.Entry<ApiModelRecipe.Stack, Double> entry : source.entrySet()) {
            ApiModelRecipe.Stack stack = entry.getKey();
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
            ApiSolverSummary.Balance summary,
            ApiModelRecipe.Stack refStack,
            double amount,
            boolean isInputRef
    ) {
        ApiModelTypes.Voltage tier = (summary != null && summary.highestVoltageTier() != null)
                ? summary.highestVoltageTier()
                : ApiModelTypes.Voltage.ULV;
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
            ApiSolverSummary.Balance summary,
            ApiModelRecipe.Stack refStack,
            double amount,
            boolean isInputRef
    ) {
        ApiModelTypes.Voltage tier = (summary != null && summary.highestVoltageTier() != null)
                ? summary.highestVoltageTier()
                : ApiModelTypes.Voltage.ULV;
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
            ApiModelRecipe.Stack referenceIngredient,
            double referenceAmount,
            boolean isInputReference,
            double durationSeconds,
            long durationTicks,
            Map<ApiModelRecipe.Stack, Double> requiredInputs,
            Map<ApiModelRecipe.Stack, Double> producedOutputs,
            Map<ApiModelRecipe.Stack, Double> voidedOutputs,
            double totalEnergyEU,
            double totalEnergyFE,
            double totalEnergySU,
            ApiModelTypes.Voltage highestVoltageTier,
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
                    ApiModelTypes.Voltage.ULV,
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
