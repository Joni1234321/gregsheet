package com.gregsheet.client
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.core.*
import kotlin.math.*
import net.minecraft.client.gui.*
import net.minecraft.client.gui.screens.Screen
object ClientGuiCanvas {
    /** Grid snap applies: held Ctrl or the grid setting. */
    val snapping get() = Screen.hasControlDown() || CoreStorage.isGridSnapEnabled
    fun gridSize() = CoreStorage.settings.gridSnapSize.let { if (it <= 0) 16 else it }
    fun snap(value: Double, gridSize: Int) = Math.round(value / gridSize.toDouble()) * gridSize.toDouble()
    /** The node, plus the other layers of a compound machine, which move with it. */
    fun captureNodePositions(graph: CoreModelGraph, node: CoreModelNode, positions: MutableMap<String, DoubleArray>) {
        for (n in if (node.isCompoundNode) graph.findCompoundSiblingNodes(node.compoundGroupId) else listOf(node)) {
            positions[n.id] = doubleArrayOf(n.posX, n.posY)
        }
    }

    /** Records one undo step for every card that moved since starts was captured, then clears it. */
    fun recordMove(screen: ClientGuiScreen, starts: MutableMap<String, DoubleArray>) {
        val deltas = HashMap<String, DoubleArray>()
        for ((id, start) in starts) {
            val node = screen.graph.findNodeById(id) ?: continue
            if (abs(node.posX - start[0]) > 0.001 || abs(node.posY - start[1]) > 0.001) deltas[id] = doubleArrayOf(node.posX - start[0], node.posY - start[1])
        }
        starts.clear()
        if (deltas.isNotEmpty()) screen.recordCommand(CoreHistory.MoveComponents(deltas))
    }

    class ContextMenu(val screen: ClientGuiScreen) {
        var open = Toggle.OFF
        var menuX = 0
        var menuY = 0
        var menuW = 160
        val items = ArrayList<Item>()
        val kit = ClientDialog.Kit()

        /** A menu row. A null label draws a dividing line, a null action makes it a title, and one that upgrades the machine is tinted. */
        class Item(val label: String?, val shortcut: String?, val action: (() -> Unit)?, val danger: Toggle, val tier: Voltage? = null,
            val upgrade: Toggle = Toggle.OFF, val tierLabel: Toggle = toggle(tier != null)) {
            /** Where the label starts: after the tier label, if any. */
            fun textX() = if (tierLabel == Toggle.OFF) 8 else 40
            fun height() = if (label == null) 5 else 18
        }

        fun add(labelKey: String, shortcut: String?, danger: Toggle = Toggle.OFF, action: () -> Unit) {
            items.add(Item(text(labelKey), shortcut, action, danger))
        }
        /** A row whose text is not a lang key, such as a task's name. */
        fun addText(label: String, action: () -> Unit) { items.add(Item(label, null, action, Toggle.OFF)) }
        fun addSeparator() { items.add(Item(null, null, null, Toggle.OFF)) }

        fun show(screenX: Double, screenY: Double) {
            menuX = screenX.toInt()
            menuY = screenY.toInt()
            open = Toggle.ON
        }

        fun close() {
            open = Toggle.OFF
            items.clear()
        }

        fun openForCanvas(screenX: Double, screenY: Double, canvasX: Double, canvasY: Double) {
            items.clear()
            add("gui.gregsheet.menu.add_recipe", "Space") { screen.dialogManager.searchDialog?.openAt(canvasX, canvasY) }
            add("gui.gregsheet.menu.paste", "Ctrl+V") { screen.pasteSelection(canvasX, canvasY) }
            add("gui.gregsheet.menu.add_junction", "J") { screen.actionHandler.addJunctionAt(canvasX, canvasY) }
            addOreRoutes(null)
            addPowerOptions()
            addFluidVeins()
            addSeparator()
            add("gui.gregsheet.menu.auto_connect", "Shift+C") { screen.toolbarWidget.actionHandler.performAutoConnect() }
            add("gui.gregsheet.menu.auto_ratio", "Alt+R") { screen.toolbarWidget.actionHandler.performDefaultBalance() }
            addSeparator()
            add("gui.gregsheet.arrange", null) { screen.actionHandler.arrangeBoard() }
            add("gui.gregsheet.menu.fit_view", "Home") { screen.actionHandler.fitToView() }
            add("gui.gregsheet.menu.page_settings", "Alt+P") { screen.openPageSettingsDialog() }
            show(screenX, screenY)
        }

        fun openForNode(screenX: Double, screenY: Double, widget: ClientGuiCard) {
            val node = widget.node
            items.clear()
            if (node.isJunction) {
                add("gui.gregsheet.menu.configure_junction", null) { screen.dialogManager.openJunctionSupplyDialog(node) }
                addInspect(widget)
                if (node.hasTargetBatch()) {
                    add("gui.gregsheet.menu.reset_target_batch", null) {
                        node.targetBatchAmount = 0.0
                        widget.invalidateCache()
                        screen.markSummaryDirty()
                    }
                }
                if (node.isExternalSupply || node.isFixedDrain) addBaseAnchorToggle(node)
                addSeparator()
                addDuplicate(node)
                addFlip(widget)
            } else {
                if (node.isModule) {
                    add("gui.gregsheet.subpage.open_canvas", "Enter") { screen.openModuleSubPage(node) }
                    add("gui.gregsheet.menu.expand_module", null) { ClientGuiCard.Interaction.handleExpandModule(screen, node) }
                    add("gui.gregsheet.menu.rename", null) { widget.nameEditor.startEditing() }
                    node.dedicatedSubPage?.let { addNote(it); addPerSecond(it) }
                    if (CoreSolverModules.users(node.subPageId).size > 1) { add("gui.gregsheet.menu.own_copy", null) { screen.actionHandler.makeOwnCopy(node) } }
                }
                else {
                    add("gui.gregsheet.menu.machine_settings", null) { screen.dialogManager.openMachineConfigDialog(node) }
                    add("gui.gregsheet.menu.switch_recipe", null) { screen.dialogManager.openRecipeSwitchDialog(node) }
                }
                addBaseAnchorToggle(node)
                if (node.isModule) addInspect(widget)
                addTasks(node.machineDisplayName, CoreTasks.cards(listOf(node)))
                addSeparator()
                if (CoreSolver.loopOf(screen.graph, node) != null) { addSteadyState(node.id) }
                addDuplicate(node)
                addFlip(widget)
                if (screen.graph.isShared(node)) { add("gui.gregsheet.menu.unshare", null) { screen.actionHandler.unshare(listOf(node)) } }
            }
            add("gui.gregsheet.menu.delete_node", "Del", Toggle.ON) { screen.actionHandler.removeNode(widget) }
            show(screenX, screenY)
        }

        fun addInspect(widget: ClientGuiCard) {
            add("gui.gregsheet.menu.inspect_node", null) {
                screen.selectNode(widget.node.id, Toggle.OFF)
                screen.detailsPanel.setTargetWidget(widget)
            }
        }

        /** A module's menu, on its row in the Modules tab and on its page tab. */
        fun openForModule(screenX: Double, screenY: Double, page: CoreStoragePages.Page, rename: () -> Unit) {
            items.clear()
            if (page !== CoreStorage.pageManager.activePage) {
                add("gui.gregsheet.modules.add_here", null) { screen.actionHandler.placeModule(page) }
                add("gui.gregsheet.subpage.open_canvas", null) { screen.openModule(page) }
            }
            add("gui.gregsheet.menu.rename", null, action = rename)
            addNote(page)
            addPerSecond(page)
            add("gui.gregsheet.modules.delete", null, Toggle.ON) { screen.actionHandler.deleteModule(page) }
            show(screenX, screenY)
        }

        fun addNote(module: CoreStoragePages.Page) { add("gui.gregsheet.menu.module_note", null) { screen.dialogManager.openModuleNote(module) } }

        /** Keeps a module at 1 a second of its main product for a card at ×1, or stops that. */
        fun addPerSecond(page: CoreStoragePages.Page) {
            add(if (page.perSecond == Toggle.ON) "gui.gregsheet.menu.per_second_stop" else "gui.gregsheet.menu.per_second", null) { screen.actionHandler.togglePerSecond(page) }
        }

        fun addBaseAnchorToggle(node: CoreModelNode) {
            add("gui.gregsheet.menu.toggle_base_anchor", null) { ClientGuiCard.Interaction.handleTargetBaseToggle(screen, node) }
        }

        fun addDuplicate(node: CoreModelNode) {
            add("gui.gregsheet.menu.duplicate_node", "Ctrl+D") {
                screen.selectNode(node.id, Toggle.OFF)
                screen.duplicateSelection()
            }
        }

        fun addFlip(widget: ClientGuiCard) {
            add("gui.gregsheet.menu.flip_node", "F") {
                val node = widget.node
                val oldFacing = node.facing
                node.facing = oldFacing.other()
                screen.recordCommand(CoreHistory.FlipNodes(node, oldFacing, oldFacing.other()))
                screen.graph.cleanupInvalidConnections()
                screen.markSummaryDirty()
                widget.invalidateCache()
            }
        }

        /** The steady-state item, followed by a dividing line. */
        fun addSteadyState(nodeId: String) {
            add("gui.gregsheet.menu.scale_steady_state", "Shift+R-Click") { screen.actionHandler.scaleLoopToSteadyState(nodeId) }
            addSeparator()
        }

        /** Make Task for these machines ([CoreTasks.cards]), and Add to Tasks, which lists the six last moved unfinished tasks. */
        fun addTasks(name: String, cards: Map<String, List<String>>) {
            if (cards.isEmpty()) return
            add("gui.gregsheet.tasks.make", null) { ClientDialogTasks.make(screen, name, cards) }
            val recent = CoreTasks.recent(6)
            if (recent.isEmpty()) return
            add("gui.gregsheet.menu.add_to_tasks", null) {
                items.clear()
                for (t in recent) addText(t.title) { ClientDialogTasks.addToTask(t, cards) }
                show(menuX.toDouble(), menuY.toDouble())
            }
        }

        /** An Overview Machines row: the page's machines of that kind, those inside modules too. */
        fun openForMachine(screenX: Double, screenY: Double, machine: String) {
            items.clear()
            addTasks(machine, CoreTasks.cards(screen.graph.nodes).filterKeys { it == machine })
            show(screenX, screenY)
        }

        /** A tier with one machine's EU/t and time at it, worked out on a copy. */
        fun addTier(node: CoreModelNode, tier: Voltage, now: Voltage?, change: (CoreModelNode) -> Unit, upgrade: Toggle, action: () -> Unit) {
            items.add(Item(ClientDialogAddons.result(node.copy().also(change)),
                when { tier == now -> tr("menu.power_tier_now"); upgrade == Toggle.ON -> tr("menu.power_tier_upgrade"); else -> null },
                action, Toggle.OFF, tier, upgrade))
        }

        /** A tier of the machine or its power; picking it is one undo step. */
        fun addMachineTier(widget: ClientGuiCard, tier: Voltage, now: Voltage?, upgrade: Toggle = Toggle.OFF, change: (CoreModelNode) -> Unit) {
            val node = widget.node
            addTier(node, tier, now, change, upgrade) {
                val before = CoreHistory.SetNodes.save(screen.graph.sharedGroup(node) + node)
                change(node)
                if (node.isCompoundNode) screen.graph.syncCompoundParameters(node)
                widget.machineChanged()
                screen.recordCommand(CoreHistory.SetNodes.since(screen.graph, before, null, "Machine tier"))
            }
        }

        /**
         * The tiers a single block's machine comes in, or those of a multiblock's energy hatches, which decide its tier. Machine Settings opens when there is no
         * choice here.
         */
        fun openForMachineTier(screenX: Double, screenY: Double, widget: ClientGuiCard) {
            val node = widget.node
            items.clear()
            if (node.isMultiblock) { addHatchTiers(widget) }
            else {
                for ((tier, machine) in ClientDialogMachine.findTierMachines(node)) {
                    addMachineTier(widget, tier, if (node.steamMode.isSteam) null else node.targetTier) { ClientGuiCard.Interaction.setTier(it, tier, machine) }
                }
            }
            if (items.count { it.tier != null } >= 2) { show(screenX, screenY) }
            else {
                items.clear()
                screen.dialogManager.openMachineConfigDialog(node)
            }
        }

        /** What the hatches are ("2× Energy Hatch"), then the tiers they can have. Picking one moves them all, or puts the first one in. */
        fun addHatchTiers(widget: ClientGuiCard) {
            val node = widget.node
            val parts = ClientDialogAddons.Parts(screen.dialogManager.machineConfigDialog!!)
            val main = parts.mainHatch(node) ?: return
            val now = parts.energyHatches(node).map { ClientDialogAddons.tierOf(it) }.distinct().singleOrNull()
            items.add(Item((if (main.count > 1) "${main.count}× " else "") + ClientDialogAddons.plainName(main.addon), null, null, Toggle.OFF))
            for (row in parts.tierRows(node, main, ClientDialogAddons.Slot.ENERGY)) addMachineTier(widget, row.tier!!, now) { parts.change(it, main, row.addon!!) }
        }

        /**
         * The tiers every machine inside a module can be moved to at once, each with what this card would then make of its main output, how many times
         * that is of now, and its power. A module kept at 1 a second makes the same at every tier, so only its power changes. A tier that changes nothing over the one below it (every machine at its highest) is left out.
         */
        fun openForModuleTier(screenX: Double, screenY: Double, module: CoreModelNode) {
            items.clear()
            val main = CoreSolverModules.main(module, Side.OUTPUT)
            val page = module.subGraph ?: return
            fun numbers(b: CoreSolverSummary.Balance) = (main?.let { b.netOutputs[it] } ?: 0.0) * module.machineCount to b.totalEUt * module.machineCount
            fun same(a: Double, b: Double) = Math.abs(a - b) <= 0.005 * Math.abs(a)
            val now = numbers(CoreSolverSummary.computeSummaryPreservingEfficiencies(page))
            if (main != null) { items.add(Item(main.displayName, null, null, Toggle.OFF)) }
            val perSecond = module.dedicatedSubPage?.perSecond == Toggle.ON
            var below: Pair<Double, Double>? = null
            for (tier in Voltage.entries.drop(1)) {
                val then = numbers(ClientGuiActions.summaryAtTier(page, tier)).let { if (perSecond && it.first > 0) now.first to it.second * now.first / it.first else it }
                val current = tier == module.targetTier
                if (!current && below != null && same(below.first, then.first) && same(below.second, then.second)) { continue }
                below = then
                val times = if (main != null) then.first / now.first else then.second / now.second
                val power = (if (then.second < 0) "+" else "") + Numbers.formatCompactNumber(Math.abs(then.second)) + " EU/t"
                items.add(Item(listOfNotNull(main?.let { ClientGuiFormat.formatRate(then.first, it) }, power).joinToString(" · "),
                    when { current && same(times, 1.0) -> tr("menu.power_tier_now"); perSecond -> null; else -> "×" + Numbers.formatCompactNumber(times) },
                    { screen.actionHandler.setModuleTier(module, tier) }, Toggle.OFF, tier))
            }
            show(screenX, screenY)
        }

        /** The tiers new machines on a page can get, Auto (each recipe's own) first, then Page Settings. */
        fun openForPageTier(screenX: Double, screenY: Double, page: CoreStoragePages.Page) {
            items.clear()
            for (tier in listOf(null) + Voltage.entries) {
                items.add(Item(ClientGuiPages.tierText(tier), if (tier == page.defaultVoltageTier) tr("menu.power_tier_now") else null,
                    { ClientGuiPages.setTier(screen, page, tier) }, Toggle.OFF, tier, tierLabel = Toggle.ON))
            }
            addSeparator()
            add("gui.gregsheet.menu.page_settings", null) { screen.dialogManager.openPageSettingsDialog(page) }
            show(screenX, screenY)
        }

        /**
         * The tiers a single block can run at: up to its own the same machine gets less power, and above it (tinted) it becomes the machine of that tier.
         * Without a choice here, the list of the machine's own tier opens.
         */
        fun openForPowerTier(screenX: Double, screenY: Double, widget: ClientGuiCard) {
            val node = widget.node
            val own = node.powerTiers()
            val machines = ClientDialogMachine.findTierMachines(node).filterKeys { own.isNotEmpty() && it > own.last() }
            if (own.size + machines.size < 2) {
                openForMachineTier(screenX, screenY, widget)
                return
            }
            items.clear()
            for (tier in own + machines.keys) {
                addMachineTier(widget, tier, node.powerTier, toggle(tier in machines)) {
                    if (tier in machines) { ClientGuiCard.Interaction.setTier(it, tier, machines[tier]) }
                    else { it.powerTier = tier }
                }
            }
            show(screenX, screenY)
        }

        /** Named after the machine when the selection has one kind, else after the page. */
        fun addSelectionTasks() {
            val cards = CoreTasks.cards(screen.graph.nodes.filter { it.id in screen.selectionModel.selectedNodeIds })
            addTasks(cards.keys.singleOrNull() ?: CoreStorage.pageManager.activePage.name, cards)
        }

        fun openForSelection(screenX: Double, screenY: Double) {
            items.clear()
            if (screen.selectionModel.selectedNodeIds.size >= 2) {
                add("gui.gregsheet.menu.auto_connect", "Shift+C") { screen.performAutoConnectForSelection() }
            }
            add("gui.gregsheet.menu.group_module", "Ctrl+Shift+G") { screen.toolbarWidget.actionHandler.performGroupIntoModule() }
            add("gui.gregsheet.menu.shared_frame", "Ctrl+Shift+S") { screen.actionHandler.shareSelection() }
            addSelectionTasks()
            addSeparator()
            add("gui.gregsheet.auto_ratio", "Alt+R") { screen.toolbarWidget.actionHandler.performBalance() }
            addSeparator()
            add("gui.gregsheet.menu.copy_selection", "Ctrl+C") { screen.copySelection() }
            add("gui.gregsheet.menu.duplicate_selection", "Ctrl+D") { screen.duplicateSelection() }
            add("gui.gregsheet.menu.delete_selection", "Del", Toggle.ON) { screen.deleteSelection() }
            show(screenX, screenY)
        }

        fun openForPort(screenX: Double, screenY: Double, widget: ClientGuiCard, side: Side, portIndex: Int) {
            val node = widget.node
            val graph = screen.graph
            val stacks = node.slots(side)
            items.clear()
            if (portIndex in stacks.indices && !node.isPowerPort(side, portIndex) && ClientDialogEdit.TargetRate.slotRate(Port(node, side, portIndex)) > EPS) {
                add("gui.gregsheet.menu.set_balance", if (side == Side.OUTPUT) "Ctrl+L-Click" else null) { screen.dialogManager.openSlotRateDialog(Port(node, side, portIndex)) }
                addSeparator()
            }
            add(if (side == Side.INPUT) "gui.gregsheet.menu.find_maker" else "gui.gregsheet.menu.find_user", null) {
                openSearchFromSlot(widget, side, portIndex)
            }
            if (portIndex in stacks.indices && !node.isPowerPort(side, portIndex)) {
                add(if (side == Side.INPUT) "gui.gregsheet.menu.take_from_outside" else "gui.gregsheet.menu.send_out", null) {
                    screen.actionHandler.addOutsideTile(Port(node, side, portIndex), besideX(node, side), widget.portY(side, portIndex).toDouble())
                }
            }
            addSeparator()
            if (side == Side.INPUT && graph.getInputPortStats(node, portIndex)?.recirculating == Toggle.ON) { addSteadyState(node.id) }
            if (side == Side.OUTPUT) {
                add(if (portIndex in node.voidedOutputs) "gui.gregsheet.menu.unvoid_port" else "gui.gregsheet.menu.void_port", "Shift+R-Click") {
                    widget.toggleOutputPortVoid(portIndex)
                }
            }
            if (side == Side.INPUT && portIndex in node.inputs.indices && node.inputs[portIndex].hasAlternatives()) {
                add("gui.gregsheet.menu.cycle_alternative", "Wheel") { widget.handleInputPortScroll(portIndex, -1.0) }
            }
            val module = if (node.isModule) node else null
            val oreSlot =
                if (module != null) CoreSolverOres.findModuleOreSlot(node, side, portIndex)
                else CoreSolverOres.findOreSlot(graph, node, side, portIndex)
            if (oreSlot != null) { add("gui.gregsheet.menu.swap_ore", null) { screen.dialogManager.openSwapOreDialog(oreSlot, module) } }
            if (oreSlot != null) { addOreRoutes(oreSlot.ore()!!.material) }
            val stack = stacks.getOrNull(portIndex)
            if (stack != null && !node.isPowerPort(side, portIndex)) {
                node.dedicatedSubPage?.let { addMainSlot(it, side, stack, if (side == Side.INPUT) "menu.main_input" else "menu.main_product") }
                /** On a module's page: a slot that is one of the module's own. */
                val here = CoreStorage.pageManager.activePage
                val summary = if (here.isModuleSubPage) CoreSolverSummary.computeSummaryPreservingEfficiencies(graph) else null
                if (summary != null && stack in (if (side == Side.INPUT) summary.rawInputs else summary.netOutputs)) {
                    addMainSlot(here, side, stack, if (side == Side.INPUT) "menu.main_input_here" else "menu.main_product_here")
                }
            }
            if (widget.isPortWired(side, portIndex)) { add("gui.gregsheet.menu.cut_port_wires", null) { widget.cutPortWires(side, portIndex) } }
            show(screenX, screenY)
        }

        fun addPowerOptions() { add("gui.gregsheet.power_options.menu", null) { screen.dialogManager.openPowerOptions() } }
        fun addFluidVeins() { add("gui.gregsheet.fluid_veins.menu", null) { screen.dialogManager.openFluidVeins() } }
        fun addOreRoutes(material: String?) { add("gui.gregsheet.ore_routes.menu", null) { screen.dialogManager.openOreRoutes(material) } }

        /** Makes the slot the one its module is named after, or, when it was picked before, lets the module pick by itself again. */
        fun addMainSlot(module: CoreStoragePages.Page, side: Side, stack: CoreModelRecipe.Stack, key: String) {
            val picked = module.mainSlot(side) == stack.id
            add("gui.gregsheet." + if (!picked) key else if (side == Side.INPUT) "menu.main_input_auto" else "menu.main_product_auto", null) {
                screen.actionHandler.setModuleMain(module, side, if (picked) null else stack.id)
            }
        }

        /** Searches recipes for one slot. The pick lands beside the card, already wired. */
        fun openSearchFromSlot(widget: ClientGuiCard, side: Side, portIndex: Int) {
            val search = screen.dialogManager.searchDialog ?: return
            val port = Port(widget.node, side, portIndex)
            if (port.stack != null) { search.openForWire(OpenWire(port, besideX(widget.node, side), widget.portY(side, portIndex).toDouble(), Toggle.OFF)) }
        }

        /** Where something wired to a slot goes: a column gap left of the card for an input, right of it for an output. */
        fun besideX(node: CoreModelNode, side: Side) =
            if (side == Side.INPUT) node.posX - CoreLayout.COLUMN_GAP
            else node.posX + node.cardWidth + CoreLayout.COLUMN_GAP

        fun left() = min(menuX, screen.width - menuW - 8)
        fun top(menuH: Int) = min(menuY, screen.height - menuH - 8)
        fun menuHeight() = 6 + items.sumOf { it.height() }

        fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
            if (open == Toggle.OFF || items.isEmpty()) return
            menuW = 160
            for (item in items) {
                if (item.label != null) {
                    menuW = max(menuW, 8 + item.textX() + font.width(item.label) + (if (item.shortcut != null) 16 + font.width(item.shortcut) else 0))
                }
            }
            val menuH = menuHeight()
            val mx = left()
            val my = top(menuH)
            graphics.layer(450.0f) {
                val k = kit.begin(graphics, mouseX, mouseY)
                k.panel(mx, my, menuW, menuH)
                var curY = my + 3
                for (item in items) {
                    if (item.label == null) { graphics.fill(mx + 4, curY + 2, mx + menuW - 4, curY + 3, Theme.LINE) }
                    else {
                        val hovered = item.action != null && k.hit(mx + 2, curY, menuW - 4, 17) {
                            close()
                            item.action()
                        }
                        if (hovered) Theme.hoverBox(graphics, mx + 2, curY, menuW - 4, 17)
                        if (item.upgrade == Toggle.ON) graphics.fill(mx + 2, curY, mx + menuW - 2, curY + 17, Theme.alpha(Theme.INPUT, 0x20))
                        if (item.tierLabel == Toggle.ON) ClientGui.TierLabel.draw(graphics, item.tier, mx + 8, curY + 4)
                        k.text(item.label, mx + item.textX(), curY + 5,
                            when { item.danger == Toggle.ON -> Theme.PROBLEM; item.action == null -> Theme.MUTED; else -> Theme.TEXT })
                        if (item.shortcut != null) k.textRight(item.shortcut, mx + menuW - 8, curY + 5, Theme.FAINT)
                    }
                    curY += item.height()
                }
            }
        }

        fun mouseClicked(mouse: Mouse): Boolean {
            if (open == Toggle.OFF) return false
            val menuH = menuHeight()
            val mx = left()
            val my = top(menuH)
            if (mouse.x < mx || mouse.x > mx + menuW || mouse.y < my || mouse.y > my + menuH) {
                close()
                return false
            }
            if (mouse.button == 0) kit.click(mouse)
            return true
        }
    }

    /** Handles canvas panning (middle/right-click dragging) and smooth cursor-anchored zooming. */
    class PanZoom {
        var panStartX = 0.0
        var panStartY = 0.0

        fun startPan(mouseX: Double, mouseY: Double) {
            panStartX = mouseX
            panStartY = mouseY
        }

        /** Moves the board with the mouse while the input is [ClientGuiInput.Panning]. */
        fun panTo(mouseX: Double, mouseY: Double, screen: ClientGuiScreen) {
            screen.setView(screen.panX + mouseX - panStartX, screen.panY + mouseY - panStartY)
            startPan(mouseX, mouseY)
        }

        /** Zooms around the mouse pointer, one whole screen pixel per board pixel at a time so text stays sharp, and in free steps when zoomed out further. */
        fun handleMouseScrolled(mouse: Mouse, screen: ClientGuiScreen): Boolean {
            val oldZoom = screen.zoom
            val px = screen.viewportTransform.pixels()
            val p = oldZoom * px
            val newZoom = screen.crispZoom(clamp((if (p < 1 || (p < 2 - EPS && mouse.scroll < 0)) p * (if (mouse.scroll > 0) 1.25 else 0.8)
                else Math.round(p) + Math.signum(mouse.scroll)) / px, 0.25, 3.0))
            if (abs(newZoom - oldZoom) < EPS) return false
            screen.setView(mouse.x - screen.toCanvasX(mouse.x) * newZoom, mouse.y - screen.toCanvasY(mouse.y) * newZoom, newZoom)
            return true
        }
    }

    /** The + marker for adding a recipe, from a double-click or a wire dropped on empty board. */
    class QuickAdd {
        var markerShown = Toggle.OFF
        var quickAddMarkerCanvasX = 0.0
        var quickAddMarkerCanvasY = 0.0
        var quickAddMarkerTime = 0L
        var lastMarkerHoverTime = 0L
        /** The wire the marker came from, when one was dropped on empty board. */
        var wire: OpenWire? = null

        /** The marker disappears on its own after four seconds. */
        fun hasQuickAddMarker(): Boolean {
            if (markerShown == Toggle.ON && System.currentTimeMillis() - quickAddMarkerTime > 4000) clearQuickAddMarker()
            return markerShown == Toggle.ON
        }

        fun checkMarkerCursorDistance(canvasMouseX: Double, canvasMouseY: Double) {
            if (markerShown == Toggle.OFF) return
            // Distance from the mouse to the marker's 96x28 box.
            val dist = hypot(max(0.0, max(quickAddMarkerCanvasX - 48 - canvasMouseX, canvasMouseX - (quickAddMarkerCanvasX + 48))),
                max(0.0, max(quickAddMarkerCanvasY - 14 - canvasMouseY, canvasMouseY - (quickAddMarkerCanvasY + 14))))
            val now = System.currentTimeMillis()
            if (dist <= 15.0) { lastMarkerHoverTime = now }
            else if (dist > 60.0 || (dist > 35.0 && now - lastMarkerHoverTime > 350)) { clearQuickAddMarker() }
        }

        fun clearQuickAddMarker() {
            markerShown = Toggle.OFF
            wire = null
        }

        fun showFor(wire: OpenWire) {
            markerShown = Toggle.ON
            quickAddMarkerCanvasX = wire.x
            quickAddMarkerCanvasY = wire.y
            quickAddMarkerTime = System.currentTimeMillis()
            this.wire = wire
        }
    }

    /** Marquee selection of machines, while the input is [ClientGuiInput.BoxSelecting]. */
    class Selection {
        var boxSelectStartX = 0.0
        var boxSelectStartY = 0.0
        var boxSelectCurX = 0.0
        var boxSelectCurY = 0.0

        fun startBoxSelection(canvasX: Double, canvasY: Double) {
            boxSelectStartX = canvasX
            boxSelectStartY = canvasY
            updateBoxSelection(canvasX, canvasY)
        }

        fun updateBoxSelection(canvasX: Double, canvasY: Double) {
            boxSelectCurX = canvasX
            boxSelectCurY = canvasY
        }

        fun finishBoxSelection(screen: ClientGuiScreen, shiftOrCtrlDown: Toggle) {
            val minX = min(boxSelectStartX, boxSelectCurX)
            val maxX = max(boxSelectStartX, boxSelectCurX)
            val minY = min(boxSelectStartY, boxSelectCurY)
            val maxY = max(boxSelectStartY, boxSelectCurY)
            if (shiftOrCtrlDown == Toggle.OFF) screen.clearSelection()
            // A machine is selected when the box covers enough of it; otherwise only the slots inside the box are.
            for (w in screen.nodeWidgets) {
                val n = w.node
                val nw = n.cardWidth.toDouble()
                val nh = w.height.toDouble()
                val interW = min(maxX, n.posX + nw) - max(minX, n.posX)
                val interH = min(maxY, n.posY + nh) - max(minY, n.posY)
                if (interW <= 0 || interH <= 0) continue
                val ratio = if (nw * nh > 0) interW * interH / (nw * nh) else 1.0
                if (ratio >= 0.35 || n.isJunction) { screen.selectNode(n.id, Toggle.ON) }
                else {
                    val inputMatched = selectPorts(screen, w, Side.INPUT, n.inputs.indices, minX, minY, maxX, maxY)
                    val outputMatched = selectPorts(screen, w, Side.OUTPUT, n.outputs.indices, minX, minY, maxX, maxY)
                    if (!inputMatched && !outputMatched && ratio > 0.15) screen.selectNode(n.id, Toggle.ON)
                }
            }
        }

        fun renderMarquee(graphics: GuiGraphics, screen: ClientGuiScreen) {
            val minX = floor(min(boxSelectStartX, boxSelectCurX)).toInt()
            val maxX = ceil(max(boxSelectStartX, boxSelectCurX)).toInt()
            val minY = floor(min(boxSelectStartY, boxSelectCurY)).toInt()
            val maxY = ceil(max(boxSelectStartY, boxSelectCurY)).toInt()
            // Highlight the machines the box touches.
            for (w in screen.nodeWidgets) {
                val n = w.node
                val nw = n.cardWidth
                val nh = w.height
                if (n.posX < maxX && n.posX + nw > minX && n.posY < maxY && n.posY + nh > minY) {
                    val x = n.posX.toInt()
                    val y = n.posY.toInt()
                    graphics.fill(x - 2, y - 2, x + nw + 2, y + nh + 2, Theme.alpha(Theme.SELECTED, 0x2E))
                    graphics.renderOutline(x - 2, y - 2, nw + 4, nh + 4, Theme.SELECTED)
                }
            }
            graphics.fill(minX, minY, maxX, maxY, Theme.alpha(Theme.SELECTED, 0x18))
            graphics.renderOutline(minX, minY, maxX - minX, maxY - minY, Theme.SELECTED)
        }

        fun selectPorts(screen: ClientGuiScreen, w: ClientGuiCard, side: Side, indices: IntRange, minX: Double, minY: Double, maxX: Double, maxY: Double) =
            indices.filter { w.isPortOverlapping(side, it, minX, minY, maxX, maxY) }
            .onEach { screen.selectionModel.selectPort(w.node.id, side, it, Toggle.ON) }.isNotEmpty()
    }
}
