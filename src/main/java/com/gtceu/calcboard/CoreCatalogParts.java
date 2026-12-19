package com.gtceu.calcboard;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Parts list (bill of materials) for the multiblocks on a board. Each mod adapter says which parts its machines need.
 */
public class CoreCatalogParts {

    private static final Summary EMPTY = new Summary(List.of(), List.of(), 0, 0);
    private static final int MAX_MODULE_DEPTH = 16;

    public static Summary calculateBOM(CoreModelGraph graph, boolean dualLowerTierEnergyHatches, HatchTierMode hatchTierMode) {
        if (graph == null || graph.getNodes().isEmpty()) return EMPTY;

        List<CoreModelNode> nodes = new ArrayList<>();
        List<CoreModelBox> frames = new ArrayList<>();
        flatten(graph.getNodes(), graph.getFrames(), 1.0, nodes, frames, 0, Collections.newSetFromMap(new IdentityHashMap<>()));
        if (nodes.isEmpty()) return EMPTY;

        // A shared machine Box counts its machines once: the first of each kind carries the total, the rest are skipped.
        Map<String, Integer> sharedMasterCounts = new HashMap<>();
        Set<String> sharedSkipped = new HashSet<>();
        for (CoreModelBox frame : frames) {
            if (frame == null || !frame.isSharedMachineFrame()) continue;
            Map<String, List<CoreModelNode>> groups = new LinkedHashMap<>();
            for (CoreModelNode n : frame.getEnclosedNodes(nodes)) {
                if (n != null && !n.isReroute()) groups.computeIfAbsent(signature(n), k -> new ArrayList<>()).add(n);
            }
            for (List<CoreModelNode> group : groups.values()) {
                double totalDuty = 0.0;
                for (CoreModelNode n : group) {
                    if (n.isOperational()) totalDuty += n.getMachineCount();
                }
                sharedMasterCounts.put(group.get(0).getId(), Math.max(1, (int) Math.ceil(totalDuty - 0.00001)));
                for (int i = 1; i < group.size(); i++) sharedSkipped.add(group.get(i).getId());
            }
        }

        HatchTierMode tierMode = hatchTierMode != null ? hatchTierMode : HatchTierMode.MATCH_MACHINE;
        Map<ResourceLocation, ItemTotal> itemMap = new LinkedHashMap<>();
        List<Summary.MachineBOMContribution> machineContributions = new ArrayList<>();
        int totalMultiblocks = 0;

        for (CoreModelNode node : nodes) {
            if (sharedSkipped.contains(node.getId()) || isCoveredByCompoundMaster(node, nodes)) continue;
            CoreMods.Adapter adapter = CoreMods.getAdapterForNode(node);
            List<StructurePart> resolvedParts = adapter != null ? adapter.resolveStructureParts(node, dualLowerTierEnergyHatches, tierMode) : List.of();
            if (resolvedParts.isEmpty()) continue;

            Integer sharedCount = sharedMasterCounts.get(node.getId());
            int machineCount = sharedCount != null ? sharedCount : Math.max(1, (int) Math.ceil(node.getMachineCount()));
            totalMultiblocks += adapter.getMultiblockCount(node, machineCount);

            ResourceLocation machineId = firstMachineId(node);
            String machineName = node.getName() != null && !node.getName().isBlank() ? node.getName()
                    : machineId != null ? Names.resolve(machineId, "") : "Machine";
            machineContributions.add(new Summary.MachineBOMContribution(node, machineName, machineCount, resolvedParts));

            String machineUsage = String.format(Locale.ROOT, "%s (x%d)", machineName, machineCount);
            for (StructurePart part : resolvedParts) {
                if (part == null || part.itemId() == null || part.itemId().getPath().equals("air")) continue;
                itemMap.computeIfAbsent(part.itemId(), k -> new ItemTotal(part.itemId(), part.displayName(), part.category()))
                        .add(part.amount() * machineCount, List.of(machineUsage));
            }
        }

        List<Summary.BOMItemEntry> aggregatedItems = new ArrayList<>();
        for (ItemTotal t : itemMap.values()) aggregatedItems.add(t.toEntry());
        // Controllers, casings, coils, hatches, other; then most needed first.
        aggregatedItems.sort(Comparator.comparingInt((Summary.BOMItemEntry e) -> e.category().ordinal())
                .thenComparing(Comparator.comparingInt(Summary.BOMItemEntry::totalAmount).reversed()));
        return new Summary(aggregatedItems, machineContributions, totalMultiblocks, aggregatedItems.size());
    }

    private static ResourceLocation firstMachineId(CoreModelNode node) {
        ResourceLocation id = node.getMachineIcon();
        return id == null && !node.getAvailableWorkstations().isEmpty() ? node.getAvailableWorkstations().get(0) : id;
    }

    private static String signature(CoreModelNode n) {
        ResourceLocation icon = firstMachineId(n);
        return (icon != null ? icon.toString() : "unknown") + "@" + (n.getTargetTier() != null ? n.getTargetTier().name() : "default");
    }

    /** Machines inside modules count times the module's machine count. */
    private static void flatten(List<CoreModelNode> sourceNodes, List<CoreModelBox> sourceFrames, double multiplier,
                                List<CoreModelNode> flatNodes, List<CoreModelBox> flatFrames, int depth, Set<CoreModelGraph> visitedGraphs) {
        if (depth > MAX_MODULE_DEPTH) return;
        if (sourceFrames != null) flatFrames.addAll(sourceFrames);
        for (CoreModelNode node : sourceNodes) {
            if (node == null || node.isReroute()) continue;
            if (node.isModule()) {
                CoreModelGraph subGraph = node.getSubGraph();
                if (subGraph != null && visitedGraphs.add(subGraph)) {
                    flatten(subGraph.getNodes(), subGraph.getFrames(), multiplier * Math.max(1.0, node.getMachineCount()),
                            flatNodes, flatFrames, depth + 1, visitedGraphs);
                }
            } else if (Math.abs(multiplier - 1.0) > 0.0001) {
                CoreModelNode scaled = node.copy();
                scaled.setMachineCount(node.getMachineCount() * multiplier);
                flatNodes.add(scaled);
            } else {
                flatNodes.add(node);
            }
        }
    }

    /** A compound layer that is not the master is built by the master when it is a multiblock or the same machine. */
    private static boolean isCoveredByCompoundMaster(CoreModelNode node, Collection<CoreModelNode> nodes) {
        if (!node.isCompoundNode() || node.isCompoundMaster()) return false;
        if (node.isMultiblock() || CoreCatalogMultiblocks.isMultiblock(node.getMachineIcon())
                || (node.getMultiblockWorkstation() != null && CoreCatalogMultiblocks.isMultiblock(node.getMultiblockWorkstation()))) {
            return true;
        }
        String groupId = node.getCompoundGroupId();
        if (groupId == null) return false;
        for (CoreModelNode other : nodes) {
            if (other != null && groupId.equals(other.getCompoundGroupId()) && other.isCompoundMaster()) {
                return Objects.equals(node.getMachineIcon(), other.getMachineIcon());
            }
        }
        return false;
    }

    /** Running total for one item across machines or pages. */
    private static class ItemTotal {
        final ResourceLocation itemId;
        final String displayName;
        final Category category;
        int totalAmount = 0;
        final List<String> usedByMachines = new ArrayList<>();

        ItemTotal(ResourceLocation itemId, String displayName, Category category) {
            this.itemId = itemId;
            this.displayName = displayName;
            this.category = category;
        }

        ItemTotal add(int amount, List<String> machines) {
            totalAmount += amount;
            for (String m : machines) {
                if (!usedByMachines.contains(m)) usedByMachines.add(m);
            }
            return this;
        }

        Summary.BOMItemEntry toEntry() {
            return new Summary.BOMItemEntry(itemId, displayName, totalAmount, totalAmount / 64, totalAmount % 64, category,
                    Collections.unmodifiableList(usedByMachines));
        }
    }

    /** Display names and item stacks for parts. */
    public static final class Names {

        private Names() {}

        @SuppressWarnings("deprecation")
        public static ItemStack resolveItemStack(ResourceLocation itemId) {
            if (itemId == null) return ItemStack.EMPTY;
            try {
                var item = ForgeRegistries.ITEMS.getValue(itemId);
                if (item != null) return new ItemStack(item);
            } catch (Throwable ignored) {}
            try {
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(itemId);
                if (item != null && item != net.minecraft.world.item.Items.AIR) return new ItemStack(item);
            } catch (Throwable ignored) {}
            return ItemStack.EMPTY;
        }

        /** Item name, block name, block or item lang key, the fallback, then the id path in title case. */
        public static String resolve(ResourceLocation itemId, String fallbackName) {
            ItemStack is = resolveItemStack(itemId);
            if (!is.isEmpty()) {
                try {
                    String hoverName = is.getHoverName().getString();
                    if (isValidDisplayName(hoverName)) return hoverName;
                } catch (Throwable ignored) {}
            }
            if (itemId != null) {
                try {
                    var blk = ForgeRegistries.BLOCKS.getValue(itemId);
                    if (blk != null && blk != Blocks.AIR) {
                        String bName = blk.getName().getString();
                        if (isValidDisplayName(bName)) return bName;
                    }
                } catch (Throwable ignored) {}
                try {
                    String blockTrans = Component.translatable(itemId.toLanguageKey("block")).getString();
                    if (isValidDisplayName(blockTrans)) return blockTrans;
                    String itemTrans = Component.translatable(itemId.toLanguageKey("item")).getString();
                    if (isValidDisplayName(itemTrans)) return itemTrans;
                } catch (Throwable ignored) {}
            }
            if (isValidDisplayName(fallbackName)) return fallbackName;
            return itemId != null ? Structures.formatMachineName(itemId.getPath()) : "Unknown";
        }

        /** False for blank names and untranslated lang keys. */
        public static boolean isValidDisplayName(String name) {
            if (name == null || name.isBlank()) return false;
            return !name.startsWith("block.") && !name.startsWith("item.")
                    && !name.startsWith("tagprefix.") && !name.startsWith("gtceu.") && !name.contains(".gtceu.");
        }
    }

    /** Which tier of input/output buses and hatches the parts list uses. */
    public enum HatchTierMode {
        /** The machine's own tier (default). */
        MATCH_MACHINE,
        /** The lowest tier that has enough slots for the recipe. */
        AUTO_MINIMUM,
        FORCE_LV,
        FORCE_MV,
        FORCE_HV;

        public HatchTierMode next() {
            HatchTierMode[] values = values();
            return values[(ordinal() + 1) % values.length];
        }

        public HatchTierMode previous() {
            HatchTierMode[] values = values();
            return values[(ordinal() - 1 + values.length) % values.length];
        }
    }

    public record Summary(
        List<BOMItemEntry> aggregatedItems,
        List<MachineBOMContribution> machineContributions,
        int totalMultiblockCount,
        int totalUniqueItemTypes
    ) {
        /** Adds up several pages' lists. */
        public static Summary merge(Collection<Summary> summaries) {
            if (summaries == null || summaries.isEmpty()) return EMPTY;
            if (summaries.size() == 1) return summaries.iterator().next();

            Map<ResourceLocation, ItemTotal> itemMap = new LinkedHashMap<>();
            List<MachineBOMContribution> contributions = new ArrayList<>();
            int totalMultiblocks = 0;
            for (Summary s : summaries) {
                if (s == null) continue;
                totalMultiblocks += s.totalMultiblockCount();
                contributions.addAll(s.machineContributions());
                for (BOMItemEntry item : s.aggregatedItems()) {
                    if (item == null || item.itemId() == null) continue;
                    itemMap.computeIfAbsent(item.itemId(), k -> new ItemTotal(item.itemId(), item.displayName(), item.category()))
                            .add(item.totalAmount(), item.usedByMachines());
                }
            }
            List<BOMItemEntry> aggregated = itemMap.values().stream().map(ItemTotal::toEntry).toList();
            return new Summary(aggregated, Collections.unmodifiableList(contributions), totalMultiblocks, aggregated.size());
        }

        /** The same list without the items marked as prepared. */
        public Summary filterPrepared(Set<ResourceLocation> preparedIds) {
            if (preparedIds == null || preparedIds.isEmpty()) return this;
            List<BOMItemEntry> remaining = aggregatedItems.stream().filter(i -> !preparedIds.contains(i.itemId())).toList();
            return new Summary(remaining, machineContributions, totalMultiblockCount, remaining.size());
        }

        public List<BOMItemEntry> getPreparedItems(Set<ResourceLocation> preparedIds) {
            if (preparedIds == null || preparedIds.isEmpty()) return List.of();
            return aggregatedItems.stream().filter(i -> preparedIds.contains(i.itemId())).toList();
        }

        public record BOMItemEntry(
            ResourceLocation itemId,
            String displayName,
            int totalAmount,
            int stackCount,
            int remainder,
            Category category,
            List<String> usedByMachines
        ) {
            @Override
            public String displayName() {
                return Names.resolve(itemId, displayName);
            }

            public String formatStackCount() {
                if (totalAmount <= 0) return "0";
                if (stackCount > 0 && remainder > 0) return String.format(Locale.ROOT, "%d stacks + %d (%d)", stackCount, remainder, totalAmount);
                if (stackCount > 0) return String.format(Locale.ROOT, "%d stacks (%d)", stackCount, totalAmount);
                return String.format(Locale.ROOT, "%d items", totalAmount);
            }

            public ItemStack resolveItemStack() {
                return Names.resolveItemStack(itemId);
            }
        }

        public record MachineBOMContribution(
            CoreModelNode node,
            String machineName,
            int physicalMachineCount,
            List<StructurePart> requiredParts
        ) {}
    }

    /**
     * Multiblock shapes by controller id, read from the mod adapters (GregTech's machine registry) and the recipe viewers.
     */
    public static class Structures {

        private static final Map<ResourceLocation, StructureDef> STRUCTURES = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, List<StructureDef>> STRUCTURE_VARIANTS = new ConcurrentHashMap<>();
        private static final Set<ResourceLocation> NEGATIVE_CACHE = ConcurrentHashMap.newKeySet();
        private static volatile boolean initialized = false;
        private static volatile boolean initializing = false;

        public static void clear() {
            STRUCTURES.clear();
            STRUCTURE_VARIANTS.clear();
            NEGATIVE_CACHE.clear();
            initialized = false;
            initializing = false;
        }

        public static void invalidateTextCaches() {
            clear();
            for (CoreMods.Adapter adapter : CoreMods.getAllLoadedAdapters()) adapter.invalidateTextCaches();
        }

        public static boolean isInitialized() {
            return initialized;
        }

        public static void initialize() {
            if (initialized) return;
            synchronized (Structures.class) {
                if (initialized || initializing) return;
                initializing = true;
                try {
                    for (CoreMods.Adapter adapter : CoreMods.getAllLoadedAdapters()) {
                        try {
                            adapter.scanMultiblockStructures();
                        } catch (Throwable t) {
                            CalcBoard.LOGGER.warn("[GTCalcBoard] [Structures] Adapter '{}' scanMultiblockStructures failed: {}", adapter.getModId(), t.getMessage());
                        }
                    }
                    CoreMods.ViewerBridges.getActiveBridges().forEach(b -> b.discoverMultiblockStructures(def -> {
                        if (def != null && def.controllerId() != null) {
                            STRUCTURES.put(def.controllerId(), mergeStructureDefs(STRUCTURES.get(def.controllerId()), def));
                        }
                    }));
                } catch (Throwable ignored) {
                } finally {
                    initialized = true;
                    initializing = false;
                    try {
                        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(new CoreModelEvents.CatalogLifecycle.MultiblocksReady(STRUCTURES.size()));
                    } catch (Throwable ignored) {}
                }
            }
        }

        public static java.util.concurrent.CompletableFuture<Void> initializeAsync() {
            if (initialized || initializing) return java.util.concurrent.CompletableFuture.completedFuture(null);
            return java.util.concurrent.CompletableFuture.runAsync(Structures::initialize, net.minecraft.Util.backgroundExecutor());
        }

        /** Registers under the controller id and under its "multiblock_info/" alias. */
        public static void registerStructure(StructureDef canonicalDef, List<StructureDef> variants) {
            if (canonicalDef == null || canonicalDef.controllerId() == null) return;
            ResourceLocation controllerId = canonicalDef.controllerId();
            ResourceLocation infoAlias = ResourceLocation.tryParse(controllerId.getNamespace() + ":multiblock_info/" + controllerId.getPath());
            for (ResourceLocation id : new ResourceLocation[]{controllerId, infoAlias}) {
                if (id == null) continue;
                NEGATIVE_CACHE.remove(id);
                STRUCTURES.put(id, canonicalDef);
                if (variants != null && !variants.isEmpty()) STRUCTURE_VARIANTS.put(id, variants);
            }
        }

        /** "ns:a/b/name" becomes "ns:name"; null if there is no slash. */
        private static ResourceLocation withoutFolder(ResourceLocation id) {
            String path = id.getPath();
            return path.contains("/") ? ResourceLocation.tryParse(id.getNamespace() + ":" + path.substring(path.lastIndexOf('/') + 1)) : null;
        }

        public static StructureDef getStructureCached(ResourceLocation id) {
            if (id == null) return null;
            StructureDef def = STRUCTURES.get(id);
            if (def != null) return def;
            ResourceLocation stripped = withoutFolder(id);
            return stripped != null ? STRUCTURES.get(stripped) : null;
        }

        /** Asks the adapters for shapes not seen yet, and remembers misses. */
        public static StructureDef getStructure(ResourceLocation id) {
            if (!initialized && !initializing) initializeAsync();
            if (id == null) return null;
            StructureDef def = getStructureCached(id);
            if (def != null) return def;
            if (NEGATIVE_CACHE.contains(id)) return null;
            for (CoreMods.Adapter adapter : CoreMods.getAllLoadedAdapters()) {
                try {
                    StructureDef scanned = adapter.scanMultiblockStructure(id);
                    if (scanned != null) {
                        STRUCTURES.put(id, scanned);
                        return scanned;
                    }
                } catch (Throwable ignored) {}
            }
            NEGATIVE_CACHE.add(id);
            return null;
        }

        /** The first shape variant with enough hatch and bus slots, else the last (largest) one. */
        public static StructureDef getMatchingStructure(ResourceLocation id, int requiredFluidOut, int requiredItemOut, int requiredFluidIn, int requiredItemIn) {
            if (!initialized && !initializing) initializeAsync();
            if (id == null) return null;
            List<StructureDef> variants = STRUCTURE_VARIANTS.get(id);
            if (variants == null || variants.isEmpty()) {
                ResourceLocation stripped = withoutFolder(id);
                if (stripped != null) variants = STRUCTURE_VARIANTS.get(stripped);
            }
            if (variants == null || variants.isEmpty()) return getStructure(id);
            for (StructureDef def : variants) {
                if (def.outputHatchSlotCount() >= requiredFluidOut && def.outputBusSlotCount() >= requiredItemOut
                        && def.inputHatchSlotCount() >= requiredFluidIn && def.inputBusSlotCount() >= requiredItemIn) {
                    return def;
                }
            }
            return variants.get(variants.size() - 1);
        }

        private static StructureDef mergeStructureDefs(StructureDef existing, StructureDef emiDef) {
            if (existing == null) return emiDef;
            Set<String> mergedAbilities = new HashSet<>(existing.allowedAbilities());
            mergedAbilities.addAll(emiDef.allowedAbilities());
            Set<ResourceLocation> mergedCandidates = new HashSet<>(existing.candidateBlocks());
            mergedCandidates.addAll(emiDef.candidateBlocks());
            return new StructureDef(
                    existing.controllerId(),
                    existing.controllerName(),
                    existing.parts().size() >= emiDef.parts().size() ? existing.parts() : emiDef.parts(),
                    Math.max(existing.coilSlotCount(), emiDef.coilSlotCount()),
                    Math.max(existing.energyHatchSlotCount(), emiDef.energyHatchSlotCount()),
                    Math.max(existing.inputBusSlotCount(), emiDef.inputBusSlotCount()),
                    Math.max(existing.outputBusSlotCount(), emiDef.outputBusSlotCount()),
                    Math.max(existing.inputHatchSlotCount(), emiDef.inputHatchSlotCount()),
                    Math.max(existing.outputHatchSlotCount(), emiDef.outputHatchSlotCount()),
                    Math.max(existing.maintenanceSlotCount(), emiDef.maintenanceSlotCount()),
                    Collections.unmodifiableSet(mergedAbilities),
                    Collections.unmodifiableSet(mergedCandidates)
            );
        }

        public static class StructureSlotCounts {
            public int coilSlots = 0;
            public int energyHatchSlots = 0;
            public int inputBusSlots = 0;
            public int outputBusSlots = 0;
            public int inputHatchSlots = 0;
            public int outputHatchSlots = 0;
            public int maintenanceSlots = 0;
        }

        public static Category classifyPart(ResourceLocation itemId) {
            return itemId == null ? Category.OTHER : CoreMods.classifyBOMPart(itemId);
        }

        /** "large_chemical_reactor" becomes "Large Chemical Reactor". */
        public static String formatMachineName(String raw) {
            if (raw == null || raw.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (String p : raw.split("_")) {
                if (p.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" ");
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
            return sb.toString();
        }
    }

    /** A multiblock's parts and how many hatch/bus/coil slots it has. */
    public record StructureDef(
        ResourceLocation controllerId,
        String controllerName,
        List<StructurePart> parts,
        int coilSlotCount,
        int energyHatchSlotCount,
        int inputBusSlotCount,
        int outputBusSlotCount,
        int inputHatchSlotCount,
        int outputHatchSlotCount,
        int maintenanceSlotCount,
        Set<String> allowedAbilities,
        Set<ResourceLocation> candidateBlocks
    ) {
        public StructureDef(ResourceLocation controllerId, String controllerName, List<StructurePart> parts, int coilSlotCount,
                            int energyHatchSlotCount, int inputBusSlotCount, int outputBusSlotCount, int inputHatchSlotCount,
                            int outputHatchSlotCount, int maintenanceSlotCount) {
            this(controllerId, controllerName, parts, coilSlotCount, energyHatchSlotCount, inputBusSlotCount, outputBusSlotCount,
                    inputHatchSlotCount, outputHatchSlotCount, maintenanceSlotCount, Set.of(), Set.of());
        }

        /** STEAM and STEAM_IMPORT_FLUIDS count as the same ability. */
        public boolean supportsAbility(String abilityName) {
            if (abilityName == null || allowedAbilities == null) return false;
            String upper = abilityName.toUpperCase(Locale.ROOT);
            return allowedAbilities.contains(upper)
                    || ("STEAM_IMPORT_FLUIDS".equals(upper) && allowedAbilities.contains("STEAM"))
                    || ("STEAM".equals(upper) && allowedAbilities.contains("STEAM_IMPORT_FLUIDS"));
        }

        public boolean isCandidateBlock(ResourceLocation blockId) {
            return blockId != null && candidateBlocks != null && candidateBlocks.contains(blockId);
        }
    }

    /** One part of a multiblock and how many are needed. */
    public record StructurePart(
        ResourceLocation itemId,
        String displayName,
        int amount,
        Category category
    ) {
        public ItemStack resolveItemStack() {
            return Names.resolveItemStack(itemId);
        }

        @Override
        public String displayName() {
            return Names.resolve(itemId, displayName);
        }
    }

    public enum Category {
        CASING,
        COIL,
        HATCH_BUS,
        CONTROLLER,
        OTHER
    }
}
