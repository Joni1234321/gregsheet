package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class MachineHardwareTemplateTest {

    @Test
    public void testTemplateExtractionAndApplication() {
        ResourceLocation ebfIcon = ResourceLocation.tryParse("gtceu:electric_blast_furnace");
        ApiModelNode sourceNode = ApiModelNode.create(ebfIcon, "Titanium Blast Recipe", 200, 480, ApiModelTypes.Voltage.HV);
        sourceNode.setTargetTier(ApiModelTypes.Voltage.EV);
        sourceNode.setParallel(4);
        sourceNode.setOverclockMode(ApiModelTypes.Overclock.PERFECT);
        sourceNode.setMultiblock(true);
        sourceNode.getProperties().set(ApiModelProps.TARGET_BATCH_AMOUNT, 64.0);

        ApiCatalogAddon coilAddon = new ApiCatalogAddon("gtceu:kanthal_coil", "Kanthal Coil", ApiCatalogAddon.Category.COIL, "", ResourceLocation.tryParse("gtceu:kanthal_coil"));
        sourceNode.getAddons().add(coilAddon);

        // Extract Template
        ApiCatalog.Template template = ApiCatalog.Template.fromNode(sourceNode);
        assertEquals(ApiModelTypes.Voltage.EV, template.getVoltageTier());
        assertEquals(4, template.getParallelLimit());
        assertEquals(ApiModelTypes.Overclock.PERFECT, template.getOverclockMode());
        assertTrue(template.isMultiblock());
        assertEquals(64.0, template.getProperties().get(ApiModelProps.TARGET_BATCH_AMOUNT));
        assertEquals(1, template.getAddons().size());

        // Create a new recipe template node (e.g. Tungsten Ingot)
        ResourceLocation tungstenIcon = ResourceLocation.tryParse("gtceu:tungsten_ingot");
        ApiModelNode tungstenRecipe = ApiModelNode.create(null, "Tungsten Ingot", 500, 1920, ApiModelTypes.Voltage.EV);

        // Apply template to new recipe
        ApiModelNode appliedNode = template.applyToRecipe(tungstenRecipe, 100.0, 150.0);
        assertNotNull(appliedNode);
        assertNotEquals(tungstenRecipe.getId(), appliedNode.getId());
        assertEquals(100.0, appliedNode.getPosX());
        assertEquals(150.0, appliedNode.getPosY());
        assertEquals(ebfIcon, appliedNode.getMachineIcon());
        assertEquals(ApiModelTypes.Voltage.EV, appliedNode.getTargetTier());
        assertEquals(4, appliedNode.getParallel());
        assertEquals(ApiModelTypes.Overclock.PERFECT, appliedNode.getOverclockMode());
        assertTrue(appliedNode.isMultiblock());
        assertEquals(64.0, appliedNode.getProperties().get(ApiModelProps.TARGET_BATCH_AMOUNT));
        assertEquals("Tungsten Ingot", appliedNode.getName());
        assertEquals(1, appliedNode.getAddons().size());
        assertEquals("Kanthal Coil", appliedNode.getAddons().get(0).getName());
    }

    @Test
    public void testTemplateNBTSerialization() {
        ResourceLocation machineIcon = ResourceLocation.tryParse("gtceu:chemical_reactor");
        ApiCatalog.Template template = new ApiCatalog.Template(
                "temp-1",
                "Chemical Reactor (HV 8x)",
                machineIcon,
                ApiModelTypes.Voltage.HV,
                ApiModelTypes.Overclock.STANDARD,
                8,
                ApiModelTypes.SteamMode.NONE,
                false
        );
        template.getProperties().set(ApiModelProps.TARGET_BATCH_AMOUNT, 32.0);

        CompoundTag tag = template.serializeNBT();
        ApiCatalog.Template loaded = ApiCatalog.Template.deserializeNBT(tag);

        assertEquals("temp-1", loaded.getTemplateId());
        assertEquals("Chemical Reactor (HV 8x)", loaded.getDisplayName());
        assertEquals(machineIcon, loaded.getMachineId());
        assertEquals(ApiModelTypes.Voltage.HV, loaded.getVoltageTier());
        assertEquals(ApiModelTypes.Overclock.STANDARD, loaded.getOverclockMode());
        assertEquals(8, loaded.getParallelLimit());
        assertFalse(loaded.isMultiblock());
        assertEquals(32.0, loaded.getProperties().get(ApiModelProps.TARGET_BATCH_AMOUNT));
    }
}
