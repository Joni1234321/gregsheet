package com.gtceu.calcboard.core
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreModelTypes.Build
import com.gtceu.calcboard.core.CoreModelTypes.PowerFlow
import com.gtceu.calcboard.core.CoreModelTypes.Side
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.Optional
import java.util.concurrent.*
import java.util.function.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
/** The registry of mod adapters; the adapters themselves are found at run time so this file needs no optional mod. */
object CoreMods {
    val ADAPTERS: MutableList<Adapter> = CopyOnWriteArrayList()
    val ADAPTER_MAP: MutableMap<String, Adapter> = ConcurrentHashMap()
    @JvmField var fallbackAdapter: Adapter = DefaultFallbackAdapter()
    var initialized = Toggle.OFF
    init { init() }

    @JvmStatic @Synchronized fun init() {
        if (initialized == Toggle.ON) return
        initialized = Toggle.ON
        register(fallbackAdapter)
        try { Class.forName("com.gtceu.calcboard.compat.Compat").getMethod("registerBuiltinAdapters").invoke(null) } catch (ignored: Throwable) {}
        // Adapters from other mods and KubeJS
        try {
            val event = CoreModelTypes.Events.AdapterRegister()
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(event)
            event.getRegisteredAdapters().forEach { register(it) }
        } catch (ignored: Throwable) {}
    }

    @JvmStatic @Synchronized fun register(adapter: Adapter?) {
        if (adapter == null) return
        ADAPTERS.removeIf { it.modId == adapter.modId }
        ADAPTERS.add(adapter)
        ADAPTERS.sortWith { a, b -> Integer.compare(b.priority, a.priority) }
        ADAPTER_MAP[adapter.modId] = adapter
        try { adapter.initialize() } catch (ignored: Throwable) {} // an adapter's mod may be missing or broken
    }

    @JvmStatic fun getAllLoadedAdapters(): List<Adapter> {
        init()
        return ADAPTERS.filter { it.isLoaded }
    }

    @JvmStatic fun setFallbackAdapter(fallback: Adapter?) { if (fallback != null) fallbackAdapter = fallback }

    @JvmStatic fun getAdapterForModId(modId: String): Adapter {
        init()
        return ADAPTER_MAP.getOrDefault(modId, fallbackAdapter)
    }

    @JvmStatic fun isCategorySupported(categoryId: ResourceLocation?): Boolean {
        init()
        if (categoryId == null) return false
        for (a in ADAPTERS) { if (!a.isGenericFallback && a.isLoaded && a.handlesCategory(categoryId)) return true }
        return "minecraft" == categoryId.namespace
    }

    @JvmStatic fun isRecipeSupported(modId: String?, categoryId: ResourceLocation?) = isCategorySupported(categoryId)

    @JvmStatic fun classifyBOMPart(itemId: ResourceLocation?): CoreCatalogParts.Category {
        init()
        for (a in ADAPTERS) {
            if (a.isLoaded && a.hasExtension(PartsProvider::class.java)) {
                val cat = a.classifyBOMPart(itemId)
                if (cat != null && cat != CoreCatalogParts.Category.OTHER) return cat
            }
        }
        return CoreCatalogParts.Category.OTHER
    }

    @JvmStatic fun getAdapterForCategory(categoryId: ResourceLocation?): Adapter {
        init()
        if (categoryId == null) return fallbackAdapter
        for (a in ADAPTERS) { if (a.isLoaded && a.handlesCategory(categoryId)) return a }
        return fallbackAdapter
    }

    fun getRecipeCategoryIdForMachine(machineId: ResourceLocation?): ResourceLocation? {
        if (machineId == null) return null
        init()
        return ADAPTERS.firstNotNullOfOrNull { if (it.isLoaded) it.getRecipeCategoryIdForMachine(machineId) else null }
    }

    @JvmStatic fun getAdapterForNode(node: CoreModelNode?): Adapter {
        if (node == null) return fallbackAdapter
        node.cachedModAdapter?.let { return it }
        init()
        return (ADAPTERS.firstOrNull { it.isLoaded && it.handlesNode(node) } ?: fallbackAdapter).also { node.cachedModAdapter = it }
    }

    @JvmStatic fun <T : Extension> findExtension(node: CoreModelNode?, extensionClass: Class<T>): Optional<T> = getAdapterForNode(node).getExtension(extensionClass)

    @JvmStatic fun accumulateStructureSlots(itemId: ResourceLocation?, category: CoreCatalogParts.Category?, amount: Int, slots: CoreCatalogParts.Structures.StructureSlotCounts) {
        init()
        for (a in ADAPTERS) {
            if (a.isLoaded && a.hasExtension(PartsProvider::class.java)) { a.accumulateStructureSlots(itemId, category, amount, slots) }
        }
    }

    /** Takes every node no other adapter claims. */
    class DefaultFallbackAdapter : Adapter {
        override val modId get() = "calcboard_fallback"
        override val priority get() = -1000
        override val isGenericFallback get() = true
        override val isLoaded get() = true
        override fun handlesCategory(categoryId: ResourceLocation?) = false
        override fun handlesNode(node: CoreModelNode?) = true
    }

    /** What a mod adapter can do; each area is its own extension interface. */
    @JvmSuppressWildcards
    interface Adapter : HardwareAddons, PartsProvider, EnergySimulation, CompoundRecipes, Boosters, CapabilityMatrixProvider, PortProjection {
        val modId: String
        val priority: Int get() = 100
        val isGenericFallback: Boolean get() = false
        val isLoaded: Boolean
        fun handlesCategory(categoryId: ResourceLocation?): Boolean
        fun handlesNode(node: CoreModelNode?): Boolean
        fun initialize() {}
        fun invalidateTextCaches() {}

        fun calculateTierDelta(node: CoreModelNode?, targetTier: CoreModelTypes.Voltage?, recipeTier: CoreModelTypes.Voltage?): Int {
            if (targetTier == null || recipeTier == null) return 0
            return Math.max(0, targetTier.ordinal - recipeTier.ordinal)
        }

        fun isMultiblock(machineId: ResourceLocation?) = false
        fun isCoilMultiblock(machineId: ResourceLocation?) = false
        fun canUseCoils(node: CoreModelNode?) = true
        fun isCombustionEngine(machineId: ResourceLocation?) = false
        fun isTurbine(machineId: ResourceLocation?) = false
        fun isPlasmaTurbine(node: CoreModelNode?) = false
        fun isCombustionMachine(node: CoreModelNode?) = false
        fun isThermalMachine(node: CoreModelNode?) = false
        fun hasTurbineSignature(machineId: ResourceLocation?, alias: ResourceLocation?) = false
        fun isThreadingAvailable(node: CoreModelNode?) = false
        fun hasThreading(node: CoreModelNode?) = false
        fun setThreadingActive(node: CoreModelNode?, active: Toggle?) {}
        val supportedExtensions: Set<Class<out Extension>>? get() = setOf(HardwareAddons::class.java, PartsProvider::class.java, EnergySimulation::class.java, CompoundRecipes::class.java, Boosters::class.java, CapabilityMatrixProvider::class.java, PortProjection::class.java)

        @Suppress("UNCHECKED_CAST") fun <T : Any> getExtension(extensionClass: Class<T>?): Optional<T> {
            if (extensionClass == null || !extensionClass.isInstance(this)) return Optional.empty()
            val supported = supportedExtensions
            return if (supported != null && supported.any { it == extensionClass }) Optional.of(this as T) else Optional.empty()
        }

        fun <T : Any> hasExtension(extensionClass: Class<T>?) = getExtension(extensionClass).isPresent
        fun getWorkstationForTier(node: CoreModelNode?, tier: CoreModelTypes.Voltage?): ResourceLocation? = if (node == null || tier == null) null else node.getWorkstationForTierFromList(tier)
        fun getMinimumWorkstationTier(node: CoreModelNode?): CoreModelTypes.Voltage? = null
        fun getRecipeCategoryIdForMachine(machineId: ResourceLocation?): ResourceLocation? = null
        fun onAttach(node: CoreModelNode?) {}
        fun onDetach(node: CoreModelNode?) {}
        fun onMachineIconChanged(node: CoreModelNode?, oldIcon: ResourceLocation?, newIcon: ResourceLocation?) {}
        fun hasNativePerfectOverclock(machineId: ResourceLocation?) = false
        fun validateNode(node: CoreModelNode?, warnings: MutableList<Component>?): Boolean = true
        fun validateNode(node: CoreModelNode?, graph: CoreModelGraph?, warnings: MutableList<Component>?): Boolean = validateNode(node, warnings)
        fun collectNativeCatalogRecipes(collector: MutableList<CoreModelRecipe.Searchable>) {}
    }

    /** Booster, catalyst and oxidizer controls in the machine settings (Star Technology turbines use them). */
    @JvmSuppressWildcards
    interface Boosters : Extension {
        fun supportsBoosterControl(node: CoreModelNode?) = false
        fun getBoosterDisplayComponent(node: CoreModelNode?): Component? = null
        fun cycleBooster(node: CoreModelNode?, direction: Int) {}
        fun syncBoosterInputs(node: CoreModelNode?) {}
        fun buildBoosterTooltip(node: CoreModelNode?, tooltip: MutableList<Component>) {}
    }

    /** Adds to the category capability matrix and registers synthetic EMI recipes. */
    interface CapabilityMatrixProvider : Extension {
        fun enrichCapabilities(matrix: CoreCatalogCapabilities, emiRecipeManager: Any?) {}
    }

    /** Compound (multi-step) recipes and recipe detail fixes. */
    interface CompoundRecipes : Extension {
        fun adaptRecipeDetails(emiRecipe: Any?, backingRecipe: Any?, details: CoreModelRecipe.Details?) = false
        fun buildCompoundRecipe(recipeObj: Any?, backingRecipe: Any?, preferredWorkstation: ResourceLocation?, startX: Double, startY: Double): CoreModelRecipe.CompoundBuilder.CompoundCluster? = null
    }

    /** Energy forms (EU, FE, SU, steam), overclocking, parallels and machine power. */
    @JvmSuppressWildcards
    interface EnergySimulation : Extension {
        fun getEnergyType(node: CoreModelNode?) = CoreModelTypes.Energy.ELECTRIC_EU

        fun computeOverclock(node: CoreModelNode?, targetTier: CoreModelTypes.Voltage?, powerFlow: PowerFlow?): CoreModelTypes.Overclock.OverclockResult {
            if (node == null) return CoreModelTypes.Overclock.OverclockResult(0.0, 0.0, 1.0, 0)
            if (powerFlow == PowerFlow.GENERATOR) return CoreModelTypes.Overclock.OverclockResult(node.baseDurationTicks, node.baseEUt, 1.0, 0)
            return node.overclockMode.calculate(node.baseDurationTicks, node.baseEUt, node.tierDelta)
        }

        fun computeSingleMachinePower(node: CoreModelNode?): Double {
            if (node == null || !node.role.isOperational(null)) return 0.0
            if (node.isGenerator) { return computeOverclock(node, node.targetTier, PowerFlow.GENERATOR).eut * computeEffectiveParallel(node) }
            return computeOverclock(node, node.targetTier, PowerFlow.CONSUMER).eut * node.combinedEutMultiplier
        }

        fun computeEffectiveParallel(node: CoreModelNode?) = if (node == null) 1 else Math.max(1, node.parallel * node.combinedParallelMultiplier)
        fun getDefaultParallel(node: CoreModelNode?) = 1
        fun autoTuneParallel(node: CoreModelNode?) {}
        fun supportsSteamMode(node: CoreModelNode?) = false
        fun onSteamModeChanged(node: CoreModelNode?, oldMode: CoreModelTypes.SteamMode?, newMode: CoreModelTypes.SteamMode?) {}
        fun computeEffectiveIngredientRate(node: CoreModelNode?, stack: CoreModelRecipe.Stack?, side: Side?, defaultRate: Double) = defaultRate
        fun computeSingleMachineIngredientRate(node: CoreModelNode?, stack: CoreModelRecipe.Stack?, side: Side?, defaultRate: Double) = defaultRate
        fun getMaxParallelCapacity(node: CoreModelNode?) = 1
        fun computeEffectiveOutputChance(node: CoreModelNode?, outputIndex: Int, defaultChance: Double) = defaultChance
        fun computeEffectiveInputChance(node: CoreModelNode?, inputIndex: Int, defaultChance: Double) = defaultChance
        fun isBoilerRecipe(node: CoreModelNode?) = false
        fun isLiquidBoilerRecipe(node: CoreModelNode?) = false
        fun isTurbine(node: CoreModelNode?) = false
        fun isLargeTurbine(node: CoreModelNode?) = false
        fun isGenerator(node: CoreModelNode?) = false
        fun getGeneratorMaxPower(node: CoreModelNode?) = 0.0

        fun formatEnergyStats(node: CoreModelNode?, displayMode: CoreModelTypes.PowerDisplay?): String {
            if (node == null) return ""
            if (node.energyType == CoreModelTypes.Energy.NONE) return text("gui.gtcalcboard.energy_passive_stat")
            val reduced = node.efficiency < 0.999
            if (node.energyType == CoreModelTypes.Energy.HEAT_OR_SELF) { return if (reduced) fmt("§e♨%.0f%%", node.efficiency * 100.0) else "§6♨" }
            val eutStr = if (displayMode != null) displayMode.formatNodePower(node) else ""
            return if (reduced) fmt("§e⚡%.0f%% %s", node.efficiency * 100.0, eutStr) else eutStr
        }

        fun buildEnergyTooltip(node: CoreModelNode?): List<Component> = listOf()
        fun isFusion(node: CoreModelNode?) = false
        fun getFusionTier(node: CoreModelNode?) = 0
        fun getMinFusionVoltageTier(node: CoreModelNode?): CoreModelTypes.Voltage? = null
        fun sanitizeTargetTier(node: CoreModelNode?, requestedTier: CoreModelTypes.Voltage?) = requestedTier
    }

    /** Hardware addons: coils, rotors, reflectors, hatches, augments. */
    @JvmSuppressWildcards
    interface HardwareAddons : Extension {
        fun discoverAddons(collector: MutableList<CoreCatalogAddon>, recipeOutputStacks: List<ItemStack>) {}
        fun supportsAddons(node: CoreModelNode?) = !getApplicableAddonCategories(node).isEmpty()
        fun getApplicableAddonCategories(node: CoreModelNode?): List<CoreCatalogAddon.Category> = listOf()

        fun isAddonCompatible(node: CoreModelNode?, addon: CoreCatalogAddon?): Boolean {
            if (node == null || addon == null) return false
            return addon.category == CoreCatalogAddon.Category.CUSTOM || getApplicableAddonCategories(node).contains(addon.category)
        }

        fun canInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?) = isAddonCompatible(node, addon)

        /** One-per-machine kinds replace; hatches, augments and magnets stack; others replace the same item. */
        fun onAddonInstalled(node: CoreModelNode?, addon: CoreCatalogAddon?) {
            if (node == null || addon == null) return
            val cat = addon.category
            if (cat === CoreCatalogAddon.Category.COIL || cat === CoreCatalogAddon.Category.ROTOR || cat === CoreCatalogAddon.Category.REFLECTOR || cat === CoreCatalogAddon.Category.PARALLEL || cat === CoreCatalogAddon.Category.MAINTENANCE || cat === CoreCatalogAddon.Category.MULTIBLOCK_TRAIT || addon.isThermalUpgradeKit) { node.addons.removeIf { a -> a.category === cat || (addon.isThermalUpgradeKit && a.isThermalUpgradeKit) || a.id == addon.id } }
            else if (cat !== CoreCatalogAddon.Category.ENERGY_HATCH && cat !== CoreCatalogAddon.Category.THERMAL_AUGMENT && cat != CoreCatalogAddon.Category.MAGNET) { node.addons.removeIf { a -> a.id == addon.id } }
            node.addons.add(addon)
            node.markOverclockDirty()
        }

        fun onAddonRemoved(node: CoreModelNode?, addon: CoreCatalogAddon?) { if (node != null && addon != null) node.markOverclockDirty() }
        fun onAddonsUpdated(node: CoreModelNode?) {}
        fun getResetAddonCards(node: CoreModelNode?): List<CoreCatalogAddon> = listOf()

        fun handleInstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?, shiftClick: Toggle?) {
            if (node == null || addon == null) return
            if (!node.isMultiblock && node.hasMultiblockOption() && addon.category !== CoreCatalogAddon.Category.CUSTOM && addon.category !== CoreCatalogAddon.Category.THERMAL_AUGMENT) {
                node.setMultiblock(Build.MULTIBLOCK)
                val mbWs = node.multiblockWorkstation
                if (mbWs != null) node.machineIcon = mbWs
            }
            onAddonInstalled(node, addon.copy())
        }

        fun handleUninstallAddon(node: CoreModelNode?, addon: CoreCatalogAddon?) {
            if (node == null || addon == null) return
            node.removeOneAddon(addon.id)
            onAddonRemoved(node, addon)
        }

        fun isAddonInstalled(node: CoreModelNode?, addon: CoreCatalogAddon?) = getAddonInstalledCount(node, addon) > 0

        fun getAddonInstalledCount(node: CoreModelNode?, addon: CoreCatalogAddon?): Int {
            if (node == null || addon == null) return 0
            return node.addons.count { it.id == addon.id }
        }

        fun formatAddonSubtitle(node: CoreModelNode?, addon: CoreCatalogAddon?): String {
            if (addon == null) return ""
            if (addon.category == CoreCatalogAddon.Category.MAGNET) return String.format("Magnetic Force: %dx", addon.magneticForce)
            if (addon.category == CoreCatalogAddon.Category.PARALLEL) return String.format("Parallel: %dx", addon.parallelMultiplier)
            return ""
        }

        fun buildAddonTooltip(node: CoreModelNode?, addon: CoreCatalogAddon?, isActiveAddon: Toggle?, tooltip: MutableList<Component>) {}

        fun formatAddonBadge(node: CoreModelNode?, addon: CoreCatalogAddon?): String {
            if (addon == null) return ""
            val cat = addon.category
            if (cat === CoreCatalogAddon.Category.REFLECTOR) return String.format("§b⚡Tier %d", addon.reflectorTier)
            if (cat == CoreCatalogAddon.Category.THREADING) return "§a⚡Thread"
            if (cat == CoreCatalogAddon.Category.MAGNET) return String.format("§b⚡%dx", addon.magneticForce)
            if (cat == CoreCatalogAddon.Category.PARALLEL) return String.format("§a⚡%dx", addon.parallelMultiplier)
            return ""
        }

        fun tailorAddon(addon: CoreCatalogAddon, targetNode: CoreModelNode?) = addon
    }

    /** Marks the adapter extension interfaces. */
    interface Extension

    /** Multiblock structures and the parts list. */
    @JvmSuppressWildcards
    interface PartsProvider : Extension {
        fun scanMultiblocks(emiRecipeManager: Any?) {}
        fun scanMultiblockStructures() {}
        fun scanMultiblockStructure(machineId: ResourceLocation?): CoreCatalogParts.StructureDef? = null
        fun classifyBOMPart(itemId: ResourceLocation?): CoreCatalogParts.Category? = null
        fun accumulateStructureSlots(itemId: ResourceLocation?, category: CoreCatalogParts.Category?, amount: Int, slots: CoreCatalogParts.Structures.StructureSlotCounts) {}
        fun populateExtraBOMParts(node: CoreModelNode?, parts: MutableList<CoreCatalogParts.StructurePart>) {}
        fun resolveStructureParts(node: CoreModelNode?, dualLowerTierEnergyHatches: Toggle?): List<CoreCatalogParts.StructurePart> = resolveStructureParts(node, dualLowerTierEnergyHatches, CoreCatalogParts.HatchTierMode.MATCH_MACHINE)

        /** The controller (at the machine's tier) and one line per kind of installed addon. */
        fun resolveStructureParts(node: CoreModelNode?, dualLowerTierEnergyHatches: Toggle?, hatchTierMode: CoreCatalogParts.HatchTierMode?): List<CoreCatalogParts.StructurePart> {
            val list = ArrayList<CoreCatalogParts.StructurePart>()
            if (node == null) return list
            var machineId = node.machineIcon
            if (machineId == null && !node.availableWorkstations.isEmpty()) machineId = node.availableWorkstations[0]
            val targetTier = node.targetTier ?: node.recipeTier
            val tieredWs = if (targetTier != null) node.getWorkstationForTierFromList(targetTier) else null
            if (tieredWs != null) machineId = tieredWs
            if (machineId != null && isLikelyMachineOrStructure(node, machineId)) { list.add(CoreCatalogParts.StructurePart(machineId, CoreCatalogParts.Structures.formatMachineName(machineId.path), 1, CoreCatalogParts.Category.CONTROLLER)) }
            val addonCounts = LinkedHashMap<ResourceLocation, Int>()
            val addonNames = LinkedHashMap<ResourceLocation, String>()
            for (addon in node.addons) {
                if (addon == null || addon.itemIcon == null) continue
                addonCounts.merge(addon.itemIcon, 1) { a, b -> a + b }
                addonNames[addon.itemIcon] = addon.getName()
            }
            addonCounts.forEach { (icon, count) -> list.add(CoreCatalogParts.StructurePart(icon, addonNames.getOrDefault(icon, icon.path), count, CoreMods.classifyBOMPart(icon))) }
            populateExtraBOMParts(node, list)
            return list
        }

        fun isLikelyMachineOrStructure(node: CoreModelNode?, machineId: ResourceLocation?): Boolean {
            if (machineId == null) return false
            val path = machineId.path.lowercase()
            if (path == "air" || path == "barrier" || path == "structure_void") return false
            if (node != null && (node.isMultiblock || node.isGenerator || node.energyType != CoreModelTypes.Energy.NONE || !node.addons.isEmpty() || node.steamMode?.isSteam == true)) return true
            return CoreCatalogMultiblocks.isMultiblock(machineId) || CoreCatalogParts.Structures.getStructure(machineId) != null
        }

        fun getMultiblockWorkstations(node: CoreModelNode?): List<ResourceLocation> = listOf()
        fun getPreferredMultiblockWorkstation(node: CoreModelNode?, availableWorkstations: List<ResourceLocation>?): ResourceLocation? = if (blank(availableWorkstations)) null else availableWorkstations!![0]
        fun getMultiblockCount(node: CoreModelNode?, baseMachineCount: Int) = baseMachineCount
    }

    /** The ports a node shows, made from its base recipe and its hardware. By default the recipe's own ports. */
    @JvmSuppressWildcards
    interface PortProjection : Extension {
        fun projectInputPorts(node: CoreModelNode?, baseSpec: CoreModelRecipe.Spec?): List<CoreModelTypes.Ports.Projected> = if (baseSpec == null) emptyList() else asIs(baseSpec.baseInputs)
        fun projectOutputPorts(node: CoreModelNode?, baseSpec: CoreModelRecipe.Spec?): List<CoreModelTypes.Ports.Projected> = if (baseSpec == null) emptyList() else asIs(baseSpec.baseOutputs)

        fun sanitizeLegacyCoreInputs(node: CoreModelNode?, savedInputs: List<CoreModelRecipe.Stack>?): List<CoreModelRecipe.Stack> = savedInputs?.map { it.copy() } ?: emptyList()

        companion object {
            fun asIs(stacks: List<CoreModelRecipe.Stack>?): List<CoreModelTypes.Ports.Projected> = if (stacks == null) emptyList() else java.util.Collections.unmodifiableList(stacks.mapIndexed { i, s -> CoreModelTypes.Ports.Projected.ofCore(s, i) })
        }
    }

    /** A recipe viewer (EMI, JEI) as the catalogs and the parts list see it, without its API. */
    @JvmSuppressWildcards
    interface ViewerBridge {
        val viewerId: String
        val isAvailable: Boolean
        val isRecipeBakingComplete: Boolean
        fun discoverMultiblockStructures(consumer: Consumer<CoreCatalogParts.StructureDef>) {}
        fun discoverCategoryWorkstations(workstationConsumer: BiConsumer<ResourceLocation, ResourceLocation>) {}
        fun discoverRecipeOutputs(outputConsumer: Consumer<ItemStack>) {}
        fun extractRecipeOutputs(recipe: Any?, outputs: MutableList<ItemStack>) = false
        fun discoverMultiblockControllers(controllerConsumer: Consumer<ResourceLocation>) {}
        fun findMachineIcon(recipe: Any?): ResourceLocation? = null
        fun findAllWorkstations(recipe: Any?): List<ResourceLocation> = listOf()
        fun invalidateTextCaches() {}
    }

    /** The registered recipe viewer bridges. */
    object ViewerBridges {
        val BRIDGES: MutableList<ViewerBridge> = CopyOnWriteArrayList()
        val BRIDGE_MAP: MutableMap<String, ViewerBridge> = ConcurrentHashMap()
        var initialized = Toggle.OFF

        @JvmStatic @Synchronized fun init() {
            if (initialized == Toggle.ON) return
            initialized = Toggle.ON
            for (name in arrayOf("com.gtceu.calcboard.viewer.ViewerEmiBridge", "com.gtceu.calcboard.viewer.ViewerJeiBridge")) {
                try { (Class.forName(name).getMethod("getInstance").invoke(null) as? ViewerBridge)?.let { register(it) } } catch (ignored: Throwable) {} // that viewer is not installed
            }
        }

        @JvmStatic @Synchronized fun register(bridge: ViewerBridge?) {
            if (bridge == null) return
            BRIDGES.removeIf { it.viewerId == bridge.viewerId }
            BRIDGES.add(bridge)
            BRIDGE_MAP[bridge.viewerId] = bridge
        }

        fun getActiveBridges(): List<ViewerBridge> {
            init()
            return BRIDGES.filter { it.isAvailable }
        }

        @JvmStatic fun getActiveBridge(): ViewerBridge? = getActiveBridges().firstOrNull()
        @JvmStatic fun invalidateAllTextCaches() { getActiveBridges().forEach { it.invalidateTextCaches() } }
    }
}
