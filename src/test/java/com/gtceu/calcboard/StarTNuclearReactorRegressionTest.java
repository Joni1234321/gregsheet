package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@ExtendWith(TestMinecraftBootstrap.class)
public class StarTNuclearReactorRegressionTest {

    private static final ResourceLocation NUCLEAR_REACTOR_ID = ResourceLocation.tryParse("gtceu:nuclear_reactor");
    private static final ResourceLocation NUCLEAR_FISSION_CAT = ResourceLocation.tryParse("gtceu:nuclear_fission");

    @BeforeEach
    public void setUp() {
        ApiMods.init();
        CompatGregtech.Badges.registerAll();
        CompatGregtechHardware.CoilModifiers.clearCache();
        ApiCatalogMultiblocks.reinitialize();
        com.gtceu.calcboard.TestMultiblockFixtures.initTestEnvironmentDefaults();
        ApiCatalogAddon.Catalog.getInstance().reset();
        ApiCatalogAddon.Catalog.getInstance().refresh();

        ApiCatalogParts.StructureDef reactorDef = new ApiCatalogParts.StructureDef(
                NUCLEAR_REACTOR_ID,
                "Nuclear Fission Reactor",
                List.of(
                        new ApiCatalogParts.StructurePart(NUCLEAR_REACTOR_ID, "Nuclear Fission Reactor", 1, ApiCatalogParts.Category.CONTROLLER),
                        new ApiCatalogParts.StructurePart(ResourceLocation.tryParse("gtceu:rtm_alloy_coil_block"), "RTM Alloy Coil Block", 16, ApiCatalogParts.Category.COIL)
                ),
                16,
                2,
                1,
                1,
                1,
                1,
                1,
                Set.of(
                        "IMPORT_ITEMS",
                        "EXPORT_ITEMS",
                        "IMPORT_FLUIDS",
                        "EXPORT_FLUIDS",
                        "OUTPUT_ENERGY",
                        "SUBSTATION_OUTPUT_ENERGY",
                        "OUTPUT_LASER",
                        "MAINTENANCE",
                        "PARALLEL_HATCH"
                ),
                Set.of()
        );
        ApiCatalogParts.Structures.registerManualStructure(reactorDef);
        ApiCatalogMultiblocks.registerMultiblock(NUCLEAR_REACTOR_ID);
    }

    private ApiModelNode createNuclearReactorNode(double outputEUt, ApiModelTypes.Voltage recipeTier) {
        ApiModelNode node = new ApiModelNode("test-nuclear", "Nuclear Fission Reactor", 2400.0, outputEUt, recipeTier);
        node.setMachineIcon(NUCLEAR_REACTOR_ID);
        node.setRecipeCategoryId(NUCLEAR_FISSION_CAT);
        node.setGenerator(true);
        node.setMultiblock(true);
        return node;
    }

    @Test
    @DisplayName("StarT Nuclear Fission Reactor is classified as a generator and never as a coil multiblock")
    public void testNuclearReactorClassifiedAsGeneratorAndNotCoilMachine() {
        Assertions.assertEquals(
                CompatGregtechHardware.CoilModifiers.CoilMachineKind.GENERIC,
                CompatGregtechHardware.CoilModifiers.getCoilMachineSpec(NUCLEAR_REACTOR_ID).kind()
        );
        Assertions.assertFalse(ApiCatalogMultiblocks.isCoilMultiblock(NUCLEAR_REACTOR_ID));
        Assertions.assertFalse(ApiCatalogMultiblocks.isCoilRecipeCategory(NUCLEAR_FISSION_CAT));

        ApiModelNode node = createNuclearReactorNode(4_194_304.0, ApiModelTypes.Voltage.UEV);
        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);

        Assertions.assertTrue(node.isGenerator(), "Nuclear reactor node must remain a generator");
        Assertions.assertTrue(adapter.isGenerator(node), "CompatGregtech must recognize nuclear reactor as a generator");
        Assertions.assertFalse(node.canUseCoils(), "Nuclear reactor must not use functional heating coils");

        List<ApiCatalogAddon.Category> applicable = adapter.getApplicableAddonCategories(node);
        Assertions.assertFalse(applicable.contains(ApiCatalogAddon.Category.COIL), "Nuclear reactor must not expose COIL category");
        Assertions.assertTrue(applicable.contains(ApiCatalogAddon.Category.ENERGY_HATCH), "Nuclear reactor must expose ENERGY_HATCH category for dynamo hatches");

        List<ApiCatalogAddon.Category> active = ApiCatalogCapabilities.Capability.DEFAULT.getActiveCategoriesForNode(node);
        Assertions.assertFalse(active.contains(ApiCatalogAddon.Category.COIL), "ApiCatalogCapabilities.Capability must not expose COIL for nuclear reactor");
        Assertions.assertTrue(active.contains(ApiCatalogAddon.Category.ENERGY_HATCH), "ApiCatalogCapabilities.Capability must expose ENERGY_HATCH for nuclear reactor");

        List<ApiModelProps.Badge> badges = ApiModelProps.Badges.getBadgesForNode(node);
        boolean hasCoilBadge = badges.stream().anyMatch(b -> b.text().startsWith("♨"));
        Assertions.assertFalse(hasCoilBadge, "Nuclear reactor card must not render a coil temperature badge");
    }

    @Test
    @DisplayName("StarT Nuclear Fission Reactor accepts Dynamo, Substation Dynamo, and Laser Source hatches and rejects Input Energy hatches")
    public void testNuclearReactorAcceptsDynamoSubstationAndLaserSourceHatches() {
        ApiModelNode node = createNuclearReactorNode(4_194_304.0, ApiModelTypes.Voltage.UEV);
        ApiCatalogAddon.Catalog catalog = ApiCatalogAddon.Catalog.getInstance();

        ApiCatalogAddon uhvDynamo2A = catalog.getAddon("gtceu:uhv_energy_output_hatch");
        ApiCatalogAddon uvDynamo16A = catalog.getAddon("gtceu:uv_energy_output_hatch_16a");
        ApiCatalogAddon uhvSubstation64A = catalog.getAddon("gtceu:uhv_substation_output_hatch_64a");
        ApiCatalogAddon uhvLaser256A = catalog.getAddon("gtceu:uhv_256a_laser_source_hatch");
        ApiCatalogAddon uhvInput2A = catalog.getAddon("gtceu:uhv_energy_input_hatch");

        Assertions.assertNotNull(uhvDynamo2A, "Catalog must contain UHV 2A Dynamo Hatch");
        Assertions.assertNotNull(uvDynamo16A, "Catalog must contain UV 16A Dynamo Hatch");
        Assertions.assertNotNull(uhvSubstation64A, "Catalog must contain UHV 64A Substation Dynamo Hatch");
        Assertions.assertNotNull(uhvLaser256A, "Catalog must contain UHV 256A Laser Source Hatch");
        Assertions.assertNotNull(uhvInput2A, "Catalog must contain UHV 2A Input Energy Hatch");

        Assertions.assertTrue(CompatGregtechAddons.Compatibility.isAddonCompatible(node, uhvDynamo2A));
        Assertions.assertTrue(CompatGregtechAddons.Compatibility.isAddonCompatible(node, uvDynamo16A));
        Assertions.assertTrue(CompatGregtechAddons.Compatibility.isAddonCompatible(node, uhvSubstation64A));
        Assertions.assertTrue(CompatGregtechAddons.Compatibility.isAddonCompatible(node, uhvLaser256A));
        Assertions.assertFalse(CompatGregtechAddons.Compatibility.isAddonCompatible(node, uhvInput2A),
                "Generator multiblock must reject consumer input energy hatches");
    }

    @Test
    @DisplayName("StarT Nuclear Fission Reactor validates dynamo hatch by total output power capacity rather than voltage tier")
    public void testNuclearReactorValidatesByDynamoPowerCapacityNotVoltageTier() {
        ApiModelNode uevRecipeNode = createNuclearReactorNode(8_388_608.0, ApiModelTypes.Voltage.UEV);
        ApiMods.Adapter adapter = ApiMods.getAdapterForNode(uevRecipeNode);
        ApiCatalogAddon.Catalog catalog = ApiCatalogAddon.Catalog.getInstance();

        ApiCatalogAddon uvDynamo16A = catalog.getAddon("gtceu:uv_energy_output_hatch_16a");
        Assertions.assertNotNull(uvDynamo16A);
        adapter.handleInstallAddon(uevRecipeNode, uvDynamo16A, false);

        List<Component> warnings = new ArrayList<>();
        Assertions.assertTrue(adapter.validateNode(uevRecipeNode, warnings),
                "16A UV Dynamo Hatch must be valid for 1A UEV (8,388,608 EU/t) nuclear fission recipe");
        Assertions.assertTrue(uevRecipeNode.isOperational());
        Assertions.assertEquals(8_388_608.0, uevRecipeNode.getSingleMachineEUt(), 0.001);

        uevRecipeNode.getAddons().clear();
        ApiCatalogAddon uvDynamo2A = catalog.getAddon("gtceu:uv_energy_output_hatch");
        Assertions.assertNotNull(uvDynamo2A);
        adapter.handleInstallAddon(uevRecipeNode, uvDynamo2A, false);

        warnings.clear();
        Assertions.assertFalse(adapter.validateNode(uevRecipeNode, warnings),
                "2A UV Dynamo Hatch must be invalid when output power exceeds hatch capacity");
        Assertions.assertFalse(uevRecipeNode.isOperational());

        ApiModelNode dualHatchNode = createNuclearReactorNode(4_194_304.0, ApiModelTypes.Voltage.UEV);
        ApiCatalogAddon uvDynamo4A = catalog.getAddon("gtceu:uv_energy_output_hatch_4a");
        Assertions.assertNotNull(uvDynamo4A);
        adapter.handleInstallAddon(dualHatchNode, uvDynamo4A.copy(), false);
        adapter.handleInstallAddon(dualHatchNode, uvDynamo4A.copy(), false);
        Assertions.assertTrue(dualHatchNode.isOperational(), "Dual 4A UV Dynamo Hatches must satisfy 4,194,304 EU/t output");
        Assertions.assertEquals(4_194_304.0, dualHatchNode.getSingleMachineEUt(), 0.001);

        ApiModelNode nqeNode = createNuclearReactorNode(4_194_304.0, ApiModelTypes.Voltage.UEV);
        ClientGuiActions.Provisioning.provision(nqeNode, null);

        Assertions.assertTrue(nqeNode.isOperational(), "Provisioned NQE Nuclear Reactor node must be operational");
        Assertions.assertEquals(4_194_304.0, nqeNode.getSingleMachineEUt(), 0.001);
        Assertions.assertFalse(
                nqeNode.getAddons().stream().anyMatch(a -> a.getCategory() == ApiCatalogAddon.Category.COIL),
                "Provisioned Nuclear Reactor node must not have any coil addon installed"
        );
    }
}
