package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreModelNode.PortOrigin;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class CoreModelNodeLogic {
    private CoreModelNodeLogic() {}

    /**
     * Encapsulates machine addon mutation, adapter lifecycle delegation, and aggregate multipliers.
     */
    public static final class Addons {

        private Addons() {}

        public static void addAddon(CoreModelNode node, List<CoreCatalogAddon> addons, CoreCatalogAddon addon) {
            if (addon == null) return;
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null) {
                if (!adapter.canInstallAddon(node, addon)) {
                    return;
                }
                adapter.onAddonInstalled(node, addon);
            } else {
                addons.add(addon);
            }
            syncCompoundGroupIfApplicable(node);
        }

        public static void removeSingleAddon(CoreModelNode node, List<CoreCatalogAddon> addons, String addonId) {
            if (addonId == null) return;
            for (int i = 0; i < addons.size(); i++) {
                if (addons.get(i).getId().equals(addonId)) {
                    CoreCatalogAddon removed = addons.remove(i);
                    CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
                    if (adapter != null) {
                        adapter.onAddonRemoved(node, removed);
                    }
                    syncCompoundGroupIfApplicable(node);
                    break;
                }
            }
        }

        private static void syncCompoundGroupIfApplicable(CoreModelNode node) {
            if (node != null && node.isCompoundNode() && node.getParentGraph() != null) {
                node.getParentGraph().syncCompoundParameters(node);
            }
        }

        public static boolean removeOneAddon(List<CoreCatalogAddon> addons, String addonId) {
            if (addonId == null) return false;
            for (int i = 0; i < addons.size(); i++) {
                if (addons.get(i).getId().equals(addonId)) {
                    addons.remove(i);
                    return true;
                }
            }
            return false;
        }

        public static double getCombinedDurationMultiplier(List<CoreCatalogAddon> addons) {
            double mult = 1.0;
            for (int i = 0; i < addons.size(); i++) {
                CoreCatalogAddon a = addons.get(i);
                if (isDuplicateTrait(addons, i, a)) continue;
                mult *= a.getDurationMultiplier();
            }
            return mult;
        }

        public static double getCombinedEutMultiplier(List<CoreCatalogAddon> addons) {
            double mult = 1.0;
            for (int i = 0; i < addons.size(); i++) {
                CoreCatalogAddon a = addons.get(i);
                if (isDuplicateTrait(addons, i, a)) continue;
                mult *= a.getEutMultiplier();
            }
            return mult;
        }

        public static int getCombinedParallelMultiplier(List<CoreCatalogAddon> addons) {
            int mult = 1;
            for (int i = 0; i < addons.size(); i++) {
                CoreCatalogAddon a = addons.get(i);
                if (isDuplicateTrait(addons, i, a)) continue;
                mult *= a.getParallelMultiplier();
            }
            return mult;
        }

        public static int getPowerConsumingParallelMultiplier(List<CoreCatalogAddon> addons) {
            int mult = 1;
            for (int i = 0; i < addons.size(); i++) {
                CoreCatalogAddon a = addons.get(i);
                if (isDuplicateTrait(addons, i, a)) continue;
                if (!a.isPowerConstant()) {
                    mult *= a.getParallelMultiplier();
                }
            }
            return mult;
        }

        public static int getPowerConstantParallelMultiplier(List<CoreCatalogAddon> addons) {
            if (addons == null || addons.isEmpty()) return 1;
            int mult = 1;
            for (int i = 0; i < addons.size(); i++) {
                CoreCatalogAddon a = addons.get(i);
                if (isDuplicateTrait(addons, i, a)) continue;
                if (a.isPowerConstant() && a.getParallelMultiplier() > 1) {
                    mult *= a.getParallelMultiplier();
                }
            }
            return mult;
        }

        private static boolean isDuplicateTrait(List<CoreCatalogAddon> addons, int index, CoreCatalogAddon addon) {
            if (addon == null || addon.getCategory() != CoreCatalogAddon.Category.MULTIBLOCK_TRAIT) {
                return false;
            }
            String id = addon.getId();
            if (id == null) return false;
            for (int j = 0; j < index; j++) {
                CoreCatalogAddon prev = addons.get(j);
                if (prev != null && id.equals(prev.getId())) {
                    return true;
                }
            }
            return false;
        }

        public static boolean hasPowerConstantAddon(List<CoreCatalogAddon> addons) {
            for (CoreCatalogAddon a : addons) {
                if (a.isPowerConstant()) return true;
            }
            return false;
        }
    }

    /**
     * Helper providing typed property access for hardware parameters: rotor, boiler, fusion, and kinetic settings.
     */
    public static final class HardwareProps {

        private HardwareProps() {}

        public static int getRpm(CoreModelProps.Store properties) {
            int cur = properties.getById("kinetic_rpm", 32);
            return cur > 0 ? cur : 32;
        }

        public static void setRpm(CoreModelNode node, CoreModelProps.Store properties, int rpm) {
            int old = properties.getById("kinetic_rpm", 32);
            int val = Math.max(1, Math.min(256, rpm));
            if (old != val) {
                properties.setById("kinetic_rpm", val);
                node.markOverclockDirty();
            }
        }

        public static int getRotorEfficiency(CoreModelProps.Store properties) {
            return properties.getById("rotor_efficiency", 100);
        }

        public static void setRotorEfficiency(CoreModelProps.Store properties, int rotorEfficiency) {
            properties.setById("rotor_efficiency", Math.max(1, Math.min(100000, rotorEfficiency)));
        }

        public static int getRotorPower(CoreModelProps.Store properties) {
            return properties.getById("rotor_power", 100);
        }

        public static void setRotorPower(CoreModelProps.Store properties, int rotorPower) {
            properties.setById("rotor_power", Math.max(1, Math.min(1000000, rotorPower)));
        }

        public static String getRotorName(CoreModelProps.Store properties) {
            return properties.getById("rotor_name", "Standard (100%)");
        }

        public static void setRotorName(CoreModelProps.Store properties, String rotorName) {
            properties.setById("rotor_name", rotorName != null ? rotorName : "Standard (100%)");
        }

        public static int getRecipeTemperature(CoreModelProps.Store properties) {
            return properties.getById("ebf_temperature", 0);
        }

        public static void setRecipeTemperature(CoreModelProps.Store properties, int recipeTemperature) {
            properties.setById("ebf_temperature", Math.max(0, recipeTemperature));
        }

        public static int getBoilerThrottle(CoreModelProps.Store properties) {
            int t = properties.getById("boiler_throttle", 100);
            return Math.max(25, Math.min(100, t));
        }

        public static void setBoilerThrottle(CoreModelProps.Store properties, int throttle) {
            properties.setById("boiler_throttle", Math.max(25, Math.min(100, throttle)));
        }

        public static long getEuToStart(CoreModelProps.Store properties) {
            return properties.getById("fusion_start_eu", 0L);
        }

        public static void setEuToStart(CoreModelNode node, CoreModelProps.Store properties, long euToStart) {
            properties.setById("fusion_start_eu", Math.max(0L, euToStart));
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            node.setTargetTier(adapter.sanitizeTargetTier(node, node.getTargetTier()));
        }
    }

    /**
     * Reconciles hardware addons, voltage tiers, and parallel capacities during machine or recipe transitions.
     * <p>
     * Ensures idempotent transitions, notifies mod adapters of lifecycle changes, and clamps specifications safely.
     */
    public static final class HardwareSync {

        private HardwareSync() {}

        public static void reconcileForRecipe(CoreModelNode node, CoreModelNode template) {
            if (node == null || template == null) return;

            ResourceLocation oldIcon = node.getMachineIcon();
            CoreMods.Adapter oldAdapter = CoreMods.getAdapterForNode(node);

            boolean compatible = isWorkstationCompatible(node, template);
            if (!compatible) {
                node.setMachineIcon(template.getMachineIcon());
                node.setMultiblock(template.isMultiblock());
            }

            updateWorkstations(node, template);
            clampVoltageTier(node);
            triggerAdapterTransition(node, oldAdapter, oldIcon);
            purgeIncompatibleAddons(node);
            clampParallel(node);

            node.markOverclockDirty();
            node.markOperationalDirty();
            if (node.isCompoundNode() && node.getParentGraph() != null) {
                node.getParentGraph().syncCompoundParameters(node);
            }
        }

        public static void reconcileForMachine(CoreModelNode node, ResourceLocation newWs) {
            if (node == null || newWs == null) return;

            ResourceLocation oldIcon = node.getMachineIcon();
            CoreMods.Adapter oldAdapter = CoreMods.getAdapterForNode(node);

            boolean nextMb = Workstations.isMultiblockWorkstation(newWs);
            node.setMachineIcon(newWs);
            node.setMultiblock(nextMb);

            triggerAdapterTransition(node, oldAdapter, oldIcon);
            purgeIncompatibleAddons(node);
            clampParallel(node);

            node.markOverclockDirty();
            node.markOperationalDirty();
            if (node.isCompoundNode() && node.getParentGraph() != null) {
                node.getParentGraph().syncCompoundParameters(node);
            }
        }

        public static boolean isWorkstationCompatible(CoreModelNode node, CoreModelNode template) {
            ResourceLocation current = node.getMachineIcon();
            if (current == null) return false;

            List<ResourceLocation> templateWs = template.getAvailableWorkstations();
            if (templateWs != null && templateWs.contains(current)) {
                return true;
            }
            return Objects.equals(current, template.getMachineIcon());
        }

        private static void updateWorkstations(CoreModelNode node, CoreModelNode template) {
            List<ResourceLocation> newWs = new ArrayList<>(template.getAvailableWorkstations());
            if (newWs.isEmpty() && template.getMachineIcon() != null) {
                newWs.add(template.getMachineIcon());
            }
            if (node.getMachineIcon() != null && !newWs.contains(node.getMachineIcon())) {
                newWs.add(node.getMachineIcon());
            }
            node.setAvailableWorkstations(newWs);
        }

        private static void clampVoltageTier(CoreModelNode node) {
            CoreModelTypes.Voltage recipeTier = node.getRecipeTier();
            if (recipeTier == null) return;

            CoreModelTypes.Voltage targetTier = node.getTargetTier();
            if (targetTier == null || targetTier.ordinal() < recipeTier.ordinal()) {
                node.setTargetTier(recipeTier);
            }

            if (!node.isMultiblock()) {
                ResourceLocation tierWs = Workstations.getWorkstationForTier(node, node.getTargetTier());
                if (tierWs != null) {
                    node.setMachineIcon(tierWs);
                }
            }
        }

        private static void triggerAdapterTransition(CoreModelNode node, CoreMods.Adapter oldAdapter, ResourceLocation oldIcon) {
            CoreMods.Adapter newAdapter = CoreMods.getAdapterForNode(node);
            if (oldAdapter != null && oldAdapter != newAdapter) {
                oldAdapter.onDetach(node);
                if (newAdapter != null) {
                    newAdapter.onAttach(node);
                }
            }
            if (newAdapter != null) {
                newAdapter.onMachineIconChanged(node, oldIcon, node.getMachineIcon());
            }
        }

        public static void purgeIncompatibleAddons(CoreModelNode node) {
            if (node == null || node.getAddons().isEmpty()) return;

            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            List<CoreCatalogAddon> currentAddons = new ArrayList<>(node.getAddons());

            for (CoreCatalogAddon addon : currentAddons) {
                if (isAddonCompatible(node, addon, adapter)) continue;
                node.getAddons().remove(addon);
                if (adapter != null) {
                    adapter.onAddonRemoved(node, addon);
                }
                cleanupAddonState(node, addon);
            }
        }

        private static boolean isAddonCompatible(CoreModelNode node, CoreCatalogAddon addon, CoreMods.Adapter adapter) {
            if (addon == null) return false;
            if (addon.getCategory() == CoreCatalogAddon.Category.CUSTOM) return true;

            if (addon.getCategory() == CoreCatalogAddon.Category.COIL && (!node.isMultiblock() || !isCoilAddonValid(node))) {
                return false;
            }

            if (adapter != null) {
                return adapter.isAddonCompatible(node, addon) && adapter.canInstallAddon(node, addon);
            }
            return true;
        }

        private static boolean isCoilAddonValid(CoreModelNode node) {
            if (!node.canUseCoils()) return false;
            ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
            if (mbId == null) return true;
            var def = CoreCatalogParts.Structures.getStructure(mbId);
            if (def != null && def.coilSlotCount() == 0 && !CoreCatalogMultiblocks.isCoilMultiblock(mbId)) {
                return false;
            }
            return true;
        }

        private static void cleanupAddonState(CoreModelNode node, CoreCatalogAddon addon) {
            if (addon.getCategory() == CoreCatalogAddon.Category.ROTOR) {
                node.setRotorEfficiency(100);
                node.setRotorPower(100);
                node.setRotorName(null);
            }
        }

        public static void clampParallel(CoreModelNode node) {
            if (node == null) return;

            if (!node.isMultiblock()) {
                node.setParallel(1);
                node.setCustomParallel(0);
                return;
            }

            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null && adapter.isCombustionMachine(node)) {
                node.setParallel(1);
                node.setCustomParallel(0);
                return;
            }

            if (node.isTurbine()) {
                node.autoCalculateTurbineParallel();
                return;
            }

            int parallelFromAddons = Addons.getCombinedParallelMultiplier(node.getAddons());
            if (parallelFromAddons > 1 && node.getCustomParallel() <= 1) {
                node.setCustomParallel(0);
            }
            if (node.getCustomParallel() > 0) {
                node.setParallel(Math.max(1, node.getCustomParallel()));
                return;
            }

            int defaultPar = adapter != null ? adapter.getDefaultParallel(node) : CoreCatalogMultiblocks.getDefaultParallel(node);
            node.setParallel(Math.max(1, defaultPar));
        }
    }

    /**
     * Helper providing junction charging and reroute binding calculations.
     */
    public static final class Junction {

        private Junction() {}

        public static void bindRerouteIngredient(CoreModelNode node, CoreModelRecipe.Stack stack) {
            if (node == null || !node.isReroute() || stack == null) return;
            node.getInputs().clear();
            node.getOutputs().clear();
            node.getInputs().add(stack.copy());
            node.getOutputs().add(stack.copy());
            if (!node.hasCustomName()) {
                node.setName(stack.getDisplayName());
            }
            if (stack.getAmount() > 0.0) {
                node.setTargetBatchAmount(stack.getAmount());
            }
            CoreModelRecipe.Spec junctionSpec = new CoreModelRecipe.Spec(
                    node.getId(),
                    node.getRecipeCategoryId(),
                    0.0,
                    0.0,
                    java.util.List.of(stack.copy()),
                    java.util.List.of(stack.copy())
            );
            node.setBaseSpecOnly(junctionSpec);
        }

        public static void unbindRerouteIngredient(CoreModelNode node) {
            if (node == null || !node.isReroute()) return;
            node.getInputs().clear();
            node.getOutputs().clear();
            if (!node.hasCustomName()) {
                node.setName("Reroute");
            }
            node.setBaseSpecOnly(null);
        }

        public static double getJunctionChargeDuration(CoreModelNode node, CoreModelGraph graph) {
            if (node == null || !node.isJunctionBuffer() || graph == null) return 0.0;
            double bufferSize = node.getJunctionBufferSize();
            if (bufferSize <= 0.0001) return 0.0;
            var stats = graph.getInputPortStats(node, 0);
            double inRate = (stats != null && stats.isConnected()) ? stats.connectedRate() : 0.0;
            if (inRate <= 0.0001 && node.isExternalSupply()) {
                inRate = node.getExternalSupplyRate();
            }
            return inRate > 0.0001 ? bufferSize / inRate : 0.0;
        }
    }

    /**
     * Encapsulates multiblock transitions, hardware addon cleanup, and operational validation.
     */
    public static final class Multiblock {

        private Multiblock() {}

        public static void configureMultiblock(CoreModelNode node, boolean multiblock) {
            if (multiblock) {
                node.setCustomParallel(0);
                if (node.getMachineIcon() == null || !CoreCatalogMultiblocks.isMultiblock(node.getMachineIcon())) {
                    ResourceLocation mbWs = node.getMultiblockWorkstation();
                    if (mbWs != null && !Objects.equals(node.getMachineIcon(), mbWs)) {
                        node.setMachineIcon(mbWs);
                    }
                }
                if (CoreCatalogMultiblocks.isSteamMultiblock(node)) {
                    if (node.getSteamMode() == null || !node.getSteamMode().isSteam()) {
                        node.setSteamMode(CoreModelTypes.SteamMode.HIGH_PRESSURE);
                    }
                    int defPar = CoreCatalogMultiblocks.getDefaultParallel(node);
                    if (defPar > 1) {
                        node.setParallel(defPar);
                    }
                } else {
                    if (node.getSteamMode() != null && node.getSteamMode().isSteam()) {
                        node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                    }
                    if (node.getParallel() <= 1) {
                        int defPar = CoreMods.getAdapterForNode(node).getDefaultParallel(node);
                        if (defPar > 1) {
                            node.setParallel(defPar);
                        }
                    }
                }
            } else {
                if (node.getMachineIcon() != null && CoreCatalogMultiblocks.isMultiblock(node.getMachineIcon())) {
                    ResourceLocation sbWs = node.getWorkstationForTier(node.getTargetTier());
                    if (sbWs == null) {
                        sbWs = node.getSingleblockWorkstation();
                    }
                    if (sbWs != null && !Objects.equals(node.getMachineIcon(), sbWs)) {
                        node.setMachineIcon(sbWs);
                    }
                }
                if (node.getSteamMode() != null && node.getSteamMode().isSteam() && node.getTargetTier() != null) {
                    node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                }
                node.setParallel(1);
                node.setCustomParallel(0);
                node.getAddons().removeIf(a -> a.getCategory() == CoreCatalogAddon.Category.COIL
                        || a.getCategory() == CoreCatalogAddon.Category.MULTIBLOCK_TRAIT
                        || a.getCategory() == CoreCatalogAddon.Category.THREADING
                        || a.getCategory() == CoreCatalogAddon.Category.PARALLEL);
            }
        }

        public static List<Component> getOperationalWarnings(CoreModelNode node, CoreModelGraph graph) {
            List<Component> warnings = new ArrayList<>();
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null) {
                adapter.validateNode(node, graph, warnings);
            }
            if (!node.hasValidReflector() && warnings.isEmpty()) {
                int req = node.getRequiredReflectorTier();
                int inst = node.getInstalledReflectorTier();
                String instStr = inst > 0 ? ("Tier " + inst) : Component.translatable("gui.gtcalcboard.none_plain").getString();
                warnings.add(Component.translatable("gui.gtcalcboard.node_warning.reflector_detail", String.valueOf(req), instStr));
            }
            return warnings;
        }
    }

    /**
     * Helper providing overclock resolution, effective parallel and power calculations.
     */
    public static final class Performance {

        private Performance() {}

        public static CoreModelTypes.Overclock.OverclockResult computeOverclockResult(CoreModelNode node) {
            try {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new com.gtceu.calcboard.CoreModelEvents.Node.PreCalculation(node));
            } catch (Throwable ignored) {}
            return CoreMods.getAdapterForNode(node).computeOverclock(node, node.getTargetTier(), node.isGenerator());
        }

        public static int computeTotalParallel(CoreModelNode node) {
            if (node.isMultiblock() && (node.getCustomParallel() <= 1 || Addons.getCombinedParallelMultiplier(node.getAddons()) > 1)) {
                node.setCustomParallel(0);
            }
            if (node.getCustomParallel() > 0) {
                return node.getCustomParallel();
            }
            return CoreMods.getAdapterForNode(node).computeEffectiveParallel(node);
        }

        public static double computeSingleMachinePower(CoreModelNode node) {
            return CoreMods.getAdapterForNode(node).computeSingleMachinePower(node);
        }

        public static double computeTotalEUt(CoreModelNode node) {
            if (!node.isOperational()) return 0.0;
            if (node.getSteamMode() != null && node.getSteamMode().isSteam()) return 0.0;
            return node.getSingleMachineEUt() * node.getMachineCount();
        }

        public static double computeCompoundCycleDurationTicks(CoreModelNode node) {
            if (node == null) return 0.0;
            double stepTicks = node.getOverclockResult().durationTicks();
            if (!node.isCompoundNode()) {
                return stepTicks;
            }
            CoreModelGraph graph = node.getParentGraph();
            if (graph != null) {
                java.util.List<CoreModelNode> siblings = graph.findCompoundSiblingNodes(node.getCompoundGroupId());
                if (siblings.size() > 1) {
                    double totalTicks = sumSiblingDurationTicks(siblings);
                    if (totalTicks > 0.0) {
                        return totalTicks;
                    }
                }
            }
            int totalLayers = Math.max(1, node.getCompoundTotalLayers());
            return stepTicks * totalLayers;
        }

        private static double sumSiblingDurationTicks(java.util.List<CoreModelNode> siblings) {
            double totalTicks = 0.0;
            for (CoreModelNode sibling : siblings) {
                totalTicks += sibling.getOverclockResult().durationTicks();
            }
            return totalTicks;
        }

        public static double computeSingleMachineCyclesPerSecond(CoreModelNode node) {
            if (node == null) return 0.0;
            if (!node.isCompoundNode()) {
                return node.getOverclockResult().getCyclesPerSecond();
            }
            double cycleTicks = computeCompoundCycleDurationTicks(node);
            return cycleTicks > 0.0 ? (20.0 / cycleTicks) * node.getOverclockResult().batchesPerTick() : 0.0;
        }

        public static double computeNominalCps(CoreModelNode node) {
            return computeSingleMachineCyclesPerSecond(node) * node.getMachineCount() * node.getTotalParallel();
        }
    }

    /**
     * Manages N:N port mapping origins for nested sub-page modules.
     */
    public static class PortOrigins {

        private final List<List<PortOrigin>> inputOrigins = new ArrayList<>();
        private final List<List<PortOrigin>> outputOrigins = new ArrayList<>();

        public List<List<PortOrigin>> getInputOrigins() {
            return inputOrigins;
        }

        public List<List<PortOrigin>> getOutputOrigins() {
            return outputOrigins;
        }

        public void clear() {
            inputOrigins.clear();
            outputOrigins.clear();
        }

        public void copyFrom(PortOrigins other) {
            clear();
            if (other == null) return;
            copyOriginList(other.inputOrigins, this.inputOrigins);
            copyOriginList(other.outputOrigins, this.outputOrigins);
        }

        private void copyOriginList(List<List<PortOrigin>> src, List<List<PortOrigin>> dest) {
            for (List<PortOrigin> group : src) {
                List<PortOrigin> copy = new ArrayList<>();
                for (PortOrigin origin : group) {
                    if (origin != null) {
                        copy.add(new PortOrigin(origin.internalNodeId(), origin.internalPortIndex()));
                    }
                }
                dest.add(copy);
            }
        }

        public void serialize(CompoundTag tag) {
            if (!inputOrigins.isEmpty()) {
                tag.put("moduleInputOrigins", serializeOriginList(inputOrigins));
            }
            if (!outputOrigins.isEmpty()) {
                tag.put("moduleOutputOrigins", serializeOriginList(outputOrigins));
            }
        }

        public void deserialize(CompoundTag tag) {
            clear();
            if (tag.contains("moduleInputOrigins", Tag.TAG_LIST)) {
                deserializeOriginList(tag.getList("moduleInputOrigins", Tag.TAG_LIST), inputOrigins);
            }
            if (tag.contains("moduleOutputOrigins", Tag.TAG_LIST)) {
                deserializeOriginList(tag.getList("moduleOutputOrigins", Tag.TAG_LIST), outputOrigins);
            }
        }

        private ListTag serializeOriginList(List<List<PortOrigin>> list) {
            ListTag rootList = new ListTag();
            for (List<PortOrigin> group : list) {
                ListTag groupList = new ListTag();
                for (PortOrigin origin : group) {
                    groupList.add(origin.serializeNBT());
                }
                rootList.add(groupList);
            }
            return rootList;
        }

        private void deserializeOriginList(ListTag rootList, List<List<PortOrigin>> target) {
            for (int i = 0; i < rootList.size(); i++) {
                ListTag groupList = rootList.getList(i);
                List<PortOrigin> group = new ArrayList<>();
                for (int j = 0; j < groupList.size(); j++) {
                    group.add(PortOrigin.deserializeNBT(groupList.getCompound(j)));
                }
                target.add(group);
            }
        }
    }

    /**
     * Manages port visibility (hidden ports) and voided output states for a CoreModelNode.
     */
    public static class PortVisibility {

        private final Set<Integer> hiddenInputIndices = new LinkedHashSet<>();
        private final Set<Integer> hiddenOutputIndices = new LinkedHashSet<>();
        private final Set<Integer> voidedOutputIndices = new LinkedHashSet<>();

        public boolean isInputPortHidden(int index) {
            return hiddenInputIndices.contains(index);
        }

        public boolean isOutputPortHidden(int index) {
            return hiddenOutputIndices.contains(index);
        }

        public void hideInputPort(int index, int maxInputs) {
            if (index >= 0 && index < maxInputs) {
                hiddenInputIndices.add(index);
            }
        }

        public void unhideInputPort(int index) {
            hiddenInputIndices.remove(index);
        }

        public void hideOutputPort(int index, int maxOutputs) {
            if (index >= 0 && index < maxOutputs) {
                hiddenOutputIndices.add(index);
            }
        }

        public void unhideOutputPort(int index) {
            hiddenOutputIndices.remove(index);
        }

        public void unhideAllPorts() {
            hiddenInputIndices.clear();
            hiddenOutputIndices.clear();
        }

        public void copyFrom(PortVisibility other) {
            this.hiddenInputIndices.clear();
            this.hiddenOutputIndices.clear();
            this.voidedOutputIndices.clear();
            if (other != null) {
                this.hiddenInputIndices.addAll(other.getHiddenInputIndices());
                this.hiddenOutputIndices.addAll(other.getHiddenOutputIndices());
                this.voidedOutputIndices.addAll(other.getVoidedOutputIndices());
            }
        }

        public boolean isOutputPortVoided(int index) {
            return voidedOutputIndices.contains(index);
        }

        public void setOutputPortVoided(int index, boolean voided, int maxOutputs) {
            if (index >= 0 && index < maxOutputs) {
                if (voided) {
                    voidedOutputIndices.add(index);
                } else {
                    voidedOutputIndices.remove(index);
                }
            }
        }

        public void clearVoidedOutputPorts() {
            voidedOutputIndices.clear();
        }

        public Set<Integer> getVoidedOutputIndices() {
            return Collections.unmodifiableSet(voidedOutputIndices);
        }

        public int getVoidedOutputCount() {
            return voidedOutputIndices.size();
        }

        public Set<Integer> getHiddenInputIndices() {
            return Collections.unmodifiableSet(hiddenInputIndices);
        }

        public Set<Integer> getHiddenOutputIndices() {
            return Collections.unmodifiableSet(hiddenOutputIndices);
        }

        public int getHiddenInputCount() {
            return hiddenInputIndices.size();
        }

        public int getHiddenOutputCount() {
            return hiddenOutputIndices.size();
        }

        public int getTotalHiddenCount() {
            return hiddenInputIndices.size() + hiddenOutputIndices.size();
        }

        public List<Integer> getVisibleInputIndices(int totalInputs) {
            List<Integer> list = new ArrayList<>();
            for (int i = 0; i < totalInputs; i++) {
                if (!hiddenInputIndices.contains(i)) {
                    list.add(i);
                }
            }
            return list;
        }

        public List<Integer> getVisibleOutputIndices(int totalOutputs) {
            List<Integer> list = new ArrayList<>();
            for (int i = 0; i < totalOutputs; i++) {
                if (!hiddenOutputIndices.contains(i)) {
                    list.add(i);
                }
            }
            return list;
        }
    }

    /**
     * Dedicated calculator for recipe node ingredient flow rates, single machine yields,
     * and effective input/output integration over overclocked cycles.
     */
    public static final class Rates {

        private Rates() {}

        public static Map<CoreModelRecipe.Stack, Double> calculateInputRates(CoreModelNode node) {
            Map<CoreModelRecipe.Stack, Double> rates = new LinkedHashMap<>();
            if (node == null) return rates;

            double cps = node.getCyclesPerSecond();
            for (int i = 0; i < node.getInputs().size(); i++) {
                CoreModelRecipe.Stack in = node.getInputs().get(i);
                double r;
                if (in.isStressUnit()) {
                    r = computeStressRate(node, in, false, false);
                } else {
                    double amount = in.getAmount() * getEffectiveInputChance(node, i);
                    r = amount * cps;
                }
                r = CoreMods.getAdapterForNode(node).computeEffectiveIngredientRate(node, in, true, r);
                boolean merged = false;
                for (Map.Entry<CoreModelRecipe.Stack, Double> entry : rates.entrySet()) {
                    if (entry.getKey().equals(in)) {
                        entry.setValue(entry.getValue() + r);
                        merged = true;
                        break;
                    }
                }
                if (!merged) {
                    rates.put(in, r);
                }
            }
            try {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new com.gtceu.calcboard.CoreModelEvents.Node.PostCalculation(node, rates, Collections.emptyMap()));
            } catch (Throwable ignored) {}
            return rates;
        }

        public static double getInputSlotRate(CoreModelNode node, int index, boolean effective) {
            if (node == null || index < 0 || index >= node.getInputs().size()) return 0.0;
            if (node.isReroute()) {
                return node.isFixedDrain() ? node.getExternalDrainRate() : 0.0;
            }
            CoreModelRecipe.Stack in = node.getInputs().get(index);
            double r;
            if (in.isStressUnit()) {
                r = computeStressRate(node, in, effective, !effective);
            } else {
                double amount = in.getAmount() * getEffectiveInputChance(node, index);
                double cps = effective ? node.getEffectiveCyclesPerSecond() : node.getNominalCyclesPerSecond();
                r = amount * cps;
            }
            return CoreMods.getAdapterForNode(node).computeEffectiveIngredientRate(node, in, true, r);
        }

        public static double getEffectiveInputChance(CoreModelNode node, int inputIndex) {
            if (node == null || inputIndex < 0 || inputIndex >= node.getInputs().size()) return 0.0;
            CoreModelRecipe.Stack in = node.getInputs().get(inputIndex);
            if (in.getChance() >= 1.0 && in.getTierChanceBoost() >= 0.0) return 1.0;

            double baseChance = in.getEffectiveChance(node.getTierDelta());
            return CoreMods.getAdapterForNode(node).computeEffectiveInputChance(node, inputIndex, baseChance);
        }

        public static double getEffectiveOutputChance(CoreModelNode node, int outputIndex) {
            if (node == null || outputIndex < 0 || outputIndex >= node.getOutputs().size()) return 0.0;
            CoreModelRecipe.Stack out = node.getOutputs().get(outputIndex);
            if (outputIndex == 0 && out.getChance() >= 1.0) return 1.0;

            double baseChance = out.getEffectiveChance(node.getTierDelta());
            return CoreMods.getAdapterForNode(node).computeEffectiveOutputChance(node, outputIndex, baseChance);
        }

        public static double getOutputSlotRate(CoreModelNode node, int index, boolean effective) {
            if (node == null || index < 0 || index >= node.getOutputs().size()) return 0.0;
            if (node.isReroute()) {
                return node.isExternalSupply() ? node.getExternalSupplyRate() : 0.0;
            }
            CoreModelRecipe.Stack out = node.getOutputs().get(index);
            double r;
            if (out.isStressUnit()) {
                r = computeStressRate(node, out, effective, false);
            } else {
                double amount = out.getAmount() * getEffectiveOutputChance(node, index);
                double cps = effective ? node.getEffectiveCyclesPerSecond() : node.getCyclesPerSecond();
                r = amount * cps;
            }
            return CoreMods.getAdapterForNode(node).computeEffectiveIngredientRate(node, out, false, r);
        }

        public static double getSingleOutputExpectedAmount(CoreModelNode node, int index) {
            if (node == null || index < 0 || index >= node.getOutputs().size()) return 0.0;
            return node.getOutputs().get(index).getAmount() * getEffectiveOutputChance(node, index);
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateOutputRates(CoreModelNode node) {
            Map<CoreModelRecipe.Stack, Double> rates = new LinkedHashMap<>();
            if (node == null) return rates;
            if (node.isReroute()) {
                if (node.isExternalSupply() && node.getExternalSupplyRate() > 0.0 && node.getRerouteIngredient() != null) {
                    rates.put(node.getRerouteIngredient(), node.getExternalSupplyRate());
                }
                return rates;
            }

            double cps = node.getCyclesPerSecond();
            for (int i = 0; i < node.getOutputs().size(); i++) {
                CoreModelRecipe.Stack out = node.getOutputs().get(i);
                double r;
                if (out.isStressUnit()) {
                    r = computeStressRate(node, out, false, false);
                } else {
                    double amount = out.getAmount() * getEffectiveOutputChance(node, i);
                    r = amount * cps;
                }
                r = CoreMods.getAdapterForNode(node).computeEffectiveIngredientRate(node, out, false, r);
                boolean merged = false;
                for (Map.Entry<CoreModelRecipe.Stack, Double> entry : rates.entrySet()) {
                    if (entry.getKey().equals(out)) {
                        entry.setValue(entry.getValue() + r);
                        merged = true;
                        break;
                    }
                }
                if (!merged) {
                    rates.put(out, r);
                }
            }
            try {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new com.gtceu.calcboard.CoreModelEvents.Node.PostCalculation(node, Collections.emptyMap(), rates));
            } catch (Throwable ignored) {}
            return rates;
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateEffectiveInputRates(CoreModelNode node) {
            return calculateEffectiveInputRates(node, true);
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateEffectiveInputRates(CoreModelNode node, boolean postEvent) {
            Map<CoreModelRecipe.Stack, Double> rates = new LinkedHashMap<>();
            if (node == null) return rates;
            if (node.isReroute()) {
                if (node.isFixedDrain() && node.getExternalDrainRate() > 0.0 && node.getRerouteIngredient() != null) {
                    rates.put(node.getRerouteIngredient(), node.getExternalDrainRate());
                }
                return rates;
            }

            double cps = node.getEffectiveCyclesPerSecond();
            for (int i = 0; i < node.getInputs().size(); i++) {
                CoreModelRecipe.Stack in = node.getInputs().get(i);
                double r;
                if (in.isStressUnit()) {
                    r = computeStressRate(node, in, true, false);
                } else {
                    double amount = in.getAmount() * getEffectiveInputChance(node, i);
                    r = amount * cps;
                }
                r = CoreMods.getAdapterForNode(node).computeEffectiveIngredientRate(node, in, true, r);
                rates.merge(in, r, Double::sum);
            }
            if (postEvent) {
                try {
                    net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new com.gtceu.calcboard.CoreModelEvents.Node.PostCalculation(node, rates, Collections.emptyMap()));
                } catch (Throwable ignored) {}
            }
            return rates;
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateEffectiveOutputRates(CoreModelNode node) {
            return calculateEffectiveOutputRates(node, true);
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateEffectiveOutputRates(CoreModelNode node, boolean postEvent) {
            Map<CoreModelRecipe.Stack, Double> rates = new LinkedHashMap<>();
            if (node == null) return rates;
            if (node.isReroute()) {
                if (node.isExternalSupply() && node.getExternalSupplyRate() > 0.0 && node.getRerouteIngredient() != null) {
                    rates.put(node.getRerouteIngredient(), node.getExternalSupplyRate());
                }
                return rates;
            }

            double cps = node.getEffectiveCyclesPerSecond();
            for (int i = 0; i < node.getOutputs().size(); i++) {
                CoreModelRecipe.Stack out = node.getOutputs().get(i);
                double r;
                if (out.isStressUnit()) {
                    r = computeStressRate(node, out, true, false);
                } else {
                    double amount = out.getAmount() * getEffectiveOutputChance(node, i);
                    r = amount * cps;
                }
                r = CoreMods.getAdapterForNode(node).computeEffectiveIngredientRate(node, out, false, r);
                rates.merge(out, r, Double::sum);
            }
            if (postEvent) {
                try {
                    net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new com.gtceu.calcboard.CoreModelEvents.Node.PostCalculation(node, Collections.emptyMap(), rates));
                } catch (Throwable ignored) {}
            }
            return rates;
        }

        public static double calculateSingleMachineOutputRate(CoreModelNode node, CoreModelRecipe.Stack out) {
            if (node == null || out == null || !node.isOperational()) return 0.0;
            double baseRate;
            if (out.isStressUnit()) {
                baseRate = (node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU)
                        ? node.getSingleMachineEUt()
                        : (out.getAmount() * node.getTotalParallel());
            } else {
                double singleCps = Performance.computeSingleMachineCyclesPerSecond(node) * node.getTotalParallel();
                int idx = findSlotIndexByReferenceOrEquals(node.getOutputs(), out);
                double effChance = idx >= 0 ? getEffectiveOutputChance(node, idx) : out.getEffectiveChance(node.getTierDelta());
                baseRate = out.getAmount() * effChance * singleCps;
            }
            return CoreMods.getAdapterForNode(node).computeSingleMachineIngredientRate(node, out, false, baseRate);
        }

        public static double calculateSingleMachineInputRate(CoreModelNode node, CoreModelRecipe.Stack in) {
            if (node == null || in == null) return 0.0;
            double baseRate;
            if (in.isStressUnit()) {
                baseRate = (node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU)
                        ? node.getSingleMachineEUt()
                        : (in.getAmount() * node.getTotalParallel());
            } else {
                int idx = findSlotIndexByReferenceOrEquals(node.getInputs(), in);
                double effChance = idx >= 0 ? getEffectiveInputChance(node, idx) : in.getEffectiveChance(node.getTierDelta());
                double singleCps = Performance.computeSingleMachineCyclesPerSecond(node) * node.getTotalParallel();
                baseRate = in.getAmount() * effChance * singleCps;
            }
            return CoreMods.getAdapterForNode(node).computeSingleMachineIngredientRate(node, in, true, baseRate);
        }

        private static int findSlotIndexByReferenceOrEquals(java.util.List<CoreModelRecipe.Stack> slots, CoreModelRecipe.Stack target) {
            if (slots == null || target == null) return -1;
            for (int i = 0; i < slots.size(); i++) {
                if (slots.get(i) == target) return i;
            }
            return slots.indexOf(target);
        }

        private static double computeStressRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean effective, boolean nominal) {
            if (node == null || stack == null) return 0.0;
            if (!nominal && !node.isOperational()) return 0.0;

            double eff = effective ? node.getEfficiency() : 1.0;
            if (node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU) {
                double total = nominal ? (node.getSingleMachineEUt() * node.getMachineCount()) : node.getTotalEUt();
                return total * eff;
            }
            return stack.getAmount() * node.getMachineCount() * node.getTotalParallel() * eff;
        }
    }

    /**
     * Encapsulates steam mode transitions, adapter notification, and steam capabilities.
     */
    public static final class Steam {

        private Steam() {}

        public static void setSteamMode(CoreModelNode node, CoreModelTypes.SteamMode steamMode) {
            CoreModelTypes.SteamMode oldMode = node.getSteamMode();
            CoreModelTypes.SteamMode newMode = steamMode != null ? steamMode : CoreModelTypes.SteamMode.NONE;
            node.getProperties().set(CoreModelProps.STEAM_MODE, newMode);
            syncSteamInputSlot(node, oldMode, newMode);
            node.markOverclockDirty();
        }

        public static boolean supportsSteamMode(CoreModelNode node) {
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null && !adapter.isGenericFallback()) {
                return adapter.supportsSteamMode(node);
            }
            for (CoreMods.Adapter a : CoreMods.getAllLoadedAdapters()) {
                if (!a.isGenericFallback() && a.supportsSteamMode(node)) {
                    return true;
                }
            }
            return false;
        }

        public static void syncSteamInputSlot(CoreModelNode node, CoreModelTypes.SteamMode oldMode, CoreModelTypes.SteamMode newMode) {
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null && !adapter.isGenericFallback()) {
                adapter.onSteamModeChanged(node, oldMode, newMode);
            } else {
                for (CoreMods.Adapter a : CoreMods.getAllLoadedAdapters()) {
                    if (!a.isGenericFallback() && a.supportsSteamMode(node)) {
                        a.onSteamModeChanged(node, oldMode, newMode);
                        break;
                    }
                }
            }
        }
    }

    /**
     * Dedicated resolver for recipe node workstations (singleblock and multiblock)
     * across voltage tiers, coils, and trait capabilities.
     */
    public static final class Workstations {

        private Workstations() {}

        public static boolean isMultiblockWorkstation(ResourceLocation ws) {
            if (ws == null) return false;
            return CoreCatalogMultiblocks.isMultiblock(ws);
        }

        public static boolean isMultiblockOnly(CoreModelNode node) {
            if (node == null || node.isModule()) return false;
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null) {
                CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
                if (cap != null && cap.hasMultiblockOption() && !cap.hasSingleblockOption()) {
                    return true;
                }
            }
            return false;
        }

        public static boolean hasSingleblockOption(CoreModelNode node) {
            if (node == null || node.isModule()) return false;
            if (isMultiblockOnly(node)) return false;
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null) {
                CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(catId);
                if (cap != null && cap.hasSingleblockOption()) {
                    return true;
                }
            }
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws != null && !CoreCatalogMultiblocks.isMultiblock(ws)) {
                    return true;
                }
            }
            return false;
        }

        public static ResourceLocation getWorkstationForTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            if (node == null || tier == null || isMultiblockOnly(node)) return null;
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null) {
                ResourceLocation ws = adapter.getWorkstationForTier(node, tier);
                if (ws != null) return ws;
            }
            return getWorkstationForTierFromList(node, tier);
        }

        public static ResourceLocation getWorkstationForTierFromList(CoreModelNode node, CoreModelTypes.Voltage tier) {
            if (node == null || tier == null || isMultiblockOnly(node)) return null;
            String prefix = tier.name().toLowerCase(Locale.ROOT) + "_";
            String catName = node.getRecipeCategoryId() != null ? node.getRecipeCategoryId().getPath().toLowerCase(Locale.ROOT) : null;
            ResourceLocation bestMatch = null;
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws == null || CoreCatalogMultiblocks.isMultiblock(ws)) continue;
                String path = ws.getPath().toLowerCase(Locale.ROOT);
                if (!path.startsWith(prefix) && !path.contains("_" + prefix)) continue;
                if (catName != null && (path.endsWith(catName) || path.endsWith("_" + catName) || path.equals(catName))) {
                    return ws;
                }
                if (bestMatch == null) {
                    bestMatch = ws;
                }
            }
            return bestMatch;
        }

        public static boolean hasMultiblockOption(CoreModelNode node) {
            if (node == null || node.isModule()) return false;
            if (node.isMultiblock() || canUseCoils(node)) return true;
            if (node.getRecipeCategoryId() != null && CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId()).hasMultiblockOption()) {
                return true;
            }
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (CoreCatalogMultiblocks.isMultiblock(ws)) {
                    return true;
                }
            }
            return false;
        }

        public static List<ResourceLocation> getMultiblockWorkstations(CoreModelNode node) {
            List<ResourceLocation> list = new ArrayList<>();
            if (node == null) return list;

            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null) {
                List<ResourceLocation> adapterList = adapter.getMultiblockWorkstations(node);
                if (adapterList != null && !adapterList.isEmpty()) return adapterList;
            }
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws != null && CoreCatalogMultiblocks.isMultiblock(ws) && !list.contains(ws)) {
                    list.add(ws);
                }
            }
            return list;
        }

        public static ResourceLocation getMultiblockWorkstation(CoreModelNode node) {
            if (node == null) return null;
            List<ResourceLocation> mbList = getMultiblockWorkstations(node);
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null) {
                List<ResourceLocation> candidates = mbList.isEmpty() ? node.getAvailableWorkstations() : mbList;
                ResourceLocation preferred = adapter.getPreferredMultiblockWorkstation(node, candidates);
                if (preferred != null) return preferred;
            }
            if (!mbList.isEmpty()) {
                return mbList.get(0);
            }
            return null;
        }

        public static ResourceLocation getSingleblockWorkstation(CoreModelNode node) {
            if (node == null) return null;
            ResourceLocation catId = node.getRecipeCategoryId();
            String catName = catId != null ? catId.getPath().toLowerCase(Locale.ROOT) : null;
            ResourceLocation bestMatch = null;
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (ws == null || CoreCatalogMultiblocks.isMultiblock(ws)) continue;
                if (catName != null && (ws.getPath().equalsIgnoreCase(catName) || ws.getPath().endsWith("_" + catName))) {
                    return ws;
                }
                if (bestMatch == null) {
                    bestMatch = ws;
                }
            }
            if (bestMatch != null) return bestMatch;
            if (catId != null && !CoreCatalogMultiblocks.isMultiblock(catId)) {
                return catId;
            }
            CoreCatalogCapabilities.Capability cap = catId != null ? CoreCatalogCapabilities.getInstance().getCapability(catId) : null;
            if (cap != null && cap.defaultWorkstation() != null && !CoreCatalogMultiblocks.isMultiblock(cap.defaultWorkstation())) {
                return cap.defaultWorkstation();
            }
            return (node.getMachineIcon() != null && !CoreCatalogMultiblocks.isMultiblock(node.getMachineIcon())) ? node.getMachineIcon() : null;
        }

        public static boolean canUseCoils(CoreModelNode node) {
            if (node == null) return false;
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (adapter != null && !adapter.canUseCoils(node)) return false;
            if (node.getRecipeTemperature() > 0) return true;
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null && CoreCatalogCapabilities.getInstance().getCapability(catId).canUseCoils()) return true;
            if (node.getMachineIcon() != null && CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon())) return true;
            if (catId != null && CoreCatalogMultiblocks.isCoilRecipeCategory(catId)) return true;
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (CoreCatalogMultiblocks.isCoilMultiblock(ws)) return true;
            }
            return false;
        }

        public static boolean canUseMultiblockTraits(CoreModelNode node) {
            if (node == null) return false;
            if (node.isMultiblock() || hasMultiblockOption(node) || canUseCoils(node)) return true;
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (CoreCatalogMultiblocks.isMultiblock(ws)) return true;
            }
            return false;
        }

        public static ResourceLocation resolveLocationFromName(String name) {
            if (name == null || name.isEmpty()) return null;
            if (name.contains(":")) {
                return ResourceLocation.tryParse(name.trim());
            }
            String base = name.contains(" (") ? name.substring(0, name.indexOf(" (")) : name;
            String sanitized = base.toLowerCase(Locale.ROOT).trim().replace(" ", "_");
            return ResourceLocation.tryParse("gtceu:" + sanitized);
        }

        public static String formatId(ResourceLocation id) {
            if (id == null) return "";
            String path = id.getPath();
            StringBuilder sb = new StringBuilder();
            for (String part : path.split("_")) {
                if (!part.isEmpty()) {
                    sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1)).append(" ");
                }
            }
            return sb.toString().trim();
        }

        public static String getWorkstationDisplayName(ResourceLocation id) {
            if (id == null) return "Unknown";
            try {
                String itemName = resolveItemDisplayName(id);
                if (itemName != null) return itemName;
                String blockName = resolveBlockDisplayName(id);
                if (blockName != null) return blockName;
            } catch (Throwable ignored) {}
            return formatId(id);
        }

        private static String resolveItemDisplayName(ResourceLocation id) {
            var reg = net.minecraftforge.registries.ForgeRegistries.ITEMS;
            if (reg == null || reg.isEmpty()) return null;
            var item = reg.getValue(id);
            if (item == null || item == net.minecraft.world.item.Items.AIR) return null;
            return sanitizeComponentString(item.getDescription());
        }

        private static String resolveBlockDisplayName(ResourceLocation id) {
            var reg = net.minecraftforge.registries.ForgeRegistries.BLOCKS;
            if (reg == null || reg.isEmpty()) return null;
            var block = reg.getValue(id);
            if (block == null || block.asItem() == net.minecraft.world.item.Items.AIR) return null;
            return sanitizeComponentString(block.getName());
        }

        private static String sanitizeComponentString(net.minecraft.network.chat.Component component) {
            if (component == null) return null;
            String str = component.getString();
            if (str.isEmpty() || str.startsWith("item.") || str.startsWith("block.")) return null;
            return str;
        }
    }

    /**
     * Helper for managing compound (multi-layered) recipe metadata on CoreModelNode properties.
     */
    public static final class Compound {

        private Compound() {}

        public static boolean isCompoundNode(CoreModelProps.Store properties) {
            return properties.has(CoreModelProps.COMPOUND_GROUP_ID)
                    && !properties.get(CoreModelProps.COMPOUND_GROUP_ID).isEmpty();
        }

        public static boolean isCompoundMaster(CoreModelProps.Store properties) {
            return isCompoundNode(properties) && getCompoundLayerIndex(properties) == 0;
        }

        public static String getCompoundGroupId(CoreModelProps.Store properties) {
            return properties.get(CoreModelProps.COMPOUND_GROUP_ID);
        }

        public static int getCompoundLayerIndex(CoreModelProps.Store properties) {
            return properties.get(CoreModelProps.COMPOUND_LAYER_INDEX);
        }

        public static int getCompoundTotalLayers(CoreModelProps.Store properties) {
            return properties.get(CoreModelProps.COMPOUND_TOTAL_LAYERS);
        }

        public static String getCompoundMasterNodeId(CoreModelProps.Store properties) {
            return properties.get(CoreModelProps.COMPOUND_MASTER_NODE_ID);
        }

        public static void setCompoundMetadata(CoreModelProps.Store properties, String groupId, int layerIndex, int totalLayers, String masterId) {
            if (groupId == null || groupId.isEmpty()) {
                properties.remove(CoreModelProps.COMPOUND_GROUP_ID);
                properties.remove(CoreModelProps.COMPOUND_LAYER_INDEX);
                properties.remove(CoreModelProps.COMPOUND_TOTAL_LAYERS);
                properties.remove(CoreModelProps.COMPOUND_MASTER_NODE_ID);
            } else {
                properties.set(CoreModelProps.COMPOUND_GROUP_ID, groupId);
                properties.set(CoreModelProps.COMPOUND_LAYER_INDEX, Math.max(0, layerIndex));
                properties.set(CoreModelProps.COMPOUND_TOTAL_LAYERS, Math.max(1, totalLayers));
                properties.set(CoreModelProps.COMPOUND_MASTER_NODE_ID, masterId != null ? masterId : "");
            }
        }
    }

    /**
     * Helper for neutron reflector tier requirements and installed reflector validation on CoreModelNode.
     */
    public static final class Reflector {

        private static final String REQUIRED_REFLECTOR_TIER_KEY = "required_reflector_tier";

        private Reflector() {}

        public static int getRequiredReflectorTier(CoreModelProps.Store properties) {
            return properties.getById(REQUIRED_REFLECTOR_TIER_KEY, 0);
        }

        public static void setRequiredReflectorTier(CoreModelProps.Store properties, int tier) {
            properties.setById(REQUIRED_REFLECTOR_TIER_KEY, Math.max(0, tier));
        }

        public static int getInstalledReflectorTier(List<CoreCatalogAddon> addons) {
            if (addons == null || addons.isEmpty()) return 0;
            for (CoreCatalogAddon addon : addons) {
                if (addon != null && addon.getCategory() == CoreCatalogAddon.Category.REFLECTOR) {
                    return addon.getReflectorTier();
                }
            }
            return 0;
        }

        public static boolean hasValidReflector(CoreModelProps.Store properties, List<CoreCatalogAddon> addons) {
            int required = getRequiredReflectorTier(properties);
            if (required <= 0) return true;
            return getInstalledReflectorTier(addons) >= required;
        }
    }
}
