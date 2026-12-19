package com.gtceu.calcboard;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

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
        this.properties.setChangeListener(() -> {
            markPortsDirty();
            markOverclockDirty();
        });
        setRole(new CoreModelRoles.Machine(baseDurationTicks, baseEUt, recipeTier));
    }

    public static CoreModelNode create(ResourceLocation machineId, String name, double baseDurationTicks, double baseEUt, CoreModelTypes.Voltage recipeTier) {
        CoreModelNode node = new CoreModelNode(UUID.randomUUID().toString(), name, baseDurationTicks, baseEUt, recipeTier);
        if (machineId != null) {
            node.setMachineIcon(machineId);
            node.setRecipeCategoryId(machineId);
            node.getAvailableWorkstations().add(machineId);
        }
        try {
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new com.gtceu.calcboard.CoreModelEvents.Node.Created(node));
        } catch (Throwable ignored) {}
        return node;
    }

    public static CoreModelNode create(String name, double baseDurationTicks, double baseEUt, CoreModelTypes.Voltage recipeTier) {
        ResourceLocation loc = CoreModelNodeLogic.Workstations.resolveLocationFromName(name);
        return create(loc, name, baseDurationTicks, baseEUt, recipeTier);
    }

    public static CoreModelNode createReroute(double posX, double posY) {
        CoreModelNode node = new CoreModelNode(UUID.randomUUID().toString(), "Reroute", 0.0, 0.0, CoreModelTypes.Voltage.ULV);
        node.setRole(new CoreModelRoles.Junction());
        node.setPos(posX, posY);
        node.setCardWidth(32);
        node.setCardHeight(32);
        return node;
    }

    public CoreModelNode(CoreModelNode other) {
        this(other, UUID.randomUUID().toString());
    }

    public CoreModelNode(CoreModelNode other, String newId) {
        this(other, newId, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
    }

    public CoreModelNode(CoreModelNode other, String newId, Set<CoreModelGraph> visitedGraphs, int depth) {
        Objects.requireNonNull(other, "other node cannot be null");
        this.id = newId != null ? newId : UUID.randomUUID().toString();
        copyFieldsFrom(other, visitedGraphs, depth);
    }

    protected void copyFieldsFrom(CoreModelNode other, Set<CoreModelGraph> visitedGraphs, int depth) {
        this.posX = other.posX;
        this.posY = other.posY;
        this.isFlipped = other.isFlipped;
        this.isBaseNode = other.isBaseNode;
        this.baseSpec = other.baseSpec;

        if (other.role != null) {
            setRole(other.role.copy(visitedGraphs, depth));
        }
        this.name = other.name;
        this.hasCustomName = other.hasCustomName;
        this.cardWidth = other.cardWidth;
        this.cardHeight = other.cardHeight;

        this.inputs.clear();
        for (CoreModelRecipe.Stack stack : other.inputs) {
            if (stack != null) {
                this.inputs.add(stack.copy());
            }
        }
        this.outputs.clear();
        for (CoreModelRecipe.Stack stack : other.outputs) {
            if (stack != null) {
                this.outputs.add(stack.copy());
            }
        }

        this.portVisibility.copyFrom(other.portVisibility);
        this.properties.copyFrom(other.properties);
        this.properties.setChangeListener(() -> {
            markPortsDirty();
            markOverclockDirty();
        });

        markPortsDirty();
        markOverclockDirty();
        syncProjectedPorts();
    }

    public CoreModelNode copy() {
        return copy(UUID.randomUUID().toString());
    }

    public CoreModelNode copy(String newId) {
        return copy(newId, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
    }

    public CoreModelNode copy(Set<CoreModelGraph> visitedGraphs, int depth) {
        return copy(UUID.randomUUID().toString(), visitedGraphs, depth);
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
        boolean wasFixed = this.role != null && this.role.isFixedSize();
        if (this.role != null) {
            this.role.detach();
        }
        this.role = newRole;
        if (newRole.isFixedSize()) {
            this.cardWidth = newRole.getDefaultCardWidth();
            this.cardHeight = newRole.getDefaultCardHeight();
        } else if (wasFixed) {
            this.cardWidth = newRole.getDefaultCardWidth();
            this.cardHeight = newRole.getDefaultCardHeight();
        }
        this.role.attach(this);
        markOverclockDirty();
    }

    @SuppressWarnings("unchecked")
    public <T extends CoreModelRoles.Role> Optional<T> getRole(Class<T> roleClass) {
        if (roleClass != null && roleClass.isInstance(this.role)) {
            return Optional.of((T) this.role);
        }
        return Optional.empty();
    }

    public boolean isMachine() {
        return role != null && role.getRoleType() == CoreModelRoles.Type.MACHINE;
    }

    public boolean isModule() {
        return role != null && role.getRoleType() == CoreModelRoles.Type.MODULE;
    }

    public boolean isJunction() {
        return role != null && role.getRoleType() == CoreModelRoles.Type.JUNCTION;
    }

    public boolean isBoundaryPin() {
        return role != null && role.getRoleType() == CoreModelRoles.Type.BOUNDARY_PIN;
    }

    public CoreModelRoles.Machine asMachine() {
        if (role instanceof CoreModelRoles.Machine machineRole) return machineRole;
        throw new IllegalStateException("Node " + id + " is not a machine (role=" + (role != null ? role.getRoleType() : "null") + ")");
    }

    public CoreModelRoles.SubPage asModule() {
        if (role instanceof CoreModelRoles.SubPage moduleRole) return moduleRole;
        throw new IllegalStateException("Node " + id + " is not a module (role=" + (role != null ? role.getRoleType() : "null") + ")");
    }

    public CoreModelRoles.Junction asJunction() {
        if (role instanceof CoreModelRoles.Junction junctionRole) return junctionRole;
        throw new IllegalStateException("Node " + id + " is not a junction (role=" + (role != null ? role.getRoleType() : "null") + ")");
    }

    public CoreModelRoles.BoundaryPin asBoundaryPin() {
        if (role instanceof CoreModelRoles.BoundaryPin pinRole) return pinRole;
        throw new IllegalStateException("Node " + id + " is not a boundary pin (role=" + (role != null ? role.getRoleType() : "null") + ")");
    }

    public boolean isFlipped() { return isFlipped; }
    public void setFlipped(boolean flipped) { this.isFlipped = flipped; }
    public void toggleFlipped() { this.isFlipped = !this.isFlipped; }

    public String getId() { return id; }
    public void setId(String id) {
        this.id = id;
    }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getRawName() { return name != null ? name : ""; }
    public boolean hasCustomName() { return hasCustomName; }
    public void setHasCustomName(boolean hasCustomName) { this.hasCustomName = hasCustomName; }

    public String getMachineDisplayName() {
        if (isMachine() && asMachine().getMachineIcon() != null) {
            return CoreModelNodeLogic.Workstations.getWorkstationDisplayName(asMachine().getMachineIcon());
        }
        if (name != null && !name.isEmpty()) {
            return name;
        }
        return "Unknown Machine";
    }

    public ResourceLocation getMachineIcon() {
        return isMachine() ? asMachine().getMachineIcon() : null;
    }

    public void setMachineIcon(ResourceLocation machineIcon) {
        if (isMachine()) {
            asMachine().setMachineIcon(machineIcon);
            markPortsDirty();
        }
    }

    public double getBaseDurationTicks() {
        if (isMachine()) return asMachine().getBaseDurationTicks();
        if (isModule()) return asModule().getBaseDurationTicks();
        return 0.0;
    }

    public void setBaseDurationTicks(double baseDurationTicks) {
        if (isMachine()) {
            asMachine().setBaseDurationTicks(baseDurationTicks);
        } else if (isModule()) {
            asModule().setBaseDurationTicks(baseDurationTicks);
        }
        if (baseSpec != null) {
            this.baseSpec = new CoreModelRecipe.Spec(baseSpec.recipeId(), baseSpec.categoryId(), baseDurationTicks, baseSpec.baseEUt(), baseSpec.baseInputs(), baseSpec.baseOutputs());
        }
    }

    public double getBaseEUt() {
        if (isMachine()) return asMachine().getBaseEUt();
        if (isModule()) return asModule().getBaseEUt();
        return 0.0;
    }

    public void setBaseEUt(double baseEUt) {
        if (isMachine()) {
            asMachine().setBaseEUt(baseEUt);
        } else if (isModule()) {
            asModule().setBaseEUt(baseEUt);
        }
        if (baseSpec != null) {
            this.baseSpec = new CoreModelRecipe.Spec(baseSpec.recipeId(), baseSpec.categoryId(), baseSpec.baseDurationTicks(), baseEUt, baseSpec.baseInputs(), baseSpec.baseOutputs());
        }
    }

    public CoreModelTypes.Voltage getRecipeTier() {
        return isMachine() ? asMachine().getRecipeTier() : CoreModelTypes.Voltage.ULV;
    }

    public void setRecipeTier(CoreModelTypes.Voltage recipeTier) {
        if (isMachine()) {
            asMachine().setRecipeTier(recipeTier);
        }
    }

    public CoreModelTypes.Voltage getTargetTier() {
        if (isMachine()) return asMachine().getTargetTier();
        if (isModule()) return asModule().getTargetTier();
        return CoreModelTypes.Voltage.ULV;
    }

    public void setTargetTier(CoreModelTypes.Voltage targetTier) {
        if (isMachine()) {
            asMachine().setTargetTier(targetTier);
        } else if (isModule()) {
            asModule().setTargetTier(targetTier);
        }
    }

    public ResourceLocation getWorkstationForTier(CoreModelTypes.Voltage tier) {
        return CoreModelNodeLogic.Workstations.getWorkstationForTier(this, tier);
    }

    public ResourceLocation getWorkstationForTierFromList(CoreModelTypes.Voltage tier) {
        return CoreModelNodeLogic.Workstations.getWorkstationForTierFromList(this, tier);
    }

    public double getMachineCount() {
        if (isMachine()) return asMachine().getMachineCount();
        if (isModule()) return asModule().getScaleMultiplier();
        return 1.0;
    }

    public void setMachineCount(double machineCount) {
        if (isMachine()) {
            asMachine().setMachineCount(machineCount);
        } else if (isModule()) {
            asModule().setScaleMultiplier(machineCount);
        }
    }

    public int getParallel() {
        return isMachine() ? asMachine().getParallel() : 1;
    }

    public void setParallel(int parallel) {
        if (isMachine()) {
            asMachine().setParallel(parallel);
        }
    }

    public CoreModelTypes.Overclock getOverclockMode() {
        return isMachine() ? asMachine().getOverclockMode() : CoreModelTypes.Overclock.STANDARD;
    }

    public void setOverclockMode(CoreModelTypes.Overclock overclockMode) {
        if (isMachine()) {
            asMachine().setOverclockMode(overclockMode);
        }
    }

    public boolean isBaseNode() { return isBaseNode; }
    public void setBaseNode(boolean baseNode) { this.isBaseNode = baseNode; }

    public boolean isGenerator() {
        if (isMachine()) return asMachine().isGenerator();
        if (isModule()) return asModule().isGenerator();
        return false;
    }

    public void setGenerator(boolean generator) {
        if (isMachine()) {
            asMachine().setGenerator(generator);
        } else if (isModule()) {
            asModule().setGenerator(generator);
        }
    }

    public CoreModelProps.Store getProperties() { return properties; }

    public int getCircuitNumber() {
        return properties.get(com.gtceu.calcboard.CoreModelProps.CIRCUIT_NUMBER);
    }

    public void setCircuitNumber(int circuitNumber) {
        properties.set(com.gtceu.calcboard.CoreModelProps.CIRCUIT_NUMBER, circuitNumber);
    }

    public CoreModelTypes.Energy getEnergyType() {
        if (isMachine()) return asMachine().getEnergyType();
        if (isModule()) return asModule().getEnergyType();
        return CoreModelTypes.Energy.NONE;
    }

    public CoreModelTypes.Energy getEnergyTypeOverride() {
        return isMachine() ? asMachine().getEnergyTypeOverride() : null;
    }

    public void setEnergyType(CoreModelTypes.Energy energyType) {
        if (isMachine()) {
            asMachine().setEnergyType(energyType);
        } else if (isModule()) {
            asModule().setEnergyType(energyType);
        }
    }

    public double getPosX() { return posX; }
    public void setPosX(double posX) { this.posX = posX; }
    public double getPosY() { return posY; }
    public void setPosY(double posY) { this.posY = posY; }
    public void setPos(double posX, double posY) { this.posX = posX; this.posY = posY; }

    public int getCardWidth() {
        if (role != null && role.isFixedSize()) {
            return role.getDefaultCardWidth();
        }
        return Math.max(DEFAULT_CARD_WIDTH, Math.min(500, cardWidth));
    }

    public void setCardWidth(int cardWidth) {
        if (role != null && role.isFixedSize()) {
            this.cardWidth = role.getDefaultCardWidth();
            return;
        }
        this.cardWidth = Math.max(DEFAULT_CARD_WIDTH, Math.min(500, cardWidth));
    }

    /** The compact card's own height: a name strip, one 18px row per shown slot, and room for the machine and count. */
    public int getAutoCardHeight() {
        if (isReroute() || isBoundaryPin()) return 32;
        int rows = Math.max(getVisibleInputIndices().size(), getVisibleOutputIndices().size());
        return Math.max(64, 18 + rows * 18 + 6 + (getTotalHiddenCount() > 0 ? 12 : 0));
    }

    /** How tall the card is drawn: its own height, or taller if it was stretched. */
    public int getDisplayHeight() {
        return Math.max(getAutoCardHeight(), getCardHeight());
    }

    public int getCardHeight() {
        if (role != null && role.isFixedSize()) {
            return role.getDefaultCardHeight();
        }
        return Math.max(0, Math.min(600, cardHeight));
    }

    public void setCardHeight(int cardHeight) {
        if (role != null && role.isFixedSize()) {
            this.cardHeight = role.getDefaultCardHeight();
            return;
        }
        this.cardHeight = Math.max(0, Math.min(600, cardHeight));
    }

    public double getEfficiency() {
        if (isMachine()) {
            return asMachine().getEfficiency();
        }
        if (isModule()) {
            return asModule().getEfficiency();
        }
        return 1.0;
    }

    public void setEfficiency(double efficiency) {
        if (isMachine()) {
            asMachine().setEfficiency(efficiency);
        } else if (isModule()) {
            asModule().setEfficiency(efficiency);
        }
    }

    public boolean isReroute() {
        return isJunction();
    }

    public void setReroute(boolean reroute) {
        if (reroute) {
            if (!isJunction()) {
                setRole(new CoreModelRoles.Junction());
                setCardWidth(32);
                setCardHeight(32);
            }
        } else if (isJunction()) {
            setRole(new CoreModelRoles.Machine());
            setCardWidth(DEFAULT_CARD_WIDTH);
            setCardHeight(0);
        }
    }

    public CoreModelTypes.Supply getSupplyMode() {
        return isJunction() ? asJunction().getSupplyMode() : CoreModelTypes.Supply.NONE;
    }

    public void setSupplyMode(CoreModelTypes.Supply supplyMode) {
        if (isJunction()) {
            asJunction().setSupplyMode(supplyMode);
        }
    }

    public boolean isExternalSupply() {
        return isJunction() && asJunction().isExternalSupply();
    }

    public boolean isInfiniteSupply() {
        return isJunction() && asJunction().isInfiniteSupply();
    }

    public boolean isVoidSink() {
        return isJunction() && asJunction().isVoidSink();
    }

    public boolean isFixedDrain() {
        return isJunction() && asJunction().isFixedDrain();
    }

    public double getExternalSupplyRate() {
        return isJunction() ? asJunction().getExternalSupplyRate() : 0.0;
    }

    public void setExternalSupplyRate(double rate) {
        if (isJunction()) {
            asJunction().setExternalSupplyRate(rate);
        }
    }

    public double getExternalDrainRate() {
        return isJunction() ? asJunction().getExternalDrainRate() : 0.0;
    }

    public void setExternalDrainRate(double rate) {
        if (isJunction()) {
            asJunction().setExternalDrainRate(rate);
        }
    }

    public boolean isLinkedJunction() {
        return isJunction() && asJunction().isLinkedJunction();
    }

    public double getAllocatedInputRate() {
        return isJunction() ? asJunction().getAllocatedInputRate() : 0.0;
    }

    public void setAllocatedInputRate(double rate) {
        if (isJunction()) {
            asJunction().setAllocatedInputRate(rate);
        }
    }

    public double getAllocatedExportRate() {
        return isJunction() ? asJunction().getAllocatedExportRate() : 0.0;
    }

    public void setAllocatedExportRate(double rate) {
        if (isJunction()) {
            asJunction().setAllocatedExportRate(rate);
        }
    }

    public String getLinkedSourcePageId() {
        return isJunction() ? asJunction().getLinkedSourcePageId() : "";
    }

    public void setLinkedSourcePageId(String pageId) {
        if (isJunction()) {
            asJunction().setLinkedSourcePageId(pageId);
        }
    }

    public String getLinkedSourceNodeId() {
        return isJunction() ? asJunction().getLinkedSourceNodeId() : "";
    }

    public void setLinkedSourceNodeId(String nodeId) {
        if (isJunction()) {
            asJunction().setLinkedSourceNodeId(nodeId);
        }
    }

    public void setLinkedSource(String pageId, String nodeId) {
        if (isJunction()) {
            asJunction().setLinkedSource(pageId, nodeId);
        }
    }

    public List<CoreModelPorts.CrossPageTarget> getExportTargets() {
        return isJunction() ? asJunction().getExportTargets() : Collections.emptyList();
    }

    public void addExportTarget(CoreModelPorts.CrossPageTarget target) {
        if (isJunction()) {
            asJunction().addExportTarget(target);
        }
    }

    public void removeExportTarget(String targetPageId) {
        if (isJunction()) {
            asJunction().removeExportTarget(targetPageId);
        }
    }

    public int getCustomParallel() {
        return isMachine() ? asMachine().getCustomParallel() : 0;
    }

    public void setCustomParallel(int customParallel) {
        if (isMachine()) {
            asMachine().setCustomParallel(customParallel);
        }
    }

    public void bindRerouteIngredient(CoreModelRecipe.Stack stack) {
        if (isJunction()) {
            asJunction().bindIngredient(stack);
        } else {
            CoreModelNodeLogic.Junction.bindRerouteIngredient(this, stack);
        }
    }

    public void unbindRerouteIngredient() {
        if (isJunction()) {
            asJunction().unbindIngredient();
        } else {
            CoreModelNodeLogic.Junction.unbindRerouteIngredient(this);
        }
    }

    public CoreModelRecipe.Stack getRerouteIngredient() {
        if (isJunction()) {
            CoreModelRecipe.Stack bound = asJunction().getBoundIngredient();
            if (bound != null) return bound;
        }
        return !outputs.isEmpty() ? outputs.get(0) : null;
    }

    public double getTargetBatchAmount() { return properties.get(CoreModelProps.TARGET_BATCH_AMOUNT); }
    public void setTargetBatchAmount(double amount) { properties.set(CoreModelProps.TARGET_BATCH_AMOUNT, Math.max(0.0, amount)); }
    public boolean hasTargetBatch() { return getTargetBatchAmount() > 0.0001; }

    public boolean isJunctionBuffer() {
        return isJunction() ? asJunction().isBuffer() : properties.get(CoreModelProps.JUNCTION_IS_BUFFER);
    }

    public void setJunctionBuffer(boolean isBuffer) {
        if (isJunction()) {
            asJunction().setBuffer(isBuffer);
        } else {
            properties.set(CoreModelProps.JUNCTION_IS_BUFFER, isBuffer);
        }
    }

    public double getJunctionBufferSize() {
        return isJunction() ? asJunction().getBufferSize() : properties.get(CoreModelProps.JUNCTION_BUFFER_SIZE);
    }

    public void setJunctionBufferSize(double size) {
        if (isJunction()) {
            asJunction().setBufferSize(size);
        } else {
            properties.set(CoreModelProps.JUNCTION_BUFFER_SIZE, Math.max(0.0, size));
        }
    }

    public double getJunctionChargeDuration(CoreModelGraph graph) {
        return isJunction() ? asJunction().getChargeDuration(graph) : CoreModelNodeLogic.Junction.getJunctionChargeDuration(this, graph);
    }

    public com.gtceu.calcboard.CoreModelTypes.SplitMode getJunctionSplitMode() {
        return isJunction() ? asJunction().getSplitMode() : properties.get(CoreModelProps.JUNCTION_SPLIT_MODE);
    }

    public void setJunctionSplitMode(com.gtceu.calcboard.CoreModelTypes.SplitMode mode) {
        com.gtceu.calcboard.CoreModelTypes.SplitMode target = mode != null ? mode : com.gtceu.calcboard.CoreModelTypes.SplitMode.PROPORTIONAL;
        if (isJunction()) {
            asJunction().setSplitMode(target);
        } else {
            properties.set(CoreModelProps.JUNCTION_SPLIT_MODE, target);
        }
    }

    public double getTargetBatchTimeSec() {
        return properties.get(CoreModelProps.TARGET_BATCH_TIME_SEC);
    }

    public void setTargetBatchTimeSec(double seconds) {
        properties.set(CoreModelProps.TARGET_BATCH_TIME_SEC, Math.max(0.0, seconds));
    }

    public void setOutputPort(boolean isOutput) {
        properties.set(CoreModelProps.IS_OUTPUT_PORT, isOutput);
    }

    public void setModule(boolean module) {
        if (module) {
            if (!isModule()) {
                double baseDur = isMachine() ? asMachine().getBaseDurationTicks() : 20.0;
                double baseEu = isMachine() ? asMachine().getBaseEUt() : 0.0;
                CoreModelTypes.Voltage tier = isMachine() ? asMachine().getTargetTier() : CoreModelTypes.Voltage.LV;
                boolean gen = isMachine() && asMachine().isGenerator();
                CoreModelRoles.SubPage moduleRole = new CoreModelRoles.SubPage();
                moduleRole.setBaseDurationTicks(baseDur);
                moduleRole.setBaseEUt(baseEu);
                moduleRole.setTargetTier(tier);
                moduleRole.setGenerator(gen);
                setRole(moduleRole);
            }
        } else if (isModule()) {
            double baseDur = asModule().getBaseDurationTicks();
            double baseEu = asModule().getBaseEUt();
            CoreModelTypes.Voltage tier = asModule().getTargetTier();
            boolean gen = asModule().isGenerator();
            CoreModelRoles.Machine machineRole = new CoreModelRoles.Machine(baseDur, baseEu, tier);
            machineRole.setGenerator(gen);
            setRole(machineRole);
        }
    }

    public CoreModelGraph getSubGraph() {
        return isModule() ? asModule().getSubGraph() : null;
    }

    public void setSubGraph(CoreModelGraph subGraph) {
        if (isModule()) {
            asModule().setSubGraph(subGraph);
        }
    }

    public int getContainedMachineCount() {
        return isModule() ? asModule().getContainedMachineCount() : 0;
    }

    public void setContainedMachineCount(int count) {
        if (isModule()) {
            asModule().setContainedMachineCount(count);
        }
    }

    public String getSubPageId() {
        return isModule() ? asModule().getSubPageId() : "";
    }

    public void setSubPageId(String subPageId) {
        if (isModule()) {
            asModule().setSubPageId(subPageId);
        }
    }

    public List<String> getInputPinNodeIds() {
        return isModule() ? asModule().getInputPinNodeIds() : Collections.emptyList();
    }

    public List<String> getOutputPinNodeIds() {
        return isModule() ? asModule().getOutputPinNodeIds() : Collections.emptyList();
    }

    public com.gtceu.calcboard.CoreStoragePages.Page getDedicatedSubPage() {
        String pageId = getSubPageId();
        if (pageId.isEmpty()) return null;
        return com.gtceu.calcboard.CoreStorage.getInstance().getPage(pageId).orElse(null);
    }

    public List<List<PortOrigin>> getModuleInputOrigins() {
        return getPortOriginManager().getInputOrigins();
    }

    public List<List<PortOrigin>> getModuleOutputOrigins() {
        return getPortOriginManager().getOutputOrigins();
    }

    public CoreModelNodeLogic.PortOrigins getPortOriginManager() {
        return isModule() ? asModule().getPortOriginManager() : new CoreModelNodeLogic.PortOrigins();
    }

    public List<CoreModelRecipe.Stack> getInputs() { return inputs; }
    public List<CoreModelRecipe.Stack> getOutputs() { return outputs; }

    public void addInput(CoreModelRecipe.Stack stack) {
        if (stack == null) return;
        if (hasAuxiliaryInputPorts()) {
            List<CoreModelRecipe.Stack> coreInputs = extractCoreInputs();
            coreInputs.add(stack);
            List<CoreModelRecipe.Stack> coreOutputs = extractCoreOutputs();
            String recipeId = baseSpec != null ? baseSpec.recipeId() : id;
            ResourceLocation catId = baseSpec != null ? baseSpec.categoryId() : getRecipeCategoryId();
            this.baseSpec = new CoreModelRecipe.Spec(
                    recipeId,
                    catId,
                    getBaseDurationTicks(),
                    getBaseEUt(),
                    coreInputs,
                    coreOutputs
            );
            syncProjectedPorts();
        } else {
            inputs.add(stack);
            if (baseSpec != null) {
                List<CoreModelRecipe.Stack> newInputs = new ArrayList<>(baseSpec.baseInputs());
                newInputs.add(stack);
                this.baseSpec = new CoreModelRecipe.Spec(
                        baseSpec.recipeId(),
                        baseSpec.categoryId(),
                        baseSpec.baseDurationTicks(),
                        baseSpec.baseEUt(),
                        newInputs,
                        baseSpec.baseOutputs()
                );
            }
            markPortsDirty();
        }
    }

    public void addOutput(CoreModelRecipe.Stack stack) {
        if (stack == null) return;
        if (hasAuxiliaryOutputPorts()) {
            List<CoreModelRecipe.Stack> coreInputs = extractCoreInputs();
            List<CoreModelRecipe.Stack> coreOutputs = extractCoreOutputs();
            coreOutputs.add(stack);
            String recipeId = baseSpec != null ? baseSpec.recipeId() : id;
            ResourceLocation catId = baseSpec != null ? baseSpec.categoryId() : getRecipeCategoryId();
            this.baseSpec = new CoreModelRecipe.Spec(
                    recipeId,
                    catId,
                    getBaseDurationTicks(),
                    getBaseEUt(),
                    coreInputs,
                    coreOutputs
            );
            syncProjectedPorts();
        } else {
            outputs.add(stack);
            if (baseSpec != null) {
                List<CoreModelRecipe.Stack> newOutputs = new ArrayList<>(baseSpec.baseOutputs());
                newOutputs.add(stack);
                this.baseSpec = new CoreModelRecipe.Spec(
                        baseSpec.recipeId(),
                        baseSpec.categoryId(),
                        baseSpec.baseDurationTicks(),
                        baseSpec.baseEUt(),
                        baseSpec.baseInputs(),
                        newOutputs
                );
            }
            markPortsDirty();
        }
    }

    public void clearInputs() {
        inputs.clear();
        if (baseSpec != null) {
            this.baseSpec = new CoreModelRecipe.Spec(
                    baseSpec.recipeId(),
                    baseSpec.categoryId(),
                    baseSpec.baseDurationTicks(),
                    baseSpec.baseEUt(),
                    Collections.emptyList(),
                    baseSpec.baseOutputs()
            );
        }
        markPortsDirty();
    }

    public void clearOutputs() {
        outputs.clear();
        if (baseSpec != null) {
            this.baseSpec = new CoreModelRecipe.Spec(
                    baseSpec.recipeId(),
                    baseSpec.categoryId(),
                    baseSpec.baseDurationTicks(),
                    baseSpec.baseEUt(),
                    baseSpec.baseInputs(),
                    Collections.emptyList()
            );
        }
        markPortsDirty();
    }

    public boolean hasAuxiliaryInputPorts() {
        ensurePortsProjected();
        for (CoreModelPorts.Projected p : projectedInputs) {
            if (p.isAuxiliary()) return true;
        }
        return false;
    }

    public boolean hasAuxiliaryOutputPorts() {
        ensurePortsProjected();
        for (CoreModelPorts.Projected p : projectedOutputs) {
            if (p.isAuxiliary()) return true;
        }
        return false;
    }

    public CoreModelRecipe.Spec getBaseSpec() {
        if (baseSpec == null) {
            baseSpec = new CoreModelRecipe.Spec(
                    id,
                    getRecipeCategoryId(),
                    getBaseDurationTicks(),
                    getBaseEUt(),
                    extractCoreInputs(),
                    extractCoreOutputs()
            );
        }
        return baseSpec;
    }

    private List<CoreModelRecipe.Stack> extractCoreInputs() {
        if (baseSpec != null && baseSpec.baseInputs() != null) {
            List<CoreModelRecipe.Stack> list = new ArrayList<>(baseSpec.baseInputs().size());
            for (CoreModelRecipe.Stack in : baseSpec.baseInputs()) {
                list.add(in.copy());
            }
            return list;
        }
        if (projectedInputs != null && !projectedInputs.isEmpty()) {
            List<CoreModelRecipe.Stack> list = new ArrayList<>();
            for (CoreModelPorts.Projected p : projectedInputs) {
                if (p.isCore()) {
                    list.add(p.stack().copy());
                }
            }
            return list;
        }
        List<CoreModelRecipe.Stack> list = new ArrayList<>(inputs.size());
        for (CoreModelRecipe.Stack in : inputs) {
            list.add(in.copy());
        }
        return list;
    }

    private List<CoreModelRecipe.Stack> extractCoreOutputs() {
        if (baseSpec != null && baseSpec.baseOutputs() != null) {
            List<CoreModelRecipe.Stack> list = new ArrayList<>(baseSpec.baseOutputs().size());
            for (CoreModelRecipe.Stack out : baseSpec.baseOutputs()) {
                list.add(out.copy());
            }
            return list;
        }
        if (projectedOutputs != null && !projectedOutputs.isEmpty()) {
            List<CoreModelRecipe.Stack> list = new ArrayList<>();
            for (CoreModelPorts.Projected p : projectedOutputs) {
                if (p.isCore()) {
                    list.add(p.stack().copy());
                }
            }
            return list;
        }
        List<CoreModelRecipe.Stack> list = new ArrayList<>(outputs.size());
        for (CoreModelRecipe.Stack out : outputs) {
            list.add(out.copy());
        }
        return list;
    }

    public void setBaseSpec(CoreModelRecipe.Spec baseSpec) {
        if (baseSpec == null) {
            setBaseSpecOnly(null);
            return;
        }
        setBaseSpecOnly(baseSpec);
        this.inputs.clear();
        for (CoreModelRecipe.Stack in : baseSpec.baseInputs()) {
            this.inputs.add(in.copy());
        }
        this.outputs.clear();
        for (CoreModelRecipe.Stack out : baseSpec.baseOutputs()) {
            this.outputs.add(out.copy());
        }
        syncProjectedPorts();
    }

    public void setBaseSpecOnly(CoreModelRecipe.Spec baseSpec) {
        this.baseSpec = baseSpec;
        markPortsDirty();
    }

    public void restoreBaseRecipe() {
        CoreModelRecipe.Spec spec = getBaseSpec();
        if (spec != null) {
            this.inputs.clear();
            for (CoreModelRecipe.Stack in : spec.baseInputs()) {
                this.inputs.add(in.copy());
            }
            this.outputs.clear();
            for (CoreModelRecipe.Stack out : spec.baseOutputs()) {
                this.outputs.add(out.copy());
            }
            markPortsDirty();
        }
    }

    public boolean isManualOverride() {
        return properties.get(CoreModelProps.IS_MANUAL_OVERRIDE);
    }

    public void setManualOverride(boolean manual) {
        properties.set(CoreModelProps.IS_MANUAL_OVERRIDE, manual);
    }

    public boolean hasOriginalRecipeSpec() {
        CompoundTag orig = properties.get(CoreModelProps.ORIGINAL_RECIPE_SPEC);
        return orig != null && !orig.isEmpty();
    }

    public void captureOriginalRecipeSpec() {
        if (hasOriginalRecipeSpec()) return;
        CoreModelRecipe.Spec spec = getBaseSpec();
        if (spec != null) {
            CompoundTag tag = spec.serializeNBT();
            tag.putBoolean("isGenerator", isGenerator());
            tag.putString("energyType", getEnergyType().name());
            tag.putString("recipeTier", getRecipeTier().name());
            properties.set(CoreModelProps.ORIGINAL_RECIPE_SPEC, tag);
        }
    }

    /**
     * Overrides the base processing duration in ticks for this node.
     *
     * @param ticks the custom duration in ticks (must be >= 1.0)
     */
    public void overrideDurationTicks(double ticks) {
        captureOriginalRecipeSpec();
        setBaseDurationTicks(Math.max(1.0, ticks));
        setManualOverride(true);
        markOverclockDirty();
    }

    /**
     * Overrides the base power consumption or generation in EU/t for this node.
     *
     * @param eut the base power in EU/t
     * @param isGen true if the machine generates power, false if it consumes
     */
    public void overrideBaseEUt(double eut, boolean isGen) {
        captureOriginalRecipeSpec();
        double absEUt = Math.abs(eut);
        setBaseEUt(absEUt);
        setGenerator(isGen);
        if (absEUt > 0.0) {
            CoreModelTypes.Voltage minTier = CoreModelTypes.Voltage.getTierForVoltage((long) absEUt);
            setRecipeTier(minTier);
            if (getTargetTier() == null || getTargetTier().getVoltage() < minTier.getVoltage()) {
                setTargetTier(minTier);
            }
            if (getEnergyType() == CoreModelTypes.Energy.NONE) {
                setEnergyType(CoreModelTypes.Energy.ELECTRIC_EU);
            }
        } else {
            setEnergyType(CoreModelTypes.Energy.NONE);
        }
        setManualOverride(true);
        markOverclockDirty();
    }

    /**
     * Overrides the ingredient amount for a specific input port on this node.
     *
     * @param portIndex the input port index
     * @param amount the custom ingredient amount (clamped to >= 0.0001)
     */
    public void overrideInputAmount(int portIndex, double amount) {
        if (portIndex < 0) return;
        ensurePortsProjected();
        int targetIndex = portIndex;
        if (projectedInputs != null && portIndex < projectedInputs.size()) {
            CoreModelPorts.Projected port = projectedInputs.get(portIndex);
            if (port.isAuxiliary()) {
                return;
            }
            if (port.coreIndex() >= 0) {
                targetIndex = port.coreIndex();
            }
        }
        captureOriginalRecipeSpec();
        double validAmount = Math.max(0.0001, amount);
        CoreModelRecipe.Spec spec = getBaseSpec();
        List<CoreModelRecipe.Stack> coreIns = new ArrayList<>(extractCoreInputs());
        if (targetIndex >= coreIns.size()) return;
        coreIns.set(targetIndex, coreIns.get(targetIndex).withAmount(validAmount));
        List<CoreModelRecipe.Stack> coreOuts = new ArrayList<>(extractCoreOutputs());
        this.baseSpec = new CoreModelRecipe.Spec(
                spec.recipeId(),
                spec.categoryId(),
                spec.baseDurationTicks(),
                spec.baseEUt(),
                coreIns,
                coreOuts
        );
        setManualOverride(true);
        syncProjectedPorts();
    }

    /**
     * Overrides the ingredient amount for a specific output port on this node.
     *
     * @param portIndex the output port index
     * @param amount the custom ingredient amount (clamped to >= 0.0001)
     */
    public void overrideOutputAmount(int portIndex, double amount) {
        if (portIndex < 0) return;
        ensurePortsProjected();
        int targetIndex = portIndex;
        if (projectedOutputs != null && portIndex < projectedOutputs.size()) {
            CoreModelPorts.Projected port = projectedOutputs.get(portIndex);
            if (port.isAuxiliary()) {
                return;
            }
            if (port.coreIndex() >= 0) {
                targetIndex = port.coreIndex();
            }
        }
        captureOriginalRecipeSpec();
        double validAmount = Math.max(0.0001, amount);
        CoreModelRecipe.Spec spec = getBaseSpec();
        List<CoreModelRecipe.Stack> coreOuts = new ArrayList<>(extractCoreOutputs());
        if (targetIndex >= coreOuts.size()) return;
        coreOuts.set(targetIndex, coreOuts.get(targetIndex).withAmount(validAmount));
        List<CoreModelRecipe.Stack> coreIns = new ArrayList<>(extractCoreInputs());
        this.baseSpec = new CoreModelRecipe.Spec(
                spec.recipeId(),
                spec.categoryId(),
                spec.baseDurationTicks(),
                spec.baseEUt(),
                coreIns,
                coreOuts
        );
        setManualOverride(true);
        syncProjectedPorts();
    }

    /**
     * Restores this node's recipe specification to its original values before manual overrides.
     *
     * @return true if successfully restored, false otherwise
     */
    public boolean resetToOriginalRecipe() {
        if (!hasOriginalRecipeSpec()) return false;
        CompoundTag origTag = properties.get(CoreModelProps.ORIGINAL_RECIPE_SPEC);
        CoreModelRecipe.Spec originalSpec = CoreModelRecipe.Spec.deserializeNBT(origTag);
        if (originalSpec == null) return false;
        setBaseDurationTicks(originalSpec.baseDurationTicks());
        setBaseEUt(originalSpec.baseEUt());
        if (origTag.contains("isGenerator")) {
            setGenerator(origTag.getBoolean("isGenerator"));
        }
        if (origTag.contains("energyType")) {
            try {
                setEnergyType(CoreModelTypes.Energy.valueOf(origTag.getString("energyType")));
            } catch (Throwable ignored) {}
        }
        if (origTag.contains("recipeTier")) {
            try {
                setRecipeTier(CoreModelTypes.Voltage.valueOf(origTag.getString("recipeTier")));
            } catch (Throwable ignored) {}
        } else if (originalSpec.baseEUt() > 0.0) {
            setRecipeTier(CoreModelTypes.Voltage.getTierForVoltage((long) originalSpec.baseEUt()));
        }
        setBaseSpec(originalSpec);
        properties.set(CoreModelProps.IS_MANUAL_OVERRIDE, false);
        properties.set(CoreModelProps.ORIGINAL_RECIPE_SPEC, new CompoundTag());
        markPortsDirty();
        markOverclockDirty();
        return true;
    }

    public void markPortsDirty() {
        this.portsDirty = true;
        markOverclockDirty();
    }

    public void ensurePortsProjected() {
        if (!portsDirty && projectedInputs != null) {
            return;
        }
        CoreModelRecipe.Spec spec = getBaseSpec();
        CoreMods.PortProjection provider = CoreMods.findExtension(this, CoreMods.PortProjection.class).orElse(null);
        if (provider == null) {
            provider = CoreMods.getAdapterForNode(this);
        }
        List<CoreModelPorts.Projected> in = provider != null ? provider.projectInputPorts(this, spec) : null;
        this.projectedInputs = in != null ? in : defaultProjectInputPorts(spec);
        List<CoreModelPorts.Projected> out = provider != null ? provider.projectOutputPorts(this, spec) : null;
        this.projectedOutputs = out != null ? out : defaultProjectOutputPorts(spec);
        this.portsDirty = false;
    }

    private List<CoreModelPorts.Projected> defaultProjectInputPorts(CoreModelRecipe.Spec spec) {
        List<CoreModelRecipe.Stack> source = (spec != null && spec.baseInputs() != null && !spec.baseInputs().isEmpty())
                ? spec.baseInputs()
                : this.inputs;
        if (source == null || source.isEmpty()) return Collections.emptyList();
        List<CoreModelPorts.Projected> list = new ArrayList<>(source.size());
        for (int i = 0; i < source.size(); i++) {
            list.add(CoreModelPorts.Projected.ofCore(source.get(i), i));
        }
        return Collections.unmodifiableList(list);
    }

    private List<CoreModelPorts.Projected> defaultProjectOutputPorts(CoreModelRecipe.Spec spec) {
        List<CoreModelRecipe.Stack> source = (spec != null && spec.baseOutputs() != null && !spec.baseOutputs().isEmpty())
                ? spec.baseOutputs()
                : this.outputs;
        if (source == null || source.isEmpty()) return Collections.emptyList();
        List<CoreModelPorts.Projected> list = new ArrayList<>(source.size());
        for (int i = 0; i < source.size(); i++) {
            list.add(CoreModelPorts.Projected.ofCore(source.get(i), i));
        }
        return Collections.unmodifiableList(list);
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
        List<CoreModelPorts.Projected> list = getProjectedInputs();
        if (index >= 0 && index < list.size()) {
            return list.get(index);
        }
        return null;
    }

    public CoreModelPorts.Projected getProjectedOutput(int index) {
        List<CoreModelPorts.Projected> list = getProjectedOutputs();
        if (index >= 0 && index < list.size()) {
            return list.get(index);
        }
        return null;
    }

    public boolean isAuxiliaryInputPort(int index) {
        CoreModelPorts.Projected p = getProjectedInput(index);
        return p != null && p.isAuxiliary();
    }

    public boolean isAuxiliaryOutputPort(int index) {
        CoreModelPorts.Projected p = getProjectedOutput(index);
        return p != null && p.isAuxiliary();
    }

    public void syncProjectedPorts() {
        markPortsDirty();
        ensurePortsProjected();
        this.inputs.clear();
        for (CoreModelPorts.Projected p : this.projectedInputs) {
            this.inputs.add(p.stack().copy());
        }
        this.outputs.clear();
        for (CoreModelPorts.Projected p : this.projectedOutputs) {
            this.outputs.add(p.stack().copy());
        }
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
    public int getVoidedOutputCount() { return portVisibility.getVoidedOutputCount(); }
    public Set<Integer> getHiddenInputIndices() { return portVisibility.getHiddenInputIndices(); }
    public Set<Integer> getHiddenOutputIndices() { return portVisibility.getHiddenOutputIndices(); }
    public int getHiddenInputCount() { return portVisibility.getHiddenInputCount(); }
    public int getHiddenOutputCount() { return portVisibility.getHiddenOutputCount(); }
    public int getTotalHiddenCount() { return portVisibility.getTotalHiddenCount(); }
    public List<Integer> getVisibleInputIndices() { return portVisibility.getVisibleInputIndices(inputs.size()); }
    public List<Integer> getVisibleOutputIndices() { return portVisibility.getVisibleOutputIndices(outputs.size()); }

    public List<ResourceLocation> getAvailableWorkstations() {
        return isMachine() ? asMachine().getAvailableWorkstations() : Collections.emptyList();
    }

    public void setAvailableWorkstations(List<ResourceLocation> availableWorkstations) {
        if (isMachine()) {
            asMachine().setAvailableWorkstations(availableWorkstations);
        }
    }

    public ResourceLocation getRecipeCategoryId() {
        return isMachine() ? asMachine().getRecipeCategoryId() : null;
    }

    public void setRecipeCategoryId(ResourceLocation recipeCategoryId) {
        if (isMachine()) {
            asMachine().setRecipeCategoryId(recipeCategoryId);
        }
        if (baseSpec != null) {
            this.baseSpec = new CoreModelRecipe.Spec(
                    baseSpec.recipeId(),
                    recipeCategoryId,
                    baseSpec.baseDurationTicks(),
                    baseSpec.baseEUt(),
                    baseSpec.baseInputs(),
                    baseSpec.baseOutputs()
            );
        }
    }

    public static boolean isMultiblockWorkstation(ResourceLocation ws) {
        return CoreModelNodeLogic.Workstations.isMultiblockWorkstation(ws);
    }

    public List<CoreCatalogAddon> getAddons() {
        return isMachine() ? asMachine().getAddons() : Collections.emptyList();
    }

    public void addAddon(CoreCatalogAddon addon) {
        if (isMachine()) {
            asMachine().addAddon(addon);
            markPortsDirty();
        }
    }

    public void removeSingleAddon(String addonId) {
        if (isMachine()) {
            asMachine().removeSingleAddon(addonId);
            markPortsDirty();
        }
    }

    public void removeAddon(String addonId) {
        if (isMachine()) {
            asMachine().removeAddon(addonId);
            markPortsDirty();
        }
    }

    public boolean removeOneAddon(String addonId) {
        if (isMachine() && asMachine().removeOneAddon(addonId)) {
            markPortsDirty();
            return true;
        }
        return false;
    }

    public void clearAddons() {
        if (isMachine()) {
            asMachine().clearAddons();
            markPortsDirty();
        }
    }

    public double getCombinedDurationMultiplier() {
        return isMachine() ? asMachine().getCombinedDurationMultiplier() : 1.0;
    }

    public double getCombinedEutMultiplier() {
        return isMachine() ? asMachine().getCombinedEutMultiplier() : 1.0;
    }

    public int getCombinedParallelMultiplier() {
        return isMachine() ? asMachine().getCombinedParallelMultiplier() : 1;
    }

    public boolean hasPowerConstantAddon() {
        return isMachine() && asMachine().hasPowerConstantAddon();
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
        return icon != null && com.gtceu.calcboard.CoreCatalogMultiblocks.isThreadingMultiblock(icon);
    }
    public boolean hasThreading() { return CoreMods.getAdapterForNode(this).hasThreading(this); }
    public void setThreadingActive(boolean active) { CoreMods.getAdapterForNode(this).setThreadingActive(this, active); }

    public int getRequiredReflectorTier() {
        return CoreModelNodeLogic.Reflector.getRequiredReflectorTier(properties);
    }

    public void setRequiredReflectorTier(int tier) {
        CoreModelNodeLogic.Reflector.setRequiredReflectorTier(properties, tier);
    }

    public int getInstalledReflectorTier() {
        return CoreModelNodeLogic.Reflector.getInstalledReflectorTier(getAddons());
    }

    public boolean hasValidReflector() {
        return CoreModelNodeLogic.Reflector.hasValidReflector(properties, getAddons());
    }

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
        if (role != null) role.markDirty();
    }

    public boolean isOperational(CoreModelGraph graph) {
        return role != null && role.isOperational(graph);
    }

    public List<Component> getOperationalWarnings(CoreModelGraph graph) {
        return CoreModelNodeLogic.Multiblock.getOperationalWarnings(this, graph);
    }

    public boolean isMultiblock() {
        return isMachine() && asMachine().isMultiblock();
    }

    public void setMultiblock(boolean multiblock) {
        if (isMachine()) {
            asMachine().setMultiblock(multiblock);
        }
    }

    public boolean hasMultiblockOption() { return CoreModelNodeLogic.Workstations.hasMultiblockOption(this); }
    public List<ResourceLocation> getMultiblockWorkstations() { return CoreModelNodeLogic.Workstations.getMultiblockWorkstations(this); }
    public ResourceLocation getMultiblockWorkstation() { return CoreModelNodeLogic.Workstations.getMultiblockWorkstation(this); }
    public ResourceLocation getSingleblockWorkstation() { return CoreModelNodeLogic.Workstations.getSingleblockWorkstation(this); }
    public boolean canUseCoils() { return CoreModelNodeLogic.Workstations.canUseCoils(this); }
    public boolean canUseMultiblockTraits() { return CoreModelNodeLogic.Workstations.canUseMultiblockTraits(this); }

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

    public void markOverclockDirty() {
        if (role != null) {
            role.markDirty();
            if (parentGraph != null && isCompoundNode()) {
                parentGraph.markCompoundGroupRolesDirty(getCompoundGroupId());
            }
        }
    }

    public CoreMods.Adapter getCachedModAdapter() {
        return isMachine() ? asMachine().getCachedModAdapter() : null;
    }

    public void setCachedModAdapter(CoreMods.Adapter adapter) {
        if (isMachine()) {
            asMachine().setCachedModAdapter(adapter);
        }
    }

    public void invalidateModAdapterCache() {
        if (isMachine()) {
            asMachine().invalidateModAdapterCache();
        }
    }

    public CoreModelTypes.Overclock.OverclockResult getOverclockResult() {
        if (isMachine()) {
            return asMachine().getOverclockResult();
        }
        if (isModule()) {
            return new CoreModelTypes.Overclock.OverclockResult(getBaseDurationTicks(), getBaseEUt(), 1.0, 0);
        }
        return new CoreModelTypes.Overclock.OverclockResult(20.0, 0.0, 1.0, 0);
    }

    public double getEffectiveDurationSeconds() {
        return role != null ? role.getEffectiveDurationSeconds() : 1.0;
    }

    public int getTotalParallel() {
        return isMachine() ? asMachine().getTotalParallel() : 1;
    }

    public double getSingleMachineEUt() {
        return role != null ? role.getSingleMachinePower() : 0.0;
    }

    public double getTotalEUt() {
        return role != null ? role.getTotalPower() : 0.0;
    }

    public double getEffectiveTotalEUt() {
        return getTotalEUt() * getEfficiency();
    }

    public double getNominalCyclesPerSecond() {
        return isMachine() ? asMachine().getNominalCyclesPerSecond() : (role != null ? role.getCyclesPerSecond() : 1.0);
    }

    public double getCyclesPerSecond() {
        return role != null ? role.getCyclesPerSecond() : 1.0;
    }

    public double getEffectiveCyclesPerSecond() {
        return getCyclesPerSecond() * getEfficiency();
    }

    public Map<CoreModelRecipe.Stack, Double> calculateInputRates() { return CoreModelNodeLogic.Rates.calculateInputRates(this); }
    public double getInputSlotRate(int index, boolean effective) { return CoreModelNodeLogic.Rates.getInputSlotRate(this, index, effective); }
    public double getEffectiveInputChance(int inputIndex) { return CoreModelNodeLogic.Rates.getEffectiveInputChance(this, inputIndex); }
    public double getEffectiveOutputChance(int outputIndex) { return CoreModelNodeLogic.Rates.getEffectiveOutputChance(this, outputIndex); }
    public double getOutputSlotRate(int index, boolean effective) { return CoreModelNodeLogic.Rates.getOutputSlotRate(this, index, effective); }
    public double getSingleOutputExpectedAmount(int index) { return CoreModelNodeLogic.Rates.getSingleOutputExpectedAmount(this, index); }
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
