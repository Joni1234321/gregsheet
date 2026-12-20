package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientGui.Safety.playSound
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.client.ClientTutorial.Step
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.text
import kotlin.math.max
import kotlin.math.min
import net.minecraft.client.gui.*
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import org.lwjgl.glfw.GLFW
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
