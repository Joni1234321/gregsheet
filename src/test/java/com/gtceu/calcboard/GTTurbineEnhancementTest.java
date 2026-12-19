package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests verifying RFC-006 decoupled turbine rotor holder tiers, dynamo hatch amperage,
 * lubricant/coolant boost factors, rotor wear/lifespan physics, and dynamic Pmax calculation.
 */
class GTTurbineEnhancementTest {

    @BeforeAll
    static void init() {
        com.gtceu.calcboard.ApiMods.init();
        com.gtceu.calcboard.TestMultiblockFixtures.initTestEnvironmentDefaults();
    }

    private ApiModelNode createLargeSteamTurbineNode() {
        ApiModelNode node = new ApiModelNode("test_turbine", "Large Steam Turbine", 20.0, 4096.0, ApiModelTypes.Voltage.EV);
        node.setGenerator(true);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:large_steam_turbine"));
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:steam_turbine"));
        node.setMultiblock(true);
        node.setBaseEUt(-4096.0);
        node.setTargetTier(ApiModelTypes.Voltage.EV);
        node.setRotorEfficiency(100);
        node.setRotorPower(100);
        node.setRotorName("Standard (100%)");
        return node;
    }

    @Test
    @DisplayName("RFC-006: Decoupled Rotor Holder Tier and Dynamo Hatch Tier")
    void testDecoupledRotorHolderAndDynamoTier() {
        ApiModelNode node = createLargeSteamTurbineNode();

        // Default: matches node targetTier (EV)
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getRotorHolderTier(node));
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getDynamoTier(node));
        assertEquals(16, CompatGregtechTurbines.getDynamoAmperage(node));

        // Decouple: Set Holder to UV (Tier 7) and Dynamo to LuV (Tier 5), 4A
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.UV);
        CompatGregtechTurbines.setDynamoTier(node, ApiModelTypes.Voltage.LuV);
        CompatGregtechTurbines.setDynamoAmperage(node, 4);

        assertEquals(ApiModelTypes.Voltage.UV, CompatGregtechTurbines.getRotorHolderTier(node));
        assertEquals(ApiModelTypes.Voltage.LuV, CompatGregtechTurbines.getDynamoTier(node));
        assertEquals(4, CompatGregtechTurbines.getDynamoAmperage(node));

        // Base tier for Large Steam Turbine is HV (Tier 3, index 3)
        // Delta between Holder (UV=8) and Base (HV=3) = 5 tiers -> +50% efficiency bonus
        int holderBonus = CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node);
        assertEquals(50, holderBonus);

        // Total efficiency with 100% standard rotor = 100 * (100 + 50) / 100 = 150%
        int totalEff = CompatGregtechTurbines.getTotalTurbineEfficiency(node);
        assertEquals(150, totalEff);
    }

    @Test
    @DisplayName("RFC-006: Dynamo Capacity Bottlenecking min(HolderCap, DynamoCap)")
    void testDynamoCapacityBottlenecking() {
        ApiModelNode node = createLargeSteamTurbineNode();

        // Holder: UV (Capacity = 4096 * 2^(8-4) = 4096 * 16 = 65,536 EU/t at 100% power)
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.UV);
        CompatGregtechTurbines.setDynamoTier(node, ApiModelTypes.Voltage.LV);
        CompatGregtechTurbines.setDynamoAmperage(node, 1);
        node.setRotorPower(100);

        double dynamoCap = CompatGregtechTurbines.getDynamoMaxCapacity(node);
        assertEquals(32.0, dynamoCap, 0.001);

        double holderCap = CompatGregtechTurbines.getNodeRotorHolderMaxEUt(node, ApiModelTypes.Voltage.UV, 100);
        assertTrue(holderCap > dynamoCap, "UV Holder cap should be much higher than LV Dynamo cap");

        double genMax = CompatGregtechTurbines.getGeneratorMaxEUt(node);
        assertEquals(dynamoCap, genMax, 0.001, "Final generator cap should be bottlenecked by Dynamo capacity");
    }

    @Test
    @DisplayName("RFC-006: Lubricant and Coolant Boost Multipliers")
    void testTurbineBoostMultipliers() {
        ApiModelNode node = new ApiModelNode("plasma_turbine", "Large Plasma Turbine", 20.0, 16384.0, ApiModelTypes.Voltage.IV);
        node.setGenerator(true);
        // Standard LPT: No StarT boost
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:large_plasma_turbine"));
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:plasma_generator"));
        node.setMultiblock(true);
        node.setBaseEUt(16384.0);
        node.setTargetTier(ApiModelTypes.Voltage.IV);
        assertFalse(CompatGregtechTurbines.supportsTurbineBoost(node));
        assertEquals(1.0, CompatGregtechTurbines.getTurbineBoostMultiplier(node), 1e-6);

        // Star Technology SPT (Supreme Plasma Turbine)
        ApiModelNode spt = new ApiModelNode("spt", "Supreme Plasma Turbine", 20.0, 98304.0, ApiModelTypes.Voltage.UHV);
        spt.setMachineIcon(ResourceLocation.tryParse("start_core:supreme_plasma_turbine"));
        spt.setRecipeCategoryId(ResourceLocation.tryParse("start_core:plasma_generator"));
        spt.setMultiblock(true);
        assertTrue(CompatGregtechTurbines.supportsTurbineBoost(spt));

        // Default: 0.9x (Unboosted penalty due to missing WS2)
        assertEquals(0.9, CompatGregtechTurbines.getTurbineBoostMultiplier(spt), 1e-6);

        // Passive boost: WS2 Only -> 1.25x (+25%)
        CompatGregtechTurbines.setLubricantBoost(spt, true);
        CompatGregtechTurbines.setCoolantBoost(spt, false);
        assertEquals(1.25, CompatGregtechTurbines.getTurbineBoostMultiplier(spt), 1e-6);

        // Full Active boost: WS2 + SS-He3 -> 2.0x (+100%)
        CompatGregtechTurbines.setCoolantBoost(spt, true);
        assertEquals(2.0, CompatGregtechTurbines.getTurbineBoostMultiplier(spt), 1e-6);

        // Star Technology NPT (Nyinsane Plasma Turbine)
        ApiModelNode npt = new ApiModelNode("npt", "Nyinsane Plasma Turbine", 20.0, 196608.0, ApiModelTypes.Voltage.UIV);
        npt.setMachineIcon(ResourceLocation.tryParse("start_core:nyinsane_plasma_turbine"));
        npt.setRecipeCategoryId(ResourceLocation.tryParse("start_core:plasma_generator"));
        npt.setMultiblock(true);
        assertTrue(CompatGregtechTurbines.supportsTurbineBoost(npt));

        // Default: 0.8x (Unboosted penalty due to missing WS2)
        assertEquals(0.8, CompatGregtechTurbines.getTurbineBoostMultiplier(npt), 1e-6);

        // Passive boost: WS2 Only -> 1.50x (+50%)
        CompatGregtechTurbines.setLubricantBoost(npt, true);
        CompatGregtechTurbines.setCoolantBoost(npt, false);
        assertEquals(1.50, CompatGregtechTurbines.getTurbineBoostMultiplier(npt), 1e-6);

        // Full Active boost: WS2 + BEC-Og -> 3.0x (+200%)
        CompatGregtechTurbines.setCoolantBoost(npt, true);
        assertEquals(3.0, CompatGregtechTurbines.getTurbineBoostMultiplier(npt), 1e-6);
    }

    @Test
    @DisplayName("RFC-006: Rotor Wear Rate and Lifespan Modeling")
    void testRotorWearAndLifespan() {
        ApiModelNode node = createLargeSteamTurbineNode();
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.EV);
        CompatGregtechTurbines.setDynamoTier(node, ApiModelTypes.Voltage.EV);
        node.setRotorPower(100);
        node.setRotorEfficiency(100);
        node.setRotorName("Stainless Steel"); // Durability = 300,000 in CompatGregtechTurbines.Rotors

        // Running at 100% capacity utilization -> 20 damage/sec
        double wearPerSec = CompatGregtechTurbines.calculateRotorWearPerSecond(node);
        assertEquals(20.0, wearPerSec, 1.0);

        // Lifespan = Durability / (20 * 3600)
        double lifespanHours = CompatGregtechTurbines.calculateRotorLifespanHours(node);
        assertTrue(lifespanHours > 0.0 && !Double.isInfinite(lifespanHours));

        // Hourly replacement rate for 2 machines
        node.setMachineCount(2.0);
        double replPerHour = CompatGregtechTurbines.calculateRotorReplacementRatePerHour(node);
        assertEquals((1.0 / lifespanHours) * 2.0, replPerHour, 1e-6);
    }

    @Test
    @DisplayName("RFC-006: Dynamic Max Parallel Pmax Calculation and Auto-fill")
    void testDynamicMaxParallelCalculation() {
        ApiModelNode node = createLargeSteamTurbineNode();
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.EV);
        CompatGregtechTurbines.setDynamoTier(node, ApiModelTypes.Voltage.EV);
        node.setBaseEUt(-512.0); // 512 EU/t per recipe batch

        int pmax = CompatGregtechPower.getMaxParallelCapacity(node);
        assertTrue(pmax >= 1);

        // Auto-calculate parallel tuning
        CompatGregtechTurbines.autoCalculateTurbineParallel(node);
        assertEquals(pmax, node.getParallel());
    }

    @Test
    @DisplayName("RFC-006: Tier and Amperage Cycling Controls (Wheel / Click)")
    void testCyclingControls() {
        ApiModelNode node = createLargeSteamTurbineNode();
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.EV);
        CompatGregtechTurbines.setDynamoTier(node, ApiModelTypes.Voltage.EV);
        CompatGregtechTurbines.setDynamoAmperage(node, 1);

        // Holder tier cycling
        CompatGregtechTurbines.cycleRotorHolderTier(node, 1); // EV -> IV
        assertEquals(ApiModelTypes.Voltage.IV, CompatGregtechTurbines.getRotorHolderTier(node));
        CompatGregtechTurbines.cycleRotorHolderTier(node, -1); // IV -> EV
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getRotorHolderTier(node));

        // Dynamo tier cycling
        CompatGregtechTurbines.cycleDynamoTier(node, 1); // EV -> IV
        assertEquals(ApiModelTypes.Voltage.IV, CompatGregtechTurbines.getDynamoTier(node));
        CompatGregtechTurbines.cycleDynamoTier(node, -1); // IV -> EV
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getDynamoTier(node));

        // Dynamo amperage cycling: 1 -> 2 -> 4 -> 16 -> 64 -> 1
        CompatGregtechTurbines.cycleDynamoAmperage(node, 1);
        assertEquals(2, CompatGregtechTurbines.getDynamoAmperage(node));
        CompatGregtechTurbines.cycleDynamoAmperage(node, 1);
        assertEquals(4, CompatGregtechTurbines.getDynamoAmperage(node));
        CompatGregtechTurbines.cycleDynamoAmperage(node, -1);
        assertEquals(2, CompatGregtechTurbines.getDynamoAmperage(node));
    }

    @Test
    @DisplayName("RFC-006: Turbine Boost Applicability and Cycling")
    void testTurbineBoostApplicability() {
        ApiModelNode steamTurbine = createLargeSteamTurbineNode();
        assertFalse(CompatGregtechTurbines.supportsTurbineBoost(steamTurbine));
        assertEquals(1.0, CompatGregtechTurbines.getTurbineBoostMultiplier(steamTurbine));

        ApiModelNode gasTurbine = new ApiModelNode("gas_turbine", "Large Gas Turbine", 20.0, 4096.0, ApiModelTypes.Voltage.EV);
        gasTurbine.setMachineIcon(ResourceLocation.tryParse("gtceu:large_gas_turbine"));
        gasTurbine.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:gas_turbine"));
        gasTurbine.setMultiblock(true);
        assertFalse(CompatGregtechTurbines.supportsTurbineBoost(gasTurbine));
        assertEquals(1.0, CompatGregtechTurbines.getTurbineBoostMultiplier(gasTurbine));

        ApiModelNode spt = new ApiModelNode("spt", "Supreme Plasma Turbine", 20.0, 98304.0, ApiModelTypes.Voltage.UHV);
        spt.setMachineIcon(ResourceLocation.tryParse("start_core:supreme_plasma_turbine"));
        spt.setRecipeCategoryId(ResourceLocation.tryParse("start_core:plasma_generator"));
        spt.setMultiblock(true);
        assertTrue(CompatGregtechTurbines.supportsTurbineBoost(spt));
        assertEquals(0.9, CompatGregtechTurbines.getTurbineBoostMultiplier(spt), 1e-6);

        // Test cycleTurbineBoost for SPT: Unboosted (0.9x) -> Passive (1.25x) -> Full (2.0x) -> Unboosted (0.9x)
        CompatGregtechTurbines.cycleTurbineBoost(spt, 1);
        assertTrue(CompatGregtechTurbines.isLubricantBoost(spt));
        assertFalse(CompatGregtechTurbines.isCoolantBoost(spt));
        assertEquals(1.25, CompatGregtechTurbines.getTurbineBoostMultiplier(spt), 1e-6);

        CompatGregtechTurbines.cycleTurbineBoost(spt, 1);
        assertTrue(CompatGregtechTurbines.isLubricantBoost(spt));
        assertTrue(CompatGregtechTurbines.isCoolantBoost(spt));
        assertEquals(2.0, CompatGregtechTurbines.getTurbineBoostMultiplier(spt), 1e-6);

        CompatGregtechTurbines.cycleTurbineBoost(spt, 1);
        assertFalse(CompatGregtechTurbines.isLubricantBoost(spt));
        assertFalse(CompatGregtechTurbines.isCoolantBoost(spt));
        assertEquals(0.9, CompatGregtechTurbines.getTurbineBoostMultiplier(spt), 1e-6);
    }

    @Test
    @DisplayName("RFC-006: Star Technology Turbine ID Variants Base Tier and Production Deduction")
    void testStarTechnologyTurbineIdDeduction() {
        ApiModelNode starSteam = new ApiModelNode("star_steam", "Large Steam Turbine", 20.0, 1024.0, ApiModelTypes.Voltage.HV);
        starSteam.setMachineIcon(ResourceLocation.tryParse("gtceu:steam_large_turbine"));
        starSteam.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:steam_turbine"));
        starSteam.setMultiblock(true);
        assertEquals(ApiModelTypes.Voltage.HV, CompatGregtechTurbines.getTurbineBaseTier(starSteam));
        assertEquals(1024.0, CompatGregtechTurbines.getTurbineBaseProduction(starSteam), 0.001);

        // Holder cycling on Star Technology Steam Turbine: HV -> EV -> IV -> ... -> MAX -> HV
        CompatGregtechTurbines.cycleRotorHolderTier(starSteam, 1); // HV -> EV
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getRotorHolderTier(starSteam));
        CompatGregtechTurbines.cycleRotorHolderTier(starSteam, -1); // EV -> HV
        assertEquals(ApiModelTypes.Voltage.HV, CompatGregtechTurbines.getRotorHolderTier(starSteam));
        CompatGregtechTurbines.cycleRotorHolderTier(starSteam, -1); // HV -> MAX
        assertEquals(ApiModelTypes.Voltage.MAX, CompatGregtechTurbines.getRotorHolderTier(starSteam));
        CompatGregtechTurbines.cycleRotorHolderTier(starSteam, 1); // MAX -> HV
        assertEquals(ApiModelTypes.Voltage.HV, CompatGregtechTurbines.getRotorHolderTier(starSteam));

        // Dynamo cycling: LV -> MV -> HV -> EV -> ... -> MAX -> LV
        CompatGregtechTurbines.setDynamoTier(starSteam, ApiModelTypes.Voltage.HV);
        CompatGregtechTurbines.cycleDynamoTier(starSteam, 1); // HV -> EV
        CompatGregtechTurbines.cycleDynamoTier(starSteam, 1); // EV -> IV
        assertEquals(ApiModelTypes.Voltage.IV, CompatGregtechTurbines.getDynamoTier(starSteam));
    }

    @Test
    @DisplayName("RFC-006: Dynamo Bottleneck Detection and Pmax Limitation")
    void testDynamoBottleneckDetection() {
        ApiModelNode node = createLargeSteamTurbineNode();
        // Set Large Steam Turbine with Enderium Rotor (300% power)
        node.setRotorName("Enderium Turbine Rotor");
        node.setRotorPower(300);
        node.setBaseEUt(32.0); // 32 EU/t per recipe batch

        // Holder: HV (Base 1024 EU/t * 300% power = 3072 EU/t -> 96 parallels)
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.HV);
        assertEquals(3072.0, CompatGregtechTurbines.getRotorHolderCapacity(node), 0.001);
        assertEquals(96, CompatGregtechTurbines.getRotorHolderMaxParallel(node));

        // Dynamo: LV 1A (32 EU/t -> 1 parallel). Bottlenecked!
        CompatGregtechTurbines.setDynamoTier(node, ApiModelTypes.Voltage.LV);
        CompatGregtechTurbines.setDynamoAmperage(node, 1);
        assertTrue(CompatGregtechTurbines.isDynamoBottleneck(node));
        assertEquals(1, CompatGregtechPower.getMaxParallelCapacity(node));

        // Dynamo: MV 1A (128 EU/t -> 4 parallels). Bottlenecked!
        CompatGregtechTurbines.setDynamoTier(node, ApiModelTypes.Voltage.MV);
        CompatGregtechTurbines.setDynamoAmperage(node, 1);
        assertTrue(CompatGregtechTurbines.isDynamoBottleneck(node));
        assertEquals(4, CompatGregtechPower.getMaxParallelCapacity(node));

        // Dynamo: EV 1A (2048 EU/t -> 64 parallels). Bottlenecked!
        CompatGregtechTurbines.setDynamoTier(node, ApiModelTypes.Voltage.EV);
        CompatGregtechTurbines.setDynamoAmperage(node, 1);
        assertTrue(CompatGregtechTurbines.isDynamoBottleneck(node));
        assertEquals(64, CompatGregtechPower.getMaxParallelCapacity(node));

        // Dynamo: EV 2A (4096 EU/t >= 3072 EU/t). NOT bottlenecked! Full 96 parallels achieved.
        CompatGregtechTurbines.setDynamoAmperage(node, 2);
        assertFalse(CompatGregtechTurbines.isDynamoBottleneck(node));
        assertEquals(96, CompatGregtechPower.getMaxParallelCapacity(node));
    }

    @Test
    @DisplayName("Verify minimum rotor holder tier clamping per turbine type")
    void testMinimumRotorHolderTierClamping() {
        // 1. Large Steam Turbine (Base: HV)
        ApiModelNode steamNode = createLargeSteamTurbineNode();
        steamNode.setTargetTier(ApiModelTypes.Voltage.ULV);
        assertEquals(ApiModelTypes.Voltage.HV, CompatGregtechTurbines.getRotorHolderTier(steamNode), "Steam turbine must start at minimum HV");
        CompatGregtechTurbines.setRotorHolderTier(steamNode, ApiModelTypes.Voltage.LV);
        assertEquals(ApiModelTypes.Voltage.HV, CompatGregtechTurbines.getRotorHolderTier(steamNode), "Setting LV must clamp to HV");

        // 2. Large Gas Turbine (Base: EV)
        ApiModelNode gasNode = new ApiModelNode("gas_turbine", "Large Gas Turbine", 20.0, 4096.0, ApiModelTypes.Voltage.ULV);
        gasNode.setMachineIcon(ResourceLocation.tryParse("gtceu:large_gas_turbine"));
        gasNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:gas_turbine"));
        gasNode.setMultiblock(true);
        gasNode.setTargetTier(ApiModelTypes.Voltage.ULV);
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getRotorHolderTier(gasNode), "Gas turbine must start at minimum EV");
        CompatGregtechTurbines.setRotorHolderTier(gasNode, ApiModelTypes.Voltage.HV);
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getRotorHolderTier(gasNode), "Setting HV must clamp to EV");

        // 3. Large Plasma Turbine / Plasma Generator (Base: IV)
        ApiModelNode plasmaNode = new ApiModelNode("plasma_turbine", "Large Plasma Turbine", 20.0, 16384.0, ApiModelTypes.Voltage.ULV);
        plasmaNode.setMachineIcon(ResourceLocation.tryParse("gtceu:large_plasma_turbine"));
        plasmaNode.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:plasma_generator"));
        plasmaNode.setMultiblock(true);
        plasmaNode.setTargetTier(ApiModelTypes.Voltage.ULV);
        assertEquals(ApiModelTypes.Voltage.IV, CompatGregtechTurbines.getRotorHolderTier(plasmaNode), "Plasma turbine must start at minimum IV");
        CompatGregtechTurbines.setRotorHolderTier(plasmaNode, ApiModelTypes.Voltage.EV);
        assertEquals(ApiModelTypes.Voltage.IV, CompatGregtechTurbines.getRotorHolderTier(plasmaNode), "Setting EV must clamp to IV");
    }

    @Test
    @DisplayName("RFC-006: Plasma Turbine Holder Efficiency Bonus (Base: IV)")
    void testPlasmaTurbineHolderBonus() {
        ApiModelNode node = new ApiModelNode("plasma_turbine", "Plasma Generator", 20.0, 16384.0, ApiModelTypes.Voltage.IV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:plasma_generator"));
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:plasma_generator"));
        node.setMultiblock(true);
        node.setGenerator(true);

        assertEquals(ApiModelTypes.Voltage.IV, CompatGregtechTurbines.getTurbineBaseTier(node));

        // IV Holder -> +0%
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.IV);
        assertEquals(0, CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node));
        assertEquals(100, CompatGregtechTurbines.getTotalTurbineEfficiency(node));

        // LuV Holder (1 tier above IV) -> +10%
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.LuV);
        assertEquals(10, CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node));
        assertEquals(110, CompatGregtechTurbines.getTotalTurbineEfficiency(node));

        // UV Holder (3 tiers above IV) -> +30%
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.UV);
        assertEquals(30, CompatGregtechTurbines.getTurbineHolderEfficiencyBonus(node));
        assertEquals(130, CompatGregtechTurbines.getTotalTurbineEfficiency(node));
    }

    @Test
    @DisplayName("Verify rotor holder tier and node target tier bidirectional synchronization")
    void testRotorHolderTierAndNodeTargetTierBidirectionalSync() {
        ResourceLocation gasTurbineId = ResourceLocation.tryParse("gtceu:gas_large_turbine");
        ApiModelNode node = ApiModelNode.create(gasTurbineId, "Gas Turbine (Benzene)", 1.0, 4096.0, ApiModelTypes.Voltage.EV);
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:gas_turbine_fuels"));
        node.setMultiblock(true);
        node.setMachineIcon(gasTurbineId);

        // Default: EV (base tier of Large Gas Turbine)
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getRotorHolderTier(node));
        assertEquals(ApiModelTypes.Voltage.EV, node.getTargetTier());

        // Internal panel change: Set holder to IV -> targetTier automatically syncs to IV
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.IV);
        assertEquals(ApiModelTypes.Voltage.IV, CompatGregtechTurbines.getRotorHolderTier(node));
        assertEquals(ApiModelTypes.Voltage.IV, node.getTargetTier());

        // ClientGuiNode level tier change simulation
        com.gtceu.calcboard.ClientGuiNode widget = new com.gtceu.calcboard.ClientGuiNode(node);
        assertTrue(widget.changeTier(1)); // IV -> LuV
        assertEquals(ApiModelTypes.Voltage.LuV, node.getTargetTier());
        assertEquals(ApiModelTypes.Voltage.LuV, CompatGregtechTurbines.getRotorHolderTier(node));

        // Step down to base tier EV
        assertTrue(widget.changeTier(-1)); // LuV -> IV
        assertEquals(ApiModelTypes.Voltage.IV, node.getTargetTier());
        assertEquals(ApiModelTypes.Voltage.IV, CompatGregtechTurbines.getRotorHolderTier(node));

        assertTrue(widget.changeTier(-1)); // IV -> EV
        assertEquals(ApiModelTypes.Voltage.EV, node.getTargetTier());
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getRotorHolderTier(node));

        // Below base tier (EV) must be prevented for Large Gas Turbine
        assertFalse(widget.changeTier(-1)); // EV -> MV prohibited
        assertEquals(ApiModelTypes.Voltage.EV, node.getTargetTier());
        assertEquals(ApiModelTypes.Voltage.EV, CompatGregtechTurbines.getRotorHolderTier(node));
    }

    @Test
    @DisplayName("Verify Large Plasma Turbine (LPT) with ZPM Holder and Prismalium Rotor calculates 512x parallel")
    void testLargePlasmaTurbineParallelAndConsumptionDiscrepancy() {
        ApiModelNode node = new ApiModelNode("lpt", "Large Plasma Turbine", 116.0, 2048.0, ApiModelTypes.Voltage.IV);
        node.setGenerator(true);
        node.setMultiblock(true);
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:plasma_generator"));
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:plasma_large_turbine"));
        node.getAvailableWorkstations().addAll(java.util.List.of(
                ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine"),
                ResourceLocation.tryParse("gtceu:supreme_plasma_turbine"),
                ResourceLocation.tryParse("gtceu:plasma_large_turbine")
        ));
        node.setBaseEUt(2048.0);
        node.setTargetTier(ApiModelTypes.Voltage.ZPM);
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.ZPM);
        CompatGregtechTurbines.setDynamoTier(node, ApiModelTypes.Voltage.ZPM);
        CompatGregtechTurbines.setDynamoAmperage(node, 16);
        node.setRotorPower(1600);
        node.setRotorEfficiency(260);
        node.setRotorName("Prismalium");
        node.addInput(com.gtceu.calcboard.ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:argon_plasma"), "Argon Plasma", 5, 1.0f));

        double cap = CompatGregtechTurbines.getGeneratorMaxEUt(node);
        assertEquals(1048576.0, cap, 0.001, "LPT with ZPM holder and 1600% power must have 1,048,576 EU/t capacity");

        int pmax = CompatGregtechPower.getMaxParallelCapacity(node);
        assertEquals(512, pmax, "Max parallel capacity must be exactly 512, not inflated by any multiplier");

        CompatGregtechTurbines.autoCalculateTurbineParallel(node);
        assertEquals(512, node.getParallel(), "Auto-calculated parallel must be 512");
        assertEquals(512, node.getTotalParallel(), "Total parallel must be 512");

        node.setMachineCount(34.6);
        double singleGen = CompatGregtechPower.computeSingleMachinePower(node);
        assertEquals(1048576.0, singleGen, 1.0, "Single turbine power output must be 1,048,576 EU/t");

        double totalGen = node.getTotalEUt();
        assertEquals(36280729.6, totalGen, 1000.0, "Total array generation must match ~36.28M EU/t");

        var rates = node.calculateInputRates();
        assertFalse(rates.isEmpty());
        double totalRatePerTick = rates.values().iterator().next() / 20.0;
        assertTrue(totalRatePerTick < 300.0, "Fluid consumption for 34.6 machines must not be in buckets/t: was " + totalRatePerTick + " mB/t");
    }

    @Test
    @DisplayName("Switching machine from NPT to LPT must recalculate parallel and reset fluid consumption")
    void testMachineSwitchFromNptToLptRecalculatesParallelAndRates() {
        ApiModelNode node = new ApiModelNode("plasma_node", "Nyinsane Plasma Turbine", 116.0, 2048.0, ApiModelTypes.Voltage.IV);
        node.setGenerator(true);
        node.setMultiblock(true);
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:plasma_generator"));
        ResourceLocation nptWs = ResourceLocation.tryParse("gtceu:nyinsane_plasma_turbine");
        ResourceLocation lptWs = ResourceLocation.tryParse("gtceu:plasma_large_turbine");

        node.setMachineIcon(nptWs);
        node.getAvailableWorkstations().addAll(java.util.List.of(nptWs, lptWs));
        node.setBaseEUt(2048.0);
        node.setTargetTier(ApiModelTypes.Voltage.ZPM);
        CompatGregtechTurbines.setRotorHolderTier(node, ApiModelTypes.Voltage.ZPM);
        CompatGregtechTurbines.setDynamoTier(node, ApiModelTypes.Voltage.UV);
        CompatGregtechTurbines.setDynamoAmperage(node, 256);
        node.setRotorPower(1600);
        node.setRotorEfficiency(260);
        node.setRotorName("Prismalium");
        node.addInput(com.gtceu.calcboard.ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:argon_plasma"), "Argon Plasma", 5, 1.0f));

        CompatGregtechTurbines.autoCalculateTurbineParallel(node);
        assertEquals(6144, node.getParallel(), "NPT must calculate 6144 parallel");
        assertEquals(6144, node.getTotalParallel());

        node.setMachineIcon(lptWs);
        assertEquals(16, CompatGregtechTurbines.getDynamoAmperage(node), "Switching to normal turbine must clamp dynamo amperage to 16A");
        assertEquals(512, node.getParallel(), "Switching to LPT must auto-tune parallel to 512");
        assertEquals(512, node.getTotalParallel(), "Total parallel must drop from 6144 to 512");

        node.setMachineCount(34.6);
        double singleGen = CompatGregtechPower.computeSingleMachinePower(node);
        assertEquals(1048576.0, singleGen, 1.0, "LPT single power must be 1,048,576 EU/t");

        var rates = node.calculateInputRates();
        assertFalse(rates.isEmpty());
        double totalRatePerTick = rates.values().iterator().next() / 20.0;
        assertTrue(totalRatePerTick < 300.0, "Fluid rate must normalize to ~222 mB/t, got " + totalRatePerTick);
    }

    @Test
    @DisplayName("Normal turbines cap dynamo amperage at 16A while laser-capable turbines support 256A-4096A")
    void testNormalAndLaserTurbineDynamoAmperageLimits() {
        ApiModelNode normalTurbine = new ApiModelNode("lgt", "Large Gas Turbine", 20.0, 32.0, ApiModelTypes.Voltage.EV);
        normalTurbine.setGenerator(true);
        normalTurbine.setMultiblock(true);
        normalTurbine.setMachineIcon(ResourceLocation.tryParse("gtceu:large_gas_turbine"));

        CompatGregtechTurbines.setDynamoAmperage(normalTurbine, 16);
        assertEquals(16, CompatGregtechTurbines.getDynamoAmperage(normalTurbine));

        CompatGregtechTurbines.cycleDynamoAmperage(normalTurbine, 1);
        assertEquals(1, CompatGregtechTurbines.getDynamoAmperage(normalTurbine), "Normal turbine must wrap 16A -> 1A and never allow 64A");

        CompatGregtechTurbines.setDynamoAmperage(normalTurbine, 64);
        assertEquals(16, CompatGregtechTurbines.getDynamoAmperage(normalTurbine), "Normal turbine must clamp 64A down to 16A");

        ApiModelNode laserTurbine = new ApiModelNode("spt", "Supreme Plasma Turbine", 20.0, 2048.0, ApiModelTypes.Voltage.UHV);
        laserTurbine.setGenerator(true);
        laserTurbine.setMultiblock(true);
        laserTurbine.setMachineIcon(ResourceLocation.tryParse("gtceu:supreme_plasma_turbine"));

        CompatGregtechTurbines.setDynamoAmperage(laserTurbine, 16);
        CompatGregtechTurbines.cycleDynamoAmperage(laserTurbine, 1);
        assertEquals(256, CompatGregtechTurbines.getDynamoAmperage(laserTurbine), "Laser-capable turbine must jump 16A -> 256A (skipping 64A substation hatch)");

        CompatGregtechTurbines.cycleDynamoAmperage(laserTurbine, 1);
        assertEquals(1024, CompatGregtechTurbines.getDynamoAmperage(laserTurbine));

        CompatGregtechTurbines.cycleDynamoAmperage(laserTurbine, 1);
        assertEquals(4096, CompatGregtechTurbines.getDynamoAmperage(laserTurbine));

        CompatGregtechTurbines.cycleDynamoAmperage(laserTurbine, 1);
        assertEquals(1, CompatGregtechTurbines.getDynamoAmperage(laserTurbine), "Laser-capable turbine must wrap 4096A -> 1A");
    }
}
