package com.gtceu.calcboard.integration.emi;

import com.gtceu.calcboard.api.model.IngredientStack;
import com.gtceu.calcboard.api.model.RecipeNode;
import com.gtceu.calcboard.testutil.MinecraftBootstrapExtension;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.util.Locale;

/**
 * Records what EmiRecipeConverter.convert produces for a few typical recipes,
 * so that reorganising the converter cannot change its result unnoticed.
 */
@ExtendWith(MinecraftBootstrapExtension.class)
public class EmiRecipeConverterSnapshotTest {

    @Test
    void machineRecipeWithTwoInputsAndChance() {
        FakeRecipe recipe = new FakeRecipe(
                ResourceLocation.tryParse("gtceu:macerator"),
                ResourceLocation.tryParse("gtceu:macerator/macerate_iron_ore"),
                List.of(EmiStack.of(new ItemStack(Items.IRON_ORE, 1)), EmiStack.of(new ItemStack(Items.FLINT, 2))),
                List.of(EmiStack.of(new ItemStack(Items.RAW_IRON, 2)), EmiStack.of(new ItemStack(Items.GRAVEL, 1)).setChance(0.5f)));
        Assertions.assertEquals(EXPECTED_MACHINE, describe(EmiRecipeConverter.convert(recipe)));
    }

    @Test
    void preferredWorkstationNamesTheRecipe() {
        FakeRecipe recipe = new FakeRecipe(
                ResourceLocation.tryParse("minecraft:smelting"),
                ResourceLocation.tryParse("minecraft:iron_ingot_from_smelting"),
                List.of(EmiStack.of(new ItemStack(Items.RAW_IRON, 1))),
                List.of(EmiStack.of(new ItemStack(Items.IRON_INGOT, 1))));
        RecipeNode node = EmiRecipeConverter.convert(recipe, ResourceLocation.tryParse("minecraft:furnace"));
        Assertions.assertEquals(EXPECTED_PREFERRED, describe(node));
    }

    @Test
    void hashIdAndDefaultCategoryFallBackToInputName() {
        FakeRecipe recipe = new FakeRecipe(
                ResourceLocation.tryParse("somemod:default"),
                ResourceLocation.tryParse("somemod:a1b2c3d4e5f6a7b8c9d0"),
                List.of(EmiStack.of(new ItemStack(Items.COAL, 3))),
                List.of());
        Assertions.assertEquals(EXPECTED_HASH, describe(EmiRecipeConverter.convert(recipe)));
    }

    private static String describe(RecipeNode node) {
        StringBuilder sb = new StringBuilder();
        sb.append("name=").append(node.getName())
          .append(" | ticks=").append(String.format(Locale.ROOT, "%.3f", node.getBaseDurationTicks()))
          .append(" | eut=").append(String.format(Locale.ROOT, "%.3f", node.getBaseEUt()))
          .append(" | tier=").append(node.getTargetTier())
          .append(" | recipeTier=").append(node.getRecipeTier())
          .append(" | energy=").append(node.getEnergyType())
          .append(" | generator=").append(node.isGenerator())
          .append(" | multiblock=").append(node.isMultiblock())
          .append(" | category=").append(node.getRecipeCategoryId())
          .append(" | icon=").append(node.getMachineIcon())
          .append(" | workstations=").append(node.getAvailableWorkstations())
          .append(" | circuit=").append(node.getCircuitNumber())
          .append(" | addons=").append(node.getAddons().size());
        sb.append(" | in=");
        for (IngredientStack s : node.getInputs()) sb.append(stack(s));
        sb.append(" | out=");
        for (IngredientStack s : node.getOutputs()) sb.append(stack(s));
        sb.append(" | spec=").append(node.getBaseSpec() != null ? node.getBaseSpec().baseInputs().size() + "/" + node.getBaseSpec().baseOutputs().size() : "none");
        return sb.toString();
    }

    private static String stack(IngredientStack s) {
        return String.format(Locale.ROOT, "[%s %s x%.3f c%.3f]", s.isFluid() ? "fluid" : "item", s.getId(), s.getAmount(), s.getChance());
    }

    private static final String EXPECTED_MACHINE =
            "name=Macerator (Iron Ore)"
            + " | " + "ticks=20.000"
            + " | " + "eut=0.000"
            + " | " + "tier=ULV"
            + " | " + "recipeTier=ULV"
            + " | " + "energy=NONE"
            + " | " + "generator=false"
            + " | " + "multiblock=false"
            + " | " + "category=gtceu:macerator"
            + " | " + "icon=gtceu:lp_steam_macerator"
            + " | " + "workstations=[gtceu:lp_steam_macerator, gtceu:hp_steam_macerator, gtceu:lv_macerator, gtceu:large_macerator]"
            + " | " + "circuit=-1"
            + " | " + "addons=0"
            + " | " + "in=[item minecraft:iron_ore x1.000 c1.000][item minecraft:flint x2.000 c1.000]"
            + " | " + "out=[item minecraft:raw_iron x2.000 c1.000][item minecraft:gravel x1.000 c0.500]"
            + " | " + "spec=2/2";
    private static final String EXPECTED_PREFERRED =
            "name=Furnace (Raw Iron)"
            + " | " + "ticks=200.000"
            + " | " + "eut=0.000"
            + " | " + "tier=ULV"
            + " | " + "recipeTier=ULV"
            + " | " + "energy=NONE"
            + " | " + "generator=false"
            + " | " + "multiblock=false"
            + " | " + "category=minecraft:smelting"
            + " | " + "icon=minecraft:furnace"
            + " | " + "workstations=[minecraft:furnace]"
            + " | " + "circuit=-1"
            + " | " + "addons=0"
            + " | " + "in=[item minecraft:raw_iron x1.000 c1.000]"
            + " | " + "out=[item minecraft:iron_ingot x1.000 c1.000]"
            + " | " + "spec=1/1";
    private static final String EXPECTED_HASH =
            "name=Coal Recipe"
            + " | " + "ticks=20.000"
            + " | " + "eut=0.000"
            + " | " + "tier=ULV"
            + " | " + "recipeTier=ULV"
            + " | " + "energy=NONE"
            + " | " + "generator=false"
            + " | " + "multiblock=false"
            + " | " + "category=somemod:default"
            + " | " + "icon=gtceu:coal_recipe"
            + " | " + "workstations=[]"
            + " | " + "circuit=-1"
            + " | " + "addons=0"
            + " | " + "in=[item minecraft:coal x3.000 c1.000]"
            + " | " + "out="
            + " | " + "spec=1/0";

    private record FakeRecipe(ResourceLocation category, ResourceLocation id, List<EmiIngredient> inputs, List<EmiStack> outputs) implements EmiRecipe {
        @Override public EmiRecipeCategory getCategory() { return new EmiRecipeCategory(category, null); }
        @Override public ResourceLocation getId() { return id; }
        @Override public List<EmiIngredient> getInputs() { return inputs; }
        @Override public List<EmiStack> getOutputs() { return outputs; }
        @Override public int getDisplayWidth() { return 100; }
        @Override public int getDisplayHeight() { return 100; }
        @Override public void addWidgets(WidgetHolder widgets) {}
        @Override public net.minecraft.world.item.crafting.Recipe<?> getBackingRecipe() { return null; }
    }
}
