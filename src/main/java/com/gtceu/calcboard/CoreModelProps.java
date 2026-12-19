package com.gtceu.calcboard;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Standard registry and constant definitions for pure domain {@link Key}.
 * Mod-specific property keys are declared in their respective compat packages
 * and registered dynamically via {@link #register(Key)}.
 */
public final class CoreModelProps {

    private static final Map<String, Key<?>> REGISTRY = new HashMap<>();

    // Goal & ETA Properties (RFC-005)
    public static final Key<Double> TARGET_BATCH_AMOUNT = register(
            Key.ofDouble("target_batch_amount", 0.0)
    );
    public static final Key<Double> TARGET_BATCH_TIME_SEC = register(
            Key.ofDouble("target_batch_time_sec", 0.0)
    );
    public static final Key<Boolean> IS_OUTPUT_PORT = register(
            Key.ofBoolean("is_output_port", false)
    );

    // Generic / Unsupported Recipe Marker (RFC-001)
    public static final Key<Boolean> IS_GENERIC_UNSUPPORTED = register(
            Key.ofBoolean("is_generic_unsupported", false)
    );

    // Programmed Circuit Configuration
    public static final Key<Integer> CIRCUIT_NUMBER = register(
            Key.ofInt("circuit_number", -1)
    );

    // Steam Mode Property (RFC-037)
    public static final Key<com.gtceu.calcboard.CoreModelTypes.SteamMode> STEAM_MODE = register(
            Key.ofEnum("steam_mode", com.gtceu.calcboard.CoreModelTypes.SteamMode.class, com.gtceu.calcboard.CoreModelTypes.SteamMode.NONE)
    );

    // Compound / Layered Recipe Properties
    public static final Key<String> COMPOUND_GROUP_ID = register(
            Key.ofString("compound_group_id", "")
    );
    public static final Key<Integer> COMPOUND_LAYER_INDEX = register(
            Key.ofInt("compound_layer_index", 0)
    );
    public static final Key<Integer> COMPOUND_TOTAL_LAYERS = register(
            Key.ofInt("compound_total_layers", 1)
    );
    public static final Key<String> COMPOUND_MASTER_NODE_ID = register(
            Key.ofString("compound_master_node_id", "")
    );

    // Junction Priority Split & Accumulation Buffer Properties (RFC-020)
    public static final Key<Boolean> JUNCTION_IS_BUFFER = register(
            Key.ofBoolean("junction_is_buffer", false)
    );
    public static final Key<Double> JUNCTION_BUFFER_SIZE = register(
            Key.ofDouble("junction_buffer_size", 0.0)
    );
    public static final Key<com.gtceu.calcboard.CoreModelTypes.SplitMode> JUNCTION_SPLIT_MODE = register(
            Key.ofEnum("junction_split_mode", com.gtceu.calcboard.CoreModelTypes.SplitMode.class, com.gtceu.calcboard.CoreModelTypes.SplitMode.PROPORTIONAL)
    );

    // Auto-Ratio Recirculation Divergence Properties (RFC-032 / RFC-033)
    public static final Key<Boolean> DIVERGENCE_WARNING = register(
            Key.ofBoolean("divergence_warning", false)
    );
    public static final Key<String> DIVERGENCE_REASON = register(
            Key.ofString("divergence_reason", "")
    );
    public static final Key<String> DIVERGENCE_DETAIL = register(
            Key.ofString("divergence_detail", "")
    );

    // Manual Recipe Override Properties
    public static final Key<Boolean> IS_MANUAL_OVERRIDE = register(
            Key.ofBoolean("is_manual_override", false)
    );
    public static final Key<CompoundTag> ORIGINAL_RECIPE_SPEC = register(
            Key.ofCompoundTag("original_recipe_spec")
    );

    private CoreModelProps() {}

    public static <T> Key<T> register(Key<T> key) {
        REGISTRY.put(key.getId(), key);
        return key;
    }

    public static Key<?> getById(String id) {
        return REGISTRY.get(id);
    }

    public static Map<String, Key<?>> getAll() {
        return Collections.unmodifiableMap(REGISTRY);
    }

    /**
     * Type-safe, identifier-bound property key for {@link Store}.
     * Encapsulates property ID, class token, default value, and NBT serialization functions.
     *
     * @param <T> The value type of the property.
     */
    public static final class Key<T> {

        private final String id;
        private final Class<T> type;
        private final T defaultValue;
        private final BiConsumer<CompoundTag, T> serializer;
        private final Function<CompoundTag, T> deserializer;

        private final java.util.function.Predicate<CompoundTag> presenceChecker;

        public Key(String id, Class<T> type, T defaultValue,
                               BiConsumer<CompoundTag, T> serializer,
                               Function<CompoundTag, T> deserializer) {
            this(id, type, defaultValue, serializer, deserializer, tag -> tag != null && tag.contains(id));
        }

        public Key(String id, Class<T> type, T defaultValue,
                               BiConsumer<CompoundTag, T> serializer,
                               Function<CompoundTag, T> deserializer,
                               java.util.function.Predicate<CompoundTag> presenceChecker) {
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

        public Class<T> getType() {
            return type;
        }

        public T getDefaultValue() {
            return defaultValue;
        }

        public void writeToNBT(CompoundTag tag, T value) {
            if (tag == null || value == null) return;
            serializer.accept(tag, value);
        }

        public T readFromNBT(CompoundTag tag) {
            if (tag == null) return defaultValue;
            try {
                T val = deserializer.apply(tag);
                return val != null ? val : defaultValue;
            } catch (Throwable ignored) {
                return defaultValue;
            }
        }

        public boolean isPresentInNBT(CompoundTag tag) {
            return presenceChecker.test(tag);
        }

        // Factory methods for standard types
        public static Key<Integer> ofInt(String id, int defaultValue) {
            return new Key<>(
                    id,
                    Integer.class,
                    defaultValue,
                    (tag, val) -> tag.putInt(id, val),
                    tag -> tag.contains(id, Tag.TAG_ANY_NUMERIC) ? tag.getInt(id) : defaultValue
            );
        }

        public static Key<Long> ofLong(String id, long defaultValue) {
            return new Key<>(
                    id,
                    Long.class,
                    defaultValue,
                    (tag, val) -> tag.putLong(id, val),
                    tag -> {
                        if (!tag.contains(id, Tag.TAG_ANY_NUMERIC)) return defaultValue;
                        return tag.get(id) instanceof net.minecraft.nbt.NumericTag num ? num.getAsLong() : defaultValue;
                    }
            );
        }

        public static Key<Double> ofDouble(String id, double defaultValue) {
            return new Key<>(
                    id,
                    Double.class,
                    defaultValue,
                    (tag, val) -> tag.putDouble(id, val),
                    tag -> tag.contains(id, Tag.TAG_ANY_NUMERIC) ? tag.getDouble(id) : defaultValue
            );
        }

        public static Key<Boolean> ofBoolean(String id, boolean defaultValue) {
            return new Key<>(
                    id,
                    Boolean.class,
                    defaultValue,
                    (tag, val) -> tag.putBoolean(id, val),
                    tag -> tag.contains(id, Tag.TAG_ANY_NUMERIC) ? tag.getBoolean(id) : defaultValue
            );
        }

        public static Key<String> ofString(String id, String defaultValue) {
            return new Key<>(
                    id,
                    String.class,
                    defaultValue,
                    (tag, val) -> {
                        if (val != null) tag.putString(id, val);
                    },
                    tag -> tag.contains(id, Tag.TAG_STRING) ? tag.getString(id) : defaultValue
            );
        }

        public static <E extends Enum<E>> Key<E> ofEnum(String id, Class<E> enumClass, E defaultValue) {
            return new Key<>(
                    id,
                    enumClass,
                    defaultValue,
                    (tag, val) -> {
                        if (val != null) tag.putString(id, val.name());
                    },
                    tag -> {
                        if (!tag.contains(id, Tag.TAG_STRING)) return defaultValue;
                        try {
                            return Enum.valueOf(enumClass, tag.getString(id));
                        } catch (Throwable ignored) {
                            return defaultValue;
                        }
                    }
            );
        }

        public static Key<CompoundTag> ofCompoundTag(String id) {
            return new Key<>(
                    id,
                    CompoundTag.class,
                    new CompoundTag(),
                    (tag, val) -> {
                        if (val != null && !val.isEmpty()) tag.put(id, val.copy());
                    },
                    tag -> tag.contains(id, Tag.TAG_COMPOUND) ? tag.getCompound(id).copy() : new CompoundTag()
            );
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            Key<?> that = (Key<?>) o;
            return Objects.equals(id, that.id);
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(id);
        }

        @Override
        public String toString() {
            return "Key[" + id + " : " + type.getSimpleName() + "]";
        }
    }

    /**
     * Type-safe, lightweight dynamic property store for {@link com.gtceu.calcboard.CoreModelNode}.
     * Holds special machine metadata (temperatures, fusion ignition, RPM, cleanroom, etc.)
     * and automates NBT serialization without bloating the core node class.
     */
    public static class Store {

        private final Map<Key<?>, Object> values = new LinkedHashMap<>();
        private Runnable changeListener;

        public Store() {}

        public Store(Store other) {
            if (other != null) {
                this.values.putAll(other.values);
            }
        }

        public void setChangeListener(Runnable changeListener) {
            this.changeListener = changeListener;
        }

        private void notifyChanged() {
            if (changeListener != null) {
                changeListener.run();
            }
        }

        /**
         * Retrieves the property value, returning the key's default value if absent.
         */
        @SuppressWarnings("unchecked")
        public <T> T get(Key<T> key) {
            if (key == null) return null;
            Object val = values.get(key);
            if (val == null) {
                return key.getDefaultValue();
            }
            return (T) val;
        }

        /**
         * Sets the property value. If the value is equal to the default or null, it removes the entry.
         */
        public <T> void set(Key<T> key, T value) {
            if (key == null) return;
            if (value == null || Objects.equals(value, key.getDefaultValue())) {
                values.remove(key);
            } else {
                values.put(key, value);
            }
            notifyChanged();
        }

        /**
         * Checks whether an explicit non-default value is present for the given key.
         */
        public <T> boolean has(Key<T> key) {
            if (key == null) return false;
            return values.containsKey(key);
        }

        public boolean hasById(String keyId) {
            Key<?> key = CoreModelProps.getById(keyId);
            return key != null && has(key);
        }

        @SuppressWarnings("unchecked")
        public <T> T getById(String keyId, T defaultValue) {
            Key<?> key = CoreModelProps.getById(keyId);
            if (key == null) return defaultValue;
            Object val = values.get(key);
            return val != null ? (T) val : defaultValue;
        }

        @SuppressWarnings("unchecked")
        public <T> void setById(String keyId, T value) {
            Key<T> key = (Key<T>) CoreModelProps.getById(keyId);
            if (key != null) {
                set(key, value);
            }
        }

        /**
         * Removes the property entry.
         */
        public <T> void remove(Key<T> key) {
            if (key != null) {
                values.remove(key);
                notifyChanged();
            }
        }

        /**
         * Clears all properties.
         */
        public void clear() {
            values.clear();
            notifyChanged();
        }

        public void copyFrom(Store other) {
            values.clear();
            if (other != null) {
                values.putAll(other.values);
            }
            notifyChanged();
        }

        public boolean isEmpty() {
            return values.isEmpty();
        }

        public int size() {
            return values.size();
        }

        public Map<Key<?>, Object> getAll() {
            return Collections.unmodifiableMap(values);
        }

        /**
         * Serializes all non-default property values into a {@link CompoundTag}.
         */
        @SuppressWarnings("unchecked")
        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            for (Map.Entry<Key<?>, Object> entry : values.entrySet()) {
                Key<Object> key = (Key<Object>) entry.getKey();
                Object val = entry.getValue();
                if (val != null) {
                    key.writeToNBT(tag, val);
                }
            }
            return tag;
        }

        /**
         * Deserializes property values from a {@link CompoundTag}.
         */
        public void deserializeNBT(CompoundTag tag) {
            values.clear();
            if (tag == null || tag.isEmpty()) return;

            for (Key<?> key : CoreModelProps.getAll().values()) {
                if (key.isPresentInNBT(tag)) {
                    readAndPutKey(tag, key);
                }
            }
        }

        @SuppressWarnings("unchecked")
        private <T> void readAndPutKey(CompoundTag tag, Key<T> key) {
            T val = key.readFromNBT(tag);
            if (val != null && !Objects.equals(val, key.getDefaultValue())) {
                values.put(key, val);
            }
        }

        /**
         * Deep/shallow clone of the property store.
         */
        public Store copy() {
            Store copy = new Store();
            copy.values.putAll(this.values);
            return copy;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            Store that = (Store) o;
            return Objects.equals(values, that.values);
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(values);
        }

        @Override
        public String toString() {
            return "Store" + values;
        }
    }

    /**
     * Pluggable recipe property extractor interface for {@link Extractors}.
     * Implementations inspect mod-specific recipe backing data (e.g. GTRecipe, Create ProcessingRecipe)
     * and populate special machine properties (EBF temperature, Fusion ignition EU, RPM, Cleanroom, etc.)
     * into the {@link Store}.
     */
    public interface Extractor {

        /**
         * Target mod ID or namespace.
         */
        String getModId();

        /**
         * Checks whether this extractor matches the given category or backing recipe.
         */
        boolean matches(Object backingRecipe, ResourceLocation categoryId);

        /**
         * Extracts properties and injects them into the {@link Store}.
         */
        void extract(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, Store store);
    }

    /**
     * Registry and execution pipeline for {@link Extractor}.
     */
    public static final class Extractors {

        private static final List<Extractor> EXTRACTORS = new ArrayList<>();

        private Extractors() {}

        public static synchronized void register(Extractor extractor) {
            if (extractor != null && !EXTRACTORS.contains(extractor)) {
                EXTRACTORS.add(extractor);
            }
        }

        /**
         * Executes all matching extractors on the given recipe data and populates the store.
         */
        public static void extractAll(Object backingRecipe, CompoundTag recipeDataTag, ResourceLocation categoryId, Store store) {
            if (store == null) return;
            for (Extractor extractor : EXTRACTORS) {
                try {
                    if (extractor.matches(backingRecipe, categoryId)) {
                        extractor.extract(backingRecipe, recipeDataTag, categoryId, store);
                    }
                } catch (Throwable ignored) {}
            }
        }
    }

    /**
     * Immutable UI model for a declarative node card badge.
     *
     * @param text The badge label to display (e.g. "[⚛ Mk1]").
     * @param textColor The ARGB font color.
     * @param bgColor The ARGB background fill color (or 0 for transparent).
     * @param outlineColor The ARGB border outline color.
     * @param tooltipLines Optional tooltip lines shown when hovering over this badge.
     * @param isWarning True if this badge represents a critical operational warning/requirement failure.
     * @param onClick Optional action triggered when clicking this badge.
     */
    public record Badge(
            String text,
            int textColor,
            int bgColor,
            int outlineColor,
            List<Component> tooltipLines,
            boolean isWarning,
            Runnable onClick
    ) {
        public Badge(String text, int textColor, int bgColor, int outlineColor, List<Component> tooltipLines, boolean isWarning) {
            this(text, textColor, bgColor, outlineColor, tooltipLines, isWarning, null);
        }

        public Badge(String text, int textColor, int bgColor, int outlineColor, List<Component> tooltipLines) {
            this(text, textColor, bgColor, outlineColor, tooltipLines, false, null);
        }

        public Badge(String text, int textColor, int outlineColor) {
            this(text, textColor, 0xAA000000, outlineColor, List.of(), false, null);
        }
    }

    /**
     * Registry of declarative {@link BadgeProvider}s for assembling node badges.
     */
    public static final class Badges {

        private static final List<BadgeProvider> PROVIDERS = new ArrayList<>();

        static {
            register((node, store) -> {
                if (node == null || store == null) return List.of();
                if (Boolean.TRUE.equals(store.get(CoreModelProps.IS_GENERIC_UNSUPPORTED))) {
                    String badgeText = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.generic_unsupported").getString();
                    List<net.minecraft.network.chat.Component> tooltip = List.of(
                            net.minecraft.network.chat.Component.literal("§6⚙ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.generic_unsupported_title").getString()),
                            net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.generic_unsupported_desc").getString()),
                            net.minecraft.network.chat.Component.literal("§e★ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.generic_unsupported_hint").getString())
                    );
                    return List.of(new Badge(badgeText, 0xFFFB923C, 0xEE3D2C1C, 0xFFFB923C, tooltip));
                }
                return List.of();
            });

            register((node, store) -> {
                if (node == null || store == null) return List.of();
                if (Boolean.TRUE.equals(store.get(CoreModelProps.IS_MANUAL_OVERRIDE))) {
                    String badgeText = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.manual_override").getString();
                    List<net.minecraft.network.chat.Component> tooltip = List.of(
                            net.minecraft.network.chat.Component.literal("§b✎ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.manual_override_title").getString()),
                            net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.manual_override_desc").getString()),
                            net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.manual_override_hint").getString())
                    );
                    return List.of(new Badge(badgeText, 0xFF38BDF8, 0xEE082F49, 0xFF38BDF8, tooltip));
                }
                return List.of();
            });

            // Compound / Layered Recipe Badge Provider
            register((node, store) -> {
                if (node == null || store == null) return List.of();
                if (node.isCompoundNode()) {
                    int layerIdx = node.getCompoundLayerIndex();
                    int totalLayers = node.getCompoundTotalLayers();
                    String roman = com.gtceu.calcboard.CoreModelRecipe.CompoundBuilder.formatRoman(layerIdx + 1);
                    String badgeText = "▦ " + roman + "/" + com.gtceu.calcboard.CoreModelRecipe.CompoundBuilder.formatRoman(totalLayers);
                    List<net.minecraft.network.chat.Component> tooltip = List.of(
                            net.minecraft.network.chat.Component.literal("§d▦ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.compound_layer_title", roman, totalLayers).getString()),
                            net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.compound_layer_desc").getString()),
                            net.minecraft.network.chat.Component.literal("§b↔ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.compound_layer_hint").getString())
                    );
                    return List.of(new Badge(badgeText, 0xFFE879F9, 0xEE3B1D45, 0xFFC084FC, tooltip));
                }
                return List.of();
            });

            // RFC-032 / RFC-033: Auto-Ratio Divergence Warning Badge Provider
            register((node, store) -> {
                if (node == null || store == null) return List.of();
                if (!Boolean.TRUE.equals(store.get(CoreModelProps.DIVERGENCE_WARNING))) {
                    return List.of();
                }
                String reason = store.get(CoreModelProps.DIVERGENCE_REASON);
                if ("positive_feedback".equals(reason)) {
                    return List.of(createPositiveFeedbackBadge(node, store));
                }
                if ("catalyst_decay".equals(reason)) {
                    return List.of(createCatalystDecayBadge(node, store));
                }
                if ("anchor_conflict".equals(reason)) {
                    return List.of(createAnchorConflictBadge(node, store));
                }
                if ("micro_yield_clamp".equals(reason)) {
                    return List.of(createMicroYieldBadge(node, store));
                }
                if ("damped_loop".equals(reason)) {
                    return List.of();
                }
                return List.of(createRecirculationBadge(node, store));
            });

            register((GraphBadgeProvider) (node, store, graph) -> {
                if (node == null) return List.of();
                CoreModelGraph effectiveGraph = graph != null ? graph : node.getParentGraph();
                if (effectiveGraph == null) return List.of();
                if (hasUnfedDampedLoop(effectiveGraph, node)) {
                    return List.of(createDampedLoopBadge(node, store));
                }
                if (hasSteadyStateRecirculatingLoop(effectiveGraph, node)) {
                    return List.of(createSteadyStateLoopBadge(node, effectiveGraph));
                }
                return List.of();
            });
        }

        private static boolean hasUnfedDampedLoop(CoreModelGraph graph, CoreModelNode node) {
            if (graph == null || node == null || node.isReroute()) return false;
            int inputCount = node.getInputs().size();
            for (int i = 0; i < inputCount; i++) {
                CoreSolver.PortFlowStats stats = graph.getInputPortStats(node, i);
                if (stats != null && stats.isUnfedDampedLoop()) {
                    return true;
                }
            }
            return false;
        }

        private static Badge createPositiveFeedbackBadge(CoreModelNode node, Store store) {
            String badgeText = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.positive_feedback").getString();
            List<net.minecraft.network.chat.Component> tooltip = List.of(
                    net.minecraft.network.chat.Component.literal("§b§l[⚠ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.positive_feedback_title").getString() + "]"),
                    net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.positive_feedback_desc").getString()),
                    net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.positive_feedback_hint_1").getString()),
                    resolveHint2(node, "gui.gtcalcboard.node_badge.positive_feedback_hint_2"),
                    createActionOrStatusLine(node)
            );
            return new Badge(badgeText, 0xFF06B6D4, 0xEE083344, 0xFF0891B2, tooltip, true, resolveAnchorAction(node, store));
        }

        private static Badge createCatalystDecayBadge(CoreModelNode node, Store store) {
            String badgeText = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.catalyst_decay").getString();
            List<net.minecraft.network.chat.Component> tooltip = List.of(
                    net.minecraft.network.chat.Component.literal("§6§l[⚠ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.catalyst_decay_title").getString() + "]"),
                    net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.catalyst_decay_desc").getString()),
                    net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.catalyst_decay_hint_1").getString()),
                    resolveHint2(node, "gui.gtcalcboard.node_badge.catalyst_decay_hint_2"),
                    createActionOrStatusLine(node)
            );
            return new Badge(badgeText, 0xFFFBBF24, 0xEE451A03, 0xFFD97706, tooltip, true, resolveAnchorAction(node, store));
        }

        private static Badge createAnchorConflictBadge(CoreModelNode node, Store store) {
            String badgeText = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.anchor_conflict").getString();
            List<net.minecraft.network.chat.Component> tooltip = List.of(
                    net.minecraft.network.chat.Component.literal("§c§l[⚠ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.anchor_conflict_title").getString() + "]"),
                    net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.anchor_conflict_desc").getString()),
                    net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.anchor_conflict_hint_1").getString()),
                    net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.anchor_conflict_hint_2").getString()),
                    net.minecraft.network.chat.Component.literal("§b§n[" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.anchor_conflict_action").getString() + "]")
            );
            return new Badge(badgeText, 0xFFEF4444, 0xEE450A0A, 0xFFDC2626, tooltip, true, () -> {
                node.setBaseNode(false);
                store.set(CoreModelProps.DIVERGENCE_WARNING, false);
                store.set(CoreModelProps.DIVERGENCE_REASON, "");
            });
        }

        private static Badge createMicroYieldBadge(CoreModelNode node, Store store) {
            String badgeText = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.micro_yield").getString();
            List<net.minecraft.network.chat.Component> tooltip = List.of(
                    net.minecraft.network.chat.Component.literal("§6§l[⚠ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.micro_yield_title").getString() + "]"),
                    net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.micro_yield_desc").getString()),
                    net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.micro_yield_hint_1").getString()),
                    resolveHint2(node, "gui.gtcalcboard.node_badge.micro_yield_hint_2"),
                    createActionOrStatusLine(node)
            );
            return new Badge(badgeText, 0xFFF59E0B, 0xEE451A03, 0xFFD97706, tooltip, true, resolveAnchorAction(node, store));
        }

        private static Badge createRecirculationBadge(CoreModelNode node, Store store) {
            String badgeText = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.divergence_warning").getString();
            List<net.minecraft.network.chat.Component> tooltip = List.of(
                    net.minecraft.network.chat.Component.literal("§6§l[⚠ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.divergence_warning_title").getString() + "]"),
                    net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.divergence_warning_desc").getString()),
                    net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.divergence_warning_hint_1").getString()),
                    resolveHint2(node, "gui.gtcalcboard.node_badge.divergence_warning_hint_2"),
                    createActionOrStatusLine(node)
            );
            return new Badge(badgeText, 0xFFF59E0B, 0xEE451A03, 0xFFD97706, tooltip, true, resolveAnchorAction(node, store));
        }

        private static Badge createDampedLoopBadge(CoreModelNode node, Store store) {
            String badgeText = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.damped_loop").getString();
            List<net.minecraft.network.chat.Component> tooltip = List.of(
                    net.minecraft.network.chat.Component.literal("§6§l[⚠ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.damped_loop_title").getString() + "]"),
                    net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.damped_loop_desc").getString()),
                    net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.damped_loop_hint_1").getString()),
                    net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.damped_loop_hint_2").getString()),
                    net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.damped_loop_action").getString())
            );
            return new Badge(badgeText, 0xFFF59E0B, 0xEE451A03, 0xFFD97706, tooltip, true, () -> {});
        }

        private static boolean hasSteadyStateRecirculatingLoop(CoreModelGraph graph, CoreModelNode node) {
            if (graph == null || node == null || node.isReroute()) return false;
            var meta = com.gtceu.calcboard.CoreSolverLinear.Matrix.findDampedLoopMetaForNode(graph, node);
            if (meta == null) return false;
            double targetEff = meta.computeSteadyStateEfficiency(graph, null, null);
            return targetEff > 0.0001 && targetEff < 0.9999;
        }

        private static Badge createSteadyStateLoopBadge(CoreModelNode node, CoreModelGraph graph) {
            String badgeText = net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.steady_state_loop").getString();
            List<net.minecraft.network.chat.Component> tooltip = List.of(
                    net.minecraft.network.chat.Component.literal("§b§l[🔄 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.steady_state_loop_title").getString() + "]"),
                    net.minecraft.network.chat.Component.literal("§7" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.steady_state_loop_desc").getString()),
                    net.minecraft.network.chat.Component.literal("§b§n[" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.steady_state_loop_action").getString() + "]")
            );
            return new Badge(badgeText, 0xFF38BDF8, 0xEE082F49, 0xFF0284C7, tooltip, false, () -> executeSteadyStateScale(node, graph));
        }

        private static java.util.function.Consumer<CoreModelNode> loopScaledListener = null;

        public static void setLoopScaledListener(java.util.function.Consumer<CoreModelNode> listener) {
            loopScaledListener = listener;
        }

        private static void executeSteadyStateScale(CoreModelNode node, CoreModelGraph graph) {
            if (node == null || graph == null) return;
            com.gtceu.calcboard.CoreSolverLinear.Matrix.scaleLoopToSteadyState(graph, node.getId());
            if (loopScaledListener != null) {
                loopScaledListener.accept(node);
            }
        }

        private static net.minecraft.network.chat.Component resolveHint2(CoreModelNode node, String defaultKey) {
            if (node != null && node.isBaseNode()) {
                return net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.divergence_warning_hint_2_anchored").getString());
            }
            return net.minecraft.network.chat.Component.literal("§e💡 " + net.minecraft.network.chat.Component.translatable(defaultKey).getString());
        }

        private static net.minecraft.network.chat.Component createActionOrStatusLine(CoreModelNode node) {
            if (node != null && node.isBaseNode()) {
                return net.minecraft.network.chat.Component.literal("§e⚓ " + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.divergence_warning_already_anchor").getString());
            }
            return net.minecraft.network.chat.Component.literal("§b§n[" + net.minecraft.network.chat.Component.translatable("gui.gtcalcboard.node_badge.divergence_warning_action").getString() + "]");
        }

        private static Runnable resolveAnchorAction(CoreModelNode node, Store store) {
            if (node != null && node.isBaseNode()) {
                return () -> {};
            }
            return () -> clearWarningAsAnchor(node, store);
        }

        private static void clearWarningAsAnchor(CoreModelNode node, Store store) {
            node.setBaseNode(true);
            store.set(CoreModelProps.DIVERGENCE_WARNING, false);
            store.set(CoreModelProps.DIVERGENCE_REASON, "");
        }

        private Badges() {}

        public static synchronized void register(BadgeProvider provider) {
            if (provider != null && !PROVIDERS.contains(provider)) {
                PROVIDERS.add(provider);
            }
        }

        public static synchronized void register(GraphBadgeProvider provider) {
            register((BadgeProvider) provider);
        }

        /**
         * Gathers all badges provided for the specified node, resolving graph context from the node itself.
         */
        public static List<Badge> getBadgesForNode(CoreModelNode node) {
            return getBadgesForNode(node, node != null ? node.getParentGraph() : null);
        }

        /**
         * Gathers all badges provided for the specified node within the explicit graph context.
         */
        public static List<Badge> getBadgesForNode(CoreModelNode node, CoreModelGraph graph) {
            if (node == null) return List.of();
            CoreModelGraph effectiveGraph = graph != null ? graph : node.getParentGraph();
            Store store = node.getProperties();
            List<Badge> list = new ArrayList<>();
            for (BadgeProvider provider : PROVIDERS) {
                try {
                    List<Badge> badges = provider.createBadges(node, store, effectiveGraph);
                    if (badges != null && !badges.isEmpty()) {
                        list.addAll(badges);
                    }
                } catch (Throwable ignored) {}
            }
            return list;
        }
    }

    /**
     * Functional interface providing declarative {@link Badge}s by inspecting a node's properties.
     */
    @FunctionalInterface
    public interface BadgeProvider {

        /**
         * Inspects the node and its property store to produce badges.
         *
         * @param node The recipe node being rendered.
         * @param store The node's property store.
         * @return List of badges to display on the node card.
         */
        List<Badge> createBadges(CoreModelNode node, Store store);

        /**
         * Inspects the node, its property store, and the enclosing flow graph to produce badges.
         * Default implementation delegates to {@link #createBadges(CoreModelNode, Store)}.
         *
         * @param node The recipe node being rendered.
         * @param store The node's property store.
         * @param graph The containing flow graph, or null if unattached.
         * @return List of badges to display on the node card.
         */
        default List<Badge> createBadges(CoreModelNode node, Store store, CoreModelGraph graph) {
            return createBadges(node, store);
        }
    }

    /**
     * Extension of {@link BadgeProvider} that receives the enclosing {@link CoreModelGraph}
     * to dynamically evaluate flow topology and port states.
     */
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
