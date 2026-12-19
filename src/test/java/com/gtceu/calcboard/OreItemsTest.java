package com.gtceu.calcboard;

import com.gtceu.calcboard.ApiSolverOres.Items.Form;
import com.gtceu.calcboard.ApiSolverOres.Items.MaterialChange;
import com.gtceu.calcboard.ApiSolverOres.Items.OreItem;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class OreItemsTest {

    private static OreItem parse(String id) {
        return ApiSolverOres.Items.parse(ResourceLocation.tryParse(id));
    }

    @Test
    public void readsEveryStageOfOreProcessing() {
        assertEquals(new OreItem(Form.ORE, "iron", ""), parse("minecraft:iron_ore"));
        assertEquals(new OreItem(Form.RAW, "iron", ""), parse("minecraft:raw_iron"));
        assertEquals(new OreItem(Form.RAW_BLOCK, "iron", ""), parse("minecraft:raw_iron_block"));
        assertEquals(new OreItem(Form.CRUSHED, "yellow_limonite", ""), parse("gtceu:crushed_yellow_limonite_ore"));
        assertEquals(new OreItem(Form.PURIFIED, "iron", ""), parse("gtceu:purified_iron_ore"));
        assertEquals(new OreItem(Form.REFINED, "iron", ""), parse("gtceu:refined_iron_ore"));
    }

    @Test
    public void separatesTheRockFromTheMaterial() {
        assertEquals(new OreItem(Form.ORE, "iron", "deepslate"), parse("minecraft:deepslate_iron_ore"));
        assertEquals(new OreItem(Form.ORE, "tin", "red_granite"), parse("gtceu:red_granite_tin_ore"));
        assertEquals(new OreItem(Form.ORE, "gold", "nether"), parse("minecraft:nether_gold_ore"));
        assertEquals(new OreItem(Form.ORE, "nether_quartz", ""), parse("minecraft:nether_quartz_ore"));
        assertEquals(new OreItem(Form.ORE, "nether_quartz", "netherrack"), parse("gtceu:netherrack_nether_quartz_ore"));
    }

    @Test
    public void ignoresOtherItems() {
        assertNull(parse("gtceu:iron_dust"));
        assertNull(parse("minecraft:iron_ingot"));
        assertNull(parse("gtceu:raw_rubber_dust"));
        assertNull(ApiSolverOres.Items.parse(null));
    }

    @Test
    public void renamesWholeWordsOnly() {
        MaterialChange tinToCopper = new MaterialChange("tin", "copper");
        assertEquals("copper_dust", ApiSolverOres.Items.rename("tin_dust", tinToCopper));
        assertEquals("crushed_copper_ore", ApiSolverOres.Items.rename("crushed_tin_ore", tinToCopper));
        assertEquals("platinum_dust", ApiSolverOres.Items.rename("platinum_dust", tinToCopper));
        assertFalse(ApiSolverOres.Items.mentions(ResourceLocation.tryParse("gtceu:platinum_dust"), "tin"));
        assertTrue(ApiSolverOres.Items.mentions(ResourceLocation.tryParse("gtceu:tin_dust"), "tin"));
    }

    private static MaterialChange change(String from, String to) {
        return ApiSolverOres.Items.changeBetween(ResourceLocation.tryParse(from), ResourceLocation.tryParse(to));
    }

    @Test
    public void findsWhatChangedBetweenTwoItems() {
        assertEquals(new MaterialChange("iron", "copper"), change("minecraft:iron_ore", "minecraft:deepslate_copper_ore"));
        assertEquals(new MaterialChange("nickel", "gold"), change("gtceu:nickel_dust", "gtceu:gold_dust"));
        assertEquals(new MaterialChange("limonite", "yellow_limonite"), change("gtceu:limonite_dust", "gtceu:yellow_limonite_dust"));
        assertEquals(new MaterialChange("iron", "coal"), change("gtceu:iron", "minecraft:coal"));
    }
}
