package com.gtceu.calcboard;

import com.gtceu.calcboard.ClientSearch.ParsedQuery;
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
import java.util.function.Predicate;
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
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

/** EMI plugin entry, plus the EMI-only helpers. Only loaded when EMI is present. */
@EmiEntrypoint
public class ViewerEmi implements EmiPlugin {

    @Override
    public void register(EmiRegistry registry) {
        registry.addDragDropHandler(ClientGuiScreen.class, new DragDrop());
        if (ViewerEmiMenu.Types.BOARD_MENU.isPresent()) {
            try {
                registry.addRecipeHandler(ViewerEmiMenu.Types.BOARD_MENU.get(), new RecipeHandler());
            } catch (Throwable ignored) {}
        }
        CoreCatalogAddon.Catalog.getInstance().markDirty();
        ClientSearchDialog.invalidateCache();
    }

    /** Adds the recipe (or the multi-step cluster it starts) to the active page. */
    public static void addRecipeToBoard(EmiRecipe recipe) {
        if (recipe == null) return;
        double[] pos = ClientGuiScreen.getNextNodeCenterPosition();
        var cluster = StepDetector.tryDetectAndBuild(recipe, null, pos[0], pos[1]);
        if (cluster != null) {
            var graph = CoreStorage.getInstance().getActiveGraph();
            for (CoreModelNode n : cluster.nodes()) {
                ClientGuiActions.Provisioning.provision(n, CoreStorage.getInstance().getActivePage());
                graph.addNode(n);
            }
            if (cluster.frame() != null) graph.addFrame(cluster.frame());
            for (CoreModelGraph.ConnectionEdge edge : cluster.internalEdges()) {
                graph.addConnection(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex());
            }
        } else {
            Viewer.addNodeToActivePage(ViewerEmiConverter.convert(recipe), pos);
        }
        String name = recipe.getId() != null ? recipe.getId().getPath() : "Recipe";
        Viewer.announceRecipeAdded(name.substring(name.lastIndexOf('/') + 1), false);
    }

    private static void playPickupSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2F));
    }

    /** Dropping a Create kinetic source from EMI onto the board adds it as a generator. */
    public static class DragDrop implements EmiDragDropHandler<ClientGuiScreen> {
        @Override
        public boolean dropStack(ClientGuiScreen screen, EmiIngredient ingredient, int x, int y) {
            if (ingredient == null || ingredient.getEmiStacks().isEmpty() || screen == null) return false;
            ItemStack itemStack = ingredient.getEmiStacks().get(0).getItemStack();
            if (itemStack == null || itemStack.isEmpty()) return false;
            CoreModelNode node = CompatCreate.createKineticGeneratorNode(itemStack);
            if (node == null) return false;
            node.setPosX(screen.toCanvasX(x));
            node.setPosY(screen.toCanvasY(y));
            CoreStorage.getInstance().getActiveGraph().addNode(node);
            screen.rebuildWidgets();
            screen.markSummaryDirty();
            ClientGuiWidgets.Notice.show(Component.literal("§6⚙ ").append(Component.translatable("message.gtcalcboard.recipe_added", node.getName())));
            playPickupSound();
            return true;
        }
    }

    /** EMI's [+] button on recipes opened from the board adds the recipe to the board. */
    public static class RecipeHandler implements EmiRecipeHandler<ViewerEmiMenu> {
        @Override
        public EmiPlayerInventory getInventory(AbstractContainerScreen<ViewerEmiMenu> screen) {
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
        public boolean canCraft(EmiRecipe recipe, EmiCraftContext<ViewerEmiMenu> context) {
            return true;
        }

        @Override
        public boolean craft(EmiRecipe recipe, EmiCraftContext<ViewerEmiMenu> context) {
            addRecipeToBoard(recipe);
            return true;
        }

        @Override
        public List<ClientTooltipComponent> getTooltip(EmiRecipe recipe, EmiCraftContext<ViewerEmiMenu> context) {
            return List.of(
                ClientTooltipComponent.create(Component.translatable("gui.gtcalcboard.emi.add_button_title").getVisualOrderText()),
                ClientTooltipComponent.create(Component.translatable("gui.gtcalcboard.emi.add_button_desc1").getVisualOrderText())
            );
        }
    }

    /**
     * Runs indexing work only after EMI has finished baking its recipes, polling on a background thread
     * so Minecraft's own threads never wait.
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

        public static boolean isEmiRecipeBakingComplete() {
            try {
                if (!EmiReloadManager.isLoaded()) return false;
                EmiRecipeManager rm = EmiApi.getRecipeManager();
                return rm != null && rm.getRecipes() != null && !rm.getRecipes().isEmpty();
            } catch (Throwable ignored) {
                return false;
            }
        }

        /** Runs the action on a background thread now if EMI is ready, else once it is (the same action is queued once). */
        public static void runWhenEmiReady(Runnable action) {
            if (action == null) return;
            if (isEmiRecipeBakingComplete()) {
                CompletableFuture.runAsync(action, Util.backgroundExecutor());
                return;
            }
            if (!PENDING_ACTIONS.contains(action)) PENDING_ACTIONS.add(action);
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

        /** Polls every 250 ms for up to 60 s; gives up after 5 s outside a world. */
        private static void ensureWatcherRunning() {
            if (!WATCHER_RUNNING.compareAndSet(false, true)) return;
            AtomicInteger attempts = new AtomicInteger(0);
            CURRENT_POLL_TASK = getScheduler().scheduleAtFixedRate(() -> {
                try {
                    if (Minecraft.getInstance().level == null && attempts.incrementAndGet() > 20) {
                        reset();
                        return;
                    }
                    if (isEmiRecipeBakingComplete()) {
                        CalcBoard.LOGGER.info("[GTCalcBoard] [Lifecycle] EMI recipe baking verified complete. Dispatching deferred indexing actions ({} tasks)...",
                                PENDING_ACTIONS.size());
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
                    if (attempts.incrementAndGet() >= 240) {
                        CalcBoard.LOGGER.warn("[GTCalcBoard] [Lifecycle] EMI recipe baking wait timed out (60s). Discarding {} pending actions.", PENDING_ACTIONS.size());
                        reset();
                    }
                } catch (Throwable t) {
                    reset();
                }
            }, 100, 250, TimeUnit.MILLISECONDS);
        }
    }

    /** EMI's default recipes (the ones set in its recipe tree) for the search list. */
    public static final class Search {

        public static ResourceLocation resolveContextualDefaultRecipeId(CoreModelRecipe.Stack sourceStack, boolean targetIsFluid) {
            try {
                ResourceLocation id = sourceStack.getId();
                if (id == null) return null;
                EmiStack stack;
                if (targetIsFluid) {
                    var fluid = ForgeRegistries.FLUIDS.getValue(id);
                    if (fluid == null) return null;
                    stack = EmiStack.of(fluid);
                } else {
                    var item = ForgeRegistries.ITEMS.getValue(id);
                    if (item == null) return null;
                    stack = EmiStack.of(item);
                }
                var def = BoM.getRecipe(stack);
                return def != null ? def.getId() : null;
            } catch (Throwable ignored) {
                return null;
            }
        }

        /** Default for an output matching any positive term of the query. */
        public static boolean isDefaultRecipe(Object recipeObj, boolean hasContext, ResourceLocation finalContextualDefaultId, boolean hasQuery, ParsedQuery parsedQuery) {
            return isDefault(recipeObj, hasContext, finalContextualDefaultId, out -> !hasQuery || parsedQuery == null
                    || parsedQuery.orGroups().stream().anyMatch(group -> group.terms().stream().anyMatch(term -> !term.negated() && matches(out, term.text()))));
        }

        /** Default for an output matching the search box text. */
        public static boolean isDefaultRecipe(Object recipeObj, boolean hasContext, ResourceLocation finalContextualDefaultId, boolean hasQuery, String searchBoxValue) {
            String q = searchBoxValue != null ? searchBoxValue.trim().toLowerCase(Locale.ROOT) : "";
            return isDefault(recipeObj, hasContext, finalContextualDefaultId, out -> q.isEmpty() || matches(out, q));
        }

        private static boolean isDefault(Object recipeObj, boolean hasContext, ResourceLocation contextualDefaultId, Predicate<EmiStack> queryMatch) {
            if (!(recipeObj instanceof EmiRecipe er)) return false;
            if (hasContext && contextualDefaultId != null) return er.getId() != null && er.getId().equals(contextualDefaultId);
            try {
                for (EmiStack out : er.getOutputs()) {
                    EmiRecipe def = BoM.getRecipe(out);
                    boolean isDefault = (def != null && (def.equals(er) || (def.getId() != null && def.getId().equals(er.getId()))))
                            || BoM.isDefaultRecipe(out, er);
                    if (isDefault && queryMatch.test(out)) return true;
                }
            } catch (Throwable ignored) {}
            return false;
        }

        /** Name or ID contains the (lower-case) text. */
        private static boolean matches(EmiStack out, String text) {
            String name = out.getName() != null ? out.getName().getString().toLowerCase(Locale.ROOT) : "";
            String id = out.getId() != null ? out.getId().toString().toLowerCase(Locale.ROOT) : "";
            return name.contains(text) || id.contains(text);
        }
    }

    public static final class Stacks {

        private static final Map<ResourceLocation, EmiStack> ITEM_EMI_CACHE = new ConcurrentHashMap<>();
        private static final Map<ResourceLocation, EmiStack> FLUID_EMI_CACHE = new ConcurrentHashMap<>();

        /** EMI stack for a board stack; Create stress units show as a cogwheel. */
        public static EmiStack toEmiStack(CoreModelRecipe.Stack ingredient) {
            if (ingredient == null || ingredient.getId() == null) return EmiStack.EMPTY;
            ResourceLocation id = ingredient.getId();
            if (ingredient.isFluid()) {
                EmiStack cached = FLUID_EMI_CACHE.get(id);
                if (cached != null) return cached;
                // GregTech fluids may live under another namespace in some packs.
                Fluid fluid = ForgeRegistries.FLUIDS.getValue(id);
                for (String ns : new String[]{"gtceu", "start_core", "gtceu_start"}) {
                    if (fluid != null && fluid != Fluids.EMPTY) break;
                    fluid = ForgeRegistries.FLUIDS.getValue(ResourceLocation.tryParse(ns + ":" + id.getPath()));
                }
                if (fluid == null || fluid == Fluids.EMPTY) return EmiStack.EMPTY;
                EmiStack stack = EmiStack.of(fluid, Math.max(1, (long) ingredient.getAmount()));
                FLUID_EMI_CACHE.put(id, stack);
                return stack;
            }
            try {
                if (ingredient.isStressUnit()) {
                    var cogItem = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("create:cogwheel"));
                    if (cogItem != null && cogItem != Items.AIR) return EmiStack.of(cogItem, 1);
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
            return EmiStack.EMPTY;
        }
    }

    /** Multi-step recipes (Create sequenced assembly and the like), built by the mod adapter that knows them. */
    public static final class StepDetector {

        /** The cluster of nodes for a multi-step recipe, or null for an ordinary one. */
        public static CoreModelRecipe.CompoundBuilder.CompoundCluster tryDetectAndBuild(Object recipeObj, ResourceLocation preferredWorkstation, double startX, double startY) {
            if (!(recipeObj instanceof EmiRecipe recipe)) return null;
            Object backing = Details.unwrapBackingRecipe(recipe);
            ResourceLocation catId = recipe.getCategory() != null ? recipe.getCategory().getId() : null;
            for (CoreMods.Adapter adapter : CoreMods.getAdapters()) {
                if (adapter.isLoaded() && (catId == null || adapter.handlesCategory(catId))) {
                    var cluster = adapter.buildCompoundRecipe(recipe, backing, preferredWorkstation, startX, startY);
                    if (cluster != null && !cluster.nodes().isEmpty()) return cluster;
                }
            }
            return null;
        }
    }

    /** Collects an EMI recipe's widgets so the search preview can draw them and find the hovered slot. */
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
            if (widget != null) widgets.add(widget);
            return widget;
        }

        public EmiIngredient getHoveredIngredient(int originX, int originY, int mouseX, int mouseY) {
            for (int i = widgets.size() - 1; i >= 0; i--) {
                Bounds bounds = widgets.get(i).getBounds();
                if (bounds != null && bounds.contains(mouseX - originX, mouseY - originY) && widgets.get(i) instanceof SlotWidget slot) {
                    return slot.getStack();
                }
            }
            return null;
        }

        public void render(GuiGraphics graphics, int originX, int originY, int mouseX, int mouseY, float partialTick) {
            int localMouseX = mouseX - originX;
            int localMouseY = mouseY - originY;
            graphics.pose().pushPose();
            graphics.pose().translate(originX, originY, 0);
            for (Widget widget : widgets) {
                try {
                    widget.render(graphics, localMouseX, localMouseY, partialTick);
                    Bounds bounds = widget.getBounds();
                    if (widget instanceof SlotWidget && bounds != null && bounds.contains(localMouseX, localMouseY)) {
                        graphics.fill(bounds.x(), bounds.y(), bounds.x() + bounds.width(), bounds.y() + bounds.height(), 0x55FFFFFF);
                    }
                } catch (Throwable ignored) {
                    // Other mods' widgets can throw while drawing outside their own screen.
                }
            }
            graphics.pose().popPose();
        }

        public void renderTooltips(GuiGraphics graphics, Font font, int originX, int originY, int mouseX, int mouseY, int screenW, int screenH) {
            for (int i = widgets.size() - 1; i >= 0; i--) {
                Widget widget = widgets.get(i);
                Bounds bounds = widget.getBounds();
                if (bounds == null || !bounds.contains(mouseX - originX, mouseY - originY)) continue;
                List<Component> tooltip = tooltipFor(widget);
                if (!tooltip.isEmpty()) {
                    ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, tooltip, mouseX, mouseY, screenW, screenH);
                    return;
                }
            }
        }

        /** A slot's first stack: its item tooltip, else EMI's tooltip text, else its name and amount. */
        private static List<Component> tooltipFor(Widget widget) {
            if (!(widget instanceof SlotWidget slot)) return List.of();
            EmiIngredient ing = slot.getStack();
            if (ing == null || ing.isEmpty() || ing.getEmiStacks() == null || ing.getEmiStacks().isEmpty()) return List.of();
            EmiStack stack = ing.getEmiStacks().get(0);
            ItemStack itemStack = stack.getItemStack();
            if (itemStack != null && !itemStack.isEmpty()) {
                var lines = itemStack.getTooltipLines(Minecraft.getInstance().player, TooltipFlag.Default.NORMAL);
                if (lines != null && !lines.isEmpty()) return lines;
            }
            List<Component> text = stack.getTooltipText();
            if (text != null && !text.isEmpty()) return text;
            List<Component> fallback = new ArrayList<>();
            if (stack.getName() != null) fallback.add(stack.getName());
            if (stack.getAmount() > 0) fallback.add(Component.literal("§7" + stack.getAmount() + " mB"));
            return fallback;
        }
    }

    /** A made-up EMI recipe holding every part of the parts list, set as EMI's craft goal. */
    public static class PartsRecipe implements EmiRecipe {

        private static final ResourceLocation ID = ResourceLocation.tryParse("gtcalcboard:factory_bom_project");
        private final List<EmiIngredient> inputs;
        private final List<EmiStack> outputs;

        private PartsRecipe(List<EmiIngredient> inputs, List<EmiStack> outputs) {
            this.inputs = inputs;
            this.outputs = outputs;
        }

        public static PartsRecipe createProjectRootRecipe(CoreCatalogParts.Summary summary) {
            List<EmiIngredient> inputs = new ArrayList<>();
            for (CoreCatalogParts.Summary.BOMItemEntry item : summary.aggregatedItems()) {
                ItemStack is = item.resolveItemStack();
                if (!is.isEmpty()) inputs.add(EmiStack.of(is, item.totalAmount()));
            }
            ItemStack projectStack = new ItemStack(Items.COMPASS);
            projectStack.setHoverName(Component.literal("§6Factory Multiblock BOM (" + summary.totalMultiblockCount() + " Multiblocks, " + summary.totalUniqueItemTypes() + " Items)"));
            return new PartsRecipe(inputs, List.of(EmiStack.of(projectStack, 1)));
        }

        @Override
        public EmiRecipeCategory getCategory() {
            return VanillaEmiRecipeCategories.CRAFTING;
        }

        @Override
        public @Nullable ResourceLocation getId() {
            return ID;
        }

        @Override
        public List<EmiIngredient> getInputs() {
            return Collections.unmodifiableList(inputs);
        }

        @Override
        public List<EmiStack> getOutputs() {
            return outputs;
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
            for (int i = 0; i < inputs.size(); i++) {
                widgets.addSlot(inputs.get(i), (i % 8) * 18, (i / 8) * 18);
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

    /** Adding favourites from the favourites dock. */
    public static final class FavoritesSpawner {

        public static void spawnFavoriteNode(ClientGui.ScreenContext screen, EmiFavorite fav, double canvasX, double canvasY) {
            CoreModelNode node = resolveRecipeNode(fav);
            node.setPosX(canvasX);
            node.setPosY(canvasY);
            screen.addNode(node);
            screen.recordCommand(new CoreHistoryCommands.AddNodes(node, "Add from Favorites Dock"));
            announce(screen, extractFavoriteName(fav));
        }

        public static void spawnRecipeNode(ClientGui.ScreenContext screen, EmiRecipe recipe, double canvasX, double canvasY) {
            var cluster = StepDetector.tryDetectAndBuild(recipe, null, canvasX, canvasY);
            if (cluster != null) {
                cluster.nodes().forEach(screen::addNode);
                if (cluster.frame() != null) screen.getGraph().addFrame(cluster.frame());
                for (CoreModelGraph.ConnectionEdge edge : cluster.internalEdges()) {
                    screen.getGraph().addConnection(edge.fromNodeId(), edge.outputIndex(), edge.toNodeId(), edge.inputIndex());
                }
            } else {
                CoreModelNode node = ViewerEmiConverter.convert(recipe);
                node.setPosX(canvasX);
                node.setPosY(canvasY);
                screen.addNode(node);
                screen.recordCommand(new CoreHistoryCommands.AddNodes(node, "Add from Favorites Flyout"));
            }
            announce(screen, extractRecipeDisplayName(recipe));
        }

        private static void announce(ClientGui.ScreenContext screen, String name) {
            ClientGuiWidgets.Notice.show(Component.literal("§a✔ ").append(Component.translatable("message.gtcalcboard.recipe_added", name)));
            playPickupSound();
            screen.rebuildBoardWidgets();
            screen.markSummaryDirty();
        }

        /**
         * A recipe favourite's recipe; for a stack favourite, EMI's default recipe for one of its stacks or the
         * first recipe making it; else an empty node that outputs the stack.
         */
        private static CoreModelNode resolveRecipeNode(EmiFavorite fav) {
            if (fav.getRecipe() != null) return ViewerEmiConverter.convert(fav.getRecipe());
            var rm = EmiApi.getRecipeManager();
            if (rm != null) {
                for (EmiStack stack : fav.getEmiStacks()) {
                    try {
                        EmiRecipe def = BoM.getRecipe(stack);
                        if (def != null) {
                            CoreModelNode node = ViewerEmiConverter.convert(def);
                            if (node != null) return node;
                        }
                    } catch (Throwable ignored) {}
                    var outRecipes = rm.getRecipesByOutput(stack);
                    if (outRecipes != null && !outRecipes.isEmpty()) {
                        CoreModelNode node = ViewerEmiConverter.convert(outRecipes.get(0));
                        if (node != null) return node;
                    }
                }
            }

            String name = extractFavoriteName(fav);
            CoreModelNode fallback = new CoreModelNode(UUID.randomUUID().toString(), name, 20.0, 100.0, CoreModelTypes.Voltage.ULV);
            if (!fav.getEmiStacks().isEmpty()) {
                ItemStack is = fav.getEmiStacks().get(0).getItemStack();
                if (is != null && !is.isEmpty()) {
                    var id = ForgeRegistries.ITEMS.getKey(is.getItem());
                    if (id != null) fallback.getOutputs().add(CoreModelRecipe.Stack.item(id, name, 1.0));
                }
            }
            return fallback;
        }

        public static String extractFavoriteName(EmiFavorite fav) {
            if (fav.getRecipe() != null) return extractRecipeDisplayName(fav.getRecipe());
            if (!fav.getEmiStacks().isEmpty()) return fav.getEmiStacks().get(0).getName().getString();
            return "Favorite";
        }

        public static String extractRecipeDisplayName(EmiRecipe recipe) {
            if (!recipe.getOutputs().isEmpty()) {
                var stacks = recipe.getOutputs().get(0).getEmiStacks();
                if (!stacks.isEmpty()) return stacks.get(0).getName().getString();
            }
            if (recipe.getId() == null) return "Recipe";
            String path = recipe.getId().getPath();
            return path.substring(path.lastIndexOf('/') + 1);
        }
    }

    /** Duration, power and other recipe details, read by the mod adapters from the recipe behind the EMI recipe. */
    public static final class Details {

        private static final Set<String> GENERATOR_CATEGORY_PATHS = Set.of(
                "generator", "combustion_generator", "semi_fluid_generator",
                "gas_turbine", "steam_turbine", "plasma_generator");

        public static CoreModelRecipe.Details extractRecipeDetails(EmiRecipe recipe) {
            CoreModelRecipe.Details details = new CoreModelRecipe.Details();
            try {
                Object backing = unwrapBackingRecipe(recipe);
                ResourceLocation catId = recipe.getCategory() != null ? recipe.getCategory().getId() : null;
                CoreMods.Adapter adapter = CoreMods.getAdapterForCategory(catId);
                if (!adapter.adaptRecipeDetails(recipe, backing, details) && backing != null) {
                    if (CompatGregtechRecipes.Handler.isGTRecipe(backing)) {
                        CompatGregtechRecipes.Handler.extractGTRecipeDetails(backing, details);
                    } else {
                        boolean handled = false;
                        for (CoreMods.Adapter a : CoreMods.getAllLoadedAdapters()) {
                            if (a != adapter && a.adaptRecipeDetails(recipe, backing, details)) {
                                handled = true;
                                break;
                            }
                        }
                        if (!handled && backing instanceof AbstractCookingRecipe acr) details.durationTicks = acr.getCookingTime();
                    }
                }
            } catch (Throwable ignored) {}

            if (!details.isGenerator && recipe.getCategory() != null && recipe.getCategory().getId() != null) {
                details.isGenerator = isGeneratorCategory(recipe.getCategory().getId());
            }
            return details;
        }

        /** Dynamos, turbines, generators and Thermal fuel categories. */
        private static boolean isGeneratorCategory(ResourceLocation catId) {
            String path = catId.getPath();
            String ns = catId.getNamespace();
            return path.startsWith("dynamo") || path.endsWith("dynamo") || path.startsWith("turbine") || path.endsWith("turbine")
                    || path.endsWith("_generator") || GENERATOR_CATEGORY_PATHS.contains(path)
                    || (("thermal".equals(ns) || "thermal_expansion".equals(ns) || "systeams".equals(ns)) && (path.endsWith("fuel") || path.endsWith("fuels")));
        }

        /**
         * The game recipe behind an EMI recipe: its backing recipe, else a recipe-like field or getter found by
         * reflection, else the level's recipe with the same ID.
         */
        public static Object unwrapBackingRecipe(EmiRecipe recipe) {
            if (recipe == null) return null;
            Object backing = recipe.getBackingRecipe();
            if (backing != null) return unwrapInnerRecipe(backing);
            for (Class<?> cur = recipe.getClass(); cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                Object res = scanClass(recipe, cur);
                if (res != null) return unwrapInnerRecipe(res);
            }
            return lookupRecipeFromRecipeManager(recipe);
        }

        private static Object scanClass(EmiRecipe recipe, Class<?> cur) {
            for (String name : new String[]{"recipe", "gtRecipe", "backingRecipe", "originalRecipe", "target", "source", "value", "delegate"}) {
                try {
                    Field f = cur.getDeclaredField(name);
                    f.setAccessible(true);
                    Object res = f.get(recipe);
                    if (res != null && res != recipe) return res;
                } catch (Throwable ignored) {}
            }
            for (String name : new String[]{"getRecipe", "recipe", "getGTRecipe", "gtRecipe", "getOriginalRecipe", "originalRecipe", "getValue", "value"}) {
                try {
                    Method m = cur.getDeclaredMethod(name);
                    m.setAccessible(true);
                    Object res = m.invoke(recipe);
                    if (res != null && res != recipe) return res;
                } catch (Throwable ignored) {}
            }
            for (Field f : cur.getDeclaredFields()) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(recipe);
                    if (val != recipe && val instanceof Recipe<?>) return val;
                } catch (Throwable ignored) {}
            }
            return null;
        }

        private static Object lookupRecipeFromRecipeManager(EmiRecipe recipe) {
            ResourceLocation id = recipe.getId();
            if (id == null) return null;
            try {
                var level = Minecraft.getInstance().level;
                if (level == null) return null;
                RecipeManager rm = level.getRecipeManager();
                var direct = rm.byKey(id);
                if (direct.isPresent()) return unwrapInnerRecipe(direct.get());
                // EMI's auto-generated packing recipes: try the plain recipe ID.
                String path = id.getPath();
                if (path.contains("automatic_packing/")) {
                    ResourceLocation cleanId = ResourceLocation.tryParse(id.getNamespace() + ":" + path.replace("automatic_packing/", ""));
                    if (cleanId != null) {
                        var cleanRecipe = rm.byKey(cleanId);
                        if (cleanRecipe.isPresent()) return unwrapInnerRecipe(cleanRecipe.get());
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }

        /** Follows up to three getRecipe() / value() / recipe() wrappers. */
        private static Object unwrapInnerRecipe(Object obj) {
            Object cur = obj;
            for (int i = 0; i < 3; i++) {
                Object next = null;
                for (String mName : new String[]{"getRecipe", "value", "recipe"}) {
                    try {
                        Object res = cur.getClass().getMethod(mName).invoke(cur);
                        if (res != null && res != cur) {
                            next = res;
                            break;
                        }
                    } catch (Throwable ignored) {}
                }
                if (next == null) break;
                cur = next;
            }
            return cur;
        }
    }

    /** Output chances (and GregTech's per-tier chance boost) for each slot, read from the recipe behind the EMI recipe. */
    public static final class Chances {

        public record SlotChance(ResourceLocation id, double chance, double tierChanceBoost) {}

        /** Gives the stack the unused chance for its slot index, else the first unused chance with the same ID. */
        public static void applySlotChance(CoreModelRecipe.Stack stack, int index, List<SlotChance> chances, boolean[] used) {
            if (stack == null || stack.getId() == null) return;
            ResourceLocation id = stack.getId();
            int match = index < chances.size() && !used[index] && id.equals(chances.get(index).id()) ? index : -1;
            for (int j = 0; match < 0 && j < chances.size(); j++) {
                if (!used[j] && id.equals(chances.get(j).id())) match = j;
            }
            if (match < 0) return;
            stack.setChance(chances.get(match).chance());
            stack.setTierChanceBoost(chances.get(match).tierChanceBoost());
            used[match] = true;
        }

        public static List<SlotChance> extractSlotChances(EmiRecipe recipe, boolean isInput) {
            List<SlotChance> list = new ArrayList<>();
            if (recipe == null) return list;
            Object backing = Details.unwrapBackingRecipe(recipe);
            if (backing == null) return list;
            String key = isInput ? "inputs" : "outputs";

            if (CoreUtil.ModCompat.isGTLoaded() && CompatGregtechRecipes.Handler.isGTRecipe(backing)) {
                for (String k : new String[]{key, isInput ? "tickInputs" : "tickOutputs"}) {
                    List<CoreModelRecipe.Stack> stacks = CompatGregtechRecipes.Handler.extractGTRecipeContents(backing, k);
                    if (stacks == null) continue;
                    for (CoreModelRecipe.Stack is : stacks) {
                        if (is != null && is.getId() != null) list.add(new SlotChance(is.getId(), is.getChance(), is.getTierChanceBoost()));
                    }
                }
                if (!list.isEmpty()) return list;
            }

            if (!isInput) {
                // Create: getRollableResults() gives ProcessingOutputs with a stack and a chance.
                try {
                    if (backing.getClass().getMethod("getRollableResults").invoke(backing) instanceof List<?> rollables) {
                        for (Object po : rollables) {
                            try {
                                Object stackObj = po.getClass().getMethod("getStack").invoke(po);
                                Object chanceObj = po.getClass().getMethod("getChance").invoke(po);
                                if (stackObj instanceof ItemStack is && chanceObj instanceof Number n) {
                                    ResourceLocation id = ForgeRegistries.ITEMS.getKey(is.getItem());
                                    if (id != null) list.add(new SlotChance(id, Math.max(0.0, Math.min(1.0, n.doubleValue())), 0.0));
                                }
                            } catch (Throwable ignored) {}
                        }
                    }
                } catch (Throwable ignored) {}
                if (!list.isEmpty()) return list;
            }

            if (CoreUtil.ModCompat.isGTLoaded() && backing.getClass().getName().contains("GTRecipe")) {
                // GregTech recipe that the handler did not recognise: read its content map by reflection.
                try {
                    Field slotsField = field(backing, key);
                    if (slotsField != null && slotsField.get(backing) instanceof Map<?, ?> slotMap) {
                        for (Object listObj : slotMap.values()) {
                            if (!(listObj instanceof List<?> contentList)) continue;
                            for (Object content : contentList) {
                                if (content == null) continue;
                                double chance = readNumber(content, "chance", 1.0);
                                if (chance > 1.0) chance /= 10000.0;
                                double boost = readNumber(content, "tierChanceBoost", 0.0);
                                if (Math.abs(boost) > 1.0) boost /= 10000.0;
                                ResourceLocation resId = contentResourceId(content);
                                if (resId != null) list.add(new SlotChance(resId, Math.max(0.0, Math.min(1.0, chance)), boost));
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }
            return list;
        }

        private static Field field(Object obj, String name) {
            try {
                return obj.getClass().getField(name);
            } catch (Throwable ignored) {
                try {
                    Field f = obj.getClass().getDeclaredField(name);
                    f.setAccessible(true);
                    return f;
                } catch (Throwable ignored2) {
                    return null;
                }
            }
        }

        /** Public field {@code name} if it exists, else {@code name()} or {@code getName()}. */
        private static double readNumber(Object obj, String name, double fallback) {
            try {
                return obj.getClass().getField(name).get(obj) instanceof Number n ? n.doubleValue() : fallback;
            } catch (Throwable ignored) {}
            String getter = "get" + Character.toUpperCase(name.charAt(0)) + name.substring(1);
            for (String mName : new String[]{name, getter}) {
                try {
                    if (obj.getClass().getMethod(mName).invoke(obj) instanceof Number n) return n.doubleValue();
                } catch (Throwable ignored) {}
            }
            return fallback;
        }

        /** Digs through content wrappers (up to five levels) for the item or fluid ID. */
        private static ResourceLocation contentResourceId(Object content) {
            try {
                Object inner = content;
                for (int depth = 0; depth < 5 && inner != null; depth++) {
                    ResourceLocation direct = directResourceId(inner);
                    if (direct != null) return direct;
                    if (inner instanceof List<?> list && !list.isEmpty()) {
                        inner = list.get(0);
                        continue;
                    }
                    Object next = probe(inner);
                    if (next == null || next == inner) break;
                    inner = next;
                }
            } catch (Throwable ignored) {}
            return null;
        }

        private static ResourceLocation directResourceId(Object inner) {
            if (inner instanceof ItemStack is) return is.isEmpty() ? null : ForgeRegistries.ITEMS.getKey(is.getItem());
            if (inner instanceof Item it) return ForgeRegistries.ITEMS.getKey(it);
            if (inner instanceof Ingredient ing) {
                ItemStack[] items = ing.getItems();
                if (items != null && items.length > 0 && !items[0].isEmpty()) return ForgeRegistries.ITEMS.getKey(items[0].getItem());
            }
            if (inner instanceof Fluid fl) return ForgeRegistries.FLUIDS.getKey(fl);
            if (inner instanceof ItemStack[] arr && arr.length > 0 && !arr[0].isEmpty()) return ForgeRegistries.ITEMS.getKey(arr[0].getItem());
            if (inner.getClass().getName().contains("FluidStack")) {
                try {
                    if (inner.getClass().getMethod("getFluid").invoke(inner) instanceof Fluid fl) return ForgeRegistries.FLUIDS.getKey(fl);
                } catch (Throwable ignored) {}
            }
            return null;
        }

        private static Object probe(Object inner) {
            for (String mName : new String[]{"content", "getContent", "getInner", "getStack", "getItems", "getMatchingStacks", "getItemStack", "getFluid", "getRawFluid", "getIngredient", "inner"}) {
                try {
                    Object next = inner.getClass().getMethod(mName).invoke(inner);
                    if (next != null && next != inner) return next;
                } catch (Throwable ignored) {}
            }
            for (String fName : new String[]{"content", "inner", "stack", "itemStack", "ingredient", "fluid"}) {
                try {
                    Field f = field(inner, fName);
                    if (f != null) {
                        Object next = f.get(inner);
                        if (next != null && next != inner) return next;
                    }
                } catch (Throwable ignored) {}
            }
            return null;
        }
    }

    /** Search index entries for EMI recipes. */
    public static final class Indexer {

        private record StackSearchData(String name, String searchText) {}
        private static final Map<ResourceLocation, String> STACK_NAME_CACHE = new ConcurrentHashMap<>(4096);
        private static final Map<ResourceLocation, StackSearchData> STACK_DATA_CACHE = new ConcurrentHashMap<>(4096);
        private static final Map<EmiRecipeCategory, String> CATEGORY_WS_TEXT_CACHE = new ConcurrentHashMap<>();
        private static final Map<EmiRecipeCategory, String> CATEGORY_NAME_CACHE = new ConcurrentHashMap<>();

        public static CoreModelRecipe.Searchable buildIndex(Object recipe) {
            if (!(recipe instanceof EmiRecipe er)) return null;

            ResourceLocation recipeId = er.getId();
            String modId = recipeId != null ? recipeId.getNamespace().toLowerCase(Locale.ROOT).intern() : "";
            String categoryId = "";
            String categoryName = "";
            EmiRecipeCategory cat = er.getCategory();
            ResourceLocation catResId = cat != null ? cat.getId() : null;
            if (cat != null) {
                if (catResId != null) {
                    categoryId = catResId.getPath().toLowerCase(Locale.ROOT).intern();
                    if (modId.isEmpty()) modId = catResId.getNamespace().toLowerCase(Locale.ROOT).intern();
                }
                categoryName = CATEGORY_NAME_CACHE.computeIfAbsent(cat, c -> {
                    try {
                        Component catComp = c.getName();
                        if (catComp != null) return catComp.getString().intern();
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
                for (EmiStack out : er.getOutputs()) indexStack(out, outSb, outputIds, outputNames);
            }
            if (er.getInputs() != null) {
                for (EmiIngredient in : er.getInputs()) {
                    if (in == null || in.getEmiStacks() == null) continue;
                    for (EmiStack stack : in.getEmiStacks()) indexStack(stack, inSb, inputIds, inputNames);
                }
            }

            if (catResId != null && CoreUtil.ModCompat.isCreateFamilyNamespace(catResId.getNamespace())) {
                inSb.append(" create:stress_units stress_units stress units su kinetic 스트레스");
                inputNames.add("stress units");
                inputNames.add("Stress Units");
                inputIds.add(ResourceLocation.tryParse("create:stress_units"));
            }

            // Generators and boilers: index the fuel and output that their mod adapter adds.
            if (catResId != null && Compat.Categories.isGeneratorOrBoilerCategory(catResId)) {
                try {
                    CoreModelRecipe.Details details = Details.extractRecipeDetails(er);
                    if (details.overrideOutputs) {
                        for (var cos : details.customOutputs) indexBoardStack(cos, outSb, outputIds, outputNames);
                    }
                    for (var ein : details.extraInputs) indexBoardStack(ein, inSb, inputIds, inputNames);
                } catch (Throwable ignored) {}
            }

            String wsText = cat != null ? workstationText(cat) : "";
            inSb.append(wsText);

            boolean isSupported = CoreMods.isCategorySupported(catResId) || (!modId.isEmpty() && CoreMods.isRecipeSupported(modId, catResId));

            return new CoreModelRecipe.Searchable(
                    er,
                    recipeId,
                    displayName(er),
                    modId,
                    categoryId,
                    categoryName,
                    inSb.toString().trim(),
                    outSb.toString().trim(),
                    inputIds.isEmpty() ? null : inputIds.toArray(new ResourceLocation[0]),
                    outputIds.isEmpty() ? null : outputIds.toArray(new ResourceLocation[0]),
                    inputNames.isEmpty() ? null : inputNames.toArray(new String[0]),
                    outputNames.isEmpty() ? null : outputNames.toArray(new String[0]),
                    isSupported,
                    wsText.trim()
            );
        }

        /** IDs and names of the category's machines, so searching a machine finds its recipes. */
        private static String workstationText(EmiRecipeCategory cat) {
            return CATEGORY_WS_TEXT_CACHE.computeIfAbsent(cat, c -> {
                StringBuilder sb = new StringBuilder();
                try {
                    var rm = EmiApi.getRecipeManager();
                    var workstations = rm != null ? rm.getWorkstations(c) : null;
                    if (workstations == null) return "";
                    for (EmiIngredient wsIng : workstations) {
                        if (wsIng == null || wsIng.getEmiStacks() == null) continue;
                        for (EmiStack wsStack : wsIng.getEmiStacks()) {
                            if (wsStack == null) continue;
                            if (wsStack.getId() != null) {
                                sb.append(' ').append(wsStack.getId().toString().toLowerCase(Locale.ROOT));
                                sb.append(' ').append(wsStack.getId().getPath().toLowerCase(Locale.ROOT));
                            }
                            try {
                                if (wsStack.getName() != null) sb.append(' ').append(wsStack.getName().getString().toLowerCase(Locale.ROOT));
                            } catch (Throwable ignored) {}
                        }
                    }
                } catch (Throwable ignored) {}
                return sb.toString();
            });
        }

        private static void indexBoardStack(CoreModelRecipe.Stack stack, StringBuilder sb, List<ResourceLocation> ids, List<String> names) {
            if (stack == null || stack.getId() == null) return;
            ids.add(stack.getId());
            if (stack.getDisplayName() != null) {
                names.add(stack.getDisplayName());
                sb.append(' ').append(stack.getDisplayName().toLowerCase(Locale.ROOT));
            }
            sb.append(' ').append(stack.getId().toString().toLowerCase(Locale.ROOT));
            sb.append(' ').append(stack.getId().getPath().toLowerCase(Locale.ROOT));
        }

        private static String stackName(EmiStack stack) {
            if (stack == null || stack.getId() == null) return "";
            ResourceLocation id = stack.getId();
            return STACK_NAME_CACHE.computeIfAbsent(id, k -> {
                try {
                    Component comp = stack.getName();
                    if (comp != null) return comp.getString();
                } catch (Throwable ignored) {}
                return id.getPath();
            });
        }

        private static void indexStack(EmiStack stack, StringBuilder sb, List<ResourceLocation> ids, List<String> names) {
            if (stack == null || stack.getId() == null) return;
            ResourceLocation id = stack.getId();
            ids.add(id);
            StackSearchData data = STACK_DATA_CACHE.computeIfAbsent(id, k -> {
                String n = stackName(stack);
                StringBuilder ssb = new StringBuilder();
                ssb.append(' ').append(id.toString().toLowerCase(Locale.ROOT));
                ssb.append(' ').append(id.getPath().toLowerCase(Locale.ROOT));
                if (Compat.Categories.isKineticUnitOrGear(id)) ssb.append(" su stress units kinetic 스트레스");
                if (!n.isEmpty()) ssb.append(' ').append(n.toLowerCase(Locale.ROOT));
                return new StackSearchData(n, ssb.toString());
            });
            sb.append(data.searchText());
            if (!data.name().isEmpty()) names.add(data.name());
        }

        private static String displayName(EmiRecipe recipe) {
            try {
                if (recipe.getOutputs() != null && !recipe.getOutputs().isEmpty()) {
                    String n = stackName(recipe.getOutputs().get(0));
                    if (!n.isEmpty()) return n;
                }
            } catch (Throwable ignored) {}
            if (recipe.getId() == null) return "Unknown Recipe";
            String path = recipe.getId().getPath();
            return CoreUtil.RecipeConversion.formatName(path.substring(path.lastIndexOf('/') + 1));
        }
    }
}
