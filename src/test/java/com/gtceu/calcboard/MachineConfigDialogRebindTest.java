package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

@ExtendWith(TestMinecraftBootstrap.class)
public class MachineConfigDialogRebindTest {

    private static final ResourceLocation EBF_ID = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
    private static final ResourceLocation EBF_CAT = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
    private static final ResourceLocation LV_CHEM_ID = ResourceLocation.tryParse("gtceu:lv_chemical_reactor");

    private static final ResourceLocation LCR_ID = ResourceLocation.tryParse("gtceu:large_chemical_reactor");
    private static final ResourceLocation CHEM_CAT = ResourceLocation.tryParse("gtceu:chemical_reactor");

    @BeforeEach
    public void setUp() {
        TestGTEnvironment.setupFullEnvironment();
        CompatGregtechAddons.Coil cupro = new CompatGregtechAddons.Coil("gtceu:cupronickel_coil", "Cupronickel Coil", "", null);
        cupro.setCoilTemperature(1800);
        com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().registerCustomAddon(cupro);
    }

    @AfterEach
    public void tearDown() {
        TestGTEnvironment.tearDownEnvironment();
    }

    @Test
    public void testMachineConfigDialogRebindOnWorkstationSwitch() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ClientDialogMachine dialog = new ClientDialogMachine(screen);

        ApiModelNode node = ApiModelNode.create(LCR_ID, "Rubber Polymerization", 200.0, 30.0, ApiModelTypes.Voltage.LV);
        node.setRecipeCategoryId(CHEM_CAT);
        node.setMultiblock(true);
        node.setParallel(4);

        dialog.open(node, ApiCatalogAddon.Category.MULTIBLOCK_TRAIT);
        Assertions.assertEquals(ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, dialog.getSelectedCategory());

        ApiModelNodeLogic.HardwareSync.reconcileForMachine(node, LV_CHEM_ID);
        dialog.rebind(node);

        Assertions.assertNotEquals(ApiCatalogAddon.Category.MULTIBLOCK_TRAIT, dialog.getSelectedCategory());
        Assertions.assertEquals(1, node.getParallel());
    }

    @Test
    public void testMachineConfigDialogRebindOnRecipeSwitch() {
        ClientGuiScreen screen = new ClientGuiScreen();
        ClientDialogMachine dialog = new ClientDialogMachine(screen);
        ApiModelGraph graph = screen.getGraph();

        ApiModelNode ebfNode = ApiModelNode.create(EBF_ID, "Steel Smelting", 400.0, 120.0, ApiModelTypes.Voltage.MV);
        ebfNode.setRecipeCategoryId(EBF_CAT);
        ebfNode.setMultiblock(true);
        ebfNode.getAddons().add(new CompatGregtechAddons.Coil("gtceu:cupronickel_coil", "Cupronickel Coil", "", null));
        graph.addNode(ebfNode);

        dialog.open(ebfNode, ApiCatalogAddon.Category.COIL);
        Assertions.assertEquals(ApiCatalogAddon.Category.COIL, dialog.getSelectedCategory());

        ApiModelNode chemTemplate = ApiModelNode.create(LV_CHEM_ID, "Rubber Polymerization", 200.0, 30.0, ApiModelTypes.Voltage.LV);
        chemTemplate.setRecipeCategoryId(CHEM_CAT);
        chemTemplate.setMultiblock(false);
        chemTemplate.setAvailableWorkstations(List.of(LV_CHEM_ID, LCR_ID));

        graph.switchNodeRecipe(ebfNode, chemTemplate);
        dialog.rebind(ebfNode);

        Assertions.assertNotEquals(ApiCatalogAddon.Category.COIL, dialog.getSelectedCategory());
        Assertions.assertEquals(1, ebfNode.getParallel());
        Assertions.assertTrue(ebfNode.getAddons().isEmpty());
    }
}
