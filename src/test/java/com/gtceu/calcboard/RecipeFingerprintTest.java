package com.gtceu.calcboard;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class RecipeFingerprintTest {

    @Test
    public void testFingerprintEqualityAndMatching() {
        ApiModelRecipe.Fingerprint fp1 = new ApiModelRecipe.Fingerprint("emi", 5000, 123456789L);
        ApiModelRecipe.Fingerprint fp2 = new ApiModelRecipe.Fingerprint("emi", 5000, 123456789L);
        ApiModelRecipe.Fingerprint fpDiffCount = new ApiModelRecipe.Fingerprint("emi", 5001, 123456789L);
        ApiModelRecipe.Fingerprint fpDiffHash = new ApiModelRecipe.Fingerprint("emi", 5000, 987654321L);
        ApiModelRecipe.Fingerprint fpDiffViewer = new ApiModelRecipe.Fingerprint("jei", 5000, 123456789L);

        assertTrue(fp1.matches(fp2));
        assertTrue(fp2.matches(fp1));
        assertFalse(fp1.matches(fpDiffCount));
        assertFalse(fp1.matches(fpDiffHash));
        assertFalse(fp1.matches(fpDiffViewer));
        assertFalse(fp1.matches(null));
        assertFalse(fp1.matches(ApiModelRecipe.Fingerprint.EMPTY));
    }

    @Test
    public void testEmptyFingerprint() {
        ApiModelRecipe.Fingerprint empty = ApiModelRecipe.Fingerprint.EMPTY;
        assertTrue(empty.isEmpty());
        assertFalse(empty.matches(empty));

        ApiModelRecipe.Fingerprint zeroCount = new ApiModelRecipe.Fingerprint("emi", 0, 100L);
        assertTrue(zeroCount.isEmpty());
        assertFalse(zeroCount.matches(zeroCount));

        ApiModelRecipe.Fingerprint nullViewer = new ApiModelRecipe.Fingerprint(null, 10, 100L);
        assertTrue(nullViewer.isEmpty());
        assertFalse(nullViewer.matches(nullViewer));
    }
}
