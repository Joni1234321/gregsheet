package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

public class CircuitConfigurationTest {

    @Test
    @DisplayName("Verify ApiModelNode circuit number getter, setter, and default state")
    public void testRecipeNodeCircuitNumber() {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:chemical_reactor"), "Chemical Reactor", 20.0, 30.0, ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(-1, node.getCircuitNumber());

        node.setCircuitNumber(24);
        Assertions.assertEquals(24, node.getCircuitNumber());
        Assertions.assertEquals(24, node.getProperties().get(ApiModelProps.CIRCUIT_NUMBER));
    }

    @Test
    @DisplayName("Verify ApiModelNode property serialization persists circuit number")
    public void testCircuitNumberSerialization() {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:distillation_tower"), "Distillation Tower", 100.0, 120.0, ApiModelTypes.Voltage.MV);
        node.setCircuitNumber(12);

        CompoundTag serialized = node.getProperties().serializeNBT();
        Assertions.assertNotNull(serialized);

        ApiModelProps.Store restored = new ApiModelProps.Store();
        restored.deserializeNBT(serialized);
        Assertions.assertEquals(12, restored.get(ApiModelProps.CIRCUIT_NUMBER));
    }

    @Test
    @DisplayName("Verify CompatGregtechRecipes.Details extracts circuit number from recipe data tag")
    public void testExtractCircuitNumberFromDataTag() {
        CompoundTag tag1 = new CompoundTag();
        tag1.putInt("Configuration", 18);
        Object recipe1 = new Object() {
            public CompoundTag data() { return tag1; }
        };
        Assertions.assertEquals(18, CompatGregtechRecipes.Details.extractCircuitNumber(recipe1));

        CompoundTag tag2 = new CompoundTag();
        tag2.putInt("circuit_config", 7);
        Object recipe2 = new Object() {
            public CompoundTag getData() { return tag2; }
        };
        Assertions.assertEquals(7, CompatGregtechRecipes.Details.extractCircuitNumber(recipe2));
    }

    @Test
    @DisplayName("Verify CompatGregtechRecipes.Details extracts circuit number from simulated inputs map")
    public void testExtractCircuitNumberFromInputsMap() {
        ItemStack circuitStack = new ItemStack(Items.REPEATER);
        circuitStack.getOrCreateTag().putInt("Configuration", 24);

        Object content = new Object() {
            public Object content() { return circuitStack; }
        };

        Map<String, List<Object>> inputsMap = Map.of("item", List.of(content));
        Object recipe = new Object() {
            public Map<String, List<Object>> inputs() { return inputsMap; }
        };

        Assertions.assertEquals(24, CompatGregtechRecipes.Details.extractCircuitNumber(recipe));

        ApiModelRecipe.Details details = new ApiModelRecipe.Details();
        CompatGregtechRecipes.Details.extractGTRecipeDetails(recipe, details);
        Assertions.assertEquals(24, details.circuitNumber);
    }

    @Test
    @DisplayName("Verify CompatGregtech.CircuitExtractor works in ApiModelProps.Extractors")
    public void testCircuitNumberExtractorPipeline() {
        CompatGregtech.CircuitExtractor extractor = new CompatGregtech.CircuitExtractor();
        Assertions.assertEquals("gtceu", extractor.getModId());
        Assertions.assertTrue(extractor.matches(null, ResourceLocation.tryParse("gtceu:chemical_reactor")));

        CompoundTag tag = new CompoundTag();
        tag.putInt("Configuration", 3);
        Object recipe = new Object() {
            public CompoundTag data() { return tag; }
        };

        ApiModelProps.Store store = new ApiModelProps.Store();
        extractor.extract(recipe, tag, ResourceLocation.tryParse("gtceu:chemical_reactor"), store);
        Assertions.assertEquals(3, store.get(ApiModelProps.CIRCUIT_NUMBER));
    }
}
