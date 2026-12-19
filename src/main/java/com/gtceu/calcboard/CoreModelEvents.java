package com.gtceu.calcboard;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.Event;

public final class CoreModelEvents {
    private CoreModelEvents() {}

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
        private final CoreModelGraph graph;

        public Graph() {
            this(null);
        }

        public Graph(CoreModelGraph graph) {
            this.graph = graph;
        }

        public CoreModelGraph getGraph() {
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

            public PreSolve(CoreModelGraph graph) {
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

            public PostSolve(CoreModelGraph graph) {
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
            private final CoreModelGraph.ConnectionEdge edge;
            private final boolean shiftDown;

            public WireConnected() {
                this(null, null, false);
            }

            public WireConnected(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge, boolean shiftDown) {
                super(graph);
                this.edge = edge;
                this.shiftDown = shiftDown;
            }

            public CoreModelGraph.ConnectionEdge getEdge() {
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
            private final CoreModelGraph.ConnectionEdge edge;

            public WireDisconnected() {
                this(null, null);
            }

            public WireDisconnected(CoreModelGraph graph, CoreModelGraph.ConnectionEdge edge) {
                super(graph);
                this.edge = edge;
            }

            public CoreModelGraph.ConnectionEdge getEdge() {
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
            private final CoreModelGraph.ConnectionEdge originalEdge;
            private final CoreModelNode junction;

            public JunctionInserted() {
                this(null, null, null);
            }

            public JunctionInserted(CoreModelGraph graph, CoreModelGraph.ConnectionEdge originalEdge, CoreModelNode junction) {
                super(graph);
                this.originalEdge = originalEdge;
                this.junction = junction;
            }

            public CoreModelGraph.ConnectionEdge getOriginalEdge() {
                return originalEdge;
            }

            public CoreModelNode getJunction() {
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
            private final CoreModelNode junction;
            private final com.gtceu.calcboard.CoreModelTypes.Supply mode;

            public JunctionConfigured() {
                this(null, null, null);
            }

            public JunctionConfigured(CoreModelGraph graph, CoreModelNode junction, com.gtceu.calcboard.CoreModelTypes.Supply mode) {
                super(graph);
                this.junction = junction;
                this.mode = mode;
            }

            public CoreModelNode getJunction() {
                return junction;
            }

            public com.gtceu.calcboard.CoreModelTypes.Supply getMode() {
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
        private final List<CoreCatalogAddon> registeredAddons = new ArrayList<>();

        public AddonRegister() {
        }

        /**
         * Registers a custom machine addon.
         */
        public void register(CoreCatalogAddon addon) {
            if (addon != null) {
                registeredAddons.add(addon);
            }
        }

        /**
         * Gets an unmodifiable list of registered custom addons.
         */
        public List<CoreCatalogAddon> getRegisteredAddons() {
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
     * Forge event fired when CoreMods is initializing.
     * Allows third-party mods to register custom CoreMods.Adapter implementations.
     */
    public static class AdapterRegister extends Event {

        private static ListenerList LISTENER_LIST = new ListenerList();
        private final List<CoreMods.Adapter> registeredAdapters = new ArrayList<>();

        public AdapterRegister() {
        }

        /**
         * Registers a custom mod adapter with its defined priority and category handlers.
         */
        public void register(CoreMods.Adapter adapter) {
            if (adapter != null) {
                registeredAdapters.add(adapter);
            }
        }

        /**
         * Gets an unmodifiable list of all registered custom adapters.
         */
        public List<CoreMods.Adapter> getRegisteredAdapters() {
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
     * Base Forge event for lifecycle hooks and calculation events of CoreModelNode instances.
     */
    public abstract static class Node extends Event {

        private static ListenerList LISTENER_LIST = new ListenerList();
        private final CoreModelNode node;

        public Node() {
            this(null);
        }

        public Node(CoreModelNode node) {
            this.node = node;
        }

        public CoreModelNode getNode() {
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
         * Fired when a CoreModelNode is created or initialized from EMI/Search.
         */
        public static class Created extends Node {
            private static ListenerList LISTENER_LIST = new ListenerList(Node.LISTENER_LIST);

            public Created() {
                super(null);
            }

            public Created(CoreModelNode node) {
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

            public PreCalculation(CoreModelNode node) {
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
            private final Map<CoreModelRecipe.Stack, Double> inputRates;
            private final Map<CoreModelRecipe.Stack, Double> outputRates;

            public PostCalculation() {
                this(null, Collections.emptyMap(), Collections.emptyMap());
            }

            public PostCalculation(CoreModelNode node, Map<CoreModelRecipe.Stack, Double> inputRates, Map<CoreModelRecipe.Stack, Double> outputRates) {
                super(node);
                this.inputRates = inputRates;
                this.outputRates = outputRates;
            }

            public Map<CoreModelRecipe.Stack, Double> getInputRates() {
                return inputRates;
            }

            public Map<CoreModelRecipe.Stack, Double> getOutputRates() {
                return outputRates;
            }

            @Override
            public ListenerList getListenerList() {
                return LISTENER_LIST;
            }
        }
    }
}
