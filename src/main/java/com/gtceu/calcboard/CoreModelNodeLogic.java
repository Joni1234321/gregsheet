package com.gtceu.calcboard;

import com.gtceu.calcboard.CoreModelNode.PortOrigin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.registries.ForgeRegistries;

// CoreMods.getAdapterForNode never returns null (it falls back to the default adapter).
public final class CoreModelNodeLogic {
    private CoreModelNodeLogic() {}

    private static boolean isSteam(CoreModelNode node) {
        return node.getSteamMode() != null && node.getSteamMode().isSteam();
    }

    private static void syncCompoundGroup(CoreModelNode node) {
        if (node != null && node.isCompoundNode() && node.getParentGraph() != null) {
            node.getParentGraph().syncCompoundParameters(node);
        }
    }

    /** Installing and removing machine addons, and their combined multipliers. */
    public static final class Addons {

        private Addons() {}

        // The adapter adds the addon itself, so `addons` is unused here.
        public static void addAddon(CoreModelNode node, List<CoreCatalogAddon> addons, CoreCatalogAddon addon) {
            if (addon == null) return;
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (!adapter.canInstallAddon(node, addon)) return;
            adapter.onAddonInstalled(node, addon);
            syncCompoundGroup(node);
        }

        public static void removeSingleAddon(CoreModelNode node, List<CoreCatalogAddon> addons, String addonId) {
            int i = indexOf(addons, addonId);
            if (i < 0) return;
            CoreMods.getAdapterForNode(node).onAddonRemoved(node, addons.remove(i));
            syncCompoundGroup(node);
        }

        public static boolean removeOneAddon(List<CoreCatalogAddon> addons, String addonId) {
            int i = indexOf(addons, addonId);
            if (i >= 0) addons.remove(i);
            return i >= 0;
        }

        private static int indexOf(List<CoreCatalogAddon> addons, String addonId) {
            if (addonId == null) return -1;
            for (int i = 0; i < addons.size(); i++) {
                if (addons.get(i).getId().equals(addonId)) return i;
            }
            return -1;
        }

        /** The addons that count: a multiblock trait listed twice counts once. */
        private static Stream<CoreCatalogAddon> counted(List<CoreCatalogAddon> addons) {
            if (addons == null) return Stream.empty();
            return IntStream.range(0, addons.size()).filter(i -> !isDuplicateTrait(addons, i)).mapToObj(addons::get);
        }

        private static boolean isDuplicateTrait(List<CoreCatalogAddon> addons, int index) {
            CoreCatalogAddon addon = addons.get(index);
            if (addon == null || addon.getCategory() != CoreCatalogAddon.Category.MULTIBLOCK_TRAIT || addon.getId() == null) return false;
            return addons.subList(0, index).stream().anyMatch(prev -> prev != null && addon.getId().equals(prev.getId()));
        }

        public static double getCombinedDurationMultiplier(List<CoreCatalogAddon> addons) {
            return counted(addons).mapToDouble(CoreCatalogAddon::getDurationMultiplier).reduce(1.0, (a, b) -> a * b);
        }

        public static double getCombinedEutMultiplier(List<CoreCatalogAddon> addons) {
            return counted(addons).mapToDouble(CoreCatalogAddon::getEutMultiplier).reduce(1.0, (a, b) -> a * b);
        }

        public static int getCombinedParallelMultiplier(List<CoreCatalogAddon> addons) {
            return counted(addons).mapToInt(CoreCatalogAddon::getParallelMultiplier).reduce(1, (a, b) -> a * b);
        }

        public static int getPowerConsumingParallelMultiplier(List<CoreCatalogAddon> addons) {
            return counted(addons).filter(a -> !a.isPowerConstant())
                    .mapToInt(CoreCatalogAddon::getParallelMultiplier).reduce(1, (a, b) -> a * b);
        }

        public static int getPowerConstantParallelMultiplier(List<CoreCatalogAddon> addons) {
            return counted(addons).filter(a -> a.isPowerConstant() && a.getParallelMultiplier() > 1)
                    .mapToInt(CoreCatalogAddon::getParallelMultiplier).reduce(1, (a, b) -> a * b);
        }

        public static boolean hasPowerConstantAddon(List<CoreCatalogAddon> addons) {
            return addons.stream().anyMatch(CoreCatalogAddon::isPowerConstant);
        }
    }

    /** Typed access to rotor, boiler, fusion and kinetic settings. */
    public static final class HardwareProps {

        private HardwareProps() {}

        public static int getRpm(CoreModelProps.Store properties) {
            int cur = properties.getById("kinetic_rpm", 32);
            return cur > 0 ? cur : 32;
        }

        public static void setRpm(CoreModelNode node, CoreModelProps.Store properties, int rpm) {
            int val = Mth.clamp(rpm, 1, 256);
            if (properties.getById("kinetic_rpm", 32) != val) {
                properties.setById("kinetic_rpm", val);
                node.markOverclockDirty();
            }
        }

        public static int getRotorEfficiency(CoreModelProps.Store properties) {
            return properties.getById("rotor_efficiency", 100);
        }

        public static void setRotorEfficiency(CoreModelProps.Store properties, int rotorEfficiency) {
            properties.setById("rotor_efficiency", Mth.clamp(rotorEfficiency, 1, 100000));
        }

        public static int getRotorPower(CoreModelProps.Store properties) {
            return properties.getById("rotor_power", 100);
        }

        public static void setRotorPower(CoreModelProps.Store properties, int rotorPower) {
            properties.setById("rotor_power", Mth.clamp(rotorPower, 1, 1000000));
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
            return Mth.clamp(properties.getById("boiler_throttle", 100), 25, 100);
        }

        public static void setBoilerThrottle(CoreModelProps.Store properties, int throttle) {
            properties.setById("boiler_throttle", Mth.clamp(throttle, 25, 100));
        }

        public static long getEuToStart(CoreModelProps.Store properties) {
            return properties.getById("fusion_start_eu", 0L);
        }

        public static void setEuToStart(CoreModelNode node, CoreModelProps.Store properties, long euToStart) {
            properties.setById("fusion_start_eu", Math.max(0L, euToStart));
            node.setTargetTier(CoreMods.getAdapterForNode(node).sanitizeTargetTier(node, node.getTargetTier()));
        }
    }

    /** Brings addons, voltage tier and parallels back in line after the machine or recipe changes. */
    public static final class HardwareSync {

        private HardwareSync() {}

        public static void reconcileForRecipe(CoreModelNode node, CoreModelNode template) {
            if (node == null || template == null) return;
            ResourceLocation oldIcon = node.getMachineIcon();
            CoreMods.Adapter oldAdapter = CoreMods.getAdapterForNode(node);
            if (!isWorkstationCompatible(node, template)) {
                node.setMachineIcon(template.getMachineIcon());
                node.setMultiblock(template.isMultiblock());
            }
            updateWorkstations(node, template);
            clampVoltageTier(node);
            finishTransition(node, oldAdapter, oldIcon);
        }

        public static void reconcileForMachine(CoreModelNode node, ResourceLocation newWs) {
            if (node == null || newWs == null) return;
            ResourceLocation oldIcon = node.getMachineIcon();
            CoreMods.Adapter oldAdapter = CoreMods.getAdapterForNode(node);
            node.setMachineIcon(newWs);
            node.setMultiblock(Workstations.isMultiblockWorkstation(newWs));
            finishTransition(node, oldAdapter, oldIcon);
        }

        private static void finishTransition(CoreModelNode node, CoreMods.Adapter oldAdapter, ResourceLocation oldIcon) {
            CoreMods.Adapter newAdapter = CoreMods.getAdapterForNode(node);
            if (oldAdapter != newAdapter) {
                oldAdapter.onDetach(node);
                newAdapter.onAttach(node);
            }
            newAdapter.onMachineIconChanged(node, oldIcon, node.getMachineIcon());
            purgeIncompatibleAddons(node);
            clampParallel(node);
            node.markOverclockDirty();
            node.markOperationalDirty();
            syncCompoundGroup(node);
        }

        public static boolean isWorkstationCompatible(CoreModelNode node, CoreModelNode template) {
            ResourceLocation current = node.getMachineIcon();
            if (current == null) return false;
            List<ResourceLocation> templateWs = template.getAvailableWorkstations();
            return (templateWs != null && templateWs.contains(current)) || current.equals(template.getMachineIcon());
        }

        private static void updateWorkstations(CoreModelNode node, CoreModelNode template) {
            List<ResourceLocation> newWs = new ArrayList<>(template.getAvailableWorkstations());
            if (newWs.isEmpty() && template.getMachineIcon() != null) newWs.add(template.getMachineIcon());
            if (node.getMachineIcon() != null && !newWs.contains(node.getMachineIcon())) newWs.add(node.getMachineIcon());
            node.setAvailableWorkstations(newWs);
        }

        private static void clampVoltageTier(CoreModelNode node) {
            CoreModelTypes.Voltage recipeTier = node.getRecipeTier();
            if (recipeTier == null) return;
            CoreModelTypes.Voltage targetTier = node.getTargetTier();
            if (targetTier == null || targetTier.ordinal() < recipeTier.ordinal()) node.setTargetTier(recipeTier);
            if (!node.isMultiblock()) {
                ResourceLocation tierWs = Workstations.getWorkstationForTier(node, node.getTargetTier());
                if (tierWs != null) node.setMachineIcon(tierWs);
            }
        }

        public static void purgeIncompatibleAddons(CoreModelNode node) {
            if (node == null || node.getAddons().isEmpty()) return;
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            for (CoreCatalogAddon addon : new ArrayList<>(node.getAddons())) {
                if (isAddonCompatible(node, addon, adapter)) continue;
                node.getAddons().remove(addon);
                adapter.onAddonRemoved(node, addon);
                if (addon.getCategory() == CoreCatalogAddon.Category.ROTOR) {
                    node.setRotorEfficiency(100);
                    node.setRotorPower(100);
                    node.setRotorName(null);
                }
            }
        }

        private static boolean isAddonCompatible(CoreModelNode node, CoreCatalogAddon addon, CoreMods.Adapter adapter) {
            if (addon == null) return false;
            if (addon.getCategory() == CoreCatalogAddon.Category.CUSTOM) return true;
            if (addon.getCategory() == CoreCatalogAddon.Category.COIL && (!node.isMultiblock() || !isCoilAddonValid(node))) return false;
            return adapter.isAddonCompatible(node, addon) && adapter.canInstallAddon(node, addon);
        }

        private static boolean isCoilAddonValid(CoreModelNode node) {
            if (!node.canUseCoils()) return false;
            ResourceLocation mbId = node.getMachineIcon() != null ? node.getMachineIcon() : node.getMultiblockWorkstation();
            if (mbId == null) return true;
            var def = CoreCatalogParts.Structures.getStructure(mbId);
            return def == null || def.coilSlotCount() != 0 || CoreCatalogMultiblocks.isCoilMultiblock(mbId);
        }

        public static void clampParallel(CoreModelNode node) {
            if (node == null) return;
            if (!node.isMultiblock() || CoreMods.getAdapterForNode(node).isCombustionMachine(node)) {
                node.setParallel(1);
                node.setCustomParallel(0);
                return;
            }
            if (node.isTurbine()) {
                node.autoCalculateTurbineParallel();
                return;
            }
            if (Addons.getCombinedParallelMultiplier(node.getAddons()) > 1 && node.getCustomParallel() <= 1) {
                node.setCustomParallel(0);
            }
            int parallel = node.getCustomParallel() > 0 ? node.getCustomParallel() : CoreMods.getAdapterForNode(node).getDefaultParallel(node);
            node.setParallel(Math.max(1, parallel));
        }
    }

    /** Reroute binding and junction buffer charging. */
    public static final class Junction {

        private Junction() {}

        public static void bindRerouteIngredient(CoreModelNode node, CoreModelRecipe.Stack stack) {
            if (node == null || !node.isReroute() || stack == null) return;
            node.getInputs().clear();
            node.getOutputs().clear();
            node.getInputs().add(stack.copy());
            node.getOutputs().add(stack.copy());
            if (!node.hasCustomName()) node.setName(stack.getDisplayName());
            if (stack.getAmount() > 0.0) node.setTargetBatchAmount(stack.getAmount());
            // Spec copies the stacks itself.
            node.setBaseSpecOnly(new CoreModelRecipe.Spec(node.getId(), node.getRecipeCategoryId(), 0.0, 0.0, List.of(stack), List.of(stack)));
        }

        public static void unbindRerouteIngredient(CoreModelNode node) {
            if (node == null || !node.isReroute()) return;
            node.getInputs().clear();
            node.getOutputs().clear();
            if (!node.hasCustomName()) node.setName("Reroute");
            node.setBaseSpecOnly(null);
        }

        public static double getJunctionChargeDuration(CoreModelNode node, CoreModelGraph graph) {
            if (node == null || !node.isJunctionBuffer() || graph == null) return 0.0;
            double bufferSize = node.getJunctionBufferSize();
            if (bufferSize <= 0.0001) return 0.0;
            var stats = graph.getInputPortStats(node, 0);
            double inRate = (stats != null && stats.isConnected()) ? stats.connectedRate() : 0.0;
            if (inRate <= 0.0001 && node.isExternalSupply()) inRate = node.getExternalSupplyRate();
            return inRate > 0.0001 ? bufferSize / inRate : 0.0;
        }
    }

    /** Switching between single block and multiblock, and the node's warnings. */
    public static final class Multiblock {

        private Multiblock() {}

        private static final Set<CoreCatalogAddon.Category> MULTIBLOCK_ONLY_ADDONS = Set.of(
                CoreCatalogAddon.Category.COIL, CoreCatalogAddon.Category.MULTIBLOCK_TRAIT,
                CoreCatalogAddon.Category.THREADING, CoreCatalogAddon.Category.PARALLEL);

        public static void configureMultiblock(CoreModelNode node, boolean multiblock) {
            ResourceLocation icon = node.getMachineIcon();
            if (multiblock) {
                node.setCustomParallel(0);
                if (icon == null || !CoreCatalogMultiblocks.isMultiblock(icon)) {
                    ResourceLocation mbWs = node.getMultiblockWorkstation();
                    if (mbWs != null && !mbWs.equals(icon)) node.setMachineIcon(mbWs);
                }
                int defPar;
                if (CoreCatalogMultiblocks.isSteamMultiblock(node)) {
                    if (!isSteam(node)) node.setSteamMode(CoreModelTypes.SteamMode.HIGH_PRESSURE);
                    defPar = CoreCatalogMultiblocks.getDefaultParallel(node);
                } else {
                    if (isSteam(node)) node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                    defPar = node.getParallel() <= 1 ? CoreMods.getAdapterForNode(node).getDefaultParallel(node) : 0;
                }
                if (defPar > 1) node.setParallel(defPar);
            } else {
                if (icon != null && CoreCatalogMultiblocks.isMultiblock(icon)) {
                    ResourceLocation sbWs = node.getWorkstationForTier(node.getTargetTier());
                    if (sbWs == null) sbWs = node.getSingleblockWorkstation();
                    if (sbWs != null && !sbWs.equals(icon)) node.setMachineIcon(sbWs);
                }
                if (isSteam(node) && node.getTargetTier() != null) node.setSteamMode(CoreModelTypes.SteamMode.NONE);
                node.setParallel(1);
                node.setCustomParallel(0);
                node.getAddons().removeIf(a -> MULTIBLOCK_ONLY_ADDONS.contains(a.getCategory()));
            }
        }

        public static List<Component> getOperationalWarnings(CoreModelNode node, CoreModelGraph graph) {
            List<Component> warnings = new ArrayList<>();
            CoreMods.getAdapterForNode(node).validateNode(node, graph, warnings);
            if (!node.hasValidReflector() && warnings.isEmpty()) {
                int inst = node.getInstalledReflectorTier();
                String instStr = inst > 0 ? ("Tier " + inst) : Component.translatable("gui.gtcalcboard.none_plain").getString();
                warnings.add(Component.translatable("gui.gtcalcboard.node_warning.reflector_detail", String.valueOf(node.getRequiredReflectorTier()), instStr));
            }
            return warnings;
        }
    }

    /** Overclock, parallels, power and cycle speed. */
    public static final class Performance {

        private Performance() {}

        public static CoreModelTypes.Overclock.OverclockResult computeOverclockResult(CoreModelNode node) {
            try {
                MinecraftForge.EVENT_BUS.post(new CoreModelEvents.Node.PreCalculation(node));
            } catch (Throwable ignored) {}
            return CoreMods.getAdapterForNode(node).computeOverclock(node, node.getTargetTier(), node.isGenerator());
        }

        public static int computeTotalParallel(CoreModelNode node) {
            if (node.isMultiblock() && (node.getCustomParallel() <= 1 || Addons.getCombinedParallelMultiplier(node.getAddons()) > 1)) {
                node.setCustomParallel(0);
            }
            if (node.getCustomParallel() > 0) return node.getCustomParallel();
            return CoreMods.getAdapterForNode(node).computeEffectiveParallel(node);
        }

        public static double computeSingleMachinePower(CoreModelNode node) {
            return CoreMods.getAdapterForNode(node).computeSingleMachinePower(node);
        }

        public static double computeTotalEUt(CoreModelNode node) {
            if (!node.isOperational() || isSteam(node)) return 0.0;
            return node.getSingleMachineEUt() * node.getMachineCount();
        }

        public static double computeCompoundCycleDurationTicks(CoreModelNode node) {
            if (node == null) return 0.0;
            double stepTicks = node.getOverclockResult().durationTicks();
            if (!node.isCompoundNode()) return stepTicks;
            CoreModelGraph graph = node.getParentGraph();
            if (graph != null) {
                List<CoreModelNode> siblings = graph.findCompoundSiblingNodes(node.getCompoundGroupId());
                if (siblings.size() > 1) {
                    double totalTicks = 0.0;
                    for (CoreModelNode sibling : siblings) totalTicks += sibling.getOverclockResult().durationTicks();
                    if (totalTicks > 0.0) return totalTicks;
                }
            }
            return stepTicks * Math.max(1, node.getCompoundTotalLayers());
        }

        public static double computeSingleMachineCyclesPerSecond(CoreModelNode node) {
            if (node == null) return 0.0;
            if (!node.isCompoundNode()) return node.getOverclockResult().getCyclesPerSecond();
            double cycleTicks = computeCompoundCycleDurationTicks(node);
            return cycleTicks > 0.0 ? (20.0 / cycleTicks) * node.getOverclockResult().batchesPerTick() : 0.0;
        }

        public static double computeNominalCps(CoreModelNode node) {
            return computeSingleMachineCyclesPerSecond(node) * node.getMachineCount() * node.getTotalParallel();
        }
    }

    /** Which inner slots each Slot of a module (sub-page) stands for. */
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
            copyOriginList(other.inputOrigins, inputOrigins);
            copyOriginList(other.outputOrigins, outputOrigins);
        }

        private static void copyOriginList(List<List<PortOrigin>> src, List<List<PortOrigin>> dest) {
            for (List<PortOrigin> group : src) {
                dest.add(group.stream().filter(Objects::nonNull).collect(Collectors.toCollection(ArrayList::new)));
            }
        }

        public void serialize(CompoundTag tag) {
            if (!inputOrigins.isEmpty()) tag.put("moduleInputOrigins", serializeOriginList(inputOrigins));
            if (!outputOrigins.isEmpty()) tag.put("moduleOutputOrigins", serializeOriginList(outputOrigins));
        }

        public void deserialize(CompoundTag tag) {
            clear();
            deserializeOriginList(tag.getList("moduleInputOrigins", Tag.TAG_LIST), inputOrigins);
            deserializeOriginList(tag.getList("moduleOutputOrigins", Tag.TAG_LIST), outputOrigins);
        }

        private static ListTag serializeOriginList(List<List<PortOrigin>> list) {
            ListTag rootList = new ListTag();
            for (List<PortOrigin> group : list) {
                ListTag groupList = new ListTag();
                for (PortOrigin origin : group) groupList.add(origin.serializeNBT());
                rootList.add(groupList);
            }
            return rootList;
        }

        private static void deserializeOriginList(ListTag rootList, List<List<PortOrigin>> target) {
            for (int i = 0; i < rootList.size(); i++) {
                ListTag groupList = rootList.getList(i);
                List<PortOrigin> group = new ArrayList<>();
                for (int j = 0; j < groupList.size(); j++) group.add(PortOrigin.deserializeNBT(groupList.getCompound(j)));
                target.add(group);
            }
        }
    }

    /** Hidden slots and voided outputs of a node. */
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
            if (index >= 0 && index < maxInputs) hiddenInputIndices.add(index);
        }

        public void unhideInputPort(int index) {
            hiddenInputIndices.remove(index);
        }

        public void hideOutputPort(int index, int maxOutputs) {
            if (index >= 0 && index < maxOutputs) hiddenOutputIndices.add(index);
        }

        public void unhideOutputPort(int index) {
            hiddenOutputIndices.remove(index);
        }

        public void unhideAllPorts() {
            hiddenInputIndices.clear();
            hiddenOutputIndices.clear();
        }

        public void copyFrom(PortVisibility other) {
            unhideAllPorts();
            voidedOutputIndices.clear();
            if (other != null) {
                hiddenInputIndices.addAll(other.hiddenInputIndices);
                hiddenOutputIndices.addAll(other.hiddenOutputIndices);
                voidedOutputIndices.addAll(other.voidedOutputIndices);
            }
        }

        public boolean isOutputPortVoided(int index) {
            return voidedOutputIndices.contains(index);
        }

        public void setOutputPortVoided(int index, boolean voided, int maxOutputs) {
            if (index < 0 || index >= maxOutputs) return;
            if (voided) voidedOutputIndices.add(index);
            else voidedOutputIndices.remove(index);
        }

        public void clearVoidedOutputPorts() {
            voidedOutputIndices.clear();
        }

        public Set<Integer> getVoidedOutputIndices() {
            return Collections.unmodifiableSet(voidedOutputIndices);
        }

        public Set<Integer> getHiddenInputIndices() {
            return Collections.unmodifiableSet(hiddenInputIndices);
        }

        public Set<Integer> getHiddenOutputIndices() {
            return Collections.unmodifiableSet(hiddenOutputIndices);
        }

        public int getTotalHiddenCount() {
            return hiddenInputIndices.size() + hiddenOutputIndices.size();
        }

        public List<Integer> getVisibleInputIndices(int totalInputs) {
            return visible(hiddenInputIndices, totalInputs);
        }

        public List<Integer> getVisibleOutputIndices(int totalOutputs) {
            return visible(hiddenOutputIndices, totalOutputs);
        }

        private static List<Integer> visible(Set<Integer> hidden, int total) {
            return IntStream.range(0, total).filter(i -> !hidden.contains(i)).boxed().collect(Collectors.toCollection(ArrayList::new));
        }
    }

    /** Flow rates of a node's inputs and outputs. */
    public static final class Rates {

        private Rates() {}

        private static List<CoreModelRecipe.Stack> slots(CoreModelNode node, boolean input) {
            return input ? node.getInputs() : node.getOutputs();
        }

        private static double chance(CoreModelNode node, int index, boolean input) {
            return input ? getEffectiveInputChance(node, index) : getEffectiveOutputChance(node, index);
        }

        /** Rate of one slot at the given cycles per second, after the mod adapter's adjustments. */
        private static double slotRate(CoreModelNode node, int index, boolean input, double cps, boolean effective, boolean nominal) {
            CoreModelRecipe.Stack s = slots(node, input).get(index);
            double r = s.isStressUnit()
                    ? computeStressRate(node, s, effective, nominal)
                    : s.getAmount() * chance(node, index, input) * cps;
            return CoreMods.getAdapterForNode(node).computeEffectiveIngredientRate(node, s, input, r);
        }

        /** All slots summed per ingredient. Reroutes report their external drain or supply instead. */
        private static Map<CoreModelRecipe.Stack, Double> sumRates(CoreModelNode node, boolean input, boolean effective, boolean postEvent) {
            Map<CoreModelRecipe.Stack, Double> rates = new LinkedHashMap<>();
            if (node == null) return rates;
            if (node.isReroute() && (effective || !input)) {
                double rate = input ? (node.isFixedDrain() ? node.getExternalDrainRate() : 0.0)
                        : (node.isExternalSupply() ? node.getExternalSupplyRate() : 0.0);
                if (rate > 0.0 && node.getRerouteIngredient() != null) rates.put(node.getRerouteIngredient(), rate);
                return rates;
            }
            double cps = effective ? node.getEffectiveCyclesPerSecond() : node.getCyclesPerSecond();
            List<CoreModelRecipe.Stack> slots = slots(node, input);
            for (int i = 0; i < slots.size(); i++) {
                rates.merge(slots.get(i), slotRate(node, i, input, cps, effective, false), Double::sum);
            }
            if (postEvent) {
                try {
                    MinecraftForge.EVENT_BUS.post(new CoreModelEvents.Node.PostCalculation(node,
                            input ? rates : Collections.emptyMap(), input ? Collections.emptyMap() : rates));
                } catch (Throwable ignored) {}
            }
            return rates;
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateInputRates(CoreModelNode node) {
            return sumRates(node, true, false, true);
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateOutputRates(CoreModelNode node) {
            return sumRates(node, false, false, true);
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateEffectiveInputRates(CoreModelNode node) {
            return sumRates(node, true, true, true);
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateEffectiveInputRates(CoreModelNode node, boolean postEvent) {
            return sumRates(node, true, true, postEvent);
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateEffectiveOutputRates(CoreModelNode node) {
            return sumRates(node, false, true, true);
        }

        public static Map<CoreModelRecipe.Stack, Double> calculateEffectiveOutputRates(CoreModelNode node, boolean postEvent) {
            return sumRates(node, false, true, postEvent);
        }

        public static double getInputSlotRate(CoreModelNode node, int index, boolean effective) {
            if (node == null || index < 0 || index >= node.getInputs().size()) return 0.0;
            if (node.isReroute()) return node.isFixedDrain() ? node.getExternalDrainRate() : 0.0;
            double cps = effective ? node.getEffectiveCyclesPerSecond() : node.getNominalCyclesPerSecond();
            return slotRate(node, index, true, cps, effective, !effective);
        }

        public static double getOutputSlotRate(CoreModelNode node, int index, boolean effective) {
            if (node == null || index < 0 || index >= node.getOutputs().size()) return 0.0;
            if (node.isReroute()) return node.isExternalSupply() ? node.getExternalSupplyRate() : 0.0;
            double cps = effective ? node.getEffectiveCyclesPerSecond() : node.getCyclesPerSecond();
            return slotRate(node, index, false, cps, effective, false);
        }

        public static double getEffectiveInputChance(CoreModelNode node, int inputIndex) {
            if (node == null || inputIndex < 0 || inputIndex >= node.getInputs().size()) return 0.0;
            CoreModelRecipe.Stack in = node.getInputs().get(inputIndex);
            if (in.getChance() >= 1.0 && in.getTierChanceBoost() >= 0.0) return 1.0;
            return CoreMods.getAdapterForNode(node).computeEffectiveInputChance(node, inputIndex, in.getEffectiveChance(node.getTierDelta()));
        }

        public static double getEffectiveOutputChance(CoreModelNode node, int outputIndex) {
            if (node == null || outputIndex < 0 || outputIndex >= node.getOutputs().size()) return 0.0;
            CoreModelRecipe.Stack out = node.getOutputs().get(outputIndex);
            if (outputIndex == 0 && out.getChance() >= 1.0) return 1.0;
            return CoreMods.getAdapterForNode(node).computeEffectiveOutputChance(node, outputIndex, out.getEffectiveChance(node.getTierDelta()));
        }

        public static double calculateSingleMachineOutputRate(CoreModelNode node, CoreModelRecipe.Stack out) {
            if (node == null || out == null || !node.isOperational()) return 0.0;
            return singleMachineRate(node, out, false);
        }

        public static double calculateSingleMachineInputRate(CoreModelNode node, CoreModelRecipe.Stack in) {
            if (node == null || in == null) return 0.0;
            return singleMachineRate(node, in, true);
        }

        private static double singleMachineRate(CoreModelNode node, CoreModelRecipe.Stack s, boolean input) {
            double baseRate;
            if (s.isStressUnit()) {
                baseRate = node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU
                        ? node.getSingleMachineEUt()
                        : s.getAmount() * node.getTotalParallel();
            } else {
                double singleCps = Performance.computeSingleMachineCyclesPerSecond(node) * node.getTotalParallel();
                int idx = findSlot(slots(node, input), s);
                double effChance = idx >= 0 ? chance(node, idx, input) : s.getEffectiveChance(node.getTierDelta());
                baseRate = s.getAmount() * effChance * singleCps;
            }
            return CoreMods.getAdapterForNode(node).computeSingleMachineIngredientRate(node, s, input, baseRate);
        }

        /** The slot holding this exact stack, else the first equal one. */
        private static int findSlot(List<CoreModelRecipe.Stack> slots, CoreModelRecipe.Stack target) {
            for (int i = 0; i < slots.size(); i++) {
                if (slots.get(i) == target) return i;
            }
            return slots.indexOf(target);
        }

        private static double computeStressRate(CoreModelNode node, CoreModelRecipe.Stack stack, boolean effective, boolean nominal) {
            if (!nominal && !node.isOperational()) return 0.0;
            double eff = effective ? node.getEfficiency() : 1.0;
            if (node.getEnergyType() == CoreModelTypes.Energy.KINETIC_SU) {
                double total = nominal ? (node.getSingleMachineEUt() * node.getMachineCount()) : node.getTotalEUt();
                return total * eff;
            }
            return stack.getAmount() * node.getMachineCount() * node.getTotalParallel() * eff;
        }
    }

    /** Steam mode changes, handed to the mod adapter that supports steam. */
    public static final class Steam {

        private Steam() {}

        public static void setSteamMode(CoreModelNode node, CoreModelTypes.SteamMode steamMode) {
            CoreModelTypes.SteamMode oldMode = node.getSteamMode();
            CoreModelTypes.SteamMode newMode = steamMode != null ? steamMode : CoreModelTypes.SteamMode.NONE;
            node.getProperties().set(CoreModelProps.STEAM_MODE, newMode);
            syncSteamInputSlot(node, oldMode, newMode);
            node.markOverclockDirty();
        }

        /** The node's own adapter, or else the first loaded mod adapter that supports steam for it; null if none. */
        private static CoreMods.Adapter steamAdapter(CoreModelNode node) {
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            if (!adapter.isGenericFallback()) return adapter;
            return CoreMods.getAllLoadedAdapters().stream()
                    .filter(a -> !a.isGenericFallback() && a.supportsSteamMode(node)).findFirst().orElse(null);
        }

        public static boolean supportsSteamMode(CoreModelNode node) {
            CoreMods.Adapter adapter = steamAdapter(node);
            return adapter != null && adapter.supportsSteamMode(node);
        }

        public static void syncSteamInputSlot(CoreModelNode node, CoreModelTypes.SteamMode oldMode, CoreModelTypes.SteamMode newMode) {
            CoreMods.Adapter adapter = steamAdapter(node);
            if (adapter != null) adapter.onSteamModeChanged(node, oldMode, newMode);
        }
    }

    /** Picks single block and multiblock machines for a node across tiers, coils and traits. */
    public static final class Workstations {

        private Workstations() {}

        public static boolean isMultiblockWorkstation(ResourceLocation ws) {
            return ws != null && CoreCatalogMultiblocks.isMultiblock(ws);
        }

        private static boolean isSingleblock(ResourceLocation ws) {
            return ws != null && !CoreCatalogMultiblocks.isMultiblock(ws);
        }

        public static boolean isMultiblockOnly(CoreModelNode node) {
            if (node == null || node.isModule() || node.getRecipeCategoryId() == null) return false;
            CoreCatalogCapabilities.Capability cap = CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId());
            return cap.hasMultiblockOption() && !cap.hasSingleblockOption();
        }

        public static ResourceLocation getWorkstationForTier(CoreModelNode node, CoreModelTypes.Voltage tier) {
            if (node == null || tier == null || isMultiblockOnly(node)) return null;
            ResourceLocation ws = CoreMods.getAdapterForNode(node).getWorkstationForTier(node, tier);
            return ws != null ? ws : getWorkstationForTierFromList(node, tier);
        }

        public static ResourceLocation getWorkstationForTierFromList(CoreModelNode node, CoreModelTypes.Voltage tier) {
            if (node == null || tier == null || isMultiblockOnly(node)) return null;
            String prefix = tier.name().toLowerCase(Locale.ROOT) + "_";
            String catName = node.getRecipeCategoryId() != null ? node.getRecipeCategoryId().getPath().toLowerCase(Locale.ROOT) : null;
            ResourceLocation bestMatch = null;
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (!isSingleblock(ws)) continue;
                String path = ws.getPath().toLowerCase(Locale.ROOT);
                if (!path.startsWith(prefix) && !path.contains("_" + prefix)) continue;
                if (catName != null && path.endsWith(catName)) return ws;
                if (bestMatch == null) bestMatch = ws;
            }
            return bestMatch;
        }

        public static boolean hasMultiblockOption(CoreModelNode node) {
            if (node == null || node.isModule()) return false;
            if (node.isMultiblock() || canUseCoils(node)) return true;
            if (node.getRecipeCategoryId() != null && CoreCatalogCapabilities.getInstance().getCapability(node.getRecipeCategoryId()).hasMultiblockOption()) {
                return true;
            }
            return anyMultiblock(node);
        }

        private static boolean anyMultiblock(CoreModelNode node) {
            return node.getAvailableWorkstations().stream().anyMatch(CoreCatalogMultiblocks::isMultiblock);
        }

        public static List<ResourceLocation> getMultiblockWorkstations(CoreModelNode node) {
            if (node == null) return new ArrayList<>();
            List<ResourceLocation> adapterList = CoreMods.getAdapterForNode(node).getMultiblockWorkstations(node);
            if (adapterList != null && !adapterList.isEmpty()) return adapterList;
            return node.getAvailableWorkstations().stream().filter(Workstations::isMultiblockWorkstation).distinct()
                    .collect(Collectors.toCollection(ArrayList::new));
        }

        public static ResourceLocation getMultiblockWorkstation(CoreModelNode node) {
            if (node == null) return null;
            List<ResourceLocation> mbList = getMultiblockWorkstations(node);
            List<ResourceLocation> candidates = mbList.isEmpty() ? node.getAvailableWorkstations() : mbList;
            ResourceLocation preferred = CoreMods.getAdapterForNode(node).getPreferredMultiblockWorkstation(node, candidates);
            if (preferred != null) return preferred;
            return mbList.isEmpty() ? null : mbList.get(0);
        }

        public static ResourceLocation getSingleblockWorkstation(CoreModelNode node) {
            if (node == null) return null;
            ResourceLocation catId = node.getRecipeCategoryId();
            String catName = catId != null ? catId.getPath().toLowerCase(Locale.ROOT) : null;
            ResourceLocation bestMatch = null;
            for (ResourceLocation ws : node.getAvailableWorkstations()) {
                if (!isSingleblock(ws)) continue;
                if (catName != null && (ws.getPath().equalsIgnoreCase(catName) || ws.getPath().endsWith("_" + catName))) return ws;
                if (bestMatch == null) bestMatch = ws;
            }
            if (bestMatch != null) return bestMatch;
            if (catId != null) {
                if (!CoreCatalogMultiblocks.isMultiblock(catId)) return catId;
                ResourceLocation defaultWs = CoreCatalogCapabilities.getInstance().getCapability(catId).defaultWorkstation();
                if (isSingleblock(defaultWs)) return defaultWs;
            }
            return isSingleblock(node.getMachineIcon()) ? node.getMachineIcon() : null;
        }

        public static boolean canUseCoils(CoreModelNode node) {
            if (node == null) return false;
            if (!CoreMods.getAdapterForNode(node).canUseCoils(node)) return false;
            if (node.getRecipeTemperature() > 0) return true;
            ResourceLocation catId = node.getRecipeCategoryId();
            if (catId != null && CoreCatalogCapabilities.getInstance().getCapability(catId).canUseCoils()) return true;
            if (node.getMachineIcon() != null && CoreCatalogMultiblocks.isCoilMultiblock(node.getMachineIcon())) return true;
            if (catId != null && CoreCatalogMultiblocks.isCoilRecipeCategory(catId)) return true;
            return node.getAvailableWorkstations().stream().anyMatch(CoreCatalogMultiblocks::isCoilMultiblock);
        }

        public static ResourceLocation resolveLocationFromName(String name) {
            if (name == null || name.isEmpty()) return null;
            if (name.contains(":")) return ResourceLocation.tryParse(name.trim());
            String base = name.contains(" (") ? name.substring(0, name.indexOf(" (")) : name;
            return ResourceLocation.tryParse("gtceu:" + base.toLowerCase(Locale.ROOT).trim().replace(" ", "_"));
        }

        public static String formatId(ResourceLocation id) {
            if (id == null) return "";
            return Arrays.stream(id.getPath().split("_")).filter(part -> !part.isEmpty())
                    .map(part -> Character.toUpperCase(part.charAt(0)) + part.substring(1))
                    .collect(Collectors.joining(" "));
        }

        public static String getWorkstationDisplayName(ResourceLocation id) {
            if (id == null) return "Unknown";
            try {
                if (!ForgeRegistries.ITEMS.isEmpty()) {
                    var item = ForgeRegistries.ITEMS.getValue(id);
                    String name = item == null || item == Items.AIR ? null : usableName(item.getDescription());
                    if (name != null) return name;
                }
                if (!ForgeRegistries.BLOCKS.isEmpty()) {
                    var block = ForgeRegistries.BLOCKS.getValue(id);
                    String name = block == null || block.asItem() == Items.AIR ? null : usableName(block.getName());
                    if (name != null) return name;
                }
            } catch (Throwable ignored) {}
            return formatId(id);
        }

        /** The text, or null when it is empty or an untranslated key. */
        private static String usableName(Component component) {
            if (component == null) return null;
            String str = component.getString();
            return str.isEmpty() || str.startsWith("item.") || str.startsWith("block.") ? null : str;
        }
    }

    /** Compound (multi-layer) recipe data in a node's properties. */
    public static final class Compound {

        private Compound() {}

        public static boolean isCompoundNode(CoreModelProps.Store properties) {
            return properties.has(CoreModelProps.COMPOUND_GROUP_ID) && !properties.get(CoreModelProps.COMPOUND_GROUP_ID).isEmpty();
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

    /** Neutron reflector tier needed and installed. */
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
            if (addons == null) return 0;
            for (CoreCatalogAddon addon : addons) {
                if (addon != null && addon.getCategory() == CoreCatalogAddon.Category.REFLECTOR) return addon.getReflectorTier();
            }
            return 0;
        }

        public static boolean hasValidReflector(CoreModelProps.Store properties, List<CoreCatalogAddon> addons) {
            int required = getRequiredReflectorTier(properties);
            return required <= 0 || getInstalledReflectorTier(addons) >= required;
        }
    }
}
