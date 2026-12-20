package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.client.ClientTutorial.Step
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelNode.Anchoring
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Events
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Supply
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.text
import kotlin.math.max
import kotlin.math.min
import net.minecraft.client.gui.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.eventbus.api.EventPriority
import org.lwjgl.glfw.GLFW
/**
 * The tutorial: the step-by-step basic tutorial, the fast track and the academy chapters
 * ([ClientTutorial.Tracks]). Board actions report in through the on... methods, and the board asks
 * the is...Glowing methods which button or slot to highlight.
 */
object ClientTutorial {
    val ELECTRIC_BLAST_FURNACE_ID = id("gtceu:electric_blast_furnace")!!
    var active = Toggle.OFF
    var currentStep = Step.STEP_1_ADD_RECIPE
    var currentScreen: ClientGuiScreen? = null
    var tutorialPageId: String? = null
    var fastTrackActive = Toggle.OFF
    var fastTrackStepIndex = 0
    var activeChapterId: String? = null
    var activeChapterStepIndex = 0
    var makerNodeId: String? = null
    var washerNodeId: String? = null
    var selectorNodeId: String? = null
    var stepActionCompleted = Toggle.OFF
    var stepResultDescKey: String? = null

    init {
        // Each event also looks up the tutorial page, which stops the tutorial if that page was deleted.
        val bus = MinecraftForge.EVENT_BUS
        bus.addListener(EventPriority.NORMAL, false, Events.Graph.WireConnected::class.java) { if (isTutorialGraph(it.graph)) onWireConnected(it.shiftDown) }
        bus.addListener(EventPriority.NORMAL, false, Events.Graph.WireDisconnected::class.java) { if (isTutorialGraph(it.graph)) currentScreen?.rebuildWidgets() }
        bus.addListener(EventPriority.NORMAL, false, Events.Graph.JunctionInserted::class.java) { if (isTutorialGraph(it.graph)) onJunctionInserted() }
        bus.addListener(EventPriority.NORMAL, false, Events.Graph.JunctionConfigured::class.java) { isTutorialGraph(it.graph) }
        bus.addListener(EventPriority.NORMAL, false, Events.Graph.PostSolve::class.java) { isTutorialGraph(it.graph) }
    }

    /** The user did what the step asks: show its result text, or move on when no board is open. */
    fun markStepActionCompleted(resultDescKey: String) {
        if (active == Toggle.OFF || stepActionCompleted == Toggle.ON) return
        val screen = currentScreen ?: return nextStep()
        stepActionCompleted = Toggle.ON
        stepResultDescKey = resultDescKey
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
        screen.rebuildWidgets()
    }

    /** Completes the basic tutorial step if it is the current one. */
    fun complete(step: Step): Boolean {
        if (currentStep != step) return false
        markStepActionCompleted(step.resultKey)
        return true
    }

    fun inChapter(chapterId: String, index: Int) = chapterId == activeChapterId && activeChapterStepIndex == index

    /** Completes a chapter step if it is the current one. */
    fun completeChapter(chapterId: String, index: Int): Boolean {
        if (!inChapter(chapterId, index)) return false
        markStepActionCompleted(Tracks.getChapterSteps(chapterId)[index].resultDescKey)
        return true
    }

    fun completeFastTrack(index: Int): Boolean {
        if (fastTrackActive == Toggle.OFF || fastTrackStepIndex != index) return false
        markStepActionCompleted(Tracks.fastTrackSteps[index].resultDescKey)
        return true
    }

    fun isTutorialPage(pageId: String?) = active == Toggle.ON && tutorialPageId != null && tutorialPageId == pageId

    /** The tutorial's page. If it was deleted, the tutorial stops and this returns null. */
    val tutorialPage: CoreStoragePages.Page? get() {
        if (active == Toggle.OFF || tutorialPageId == null) return null
        CoreStorage.getInstance().pageManager.pages.firstOrNull { it.id == tutorialPageId }?.let { return it }
        stopTutorial()
        return null
    }

    fun isTutorialGraph(graph: CoreModelGraph?) = active == Toggle.ON && graph != null && tutorialPage?.graph === graph

    fun startTutorial(screen: ClientGuiScreen?) {
        begin(screen, Toggle.OFF, null, text("gui.gtcalcboard.tutorial.page_name"))
        onStepEnter(currentStep)
    }

    fun startFastTrack(screen: ClientGuiScreen?) {
        begin(screen, Toggle.ON, null, text("gui.gtcalcboard.tutorial.fast_track.page_name"))
        setupTrackStep(Tracks.fastTrackSteps, 0)
    }

    fun startChapter(screen: ClientGuiScreen?, chapterId: String) {
        begin(screen, Toggle.OFF, chapterId, Tracks.chapterById[chapterId]?.title?.string ?: "Academy Chapter")
        setupTrackStep(Tracks.getChapterSteps(chapterId), 0)
    }

    /** Resets progress and makes a new page for the tutorial, so the user's own pages are never touched. */
    fun begin(screen: ClientGuiScreen?, fastTrack: Toggle, chapterId: String?, pageName: String) {
        currentScreen = screen
        active = Toggle.ON
        fastTrackActive = fastTrack
        fastTrackStepIndex = 0
        activeChapterId = chapterId
        activeChapterStepIndex = 0
        currentStep = Step.STEP_1_ADD_RECIPE
        stepActionCompleted = Toggle.OFF
        stepResultDescKey = null
        tutorialPageId = CoreStorage.getInstance().pageManager.addPage(pageName).id
        if (screen != null) {
            screen.dock.setFolded(Toggle.ON)
            screen.setPanX(screen.width / 2.0)
            screen.setPanY(screen.height / 2.0)
            screen.setZoom(1.0)
            screen.rebuildWidgets()
        }
        playSound(SoundEvents.UI_TOAST_IN, 1.0f)
    }

    fun stopTutorial() {
        active = Toggle.OFF
        fastTrackActive = Toggle.OFF
        fastTrackStepIndex = 0
        activeChapterId = null
        activeChapterStepIndex = 0
        currentStep = Step.STEP_1_ADD_RECIPE
        makerNodeId = null
        washerNodeId = null
        selectorNodeId = null
        tutorialPageId = null
        stepActionCompleted = Toggle.OFF
        stepResultDescKey = null
    }

    fun nextStep() {
        stepActionCompleted = Toggle.OFF
        stepResultDescKey = null
        when {
            fastTrackActive == Toggle.ON || activeChapterId != null -> {
                val steps = trackSteps()
                val index = if (fastTrackActive == Toggle.ON) ++fastTrackStepIndex else ++activeChapterStepIndex
                if (index >= steps.size) { completeTutorial() }
                else {
                    playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
                    setupTrackStep(steps, index)
                }
            }
            // The basic tutorial ends after the module step.
            currentStep == Step.STEP_9_COMPOUND_MODULE || currentStep == Step.COMPLETED -> completeTutorial()
            else -> {
                currentStep = Step.values()[currentStep.ordinal + 1]
                playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
                onStepEnter(currentStep)
            }
        }
    }

    fun trackSteps() = if (fastTrackActive == Toggle.ON) Tracks.fastTrackSteps else Tracks.getChapterSteps(activeChapterId)

    fun hasPreviousStep() = when {
        active == Toggle.OFF || currentStep == Step.COMPLETED -> false
        fastTrackActive == Toggle.ON -> fastTrackStepIndex > 0
        activeChapterId != null -> activeChapterStepIndex > 0
        else -> currentStep.ordinal > Step.STEP_1_ADD_RECIPE.ordinal
    }

    fun previousStep() {
        if (!hasPreviousStep()) return
        stepActionCompleted = Toggle.OFF
        stepResultDescKey = null
        playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.9f)
        if (fastTrackActive == Toggle.ON || activeChapterId != null) { setupTrackStep(trackSteps(), if (fastTrackActive == Toggle.ON) --fastTrackStepIndex else --activeChapterStepIndex) }
        else {
            currentStep = Step.values()[currentStep.ordinal - 1]
            onStepEnter(currentStep)
        }
    }

    fun completeTutorial() {
        stepActionCompleted = Toggle.OFF
        stepResultDescKey = null
        currentStep = Step.COMPLETED
        playSound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0f)
    }

    fun setupTrackStep(steps: List<StepDef>, index: Int) {
        val tutPage = tutorialPage ?: return
        if (index < 0 || index >= steps.size) return
        steps[index].setupAction(tutPage)
        currentScreen?.rebuildWidgets()
    }

    /** Switches to the tutorial page and builds the practice board for a basic tutorial step. */
    fun onStepEnter(step: Step) {
        val tutPage = tutorialPage ?: return
        val pages = CoreStorage.getInstance().pageManager
        if (pages.activePage !== tutPage) { pages.pages.indexOf(tutPage).let { if (it >= 0) pages.switchPage(it) } }
        val graph = tutPage.graph
        if (step == Step.STEP_2_DRAG_TO_SEARCH) {
            // Reuse the macerator, else the first card, else add a macerator.
            makerNodeId = (graph.findNodeById(makerNodeId) ?: graph.nodes.firstOrNull { !it.isJunction } ?: newMaker(-450.0, -50.0).also { graph.addNode(it) }).id
        }
        else if (step.ordinal >= Step.STEP_3_JUNCTION.ordinal && step.ordinal <= Step.STEP_9_COMPOUND_MODULE.ordinal) {
            val maker = graph.findNodeById(makerNodeId) ?: newMaker(-450.0, -50.0).also { makerNodeId = it.id; graph.addNode(it) }
            val washer = graph.findNodeById(washerNodeId) ?: newWasher(200.0, -50.0).also { washerNodeId = it.id; graph.addNode(it) }
            when (step) {
                // A direct wire for the user to double-click
                Step.STEP_3_JUNCTION -> { if (!connected(graph, maker.id, washer.id)) graph.addConnection(maker.id, 0, washer.id, 0) }
                Step.STEP_4_SHIFT_WIRING -> {
                    washer.machineCount = 1.0
                    if (firstJunction(graph) == null) graph.addConnection(addJunctionAfter(graph, maker).id, 0, washer.id, 0)
                }
                Step.STEP_5_JUNCTION_ETA -> {
                    val junction = firstJunction(graph) ?: addJunctionAfter(graph, maker)
                    junction.targetBatchAmount = 1000.0
                    washer.machineCount = 5.0
                    if (!connected(graph, junction.id, washer.id)) graph.addConnection(junction.id, 0, washer.id, 0)
                }
                Step.STEP_6_MACHINE_SELECTOR -> {
                    if (graph.findNodeById(selectorNodeId) == null) {
                        val furnace = CoreModelNode.create(id("gtceu:lv_electric_blast_furnace"), "Iron Ingot to Steel", 200.0, 120.0, Voltage.LV)
                        furnace.recipeCategoryId = ELECTRIC_BLAST_FURNACE_ID
                        furnace.availableWorkstations = mutableListOf(id("gtceu:lv_electric_blast_furnace")!!, ELECTRIC_BLAST_FURNACE_ID)
                        furnace.addInput(CoreModelRecipe.Stack.item(id("minecraft:iron_ingot"), "Iron Ingot", 1.0))
                        furnace.addOutput(CoreModelRecipe.Stack.item(id("gtceu:steel_ingot"), "Steel Ingot", 1.0))
                        furnace.setPos(850.0, -50.0)
                        furnace.machineCount = 1.0
                        furnace.setMultiblock(Build.SINGLEBLOCK)
                        selectorNodeId = furnace.id
                        graph.addNode(furnace)
                    }
                }
                Step.STEP_7_MACHINE_CONFIG -> washer.machineCount = 5.0
                Step.STEP_8_GROUP_BOX -> graph.clearBoxes()
                Step.STEP_9_COMPOUND_MODULE -> {
                    if (graph.boxes.isEmpty()) { graph.addBox(CoreModelBox.createFromNodes(text("gui.gtcalcboard.default_frame_name"), listOf(maker, washer), CoreModelBox.COLOR_BLUE)) }
                    currentScreen?.dock?.show(ClientGuiDock.Tab.OVERVIEW)
                }
                else -> {}
            }
        }
        else { return }
        currentScreen?.rebuildWidgets()
    }

    /** A junction right of the maker, carrying its first output and wired from it. */
    fun addJunctionAfter(graph: CoreModelGraph, maker: CoreModelNode): CoreModelNode {
        val junction = CoreModelNode.createJunction(maker.posX + maker.cardWidth + CoreLayout.COLUMN_GAP, maker.posY + 20)
        maker.outputs.firstOrNull()?.let { junction.bindJunctionIngredient(it.copy()) }
        graph.addNode(junction)
        graph.addConnection(maker.id, 0, junction.id, 0)
        return junction
    }

    fun newMaker(x: Double, y: Double) = CoreModelNode.create("Macerator (Tutorial)", 20.0, 8.0, Voltage.LV).also {
        it.addInput(CoreModelRecipe.Stack.item(id("gtceu:iron_ore"), "Iron Ore", 1.0))
        it.addOutput(CoreModelRecipe.Stack.item(id("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 5.0))
        it.setPos(x, y)
        it.machineCount = 1.0
    }

    fun newWasher(x: Double, y: Double) = CoreModelNode.create("Ore Washer (Tutorial)", 20.0, 16.0, Voltage.LV).also {
        it.addInput(CoreModelRecipe.Stack.item(id("gtceu:crushed_iron_ore"), "Crushed Iron Ore", 1.0))
        it.addOutput(CoreModelRecipe.Stack.item(id("gtceu:purified_iron_ore"), "Purified Iron Ore", 1.0))
        it.setPos(x, y)
        it.machineCount = 1.0
    }

    fun connected(graph: CoreModelGraph, fromId: String?, toId: String?) = graph.connections.any { it.fromNodeId == fromId && it.toNodeId == toId }
    /** The first card (not a junction) with this name, or null. */
    fun findNode(graph: CoreModelGraph, name: String) = graph.nodes.firstOrNull { !it.isJunction && name == it.name }
    fun firstJunction(graph: CoreModelGraph) = graph.nodes.firstOrNull { it.isJunction }
    // --- What the user did. Each may complete the current step. ---
    fun onPanOrZoom() {}
    fun onRecipeLookup() {}
    fun onNodeRenamed() {}
    fun onNodeRemoved(node: CoreModelNode?) {}
    fun onSubpageEntered() {}
    fun onSelectAll() {}
    fun onPasted() {}
    fun onCut() {}
    fun onUndo() {}
    fun onRedo() {}

    fun onNodeAdded(node: CoreModelNode?) {
        if (active == Toggle.OFF || stepActionCompleted == Toggle.ON || completeFastTrack(0)) return
        when {
            currentStep == Step.STEP_1_ADD_RECIPE -> complete(Step.STEP_1_ADD_RECIPE)
            // The card added next to the maker becomes the washer.
            currentStep == Step.STEP_2_DRAG_TO_SEARCH -> { if (node != null && node.id != makerNodeId) washerNodeId = node.id }
            node != null && node.isJunction -> complete(Step.STEP_3_JUNCTION)
        }
    }

    fun onWireConnected(shiftDown: Toggle) { if (!completeFastTrack(1) && !complete(Step.STEP_2_DRAG_TO_SEARCH)) complete(Step.STEP_4_SHIFT_WIRING) }
    fun onJunctionInserted() { if (!completeChapter("ch2_wiring", 0)) complete(Step.STEP_3_JUNCTION) }
    fun onBalanceTriggered() { if (!completeFastTrack(2) && !completeChapter("ch1_solver", 1) && !completeChapter("ch1_solver", 3)) complete(Step.STEP_4_SHIFT_WIRING) }
    fun onRateUnitToggled() { completeFastTrack(3) }
    fun onIntegerRatioTriggered() { completeChapter("ch1_solver", 2) }
    fun onFractionalRatioTriggered() { if (!completeChapter("ch1_solver", 2)) completeChapter("ch1_solver", 3) }
    fun onAnchorConfigured() { completeChapter("ch1_solver", 0) }
    fun onLoopScaled() { completeChapter("ch1_solver", 3) }
    fun onWirePriorityChanged(edge: CoreModelGraph.ConnectionEdge?, priority: Int) { completeChapter("ch2_wiring", 1) }
    fun onPortVoidConfigured() { completeChapter("ch2_wiring", 2) }
    fun onPortTagCycled() { completeChapter("ch2_wiring", 3) }
    fun onSubpageExited() { completeChapter("ch3_packaging", 2) }
    fun onPageSettingsConfigured() { completeChapter("ch4_workspace", 0) }
    fun onGlobalBalanceOpened() { completeChapter("ch4_workspace", 2) }
    fun onTargetBatchConfigured(node: CoreModelNode?, amount: Double) { complete(Step.STEP_5_JUNCTION_ETA) }
    fun onMachineSwitched(node: CoreModelNode?, newWs: ResourceLocation?) { if (node != null && (node.isMultiblock || ELECTRIC_BLAST_FURNACE_ID == newWs)) complete(Step.STEP_6_MACHINE_SELECTOR) }
    fun onMachineConfigOpened() { complete(Step.STEP_7_MACHINE_CONFIG) }
    fun onBoxCreated() { complete(Step.STEP_8_GROUP_BOX) }
    fun onModuleGrouped() { if (!completeChapter("ch3_packaging", 1)) complete(Step.STEP_9_COMPOUND_MODULE) }
    fun onModuleExpanded() { complete(Step.STEP_9_COMPOUND_MODULE) }
    fun onShared() { completeChapter("ch3_packaging", 0) }
    fun onBOMOpened() { completeChapter("ch3_packaging", 3) }
    fun onPagesTabOpened() { if (!completeChapter("ch4_workspace", 1)) complete(Step.STEP_13_FOLDER_BROWSER) }
    val isFastTrackActive get() = active == Toggle.ON && fastTrackActive == Toggle.ON
    val isChapterActive get() = active == Toggle.ON && activeChapterId != null
    val activeChapter get() = activeChapterId?.let { Tracks.chapterById[it] }
    // --- Highlights ---
    fun waiting() = active == Toggle.ON && stepActionCompleted == Toggle.OFF
    /** The menu button of the card to balance around, whose menu holds Balance Around This. */
    fun isNodeMenuGlowing(nodeId: String?) = waiting() && nodeId != null && inChapter("ch1_solver", 0) && tutorialPage?.let { findNode(it.graph, "Plate Bender") }?.id == nodeId
    fun isMachineIconGlowing(nodeId: String?) = waiting() && currentStep == Step.STEP_6_MACHINE_SELECTOR && selectorNodeId != null && selectorNodeId == nodeId
    fun isMachineSelectorRowGlowing(machineId: ResourceLocation?) = waiting() && currentStep == Step.STEP_6_MACHINE_SELECTOR && ELECTRIC_BLAST_FURNACE_ID == machineId
    /** The junction step of the old advanced tutorial no longer exists, so no junction glows. */
    fun isJunctionGlowing(nodeId: String?) = false
    fun isBoxCollapseButtonGlowing(boxId: String?) = waiting() && currentStep == Step.STEP_9_COMPOUND_MODULE

    fun isWireGlowing(fromNodeId: String?, toNodeId: String?) = when {
        !waiting() -> false
        fastTrackActive == Toggle.ON && (fastTrackStepIndex == 2 || fastTrackStepIndex == 3) -> true
        inChapter("ch2_wiring", 0) || inChapter("ch2_wiring", 1) -> true
        currentStep == Step.STEP_3_JUNCTION -> washerNodeId != null && washerNodeId == toNodeId || makerNodeId != null && makerNodeId == fromNodeId
        else -> currentStep == Step.STEP_4_SHIFT_WIRING && washerNodeId != null && washerNodeId == toNodeId
    }

    fun isPortGlowing(nodeId: String?, side: Side, portIdx: Int): Boolean {
        if (!waiting() || nodeId == null) return false
        val firstOutput = side == Side.OUTPUT && portIdx == 0
        val firstInput = side == Side.INPUT && portIdx == 0
        if (fastTrackActive == Toggle.ON && fastTrackStepIndex == 1 && firstOutput && nodeId == makerNodeId) return true
        if (inChapter("ch1_solver", 3)) {
            tutorialPage?.let { page ->
                val bath = findNode(page.graph, "Chemical Bath")
                val feed = findNode(page.graph, "Acid Supply Tank")
                if (bath != null && feed != null) {
                    if (firstInput && bath.id == nodeId) return true
                    // Until the tank is wired to the bath, its output glows too.
                    if (firstOutput && feed.id == nodeId && !connected(page.graph, feed.id, bath.id)) return true
                }
            }
        }
        if ("ch2_wiring" == activeChapterId) {
            tutorialPage?.let { page ->
                val name = if (activeChapterStepIndex == 2 && side == Side.OUTPUT && portIdx == 1) "Air Separator" else if (activeChapterStepIndex == 3 && firstInput) "Plate Extruder" else null
                if (name != null && findNode(page.graph, name)?.id == nodeId) return true
            }
        }
        if (currentStep == Step.STEP_2_DRAG_TO_SEARCH && firstOutput && nodeId == makerNodeId) return true
        if (currentStep != Step.STEP_4_SHIFT_WIRING) return false
        val sourceId = tutorialPage?.let { firstJunction(it.graph) }?.id ?: makerNodeId
        return firstOutput && nodeId == sourceId || firstInput && nodeId == washerNodeId
    }

    /** Pulsing border colour for highlighted buttons, between POWER and TEXT. */
    fun getGlowBorderColor(defaultBorder: Int) = glowFactor().let { f -> Theme.alpha(intArrayOf(16, 8, 0).sumOf { lerp((Theme.POWER shr it) and 0xFF, (Theme.TEXT shr it) and 0xFF, f) shl it }, 0xFF) }
    fun getGlowBgColor(defaultBg: Int) = Theme.alpha(Theme.POWER, lerp(0x30, 0x60, glowFactor()))
    fun glowFactor() = (0.5 + 0.5 * Math.sin(System.currentTimeMillis() % 1200 / 600.0f * Math.PI)).toFloat()
    fun lerp(a: Int, b: Int, f: Float) = (a * (1 - f) + b * f).toInt()

    /** Tutorial steps. It ends after STEP_9; the rest are from an old tutorial but count in "Step n/13". */
    enum class Step(suffix: String) {
        STEP_1_ADD_RECIPE("step1"), STEP_2_DRAG_TO_SEARCH("step2"), STEP_3_JUNCTION("step3"), STEP_4_SHIFT_WIRING("step4"), STEP_5_JUNCTION_ETA("step5_junction"), STEP_6_MACHINE_SELECTOR("step5_selector"), STEP_7_MACHINE_CONFIG("step5"), STEP_8_GROUP_BOX("step6"), STEP_9_COMPOUND_MODULE("step7"), STEP_10_SHARED_MACHINE("step8"), STEP_11_BOM_INSPECTION("step9"), STEP_12_JUNCTION_SUPPLY("step10"), STEP_13_FOLDER_BROWSER("step11"), COMPLETED("completed");
        val stepNumber get() = ordinal + 1
        /** Lang keys are gui.gtcalcboard.tutorial.KEY_title, KEY_desc and KEY_result. */
        val key = "gui.gtcalcboard.tutorial.$suffix"
        val titleKey get() = "${key}_title"
        val descKey get() = "${key}_desc"
        /** COMPLETED has no result text of its own and uses its description. */
        val resultKey get() = if (this == COMPLETED) descKey else "${key}_result"
    }

    /** One-time tips shown while using the board outside the tutorial. Clicking one opens the matching chapter. */
    object Nudges {
        const val NUDGE_DISPLAY_DURATION_MS = 5000L
        val nudges = listOf(Nudge("nudge_auto_connect", Component.translatable("gui.gtcalcboard.nudge.auto_connect"), "Shift+C", "ch2_wiring") { g -> g.nodes.count { !it.isJunction } >= 2 && g.connections.isEmpty() }, Nudge("nudge_wire_reroute", Component.translatable("gui.gtcalcboard.nudge.wire_reroute"), "Double-Click", "ch2_wiring", ::hasLongWire), Nudge("nudge_loop_damped", Component.translatable("gui.gtcalcboard.nudge.loop_damped"), "Shift+RClick", "ch1_solver", ::hasDampedLoop), Nudge("nudge_byproduct_void", Component.translatable("gui.gtcalcboard.nudge.byproduct_void"), "Shift+RClick", "ch2_wiring", ::hasUnusedByproduct), Nudge("nudge_module_subpage", Component.translatable("gui.gtcalcboard.nudge.module_subpage"), "Double-Click", "ch3_packaging") { g -> g.nodes.any { it.isModule } })
        val seenNudges = HashSet<String>()

        var nudgesEnabled = Toggle.ON
            set(enabled) {
                field = enabled
                if (enabled == Toggle.OFF) dismissActiveNudge()
            }

        /** The tip on screen, until it has shown for NUDGE_DISPLAY_DURATION_MS. */
        var activeNudge: Nudge? = null
            get() {
                if (field != null && System.currentTimeMillis() - activeNudgeTimestamp > NUDGE_DISPLAY_DURATION_MS) field = null
                return field
            }

        var activeNudgeTimestamp = 0L

        fun dismissActiveNudge() {
            activeNudge = null
            activeNudgeTimestamp = 0L
        }

        /** Shows the first tip not seen yet whose situation is on the page. */
        fun checkTriggers(page: CoreStoragePages.Page?) {
            if (nudgesEnabled == Toggle.OFF || page == null || active == Toggle.ON || activeNudge != null) return
            val nudge = nudges.firstOrNull { it.id !in seenNudges && it.trigger(page.graph) } ?: return
            seenNudges.add(nudge.id)
            activeNudge = nudge
            activeNudgeTimestamp = System.currentTimeMillis()
        }

        fun hasLongWire(graph: CoreModelGraph) = graph.connections.any { edge ->
            val from = graph.findNodeById(edge.fromNodeId)
            val to = graph.findNodeById(edge.toNodeId)
            from != null && to != null && Math.hypot(to.posX - from.posX, to.posY - from.posY) >= 2.0 * CoreModelNode.DEFAULT_CARD_WIDTH
        }

        fun hasDampedLoop(graph: CoreModelGraph) = graph.nodes.any { n -> !n.isJunction && n.inputs.indices.any { i -> graph.getInputPortStats(n, i).let { it.unfedDampedLoop == Toggle.ON || it.recirculating == Toggle.ON } } }
        fun hasUnusedByproduct(graph: CoreModelGraph) = graph.nodes.any { n -> !n.isJunction && n.outputs.indices.any { i -> graph.getOutputPortStats(n, i).surplusRate() > 0.001 && !n.portVisibility.isOutputPortVoided(i) } }
    }

    /** The tip box in the bottom-right corner. */
    object NudgeToast {
        const val TOAST_WIDTH = 300
        const val TOAST_HEIGHT = 48
        val KIT = ClientDialog.Kit()

        fun render(graphics: GuiGraphics, screen: ClientGuiScreen, mouseX: Int, mouseY: Int) {
            val nudge = Nudges.activeNudge ?: return
            val x = screen.width - TOAST_WIDTH - 16
            val y = screen.height - TOAST_HEIGHT - 16
            val k = KIT.begin(graphics, mouseX, mouseY)
            val hover = k.hit(x, y, TOAST_WIDTH, TOAST_HEIGHT) {
                Nudges.dismissActiveNudge()
                startChapter(screen, nudge.chapterId)
            }
            k.box(x, y, TOAST_WIDTH, TOAST_HEIGHT, Theme.PANEL, if (hover) Theme.HOVER_LINE else Theme.CARD_LINE)
            k.text(text("gui.gtcalcboard.nudge.tip_tag"), x + 8, y + 6, Theme.TEXT)
            k.textRight(nudge.shortcut, x + TOAST_WIDTH - 22, y + 6, Theme.FAINT)
            k.closeBox(x + TOAST_WIDTH - 18, y + 3) { Nudges.dismissActiveNudge() }
            k.font.split(nudge.message, TOAST_WIDTH - 16).take(2).forEachIndexed { i, line -> graphics.drawString(k.font, line, x + 8, y + 20 + i * 11, Theme.MUTED, false) }
        }

        fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) = button == 0 && Nudges.activeNudge != null && KIT.click(mouseX, mouseY)
    }

    /** A tip: its text, the shortcut shown on it, the chapter it opens, and when it shows. */
    data class Nudge(val id: String, val message: Component, val shortcut: String, val chapterId: String, val trigger: (CoreModelGraph) -> Boolean)
    /** An academy chapter, as listed in the tutorial launcher. */
    data class Chapter(val id: String, val title: Component, val description: Component)

    /** One step of the fast track or a chapter: its lang keys and what to put on the page first. */
    data class StepDef(val titleKey: String, val descKey: String, val resultDescKey: String, val setupAction: (CoreStoragePages.Page) -> Unit) {
        val title: Component get() = Component.translatable(titleKey)
        val description: Component get() = Component.translatable(descKey)
        val resultDescription: Component get() = Component.translatable(resultDescKey)
    }

    /** The fast track and the academy chapters: their steps and the practice board each step starts with. */
    object Tracks {
        val chapterById = LinkedHashMap<String, Chapter>()
        val chapterStepDefs = LinkedHashMap<String, List<StepDef>>()
        val fastTrackSteps = steps("gui.gtcalcboard.tutorial.fast_track", { it.graph.clear() }, ::setupFastTrackStep2, ::setupFastTrackStep3, ::setupFastTrackStep4)

        init {
            chapter("ch1_solver", "gui.gtcalcboard.tutorial.chapter.ch1", Component.translatable("gui.gtcalcboard.tutorial.chapter.ch1.title"), Component.translatable("gui.gtcalcboard.tutorial.chapter.ch1.desc"), ::setupCh1Step1, ::setupCh1Step2, ::setupCh1Step3, ::setupCh1Step4)
            chapter("ch2_wiring", "gui.gtcalcboard.tutorial.chapter.ch2", Component.translatable("gui.gtcalcboard.tutorial.chapter.ch2.title"), Component.translatable("gui.gtcalcboard.tutorial.chapter.ch2.desc"), ::setupCh2Step1, ::setupCh2Step2, ::setupCh2Step3, ::setupCh2Step4)
            chapter("ch3_packaging", "gui.gtcalcboard.tutorial.chapter.ch3", Component.translatable("gui.gtcalcboard.tutorial.chapter.ch3.title"), Component.translatable("gui.gtcalcboard.tutorial.chapter.ch3.desc"), ::setupCh3Step1, ::setupCh3Step2, ::setupCh3Step3, ::setupCh3Step4)
            chapter("ch4_workspace", "gui.gtcalcboard.tutorial.chapter.ch4", Component.translatable("gui.gtcalcboard.tutorial.chapter.ch4.title"), Component.translatable("gui.gtcalcboard.tutorial.chapter.ch4.desc"), ::setupCh4Step1, { it.setFolderPath("Factory/Refining") }, ::setupCh4Step3)
        }

        val chapters get() = ArrayList(chapterById.values)
        fun getChapterSteps(chapterId: String?) = chapterId?.let { chapterStepDefs[it] } ?: emptyList()

        fun chapter(id: String, keyPrefix: String, title: Component, description: Component, vararg setups: (CoreStoragePages.Page) -> Unit) {
            chapterStepDefs[id] = steps(keyPrefix, *setups)
            chapterById[id] = Chapter(id, title, description)
        }

        /** Step n uses the lang keys PREFIX.stepN_title, PREFIX.stepN_desc and PREFIX.stepN_result. */
        fun steps(keyPrefix: String, vararg setups: (CoreStoragePages.Page) -> Unit) = setups.mapIndexed { i, setup -> "$keyPrefix.step${i + 1}".let { StepDef("${it}_title", "${it}_desc", "${it}_result", setup) } }
        // --- Small builders for the practice boards ---
        fun item(key: String, name: String, amount: Double) = CoreModelRecipe.Stack.item(id(key), name, amount)
        fun fluid(key: String, name: String, amount: Double) = CoreModelRecipe.Stack.fluid(id(key), name, amount)

        /** An LV machine at (x, y) with these slots, and its machine count when one is given. */
        fun machine(name: String, duration: Double, eut: Double, x: Double, y: Double, count: Double? = null, ins: List<CoreModelRecipe.Stack> = listOf(), outs: List<CoreModelRecipe.Stack> = listOf()) = CoreModelNode.create(name, duration, eut, Voltage.LV).also { node ->
            node.setPos(x, y)
            ins.forEach(node::addInput)
            outs.forEach(node::addOutput)
            count?.let { node.machineCount = it }
        }

        /** Empties the page and puts these machines on it. */
        fun fresh(page: CoreStoragePages.Page, vararg nodes: CoreModelNode): CoreModelGraph {
            page.graph.clear()
            for (node in nodes) page.graph.addNode(node)
            return page.graph
        }

        fun wire(graph: CoreModelGraph, from: CoreModelNode, to: CoreModelNode) { graph.addConnection(from.id, 0, to.id, 0) }
        // --- Fast track ---
        fun setupFastTrackStep2(page: CoreStoragePages.Page) { makerNodeId = (page.graph.nodes.firstOrNull { !it.isJunction } ?: newMaker(-400.0, -40.0).also { fresh(page, it) }).id }

        fun setupFastTrackStep3(page: CoreStoragePages.Page) {
            if (page.graph.findNodeById(makerNodeId) != null && page.graph.findNodeById(washerNodeId) != null && connected(page.graph, makerNodeId, washerNodeId)) return
            val maker = newMaker(-400.0, -40.0)
            val washer = newWasher(250.0, -40.0)
            wire(fresh(page, maker, washer), maker, washer)
            makerNodeId = maker.id
            washerNodeId = washer.id
        }

        fun setupFastTrackStep4(page: CoreStoragePages.Page) {
            if (page.graph.findNodeById(washerNodeId)?.let { Math.abs(it.machineCount - 5.0) < 0.001 } == true) return
            setupFastTrackStep3(page)
            page.graph.findNodeById(washerNodeId)?.machineCount = 5.0
        }

        // --- Chapter 1: the solver ---
        fun setupCh1Step1(page: CoreStoragePages.Page) {
            val smelter = machine("Iron Smelter", 20.0, 32.0, -400.0, -40.0, 1.0, listOf(item("minecraft:iron_ore", "Iron Ore", 1.0)), listOf(item("minecraft:iron_ingot", "Iron Ingot", 1.0)))
            val bender = machine("Plate Bender", 20.0, 32.0, 300.0, -40.0, 2.0, listOf(item("minecraft:iron_ingot", "Iron Ingot", 1.0)), listOf(item("gtceu:iron_plate", "Iron Plate", 1.0)))
            wire(fresh(page, smelter, bender), smelter, bender)
        }

        fun setupCh1Step2(page: CoreStoragePages.Page) {
            if (findNode(page.graph, "Plate Bender") == null) setupCh1Step1(page)
            findNode(page.graph, "Plate Bender")?.anchoring = Anchoring.ANCHOR
        }

        fun setupCh1Step3(page: CoreStoragePages.Page) {
            val wiremill = machine("Wire Mill", 40.0, 30.0, -400.0, -40.0, 2.0, listOf(item("minecraft:copper_ingot", "Copper Ingot", 1.0)), listOf(item("gtceu:copper_single_wire", "Copper Wire", 2.0)))
            val assembler = machine("Cable Assembler", 40.0, 30.0, 300.0, -40.0, 1.0, listOf(item("gtceu:copper_single_wire", "Copper Wire", 3.0)), listOf(item("gtceu:copper_single_cable", "Copper Cable", 1.0)))
            assembler.anchoring = Anchoring.ANCHOR
            wire(fresh(page, wiremill, assembler), wiremill, assembler)
        }

        fun setupCh1Step4(page: CoreStoragePages.Page) {
            val feed = machine("Acid Supply Tank", 20.0, 30.0, -600.0, 40.0, 1.0, outs = listOf(fluid("gtceu:sulfuric_acid", "Sulfuric Acid", 10.0)))
            val bath = machine("Chemical Bath", 20.0, 30.0, -50.0, -70.0, 1.0, listOf(fluid("gtceu:sulfuric_acid", "Sulfuric Acid", 100.0), item("minecraft:raw_iron", "Raw Iron", 1.0)), listOf(fluid("gtceu:iron_slurry", "Iron Slurry", 100.0), item("gtceu:purified_iron_ore", "Purified Iron", 1.0)))
            val centrifuge = machine("Acid Centrifuge", 20.0, 30.0, 400.0, 40.0, 1.0, listOf(fluid("gtceu:iron_slurry", "Iron Slurry", 100.0)), listOf(fluid("gtceu:sulfuric_acid", "Sulfuric Acid", 80.0), item("gtceu:iron_dust", "Iron Dust", 1.0)))
            // The tank is left unwired: the user wires it into the loop.
            val graph = fresh(page, feed, bath, centrifuge)
            wire(graph, bath, centrifuge)
            wire(graph, centrifuge, bath)
        }

        // --- Chapter 2: wiring ---
        fun setupCh2Step1(page: CoreStoragePages.Page) {
            val pump = machine("Primary Pump", 20.0, 16.0, -600.0, -40.0, outs = listOf(fluid("gtceu:water", "Water", 1000.0)))
            val consumer = machine("Main Consumer", 20.0, 16.0, 500.0, -40.0, ins = listOf(fluid("gtceu:water", "Water", 1000.0)))
            wire(fresh(page, pump, consumer), pump, consumer)
        }

        fun setupCh2Step2(page: CoreStoragePages.Page) {
            val pump = machine("Primary Pump", 20.0, 16.0, -500.0, -40.0, outs = listOf(fluid("gtceu:water", "Water", 1000.0)))
            val junction = CoreModelNode.createJunction(0.0, -40.0).also { it.bindJunctionIngredient(fluid("gtceu:water", "Water", 1000.0)) }
            val lineA = machine("Line A (Priority)", 20.0, 16.0, 500.0, -90.0, ins = listOf(fluid("gtceu:water", "Water", 600.0)))
            val lineB = machine("Line B (Surplus)", 20.0, 16.0, 500.0, 30.0, ins = listOf(fluid("gtceu:water", "Water", 600.0)))
            val graph = fresh(page, pump, junction, lineA, lineB)
            wire(graph, pump, junction)
            wire(graph, junction, lineA)
            wire(graph, junction, lineB)
        }

        fun setupCh2Step3(page: CoreStoragePages.Page) {
            val separator = machine("Air Separator", 20.0, 30.0, -400.0, -40.0, null, listOf(fluid("gtceu:air", "Air", 200.0)), listOf(fluid("gtceu:nitrogen", "Nitrogen", 150.0), fluid("gtceu:oxygen", "Oxygen", 50.0)))
            val consumer = machine("Nitrogen Consumer", 20.0, 30.0, 350.0, -40.0, ins = listOf(fluid("gtceu:nitrogen", "Nitrogen", 150.0)))
            wire(fresh(page, separator, consumer), separator, consumer)
        }

        fun setupCh2Step4(page: CoreStoragePages.Page) {
            val ingot = item("minecraft:iron_ingot", "Iron Ingot", 1.0)
            ingot.addAlternative(id("gtceu:aluminium_ingot"))
            ingot.addAlternative(id("minecraft:copper_ingot"))
            fresh(page, machine("Plate Extruder", 20.0, 30.0, 0.0, -40.0, null, listOf(ingot), listOf(item("gtceu:iron_plate", "Plate", 1.0))))
        }

        // --- Chapter 3: packaging ---
        fun setupCh3Step1(page: CoreStoragePages.Page) {
            val counts = doubleArrayOf(0.15, 0.20, 0.10)
            fresh(page, *Array(3) { i ->
                CoreModelNode.create(id("gtceu:lv_cutter"), "Cutter ${i + 1}", 20.0, 30.0, Voltage.LV).also {
                    it.machineCount = counts[i]
                    it.setPos(-540.0 + i * 360, -40.0)
                }
            })
        }

        fun setupCh3Step2(page: CoreStoragePages.Page) {
            if (page.graph.boxes.isNotEmpty()) return
            val a = machine("Module Step A", 20.0, 30.0, -300.0, -40.0)
            val b = machine("Module Step B", 20.0, 30.0, 300.0, -40.0)
            fresh(page, a, b).addBox(CoreModelBox.createFromNodes("Factory Block", listOf(a, b), CoreModelBox.COLOR_BLUE))
        }

        fun setupCh3Step3(page: CoreStoragePages.Page) {
            page.graph.clear()
            val pages = CoreStorage.getInstance().pageManager
            val subPage = pages.pages.firstOrNull { it.isModuleSubPage && page.id == it.parentPageId }?.also { it.graph.clear() } ?: pages.addPage("Sub Module Page").also {
                it.setPageType(CoreStorage.PageType.MODULE)
                it.setParentPageId(page.id)
            }
            subPage.graph.addNode(machine("Sub Inner A", 20.0, 30.0, -250.0, -30.0))
            subPage.graph.addNode(machine("Sub Inner B", 20.0, 30.0, 250.0, -30.0))
            val moduleNode = machine("Compound Module Card", 20.0, 30.0, 0.0, 0.0)
            moduleNode.setModule(Toggle.ON)
            moduleNode.subPageId = subPage.id
            subPage.setParentModuleNodeId(moduleNode.id)
            page.graph.addNode(moduleNode)
        }

        fun setupCh3Step4(page: CoreStoragePages.Page) {
            fresh(page, CoreModelNode.create(id("gtceu:electric_blast_furnace"), "Electric Blast Furnace", 200.0, 120.0, Voltage.LV).also {
                it.setMultiblock(Build.MULTIBLOCK)
                it.machineCount = 1.0
                it.setPos(0.0, -40.0)
            })
        }

        // --- Chapter 4: workspace ---
        fun setupCh4Step1(page: CoreStoragePages.Page) {
            page.graph.clear()
            page.defaultVoltageTier = Voltage.LV
            page.graph.addNode(machine("LV Wiremill", 20.0, 30.0, 0.0, -40.0))
        }

        fun setupCh4Step3(page: CoreStoragePages.Page) { fresh(page, machine("Page A Pump", 20.0, 100.0, 0.0, -40.0, outs = listOf(fluid("minecraft:water", "Water", 500.0)))) }
    }
}

object ClientTutorialUi {
    /** Draws text wrapped to a width, at most `max` lines. */
    fun wrapped(k: Kit, text: Component, x: Int, y: Int, width: Int, lineH: Int, max: Int, color: Int) { k.font.split(text, width).take(max).forEachIndexed { i, line -> k.g.drawString(k.font, line, x, y + i * lineH, color, false) } }

    /** A centred pop-up that shrinks to fit. Welcome and Launcher get the screen through its field. */
    abstract class Fitted(screen: ClientGuiScreen?, val maxW: Int, val maxH: Int) : ClientDialog.Popup(screen, maxW, maxH) {
        var screen: ClientGuiScreen
            get() = parent
            set(value) { parent = value }

        override fun renderModal(context: ClientDialog.ModalContext) {
            w = min(maxW, screen.width - 24)
            h = min(maxH, screen.height - 24)
            super.renderModal(context)
        }
    }

    /** The tutorial card at the bottom of the board, with its Back, Skip and Next buttons. */
    object Overlay {
        val KIT = Kit()

        fun render(graphics: GuiGraphics, font: Font, screen: ClientGuiScreen, screenW: Int, screenH: Int, mouseX: Int, mouseY: Int) {
            if (ClientTutorial.active == Toggle.OFF) return
            val k = KIT.begin(graphics, mouseX, mouseY)
            val done = ClientTutorial.stepActionCompleted == Toggle.ON
            val hasPrev = ClientTutorial.currentStep != Step.COMPLETED && ClientTutorial.hasPreviousStep()
            val nextText = text(if (ClientTutorial.currentStep == Step.COMPLETED) "gui.gtcalcboard.tutorial.finish" else if (done) "gui.gtcalcboard.tutorial.continue_btn" else "gui.gtcalcboard.tutorial.next")
            val skipText = text("gui.gtcalcboard.tutorial.skip")
            val prevText = text("gui.gtcalcboard.tutorial.prev")
            val nextW = max(64, font.width(nextText) + 16)
            val skipW = max(54, font.width(skipText) + 16)
            val prevW = max(54, font.width(prevText) + 16)
            val w = min(620, screenW - 32)
            val textW = max(160, w - nextW - (if (ClientTutorial.currentStep == Step.COMPLETED) 0 else skipW + 6) - (if (hasPrev) prevW + 6 else 0) - 24)
            val (title, body) = titleAndText()
            val lines = font.split(Component.literal(body), textW)
            val h = max(72, 32 + lines.size * 11)
            val x = (screenW - w) / 2
            val y = screenH - h - 12
            k.box(x, y, w, h, Theme.PANEL, if (done) ClientTutorial.getGlowBorderColor(Theme.POWER) else Theme.POWER)
            k.text(title, x + 10, y + 8, Theme.POWER)
            lines.forEachIndexed { i, line -> graphics.drawString(font, line, x + 10, y + 22 + i * 11, if (done) Theme.TEXT else Theme.MUTED, false) }
            val btnY = y + h - 26
            val nextX = x + w - nextW - 10
            val skipX = nextX - skipW - 6
            k.button(nextText, nextX, btnY, nextW, 18, if (ClientTutorial.currentStep == Step.COMPLETED || done) Kit.Style.PRIMARY else Kit.Style.NORMAL, if (ClientTutorial.currentStep == Step.COMPLETED) Runnable { ClientTutorial.stopTutorial() } else Runnable { ClientTutorial.nextStep() })
            if (ClientTutorial.currentStep != Step.COMPLETED) k.button(skipText, skipX, btnY, skipW, 18) { ClientTutorial.stopTutorial() }
            if (hasPrev) k.button(prevText, skipX - prevW - 6, btnY, prevW, 18) { ClientTutorial.previousStep() }
        }

        fun mouseClicked(screen: ClientGuiScreen, screenW: Int, screenH: Int, mouseX: Double, mouseY: Double, button: Int) = ClientTutorial.active == Toggle.ON && button == 0 && KIT.click(mouseX, mouseY)

        /** The card's title, with progress such as "Fast Track 2/4", "Chapter - 1/4" or "Step 3/13", and its text. */
        fun titleAndText(): Pair<String, String> {
            val step = ClientTutorial.currentStep
            if (step == Step.COMPLETED) return Pair("★ " + text("gui.gtcalcboard.tutorial.completed_tag") + " " + text("gui.gtcalcboard.tutorial.completed_title"), text("gui.gtcalcboard.tutorial.completed_desc"))
            val track = if (ClientTutorial.isFastTrackActive) Triple(ClientTutorial.Tracks.fastTrackSteps, ClientTutorial.fastTrackStepIndex, text("gui.gtcalcboard.tutorial.fast_track.tag") + " ") else if (ClientTutorial.isChapterActive) Triple(ClientTutorial.Tracks.getChapterSteps(ClientTutorial.activeChapterId), ClientTutorial.activeChapterStepIndex, (ClientTutorial.activeChapter?.title?.string ?: "Academy") + " - ") else null
            val (progress, title, desc, result) = if (track != null) {
                val (defs, index, label) = track
                val stepNum = min(index + 1, defs.size)
                val def = defs[stepNum - 1]
                listOf(label + stepNum + "/" + defs.size, def.title.string, def.description.string, def.resultDescription.string)
            }
            else { listOf("Step " + step.stepNumber + "/" + (Step.entries.size - 1), text(step.titleKey), text(step.descKey), text(step.resultKey)) }
            if (ClientTutorial.stepActionCompleted == Toggle.OFF) return Pair("▶ [$progress] $title", desc)
            return Pair(text("gui.gtcalcboard.tutorial.action_completed_tag") + " [" + progress + "] " + title, ClientTutorial.stepResultDescKey?.let { text(it) } ?: result)
        }
    }

    /** Shown the first time the board is opened: start the fast track or skip. */
    class Welcome : Fitted(null, 380, 180) {
        fun show() { visible = Toggle.ON }
        fun hide() { visible = Toggle.OFF }

        override fun draw(k: Kit, x: Int, y: Int) {
            k.g.fill(0, 0, k.g.guiWidth(), k.g.guiHeight(), 0xAA000000.toInt())
            k.box(x, y, w, h, Theme.PANEL, Theme.POWER)
            val title = k.font.split(Component.literal("▶ " + text("gui.gtcalcboard.welcome.title")), w - 24)
            title.forEachIndexed { i, line -> k.g.drawString(k.font, line, x + 12, y + 12 + i * 11, Theme.POWER, false) }
            wrapped(k, Component.literal(text("gui.gtcalcboard.welcome.desc")), x + 12, y + 14 + title.size * 11, w - 24, 11, 5, Theme.MUTED)
            val btnW = (w - 32) / 2
            val btnY = y + h - 32
            k.button(text("gui.gtcalcboard.welcome.skip"), x + 12, btnY, btnW, 22, this::hide)
            k.button(text("gui.gtcalcboard.welcome.start"), x + w - btnW - 12, btnY, btnW, 22, Kit.Style.PRIMARY) {
                hide()
                ClientTutorial.startFastTrack(screen)
            }
        }
    }

    /** Asks before leaving the tutorial page, to switch to another page or make a new one. */
    class ExitConfirm(parent: ClientGuiScreen) : Fitted(parent, 340, 115) {
        /** The open page to go to, or -1 to make a new page. */
        var targetPageIndex = -1

        fun openForSwitch(targetPageIndex: Int) {
            this.targetPageIndex = targetPageIndex
            visible = Toggle.ON
        }

        fun openForCreateNewPage() { openForSwitch(-1) }
        override fun closesOnOutsideClick() = true

        override fun draw(k: Kit, x: Int, y: Int) {
            k.frame(x, y, w, h, text("gui.gtcalcboard.tutorial.exit_dialog.title"))
            wrapped(k, Component.literal(text("gui.gtcalcboard.tutorial.exit_dialog.desc").replace("\\n", "\n")), x + 12, y + 28, w - 24, 11, 4, Theme.MUTED)
            val btnW = (w - 32) / 2
            val btnY = y + h - 30
            k.button(text("gui.gtcalcboard.tutorial.exit_dialog.cancel"), x + 12, btnY, btnW, 20, this::close)
            k.button(text("gui.gtcalcboard.tutorial.exit_dialog.confirm"), x + w - btnW - 12, btnY, btnW, 20, Kit.Style.DANGER, this::exitAndSwitch)
        }

        fun exitAndSwitch() {
            ClientTutorial.stopTutorial()
            val pages = CoreStorage.getInstance().pageManager
            if (targetPageIndex < 0) {
                pages.addPage("Page " + (pages.pages.size + 1))
                screen.rebuildWidgets()
            }
            else if (targetPageIndex < pages.openPages.size) { screen.openPage(pages.openPages[targetPageIndex].id) }
            close()
            playSound(SoundEvents.UI_TOAST_OUT, 1.0F)
        }

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) close()
            else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) exitAndSwitch()
            return true
        }
    }

    /** Picks the fast track or one of the academy chapters. */
    class Launcher : Fitted(null, 500, 320) {
        fun open() { visible = Toggle.ON }

        override fun draw(k: Kit, x: Int, y: Int) {
            k.frame(x, y, w, h, text("gui.gtcalcboard.tutorial.launcher.title"))
            k.closeBox(x + w - 18, y + 3, this::close)
            // Fast track card: a click anywhere on it starts
            val cx = x + 12
            val cw = w - 24
            val cy = y + 30
            val fastHover = k.hit(cx, cy, cw, 58) {
                close()
                ClientTutorial.startFastTrack(screen)
            }
            k.box(cx, cy, cw, 58, if (fastHover) Theme.ROW_HOVER else Theme.CARD, if (fastHover) Theme.TEXT else Theme.POWER)
            k.text("⚡ " + text("gui.gtcalcboard.tutorial.fast_track.title"), cx + 8, cy + 8, Theme.POWER)
            wrapped(k, Component.literal(text("gui.gtcalcboard.tutorial.fast_track.desc")), cx + 8, cy + 24, cw - 110, 11, 2, Theme.MUTED)
            k.button("▶ " + text("gui.gtcalcboard.tutorial.launcher.start"), cx + cw - 94, cy + 19, 86, 20, Kit.Style.PRIMARY, null)
            // Chapter cards, two to a row; a click anywhere on one starts it
            val gridY = y + 104
            val cardW = (cw - 8) / 2
            k.g.drawCenteredString(k.font, "── " + text("gui.gtcalcboard.tutorial.launcher.academy_header") + " ──", cx + cw / 2, gridY, Theme.FAINT)
            ClientTutorial.Tracks.chapters.take(4).forEachIndexed { i, ch ->
                val px = cx + (i % 2) * (cardW + 8)
                val py = gridY + 14 + (i / 2) * 74
                val hover = k.hit(px, py, cardW, 68) {
                    close()
                    ClientTutorial.startChapter(screen, ch.id)
                }
                k.box(px, py, cardW, 68, Theme.CARD, if (hover) Theme.HOVER_LINE else Theme.CARD_LINE)
                k.g.drawString(k.font, ch.title, px + 6, py + 6, Theme.TEXT, false)
                wrapped(k, ch.description, px + 6, py + 19, cardW - 12, 10, 2, Theme.MUTED)
                k.button(text("gui.gtcalcboard.tutorial.launcher.practice"), px + cardW - 74, py + 46, 68, 16, null)
            }
            // Footer: hint toggle and hotkey list button
            val fy = y + h - 28
            k.checkbox(text("gui.gtcalcboard.tutorial.launcher.enable_nudges"), cx - 4, fy, 164, 16, ClientTutorial.Nudges.nudgesEnabled) { ClientTutorial.Nudges.nudgesEnabled = ClientTutorial.Nudges.nudgesEnabled.other() }
            k.button(text("gui.gtcalcboard.tutorial.launcher.view_hotkeys"), cx + cw - 124, fy, 124, 16, screen.hotkeyHudWidget::toggle)
        }
    }

    /** The in-game guide: topics on the left, scrollable text on the right. */
    class Guide(parent: ClientGuiScreen) : Fitted(parent, 500, 280) {
        companion object { const val SIDEBAR_WIDTH = 145 }
        var activeCategoryIndex = 0
        val scroll = ClientDialog.Scroll()

        /** Lang keys are gui.gtcalcboard.guide.cat_NAME, NAME_title and NAME_desc. */
        enum class GuideCategory {
            BASICS, SEARCH, WIRING, MASTER, MODULE, PAGES, SHORTCUTS;
            fun lang(prefix: String, suffix: String) = text("gui.gtcalcboard.guide.$prefix${name.lowercase()}$suffix")
        }

        fun open() {
            visible = Toggle.ON
            scroll.toTop()
        }

        fun openCategory(category: GuideCategory) {
            activeCategoryIndex = category.ordinal
            open()
        }

        fun select(index: Int) {
            activeCategoryIndex = index
            scroll.toTop()
        }

        override fun closesOnOutsideClick() = true

        override fun draw(k: Kit, x: Int, y: Int) {
            k.frame(x, y, w, h, "? " + text("gui.gtcalcboard.guide.modal_title"))
            k.closeBox(x + w - 18, y + 3, this::close)
            val tutText = "▶ " + text("gui.gtcalcboard.tutorial_btn")
            val tutW = k.font.width(tutText) + 10
            k.button(tutText, x + w - 24 - tutW, y + 2, tutW, 16, Kit.Style.PRIMARY) {
                close()
                ClientTutorial.startTutorial(screen)
            }
            for (category in GuideCategory.entries) {
                val i = category.ordinal
                val tabY = y + 28 + i * 30
                k.row(x + 6, tabY, SIDEBAR_WIDTH, 27, if (i == activeCategoryIndex) Toggle.ON else Toggle.OFF) { select(i) }
                // A tab name may have a second line after "|"
                val parts = category.lang("cat_", "").split("|", limit = 2)
                k.text(parts[0], x + 14, tabY + (if (parts.size > 1) 4 else 9), if (i == activeCategoryIndex) Theme.SELECTED else Theme.TEXT)
                if (parts.size > 1) k.text(parts[1], x + 14, tabY + 15, Theme.MUTED)
            }
            k.g.fill(x + SIDEBAR_WIDTH + 10, y + 28, x + SIDEBAR_WIDTH + 11, y + h - 6, Theme.LINE)
            val contentX = x + SIDEBAR_WIDTH + 18
            val contentY = y + 32
            val contentW = w - SIDEBAR_WIDTH - 28
            val contentH = h - 40
            k.box(contentX - 4, contentY - 4, contentW + 8, contentH + 8, Theme.SLOT, Theme.SLOT_LINE)
            val active = GuideCategory.entries[activeCategoryIndex]
            k.area(scroll, contentX - 2, contentY - 2, contentW + 4, contentH + 4, 20) { top ->
                var renderY = top + 2
                k.text(active.lang("", "_title"), contentX, renderY, Theme.SELECTED)
                k.g.fill(contentX, renderY + 12, contentX + contentW - 10, renderY + 13, Theme.LINE)
                renderY += 20
                // "###" starts a heading, ">" a green tip box, a blank line adds a gap
                for (rawLine in active.lang("", "_desc").split("\n").dropLastWhile { it.isEmpty() }) {
                    val line = rawLine.trim()
                    if (line.isEmpty()) { renderY += 6 }
                    else if (line.startsWith("###")) {
                        k.text(line.substring(3).trim(), contentX, renderY + 4, Theme.INPUT)
                        renderY += 16
                    } else if (line.startsWith(">")) {
                        val tipLines = k.font.split(Component.literal(line.substring(1).trim()), contentW - 20)
                        val boxH = tipLines.size * 10 + 8
                        k.box(contentX, renderY, contentW - 8, boxH, Theme.CARD, Theme.CARD_LINE)
                        k.g.fill(contentX, renderY, contentX + 3, renderY + boxH, Theme.POWER)
                        tipLines.forEachIndexed { i, tip -> k.g.drawString(k.font, tip, contentX + 8, renderY + 4 + i * 10, Theme.POWER, false) }
                        renderY += boxH + 6
                    } else {
                        for (wrapped in k.font.split(Component.literal(line), contentW - 10)) {
                            k.g.drawString(k.font, wrapped, contentX, renderY, Theme.TEXT, false)
                            renderY += 11
                        }
                    }
                }
                renderY + 4
            }
        }

        override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
            val count = GuideCategory.entries.size
            when (keyCode) {
                GLFW.GLFW_KEY_ESCAPE -> close()
                GLFW.GLFW_KEY_UP -> scroll.by(-20)
                GLFW.GLFW_KEY_DOWN -> scroll.by(20)
                GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_RIGHT -> select((activeCategoryIndex + (if (keyCode == GLFW.GLFW_KEY_LEFT) count - 1 else 1)) % count)
            }
            return true
        }
    }
}
