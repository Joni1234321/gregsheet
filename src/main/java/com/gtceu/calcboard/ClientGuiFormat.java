package com.gtceu.calcboard;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.gtceu.calcboard.CoreModelTypes.FluidUnit;
import com.gtceu.calcboard.CoreModelTypes.RateUnit;

/**
 * Formats numbers, rates and amounts with SI prefixes, the active time unit (/t, /s, /min, /h, /d or per recipe)
 * and the fluid unit mode (Auto, Always mB, Always B).
 */
public final class ClientGuiFormat {

    private static final Pattern BATCH_AMOUNT_PATTERN =
            Pattern.compile("^([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*([a-zA-Z]+)?$");

    // Fallbacks for when the settings storage cannot load (e.g. in tests).
    private static RateUnit activeTimeUnit = RateUnit.PER_SECOND;
    private static FluidUnit activeFluidUnitMode = FluidUnit.AUTO;

    private ClientGuiFormat() {}

    public static RateUnit getActiveTimeUnit() {
        try {
            return CoreStorage.getInstance().getTimeUnit();
        } catch (Throwable t) {
            return activeTimeUnit;
        }
    }

    public static void setActiveTimeUnit(RateUnit unit) {
        if (unit == null) return;
        activeTimeUnit = unit;
        try {
            CoreStorage.getInstance().setTimeUnit(unit);
        } catch (Throwable ignored) {}
        try {
            ClientPrefs.getInstance().onTimeUnitChanged(unit);
        } catch (Throwable ignored) {}
    }

    public static FluidUnit getActiveFluidUnitMode() {
        try {
            return CoreStorage.getInstance().getFluidUnitMode();
        } catch (Throwable t) {
            return activeFluidUnitMode;
        }
    }

    public static void setActiveFluidUnitMode(FluidUnit mode) {
        if (mode == null) return;
        activeFluidUnitMode = mode;
        try {
            CoreStorage.getInstance().setFluidUnitMode(mode);
        } catch (Throwable ignored) {}
        try {
            ClientPrefs.getInstance().onFluidUnitModeChanged(mode);
        } catch (Throwable ignored) {}
    }

    public static String formatCompactNumber(double val) {
        return CoreUtil.Numbers.formatCompactNumber(val);
    }

    public static String formatRate(double rate, CoreModelRecipe.Stack stack) {
        if (stack != null && stack.isStressUnit()) {
            return formatCompactNumber(rate) + " SU";
        }
        if (getActiveTimeUnit().isRecipeBatchMode()) {
            return formatRecipeBatchAmount(rate, stack);
        }
        return formatRate(rate, stack != null && stack.isFluid());
    }

    public static String formatRate(double rate, boolean isFluid) {
        RateUnit timeUnit = getActiveTimeUnit();
        if (timeUnit.isRecipeBatchMode()) {
            return formatRecipeBatchAmount(rate, isFluid);
        }
        double scaled = rate * timeUnit.getFactor();
        String suffix = timeUnit.getSuffix();
        FluidUnit fluidMode = getActiveFluidUnitMode();
        if (scaled == 0.0) {
            return (isFluid ? (fluidMode == FluidUnit.ALWAYS_B ? "0 B" : "0 mB") : "0") + suffix;
        }
        if (!isFluid) return formatScaled(scaled, "", suffix, true);
        if (fluidMode == FluidUnit.ALWAYS_MB) return formatScaled(scaled, " mB", suffix, true);
        if (fluidMode == FluidUnit.ALWAYS_B) return formatScaled(scaled / 1000.0, " B", suffix, true);
        double abs = Math.abs(scaled);
        if (abs >= 1000.0) {
            return formatCompactNumber(scaled / 1000.0) + " B" + suffix;
        } else if (abs >= 10.0) {
            return String.format(Locale.ROOT, "%.0f mB%s", scaled, suffix);
        } else if (abs >= 1.0) {
            return formatWithTrimmedZeros(scaled, 1, " mB", suffix);
        } else if (abs >= 0.01) {
            return formatWithTrimmedZeros(scaled, 3, " mB", suffix);
        } else if (abs >= 0.0001) {
            return formatWithTrimmedZeros(scaled, 4, " mB", suffix);
        }
        return formatCompactNumber(scaled) + " mB" + suffix;
    }

    /** Compact above 10k (and below 0.0001 when tinyCompact), otherwise fewer decimals the bigger the value. */
    private static String formatScaled(double value, String unit, String suffix, boolean tinyCompact) {
        double abs = Math.abs(value);
        if (abs >= 10_000.0 || (tinyCompact && !(abs >= 0.0001))) {
            return formatCompactNumber(value) + unit + suffix;
        }
        return formatWithTrimmedZeros(value, selectBatchDecimals(abs), unit, suffix);
    }

    private static String formatWithTrimmedZeros(double value, int decimals, String unit, String suffix) {
        return String.format(Locale.ROOT, "%." + decimals + "f", value).replaceAll("\\.?0+$", "") + unit + suffix;
    }

    private static int selectBatchDecimals(double abs) {
        if (abs >= 100.0) return 1;
        if (abs >= 1.0) return 2;
        if (abs >= 0.01) return 3;
        return 4;
    }

    private static boolean isWhole(double value) {
        return Math.abs(value - Math.round(value)) < 0.0001;
    }

    /** {supplied, required, unit} scaled to the time unit, both in the same fluid unit. */
    private static String[] scaledPair(double a, double b, boolean isFluid) {
        RateUnit timeUnit = getActiveTimeUnit();
        FluidUnit fluidMode = getActiveFluidUnitMode();
        double sa = a * timeUnit.getFactor();
        double sb = b * timeUnit.getFactor();
        String suffix = timeUnit.getSuffix();
        if (!isFluid) {
            return new String[] {formatCompactNumber(sa), formatCompactNumber(sb), suffix};
        }
        boolean buckets = fluidMode == FluidUnit.ALWAYS_B
                || (fluidMode != FluidUnit.ALWAYS_MB && (Math.abs(sa) >= 1000.0 || Math.abs(sb) >= 1000.0));
        return buckets
                ? new String[] {formatCompactNumber(sa / 1000.0), formatCompactNumber(sb / 1000.0), " B" + suffix}
                : new String[] {formatCompactNumber(sa), formatCompactNumber(sb), " mB" + suffix};
    }

    private static String connectedInputText(String sup, String req, String unit, boolean isDeficit, boolean isBuffered, boolean isThrottled, boolean isSteadyRecirculating) {
        if (isSteadyRecirculating) {
            return "§b+" + sup + " §7-" + req + unit + " §b🔄";
        } else if (isDeficit) {
            return isBuffered
                    ? "§6+" + sup + " §7-" + req + unit + " §e⏳"
                    : "§6+" + sup + " §c-" + req + unit + " §c⚠";
        } else if (isThrottled) {
            return "§b+" + sup + " §7-" + req + unit + " §3↓";
        }
        return "§b+" + sup + " §7-" + req + unit + " §b+";
    }

    public static String formatConnectedInput(double supplied, double required, CoreModelRecipe.Stack stack, boolean isDeficit, boolean isBuffered, boolean isThrottled, boolean isSteadyRecirculating) {
        if (stack != null && stack.isStressUnit()) {
            return connectedInputText(formatCompactNumber(supplied), formatCompactNumber(required), " SU", isDeficit, isBuffered, isThrottled, isSteadyRecirculating);
        }
        return formatConnectedInput(supplied, required, stack != null && stack.isFluid(), isDeficit, isBuffered, isThrottled, isSteadyRecirculating);
    }

    public static String formatConnectedInput(double supplied, double required, boolean isFluid, boolean isDeficit, boolean isBuffered, boolean isThrottled, boolean isSteadyRecirculating) {
        String[] s = scaledPair(supplied, required, isFluid);
        return connectedInputText(s[0], s[1], s[2], isDeficit, isBuffered, isThrottled, isSteadyRecirculating);
    }

    public static String formatConnectedOutput(double produced, double demanded, CoreModelRecipe.Stack stack, boolean isDeficit) {
        if (stack != null && stack.isStressUnit()) {
            String prodStr = formatCompactNumber(produced);
            String demStr = formatCompactNumber(demanded);
            return isDeficit
                    ? "§a+" + prodStr + " §c-" + demStr + " SU §c⚠"
                    : "§a+" + prodStr + " §b-" + demStr + " SU §a+";
        }
        return formatConnectedOutput(produced, demanded, stack != null && stack.isFluid(), isDeficit);
    }

    public static String formatConnectedOutput(double produced, double demanded, boolean isFluid, boolean isDeficit) {
        String[] s = scaledPair(produced, demanded, isFluid);
        return isDeficit
                ? "§a+" + s[0] + " §c-" + s[1] + s[2] + " §c⚠"
                : "§a+" + s[0] + " §7-" + s[1] + s[2] + " §b+";
    }

    public static String formatRecipeBatchAmount(double rawAmount, CoreModelRecipe.Stack stack) {
        if (stack != null && stack.isStressUnit()) {
            return formatCompactNumber(rawAmount) + " SU";
        }
        return formatRecipeBatchAmount(rawAmount, stack != null && stack.isFluid());
    }

    private static String zeroAmount(boolean isFluid) {
        return isFluid ? (getActiveFluidUnitMode() == FluidUnit.ALWAYS_B ? "0 B" : "0 mB") : "0";
    }

    public static String formatRecipeBatchAmount(double rawAmount, boolean isFluid) {
        if (rawAmount == 0.0) return zeroAmount(isFluid);
        double abs = Math.abs(rawAmount);
        if (!isFluid) {
            if (abs >= 10_000.0) return formatCompactNumber(rawAmount);
            if (isWhole(rawAmount)) return String.format(Locale.ROOT, "%.0f", rawAmount);
            return formatWithTrimmedZeros(rawAmount, selectBatchDecimals(abs), "", "");
        }
        FluidUnit fluidMode = getActiveFluidUnitMode();
        if (fluidMode == FluidUnit.ALWAYS_MB) return formatScaled(rawAmount, " mB", "", false);
        if (fluidMode == FluidUnit.ALWAYS_B) return formatScaled(rawAmount / 1000.0, " B", "", false);
        if (abs >= 1000.0) {
            double bVal = rawAmount / 1000.0;
            return isWhole(bVal) ? String.format(Locale.ROOT, "%.0f B", bVal) : formatWithTrimmedZeros(bVal, 2, " B", "");
        }
        if (isWhole(rawAmount)) return String.format(Locale.ROOT, "%.0f mB", rawAmount);
        return formatWithTrimmedZeros(rawAmount, selectBatchDecimals(abs), " mB", "");
    }

    public static String formatBatchConnectedInput(double suppliedBatch, double reqBatch, CoreModelRecipe.Stack stack, boolean isDeficit, boolean isSteadyRecirculating) {
        String supStr = formatRecipeBatchAmount(suppliedBatch, stack);
        String reqStr = formatRecipeBatchAmount(reqBatch, stack);
        if (isSteadyRecirculating) {
            return "§b+" + supStr + " §7-" + reqStr + " §b🔄";
        } else if (isDeficit) {
            return "§6+" + supStr + " §c-" + reqStr + " §c⚠";
        }
        return "§b+" + supStr + " §7-" + reqStr + " §b+";
    }

    public static String formatBatchConnectedOutput(double prodBatch, double demBatch, CoreModelRecipe.Stack stack, boolean isDeficit) {
        String prodStr = formatRecipeBatchAmount(prodBatch, stack);
        String demStr = formatRecipeBatchAmount(demBatch, stack);
        return isDeficit
                ? "§a+" + prodStr + " §c-" + demStr + " §c⚠"
                : "§a+" + prodStr + " §b-" + demStr + " §a+";
    }

    public static String formatConnectedFraction(double connected, double required, boolean isFluid, String symbol) {
        boolean isDeficit = "⚠".equals(symbol) || connected < required - 0.0001;
        return formatConnectedInput(connected, required, isFluid, isDeficit, false, false, false);
    }

    public static String formatEUt(double eut) {
        return CoreUtil.Numbers.formatEUt(eut);
    }

    public static String formatExactRate(double rate, CoreModelRecipe.Stack stack) {
        if (stack != null && stack.isStressUnit()) {
            return formatExactStress(rate);
        }
        return formatExactRate(rate, stack != null && stack.isFluid());
    }

    public static String formatExactStress(double rate) {
        if (isWhole(rate)) {
            return String.format(Locale.ROOT, "%,.0f SU", rate);
        }
        return String.format(Locale.ROOT, "%,.2f SU", rate).replaceAll("\\.?0+ SU", " SU");
    }

    /** Exact rate with thousand separators, e.g. "1,080,000.00 B/s" or "3,200,000/s". */
    public static String formatExactRate(double rate, boolean isFluid) {
        RateUnit timeUnit = getActiveTimeUnit();
        if (timeUnit.isRecipeBatchMode()) {
            return formatExactBatchAmount(rate, isFluid);
        }
        double scaled = rate * timeUnit.getFactor();
        String suffix = timeUnit.getSuffix();
        FluidUnit fluidMode = getActiveFluidUnitMode();
        if (!isFluid) {
            return String.format(Locale.ROOT, "%,.4f%s", scaled, suffix).replaceAll("\\.?0+" + suffix, suffix);
        }
        double abs = Math.abs(scaled);
        if (fluidMode == FluidUnit.ALWAYS_B || (fluidMode != FluidUnit.ALWAYS_MB && abs >= 1000.0)) {
            return String.format(Locale.ROOT, "%,.4f B%s", scaled / 1000.0, suffix).replaceAll("\\.?0+ B" + suffix, " B" + suffix);
        }
        if (fluidMode != FluidUnit.ALWAYS_MB && abs < 1.0) {
            return String.format(Locale.ROOT, "%,.4f mB%s", scaled, suffix).replaceAll("\\.?0+ mB" + suffix, " mB" + suffix);
        }
        return String.format(Locale.ROOT, "%,.2f mB%s", scaled, suffix);
    }

    public static String formatExactBatchAmount(double rawAmount, boolean isFluid) {
        if (rawAmount == 0.0) return zeroAmount(isFluid);
        if (!isFluid) {
            return isWhole(rawAmount) ? String.format(Locale.ROOT, "%,.0f", rawAmount) : formatWithTrimmedZeros(rawAmount, 4, "", "");
        }
        FluidUnit fluidMode = getActiveFluidUnitMode();
        if (fluidMode == FluidUnit.ALWAYS_MB) {
            return String.format(Locale.ROOT, isWhole(rawAmount) ? "%,.0f mB" : "%,.2f mB", rawAmount);
        }
        double bVal = rawAmount / 1000.0;
        if (fluidMode == FluidUnit.ALWAYS_B) {
            if (isWhole(bVal)) return String.format(Locale.ROOT, "%,.0f B", bVal);
            return String.format(Locale.ROOT, "%,.4f B", bVal).replaceAll("\\.?0+ B", " B");
        }
        if (Math.abs(rawAmount) >= 1000.0) {
            return isWhole(bVal) ? String.format(Locale.ROOT, "%,.0f B", bVal) : formatWithTrimmedZeros(bVal, 4, " B", "");
        }
        return isWhole(rawAmount) ? String.format(Locale.ROOT, "%,.0f mB", rawAmount) : formatWithTrimmedZeros(rawAmount, 4, " mB", "");
    }

    /** Exact number with thousand separators, e.g. "18,186,905,076,480". */
    public static String formatExactNumber(double val) {
        if (val == (long) val) {
            return String.format(Locale.ROOT, "%,d", (long) val);
        }
        return String.format(Locale.ROOT, "%,.4f", val).replaceAll("\\.?0+$", "");
    }

    /** Duration like "< 1s", "24.5s", "24m 52s", "1h 30m", "2d 14h" or "∞". */
    public static String formatETA(double seconds) {
        if (Double.isNaN(seconds) || Double.isInfinite(seconds) || seconds <= 0.0) {
            return "∞";
        }
        if (seconds < 1.0) {
            return "< 1s";
        }
        if (seconds < 60.0) {
            return String.format(Locale.ROOT, "%.1fs", seconds).replaceAll("\\.0s$", "s");
        }
        if (seconds < 3600.0) {
            return twoPart(seconds, 60.0, 1.0, 60, "m", "s");
        }
        if (seconds < 86400.0) {
            return twoPart(seconds, 3600.0, 60.0, 60, "h", "m");
        }
        return twoPart(seconds, 86400.0, 3600.0, 24, "d", "h");
    }

    private static String twoPart(double seconds, double big, double small, long perBig, String bigUnit, String smallUnit) {
        long a = (long) (seconds / big);
        long b = Math.round((seconds % big) / small);
        if (b >= perBig) {
            a += 1;
            b = 0;
        }
        return b > 0 ? a + bigUnit + " " + b + smallUnit : a + bigUnit;
    }

    /** Batch goal amount for cards, e.g. "100x", "1k x", "10 B", "500 mB". */
    public static String formatBatchAmount(double amount, boolean isFluid) {
        if (amount <= 0.0) return "0";
        if (isFluid) {
            return usesBuckets(amount)
                    ? formatCompactNumber(amount / 1000.0) + " B"
                    : formatCompactNumber(amount) + " mB";
        }
        if (amount < 1_000_000.0 && amount == (long) amount) {
            return formatExactNumber(amount) + "x";
        }
        return formatCompactNumber(amount) + "x";
    }

    private static boolean usesBuckets(double amount) {
        FluidUnit fluidMode = getActiveFluidUnitMode();
        return fluidMode == FluidUnit.ALWAYS_B || (fluidMode != FluidUnit.ALWAYS_MB && amount >= 1000.0);
    }

    /**
     * Parses a typed batch amount with an optional unit ("100.1B", "500mB", "10k", "2st", "64x").
     * Returns mB for fluids and a count for items. "MB" means megabuckets, any other case of "mb" means mB,
     * and "m" means mB for fluids but million for items.
     */
    public static double parseBatchAmount(String input, boolean isFluid) {
        if (input == null) return 0.0;
        Matcher matcher = BATCH_AMOUNT_PATTERN.matcher(input.trim().replace(",", ""));
        if (!matcher.matches()) return 0.0;
        double value = Double.parseDouble(matcher.group(1));
        String unit = matcher.group(2);
        if (unit == null) return value;
        if (unit.equals("MB")) return value * 1_000_000_000.0;
        if (unit.equals("m")) return isFluid ? value : value * 1_000_000.0;
        return value * switch (unit.toLowerCase(Locale.ROOT)) {
            case "st", "stack", "stacks", "stk" -> 64.0;
            case "megabucket", "megabuckets", "g" -> 1_000_000_000.0;
            case "b", "bucket", "buckets" -> isFluid ? 1000.0 : 1.0;
            case "kb", "m" -> 1_000_000.0;
            case "gb", "gigabucket", "gigabuckets", "t" -> 1_000_000_000_000.0;
            case "k" -> 1_000.0;
            default -> 1.0;
        };
    }

    /** An amount as editable text for input fields. */
    public static String formatEditAmount(double amount, boolean isFluid) {
        if (amount <= 0.0) {
            if (isFluid) {
                return getActiveFluidUnitMode() == FluidUnit.ALWAYS_MB ? "10000mB" : "10B";
            }
            return "100";
        }
        if (!isFluid) return formatCleanNumber(amount);
        return usesBuckets(amount) ? formatCleanNumber(amount / 1000.0) + "B" : formatCleanNumber(amount) + "mB";
    }

    public static String formatCleanNumber(double val) {
        if (val == (long) val) {
            return String.valueOf((long) val);
        }
        return String.format(Locale.ROOT, "%.4f", val).replaceAll("\\.?0+$", "");
    }
}
