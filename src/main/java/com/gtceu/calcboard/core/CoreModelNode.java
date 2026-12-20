package com.gtceu.calcboard.core;
import com.gtceu.calcboard.core.CoreModelTypes.Notify;
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis;
import com.gtceu.calcboard.core.CoreModelTypes.Toggle;
import com.gtceu.calcboard.core.CoreModelTypes.Build;
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow;
import com.gtceu.calcboard.core.CoreModelTypes.Side;
import com.gtceu.calcboard.core.CoreModelRoles.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import static com.gtceu.calcboard.core.CoreUtil.Numbers.EPS;
import static com.gtceu.calcboard.core.CoreUtil.*;
public class CoreModelNode {
    public String id;
    public String name;
    /** Whether the card's name follows its recipe or was typed by the player. */
    public enum Naming { AUTO, CUSTOM }

    /** Inputs on the left (normal) or on the right (flipped). */
    public enum Facing {
        NORMAL, FLIPPED;
        public Facing other() { return this == NORMAL ? FLIPPED : NORMAL; }
    }

    /** The anchor is the machine Balance works out all other counts from. */
    public enum Anchoring { FREE, ANCHOR }

    public Naming naming = Naming.AUTO;
    public double posX;
    public double posY;
    /** Width of the compact machine card, shared with the web board. */
    public static final int DEFAULT_CARD_WIDTH = 120;
    private int cardWidth = DEFAULT_CARD_WIDTH;
    private int cardHeight = 0;
    public Facing facing = Facing.NORMAL;
    public Anchoring anchoring = Anchoring.FREE;
    public final List<CoreModelRecipe.Stack> inputs = new ArrayList<>();
    public final List<CoreModelRecipe.Stack> outputs = new ArrayList<>();
    public final CoreModelNodeLogic.PortVisibility portVisibility = new CoreModelNodeLogic.PortVisibility();
    public final CoreModelProps.Store properties = new CoreModelProps.Store();
    public transient CoreModelGraph parentGraph = null;
    /** Set by every constructor and never null afterwards. */
    public CoreModelRoles.Role role;
    private CoreModelRecipe.Spec baseSpec;
    private transient Toggle portsDirty = Toggle.ON;
    private transient List<CoreModelTypes.Ports.Projected> projectedInputs = Collections.emptyList();
    private transient List<CoreModelTypes.Ports.Projected> projectedOutputs = Collections.emptyList();

    public record PortOrigin(String internalNodeId, int internalPortIndex) {
        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("nodeId", internalNodeId);
            tag.putInt("portIdx", internalPortIndex);
            return tag;
        }

        public static PortOrigin deserializeNBT(CompoundTag tag) { return new PortOrigin(tag.getString("nodeId"), tag.getInt("portIdx")); }
    }

    public CoreModelNode(String id, String name, double baseDurationTicks, double baseEUt, CoreModelTypes.Voltage recipeTier) {
        this.id = id;
        this.name = name;
        properties.changeListener = this::markPortsDirty;
        setRole(new Machine(baseDurationTicks, baseEUt, recipeTier));
    }

    public static CoreModelNode create(ResourceLocation machineId, String name, double baseDurationTicks, double baseEUt, CoreModelTypes.Voltage recipeTier) {
        CoreModelNode node = new CoreModelNode(UUID.randomUUID().toString(), name, baseDurationTicks, baseEUt, recipeTier);
        if (machineId != null) {
            node.setMachineIcon(machineId);
            node.setRecipeCategoryId(machineId);
            node.getAvailableWorkstations().add(machineId);
        }
        try { net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new CoreModelTypes.Events.Node.Created(node)); } catch (Throwable ignored) {}
        return node;
    }

    public static CoreModelNode create(String name, double baseDurationTicks, double baseEUt, CoreModelTypes.Voltage recipeTier) { return create(CoreModelNodeLogic.Workstations.resolveLocationFromName(name), name, baseDurationTicks, baseEUt, recipeTier); }

    public static CoreModelNode createJunction(double posX, double posY) {
        CoreModelNode node = new CoreModelNode(UUID.randomUUID().toString(), "Reroute", 0.0, 0.0, CoreModelTypes.Voltage.ULV);
        node.setRole(new Junction());
        node.setPos(posX, posY);
        return node;
    }

    private CoreModelNode(CoreModelNode other, String newId, Set<CoreModelGraph> visitedGraphs, int depth) {
        this.id = newId;
        copyFieldsFrom(other, visitedGraphs, depth);
    }

    protected void copyFieldsFrom(CoreModelNode other, Set<CoreModelGraph> visitedGraphs, int depth) {
        this.posX = other.posX;
        this.posY = other.posY;
        this.facing = other.facing;
        this.anchoring = other.anchoring;
        this.baseSpec = other.baseSpec;
        setRole(other.role.copy(visitedGraphs, depth));
        this.name = other.name;
        this.naming = other.naming;
        this.cardWidth = other.cardWidth;
        this.cardHeight = other.cardHeight;
        copyStacks(other.inputs, inputs);
        copyStacks(other.outputs, outputs);
        portVisibility.copyFrom(other.portVisibility);
        properties.copyFrom(other.properties);
        properties.changeListener = this::markPortsDirty;
        syncProjectedPorts();
    }

    /** Replaces {@code into} with copies of {@code from}. */
    private static void copyStacks(List<CoreModelRecipe.Stack> from, List<CoreModelRecipe.Stack> into) {
        into.clear();
        for (CoreModelRecipe.Stack s : from) into.add(s.copy());
    }

    public CoreModelNode copy() { return copy(UUID.randomUUID().toString()); }
    public CoreModelNode copy(String newId) { return copy(newId, Collections.newSetFromMap(new IdentityHashMap<>()), 0); }
    public CoreModelNode copy(String newId, Set<CoreModelGraph> visitedGraphs, int depth) { return new CoreModelNode(this, newId, visitedGraphs, depth); }

    public void setRole(CoreModelRoles.Role newRole) {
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
    public Machine asMachine() { return as(Machine.class, "machine"); }
    public SubPage asModule() { return as(SubPage.class, "module"); }
    public Junction asJunction() { return as(Junction.class, "junction"); }

    private <T extends CoreModelRoles.Role> T as(Class<T> type, String what) {
        if (type.isInstance(role)) return type.cast(role);
        throw new IllegalStateException("Node " + id + " is not a " + what + " (role=" + role.getRoleType() + ")");
    }

    public void setName(String name) { this.name = name; }
    public String getRawName() { return or(name, ""); }

    public String getMachineDisplayName() {
        ResourceLocation icon = getMachineIcon();
        if (icon != null) return CoreModelNodeLogic.Workstations.getWorkstationDisplayName(icon);
        return !blank(name) ? name : "Unknown Machine";
    }

    public ResourceLocation getMachineIcon() { return role instanceof Machine m ? m.machineIcon : null; }

    public void setMachineIcon(ResourceLocation machineIcon) {
        if (role instanceof Machine m) {
            m.setMachineIcon(machineIcon);
            markPortsDirty();
        }
    }

    public double getBaseDurationTicks() { return role instanceof Machine m ? m.baseDurationTicks : role instanceof SubPage s ? s.baseDurationTicks : 0.0; }

    public void setBaseDurationTicks(double baseDurationTicks) {
        if (role instanceof Machine m) m.setBaseDurationTicks(baseDurationTicks);
        else if (role instanceof SubPage s) s.setBaseDurationTicks(baseDurationTicks);
        if (baseSpec != null) { baseSpec = new CoreModelRecipe.Spec(baseSpec.recipeId(), baseSpec.categoryId(), baseDurationTicks, baseSpec.baseEUt(), baseSpec.baseInputs(), baseSpec.baseOutputs()); }
    }

    public double getBaseEUt() { return role instanceof Machine m ? m.baseEUt : role instanceof SubPage s ? s.baseEUt : 0.0; }

    public void setBaseEUt(double baseEUt) {
        if (role instanceof Machine m) m.setBaseEUt(baseEUt);
        else if (role instanceof SubPage s) s.setBaseEUt(baseEUt);
        if (baseSpec != null) { baseSpec = new CoreModelRecipe.Spec(baseSpec.recipeId(), baseSpec.categoryId(), baseSpec.baseDurationTicks(), baseEUt, baseSpec.baseInputs(), baseSpec.baseOutputs()); }
    }

    public CoreModelTypes.Voltage getRecipeTier() { return role instanceof Machine m ? m.recipeTier : CoreModelTypes.Voltage.ULV; }
    public void setRecipeTier(CoreModelTypes.Voltage recipeTier) { if (role instanceof Machine m) m.setRecipeTier(recipeTier); }
    public CoreModelTypes.Voltage getTargetTier() { return role instanceof Machine m ? m.targetTier : role instanceof SubPage s ? s.targetTier : CoreModelTypes.Voltage.ULV; }

    public void setTargetTier(CoreModelTypes.Voltage targetTier) {
        if (role instanceof Machine m) m.setTargetTier(targetTier);
        else if (role instanceof SubPage s) s.setTargetTier(targetTier);
    }

    public ResourceLocation getWorkstationForTier(CoreModelTypes.Voltage tier) { return CoreModelNodeLogic.Workstations.getWorkstationForTier(this, tier); }
    public ResourceLocation getWorkstationForTierFromList(CoreModelTypes.Voltage tier) { return CoreModelNodeLogic.Workstations.getWorkstationForTierFromList(this, tier); }
    /** A module's count is its scale multiplier. */
    public double getMachineCount() { return role instanceof Machine m ? m.machineCount : role instanceof SubPage s ? s.scaleMultiplier : 1.0; }

    public void setMachineCount(double machineCount) {
        if (role instanceof Machine m) m.setMachineCount(machineCount);
        else if (role instanceof SubPage s) s.setScaleMultiplier(machineCount);
    }

    public int getParallel() { return role instanceof Machine m ? m.parallel : 1; }
    public void setParallel(int parallel) { if (role instanceof Machine m) m.setParallel(parallel); }
    public CoreModelTypes.Overclock getOverclockMode() { return role instanceof Machine m ? m.overclockMode : CoreModelTypes.Overclock.STANDARD; }
    public void setOverclockMode(CoreModelTypes.Overclock overclockMode) { if (role instanceof Machine m) m.setOverclockMode(overclockMode); }
    public boolean isGenerator() { return role instanceof Machine m ? m.isGenerator() : role instanceof SubPage s && s.powerFlow == PowerFlow.GENERATOR; }

    public void setGenerator(PowerFlow powerFlow) {
        if (role instanceof Machine m) m.setGenerator(powerFlow);
        else if (role instanceof SubPage s) s.powerFlow = powerFlow;
    }

    public int getCircuitNumber() { return properties.get(CoreModelProps.CIRCUIT_NUMBER); }
    public void setCircuitNumber(int circuitNumber) { properties.set(CoreModelProps.CIRCUIT_NUMBER, circuitNumber); }
    public CoreModelTypes.Energy getEnergyType() { return role instanceof Machine m ? m.getEnergyType() : role instanceof SubPage s ? s.energyType : CoreModelTypes.Energy.NONE; }
    public CoreModelTypes.Energy getEnergyTypeOverride() { return role instanceof Machine m ? m.energyType : null; }

    public void setEnergyType(CoreModelTypes.Energy energyType) {
        if (role instanceof Machine m) m.setEnergyType(energyType);
        else if (role instanceof SubPage s) s.setEnergyType(energyType);
    }

    public void setPos(double posX, double posY) { this.posX = posX; this.posY = posY; }
    public int getCardWidth() { return role.isFixedSize() ? role.getDefaultCardWidth() : clamp(cardWidth, DEFAULT_CARD_WIDTH, 500); }
    public void setCardWidth(int cardWidth) { this.cardWidth = role.isFixedSize() ? role.getDefaultCardWidth() : clamp(cardWidth, DEFAULT_CARD_WIDTH, 500); }

    /** The compact card's own height: a name strip, one 18px row per shown slot, room for the machine and count, the power row and the reason bar. */
    public int getAutoCardHeight() {
        if (isJunction()) return 32;
        int rows = Math.max(getVisibleInputIndices().size() - (getVisibleInputIndices().contains(steamSlot()) ? 1 : 0), getVisibleOutputIndices().size());
        return Math.max(74, 18 + rows * 18 + 6 + (portVisibility.getTotalHiddenCount() > 0 ? 12 : 0)) + (hasPowerRow() ? 20 : 0) + (hasReasonBar() ? 11 : 0);
    }

    /** Whether the card ends in a bar saying why the machine runs below full speed ({@link CoreSolver#reason}). */
    public boolean hasReasonBar() { return !isJunction() && getEfficiency() < CoreSolver.FULL_SPEED; }

    /** The steam slot of a machine in steam mode, which sits in the card's power row; -1 when there is none. */
    public int steamSlot() {
        var in = getProjectedInputs();
        for (int i = 0; i < in.size() && i < inputs.size(); i++) { if (CoreModelTypes.Ports.STEAM_MODE.equals(in.get(i).sourceAddonId())) return i; }
        return -1;
    }

    /** Whether the card ends in a power row, like GTNH Planner's: it burns steam, or makes or takes EU. */
    public boolean hasPowerRow() { return !isJunction() && (steamSlot() >= 0 || getEnergyType() == CoreModelTypes.Energy.ELECTRIC_EU && getBaseEUt() > 0); }

    /** How tall the card is drawn: its own height, or taller if it was stretched. */
    public int getDisplayHeight() { return Math.max(getAutoCardHeight(), getCardHeight()); }
    public int getCardHeight() { return role.isFixedSize() ? role.getDefaultCardHeight() : clamp(cardHeight, 0, 600); }
    public void setCardHeight(int cardHeight) { this.cardHeight = role.isFixedSize() ? role.getDefaultCardHeight() : clamp(cardHeight, 0, 600); }
    public double getEfficiency() { return role instanceof Machine m ? m.efficiency : role instanceof SubPage s ? s.efficiency : 1.0; }

    public void setEfficiency(double efficiency) {
        if (role instanceof Machine m) m.setEfficiency(efficiency);
        else if (role instanceof SubPage s) s.setEfficiency(efficiency);
    }

    /** Switching role also resets the card size: 32x32 for a junction, the default card for a machine. */
    public void setJunction(Toggle junction) {
        if (junction == Toggle.ON && !isJunction()) setRole(new Junction());
        else if (junction == Toggle.OFF && isJunction()) setRole(new Machine());
    }

    public CoreModelTypes.Supply getSupplyMode() { return role instanceof Junction j ? j.supplyMode : CoreModelTypes.Supply.NONE; }
    public void setSupplyMode(CoreModelTypes.Supply supplyMode) { if (role instanceof Junction j) j.setSupplyMode(supplyMode); }
    public boolean isExternalSupply() { return role instanceof Junction j && j.isExternalSupply(); }
    public boolean isInfiniteSupply() { return role instanceof Junction j && j.isInfiniteSupply(); }
    public boolean isVoidSink() { return role instanceof Junction j && j.isVoidSink(); }
    public boolean isFixedDrain() { return role instanceof Junction j && j.isFixedDrain(); }
    public double getExternalSupplyRate() { return role instanceof Junction j ? j.getExternalSupplyRate() : 0.0; }
    public void setExternalSupplyRate(double rate) { if (role instanceof Junction j) j.setExternalSupplyRate(rate); }
    public double getExternalDrainRate() { return role instanceof Junction j ? j.externalDrainRate : 0.0; }
    public void setExternalDrainRate(double rate) { if (role instanceof Junction j) j.setExternalDrainRate(rate); }
    public boolean isLinkedJunction() { return role instanceof Junction j && j.isLinkedJunction(); }
    public double getAllocatedInputRate() { return role instanceof Junction j ? j.allocatedInputRate : 0.0; }
    public void setAllocatedInputRate(double rate) { if (role instanceof Junction j) j.setAllocatedInputRate(rate); }
    public double getAllocatedExportRate() { return role instanceof Junction j ? j.allocatedExportRate : 0.0; }
    public void setAllocatedExportRate(double rate) { if (role instanceof Junction j) j.setAllocatedExportRate(rate); }
    public String getLinkedSourcePageId() { return role instanceof Junction j ? j.linkedSourcePageId : ""; }
    public void setLinkedSourcePageId(String pageId) { if (role instanceof Junction j) j.setLinkedSourcePageId(pageId); }
    public String getLinkedSourceNodeId() { return role instanceof Junction j ? j.linkedSourceNodeId : ""; }
    public void setLinkedSourceNodeId(String nodeId) { if (role instanceof Junction j) j.setLinkedSourceNodeId(nodeId); }
    public void setLinkedSource(String pageId, String nodeId) { if (role instanceof Junction j) j.setLinkedSource(pageId, nodeId); }
    public List<CoreModelTypes.Ports.CrossPageTarget> getExportTargets() { return role instanceof Junction j ? j.getExportTargets() : Collections.emptyList(); }
    public void addExportTarget(CoreModelTypes.Ports.CrossPageTarget target) { if (role instanceof Junction j) j.addExportTarget(target); }
    public int getCustomParallel() { return role instanceof Machine m ? m.customParallel : 0; }
    public void setCustomParallel(int customParallel) { if (role instanceof Machine m) m.setCustomParallel(customParallel); }
    public void bindJunctionIngredient(CoreModelRecipe.Stack stack) { if (role instanceof Junction j) j.bindIngredient(stack); }
    public void unbindJunctionIngredient() { if (role instanceof Junction j) j.unbindIngredient(); }

    public CoreModelRecipe.Stack getJunctionIngredient() {
        if (role instanceof Junction j && j.boundIngredient != null) return j.boundIngredient;
        return !outputs.isEmpty() ? outputs.get(0) : null;
    }

    public double getTargetBatchAmount() { return properties.get(CoreModelProps.TARGET_BATCH_AMOUNT); }
    public void setTargetBatchAmount(double amount) { properties.set(CoreModelProps.TARGET_BATCH_AMOUNT, Math.max(0.0, amount)); }
    public boolean hasTargetBatch() { return getTargetBatchAmount() > EPS; }
    // Junction settings live in the role; any other node keeps them in its properties.
    public boolean isJunctionBuffer() { return role instanceof Junction j ? j.isBuffer() : properties.get(CoreModelProps.JUNCTION_IS_BUFFER); }

    public void setJunctionBuffer(Toggle buffering) {
        if (role instanceof Junction j) j.setBuffer(buffering);
        else properties.set(CoreModelProps.JUNCTION_IS_BUFFER, buffering == Toggle.ON);
    }

    public double getJunctionBufferSize() { return role instanceof Junction j ? j.getBufferSize() : properties.get(CoreModelProps.JUNCTION_BUFFER_SIZE); }

    public void setJunctionBufferSize(double size) {
        if (role instanceof Junction j) j.setBufferSize(size);
        else properties.set(CoreModelProps.JUNCTION_BUFFER_SIZE, Math.max(0.0, size));
    }

    public double getJunctionChargeDuration(CoreModelGraph graph) { return role instanceof Junction j ? j.getChargeDuration(graph) : CoreModelNodeLogic.Junction.getJunctionChargeDuration(this, graph); }
    public CoreModelTypes.SplitMode getJunctionSplitMode() { return role instanceof Junction j ? j.getSplitMode() : properties.get(CoreModelProps.JUNCTION_SPLIT_MODE); }

    public void setJunctionSplitMode(CoreModelTypes.SplitMode mode) {
        if (role instanceof Junction j) j.setSplitMode(mode);
        else properties.set(CoreModelProps.JUNCTION_SPLIT_MODE, mode);
    }

    public void setOutputPort(Toggle isOutput) { properties.set(CoreModelProps.IS_OUTPUT_PORT, isOutput == Toggle.ON); }

    /** Turns a machine into a module or back, carrying over duration, EU/t, tier and the generator flag. */
    public void setModule(Toggle module) {
        if ((module == Toggle.ON) == isModule()) return;
        if (module == Toggle.ON) {
            Machine m = role instanceof Machine x ? x : null;
            SubPage sub = new SubPage();
            sub.setBaseDurationTicks(m != null ? m.baseDurationTicks : 20.0);
            sub.setBaseEUt(m != null ? m.baseEUt : 0.0);
            sub.setTargetTier(m != null ? m.targetTier : CoreModelTypes.Voltage.LV);
            sub.powerFlow = m != null && m.isGenerator() ? PowerFlow.GENERATOR : PowerFlow.CONSUMER;
            setRole(sub);
        } else {
            SubPage sub = asModule();
            Machine machine = new Machine(sub.baseDurationTicks, sub.baseEUt, sub.targetTier);
            machine.setGenerator(sub.powerFlow);
            setRole(machine);
        }
    }

    public CoreModelGraph getSubGraph() { return role instanceof SubPage s ? s.subGraph : null; }
    public void setSubGraph(CoreModelGraph subGraph) { if (role instanceof SubPage s) s.subGraph = subGraph; }
    public int getContainedMachineCount() { return role instanceof SubPage s ? s.containedMachineCount : 0; }
    public void setContainedMachineCount(int count) { if (role instanceof SubPage s) s.setContainedMachineCount(count); }
    public String getSubPageId() { return role instanceof SubPage s ? s.subPageId : ""; }
    public void setSubPageId(String subPageId) { if (role instanceof SubPage s) s.setSubPageId(subPageId); }

    public CoreStoragePages.Page getDedicatedSubPage() {
        String pageId = getSubPageId();
        return pageId.isEmpty() ? null : CoreStorage.getInstance().pageManager.getPage(pageId).orElse(null);
    }

    // Anything but a module gets a throwaway list.
    public List<List<PortOrigin>> getModuleInputOrigins() { return portOrigins().inputOrigins; }
    public List<List<PortOrigin>> getModuleOutputOrigins() { return portOrigins().outputOrigins; }
    private CoreModelNodeLogic.PortOrigins portOrigins() { return role instanceof SubPage s ? s.portOriginManager : new CoreModelNodeLogic.PortOrigins(); }
    public void addInput(CoreModelRecipe.Stack stack) { addStack(stack, Side.INPUT); }
    public void addOutput(CoreModelRecipe.Stack stack) { addStack(stack, Side.OUTPUT); }

    /** With hardware slots on the card the stack goes into the base recipe and the slots are rebuilt from it. */
    private void addStack(CoreModelRecipe.Stack stack, Side side) {
        if (stack == null) return;
        if (hasAuxiliaryPorts(side == Side.INPUT ? getProjectedInputs() : getProjectedOutputs())) {
            var ins = extractCore(Side.INPUT);
            var outs = extractCore(Side.OUTPUT);
            (side == Side.INPUT ? ins : outs).add(stack);
            baseSpec = new CoreModelRecipe.Spec(baseSpec != null ? baseSpec.recipeId() : id, baseSpec != null ? baseSpec.categoryId() : getRecipeCategoryId(), getBaseDurationTicks(), getBaseEUt(), ins, outs);
            syncProjectedPorts();
            return;
        }
        (side == Side.INPUT ? inputs : outputs).add(stack);
        if (baseSpec != null) {
            var grown = new ArrayList<CoreModelRecipe.Stack>(side == Side.INPUT ? baseSpec.baseInputs() : baseSpec.baseOutputs());
            grown.add(stack);
            baseSpec = side == Side.INPUT ? respec(grown, baseSpec.baseOutputs()) : respec(baseSpec.baseInputs(), grown);
        }
        markPortsDirty();
    }

    private CoreModelRecipe.Spec respec(List<CoreModelRecipe.Stack> ins, List<CoreModelRecipe.Stack> outs) { return new CoreModelRecipe.Spec(baseSpec.recipeId(), baseSpec.categoryId(), baseSpec.baseDurationTicks(), baseSpec.baseEUt(), ins, outs); }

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

    private static boolean hasAuxiliaryPorts(List<CoreModelTypes.Ports.Projected> ports) { return ports.stream().anyMatch(CoreModelTypes.Ports.Projected::isAuxiliary); }

    public CoreModelRecipe.Spec getBaseSpec() {
        if (baseSpec == null) { baseSpec = new CoreModelRecipe.Spec(id, getRecipeCategoryId(), getBaseDurationTicks(), getBaseEUt(), extractCore(Side.INPUT), extractCore(Side.OUTPUT)); }
        return baseSpec;
    }

    /** The base-recipe stacks: from the spec, else the core projected slots, else the plain slot list. */
    private List<CoreModelRecipe.Stack> extractCore(Side side) {
        if (baseSpec != null) return new ArrayList<>(side == Side.INPUT ? baseSpec.baseInputs() : baseSpec.baseOutputs());
        List<CoreModelTypes.Ports.Projected> projected = side == Side.INPUT ? projectedInputs : projectedOutputs;
        if (projected.isEmpty()) return new ArrayList<>(side == Side.INPUT ? inputs : outputs);
        var list = new ArrayList<CoreModelRecipe.Stack>();
        for (CoreModelTypes.Ports.Projected p : projected) if (p.isCore()) list.add(p.stack());
        return list;
    }

    public void setBaseSpec(CoreModelRecipe.Spec baseSpec) {
        setBaseSpecOnly(baseSpec);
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

    public boolean isManualOverride() { return properties.get(CoreModelProps.IS_MANUAL_OVERRIDE); }
    public void setManualOverride(Toggle manual) { properties.set(CoreModelProps.IS_MANUAL_OVERRIDE, manual == Toggle.ON); }
    private boolean hasOriginalRecipeSpec() { return !properties.get(CoreModelProps.ORIGINAL_RECIPE_SPEC).isEmpty(); }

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
        setManualOverride(Toggle.ON);
        markOverclockDirty();
    }

    public void overrideBaseEUt(double eut, Toggle isGen) {
        captureOriginalRecipeSpec();
        double absEUt = Math.abs(eut);
        setBaseEUt(absEUt);
        setGenerator(isGen == Toggle.ON ? PowerFlow.GENERATOR : PowerFlow.CONSUMER);
        if (absEUt > 0.0) {
            CoreModelTypes.Voltage minTier = CoreModelTypes.Voltage.getTierForVoltage((long) absEUt);
            setRecipeTier(minTier);
            if (getTargetTier() == null || getTargetTier().voltage < minTier.voltage) setTargetTier(minTier);
            if (getEnergyType() == CoreModelTypes.Energy.NONE) setEnergyType(CoreModelTypes.Energy.ELECTRIC_EU);
        }
        else { setEnergyType(CoreModelTypes.Energy.NONE); }
        setManualOverride(Toggle.ON);
        markOverclockDirty();
    }

    public void overrideInputAmount(int portIndex, double amount) { overrideAmount(portIndex, amount, Side.INPUT); }
    public void overrideOutputAmount(int portIndex, double amount) { overrideAmount(portIndex, amount, Side.OUTPUT); }

    /** Sets a base-recipe amount (at least 0.0001) by slot index; hardware slots can't be overridden. */
    private void overrideAmount(int portIndex, double amount, Side side) {
        if (portIndex < 0) return;
        List<CoreModelTypes.Ports.Projected> projected = side == Side.INPUT ? getProjectedInputs() : getProjectedOutputs();
        int target = portIndex;
        if (portIndex < projected.size()) {
            CoreModelTypes.Ports.Projected port = projected.get(portIndex);
            if (port.isAuxiliary()) return;
            if (port.coreIndex() >= 0) target = port.coreIndex();
        }
        captureOriginalRecipeSpec();
        getBaseSpec();
        var ins = extractCore(Side.INPUT);
        var outs = extractCore(Side.OUTPUT);
        List<CoreModelRecipe.Stack> changed = side == Side.INPUT ? ins : outs;
        if (target >= changed.size()) return;
        changed.set(target, changed.get(target).withAmount(Math.max(EPS, amount)));
        baseSpec = respec(ins, outs);
        setManualOverride(Toggle.ON);
        syncProjectedPorts();
    }

    /** Puts back the recipe saved by {@link #captureOriginalRecipeSpec}; false if there is none. */
    public boolean resetToOriginalRecipe() {
        if (!hasOriginalRecipeSpec()) return false;
        CompoundTag origTag = properties.get(CoreModelProps.ORIGINAL_RECIPE_SPEC);
        CoreModelRecipe.Spec originalSpec = CoreModelRecipe.Spec.deserializeNBT(origTag);
        setBaseDurationTicks(originalSpec.baseDurationTicks());
        setBaseEUt(originalSpec.baseEUt());
        if (origTag.contains("isGenerator")) setGenerator(origTag.getBoolean("isGenerator") ? PowerFlow.GENERATOR : PowerFlow.CONSUMER);
        if (origTag.contains("energyType")) {
            try { setEnergyType(CoreModelTypes.Energy.valueOf(origTag.getString("energyType"))); } catch (Throwable ignored) {}
        }
        if (origTag.contains("recipeTier")) {
            try { setRecipeTier(CoreModelTypes.Voltage.valueOf(origTag.getString("recipeTier"))); } catch (Throwable ignored) {}
        }
        else if (originalSpec.baseEUt() > 0.0) { setRecipeTier(CoreModelTypes.Voltage.getTierForVoltage((long) originalSpec.baseEUt())); }
        setBaseSpec(originalSpec);
        properties.set(CoreModelProps.IS_MANUAL_OVERRIDE, false);
        properties.set(CoreModelProps.ORIGINAL_RECIPE_SPEC, new CompoundTag());
        markPortsDirty();
        return true;
    }

    public void markPortsDirty() {
        portsDirty = Toggle.ON;
        markOverclockDirty();
    }

    /** Rebuilds the card's slots from the base recipe; a mod extension or adapter may add hardware slots. */
    public void ensurePortsProjected() {
        if (portsDirty == Toggle.OFF) return;
        CoreModelRecipe.Spec spec = getBaseSpec();
        CoreMods.PortProjection provider = CoreMods.findExtension(this, CoreMods.PortProjection.class).orElseGet(() -> CoreMods.getAdapterForNode(this));
        projectedInputs = provider.projectInputPorts(this, spec);
        projectedOutputs = provider.projectOutputPorts(this, spec);
        portsDirty = Toggle.OFF;
    }

    public List<CoreModelTypes.Ports.Projected> getProjectedInputs() {
        ensurePortsProjected();
        return projectedInputs;
    }

    public List<CoreModelTypes.Ports.Projected> getProjectedOutputs() {
        ensurePortsProjected();
        return projectedOutputs;
    }

    public CoreModelTypes.Ports.Projected getProjectedInput(int index) { return at(getProjectedInputs(), index); }
    public CoreModelTypes.Ports.Projected getProjectedOutput(int index) { return at(getProjectedOutputs(), index); }
    private static CoreModelTypes.Ports.Projected at(List<CoreModelTypes.Ports.Projected> list, int index) { return index >= 0 && index < list.size() ? list.get(index) : null; }

    public boolean isAuxiliaryInputPort(int index) {
        CoreModelTypes.Ports.Projected p = getProjectedInput(index);
        return p != null && p.isAuxiliary();
    }

    /** A slot that takes power and is no recipe part: a steam machine's steam, or steam into a generator. */
    public boolean isPowerInput(int index) {
        CoreModelTypes.Ports.Projected p = getProjectedInput(index);
        return p != null && (CoreModelTypes.Ports.STEAM_MODE.equals(p.sourceAddonId()) || isGenerator() && p.stack().isFluid() && p.stack().id.getPath().equals("steam"));
    }

    public boolean isAuxiliaryOutputPort(int index) {
        CoreModelTypes.Ports.Projected p = getProjectedOutput(index);
        return p != null && p.isAuxiliary();
    }

    /** Re-projects the slots and makes the plain slot lists match them. */
    public void syncProjectedPorts() {
        markPortsDirty();
        ensurePortsProjected();
        refill(inputs, projectedInputs);
        refill(outputs, projectedOutputs);
        markOverclockDirty();
    }

    /** The recipe only knows each slot's first ingredient, so a slot keeps the alternative it had picked. */
    private static void refill(List<CoreModelRecipe.Stack> ports, List<CoreModelTypes.Ports.Projected> projected) {
        var old = new ArrayList<CoreModelRecipe.Stack>(ports);
        ports.clear();
        for (CoreModelTypes.Ports.Projected p : projected) ports.add(p.stack().copy());
        for (int i = 0; i < Math.min(old.size(), ports.size()); i++) ports.get(i).selectAlternative(old.get(i).id);
    }

    public void hideInputPort(int index) { portVisibility.hideInputPort(index, inputs.size()); }
    public void hideOutputPort(int index) { portVisibility.hideOutputPort(index, outputs.size()); }
    public void setOutputPortVoided(int index, Toggle voided) { portVisibility.setOutputPortVoided(index, voided, outputs.size()); }
    public List<Integer> getVisibleInputIndices() { return portVisibility.getVisibleInputIndices(inputs.size()); }
    public List<Integer> getVisibleOutputIndices() { return portVisibility.getVisibleOutputIndices(outputs.size()); }
    public List<ResourceLocation> getAvailableWorkstations() { return role instanceof Machine m ? m.getAvailableWorkstations() : Collections.emptyList(); }
    public void setAvailableWorkstations(List<ResourceLocation> availableWorkstations) { if (role instanceof Machine m) m.setAvailableWorkstations(availableWorkstations); }
    public ResourceLocation getRecipeCategoryId() { return role instanceof Machine m ? m.recipeCategoryId : null; }

    public void setRecipeCategoryId(ResourceLocation recipeCategoryId) {
        if (role instanceof Machine m) m.setRecipeCategoryId(recipeCategoryId);
        if (baseSpec != null) { baseSpec = new CoreModelRecipe.Spec(baseSpec.recipeId(), recipeCategoryId, baseSpec.baseDurationTicks(), baseSpec.baseEUt(), baseSpec.baseInputs(), baseSpec.baseOutputs()); }
    }

    public List<CoreCatalogAddon> getAddons() { return role instanceof Machine m ? m.addons : Collections.emptyList(); }
    public int countOf(CoreCatalogAddon addon) { return (int) getAddons().stream().filter(a -> a.id.equals(addon.id)).count(); }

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

    public double getCombinedDurationMultiplier() { return role instanceof Machine m ? m.getCombinedDurationMultiplier() : 1.0; }
    public double getCombinedEutMultiplier() { return role instanceof Machine m ? m.getCombinedEutMultiplier() : 1.0; }
    public int getCombinedParallelMultiplier() { return role instanceof Machine m ? m.getCombinedParallelMultiplier() : 1; }
    public boolean hasPowerConstantAddon() { return role instanceof Machine m && m.hasPowerConstantAddon(); }
    public CoreModelTypes.SteamMode getSteamMode() { return properties.get(CoreModelProps.STEAM_MODE); }
    public void setSteamMode(CoreModelTypes.SteamMode steamMode) { CoreModelNodeLogic.Steam.setSteamMode(this, steamMode); }
    public boolean supportsSteamMode() { return CoreModelNodeLogic.Steam.supportsSteamMode(this); }
    public boolean isLiquidBoilerRecipe() { return CoreMods.getAdapterForNode(this).isLiquidBoilerRecipe(this); }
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
    public boolean hasThreading() { return CoreMods.getAdapterForNode(this).hasThreading(this); }
    public void setThreadingActive(Toggle active) { CoreMods.getAdapterForNode(this).setThreadingActive(this, active); }
    public int getRequiredReflectorTier() { return CoreModelNodeLogic.Reflector.getRequiredReflectorTier(properties); }
    public void setRequiredReflectorTier(int tier) { CoreModelNodeLogic.Reflector.setRequiredReflectorTier(properties, tier); }
    public int getInstalledReflectorTier() { return CoreModelNodeLogic.Reflector.getInstalledReflectorTier(getAddons()); }
    public boolean hasValidReflector() { return CoreModelNodeLogic.Reflector.hasValidReflector(properties, getAddons()); }

    public void setParentGraph(CoreModelGraph parentGraph) {
        this.parentGraph = parentGraph;
        markOverclockDirty();
    }

    public List<Component> getOperationalWarnings(CoreModelGraph graph) { return CoreModelNodeLogic.Multiblock.getOperationalWarnings(this, graph); }
    public boolean isMultiblock() { return role instanceof Machine m && m.build == Build.MULTIBLOCK; }
    public void setMultiblock(Build build) { if (role instanceof Machine m) m.setMultiblock(build); }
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
        if (getTargetTier() == null) return 0;
        return CoreMods.getAdapterForNode(this).calculateTierDelta(this, getTargetTier(), getRecipeTier());
    }

    /** Also dirties the other layers of a compound machine, which share one calculation. */
    public void markOverclockDirty() {
        role.markDirty();
        if (parentGraph != null && isCompoundNode()) parentGraph.markCompoundGroupRolesDirty(getCompoundGroupId());
    }

    public CoreMods.Adapter getCachedModAdapter() { return role instanceof Machine m ? m.cachedModAdapter : null; }
    public void setCachedModAdapter(CoreMods.Adapter adapter) { if (role instanceof Machine m) m.cachedModAdapter = adapter; }

    public CoreModelTypes.Overclock.OverclockResult getOverclockResult() {
        if (role instanceof Machine m) return m.getOverclockResult();
        if (isModule()) return new CoreModelTypes.Overclock.OverclockResult(getBaseDurationTicks(), getBaseEUt(), 1.0, 0);
        return new CoreModelTypes.Overclock.OverclockResult(20.0, 0.0, 1.0, 0);
    }

    public int getTotalParallel() { return role instanceof Machine m ? m.getTotalParallel() : 1; }
    public double getEffectiveTotalEUt() { return role.getTotalPower() * getEfficiency(); }
    public double getNominalCyclesPerSecond() { return role instanceof Machine m ? m.getNominalCyclesPerSecond() : role.getCyclesPerSecond(); }
    public double getEffectiveCyclesPerSecond() { return role.getCyclesPerSecond() * getEfficiency(); }
    public Map<CoreModelRecipe.Stack, Double> calculateInputRates() { return CoreModelNodeLogic.Rates.calculateInputRates(this); }
    public double getInputSlotRate(int index, RateBasis basis) { return CoreModelNodeLogic.Rates.getInputSlotRate(this, index, basis); }
    public double getEffectiveInputChance(int inputIndex) { return CoreModelNodeLogic.Rates.getEffectiveInputChance(this, inputIndex); }
    public double getEffectiveOutputChance(int outputIndex) { return CoreModelNodeLogic.Rates.getEffectiveOutputChance(this, outputIndex); }
    public double getOutputSlotRate(int index, RateBasis basis) { return CoreModelNodeLogic.Rates.getOutputSlotRate(this, index, basis); }
    public Map<CoreModelRecipe.Stack, Double> calculateOutputRates() { return CoreModelNodeLogic.Rates.calculateOutputRates(this); }
    public Map<CoreModelRecipe.Stack, Double> calculateEffectiveInputRates() { return calculateEffectiveInputRates(Notify.POST); }
    public Map<CoreModelRecipe.Stack, Double> calculateEffectiveInputRates(Notify notify) { return CoreModelNodeLogic.Rates.calculateEffectiveInputRates(this, notify); }
    public Map<CoreModelRecipe.Stack, Double> calculateEffectiveOutputRates() { return calculateEffectiveOutputRates(Notify.POST); }
    public Map<CoreModelRecipe.Stack, Double> calculateEffectiveOutputRates(Notify notify) { return CoreModelNodeLogic.Rates.calculateEffectiveOutputRates(this, notify); }
    public double calculateSingleMachineOutputRate(CoreModelRecipe.Stack out) { return CoreModelNodeLogic.Rates.calculateSingleMachineOutputRate(this, out); }
    public double calculateSingleMachineInputRate(CoreModelRecipe.Stack in) { return CoreModelNodeLogic.Rates.calculateSingleMachineInputRate(this, in); }
    public boolean isCompoundNode() { return CoreModelNodeLogic.Compound.isCompoundNode(properties); }
    public boolean isCompoundMaster() { return CoreModelNodeLogic.Compound.isCompoundMaster(properties); }
    public String getCompoundGroupId() { return CoreModelNodeLogic.Compound.getCompoundGroupId(properties); }
    public int getCompoundLayerIndex() { return CoreModelNodeLogic.Compound.getCompoundLayerIndex(properties); }
    public int getCompoundTotalLayers() { return CoreModelNodeLogic.Compound.getCompoundTotalLayers(properties); }
    public String getCompoundMasterNodeId() { return CoreModelNodeLogic.Compound.getCompoundMasterNodeId(properties); }
    public void setCompoundMetadata(String groupId, int layerIndex, int totalLayers, String masterId) { CoreModelNodeLogic.Compound.setCompoundMetadata(properties, groupId, layerIndex, totalLayers, masterId); }
    public CompoundTag serializeNBT() { return CoreStorageNodes.serialize(this); }
    public CompoundTag serializeNBT(Set<CoreModelGraph> visitedGraphs, int depth) { return CoreStorageNodes.serialize(this, visitedGraphs, depth); }
    public static CoreModelNode deserializeNBT(CompoundTag tag) { return CoreStorageNodes.deserialize(tag); }
}
