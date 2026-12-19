package com.gtceu.calcboard;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

public class Ae2ItemTooltipRegressionTest {

    @BeforeEach
    public void setup() {
        ApiStorage.getInstance().resetToDefault();
        IntegrationAe2.Patterns.getInstance().clear();
    }

    @Test
    public void testNonPatternItemDoesNotDisplayAe2LinkedPageTooltip() {
        ApiStoragePages.Page page = ApiStorage.getInstance().addPage("Page 1");
        ApiModelNode node = ApiModelNode.create("Crystalline Extractor", 20.0, 30.0, ApiModelTypes.Voltage.MV);
        node.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:amethyst_shard"), "Amethyst Shard", 1.0, 1.0));
        page.getGraph().addNode(node);

        ItemStack amethystStack = new ItemStack(Items.AMETHYST_SHARD);
        List<Component> tooltipLines = new ArrayList<>();
        ItemTooltipEvent event = new ItemTooltipEvent(amethystStack, null, tooltipLines, TooltipFlag.Default.NORMAL);

        IntegrationAe2Gui.CraftConfirm.onItemTooltip(event);

        boolean hasAe2LinkedTooltip = tooltipLines.stream()
                .map(Component::getString)
                .anyMatch(line -> line.contains("⚡") || line.contains("연동됨") || line.contains("Linked"));

        Assertions.assertFalse(hasAe2LinkedTooltip, "Regular item should never display AE2 linked page tooltip even if board produces it");
    }
}
