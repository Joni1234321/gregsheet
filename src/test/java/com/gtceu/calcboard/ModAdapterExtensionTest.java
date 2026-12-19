package com.gtceu.calcboard;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModAdapterExtensionTest {

    @Test
    void testVanillaAdapterExtensions() {
        CompatVanilla adapter = new CompatVanilla();

        assertTrue(adapter.hasExtension(ApiMods.EnergySimulation.class));
        assertFalse(adapter.hasExtension(ApiMods.HardwareAddons.class));
        assertFalse(adapter.hasExtension(ApiMods.PartsProvider.class));
        assertFalse(adapter.hasExtension(ApiMods.CompoundRecipes.class));
        assertFalse(adapter.hasExtension(ApiMods.Boosters.class));
        assertFalse(adapter.hasExtension(ApiMods.CapabilityMatrixProvider.class));

        Optional<ApiMods.EnergySimulation> energyExt = adapter.getExtension(ApiMods.EnergySimulation.class);
        assertTrue(energyExt.isPresent());
        assertNotNull(energyExt.get());

        // Verify default backward compatibility bridge
        assertFalse(adapter.supportsAddons(null));
        assertTrue(adapter.getApplicableAddonCategories(null).isEmpty());
    }

    @Test
    void testCreateModAdapterExtensions() {
        CompatCreate adapter = new CompatCreate();

        assertTrue(adapter.hasExtension(ApiMods.EnergySimulation.class));
        assertTrue(adapter.hasExtension(ApiMods.CompoundRecipes.class));
        assertTrue(adapter.hasExtension(ApiMods.CapabilityMatrixProvider.class));
        assertTrue(adapter.hasExtension(ApiMods.HardwareAddons.class));
        assertTrue(adapter.hasExtension(ApiMods.PartsProvider.class));
        assertFalse(adapter.hasExtension(ApiMods.Boosters.class));
    }

    @Test
    void testGTCEuModAdapterExtensions() {
        CompatGregtech adapter = new CompatGregtech();

        assertTrue(adapter.hasExtension(ApiMods.HardwareAddons.class));
        assertTrue(adapter.hasExtension(ApiMods.PartsProvider.class));
        assertTrue(adapter.hasExtension(ApiMods.EnergySimulation.class));
        assertTrue(adapter.hasExtension(ApiMods.CompoundRecipes.class));
        assertTrue(adapter.hasExtension(ApiMods.Boosters.class));
        assertTrue(adapter.hasExtension(ApiMods.CapabilityMatrixProvider.class));
    }

    @Test
    void testStarTModAdapterExtensions() {
        CompatStart adapter = new CompatStart();

        assertTrue(adapter.hasExtension(ApiMods.HardwareAddons.class));
        assertTrue(adapter.hasExtension(ApiMods.PartsProvider.class));
        assertTrue(adapter.hasExtension(ApiMods.EnergySimulation.class));
        assertTrue(adapter.hasExtension(ApiMods.CompoundRecipes.class));
        assertTrue(adapter.hasExtension(ApiMods.CapabilityMatrixProvider.class));
        assertFalse(adapter.hasExtension(ApiMods.Boosters.class)); // StarT explicitly does not implement booster controls
    }

    @Test
    void testModAdapterRegistryExtensions() {
        Optional<ApiMods.EnergySimulation> vanillaEnergy = ApiMods.getExtensionForMod("minecraft", ApiMods.EnergySimulation.class);
        assertTrue(vanillaEnergy.isPresent());

        Optional<ApiMods.HardwareAddons> vanillaAddon = ApiMods.getExtensionForMod("minecraft", ApiMods.HardwareAddons.class);
        assertFalse(vanillaAddon.isPresent());

        Optional<ApiMods.HardwareAddons> gtceuAddon = ApiMods.getExtensionForMod("gtceu", ApiMods.HardwareAddons.class);
        assertTrue(gtceuAddon.isPresent());

        Optional<ApiMods.CompoundRecipes> createRecipe = ApiMods.getExtensionForMod("create", ApiMods.CompoundRecipes.class);
        assertTrue(createRecipe.isPresent());
    }
}
