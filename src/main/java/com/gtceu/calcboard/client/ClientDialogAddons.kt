package com.gtceu.calcboard.client
import com.gtceu.calcboard.client.ClientDialog.Kit
import com.gtceu.calcboard.client.ClientDialogMachine.Companion.line
import com.gtceu.calcboard.client.ClientGui.Theme
import com.gtceu.calcboard.compat.*
import com.gtceu.calcboard.compat.CompatGregtechAddons.EnergyHatch
import com.gtceu.calcboard.compat.CompatGregtechAddons.Hatch.HatchType
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import java.util.function.DoubleConsumer
import kotlin.math.max
import kotlin.math.min
import net.minecraft.ChatFormatting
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
        val tooltip = mutableListOf<Component>(line(Theme.TEXT, addon.name))
        CoreMods.getAdapterForNode(node).buildAddonTooltip(node, addon, installed, tooltip)
        if (tooltip.size <= 1) addon.description.split("\n").filter { it.isNotEmpty() }.mapTo(tooltip) { line(Theme.MUTED, it) }
        return tooltip
    }

    fun renderItem(k: Kit, stack: ItemStack?, x: Int, y: Int) { if (!blank(stack)) k.g.renderItem(stack, x, y) }
    /** The text, cut with dots at the end when it is wider than maxW. */
    fun ellipsize(text: String?, maxW: Int): String =
        if (font.width(text) > maxW) font.plainSubstrByWidth(text, max(16, maxW - font.width("..."))) + "..."
        else text.orEmpty()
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

    /**
     * The recipe as icons, what goes in, an arrow, what comes out, at most max of each; tip gets the names of what is under the mouse. Returns where it ends.
     */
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
        if (k.hover(cx, y, font.width(more), 16)) tip(stacks.drop(max).map { line(Theme.TEXT, it.displayName) })
        return k.text(more, cx + 1, y + 4, Theme.MUTED) + 2
    }

    // ---- Parts of a multiblock ----
    /** The tier word in an add-on's id ("gtceu:hv_muffler_hatch" is HV), or null. */
    fun tierOf(addon: CoreCatalogAddon) = Voltage.entries.lastOrNull { hasWord(lower(addon.id.substringAfter(':')), lower(it.name)) }
    /** The id without its tier word: the same for every tier of one part. */
    fun groupKey(addon: CoreCatalogAddon) = lower(addon.id).split('_', ':').filter { w -> Voltage.entries.none { lower(it.name) == w } }.joinToString("_")
    /** The name without colour codes and without its tier word, which the tier label shows. */
    fun plainName(addon: CoreCatalogAddon) = ChatFormatting.stripFormatting(addon.name).orEmpty().let { n ->
        tierOf(addon)?.let { n.replace(Regex("^${it.name} | ${it.name}$", RegexOption.IGNORE_CASE), "") } ?: n
    }

    /** One machine's EU/t and time, as the tier lists show them. A stopped machine uses nothing, so what it would use is shown. */
    fun result(node: CoreModelNode): String {
        if (node.isMultiblock && !CompatGregtechHatches.EnergyCalculator.hatchesSuffice(node)) return tr("parts.too_weak")
        val power = node.role.singleMachinePower.takeIf { it != 0.0 } ?: (node.overclockResult.eut * CompatGregtechPower.computePowerEffectiveParallel(node))
        return Numbers.formatCompactNumber(power) + " EU/t · " + Numbers.formatCompactNumber(node.role.effectiveDurationSeconds) + " s"
    }

    enum class Column { INPUT, ENERGY, MACHINE, OUTPUT }
    /** What a part of a multiblock is for, and the column its box is in. */
    enum class Slot(val column: Column) {
        ITEM_IN(Column.INPUT), FLUID_IN(Column.INPUT), ENERGY(Column.ENERGY), MAINTENANCE(Column.MACHINE), MUFFLER(Column.MACHINE), PARALLEL(Column.MACHINE),
        ITEM_OUT(Column.OUTPUT), FLUID_OUT(Column.OUTPUT);
        fun label() = tr("parts.slot." + lower(name))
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

    /**
     * A multiblock's own parts as boxes in three columns: what goes in, the machine's own, what comes out. A box's tier label changes its tier, the box itself
     * what kind of part it is.
     */
    class Parts(val dialog: ClientDialogMachine) {
        /** AUTO parts were not picked: the parts list counts them because the machine needs them. */
        enum class Origin { CHOSEN, AUTO }
        /** One box. at is the add-on's place in node.addons, or -1 for an AUTO part. All energy hatches share one box, count of them. */
        class PartBox(val addon: CoreCatalogAddon, val slot: Slot?, val origin: Origin, val at: Int, val count: Int = 1) {
            /** Where it was last drawn. */
            var x = 0
            var y = 0
            /** The recipe's items and fluids that go through it, for a bus or hatch. */
            var carries: List<CoreModelRecipe.Stack> = listOf()
        }
        /** One choice in a list: its tier, a short value ("4A"), the part's name, what it gives, and what picking it does. */
        class PartRow(val tier: Voltage?, val info: String, val current: Toggle, val addon: CoreCatalogAddon? = null, val lead: String = "",
            val name: String = "", val pick: () -> Unit)
        /** The open list: its title, where it is, its rows, and what Remove does when there is one. */
        class Picker(val title: String, val x: Int, val y: Int, val rows: List<PartRow>, val remove: (() -> Unit)? = null) {
            val scroll = ClientDialog.Scroll()
        }

        val scroll = ClientDialog.Scroll()
        var picker: Picker? = null
        var optionsCache: Map<Slot, List<CoreCatalogAddon>>? = null
        var boxesCache: List<PartBox>? = null
        /** How many structures were known when the boxes were made: they load in the background. */
        var structures = 0
        fun invalidate() {
            optionsCache = null
            boxesCache = null
        }

        /** Every part that fits this machine by slot, the plainest kind first, then by tier. */
        fun options(node: CoreModelNode): Map<Slot, List<CoreCatalogAddon>> =
            optionsCache ?: CoreCatalogAddon.Catalog.allAddons.filter { slotOf(it) != null && it.isCompatibleWith(node) }
            .sortedWith(compareBy<CoreCatalogAddon>({ (it as? CompatGregtechAddons.Hatch)?.isME == Toggle.ON },
                { (it as? CompatGregtechAddons.Hatch)?.hatchType }, { (it as? EnergyHatch)?.kind }, { (it as? EnergyHatch)?.amperage },
                { groupKey(it).length }, { groupKey(it) }, { tierOf(it) }))
            .groupBy { slotOf(it)!! }.also { optionsCache = it }
        fun shows(node: CoreModelNode) = node.isMultiblock && options(node).isNotEmpty()

        /** The chosen parts, then the ones the parts list adds by itself; each bus and hatch is given the recipe's items or fluids it has room for. */
        fun boxes(node: CoreModelNode): List<PartBox> {
            val known = CoreCatalogParts.Structures.STRUCTURES.size
            boxesCache?.let { if (structures == known) return it }
            structures = known
            val chosen = node.addons.withIndex().filter { it.value.category !in ROW_CATEGORIES }.map { (i, a) -> PartBox(a, slotOf(a), Origin.CHOSEN, i) }
                .filter { it.slot != Slot.ENERGY } + listOfNotNull(hatchBox(node))
            val auto = ArrayList<PartBox>()
            for (part in CoreMods.getAdapterForNode(node).resolveStructureParts(node, Toggle.OFF, CoreCatalogParts.HatchTierMode.AUTO_MINIMUM)) {
                val addon = options(node).values.firstNotNullOfOrNull { list -> list.firstOrNull { it.itemIcon == part.itemId } } ?: continue
                val slot = slotOf(addon)
                // A missing energy hatch stops the machine, so it is not shown as if it were there
                if (slot == Slot.ENERGY && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node)) continue
                if (slot == Slot.ENERGY) {
                    if (hatchBox(node) == null && auto.none { it.slot == slot }) auto.add(PartBox(addon, slot, Origin.AUTO, -1, part.amount))
                    continue
                }
                repeat(part.amount - node.addons.count { it.itemIcon == part.itemId }) { auto.add(PartBox(addon, slot, Origin.AUTO, -1)) }
            }
            val all = (chosen + auto).sortedBy { it.slot?.ordinal ?: Slot.PARALLEL.ordinal }
            val left = CompatGregtechParts.IoKind.entries.associateWith { kind ->
                (if (kind.idSuffix.startsWith("_input")) node.inputs else node.outputs).filter { if (kind.isBus) it.isItem else it.isFluid }.toMutableList()
            }
            for (box in all) {
                val hatch = box.addon as? CompatGregtechAddons.Hatch ?: continue
                box.carries = CompatGregtechParts.IoKind.of(hatch.hatchType).flatMap { kind ->
                    left.getValue(kind).let { l -> l.take(hatch.slotCapacity).also { repeat(it.size) { l.removeAt(0) } } }
                }
            }
            return all.also { boxesCache = it }
        }

        /** Whether one more part can be added to that slot. While the parts list fills it by itself, those boxes are changed instead. */
        fun canAdd(node: CoreModelNode, slot: Slot): Boolean {
            val there = boxes(node).filter { it.slot == slot }
            return options(node)[slot] != null && when (slot) {
                Slot.ENERGY -> there.isEmpty() && CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node) > 0
                Slot.MAINTENANCE, Slot.MUFFLER, Slot.PARALLEL -> there.isEmpty()
                else -> there.none { it.origin == Origin.AUTO } && CoreMods.getAdapterForNode(node).canInstallAddon(node, options(node).getValue(slot)[0])
            }
        }

        /** The variant whose tier is nearest. */
        fun nearest(variants: List<CoreCatalogAddon>, tier: Voltage?) =
            variants.minBy { Math.abs((tierOf(it) ?: return@minBy 0).ordinal - (tier?.ordinal ?: 0)) }
        /** Every tier of the same kind of part. */
        fun variants(node: CoreModelNode, slot: Slot, addon: CoreCatalogAddon) =
            groupKey(addon).let { key -> options(node)[slot].orEmpty().filter { groupKey(it) == key } }

        /** One more part: the same as the last one there, else the plainest kind, an energy hatch at the machine's tier and others at the lowest. */
        fun add(node: CoreModelNode, slot: Slot) {
            val list = options(node).getValue(slot)
            CoreMods.getAdapterForNode(node).handleInstallAddon(node, node.addons.lastOrNull { slotOf(it) == slot }
                ?: nearest(variants(node, slot, list[0]), if (slot == Slot.ENERGY) node.targetTier else Voltage.LV), Toggle.OFF)
        }

        /** The same kind of part at that tier, or at the first one above it with room for what goes through the box. */
        fun fitting(node: CoreModelNode, box: PartBox, tier: Voltage) = variants(node, box.slot!!, box.addon).let { list ->
            list.firstOrNull { tierOf(it)!! >= tier && holds(node, it as? CompatGregtechAddons.Hatch ?: return@firstOrNull true, box.carries) } ?: nearest(list, tier)
        }
        fun holds(node: CoreModelNode, hatch: CompatGregtechAddons.Hatch, stacks: List<CoreModelRecipe.Stack>) =
            stacks.size <= hatch.slotCapacity && stacks.all { it.isItem || it.amount * node.totalParallel <= hatch.tankCapacityMB / hatch.slotCapacity }

        /** The buses and hatches a column's own tier dropdown sets. */
        fun group(node: CoreModelNode, column: Column) =
            if (column != Column.INPUT && column != Column.OUTPUT) listOf()
            else boxes(node).filter { columnOf(it) == column && tierOf(it.addon) != null }

        /** The lowest tier that fits (AUTO parts already are), then every tier for the whole column. */
        fun groupRows(node: CoreModelNode, column: Column): List<PartRow> {
            val group = group(node, column)
            val now = group.map { tierOf(it.addon) }.distinct().singleOrNull()
            return listOf(PartRow(null, tr("parts.lowest"), Toggle.OFF) {
                for (box in group) { if (box.origin == Origin.CHOSEN) change(node, box, fitting(node, box, Voltage.LV)) }
            }) + group.flatMap { variants(node, it.slot!!, it.addon) }.mapNotNull { tierOf(it) }.distinct().sorted().map { tier ->
                PartRow(tier, ClientGuiPages.tierText(tier), toggle(tier == now)) { for (box in group) change(node, box, fitting(node, box, tier)) }
            }
        }

        /** Puts addon where the box is: a chosen part is replaced in its place, an AUTO one becomes chosen. Energy hatches all become count of it. */
        fun change(node: CoreModelNode, box: PartBox, addon: CoreCatalogAddon, count: Int = box.count) {
            val adapter = CoreMods.getAdapterForNode(node)
            if (box.slot == Slot.ENERGY) {
                removeHatches(node)
                repeat(count) { adapter.handleInstallAddon(node, addon, Toggle.OFF) }
                return
            }
            if (box.at >= 0) adapter.handleUninstallAddon(node, box.addon)
            adapter.handleInstallAddon(node, addon, Toggle.OFF)
            if (box.at >= 0 && box.at < node.addons.size) node.addons.add(box.at, node.addons.removeAt(node.addons.size - 1))
        }

        /**
         * The tiers that part comes in. Energy and parallel hatches show what the machine then does, and energy hatches too weak for the recipe are left out;
         * other parts show what they hold.
         */
        fun tierRows(node: CoreModelNode, box: PartBox, slot: Slot) = variants(node, slot, box.addon).filter { tierOf(it) != null }
            .map { row(node, box, slot, it, box.count) }.filter { it.current == Toggle.ON || it.info != tr("parts.too_weak") }

        /** The kinds of part that fit there, at the tier nearest to the one now. */
        fun kindRows(node: CoreModelNode, box: PartBox, slot: Slot) = options(node)[slot].orEmpty().distinctBy { groupKey(it) }
            .map { nearest(variants(node, slot, it), tierOf(box.addon) ?: node.targetTier) }
            .map { row(node, box, slot, it, box.count, if (it is EnergyHatch) "${it.amperage}A" else "", plainName(it)) }

        /** How many energy hatches the machine can have. */
        fun amountRows(node: CoreModelNode, box: PartBox) = (1..CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node).coerceIn(1, 16))
            .map { row(node, box, Slot.ENERGY, box.addon, it, "$it") }

        /** One choice, worked out on a copy where it changes how the machine runs. */
        fun row(node: CoreModelNode, box: PartBox, slot: Slot, addon: CoreCatalogAddon, count: Int, lead: String = "", name: String = ""): PartRow {
            val info =
                if (slot != Slot.ENERGY && slot != Slot.PARALLEL) effect(node, addon)
                else node.copy().also { change(it, box, addon, count) }.let { (if (slot == Slot.PARALLEL) "${it.totalParallel}x · " else "") + result(it) }
            return PartRow(tierOf(addon), info, toggle(addon.id == box.addon.id && count == box.count), addon, lead, name) { change(node, box, addon, count) }
        }

        fun energyHatches(node: CoreModelNode) = node.addons.filter { slotOf(it) == Slot.ENERGY }
        /** The one box for the energy hatches there, if any. */
        fun hatchBox(node: CoreModelNode) = energyHatches(node).let { h -> if (h.isEmpty()) null else PartBox(h[0], Slot.ENERGY, Origin.CHOSEN, 0, h.size) }
        fun remove(node: CoreModelNode, box: PartBox) {
            if (box.slot == Slot.ENERGY) { removeHatches(node) }
            else { dialog.activeAddonsView.remove(node, box.addon) }
        }
        fun removeHatches(node: CoreModelNode) { for (hatch in energyHatches(node)) CoreMods.getAdapterForNode(node).handleUninstallAddon(node, hatch) }
        /** The energy hatches the card's tier list goes by: those there, else one of the plainest that fits. */
        fun mainHatch(node: CoreModelNode) = hatchBox(node) ?: options(node)[Slot.ENERGY]?.first()?.let { PartBox(it, Slot.ENERGY, Origin.AUTO, -1) }

        /** One tier up or down among the tiers that part has. */
        fun step(node: CoreModelNode, box: PartBox, by: Int) {
            val list = variants(node, box.slot ?: return, box.addon)
            val next = list.getOrNull(list.indexOf(box.addon) + by) ?: return
            change(node, box, next)
            dialog.changed()
        }

        /** Columns with nothing in them are left out, so the others get their room. */
        fun draw(k: Kit, node: CoreModelNode, b: Box) {
            val (x, y, w, h) = b
            val shown = Column.entries.filter { c -> boxes(node).any { columnOf(it) == c } || Slot.entries.any { it.column == c && canAdd(node, it) } }
            val cw = (w - 6 - (shown.size - 1) * GAP) / max(1, shown.size)
            k.area(scroll, x, y, w, h, 32) { top -> shown.withIndex().maxOfOrNull { (i, c) -> drawColumn(k, node, c, x + i * (cw + GAP), top, cw) } ?: top }
        }

        fun columnOf(box: PartBox) = box.slot?.column ?: Column.MACHINE
        /** Two lines, and a row of icons when the recipe's items or fluids go through it; the energy box has three dropdowns under them. */
        fun heightOf(box: PartBox) = when {
            box.slot == Slot.ENERGY -> FIELDS_Y + 3 * FIELD_STEP + 2
            box.carries.isEmpty() -> 30
            else -> 46
        }

        /** The column's name and its tier dropdown, its boxes, then a + row for each part that can be added. Returns where it ends. */
        fun drawColumn(k: Kit, node: CoreModelNode, column: Column, x: Int, y: Int, w: Int): Int {
            k.text(tr("parts.column." + lower(column.name)), x, y + 4, Theme.MUTED)
            val group = group(node, column)
            if (group.isNotEmpty()) {
                val fw = ClientGui.TierLabel.WIDTH + 20
                val tier = group.map { tierOf(it.addon) }.distinct().singleOrNull()
                if (dropdown(k, x + w - fw, y, fw, tier, tr("parts.mixed")) { picker = Picker(tr("parts.group_tip"), x, y + 17, groupRows(node, column)) }) {
                    dialog.deferredTooltip = listOf(line(Theme.TEXT, tr("parts.group_tip")), line(Theme.MUTED, tr("parts.group_fits")))
                }
            }
            var cy = y + 19
            for (box in boxes(node)) {
                if (columnOf(box) != column) continue
                box.x = x
                box.y = cy
                if (box.slot == Slot.ENERGY) { drawEnergy(k, node, box, w) }
                else { drawBox(k, node, box, w) }
                cy += heightOf(box) + 4
            }
            for (slot in Slot.entries) {
                if (slot.column != column || !canAdd(node, slot)) continue
                val missing = slot == Slot.ENERGY && CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node)
                    && !CompatGregtechHatches.EnergyCalculator.hasEnergyHatch(node)
                val hover = k.hit(x, cy, w, 18) { add(node, slot) }
                k.box(x, cy, w, 18, if (hover) Theme.CARD_LINE else Theme.SLOT, when { missing -> Theme.OUTPUT; hover -> Theme.HOVER_LINE; else -> Theme.LINE })
                k.text(k.fit("+ " + slot.label() + if (missing) " (" + tr("parts.needed") + ")" else "", w - 12), x + 6, cy + 5, if (missing) Theme.OUTPUT
                    else if (hover) Theme.TEXT else Theme.MUTED)
                cy += 21
            }
            return cy
        }

        /** A field that opens a list: a tier's label, or text. */
        fun dropdown(k: Kit, x: Int, y: Int, w: Int, tier: Voltage?, text: String, open: Runnable): Boolean {
            val hover = k.hit(x, y, w, FIELD_H, open)
            k.box(x, y, w, FIELD_H, if (hover) Theme.CARD_LINE else Theme.SLOT, if (hover) Theme.HOVER_LINE else Theme.SLOT_LINE)
            if (tier != null) { ClientGui.TierLabel.draw(k.g, tier, x + 4, y + 3) }
            else { k.text(k.fit(text, w - 18), x + 5, y + 4, Theme.TEXT) }
            k.textRight("▾", x + w - 4, y + 4, Theme.MUTED)
            return hover
        }

        /** The one box for all energy hatches: their amps and power together, then dropdowns for tier, type and amount. */
        fun drawEnergy(k: Kit, node: CoreModelNode, box: PartBox, w: Int) {
            val (x, y) = box.x to box.y
            val auto = box.origin == Origin.AUTO
            val hover = k.hover(x, y, w, heightOf(box))
            k.box(x, y, w, heightOf(box), if (auto) Theme.SLOT else Theme.CARD, if (auto) Theme.LINE else Theme.CARD_LINE)
            renderItem(k, box.addon.renderItemStack, x + 6, y + 7)
            val onRemove = !auto && hover && k.closeBox(x + w - 16, y + 2) { removeHatches(node) }
            k.text(k.fit((if (box.count > 1) "${box.count}× " else "") + plainName(box.addon), w - (if (auto || !hover) 32 else 47)), x + 28, y + 5,
                if (auto) Theme.MUTED else Theme.TEXT)
            k.text(k.fit(power(if (auto) List(box.count) { box.addon } else energyHatches(node)), w - 32), x + 28, y + 17, Theme.MUTED)
            val (fx, fw) = x + FIELDS_X to w - FIELDS_X - 5
            val open = { title: String, i: Int, rows: List<PartRow> -> picker = Picker(tr(title), fx, y + FIELDS_Y + i * FIELD_STEP + FIELD_H + 1, rows) }
            for ((i, key) in listOf("parts.tier", "parts.type", "parts.amount").withIndex()) {
                val fy = y + FIELDS_Y + i * FIELD_STEP
                k.text(tr(key), x + 6, fy + 4, Theme.MUTED)
                when (i) {
                    0 -> if (dropdown(k, fx, fy, fw, tierOf(box.addon), "") { open(key, i, tierRows(node, box, Slot.ENERGY)) }) {
                        dialog.wheel = DoubleConsumer { delta -> step(node, box, if (delta > 0) 1 else -1) }
                        dialog.deferredTooltip = listOf(line(Theme.MUTED, tr("parts.tier_wheel")))
                    }
                    1 -> if (dropdown(k, fx, fy, fw, null, typeName(box.addon)) { open(key, i, kindRows(node, box, Slot.ENERGY)) }) {
                        dialog.deferredTooltip = baseTooltip(node, box.addon, Toggle.ON).apply { ClientDialogMachine.addDebugInfo(this, box.addon) }
                    }
                    else -> dropdown(k, fx, fy, fw, null, "${box.count}") { open(key, i, amountRows(node, box)) }
                }
            }
            if (onRemove) dialog.deferredTooltip = listOf(line(Theme.TEXT, tr("parts.remove")))
        }

        /** An energy hatch's amps, and what it is when it is not a plain one: "256A Laser". */
        fun typeName(addon: CoreCatalogAddon) = if (addon !is EnergyHatch) plainName(addon) else "${addon.amperage}A" + when (addon.kind) {
            EnergyHatch.Kind.NORMAL -> ""
            EnergyHatch.Kind.SUBSTATION -> " Substation"
            EnergyHatch.Kind.LASER -> " Laser"
        }

        fun drawBox(k: Kit, node: CoreModelNode, box: PartBox, w: Int) {
            val (x, y) = box.x to box.y
            val auto = box.origin == Origin.AUTO
            val slot = box.slot
            val h = heightOf(box)
            val hover = k.hit(x, y, w, h) {
                if (slot == null) { dialog.setSelectedCategory(box.addon.category) }
                else { picker = Picker(slot.label(), x, y + h, kindRows(node, box, slot), if (auto) null else ({ remove(node, box) })) }
            }
            k.box(x, y, w, h, when { hover -> Theme.CARD_LINE; auto -> Theme.SLOT; else -> Theme.CARD },
                when { hover -> Theme.HOVER_LINE; auto -> Theme.LINE; else -> Theme.CARD_LINE })
            val left = x + TIER_W
            val nameX = left + 20
            val tier = tierOf(box.addon)
            val tw = ClientGui.TierLabel.WIDTH + 4
            var onTier = false
            if (tier != null) {
                onTier = slot != null && k.hit(x + 4, y + 3, tw, 14) { picker = Picker(plainName(box.addon), x, y + 19, tierRows(node, box, slot)) }
                if (onTier) {
                    k.g.renderOutline(x + 4, y + 3, tw, 14, Theme.HOVER_LINE)
                    dialog.wheel = DoubleConsumer { delta -> step(node, box, if (delta > 0) 1 else -1) }
                }
                ClientGui.TierLabel.draw(k.g, tier, x + 6, y + 5)
            }
            if (auto) k.textCenter(tr("parts.auto"), x + 4 + tw / 2, y + (if (tier == null) 11 else 18), Theme.FAINT)
            renderItem(k, box.addon.renderItemStack, left, y + 7)
            // The x only shows under the mouse, so the name has the whole width otherwise
            val onRemove = !auto && hover && k.closeBox(x + w - 16, y + 2) { remove(node, box) }
            k.text(k.fit((if (box.count > 1) "${box.count}× " else "") + plainName(box.addon), x + w - (if (auto || !hover) 4 else 19) - nameX), nameX, y + 5,
                if (auto) Theme.MUTED else Theme.TEXT)
            val spare = box.addon is CompatGregtechAddons.Hatch && box.carries.isEmpty()
            k.text(k.fit(if (spare) tr("parts.spare") else effect(node, box.addon), x + w - 4 - nameX), nameX, y + 17, if (spare) Theme.FAINT else Theme.MUTED)
            var carried: List<Component>? = null
            if (box.carries.isNotEmpty()) {
                val end = drawStacks(k, box.carries, nameX, y + 27, 5) { carried = it }
                if (box.carries.size == 1) k.text(k.fit(box.carries[0].displayName, x + w - 4 - end), end + 2, y + 32, Theme.FAINT)
            }
            if (!hover) return
            dialog.deferredTooltip = when {
                onRemove -> listOf(line(Theme.TEXT, tr("parts.remove")))
                onTier -> listOf(line(Theme.TEXT, tr("parts.tier_tip")), line(Theme.MUTED, tr("parts.tier_wheel")))
                else -> baseTooltip(node, box.addon, Toggle.ON).apply {
                    carried?.let { addAll(it) }
                    if (spare) add(line(Theme.MUTED, tr("parts.spare_tip")))
                    if (auto) add(line(Theme.MUTED, tr("parts.auto_tip")))
                    add(line(Theme.POWER, tr(if (slot == null) "parts.open_tip" else "parts.kind_tip")))
                    ClientDialogMachine.addDebugInfo(this, box.addon)
                }
            }
        }

        /** The hatches' amps and power together. */
        fun power(hatches: List<CoreCatalogAddon>) = hatches.filterIsInstance<EnergyHatch>().let { h ->
            "${h.sumOf { it.amperage }}A · " + Numbers.formatCompactNumber(h.sumOf { it.tier.voltage * it.amperage }.toDouble()) + " EU/t"
        }

        /** What the part does, in a few letters: amps for an energy hatch, slots for a bus, tank for a hatch, ash for a muffler, else its badge. */
        fun effect(node: CoreModelNode, addon: CoreCatalogAddon) = when (addon) {
            is EnergyHatch -> power(listOf(addon))
            is CompatGregtechAddons.Hatch -> when {
                addon.isME == Toggle.ON -> "ME"
                slotOf(addon) == Slot.FLUID_IN || slotOf(addon) == Slot.FLUID_OUT -> tr("parts.tank", (if (addon.slotCapacity > 1) "${addon.slotCapacity}× " else "")
                    + Numbers.formatCompactNumber(addon.tankCapacityMB / 1000.0 / addon.slotCapacity))
                else -> tr("parts.room", addon.slotCapacity)
            }
            else -> ClientDialogMachine.addonBadge(node, addon).takeIf { it != tr("addon.subtitle.default") } ?: when (slotOf(addon)) {
                Slot.MUFFLER -> tierOf(addon)?.let { tr("parts.ash", CompatGregtechMachines.Muffler.ashChance(it)) }.orEmpty()
                Slot.MAINTENANCE -> tr(if (has(addon.id, "auto", "cleaning")) "parts.repairs_itself" else "parts.repair_by_hand")
                else -> ""
            }
        }

        /** The open pop-over, over everything else: only it can be clicked or scrolled, and a click beside it closes it. */
        fun drawPicker(k: Kit, node: CoreModelNode, frame: ClientDialogMachine.Frame) {
            val p = picker ?: return
            k.hits.clear()
            k.scrolls.clear()
            k.hit(-10000, -10000, 30000, 30000) { picker = null }
            val now = tr("menu.power_tier_now")
            val named = p.rows.any { it.name.isNotEmpty() }
            val tierW = if (p.rows.any { it.tier != null }) TIER_W + 4 else 6
            val leadW = p.rows.maxOf { font.width(it.lead) }.let { if (it > 0) it + 10 else 0 }
            val foot = if (p.remove != null) 20 else 0
            val rowH = if (named) KIND_H else TIER_H
            val w = if (named) 330 else max(130, p.rows.maxOf { font.width(it.info) } + tierW + leadW + font.width(now) + 28)
            val h = min(26 + foot + p.rows.size * rowH, frame.h - 16)
            val x = min(p.x, frame.x + frame.w - w - 8)
            val y = min(p.y, frame.y + frame.h - h - 8)
            k.g.layer(200f) {
                k.panel(x, y, w, h)
                // A press on the pop-over itself does nothing
                k.hit(x, y, w, h) {}
                k.text(k.fit(p.title, w - 12), x + 6, y + 7, Theme.TEXT)
                k.list(p.scroll, p.rows, x + 4, y + 20, w - 8, h - 24 - foot, rowH) { row, _, rx, ry, rw ->
                    val hover = k.row(rx, ry, rw, rowH, row.current) {
                        picker = null
                        row.pick()
                    }
                    val textY = ry + (rowH - 8) / 2
                    if (hover && row.addon != null) dialog.deferredTooltip = baseTooltip(node, row.addon, Toggle.OFF)
                    row.tier?.let { ClientGui.TierLabel.draw(k.g, it, rx + 5, textY - 1) }
                    var tx = rx + tierW
                    if (named) {
                        renderItem(k, row.addon!!.renderItemStack, rx + TIER_W, ry + 3)
                        tx += 18
                    }
                    k.text(row.lead, tx, textY, Theme.TEXT)
                    tx += leadW
                    if (!named) {
                        k.text(row.info, tx, textY, if (row.lead.isEmpty()) Theme.TEXT else Theme.MUTED)
                        if (row.current == Toggle.ON) k.textRight(now, rx + rw - 5, textY, Theme.FAINT)
                        return@list
                    }
                    val right = k.textRight(row.info, rx + rw - 5, textY, if (row.info == tr("parts.too_weak")) Theme.FAINT else Theme.MUTED) - 5
                    k.text(k.fit(row.name, right - tx), tx, textY, when { row.current == Toggle.ON -> Theme.POWER; hover -> Theme.TEXT; else -> Theme.MUTED })
                }
                if (foot > 0) {
                    k.button(tr("config.remove"), x + 4, y + h - 20, w - 8, 16, Kit.Style.DANGER) {
                        picker = null
                        p.remove!!()
                    }
                }
            }
        }

        companion object {
            const val GAP = 6
            const val KIND_H = 22
            const val TIER_H = 18
            /** The dropdowns: their height, and in the energy box where they start and how far apart they are. */
            const val FIELD_H = 16
            const val FIELDS_X = 48
            const val FIELDS_Y = 31
            const val FIELD_STEP = 19
        }
    }

    // ---- Installed add-ons ----
    /** One chip per installed add-on, on machines without part boxes; a click takes it out. */
    class ActiveAddons(val dialog: ClientDialogMachine) {
        var scrollOffset = 0
        fun resetScroll() { scrollOffset = 0 }

        fun drawChips(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
            val active = node.addons.filter { it.category !in ROW_CATEGORIES }
            val label = tr("config.installed", active.size)
            k.text(label, x, y + 9, Theme.MUTED)
            val left = x + max(LABEL_W, font.width(label) + 8)
            if (active.isEmpty()) {
                k.text(tr("config.no_addons_installed"), left, y + 9, Theme.FAINT)
                return
            }
            val right = x + w - 66
            k.button(tr("config.clear_all"), right + 6, y + 6, 60, 14, Kit.Style.DANGER) { clearAll(node) }
            val plain = tr("addon.subtitle.default")
            val chips = active.map { a -> Pair(ellipsize(a.name, 130), ClientDialogMachine.addonBadge(node, a).takeIf { it != plain }.orEmpty()) }
            val widths = chips.map { (name, badge) -> 34 + font.width(name) + (if (badge.isEmpty()) 0 else font.width(badge) + 6) }
            val arrows = widths.sum() + 4 * widths.size > right - left
            if (!arrows) scrollOffset = 0
            scrollOffset = clamp(scrollOffset, 0, active.size - 1)
            if (k.hover(left, y, right - left, 26)) dialog.wheel = DoubleConsumer { delta ->
                scrollOffset = clamp(scrollOffset - Math.signum(delta).toInt(), 0, active.size - 1)
            }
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
                        add(line(Theme.PROBLEM, tr("addon.click_remove")))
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
    class CardData(val addon: CoreCatalogAddon, val name: String, val tier: Voltage?, val badge: String, val installed: Toggle, val count: Int,
        val thermalFull: Toggle)

    fun buildCardData(node: CoreModelNode, addon: CoreCatalogAddon, w: Int): CardData {
        val count = node.addons.count { it.id == addon.id }
        // A reset card counts as installed while no add-on of its kind is
        val installed =
            if (isResetCard(addon)) node.addons.none { it.category == (if ("gtceu:rotor_standard" == addon.id) Category.ROTOR else Category.REFLECTOR) }
            else count > 0
        val thermalFull = addon.category == Category.THERMAL_AUGMENT && !addon.isThermalUpgradeKit
            && node.addons.count { it.category == Category.THERMAL_AUGMENT && !it.isThermalUpgradeKit } >= 3
        val tier = tierOf(addon)
        val badge = ClientDialogMachine.addonBadge(node, addon).takeIf { it != tr("addon.subtitle.default") && it != "⚡" + tier?.name }.orEmpty()
        return CardData(addon, ellipsize(plainName(addon), w - 38), tier, ellipsize(badge, w - 28 - (if (tier != null) ClientGui.TierLabel.WIDTH + 4 else 0)),
            toggle(installed), count, toggle(thermalFull))
    }

    fun renderCard(k: Kit, card: CardData, x: Int, y: Int, w: Int, hover: Toggle) {
        val right = x + w - 4
        renderItem(k, card.addon.renderItemStack, x + 4, y + 9)
        k.text(card.name, x + 24, y + 6, when { card.installed == Toggle.ON -> Theme.POWER; card.thermalFull == Toggle.ON -> Theme.FAINT; else -> Theme.TEXT })
        val bx = if (card.tier == null) x + 24 else x + 28 + ClientGui.TierLabel.draw(k.g, card.tier, x + 24, y + 19)
        k.text(card.badge, bx, y + 20, Theme.MUTED)
        if (card.installed == Toggle.ON) {
            k.textRight(if (hover == Toggle.ON) "✕"
                else if (card.count > 1) "${card.count}x" else "✔", right, y + 6, if (hover == Toggle.ON) Theme.PROBLEM else Theme.POWER)
        }
        else if (card.thermalFull == Toggle.ON) { k.textRight("3/3", right, y + 6, Theme.FAINT) }
        else { k.textRight("+", right, y + 6, if (hover == Toggle.ON) Theme.POWER else Theme.MUTED) }
    }

    fun catalogTooltip(node: CoreModelNode, addon: CoreCatalogAddon): List<Component> {
        val tooltip = baseTooltip(node, addon, Toggle.OFF)
        if (!addon.isThermalUpgradeKit) {
            val installed = !isResetCard(addon) && CoreMods.getAdapterForNode(node).isAddonInstalled(node, addon)
            tooltip.add(if (installed) line(Theme.PROBLEM, tr("addon.click_remove")) else line(Theme.POWER, tr("addon.click_install")))
        }
        ClientDialogMachine.addDebugInfo(tooltip, addon)
        return tooltip
    }

    /** Left click installs (or toggles), right click removes one. */
    fun handleCardClick(node: CoreModelNode, addon: CoreCatalogAddon, button: Int) {
        val adapter = CoreMods.getAdapterForNode(node)
        val cat = addon.category
        if (button != 1 && (cat == Category.MAGNET || cat == Category.THREADING || cat == Category.THERMAL_AUGMENT || !adapter.isAddonInstalled(node, addon))) {
            adapter.handleInstallAddon(node, addon, toggle(Screen.hasShiftDown()))
        }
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
    /**
     * Machine, then Parts (or All) and the categories this machine can use, then Structure. Recipe Override shows only for a recipe that could not be read or
     * was changed, Custom only while such a part is in. boxes is ON when its parts are boxes on the Parts tab.
     */
    fun categoriesForFilter(node: CoreModelNode, boxes: Toggle): List<Category?> {
        val adapter = CoreMods.getAdapterForNode(node)
        val activeCategories = HashSet<Category>()
        for (r in adapter.getResetAddonCards(node)) { if (adapter.isAddonCompatible(node, r)) activeCategories.add(r.category) }
        for (a in CoreCatalogAddon.Catalog.allAddons) { if (a.isCompatibleWith(node)) activeCategories.add(a.category) }
        val list = ArrayList<Category?>()
        for (cat in CoreCatalogAddon.getRelevantCategories(node)) {
            if (cat == Category.CUSTOM || cat == Category.MANUAL_OVERRIDE || cat == Category.STRUCTURE || cat == Category.MACHINE || cat in ROW_CATEGORIES
                || (boxes == Toggle.ON && cat in BOX_CATEGORIES) || list.contains(cat)) {
                continue
            }
            if (cat == Category.THREADING || cat == Category.MCF_MODULE || cat == Category.BACTERIA_STATS
                || (cat == Category.HEATER && CompatCreate.Properties.isCreateBoiler(node)) || activeCategories.contains(cat)) { list.add(cat) }
        }
        if (boxes == Toggle.ON || list.isNotEmpty()) list.add(0, null)
        if (node.isMultiblock && CompatGregtechMultiblocks.Patterns.layout(node.machineIcon) != null) list.add(Category.STRUCTURE)
        if (node.isManualOverride || node.properties.get(CoreModelProps.IS_GENERIC_UNSUPPORTED)) list.add(Category.MANUAL_OVERRIDE)
        if (node.addons.any { it.category == Category.CUSTOM }) list.add(Category.CUSTOM)
        list.add(0, Category.MACHINE)
        return list
    }

    fun inCategory(addon: CoreCatalogAddon, sel: Category?, rel: List<Category?>?) =
        if (sel != null) addon.category == sel
        else rel == null || rel.contains(addon.category)

    // ---- Add-on catalog view ----
    /** Searchable add-on catalog: a scrolling grid of cards. */
    class CatalogView(val dialog: ClientDialogMachine) {
        val scroll = ClientDialog.Scroll()
        var cachedFilteredCatalog: List<CoreCatalogAddon>? = null
        var cachedFilterCategories: List<Category?>? = null
        val searchBox = EditBox(font, 0, 0, 160, 14, label("config.search_hint")).apply {
            setMaxLength(256)
            setHint(line(Theme.FAINT, tr("config.search_hint")))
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

        fun categories(node: CoreModelNode) =
            cachedFilterCategories ?: categoriesForFilter(node, toggle(dialog.partsView.shows(node))).also { cachedFilterCategories = it }

        fun getFilteredCatalog(node: CoreModelNode): List<CoreCatalogAddon> {
            cachedFilteredCatalog?.let { return it }
            val q = searchBox.value.lowercase().trim()
            val qClean = q.replace('_', ' ').trim()
            val qUnder = q.replace(' ', '_').trim()
            val sel = dialog.selectedCategory
            val rel = if (sel == null) CoreCatalogAddon.getRelevantCategories(node) else null
            val filtered = ArrayList<CoreCatalogAddon>()
            val adapter = CoreMods.getAdapterForNode(node)
            val resetBtnText = tr("rotor.reset_btn").lowercase()
            for (resetCard in adapter.getResetAddonCards(node)) {
                if (!adapter.isAddonCompatible(node, resetCard) || !inCategory(resetCard, sel, rel)) continue
                if (q.isEmpty() || resetCard.name.lowercase().contains(q) || "reset".contains(q) || "standard".contains(q) || resetBtnText.contains(q)
                    || "none".contains(q)) {
                    filtered.add(resetCard)
                }
            }
            val matches = { s: String? -> s != null && (s.lowercase().contains(q) || s.lowercase().contains(qClean) || s.lowercase().contains(qUnder)) }
            for (addon in CoreCatalogAddon.Catalog.allAddons) {
                if (addon.category in ROW_CATEGORIES || !inCategory(addon, sel, rel) || !addon.isCompatibleWith(node)) continue
                if (q.isEmpty() || matches(addon.name) || matches(addon.description) || matches(addon.id)) filtered.add(addon)
            }
            // Reset cards first, then by category priority, tier or temperature, parallel, name and id
            filtered.sortWith(compareBy<CoreCatalogAddon> { !isResetCard(it) }.thenByDescending { it.category.priority }.thenBy { it.category.id }.thenBy { categorySpecificKey(it) }.thenBy { it.parallelMultiplier }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.id })
            return filtered.also { cachedFilteredCatalog = it }
        }

        fun draw(k: Kit, node: CoreModelNode, b: Box) {
            val (startX, startY, width, height) = b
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
                    val card = buildCardData(node, addon, cardW)
                    val hover = k.hit(bx, ry + 2, cardW, CARD_H) { handleCardClick(node, addon, dialog.button) }
                    k.box(bx, ry + 2, cardW, CARD_H, when { hover -> Theme.CARD_LINE; card.installed == Toggle.ON -> Theme.CARD; else -> Theme.SLOT },
                        when { card.installed == Toggle.ON -> if (hover) Theme.PROBLEM else Theme.SELECTED; hover -> Theme.HOVER_LINE; else -> Theme.SLOT_LINE })
                    renderCard(k, card, bx, ry + 2, cardW, toggle(hover))
                    if (hover) dialog.deferredTooltip = catalogTooltip(node, addon)
                }
            }
        }

        /** How far the background scan for add-ons is. */
        fun renderScanStatus(k: Kit, right: Int, y: Int) {
            if (CoreCatalogAddon.Catalog.scan == CoreCatalogAddon.Catalog.Scan.NONE) return
            val running = CoreCatalogAddon.Catalog.scan == CoreCatalogAddon.Catalog.Scan.RUNNING
            val pct = Math.round(CoreCatalogAddon.Catalog.exhaustiveProgress * 100.0).toInt()
            val label = if (running) tr("catalog.deep_scan_running", pct) else tr("catalog.deep_scan_complete")
            k.textRight(label, right, y + 3, if (running) Theme.TEXT else Theme.FAINT)
            if (k.hover(right - font.width(label), y, font.width(label), 14)) {
                dialog.deferredTooltip = listOf(line(Theme.TEXT, tr("catalog.deep_scan_tooltip_title")),
                    line(Theme.MUTED, tr("catalog.deep_scan_tooltip_track1")),
                    line(Theme.MUTED, if (running) tr("catalog.deep_scan_tooltip_track2_running", pct) else tr("catalog.deep_scan_tooltip_track2_complete")))
            }
        }

        /** Loading bar while the catalog is still being built, otherwise a "no results" line. */
        fun renderEmptyCatalog(k: Kit, node: CoreModelNode, startX: Int, width: Int, centerY: Int, gridStartY: Int) {
            val midX = startX + width / 2
            if (CoreCatalogAddon.Catalog.allAddons.isEmpty() && CoreCatalogAddon.Catalog.isFastLoaded == Toggle.OFF) {
                if (!CoreCatalogAddon.Catalog.isLoading) CoreCatalogAddon.Catalog.preloadAsync()
                val prog = CoreCatalogAddon.Catalog.exhaustiveProgress
                k.textCenter(tr("loading_addons") + " (" + (prog * 100.0).toInt() + "%)", midX, centerY - 14, Theme.TEXT)
                val barW = min(220, width - 40)
                val barX = midX - barW / 2
                val barY = centerY + 2
                k.box(barX, barY, barW, 6, Theme.SLOT, Theme.LINE)
                k.g.fill(barX + 1, barY + 1, barX + (barW * max(0.05f, prog.toFloat())).toInt() - 1, barY + 5, Theme.INPUT)
            }
            else {
                k.textCenter(if (searchBox.value.isEmpty() && !node.isMultiblock) tr("config.singleblock_no_addons") else tr("search.no_results"), midX,
                    gridStartY + 24, Theme.FAINT)
            }
        }
    }

    // ---- Custom add-on builder ----
    class CustomAddon(val dialog: ClientDialogMachine) {
        class MiniButton(val label: String, val row: Int, val dx: Int, val w: Int, val action: Runnable)
        val customNameBox = EditBox(font, 0, 0, 180, 14, label("config.custom_name_hint")).apply { setMaxLength(64) }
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
            customNameBox.value = tr("config.custom_name_default")
            customNameBox.isFocused = false
            customDurationMult = 1.0
            customEutMult = 1.0
            customParallelMult = 1
        }

        fun draw(k: Kit, node: CoreModelNode, b: Box) {
            val (startX, startY, width) = b
            dialog.place(customNameBox, startX + 4, startY + 4, 180)
            listOf(tr("config.time_mult", fmt("%.2fx", customDurationMult)), tr("config.eut_mult", fmt("%.2fx", customEutMult)),
                tr("config.parallel_mult", customParallelMult.toString())).forEachIndexed { row, label ->
                k.text(label, startX + 6, startY + 27 + row * 20, Theme.TEXT)
            }
            for (b in buttons) k.button(b.label, startX + b.dx, startY + 24 + b.row * 20, b.w, 14, b.action)
            k.button(tr("config.create_install"), startX + width - 130, startY + 45, 126, 23, Kit.Style.PRIMARY) { createAndInstall(node) }
        }

        fun createAndInstall(node: CoreModelNode) {
            val customAddon = CoreCatalogAddon.custom(customNameBox.value.trim().ifEmpty { "Custom Mod" }, customDurationMult, customEutMult,
                customParallelMult)
            CoreCatalogAddon.Catalog.registerCustomAddon(customAddon)
            node.addAddon(customAddon.copy())
        }
    }
}
