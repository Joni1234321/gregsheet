package com.gtceu.calcboard;

import org.junit.jupiter.api.Test;

import java.util.OptionalDouble;

import static org.junit.jupiter.api.Assertions.*;

public class TargetRateParserTest {

    @Test
    public void testStandardDecimalRates() {
        OptionalDouble res1 = ClientGui.RateParser.parseRate("1.0/s", false, ApiModelTypes.RateUnit.PER_SECOND);
        assertTrue(res1.isPresent());
        assertEquals(1.0, res1.getAsDouble(), 0.0001);

        OptionalDouble res2 = ClientGui.RateParser.parseRate("0.0833/s", false, ApiModelTypes.RateUnit.PER_SECOND);
        assertTrue(res2.isPresent());
        assertEquals(0.0833, res2.getAsDouble(), 0.0001);

        OptionalDouble res3 = ClientGui.RateParser.parseRate("60/min", false, ApiModelTypes.RateUnit.PER_SECOND);
        assertTrue(res3.isPresent());
        assertEquals(1.0, res3.getAsDouble(), 0.0001);
    }

    @Test
    public void testReciprocalFractionRates() {
        OptionalDouble res1 = ClientGui.RateParser.parseRate("1/12s", false, ApiModelTypes.RateUnit.PER_SECOND);
        assertTrue(res1.isPresent());
        assertEquals(1.0 / 12.0, res1.getAsDouble(), 0.0001);

        OptionalDouble res2 = ClientGui.RateParser.parseRate("1/60s", false, ApiModelTypes.RateUnit.PER_SECOND);
        assertTrue(res2.isPresent());
        assertEquals(1.0 / 60.0, res2.getAsDouble(), 0.0001);

        OptionalDouble res3 = ClientGui.RateParser.parseRate("2/5s", false, ApiModelTypes.RateUnit.PER_SECOND);
        assertTrue(res3.isPresent());
        assertEquals(2.0 / 5.0, res3.getAsDouble(), 0.0001);

        OptionalDouble res4 = ClientGui.RateParser.parseRate("1/2min", false, ApiModelTypes.RateUnit.PER_SECOND);
        assertTrue(res4.isPresent());
        assertEquals(1.0 / 120.0, res4.getAsDouble(), 0.0001);
    }

    @Test
    public void testFluidUnitRates() {
        OptionalDouble res1 = ClientGui.RateParser.parseRate("1000mB/s", true, ApiModelTypes.RateUnit.PER_SECOND);
        assertTrue(res1.isPresent());
        assertEquals(1000.0, res1.getAsDouble(), 0.0001);

        OptionalDouble res2 = ClientGui.RateParser.parseRate("1B/s", true, ApiModelTypes.RateUnit.PER_SECOND);
        assertTrue(res2.isPresent());
        assertEquals(1000.0, res2.getAsDouble(), 0.0001);

        OptionalDouble res3 = ClientGui.RateParser.parseRate("60B/min", true, ApiModelTypes.RateUnit.PER_SECOND);
        assertTrue(res3.isPresent());
        assertEquals(1000.0, res3.getAsDouble(), 0.0001);
    }

    @Test
    public void testInvalidRates() {
        assertFalse(ClientGui.RateParser.parseRate("", false, ApiModelTypes.RateUnit.PER_SECOND).isPresent());
        assertFalse(ClientGui.RateParser.parseRate("   ", false, ApiModelTypes.RateUnit.PER_SECOND).isPresent());
        assertFalse(ClientGui.RateParser.parseRate("abc", false, ApiModelTypes.RateUnit.PER_SECOND).isPresent());
        assertFalse(ClientGui.RateParser.parseRate("-5/s", false, ApiModelTypes.RateUnit.PER_SECOND).isPresent());
        assertFalse(ClientGui.RateParser.parseRate("0/s", false, ApiModelTypes.RateUnit.PER_SECOND).isPresent());
        assertFalse(ClientGui.RateParser.parseRate("1/0s", false, ApiModelTypes.RateUnit.PER_SECOND).isPresent());
    }
}
