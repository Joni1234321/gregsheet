package com.gtceu.calcboard;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

public class RecipeSearchCacheManagerTest {

    @BeforeEach
    @AfterEach
    public void cleanup() {
        ClientSearch.Cache.clearGlobalCache();
    }

    @Test
    public void testCacheManagerFingerprintRetention() {
        ApiModelRecipe.Fingerprint fp = new ApiModelRecipe.Fingerprint("emi", 42, 9999L);
        ClientSearch.Cache.setGlobalRecipesForTesting(Collections.emptyList());
        ClientSearch.Cache.setCachedFingerprintForTesting(fp);

        assertTrue(ClientSearch.Cache.isGlobalCached());
        assertEquals(fp, ClientSearch.Cache.getCachedFingerprint());
        assertTrue(ClientSearch.Cache.getCachedFingerprint().matches(new ApiModelRecipe.Fingerprint("emi", 42, 9999L)));

        ClientSearch.Cache.clearGlobalCache();
        assertFalse(ClientSearch.Cache.isGlobalCached());
        assertTrue(ClientSearch.Cache.getCachedFingerprint().isEmpty());
    }
}
