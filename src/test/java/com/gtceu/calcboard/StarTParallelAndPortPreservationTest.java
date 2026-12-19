package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

public class StarTParallelAndPortPreservationTest {

    @BeforeEach
    public void setUp() {
        ApiUtil.ModCompat.clearTestOverrides();
    }

    @AfterEach
    public void tearDown() {
        ApiUtil.ModCompat.clearTestOverrides();
    }

    @Test
    @DisplayName("Unpowered multiblock with 8x parallel hatch should not be capped by arbitrary default LV target tier")
    public void testUnpoweredMultiblockPreservesParallelHatchMultiplier() {
        ResourceLocation lmtId = ResourceLocation.tryParse("gtceu:large_maceration_tower");
        ApiCatalogMultiblocks.registerMultiblock(lmtId);
        ApiCatalogMultiblocks.registerParallelHatchController(lmtId);

        ApiModelNode node = ApiModelNode.create(lmtId, "Aluminium Ingot", 100.0, 8.0, ApiModelTypes.Voltage.ULV);
        node.setMultiblock(true);
        node.setTargetTier(ApiModelTypes.Voltage.LV);

        ResourceLocation ivParHatchId = ResourceLocation.tryParse("gtceu:iv_parallel_hatch");
        CompatGregtechAddons.ParallelHatch parHatch = new CompatGregtechAddons.ParallelHatch(
                ivParHatchId.toString(), "Elite Parallel Control Hatch", "8x Parallel", ivParHatchId, 8, false
        );
        node.getAddons().add(parHatch);
        node.markOverclockDirty();

        int effectivePar = CompatGregtechPower.computeEffectiveParallel(node);
        Assertions.assertEquals(8, effectivePar);

        ResourceLocation mvHatchId = ResourceLocation.tryParse("gtceu:mv_energy_input_hatch_1a");
        CompatGregtechAddons.EnergyHatch mvHatch = new CompatGregtechAddons.EnergyHatch(
                mvHatchId.toString(), "1A MV Energy Hatch", "Energy Hatch", mvHatchId,
                ApiModelTypes.Voltage.MV, 1, false, false, false
        );
        node.getAddons().add(mvHatch);
        node.markOverclockDirty();

        Assertions.assertEquals(8, CompatGregtechPower.computeEffectiveParallel(node));
    }

    @Test
    @DisplayName("Setting baseSpec to null should not wipe out existing inputs and outputs")
    public void testSetBaseSpecNullDoesNotClearExistingPorts() {
        ApiModelNode node = ApiModelNode.create("Test Machine", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        ResourceLocation ironId = ResourceLocation.tryParse("minecraft:iron_ingot");
        ResourceLocation dustId = ResourceLocation.tryParse("gtceu:iron_dust");

        node.addInput(ApiModelRecipe.Stack.item(ironId, "Iron Ingot", 1));
        node.addOutput(ApiModelRecipe.Stack.item(dustId, "Iron Dust", 1));

        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertEquals(1, node.getOutputs().size());

        node.setBaseSpec(null);

        Assertions.assertEquals(1, node.getInputs().size());
        Assertions.assertEquals(1, node.getOutputs().size());
    }

    @Test
    @DisplayName("ApiModelGraph.switchNodeRecipe preserves ports when template has no explicit baseSpec")
    public void testRecipeSwitchPreservesPortsWhenTemplateLacksBaseSpec() {
        ApiModelGraph graph = new ApiModelGraph();
        ApiModelNode target = ApiModelNode.create("Old Recipe", 100.0, 30.0, ApiModelTypes.Voltage.LV);
        target.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:copper_ingot"), "Copper Ingot", 1));
        target.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:copper_dust"), "Copper Dust", 1));
        graph.addNode(target);

        ApiModelNode template = ApiModelNode.create("New Recipe", 80.0, 8.0, ApiModelTypes.Voltage.ULV);
        template.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:aluminium_ingot"), "Aluminium Ingot", 1));
        template.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("gtceu:aluminium_dust"), "Aluminium Dust", 1));

        graph.switchNodeRecipe(target, template);

        Assertions.assertEquals(1, target.getInputs().size());
        Assertions.assertEquals(ResourceLocation.tryParse("minecraft:aluminium_ingot"), target.getInputs().get(0).getId());
        Assertions.assertEquals(1, target.getOutputs().size());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:aluminium_dust"), target.getOutputs().get(0).getId());
    }

    @Test
    @DisplayName("Default parallel hatch registration yields 8x for IV hatch when Star Technology is loaded")
    public void testStarTIVParallelHatchDefaultEight() {
        ApiUtil.ModCompat.setTestOverride("start_core", true);
        List<ApiCatalogAddon> addons = new ArrayList<>();
        CompatGregtechHardware.Parallel.registerDefaultParallelHatches(addons);

        ApiCatalogAddon ivAddon = addons.stream()
                .filter(a -> a.getId().contains("iv_parallel_hatch"))
                .findFirst()
                .orElse(null);

        Assertions.assertNotNull(ivAddon);
        Assertions.assertEquals(8, ivAddon.getParallelMultiplier());
    }

    @Test
    @DisplayName("Recipe input with zero chance should not be ignored so macerator inputs remain intact")
    public void testZeroChanceInputIsNotDiscarded() {
        ResourceLocation aluminiumIngot = ResourceLocation.tryParse("gtceu:aluminium_ingot");
        Assertions.assertFalse(ApiUtil.RecipeConversion.isIgnoredInput(aluminiumIngot, 0.0));
        Assertions.assertFalse(IntegrationEmiConverter.isIgnoredInput(aluminiumIngot, 0.0));

        ResourceLocation circuit = ResourceLocation.tryParse("gtceu:programmed_circuit");
        Assertions.assertTrue(ApiUtil.RecipeConversion.isIgnoredInput(circuit, 1.0));
        Assertions.assertTrue(IntegrationEmiConverter.isIgnoredInput(circuit, 0.0));

        ResourceLocation marker = ResourceLocation.tryParse("start_core:planet_marker");
        Assertions.assertTrue(ApiUtil.RecipeConversion.isIgnoredInput(marker, 1.0));
        Assertions.assertTrue(IntegrationEmiConverter.isIgnoredInput(marker, 0.0));
    }
}
