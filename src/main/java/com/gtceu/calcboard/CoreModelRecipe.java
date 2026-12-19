package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;

public final class CoreModelRecipe {
    private CoreModelRecipe() {}

    /** An indexed recipe for search and filtering. */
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
        public Searchable(Object recipe, ResourceLocation recipeId, String displayName, String modId, String categoryId,
                          String categoryName, String inputIndex, String outputIndex, ResourceLocation[] inputIds,
                          ResourceLocation[] outputIds, String[] inputNames, String[] outputNames, boolean isSupported) {
            this(recipe, recipeId, displayName, modId, categoryId, categoryName, inputIndex, outputIndex, inputIds, outputIds, inputNames, outputNames, isSupported, "");
        }

        private static <T> boolean any(T[] values, Object key, Predicate<T> test) {
            return key != null && values != null && Arrays.stream(values).anyMatch(test);
        }

        public boolean hasExactInput(ResourceLocation id) { return any(inputIds, id, r -> id.equals(r)); }
        public boolean hasExactOutput(ResourceLocation id) { return any(outputIds, id, r -> id.equals(r)); }
        public boolean hasInputPath(String path) { return any(inputIds, path, r -> path.equalsIgnoreCase(r.getPath())); }
        public boolean hasOutputPath(String path) { return any(outputIds, path, r -> path.equalsIgnoreCase(r.getPath())); }
        public boolean hasExactInputName(String name) { return any(inputNames, name, s -> name.equalsIgnoreCase(s)); }
        public boolean hasExactOutputName(String name) { return any(outputNames, name, s -> name.equalsIgnoreCase(s)); }

        public String inputSearchIndex() { return Objects.requireNonNullElse(inputIndex, ""); }
        public String outputSearchIndex() { return Objects.requireNonNullElse(outputIndex, ""); }
        public String workstationSearchIndex() { return Objects.requireNonNullElse(workstationIndex, ""); }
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
        private double tierChanceBoost = 0.0;
        private final List<ResourceLocation> alternatives = new ArrayList<>();
        private int selectedAltIndex = 0;

        public Stack(Type type, ResourceLocation id, String displayName, double amount, double chance) {
            this.type = type;
            this.id = id;
            this.displayName = displayName;
            this.amount = amount;
            setChance(chance);
            if (id != null) alternatives.add(id);
        }

        public static Stack item(ResourceLocation id, String displayName, double amount, double chance) {
            return new Stack(Type.ITEM, id, displayName, amount, chance);
        }

        public static Stack item(ResourceLocation id, String displayName, double amount) {
            return item(id, displayName, amount, 1.0);
        }

        public static Stack fluid(ResourceLocation id, String displayName, double amountMilliBuckets, double chance) {
            return new Stack(Type.FLUID, id, displayName, amountMilliBuckets, chance);
        }

        public static Stack fluid(ResourceLocation id, String displayName, double amountMilliBuckets) {
            return fluid(id, displayName, amountMilliBuckets, 1.0);
        }

        public static Stack stressUnit(double amount) {
            return item(ResourceLocation.tryParse("create:stress_units"), "Stress Units", amount);
        }

        public boolean isStressUnit() {
            return id != null && id.getPath().equals("stress_units");
        }

        public Type getType() { return type; }
        public ResourceLocation getId() { return id; }
        public List<ResourceLocation> getAlternatives() { return alternatives; }

        public void setAlternatives(List<ResourceLocation> alts) {
            alternatives.clear();
            if (alts != null) {
                for (ResourceLocation r : alts) {
                    if (r != null && !alternatives.contains(r)) alternatives.add(r);
                }
            }
            keepIdFirst();
        }

        public void addAlternative(ResourceLocation alt) {
            if (alt != null && !alternatives.contains(alt)) alternatives.add(alt);
            keepIdFirst();
        }

        private void keepIdFirst() {
            if (id != null && !alternatives.contains(id)) alternatives.add(0, id);
        }

        public Stack copy() {
            return copyWith(amount);
        }

        public Stack withAmount(double newAmount) {
            return copyWith(Math.max(0.0, newAmount));
        }

        private Stack copyWith(double newAmount) {
            Stack c = new Stack(type, id, displayName, newAmount, chance);
            c.setAlternatives(alternatives);
            c.selectedAltIndex = selectedAltIndex;
            c.tierChanceBoost = tierChanceBoost;
            return c;
        }

        public boolean hasAlternatives() {
            return alternatives.size() > 1;
        }

        public boolean selectAlternative(ResourceLocation targetId) {
            int idx = targetId == null ? -1 : alternatives.indexOf(targetId);
            if (idx < 0) return false;
            id = targetId;
            selectedAltIndex = idx;
            return true;
        }

        public void cycleAlternative(int delta) {
            if (alternatives.isEmpty()) return;
            selectedAltIndex = Math.floorMod(selectedAltIndex + delta, alternatives.size());
            id = alternatives.get(selectedAltIndex);
        }

        public boolean matches(Stack other) {
            return other != null && type == other.type && Objects.equals(id, other.id);
        }

        public boolean matchesOrAlternative(Stack other) {
            return matches(other) || other != null && other.type == type && other.id != null && alternatives.contains(other.id);
        }

        public String getDisplayName() {
            String resolved = id == null ? null : resolveRegistryDisplayName();
            if (resolved != null) return resolved;
            return displayName != null ? displayName : "";
        }

        /** The name from the item or fluid registry, or null when there is no usable one. */
        private String resolveRegistryDisplayName() {
            try {
                String name;
                if (type == Type.FLUID) {
                    var fluid = ForgeRegistries.FLUIDS.getValue(id);
                    if (fluid == null || fluid == Fluids.EMPTY) return null;
                    name = fluid.getFluidType().getDescription().getString();
                    if ("empty".equalsIgnoreCase(name)) return null;
                } else {
                    var item = ForgeRegistries.ITEMS.getValue(id);
                    if (item == null || item == Items.AIR) return null;
                    name = item.getDescription().getString();
                }
                return name == null || name.isEmpty() || name.equalsIgnoreCase("air") ? null : name;
            } catch (Throwable ignored) {
                return null;
            }
        }

        public double getAmount() { return amount; }
        public double getChance() { return chance; }
        public double getTierChanceBoost() { return tierChanceBoost; }
        public void setTierChanceBoost(double tierChanceBoost) { this.tierChanceBoost = tierChanceBoost; }

        public void setChance(double chance) {
            this.chance = Math.max(0.0, Math.min(1.0, chance));
        }

        public double getEffectiveChance(int tierDelta) {
            if (chance >= 1.0 && tierChanceBoost >= 0.0) return 1.0;
            if (tierChanceBoost == 0.0 || tierDelta <= 0) return chance;
            return Math.min(1.0, Math.max(0.0, chance + tierDelta * tierChanceBoost));
        }

        public boolean isFluid() { return type == Type.FLUID; }
        public boolean isItem() { return type == Type.ITEM; }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            tag.putString("type", type.name());
            if (id != null) tag.putString("id", id.toString());
            if (displayName != null && !displayName.isEmpty()) tag.putString("name", displayName);
            tag.putDouble("amount", amount);
            if (Math.abs(chance - 1.0) > 0.0001) tag.putDouble("chance", chance);
            if (Math.abs(tierChanceBoost) > 0.00001) tag.putDouble("tierChanceBoost", tierChanceBoost);
            if (!alternatives.isEmpty()) {
                ListTag altList = new ListTag();
                for (ResourceLocation alt : alternatives) altList.add(StringTag.valueOf(alt.toString()));
                tag.put("alternatives", altList);
            }
            return tag;
        }

        public static Stack deserializeNBT(CompoundTag tag) {
            Type type = Type.valueOf(tag.getString("type"));
            ResourceLocation id = tag.getString("id").isEmpty() ? null : ResourceLocation.tryParse(tag.getString("id"));
            String name = tag.contains("name") ? tag.getString("name") : (id != null ? id.getPath() : "");
            double chance = tag.contains("chance") ? tag.getDouble("chance") : 1.0;
            Stack stack = new Stack(type, id, name, tag.getDouble("amount"), chance);
            stack.tierChanceBoost = tag.getDouble("tierChanceBoost");
            if (tag.contains("alternatives", Tag.TAG_LIST)) {
                ListTag altList = tag.getList("alternatives", Tag.TAG_STRING);
                List<ResourceLocation> alts = new ArrayList<>();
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
            return o instanceof Stack that && type == that.type && Objects.equals(id, that.id);
        }

        @Override
        public int hashCode() {
            return Objects.hash(type, id);
        }
    }

    /** Recipe details pulled from a recipe viewer or a mod, before they become a node. */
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
            copy.durationTicks = durationTicks;
            copy.eut = eut;
            copy.tier = tier;
            copy.isGenerator = isGenerator;
            copy.energyType = energyType;
            copy.backingRecipeTemp = backingRecipeTemp;
            copy.circuitNumber = circuitNumber;
            copy.extraInputs = new ArrayList<>(extraInputs);
            copy.extraOutputs = new ArrayList<>(extraOutputs);
            copy.overrideOutputs = overrideOutputs;
            copy.customOutputs = new ArrayList<>(customOutputs);
            return copy;
        }
    }

    /** Fingerprint of the loaded recipe set, so indexing can be skipped when nothing changed. */
    public record Fingerprint(String viewerId, int recipeCount, long contentHash) {
        public static final Fingerprint EMPTY = new Fingerprint("", 0, 0L);

        public boolean isEmpty() {
            return recipeCount <= 0 || viewerId == null || viewerId.isEmpty();
        }

        public boolean matches(Fingerprint other) {
            return other != null && !isEmpty() && !other.isEmpty() && equals(other);
        }
    }

    /** The recipe as loaded: inputs, outputs, duration and EU/t, never changed by overclocking or addons. */
    public record Spec(
            String recipeId,
            ResourceLocation categoryId,
            double baseDurationTicks,
            double baseEUt,
            List<Stack> baseInputs,
            List<Stack> baseOutputs
    ) {
        public Spec {
            baseInputs = copyStacks(baseInputs);
            baseOutputs = copyStacks(baseOutputs);
        }

        private static List<Stack> copyStacks(List<Stack> stacks) {
            return stacks == null ? List.of() : stacks.stream().filter(Objects::nonNull).map(Stack::copy).toList();
        }

        public static Spec of(String recipeId, ResourceLocation categoryId, double durationTicks, double eut, List<Stack> inputs, List<Stack> outputs) {
            return new Spec(recipeId, categoryId, durationTicks, eut, inputs, outputs);
        }

        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            if (recipeId != null && !recipeId.isEmpty()) tag.putString("recipeId", recipeId);
            if (categoryId != null) tag.putString("categoryId", categoryId.toString());
            tag.putDouble("duration", baseDurationTicks);
            tag.putDouble("eut", baseEUt);
            tag.put("baseInputs", writeStacks(baseInputs));
            tag.put("baseOutputs", writeStacks(baseOutputs));
            return tag;
        }

        private static ListTag writeStacks(List<Stack> stacks) {
            ListTag list = new ListTag();
            for (Stack s : stacks) list.add(s.serializeNBT());
            return list;
        }

        private static List<Stack> readStacks(CompoundTag tag, String key) {
            ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
            List<Stack> out = new ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) out.add(Stack.deserializeNBT(list.getCompound(i)));
            return out;
        }

        public static Spec deserializeNBT(CompoundTag tag) {
            if (tag == null || tag.isEmpty()) return null;
            return new Spec(
                    tag.contains("recipeId") ? tag.getString("recipeId") : null,
                    tag.contains("categoryId") ? ResourceLocation.tryParse(tag.getString("categoryId")) : null,
                    tag.getDouble("duration"),
                    tag.getDouble("eut"),
                    readStacks(tag, "baseInputs"),
                    readStacks(tag, "baseOutputs"));
        }
    }

    /** Builds the linked cards and Box for a multi-step (layered) recipe. */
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
        }

        public record CompoundCluster(
                List<CoreModelNode> nodes,
                CoreModelBox frame,
                List<CoreModelGraph.ConnectionEdge> internalEdges
        ) {}

        private CompoundBuilder() {}

        private static final double LAYER_SPACING_X = 285.0;
        private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII", "XIII", "XIV", "XV", "XVI"};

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
            if (layers == null || layers.isEmpty()) return new CompoundCluster(List.of(), null, List.of());

            String groupId = UUID.randomUUID().toString();
            int totalLayers = layers.size();
            List<CoreModelNode> createdNodes = new ArrayList<>();
            String masterId = null;

            for (int i = 0; i < totalLayers; i++) {
                LayerSpec spec = layers.get(i);
                CoreModelNode node = CoreModelNode.create(
                        spec.machineIcon != null ? spec.machineIcon : machineIcon,
                        baseMachineName + " (Layer " + formatRoman(i + 1) + ")",
                        spec.durationTicks > 0.0 ? spec.durationTicks : baseDurationTicks,
                        spec.eut > 0.0 ? spec.eut : baseEUt,
                        recipeTier);
                if (i == 0) masterId = node.getId();
                node.setCompoundMetadata(groupId, i, totalLayers, masterId);
                node.setPos(startX + i * LAYER_SPACING_X, startY);
                if (spec.inputs != null) spec.inputs.forEach(in -> node.addInput(in.copy()));
                if (spec.outputs != null) spec.outputs.forEach(out -> node.addOutput(out.copy()));
                createdNodes.add(node);
            }

            CoreModelBox frame = CoreModelBox.createFromNodes("▦ " + baseMachineName + " (" + totalLayers + "-Layer)", createdNodes, CoreModelBox.COLOR_PURPLE);
            frame.setCompoundFrame(true);
            frame.setCompoundGroupId(groupId);
            return new CompoundCluster(createdNodes, frame, new ArrayList<>());
        }

        public static String formatRoman(int num) {
            return num >= 1 && num <= ROMAN.length ? ROMAN[num - 1] : String.valueOf(num);
        }
    }
}
