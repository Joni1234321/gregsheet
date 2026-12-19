package com.gtceu.calcboard;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Pure domain coordinator and quantity aggregator for Bill of Materials (BOM) calculations.
 * Delegates individual machine structure resolution to respective domain ApiMods.Adapter instances.
 */
public class ApiCatalogParts {

    public static Summary calculateBOM(List<ApiModelNode> nodes, boolean dualLowerTierEnergyHatches) {
        return calculateBOM(nodes, Collections.emptyList(), dualLowerTierEnergyHatches, HatchTierMode.MATCH_MACHINE);
    }

    public static Summary calculateBOM(List<ApiModelNode> nodes, boolean dualLowerTierEnergyHatches, HatchTierMode hatchTierMode) {
        return calculateBOM(nodes, Collections.emptyList(), dualLowerTierEnergyHatches, hatchTierMode);
    }

    public static Summary calculateBOM(ApiModelGraph graph, boolean dualLowerTierEnergyHatches) {
        if (graph == null) return new Summary(List.of(), List.of(), 0, 0);
        return calculateBOM(graph.getNodes(), graph.getFrames(), dualLowerTierEnergyHatches, HatchTierMode.MATCH_MACHINE);
    }

    public static Summary calculateBOM(ApiModelGraph graph, boolean dualLowerTierEnergyHatches, HatchTierMode hatchTierMode) {
        if (graph == null) return new Summary(List.of(), List.of(), 0, 0);
        return calculateBOM(graph.getNodes(), graph.getFrames(), dualLowerTierEnergyHatches, hatchTierMode);
    }

    public static Summary calculateBOM(List<ApiModelNode> inputNodes, List<ApiModelBox> inputFrames, boolean dualLowerTierEnergyHatches) {
        return calculateBOM(inputNodes, inputFrames, dualLowerTierEnergyHatches, HatchTierMode.MATCH_MACHINE);
    }

    public static Summary calculateBOM(List<ApiModelNode> inputNodes, List<ApiModelBox> inputFrames, boolean dualLowerTierEnergyHatches, HatchTierMode hatchTierMode) {
        if (inputNodes == null || inputNodes.isEmpty()) {
            return new Summary(List.of(), List.of(), 0, 0);
        }

        List<ApiModelNode> nodes = new ArrayList<>();
        List<ApiModelBox> frames = new ArrayList<>();
        flattenNodesAndFrames(inputNodes, inputFrames, 1.0, nodes, frames);

        if (nodes.isEmpty()) {
            return new Summary(List.of(), List.of(), 0, 0);
        }

        Map<ResourceLocation, ItemAggregationBuilder> itemMap = new LinkedHashMap<>();
        List<Summary.MachineBOMContribution> machineContributions = new ArrayList<>();
        int totalMultiblocks = 0;

        Map<String, Integer> sharedFrameMasterCounts = new HashMap<>();
        Set<String> sharedFrameSlavesToSkip = new HashSet<>();
        processSharedMachineFrames(frames, nodes, sharedFrameMasterCounts, sharedFrameSlavesToSkip);

        HatchTierMode tierMode = hatchTierMode != null ? hatchTierMode : HatchTierMode.MATCH_MACHINE;

        for (ApiModelNode node : nodes) {
            if (node == null || node.isReroute()) continue;
            if (sharedFrameSlavesToSkip.contains(node.getId())) continue;

            if (shouldSkipNonMasterCompoundNode(node, nodes)) {
                continue;
            }

            ApiMods.Adapter adapter = ApiMods.getAdapterForNode(node);
            List<StructurePart> resolvedParts = adapter != null
                    ? adapter.resolveStructureParts(node, dualLowerTierEnergyHatches, tierMode)
                    : List.of();

            if (resolvedParts.isEmpty()) continue;

            int machineCount = sharedFrameMasterCounts.containsKey(node.getId())
                    ? sharedFrameMasterCounts.get(node.getId())
                    : Math.max(1, (int) Math.ceil(node.getMachineCount()));
            int mbCount = adapter != null ? adapter.getMultiblockCount(node, machineCount) : machineCount;
            totalMultiblocks += mbCount;

            ResourceLocation machineId = node.getMachineIcon();
            if (machineId == null && !node.getAvailableWorkstations().isEmpty()) {
                machineId = node.getAvailableWorkstations().get(0);
            }

            String machineName = node.getName() != null && !node.getName().isBlank()
                    ? node.getName()
                    : (machineId != null ? resolveDisplayName(machineId) : "Machine");

            machineContributions.add(new Summary.MachineBOMContribution(
                    node,
                    machineName,
                    machineCount,
                    resolvedParts
            ));

            String machineUsageStr = String.format(Locale.ROOT, "%s (x%d)", machineName, machineCount);

            for (StructurePart part : resolvedParts) {
                if (part == null || part.itemId() == null) continue;
                if (part.itemId().getPath().equals("air") || part.itemId().toString().equals("minecraft:air")) continue;
                int totalForNode = part.amount() * machineCount;
                ItemAggregationBuilder builder = itemMap.computeIfAbsent(part.itemId(), k -> new ItemAggregationBuilder(
                        part.itemId(),
                        part.displayName(),
                        part.category()
                ));
                builder.totalAmount += totalForNode;
                if (!builder.usedByMachines.contains(machineUsageStr)) {
                    builder.usedByMachines.add(machineUsageStr);
                }
            }
        }

        List<Summary.BOMItemEntry> aggregatedItems = new ArrayList<>();
        for (ItemAggregationBuilder b : itemMap.values()) {
            int stackSize = 64;
            int s = b.totalAmount / stackSize;
            int r = b.totalAmount % stackSize;
            aggregatedItems.add(new Summary.BOMItemEntry(
                    b.itemId,
                    b.displayName,
                    b.totalAmount,
                    s,
                    r,
                    b.category,
                    b.usedByMachines
            ));
        }

        // Sort: Category priority (CONTROLLER -> CASING -> COIL -> HATCH_BUS -> OTHER) then totalAmount desc
        aggregatedItems.sort((a, b) -> {
            int catComp = Integer.compare(a.category().ordinal(), b.category().ordinal());
            if (catComp != 0) return catComp;
            return Integer.compare(b.totalAmount(), a.totalAmount());
        });

        return new Summary(
                aggregatedItems,
                machineContributions,
                totalMultiblocks,
                aggregatedItems.size()
        );
    }

    private static String resolveDisplayName(ResourceLocation id) {
        if (id == null) return "";
        return Names.resolve(id, "");
    }

    private static class ItemAggregationBuilder {
        ResourceLocation itemId;
        String displayName;
        Category category;
        int totalAmount = 0;
        List<String> usedByMachines = new ArrayList<>();

        ItemAggregationBuilder(ResourceLocation itemId, String displayName, Category category) {
            this.itemId = itemId;
            this.displayName = displayName;
            this.category = category;
        }
    }

    private static final int MAX_MODULE_DEPTH = 16;

    private static void flattenNodesAndFrames(
            List<ApiModelNode> sourceNodes,
            List<ApiModelBox> sourceFrames,
            double parentMultiplier,
            List<ApiModelNode> flatNodes,
            List<ApiModelBox> flatFrames
    ) {
        flattenNodesAndFrames(
                sourceNodes,
                sourceFrames,
                parentMultiplier,
                flatNodes,
                flatFrames,
                0,
                Collections.newSetFromMap(new IdentityHashMap<>())
        );
    }

    private static void flattenNodesAndFrames(
            List<ApiModelNode> sourceNodes,
            List<ApiModelBox> sourceFrames,
            double parentMultiplier,
            List<ApiModelNode> flatNodes,
            List<ApiModelBox> flatFrames,
            int depth,
            Set<ApiModelGraph> visitedGraphs
    ) {
        if (sourceNodes == null || depth > MAX_MODULE_DEPTH) return;
        if (sourceFrames != null) {
            flatFrames.addAll(sourceFrames);
        }

        for (ApiModelNode node : sourceNodes) {
            if (node == null || node.isReroute()) continue;

            if (node.isModule()) {
                ApiModelGraph subGraph = node.getSubGraph();
                if (subGraph != null && visitedGraphs.add(subGraph)) {
                    double moduleMultiplier = parentMultiplier * Math.max(1.0, node.getMachineCount());
                    flattenNodesAndFrames(
                            subGraph.getNodes(),
                            subGraph.getFrames(),
                            moduleMultiplier,
                            flatNodes,
                            flatFrames,
                            depth + 1,
                            visitedGraphs
                    );
                }
            } else {
                if (Math.abs(parentMultiplier - 1.0) > 0.0001) {
                    ApiModelNode scaled = node.copy();
                    scaled.setMachineCount(node.getMachineCount() * parentMultiplier);
                    flatNodes.add(scaled);
                } else {
                    flatNodes.add(node);
                }
            }
        }
    }

    private static void processSharedMachineFrames(
            Collection<ApiModelBox> frames,
            Collection<ApiModelNode> nodes,
            Map<String, Integer> masterCounts,
            Set<String> slavesToSkip
    ) {
        if (frames == null) return;
        for (ApiModelBox frame : frames) {
            processSingleSharedFrame(frame, nodes, masterCounts, slavesToSkip);
        }
    }

    private static void processSingleSharedFrame(
            ApiModelBox frame,
            Collection<ApiModelNode> nodes,
            Map<String, Integer> masterCounts,
            Set<String> slavesToSkip
    ) {
        if (frame == null || !frame.isSharedMachineFrame()) return;
        List<ApiModelNode> enclosedNodes = frame.getEnclosedNodes(nodes);
        if (enclosedNodes.isEmpty()) return;

        Map<String, List<ApiModelNode>> machineGroups = groupNodesBySignature(enclosedNodes);
        for (List<ApiModelNode> group : machineGroups.values()) {
            aggregateSharedGroup(group, masterCounts, slavesToSkip);
        }
    }

    private static Map<String, List<ApiModelNode>> groupNodesBySignature(List<ApiModelNode> enclosedNodes) {
        Map<String, List<ApiModelNode>> machineGroups = new LinkedHashMap<>();
        for (ApiModelNode n : enclosedNodes) {
            if (n == null || n.isReroute()) continue;
            String groupKey = getNodeSignature(n);
            machineGroups.computeIfAbsent(groupKey, k -> new ArrayList<>()).add(n);
        }
        return machineGroups;
    }

    private static String getNodeSignature(ApiModelNode n) {
        ResourceLocation icon = n.getMachineIcon();
        if (icon == null && !n.getAvailableWorkstations().isEmpty()) {
            icon = n.getAvailableWorkstations().get(0);
        }
        String tierName = n.getTargetTier() != null ? n.getTargetTier().name() : "default";
        return (icon != null ? icon.toString() : "unknown") + "@" + tierName;
    }

    private static void aggregateSharedGroup(
            List<ApiModelNode> group,
            Map<String, Integer> masterCounts,
            Set<String> slavesToSkip
    ) {
        if (group == null || group.isEmpty()) return;
        double totalDuty = 0.0;
        for (ApiModelNode n : group) {
            if (n.isOperational()) {
                totalDuty += n.getMachineCount();
            }
        }
        int reqMachines = Math.max(1, (int) Math.ceil(totalDuty - 0.00001));
        ApiModelNode master = group.get(0);
        masterCounts.put(master.getId(), reqMachines);
        for (int i = 1; i < group.size(); i++) {
            slavesToSkip.add(group.get(i).getId());
        }
    }

    private static boolean shouldSkipNonMasterCompoundNode(ApiModelNode node, Collection<ApiModelNode> nodes) {
        if (!node.isCompoundNode() || node.isCompoundMaster()) {
            return false;
        }

        boolean isSingleMultiblockCluster = node.isMultiblock()
                || ApiCatalogMultiblocks.isMultiblock(node.getMachineIcon())
                || (node.getMultiblockWorkstation() != null && ApiCatalogMultiblocks.isMultiblock(node.getMultiblockWorkstation()));

        if (isSingleMultiblockCluster) {
            return true;
        }

        return sharesMachineWithMaster(node, nodes);
    }

    private static boolean sharesMachineWithMaster(ApiModelNode node, Collection<ApiModelNode> nodes) {
        String groupId = node.getCompoundGroupId();
        if (groupId == null) {
            return false;
        }
        ApiModelNode master = findCompoundMaster(groupId, nodes);
        return master != null && Objects.equals(node.getMachineIcon(), master.getMachineIcon());
    }

    private static ApiModelNode findCompoundMaster(String compoundGroupId, Collection<ApiModelNode> nodes) {
        for (ApiModelNode other : nodes) {
            if (other != null && compoundGroupId.equals(other.getCompoundGroupId()) && other.isCompoundMaster()) {
                return other;
            }
        }
        return null;
    }

    /**
     * Utility for resolving deterministic display names and ItemStacks for multiblock BOM entries.
     */
    public static final class Names {

        private Names() {}

        @SuppressWarnings("deprecation")
        public static ItemStack resolveItemStack(ResourceLocation itemId) {
            if (itemId == null) return ItemStack.EMPTY;
            try {
                if (ForgeRegistries.ITEMS != null) {
                    var item = ForgeRegistries.ITEMS.getValue(itemId);
                    if (item != null) {
                        return new ItemStack(item);
                    }
                }
            } catch (Throwable ignored) {}
            try {
                if (net.minecraft.core.registries.BuiltInRegistries.ITEM != null) {
                    var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(itemId);
                    if (item != null && item != net.minecraft.world.item.Items.AIR) {
                        return new ItemStack(item);
                    }
                }
            } catch (Throwable ignored) {}
            return ItemStack.EMPTY;
        }

        public static String resolve(ResourceLocation itemId, String fallbackName) {
            ItemStack is = resolveItemStack(itemId);
            if (!is.isEmpty()) {
                try {
                    String hoverName = is.getHoverName().getString();
                    if (isValidDisplayName(hoverName)) {
                        return hoverName;
                    }
                } catch (Throwable ignored) {}
            }

            String blockName = resolveFromBlockRegistry(itemId);
            if (blockName != null) {
                return blockName;
            }

            if (itemId != null) {
                try {
                    String blockTrans = Component.translatable(itemId.toLanguageKey("block")).getString();
                    if (isValidDisplayName(blockTrans)) {
                        return blockTrans;
                    }
                    String itemTrans = Component.translatable(itemId.toLanguageKey("item")).getString();
                    if (isValidDisplayName(itemTrans)) {
                        return itemTrans;
                    }
                } catch (Throwable ignored) {}
            }

            if (isValidDisplayName(fallbackName)) {
                return fallbackName;
            }

            if (itemId != null) {
                return Structures.formatMachineName(itemId.getPath());
            }

            return "Unknown";
        }

        private static String resolveFromBlockRegistry(ResourceLocation itemId) {
            if (itemId == null || ForgeRegistries.BLOCKS == null) return null;
            try {
                var blk = ForgeRegistries.BLOCKS.getValue(itemId);
                if (blk != null && blk != Blocks.AIR) {
                    String bName = blk.getName().getString();
                    if (isValidDisplayName(bName)) {
                        return bName;
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }

        public static boolean isValidDisplayName(String name) {
            if (name == null || name.isBlank()) return false;
            return !name.startsWith("block.") && !name.startsWith("item.")
                    && !name.startsWith("tagprefix.") && !name.startsWith("gtceu.")
                    && !name.contains(".gtceu.") && !name.equals("tagprefix.frame");
        }
    }

    /**
     * Strategy mode for selecting Input/Output bus and hatch tiers in Multiblock Bill of Materials (BOM).
     */
    public enum HatchTierMode {
        /**
         * Matches the machine's operating voltage tier (default behavior).
         */
        MATCH_MACHINE,

        /**
         * Automatically scales down buses and hatches to the minimum tier required by recipe item and fluid counts.
         */
        AUTO_MINIMUM,

        /**
         * Forces all Input/Output buses and hatches to LV tier.
         */
        FORCE_LV,

        /**
         * Forces all Input/Output buses and hatches to MV tier.
         */
        FORCE_MV,

        /**
         * Forces all Input/Output buses and hatches to HV tier.
         */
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
        public static Summary merge(java.util.Collection<Summary> summaries) {
            if (summaries == null || summaries.isEmpty()) {
                return new Summary(List.of(), List.of(), 0, 0);
            }
            if (summaries.size() == 1) {
                return summaries.iterator().next();
            }

            java.util.Map<ResourceLocation, MergedItemBuilder> itemMap = new java.util.LinkedHashMap<>();
            List<MachineBOMContribution> contributions = new java.util.ArrayList<>();
            int totalMultiblocks = 0;

            for (Summary s : summaries) {
                if (s == null) continue;
                totalMultiblocks += s.totalMultiblockCount();
                contributions.addAll(s.machineContributions());

                for (BOMItemEntry item : s.aggregatedItems()) {
                    mergeSingleItem(item, itemMap);
                }
            }

            List<BOMItemEntry> aggregated = new java.util.ArrayList<>();
            int stackSize = 64;
            for (MergedItemBuilder b : itemMap.values()) {
                int s = b.totalAmount / stackSize;
                int r = b.totalAmount % stackSize;
                aggregated.add(new BOMItemEntry(
                        b.itemId,
                        b.displayName,
                        b.totalAmount,
                        s,
                        r,
                        b.category,
                        java.util.Collections.unmodifiableList(b.usedByMachines)
                ));
            }

            return new Summary(
                    java.util.Collections.unmodifiableList(aggregated),
                    java.util.Collections.unmodifiableList(contributions),
                    totalMultiblocks,
                    aggregated.size()
            );
        }

        /**
         * Returns a new summary excluding items that have already been marked as prepared.
         *
         * @param preparedIds set of prepared item resource locations
         * @return filtered summary containing only remaining required items
         */
        public Summary filterPrepared(java.util.Set<ResourceLocation> preparedIds) {
            if (preparedIds == null || preparedIds.isEmpty()) {
                return this;
            }
            List<BOMItemEntry> remaining = new java.util.ArrayList<>();
            for (BOMItemEntry item : this.aggregatedItems) {
                if (!preparedIds.contains(item.itemId())) {
                    remaining.add(item);
                }
            }
            return new Summary(
                    java.util.Collections.unmodifiableList(remaining),
                    this.machineContributions,
                    this.totalMultiblockCount,
                    remaining.size()
            );
        }

        /**
         * Extracts items that match the given set of prepared resource locations.
         *
         * @param preparedIds set of prepared item resource locations
         * @return unmodifiable list of prepared item entries
         */
        public List<BOMItemEntry> getPreparedItems(java.util.Set<ResourceLocation> preparedIds) {
            if (preparedIds == null || preparedIds.isEmpty()) {
                return List.of();
            }
            List<BOMItemEntry> prepared = new java.util.ArrayList<>();
            for (BOMItemEntry item : this.aggregatedItems) {
                if (preparedIds.contains(item.itemId())) {
                    prepared.add(item);
                }
            }
            return java.util.Collections.unmodifiableList(prepared);
        }

        private static void mergeSingleItem(BOMItemEntry item, java.util.Map<ResourceLocation, MergedItemBuilder> itemMap) {
            if (item == null || item.itemId() == null) return;
            MergedItemBuilder builder = itemMap.computeIfAbsent(item.itemId(), k -> new MergedItemBuilder(
                    item.itemId(), item.displayName(), item.category()
            ));
            builder.totalAmount += item.totalAmount();
            for (String m : item.usedByMachines()) {
                if (!builder.usedByMachines.contains(m)) {
                    builder.usedByMachines.add(m);
                }
            }
        }

        private static class MergedItemBuilder {
            final ResourceLocation itemId;
            final String displayName;
            final Category category;
            int totalAmount = 0;
            final List<String> usedByMachines = new java.util.ArrayList<>();

            MergedItemBuilder(ResourceLocation itemId, String displayName, Category category) {
                this.itemId = itemId;
                this.displayName = displayName;
                this.category = category;
            }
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
                return Names.resolve(itemId, this.displayName);
            }

            public static boolean isValidDisplayName(String name) {
                return Names.isValidDisplayName(name);
            }

            public String formatStackCount() {
                if (totalAmount <= 0) return "0";
                if (stackCount > 0 && remainder > 0) {
                    return String.format(Locale.ROOT, "%d stacks + %d (%d)", stackCount, remainder, totalAmount);
                } else if (stackCount > 0) {
                    return String.format(Locale.ROOT, "%d stacks (%d)", stackCount, totalAmount);
                } else {
                    return String.format(Locale.ROOT, "%d items", totalAmount);
                }
            }

            public ItemStack resolveItemStack() {
                return Names.resolveItemStack(itemId);
            }
        }

        public record MachineBOMContribution(
            ApiModelNode node,
            String machineName,
            int physicalMachineCount,
            List<StructurePart> requiredParts
        ) {}
    }

    /**
     * Catalog indexer for GTCEu Multiblock Structure blueprints.
     * Deductively extracts 3D shape blocks from GTCEu's MultiblockMachineDefinition registry
     * and falls back to EMI multiblock recipes where appropriate.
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
            for (ApiMods.Adapter adapter : ApiMods.getAllLoadedAdapters()) {
                adapter.invalidateTextCaches();
            }
        }

        public static void clearStructure(ResourceLocation id) {
            if (id == null) return;
            STRUCTURES.remove(id);
            STRUCTURE_VARIANTS.remove(id);
            NEGATIVE_CACHE.remove(id);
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
                    scanAdapterMultiblockStructures();
                    scanEmiMultiblockInfo();
                } catch (Throwable ignored) {
                } finally {
                    initialized = true;
                    initializing = false;
                    postMultiblocksReadyEvent();
                }
            }
        }

        private static void scanAdapterMultiblockStructures() {
            for (ApiMods.Adapter adapter : ApiMods.getAllLoadedAdapters()) {
                try {
                    adapter.scanMultiblockStructures();
                } catch (Throwable t) {
                    com.gtceu.calcboard.CalcBoard.LOGGER.warn(
                            "[GTCalcBoard] [Structures] Adapter '{}' scanMultiblockStructures failed: {}",
                            adapter.getModId(), t.getMessage()
                    );
                }
            }
        }

        private static void scanEmiMultiblockInfo() {
            if (!com.gtceu.calcboard.ApiUtil.ModCompat.isEmiLoaded()) return;
            if (com.gtceu.calcboard.IntegrationEmi.Lifecycle.isEmiRecipeBakingComplete()) {
                scanEmiMultiblockRecipes();
            } else {
                com.gtceu.calcboard.IntegrationEmi.Lifecycle.runWhenEmiReady(Structures::scanEmiMultiblockRecipes);
            }
        }

        private static void postMultiblocksReadyEvent() {
            try {
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(
                        new com.gtceu.calcboard.ApiModelEvents.CatalogLifecycle.MultiblocksReady(STRUCTURES.size())
                );
            } catch (Throwable ignored) {}
        }

        public static java.util.concurrent.CompletableFuture<Void> initializeAsync() {
            if (initialized || initializing) return java.util.concurrent.CompletableFuture.completedFuture(null);
            return java.util.concurrent.CompletableFuture.runAsync(Structures::initialize, net.minecraft.Util.backgroundExecutor());
        }

        public static void registerManualStructure(StructureDef def) {
            if (def != null && def.controllerId() != null) {
                NEGATIVE_CACHE.remove(def.controllerId());
                STRUCTURES.put(def.controllerId(), def);
                STRUCTURE_VARIANTS.computeIfAbsent(def.controllerId(), k -> new ArrayList<>()).add(def);
            }
        }

        public static void registerStructure(StructureDef canonicalDef, List<StructureDef> variants) {
            if (canonicalDef == null || canonicalDef.controllerId() == null) return;
            ResourceLocation controllerId = canonicalDef.controllerId();
            NEGATIVE_CACHE.remove(controllerId);
            STRUCTURES.put(controllerId, canonicalDef);
            if (variants != null && !variants.isEmpty()) {
                STRUCTURE_VARIANTS.put(controllerId, variants);
            }
            ResourceLocation infoAlias = ResourceLocation.tryParse(controllerId.getNamespace() + ":multiblock_info/" + controllerId.getPath());
            if (infoAlias != null) {
                NEGATIVE_CACHE.remove(infoAlias);
                STRUCTURES.put(infoAlias, canonicalDef);
                if (variants != null && !variants.isEmpty()) {
                    STRUCTURE_VARIANTS.put(infoAlias, variants);
                }
            }
        }

        public static StructureDef getStructureCached(ResourceLocation id) {
            if (id == null) return null;
            StructureDef def = STRUCTURES.get(id);
            if (def != null) return def;

            String path = id.getPath();
            if (path.contains("/")) {
                String machineName = path.substring(path.lastIndexOf('/') + 1);
                ResourceLocation stripped = ResourceLocation.tryParse(id.getNamespace() + ":" + machineName);
                if (stripped != null) {
                    return STRUCTURES.get(stripped);
                }
            }
            return null;
        }

        public static StructureDef getStructure(ResourceLocation id) {
            if (!initialized && !initializing) {
                initializeAsync();
            }
            if (id == null) return null;
            StructureDef def = getStructureCached(id);
            if (def != null) return def;
            if (NEGATIVE_CACHE.contains(id)) return null;

            StructureDef scanned = scanStructureFromAdapters(id);
            if (scanned != null) {
                STRUCTURES.put(id, scanned);
                return scanned;
            }
            NEGATIVE_CACHE.add(id);
            return null;
        }

        private static StructureDef scanStructureFromAdapters(ResourceLocation id) {
            for (ApiMods.Adapter adapter : ApiMods.getAllLoadedAdapters()) {
                try {
                    StructureDef scanned = adapter.scanMultiblockStructure(id);
                    if (scanned != null) return scanned;
                } catch (Throwable ignored) {}
            }
            return null;
        }

        /**
         * Finds the best-fitting multiblock shape variant that satisfies the required port counts.
         */
        public static StructureDef getMatchingStructure(ResourceLocation id, int requiredFluidOut, int requiredItemOut, int requiredFluidIn, int requiredItemIn) {
            if (!initialized && !initializing) {
                initializeAsync();
            }
            if (id == null) return null;
            List<StructureDef> variants = STRUCTURE_VARIANTS.get(id);
            if (variants == null || variants.isEmpty()) {
                String path = id.getPath();
                if (path.contains("/")) {
                    String machineName = path.substring(path.lastIndexOf('/') + 1);
                    ResourceLocation stripped = ResourceLocation.tryParse(id.getNamespace() + ":" + machineName);
                    if (stripped != null) {
                        variants = STRUCTURE_VARIANTS.get(stripped);
                    }
                }
            }

            if (variants == null || variants.isEmpty()) {
                return getStructure(id);
            }

            StructureDef bestFit = null;
            for (StructureDef def : variants) {
                if (def.outputHatchSlotCount() >= requiredFluidOut
                        && def.outputBusSlotCount() >= requiredItemOut
                        && def.inputHatchSlotCount() >= requiredFluidIn
                        && def.inputBusSlotCount() >= requiredItemIn) {
                    bestFit = def;
                    break;
                }
            }

            if (bestFit == null) {
                bestFit = variants.get(variants.size() - 1);
            }

            return bestFit;
        }

        private static void scanEmiMultiblockRecipes() {
            ApiMods.ViewerBridges.getActiveBridges().forEach(b -> b.discoverMultiblockStructures(def -> {
                if (def != null && def.controllerId() != null) {
                    StructureDef existing = STRUCTURES.get(def.controllerId());
                    STRUCTURES.put(def.controllerId(), mergeStructureDefs(existing, def));
                }
            }));
        }

        private static StructureDef mergeStructureDefs(StructureDef existing, StructureDef emiDef) {
            if (existing == null) return emiDef;
            Set<String> mergedAbilities = new HashSet<>(existing.allowedAbilities());
            mergedAbilities.addAll(emiDef.allowedAbilities());
            Set<ResourceLocation> mergedCandidates = new HashSet<>(existing.candidateBlocks());
            mergedCandidates.addAll(emiDef.candidateBlocks());
            List<StructurePart> parts = existing.parts().size() >= emiDef.parts().size() ? existing.parts() : emiDef.parts();
            return new StructureDef(
                    existing.controllerId(),
                    existing.controllerName(),
                    parts,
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
            if (itemId == null) return Category.OTHER;
            return ApiMods.classifyBOMPart(itemId);
        }

        public static String formatMachineName(String raw) {
            if (raw == null || raw.isEmpty()) return "";
            String[] parts = raw.split("_");
            StringBuilder sb = new StringBuilder();
            for (String p : parts) {
                if (p.isEmpty()) continue;
                if (sb.length() > 0) sb.append(" ");
                sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
            }
            return sb.toString();
        }
    }

    /**
     * Blueprint definition for a multiblock structure.
     */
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
        java.util.Set<String> allowedAbilities,
        java.util.Set<ResourceLocation> candidateBlocks
    ) {
        public StructureDef(
                ResourceLocation controllerId,
                String controllerName,
                List<StructurePart> parts,
                int coilSlotCount,
                int energyHatchSlotCount,
                int inputBusSlotCount,
                int outputBusSlotCount,
                int inputHatchSlotCount,
                int outputHatchSlotCount,
                int maintenanceSlotCount
        ) {
            this(controllerId, controllerName, parts, coilSlotCount, energyHatchSlotCount, inputBusSlotCount, outputBusSlotCount, inputHatchSlotCount, outputHatchSlotCount, maintenanceSlotCount, java.util.Set.of(), java.util.Set.of());
        }

        public boolean supportsAbility(String abilityName) {
            if (abilityName == null || allowedAbilities == null) return false;
            String upper = abilityName.toUpperCase(java.util.Locale.ROOT);
            if (allowedAbilities.contains(upper)) return true;
            if ("STEAM_IMPORT_FLUIDS".equals(upper) && allowedAbilities.contains("STEAM")) return true;
            if ("STEAM".equals(upper) && allowedAbilities.contains("STEAM_IMPORT_FLUIDS")) return true;
            return false;
        }

        public boolean isCandidateBlock(ResourceLocation blockId) {
            if (blockId == null || candidateBlocks == null) return false;
            return candidateBlocks.contains(blockId);
        }
    }

    /**
     * Represents a single component part in a multiblock structure recipe.
     */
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
            return Names.resolve(itemId, this.displayName);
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
