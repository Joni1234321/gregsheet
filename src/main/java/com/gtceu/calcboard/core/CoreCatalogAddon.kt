package com.gtceu.calcboard.core
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.block
import com.gtceu.calcboard.core.CoreUtil.fmt
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.text
import com.gtceu.calcboard.core.CoreUtil.toggle
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Objects
import java.util.concurrent.*
import net.minecraft.Util
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
import net.minecraft.world.level.block.Blocks
/** A machine addon: coil, hatch, rotor, augment, trait or custom multiplier. The compat files subclass it per mod. */
open class CoreCatalogAddon(@JvmField val id: String, @JvmField var name: String?, category: Category?, description: String?, @JvmField val itemIcon: ResourceLocation?) {
    @JvmField var modId = ""
    @JvmField val category: Category = category ?: Category.CUSTOM
    @JvmField var description: String = description ?: ""
    @JvmField var itemStackSample: ItemStack? = null
    @JvmField var durationMultiplier = 1.0
    @JvmField var eutMultiplier = 1.0
    @JvmField var parallelMultiplier = 1
    var powerConstant = Toggle.OFF
    var upgradeTierKit = Toggle.OFF
    var magneticForce = 0
    var discoverySource: String? = null
    @Transient var cachedResolvedName: String? = null
    @Transient var cachedResolvedDescription: String? = null
    // Coil bonuses for the machines that use them
    var coilTemperature = 1800
    var pyrolyseSpeedPercent = 100
    var crackingEnergyPercent = 100
    var chemicalSpeedPercent = 100
    var chemicalEnergyPercent = 100
    var smelterParallel = 16
    // Turbine rotor
    var rotorEfficiency = 100
    var rotorPower = 100
    var rotorMaxEUt = 1600.0
    var reflectorTier = 0

    /** The set mod id, else the namespace of the addon id. */
    fun getModId() = if (!modId.isEmpty()) modId else if (id.contains(":")) id.substring(0, id.indexOf(":")) else ""
    fun getName(): String = cachedResolvedName ?: resolveName().also { cachedResolvedName = it }

    /** Traits, custom addons and our own lang keys use their given name; others prefer the item's name. */
    fun resolveName(): String {
        val preferExplicit = category === Category.MULTIBLOCK_TRAIT || category === Category.CUSTOM || name?.let { it.startsWith("gui.gtcalcboard.") || it.startsWith("item.gtcalcboard.") || it.startsWith("block.gtcalcboard.") } == true || "gtceu:rotor_standard" == id || "gtceu:reflector_none" == id
        val explicit = name?.takeIf { !it.isEmpty() && !it.contains("%s") }?.let { n -> if (n.contains(".")) text(n).takeIf { !it.contains("%s") } ?: n else n }
        if (preferExplicit && explicit != null) return explicit
        // The sample stack's name, with "Nx " in front for stacks of more than one.
        itemStackSample?.takeIf { !it.isEmpty }?.let { s ->
            val n = s.hoverName.string
            if (!n.isEmpty() && !n.contains("%s")) return if (s.count > 1 && !n.startsWith("${s.count}x") && !n.startsWith("${s.count} ")) "${s.count}x $n" else n
        }
        if (explicit != null) return explicit
        iconItem()?.description?.string?.let { if (!it.contains("%s")) return it }
        return name ?: id
    }

    /** The icon's item, or null for none or air. */
    fun iconItem(): Item? = itemIcon?.let { item(it) }?.takeIf { it !== Items.AIR }

    fun getDescription(): String = cachedResolvedDescription ?: resolveDescription().also { cachedResolvedDescription = it }

    /** The given description (translated if it is a lang key), else the item tooltip. */
    fun resolveDescription(): String {
        if (!description.trim().isEmpty()) {
            if (description.startsWith("gui.gtcalcboard.") || description.startsWith("item.") || description.startsWith("block.")) { return text(description) }
            return description
        }
        tooltipDescription(itemStackSample)?.let { return it }
        if (category === Category.ROTOR) return ""
        return iconItem()?.let { tooltipDescription(ItemStack(it)) } ?: ""
    }

    open fun getItemStackSample() = itemStackSample
    val renderItemStack: ItemStack get() = itemStackSample?.takeIf { !it.isEmpty } ?: iconItem()?.let { ItemStack(it).also { s -> itemStackSample = s } } ?: ItemStack.EMPTY

    fun setItemStackSample(itemStackSample: ItemStack?) {
        this.itemStackSample = itemStackSample
        cachedResolvedName = null
        cachedResolvedDescription = null
    }

    fun setDurationMultiplier(durationMultiplier: Double) { this.durationMultiplier = Math.max(0.01, durationMultiplier) }
    fun setEutMultiplier(eutMultiplier: Double) { this.eutMultiplier = Math.max(0.0, eutMultiplier) }
    fun setParallelMultiplier(parallelMultiplier: Int) { this.parallelMultiplier = Math.max(1, parallelMultiplier) }
    val isThermalUpgradeKit get() = upgradeTierKit == Toggle.ON || (category === Category.THERMAL_AUGMENT && parallelMultiplier > 1)
    /** The addon as it behaves on this machine (its mod adapter may adjust the numbers). */
    open fun forMachine(node: CoreModelNode): CoreCatalogAddon = CoreMods.getAdapterForNode(node).tailorAddon(this, node)
    fun isCompatibleWith(node: CoreModelNode) = category == Category.CUSTOM || CoreMods.getAdapterForNode(node).isAddonCompatible(node, this)

    /** A plain copy (not of the subclass) with all numbers. */
    open fun copy(): CoreCatalogAddon {
        val cp = CoreCatalogAddon(id, name, category, description, itemIcon)
        cp.modId = modId
        cp.itemStackSample = itemStackSample?.copy()
        cp.durationMultiplier = durationMultiplier
        cp.eutMultiplier = eutMultiplier
        cp.parallelMultiplier = parallelMultiplier
        cp.powerConstant = powerConstant
        cp.upgradeTierKit = upgradeTierKit
        for (p in INT_FIELDS) p.set(cp, p.get(this))
        cp.rotorMaxEUt = rotorMaxEUt
        cp.discoverySource = discoverySource
        return cp
    }

    open fun serializeNBT(): CompoundTag {
        val tag = CompoundTag()
        tag.putString("id", id)
        if (!blank(name)) tag.putString("name", name)
        if (!getModId().isEmpty()) tag.putString("modId", getModId())
        if (category !== Category.CUSTOM) tag.putString("category", category.id)
        if (!description.isEmpty()) tag.putString("description", description)
        if (itemIcon != null) tag.putString("icon", itemIcon.toString())
        if (Math.abs(durationMultiplier - 1.0) > EPS) tag.putDouble("durationMultiplier", durationMultiplier)
        if (Math.abs(eutMultiplier - 1.0) > EPS) tag.putDouble("eutMultiplier", eutMultiplier)
        if (parallelMultiplier != 0) tag.putInt("parallelMultiplier", parallelMultiplier)
        if (powerConstant == Toggle.ON) tag.putBoolean("powerConstant", true)
        if (upgradeTierKit == Toggle.ON) tag.putBoolean("upgradeTierKit", true)
        if (rotorMaxEUt != 0.0) tag.putDouble("rotorMaxEUt", rotorMaxEUt)
        for (p in INT_FIELDS) { if (p.get(this) != 0) tag.putInt(p.name, p.get(this)) }
        if (!blank(discoverySource)) tag.putString("discoverySource", discoverySource)
        itemStackSample?.let { if (!it.isEmpty) tag.put("itemStackSample", it.serializeNBT()) }
        return tag
    }

    open fun deserializeAdditionalNBT(tag: CompoundTag) {
        if (tag.contains("modId")) modId = tag.getString("modId")
        if (tag.contains("itemStackSample")) {
            try { setItemStackSample(ItemStack.of(tag.getCompound("itemStackSample"))) } catch (ignored: Throwable) {}
        }
        if (tag.contains("durationMultiplier")) setDurationMultiplier(tag.getDouble("durationMultiplier"))
        if (tag.contains("eutMultiplier")) setEutMultiplier(tag.getDouble("eutMultiplier"))
        if (tag.contains("parallelMultiplier")) setParallelMultiplier(tag.getInt("parallelMultiplier"))
        if (tag.contains("powerConstant")) powerConstant = toggle(tag.getBoolean("powerConstant"))
        if (tag.contains("upgradeTierKit")) { upgradeTierKit = toggle(tag.getBoolean("upgradeTierKit")) }
        else if (tag.contains("isUpgradeKit")) { upgradeTierKit = toggle(tag.getBoolean("isUpgradeKit")) }
        for (p in INT_FIELDS) { if (tag.contains(p.name)) p.set(this, tag.getInt(p.name)) }
        if (tag.contains("rotorMaxEUt")) rotorMaxEUt = tag.getDouble("rotorMaxEUt")
        if (tag.contains("discoverySource")) discoverySource = tag.getString("discoverySource")
    }

    override fun equals(other: Any?) = this === other || (other is CoreCatalogAddon && id == other.id)
    override fun hashCode() = Objects.hash(id)

    /** Addon categories. Mod adapters can register their own; values() lists them by priority, highest first. */
    class Category(val id: String, val englishName: String, val translatableKey: String, val priority: Int) {
        fun name() = id.uppercase()
        override fun equals(other: Any?) = this === other || (other is Category && id == other.id)
        override fun hashCode() = Objects.hash(id)
        override fun toString() = id

        companion object {
            val REGISTRY: MutableMap<String, Category> = ConcurrentHashMap()
            val PARALLEL = register("parallel", "Parallel Hatches", "gui.gtcalcboard.addon_cat.parallel", 100)
            val ENERGY_HATCH = register("energy_hatch", "Energy Hatches", "gui.gtcalcboard.addon_cat.energy_hatch", 98)
            val HATCH_BUS = register("hatch_bus", "Hatches & Buses", "gui.gtcalcboard.addon_cat.hatch_bus", 96)
            val MAINTENANCE = register("maintenance", "Maintenance & Hatches", "gui.gtcalcboard.addon_cat.maintenance", 95)
            val COIL = register("coil", "Heating Coils", "gui.gtcalcboard.addon_cat.coil", 90)
            val HEATER = register("heater", "Heaters & Burners", "gui.gtcalcboard.addon_cat.heater", 85)
            val ROTOR = register("rotor", "Turbine Rotors", "gui.gtcalcboard.addon_cat.rotor", 80)
            val MCF_MODULE = register("mcf_module", "MCF Modules", "gui.gtcalcboard.addon_cat.mcf_module", 75)
            val BACTERIA_STATS = register("bacteria_stats", "Bacteria Stats", "gui.gtcalcboard.addon_cat.bacteria_stats", 72)
            val REFLECTOR = register("reflector", "Fusion Reflectors", "gui.gtcalcboard.addon_cat.reflector", 70)
            val THREADING = register("threading", "Threading Helixes", "gui.gtcalcboard.addon_cat.threading", 68)
            val MULTIBLOCK_TRAIT = register("multiblock_trait", "Multiblock Traits", "gui.gtcalcboard.addon_cat.trait", 65)
            val THERMAL_AUGMENT = register("thermal_augment", "Thermal Augments & Kits", "gui.gtcalcboard.addon_cat.thermal", 60)
            val MAGNET = register("magnet", "Magnets & Magnetic Cores", "gui.gtcalcboard.addon_cat.magnet", 50)
            /** Not an add-on: the tab that lists the machines for the recipe. Made on first use, because a live push leaves a new static field null. */
            val MACHINE get() = REGISTRY.computeIfAbsent("machine") { Category(it, "Machine", "gui.gtcalcboard.addon_cat.machine", 7) }
            /** Not an add-on: the tab that shows the multiblock's pattern. */
            val STRUCTURE = register("structure", "Structure", "gui.gtcalcboard.addon_cat.structure", 6)
            val MANUAL_OVERRIDE = register("manual_override", "Recipe Override", "gui.gtcalcboard.addon_cat.manual_override", 5)
            val CUSTOM = register("custom", "Custom Modifiers", "gui.gtcalcboard.addon_cat.custom", 0)

            @Synchronized fun register(id: String, englishName: String, translatableKey: String, priority: Int): Category {
                val cat = Category(id.lowercase(), englishName, translatableKey, priority)
                REGISTRY[cat.id] = cat
                return cat
            }

            fun get(id: String): Category = REGISTRY.getOrDefault(id.lowercase(), CUSTOM)
            fun values(): Collection<Category> = Collections.unmodifiableList(ArrayList(REGISTRY.values).apply { sortWith { a, b -> Integer.compare(b.priority, a.priority) } })
        }
    }

    /** Per-category factories, so saved addons load back as the mod's own subclass. */
    object Factories {
        fun interface AddonFactory { fun create(id: String, name: String, description: String, icon: ResourceLocation?, tag: CompoundTag): CoreCatalogAddon? }
        val FACTORIES: MutableMap<Category, AddonFactory> = ConcurrentHashMap()
        fun register(category: Category, factory: AddonFactory) { FACTORIES[category] = factory }

        /** @return null when there is no factory or it fails */
        fun create(category: Category, id: String, name: String, description: String, icon: ResourceLocation?, tag: CompoundTag): CoreCatalogAddon? {
            val factory = FACTORIES[category] ?: return null
            return try { factory.create(id, name, description, icon, tag) } catch (ignored: Throwable) { null }
        }
    }

    /** All known addons. A fast pass reads the registries; a slower background pass then scans every recipe output. */
    object Catalog {
        /** The slow background scan: not run, running, or done. */
        enum class Scan { NONE, RUNNING, DONE }
        @JvmField val allAddons: MutableList<CoreCatalogAddon> = Collections.synchronizedList(ArrayList())
        val customAddons: MutableList<CoreCatalogAddon> = Collections.synchronizedList(ArrayList())
        @Volatile var isDirty = Toggle.ON
        @Volatile var isFastLoaded = Toggle.OFF
        @Volatile var scan = Scan.NONE
        @Volatile var exhaustiveProgress = 0.0
        @Volatile var exhaustiveFuture: CompletableFuture<Void>? = null
        @Volatile var catalogVersion = 0L
        var lastLanguageCode = ""
        var wasRecipeReady = Toggle.OFF
        val isLoading get() = isFastLoaded == Toggle.OFF || scan == Scan.RUNNING
        fun markDirty() { isDirty = Toggle.ON }

        @Synchronized fun reset() {
            synchronized(allAddons) {
                allAddons.clear()
                customAddons.clear()
                isFastLoaded = Toggle.OFF
                scan = Scan.NONE
                exhaustiveProgress = 0.0
                isDirty = Toggle.ON
            }
        }

        fun replaceAll(found: List<CoreCatalogAddon>) {
            allAddons.clear()
            allAddons.addAll(found)
            allAddons.addAll(customAddons)
            catalogVersion++
        }

        /** Fast pass: the addons the registries know about. */
        @Synchronized fun ensureFastLoaded() {
            if (isFastLoaded == Toggle.ON && isDirty == Toggle.OFF) return
            val currentLang = currentLanguage()
            if (!blank(currentLang)) lastLanguageCode = currentLang
            val fastList = CoreCatalog.Crawler.crawlFastRegistries()
            synchronized(allAddons) {
                replaceAll(fastList)
                isFastLoaded = Toggle.ON
                isDirty = Toggle.OFF
            }
        }

        fun ensureFastLoadedAsync(): CompletableFuture<Void> {
            if (isFastLoaded == Toggle.ON && isDirty == Toggle.OFF) return CompletableFuture.completedFuture(null)
            return CompletableFuture.runAsync({ ensureFastLoaded() }, Util.backgroundExecutor())
        }

        /** Slow pass in the background: every recipe output that could be an addon. */
        @Synchronized fun startExhaustiveScanAsync(): CompletableFuture<Void> {
            exhaustiveFuture?.let { if (scan == Scan.RUNNING && !it.isDone) return it }
            if (scan == Scan.DONE && isDirty == Toggle.OFF) return CompletableFuture.completedFuture(null)
            scan = Scan.RUNNING
            exhaustiveProgress = 0.0
            return CompletableFuture.supplyAsync({ CoreCatalog.Crawler.crawlExhaustiveRecipesParallel { p -> exhaustiveProgress = p } }, Util.backgroundExecutor()).thenAccept { extraList ->
                if (!extraList.isEmpty()) {
                    synchronized(allAddons) { replaceAll(extraList) }
                }
                scan = Scan.DONE
                exhaustiveProgress = 1.0
                catalogVersion++
                CalcBoardMod.LOGGER.info("[GTCalcBoard] [Catalog] 2-Track indexing complete. Total Addons: {}", allAddons.size)
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(CoreModelTypes.Events.CatalogLifecycle.AddonsReady(allAddons.size))
            }.exceptionally {
                scan = Scan.NONE
                null
            }.also { exhaustiveFuture = it }
        }

        /** Runs the fast pass now and starts the slow one. Once recipes are loaded, both run again. */
        @Synchronized fun preloadAsync(): CompletableFuture<Void> {
            try {
                if (CoreCatalog.Crawler.isRecipeBakingComplete() && wasRecipeReady == Toggle.OFF) {
                    wasRecipeReady = Toggle.ON
                    isDirty = Toggle.ON
                    if (scan == Scan.DONE) scan = Scan.NONE
                }
            } catch (ignored: Throwable) {}
            ensureFastLoaded()
            if (scan == Scan.NONE) startExhaustiveScanAsync()
            return exhaustiveFuture ?: CompletableFuture.completedFuture(null)
        }

        @Synchronized fun refresh() {
            isDirty = Toggle.ON
            ensureFastLoaded()
        }

        fun getAllAddons(): MutableList<CoreCatalogAddon> {
            val currentLang = currentLanguage()
            if (!blank(currentLang) && currentLang != lastLanguageCode) {
                if (!lastLanguageCode.isEmpty()) isDirty = Toggle.ON
                lastLanguageCode = currentLang
            }
            if (isDirty == Toggle.ON || isFastLoaded == Toggle.OFF) ensureFastLoaded()
            synchronized(allAddons) {
                if (allAddons.isEmpty()) {
                    allAddons.addAll(CoreCatalog.Crawler.getBuiltinTraits())
                    allAddons.addAll(customAddons)
                }
                return ArrayList(allAddons)
            }
        }

        fun getAddonsByCategory(category: Category) = getAllAddons().filter { it.category == category }
        fun getAddon(id: String) = getAllAddons().firstOrNull { id == it.id }

        fun registerCustomAddon(customAddon: CoreCatalogAddon) {
            if (!customAddons.contains(customAddon)) {
                customAddons.add(customAddon)
                allAddons.add(customAddon)
            }
        }

        /** The language the names were read in, so a language change reloads them. */
        fun currentLanguage(): String = CoreCatalog.Crawler.levelRecipeProvider.selectedLanguage
    }

    companion object {
        fun custom(name: String, durationMult: Double, eutMult: Double, parallelMult: Int): CoreCatalogAddon {
            val addon = CoreCatalogAddon("custom:" + System.currentTimeMillis(), name, Category.CUSTOM, "gui.gtcalcboard.addon.custom_modifier_desc", null)
            addon.setDurationMultiplier(durationMult)
            addon.setEutMultiplier(eutMult)
            addon.setParallelMultiplier(parallelMult)
            return addon
        }

        /** The tooltip lines under the name, joined with " | ". */
        fun tooltipDescription(stack: ItemStack?): String? {
            if (stack == null || stack.isEmpty) return null
            try {
                val lines = stack.getTooltipLines(null, TooltipFlag.NORMAL)
                if (lines == null || lines.size <= 1) return null
                val joined = lines.subList(1, lines.size).map { it.string.trim() }.filter { !it.isEmpty() }.joinToString(" | ")
                return if (joined.isEmpty()) null else joined
            } catch (ignored: Throwable) { return null }
        }

        fun isTurbineMachine(node: CoreModelNode) = node.isTurbine
        fun isCombustionMachine(node: CoreModelNode) = CoreMods.getAdapterForNode(node).isCombustionMachine(node)
        fun getRelevantCategories(node: CoreModelNode) = CoreMods.getAdapterForNode(node).getApplicableAddonCategories(node)
        /** The whole-number fields, saved under their own names. */
        val INT_FIELDS = listOf(CoreCatalogAddon::magneticForce, CoreCatalogAddon::coilTemperature, CoreCatalogAddon::pyrolyseSpeedPercent, CoreCatalogAddon::crackingEnergyPercent, CoreCatalogAddon::chemicalSpeedPercent, CoreCatalogAddon::chemicalEnergyPercent, CoreCatalogAddon::smelterParallel, CoreCatalogAddon::rotorEfficiency, CoreCatalogAddon::rotorPower, CoreCatalogAddon::reflectorTier)

        /** Builds the mod's subclass when a factory is registered for the category. */
        fun deserializeNBT(tag: CompoundTag): CoreCatalogAddon? {
            if (!tag.contains("id")) return null
            val addonId = tag.getString("id")
            val name = tag.getString("name")
            val cat = Category.get(tag.getString("category"))
            val desc = tag.getString("description")
            val icon = if (tag.contains("icon")) id(tag.getString("icon")) else null
            val addon = Factories.create(cat, addonId, name, desc, icon, tag) ?: CoreCatalogAddon(addonId, name, cat, desc, icon)
            addon.deserializeAdditionalNBT(tag)
            return addon
        }
    }
}

/** Parts list (bill of materials) for the multiblocks on a board. Each mod adapter says which parts its machines need. */
object CoreCatalogParts {
    val EMPTY = Summary(listOf(), listOf(), 0, 0)
    const val MAX_MODULE_DEPTH = 16

    fun calculateBOM(graph: CoreModelGraph, dualLowerTierEnergyHatches: Toggle, hatchTierMode: HatchTierMode): Summary {
        val nodes = ArrayList<CoreModelNode>()
        flatten(graph.nodes, 1.0, "", nodes, 0, Collections.newSetFromMap(IdentityHashMap<CoreModelGraph, Boolean>()))
        if (nodes.isEmpty()) return EMPTY
        // Recipes sharing a machine count it once: the first carries the total, the rest are skipped.
        val sharedMasterCounts = HashMap<String, Int>()
        val sharedSkipped = HashSet<String>()
        for (group in CoreModelGraph.sharedGroups(nodes).values) {
            var totalDuty = 0.0
            for (n in group) { if (n.role.isOperational(null)) totalDuty += n.machineCount }
            sharedMasterCounts[group[0].id] = CoreModelGraph.machinesToBuild(totalDuty)
            for (i in 1 until group.size) sharedSkipped.add(group[i].id)
        }
        val itemMap = LinkedHashMap<ResourceLocation, ItemTotal>()
        val machineContributions = ArrayList<Summary.MachineBOMContribution>()
        var totalMultiblocks = 0
        for (node in nodes) {
            if (sharedSkipped.contains(node.id) || isCoveredByCompoundMaster(node, nodes)) continue
            val adapter = CoreMods.getAdapterForNode(node)
            val resolvedParts = adapter.resolveStructureParts(node, dualLowerTierEnergyHatches, hatchTierMode)
            if (resolvedParts.isEmpty()) continue
            val machineCount = sharedMasterCounts[node.id] ?: Math.max(1, Math.ceil(node.machineCount).toInt())
            totalMultiblocks += adapter.getMultiblockCount(node, machineCount)
            val machineId = firstMachineId(node)
            val machineName = node.name?.takeIf { !it.isBlank() } ?: if (machineId != null) Names.resolve(machineId, "") else "Machine"
            machineContributions.add(Summary.MachineBOMContribution(node, machineName, machineCount, resolvedParts))
            val machineUsage = fmt("%s (x%d)", machineName, machineCount)
            for (part in resolvedParts) {
                if (part.itemId == null || part.itemId.path == "air") continue
                itemMap.computeIfAbsent(part.itemId) { ItemTotal(part.itemId, part.displayName, part.category) }.add(part.amount * machineCount, listOf(machineUsage))
            }
        }
        // Controllers, casings, coils, hatches, other; then most needed first.
        val aggregatedItems = itemMap.values.map { it.toEntry() }.sortedWith(compareBy<Summary.BOMItemEntry> { it.category.ordinal }.thenByDescending { it.totalAmount })
        return Summary(aggregatedItems, machineContributions, totalMultiblocks, aggregatedItems.size)
    }

    fun firstMachineId(node: CoreModelNode) = node.machineIcon ?: node.availableWorkstations.firstOrNull()

    /** Machines inside modules count times the module's machine count; each module keeps its shared machines to itself. */
    fun flatten(sourceNodes: List<CoreModelNode>, multiplier: Double, scope: String, flatNodes: MutableList<CoreModelNode>, depth: Int, visitedGraphs: MutableSet<CoreModelGraph>) {
        if (depth > MAX_MODULE_DEPTH) return
        for (node in sourceNodes) {
            if (node.isJunction) continue
            if (node.isModule) {
                val subGraph = node.subGraph
                if (subGraph != null && visitedGraphs.add(subGraph)) { flatten(subGraph.nodes, multiplier * Math.max(1.0, node.machineCount), scope + node.id + "/", flatNodes, depth + 1, visitedGraphs) }
                continue
            }
            val shared = node.properties.get(CoreModelProps.SHARED_GROUP)
            val renameShared = !scope.isEmpty() && !shared.isEmpty()
            if (Math.abs(multiplier - 1.0) > EPS || renameShared) {
                val scaled = node.copy()
                scaled.machineCount = node.machineCount * multiplier
                if (renameShared) scaled.properties.set(CoreModelProps.SHARED_GROUP, scope + shared)
                flatNodes.add(scaled)
            }
            else { flatNodes.add(node) }
        }
    }

    /** A compound layer that is not the master is built by the master when it is a multiblock or the same machine. */
    fun isCoveredByCompoundMaster(node: CoreModelNode, nodes: Collection<CoreModelNode>): Boolean {
        if (!node.isCompoundNode || node.isCompoundMaster) return false
        if (node.isMultiblock || CoreCatalogMultiblocks.isMultiblock(node.machineIcon) || CoreCatalogMultiblocks.isMultiblock(node.multiblockWorkstation)) { return true }
        val groupId = node.compoundGroupId
        for (other in nodes) {
            if (groupId == other.compoundGroupId && other.isCompoundMaster) { return node.machineIcon == other.machineIcon }
        }
        return false
    }

    /** Running total for one item across machines or pages. */
    class ItemTotal(val itemId: ResourceLocation, val displayName: String?, val category: Category) {
        var totalAmount = 0
        val usedByMachines = ArrayList<String>()

        fun add(amount: Int, machines: List<String>): ItemTotal {
            totalAmount += amount
            for (m in machines) { if (!usedByMachines.contains(m)) usedByMachines.add(m) }
            return this
        }

        fun toEntry() = Summary.BOMItemEntry(itemId, displayName, totalAmount, totalAmount / 64, totalAmount % 64, category, Collections.unmodifiableList(usedByMachines))
    }

    /** Display names and item stacks for parts. */
    object Names {
        fun resolveItemStack(itemId: ResourceLocation?): ItemStack {
            if (itemId == null) return ItemStack.EMPTY
            val item = item(itemId)
            return if (item != null) ItemStack(item) else ItemStack.EMPTY
        }

        /** Item name, block name, block or item lang key, the fallback, then the id path in title case. */
        fun resolve(itemId: ResourceLocation?, fallbackName: String?): String {
            val stack = resolveItemStack(itemId)
            if (!stack.isEmpty) {
                val hoverName = stack.hoverName.string
                if (isValidDisplayName(hoverName)) return hoverName
            }
            if (itemId != null) {
                val blk = block(itemId)
                if (blk != null && blk !== Blocks.AIR) {
                    val bName = blk.name.string
                    if (isValidDisplayName(bName)) return bName
                }
                val blockTrans = Component.translatable(itemId.toLanguageKey("block")).string
                if (isValidDisplayName(blockTrans)) return blockTrans
                val itemTrans = Component.translatable(itemId.toLanguageKey("item")).string
                if (isValidDisplayName(itemTrans)) return itemTrans
            }
            fallbackName?.let { if (isValidDisplayName(it)) return it }
            return if (itemId != null) Structures.formatMachineName(itemId.path) else "Unknown"
        }

        /** False for blank names and untranslated lang keys. */
        fun isValidDisplayName(name: String?): Boolean {
            if (name == null || name.isBlank()) return false
            return !name.startsWith("block.") && !name.startsWith("item.") && !name.startsWith("tagprefix.") && !name.startsWith("gtceu.") && !name.contains(".gtceu.")
        }
    }

    /** Which tier of input/output buses and hatches the parts list uses. */
    enum class HatchTierMode {
        /** The machine's own tier (default). */
        MATCH_MACHINE,
        /** The lowest tier that has enough slots for the recipe. */
        AUTO_MINIMUM, FORCE_LV, FORCE_MV, FORCE_HV;

        fun next() = entries[(ordinal + 1) % entries.size]
        fun previous() = entries[(ordinal - 1 + entries.size) % entries.size]
    }

    data class Summary(val aggregatedItems: List<BOMItemEntry>, val machineContributions: List<MachineBOMContribution>, val totalMultiblockCount: Int, val totalUniqueItemTypes: Int) {
        /** The same list without the items marked as prepared. */
        fun filterPrepared(preparedIds: Set<ResourceLocation>): Summary {
            if (preparedIds.isEmpty()) return this
            val remaining = aggregatedItems.filter { !preparedIds.contains(it.itemId) }
            return Summary(remaining, machineContributions, totalMultiblockCount, remaining.size)
        }

        fun getPreparedItems(preparedIds: Set<ResourceLocation>) = aggregatedItems.filter { preparedIds.contains(it.itemId) }

        /** displayName() gives the resolved name; rawDisplayName is the one it was made with. */
        data class BOMItemEntry(val itemId: ResourceLocation, val rawDisplayName: String?, val totalAmount: Int, val stackCount: Int, val remainder: Int, val category: Category, val usedByMachines: List<String>) {
            @get:JvmName("displayName") val displayName: String get() = Names.resolve(itemId, rawDisplayName)

            fun formatStackCount(): String {
                if (totalAmount <= 0) return "0"
                if (stackCount > 0 && remainder > 0) return fmt("%d stacks + %d (%d)", stackCount, remainder, totalAmount)
                if (stackCount > 0) return fmt("%d stacks (%d)", stackCount, totalAmount)
                return fmt("%d items", totalAmount)
            }

            fun resolveItemStack() = Names.resolveItemStack(itemId)
        }

        data class MachineBOMContribution(val node: CoreModelNode, val machineName: String, val physicalMachineCount: Int, val requiredParts: List<StructurePart>)

        companion object {
            /** Adds up several pages' lists. */
            fun merge(summaries: Collection<Summary>): Summary {
                if (summaries.isEmpty()) return EMPTY
                if (summaries.size == 1) return summaries.iterator().next()
                val itemMap = LinkedHashMap<ResourceLocation, ItemTotal>()
                val contributions = ArrayList<MachineBOMContribution>()
                var totalMultiblocks = 0
                for (s in summaries) {
                    totalMultiblocks += s.totalMultiblockCount
                    contributions.addAll(s.machineContributions)
                    for (item in s.aggregatedItems) { itemMap.computeIfAbsent(item.itemId) { ItemTotal(item.itemId, item.displayName, item.category) }.add(item.totalAmount, item.usedByMachines) }
                }
                val aggregated = itemMap.values.map { it.toEntry() }
                return Summary(aggregated, Collections.unmodifiableList(contributions), totalMultiblocks, aggregated.size)
            }
        }
    }

    /** Multiblock shapes by controller id, from the mod adapters and recipe viewers. */
    object Structures {
        val STRUCTURES: MutableMap<ResourceLocation, StructureDef> = ConcurrentHashMap()
        val STRUCTURE_VARIANTS: MutableMap<ResourceLocation, List<StructureDef>> = ConcurrentHashMap()
        val NEGATIVE_CACHE: MutableSet<ResourceLocation> = ConcurrentHashMap.newKeySet()
        /** Made on first use: a live push leaves a new static field null. */
        var loadOrNull: CoreUtil.Once? = null
        val load get() = loadOrNull ?: CoreUtil.Once().also { loadOrNull = it }

        fun clear() {
            STRUCTURES.clear()
            STRUCTURE_VARIANTS.clear()
            NEGATIVE_CACHE.clear()
            load.state = CoreUtil.Load.NOT_STARTED
        }

        fun invalidateTextCaches() {
            clear()
            for (adapter in CoreMods.getAllLoadedAdapters()) adapter.invalidateTextCaches()
        }

        /** Scans once, unless that is running or done. */
        fun initialize() = load.run(::scan)
        fun initializeAsync(): CompletableFuture<Void> = load.runAsync(::scan)

        fun scan() {
            try {
                for (adapter in CoreMods.getAllLoadedAdapters()) {
                    try { adapter.scanMultiblockStructures() } catch (t: Throwable) {
                        CalcBoardMod.LOGGER.warn("[GTCalcBoard] [Structures] Adapter '{}' scanMultiblockStructures failed: {}", adapter.modId, t.message)
                    }
                }
                CoreMods.ViewerBridges.getActiveBridges().forEach { b -> b.discoverMultiblockStructures { def -> STRUCTURES[def.controllerId] = mergeStructureDefs(STRUCTURES[def.controllerId], def) } }
            } catch (ignored: Throwable) {}
            try { net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(CoreModelTypes.Events.CatalogLifecycle.MultiblocksReady(STRUCTURES.size)) } catch (ignored: Throwable) {}
        }

        /** Registers under the controller id and under its "multiblock_info/" alias. */
        fun registerStructure(canonicalDef: StructureDef, variants: List<StructureDef>) {
            val controllerId = canonicalDef.controllerId
            for (rl in arrayOf(controllerId, id(controllerId.namespace + ":multiblock_info/" + controllerId.path)!!)) {
                NEGATIVE_CACHE.remove(rl)
                STRUCTURES[rl] = canonicalDef
                STRUCTURE_VARIANTS[rl] = variants
            }
        }

        /** "ns:a/b/name" becomes "ns:name"; null if there is no slash. */
        fun withoutFolder(rl: ResourceLocation): ResourceLocation? {
            val path = rl.path
            return if (path.contains("/")) id(rl.namespace + ":" + path.substring(path.lastIndexOf('/') + 1)) else null
        }

        fun getStructureCached(machineId: ResourceLocation): StructureDef? = STRUCTURES[machineId] ?: withoutFolder(machineId)?.let { STRUCTURES[it] }

        /** Asks the adapters for shapes not seen yet, and remembers misses. */
        fun getStructure(machineId: ResourceLocation?): StructureDef? {
            initializeAsync()
            if (machineId == null) return null
            getStructureCached(machineId)?.let { return it }
            if (NEGATIVE_CACHE.contains(machineId)) return null
            for (adapter in CoreMods.getAllLoadedAdapters()) {
                try {
                    val scanned = adapter.scanMultiblockStructure(machineId)
                    if (scanned != null) {
                        STRUCTURES[machineId] = scanned
                        return scanned
                    }
                } catch (ignored: Throwable) {}
            }
            NEGATIVE_CACHE.add(machineId)
            return null
        }

        /** The first shape variant with enough hatch and bus slots, else the last (largest) one. */
        fun getMatchingStructure(machineId: ResourceLocation, requiredFluidOut: Int, requiredItemOut: Int, requiredFluidIn: Int, requiredItemIn: Int): StructureDef? {
            initializeAsync()
            val variants = STRUCTURE_VARIANTS[machineId] ?: withoutFolder(machineId)?.let { STRUCTURE_VARIANTS[it] } ?: return getStructure(machineId)
            for (def in variants) {
                if (def.outputHatchSlotCount >= requiredFluidOut && def.outputBusSlotCount >= requiredItemOut && def.inputHatchSlotCount >= requiredFluidIn && def.inputBusSlotCount >= requiredItemIn) { return def }
            }
            return variants[variants.size - 1]
        }

        fun mergeStructureDefs(existing: StructureDef?, emiDef: StructureDef): StructureDef {
            if (existing == null) return emiDef
            val mergedAbilities = HashSet(existing.allowedAbilities)
            mergedAbilities.addAll(emiDef.allowedAbilities)
            val mergedCandidates = HashSet(existing.candidateBlocks)
            mergedCandidates.addAll(emiDef.candidateBlocks)
            return StructureDef(existing.controllerId, existing.controllerName, if (existing.parts.size >= emiDef.parts.size) existing.parts else emiDef.parts, Math.max(existing.coilSlotCount, emiDef.coilSlotCount), Math.max(existing.energyHatchSlotCount, emiDef.energyHatchSlotCount), Math.max(existing.inputBusSlotCount, emiDef.inputBusSlotCount), Math.max(existing.outputBusSlotCount, emiDef.outputBusSlotCount), Math.max(existing.inputHatchSlotCount, emiDef.inputHatchSlotCount), Math.max(existing.outputHatchSlotCount, emiDef.outputHatchSlotCount), Math.max(existing.maintenanceSlotCount, emiDef.maintenanceSlotCount), Collections.unmodifiableSet(mergedAbilities), Collections.unmodifiableSet(mergedCandidates))
        }

        class StructureSlotCounts {
            var coilSlots = 0
            var energyHatchSlots = 0
            var inputBusSlots = 0
            var outputBusSlots = 0
            var inputHatchSlots = 0
            var outputHatchSlots = 0
            var maintenanceSlots = 0
        }

        /** "large_chemical_reactor" becomes "Large Chemical Reactor". */
        fun formatMachineName(raw: String) = raw.split("_").filter { !it.isEmpty() }.joinToString(" ") { it.replaceFirstChar { c -> c.uppercaseChar() } }
    }

    /** A multiblock's parts and how many hatch/bus/coil slots it has. */
    data class StructureDef constructor(val controllerId: ResourceLocation, val controllerName: String?, val parts: List<StructurePart>, val coilSlotCount: Int, val energyHatchSlotCount: Int, val inputBusSlotCount: Int, val outputBusSlotCount: Int, val inputHatchSlotCount: Int, val outputHatchSlotCount: Int, val maintenanceSlotCount: Int, val allowedAbilities: Set<String> = emptySet(), val candidateBlocks: Set<ResourceLocation> = emptySet()) {
        /** STEAM and STEAM_IMPORT_FLUIDS count as the same ability. */
        fun supportsAbility(abilityName: String): Boolean {
            val upper = abilityName.uppercase()
            return allowedAbilities.contains(upper) || ("STEAM_IMPORT_FLUIDS" == upper && allowedAbilities.contains("STEAM")) || ("STEAM" == upper && allowedAbilities.contains("STEAM_IMPORT_FLUIDS"))
        }

        fun isCandidateBlock(blockId: ResourceLocation?) = blockId != null && candidateBlocks.contains(blockId)
    }

    /** One part of a multiblock and how many are needed. displayName() gives the resolved name; rawDisplayName is the one it was made with. */
    data class StructurePart(val itemId: ResourceLocation?, val rawDisplayName: String?, val amount: Int, val category: Category) {
        fun resolveItemStack() = Names.resolveItemStack(itemId)
        @get:JvmName("displayName") val displayName: String get() = Names.resolve(itemId, rawDisplayName)
    }

    enum class Category {
        CASING,
        COIL,
        HATCH_BUS,
        CONTROLLER,
        OTHER
    }
}
