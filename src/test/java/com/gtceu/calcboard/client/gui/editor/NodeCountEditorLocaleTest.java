package com.gtceu.calcboard.client.gui.editor;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

public class NodeCountEditorLocaleTest {

    @Test
    public void testCountsUseADotWhereTheComputerUsesAComma() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("da", "DK"));
            Assertions.assertEquals("8", NodeCountEditor.formatCount(8.0));
            Assertions.assertEquals("2.5", NodeCountEditor.formatCount(2.5));
            Assertions.assertEquals(2.25, Double.parseDouble(NodeCountEditor.formatCount(2.25)));
        } finally {
            Locale.setDefault(original);
        }
    }
}
