package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class CalcBoardClientConfigTest {

    @Test
    public void testConfigSpecInitialization() {
        Assertions.assertNotNull(CalcBoard.Config.SPEC);
        Assertions.assertNotNull(CalcBoard.Config.SHOW_WELCOME_CHAT_MESSAGE);
        Assertions.assertTrue(CalcBoard.Config.SHOW_WELCOME_CHAT_MESSAGE.getDefault());

        Assertions.assertNotNull(CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER);
        Assertions.assertFalse(CalcBoard.Config.ENABLE_LOCAL_WEB_SERVER.getDefault());

        Assertions.assertNotNull(CalcBoard.Config.LOCAL_WEB_SERVER_PORT);
        Assertions.assertEquals(8080, CalcBoard.Config.LOCAL_WEB_SERVER_PORT.getDefault());
    }
}
