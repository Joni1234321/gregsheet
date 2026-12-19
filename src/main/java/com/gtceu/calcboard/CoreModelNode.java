package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreModelRoles.Junction;
import com.gtceu.calcboard.CoreModelRoles.Machine;
import com.gtceu.calcboard.CoreModelRoles.SubPage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.stream.IntStream;

public class CoreModelNode {

    private String id;
    private String name;
    private boolean hasCustomName = false;
    private double posX;
    private double posY;
    /** Width of the compact machine card, shared with the web board. */
    public static final int DEFAULT_CARD_WIDTH = 120;
    private int cardWidth = DEFAULT_CARD_WIDTH;
    private int cardHeight = 0;
    private boolean isFlipped = false;
    private boolean isBaseNode = false;

    private final List<CoreModelRecipe.Stack> inputs = new ArrayList<>();
    private final List<CoreModelRecipe.Stack> outputs = new ArrayList<>();
    private final CoreModelNodeLogic.PortVisibility portVisibility = new CoreModelNodeLogic.PortVisibility();
    private final CoreModelProps.Store properties = new CoreModelProps.Store();
    private transient CoreModelGraph parentGraph = null;
    /** Set by every constructor and never null afterwards. */
    private CoreModelRoles.Role role;

    private CoreModelRecipe.Spec baseSpec;
    private transient boolean portsDirty = true;
    private transient List<CoreModelPorts.Projected> projectedInputs = Collections.emptyList();
    private transient List<CoreModelPorts.Projected> projectedOutputs = Collections.emptyList();

    public record PortOrigin(String internalNodeId, int internalPortIndex) {
        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("nodeId", internalNodeId);
            tag.putInt("portIdx", internalPortIndex);
            return tag;
        }

        public static PortOrigin deserializeNBT(CompoundTag tag) {
            return new PortOrigin(tag.getString("nodeId"), tag.getInt("portIdx"));
        }
    }

    public CoreModelNode(String id, String name, double baseDurationTicks, double baseEUt, CoreModelTypes.Voltage recipeTier) {
        this.id = id != null ? id : UUID.randomUUID().toString();
        this.name = name;
        properties.setChangeListener(this::markPortsDirty);
        setRole(new Machine(baseDurationTicks, baseEUt, recipeTier));
    }

    public static CoreModelNode create(ResourceLocation machineId, String name, double baseDurationTicks, double baseEUt, CoreModelTypes.Voltage recipeTier) {
        CoreModelNode node = new CoreModelNode(UUID.randomUUID().toString(), name, baseDurationTicks, baseEUt, recipeTier);
        if (machineId != null) {
            node.setMachineIcon(machineId);
            node.setRecipeCategoryId(machineId);
            node.getAvailableWorkstations().add(machineId);
        }
        try {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new CoreModelEvents.Node.Created(node));
        } catch (Throwable ignored) {}
        return node;
    }

    public static CoreModelNode create(String name, double baseDurationTicks, double baseEUt, CoreModelTypes.Voltage recipeTier) {
        return create(CoreModelNodeLogic.Workstations.resolveLocationFromName(name), name, baseDurationTicks, baseEUt, recipeTier);
    }

    public static CoreModelNode createReroute(double posX, double posY) {
        CoreModelNode node = new CoreModelNode(UUID.randomUUID().toString(), "Reroute", 0.0, 0.0, CoreModelTypes.Voltage.ULV);
        node.setRole(new Junction());
        node.setPos(posX, posY);
        return node;
    }

    private CoreModelNode(CoreModelNode other, String newId, Set<CoreModelGraph> visitedGraphs, int depth) {
        this.id = newId != null ? newId : UUID.randomUUID().toString();
        copyFieldsFrom(other, visitedGraphs, depth);
    }

    protected void copyFieldsFrom(CoreModelNode other, Set<CoreModelGraph> visitedGraphs, int depth) {
        this.posX = other.posX;
        this.posY = other.posY;
        this.isFlipped = other.isFlipped;
        this.isBaseNode = other.isBaseNode;
        this.baseSpec = other.baseSpec;
        setRole(other.role.copy(visitedGraphs, depth));
        this.name = other.name;
        this.hasCustomName = other.hasCustomName;
        this.cardWidth = other.cardWidth;
        this.cardHeight = other.cardHeight;
        copyStacks(other.inputs, inputs);
        copyStacks(other.outputs, outputs);
        portVisibility.copyFrom(other.portVisibility);
        properties.copyFrom(other.properties);
        properties.setChangeListener(this::markPortsDirty);
        syncProjectedPorts();
    }

    /** Replaces {@code into} with copies of {@code from}, skipping empty entries. */
    private static void copyStacks(List<CoreModelRecipe.Stack> from, List<CoreModelRecipe.Stack> into) {
        into.clear();
        for (CoreModelRecipe.Stack s : from) if (s != null) into.add(s.copy());
    }

    public CoreModelNode copy() {
        return copy(UUID.randomUUID().toString());
    }

    public CoreModelNode copy(String newId) {
        return copy(newId, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
    }

    public CoreModelNode copy(String newId, Set<CoreModelGraph> visitedGraphs, int depth) {
        if (this instanceof CoreModelPorts.BoundaryPin pin) {
            CoreModelPorts.BoundaryPin cp = pin.getDirection() == CoreModelPorts.BoundaryPin.PinDirection.OUTPUT
                    ? new CoreModelPorts.ModuleOutput(newId, pin.getPinLabel(), pin.getBoundIngredient())
                    : new CoreModelPorts.ModuleInput(newId, pin.getPinLabel(), pin.getBoundIngredient());
            cp.copyFieldsFrom(this, visitedGraphs, depth);
            return cp;
        }
        return new CoreModelNode(this, newId, visitedGraphs, depth);
    }

    public CoreModelRoles.Role getRole() {
        return role;
    }

    public void setRole(CoreModelRoles.Role newRole) {
        Objects.requireNonNull(newRole, "role cannot be null");
        boolean wasFixed = role != null && role.isFixedSize();
        if (role != null) role.detach();
        role = newRole;
        if (newRole.isFixedSize() || wasFixed) {
            cardWidth = newRole.getDefaultCardWidth();
            cardHeight = newRole.getDefaultCardHeight();
        }
        role.attach(this);
        markOverclockDirty();
    }

    public boolean isMachine() { return role.getRoleType() == CoreModelRoles.Type.MACHINE; }
    public boolean isModule() { return role.getRoleType() == CoreModelRoles.Type.MODULE; }
    public boolean isJunction() { return role.getRoleType() == CoreModelRoles.Type.JUNCTION; }
    public boolean isBoundaryPin() { return role.getRoleType() == CoreModelRoles.Type.BOUNDARY_PIN; }

    public Machine asMachine() { return as(Machine.class, "machine"); }
    public SubPage asModule() { return as(SubPage.class, "module"); }
    public Junction asJunction() { return as(Junction.class, "junction"); }
    public CoreModelRoles.BoundaryPin asBoundaryPin() { return as(CoreModelRoles.BoundaryPin.class, "boundary pin"); }

    private <T extends CoreModelRoles.Role> T as(Class<T> type, String what) {
        if (type.isInstance(role)) return type.cast(role);
        throw new IllegalStateException("Node " + id + " is not a " + what + " (role=" + role.getRoleType() + ")");
    }

    public boolean isFlipped() { return isFlipped; }
    public void setFlipped(boolean flipped) { this.isFlipped = flipped; }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getRawName() { return name != null ? name : ""; }
    public boolean hasCustomName() { return hasCustomName; }
    public void setHasCustomName(boolean hasCustomName) { this.hasCustomName = hasCustomName; }

    public String getMachineDisplayName() {
        ResourceLocation icon = getMachineIcon();
        if (icon != null) return CoreModelNodeLogic.Workstations.getWorkstationDisplayName(icon);
        return name != null && !name.isEmpty() ? name : "Unknown Machine";
    }

    public ResourceLocation getMachineIcon() {
        return role instanceof Machine m ? m.getMachineIcon() : null;
    }

    public void setMachineIcon(ResourceLocation machineIcon) {
        if (role instanceof Machine m) {
            m.setMachineIcon(machineIcon);
            markPortsDirty();
        }
    }

    public double getBaseDurationTicks() {
        return role instanceof Machine m ? m.getBaseDurationTicks() : role instanceof SubPage s ? s.getBaseDurationTicks() : 0.0;
    }

    public void setBaseDurationTicks(double baseDurationTicks) {
        if (role instanceof Machine m) m.setBaseDurationTicks(baseDurationTicks);
        else if (role instanceof SubPage s) s.setBaseDurationTicks(baseDurationTicks);
        if (baseSpec != null) {
            baseSpec = new CoreModelRecipe.Spec(baseSpec.recipeId(), baseSpec.categoryId(), baseDurationTicks, baseSpec.baseEUt(), baseSpec.baseInputs(), baseSpec.baseOutputs());
        }
    }

    public double getBaseEUt() {
        return role instanceof Machine m ? m.getBaseEUt() : role instanceof SubPage s ? s.getBaseEUt() : 0.0;
    }

    public void setBaseEUt(double baseEUt) {
        if (role instanceof Machine m) m.setBaseEUt(baseEUt);
        else if (role instanceof SubPage s) s.setBaseEUt(baseEUt);
        if (baseSpec != null) {
            baseSpec = new CoreModelRecipe.Spec(baseSpec.recipeId(), baseSpec.categoryId(), baseSpec.baseDurationTicks(), baseEUt, baseSpec.baseInputs(), baseSpec.baseOutputs());
        }
    }

    public CoreModelTypes.Voltage getRecipeTier() {
        return role instanceof Machine m ? m.getRecipeTier() : CoreModelTypes.Voltage.ULV;
    }

    public void setRecipeTier(CoreModelTypes.Voltage recipeTier) {
        if (role instanceof Machine m) m.setRecipeTier(recipeTier);
    }

    public CoreModelTypes.Voltage getTargetTier() {
        return role instanceof Machine m ? m.getTargetTier() : role instanceof SubPage s ? s.getTargetTier() : CoreModelTypes.Voltage.ULV;
    }

    public void setTargetTier(CoreModelTypes.Voltage targetTier) {
        if (role instanceof Machine m) m.setTargetTier(targetTier);
        else if (role instanceof SubPage s) s.setTargetTier(targetTier);
    }

    public ResourceLocation getWorkstationForTier(CoreModelTypes.Voltage tier) {
        return CoreModelNodeLogic.Workstations.getWorkstationForTier(this, tier);
    }

    public ResourceLocation getWorkstationForTierFromList(CoreModelTypes.Voltage tier) {
        return CoreModelNodeLogic.Workstations.getWorkstationForTierFromList(this, tier);
    }

    /** A module's count is its scale multiplier. */
    public double getMachineCount() {
        return role instanceof Machine m ? m.getMachineCount() : role instanceof SubPage s ? s.getScaleMultiplier() : 1.0;
    }

    public void setMachineCount(double machineCount) {
        if (role instanceof Machine m) m.setMachineCount(machineCount);
        else if (role instanceof SubPage s) s.setScaleMultiplier(machineCount);
    }

    public int getParallel() {
        return role instanceof Machine m ? m.getParallel() : 1;
    }

    public void setParallel(int parallel) {
        if (role instanceof Machine m) m.setParallel(parallel);
    }

    public CoreModelTypes.Overclock getOverclockMode() {
        return role instanceof Machine m ? m.getOverclockMode() : CoreModelTypes.Overclock.STANDARD;
    }

    public void setOverclockMode(CoreModelTypes.Overclock overclockMode) {
        if (role instanceof Machine m) m.setOverclockMode(overclockMode);
    }

    public boolean isBaseNode() { return isBaseNode; }
    public void setBaseNode(boolean baseNode) { this.isBaseNode = baseNode; }

    public boolean isGenerator() {
        return role instanceof Machine m ? m.isGenerator() : role instanceof SubPage s && s.isGenerator();
    }

    public void setGenerator(boolean generator) {
        if (role instanceof Machine m) m.setGenerator(generator);
        else if (role instanceof SubPage s) s.setGenerator(generator);
    }

    public CoreModelProps.Store getProperties() { return properties; }

    public int getCircuitNumber() {
        return properties.get(CoreModelProps.CIRCUIT_NUMBER);
    }

    public void setCircuitNumber(int circuitNumber) {
        properties.set(CoreModelProps.CIRCUIT_NUMBER, circuitNumber);
    }

    public CoreModelTypes.Energy getEnergyType() {
        return role instanceof Machine m ? m.getEnergyType() : role instanceof SubPage s ? s.getEnergyType() : CoreModelTypes.Energy.NONE;
    }

    public CoreModelTypes.Energy getEnergyTypeOverride() {
        return role instanceof Machine m ? m.getEnergyTypeOverride() : null;
    }

    public void setEnergyType(CoreModelTypes.Energy energyType) {
        if (role instanceof Machine m) m.setEnergyType(energyType);
        else if (role instanceof SubPage s) s.setEnergyType(energyType);
    }

    public double getPosX() { return posX; }
    public void setPosX(double posX) { this.posX = posX; }
    public double getPosY() { return posY; }
    public void setPosY(double posY) { this.posY = posY; }
    public void setPos(double posX, double posY) { this.posX = posX; this.posY = posY; }

    public int getCardWidth() {
        return role.isFixedSize() ? role.getDefaultCardWidth() : Math.max(DEFAULT_CARD_WIDTH, Math.min(500, cardWidth));
    }

    public void setCardWidth(int cardWidth) {
        this.cardWidth = role.isFixedSize() ? role.getDefaultCardWidth() : Math.max(DEFAULT_CARD_WIDTH, Math.min(500, cardWidth));
    }

    /** The compact card's own height: a name strip, one 18px row per shown slot, and room for the machine and count. */
    public int getAutoCardHeight() {
        if (isReroute() || isBoundaryPin()) return 32;
        int rows = Math.max(getVisibleInputIndices().size(), getVisibleOutputIndices().size());
        return Math.max(74, 18 + rows * 18 + 6 + (getTotalHiddenCount() > 0 ? 12 : 0));
    }

    /** How tall the card is drawn: its own height, or taller if it was stretched. */
    public int getDisplayHeight() {
        return Math.max(getAutoCardHeight(), getCardHeight());
    }

    public int getCardHeight() {
        return role.isFixedSize() ? role.getDefaultCardHeight() : Math.max(0, Math.min(600, cardHeight));
    }

    public void setCardHeight(int cardHeight) {
        this.cardHeight = role.isFixedSize() ? role.getDefaultCardHeight() : Math.max(0, Math.min(600, cardHeight));
    }

    public double getEfficiency() {
        return role instanceof Machine m ? m.getEfficiency() : role instanceof SubPage s ? s.getEfficiency() : 1.0;
    }

    public void setEfficiency(double efficiency) {
        if (role instanceof Machine m) m.setEfficiency(efficiency);
        else if (role instanceof SubPage s) s.setEfficiency(efficiency);
    }

    public boolean isReroute() {
        return isJunction();
    }

    /** Switching role also resets the card size: 32x32 for a junction, the default card for a machine. */
    public void setReroute(boolean reroute) {
        if (reroute && !isJunction()) setRole(new Junction());
        else if (!reroute && isJunction()) setRole(new Machine());
    }

    public CoreModelTypes.Supply getSupplyMode() {
        return role instanceof Junction j ? j.getSupplyMode() : CoreModelTypes.Supply.NONE;
    }

    public void setSupplyMode(CoreModelTypes.Supply supplyMode) {
        if (role instanceof Junction j) j.setSupplyMode(supplyMode);
    }

    public boolean isExternalSupply() {
        return role instanceof Junction j && j.isExternalSupply();
    }

    public boolean isInfiniteSupply() {
        return role instanceof Junction j && j.isInfiniteSupply();
    }

    public boolean isVoidSink() {
        return role instanceof Junction j && j.isVoidSink();
    }

    public boolean isFixedDrain() {
        return role instanceof Junction j && j.isFixedDrain();
    }

    public double getExternalSupplyRate() {
        return role instanceof Junction j ? j.getExternalSupplyRate() : 0.0;
    }

    public void setExternalSupplyRate(double rate) {
        if (role instanceof Junction j) j.setExternalSupplyRate(rate);
    }

    public double getExternalDrainRate() {
        return role instanceof Junction j ? j.getExternalDrainRate() : 0.0;
    }

    public void setExternalDrainRate(double rate) {
        if (role instanceof Junction j) j.setExternalDrainRate(rate);
    }

    public boolean isLinkedJunction() {
        return role instanceof Junction j && j.isLinkedJunction();
    }

    public double getAllocatedInputRate() {
        return role instanceof Junction j ? j.getAllocatedInputRate() : 0.0;
    }

    public void setAllocatedInputRate(double rate) {
        if (role instanceof Junction j) j.setAllocatedInputRate(rate);
    }

    public double getAllocatedExportRate() {
        return role instanceof Junction j ? j.getAllocatedExportRate() : 0.0;
    }

    public void setAllocatedExportRate(double rate) {
        if (role instanceof Junction j) j.setAllocatedExportRate(rate);
    }

    public String getLinkedSourcePageId() {
        return role instanceof Junction j ? j.getLinkedSourcePageId() : "";
    }

    public void setLinkedSourcePageId(String pageId) {
        if (role instanceof Junction j) j.setLinkedSourcePageId(pageId);
    }

    public String getLinkedSourceNodeId() {
        return role instanceof Junction j ? j.getLinkedSourceNodeId() : "";
    }

    public void setLinkedSourceNodeId(String nodeId) {
        if (role instanceof Junction j) j.setLinkedSourceNodeId(nodeId);
    }

    public void setLinkedSource(String pageId, String nodeId) {
        if (role instanceof Junction j) j.setLinkedSource(pageId, nodeId);
    }

    public List<CoreModelPorts.CrossPageTarget> getExportTargets() {
        return role instanceof Junction j ? j.getExportTargets() : Collections.emptyList();
    }

    public void addExportTarget(CoreModelPorts.CrossPageTarget target) {
        if (role instanceof Junction j) j.addExportTarget(target);
    }

    public int getCustomParallel() {
        return role instanceof Machine m ? m.getCustomParallel() : 0;
    }

    public void setCustomParallel(int customParallel) {
        if (role instanceof Machine m) m.setCustomParallel(customParallel);
    }

    public void bindRerouteIngredient(CoreModelRecipe.Stack stack) {
        if (role instanceof Junction j) j.bindIngredient(stack);
        else CoreModelNodeLogic.Junction.bindRerouteIngredient(this, stack);
    }

    public void unbindRerouteIngredient() {
        if (role instanceof Junction j) j.unbindIngredient();
        else CoreModelNodeLogic.Junction.unbindRerouteIngredient(this);
    }

    public CoreModelRecipe.Stack getRerouteIngredient() {
        if (role instanceof Junction j && j.getBoundIngredient() != null) return j.getBoundIngredient();
        return !outputs.isEmpty() ? outputs.get(0) : null;
    }

    public double getTargetBatchAmount() { return properties.get(CoreModelProps.TARGET_BATCH_AMOUNT); }
    public void setTargetBatchAmount(double amount) { properties.set(CoreModelProps.TARGET_BATCH_AMOUNT, Math.max(0.0, amount)); }
    public boolean hasTargetBatch() { return getTargetBatchAmount() > 0.0001; }

    // Junction settings live in the role; any other node keeps them in its properties.
    public boolean isJunctionBuffer() {
        return role instanceof Junction j ? j.isBuffer() : properties.get(CoreModelProps.JUNCTION_IS_BUFFER);
    }

    public void setJunctionBuffer(boolean isBuffer) {
        if (role instanceof Junction j) j.setBuffer(isBuffer);
        else properties.set(CoreModelProps.JUNCTION_IS_BUFFER, isBuffer);
    }

    public double getJunctionBufferSize() {
        return role instanceof Junction j ? j.getBufferSize() : properties.get(CoreModelProps.JUNCTION_BUFFER_SIZE);
    }

    public void setJunctionBufferSize(double size) {
        if (role instanceof Junction j) j.setBufferSize(size);
        else properties.set(CoreModelProps.JUNCTION_BUFFER_SIZE, Math.max(0.0, size));
    }

    public double getJunctionChargeDuration(CoreModelGraph graph) {
        return role instanceof Junction j ? j.getChargeDuration(graph) : CoreModelNodeLogic.Junction.getJunctionChargeDuration(this, graph);
    }

    public CoreModelTypes.SplitMode getJunctionSplitMode() {
        return role instanceof Junction j ? j.getSplitMode() : properties.get(CoreModelProps.JUNCTION_SPLIT_MODE);
    }

    public void setJunctionSplitMode(CoreModelTypes.SplitMode mode) {
        CoreModelTypes.SplitMode target = mode != null ? mode : CoreModelTypes.SplitMode.PROPORTIONAL;
        if (role instanceof Junction j) j.setSplitMode(target);
        else properties.set(CoreModelProps.JUNCTION_SPLIT_MODE, target);
    }

    public void setOutputPort(boolean isOutput) {
        properties.set(CoreModelProps.IS_OUTPUT_PORT, isOutput);
    }

    /** Turns a machine into a module or back, carrying over duration, EU/t, tier and the generator flag. */
    public void setModule(boolean module) {
        if (module == isModule()) return;
        if (module) {
            Machine m = role instanceof Machine x ? x : null;
            SubPage sub = new SubPage();
            sub.setBaseDurationTicks(m != null ? m.getBaseDurationTicks() : 20.0);
            sub.setBaseEUt(m != null ? m.getBaseEUt() : 0.0);
            sub.setTargetTier(m != null ? m.getTargetTier() : CoreModelTypes.Voltage.LV);
            sub.setGenerator(m != null && m.isGenerator());
            setRole(sub);
        } else {
            SubPage sub = asModule();
            Machine machine = new Machine(sub.getBaseDurationTicks(), sub.getBaseEUt(), sub.getTargetTier());
            machine.setGenerator(sub.isGenerator());
            setRole(machine);
        }
    }

    public CoreModelGraph getSubGraph() {
        return role instanceof SubPage s ? s.getSubGraph() : null;
    }

    public void setSubGraph(CoreModelGraph subGraph) {
        if (role instanceof SubPage s) s.setSubGraph(subGraph);
    }

    public int getContainedMachineCount() {
        return role instanceof SubPage s ? s.getContainedMachineCount() : 0;
    }

    public void setContainedMachineCount(int count) {
        if (role instanceof SubPage s) s.setContainedMachineCount(count);
    }

    public String getSubPageId() {
        return role instanceof SubPage s ? s.getSubPageId() : "";
    }

    public void setSubPageId(String subPageId) {
        if (role instanceof SubPage s) s.setSubPageId(subPageId);
    }

    public List<String> getInputPinNodeIds() {
        return role instanceof SubPage s ? s.getInputPinNodeIds() : Collections.emptyList();
    }

    public List<String> getOutputPinNodeIds() {
        return role instanceof SubPage s ? s.getOutputPinNodeIds() : Collections.emptyList();
    }

    public CoreStoragePages.Page getDedicatedSubPage() {
        String pageId = getSubPageId();
        return pageId.isEmpty() ? null : CoreStorage.getInstance().getPage(pageId).orElse(null);
    }

    // Anything but a module gets a throwaway list.
    public List<List<PortOrigin>> getModuleInputOrigins() {
        return portOrigins().getInputOrigins();
    }

    public List<List<PortOrigin>> getModuleOutputOrigins() {
        return portOrigins().getOutputOrigins();
    }

    private CoreModelNodeLogic.PortOrigins portOrigins() {
        return role instanceof SubPage s ? s.getPortOriginManager() : new CoreModelNodeLogic.PortOrigins();
    }

    public List<CoreModelRecipe.Stack> getInputs() { return inputs; }
    public List<CoreModelRecipe.Stack> getOutputs() { return outputs; }

    public void addInput(CoreModelRecipe.Stack stack) {
        addStack(stack, true);
    }

    public void addOutput(CoreModelRecipe.Stack stack) {
        addStack(stack, false);
    }

    /** With hardware slots on the card the stack goes into the base recipe and the slots are rebuilt from it. */
    private void addStack(CoreModelRecipe.Stack stack, boolean input) {
        if (stack == null) return;
        if (hasAuxiliaryPorts(input ? getProjectedInputs() : getProjectedOutputs())) {
            List<CoreModelRecipe.Stack> ins = extractCore(true);
            List<CoreModelRecipe.Stack> outs = extractCore(false);
            (input ? ins : outs).add(stack);
            baseSpec = new CoreModelRecipe.Spec(baseSpec != null ? baseSpec.recipeId() : id,
                    baseSpec != null ? baseSpec.categoryId() : getRecipeCategoryId(), getBaseDurationTicks(), getBaseEUt(), ins, outs);
            syncProjectedPorts();
            return;
        }
        (input ? inputs : outputs).add(stack);
        if (baseSpec != null) {
            List<CoreModelRecipe.Stack> grown = new ArrayList<>(input ? baseSpec.baseInputs() : baseSpec.baseOutputs());
            grown.add(stack);
            baseSpec = input ? respec(grown, baseSpec.baseOutputs()) : respec(baseSpec.baseInputs(), grown);
        }
        markPortsDirty();
    }

    private CoreModelRecipe.Spec respec(List<CoreModelRecipe.Stack> ins, List<CoreModelRecipe.Stack> outs) {
        return new CoreModelRecipe.Spec(baseSpec.recipeId(), baseSpec.categoryId(), baseSpec.baseDurationTicks(), baseSpec.baseEUt(), ins, outs);
    }

    public void clearInputs() {
        inputs.clear();
        if (baseSpec != null) baseSpec = respec(Collections.emptyList(), baseSpec.baseOutputs());
        markPortsDirty();
    }

    public void clearOutputs() {
        outputs.clear();
        if (baseSpec != null) baseSpec = respec(baseSpec.baseInputs(), Collections.emptyList());
        markPortsDirty();
    }

    private static boolean hasAuxiliaryPorts(List<CoreModelPorts.Projected> ports) {
        return ports.stream().anyMatch(CoreModelPorts.Projected::isAuxiliary);
    }

    public CoreModelRecipe.Spec getBaseSpec() {
        if (baseSpec == null) {
            baseSpec = new CoreModelRecipe.Spec(id, getRecipeCategoryId(), getBaseDurationTicks(), getBaseEUt(), extractCore(true), extractCore(false));
        }
        return baseSpec;
    }

    /** The base-recipe stacks: from the spec, else the core projected slots, else the plain slot list. */
    private List<CoreModelRecipe.Stack> extractCore(boolean input) {
        if (baseSpec != null) return new ArrayList<>(input ? baseSpec.baseInputs() : baseSpec.baseOutputs());
        List<CoreModelPorts.Projected> projected = input ? projectedInputs : projectedOutputs;
        if (projected.isEmpty()) return new ArrayList<>(input ? inputs : outputs);
        List<CoreModelRecipe.Stack> list = new ArrayList<>();
        for (CoreModelPorts.Projected p : projected) if (p.isCore()) list.add(p.stack());
        return list;
    }

    public void setBaseSpec(CoreModelRecipe.Spec baseSpec) {
        setBaseSpecOnly(baseSpec);
        if (baseSpec == null) return;
        copyStacks(baseSpec.baseInputs(), inputs);
        copyStacks(baseSpec.baseOutputs(), outputs);
        syncProjectedPorts();
    }

    public void setBaseSpecOnly(CoreModelRecipe.Spec baseSpec) {
        this.baseSpec = baseSpec;
        markPortsDirty();
    }

    public void restoreBaseRecipe() {
        CoreModelRecipe.Spec spec = getBaseSpec();
        copyStacks(spec.baseInputs(), inputs);
        copyStacks(spec.baseOutputs(), outputs);
        markPortsDirty();
    }

    public boolean isManualOverride() {
        return properties.get(CoreModelProps.IS_MANUAL_OVERRIDE);
    }

    public void setManualOverride(boolean manual) {
        properties.set(CoreModelProps.IS_MANUAL_OVERRIDE, manual);
    }

    private boolean hasOriginalRecipeSpec() {
        CompoundTag orig = properties.get(CoreModelProps.ORIGINAL_RECIPE_SPEC);
        return orig != null && !orig.isEmpty();
    }

    /** Saves the recipe as it was before the first manual override, so it can be reset later. */
    public void captureOriginalRecipeSpec() {
        if (hasOriginalRecipeSpec()) return;
        CompoundTag tag = getBaseSpec().serializeNBT();
        tag.putBoolean("isGenerator", isGenerator());
        tag.putString("energyType", getEnergyType().name());
        tag.putString("recipeTier", getRecipeTier().name());
        properties.set(CoreModelProps.ORIGINAL_RECIPE_SPEC, tag);
    }

    public void overrideDurationTicks(double ticks) {
        captureOriginalRecipeSpec();
        setBaseDurationTicks(Math.max(1.0, ticks));
        setManualOverride(true);
        markOverclockDirty();
    }

    public void overrideBaseEUt(double eut, boolean isGen) {
        captureOriginalRecipeSpec();
        double absEUt = Math.abs(eut);
        setBaseEUt(absEUt);
        setGenerator(isGen);
        if (absEUt > 0.0) {
            CoreModelTypes.Voltage minTier = CoreModelTypes.Voltage.getTierForVoltage((long) absEUt);
            setRecipeTier(minTier);
            if (getTargetTier() == null || getTargetTier().getVoltage() < minTier.getVoltage()) setTargetTier(minTier);
            if (getEnergyType() == CoreModelTypes.Energy.NONE) setEnergyType(CoreModelTypes.Energy.ELECTRIC_EU);
        } else {
            setEnergyType(CoreModelTypes.Energy.NONE);
        }
        setManualOverride(true);
        markOverclockDirty();
    }

    public void overrideInputAmount(int portIndex, double amount) {
        overrideAmount(portIndex, amount, true);
    }

    public void overrideOutputAmount(int portIndex, double amount) {
        overrideAmount(portIndex, amount, false);
    }

    /** Sets a base-recipe amount (at least 0.0001) by slot index; hardware slots can't be overridden. */
    private void overrideAmount(int portIndex, double amount, boolean input) {
        if (portIndex < 0) return;
        List<CoreModelPorts.Projected> projected = input ? getProjectedInputs() : getProjectedOutputs();
        int target = portIndex;
        if (portIndex < projected.size()) {
            CoreModelPorts.Projected port = projected.get(portIndex);
            if (port.isAuxiliary()) return;
            if (port.coreIndex() >= 0) target = port.coreIndex();
        }
        captureOriginalRecipeSpec();
        getBaseSpec();
        List<CoreModelRecipe.Stack> ins = extractCore(true);
        List<CoreModelRecipe.Stack> outs = extractCore(false);
        List<CoreModelRecipe.Stack> changed = input ? ins : outs;
        if (target >= changed.size()) return;
        changed.set(target, changed.get(target).withAmount(Math.max(0.0001, amount)));
        baseSpec = respec(ins, outs);
        setManualOverride(true);
        syncProjectedPorts();
    }

    /** Puts back the recipe saved by {@link #captureOriginalRecipeSpec}; false if there is none. */
    public boolean resetToOriginalRecipe() {
        if (!hasOriginalRecipeSpec()) return false;
        CompoundTag origTag = properties.get(CoreModelProps.ORIGINAL_RECIPE_SPEC);
        CoreModelRecipe.Spec originalSpec = CoreModelRecipe.Spec.deserializeNBT(origTag);
        if (originalSpec == null) return false;
        setBaseDurationTicks(originalSpec.baseDurationTicks());
        setBaseEUt(originalSpec.baseEUt());
        if (origTag.contains("isGenerator")) setGenerator(origTag.getBoolean("isGenerator"));
        if (origTag.contains("energyType")) {
            try { setEnergyType(CoreModelTypes.Energy.valueOf(origTag.getString("energyType"))); } catch (Throwable ignored) {}
        }
        if (origTag.contains("recipeTier")) {
            try { setRecipeTier(CoreModelTypes.Voltage.valueOf(origTag.getString("recipeTier"))); } catch (Throwable ignored) {}
        } else if (originalSpec.baseEUt() > 0.0) {
            setRecipeTier(CoreModelTypes.Voltage.getTierForVoltage((long) originalSpec.baseEUt()));
        }
        setBaseSpec(originalSpec);
        properties.set(CoreModelProps.IS_MANUAL_OVERRIDE, false);
        properties.set(CoreModelProps.ORIGINAL_RECIPE_SPEC, new CompoundTag());
        markPortsDirty();
        return true;
    }

    public void markPortsDirty() {
        portsDirty = true;
        markOverclockDirty();
    }

    /** Rebuilds the card's slots from the base recipe; a mod extension or adapter may add hardware slots. */
    public void ensurePortsProjected() {
        if (!portsDirty) return;
        CoreModelRecipe.Spec spec = getBaseSpec();
        CoreMods.PortProjection provider = CoreMods.findExtension(this, CoreMods.PortProjection.class)
                .orElseGet(() -> CoreMods.getAdapterForNode(this));
        List<CoreModelPorts.Projected> in = provider.projectInputPorts(this, spec);
        projectedInputs = in != null ? in : coreProjection(spec.baseInputs(), inputs);
        List<CoreModelPorts.Projected> out = provider.projectOutputPorts(this, spec);
        projectedOutputs = out != null ? out : coreProjection(spec.baseOutputs(), outputs);
        portsDirty = false;
    }

    private static List<CoreModelPorts.Projected> coreProjection(List<CoreModelRecipe.Stack> specStacks, List<CoreModelRecipe.Stack> fallback) {
        List<CoreModelRecipe.Stack> source = !specStacks.isEmpty() ? specStacks : fallback;
        return IntStream.range(0, source.size()).mapToObj(i -> CoreModelPorts.Projected.ofCore(source.get(i), i)).toList();
    }

    public List<CoreModelPorts.Projected> getProjectedInputs() {
        ensurePortsProjected();
        return projectedInputs;
    }

    public List<CoreModelPorts.Projected> getProjectedOutputs() {
        ensurePortsProjected();
        return projectedOutputs;
    }

    public CoreModelPorts.Projected getProjectedInput(int index) {
        return at(getProjectedInputs(), index);
    }

    public CoreModelPorts.Projected getProjectedOutput(int index) {
        return at(getProjectedOutputs(), index);
    }

    private static CoreModelPorts.Projected at(List<CoreModelPorts.Projected> list, int index) {
        return index >= 0 && index < list.size() ? list.get(index) : null;
    }

    public boolean isAuxiliaryInputPort(int index) {
        CoreModelPorts.Projected p = getProjectedInput(index);
        return p != null && p.isAuxiliary();
    }

    public boolean isAuxiliaryOutputPort(int index) {
        CoreModelPorts.Projected p = getProjectedOutput(index);
        return p != null && p.isAuxiliary();
    }

    /** Re-projects the slots and makes the plain slot lists match them. */
    public void syncProjectedPorts() {
        markPortsDirty();
        ensurePortsProjected();
        inputs.clear();
        for (CoreModelPorts.Projected p : projectedInputs) inputs.add(p.stack().copy());
        outputs.clear();
        for (CoreModelPorts.Projected p : projectedOutputs) outputs.add(p.stack().copy());
        markOverclockDirty();
    }

    public CoreModelNodeLogic.PortVisibility getPortVisibility() { return portVisibility; }
    public boolean isInputPortHidden(int index) { return portVisibility.isInputPortHidden(index); }
    public boolean isOutputPortHidden(int index) { return portVisibility.isOutputPortHidden(index); }
    public void hideInputPort(int index) { portVisibility.hideInputPort(index, inputs.size()); }
    public void unhideInputPort(int index) { portVisibility.unhideInputPort(index); }
    public void hideOutputPort(int index) { portVisibility.hideOutputPort(index, outputs.size()); }
    public void unhideOutputPort(int index) { portVisibility.unhideOutputPort(index); }
    public void unhideAllPorts() { portVisibility.unhideAllPorts(); }
    public boolean isOutputPortVoided(int index) { return portVisibility.isOutputPortVoided(index); }
    public void setOutputPortVoided(int index, boolean voided) { portVisibility.setOutputPortVoided(index, voided, outputs.size()); }
    public void clearVoidedOutputPorts() { portVisibility.clearVoidedOutputPorts(); }
    public Set<Integer> getVoidedOutputIndices() { return portVisibility.getVoidedOutputIndices(); }
    public Set<Integer> getHiddenInputIndices() { return portVisibility.getHiddenInputIndices(); }
    public Set<Integer> getHiddenOutputIndices() { return portVisibility.getHiddenOutputIndices(); }
    public int getTotalHiddenCount() { return portVisibility.getTotalHiddenCount(); }
    public List<Integer> getVisibleInputIndices() { return portVisibility.getVisibleInputIndices(inputs.size()); }
    public List<Integer> getVisibleOutputIndices() { return portVisibility.getVisibleOutputIndices(outputs.size()); }

    public List<ResourceLocation> getAvailableWorkstations() {
        return role instanceof Machine m ? m.getAvailableWorkstations() : Collections.emptyList();
    }

    public void setAvailableWorkstations(List<ResourceLocation> availableWorkstations) {
        if (role instanceof Machine m) m.setAvailableWorkstations(availableWorkstations);
    }

    public ResourceLocation getRecipeCategoryId() {
        return role instanceof Machine m ? m.getRecipeCategoryId() : null;
    }

    public void setRecipeCategoryId(ResourceLocation recipeCategoryId) {
        if (role instanceof Machine m) m.setRecipeCategoryId(recipeCategoryId);
        if (baseSpec != null) {
            baseSpec = new CoreModelRecipe.Spec(baseSpec.recipeId(), recipeCategoryId, baseSpec.baseDurationTicks(), baseSpec.baseEUt(), baseSpec.baseInputs(), baseSpec.baseOutputs());
        }
    }

    public static boolean isMultiblockWorkstation(ResourceLocation ws) {
        return CoreModelNodeLogic.Workstations.isMultiblockWorkstation(ws);
    }

    public List<CoreCatalogAddon> getAddons() {
        return role instanceof Machine m ? m.getAddons() : Collections.emptyList();
    }

    public void addAddon(CoreCatalogAddon addon) {
        if (role instanceof Machine m) {
            m.addAddon(addon);
            markPortsDirty();
        }
    }

    public void removeSingleAddon(String addonId) {
        if (role instanceof Machine m) {
            m.removeSingleAddon(addonId);
            markPortsDirty();
        }
    }

    public void removeAddon(String addonId) {
        if (role instanceof Machine m) {
            m.removeAddon(addonId);
            markPortsDirty();
        }
    }

    public boolean removeOneAddon(String addonId) {
        if (role instanceof Machine m && m.removeOneAddon(addonId)) {
            markPortsDirty();
            return true;
        }
        return false;
    }

    public void clearAddons() {
        if (role instanceof Machine m) {
            m.clearAddons();
            markPortsDirty();
        }
    }

    public double getCombinedDurationMultiplier() {
        return role instanceof Machine m ? m.getCombinedDurationMultiplier() : 1.0;
    }

    public double getCombinedEutMultiplier() {
        return role instanceof Machine m ? m.getCombinedEutMultiplier() : 1.0;
    }

    public int getCombinedParallelMultiplier() {
        return role instanceof Machine m ? m.getCombinedParallelMultiplier() : 1;
    }

    public boolean hasPowerConstantAddon() {
        return role instanceof Machine m && m.hasPowerConstantAddon();
    }

    public CoreModelTypes.SteamMode getSteamMode() { return properties.get(CoreModelProps.STEAM_MODE); }
    public void setSteamMode(CoreModelTypes.SteamMode steamMode) { CoreModelNodeLogic.Steam.setSteamMode(this, steamMode); }
    public boolean supportsSteamMode() { return CoreModelNodeLogic.Steam.supportsSteamMode(this); }
    public boolean isLiquidBoilerRecipe() { return CoreMods.getAdapterForNode(this).isLiquidBoilerRecipe(this); }
    public void syncSteamInputSlot(CoreModelTypes.SteamMode oldMode, CoreModelTypes.SteamMode newMode) { CoreModelNodeLogic.Steam.syncSteamInputSlot(this, oldMode, newMode); }

    public int getRecipeTemperature() { return CoreModelNodeLogic.HardwareProps.getRecipeTemperature(properties); }
    public void setRecipeTemperature(int recipeTemperature) { CoreModelNodeLogic.HardwareProps.setRecipeTemperature(properties, recipeTemperature); }
    public int getBoilerThrottle() { return CoreModelNodeLogic.HardwareProps.getBoilerThrottle(properties); }
    public void setBoilerThrottle(int throttle) { CoreModelNodeLogic.HardwareProps.setBoilerThrottle(properties, throttle); }
    public long getEuToStart() { return CoreModelNodeLogic.HardwareProps.getEuToStart(properties); }
    public void setEuToStart(long euToStart) { CoreModelNodeLogic.HardwareProps.setEuToStart(this, properties, euToStart); }
    public boolean isFusion() { return CoreMods.getAdapterForNode(this).isFusion(this); }
    public int getFusionTier() { return CoreMods.getAdapterForNode(this).getFusionTier(this); }
    public CoreModelTypes.Voltage getMinFusionVoltageTier() { return CoreMods.getAdapterForNode(this).getMinFusionVoltageTier(this); }
    public boolean isThreadingAvailable() { return CoreMods.getAdapterForNode(this).isThreadingAvailable(this); }
    public boolean isExplicitThreadingMachine() {
        ResourceLocation icon = getMachineIcon();
        return icon != null && CoreCatalogMultiblocks.isThreadingMultiblock(icon);
    }
    public boolean hasThreading() { return CoreMods.getAdapterForNode(this).hasThreading(this); }
    public void setThreadingActive(boolean active) { CoreMods.getAdapterForNode(this).setThreadingActive(this, active); }

    public int getRequiredReflectorTier() { return CoreModelNodeLogic.Reflector.getRequiredReflectorTier(properties); }
    public void setRequiredReflectorTier(int tier) { CoreModelNodeLogic.Reflector.setRequiredReflectorTier(properties, tier); }
    public int getInstalledReflectorTier() { return CoreModelNodeLogic.Reflector.getInstalledReflectorTier(getAddons()); }
    public boolean hasValidReflector() { return CoreModelNodeLogic.Reflector.hasValidReflector(properties, getAddons()); }

    public CoreModelGraph getParentGraph() {
        return parentGraph;
    }

    public void setParentGraph(CoreModelGraph parentGraph) {
        this.parentGraph = parentGraph;
        markOverclockDirty();
        markOperationalDirty();
    }

    public boolean isOperational() {
        return isOperational(null);
    }

    public void markOperationalDirty() {
        role.markDirty();
    }

    public boolean isOperational(CoreModelGraph graph) {
        return role.isOperational(graph);
    }

    public List<Component> getOperationalWarnings(CoreModelGraph graph) {
        return CoreModelNodeLogic.Multiblock.getOperationalWarnings(this, graph);
    }

    public boolean isMultiblock() {
        return role instanceof Machine m && m.isMultiblock();
    }

    public void setMultiblock(boolean multiblock) {
        if (role instanceof Machine m) m.setMultiblock(multiblock);
    }

    public boolean hasMultiblockOption() { return CoreModelNodeLogic.Workstations.hasMultiblockOption(this); }
    public List<ResourceLocation> getMultiblockWorkstations() { return CoreModelNodeLogic.Workstations.getMultiblockWorkstations(this); }
    public ResourceLocation getMultiblockWorkstation() { return CoreModelNodeLogic.Workstations.getMultiblockWorkstation(this); }
    public ResourceLocation getSingleblockWorkstation() { return CoreModelNodeLogic.Workstations.getSingleblockWorkstation(this); }
    public boolean canUseCoils() { return CoreModelNodeLogic.Workstations.canUseCoils(this); }

    public int getRpm() { return CoreModelNodeLogic.HardwareProps.getRpm(properties); }
    public void setRpm(int rpm) { CoreModelNodeLogic.HardwareProps.setRpm(this, properties, rpm); }
    public int getRotorEfficiency() { return CoreModelNodeLogic.HardwareProps.getRotorEfficiency(properties); }
    public void setRotorEfficiency(int rotorEfficiency) { CoreModelNodeLogic.HardwareProps.setRotorEfficiency(properties, rotorEfficiency); }
    public int getRotorPower() { return CoreModelNodeLogic.HardwareProps.getRotorPower(properties); }
    public void setRotorPower(int rotorPower) { CoreModelNodeLogic.HardwareProps.setRotorPower(properties, rotorPower); }
    public String getRotorName() { return CoreModelNodeLogic.HardwareProps.getRotorName(properties); }
    public void setRotorName(String rotorName) { CoreModelNodeLogic.HardwareProps.setRotorName(properties, rotorName); }

    public boolean isLargeTurbine() { return CoreMods.getAdapterForNode(this).isLargeTurbine(this); }
    public boolean isTurbine() { return CoreMods.getAdapterForNode(this).isTurbine(this); }
    public double getGeneratorMaxEUt() { return CoreMods.getAdapterForNode(this).getGeneratorMaxPower(this); }
    public void autoCalculateTurbineParallel() { CoreMods.getAdapterForNode(this).autoTuneParallel(this); }

    public int getTierDelta() {
        if (getTargetTier() == null || getRecipeTier() == null) return 0;
        return CoreMods.getAdapterForNode(this).calculateTierDelta(this, getTargetTier(), getRecipeTier());
    }

    /** Also dirties the other layers of a compound machine, which share one calculation. */
    public void markOverclockDirty() {
        role.markDirty();
        if (parentGraph != null && isCompoundNode()) parentGraph.markCompoundGroupRolesDirty(getCompoundGroupId());
    }

    public CoreMods.Adapter getCachedModAdapter() {
        return role instanceof Machine m ? m.getCachedModAdapter() : null;
    }

    public void setCachedModAdapter(CoreMods.Adapter adapter) {
        if (role instanceof Machine m) m.setCachedModAdapter(adapter);
    }

    public CoreModelTypes.Overclock.OverclockResult getOverclockResult() {
        if (role instanceof Machine m) return m.getOverclockResult();
        if (isModule()) return new CoreModelTypes.Overclock.OverclockResult(getBaseDurationTicks(), getBaseEUt(), 1.0, 0);
        return new CoreModelTypes.Overclock.OverclockResult(20.0, 0.0, 1.0, 0);
    }

    public double getEffectiveDurationSeconds() { return role.getEffectiveDurationSeconds(); }
    public int getTotalParallel() { return role instanceof Machine m ? m.getTotalParallel() : 1; }
    public double getSingleMachineEUt() { return role.getSingleMachinePower(); }
    public double getTotalEUt() { return role.getTotalPower(); }
    public double getEffectiveTotalEUt() { return getTotalEUt() * getEfficiency(); }
    public double getNominalCyclesPerSecond() { return role instanceof Machine m ? m.getNominalCyclesPerSecond() : role.getCyclesPerSecond(); }
    public double getCyclesPerSecond() { return role.getCyclesPerSecond(); }
    public double getEffectiveCyclesPerSecond() { return getCyclesPerSecond() * getEfficiency(); }

    public Map<CoreModelRecipe.Stack, Double> calculateInputRates() { return CoreModelNodeLogic.Rates.calculateInputRates(this); }
    public double getInputSlotRate(int index, boolean effective) { return CoreModelNodeLogic.Rates.getInputSlotRate(this, index, effective); }
    public double getEffectiveInputChance(int inputIndex) { return CoreModelNodeLogic.Rates.getEffectiveInputChance(this, inputIndex); }
    public double getEffectiveOutputChance(int outputIndex) { return CoreModelNodeLogic.Rates.getEffectiveOutputChance(this, outputIndex); }
    public double getOutputSlotRate(int index, boolean effective) { return CoreModelNodeLogic.Rates.getOutputSlotRate(this, index, effective); }
    public Map<CoreModelRecipe.Stack, Double> calculateOutputRates() { return CoreModelNodeLogic.Rates.calculateOutputRates(this); }
    public Map<CoreModelRecipe.Stack, Double> calculateEffectiveInputRates() { return calculateEffectiveInputRates(true); }
    public Map<CoreModelRecipe.Stack, Double> calculateEffectiveInputRates(boolean postEvent) { return CoreModelNodeLogic.Rates.calculateEffectiveInputRates(this, postEvent); }
    public Map<CoreModelRecipe.Stack, Double> calculateEffectiveOutputRates() { return calculateEffectiveOutputRates(true); }
    public Map<CoreModelRecipe.Stack, Double> calculateEffectiveOutputRates(boolean postEvent) { return CoreModelNodeLogic.Rates.calculateEffectiveOutputRates(this, postEvent); }
    public double calculateSingleMachineOutputRate(CoreModelRecipe.Stack out) { return CoreModelNodeLogic.Rates.calculateSingleMachineOutputRate(this, out); }
    public double calculateSingleMachineInputRate(CoreModelRecipe.Stack in) { return CoreModelNodeLogic.Rates.calculateSingleMachineInputRate(this, in); }

    public boolean isCompoundNode() { return CoreModelNodeLogic.Compound.isCompoundNode(properties); }
    public boolean isCompoundMaster() { return CoreModelNodeLogic.Compound.isCompoundMaster(properties); }
    public String getCompoundGroupId() { return CoreModelNodeLogic.Compound.getCompoundGroupId(properties); }
    public int getCompoundLayerIndex() { return CoreModelNodeLogic.Compound.getCompoundLayerIndex(properties); }
    public int getCompoundTotalLayers() { return CoreModelNodeLogic.Compound.getCompoundTotalLayers(properties); }
    public String getCompoundMasterNodeId() { return CoreModelNodeLogic.Compound.getCompoundMasterNodeId(properties); }
    public void setCompoundMetadata(String groupId, int layerIndex, int totalLayers, String masterId) {
        CoreModelNodeLogic.Compound.setCompoundMetadata(properties, groupId, layerIndex, totalLayers, masterId);
    }

    public CompoundTag serializeNBT() { return CoreStorageNodes.serialize(this); }
    public CompoundTag serializeNBT(Set<CoreModelGraph> visitedGraphs, int depth) { return CoreStorageNodes.serialize(this, visitedGraphs, depth); }
    public static CoreModelNode deserializeNBT(CompoundTag tag) { return CoreStorageNodes.deserialize(tag); }
}
