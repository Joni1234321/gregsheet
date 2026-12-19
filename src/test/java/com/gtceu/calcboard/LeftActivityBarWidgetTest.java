package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class LeftActivityBarWidgetTest {

    @Test
    public void testClicksOutsideTheBarAreNotSwallowed() {
        ClientGuiWidgets.ActivityBar widget = new ClientGuiWidgets.ActivityBar(new ClientGuiScreen());

        Assertions.assertFalse(widget.mouseClicked(-10, 50, 0));
        Assertions.assertFalse(widget.mouseClicked(100, 50, 0));
        Assertions.assertFalse(widget.mouseClicked(10, -50, 0));
    }
}
