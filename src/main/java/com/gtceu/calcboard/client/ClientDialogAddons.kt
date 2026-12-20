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
    fun countAddons(node: CoreModelNode, cat: Category) = node.addons.count { it.category == cat }
    /** Room for a row's name on the left. */
    const val LABEL_W = 60

    // ---- Energy hatches ----
    /** Energy hatches as one choice: tier, amps and how many. A pick replaces the hatches already there. */
    class EnergyRow(val dialog: ClientDialogMachine) {
        val tiers = ClientDialogMachine.ChipRow()
        val amps = ClientDialogMachine.ChipRow()
        /** One hatch per tier, amps and kind that this machine takes, lowest first; built again after each change. */
        var cache: List<EnergyHatch>? = null
        fun options(node: CoreModelNode) = cache ?: CoreCatalogAddon.Catalog.getInstance().getAllAddons().filterIsInstance<EnergyHatch>().filter { it.isCompatibleWith(node) }.sortedWith(compareBy<EnergyHatch>({ it.tier }, { it.amperage }, { it.kind })).distinctBy { Triple(it.tier, it.amperage, it.kind) }.also { cache = it }
        fun ampsLabel(h: EnergyHatch) = "${h.amperage}A" + if (h.kind == EnergyHatch.Kind.LASER) " " + text("gui.gtcalcboard.config.energy_laser") else ""

        fun draw(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
            val opts = options(node)
            val installed = CompatGregtechHatches.EnergyCalculator.energyHatches(node)
            val first = installed.firstOrNull()
            val count = max(1, installed.size)
            val tier = first?.tier ?: node.targetTier ?: node.recipeTier
            val atTier = opts.filter { it.tier == tier }
            k.text(text("gui.gtcalcboard.config.row.energy"), x, y + 6, Theme.MUTED)
            tiers.draw(dialog, k, opts.map { it.tier }.distinct().map { t ->
                ClientDialogMachine.ChipRow.Chip(t.name, if (first?.tier == t) Toggle.ON else Toggle.OFF, Toggle.OFF, {
                    val same = opts.filter { it.tier == t }
                    set(node, same.firstOrNull { it.amperage == first?.amperage && it.kind == first?.kind } ?: same.firstOrNull { it.kind == EnergyHatch.Kind.NORMAL } ?: same.first(), count)
                }, null).apply { this.tier = t }
            }, x + LABEL_W, y + 3, w - LABEL_W, 15, 26)
            k.text(text("gui.gtcalcboard.config.row.amps"), x, y + 25, Theme.MUTED)
            amps.draw(dialog, k, atTier.map { h -> ClientDialogMachine.ChipRow.Chip(ampsLabel(h), if (first != null && h.amperage == first.amperage && h.kind == first.kind) Toggle.ON else Toggle.OFF, Toggle.OFF, { set(node, h, count) }) { listOf(line(Theme.TEXT, ChatFormatting.stripFormatting(h.getName()).orEmpty()), line(Theme.MUTED, h.getDescription())) } }, x + LABEL_W, y + 22, 150, 15, 30)
            val maxCount = CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node)
            var cx = k.text(text("gui.gtcalcboard.config.row.hatches"), x + 218, y + 25, Theme.MUTED) + 6
            for (n in ((1..maxCount).take(4) + (if (maxCount > 4) listOf(maxCount) else listOf())).distinct()) {
                val nw = k.font.width("$n") + 10
                k.tab("$n", cx, y + 22, nw, 15, if (installed.size == n) Toggle.ON else Toggle.OFF) { set(node, first ?: atTier.firstOrNull { it.kind == EnergyHatch.Kind.NORMAL } ?: atTier.firstOrNull(), n) }
                cx += nw + 3
            }
            if (node.isGenerator) return
            val runs = CompatGregtechHatches.EnergyCalculator.getPrimaryEnergyHatchTier(node)
            if (runs == null) {
                if (CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node)) k.textRight("⚠ " + text("gui.gtcalcboard.config.energy_none"), x + w, y + 25, Theme.OUTPUT)
                return
            }
            if (k.closeBox(x + w - 14, y + 22) { set(node, null, 0) }) dialog.deferredTooltip = listOf(line(Theme.TEXT, text("gui.gtcalcboard.config.energy_remove")))
            val lx = x + w - 20 - ClientGui.TierLabel.width(runs)
            ClientGui.TierLabel.draw(k.g, runs, lx, y + 24)
            k.textRight(text("gui.gtcalcboard.config.energy_runs_at"), lx - 4, y + 25, Theme.MUTED)
        }

        /** Takes out every energy hatch, then puts in count of pick. */
        fun set(node: CoreModelNode, pick: EnergyHatch?, count: Int) {
            val adapter = CoreMods.getAdapterForNode(node)
            for (h in CompatGregtechHatches.EnergyCalculator.energyHatches(node)) adapter.handleUninstallAddon(node, h)
            if (pick != null) repeat(count) { adapter.handleInstallAddon(node, pick, Toggle.OFF) }
        }
    }

    // ---- Installed add-ons ----
    /** One chip per installed add-on (energy hatches have their own row); a click takes it out. */
    class ActiveAddons(val dialog: ClientDialogMachine) {
        var scrollOffset = 0
        fun resetScroll() { scrollOffset = 0 }

        fun draw(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
            val active = node.addons.filter { it.category != Category.ENERGY_HATCH }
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
            for (a in node.addons.filter { it.category != Category.ENERGY_HATCH }) adapter.handleUninstallAddon(node, a)
            if (CompatStarTech.Threading.hasThreading(node)) {
                CompatStarTech.Threading.getThreadingConfig(node).helixCounts.clear()
                CompatStarTech.Threading.getThreadingConfig(node).reset()
            }
            node.addons.removeIf { it.category != Category.ENERGY_HATCH }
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
    /** One catalog card, worked out once per page. name is the list or grid name, subtitle is empty in list view. */
    class CardData(val addon: CoreCatalogAddon, val sample: ItemStack, val name: String, val tier: Voltage?, val badge: String, val subtitle: String, val installed: Toggle, val count: Int, val thermalFull: Toggle, val maxSlots: Int, val sameTypeTotal: Int)

    fun buildCardData(font: Font, node: CoreModelNode, addon: CoreCatalogAddon, cardW: Int, list: Toggle): CardData {
        val count = node.addons.count { it.id == addon.id }
        val installed = if (isResetCard(addon)) {
            // A reset card counts as installed while no add-on of its kind is
            val kind = if ("gtceu:rotor_standard" == addon.id) Category.ROTOR else Category.REFLECTOR
            node.addons.none { it.category == kind }
        }
        else { count > 0 }
        val thermalFull = addon.category == Category.THERMAL_AUGMENT && !addon.isThermalUpgradeKit && node.addons.count { it.category == Category.THERMAL_AUGMENT && !it.isThermalUpgradeKit } >= 3
        val tier = (addon as? CompatGregtechAddons.Hatch)?.tier ?: (addon as? EnergyHatch)?.tier
        val badge = if (tier != null) (addon as? EnergyHatch)?.takeIf { it.amperage > 2 }?.let { "${it.amperage}A" }.orEmpty() else ClientDialogMachine.addonBadge(node, addon).takeIf { it != text("gui.gtcalcboard.addon.subtitle.default") }.orEmpty()
        val name = if (list == Toggle.ON) ellipsize(font, addon.getName(), cardW - 60 - font.width(badge) - (tier?.let { ClientGui.TierLabel.width(it) + 4 } ?: 0)) else ellipsize(font, addon.getName().replace("Turbine Rotor", "Rotor").replace("Reflector", "Refl.").replace("Maintenance", "Maint.").replace("Advanced", "Adv.").replace("Borealic", "Boreal.").replace("Complex", "Compl."), cardW - 36)
        val subtitle = if (list == Toggle.ON) "" else ellipsize(font, ClientDialogMachine.addonSubtitle(node, addon), cardW - 28)
        val (maxSlots, sameTypeTotal) = when (addon.category) {
            Category.HATCH_BUS -> Pair(maxHatchSlots(node, addon), installedHatchesOfType(node, addon))
            Category.ENERGY_HATCH -> Pair(CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node), countAddons(node, addon.category))
            else -> Pair(0, 0)
        }
        return CardData(addon, addon.renderItemStack, name, tier, badge, subtitle, if (installed) Toggle.ON else Toggle.OFF, count, if (thermalFull) Toggle.ON else Toggle.OFF, maxSlots, sameTypeTotal)
    }

    fun renderCard(k: Kit, card: CardData, list: Toggle, bx: Int, by: Int, cardW: Int, cardH: Int, hover: Toggle) {
        val right = bx + cardW - 4
        if (list == Toggle.ON) {
            renderItem(k, card.sample, bx + 2, by + 1)
            k.text(card.name, bx + 22, by + 5, if (card.installed == Toggle.ON) Theme.POWER else Theme.TEXT)
            val bx2 = k.textRight(card.badge, right - 28, by + 5, Theme.MUTED)
            if (card.tier != null) ClientGui.TierLabel.draw(k.g, card.tier, bx2 - 4 - ClientGui.TierLabel.width(card.tier), by + 4)
            if (card.installed == Toggle.ON) { k.textRight(if (hover == Toggle.ON) "✕" else if (card.count > 1) "${card.count}x" else "✔", right, by + 5, if (hover == Toggle.ON) Theme.PROBLEM else Theme.POWER) }
            else { k.textRight("+", right, by + 5, if (hover == Toggle.ON) Theme.POWER else Theme.MUTED) }
            return
        }
        renderItem(k, card.sample, bx + 4, by + (cardH - 16) / 2)
        renderStatusMark(k, card, right, by + 4, hover)
        k.text(card.name, bx + 24, by + 5, Theme.TEXT)
        k.text(card.badge, if (card.tier == null) bx + 24 else bx + 28 + ClientGui.TierLabel.draw(k.g, card.tier, bx + 24, by + 18), by + 19, Theme.MUTED)
        k.text(card.subtitle, bx + 24, by + 33, Theme.FAINT)
    }

    /** Top-right mark of a grid card: installed count, add/remove hint, or "full". */
    fun renderStatusMark(k: Kit, card: CardData, right: Int, y: Int, hover: Toggle) {
        val count = card.count
        val cat = card.addon.category
        val thermal = cat == Category.THERMAL_AUGMENT && !card.addon.isThermalUpgradeKit
        if (cat != Category.ENERGY_HATCH && cat != Category.HATCH_BUS && !thermal) { if (card.installed == Toggle.ON) k.textRight(if (hover == Toggle.ON) "✕" else "✔", right, y, if (hover == Toggle.ON) Theme.PROBLEM else Theme.POWER) }
        else if (count > 1) { k.textRight("${count}x", right, y, Theme.POWER) }
        else if (count == 1) {
            val canAddMore = cat != Category.ENERGY_HATCH || card.sameTypeTotal < card.maxSlots
            k.textRight(if (hover == Toggle.OFF) "✔" else if (canAddMore) "+" else "✕", right, y, if (hover == Toggle.ON && !canAddMore) Theme.PROBLEM else Theme.POWER)
        }
        else if (cat == Category.HATCH_BUS && card.sameTypeTotal >= card.maxSlots) { k.textRight("${card.sameTypeTotal}/${card.maxSlots}", right, y, Theme.FAINT) }
        else if (thermal && card.thermalFull == Toggle.ON) { k.textRight("3/3", right, y, Theme.FAINT) }
    }

    fun catalogTooltip(node: CoreModelNode, addon: CoreCatalogAddon): List<Component> {
        val tooltip = baseTooltip(node, addon, Toggle.OFF)
        if (addon.category == Category.HATCH_BUS || addon.category == Category.ENERGY_HATCH) {
            val maxSlots = if (addon.category == Category.HATCH_BUS) maxHatchSlots(node, addon) else CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node)
            val used = if (addon.category == Category.HATCH_BUS) installedHatchesOfType(node, addon) else countAddons(node, addon.category)
            tooltip.add(line(Theme.MUTED, text("gui.gtcalcboard.addon.slots", used, maxSlots)))
            if (used < maxSlots) tooltip.add(line(Theme.POWER, text("gui.gtcalcboard.addon.click_add_one")))
            if (addon.category == Category.HATCH_BUS && used < maxSlots) tooltip.add(line(Theme.POWER, text("gui.gtcalcboard.addon.shift_click_fill", maxSlots)))
            tooltip.add(line(Theme.PROBLEM, text("gui.gtcalcboard.addon.right_click_remove_one")))
        } else if (!addon.isThermalUpgradeKit) {
            val installed = !isResetCard(addon) && CoreMods.getAdapterForNode(node).isAddonInstalled(node, addon)
            tooltip.add(if (installed) line(Theme.PROBLEM, text("gui.gtcalcboard.addon.click_remove")) else line(Theme.POWER, text("gui.gtcalcboard.addon.click_install")))
        }
        ClientDialogMachine.addDebugInfo(tooltip, addon)
        return tooltip
    }

    /** Left click installs (or toggles), right click removes one. Hatches and energy hatches stack up to their slot limit. */
    fun handleCardClick(node: CoreModelNode, addon: CoreCatalogAddon, button: Int) {
        val adapter = CoreMods.getAdapterForNode(node)
        val cat = addon.category
        var shift = Screen.hasShiftDown()
        val install = when {
            button == 1 -> false
            cat == Category.ENERGY_HATCH -> {
                shift = false
                adapter.getAddonInstalledCount(node, addon) == 0 || countAddons(node, cat) < CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node)
            }
            cat == Category.HATCH_BUS -> {
                val maxSlots = maxHatchSlots(node, addon)
                val sameTypeTotal = installedHatchesOfType(node, addon)
                if (shift) {
                    repeat(max(1, maxSlots - sameTypeTotal)) {
                        if (!adapter.canInstallAddon(node, addon)) return
                        adapter.handleInstallAddon(node, addon, Toggle.OFF)
                    }
                    return
                }
                sameTypeTotal < maxSlots
            }
            else -> cat == Category.MAGNET || cat == Category.THREADING || cat == Category.THERMAL_AUGMENT || !adapter.isAddonInstalled(node, addon)
        }
        if (install) adapter.handleInstallAddon(node, addon, if (shift) Toggle.ON else Toggle.OFF)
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
    /** "All", the categories this machine can use, then Recipe Override and Custom. */
    fun categoriesForFilter(node: CoreModelNode): List<Category?> {
        val adapter = CoreMods.getAdapterForNode(node)
        val activeCategories = HashSet<Category>()
        for (r in adapter.getResetAddonCards(node)) { if (adapter.isAddonCompatible(node, r)) activeCategories.add(r.category) }
        for (a in CoreCatalogAddon.Catalog.getInstance().getAllAddons()) { if (a.isCompatibleWith(node)) activeCategories.add(a.category) }
        val list = arrayListOf<Category?>(null)
        for (cat in CoreCatalogAddon.getRelevantCategories(node)) {
            if (cat == Category.CUSTOM || cat == Category.MANUAL_OVERRIDE || cat == Category.ENERGY_HATCH || list.contains(cat)) continue
            if (cat == Category.THREADING || cat == Category.MCF_MODULE || cat == Category.BACTERIA_STATS || (cat == Category.HEATER && CompatCreate.Properties.isCreateBoiler(node)) || activeCategories.contains(cat)) { list.add(cat) }
        }
        list.add(Category.MANUAL_OVERRIDE)
        list.add(Category.CUSTOM)
        return list
    }

    // ---- Hatch slots ----
    fun maxHatchSlots(node: CoreModelNode, addon: CoreCatalogAddon): Int {
        val type = hatchType(addon)
        val fluidOut = node.outputs.count { it.isFluid }
        val itemOut = node.outputs.count { it.isItem }
        val fluidIn = node.inputs.count { it.isFluid }
        val itemIn = node.inputs.count { it.isItem }
        var reqCount = when (type) {
            HatchType.FLUID_OUTPUT -> fluidOut
            HatchType.FLUID_INPUT -> fluidIn
            HatchType.ITEM_OUTPUT -> itemOut
            HatchType.ITEM_INPUT -> itemIn
            HatchType.DUAL_INPUT -> max(fluidIn, itemIn)
            HatchType.DUAL_OUTPUT -> max(fluidOut, itemOut)
            else -> 1
        }
        val mbId = node.machineIcon?.takeIf { CoreCatalogMultiblocks.isMultiblock(it) } ?: node.multiblockWorkstation
        val def = mbId?.let { CoreCatalogParts.Structures.getMatchingStructure(it, fluidOut, itemOut, fluidIn, itemIn) ?: CoreCatalogParts.Structures.getStructure(it) }
        if (def != null) {
            reqCount = max(reqCount, when (type) {
                HatchType.FLUID_OUTPUT -> def.outputHatchSlotCount
                HatchType.FLUID_INPUT -> def.inputHatchSlotCount
                HatchType.ITEM_OUTPUT -> def.outputBusSlotCount
                HatchType.ITEM_INPUT -> def.inputBusSlotCount
                else -> 1
            })
        }
        return max(1, reqCount)
    }

    fun installedHatchesOfType(node: CoreModelNode, addon: CoreCatalogAddon): Int {
        val type = hatchType(addon)
        return node.addons.count { it.category == Category.HATCH_BUS && hatchType(it) == type }
    }

    fun hatchType(addon: CoreCatalogAddon): HatchType {
        if (addon is CompatGregtechAddons.Hatch) return addon.hatchType
        CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, addon.itemIcon)?.let { return it.hatchType }
        val path = lower(addon.id)
        if (has(path, "input_hatch", "fluid_import")) return HatchType.FLUID_INPUT
        if (has(path, "output_bus", "export_bus")) return HatchType.ITEM_OUTPUT
        if (has(path, "input_bus", "import_bus")) return HatchType.ITEM_INPUT
        return HatchType.FLUID_OUTPUT
    }

    fun inCategory(addon: CoreCatalogAddon, sel: Category?, rel: List<Category?>?) = if (sel != null) addon.category == sel else (rel == null || rel.contains(addon.category))

    // ---- Add-on catalog view ----
    /** Searchable add-on catalog, in grid or list view. */
    class CatalogView(val dialog: ClientDialogMachine) {
        /** Card layout for the current view mode and size. */
        data class Grid(val list: Toggle, val cols: Int, val cardW: Int, val cardH: Int, val rowSpacing: Int, val visibleRows: Int, val maxRows: Int, val maxScroll: Int, val cardsPerPage: Int, val totalPages: Int, val searchW: Int)

        companion object {
            fun grid(width: Int, height: Int, totalCards: Int): Grid {
                val list = CoreStorage.getInstance().isAddonCatalogListView
                val gridW = width - 8
                val cols = if (list) 1 else max(3, (gridW + 4) / 124)
                val rowSpacing = if (list) 20 else 54
                val visibleRows = max(if (list) 4 else 2, (height - 22) / rowSpacing)
                val maxRows = Math.ceil(totalCards.toDouble() / cols).toInt()
                val cardsPerPage = cols * visibleRows
                val totalPages = max(1, Math.ceil(totalCards.toDouble() / cardsPerPage).toInt())
                return Grid(if (list) Toggle.ON else Toggle.OFF, cols, if (list) gridW else (gridW - (cols - 1) * 4) / cols, if (list) 18 else 50, rowSpacing, visibleRows, maxRows, max(0, maxRows - visibleRows), cardsPerPage, totalPages, max(50, width - 100 - (if (totalPages > 1) 76 else 0) - 48))
            }
        }

        var catalogScroll = 0
        var cachedFilteredCatalog: List<CoreCatalogAddon>? = null
        var cachedFilterCategories: List<Category?>? = null
        var pageCardCache: List<CardData>? = null
        /** What pageCardCache was built for: scroll, layout, result count and installed add-ons. */
        var pageCardKey: List<Any>? = null
        val searchBox = EditBox(Minecraft.getInstance().font, 0, 0, 160, 14, Component.translatable("gui.gtcalcboard.config.search_hint")).apply {
            setMaxLength(256)
            setHint(line(Theme.FAINT, text("gui.gtcalcboard.config.search_hint")))
            setResponder {
                catalogScroll = 0
                invalidateCache()
            }
        }

        fun init() {
            searchBox.value = ""
            searchBox.isFocused = false
            catalogScroll = 0
            invalidateCache()
        }

        fun invalidateCache() {
            cachedFilteredCatalog = null
            cachedFilterCategories = null
            pageCardCache = null
            dialog.energyRow.cache = null
        }

        fun categories(node: CoreModelNode) = cachedFilterCategories ?: categoriesForFilter(node).also { cachedFilterCategories = it }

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
                if (addon.category == Category.ENERGY_HATCH || !inCategory(addon, sel, rel) || !addon.isCompatibleWith(node)) continue
                if (q.isEmpty() || matches(addon.getName()) || matches(addon.getDescription()) || matches(addon.id)) filtered.add(addon)
            }
            // Reset cards first, then by category priority, tier or temperature, parallel, name and id
            filtered.sortWith(compareBy<CoreCatalogAddon> { !isResetCard(it) }.thenByDescending { it.category.priority }.thenBy { it.category.id }.thenBy { categorySpecificKey(it) }.thenBy { it.parallelMultiplier }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.getName() }.thenBy { it.id })
            cachedFilteredCatalog = filtered
            return filtered
        }

        fun draw(k: Kit, node: CoreModelNode, startX: Int, startY: Int, width: Int, height: Int) {
            if (!node.hasMultiblockOption() && !CoreMods.getAdapterForNode(node).supportsAddons(node)) {
                k.textCenter(text("gui.gtcalcboard.config.singleblock_no_addons"), startX + width / 2, startY + 12, Theme.MUTED)
                k.textCenter(text("gui.gtcalcboard.config.singleblock_custom_hint"), startX + width / 2, startY + 28, Theme.FAINT)
                return
            }
            val filtered = getFilteredCatalog(node)
            val gr = grid(width, height, filtered.size)
            catalogScroll = min(catalogScroll, gr.maxScroll)
            val currentPage = min(gr.totalPages, Math.ceil((catalogScroll + gr.visibleRows).toDouble() / gr.visibleRows).toInt())
            if (k.hover(startX, startY, width, height)) { dialog.wheel = DoubleConsumer { delta -> catalogScroll = clamp(catalogScroll - Math.signum(delta).toInt(), 0, gr.maxScroll) } }
            dialog.place(searchBox, startX + 2, startY, gr.searchW)
            // setValue runs the responder, which scrolls back to the top
            if (searchBox.value.isNotEmpty()) k.closeBox(startX + gr.searchW - 13, startY) { searchBox.value = "" }
            val viewBtnX = startX + gr.searchW + 4
            if (k.button(text(if (gr.list == Toggle.ON) "gui.gtcalcboard.config.view_mode.grid_btn" else "gui.gtcalcboard.config.view_mode.list_btn"), viewBtnX, startY, 32, 14, this::toggleListView)) { dialog.deferredTooltip = listOf(line(Theme.TEXT, text(if (gr.list == Toggle.ON) "gui.gtcalcboard.config.view_mode.list" else "gui.gtcalcboard.config.view_mode.grid"))) }
            if (gr.totalPages > 1) {
                val navX = viewBtnX + 36
                k.button("◀", navX, startY, 14, 14) { catalogScroll = max(0, catalogScroll - gr.visibleRows) }
                k.textCenter("$currentPage/${gr.totalPages}", navX + 38, startY + 3, Theme.MUTED)
                k.button("▶", navX + 62, startY, 14, 14) { catalogScroll = min(gr.maxScroll, catalogScroll + gr.visibleRows) }
            }
            renderScanStatus(k, startX + width - 2, startY)
            val gridStartY = startY + 18
            if (filtered.isEmpty()) {
                renderEmptyCatalog(k, node, startX, width, gridStartY + (gr.visibleRows * gr.cardH) / 2, gridStartY)
                return
            }
            pageCards(k.font, node, filtered, gr).forEachIndexed { i, card ->
                val bx = startX + (if (gr.list == Toggle.ON) 2 else (i % gr.cols) * (gr.cardW + 4))
                val by = gridStartY + (i / gr.cols) * gr.rowSpacing
                val hover = k.hit(bx, by, gr.cardW, gr.cardH) { handleCardClick(node, card.addon, dialog.button) }
                val full = card.installed == Toggle.OFF && card.thermalFull == Toggle.ON
                k.box(bx, by, gr.cardW, gr.cardH, if (full) Theme.SLOT else if (hover) Theme.CARD_LINE else if (card.installed == Toggle.ON) Theme.CARD else Theme.SLOT, if (full) Theme.LINE else if (card.installed == Toggle.ON) (if (hover) Theme.PROBLEM else Theme.SELECTED) else if (hover) Theme.HOVER_LINE else Theme.SLOT_LINE)
                renderCard(k, card, gr.list, bx, by, gr.cardW, gr.cardH, if (hover) Toggle.ON else Toggle.OFF)
                if (hover) dialog.deferredTooltip = catalogTooltip(node, card.addon)
            }
            // After the cards, so the bar wins where a list card runs under it
            if (gr.maxScroll > 0) {
                val sbH = gr.visibleRows * gr.rowSpacing - 4
                k.hit(startX + width - 8, gridStartY, 8, sbH) { catalogScroll = clamp(Math.round((k.mouseY - gridStartY).toFloat() / sbH * gr.maxScroll), 0, gr.maxScroll) }
                val sbX = startX + width - 5
                k.box(sbX, gridStartY, 4, sbH, Theme.SLOT, Theme.LINE)
                val thumbH = max(14, (sbH * (gr.visibleRows.toFloat() / gr.maxRows)).toInt())
                k.box(sbX, gridStartY + ((sbH - thumbH) * (catalogScroll.toFloat() / gr.maxScroll)).toInt(), 4, thumbH, Theme.CARD_LINE, Theme.HOVER_LINE)
            }
        }

        fun toggleListView() {
            val storage = CoreStorage.getInstance()
            storage.setAddonCatalogListView(if (storage.isAddonCatalogListView) Toggle.OFF else Toggle.ON)
            storage.saveForCurrentContext()
            catalogScroll = 0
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

        /** The cards of the page in view, built again only when the scroll, layout, results or add-ons change. */
        fun pageCards(font: Font, node: CoreModelNode, filtered: List<CoreCatalogAddon>, gr: Grid): List<CardData> {
            val key = listOf<Any>(catalogScroll, gr, filtered.size, node.addons.hashCode())
            pageCardCache?.let { if (key == pageCardKey) return it }
            val startIndex = catalogScroll * gr.cols
            val cards = (startIndex until min(filtered.size, startIndex + gr.cardsPerPage)).map { buildCardData(font, node, filtered[it], gr.cardW, gr.list) }
            pageCardCache = cards
            pageCardKey = key
            return cards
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
