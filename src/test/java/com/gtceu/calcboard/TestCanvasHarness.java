package com.gtceu.calcboard;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Assertions;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Headless test harness providing fluent APIs for simulated canvas gestures and hardware transition checks.
 */
public final class TestCanvasHarness {

    private final ClientGuiInput.StateMachine stateMachine;
    private final TestInteractionContext context;
    private final ApiStoragePages.Page activePage;

    private double lastMouseX = 0;
    private double lastMouseY = 0;

    public TestCanvasHarness() {
        this(ApiStoragePages.Page.createDefault("Harness Page"));
    }

    public TestCanvasHarness(ApiStoragePages.Page page) {
        this.activePage = page != null ? page : ApiStorage.getInstance().getActivePage();
        this.context = new TestInteractionContext(this.activePage);
        this.stateMachine = new ClientGuiInput.StateMachine(this.context);
        this.context.rebuildWidgets();
    }

    public TestCanvasHarness mouseDown(double canvasX, double canvasY, int button) {
        this.lastMouseX = canvasX;
        this.lastMouseY = canvasY;
        stateMachine.dispatchMouseDown(canvasX, canvasY, button);
        return this;
    }

    public TestCanvasHarness mouseDrag(double canvasX, double canvasY, int button, double dx, double dy) {
        this.lastMouseX = canvasX;
        this.lastMouseY = canvasY;
        stateMachine.dispatchMouseDrag(canvasX, canvasY, button, dx, dy);
        return this;
    }

    public TestCanvasHarness mouseDrag(double canvasX, double canvasY) {
        return mouseDrag(canvasX, canvasY, 0, canvasX - lastMouseX, canvasY - lastMouseY);
    }

    public TestCanvasHarness mouseUp(double canvasX, double canvasY, int button) {
        this.lastMouseX = canvasX;
        this.lastMouseY = canvasY;
        stateMachine.dispatchMouseUp(canvasX, canvasY, button);
        return this;
    }

    public TestCanvasHarness mouseUp() {
        return mouseUp(lastMouseX, lastMouseY, 0);
    }

    public TestCanvasHarness click(double canvasX, double canvasY, int button) {
        mouseDown(canvasX, canvasY, button);
        mouseUp(canvasX, canvasY, button);
        return this;
    }

    public TestCanvasHarness pressKey(int keyCode, int modifiers) {
        stateMachine.dispatchKeyPressed(keyCode, 0, modifiers);
        return this;
    }

    public TestCanvasHarness pressKey(int keyCode) {
        return pressKey(keyCode, 0);
    }

    public TestCanvasHarness boxSelect(double startX, double startY, double endX, double endY) {
        mouseDown(startX, startY, 0);
        mouseDrag(endX, endY, 0, endX - startX, endY - startY);
        mouseUp(endX, endY, 0);
        return this;
    }

    public TestCanvasHarness startDragNode(String nodeId) {
        ClientGuiNode widget = getWidget(nodeId);
        if (widget != null) {
            double startX = widget.getNode().getPosX() + 30;
            double startY = widget.getNode().getPosY() + 10;
            mouseDown(startX, startY, 0);
        }
        return this;
    }

    public TestCanvasHarness dragNode(String nodeId, double deltaX, double deltaY) {
        ClientGuiNode widget = getWidget(nodeId);
        if (widget != null) {
            double startX = widget.getNode().getPosX() + 30;
            double startY = widget.getNode().getPosY() + 10;
            mouseDown(startX, startY, 0);
            mouseDrag(startX + deltaX, startY + deltaY, 0, deltaX, deltaY);
            mouseUp(startX + deltaX, startY + deltaY, 0);
        }
        return this;
    }

    public TestCanvasHarness startWire(String nodeId, int portIndex) {
        return startWire(nodeId, portIndex, false);
    }

    public TestCanvasHarness startWire(String nodeId, int portIndex, boolean isInput) {
        double[] center = getPortCenter(nodeId, isInput, portIndex);
        mouseDown(center[0], center[1], 0);
        return this;
    }

    public TestCanvasHarness connectWire(String sourceNodeId, int sourcePort, String targetNodeId, int targetPort) {
        double[] src = getPortCenter(sourceNodeId, false, sourcePort);
        double[] tgt = getPortCenter(targetNodeId, true, targetPort);
        mouseDown(src[0], src[1], 0);
        mouseDrag(tgt[0], tgt[1], 0, tgt[0] - src[0], tgt[1] - src[1]);
        mouseUp(tgt[0], tgt[1], 0);
        return this;
    }

    public TestCanvasHarness changeMachine(String nodeId, ResourceLocation newWorkstation) {
        ApiModelNode node = getNode(nodeId);
        if (node != null && newWorkstation != null) {
            ApiModelNodeLogic.HardwareSync.reconcileForMachine(node, newWorkstation);
            context.rebuildWidgets();
        }
        return this;
    }

    public TestCanvasHarness setVoltageTier(String nodeId, ApiModelTypes.Voltage tier) {
        ApiModelNode node = getNode(nodeId);
        if (node != null && tier != null) {
            node.setTargetTier(tier);
            ApiModelNodeLogic.HardwareSync.clampParallel(node);
            node.markOverclockDirty();
            context.rebuildWidgets();
        }
        return this;
    }

    public TestCanvasHarness attachAddon(String nodeId, ApiCatalogAddon addon) {
        ApiModelNode node = getNode(nodeId);
        if (node != null && addon != null) {
            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            if (adapter != null) {
                if (adapter.canInstallAddon(node, addon)) {
                    adapter.handleInstallAddon(node, addon, false);
                }
            } else {
                node.getAddons().add(addon.copy());
                node.markOverclockDirty();
            }
            ApiModelNodeLogic.HardwareSync.purgeIncompatibleAddons(node);
            ApiModelNodeLogic.HardwareSync.clampParallel(node);
            context.rebuildWidgets();
        }
        return this;
    }

    public TestCanvasHarness detachAddon(String nodeId, ApiCatalogAddon.Category category) {
        ApiModelNode node = getNode(nodeId);
        if (node != null && category != null) {
            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            List<ApiCatalogAddon> toRemove = new ArrayList<>();
            for (ApiCatalogAddon addon : node.getAddons()) {
                if (addon.getCategory() == category) {
                    toRemove.add(addon);
                }
            }
            for (ApiCatalogAddon addon : toRemove) {
                if (adapter != null) {
                    adapter.handleUninstallAddon(node, addon);
                } else {
                    node.getAddons().remove(addon);
                    node.markOverclockDirty();
                }
            }
            ApiModelNodeLogic.HardwareSync.clampParallel(node);
            context.rebuildWidgets();
        }
        return this;
    }

    public TestCanvasHarness setParallel(String nodeId, int parallel) {
        ApiModelNode node = getNode(nodeId);
        if (node != null) {
            node.setParallel(parallel);
            node.setCustomParallel(parallel > 1 ? parallel : 0);
            ApiModelNodeLogic.HardwareSync.clampParallel(node);
            node.markOperationalDirty();
            node.markOverclockDirty();
            context.rebuildWidgets();
        }
        return this;
    }

    public TestHardwareSnapshot captureHardwareSnapshot(String nodeId) {
        ApiModelNode node = getNode(nodeId);
        Assertions.assertNotNull(node, "Node not found for snapshot: " + nodeId);
        return TestHardwareSnapshot.capture(node);
    }

    public TestCanvasHarness assertReversible(String nodeId, TestHardwareSnapshot baseline) {
        ApiModelNode node = getNode(nodeId);
        Assertions.assertNotNull(node, "Node not found: " + nodeId);
        Assertions.assertEquals(baseline.machineIcon(), node.getMachineIcon(), "Machine icon mismatch");
        Assertions.assertEquals(baseline.targetTier(), node.getTargetTier(), "Voltage tier mismatch");
        Assertions.assertEquals(baseline.recipeTier(), node.getRecipeTier(), "Recipe tier mismatch");
        Assertions.assertEquals(baseline.parallel(), node.getParallel(), "Parallel mismatch");
        Assertions.assertEquals(baseline.customParallel(), node.getCustomParallel(), "Custom parallel mismatch");
        Assertions.assertEquals(baseline.isMultiblock(), node.isMultiblock(), "Multiblock mismatch");
        Assertions.assertEquals(baseline.overclockMode(), node.getOverclockMode(), "Overclock mode mismatch");
        Assertions.assertEquals(baseline.addons().size(), node.getAddons().size(), "Addons count mismatch");
        Assertions.assertEquals(baseline.baseDurationTicks(), node.getBaseDurationTicks(), 0.0001, "Base duration ticks mismatch");
        Assertions.assertEquals(baseline.baseEUt(), node.getBaseEUt(), 0.0001, "Base EUt mismatch");
        Assertions.assertEquals(baseline.singleMachinePower(), node.getSingleMachineEUt(), 0.0001, "Single machine power mismatch");
        Assertions.assertEquals(baseline.totalPower(), node.getTotalEUt(), 0.0001, "Total power mismatch");
        Assertions.assertEquals(baseline.effectiveDurationSeconds(), node.getEffectiveDurationSeconds(), 0.0001, "Effective duration mismatch");
        Assertions.assertEquals(baseline.inputAmounts().size(), node.getInputs().size(), "Input counts mismatch");
        for (int i = 0; i < baseline.inputAmounts().size(); i++) {
            Assertions.assertEquals(baseline.inputAmounts().get(i), node.getInputs().get(i).getAmount(), 0.0001, "Input amount mismatch at " + i);
        }
        Assertions.assertEquals(baseline.outputAmounts().size(), node.getOutputs().size(), "Output counts mismatch");
        for (int i = 0; i < baseline.outputAmounts().size(); i++) {
            Assertions.assertEquals(baseline.outputAmounts().get(i), node.getOutputs().get(i).getAmount(), 0.0001, "Output amount mismatch at " + i);
        }
        assertSpecUnpolluted(nodeId, baseline.recipeSpec());
        return this;
    }

    public TestCanvasHarness assertSpecUnpolluted(String nodeId, ApiModelRecipe.Spec expectedOriginalSpec) {
        ApiModelNode node = getNode(nodeId);
        Assertions.assertNotNull(node, "Node not found: " + nodeId);
        ApiModelRecipe.Spec currentSpec = node.getBaseSpec();
        Assertions.assertNotNull(currentSpec, "Current spec is null for node: " + nodeId);
        if (expectedOriginalSpec != null) {
            Assertions.assertEquals(expectedOriginalSpec.baseDurationTicks(), currentSpec.baseDurationTicks(), 0.0001, "Spec duration mismatch");
            Assertions.assertEquals(expectedOriginalSpec.baseEUt(), currentSpec.baseEUt(), 0.0001, "Spec EUt mismatch");
            Assertions.assertEquals(expectedOriginalSpec.recipeId(), currentSpec.recipeId(), "Spec recipeId mismatch");
            Assertions.assertEquals(expectedOriginalSpec.categoryId(), currentSpec.categoryId(), "Spec categoryId mismatch");
            Assertions.assertEquals(expectedOriginalSpec.baseInputs().size(), currentSpec.baseInputs().size(), "Spec baseInputs count mismatch");
            for (int i = 0; i < expectedOriginalSpec.baseInputs().size(); i++) {
                Assertions.assertEquals(
                        expectedOriginalSpec.baseInputs().get(i).getAmount(),
                        currentSpec.baseInputs().get(i).getAmount(),
                        0.0001,
                        "Input amount mismatch at index " + i
                );
            }
            Assertions.assertEquals(expectedOriginalSpec.baseOutputs().size(), currentSpec.baseOutputs().size(), "Spec baseOutputs count mismatch");
            for (int i = 0; i < expectedOriginalSpec.baseOutputs().size(); i++) {
                Assertions.assertEquals(
                        expectedOriginalSpec.baseOutputs().get(i).getAmount(),
                        currentSpec.baseOutputs().get(i).getAmount(),
                        0.0001,
                        "Output amount mismatch at index " + i
                );
            }
        }
        return this;
    }

    public TestCanvasHarness assertState(Class<? extends ClientGuiInput.State> expectedStateClass) {
        Assertions.assertTrue(
                stateMachine.isInState(expectedStateClass),
                "Expected state: " + expectedStateClass.getSimpleName() + ", but was: " + stateMachine.getCurrentState().getClass().getSimpleName()
        );
        return this;
    }

    public TestCanvasHarness assertIdle() {
        return assertState(ClientGuiInput.Idle.class);
    }

    public double[] getPortCenter(String nodeId, boolean isInput, int portIndex) {
        ClientGuiNode widget = getWidget(nodeId);
        if (widget == null) return new double[]{0, 0};
        var port = widget.getLayoutBounds().findPort(isInput, portIndex);
        if (port != null) {
            return new double[]{
                    port.hitBox().x() + port.hitBox().width() / 2.0,
                    port.hitBox().y() + port.hitBox().height() / 2.0
            };
        }
        return new double[]{
                isInput ? widget.getInputPortX(portIndex) : widget.getOutputPortX(portIndex),
                isInput ? widget.getInputPortY(portIndex) : widget.getOutputPortY(portIndex)
        };
    }

    public ApiModelNode getNode(String nodeId) {
        return activePage.getGraph().findNodeById(nodeId);
    }

    public ClientGuiNode getWidget(String nodeId) {
        if (context.getScreen() == null) return null;
        return context.getScreen().findWidgetByNodeId(nodeId);
    }

    public ClientGuiInput.StateMachine getStateMachine() {
        return stateMachine;
    }

    public TestInteractionContext getContext() {
        return context;
    }

    public ApiStoragePages.Page getActivePage() {
        return activePage;
    }

    public ClientGuiScreen getScreen() {
        return context.getScreen();
    }
}
