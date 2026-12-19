package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class CoilAndReflectorHardwareGatingTest {

    @BeforeAll
    public static void setup() {
        com.gtceu.calcboard.ApiMods.init();
    }

    @Test
    @DisplayName("Verify standard heating coil catalog ordering and temperature progression")
    void testStandardCoilCatalog() {
        List<ApiCatalogAddon> coils = CompatGregtechHardware.Coils.getStandardCoils();
        assertEquals(8, coils.size());

        int[] expectedTemps = {1800, 2700, 3600, 4500, 5400, 7200, 9001, 10800};
        for (int i = 0; i < coils.size(); i++) {
            assertTrue(coils.get(i) instanceof CompatGregtechAddons.Coil);
            CompatGregtechAddons.Coil coil = (CompatGregtechAddons.Coil) coils.get(i);
            assertEquals(expectedTemps[i], coil.getCoilTemperature());
            assertEquals(ApiCatalogAddon.Category.COIL, coil.getCategory());
        }
    }

    @Test
    @DisplayName("Verify resolution of lowest compliant coil for given temperature requirement")
    void testLowestCompliantCoilResolution() {
        // Under 1800K -> Cupronickel (1800K)
        ApiCatalogAddon c1 = CompatGregtechHardware.Coils.getCoilForTemperature(1200);
        assertNotNull(c1);
        assertEquals(1800, ((CompatGregtechAddons.Coil) c1).getCoilTemperature());

        // 2500K -> Kanthal (2700K)
        ApiCatalogAddon c2 = CompatGregtechHardware.Coils.getCoilForTemperature(2500);
        assertNotNull(c2);
        assertEquals(2700, ((CompatGregtechAddons.Coil) c2).getCoilTemperature());

        // 3000K -> Nichrome (3600K)
        ApiCatalogAddon c3 = CompatGregtechHardware.Coils.getCoilForTemperature(3000);
        assertNotNull(c3);
        assertEquals(3600, ((CompatGregtechAddons.Coil) c3).getCoilTemperature());

        // 4500K exact -> RTM (4500K)
        ApiCatalogAddon c4 = CompatGregtechHardware.Coils.getCoilForTemperature(4500);
        assertNotNull(c4);
        assertEquals(4500, ((CompatGregtechAddons.Coil) c4).getCoilTemperature());

        // 6000K -> Naquadah (7200K)
        ApiCatalogAddon c5 = CompatGregtechHardware.Coils.getCoilForTemperature(6000);
        assertNotNull(c5);
        assertEquals(7200, ((CompatGregtechAddons.Coil) c5).getCoilTemperature());

        // 8000K -> Trinium (9001K)
        ApiCatalogAddon c6 = CompatGregtechHardware.Coils.getCoilForTemperature(8000);
        assertNotNull(c6);
        assertEquals(9001, ((CompatGregtechAddons.Coil) c6).getCoilTemperature());

        // 10000K -> Tritanium (10800K)
        ApiCatalogAddon c7 = CompatGregtechHardware.Coils.getCoilForTemperature(10000);
        assertNotNull(c7);
        assertEquals(10800, ((CompatGregtechAddons.Coil) c7).getCoilTemperature());
    }

    @Test
    @DisplayName("Verify coil installation and cycling on multiblock recipe nodes")
    void testCoilInstallationAndCycling() {
        ApiModelNode ebf = ApiModelNode.create("Electric Blast Furnace", 20, 120, ApiModelTypes.Voltage.MV);
        ebf.setMultiblock(true);
        ebf.setMachineIcon(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));

        // Default EBF without explicit addon has base Cupronickel 1800K
        assertEquals(1800, CompatGregtechHardware.Coils.getInstalledCoilTemperature(ebf));

        // Install Nichrome (3600K)
        ApiCatalogAddon nichrome = CompatGregtechHardware.Coils.getCoilForTemperature(3600);
        CompatGregtechHardware.Coils.installCoil(ebf, nichrome);
        assertEquals(3600, CompatGregtechHardware.Coils.getInstalledCoilTemperature(ebf));
        assertEquals(1, ebf.getAddons().stream().filter(a -> a.getCategory() == ApiCatalogAddon.Category.COIL).count());

        // Cycle coil -> Next is RTM (4500K)
        CompatGregtechHardware.Coils.cycleCoil(ebf);
        assertEquals(4500, CompatGregtechHardware.Coils.getInstalledCoilTemperature(ebf));

        // Cycle repeatedly through all coils
        CompatGregtechHardware.Coils.cycleCoil(ebf); // 5400 HSS-G
        assertEquals(5400, CompatGregtechHardware.Coils.getInstalledCoilTemperature(ebf));
        CompatGregtechHardware.Coils.cycleCoil(ebf); // 7200 Naquadah
        assertEquals(7200, CompatGregtechHardware.Coils.getInstalledCoilTemperature(ebf));
        CompatGregtechHardware.Coils.cycleCoil(ebf); // 9001 Trinium
        assertEquals(9001, CompatGregtechHardware.Coils.getInstalledCoilTemperature(ebf));
        CompatGregtechHardware.Coils.cycleCoil(ebf); // 10800 Tritanium
        assertEquals(10800, CompatGregtechHardware.Coils.getInstalledCoilTemperature(ebf));
        CompatGregtechHardware.Coils.cycleCoil(ebf); // Wraps around to 1800 Cupronickel
        assertEquals(1800, CompatGregtechHardware.Coils.getInstalledCoilTemperature(ebf));
    }

    @Test
    @DisplayName("Verify coil installation and cycling invalidates cached overclock calculations")
    void testCoilInstallationInvalidatesOverclockCache() {
        ApiModelNode ebf = ApiModelNode.create("Electric Blast Furnace", 20, 120, ApiModelTypes.Voltage.HV);
        ebf.setMultiblock(true);
        ebf.setMachineIcon(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        ebf.setRecipeTemperature(1800);
        ebf.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch(
                "gtceu:hv_energy_hatch", "HV Energy Hatch", "", ResourceLocation.tryParse("gtceu:hv_energy_hatch"), ApiModelTypes.Voltage.HV, 1, false, false, false));

        CompatGregtechHardware.Coils.installCoil(ebf, CompatGregtechHardware.Coils.getCoilForTemperature(1800));
        double initialEUt = ebf.getSingleMachineEUt();
        assertEquals(initialEUt, ebf.getOverclockResult().eut(), 0.001);

        ApiCatalogAddon nichrome = CompatGregtechHardware.Coils.getCoilForTemperature(3600);
        CompatGregtechHardware.Coils.installCoil(ebf, nichrome);

        double updatedEUt = ebf.getSingleMachineEUt();
        assertTrue(updatedEUt < initialEUt, "EU/t must decrease with higher coil temperature");
        assertEquals(updatedEUt, ebf.getOverclockResult().eut(), 0.001);
    }

    @Test
    @DisplayName("Verify Nuclear Fuel Factory speed modifier updates on coil cycling")
    void testNuclearFuelFactoryCoilCyclingUpdatesDuration() {
        ApiModelNode nff = ApiModelNode.create("Nuclear Fuel Factory", 20, 1920, ApiModelTypes.Voltage.EV);
        nff.setMultiblock(true);
        nff.setMachineIcon(ResourceLocation.tryParse("gtceu:nuclear_fuel_factory"));

        CompatGregtechHardware.Coils.installCoil(nff, CompatGregtechHardware.Coils.getCoilForTemperature(1800));
        double initialDuration = nff.getEffectiveDurationSeconds();
        assertEquals(initialDuration, nff.getOverclockResult().durationTicks() / 20.0, 0.001);

        CompatGregtechHardware.Coils.installCoil(nff, CompatGregtechHardware.Coils.getCoilForTemperature(2700));
        double kanthalDuration = nff.getEffectiveDurationSeconds();
        assertTrue(kanthalDuration < initialDuration, "Duration must decrease with Kanthal coil");

        CompatGregtechHardware.Coils.cycleCoil(nff);
        double nichromeDuration = nff.getEffectiveDurationSeconds();
        assertTrue(nichromeDuration < kanthalDuration, "Duration must decrease with Nichrome coil");
    }

    @Test
    @DisplayName("Verify reflector installation and cycling on fusion reactor nodes")
    void testReflectorCatalogAndCycling() {
        ApiModelNode fusion = ApiModelNode.create("Fusion Mk2", 30, 32768, ApiModelTypes.Voltage.ZPM);
        fusion.setMultiblock(true);
        fusion.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:fusion_reactor"));
        fusion.setEuToStart(320_000_000L);

        assertEquals(0, fusion.getInstalledReflectorTier());

        // Install Tier 2 reflector
        CompatGregtechHardware.Reflectors.installReflector(fusion, 2);
        assertEquals(2, fusion.getInstalledReflectorTier());

        // Cycle reflector (2 -> 3 -> 4 -> 5 -> 0 -> 1 -> 2)
        CompatGregtechHardware.Reflectors.cycleReflector(fusion);
        assertEquals(3, fusion.getInstalledReflectorTier());

        CompatGregtechHardware.Reflectors.cycleReflector(fusion);
        assertEquals(4, fusion.getInstalledReflectorTier());

        CompatGregtechHardware.Reflectors.cycleReflector(fusion);
        assertEquals(5, fusion.getInstalledReflectorTier());

        CompatGregtechHardware.Reflectors.cycleReflector(fusion);
        assertEquals(0, fusion.getInstalledReflectorTier());

        CompatGregtechHardware.Reflectors.cycleReflector(fusion);
        assertEquals(1, fusion.getInstalledReflectorTier());
    }

    @Test
    @DisplayName("Verify CompatGregtechMachines.Validator validates coil temperature requirements")
    void testGTNodeValidatorCoilTemperatureGating() {
        ApiModelNode tungsten = ApiModelNode.create("Hot Tungsten Ingot", 100, 1920, ApiModelTypes.Voltage.EV);
        tungsten.setMultiblock(true);
        tungsten.setMachineIcon(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        tungsten.getProperties().set(com.gtceu.calcboard.CompatGregtech.Properties.EBF_TEMPERATURE, 3000); // Requires 3000K
        tungsten.getAddons().add(new com.gtceu.calcboard.CompatGregtechAddons.EnergyHatch(
                "gtceu:ev_energy_hatch", "EV Energy Hatch", "", ResourceLocation.tryParse("gtceu:ev_energy_hatch"), ApiModelTypes.Voltage.EV, 1, false, false, false));

        // Installed: Cupronickel (1800K) -> Deficit!
        CompatGregtechHardware.Coils.installCoil(tungsten, CompatGregtechHardware.Coils.getCoilForTemperature(1800));
        List<Component> warnings = new ArrayList<>();
        boolean valid = CompatGregtechMachines.Validator.validateNode(tungsten, null, warnings);

        assertFalse(valid);
        assertFalse(warnings.isEmpty());
        assertTrue(warnings.stream().anyMatch(w -> w.getString().contains("coil_temp_deficit") || w.getString().contains("1,800") || w.getString().contains("1800")));

        // Upgrade to Nichrome (3600K >= 3000K) -> Valid!
        CompatGregtechHardware.Coils.installCoil(tungsten, CompatGregtechHardware.Coils.getCoilForTemperature(3600));
        warnings.clear();
        boolean validAfterUpgrade = CompatGregtechMachines.Validator.validateNode(tungsten, null, warnings);

        assertTrue(validAfterUpgrade);
        assertTrue(warnings.isEmpty());
    }

    @Test
    @DisplayName("Verify declarative Heating Coil badge provider reflects temperature compliance")
    void testHeatingCoilBadgeProvider() {
        ApiModelNode titanium = ApiModelNode.create("Hot Titanium Ingot", 60, 480, ApiModelTypes.Voltage.HV);
        titanium.setMultiblock(true);
        titanium.setMachineIcon(ResourceLocation.tryParse("gtceu:electric_blast_furnace"));
        titanium.getProperties().set(com.gtceu.calcboard.CompatGregtech.Properties.EBF_TEMPERATURE, 2700); // Requires 2700K Kanthal

        // Default Cupronickel 1800K < 2700K -> Warning badge
        CompatGregtechHardware.Coils.installCoil(titanium, CompatGregtechHardware.Coils.getCoilForTemperature(1800));
        List<ApiModelProps.Badge> badgesDeficit = ApiModelProps.Badges.getBadgesForNode(titanium);
        ApiModelProps.Badge coilBadge1 = badgesDeficit.stream().filter(b -> b.text().startsWith("♨")).findFirst().orElse(null);
        assertNotNull(coilBadge1);
        assertTrue(coilBadge1.isWarning());
        assertEquals(0xFFFF5555, coilBadge1.outlineColor());

        // Install Kanthal 2700K >= 2700K -> Compliant badge
        CompatGregtechHardware.Coils.installCoil(titanium, CompatGregtechHardware.Coils.getCoilForTemperature(2700));
        List<ApiModelProps.Badge> badgesSatisfied = ApiModelProps.Badges.getBadgesForNode(titanium);
        ApiModelProps.Badge coilBadge2 = badgesSatisfied.stream().filter(b -> b.text().startsWith("♨")).findFirst().orElse(null);
        assertNotNull(coilBadge2);
        assertFalse(coilBadge2.isWarning());
        assertEquals(0xFFFFAA00, coilBadge2.outlineColor());
    }

    @Test
    @DisplayName("Verify CompatGregtechHardware.Coils.getCoilShortLabel formatting")
    void testCoilShortLabelFormatting() {
        List<ApiCatalogAddon> coils = CompatGregtechHardware.Coils.getStandardCoils();
        assertEquals("Cupro 1.8k", CompatGregtechHardware.Coils.getCoilShortLabel(coils.get(0)));
        assertEquals("Kanth 2.7k", CompatGregtechHardware.Coils.getCoilShortLabel(coils.get(1)));
        assertEquals("Nich 3.6k", CompatGregtechHardware.Coils.getCoilShortLabel(coils.get(2)));
        assertEquals("RTM 4.5k", CompatGregtechHardware.Coils.getCoilShortLabel(coils.get(3)));
        assertEquals("HSSG 5.4k", CompatGregtechHardware.Coils.getCoilShortLabel(coils.get(4)));
        assertEquals("Naq 7.2k", CompatGregtechHardware.Coils.getCoilShortLabel(coils.get(5)));
        assertEquals("Trin 9.0k", CompatGregtechHardware.Coils.getCoilShortLabel(coils.get(6)));
        assertEquals("Trit 10.8k", CompatGregtechHardware.Coils.getCoilShortLabel(coils.get(7)));
    }

    @Test
    @DisplayName("Verify dynamic discovery and temperature progression with addon coils")
    void testDynamicAddonCoilProgression() {
        // Register custom coils in ApiCatalogAddon.Catalog
        CompatGregtechAddons.Coil magmada = new CompatGregtechAddons.Coil("startech:magmada_coil_block", "Magmada Alloy Coil Block", "Heat: 16199 K",
                ResourceLocation.tryParse("startech:magmada_coil_block"),
                new CompatGregtechHardware.Coils.CoilStats(16199, 16, 100, 100, 100, 100));
        CompatGregtechAddons.Coil abyssal = new CompatGregtechAddons.Coil("startech:abyssal_coil_block", "Abyssal Alloy Coil Block", "Heat: 18888 K",
                ResourceLocation.tryParse("startech:abyssal_coil_block"),
                new CompatGregtechHardware.Coils.CoilStats(18888, 32, 100, 100, 100, 100));

        com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().registerCustomAddon(magmada);
        com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().registerCustomAddon(abyssal);

        List<ApiCatalogAddon> allCoils = CompatGregtechHardware.Coils.getAllCoils();
        assertTrue(allCoils.size() >= 10);

        // Check ascending temperature order
        for (int i = 0; i < allCoils.size() - 1; i++) {
            int tempA = ((CompatGregtechAddons.Coil) allCoils.get(i)).getCoilTemperature();
            int tempB = ((CompatGregtechAddons.Coil) allCoils.get(i + 1)).getCoilTemperature();
            assertTrue(tempA <= tempB, "Coils must be sorted by temperature ascending");
        }

        // Test resolution of extreme high temperature requirements
        ApiCatalogAddon resolved = CompatGregtechHardware.Coils.getCoilForTemperature(15000);
        assertNotNull(resolved);
        assertEquals(16199, ((CompatGregtechAddons.Coil) resolved).getCoilTemperature());
        assertEquals("Magmada 16.2k", CompatGregtechHardware.Coils.getCoilShortLabel(resolved));

        ApiCatalogAddon resolvedMax = CompatGregtechHardware.Coils.getCoilForTemperature(18000);
        assertNotNull(resolvedMax);
        assertEquals(18888, ((CompatGregtechAddons.Coil) resolvedMax).getCoilTemperature());
        assertEquals("Abyssal 18.9k", CompatGregtechHardware.Coils.getCoilShortLabel(resolvedMax));
    }

    @Test
    @DisplayName("Verify dynamic discovery and tier progression with addon reflectors")
    void testDynamicAddonReflectorProgressionAndDeduction() {
        CompatGregtechAddons.Reflector reinf = new CompatGregtechAddons.Reflector("startech:reinforced_neutron_reflector", "Reinforced Neutron Reflector", "Tier 4 Reflector",
                ResourceLocation.tryParse("startech:reinforced_neutron_reflector"), 4);
        CompatGregtechAddons.Reflector prism = new CompatGregtechAddons.Reflector("startech:prismatic_reflector", "Prismatic Neutron Reflector", "Tier 7 Reflector",
                ResourceLocation.tryParse("startech:prismatic_reflector"), 7);

        com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().registerCustomAddon(reinf);
        com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().registerCustomAddon(prism);

        List<Integer> availableTiers = CompatGregtechHardware.Reflectors.getAvailableReflectorTiers();
        assertTrue(availableTiers.contains(4));
        assertTrue(availableTiers.contains(7));

        // When resolving Tier 4, it should resolve the real Reinforced Neutron Reflector
        ApiCatalogAddon resolvedT4 = CompatGregtechHardware.Reflectors.getReflectorForTier(4);
        assertNotNull(resolvedT4);
        assertEquals("startech:reinforced_neutron_reflector", resolvedT4.getId());
        assertEquals(4, ((CompatGregtechAddons.Reflector) resolvedT4).getReflectorTier());

        // When resolving Tier 7, it should resolve the real Prismatic Neutron Reflector
        ApiCatalogAddon resolvedT7 = CompatGregtechHardware.Reflectors.getReflectorForTier(7);
        assertNotNull(resolvedT7);
        assertEquals("startech:prismatic_reflector", resolvedT7.getId());
        assertEquals(7, ((CompatGregtechAddons.Reflector) resolvedT7).getReflectorTier());

        // Test installation and cycling on fusion node
        ApiModelNode fusion = ApiModelNode.create("Fusion Mk4", 30, 524288, ApiModelTypes.Voltage.UV);
        fusion.setMultiblock(true);
        fusion.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:fusion_reactor"));

        CompatGregtechHardware.Reflectors.installReflector(fusion, 7);
        assertEquals(7, fusion.getInstalledReflectorTier());
        assertTrue(fusion.getAddons().stream().anyMatch(a -> a.getId().equals("startech:prismatic_reflector")));
    }

    @Test
    @DisplayName("Verify that getAllCoils() strictly deduplicates coil addons by ID")
    void testAllCoilsDeduplication() {
        List<ApiCatalogAddon> allCoils = CompatGregtechHardware.Coils.getAllCoils();
        assertNotNull(allCoils);
        assertFalse(allCoils.isEmpty());

        java.util.Set<String> seenIds = new java.util.HashSet<>();
        for (ApiCatalogAddon coil : allCoils) {
            assertNotNull(coil.getId());
            assertTrue(seenIds.add(coil.getId()), "Duplicate coil detected in getAllCoils(): " + coil.getId());
        }
    }

    @Test
    @DisplayName("Verify that ApiCatalogCrawler deduplicates raw addon list")
    void testDynamicAddonCrawlerDeduplication() {
        List<ApiCatalogAddon> mockList = new ArrayList<>();
        mockList.add(new ApiCatalogAddon("gtceu:cupronickel_coil_block", "Cupro 1", ApiCatalogAddon.Category.COIL, "Desc 1", null));
        mockList.add(new ApiCatalogAddon("gtceu:cupronickel_coil_block", "Cupro 2", ApiCatalogAddon.Category.COIL, "Desc 2", null));
        mockList.add(new ApiCatalogAddon("gtceu:kanthal_coil_block", "Kanthal", ApiCatalogAddon.Category.COIL, "Desc", null));

        List<ApiCatalogAddon> dedup = com.gtceu.calcboard.ApiCatalogCrawler.deduplicateAddons(mockList);
        assertEquals(2, dedup.size());
        assertEquals("gtceu:cupronickel_coil_block", dedup.get(0).getId());
        assertEquals("Cupro 1", dedup.get(0).getName());
        assertEquals("gtceu:kanthal_coil_block", dedup.get(1).getId());
    }
}
