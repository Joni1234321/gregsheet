package com.gtceu.calcboard.client
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientDialogMachine.Companion.line
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreSolverOres.OreChoice
import com.gtceu.calcboard.core.CoreSolverOres.OreSlot
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Numbers.round4
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.stackOf
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.core.CoreUtil.toggle
import com.gtceu.calcboard.viewer.Viewer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.*
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import org.lwjgl.glfw.GLFW
object ClientDialogEdit {
    fun input(w: Int, h: Int, maxLength: Int, value: String) = EditBox(Minecraft.getInstance().font, 0, 0, w, h, Component.empty()).apply {
        setMaxLength(maxLength)
        this.value = value
    }

    /** Moves a text box to where it is drawn this frame, so its clicks land there too. */
    fun place(box: AbstractWidget, k: Kit, x: Int, y: Int) {
        box.x = x
        box.y = y
        box.render(k.g, k.mouseX, k.mouseY, 0f)
    }

    fun field(box: EditBox, k: Kit, x: Int, y: Int, w: Int) { ClientGuiDock.field(k.g, box, x, y, w, box.height, k.mouseX, k.mouseY, 0f) }

    fun focus(on: GuiEventListener, off: GuiEventListener) {
        on.isFocused = true
        off.isFocused = false
    }

    fun isEnter(keyCode: Int) = keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER

    /** Pop-up frame with a strip in the colour being picked under the title. */
    fun editorFrame(k: Kit, x: Int, y: Int, w: Int, h: Int, color: Int, titleKey: String) {
        k.frame(x, y, w, h, text(titleKey))
        k.g.fill(x, y + 18, x + w, y + 20, Theme.alpha(color, 255))
    }

    fun swatches(k: Kit, palette: IntArray, x: Int, y: Int, selected: Int, pick: (Int) -> Unit) {
        for ((i, color) in palette.withIndex()) {
            val sx = x + i * 19
            val hover = k.hit(sx, y, 14, 14) { pick(color) }
            k.box(sx, y, 14, 14, color, if (color == selected) Theme.TEXT else if (hover) Theme.HOVER_LINE else Theme.LINE)
            if (color == selected) k.g.renderOutline(sx - 1, y - 1, 16, 16, Theme.SELECTED)
        }
    }

    /** The [Save] [Cancel] pair in the bottom-right corner. */
    fun saveCancel(k: Kit, right: Int, y: Int, save: Runnable, cancel: Runnable) {
        k.button(text("gui.gtcalcboard.save"), right - 158, y, 70, 18, Kit.Style.PRIMARY, save)
        k.button(text("gui.gtcalcboard.cancel"), right - 82, y, 70, 18, cancel)
    }

    /** Pop-up for a Box's title and colour. */
    class Box(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 300, 132) {
        lateinit var targetBox: CoreModelBox
        lateinit var titleInput: EditBox
        var selectedColor = 0
        var initialTitle = ""
        var initialColor = 0

        fun open(box: CoreModelBox) {
            targetBox = box
            initialColor = box.color
            selectedColor = initialColor
            initialTitle = box.title
            visible = Toggle.ON
            titleInput = input(w - 32, 18, 64, initialTitle)
            titleInput.isFocused = true
        }

        override fun closesOnOutsideClick() = true

        override fun draw(k: Kit, x: Int, y: Int) {
            editorFrame(k, x, y, w, h, selectedColor, "gui.gtcalcboard.frame_edit_title")
            k.text(text("gui.gtcalcboard.frame_label_title"), x + 16, y + 31, Theme.MUTED)
            k.text(text("gui.gtcalcboard.frame_label_color"), x + 16, y + 68, Theme.MUTED)
            swatches(k, CoreModelBox.PALETTE, x + 16, y + 80, selectedColor) { selectedColor = it }
            field(titleInput, k, x + 16, y + 42, w - 32)
            saveCancel(k, x + w, y + h - 26, ::commitSave, ::close)
        }

        override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (!titleInput.mouseClicked(mouseX, mouseY, button)) return super.mouseClicked(mouseX, mouseY, button)
            titleInput.isFocused = true
            return true
        }

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close()
            else if (isEnter(keyCode)) commitSave()
            else if (titleInput.isFocused) titleInput.keyPressed(keyCode, scanCode, modifiers)
            return true
        }

        override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
            if (titleInput.isFocused) titleInput.charTyped(codePoint, modifiers)
            return true
        }

        fun commitSave() {
            val newTitle = titleInput.value.trim().ifEmpty { initialTitle }
            if (initialTitle != newTitle || initialColor != selectedColor) {
                targetBox.title = newTitle
                targetBox.color = selectedColor
                parent.recordCommand(CoreHistory.ModifyBox(targetBox.id, initialTitle, newTitle, initialColor, selectedColor))
                parent.markSummaryDirty()
            }
            close()
        }
    }

    /** Pop-up for a note's title, text and colour. */
    class Note(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 320, 240) {
        lateinit var targetNote: CoreModelBox.Note
        lateinit var titleInput: EditBox
        lateinit var contentInput: ClientGuiWidgets.BoardEditBox
        var selectedColor = 0
        var initialColor = 0
        var initialTitle = ""
        var initialContent = ""

        fun open(note: CoreModelBox.Note) {
            targetNote = note
            initialColor = note.color
            selectedColor = initialColor
            initialTitle = note.title
            initialContent = note.content
            visible = Toggle.ON
            titleInput = input(w - 32, 18, 64, initialTitle)
            contentInput = ClientGuiWidgets.BoardEditBox(Minecraft.getInstance().font, 0, 0, w - 32, 90, Component.empty(), Component.empty())
            contentInput.setCharacterLimit(1024)
            contentInput.value = initialContent
            focus(contentInput, titleInput)
        }

        override fun closesOnOutsideClick() = true

        override fun draw(k: Kit, x: Int, y: Int) {
            editorFrame(k, x, y, w, h, selectedColor, "gui.gtcalcboard.note_edit_title")
            k.text(text("gui.gtcalcboard.note_label_title"), x + 16, y + 31, Theme.MUTED)
            k.text(text("gui.gtcalcboard.note_label_content"), x + 16, y + 71, Theme.MUTED)
            k.text(text("gui.gtcalcboard.frame_label_color"), x + 16, y + 180, Theme.MUTED)
            swatches(k, CoreModelBox.Note.PALETTE, x + 16, y + 192, selectedColor) { selectedColor = it }
            field(titleInput, k, x + 16, y + 42, w - 32)
            place(contentInput, k, x + 16, y + 82)
            saveCancel(k, x + w, y + h - 28, ::commitSave, ::close)
        }

        override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
            if (titleInput.mouseClicked(mouseX, mouseY, button)) focus(titleInput, contentInput)
            else if (contentInput.mouseClicked(mouseX, mouseY, button)) focus(contentInput, titleInput)
            else return super.mouseClicked(mouseX, mouseY, button)
            return true
        }

        override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int) = contentInput.mouseReleased(mouseX, mouseY, button)
        override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double, screenWidth: Int, screenHeight: Int) = contentInput.mouseDragged(mouseX, mouseY, button, dragX, dragY)

        override fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double): Boolean {
            contentInput.mouseScrolled(mouseX, mouseY, delta)
            return true
        }

        override fun tick() {
            titleInput.tick()
            contentInput.tick()
        }

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            // In the text itself Enter makes a new line, so there Ctrl+Enter saves.
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close()
            else if (isEnter(keyCode) && (!contentInput.isFocused || (modifiers and GLFW.GLFW_MOD_CONTROL) != 0)) commitSave()
            else if (titleInput.isFocused) {
                if (keyCode == GLFW.GLFW_KEY_TAB) focus(contentInput, titleInput)
                else titleInput.keyPressed(keyCode, scanCode, modifiers)
            }
            else if (contentInput.isFocused) { contentInput.keyPressed(keyCode, scanCode, modifiers) }
            return true
        }

        override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
            if (titleInput.isFocused) titleInput.charTyped(codePoint, modifiers)
            else if (contentInput.isFocused) contentInput.charTyped(codePoint, modifiers)
            return true
        }

        fun commitSave() {
            val newTitle = titleInput.value.trim().ifEmpty { initialTitle }
            val newContent = contentInput.value
            if (initialTitle != newTitle || initialContent != newContent || initialColor != selectedColor) {
                targetNote.title = newTitle
                targetNote.content = newContent
                targetNote.color = selectedColor
                parent.recordCommand(CoreHistory.ModifyNote(targetNote.id, initialTitle, newTitle, initialContent, newContent, initialColor, selectedColor))
                parent.markSummaryDirty()
            }
            close()
        }
    }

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
            searchBox.setHint(Component.translatable("gui.gtcalcboard.swap_ore.hint"))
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
            frame(k, x, y, text("gui.gtcalcboard.swap_ore.title"))
            field(searchBox, k, x + 12, y + 28, w - 24)
            var worked = Toggle.OFF
            k.list(scroll, results, x + 10, y + LIST_TOP, w - 20, LIST_HEIGHT, ROW_HEIGHT) { row, index, rx, ry, rw ->
                k.row(rx, ry, rw, ROW_HEIGHT, toggle(index == selectedIndex)) {
                    selectedIndex = index
                    confirm()
                }
                if (!row.icon.isEmpty) k.g.renderItem(row.icon, rx + 3, ry + 2)
                k.text(k.font.plainSubstrByWidth(row.name, NAME_W - 26), rx + 24, ry + 6, Theme.TEXT)
                // One preview is worked out per frame, so the list stays smooth while the rest fill in.
                var shown = previews[row.choice.material]
                if (shown == null && worked == Toggle.OFF) {
                    shown = preview(row.choice)
                    previews[row.choice.material] = shown
                    worked = Toggle.ON
                }
                drawOutputs(k, shown, rx + NAME_W - 1, ry, rx + rw - 6)
            }
            if (results.isEmpty()) { k.g.drawCenteredString(k.font, text(if (loading == Toggle.ON) "gui.gtcalcboard.swap_ore.loading" else "gui.gtcalcboard.swap_ore.no_results"), x + w / 2, y + LIST_TOP + LIST_HEIGHT / 2 - 4, Theme.MUTED) }
            k.text(text("gui.gtcalcboard.swap_ore.select_hint"), x + 12, y + h - 12, Theme.FAINT)
        }

        /** The line's outputs after the swap as icons, with their names and rates on hover. */
        fun drawOutputs(k: Kit, preview: Preview?, x: Int, rowY: Int, right: Int) {
            if (preview == null) {
                k.text("...", x, rowY + 6, Theme.FAINT)
                return
            }
            if (preview.failed == Toggle.ON) {
                k.text(text("gui.gtcalcboard.swap_ore.cannot"), x, rowY + 6, Theme.FAINT)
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
                if (k.hover(ix, rowY + 1, 16, 16)) { k.tooltip = listOf(line(Theme.TEXT, out.key.displayName), line(Theme.OUTPUT, ClientGuiFormat.formatRate(out.value, out.key))) }
                ix += 18
            }
        }

        /** Swaps a copy of the page to the ore and reads what the line makes then; the real page is not touched. */
        fun preview(choice: OreChoice): Preview {
            try {
                val copy = pageGraph!!.copy()!!
                val machine = copy.findNodeById(slot.machine.id)
                if (machine == null || CoreSolverOres(copy, ClientSearch.Source()).swap(OreSlot(machine, slot.inputIndex), choice.material) == null) { return Preview(listOf(), Toggle.ON) }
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

    class TargetRate(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 280, 155) {
        lateinit var targetNode: CoreModelNode
        var outputIndex = -1
        lateinit var rateEditBox: EditBox

        fun open(node: CoreModelNode, outputIndex: Int) {
            if (outputIndex < 0 || outputIndex >= node.outputs.size) return
            targetNode = node
            this.outputIndex = outputIndex
            visible = Toggle.ON
            rateEditBox = input(w - 32, 16, 32, "")
            rateEditBox.isFocused = true
            val outStack = node.outputs[outputIndex]
            val currentRate = singleMachineRate(node, outStack) * node.machineCount
            rateEditBox.value = if (currentRate <= EPS) "1.0/s" else ClientGuiFormat.formatRate(currentRate, outStack)
        }

        /** Machine count that gives the typed rate, rounded to 4 decimals; null when the text is not a rate. */
        fun requiredCount(stack: CoreModelRecipe.Stack): Double? {
            val parsed = ClientGui.RateParser.parseRate(rateEditBox.value, ClientGuiFormat.activeTimeUnit)
            val singleRate = singleMachineRate(targetNode, stack)
            return if (parsed.isEmpty || singleRate <= 0.00001) null else round4(parsed.asDouble / singleRate)
        }

        override fun draw(k: Kit, x: Int, y: Int) {
            k.frame(x, y, w, h, text("gui.gtcalcboard.editor.target_rate_title"))
            val stack = targetNode.outputs[outputIndex]
            ClientRender.Ingredients.render(k.g, stack, x + 16, y + 26)
            k.text(stack.displayName, x + 38, y + 30, Theme.TEXT)
            k.text(text("gui.gtcalcboard.editor.target_rate_single", ClientGuiFormat.formatRate(singleMachineRate(targetNode, stack), stack)), x + 16, y + 48, Theme.MUTED)
            k.text(text("gui.gtcalcboard.editor.target_rate_current", fmt("%.4f", targetNode.machineCount)), x + 16, y + 60, Theme.MUTED)
            field(rateEditBox, k, x + 16, y + 80, w - 32)
            val count = requiredCount(stack)
            if (count != null) { k.text(text("gui.gtcalcboard.editor.target_rate_preview", fmt("%.4f", count)), x + 16, y + 102, Theme.POWER) }
            else { k.text(text("gui.gtcalcboard.editor.target_rate_hint"), x + 16, y + 102, Theme.FAINT) }
            k.button(text("gui.gtcalcboard.apply_btn"), x + w - 120, y + h - 26, 54, 18, Kit.Style.PRIMARY, ::applyRate)
            k.button(text("gui.gtcalcboard.cancel_btn"), x + w - 60, y + h - 26, 48, 18, ::close)
        }

        override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) = visible == Toggle.ON && (rateEditBox.mouseClicked(mouseX, mouseY, button) || super.mouseClicked(mouseX, mouseY, button))

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (visible == Toggle.OFF) return false
            if (isEnter(keyCode)) {
                applyRate()
                return true
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                close()
                return true
            }
            return rateEditBox.keyPressed(keyCode, scanCode, modifiers)
        }

        override fun charTyped(codePoint: Char, modifiers: Int) = visible == Toggle.ON && rateEditBox.charTyped(codePoint, modifiers)

        fun applyRate() {
            val finalCount = requiredCount(targetNode.outputs[outputIndex]) ?: return
            val oldC = targetNode.machineCount
            targetNode.machineCount = finalCount
            targetNode.anchoring = Anchoring.ANCHOR
            if (targetNode.isCompoundNode) parent.graph.syncCompoundParameters(targetNode)
            parent.recordCommand(CoreHistory.ModifyProperty.machineCount(targetNode.id, oldC, finalCount))
            parent.markSummaryDirty()
            playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
            ClientGuiWidgets.Notice.show(line(Theme.POWER, text("gui.gtcalcboard.editor.target_rate_applied", targetNode.name, fmt("%.4f", finalCount))))
            close()
        }

        companion object { fun singleMachineRate(node: CoreModelNode, stack: CoreModelRecipe.Stack) = stack.amount * stack.chance * (node.effectiveCyclesPerSecond / Math.max(EPS, node.machineCount)) }
    }

    /** Makes a new page from a recipe, set up like the base machine of a page. */
    class TemplateClone(parent: ClientGuiScreen) : ClientDialog.Popup(parent, 380, 270) {
        val recipeSearchBox: EditBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.template_clone.search_hint"), 64)
        val folderBox: EditBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.template_clone.folder_hint"), 64)
        val pageNameBox: EditBox = ClientGuiDock.newField(Component.translatable("gui.gtcalcboard.template_clone.name_hint"), 64)
        lateinit var template: CoreCatalog.Template
        var selectedRecipe: CoreModelRecipe.Searchable? = null
        val searchResults = ArrayList<CoreModelRecipe.Searchable>()
        val scroll = ClientDialog.Scroll()
        init { recipeSearchBox.setResponder { updateRecipeSearch() } }

        /** Opens with the hardware of the page's base machine (or its first machine) as the template. */
        fun open(page: CoreStoragePages.Page?) {
            val basePage = page ?: CoreStorage.pageManager.activePage
            template = (basePage.graph.findBaseNode() ?: basePage.graph.nodes.firstOrNull())?.let { CoreCatalog.Template.fromNode(it) } ?: CoreCatalog.Template(null, "Standard", null, null, null, 1, null, Build.SINGLEBLOCK)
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
            ClientSearch.Cache.globalRecipes.asSequence().filter { query.isEmpty() || lower(it.displayName).contains(query) || lower(it.categoryName).contains(query) || lower(it.modId.orEmpty()).contains(query) }.take(100).toCollection(searchResults)
        }

        fun canCreate() = selectedRecipe != null && pageNameBox.value.trim().isNotEmpty()

        fun select(recipe: CoreModelRecipe.Searchable) {
            selectedRecipe = recipe
            if (pageNameBox.value.trim().isEmpty()) pageNameBox.value = recipe.displayName + " Line"
        }

        override fun closesOnOutsideClick() = true

        override fun draw(k: Kit, x: Int, y: Int) {
            frame(k, x, y, text("gui.gtcalcboard.template_clone.title"))
            k.box(x + 14, y + 24, w - 28, 22, Theme.CARD, Theme.CARD_LINE)
            k.text(k.fit(template.displayName + " (" + template.hardwareSummary + ")", w - 40), x + 20, y + 31, Theme.TEXT)
            k.input(recipeSearchBox, x + 14, y + 52, w - 28, 16)
            k.list(scroll, searchResults, x + 14, y + 72, w - 28, 112, 20) { r, _, rx, ry, rw ->
                k.row(rx, ry, rw, 20, toggle(r === selectedRecipe)) { select(r) }
                r.outputIds?.firstOrNull()?.let { item(it) }?.let { k.g.renderItem(ItemStack(it), rx + 5, ry + 2) }
                val catX = k.textRight(r.categoryName, rx + rw - 6, ry + 6, Theme.FAINT)
                k.text(k.fit(r.displayName, catX - rx - 34), rx + 26, ry + 6, if (r === selectedRecipe) Theme.SELECTED else Theme.TEXT)
            }
            if (searchResults.isEmpty()) k.textCenter(text("gui.gtcalcboard.template_clone.no_recipes"), x + w / 2, y + 124, Theme.MUTED)
            val half = (w - 36) / 2
            val rightX = x + 22 + half
            k.text(text("gui.gtcalcboard.template_clone.folder_label"), x + 14, y + 192, Theme.MUTED)
            k.text(text("gui.gtcalcboard.template_clone.name_label"), rightX, y + 192, Theme.MUTED)
            k.input(folderBox, x + 14, y + 204, half, 16)
            k.input(pageNameBox, rightX, y + 204, half, 16)
            k.button(text("gui.gtcalcboard.cancel"), x + w - 204, y + h - 30, 90, 20, this::close)
            k.button(text("gui.gtcalcboard.template_clone.create_btn"), x + w - 108, y + h - 30, 94, 20, Kit.Style.PRIMARY, if (canCreate()) Runnable { performCreatePage() } else null)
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
            ClientGuiWidgets.Notice.show(Component.translatable("gui.gtcalcboard.toast.template_cloned", pageName))
            close()
        }
    }
}
