package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

@ExtendWith(TestMinecraftBootstrap.class)
public class RecipeInitialTierClampingTest {

    @BeforeEach
    public void setUp() {
        ApiCatalogCapabilities.getInstance().reset();
    }

    @Test
    public void initialTargetTierCannotBeLowerThanRecipeTier() {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:macerator"), "HV Macerating", 100.0, 480.0, ApiModelTypes.Voltage.HV);
        node.setAvailableWorkstations(List.of(
                ResourceLocation.tryParse("gtceu:lv_macerator"),
                ResourceLocation.tryParse("gtceu:mv_macerator"),
                ResourceLocation.tryParse("gtceu:hv_macerator")
        ));

        var adapter = ApiMods.getAdapterForNode(node);
        Assertions.assertNotNull(adapter);

        ApiModelTypes.Voltage sanitized = adapter.sanitizeTargetTier(node, ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(ApiModelTypes.Voltage.HV, sanitized);

        node.setTargetTier(ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(ApiModelTypes.Voltage.HV, node.getTargetTier());
    }

    @Test
    public void initialTargetTierClampedToWorkstationMinimumTierWhenEUtIsLow() {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:autoclave"), "Autoclave Crystallizing", 100.0, 24.0, ApiModelTypes.Voltage.LV);
        node.setAvailableWorkstations(List.of(
                ResourceLocation.tryParse("gtceu:mv_autoclave"),
                ResourceLocation.tryParse("gtceu:hv_autoclave"),
                ResourceLocation.tryParse("gtceu:ev_autoclave")
        ));

        var adapter = ApiMods.getAdapterForNode(node);
        Assertions.assertNotNull(adapter);

        ApiModelTypes.Voltage minWsTier = adapter.getMinimumWorkstationTier(node);
        Assertions.assertEquals(ApiModelTypes.Voltage.MV, minWsTier);

        ApiModelTypes.Voltage sanitized = adapter.sanitizeTargetTier(node, ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(ApiModelTypes.Voltage.MV, sanitized);

        node.setTargetTier(ApiModelTypes.Voltage.LV);
        Assertions.assertEquals(ApiModelTypes.Voltage.MV, node.getTargetTier());
    }

    @Test
    public void onMachineIconChangedDoesNotDowngradeTargetTierBelowRecipeTier() {
        ApiModelNode node = ApiModelNode.create(ResourceLocation.tryParse("gtceu:macerator"), "HV Macerating", 100.0, 480.0, ApiModelTypes.Voltage.HV);
        node.setAvailableWorkstations(List.of(
                ResourceLocation.tryParse("gtceu:lv_macerator"),
                ResourceLocation.tryParse("gtceu:mv_macerator"),
                ResourceLocation.tryParse("gtceu:hv_macerator")
        ));

        node.setTargetTier(ApiModelTypes.Voltage.HV);
        node.setMachineIcon(ResourceLocation.tryParse("gtceu:lv_macerator"));

        Assertions.assertTrue(node.getTargetTier().ordinal() >= ApiModelTypes.Voltage.HV.ordinal());
    }

    @Test
    public void ulvRecipeClampedToMinimumWorkstationTier() {
        ApiModelNode rockBreaker = ApiModelNode.create(ResourceLocation.tryParse("gtceu:rock_breaker"), "Rock Breaker", 16.0, 7.0, ApiModelTypes.Voltage.ULV);
        rockBreaker.setAvailableWorkstations(List.of(
                ResourceLocation.tryParse("gtceu:lp_steam_rock_breaker"),
                ResourceLocation.tryParse("gtceu:hp_steam_rock_breaker"),
                ResourceLocation.tryParse("gtceu:lv_rock_breaker")
        ));

        var adapter = ApiMods.getAdapterForNode(rockBreaker);
        Assertions.assertNotNull(adapter);

        ApiModelTypes.Voltage minWsTier = adapter.getMinimumWorkstationTier(rockBreaker);
        Assertions.assertEquals(ApiModelTypes.Voltage.LV, minWsTier);

        ApiModelTypes.Voltage sanitized = adapter.sanitizeTargetTier(rockBreaker, ApiModelTypes.Voltage.ULV);
        Assertions.assertEquals(ApiModelTypes.Voltage.LV, sanitized);

        rockBreaker.setTargetTier(ApiModelTypes.Voltage.ULV);
        Assertions.assertEquals(ApiModelTypes.Voltage.LV, rockBreaker.getTargetTier());
        Assertions.assertEquals(ResourceLocation.tryParse("gtceu:lv_rock_breaker"), rockBreaker.getMachineIcon());
        Assertions.assertNull(adapter.getWorkstationForTier(rockBreaker, ApiModelTypes.Voltage.ULV));
    }
}
