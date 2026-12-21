package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientDialogMachine.Companion.line
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.compat.CompatGregtechAddons.EnergyHatch
import com.gtceu.calcboard.compat.CompatGregtechAddons.Hatch.HatchType
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.hasWord
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.function.DoubleConsumer
import net.minecraft.ChatFormatting
import kotlin.math.max
import kotlin.math.min
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
/** The add-on parts of the machine settings dialog: installed add-ons tray, add-on catalog, custom add-on builder. */
object ClientDialogAddons {
    /** Placeholder cards that remove the rotor or reflector. */
    fun isResetCard(addon: CoreCatalogAddon) = "gtceu:rotor_standard" == addon.id || "gtceu:reflector_none" == addon.id

    fun resetRotor(node: CoreModelNode) {
        node.rotorEfficiency = 100
        node.rotorPower = 100
        node.rotorName = "Standard (100%)"
    }

    /** Name, mod-specific lines, and the description when the mod adds nothing. */
    fun baseTooltip(node: CoreModelNode, addon: CoreCatalogAddon, installed: Toggle): MutableList<Component> {
        val tooltip = mutableListOf<Component>(line(Theme.TEXT, addon.getName()))
        CoreMods.getAdapterForNode(node).buildAddonTooltip(node, addon, installed, tooltip)
        if (tooltip.size <= 1) addon.getDescription().split("\n").filter { it.isNotEmpty() }.mapTo(tooltip) { line(Theme.MUTED, it) }
        return tooltip
    }

    fun renderItem(k: Kit, stack: ItemStack?, x: Int, y: Int) { if (!blank(stack)) k.g.renderItem(stack, x, y) }
    /** The text, cut with dots at the end when it is wider than maxW. */
    fun ellipsize(font: Font, text: String?, maxW: Int): String = if (font.width(text) > maxW) font.plainSubstrByWidth(text, max(16, maxW - font.width("..."))) + "..." else text.orEmpty()
    /** Parts the header picks (coils, reflectors): the boxes and the catalog leave them out. */
    val ROW_CATEGORIES = setOf(Category.COIL, Category.REFLECTOR)
    /** Parts that have their own boxes on a multiblock, so the catalog leaves them out there too. */
    val BOX_CATEGORIES = setOf(Category.ENERGY_HATCH, Category.HATCH_BUS, Category.MAINTENANCE, Category.PARALLEL)
    /** Room for a tier label at the start of a row or box; it stays empty when there is no tier. */
    const val TIER_W = 34
    /** Room for a row's name on the left. */
    const val LABEL_W = 60
    /** Catalog card size: two lines, the icon on the left. */
    const val CARD_H = 34
    const val CARD_MIN_W = 150

    /** The recipe as icons, what goes in, an arrow, what comes out, at most max of each; tip gets the names of what is under the mouse. Returns where it ends. */
    fun drawRecipe(k: Kit, node: CoreModelNode, x: Int, y: Int, max: Int, tip: (List<Component>) -> Unit): Int {
        val middle = drawStacks(k, node.inputs, x, y, max, tip)
        k.text("→", middle + 2, y + 4, Theme.MUTED)
        return drawStacks(k, node.outputs, middle + 12, y, max, tip)
    }

    /** Item and fluid icons side by side, then "+2" when there are more than max. */
    fun drawStacks(k: Kit, stacks: List<CoreModelRecipe.Stack>, x: Int, y: Int, max: Int, tip: (List<Component>) -> Unit): Int {
        var cx = x
        for (s in stacks.take(max)) {
            ClientRender.Ingredients.render(k.g, s, cx, y)
            if (k.hover(cx, y, 16, 16)) tip(listOf(line(Theme.TEXT, s.displayName)))
            cx += 17
        }
        if (stacks.size <= max) return cx
        val more = "+${stacks.size - max}"
        if (k.hover(cx, y, k.font.width(more), 16)) tip(stacks.drop(max).map { line(Theme.TEXT, it.displayName) })
        return k.text(more, cx + 1, y + 4, Theme.MUTED) + 2
    }

    // ---- Parts of a multiblock ----
    /** The tier word in an add-on's id ("gtceu:hv_muffler_hatch" is HV), or null. */
    fun tierOf(addon: CoreCatalogAddon) = Voltage.entries.lastOrNull { hasWord(lower(addon.id.substringAfter(':')), lower(it.name)) }
    /** The id without its tier word: the same for every tier of one part. */
    fun groupKey(addon: CoreCatalogAddon) = lower(addon.id).split('_', ':').filter { w -> Voltage.entries.none { lower(it.name) == w } }.joinToString("_")
    /** The name without colour codes and without its tier word, which the tier label shows. */
    fun plainName(addon: CoreCatalogAddon) = ChatFormatting.stripFormatting(addon.getName()).orEmpty().let { n -> tierOf(addon)?.let { n.replace(Regex("^${it.name} | ${it.name}$", RegexOption.IGNORE_CASE), "") } ?: n }

    enum class Column { INPUT, MACHINE, OUTPUT }
    /** What a part of a multiblock is for, and the column its box is in. */
    enum class Slot(val column: Column) {
        ITEM_IN(Column.INPUT), FLUID_IN(Column.INPUT), ENERGY(Column.MACHINE), MAINTENANCE(Column.MACHINE), MUFFLER(Column.MACHINE), PARALLEL(Column.MACHINE), ITEM_OUT(Column.OUTPUT), FLUID_OUT(Column.OUTPUT);
        fun label() = text("gui.gtcalcboard.parts.slot." + lower(name))
    }

    /** The slot an add-on fills, or null for coils, rotors, traits and the like. Parts for items and fluids at once count as buses. */
    fun slotOf(addon: CoreCatalogAddon) = when (addon.category) {
        Category.ENERGY_HATCH -> Slot.ENERGY
        Category.PARALLEL -> Slot.PARALLEL
        Category.MAINTENANCE -> if (CompatGregtechMachines.Muffler.isMufflerAddon(addon)) Slot.MUFFLER else Slot.MAINTENANCE
        Category.HATCH_BUS -> when (CompatGregtechAddons.Compatibility.resolveHatchType(addon)) {
            HatchType.FLUID_INPUT -> Slot.FLUID_IN
            HatchType.FLUID_OUTPUT -> Slot.FLUID_OUT
            HatchType.ITEM_OUTPUT, HatchType.DUAL_OUTPUT -> Slot.ITEM_OUT
            else -> Slot.ITEM_IN
        }
        else -> null
    }

    /** A multiblock's own parts as boxes in three columns: what goes in, the machine's own, what comes out. A box's tier label changes its tier, the box itself what kind of part it is. */
    class Parts(val dialog: ClientDialogMachine) {
        /** AUTO parts were not picked: the parts list counts them because the machine needs them. */
        enum class Origin { CHOSEN, AUTO }
        /** One box. at is the add-on's place in node.addons, or -1 for an AUTO part. */
        class Box(val addon: CoreCatalogAddon, val slot: Slot?, val origin: Origin, val at: Int) {
            /** The recipe's items and fluids that go through it, for a bus or hatch. */
            var carries: List<CoreModelRecipe.Stack> = listOf()
        }
        enum class Pick { TIER, KIND }
        /** The open pop-over: what it changes and where it is. */
        class Picker(val box: Box, val slot: Slot, val pick: Pick, val x: Int, val y: Int) { val scroll = ClientDialog.Scroll() }

        val scroll = ClientDialog.Scroll()
        var picker: Picker? = null
        var optionsCache: Map<Slot, List<CoreCatalogAddon>>? = null
        var boxesCache: List<Box>? = null
        /** How many structures were known when the boxes were made: they load in the background. */
        var structures = 0
        fun invalidate() {
            optionsCache = null
            boxesCache = null
        }

        /** Every part that fits this machine by slot, the plainest kind first, then by tier. */
        fun options(node: CoreModelNode): Map<Slot, List<CoreCatalogAddon>> = optionsCache ?: CoreCatalogAddon.Catalog.getInstance().getAllAddons().filter { slotOf(it) != null && it.isCompatibleWith(node) }.sortedWith(compareBy<CoreCatalogAddon>({ (it as? CompatGregtechAddons.Hatch)?.isME == Toggle.ON }, { (it as? CompatGregtechAddons.Hatch)?.hatchType }, { (it as? EnergyHatch)?.kind }, { (it as? EnergyHatch)?.amperage }, { groupKey(it).length }, { groupKey(it) }, { tierOf(it) })).groupBy { slotOf(it)!! }.also { optionsCache = it }
        fun shows(node: CoreModelNode) = node.isMultiblock && options(node).isNotEmpty()

        /** The chosen parts, then the ones the parts list adds by itself; each bus and hatch is given the recipe's items or fluids it has room for. */
        fun boxes(node: CoreModelNode): List<Box> {
            val known = CoreCatalogParts.Structures.STRUCTURES.size
            boxesCache?.let { if (structures == known) return it }
            structures = known
            val chosen = node.addons.withIndex().filter { it.value.category !in ROW_CATEGORIES }.map { (i, a) -> Box(a, slotOf(a), Origin.CHOSEN, i) }
            val auto = ArrayList<Box>()
            for (part in CoreMods.getAdapterForNode(node).resolveStructureParts(node, Toggle.OFF, CoreCatalogParts.HatchTierMode.MATCH_MACHINE)) {
                val addon = options(node).values.firstNotNullOfOrNull { list -> list.firstOrNull { it.itemIcon == part.itemId } } ?: continue
                val slot = slotOf(addon)
                // A missing energy hatch stops the machine, so it is not shown as if it were there
                if (slot == Slot.ENERGY && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node)) continue
                repeat(part.amount - node.addons.count { it.itemIcon == part.itemId }) { auto.add(Box(addon, slot, Origin.AUTO, -1)) }
            }
            val all = (chosen + auto).sortedBy { it.slot?.ordinal ?: Slot.PARALLEL.ordinal }
            val left = CompatGregtechParts.IoKind.entries.associateWith { kind -> (if (kind.idSuffix.startsWith("_input")) node.inputs else node.outputs).filter { if (kind.isBus) it.isItem else it.isFluid }.toMutableList() }
            for (box in all) {
                val hatch = box.addon as? CompatGregtechAddons.Hatch ?: continue
                box.carries = CompatGregtechParts.IoKind.of(hatch.hatchType).flatMap { kind -> left.getValue(kind).let { l -> l.take(hatch.slotCapacity).also { repeat(it.size) { l.removeAt(0) } } } }
            }
            return all.also { boxesCache = it }
        }

        /** Whether one more part can be added to that slot. While the parts list fills it by itself, those boxes are changed instead. */
        fun canAdd(node: CoreModelNode, slot: Slot): Boolean {
            val there = boxes(node).filter { it.slot == slot }
            return options(node)[slot] != null && when (slot) {
                Slot.ENERGY -> there.size < CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node)
                Slot.MAINTENANCE, Slot.MUFFLER, Slot.PARALLEL -> there.isEmpty()
                else -> there.none { it.origin == Origin.AUTO } && CoreMods.getAdapterForNode(node).canInstallAddon(node, options(node).getValue(slot)[0])
            }
        }

        /** The variant whose tier is nearest. */
        fun nearest(variants: List<CoreCatalogAddon>, tier: Voltage?) = variants.minBy { Math.abs((tierOf(it) ?: return@minBy 0).ordinal - (tier?.ordinal ?: 0)) }
        /** Every tier of the same kind of part. */
        fun variants(node: CoreModelNode, slot: Slot, addon: CoreCatalogAddon) = groupKey(addon).let { key -> options(node)[slot].orEmpty().filter { groupKey(it) == key } }

        /** One more part: the same as the last one there, else the plainest kind at the machine's tier. */
        fun add(node: CoreModelNode, slot: Slot) {
            val list = options(node).getValue(slot)
            CoreMods.getAdapterForNode(node).handleInstallAddon(node, node.addons.lastOrNull { slotOf(it) == slot } ?: nearest(variants(node, slot, list[0]), node.targetTier), Toggle.OFF)
        }

        /** Puts addon where the box is: a chosen part is replaced in its place, an AUTO one becomes chosen. */
        fun change(node: CoreModelNode, box: Box, addon: CoreCatalogAddon) {
            val adapter = CoreMods.getAdapterForNode(node)
            if (box.at >= 0) adapter.handleUninstallAddon(node, box.addon)
            adapter.handleInstallAddon(node, addon, Toggle.OFF)
            if (box.at >= 0 && box.at < node.addons.size) node.addons.add(box.at, node.addons.removeAt(node.addons.size - 1))
        }

        /** One tier up or down among the tiers that part has. */
        fun step(node: CoreModelNode, box: Box, by: Int) {
            val list = variants(node, box.slot ?: return, box.addon)
            val next = list.getOrNull(list.indexOf(box.addon) + by) ?: return
            change(node, box, next)
            dialog.changed()
        }

        fun draw(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int, h: Int) {
            val cw = (w - 6 - 2 * GAP) / 3
            k.area(scroll, x, y, w, h, BOX_H + 4) { top -> Column.entries.maxOf { drawColumn(k, node, it, x + it.ordinal * (cw + GAP), top, cw) } }
        }

        /** The column's name, its boxes, then a + row for each part that can be added. Returns where it ends. */
        fun drawColumn(k: Kit, node: CoreModelNode, column: Column, x: Int, y: Int, w: Int): Int {
            k.text(text("gui.gtcalcboard.parts.column." + lower(column.name)), x, y + 2, Theme.MUTED)
            var cy = y + 14
            for (box in boxes(node)) {
                if ((box.slot?.column ?: Column.MACHINE) != column) continue
                drawBox(k, node, box, x, cy, w)
                cy += BOX_H + 4
            }
            for (slot in Slot.entries) {
                if (slot.column != column || !canAdd(node, slot)) continue
                val missing = slot == Slot.ENERGY && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node) && !CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node)
                val hover = k.hit(x, cy, w, 18) { add(node, slot) }
                k.box(x, cy, w, 18, if (hover) Theme.CARD_LINE else Theme.SLOT, if (missing) Theme.OUTPUT else if (hover) Theme.HOVER_LINE else Theme.LINE)
                k.text(k.fit("+ " + slot.label() + if (missing) " (" + text("gui.gtcalcboard.parts.needed") + ")" else "", w - 12), x + 6, cy + 5, if (missing) Theme.OUTPUT else if (hover) Theme.TEXT else Theme.MUTED)
                cy += 21
            }
            return cy
        }

        fun drawBox(k: Kit, node: CoreModelNode, box: Box, x: Int, y: Int, w: Int) {
            val auto = box.origin == Origin.AUTO
            val slot = box.slot
            val hover = k.hit(x, y, w, BOX_H) { if (slot == null) dialog.setSelectedCategory(box.addon.category) else picker = Picker(box, slot, Pick.KIND, x, y + BOX_H) }
            k.box(x, y, w, BOX_H, if (hover) Theme.CARD_LINE else if (auto) Theme.SLOT else Theme.CARD, if (hover) Theme.HOVER_LINE else if (auto) Theme.LINE else Theme.CARD_LINE)
            val left = x + TIER_W
            val nameX = left + 22
            val tier = tierOf(box.addon)
            var onTier = false
            if (tier != null) {
                val tw = ClientGui.TierLabel.width(tier) + 4
                onTier = slot != null && k.hit(x + 4, y + 16, tw, 14) { picker = Picker(box, slot, Pick.TIER, x, y + 32) }
                if (onTier) {
                    k.g.renderOutline(x + 4, y + 16, tw, 14, Theme.HOVER_LINE)
                    dialog.wheel = DoubleConsumer { delta -> step(node, box, if (delta > 0) 1 else -1) }
                }
                ClientGui.TierLabel.draw(k.g, tier, x + 6, y + 18)
            }
            renderItem(k, box.addon.renderItemStack, left, y + 15)
            k.text(k.fit(plainName(box.addon), x + w - (if (auto) k.font.width(text("gui.gtcalcboard.parts.auto")) + 9 else 19) - nameX), nameX, y + 5, if (auto) Theme.MUTED else Theme.TEXT)
            k.text(k.fit(effect(node, box.addon), x + w - 6 - nameX), nameX, y + 16, Theme.MUTED)
            var carried: List<Component>? = null
            if (box.carries.isNotEmpty()) {
                val end = drawStacks(k, box.carries, nameX, y + 27, 5) { carried = it }
                if (box.carries.size == 1) k.text(k.fit(box.carries[0].displayName, x + w - 6 - end), end + 2, y + 32, Theme.FAINT)
            }
            else if (box.addon is CompatGregtechAddons.Hatch) { k.text(k.fit(text("gui.gtcalcboard.parts.spare"), x + w - 6 - nameX), nameX, y + 32, Theme.FAINT) }
            var onRemove = false
            if (auto) { k.textRight(text("gui.gtcalcboard.parts.auto"), x + w - 5, y + 6, Theme.FAINT) }
            else { onRemove = k.closeBox(x + w - 16, y + 2) { dialog.activeAddonsView.remove(node, box.addon) } }
            if (!hover) return
            dialog.deferredTooltip = when {
                onRemove -> listOf(line(Theme.TEXT, text("gui.gtcalcboard.parts.remove")))
                onTier -> listOf(line(Theme.TEXT, text("gui.gtcalcboard.parts.tier_tip")), line(Theme.MUTED, text("gui.gtcalcboard.parts.tier_wheel")))
                else -> baseTooltip(node, box.addon, Toggle.ON).apply {
                    carried?.let { addAll(it) }
                    if (auto) add(line(Theme.MUTED, text("gui.gtcalcboard.parts.auto_tip")))
                    add(line(Theme.POWER, text(if (slot == null) "gui.gtcalcboard.parts.open_tip" else "gui.gtcalcboard.parts.kind_tip")))
                    ClientDialogMachine.addDebugInfo(this, box.addon)
                }
            }
        }

        /** What the part does, in a few letters: amps for an energy hatch, room for a bus or hatch, else its badge. */
        fun effect(node: CoreModelNode, addon: CoreCatalogAddon) = when (addon) {
            is EnergyHatch -> "${addon.amperage}A · " + fmt("%,d EU/t", addon.tier.voltage * addon.amperage)
            is CompatGregtechAddons.Hatch -> if (addon.isME == Toggle.ON) "ME" else text("gui.gtcalcboard.parts.room", addon.slotCapacity)
            else -> ClientDialogMachine.addonBadge(node, addon).takeIf { it != text("gui.gtcalcboard.addon.subtitle.default") }.orEmpty()
        }

        /** The open pop-over, over everything else: only it can be clicked or scrolled, and a click beside it closes it. */
        fun drawPicker(k: Kit, node: CoreModelNode, frame: ClientDialogMachine.Frame) {
            val p = picker ?: return
            k.hits.clear()
            k.scrolls.clear()
            k.hit(-10000, -10000, 30000, 30000) { picker = null }
            val kinds = options(node)[p.slot].orEmpty().distinctBy { groupKey(it) }
            val tiers = variants(node, p.slot, p.box.addon).mapNotNull { tierOf(it) }
            val w = if (p.pick == Pick.TIER) 180 else 280
            val foot = if (p.pick == Pick.KIND && p.box.origin == Origin.CHOSEN) 20 else 0
            val h = 22 + foot + if (p.pick == Pick.TIER) (tiers.size + 3) / 4 * 20 else min(kinds.size * KIND_H + 2, 194) + 4
            val x = min(p.x, frame.x + frame.w - w - 8)
            val y = min(p.y, frame.y + frame.h - h - 8)
            k.g.pose().pushPose()
            k.g.pose().translate(0f, 0f, 200f)
            k.panel(x, y, w, h)
            // A press on the pop-over itself does nothing
            k.hit(x, y, w, h) {}
            k.text(k.fit(if (p.pick == Pick.TIER) plainName(p.box.addon) else p.slot.label(), w - 12), x + 6, y + 7, Theme.TEXT)
            if (p.pick == Pick.TIER) { ClientDialogDetails.Sections.tierGrid(k, tiers, x + 6, y + 22, w - 12, tierOf(p.box.addon)) { t -> pick(node, p, variants(node, p.slot, p.box.addon).first { tierOf(it) == t }) } }
            else {
                k.list(p.scroll, kinds, x + 4, y + 20, w - 8, h - 24 - foot, KIND_H) { kind, _, rx, ry, rw ->
                    val addon = nearest(variants(node, p.slot, kind), tierOf(p.box.addon) ?: node.targetTier)
                    val current = groupKey(kind) == groupKey(p.box.addon)
                    val hover = k.row(rx, ry, rw, KIND_H, if (current) Toggle.ON else Toggle.OFF) { pick(node, p, addon) }
                    tierOf(addon)?.let { ClientGui.TierLabel.draw(k.g, it, rx + 5, ry + 6) }
                    renderItem(k, addon.renderItemStack, rx + TIER_W, ry + 3)
                    val right = k.textRight(if (addon is EnergyHatch) "${addon.amperage}A" else effect(node, addon), rx + rw - 5, ry + 7, Theme.MUTED) - 5
                    k.text(k.fit(plainName(addon), right - rx - TIER_W - 22), rx + TIER_W + 22, ry + 7, if (current) Theme.POWER else if (hover) Theme.TEXT else Theme.MUTED)
                    if (hover) dialog.deferredTooltip = baseTooltip(node, addon, Toggle.OFF)
                }
                if (foot > 0) {
                    k.button(text("gui.gtcalcboard.config.remove"), x + 4, y + h - 20, w - 8, 16, Kit.Style.DANGER) {
                        picker = null
                        dialog.activeAddonsView.remove(node, p.box.addon)
                    }
                }
            }
            k.g.pose().popPose()
        }

        fun pick(node: CoreModelNode, p: Picker, addon: CoreCatalogAddon) {
            picker = null
            change(node, p.box, addon)
        }

        companion object {
            const val BOX_H = 46
            const val GAP = 6
            const val KIND_H = 22
        }
    }

    // ---- Installed add-ons ----
    /** One chip per installed add-on, on machines without part boxes; a click takes it out. */
    class ActiveAddons(val dialog: ClientDialogMachine) {
        var scrollOffset = 0
        fun resetScroll() { scrollOffset = 0 }

        fun draw(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
            val active = node.addons.filter { it.category !in ROW_CATEGORIES }
            val label = text("gui.gtcalcboard.config.installed", active.size)
            k.text(label, x, y + 9, Theme.MUTED)
            val left = x + max(LABEL_W, k.font.width(label) + 8)
            if (active.isEmpty()) {
                k.text(text("gui.gtcalcboard.config.no_addons_installed"), left, y + 9, Theme.FAINT)
                return
            }
            val right = x + w - 66
            k.button(text("gui.gtcalcboard.config.clear_all"), right + 6, y + 6, 60, 14, Kit.Style.DANGER) { clearAll(node) }
            val plain = text("gui.gtcalcboard.addon.subtitle.default")
            val chips = active.map { a -> Pair(ellipsize(k.font, a.getName(), 130), ClientDialogMachine.addonBadge(node, a).takeIf { it != plain }.orEmpty()) }
            val widths = chips.map { (name, badge) -> 34 + k.font.width(name) + (if (badge.isEmpty()) 0 else k.font.width(badge) + 6) }
            val arrows = widths.sum() + 4 * widths.size > right - left
            if (!arrows) scrollOffset = 0
            scrollOffset = clamp(scrollOffset, 0, active.size - 1)
            if (k.hover(left, y, right - left, 26)) dialog.wheel = DoubleConsumer { delta -> scrollOffset = clamp(scrollOffset - Math.signum(delta).toInt(), 0, active.size - 1) }
            var cx = left
            val end = if (arrows) right - 16 else right
            if (arrows) {
                k.button("◀", left, y + 3, 12, 20, if (scrollOffset > 0) Runnable { scrollOffset-- } else null)
                cx += 16
            }
            var i = scrollOffset
            while (i < active.size && cx + widths[i] <= end) {
                val addon = active[i]
                val (name, badge) = chips[i]
                val cw = widths[i]
                val hover = k.hit(cx, y + 3, cw, 20) { remove(node, addon) }
                k.box(cx, y + 3, cw, 20, if (hover) Theme.CARD_LINE else Theme.CARD, if (hover) Theme.PROBLEM else Theme.CARD_LINE)
                renderItem(k, addon.renderItemStack, cx + 2, y + 5)
                val nx = k.text(name, cx + 20, y + 9, Theme.TEXT)
                if (badge.isNotEmpty()) k.text(badge, nx + 6, y + 9, Theme.MUTED)
                k.text("✕", cx + cw - 10, y + 9, if (hover) Theme.PROBLEM else Theme.FAINT)
                if (hover) {
                    dialog.deferredTooltip = baseTooltip(node, addon, Toggle.ON).apply {
                        add(line(Theme.PROBLEM, text("gui.gtcalcboard.addon.click_remove")))
                        ClientDialogMachine.addDebugInfo(this, addon)
                    }
                }
                cx += cw + 4
                i++
            }
            if (arrows) k.button("▶", right - 12, y + 3, 12, 20, if (i < active.size) Runnable { scrollOffset++ } else null)
        }

        fun clearAll(node: CoreModelNode) {
            val adapter = CoreMods.getAdapterForNode(node)
            for (a in node.addons.filter { it.category !in ROW_CATEGORIES }) adapter.handleUninstallAddon(node, a)
            if (CompatStarTech.Threading.hasThreading(node)) {
                CompatStarTech.Threading.getThreadingConfig(node).helixCounts.clear()
                CompatStarTech.Threading.getThreadingConfig(node).reset()
            }
            node.addons.removeIf { it.category !in ROW_CATEGORIES }
            resetRotor(node)
            if (node.isGenerator) node.autoCalculateTurbineParallel()
            scrollOffset = 0
        }

        fun remove(node: CoreModelNode, addon: CoreCatalogAddon) {
            CoreMods.getAdapterForNode(node).handleUninstallAddon(node, addon)
            if (addon.category == Category.ROTOR) {
                resetRotor(node)
                node.parallel = 1
            }
        }
    }

    // ---- Catalog cards ----
    /** One catalog card: the name (without its tier word, which the tier label shows), the tier label and a short effect. */
    class CardData(val addon: CoreCatalogAddon, val name: String, val tier: Voltage?, val badge: String, val installed: Toggle, val count: Int, val thermalFull: Toggle)

    fun buildCardData(font: Font, node: CoreModelNode, addon: CoreCatalogAddon, w: Int): CardData {
        val count = node.addons.count { it.id == addon.id }
        // A reset card counts as installed while no add-on of its kind is
        val installed = if (isResetCard(addon)) node.addons.none { it.category == (if ("gtceu:rotor_standard" == addon.id) Category.ROTOR else Category.REFLECTOR) } else count > 0
        val thermalFull = addon.category == Category.THERMAL_AUGMENT && !addon.isThermalUpgradeKit && node.addons.count { it.category == Category.THERMAL_AUGMENT && !it.isThermalUpgradeKit } >= 3
        val tier = tierOf(addon)
        val badge = ClientDialogMachine.addonBadge(node, addon).takeIf { it != text("gui.gtcalcboard.addon.subtitle.default") && it != "⚡" + tier?.name }.orEmpty()
        return CardData(addon, ellipsize(font, plainName(addon), w - 38), tier, ellipsize(font, badge, w - 28 - (tier?.let { ClientGui.TierLabel.width(it) + 4 } ?: 0)), if (installed) Toggle.ON else Toggle.OFF, count, if (thermalFull) Toggle.ON else Toggle.OFF)
    }

    fun renderCard(k: Kit, card: CardData, x: Int, y: Int, w: Int, hover: Toggle) {
        val right = x + w - 4
        renderItem(k, card.addon.renderItemStack, x + 4, y + 9)
        k.text(card.name, x + 24, y + 6, if (card.installed == Toggle.ON) Theme.POWER else if (card.thermalFull == Toggle.ON) Theme.FAINT else Theme.TEXT)
        val bx = if (card.tier == null) x + 24 else x + 28 + ClientGui.TierLabel.draw(k.g, card.tier, x + 24, y + 19)
        k.text(card.badge, bx, y + 20, Theme.MUTED)
        if (card.installed == Toggle.ON) { k.textRight(if (hover == Toggle.ON) "✕" else if (card.count > 1) "${card.count}x" else "✔", right, y + 6, if (hover == Toggle.ON) Theme.PROBLEM else Theme.POWER) }
        else if (card.thermalFull == Toggle.ON) { k.textRight("3/3", right, y + 6, Theme.FAINT) }
        else { k.textRight("+", right, y + 6, if (hover == Toggle.ON) Theme.POWER else Theme.MUTED) }
    }

    fun catalogTooltip(node: CoreModelNode, addon: CoreCatalogAddon): List<Component> {
        val tooltip = baseTooltip(node, addon, Toggle.OFF)
        if (!addon.isThermalUpgradeKit) {
            val installed = !isResetCard(addon) && CoreMods.getAdapterForNode(node).isAddonInstalled(node, addon)
            tooltip.add(if (installed) line(Theme.PROBLEM, text("gui.gtcalcboard.addon.click_remove")) else line(Theme.POWER, text("gui.gtcalcboard.addon.click_install")))
        }
        ClientDialogMachine.addDebugInfo(tooltip, addon)
        return tooltip
    }

    /** Left click installs (or toggles), right click removes one. */
    fun handleCardClick(node: CoreModelNode, addon: CoreCatalogAddon, button: Int) {
        val adapter = CoreMods.getAdapterForNode(node)
        val cat = addon.category
        if (button != 1 && (cat == Category.MAGNET || cat == Category.THREADING || cat == Category.THERMAL_AUGMENT || !adapter.isAddonInstalled(node, addon))) adapter.handleInstallAddon(node, addon, if (Screen.hasShiftDown()) Toggle.ON else Toggle.OFF)
        else adapter.handleUninstallAddon(node, addon)
    }

    // ---- Catalog order ----
    fun categorySpecificKey(a: CoreCatalogAddon) = when {
        a.category == Category.REFLECTOR -> (a as? CompatGregtechAddons.Reflector)?.reflectorTier ?: 0
        a.category == Category.COIL -> (a as? CompatGregtechAddons.Coil)?.coilTemperature ?: 0
        a is CompatGregtechAddons.Hatch -> a.tier.ordinal
        a is CompatGregtechAddons.EnergyHatch -> a.tier.ordinal
        else -> -1
    }

    // ---- Category chips ----
    /** Parts (or All), the categories this machine can use, then Structure, Recipe Override and Custom. boxes is ON when its parts are boxes on the Parts tab. */
    fun categoriesForFilter(node: CoreModelNode, boxes: Toggle): List<Category?> {
        val adapter = CoreMods.getAdapterForNode(node)
        val activeCategories = HashSet<Category>()
        for (r in adapter.getResetAddonCards(node)) { if (adapter.isAddonCompatible(node, r)) activeCategories.add(r.category) }
        for (a in CoreCatalogAddon.Catalog.getInstance().getAllAddons()) { if (a.isCompatibleWith(node)) activeCategories.add(a.category) }
        val list = arrayListOf<Category?>(null)
        for (cat in CoreCatalogAddon.getRelevantCategories(node)) {
            if (cat == Category.CUSTOM || cat == Category.MANUAL_OVERRIDE || cat == Category.STRUCTURE || cat in ROW_CATEGORIES || (boxes == Toggle.ON && cat in BOX_CATEGORIES) || list.contains(cat)) continue
            if (cat == Category.THREADING || cat == Category.MCF_MODULE || cat == Category.BACTERIA_STATS || (cat == Category.HEATER && CompatCreate.Properties.isCreateBoiler(node)) || activeCategories.contains(cat)) { list.add(cat) }
        }
        if (node.isMultiblock && CompatGregtechMultiblocks.Patterns.layout(node.machineIcon) != null) list.add(Category.STRUCTURE)
        list.add(Category.MANUAL_OVERRIDE)
        list.add(Category.CUSTOM)
        return list
    }

    fun inCategory(addon: CoreCatalogAddon, sel: Category?, rel: List<Category?>?) = if (sel != null) addon.category == sel else (rel == null || rel.contains(addon.category))

    // ---- Add-on catalog view ----
    /** Searchable add-on catalog: a scrolling grid of cards. */
    class CatalogView(val dialog: ClientDialogMachine) {
        val scroll = ClientDialog.Scroll()
        var cachedFilteredCatalog: List<CoreCatalogAddon>? = null
        var cachedFilterCategories: List<Category?>? = null
        val searchBox = EditBox(Minecraft.getInstance().font, 0, 0, 160, 14, Component.translatable("gui.gtcalcboard.config.search_hint")).apply {
            setMaxLength(256)
            setHint(line(Theme.FAINT, text("gui.gtcalcboard.config.search_hint")))
            setResponder {
                scroll.toTop()
                invalidateCache()
            }
        }

        fun init() {
            searchBox.value = ""
            searchBox.isFocused = false
            scroll.toTop()
            invalidateCache()
        }

        fun invalidateCache() {
            cachedFilteredCatalog = null
            cachedFilterCategories = null
            dialog.partsView.invalidate()
        }

        fun categories(node: CoreModelNode) = cachedFilterCategories ?: categoriesForFilter(node, if (dialog.partsView.shows(node)) Toggle.ON else Toggle.OFF).also { cachedFilterCategories = it }

        fun getFilteredCatalog(node: CoreModelNode): List<CoreCatalogAddon> {
            cachedFilteredCatalog?.let { return it }
            val q = searchBox.value.lowercase().trim()
            val qClean = q.replace('_', ' ').trim()
            val qUnder = q.replace(' ', '_').trim()
            val sel = dialog.selectedCategory
            val rel = if (sel == null) CoreCatalogAddon.getRelevantCategories(node) else null
            val filtered = ArrayList<CoreCatalogAddon>()
            val adapter = CoreMods.getAdapterForNode(node)
            val resetBtnText = text("gui.gtcalcboard.rotor.reset_btn").lowercase()
            for (resetCard in adapter.getResetAddonCards(node)) {
                if (!adapter.isAddonCompatible(node, resetCard) || !inCategory(resetCard, sel, rel)) continue
                if (q.isEmpty() || resetCard.getName().lowercase().contains(q) || "reset".contains(q) || "standard".contains(q) || resetBtnText.contains(q) || "none".contains(q)) { filtered.add(resetCard) }
            }
            val matches = { s: String? -> s != null && (s.lowercase().contains(q) || s.lowercase().contains(qClean) || s.lowercase().contains(qUnder)) }
            for (addon in CoreCatalogAddon.Catalog.getInstance().getAllAddons()) {
                if (addon.category in ROW_CATEGORIES || !inCategory(addon, sel, rel) || !addon.isCompatibleWith(node)) continue
                if (q.isEmpty() || matches(addon.getName()) || matches(addon.getDescription()) || matches(addon.id)) filtered.add(addon)
            }
            // Reset cards first, then by category priority, tier or temperature, parallel, name and id
            filtered.sortWith(compareBy<CoreCatalogAddon> { !isResetCard(it) }.thenByDescending { it.category.priority }.thenBy { it.category.id }.thenBy { categorySpecificKey(it) }.thenBy { it.parallelMultiplier }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.getName() }.thenBy { it.id })
            return filtered.also { cachedFilteredCatalog = it }
        }

        fun draw(k: Kit, node: CoreModelNode, startX: Int, startY: Int, width: Int, height: Int) {
            if (!node.hasMultiblockOption() && !CoreMods.getAdapterForNode(node).supportsAddons(node)) {
                k.textCenter(text("gui.gtcalcboard.config.singleblock_no_addons"), startX + width / 2, startY + 12, Theme.MUTED)
                k.textCenter(text("gui.gtcalcboard.config.singleblock_custom_hint"), startX + width / 2, startY + 28, Theme.FAINT)
                return
            }
            val filtered = getFilteredCatalog(node)
            val searchW = width - 4 - 110
            dialog.place(searchBox, startX + 2, startY, searchW)
            // setValue runs the responder, which scrolls back to the top
            if (searchBox.value.isNotEmpty()) k.closeBox(startX + searchW - 13, startY) { searchBox.value = "" }
            renderScanStatus(k, startX + width - 2, startY)
            if (filtered.isEmpty()) {
                renderEmptyCatalog(k, node, startX, width, startY + height / 2, startY + 18)
                return
            }
            val cols = max(2, (width - 10) / CARD_MIN_W)
            val cardW = (width - 10 - (cols - 1) * 4) / cols
            k.list(scroll, filtered.chunked(cols), startX, startY + 18, width, height - 18, CARD_H + 4) { row, _, rx, ry, _ ->
                for ((i, addon) in row.withIndex()) {
                    val bx = rx + 2 + i * (cardW + 4)
                    val card = buildCardData(k.font, node, addon, cardW)
                    val hover = k.hit(bx, ry + 2, cardW, CARD_H) { handleCardClick(node, addon, dialog.button) }
                    k.box(bx, ry + 2, cardW, CARD_H, if (hover) Theme.CARD_LINE else if (card.installed == Toggle.ON) Theme.CARD else Theme.SLOT, if (card.installed == Toggle.ON) (if (hover) Theme.PROBLEM else Theme.SELECTED) else if (hover) Theme.HOVER_LINE else Theme.SLOT_LINE)
                    renderCard(k, card, bx, ry + 2, cardW, if (hover) Toggle.ON else Toggle.OFF)
                    if (hover) dialog.deferredTooltip = catalogTooltip(node, addon)
                }
            }
        }

        /** How far the background scan for add-ons is. */
        fun renderScanStatus(k: Kit, right: Int, y: Int) {
            val catalog = CoreCatalogAddon.Catalog.getInstance()
            if (catalog.scan == CoreCatalogAddon.Catalog.Scan.NONE) return
            val running = catalog.scan == CoreCatalogAddon.Catalog.Scan.RUNNING
            val pct = Math.round(catalog.exhaustiveProgress * 100.0).toInt()
            val label = if (running) text("gui.gtcalcboard.catalog.deep_scan_running", pct) else text("gui.gtcalcboard.catalog.deep_scan_complete")
            k.textRight(label, right, y + 3, if (running) Theme.TEXT else Theme.FAINT)
            if (k.hover(right - k.font.width(label), y, k.font.width(label), 14)) { dialog.deferredTooltip = listOf(line(Theme.TEXT, text("gui.gtcalcboard.catalog.deep_scan_tooltip_title")), line(Theme.MUTED, text("gui.gtcalcboard.catalog.deep_scan_tooltip_track1")), line(Theme.MUTED, if (running) text("gui.gtcalcboard.catalog.deep_scan_tooltip_track2_running", pct) else text("gui.gtcalcboard.catalog.deep_scan_tooltip_track2_complete"))) }
        }

        /** Loading bar while the catalog is still being built, otherwise a "no results" line. */
        fun renderEmptyCatalog(k: Kit, node: CoreModelNode, startX: Int, width: Int, centerY: Int, gridStartY: Int) {
            val catalog = CoreCatalogAddon.Catalog.getInstance()
            val midX = startX + width / 2
            if (catalog.getAllAddons().isEmpty() && catalog.isFastLoaded == Toggle.OFF) {
                if (!catalog.isLoading) catalog.preloadAsync()
                val prog = catalog.exhaustiveProgress
                k.textCenter(text("gui.gtcalcboard.loading_addons") + " (" + (prog * 100.0).toInt() + "%)", midX, centerY - 14, Theme.TEXT)
                val barW = min(220, width - 40)
                val barX = midX - barW / 2
                val barY = centerY + 2
                k.box(barX, barY, barW, 6, Theme.SLOT, Theme.LINE)
                k.g.fill(barX + 1, barY + 1, barX + (barW * max(0.05f, prog.toFloat())).toInt() - 1, barY + 5, Theme.INPUT)
            }
            else { k.textCenter(if (searchBox.value.isEmpty() && !node.isMultiblock) text("gui.gtcalcboard.config.singleblock_no_addons") else text("gui.gtcalcboard.search.no_results"), midX, gridStartY + 24, Theme.FAINT) }
        }
    }

    // ---- Custom add-on builder ----
    class CustomAddon(val dialog: ClientDialogMachine) {
        class MiniButton(val label: String, val row: Int, val dx: Int, val w: Int, val action: Runnable)
        val customNameBox = EditBox(Minecraft.getInstance().font, 0, 0, 180, 14, Component.translatable("gui.gtcalcboard.config.custom_name_hint")).apply { setMaxLength(64) }
        var customDurationMult = 1.0
        var customEutMult = 1.0
        var customParallelMult = 1

        val buttons = listOf(
                MiniButton("-0.1x", 0, 110, 32) { customDurationMult = max(0.1, customDurationMult - 0.1) },
                MiniButton("1.0x", 0, 146, 26) { customDurationMult = 1.0 },
                MiniButton("+0.1x", 0, 176, 32) { customDurationMult += 0.1 },
                MiniButton("-0.05x", 1, 110, 36) { customEutMult = max(0.05, customEutMult - 0.05) },
                MiniButton("1.0x", 1, 150, 26) { customEutMult = 1.0 },
                MiniButton("+0.05x", 1, 180, 36) { customEutMult += 0.05 },
                MiniButton("1x", 2, 70, 22) { customParallelMult = 1 },
                MiniButton("4x", 2, 96, 22) { customParallelMult = 4 },
                MiniButton("16x", 2, 122, 26) { customParallelMult = 16 },
                MiniButton("64x", 2, 152, 26) { customParallelMult = 64 })

        fun init() {
            customNameBox.value = text("gui.gtcalcboard.config.custom_name_default")
            customNameBox.isFocused = false
            customDurationMult = 1.0
            customEutMult = 1.0
            customParallelMult = 1
        }

        fun draw(k: Kit, node: CoreModelNode, startX: Int, startY: Int, width: Int) {
            dialog.place(customNameBox, startX + 4, startY + 4, 180)
            listOf(text("gui.gtcalcboard.config.time_mult", fmt("%.2fx", customDurationMult)), text("gui.gtcalcboard.config.eut_mult", fmt("%.2fx", customEutMult)), text("gui.gtcalcboard.config.parallel_mult", customParallelMult.toString())).forEachIndexed { row, label -> k.text(label, startX + 6, startY + 27 + row * 20, Theme.TEXT) }
            for (b in buttons) k.button(b.label, startX + b.dx, startY + 24 + b.row * 20, b.w, 14, b.action)
            k.button(text("gui.gtcalcboard.config.create_install"), startX + width - 130, startY + 45, 126, 23, Kit.Style.PRIMARY) { createAndInstall(node) }
        }

        fun createAndInstall(node: CoreModelNode) {
            val customAddon = CoreCatalogAddon.custom(customNameBox.value.trim().ifEmpty { "Custom Mod" }, customDurationMult, customEutMult, customParallelMult)
            CoreCatalogAddon.Catalog.getInstance().registerCustomAddon(customAddon)
            node.addAddon(customAddon.copy())
        }
    }
}
