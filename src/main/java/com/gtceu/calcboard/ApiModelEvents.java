package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.Event;

public final class ApiModelEvents {
    private ApiModelEvents() {}

    /**
     * Base Forge event for catalog lifecycle transitions (Recipes, Addons, Multiblock structures).
     */
    public abstract static class CatalogLifecycle extends Event {

        private static ListenerList LISTENER_LIST = new ListenerList();

        public CatalogLifecycle() {
        }

        @Override
        public ListenerList getListenerList() {
            return LISTENER_LIST;
        }

        public static void clearListeners() {
            LISTENER_LIST = new ListenerList();
            RecipesReady.LISTENER_LIST = new ListenerList(LISTENER_LIST);
            AddonsReady.LISTENER_LIST = new ListenerList(LISTENER_LIST);
            MultiblocksReady.LISTENER_LIST = new ListenerList(LISTENER_LIST);
        }

        /**
         * Fired when global recipe search indexing and capability matrices are fully baked.
         */
        public static class RecipesReady extends CatalogLifecycle {
            private static ListenerList LISTENER_LIST = new ListenerList(CatalogLifecycle.LISTENER_LIST);
            private final int recipeCount;
            private final long elapsedMs;

            public RecipesReady() {
                this(0, 0);
            }

            public RecipesReady(int recipeCount, long elapsedMs) {
                this.recipeCount = recipeCount;
                this.elapsedMs = elapsedMs;
            }

            public int getRecipeCount() {
                return recipeCount;
            }

            public long getElapsedMs() {
                return elapsedMs;
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }

        /**
         * Fired when machine hardware addons (hatches, coils, rotors, augments) are crawled and cached.
         */
        public static class AddonsReady extends CatalogLifecycle {
            private static ListenerList LISTENER_LIST = new ListenerList(CatalogLifecycle.LISTENER_LIST);
            private final int addonCount;

            public AddonsReady() {
                this(0);
            }

            public AddonsReady(int addonCount) {
                this.addonCount = addonCount;
            }

            public int getAddonCount() {
                return addonCount;
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }

        /**
         * Fired when GTCEu 3D multiblock structures and EMI fallback blueprints are fully indexed.
         */
        public static class MultiblocksReady extends CatalogLifecycle {
            private static ListenerList LISTENER_LIST = new ListenerList(CatalogLifecycle.LISTENER_LIST);
            private final int structureCount;

            public MultiblocksReady() {
                this(0);
            }

            public MultiblocksReady(int structureCount) {
                this.structureCount = structureCount;
            }

            public int getStructureCount() {
                return structureCount;
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }
    }

    /**
     * Base Forge event for flow graph solver lifecycle hooks.
     */
    public abstract static class Graph extends Event {

        private static ListenerList LISTENER_LIST = new ListenerList();
        private final ApiModelGraph graph;

        public Graph() {
            this(null);
        }

        public Graph(ApiModelGraph graph) {
            this.graph = graph;
        }

        public ApiModelGraph getGraph() {
            return graph;
        }

        @Override
        public ListenerList getListenerList() {
            return LISTENER_LIST;
        }

        public static void clearListeners() {
            try {
                java.lang.reflect.Field field = net.minecraftforge.eventbus.EventBus.class.getDeclaredField("busID");
                field.setAccessible(true);
                int busId = field.getInt(net.minecraftforge.common.MinecraftForge.EVENT_BUS);
                ListenerList.clearBusID(busId);
            } catch (Throwable ignored) {
                LISTENER_LIST = new ListenerList();
                PreSolve.LISTENER_LIST = new ListenerList(LISTENER_LIST);
                PostSolve.LISTENER_LIST = new ListenerList(LISTENER_LIST);
                WireConnected.LISTENER_LIST = new ListenerList(LISTENER_LIST);
                WireDisconnected.LISTENER_LIST = new ListenerList(LISTENER_LIST);
                JunctionInserted.LISTENER_LIST = new ListenerList(LISTENER_LIST);
                JunctionConfigured.LISTENER_LIST = new ListenerList(LISTENER_LIST);
            }
        }

        /**
         * Fired before flow graph solving starts (AutoRatio BFS, bottleneck solving).
         */
        public static class PreSolve extends Graph {
            private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);

            public PreSolve() {
                super(null);
            }

            public PreSolve(ApiModelGraph graph) {
                super(graph);
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }

        /**
         * Fired after flow graph solving completes.
         */
        public static class PostSolve extends Graph {
            private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);

            public PostSolve() {
                super(null);
            }

            public PostSolve(ApiModelGraph graph) {
                super(graph);
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }

        /**
         * Fired when a connection wire is created between two nodes.
         */
        public static class WireConnected extends Graph {
            private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);
            private final ApiModelGraph.ConnectionEdge edge;
            private final boolean shiftDown;

            public WireConnected() {
                this(null, null, false);
            }

            public WireConnected(ApiModelGraph graph, ApiModelGraph.ConnectionEdge edge, boolean shiftDown) {
                super(graph);
                this.edge = edge;
                this.shiftDown = shiftDown;
            }

            public ApiModelGraph.ConnectionEdge getEdge() {
                return edge;
            }

            public boolean isShiftDown() {
                return shiftDown;
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }

        /**
         * Fired when a connection wire is cut or removed.
         */
        public static class WireDisconnected extends Graph {
            private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);
            private final ApiModelGraph.ConnectionEdge edge;

            public WireDisconnected() {
                this(null, null);
            }

            public WireDisconnected(ApiModelGraph graph, ApiModelGraph.ConnectionEdge edge) {
                super(graph);
                this.edge = edge;
            }

            public ApiModelGraph.ConnectionEdge getEdge() {
                return edge;
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }

        /**
         * Fired when a wire is split by inserting a reroute junction node.
         */
        public static class JunctionInserted extends Graph {
            private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);
            private final ApiModelGraph.ConnectionEdge originalEdge;
            private final ApiModelNode junction;

            public JunctionInserted() {
                this(null, null, null);
            }

            public JunctionInserted(ApiModelGraph graph, ApiModelGraph.ConnectionEdge originalEdge, ApiModelNode junction) {
                super(graph);
                this.originalEdge = originalEdge;
                this.junction = junction;
            }

            public ApiModelGraph.ConnectionEdge getOriginalEdge() {
                return originalEdge;
            }

            public ApiModelNode getJunction() {
                return junction;
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }

        /**
         * Fired when a junction node's external supply mode, drain, or buffer configuration is modified.
         */
        public static class JunctionConfigured extends Graph {
            private static ListenerList LISTENER_LIST = new ListenerList(Graph.LISTENER_LIST);
            private final ApiModelNode junction;
            private final com.gtceu.calcboard.ApiModelTypes.Supply mode;

            public JunctionConfigured() {
                this(null, null, null);
            }

            public JunctionConfigured(ApiModelGraph graph, ApiModelNode junction, com.gtceu.calcboard.ApiModelTypes.Supply mode) {
                super(graph);
                this.junction = junction;
                this.mode = mode;
            }

            public ApiModelNode getJunction() {
                return junction;
            }

            public com.gtceu.calcboard.ApiModelTypes.Supply getMode() {
                return mode;
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }
    }

    /**
     * Event fired when discovering hardware addons (hatches, coils, rotors, augments, traits).
     * Allows third-party mods and KubeJS scripts to register custom machine addons.
     */
    public static class AddonRegister extends Event {

        private static ListenerList LISTENER_LIST = new ListenerList();
        private final List<ApiCatalogAddon> registeredAddons = new ArrayList<>();

        public AddonRegister() {
        }

        /**
         * Registers a custom machine addon.
         */
        public void register(ApiCatalogAddon addon) {
            if (addon != null) {
                registeredAddons.add(addon);
            }
        }

        /**
         * Gets an unmodifiable list of registered custom addons.
         */
        public List<ApiCatalogAddon> getRegisteredAddons() {
            return Collections.unmodifiableList(registeredAddons);
        }

        @Override
        public ListenerList getListenerList() {
            return LISTENER_LIST;
        }

        public static void clearListeners() {
            LISTENER_LIST = new ListenerList();
        }
    }

    /**
     * Forge event fired when ApiMods is initializing.
     * Allows third-party mods to register custom ApiMods.Adapter implementations.
     */
    public static class AdapterRegister extends Event {

        private static ListenerList LISTENER_LIST = new ListenerList();
        private final List<ApiMods.Adapter> registeredAdapters = new ArrayList<>();

        public AdapterRegister() {
        }

        /**
         * Registers a custom mod adapter with its defined priority and category handlers.
         */
        public void register(ApiMods.Adapter adapter) {
            if (adapter != null) {
                registeredAdapters.add(adapter);
            }
        }

        /**
         * Gets an unmodifiable list of all registered custom adapters.
         */
        public List<ApiMods.Adapter> getRegisteredAdapters() {
            return Collections.unmodifiableList(registeredAdapters);
        }

        @Override
        public ListenerList getListenerList() {
            return LISTENER_LIST;
        }

        public static void clearListeners() {
            LISTENER_LIST = new ListenerList();
        }
    }

    /**
     * Base Forge event for lifecycle hooks and calculation events of ApiModelNode instances.
     */
    public abstract static class Node extends Event {

        private static ListenerList LISTENER_LIST = new ListenerList();
        private final ApiModelNode node;

        public Node() {
            this(null);
        }

        public Node(ApiModelNode node) {
            this.node = node;
        }

        public ApiModelNode getNode() {
            return node;
        }

        @Override
        public ListenerList getListenerList() {
            return LISTENER_LIST;
        }

        public static void clearListeners() {
            LISTENER_LIST = new ListenerList();
            Created.LISTENER_LIST = new ListenerList(LISTENER_LIST);
            PreCalculation.LISTENER_LIST = new ListenerList(LISTENER_LIST);
            PostCalculation.LISTENER_LIST = new ListenerList(LISTENER_LIST);
        }

        /**
         * Fired when a ApiModelNode is created or initialized from EMI/Search.
         */
        public static class Created extends Node {
            private static ListenerList LISTENER_LIST = new ListenerList(Node.LISTENER_LIST);

            public Created() {
                super(null);
            }

            public Created(ApiModelNode node) {
                super(node);
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }

        /**
         * Fired before overclocking, duration, and energy calculations are computed.
         */
        public static class PreCalculation extends Node {
            private static ListenerList LISTENER_LIST = new ListenerList(Node.LISTENER_LIST);

            public PreCalculation() {
                super(null);
            }

            public PreCalculation(ApiModelNode node) {
                super(node);
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }

        /**
         * Fired after effective input/output rates are calculated.
         * Listeners can read and modify the effective rate mappings.
         */
        public static class PostCalculation extends Node {
            private static ListenerList LISTENER_LIST = new ListenerList(Node.LISTENER_LIST);
            private final Map<ApiModelRecipe.Stack, Double> inputRates;
            private final Map<ApiModelRecipe.Stack, Double> outputRates;

            public PostCalculation() {
                this(null, Collections.emptyMap(), Collections.emptyMap());
            }

            public PostCalculation(ApiModelNode node, Map<ApiModelRecipe.Stack, Double> inputRates, Map<ApiModelRecipe.Stack, Double> outputRates) {
                super(node);
                this.inputRates = inputRates;
                this.outputRates = outputRates;
            }

            public Map<ApiModelRecipe.Stack, Double> getInputRates() {
                return inputRates;
            }

            public Map<ApiModelRecipe.Stack, Double> getOutputRates() {
                return outputRates;
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }
    }
}
