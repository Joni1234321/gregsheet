package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class ClientPreferenceManagerTest {

    @BeforeEach
    public void setup() {
        ClientPrefs.getInstance().resetForTesting();
        com.gtceu.calcboard.ApiStorage.getInstance().resetToDefault();
        com.gtceu.calcboard.ClientGuiFormat.setActiveTimeUnit(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_SECOND);
        com.gtceu.calcboard.ClientGuiFormat.setActiveFluidUnitMode(com.gtceu.calcboard.ApiModelTypes.FluidUnit.AUTO);
    }

    @org.junit.jupiter.api.AfterEach
    public void tearDown() {
        ClientPrefs.getInstance().resetForTesting();
        com.gtceu.calcboard.ApiStorage.getInstance().resetToDefault();
        com.gtceu.calcboard.ClientGuiFormat.setActiveTimeUnit(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_SECOND);
        com.gtceu.calcboard.ClientGuiFormat.setActiveFluidUnitMode(com.gtceu.calcboard.ApiModelTypes.FluidUnit.AUTO);
    }

    @Test
    public void testDefaultWelcomeMessageState() {
        ClientPrefs mgr = ClientPrefs.getInstance();
        Assertions.assertFalse(mgr.isWelcomeMessageSeen());
    }

    @Test
    public void testMarkWelcomeMessageSeen() {
        ClientPrefs mgr = ClientPrefs.getInstance();
        Assertions.assertFalse(mgr.isWelcomeMessageSeen());

        mgr.markWelcomeMessageSeen();
        Assertions.assertTrue(mgr.isWelcomeMessageSeen());
    }

    @Test
    public void testSetWelcomeMessageSeenExplicit() {
        ClientPrefs mgr = ClientPrefs.getInstance();
        mgr.setWelcomeMessageSeen(true);
        Assertions.assertTrue(mgr.isWelcomeMessageSeen());

        mgr.setWelcomeMessageSeen(false);
        Assertions.assertFalse(mgr.isWelcomeMessageSeen());
    }

    @Test
    public void testDefaultUnitPreferences() {
        ClientPrefs mgr = ClientPrefs.getInstance();
        Assertions.assertTrue(mgr.isPreserveUnitPreferences());
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_SECOND, mgr.getPreferredTimeUnit());
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.FluidUnit.AUTO, mgr.getPreferredFluidUnitMode());
    }

    @Test
    public void testSetPreserveUnitPreferences() {
        ClientPrefs mgr = ClientPrefs.getInstance();
        mgr.setPreserveUnitPreferences(false);
        Assertions.assertFalse(mgr.isPreserveUnitPreferences());

        mgr.setPreserveUnitPreferences(true);
        Assertions.assertTrue(mgr.isPreserveUnitPreferences());
    }

    @Test
    public void testUnitChangeListeners() {
        ClientPrefs mgr = ClientPrefs.getInstance();
        mgr.setPreserveUnitPreferences(true);

        mgr.onTimeUnitChanged(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_MINUTE);
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_MINUTE, mgr.getPreferredTimeUnit());

        mgr.onFluidUnitModeChanged(com.gtceu.calcboard.ApiModelTypes.FluidUnit.ALWAYS_B);
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.FluidUnit.ALWAYS_B, mgr.getPreferredFluidUnitMode());

        mgr.setPreserveUnitPreferences(false);
        mgr.onTimeUnitChanged(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_HOUR);
        // Preferred time unit should not change when preserve is disabled
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_MINUTE, mgr.getPreferredTimeUnit());
    }

    @Test
    public void testApplyPreferencesToBoardManager() {
        ClientPrefs mgr = ClientPrefs.getInstance();
        com.gtceu.calcboard.ApiStorage bm = com.gtceu.calcboard.ApiStorage.getInstance();
        bm.resetToDefault();

        mgr.setPreserveUnitPreferences(true);
        mgr.setPreferredTimeUnit(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_MINUTE);
        mgr.setPreferredFluidUnitMode(com.gtceu.calcboard.ApiModelTypes.FluidUnit.ALWAYS_MB);

        mgr.applyPreferencesTo(bm);
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_MINUTE, bm.getTimeUnit());
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.FluidUnit.ALWAYS_MB, bm.getFluidUnitMode());
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.RateUnit.PER_MINUTE, com.gtceu.calcboard.ClientGuiFormat.getActiveTimeUnit());
        Assertions.assertEquals(com.gtceu.calcboard.ApiModelTypes.FluidUnit.ALWAYS_MB, com.gtceu.calcboard.ClientGuiFormat.getActiveFluidUnitMode());
    }
}
