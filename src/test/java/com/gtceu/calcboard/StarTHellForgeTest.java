package com.gtceu.calcboard;

import com.gtceu.calcboard.CompatStart.HellForge.HeatingFluid;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class StarTHellForgeTest {

    private static final ResourceLocation HELLFORGE_RECIPE_TYPE = ResourceLocation.tryParse("gtceu:hellforge");
    private static final ResourceLocation HELLFORGE_MACHINE_ID = ResourceLocation.tryParse("start_core:hellforge");
    private static final ResourceLocation BOOSTED_HELLFORGE_MACHINE_ID = ResourceLocation.tryParse("start_core:fornaxs_infernal_rotary_engine");

    @BeforeEach
    public void setup() {
        ApiMods.init();
        com.gtceu.calcboard.TestMultiblockFixtures.initTestEnvironmentDefaults();
        com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().ensureFastLoaded();
    }

    private ApiModelNode createHellForgeNode(ResourceLocation machineId, int requiredTempMK) {
        ApiModelNode node = ApiModelNode.create("hellforge_gravi_star", 60.0, 30720.0, ApiModelTypes.Voltage.LuV);
        node.setMultiblock(true);
        node.setMachineIcon(machineId);
        node.setRecipeCategoryId(HELLFORGE_RECIPE_TYPE);
        node.setAvailableWorkstations(List.of(HELLFORGE_MACHINE_ID, BOOSTED_HELLFORGE_MACHINE_ID));
        node.setRecipeTemperature(requiredTempMK);
        node.getProperties().set(CompatGregtech.Properties.EBF_TEMPERATURE, requiredTempMK);
        node.setTargetTier(ApiModelTypes.Voltage.UHV);
        node.addAddon(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch(
                "gtceu:uhv_energy_input_hatch",
                "UHV Energy Hatch",
                "UHV 2A",
                ResourceLocation.tryParse("gtceu:uhv_energy_input_hatch"),
                ApiModelTypes.Voltage.UHV,
                2,
                false,
                false,
                false
        ));
        CompatGregtechMachines.Lifecycle.ensureDefaultMachineTraits(node, machineId);
        CompatStart.HellForge.ensureDefaultHeat(node);
        return node;
    }

    @Test
    public void testHellForgeExcludesCoilsCompletely() {
        ApiModelNode node = createHellForgeNode(HELLFORGE_MACHINE_ID, 1800);

        assertTrue(CompatStart.HellForge.isHellForge(node));
        assertFalse(node.canUseCoils());
        assertEquals(0, CompatGregtechHardware.Coils.getInstalledCoilTemperature(node));

        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
        assertNotNull(adapter);
        assertEquals("start_core", adapter.getModId());
        assertFalse(adapter.canUseCoils(node));
        assertFalse(adapter.getApplicableAddonCategories(node).contains(ApiCatalogAddon.Category.COIL));
        assertFalse(ApiCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId()).getActiveCategoriesForNode(node).contains(ApiCatalogAddon.Category.COIL));

        var coil = CompatGregtechHardware.Coils.getCoilForTemperature(1800);
        CompatGregtechHardware.Coils.installCoil(node, coil);
        assertNull(CompatGregtechHardware.Coils.getInstalledCoil(node));
        assertEquals(1800, CompatStart.HellForge.getOperatingTemperature(node));
    }

    @Test
    public void testInfernalParallelScalingBy450MKIncrements() {
        ApiModelNode node = createHellForgeNode(HELLFORGE_MACHINE_ID, 1800);

        assertEquals(1800, CompatStart.HellForge.getOperatingTemperature(node));
        assertEquals(HeatingFluid.EMBERHEART_NECTAR, CompatStart.HellForge.getSelectedFluid(node));
        assertEquals(1, CompatStart.HellForge.computeInfernalParallel(node));
        assertEquals(1, node.getTotalParallel());
        assertTrue(node.isOperational());

        double baseTotalEUtAt1800 = node.getEffectiveTotalEUt();
        double baseDurationAt1800 = node.getEffectiveDurationSeconds();

        CompatStart.HellForge.setOperatingTemperature(node, 2250);
        assertEquals(2, CompatStart.HellForge.computeInfernalParallel(node));
        assertEquals(2, node.getTotalParallel());
        assertEquals(baseTotalEUtAt1800, node.getEffectiveTotalEUt(), 0.01);
        assertEquals(baseDurationAt1800, node.getEffectiveDurationSeconds(), 0.001);

        CompatStart.HellForge.setOperatingTemperature(node, 2700);
        assertEquals(4, CompatStart.HellForge.computeInfernalParallel(node));
        assertEquals(4, node.getTotalParallel());

        CompatStart.HellForge.setOperatingTemperature(node, 3150);
        assertEquals(8, CompatStart.HellForge.computeInfernalParallel(node));
        assertEquals(8, node.getTotalParallel());

        CompatStart.HellForge.setOperatingTemperature(node, 3600);
        assertEquals(16, CompatStart.HellForge.computeInfernalParallel(node));
        assertEquals(16, node.getTotalParallel());

        CompatStart.HellForge.setOperatingTemperature(node, 4050);
        assertEquals(32, CompatStart.HellForge.computeInfernalParallel(node));
        assertEquals(32, node.getTotalParallel());
    }

    @Test
    public void testInsufficientCrucibleHeatValidationAndBadge() {
        ApiModelNode node = createHellForgeNode(HELLFORGE_MACHINE_ID, 1800);

        CompatStart.HellForge.setOperatingTemperature(node, 900);
        assertEquals(900, CompatStart.HellForge.getOperatingTemperature(node));
        assertFalse(node.isOperational());

        List<ApiModelProps.Badge> deficitBadges = ApiModelProps.Badges.getBadgesForNode(node, null);
        assertTrue(deficitBadges.stream().noneMatch(b -> b.text().startsWith("♨")));
        ApiModelProps.Badge heatBadge = deficitBadges.stream()
                .filter(b -> b.text().startsWith("🔥"))
                .findFirst()
                .orElseThrow();
        assertTrue(heatBadge.isWarning());
        assertEquals("🔥 ⚠ 900MK", heatBadge.text());

        heatBadge.onClick().run();
        assertEquals(1350, CompatStart.HellForge.getOperatingTemperature(node));
        assertFalse(node.isOperational());

        CompatStart.HellForge.cycleTemperature(node, 1);
        assertEquals(1800, CompatStart.HellForge.getOperatingTemperature(node));
        assertTrue(node.isOperational());

        List<ApiModelProps.Badge> validBadges = ApiModelProps.Badges.getBadgesForNode(node, null);
        ApiModelProps.Badge validHeatBadge = validBadges.stream()
                .filter(b -> b.text().startsWith("🔥"))
                .findFirst()
                .orElseThrow();
        assertFalse(validHeatBadge.isWarning());
        assertEquals("🔥 1,800MK", validHeatBadge.text());
    }

    @Test
    public void testFornaxInfernalRotaryEngineCombinesThroughputBoostingAndInfernalParallel() {
        ApiModelNode node = createHellForgeNode(BOOSTED_HELLFORGE_MACHINE_ID, 1800);

        assertTrue(CompatStart.HellForge.isHellForge(node));
        assertFalse(node.canUseCoils());
        assertEquals(4, node.getTotalParallel());

        CompatStart.HellForge.setOperatingTemperature(node, 2700);
        assertEquals(4, CompatStart.HellForge.computeInfernalParallel(node));
        assertEquals(16, node.getTotalParallel());
    }
}
