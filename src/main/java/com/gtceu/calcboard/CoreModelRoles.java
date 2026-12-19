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
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class CoreModelRoles {
    private CoreModelRoles() {}

    /** The behaviour a {@link CoreModelNode} takes on: machine, module, junction or boundary pin. */
    public interface Role {
        Type getRoleType();
        void attach(CoreModelNode owner);
        void detach();
        void markDirty();
        boolean isOperational(CoreModelGraph graph);
        double getSingleMachinePower();
        double getTotalPower();
        double getEffectiveDurationSeconds();
        double getCyclesPerSecond();
        int getDefaultCardWidth();
        int getDefaultCardHeight();
        boolean isFixedSize();
        void serializeRoleNBT(CompoundTag tag, Set<CoreModelGraph> visitedGraphs, int depth);
        void deserializeRoleNBT(CompoundTag tag);
        CalcSnapshot captureSnapshot(CoreModelGraph graph);
        Role copy(Set<CoreModelGraph> visitedGraphs, int depth);
    }

    /** Owner handling plus the defaults of a small fixed-size card that does no work (pins, junctions). */
    abstract static class Base implements Role {
        CoreModelNode owner;

        @Override public void attach(CoreModelNode owner) { this.owner = owner; }
        @Override public void detach() { this.owner = null; }
        @Override public void markDirty() {}
        @Override public boolean isOperational(CoreModelGraph graph) { return true; }
        @Override public double getSingleMachinePower() { return 0.0; }
        @Override public double getTotalPower() { return 0.0; }
        @Override public double getEffectiveDurationSeconds() { return 1.0; }
        @Override public double getCyclesPerSecond() { return 1.0; }
        @Override public int getDefaultCardWidth() { return 32; }
        @Override public int getDefaultCardHeight() { return 32; }
        @Override public boolean isFixedSize() { return true; }

        CalcSnapshot passiveSnapshot() {
            if (owner == null) return CalcSnapshot.EMPTY;
            Map<Integer, Double> inRates = new HashMap<>();
            for (int i = 0; i < owner.getInputs().size(); i++) inRates.put(i, owner.getInputSlotRate(i, true));
            Map<Integer, Double> outRates = new HashMap<>();
            for (int i = 0; i < owner.getOutputs().size(); i++) outRates.put(i, owner.getOutputSlotRate(i, true));
            return new CalcSnapshot(owner.getId(), getRoleType(), 1.0, 1.0, 0.0, 0.0, 0.0, 1.0, 1,
                    CoreModelTypes.Energy.NONE, true, false, List.of(), inRates, outRates, Map.of(), Map.of());
        }

        /** Snapshot of a working card (machine or module); the caller computes the numbers in its own order. */
        CalcSnapshot workingSnapshot(CoreModelGraph graph, boolean op, double nomCps, double efficiency, double singlePower,
                                     double totPower, double durSec, int totPar, CoreModelTypes.Energy et) {
            double effCps = op ? nomCps * efficiency : 0.0;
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
            return new CalcSnapshot(owner.getId(), getRoleType(), nomCps, effCps, singlePower, totPower, totPower * efficiency,
                    durSec, totPar, et, op, effCps < nomCps * 0.999 && op, warnings,
                    inRates, outRates, effInChances, effOutChances);
        }
    }

    /** Reads an enum saved by name; a missing or unknown name keeps {@code current}. */
    private static <E extends Enum<E>> E readEnum(CompoundTag tag, String key, Class<E> type, E current) {
        if (!tag.contains(key)) return current;
        try {
            return Enum.valueOf(type, tag.getString(key));
        } catch (IllegalArgumentException ignored) {
            return current;
        }
    }

    private static void writeStrings(CompoundTag tag, String key, List<String> values) {
        if (values.isEmpty()) return;
        ListTag list = new ListTag();
        for (String v : values) list.add(StringTag.valueOf(v));
        tag.put(key, list);
    }

    private static void readStrings(CompoundTag tag, String key, List<String> into) {
        if (!tag.contains(key, Tag.TAG_LIST)) return;
        into.clear();
        ListTag list = tag.getList(key, Tag.TAG_STRING);
        for (int i = 0; i < list.size(); i++) into.add(list.getString(i));
    }

    /** A module's boundary input or output pin, binding inner flows to the module's outer slots. */
    public static class BoundaryPin extends Base {
        private CoreModelPorts.BoundaryPin.PinDirection direction = CoreModelPorts.BoundaryPin.PinDirection.INPUT;
        private String pinLabel = "";
        private int targetPortIndex = 0;
        private CoreModelRecipe.Stack boundIngredient = null;

        public BoundaryPin() {}

        public BoundaryPin(CoreModelPorts.BoundaryPin.PinDirection direction, String pinLabel, int targetPortIndex, CoreModelRecipe.Stack boundIngredient) {
            setDirection(direction);
            this.pinLabel = pinLabel != null ? pinLabel : "";
            this.targetPortIndex = targetPortIndex;
            setBoundIngredient(boundIngredient);
        }

        @Override public Type getRoleType() { return Type.BOUNDARY_PIN; }

        @Override
        public void attach(CoreModelNode owner) {
            this.owner = owner;
            if (!pinLabel.isEmpty() && (owner.getName() == null || owner.getName().isEmpty())) {
                owner.setName(pinLabel);
            }
        }

        public CoreModelPorts.BoundaryPin.PinDirection getDirection() { return direction; }
        public void setDirection(CoreModelPorts.BoundaryPin.PinDirection direction) {
            this.direction = Objects.requireNonNullElse(direction, CoreModelPorts.BoundaryPin.PinDirection.INPUT);
        }

        public String getPinLabel() { return pinLabel; }
        public void setPinLabel(String pinLabel) {
            this.pinLabel = pinLabel != null ? pinLabel : "";
            if (owner != null && !Objects.equals(owner.getName(), this.pinLabel)) owner.setName(this.pinLabel);
        }

        public int getTargetPortIndex() { return targetPortIndex; }
        public void setTargetPortIndex(int targetPortIndex) { this.targetPortIndex = Math.max(0, targetPortIndex); }

        public CoreModelRecipe.Stack getBoundIngredient() { return boundIngredient; }
        public void setBoundIngredient(CoreModelRecipe.Stack boundIngredient) {
            this.boundIngredient = boundIngredient != null ? boundIngredient.copy() : null;
        }

        @Override
        public void serializeRoleNBT(CompoundTag tag, Set<CoreModelGraph> visitedGraphs, int depth) {
            tag.putString("pinType", direction.name());
            if (!pinLabel.isEmpty()) tag.putString("pinLabel", pinLabel);
            if (targetPortIndex > 0) tag.putInt("targetPortIndex", targetPortIndex);
            if (boundIngredient != null) tag.put("boundIngredient", boundIngredient.serializeNBT());
        }

        @Override
        public void deserializeRoleNBT(CompoundTag tag) {
            direction = readEnum(tag, "pinType", CoreModelPorts.BoundaryPin.PinDirection.class, direction);
            if (tag.contains("pinLabel")) pinLabel = tag.getString("pinLabel");
            if (tag.contains("targetPortIndex")) targetPortIndex = tag.getInt("targetPortIndex");
            if (tag.contains("boundIngredient")) boundIngredient = CoreModelRecipe.Stack.deserializeNBT(tag.getCompound("boundIngredient"));
        }

        @Override public CalcSnapshot captureSnapshot(CoreModelGraph graph) { return passiveSnapshot(); }

        @Override
        public BoundaryPin copy(Set<CoreModelGraph> visitedGraphs, int depth) {
            return new BoundaryPin(direction, pinLabel, targetPortIndex, boundIngredient);
        }
    }

    /** A junction: splits, buffers or voids flow, and can take or give fixed external rates. */
    public static class Junction extends Base {
        private CoreModelTypes.Supply supplyMode = CoreModelTypes.Supply.NONE;
        private double externalSupplyRate = 0.0;
        private double externalDrainRate = 0.0;
        // Kept here until attached; afterwards the owner's properties are the source of truth.
        private boolean isBuffer = false;
        private double bufferSize = 0.0;
        private CoreModelTypes.SplitMode splitMode = CoreModelTypes.SplitMode.PROPORTIONAL;
        private CoreModelRecipe.Stack boundIngredient = null;

        private final List<CoreModelPorts.CrossPageTarget> exportTargets = new ArrayList<>();
        private String linkedSourcePageId = "";
        private String linkedSourceNodeId = "";
        private double allocatedInputRate = 0.0;
        private double allocatedExportRate = 0.0;

        @Override public Type getRoleType() { return Type.JUNCTION; }

        @Override
        public void attach(CoreModelNode owner) {
            this.owner = owner;
            if (isBuffer) {
                owner.getProperties().set(CoreModelProps.JUNCTION_IS_BUFFER, true);
                owner.getProperties().set(CoreModelProps.JUNCTION_BUFFER_SIZE, bufferSize);
            }
            if (splitMode != CoreModelTypes.SplitMode.PROPORTIONAL) {
                owner.getProperties().set(CoreModelProps.JUNCTION_SPLIT_MODE, splitMode);
            }
            if (boundIngredient != null) {
                CoreModelNodeLogic.Junction.bindRerouteIngredient(owner, boundIngredient);
            } else if (owner.getRerouteIngredient() != null) {
                boundIngredient = owner.getRerouteIngredient().copy();
            }
        }

        public CoreModelTypes.Supply getSupplyMode() { return supplyMode; }
        public void setSupplyMode(CoreModelTypes.Supply supplyMode) {
            this.supplyMode = Objects.requireNonNullElse(supplyMode, CoreModelTypes.Supply.NONE);
            if (this.supplyMode != CoreModelTypes.Supply.LINKED_JUNCTION) allocatedInputRate = 0.0;
        }

        public boolean isExternalSupply() { return supplyMode.isExternal(); }
        public boolean isInfiniteSupply() { return supplyMode == CoreModelTypes.Supply.INFINITE; }
        public boolean isVoidSink() { return supplyMode == CoreModelTypes.Supply.VOID_SINK; }
        public boolean isFixedDrain() { return supplyMode == CoreModelTypes.Supply.FIXED_DRAIN; }
        public boolean isLinkedJunction() { return supplyMode == CoreModelTypes.Supply.LINKED_JUNCTION; }

        public double getExternalSupplyRate() {
            return supplyMode == CoreModelTypes.Supply.LINKED_JUNCTION ? allocatedInputRate : externalSupplyRate;
        }
        public void setExternalSupplyRate(double rate) { externalSupplyRate = Math.max(0.0, rate); }

        public double getAllocatedInputRate() { return allocatedInputRate; }
        public void setAllocatedInputRate(double rate) { allocatedInputRate = Math.max(0.0, rate); }

        public double getAllocatedExportRate() { return allocatedExportRate; }
        public void setAllocatedExportRate(double rate) { allocatedExportRate = Math.max(0.0, rate); }

        public String getLinkedSourcePageId() { return linkedSourcePageId; }
        public void setLinkedSourcePageId(String pageId) { linkedSourcePageId = pageId != null ? pageId.trim() : ""; }

        public String getLinkedSourceNodeId() { return linkedSourceNodeId; }
        public void setLinkedSourceNodeId(String nodeId) { linkedSourceNodeId = nodeId != null ? nodeId.trim() : ""; }

        public void setLinkedSource(String pageId, String nodeId) {
            setLinkedSourcePageId(pageId);
            setLinkedSourceNodeId(nodeId);
        }

        public List<CoreModelPorts.CrossPageTarget> getExportTargets() { return Collections.unmodifiableList(exportTargets); }

        public void setExportTargets(List<CoreModelPorts.CrossPageTarget> targets) {
            exportTargets.clear();
            if (targets != null) targets.forEach(this::addExportTarget);
        }

        public void addExportTarget(CoreModelPorts.CrossPageTarget target) {
            if (target == null) return;
            exportTargets.removeIf(t -> t.targetPageId().equals(target.targetPageId()));
            exportTargets.add(target);
        }

        public void removeExportTarget(String targetPageId) {
            if (targetPageId == null || targetPageId.isBlank()) return;
            exportTargets.removeIf(t -> t.targetPageId().equals(targetPageId));
        }

        public double getExternalDrainRate() { return externalDrainRate; }
        public void setExternalDrainRate(double rate) { externalDrainRate = Math.max(0.0, rate); }

        public boolean isBuffer() {
            return owner != null ? owner.getProperties().get(CoreModelProps.JUNCTION_IS_BUFFER) : isBuffer;
        }

        public void setBuffer(boolean buffer) {
            isBuffer = buffer;
            if (owner != null) owner.getProperties().set(CoreModelProps.JUNCTION_IS_BUFFER, buffer);
        }

        public double getBufferSize() {
            return owner != null ? owner.getProperties().get(CoreModelProps.JUNCTION_BUFFER_SIZE) : bufferSize;
        }

        public void setBufferSize(double size) {
            bufferSize = Math.max(0.0, size);
            if (owner != null) owner.getProperties().set(CoreModelProps.JUNCTION_BUFFER_SIZE, bufferSize);
        }

        public CoreModelTypes.SplitMode getSplitMode() {
            return owner != null ? owner.getProperties().get(CoreModelProps.JUNCTION_SPLIT_MODE) : splitMode;
        }

        public void setSplitMode(CoreModelTypes.SplitMode splitMode) {
            this.splitMode = Objects.requireNonNullElse(splitMode, CoreModelTypes.SplitMode.PROPORTIONAL);
            if (owner != null) owner.getProperties().set(CoreModelProps.JUNCTION_SPLIT_MODE, this.splitMode);
        }

        public CoreModelRecipe.Stack getBoundIngredient() { return boundIngredient; }

        public void bindIngredient(CoreModelRecipe.Stack stack) {
            boundIngredient = stack != null ? stack.copy() : null;
            if (owner != null) CoreModelNodeLogic.Junction.bindRerouteIngredient(owner, stack);
        }

        public void unbindIngredient() {
            boundIngredient = null;
            if (owner != null) CoreModelNodeLogic.Junction.unbindRerouteIngredient(owner);
        }

        public double getChargeDuration(CoreModelGraph graph) {
            return owner == null ? 0.0 : CoreModelNodeLogic.Junction.getJunctionChargeDuration(owner, graph);
        }

        @Override
        public void serializeRoleNBT(CompoundTag tag, Set<CoreModelGraph> visitedGraphs, int depth) {
            tag.putBoolean("isReroute", true);
            if (supplyMode != CoreModelTypes.Supply.NONE) tag.putString("supplyMode", supplyMode.name());
            if (externalSupplyRate > 0.0) tag.putDouble("externalSupplyRate", externalSupplyRate);
            if (externalDrainRate > 0.0) tag.putDouble("externalDrainRate", externalDrainRate);
            if (isBuffer) tag.putBoolean("isBuffer", true);
            if (bufferSize > 0.0) tag.putDouble("bufferSize", bufferSize);
            if (splitMode != CoreModelTypes.SplitMode.PROPORTIONAL) tag.putString("splitMode", splitMode.name());
            if (boundIngredient != null) tag.put("boundIngredient", boundIngredient.serializeNBT());
            if (!linkedSourcePageId.isBlank()) tag.putString("linkedSourcePage", linkedSourcePageId);
            if (!linkedSourceNodeId.isBlank()) tag.putString("linkedSourceNode", linkedSourceNodeId);
            if (!exportTargets.isEmpty()) {
                ListTag list = new ListTag();
                for (CoreModelPorts.CrossPageTarget target : exportTargets) {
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
            supplyMode = readEnum(tag, "supplyMode", CoreModelTypes.Supply.class, supplyMode);
            if (tag.contains("externalSupplyRate")) externalSupplyRate = tag.getDouble("externalSupplyRate");
            if (tag.contains("externalDrainRate")) externalDrainRate = tag.getDouble("externalDrainRate");
            if (tag.contains("isBuffer")) isBuffer = tag.getBoolean("isBuffer");
            if (tag.contains("bufferSize")) bufferSize = tag.getDouble("bufferSize");
            splitMode = readEnum(tag, "splitMode", CoreModelTypes.SplitMode.class, splitMode);
            if (tag.contains("boundIngredient")) boundIngredient = CoreModelRecipe.Stack.deserializeNBT(tag.getCompound("boundIngredient"));
            if (tag.contains("linkedSourcePage")) linkedSourcePageId = tag.getString("linkedSourcePage");
            if (tag.contains("linkedSourceNode")) linkedSourceNodeId = tag.getString("linkedSourceNode");
            if (tag.contains("exportTargets", Tag.TAG_LIST)) {
                exportTargets.clear();
                ListTag list = tag.getList("exportTargets", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    CompoundTag t = list.getCompound(i);
                    String pageId = t.getString("pageId");
                    if (!pageId.isBlank()) {
                        exportTargets.add(new CoreModelPorts.CrossPageTarget(pageId, t.getInt("priority"), t.getDouble("limit")));
                    }
                }
            }
        }

        @Override public CalcSnapshot captureSnapshot(CoreModelGraph graph) { return passiveSnapshot(); }

        @Override
        public Junction copy(Set<CoreModelGraph> visitedGraphs, int depth) {
            Junction cp = new Junction();
            cp.supplyMode = supplyMode;
            cp.externalSupplyRate = Math.max(0.0, externalSupplyRate);
            cp.externalDrainRate = Math.max(0.0, externalDrainRate);
            cp.isBuffer = isBuffer();
            cp.bufferSize = getBufferSize();
            cp.splitMode = getSplitMode();
            cp.boundIngredient = boundIngredient != null ? boundIngredient.copy() : null;
            cp.linkedSourcePageId = linkedSourcePageId;
            cp.linkedSourceNodeId = linkedSourceNodeId;
            cp.allocatedInputRate = allocatedInputRate;
            cp.allocatedExportRate = allocatedExportRate;
            cp.exportTargets.addAll(exportTargets);
            return cp;
        }
    }

    /** A singleblock or multiblock machine: tier, overclock, parallels, addons and machine count. */
    public static class Machine extends Base {
        private ResourceLocation machineIcon;
        private ResourceLocation recipeCategoryId;
        private final List<ResourceLocation> availableWorkstations = new ArrayList<>();

        private double baseDurationTicks;
        private double baseEUt;
        private CoreModelTypes.Voltage recipeTier;
        private CoreModelTypes.Voltage targetTier;
        private double machineCount = 1.0;
        private int parallel = 1;
        private int customParallel = 0;
        private CoreModelTypes.Overclock overclockMode = CoreModelTypes.Overclock.STANDARD;
        private boolean isGenerator = false;
        private double efficiency = 1.0;
        private CoreModelTypes.Energy energyType = null;
        private boolean isMultiblock = false;
        private final List<CoreCatalogAddon> addons = new ArrayList<>();

        private transient CoreModelTypes.Overclock.OverclockResult cachedOverclockResult = null;
        private transient boolean overclockDirty = true;
        private transient CoreMods.Adapter cachedModAdapter = null;
        private transient int cachedTotalParallel = -1;
        private transient double cachedNominalCps = -1.0;
        private transient double cachedSingleMachinePower = -1.0;
        private transient Boolean cachedOperational = null;
        private transient CoreModelGraph cachedOperationalGraph = null;

        public Machine() {
            this(20.0, 0.0, CoreModelTypes.Voltage.ULV);
        }

        public Machine(double baseDurationTicks, double baseEUt, CoreModelTypes.Voltage recipeTier) {
            this.baseDurationTicks = Math.max(0.0, baseDurationTicks);
            this.baseEUt = Math.abs(baseEUt);
            this.recipeTier = recipeTier != null ? recipeTier : CoreModelTypes.Voltage.getTierForVoltage((long) baseEUt);
            this.targetTier = this.recipeTier;
        }

        @Override public Type getRoleType() { return Type.MACHINE; }

        @Override
        public void attach(CoreModelNode owner) {
            this.owner = owner;
            markDirty();
        }

        @Override
        public void detach() {
            this.owner = null;
            markDirty();
        }

        @Override
        public void markDirty() {
            overclockDirty = true;
            cachedOverclockResult = null;
            cachedTotalParallel = -1;
            cachedNominalCps = -1.0;
            cachedSingleMachinePower = -1.0;
            cachedModAdapter = null;
            cachedOperational = null;
            cachedOperationalGraph = null;
        }

        @Override public int getDefaultCardWidth() { return CoreModelNode.DEFAULT_CARD_WIDTH; }
        @Override public int getDefaultCardHeight() { return 0; }
        @Override public boolean isFixedSize() { return false; }

        public ResourceLocation getMachineIcon() { return machineIcon; }

        public void setMachineIcon(ResourceLocation machineIcon) {
            if (Objects.equals(this.machineIcon, machineIcon)) return;
            cachedModAdapter = null;
            ResourceLocation oldIcon = this.machineIcon;
            this.machineIcon = machineIcon;
            if (owner != null) CoreMods.getAdapterForNode(owner).onMachineIconChanged(owner, oldIcon, machineIcon);
            markDirty();
        }

        public ResourceLocation getRecipeCategoryId() { return recipeCategoryId; }

        public void setRecipeCategoryId(ResourceLocation recipeCategoryId) {
            if (Objects.equals(this.recipeCategoryId, recipeCategoryId)) return;
            this.recipeCategoryId = recipeCategoryId;
            availableWorkstations.clear();
            markDirty();
        }

        /** The machines the recipe category's capability lists, or none without a category. */
        private List<ResourceLocation> capabilityWorkstations() {
            if (recipeCategoryId == null) return List.of();
            List<ResourceLocation> ws = CoreCatalogCapabilities.getInstance().getCapability(recipeCategoryId).availableWorkstations();
            return ws != null ? ws : List.of();
        }

        public List<ResourceLocation> getAvailableWorkstations() {
            if (availableWorkstations.isEmpty()) {
                for (ResourceLocation ws : capabilityWorkstations()) {
                    if (ws != null && !availableWorkstations.contains(ws)) availableWorkstations.add(ws);
                }
            }
            return availableWorkstations;
        }

        public void setAvailableWorkstations(List<ResourceLocation> availableWorkstations) {
            this.availableWorkstations.clear();
            if (availableWorkstations != null) this.availableWorkstations.addAll(availableWorkstations);
        }

        public double getBaseDurationTicks() { return baseDurationTicks; }
        public void setBaseDurationTicks(double baseDurationTicks) { this.baseDurationTicks = Math.max(0.0, baseDurationTicks); markDirty(); }

        public double getBaseEUt() { return baseEUt; }
        public void setBaseEUt(double baseEUt) { this.baseEUt = Math.abs(baseEUt); markDirty(); }

        public CoreModelTypes.Voltage getRecipeTier() { return recipeTier; }
        public void setRecipeTier(CoreModelTypes.Voltage recipeTier) {
            this.recipeTier = Objects.requireNonNullElse(recipeTier, CoreModelTypes.Voltage.ULV);
            markDirty();
        }

        public CoreModelTypes.Voltage getTargetTier() { return targetTier; }

        public void setTargetTier(CoreModelTypes.Voltage targetTier) {
            if (owner != null) {
                this.targetTier = CoreMods.getAdapterForNode(owner).sanitizeTargetTier(owner, targetTier);
                sanitizeTargetTierWorkstation();
                if (owner.isTurbine()) owner.autoCalculateTurbineParallel();
            } else {
                this.targetTier = targetTier;
            }
            markDirty();
        }

        private void sanitizeTargetTierWorkstation() {
            if (isMultiblock || owner.isLargeTurbine()) return;
            if (owner.getSteamMode() != null && owner.getSteamMode().isSteam()) return;
            if (machineIcon != null && CoreCatalogMultiblocks.isMultiblock(machineIcon)) return;
            ResourceLocation ws = owner.getWorkstationForTier(targetTier);
            if (ws != null) setMachineIcon(ws);
        }

        public double getMachineCount() { return machineCount; }
        public void setMachineCount(double machineCount) { this.machineCount = Math.max(0.01, machineCount); markDirty(); }

        public int getParallel() { return parallel; }
        public void setParallel(int parallel) { this.parallel = Math.max(1, parallel); markDirty(); }

        public int getCustomParallel() { return customParallel; }
        public void setCustomParallel(int customParallel) { this.customParallel = Math.max(0, customParallel); markDirty(); }

        public CoreModelTypes.Overclock getOverclockMode() { return overclockMode; }
        public void setOverclockMode(CoreModelTypes.Overclock overclockMode) {
            this.overclockMode = Objects.requireNonNullElse(overclockMode, CoreModelTypes.Overclock.STANDARD);
            markDirty();
        }

        public boolean isGenerator() {
            return isGenerator && !CoreCatalogMultiblocks.isCoilMultiblock(machineIcon)
                    && !CoreCatalogMultiblocks.isCoilRecipeCategory(recipeCategoryId);
        }
        public void setGenerator(boolean generator) { isGenerator = generator; markDirty(); }

        public double getEfficiency() { return efficiency; }
        public void setEfficiency(double efficiency) { this.efficiency = Math.max(0.0, Math.min(1.0, efficiency)); }

        public CoreModelTypes.Energy getEnergyType() {
            if (energyType != null) return energyType;
            return owner != null ? CoreMods.getAdapterForNode(owner).getEnergyType(owner) : CoreModelTypes.Energy.ELECTRIC_EU;
        }

        public CoreModelTypes.Energy getEnergyTypeOverride() { return energyType; }
        public void setEnergyType(CoreModelTypes.Energy energyType) { this.energyType = energyType; markDirty(); }

        public boolean isMultiblock() { return isMultiblock; }

        public void setMultiblock(boolean multiblock) {
            if (isMultiblock == multiblock) return;
            isMultiblock = multiblock;
            if (owner != null) CoreModelNodeLogic.Multiblock.configureMultiblock(owner, multiblock);
            markDirty();
        }

        public List<CoreCatalogAddon> getAddons() { return addons; }

        public void addAddon(CoreCatalogAddon addon) {
            if (owner != null) {
                CoreModelNodeLogic.Addons.addAddon(owner, addons, addon);
            } else if (addon != null) {
                addons.add(addon);
            }
            markDirty();
        }

        public void removeSingleAddon(String addonId) {
            if (owner != null) {
                CoreModelNodeLogic.Addons.removeSingleAddon(owner, addons, addonId);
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
            boolean removed = CoreModelNodeLogic.Addons.removeOneAddon(addons, addonId);
            if (removed) markDirty();
            return removed;
        }

        public void clearAddons() { addons.clear(); markDirty(); }

        public double getCombinedDurationMultiplier() { return CoreModelNodeLogic.Addons.getCombinedDurationMultiplier(addons); }
        public double getCombinedEutMultiplier() { return CoreModelNodeLogic.Addons.getCombinedEutMultiplier(addons); }
        public int getCombinedParallelMultiplier() { return CoreModelNodeLogic.Addons.getCombinedParallelMultiplier(addons); }
        public boolean hasPowerConstantAddon() { return CoreModelNodeLogic.Addons.hasPowerConstantAddon(addons); }

        public CoreMods.Adapter getCachedModAdapter() { return cachedModAdapter; }
        public void setCachedModAdapter(CoreMods.Adapter adapter) { cachedModAdapter = adapter; }
        public void invalidateModAdapterCache() { cachedModAdapter = null; }

        public boolean hasValidReflector() {
            return owner == null || CoreModelNodeLogic.Reflector.hasValidReflector(owner.getProperties(), addons);
        }

        @Override
        public boolean isOperational(CoreModelGraph graph) {
            if (owner == null) return true;
            if (cachedOperational != null) {
                if (!cachedOperational) return false;
                if (graph == null || cachedOperationalGraph == graph) return true;
            }
            if (!hasValidReflector()) {
                cachedOperational = false;
                cachedOperationalGraph = null;
                return false;
            }
            boolean op = CoreMods.getAdapterForNode(owner).validateNode(owner, graph, null);
            if (graph != null || !op) {
                cachedOperational = op;
                cachedOperationalGraph = graph;
            }
            return op;
        }

        @Override
        public double getSingleMachinePower() {
            if (owner == null) return 0.0;
            if (cachedSingleMachinePower < 0.0) cachedSingleMachinePower = CoreModelNodeLogic.Performance.computeSingleMachinePower(owner);
            return cachedSingleMachinePower;
        }

        @Override
        public double getTotalPower() {
            return owner == null ? 0.0 : CoreModelNodeLogic.Performance.computeTotalEUt(owner);
        }

        public CoreModelTypes.Overclock.OverclockResult getOverclockResult() {
            if (overclockDirty || cachedOverclockResult == null) {
                cachedOverclockResult = owner != null
                        ? CoreModelNodeLogic.Performance.computeOverclockResult(owner)
                        : new CoreModelTypes.Overclock.OverclockResult(baseDurationTicks, baseEUt, 1.0, 0);
                overclockDirty = false;
            }
            return cachedOverclockResult;
        }

        @Override
        public double getEffectiveDurationSeconds() { return getOverclockResult().durationTicks() / 20.0; }

        public int getTotalParallel() {
            if (owner != null && owner.isMultiblock() && (customParallel <= 1 || CoreModelNodeLogic.Addons.getCombinedParallelMultiplier(owner.getAddons()) > 1)) {
                customParallel = 0;
            }
            if (customParallel > 0) return customParallel;
            if (cachedTotalParallel < 1 && owner != null) cachedTotalParallel = CoreModelNodeLogic.Performance.computeTotalParallel(owner);
            return cachedTotalParallel > 0 ? cachedTotalParallel : 1;
        }

        public double getNominalCyclesPerSecond() {
            if (owner == null) return 0.0;
            if (cachedNominalCps < 0.0) cachedNominalCps = CoreModelNodeLogic.Performance.computeNominalCps(owner);
            return cachedNominalCps;
        }

        @Override
        public double getCyclesPerSecond() { return isOperational(null) ? getNominalCyclesPerSecond() : 0.0; }

        @Override
        public void serializeRoleNBT(CompoundTag tag, Set<CoreModelGraph> visitedGraphs, int depth) {
            if (machineIcon != null) tag.putString("icon", machineIcon.toString());
            if (baseDurationTicks != 0.0) tag.putDouble("baseDuration", baseDurationTicks);
            if (baseEUt != 0.0) tag.putDouble("baseEUt", baseEUt);
            tag.putString("recipeTier", recipeTier.name());
            if (targetTier != null && targetTier != recipeTier) tag.putString("targetTier", targetTier.name());
            if (Math.abs(machineCount - 1.0) > 0.0001) tag.putDouble("machineCount", machineCount);
            if (parallel > 1) tag.putInt("parallel", parallel);
            if (customParallel > 0) tag.putInt("customParallel", customParallel);
            tag.putString("overclockMode", overclockMode.name());
            if (isGenerator) tag.putBoolean("isGenerator", true);
            if (isMultiblock) tag.putBoolean("isMultiblock", true);
            if (energyType != null) tag.putString("energyType", energyType.name());
            if (recipeCategoryId != null) tag.putString("recipeCategoryId", recipeCategoryId.toString());
            if (!addons.isEmpty()) {
                ListTag addonList = new ListTag();
                for (CoreCatalogAddon a : addons) addonList.add(a.serializeNBT());
                tag.put("addons", addonList);
            }
            // Workstations are only saved when they differ from what the recipe category already gives.
            if (!availableWorkstations.isEmpty() && !availableWorkstations.equals(capabilityWorkstations())) {
                writeStrings(tag, "workstations", availableWorkstations.stream().map(ResourceLocation::toString).toList());
            }
        }

        @Override
        public void deserializeRoleNBT(CompoundTag tag) {
            if (tag.contains("icon")) machineIcon = ResourceLocation.tryParse(tag.getString("icon"));
            if (tag.contains("baseDuration")) baseDurationTicks = tag.getDouble("baseDuration");
            if (tag.contains("baseEUt")) baseEUt = tag.getDouble("baseEUt");
            recipeTier = readEnum(tag, "recipeTier", CoreModelTypes.Voltage.class, recipeTier);
            if (recipeTier == null) recipeTier = CoreModelTypes.Voltage.getTierForVoltage((long) baseEUt);
            targetTier = tag.contains("targetTier") ? readEnum(tag, "targetTier", CoreModelTypes.Voltage.class, targetTier) : recipeTier;
            if (tag.contains("machineCount")) {
                double count = tag.getDouble("machineCount");
                machineCount = Double.isFinite(count) ? Math.max(0.01, count) : 1.0;
            }
            if (tag.contains("parallel")) parallel = Math.max(1, tag.getInt("parallel"));
            if (tag.contains("customParallel")) customParallel = Math.max(0, tag.getInt("customParallel"));
            overclockMode = readEnum(tag, "overclockMode", CoreModelTypes.Overclock.class, overclockMode);
            if (tag.contains("isGenerator")) isGenerator = tag.getBoolean("isGenerator");
            if (tag.contains("isMultiblock")) isMultiblock = tag.getBoolean("isMultiblock");
            energyType = readEnum(tag, "energyType", CoreModelTypes.Energy.class, energyType);
            if (tag.contains("recipeCategoryId")) recipeCategoryId = ResourceLocation.tryParse(tag.getString("recipeCategoryId"));
            if (tag.contains("workstations")) {
                ListTag wsList = tag.getList("workstations", Tag.TAG_STRING);
                availableWorkstations.clear();
                for (int i = 0; i < wsList.size(); i++) {
                    ResourceLocation ws = ResourceLocation.tryParse(wsList.getString(i));
                    if (ws != null) availableWorkstations.add(ws);
                }
            } else if (!capabilityWorkstations().isEmpty()) {
                availableWorkstations.clear();
                availableWorkstations.addAll(capabilityWorkstations());
            }
            if (tag.contains("addons")) {
                addons.clear();
                ListTag addonList = tag.getList("addons", Tag.TAG_COMPOUND);
                for (int i = 0; i < addonList.size(); i++) {
                    CoreCatalogAddon a = CoreCatalogAddon.deserializeNBT(addonList.getCompound(i));
                    if (a != null) addons.add(a);
                }
            }
            markDirty();
        }

        @Override
        public CalcSnapshot captureSnapshot(CoreModelGraph graph) {
            if (owner == null) return CalcSnapshot.EMPTY;
            boolean op = isOperational(graph);
            double nomCps = getNominalCyclesPerSecond();
            double singlePower = getSingleMachinePower();
            double totPower = op ? getTotalPower() : 0.0;
            double durSec = getEffectiveDurationSeconds();
            int totPar = getTotalParallel();
            return workingSnapshot(graph, op, nomCps, efficiency, singlePower, totPower, durSec, totPar, getEnergyType());
        }

        @Override
        public Machine copy(Set<CoreModelGraph> visitedGraphs, int depth) {
            Machine cp = new Machine(baseDurationTicks, baseEUt, recipeTier);
            cp.machineIcon = machineIcon;
            cp.recipeCategoryId = recipeCategoryId;
            cp.availableWorkstations.addAll(availableWorkstations);
            cp.targetTier = targetTier;
            cp.machineCount = machineCount;
            cp.parallel = parallel;
            cp.customParallel = customParallel;
            cp.overclockMode = overclockMode;
            cp.isGenerator = isGenerator;
            cp.efficiency = efficiency;
            cp.energyType = energyType;
            cp.isMultiblock = isMultiblock;
            for (CoreCatalogAddon addon : addons) {
                if (addon != null) cp.addons.add(addon.copy());
            }
            cp.markDirty();
            return cp;
        }
    }

    /** A module: a card that stands for a whole sub-page, with summed power and boundary pins as its slots. */
    public static class SubPage extends Base {
        private String subPageId = "";
        private CoreModelGraph subGraph = null;
        private final List<String> inputPinNodeIds = new ArrayList<>();
        private final List<String> outputPinNodeIds = new ArrayList<>();
        private int containedMachineCount = 0;
        private double scaleMultiplier = 1.0;
        private double efficiency = 1.0;
        private double baseEUt = 0.0;
        private double baseDurationTicks = 20.0;
        private CoreModelTypes.Voltage targetTier = CoreModelTypes.Voltage.LV;
        private boolean isGenerator = false;
        private CoreModelTypes.Energy energyType = CoreModelTypes.Energy.ELECTRIC_EU;
        private final CoreModelNodeLogic.PortOrigins portOriginManager = new CoreModelNodeLogic.PortOrigins();

        public SubPage() {}

        public SubPage(String subPageId) { setSubPageId(subPageId); }

        @Override public Type getRoleType() { return Type.MODULE; }
        @Override public double getSingleMachinePower() { return baseEUt; }
        @Override public double getTotalPower() { return baseEUt * scaleMultiplier; }
        @Override public double getEffectiveDurationSeconds() { return baseDurationTicks / 20.0; }
        @Override public double getCyclesPerSecond() { return baseDurationTicks > 0.0 ? (20.0 / baseDurationTicks) * scaleMultiplier : 1.0; }
        @Override public int getDefaultCardWidth() { return CoreModelNode.DEFAULT_CARD_WIDTH; }
        @Override public int getDefaultCardHeight() { return 0; }
        @Override public boolean isFixedSize() { return false; }

        public String getSubPageId() { return subPageId; }
        public void setSubPageId(String subPageId) { this.subPageId = subPageId != null ? subPageId : ""; }

        public CoreModelGraph getSubGraph() { return subGraph; }
        public void setSubGraph(CoreModelGraph subGraph) { this.subGraph = subGraph; }

        public List<String> getInputPinNodeIds() { return inputPinNodeIds; }
        public List<String> getOutputPinNodeIds() { return outputPinNodeIds; }

        public int getContainedMachineCount() { return containedMachineCount; }
        public void setContainedMachineCount(int count) { containedMachineCount = Math.max(0, count); }

        public double getScaleMultiplier() { return scaleMultiplier; }
        public void setScaleMultiplier(double scale) { scaleMultiplier = Math.max(0.01, scale); }

        public CoreModelNodeLogic.PortOrigins getPortOriginManager() { return portOriginManager; }

        public double getBaseEUt() { return baseEUt; }
        public void setBaseEUt(double baseEUt) { this.baseEUt = Math.max(0.0, baseEUt); }

        public double getBaseDurationTicks() { return baseDurationTicks; }
        public void setBaseDurationTicks(double baseDurationTicks) { this.baseDurationTicks = Math.max(1.0, baseDurationTicks); }

        public double getEfficiency() { return efficiency; }
        public void setEfficiency(double efficiency) { this.efficiency = Math.max(0.0, Math.min(1.0, efficiency)); }

        public CoreModelTypes.Voltage getTargetTier() { return targetTier; }
        public void setTargetTier(CoreModelTypes.Voltage tier) { targetTier = Objects.requireNonNullElse(tier, CoreModelTypes.Voltage.LV); }

        public boolean isGenerator() { return isGenerator; }
        public void setGenerator(boolean generator) { isGenerator = generator; }

        public CoreModelTypes.Energy getEnergyType() { return energyType; }
        public void setEnergyType(CoreModelTypes.Energy energyType) {
            this.energyType = Objects.requireNonNullElse(energyType, CoreModelTypes.Energy.ELECTRIC_EU);
        }

        @Override
        public void serializeRoleNBT(CompoundTag tag, Set<CoreModelGraph> visitedGraphs, int depth) {
            tag.putBoolean("isModule", true);
            if (!subPageId.isEmpty()) tag.putString("subPageId", subPageId);
            if (containedMachineCount > 0) tag.putInt("containedMachineCount", containedMachineCount);
            if (Math.abs(scaleMultiplier - 1.0) > 0.001) {
                tag.putDouble("scaleMultiplier", scaleMultiplier);
                tag.putDouble("machineCount", scaleMultiplier);
            }
            if (baseEUt != 0.0) tag.putDouble("baseEUt", baseEUt);
            if (baseDurationTicks != 20.0) tag.putDouble("baseDuration", baseDurationTicks);
            if (isGenerator) tag.putBoolean("isGenerator", true);
            tag.putString("targetTier", targetTier.name());
            if (energyType != CoreModelTypes.Energy.ELECTRIC_EU) tag.putString("energyType", energyType.name());
            writeStrings(tag, "inputPinNodeIds", inputPinNodeIds);
            writeStrings(tag, "outputPinNodeIds", outputPinNodeIds);
            portOriginManager.serialize(tag);
            if (subGraph != null && depth < 16 && (visitedGraphs == null || visitedGraphs.add(subGraph))) {
                tag.put("subGraph", subGraph.serializeNBT(0, 0, 1.0, visitedGraphs, depth + 1));
            }
        }

        @Override
        public void deserializeRoleNBT(CompoundTag tag) {
            if (tag.contains("subPageId")) subPageId = tag.getString("subPageId");
            if (tag.contains("containedMachineCount")) containedMachineCount = tag.getInt("containedMachineCount");
            if (tag.contains("scaleMultiplier")) {
                scaleMultiplier = tag.getDouble("scaleMultiplier");
            } else if (tag.contains("machineCount")) {
                scaleMultiplier = tag.getDouble("machineCount");
            }
            if (tag.contains("baseEUt")) baseEUt = tag.getDouble("baseEUt");
            if (tag.contains("baseDuration")) baseDurationTicks = tag.getDouble("baseDuration");
            if (tag.contains("isGenerator")) isGenerator = tag.getBoolean("isGenerator");
            targetTier = readEnum(tag, "targetTier", CoreModelTypes.Voltage.class, targetTier);
            energyType = readEnum(tag, "energyType", CoreModelTypes.Energy.class, energyType);
            readStrings(tag, "inputPinNodeIds", inputPinNodeIds);
            readStrings(tag, "outputPinNodeIds", outputPinNodeIds);
            portOriginManager.deserialize(tag);
            if (tag.contains("subGraph")) subGraph = CoreModelGraph.deserializeNBT(tag.getCompound("subGraph"));
        }

        @Override
        public CalcSnapshot captureSnapshot(CoreModelGraph graph) {
            if (owner == null) return CalcSnapshot.EMPTY;
            boolean op = isOperational(graph);
            double cps = getCyclesPerSecond();
            double eff = owner.getEfficiency();
            double totPower = op ? getTotalPower() : 0.0;
            return workingSnapshot(graph, op, cps, eff, getSingleMachinePower(), totPower, getEffectiveDurationSeconds(), 1, energyType);
        }

        @Override
        public SubPage copy(Set<CoreModelGraph> visitedGraphs, int depth) {
            SubPage cp = new SubPage(subPageId);
            cp.containedMachineCount = containedMachineCount;
            cp.scaleMultiplier = scaleMultiplier;
            cp.efficiency = efficiency;
            cp.baseEUt = baseEUt;
            cp.baseDurationTicks = baseDurationTicks;
            cp.targetTier = targetTier;
            cp.isGenerator = isGenerator;
            cp.energyType = energyType;
            cp.inputPinNodeIds.addAll(inputPinNodeIds);
            cp.outputPinNodeIds.addAll(outputPinNodeIds);
            cp.portOriginManager.copyFrom(portOriginManager);
            if (subGraph != null && depth < 10) {
                Set<CoreModelGraph> visited = Collections.newSetFromMap(new IdentityHashMap<>());
                if (visitedGraphs != null) visited.addAll(visitedGraphs);
                cp.subGraph = subGraph.copy(visited, depth + 1);
            }
            return cp;
        }
    }

    /** Immutable snapshot of a node's worked-out throughput, power, duration and slot rates, for drawing. */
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
        CoreModelTypes.Energy energyType,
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
            CoreModelTypes.Energy.ELECTRIC_EU, true, false, List.of(),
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

    /** The roles a {@link CoreModelNode} can take. */
    public enum Type {
        MACHINE,
        MODULE,
        JUNCTION,
        BOUNDARY_PIN
    }
}
