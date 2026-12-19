package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public class AddonCatalogComparatorTest {

    @Test
    public void testTimSortGeneralContractCompliance() {
        List<ApiCatalogAddon> sampleAddons = createComplexAddonPool();

        Random random = new Random(42);
        for (int i = 0; i < 200; i++) {
            List<ApiCatalogAddon> list = new ArrayList<>(sampleAddons);
            Collections.shuffle(list, random);
            Assertions.assertDoesNotThrow(() -> list.sort(ClientDialogAddons.Sorting.INSTANCE));
        }
    }

    @Test
    public void testOrderingHierarchyAndResetCards() {
        ApiCatalogAddon resetRotor = new ApiCatalogAddon("gtceu:rotor_standard", "Standard Rotor (Reset)", ApiCatalogAddon.Category.ROTOR, "", null);
        ApiCatalogAddon resetReflector = new ApiCatalogAddon("gtceu:reflector_none", "No Reflector (Reset)", ApiCatalogAddon.Category.REFLECTOR, "", null);

        CompatGregtechAddons.Coil cupronickel = new CompatGregtechAddons.Coil("gtceu:coil_cupronickel", "Cupronickel Coil", "", null);
        cupronickel.setCoilTemperature(1800);

        CompatGregtechAddons.Coil kanthal = new CompatGregtechAddons.Coil("gtceu:coil_kanthal", "Kanthal Coil", "", null);
        kanthal.setCoilTemperature(2700);

        CompatGregtechAddons.Coil nichrome = new CompatGregtechAddons.Coil("gtceu:coil_nichrome", "Nichrome Coil", "", null);
        nichrome.setCoilTemperature(3600);

        CompatGregtechAddons.Hatch lvHatch = new CompatGregtechAddons.Hatch("gtceu:lv_input_bus", "LV Input Bus", "", null);
        lvHatch.setTier(ApiModelTypes.Voltage.LV);

        CompatGregtechAddons.Hatch mvHatch = new CompatGregtechAddons.Hatch("gtceu:mv_input_bus", "MV Input Bus", "", null);
        mvHatch.setTier(ApiModelTypes.Voltage.MV);

        List<ApiCatalogAddon> list = new ArrayList<>();
        list.add(kanthal);
        list.add(resetReflector);
        list.add(mvHatch);
        list.add(nichrome);
        list.add(resetRotor);
        list.add(lvHatch);
        list.add(cupronickel);

        list.sort(ClientDialogAddons.Sorting.INSTANCE);

        Assertions.assertTrue(list.get(0).getId().equals("gtceu:rotor_standard") || list.get(0).getId().equals("gtceu:reflector_none"));
        Assertions.assertTrue(list.get(1).getId().equals("gtceu:rotor_standard") || list.get(1).getId().equals("gtceu:reflector_none"));

        int idxCupro = list.indexOf(cupronickel);
        int idxKanthal = list.indexOf(kanthal);
        int idxNichrome = list.indexOf(nichrome);
        Assertions.assertTrue(idxCupro < idxKanthal);
        Assertions.assertTrue(idxKanthal < idxNichrome);

        int idxLv = list.indexOf(lvHatch);
        int idxMv = list.indexOf(mvHatch);
        Assertions.assertTrue(idxLv < idxMv);
    }

    private List<ApiCatalogAddon> createComplexAddonPool() {
        List<ApiCatalogAddon> list = new ArrayList<>();

        list.add(new ApiCatalogAddon("gtceu:rotor_standard", "Standard Rotor", ApiCatalogAddon.Category.ROTOR, "", null));
        list.add(new ApiCatalogAddon("gtceu:reflector_none", "None", ApiCatalogAddon.Category.REFLECTOR, "", null));

        int[] temps = {1800, 2700, 3600, 4500, 5400, 7200, 9000, 10800};
        String[] coilNames = {"Z-Cupronickel", "A-Kanthal", "M-Nichrome", "T-RTM Alloy", "B-HSS-G", "N-Naquadah", "C-Trinium", "O-Tritanium"};
        for (int i = 0; i < temps.length; i++) {
            CompatGregtechAddons.Coil coil = new CompatGregtechAddons.Coil("gtceu:coil_" + i, coilNames[i], "", null);
            coil.setCoilTemperature(temps[i]);
            list.add(coil);
        }

        for (int tier = 1; tier <= 5; tier++) {
            list.add(new CompatGregtechAddons.Reflector("gtceu:reflector_" + tier, "Reflector Tier " + tier, "", null, tier));
        }

        ApiModelTypes.Voltage[] tiers = {ApiModelTypes.Voltage.ULV, ApiModelTypes.Voltage.LV, ApiModelTypes.Voltage.MV, ApiModelTypes.Voltage.HV, ApiModelTypes.Voltage.EV, ApiModelTypes.Voltage.IV, ApiModelTypes.Voltage.LuV, ApiModelTypes.Voltage.ZPM, ApiModelTypes.Voltage.UV};
        for (ApiModelTypes.Voltage tier : tiers) {
            CompatGregtechAddons.Hatch hatch = new CompatGregtechAddons.Hatch("gtceu:hatch_" + tier.name().toLowerCase(), "Hatch " + tier.name(), "", null);
            hatch.setTier(tier);
            list.add(hatch);

            list.add(new CompatGregtechAddons.EnergyHatch("gtceu:energy_" + tier.name().toLowerCase(), "Energy " + tier.name(), "", null, tier, 1));
        }

        for (int par = 1; par <= 64; par *= 2) {
            ApiCatalogAddon parAddon = new ApiCatalogAddon("gtceu:parallel_" + par, "Parallel " + par, ApiCatalogAddon.Category.PARALLEL, "", null);
            parAddon.setParallelMultiplier(par);
            list.add(parAddon);
        }

        for (int c = 0; c < 15; c++) {
            list.add(new ApiCatalogAddon("custom:mod_" + c, "Custom Mod " + (15 - c), ApiCatalogAddon.Category.CUSTOM, "", null));
        }

        return list;
    }
}
