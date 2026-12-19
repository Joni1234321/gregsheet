package com.gtceu.calcboard.client.gui.widget;

import com.gtceu.calcboard.api.storage.BoardManager;
import com.gtceu.calcboard.client.gui.BoardScreen;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

public class HotkeyHudWidgetScrollTest {
    private static final int SCREEN_HEIGHT = 480;
    private static final int PANEL_BOTTOM = SCREEN_HEIGHT - AdaptiveStatusBar.BAR_HEIGHT - 6;
    private static final int PANEL_HEIGHT = 244;
    private static final int PANEL_TOP = PANEL_BOTTOM - PANEL_HEIGHT;
    private static final int INSIDE_X = LeftActivityBarWidget.BAR_WIDTH + 50;

    private boolean wasExpanded;
    private HotkeyHudWidget widget;

    @BeforeEach
    public void setUp() {
        wasExpanded = BoardManager.getInstance().isHotkeyHudExpanded();
        BoardScreen screen = new BoardScreen();
        screen.width = 854;
        screen.height = SCREEN_HEIGHT;
        widget = new HotkeyHudWidget(screen);
        widget.setExpanded(true);
    }

    @AfterEach
    public void tearDown() {
        BoardManager.getInstance().setHotkeyHudExpanded(wasExpanded);
    }

    @Test
    public void testScrollAreaMatchesThePanel() throws Exception {
        Assertions.assertTrue(widget.mouseScrolled(INSIDE_X, PANEL_TOP + 1, -1));
        Assertions.assertTrue(widget.mouseScrolled(INSIDE_X, PANEL_BOTTOM - 1, -1));

        double before = scrollY();
        Assertions.assertFalse(widget.mouseScrolled(INSIDE_X, PANEL_TOP - 1, -1));
        Assertions.assertFalse(widget.mouseScrolled(INSIDE_X, PANEL_BOTTOM + 1, -1));
        Assertions.assertEquals(before, scrollY());
    }

    @Test
    public void testScrollStopsAtTheTopAndIgnoresAClosedPanel() throws Exception {
        Assertions.assertTrue(widget.mouseScrolled(INSIDE_X, PANEL_TOP + 100, 1));
        Assertions.assertEquals(0, scrollY());

        widget.setExpanded(false);
        Assertions.assertFalse(widget.mouseScrolled(INSIDE_X, PANEL_TOP + 100, -1));
        Assertions.assertEquals(0, scrollY());
    }

    private double scrollY() throws Exception {
        Field field = HotkeyHudWidget.class.getDeclaredField("scrollY");
        field.setAccessible(true);
        return field.getDouble(widget);
    }
}
