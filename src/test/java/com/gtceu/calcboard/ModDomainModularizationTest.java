package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Validates domain separation, polymorphic addon hierarchy, and Reflector validation system.
 */
public class ModDomainModularizationTest {

    @BeforeEach
    void setup() {
        ApiMods.init();
    }

    @Test
    @DisplayName("Verify Polymorphic Addon Creation and NBT Round-trip Serialization")
    void testPolymorphicAddonsNBT() {
        // 1. GT Coil Addon
        CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil("gtceu:cupronickel_coil", "Cupronickel Coil", "1800K Coil", null, new CompatGregtechHardware.Coils.CoilStats(1800, 100, 100, 100, 100, 16));
        CompoundTag coilTag = coil.serializeNBT();
        ApiCatalogAddon deserializedCoil = ApiCatalogAddon.deserializeNBT(coilTag);
        assertInstanceOf(CompatGregtechAddons.Coil.class, deserializedCoil);
        assertEquals(1800, deserializedCoil.getCoilTemperature());
        assertEquals(16, deserializedCoil.getSmelterParallel());

        // 2. GT Rotor Addon
        CompatGregtechAddons.Rotor rotor = new CompatGregtechAddons.Rotor("gtceu:rotor_iridium", "Iridium Turbine Rotor", "160% Eff", null, 160, 140, 50000.0);
        CompoundTag rotorTag = rotor.serializeNBT();
        ApiCatalogAddon deserializedRotor = ApiCatalogAddon.deserializeNBT(rotorTag);
        assertInstanceOf(CompatGregtechAddons.Rotor.class, deserializedRotor);
        assertEquals(160, deserializedRotor.getRotorEfficiency());
        assertEquals(140, deserializedRotor.getRotorPower());
        assertEquals(50000.0, deserializedRotor.getRotorMaxEUt());

        // 3. GT Reflector Addon
        CompatGregtechAddons.Reflector refl = new CompatGregtechAddons.Reflector("gtceu:reflector_tier_2", "Tier 2 Fusion Reflector", "Requires T2+", null, 2);
        CompoundTag reflTag = refl.serializeNBT();
        ApiCatalogAddon deserializedRefl = ApiCatalogAddon.deserializeNBT(reflTag);
        assertInstanceOf(CompatGregtechAddons.Reflector.class, deserializedRefl);
        assertEquals(2, deserializedRefl.getReflectorTier());

        // 4. GT Parallel Hatch Addon
        CompatGregtechAddons.ParallelHatch par = new CompatGregtechAddons.ParallelHatch("gtceu:parallel_hatch_iv", "IV Parallel Hatch", "4x Par", null, 4, false);
        CompoundTag parTag = par.serializeNBT();
        ApiCatalogAddon deserializedPar = ApiCatalogAddon.deserializeNBT(parTag);
        assertInstanceOf(CompatGregtechAddons.ParallelHatch.class, deserializedPar);
        assertEquals(4, deserializedPar.getParallelMultiplier());
        assertFalse(((CompatGregtechAddons.ParallelHatch) deserializedPar).isAbsolute());

        // 5. Thermal Augment Addon
        CompatThermal.AugmentAddon aug = new CompatThermal.AugmentAddon("thermal:machine_speed", "Speed Augment", "Speed +50%", null, 1, 0.67, 1.5, false);
        CompoundTag augTag = aug.serializeNBT();
        ApiCatalogAddon deserializedAug = ApiCatalogAddon.deserializeNBT(augTag);
        assertInstanceOf(CompatThermal.AugmentAddon.class, deserializedAug);
        assertEquals(1.5, deserializedAug.getEutMultiplier());
        assertEquals(0.67, deserializedAug.getDurationMultiplier(), 0.01);
    }

    @Test
    @DisplayName("Verify Fusion Reflector Requirement and Node Validation Logic")
    void testReflectorValidation() {
        ApiModelNode node = ApiModelNode.create("Fusion Mk2 D-T", 20.0, -4096.0, ApiModelTypes.Voltage.ZPM);
        node.setEuToStart(180_000_000L);
        node.setRequiredReflectorTier(2); // Requires Tier 2 Reflector

        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
        assertInstanceOf(CompatGregtech.class, adapter);

        // 1. Initial State: No reflector installed -> Invalid
        assertEquals(0, node.getInstalledReflectorTier());
        assertFalse(node.hasValidReflector());

        List<Component> warnings = new ArrayList<>();
        boolean valid = adapter.validateNode(node, warnings);
        assertFalse(valid);
        assertFalse(warnings.isEmpty());
        assertTrue(warnings.get(0).getString().contains("reflector_required_warning") || warnings.get(0).getString().contains("2"));

        // 2. Install T1 Reflector -> Still Invalid
        CompatGregtechAddons.Reflector t1Refl = new CompatGregtechAddons.Reflector("gtceu:reflector_tier_1", "T1 Reflector", "", null, 1);
        node.addAddon(t1Refl);
        assertEquals(1, node.getInstalledReflectorTier());
        assertFalse(node.hasValidReflector());

        // 3. Install T2 Reflector -> Valid! (Replaces T1)
        CompatGregtechAddons.Reflector t2Refl = new CompatGregtechAddons.Reflector("gtceu:reflector_tier_2", "T2 Reflector", "", null, 2);
        node.addAddon(t2Refl);
        assertEquals(2, node.getInstalledReflectorTier());
        assertEquals(1, node.getAddons().size()); // Single slot replaced
        assertTrue(node.hasValidReflector());

        warnings.clear();
        assertTrue(adapter.validateNode(node, warnings));
        assertTrue(warnings.isEmpty());
    }

    @Test
    @DisplayName("Verify Reflector Badge Presentation in ApiModelProps.Badges")
    void testReflectorBadges() {
        ApiModelNode node = ApiModelNode.create("Fusion Mk2 D-T", 20.0, -4096.0, ApiModelTypes.Voltage.ZPM);
        node.setEuToStart(180_000_000L);
        node.setRequiredReflectorTier(2);

        // 1. Missing Reflector Badge: [⚠ T2+ Reflector Req]
        List<ApiModelProps.Badge> badges = ApiModelProps.Badges.getBadgesForNode(node);
        boolean hasWarningBadge = badges.stream().anyMatch(b -> b.isWarning() && (b.text().contains("2") || b.text().contains("reflector_required")));
        assertTrue(hasWarningBadge);

        // 2. Satisfied Reflector Badge: [✦ T2]
        node.addAddon(new CompatGregtechAddons.Reflector("gtceu:reflector_tier_2", "T2 Reflector", "", null, 2));
        List<ApiModelProps.Badge> satisfiedBadges = ApiModelProps.Badges.getBadgesForNode(node);
        boolean hasSatisfiedBadge = satisfiedBadges.stream().anyMatch(b -> b.text().contains("✦ T2"));
        assertTrue(hasSatisfiedBadge);
    }

    @Test
    @DisplayName("Verify Thermal Adapter 3-Slot Augment Capacity and Kit Replacement")
    void testThermalAdapterSlotRules() {
        ApiModelNode node = ApiModelNode.create("Thermal Pulverizer", 100.0, -20.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(ResourceLocation.tryParse("thermal:machine_pulverizer"));

        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
        assertInstanceOf(CompatThermal.class, adapter);

        CompatThermal.AugmentAddon aug1 = new CompatThermal.AugmentAddon("thermal:aug1", "Aug 1", "", null, 1, 0.9, 1.1, false);
        CompatThermal.AugmentAddon aug2 = new CompatThermal.AugmentAddon("thermal:aug2", "Aug 2", "", null, 1, 0.9, 1.1, false);
        CompatThermal.AugmentAddon aug3 = new CompatThermal.AugmentAddon("thermal:aug3", "Aug 3", "", null, 1, 0.9, 1.1, false);
        CompatThermal.AugmentAddon aug4 = new CompatThermal.AugmentAddon("thermal:aug4", "Aug 4", "", null, 1, 0.9, 1.1, false);

        assertTrue(adapter.canInstallAddon(node, aug1));
        node.addAddon(aug1);
        assertTrue(adapter.canInstallAddon(node, aug2));
        node.addAddon(aug2);
        assertTrue(adapter.canInstallAddon(node, aug3));
        node.addAddon(aug3);

        // 4th regular augment cannot be installed (3 slot limit)
        assertFalse(adapter.canInstallAddon(node, aug4));

        // Upgrade Kit can always be installed and replaces previous kit
        CompatThermal.AugmentAddon kit1 = new CompatThermal.AugmentAddon("thermal:upgrade_kit_1", "Hardened Kit", "", null, 2, 1.0, 1.0, true);
        CompatThermal.AugmentAddon kit2 = new CompatThermal.AugmentAddon("thermal:upgrade_kit_2", "Reinforced Kit", "", null, 3, 1.0, 1.0, true);

        assertTrue(adapter.canInstallAddon(node, kit1));
        node.addAddon(kit1);
        assertEquals(4, node.getAddons().size()); // 3 regular + 1 kit

        assertTrue(adapter.canInstallAddon(node, kit2));
        node.addAddon(kit2);
        assertEquals(4, node.getAddons().size()); // kit1 replaced by kit2
        assertEquals(3, node.getCombinedParallelMultiplier());
    }
}

