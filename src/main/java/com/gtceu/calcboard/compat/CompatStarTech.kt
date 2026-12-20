package com.gtceu.calcboard.compat
import com.google.gson.*
import com.gtceu.calcboard.compat.CompatGregtechTurbines.Plasma
import com.gtceu.calcboard.core.*
import com.gtceu.calcboard.core.CoreCatalogAddon.Category
import com.gtceu.calcboard.core.CoreModelRecipe.Stack
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreModelTypes.ThreadingHelix
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Reflect
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.clamp
import com.gtceu.calcboard.core.CoreUtil.fluid
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.keyOf
import com.gtceu.calcboard.core.CoreUtil.lower
import com.gtceu.calcboard.core.CoreUtil.text
import java.lang.reflect.Modifier
import java.util.EnumMap
import java.util.IdentityHashMap
import java.util.Optional
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fml.ModList
import net.minecraftforge.registries.ForgeRegistries
/** Star Technology (a GregTech fork): Hellforge heat, threading helixes, plasma turbine boosters, bacteria stats. */
class CompatStarTech : CompatGregtech() {
    /** Id sets for the nested classes; a holder so using one doesn't load the whole GregTech adapter. */
    object Ids {
        fun of(vararg ids: String): Set<ResourceLocation> = ids.mapNotNull { id(it) }.toSet()
    }

    override fun <T : Any> getExtension(extensionClass: Class<T>?): Optional<T> {
        if (CoreMods.Boosters::class.java == extensionClass) return Optional.empty()
        if (CoreMods.PortProjection::class.java == extensionClass) return Optional.of(extensionClass.cast(Ports))
        return super.getExtension(extensionClass)
    }

    override fun projectInputPorts(node: CoreModelNode?, baseSpec: CoreModelRecipe.Spec?) = Ports.projectInputPorts(node, baseSpec)
    override fun projectOutputPorts(node: CoreModelNode?, baseSpec: CoreModelRecipe.Spec?) = Ports.projectOutputPorts(node, baseSpec)
    override val modId get() = "start_core"
    override val priority get() = 105

    override val isLoaded: Boolean get() {
        try { ModList.get()?.let { mods -> return listOf("start_core", "gtceu_start", "start", "star_technology").any { mods.isLoaded(it) } } } catch (ignored: Throwable) {}
        return true
    }

    override fun handlesCategory(categoryId: ResourceLocation?) = Reflection.isStarTRecipeType(categoryId)

    override fun handlesNode(node: CoreModelNode?): Boolean {
        if (node!!.energyTypeOverride == CoreModelTypes.Energy.KINETIC_SU) return false
        return Reflection.isBacterialHarvester(node) || handlesCategory(node.recipeCategoryId) || Reflection.isStarTMachine(node.machineIcon) || Turbines.isStarTTurbine(node) || HellForge.isHellForge(node) || Threading.hasThreading(node)
    }

    override fun discoverAddons(collector: MutableList<CoreCatalogAddon>, recipeOutputStacks: List<ItemStack>) { Crawler.discoverAddons(collector) }

    override fun isAddonCompatible(node: CoreModelNode?, addon: CoreCatalogAddon?): Boolean {
        if (addon!!.category == Category.CUSTOM) return true
        if (HellForge.isHellForge(node!!) && addon.category == Category.COIL) return false
        if (Turbines.isStarTTrait(addon)) return Turbines.isCompatibleStarTTrait(node, addon)
        return super.isAddonCompatible(node, addon)
    }

    override fun getApplicableAddonCategories(node: CoreModelNode?): List<Category> {
        val list = ArrayList(super.getApplicableAddonCategories(node))
        if (HellForge.isHellForge(node!!)) list.remove(Category.COIL)
        if (Reflection.isBacterialHarvester(node) && !list.contains(Category.BACTERIA_STATS)) list.add(0, Category.BACTERIA_STATS)
        if (node.isTurbine && node.isMultiblock && Turbines.isStarTTurbine(node) && !list.contains(Category.MULTIBLOCK_TRAIT)) list.add(Category.MULTIBLOCK_TRAIT)
        if (node.hasThreading() && !list.contains(Category.THREADING)) list.add(Category.THREADING)
        return list
    }

    override fun onAddonRemoved(node: CoreModelNode?, addon: CoreCatalogAddon?) {
        super.onAddonRemoved(node, addon)
        helixOf(addon!!)?.let { Threading.getThreadingConfig(node!!).setHelixCount(it, 0) }
    }

    override fun formatAddonBadge(node: CoreModelNode?, addon: CoreCatalogAddon?): String {
        val helix = helixOf(addon!!) ?: return super.formatAddonBadge(node, addon)
        val count = helixCount(node!!, addon, helix)
        return if (count > 1) "${count}x " + helix.tier.name else helix.tier.name
    }

    override fun buildAddonTooltip(node: CoreModelNode?, addon: CoreCatalogAddon?, isActiveAddon: Toggle?, tooltip: MutableList<Component>) {
        val helix = helixOf(addon!!)
        if (helix == null) {
            super.buildAddonTooltip(node, addon, isActiveAddon, tooltip)
            return
        }
        tooltip.clear()
        tooltip.add(Component.literal("§f" + helixCount(node!!, addon, helix) + "x ").append(helix.displayName))
        if (addon.getDescription().isNotEmpty()) tooltip.add(Component.literal("§7" + addon.getDescription()))
    }

    override fun formatAddonSubtitle(node: CoreModelNode?, addon: CoreCatalogAddon?) = if (addon!!.category == Category.THREADING) addon.getDescription() else super.formatAddonSubtitle(node, addon)

    // ---- plasma turbine boosters (Supreme and Nyinsane turbines) ----
    override fun supportsBoosterControl(node: CoreModelNode?) = Turbines.supportsBoost(node!!)

    override fun getBoosterDisplayComponent(node: CoreModelNode?): Component? {
        if (!Turbines.supportsBoost(node!!)) return null
        val model = Plasma.getModel(node)
        return when (Turbines.Boost.of(node)) {
            Turbines.Boost.FULL -> Component.translatable("gui.gtcalcboard.config.turbine_boost_full", if (model == Plasma.NPT) "Og" else "He3", if (model == Plasma.NPT) "3.0x" else "2.0x")
            Turbines.Boost.PASSIVE -> Component.translatable("gui.gtcalcboard.config.turbine_boost_passive", if (model == Plasma.NPT) "+50%" else "+25%")
            Turbines.Boost.NONE -> Component.translatable("gui.gtcalcboard.config.turbine_boost_none", if (model == Plasma.NPT) "0.8x" else "0.9x")
        }
    }

    override fun cycleBooster(node: CoreModelNode?, direction: Int) { Turbines.cycleTurbineBoost(node!!, direction) }
    override fun syncBoosterInputs(node: CoreModelNode?) { Turbines.syncBoosterInputs(node!!) }

    override fun buildBoosterTooltip(node: CoreModelNode?, tooltip: MutableList<Component>) {
        if (!Turbines.supportsBoost(node!!)) return
        val model = Plasma.getModel(node)
        val activeFluid = if (model == Plasma.NPT) "BEC-Og" else "SS-He3"
        val fullMult = if (model == Plasma.NPT) "3.0x" else "2.0x"
        val ws2 = "WS₂ (" + (if (model == Plasma.NPT) "2,500" else "1,000") + " B/hr)"
        when (Turbines.Boost.of(node)) {
            Turbines.Boost.FULL -> {
                tooltip.add(Component.literal("§b" + text("gui.gtcalcboard.tooltip.turbine_boost_full_desc", activeFluid, fullMult)))
                tooltip.add(Component.literal("§7• " + (if (model == Plasma.NPT) "BEC-Og (800 B/hr)" else "SS-He3 (2,500 B/hr)") + " + " + ws2))
            }
            Turbines.Boost.PASSIVE -> {
                tooltip.add(Component.literal("§e" + text("gui.gtcalcboard.tooltip.turbine_boost_passive_desc", if (model == Plasma.NPT) "+50%" else "+25%")))
                tooltip.add(Component.literal("§7• $ws2"))
                tooltip.add(Component.literal("§a★ " + text("gui.gtcalcboard.tooltip.turbine_boost_hint_full", activeFluid, fullMult)))
            }
            Turbines.Boost.NONE -> {
                tooltip.add(Component.literal("§c" + text("gui.gtcalcboard.tooltip.turbine_boost_none_desc", if (model == Plasma.NPT) "0.8x" else "0.9x")))
                tooltip.add(Component.literal("§7• " + text("gui.gtcalcboard.tooltip.turbine_boost_none_warn")))
            }
        }
    }

    override fun onMachineIconChanged(node: CoreModelNode?, oldIcon: ResourceLocation?, newIcon: ResourceLocation?) {
        super.onMachineIconChanged(node, oldIcon, newIcon)
        HellForge.ensureDefaultHeat(node!!)
        if (Turbines.supportsBoost(node)) Turbines.syncBoosterInputs(node)
        else if (Turbines.isPlasmaTurbineIcon(oldIcon)) Turbines.removeBoosterInputs(node)
    }

    override fun isThreadingAvailable(node: CoreModelNode?) = Threading.isThreadingAvailable(node!!)
    override fun hasThreading(node: CoreModelNode?) = Threading.hasThreading(node!!)
    override fun setThreadingActive(node: CoreModelNode?, active: Toggle?) { Threading.setThreadingActive(node!!, active) }

    override fun computeEffectiveIngredientRate(node: CoreModelNode?, stack: Stack?, side: Side?, defaultRate: Double): Double {
        if (isBoosterInput(node, stack, side)) return if (node!!.role.isOperational(null)) Turbines.getBoosterRatePerSec(node, stack!!.id) * node.machineCount else 0.0
        return super.computeEffectiveIngredientRate(node, stack, side, defaultRate)
    }

    override fun computeSingleMachineIngredientRate(node: CoreModelNode?, stack: Stack?, side: Side?, defaultRate: Double): Double {
        if (isBoosterInput(node, stack, side)) return if (node!!.role.isOperational(null)) Turbines.getBoosterRatePerSec(node, stack!!.id) else 0.0
        return super.computeSingleMachineIngredientRate(node, stack, side, defaultRate)
    }

    override fun canUseCoils(node: CoreModelNode?) = !HellForge.isHellForge(node!!) && super.canUseCoils(node)
    override fun isCoilMultiblock(machineId: ResourceLocation?) = !HellForge.isHellForgeMachine(machineId) && super.isCoilMultiblock(machineId)

    companion object {
        val HELIX_STAT_KEYS = arrayOf("gen", "spd", "eff", "par", "thrd")
        fun helixOf(addon: CoreCatalogAddon) = if (addon.category == Category.THREADING) ThreadingHelix.fromId(addon.id) else null
        /** How many of this helix the add-on stands for: its sample stack size, else the node's threading setup. */
        fun helixCount(node: CoreModelNode, addon: CoreCatalogAddon, helix: ThreadingHelix) = addon.getItemStackSample()?.count?.takeIf { it > 0 } ?: Threading.getThreadingConfig(node).getHelixCount(helix)
        fun isBoosterInput(node: CoreModelNode?, stack: Stack?, side: Side?) = side == Side.INPUT && Turbines.isBoosterFluid(stack!!) && Turbines.supportsBoost(node!!)

        /** Rebuilds the node's THREADING add-ons (one per helix type) from its threading setup. */
        @JvmStatic fun syncThreadingAddons(node: CoreModelNode) {
            val cfg = Threading.getThreadingConfig(node)
            node.addons.removeIf { it.category == Category.THREADING }
            for ((helix, count) in cfg.helixCounts) {
                val stats = intArrayOf(helix.general, helix.speed, helix.efficiency, helix.parallels, helix.threading)
                val desc = stats.indices.filter { stats[it] > 0 }.joinToString("") { "+" + stats[it] * count + " " + text("gui.gtcalcboard.threading.stat." + HELIX_STAT_KEYS[it]) + " " }
                val addon = CoreCatalogAddon(helix.id.toString(), "${count}x " + helix.englishName, Category.THREADING, desc.trim(), helix.id)
                addon.setParallelMultiplier(1)
                try { item(helix.id)?.let { addon.setItemStackSample(ItemStack(it, count)) } } catch (ignored: Throwable) {} // the item registry isn't there in unit tests
                addon.discoverySource = "Star Technology Threading Helix [" + helix.tier.name + "]"
                node.addons.add(addon)
            }
        }
    }

    /** Star Technology add-on items (parallel hatches, reflectors, maintenance) and built-in traits. */
    object Crawler {
        val STAR_T_MAINTENANCE_IDS = Ids.of("start_core:sterile_cleaning_maintenance_hatch", "start_core:auto_maintenance_hatch", "start_core:cleaning_maintenance_hatch")

        fun discoverAddons(collector: MutableList<CoreCatalogAddon>) {
            val seenIds = collector.mapTo(HashSet()) { it.id }
            addBuiltinStarTTraits(collector, seenIds)
            try {
                for (item in ForgeRegistries.ITEMS) {
                    val itemId = keyOf(item)
                    if (itemId == null || (itemId.namespace != "start_core" && itemId.namespace != "gtceu_start")) continue
                    if (!isAddonCandidate(itemId) || CoreCatalog.Crawler.isItemDisabledOrHidden(item, null)) continue
                    val stack = ItemStack(item)
                    sequenceOf({ CompatGregtechHardware.Parallel.parseParallelHatch(stack, itemId) }, { CompatGregtechHardware.Reflectors.parseReflectorItem(stack, itemId) }, { if (STAR_T_MAINTENANCE_IDS.contains(itemId)) builtin(itemId.path, Category.MAINTENANCE, itemId, "Star Technology Maintenance Hatch Specification [$itemId]") else null }).firstNotNullOfOrNull { parse -> parse()?.takeIf { seenIds.add(it.id) } }?.let { collector.add(it) }
                }
            } catch (ignored: Throwable) {}
        }

        /** A start_core add-on whose name and description are the lang keys gui.gtcalcboard.addon.[path](.desc). */
        fun builtin(path: String, category: Category, icon: ResourceLocation?, source: String) = CoreCatalogAddon("start_core:$path", "gui.gtcalcboard.addon.$path", category, "gui.gtcalcboard.addon.$path.desc", icon).also { it.discoverySource = source }

        fun addTrait(list: MutableList<CoreCatalogAddon>, seenIds: MutableSet<String>?, path: String, icon: ResourceLocation?, parallel: Int, eut: Double, source: String) {
            val addon = builtin(path, Category.MULTIBLOCK_TRAIT, icon, source)
            addon.setParallelMultiplier(parallel)
            addon.setEutMultiplier(eut)
            add(list, seenIds, addon)
        }

        fun add(list: MutableList<CoreCatalogAddon>, seenIds: MutableSet<String>?, addon: CoreCatalogAddon) { if (if (seenIds != null) seenIds.add(addon.id) else list.none { it.id == addon.id }) list.add(addon) }

        @JvmStatic fun addBuiltinStarTTraits(list: MutableList<CoreCatalogAddon>, seenIds: MutableSet<String>?) {
            add(list, seenIds, builtin("sterile_cleaning_maintenance_hatch", Category.MAINTENANCE, id("start_core:sterile_cleaning_maintenance_hatch"), "Star Technology Sterile Cleaning Maintenance Hatch Specification"))
            addTrait(list, seenIds, "distilled_water_coolant", CompatGregtechCombustion.START_MCF, 1, 1.2, "Star Technology MCF Distilled Water Cooling Boost (+20%)")
            addTrait(list, seenIds, "deionized_water_coolant", CompatGregtechCombustion.START_MCF, 1, 1.4, "Star Technology MCF Deionized Water Cooling Boost (+40%)")
            addTrait(list, seenIds, "t1_oxidizer_boost", CompatGregtechCombustion.START_T1_COMBUSTION, 2, 5.0, "Star Technology T1 Combustion Module WFNA Boost (5x EU/t, 2x fuel)")
            addTrait(list, seenIds, "t2_oxidizer_boost", CompatGregtechCombustion.START_T2_COMBUSTION, 2, 6.0, "Star Technology T2 Combustion Module RFNA Boost (6x EU/t, 2x fuel)")
            addTrait(list, seenIds, "t3_oxidizer_boost", CompatGregtechCombustion.START_T3_COMBUSTION, 2, 4.0, "Star Technology T3 Rocket Module O2F2 Boost (8A UV, 2x fuel)")
            addTrait(list, seenIds, "t4_oxidizer_boost", CompatGregtechCombustion.START_T4_COMBUSTION, 2, 6.0, "Star Technology T4 Rocket Module FCSO Boost (12A UEV, 2x fuel)")
        }

        fun isAddonCandidate(id: ResourceLocation) = STAR_T_MAINTENANCE_IDS.contains(id) || lower(id.path).split(Regex("[._/-]")).any { it == "parallel" || it == "reflector" || it == "hatch" }
    }

    /** Colony stats (1 to 5) of the Bacterial Hydrocarbon Harvester. */
    object Bacteria {
        const val DEFAULT_STAT = 5
        val BACTERIA_PRODUCTION: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("start_bacteria_production", DEFAULT_STAT))
        val BACTERIA_METABOLISM: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("start_bacteria_metabolism", DEFAULT_STAT))
        fun get(node: CoreModelNode, key: CoreModelProps.Key<Int>) = clamp(node.properties.get(key), 1, 5)
        fun set(node: CoreModelNode, key: CoreModelProps.Key<Int>, value: Int) { node.properties.set(key, clamp(value, 1, 5)) }
        @JvmStatic fun getProduction(node: CoreModelNode) = get(node, BACTERIA_PRODUCTION)
        @JvmStatic fun setProduction(node: CoreModelNode, production: Int) { set(node, BACTERIA_PRODUCTION, production) }
        @JvmStatic fun getMetabolism(node: CoreModelNode) = get(node, BACTERIA_METABOLISM)
        @JvmStatic fun setMetabolism(node: CoreModelNode, metabolism: Int) { set(node, BACTERIA_METABOLISM, metabolism) }
    }

    /** Hellforge and Infernal Rotary Engine: every 450 MK above the recipe's heat doubles the parallel. */
    object HellForge {
        enum class HeatingFluid(@JvmField val maxTempMK: Int, @JvmField val heatPerBucketMK: Int) {
            FLAMEWAKE_SOLVENT(900, 50), CINDERBREW_SOLVENT(1350, 10), EMBERHEART_NECTAR(1800, 75), COREFIRE_NECTAR(2250, 15), IGNIFEROUS_ELIXIR(2700, 100), INFERNUM_ELIXIR(3150, 20), BLAZING_PHLOGISTON(3600, 125), HELLFIRE_ESSENCE(4050, 25);

            /** The in-game fluid name (Star Technology's id first, then GregTech's), else the English name. */
            val displayName: String get() {
                val path = lower(name)
                return fluidName(id("start_core:$path")) ?: fluidName(id("gtceu:$path")) ?: path.split("_").joinToString(" ") { it[0].uppercaseChar() + it.substring(1) }
            }
        }

        @JvmField val ALL_FLUIDS: List<HeatingFluid> = HeatingFluid.entries
        val HELLFORGE_CATEGORIES = Ids.of("gtceu:hellforge", "gtceu:hellforge_heating", "start_core:hellforge", "start_core:hellforge_heating")
        val BOOSTED_HELLFORGE_MACHINES = Ids.of("start_core:fornaxs_infernal_rotary_engine", "gtceu:fornaxs_infernal_rotary_engine")
        val HELLFORGE_MACHINES = Ids.of("start_core:hellforge", "gtceu:hellforge", "start_core:fornaxs_infernal_rotary_engine", "gtceu:fornaxs_infernal_rotary_engine")

        init {
            for (machine in HELLFORGE_MACHINES) {
                CoreCatalogMultiblocks.registerMultiblock(machine)
                CoreCatalogMultiblocks.registerBatchModeMultiblock(machine)
            }
            BOOSTED_HELLFORGE_MACHINES.forEach { CoreCatalogMultiblocks.registerThroughputBoostingMultiblock(it) }
        }

        @JvmStatic fun isHellForgeMachine(machineId: ResourceLocation?) = machineId != null && HELLFORGE_MACHINES.contains(machineId)
        @JvmStatic fun isHellForge(node: CoreModelNode) = node.recipeCategoryId?.let { HELLFORGE_CATEGORIES.contains(it) } == true || isHellForgeMachine(node.machineIcon) || node.availableWorkstations.any { isHellForgeMachine(it) }
        @JvmStatic fun getRequiredTemperature(node: CoreModelNode) = node.properties.get(CompatGregtech.Properties.EBF_TEMPERATURE).let { if (it > 0) it else Math.max(0, node.recipeTemperature) }
        /** The coolest fluid that reaches the temperature, or the hottest one. */
        @JvmStatic fun getFluidForTemperature(requiredTempMK: Int) = ALL_FLUIDS.firstOrNull { it.maxTempMK >= requiredTempMK } ?: HeatingFluid.HELLFIRE_ESSENCE
        @JvmStatic fun getSelectedFluid(node: CoreModelNode) = getFluidForTemperature(getOperatingTemperature(node))
        fun normalizeTemperature(tempMK: Int) = if (tempMK <= 0) HeatingFluid.FLAMEWAKE_SOLVENT.maxTempMK else getFluidForTemperature(tempMK).maxTempMK
        /** The chosen fluid's heat, or by default the coolest fluid hot enough for the recipe. */
        @JvmStatic fun getOperatingTemperature(node: CoreModelNode) = normalizeTemperature(node.properties.get(Properties.HELLFORGE_TEMP).let { if (it > 0) it else getRequiredTemperature(node) })

        @JvmStatic fun setOperatingTemperature(node: CoreModelNode, tempMK: Int) {
            node.properties.set(Properties.HELLFORGE_TEMP, normalizeTemperature(tempMK))
            purgeLegacyCoilAddons(node)
            node.markOverclockDirty()
            node.role.markDirty()
        }

        @JvmStatic fun ensureDefaultHeat(node: CoreModelNode) {
            if (!isHellForge(node)) return
            purgeLegacyCoilAddons(node)
            val req = getRequiredTemperature(node)
            if (node.properties.get(Properties.HELLFORGE_TEMP) <= 0 && req > 0) setOperatingTemperature(node, getFluidForTemperature(req).maxTempMK)
        }

        /** The Hellforge takes no coils; older boards may still have some. */
        @JvmStatic fun purgeLegacyCoilAddons(node: CoreModelNode) {
            if (node.addons.removeIf { it.category === Category.COIL }) {
                node.markOverclockDirty()
                node.role.markDirty()
            }
        }

        @JvmStatic fun cycleTemperature(node: CoreModelNode, direction: Int) { if (isHellForge(node)) setOperatingTemperature(node, ALL_FLUIDS[Math.floorMod(ALL_FLUIDS.indexOf(getSelectedFluid(node)) + direction, ALL_FLUIDS.size)].maxTempMK) }

        @JvmStatic fun computeInfernalParallel(node: CoreModelNode): Int {
            if (!isHellForge(node)) return 1
            val reqTemp = getRequiredTemperature(node)
            return if (reqTemp <= 0) 1 else computeInfernalParallelForTemp(reqTemp, getOperatingTemperature(node))
        }

        @JvmStatic fun computeInfernalParallelForTemp(requiredTempMK: Int, operatingTempMK: Int) = 1 shl Math.min(20, computeExcessTiers(requiredTempMK, operatingTempMK))
        @JvmStatic fun computeExcessTiers(requiredTempMK: Int, operatingTempMK: Int) = if (requiredTempMK <= 0 || operatingTempMK < requiredTempMK) 0 else (operatingTempMK - requiredTempMK) / 450

        fun fluidName(fluidId: ResourceLocation?): String? {
            try {
                if (ForgeRegistries.FLUIDS.isEmpty) return null
                val stack = FluidStack(fluid(fluidId) ?: return null, 1000)
                if (stack.isEmpty) return null
                val name = stack.displayName.string
                if (name.isNullOrBlank() || name.startsWith("fluid.") || name.startsWith("block.")) return null
                return name.replace(Regex("§[0-9a-fk-or]"), "").trim()
            } catch (ignored: RuntimeException) { return null } catch (ignored: LinkageError) { return null }
        }
    }

    /** Saved node properties: the Hellforge heat and the threading setup. */
    object Properties {
        @JvmField val HELLFORGE_TEMP: CoreModelProps.Key<Int> = CoreModelProps.register(CoreModelProps.Key.ofInt("start_hellforge_temp", 0))

        @Suppress("UNCHECKED_CAST")
        @JvmField val THREADING_CONFIG: CoreModelProps.Key<ThreadingConfig?> = CoreModelProps.register(CoreModelProps.Key("threading_config", ThreadingConfig::class.java as Class<ThreadingConfig?>, null, { tag, cfg -> if (cfg?.isActive == true) tag.putString("threading_config", cfg.toJson().toString()) }, { tag ->
            val cfg = ThreadingConfig()
            val json = if (tag.contains("threading_config")) tag.getString("threading_config") else tag.getString("threadingJson")
            if (json.isNotEmpty()) { try { cfg.fromJson(JsonParser.parseString(json).asJsonObject) } catch (ignored: Throwable) {} }
            cfg
        }, { tag -> tag.contains("threading_config") || tag.contains("threadingJson") }))
    }

    /** Star Technology classes and recipe types, looked up by reflection (the mod is not on the compile path). */
    object Reflection {
        val BACTERIAL_HARVESTER_RECIPE_ID = id("gtceu:bacterial_hydrocarbon_harvester")
        val BACTERIAL_HARVESTER_MACHINES = Ids.of("start_core:bacterial_hydrocarbon_harvester", "gtceu:bacterial_hydrocarbon_harvester")
        val START_NAMESPACES = setOf("start_core", "gtceu_start", "start", "star_technology")
        val BULKING_CLASSES = setOf("com.startechnology.start_core.machine.bulking.BulkingMachine", "com.startechnology.start_core.machine.bulking.BulkingCoiledMachine", "com.startechnology.start_core.machine.bulking.BulkingThreadedMachine")
        val START_RECIPE_MODIFIER_NAMES = IdentityHashMap<Any, String>()
        val START_RECIPE_TYPE_IDS = HashSet(Ids.of("gtceu:hellforge", "gtceu:hellforge_heating", "start_core:hellforge", "start_core:hellforge_heating", "gtceu:bacterial_hydrocarbon_harvester", "gtceu:large_rotor_machine", "gtceu:gate_construction", "gtceu:stargate_component_assembly", "gtceu:reflector_fusion_reactor", "gtceu:bacterial_breeding_vat", "gtceu:bacterial_runic_mutator", "gtceu:abyssal_containment", "gtceu:gcrop_mutator", "gtceu:gcrop_breeder", "gtceu:gcrop_harvester", "gtceu:void_mesh", "gtceu:void_gas_collector", "gtceu:genome_gathering", "gtceu:genome_mixing", "gtceu:genome_separating", "gtceu:genome_insertion", "gtceu:vacuum_chemical_reaction_chamber"))
        @JvmField val STAR_T_LOADED: Toggle
        val I_BULKING_CLASS = Reflect.cls("com.startechnology.start_core.machine.bulking.IBulking")

        init {
            // StarTRecipeModifiers' public static fields are the modifiers; their field names are the display names.
            val modifiers = Reflect.cls("com.startechnology.start_core.recipe.StarTRecipeModifiers")
            STAR_T_LOADED = if (modifiers != null) Toggle.ON else Toggle.OFF
            for (name in staticFieldNames(modifiers)) { Reflect.getStatic(modifiers, name)?.let { START_RECIPE_MODIFIER_NAMES[it] = name.uppercase() } }
            val types = Reflect.cls("com.startechnology.start_core.recipe.StarTRecipeTypes")
            for (name in staticFieldNames(types)) { recipeTypeId(Reflect.getStatic(types, name))?.let { START_RECIPE_TYPE_IDS.add(it) } }
        }

        fun staticFieldNames(cls: Class<*>?) = cls?.fields?.filter { Modifier.isStatic(it.modifiers) }?.map { it.name } ?: listOf()
        fun isStarTNamespace(namespace: String) = START_NAMESPACES.contains(lower(namespace))
        fun isStarTRecipeType(categoryId: ResourceLocation?) = categoryId != null && (isStarTNamespace(categoryId.namespace) || START_RECIPE_TYPE_IDS.contains(categoryId))
        fun isStarTMachine(icon: ResourceLocation?) = icon != null && (isStarTNamespace(icon.namespace) || BACTERIAL_HARVESTER_MACHINES.contains(icon) || CoreCatalogMultiblocks.isThreadingMultiblock(icon))
        @JvmStatic fun isBacterialHarvester(node: CoreModelNode?) = node != null && (BACTERIAL_HARVESTER_RECIPE_ID == node.recipeCategoryId || node.machineIcon?.let { BACTERIAL_HARVESTER_MACHINES.contains(it) } == true)

        fun isBulkingMachineClass(cls: Class<*>?): Boolean {
            if (cls == null) return false
            if (I_BULKING_CLASS != null && I_BULKING_CLASS.isAssignableFrom(cls)) return true
            return generateSequence<Class<*>>(cls) { it.superclass }.takeWhile { it != Any::class.java }.any { c -> BULKING_CLASSES.contains(c.name) || c.interfaces.any { "com.startechnology.start_core.machine.bulking.IBulking" == it.name } }
        }

        /** Display name of a Star Technology recipe modifier, or null when it isn't one. */
        fun getRecipeModifierName(modifier: Any?): String? = START_RECIPE_MODIFIER_NAMES[modifier] ?: (Reflect.call(modifier, "getId") ?: Reflect.get(modifier, "id"))?.toString()?.uppercase()
        fun recipeTypeId(obj: Any?) = obj as? ResourceLocation ?: Reflect.get(obj, "registryName") as? ResourceLocation ?: Reflect.call(obj, "getId") as? ResourceLocation
    }

    /**
     * Supreme (SPT) and Nyinsane (NPT) plasma turbines. Booster levels, from StarT Core's BoostedPlasmaTurbine:
     * 0 no tungsten disulfide (SPT 0.9x, NPT 0.8x), 1 tungsten disulfide only (1.25x, 1.5x),
     * 2 plus superstate helium-3 or BEC-Og (2x, 3x).
     */
    object Turbines {
        val SPT_ICONS = Ids.of("start_core:supreme_plasma_turbine", "gtceu:supreme_plasma_turbine")
        val NPT_ICONS = Ids.of("start_core:nyinsane_plasma_turbine", "gtceu:nyinsane_plasma_turbine")
        val TUNGSTEN_DISULFIDE = id("gtceu:tungsten_disulfide")
        val SUPERSTATE_HELIUM_3 = id("gtceu:superstate_helium_3")
        val BEC_OG = id("gtceu:bec_og")
        val STAR_T_BOOSTER_FLUIDS = setOf(TUNGSTEN_DISULFIDE, SUPERSTATE_HELIUM_3, BEC_OG)
        fun isSptIcon(icon: ResourceLocation?) = icon != null && SPT_ICONS.contains(icon)
        fun isNptIcon(icon: ResourceLocation?) = icon != null && NPT_ICONS.contains(icon)
        fun isPlasmaTurbineIcon(icon: ResourceLocation?) = isSptIcon(icon) || isNptIcon(icon)
        fun isStarTTurbine(node: CoreModelNode) = Plasma.getModel(node).let { it == Plasma.SPT || it == Plasma.NPT }
        fun supportsBoost(node: CoreModelNode) = node.isTurbine && Plasma.isPlasmaTurbine(node) && isStarTTurbine(node)

        /** Booster fluids fed to a plasma turbine: none, tungsten disulfide only, or that plus the active fluid. */
        enum class Boost {
            NONE, PASSIVE, FULL;
            fun step(direction: Int) = entries[Math.floorMod(ordinal + direction, entries.size)]
            companion object { fun of(node: CoreModelNode) = if (!node.properties.get(CompatGregtech.Properties.LUBRICANT_BOOST)) NONE else if (node.properties.get(CompatGregtech.Properties.COOLANT_BOOST)) FULL else PASSIVE }
        }

        @JvmStatic fun getTurbineBoostMultiplier(node: CoreModelNode): Double {
            if (!supportsBoost(node)) return 1.0
            return when (Boost.of(node)) {
                Boost.NONE -> if (Plasma.getModel(node) == Plasma.NPT) 0.8 else 0.9
                Boost.PASSIVE -> if (Plasma.getModel(node) == Plasma.NPT) 1.50 else 1.25
                Boost.FULL -> if (Plasma.getModel(node) == Plasma.NPT) 3.0 else 2.0
            }
        }

        fun cycleTurbineBoost(node: CoreModelNode, direction: Int) {
            if (!supportsBoost(node)) return
            val next = Boost.of(node).step(direction)
            node.properties.set(CompatGregtech.Properties.LUBRICANT_BOOST, next != Boost.NONE)
            node.properties.set(CompatGregtech.Properties.COOLANT_BOOST, next == Boost.FULL)
            syncBoosterInputs(node)
        }

        fun isBoosterFluid(stack: Stack) = stack.isFluid && STAR_T_BOOSTER_FLUIDS.contains(stack.id)

        /** mB per second: tungsten disulfide from level 1, the active fluid only at level 2. */
        fun getBoosterRatePerSec(node: CoreModelNode, fluidId: ResourceLocation?): Double {
            if (!supportsBoost(node)) return 0.0
            val model = Plasma.getModel(node)
            val boost = Boost.of(node)
            if (boost != Boost.NONE && TUNGSTEN_DISULFIDE == fluidId) return (if (model == Plasma.NPT) 2500.0 else 1000.0) / 3.6
            if (boost == Boost.FULL && (if (model == Plasma.NPT) BEC_OG else SUPERSTATE_HELIUM_3) == fluidId) return (if (model == Plasma.NPT) 800.0 else 2500.0) / 3.6
            return 0.0
        }

        fun removeBoosterInputs(node: CoreModelNode) { node.inputs.removeIf { isBoosterFluid(it) } }

        /** Replaces the booster fluid inputs with the ones the current level uses, per recipe run. */
        fun syncBoosterInputs(node: CoreModelNode) {
            if (!supportsBoost(node)) return
            removeBoosterInputs(node)
            val model = Plasma.getModel(node)
            val boost = Boost.of(node)
            val parallel = Math.max(1, node.totalParallel)
            val durationSec = Math.max(0.05, node.role.effectiveDurationSeconds)
            if (boost != Boost.NONE) node.inputs.add(Stack.fluid(TUNGSTEN_DISULFIDE, "Tungsten Disulfide", getBoosterRatePerSec(node, TUNGSTEN_DISULFIDE) * durationSec / parallel, 1.0))
            if (boost == Boost.FULL) {
                val active = if (model == Plasma.NPT) BEC_OG else SUPERSTATE_HELIUM_3
                node.inputs.add(Stack.fluid(active, if (model == Plasma.NPT) "Oganesson Stabilized BEC" else "Superstate Helium 3", getBoosterRatePerSec(node, active) * durationSec / parallel, 1.0))
            }
        }

        fun isSptTraitId(id: String) = id.startsWith("start_core:spt_") || id.startsWith("gtceu:spt_")
        fun isNptTraitId(id: String) = id.startsWith("start_core:npt_") || id.startsWith("gtceu:npt_")
        @JvmStatic fun isStarTTrait(addon: CoreCatalogAddon) = isSptTraitId(addon.id) || isNptTraitId(addon.id)
        /** SPT traits fit only Supreme turbines, NPT traits only Nyinsane ones. */
        @JvmStatic fun isCompatibleStarTTrait(node: CoreModelNode, addon: CoreCatalogAddon) = if (isSptIcon(node.machineIcon)) isSptTraitId(addon.id) else isNptIcon(node.machineIcon) && isNptTraitId(addon.id)
    }

    /** Threading on Star Technology multiblocks. */
    object Threading {
        /** The node's threading setup, created when missing; picks up the machine's helix slots. */
        @JvmStatic fun getThreadingConfig(node: CoreModelNode): ThreadingConfig {
            val cfg = node.properties.get(Properties.THREADING_CONFIG) ?: ThreadingConfig().also { node.properties.set(Properties.THREADING_CONFIG, it) }
            val max = CoreCatalogMultiblocks.getMaxHelixCount(node.machineIcon)
            if (max > 0 && cfg.maxHelixCapacity <= 0) cfg.maxHelixCapacity = max
            return cfg
        }

        @JvmStatic fun setThreadingConfig(node: CoreModelNode, cfg: ThreadingConfig?) { node.properties.set(Properties.THREADING_CONFIG, cfg) }
        @JvmStatic fun isThreadingAvailable(node: CoreModelNode) = CoreCatalogMultiblocks.getMaxHelixCount(node) > 0
        @JvmStatic fun hasThreading(node: CoreModelNode) = CoreCatalogMultiblocks.isThreadingMultiblock(node.machineIcon) || node.properties.get(Properties.THREADING_CONFIG)?.isActive == true

        /** Turning on switches to a threading controller; turning off clears helixes and switches back. */
        @JvmStatic fun setThreadingActive(node: CoreModelNode, active: Toggle?) {
            if (active == Toggle.ON) {
                getThreadingConfig(node).active = Toggle.ON
                node.availableWorkstations.firstOrNull { CoreCatalogMultiblocks.isThreadingMultiblock(it) }?.let { node.machineIcon = it }
                return
            }
            node.properties.get(Properties.THREADING_CONFIG)?.reset()
            node.addons.removeIf { it.category === Category.THREADING }
            val mbWs = node.multiblockWorkstation
            if (CoreCatalogMultiblocks.isThreadingMultiblock(node.machineIcon) && mbWs != null && !CoreCatalogMultiblocks.isThreadingMultiblock(mbWs)) node.machineIcon = mbWs
        }
    }

    /** Threading multiblock helixes and its points in speed, efficiency, parallels and threads. */
    class ThreadingConfig {
        @JvmField val helixCounts: MutableMap<ThreadingHelix, Int> = EnumMap(ThreadingHelix::class.java)

        var maxHelixCapacity = 0
            set(value) { field = Math.max(0, value) }

        @JvmField var assignedSpeed = 0
        @JvmField var assignedEfficiency = 0
        @JvmField var assignedParallels = 0
        @JvmField var assignedThreading = 0
        var active = Toggle.OFF
        /** The four point pools, by their saved names. */
        val pools get() = listOf("speed" to ::assignedSpeed, "efficiency" to ::assignedEfficiency, "parallels" to ::assignedParallels, "threading" to ::assignedThreading)
        val totalHelixCount: Int get() = helixCounts.values.sum()
        fun getHelixCount(helix: ThreadingHelix) = helixCounts.getOrDefault(helix, 0)

        fun setHelixCount(helix: ThreadingHelix, count: Int) {
            if (count <= 0) helixCounts.remove(helix)
            else helixCounts[helix] = count
            clampAssignments()
        }

        /** Adds helixes up to the machine's slot count; negative deltas remove. */
        fun addHelixCount(helix: ThreadingHelix, delta: Int) {
            val current = getHelixCount(helix)
            if (delta > 0 && maxHelixCapacity > 0) {
                val allowed = Math.min(delta, maxHelixCapacity - totalHelixCount)
                if (allowed > 0) setHelixCount(helix, current + allowed)
            }
            else { setHelixCount(helix, Math.max(0, current + delta)) }
        }

        fun setAssignedSpeed(assignedSpeed: Int) {
            this.assignedSpeed = Math.max(0, assignedSpeed)
            clampAssignments()
        }

        fun setAssignedEfficiency(assignedEfficiency: Int) {
            this.assignedEfficiency = Math.max(0, assignedEfficiency)
            clampAssignments()
        }

        fun setAssignedParallels(assignedParallels: Int) {
            this.assignedParallels = Math.max(0, assignedParallels)
            clampAssignments()
        }

        fun setAssignedThreading(assignedThreading: Int) {
            this.assignedThreading = Math.max(0, assignedThreading)
            clampAssignments()
        }

        fun sum(stat: (ThreadingHelix) -> Int) = helixCounts.entries.sumOf { stat(it.key) * it.value }
        val baseGeneral: Int get() = sum { it.general }
        val baseSpeed: Int get() = sum { it.speed }
        val baseEfficiency: Int get() = sum { it.efficiency }
        val baseParallels: Int get() = sum { it.parallels }
        val baseThreading: Int get() = sum { it.threading }
        val totalAssignedGeneral: Int get() = assignedSpeed + assignedEfficiency + assignedParallels + assignedThreading
        val remainingGeneral: Int get() = Math.max(0, baseGeneral - totalAssignedGeneral)

        /** Takes back over-assigned general points: threads first, then parallels, efficiency, speed. */
        fun clampAssignments() {
            var over = totalAssignedGeneral - baseGeneral
            if (over <= 0) return
            for (pool in listOf(::assignedThreading, ::assignedParallels, ::assignedEfficiency)) {
                val take = Math.min(over, pool.get())
                pool.set(pool.get() - take)
                over -= take
            }
            assignedSpeed = Math.max(0, assignedSpeed - over)
        }

        /** Each speed level n (triangular: 100, 300, 600... points) halves the duration. */
        fun calculateDurationMultiplier(): Double {
            val totalSpeed = baseSpeed + assignedSpeed
            if (totalSpeed <= 0) return 1.0
            return Math.pow(0.5, (-1.0 + Math.sqrt(1.0 + 8.0 * (totalSpeed / 100.0))) / 2.0)
        }

        fun calculateEnergyMultiplier() = (baseEfficiency + assignedEfficiency).let { if (it <= 0) 1.0 else 30.0 / (30.0 + it) }
        val effectiveParallels: Int get() = 1 + (baseParallels + assignedParallels) / 20
        val effectiveThreads: Int get() = 1 + (baseThreading + assignedThreading) / 5
        val finalDurationMultiplier: Double get() = calculateDurationMultiplier() * Math.sqrt(effectiveParallels.toDouble())
        val isActive: Boolean get() = active == Toggle.ON || helixCounts.isNotEmpty() || totalAssignedGeneral > 0

        fun reset() {
            helixCounts.clear()
            pools.forEach { it.second.set(0) }
            active = Toggle.OFF
        }

        fun toJson(): JsonObject {
            val json = JsonObject()
            if (active == Toggle.ON) json.addProperty("active", true)
            if (helixCounts.isNotEmpty()) json.add("helixes", JsonObject().also { counts -> helixCounts.forEach { (helix, count) -> counts.addProperty(helix.name, count) } })
            for ((key, pool) in pools) { if (pool.get() > 0) json.addProperty(key, pool.get()) }
            return json
        }

        fun fromJson(json: JsonObject) {
            reset()
            if (json.has("active")) active = if (json.get("active").asBoolean) Toggle.ON else Toggle.OFF
            if (json.has("helixes") && json.get("helixes").isJsonObject) {
                val counts = json.getAsJsonObject("helixes")
                for (key in counts.keySet()) { ThreadingHelix.fromId(key)?.let { helix -> counts.get(key).asInt.let { if (it > 0) helixCounts[helix] = it } } }
            }
            for ((key, pool) in pools) { if (json.has(key)) pool.set(json.get(key).asInt) }
            clampAssignments()
        }
    }

    /**
     * Port scaling for the Bacterial Hydrocarbon Harvester: sugar and biomass inputs grow with metabolism
     * (2^m and 100 * 2^m), outputs with production (amount / 5 per point). Other machines use GregTech's ports.
     */
    object Ports : CoreMods.PortProjection {
        val SUGAR_ID = id("minecraft:sugar")
        val BIOMASS_ID = id("gtceu:biomass")

        override fun projectInputPorts(node: CoreModelNode?, baseSpec: CoreModelRecipe.Spec?): List<CoreModelTypes.Ports.Projected> {
            if (!Reflection.isBacterialHarvester(node)) return CompatGregtech.Ports.projectInputPorts(node, baseSpec)
            val metabolism = Bacteria.getMetabolism(node!!)
            return project(baseSpec?.baseInputs, node.inputs) { if (it.type == Stack.Type.ITEM && SUGAR_ID == it.id) it.withAmount((1 shl metabolism).toDouble()) else if (it.type == Stack.Type.FLUID && BIOMASS_ID == it.id) it.withAmount((100 shl metabolism).toDouble()) else it.copy() }
        }

        override fun projectOutputPorts(node: CoreModelNode?, baseSpec: CoreModelRecipe.Spec?): List<CoreModelTypes.Ports.Projected> {
            if (!Reflection.isBacterialHarvester(node)) return CompatGregtech.Ports.projectOutputPorts(node, baseSpec)
            val production = Bacteria.getProduction(node!!)
            return project(baseSpec?.baseOutputs, node.outputs) { it.withAmount(it.amount / 5.0 * production) }
        }

        fun project(fromSpec: List<Stack>?, fromNode: List<Stack>, scale: (Stack) -> Stack) = (if (!blank(fromSpec)) fromSpec!! else fromNode).mapIndexed { i, s -> CoreModelTypes.Ports.Projected.ofCore(scale(s), i) }
    }
}
