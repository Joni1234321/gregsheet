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
    /** Parts chosen in their own rows (energy hatches, buses and hatches) or in the header (coils, reflectors): the catalog leaves them out. */
    val ROW_CATEGORIES = setOf(Category.ENERGY_HATCH, Category.HATCH_BUS, Category.COIL, Category.REFLECTOR)
    /** Room for a row's name on the left. */
    const val LABEL_W = 60
    /** Catalog card size: two lines, the icon on the left. */
    const val CARD_H = 34
    const val CARD_MIN_W = 150
    /** The bus and hatch kinds the Tier row fills. */
    val TYPES = setOf(HatchType.ITEM_INPUT, HatchType.ITEM_OUTPUT, HatchType.FLUID_INPUT, HatchType.FLUID_OUTPUT)

    // ---- Tier ----
    /** The tier word in an add-on's id ("gtceu:hv_muffler_hatch" is HV), or null. */
    fun tierOf(addon: CoreCatalogAddon) = Voltage.entries.lastOrNull { hasWord(lower(addon.id.substringAfter(':')), lower(it.name)) }
    /** The id without its tier word: the same for every tier of one part. */
    fun groupKey(addon: CoreCatalogAddon) = lower(addon.id).split('_', ':').filter { w -> Voltage.entries.none { lower(it.name) == w } }.joinToString("_")

    /** One tier for a multiblock's parts: the energy hatches (with amps and how many), the buses and hatches, and tiered parts such as the muffler. */
    class TierRow(val dialog: ClientDialogMachine) {
        val tiers = ClientDialogMachine.ChipRow()
        val amps = ClientDialogMachine.ChipRow()
        /** One energy hatch per tier, amps and kind that this machine takes, lowest first; built again after each change. */
        var energyCache: List<EnergyHatch>? = null
        /** The plain and ME buses and hatches this machine takes, lowest tier first. */
        var hatchCache: List<CompatGregtechAddons.Hatch>? = null
        fun invalidate() {
            energyCache = null
            hatchCache = null
        }

        fun energyOptions(node: CoreModelNode) = energyCache ?: CoreCatalogAddon.Catalog.getInstance().getAllAddons().filterIsInstance<EnergyHatch>().filter { it.isCompatibleWith(node) }.sortedWith(compareBy<EnergyHatch>({ it.tier }, { it.amperage }, { it.kind })).distinctBy { Triple(it.tier, it.amperage, it.kind) }.also { energyCache = it }
        fun hatchOptions(node: CoreModelNode) = hatchCache ?: CoreCatalogAddon.Catalog.getInstance().getAllAddons().filterIsInstance<CompatGregtechAddons.Hatch>().filter { it.hatchType in TYPES && !has(lower(it.id), "stocking", "pattern", "buffer", "tag") && it.isCompatibleWith(node) }.sortedBy { it.tier }.also { hatchCache = it }
        fun shows(node: CoreModelNode) = node.isMultiblock && (energyOptions(node).isNotEmpty() || hatchOptions(node).isNotEmpty())
        fun buses(node: CoreModelNode) = node.addons.filterIsInstance<CompatGregtechAddons.Hatch>()
        /** The tier the parts follow: the energy hatches', else the plain buses'. */
        fun current(node: CoreModelNode) = CompatGregtechHatches.EnergyCalculator.energyHatches(node).firstOrNull()?.tier ?: buses(node).firstOrNull { it.isME == Toggle.OFF }?.tier
        fun ampsLabel(h: EnergyHatch) = "${h.amperage}A" + if (h.kind == EnergyHatch.Kind.LASER) " " + text("gui.gtcalcboard.config.energy_laser") else ""
        /** How many of each kind the recipe needs: one item bus each way, one hatch per fluid. */
        fun needed(node: CoreModelNode) = mapOf(HatchType.ITEM_INPUT to min(1, node.inputs.count { it.isItem }), HatchType.ITEM_OUTPUT to min(1, node.outputs.count { it.isItem }), HatchType.FLUID_INPUT to node.inputs.count { it.isFluid }, HatchType.FLUID_OUTPUT to node.outputs.count { it.isFluid })

        fun draw(k: Kit, node: CoreModelNode, x: Int, y: Int, w: Int) {
            val energy = energyOptions(node)
            val installed = CompatGregtechHatches.EnergyCalculator.energyHatches(node)
            val first = installed.firstOrNull()
            val tier = current(node)
            val me = if (buses(node).firstOrNull()?.isME == Toggle.ON) Toggle.ON else Toggle.OFF
            k.text(text("gui.gtcalcboard.config.row.tier"), x, y + 6, Theme.MUTED)
            tiers.draw(dialog, k, (energy.map { it.tier } + hatchOptions(node).filter { it.isME == Toggle.OFF }.map { it.tier }).distinct().sorted().map { t -> ClientDialogMachine.ChipRow.Chip(t.name, if (tier == t) Toggle.ON else Toggle.OFF, Toggle.OFF, { pickTier(node, t) }, null).apply { this.tier = t } }, x + LABEL_W, y + 3, w - LABEL_W, 15, 26)
            k.text(text("gui.gtcalcboard.config.row.amps"), x, y + 25, Theme.MUTED)
            val atTier = energy.filter { it.tier == (tier ?: node.targetTier ?: node.recipeTier) }
            val count = max(1, installed.size)
            amps.draw(dialog, k, atTier.map { h -> ClientDialogMachine.ChipRow.Chip(ampsLabel(h), if (first != null && h.amperage == first.amperage && h.kind == first.kind) Toggle.ON else Toggle.OFF, Toggle.OFF, { setEnergy(node, h, count) }) { listOf(line(Theme.TEXT, ChatFormatting.stripFormatting(h.getName()).orEmpty()), line(Theme.MUTED, h.getDescription())) } }, x + LABEL_W, y + 22, 120, 15, 30)
            var cx = k.text(text("gui.gtcalcboard.config.row.energy_hatches"), x + LABEL_W + 128, y + 25, Theme.MUTED) + 6
            val maxCount = CompatGregtechHatches.EnergyCalculator.getMaxAllowedEnergyHatches(node)
            if (energy.isNotEmpty()) {
                for (n in ((1..maxCount).take(4) + (if (maxCount > 4) listOf(maxCount) else listOf())).distinct()) {
                    val nw = k.font.width("$n") + 10
                    k.tab("$n", cx, y + 22, nw, 15, if (installed.size == n) Toggle.ON else Toggle.OFF) { setEnergy(node, first ?: atTier.firstOrNull { it.kind == EnergyHatch.Kind.NORMAL } ?: atTier.firstOrNull(), n) }
                    cx += nw + 3
                }
            }
            if (hatchOptions(node).any { it.isME == Toggle.ON }) {
                val label = text("gui.gtcalcboard.config.me_buses")
                if (k.tab(label, cx + 8, y + 22, k.font.width(label) + 12, 15, me) { setBuses(node, tier, me.other()) }) dialog.deferredTooltip = listOf(line(Theme.TEXT, label), line(Theme.MUTED, text("gui.gtcalcboard.config.me_buses_tip")))
            }
            if (k.closeBox(x + w - 14, y + 22) {
                setEnergy(node, null, 0)
                setBuses(node, null, Toggle.OFF)
            }) dialog.deferredTooltip = listOf(line(Theme.TEXT, text("gui.gtcalcboard.config.tier_remove")))
            if (node.isGenerator) return
            val runs = CompatGregtechHatches.EnergyCalculator.getPrimaryEnergyHatchTier(node)
            if (runs == null) {
                if (CompatGregtechHatches.EnergyCalculator.requiresEnergyHatch(node)) k.textRight("⚠ " + text("gui.gtcalcboard.config.energy_none"), x + w - 20, y + 25, Theme.OUTPUT)
                return
            }
            val lx = x + w - 20 - ClientGui.TierLabel.width(runs)
            ClientGui.TierLabel.draw(k.g, runs, lx, y + 24)
            k.textRight(text("gui.gtcalcboard.config.energy_runs_at"), lx - 4, y + 25, Theme.MUTED)
        }

        /** Everything that follows the tier moves to t: energy hatches (same amps and count), buses and hatches, and tiered parts such as the muffler. */
        fun pickTier(node: CoreModelNode, t: Voltage) {
            val installed = CompatGregtechHatches.EnergyCalculator.energyHatches(node)
            val first = installed.firstOrNull()
            val same = energyOptions(node).filter { it.tier == t }
            (same.firstOrNull { it.amperage == first?.amperage && it.kind == first?.kind } ?: same.firstOrNull { it.kind == EnergyHatch.Kind.NORMAL } ?: same.firstOrNull())?.let { setEnergy(node, it, max(1, installed.size)) }
            setBuses(node, t, if (buses(node).firstOrNull()?.isME == Toggle.ON) Toggle.ON else Toggle.OFF)
            val adapter = CoreMods.getAdapterForNode(node)
            for (a in node.addons.filter { it.category !in ROW_CATEGORIES && tierOf(it) != null && tierOf(it) != t }) {
                val key = groupKey(a)
                CoreCatalogAddon.Catalog.getInstance().getAllAddons().firstOrNull { groupKey(it) == key && tierOf(it) == t && it.isCompatibleWith(node) }?.let {
                    adapter.handleUninstallAddon(node, a)
                    adapter.handleInstallAddon(node, it, Toggle.OFF)
                }
            }
        }

        /** Takes out every energy hatch, then puts in count of pick. */
        fun setEnergy(node: CoreModelNode, pick: EnergyHatch?, count: Int) {
            val adapter = CoreMods.getAdapterForNode(node)
            for (h in CompatGregtechHatches.EnergyCalculator.energyHatches(node)) adapter.handleUninstallAddon(node, h)
            if (pick != null) repeat(count) { adapter.handleInstallAddon(node, pick, Toggle.OFF) }
        }

        /** Takes out every bus and hatch, then puts in what the recipe needs: the ME ones, or the plain ones of this tier (none for a null tier). */
        fun setBuses(node: CoreModelNode, tier: Voltage?, me: Toggle) {
            val adapter = CoreMods.getAdapterForNode(node)
            for (h in node.addons.filter { it.category == Category.HATCH_BUS }) adapter.handleUninstallAddon(node, h)
            val from = hatchOptions(node).filter { if (me == Toggle.ON) it.isME == Toggle.ON else it.isME == Toggle.OFF && it.tier == tier }
            for ((type, count) in needed(node)) { from.firstOrNull { it.hatchType == type }?.let { h -> repeat(count) { adapter.handleInstallAddon(node, h, Toggle.OFF) } } }
        }
    }

    // ---- Installed add-ons ----
    /** One chip per installed add-on (energy hatches have their own row); a click takes it out. */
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
        val name = if (tier == null) addon.getName() else addon.getName().replace(Regex("^" + tier.name + " ", RegexOption.IGNORE_CASE), "")
        val badge = ClientDialogMachine.addonBadge(node, addon).takeIf { it != text("gui.gtcalcboard.addon.subtitle.default") && it != "⚡" + tier?.name }.orEmpty()
        return CardData(addon, ellipsize(font, name, w - 38), tier, ellipsize(font, badge, w - 28 - (tier?.let { ClientGui.TierLabel.width(it) + 4 } ?: 0)), if (installed) Toggle.ON else Toggle.OFF, count, if (thermalFull) Toggle.ON else Toggle.OFF)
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
    /** "All", the categories this machine can use, then Recipe Override and Custom. */
    fun categoriesForFilter(node: CoreModelNode): List<Category?> {
        val adapter = CoreMods.getAdapterForNode(node)
        val activeCategories = HashSet<Category>()
        for (r in adapter.getResetAddonCards(node)) { if (adapter.isAddonCompatible(node, r)) activeCategories.add(r.category) }
        for (a in CoreCatalogAddon.Catalog.getInstance().getAllAddons()) { if (a.isCompatibleWith(node)) activeCategories.add(a.category) }
        val list = arrayListOf<Category?>(null)
        for (cat in CoreCatalogAddon.getRelevantCategories(node)) {
            if (cat == Category.CUSTOM || cat == Category.MANUAL_OVERRIDE || cat == Category.STRUCTURE || cat in ROW_CATEGORIES || list.contains(cat)) continue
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
            dialog.tierRow.invalidate()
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
                if (addon.category in ROW_CATEGORIES || !inCategory(addon, sel, rel) || !addon.isCompatibleWith(node)) continue
                if (q.isEmpty() || matches(addon.getName()) || matches(addon.getDescription()) || matches(addon.id)) filtered.add(addon)
            }
            // Reset cards first, then by category priority, tier or temperature, parallel, name and id
            filtered.sortWith(compareBy<CoreCatalogAddon> { !isResetCard(it) }.thenByDescending { it.category.priority }.thenBy { it.category.id }.thenBy { categorySpecificKey(it) }.thenBy { it.parallelMultiplier }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.getName() }.thenBy { it.id })
            // The tiers of one part are one card: the installed one, else the one nearest the machine's tier
            val tier = (dialog.tierRow.current(node) ?: node.targetTier ?: node.recipeTier).ordinal
            return filtered.groupBy { if (tierOf(it) == null) it.id else groupKey(it) }.values.map { group -> group.firstOrNull { a -> node.addons.any { it.id == a.id } } ?: group.minBy { Math.abs((tierOf(it)?.ordinal ?: tier) - tier) } }.also { cachedFilteredCatalog = it }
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
