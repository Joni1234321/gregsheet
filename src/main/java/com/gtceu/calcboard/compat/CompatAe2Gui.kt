package com.gtceu.calcboard.compat
import appeng.api.crafting.PatternDetailsHelper
import appeng.api.stacks.*
import appeng.integration.modules.jeirei.EncodingHelper
import appeng.menu.me.items.PatternEncodingTermMenu
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.*
import com.gtceu.calcboard.client.ClientDialogMachine.Companion.line
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreUtil.ModCompat
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.text
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import net.minecraftforge.client.event.ScreenEvent
import net.minecraftforge.event.entity.player.ItemTooltipEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
/** AE2 screens: the crafting time banner, pattern tooltips, Shift+A pattern pages, and parts list to pattern. */
object CompatAe2Gui {
    /** AE2 Crafting Confirm banner: time and slowest step (click opens its page); also a pattern tooltip line. */
    object CraftConfirm {
        /** Holds the link to the slowest step's page, as drawn last frame. */
        val kit = Kit()
        val craftConfirmScreenClass = Reflect.cls("appeng.client.gui.me.crafting.CraftConfirmScreen", "appeng.client.gui.me.CraftConfirmScreen")
        val menuClass = Reflect.cls("appeng.menu.me.crafting.CraftConfirmMenu")
        val getCpuCoProcessorsMethod = Reflect.method(menuClass, "getCpuCoProcessors")
        val getPlanMethod = Reflect.method(menuClass, "getPlan")
        val getEntriesMethod = Reflect.method(Reflect.cls("appeng.menu.me.crafting.CraftingPlanSummary"), "getEntries")
        val entryClass = Reflect.cls("appeng.menu.me.crafting.CraftingPlanSummaryEntry")
        val getCraftAmountMethod = Reflect.method(entryClass, "getCraftAmount")
        val getWhatMethod = Reflect.method(entryClass, "getWhat")
        var lastEvaluatedPlan: Any? = null
        var cachedPlanResult: CompatAe2.PlanResult? = null
        fun isCraftConfirmScreen(screen: Screen?) = craftConfirmScreenClass?.isInstance(screen) == true

        @SubscribeEvent @JvmStatic fun onScreenRender(event: ScreenEvent.Render.Post) {
            if (!ModCompat.isAe2Loaded() || !isCraftConfirmScreen(event.screen)) return
            val screen = event.screen as AbstractContainerScreen<*>
            val eta = evaluateFromMenu(screen.menu)
            val k = kit.begin(event.guiGraphics, event.mouseX, event.mouseY)
            if (eta != null && eta.totalDurationTicks > 0) renderEtaPanel(k, screen, eta)
        }

        @SubscribeEvent @JvmStatic fun onScreenMouseClicked(event: ScreenEvent.MouseButtonPressed.Pre) {
            if (!ModCompat.isAe2Loaded() || !isCraftConfirmScreen(event.screen)) return
            if (kit.click(event.mouseX, event.mouseY)) event.setCanceled(true)
        }

        @SubscribeEvent @JvmStatic fun onItemTooltip(event: ItemTooltipEvent) {
            if (!ModCompat.isAe2Loaded()) return
            val stack = event.itemStack
            try { if (stack.isEmpty || !PatternDetailsHelper.isEncodedPattern(stack)) return } catch (ignored: Throwable) { return }
            val bound = CompatAe2.Patterns.getDirectBoundPage(CompatAe2.PatternId.of(stack))
            event.toolTip.add(if (bound != null) line(Theme.INPUT, text("gui.gtcalcboard.ae2.tooltip.linked_page", bound.name)) else line(Theme.MUTED, text("gui.gtcalcboard.ae2.tooltip.create_hint")))
        }

        /** Reads the plan from AE2's menu by reflection; the estimate is cached until the plan changes. */
        fun evaluateFromMenu(menu: AbstractContainerMenu?): CompatAe2.PlanResult? {
            if (menu == null || getPlanMethod == null || getEntriesMethod == null) return null
            try {
                val planSummary = getPlanMethod.invoke(menu)
                if (planSummary != null && planSummary === lastEvaluatedPlan && cachedPlanResult != null) return cachedPlanResult
                lastEvaluatedPlan = planSummary
                cachedPlanResult = null
                if (planSummary == null) return null
                val coProcessors = if (getCpuCoProcessorsMethod != null) getCpuCoProcessorsMethod.invoke(menu) as Int else 0
                val entries = getEntriesMethod.invoke(planSummary) as List<*>?
                if (blank(entries)) return null
                val patternCounts = HashMap<CompatAe2.PatternId, Long>()
                for (entry in entries!!) { if (entry != null) addEntry(entry, patternCounts) }
                cachedPlanResult = CompatAe2.PlanEvaluator.evaluatePatternCounts(patternCounts, coProcessors)
                return cachedPlanResult
            } catch (t: Throwable) { return null }
        }

        fun addEntry(entry: Any, map: MutableMap<CompatAe2.PatternId, Long>) {
            try {
                val craftAmountMethod = getCraftAmountMethod ?: entry.javaClass.getMethod("getCraftAmount")
                val whatMethod = getWhatMethod ?: entry.javaClass.getMethod("getWhat")
                val craftAmount = craftAmountMethod.invoke(entry) as Long
                if (craftAmount <= 0) return
                when (val aeKey = whatMethod.invoke(entry)) {
                    is AEItemKey -> {
                        val itemId = keyOf(aeKey.item)
                        val icon = aeKey.toStack(1)
                        map[CompatAe2.PatternId(itemId.toString(), icon.hoverName.string, icon, itemId)] = craftAmount
                    }
                    is AEFluidKey -> {
                        val fluidId = keyOf(aeKey.fluid)
                        map[CompatAe2.PatternId(fluidId.toString(), aeKey.displayName.string, ItemStack.EMPTY, fluidId)] = craftAmount
                    }
                    null -> {}
                    else -> map[CompatAe2.PatternId.ofKey(aeKey.toString(), aeKey.toString(), null)] = craftAmount
                }
            } catch (ignored: Throwable) {}
        }

        fun isLinked(pageId: String) = pageId.isNotEmpty() && CompatAe2.Patterns.isPageBound(pageId)

        fun renderEtaPanel(k: Kit, screen: AbstractContainerScreen<*>, eta: CompatAe2.PlanResult) {
            val top = screen.guiTop
            val linked = eta.steps.count { isLinked(it.boundPageId) }
            val x = screen.guiLeft
            val y = if (top >= 28) top - 28 else top + screen.ySize + 2
            val w = Math.max(220, screen.xSize)
            k.panel(x, y, w, 26)
            val title = text("gui.gtcalcboard.ae2.eta.title", eta.formattedEta)
            k.text(title, x + 6, y + 4, Theme.TEXT)
            if (linked > 0) k.textRight("$linked " + text("gui.gtcalcboard.ae2.badge.linked_short"), x + w - 6, y + 4, Theme.MUTED)
            renderSlowestStep(k, x + 4, y + 13, w - 8, eta)
            if (k.hover(x, y, w, 12)) {
                val lines = arrayListOf<Component>(line(Theme.TEXT, title))
                if (eta.coProcessors > 0) lines.add(line(Theme.MUTED, text("gui.gtcalcboard.ae2.eta.coprocessors", eta.coProcessors)))
                for (step in eta.steps) {
                    val stepLinked = isLinked(step.boundPageId)
                    lines.add(line(Theme.MUTED, step.stepName + " x" + step.totalCount + ": " + CompatAe2.PlanEvaluator.formatEtaDuration(step.totalDurationTicks / TICKS_PER_SECOND)).append(line(if (stepLinked) Theme.INPUT else Theme.FAINT, " (" + (if (stepLinked) step.boundPageName else text("gui.gtcalcboard.ae2.eta.standard")) + ")")))
                }
                lines.add(line(Theme.FAINT, text("gui.gtcalcboard.ae2.eta.disclaimer")))
                k.g.renderComponentTooltip(k.font, lines, k.mouseX, k.mouseY)
            }
        }

        /** The slowest step's name; a click opens its linked page, if it has one. */
        fun renderSlowestStep(k: Kit, x: Int, y: Int, w: Int, eta: CompatAe2.PlanResult) {
            val label = ClientDialogAddons.ellipsize(k.font, text("gui.gtcalcboard.ae2.eta.slowest", eta.bottleneckName.ifEmpty { text("gui.gtcalcboard.ae2.eta.standard") }), w - 4)
            val page = if (isLinked(eta.bottleneckPageId)) CoreStorage.getInstance().pageManager.getPage(eta.bottleneckPageId).orElse(null) else null
            if (page == null) {
                k.text(label, x + 2, y + 2, Theme.MUTED)
                return
            }
            val linkW = k.font.width(label) + 4
            if (k.hit(x, y, linkW, 11) { if (CoreStorage.getInstance().pageManager.openPage(page.id)) ClientGuiScreen.openScreen(Minecraft.getInstance().screen) }) {
                Theme.hoverBox(k.g, x, y, linkW, 11)
                k.g.renderComponentTooltip(k.font, listOf<Component>(line(Theme.TEXT, page.name), line(Theme.MUTED, text("gui.gtcalcboard.ae2.eta.bottleneck.click"))), k.mouseX, k.mouseY)
            }
            k.text(label, x + 2, y + 2, Theme.INPUT)
        }
    }

    /** Shift+A on a pattern or in the Pattern Encoding Terminal opens its page, making one first if needed. */
    object PatternTerm {
        val patternTermScreenClass = Reflect.cls("appeng.client.gui.me.items.PatternEncodingTermScreen", "appeng.client.gui.me.PatternEncodingTermScreen")

        @JvmStatic fun tryHandlePatternShortcut(screen: Screen?, mouseX: Double, mouseY: Double): Boolean {
            if (!ModCompat.isAe2Loaded() || screen !is AbstractContainerScreen<*>) return false
            val hoveredSlot = screen.slotUnderMouse
            if (hoveredSlot != null && hoveredSlot.hasItem() && PatternDetailsHelper.isEncodedPattern(hoveredSlot.item)) {
                val stack = hoveredSlot.item
                CompatAe2.Patterns.getBoundPage(CompatAe2.PatternId.of(stack))?.let {
                    switchToPage(it, screen)
                    return true
                }
                CompatAe2.PageGenerator.createPageFromPatternStack(stack, Minecraft.getInstance().level)?.let {
                    announce(it, screen, "gui.gtcalcboard.ae2.pattern_page_created")
                    return true
                }
            }
            val termMenu = screen.menu as? PatternEncodingTermMenu
            if (!isPatternEncodingScreen(screen) || termMenu == null) return false
            val pattern = CompatAe2.PageGenerator.readTerminal(termMenu)
            val existing = CompatAe2.Patterns.getBoundPage(pattern.patternId)
            if (existing != null) switchToPage(existing, screen)
            else announce(CompatAe2.PageGenerator.buildAndRegisterPage(pattern.patternId, pattern.inputs, pattern.outputs), screen, "gui.gtcalcboard.ae2.pattern_page_created")
            return true
        }

        fun switchToPage(page: CoreStoragePages.Page, screen: Screen) {
            CoreStorage.getInstance().pageManager.openPage(page.id)
            announce(page, screen, "gui.gtcalcboard.toast.switched_to_page")
        }

        /** Clicks, says in chat which page it is, and opens the board. */
        fun announce(page: CoreStoragePages.Page, screen: Screen, messageKey: String) {
            val mc = Minecraft.getInstance()
            mc.player?.playSound(SoundEvents.UI_BUTTON_CLICK.get(), 0.6f, 1.0f)
            mc.player?.sendSystemMessage(Component.translatable(messageKey, page.name))
            ClientGuiScreen.openScreen(screen)
        }

        @JvmStatic fun isPatternEncodingScreen(screen: Screen?) = patternTermScreenClass?.isInstance(screen) == true
    }

    /** Puts the parts list (minus the parts marked ready) into the open Pattern Encoding Terminal as a processing pattern. */
    object Transfer {
        @JvmStatic fun transferBoMToPatternTerminal(screen: Screen?, summary: CoreCatalogParts.Summary?, preparedItemIds: Set<ResourceLocation>): Boolean {
            if (!ModCompat.isAe2Loaded() || summary == null) return false
            val termMenu = (screen as? AbstractContainerScreen<*>)?.menu as? PatternEncodingTermMenu ?: return false
            val remaining = summary.filterPrepared(preparedItemIds)
            if (remaining.aggregatedItems.isEmpty()) return false
            EncodingHelper.encodeProcessingRecipe(termMenu, remaining.aggregatedItems.mapNotNull { item -> item.resolveItemStack().takeIf { !it.isEmpty }?.let { listOf(GenericStack(AEItemKey.of(it), item.totalAmount.toLong())) } }, listOf())
            return true
        }
    }
}
