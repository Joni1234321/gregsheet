package com.gtceu.calcboard.client
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientDialogMachine.Companion.line
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGui.Safety.clickSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreSolverOres.OreChoice
import com.gtceu.calcboard.core.CoreSolverOres.OreSlot
import com.gtceu.calcboard.viewer.Viewer
import net.minecraft.client.gui.components.*
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import org.lwjgl.glfw.GLFW
object ClientDialogEdit {
    fun input(w: Int, h: Int, maxLength: Int, value: String) = EditBox(font, 0, 0, w, h, Component.empty()).apply {
        setMaxLength(maxLength)
        this.value = value
    }

    fun field(box: EditBox, k: Kit, x: Int, y: Int, w: Int) { ClientGuiDock.field(k.g, box, x, y, w, box.height, k.mouseX, k.mouseY, 0f) }

    fun isEnter(keyCode: Int) = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER

    /** Searchable list of the ores a processing line can be swapped to. */
    class SwapOre(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 440, 250) {
        data class Row(val choice: OreChoice, val icon: ItemStack, val name: String)
        /** What the line makes after swapping to an ore, biggest first; failed when the line can't take it. */
        data class Preview(val outputs: List<Map.Entry<CoreModelRecipe.Stack, Double>>, val failed: Toggle)
        val ores = ArrayList<Row>()
        val previews = HashMap<String, Preview>()
        val results = ArrayList<Row>()
        var loading = Toggle.OFF
        lateinit var slot: OreSlot
        var module: CoreModelNode? = null
        lateinit var searchBox: EditBox
        var selectedIndex = 0
        val scroll = ClientDialog.Scroll()
        /** The page the slot is on: the module's page, or this one. */
        val pageGraph get() = module.let { if (it != null) CoreSolverModules.pageGraph(it) else parent.graph }

        fun open(slot: OreSlot, module: CoreModelNode?) {
            this.slot = slot
            this.module = module
            visible = Toggle.ON
            ores.clear()
            previews.clear()
            searchBox = input(w - 24, 16, 64, "")
            searchBox.setHint(label("swap_ore.hint"))
            searchBox.isFocused = true
            loading = Toggle.ON
            ClientSearch.Cache.ensureGlobalRecipesCachedAsync(null)
            loadWhenReady()
        }

        override fun tick() { if (loading == Toggle.ON) loadWhenReady() }

        fun loadWhenReady() {
            if (ClientSearch.Cache.GLOBAL_CACHED == Toggle.ON) {
                loading = Toggle.OFF
                for (choice in CoreSolverOres(pageGraph!!, ClientSearch.Source()).listOres(slot)) {
                    val icon = stackOf(choice.itemId)
                    ores.add(Row(choice, icon, if (icon.isEmpty) choice.material.replace('_', ' ') else icon.hoverName.string))
                }
                ores.sortWith(compareBy<Row, String>(String.CASE_INSENSITIVE_ORDER) { it.name })
            }
            updateResults()
        }

        fun updateResults() {
            val query = lower(searchBox.value.trim())
            results.clear()
            ores.filterTo(results) { lower(it.name).contains(query) }
            selectedIndex = 0
            scroll.toTop()
        }

        override fun closesOnOutsideClick() = true

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr("swap_ore.title"))
            field(searchBox, k, x + 12, y + 28, w - 24)
            var worked = Toggle.OFF
            k.list(scroll, results, x + 10, y + LIST_TOP, w - 20, LIST_HEIGHT, ROW_HEIGHT) { row, index, rx, ry, rw ->
                k.row(rx, ry, rw, ROW_HEIGHT, toggle(index == selectedIndex)) {
                    selectedIndex = index
                    confirm()
                }
                if (!row.icon.isEmpty) k.g.renderItem(row.icon, rx + 3, ry + 2)
                k.text(font.plainSubstrByWidth(row.name, NAME_W - 26), rx + 24, ry + 6, Theme.TEXT)
                // One preview is worked out per frame, so the list stays smooth while the rest fill in.
                var shown = previews[row.choice.material]
                if (shown == null && worked == Toggle.OFF) {
                    shown = preview(row.choice)
                    previews[row.choice.material] = shown
                    worked = Toggle.ON
                }
                drawOutputs(k, shown, rx + NAME_W - 1, ry, rx + rw - 6)
            }
            if (results.isEmpty()) {
                k.g.drawCenteredString(font, tr(if (loading == Toggle.ON) "swap_ore.loading" else "swap_ore.no_results"), x + w / 2,
                    y + LIST_TOP + LIST_HEIGHT / 2 - 4, Theme.MUTED)
            }
            k.text(tr("swap_ore.select_hint"), x + 12, y + h - 12, Theme.FAINT)
        }

        /** The line's outputs after the swap as icons, with their names and rates on hover. */
        fun drawOutputs(k: Kit, preview: Preview?, x: Int, rowY: Int, right: Int) {
            if (preview == null) {
                k.text("...", x, rowY + 6, Theme.FAINT)
                return
            }
            if (preview.failed == Toggle.ON) {
                k.text(tr("swap_ore.cannot"), x, rowY + 6, Theme.FAINT)
                return
            }
            k.text("\u2192", x, rowY + 6, Theme.MUTED)
            var ix = x + 12
            for ((i, out) in preview.outputs.withIndex()) {
                if (ix + 18 > right && i < preview.outputs.size - 1) {
                    k.text("+" + (preview.outputs.size - i), ix + 2, rowY + 6, Theme.MUTED)
                    break
                }
                ClientRender.Ingredients.render(k.g, out.key, ix, rowY + 1)
                if (k.hover(ix, rowY + 1, 16, 16)) {
                    k.tooltip = listOf(line(Theme.TEXT, out.key.displayName), line(Theme.OUTPUT, ClientGuiFormat.formatRate(out.value, out.key)))
                }
                ix += 18
            }
        }

        /** Swaps a copy of the page to the ore and reads what the line makes then; the real page is not touched. */
        fun preview(choice: OreChoice): Preview {
            try {
                val copy = pageGraph!!.copy()!!
                val machine = copy.findNodeById(slot.machine.id)
                if (machine == null || CoreSolverOres(copy, ClientSearch.Source()).swap(OreSlot(machine, slot.inputIndex), choice.material) == null) {
                    return Preview(listOf(), Toggle.ON)
                }
                return Preview(CoreSolverSummary.computeSummary(copy, Toggle.ON).netOutputs.entries.sortedByDescending { it.value }, Toggle.OFF)
            } catch (e: RuntimeException) {
                CalcBoardMod.LOGGER.warn("[GTCalcBoard] Swap Ore preview failed for {}", choice.material, e)
                return Preview(listOf(), Toggle.ON)
            }
        }

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            when (keyCode) {
                GLFW.GLFW_KEY_ESCAPE -> close()
                GLFW.GLFW_KEY_UP -> moveSelection(-1)
                GLFW.GLFW_KEY_DOWN -> moveSelection(1)
                GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> confirm()
                else -> {
                    val query = searchBox.value
                    searchBox.keyPressed(keyCode, scanCode, modifiers)
                    if (query != searchBox.value) updateResults()
                }
            }
            return true
        }

        override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
            if (searchBox.charTyped(codePoint, modifiers)) updateResults()
            return true
        }

        fun moveSelection(step: Int) {
            if (results.isEmpty()) return
            selectedIndex = Math.floorMod(selectedIndex + step, results.size)
            scroll.show(selectedIndex)
        }

        fun confirm() {
            if (selectedIndex >= results.size) return
            val row = results[selectedIndex]
            close()
            val module = module
            if (module != null) { parent.actionHandler.swapModuleOre(module, slot, row.choice, row.name) }
            else { parent.actionHandler.swapOre(slot, row.choice, row.name) }
        }

        companion object {
            const val ROW_HEIGHT = 20
            const val LIST_TOP = 50
            const val LIST_HEIGHT = 182
            const val NAME_W = 130
        }
    }

    /**
     * Types a rate for one slot of a card, which sets its count and can balance the page around it, or for a row of the Overview, which scales every machine
     * on the page.
     */
    class TargetRate(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 300, 155) {
        /** The machine whose count is set, or null to scale the whole page. */
        var targetNode: CoreModelNode? = null
        lateinit var stack: CoreModelRecipe.Stack
        var side = Side.OUTPUT
        /** What one machine makes or takes at full speed, or what the page makes or takes now. */
        var baseRate = 0.0
        lateinit var rateEditBox: EditBox

        fun open(port: Port) {
            val stack = port.stack ?: return
            val rate = slotRate(port)
            side = port.side
            open(port.node, stack, rate / Math.max(EPS, port.node.machineCount), rate)
        }

        fun open(node: CoreModelNode?, stack: CoreModelRecipe.Stack, baseRate: Double, currentRate: Double) {
            targetNode = node
            this.stack = stack
            this.baseRate = baseRate
            visible = Toggle.ON
            rateEditBox = input(w - 32, 16, 32, "")
            rateEditBox.isFocused = true
            rateEditBox.value = when {
                currentRate <= EPS -> "1.0/s"
                stack.isStressUnit -> ClientGuiFormat.formatRate(currentRate, stack)
                else -> ClientGuiFormat.formatPlainRate(currentRate, stack.type)
            }
        }

        /** Machine count that gives the typed rate (for a page, what every count is multiplied by), exact; null when the text is not a rate. */
        fun requiredCount(): Double? {
            val parsed = ClientGui.RateParser.parseRate(rateEditBox.value, ClientGuiFormat.activeTimeUnit)
            return if (parsed.isEmpty || baseRate <= 0.00001) null else (parsed.asDouble / baseRate).takeIf { it > 0 }
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            val node = targetNode
            k.frame(x, y, w, h, tr(when { node == null -> "editor.page_rate_title"; side == Side.INPUT -> "editor.input_rate_title"; else -> "editor.target_rate_title" }))
            ClientRender.Ingredients.render(k.g, stack, x + 16, y + 26)
            k.text(stack.displayName, x + 38, y + 30, Theme.TEXT)
            k.text(tr(when { node == null -> "editor.page_rate_now"; side == Side.INPUT -> "editor.input_rate_single"; else -> "editor.target_rate_single" },
                ClientGuiFormat.formatRate(baseRate, stack)), x + 16, y + 48, Theme.MUTED)
            k.text(if (node == null) tr("editor.page_rate_note") else tr("editor.target_rate_current", ClientGuiFormat.formatExactNumber(node.machineCount)), x + 16, y + 60,
                Theme.MUTED)
            field(rateEditBox, k, x + 16, y + 80, w - 32)
            val count = requiredCount()
            if (count != null) {
                k.text(tr(if (node == null) "editor.page_rate_preview" else "editor.target_rate_preview", ClientGuiFormat.formatExactNumber(count)), x + 16, y + 102, Theme.POWER)
            }
            else { k.text(tr("editor.target_rate_hint"), x + 16, y + 102, Theme.FAINT) }
            if (node == null) {
                k.button(tr("apply_btn"), x + w - 120, y + h - 26, 54, 18, Kit.Style.PRIMARY) { applyRate(Toggle.OFF) }
                k.button(tr("cancel_btn"), x + w - 60, y + h - 26, 48, 18, ::close)
            }
            else {
                val half = (w - 30) / 2
                k.button(tr("inside_count.set"), x + 12, y + h - 26, half, 18, if (count == null) null else Runnable { applyRate(Toggle.OFF) })
                k.button(tr("inside_count.balance"), x + 18 + half, y + h - 26, half, 18, Kit.Style.PRIMARY, if (count == null) null else Runnable { applyRate(Toggle.ON) })
            }
        }

        override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) =
            visible == Toggle.ON && (rateEditBox.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button))

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (visible == Toggle.OFF) return false
            if (isEnter(keyCode)) {
                applyRate(Toggle.ON)
                return true
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close()
                return true
            }
            return rateEditBox.keyPressed(keyCode, scanCode, modifiers)
        }

        override fun charTyped(codePoint: Char, modifiers: Int) = visible == Toggle.ON && rateEditBox.charTyped(codePoint, modifiers)

        /** Sets the count; with [balance] the page is then balanced around the card. */
        fun applyRate(balance: Toggle) {
            val finalCount = requiredCount() ?: return
            val node = targetNode
            close()
            if (node == null) {
                parent.actionHandler.scalePage(finalCount)
                ClientGuiWidgets.Notice.show(line(Theme.POWER, tr("editor.page_rate_applied", stack.displayName, ClientGuiFormat.formatExactNumber(finalCount))))
            }
            else {
                parent.actionHandler.setCount(node, finalCount, balance, "Set ${stack.displayName} rate")
                ClientGuiWidgets.Notice.show(line(Theme.POWER, tr("editor.target_rate_applied", node.name, ClientGuiFormat.formatExactNumber(finalCount))))
            }
            playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
        }

        companion object {
            /** What the slot makes or takes with every machine of the card at full speed. */
            fun slotRate(port: Port) =
                if (port.side == Side.INPUT) port.node.getInputSlotRate(port.index, RateBasis.NOMINAL) else port.node.getOutputSlotRate(port.index, RateBasis.NOMINAL)
        }
    }

    /** Asks how many of one machine inside a module its card should hold, which sets the card's own count, and balances the page around it. */
    class InsideCount(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 300, 126) {
        val box = input(0, 16, 12, "")
        lateinit var module: CoreModelNode
        lateinit var type: CoreSolverModules.Inside

        fun open(module: CoreModelNode, type: CoreSolverModules.Inside) {
            this.module = module
            this.type = type
            visible = Toggle.ON
            box.value = "1"
            box.moveCursorToEnd()
            box.setHighlightPos(0)
            box.isFocused = true
        }

        fun typed() = box.value.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }

        fun apply(balance: Toggle) {
            val count = typed() ?: return
            close()
            parent.actionHandler.setInsideCount(module, type, count, balance)
            clickSound(1.1f)
        }

        override fun enter() { apply(Toggle.ON) }

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, k.fit(tr("inside_count.title", type.name), w - 40))
            k.text(tr("inside_count.now", ClientGuiFormat.formatExactNumber(type.count * module.machineCount), ClientGuiFormat.formatExactNumber(type.count)),
                x + 12, y + 28, Theme.MUTED)
            k.input(box, x + 12, y + 42, w - 24, 16)
            val count = typed()
            val rated = CoreSolverModules.ratedBy(module)
            k.text(when {
                count == null -> tr("inside_count.type")
                rated != null -> tr("inside_count.card_rate", ClientGuiFormat.formatRate(rated.amount * count / type.count, rated))
                else -> tr("inside_count.card", ClientGuiFormat.formatExactNumber(count / type.count))
            }, x + 12, y + 65, if (count == null) Theme.FAINT else Theme.POWER)
            k.hint(tr("inside_count.others"), x + 12, y + 77, w - 24)
            val half = (w - 30) / 2
            k.button(tr("inside_count.set"), x + 12, y + h - 28, half, 18, if (count == null) null else Runnable { apply(Toggle.OFF) })
            k.button(tr("inside_count.balance"), x + 18 + half, y + h - 28, half, 18, Kit.Style.PRIMARY, if (count == null) null else Runnable(::enter))
        }
    }

    /** Makes a new page from a recipe, set up like the base machine of a page. */
    class TemplateClone(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 380, 270) {
        val recipeSearchBox: EditBox = ClientGuiDock.newField(label("template_clone.search_hint"), 64)
        val folderBox: EditBox = ClientGuiDock.newField(label("template_clone.folder_hint"), 64)
        val pageNameBox: EditBox = ClientGuiDock.newField(label("template_clone.name_hint"), 64)
        lateinit var template: CoreCatalog.Template
        var selectedRecipe: CoreModelRecipe.Searchable? = null
        val searchResults = ArrayList<CoreModelRecipe.Searchable>()
        val scroll = ClientDialog.Scroll()
        init { recipeSearchBox.setResponder { updateRecipeSearch() } }

        /** Opens with the hardware of the page's base machine (or its first machine) as the template. */
        fun open(page: CoreStoragePages.Page?) {
            val basePage = page ?: CoreStorage.pageManager.activePage
            template = (basePage.graph.findBaseNode() ?: basePage.graph.nodes.firstOrNull())?.let { CoreCatalog.Template.fromNode(it) } ?: CoreCatalog.Template(null,
                "Standard", null, null, null, 1, null, Build.SINGLEBLOCK)
            visible = Toggle.ON
            selectedRecipe = null
            scroll.toTop()
            recipeSearchBox.value = ""
            recipeSearchBox.isFocused = true
            folderBox.value = basePage.folderPath
            folderBox.isFocused = false
            pageNameBox.value = ""
            pageNameBox.isFocused = false
        }

        /** Up to 100 recipes whose name, category or mod contains the search text. */
        fun updateRecipeSearch() {
            searchResults.clear()
            scroll.toTop()
            val query = lower(recipeSearchBox.value.trim())
            ClientSearch.Cache.globalRecipes.asSequence()
                .filter {
                    query.isEmpty() || lower(it.displayName).contains(query) || lower(it.categoryName).contains(query)
                        || lower(it.modId.orEmpty()).contains(query)
                }
                .take(100).toCollection(searchResults)
        }

        fun canCreate() = selectedRecipe != null && pageNameBox.value.trim().isNotEmpty()

        fun select(recipe: CoreModelRecipe.Searchable) {
            selectedRecipe = recipe
            if (pageNameBox.value.trim().isEmpty()) pageNameBox.value = recipe.displayName + " Line"
        }

        override fun closesOnOutsideClick() = true

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, tr("template_clone.title"))
            k.box(x + 14, y + 24, w - 28, 22, Theme.CARD, Theme.CARD_LINE)
            k.text(k.fit(template.displayName + " (" + template.hardwareSummary + ")", w - 40), x + 20, y + 31, Theme.TEXT)
            k.input(recipeSearchBox, x + 14, y + 52, w - 28, 16)
            k.list(scroll, searchResults, x + 14, y + 72, w - 28, 112, 20) { r, _, rx, ry, rw ->
                k.row(rx, ry, rw, 20, toggle(r === selectedRecipe)) { select(r) }
                r.outputIds?.firstOrNull()?.let { item(it) }?.let { k.g.renderItem(ItemStack(it), rx + 5, ry + 2) }
                val catX = k.textRight(r.categoryName, rx + rw - 6, ry + 6, Theme.FAINT)
                k.text(k.fit(r.displayName, catX - rx - 34), rx + 26, ry + 6, if (r === selectedRecipe) Theme.SELECTED else Theme.TEXT)
            }
            if (searchResults.isEmpty()) k.textCenter(tr("template_clone.no_recipes"), x + w / 2, y + 124, Theme.MUTED)
            val half = (w - 36) / 2
            val rightX = x + 22 + half
            k.text(tr("template_clone.folder_label"), x + 14, y + 192, Theme.MUTED)
            k.text(tr("template_clone.name_label"), rightX, y + 192, Theme.MUTED)
            k.input(folderBox, x + 14, y + 204, half, 16)
            k.input(pageNameBox, rightX, y + 204, half, 16)
            k.button(tr("cancel"), x + w - 204, y + h - 30, 90, 20, this::close)
            k.button(tr("template_clone.create_btn"), x + w - 108, y + h - 30, 94, 20, Kit.Style.PRIMARY,
                if (canCreate()) Runnable { performCreatePage() } else null)
        }

        override fun enter() { if (canCreate()) performCreatePage() }

        fun performCreatePage() {
            val pageName = pageNameBox.value.trim()
            val pages = CoreStorage.pageManager
            val cur = pages.activePage
            cur.panX = parent.panX
            cur.panY = parent.panY
            cur.zoom = parent.zoom
            val newPage = pages.addPage(pageName, folderBox.value.trim())
            val templateNode = Viewer.activeAdapter.convertToNode(selectedRecipe!!.recipe)
            if (templateNode != null) {
                newPage.graph.addNode(template.applyToRecipe(templateNode, 40.0, 40.0))
                parent.setPanX(newPage.panX)
                parent.setPanY(newPage.panY)
                parent.setZoom(newPage.zoom)
                ClientGuiScreen.lastPanX = newPage.panX
                ClientGuiScreen.lastPanY = newPage.panY
                ClientGuiScreen.lastZoom = newPage.zoom
            }
            parent.rebuildWidgets()
            playSound(SoundEvents.PLAYER_LEVELUP, 1.2F)
            ClientGuiWidgets.Notice.show(label("toast.template_cloned", pageName))
            close()
        }
    }
}
