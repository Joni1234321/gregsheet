package com.gtceu.calcboard;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.menu.me.items.PatternEncodingTermMenu;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

public final class CompatAe2 {
    private CompatAe2() {}

    /**
     * High-performance O(K) precision ETA and bottleneck evaluation engine for AE2 autocrafting plans.
     */
    public static final class PlanEvaluator {

        private PlanEvaluator() {}

        public static PlanResult evaluate(Map<IPatternDetails, Long> patternTimes, int coProcessors) {
            if (patternTimes == null || patternTimes.isEmpty()) {
                return PlanResult.EMPTY;
            }

            Map<PatternId, Long> patternCounts = new HashMap<>();
            for (Map.Entry<IPatternDetails, Long> entry : patternTimes.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null && entry.getValue() > 0) {
                    patternCounts.put(PatternId.of(entry.getKey()), entry.getValue());
                }
            }

            return evaluatePatternCounts(patternCounts, coProcessors);
        }

        public static PlanResult evaluatePatternCounts(Map<PatternId, Long> patternCounts, int coProcessors) {
            if (patternCounts == null || patternCounts.isEmpty()) {
                return PlanResult.EMPTY;
            }

            Map<String, PagePlanDemand> demandMap = new LinkedHashMap<>();
            Patterns registry = Patterns.getInstance();

            Map<PatternId, CoreStoragePages.Page> directPages = new LinkedHashMap<>();
            for (PatternId pid : patternCounts.keySet()) {
                if (pid != null) {
                    registry.getDirectBoundPage(pid).ifPresent(p -> directPages.put(pid, p));
                }
            }

            Set<ResourceLocation> secondaryByproducts = new HashSet<>();
            for (Map.Entry<PatternId, CoreStoragePages.Page> entry : directPages.entrySet()) {
                ResourceLocation primaryId = entry.getKey().getPrimaryOutputId();
                Map<ResourceLocation, Double> outs = Patterns.extractAllPageOutputs(entry.getValue());
                for (ResourceLocation outId : outs.keySet()) {
                    if (!Objects.equals(outId, primaryId)) {
                        secondaryByproducts.add(outId);
                    }
                }
            }

            List<Map.Entry<PatternId, Long>> sortedEntries = new ArrayList<>(patternCounts.entrySet());
            sortedEntries.sort((e1, e2) -> {
                boolean e1IsByproduct = secondaryByproducts.contains(e1.getKey().getPrimaryOutputId());
                boolean e2IsByproduct = secondaryByproducts.contains(e2.getKey().getPrimaryOutputId());
                return Boolean.compare(e1IsByproduct, e2IsByproduct);
            });

            Map<ResourceLocation, Double> byproductPool = new HashMap<>();

            for (Map.Entry<PatternId, Long> entry : sortedEntries) {
                PatternId pid = entry.getKey();
                Long count = entry.getValue();
                if (pid == null || count == null || count <= 0) continue;

                Optional<CoreStoragePages.Page> directOpt = registry.getDirectBoundPage(pid);
                if (directOpt.isPresent()) {
                    CoreStoragePages.Page page = directOpt.get();
                    ResourceLocation outId = pid.getPrimaryOutputId();
                    double batchAmount = Patterns.findPageBatchOutputAmount(page, outId);

                    double credit = (outId != null) ? byproductPool.getOrDefault(outId, 0.0) : 0.0;
                    double netNeeded = Math.max(0.0, count - credit);
                    if (netNeeded > 0.0) {
                        long batches = (long) Math.ceil(netNeeded / Math.max(1.0, batchAmount));
                        PagePlanDemand demand = demandMap.computeIfAbsent(page.getId(), k -> new PagePlanDemand(page, pid));
                        demand.maxBatches += batches;
                        demand.totalCount += (long) Math.ceil(netNeeded);

                        accumulateByproducts(page, outId, batches, byproductPool);
                    }
                }
            }

            for (Map.Entry<PatternId, Long> entry : sortedEntries) {
                PatternId pid = entry.getKey();
                Long count = entry.getValue();
                if (pid == null || count == null || count <= 0) continue;

                if (registry.getDirectBoundPage(pid).isPresent()) {
                    continue;
                }

                ResourceLocation outId = pid.getPrimaryOutputId();
                double credit = (outId != null) ? byproductPool.getOrDefault(outId, 0.0) : 0.0;
                double netNeeded = Math.max(0.0, count - credit);
                if (netNeeded <= 0.0) {
                    continue;
                }

                Optional<CoreStoragePages.Page> secondaryOpt = registry.getBoundPage(pid);
                if (secondaryOpt.isPresent()) {
                    CoreStoragePages.Page page = secondaryOpt.get();
                    double batchAmount = Patterns.findPageBatchOutputAmount(page, outId);
                    long batches = (long) Math.ceil(netNeeded / Math.max(1.0, batchAmount));
                    PagePlanDemand demand = demandMap.computeIfAbsent(page.getId(), k -> new PagePlanDemand(page, pid));
                    demand.maxBatches += batches;
                    demand.totalCount += (long) Math.ceil(netNeeded);
                } else {
                    long batches = resolveFallbackBatches(pid, (long) Math.ceil(netNeeded));
                    PagePlanDemand demand = demandMap.computeIfAbsent("fallback:" + pid.getKey(), k -> new PagePlanDemand(null, pid));
                    demand.maxBatches += batches;
                    demand.totalCount += (long) Math.ceil(netNeeded);
                }
            }

            if (demandMap.isEmpty()) {
                return PlanResult.EMPTY;
            }

            List<PagePlanDemand> demandList = new ArrayList<>();
            List<PlanStep> steps = new ArrayList<>();

            for (PagePlanDemand demand : demandMap.values()) {
                if (demand.maxBatches <= 0) continue;
                ProcessingSpec spec = (demand.page != null)
                        ? PageDuration.evaluate(demand.page)
                        : createFallbackSpec(demand.patternId);

                int batches = (int) Math.ceil((double) demand.maxBatches / spec.effectiveParallel());
                double totalStepTicks = batches * spec.unitDurationTicks();

                demandList.add(demand);
                steps.add(new PlanStep(
                        demand.patternId,
                        spec.primaryOutputName(),
                        demand.totalCount,
                        batches,
                        spec.unitDurationTicks(),
                        spec.effectiveParallel(),
                        totalStepTicks,
                        spec.pageId(),
                        spec.pageName()
                ));
            }

            if (steps.isEmpty()) {
                return PlanResult.EMPTY;
            }

            return buildPipelinedResult(demandList, steps, coProcessors);
        }

        private static PlanResult buildPipelinedResult(List<PagePlanDemand> demands, List<PlanStep> steps, int coProcessors) {
            int n = steps.size();
            if (n == 0) return PlanResult.EMPTY;

            Map<String, List<Integer>> predecessors = new HashMap<>();
            for (int i = 0; i < n; i++) {
                predecessors.put(String.valueOf(i), new ArrayList<>());
            }

            for (int i = 0; i < n; i++) {
                PagePlanDemand consumerDemand = demands.get(i);
                Set<ResourceLocation> requiredInputs = (consumerDemand.page != null)
                        ? Patterns.extractAllPageInputs(consumerDemand.page)
                        : Collections.emptySet();

                if (requiredInputs.isEmpty()) continue;

                for (ResourceLocation reqIn : requiredInputs) {
                    collectPredecessorsForInput(i, reqIn, demands, predecessors);
                }
            }

            double[] tStart = new double[n];
            double[] tFinish = new double[n];
            boolean[] memoized = new boolean[n];
            boolean[] inStack = new boolean[n];

            for (int i = 0; i < n; i++) {
                computeStepTiming(i, steps, predecessors, tStart, tFinish, memoized, inStack);
            }

            double pipelinedTotalTicks = 0.0;
            double maxStepDuration = 0.0;
            String bottleneckName = "";
            String bottleneckPageId = "";

            for (int i = 0; i < n; i++) {
                PlanStep step = steps.get(i);
                pipelinedTotalTicks = Math.max(pipelinedTotalTicks, tFinish[i]);
                if (step.totalDurationTicks() > maxStepDuration) {
                    maxStepDuration = step.totalDurationTicks();
                    bottleneckName = step.stepName();
                    bottleneckPageId = step.boundPageId();
                }
            }

            long finalEtaTicks = (long) Math.ceil(pipelinedTotalTicks);
            double finalEtaSeconds = finalEtaTicks / 20.0;
            String formattedEta = formatEtaDuration(finalEtaSeconds);

            return new PlanResult(
                    finalEtaTicks,
                    finalEtaSeconds,
                    formattedEta,
                    bottleneckName,
                    bottleneckPageId,
                    steps,
                    coProcessors
            );
        }

        private static void computeStepTiming(int i, List<PlanStep> steps, Map<String, List<Integer>> predecessors,
                                              double[] tStart, double[] tFinish, boolean[] memoized, boolean[] inStack) {
            if (memoized[i]) return;
            if (inStack[i]) return;

            inStack[i] = true;
            PlanStep step = steps.get(i);
            List<Integer> preds = predecessors.get(String.valueOf(i));

            double maxPredStartPlusUnit = 0.0;
            double maxPredFinish = 0.0;
            boolean hasPreds = preds != null && !preds.isEmpty();

            if (hasPreds) {
                for (int p : preds) {
                    computeStepTiming(p, steps, predecessors, tStart, tFinish, memoized, inStack);
                    PlanStep pStep = steps.get(p);
                    maxPredStartPlusUnit = Math.max(maxPredStartPlusUnit, tStart[p] + pStep.unitDurationTicks());
                    maxPredFinish = Math.max(maxPredFinish, tFinish[p]);
                }
            }

            tStart[i] = hasPreds ? maxPredStartPlusUnit : 0.0;
            double selfFinish = tStart[i] + step.totalDurationTicks();
            double tailFinish = hasPreds ? (maxPredFinish + step.unitDurationTicks()) : selfFinish;
            tFinish[i] = Math.max(selfFinish, tailFinish);

            inStack[i] = false;
            memoized[i] = true;
        }

        private static long resolveFallbackBatches(PatternId patternId, long count) {
            if (count >= 100) {
                return (long) Math.ceil((double) count / 1000.0);
            }
            return count;
        }

        private static ProcessingSpec createFallbackSpec(PatternId patternId) {
            return new ProcessingSpec(
                    20.0,
                    1,
                    "",
                    "Standard Crafting",
                    patternId != null ? patternId.getDisplayName() : "Item"
            );
        }

        public static String formatEtaDuration(double seconds) {
            if (seconds <= 0.05) return "< 1s";
            if (seconds < 60.0) {
                return String.format(Locale.ROOT, "~%.1fs", seconds);
            }
            long totalSec = Math.round(seconds);
            long hours = totalSec / 3600;
            long mins = (totalSec % 3600) / 60;
            long secs = totalSec % 60;

            if (hours > 0) {
                return String.format(Locale.ROOT, "~%dh %dm %ds", hours, mins, secs);
            }
            return String.format(Locale.ROOT, "~%dm %ds", mins, secs);
        }

        private static void accumulateByproducts(
                CoreStoragePages.Page page,
                ResourceLocation outId,
                long batches,
                Map<ResourceLocation, Double> byproductPool
        ) {
            Map<ResourceLocation, Double> pageOutputs = Patterns.extractPageOutputsForPrimary(page, outId);
            for (Map.Entry<ResourceLocation, Double> po : pageOutputs.entrySet()) {
                if (!Objects.equals(po.getKey(), outId)) {
                    byproductPool.put(po.getKey(), byproductPool.getOrDefault(po.getKey(), 0.0) + batches * po.getValue());
                }
            }
        }

        private static void collectPredecessorsForInput(
                int consumerIndex,
                ResourceLocation reqIn,
                List<PagePlanDemand> demands,
                Map<String, List<Integer>> predecessors
        ) {
            int n = demands.size();
            for (int j = 0; j < n; j++) {
                if (consumerIndex == j) continue;
                if (demandProducesInput(demands.get(j), reqIn)) {
                    predecessors.get(String.valueOf(consumerIndex)).add(j);
                }
            }
        }

        private static boolean demandProducesInput(PagePlanDemand demand, ResourceLocation reqIn) {
            if (demand.page != null) {
                return Patterns.pageProducesOutput(demand.page, reqIn);
            }
            return Objects.equals(demand.patternId.getPrimaryOutputId(), reqIn);
        }

        private static class PagePlanDemand {
            private final CoreStoragePages.Page page;
            private final PatternId patternId;
            private long maxBatches = 0L;
            private long totalCount = 0L;

            private PagePlanDemand(CoreStoragePages.Page page, PatternId patternId) {
                this.page = page;
                this.patternId = patternId;
            }
        }
    }

    /**
     * Evaluates the unit processing duration and effective parallelism of a calculator board page.
     * Analyzes the critical bottleneck processing machine configured on the page.
     */
    public static final class PageDuration {

        private PageDuration() {}

        public static ProcessingSpec evaluate(CoreStoragePages.Page page) {
            if (page == null || page.getGraph() == null || page.getGraph().getNodes().isEmpty()) {
                return ProcessingSpec.DEFAULT_FALLBACK;
            }

            CoreModelGraph graph = page.getGraph();
            CoreModelNode criticalNode = findCriticalProcessingNode(graph);
            if (criticalNode == null) {
                return new ProcessingSpec(20.0, 1, page.getId(), page.getName(), page.getName());
            }

            double unitTicks = resolveNodeUnitTicks(criticalNode);
            int parallel = resolveNodeEffectiveParallel(criticalNode);
            String outputName = resolveNodeDisplayName(criticalNode);

            return new ProcessingSpec(unitTicks, parallel, page.getId(), page.getName(), outputName);
        }

        private static CoreModelNode findCriticalProcessingNode(CoreModelGraph graph) {
            CoreModelNode criticalNode = null;
            double maxTimePerBatch = 0.0;

            for (CoreModelNode node : graph.getNodes()) {
                if (node == null || node.isReroute()) continue;

                double unitTicks = resolveNodeUnitTicks(node);
                int parallel = resolveNodeEffectiveParallel(node);
                double timePerBatch = unitTicks / parallel;

                if (criticalNode == null || timePerBatch > maxTimePerBatch) {
                    maxTimePerBatch = timePerBatch;
                    criticalNode = node;
                }
            }

            return criticalNode;
        }

        private static double resolveNodeUnitTicks(CoreModelNode node) {
            double unitTicks = com.gtceu.calcboard.CoreModelNodeLogic.Performance.computeCompoundCycleDurationTicks(node);
            if (unitTicks <= 0.0) {
                unitTicks = Math.max(1.0, node.getBaseDurationTicks());
            }
            return unitTicks;
        }

        private static int resolveNodeEffectiveParallel(CoreModelNode node) {
            return Math.max(1, (int) Math.round(node.getTotalParallel() * node.getMachineCount()));
        }

        private static String resolveNodeDisplayName(CoreModelNode node) {
            if (!node.getOutputs().isEmpty()) {
                return node.getOutputs().get(0).getDisplayName();
            }
            return node.getMachineDisplayName();
        }
    }

    /**
     * Engine for generating dedicated AE2 calculation pages equipped with input/output junction ports.
     * Generated pages are assigned to the "ae2" folder and automatically bound to their pattern in Patterns.
     */
    public static final class PageGenerator {

        public static final String AE2_FOLDER_PATH = "ae2";

        private PageGenerator() {}

        public static CoreStoragePages.Page createPageFromPattern(IPatternDetails pattern) {
            if (pattern == null) return null;

            List<CoreModelRecipe.Stack> inputs = extractPatternInputs(pattern);
            List<CoreModelRecipe.Stack> outputs = extractPatternOutputs(pattern);
            PatternId patternId = PatternId.of(pattern);

            return buildAndRegisterPage(patternId, inputs, outputs);
        }

        public static CoreStoragePages.Page createPageFromPatternStack(ItemStack stack, Level level) {
            if (stack == null || stack.isEmpty()) return null;

            var decoded = PatternDetailsHelper.decodePattern(stack, level);
            if (decoded != null) {
                return createPageFromPattern(decoded);
            }

            PatternId patternId = PatternId.of(stack, level);
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
            CoreModelRecipe.Stack output = CoreModelRecipe.Stack.item(itemId, stack.getHoverName().getString(), 1.0, 1.0);
            return buildAndRegisterPage(patternId, List.of(), List.of(output));
        }

        public static PatternId createPatternIdFromTerminalMenu(PatternEncodingTermMenu menu) {
            if (menu == null) return null;
            List<CoreModelRecipe.Stack> inputs = new ArrayList<>();
            List<CoreModelRecipe.Stack> outputs = new ArrayList<>();
            ItemStack representative = extractTerminalData(menu, inputs, outputs);
            String primaryName = !outputs.isEmpty() ? outputs.get(0).getDisplayName() : "Pattern";
            return PatternId.ofIngredients(inputs, outputs, primaryName, representative);
        }

        public static CoreStoragePages.Page createPageFromTerminalMenu(PatternEncodingTermMenu menu) {
            if (menu == null) return null;

            List<CoreModelRecipe.Stack> inputs = new ArrayList<>();
            List<CoreModelRecipe.Stack> outputs = new ArrayList<>();
            ItemStack representative = extractTerminalData(menu, inputs, outputs);

            String primaryName = !outputs.isEmpty() ? outputs.get(0).getDisplayName() : "Pattern";
            PatternId patternId = PatternId.ofIngredients(inputs, outputs, primaryName, representative);
            return buildAndRegisterPage(patternId, inputs, outputs);
        }

        private static ItemStack extractTerminalData(PatternEncodingTermMenu menu, List<CoreModelRecipe.Stack> inputs, List<CoreModelRecipe.Stack> outputs) {
            if (menu.getMode() == appeng.parts.encoding.EncodingMode.CRAFTING) {
                extractCraftingTerminalSlots(menu, inputs, outputs);
                return extractCraftingOutputItem(menu);
            }

            extractProcessingTerminalSlots(menu.getProcessingInputSlots(), inputs);
            extractProcessingTerminalSlots(menu.getProcessingOutputSlots(), outputs);
            return extractFirstItemFromSlots(menu.getProcessingOutputSlots());
        }

        private static void extractCraftingTerminalSlots(PatternEncodingTermMenu menu, List<CoreModelRecipe.Stack> inputs, List<CoreModelRecipe.Stack> outputs) {
            for (Slot slot : menu.getCraftingGridSlots()) {
                if (slot == null || !slot.hasItem()) continue;
                ItemStack is = slot.getItem();
                inputs.add(CoreModelRecipe.Stack.item(ForgeRegistries.ITEMS.getKey(is.getItem()), is.getHoverName().getString(), 1.0, 1.0));
            }

            ItemStack craftOut = extractCraftingOutputItem(menu);
            if (!craftOut.isEmpty()) {
                outputs.add(CoreModelRecipe.Stack.item(ForgeRegistries.ITEMS.getKey(craftOut.getItem()), craftOut.getHoverName().getString(), craftOut.getCount(), 1.0));
            }
        }

        private static ItemStack extractCraftingOutputItem(PatternEncodingTermMenu menu) {
            int outSlotIdx = menu.getCraftingGridSlots().length;
            if (outSlotIdx >= menu.slots.size()) return ItemStack.EMPTY;
            return menu.getSlot(outSlotIdx).getItem();
        }

        private static void extractProcessingTerminalSlots(Slot[] slots, List<CoreModelRecipe.Stack> targetList) {
            if (slots == null) return;
            for (Slot slot : slots) {
                if (slot == null || !slot.hasItem()) continue;
                GenericStack gs = GenericStack.fromItemStack(slot.getItem());
                CoreModelRecipe.Stack is = convertGenericStack(gs);
                if (is != null) {
                    targetList.add(is);
                }
            }
        }

        private static ItemStack extractFirstItemFromSlots(Slot[] slots) {
            if (slots == null) return ItemStack.EMPTY;
            for (Slot slot : slots) {
                if (slot != null && slot.hasItem()) {
                    return slot.getItem().copy();
                }
            }
            return ItemStack.EMPTY;
        }

        private static CoreStoragePages.Page buildAndRegisterPage(PatternId patternId, List<CoreModelRecipe.Stack> inputs, List<CoreModelRecipe.Stack> outputs) {
            String baseName = deriveBaseName(patternId, outputs);
            String pageTitle = "[AE2] " + baseName;

            CoreStoragePages.Page page = CoreStoragePages.Page.createDefault(pageTitle);
            page.setFolderPath(AE2_FOLDER_PATH);
            if (!patternId.getOutputIcon().isEmpty()) {
                page.setRepresentativeIcon(patternId.getOutputIcon());
            }

            CoreModelGraph graph = page.getGraph();
            populateGraphWithJunctions(graph, inputs, outputs);

            CoreStorage.getInstance().addPage(page);
            Patterns.getInstance().bind(patternId, page);

            return page;
        }

        private static String deriveBaseName(PatternId patternId, List<CoreModelRecipe.Stack> outputs) {
            String name = patternId.getDisplayName();
            if (name != null && !name.isEmpty() && !name.equals("AE2 Pattern")) {
                return name;
            }
            return !outputs.isEmpty() ? outputs.get(0).getDisplayName() : "Pattern";
        }

        private static void populateGraphWithJunctions(CoreModelGraph graph, List<CoreModelRecipe.Stack> inputs, List<CoreModelRecipe.Stack> outputs) {
            for (int i = 0; i < inputs.size(); i++) {
                CoreModelRecipe.Stack in = inputs.get(i);
                CoreModelNode inputJunction = CoreModelNode.createReroute(60.0, 60.0 + i * 45.0);
                inputJunction.bindRerouteIngredient(in.copy());
                inputJunction.setTargetBatchAmount(in.getAmount());
                graph.addNode(inputJunction);
            }

            for (int j = 0; j < outputs.size(); j++) {
                CoreModelRecipe.Stack out = outputs.get(j);
                CoreModelNode outputJunction = CoreModelNode.createReroute(560.0, 60.0 + j * 45.0);
                outputJunction.bindRerouteIngredient(out.copy());
                outputJunction.setOutputPort(true);
                outputJunction.setTargetBatchAmount(out.getAmount());
                graph.addNode(outputJunction);
            }
        }

        private static List<CoreModelRecipe.Stack> extractPatternInputs(IPatternDetails pattern) {
            List<CoreModelRecipe.Stack> list = new ArrayList<>();
            var rawInputs = pattern.getInputs();
            if (rawInputs == null) return list;

            for (var input : rawInputs) {
                CoreModelRecipe.Stack is = extractFirstPossibleInput(input);
                if (is != null) {
                    list.add(is);
                }
            }
            return list;
        }

        private static CoreModelRecipe.Stack extractFirstPossibleInput(IPatternDetails.IInput input) {
            if (input == null) return null;
            var possibles = input.getPossibleInputs();
            if (possibles == null || possibles.length == 0) return null;
            return convertGenericStack(possibles[0]);
        }

        private static List<CoreModelRecipe.Stack> extractPatternOutputs(IPatternDetails pattern) {
            List<CoreModelRecipe.Stack> list = new ArrayList<>();
            var rawOutputs = pattern.getOutputs();
            if (rawOutputs == null) return list;

            for (var out : rawOutputs) {
                CoreModelRecipe.Stack is = convertGenericStack(out);
                if (is != null) {
                    list.add(is);
                }
            }
            return list;
        }

        private static CoreModelRecipe.Stack convertGenericStack(GenericStack gs) {
            if (gs == null || gs.what() == null) return null;
            if (gs.what() instanceof AEItemKey ak) {
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(ak.getItem());
                return CoreModelRecipe.Stack.item(id, ak.getItem().getDescription().getString(), gs.amount(), 1.0);
            } else if (gs.what() instanceof AEFluidKey fk) {
                ResourceLocation id = ForgeRegistries.FLUIDS.getKey(fk.getFluid());
                return CoreModelRecipe.Stack.fluid(id, fk.getDisplayName().getString(), (int) gs.amount(), 1.0);
            }
            return null;
        }
    }

    /**
     * Result of the precision ETA and bottleneck evaluation for an AE2 autocrafting plan.
     */
    public record PlanResult(
            long totalDurationTicks,
            double totalDurationSeconds,
            String formattedEta,
            String bottleneckName,
            String bottleneckPageId,
            List<PlanStep> steps,
            int coProcessors
    ) {
        public static final PlanResult EMPTY = new PlanResult(
                0L,
                0.0,
                "0s",
                "",
                "",
                Collections.emptyList(),
                0
        );

        public PlanResult {
            formattedEta = formattedEta != null ? formattedEta : "0s";
            bottleneckName = bottleneckName != null ? bottleneckName : "";
            bottleneckPageId = bottleneckPageId != null ? bottleneckPageId : "";
            steps = steps != null ? Collections.unmodifiableList(steps) : Collections.emptyList();
        }

        public boolean hasBottleneckPage() {
            return bottleneckPageId != null && !bottleneckPageId.isEmpty();
        }

        public void writeBuffer(FriendlyByteBuf buf) {
            buf.writeVarLong(totalDurationTicks);
            buf.writeDouble(totalDurationSeconds);
            buf.writeUtf(formattedEta);
            buf.writeUtf(bottleneckName);
            buf.writeUtf(bottleneckPageId);
            buf.writeVarInt(coProcessors);
            buf.writeVarInt(steps.size());
            for (PlanStep step : steps) {
                step.writeBuffer(buf);
            }
        }

        public static PlanResult readBuffer(FriendlyByteBuf buf) {
            long totalTicks = buf.readVarLong();
            double totalSeconds = buf.readDouble();
            String formattedEta = buf.readUtf();
            String bottleneckName = buf.readUtf();
            String bottleneckPageId = buf.readUtf();
            int coProcessors = buf.readVarInt();
            int stepCount = buf.readVarInt();
            List<PlanStep> steps = new ArrayList<>(stepCount);
            for (int i = 0; i < stepCount; i++) {
                steps.add(PlanStep.readBuffer(buf));
            }
            return new PlanResult(totalTicks, totalSeconds, formattedEta, bottleneckName, bottleneckPageId, steps, coProcessors);
        }
    }

    /**
     * Detailed metrics for an individual pattern execution step within an AE2 crafting plan.
     */
    public record PlanStep(
            PatternId patternId,
            String stepName,
            long totalCount,
            int batches,
            double unitDurationTicks,
            int effectiveParallel,
            double totalDurationTicks,
            String boundPageId,
            String boundPageName
    ) {
        public void writeBuffer(FriendlyByteBuf buf) {
            buf.writeUtf(patternId.getKey());
            buf.writeUtf(stepName);
            buf.writeVarLong(totalCount);
            buf.writeVarInt(batches);
            buf.writeDouble(unitDurationTicks);
            buf.writeVarInt(effectiveParallel);
            buf.writeDouble(totalDurationTicks);
            buf.writeUtf(boundPageId != null ? boundPageId : "");
            buf.writeUtf(boundPageName != null ? boundPageName : "");
        }

        public static PlanStep readBuffer(FriendlyByteBuf buf) {
            String key = buf.readUtf();
            String stepName = buf.readUtf();
            long totalCount = buf.readVarLong();
            int batches = buf.readVarInt();
            double unitDuration = buf.readDouble();
            int parallel = buf.readVarInt();
            double totalDuration = buf.readDouble();
            String pageId = buf.readUtf();
            String pageName = buf.readUtf();
            PatternId patternId = PatternId.ofKey(key, stepName, null);
            return new PlanStep(patternId, stepName, totalCount, batches, unitDuration, parallel, totalDuration, pageId, pageName);
        }
    }

    /**
     * Encapsulates the evaluated processing specification of a calculator board page.
     */
    public record ProcessingSpec(
            double unitDurationTicks,
            int effectiveParallel,
            String pageId,
            String pageName,
            String primaryOutputName
    ) {
        public static final ProcessingSpec DEFAULT_FALLBACK = new ProcessingSpec(
                20.0,
                1,
                "",
                "Standard Crafting",
                "Item"
        );

        public ProcessingSpec {
            unitDurationTicks = Math.max(1.0, unitDurationTicks);
            effectiveParallel = Math.max(1, effectiveParallel);
            pageId = pageId != null ? pageId : "";
            pageName = pageName != null ? pageName : "Page";
            primaryOutputName = primaryOutputName != null ? primaryOutputName : "Output";
        }
    }

    /**
     * Metadata entry capturing the binding relationship between an AE2 pattern and a calculator board page.
     */
    public record Binding(
            PatternId patternId,
            String pageId,
            String pageName,
            long boundTimestamp
    ) {
        public Binding {
            Objects.requireNonNull(patternId, "PatternId cannot be null");
            Objects.requireNonNull(pageId, "PageId cannot be null");
            pageName = pageName != null ? pageName : "Page";
        }

        public static Binding of(PatternId patternId, String pageId, String pageName) {
            return new Binding(patternId, pageId, pageName, System.currentTimeMillis());
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.put("patternId", patternId.serializeNBT());
            tag.putString("pageId", pageId);
            tag.putString("pageName", pageName);
            tag.putLong("timestamp", boundTimestamp);
            return tag;
        }

        public static Binding deserializeNBT(CompoundTag tag) {
            if (tag == null) return null;
            PatternId patternId = PatternId.deserializeNBT(tag.getCompound("patternId"));
            String pageId = tag.getString("pageId");
            String pageName = tag.getString("pageName");
            long timestamp = tag.getLong("timestamp");
            return new Binding(patternId, pageId, pageName, timestamp);
        }
    }

    /**
     * Deterministic immutable identifier and representation for AE2 crafting and processing patterns.
     */
    public static final class PatternId {
        private final String key;
        private final String displayName;
        private final ItemStack outputIcon;
        private final ResourceLocation primaryOutputId;

        public PatternId(String key, String displayName, ItemStack outputIcon, ResourceLocation primaryOutputId) {
            this.key = Objects.requireNonNull(key, "Pattern key cannot be null");
            this.displayName = displayName != null ? displayName : "AE2 Pattern";
            this.outputIcon = outputIcon != null ? outputIcon.copy() : ItemStack.EMPTY;
            this.primaryOutputId = primaryOutputId;
        }

        public static PatternId ofKey(String key, String displayName, ItemStack outputIcon) {
            ResourceLocation outputId = null;
            if (outputIcon != null && !outputIcon.isEmpty()) {
                outputId = ForgeRegistries.ITEMS.getKey(outputIcon.getItem());
            }
            if (outputId == null && key != null && !key.isEmpty()) {
                outputId = ResourceLocation.tryParse(key);
            }
            return new PatternId(key, displayName, outputIcon, outputId);
        }

        public static PatternId of(IPatternDetails pattern) {
            if (pattern == null) {
                return ofKey("empty", "Empty Pattern", ItemStack.EMPTY);
            }

            GenericStack primaryOut = pattern.getPrimaryOutput();
            ItemStack icon = ItemStack.EMPTY;
            String name = "AE2 Pattern";
            ResourceLocation outputId = null;

            if (primaryOut != null) {
                var itemKey = primaryOut.what();
                if (itemKey instanceof appeng.api.stacks.AEItemKey ak) {
                    icon = ak.toStack((int) Math.max(1, primaryOut.amount()));
                    name = icon.getHoverName().getString();
                    outputId = ForgeRegistries.ITEMS.getKey(icon.getItem());
                } else if (itemKey instanceof appeng.api.stacks.AEFluidKey fk) {
                    name = fk.getDisplayName().getString();
                    outputId = ForgeRegistries.FLUIDS.getKey(fk.getFluid());
                }
            }

            String patternKey = computePatternSignature(pattern);
            return new PatternId(patternKey, name, icon, outputId);
        }

        public static PatternId of(ItemStack patternStack) {
            return of(patternStack, resolveClientLevel());
        }

        public static PatternId of(ItemStack patternStack, Level level) {
            if (patternStack == null || patternStack.isEmpty()) {
                return ofKey("empty", "Empty Pattern", ItemStack.EMPTY);
            }

            Level resolvedLevel = level != null ? level : resolveClientLevel();
            var decoded = PatternDetailsHelper.decodePattern(patternStack, resolvedLevel);
            if (decoded != null) {
                return of(decoded);
            }

            CompoundTag tag = patternStack.getTag();
            String key = tag != null ? "tag:" + tag.toString().hashCode() : "item:" + ForgeRegistries.ITEMS.getKey(patternStack.getItem());
            return new PatternId(key, patternStack.getHoverName().getString(), patternStack, ForgeRegistries.ITEMS.getKey(patternStack.getItem()));
        }

        public static PatternId ofIngredients(List<CoreModelRecipe.Stack> inputs, List<CoreModelRecipe.Stack> outputs, String displayName, ItemStack representative) {
            String signature = computeIngredientsSignature(inputs, outputs);
            ResourceLocation primaryOutputId = null;
            if (outputs != null && !outputs.isEmpty() && outputs.get(0) != null) {
                primaryOutputId = outputs.get(0).getId();
            }
            return new PatternId(signature, displayName, representative, primaryOutputId);
        }

        public static String computePatternSignature(IPatternDetails pattern) {
            if (pattern == null) return "empty";
            StringBuilder sb = new StringBuilder();

            var outputs = pattern.getOutputs();
            if (outputs != null) {
                for (GenericStack out : outputs) {
                    if (out != null && out.what() != null) {
                        sb.append("out:").append(out.what().getId()).append("x").append(out.amount()).append(";");
                    }
                }
            }

            var inputs = pattern.getInputs();
            if (inputs != null) {
                for (var in : inputs) {
                    if (in == null) continue;
                    var possibles = in.getPossibleInputs();
                    if (possibles != null && possibles.length > 0 && possibles[0] != null && possibles[0].what() != null) {
                        sb.append("in:").append(possibles[0].what().getId()).append("x").append(possibles[0].amount()).append(";");
                    }
                }
            }

            if (sb.length() == 0) {
                var def = pattern.getDefinition();
                return def != null ? def.toString() : "pattern:" + pattern.hashCode();
            }

            return sb.toString();
        }

        public static String computeIngredientsSignature(List<CoreModelRecipe.Stack> inputs, List<CoreModelRecipe.Stack> outputs) {
            StringBuilder sb = new StringBuilder();
            if (outputs != null) {
                for (CoreModelRecipe.Stack out : outputs) {
                    if (out != null && out.getId() != null) {
                        sb.append("out:").append(out.getId()).append("x").append((long) out.getAmount()).append(";");
                    }
                }
            }
            if (inputs != null) {
                for (CoreModelRecipe.Stack in : inputs) {
                    if (in != null && in.getId() != null) {
                        sb.append("in:").append(in.getId()).append("x").append((long) in.getAmount()).append(";");
                    }
                }
            }
            return sb.length() > 0 ? sb.toString() : "empty";
        }

        private static Level resolveClientLevel() {
            try {
                if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
                    return net.minecraft.client.Minecraft.getInstance().level;
                }
            } catch (Throwable ignored) {
            }
            return null;
        }

        public String getKey() {
            return key;
        }

        public String getDisplayName() {
            return displayName;
        }

        public ItemStack getOutputIcon() {
            return outputIcon.copy();
        }

        public ResourceLocation getPrimaryOutputId() {
            return primaryOutputId;
        }

        public boolean matches(IPatternDetails other) {
            if (other == null) return false;
            return Objects.equals(this.key, of(other).getKey());
        }

        public boolean matches(ItemStack otherStack) {
            if (otherStack == null || otherStack.isEmpty()) return false;
            return Objects.equals(this.key, of(otherStack).getKey());
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("key", key);
            tag.putString("displayName", displayName);
            if (!outputIcon.isEmpty()) {
                tag.put("icon", outputIcon.save(new CompoundTag()));
            }
            if (primaryOutputId != null) {
                tag.putString("outputId", primaryOutputId.toString());
            }
            return tag;
        }

        public static PatternId deserializeNBT(CompoundTag tag) {
            if (tag == null) return ofKey("empty", "Empty Pattern", ItemStack.EMPTY);
            String key = tag.getString("key");
            String name = tag.getString("displayName");
            ItemStack icon = tag.contains("icon") ? ItemStack.of(tag.getCompound("icon")) : ItemStack.EMPTY;
            ResourceLocation outputId = tag.contains("outputId") ? ResourceLocation.tryParse(tag.getString("outputId")) : null;
            return new PatternId(key, name, icon, outputId);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PatternId other)) return false;
            return Objects.equals(key, other.key);
        }

        @Override
        public int hashCode() {
            return Objects.hash(key);
        }

        @Override
        public String toString() {
            return "PatternId[" + key + " (" + displayName + ")]";
        }
    }

    /**
     * Singleton registry managing deterministic 1:1 bindings between AE2 autocrafting patterns and Calculator Board pages.
     */
    public static final class Patterns {
        private static final Patterns INSTANCE = new Patterns();

        private final Map<String, Binding> bindingsByPatternKey = new ConcurrentHashMap<>();
        private final Map<String, String> pageIdToPatternKey = new ConcurrentHashMap<>();

        private Patterns() {
            CoreStorage.getInstance().addPageLifecycleListener(new CoreStorage.PageListener() {
                @Override
                public void onPageRemoved(CoreStoragePages.Page page, int index) {
                    if (page != null) {
                        unbindPage(page.getId());
                    }
                }
            });
            CoreStorage.getInstance().registerStorageExtension("ae2Bindings", new com.gtceu.calcboard.CoreStorage.Extension() {
                @Override
                public void onReset() {
                    clear();
                }

                @Override
                public CompoundTag serialize() {
                    return serializeNBT();
                }

                @Override
                public void deserialize(CompoundTag tag) {
                    deserializeNBT(tag);
                }
            });
        }

        public static Patterns getInstance() {
            return INSTANCE;
        }

        public void bind(PatternId patternId, String pageId, String pageName) {
            if (patternId == null || pageId == null || pageId.isEmpty()) return;

            Binding existingForPattern = bindingsByPatternKey.get(patternId.getKey());
            if (existingForPattern != null) {
                pageIdToPatternKey.remove(existingForPattern.pageId());
            }

            String existingPatternKey = pageIdToPatternKey.get(pageId);
            if (existingPatternKey != null) {
                bindingsByPatternKey.remove(existingPatternKey);
            }

            Binding entry = Binding.of(patternId, pageId, pageName);
            bindingsByPatternKey.put(patternId.getKey(), entry);
            pageIdToPatternKey.put(pageId, patternId.getKey());
        }

        public void bind(PatternId patternId, CoreStoragePages.Page page) {
            if (patternId == null || page == null) return;
            bind(patternId, page.getId(), page.getName());
        }

        public void unbind(PatternId patternId) {
            if (patternId == null) return;
            Binding entry = bindingsByPatternKey.remove(patternId.getKey());
            if (entry != null) {
                pageIdToPatternKey.remove(entry.pageId());
            }
        }

        public void unbindPage(String pageId) {
            if (pageId == null || pageId.isEmpty()) return;
            String patternKey = pageIdToPatternKey.remove(pageId);
            if (patternKey != null) {
                bindingsByPatternKey.remove(patternKey);
            }
        }

        public Optional<CoreStoragePages.Page> getDirectBoundPage(PatternId patternId) {
            if (patternId == null) return Optional.empty();
            Binding entry = bindingsByPatternKey.get(patternId.getKey());
            if (entry != null) {
                return findPageById(entry.pageId());
            }

            if (patternId.getPrimaryOutputId() != null) {
                for (Binding candidate : bindingsByPatternKey.values()) {
                    if (candidate != null && candidate.patternId() != null
                            && Objects.equals(candidate.patternId().getPrimaryOutputId(), patternId.getPrimaryOutputId())) {
                        return findPageById(candidate.pageId());
                    }
                }
            }
            return Optional.empty();
        }

        public Optional<CoreStoragePages.Page> getBoundPage(PatternId patternId) {
            if (patternId == null) return Optional.empty();
            Optional<CoreStoragePages.Page> directOpt = getDirectBoundPage(patternId);
            if (directOpt.isPresent()) {
                return directOpt;
            }

            if (patternId.getPrimaryOutputId() != null) {
                for (Binding candidate : bindingsByPatternKey.values()) {
                    if (candidate == null) continue;
                    Optional<CoreStoragePages.Page> pageOpt = findPageById(candidate.pageId());
                    if (pageOpt.isPresent() && pageProducesOutput(pageOpt.get(), patternId.getPrimaryOutputId())) {
                        return pageOpt;
                    }
                }
            }
            return Optional.empty();
        }

        public static boolean isOutputJunction(CoreModelGraph graph, CoreModelNode node) {
            if (graph == null || node == null || !node.isReroute()) return false;
            boolean hasIncoming = false;
            boolean hasOutgoing = false;
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (edge.toNodeId().equals(node.getId())) hasIncoming = true;
                if (edge.fromNodeId().equals(node.getId())) hasOutgoing = true;
            }
            return hasIncoming && !hasOutgoing;
        }

        public static boolean pageProducesOutput(CoreStoragePages.Page page, ResourceLocation outputId) {
            if (page == null || page.getGraph() == null || outputId == null) return false;
            CoreModelGraph graph = page.getGraph();
            for (CoreModelNode node : graph.getNodes()) {
                if (nodeProducesOutput(graph, node, outputId)) {
                    return true;
                }
            }
            return false;
        }

        public static double findPageBatchOutputAmount(CoreStoragePages.Page page, ResourceLocation outputId) {
            if (page == null || page.getGraph() == null || outputId == null) return 1.0;
            CoreModelGraph graph = page.getGraph();

            for (CoreModelNode node : graph.getNodes()) {
                double junctionBatch = findJunctionBatchAmount(graph, node, outputId);
                if (junctionBatch > 0.0) return junctionBatch;
            }
            for (CoreModelNode node : graph.getNodes()) {
                double machineBatch = findMachineBatchAmount(node, outputId);
                if (machineBatch > 0.0) return machineBatch;
            }
            return 1.0;
        }

        public static Map<ResourceLocation, Double> extractAllPageOutputs(CoreStoragePages.Page page) {
            Map<ResourceLocation, Double> outputJunctionOutputs = new HashMap<>();
            Map<ResourceLocation, Double> machineOutputs = new HashMap<>();
            if (page == null || page.getGraph() == null) return outputJunctionOutputs;

            CoreModelGraph graph = page.getGraph();
            for (CoreModelNode node : graph.getNodes()) {
                collectNodeOutputs(graph, node, outputJunctionOutputs, machineOutputs);
            }

            return !outputJunctionOutputs.isEmpty() ? outputJunctionOutputs : machineOutputs;
        }

        public static Map<ResourceLocation, Double> extractPageOutputsForPrimary(CoreStoragePages.Page page, ResourceLocation primaryId) {
            Map<ResourceLocation, Double> outputs = new HashMap<>();
            if (page == null || page.getGraph() == null) return outputs;

            CoreModelGraph graph = page.getGraph();
            CoreModelNode targetNode = null;

            for (CoreModelNode node : graph.getNodes()) {
                if (node == null || node.isReroute()) continue;
                for (CoreModelRecipe.Stack out : node.getOutputs()) {
                    if (out != null && Objects.equals(out.getId(), primaryId)) {
                        targetNode = node;
                        break;
                    }
                }
                if (targetNode != null) break;
            }

            if (targetNode != null) {
                for (CoreModelRecipe.Stack out : targetNode.getOutputs()) {
                    if (out != null && out.getId() != null) {
                        outputs.put(out.getId(), Math.max(1.0, out.getAmount()));
                    }
                }
                return outputs;
            }
            return extractAllPageOutputs(page);
        }

        public static Set<ResourceLocation> extractAllPageInputs(CoreStoragePages.Page page) {
            Set<ResourceLocation> inputs = new HashSet<>();
            if (page == null || page.getGraph() == null) return inputs;

            CoreModelGraph graph = page.getGraph();
            for (CoreModelNode node : graph.getNodes()) {
                collectNodeInputs(graph, node, inputs);
            }
            return inputs;
        }

        private static boolean nodeProducesOutput(CoreModelGraph graph, CoreModelNode node, ResourceLocation outputId) {
            if (node == null) return false;
            if (node.isReroute()) {
                return isRerouteOutputMatch(graph, node, outputId);
            }
            for (CoreModelRecipe.Stack out : node.getOutputs()) {
                if (out != null && outputId.equals(out.getId())) {
                    return true;
                }
            }
            return false;
        }

        private static boolean isRerouteOutputMatch(CoreModelGraph graph, CoreModelNode node, ResourceLocation outputId) {
            return node.getRerouteIngredient() != null
                    && outputId.equals(node.getRerouteIngredient().getId())
                    && isOutputJunction(graph, node);
        }

        private static double findJunctionBatchAmount(CoreModelGraph graph, CoreModelNode node, ResourceLocation outputId) {
            if (node == null || !node.isReroute() || !isRerouteOutputMatch(graph, node, outputId)) return 0.0;
            if (node.getTargetBatchAmount() > 0) return node.getTargetBatchAmount();
            return Math.max(0.0, node.getRerouteIngredient().getAmount());
        }

        private static double findMachineBatchAmount(CoreModelNode node, ResourceLocation outputId) {
            if (node == null || node.isReroute()) return 0.0;
            for (CoreModelRecipe.Stack out : node.getOutputs()) {
                if (out != null && outputId.equals(out.getId()) && out.getAmount() > 0) {
                    return out.getAmount();
                }
            }
            return 0.0;
        }

        private static void collectNodeOutputs(
                CoreModelGraph graph,
                CoreModelNode node,
                Map<ResourceLocation, Double> junctionOutputs,
                Map<ResourceLocation, Double> machineOutputs
        ) {
            if (node == null) return;
            if (node.isReroute()) {
                collectRerouteOutput(graph, node, junctionOutputs);
            } else {
                collectMachineOutputs(node, machineOutputs);
            }
        }

        private static void collectRerouteOutput(CoreModelGraph graph, CoreModelNode node, Map<ResourceLocation, Double> outputs) {
            if (node.getRerouteIngredient() == null || !isOutputJunction(graph, node)) return;
            ResourceLocation id = node.getRerouteIngredient().getId();
            if (id == null) return;
            double amount = node.getTargetBatchAmount() > 0 ? node.getTargetBatchAmount() : Math.max(1.0, node.getRerouteIngredient().getAmount());
            outputs.put(id, outputs.getOrDefault(id, 0.0) + amount);
        }

        private static void collectMachineOutputs(CoreModelNode node, Map<ResourceLocation, Double> outputs) {
            for (CoreModelRecipe.Stack out : node.getOutputs()) {
                if (out != null && out.getId() != null) {
                    outputs.put(out.getId(), outputs.getOrDefault(out.getId(), 0.0) + Math.max(1.0, out.getAmount()));
                }
            }
        }

        private static void collectNodeInputs(CoreModelGraph graph, CoreModelNode node, Set<ResourceLocation> inputs) {
            if (node == null) return;
            if (node.isReroute()) {
                collectRerouteInput(graph, node, inputs);
            } else {
                collectMachineInputs(node, inputs);
            }
        }

        private static void collectRerouteInput(CoreModelGraph graph, CoreModelNode node, Set<ResourceLocation> inputs) {
            if (node.getRerouteIngredient() == null || isOutputJunction(graph, node)) return;
            ResourceLocation id = node.getRerouteIngredient().getId();
            if (id != null) {
                inputs.add(id);
            }
        }

        private static void collectMachineInputs(CoreModelNode node, Set<ResourceLocation> inputs) {
            for (CoreModelRecipe.Stack in : node.getInputs()) {
                if (in != null && in.getId() != null) {
                    inputs.add(in.getId());
                }
            }
        }

        public Optional<CoreStoragePages.Page> getBoundPage(IPatternDetails pattern) {
            if (pattern == null) return Optional.empty();
            return getBoundPage(PatternId.of(pattern));
        }

        public Optional<CoreStoragePages.Page> getBoundPage(ItemStack patternStack) {
            if (patternStack == null || patternStack.isEmpty()) return Optional.empty();
            return getBoundPage(PatternId.of(patternStack));
        }

        public Optional<Binding> getBindingForPage(String pageId) {
            if (pageId == null || pageId.isEmpty()) return Optional.empty();
            String patternKey = pageIdToPatternKey.get(pageId);
            if (patternKey == null) return Optional.empty();
            return Optional.ofNullable(bindingsByPatternKey.get(patternKey));
        }

        public boolean isPageBound(String pageId) {
            if (pageId == null || pageId.isEmpty()) return false;
            return pageIdToPatternKey.containsKey(pageId);
        }

        public boolean isPatternBound(PatternId patternId) {
            if (patternId == null) return false;
            return bindingsByPatternKey.containsKey(patternId.getKey());
        }

        private Optional<CoreStoragePages.Page> findPageById(String pageId) {
            return CoreStorage.getInstance().getPage(pageId);
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            ListTag list = new ListTag();
            for (Binding entry : bindingsByPatternKey.values()) {
                list.add(entry.serializeNBT());
            }
            tag.put("bindings", list);
            return tag;
        }

        public void deserializeNBT(CompoundTag tag) {
            clear();
            if (tag == null || !tag.contains("bindings", Tag.TAG_LIST)) return;
            ListTag list = tag.getList("bindings", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                Binding entry = Binding.deserializeNBT(list.getCompound(i));
                if (entry != null) {
                    bindingsByPatternKey.put(entry.patternId().getKey(), entry);
                    pageIdToPatternKey.put(entry.pageId(), entry.patternId().getKey());
                }
            }
        }

        public void clear() {
            bindingsByPatternKey.clear();
            pageIdToPatternKey.clear();
        }
    }
}
