package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(TestMinecraftBootstrap.class)
public class CoilModifierDeductionTest {

    @Test
    @DisplayName("Test EBF Excess Temperature Discount (5% per 900K)")
    public void testEbfExcessTemperatureDiscount() {
        ApiModelNode node = new ApiModelNode("node-ebf", "EBF Node", 10.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        node.setRecipeTemperature(1800);

        CompatGregtechHardware.Coils.CoilStats stats = new CompatGregtechHardware.Coils.CoilStats(3600, 150, 70, 125, 80, 64);
        CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil("gtceu:naquadah_coil", "Naquadah Coil", "3600K", null, stats);

        ApiCatalogAddon tailored = CompatGregtechHardware.Coils.tailorCoilAddon(coil, node);
        Assertions.assertEquals(Math.pow(0.95, 2), tailored.getEutMultiplier(), 0.001);
        Assertions.assertEquals(1.0, tailored.getDurationMultiplier(), 0.001);
        Assertions.assertEquals(1, tailored.getParallelMultiplier());
    }

    @Test
    @DisplayName("Test Pyrolyse Oven Speed Bonus")
    public void testPyrolyseOvenSpeedBonus() {
        ApiModelNode node = new ApiModelNode("node-pyro", "Pyro Node", 10.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:pyrolyse_oven"));

        CompatGregtechHardware.Coils.CoilStats stats = new CompatGregtechHardware.Coils.CoilStats(2700, 200, 80, 125, 80, 32);
        CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil("gtceu:kanthal_coil", "Kanthal Coil", "2700K", null, stats);

        ApiCatalogAddon tailored = CompatGregtechHardware.Coils.tailorCoilAddon(coil, node);
        Assertions.assertEquals(0.5, tailored.getDurationMultiplier(), 0.001);
        Assertions.assertEquals(1.0, tailored.getEutMultiplier(), 0.001);
    }

    @Test
    @DisplayName("Test Cracking Unit Energy Discount")
    public void testCrackingUnitEnergyDiscount() {
        ApiModelNode node = new ApiModelNode("node-crack", "Crack Node", 10.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:cracking_unit"));

        CompatGregtechHardware.Coils.CoilStats stats = new CompatGregtechHardware.Coils.CoilStats(2700, 200, 80, 125, 80, 32);
        CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil("gtceu:kanthal_coil", "Kanthal Coil", "2700K", null, stats);

        ApiCatalogAddon tailored = CompatGregtechHardware.Coils.tailorCoilAddon(coil, node);
        Assertions.assertEquals(1.0, tailored.getDurationMultiplier(), 0.001);
        Assertions.assertEquals(0.8, tailored.getEutMultiplier(), 0.001);
    }

    @Test
    @DisplayName("Test Chemical Reactor Speed and Energy Multipliers Isolated to StarT")
    public void testChemicalReactorMultipliers() {
        ApiModelNode node = new ApiModelNode("node-chem", "Chem Node", 10.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:large_chemical_reactor"));

        CompatGregtechHardware.Coils.CoilStats stats = new CompatGregtechHardware.Coils.CoilStats(2700, 200, 80, 125, 80, 32);
        CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil("gtceu:kanthal_coil", "Kanthal Coil", "2700K", null, stats);

        // 1. In vanilla GTCEu environment (StarT not loaded), LCR does NOT receive coil buffs
        com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.clearCache();
        com.gtceu.calcboard.ApiUtil.ModCompat.setTestOverride("start_core", false);
        ApiCatalogAddon vanillaTailored = CompatGregtechHardware.Coils.tailorCoilAddon(coil, node);
        Assertions.assertEquals(1.0, vanillaTailored.getDurationMultiplier(), 0.001);
        Assertions.assertEquals(1.0, vanillaTailored.getEutMultiplier(), 0.001);

        // 2. In Star Technology environment, LCR receives coil speed/energy multipliers
        try {
            com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.clearCache();
            com.gtceu.calcboard.ApiUtil.ModCompat.setTestOverride("start_core", true);
            ApiCatalogAddon startTailored = CompatGregtechHardware.Coils.tailorCoilAddon(coil, node);
            Assertions.assertEquals(0.8, startTailored.getDurationMultiplier(), 0.001);
            Assertions.assertEquals(0.8, startTailored.getEutMultiplier(), 0.001);
        } finally {
            com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.clearCache();
            com.gtceu.calcboard.ApiUtil.ModCompat.clearTestOverrides();
        }
    }

    @Test
    @DisplayName("Test Multi Smelter Parallel Multiplier and Node Total Parallel")
    public void testMultiSmelterParallelMultiplier() {
        ApiModelNode node = new ApiModelNode("node-smelt", "Smelt Node", 10.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:multi_smelter"));
        node.setMultiblock(true);

        // 1. Without coil: default parallel is 1
        Assertions.assertEquals(1, node.getTotalParallel());

        // 2. With RTM Alloy coil (smelterParallel = 128)
        CompatGregtechHardware.Coils.CoilStats rtmStats = new CompatGregtechHardware.Coils.CoilStats(4500, 200, 70, 175, 85, 128);
        CompatGregtechAddons.Coil rtmCoil = new CompatGregtechAddons.Coil("gtceu:rtm_alloy_coil_block", "RTM Alloy Coil Block", "4500K", null, rtmStats);
        ApiCatalogAddon tailoredRtm = CompatGregtechHardware.Coils.tailorCoilAddon(rtmCoil, node);
        node.getAddons().add(tailoredRtm);

        // Effective total parallel should be exactly 128 (not 8 * 128 = 1024)
        Assertions.assertEquals(128, node.getTotalParallel());

        // 3. Clear and test Naquadah coil (smelterParallel = 64)
        node.getAddons().clear();
        CompatGregtechHardware.Coils.CoilStats stats = new CompatGregtechHardware.Coils.CoilStats(3600, 150, 70, 125, 80, 64);
        CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil("gtceu:naquadah_coil", "Naquadah Coil", "3600K", null, stats);

        ApiCatalogAddon tailored = CompatGregtechHardware.Coils.tailorCoilAddon(coil, node);
        Assertions.assertEquals(64, tailored.getParallelMultiplier());
        Assertions.assertEquals(1.0, tailored.getDurationMultiplier(), 0.001);
        Assertions.assertEquals(1.0, tailored.getEutMultiplier(), 0.001);

        node.getAddons().add(tailored);
        Assertions.assertEquals(64, node.getTotalParallel());
    }

    @Test
    @DisplayName("Test Custom Coil Machine Spec Deduction")
    public void testCustomCoilMachineSpecDeduction() {
        CompatGregtechHardware.CoilModifiers.CustomCoilMultiplier custom = new CompatGregtechHardware.CoilModifiers.CustomCoilMultiplier(0.1, 0.05, 4, 2);
        CompatGregtechHardware.CoilModifiers.CoilMachineSpec spec = new CompatGregtechHardware.CoilModifiers.CoilMachineSpec(
                CompatGregtechHardware.CoilModifiers.CoilMachineKind.CUSTOM_COIL_MULTIBLOCK,
                custom
        );

        Assertions.assertEquals(CompatGregtechHardware.CoilModifiers.CoilMachineKind.CUSTOM_COIL_MULTIBLOCK, spec.kind());
        Assertions.assertEquals(0.1, spec.customMultiplier().durationMultiplier(), 0.001);
        Assertions.assertEquals(0.05, spec.customMultiplier().energyMultiplier(), 0.001);
        Assertions.assertEquals(4, spec.customMultiplier().parallelMultiplier());
        Assertions.assertEquals(2, spec.customMultiplier().baseParallel());
    }

    @Test
    @DisplayName("Test Liquefaction Tower Coil Speed Bonus (Cupro 25% slower, Kanthal base, +50% speed per tier above Kanthal)")
    public void testLiquefactionTowerCoilModifiers() {
        ResourceLocation ltId = ResourceLocation.tryParse("gtceu:liquefaction_tower");
        ApiModelNode node = new ApiModelNode("node-lt", "Liquefaction Tower", 10.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setMachineIcon(ltId);
        node.setMultiblock(true);

        // 1. Detection check
        Assertions.assertTrue(com.gtceu.calcboard.ApiCatalogMultiblocks.isCoilMultiblock(ltId),
                "Liquefaction Tower must be detected as a coil multiblock");

        // 2. Cupronickel (1800K) -> 25% slower (speed = 0.75, duration = 1.0 / 0.75 = 1.333...)
        CompatGregtechHardware.Coils.CoilStats cuproStats = new CompatGregtechHardware.Coils.CoilStats(1800, 100, 100, 100, 100, 16);
        CompatGregtechAddons.Coil cupro = new CompatGregtechAddons.Coil("gtceu:cupronickel_coil", "Cupronickel Coil", "1800K", null, cuproStats);
        ApiCatalogAddon tailoredCupro = CompatGregtechHardware.Coils.tailorCoilAddon(cupro, node);
        Assertions.assertEquals(1.0 / 0.75, tailoredCupro.getDurationMultiplier(), 0.001);
        Assertions.assertEquals(1.0, tailoredCupro.getEutMultiplier(), 0.001);

        // 3. Kanthal (2700K) -> Base speed (1.0x)
        CompatGregtechHardware.Coils.CoilStats kanthalStats = new CompatGregtechHardware.Coils.CoilStats(2700, 100, 90, 125, 95, 32);
        CompatGregtechAddons.Coil kanthal = new CompatGregtechAddons.Coil("gtceu:kanthal_coil", "Kanthal Coil", "2700K", null, kanthalStats);
        ApiCatalogAddon tailoredKanthal = CompatGregtechHardware.Coils.tailorCoilAddon(kanthal, node);
        Assertions.assertEquals(1.0, tailoredKanthal.getDurationMultiplier(), 0.001);

        // 4. Nichrome (3600K) -> +50% speed (1.5x speed -> duration = 1.0 / 1.5 = 0.666...)
        CompatGregtechHardware.Coils.CoilStats nichromeStats = new CompatGregtechHardware.Coils.CoilStats(3600, 150, 80, 150, 90, 64);
        CompatGregtechAddons.Coil nichrome = new CompatGregtechAddons.Coil("gtceu:nichrome_coil", "Nichrome Coil", "3600K", null, nichromeStats);
        ApiCatalogAddon tailoredNichrome = CompatGregtechHardware.Coils.tailorCoilAddon(nichrome, node);
        Assertions.assertEquals(1.0 / 1.5, tailoredNichrome.getDurationMultiplier(), 0.001);

        // 5. RTM Alloy (4500K) -> +100% speed (2.0x speed -> duration = 1.0 / 2.0 = 0.5)
        CompatGregtechHardware.Coils.CoilStats rtmStats = new CompatGregtechHardware.Coils.CoilStats(4500, 200, 70, 175, 85, 128);
        CompatGregtechAddons.Coil rtm = new CompatGregtechAddons.Coil("gtceu:rtm_alloy_coil", "RTM Alloy Coil", "4500K", null, rtmStats);
        ApiCatalogAddon tailoredRtm = CompatGregtechHardware.Coils.tailorCoilAddon(rtm, node);
        Assertions.assertEquals(0.5, tailoredRtm.getDurationMultiplier(), 0.001);

        // 6. HSS-G (5400K) -> +150% speed (2.5x speed -> duration = 1.0 / 2.5 = 0.4)
        CompatGregtechHardware.Coils.CoilStats hssgStats = new CompatGregtechHardware.Coils.CoilStats(5400, 250, 60, 200, 80, 256);
        CompatGregtechAddons.Coil hssg = new CompatGregtechAddons.Coil("gtceu:hssg_coil", "HSS-G Coil", "5400K", null, hssgStats);
        ApiCatalogAddon tailoredHssg = CompatGregtechHardware.Coils.tailorCoilAddon(hssg, node);
        Assertions.assertEquals(0.4, tailoredHssg.getDurationMultiplier(), 0.001);

        // 7. Category capability check: ApiCatalogAddon.Category.COIL must be present
        var cats = com.gtceu.calcboard.CompatGregtechAddons.Compatibility.getApplicableAddonCategories(node);
        Assertions.assertTrue(cats.contains(com.gtceu.calcboard.ApiCatalogAddon.Category.COIL),
                "Liquefaction Tower applicable addon categories must contain COIL");
    }

    @Test
    @DisplayName("Test Nuclear Fuel Factory Coil Speed Bonus (shares Pyrolyse Oven overclock speed formula)")
    public void testNuclearFuelFactoryCoilSpeedModifiers() {
        ResourceLocation nffId = ResourceLocation.tryParse("gtceu:nuclear_fuel_factory");
        ApiModelNode node = new ApiModelNode("node-nff", "Nuclear Fuel Factory", 10.0, 1920.0, ApiModelTypes.Voltage.EV);
        node.setMachineIcon(nffId);
        node.setMultiblock(true);

        // Cupronickel (1800K) -> 75% speed -> duration = 1.0 / 0.75 = 1.333x
        CompatGregtechHardware.Coils.CoilStats cuproStats = new CompatGregtechHardware.Coils.CoilStats(1800, 75, 100, 100, 100, 16);
        CompatGregtechAddons.Coil cupro = new CompatGregtechAddons.Coil("gtceu:cupronickel_coil", "Cupronickel Coil", "1800K", null, cuproStats);
        ApiCatalogAddon tailoredCupro = CompatGregtechHardware.Coils.tailorCoilAddon(cupro, node);
        Assertions.assertEquals(1.0 / 0.75, tailoredCupro.getDurationMultiplier(), 0.001);

        // RTM Alloy (4500K) -> 200% speed -> duration = 1.0 / 2.0 = 0.5x
        CompatGregtechHardware.Coils.CoilStats rtmStats = new CompatGregtechHardware.Coils.CoilStats(4500, 200, 70, 175, 85, 128);
        CompatGregtechAddons.Coil rtm = new CompatGregtechAddons.Coil("gtceu:rtm_alloy_coil", "RTM Alloy Coil", "4500K", null, rtmStats);
        ApiCatalogAddon tailoredRtm = CompatGregtechHardware.Coils.tailorCoilAddon(rtm, node);
        Assertions.assertEquals(0.5, tailoredRtm.getDurationMultiplier(), 0.001);

        // Tritanium (10800K) -> 550% speed -> duration = 1.0 / 5.5 = 0.1818x
        CompatGregtechHardware.Coils.CoilStats tritaniumStats = new CompatGregtechHardware.Coils.CoilStats(10800, 550, 40, 300, 60, 512);
        CompatGregtechAddons.Coil tritanium = new CompatGregtechAddons.Coil("gtceu:tritanium_coil", "Tritanium Coil", "10800K", null, tritaniumStats);
        ApiCatalogAddon tailoredTritanium = CompatGregtechHardware.Coils.tailorCoilAddon(tritanium, node);
        Assertions.assertEquals(1.0 / 5.5, tailoredTritanium.getDurationMultiplier(), 0.001);
    }

    @Test
    @DisplayName("Simulated KubeJS proxy modifier with pyrolyseOvenOverclock is properly classified")
    public void testKubeJsProxyModifierClassification() {
        // Simulates a Rhino/KubeJS JavaInterfaceProxy holding an anonymous function
        Object dummyJsFunction = new Object() {
            @Override
            public String toString() {
                return "(machine, recipe) => GTRecipeModifiers.pyrolyseOvenOverclock(machine, recipe)";
            }
        };

        Object simulatedKubeJsProxy = new Object() {
            public final Object function = dummyJsFunction;

            @Override
            public String toString() {
                return "JavaInterfaceProxy[" + function + "]";
            }
        };

        CompatGregtechHardware.CoilModifiers.CoilMachineKind kind = CompatGregtechHardware.CoilModifiers.classifyModifierObject(simulatedKubeJsProxy);
        Assertions.assertEquals(CompatGregtechHardware.CoilModifiers.CoilMachineKind.PYROLYSE_OVEN, kind);
    }

    @Test
    @DisplayName("Test Chemical Reactor OC modifier directly classified without mod gating")
    public void testDirectModifierClassificationWithoutModGating() {
        Object modifierWithId = new Object() {
            public String getId() {
                return "chemical_reactor_oc";
            }
        };

        com.gtceu.calcboard.ApiUtil.ModCompat.setTestOverride("start_core", false);
        try {
            CompatGregtechHardware.CoilModifiers.CoilMachineKind kind = CompatGregtechHardware.CoilModifiers.classifyModifierObject(modifierWithId);
            Assertions.assertEquals(CompatGregtechHardware.CoilModifiers.CoilMachineKind.CHEMICAL_REACTOR, kind);
        } finally {
            com.gtceu.calcboard.ApiUtil.ModCompat.clearTestOverrides();
        }
    }

    @Test
    @DisplayName("Test Star Technology LCR and ECR coil bonuses across all 11 heating coils")
    public void testStarTLcrAndEcrCoilMultipliersAllTiers() {
        com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.clearCache();
        com.gtceu.calcboard.ApiUtil.ModCompat.setTestOverride("start_core", true);

        try {
            ResourceLocation[] reactors = new ResourceLocation[]{
                    ResourceLocation.tryParse("gtceu:large_chemical_reactor"),
                    ResourceLocation.tryParse("gtceu:extreme_chemical_reactor")
            };

            String[] coilIds = new String[]{
                    "gtceu:cupronickel_coil_block",
                    "gtceu:kanthal_coil_block",
                    "gtceu:nichrome_coil_block",
                    "gtceu:rtm_alloy_coil_block",
                    "gtceu:hssg_coil_block",
                    "gtceu:naquadah_coil_block",
                    "gtceu:trinium_coil_block",
                    "gtceu:tritanium_coil_block",
                    "kubejs:zalloy_coil_block",
                    "kubejs:magmada_alloy_coil_block",
                    "kubejs:abyssal_alloy_coil_block"
            };

            for (ResourceLocation reactorId : reactors) {
                ApiModelNode node = new ApiModelNode("node-reactor", reactorId.getPath(), 8.0, 7.0, ApiModelTypes.Voltage.LV);
                node.setMachineIcon(reactorId);
                node.setMultiblock(true);

                for (int tier = 0; tier < coilIds.length; tier++) {
                    String coilId = coilIds[tier];
                    CompatGregtechHardware.Coils.CoilStats stats = CompatGregtechHardware.Coils.getCoilStats(coilId);
                    Assertions.assertNotNull(stats, "CoilStats must not be null for " + coilId);

                    CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil(coilId, coilId, "", null, stats);
                    ApiCatalogAddon tailored = CompatGregtechHardware.Coils.tailorCoilAddon(coil, node);

                    double expectedSpeed = 0.75 + (tier * 0.25);
                    double expectedDurationMult = 1.0 / expectedSpeed;
                    double expectedEutMult = 1.0 - (tier * 0.05);

                    Assertions.assertEquals(expectedDurationMult, tailored.getDurationMultiplier(), 0.005,
                            "Duration multiplier mismatch on " + reactorId + " with tier " + tier + " (" + coilId + ")");
                    Assertions.assertEquals(expectedEutMult, tailored.getEutMultiplier(), 0.005,
                            "EUt multiplier mismatch on " + reactorId + " with tier " + tier + " (" + coilId + ")");
                }
            }
        } finally {
            com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.clearCache();
            com.gtceu.calcboard.ApiUtil.ModCompat.clearTestOverrides();
        }
    }

    @Test
    @DisplayName("Verify TFG and vanilla GTCEu Modern without StarT does not grant coil bonuses to LCR")
    public void testTfgAndVanillaGtceuLcrHasNoCoilBonus() {
        com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.clearCache();
        com.gtceu.calcboard.ApiUtil.ModCompat.setTestOverride("start_core", false);

        try {
            ResourceLocation lcrId = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
            var spec = com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(lcrId);
            Assertions.assertEquals(com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC, spec.kind());

            ApiModelNode node = new ApiModelNode("node-lcr", "Large Chemical Reactor", 8.0, 7.0, ApiModelTypes.Voltage.LV);
            node.setMachineIcon(lcrId);
            node.setMultiblock(true);
            node.setRecipeTemperature(0);

            CompatGregtechHardware.Coils.CoilStats nichromeStats = CompatGregtechHardware.Coils.getCoilStats("gtceu:nichrome_coil_block");
            CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil("gtceu:nichrome_coil_block", "Nichrome Coil", "", null, nichromeStats);
            ApiCatalogAddon tailored = CompatGregtechHardware.Coils.tailorCoilAddon(coil, node);

            Assertions.assertEquals(1.0, tailored.getDurationMultiplier(), 0.001,
                    "In TFG/Vanilla, LCR must have duration multiplier 1.0 (no bonus)");
            Assertions.assertEquals(1.0, tailored.getEutMultiplier(), 0.001,
                    "In TFG/Vanilla, LCR must have EU/t multiplier 1.0 (no discount)");
            Assertions.assertEquals(1, tailored.getParallelMultiplier(),
                    "In TFG/Vanilla, LCR coil must not multiply parallels");
        } finally {
            com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.clearCache();
            com.gtceu.calcboard.ApiUtil.ModCompat.clearTestOverrides();
        }
    }

    @Test
    @DisplayName("Verify Coil Boost duration multiplier is applied and floored before Overclock steps")
    public void testCoilBoostAppliedAndFlooredBeforeOverclock() {
        com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.clearCache();
        com.gtceu.calcboard.ApiUtil.ModCompat.setTestOverride("start_core", true);

        try {
            ResourceLocation ecrId = ResourceLocation.tryParse("gtceu:extreme_chemical_reactor");
            ApiModelNode node = ApiModelNode.create(ecrId, "Sodium Persulfate", 30.0, 960.0, ApiModelTypes.Voltage.EV);
            node.setMultiblock(true);
            node.setTargetTier(ApiModelTypes.Voltage.LuV);

            CompatGregtechHardware.Coils.CoilStats tritaniumStats = CompatGregtechHardware.Coils.getCoilStats("gtceu:tritanium_coil_block");
            CompatGregtechAddons.Coil tritaniumCoil = new CompatGregtechAddons.Coil("gtceu:tritanium_coil_block", "Tritanium Coil Block", "10800K", null, tritaniumStats);
            CompatGregtechHardware.Coils.installCoil(node, tritaniumCoil);

            Assertions.assertEquals(3.0, node.getOverclockResult().durationTicks(), 1e-6);
            Assertions.assertEquals(0.15, node.getEffectiveDurationSeconds(), 1e-6);
        } finally {
            com.gtceu.calcboard.CompatGregtechHardware.CoilModifiers.clearCache();
            com.gtceu.calcboard.ApiUtil.ModCompat.clearTestOverrides();
        }
    }
}


