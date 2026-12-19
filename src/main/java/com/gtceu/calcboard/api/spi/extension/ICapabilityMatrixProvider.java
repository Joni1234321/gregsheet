package com.gtceu.calcboard.api.spi.extension;

import com.gtceu.calcboard.api.catalog.CategoryCapabilityMatrix;


/**
 * Provider interface for category capability matrix enrichment and synthetic EMI recipe registration.
 */
public interface ICapabilityMatrixProvider extends IModExtension {

    default void enrichCapabilities(CategoryCapabilityMatrix matrix, Object emiRecipeManager) {
    }
}
