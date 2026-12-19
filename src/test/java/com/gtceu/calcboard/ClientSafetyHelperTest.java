package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

public class ClientSafetyHelperTest {

    @Test
    @DisplayName("RFC-058: CalcBoardClient.Safety methods safely execute in headless environment without NPE")
    public void testHeadlessSafety() {
        Assertions.assertDoesNotThrow(() -> {
            boolean shift = CalcBoardClient.Safety.isShiftDown();
            Assertions.assertFalse(shift);

            boolean ctrl = CalcBoardClient.Safety.isControlDown();
            Assertions.assertFalse(ctrl);

            long window = CalcBoardClient.Safety.getWindowHandleSafely();
            Assertions.assertEquals(0L, window);

            CalcBoardClient.Safety.playSoundSafely(null);
        });
    }
}
