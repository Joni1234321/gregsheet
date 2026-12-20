package com.gtceu.calcboard.compat
import com.gtceu.calcboard.compat.CompatGregtechAddons.Hatch.HatchType
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogParts.Category
import com.gtceu.calcboard.core.CoreCatalogParts.HatchTierMode
import com.gtceu.calcboard.core.CoreCatalogParts.StructureDef
import com.gtceu.calcboard.core.CoreCatalogParts.StructurePart
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.ThreadingHelix
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.lower
import java.util.EnumMap
import java.util.EnumSet
import net.minecraft.resources.ResourceLocation
/** GTCEu multiblock parts lists (BOM): structure parts, hatch sizing, coils, helixes and casing reduction. */
object CompatGregtechParts {
    val STEAM_INPUT_HATCH_ID: ResourceLocation = id("gtceu:steam_input_hatch")!!
    val STEAM_HATCH_ID: ResourceLocation = id("gtceu:steam_hatch")!!
    val STEAM_INPUT_BUS_ID: ResourceLocation = id("gtceu:steam_input_bus")!!
    val STEAM_OUTPUT_BUS_ID: ResourceLocation = id("gtceu:steam_output_bus")!!
    val MAINTENANCE_HATCH_ID: ResourceLocation = id("gtceu:maintenance_hatch")!!

    /** The four kinds of bus and hatch slot a multiblock has. */
    enum class IoKind(val idSuffix: String, val steamAbility: String, val deficitKey: String) {
        ITEM_IN("_input_bus", "STEAM_IMPORT_ITEMS", "item_input_slot_deficit"), ITEM_OUT("_output_bus", "STEAM_EXPORT_ITEMS", "item_slot_deficit"), FLUID_IN("_input_hatch", "STEAM_IMPORT_FLUIDS", "fluid_input_slot_deficit"), FLUID_OUT("_output_hatch", "STEAM_EXPORT_FLUIDS", "fluid_slot_deficit");
        val isBus get() = this == ITEM_IN || this == ITEM_OUT
        /** How many slots of this kind the node's recipe has. */
        fun recipeSlots(node: CoreModelNode) = (if (this == ITEM_IN || this == FLUID_IN) node.inputs else node.outputs).count { if (isBus) it.isItem else it.isFluid }

        companion object {
            /** The slot kinds a bus or hatch of this type fills. */
            fun of(type: HatchType): List<IoKind> = when (type) {
                HatchType.ITEM_INPUT -> listOf(ITEM_IN)
                HatchType.ITEM_OUTPUT -> listOf(ITEM_OUT)
                HatchType.FLUID_INPUT -> listOf(FLUID_IN)
                HatchType.FLUID_OUTPUT -> listOf(FLUID_OUT)
                HatchType.DUAL_INPUT, HatchType.ME_PATTERN_PROVIDER -> listOf(ITEM_IN, FLUID_IN)
                HatchType.DUAL_OUTPUT -> listOf(ITEM_OUT, FLUID_OUT)
                else -> listOf()
            }
        }
    }

    fun isSteamInputHatchId(id: ResourceLocation?) = id == STEAM_INPUT_HATCH_ID || id == STEAM_HATCH_ID
    fun isSteamBusId(id: ResourceLocation?) = id == STEAM_INPUT_BUS_ID || id == STEAM_OUTPUT_BUS_ID
    /** A hatch/bus part named after its item. */
    fun named(id: ResourceLocation, amount: Int) = StructurePart(id, CoreCatalogParts.Names.resolve(id, CoreCatalogParts.Structures.formatMachineName(id.path)), amount, Category.HATCH_BUS)
    fun addonPart(addon: CoreCatalogAddon, amount: Int) = StructurePart(addon.itemIcon, addon.getName(), amount, Category.HATCH_BUS)
    fun steamInputHatch() = StructurePart(STEAM_INPUT_HATCH_ID, CoreCatalogParts.Names.resolve(STEAM_INPUT_HATCH_ID, "Steam Input Hatch"), 1, Category.HATCH_BUS)
    fun maintenancePart(equippedMaint: CoreCatalogAddon?, amount: Int) = if (equippedMaint?.itemIcon != null) addonPart(equippedMaint, amount) else StructurePart(MAINTENANCE_HATCH_ID, CoreCatalogParts.Names.resolve(MAINTENANCE_HATCH_ID, "Maintenance Hatch"), amount, Category.HATCH_BUS)

    fun isSteamMachine(node: CoreModelNode, def: StructureDef?): Boolean {
        if (node.steamMode.isSteam || CoreCatalogMultiblocks.isSteamMultiblock(node) || CoreCatalogMultiblocks.isSteamMultiblock(node.machineIcon) || CoreCatalogMultiblocks.isSteamMultiblock(node.multiblockWorkstation)) return true
        if (def == null) return false
        if (CoreCatalogMultiblocks.isSteamMultiblock(def.controllerId) || def.supportsAbility("STEAM") || IoKind.entries.any { def.supportsAbility(it.steamAbility) }) return true
        return def.parts.any { isSteamInputHatchId(it.itemId) || isSteamBusId(it.itemId) }
    }

    @JvmStatic fun resolveGTMultiblockParts(node: CoreModelNode?, dualLowerTierEnergyHatches: Toggle?, tierMode: HatchTierMode?): List<StructurePart> {
        if (node == null) return listOf()
        val machineId = node.machineIcon ?: node.availableWorkstations.firstOrNull() ?: return listOf()
        // Hatches the player equipped lower how many slots the matching structure must offer.
        val req = EnumMap<IoKind, Int>(IoKind::class.java)
        for (kind in IoKind.entries) req[kind] = kind.recipeSlots(node)
        val isDT = CompatGregtechAddons.Compatibility.DISTILLATION_TOWER_ID == machineId
        for (gh in node.addons.filterIsInstance<CompatGregtechAddons.Hatch>()) {
            if (gh.hatchType == HatchType.ME_PATTERN_PROVIDER) {
                req[IoKind.FLUID_IN] = 1
                req[IoKind.ITEM_IN] = 1
                continue
            }
            for (kind in IoKind.of(gh.hatchType)) { if (!(isDT && kind == IoKind.FLUID_OUT)) req[kind] = Math.max(1, 1 + Math.max(0, req.getValue(kind) - gh.slotCapacity)) }
        }
        val def = (listOf(machineId) + node.availableWorkstations).firstNotNullOfOrNull { CoreCatalogParts.Structures.getMatchingStructure(it, req.getValue(IoKind.FLUID_OUT), req.getValue(IoKind.ITEM_OUT), req.getValue(IoKind.FLUID_IN), req.getValue(IoKind.ITEM_IN)) }
        val tier = node.targetTier ?: Voltage.LV
        val isSteam = if (isSteamMachine(node, def)) Toggle.ON else Toggle.OFF
        val list = if (def == null) resolvePartsWithoutStructure(node, tier, isSteam, dualLowerTierEnergyHatches) else PartsBuild(node, def, tier, isSteam, dualLowerTierEnergyHatches, tierMode).build()
        return if (CompatGregtechCombustion.isModularCombustionFrame(node)) appendMCFModuleParts(node, list) else list
    }

    fun determineHatchTier(machineTier: Voltage, tierMode: HatchTierMode?) = when (tierMode ?: HatchTierMode.MATCH_MACHINE) {
        HatchTierMode.FORCE_LV, HatchTierMode.AUTO_MINIMUM -> Voltage.LV
        HatchTierMode.FORCE_MV -> Voltage.MV
        HatchTierMode.FORCE_HV -> Voltage.HV
        HatchTierMode.MATCH_MACHINE -> machineTier
    }

    /** Parts for a machine with no known structure: the controller, its power input and its addons. */
    fun resolvePartsWithoutStructure(node: CoreModelNode, tier: Voltage, isSteam: Toggle, dualLowerTierEnergyHatches: Toggle?): List<StructurePart> {
        val list = ArrayList<StructurePart>()
        val adapter = CoreMods.getAdapterForNode(node)
        val machineId = (adapter.getWorkstationForTier(node, tier) ?: node.machineIcon)?.takeIf { adapter.isLikelyMachineOrStructure(node, it) } ?: return list
        list.add(StructurePart(machineId, CoreCatalogParts.Names.resolve(machineId, CoreCatalogParts.Structures.formatMachineName(machineId.path)), 1, Category.CONTROLLER))
        if (isSteam == Toggle.ON) { list.add(steamInputHatch()) }
        else if (node.energyType == Energy.ELECTRIC_EU) { list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), if (dualLowerTierEnergyHatches == Toggle.ON) 2 else 1)) }
        for (addon in node.addons) { if (addon.itemIcon != null) list.add(addonPart(addon, 1)) }
        return list
    }

    fun countHatches(parts: List<StructurePart>) = parts.filter { it.category == Category.HATCH_BUS }.sumOf { it.amount }

    /** Takes casings away for each hatch added beyond the structure's own, or adds them back for each one fewer. */
    fun adjustPrimaryCasing(list: MutableList<StructurePart>, def: StructureDef, baseHatchCount: Int) {
        val extraHatches = countHatches(list) - baseHatchCount
        if (extraHatches == 0) return
        val idx = list.indices.filter { list[it].category == Category.CASING && list[it].amount > 0 && (def.isCandidateBlock(list[it].itemId) || isReplaceableCasing(list[it].itemId)) }.maxByOrNull { list[it].amount } ?: return
        val primaryCasing = list[idx]
        val adjustedAmount = Math.max(0, primaryCasing.amount - extraHatches)
        if (adjustedAmount > 0) { list[idx] = StructurePart(primaryCasing.itemId, primaryCasing.displayName, adjustedAmount, Category.CASING) }
        else { list.removeAt(idx) }
    }

    /** The parts list for one machine with a known structure, built in steps. */
    class PartsBuild(val node: CoreModelNode, val def: StructureDef, val tier: Voltage, val isSteam: Toggle, val dualLowerTierEnergyHatches: Toggle?, val tierMode: HatchTierMode?) {
        val list = ArrayList<StructurePart>()
        val customHatches = ArrayList<CoreCatalogAddon>()
        /**
         * Per slot kind: slots the recipe uses, slots still needed after the player's own hatches,
         * whether the player added a hatch of that kind, and whether the structure already had a slot for it.
         */
        val recipeCount = EnumMap<IoKind, Int>(IoKind::class.java)
        val needed = EnumMap<IoKind, Int>(IoKind::class.java)
        val custom: MutableSet<IoKind> = EnumSet.noneOf(IoKind::class.java)
        val handled: MutableSet<IoKind> = EnumSet.noneOf(IoKind::class.java)
        val equippedCoil = node.addons.firstOrNull { it.category === CoreCatalogAddon.Category.COIL }
        val equippedMaint = node.addons.firstOrNull { it.category === CoreCatalogAddon.Category.MAINTENANCE && !lower(it.id).contains("muffler") }
        val equippedMuffler = node.addons.lastOrNull { it.category === CoreCatalogAddon.Category.MAINTENANCE && lower(it.id).contains("muffler") }
        val equippedParallel = node.addons.firstOrNull { it.category === CoreCatalogAddon.Category.PARALLEL }
        val equippedEnergyHatches = node.addons.filter { it.category === CoreCatalogAddon.Category.ENERGY_HATCH }
        val equippedHelixes: Map<ThreadingHelix, Int>? = if (node.hasThreading() && CompatStarTech.Threading.getThreadingConfig(node).totalHelixCount > 0) CompatStarTech.Threading.getThreadingConfig(node).helixCounts else null
        var handledEnergyHatch = Toggle.OFF
        var handledMaint = Toggle.OFF
        var handledParallel = Toggle.OFF
        var handledHelixes = Toggle.OFF

        init {
            for (kind in IoKind.entries) recipeCount[kind] = kind.recipeSlots(node)
            needed.putAll(recipeCount)
            // Each hatch the player added is counted, and lowers how many standard hatches are still needed.
            for (addon in node.addons) {
                val h = when {
                    addon is CompatGregtechAddons.Hatch -> addon
                    addon.category === CoreCatalogAddon.Category.HATCH_BUS -> CompatGregtechHatches.Hatches.extractStatsFromMachineDef(null, addon.itemIcon)?.let { CompatGregtechAddons.Hatch(addon.id, addon.getName(), addon.getDescription(), addon.itemIcon, it.hatchType, it.tier, it.slotCapacity, it.tankCapacityMB, it.isME) } ?: CompatGregtechAddons.Hatch(addon.id, addon.getName(), addon.getDescription(), addon.itemIcon)
                    else -> continue
                }
                customHatches.add(h)
                for (kind in IoKind.of(h.hatchType)) {
                    custom.add(kind)
                    needed[kind] = Math.max(0, needed.getValue(kind) - (if (h.hatchType == HatchType.ME_PATTERN_PROVIDER) Int.MAX_VALUE else h.slotCapacity))
                }
            }
        }

        fun build(): List<StructurePart> {
            for (part in def.parts) placeStructurePart(part)
            appendCounted(list, customHatches)
            // Helixes and parallel hatches the player equipped that the structure has no slot for.
            if (handledHelixes == Toggle.OFF && equippedHelixes != null) appendHelixes(equippedHelixes)
            if (handledParallel == Toggle.OFF && equippedParallel?.itemIcon != null) list.add(addonPart(equippedParallel, 1))
            val baseHatchCount = countHatches(def.parts)
            addMissingParts(baseHatchCount)
            adjustPrimaryCasing(list, def, baseHatchCount)
            return list
        }

        /** Adds one slot of the structure, swapped for what the player equipped where that applies. */
        fun placeStructurePart(part: StructurePart) {
            val itemId = part.itemId
            val path = if (itemId != null) lower(itemId.path) else ""
            if (path.contains("parallel")) {
                if (equippedParallel?.itemIcon != null) {
                    handledParallel = Toggle.ON
                    list.add(addonPart(equippedParallel, part.amount))
                }
            }
            else if (has(path, "data_access", "computing_data", "optical_data", "object_holder")) { if (itemId != null && node.addons.any { itemId == it.itemIcon }) list.add(part) }
            else if (path.contains("helix")) {
                if (handledHelixes == Toggle.OFF) {
                    handledHelixes = Toggle.ON
                    if (blank(equippedHelixes)) { list.add(part) }
                    else {
                        val totalEquipped = appendHelixes(equippedHelixes!!)
                        if (totalEquipped < part.amount) list.add(StructurePart(part.itemId, part.displayName, part.amount - totalEquipped, Category.COIL))
                    }
                }
            }
            else if (part.category == Category.COIL || CompatGregtechHardware.Coils.isHeatingCoil(itemId)) { list.add(if (equippedCoil?.itemIcon != null && def.coilSlotCount > 0) StructurePart(equippedCoil.itemIcon, equippedCoil.getName(), part.amount, Category.COIL) else part) }
            else if ((path.contains("energy") && path.contains("hatch")) || (path.contains("power") && path.contains("hatch")) || has(path, "laser_target", "laser_source")) {
                handledEnergyHatch = Toggle.ON
                if (!placeSteamOrEquippedEnergy()) list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), if (dualLowerTierEnergyHatches == Toggle.ON) Math.max(2, part.amount * 2) else part.amount))
            }
            else if (has(path, "input_bus", "import_bus", "item_import")) { addIoPart(IoKind.ITEM_IN, part) }
            else if (has(path, "output_bus", "export_bus", "item_export")) { addIoPart(IoKind.ITEM_OUT, part) }
            else if (has(path, "input_hatch", "fluid_import")) { addIoPart(IoKind.FLUID_IN, part) }
            else if (has(path, "output_hatch", "fluid_export")) { addIoPart(IoKind.FLUID_OUT, part) }
            else if (path.contains("maintenance")) {
                handledMaint = Toggle.ON
                if (isSteam == Toggle.OFF) list.add(maintenancePart(equippedMaint, part.amount))
            }
            else if (path.contains("muffler")) { list.add(if (equippedMuffler?.itemIcon != null) addonPart(equippedMuffler, part.amount) else named(tieredId(if (tier < Voltage.LV) Voltage.LV else tier, "_muffler_hatch"), part.amount)) }
            else { list.add(part) }
        }

        /** Steam machines take a steam hatch and equipped energy hatches replace the default; false if neither applies. */
        fun placeSteamOrEquippedEnergy(): Boolean {
            if (isSteam == Toggle.ON) { if (list.none { isSteamInputHatchId(it.itemId) }) list.add(steamInputHatch()) }
            else if (equippedEnergyHatches.isNotEmpty()) { appendCounted(list, equippedEnergyHatches) }
            else { return false }
            return true
        }

        /**
         * Adds a bus or hatch of one slot kind: in place of the structure's [part], or, with no part, one the structure
         * lacks. With the player's own hatches of that kind (or no part) it covers only the slots still needed.
         */
        fun addIoPart(kind: IoKind, part: StructurePart?) {
            val partId = part?.itemId
            if (part != null) handled.add(kind)
            val steam = isSteam == Toggle.ON || def.supportsAbility(kind.steamAbility) || (kind == IoKind.FLUID_IN && def.supportsAbility("STEAM")) || (if (kind.isBus) isSteamBusId(partId) else kind == IoKind.FLUID_IN && isSteamInputHatchId(partId))
            val exact = part == null || kind in custom
            val count = if (exact) needed.getValue(kind) else recipeCount.getValue(kind)
            val id: ResourceLocation
            val amount: Int
            if (kind.isBus) {
                val busTier = if (tierMode == HatchTierMode.AUTO_MINIMUM) (if (count <= 4) Voltage.LV else if (count <= 9) Voltage.MV else Voltage.HV) else determineHatchTier(tier, tierMode)
                val slotsPerBus = if (steam) 4 else Math.max(1, CompatGregtechHatches.Hatches.getBusSlotCount(busTier))
                id = if (steam) (if (kind == IoKind.ITEM_IN) STEAM_INPUT_BUS_ID else STEAM_OUTPUT_BUS_ID) else tieredId(busTier, kind.idSuffix)
                val buses = Math.ceil(count.toDouble() / slotsPerBus.toDouble()).toInt()
                amount = if (exact || count > 0) buses else part!!.amount
            }
            else {
                id = if (steam) partId?.takeIf { isSteamInputHatchId(it) } ?: STEAM_INPUT_HATCH_ID else tieredId(determineHatchTier(tier, tierMode), kind.idSuffix)
                amount = if (exact) count else Math.max(part!!.amount, count)
            }
            if (!exact || amount > 0) list.add(named(id, amount))
        }

        fun appendHelixes(helixes: Map<ThreadingHelix, Int>): Int {
            var total = 0
            for ((helix, count) in helixes) {
                if (count <= 0) continue
                total += count
                list.add(StructurePart(helix.id, helix.englishName, count, Category.COIL))
            }
            return total
        }

        /** Adds the hatches and buses the recipe needs that the structure did not list. */
        fun addMissingParts(baseHatchCount: Int) {
            if (handledEnergyHatch == Toggle.OFF && !placeSteamOrEquippedEnergy() && baseHatchCount == 0 && !node.isGenerator && node.energyType != Energy.NONE && node.energyType != Energy.KINETIC_SU) list.add(named(resolveEnergyHatchId(tier, dualLowerTierEnergyHatches), if (dualLowerTierEnergyHatches == Toggle.ON) 2 else 1))
            for (kind in IoKind.entries) { if (kind !in handled && needed.getValue(kind) > 0 && kind !in custom) addIoPart(kind, null) }
            if (handledMaint == Toggle.OFF && isSteam == Toggle.OFF && (equippedMaint?.itemIcon != null || (baseHatchCount == 0 && node.energyType != Energy.NONE))) list.add(maintenancePart(equippedMaint, 1))
        }
    }

    /** One part per distinct item, counting how many of the addons use it. */
    fun appendCounted(list: MutableList<StructurePart>, addons: List<CoreCatalogAddon>) {
        val counts = LinkedHashMap<ResourceLocation, Int>()
        val names = HashMap<ResourceLocation, String>()
        for (h in addons) {
            val icon = h.itemIcon ?: continue
            counts.merge(icon, 1) { a, b -> a + b }
            names[icon] = h.getName()
        }
        counts.forEach { (icon, count) -> list.add(StructurePart(icon, names[icon], count, Category.HATCH_BUS)) }
    }

    fun appendMCFModuleParts(node: CoreModelNode, list: List<StructurePart>): List<StructurePart> {
        val result = ArrayList(list)
        if (result.none { CompatGregtechCombustion.START_MCF == it.itemId }) result.add(0, StructurePart(CompatGregtechCombustion.START_MCF, "Modular Combustion Frame", 1, Category.CONTROLLER))
        val laserTier = CompatGregtechCombustion.getLaserHatchRecommendation(CompatGregtechCombustion.computeMCFTotalPower(node)).tier
        result.add(StructurePart(tieredId(laserTier, "_laser_source_hatch"), laserTier.name + " Laser Source Hatch", 1, Category.HATCH_BUS))
        for (slot in CompatGregtechMultiblocks.Mcf.SlotConfig.readFromNode(node).activeSlots) {
            val type = slot.moduleType
            val moduleDef = CoreCatalogParts.Structures.getStructure(type.machineId)
            if (moduleDef != null) {
                // The module's own parts, with its controller in front when the structure did not list it.
                val hasController = moduleDef.parts.any { it.category == Category.CONTROLLER || moduleDef.controllerId == it.itemId }
                result.addAll(moduleDef.parts)
                if (!hasController) result.add(0, StructurePart(moduleDef.controllerId, moduleDef.controllerName ?: type.displayName, 1, Category.CONTROLLER))
                continue
            }
            result.add(StructurePart(type.machineId, type.displayName + " Controller", 1, Category.CONTROLLER))
            val inputHatch = named(tieredId(type.tier, "_input_hatch"), 2)
            result.add(inputHatch)
            if (slot.oxidizerBoosted == Toggle.ON) result.add(StructurePart(inputHatch.itemId, inputHatch.displayName, 1, Category.HATCH_BUS))
        }
        return result
    }

    /** The GTCEu item `<tier><suffix>`, e.g. `gtceu:hv_input_bus`; no tier means LV. */
    fun tieredId(tier: Voltage?, suffix: String): ResourceLocation = id("gtceu:" + lower((tier ?: Voltage.LV).name) + suffix)!!
    fun resolveEnergyHatchId(tier: Voltage, dualLowerTier: Toggle?) = tieredId(if (dualLowerTier == Toggle.ON && tier.ordinal > 0) Voltage.getByIndex(tier.ordinal - 1) else tier, "_energy_input_hatch")

    fun isReplaceableCasing(itemId: ResourceLocation?): Boolean {
        if (itemId == null) return false
        val path = lower(itemId.path)
        return !has(path, "pipe", "frame", "glass", "gearbox", "firebox", "coil", "filter", "grate", "muffler", "rotor", "turbine") && has(path, "casing", "wall", "plating", "hull")
    }
}
