package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

public final class CoreModelRecipe {
    private CoreModelRecipe() {}

    /**
     * Domain record model representing an indexed recipe for search and filtering.
     */
    public record Searchable(
            Object recipe,
            ResourceLocation recipeId,
            String displayName,
            String modId,
            String categoryId,
            String categoryName,
            String inputIndex,
            String outputIndex,
            ResourceLocation[] inputIds,
            ResourceLocation[] outputIds,
            String[] inputNames,
            String[] outputNames,
            boolean isSupported,
            String workstationIndex
    ) {
        public Searchable(
                Object recipe,
                ResourceLocation recipeId,
                String displayName,
                String modId,
                String categoryId,
                String categoryName,
                String inputIndex,
                String outputIndex,
                ResourceLocation[] inputIds,
                ResourceLocation[] outputIds,
                String[] inputNames,
                String[] outputNames,
                boolean isSupported
        ) {
            this(recipe, recipeId, displayName, modId, categoryId, categoryName, inputIndex, outputIndex, inputIds, outputIds, inputNames, outputNames, isSupported, "");
        }

        public Searchable(
                Object recipe,
                String displayName,
                String modId,
                String categoryId,
                String categoryName,
                String inputIndex,
                String outputIndex,
                ResourceLocation[] inputIds,
                ResourceLocation[] outputIds,
                String[] inputNames,
                String[] outputNames,
                boolean isSupported
        ) {
            this(recipe, null, displayName, modId, categoryId, categoryName, inputIndex, outputIndex, inputIds, outputIds, inputNames, outputNames, isSupported, "");
        }

        public Searchable(
                Object recipe,
                String displayName,
                String modId,
                String categoryId,
                String categoryName,
                String inputIndex,
                String outputIndex,
                ResourceLocation[] inputIds,
                ResourceLocation[] outputIds,
                String[] inputNames,
                String[] outputNames
        ) {
            this(recipe, null, displayName, modId, categoryId, categoryName, inputIndex, outputIndex, inputIds, outputIds, inputNames, outputNames, true, "");
        }

        public Searchable(
                Object recipe,
                String displayName,
                String modId,
                String categoryId,
                String categoryName,
                String inputIndex,
                String outputIndex
        ) {
            this(recipe, null, displayName, modId, categoryId, categoryName, inputIndex, outputIndex, null, null, null, null, true, "");
        }

        public boolean hasExactInput(ResourceLocation id) {
            if (id == null || inputIds == null) return false;
            for (ResourceLocation rid : inputIds) {
                if (id.equals(rid)) return true;
            }
            return false;
        }

        public boolean hasExactOutput(ResourceLocation id) {
            if (id == null || outputIds == null) return false;
            for (ResourceLocation rid : outputIds) {
                if (id.equals(rid)) return true;
            }
            return false;
        }

        public boolean hasInputPath(String path) {
            if (path == null || inputIds == null) return false;
            for (ResourceLocation rid : inputIds) {
                if (path.equalsIgnoreCase(rid.getPath())) return true;
            }
            return false;
        }

        public boolean hasOutputPath(String path) {
            if (path == null || outputIds == null) return false;
            for (ResourceLocation rid : outputIds) {
                if (path.equalsIgnoreCase(rid.getPath())) return true;
            }
            return false;
        }

        public boolean hasExactInputName(String name) {
            if (name == null || inputNames == null) return false;
            for (String s : inputNames) {
                if (name.equalsIgnoreCase(s)) return true;
            }
            return false;
        }

        public boolean hasExactOutputName(String name) {
            if (name == null || outputNames == null) return false;
            for (String s : outputNames) {
                if (name.equalsIgnoreCase(s)) return true;
            }
            return false;
        }

        public boolean hasInput(String token) {
            if (token == null || token.isEmpty()) return false;
            return inputIndex != null && inputIndex.contains(token.toLowerCase(Locale.ROOT));
        }

        public boolean hasOutput(String token) {
            if (token == null || token.isEmpty()) return false;
            return outputIndex != null && outputIndex.contains(token.toLowerCase(Locale.ROOT));
        }

        public String inputSearchIndex() {
            return inputIndex != null ? inputIndex : "";
        }

        public String outputSearchIndex() {
            return outputIndex != null ? outputIndex : "";
        }

        public String workstationSearchIndex() {
            return workstationIndex != null ? workstationIndex : "";
        }
    }

    public static class Stack {
        public enum Type {
            ITEM,
            FLUID
        }

        private final Type type;
        private ResourceLocation id;
        private final String displayName;
        private final double amount;
        private double chance; // 0.0 ~ 1.0 (1.0 = 100%)
        private final java.util.List<ResourceLocation> alternatives = new java.util.ArrayList<>();
        private int selectedAltIndex = 0;

        public Stack(Type type, ResourceLocation id, String displayName, double amount, double chance) {
            this.type = type;
            this.id = id;
            this.displayName = displayName;
            this.amount = amount;
            this.chance = Math.max(0.0, Math.min(1.0, chance));
            if (id != null) {
                this.alternatives.add(id);
            }
        }

        public static Stack item(ResourceLocation id, String displayName, double amount, double chance) {
            return new Stack(Type.ITEM, id, displayName, amount, chance);
        }

        public static Stack item(ResourceLocation id, String displayName, double amount) {
            return new Stack(Type.ITEM, id, displayName, amount, 1.0);
        }

        public static Stack fluid(ResourceLocation id, String displayName, double amountMilliBuckets, double chance) {
            return new Stack(Type.FLUID, id, displayName, amountMilliBuckets, chance);
        }

        public static Stack fluid(ResourceLocation id, String displayName, double amountMilliBuckets) {
            return new Stack(Type.FLUID, id, displayName, amountMilliBuckets, 1.0);
        }

        public static Stack stressUnit(double amount) {
            return new Stack(Type.ITEM, ResourceLocation.tryParse("create:stress_units"), "Stress Units", amount, 1.0);
        }

        public boolean isStressUnit() {
            return this.id != null && (this.id.toString().equals("create:stress_units") || this.id.getPath().equals("stress_units"));
        }

        public Type getType() {
            return type;
        }

        public ResourceLocation getId() {
            return id;
        }

        public java.util.List<ResourceLocation> getAlternatives() {
            return alternatives;
        }

        public void setAlternatives(java.util.List<ResourceLocation> alts) {
            this.alternatives.clear();
            if (alts != null) {
                for (ResourceLocation r : alts) {
                    if (r != null && !this.alternatives.contains(r)) {
                        this.alternatives.add(r);
                    }
                }
            }
            if (this.id != null && !this.alternatives.contains(this.id)) {
                this.alternatives.add(0, this.id);
            }
        }

        public Stack copy() {
            Stack c = new Stack(this.type, this.id, this.displayName, this.amount, this.chance);
            c.setAlternatives(new java.util.ArrayList<>(this.alternatives));
            c.selectedAltIndex = this.selectedAltIndex;
            c.tierChanceBoost = this.tierChanceBoost;
            return c;
        }

        public Stack withAmount(double newAmount) {
            Stack c = new Stack(this.type, this.id, this.displayName, Math.max(0.0, newAmount), this.chance);
            c.setAlternatives(new java.util.ArrayList<>(this.alternatives));
            c.selectedAltIndex = this.selectedAltIndex;
            c.tierChanceBoost = this.tierChanceBoost;
            return c;
        }

        public void addAlternative(ResourceLocation alt) {
            if (alt != null && !this.alternatives.contains(alt)) {
                this.alternatives.add(alt);
            }
            if (this.id != null && !this.alternatives.contains(this.id)) {
                this.alternatives.add(0, this.id);
            }
        }

        public boolean hasAlternatives() {
            return alternatives.size() > 1;
        }

        public boolean selectAlternative(ResourceLocation targetId) {
            if (targetId == null) return false;
            int idx = alternatives.indexOf(targetId);
            if (idx >= 0) {
                this.id = targetId;
                this.selectedAltIndex = idx;
                return true;
            }
            return false;
        }

        public void cycleAlternative(int delta) {
            if (alternatives.isEmpty()) return;
            selectedAltIndex = (selectedAltIndex + delta) % alternatives.size();
            if (selectedAltIndex < 0) selectedAltIndex += alternatives.size();
            this.id = alternatives.get(selectedAltIndex);
        }

        public boolean matches(Stack other) {
            if (other == null) return false;
            return this.type == other.type && Objects.equals(this.id, other.id);
        }

        public boolean matchesOrAlternative(Stack other) {
            if (other == null || other.type != this.type) return false;
            if (Objects.equals(this.id, other.id)) return true;
            return other.id != null && this.alternatives.contains(other.id);
        }

        public String getDisplayName() {
            if (id == null) {
                return displayName != null ? displayName : "";
            }
            String resolvedName = resolveRegistryDisplayName();
            if (resolvedName != null && !resolvedName.isEmpty()) {
                return resolvedName;
            }
            return displayName != null ? displayName : "";
        }

        private String resolveRegistryDisplayName() {
            try {
                return type == Type.FLUID ? resolveFluidDisplayName() : resolveItemDisplayName();
            } catch (Throwable ignored) {
                return null;
            }
        }

        private String resolveFluidDisplayName() {
            var fluid = ForgeRegistries.FLUIDS.getValue(id);
            if (fluid == null || fluid == net.minecraft.world.level.material.Fluids.EMPTY) {
                return null;
            }
            String name = fluid.getFluidType().getDescription().getString();
            if (isValidDisplayName(name) && !name.equalsIgnoreCase("empty")) {
                return name;
            }
            return null;
        }

        private String resolveItemDisplayName() {
            var item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null || item == Items.AIR) {
                return null;
            }
            String name = item.getDescription().getString();
            return isValidDisplayName(name) ? name : null;
        }

        private static boolean isValidDisplayName(String name) {
            return name != null && !name.isEmpty() && !name.equalsIgnoreCase("air");
        }

        private double tierChanceBoost = 0.0;

        public double getAmount() {
            return amount;
        }

        public double getChance() {
            return chance;
        }

        public double getTierChanceBoost() {
            return tierChanceBoost;
        }

        public void setTierChanceBoost(double tierChanceBoost) {
            this.tierChanceBoost = tierChanceBoost;
        }

        public void setChance(double chance) {
            this.chance = Math.max(0.0, Math.min(1.0, chance));
        }

        public double getEffectiveChance(int tierDelta) {
            if (chance >= 1.0 && tierChanceBoost >= 0.0) return 1.0;
            if (tierChanceBoost == 0.0 || tierDelta <= 0) return chance;
            return Math.min(1.0, Math.max(0.0, chance + tierDelta * tierChanceBoost));
        }

        public double getExpectedAmount() {
            return amount * chance;
        }

        public double getExpectedAmount(int tierDelta) {
            return amount * getEffectiveChance(tierDelta);
        }

        public boolean isFluid() {
            return type == Type.FLUID;
        }

        public boolean isItem() {
            return type == Type.ITEM;
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("type", type.name());
            if (id != null) {
                tag.putString("id", id.toString());
            }
            if (displayName != null && !displayName.isEmpty()) {
                tag.putString("name", displayName);
            }
            tag.putDouble("amount", amount);
            if (Math.abs(chance - 1.0) > 0.0001) {
                tag.putDouble("chance", chance);
            }
            if (Math.abs(tierChanceBoost) > 0.00001) {
                tag.putDouble("tierChanceBoost", tierChanceBoost);
            }
            if (!alternatives.isEmpty()) {
                net.minecraft.nbt.ListTag altList = new net.minecraft.nbt.ListTag();
                for (ResourceLocation alt : alternatives) {
                    altList.add(net.minecraft.nbt.StringTag.valueOf(alt.toString()));
                }
                tag.put("alternatives", altList);
            }
            return tag;
        }

        public static Stack deserializeNBT(CompoundTag tag) {
            Type type = Type.valueOf(tag.getString("type"));
            ResourceLocation id = tag.contains("id") && !tag.getString("id").isEmpty() ? ResourceLocation.tryParse(tag.getString("id")) : null;
            String name = tag.contains("name") ? tag.getString("name") : (id != null ? id.getPath() : "");
            double amount = tag.getDouble("amount");
            double chance = tag.contains("chance") ? tag.getDouble("chance") : 1.0;
            Stack stack = new Stack(type, id, name, amount, chance);
            if (tag.contains("tierChanceBoost")) {
                stack.setTierChanceBoost(tag.getDouble("tierChanceBoost"));
            }
            if (tag.contains("alternatives", 9)) { // 9 = TAG_List
                net.minecraft.nbt.ListTag altList = tag.getList("alternatives", 8); // 8 = TAG_String
                java.util.List<ResourceLocation> alts = new java.util.ArrayList<>();
                for (int i = 0; i < altList.size(); i++) {
                    ResourceLocation altId = ResourceLocation.tryParse(altList.getString(i));
                    if (altId != null) alts.add(altId);
                }
                stack.setAlternatives(alts);
            }
            return stack;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Stack that)) return false;
            return type == that.type && Objects.equals(id, that.id);
        }

        @Override
        public int hashCode() {
            return Objects.hash(type, id);
        }
    }

    /**
     * Pure domain intermediate representation (IR) holding extracted recipe execution details.
     * Shared across external recipe viewer converters and mod compatibility adapters.
     */
    public static class Details {
        public double durationTicks = 20.0;
        public double eut = 0.0;
        public CoreModelTypes.Voltage tier = CoreModelTypes.Voltage.ULV;
        public boolean isGenerator = false;
        public CoreModelTypes.Energy energyType = CoreModelTypes.Energy.NONE;
        public int backingRecipeTemp = 0;
        public int circuitNumber = -1;
        public List<Stack> extraInputs = new ArrayList<>();
        public List<Stack> extraOutputs = new ArrayList<>();
        public boolean overrideOutputs = false;
        public List<Stack> customOutputs = new ArrayList<>();

        public Details copy() {
            Details copy = new Details();
            copy.durationTicks = this.durationTicks;
            copy.eut = this.eut;
            copy.tier = this.tier;
            copy.isGenerator = this.isGenerator;
            copy.energyType = this.energyType;
            copy.backingRecipeTemp = this.backingRecipeTemp;
            copy.circuitNumber = this.circuitNumber;
            copy.extraInputs = new ArrayList<>(this.extraInputs);
            copy.extraOutputs = new ArrayList<>(this.extraOutputs);
            copy.overrideOutputs = this.overrideOutputs;
            copy.customOutputs = new ArrayList<>(this.customOutputs);
            return copy;
        }
    }

    /**
     * Lightweight immutable fingerprint of the currently loaded recipe dataset.
     * Used to detect whether recipe indexing can be completely skipped between world/server transitions.
     */
    public record Fingerprint(String viewerId, int recipeCount, long contentHash) {

        public static final Fingerprint EMPTY = new Fingerprint("", 0, 0L);

        public boolean isEmpty() {
            return recipeCount <= 0 || viewerId == null || viewerId.isEmpty();
        }

        public boolean matches(Fingerprint other) {
            if (other == null || this.isEmpty() || other.isEmpty()) {
                return false;
            }
            return this.recipeCount == other.recipeCount
                    && this.contentHash == other.contentHash
                    && Objects.equals(this.viewerId, other.viewerId);
        }
    }

    /**
     * Immutable recipe specification definition.
     * Holds the source-of-truth recipe inputs, outputs, duration, and EU/t.
     * Never mutated in-place by hardware addons, overclocking, or dynamic port projections.
     */
    public record Spec(
            String recipeId,
            ResourceLocation categoryId,
            double baseDurationTicks,
            double baseEUt,
            List<Stack> baseInputs,
            List<Stack> baseOutputs
    ) {
        public Spec {
            baseInputs = baseInputs != null ? List.copyOf(copyStacks(baseInputs)) : List.of();
            baseOutputs = baseOutputs != null ? List.copyOf(copyStacks(baseOutputs)) : List.of();
        }

        private static List<Stack> copyStacks(List<Stack> stacks) {
            List<Stack> copy = new ArrayList<>(stacks.size());
            for (Stack s : stacks) {
                if (s != null) {
                    copy.add(s.copy());
                }
            }
            return copy;
        }

        public static Spec of(String recipeId, ResourceLocation categoryId, double durationTicks, double eut, List<Stack> inputs, List<Stack> outputs) {
            return new Spec(recipeId, categoryId, durationTicks, eut, inputs, outputs);
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            if (recipeId != null && !recipeId.isEmpty()) {
                tag.putString("recipeId", recipeId);
            }
            if (categoryId != null) {
                tag.putString("categoryId", categoryId.toString());
            }
            tag.putDouble("duration", baseDurationTicks);
            tag.putDouble("eut", baseEUt);

            ListTag inList = new ListTag();
            for (Stack in : baseInputs) {
                inList.add(in.serializeNBT());
            }
            tag.put("baseInputs", inList);

            ListTag outList = new ListTag();
            for (Stack out : baseOutputs) {
                outList.add(out.serializeNBT());
            }
            tag.put("baseOutputs", outList);

            return tag;
        }

        public static Spec deserializeNBT(CompoundTag tag) {
            if (tag == null || tag.isEmpty()) return null;
            String rId = tag.contains("recipeId") ? tag.getString("recipeId") : null;
            ResourceLocation catId = tag.contains("categoryId") ? ResourceLocation.tryParse(tag.getString("categoryId")) : null;
            double dur = tag.getDouble("duration");
            double eut = tag.getDouble("eut");

            List<Stack> ins = new ArrayList<>();
            if (tag.contains("baseInputs", Tag.TAG_LIST)) {
                ListTag list = tag.getList("baseInputs", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    ins.add(Stack.deserializeNBT(list.getCompound(i)));
                }
            }

            List<Stack> outs = new ArrayList<>();
            if (tag.contains("baseOutputs", Tag.TAG_LIST)) {
                ListTag list = tag.getList("baseOutputs", Tag.TAG_COMPOUND);
                for (int i = 0; i < list.size(); i++) {
                    outs.add(Stack.deserializeNBT(list.getCompound(i)));
                }
            }

            return new Spec(rId, catId, dur, eut, ins, outs);
        }
    }

    /**
     * Dedicated builder for constructing bonded compound node clusters representing
     * multi-layered / progressive assembly recipes.
     */
    public static final class CompoundBuilder {

        public record LayerSpec(
                String layerName,
                ResourceLocation machineIcon,
                double durationTicks,
                double eut,
                List<Stack> inputs,
                List<Stack> outputs
        ) {
            public LayerSpec(String layerName, double durationTicks, double eut, List<Stack> inputs, List<Stack> outputs) {
                this(layerName, null, durationTicks, eut, inputs, outputs);
            }

            public LayerSpec(String layerName, List<Stack> inputs, List<Stack> outputs) {
                this(layerName, null, 0.0, 0.0, inputs, outputs);
            }
        }

        public record CompoundCluster(
                List<CoreModelNode> nodes,
                CoreModelBox frame,
                List<CoreModelGraph.ConnectionEdge> internalEdges
        ) {}

        private CompoundBuilder() {}

        public static CompoundCluster build(
                String baseMachineName,
                ResourceLocation machineIcon,
                double baseDurationTicks,
                double baseEUt,
                CoreModelTypes.Voltage recipeTier,
                List<LayerSpec> layers,
                double startX,
                double startY
        ) {
            if (layers == null || layers.isEmpty()) {
                return new CompoundCluster(Collections.emptyList(), null, Collections.emptyList());
            }

            String groupId = UUID.randomUUID().toString();
            int totalLayers = layers.size();
            List<CoreModelNode> createdNodes = new ArrayList<>();
            List<CoreModelGraph.ConnectionEdge> edges = new ArrayList<>();

            double spacingX = 285.0; // 245 cardWidth + 40 gap
            String masterId = null;

            for (int i = 0; i < totalLayers; i++) {
                LayerSpec spec = layers.get(i);
                String roman = formatRoman(i + 1);
                String nodeName = baseMachineName + " (Layer " + roman + ")";

                double nodeDuration = spec.durationTicks() > 0.0 ? spec.durationTicks() : baseDurationTicks;
                double nodeEUt = spec.eut() > 0.0 ? spec.eut() : baseEUt;

                ResourceLocation nodeIcon = spec.machineIcon() != null ? spec.machineIcon() : machineIcon;
                CoreModelNode node = CoreModelNode.create(nodeIcon, nodeName, nodeDuration, nodeEUt, recipeTier);
                if (i == 0) {
                    masterId = node.getId();
                }
                node.setCompoundMetadata(groupId, i, totalLayers, masterId != null ? masterId : node.getId());
                node.setPos(startX + (i * spacingX), startY);

                if (spec.inputs != null) {
                    for (Stack in : spec.inputs) {
                        node.addInput(in.copy());
                    }
                }
                if (spec.outputs != null) {
                    for (Stack out : spec.outputs) {
                        node.addOutput(out.copy());
                    }
                }

                createdNodes.add(node);
            }

            String frameTitle = "▦ " + baseMachineName + " (" + totalLayers + "-Layer)";
            CoreModelBox frame = CoreModelBox.createFromNodes(frameTitle, createdNodes, CoreModelBox.COLOR_PURPLE);
            frame.setCompoundFrame(true);
            frame.setCompoundGroupId(groupId);

            return new CompoundCluster(createdNodes, frame, edges);
        }

        public static String formatRoman(int num) {
            return switch (num) {
                case 1 -> "I";
                case 2 -> "II";
                case 3 -> "III";
                case 4 -> "IV";
                case 5 -> "V";
                case 6 -> "VI";
                case 7 -> "VII";
                case 8 -> "VIII";
                case 9 -> "IX";
                case 10 -> "X";
                case 11 -> "XI";
                case 12 -> "XII";
                case 13 -> "XIII";
                case 14 -> "XIV";
                case 15 -> "XV";
                case 16 -> "XVI";
                default -> String.valueOf(num);
            };
        }
    }
}
