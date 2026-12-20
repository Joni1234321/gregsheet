package com.gtceu.calcboard.client
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.FluidUnit
import com.gtceu.calcboard.core.CoreModelTypes.RateUnit
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.Numbers.formatCompactNumber
/** Numbers, rates and amounts in the chosen time unit and fluid unit. */
object ClientGuiFormat {
    val BATCH_AMOUNT_PATTERN = Regex("^([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*([a-zA-Z]+)?$")
    val TRAILING_ZEROS = Regex("\\.?0+$")

    var activeTimeUnit: RateUnit
        get() = CoreStorage.getInstance().timeUnit
        set(unit) {
            CoreStorage.getInstance().timeUnit = unit
            ClientGui.Prefs.onTimeUnitChanged(unit)
        }

    var activeFluidUnitMode: FluidUnit
        get() = CoreStorage.getInstance().fluidUnitMode
        set(mode) {
            CoreStorage.getInstance().fluidUnitMode = mode
            ClientGui.Prefs.onFluidUnitModeChanged(mode)
        }

    fun formatRate(rate: Double, stack: CoreModelRecipe.Stack?): String {
        if (stack != null && stack.isStressUnit) { return formatCompactNumber(rate) + " SU" }
        if (activeTimeUnit.isRecipeBatchMode) { return formatRecipeBatchAmount(rate, stack) }
        return formatRate(rate, if (stack != null && stack.isFluid) Toggle.ON else Toggle.OFF)
    }

    fun formatRate(rate: Double, isFluid: Toggle): String {
        val timeUnit = activeTimeUnit
        if (timeUnit.isRecipeBatchMode) { return formatRecipeBatchAmount(rate, isFluid) }
        val scaled = rate * timeUnit.factor
        val suffix = timeUnit.suffix
        val fluidMode = activeFluidUnitMode
        if (scaled == 0.0) { return zeroAmount(isFluid) + suffix }
        if (isFluid == Toggle.OFF) { return formatScaled(scaled, "", suffix, Toggle.ON) }
        if (fluidMode == FluidUnit.ALWAYS_MB) { return formatScaled(scaled, " mB", suffix, Toggle.ON) }
        if (fluidMode == FluidUnit.ALWAYS_B) { return formatScaled(scaled / 1000.0, " B", suffix, Toggle.ON) }
        val abs = Math.abs(scaled)
        return when {
            abs >= 1000.0 -> formatCompactNumber(scaled / 1000.0) + " B" + suffix
            abs >= 10.0 -> fmt("%.0f mB%s", scaled, suffix)
            abs >= 1.0 -> formatWithTrimmedZeros(scaled, 1, " mB", suffix)
            abs >= 0.01 -> formatWithTrimmedZeros(scaled, 3, " mB", suffix)
            abs >= 0.0001 -> formatWithTrimmedZeros(scaled, 4, " mB", suffix)
            else -> formatCompactNumber(scaled) + " mB" + suffix
        }
    }

    /** Compact above 10k (and below 0.0001 when tinyCompact), otherwise fewer decimals the bigger the value. */
    fun formatScaled(value: Double, unit: String, suffix: String, tinyCompact: Toggle): String {
        val abs = Math.abs(value)
        if (abs >= 10_000.0 || (tinyCompact == Toggle.ON && !(abs >= 0.0001))) { return formatCompactNumber(value) + unit + suffix }
        return formatWithTrimmedZeros(value, selectBatchDecimals(abs), unit, suffix)
    }

    fun formatWithTrimmedZeros(value: Double, decimals: Int, unit: String, suffix: String) = fmt("%.${decimals}f", value).replace(TRAILING_ZEROS, "") + unit + suffix
    fun selectBatchDecimals(abs: Double) = if (abs >= 100.0) 1 else if (abs >= 1.0) 2 else if (abs >= 0.01) 3 else 4
    fun isWhole(value: Double) = Math.abs(value - Math.round(value)) < 0.0001

    /** "+made -used" in the chosen units, both in the same one. */
    fun formatFlow(made: Double, used: Double, stack: CoreModelRecipe.Stack): String {
        if (stack.isStressUnit || activeTimeUnit.isRecipeBatchMode) { return "+" + formatRecipeBatchAmount(made, stack) + " -" + formatRecipeBatchAmount(used, stack) }
        val timeUnit = activeTimeUnit
        val sa = made * timeUnit.factor
        val sb = used * timeUnit.factor
        if (!stack.isFluid) { return "+${formatCompactNumber(sa)} -${formatCompactNumber(sb)}${timeUnit.suffix}" }
        val fluidMode = activeFluidUnitMode
        if (fluidMode == FluidUnit.ALWAYS_B || (fluidMode != FluidUnit.ALWAYS_MB && (Math.abs(sa) >= 1000.0 || Math.abs(sb) >= 1000.0))) { return "+${formatCompactNumber(sa / 1000.0)} -${formatCompactNumber(sb / 1000.0)} B${timeUnit.suffix}" }
        return "+${formatCompactNumber(sa)} -${formatCompactNumber(sb)} mB${timeUnit.suffix}"
    }

    fun formatRecipeBatchAmount(rawAmount: Double, stack: CoreModelRecipe.Stack?): String {
        if (stack != null && stack.isStressUnit) { return formatCompactNumber(rawAmount) + " SU" }
        return formatRecipeBatchAmount(rawAmount, if (stack != null && stack.isFluid) Toggle.ON else Toggle.OFF)
    }

    fun zeroAmount(isFluid: Toggle) = if (isFluid == Toggle.ON) (if (activeFluidUnitMode == FluidUnit.ALWAYS_B) "0 B" else "0 mB") else "0"

    fun formatRecipeBatchAmount(rawAmount: Double, isFluid: Toggle): String {
        if (rawAmount == 0.0) { return zeroAmount(isFluid) }
        val abs = Math.abs(rawAmount)
        if (isFluid == Toggle.OFF) {
            if (abs >= 10_000.0) { return formatCompactNumber(rawAmount) }
            return if (isWhole(rawAmount)) fmt("%.0f", rawAmount) else formatWithTrimmedZeros(rawAmount, selectBatchDecimals(abs), "", "")
        }
        val fluidMode = activeFluidUnitMode
        if (fluidMode == FluidUnit.ALWAYS_MB) { return formatScaled(rawAmount, " mB", "", Toggle.OFF) }
        if (fluidMode == FluidUnit.ALWAYS_B) { return formatScaled(rawAmount / 1000.0, " B", "", Toggle.OFF) }
        if (abs >= 1000.0) { return if (isWhole(rawAmount / 1000.0)) fmt("%.0f B", rawAmount / 1000.0) else formatWithTrimmedZeros(rawAmount / 1000.0, 2, " B", "") }
        return if (isWhole(rawAmount)) fmt("%.0f mB", rawAmount) else formatWithTrimmedZeros(rawAmount, selectBatchDecimals(abs), " mB", "")
    }

    fun formatExactRate(rate: Double, stack: CoreModelRecipe.Stack?): String {
        if (stack != null && stack.isStressUnit) { return formatExactStress(rate) }
        return formatExactRate(rate, if (stack != null && stack.isFluid) Toggle.ON else Toggle.OFF)
    }

    fun formatExactStress(rate: Double) = if (isWhole(rate)) fmt("%,.0f SU", rate) else fmt("%,.2f SU", rate).replace(Regex("\\.?0+ SU"), " SU")

    /** Exact rate with thousand separators, e.g. "1,080,000.00 B/s" or "3,200,000/s". */
    fun formatExactRate(rate: Double, isFluid: Toggle): String {
        val timeUnit = activeTimeUnit
        if (timeUnit.isRecipeBatchMode) { return formatExactBatchAmount(rate, isFluid) }
        val scaled = rate * timeUnit.factor
        val suffix = timeUnit.suffix
        val fluidMode = activeFluidUnitMode
        if (isFluid == Toggle.OFF) { return fmt("%,.4f%s", scaled, suffix).replace(Regex("\\.?0+$suffix"), suffix) }
        val abs = Math.abs(scaled)
        if (fluidMode == FluidUnit.ALWAYS_B || (fluidMode != FluidUnit.ALWAYS_MB && abs >= 1000.0)) { return fmt("%,.4f B%s", scaled / 1000.0, suffix).replace(Regex("\\.?0+ B$suffix"), " B$suffix") }
        if (fluidMode != FluidUnit.ALWAYS_MB && abs < 1.0) { return fmt("%,.4f mB%s", scaled, suffix).replace(Regex("\\.?0+ mB$suffix"), " mB$suffix") }
        return fmt("%,.2f mB%s", scaled, suffix)
    }

    fun formatExactBatchAmount(rawAmount: Double, isFluid: Toggle): String {
        if (rawAmount == 0.0) { return zeroAmount(isFluid) }
        if (isFluid == Toggle.OFF) { return if (isWhole(rawAmount)) fmt("%,.0f", rawAmount) else formatWithTrimmedZeros(rawAmount, 4, "", "") }
        val fluidMode = activeFluidUnitMode
        if (fluidMode == FluidUnit.ALWAYS_MB) { return fmt(if (isWhole(rawAmount)) "%,.0f mB" else "%,.2f mB", rawAmount) }
        val bVal = rawAmount / 1000.0
        if (fluidMode == FluidUnit.ALWAYS_B) { return if (isWhole(bVal)) fmt("%,.0f B", bVal) else fmt("%,.4f B", bVal).replace(Regex("\\.?0+ B"), " B") }
        if (Math.abs(rawAmount) >= 1000.0) { return if (isWhole(bVal)) fmt("%,.0f B", bVal) else formatWithTrimmedZeros(bVal, 4, " B", "") }
        return if (isWhole(rawAmount)) fmt("%,.0f mB", rawAmount) else formatWithTrimmedZeros(rawAmount, 4, " mB", "")
    }

    /** Exact number with thousand separators, e.g. "18,186,905,076,480". */
    fun formatExactNumber(v: Double) = if (v == v.toLong().toDouble()) fmt("%,d", v.toLong()) else fmt("%,.4f", v).replace(TRAILING_ZEROS, "")

    /** Duration like "< 1s", "24.5s", "24m 52s", "1h 30m", "2d 14h" or "∞". */
    fun formatETA(seconds: Double) = when {
        seconds.isNaN() || seconds.isInfinite() || seconds <= 0.0 -> "∞"
        seconds < 1.0 -> "< 1s"
        seconds < 60.0 -> fmt("%.1fs", seconds).replace(Regex("\\.0s$"), "s")
        seconds < 3600.0 -> twoPart(seconds, 60.0, 1.0, 60, "m", "s")
        seconds < 86400.0 -> twoPart(seconds, 3600.0, 60.0, 60, "h", "m")
        else -> twoPart(seconds, 86400.0, 3600.0, 24, "d", "h")
    }

    fun twoPart(seconds: Double, big: Double, small: Double, perBig: Long, bigUnit: String, smallUnit: String): String {
        var a = (seconds / big).toLong()
        var b = Math.round((seconds % big) / small)
        if (b >= perBig) {
            a += 1
            b = 0
        }
        return if (b > 0) "$a$bigUnit $b$smallUnit" else "$a$bigUnit"
    }

    /** Batch goal amount for cards, e.g. "100x", "1k x", "10 B", "500 mB". */
    fun formatBatchAmount(amount: Double, isFluid: Toggle): String {
        if (amount <= 0.0) { return "0" }
        if (isFluid == Toggle.ON) { return if (usesBuckets(amount)) formatCompactNumber(amount / 1000.0) + " B" else formatCompactNumber(amount) + " mB" }
        if (amount < 1_000_000.0 && amount == amount.toLong().toDouble()) { return formatExactNumber(amount) + "x" }
        return formatCompactNumber(amount) + "x"
    }

    fun usesBuckets(amount: Double) = activeFluidUnitMode.let { it == FluidUnit.ALWAYS_B || (it != FluidUnit.ALWAYS_MB && amount >= 1000.0) }

    /**
     * Parses a typed batch amount with an optional unit ("100.1B", "500mB", "10k", "2st", "64x").
     * Returns mB for fluids and a count for items. "MB" means megabuckets, any other case of "mb" means mB,
     * and "m" means mB for fluids but million for items.
     */
    fun parseBatchAmount(input: String?, isFluid: Toggle): Double {
        val match = BATCH_AMOUNT_PATTERN.matchEntire(input?.trim()?.replace(",", "") ?: return 0.0) ?: return 0.0
        val value = match.groupValues[1].toDouble()
        val unit = match.groups[2]?.value ?: return value
        if (unit == "MB") { return value * 1_000_000_000.0 }
        if (unit == "m") { return if (isFluid == Toggle.ON) value else value * 1_000_000.0 }
        return value * when (unit.lowercase()) {
            "st", "stack", "stacks", "stk" -> 64.0
            "megabucket", "megabuckets", "g" -> 1_000_000_000.0
            "b", "bucket", "buckets" -> if (isFluid == Toggle.ON) 1000.0 else 1.0
            "kb", "m" -> 1_000_000.0
            "gb", "gigabucket", "gigabuckets", "t" -> 1_000_000_000_000.0
            "k" -> 1_000.0
            else -> 1.0
        }
    }

    /** An amount as editable text for input fields. */
    fun formatEditAmount(amount: Double, isFluid: Toggle): String {
        if (amount <= 0.0) { return if (isFluid == Toggle.ON) (if (activeFluidUnitMode == FluidUnit.ALWAYS_MB) "10000mB" else "10B") else "100" }
        if (isFluid == Toggle.OFF) { return formatCleanNumber(amount) }
        return if (usesBuckets(amount)) formatCleanNumber(amount / 1000.0) + "B" else formatCleanNumber(amount) + "mB"
    }

    fun formatCleanNumber(v: Double) = if (v == v.toLong().toDouble()) v.toLong().toString() else fmt("%.4f", v).replace(TRAILING_ZEROS, "")
}
