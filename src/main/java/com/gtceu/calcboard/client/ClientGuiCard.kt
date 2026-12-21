package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGui.Safety.clickSound
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGuiLayout.Bounds.*
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelNode.Companion.CARD_HEAD
import com.gtceu.calcboard.core.CoreModelNode.Companion.TILE_H
import com.gtceu.calcboard.core.CoreModelNode.Companion.TILE_PITCH
import com.gtceu.calcboard.core.CoreModelNode.Companion.TILE_W
import com.gtceu.calcboard.core.CoreModelNode.Facing
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.RateBasis
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.SteamMode
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.toggle
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
/** Interactive card widget representing a single GregTech recipe machine node on the canvas. */
class ClientGuiCard(val node: CoreModelNode, val parent: ClientGuiScreen?) {
    val countEditor = ClientGuiEditors.Count(this)
    val parallelEditor = ClientGuiEditors.Parallel(this)
    val nameEditor = ClientGuiEditors.Name(this, node)
    val targetBatchEditor = ClientGuiEditors.TargetBatch(this)
    val hiddenPortsPopup = ClientGuiWidgets.HiddenPortsPopup(this)
    val textCache = ClientRenderCard.TextCache()
    var lastPlainClickTime = 0L
    /** Everything the layout depends on; the layout is recomputed only when this changes. */
    data class LayoutKey(val x: Double, val y: Double, val cardW: Int, val cardH: Int, val autoH: Int, val facing: Facing, val inCount: Int, val outCount: Int, val hiddenIn: Int, val hiddenOut: Int, val addons: Int, val energy: CoreModelTypes.Energy, val tier: Voltage?, val targetBatch: Toggle, val module: Toggle, val circuit: Int, val targetBatchEditing: Toggle, val countText: String, val title: String, val supply: CoreModelTypes.Supply)
    var cachedBounds: ClientGuiLayout.Bounds? = null
    var layoutKey: LayoutKey? = null

    init { invalidateCache() }

    fun getLayoutBounds(): ClientGuiLayout.Bounds {
        val editing = targetBatchEditor.editor.isEditing
        val countText = countEditor.displayText
        val title = if (node.isJunction) "" else textCache.title(this, ClientRenderCard.graphOf(this), node)
        val key = LayoutKey(node.posX, node.posY, node.cardWidth, node.cardHeight, node.autoCardHeight, node.facing, node.inputs.size, node.outputs.size, node.portVisibility.hiddenInputIndices.size, node.portVisibility.hiddenOutputIndices.size, node.addons.size, node.energyType, node.targetTier, toggle(node.hasTargetBatch()), toggle(node.isModule), node.circuitNumber, editing, countText, title, node.supplyMode)
        val cached = cachedBounds
        if (cached != null && key == layoutKey) return cached
        val font = Minecraft.getInstance().font
        layoutKey = key
        return ClientGuiLayout.compute(node, font.width(countText), font.width(title), font.width(title.substringBefore(" (")), editing).also { cachedBounds = it }
    }

    fun invalidateCache() {
        cachedBounds = null
        textCache.markDirty()
        parent?.markSummaryDirty()
    }

    fun commitCountEdit() {
        countEditor.commit()
        parallelEditor.commit()
        nameEditor.commitEdit()
        targetBatchEditor.commit()
    }

    fun calculateAutoHeight() = getLayoutBounds().autoHeight
    val height get() = getLayoutBounds().cardHeight

    /** Where a wire meets the slot: the card edge level with its tile. A hidden slot's wire meets the edge beside the head row. */
    fun portX(side: Side, index: Int): Float {
        val b = getLayoutBounds()
        return b.findPort(side, index)?.anchorX ?: (if ((side == Side.INPUT) == (node.facing == Facing.FLIPPED)) b.cardBounds.x + b.cardBounds.width else b.cardBounds.x).toFloat()
    }

    fun portY(side: Side, index: Int) = getLayoutBounds().let { b -> b.findPort(side, index)?.anchorY ?: (b.headerBounds.y + b.headerBounds.height / 2f) }
    fun isPointInside(canvasMouseX: Double, canvasMouseY: Double) = getLayoutBounds().isPointInside(canvasMouseX, canvasMouseY)
    fun getHoveredInputPortIndex(canvasMouseX: Double, canvasMouseY: Double) = getLayoutBounds().getHoveredInputPortIndex(canvasMouseX, canvasMouseY)
    fun getHoveredOutputPortIndex(canvasMouseX: Double, canvasMouseY: Double) = getLayoutBounds().getHoveredOutputPortIndex(canvasMouseX, canvasMouseY)

    fun isPortOverlapping(side: Side, index: Int, minX: Double, minY: Double, maxX: Double, maxY: Double): Boolean {
        val b = getLayoutBounds().getPortBounds(side, index)
        return b != null && b[0] < maxX && b[2] > minX && b[1] < maxY && b[3] > minY
    }

    /** Right-clicking a slot offers its options. Junctions have none, so there it only cuts the wires. */
    fun handlePortRightClick(side: Side, portIndex: Int) {
        if (parent != null && parent.openPortMenu(this, side, portIndex)) return
        hidePortAndDisconnectWires(side, portIndex)
    }

    fun hidePortAndDisconnectWires(side: Side, portIndex: Int) {
        if (parent != null) disconnectPortWires(parent.graph, side, portIndex)
        if (!node.isJunction) {
            if (side == Side.INPUT) { node.hideInputPort(portIndex) }
            else { node.hideOutputPort(portIndex) }
        }
        invalidateCache()
        clickSound(0.9f)
    }

    fun isPortWired(side: Side, portIndex: Int) = parent != null && findPortWires(parent.graph, side, portIndex).isNotEmpty()

    /** Cuts the wires of one slot as a single undo step and keeps the slot visible. */
    fun cutPortWires(side: Side, portIndex: Int) {
        if (parent == null) return
        val cuts = disconnectPortWires(parent.graph, side, portIndex).map { CoreHistory.DisconnectWire(it) }
        if (cuts.isEmpty()) return
        parent.recordCommand(CoreHistory.Compound(cuts, "Cut wires"))
        invalidateCache()
    }

    fun disconnectPortWires(graph: CoreModelGraph, side: Side, portIndex: Int) = findPortWires(graph, side, portIndex).onEach { graph.removeConnection(it) }
    fun findPortWires(graph: CoreModelGraph, side: Side, portIndex: Int) = graph.connections.filter { if (side == Side.INPUT) it.toNodeId == node.id && it.inputIndex == portIndex else it.fromNodeId == node.id && it.outputIndex == portIndex }

    fun toggleOutputPortVoid(portIndex: Int) {
        if (portIndex < 0 || portIndex >= node.outputs.size) return
        val voided = node.portVisibility.isOutputPortVoided(portIndex)
        node.setOutputPortVoided(portIndex, toggle(!voided))
        invalidateCache()
        if (!voided) ClientTutorial.onPortVoidConfigured()
        clickSound(if (voided) 0.8f else 1.3f)
    }

    fun getHoveredIngredient(canvasMouseX: Double, canvasMouseY: Double): CoreModelRecipe.Stack? {
        val inIdx = getHoveredInputPortIndex(canvasMouseX, canvasMouseY)
        if (inIdx >= 0 && inIdx < node.inputs.size) return node.inputs[inIdx]
        val outIdx = getHoveredOutputPortIndex(canvasMouseX, canvasMouseY)
        return if (outIdx >= 0 && outIdx < node.outputs.size) node.outputs[outIdx] else null
    }

    fun getInputRate(index: Int) = node.getInputSlotRate(index, RateBasis.EFFECTIVE)
    fun getOutputRate(index: Int) = node.getOutputSlotRate(index, RateBasis.EFFECTIVE)
    fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTicks: Float) { ClientRenderCard.render(this, graphics, mouseX, mouseY, partialTicks) }
    fun changeTier(direction: Int) = TierChange.changeTier(this, node, parent, direction)
    fun mouseScrolled(mouseX: Double, mouseY: Double, delta: Double) = Interaction.mouseScrolled(this, mouseX, mouseY, delta)
    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) = Interaction.mouseClicked(this, mouseX, mouseY, button)

    /** On the head row it renames (or opens a module); on the rest of a machine's card it opens Machine Settings. */
    fun checkDoubleClick(canvasMouseX: Double, canvasMouseY: Double): Boolean {
        val header = getLayoutBounds().isHeaderHovered(canvasMouseX, canvasMouseY)
        if (!header && (node.isModule || node.isJunction || parent == null || !getLayoutBounds().isGrabArea(canvasMouseX, canvasMouseY))) return false
        val now = System.currentTimeMillis()
        if (now - lastPlainClickTime >= 350) {
            lastPlainClickTime = now
            return false
        }
        commitCountEdit()
        if (!header) { parent?.dialogManager?.openMachineConfigDialog(node) }
        else if (node.isModule && node.subPageId.isNotEmpty() && parent != null) { parent.openModuleSubPage(node) }
        else if (node.isJunction) {
            targetBatchEditor.startEditing()
            clickSound(1.1f)
        }
        else { nameEditor.startEditing() }
        return true
    }

    fun mouseDragged(canvasMouseX: Double, canvasMouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
        if (button != 0) return false
        val font = Minecraft.getInstance().font
        val x = node.posX.toInt()
        if (nameEditor.editor.isEditing == Toggle.ON) { nameEditor.onDrag(font, canvasMouseX, (x + ClientRenderCard.nameX(node)).toDouble()) }
        else if (countEditor.editor.isEditing == Toggle.ON) { countEditor.onDrag(font, canvasMouseX, (getLayoutBounds().countBoxBounds.x + 2).toDouble()) }
        else if (parallelEditor.editor.isEditing == Toggle.ON) { parallelEditor.onDrag(font, canvasMouseX, (x + 6).toDouble()) }
        else if (targetBatchEditor.editor.isEditing == Toggle.ON) { targetBatchEditor.onDrag(font, canvasMouseX, (x - 10).toDouble()) }
        else { return false }
        return true
    }

    val isAnyEditorActive get() = nameEditor.editor.isEditing == Toggle.ON || countEditor.editor.isEditing == Toggle.ON || parallelEditor.editor.isEditing == Toggle.ON || targetBatchEditor.editor.isEditing == Toggle.ON
    fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int) = nameEditor.keyPressed(keyCode, scanCode, modifiers) || countEditor.keyPressed(keyCode, scanCode, modifiers) || parallelEditor.keyPressed(keyCode, scanCode, modifiers) || targetBatchEditor.keyPressed(keyCode, scanCode, modifiers)
    fun charTyped(codePoint: Char, modifiers: Int) = nameEditor.charTyped(codePoint, modifiers) || countEditor.charTyped(codePoint, modifiers) || parallelEditor.charTyped(codePoint, modifiers) || targetBatchEditor.charTyped(codePoint, modifiers)

    companion object {
        val isVoidToggleModifier get() = Screen.hasControlDown() || Screen.hasAltDown() || Screen.hasShiftDown()
        fun shiftToggle() = toggle(Screen.hasShiftDown())
    }

    object Interaction {
        fun mouseClicked(widget: ClientGuiCard, mouseX: Double, mouseY: Double, button: Int): Boolean {
            val node = widget.node
            val parent = widget.parent
            if (widget.hiddenPortsPopup.mouseClicked(mouseX, mouseY, button)) return true
            if (!widget.isPointInside(mouseX, mouseY)) {
                widget.commitCountEdit()
                return false
            }
            if (button == 1 && handlePortRightClick(widget, mouseX, mouseY)) return true
            if (button == 0 && widget.getLayoutBounds().hiddenPortsBadgeBounds.contains(mouseX, mouseY)) {
                widget.hiddenPortsPopup.toggle()
                clickSound(1.1f)
                return true
            }
            if (node.isJunction) return handleJunctionClick(widget, mouseX, mouseY, button)
            val bounds = widget.getLayoutBounds()
            // The menu button opens the card's menu below it.
            if (button == 0 && parent != null && bounds.menuBtnBounds.contains(mouseX, mouseY)) {
                parent.selectNode(node.id, Toggle.OFF)
                parent.canvasHandler.ctx.contextMenu.openForNode(parent.toScreenX(bounds.menuBtnBounds.x.toDouble()), parent.toScreenY((bounds.menuBtnBounds.y + bounds.menuBtnBounds.height + 1).toDouble()), widget)
                clickSound(1.1f)
                return true
            }
            // The tier labels list the tiers to pick from: the head's the machine's, the power tile's its power's.
            val label = bounds.tierLabelAt(mouseX, mouseY)
            if (button == 0 && parent != null && label != null && !node.isModule) {
                parent.selectNode(node.id, Toggle.OFF)
                val x = parent.toScreenX(label.x.toDouble())
                val y = parent.toScreenY((label.y + label.height + 1).toDouble())
                if (label === bounds.powerTierBounds && node.powerTiers().size > 1) { parent.canvasHandler.ctx.contextMenu.openForPowerTier(x, y, widget) }
                else { parent.canvasHandler.ctx.contextMenu.openForMachineTier(x, y, widget) }
                clickSound(1.1f)
                return true
            }
            // The "(recipe) ▾" end of the name lists this machine's other recipes.
            if (button == 0 && parent != null && widget.nameEditor.editor.isEditing == Toggle.OFF && bounds.recipeBtnBounds.contains(mouseX, mouseY)) {
                parent.selectNode(node.id, Toggle.OFF)
                parent.dialogManager.openRecipeSwitchDialog(node)
                clickSound(1.1f)
                return true
            }
            // Clicking the machine in the middle of the card, or its name, picks another machine, as in the author's mod.
            if (button == 0 && parent != null && (bounds.machineIconBounds.contains(mouseX, mouseY) || widget.nameEditor.editor.isEditing == Toggle.OFF && bounds.nameBtnBounds.contains(mouseX, mouseY))) {
                parent.selectNode(node.id, Toggle.OFF)
                parent.dialogManager.openMachineConfigDialog(node, CoreCatalogAddon.Category.MACHINE)
                clickSound(1.1f)
                return true
            }
            return handleCountButtonsAndEditors(widget, parent, node, mouseX, mouseY, button)
        }

        fun handlePortRightClick(widget: ClientGuiCard, mouseX: Double, mouseY: Double): Boolean {
            val inPort = widget.getHoveredInputPortIndex(mouseX, mouseY)
            if (inPort >= 0) {
                if (Screen.hasShiftDown()) { scaleLoopOnShiftClick(widget, inPort) }
                else { widget.handlePortRightClick(Side.INPUT, inPort) }
                return true
            }
            val outPort = widget.getHoveredOutputPortIndex(mouseX, mouseY)
            if (outPort < 0) return false
            if (isVoidToggleModifier) { widget.toggleOutputPortVoid(outPort) }
            else { widget.handlePortRightClick(Side.OUTPUT, outPort) }
            return true
        }

        fun scaleLoopOnShiftClick(widget: ClientGuiCard, inPort: Int) {
            val parent = widget.parent ?: return
            if (parent.graph.getInputPortStats(widget.node, inPort).recirculating == Toggle.ON || CoreSolver.loopOf(parent.graph, widget.node) != null) { parent.actionHandler.scaleLoopToSteadyState(widget.node.id) }
        }

        fun edgesTouching(graph: CoreModelGraph, nodeId: (String) -> Boolean) = graph.connections.filter { nodeId(it.fromNodeId) || nodeId(it.toNodeId) }

        fun handleExpandModule(parent: ClientGuiScreen?, node: CoreModelNode): Boolean {
            if (parent == null) return true
            val moduleEdges = edgesTouching(parent.graph) { it == node.id }
            val sub = node.subGraph
            val subNodes = sub?.nodes?.toList() ?: listOf()
            val subBoxes = sub?.boxes?.toList() ?: listOf()
            val subNotes = sub?.stickyNotes?.toList() ?: listOf()
            val subPage = CoreStorage.pageManager.getPage(node.subPageId).orElse(null)
            if (CoreSolverModules.expandModule(parent.graph, node)) {
                val subNodeIds = subNodes.mapTo(HashSet()) { it.id }
                parent.recordCommand(CoreHistory.ExpandModule(node, subNodes, edgesTouching(parent.graph) { it in subNodeIds }, moduleEdges, subBoxes, subNotes, subPage))
                parent.rebuildWidgets()
                parent.markSummaryDirty()
                ClientTutorial.onModuleExpanded()
                playSound(SoundEvents.UI_STONECUTTER_TAKE_RESULT, 1.2f)
            }
            return true
        }

        fun handleTargetBaseToggle(parent: ClientGuiScreen?, node: CoreModelNode): Boolean {
            if (parent == null) return true
            val now = if (node.anchoring == Anchoring.FREE) Anchoring.ANCHOR else Anchoring.FREE
            parent.recordCommand(createBaseToggleCommand(parent.graph.findBaseNode(), node, now))
            parent.graph.setBaseNode(if (now == Anchoring.ANCHOR) node else null)
            parent.rebuildWidgets()
            parent.markSummaryDirty()
            if (now == Anchoring.ANCHOR) {
                ClientTutorial.onAnchorConfigured()
                ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.base_set", getBaseDisplayName(node)))
                playSound(SoundEvents.PLAYER_LEVELUP, 1.2f)
            }
            else { ClientGuiWidgets.Notice.show(Component.translatable("message.gtcalcboard.base_cleared")) }
            return true
        }

        /** Also records the machine that loses the marker, so that undo gives it back. */
        fun createBaseToggleCommand(previousBase: CoreModelNode?, node: CoreModelNode, now: Anchoring): CoreHistory.Command {
            val toggle = CoreHistory.ModifyProperty.baseAnchor(node.id, if (now == Anchoring.ANCHOR) Anchoring.FREE else Anchoring.ANCHOR, now)
            if (now == Anchoring.FREE || previousBase == null) return toggle
            return CoreHistory.Compound(listOf(CoreHistory.ModifyProperty.baseAnchor(previousBase.id, Anchoring.ANCHOR, Anchoring.FREE), toggle), "Balance around " + getBaseDisplayName(node))
        }

        fun getBaseDisplayName(node: CoreModelNode) = (if (node.isJunction) node.junctionIngredient else null)?.displayName ?: node.name

        fun handleCountButtonsAndEditors(widget: ClientGuiCard, parent: ClientGuiScreen?, node: CoreModelNode, mouseX: Double, mouseY: Double, button: Int): Boolean {
            val bounds = widget.getLayoutBounds()
            val font = Minecraft.getInstance().font
            if (bounds.countMinusBtnBounds.contains(mouseX, mouseY)) return adjustMachineCount(widget, parent, node, -1, shiftToggle())
            if (button == 0 && widget.nameEditor.editor.isEditing == Toggle.ON && bounds.headerBounds.contains(mouseX, mouseY)) {
                widget.nameEditor.onClick(font, mouseX, (node.posX.toInt() + ClientRenderCard.nameX(node)).toDouble(), shiftToggle())
                return true
            }
            if (bounds.countBoxBounds.contains(mouseX, mouseY)) {
                if (widget.countEditor.editor.isEditing == Toggle.OFF) { widget.countEditor.startEditing() }
                else { widget.countEditor.onClick(font, mouseX, (bounds.countBoxBounds.x + 2).toDouble(), shiftToggle()) }
                return true
            }
            if (bounds.countPlusBtnBounds.contains(mouseX, mouseY)) return adjustMachineCount(widget, parent, node, 1, shiftToggle())
            if (!bounds.circuitIconBounds.contains(mouseX, mouseY)) return false
            clickSound(1.1f)
            return true
        }

        fun adjustMachineCount(widget: ClientGuiCard, parent: ClientGuiScreen?, node: CoreModelNode, sign: Int, shift: Toggle): Boolean {
            widget.commitCountEdit()
            val oldVal = node.machineCount
            val step = if (shift == Toggle.ON) 0.1 else if (sign > 0) (if (oldVal < 1.0) 0.05 else 1.0) else if (oldVal <= 1.0) 0.05 else 1.0
            applyNewCount(widget, parent, node, oldVal, if (sign > 0) Math.round((oldVal + step) * 1000.0) / 1000.0 else Math.max(0.01, Math.round((oldVal - step) * 1000.0) / 1000.0))
            return true
        }

        fun applyNewCount(widget: ClientGuiCard, parent: ClientGuiScreen?, node: CoreModelNode, oldVal: Double, newVal: Double) {
            if (oldVal != newVal) {
                node.machineCount = newVal
                if (parent != null) {
                    parent.recordCommand(CoreHistory.ModifyProperty.machineCount(node.id, oldVal, newVal))
                    if (node.isCompoundNode) parent.graph.syncCompoundParameters(node)
                    if (node.isCompoundNode || node.isModule) parent.rebuildWidgets()
                    parent.markSummaryDirty()
                }
            }
            widget.invalidateCache()
        }

        fun handleJunctionClick(widget: ClientGuiCard, mouseX: Double, mouseY: Double, button: Int): Boolean {
            val node = widget.node
            val parent = widget.parent
            if (widget.getHoveredInputPortIndex(mouseX, mouseY) >= 0 || widget.getHoveredOutputPortIndex(mouseX, mouseY) >= 0) return false
            if (button == 0 && widget.getLayoutBounds().targetBatchBadgeBounds.contains(mouseX, mouseY)) {
                widget.commitCountEdit()
                widget.targetBatchEditor.startEditing()
                clickSound(1.1f)
                return true
            }
            if (button == 0 && widget.getLayoutBounds().linkedBadgeBounds.contains(mouseX, mouseY) && node.isLinkedJunction && parent != null && !blank(node.linkedSourcePageId)) {
                parent.openPageAndFocusNode(node.linkedSourcePageId, node.linkedSourceNodeId)
                clickSound(1.1f)
                return true
            }
            if (button != 1 || !Screen.hasShiftDown() || parent == null) return false
            parent.dialogManager.openJunctionSupplyDialog(node)
            clickSound(1.1f)
            return true
        }

        fun mouseScrolled(widget: ClientGuiCard, mouseX: Double, mouseY: Double, delta: Double): Boolean {
            val bounds = widget.getLayoutBounds()
            val node = widget.node
            val inIdx = bounds.getHoveredInputPortIndex(mouseX, mouseY)
            if (inIdx >= 0 && inIdx < node.inputs.size) return handleInputPortScroll(widget, inIdx, delta)
            return bounds.countBoxBounds.contains(mouseX, mouseY) && (node.isMachine || node.isModule) && adjustMachineCount(widget, widget.parent, node, if (delta > 0) 1 else -1, shiftToggle())
        }

        fun handleInputPortScroll(widget: ClientGuiCard, inIdx: Int, delta: Double): Boolean {
            val node = widget.node
            val parent = widget.parent
            val input = node.inputs[inIdx]
            val boilerFluid = input.isFluid && CompatSteam.Recipes.isDynamoToBoilerConvertible(node)
            if (boilerFluid) {
                val allFluids = CompatSteam.Recipes.getAllBoilingFluidInputs()
                if (input.alternatives.size != allFluids.size || input.alternatives.any { it !in allFluids }) input.setAlternatives(allFluids)
            }
            if (!input.hasAlternatives()) return false
            val oldAlt = input.id
            input.cycleAlternative(if (delta > 0) -1 else 1)
            if (boilerFluid) CompatSteam.Recipes.updateBoilerFluidRecipe(node, input.id)
            widget.invalidateCache()
            if (parent != null) {
                val newAlt = input.id
                if (oldAlt != null && oldAlt != newAlt) parent.recordCommand(CoreHistory.SelectAlternative(node.id, inIdx, Side.INPUT, oldAlt, newAlt))
                parent.graph.cleanupInvalidConnections()
                parent.markSummaryDirty()
            }
            ClientTutorial.onPortTagCycled()
            clickSound(1.4f)
            return true
        }
    }

    object TierChange {
        fun changeTier(widget: ClientGuiCard, node: CoreModelNode, parent: ClientGuiScreen?, direction: Int): Boolean {
            if (CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node)) return false
            val adapter = CoreMods.getAdapterForNode(node)
            if (adapter.isBoilerRecipe(node)) {
                val tiers = CoreModelTypes.BoilerTier.entries
                val nextTier = tiers[(CoreModelTypes.BoilerTier.getBoilerTier(node).ordinal + direction + tiers.size) % tiers.size]
                node.machineIcon = nextTier.defaultIcon
                node.setMultiblock(nextTier.build)
                parent?.markSummaryDirty()
                widget.invalidateCache()
                return true
            }
            if (CompatGregtechCombustion.isCombustionFamily(node)) return changeCombustionTier(widget, node, parent, direction)
            val vanillaCooking = toggle(node.recipeCategoryId != null && CompatGregtech.VANILLA_COOKING_RECIPE_TYPES.contains(node.recipeCategoryId))
            var minIdx = node.recipeTier.ordinal
            if (vanillaCooking == Toggle.OFF) { adapter.getMinimumWorkstationTier(node)?.let { minIdx = Math.max(minIdx, it.ordinal) } }
            var maxIdx = Voltage.entries.size - 1
            if (node.isTurbine) {
                if (node.isMultiblock) { minIdx = Math.max(minIdx, CompatGregtechTurbines.getTurbineBaseTier(node).ordinal) }
                else { maxIdx = Voltage.HV.ordinal }
            }
            if (!node.isMultiblock && node.supportsSteamMode()) { changeSteamModeTier(widget, node, parent, direction, minIdx, vanillaCooking)?.let { return it } }
            else if (node.energyType == CoreModelTypes.Energy.NONE) {
                if (direction <= 0) return false
                setLowestElectric(node, minIdx, vanillaCooking)
                return applied(widget, node, parent)
            }
            return changeStandardElectricOrTurbineTier(widget, node, parent, direction, minIdx, maxIdx)
        }

        /** Shared ending of every tier change that worked. */
        fun applied(widget: ClientGuiCard, node: CoreModelNode, parent: ClientGuiScreen?): Boolean {
            syncSharedHardware(parent, node)
            parent?.markSummaryDirty()
            widget.invalidateCache()
            return true
        }

        fun appliedTier(widget: ClientGuiCard, node: CoreModelNode, parent: ClientGuiScreen?, oldTier: Voltage?, newTier: Voltage): Boolean {
            syncSharedHardware(parent, node)
            if (parent != null) {
                parent.recordCommand(CoreHistory.ModifyProperty.targetTier(node.id, oldTier, newTier))
                parent.markSummaryDirty()
            }
            widget.invalidateCache()
            return true
        }

        fun setLowestElectric(node: CoreModelNode, minIdx: Int, vanillaCooking: Toggle) {
            val lowestElectric = if (vanillaCooking == Toggle.ON) Voltage.LV else Voltage.getByIndex(minIdx)
            node.targetTier = lowestElectric
            val ws = node.getWorkstationForTier(lowestElectric)
            if (ws != null) { node.machineIcon = ws }
            else if (vanillaCooking == Toggle.ON) { node.machineIcon = id("gtceu:lv_electric_furnace") }
        }

        fun setSteam(node: CoreModelNode, mode: SteamMode) {
            node.steamMode = mode
            syncSteamWorkstation(node, mode)
        }

        fun changeCombustionTier(widget: ClientGuiCard, node: CoreModelNode, parent: ClientGuiScreen?, direction: Int): Boolean {
            val oldTier = node.targetTier
            val curTier = oldTier ?: CompatGregtechCombustion.getCombustionTierForMachine(node.machineIcon) ?: Voltage.LV
            val nextOrdinal = curTier.ordinal + direction
            if (nextOrdinal < CompatGregtechCombustion.getMinCombustionTier().ordinal || nextOrdinal > CompatGregtechCombustion.getMaxCombustionTier().ordinal || nextOrdinal == curTier.ordinal) return false
            val nextTier = Voltage.getByIndex(nextOrdinal)
            return CompatGregtechCombustion.syncCombustionMachine(node, nextTier) && appliedTier(widget, node, parent, oldTier, nextTier)
        }

        /** Returns null when the change is not a steam one and the electric tier logic should handle it. */
        fun changeSteamModeTier(widget: ClientGuiCard, node: CoreModelNode, parent: ClientGuiScreen?, direction: Int, minIdx: Int, vanillaCooking: Toggle): Boolean? {
            when (node.steamMode) {
                SteamMode.LOW_PRESSURE -> {
                    if (direction > 0) { setSteam(node, SteamMode.HIGH_PRESSURE) }
                    else if (direction < 0 && vanillaCooking == Toggle.ON) {
                        node.steamMode = SteamMode.NONE
                        node.machineIcon = id("minecraft:furnace")
                    }
                    else { return false }
                    return applied(widget, node, parent)
                }
                SteamMode.HIGH_PRESSURE -> {
                    if (direction > 0) {
                        node.steamMode = SteamMode.NONE
                        setLowestElectric(node, minIdx, vanillaCooking)
                    }
                    else if (direction < 0) { setSteam(node, SteamMode.LOW_PRESSURE) }
                    else { return false }
                    return applied(widget, node, parent)
                }
                else -> {}
            }
            if (node.energyType == CoreModelTypes.Energy.NONE) {
                if (direction <= 0) return false
                // supportsSteamMode() is always true here, so this step always goes to low pressure steam.
                setSteam(node, SteamMode.LOW_PRESSURE)
                return applied(widget, node, parent)
            }
            val curIdx = node.targetTier?.ordinal ?: Voltage.LV.ordinal
            if (direction >= 0 || curIdx > (if (vanillaCooking == Toggle.ON) Voltage.LV.ordinal else minIdx)) return null
            // supportsSteamMode() is always true here, so going below the lowest electric tier means high pressure steam.
            setSteam(node, SteamMode.HIGH_PRESSURE)
            return applied(widget, node, parent)
        }

        fun changeStandardElectricOrTurbineTier(widget: ClientGuiCard, node: CoreModelNode, parent: ClientGuiScreen?, direction: Int, minIdx: Int, maxIdx: Int): Boolean {
            val curIdx = if (node.isLargeTurbine) CompatGregtechTurbines.getRotorHolderTier(node).ordinal else node.targetTier?.ordinal ?: Voltage.LV.ordinal
            val newIdx = curIdx + direction
            val oldTier = node.targetTier
            if (node.isTurbine && !node.isMultiblock && newIdx > Voltage.HV.ordinal) {
                if (!node.hasMultiblockOption()) return false
                val newTier = Voltage.getByIndex(newIdx)
                node.setMultiblock(Build.MULTIBLOCK)
                node.targetTier = newTier
                CompatGregtechTurbines.setRotorHolderTier(node, newTier)
                CompatGregtechTurbines.syncTurbineMachineIcon(node)
                return appliedTier(widget, node, parent, oldTier, newTier)
            }
            if (newIdx < minIdx || newIdx > maxIdx || newIdx == curIdx) return false
            val newTier = Voltage.getByIndex(newIdx)
            node.targetTier = newTier
            if (node.isLargeTurbine) CompatGregtechTurbines.setRotorHolderTier(node, newTier)
            if (!node.isMultiblock) { node.getWorkstationForTier(newTier)?.let { node.machineIcon = it } }
            CompatGregtechTurbines.syncTurbineMachineIcon(node)
            return appliedTier(widget, node, parent, oldTier, newTier)
        }

        /** Makes a single block the electric machine of this tier. */
        fun setTier(node: CoreModelNode, tier: Voltage, machine: ResourceLocation?) {
            node.steamMode = SteamMode.NONE
            node.targetTier = tier
            if (machine != null) node.machineIcon = machine
            CompatGregtechTurbines.syncTurbineMachineIcon(node)
        }

        /** Copies a tier change to the other layers of a compound machine and to the recipes sharing its machine. */
        fun syncSharedHardware(parent: ClientGuiScreen?, node: CoreModelNode) {
            if (parent == null) return
            if (node.isCompoundNode) {
                parent.graph.syncCompoundParameters(node)
                parent.rebuildWidgets()
            }
            if (parent.graph.isShared(node)) {
                parent.graph.syncSharedHardware(node)
                parent.rebuildWidgets()
            }
        }

        fun syncSteamWorkstation(node: CoreModelNode, mode: SteamMode) {
            val cap = CoreCatalogCapabilities.getCapability(node.recipeCategoryId ?: return)
            (if (mode == SteamMode.LOW_PRESSURE) cap.lowPressureWorkstation else cap.highPressureWorkstation)?.let { node.machineIcon = it }
        }
    }
}

object ClientGuiLayout {
    const val JUNCTION_SIZE = 32
    /** Tiles sit this far in from the card's edge. */
    const val TILE_INSET = 4
    /** The count is drawn this much larger than normal text, or COUNT_SCALE_NARROW when that does not fit between the tiles with its - and + buttons. */
    const val COUNT_SCALE = 2.0f
    const val COUNT_SCALE_NARROW = 1.5f

    /** countTextW and titleW are the pixel widths of the count and the card's title; they only place the count box and the name button. */
    fun compute(node: CoreModelNode, countTextW: Int, titleW: Int, machineW: Int, targetBatchEditing: Toggle) = if (node.isJunction) computeJunctionLayout(node, targetBatchEditing) else computeStandardLayout(node, countTextW, titleW, machineW)

    /** The single slot on the left or right edge of a 32x32 junction. */
    fun sidePort(side: Side, x: Int, y: Int, onRight: Toggle): List<PortBounds> {
        val box = RectBounds(if (onRight == Toggle.ON) x + 22 else x - 4, y + 6, 14, 20)
        return listOf(PortBounds(0, side, box, box, (if (onRight == Toggle.ON) x + 32 else x).toFloat(), y + 16f))
    }

    /** A card of the given size whose header is the whole card. */
    fun plainCard(x: Int, y: Int, w: Int, h: Int) = Bounds().apply {
        cardBounds = RectBounds(x, y, w, h)
        headerBounds = cardBounds
        autoHeight = h
        cardHeight = h
    }

    fun computeJunctionLayout(node: CoreModelNode, targetBatchEditing: Toggle): Bounds {
        val x = node.posX.toInt()
        val y = node.posY.toInt()
        if (node.isSupplyTile()) { return supplyTile(node, x, y, targetBatchEditing) }
        val b = plainCard(x, y, JUNCTION_SIZE, JUNCTION_SIZE)
        if (node.hasTargetBatch() || targetBatchEditing == Toggle.ON) { b.targetBatchBadgeBounds = RectBounds(x - 16, y + 18, 64, 28) }
        b.inputPorts = sidePort(Side.INPUT, x, y, toggle(node.facing == Facing.FLIPPED))
        b.outputPorts = sidePort(Side.OUTPUT, x, y, toggle(node.facing == Facing.NORMAL))
        if (node.isLinkedJunction) { b.linkedBadgeBounds = RectBounds(x - 12, y - 13, 56, 12) }
        return b
    }

    /**
     * A source or sink junction as one slot tile: only its one slot, on the card's outer edge level with the middle. A source's wire leaves
     * on the right and a sink's comes in on the left (swapped when flipped); a wire on the other slot, from an old board, meets the edge there.
     */
    fun supplyTile(node: CoreModelNode, x: Int, y: Int, targetBatchEditing: Toggle): Bounds {
        val w = node.cardWidth
        val h = node.displayHeight
        val b = plainCard(x, y, w, h)
        if (node.hasTargetBatch() || targetBatchEditing == Toggle.ON) { b.targetBatchBadgeBounds = RectBounds(x + w / 2 - 32, y + h + 1, 64, 12) }
        val side = node.supplyMode.tile
        val edge = if ((side == Side.OUTPUT) == (node.facing == Facing.NORMAL)) x + w else x
        val box = RectBounds(edge - 7, y, 14, h)
        val port = listOf(PortBounds(0, side!!, box, box, edge.toFloat(), y + h / 2f))
        if (side == Side.INPUT) { b.inputPorts = port }
        else { b.outputPorts = port }
        return b
    }

    /** Whether the head row shows a tier label. Steam machines and boilers have no tier. */
    fun showsTier(node: CoreModelNode) = node.targetTier != null && !node.isModule && !node.steamMode.isSteam && node.energyType != CoreModelTypes.Energy.NONE && node.energyType != CoreModelTypes.Energy.HEAT_OR_SELF

    /**
     * A machine card like GTNH Planner's: a head row (tier, machine name, menu button), input tiles down the left edge and outputs down the right
     * (swapped when flipped), the power tile last on the input side, and the machine with its count in the middle.
     */
    /** machineW: the width of the title's machine part, before " (recipe)". */
    fun computeStandardLayout(node: CoreModelNode, countTextW: Int, titleW: Int, machineW: Int): Bounds {
        val x = node.posX.toInt()
        val y = node.posY.toInt()
        val cardW = node.cardWidth
        val b = Bounds()
        b.autoHeight = node.autoCardHeight
        b.cardHeight = node.displayHeight
        val h = b.cardHeight
        val foot = if (node.hasReasonBar()) 11 else 0
        val top = y + CARD_HEAD
        b.cardBounds = RectBounds(x, y, cardW, h)
        b.headerBounds = RectBounds(x, y, cardW, CARD_HEAD - 2)
        b.menuBtnBounds = RectBounds(x + cardW - 16, y + 3, 13, 12)
        if (showsTier(node)) { b.tierBounds = RectBounds(x + 4, y + 4, ClientGui.TierLabel.width(node.targetTier!!), ClientGui.TierLabel.HEIGHT) }
        val nameX = x + ClientRenderCard.nameX(node)
        if (!node.isModule) {
            b.nameBtnBounds = RectBounds(nameX - 2, y + 2, Math.min(titleW + 14, b.menuBtnBounds.x - nameX), 15)
            /** The "(recipe) ▾" end of the name; just the ▾ when the recipe part is cut off (as ClientRenderCard.renderHead draws it). */
            val recipeX = nameX + Math.min(machineW, b.nameBtnBounds.width - 14)
            b.recipeBtnBounds = RectBounds(recipeX, y + 2, b.nameBtnBounds.x + b.nameBtnBounds.width - recipeX, 15)
        }
        b.reasonBarBounds = RectBounds(x, y + h - foot, cardW, foot)
        val inputsRight = toggle(node.facing == Facing.FLIPPED)
        val steam = node.powerSlot()
        val visible = node.visibleInputIndices
        val visInputs = visible.filter { it != steam }
        val visOutputs = node.visibleOutputIndices
        b.inputPorts = tiles(visInputs, Side.INPUT, inputsRight, x, cardW, top)
        if (node.hasPowerTile()) {
            b.powerTileBounds = tileAt(inputsRight, x, cardW, top + visInputs.size * TILE_PITCH)
            // At the tile's inner end, level with the amps.
            node.powerTier?.takeIf { steam < 0 }?.let {
                val w = ClientGui.TierLabel.width(it)
                b.powerTierBounds = RectBounds(if (inputsRight == Toggle.ON) b.powerTileBounds.x + 3 else b.powerTileBounds.x + TILE_W - 3 - w, b.powerTileBounds.y + 2, w, ClientGui.TierLabel.HEIGHT)
            }
            // The steam a steam machine or a generator burns is its power tile.
            if (steam in visible) { b.inputPorts += port(steam, Side.INPUT, inputsRight, x, cardW, b.powerTileBounds) }
        }
        b.outputPorts = tiles(visOutputs, Side.OUTPUT, inputsRight.other(), x, cardW, top)
        val mid = x + cardW / 2
        val iconY = top + Math.max(0, (h - CARD_HEAD - foot - 54) / 2)
        if (!node.isModule && node.machineIcon != null) { b.machineIconBounds = RectBounds(mid - 16, iconY, 32, 32) }
        b.countScale = if ((countTextW + 6) * COUNT_SCALE + 32 <= cardW - 2 * (TILE_INSET + TILE_W) - 4) COUNT_SCALE else COUNT_SCALE_NARROW
        val countBoxW = ((countTextW + 6) * b.countScale).toInt() + 6
        val countBoxX = mid - countBoxW / 2
        val countY = iconY + 34
        b.countBoxBounds = RectBounds(countBoxX, countY, countBoxW, 18)
        b.countMinusBtnBounds = RectBounds(countBoxX - 13, countY + 3, 12, 12)
        b.countPlusBtnBounds = RectBounds(countBoxX + countBoxW + 1, countY + 3, 12, 12)
        if (node.circuitNumber >= 0) { b.circuitIconBounds = RectBounds(mid + 24, top + 1, 16, 16) }
        b.resizeHandleBounds = RectBounds(x + cardW - 8, y + h - 8, 8, 8)
        if (node.portVisibility.totalHiddenCount > 0) { b.hiddenPortsBadgeBounds = RectBounds(x + TILE_INSET, top + Math.max(visInputs.size + (if (node.hasPowerTile()) 1 else 0), visOutputs.size) * TILE_PITCH, 18, 10) }
        return b
    }

    /** A tile on the card's left or right edge. */
    fun tileAt(onRight: Toggle, x: Int, cardW: Int, tileY: Int) = RectBounds(if (onRight == Toggle.ON) x + cardW - TILE_INSET - TILE_W else x + TILE_INSET, tileY, TILE_W, TILE_H)
    /** The slot on a tile. The wire meets the card edge level with the tile's middle, and the hit box reaches over the edge to the wire's dot. */
    fun port(index: Int, side: Side, onRight: Toggle, x: Int, cardW: Int, tile: RectBounds) = PortBounds(index, side, RectBounds(if (onRight == Toggle.ON) tile.x else x - 6, tile.y, TILE_W + TILE_INSET + 6, TILE_H), tile, (if (onRight == Toggle.ON) x + cardW else x).toFloat(), tile.y + TILE_H / 2f)
    fun tiles(visible: List<Int>, side: Side, onRight: Toggle, x: Int, cardW: Int, top: Int) = visible.mapIndexed { r, i -> port(i, side, onRight, x, cardW, tileAt(onRight, x, cardW, top + r * TILE_PITCH)) }

    class Bounds {
        data class RectBounds(val x: Int, val y: Int, val width: Int, val height: Int) {
            fun contains(px: Double, py: Double) = !isEmpty && px >= x && px <= x + width && py >= y && py <= y + height
            fun contains(px: Int, py: Int) = contains(px.toDouble(), py.toDouble())
            val isEmpty get() = width <= 0 || height <= 0
            companion object { val EMPTY = RectBounds(0, 0, 0, 0) }
        }

        data class PortBounds(val portIndex: Int, val side: Side, val hitBox: RectBounds, val slotBounds: RectBounds, val anchorX: Float, val anchorY: Float)
        var cardBounds = RectBounds.EMPTY
        var headerBounds = RectBounds.EMPTY
        var menuBtnBounds = RectBounds.EMPTY
        var nameBtnBounds = RectBounds.EMPTY
        /** The recipe part of the name, inside nameBtnBounds: picks another recipe for the machine. */
        var recipeBtnBounds = RectBounds.EMPTY
        var machineIconBounds = RectBounds.EMPTY
        var countMinusBtnBounds = RectBounds.EMPTY
        var countBoxBounds = RectBounds.EMPTY
        var countPlusBtnBounds = RectBounds.EMPTY
        var resizeHandleBounds = RectBounds.EMPTY
        var circuitIconBounds = RectBounds.EMPTY
        var linkedBadgeBounds = RectBounds.EMPTY
        var hiddenPortsBadgeBounds = RectBounds.EMPTY
        var powerTileBounds = RectBounds.EMPTY
        /** The machine's tier label in the head row: picks another tier. */
        var tierBounds = RectBounds.EMPTY
        /** The power's tier label on the power tile: picks a lower tier, or another machine tier when there is none. */
        var powerTierBounds = RectBounds.EMPTY
        var reasonBarBounds = RectBounds.EMPTY
        var targetBatchBadgeBounds = RectBounds.EMPTY
        var autoHeight = 0
        var cardHeight = 0
        var countScale = COUNT_SCALE
        var inputPorts: List<PortBounds> = listOf()
        var outputPorts: List<PortBounds> = listOf()

        fun hovered(ports: List<PortBounds>, mouseX: Double, mouseY: Double): PortBounds? {
            for (port in ports) { if (port.hitBox.contains(mouseX, mouseY)) return port }
            return null
        }

        fun tierLabelAt(mouseX: Double, mouseY: Double) = if (tierBounds.contains(mouseX, mouseY)) tierBounds else powerTierBounds.takeIf { it.contains(mouseX, mouseY) }
        fun isPointInside(mouseX: Double, mouseY: Double) = cardBounds.contains(mouseX, mouseY) || hovered(inputPorts, mouseX, mouseY) != null || hovered(outputPorts, mouseX, mouseY) != null || linkedBadgeBounds.contains(mouseX, mouseY) || targetBatchBadgeBounds.contains(mouseX, mouseY)
        fun getHoveredInputPortIndex(mouseX: Double, mouseY: Double) = hovered(inputPorts, mouseX, mouseY)?.portIndex ?: -1
        fun getHoveredOutputPortIndex(mouseX: Double, mouseY: Double) = hovered(outputPorts, mouseX, mouseY)?.portIndex ?: -1
        fun ports(side: Side) = if (side == Side.INPUT) inputPorts else outputPorts
        fun findPort(side: Side, index: Int) = ports(side).firstOrNull { it.portIndex == index }
        fun getPortBounds(side: Side, index: Int) = findPort(side, index)?.slotBounds?.let { doubleArrayOf(it.x.toDouble(), it.y.toDouble(), (it.x + it.width).toDouble(), (it.y + it.height).toDouble()) }

        /** A plain part of the card, where a press picks it up to drag: not a slot, button, count or badge. */
        fun isGrabArea(mouseX: Double, mouseY: Double): Boolean {
            for (r in arrayOf(menuBtnBounds, nameBtnBounds, tierBounds, powerTierBounds, machineIconBounds, countBoxBounds, countMinusBtnBounds, countPlusBtnBounds, circuitIconBounds, hiddenPortsBadgeBounds, targetBatchBadgeBounds)) { if (r.contains(mouseX, mouseY)) return false }
            return cardBounds.contains(mouseX, mouseY) && hovered(inputPorts, mouseX, mouseY) == null && hovered(outputPorts, mouseX, mouseY) == null
        }

        /** A plain part of the head row: double-click renames. */
        fun isHeaderHovered(mouseX: Double, mouseY: Double) = headerBounds.contains(mouseX, mouseY) && isGrabArea(mouseX, mouseY)
    }
}
