package com.gregsheet.client
import com.gregsheet.GregsheetMod
import com.gregsheet.client.ClientDialog.Kit
import com.gregsheet.client.ClientDialog.Menu.Picture
import com.gregsheet.client.ClientGui.Theme
import com.gregsheet.client.ClientRenderTooltips.Card
import com.gregsheet.client.ClientRenderTooltips.Molecules
import com.gregsheet.client.ClientRenderTooltips.Tip
import com.gregsheet.core.*
import java.awt.font.FontRenderContext
import kotlin.math.*
import kotlin.reflect.KMutableProperty0
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.resources.language.I18n
import net.minecraft.network.chat.Component
import net.minecraft.world.item.*
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
/**
 * Settings, as an editor. On the left every setting with its choices side by side, so that one click sets it. On the right a sample board and a sample
 * inventory, drawn by the code that draws the real ones. The row under the mouse outlines its places in the samples, and a click on a place there takes the next
 * choice.
 */
class ClientDialogSettings(parent: ClientGuiScreen) : ClientDialog.Popup(parent, LIST_W, 0) {
    val scroll = ClientDialog.Scroll().apply { total = 600 }
    /** The setting under the mouse: as drawn last, and as found so far in this drawing. */
    var lit = ""
    var over = ""
    /** Where a setting stands in the list, and what a click on one of its places in the samples does. */
    class Row(val top: Int, val height: Int, val next: Runnable)
    val rows = HashMap<String, Row>()
    /** Made again after each change. */
    var sample: Sample? = null
    /** The slider that the mouse holds: [move] sets it from where the mouse is. */
    class Slide(val key: String, val move: (Double) -> Unit)
    var sliding: Slide? = null

    override fun mouseDragged(mouse: Mouse) = sliding?.move(mouse.x) != null || super.mouseDragged(mouse)
    override fun mouseReleased(mouse: Mouse): Boolean {
        if (sliding != null) { CoreStorage.saveForCurrentContext() }
        sliding = null
        return super.mouseReleased(mouse)
    }
    override fun closesOnOutsideClick() = true

    fun open() {
        scroll.toTop()
        sample = null
        visible = ON
    }

    /** The action, followed by saving and refreshing the board and the samples. */
    fun changes(action: () -> Unit) = Runnable {
        action()
        CoreStorage.saveForCurrentContext()
        parent.rebuildWidgets()
        sample = null
    }

    override fun renderModal(context: ClientDialog.ModalContext) {
        fitSize(LIST_W + 440, 440)
        // Too narrow for the samples: only the list, as high as its rows.
        if (w < LIST_W + 200) { fitSize(LIST_W, 22 + scroll.total) }
        super.renderModal(context)
    }

    override fun draw(k: Kit, x: Int, y: Int) {
        lit = over
        over = ""
        frame(k, x, y, tr("toolbar.settings"))
        val listW = min(w, LIST_W)
        k.area(scroll, x + 1, y + 21, listW - 2, h - 22, ROW_H) { top -> Rows(k, x + 12, top - 2, listW - 26).apply { all() }.y + 8 }
        if (w <= LIST_W) return
        k.g.fill(x + LIST_W, y + 20, x + LIST_W + 1, y + h - 1, Theme.LINE)
        (sample ?: Sample().also { sample = it }).draw(k, Box(x + LIST_W + 10, y + 26, w - LIST_W - 20, h - 36))
    }

    /** The list being drawn: each row goes to [y] and moves it on. */
    inner class Rows(val k: Kit, val x: Int, var y: Int, val w: Int) {
        fun all() {
            val settings = CoreStorage.settings
            heading("board")
            pick("board_size", GuiScale.entries, settings::boardGuiScale, { it.displayName }) { parent.onGuiScaleChanged() }
            pick("font", Typeface.entries, settings::typeface, picture = ::letters)
            pick("tier_labels", TierDesign.entries, settings::tierLabels, picture = { design ->
                Picture(design.width) { g, x, y -> ClientGui.TierLabel.draw(g, Voltage.HV, x, y, design) }
            })
            pick("formulas", FormulaLook.entries, settings::formulas, { tr("formulas." + lower(it.name)) }, { look ->
                Picture(62, 15) { g, x, y -> g.at(x, y, 0.62f) { ClientFormulas.sample(g, look, 0, 0) } }
            })
            pick("wire_style", WireStyle.entries, settings::wireStyle, picture = ::wire)
            check("belts", settings::belts)
            pick("wire_animation", WireAnimation.entries, settings::wireAnimationMode, { it.displayName }, ::dots)
            val benzene = Molecules.all["benzene"]!!
            pick("molecules", FlatLook.entries, settings::molecules, { tr("molecules." + lower(it.name)) }, { molecule(benzene.flat[it]) })
            pick("molecules_3d", SolidLook.entries, settings::molecules3d, { tr("molecules." + lower(it.name)) }, { molecule(benzene.solid[it]) })
            check("grid_snap", settings::gridSnapEnabled)
            heading("units")
            pick("rates", RateUnit.entries, ClientGuiFormat::activeTimeUnit, { it.suffix })
            check("slow_rates", settings::slowRatesAsTime)
            pick("fluids", FluidUnit.entries, ClientGuiFormat::activeFluidUnitMode, { it.label })
            pick("power", PowerDisplay.entries, settings::powerDisplayMode, { it.displayName })
            check("same_units", toggle(ClientGui.Prefs.isPreserveUnitPreferences)) { ClientGui.Prefs.setPreserveUnitPreferences(it) }
            heading("inventory")
            check("item_labels", settings::itemLabels)
            slider("item_label_size", settings::itemLabelSize)
            check("emi_formulas", settings::emiFormulas)
            // A mark at each size where the numbers are sharp in the game.
            val gui = Minecraft.getInstance().window.guiScale.toInt()
            slider("count_size", settings::countSize, (1..gui).map { it * 100 / gui }.filter { it >= 30 })
            check("bright_icons", settings::brightIcons)
            pick("outside_labels", OutsideLabels.entries, settings::outsideLabels, { tr("outside_labels." + lower(it.name)) })
            pick("outside_card", OutsideCard.entries, settings::outsideCard, { tr("outside_card." + lower(it.name)) })
            heading("no_waste")
            k.textRight(tr("settings.no_waste_keys"), x + w, y - 12, Theme.FAINT)
            pick("leftovers", listOf(0.0, 0.01, 0.02, 0.05, 0.10, 0.20), settings::harmonizeSurplusTolerance,
                { if (it <= EPS) tr("settings.leftovers_none") else fmt("%.0f%%", it * 100.0) })
            pick("max_count", listOf(4, 8, 16, 32, 64, 128, 256), settings::maxHarmonizeScale, { "$it" })
            defaults()
            heading("game")
            if (Minecraft.getInstance().hasSingleplayerServer()) check("pause", settings::pauseGameInSingleplayer)
            check("developer", settings::showDebugInfo)
            check("web_on", toggle(GregsheetMod.Config.ENABLE_LOCAL_WEB_SERVER.get())) {
                GregsheetMod.Config.ENABLE_LOCAL_WEB_SERVER.set(it == ON)
                GregsheetMod.Config.SPEC.save()
                if (it == OFF) { ClientWeb.stop() }
                else {
                    ClientWeb.start()
                    ClientWeb.SyncBus.publishCurrentBoard()
                }
            }
        }

        fun heading(key: String, count: Int? = null) {
            k.heading(tr("settings.$key"), x, y + 12, count)
            y += 24
        }

        /** The name on the left, lit while the mouse is on the row or on one of its places in the samples. Gives the row's top. */
        fun row(key: String, height: Int, next: Runnable): Int {
            rows[key] = Row(y - scroll.y + scroll.offset, height, next)
            if (k.hover(x - 6, y, w + 12, height)) { over = key }
            // On the name only: over the choices it would cover them.
            if (k.hover(x - 6, y, font.width(tr("settings.$key")) + 10, height) && I18n.exists("gui.gregsheet.settings.$key.tip")) {
                k.tooltip = listOf(ClientDialog.line(tr("settings.$key.tip"), Theme.TEXT))
            }
            if (key == lit) { Theme.hoverBox(k.g, x - 6, y, w + 12, height) }
            k.text(tr("settings.$key"), x, y + (height - 8) / 2, if (key == lit) Theme.TEXT else Theme.MUTED)
            y += height
            return y - height
        }

        /** The values side by side, each as its picture or else its name, with an amber line under the one in use. In two lines where one is too long. */
        fun <T> pick(key: String, values: List<T>, setting: KMutableProperty0<T>, name: (T) -> String = { "" }, picture: (T) -> Picture? = { null },
            after: () -> Unit = {}) {
            fun set(value: T) = changes {
                setting.set(value)
                after()
            }
            val pictures = values.map(picture)
            val widths = values.mapIndexed { i, value -> (pictures[i]?.width ?: font.width(name(value))) + 8 }
            val high = pictures.maxOf { it?.height ?: 8 } + 7
            val lines = values.indices.chunked(if (widths.sum() + font.width(tr("settings.$key")) + 10 <= w) values.size else (values.size + 1) / 2)
            val top = row(key, lines.size * high + 3) { set(values[(values.indexOf(setting.get()) + 1) % values.size]).run() }
            for ((line, part) in lines.withIndex()) {
                var left = x + w + 4 - part.sumOf { widths[it] }
                val cellY = top + 1 + line * high
                for (i in part) {
                    val used = toggle(values[i] == setting.get())
                    val hovered = k.hit(left, cellY, widths[i], high, set(values[i]))
                    k.pickBox(left, cellY, widths[i], high, used, toggle(hovered), Kit.Look.TAB)
                    val shown = pictures[i]
                    if (shown == null) { k.text(name(values[i]), left + 4, cellY + (high - 8) / 2, if (used == ON || hovered) Theme.TEXT else Theme.MUTED) }
                    else {
                        shown.draw(k.g, left + 4, cellY + (high - 2 - shown.height) / 2)
                        if (hovered && name(values[i]).isNotEmpty()) { k.tooltip = listOf(ClientDialog.line(name(values[i]), Theme.TEXT)) }
                    }
                    left += widths[i]
                }
            }
        }

        fun check(key: String, setting: KMutableProperty0<Toggle>) { check(key, setting.get()) { setting.set(it) } }

        fun check(key: String, value: Toggle, set: (Toggle) -> Unit) {
            val flip = changes { set(value.other()) }
            val top = row(key, ROW_H, flip)
            k.tick(x + w - 12, top + 3, value, toggle(k.hit(x - 6, top, w + 12, ROW_H, flip)))
        }

        /** From 30 to 100 percent. */
        fun slider(key: String, setting: KMutableProperty0<Int>, marks: List<Int> = emptyList()) {
            val top = row(key, ROW_H, changes { setting.set(if (setting.get() >= 100) 30 else min(100, setting.get() + 10)) })
            val left = x + w - TRACK_W - 34
            fun at(percent: Int) = left + (percent - 30) * TRACK_W / 70
            val hovered = k.hit(left - 4, top, TRACK_W + 8, ROW_H) {
                sliding = Slide(key) { mouseX -> setting.set(30 + Math.round((mouseX - left) * 70 / TRACK_W).toInt()) }
                sliding!!.move(k.mouseX.toDouble())
            }
            for (mark in marks) at(mark).let { k.g.fill(it, top + 12, it + 1, top + 15, Theme.FAINT) }
            k.g.fill(left, top + 8, left + TRACK_W, top + 9, Theme.HOVER_LINE)
            at(setting.get()).let { k.g.fill(it - 1, top + 4, it + 2, top + 13, if (hovered || sliding?.key == key) Theme.TEXT else Theme.MUTED) }
            k.textRight("${setting.get()}%", x + w, top + 5, Theme.TEXT)
            if (sliding?.key == key) { over = key }
        }

        /** The machines whose settings are saved for new cards. */
        fun defaults() {
            val presets = Presets.allPresets
            heading("defaults", presets.size.takeIf { it > 0 })
            if (presets.isEmpty()) {
                k.text(k.fit(tr("settings.no_defaults"), w), x, y + 1, Theme.FAINT)
                y += 14
            }
            if (presets.size > 1) k.button(tr("settings.clear_defaults"), x + w - 60, y - 16, 60, 14) {
                parent.dialogManager.openConfirm(tr("settings.clear_defaults_title"), tr("settings.clear_defaults_ask", presets.size),
                    tr("settings.clear_defaults"), changes { Presets.clearAll() })
            }
            for ((category, preset) in presets) {
                preset.machineIcon?.let { item(it) }?.let { k.g.renderItem(ItemStack(it), x, y + 1) }
                val tierX = x + w - 12 - ClientGui.TierLabel.WIDTH
                ClientGui.TierLabel.draw(k.g, preset.targetTier, tierX, y + 4)
                val parts = listOfNotNull(tr("multiblock_badge").takeIf { preset.build == Build.MULTIBLOCK },
                    tr("settings.default_parallel", preset.parallel).takeIf { preset.parallel > 1 },
                    tr("settings.default_parts", preset.addons.size).takeIf { preset.addons.isNotEmpty() })
                k.text(k.fit(CoreCatalogParts.Structures.formatMachineName(ClientDialogMachine.Machines.singleKey(category)),
                    k.textRight(parts.joinToString(" · "), tierX - 8, y + 5, Theme.MUTED) - x - 30), x + 22, y + 5, Theme.TEXT)
                if (k.hover(x - 6, y, w + 12, ROW_H)) k.closeBox(x + w - 9, y + 2, changes { Presets.removePreset(category) })
                y += ROW_H
            }
        }
    }

    /** A font's name in its own letters. */
    fun letters(face: Typeface): Picture {
        if (face == Typeface.PIXEL) {
            val own = Minecraft.getInstance().font
            return Picture(own.width(face.family)) { g, x, y -> g.drawString(own, face.family, x, y + 1, Theme.TEXT, false) }
        }
        val own = ClientTierLabels.font(face.family, java.awt.Font.PLAIN, face.size)
        val wide = ceil(own.getStringBounds(face.family, FontRenderContext(null, true, true)).width).toInt()
        return Picture(wide) { g, x, y ->
            g.picture(Painted.texture("font_name/" + lower(face.name), wide, 11) {
                it.font = own
                it.color = java.awt.Color(Theme.TEXT)
                it.drawString(face.family, 0f, 8f)
            }, x, y, wide, 11)
        }
    }

    /** A wire stepping down from one slot to another in this style. */
    fun wire(style: WireStyle) = Picture(44) { g, x, y ->
        g.at(x, y, 0.5f) {
            with(ClientRender.Connections) {
                beginBatch(g)
                addPathToBatch(SCRATCH_PATH, path(4f, 3f, 84f, 17f, 1f, -1f, Float.NaN, SCRATCH_PATH, style), Theme.TEXT, 2.5f)
                addDotToBatch(4f, 3f, 3f, Theme.WIRE_ITEM)
                addDotToBatch(84f, 17f, 3f, Theme.WIRE_ITEM)
                endBatch()
            }
        }
    }

    /** Two wires with their moving dots, the lower one getting half of what its machine needs. */
    fun dots(mode: WireAnimation) = Picture(44) { g, x, y ->
        for ((line, fed) in listOf(1f, 0.5f).withIndex()) {
            val lineY = y + 2 + line * 6
            g.fill(x, lineY, x + 44, lineY + 1, Theme.WIRE_ITEM)
            if (mode == WireAnimation.DISABLED) continue
            with(ClientRender.Connections) {
                computePulseRgb(fed, mode, SCRATCH_RGB)
                val dot = x + (computeEffectivePulseTime(System.currentTimeMillis() % 1600 / 1600f, fed, mode) * 41).toInt()
                g.fill(dot, lineY - 1, dot + 3, lineY + 2, SCRATCH_RGB.fold(0xFF) { color, part -> (color shl 8) or (part * 255).toInt() })
            }
        }
    }

    /** Null, so its name, for none. */
    fun molecule(shown: Molecules.Picture?) = shown?.let {
        Picture(it.width * 22 / it.height, 22) { g, x, y -> g.picture(it.texture, x, y, it.width * 22 / it.height, 22) }
    }

    /**
     * What the settings change, on the right: two reactors with a wire, a slot's tooltip and a recipe's line from the search on a board, and slots with
     * tooltips as in an inventory.
     */
    inner class Sample {
        val graph = CoreModelGraph()
        val wires = ClientRender.Wires()
        val benzene = fluid("benzene", 1000.0)
        val cards = listOf(reactor(Voltage.LV, "Chlorobenzene", 2.0, listOf(fluid("chlorine", 2000.0), benzene),
            listOf(fluid("hydrochloric_acid", 1000.0), fluid("chlorobenzene", 1000.0))),
            reactor(Voltage.MV, "Phenol", 1.0, listOf(dust("sodium_hydroxide", 3.0), fluid("chlorobenzene", 1000.0)),
                listOf(dust("salt", 2.0), fluid("phenol", 1000.0))))
        /** In two rows of nine, at least one of each kind that a setting changes. */
        val items = listOf("lv_electric_motor" to 16, "hv_macerator" to 1, "electric_blast_furnace" to 1, "ev_energy_input_hatch" to 1, "nano_processor" to 4,
            "ram_chip" to 32, "epoxy_circuit_board" to 8, "gear_casting_mold" to 1, "lv_lithium_battery" to 1, "copper_dust" to 64, "silver_ingot" to 12,
            "sodium_hydroxide_dust" to 24, "fluid_cell" to 1, "mv_extractor" to 1, "aluminium_single_cable" to 6, "iv_input_hatch" to 2, "ruby_gem" to 3,
            "vacuum_tube" to 48).mapNotNull { (name, count) -> item(id("gtceu:$name"))?.let { ItemStack(it, count) } }
        val hatch = lines("ev_energy_input_hatch", 3)
        val cable = lines("aluminium_single_cable", 2)
        val bucket = lines("benzene_bucket", 1)
        /** What each setting changes, in GUI pixels. Where some lie on each other a click is for the last. */
        val marks = ArrayList<Pair<Box, String>>()

        init {
            graph.addConnection(cards[0].node.id, 1, cards[1].node.id, 1)
            CoreSolver.solve(graph)
            attempt {
                items.first { keyOf(it.item) == id("gtceu:fluid_cell") }.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).resolve().get()
                    .fill(FluidStack(fluid(id("gtceu:sulfuric_acid"))!!, 1000), IFluidHandler.FluidAction.EXECUTE)
            }
        }

        fun fluid(name: String, amount: Double) = Stack.fluid(id("gtceu:$name"), null, amount)
        fun dust(name: String, amount: Double) = Stack.item(id("gtceu:${name}_dust"), null, amount)
        fun reactor(tier: Voltage, name: String, count: Double, inputs: List<Stack>, outputs: List<Stack>): ClientGuiCard {
            val node = CoreModelNode.create(id("gtceu:${lower(tier.name)}_chemical_reactor"), name, 240.0, 30.0, Voltage.LV)
            inputs.forEach(node::addInput)
            outputs.forEach(node::addOutput)
            node.targetTier = tier
            node.machineCount = count
            graph.addNode(node)
            return ClientGuiCard(node, null, graph)
        }

        /** The first lines of its tooltip in the game, with what the other mods and our settings make of them. */
        fun lines(name: String, most: Int): List<Component> = attempt {
            ItemStack(item(id("gtceu:$name"))!!).getTooltipLines(Minecraft.getInstance().player, TooltipFlag.Default.NORMAL)
                .filter { it.string.isNotBlank() }.take(most)
        }.orEmpty()

        fun draw(k: Kit, room: Box) {
            marks.clear()
            val boardH = (room.height - 2 * HEAD - 6) * 3 / 5
            val underY = room.y + 2 * HEAD + boardH + 6
            window(k, "board", Box(room.x, room.y + HEAD, room.width, boardH)) { drawBoard(k.g, it) }
            window(k, "inventory", Box(room.x, underY, room.width, room.y + room.height - underY)) {
                ClientItemMarks.InSettings.drawing = ON
                try { drawInventory(k.g, it) } finally { ClientItemMarks.InSettings.drawing = OFF }
            }
            for ((box, key) in marks) {
                if (k.hit(box.x, box.y, box.width, box.height, rows.getValue(key).next)) { over = key }
            }
            if (over != lit && k.mouseX >= room.x) { rows[over]?.let { scroll.show(it.top, it.height) } }
            k.g.layer(1500f) { for ((box, key) in marks) { if (key == lit) k.g.outline(box.grow(1), Theme.SELECTED) } }
            k.g.clearDepth()
        }

        /** One of the samples under its heading. Nothing is drawn outside it. */
        fun window(k: Kit, key: String, box: Box, draw: (Box) -> Unit) {
            k.heading(tr("settings.$key"), box.x, box.y - 11)
            k.box(box.x, box.y, box.width, box.height, Theme.CANVAS, Theme.LINE)
            k.scissor.enable(k.g, box.x + 1, box.y + 1, box.x + box.width - 1, box.y + box.height - 1)
            draw(box)
            k.g.disableScissor()
        }

        /** Takes a part of what is drawn at x, y, that much larger, as a place of these settings; the click there is for the last. */
        fun mark(x: Int, y: Int, scale: Float, part: Box, vararg keys: String) {
            val box = Box(x + (part.x * scale).toInt(), y + (part.y * scale).toInt(), ceil(part.width * scale).toInt(), ceil(part.height * scale).toInt())
            for (key in keys) { if (!part.isEmpty) marks.add(box to key) }
        }

        fun drawBoard(g: GuiGraphics, box: Box) {
            val left = box.x + 10
            val top = box.y + 10
            val zoom = min(1f, (box.width - 20) / 693f)
            // On the grid its corner is on a dot, and the first card's always is.
            if (CoreStorage.isGridSnapEnabled) { cards[1].node.setPos(384.0, 32.0) }
            else { cards[1].node.setPos(393.0, 22.0) }
            g.at(left, top, zoom) {
                for (x in 0..(box.width / zoom).toInt() step 32) { for (y in 0..(box.height / zoom).toInt() step 32) g.fill(x, y, x + 2, y + 2, 0x30D9D9EB) }
                wires.renderWires(BoardFrame(g, parent, Int.MIN_VALUE, Int.MIN_VALUE, max(zoom, 0.6f).toDouble(), -1e6, -1e6, 1e6, 1e6, graph) { node ->
                    cards.first { it.node === node }
                })
                ClientRender.ExportScope().use { ClientRender.renderCards(g, cards, Int.MIN_VALUE, Int.MIN_VALUE) }
            }
            for (wire in wires.wires) {
                val (x1, y1, x2, y2) = wire.box.map { it.toInt() }
                mark(left, top, zoom, Box(x1 + 16, y1 + 8, x2 - x1 - 32, y2 - y1 - 16), "wire_animation", "wire_style", "belts")
                mark(left, top, zoom, Box(wire.labelX.toInt() - 26, wire.labelY.toInt() - 2, 52, 12), "fluids", "rates")
            }
            for (card in cards) {
                val b = card.layoutBounds
                mark(left, top, zoom, b.cardBounds, "grid_snap")
                mark(left, top, zoom, b.nameBtnBounds, "font")
                mark(left, top, zoom, b.tierBounds, "tier_labels")
                mark(left, top, zoom, b.powerTierBounds, "tier_labels")
                for (side in Side.entries) for (port in b.ports(side)) {
                    val t = port.slotBounds
                    mark(left, top, zoom, t, "formulas")
                    mark(left, top, zoom, Box(if (port.anchorX <= t.x) t.x + 22 else t.x + 3, t.y + 2, 75, 10),
                        if (card.node.slots(side)[port.portIndex].isFluid) "fluids" else "slow_rates", "rates")
                }
            }
            val underY = top + (cards.maxOf { it.layoutBounds.cardBounds.let { b -> b.y + b.height } } * zoom).toInt() + 8
            // A recipe in the search, as its power is also written there. The molecules have the room beside it.
            val phenol = cards[1].node
            val stats = listOf(phenol.name!!, fmt("%.2f s", phenol.baseDurationTicks / TICKS_PER_SECOND),
                ChatFormatting.stripFormatting(CoreStorage.settings.powerDisplayMode.formatNodePower(phenol))!!)
            val recipeW = stats.maxOf { font.width(it) } + 10
            val recipe = Box(box.x + box.width - 10 - recipeW, underY, recipeW, 39)
            g.fill(recipe, Theme.PANEL)
            g.outline(recipe, Theme.LINE)
            stats.forEachIndexed { i, line -> g.drawString(font, line, recipe.x + 5, recipe.y + 5 + i * 11, if (i == 0) Theme.TEXT else Theme.MUTED, false) }
            marks.add(recipe to "power")
            val tip = Hanging(g, left, underY, recipe.x - 8 - left, box.y + box.height - 6 - underY, 1f, listOf(Component.literal(benzene.displayName)),
                Tip().about(benzene), font)
            // The two molecules stand side by side at its left; one that is off has the whole tooltip.
            var at = 5
            val shown = tip.card!!.molecule.iterator()
            for ((key, on) in listOf("molecules" to (CoreStorage.molecules != FlatLook.NONE), "molecules_3d" to (CoreStorage.molecules3d != SolidLook.NONE))) {
                val part = if (on) Box(at, tip.textH + 3, shown.next().width, tip.card.factsH + 2) else Box(0, 0, tip.wide, tip.high)
                mark(left, underY, tip.scale, part, key)
                if (on) { at += part.width + 10 }
            }
        }

        fun drawInventory(g: GuiGraphics, box: Box) {
            val left = box.x + 10
            val top = box.y + 8
            // As large as in the game, whatever the board's size.
            val size = min((Minecraft.getInstance().window.guiScale / ClientGui.pixels(g)).toFloat(), box.width * 0.42f / 162)
            for ((i, stack) in items.withIndex()) {
                val x = i % 9 * 18
                val y = i / 9 * 18
                g.at(left, top, size) {
                    g.fill(x, y, x + 18, y + 18, Theme.SLOT_LINE)
                    g.fill(x + 1, y + 1, x + 17, y + 17, Theme.SLOT)
                    g.renderItem(stack, x + 1, y + 1)
                    g.renderItemDecorations(Minecraft.getInstance().font, stack, x + 1, y + 1)
                    ClientFormulas.InInventories.inSlot(g, stack, x + 1, y + 1, 300f, OFF)
                }
                val found = ClientItemMarks.of(keyOf(stack.item)!!)
                val labelH = ClientItemMarks.labelH
                val under = found.tier != null && found.low == OFF
                if (ClientItemMarks.isMachine((stack.item as? BlockItem)?.block)) { mark(left, top, size, Box(x + 1, y + 1, 16, 16), "bright_icons") }
                if (found.text.isNotEmpty()) { mark(left, top, size, Box(x + 1, if (under) y + 1 + labelH else y + 1, 16, 6), "item_labels") }
                if (ClientFormulas.of(Stack.item(keyOf(stack.item), null, 1.0)).text.isNotEmpty()) {
                    mark(left, top, size, Box(x + 1, y + 1, 16, 6), "emi_formulas")
                }
                if (found.tier != null) {
                    val labelW = ceil(ClientGui.TierLabel.WIDTH * ClientItemMarks.scale).toInt()
                    mark(left, top, size, Box(x + 1, if (under) y + 1 else y + 17 - labelH, labelW, labelH), "item_label_size", "item_labels")
                }
                if (stack.count > 1) { mark(left, top, size, Box(x + 9, y + 10, 9, 8), "count_size") }
            }
            val mc = Minecraft.getInstance().font
            val slotsW = (162 * size).toInt()
            var underY = top + (36 * size).toInt() + 8
            for (lines in listOf(hatch, cable).filter { it.isNotEmpty() }) {
                val tip = Hanging(g, left, underY, slotsW, box.y + box.height - 6 - underY, size, lines, null, mc)
                mark(left, underY, tip.scale, Box(0, 0, tip.wide, 14 + (if (lines === cable) 10 else 0)), "outside_labels")
                underY += (tip.high * tip.scale).toInt() + 5
            }
            // As the real one: the card, or the line about Alt until that is held.
            var hint = OFF
            var card = OFF
            ClientRenderTooltips.Outside.add(benzene, { hint = ON }, { card = ON })
            val lines = bucket + if (hint == ON) listOf(ClientRenderTooltips.Hints.line(listOf("Alt"))) else listOf()
            val rightX = left + slotsW + 14
            val tip = Hanging(g, rightX, top, box.x + box.width - 10 - rightX, box.height - 16, size, lines, if (card == ON) Tip().about(benzene) else null, mc)
            mark(rightX, top, tip.scale, Box(0, 0, tip.wide, tip.high), "outside_card")
        }

        /** A tooltip hanging at x, y: ours in the board's [letters], the game's in its own. [most] times as large, or smaller to fit. */
        inner class Hanging(g: GuiGraphics, x: Int, y: Int, roomW: Int, roomH: Int, most: Float, lines: List<Component>, about: Tip?,
            letters: Font) {
            val textW = lines.maxOfOrNull { letters.width(it) } ?: 0
            val card = about?.let { Card(g, it, textW) }
            val wide = max(textW + 10, card?.w ?: 0)
            val textH = lines.size * 10 + 7
            val high = textH + (card?.h ?: 0)
            val scale = max(0.1f, minOf(most, roomW / wide.toFloat(), roomH / high.toFloat()))

            init {
                g.at(x, y, scale, 400f) {
                    g.fill(0, 0, wide, high, if (letters === font) Theme.PANEL else 0xFF140A1C.toInt())
                    g.renderOutline(0, 0, wide, high, if (letters === font) Theme.LINE else 0xFF3A1A78.toInt())
                    lines.forEachIndexed { i, line -> g.drawString(letters, line, 5, 4 + i * 10, if (i == 0) Theme.TEXT else Theme.MUTED, letters !== font) }
                    card?.draw(g, 0, textH)
                }
            }
        }
    }

    companion object {
        /** How wide the list is, with the samples beside it. */
        const val LIST_W = 326
        const val ROW_H = 18
        const val TRACK_W = 105
        /** What a sample's heading takes. */
        const val HEAD = 13
    }
}
