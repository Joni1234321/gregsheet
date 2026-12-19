package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

public class NodeInspectorDeclarativeSectionTest {

    @BeforeAll
    public static void init() {
        ApiMods.init();
    }

    @Test
    public void testSingleblockElectricSectionComposition() {
        ClientDialogDetails.Composite inspector = new ClientDialogDetails.Composite(null);
        ApiModelNode node = ApiModelNode.create("Wiremill", 50.0, 16.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(false);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setOverclockMode(ApiModelTypes.Overclock.STANDARD);

        List<ClientDialogDetailsSections.Section> applicable = inspector.getApplicableSections(node);

        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.Header));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.MachineCount));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SingleblockTier));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.OverclockMode));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.HardwareConfig));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.StatsSummary));

        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.EnergyHatch));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SteamMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.BoilerThrottle));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SubPageModule));
    }

    @Test
    public void testMultiblockElectricSectionComposition() {
        ClientDialogDetails.Composite inspector = new ClientDialogDetails.Composite(null);
        ApiModelNode node = ApiModelNode.create("Large Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(true);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:large_chemical_reactor"));
        node.setTargetTier(ApiModelTypes.Voltage.EV);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setOverclockMode(ApiModelTypes.Overclock.STANDARD);

        List<ClientDialogDetailsSections.Section> applicable = inspector.getApplicableSections(node);

        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.Header));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.MachineCount));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.EnergyHatch));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.OverclockMode));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.HardwareConfig));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.StatsSummary));

        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SingleblockTier));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SteamMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.BoilerThrottle));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SubPageModule));
    }

    @Test
    public void testSteamNodeSectionComposition() {
        ClientDialogDetails.Composite inspector = new ClientDialogDetails.Composite(null);
        ApiModelNode node = ApiModelNode.create("Steam Macerator", 100.0, 4.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(false);
        node.setSteamMode(ApiModelTypes.SteamMode.HIGH_PRESSURE);

        List<ClientDialogDetailsSections.Section> applicable = inspector.getApplicableSections(node);

        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.Header));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.MachineCount));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SteamMode));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.HardwareConfig));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.StatsSummary));

        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SingleblockTier));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.EnergyHatch));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.OverclockMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.BoilerThrottle));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SubPageModule));
    }

    @Test
    public void testBoilerSectionComposition() {
        ClientDialogDetails.Composite inspector = new ClientDialogDetails.Composite(null);
        ApiModelNode node = ApiModelNode.create("Solid Boiler", 100.0, 0.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:lp_steam_solid_boiler"));
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:steam_boiler"));

        List<ClientDialogDetailsSections.Section> applicable = inspector.getApplicableSections(node);

        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.Header));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.MachineCount));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.BoilerThrottle));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.HardwareConfig));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.StatsSummary));

        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SingleblockTier));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.EnergyHatch));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.OverclockMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SteamMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SubPageModule));
    }

    @Test
    public void testModuleNodeSectionComposition() {
        ClientDialogDetails.Composite inspector = new ClientDialogDetails.Composite(null);
        ApiModelNode node = new ApiModelNode("mod_1", "Sub Process", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setRole(new com.gtceu.calcboard.ApiModelRoles.SubPage("sub_circuit_board"));

        List<ClientDialogDetailsSections.Section> applicable = inspector.getApplicableSections(node);

        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.Header));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.MachineCount));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SubPageModule));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.StatsSummary));

        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SingleblockTier));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.EnergyHatch));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.OverclockMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SteamMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.BoilerThrottle));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.HardwareConfig));
    }

    @Test
    public void testGeneratorSectionComposition() {
        ClientDialogDetails.Composite inspector = new ClientDialogDetails.Composite(null);
        ApiModelNode node = ApiModelNode.create("Combustion Generator", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_combustion_generator"));
        node.setGenerator(true);
        node.setMultiblock(false);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);

        List<ClientDialogDetailsSections.Section> applicable = inspector.getApplicableSections(node);

        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.Header));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.MachineCount));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SingleblockTier));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.HardwareConfig));
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.StatsSummary));

        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.OverclockMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.EnergyHatch));
    }

    @Test
    public void testMultiblockEnergyHatchOneClickInstallAndSwap() {
        ApiModelNode node = ApiModelNode.create("Large Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(true);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:large_chemical_reactor"));
        node.setTargetTier(ApiModelTypes.Voltage.LV);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);

        Assertions.assertTrue(CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node));
        Assertions.assertFalse(CompatGregtechAddons.Compatibility.hasEnergyHatch(node));

        ClientDialogDetailsSections.EnergyHatch hatchSection = new ClientDialogDetailsSections.EnergyHatch();
        ClientGuiNode widget = new ClientGuiNode(node, null);
        hatchSection.bind(widget, node, null);
        Assertions.assertTrue(hatchSection.isApplicable(node));

        List<ApiModelTypes.Voltage> tiers = ClientDialogDetailsSections.SingleblockTier.getInspectorTiers(node);
        int evIndex = tiers.indexOf(ApiModelTypes.Voltage.EV);
        Assertions.assertTrue(evIndex >= 0);

        int cols = 4;
        int gap = 4;
        int totalW = ClientGuiWidgets.DetailsPanel.PANEL_WIDTH - 16;
        int chipW = (totalW - gap * (cols - 1)) / cols;
        int chipH = 16;
        int x = 10;
        int y = 20;
        int gridY = y + 12 + 24;
        int evX = x + (evIndex % cols) * (chipW + gap) + 4;
        int evY = gridY + (evIndex / cols) * (chipH + 4) + 4;

        boolean clicked = hatchSection.mouseClicked(x, y, totalW, evX, evY, 0);
        Assertions.assertTrue(clicked);

        Assertions.assertTrue(CompatGregtechAddons.Compatibility.hasEnergyHatch(node));
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, node.getTargetTier());
        CompatGregtechAddons.EnergyHatch primaryHatch = ClientDialogDetailsSections.EnergyHatch.getPrimaryEnergyHatch(node);
        Assertions.assertNotNull(primaryHatch);
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, primaryHatch.getTier());

        boolean clickedAgain = hatchSection.mouseClicked(x, y, totalW, evX, evY, 0);
        Assertions.assertTrue(clickedAgain);
        Assertions.assertEquals(1, node.getAddons().stream().filter(a -> a.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH).count());

        int ivIndex = tiers.indexOf(ApiModelTypes.Voltage.IV);
        Assertions.assertTrue(ivIndex >= 0);
        int ivX = x + (ivIndex % cols) * (chipW + gap) + 4;
        int ivY = gridY + (ivIndex / cols) * (chipH + 4) + 4;

        boolean clickedIv = hatchSection.mouseClicked(x, y, totalW, ivX, ivY, 0);
        Assertions.assertTrue(clickedIv);

        Assertions.assertEquals(ApiModelTypes.Voltage.IV, node.getTargetTier());
        CompatGregtechAddons.EnergyHatch swappedHatch = ClientDialogDetailsSections.EnergyHatch.getPrimaryEnergyHatch(node);
        Assertions.assertNotNull(swappedHatch);
        Assertions.assertEquals(ApiModelTypes.Voltage.IV, swappedHatch.getTier());
        Assertions.assertEquals(1, node.getAddons().stream().filter(a -> a.getCategory() == ApiCatalogAddon.Category.ENERGY_HATCH).count());
    }

    @Test
    public void testSectionHeightsAndClickConsumption() {
        ClientDialogDetails.Composite inspector = new ClientDialogDetails.Composite(null);
        ApiModelNode node = ApiModelNode.create("Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        ClientGuiNode widget = new ClientGuiNode(node, null);
        inspector.bind(widget);

        int height = inspector.getContentHeight();
        Assertions.assertTrue(height > 150);

        boolean consumed = inspector.mouseClicked(50, 50, 60, 60, 0);
        Assertions.assertTrue(consumed);

        boolean rightClickConsumed = inspector.mouseClicked(50, 50, 60, 60, 1);
        Assertions.assertFalse(rightClickConsumed);
    }

    @Test
    public void testMultipleHatchesHighestTierPrimarySelection() {
        ApiModelNode node = ApiModelNode.create("Large Chemical Reactor", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setMultiblock(true);
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);

        CompatGregtechAddons.EnergyHatch lvHatch = new CompatGregtechAddons.EnergyHatch("lv_hatch", "LV Hatch", "", null, ApiModelTypes.Voltage.LV, 2, false, false, false);
        CompatGregtechAddons.EnergyHatch evHatch = new CompatGregtechAddons.EnergyHatch("ev_hatch", "EV Hatch", "", null, ApiModelTypes.Voltage.EV, 2, false, false, false);

        node.getAddons().add(lvHatch);
        node.getAddons().add(evHatch);

        CompatGregtechAddons.EnergyHatch primary = ClientDialogDetailsSections.EnergyHatch.getPrimaryEnergyHatch(node);
        Assertions.assertNotNull(primary);
        Assertions.assertEquals(ApiModelTypes.Voltage.EV, primary.getTier());
    }

    @Test
    public void testSteamMultiblockTaxonomyExclusion() {
        ClientDialogDetails.Composite inspector = new ClientDialogDetails.Composite(null);
        ApiModelNode node = ApiModelNode.create("Steam Ore Processing", 100.0, 16.0, ApiModelTypes.Voltage.ULV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:steam_ore_factory"));
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        node.setMultiblock(true);

        List<ClientDialogDetailsSections.Section> applicable = inspector.getApplicableSections(node);

        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SteamMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SingleblockTier));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.EnergyHatch));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.OverclockMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.BoilerThrottle));
    }

    @Test
    public void testElectricBoilerTaxonomyExclusion() {
        ClientDialogDetails.Composite inspector = new ClientDialogDetails.Composite(null);
        ApiModelNode node = ApiModelNode.create("Electric Boiler", 100.0, 120.0, ApiModelTypes.Voltage.LV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:lp_steam_solid_boiler"));
        node.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:steam_boiler"));
        node.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);

        List<ClientDialogDetailsSections.Section> applicable = inspector.getApplicableSections(node);

        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.BoilerThrottle));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SingleblockTier));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.EnergyHatch));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.OverclockMode));
        Assertions.assertFalse(applicable.stream().anyMatch(s -> s instanceof ClientDialogDetailsSections.SteamMode));
    }

    @Test
    public void testMachineCountSectionClickInteractions() {
        ApiModelNode node = ApiModelNode.create("Electric Blast Furnace", 100.0, 100.0, ApiModelTypes.Voltage.EV);
        node.setMachineCount(2.0);
        ClientGuiNode widget = new ClientGuiNode(node, null);
        ClientDialogDetailsSections.MachineCount section = new ClientDialogDetailsSections.MachineCount();
        section.bind(widget, node, null);

        int x = 50;
        int y = 100;
        int w = 179;
        int ctrlY = y + 12;
        int boxX = x + 18;
        int plusX = boxX + 56 + 2;
        int halfX = plusX + 18;
        int doubleX = halfX + 24;
        int anchorX = doubleX + 24;

        // 1. Click Plus (+) button -> Should increase machine count from 2.0 to 3.0
        boolean plusClicked = section.mouseClicked(x, y, w, plusX + 8, ctrlY + 8, 0);
        Assertions.assertTrue(plusClicked);
        Assertions.assertEquals(3.0, node.getMachineCount(), 0.001);

        // 2. Click Minus (-) button -> Should decrease machine count from 3.0 to 2.0
        boolean minusClicked = section.mouseClicked(x, y, w, x + 8, ctrlY + 8, 0);
        Assertions.assertTrue(minusClicked);
        Assertions.assertEquals(2.0, node.getMachineCount(), 0.001);

        // 3. Click Half (/2) button -> Should scale machine count from 2.0 to 1.0
        boolean halfClicked = section.mouseClicked(x, y, w, halfX + 8, ctrlY + 8, 0);
        Assertions.assertTrue(halfClicked);
        Assertions.assertEquals(1.0, node.getMachineCount(), 0.001);

        // 4. Click Double (x2) button -> Should scale machine count from 1.0 to 2.0
        boolean doubleClicked = section.mouseClicked(x, y, w, doubleX + 8, ctrlY + 8, 0);
        Assertions.assertTrue(doubleClicked);
        Assertions.assertEquals(2.0, node.getMachineCount(), 0.001);

        // 5. Click Anchor (⌖) button -> Should be handled
        boolean anchorClicked = section.mouseClicked(x, y, w, anchorX + 8, ctrlY + 8, 0);
        Assertions.assertTrue(anchorClicked);

        // 6. Click Count Box -> Starts inline editing
        boolean boxClicked = section.mouseClicked(x, y, w, boxX + 8, ctrlY + 8, 0);
        Assertions.assertTrue(boxClicked);
        Assertions.assertTrue(widget.getCountEditor().isEditing());

        // 7. Click outside controls -> Should return false
        boolean outsideClicked = section.mouseClicked(x, y, w, x - 10, y - 10, 0);
        Assertions.assertFalse(outsideClicked);
    }

    @Test
    public void testBacterialHarvesterSectionComposition() {
        ClientDialogDetails.Composite inspector = new ClientDialogDetails.Composite(null);
        ApiModelNode bhh = ApiModelNode.create("BHH", 160.0, 65536.0, ApiModelTypes.Voltage.ZPM);
        bhh.setMachineIcon(ResourceLocation.tryParse("gtceu:bacterial_hydrocarbon_harvester"));
        bhh.setRecipeCategoryId(ResourceLocation.tryParse("gtceu:bacterial_hydrocarbon_harvester"));
        bhh.setMultiblock(true);
        bhh.setEnergyType(ApiModelTypes.Energy.ELECTRIC_EU);
        bhh.setOverclockMode(ApiModelTypes.Overclock.STANDARD);

        List<ClientDialogDetailsSections.Section> applicable = inspector.getApplicableSections(bhh);
        Assertions.assertTrue(applicable.stream().anyMatch(s -> s instanceof com.gtceu.calcboard.ClientDialogDetailsSections.BacteriaStats));

        ApiModelNode normal = ApiModelNode.create("Macerator", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        normal.setMachineIcon(ResourceLocation.tryParse("gtceu:macerator"));
        List<ClientDialogDetailsSections.Section> normalApplicable = inspector.getApplicableSections(normal);
        Assertions.assertFalse(normalApplicable.stream().anyMatch(s -> s instanceof com.gtceu.calcboard.ClientDialogDetailsSections.BacteriaStats));
    }
}


