package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(TestMinecraftBootstrap.class)
public class ContextualNudgeTest {

    private ClientTutorial.Nudges nudgeMgr;
    private ApiStorage bm;

    @BeforeEach
    public void setUp() {
        ClientTutorial.getInstance().stopTutorial();
        nudgeMgr = ClientTutorial.Nudges.getInstance();
        nudgeMgr.resetSeenNudges();
        nudgeMgr.setNudgesEnabled(true);
        bm = ApiStorage.getInstance();
        bm.resetToDefault();
    }

    @AfterEach
    public void tearDown() {
        if (nudgeMgr != null) {
            nudgeMgr.resetSeenNudges();
            nudgeMgr.setNudgesEnabled(true);
        }
        if (bm != null) {
            bm.resetToDefault();
        }
    }

    @Test
    public void testRegistryDefaults() {
        Assertions.assertTrue(nudgeMgr.isNudgesEnabled());
        Assertions.assertNull(nudgeMgr.getActiveNudge());
        Assertions.assertFalse(nudgeMgr.hasSeenNudge("nudge_auto_connect"));
        Assertions.assertFalse(nudgeMgr.hasSeenNudge("nudge_wire_reroute"));
        Assertions.assertFalse(nudgeMgr.hasSeenNudge("nudge_loop_damped"));
        Assertions.assertFalse(nudgeMgr.hasSeenNudge("nudge_byproduct_void"));
        Assertions.assertFalse(nudgeMgr.hasSeenNudge("nudge_module_subpage"));
    }

    @Test
    public void testAutoConnectTrigger() {
        ApiStoragePages.Page page = bm.getActivePage();
        ApiModelNode n1 = ApiModelNode.create("Node 1", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        ApiModelNode n2 = ApiModelNode.create("Node 2", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        page.getGraph().addNode(n1);
        page.getGraph().addNode(n2);

        nudgeMgr.checkTriggers(page);
        ClientTutorial.Nudge active = nudgeMgr.getActiveNudge();
        Assertions.assertNotNull(active);
        Assertions.assertEquals("nudge_auto_connect", active.nudgeId());
        Assertions.assertEquals(ClientTutorial.NudgeTrigger.AUTO_CONNECT, active.triggerType());
        Assertions.assertTrue(nudgeMgr.hasSeenNudge("nudge_auto_connect"));

        // Second check must not duplicate
        nudgeMgr.dismissActiveNudge();
        nudgeMgr.checkTriggers(page);
        Assertions.assertNull(nudgeMgr.getActiveNudge());
    }

    @Test
    public void testWireRerouteTrigger() {
        ApiStoragePages.Page page = bm.getActivePage();
        ApiModelNode n1 = ApiModelNode.create("Node Left", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        n1.setPos(0, 0);
        ApiModelNode n2 = ApiModelNode.create("Node Right", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        n2.setPos(300, 0); // distance 300 >= 250
        page.getGraph().addNode(n1);
        page.getGraph().addNode(n2);
        page.getGraph().addConnection(n1.getId(), 0, n2.getId(), 0);

        nudgeMgr.checkTriggers(page);
        ClientTutorial.Nudge active = nudgeMgr.getActiveNudge();
        Assertions.assertNotNull(active);
        Assertions.assertEquals("nudge_wire_reroute", active.nudgeId());
        Assertions.assertEquals(ClientTutorial.NudgeTrigger.WIRE_REROUTE, active.triggerType());
    }

    @Test
    public void testLoopDampedTrigger() {
        ApiStoragePages.Page page = bm.getActivePage();
        ApiModelNode reactor = ApiModelNode.create("Reactor", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        reactor.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:water"), "Water", 1000.0, 1.0));
        reactor.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:acid"), "Acid", 1000.0, 1.0));

        ApiModelNode washer = ApiModelNode.create("Washer", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        washer.addInput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:acid"), "Acid", 1000.0, 1.0));
        washer.addOutput(ApiModelRecipe.Stack.fluid(ResourceLocation.tryParse("gtceu:water"), "Water", 800.0, 1.0));

        page.getGraph().addNode(reactor);
        page.getGraph().addNode(washer);
        page.getGraph().addConnection(reactor.getId(), 0, washer.getId(), 0);
        page.getGraph().addConnection(washer.getId(), 0, reactor.getId(), 0);

        nudgeMgr.checkTriggers(page);
        ClientTutorial.Nudge active = nudgeMgr.getActiveNudge();
        Assertions.assertNotNull(active);
        Assertions.assertEquals("nudge_loop_damped", active.nudgeId());
        Assertions.assertEquals(ClientTutorial.NudgeTrigger.LOOP_DAMPED, active.triggerType());
    }

    @Test
    public void testByproductVoidTrigger() {
        ApiStoragePages.Page page = bm.getActivePage();
        ApiModelNode producer = ApiModelNode.create("Producer", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        producer.addOutput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 100.0));
        page.getGraph().addNode(producer);

        ApiModelNode consumer = ApiModelNode.create("Consumer", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        consumer.addInput(ApiModelRecipe.Stack.item(ResourceLocation.tryParse("minecraft:iron_ingot"), "Iron Ingot", 40.0));
        page.getGraph().addNode(consumer);

        page.getGraph().addConnection(producer.getId(), 0, consumer.getId(), 0);

        nudgeMgr.checkTriggers(page);
        ClientTutorial.Nudge active = nudgeMgr.getActiveNudge();
        Assertions.assertNotNull(active);
        Assertions.assertEquals("nudge_byproduct_void", active.nudgeId());

        // When voided, it should not trigger if reset
        producer.setOutputPortVoided(0, true);
        nudgeMgr.resetSeenNudges();
        nudgeMgr.checkTriggers(page);
        Assertions.assertNull(nudgeMgr.getActiveNudge());
    }

    @Test
    public void testModuleSubpageTrigger() {
        ApiStoragePages.Page page = bm.getActivePage();
        ApiModelNode module = ApiModelNode.create("Module Card", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        module.setModule(true);
        module.setSubPageId("sub_page_123");
        page.getGraph().addNode(module);

        nudgeMgr.checkTriggers(page);
        ClientTutorial.Nudge active = nudgeMgr.getActiveNudge();
        Assertions.assertNotNull(active);
        Assertions.assertEquals("nudge_module_subpage", active.nudgeId());
    }

    @Test
    public void testNudgeToggleAndDismissal() {
        nudgeMgr.setNudgesEnabled(false);
        Assertions.assertFalse(nudgeMgr.isNudgesEnabled());

        boolean triggered = nudgeMgr.triggerNudge("nudge_auto_connect");
        Assertions.assertFalse(triggered, "Disabled manager must refuse trigger");
        Assertions.assertNull(nudgeMgr.getActiveNudge());

        nudgeMgr.setNudgesEnabled(true);
        triggered = nudgeMgr.triggerNudge("nudge_auto_connect");
        Assertions.assertTrue(triggered);
        Assertions.assertNotNull(nudgeMgr.getActiveNudge());

        nudgeMgr.dismissActiveNudge();
        Assertions.assertNull(nudgeMgr.getActiveNudge());
    }

    @Test
    public void testConcurrentTriggersDoNotOverwriteOrBurnUnseen() {
        ApiStoragePages.Page page = bm.getActivePage();
        // Condition 1: 2 nodes without wire (auto-connect)
        ApiModelNode n1 = ApiModelNode.create("Node 1", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        ApiModelNode n2 = ApiModelNode.create("Node 2", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        page.getGraph().addNode(n1);
        page.getGraph().addNode(n2);

        // Condition 2: Module node (module subpage hint)
        ApiModelNode module = ApiModelNode.create("Module", 20.0, 32.0, ApiModelTypes.Voltage.LV);
        module.setModule(true);
        module.setSubPageId("sub_999");
        page.getGraph().addNode(module);

        // First scan: triggers auto_connect
        nudgeMgr.checkTriggers(page);
        ClientTutorial.Nudge active = nudgeMgr.getActiveNudge();
        Assertions.assertNotNull(active);
        Assertions.assertEquals("nudge_auto_connect", active.nudgeId(), "First eligible nudge must be presented");
        Assertions.assertTrue(nudgeMgr.hasSeenNudge("nudge_auto_connect"));
        Assertions.assertFalse(nudgeMgr.hasSeenNudge("nudge_module_subpage"), "Secondary nudge must NOT be marked seen prematurely");

        // Dismiss first nudge: second scan should now present secondary nudge
        nudgeMgr.dismissActiveNudge();
        nudgeMgr.checkTriggers(page);
        ClientTutorial.Nudge secondActive = nudgeMgr.getActiveNudge();
        Assertions.assertNotNull(secondActive);
        Assertions.assertEquals("nudge_module_subpage", secondActive.nudgeId(), "Secondary nudge must be presented on subsequent interval");
        Assertions.assertTrue(nudgeMgr.hasSeenNudge("nudge_module_subpage"));
    }

    @Test
    public void testToastClickActions() {
        nudgeMgr.triggerNudge("nudge_auto_connect");
        Assertions.assertNotNull(nudgeMgr.getActiveNudge());

        // Toast at screenW=800, screenH=600:
        // TOAST_WIDTH = 300, TOAST_HEIGHT = 48
        // x = 800 - 300 - 16 = 484, y = 600 - 48 - 16 = 536
        // Close button: mouseX >= 484 + 300 - 20 = 764, mouseY <= 536 + 18 = 554

        // 1. Close button click: dismisses without starting chapter
        boolean handled = com.gtceu.calcboard.ClientTutorial.NudgeToast.mouseClicked(null, 800, 600, 770, 545, 0);
        Assertions.assertTrue(handled);
        Assertions.assertNull(nudgeMgr.getActiveNudge(), "Close click must dismiss toast");
        Assertions.assertFalse(ClientTutorial.getInstance().isActive(), "Close click must not start tutorial");

        // 2. Toast body click: dismisses and shortcuts to related chapter
        nudgeMgr.resetSeenNudges();
        nudgeMgr.triggerNudge("nudge_auto_connect");
        Assertions.assertNotNull(nudgeMgr.getActiveNudge());

        handled = com.gtceu.calcboard.ClientTutorial.NudgeToast.mouseClicked(null, 800, 600, 500, 550, 0);
        Assertions.assertTrue(handled);
        Assertions.assertNull(nudgeMgr.getActiveNudge(), "Body click must dismiss toast");
        Assertions.assertTrue(ClientTutorial.getInstance().isChapterActive(), "Body click must shortcut to related chapter");
        Assertions.assertEquals("ch2_wiring", ClientTutorial.getInstance().getActiveChapterId());
    }
}
