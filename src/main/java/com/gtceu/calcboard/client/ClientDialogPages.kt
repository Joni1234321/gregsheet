package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.CompatAe2
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.function.BiConsumer
import kotlin.math.min
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import org.lwjgl.glfw.GLFW
object ClientDialogPages {
    fun contains(text: String?, query: String) = text != null && lower(text).contains(query)

    /** A list pop-up that filters as you type; arrows move, Enter or a click picks. Lang keys share the prefix. */
    abstract class PickList<T>(parent: ClientGuiScreen, val keyPrefix: String, val fullW: Int) : ClientDialog.Popup(parent, fullW, 220) {
        companion object { const val ROW_H = 20 }
        val scroll = ClientDialog.Scroll()
        var selectedIndex = 0
        val results = ArrayList<T>()
        val searchBox: EditBox = ClientGuiDock.newField(Component.translatable(keyPrefix + "hint"), 64).apply { setResponder { updateSearchResults() } }
        /** Fills `results` for the lowercase query. */
        abstract fun fillResults(query: String)
        abstract fun drawRow(k: Kit, item: T, x: Int, y: Int, w: Int)
        abstract fun onPick(item: T)

        fun open() {
            fitSize(fullW, 220)
            visible = Toggle.ON
            scroll.toTop()
            searchBox.value = ""
        }

        fun updateSearchResults() {
            results.clear()
            fillResults(lower(searchBox.value.trim()))
            selectedIndex = 0
        }

        fun pick(item: T) {
            onPick(item)
            close()
        }

        /** The name and a fainter note on the same line, up to the given right edge. */
        fun drawName(k: Kit, name: String, nameColor: Int, note: String, x: Int, y: Int, right: Int) {
            val end = k.text(k.fit(name, right - x), x, y, nameColor)
            if (right - end > 24) k.text(k.fit(note, right - end - 8), end + 8, y, Theme.FAINT)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, text(keyPrefix + "title"))
            searchBox.isFocused = true
            k.input(searchBox, x + 10, y + 26, w - 20, 16)
            val listY = y + 46
            val listH = h - 64
            k.list(scroll, results, x + 10, listY, w - 20, listH, ROW_H) { item, i, rx, ry, rw ->
                k.row(rx, ry, rw, ROW_H, if (i == selectedIndex) Toggle.ON else Toggle.OFF) { pick(item) }
                drawRow(k, item, rx, ry, rw)
            }
            if (results.isEmpty()) k.textCenter(text(keyPrefix + "no_results"), x + w / 2, listY + listH / 2 - 4, Theme.MUTED)
            hint(k, text(keyPrefix + "keys"))
        }

        override fun closesOnOutsideClick() = true
        override fun enter() { if (results.isNotEmpty()) pick(results[selectedIndex]) }

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (keyCode != GLFW.GLFW_KEY_UP && keyCode != GLFW.GLFW_KEY_DOWN) return super.keyPressed(keyCode, scanCode, modifiers)
            if (results.isNotEmpty()) {
                selectedIndex = Math.floorMod(selectedIndex + (if (keyCode == GLFW.GLFW_KEY_UP) -1 else 1), results.size)
                scroll.show(selectedIndex)
            }
            return true
        }
    }

    /** Picks a source junction on another page; filters by page, folder, junction or resource name. */
    class SourceSearch(parent: ClientGuiScreen) : PickList<SourceSearch.SourceCandidate>(parent, "gui.gtcalcboard.cross_page_search.", 400) {
        class SourceCandidate(val page: CoreStoragePages.Page, val junctionNode: CoreModelNode, val resource: CoreModelRecipe.Stack?, val surplus: Double, val matchesTargetResource: Toggle)
        var target: CoreModelRecipe.Stack? = null
        var selectedPageId: String? = null
        var selectedNodeId: String? = null
        var onSelect: BiConsumer<String, String>? = null
        val allCandidates = ArrayList<SourceCandidate>()

        fun open(consumerNode: CoreModelNode?, initialPageId: String?, initialNodeId: String?, onSelect: BiConsumer<String, String>?) {
            target = consumerNode?.junctionIngredient
            selectedPageId = initialPageId
            selectedNodeId = initialNodeId
            this.onSelect = onSelect
            allCandidates.clear()
            val active = CoreStorage.getInstance().pageManager.activePage
            for (page in CoreStorage.getInstance().pageManager.pages) {
                if (page === active) continue
                for (node in page.graph.nodes) {
                    if (!node.isJunction) continue
                    val stack = node.junctionIngredient
                    allCandidates.add(SourceCandidate(page, node, stack, CoreSolverWorkspace.calculateSourceJunctionMetrics(page, node).availableSurplus, if (target?.matches(stack) == true) Toggle.ON else Toggle.OFF))
                }
            }
            open()
        }

        override fun fillResults(query: String) {
            for (c in allCandidates) {
                if (target != null && query.isEmpty() && c.matchesTargetResource == Toggle.OFF) continue
                if (query.isEmpty() || contains(c.page.name, query) || contains(c.page.folderPath, query) || contains(c.junctionNode.name, query) || c.resource?.let { contains(it.getDisplayName(), query) } == true) { results.add(c) }
            }
            // Candidates carrying the wanted resource come first; the sort keeps the order otherwise.
            results.sortBy { it.matchesTargetResource == Toggle.OFF }
        }

        override fun drawRow(k: Kit, item: SourceCandidate, x: Int, y: Int, w: Int) {
            val resource = item.resource
            if (resource != null) ClientRender.Ingredients.render(k.g, resource, x + 5, y + 2)
            val hasSurplus = item.surplus > EPS
            val rateX = k.textRight((if (hasSurplus) "+" else "") + ClientGuiFormat.formatRate(if (hasSurplus) item.surplus else 0.0, resource), x + w - 6, y + 6, if (hasSurplus) Theme.POWER else Theme.FAINT)
            val current = item.page.id == selectedPageId && item.junctionNode.id == selectedNodeId
            drawName(k, resource?.getDisplayName() ?: text("gui.gtcalcboard.cross_page_search.any_resource"), if (current) Theme.POWER else Theme.TEXT, item.page.name + " > " + (item.junctionNode.name ?: item.junctionNode.id), x + 26, y + 6, rateX - 8)
        }

        override fun onPick(item: SourceCandidate) { onSelect?.accept(item.page.id, item.junctionNode.id) }
    }

    /** Jumps to a page by typing part of its name or folder. */
    class QuickSwitcher(parent: ClientGuiScreen) : PickList<CoreStoragePages.Page>(parent, "gui.gtcalcboard.quick_switcher.", 340) {
        override fun fillResults(query: String) { CoreStorage.getInstance().pageManager.pages.filterTo(results) { contains(it.name, query) || contains(it.folderPath, query) } }

        override fun drawRow(k: Kit, item: CoreStoragePages.Page, x: Int, y: Int, w: Int) {
            val icon = item.effectiveRepresentativeIcon
            if (!icon.isEmpty) k.g.renderItem(icon, x + 5, y + 2)
            val ae2 = CompatAe2.Patterns.isPageBound(item.id) && !item.name.startsWith("[AE2]")
            drawName(k, (if (ae2) "[AE2] " else "") + item.name, if (item === CoreStorage.getInstance().pageManager.activePage) Theme.POWER else Theme.TEXT, item.folderPath, x + 26, y + 6, x + w - 6)
        }

        override fun onPick(item: CoreStoragePages.Page) {
            parent.openPage(item.id)
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.switched_to_page", item.name))
        }
    }

    /** Moves pages to the Archive, or deletes them for good, and shows the page that is open after it. */
    fun delete(screen: ClientGuiScreen, pageIds: List<String>, forGood: Toggle) {
        val pages = CoreStorage.getInstance().pageManager
        if (forGood == Toggle.ON) pageIds.forEach { pages.removePage(it) }
        else pages.archive(pageIds)
        // These also update the view remembered for when the board reopens.
        val active = pages.activePage
        screen.setPanX(active.panX)
        screen.setPanY(active.panY)
        screen.setZoom(active.zoom)
        screen.pageBrowserDrawer.onPagesDeleted(pageIds)
        screen.rebuildWidgets()
        playSound(SoundEvents.ITEM_BREAK, 1.0F)
    }

    /** Page settings: target voltage tier, energy hatch auto-provisioning, and applying the tier to existing machines. */
    class Settings(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 320, 230) {
        companion object {
            const val CHIP_COLS = 4
            const val CHIP_GAP = 6
            const val CHIP_H = 16
        }

        lateinit var targetPage: CoreStoragePages.Page

        fun open(page: CoreStoragePages.Page) {
            targetPage = page
            visible = Toggle.ON
        }

        fun changed() {
            CoreStorage.getInstance().saveForCurrentContext()
            ClientTutorial.onPageSettingsConfigured()
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, text("gui.gtcalcboard.page_settings.title"))
            val innerX = x + 16
            val innerW = w - 32
            k.box(innerX, y + 28, innerW, 26, Theme.CARD, Theme.CARD_LINE)
            k.text(k.fit(targetPage.name, innerW - 12), innerX + 6, y + 32, Theme.TEXT)
            k.text(k.fit(targetPage.folderPath.ifEmpty { "/" }, innerW - 12), innerX + 6, y + 43, Theme.FAINT)
            // Chip 0 is Auto; chip i is voltage tier i - 1.
            k.text(text("gui.gtcalcboard.page_settings.target_voltage"), innerX, y + 57, Theme.MUTED)
            val chipW = (innerW - CHIP_GAP * (CHIP_COLS - 1)) / CHIP_COLS
            for (i in 0 until 16) {
                val tier = if (i == 0) null else CoreModelTypes.Voltage.getByIndex(i - 1)
                val cx = innerX + (i % CHIP_COLS) * (chipW + CHIP_GAP)
                val cy = y + 68 + (i / CHIP_COLS) * (CHIP_H + 4)
                val hov = k.hit(cx, cy, chipW, CHIP_H) {
                    targetPage.defaultVoltageTier = tier
                    parent.rebuildWidgets()
                    changed()
                }
                ClientDialogDetails.Sections.tierChip(k.g, k.font, tier, cx, cy, chipW, CHIP_H, if (targetPage.defaultVoltageTier == tier) Toggle.ON else Toggle.OFF, if (hov) Toggle.ON else Toggle.OFF, Toggle.OFF)
                if (hov) { k.tooltip = mutableListOf<Component>(if (tier == null) Component.translatable("gui.gtcalcboard.page_settings.target_voltage_auto") else ClientDialog.line(tier.name, fmt("%,d EU/t", tier.voltage), Theme.TEXT)) }
            }
            if (k.checkbox(text("gui.gtcalcboard.page_settings.autohatch_toggle"), innerX, y + 158, innerW, 16, targetPage.autoEquipEnergyHatches) {
                targetPage.autoEquipEnergyHatches = targetPage.autoEquipEnergyHatches.other()
                changed()
            }) { k.tooltip = mutableListOf<Component>(Component.translatable("gui.gtcalcboard.page_settings.autohatch_tooltip")) }
            val applicable = ClientGuiActions.countBatchApplicableNodes(parent.graph, targetPage.defaultVoltageTier)
            k.button(text("gui.gtcalcboard.page_settings.apply_to_existing", applicable), innerX, y + 188, innerW, 22, Kit.Style.PRIMARY, if (targetPage.defaultVoltageTier == null || applicable == 0) null else Runnable {
                parent.actionHandler.batchApplyPageTargetVoltage()
                ClientTutorial.onPageSettingsConfigured()
            })
            if (k.hover(innerX, y + 188, innerW, 22)) k.tooltip = mutableListOf<Component>(Component.translatable("gui.gtcalcboard.page_settings.apply_to_existing_tooltip"))
        }

        override fun closesOnOutsideClick() = true
    }

    /** Shows and removes the link between a page and an AE2 autocrafting pattern. */
    class PatternBinding(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 280, 130) {
        companion object { const val BTN_W = 80 }
        lateinit var targetPage: CoreStoragePages.Page

        fun open(page: CoreStoragePages.Page) {
            targetPage = page
            w = min(280, parent.width - 24)
            visible = Toggle.ON
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, text("gui.gtcalcboard.ae2.pattern.bind_title"))
            k.text(k.fit(text("gui.gtcalcboard.ae2.pattern.page", targetPage.name), w - 24), x + 12, y + 28, Theme.TEXT)
            val entry: CompatAe2.Binding? = CompatAe2.Patterns.getBindingForPage(targetPage.id).orElse(null)
            val btnY = y + h - 30
            if (entry != null) {
                k.text(text("gui.gtcalcboard.ae2.pattern.bound_to", entry.patternId.displayName), x + 12, y + 46, Theme.POWER)
                k.text(k.fit(entry.patternId.key, w - 54), x + 12, y + 62, Theme.FAINT)
                if (!entry.patternId.outputIcon.isEmpty) { k.g.renderItem(entry.patternId.outputIcon, x + w - 32, y + 42) }
                k.button(text("gui.gtcalcboard.ae2.pattern.unbind"), x + 12, btnY, BTN_W, 20, Kit.Style.DANGER) {
                    CompatAe2.Patterns.unbindPage(targetPage.id)
                    close()
                }
            } else {
                k.text(text("gui.gtcalcboard.ae2.pattern.no_page"), x + 12, y + 46, Theme.TEXT)
                k.text(text("gui.gtcalcboard.ae2.pattern.how_to_1"), x + 12, y + 62, Theme.MUTED)
                k.text(text("gui.gtcalcboard.ae2.pattern.how_to_2"), x + 12, y + 74, Theme.MUTED)
            }
            // With a binding, Unbind sits left and Close right; without one, Close is centred.
            k.button(text("gui.gtcalcboard.dialog.btn_close"), if (entry != null) x + w - BTN_W - 12 else x + (w - BTN_W) / 2, btnY, BTN_W, 20, this::close)
        }
    }
}
