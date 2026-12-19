package com.gtceu.calcboard;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.integration.modules.jeirei.EncodingHelper;
import appeng.menu.me.items.PatternEncodingTermMenu;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

public final class IntegrationAe2Gui {
    private IntegrationAe2Gui() {}

    /**
     * Client Forge screen event hook for AE2 CraftConfirmScreen and item tooltips.
     * Renders an unobtrusive top header Total ETA banner, linked graph indicators, step breakdowns, and interactive bottleneck deep-link badges.
     */
    public static class CraftConfirm {

        private static int lastBottleneckX = 0;
        private static int lastBottleneckY = 0;
        private static int lastBottleneckW = 0;
        private static int lastBottleneckH = 0;
        private static String lastBottleneckPageId = "";

        private static Class<?> craftConfirmScreenClass = null;
        private static Method getPlanMethod = null;
        private static Method getEntriesMethod = null;
        private static Method getCpuCoProcessorsMethod = null;
        private static Method isEncodedPatternMethod = null;
        private static Method getCraftAmountMethod = null;
        private static Method getWhatMethod = null;
        private static boolean reflectionInitialized = false;

        private static Object lastEvaluatedPlan = null;
        private static IntegrationAe2.PlanResult cachedPlanResult = null;

        static {
            initReflection();
        }

        private static void initReflection() {
            if (reflectionInitialized) return;

            craftConfirmScreenClass = resolveClass(
                    "appeng.client.gui.me.crafting.CraftConfirmScreen",
                    "appeng.client.gui.me.CraftConfirmScreen"
            );

            Class<?> menuClass = resolveClass("appeng.menu.me.crafting.CraftConfirmMenu");
            if (menuClass != null) {
                getCpuCoProcessorsMethod = resolveMethod(menuClass, "getCpuCoProcessors");
                getPlanMethod = resolveMethod(menuClass, "getPlan");
            }

            Class<?> planSummaryClass = resolveClass("appeng.menu.me.crafting.CraftingPlanSummary");
            if (planSummaryClass != null) {
                getEntriesMethod = resolveMethod(planSummaryClass, "getEntries");
            }

            Class<?> entryClass = resolveClass("appeng.menu.me.crafting.CraftingPlanSummaryEntry");
            if (entryClass != null) {
                getCraftAmountMethod = resolveMethod(entryClass, "getCraftAmount");
                getWhatMethod = resolveMethod(entryClass, "getWhat");
            }

            Class<?> patternHelperClass = resolveClass("appeng.api.crafting.PatternDetailsHelper");
            if (patternHelperClass != null) {
                isEncodedPatternMethod = resolveMethod(patternHelperClass, "isEncodedPattern", ItemStack.class);
            }

            reflectionInitialized = true;
        }

        static Class<?> resolveClass(String... candidates) {
            for (String candidate : candidates) {
                try {
                    return Class.forName(candidate);
                } catch (Throwable ignored) {
                }
            }
            return null;
        }

        private static Method resolveMethod(Class<?> targetClass, String name, Class<?>... parameterTypes) {
            try {
                return targetClass.getMethod(name, parameterTypes);
            } catch (Throwable ignored) {
                return null;
            }
        }

        @SubscribeEvent
        public static void onScreenRender(ScreenEvent.Render.Post event) {
            if (!ApiUtil.ModCompat.isAe2Loaded()) return;
            Screen screen = event.getScreen();
            if (!isCraftConfirmScreen(screen)) return;

            AbstractContainerScreen<?> containerScreen = (AbstractContainerScreen<?>) screen;
            IntegrationAe2.PlanResult etaResult = resolveEtaResult(containerScreen);
            if (etaResult == null || etaResult.totalDurationTicks() <= 0) {
                resetBottleneckBounds();
                return;
            }

            renderEtaPanel(event.getGuiGraphics(), Minecraft.getInstance().font, containerScreen, event.getMouseX(), event.getMouseY(), etaResult);
        }

        @SubscribeEvent
        public static void onScreenMouseClicked(ScreenEvent.MouseButtonPressed.Pre event) {
            if (!ApiUtil.ModCompat.isAe2Loaded()) return;
            if (!isCraftConfirmScreen(event.getScreen())) return;

            if (isInsideBottleneckBadge(event.getMouseX(), event.getMouseY())) {
                event.setCanceled(true);
                openBottleneckPage(lastBottleneckPageId);
            }
        }

        @SubscribeEvent
        public static void onItemTooltip(ItemTooltipEvent event) {
            if (!ApiUtil.ModCompat.isAe2Loaded()) return;
            ItemStack stack = event.getItemStack();
            if (stack.isEmpty() || !isEncodedPattern(stack)) return;

            IntegrationAe2.Patterns registry = IntegrationAe2.Patterns.getInstance();
            IntegrationAe2.PatternId patternId = IntegrationAe2.PatternId.of(stack);
            Optional<ApiStoragePages.Page> boundOpt = registry.getDirectBoundPage(patternId);
            if (boundOpt.isPresent()) {
                ApiStoragePages.Page page = boundOpt.get();
                event.getToolTip().add(Component.literal("§b⚡ " + Component.translatable("gui.gtcalcboard.ae2.tooltip.linked_page", page.getName()).getString()));
                return;
            }

            event.getToolTip().add(Component.literal("§8• " + Component.translatable("gui.gtcalcboard.ae2.tooltip.create_hint").getString()));
        }

        private static boolean isEncodedPattern(ItemStack stack) {
            if (isEncodedPatternMethod == null || stack == null || stack.isEmpty()) return false;
            try {
                return Boolean.TRUE.equals(isEncodedPatternMethod.invoke(null, stack));
            } catch (Throwable ignored) {
                return false;
            }
        }

        private static boolean isCraftConfirmScreen(Screen screen) {
            if (screen == null || craftConfirmScreenClass == null) return false;
            return craftConfirmScreenClass.isInstance(screen);
        }

        private static IntegrationAe2.PlanResult resolveEtaResult(AbstractContainerScreen<?> containerScreen) {
            IntegrationAe2.PlanResult cached = Eta.getInstance().getCurrentResult();
            if (cached != null && cached.totalDurationTicks() > 0) {
                return cached;
            }

            return evaluateFromMenu(containerScreen.getMenu());
        }

        private static IntegrationAe2.PlanResult evaluateFromMenu(AbstractContainerMenu menu) {
            if (menu == null || getPlanMethod == null || getEntriesMethod == null) return null;
            try {
                Object planSummary = getPlanMethod.invoke(menu);
                if (planSummary == null) {
                    lastEvaluatedPlan = null;
                    cachedPlanResult = null;
                    return null;
                }

                if (planSummary == lastEvaluatedPlan && cachedPlanResult != null) {
                    return cachedPlanResult;
                }

                int coProcessors = getCpuCoProcessorsMethod != null ? (int) getCpuCoProcessorsMethod.invoke(menu) : 0;
                List<?> entries = (List<?>) getEntriesMethod.invoke(planSummary);
                if (entries == null || entries.isEmpty()) {
                    lastEvaluatedPlan = planSummary;
                    cachedPlanResult = null;
                    return null;
                }

                Map<IntegrationAe2.PatternId, Long> patternCounts = extractPatternCountsFromEntries(entries);
                IntegrationAe2.PlanResult result = IntegrationAe2.PlanEvaluator.evaluatePatternCounts(patternCounts, coProcessors);
                lastEvaluatedPlan = planSummary;
                cachedPlanResult = result;
                return result;
            } catch (Throwable t) {
                return null;
            }
        }

        private static Map<IntegrationAe2.PatternId, Long> extractPatternCountsFromEntries(List<?> entries) {
            Map<IntegrationAe2.PatternId, Long> map = new HashMap<>();
            for (Object entry : entries) {
                processEntry(entry, map);
            }
            return map;
        }

        private static void processEntry(Object entry, Map<IntegrationAe2.PatternId, Long> map) {
            if (entry == null) return;
            try {
                Method craftAmountMethod = (getCraftAmountMethod != null) ? getCraftAmountMethod : entry.getClass().getMethod("getCraftAmount");
                Method whatMethod = (getWhatMethod != null) ? getWhatMethod : entry.getClass().getMethod("getWhat");

                long craftAmount = (long) craftAmountMethod.invoke(entry);
                if (craftAmount <= 0) return;

                Object aeKey = whatMethod.invoke(entry);
                if (aeKey instanceof AEItemKey ak) {
                    ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(ak.getItem());
                    ItemStack icon = ak.toStack(1);
                    String name = icon.getHoverName().getString();
                    map.put(new IntegrationAe2.PatternId(itemId.toString(), name, icon, itemId), craftAmount);
                } else if (aeKey instanceof AEFluidKey fk) {
                    ResourceLocation fluidId = ForgeRegistries.FLUIDS.getKey(fk.getFluid());
                    String name = fk.getDisplayName().getString();
                    map.put(new IntegrationAe2.PatternId(fluidId.toString(), name, ItemStack.EMPTY, fluidId), craftAmount);
                } else if (aeKey != null) {
                    String keyStr = aeKey.toString();
                    map.put(IntegrationAe2.PatternId.ofKey(keyStr, keyStr, null), craftAmount);
                }
            } catch (Throwable ignored) {
            }
        }

        private static void renderEtaPanel(GuiGraphics graphics, Font font, AbstractContainerScreen<?> screen, int mouseX, int mouseY, IntegrationAe2.PlanResult eta) {
            int left = screen.getGuiLeft();
            int top = screen.getGuiTop();
            int width = screen.getXSize();
            int height = screen.getYSize();

            int boundCount = countBoundPages(eta);
            boolean hasLinkedGraphs = boundCount > 0;

            int panelW = Math.max(220, width);
            int panelH = 26;
            int panelX = left;
            int panelY = (top >= 28) ? (top - 28) : (top + height + 2);

            int bgColor = hasLinkedGraphs ? 0xEE0B1626 : 0xDD121A24;
            int borderColor = hasLinkedGraphs ? 0xFF0284C7 : 0xFF3D4455;

            graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, bgColor);
            graphics.renderOutline(panelX, panelY, panelW, panelH, borderColor);

            Component title = Component.translatable("gui.gtcalcboard.ae2.eta.title", eta.formattedEta());
            String etaText = "§b⚡ " + title.getString();
            if (hasLinkedGraphs) {
                etaText += " §7(" + boundCount + " " + Component.translatable("gui.gtcalcboard.ae2.badge.linked_short").getString() + ")";
            }
            graphics.drawString(font, etaText, panelX + 6, panelY + 4, 0xFFFFFFFF, false);

            renderBottleneckButton(graphics, font, panelX, panelY + 14, panelW, mouseX, mouseY, eta);
            renderEtaTooltipIfHovered(graphics, font, panelX, panelY, mouseX, mouseY, eta);
        }

        private static void renderEtaTooltipIfHovered(GuiGraphics graphics, Font font, int panelX, int panelY, int mouseX, int mouseY, IntegrationAe2.PlanResult eta) {
            if (mouseX < panelX || mouseX > panelX + 160 || mouseY < panelY || mouseY > panelY + 13) {
                return;
            }

            List<Component> tooltipLines = new ArrayList<>();
            tooltipLines.add(Component.literal("§b⚡ " + Component.translatable("gui.gtcalcboard.ae2.eta.title", eta.formattedEta()).getString()));
            if (eta.coProcessors() > 0) {
                tooltipLines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.ae2.eta.coprocessors", eta.coProcessors()).getString()));
            }

            for (IntegrationAe2.PlanStep step : eta.steps()) {
                String stepTime = IntegrationAe2.PlanEvaluator.formatEtaDuration(step.totalDurationTicks() / 20.0);
                boolean isStepBound = !step.boundPageId().isEmpty() && IntegrationAe2.Patterns.getInstance().isPageBound(step.boundPageId());
                String boundBadge = isStepBound ? " §b[⚡ " + step.boundPageName() + "]" : " §8(Standard)";
                tooltipLines.add(Component.literal("§7• " + step.stepName() + " x" + step.totalCount() + ": §f" + stepTime + boundBadge));
            }

            tooltipLines.add(Component.literal("§8§m----------------------------------------"));
            tooltipLines.add(Component.literal("§8* " + Component.translatable("gui.gtcalcboard.ae2.eta.disclaimer").getString()));

            graphics.renderComponentTooltip(font, tooltipLines, mouseX, mouseY);
        }

        private static int countBoundPages(IntegrationAe2.PlanResult eta) {
            int count = 0;
            for (IntegrationAe2.PlanStep step : eta.steps()) {
                if (step.boundPageId() != null && !step.boundPageId().isEmpty()
                        && IntegrationAe2.Patterns.getInstance().isPageBound(step.boundPageId())) {
                    count++;
                }
            }
            return count;
        }

        private static void renderBottleneckButton(GuiGraphics graphics, Font font, int panelX, int btnY, int panelW, int mouseX, int mouseY, IntegrationAe2.PlanResult eta) {
            String bName = eta.bottleneckName().isEmpty() ? "Standard" : eta.bottleneckName();
            int maxNameWidth = panelW - 35;
            String displayBName = font.plainSubstrByWidth(bName, maxNameWidth);
            if (!displayBName.equals(bName) && displayBName.length() > 3) {
                displayBName = displayBName.substring(0, displayBName.length() - 3) + "...";
            }

            boolean hasBoundPage = eta.hasBottleneckPage()
                    && IntegrationAe2.Patterns.getInstance().isPageBound(eta.bottleneckPageId())
                    && ApiStorage.getInstance().getPage(eta.bottleneckPageId()).isPresent();
            if (hasBoundPage) {
                String fullStr = "§e↔ " + displayBName + " §a↗";
                int btnW = font.width(fullStr) + 6;
                int btnH = 10;
                int btnX = panelX + 4;

                boolean hover = mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
                if (hover) {
                    graphics.fill(btnX, btnY - 1, btnX + btnW, btnY + btnH, 0x4438BDF8);
                    graphics.renderOutline(btnX, btnY - 1, btnW, btnH + 1, 0xFF38BDF8);

                    Optional<ApiStoragePages.Page> pageOpt = ApiStorage.getInstance().getPage(eta.bottleneckPageId());
                    String pageName = pageOpt.map(ApiStoragePages.Page::getName).orElse(displayBName);
                    List<Component> tip = List.of(
                            Component.literal("§b⚡ " + pageName),
                            Component.literal("§7" + Component.translatable("gui.gtcalcboard.ae2.eta.bottleneck.click").getString())
                    );
                    graphics.renderComponentTooltip(font, tip, mouseX, mouseY);
                }

                graphics.drawString(font, fullStr, btnX + 3, btnY, 0xFFFFFFFF, false);

                lastBottleneckX = btnX;
                lastBottleneckY = btnY;
                lastBottleneckW = btnW;
                lastBottleneckH = btnH;
                lastBottleneckPageId = eta.bottleneckPageId();
            } else {
                String fullStr = "§7↔ " + displayBName;
                int btnX = panelX + 4;
                graphics.drawString(font, fullStr, btnX + 3, btnY, 0xFFAAAAAA, false);

                resetBottleneckBounds();
            }
        }

        private static boolean isInsideBottleneckBadge(double mx, double my) {
            return lastBottleneckW > 0 && mx >= lastBottleneckX && mx <= lastBottleneckX + lastBottleneckW
                    && my >= lastBottleneckY && my <= lastBottleneckY + lastBottleneckH;
        }

        private static void openBottleneckPage(String pageId) {
            if (pageId == null || pageId.isEmpty()) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) return;

            Optional<ApiStoragePages.Page> pageOpt = ApiStorage.getInstance().getPage(pageId);
            if (pageOpt.isEmpty()) return;

            if (ApiStorage.getInstance().openPage(pageId)) {
                mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.6f, 1.0f);
                ClientGuiScreen.openScreen(mc.screen);
            }
        }

        private static void resetBottleneckBounds() {
            lastBottleneckX = 0;
            lastBottleneckY = 0;
            lastBottleneckW = 0;
            lastBottleneckH = 0;
            lastBottleneckPageId = "";
        }
    }

    /**
     * Client Forge screen event hook for AE2 Pattern Encoding Terminal.
     * Injects a dedicated GTCalcBoard page generation button and handles Shift+A pattern shortcuts.
     */
    public static class PatternTerm {

        private static Class<?> patternTermScreenClass = null;
        private static boolean reflectionInitialized = false;

        static {
            initReflection();
        }

        private static void initReflection() {
            if (reflectionInitialized) return;
            patternTermScreenClass = CraftConfirm.resolveClass(
                    "appeng.client.gui.me.items.PatternEncodingTermScreen",
                    "appeng.client.gui.me.PatternEncodingTermScreen"
            );
            reflectionInitialized = true;
        }

        public static boolean tryHandlePatternShortcut(Screen screen, double mouseX, double mouseY) {
            if (!ApiUtil.ModCompat.isAe2Loaded()) return false;
            if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) return false;

            Minecraft mc = Minecraft.getInstance();
            if (tryCreateFromHoveredSlot(containerScreen, mc.level)) {
                return true;
            }

            return tryCreateFromTerminal(containerScreen);
        }

        private static void createOrSwitchFromTerminal(AbstractContainerScreen<?> screen) {
            if (!(screen.getMenu() instanceof PatternEncodingTermMenu termMenu)) return;

            IntegrationAe2.PatternId patternId = IntegrationAe2.PageGenerator.createPatternIdFromTerminalMenu(termMenu);
            Optional<ApiStoragePages.Page> existing = IntegrationAe2.Patterns.getInstance().getBoundPage(patternId);
            if (existing.isPresent()) {
                switchToPageAndNotify(existing.get(), screen);
                return;
            }

            ApiStoragePages.Page page = IntegrationAe2.PageGenerator.createPageFromTerminalMenu(termMenu);
            openPageAndNotify(page, screen);
        }

        private static boolean tryCreateFromHoveredSlot(AbstractContainerScreen<?> screen, Level level) {
            Slot hoveredSlot = screen.getSlotUnderMouse();
            if (hoveredSlot == null || !hoveredSlot.hasItem()) return false;

            ItemStack stack = hoveredSlot.getItem();
            if (!appeng.api.crafting.PatternDetailsHelper.isEncodedPattern(stack)) return false;

            Optional<ApiStoragePages.Page> existing = IntegrationAe2.Patterns.getInstance().getBoundPage(stack);
            if (existing.isPresent()) {
                switchToPageAndNotify(existing.get(), screen);
                return true;
            }

            ApiStoragePages.Page page = IntegrationAe2.PageGenerator.createPageFromPatternStack(stack, level);
            return openPageAndNotify(page, screen);
        }

        private static boolean tryCreateFromTerminal(AbstractContainerScreen<?> screen) {
            if (!isPatternEncodingScreen(screen)) return false;
            if (!(screen.getMenu() instanceof PatternEncodingTermMenu termMenu)) return false;

            createOrSwitchFromTerminal(screen);
            return true;
        }

        private static boolean openPageAndNotify(ApiStoragePages.Page page, Screen screen) {
            if (page == null) return false;

            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.6f, 1.0f);
                mc.player.sendSystemMessage(Component.translatable("gui.gtcalcboard.ae2.pattern_page_created", page.getName()));
            }

            ClientGuiScreen.openScreen(screen);
            return true;
        }

        private static void switchToPageAndNotify(ApiStoragePages.Page page, Screen screen) {
            if (page == null) return;
            ApiStorage.getInstance().openPage(page.getId());

            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.6f, 1.0f);
                mc.player.sendSystemMessage(Component.translatable("gui.gtcalcboard.toast.switched_to_page", page.getName()));
            }

            ClientGuiScreen.openScreen(screen);
        }

        public static boolean isPatternEncodingScreen(Screen screen) {
            if (screen == null || patternTermScreenClass == null) return false;
            return patternTermScreenClass.isInstance(screen);
        }
    }

    /**
     * Helper utility for transferring Multiblock Bill of Materials (BOM) items
     * directly into an active Applied Energistics 2 Pattern Encoding Terminal.
     */
    public static final class Transfer {

        private Transfer() {}

        /**
         * Transfers unfulfilled BOM items into the open AE2 pattern terminal as processing inputs.
         *
         * @param screen          currently opened parent screen
         * @param summary         multiblock BOM summary containing aggregated required items
         * @param preparedItemIds set of item identifiers marked as already prepared
         * @return true if pattern transfer was successfully encoded; false otherwise
         */
        public static boolean transferBoMToPatternTerminal(Screen screen, ApiCatalogParts.Summary summary, Set<ResourceLocation> preparedItemIds) {
            if (!ApiUtil.ModCompat.isAe2Loaded() || summary == null) return false;
            if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) return false;
            if (!(containerScreen.getMenu() instanceof PatternEncodingTermMenu termMenu)) return false;

            ApiCatalogParts.Summary remaining = summary.filterPrepared(preparedItemIds);
            if (remaining.aggregatedItems().isEmpty()) return false;

            List<List<GenericStack>> inputs = buildPatternIngredients(remaining);
            List<GenericStack> outputs = List.of();

            EncodingHelper.encodeProcessingRecipe(termMenu, inputs, outputs);
            return true;
        }

        /**
         * Converts aggregated BOM item entries into AE2 GenericStack pattern ingredient slots.
         *
         * @param summary BOM summary containing aggregated items
         * @return nested list of generic stacks formatted for AE2 pattern encoding
         */
        public static List<List<GenericStack>> buildPatternIngredients(ApiCatalogParts.Summary summary) {
            if (summary == null) return List.of();
            List<List<GenericStack>> inputs = new ArrayList<>();
            for (ApiCatalogParts.Summary.BOMItemEntry item : summary.aggregatedItems()) {
                ItemStack stack = item.resolveItemStack();
                if (stack.isEmpty()) continue;
                inputs.add(List.of(new GenericStack(AEItemKey.of(stack), item.totalAmount())));
            }
            return inputs;
        }
    }

    /**
     * Client-side holder managing the most recently calculated AE2 autocrafting plan ETA and bottleneck details.
     */
    public static final class Eta {
        private static final Eta INSTANCE = new Eta();

        private volatile IntegrationAe2.PlanResult currentResult = IntegrationAe2.PlanResult.EMPTY;

        private Eta() {}

        public static Eta getInstance() {
            return INSTANCE;
        }

        public IntegrationAe2.PlanResult getCurrentResult() {
            return currentResult != null ? currentResult : IntegrationAe2.PlanResult.EMPTY;
        }

        public void clear() {
            this.currentResult = IntegrationAe2.PlanResult.EMPTY;
        }
    }
}
