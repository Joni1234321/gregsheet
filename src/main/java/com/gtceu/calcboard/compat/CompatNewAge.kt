package com.gtceu.calcboard.compat
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreModelTypes.Energy
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Voltage
import com.gtceu.calcboard.core.CoreUtil.ModCompat
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.Numbers.TICKS_PER_SECOND
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.lower
import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.*
import net.minecraft.world.level.block.Block
import net.minecraftforge.registries.ForgeRegistries
/** Create: New Age: generator coils with magnets, electric motors, the stirling engine and energising. */
class CompatNewAge : CoreMods.Adapter {
    override val supportedExtensions: Set<Class<out CoreMods.Extension>> get() = setOf(CoreMods.HardwareAddons::class.java, CoreMods.PartsProvider::class.java, CoreMods.EnergySimulation::class.java, CoreMods.CapabilityMatrixProvider::class.java)
    override val modId get() = MOD_ID
    override val priority get() = 105
    override val isLoaded get() = Compat.anyModLoaded(Toggle.ON, MOD_ID)
    override fun handlesCategory(categoryId: ResourceLocation?) = categoryId != null && categoryId.namespace == MOD_ID
    override fun handlesNode(node: CoreModelNode?) = node != null && (node.machineIcon?.namespace == MOD_ID || handlesCategory(node.recipeCategoryId))

    override fun supportsAddons(node: CoreModelNode?): Boolean {
        if (node == null) return false
        val icon = node.machineIcon
        return CAT_GENERATOR == node.recipeCategoryId || ITEM_GENERATOR_COIL == icon || ITEM_CARBON_BRUSHES == icon
    }

    override fun getApplicableAddonCategories(node: CoreModelNode?): List<CoreCatalogAddon.Category> = if (supportsAddons(node)) listOf(CoreCatalogAddon.Category.MAGNET, CoreCatalogAddon.Category.CUSTOM) else listOf()
    override fun canInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?) = isAddonCompatible(node, addon) && (!isMagnetCategory(addon!!) || magnetCount(node!!) < MAX_MAGNETS)
    override fun discoverAddons(collector: MutableList<CoreCatalogAddon>, recipeOutputStacks: List<ItemStack>) { Crawler.discoverMagnets(collector) }
    override fun tailorAddon(addon: CoreCatalogAddon, targetNode: CoreModelNode?) = if (addon is MagnetAddon) addon.forMachine(targetNode) else addon
    override fun adaptRecipeDetails(emiRecipe: Any?, backingRecipe: Any?, details: CoreModelRecipe.Details?) = Recipes.adaptRecipeDetails(emiRecipe, backingRecipe, details)

    /**
     * Click adds one magnet, or swaps out a different one when the ring is full, or removes one when the ring is all this magnet.
     * Shift-click fills the ring, or replaces all magnets with this one, or removes this magnet.
     */
    override fun handleInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?, shiftClick: Toggle?) {
        if (node == null || addon == null) return
        if (!isMagnetCategory(addon)) { node.addAddon(addon.copy()) }
        else {
            val targetCount = node.countOf(addon)
            val totalMagnets = magnetCount(node)
            if (shiftClick == Toggle.ON) {
                if (totalMagnets < MAX_MAGNETS) { repeat(MAX_MAGNETS - totalMagnets) { node.addAddon(addon.copy()) } }
                else if (targetCount < MAX_MAGNETS) {
                    node.addons.removeIf { isMagnet(it) }
                    repeat(MAX_MAGNETS) { node.addAddon(addon.copy()) }
                }
                else { node.addons.removeIf { it.id == addon.id } }
            }
            else if (totalMagnets < MAX_MAGNETS) { node.addAddon(addon.copy()) }
            else if (targetCount < MAX_MAGNETS) {
                node.addons.firstOrNull { isMagnet(it) && it.id != addon.id }?.let {
                    node.removeSingleAddon(it.id)
                    node.addAddon(addon.copy())
                }
            }
            else { node.removeSingleAddon(addon.id) }
        }
        syncGeneratorCoilInput(node)
    }

    override fun handleUninstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?) {
        if (node == null || addon == null) return
        if (isMagnetCategory(addon)) { node.removeSingleAddon(addon.id) }
        else { node.removeAddon(addon.id) }
        syncGeneratorCoilInput(node)
    }

    override fun formatAddonBadge(node: CoreModelNode?, addon: CoreCatalogAddon?) = if (addon != null && isMagnet(addon)) String.format("⚡ %dx", addon.magneticForce) else ""
    override fun formatAddonSubtitle(node: CoreModelNode?, addon: CoreCatalogAddon?) = if (addon == null) "" else if (isMagnet(addon)) String.format("Magnetic Force: %dx", addon.magneticForce) else addon.getName()

    override fun buildAddonTooltip(node: CoreModelNode?, addon: CoreCatalogAddon?, isActiveAddon: Toggle?, tooltip: MutableList<Component>) {
        if (addon == null) return
        tooltip.add(Component.literal("§6⚡ ").append(Component.translatable("gui.gtcalcboard.addon.magnetic_force", addon.magneticForce)))
        val totalMagnets = magnetCount(node!!)
        val targetCount = node.countOf(addon)
        if (isActiveAddon == Toggle.ON) {
            tooltip.add(line("§7", "ring_slot", totalMagnets))
            tooltip.add(line("§c", "remove_magnet_simple"))
            return
        }
        tooltip.add(line("§7", "ring_slots", totalMagnets))
        if (targetCount > 0) tooltip.add(line("§a", "installed_magnets", targetCount))
        if (totalMagnets < MAX_MAGNETS) {
            tooltip.add(line("§a", "add_magnet_action"))
            tooltip.add(line("§d", "fill_all_action"))
        }
        else { tooltip.add(line("§e", "ring_full")) }
        if (targetCount > 0) tooltip.add(line("§c", "remove_magnet_action"))
    }

    override fun populateExtraBOMParts(node: CoreModelNode?, parts: MutableList<CoreCatalogParts.StructurePart>) { if (node != null && ITEM_CARBON_BRUSHES == node.machineIcon) parts.add(CoreCatalogParts.StructurePart(ITEM_GENERATOR_COIL, "Generator Coil", 1, CoreCatalogParts.Category.COIL)) }
    override fun computeEffectiveIngredientRate(node: CoreModelNode?, stack: Stack?, side: Side?, defaultRate: Double) = coilSuRate(node, stack, side, defaultRate, Toggle.OFF)
    override fun computeSingleMachineIngredientRate(node: CoreModelNode?, stack: Stack?, side: Side?, defaultRate: Double) = coilSuRate(node, stack, side, defaultRate, Toggle.ON)

    override fun computeOverclock(node: CoreModelNode?, targetTier: Voltage?, powerFlow: PowerFlow?): CoreModelTypes.Overclock.OverclockResult {
        val rpm = node!!.rpm
        val baseDuration = node.baseDurationTicks
        if (powerFlow == PowerFlow.GENERATOR && node.energyType == Energy.ELECTRIC_FE) {
            val generatedFePerTick = calculateTotalMagnetStrength(node) * Math.abs(rpm) * getSuToEnergyRatio()
            syncGeneratorCoilInput(node)
            return CoreModelTypes.Overclock.OverclockResult(baseDuration, generatedFePerTick, 1.0, 0)
        }
        // Kinetic consumers and motors
        val speedFactor = Math.max(0.01, rpm / 32.0)
        val rawDuration = (baseDuration * node.combinedDurationMultiplier) / speedFactor
        return CoreModelTypes.Overclock.OverclockResult(Math.max(1.0, rawDuration), node.baseEUt * (if (powerFlow == PowerFlow.GENERATOR) 1.0 else speedFactor) * node.combinedEutMultiplier, if (rawDuration < 1.0 && rawDuration > 0.0) 1.0 / rawDuration else 1.0, 0)
    }

    override fun formatEnergyStats(node: CoreModelNode?, displayMode: CoreModelTypes.PowerDisplay?): String {
        if (node == null) return ""
        val sign = if (node.isGenerator) "+" else "-"
        if (node.energyType == Energy.ELECTRIC_FE) return fmt("%s%,.2f FE/t", sign, node.role.singleMachinePower * node.machineCount * node.efficiency)
        val speedFactor = if (node.isGenerator) 1.0 else Math.max(0.01, node.rpm / 32.0)
        return fmt("%s%,.0f SU", sign, node.baseEUt * speedFactor * node.machineCount * node.efficiency)
    }

    override fun buildEnergyTooltip(node: CoreModelNode?): List<Component> {
        val lines = ArrayList<Component>()
        if (node == null) return lines
        val gen = node.isGenerator
        if (node.energyType == Energy.ELECTRIC_FE) {
            val singlePower = node.role.singleMachinePower
            lines.add(Component.literal("§e⚡ ").append(Component.translatable(if (gen) "gui.gtcalcboard.single_gen" else "gui.gtcalcboard.single_power")))
            lines.add(line("§7", if (gen) "generation" else "consumption", fmt("%,.2f", singlePower), fmt("%,.2f", singlePower / 4.0)))
        } else {
            lines.add(Component.literal(if (gen) "§6⚙ " else "§e⚙ ").append(Component.translatable(if (gen) "gui.gtcalcboard.total_gen" else "gui.gtcalcboard.total_power")))
            lines.add(line("§7", if (gen) "total_capacity" else "total_stress_impact", fmt("%,.0f", node.effectiveTotalEUt)))
            lines.add(line("§7", "rotation_speed", node.rpm))
        }
        lines.add(Component.literal(fmt("§7Duration: §f%.4fs §7(§f%,.4f cycles/s§7)", node.role.effectiveDurationSeconds, node.effectiveCyclesPerSecond)))
        return lines
    }

    override fun collectNativeCatalogRecipes(collector: MutableList<CoreModelRecipe.Searchable>) { Recipes.collectNativeCatalogRecipes(collector) }

    companion object {
        const val MOD_ID = "create_new_age"
        val CAT_GENERATOR = id("create_new_age:generator")
        val ITEM_CARBON_BRUSHES = id("create_new_age:carbon_brushes")
        val ITEM_GENERATOR_COIL = id("create_new_age:generator_coil")
        const val MAX_MAGNETS = 12
        init { CoreCatalogAddon.Factories.register(CoreCatalogAddon.Category.MAGNET) { id, name, desc, icon, _ -> MagnetAddon(id, name, desc, icon, 0) } }
        fun isMagnetCategory(addon: CoreCatalogAddon) = addon.category == CoreCatalogAddon.Category.MAGNET
        /** A magnet by category, or any addon that has a magnetic force. */
        fun isMagnet(addon: CoreCatalogAddon) = isMagnetCategory(addon) || addon.magneticForce > 0
        fun magnetCount(node: CoreModelNode) = node.addons.count { isMagnetCategory(it) }
        fun calculateTotalMagnetStrength(node: CoreModelNode) = node.addons.filter { isMagnet(it) }.sumOf { it.magneticForce }
        /** SU a generator coil takes: (24 + total magnet force) x RPM. */
        fun calculateGeneratorCoilSuRequired(node: CoreModelNode) = (24.0 + calculateTotalMagnetStrength(node)) * Math.abs(node.rpm)
        fun line(color: String, key: String, vararg args: Any?): Component = Component.literal(color).append(Component.translatable("gui.gtcalcboard.cna.$key", *args))

        fun syncGeneratorCoilInput(node: CoreModelNode) {
            if (node.inputs.isEmpty() || !node.inputs[0].isStressUnit) return
            val req = calculateGeneratorCoilSuRequired(node)
            if (Math.abs(node.inputs[0].amount - req) > 1e-6) node.inputs[0] = Stack.stressUnit(req)
        }

        fun isGeneratorCoil(node: CoreModelNode) = (node.isGenerator && node.energyType == Energy.ELECTRIC_FE) || ITEM_GENERATOR_COIL == node.machineIcon || ITEM_CARBON_BRUSHES == node.machineIcon

        /** The SU input of a generator coil follows its magnets and RPM, scaled like the default rate. */
        fun coilSuRate(node: CoreModelNode?, stack: Stack?, side: Side?, defaultRate: Double, singleMachine: Toggle): Double {
            if (node == null || stack == null || side == Side.OUTPUT || !stack.isStressUnit || !isGeneratorCoil(node)) return defaultRate
            val baseAmount = stack.amount
            val scale = if (baseAmount > EPS) defaultRate / baseAmount else if (singleMachine == Toggle.ON) node.totalParallel.toDouble() else node.machineCount * node.totalParallel * node.efficiency
            return calculateGeneratorCoilSuRequired(node) * scale
        }

        /** New Age's SU to FE ratio from its config, else its default of 15/512. */
        fun getSuToEnergyRatio() = (Reflect.call(Reflect.get(Reflect.callStatic(Reflect.cls("org.antarcticgardens.newage.config.NewAgeConfig"), "getCommon"), "suToEnergy"), "get") as? Number)?.toDouble() ?: (15.0 / 512.0)
    }

    /** Finds New Age magnets by item tag, block tag, or the IMagneticBlock interface, and reads their strength. */
    object Crawler {
        val STRENGTH_METHODS = arrayOf("getStrength", "getMagneticForce", "getForce", "getMagnetForce", "strength", "force")
        val STRENGTH_NBT_KEYS = arrayOf("Strength", "strength", "MagneticForce", "magnetic_force")

        fun discoverMagnets(collector: MutableList<CoreCatalogAddon>) {
            val seenIds = collector.mapTo(HashSet()) { it.id }
            try {
                val magnetTag = TagKey.create(Registries.ITEM, id("create_new_age:magnet"))
                val customMagnetTag = TagKey.create(Registries.BLOCK, id("create_new_age:custom_magnet"))
                for (item in ForgeRegistries.ITEMS) {
                    val itemId = keyOf(item)
                    if (itemId == null || seenIds.contains(itemId.toString())) continue
                    val stack = ItemStack(item)
                    val block = (item as? BlockItem)?.block
                    if (!(stack.`is`(magnetTag) || (block != null && (block.defaultBlockState().`is`(customMagnetTag) || block.javaClass.interfaces.any { "IMagneticBlock" == it.simpleName || it.name.endsWith(".IMagneticBlock") })))) continue
                    val force = extractMagneticForce(item, stack, block)
                    if (force <= 0) continue
                    val name = stack.hoverName.string.let { if (it.isEmpty() || it.startsWith("item.") || it.startsWith("block.")) formatDisplayName(itemId.path) else it }
                    val addon = MagnetAddon(itemId.toString(), name, "", itemId, force)
                    addon.setItemStackSample(stack)
                    addon.discoverySource = "create_new_age:magnet_spec"
                    collector.add(addon)
                    seenIds.add(itemId.toString())
                }
            } catch (ignored: Throwable) {}
        }

        /** Strength from a getter on the block or item, then a strength tag on the block, then the item's NBT. */
        fun extractMagneticForce(item: Item, stack: ItemStack, block: Block?): Int {
            invokeGetStrength(block).let { if (it > 0) return it }
            invokeGetStrength(item).let { if (it > 0) return it }
            extractForceFromBlockTags(block).let { if (it > 0) return it }
            if (stack.hasTag()) { STRENGTH_NBT_KEYS.firstOrNull { stack.tag!!.contains(it) }?.let { return stack.tag!!.getInt(it) } }
            return 0
        }

        fun extractForceFromBlockTags(block: Block?): Int {
            if (block == null) return 0
            for (tag in block.defaultBlockState().tags.toList()) {
                val tagLoc = tag.location()
                if (MOD_ID != tagLoc.namespace || !tagLoc.path.startsWith("magnets/strength_")) continue
                try {
                    val force = Math.max(0, tagLoc.path.substring("magnets/strength_".length).toInt())
                    if (force > 0) return force
                } catch (ignored: NumberFormatException) {}
            }
            return 0
        }

        fun invokeGetStrength(obj: Any?) = STRENGTH_METHODS.firstNotNullOfOrNull { (Reflect.call(obj, it) as? Number)?.toInt()?.takeIf { v -> v > 0 } } ?: 0
        fun formatDisplayName(path: String) = if (path.isEmpty()) "Magnet" else path.split("_").filter { it.isNotEmpty() }.joinToString(" ") { it[0].uppercaseChar() + it.substring(1) }
    }

    /** New Age recipe details and the generator, motor and energiser nodes. */
    object Recipes {
        const val MOD_ID = "create_new_age"

        @JvmStatic fun adaptRecipeDetails(emiRecipe: Any?, backingRecipe: Any?, details: CoreModelRecipe.Details?): Boolean {
            val catId = if (ModCompat.isEmiLoaded()) Compat.EmiCategory.of(emiRecipe) else null
            if (catId == null || catId.namespace != MOD_ID) return false
            val path = lower(catId.path)
            if ("energising" == path || "energizing" == path) {
                details!!.energyType = Energy.ELECTRIC_FE
                val energy = number(backingRecipe, "getEnergy", "energy", 5000.0)
                val duration = number(backingRecipe, "getDuration", "duration", 100.0).toInt()
                details.durationTicks = (if (duration > 0) duration else 100).toDouble()
                details.eut = energy / details.durationTicks
                details.tier = Voltage.getTierForVoltage((details.eut / 4.0).toLong())
                return true
            }
            details!!.energyType = Energy.KINETIC_SU
            details.tier = Voltage.ULV
            details.durationTicks = 100.0
            details.eut = 128.0
            details.extraInputs.add(Stack.stressUnit(128.0 * (100.0 / TICKS_PER_SECOND)))
            return true
        }

        /** The number a no-argument method gives, else the number in a field, else the fallback. */
        fun number(target: Any?, method: String, field: String, fallback: Double) = ((Reflect.call(target, method) as? Number) ?: (Reflect.get(target, field) as? Number))?.toDouble() ?: fallback
        fun createKineticGeneratorNode(stack: ItemStack?): CoreModelNode? = if (blank(stack)) null else keyOf(stack!!.item)?.let { createKineticGeneratorNode(it, stack.hoverName.string) }

        fun createKineticGeneratorNode(itemId: ResourceLocation?, displayName: String?): CoreModelNode? {
            if (itemId == null || itemId.namespace != MOD_ID) return null
            val path = itemId.path
            val name = CompatCreate.Recipes.getItemDisplayName(itemId, displayName)
            return when (path) {
                // 768 SU = 24 base stress x 32 RPM
                "generator_coil" -> node(itemId, name, 512.0, Voltage.ULV, Energy.ELECTRIC_FE, PowerFlow.GENERATOR, "generator", -768.0)
                "carbon_brushes" -> node(itemId, name, 256.0, Voltage.ULV, Energy.ELECTRIC_FE, PowerFlow.GENERATOR, "generator", -768.0)
                "basic_motor" -> node(itemId, name, 256.0, Voltage.ULV, Energy.ELECTRIC_FE, PowerFlow.CONSUMER, "motor", 512.0)
                "advanced_motor" -> node(itemId, name, 1024.0, Voltage.LV, Energy.ELECTRIC_FE, PowerFlow.CONSUMER, "motor", 2048.0)
                "reinforced_motor" -> node(itemId, name, 4096.0, Voltage.MV, Energy.ELECTRIC_FE, PowerFlow.CONSUMER, "motor", 8192.0)
                "stirling_engine" -> node(itemId, name, 1024.0, Voltage.LV, Energy.KINETIC_SU, PowerFlow.GENERATOR, "stirling_engine", 1024.0)
                "solar_heating_plate" -> node(itemId, name, 256.0, Voltage.ULV, Energy.KINETIC_SU, PowerFlow.GENERATOR, "solar_heat", 256.0)
                else -> if (path.startsWith("energiser") || path.startsWith("energizer")) node(itemId, name, 256.0, Voltage.ULV, Energy.ELECTRIC_FE, PowerFlow.CONSUMER, "energising", 0.0) else null
            }
        }

        /** A machine node; su is the SU it makes (positive) or takes (negative). */
        fun node(itemId: ResourceLocation, name: String, eut: Double, tier: Voltage, energy: Energy, powerFlow: PowerFlow, category: String, su: Double): CoreModelNode {
            val node = CoreModelNode.create(name, 20.0, eut, tier)
            node.energyType = energy
            node.setGenerator(powerFlow)
            node.machineIcon = itemId
            node.recipeCategoryId = id("$MOD_ID:$category")
            if (su < 0) node.addInput(Stack.stressUnit(-su))
            else if (su > 0) node.addOutput(Stack.stressUnit(su))
            return node
        }

        fun collectNativeCatalogRecipes(collector: MutableList<CoreModelRecipe.Searchable>) {
            if (!ModCompat.isCreateNewAgeLoaded()) return
            addRecipe(collector, "generator_coil", "Generator Coil", CompatCreate.Kinetic.ALTERNATOR)
            addRecipe(collector, "carbon_brushes", "Carbon Brushes", CompatCreate.Kinetic.ALTERNATOR)
            addRecipe(collector, "basic_motor", "Basic Motor", CompatCreate.Kinetic.MOTOR)
            addRecipe(collector, "advanced_motor", "Advanced Motor", CompatCreate.Kinetic.MOTOR)
            addRecipe(collector, "reinforced_motor", "Reinforced Motor", CompatCreate.Kinetic.MOTOR)
            addRecipe(collector, "stirling_engine", "Stirling Engine", CompatCreate.Kinetic.FUEL_ENGINE)
        }

        fun addRecipe(collector: MutableList<CoreModelRecipe.Searchable>, path: String, defaultName: String, category: CompatCreate.Kinetic) { CompatCreate.Recipes.addNativeRecipe(collector, MOD_ID, path, defaultName, category, ::createKineticGeneratorNode) }
    }

    /** A New Age magnet in a generator coil ring. Its force multiplies the FE output. */
    class MagnetAddon(id: String, name: String?, description: String?, itemIcon: ResourceLocation?, magneticForce: Int) : CoreCatalogAddon(id, name, CoreCatalogAddon.Category.MAGNET, description, itemIcon) {
        init {
            modId = "create_new_age"
            this.magneticForce = magneticForce
            setEutMultiplier(Math.max(1.0, magneticForce.toDouble()))
        }

        override fun forMachine(node: CoreModelNode?): CoreCatalogAddon {
            val cp = MagnetAddon(id, getName(), description, itemIcon, magneticForce)
            cp.modId = getModId()
            cp.setItemStackSample(getItemStackSample()?.copy())
            cp.discoverySource = discoverySource
            return cp
        }

        override fun copy(): CoreCatalogAddon {
            val cp = forMachine(null)
            cp.setDurationMultiplier(durationMultiplier)
            cp.setEutMultiplier(eutMultiplier)
            cp.setParallelMultiplier(parallelMultiplier)
            cp.powerConstant = powerConstant
            return cp
        }
    }
}
