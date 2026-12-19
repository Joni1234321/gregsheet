package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * RFC-036 회전 운동 동력원 및 에너지 변환기 분류 체계, 풍차 베어링 수식 연산 검증.
 */
class KineticTaxonomyAndWindmillTest {

    @Test
    @DisplayName("4대 키네틱 카테고리 식별자 및 키 정의 검증")
    void testKineticCategoryDefinitions() {
        assertEquals(4, CompatCreate.Kinetic.values().length);

        assertEquals("kinetic_source", CompatCreate.Kinetic.SOURCE.getId());
        assertEquals("fuel_kinetic_engine", CompatCreate.Kinetic.FUEL_ENGINE.getId());
        assertEquals("electric_motor", CompatCreate.Kinetic.MOTOR.getId());
        assertEquals("kinetic_alternator", CompatCreate.Kinetic.ALTERNATOR.getId());

        for (CompatCreate.Kinetic kc : CompatCreate.Kinetic.values()) {
            assertNotNull(kc.getCategoryId());
            assertEquals("gtcalcboard", kc.getCategoryId().getNamespace());
            assertNotNull(kc.getLangKey());
            assertNotNull(kc.getDefaultIcon());
        }
    }

    @Test
    @DisplayName("풍차 베어링 돛 개수별 RPM 및 SU 물리 수식 검증")
    void testWindmillStatsCalculation() {
        // 8 sails: 1 RPM, 512 SU
        CompatCreate.Stress.KineticStats s8 = CompatCreate.Stress.calculateWindmillStats(8);
        assertEquals(1, s8.rpm());
        assertEquals(512.0, s8.totalSu(), 1e-4);

        // 16 sails: 2 RPM, 1024 SU
        CompatCreate.Stress.KineticStats s16 = CompatCreate.Stress.calculateWindmillStats(16);
        assertEquals(2, s16.rpm());
        assertEquals(1024.0, s16.totalSu(), 1e-4);

        // 32 sails: 4 RPM, 2048 SU
        CompatCreate.Stress.KineticStats s32 = CompatCreate.Stress.calculateWindmillStats(32);
        assertEquals(4, s32.rpm());
        assertEquals(2048.0, s32.totalSu(), 1e-4);

        // 64 sails: 8 RPM, 4096 SU
        CompatCreate.Stress.KineticStats s64 = CompatCreate.Stress.calculateWindmillStats(64);
        assertEquals(8, s64.rpm());
        assertEquals(4096.0, s64.totalSu(), 1e-4);

        // 128 sails: 16 RPM, 8192 SU
        CompatCreate.Stress.KineticStats s128 = CompatCreate.Stress.calculateWindmillStats(128);
        assertEquals(16, s128.rpm());
        assertEquals(8192.0, s128.totalSu(), 1e-4);

        // Clamping checks (< 8 -> 8, > 128 -> 128)
        CompatCreate.Stress.KineticStats sMin = CompatCreate.Stress.calculateWindmillStats(2);
        assertEquals(1, sMin.rpm());
        assertEquals(512.0, sMin.totalSu(), 1e-4);

        CompatCreate.Stress.KineticStats sMax = CompatCreate.Stress.calculateWindmillStats(256);
        assertEquals(16, sMax.rpm());
        assertEquals(8192.0, sMax.totalSu(), 1e-4);
    }

    @Test
    @DisplayName("풍차 베어링 노드 속성 및 동적 돛 개수 변경 동기화 검증")
    void testWindmillNodeDynamicSails() {
        ResourceLocation itemId = ResourceLocation.tryParse("create:windmill_bearing");
        ApiModelNode node = CompatCreate.Recipes.createKineticGeneratorNode(itemId, "Windmill Bearing");
        assertNotNull(node);

        assertTrue(CompatCreate.Properties.isWindmill(node));
        assertEquals(8, node.getProperties().get(CompatCreate.Properties.WINDMILL_SAILS));
        assertEquals(1, node.getRpm());
        assertEquals(512.0, node.getBaseEUt(), 1e-4);
        assertEquals(1, node.getOutputs().size());
        assertTrue(node.getOutputs().get(0).isStressUnit());
        assertEquals(512.0, node.getOutputs().get(0).getAmount(), 1e-4);

        // Dynamically adjust to 64 sails
        CompatCreate.Properties.applyWindmillSails(node, 64);
        assertEquals(64, node.getProperties().get(CompatCreate.Properties.WINDMILL_SAILS));
        assertEquals(8, node.getRpm());
        assertEquals(8, node.getProperties().get(CompatCreate.Properties.BASE_GENERATOR_RPM));
        assertEquals(4096.0, node.getBaseEUt(), 1e-4);
        assertEquals(4096.0, node.getOutputs().get(0).getAmount(), 1e-4);
    }

    @Test
    @DisplayName("네이티브 카탈로그 레시피 출력에 머신 아이템이 포함되지 않고 순수 에너지 스택만 포함되는지 검증")
    void testNativeCatalogOutputsIntegrity() {
        ResourceLocation itemId = ResourceLocation.tryParse("create:large_water_wheel");
        ApiModelNode template = CompatCreate.Recipes.createKineticGeneratorNode(itemId, "Large Water Wheel");

        ApiModelRecipe.Searchable sr = ApiCatalog.NativeSearch.createRecipe(
                template,
                itemId,
                "gtcalcboard:kinetic_source",
                "Kinetic Source",
                () -> CompatCreate.Recipes.createKineticGeneratorNode(itemId, "Large Water Wheel")
        );

        assertNotNull(sr);
        assertTrue(sr.isSupported());
        assertEquals("create", sr.modId());

        // ApiModelNode instantiation via nodeSupplier
        assertTrue(sr.recipe() instanceof java.util.function.Supplier<?>);
        @SuppressWarnings("unchecked")
        var supplier = (java.util.function.Supplier<ApiModelNode>) sr.recipe();
        ApiModelNode node = supplier.get();
        assertNotNull(node);
        assertEquals(4, node.getRpm());
        assertEquals(512.0, node.getBaseEUt(), 1e-4);

        // Outputs in node should only be StressUnit, no machine items
        assertEquals(1, node.getOutputs().size());
        assertTrue(node.getOutputs().get(0).isStressUnit());
        assertEquals(512.0, node.getOutputs().get(0).getAmount(), 1e-4);
    }

    @Test
    @DisplayName("CompatCreate 네이티브 카탈로그 수집 검증 (8대 후보 정상 등록)")
    void testCreateModAdapterNativeCatalogCollection() {
        com.gtceu.calcboard.ApiUtil.ModCompat.setTestOverride("create", true);
        com.gtceu.calcboard.ApiUtil.ModCompat.setTestOverride("createaddition", true);
        try {
            CompatCreate adapter = new CompatCreate();
            List<ApiModelRecipe.Searchable> list = new ArrayList<>();
            adapter.collectNativeCatalogRecipes(list);

            assertFalse(list.isEmpty());
            assertEquals(8, list.size());
            for (ApiModelRecipe.Searchable sr : list) {
                assertTrue("create".equals(sr.modId()) || "createaddition".equals(sr.modId()));
                assertTrue(sr.isSupported());
                assertNotNull(sr.recipeId());
                assertTrue(sr.recipe() instanceof java.util.function.Supplier<?>);
            }
        } finally {
            com.gtceu.calcboard.ApiUtil.ModCompat.clearTestOverrides();
        }
    }
}
