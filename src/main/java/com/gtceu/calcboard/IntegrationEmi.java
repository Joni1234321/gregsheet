package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientSearch.ParsedQuery;
import com.gtceu.calcboard.ClientSearch.QueryTerm;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.EmiDragDropHandler;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.api.recipe.handler.EmiCraftContext;
import dev.emi.emi.api.recipe.handler.EmiRecipeHandler;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.api.widget.SlotWidget;
import dev.emi.emi.api.widget.Widget;
import dev.emi.emi.api.widget.WidgetHolder;
import dev.emi.emi.bom.BoM;
import dev.emi.emi.runtime.EmiFavorite;
import dev.emi.emi.runtime.EmiReloadManager;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

@EmiEntrypoint
public class IntegrationEmi implements EmiPlugin {

    @Override
    public void register(EmiRegistry registry) {
        registry.addDragDropHandler(ClientGuiScreen.class, new DragDrop());
        if (IntegrationEmiMenu.Types.BOARD_MENU.isPresent()) {
            try {
                registry.addRecipeHandler(IntegrationEmiMenu.Types.BOARD_MENU.get(), new RecipeHandler());
            } catch (Throwable ignored) {}
        }
        com.gtceu.calcboard.ApiCatalogAddon.Catalog.getInstance().markDirty();
        com.gtceu.calcboard.ClientSearchDialog.invalidateCache();
    }

    public static void addRecipeToBoard(EmiRecipe recipe) {
        addRecipeToBoard(recipe, true);
    }

    public static void addRecipeToBoard(EmiRecipe recipe, boolean openBoard) {
        if (recipe == null) return;

        Minecraft mc = Minecraft.getInstance();
        double[] pos = ClientGuiScreen.getNextNodeCenterPosition();

        com.gtceu.calcboard.ApiModelRecipe.CompoundBuilder.CompoundCluster cluster =
                StepDetector.tryDetectAndBuild(recipe, null, pos[0], pos[1]);

        if (cluster != null && !cluster.nodes().isEmpty()) {
            for (ApiModelNode n : cluster.nodes()) {
                com.gtceu.calcboard.ClientGuiActions.Provisioning.provision(n, ApiStorage.getInstance().getActivePage());
                ApiStorage.getInstance().getActiveGraph().addNode(n);
            }
            if (cluster.frame() != null) {
                ApiStorage.getInstance().getActiveGraph().addFrame(cluster.frame());
            }
            for (com.gtceu.calcboard.ApiModelGraph.ConnectionEdge edge : cluster.internalEdges()) {
                ApiStorage.getInstance().getActiveGraph().addConnection(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex());
            }
        } else {
            ApiModelNode node = IntegrationEmiConverter.convert(recipe);
            node.setPosX(pos[0]);
            node.setPosY(pos[1]);
            com.gtceu.calcboard.ClientGuiActions.Provisioning.provision(node, ApiStorage.getInstance().getActivePage());
            ApiStorage.getInstance().getActiveGraph().addNode(node);
        }

        String name = recipe.getId() != null ? recipe.getId().getPath() : "Recipe";
        if (name.contains("/")) name = name.substring(name.lastIndexOf('/') + 1);
        ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.recipe_added", name)));

        mc.getSoundManager().play(
            net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F
            )
        );

        if (mc.screen instanceof ClientGuiScreen boardScreen) {
            boardScreen.rebuildWidgets();
            boardScreen.markSummaryDirty();
        } else if (openBoard) {
            ClientGuiScreen.openScreen(mc.screen);
        }
    }

    public static class DragDrop implements EmiDragDropHandler<ClientGuiScreen> {

        @Override
        public boolean dropStack(ClientGuiScreen screen, EmiIngredient ingredient, int x, int y) {
            if (ingredient == null || ingredient.getEmiStacks().isEmpty() || screen == null) return false;
            EmiStack emiStack = ingredient.getEmiStacks().get(0);
            ItemStack itemStack = emiStack.getItemStack();
            if (itemStack == null || itemStack.isEmpty()) return false;

            double canvasX = screen.toCanvasX(x);
            double canvasY = screen.toCanvasY(y);

            ApiModelNode node = CompatCreate.createKineticGeneratorNode(itemStack);
            if (node != null) {
                node.setPosX(canvasX);
                node.setPosY(canvasY);
                ApiStorage.getInstance().getActiveGraph().addNode(node);
                screen.rebuildWidgets();
                screen.markSummaryDirty();

                ClientGuiWidgets.Notice.show(Component.literal("§6⚙ ").append(Component.translatable("message.gtcalcboard.recipe_added", node.getName())));
                Minecraft.getInstance().getSoundManager().play(
                        net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                                SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F
                        )
                );
                return true;
            }

            return false;
        }
    }

    /**
     * Standard EMI Recipe Transfer Handler for GTCalcBoard.
     * Enables the native EMI [+] button on recipe tabs when viewing recipes from the Calculator Board.
     */
    public static class RecipeHandler implements EmiRecipeHandler<IntegrationEmiMenu> {

        @Override
        public EmiPlayerInventory getInventory(AbstractContainerScreen<IntegrationEmiMenu> screen) {
            return new EmiPlayerInventory(List.of());
        }

        @Override
        public boolean supportsRecipe(EmiRecipe recipe) {
            return recipe != null;
        }

        @Override
        public boolean alwaysDisplaySupport(EmiRecipe recipe) {
            return true;
        }

        @Override
        public boolean canCraft(EmiRecipe recipe, EmiCraftContext<IntegrationEmiMenu> context) {
            return true;
        }

        @Override
        public boolean craft(EmiRecipe recipe, EmiCraftContext<IntegrationEmiMenu> context) {
            IntegrationEmi.addRecipeToBoard(recipe, false);
            return true;
        }

        @Override
        public List<ClientTooltipComponent> getTooltip(EmiRecipe recipe, EmiCraftContext<IntegrationEmiMenu> context) {
            return List.of(
                ClientTooltipComponent.create(Component.translatable("gui.gtcalcboard.emi.add_button_title").getVisualOrderText()),
                ClientTooltipComponent.create(Component.translatable("gui.gtcalcboard.emi.add_button_desc1").getVisualOrderText())
            );
        }
    }

    /**
     * Guarantees that all recipe indexing and catalog baking operations strictly occur
     * after EMI recipes are 100% loaded and baked into memory, without ever blocking Minecraft's ForkJoinPool.
     */
    public static class Lifecycle {

        private static final List<Runnable> PENDING_ACTIONS = new CopyOnWriteArrayList<>();
        private static final AtomicBoolean WATCHER_RUNNING = new AtomicBoolean(false);
        private static ScheduledExecutorService SCHEDULER = null;
        private static ScheduledFuture<?> CURRENT_POLL_TASK = null;

        private static synchronized ScheduledExecutorService getScheduler() {
            if (SCHEDULER == null || SCHEDULER.isShutdown()) {
                SCHEDULER = Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "GTCalcBoard-EmiWatcher");
                    t.setDaemon(true);
                    return t;
                });
            }
            return SCHEDULER;
        }

        /**
         * Checks whether EMI recipe manager has completed baking and has non-empty recipes.
         */
        public static boolean isEmiRecipeBakingComplete() {
            try {
                if (!EmiReloadManager.isLoaded()) {
                    return false;
                }
                EmiRecipeManager rm = EmiApi.getRecipeManager();
                return rm != null && rm.getRecipes() != null && !rm.getRecipes().isEmpty();
            } catch (Throwable ignored) {
                return false;
            }
        }

        /**
         * Executes the given action strictly after EMI recipes are fully baked.
         * If EMI is already ready, executes the action immediately on background executor.
         * If EMI is still loading, queues the action until baking completes.
         */
        public static void runWhenEmiReady(Runnable action) {
            if (action == null) return;
            if (isEmiRecipeBakingComplete()) {
                CompletableFuture.runAsync(action, Util.backgroundExecutor());
                return;
            }

            if (!PENDING_ACTIONS.contains(action)) {
                PENDING_ACTIONS.add(action);
            }
            ensureWatcherRunning();
        }

        public static synchronized void reset() {
            if (CURRENT_POLL_TASK != null) {
                CURRENT_POLL_TASK.cancel(true);
                CURRENT_POLL_TASK = null;
            }
            WATCHER_RUNNING.set(false);
            PENDING_ACTIONS.clear();
        }

        private static void ensureWatcherRunning() {
            if (WATCHER_RUNNING.compareAndSet(false, true)) {
                final AtomicInteger attempts = new AtomicInteger(0);
                final int maxAttempts = 240; // 240 * 250ms = 60s max wait

                CURRENT_POLL_TASK = getScheduler().scheduleAtFixedRate(() -> {
                    try {
                        Minecraft mc = Minecraft.getInstance();
                        // If client is logged out or world is tearing down, abort watcher
                        if (mc == null || mc.level == null) {
                            if (attempts.incrementAndGet() > 20) { // Give 5 seconds before cancelling outside world
                                reset();
                                return;
                            }
                        }

                        if (isEmiRecipeBakingComplete()) {
                            CalcBoard.LOGGER.info(
                                    "[GTCalcBoard] [Lifecycle] EMI recipe baking verified complete. Dispatching deferred indexing actions ({} tasks)...",
                                    PENDING_ACTIONS.size()
                            );
                            List<Runnable> actions = new ArrayList<>(PENDING_ACTIONS);
                            reset();
                            for (Runnable act : actions) {
                                CompletableFuture.runAsync(() -> {
                                    try {
                                        act.run();
                                    } catch (Throwable t) {
                                        CalcBoard.LOGGER.error("[GTCalcBoard] [Lifecycle] Error executing post-EMI action: ", t);
                                    }
                                }, Util.backgroundExecutor());
                            }
                            return;
                        }

                        if (attempts.incrementAndGet() >= maxAttempts) {
                            CalcBoard.LOGGER.warn("[GTCalcBoard] [Lifecycle] EMI recipe baking wait timed out (60s). Discarding {} pending actions.", PENDING_ACTIONS.size());
                            reset();
                        }
                    } catch (Throwable t) {
                        reset();
                    }
                }, 100, 250, TimeUnit.MILLISECONDS);
            }
        }
    }

    /**
     * Isolated search helper for EMI-specific query operations.
     * Only loaded when EMI is present.
     */
    public static final class Search {

        private Search() {}

        public static ResourceLocation getRecipeId(Object recipeObj) {
            if (recipeObj instanceof EmiRecipe er) {
                return er.getId();
            }
            return null;
        }

        public static ResourceLocation resolveContextualDefaultRecipeId(ApiModelRecipe.Stack sourceStack, boolean targetIsFluid) {
            try {
                ResourceLocation id = sourceStack.getId();
                if (id != null) {
                    if (targetIsFluid) {
                        var fluid = ForgeRegistries.FLUIDS.getValue(id);
                        if (fluid != null) {
                            var emiStack = EmiStack.of(fluid);
                            var def = BoM.getRecipe(emiStack);
                            return def != null ? def.getId() : null;
                        }
                    } else {
                        var item = ForgeRegistries.ITEMS.getValue(id);
                        if (item != null) {
                            var emiStack = EmiStack.of(item);
                            var def = BoM.getRecipe(emiStack);
                            return def != null ? def.getId() : null;
                        }
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }

        public static boolean isDefaultRecipe(Object recipeObj, boolean hasContext, ResourceLocation finalContextualDefaultId, boolean hasQuery, ParsedQuery parsedQuery) {
            if (!(recipeObj instanceof EmiRecipe er)) return false;
            if (hasContext && finalContextualDefaultId != null) {
                return er.getId() != null && er.getId().equals(finalContextualDefaultId);
            }
            try {
                for (var out : er.getOutputs()) {
                    if (isOutputDefaultMatch(out, er, hasQuery, parsedQuery)) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {}
            return false;
        }

        public static boolean isDefaultRecipe(Object recipeObj, boolean hasContext, ResourceLocation finalContextualDefaultId, boolean hasQuery, String searchBoxValue) {
            if (!(recipeObj instanceof EmiRecipe er)) return false;
            if (hasContext && finalContextualDefaultId != null) {
                return er.getId() != null && er.getId().equals(finalContextualDefaultId);
            }
            try {
                for (var out : er.getOutputs()) {
                    if (isOutputDefaultMatch(out, er, hasQuery, searchBoxValue)) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {}
            return false;
        }

        private static boolean isOutputDefaultMatch(EmiStack out, EmiRecipe er, boolean hasQuery, ParsedQuery parsedQuery) {
            if (!matchesDefault(out, er)) return false;
            if (!hasQuery || parsedQuery == null) return true;
            return matchesParsedQuery(out, parsedQuery);
        }

        private static boolean isOutputDefaultMatch(EmiStack out, EmiRecipe er, boolean hasQuery, String searchBoxValue) {
            if (!matchesDefault(out, er)) return false;
            String q = searchBoxValue != null ? searchBoxValue.trim().toLowerCase(Locale.ROOT) : "";
            if (q.isEmpty()) return true;
            return matchesQueryString(out, q);
        }

        private static boolean matchesDefault(EmiStack out, EmiRecipe er) {
            EmiRecipe def = BoM.getRecipe(out);
            return (def != null && (def.equals(er) || (def.getId() != null && def.getId().equals(er.getId()))))
                    || BoM.isDefaultRecipe(out, er);
        }

        private static boolean matchesParsedQuery(EmiStack out, ParsedQuery parsedQuery) {
            String outName = out.getName() != null ? out.getName().getString().toLowerCase(Locale.ROOT) : "";
            String outId = out.getId() != null ? out.getId().toString().toLowerCase(Locale.ROOT) : "";
            String outPath = out.getId() != null ? out.getId().getPath().toLowerCase(Locale.ROOT) : "";
            for (var group : parsedQuery.orGroups()) {
                if (matchesAnyTerm(group.terms(), outName, outId, outPath)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean matchesAnyTerm(List<QueryTerm> terms, String outName, String outId, String outPath) {
            for (var term : terms) {
                if (term.negated()) continue;
                String t = term.text();
                if (outName.contains(t) || outId.contains(t) || outPath.contains(t)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean matchesQueryString(EmiStack out, String query) {
            String outName = out.getName() != null ? out.getName().getString().toLowerCase(Locale.ROOT) : "";
            String outId = out.getId() != null ? out.getId().toString().toLowerCase(Locale.ROOT) : "";
            String outPath = out.getId() != null ? out.getId().getPath().toLowerCase(Locale.ROOT) : "";
            return outName.contains(query) || outId.contains(query) || outPath.contains(query);
        }
    }

    public static final class Stacks {

        private static final java.util.Map<ResourceLocation, EmiStack> ITEM_EMI_CACHE = new java.util.concurrent.ConcurrentHashMap<>();
        private static final java.util.Map<ResourceLocation, EmiStack> FLUID_EMI_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

        private Stacks() {}

        public static EmiStack toEmiStack(ApiModelRecipe.Stack ingredient) {
            if (ingredient == null || ingredient.getId() == null) return EmiStack.EMPTY;
            ResourceLocation id = ingredient.getId();
            if (ingredient.isFluid()) {
                EmiStack cached = FLUID_EMI_CACHE.get(id);
                if (cached != null) return cached;
                var fluid = ForgeRegistries.FLUIDS.getValue(id);
                if (fluid == null || fluid == net.minecraft.world.level.material.Fluids.EMPTY) {
                    String path = id.getPath();
                    for (String ns : new String[]{"gtceu", "start_core", "gtceu_start"}) {
                        var alt = ForgeRegistries.FLUIDS.getValue(ResourceLocation.tryParse(ns + ":" + path));
                        if (alt != null && alt != net.minecraft.world.level.material.Fluids.EMPTY) {
                            fluid = alt;
                            break;
                        }
                    }
                }
                if (fluid != null && fluid != net.minecraft.world.level.material.Fluids.EMPTY) {
                    EmiStack stack = EmiStack.of(fluid, Math.max(1, (long) ingredient.getAmount()));
                    FLUID_EMI_CACHE.put(id, stack);
                    return stack;
                }
            } else {
                try {
                    if (ingredient.isStressUnit()) {
                        var cogItem = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("create:cogwheel"));
                        if (cogItem != null && cogItem != Items.AIR) {
                            return EmiStack.of(cogItem, 1);
                        }
                    }
                    EmiStack cached = ITEM_EMI_CACHE.get(id);
                    if (cached != null) return cached;
                    var item = ForgeRegistries.ITEMS.getValue(id);
                    if (item != null && item != Items.AIR) {
                        EmiStack stack = EmiStack.of(item, Math.max(1, (long) Math.round(ingredient.getAmount())));
                        ITEM_EMI_CACHE.put(id, stack);
                        return stack;
                    }
                } catch (Throwable ignored) {}
            }
            return EmiStack.EMPTY;
        }
    }

    /**
     * Deterministic runtime detector for multi-step / layered recipes.
     * Dispatches to registered {@link ApiMods.Adapter} instances using official mod APIs and runtime reflection.
     */
    public static final class StepDetector {

        private StepDetector() {}

        /**
         * Attempts to detect if the recipe is an official multi-step / progressive recipe via backend mod APIs.
         * Returns a bonded {@link ApiModelRecipe.CompoundBuilder.CompoundCluster} if confirmed, or {@code null} otherwise.
         */
        public static ApiModelRecipe.CompoundBuilder.CompoundCluster tryDetectAndBuild(
                Object recipeObj,
                ResourceLocation preferredWorkstation,
                double startX,
                double startY
        ) {
            if (!(recipeObj instanceof EmiRecipe recipe)) return null;
            return tryDetectAndBuild(recipe, preferredWorkstation, startX, startY);
        }

        public static ApiModelRecipe.CompoundBuilder.CompoundCluster tryDetectAndBuild(
                EmiRecipe recipe,
                ResourceLocation preferredWorkstation,
                double startX,
                double startY
        ) {
            if (recipe == null) return null;

            Object backing = IntegrationEmiConverter.unwrapBackingRecipe(recipe);
            ResourceLocation catId = recipe.getCategory() != null ? recipe.getCategory().getId() : null;

            for (ApiMods.Adapter adapter : ApiMods.getAdapters()) {
                if (adapter.isLoaded() && (catId == null || adapter.handlesCategory(catId))) {
                    ApiModelRecipe.CompoundBuilder.CompoundCluster cluster = adapter.buildCompoundRecipe(
                            recipe, backing, preferredWorkstation, startX, startY
                    );
                    if (cluster != null && !cluster.nodes().isEmpty()) {
                        return cluster;
                    }
                }
            }

            return null;
        }
    }

    /**
     * Lightweight in-memory WidgetHolder implementation for rendering floating EMI recipe previews.
     * Supports rendering interactive tooltips on hover and ingredient querying.
     */
    public static class PreviewWidget implements WidgetHolder {
        private final int width;
        private final int height;
        private final List<Widget> widgets = new ArrayList<>();

        public PreviewWidget(int width, int height) {
            this.width = Math.max(1, width);
            this.height = Math.max(1, height);
        }

        @Override
        public int getWidth() {
            return width;
        }

        @Override
        public int getHeight() {
            return height;
        }

        @Override
        public <T extends Widget> T add(T widget) {
            if (widget != null) {
                widgets.add(widget);
            }
            return widget;
        }

        public List<Widget> getWidgets() {
            return Collections.unmodifiableList(widgets);
        }

        /**
         * Finds the hovered EMI ingredient stack under mouse cursor.
         */
        public EmiIngredient getHoveredIngredient(int originX, int originY, int mouseX, int mouseY) {
            int localMouseX = mouseX - originX;
            int localMouseY = mouseY - originY;

            for (int i = widgets.size() - 1; i >= 0; i--) {
                Widget widget = widgets.get(i);
                Bounds bounds = widget.getBounds();
                if (bounds == null || !bounds.contains(localMouseX, localMouseY)) {
                    continue;
                }
                if (widget instanceof SlotWidget slot) {
                    return slot.getStack();
                }
            }
            return null;
        }

        /**
         * Renders all captured EMI widgets at the specified screen position.
         */
        public void render(GuiGraphics graphics, int originX, int originY, int mouseX, int mouseY, float partialTick) {
            int localMouseX = mouseX - originX;
            int localMouseY = mouseY - originY;

            graphics.pose().pushPose();
            graphics.pose().translate(originX, originY, 0);

            for (Widget widget : widgets) {
                renderWidget(graphics, widget, localMouseX, localMouseY, partialTick);
            }

            graphics.pose().popPose();
        }

        private void renderWidget(GuiGraphics graphics, Widget widget, int localMouseX, int localMouseY, float partialTick) {
            try {
                widget.render(graphics, localMouseX, localMouseY, partialTick);
                Bounds bounds = widget.getBounds();
                if (widget instanceof SlotWidget && bounds != null && bounds.contains(localMouseX, localMouseY)) {
                    graphics.fill(bounds.x(), bounds.y(), bounds.x() + bounds.width(), bounds.y() + bounds.height(), 0x55FFFFFF);
                }
            } catch (Throwable ignored) {
                // Safeguard against third-party custom widget render anomalies
            }
        }

        /**
         * Renders tooltips for widgets under the mouse cursor.
         */
        public void renderTooltips(GuiGraphics graphics, Font font, int originX, int originY, int mouseX, int mouseY) {
            int sw = 800;
            int sh = 600;
            com.gtceu.calcboard.ClientGui.ViewportTransform transform = com.gtceu.calcboard.ClientGuiScreen.getCurrentTransform();
            if (transform != null && transform.isScaled()) {
                sw = transform.getVirtualWidth();
                sh = transform.getVirtualHeight();
            } else if (graphics != null) {
                sw = graphics.guiWidth();
                sh = graphics.guiHeight();
            }
            renderTooltips(graphics, font, originX, originY, mouseX, mouseY, sw, sh);
        }

        /**
         * Renders tooltips for widgets under the mouse cursor with virtual screen bounds.
         */
        public void renderTooltips(GuiGraphics graphics, Font font, int originX, int originY, int mouseX, int mouseY, int screenW, int screenH) {
            int localMouseX = mouseX - originX;
            int localMouseY = mouseY - originY;

            for (int i = widgets.size() - 1; i >= 0; i--) {
                Widget widget = widgets.get(i);
                Bounds bounds = widget.getBounds();
                if (bounds == null || !bounds.contains(localMouseX, localMouseY)) {
                    continue;
                }
                List<Component> tooltip = resolveWidgetTooltip(widget);
                if (!tooltip.isEmpty()) {
                    ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY, screenW, screenH);
                    return;
                }
            }
        }

        private List<Component> resolveWidgetTooltip(Widget widget) {
            if (!(widget instanceof SlotWidget slot)) {
                return Collections.emptyList();
            }
            EmiIngredient stack = slot.getStack();
            if (stack == null || stack.isEmpty()) {
                return Collections.emptyList();
            }
            List<EmiStack> emiStacks = stack.getEmiStacks();
            if (emiStacks == null || emiStacks.isEmpty()) {
                return Collections.emptyList();
            }
            return resolveEmiStackTooltip(emiStacks.get(0));
        }

        private List<Component> resolveEmiStackTooltip(EmiStack emiStack) {
            List<Component> tooltip = new ArrayList<>();
            resolveItemStackTooltip(emiStack, tooltip);
            if (!tooltip.isEmpty()) {
                return tooltip;
            }
            resolveEmiTextTooltip(emiStack, tooltip);
            if (!tooltip.isEmpty()) {
                return tooltip;
            }
            resolveFallbackTooltip(emiStack, tooltip);
            return tooltip;
        }

        private void resolveItemStackTooltip(EmiStack emiStack, List<Component> out) {
            ItemStack itemStack = emiStack.getItemStack();
            if (itemStack == null || itemStack.isEmpty()) {
                return;
            }
            var player = Minecraft.getInstance().player;
            var lines = itemStack.getTooltipLines(player, TooltipFlag.Default.NORMAL);
            if (lines != null && !lines.isEmpty()) {
                out.addAll(lines);
            }
        }

        private void resolveEmiTextTooltip(EmiStack emiStack, List<Component> out) {
            List<Component> text = emiStack.getTooltipText();
            if (text != null && !text.isEmpty()) {
                out.addAll(text);
            }
        }

        private void resolveFallbackTooltip(EmiStack emiStack, List<Component> out) {
            Component name = emiStack.getName();
            if (name != null) {
                out.add(name);
            }
            if (emiStack.getAmount() > 0) {
                out.add(Component.literal("§7" + emiStack.getAmount() + " mB"));
            }
        }
    }

    /**
     * Synthetic EMI recipe representing the full Multiblock Construction BOM.
     * Directly contains all unique items and blocks from the BOM table with exact quantities.
     */
    public static class PartsRecipe implements EmiRecipe {

        private final ResourceLocation id;
        private final List<EmiIngredient> inputs;
        private final List<EmiStack> outputs;
        private final String customName;

        public PartsRecipe(ResourceLocation id, String customName, List<EmiIngredient> inputs, List<EmiStack> outputs) {
            this.id = id;
            this.customName = customName;
            this.inputs = inputs != null ? inputs : List.of();
            this.outputs = outputs != null ? outputs : List.of();
        }

        /**
         * Creates the top-level Project BOM Root recipe containing all items and blocks from the BOM table.
         */
        public static PartsRecipe createProjectRootRecipe(ApiCatalogParts.Summary summary) {
            List<EmiIngredient> inputs = new ArrayList<>();
            List<EmiStack> projectOutputs = new ArrayList<>();

            if (summary != null) {
                for (ApiCatalogParts.Summary.BOMItemEntry item : summary.aggregatedItems()) {
                    ItemStack is = item.resolveItemStack();
                    if (!is.isEmpty()) {
                        inputs.add(EmiStack.of(is, item.totalAmount()));
                    }
                }

                ItemStack projectStack = new ItemStack(Items.COMPASS);
                projectStack.setHoverName(Component.literal("§6Factory Multiblock BOM (" + summary.totalMultiblockCount() + " Multiblocks, " + summary.totalUniqueItemTypes() + " Items)"));
                projectOutputs.add(EmiStack.of(projectStack, 1));
            }

            return new PartsRecipe(
                ResourceLocation.tryParse("gtcalcboard:factory_bom_project"),
                "Factory Multiblock BOM Project",
                inputs,
                projectOutputs
            );
        }

        @Override
        public EmiRecipeCategory getCategory() {
            return VanillaEmiRecipeCategories.CRAFTING;
        }

        @Override
        public @Nullable ResourceLocation getId() {
            return id;
        }

        @Override
        public List<EmiIngredient> getInputs() {
            return Collections.unmodifiableList(inputs);
        }

        @Override
        public List<EmiStack> getOutputs() {
            return Collections.unmodifiableList(outputs);
        }

        @Override
        public int getDisplayWidth() {
            return 160;
        }

        @Override
        public int getDisplayHeight() {
            return 120;
        }

        @Override
        public void addWidgets(WidgetHolder widgets) {
            int x = 0;
            int y = 0;
            for (EmiIngredient input : inputs) {
                widgets.addSlot(input, x, y);
                x += 18;
                if (x > 140) {
                    x = 0;
                    y += 18;
                }
            }
        }

        @Override
        public boolean supportsRecipeTree() {
            return true;
        }

        @Override
        public boolean hideCraftable() {
            return false;
        }

        @Override
        public @Nullable Recipe<?> getBackingRecipe() {
            return null;
        }
    }

    public static final class FavoritesSpawner {

        private FavoritesSpawner() {}

        public static void spawnFavoriteNode(ClientGui.ScreenContext screen, EmiFavorite fav, double canvasX, double canvasY) {
            ApiModelNode node = resolveRecipeNode(fav);
            if (node == null) return;

            node.setPosX(canvasX);
            node.setPosY(canvasY);
            screen.addNode(node);
            screen.recordCommand(new ApiHistoryCommands.AddNodes(node, "Add from Favorites Dock"));

            String name = extractFavoriteName(fav);
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.recipe_added", name)));
            Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F)
            );

            screen.rebuildBoardWidgets();
            screen.markSummaryDirty();
        }

        public static void spawnRecipeNode(ClientGui.ScreenContext screen, EmiRecipe recipe, double canvasX, double canvasY) {
            ApiModelRecipe.CompoundBuilder.CompoundCluster cluster =
                    StepDetector.tryDetectAndBuild(recipe, null, canvasX, canvasY);
            if (cluster != null && !cluster.nodes().isEmpty()) {
                for (ApiModelNode n : cluster.nodes()) {
                    screen.addNode(n);
                }
                if (cluster.frame() != null) {
                    screen.getGraph().addFrame(cluster.frame());
                }
                for (ApiModelGraph.ConnectionEdge edge : cluster.internalEdges()) {
                    screen.getGraph().addConnection(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex());
                }
                String name = extractRecipeDisplayName(recipe);
                ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.recipe_added", name)));
                Minecraft.getInstance().getSoundManager().play(
                    SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F)
                );
                screen.rebuildBoardWidgets();
                screen.markSummaryDirty();
                return;
            }

            ApiModelNode node = IntegrationEmiConverter.convert(recipe);
            if (node == null) return;

            node.setPosX(canvasX);
            node.setPosY(canvasY);
            screen.addNode(node);
            screen.recordCommand(new ApiHistoryCommands.AddNodes(node, "Add from Favorites Flyout"));

            String name = extractRecipeDisplayName(recipe);
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.recipe_added", name)));
            Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F)
            );

            screen.rebuildBoardWidgets();
            screen.markSummaryDirty();
        }

        public static ApiModelNode resolveRecipeNode(EmiFavorite fav) {
            if (fav.getRecipe() != null) {
                return IntegrationEmiConverter.convert(fav.getRecipe());
            }

            ApiModelNode fromStacks = resolveRecipeNodeFromStacks(fav);
            if (fromStacks != null) {
                return fromStacks;
            }

            return createFallbackNode(fav);
        }

        private static ApiModelNode resolveRecipeNodeFromStacks(EmiFavorite fav) {
            if (fav.getEmiStacks().isEmpty()) return null;
            var rm = EmiApi.getRecipeManager();
            if (rm == null) return null;

            for (var stack : fav.getEmiStacks()) {
                ApiModelNode node = resolveNodeFromSingleStack(rm, stack);
                if (node != null) return node;
            }
            return null;
        }

        private static ApiModelNode resolveNodeFromSingleStack(EmiRecipeManager rm, EmiStack stack) {
            try {
                EmiRecipe def = BoM.getRecipe(stack);
                if (def != null) {
                    ApiModelNode node = IntegrationEmiConverter.convert(def);
                    if (node != null) return node;
                }
            } catch (Throwable ignored) {}

            var outRecipes = rm.getRecipesByOutput(stack);
            if (outRecipes == null || outRecipes.isEmpty()) return null;
            return IntegrationEmiConverter.convert(outRecipes.get(0));
        }

        private static ApiModelNode createFallbackNode(EmiFavorite fav) {
            String name = extractFavoriteName(fav);
            ApiModelNode fallback = new ApiModelNode(UUID.randomUUID().toString(), name, 20.0, 100.0, ApiModelTypes.Voltage.ULV);
            if (fav.getEmiStacks().isEmpty()) return fallback;

            var stack = fav.getEmiStacks().get(0);
            if (stack.getItemStack() != null && !stack.getItemStack().isEmpty()) {
                var item = stack.getItemStack().getItem();
                var id = ForgeRegistries.ITEMS.getKey(item);
                if (id != null) {
                    fallback.getOutputs().add(ApiModelRecipe.Stack.item(id, name, 1.0));
                }
            }
            return fallback;
        }

        public static String extractFavoriteName(EmiFavorite fav) {
            if (fav.getRecipe() != null) {
                return extractRecipeDisplayName(fav.getRecipe());
            }
            if (!fav.getEmiStacks().isEmpty()) {
                return fav.getEmiStacks().get(0).getName().getString();
            }
            return "Favorite";
        }

        public static String extractRecipeDisplayName(EmiRecipe recipe) {
            if (!recipe.getOutputs().isEmpty()) {
                var stacks = recipe.getOutputs().get(0).getEmiStacks();
                if (!stacks.isEmpty()) return stacks.get(0).getName().getString();
            }
            if (recipe.getId() != null) {
                String path = recipe.getId().getPath();
                if (path.contains("/")) path = path.substring(path.lastIndexOf('/') + 1);
                return path;
            }
            return "Recipe";
        }
    }

    public static final class Details {

        private Details() {}

        public static IntegrationEmiConverter.RecipeDetails extractRecipeDetails(EmiRecipe recipe, ResourceLocation preferredWorkstation) {
            IntegrationEmiConverter.RecipeDetails details = new IntegrationEmiConverter.RecipeDetails();
            try {
                Object backing = unwrapBackingRecipe(recipe);
                ResourceLocation catId = recipe.getCategory() != null ? recipe.getCategory().getId() : null;

                if (preferredWorkstation != null && "gtceu".equals(preferredWorkstation.getNamespace())) {
                    ApiMods.Adapter gtAdapter = ApiMods.getAdapterForModId("gtceu");
                    if (gtAdapter != null && gtAdapter.adaptRecipeDetails(recipe, backing, details)) {
                        return details;
                    }
                } else if (preferredWorkstation != null && "systeams".equals(preferredWorkstation.getNamespace())) {
                    if (CompatSteam.adaptBoilerRecipe(backing, details, catId)) {
                        return details;
                    }
                }

                ApiMods.Adapter adapter = ApiMods.getAdapterForCategory(catId);
                boolean handled = adapter.adaptRecipeDetails(recipe, backing, details);

                if (!handled && backing != null) {
                    if (CompatGregtechRecipes.Handler.isGTRecipe(backing)) {
                        CompatGregtechRecipes.Handler.extractGTRecipeDetails(backing, details);
                    } else {
                        handled = tryLoadedAdapters(recipe, backing, details, adapter);
                        if (!handled && backing instanceof AbstractCookingRecipe acr) {
                            details.durationTicks = acr.getCookingTime();
                        }
                    }
                }
            } catch (Throwable ignored) {}

            if (!details.isGenerator && recipe.getCategory() != null && recipe.getCategory().getId() != null) {
                details.isGenerator = isGeneratorCategory(recipe.getCategory().getId());
            }

            return details;
        }

        private static boolean tryLoadedAdapters(EmiRecipe recipe, Object backing, IntegrationEmiConverter.RecipeDetails details, ApiMods.Adapter exclude) {
            for (ApiMods.Adapter a : ApiMods.getAllLoadedAdapters()) {
                if (a != exclude && a.adaptRecipeDetails(recipe, backing, details)) {
                    return true;
                }
            }
            return false;
        }

        private static final java.util.Set<String> GENERATOR_CATEGORY_PATHS = java.util.Set.of(
                "generator", "combustion_generator", "semi_fluid_generator",
                "gas_turbine", "steam_turbine", "plasma_generator"
        );

        public static boolean isGeneratorCategory(ResourceLocation catId) {
            String catPath = catId.getPath().toLowerCase();
            String catNs = catId.getNamespace().toLowerCase();
            boolean isDynamoOrTurbine = catPath.startsWith("dynamo") || catPath.endsWith("dynamo")
                    || catPath.startsWith("turbine") || catPath.endsWith("turbine")
                    || catPath.endsWith("_generator") || GENERATOR_CATEGORY_PATHS.contains(catPath);
            boolean isThermalFuel = ("thermal".equals(catNs) || "thermal_expansion".equals(catNs) || "systeams".equals(catNs))
                    && (catPath.endsWith("fuel") || catPath.endsWith("fuels"));
            return isDynamoOrTurbine || isThermalFuel;
        }

        public static Object unwrapBackingRecipe(EmiRecipe recipe) {
            if (recipe == null) return null;
            Object backing = recipe.getBackingRecipe();
            if (backing != null) {
                return unwrapInnerRecipe(backing);
            }

            Object unwrapped = scanFieldsForRecipe(recipe);
            if (unwrapped != null) {
                return unwrapped;
            }

            return lookupRecipeFromRecipeManager(recipe);
        }

        private static Object scanFieldsForRecipe(EmiRecipe recipe) {
            Class<?> cur = recipe.getClass();
            while (cur != null && cur != Object.class) {
                Object res = scanFieldNames(recipe, cur);
                if (res != null) return res;
                res = scanMethodNames(recipe, cur);
                if (res != null) return res;
                res = scanDeclaredFields(recipe, cur);
                if (res != null) return res;
                cur = cur.getSuperclass();
            }
            return null;
        }

        private static Object scanFieldNames(EmiRecipe recipe, Class<?> cur) {
            String[] names = {"recipe", "gtRecipe", "backingRecipe", "originalRecipe", "target", "source", "value", "delegate"};
            for (String fName : names) {
                try {
                    Field f = cur.getDeclaredField(fName);
                    f.setAccessible(true);
                    Object res = f.get(recipe);
                    if (res != null && res != recipe) {
                        return unwrapInnerRecipe(res);
                    }
                } catch (Throwable ignored) {}
            }
            return null;
        }

        private static Object scanMethodNames(EmiRecipe recipe, Class<?> cur) {
            String[] names = {"getRecipe", "recipe", "getGTRecipe", "gtRecipe", "getOriginalRecipe", "originalRecipe", "getValue", "value"};
            for (String mName : names) {
                try {
                    Method m = cur.getDeclaredMethod(mName);
                    m.setAccessible(true);
                    Object res = m.invoke(recipe);
                    if (res != null && res != recipe) {
                        return unwrapInnerRecipe(res);
                    }
                } catch (Throwable ignored) {}
            }
            return null;
        }

        private static Object scanDeclaredFields(EmiRecipe recipe, Class<?> cur) {
            for (Field f : cur.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(recipe);
                    if (val != null && val != recipe && val instanceof Recipe<?>) {
                        return unwrapInnerRecipe(val);
                    }
                } catch (Throwable ignored) {}
            }
            return null;
        }

        private static Object lookupRecipeFromRecipeManager(EmiRecipe recipe) {
            ResourceLocation id = recipe.getId();
            if (id == null) return null;

            try {
                Minecraft mc = Minecraft.getInstance();
                if (mc == null || mc.level == null) return null;
                RecipeManager rm = mc.level.getRecipeManager();
                if (rm == null) return null;

                var direct = rm.byKey(id);
                if (direct.isPresent()) {
                    return unwrapInnerRecipe(direct.get());
                }

                String path = id.getPath();
                if (path.contains("automatic_packing/")) {
                    String stripped = path.replace("automatic_packing/", "");
                    ResourceLocation cleanId = ResourceLocation.tryParse(id.getNamespace() + ":" + stripped);
                    if (cleanId != null) {
                        var cleanRecipe = rm.byKey(cleanId);
                        if (cleanRecipe.isPresent()) {
                            return unwrapInnerRecipe(cleanRecipe.get());
                        }
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }

        public static Object unwrapInnerRecipe(Object obj) {
            if (obj == null) return null;
            Object cur = obj;
            for (int i = 0; i < 3; i++) {
                boolean unwrapped = false;
                Class<?> cl = cur.getClass();
                for (String mName : new String[]{"getRecipe", "value", "recipe"}) {
                    try {
                        Method m = cl.getMethod(mName);
                        Object next = m.invoke(cur);
                        if (next != null && next != cur) {
                            cur = next;
                            unwrapped = true;
                            break;
                        }
                    } catch (Throwable ignored) {}
                }
                if (!unwrapped) break;
            }
            return cur;
        }
    }

    public static final class Chances {

        private Chances() {}

        public record SlotChance(ResourceLocation id, double chance, double tierChanceBoost) {}

        public static void applySlotChance(ApiModelRecipe.Stack stack, int index, List<SlotChance> chances, boolean[] used) {
            if (stack == null || stack.getId() == null) return;
            ResourceLocation id = stack.getId();
            if (index < chances.size() && !used[index] && id.equals(chances.get(index).id())) {
                stack.setChance(chances.get(index).chance());
                stack.setTierChanceBoost(chances.get(index).tierChanceBoost());
                used[index] = true;
                return;
            }
            for (int j = 0; j < chances.size(); j++) {
                if (used[j] || !id.equals(chances.get(j).id())) continue;
                stack.setChance(chances.get(j).chance());
                stack.setTierChanceBoost(chances.get(j).tierChanceBoost());
                used[j] = true;
                return;
            }
        }

        public static List<SlotChance> extractSlotChances(EmiRecipe recipe, boolean isInput) {
            List<SlotChance> list = new ArrayList<>();
            if (recipe == null) return list;
            Object backing = IntegrationEmiConverter.unwrapBackingRecipe(recipe);
            if (backing == null) backing = recipe.getBackingRecipe();
            if (backing == null) return list;

            String key = isInput ? "inputs" : "outputs";

            if (ApiUtil.ModCompat.isGTLoaded() && com.gtceu.calcboard.CompatGregtechRecipes.Handler.isGTRecipe(backing)) {
                List<SlotChance> gtChances = extractGTRecipeSlotChances(backing, key);
                if (!gtChances.isEmpty()) return gtChances;
            }

            if (!isInput) {
                List<SlotChance> createChances = extractCreateRollableChances(backing);
                if (!createChances.isEmpty()) return createChances;
            }

            if (ApiUtil.ModCompat.isGTLoaded() && backing.getClass().getName().contains("GTRecipe")) {
                list.addAll(extractGTFallbackSlotChances(backing, key));
            }
            return list;
        }

        private static List<SlotChance> extractGTRecipeSlotChances(Object backing, String key) {
            List<SlotChance> list = new ArrayList<>();
            List<ApiModelRecipe.Stack> gtStacks = com.gtceu.calcboard.CompatGregtechRecipes.Handler.extractGTRecipeContents(backing, key);
            if (gtStacks != null && !gtStacks.isEmpty()) {
                for (ApiModelRecipe.Stack is : gtStacks) {
                    if (is != null && is.getId() != null) {
                        list.add(new SlotChance(is.getId(), is.getChance(), is.getTierChanceBoost()));
                    }
                }
            }
            String tickKey = "inputs".equalsIgnoreCase(key) ? "tickInputs" : "tickOutputs";
            List<ApiModelRecipe.Stack> gtTickStacks = com.gtceu.calcboard.CompatGregtechRecipes.Handler.extractGTRecipeContents(backing, tickKey);
            if (gtTickStacks != null && !gtTickStacks.isEmpty()) {
                for (ApiModelRecipe.Stack is : gtTickStacks) {
                    if (is != null && is.getId() != null) {
                        list.add(new SlotChance(is.getId(), is.getChance(), is.getTierChanceBoost()));
                    }
                }
            }
            return list;
        }

        private static List<SlotChance> extractCreateRollableChances(Object backing) {
            List<SlotChance> list = new ArrayList<>();
            try {
                Method m = backing.getClass().getMethod("getRollableResults");
                Object res = m.invoke(backing);
                if (!(res instanceof List<?> rollableList)) return list;
                for (Object po : rollableList) {
                    SlotChance sc = parseCreateRollableSlot(po);
                    if (sc != null) list.add(sc);
                }
            } catch (Throwable ignored) {}
            return list;
        }

        private static SlotChance parseCreateRollableSlot(Object po) {
            if (po == null) return null;
            try {
                Method getStackM = po.getClass().getMethod("getStack");
                Method getChanceM = po.getClass().getMethod("getChance");
                Object stackObj = getStackM.invoke(po);
                Object chanceObj = getChanceM.invoke(po);
                if (stackObj instanceof net.minecraft.world.item.ItemStack is && chanceObj instanceof Number n) {
                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(is.getItem());
                    if (id != null) {
                        double ch = Math.max(0.0, Math.min(1.0, n.doubleValue()));
                        return new SlotChance(id, ch, 0.0);
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static List<SlotChance> extractGTFallbackSlotChances(Object backing, String key) {
            List<SlotChance> list = new ArrayList<>();
            try {
                Field slotsField = getGTField(backing, key);
                if (slotsField == null) return list;
                Object slotsObj = slotsField.get(backing);
                if (!(slotsObj instanceof Map<?, ?> slotMap)) return list;
                for (Object listObj : slotMap.values()) {
                    if (listObj instanceof List<?> contentList) {
                        parseGTContentList(contentList, list);
                    }
                }
            } catch (Throwable ignored) {}
            return list;
        }

        private static Field getGTField(Object backing, String name) {
            try {
                return backing.getClass().getField(name);
            } catch (Throwable ignored) {
                try {
                    Field f = backing.getClass().getDeclaredField(name);
                    f.setAccessible(true);
                    return f;
                } catch (Throwable ignored2) {
                    return null;
                }
            }
        }

        private static void parseGTContentList(List<?> contentList, List<SlotChance> target) {
            for (Object contentObj : contentList) {
                SlotChance sc = parseGTContentSlot(contentObj);
                if (sc != null) target.add(sc);
            }
        }

        private static SlotChance parseGTContentSlot(Object contentObj) {
            if (contentObj == null) return null;
            double chance = extractGTContentChance(contentObj);
            double boost = extractGTContentBoost(contentObj);
            ResourceLocation resId = extractContentResourceId(contentObj);
            return resId != null ? new SlotChance(resId, chance, boost) : null;
        }

        private static double extractGTContentChance(Object contentObj) {
            double chance = 1.0;
            try {
                Field f = contentObj.getClass().getField("chance");
                Object v = f.get(contentObj);
                if (v instanceof Number n) chance = n.doubleValue();
            } catch (Throwable ignored) {
                chance = invokeChanceMethod(contentObj);
            }
            if (chance > 1.0) chance = chance / 10000.0;
            return Math.max(0.0, Math.min(1.0, chance));
        }

        private static double invokeChanceMethod(Object contentObj) {
            for (String mName : new String[]{"chance", "getChance"}) {
                try {
                    Method m = contentObj.getClass().getMethod(mName);
                    Object v = m.invoke(contentObj);
                    if (v instanceof Number n) return n.doubleValue();
                } catch (Throwable ignored) {}
            }
            return 1.0;
        }

        private static double extractGTContentBoost(Object contentObj) {
            double boost = 0.0;
            try {
                Field f = contentObj.getClass().getField("tierChanceBoost");
                Object v = f.get(contentObj);
                if (v instanceof Number n) boost = n.doubleValue();
            } catch (Throwable ignored) {
                boost = invokeBoostMethod(contentObj);
            }
            if (Math.abs(boost) > 1.0) boost = boost / 10000.0;
            return boost;
        }

        private static double invokeBoostMethod(Object contentObj) {
            for (String mName : new String[]{"tierChanceBoost", "getTierChanceBoost"}) {
                try {
                    Method m = contentObj.getClass().getMethod(mName);
                    Object v = m.invoke(contentObj);
                    if (v instanceof Number n) return n.doubleValue();
                } catch (Throwable ignored) {}
            }
            return 0.0;
        }

        private static ResourceLocation extractContentResourceId(Object contentObj) {
            if (contentObj == null) return null;
            try {
                Object inner = contentObj;
                for (int depth = 0; depth < 5 && inner != null; depth++) {
                    ResourceLocation direct = resolveDirectResourceId(inner);
                    if (direct != null) return direct;

                    if (inner instanceof List<?> list && !list.isEmpty()) {
                        inner = list.get(0);
                        continue;
                    }

                    Object next = probeMethods(inner);
                    if (next == null) {
                        next = probeFields(inner);
                    }
                    if (next == null || next == inner) break;
                    inner = next;
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static ResourceLocation resolveDirectResourceId(Object inner) {
            if (inner instanceof net.minecraft.world.item.ItemStack is) {
                return is.isEmpty() ? null : ForgeRegistries.ITEMS.getKey(is.getItem());
            }
            if (inner instanceof net.minecraft.world.item.Item it) {
                return ForgeRegistries.ITEMS.getKey(it);
            }
            if (inner instanceof net.minecraft.world.item.crafting.Ingredient ing) {
                net.minecraft.world.item.ItemStack[] items = ing.getItems();
                if (items != null && items.length > 0 && !items[0].isEmpty()) {
                    return ForgeRegistries.ITEMS.getKey(items[0].getItem());
                }
            }
            if (inner instanceof Fluid fl) {
                return ForgeRegistries.FLUIDS.getKey(fl);
            }
            if (inner instanceof net.minecraft.world.item.ItemStack[] arr) {
                if (arr.length > 0 && !arr[0].isEmpty()) {
                    return ForgeRegistries.ITEMS.getKey(arr[0].getItem());
                }
            }
            if (inner.getClass().getName().contains("FluidStack")) {
                try {
                    Method gm = inner.getClass().getMethod("getFluid");
                    Object flObj = gm.invoke(inner);
                    if (flObj instanceof Fluid fl) {
                        return ForgeRegistries.FLUIDS.getKey(fl);
                    }
                } catch (Throwable ignored) {}
            }
            return null;
        }

        private static Object probeMethods(Object inner) {
            String[] methodNames = {"content", "getContent", "getInner", "getStack", "getItems", "getMatchingStacks", "getItemStack", "getFluid", "getRawFluid", "getIngredient", "inner"};
            for (String mName : methodNames) {
                try {
                    Method m = inner.getClass().getMethod(mName);
                    Object next = m.invoke(inner);
                    if (next != null && next != inner) return next;
                } catch (Throwable ignored) {}
            }
            return null;
        }

        private static Object probeFields(Object inner) {
            String[] fieldNames = {"content", "inner", "stack", "itemStack", "ingredient", "fluid"};
            for (String fName : fieldNames) {
                try {
                    Field f = getGTField(inner, fName);
                    if (f != null) {
                        Object next = f.get(inner);
                        if (next != null && next != inner) return next;
                    }
                } catch (Throwable ignored) {}
            }
            return null;
        }
    }

    /**
     * Isolated indexing implementation for EMI recipes.
     * Only loaded when EMI is present to prevent NoClassDefFoundError.
     */
    public static final class Indexer {

        private record StackSearchData(String name, String searchText) {}
        private static final Map<ResourceLocation, String> STACK_NAME_CACHE = new ConcurrentHashMap<>(4096);
        private static final Map<ResourceLocation, StackSearchData> STACK_DATA_CACHE = new ConcurrentHashMap<>(4096);
        private static final Map<EmiRecipeCategory, String> CATEGORY_WS_TEXT_CACHE = new ConcurrentHashMap<>();
        private static final Map<EmiRecipeCategory, String> CATEGORY_NAME_CACHE = new ConcurrentHashMap<>();

        private Indexer() {}

        public static ApiModelRecipe.Searchable buildIndex(Object recipe) {
            if (!(recipe instanceof EmiRecipe er)) return null;

            String displayName = extractDisplayName(er);
            String modId = "";
            String categoryId = "";
            String categoryName = "";

            ResourceLocation recipeId = er.getId();
            if (recipeId != null) {
                modId = recipeId.getNamespace().toLowerCase(Locale.ROOT).intern();
            }

            EmiRecipeCategory cat = er.getCategory();
            if (cat != null) {
                if (cat.getId() != null) {
                    categoryId = cat.getId().getPath().toLowerCase(Locale.ROOT).intern();
                    if (modId.isEmpty()) {
                        modId = cat.getId().getNamespace().toLowerCase(Locale.ROOT).intern();
                    }
                }
                categoryName = CATEGORY_NAME_CACHE.computeIfAbsent(cat, c -> {
                    try {
                        Component catComp = c.getName();
                        if (catComp != null) {
                            return catComp.getString().intern();
                        }
                    } catch (Throwable ignored) {}
                    return "";
                });
            }

            StringBuilder inSb = new StringBuilder();
            StringBuilder outSb = new StringBuilder();
            List<ResourceLocation> inputIds = new ArrayList<>();
            List<ResourceLocation> outputIds = new ArrayList<>();
            List<String> inputNames = new ArrayList<>();
            List<String> outputNames = new ArrayList<>();

            if (er.getOutputs() != null) {
                for (EmiStack out : er.getOutputs()) {
                    indexStackCompact(out, outSb, outputIds, outputNames);
                }
            }

            if (er.getInputs() != null) {
                for (EmiIngredient in : er.getInputs()) {
                    indexIngredient(in, inSb, inputIds, inputNames);
                }
            }

            if (cat != null && cat.getId() != null && com.gtceu.calcboard.ApiUtil.ModCompat.isCreateFamilyNamespace(cat.getId().getNamespace())) {
                inSb.append(" create:stress_units stress_units stress units su kinetic 스트레스");
                inputNames.add("stress units");
                inputNames.add("Stress Units");
                inputIds.add(ResourceLocation.tryParse("create:stress_units"));
            }

            if (cat != null && cat.getId() != null && com.gtceu.calcboard.Compat.Categories.isGeneratorOrBoilerCategory(cat.getId())) {
                indexGeneratorDetails(er, inSb, outSb, inputIds, outputIds, inputNames, outputNames);
            }

            String wsText = (cat != null) ? getCategoryWorkstationText(cat) : "";
            if (!wsText.isEmpty()) {
                inSb.append(wsText);
            }

            ResourceLocation[] inArr = inputIds.isEmpty() ? null : inputIds.toArray(new ResourceLocation[0]);
            ResourceLocation[] outArr = outputIds.isEmpty() ? null : outputIds.toArray(new ResourceLocation[0]);
            String[] inNamesArr = inputNames.isEmpty() ? null : inputNames.toArray(new String[0]);
            String[] outNamesArr = outputNames.isEmpty() ? null : outputNames.toArray(new String[0]);

            ResourceLocation catResId = (cat != null) ? cat.getId() : null;
            boolean isSupported = com.gtceu.calcboard.ApiMods.isCategorySupported(catResId);
            if (!isSupported && modId != null && !modId.isEmpty()) {
                isSupported = com.gtceu.calcboard.ApiMods.isRecipeSupported(modId, catResId);
            }

            return new ApiModelRecipe.Searchable(
                    er,
                    recipeId,
                    displayName,
                    modId,
                    categoryId,
                    categoryName,
                    inSb.toString().trim(),
                    outSb.toString().trim(),
                    inArr,
                    outArr,
                    inNamesArr,
                    outNamesArr,
                    isSupported,
                    wsText.trim()
            );
        }

        private static String getCategoryWorkstationText(EmiRecipeCategory cat) {
            if (cat == null) return "";
            return CATEGORY_WS_TEXT_CACHE.computeIfAbsent(cat, c -> {
                StringBuilder sb = new StringBuilder();
                try {
                    var rm = dev.emi.emi.api.EmiApi.getRecipeManager();
                    if (rm == null) return "";
                    var workstations = rm.getWorkstations(c);
                    if (workstations == null) return "";
                    for (EmiIngredient wsIng : workstations) {
                        indexWorkstationIngredient(wsIng, sb);
                    }
                } catch (Throwable ignored) {}
                return sb.toString();
            });
        }

        private static void indexWorkstationIngredient(EmiIngredient wsIng, StringBuilder sb) {
            if (wsIng == null || wsIng.getEmiStacks() == null) return;
            for (EmiStack wsStack : wsIng.getEmiStacks()) {
                indexWorkstationStack(wsStack, sb);
            }
        }

        private static void indexWorkstationStack(EmiStack wsStack, StringBuilder sb) {
            if (wsStack == null) return;
            if (wsStack.getId() != null) {
                sb.append(' ').append(wsStack.getId().toString().toLowerCase(Locale.ROOT));
                sb.append(' ').append(wsStack.getId().getPath().toLowerCase(Locale.ROOT));
            }
            try {
                if (wsStack.getName() != null) {
                    sb.append(' ').append(wsStack.getName().getString().toLowerCase(Locale.ROOT));
                }
            } catch (Throwable ignored) {}
        }

        private static void indexIngredient(
                EmiIngredient in,
                StringBuilder inSb,
                List<ResourceLocation> inputIds,
                List<String> inputNames
        ) {
            if (in == null || in.getEmiStacks() == null) return;
            for (EmiStack stack : in.getEmiStacks()) {
                indexStackCompact(stack, inSb, inputIds, inputNames);
            }
        }

        private static void indexGeneratorDetails(
                EmiRecipe er,
                StringBuilder inSb,
                StringBuilder outSb,
                List<ResourceLocation> inputIds,
                List<ResourceLocation> outputIds,
                List<String> inputNames,
                List<String> outputNames
        ) {
            try {
                IntegrationEmiConverter.RecipeDetails details = IntegrationEmiConverter.extractRecipeDetails(er, null);
                if (details == null) return;
                if (details.overrideOutputs) {
                    for (var cos : details.customOutputs) {
                        indexIngredientStack(cos, outSb, outputIds, outputNames);
                    }
                }
                for (var ein : details.extraInputs) {
                    indexIngredientStack(ein, inSb, inputIds, inputNames);
                }
            } catch (Throwable ignored) {}
        }

        private static void indexIngredientStack(
                com.gtceu.calcboard.ApiModelRecipe.Stack stack,
                StringBuilder sb,
                List<ResourceLocation> ids,
                List<String> names
        ) {
            if (stack == null || stack.getId() == null) return;
            ids.add(stack.getId());
            if (stack.getDisplayName() != null) {
                names.add(stack.getDisplayName());
                sb.append(' ').append(stack.getDisplayName().toLowerCase(Locale.ROOT));
            }
            sb.append(' ').append(stack.getId().toString().toLowerCase(Locale.ROOT));
            sb.append(' ').append(stack.getId().getPath().toLowerCase(Locale.ROOT));
        }

        public static String getStackDisplayName(EmiStack stack) {
            if (stack == null) return "";
            ResourceLocation id = stack.getId();
            if (id == null) return "";
            return STACK_NAME_CACHE.computeIfAbsent(id, k -> {
                try {
                    Component comp = stack.getName();
                    if (comp != null) return comp.getString();
                } catch (Throwable ignored) {}
                return id.getPath();
            });
        }

        private static void indexStackCompact(EmiStack stack, StringBuilder sb, List<ResourceLocation> ids, List<String> names) {
            if (stack == null) return;
            ResourceLocation id = stack.getId();
            if (id == null) return;

            ids.add(id);
            StackSearchData data = STACK_DATA_CACHE.get(id);
            if (data == null) {
                String n = getStackDisplayName(stack);

                StringBuilder ssb = new StringBuilder();
                ssb.append(' ').append(id.toString().toLowerCase(Locale.ROOT));
                ssb.append(' ').append(id.getPath().toLowerCase(Locale.ROOT));
                if (com.gtceu.calcboard.Compat.Categories.isKineticUnitOrGear(id)) {
                    ssb.append(" su stress units kinetic 스트레스");
                }
                if (!n.isEmpty()) {
                    ssb.append(' ').append(n.toLowerCase(Locale.ROOT));
                }
                data = new StackSearchData(n, ssb.toString());
                STACK_DATA_CACHE.put(id, data);
            }

            sb.append(data.searchText());
            if (!data.name().isEmpty()) {
                names.add(data.name());
            }
        }

        private static String extractDisplayName(EmiRecipe recipe) {
            try {
                if (recipe.getOutputs() != null && !recipe.getOutputs().isEmpty()) {
                    var firstOut = recipe.getOutputs().get(0);
                    if (firstOut != null) {
                        String n = getStackDisplayName(firstOut);
                        if (!n.isEmpty()) return n;
                    }
                }
            } catch (Throwable ignored) {}
            if (recipe.getId() != null) {
                String path = recipe.getId().getPath();
                if (path.contains("/")) {
                    path = path.substring(path.lastIndexOf('/') + 1);
                }
                return com.gtceu.calcboard.ApiUtil.RecipeConversion.formatName(path);
            }
            return "Unknown Recipe";
        }

        public static void clearCaches() {
            STACK_NAME_CACHE.clear();
            STACK_DATA_CACHE.clear();
            CATEGORY_WS_TEXT_CACHE.clear();
            CATEGORY_NAME_CACHE.clear();
        }
    }
}
