package com.gregsheet.viewer
import com.gregsheet.client.*
import com.gregsheet.compat.trim
import com.gregsheet.core.*
import com.gregtechceu.gtceu.api.*
import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper
import com.gregtechceu.gtceu.api.data.chemical.material.Material
import com.gregtechceu.gtceu.api.data.chemical.material.info.MaterialFlags
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey
import com.gregtechceu.gtceu.api.data.tag.TagPrefix
import com.gregtechceu.gtceu.integration.emi.oreprocessing.*
import com.gregtechceu.gtceu.integration.xei.widgets.GTOreByProduct
import dev.emi.emi.EmiRenderHelper
import dev.emi.emi.api.EmiRegistry
import dev.emi.emi.api.recipe.*
import dev.emi.emi.api.stack.*
import dev.emi.emi.api.widget.*
import java.awt.Color
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.world.item.ItemStack

/**
 * GregTech's Ore Processing Diagram in EMI, drawn our way: a line for each way through the machines, each machine always in the same place, and at the end of a
 * line what it makes of one raw ore. What is made where, and how likely, is still GregTech's. Only loaded with EMI and GregTech.
 */
class ViewerEmiOres(val material: Material) : EmiRecipe {
    companion object {
        /** From one column of slots to the next, with a machine between them; and from one line down to the next. */
        const val COLUMN = 43
        const val LINE = 40
        /** Where the crushed ore goes down to the other lines. */
        const val RAIL = 63
        /** Where the totals are, and how wide. */
        const val TOTALS = 194
        const val TOTAL_W = 66
        const val INK = 0xFF141414.toInt()

        fun register(registry: EmiRegistry) {
            registry.removeRecipes { it is GTEmiOreProcessing }
            for (material in GTCEuAPI.materialManager.registeredMaterials) {
                if (material.hasProperty(PropertyKey.ORE) && !material.hasFlag(MaterialFlags.NO_ORE_PROCESSING_TAB)) { registry.addRecipe(ViewerEmiOres(material)) }
            }
        }
    }

    /**
     * GregTech's lists for its own page. [items] by number: 0 smelted, 1 crushed ore, 3 impure pile, 5 its dust, 7 purified ore, 9 refined ore, 11 its dust,
     * 13 pure pile, 15 its dust, each with the byproduct after it; 23 and 24 from the Chemical Bath, 25 to 27 from the Separator, 28 to 33 from the Sifter.
     */
    class Products(val material: Material) : GTOreByProduct(material) {
        val ores = EmiIngredient.of(itemInputs[0].stacks.map { EmiStack.of(it) })
        val raw = EmiStack.of(ChemicalHelper.get(TagPrefix.rawOre, material))
        val furnace = machine(1)
        val macerator = machine(2)
        val centrifuge = machine(4)
        val washer = machine(5)
        val thermalCentrifuge = machine(6)
        val cauldron = machine(10)
        val bath = machine(13)
        val separator = machine(14)
        val sifter = machine(15)
        /** Water for the Ore Washer, or distilled water; then what the Chemical Bath takes. */
        val fluids = fluidInputs.map { of -> of.stacks.map { EmiStack.of(it.fluid, it.amount.toLong()) } }
        val items = itemOutputs.mapIndexed { i, stack ->
            val chance = getChance(i + itemInputs.size)
            if (stack.isEmpty || chance == null) EmiStack.of(stack) else EmiStack.of(stack).setChance(chance.chance.toFloat() / chance.maxChance)
        }

        fun machine(i: Int) = EmiStack.of(itemInputs[i].stacks.firstOrNull() ?: ItemStack.EMPTY)

        /** What one raw ore gives on a line that makes these: its own dust first, then the byproduct there is most of. A nugget is a ninth of a dust. */
        fun total(vararg made: Int): List<Pair<EmiStack, Double>> {
            val sums = HashMap<Material, Double>()
            for (i in made) {
                val part = ChemicalHelper.getMaterialStack(items[i].itemStack)
                if (part.isEmpty) continue
                // The first byproduct comes once, with the crushed ore; the rest with each piece of that.
                sums.merge(part.material(), items[i].amount * items[i].chance * part.amount().toDouble() / GTValues.M * if (i == 2) 1 else items[1].amount, Double::plus)
            }
            return sums.entries.sortedByDescending { if (it.key == material) Double.MAX_VALUE else it.value }
                .map { EmiStack.of(ChemicalHelper.get(TagPrefix.dust, it.key)) to it.value }
        }
    }

    val products by lazy { Products(material) }

    override fun getCategory(): EmiRecipeCategory = GTOreProcessingEmiCategory.CATEGORY
    override fun getId() = material.resourceLocation
    override fun getInputs(): List<EmiIngredient> = listOf(products.ores) + listOf(1, 3, 7, 9, 13).map { products.items[it] } + products.fluids.flatten()
    override fun getOutputs(): List<EmiStack> = products.items.filter { !it.isEmpty }.distinctBy { it.key }
    override fun supportsRecipeTree() = false
    override fun getDisplayWidth() = TOTALS + TOTAL_W
    override fun getDisplayHeight() = 178

    override fun addWidgets(widgets: WidgetHolder) {
        val p = products
        fun line(x: Int, y: Int, w: Int, h: Int) { widgets.addDrawable(x, y, w, h) { graphics, _, _, _ -> graphics.fill(0, 0, w, h, INK) } }
        fun item(x: Int, y: Int, stack: EmiStack) { if (!stack.isEmpty) { widgets.add(Item(stack, x, y)).recipeContext(this) } }
        /** Stands right of this column's slot, with the line to it from [from]. */
        fun machine(column: Int, y: Int, machine: EmiStack, from: Int, fluids: List<EmiStack>) {
            val x = column * COLUMN + 21
            // Before the machine it stands on, as EMI shows the tooltip of the first it finds under the mouse.
            if (fluids.isNotEmpty()) { widgets.add(Fluid(fluids, x + 11, y + 11)).recipeContext(this) }
            line(from, y + 8, x + 1 - from, 1)
            widgets.add(Machine(machine, x, y))
        }
        /** A machine, the arrow to what it makes in the next column, and the byproduct right under that. */
        fun step(column: Int, y: Int, machine: EmiStack, makes: Int, from: Int = column * COLUMN + 18, fluids: List<EmiStack> = listOf()) {
            val next = (column + 1) * COLUMN
            machine(column, y, machine, from, fluids)
            line(next - 5, y + 8, 5, 1)
            line(next - 3, y + 6, 1, 5)
            line(next - 2, y + 7, 1, 3)
            item(next, y, p.items[makes])
            if (makes > 0) { item(next, y + 18, p.items[makes + 1]) }
        }
        fun total(y: Int, vararg made: Int) {
            val rows = p.total(*made)
            widgets.addDrawable(TOTALS, y, TOTAL_W, 36) { graphics, _, _, _ -> drawTotal(graphics, rows) }
            widgets.addTooltipText(listOf(label("emi.ores.total")) + rows.map { (dust, n) -> label("emi.ores.amount", trim(n), dust.name) }, TOTALS, y, TOTAL_W, 36)
        }

        item(0, 0, p.raw)
        step(0, 0, p.macerator, 1)
        line(RAIL, 9, 1, LINE * 3)
        // Washed
        step(1, 0, p.washer, 7, fluids = p.fluids[0])
        step(2, 0, p.macerator, 13)
        step(3, 0, p.centrifuge, 15)
        total(0, 2, 8, 14, 15, 16)
        if (p.hasDirectSmelt()) {
            line(9, 18, 1, LINE - 9)
            step(0, LINE, p.furnace, 0, 9)
        }
        // Bathed
        if (p.hasChemBath()) {
            step(1, LINE, p.bath, 23, RAIL, p.fluids[1])
            step(2, LINE, p.macerator, 13)
            if (!p.hasSeparator()) {
                step(3, LINE, p.centrifuge, 15)
                total(LINE, 2, 24, 14, 15, 16)
            }
        }
        // Either pure pile into the Separator, which makes the washed line's dust and more
        if (p.hasSeparator()) {
            line(149, 9, 1, LINE)
            machine(3, LINE, p.separator, if (p.hasChemBath()) 147 else 149, listOf())
            line(167, LINE + 8, 3, 1)
            line(169, 9, 1, LINE)
            item(4 * COLUMN, LINE, p.items[26])
            item(4 * COLUMN, LINE + 18, p.items[27])
            total(LINE, 2, if (p.hasChemBath()) 24 else 8, 14, 25, 26, 27)
        }
        // Washed, or past the washer, into the Thermal Centrifuge
        line(RAIL, LINE * 2 - 2, 44, 1)
        line(106, LINE * 2 - 2, 1, 11)
        step(1, LINE * 2, p.washer, 7, RAIL, p.fluids[0])
        step(2, LINE * 2, p.thermalCentrifuge, 9)
        step(3, LINE * 2, p.macerator, 11)
        total(LINE * 2, 2, 8, 10, 11, 12)
        // Not washed at all
        step(1, LINE * 3, p.macerator, 3, RAIL)
        step(3, LINE * 3, p.centrifuge, 5, 2 * COLUMN + 18)
        total(LINE * 3, 2, 4, 5, 6)
        if (p.hasSifter()) {
            item(COLUMN, LINE * 4, p.items[7])
            machine(1, LINE * 4, p.sifter, COLUMN + 18, listOf())
            for (i in 0..5) item(82 + 18 * i, LINE * 4, p.items[28 + i])
        }
        widgets.add(Machine(p.cauldron, 0, LINE * 4)).appendTooltip(label("emi.ores.cauldron"))
        widgets.addDrawable(TOTALS, LINE * 4 + 1, TOTAL_W, 16) { graphics, _, _, _ ->
            val from = ClientFormulas.letters(tr("emi.ores.from"), 0xD5D5D5)
            val w = ClientFormulas.width(graphics, from, ClientFormulas.PLAIN_SIZE)
            val left = (TOTAL_W - 13 - w) / 2
            ClientFormulas.write(graphics, from, left, 10.5f, ClientFormulas.PLAIN_SIZE)
            graphics.at(left + w + 2, 2.5f, 11 / 16f) { p.raw.render(graphics, 0, 0, 0f, EmiIngredient.RENDER_ICON) }
        }
    }

    /** Rows of a small picture, how many, and the chemical formula; lower rows when there are more than four. */
    fun drawTotal(graphics: GuiGraphics, rows: List<Pair<EmiStack, Double>>) {
        val font = Minecraft.getInstance().font
        graphics.fill(0, 0, TOTAL_W, 36, 0xFF505050.toInt())
        val size = minOf(1f, 4f / rows.size)
        rows.forEachIndexed { i, (dust, n) ->
            graphics.at(2f, 18 + (i - rows.size / 2f) * 9 * size, size) {
                graphics.at(0f, 0f, 9 / 16f) { dust.render(graphics, 0, 0, 0f, EmiIngredient.RENDER_ICON) }
                val scale = ClientGui.crisp(graphics, 0.7f)
                graphics.at(11f, 2f, scale) { graphics.drawString(font, trim(n), 0, 0, if (i == 0) 0xFFFFFF else 0xFFE08A) }
                if (CoreStorage.emiFormulas == ON) {
                    drawFormula(graphics, ClientFormulas.of(Stack.item(dust.id, null, 1.0)).text, (TOTAL_W - 4) / size, 12 + font.width(trim(n)) * scale)
                }
            }
        }
    }

    /** At the right end of a total's row: smaller the longer it is, and the longest, like red garnet's, in two lines. */
    fun drawFormula(graphics: GuiGraphics, text: String, right: Float, left: Float) {
        fun wide(line: String, size: Float) = ClientFormulas.width(graphics, ClientFormulas.letters(line, 0xD5D5D5), size)
        fun draw(line: String, base: Float, size: Float) = ClientFormulas.write(graphics, ClientFormulas.letters(line, 0xD5D5D5), right - wide(line, size), base, size)
        listOf(ClientFormulas.PLAIN_SIZE, 0.62f, 0.54f).firstOrNull { wide(text, it) <= right - left }?.let { return draw(text, 7f, it) }
        val parts = ClientFormulas.Formula.PART.findAll(text).map { it.value }.toList()
        // Never right after an opening bracket or before a closing one.
        val lines = (1 until parts.size).filter { parts[it - 1] !in "([" && parts[it][0] !in ")]" }
            .map { listOf(parts.take(it).joinToString(""), parts.drop(it).joinToString("")) }.minBy { it.maxOf { line -> wide(line, 1f) } }
        val size = listOf(0.48f, 0.43f, 0.38f).firstOrNull { size -> lines.all { wide(it, size) <= right - left } } ?: return
        draw(lines[0], 4f, size)
        draw(lines[1], 8.4f, size)
    }

    /** A slot in EMI's plain grey also with a chance, which stands small in its top right corner. */
    class Item(stack: EmiStack, x: Int, y: Int) : SlotWidget(stack, x, y) {
        init { backgroundTexture(EmiRenderHelper.WIDGETS, 0, 0) }

        override fun drawOverlay(graphics: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
            super.drawOverlay(graphics, mouseX, mouseY, delta)
            if (stack.chance == 1f) return
            val font = Minecraft.getInstance().font
            val chance = "${Math.round(stack.chance * 100)}%"
            graphics.at(x + 17.5f - font.width(chance) / 2f, y + 1.5f, 0.5f, 300f) {
                graphics.drawString(font, chance, 0, 0, Color.HSBtoRGB((29 + 138 * stack.chance) / 360, 1f, 1f))
            }
        }
    }

    /** Only its picture, without a slot around it or our tier label on it, as any tier will do. */
    class Machine(stack: EmiStack, x: Int, y: Int) : SlotWidget(stack, x, y) {
        init { drawBack(false) }

        override fun drawOverlay(graphics: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
            // Not `bounds`: in here that is SlotWidget's own field, which EMI never fills.
            if (shouldDrawSlotHighlight(mouseX, mouseY)) { drawSlotHighlight(graphics, getBounds()) }
        }
    }

    /** What a machine is fed with, as a small square in front of its corner. */
    class Fluid(fluids: List<EmiStack>, x: Int, y: Int) : SlotWidget(fluids[0], x, y) {
        init {
            customBackground(EmiRenderHelper.WIDGETS, 0, 0, 7, 7)
            for (other in fluids.drop(1)) appendTooltip(label("emi.ores.or", other.amount, other.name))
        }

        override fun render(graphics: GuiGraphics, mouseX: Int, mouseY: Int, delta: Float) {
            graphics.layer(300f) { graphics.fill(x, y, x + 7, y + 7, 0xFF101010.toInt()) }
            graphics.at(x + 1, y + 1, 5 / 16f, 301f) { stack.render(graphics, 0, 0, delta, EmiIngredient.RENDER_ICON) }
        }
    }
}
