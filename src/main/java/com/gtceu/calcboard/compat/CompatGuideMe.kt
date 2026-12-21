package com.gtceu.calcboard.compat
import com.gtceu.calcboard.client.*
import com.gtceu.calcboard.core.*
import guideme.*
import guideme.compiler.PageCompiler
import guideme.internal.MutableGuide
import guideme.internal.screen.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.client.event.ScreenEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
/**
 * Notes in the reader of AE2's manual (the GuideME mod). Our pages are the Markdown files in assets/gtcalcboard/calcboard_notes; the player's own are
 * the files in [ClientNotes.folder], which GuideME watches, so a change shows at once.
 */
object CompatGuideMe {
    val ID = id("gtcalcboard:notes")
    const val FOLDER = "calcboard_notes"
    /** The namespace of the player's own pages, so that none can take the place of ours. */
    const val MINE = "mynotes"

    /** Before the game reads its resources for the first time, so from the mod's constructor. */
    fun register() {
        Guide.builder(ID).folder(FOLDER).disableOpenHotkey().developmentSources(ClientNotes.folder, MINE).watchDevelopmentSources(true).build()
    }

    /** Opens a page, or the one read last. Closing the reader leads back to the screen that is open now. */
    fun open(page: ResourceLocation?) {
        val player = Minecraft.getInstance().player!!
        if (page == null) { GuidesCommon.openGuide(player, ID) }
        else { GuidesCommon.openGuide(player, ID, PageAnchor.page(page)) }
    }

    /** Reads our pages again after a live push. */
    fun reload() {
        val guide = Guides.getById(ID) as? MutableGuide ?: return
        guide.setPages(Minecraft.getInstance().resourceManager.listResources(FOLDER) { it.path.endsWith(".md") }.entries.associate { (at, file) ->
            val page = ResourceLocation(at.namespace, at.path.removePrefix("$FOLDER/"))
            page to file.open().use { PageCompiler.parse(file.sourcePackId(), "en_us", page, it) }
        })
    }

    /** New Note, and Edit on one of the player's own pages, left of the reader's own buttons. */
    object Buttons {
        @SubscribeEvent @JvmStatic
        fun onInit(event: ScreenEvent.Init.Post) {
            val reader = event.screen as? GuideScreen ?: return
            if ((reader.guide as? Guide)?.id == ID) { event.addListener(Bar(reader)) }
        }
    }

    class Bar(val reader: GuideScreen) : AbstractWidget(0, 0, 0, 16, Component.empty()) {
        val kit = ClientDialog.Kit()

        override fun renderWidget(graphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
            val first = reader.children().filterIsInstance<GuideIconButton>().minBy { it.x }
            val k = kit.begin(graphics, mouseX, mouseY)
            val page = reader.currentPageId
            var right = first.x - 6
            for ((label, action) in listOfNotNull("notes.new" to Runnable { edit(null) },
                if (page.namespace == MINE) "notes.edit" to Runnable { edit(page.path) } else null)) {
                val w = font.width(tr(label)) + 12
                k.button(tr(label), right - w, first.y, w, 16, action)
                right -= w + 4
            }
        }

        /** The editor is a pop-up of the board. */
        fun edit(name: String?) {
            val board = reader.returnToOnClose as? ClientGuiScreen
            if (board == null) { ClientGuiScreen.openScreen(null) }
            else { Minecraft.getInstance().setScreen(board) }
            (Minecraft.getInstance().screen as ClientGuiScreen).dialogManager.openNote(name)
        }

        override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int) = kit.click(mouseX, mouseY, button)
        override fun updateWidgetNarration(output: NarrationElementOutput) {}
    }
}
