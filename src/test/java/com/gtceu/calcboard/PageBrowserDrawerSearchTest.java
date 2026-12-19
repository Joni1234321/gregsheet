package com.gtceu.calcboard;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Proxy;

public class PageBrowserDrawerSearchTest {

    private ClientGui.ScreenContext mockScreen;

    @BeforeEach
    public void setup() {
        ApiStorage.getInstance().getPageManager().resetToDefault();
        mockScreen = (ClientGui.ScreenContext) Proxy.newProxyInstance(
                ClientGui.ScreenContext.class.getClassLoader(),
                new Class<?>[]{ClientGui.ScreenContext.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("getHeaderBottomY".equals(name)) return 44;
                    if ("getScreenHeight".equals(name)) return 600;
                    if ("getScreenWidth".equals(name)) return 800;
                    return null;
                }
        );
    }

    @Test
    public void testSearchBoxClickGainsFocusAndConsumesInput() {
        ClientGuiPages.Browser drawer = new ClientGuiPages.Browser(mockScreen);
        drawer.setOpen(true);

        Assertions.assertNotNull(drawer.getSearchBox(), "Search box must be initialized");
        Assertions.assertFalse(drawer.getSearchBox().isFocused(), "Search box should initially be unfocused");
        Assertions.assertNull(drawer.getFocusedEditBox(), "Focused edit box should be null initially");

        int clickX = ClientGuiPages.Browser.DRAWER_X + 20;
        int clickY = 44 + 2 + 24 + 5;

        boolean handled = drawer.mouseClicked(clickX, clickY, 0);
        Assertions.assertTrue(handled, "Click within search box must be handled");
        Assertions.assertTrue(drawer.getSearchBox().isFocused(), "Search box must be focused after click");
        Assertions.assertEquals(drawer.getSearchBox(), drawer.getFocusedEditBox(), "Search box must be the focused edit box");

        int outsideX = ClientGuiPages.Browser.DRAWER_X + 20;
        int outsideY = 44 + 2 + 44 + 10;
        drawer.mouseClicked(outsideX, outsideY, 0);
        Assertions.assertFalse(drawer.getSearchBox().isFocused(), "Clicking outside search box must unfocus it");
        Assertions.assertNull(drawer.getFocusedEditBox());
    }

    @Test
    public void testSearchBoxRightClickClearsText() {
        ClientGuiPages.Browser drawer = new ClientGuiPages.Browser(mockScreen);
        drawer.setOpen(true);

        drawer.getSearchBox().setValue("filter query");
        Assertions.assertEquals("filter query", drawer.getSearchBox().getValue());

        int clickX = ClientGuiPages.Browser.DRAWER_X + 20;
        int clickY = 44 + 2 + 24 + 5;

        boolean handled = drawer.mouseClicked(clickX, clickY, 1);
        Assertions.assertTrue(handled);
        Assertions.assertTrue(drawer.getSearchBox().isFocused());
        Assertions.assertTrue(drawer.getSearchBox().getValue().isEmpty(), "Right click on search box should clear text");
    }

    @Test
    public void testEscapeKeyUnfocusesSearchBoxBeforeClosingDrawer() {
        ClientGuiPages.Browser drawer = new ClientGuiPages.Browser(mockScreen);
        drawer.setOpen(true);

        int clickX = ClientGuiPages.Browser.DRAWER_X + 20;
        int clickY = 44 + 2 + 24 + 5;
        drawer.mouseClicked(clickX, clickY, 0);
        Assertions.assertTrue(drawer.getSearchBox().isFocused());

        boolean handledEsc1 = drawer.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        Assertions.assertTrue(handledEsc1);
        Assertions.assertFalse(drawer.getSearchBox().isFocused(), "First Escape should unfocus search box");
        Assertions.assertTrue(drawer.isOpen(), "Drawer should remain open on first Escape");

        boolean handledEsc2 = drawer.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        Assertions.assertTrue(handledEsc2);
        Assertions.assertFalse(drawer.isOpen(), "Second Escape should close drawer");
    }

    @Test
    public void testEnterKeyUnfocusesSearchBox() {
        ClientGuiPages.Browser drawer = new ClientGuiPages.Browser(mockScreen);
        drawer.setOpen(true);

        int clickX = ClientGuiPages.Browser.DRAWER_X + 20;
        int clickY = 44 + 2 + 24 + 5;
        drawer.mouseClicked(clickX, clickY, 0);
        Assertions.assertTrue(drawer.getSearchBox().isFocused());

        boolean handledEnter = drawer.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        Assertions.assertTrue(handledEnter);
        Assertions.assertFalse(drawer.getSearchBox().isFocused(), "Enter should unfocus search box");
        Assertions.assertTrue(drawer.isOpen(), "Drawer should stay open after Enter");
    }

    @Test
    public void testTickDoesNotThrowWhenOpen() {
        ClientGuiPages.Browser drawer = new ClientGuiPages.Browser(mockScreen);
        drawer.setOpen(true);
        Assertions.assertDoesNotThrow(drawer::tick);
    }
}
