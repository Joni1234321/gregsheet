package com.gregsheet.client
import com.google.gson.*
import com.gregsheet.client.ClientGui.BoardFont.Formula as Letters
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.ClientTierLabels.bright
import com.gregsheet.client.ClientTierLabels.light
import com.gregsheet.client.ClientTierLabels.mix
import com.gregsheet.client.ClientWeb.obj
import com.gregsheet.compat.*
import com.gregsheet.core.*
import com.gregsheet.core.FormulaLook.*
import com.mojang.blaze3d.pipeline.TextureTarget
import com.mojang.blaze3d.platform.*
import com.mojang.blaze3d.systems.RenderSystem
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.math.*
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraft.world.level.block.Block
import net.minecraftforge.client.event.ContainerScreenEvent
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.eventbus.api.SubscribeEvent
import org.joml.Vector3f
/**
 * The chemical formula on a tile, in the design picked in Settings (Formulas). The web board draws the same designs in draw.js, from what [json] tells it.
 * The letters have their colour in their style: the Dark Mode Everywhere mod makes dark text light, but not that.
 */
object ClientFormulas {
    /** Text sizes, as a part of the font's: in a box, and without one. */
    const val BOXED = 0.62f
    const val PLAIN_SIZE = 0.695f
    val known = HashMap<Pair<StackType, ResourceLocation?>, Formula>()
    val texts = HashMap<Pair<String, Int>, Component>()

    fun of(stack: Stack) = known.getOrPut(stack.type to stack.id) {
        val text = CompatPipes.formula(stack)
        Formula(text, if (text.isEmpty()) 0 else ClientRender.Ingredients.color(stack) ?: CompatPipes.materialColor(stack) ?: Theme.FORMULA)
    }
    fun letters(text: String, color: Int) = texts.getOrPut(text to color) { Component.literal(text).withStyle { it.withFont(Letters.NAME).withColor(color) } }

    /** A formula as GregTech writes it, "C₆H₄(CH₃)₂", and the colour of what it stands for. */
    class Formula(val text: String, val color: Int) {
        /** What stays together where a line breaks: C₆, H₄ and (CH₃)₂. */
        val groups = ArrayList<String>()
        /** How many of each element it holds: 8 C and 10 H. */
        val atoms: List<Pair<String, Long>>
        /** Its colour as a letter, light enough for a dark tile, and what can be read on a square of the colour itself. */
        val ownColor = bright(mix(Color(color), 0.7f, Color.WHITE)).rgb
        val inkColor = if (light(Color(color)) >= 140) 0x1C1206 else 0xFFFFFF

        init {
            val parts = PART.findAll(text).toList()
            var depth = 0
            for (part in parts.map { it.value }) {
                if (depth == 0) { groups.add(part) }
                else { groups[groups.lastIndex] += part }
                if (part[0] in "([") { depth++ }
                else if (part[0] in ")]" && depth > 0) { depth-- }
            }
            // A bracket's number stands after it, so this goes from the end; the last of [times] is what the open brackets multiply by.
            val times = arrayListOf(1L)
            val counts = LinkedHashMap<String, Long>()
            for (part in parts.asReversed()) {
                val n = times.last() * (part.groupValues[2].takeIf { it.isNotEmpty() }?.fold(0L) { n, digit -> n * 10 + (digit - '₀') } ?: 1L)
                when {
                    part.value[0] in ")]" -> times.add(n)
                    part.value[0] in "([" -> if (times.size > 1) times.removeAt(times.lastIndex)
                    part.value[0].isUpperCase() -> counts.merge(part.groupValues[1], n, Long::plus)
                }
            }
            atoms = counts.toList().asReversed()
        }

        val boxes get() = atoms.map { (element, n) -> element + if (n == 1L) "" else n.toString().map { '₀' + (it - '0') }.joinToString("") }

        fun shown(look: FormulaLook) = letters(text, if (look == OWN_COLOR) ownColor else Theme.FORMULA)

        companion object { val PART = Regex("([)\\]]|[A-Z][a-z]*(?:-\\d+)?)([₀-₉]*)|.") }
    }

    fun width(graphics: GuiGraphics, text: Component, size: Float) = font.width(text) * ClientGui.crisp(graphics, size)
    /** Letters that stand on the line [base]. */
    fun write(graphics: GuiGraphics, text: Component, x: Float, base: Float, size: Float) {
        val scale = ClientGui.crisp(graphics, size)
        graphics.at(x, base - 7 * scale, scale) { graphics.drawString(font, text, 0, 0, -1, false) }
    }

    /** How wide its chip is; 0 without a formula. */
    fun chipW(graphics: GuiGraphics, text: Component) = if (font.width(text) == 0) 0 else ceil(width(graphics, text, BOXED)).toInt() + 5
    /** Draws it as a small chip in its own colour, 9 high, with its corner pixels cut like a tile's. */
    fun chip(graphics: GuiGraphics, text: Component, x: Int, y: Int) {
        val right = x + chipW(graphics, text)
        val fill = text.style.color!!.value.let { Theme.alpha(it, if (it == Theme.FORMULA and 0xFFFFFF) 0x26 else 0x40) }
        graphics.fill(x + 1, y, right - 1, y + 9, fill)
        graphics.fill(x, y + 1, x + 1, y + 8, fill)
        graphics.fill(right - 1, y + 1, right, y + 8, fill)
        write(graphics, text, x + 2.5f, y + 6.6f, BOXED)
    }

    /** A tooltip's formula has no chip where the tiles have no box either. */
    val inChip get() = CoreStorage.formulas != PLAIN && CoreStorage.formulas != NAME
    fun tipW(graphics: GuiGraphics, part: Component) = if (inChip) chipW(graphics, part) else ceil(width(graphics, part, PLAIN_SIZE)).toInt()
    fun drawTip(graphics: GuiGraphics, part: Component, x: Int, y: Int) {
        if (inChip) { chip(graphics, part, x, y) }
        else { write(graphics, part, x.toFloat(), y + 7f, PLAIN_SIZE) }
    }

    /** The formula of one tile. [top] and [bottom] are how much of its two lines is taken, from the icon on. */
    class Tile(val graphics: GuiGraphics, val stack: Stack, val t: Box, val iconLeft: Toggle, val top: Int, val bottom: Int,
        val look: FormulaLook = CoreStorage.formulas) {
        val formula = of(stack)
        /** Where its lines are counted from: a source's tile is higher than a slot's. */
        val textY = t.y + (t.height - 24) / 2

        fun draw() {
            if (formula.text.isEmpty()) return
            // No `when (look)`: after a push into the running game its table of this enum would be empty.
            when {
                look == PICTURE -> if (!onPicture()) place(PLAIN)
                look == BOXES -> if (formula.atoms.isEmpty() || !place(BOXES)) place(CHIP)
                else -> place(look)
            }
        }

        /** Puts it at the far end of the first line with room for it: the rate's, for Beside the Name the name's. With no room it is only in the tooltip. */
        fun place(look: FormulaLook): Boolean {
            val text = formula.shown(look)
            val chip = look == CHIP || look == OWN_COLOR
            val boxes = if (look == BOXES) formula.boxes.map { letters(it, Theme.FORMULA) } else listOf()
            val w = when {
                chip -> chipW(graphics, text)
                look == BOXES -> ceil(boxes.sumOf { width(graphics, it, BOXED) + 3.25 }).toInt()
                else -> ceil(width(graphics, text, PLAIN_SIZE)).toInt()
            }
            val lines = listOf(Side.INPUT to top, Side.OUTPUT to bottom)
            val upper = (if (look == NAME) lines.asReversed() else lines).firstOrNull { it.second + 1 + w <= t.width - 27 }?.first ?: return false
            val x = if (iconLeft == ON) t.x + t.width - 3 - w else t.x + 3
            val y = textY + if (upper == Side.INPUT) 3 else 13
            when {
                chip -> chip(graphics, text, x, y)
                look == BOXES -> boxes.fold(x.toFloat()) { left, box ->
                    val wide = width(graphics, box, BOXED) + 2.5f
                    graphics.at(left, y - 0.25f, 0.25f) {
                        graphics.fill(0, 0, (wide * 4).toInt(), 38, Theme.alpha(Theme.FORMULA, 0x1C))
                        graphics.renderOutline(0, 0, (wide * 4).toInt(), 38, Theme.alpha(Theme.FORMULA, 0x80))
                    }
                    write(graphics, box, left + 1.25f, y + 6.6f, BOXED)
                    left + wide + 0.75f
                }
                else -> write(graphics, text, x.toFloat(), textY + if (upper == Side.INPUT) 10f else 19.25f, PLAIN_SIZE)
            }
            return true
        }

        fun onPicture(): Boolean {
            if (stack.hasAlternatives()) return false
            var fits = false
            graphics.layer(if (stack.isFluid) 0f else 200f) { fits = onPicture(graphics, stack, if (iconLeft == ON) t.x + 4 else t.x + t.width - 20, textY + 4) }
            return fits
        }
    }

    /** On a 16x16 picture outside the board (a pop-up, EMI, a chest, a machine's window), in front of what is drawn there up to [z]. */
    fun onScreen(graphics: GuiGraphics, stack: Stack, x: Int, y: Int, z: Float, high: Float) {
        if (CoreStorage.emiFormulas == ON && !stack.hasAlternatives() && of(stack).text.isNotEmpty()) {
            graphics.layer(z) { onPicture(graphics, stack, x, y, high) }
        }
    }
    fun onScreen(graphics: GuiGraphics, type: StackType, id: ResourceLocation?, x: Int, y: Int, z: Float, high: Float) {
        onScreen(graphics, Stack(type, id, null, 1.0, 1.0), x, y, z, high)
        if (type == StackType.ITEM) { ClientItemMarks.draw(graphics, id ?: return, x, y, z, high) }
    }

    /** How many there are of an item, smaller than Minecraft and EMI write it (Item Count Size in Settings), so that it goes with the formula over it. */
    object Counts {
        /** Near a size where each pixel of the letters covers whole pixels of the screen it is that one, as they are sharp there. */
        fun size(graphics: GuiGraphics): Float {
            val pixels = ClientGui.pixels(graphics)
            val wanted = pixels * CoreStorage.settings.countSize / 100
            return ((Math.round(wanted).toDouble().takeIf { it > 0 && Math.abs(it - wanted) < 0.1 } ?: wanted) / pixels).toFloat()
        }

        /** Makes what is written next on the 16x16 picture at x, y smaller, towards its bottom right corner. */
        fun toCorner(graphics: GuiGraphics, x: Int, y: Int) {
            val size = size(graphics)
            graphics.pose().translate((x + 17) * (1 - size), (y + 17) * (1 - size), 0f)
            graphics.pose().scale(size, size, 1f)
        }

        /** For the mixins, which take it back after. Our own pop-ups keep their size. */
        fun shrink(graphics: GuiGraphics, x: Int, y: Int) {
            graphics.pose().pushPose()
            if (Minecraft.getInstance().screen !is ClientGuiScreen) { toCorner(graphics, x, y) }
        }

        /** [text] in the place of a count, smaller where it is too long for that. */
        fun write(graphics: GuiGraphics, text: String, x: Int, y: Int, z: Float) {
            val font = Minecraft.getInstance().font
            val size = Math.min(size(graphics), 17f / font.width(text))
            graphics.at(x + 17 - font.width(text) * size, y + 17 - 8 * size, size, z) { graphics.drawString(font, text, 0, 0, 0xFFFFFF) }
        }

        /** An item with its formula and how many there are, as in a chest. */
        fun sample(graphics: GuiGraphics, x: Int, y: Int) {
            val copper = ItemStack(item(id("gtceu:copper_dust"))!!, 64)
            graphics.renderItem(copper, x, y)
            onScreen(graphics, StackType.ITEM, id("gtceu:copper_dust"), x, y, 300f, 10.5f)
            graphics.layer(0f) {
                toCorner(graphics, x, y)
                graphics.renderItemDecorations(Minecraft.getInstance().font, copper, x, y)
            }
        }
    }

    /** On the items in chests, backpacks, ME terminals and the player's inventory (Formulas Outside the Board in Settings), over the amount. */
    object InInventories {
        /** Signs up here, not at mod start, so that a live push can bring it: the first screen that opens makes this object. */
        init { MinecraftForge.EVENT_BUS.register(this) }
        fun signUp() {}

        /** Behind the tooltips and the item on the mouse. Not in GregTech's windows, whose slots and tanks do it themselves (`CompatGregtechGui.Formulas`). */
        @SubscribeEvent
        fun draw(event: ContainerScreenEvent.Render.Foreground) {
            val screen = event.containerScreen
            if (Reflect.`is`(Reflect.cls("com.lowdragmc.lowdraglib.gui.modular.ModularUIGuiContainer"), screen)) return
            event.guiGraphics.drawManaged {
                for (slot in screen.menu.slots) {
                    if (!slot.isActive || !slot.hasItem()) continue
                    val fluid = if (ModCompat.isAe2Loaded()) CompatAe2.fluidIn(slot.item) else null
                    if (fluid != null) { onScreen(event.guiGraphics, StackType.FLUID, fluid, slot.x, slot.y, 300f, 10.5f) }
                    else { inSlot(event.guiGraphics, slot.item, slot.x, slot.y, 300f, toggle(ModCompat.isAe2Loaded() && CompatAe2.writesCount(slot))) }
                }
            }
        }

        /**
         * A cell, drum or tank also shows what is in it: its formula, under the tier label if it has one, and how much in the place of the count, where that is
         * free ([counted] when another mod writes one there even for a single item). A bucket or bottle always holds the same.
         */
        fun inSlot(graphics: GuiGraphics, item: ItemStack, x: Int, y: Int, z: Float, counted: Toggle) {
            val id = keyOf(item.item) ?: return
            onScreen(graphics, StackType.ITEM, id, x, y, z, 10.5f)
            val held = attempt { item.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).resolve().orElse(null)?.getFluidInTank(0) }
            if (held == null || held.isEmpty) return
            if (CoreStorage.emiFormulas == ON) {
                val labelled = CoreStorage.itemLabels == ON && ClientItemMarks.of(id).run { tier != null && low == OFF }
                graphics.layer(z) { onItem(graphics, of(Stack.fluid(keyOf(held.fluid)!!, null, 1.0)).text, x, if (labelled) y + ClientItemMarks.labelH else y, 10.5f) }
            }
            if (counted == OFF && item.count == 1 && item.item !is BucketItem && item.item !is PotionItem) {
                Counts.write(graphics, ClientGuiFormat.formatRecipeBatchAmount(held.amount.toDouble(), StackType.FLUID).replace(" ", ""), x, y, z)
            }
        }
    }

    val SIZES = listOf(0.78f, 0.7f, 0.62f, 0.54f)
    /**
     * Writes it on the 16x16 picture at x, y: a little smaller than would fit over a fluid's plain square, or in one line in the bottom corner of an item's. Where only the top
     * [high] pixels are free, an amount standing under them, it stays in those. False where it can't be read there.
     */
    fun onPicture(graphics: GuiGraphics, stack: Stack, x: Int, y: Int, high: Float = 16f): Boolean {
        val formula = of(stack)
        fun lineW(line: String, size: Float) = width(graphics, letters(line, formula.inkColor), size)
        if (!stack.isFluid) return onItem(graphics, formula.text, x, y, high)
        for (size in SIZES) {
            // Broken from the end, so that H₂SO₄ is H₂ over SO₄.
            val lines = ArrayList<String>()
            for (group in formula.groups.asReversed()) {
                if (lines.isNotEmpty() && lineW(group + lines[0], size) <= 14) { lines[0] = group + lines[0] }
                else { lines.add(0, group) }
            }
            if (lines.size * 7.7f * size > high || lines.any { lineW(it, size) > 14 }) continue
            /** Smaller than would fit, for some room around it. */
            val shown = Math.max(size * 0.9f, 0.54f)
            var base = y + high / 2 - (lines.size - 1) * 7.7f * shown / 2 + 3.1f * shown
            for (line in lines) {
                write(graphics, letters(line, formula.inkColor), x + 8 - lineW(line, shown) / 2, base, shown)
                base += 7.7f * shown
            }
            return true
        }
        return false
    }

    /** One line on an item: at the top left where an amount stands under it, else in the bottom right corner. */
    fun onItem(graphics: GuiGraphics, text: String, x: Int, y: Int, high: Float): Boolean {
        val size = SIZES.drop(1).firstOrNull { width(graphics, letters(text, 0xFFFFFF), it) <= 16 } ?: return false
        val left = if (high < 16) x.toFloat() else x + 16 - width(graphics, letters(text, 0xFFFFFF), size)
        val base = if (high < 16) y + 7 * size else y + 16f
        write(graphics, letters(text, 0x1A1A1C), left + 0.6f, base + 0.6f, size)
        write(graphics, letters(text, 0xFFFFFF), left, base, size)
        return true
    }

    /** A slot tile of sulfuric acid in this design, for the list in Settings. */
    fun sample(graphics: GuiGraphics, look: FormulaLook, x: Int, y: Int) {
        val acid = Stack.fluid(id("gtceu:sulfuric_acid")!!, null, 1000.0)
        graphics.fill(x, y, x + CoreModelNode.TILE_W, y + CoreModelNode.TILE_H, Theme.SLOT)
        graphics.renderOutline(x, y, CoreModelNode.TILE_W, CoreModelNode.TILE_H, Theme.SLOT_LINE)
        ClientRender.Ingredients.plain(graphics, acid, x + 4, y + 4)
        graphics.drawString(font, "8 mB/t", x + 23, y + 3, Theme.TEXT, false)
        graphics.at(x + 23, y + 14, ClientGui.crisp(graphics, 0.75f)) { graphics.drawString(font, acid.displayName, 0, 0, Theme.MUTED, false) }
        Tile(graphics, acid, Box(x, y, CoreModelNode.TILE_W, CoreModelNode.TILE_H), ON, font.width("8 mB/t"), font.width(acid.displayName) * 3 / 4, look).draw()
    }

    fun json(stack: Stack): JsonObject? {
        val f = of(stack)
        fun hex(color: Int) = fmt("#%06x", color and 0xFFFFFF)
        fun list(items: List<String>) = JsonArray().apply { items.forEach { add(it) } }
        return if (f.text.isEmpty()) null else obj("text" to f.text, "color" to hex(f.ownColor), "ink" to hex(f.inkColor),
            "onPicture" to when { stack.hasAlternatives() -> null; stack.isFluid -> "SQUARE"; else -> "CORNER" },
            "groups" to list(f.groups), "boxes" to list(f.boxes))
    }
}

/**
 * What the pictures of items don't tell, in slots outside the board (Labels on Items in Settings): the player's own tier label on machines, hatches, circuits
 * and parts, and a short name on what has no tier, as in the resource pack GTCEuM Indicators. Machines are also drawn brighter (Bright Machine Icons,
 * `MixinMachineIcons`): Minecraft gives a cube's front, which says what it is, 40% of the light and the plain top all of it.
 */
object ClientItemMarks {
    /**
     * [text] is "RAM" on a chip and its wafer, "T4" on an epoxy board, "Cast" on a mold, "Li" on a battery, "4A" on a hatch and "3×3×4" (wide, deep, high) on a
     * multiblock's controller, which looks like a single machine without it. A machine's label is [low], in the bottom left corner, where nothing but its plain
     * side is: at the top it would hide what stands on the machine. On a tank the amount needs that place.
     */
    class Mark(val tier: Voltage?, val text: String, val low: Toggle = OFF)
    val marks = HashMap<ResourceLocation, Mark>()
    val machines = HashMap<Item, Boolean>()
    /** The brighter pictures of machines; null while one is not drawn yet, or can't be. */
    val pictures = HashMap<Item, ResourceLocation?>()
    var painting = OFF

    val BOARDS = listOf("resin", "phenolic", "plastic", "epoxy", "fiber_reinforced", "multilayer_fiber_reinforced", "wetware",
        "carbon_mesh_reinforced", "null_infused")
    val METALS = mapOf("cadmium" to "Cd", "lithium" to "Li", "sodium" to "Na", "vanadium" to "V", "naquadria" to "*Nq*")
    val DOPES = mapOf("silicon" to "Si", "phosphorus" to "P", "naquadah" to "Nq", "neutronium" to "Nt", "null" to "Null")
    val CHIPS = mapOf("ram" to "RAM", "cpu" to "CPU", "ilc" to "ILC", "nano_cpu" to "nCPU", "qbit_cpu" to "Qubit", "nand_memory" to "NAND", "nor_memory" to "NOR",
        "ulpic" to "ULPIC", "lpic" to "LPIC", "mpic" to "MPIC", "hpic" to "HPIC", "uhpic" to "UHPIC", "uxpic" to "UXPIC", "simple_soc" to "SSoC", "soc" to "SoC",
        "advanced_soc" to "ASoC", "highly_advanced_soc" to "HSoC", "crystal_soc" to "CSoC", "hyperdynamic_ram" to "HRAM", "multidimensional_cpu" to "MCPU")
    val AMPS = Regex("_(\\d+[ax])$")

    fun isMachine(block: Block?) = Reflect.`is`(Reflect.cls("com.gregtechceu.gtceu.api.block.IMachineBlock"), block)
    /** By its tag, gtceu:circuits/iv; a circuit may be in other circuits/ tags too. */
    fun circuitTier(stack: ItemStack): Voltage? {
        val tags = stack.tags.toList().map { it.location.path }
        return Voltage.entries.firstOrNull { "circuits/" + lower(it.name) in tags }
    }

    fun of(id: ResourceLocation) = marks.getOrPut(id) {
        val tier = Voltage.fromName(id.path.substringBefore('_')) ?: circuitTier(ItemStack(item(id) ?: return@getOrPut Mark(null, "")))
        val machine = isMachine(block(id))
        val size = if (machine) CompatGregtechMultiblocks.Patterns.size(id) else null
        Mark(tier, when {
            size != null -> size.joinToString("×")
            id.namespace == "gtceu" || id.namespace == "kubejs" -> text(id.path, tier)
            else -> ""
        }, toggle(machine && !ItemStack(item(id)!!).getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).isPresent))
    }
    fun text(path: String, tier: Voltage?): String {
        val kind = path.substringBeforeLast('_')
        return when {
            path.endsWith("_casting_mold") -> "Cast"
            path.endsWith("_extruder_mold") -> "Extr"
            path.endsWith("_circuit_board") ->
                (BOARDS.indexOf(path.removeSuffix("_circuit_board").removeSuffix("_printed")) + 1).let { if (it == 0) "" else "T$it" }
            path.endsWith("_battery") -> METALS[kind.substringAfterLast('_')].orEmpty()
            path.endsWith("_boule") -> DOPES[kind].orEmpty()
            path.endsWith("_wafer") -> CHIPS[kind] ?: DOPES[kind].orEmpty()
            path.endsWith("_chip") -> CHIPS[kind].orEmpty()
            path.endsWith("soc") -> CHIPS[path].orEmpty()
            else -> if (tier == null) "" else AMPS.find(path)?.groupValues?.get(1)?.replace('a', 'A').orEmpty()
        }
    }

    /** Not before a world is open, when our settings can't be read yet. The board's own pictures stay: its cards say all this. */
    val outside get() = Minecraft.getInstance().let { it.level != null && it.screen !is ClientGuiScreen }

    /** The brighter picture of a machine; null for what the game draws. The first time it is painted before the next frame, as this one is half drawn. */
    fun picture(stack: ItemStack): ResourceLocation? {
        if (!machines.getOrPut(stack.item) { isMachine((stack.item as? BlockItem)?.block) } || stack.hasTag() || !outside) return null
        if (painting == ON || CoreStorage.brightIcons == OFF) return null
        if (stack.item !in pictures) {
            pictures[stack.item] = null
            Minecraft.getInstance().tell { pictures[stack.item] = attempt { paint(stack.item) } }
        }
        return pictures[stack.item]
    }

    /** Six times as large as in a slot, so it stays sharp at every GUI scale. */
    const val SIZE = 96
    fun paint(item: Item): ResourceLocation {
        painting = ON
        val picture = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB)
        try {
            val open = { TextureTarget(SIZE, SIZE, true, Minecraft.ON_OSX).also { it.setClearColor(0f, 0f, 0f, 0f) } }
            ClientGui.OffScreen.draw(open, { it.destroyBuffers() }) { g, target ->
                // One lamp, turned and flipped like an item in a slot: all the light on the front (north), 85% on the top and 55% on the left side.
                RenderSystem.setShaderLights(Vector3f(0.25f, 0.75f, -1f).rotateY(Math.toRadians(225.0).toFloat()).rotateX(Math.toRadians(30.0).toFloat())
                    .mul(1f, -1f, 1f), Vector3f())
                g.pose().scale(SIZE / 16f, SIZE / 16f, 1f)
                g.renderItem(ItemStack(item), 0, 0)
                g.flush()
                NativeImage(SIZE, SIZE, false).use { drawn ->
                    target.bindRead()
                    drawn.downloadTexture(0, false)
                    drawn.flipY()
                    for (i in 0 until SIZE * SIZE) picture.setRGB(i % SIZE, i / SIZE, stronger(drawn.getPixelRGBA(i % SIZE, i / SIZE)))
                }
            }
        } finally {
            Lighting.setupFor3DItems()
            painting = OFF
        }
        return id("gregsheet:machine/" + keyOf(item).toString().replace(':', '/'))!!.also { ClientGui.SmoothTexture(picture, it, 3) }
    }
    /** Half more colour, and the dark parts lighter. Minecraft keeps a pixel as alpha, blue, green, red. */
    fun stronger(pixel: Int): Int {
        val (hue, colour, light) = Color.RGBtoHSB(pixel and 0xFF, pixel shr 8 and 0xFF, pixel shr 16 and 0xFF, null)
        return (pixel and 0xFF000000.toInt()) or (Color.HSBtoRGB(hue, minOf(1f, colour * 1.5f), light.pow(0.8f)) and 0xFFFFFF)
    }

    fun draw(graphics: GuiGraphics, id: ResourceLocation, x: Int, y: Int, z: Float, high: Float) {
        if (CoreStorage.itemLabels == OFF || !outside) return
        val mark = of(id)
        val low = mark.low == ON
        mark.tier?.let { drawTier(graphics, it, x, if (low) y + 16 - labelH else y, z) }
        if (mark.text.isEmpty()) return
        // In the top corner, under a label there, or in the bottom right one. A size with no room, 31×31×37, is only the floor: 31×31.
        fun write(text: String) =
            ClientFormulas.onItem(graphics, text, x, if (!low && mark.tier != null && high < 16) y + labelH else y, if (low) 10.5f else high)
        graphics.layer(z) { if (!write(mark.text)) { write(mark.text.substringBeforeLast('×')) } }
    }
    /** Item Label Size in Settings: at 100% the label is half as large as on the board. */
    val scale get() = CoreStorage.settings.itemLabelSize / 200f
    val labelH get() = Math.round(ClientGui.TierLabel.HEIGHT * scale)
    fun drawTier(graphics: GuiGraphics, tier: Voltage, x: Int, y: Int, z: Float) = graphics.at(x, y, scale, z) { ClientGui.TierLabel.draw(graphics, tier, 0, 0) }
}
