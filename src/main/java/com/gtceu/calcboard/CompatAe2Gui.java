package com.gtceu.calcboard;

import appeng.api.crafting.PatternDetailsHelper;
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
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/** AE2 screens: the crafting time banner, pattern tooltips, Shift+A pattern pages, and parts list to pattern. */
public final class CompatAe2Gui {
    private CompatAe2Gui() {}

    static Class<?> resolveClass(String... candidates) {
        for (String candidate : candidates) {
            try {
                return Class.forName(candidate);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static void playClick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.6f, 1.0f);
    }

    /**
     * On AE2's Crafting Confirm screen: a banner above it with the estimated time and the slowest step, which opens
     * its linked page when clicked. Also adds a line to encoded pattern tooltips.
     */
    public static class CraftConfirm {

        private record Badge(int x, int y, int w, int h, String pageId) {}

        /** The clickable bottleneck link drawn last frame, or null. */
        private static Badge bottleneckBadge;

        private static final Class<?> craftConfirmScreenClass = resolveClass(
                "appeng.client.gui.me.crafting.CraftConfirmScreen", "appeng.client.gui.me.CraftConfirmScreen");
        private static Method getPlanMethod;
        private static Method getEntriesMethod;
        private static Method getCpuCoProcessorsMethod;
        private static Method getCraftAmountMethod;
        private static Method getWhatMethod;

        private static Object lastEvaluatedPlan;
        private static CompatAe2.PlanResult cachedPlanResult;

        static {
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
        }

        private static Method resolveMethod(Class<?> targetClass, String name) {
            try {
                return targetClass.getMethod(name);
            } catch (Throwable ignored) {
                return null;
            }
        }

        private static boolean isCraftConfirmScreen(Screen screen) {
            return craftConfirmScreenClass != null && craftConfirmScreenClass.isInstance(screen);
        }

        @SubscribeEvent
        public static void onScreenRender(ScreenEvent.Render.Post event) {
            if (!CoreUtil.ModCompat.isAe2Loaded() || !isCraftConfirmScreen(event.getScreen())) return;
            AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) event.getScreen();
            CompatAe2.PlanResult eta = evaluateFromMenu(screen.getMenu());
            if (eta == null || eta.totalDurationTicks() <= 0) {
                bottleneckBadge = null;
                return;
            }
            renderEtaPanel(event.getGuiGraphics(), Minecraft.getInstance().font, screen, event.getMouseX(), event.getMouseY(), eta);
        }

        @SubscribeEvent
        public static void onScreenMouseClicked(ScreenEvent.MouseButtonPressed.Pre event) {
            if (!CoreUtil.ModCompat.isAe2Loaded() || !isCraftConfirmScreen(event.getScreen())) return;
            Badge b = bottleneckBadge;
            double mx = event.getMouseX();
            double my = event.getMouseY();
            if (b == null || mx < b.x() || mx > b.x() + b.w() || my < b.y() || my > b.y() + b.h()) return;

            event.setCanceled(true);
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || b.pageId().isEmpty() || CoreStorage.getInstance().pageManager.getPage(b.pageId()).isEmpty()) return;
            if (CoreStorage.getInstance().pageManager.openPage(b.pageId())) {
                playClick();
                ClientGuiScreen.openScreen(mc.screen);
            }
        }

        @SubscribeEvent
        public static void onItemTooltip(ItemTooltipEvent event) {
            if (!CoreUtil.ModCompat.isAe2Loaded()) return;
            ItemStack stack = event.getItemStack();
            try {
                if (stack.isEmpty() || !PatternDetailsHelper.isEncodedPattern(stack)) return;
            } catch (Throwable ignored) {
                return;
            }
            Optional<CoreStoragePages.Page> bound = CompatAe2.Patterns.getInstance().getDirectBoundPage(CompatAe2.PatternId.of(stack));
            event.getToolTip().add(bound.isPresent()
                    ? Component.literal("§b⚡ " + Component.translatable("gui.gtcalcboard.ae2.tooltip.linked_page", bound.get().name).getString())
                    : Component.literal("§8• " + Component.translatable("gui.gtcalcboard.ae2.tooltip.create_hint").getString()));
        }

        /** Reads the plan from AE2's menu by reflection; the estimate is cached until the plan changes. */
        private static CompatAe2.PlanResult evaluateFromMenu(AbstractContainerMenu menu) {
            if (menu == null || getPlanMethod == null || getEntriesMethod == null) return null;
            try {
                Object planSummary = getPlanMethod.invoke(menu);
                if (planSummary != null && planSummary == lastEvaluatedPlan && cachedPlanResult != null) {
                    return cachedPlanResult;
                }
                lastEvaluatedPlan = planSummary;
                cachedPlanResult = null;
                if (planSummary == null) return null;

                int coProcessors = getCpuCoProcessorsMethod != null ? (int) getCpuCoProcessorsMethod.invoke(menu) : 0;
                List<?> entries = (List<?>) getEntriesMethod.invoke(planSummary);
                if (entries == null || entries.isEmpty()) return null;

                Map<CompatAe2.PatternId, Long> patternCounts = new HashMap<>();
                for (Object entry : entries) {
                    if (entry != null) addEntry(entry, patternCounts);
                }
                cachedPlanResult = CompatAe2.PlanEvaluator.evaluatePatternCounts(patternCounts, coProcessors);
                return cachedPlanResult;
            } catch (Throwable t) {
                return null;
            }
        }

        private static void addEntry(Object entry, Map<CompatAe2.PatternId, Long> map) {
            try {
                Method craftAmountMethod = getCraftAmountMethod != null ? getCraftAmountMethod : entry.getClass().getMethod("getCraftAmount");
                Method whatMethod = getWhatMethod != null ? getWhatMethod : entry.getClass().getMethod("getWhat");
                long craftAmount = (long) craftAmountMethod.invoke(entry);
                if (craftAmount <= 0) return;

                Object aeKey = whatMethod.invoke(entry);
                if (aeKey instanceof AEItemKey ak) {
                    ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(ak.getItem());
                    ItemStack icon = ak.toStack(1);
                    map.put(new CompatAe2.PatternId(itemId.toString(), icon.getHoverName().getString(), icon, itemId), craftAmount);
                } else if (aeKey instanceof AEFluidKey fk) {
                    ResourceLocation fluidId = ForgeRegistries.FLUIDS.getKey(fk.getFluid());
                    map.put(new CompatAe2.PatternId(fluidId.toString(), fk.getDisplayName().getString(), ItemStack.EMPTY, fluidId), craftAmount);
                } else if (aeKey != null) {
                    map.put(CompatAe2.PatternId.ofKey(aeKey.toString(), aeKey.toString(), null), craftAmount);
                }
            } catch (Throwable ignored) {
            }
        }

        private static boolean isLinked(String pageId) {
            return !pageId.isEmpty() && CompatAe2.Patterns.getInstance().isPageBound(pageId);
        }

        private static void renderEtaPanel(GuiGraphics graphics, Font font, AbstractContainerScreen<?> screen, int mouseX, int mouseY, CompatAe2.PlanResult eta) {
            int top = screen.getGuiTop();
            int boundCount = (int) eta.steps().stream().filter(step -> isLinked(step.boundPageId())).count();
            boolean hasLinkedGraphs = boundCount > 0;

            int panelW = Math.max(220, screen.getXSize());
            int panelH = 26;
            int panelX = screen.getGuiLeft();
            int panelY = top >= 28 ? top - 28 : top + screen.getYSize() + 2;

            graphics.fill(panelX, panelY, panelX + panelW, panelY + panelH, hasLinkedGraphs ? 0xEE0B1626 : 0xDD121A24);
            graphics.renderOutline(panelX, panelY, panelW, panelH, hasLinkedGraphs ? 0xFF0284C7 : 0xFF3D4455);

            String title = "§b⚡ " + Component.translatable("gui.gtcalcboard.ae2.eta.title", eta.formattedEta()).getString();
            String etaText = title;
            if (hasLinkedGraphs) {
                etaText += " §7(" + boundCount + " " + Component.translatable("gui.gtcalcboard.ae2.badge.linked_short").getString() + ")";
            }
            graphics.drawString(font, etaText, panelX + 6, panelY + 4, 0xFFFFFFFF, false);

            renderBottleneckButton(graphics, font, panelX, panelY + 14, panelW, mouseX, mouseY, eta);

            if (mouseX >= panelX && mouseX <= panelX + 160 && mouseY >= panelY && mouseY <= panelY + 13) {
                List<Component> lines = new ArrayList<>();
                lines.add(Component.literal(title));
                if (eta.coProcessors() > 0) {
                    lines.add(Component.literal("§7" + Component.translatable("gui.gtcalcboard.ae2.eta.coprocessors", eta.coProcessors()).getString()));
                }
                for (CompatAe2.PlanStep step : eta.steps()) {
                    String stepTime = CompatAe2.PlanEvaluator.formatEtaDuration(step.totalDurationTicks() / 20.0);
                    String boundBadge = isLinked(step.boundPageId()) ? " §b[⚡ " + step.boundPageName() + "]" : " §8(Standard)";
                    lines.add(Component.literal("§7• " + step.stepName() + " x" + step.totalCount() + ": §f" + stepTime + boundBadge));
                }
                lines.add(Component.literal("§8§m----------------------------------------"));
                lines.add(Component.literal("§8* " + Component.translatable("gui.gtcalcboard.ae2.eta.disclaimer").getString()));
                graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            }
        }

        private static void renderBottleneckButton(GuiGraphics graphics, Font font, int panelX, int btnY, int panelW, int mouseX, int mouseY, CompatAe2.PlanResult eta) {
            String bName = eta.bottleneckName().isEmpty() ? "Standard" : eta.bottleneckName();
            String displayBName = font.plainSubstrByWidth(bName, panelW - 35);
            if (!displayBName.equals(bName) && displayBName.length() > 3) {
                displayBName = displayBName.substring(0, displayBName.length() - 3) + "...";
            }
            int btnX = panelX + 4;

            Optional<CoreStoragePages.Page> page = eta.hasBottleneckPage() && CompatAe2.Patterns.getInstance().isPageBound(eta.bottleneckPageId())
                    ? CoreStorage.getInstance().pageManager.getPage(eta.bottleneckPageId()) : Optional.empty();
            if (page.isEmpty()) {
                graphics.drawString(font, "§7↔ " + displayBName, btnX + 3, btnY, 0xFFAAAAAA, false);
                bottleneckBadge = null;
                return;
            }

            String fullStr = "§e↔ " + displayBName + " §a↗";
            int btnW = font.width(fullStr) + 6;
            int btnH = 10;
            if (mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH) {
                graphics.fill(btnX, btnY - 1, btnX + btnW, btnY + btnH, 0x4438BDF8);
                graphics.renderOutline(btnX, btnY - 1, btnW, btnH + 1, 0xFF38BDF8);
                graphics.renderComponentTooltip(font, List.of(
                        Component.literal("§b⚡ " + page.get().name),
                        Component.literal("§7" + Component.translatable("gui.gtcalcboard.ae2.eta.bottleneck.click").getString())), mouseX, mouseY);
            }
            graphics.drawString(font, fullStr, btnX + 3, btnY, 0xFFFFFFFF, false);
            bottleneckBadge = new Badge(btnX, btnY, btnW, btnH, eta.bottleneckPageId());
        }
    }

    /** Shift+A on a pattern or in the Pattern Encoding Terminal opens its page, making one first if needed. */
    public static class PatternTerm {

        private static final Class<?> patternTermScreenClass = resolveClass(
                "appeng.client.gui.me.items.PatternEncodingTermScreen", "appeng.client.gui.me.PatternEncodingTermScreen");

        public static boolean tryHandlePatternShortcut(Screen screen, double mouseX, double mouseY) {
            if (!CoreUtil.ModCompat.isAe2Loaded() || !(screen instanceof AbstractContainerScreen<?> containerScreen)) return false;

            Slot hoveredSlot = containerScreen.getSlotUnderMouse();
            if (hoveredSlot != null && hoveredSlot.hasItem() && PatternDetailsHelper.isEncodedPattern(hoveredSlot.getItem())) {
                ItemStack stack = hoveredSlot.getItem();
                Optional<CoreStoragePages.Page> existing = CompatAe2.Patterns.getInstance().getBoundPage(stack);
                if (existing.isPresent()) {
                    switchToPage(existing.get(), screen);
                    return true;
                }
                CoreStoragePages.Page page = CompatAe2.PageGenerator.createPageFromPatternStack(stack, Minecraft.getInstance().level);
                if (page != null) {
                    openNewPage(page, screen);
                    return true;
                }
            }

            if (!isPatternEncodingScreen(screen) || !(containerScreen.getMenu() instanceof PatternEncodingTermMenu termMenu)) return false;
            var pattern = CompatAe2.PageGenerator.readTerminal(termMenu);
            Optional<CoreStoragePages.Page> existing = CompatAe2.Patterns.getInstance().getBoundPage(pattern.patternId());
            if (existing.isPresent()) {
                switchToPage(existing.get(), screen);
            } else {
                openNewPage(CompatAe2.PageGenerator.createPage(pattern), screen);
            }
            return true;
        }

        private static void openNewPage(CoreStoragePages.Page page, Screen screen) {
            Minecraft mc = Minecraft.getInstance();
            playClick();
            if (mc.player != null) mc.player.sendSystemMessage(Component.translatable("gui.gtcalcboard.ae2.pattern_page_created", page.name));
            ClientGuiScreen.openScreen(screen);
        }

        private static void switchToPage(CoreStoragePages.Page page, Screen screen) {
            CoreStorage.getInstance().pageManager.openPage(page.id);
            Minecraft mc = Minecraft.getInstance();
            playClick();
            if (mc.player != null) mc.player.sendSystemMessage(Component.translatable("gui.gtcalcboard.toast.switched_to_page", page.name));
            ClientGuiScreen.openScreen(screen);
        }

        public static boolean isPatternEncodingScreen(Screen screen) {
            return patternTermScreenClass != null && patternTermScreenClass.isInstance(screen);
        }
    }

    /** Puts the parts list (minus the parts marked ready) into the open Pattern Encoding Terminal as a processing pattern. */
    public static final class Transfer {

        private Transfer() {}

        public static boolean transferBoMToPatternTerminal(Screen screen, CoreCatalogParts.Summary summary, Set<ResourceLocation> preparedItemIds) {
            if (!CoreUtil.ModCompat.isAe2Loaded() || summary == null) return false;
            if (!(screen instanceof AbstractContainerScreen<?> containerScreen)) return false;
            if (!(containerScreen.getMenu() instanceof PatternEncodingTermMenu termMenu)) return false;

            CoreCatalogParts.Summary remaining = summary.filterPrepared(preparedItemIds);
            if (remaining.aggregatedItems().isEmpty()) return false;

            List<List<GenericStack>> inputs = new ArrayList<>();
            for (CoreCatalogParts.Summary.BOMItemEntry item : remaining.aggregatedItems()) {
                ItemStack stack = item.resolveItemStack();
                if (!stack.isEmpty()) inputs.add(List.of(new GenericStack(AEItemKey.of(stack), item.totalAmount())));
            }
            EncodingHelper.encodeProcessingRecipe(termMenu, inputs, List.of());
            return true;
        }
    }
}
