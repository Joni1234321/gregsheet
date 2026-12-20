package com.gtceu.calcboard.compat
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreModelTypes.Voltage.HV
import com.gtceu.calcboard.core.CoreModelTypes.Voltage.LV
import com.gtceu.calcboard.core.CoreSolver.Wiring
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.has
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.concurrent.ConcurrentHashMap
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraftforge.registries.ForgeRegistries
/** GregTech turbines: rotor holders, dynamo tier and amps, rotor wear, flow deficits. */
object CompatGregtechTurbines {
    val STANDARD_AMPERAGES = intArrayOf(1, 2, 4, 16)
    val LASER_TURBINE_AMPERAGES = intArrayOf(1, 2, 4, 16, 256, 1024, 4096)
    fun rotor(node: CoreModelNode) = node.addons.firstOrNull { it.category === Category.ROTOR }
    fun isNamedRotor(rotorName: String) = !rotorName.isEmpty() && !rotorName.startsWith("Standard")

    /** A GregTech turbine, single block or multiblock. */
    fun isTurbine(node: CoreModelNode): Boolean {
        if (node.energyType == Energy.KINETIC_SU) return false
        val override = node.energyTypeOverride
        if (override != null && override != Energy.ELECTRIC_EU && override != Energy.NONE) return false
        val hasRotor = rotor(node) != null
        if (!node.isGenerator && !hasRotor) return false
        if (CompatGregtechCombustion.isCombustionFamily(node)) return false
        if (CoreCatalogMultiblocks.isCoilMultiblock(node.machineIcon) || CoreCatalogMultiblocks.isCoilRecipeCategory(node.recipeCategoryId)) return false
        return CoreCatalogMultiblocks.isTurbineRecipeCategory(node.recipeCategoryId) || CoreCatalogMultiblocks.isTurbineMachine(node.multiblockWorkstation) || isTurbineMachine(node.machineIcon) || hasRotor
    }

    fun isTurbineMachine(icon: ResourceLocation?): Boolean {
        if (icon == null) return false
        if (CoreCatalogMultiblocks.isTurbineMachine(icon) || CoreCatalog.Turbines.classifyTurbineId(icon) != null) return true
        return CoreCatalogMultiblocks.getAllTurbineCategories().any { icon in CoreCatalogCapabilities.INSTANCE.getCapability(it).availableWorkstations }
    }

    /** A large (multiblock) turbine. */
    fun isLargeTurbine(node: CoreModelNode): Boolean {
        if (!isTurbine(node)) return false
        val icon = node.machineIcon
        return node.isMultiblock || (CoreCatalogMultiblocks.isTurbineMachine(icon) && CoreCatalogMultiblocks.isMultiblock(icon)) || hasRotorAddon(node)
    }

    /** A rotor is fitted, or the node has a non-standard rotor name or power. */
    fun hasRotorAddon(node: CoreModelNode): Boolean {
        if (node.energyTypeOverride == Energy.NONE || !isTurbine(node)) return false
        return rotor(node) != null || isNamedRotor(node.rotorName) || node.rotorPower.let { it > 0 && it != 100 }
    }

    @JvmStatic fun getTurbineBaseTier(node: CoreModelNode): Voltage = CoreCatalogMultiblocks.getTurbineBaseTier(node)
    /** Rotor holders start at HV, or at the turbine's own tier when that is higher. */
    fun holderMin(baseTier: Voltage) = if (baseTier.ordinal >= HV.ordinal) baseTier else HV
    fun atLeast(tier: Voltage?, min: Voltage) = if (tier == null || tier.ordinal < min.ordinal) min else tier
    /** The next tier from min up to the last one, wrapping around. */
    fun step(cur: Voltage, min: Voltage, direction: Int) = Voltage.entries[min.ordinal + Math.floorMod(maxOf(0, cur.ordinal - min.ordinal) + direction, Voltage.entries.size - min.ordinal)]
    @JvmStatic fun getRotorHolderTier(node: CoreModelNode) = atLeast(node.targetTier ?: node.properties.get(CompatGregtech.Properties.ROTOR_HOLDER_TIER), holderMin(getTurbineBaseTier(node)))

    @JvmStatic fun setRotorHolderTier(node: CoreModelNode, tier: Voltage?) {
        val clamped = atLeast(tier, holderMin(getTurbineBaseTier(node)))
        node.properties.set(CompatGregtech.Properties.ROTOR_HOLDER_TIER, clamped)
        node.targetTier = clamped
    }

    fun getDynamoTier(node: CoreModelNode): Voltage {
        val custom: Voltage? = node.properties.get(CompatGregtech.Properties.DYNAMO_HATCH_TIER)
        if (custom != null) return atLeast(custom, LV)
        val target = node.targetTier
        return if (target != null && target.ordinal >= LV.ordinal) target else atLeast(getTurbineBaseTier(node), LV)
    }

    fun setDynamoTier(node: CoreModelNode, tier: Voltage?) {
        node.properties.set(CompatGregtech.Properties.DYNAMO_HATCH_TIER, atLeast(tier, LV))
        node.markOverclockDirty()
    }

    fun getDynamoAmperage(node: CoreModelNode): Int {
        if (node.properties.has(CompatGregtech.Properties.DYNAMO_AMPERAGE)) return clampDynamoAmperage(node, node.properties.get(CompatGregtech.Properties.DYNAMO_AMPERAGE))
        return node.addons.filterIsInstance<CompatGregtechAddons.EnergyHatch>().firstOrNull()?.let { clampDynamoAmperage(node, it.amperage) } ?: 16
    }

    fun setDynamoAmperage(node: CoreModelNode, amperage: Int) {
        node.properties.set(CompatGregtech.Properties.DYNAMO_AMPERAGE, clampDynamoAmperage(node, amperage))
        node.markOverclockDirty()
    }

    fun supportsLaserDynamo(node: CoreModelNode): Boolean {
        val icon = node.machineIcon
        if (icon != null && CoreCatalogMultiblocks.supportsLaserHatch(icon, null)) return true
        val model = Plasma.getModel(node)
        if (model == Plasma.SPT || model == Plasma.NPT) return true
        return icon != null && CoreCatalogParts.Structures.getStructure(icon)?.supportsAbility("OUTPUT_LASER") == true
    }

    fun clampDynamoAmperage(node: CoreModelNode, amperage: Int): Int {
        val amps = maxOf(1, amperage)
        if (!supportsLaserDynamo(node)) return minOf(16, amps)
        return if (amps == 64) 16 else minOf(4096, amps)
    }

    fun supportsTurbineBoost(node: CoreModelNode) = isTurbine(node) && CoreMods.getAdapterForNode(node).supportsBoosterControl(node)
    fun isLubricantBoost(node: CoreModelNode) = supportsTurbineBoost(node) && node.properties.get(CompatGregtech.Properties.LUBRICANT_BOOST)
    fun isCoolantBoost(node: CoreModelNode) = supportsTurbineBoost(node) && node.properties.get(CompatGregtech.Properties.COOLANT_BOOST)
    fun getTurbineBoostMultiplier(node: CoreModelNode) = if (CoreMods.getAdapterForNode(node) is CompatStarTech) CompatStarTech.Turbines.getTurbineBoostMultiplier(node) else 1.0
    /** +10% efficiency per rotor holder tier above the turbine's own tier. */
    fun getTurbineHolderEfficiencyBonus(node: CoreModelNode) = if (!isLargeTurbine(node)) 0 else maxOf(0, (getRotorHolderTier(node).ordinal - getTurbineBaseTier(node).ordinal) * 10)

    /** max(100, rotor efficiency * (100 + holder bonus) / 100), as in GTCEu Modern. */
    fun getTotalTurbineEfficiency(node: CoreModelNode): Int {
        val rEff = rotor(node)?.let { if (it.rotorEfficiency > 0 && it.rotorEfficiency != 100) it.rotorEfficiency else if (it.durationMultiplier > 0) Math.round(it.durationMultiplier * 100.0).toInt() else it.rotorEfficiency } ?: if (node.rotorEfficiency > 0) node.rotorEfficiency else 100
        return maxOf(100, Math.round((rEff * (100 + getTurbineHolderEfficiencyBonus(node))).toDouble() / 100.0).toInt())
    }

    /** Rotor holder throughput: doubles per tier above the turbine's tier, halves per tier below (down to 1/8). */
    fun holderMaxEUt(node: CoreModelNode, tier: Voltage, rotorPower: Int): Double {
        val baseProd = CoreCatalogMultiblocks.getTurbineBaseProduction(node)
        val delta = tier.ordinal - getTurbineBaseTier(node).ordinal
        val baseCap = if (delta >= 0) baseProd * (1L shl delta) else maxOf(baseProd / 8.0, baseProd / (1L shl -delta))
        return Math.floor(baseCap * ((if (rotorPower > 0) rotorPower else 100) / 100.0))
    }

    fun cycleRotorHolderTier(node: CoreModelNode, direction: Int) { setRotorHolderTier(node, step(getRotorHolderTier(node), holderMin(getTurbineBaseTier(node)), direction)) }
    /** The lowest GT dynamo hatch is LV. */
    fun cycleDynamoTier(node: CoreModelNode, direction: Int) { setDynamoTier(node, step(getDynamoTier(node), LV, direction)) }

    fun cycleDynamoAmperage(node: CoreModelNode, direction: Int) {
        val amps = if (supportsLaserDynamo(node)) LASER_TURBINE_AMPERAGES else STANDARD_AMPERAGES
        val idx = maxOf(0, amps.indexOf(getDynamoAmperage(node)))
        setDynamoAmperage(node, amps[Math.floorMod(idx + direction, amps.size)])
    }

    /** Dynamo hatch capacity: voltage times amps. */
    fun getDynamoMaxCapacity(node: CoreModelNode) = getDynamoTier(node).voltage.toDouble() * getDynamoAmperage(node)
    /** Generator ceiling: the smaller of rotor holder and dynamo capacity. */
    fun getGeneratorMaxEUt(node: CoreModelNode) = if (!node.isGenerator || !isLargeTurbine(node)) Double.MAX_VALUE else minOf(getRotorHolderCapacity(node), getDynamoMaxCapacity(node))

    /** Rotor holder capacity with the fitted rotor's power, ignoring the dynamo. */
    fun getRotorHolderCapacity(node: CoreModelNode): Double {
        if (!isLargeTurbine(node)) return Double.MAX_VALUE
        val power = rotor(node)?.rotorPower?.takeIf { it > 0 } ?: node.rotorPower.takeIf { it > 0 } ?: if (isNamedRotor(node.rotorName)) Rotors.getRotorStats(node.rotorName).power else 100
        return holderMaxEUt(node, getRotorHolderTier(node), power)
    }

    /** The dynamo, not the rotor holder, limits output. */
    fun isDynamoBottleneck(node: CoreModelNode) = isLargeTurbine(node) && getDynamoMaxCapacity(node) < getRotorHolderCapacity(node)

    /** Parallel the rotor holder alone would allow. */
    fun getRotorHolderMaxParallel(node: CoreModelNode): Int {
        if (!isLargeTurbine(node)) return 1
        val holderCap = getRotorHolderCapacity(node)
        val recipeEUt = Math.abs(node.baseEUt)
        if (recipeEUt <= 0.0 || holderCap >= Double.MAX_VALUE) return maxOf(1, node.parallel)
        return maxOf(1.0, Math.ceil(holderCap / recipeEUt)).toInt()
    }

    fun getEffectiveTurbineParallel(node: CoreModelNode): Int {
        if (!hasRotorAddon(node)) return maxOf(1, node.parallel)
        val cap = getGeneratorMaxEUt(node)
        val recipeEUt = Math.abs(node.baseEUt)
        if (recipeEUt <= 0 || cap >= Double.MAX_VALUE) return maxOf(1, node.parallel)
        return maxOf(maxOf(1.0, Math.ceil(cap / recipeEUt)).toInt(), node.parallel)
    }

    /** Sets the parallel that fills the generator ceiling. */
    fun autoCalculateTurbineParallel(node: CoreModelNode) {
        if (!node.isGenerator || !isLargeTurbine(node)) {
            node.parallel = 1
            return
        }
        val recipeEUt = Math.abs(node.baseEUt)
        val cap = getGeneratorMaxEUt(node)
        if (recipeEUt <= 0 || cap <= 0.0 || cap >= Double.MAX_VALUE) return
        node.parallel = maxOf(1.0, Math.ceil(cap / recipeEUt)).toInt()
        CoreMods.getAdapterForNode(node).syncBoosterInputs(node)
    }

    /** Rotor damage per second: 20 at full rotor holder load. */
    fun calculateRotorWearPerSecond(node: CoreModelNode): Double {
        if (!node.isGenerator || !hasRotorAddon(node)) return 0.0
        val capHolder = holderMaxEUt(node, getRotorHolderTier(node), node.rotorPower)
        return if (capHolder <= 0) 0.0 else 20.0 * minOf(1.0, CompatGregtechPower.computeSingleMachinePower(node) / capHolder)
    }

    fun calculateRotorLifespanHours(node: CoreModelNode): Double {
        val durability = Rotors.getRotorStats(node.rotorName).durability.let { if (it <= 0) 100_000.0 else it }
        val wearPerSec = calculateRotorWearPerSecond(node)
        return if (wearPerSec <= 0.0) Double.POSITIVE_INFINITY else durability / (wearPerSec * 3600.0)
    }

    /** Rotors used up per hour by all machines of the node. */
    fun calculateRotorReplacementRatePerHour(node: CoreModelNode): Double {
        val lifespanHours = calculateRotorLifespanHours(node)
        return if (lifespanHours <= 0.0 || lifespanHours.isInfinite()) 0.0 else (1.0 / lifespanHours) * node.machineCount
    }

    /** A connected input of the turbine gets less than it needs. The node must be a turbine. */
    fun hasTurbineFlowDeficit(node: CoreModelNode, graph: CoreModelGraph) = node.inputs.indices.any { i -> graph.getInputPortStats(node, i)?.let { it.wiring == Wiring.WIRED && it.isNominalDeficit } == true }

    /** Turbine rotors, read from GregTech by reflection. */
    object Rotors {
        val STATS_CACHE: MutableMap<String, RotorStats?> = ConcurrentHashMap()
        val MATERIAL_CLS = Reflect.cls("com.gregtechceu.gtceu.api.data.chemical.material.Material")
        val BEHAVIOUR_CLS = Reflect.cls("com.gregtechceu.gtceu.common.item.TurbineRotorBehaviour")
        fun rotorKey() = Reflect.getStatic(Reflect.cls("com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey"), "ROTOR")
        fun materialRegistry() = Reflect.getStatic(Reflect.cls("com.gregtechceu.gtceu.api.registry.GTRegistries"), "MATERIALS")

        @JvmRecord data class RotorStats(val efficiency: Int, val power: Int, val durability: Double) {
            companion object { val DEFAULT = RotorStats(100, 100, 1600.0) }
        }

        /** Stats for a rotor material or id such as "gtceu:rotor_titanium"; the default when unknown. */
        fun getRotorStats(rotorIdentifier: String): RotorStats {
            if (rotorIdentifier.isEmpty()) return RotorStats.DEFAULT
            val key = rotorIdentifier.lowercase().trim().let { if (it.startsWith("gtceu:rotor_")) it.substring(12) else if (it.startsWith("gtceu:")) it.substring(6) else it }
            return STATS_CACHE.computeIfAbsent(key) { computeRotorStats(it) } ?: RotorStats.DEFAULT
        }

        fun getRotorStats(stack: ItemStack): RotorStats? = behaviourStats(stack, Toggle.ON) ?: materialOf(stack)?.takeIf { it.isNotEmpty() }?.let { getRotorStats(it) }

        fun materialOf(stack: ItemStack) = stack.tag?.takeIf { it.contains("GT.PartStats") }?.getCompound("GT.PartStats")?.getString("Material")
        fun tagMaterial(stack: ItemStack, matName: String) { stack.orCreateTag.put("GT.PartStats", CompoundTag().apply { putString("Material", if (matName.contains(":")) matName else "gtceu:$matName") }) }

        /** Stats GregTech's rotor behaviour reports for the stack. Without powerRequired a missing power counts as 100. */
        fun behaviourStats(stack: ItemStack, powerRequired: Toggle): RotorStats? {
            val behaviour = Reflect.callStatic(BEHAVIOUR_CLS, "getBehaviour", stack) ?: return null
            val eff = (Reflect.call(behaviour, "getRotorEfficiency", stack) as? Number)?.toInt()?.takeIf { it > 0 } ?: 0
            val power = (Reflect.call(behaviour, "getRotorPower", stack) as? Number)?.toInt()?.takeIf { it > 0 } ?: 0
            val dur = (Reflect.call(behaviour, "getPartMaxDurability", stack) as? Number)?.toDouble()?.takeIf { it > 0 } ?: 1600.0
            if (eff <= 0 || (powerRequired == Toggle.ON && power <= 0)) return null
            return RotorStats(eff, if (power > 0) power else 100, dur)
        }

        fun computeRotorStats(matName: String): RotorStats? {
            item(id("gtceu:turbine_rotor"))?.let { rotorItem ->
                val stack = ItemStack(rotorItem)
                tagMaterial(stack, matName)
                behaviourStats(stack, Toggle.OFF)?.let { return it }
            }
            return queryFromMaterialRegistry(matName)
        }

        /** Finds the material through any one-argument lookup method of GregTech's material registry. */
        fun queryFromMaterialRegistry(matName: String): RotorStats? {
            val rotorKey = rotorKey() ?: return null
            val registry = materialRegistry() ?: return null
            for (m in registry.javaClass.methods) {
                val p = m.parameterTypes
                if (p.size != 1 || (p[0] != ResourceLocation::class.java && p[0] != String::class.java)) continue
                val mat = try {
                    m.setAccessible(true)
                    m.invoke(registry, if (p[0] == String::class.java) matName else id(if (matName.contains(":")) matName else "gtceu:$matName"))
                } catch (e: ReflectiveOperationException) { continue } catch (e: LinkageError) { continue }
                propertyStats(Reflect.call(mat, "getProperty", rotorKey))?.let { return it }
            }
            return null
        }

        /** Reads a GregTech RotorProperty; efficiency and power may be fractions or percents. */
        fun propertyStats(prop: Any?): RotorStats? {
            val ev = (Reflect.call(prop, "getEfficiency") as? Number ?: return null).toDouble()
            val pv = (Reflect.call(prop, "getPower") as? Number ?: return null).toDouble()
            val dv = (Reflect.call(prop, "getDurability") as? Number ?: return null).toDouble()
            val eff = if (ev <= 10.0) Math.round(ev * 100.0).toInt() else if (ev <= 1000.0) Math.round(ev).toInt() else Math.round(ev / 100.0).toInt()
            val power = if (pv <= 10.0) Math.round(pv * 100.0).toInt() else Math.round(pv).toInt()
            return RotorStats(if (eff > 0) eff else 100, if (power > 0) power else 100, if (dv > 0) dv else 1600.0)
        }

        fun parseTurbineRotor(stack: ItemStack, id: ResourceLocation): CompatGregtechAddons.Rotor? {
            val cleanMatName = materialOf(stack)?.substringAfter(':')
            val stats = getRotorStats(stack) ?: return null
            var name = stack.hoverName.string
            if ((name.isEmpty() || has(name, "%s", "item.")) && cleanMatName != null) name = formatMatName(cleanMatName) + " Turbine Rotor"
            val addon = CompatGregtechAddons.Rotor(if (!blank(cleanMatName)) "gtceu:rotor_$cleanMatName" else id.toString(), if (name.isEmpty()) id.toString() else name, text("gui.gtcalcboard.addon.turbine_efficiency_desc", stats.efficiency.toString()), id, stats.efficiency, if (stats.power > 0) stats.power else 100, if (stats.durability > 0) stats.durability else 1600.0)
            addon.setItemStackSample(stack)
            addon.discoverySource = "GTCEu TurbineRotorBehaviour API [$id]"
            return addon
        }

        fun discoverGTCEuRotors(list: MutableList<CoreCatalogAddon>) {
            discoverRotorsFromMaterials(list)
            for (tab in BuiltInRegistries.CREATIVE_MODE_TAB) {
                for (s in tab.displayItems ?: continue) {
                    if (blank(s)) continue
                    val id = keyOf(s.item)
                    if (id == null || id.path != "turbine_rotor") continue
                    val rotor = parseTurbineRotor(s, id)
                    if (rotor != null && list.none { it.id == rotor.id }) list.add(rotor)
                }
            }
        }

        fun discoverRotorsFromMaterials(list: MutableList<CoreCatalogAddon>) {
            val rotorKey = rotorKey() ?: return
            val rotorItem = item(id("gtceu:turbine_rotor"))
            val materials = LinkedHashSet<Any>()
            for (mat in CoreCatalogMultiblocks.getRegistryIterable(materialRegistry()) ?: listOf<Any>()) { if (mat != null && Reflect.`is`(MATERIAL_CLS, mat)) materials.add(mat) }
            val itemName = text("item.gtceu.turbine_rotor")
            val pattern = if (itemName.isEmpty() || itemName.contains("item.")) "%s Turbine Rotor" else if (!itemName.contains("%s")) "%s $itemName" else itemName
            for (mat in materials) addMaterialRotor(mat, rotorItem, rotorKey, pattern, list)
        }

        fun addMaterialRotor(mat: Any, rotorItem: Item?, rotorKey: Any, pattern: String, list: MutableList<CoreCatalogAddon>) {
            val hasRotor = Reflect.call(mat, "hasProperty", rotorKey)
            val prop = Reflect.call(mat, "getProperty", rotorKey)
            if (hasRotor != true && prop == null) return
            val matName = Reflect.call(mat, "getName") as? String
            if (matName.isNullOrEmpty()) return
            val clean = matName.substringAfter(':')
            if (listOf("standard", "none", "dummy").any { clean.equals(it, ignoreCase = true) }) return
            val stack = rotorStack(rotorItem, mat, matName)
            val stats = (if (stack.isEmpty) null else behaviourStats(stack, Toggle.ON)) ?: propertyStats(prop) ?: return
            val matDisplay = (Reflect.call(mat, "getLocalizedName") as? Component)?.string ?: formatMatName(clean)
            val rotor = CompatGregtechAddons.Rotor("gtceu:rotor_$clean", pattern.format(matDisplay), text("gui.gtcalcboard.addon.turbine_efficiency_desc", stats.efficiency.toString()), id("gtceu:turbine_rotor"), stats.efficiency, stats.power, stats.durability)
            if (!stack.isEmpty) rotor.setItemStackSample(stack)
            rotor.discoverySource = "GTCEu Material Rotor Registry [$clean]"
            if (list.none { it.id == rotor.id || it.getName().equals(rotor.getName(), ignoreCase = true) }) list.add(rotor)
        }

        fun rotorStack(rotorItem: Item?, mat: Any, matName: String): ItemStack {
            if (rotorItem == null) return ItemStack.EMPTY
            val stack = ItemStack(rotorItem)
            Reflect.call(Reflect.callStatic(BEHAVIOUR_CLS, "getBehaviour", stack), "setPartMaterial", stack, mat)
            if (materialOf(stack) == null) tagMaterial(stack, matName)
            return stack
        }

        /** "stainless_steel" to "Stainless Steel". */
        fun formatMatName(name: String) = CoreCatalogParts.Structures.formatMachineName(name).trim()
    }

    /** Plasma turbine models: GTCEu's Large Plasma Turbine and Star Technology's Supreme and Nyinsane ones. */
    enum class Plasma(val matchingIcons: Set<ResourceLocation?>) {
        LPT(setOf(id("gtceu:large_plasma_turbine"), id("gtceu:plasma_large_turbine"), id("gtceu:plasma_generator"), id("gtceu:plasma_generator_fuels"), id("gtceu:plasma_turbine"))), SPT(setOf(id("gtceu:supreme_plasma_turbine"), id("start_core:supreme_plasma_turbine"), id("gtceu_start:supreme_plasma_turbine"))), NPT(setOf(id("gtceu:nyinsane_plasma_turbine"), id("start_core:nyinsane_plasma_turbine"), id("gtceu_start:nyinsane_plasma_turbine")));

        companion object {
            val PLASMA_CATEGORIES = setOf(id("gtceu:plasma_generator"), id("gtceu:plasma_turbine"), id("start_core:plasma_generator"), id("start_core:plasma_turbine"))
            fun getModel(node: CoreModelNode) = node.machineIcon.let { icon -> entries.firstOrNull { icon in it.matchingIcons } } ?: LPT
            fun isPlasmaTurbine(node: CoreModelNode) = node.recipeCategoryId in PLASMA_CATEGORIES || (listOf(node.machineIcon) + node.availableWorkstations).any { ws -> ws != null && entries.any { ws in it.matchingIcons } }
        }
    }

    fun defaultWorkstation(node: CoreModelNode) = CoreCatalogCapabilities.INSTANCE.getCapability(node.recipeCategoryId).defaultWorkstation

    /** Points the machine icon at the multiblock (large turbines) or the tier's single block. */
    @JvmStatic fun syncTurbineMachineIcon(node: CoreModelNode) {
        if (!node.isTurbine) return
        val hasRotor = hasRotorAddon(node)
        if (node.isMultiblock || hasRotor) {
            if (hasRotor && !node.isMultiblock) node.setMultiblock(Build.MULTIBLOCK)
            (node.multiblockWorkstation ?: defaultWorkstation(node))?.let { node.machineIcon = it }
            return
        }
        val tier = node.targetTier ?: LV
        val tierWs = CoreModelNodeLogic.Workstations.getWorkstationForTier(node, tier)
        if (tierWs != null) {
            node.machineIcon = tierWs
            return
        }
        val def = defaultWorkstation(node) ?: return
        val synthId = id("gtceu:" + tier.name.lowercase() + "_" + def.path.replace("large_", "").replace("_large", ""))
        node.machineIcon = if (ForgeRegistries.ITEMS.containsKey(synthId)) synthId else def
    }
}
