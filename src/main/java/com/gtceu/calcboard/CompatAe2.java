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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

/** Applied Energistics 2: pattern pages, pattern-to-page links, and the crafting time estimate. */
public final class CompatAe2 {
    private CompatAe2() {}

    /** Estimates how long an AE2 crafting plan takes, using the board pages linked to its patterns. */
    public static final class PlanEvaluator {

        private PlanEvaluator() {}

        /** Crafts needed of one page (or of one unlinked pattern), summed over the plan. */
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

        public static PlanResult evaluatePatternCounts(Map<PatternId, Long> patternCounts, int coProcessors) {
            if (patternCounts == null || patternCounts.isEmpty()) return PlanResult.EMPTY;

            Patterns registry = Patterns.getInstance();
            Map<String, PagePlanDemand> demandMap = new LinkedHashMap<>();

            // Outputs that a directly linked page makes besides its main one; those patterns are planned last.
            Set<ResourceLocation> secondaryByproducts = new HashSet<>();
            for (PatternId pid : patternCounts.keySet()) {
                registry.getDirectBoundPage(pid).ifPresent(page -> {
                    for (ResourceLocation outId : Patterns.extractAllPageOutputs(page).keySet()) {
                        if (!Objects.equals(outId, pid.getPrimaryOutputId())) secondaryByproducts.add(outId);
                    }
                });
            }

            List<Map.Entry<PatternId, Long>> sortedEntries = new ArrayList<>();
            for (Map.Entry<PatternId, Long> e : patternCounts.entrySet()) {
                if (e.getKey() != null && e.getValue() != null && e.getValue() > 0) sortedEntries.add(e);
            }
            sortedEntries.sort(Comparator.comparing(e -> secondaryByproducts.contains(e.getKey().getPrimaryOutputId())));

            // Directly linked pages first: their byproducts pay for the rest.
            Map<ResourceLocation, Double> byproductPool = new HashMap<>();
            for (Map.Entry<PatternId, Long> entry : sortedEntries) {
                PatternId pid = entry.getKey();
                Optional<CoreStoragePages.Page> direct = registry.getDirectBoundPage(pid);
                if (direct.isEmpty()) continue;
                ResourceLocation outId = pid.getPrimaryOutputId();
                double netNeeded = netNeeded(entry.getValue(), outId, byproductPool);
                if (netNeeded > 0.0) {
                    long batches = addDemand(demandMap, direct.get().getId(), direct.get(), pid, netNeeded,
                            Patterns.findPageBatchOutputAmount(direct.get(), outId));
                    for (Map.Entry<ResourceLocation, Double> po : Patterns.extractPageOutputsForPrimary(direct.get(), outId).entrySet()) {
                        if (!Objects.equals(po.getKey(), outId)) byproductPool.merge(po.getKey(), batches * po.getValue(), Double::sum);
                    }
                }
            }

            for (Map.Entry<PatternId, Long> entry : sortedEntries) {
                PatternId pid = entry.getKey();
                if (registry.getDirectBoundPage(pid).isPresent()) continue;
                ResourceLocation outId = pid.getPrimaryOutputId();
                double netNeeded = netNeeded(entry.getValue(), outId, byproductPool);
                if (netNeeded <= 0.0) continue;

                Optional<CoreStoragePages.Page> secondary = registry.getBoundPage(pid);
                if (secondary.isPresent()) {
                    addDemand(demandMap, secondary.get().getId(), secondary.get(), pid, netNeeded,
                            Patterns.findPageBatchOutputAmount(secondary.get(), outId));
                } else {
                    // An unlinked pattern: big counts are assumed to run in batches of 1000.
                    long count = (long) Math.ceil(netNeeded);
                    PagePlanDemand demand = demandMap.computeIfAbsent("fallback:" + pid.getKey(), k -> new PagePlanDemand(null, pid));
                    demand.maxBatches += count >= 100 ? (long) Math.ceil(count / 1000.0) : count;
                    demand.totalCount += count;
                }
            }

            List<PagePlanDemand> demands = new ArrayList<>();
            List<PlanStep> steps = new ArrayList<>();
            for (PagePlanDemand demand : demandMap.values()) {
                if (demand.maxBatches <= 0) continue;
                ProcessingSpec spec = demand.page != null
                        ? PageDuration.evaluate(demand.page)
                        : new ProcessingSpec(20.0, 1, "", "Standard Crafting", demand.patternId.getDisplayName());
                int batches = (int) Math.ceil((double) demand.maxBatches / spec.effectiveParallel());
                demands.add(demand);
                steps.add(new PlanStep(spec.primaryOutputName(), demand.totalCount, spec.unitDurationTicks(),
                        batches * spec.unitDurationTicks(), spec.pageId(), spec.pageName()));
            }
            if (steps.isEmpty()) return PlanResult.EMPTY;
            return buildPipelinedResult(demands, steps, coProcessors);
        }

        private static double netNeeded(long count, ResourceLocation outId, Map<ResourceLocation, Double> byproductPool) {
            double credit = outId != null ? byproductPool.getOrDefault(outId, 0.0) : 0.0;
            return Math.max(0.0, count - credit);
        }

        private static long addDemand(Map<String, PagePlanDemand> demandMap, String key, CoreStoragePages.Page page, PatternId pid,
                                      double netNeeded, double batchAmount) {
            long batches = (long) Math.ceil(netNeeded / Math.max(1.0, batchAmount));
            PagePlanDemand demand = demandMap.computeIfAbsent(key, k -> new PagePlanDemand(page, pid));
            demand.maxBatches += batches;
            demand.totalCount += (long) Math.ceil(netNeeded);
            return batches;
        }

        /**
         * Steps overlap: a step can start once each step feeding it has finished one unit, and ends no earlier than
         * one unit after its last feeder ends. The bottleneck is the longest step.
         */
        private static PlanResult buildPipelinedResult(List<PagePlanDemand> demands, List<PlanStep> steps, int coProcessors) {
            int n = steps.size();
            List<List<Integer>> predecessors = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                List<Integer> preds = new ArrayList<>();
                if (demands.get(i).page != null) {
                    for (ResourceLocation reqIn : Patterns.extractAllPageInputs(demands.get(i).page)) {
                        for (int j = 0; j < n; j++) {
                            if (i != j && demandProducesInput(demands.get(j), reqIn)) preds.add(j);
                        }
                    }
                }
                predecessors.add(preds);
            }

            double[] tStart = new double[n];
            double[] tFinish = new double[n];
            boolean[] done = new boolean[n];
            boolean[] inStack = new boolean[n];
            for (int i = 0; i < n; i++) {
                computeStepTiming(i, steps, predecessors, tStart, tFinish, done, inStack);
            }

            double pipelinedTotalTicks = 0.0;
            PlanStep bottleneck = null;
            for (int i = 0; i < n; i++) {
                pipelinedTotalTicks = Math.max(pipelinedTotalTicks, tFinish[i]);
                if (steps.get(i).totalDurationTicks() > (bottleneck == null ? 0.0 : bottleneck.totalDurationTicks())) bottleneck = steps.get(i);
            }

            long finalEtaTicks = (long) Math.ceil(pipelinedTotalTicks);
            return new PlanResult(finalEtaTicks, formatEtaDuration(finalEtaTicks / 20.0),
                    bottleneck != null ? bottleneck.stepName() : "", bottleneck != null ? bottleneck.boundPageId() : "", steps, coProcessors);
        }

        private static void computeStepTiming(int i, List<PlanStep> steps, List<List<Integer>> predecessors,
                                              double[] tStart, double[] tFinish, boolean[] done, boolean[] inStack) {
            if (done[i] || inStack[i]) return;
            inStack[i] = true;
            PlanStep step = steps.get(i);
            List<Integer> preds = predecessors.get(i);

            double maxPredStartPlusUnit = 0.0;
            double maxPredFinish = 0.0;
            for (int p : preds) {
                computeStepTiming(p, steps, predecessors, tStart, tFinish, done, inStack);
                maxPredStartPlusUnit = Math.max(maxPredStartPlusUnit, tStart[p] + steps.get(p).unitDurationTicks());
                maxPredFinish = Math.max(maxPredFinish, tFinish[p]);
            }

            tStart[i] = maxPredStartPlusUnit;
            double selfFinish = tStart[i] + step.totalDurationTicks();
            tFinish[i] = preds.isEmpty() ? selfFinish : Math.max(selfFinish, maxPredFinish + step.unitDurationTicks());
            inStack[i] = false;
            done[i] = true;
        }

        public static String formatEtaDuration(double seconds) {
            if (seconds <= 0.05) return "< 1s";
            if (seconds < 60.0) return String.format(Locale.ROOT, "~%.1fs", seconds);
            long totalSec = Math.round(seconds);
            long hours = totalSec / 3600;
            long mins = (totalSec % 3600) / 60;
            long secs = totalSec % 60;
            return hours > 0
                    ? String.format(Locale.ROOT, "~%dh %dm %ds", hours, mins, secs)
                    : String.format(Locale.ROOT, "~%dm %ds", mins, secs);
        }

        private static boolean demandProducesInput(PagePlanDemand demand, ResourceLocation reqIn) {
            return demand.page != null
                    ? Patterns.pageProducesOutput(demand.page, reqIn)
                    : Objects.equals(demand.patternId.getPrimaryOutputId(), reqIn);
        }
    }

    /** How long one run of a page takes and how many run at once: its slowest machine decides. */
    public static final class PageDuration {

        private PageDuration() {}

        public static ProcessingSpec evaluate(CoreStoragePages.Page page) {
            if (page == null || page.getGraph() == null || page.getGraph().getNodes().isEmpty()) {
                return new ProcessingSpec(20.0, 1, "", "Standard Crafting", "Item");
            }

            CoreModelNode criticalNode = null;
            double maxTimePerBatch = 0.0;
            for (CoreModelNode node : page.getGraph().getNodes()) {
                if (node == null || node.isReroute()) continue;
                double timePerBatch = unitTicks(node) / parallel(node);
                if (criticalNode == null || timePerBatch > maxTimePerBatch) {
                    maxTimePerBatch = timePerBatch;
                    criticalNode = node;
                }
            }
            if (criticalNode == null) {
                return new ProcessingSpec(20.0, 1, page.getId(), page.getName(), page.getName());
            }
            String outputName = !criticalNode.getOutputs().isEmpty()
                    ? criticalNode.getOutputs().get(0).getDisplayName()
                    : criticalNode.getMachineDisplayName();
            return new ProcessingSpec(unitTicks(criticalNode), parallel(criticalNode), page.getId(), page.getName(), outputName);
        }

        private static double unitTicks(CoreModelNode node) {
            double unitTicks = CoreModelNodeLogic.Performance.computeCompoundCycleDurationTicks(node);
            return unitTicks > 0.0 ? unitTicks : Math.max(1.0, node.getBaseDurationTicks());
        }

        private static int parallel(CoreModelNode node) {
            return Math.max(1, (int) Math.round(node.getTotalParallel() * node.getMachineCount()));
        }
    }

    /** Makes a board page for a pattern, with input and output slots, in the "ae2" folder, and links it. */
    public static final class PageGenerator {

        private PageGenerator() {}

        public static CoreStoragePages.Page createPageFromPatternStack(ItemStack stack, Level level) {
            if (stack == null || stack.isEmpty()) return null;

            IPatternDetails decoded = PatternDetailsHelper.decodePattern(stack, level);
            if (decoded != null) {
                List<CoreModelRecipe.Stack> inputs = new ArrayList<>();
                if (decoded.getInputs() != null) {
                    for (var input : decoded.getInputs()) {
                        var possibles = input == null ? null : input.getPossibleInputs();
                        if (possibles != null && possibles.length > 0) addIfPresent(inputs, convertGenericStack(possibles[0]));
                    }
                }
                List<CoreModelRecipe.Stack> outputs = new ArrayList<>();
                if (decoded.getOutputs() != null) {
                    for (var out : decoded.getOutputs()) addIfPresent(outputs, convertGenericStack(out));
                }
                return buildAndRegisterPage(PatternId.of(decoded), inputs, outputs);
            }

            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
            CoreModelRecipe.Stack output = CoreModelRecipe.Stack.item(itemId, stack.getHoverName().getString(), 1.0, 1.0);
            return buildAndRegisterPage(PatternId.of(stack, level), List.of(), List.of(output));
        }

        private static void addIfPresent(List<CoreModelRecipe.Stack> list, CoreModelRecipe.Stack stack) {
            if (stack != null) list.add(stack);
        }

        /** What the pattern terminal is encoding right now. */
        record TerminalPattern(PatternId patternId, List<CoreModelRecipe.Stack> inputs, List<CoreModelRecipe.Stack> outputs) {}

        static TerminalPattern readTerminal(PatternEncodingTermMenu menu) {
            List<CoreModelRecipe.Stack> inputs = new ArrayList<>();
            List<CoreModelRecipe.Stack> outputs = new ArrayList<>();
            ItemStack representative = ItemStack.EMPTY;
            if (menu.getMode() == appeng.parts.encoding.EncodingMode.CRAFTING) {
                for (Slot slot : menu.getCraftingGridSlots()) {
                    if (slot == null || !slot.hasItem()) continue;
                    ItemStack is = slot.getItem();
                    inputs.add(CoreModelRecipe.Stack.item(ForgeRegistries.ITEMS.getKey(is.getItem()), is.getHoverName().getString(), 1.0, 1.0));
                }
                int outSlotIdx = menu.getCraftingGridSlots().length;
                representative = outSlotIdx < menu.slots.size() ? menu.getSlot(outSlotIdx).getItem() : ItemStack.EMPTY;
                if (!representative.isEmpty()) {
                    outputs.add(CoreModelRecipe.Stack.item(ForgeRegistries.ITEMS.getKey(representative.getItem()), representative.getHoverName().getString(), representative.getCount(), 1.0));
                }
            } else {
                readProcessingSlots(menu.getProcessingInputSlots(), inputs);
                readProcessingSlots(menu.getProcessingOutputSlots(), outputs);
                if (menu.getProcessingOutputSlots() != null) {
                    for (Slot slot : menu.getProcessingOutputSlots()) {
                        if (slot != null && slot.hasItem()) {
                            representative = slot.getItem().copy();
                            break;
                        }
                    }
                }
            }
            String primaryName = !outputs.isEmpty() ? outputs.get(0).getDisplayName() : "Pattern";
            return new TerminalPattern(PatternId.ofIngredients(inputs, outputs, primaryName, representative), inputs, outputs);
        }

        static CoreStoragePages.Page createPage(TerminalPattern pattern) {
            return buildAndRegisterPage(pattern.patternId(), pattern.inputs(), pattern.outputs());
        }

        private static void readProcessingSlots(Slot[] slots, List<CoreModelRecipe.Stack> targetList) {
            if (slots == null) return;
            for (Slot slot : slots) {
                if (slot != null && slot.hasItem()) addIfPresent(targetList, convertGenericStack(GenericStack.fromItemStack(slot.getItem())));
            }
        }

        private static CoreStoragePages.Page buildAndRegisterPage(PatternId patternId, List<CoreModelRecipe.Stack> inputs, List<CoreModelRecipe.Stack> outputs) {
            String name = patternId.getDisplayName();
            if (name.isEmpty() || name.equals("AE2 Pattern")) {
                name = !outputs.isEmpty() ? outputs.get(0).getDisplayName() : "Pattern";
            }

            CoreStoragePages.Page page = CoreStoragePages.Page.createDefault("[AE2] " + name);
            page.setFolderPath("ae2");
            if (!patternId.getOutputIcon().isEmpty()) {
                page.setRepresentativeIcon(patternId.getOutputIcon());
            }

            // Input slots down the left, output slots down the right.
            CoreModelGraph graph = page.getGraph();
            for (int i = 0; i < inputs.size() + outputs.size(); i++) {
                boolean isOutput = i >= inputs.size();
                CoreModelRecipe.Stack stack = isOutput ? outputs.get(i - inputs.size()) : inputs.get(i);
                CoreModelNode junction = CoreModelNode.createReroute(isOutput ? 560.0 : 60.0, 60.0 + (isOutput ? i - inputs.size() : i) * 45.0);
                junction.bindRerouteIngredient(stack.copy());
                if (isOutput) junction.setOutputPort(true);
                junction.setTargetBatchAmount(stack.getAmount());
                graph.addNode(junction);
            }

            CoreStorage.getInstance().addPage(page);
            Patterns.getInstance().bind(patternId, page);
            return page;
        }

        private static CoreModelRecipe.Stack convertGenericStack(GenericStack gs) {
            if (gs == null) return null;
            if (gs.what() instanceof AEItemKey ak) {
                return CoreModelRecipe.Stack.item(ForgeRegistries.ITEMS.getKey(ak.getItem()), ak.getItem().getDescription().getString(), gs.amount(), 1.0);
            }
            if (gs.what() instanceof AEFluidKey fk) {
                return CoreModelRecipe.Stack.fluid(ForgeRegistries.FLUIDS.getKey(fk.getFluid()), fk.getDisplayName().getString(), (int) gs.amount(), 1.0);
            }
            return null;
        }
    }

    /** A crafting time estimate: the total, the slowest step, and each step. */
    public record PlanResult(
            long totalDurationTicks,
            String formattedEta,
            String bottleneckName,
            String bottleneckPageId,
            List<PlanStep> steps,
            int coProcessors
    ) {
        public static final PlanResult EMPTY = new PlanResult(0L, "0s", "", "", List.of(), 0);

        public PlanResult {
            steps = Collections.unmodifiableList(steps);
        }

        public boolean hasBottleneckPage() {
            return !bottleneckPageId.isEmpty();
        }
    }

    /** One step of a crafting estimate: a linked page, or an unlinked pattern. */
    public record PlanStep(
            String stepName,
            long totalCount,
            double unitDurationTicks,
            double totalDurationTicks,
            String boundPageId,
            String boundPageName
    ) {}

    /** How long one run of a page takes and how many run at once. */
    public record ProcessingSpec(
            double unitDurationTicks,
            int effectiveParallel,
            String pageId,
            String pageName,
            String primaryOutputName
    ) {
        public ProcessingSpec {
            unitDurationTicks = Math.max(1.0, unitDurationTicks);
            effectiveParallel = Math.max(1, effectiveParallel);
            pageId = pageId != null ? pageId : "";
            pageName = pageName != null ? pageName : "Page";
            primaryOutputName = primaryOutputName != null ? primaryOutputName : "Output";
        }
    }

    /** A pattern linked to a board page. Saved with the boards. */
    public record Binding(PatternId patternId, String pageId, String pageName, long boundTimestamp) {
        public Binding {
            Objects.requireNonNull(patternId, "PatternId cannot be null");
            Objects.requireNonNull(pageId, "PageId cannot be null");
            pageName = pageName != null ? pageName : "Page";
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
            return new Binding(PatternId.deserializeNBT(tag.getCompound("patternId")), tag.getString("pageId"),
                    tag.getString("pageName"), tag.getLong("timestamp"));
        }
    }

    /** Identifies a pattern by what it makes from what. Two ids are equal when their keys are. */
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
            GenericStack primaryOut = pattern.getPrimaryOutput();
            ItemStack icon = ItemStack.EMPTY;
            String name = "AE2 Pattern";
            ResourceLocation outputId = null;
            if (primaryOut != null) {
                if (primaryOut.what() instanceof AEItemKey ak) {
                    icon = ak.toStack((int) Math.max(1, primaryOut.amount()));
                    name = icon.getHoverName().getString();
                    outputId = ForgeRegistries.ITEMS.getKey(icon.getItem());
                } else if (primaryOut.what() instanceof AEFluidKey fk) {
                    name = fk.getDisplayName().getString();
                    outputId = ForgeRegistries.FLUIDS.getKey(fk.getFluid());
                }
            }
            return new PatternId(computePatternSignature(pattern), name, icon, outputId);
        }

        public static PatternId of(ItemStack patternStack) {
            return of(patternStack, resolveClientLevel());
        }

        public static PatternId of(ItemStack patternStack, Level level) {
            if (patternStack == null || patternStack.isEmpty()) {
                return ofKey("empty", "Empty Pattern", ItemStack.EMPTY);
            }
            var decoded = PatternDetailsHelper.decodePattern(patternStack, level != null ? level : resolveClientLevel());
            if (decoded != null) return of(decoded);

            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(patternStack.getItem());
            CompoundTag tag = patternStack.getTag();
            String key = tag != null ? "tag:" + tag.toString().hashCode() : "item:" + itemId;
            return new PatternId(key, patternStack.getHoverName().getString(), patternStack, itemId);
        }

        public static PatternId ofIngredients(List<CoreModelRecipe.Stack> inputs, List<CoreModelRecipe.Stack> outputs, String displayName, ItemStack representative) {
            StringBuilder sb = new StringBuilder();
            appendStacks(sb, "out:", outputs);
            appendStacks(sb, "in:", inputs);
            ResourceLocation primaryOutputId = !outputs.isEmpty() && outputs.get(0) != null ? outputs.get(0).getId() : null;
            return new PatternId(sb.length() > 0 ? sb.toString() : "empty", displayName, representative, primaryOutputId);
        }

        private static void appendStacks(StringBuilder sb, String prefix, List<CoreModelRecipe.Stack> stacks) {
            for (CoreModelRecipe.Stack s : stacks) {
                if (s != null && s.getId() != null) sb.append(prefix).append(s.getId()).append("x").append((long) s.getAmount()).append(";");
            }
        }

        private static void appendGeneric(StringBuilder sb, String prefix, GenericStack s) {
            if (s != null && s.what() != null) sb.append(prefix).append(s.what().getId()).append("x").append(s.amount()).append(";");
        }

        private static String computePatternSignature(IPatternDetails pattern) {
            StringBuilder sb = new StringBuilder();
            if (pattern.getOutputs() != null) {
                for (GenericStack out : pattern.getOutputs()) appendGeneric(sb, "out:", out);
            }
            if (pattern.getInputs() != null) {
                for (var in : pattern.getInputs()) {
                    var possibles = in == null ? null : in.getPossibleInputs();
                    if (possibles != null && possibles.length > 0) appendGeneric(sb, "in:", possibles[0]);
                }
            }
            if (sb.length() > 0) return sb.toString();
            var def = pattern.getDefinition();
            return def != null ? def.toString() : "pattern:" + pattern.hashCode();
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

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("key", key);
            tag.putString("displayName", displayName);
            if (!outputIcon.isEmpty()) tag.put("icon", outputIcon.save(new CompoundTag()));
            if (primaryOutputId != null) tag.putString("outputId", primaryOutputId.toString());
            return tag;
        }

        public static PatternId deserializeNBT(CompoundTag tag) {
            ItemStack icon = tag.contains("icon") ? ItemStack.of(tag.getCompound("icon")) : ItemStack.EMPTY;
            ResourceLocation outputId = tag.contains("outputId") ? ResourceLocation.tryParse(tag.getString("outputId")) : null;
            return new PatternId(tag.getString("key"), tag.getString("displayName"), icon, outputId);
        }

        @Override
        public boolean equals(Object o) {
            return this == o || (o instanceof PatternId other && key.equals(other.key));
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

    /** The pattern-to-page links, one page per pattern, saved with the boards. Also reads what a page makes and uses. */
    public static final class Patterns {
        private static final Patterns INSTANCE = new Patterns();

        private final Map<String, Binding> bindingsByPatternKey = new ConcurrentHashMap<>();
        private final Map<String, String> pageIdToPatternKey = new ConcurrentHashMap<>();

        private Patterns() {
            CoreStorage.getInstance().addPageLifecycleListener(new CoreStorage.PageListener() {
                @Override
                public void onPageRemoved(CoreStoragePages.Page page, int index) {
                    if (page != null) unbindPage(page.getId());
                }
            });
            CoreStorage.getInstance().registerStorageExtension("ae2Bindings", new CoreStorage.Extension() {
                @Override
                public void onReset() {
                    clear();
                }

                @Override
                public CompoundTag serialize() {
                    CompoundTag tag = new CompoundTag();
                    ListTag list = new ListTag();
                    for (Binding entry : bindingsByPatternKey.values()) list.add(entry.serializeNBT());
                    tag.put("bindings", list);
                    return tag;
                }

                @Override
                public void deserialize(CompoundTag tag) {
                    clear();
                    if (tag == null || !tag.contains("bindings", Tag.TAG_LIST)) return;
                    ListTag list = tag.getList("bindings", Tag.TAG_COMPOUND);
                    for (int i = 0; i < list.size(); i++) {
                        Binding entry = Binding.deserializeNBT(list.getCompound(i));
                        bindingsByPatternKey.put(entry.patternId().getKey(), entry);
                        pageIdToPatternKey.put(entry.pageId(), entry.patternId().getKey());
                    }
                }
            });
        }

        public static Patterns getInstance() {
            return INSTANCE;
        }

        /** Links the pattern to the page, dropping any older link of either. */
        public void bind(PatternId patternId, CoreStoragePages.Page page) {
            if (patternId == null || page == null || page.getId() == null || page.getId().isEmpty()) return;
            String pageId = page.getId();
            Binding existingForPattern = bindingsByPatternKey.get(patternId.getKey());
            if (existingForPattern != null) pageIdToPatternKey.remove(existingForPattern.pageId());
            String existingPatternKey = pageIdToPatternKey.get(pageId);
            if (existingPatternKey != null) bindingsByPatternKey.remove(existingPatternKey);

            bindingsByPatternKey.put(patternId.getKey(), new Binding(patternId, pageId, page.getName(), System.currentTimeMillis()));
            pageIdToPatternKey.put(pageId, patternId.getKey());
        }

        public void unbindPage(String pageId) {
            if (pageId == null || pageId.isEmpty()) return;
            String patternKey = pageIdToPatternKey.remove(pageId);
            if (patternKey != null) bindingsByPatternKey.remove(patternKey);
        }

        /** The page linked to this pattern, or else to another pattern with the same main output. */
        public Optional<CoreStoragePages.Page> getDirectBoundPage(PatternId patternId) {
            if (patternId == null) return Optional.empty();
            Binding entry = bindingsByPatternKey.get(patternId.getKey());
            if (entry != null) return CoreStorage.getInstance().getPage(entry.pageId());
            if (patternId.getPrimaryOutputId() != null) {
                for (Binding candidate : bindingsByPatternKey.values()) {
                    if (Objects.equals(candidate.patternId().getPrimaryOutputId(), patternId.getPrimaryOutputId())) {
                        return CoreStorage.getInstance().getPage(candidate.pageId());
                    }
                }
            }
            return Optional.empty();
        }

        /** As {@link #getDirectBoundPage}, or else any linked page that makes the main output. */
        public Optional<CoreStoragePages.Page> getBoundPage(PatternId patternId) {
            Optional<CoreStoragePages.Page> direct = getDirectBoundPage(patternId);
            if (direct.isPresent() || patternId == null || patternId.getPrimaryOutputId() == null) return direct;
            for (Binding candidate : bindingsByPatternKey.values()) {
                Optional<CoreStoragePages.Page> pageOpt = CoreStorage.getInstance().getPage(candidate.pageId());
                if (pageOpt.isPresent() && pageProducesOutput(pageOpt.get(), patternId.getPrimaryOutputId())) return pageOpt;
            }
            return Optional.empty();
        }

        public Optional<CoreStoragePages.Page> getBoundPage(ItemStack patternStack) {
            if (patternStack == null || patternStack.isEmpty()) return Optional.empty();
            return getBoundPage(PatternId.of(patternStack));
        }

        public Optional<Binding> getBindingForPage(String pageId) {
            if (pageId == null || pageId.isEmpty()) return Optional.empty();
            String patternKey = pageIdToPatternKey.get(pageId);
            return patternKey == null ? Optional.empty() : Optional.ofNullable(bindingsByPatternKey.get(patternKey));
        }

        public boolean isPageBound(String pageId) {
            return pageId != null && !pageId.isEmpty() && pageIdToPatternKey.containsKey(pageId);
        }

        public void clear() {
            bindingsByPatternKey.clear();
            pageIdToPatternKey.clear();
        }

        /** A slot with wires coming in and none going out: an output of the page. */
        private static boolean isOutputJunction(CoreModelGraph graph, CoreModelNode node) {
            if (!node.isReroute()) return false;
            boolean hasIncoming = false;
            boolean hasOutgoing = false;
            for (CoreModelGraph.ConnectionEdge edge : graph.getConnections()) {
                if (edge.toNodeId().equals(node.getId())) hasIncoming = true;
                if (edge.fromNodeId().equals(node.getId())) hasOutgoing = true;
            }
            return hasIncoming && !hasOutgoing;
        }

        private static boolean isOutputSlotFor(CoreModelGraph graph, CoreModelNode node, ResourceLocation outputId) {
            return node.isReroute() && node.getRerouteIngredient() != null
                    && outputId.equals(node.getRerouteIngredient().getId()) && isOutputJunction(graph, node);
        }

        private static double machineOutputAmount(CoreModelNode node, ResourceLocation outputId) {
            if (node.isReroute()) return 0.0;
            for (CoreModelRecipe.Stack out : node.getOutputs()) {
                if (out != null && outputId.equals(out.getId()) && out.getAmount() > 0) return out.getAmount();
            }
            return 0.0;
        }

        private static List<CoreModelNode> nodes(CoreStoragePages.Page page) {
            if (page == null || page.getGraph() == null) return List.of();
            return page.getGraph().getNodes().stream().filter(Objects::nonNull).toList();
        }

        public static boolean pageProducesOutput(CoreStoragePages.Page page, ResourceLocation outputId) {
            if (outputId == null) return false;
            for (CoreModelNode node : nodes(page)) {
                if (node.isReroute() ? isOutputSlotFor(page.getGraph(), node, outputId)
                        : node.getOutputs().stream().anyMatch(out -> out != null && outputId.equals(out.getId()))) {
                    return true;
                }
            }
            return false;
        }

        /** How much one run of the page makes: from its output slot, else from the machine making it, else 1. */
        public static double findPageBatchOutputAmount(CoreStoragePages.Page page, ResourceLocation outputId) {
            if (outputId == null) return 1.0;
            for (CoreModelNode node : nodes(page)) {
                if (isOutputSlotFor(page.getGraph(), node, outputId)) {
                    double amount = node.getTargetBatchAmount() > 0 ? node.getTargetBatchAmount() : Math.max(0.0, node.getRerouteIngredient().getAmount());
                    if (amount > 0.0) return amount;
                }
            }
            for (CoreModelNode node : nodes(page)) {
                double amount = machineOutputAmount(node, outputId);
                if (amount > 0.0) return amount;
            }
            return 1.0;
        }

        /** The page's output slots, or when it has none, everything its machines make. */
        public static Map<ResourceLocation, Double> extractAllPageOutputs(CoreStoragePages.Page page) {
            Map<ResourceLocation, Double> junctionOutputs = new HashMap<>();
            Map<ResourceLocation, Double> machineOutputs = new HashMap<>();
            for (CoreModelNode node : nodes(page)) {
                if (node.isReroute()) {
                    if (node.getRerouteIngredient() == null || !isOutputJunction(page.getGraph(), node)) continue;
                    ResourceLocation id = node.getRerouteIngredient().getId();
                    if (id == null) continue;
                    double amount = node.getTargetBatchAmount() > 0 ? node.getTargetBatchAmount() : Math.max(1.0, node.getRerouteIngredient().getAmount());
                    junctionOutputs.merge(id, amount, Double::sum);
                } else {
                    for (CoreModelRecipe.Stack out : node.getOutputs()) {
                        if (out != null && out.getId() != null) machineOutputs.merge(out.getId(), Math.max(1.0, out.getAmount()), Double::sum);
                    }
                }
            }
            return !junctionOutputs.isEmpty() ? junctionOutputs : machineOutputs;
        }

        /** Everything the machine making this output makes, or the whole page's outputs. */
        public static Map<ResourceLocation, Double> extractPageOutputsForPrimary(CoreStoragePages.Page page, ResourceLocation primaryId) {
            for (CoreModelNode node : nodes(page)) {
                if (node.isReroute() || node.getOutputs().stream().noneMatch(out -> out != null && Objects.equals(out.getId(), primaryId))) continue;
                Map<ResourceLocation, Double> outputs = new HashMap<>();
                for (CoreModelRecipe.Stack out : node.getOutputs()) {
                    if (out != null && out.getId() != null) outputs.put(out.getId(), Math.max(1.0, out.getAmount()));
                }
                return outputs;
            }
            return extractAllPageOutputs(page);
        }

        /** The page's input slots and everything its machines use. */
        public static Set<ResourceLocation> extractAllPageInputs(CoreStoragePages.Page page) {
            Set<ResourceLocation> inputs = new HashSet<>();
            for (CoreModelNode node : nodes(page)) {
                if (node.isReroute()) {
                    if (node.getRerouteIngredient() != null && !isOutputJunction(page.getGraph(), node) && node.getRerouteIngredient().getId() != null) {
                        inputs.add(node.getRerouteIngredient().getId());
                    }
                } else {
                    for (CoreModelRecipe.Stack in : node.getInputs()) {
                        if (in != null && in.getId() != null) inputs.add(in.getId());
                    }
                }
            }
            return inputs;
        }
    }
}
