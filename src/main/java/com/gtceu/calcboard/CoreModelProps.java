package com.gtceu.calcboard;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Registry of node property keys. Mod-specific keys live in their compat files and are added with {@link #register(Key)};
 * loading a node reads every registered key, so a key's id is its save name.
 */
public final class CoreModelProps {

    private static final Map<String, Key<?>> REGISTRY = new HashMap<>();

    public static final Key<Double> TARGET_BATCH_AMOUNT = register(Key.ofDouble("target_batch_amount", 0.0));
    public static final Key<Double> TARGET_BATCH_TIME_SEC = register(Key.ofDouble("target_batch_time_sec", 0.0));
    public static final Key<Boolean> IS_OUTPUT_PORT = register(Key.ofBoolean("is_output_port", false));
    /** Marks a recipe the calculator can only show, not compute. */
    public static final Key<Boolean> IS_GENERIC_UNSUPPORTED = register(Key.ofBoolean("is_generic_unsupported", false));
    public static final Key<Integer> CIRCUIT_NUMBER = register(Key.ofInt("circuit_number", -1));
    public static final Key<CoreModelTypes.SteamMode> STEAM_MODE = register(
            Key.ofEnum("steam_mode", CoreModelTypes.SteamMode.class, CoreModelTypes.SteamMode.NONE));

    // Compound (layered) recipes
    public static final Key<String> COMPOUND_GROUP_ID = register(Key.ofString("compound_group_id", ""));
    public static final Key<Integer> COMPOUND_LAYER_INDEX = register(Key.ofInt("compound_layer_index", 0));
    public static final Key<Integer> COMPOUND_TOTAL_LAYERS = register(Key.ofInt("compound_total_layers", 1));
    public static final Key<String> COMPOUND_MASTER_NODE_ID = register(Key.ofString("compound_master_node_id", ""));

    // Junction split and buffer
    public static final Key<Boolean> JUNCTION_IS_BUFFER = register(Key.ofBoolean("junction_is_buffer", false));
    public static final Key<Double> JUNCTION_BUFFER_SIZE = register(Key.ofDouble("junction_buffer_size", 0.0));
    public static final Key<CoreModelTypes.SplitMode> JUNCTION_SPLIT_MODE = register(
            Key.ofEnum("junction_split_mode", CoreModelTypes.SplitMode.class, CoreModelTypes.SplitMode.PROPORTIONAL));

    // Balance warnings about loops that don't settle
    public static final Key<Boolean> DIVERGENCE_WARNING = register(Key.ofBoolean("divergence_warning", false));
    public static final Key<String> DIVERGENCE_REASON = register(Key.ofString("divergence_reason", ""));
    public static final Key<String> DIVERGENCE_DETAIL = register(Key.ofString("divergence_detail", ""));

    // Manual recipe overrides
    public static final Key<Boolean> IS_MANUAL_OVERRIDE = register(Key.ofBoolean("is_manual_override", false));
    public static final Key<CompoundTag> ORIGINAL_RECIPE_SPEC = register(Key.ofCompoundTag("original_recipe_spec"));

    private CoreModelProps() {}

    public static <T> Key<T> register(Key<T> key) {
        REGISTRY.put(key.getId(), key);
        return key;
    }

    public static Key<?> getById(String id) {
        return REGISTRY.get(id);
    }

    /** A typed property: its id (also the NBT key), default value, and how it is written and read. */
    public static final class Key<T> {

        private final String id;
        private final Class<T> type;
        private final T defaultValue;
        private final BiConsumer<CompoundTag, T> serializer;
        private final Function<CompoundTag, T> deserializer;
        private final Predicate<CompoundTag> presenceChecker;

        public Key(String id, Class<T> type, T defaultValue, BiConsumer<CompoundTag, T> serializer, Function<CompoundTag, T> deserializer) {
            this(id, type, defaultValue, serializer, deserializer, null);
        }

        public Key(String id, Class<T> type, T defaultValue, BiConsumer<CompoundTag, T> serializer,
                   Function<CompoundTag, T> deserializer, Predicate<CompoundTag> presenceChecker) {
            this.id = Objects.requireNonNull(id, "Property key ID must not be null");
            this.type = Objects.requireNonNull(type, "Property key type must not be null");
            this.defaultValue = defaultValue;
            this.serializer = serializer != null ? serializer : (tag, val) -> {};
            this.deserializer = deserializer != null ? deserializer : tag -> defaultValue;
            this.presenceChecker = presenceChecker != null ? presenceChecker : tag -> tag != null && tag.contains(id);
        }

        public String getId() {
            return id;
        }

        public T getDefaultValue() {
            return defaultValue;
        }

        public T readFromNBT(CompoundTag tag) {
            try {
                T val = deserializer.apply(tag);
                return val != null ? val : defaultValue;
            } catch (Throwable ignored) {
                return defaultValue;
            }
        }

        public static Key<Integer> ofInt(String id, int defaultValue) {
            return new Key<>(id, Integer.class, defaultValue, (tag, val) -> tag.putInt(id, val),
                    tag -> tag.contains(id, Tag.TAG_ANY_NUMERIC) ? tag.getInt(id) : defaultValue);
        }

        public static Key<Long> ofLong(String id, long defaultValue) {
            return new Key<>(id, Long.class, defaultValue, (tag, val) -> tag.putLong(id, val),
                    tag -> tag.get(id) instanceof NumericTag num ? num.getAsLong() : defaultValue);
        }

        public static Key<Double> ofDouble(String id, double defaultValue) {
            return new Key<>(id, Double.class, defaultValue, (tag, val) -> tag.putDouble(id, val),
                    tag -> tag.contains(id, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(id) : defaultValue);
        }

        public static Key<Boolean> ofBoolean(String id, boolean defaultValue) {
            return new Key<>(id, Boolean.class, defaultValue, (tag, val) -> tag.putBoolean(id, val),
                    tag -> tag.contains(id, Tag.TAG_ANY_NUMERIC) ? tag.getBoolean(id) : defaultValue);
        }

        public static Key<String> ofString(String id, String defaultValue) {
            return new Key<>(id, String.class, defaultValue, (tag, val) -> tag.putString(id, val),
                    tag -> tag.contains(id, Tag.TAG_STRING) ? tag.getString(id) : defaultValue);
        }

        /** An unknown saved name reads as the default (the read's catch-all). */
        public static <E extends Enum<E>> Key<E> ofEnum(String id, Class<E> enumClass, E defaultValue) {
            return new Key<>(id, enumClass, defaultValue, (tag, val) -> tag.putString(id, val.name()),
                    tag -> tag.contains(id, Tag.TAG_STRING) ? Enum.valueOf(enumClass, tag.getString(id)) : defaultValue);
        }

        public static Key<CompoundTag> ofCompoundTag(String id) {
            return new Key<>(id, CompoundTag.class, new CompoundTag(),
                    (tag, val) -> { if (!val.isEmpty()) tag.put(id, val.copy()); },
                    tag -> tag.contains(id, Tag.TAG_COMPOUND) ? tag.getCompound(id).copy() : new CompoundTag());
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Key<?> that && id.equals(that.id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }

        @Override
        public String toString() {
            return "Key[" + id + " : " + type.getSimpleName() + "]";
        }
    }

    /** A node's extra settings (temperatures, RPM, cleanroom...). Only values that differ from the default are kept. */
    public static class Store {

        private final Map<Key<?>, Object> values = new LinkedHashMap<>();
        private Runnable changeListener;

        public void setChangeListener(Runnable changeListener) {
            this.changeListener = changeListener;
        }

        private void notifyChanged() {
            if (changeListener != null) changeListener.run();
        }

        @SuppressWarnings("unchecked")
        public <T> T get(Key<T> key) {
            return (T) values.getOrDefault(key, key.getDefaultValue());
        }

        /** Setting null or the default removes the entry. */
        public <T> void set(Key<T> key, T value) {
            if (value == null || Objects.equals(value, key.getDefaultValue())) values.remove(key);
            else values.put(key, value);
            notifyChanged();
        }

        public <T> boolean has(Key<T> key) {
            return values.containsKey(key);
        }

        public boolean hasById(String keyId) {
            Key<?> key = CoreModelProps.getById(keyId);
            return key != null && has(key);
        }

        @SuppressWarnings("unchecked")
        public <T> T getById(String keyId, T defaultValue) {
            Key<?> key = CoreModelProps.getById(keyId);
            return key != null && values.containsKey(key) ? (T) values.get(key) : defaultValue;
        }

        @SuppressWarnings("unchecked")
        public <T> void setById(String keyId, T value) {
            Key<T> key = (Key<T>) CoreModelProps.getById(keyId);
            if (key != null) set(key, value);
        }

        public <T> void remove(Key<T> key) {
            values.remove(key);
            notifyChanged();
        }

        public void copyFrom(Store other) {
            values.clear();
            values.putAll(other.values);
            notifyChanged();
        }

        @SuppressWarnings("unchecked")
        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            values.forEach((key, val) -> ((Key<Object>) key).serializer.accept(tag, val));
            return tag;
        }

        public void deserializeNBT(CompoundTag tag) {
            values.clear();
            if (tag == null || tag.isEmpty()) return;
            for (Key<?> key : REGISTRY.values()) {
                if (key.presenceChecker.test(tag)) readAndPutKey(tag, key);
            }
        }

        private <T> void readAndPutKey(CompoundTag tag, Key<T> key) {
            T val = key.readFromNBT(tag);
            if (!Objects.equals(val, key.getDefaultValue())) values.put(key, val);
        }

        public Store copy() {
            Store copy = new Store();
            copy.values.putAll(values);
            return copy;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Store that && getClass() == that.getClass() && values.equals(that.values);
        }

        @Override
        public int hashCode() {
            return values.hashCode();
        }

        @Override
        public String toString() {
            return "Store" + values;
        }
    }

    /** Reads mod-specific recipe data (EBF temperature, fusion start EU, RPM...) into a node's {@link Store}. */
    public interface Extractor {
        String getModId();

        boolean matches(Object backingRecipe, ResourceLocation categoryId);

        void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, Store store);
    }

    public static final class Extractors {

        private static final List<Extractor> EXTRACTORS = new ArrayList<>();

        private Extractors() {}

        public static synchronized void register(Extractor extractor) {
            if (!EXTRACTORS.contains(extractor)) EXTRACTORS.add(extractor);
        }

        public static void extractAll(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, Store store) {
            for (Extractor extractor : EXTRACTORS) {
                try {
                    if (extractor.matches(backingRecipe, categoryId)) extractor.extract(backingRecipe, recipeDataTag, categoryId, store);
                } catch (Throwable ignored) {}
            }
        }
    }

    /** A label on a machine card; {@code isWarning} marks a failed requirement, {@code onClick} is optional. */
    public record Badge(String text, int textColor, int bgColor, int outlineColor, List<Component> tooltipLines,
                        boolean isWarning, Runnable onClick) {
        public Badge(String text, int textColor, int bgColor, int outlineColor, List<Component> tooltipLines, boolean isWarning) {
            this(text, textColor, bgColor, outlineColor, tooltipLines, isWarning, null);
        }

        public Badge(String text, int textColor, int bgColor, int outlineColor, List<Component> tooltipLines) {
            this(text, textColor, bgColor, outlineColor, tooltipLines, false, null);
        }
    }

    public static final class Badges {

        private static final String KEY = "gui.gtcalcboard.node_badge.";
        private static final List<BadgeProvider> PROVIDERS = new ArrayList<>();
        private static Consumer<CoreModelNode> loopScaledListener = null;

        static {
            register((node, store) -> !store.get(IS_GENERIC_UNSUPPORTED) ? List.of()
                    : List.of(new Badge(tr("generic_unsupported"), 0xFFFB923C, 0xEE3D2C1C, 0xFFFB923C, List.of(
                            line("§6⚙ ", "generic_unsupported_title"),
                            line("§7", "generic_unsupported_desc"),
                            line("§e★ ", "generic_unsupported_hint")))));

            register((node, store) -> !store.get(IS_MANUAL_OVERRIDE) ? List.of()
                    : List.of(new Badge(tr("manual_override"), 0xFF38BDF8, 0xEE082F49, 0xFF38BDF8, List.of(
                            line("§b✎ ", "manual_override_title"),
                            line("§7", "manual_override_desc"),
                            line("§e💡 ", "manual_override_hint")))));

            register((node, store) -> {
                if (!node.isCompoundNode()) return List.of();
                int totalLayers = node.getCompoundTotalLayers();
                String roman = CoreModelRecipe.CompoundBuilder.formatRoman(node.getCompoundLayerIndex() + 1);
                return List.of(new Badge("▦ " + roman + "/" + CoreModelRecipe.CompoundBuilder.formatRoman(totalLayers), 0xFFE879F9, 0xEE3B1D45, 0xFFC084FC, List.of(
                        line("§d▦ ", "compound_layer_title", roman, totalLayers),
                        line("§7", "compound_layer_desc"),
                        line("§b↔ ", "compound_layer_hint"))));
            });

            register((node, store) -> {
                if (!store.get(DIVERGENCE_WARNING)) return List.of();
                return switch (store.get(DIVERGENCE_REASON)) {
                    case "positive_feedback" -> List.of(divergenceBadge(node, store, "positive_feedback", "§b", 0xFF06B6D4, 0xEE083344, 0xFF0891B2));
                    case "catalyst_decay" -> List.of(divergenceBadge(node, store, "catalyst_decay", "§6", 0xFFFBBF24, 0xEE451A03, 0xFFD97706));
                    case "anchor_conflict" -> List.of(anchorConflictBadge(node, store));
                    case "micro_yield_clamp" -> List.of(divergenceBadge(node, store, "micro_yield", "§6", 0xFFF59E0B, 0xEE451A03, 0xFFD97706));
                    case "damped_loop" -> List.of();
                    default -> List.of(divergenceBadge(node, store, "divergence_warning", "§6", 0xFFF59E0B, 0xEE451A03, 0xFFD97706));
                };
            });

            register((GraphBadgeProvider) (node, store, graph) -> {
                if (graph == null) return List.of();
                if (hasUnfedDampedLoop(graph, node)) return List.of(dampedLoopBadge());
                if (hasSteadyStateRecirculatingLoop(graph, node)) return List.of(steadyStateLoopBadge(node, graph));
                return List.of();
            });
        }

        private Badges() {}

        private static String tr(String key, Object... args) {
            return Component.translatable(KEY + key, args).getString();
        }

        private static Component line(String prefix, String key, Object... args) {
            return Component.literal(prefix + tr(key, args));
        }

        private static boolean hasUnfedDampedLoop(CoreModelGraph graph, CoreModelNode node) {
            if (node.isReroute()) return false;
            return IntStream.range(0, node.getInputs().size()).anyMatch(i -> {
                CoreSolver.PortFlowStats stats = graph.getInputPortStats(node, i);
                return stats != null && stats.isUnfedDampedLoop();
            });
        }

        private static boolean hasSteadyStateRecirculatingLoop(CoreModelGraph graph, CoreModelNode node) {
            if (node.isReroute()) return false;
            var meta = CoreSolverLinear.Matrix.findDampedLoopMetaForNode(graph, node);
            if (meta == null) return false;
            double targetEff = meta.computeSteadyStateEfficiency(graph, null, null);
            return targetEff > 0.0001 && targetEff < 0.9999;
        }

        /** The Balance loop warnings; clicking one makes the machine the anchor, unless it already is. */
        private static Badge divergenceBadge(CoreModelNode node, Store store, String name, String color, int text, int bg, int outline) {
            boolean anchored = node.isBaseNode();
            return new Badge(tr(name), text, bg, outline, List.of(
                    Component.literal(color + "§l[⚠ " + tr(name + "_title") + "]"),
                    line("§7", name + "_desc"),
                    line("§e💡 ", name + "_hint_1"),
                    anchored ? line("§e💡 ", "divergence_warning_hint_2_anchored") : line("§e💡 ", name + "_hint_2"),
                    anchored ? line("§e⚓ ", "divergence_warning_already_anchor") : Component.literal("§b§n[" + tr("divergence_warning_action") + "]")
            ), true, anchored ? () -> {} : () -> clearWarning(node, store, true));
        }

        private static Badge anchorConflictBadge(CoreModelNode node, Store store) {
            return new Badge(tr("anchor_conflict"), 0xFFEF4444, 0xEE450A0A, 0xFFDC2626, List.of(
                    Component.literal("§c§l[⚠ " + tr("anchor_conflict_title") + "]"),
                    line("§7", "anchor_conflict_desc"),
                    line("§e💡 ", "anchor_conflict_hint_1"),
                    line("§e💡 ", "anchor_conflict_hint_2"),
                    Component.literal("§b§n[" + tr("anchor_conflict_action") + "]")
            ), true, () -> clearWarning(node, store, false));
        }

        private static void clearWarning(CoreModelNode node, Store store, boolean anchor) {
            node.setBaseNode(anchor);
            store.set(DIVERGENCE_WARNING, false);
            store.set(DIVERGENCE_REASON, "");
        }

        private static Badge dampedLoopBadge() {
            return new Badge(tr("damped_loop"), 0xFFF59E0B, 0xEE451A03, 0xFFD97706, List.of(
                    Component.literal("§6§l[⚠ " + tr("damped_loop_title") + "]"),
                    line("§7", "damped_loop_desc"),
                    line("§e💡 ", "damped_loop_hint_1"),
                    line("§e💡 ", "damped_loop_hint_2"),
                    line("§7", "damped_loop_action")
            ), true, () -> {});
        }

        private static Badge steadyStateLoopBadge(CoreModelNode node, CoreModelGraph graph) {
            return new Badge(tr("steady_state_loop"), 0xFF38BDF8, 0xEE082F49, 0xFF0284C7, List.of(
                    Component.literal("§b§l[🔄 " + tr("steady_state_loop_title") + "]"),
                    line("§7", "steady_state_loop_desc"),
                    Component.literal("§b§n[" + tr("steady_state_loop_action") + "]")
            ), false, () -> {
                CoreSolverLinear.Matrix.scaleLoopToSteadyState(graph, node.getId());
                if (loopScaledListener != null) loopScaledListener.accept(node);
            });
        }

        public static void setLoopScaledListener(Consumer<CoreModelNode> listener) {
            loopScaledListener = listener;
        }

        public static synchronized void register(BadgeProvider provider) {
            if (!PROVIDERS.contains(provider)) PROVIDERS.add(provider);
        }

        public static List<Badge> getBadgesForNode(CoreModelNode node) {
            return getBadgesForNode(node, null);
        }

        /** All badges for the node; a null graph means the node's own page. A failing provider is skipped. */
        public static List<Badge> getBadgesForNode(CoreModelNode node, CoreModelGraph graph) {
            if (node == null) return List.of();
            CoreModelGraph effectiveGraph = graph != null ? graph : node.getParentGraph();
            List<Badge> list = new ArrayList<>();
            for (BadgeProvider provider : PROVIDERS) {
                try {
                    List<Badge> badges = provider.createBadges(node, node.getProperties(), effectiveGraph);
                    if (badges != null) list.addAll(badges);
                } catch (Throwable ignored) {}
            }
            return list;
        }
    }

    @FunctionalInterface
    public interface BadgeProvider {
        List<Badge> createBadges(CoreModelNode node, Store store);

        default List<Badge> createBadges(CoreModelNode node, Store store, CoreModelGraph graph) {
            return createBadges(node, store);
        }
    }

    /** A {@link BadgeProvider} that also looks at the page's wiring. */
    @FunctionalInterface
    public interface GraphBadgeProvider extends BadgeProvider {
        @Override
        default List<Badge> createBadges(CoreModelNode node, Store store) {
            return createBadges(node, store, node != null ? node.getParentGraph() : null);
        }

        @Override
        List<Badge> createBadges(CoreModelNode node, Store store, CoreModelGraph graph);
    }
}
