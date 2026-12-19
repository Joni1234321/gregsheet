package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class ApiModelRoles {
    private ApiModelRoles() {}

    /**
     * Defines the specialized behavioral role composed into a {@link ApiModelNode}.
     * <p>
     * Implemented by machine, composite subpage module, junction buffer, and boundary I/O pin roles.
     */
    public interface Role {

        Type getRoleType();

        void attach(ApiModelNode owner);

        void detach();

        ApiModelNode getOwner();

        void markDirty();

        boolean isOperational(ApiModelGraph graph);

        double getSingleMachinePower();

        double getTotalPower();

        double getEffectiveDurationSeconds();

        double getCyclesPerSecond();

        int getDefaultCardWidth();

        int getDefaultCardHeight();

        boolean isFixedSize();

        void serializeRoleNBT(CompoundTag tag, Set<ApiModelGraph> visitedGraphs, int depth);

        default void serializeRoleNBT(CompoundTag tag) {
            serializeRoleNBT(tag, Collections.newSetFromMap(new IdentityHashMap<>()), 0);
        }

        void deserializeRoleNBT(CompoundTag tag);

        CalcSnapshot captureSnapshot(ApiModelGraph graph);

        default Role copy() {
            return copy(Collections.newSetFromMap(new IdentityHashMap<>()), 0);
        }

        Role copy(Set<ApiModelGraph> visitedGraphs, int depth);
    }

    /**
     * Operational role representing a boundary input or output pin inside a subpage module.
     * <p>
     * Binds internal subgraph ingredient flows to external module node port interfaces.
     */
    public static class BoundaryPin implements Role {

        private ApiModelNode owner;
        private ApiModelPorts.BoundaryPin.PinDirection direction = ApiModelPorts.BoundaryPin.PinDirection.INPUT;
        private String pinLabel = "";
        private int targetPortIndex = 0;
        private ApiModelRecipe.Stack boundIngredient = null;

        public BoundaryPin() {}

        public BoundaryPin(ApiModelPorts.BoundaryPin.PinDirection direction, String pinLabel, int targetPortIndex, ApiModelRecipe.Stack boundIngredient) {
            this.direction = direction != null ? direction : ApiModelPorts.BoundaryPin.PinDirection.INPUT;
            this.pinLabel = pinLabel != null ? pinLabel : "";
            this.targetPortIndex = targetPortIndex;
            this.boundIngredient = boundIngredient != null ? boundIngredient.copy() : null;
        }

        @Override
        public Type getRoleType() {
            return Type.BOUNDARY_PIN;
        }

        @Override
        public void attach(ApiModelNode owner) {
            this.owner = owner;
            if (owner != null && !pinLabel.isEmpty() && (owner.getName() == null || owner.getName().isEmpty())) {
                owner.setName(pinLabel);
            }
        }

        @Override
        public void detach() {
            this.owner = null;
        }

        @Override
        public ApiModelNode getOwner() {
            return owner;
        }

        @Override
        public void markDirty() {}

        @Override
        public boolean isOperational(ApiModelGraph graph) {
            return true;
        }

        @Override
        public double getSingleMachinePower() {
            return 0.0;
        }

        @Override
        public double getTotalPower() {
            return 0.0;
        }

        @Override
        public double getEffectiveDurationSeconds() {
            return 1.0;
        }

        @Override
        public double getCyclesPerSecond() {
            return 1.0;
        }

        @Override
        public int getDefaultCardWidth() {
            return 32;
        }

        @Override
        public int getDefaultCardHeight() {
            return 32;
        }

        @Override
        public boolean isFixedSize() {
            return true;
        }

        public ApiModelPorts.BoundaryPin.PinDirection getDirection() {
            return direction;
        }

        public void setDirection(ApiModelPorts.BoundaryPin.PinDirection direction) {
            this.direction = direction != null ? direction : ApiModelPorts.BoundaryPin.PinDirection.INPUT;
        }

        public String getPinLabel() {
            return pinLabel;
        }

        public void setPinLabel(String pinLabel) {
            this.pinLabel = pinLabel != null ? pinLabel : "";
            if (owner != null && !java.util.Objects.equals(owner.getName(), this.pinLabel)) {
                owner.setName(this.pinLabel);
            }
        }

        public int getTargetPortIndex() {
            return targetPortIndex;
        }

        public void setTargetPortIndex(int targetPortIndex) {
            this.targetPortIndex = Math.max(0, targetPortIndex);
        }

        public ApiModelRecipe.Stack getBoundIngredient() {
            return boundIngredient;
        }

        public void setBoundIngredient(ApiModelRecipe.Stack boundIngredient) {
            this.boundIngredient = boundIngredient != null ? boundIngredient.copy() : null;
        }

        @Override
        public void serializeRoleNBT(CompoundTag tag, Set<ApiModelGraph> visitedGraphs, int depth) {
            if (direction != null) {
                tag.putString("pinType", direction.name());
            }
            if (pinLabel != null && !pinLabel.isEmpty()) {
                tag.putString("pinLabel", pinLabel);
            }
            if (targetPortIndex > 0) {
                tag.putInt("targetPortIndex", targetPortIndex);
            }
            if (boundIngredient != null) {
                tag.put("boundIngredient", boundIngredient.serializeNBT());
            }
        }

        @Override
        public void deserializeRoleNBT(CompoundTag tag) {
            if (tag == null) return;
            if (tag.contains("pinType")) {
                try {
                    this.direction = ApiModelPorts.BoundaryPin.PinDirection.valueOf(tag.getString("pinType"));
                } catch (IllegalArgumentException ignored) {}
            }
            if (tag.contains("pinLabel")) {
                this.pinLabel = tag.getString("pinLabel");
            }
            if (tag.contains("targetPortIndex")) {
                this.targetPortIndex = tag.getInt("targetPortIndex");
            }
            if (tag.contains("boundIngredient")) {
                this.boundIngredient = ApiModelRecipe.Stack.deserializeNBT(tag.getCompound("boundIngredient"));
            }
        }

        @Override
        public CalcSnapshot captureSnapshot(ApiModelGraph graph) {
            if (owner == null) return CalcSnapshot.EMPTY;
            Map<Integer, Double> inRates = new HashMap<>();
            for (int i = 0; i < owner.getInputs().size(); i++) {
                inRates.put(i, owner.getInputSlotRate(i, true));
            }
            Map<Integer, Double> outRates = new HashMap<>();
            for (int i = 0; i < owner.getOutputs().size(); i++) {
                outRates.put(i, owner.getOutputSlotRate(i, true));
            }
            return new CalcSnapshot(
                owner.getId(),
                Type.BOUNDARY_PIN,
                1.0, 1.0, 0.0, 0.0, 0.0, 1.0, 1,
                ApiModelTypes.Energy.NONE, true, false, List.of(),
                inRates, outRates, Map.of(), Map.of()
            );
        }

        @Override
        public BoundaryPin copy(Set<ApiModelGraph> visitedGraphs, int depth) {
            BoundaryPin cp = new BoundaryPin(this.direction, this.pinLabel, this.targetPortIndex, this.boundIngredient != null ? this.boundIngredient.copy() : null);
            return cp;
        }
    }

    /**
     * Operational role representing a flow distribution, buffering, or void junction node.
     * <p>
     * Manages external supply/drain rates, flow split modes (proportional, equal, weighted), and void sink mechanics.
     */
    public static class Junction implements Role {

        private ApiModelNode owner;
        private ApiModelTypes.Supply supplyMode = ApiModelTypes.Supply.NONE;
        private double externalSupplyRate = 0.0;
        private double externalDrainRate = 0.0;
        private boolean isBuffer = false;
        private double bufferSize = 0.0;
        private ApiModelTypes.SplitMode splitMode = ApiModelTypes.SplitMode.PROPORTIONAL;
        private ApiModelRecipe.Stack boundIngredient = null;

        private final List<ApiModelPorts.CrossPageTarget> exportTargets = new ArrayList<>();
        private String linkedSourcePageId = "";
        private String linkedSourceNodeId = "";
        private double allocatedInputRate = 0.0;
        private double allocatedExportRate = 0.0;

        public Junction() {}

        public Junction(ApiModelTypes.Supply supplyMode, double externalSupplyRate, double externalDrainRate) {
            this.supplyMode = supplyMode != null ? supplyMode : ApiModelTypes.Supply.NONE;
            this.externalSupplyRate = Math.max(0.0, externalSupplyRate);
            this.externalDrainRate = Math.max(0.0, externalDrainRate);
        }

        @Override
        public Type getRoleType() {
            return Type.JUNCTION;
        }

        @Override
        public void attach(ApiModelNode owner) {
            this.owner = owner;
            if (owner != null) {
                if (this.isBuffer) {
                    owner.getProperties().set(com.gtceu.calcboard.ApiModelProps.JUNCTION_IS_BUFFER, this.isBuffer);
                    owner.getProperties().set(com.gtceu.calcboard.ApiModelProps.JUNCTION_BUFFER_SIZE, this.bufferSize);
                }
                if (this.splitMode != null && this.splitMode != ApiModelTypes.SplitMode.PROPORTIONAL) {
                    owner.getProperties().set(com.gtceu.calcboard.ApiModelProps.JUNCTION_SPLIT_MODE, this.splitMode);
                }
                if (boundIngredient != null) {
                    ApiModelNodeLogic.Junction.bindRerouteIngredient(owner, boundIngredient);
                } else if (owner.getRerouteIngredient() != null) {
                    this.boundIngredient = owner.getRerouteIngredient().copy();
                }
            }
        }

        @Override
        public void detach() {
            this.owner = null;
        }

        @Override
        public ApiModelNode getOwner() {
            return owner;
        }

        @Override
        public void markDirty() {}

        @Override
        public boolean isOperational(ApiModelGraph graph) {
            return true;
        }

        @Override
        public double getSingleMachinePower() {
            return 0.0;
        }

        @Override
        public double getTotalPower() {
            return 0.0;
        }

        @Override
        public double getEffectiveDurationSeconds() {
            return 1.0;
        }

        @Override
        public double getCyclesPerSecond() {
            return 1.0;
        }

        @Override
        public int getDefaultCardWidth() {
            return 32;
        }

        @Override
        public int getDefaultCardHeight() {
            return 32;
        }

        @Override
        public boolean isFixedSize() {
            return true;
        }

        public ApiModelTypes.Supply getSupplyMode() {
            return supplyMode != null ? supplyMode : ApiModelTypes.Supply.NONE;
        }

        public void setSupplyMode(ApiModelTypes.Supply supplyMode) {
            this.supplyMode = supplyMode != null ? supplyMode : ApiModelTypes.Supply.NONE;
            if (this.supplyMode != ApiModelTypes.Supply.LINKED_JUNCTION) {
                this.allocatedInputRate = 0.0;
            }
        }

        public boolean isExternalSupply() {
            return getSupplyMode().isExternal();
        }

        public boolean isInfiniteSupply() {
            return getSupplyMode() == ApiModelTypes.Supply.INFINITE;
        }

        public boolean isVoidSink() {
            return getSupplyMode() == ApiModelTypes.Supply.VOID_SINK;
        }

        public boolean isFixedDrain() {
            return getSupplyMode() == ApiModelTypes.Supply.FIXED_DRAIN;
        }

        public boolean isLinkedJunction() {
            return getSupplyMode() == ApiModelTypes.Supply.LINKED_JUNCTION;
        }

        public double getExternalSupplyRate() {
            if (supplyMode == ApiModelTypes.Supply.LINKED_JUNCTION) {
                return allocatedInputRate;
            }
            return externalSupplyRate;
        }

        public void setExternalSupplyRate(double rate) {
            this.externalSupplyRate = Math.max(0.0, rate);
        }

        public double getAllocatedInputRate() {
            return allocatedInputRate;
        }

        public void setAllocatedInputRate(double rate) {
            this.allocatedInputRate = Math.max(0.0, rate);
        }

        public double getAllocatedExportRate() {
            return allocatedExportRate;
        }

        public void setAllocatedExportRate(double rate) {
            this.allocatedExportRate = Math.max(0.0, rate);
        }

        public String getLinkedSourcePageId() {
            return linkedSourcePageId != null ? linkedSourcePageId : "";
        }

        public void setLinkedSourcePageId(String pageId) {
            this.linkedSourcePageId = pageId != null ? pageId.trim() : "";
        }

        public String getLinkedSourceNodeId() {
            return linkedSourceNodeId != null ? linkedSourceNodeId : "";
        }

        public void setLinkedSourceNodeId(String nodeId) {
            this.linkedSourceNodeId = nodeId != null ? nodeId.trim() : "";
        }

        public void setLinkedSource(String pageId, String nodeId) {
            setLinkedSourcePageId(pageId);
            setLinkedSourceNodeId(nodeId);
        }

        public List<ApiModelPorts.CrossPageTarget> getExportTargets() {
            return Collections.unmodifiableList(exportTargets);
        }

        public void setExportTargets(List<ApiModelPorts.CrossPageTarget> targets) {
            this.exportTargets.clear();
            if (targets != null) {
                for (ApiModelPorts.CrossPageTarget t : targets) {
                    addExportTarget(t);
                }
            }
        }

        public void addExportTarget(ApiModelPorts.CrossPageTarget target) {
            if (target == null) return;
            this.exportTargets.removeIf(t -> t.targetPageId().equals(target.targetPageId()));
            this.exportTargets.add(target);
        }

        public void removeExportTarget(String targetPageId) {
            if (targetPageId == null || targetPageId.isBlank()) return;
            this.exportTargets.removeIf(t -> t.targetPageId().equals(targetPageId));
        }

        public double getExternalDrainRate() {
            return externalDrainRate;
        }

        public void setExternalDrainRate(double rate) {
            this.externalDrainRate = Math.max(0.0, rate);
        }

        public boolean isBuffer() {
            if (owner != null) {
                return owner.getProperties().get(com.gtceu.calcboard.ApiModelProps.JUNCTION_IS_BUFFER);
            }
            return isBuffer;
        }

        public void setBuffer(boolean buffer) {
            this.isBuffer = buffer;
            if (owner != null) {
                owner.getProperties().set(com.gtceu.calcboard.ApiModelProps.JUNCTION_IS_BUFFER, buffer);
            }
        }

        public double getBufferSize() {
            if (owner != null) {
                return owner.getProperties().get(com.gtceu.calcboard.ApiModelProps.JUNCTION_BUFFER_SIZE);
            }
            return bufferSize;
        }

        public void setBufferSize(double size) {
            this.bufferSize = Math.max(0.0, size);
            if (owner != null) {
                owner.getProperties().set(com.gtceu.calcboard.ApiModelProps.JUNCTION_BUFFER_SIZE, this.bufferSize);
            }
        }

        public ApiModelTypes.SplitMode getSplitMode() {
            if (owner != null) {
                return owner.getProperties().get(com.gtceu.calcboard.ApiModelProps.JUNCTION_SPLIT_MODE);
            }
            return splitMode != null ? splitMode : ApiModelTypes.SplitMode.PROPORTIONAL;
        }

        public void setSplitMode(ApiModelTypes.SplitMode splitMode) {
            this.splitMode = splitMode != null ? splitMode : ApiModelTypes.SplitMode.PROPORTIONAL;
            if (owner != null) {
                owner.getProperties().set(com.gtceu.calcboard.ApiModelProps.JUNCTION_SPLIT_MODE, this.splitMode);
            }
        }

        public ApiModelRecipe.Stack getBoundIngredient() {
            return boundIngredient;
        }

        public void setBoundIngredient(ApiModelRecipe.Stack boundIngredient) {
            this.boundIngredient = boundIngredient != null ? boundIngredient.copy() : null;
        }

        public void bindIngredient(ApiModelRecipe.Stack stack) {
            this.boundIngredient = stack != null ? stack.copy() : null;
            if (owner != null) {
                ApiModelNodeLogic.Junction.bindRerouteIngredient(owner, stack);
            }
        }

        public void unbindIngredient() {
            this.boundIngredient = null;
            if (owner != null) {
                ApiModelNodeLogic.Junction.unbindRerouteIngredient(owner);
            }
        }

        public double getChargeDuration(ApiModelGraph graph) {
            if (owner == null) return 0.0;
            return ApiModelNodeLogic.Junction.getJunctionChargeDuration(owner, graph);
        }

        @Override
        public void serializeRoleNBT(CompoundTag tag, Set<ApiModelGraph> visitedGraphs, int depth) {
            tag.putBoolean("isReroute", true);
            if (supplyMode != ApiModelTypes.Supply.NONE) {
                tag.putString("supplyMode", supplyMode.name());
            }
            if (externalSupplyRate > 0.0) {
                tag.putDouble("externalSupplyRate", externalSupplyRate);
            }
            if (externalDrainRate > 0.0) {
                tag.putDouble("externalDrainRate", externalDrainRate);
            }
            if (isBuffer) {
                tag.putBoolean("isBuffer", true);
            }
            if (bufferSize > 0.0) {
                tag.putDouble("bufferSize", bufferSize);
            }
            if (splitMode != ApiModelTypes.SplitMode.PROPORTIONAL) {
                tag.putString("splitMode", splitMode.name());
            }
            if (boundIngredient != null) {
                tag.put("boundIngredient", boundIngredient.serializeNBT());
            }
            if (linkedSourcePageId != null && !linkedSourcePageId.isBlank()) {
                tag.putString("linkedSourcePage", linkedSourcePageId);
            }
            if (linkedSourceNodeId != null && !linkedSourceNodeId.isBlank()) {
                tag.putString("linkedSourceNode", linkedSourceNodeId);
            }
            if (!exportTargets.isEmpty()) {
                ListTag list = new ListTag();
                for (ApiModelPorts.CrossPageTarget target : exportTargets) {
                    CompoundTag targetTag = new CompoundTag();
                    targetTag.putString("pageId", target.targetPageId());
                    targetTag.putInt("priority", target.priority());
                    targetTag.putDouble("limit", target.fixedLimit());
                    list.add(targetTag);
                }
                tag.put("exportTargets", list);
            }
        }

        @Override
        public void deserializeRoleNBT(CompoundTag tag) {
            if (tag == null) return;
            if (tag.contains("supplyMode")) {
                try {
                    this.supplyMode = ApiModelTypes.Supply.valueOf(tag.getString("supplyMode"));
                } catch (IllegalArgumentException ignored) {}
            }
            if (tag.contains("externalSupplyRate")) {
                this.externalSupplyRate = tag.getDouble("externalSupplyRate");
            }
            if (tag.contains("externalDrainRate")) {
                this.externalDrainRate = tag.getDouble("externalDrainRate");
            }
            if (tag.contains("isBuffer")) {
                this.isBuffer = tag.getBoolean("isBuffer");
            }
            if (tag.contains("bufferSize")) {
                this.bufferSize = tag.getDouble("bufferSize");
            }
            if (tag.contains("splitMode")) {
                try {
                    this.splitMode = ApiModelTypes.SplitMode.valueOf(tag.getString("splitMode"));
                } catch (IllegalArgumentException ignored) {}
            }
            if (tag.contains("boundIngredient")) {
                this.boundIngredient = ApiModelRecipe.Stack.deserializeNBT(tag.getCompound("boundIngredient"));
            }
            if (tag.contains("linkedSourcePage")) {
                this.linkedSourcePageId = tag.getString("linkedSourcePage");
            }
            if (tag.contains("linkedSourceNode")) {
                this.linkedSourceNodeId = tag.getString("linkedSourceNode");
            }
            if (tag.contains("exportTargets", Tag.TAG_LIST)) {
                this.exportTargets.clear();
                ListTag list = tag.getList("exportTargets", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag targetTag = list.getCompound(i);
                    String pageId = targetTag.getString("pageId");
                    int pri = targetTag.getInt("priority");
                    double limit = targetTag.getDouble("limit");
                    if (!pageId.isBlank()) {
                        this.exportTargets.add(new ApiModelPorts.CrossPageTarget(pageId, pri, limit));
                    }
                }
            }
        }

        @Override
        public CalcSnapshot captureSnapshot(ApiModelGraph graph) {
            if (owner == null) return CalcSnapshot.EMPTY;
            Map<Integer, Double> inRates = new HashMap<>();
            for (int i = 0; i < owner.getInputs().size(); i++) {
                inRates.put(i, owner.getInputSlotRate(i, true));
            }
            Map<Integer, Double> outRates = new HashMap<>();
            for (int i = 0; i < owner.getOutputs().size(); i++) {
                outRates.put(i, owner.getOutputSlotRate(i, true));
            }
            return new CalcSnapshot(
                owner.getId(),
                Type.JUNCTION,
                1.0, 1.0, 0.0, 0.0, 0.0, 1.0, 1,
                ApiModelTypes.Energy.NONE, true, false, List.of(),
                inRates, outRates, Map.of(), Map.of()
            );
        }

        @Override
        public Junction copy(Set<ApiModelGraph> visitedGraphs, int depth) {
            Junction cp = new Junction(this.getSupplyMode(), this.externalSupplyRate, this.getExternalDrainRate());
            cp.isBuffer = this.isBuffer();
            cp.bufferSize = this.getBufferSize();
            cp.splitMode = this.getSplitMode();
            cp.boundIngredient = this.getBoundIngredient() != null ? this.getBoundIngredient().copy() : null;
            cp.linkedSourcePageId = this.linkedSourcePageId;
            cp.linkedSourceNodeId = this.linkedSourceNodeId;
            cp.allocatedInputRate = this.allocatedInputRate;
            cp.allocatedExportRate = this.allocatedExportRate;
            for (ApiModelPorts.CrossPageTarget t : this.exportTargets) {
                cp.exportTargets.add(new ApiModelPorts.CrossPageTarget(t.targetPageId(), t.priority(), t.fixedLimit()));
            }
            return cp;
        }
    }

    /**
     * Operational role representing a physical singleblock or multiblock processing machine.
     * <p>
     * Manages voltage tiering, overclock mode, parallel capacity, hardware addons, and machine count.
     */
    public static class Machine implements Role {

        private ApiModelNode owner;
        private ResourceLocation machineIcon;
        private ResourceLocation recipeCategoryId;
        private final List<ResourceLocation> availableWorkstations = new ArrayList<>();

        private double baseDurationTicks;
        private double baseEUt;
        private ApiModelTypes.Voltage recipeTier;
        private ApiModelTypes.Voltage targetTier;
        private double machineCount = 1.0;
        private int parallel = 1;
        private int customParallel = 0;
        private ApiModelTypes.Overclock overclockMode = ApiModelTypes.Overclock.STANDARD;
        private boolean isGenerator = false;
        private double efficiency = 1.0;
        private ApiModelTypes.Energy energyType = null;
        private boolean isMultiblock = false;
        private final List<ApiCatalogAddon> addons = new ArrayList<>();

        private transient ApiModelTypes.Overclock.OverclockResult cachedOverclockResult = null;
        private transient boolean overclockDirty = true;
        private transient ApiMods.Adapter cachedModAdapter = null;
        private transient int cachedTotalParallel = -1;
        private transient double cachedNominalCps = -1.0;
        private transient double cachedSingleMachinePower = -1.0;
        private transient Boolean cachedOperational = null;
        private transient ApiModelGraph cachedOperationalGraph = null;

        public Machine() {
            this(20.0, 0.0, ApiModelTypes.Voltage.ULV);
        }

        public Machine(double baseDurationTicks, double baseEUt, ApiModelTypes.Voltage recipeTier) {
            this.baseDurationTicks = Math.max(0.0, baseDurationTicks);
            this.baseEUt = Math.abs(baseEUt);
            this.recipeTier = recipeTier != null ? recipeTier : ApiModelTypes.Voltage.getTierForVoltage((long) baseEUt);
            this.targetTier = this.recipeTier;
        }

        @Override
        public Type getRoleType() {
            return Type.MACHINE;
        }

        @Override
        public void attach(ApiModelNode owner) {
            this.owner = owner;
            markDirty();
        }

        @Override
        public void detach() {
            this.owner = null;
            markDirty();
        }

        @Override
        public ApiModelNode getOwner() {
            return owner;
        }

        @Override
        public void markDirty() {
            this.overclockDirty = true;
            this.cachedOverclockResult = null;
            this.cachedTotalParallel = -1;
            this.cachedNominalCps = -1.0;
            this.cachedSingleMachinePower = -1.0;
            this.cachedModAdapter = null;
            this.cachedOperational = null;
            this.cachedOperationalGraph = null;
        }

        @Override
        public int getDefaultCardWidth() {
            return ApiModelNode.DEFAULT_CARD_WIDTH;
        }

        @Override
        public int getDefaultCardHeight() {
            return 0;
        }

        @Override
        public boolean isFixedSize() {
            return false;
        }

        public ResourceLocation getMachineIcon() {
            return machineIcon;
        }

        public void setMachineIcon(ResourceLocation machineIcon) {
            if (Objects.equals(this.machineIcon, machineIcon)) return;
            this.cachedModAdapter = null;
            ResourceLocation oldIcon = this.machineIcon;
            this.machineIcon = machineIcon;
            if (owner != null) {
                ApiMods.Adapter adapter = ApiMods.getAdapterForNode(owner);
                if (adapter != null) {
                    adapter.onMachineIconChanged(owner, oldIcon, machineIcon);
                }
            }
            markDirty();
        }

        public ResourceLocation getRecipeCategoryId() {
            return recipeCategoryId;
        }

        public void setRecipeCategoryId(ResourceLocation recipeCategoryId) {
            if (Objects.equals(this.recipeCategoryId, recipeCategoryId)) return;
            this.cachedModAdapter = null;
            this.recipeCategoryId = recipeCategoryId;
            this.availableWorkstations.clear();
            markDirty();
        }

        public List<ResourceLocation> getAvailableWorkstations() {
            if (!availableWorkstations.isEmpty() || recipeCategoryId == null) {
                return availableWorkstations;
            }
            ApiCatalogCapabilities.Capability cap = ApiCatalogCapabilities.getInstance().getCapability(recipeCategoryId);
            if (cap != null && cap.availableWorkstations() != null) {
                populateWorkstationsFromCapability(cap.availableWorkstations());
            }
            return availableWorkstations;
        }

        private void populateWorkstationsFromCapability(List<ResourceLocation> workstations) {
            for (ResourceLocation ws : workstations) {
                if (ws != null && !availableWorkstations.contains(ws)) {
                    availableWorkstations.add(ws);
                }
            }
        }

        public void setAvailableWorkstations(List<ResourceLocation> availableWorkstations) {
            this.availableWorkstations.clear();
            if (availableWorkstations != null) {
                this.availableWorkstations.addAll(availableWorkstations);
            }
        }

        public double getBaseDurationTicks() {
            return baseDurationTicks;
        }

        public void setBaseDurationTicks(double baseDurationTicks) {
            this.baseDurationTicks = Math.max(0.0, baseDurationTicks);
            markDirty();
        }

        public double getBaseEUt() {
            return baseEUt;
        }

        public void setBaseEUt(double baseEUt) {
            this.baseEUt = Math.abs(baseEUt);
            markDirty();
        }

        public ApiModelTypes.Voltage getRecipeTier() {
            return recipeTier;
        }

        public void setRecipeTier(ApiModelTypes.Voltage recipeTier) {
            this.recipeTier = recipeTier != null ? recipeTier : ApiModelTypes.Voltage.ULV;
            markDirty();
        }

        public ApiModelTypes.Voltage getTargetTier() {
            return targetTier;
        }

        public void setTargetTier(ApiModelTypes.Voltage targetTier) {
            if (owner != null) {
                ApiMods.Adapter adapter = ApiMods.getAdapterForNode(owner);
                this.targetTier = adapter.sanitizeTargetTier(owner, targetTier);
                sanitizeTargetTierWorkstation();
                if (owner.isTurbine()) {
                    owner.autoCalculateTurbineParallel();
                }
            } else {
                this.targetTier = targetTier;
            }
            markDirty();
        }

        private void sanitizeTargetTierWorkstation() {
            if (owner == null) return;
            if (isMultiblock || owner.isLargeTurbine()) return;
            if (owner.getSteamMode() != null && owner.getSteamMode().isSteam()) return;
            if (machineIcon != null && ApiCatalogMultiblocks.isMultiblock(machineIcon)) return;
            ResourceLocation ws = owner.getWorkstationForTier(this.targetTier);
            if (ws != null) {
                setMachineIcon(ws);
            }
        }

        public double getMachineCount() {
            return machineCount;
        }

        public void setMachineCount(double machineCount) {
            this.machineCount = Math.max(0.01, machineCount);
            markDirty();
        }

        public int getParallel() {
            return parallel;
        }

        public void setParallel(int parallel) {
            this.parallel = Math.max(1, parallel);
            markDirty();
        }

        public int getCustomParallel() {
            return customParallel;
        }

        public void setCustomParallel(int customParallel) {
            this.customParallel = Math.max(0, customParallel);
            markDirty();
        }

        public ApiModelTypes.Overclock getOverclockMode() {
            return overclockMode;
        }

        public void setOverclockMode(ApiModelTypes.Overclock overclockMode) {
            this.overclockMode = overclockMode != null ? overclockMode : ApiModelTypes.Overclock.STANDARD;
            markDirty();
        }

        public boolean isGenerator() {
            if (ApiCatalogMultiblocks.isCoilMultiblock(machineIcon)
                    || ApiCatalogMultiblocks.isCoilRecipeCategory(recipeCategoryId)) {
                return false;
            }
            return isGenerator;
        }

        public void setGenerator(boolean generator) {
            this.isGenerator = generator;
            markDirty();
        }

        public double getEfficiency() {
            return efficiency;
        }

        public void setEfficiency(double efficiency) {
            this.efficiency = Math.max(0.0, Math.min(1.0, efficiency));
        }

        public ApiModelTypes.Energy getEnergyType() {
            if (energyType != null) return energyType;
            if (owner != null) {
                ApiMods.Adapter adapter = ApiMods.getAdapterForNode(owner);
                return adapter != null ? adapter.getEnergyType(owner) : ApiModelTypes.Energy.ELECTRIC_EU;
            }
            return ApiModelTypes.Energy.ELECTRIC_EU;
        }

        public ApiModelTypes.Energy getEnergyTypeOverride() {
            return energyType;
        }

        public void setEnergyType(ApiModelTypes.Energy energyType) {
            this.energyType = energyType;
            markDirty();
        }

        public boolean isMultiblock() {
            return isMultiblock;
        }

        public void setMultiblock(boolean multiblock) {
            if (this.isMultiblock == multiblock) return;
            this.isMultiblock = multiblock;
            if (owner != null) {
                ApiModelNodeLogic.Multiblock.configureMultiblock(owner, multiblock);
            }
            markDirty();
        }

        public List<ApiCatalogAddon> getAddons() {
            return addons;
        }

        public void addAddon(ApiCatalogAddon addon) {
            if (owner != null) {
                ApiModelNodeLogic.Addons.addAddon(owner, addons, addon);
            } else if (addon != null) {
                addons.add(addon);
            }
            markDirty();
        }

        public void removeSingleAddon(String addonId) {
            if (owner != null) {
                ApiModelNodeLogic.Addons.removeSingleAddon(owner, addons, addonId);
            } else {
                removeOneAddon(addonId);
            }
            markDirty();
        }

        public void removeAddon(String addonId) {
            addons.removeIf(a -> a.getId().equals(addonId));
            markDirty();
        }

        public boolean removeOneAddon(String addonId) {
            boolean removed = ApiModelNodeLogic.Addons.removeOneAddon(addons, addonId);
            if (removed) markDirty();
            return removed;
        }

        public void clearAddons() {
            addons.clear();
            markDirty();
        }

        public double getCombinedDurationMultiplier() {
            return ApiModelNodeLogic.Addons.getCombinedDurationMultiplier(addons);
        }

        public double getCombinedEutMultiplier() {
            return ApiModelNodeLogic.Addons.getCombinedEutMultiplier(addons);
        }

        public int getCombinedParallelMultiplier() {
            return ApiModelNodeLogic.Addons.getCombinedParallelMultiplier(addons);
        }

        public boolean hasPowerConstantAddon() {
            return ApiModelNodeLogic.Addons.hasPowerConstantAddon(addons);
        }

        public ApiMods.Adapter getCachedModAdapter() {
            return cachedModAdapter;
        }

        public void setCachedModAdapter(ApiMods.Adapter adapter) {
            this.cachedModAdapter = adapter;
        }

        public void invalidateModAdapterCache() {
            this.cachedModAdapter = null;
        }

        public boolean hasValidReflector() {
            if (owner == null) return true;
            return ApiModelNodeLogic.Reflector.hasValidReflector(owner.getProperties(), addons);
        }

        @Override
        public boolean isOperational(ApiModelGraph graph) {
            if (owner == null) return true;
            if (cachedOperational != null) {
                if (Boolean.FALSE.equals(cachedOperational)) return false;
                if (graph == null || cachedOperationalGraph == graph) return cachedOperational;
            }
            if (!hasValidReflector()) {
                cachedOperational = false;
                cachedOperationalGraph = null;
                return false;
            }
            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(owner);
            boolean op = adapter != null ? adapter.validateNode(owner, graph, null) : true;
            if (graph != null || !op) {
                cachedOperational = op;
                cachedOperationalGraph = graph;
            }
            return op;
        }

        @Override
        public double getSingleMachinePower() {
            if (owner == null) return 0.0;
            if (cachedSingleMachinePower < 0.0) {
                cachedSingleMachinePower = ApiModelNodeLogic.Performance.computeSingleMachinePower(owner);
            }
            return cachedSingleMachinePower;
        }

        @Override
        public double getTotalPower() {
            if (owner == null) return 0.0;
            return ApiModelNodeLogic.Performance.computeTotalEUt(owner);
        }

        public ApiModelTypes.Overclock.OverclockResult getOverclockResult() {
            if (overclockDirty || cachedOverclockResult == null) {
                if (owner != null) {
                    cachedOverclockResult = ApiModelNodeLogic.Performance.computeOverclockResult(owner);
                } else {
                    cachedOverclockResult = new ApiModelTypes.Overclock.OverclockResult(baseDurationTicks, baseEUt, 1.0, 0);
                }
                overclockDirty = false;
            }
            return cachedOverclockResult;
        }

        @Override
        public double getEffectiveDurationSeconds() {
            return getOverclockResult().durationTicks() / 20.0;
        }

        public int getTotalParallel() {
            if (owner != null && owner.isMultiblock() && (customParallel <= 1 || ApiModelNodeLogic.Addons.getCombinedParallelMultiplier(owner.getAddons()) > 1)) {
                customParallel = 0;
            }
            if (customParallel > 0) return customParallel;
            if (cachedTotalParallel < 1 && owner != null) {
                cachedTotalParallel = ApiModelNodeLogic.Performance.computeTotalParallel(owner);
            }
            return cachedTotalParallel > 0 ? cachedTotalParallel : 1;
        }

        public double getNominalCyclesPerSecond() {
            if (owner == null) return 0.0;
            if (cachedNominalCps < 0.0) {
                cachedNominalCps = ApiModelNodeLogic.Performance.computeNominalCps(owner);
            }
            return cachedNominalCps;
        }

        @Override
        public double getCyclesPerSecond() {
            return isOperational(null) ? getNominalCyclesPerSecond() : 0.0;
        }

        @Override
        public void serializeRoleNBT(CompoundTag tag, Set<ApiModelGraph> visitedGraphs, int depth) {
            if (machineIcon != null) {
                tag.putString("icon", machineIcon.toString());
            }
            if (baseDurationTicks != 0.0) {
                tag.putDouble("baseDuration", baseDurationTicks);
            }
            if (baseEUt != 0.0) {
                tag.putDouble("baseEUt", baseEUt);
            }
            if (recipeTier != null) {
                tag.putString("recipeTier", recipeTier.name());
                if (targetTier != null && targetTier != recipeTier) {
                    tag.putString("targetTier", targetTier.name());
                }
            }
            if (Math.abs(machineCount - 1.0) > 0.0001) {
                tag.putDouble("machineCount", machineCount);
            }
            if (parallel > 1) {
                tag.putInt("parallel", parallel);
            }
            if (customParallel > 0) {
                tag.putInt("customParallel", customParallel);
            }
            if (overclockMode != null) {
                tag.putString("overclockMode", overclockMode.name());
            }
            if (isGenerator) {
                tag.putBoolean("isGenerator", true);
            }
            if (isMultiblock) {
                tag.putBoolean("isMultiblock", true);
            }
            if (energyType != null) {
                tag.putString("energyType", energyType.name());
            }
            if (recipeCategoryId != null) {
                tag.putString("recipeCategoryId", recipeCategoryId.toString());
            }
            if (!addons.isEmpty()) {
                ListTag addonList = new ListTag();
                for (ApiCatalogAddon a : addons) {
                    addonList.add(a.serializeNBT());
                }
                tag.put("addons", addonList);
            }
            serializeWorkstations(tag);
        }

        private void serializeWorkstations(CompoundTag tag) {
            if (availableWorkstations.isEmpty()) return;
            ApiCatalogCapabilities.Capability cap = recipeCategoryId != null
                    ? ApiCatalogCapabilities.getInstance().getCapability(recipeCategoryId)
                    : null;
            List<ResourceLocation> capWs = (cap != null && cap.availableWorkstations() != null) ? cap.availableWorkstations() : List.of();
            if (availableWorkstations.equals(capWs)) return;
            ListTag wsList = new ListTag();
            for (ResourceLocation ws : availableWorkstations) {
                wsList.add(net.minecraft.nbt.StringTag.valueOf(ws.toString()));
            }
            tag.put("workstations", wsList);
        }

        @Override
        public void deserializeRoleNBT(CompoundTag tag) {
            if (tag == null) return;
            if (tag.contains("icon")) {
                this.machineIcon = ResourceLocation.tryParse(tag.getString("icon"));
            }
            if (tag.contains("baseDuration")) {
                this.baseDurationTicks = tag.getDouble("baseDuration");
            }
            if (tag.contains("baseEUt")) {
                this.baseEUt = tag.getDouble("baseEUt");
            }
            if (tag.contains("recipeTier")) {
                try {
                    this.recipeTier = ApiModelTypes.Voltage.valueOf(tag.getString("recipeTier"));
                } catch (IllegalArgumentException ignored) {}
            }
            if (this.recipeTier == null) {
                this.recipeTier = ApiModelTypes.Voltage.getTierForVoltage((long) this.baseEUt);
            }
            if (tag.contains("targetTier")) {
                try {
                    this.targetTier = ApiModelTypes.Voltage.valueOf(tag.getString("targetTier"));
                } catch (IllegalArgumentException ignored) {}
            } else {
                this.targetTier = this.recipeTier;
            }
            if (tag.contains("machineCount")) {
                double count = tag.getDouble("machineCount");
                this.machineCount = Double.isFinite(count) ? Math.max(0.01, count) : 1.0;
            }
            if (tag.contains("parallel")) {
                this.parallel = Math.max(1, tag.getInt("parallel"));
            }
            if (tag.contains("customParallel")) {
                this.customParallel = Math.max(0, tag.getInt("customParallel"));
            }
            if (tag.contains("overclockMode")) {
                try {
                    this.overclockMode = ApiModelTypes.Overclock.valueOf(tag.getString("overclockMode"));
                } catch (IllegalArgumentException ignored) {}
            }
            if (tag.contains("isGenerator")) {
                this.isGenerator = tag.getBoolean("isGenerator");
            }
            if (tag.contains("isMultiblock")) {
                this.isMultiblock = tag.getBoolean("isMultiblock");
            }
            if (tag.contains("energyType")) {
                try {
                    this.energyType = ApiModelTypes.Energy.valueOf(tag.getString("energyType"));
                } catch (IllegalArgumentException ignored) {}
            }
            if (tag.contains("recipeCategoryId")) {
                this.recipeCategoryId = ResourceLocation.tryParse(tag.getString("recipeCategoryId"));
            }
            deserializeWorkstations(tag);
            deserializeAddons(tag);
            markDirty();
        }

        private void deserializeWorkstations(CompoundTag tag) {
            if (tag.contains("workstations")) {
                ListTag wsList = tag.getList("workstations", 8);
                availableWorkstations.clear();
                for (int i = 0; i < wsList.size(); i++) {
                    ResourceLocation ws = ResourceLocation.tryParse(wsList.getString(i));
                    if (ws != null) availableWorkstations.add(ws);
                }
            } else if (recipeCategoryId != null) {
                ApiCatalogCapabilities.Capability cap = ApiCatalogCapabilities.getInstance().getCapability(recipeCategoryId);
                if (cap != null && cap.availableWorkstations() != null && !cap.availableWorkstations().isEmpty()) {
                    availableWorkstations.clear();
                    availableWorkstations.addAll(cap.availableWorkstations());
                }
            }
        }

        private void deserializeAddons(CompoundTag tag) {
            if (tag.contains("addons")) {
                addons.clear();
                ListTag addonList = tag.getList("addons", 10);
                for (int i = 0; i < addonList.size(); i++) {
                    ApiCatalogAddon a = ApiCatalogAddon.deserializeNBT(addonList.getCompound(i));
                    if (a != null) addons.add(a);
                }
            }
        }

        @Override
        public CalcSnapshot captureSnapshot(ApiModelGraph graph) {
            if (owner == null) return CalcSnapshot.EMPTY;
            boolean op = isOperational(graph);
            double nomCps = getNominalCyclesPerSecond();
            double effCps = op ? nomCps * efficiency : 0.0;
            double singlePower = getSingleMachinePower();
            double totPower = op ? getTotalPower() : 0.0;
            double effTotPower = totPower * efficiency;
            double durSec = getEffectiveDurationSeconds();
            int totPar = getTotalParallel();
            ApiModelTypes.Energy et = getEnergyType();
            List<Component> warnings = owner.getOperationalWarnings(graph);

            Map<Integer, Double> inRates = new HashMap<>();
            Map<Integer, Double> effInChances = new HashMap<>();
            for (int i = 0; i < owner.getInputs().size(); i++) {
                inRates.put(i, owner.getInputSlotRate(i, true));
                effInChances.put(i, owner.getEffectiveInputChance(i));
            }
            Map<Integer, Double> outRates = new HashMap<>();
            Map<Integer, Double> effOutChances = new HashMap<>();
            for (int i = 0; i < owner.getOutputs().size(); i++) {
                outRates.put(i, owner.getOutputSlotRate(i, true));
                effOutChances.put(i, owner.getEffectiveOutputChance(i));
            }
            boolean isStarved = effCps < nomCps * 0.999 && op;
            return new CalcSnapshot(
                owner.getId(),
                Type.MACHINE,
                nomCps,
                effCps,
                singlePower,
                totPower,
                effTotPower,
                durSec,
                totPar,
                et,
                op,
                isStarved,
                warnings != null ? List.copyOf(warnings) : List.of(),
                inRates,
                outRates,
                effInChances,
                effOutChances
            );
        }

        @Override
        public Machine copy(Set<ApiModelGraph> visitedGraphs, int depth) {
            Machine cp = new Machine(this.baseDurationTicks, this.baseEUt, this.recipeTier);
            cp.machineIcon = this.machineIcon;
            cp.recipeCategoryId = this.recipeCategoryId;
            cp.availableWorkstations.addAll(this.availableWorkstations);
            cp.targetTier = this.targetTier;
            cp.machineCount = this.machineCount;
            cp.parallel = this.parallel;
            cp.customParallel = this.customParallel;
            cp.overclockMode = this.overclockMode;
            cp.isGenerator = this.isGenerator;
            cp.efficiency = this.efficiency;
            cp.energyType = this.energyType;
            cp.isMultiblock = this.isMultiblock;
            for (ApiCatalogAddon addon : this.addons) {
                if (addon != null) {
                    cp.addons.add(addon.copy());
                }
            }
            cp.markDirty();
            return cp;
        }
    }

    /**
     * Operational role representing a compound composite module encapsulating a dedicated subpage.
     * <p>
     * Aggregates internal machines, calculates composite power and duration, and projects boundary pin interfaces.
     */
    public static class SubPage implements Role {

        private ApiModelNode owner;
        private String subPageId = "";
        private ApiModelGraph subGraph = null;
        private final List<String> inputPinNodeIds = new ArrayList<>();
        private final List<String> outputPinNodeIds = new ArrayList<>();
        private int containedMachineCount = 0;
        private double scaleMultiplier = 1.0;
        private double efficiency = 1.0;
        private double baseEUt = 0.0;
        private double baseDurationTicks = 20.0;
        private com.gtceu.calcboard.ApiModelTypes.Voltage targetTier = com.gtceu.calcboard.ApiModelTypes.Voltage.LV;
        private boolean isGenerator = false;
        private ApiModelTypes.Energy energyType = ApiModelTypes.Energy.ELECTRIC_EU;
        private final ApiModelNodeLogic.PortOrigins portOriginManager = new ApiModelNodeLogic.PortOrigins();

        public SubPage() {}

        public SubPage(String subPageId) {
            this.subPageId = subPageId != null ? subPageId : "";
        }

        @Override
        public Type getRoleType() {
            return Type.MODULE;
        }

        @Override
        public void attach(ApiModelNode owner) {
            this.owner = owner;
        }

        @Override
        public void detach() {
            this.owner = null;
        }

        @Override
        public ApiModelNode getOwner() {
            return owner;
        }

        @Override
        public void markDirty() {}

        @Override
        public boolean isOperational(ApiModelGraph graph) {
            return true;
        }

        @Override
        public double getSingleMachinePower() {
            return baseEUt;
        }

        @Override
        public double getTotalPower() {
            return baseEUt * scaleMultiplier;
        }

        @Override
        public double getEffectiveDurationSeconds() {
            return baseDurationTicks / 20.0;
        }

        @Override
        public double getCyclesPerSecond() {
            return baseDurationTicks > 0.0 ? (20.0 / baseDurationTicks) * scaleMultiplier : 1.0;
        }

        @Override
        public int getDefaultCardWidth() {
            return ApiModelNode.DEFAULT_CARD_WIDTH;
        }

        @Override
        public int getDefaultCardHeight() {
            return 0;
        }

        @Override
        public boolean isFixedSize() {
            return false;
        }

        public String getSubPageId() {
            return subPageId != null ? subPageId : "";
        }

        public void setSubPageId(String subPageId) {
            this.subPageId = subPageId != null ? subPageId : "";
        }

        public ApiModelGraph getSubGraph() {
            return subGraph;
        }

        public void setSubGraph(ApiModelGraph subGraph) {
            this.subGraph = subGraph;
        }

        public List<String> getInputPinNodeIds() {
            return inputPinNodeIds;
        }

        public List<String> getOutputPinNodeIds() {
            return outputPinNodeIds;
        }

        public int getContainedMachineCount() {
            return containedMachineCount;
        }

        public void setContainedMachineCount(int count) {
            this.containedMachineCount = Math.max(0, count);
        }

        public double getScaleMultiplier() {
            return scaleMultiplier;
        }

        public void setScaleMultiplier(double scale) {
            this.scaleMultiplier = Math.max(0.01, scale);
        }

        public ApiModelNodeLogic.PortOrigins getPortOriginManager() {
            return portOriginManager;
        }

        public double getBaseEUt() {
            return baseEUt;
        }

        public void setBaseEUt(double baseEUt) {
            this.baseEUt = Math.max(0.0, baseEUt);
        }

        public double getBaseDurationTicks() {
            return baseDurationTicks;
        }

        public void setBaseDurationTicks(double baseDurationTicks) {
            this.baseDurationTicks = Math.max(1.0, baseDurationTicks);
        }

        public double getEfficiency() {
            return efficiency;
        }

        public void setEfficiency(double efficiency) {
            this.efficiency = Math.max(0.0, Math.min(1.0, efficiency));
        }

        public com.gtceu.calcboard.ApiModelTypes.Voltage getTargetTier() {
            return targetTier != null ? targetTier : com.gtceu.calcboard.ApiModelTypes.Voltage.LV;
        }

        public void setTargetTier(com.gtceu.calcboard.ApiModelTypes.Voltage tier) {
            this.targetTier = tier != null ? tier : com.gtceu.calcboard.ApiModelTypes.Voltage.LV;
        }

        public boolean isGenerator() {
            return isGenerator;
        }

        public void setGenerator(boolean generator) {
            this.isGenerator = generator;
        }

        public ApiModelTypes.Energy getEnergyType() {
            return energyType != null ? energyType : ApiModelTypes.Energy.ELECTRIC_EU;
        }

        public void setEnergyType(ApiModelTypes.Energy energyType) {
            this.energyType = energyType != null ? energyType : ApiModelTypes.Energy.ELECTRIC_EU;
        }

        @Override
        public void serializeRoleNBT(CompoundTag tag, Set<ApiModelGraph> visitedGraphs, int depth) {
            tag.putBoolean("isModule", true);
            if (subPageId != null && !subPageId.isEmpty()) {
                tag.putString("subPageId", subPageId);
            }
            if (containedMachineCount > 0) {
                tag.putInt("containedMachineCount", containedMachineCount);
            }
            if (Math.abs(scaleMultiplier - 1.0) > 0.001) {
                tag.putDouble("scaleMultiplier", scaleMultiplier);
                tag.putDouble("machineCount", scaleMultiplier);
            }
            if (baseEUt != 0.0) {
                tag.putDouble("baseEUt", baseEUt);
            }
            if (baseDurationTicks != 20.0) {
                tag.putDouble("baseDuration", baseDurationTicks);
            }
            if (isGenerator) {
                tag.putBoolean("isGenerator", true);
            }
            if (targetTier != null) {
                tag.putString("targetTier", targetTier.name());
            }
            if (energyType != null && energyType != ApiModelTypes.Energy.ELECTRIC_EU) {
                tag.putString("energyType", energyType.name());
            }
            if (!inputPinNodeIds.isEmpty()) {
                ListTag inPins = new ListTag();
                for (String pid : inputPinNodeIds) {
                    inPins.add(net.minecraft.nbt.StringTag.valueOf(pid));
                }
                tag.put("inputPinNodeIds", inPins);
            }
            if (!outputPinNodeIds.isEmpty()) {
                ListTag outPins = new ListTag();
                for (String pid : outputPinNodeIds) {
                    outPins.add(net.minecraft.nbt.StringTag.valueOf(pid));
                }
                tag.put("outputPinNodeIds", outPins);
            }
            portOriginManager.serialize(tag);
            if (subGraph != null && depth < 16 && (visitedGraphs == null || visitedGraphs.add(subGraph))) {
                tag.put("subGraph", subGraph.serializeNBT(0, 0, 1.0, visitedGraphs, depth + 1));
            }
        }

        @Override
        public void deserializeRoleNBT(CompoundTag tag) {
            if (tag == null) return;
            if (tag.contains("subPageId")) {
                this.subPageId = tag.getString("subPageId");
            }
            if (tag.contains("containedMachineCount")) {
                this.containedMachineCount = tag.getInt("containedMachineCount");
            }
            if (tag.contains("scaleMultiplier")) {
                this.scaleMultiplier = tag.getDouble("scaleMultiplier");
            } else if (tag.contains("machineCount")) {
                this.scaleMultiplier = tag.getDouble("machineCount");
            }
            if (tag.contains("baseEUt")) {
                this.baseEUt = tag.getDouble("baseEUt");
            }
            if (tag.contains("baseDuration")) {
                this.baseDurationTicks = tag.getDouble("baseDuration");
            }
            if (tag.contains("isGenerator")) {
                this.isGenerator = tag.getBoolean("isGenerator");
            }
            if (tag.contains("targetTier")) {
                try {
                    this.targetTier = com.gtceu.calcboard.ApiModelTypes.Voltage.valueOf(tag.getString("targetTier"));
                } catch (Exception ignored) {}
            }
            if (tag.contains("energyType")) {
                try {
                    this.energyType = ApiModelTypes.Energy.valueOf(tag.getString("energyType"));
                } catch (Exception ignored) {}
            }
            if (tag.contains("inputPinNodeIds", Tag.TAG_LIST)) {
                inputPinNodeIds.clear();
                ListTag inPins = tag.getList("inputPinNodeIds", Tag.TAG_STRING);
                for (int i = 0; i < inPins.size(); i++) {
                    inputPinNodeIds.add(inPins.getString(i));
                }
            }
            if (tag.contains("outputPinNodeIds", Tag.TAG_LIST)) {
                outputPinNodeIds.clear();
                ListTag outPins = tag.getList("outputPinNodeIds", Tag.TAG_STRING);
                for (int i = 0; i < outPins.size(); i++) {
                    outputPinNodeIds.add(outPins.getString(i));
                }
            }
            portOriginManager.deserialize(tag);
            if (tag.contains("subGraph")) {
                this.subGraph = ApiModelGraph.deserializeNBT(tag.getCompound("subGraph"));
            }
        }

        @Override
        public CalcSnapshot captureSnapshot(ApiModelGraph graph) {
            if (owner == null) return CalcSnapshot.EMPTY;
            boolean op = isOperational(graph);
            double cps = getCyclesPerSecond();
            double effCps = op ? cps * owner.getEfficiency() : 0.0;
            double singlePower = getSingleMachinePower();
            double totPower = op ? getTotalPower() : 0.0;
            double effTotPower = totPower * owner.getEfficiency();
            double durSec = getEffectiveDurationSeconds();
            List<Component> warnings = owner.getOperationalWarnings(graph);

            Map<Integer, Double> inRates = new HashMap<>();
            Map<Integer, Double> effInChances = new HashMap<>();
            for (int i = 0; i < owner.getInputs().size(); i++) {
                inRates.put(i, owner.getInputSlotRate(i, true));
                effInChances.put(i, owner.getEffectiveInputChance(i));
            }
            Map<Integer, Double> outRates = new HashMap<>();
            Map<Integer, Double> effOutChances = new HashMap<>();
            for (int i = 0; i < owner.getOutputs().size(); i++) {
                outRates.put(i, owner.getOutputSlotRate(i, true));
                effOutChances.put(i, owner.getEffectiveOutputChance(i));
            }
            boolean isStarved = effCps < cps * 0.999 && op;
            return new CalcSnapshot(
                owner.getId(),
                Type.MODULE,
                cps,
                effCps,
                singlePower,
                totPower,
                effTotPower,
                durSec,
                1,
                getEnergyType(),
                op,
                isStarved,
                warnings != null ? List.copyOf(warnings) : List.of(),
                inRates,
                outRates,
                effInChances,
                effOutChances
            );
        }

        @Override
        public SubPage copy(Set<ApiModelGraph> visitedGraphs, int depth) {
            SubPage cp = new SubPage(this.subPageId);
            cp.containedMachineCount = this.containedMachineCount;
            cp.scaleMultiplier = this.scaleMultiplier;
            cp.efficiency = this.efficiency;
            cp.baseEUt = this.baseEUt;
            cp.baseDurationTicks = this.baseDurationTicks;
            cp.targetTier = this.targetTier;
            cp.isGenerator = this.isGenerator;
            cp.energyType = this.energyType;
            cp.inputPinNodeIds.addAll(this.inputPinNodeIds);
            cp.outputPinNodeIds.addAll(this.outputPinNodeIds);
            cp.portOriginManager.copyFrom(this.portOriginManager);

            if (this.subGraph != null && depth < 10) {
                cp.subGraph = this.subGraph.copy(copyVisitedGraphs(visitedGraphs), depth + 1);
            }
            return cp;
        }

        private static Set<ApiModelGraph> copyVisitedGraphs(Set<ApiModelGraph> src) {
            Set<ApiModelGraph> copy = Collections.newSetFromMap(new IdentityHashMap<>());
            if (src != null) {
                copy.addAll(src);
            }
            return copy;
        }
    }

    /**
     * Immutable snapshot capturing calculated throughput, power, duration, and port rates for lock-free rendering.
     */
    public record CalcSnapshot(
        String nodeId,
        Type roleType,
        double nominalCyclesPerSecond,
        double effectiveCyclesPerSecond,
        double singleMachinePower,
        double totalPower,
        double effectiveTotalPower,
        double durationSeconds,
        int totalParallel,
        ApiModelTypes.Energy energyType,
        boolean isOperational,
        boolean isStarved,
        List<Component> operationalWarnings,
        Map<Integer, Double> inputPortRates,
        Map<Integer, Double> outputPortRates,
        Map<Integer, Double> effectiveInputChances,
        Map<Integer, Double> effectiveOutputChances
    ) {
        public static final CalcSnapshot EMPTY = new CalcSnapshot(
            "", Type.MACHINE, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1,
            ApiModelTypes.Energy.ELECTRIC_EU, true, false, List.of(),
            Map.of(), Map.of(), Map.of(), Map.of()
        );

        public CalcSnapshot {
            operationalWarnings = operationalWarnings != null ? List.copyOf(operationalWarnings) : List.of();
            inputPortRates = inputPortRates != null ? Map.copyOf(inputPortRates) : Map.of();
            outputPortRates = outputPortRates != null ? Map.copyOf(outputPortRates) : Map.of();
            effectiveInputChances = effectiveInputChances != null ? Map.copyOf(effectiveInputChances) : Map.of();
            effectiveOutputChances = effectiveOutputChances != null ? Map.copyOf(effectiveOutputChances) : Map.of();
        }
    }

    /**
     * Enumerates the core structural and operational roles that a {@link com.gtceu.calcboard.ApiModelNode} can assume.
     */
    public enum Type {
        MACHINE,
        MODULE,
        JUNCTION,
        BOUNDARY_PIN
    }
}
