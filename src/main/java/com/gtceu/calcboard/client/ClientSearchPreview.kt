package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.viewer.*
import dev.emi.emi.api.recipe.EmiRecipe
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.network.chat.Component
import net.minecraft.world.item.*
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.registries.ForgeRegistries
/**
 * Recipe preview card shown when hovering a search result: EMI's own recipe layout when EMI is present,
 * otherwise a simple card. EMI classes are only touched inside [EmiPreviewRendererImpl], so the game
 * does not crash without EMI.
 */
object ClientSearchPreview {
    /** One ingredient slot of the simple card, with the amount text drawn next to it. */
    data class Slot(val stack: CoreModelRecipe.Stack, val x: Int, val y: Int, val text: String, val textX: Int, val textW: Int, val color: Int) {
        fun hovered(mouseX: Int, mouseY: Int) = mouseX >= x && mouseX <= x + 16 && mouseY >= y && mouseY <= y + 16
    }

    fun isEmi(recipe: Any?) = CoreUtil.ModCompat.isEmiLoaded() && EmiPreviewRendererImpl.isEmiRecipe(recipe)
    /** The recipe as a board machine, for recipes that are not EMI ones. */
    fun nodeOf(recipe: Any?) = recipe as? CoreModelNode ?: (recipe as? ViewerJei.Wrapper<*>)?.let { ViewerJei.Converter.convert(it) }

    fun calculatePreviewBounds(sr: CoreModelRecipe.Searchable?, dialogX: Int, dialogY: Int, dialogW: Int, dialogH: Int, hoveredRowY: Int, screenW: Int, screenH: Int): IntArray? {
        val recipe = sr?.recipe ?: return null
        var contentW = 140
        var contentH = 80
        if (isEmi(recipe)) {
            EmiPreviewRendererImpl.getEmiRecipeDimensions(recipe)?.let {
                contentW = it[0]
                contentH = it[1]
            }
        }
        else {
            nodeOf(recipe)?.let {
                contentW = if (it.inputs.isEmpty() || it.outputs.isEmpty()) 140 else 190
                contentH = maxOf(1, it.inputs.size, it.outputs.size) * 18 + 4
            }
        }
        val cardW = maxOf(140, contentW + 16)
        val cardH = contentH + 34 + (if (sr.isSupported == Toggle.ON) 0 else 24)
        val rightSpace = screenW - (dialogX + dialogW + 6)
        val leftSpace = dialogX - 6
        val cardX = if (rightSpace >= cardW) dialogX + dialogW + 6 else if (leftSpace >= cardW) dialogX - cardW - 6 else if (rightSpace >= leftSpace) minOf(screenW - cardW - 4, dialogX + dialogW + 6) else maxOf(4, dialogX - cardW - 6)
        return intArrayOf(cardX, clamp(screenH - cardH - 4, 4, hoveredRowY - 10), cardW, cardH)
    }

    fun getHoveredIngredient(sr: CoreModelRecipe.Searchable?, dialogX: Int, dialogY: Int, dialogW: Int, dialogH: Int, hoveredRowY: Int, mouseX: Int, mouseY: Int, screenW: Int, screenH: Int): Any? {
        val recipe = sr?.recipe ?: return null
        val bounds = calculatePreviewBounds(sr, dialogX, dialogY, dialogW, dialogH, hoveredRowY, screenW, screenH)!!
        if (isEmi(recipe)) { return EmiPreviewRendererImpl.hoveredIngredient(recipe, bounds[0] + 8, bounds[1] + 22, mouseX, mouseY) }
        return nodeOf(recipe)?.let { rn -> slots(rn, bounds).firstOrNull { it.hovered(mouseX, mouseY) }?.stack }
    }

    fun renderPreview(graphics: GuiGraphics, sr: CoreModelRecipe.Searchable?, dialogX: Int, dialogY: Int, dialogW: Int, dialogH: Int, hoveredRowY: Int, mouseX: Int, mouseY: Int, partialTick: Float, screenW: Int, screenH: Int) {
        val recipe = sr?.recipe ?: return
        val font = Minecraft.getInstance().font
        val bounds = calculatePreviewBounds(sr, dialogX, dialogY, dialogW, dialogH, hoveredRowY, screenW, screenH)!!
        if (isEmi(recipe)) { EmiPreviewRendererImpl.renderCard(graphics, font, recipe, bounds, title(sr, sr.displayName), sr.isSupported.other(), mouseX, mouseY, partialTick, screenW, screenH) }
        else { nodeOf(recipe)?.let { renderRecipeNodePreview(graphics, font, sr, it, bounds, mouseX, mouseY, screenW, screenH) } }
    }

    fun calculateEmiPreviewBounds(emiRecipeObj: Any?, anchorX: Int, anchorY: Int, screenW: Int, screenH: Int) = if (!CoreUtil.ModCompat.isEmiLoaded() || emiRecipeObj == null) null else EmiPreviewRendererImpl.calculateEmiPreviewBounds(emiRecipeObj, anchorX, anchorY, screenW, screenH)
    fun getEmiHoveredIngredient(emiRecipeObj: Any?, anchorX: Int, anchorY: Int, mouseX: Int, mouseY: Int, screenW: Int, screenH: Int) = calculateEmiPreviewBounds(emiRecipeObj, anchorX, anchorY, screenW, screenH)?.let { EmiPreviewRendererImpl.hoveredIngredient(emiRecipeObj, it[0] + 8, it[1] + 22, mouseX, mouseY) }
    fun renderEmiPreviewDirect(graphics: GuiGraphics, emiRecipeObj: Any?, anchorX: Int, anchorY: Int, mouseX: Int, mouseY: Int, partialTick: Float, screenW: Int, screenH: Int) { calculateEmiPreviewBounds(emiRecipeObj, anchorX, anchorY, screenW, screenH)?.let { EmiPreviewRendererImpl.renderCard(graphics, Minecraft.getInstance().font, emiRecipeObj, it, EmiPreviewRendererImpl.title(emiRecipeObj), Toggle.OFF, mouseX, mouseY, partialTick, screenW, screenH) } }
    fun title(sr: CoreModelRecipe.Searchable, name: String?) = title(sr.categoryName.ifEmpty { sr.categoryId.orEmpty() }, name)
    fun title(catName: String, name: String?) = (if (catName.isEmpty()) "" else "[$catName] ") + name

    /** Pushes the pose and draws the card with a title bar (recipe type first if it fits). Caller pops. */
    fun drawCard(graphics: GuiGraphics, font: Font, b: IntArray, title: String) {
        val (cardX, cardY, cardW, cardH) = b
        graphics.pose().pushPose()
        graphics.pose().translate(0f, 0f, 300f)
        graphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, Theme.PANEL)
        graphics.renderOutline(cardX, cardY, cardW, cardH, Theme.LINE)
        graphics.fill(cardX + 1, cardY + 1, cardX + cardW - 1, cardY + 18, Theme.BAR)
        val typeEnd = title.indexOf("] ")
        val type = if (typeEnd < 0 || font.width(title) > cardW - 12) "" else title.substring(0, typeEnd + 2)
        graphics.drawString(font, type, cardX + 6, cardY + 5, Theme.MUTED, false)
        graphics.drawString(font, font.plainSubstrByWidth(if (typeEnd < 0) title else title.substring(typeEnd + 2), cardW - 12), cardX + 6 + font.width(type), cardY + 5, Theme.TEXT, false)
    }

    fun drawUnsupportedWarning(graphics: GuiGraphics, font: Font, b: IntArray) {
        val cardX = b[0]
        val cardW = b[2]
        val bottom = b[1] + b[3]
        val warnY = bottom - 24
        graphics.fill(cardX + 2, warnY, cardX + cardW - 2, bottom - 2, Theme.CARD)
        graphics.renderOutline(cardX + 2, warnY, cardW - 4, 22, Theme.SELECTED)
        graphics.drawString(font, font.plainSubstrByWidth("⚠ " + text("gui.gtcalcboard.search.preview.unsupported_title"), cardW - 12), cardX + 6, warnY + 3, Theme.SELECTED, false)
        graphics.drawString(font, font.plainSubstrByWidth(text("gui.gtcalcboard.search.preview.unsupported_desc"), cardW - 12), cardX + 6, warnY + 12, Theme.MUTED, false)
    }

    fun twoColumns(rn: CoreModelNode) = !(rn.inputs.isEmpty() && rn.outputs.isNotEmpty()) && !(rn.outputs.isEmpty() && rn.inputs.isNotEmpty())
    fun amount(stack: CoreModelRecipe.Stack, withChance: Toggle) = fmt(if (stack.isFluid) "%.0f mB" else "%.0f", stack.amount) + if (withChance == Toggle.ON && stack.chance < 0.999) fmt(" (%.0f%%)", stack.chance * 100.0) else ""

    /** One column for only inputs or only outputs, else inputs left and outputs right of the arrow. */
    fun slots(rn: CoreModelNode, b: IntArray): List<Slot> {
        val cardX = b[0]
        val cardW = b[2]
        val contentY = b[1] + 22
        val ins = rn.inputs
        val outs = rn.outputs
        if (!twoColumns(rn)) {
            val outputs = ins.isEmpty()
            val side = text(if (outputs) "gui.gtcalcboard.output" else "gui.gtcalcboard.input")
            return (if (outputs) outs else ins).mapIndexed { i, s -> Slot(s, cardX + 10, contentY + i * 18, amount(s, if (outputs) Toggle.ON else Toggle.OFF) + "  " + side, cardX + 30, cardW - 36, if (outputs) Theme.OUTPUT else Theme.INPUT) }
        }
        val outX = cardX + cardW / 2 - 4 + 12
        val slots = ArrayList<Slot>()
        for (i in 0 until maxOf(ins.size, outs.size)) {
            val rowY = contentY + i * 18
            if (i < ins.size) slots.add(Slot(ins[i], cardX + 8, rowY, amount(ins[i], Toggle.OFF), cardX + 26, 60, Theme.TEXT))
            if (i < outs.size) slots.add(Slot(outs[i], outX, rowY, amount(outs[i], Toggle.ON), outX + 18, cardW - (outX + 18) - 4, Theme.TEXT))
        }
        return slots
    }

    fun renderRecipeNodePreview(graphics: GuiGraphics, font: Font, sr: CoreModelRecipe.Searchable, rn: CoreModelNode, b: IntArray, mouseX: Int, mouseY: Int, screenW: Int, screenH: Int) {
        val (cardX, cardY, cardW, cardH) = b
        drawCard(graphics, font, b, title(sr, rn.name))
        if (twoColumns(rn)) {
            for (i in 0 until maxOf(1, rn.inputs.size, rn.outputs.size)) { graphics.drawString(font, "➔", cardX + cardW / 2 - 4, cardY + 22 + i * 18 + 5, Theme.FAINT, false) }
        }
        var hoveredIngredient: CoreModelRecipe.Stack? = null
        for (slot in slots(rn, b)) {
            ClientRender.Ingredients.render(graphics, slot.stack, slot.x, slot.y)
            if (slot.hovered(mouseX, mouseY)) {
                graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, Theme.alpha(Theme.TEXT, 80))
                hoveredIngredient = slot.stack
            }
            graphics.drawString(font, font.plainSubstrByWidth(slot.text, slot.textW), slot.textX, slot.y + 5, slot.color, false)
        }
        /** Footer: "20.00 s · 30 EU/t" */
        val footerY = cardY + cardH - 16 - (if (sr.isSupported == Toggle.ON) 0 else 24)
        graphics.fill(cardX, footerY - 2, cardX + cardW, footerY - 1, Theme.LINE)
        val energy = ChatFormatting.stripFormatting(CoreMods.getAdapterForNode(rn).formatEnergyStats(rn, CoreStorage.getInstance().powerDisplayMode)).orEmpty()
        graphics.drawString(font, font.plainSubstrByWidth(fmt("%.2f s", rn.baseDurationTicks / TICKS_PER_SECOND) + (if (energy.isEmpty()) "" else " · $energy"), cardW - 8), cardX + 6, footerY + 2, Theme.MUTED, false)
        if (sr.isSupported == Toggle.OFF) drawUnsupportedWarning(graphics, font, b)
        graphics.pose().popPose()
        hoveredIngredient?.let { renderIngredientTooltip(graphics, font, it, mouseX, mouseY, screenW, screenH) }
    }

    fun renderIngredientTooltip(graphics: GuiGraphics, font: Font, stack: CoreModelRecipe.Stack, mouseX: Int, mouseY: Int, screenW: Int, screenH: Int) {
        val id = stack.id ?: return
        val mc = Minecraft.getInstance()
        val lines = ArrayList<Component>()
        val amountLabel = text("gui.gtcalcboard.amount")
        if (stack.isFluid) {
            val fluid = ForgeRegistries.FLUIDS.getValue(id)
            lines.add(if (fluid != null && fluid !== Fluids.EMPTY) FluidStack(fluid, 1000).displayName else Component.literal(stack.getDisplayName()))
            lines.add(muted(fmt("%s %.0f mB", amountLabel, stack.amount)))
        }
        else {
            val item = ForgeRegistries.ITEMS.getValue(id)
            if (item != null && item !== Items.AIR) { lines.addAll(ItemStack(item).getTooltipLines(mc.player, if (mc.options.advancedItemTooltips) TooltipFlag.ADVANCED else TooltipFlag.NORMAL)) }
            else { lines.add(Component.literal(stack.getDisplayName())) }
            if (stack.amount > 0) { lines.add(muted(fmt("%s %.0f", amountLabel, stack.amount))) }
        }
        if (stack.chance < 0.999) { lines.add(muted(Component.translatable("gui.gtcalcboard.chance", fmt("%.1f", stack.chance * 100.0)).string)) }
        if (mc.options.advancedItemTooltips && stack.isFluid) { lines.add(Component.literal(id.toString()).withStyle { it.withColor(Theme.FAINT) }) }
        lines.add(Component.translatable("gui.gtcalcboard.tooltip.recipes_uses").withStyle { it.withColor(Theme.FAINT) })
        ClientRenderTooltips.Board.renderComponentTooltip(graphics, font, lines, mouseX, mouseY, screenW, screenH)
    }

    fun muted(text: String): Component = Component.literal(text).withStyle { it.withColor(Theme.MUTED) }

    /** Only loaded when EMI is present. */
    object EmiPreviewRendererImpl {
        const val MAX_CACHE_SIZE = 40
        val WIDGET_CACHE = object : LinkedHashMap<Any, ViewerEmi.PreviewWidget>(MAX_CACHE_SIZE, 0.75f, true) { override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, ViewerEmi.PreviewWidget>?) = size > MAX_CACHE_SIZE }
        fun isEmiRecipe(recipe: Any?) = recipe is EmiRecipe
        fun getEmiRecipeDimensions(recipe: Any?): IntArray? = (recipe as? EmiRecipe)?.let { getOrCreateHolder(it).let { h -> intArrayOf(h.width, h.height) } }

        fun getOrCreateHolder(er: EmiRecipe): ViewerEmi.PreviewWidget = WIDGET_CACHE.computeIfAbsent(er) {
            try { ViewerEmi.PreviewWidget(er.displayWidth, er.displayHeight).also { er.addWidgets(it) } } catch (t: Throwable) { ViewerEmi.PreviewWidget(maxOf(120, er.displayWidth), maxOf(40, er.displayHeight)) }
        }

        fun hoveredIngredient(recipe: Any?, originX: Int, originY: Int, mouseX: Int, mouseY: Int): Any? = (recipe as? EmiRecipe)?.let { WIDGET_CACHE[it] }?.getHoveredIngredient(originX, originY, mouseX, mouseY)

        fun calculateEmiPreviewBounds(emiRecipeObj: Any?, anchorX: Int, anchorY: Int, screenW: Int, screenH: Int): IntArray? {
            val holder = getOrCreateHolder(emiRecipeObj as? EmiRecipe ?: return null)
            val cardW = holder.width + 16
            val cardH = holder.height + 28
            val cardX = maxOf(4, if (anchorX + 16 + cardW > screenW - 4) anchorX - cardW - 6 else anchorX + 16)
            return intArrayOf(cardX, clamp(screenH - cardH - 4, 4, anchorY - 10), cardW, cardH)
        }

        fun renderCard(graphics: GuiGraphics, font: Font, emiRecipeObj: Any?, b: IntArray, title: String, unsupported: Toggle, mouseX: Int, mouseY: Int, partialTick: Float, screenW: Int, screenH: Int) {
            val er = emiRecipeObj as? EmiRecipe ?: return
            drawCard(graphics, font, b, title)
            val holder = getOrCreateHolder(er)
            holder.render(graphics, b[0] + 8, b[1] + 22, mouseX, mouseY, partialTick)
            if (unsupported == Toggle.ON) drawUnsupportedWarning(graphics, font, b)
            graphics.pose().popPose()
            holder.renderTooltips(graphics, font, b[0] + 8, b[1] + 22, mouseX, mouseY, screenW, screenH)
        }

        /** Title for a favourite: category and the first output's name, else the recipe id's last part. */
        fun title(emiRecipeObj: Any?): String {
            val recipe = emiRecipeObj as EmiRecipe
            val stacks = recipe.outputs.firstOrNull()?.emiStacks
            val name = if (!blank(stacks)) stacks!![0].name.string else recipe.id?.path?.substringAfterLast('/') ?: "Recipe"
            return ClientSearchPreview.title(recipe.category?.name?.string ?: "", name)
        }
    }
}
