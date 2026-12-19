package com.gtceu.calcboard;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class CreateKineticModCheckTest {

    @BeforeEach
    public void setUp() {
        ApiUtil.ModCompat.clearTestOverrides();
    }

    @AfterEach
    public void tearDown() {
        ApiUtil.ModCompat.clearTestOverrides();
    }

    @Test
    public void testModCompatHelperCreateOverrides() {
        ApiUtil.ModCompat.setTestOverride("create", false);
        ApiUtil.ModCompat.setTestOverride("createaddition", false);
        ApiUtil.ModCompat.setTestOverride("create_new_age", false);
        ApiUtil.ModCompat.setTestOverride("createdieselgenerators", false);

        Assertions.assertFalse(ApiUtil.ModCompat.isCreateLoaded());
        Assertions.assertFalse(ApiUtil.ModCompat.isCreateAdditionsLoaded());
        Assertions.assertFalse(ApiUtil.ModCompat.isCreateNewAgeLoaded());
        Assertions.assertFalse(ApiUtil.ModCompat.isCreateDieselGeneratorsLoaded());

        ApiUtil.ModCompat.setTestOverride("create", true);
        ApiUtil.ModCompat.setTestOverride("createaddition", true);
        ApiUtil.ModCompat.setTestOverride("create_new_age", true);
        ApiUtil.ModCompat.setTestOverride("createdieselgenerators", true);

        Assertions.assertTrue(ApiUtil.ModCompat.isCreateLoaded());
        Assertions.assertTrue(ApiUtil.ModCompat.isCreateAdditionsLoaded());
        Assertions.assertTrue(ApiUtil.ModCompat.isCreateNewAgeLoaded());
        Assertions.assertTrue(ApiUtil.ModCompat.isCreateDieselGeneratorsLoaded());
    }
}
