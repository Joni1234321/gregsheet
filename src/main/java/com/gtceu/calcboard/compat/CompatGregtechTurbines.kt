package com.gtceu.calcboard.compat
import com.gtceu.calcboard.compat.CompatGregtechMultiblocks.Mcf
import com.gtceu.calcboard.compat.CompatGregtechMultiblocks.Mcf.ModuleType
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreModelTypes.Voltage.*
import com.gtceu.calcboard.core.CoreSolver.Wiring
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.fmt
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

    fun getTurbineBaseTier(node: CoreModelNode): Voltage = CoreCatalogMultiblocks.getTurbineBaseTier(node)
    /** Rotor holders start at HV, or at the turbine's own tier when that is higher. */
    fun holderMin(baseTier: Voltage) = if (baseTier.ordinal >= HV.ordinal) baseTier else HV
    fun atLeast(tier: Voltage?, min: Voltage) = if (tier == null || tier.ordinal < min.ordinal) min else tier
    /** The next tier from min up to the last one, wrapping around. */
    fun step(cur: Voltage, min: Voltage, direction: Int) = Voltage.entries[min.ordinal + Math.floorMod(maxOf(0, cur.ordinal - min.ordinal) + direction, Voltage.entries.size - min.ordinal)]
    fun getRotorHolderTier(node: CoreModelNode) = atLeast(node.targetTier ?: node.properties.get(CompatGregtech.Properties.ROTOR_HOLDER_TIER), holderMin(getTurbineBaseTier(node)))

    fun setRotorHolderTier(node: CoreModelNode, tier: Voltage?) {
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

        data class RotorStats(val efficiency: Int, val power: Int, val durability: Double) {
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
    fun syncTurbineMachineIcon(node: CoreModelNode) {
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

/** Combustion generators and engines up to Star Technology's Modular Combustion Frame, and their boosts. */
object CompatGregtechCombustion {
    @JvmField val LV_COMBUSTION_GENERATOR = id("gtceu:lv_combustion")
    @JvmField val MV_COMBUSTION_GENERATOR = id("gtceu:mv_combustion")
    @JvmField val HV_COMBUSTION_GENERATOR = id("gtceu:hv_combustion")
    val COMBUSTION_GENERATOR = id("gtceu:combustion_generator")
    // Ids used by older saved boards.
    val LEGACY_LV_COMBUSTION_GENERATOR = id("gtceu:lv_combustion_generator")
    val LEGACY_MV_COMBUSTION_GENERATOR = id("gtceu:mv_combustion_generator")
    val LEGACY_HV_COMBUSTION_GENERATOR = id("gtceu:hv_combustion_generator")
    @JvmField val LARGE_COMBUSTION_ENGINE = id("gtceu:large_combustion_engine")
    @JvmField val EXTREME_COMBUSTION_ENGINE = id("gtceu:extreme_combustion_engine")
    @JvmField val START_T1_COMBUSTION = id("start_core:luv_combustion_module")
    @JvmField val START_T2_COMBUSTION = id("start_core:zpm_combustion_module")
    /** The T3 and T4 modules are rocket modules. */
    val START_T3_COMBUSTION = id("start_core:uv_combustion_module")
    val START_T4_COMBUSTION = id("start_core:uev_combustion_module")
    val START_MCF = id("start_core:modular_combustion_frame")
    val OXYGEN = id("gtceu:oxygen")!!
    val LIQUID_OXYGEN = id("gtceu:liquid_oxygen")!!
    val LUBRICANT = id("gtceu:lubricant")!!
    val TUNGSTEN_DISULFIDE = id("gtceu:tungsten_disulfide")!!
    val WHITE_FUMING_NITRIC_ACID = id("gtceu:white_fuming_nitric_acid")!!
    val RED_FUMING_NITRIC_ACID = id("gtceu:red_fuming_nitric_acid")!!
    val DIOXYGEN_DIFLUORIDE = id("gtceu:dioxygen_difluoride")!!
    val FERROCENIUM_SUPEROXIDE = id("gtceu:ferrocenium_superoxide")!!
    val DISTILLED_WATER = Coolant.DISTILLED_WATER.fluid
    val DEIONIZED_WATER = Coolant.DEIONIZED_WATER.fluid
    val COMBUSTION_AUXILIARY_FLUIDS = setOf(OXYGEN, LIQUID_OXYGEN, LUBRICANT, TUNGSTEN_DISULFIDE, WHITE_FUMING_NITRIC_ACID, RED_FUMING_NITRIC_ACID, DIOXYGEN_DIFLUORIDE, FERROCENIUM_SUPEROXIDE, DISTILLED_WATER, DEIONIZED_WATER)
    val SINGLEBLOCK_COMBUSTION_GENERATORS = setOf(LV_COMBUSTION_GENERATOR, MV_COMBUSTION_GENERATOR, HV_COMBUSTION_GENERATOR, LEGACY_LV_COMBUSTION_GENERATOR, LEGACY_MV_COMBUSTION_GENERATOR, LEGACY_HV_COMBUSTION_GENERATOR, COMBUSTION_GENERATOR)
    val COMBUSTION_ENGINES = setOf(LARGE_COMBUSTION_ENGINE, EXTREME_COMBUSTION_ENGINE, START_T1_COMBUSTION, START_T2_COMBUSTION, START_T3_COMBUSTION, START_T4_COMBUSTION, START_MCF)
    val START_COMBUSTION_MODULES = setOf(START_T1_COMBUSTION, START_T2_COMBUSTION)
    val START_ROCKET_MODULES = setOf(START_T3_COMBUSTION, START_T4_COMBUSTION)
    val START_MODULES = START_COMBUSTION_MODULES + START_ROCKET_MODULES
    val MACHINE_TIERS = mapOf(LV_COMBUSTION_GENERATOR to LV, MV_COMBUSTION_GENERATOR to MV, HV_COMBUSTION_GENERATOR to HV, LARGE_COMBUSTION_ENGINE to EV, EXTREME_COMBUSTION_ENGINE to IV, START_MCF to LuV, START_T1_COMBUSTION to LuV, START_T2_COMBUSTION to ZPM, START_T3_COMBUSTION to UV, START_T4_COMBUSTION to UEV)
    val COMBUSTION_CATEGORY_ID = id("gtceu:combustion_generator")
    val ROCKET_CATEGORY_ID = id("start_core:modular_rocket_module")
    fun isStarTRocketMachine(icon: ResourceLocation?) = icon in START_ROCKET_MODULES
    @JvmStatic fun isCombustionFamily(node: CoreModelNode?) = node != null && (isCombustionEngine(node) || isSingleblockCombustionGenerator(node.machineIcon) || COMBUSTION_CATEGORY_ID == node.recipeCategoryId)
    fun isSingleblockCombustionGenerator(icon: ResourceLocation?) = icon in SINGLEBLOCK_COMBUSTION_GENERATORS
    fun isCombustionMachine(icon: ResourceLocation?) = isCombustionEngine(icon) || isSingleblockCombustionGenerator(icon)
    fun isCombustionEngine(icon: ResourceLocation?) = icon in COMBUSTION_ENGINES

    fun isCombustionEngine(node: CoreModelNode?): Boolean {
        if (node == null || isSingleblockCombustionGenerator(node.machineIcon)) return false
        if (isCombustionEngine(node.machineIcon)) return true
        if (node.isMultiblock && isCombustionEngine(node.multiblockWorkstation)) return true
        return isLargeCombustionEngine(node) || isExtremeCombustionEngine(node) || isStarTModule(node)
    }

    fun isLargeCombustionEngine(node: CoreModelNode?) = isGtEngine(node, LARGE_COMBUSTION_ENGINE, EV)
    fun isExtremeCombustionEngine(node: CoreModelNode?) = isGtEngine(node, EXTREME_COMBUSTION_ENGINE, IV)

    /** By icon, else by workstation, else a generic multiblock running combustion recipes at the engine's tier. */
    fun isGtEngine(node: CoreModelNode?, engine: ResourceLocation?, tier: Voltage): Boolean {
        if (node == null) return false
        val icon = node.machineIcon
        if (isSingleblockCombustionGenerator(icon)) return false
        if (engine == icon) return true
        if (isCombustionEngine(icon) || !node.isMultiblock || isStarTModule(node) || isModularCombustionFrame(node)) return false
        return engine == node.multiblockWorkstation || COMBUSTION_CATEGORY_ID == node.recipeCategoryId && node.targetTier == tier
    }

    fun isStarTCombustionModule(node: CoreModelNode?) = isModuleOf(node, START_COMBUSTION_MODULES)
    fun isStarTRocketModule(node: CoreModelNode?) = isModuleOf(node, START_ROCKET_MODULES)
    fun isStarTModule(node: CoreModelNode?) = isModuleOf(node, START_MODULES)

    fun isModuleOf(node: CoreModelNode?, modules: Set<ResourceLocation?>): Boolean {
        if (node == null) return false
        val icon = node.machineIcon
        if (isSingleblockCombustionGenerator(icon)) return false
        return icon in modules || node.isMultiblock && node.multiblockWorkstation in modules
    }

    fun isModularCombustionFrame(node: CoreModelNode?): Boolean {
        if (node == null) return false
        node.machineIcon?.let { return START_MCF == it }
        return node.isMultiblock && START_MCF == node.multiblockWorkstation
    }

    fun isModularCombustionFrame(icon: ResourceLocation?) = START_MCF == icon
    fun getMinCombustionTier() = LV
    fun getMaxCombustionTier() = if (hasStarTCombustionModules()) ZPM else IV
    fun hasStarTCombustionModules() = ForgeRegistries.ITEMS != null && ForgeRegistries.ITEMS.containsKey(START_T1_COMBUSTION)
    fun hasModularCombustionFrame() = (ForgeRegistries.ITEMS != null && ForgeRegistries.ITEMS.containsKey(START_MCF)) || (ForgeRegistries.BLOCKS != null && ForgeRegistries.BLOCKS.containsKey(START_MCF))
    fun getAvailableCombustionTiers(): List<Voltage> = mutableListOf(LV, MV, HV, EV, IV).apply { if (hasStarTCombustionModules()) addAll(listOf(LuV, ZPM)) }

    fun getCombustionMachineForTier(tier: Voltage?) = when (tier) {
        LV -> LV_COMBUSTION_GENERATOR
        MV -> MV_COMBUSTION_GENERATOR
        HV -> HV_COMBUSTION_GENERATOR
        EV -> LARGE_COMBUSTION_ENGINE
        IV -> EXTREME_COMBUSTION_ENGINE
        LuV -> if (hasStarTCombustionModules()) START_T1_COMBUSTION else null
        ZPM -> if (hasStarTCombustionModules()) START_T2_COMBUSTION else null
        else -> null
    }

    fun getCombustionTierForMachine(icon: ResourceLocation?) = if (icon == null) null else MACHINE_TIERS[normalizeMachineIcon(icon)]

    fun normalizeMachineIcon(icon: ResourceLocation?) = when (icon) {
        LEGACY_LV_COMBUSTION_GENERATOR -> LV_COMBUSTION_GENERATOR
        LEGACY_MV_COMBUSTION_GENERATOR -> MV_COMBUSTION_GENERATOR
        LEGACY_HV_COMBUSTION_GENERATOR -> HV_COMBUSTION_GENERATOR
        else -> icon
    }

    fun syncCombustionMachine(node: CoreModelNode?, targetTier: Voltage?): Boolean {
        if (node == null || targetTier == null) return false
        val targetMachine = getCombustionMachineForTier(targetTier) ?: return false
        val oldIcon = node.machineIcon
        node.targetTier = targetTier
        node.machineIcon = targetMachine
        node.setMultiblock(if (targetTier.ordinal >= EV.ordinal) Build.MULTIBLOCK else Build.SINGLEBLOCK)
        node.setGenerator(PowerFlow.GENERATOR)
        CoreCatalogParts.Names.resolve(targetMachine, null).let { if (!it.isBlank()) node.name = it }
        CoreMods.getAdapterForNode(node).onMachineIconChanged(node, oldIcon, targetMachine)
        syncCombustionInputs(node)
        return true
    }

    fun getCombustionPowerMultiplier(node: CoreModelNode?): Double {
        if (node == null) return 1.0
        if (isLargeCombustionEngine(node)) return if (isOxygenBoosted(node)) 1.5 else 1.0
        if (isExtremeCombustionEngine(node)) return if (isLiquidOxygenBoosted(node)) 2.0 else 1.0
        if (isStarTModule(node)) {
            val type = ModuleType.fromMachineId(node.machineIcon) ?: return 1.0
            return (if (isStarTModuleBoosted(node)) type.boostAmps else type.baseAmps).toDouble()
        }
        return if (isModularCombustionFrame(node)) getFrameCoolantMultiplier(node) else 1.0
    }

    fun getCombustionParallelMultiplier(node: CoreModelNode?): Int {
        if (node == null) return 1
        if (isLargeCombustionEngine(node) && isOxygenBoosted(node)) return 2
        if (isExtremeCombustionEngine(node) && isLiquidOxygenBoosted(node)) return 2
        return if (isStarTModule(node) && isStarTModuleBoosted(node)) 2 else 1
    }

    fun getBaseCombustionVoltage(node: CoreModelNode?): Long {
        val icon = node?.machineIcon
        return if (!isCombustionEngine(icon) || START_MCF == icon) 0L else MACHINE_TIERS[icon]!!.voltage
    }

    fun isStarTModuleBoosted(node: CoreModelNode) = node.properties.get(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE).let { !blank(it) && !"none".equals(it, ignoreCase = true) }

    /** What cools a Modular Combustion Frame; saved by its lower-case name. */
    enum class Coolant(val label: String, val key: String) {
        NONE("None", "gui.gtcalcboard.mcf.coolant_none"), DISTILLED_WATER("Distilled (+20%)", "gui.gtcalcboard.mcf.coolant_distilled"), DEIONIZED_WATER("Deionized (+40%)", "gui.gtcalcboard.mcf.coolant_deionized");
        @JvmField val fluid: ResourceLocation? = id("gtceu:" + name.lowercase())
        fun addonId() = "start_core:" + name.lowercase() + "_coolant"
        fun next() = entries[(ordinal + 1) % entries.size]
    }

    fun getMCFCoolantType(node: CoreModelNode?): Coolant {
        if (node == null) return Coolant.NONE
        val mcf = node.properties.get(CompatGregtech.Properties.MCF_COOLANT_TYPE)
        return if (mcf != Coolant.NONE) mcf else node.properties.get(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE)
    }

    fun setMCFCoolantType(node: CoreModelNode?, coolant: Coolant) {
        if (node == null) return
        setCoolant(node, coolant)
        syncCombustionInputs(node)
    }

    fun setCoolant(node: CoreModelNode, coolant: Coolant) {
        node.properties.set(CompatGregtech.Properties.MCF_COOLANT_TYPE, coolant)
        node.properties.set(CompatGregtech.Properties.COMBUSTION_COOLANT_TYPE, coolant)
    }

    fun getFrameCoolantMultiplier(node: CoreModelNode?) = when (getMCFCoolantType(node)) {
        Coolant.DEIONIZED_WATER -> 1.4
        Coolant.DISTILLED_WATER -> 1.2
        Coolant.NONE -> if (isModularCombustionFrame(node)) 0.9 else 1.0
    }

    fun computeMCFTotalPower(node: CoreModelNode?): Double {
        if (node == null) return 0.0
        return Mcf.SlotConfig.readFromNode(node).activeSlots.sumOf { it.moduleType.tier.voltage.toDouble() * (if (it.oxidizerBoosted == Toggle.ON) it.moduleType.boostAmps else it.moduleType.baseAmps) } * getFrameCoolantMultiplier(node)
    }

    data class LaserHatchRecommendation(val tier: Voltage, val amps: Double, val label: String)

    /** The highest laser hatch tier above IV whose voltage the power reaches. */
    fun getLaserHatchRecommendation(totalPowerEUt: Double): LaserHatchRecommendation {
        if (totalPowerEUt <= 0.0) return LaserHatchRecommendation(IV, 0.0, "IV Laser Hatch, 0.0A")
        val chosenTier = Voltage.entries.subList(IV.ordinal + 1, MAX.ordinal + 1).lastOrNull { totalPowerEUt >= it.voltage } ?: IV
        val amps = totalPowerEUt / chosenTier.voltage.toDouble()
        return LaserHatchRecommendation(chosenTier, amps, fmt("%s Laser Hatch, %.1fA", chosenTier.name, amps))
    }

    fun getCentralCoolantDemandMbPerSec(node: CoreModelNode?): Double {
        if (node == null || !isModularCombustionFrame(node) || getMCFCoolantType(node) == Coolant.NONE) return 0.0
        val activeModules = Mcf.SlotConfig.readFromNode(node).activeSlotCount
        return if (activeModules <= 0) 0.0 else activeModules * (500000.0 / 3600.0)
    }

    fun getMCFFuelDemandMbPerSec(node: CoreModelNode?): Map<Mcf.Fuel, Double> {
        val demand = LinkedHashMap<Mcf.Fuel, Double>()
        if (node == null || !isModularCombustionFrame(node)) return demand
        for (slot in Mcf.SlotConfig.readFromNode(node).activeSlots) { demand.merge(slot.fuel, slot.moduleType.tier.voltage.toDouble() * (if (slot.oxidizerBoosted == Toggle.ON) 2 else 1) / slot.fuel.energyPerMb * TICKS_PER_SECOND) { a, b -> a + b } }
        return demand
    }

    fun isOxygenBoosted(node: CoreModelNode?) = node != null && node.properties.get(CompatGregtech.Properties.OXYGEN_BOOST) == true
    fun isLiquidOxygenBoosted(node: CoreModelNode?) = node != null && node.properties.get(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST) == true
    fun isOxidizerBoosted(node: CoreModelNode?) = node != null && isStarTModuleBoosted(node)
    fun isCoolantBoosted(node: CoreModelNode?) = getMCFCoolantType(node) != Coolant.NONE

    fun getOxidizerDisplayName(oxidizer: String?): String {
        if (oxidizer == null || "none".equals(oxidizer, ignoreCase = true)) return "None"
        return when (oxidizer.lowercase()) {
            "white_fuming_nitric_acid" -> "WFNA"
            "red_fuming_nitric_acid" -> "RFNA"
            "dioxygen_difluoride" -> "O₂F₂"
            "ferrocenium_superoxide" -> "FcSO₂"
            else -> oxidizer
        }
    }

    fun getCombustionAuxiliaryRate(node: CoreModelNode?, fluidId: ResourceLocation?): Double {
        if (node == null || fluidId == null || fluidId !in COMBUSTION_AUXILIARY_FLUIDS || !isCombustionEngine(node)) return 0.0
        if (isLargeCombustionEngine(node)) return if (OXYGEN == fluidId && isOxygenBoosted(node)) 20.0 else 0.0
        if (isExtremeCombustionEngine(node)) return if (LIQUID_OXYGEN == fluidId && isLiquidOxygenBoosted(node)) 80.0 else 0.0
        if (isStarTModule(node)) return moduleAuxiliaryRate(ModuleType.fromMachineId(node.machineIcon), if (isStarTModuleBoosted(node)) Toggle.ON else Toggle.OFF, fluidId)
        if (!isModularCombustionFrame(node)) return 0.0
        if (DISTILLED_WATER == fluidId || DEIONIZED_WATER == fluidId) return if (fluidId == getMCFCoolantType(node).fluid) getCentralCoolantDemandMbPerSec(node) else 0.0
        return Mcf.SlotConfig.readFromNode(node).activeSlots.sumOf { moduleAuxiliaryRate(it.moduleType, it.oxidizerBoosted, fluidId) }
    }

    /** Lubricant always, oxidizer only when boosted. */
    fun moduleAuxiliaryRate(type: ModuleType?, boosted: Toggle, fluidId: ResourceLocation): Double {
        if (type == null) return 0.0
        if (type.lubricantFluid == fluidId) return type.lubricantMbPerPeriod / 3.6
        return if (boosted == Toggle.ON && type.oxidizerFluid == fluidId) type.oxidizerMbPerPeriod / 3.6 else 0.0
    }

    fun getExpectedOxidizerAddonId(node: CoreModelNode?) = moduleOfIcon(node)?.oxidizerAddonId
    fun getExpectedOxidizerPropertyType(node: CoreModelNode?) = moduleOfIcon(node)?.oxidizerFluid?.path
    fun moduleOfIcon(node: CoreModelNode?) = node?.let { ModuleType.fromMachineId(it.machineIcon) }
    fun syncCombustionInputs(node: CoreModelNode?) { if (node != null && isCombustionFamily(node)) node.syncProjectedPorts() }

    fun removeCombustionAuxiliaryInputs(node: CoreModelNode?) {
        if (node == null) return
        node.restoreBaseRecipe()
        node.syncProjectedPorts()
    }

    fun ensureCombustionInputs(node: CoreModelNode?) { if (node != null && isCombustionEngine(node) && areCombustionInputsOutOfSync(node)) syncCombustionInputs(node) }

    fun areCombustionInputsOutOfSync(node: CoreModelNode): Boolean {
        if (isLargeCombustionEngine(node)) return isOxygenBoosted(node) != hasAuxiliaryFluid(node, OXYGEN)
        if (isExtremeCombustionEngine(node)) return isLiquidOxygenBoosted(node) != hasAuxiliaryFluid(node, LIQUID_OXYGEN)
        val hasCoolant = hasAuxiliaryFluid(node, DISTILLED_WATER) || hasAuxiliaryFluid(node, DEIONIZED_WATER)
        if (isStarTModule(node)) {
            val type = moduleOfIcon(node)
            if (type != null && !hasAuxiliaryFluid(node, type.lubricantFluid)) return true
            return isStarTModuleBoosted(node) != (type != null && hasAuxiliaryFluid(node, type.oxidizerFluid)) || hasCoolant
        }
        if (isModularCombustionFrame(node)) {
            val expected = HashSet<ResourceLocation?>()
            for (fuel in getMCFFuelDemandMbPerSec(node).keys) expected.add(fuel.fluidId)
            if (getCentralCoolantDemandMbPerSec(node) > 0.0) expected.add(getMCFCoolantType(node).fluid)
            for (slot in Mcf.SlotConfig.readFromNode(node).activeSlots) {
                expected.add(slot.moduleType.lubricantFluid)
                if (slot.oxidizerBoosted == Toggle.ON) expected.add(slot.moduleType.oxidizerFluid)
            }
            return expected != node.inputs.filter { it.isFluid && it.id != null }.mapTo(HashSet()) { it.id }
        }
        return isCoolantBoosted(node) != hasCoolant
    }

    fun hasAuxiliaryFluid(node: CoreModelNode, fluidId: ResourceLocation?) = node.inputs.any { it.isFluid && fluidId == it.id }

    /** Combustion engine addons: oxygen boosts, frame coolants and the Star Technology module oxidizers. */
    object Addon {
        fun isCombustionBoostAddon(addon: CoreCatalogAddon?) = addon != null && (addon.id == "gtceu:oxygen_boost" || addon.id == "gtceu:liquid_oxygen_boost" || isCoolantAddon(addon) || isOxidizerAddon(addon))
        fun isCoolantAddon(addon: CoreCatalogAddon?) = addon != null && (Coolant.DISTILLED_WATER.addonId() == addon.id || Coolant.DEIONIZED_WATER.addonId() == addon.id)
        fun isOxidizerAddon(addon: CoreCatalogAddon?) = addon != null && addon.id.matches(Regex("start_core:t[1-4]_oxidizer_boost"))

        fun isCombustionBoostCompatible(node: CoreModelNode, addon: CoreCatalogAddon): Boolean {
            if (isLargeCombustionEngine(node)) return addon.id == "gtceu:oxygen_boost"
            if (isExtremeCombustionEngine(node)) return addon.id == "gtceu:liquid_oxygen_boost"
            if (isModularCombustionFrame(node)) return isCoolantAddon(addon)
            return ModuleType.fromMachineId(node.machineIcon ?: node.multiblockWorkstation)?.oxidizerAddonId == addon.id
        }

        fun applyCombustionBoostInstallation(node: CoreModelNode, addon: CoreCatalogAddon) {
            val id = addon.id
            if (id == "gtceu:oxygen_boost" || id == "gtceu:liquid_oxygen_boost") {
                node.addons.removeIf { id == it.id }
                node.properties.set(if (id == "gtceu:oxygen_boost") CompatGregtech.Properties.OXYGEN_BOOST else CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, true)
            } else if (isCoolantAddon(addon)) {
                node.addons.removeIf { isCoolantAddon(it) }
                setCoolant(node, Coolant.valueOf(id.substring("start_core:".length, id.length - "_coolant".length).uppercase()))
            } else if (isOxidizerAddon(addon)) {
                node.addons.removeIf { isOxidizerAddon(it) }
                node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, ModuleType.entries[id["start_core:t".length] - '1'].oxidizerFluid.path)
            }
            syncCombustionInputs(node)
        }

        fun applyCombustionBoostRemoval(node: CoreModelNode, addon: CoreCatalogAddon) {
            when {
                addon.id == "gtceu:oxygen_boost" -> node.properties.set(CompatGregtech.Properties.OXYGEN_BOOST, false)
                addon.id == "gtceu:liquid_oxygen_boost" -> node.properties.set(CompatGregtech.Properties.LIQUID_OXYGEN_BOOST, false)
                isCoolantAddon(addon) -> setCoolant(node, Coolant.NONE)
                isOxidizerAddon(addon) -> node.properties.set(CompatGregtech.Properties.COMBUSTION_OXIDIZER_TYPE, "none")
            }
            syncCombustionInputs(node)
        }
    }
}
