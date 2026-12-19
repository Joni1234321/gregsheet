package com.gtceu.calcboard.config;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class CalcBoardClientConfigTest {

    @Test
    public void testConfigSpecInitialization() {
        Assertions.assertNotNull(CalcBoardClientConfig.SPEC);
        Assertions.assertNotNull(CalcBoardClientConfig.SHOW_WELCOME_CHAT_MESSAGE);
        Assertions.assertTrue(CalcBoardClientConfig.SHOW_WELCOME_CHAT_MESSAGE.getDefault());

        Assertions.assertNotNull(CalcBoardClientConfig.ENABLE_LOCAL_WEB_SERVER);
        Assertions.assertFalse(CalcBoardClientConfig.ENABLE_LOCAL_WEB_SERVER.getDefault());

        Assertions.assertNotNull(CalcBoardClientConfig.LOCAL_WEB_SERVER_PORT);
        Assertions.assertEquals(8080, CalcBoardClientConfig.LOCAL_WEB_SERVER_PORT.getDefault());
    }
}
