package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

public class SysteamsBoilerAlternativeScrollRegressionTest {

    @BeforeAll
    public static void setup() {
        ApiMods.init();
    }

    @Test
    @DisplayName("Reproduction test: Boiler alternative fluid scroll should not duplicate outputs on board reopen")
    public void testBoilerFluidScrollOutputDuplicationOnReopen() {
        ApiModelNode dynamo = ApiModelNode.create("Lapidary Dynamo", 1500.0, 50.0, ApiModelTypes.Voltage.LV);
        dynamo.setRecipeCategoryId(ResourceLocation.tryParse("thermal:lapidary_fuel"));
        dynamo.setMachineIcon(ResourceLocation.tryParse("thermal:dynamo_lapidary"));
        ApiModelRecipe.Stack diamondIn = ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:diamond"), "Diamond", 1.0);
        diamondIn.setAlternatives(List.of(
                ResourceLocation.tryParse("minecraft:diamond"),
                ResourceLocation.tryParse("minecraft:emerald")
        ));
        dynamo.addInput(diamondIn);
        dynamo.setBaseSpec(ApiModelRecipe.Spec.of(
                dynamo.getId(),
                dynamo.getRecipeCategoryId(),
                dynamo.getBaseDurationTicks(),
                dynamo.getBaseEUt(),
                dynamo.getInputs(),
                dynamo.getOutputs()
        ));

        Assertions.assertTrue(CompatSteam.Recipes.isDynamoToBoilerConvertible(dynamo));
        CompatSteam.Recipes.toggleDynamoBoilerMode(dynamo);
        Assertions.assertEquals(1, dynamo.getOutputs().size(), "Immediately after switching to boiler, outputs must be 1");

        CompatSteam.Recipes.updateBoilerFluidRecipe(dynamo, ResourceLocation.tryParse("gtceu:steam"));
        CompatSteam.Recipes.updateBoilerFluidRecipe(dynamo, ResourceLocation.tryParse("systeams:steamier"));
        CompatSteam.Recipes.updateBoilerFluidRecipe(dynamo, ResourceLocation.tryParse("systeams:steamiest"));
        CompatSteam.Recipes.updateBoilerFluidRecipe(dynamo, ResourceLocation.tryParse("systeams:steamiester"));

        CompoundTag serialized = ApiStorageNodes.serialize(dynamo);
        ApiModelNode restored = ApiStorageNodes.deserialize(serialized);

        Assertions.assertNotNull(restored);
        Assertions.assertEquals(1, restored.getOutputs().size(),
                "Restored boiler node must have exactly 1 output! Found: " + restored.getOutputs().size());
        Assertions.assertEquals(ResourceLocation.tryParse("systeams:steamiestest"), restored.getOutputs().get(0).getId());
        Assertions.assertEquals(2, restored.getInputs().size(),
                "Restored boiler node must have exactly 2 inputs (fuel + boiling fluid)");
    }
}
