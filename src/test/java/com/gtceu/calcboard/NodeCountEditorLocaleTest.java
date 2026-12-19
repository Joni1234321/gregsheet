package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

public class NodeCountEditorLocaleTest {

    @Test
    public void testCountsUseADotWhereTheComputerUsesAComma() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("da", "DK"));
            Assertions.assertEquals("8", ClientGuiEditors.Count.formatCount(8.0));
            Assertions.assertEquals("2.5", ClientGuiEditors.Count.formatCount(2.5));
            Assertions.assertEquals(2.25, Double.parseDouble(ClientGuiEditors.Count.formatCount(2.25)));
        } finally {
            Locale.setDefault(original);
        }
    }
}
