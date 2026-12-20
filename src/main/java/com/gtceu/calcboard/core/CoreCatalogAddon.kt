package com.gtceu.calcboard.core
import com.gtceu.calcboard.CalcBoardMod
import com.gtceu.calcboard.core.CoreModelTypes.Toggle
import com.gtceu.calcboard.core.CoreUtil.Numbers.EPS
import com.gtceu.calcboard.core.CoreUtil.blank
import com.gtceu.calcboard.core.CoreUtil.id
import com.gtceu.calcboard.core.CoreUtil.item
import com.gtceu.calcboard.core.CoreUtil.text
import java.util.Collections
import java.util.Objects
import java.util.concurrent.*
import net.minecraft.Util
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
/** A machine addon: coil, hatch, rotor, augment, trait or custom multiplier. The compat files subclass it per mod. */
open class CoreCatalogAddon(@JvmField val id: String, @JvmField var name: String?, category: Category?, description: String?, @JvmField val itemIcon: ResourceLocation?) {
    @JvmField var modId = ""
    @JvmField val category: Category = category ?: Category.CUSTOM
    @JvmField var description: String = description ?: ""
    @JvmField var itemStackSample: ItemStack? = null
    @JvmField var durationMultiplier = 1.0
    @JvmField var eutMultiplier = 1.0
    @JvmField var parallelMultiplier = 1
    @JvmField var powerConstant = Toggle.OFF
    @JvmField var upgradeTierKit = Toggle.OFF
    @JvmField var magneticForce = 0
    @JvmField var discoverySource: String? = null
    @Transient var cachedResolvedName: String? = null
    @Transient var cachedResolvedDescription: String? = null
    // Coil bonuses for the machines that use them
    @JvmField var coilTemperature = 1800
    @JvmField var pyrolyseSpeedPercent = 100
    @JvmField var crackingEnergyPercent = 100
    @JvmField var chemicalSpeedPercent = 100
    @JvmField var chemicalEnergyPercent = 100
    @JvmField var smelterParallel = 16
    // Turbine rotor
    @JvmField var rotorEfficiency = 100
    @JvmField var rotorPower = 100
    @JvmField var rotorMaxEUt = 1600.0
    @JvmField var reflectorTier = 0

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
    open fun forMachine(node: CoreModelNode?): CoreCatalogAddon = CoreMods.getAdapterForNode(node).tailorAddon(this, node)
    fun isCompatibleWith(node: CoreModelNode?) = category == Category.CUSTOM || CoreMods.getAdapterForNode(node).isAddonCompatible(node, this)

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
        if (tag.contains("powerConstant")) powerConstant = if (tag.getBoolean("powerConstant")) Toggle.ON else Toggle.OFF
        if (tag.contains("upgradeTierKit")) { upgradeTierKit = if (tag.getBoolean("upgradeTierKit")) Toggle.ON else Toggle.OFF }
        else if (tag.contains("isUpgradeKit")) { upgradeTierKit = if (tag.getBoolean("isUpgradeKit")) Toggle.ON else Toggle.OFF }
        for (p in INT_FIELDS) { if (tag.contains(p.name)) p.set(this, tag.getInt(p.name)) }
        if (tag.contains("rotorMaxEUt")) rotorMaxEUt = tag.getDouble("rotorMaxEUt")
        if (tag.contains("discoverySource")) discoverySource = tag.getString("discoverySource")
    }

    override fun equals(other: Any?) = this === other || (other is CoreCatalogAddon && id == other.id)
    override fun hashCode() = Objects.hash(id)

    /** Addon categories. Mod adapters can register their own; values() lists them by priority, highest first. */
    class Category(@JvmField val id: String, @JvmField val englishName: String, @JvmField val translatableKey: String, @JvmField val priority: Int) {
        fun name() = id.uppercase()
        override fun equals(other: Any?) = this === other || (other is Category && id == other.id)
        override fun hashCode() = Objects.hash(id)
        override fun toString() = id

        companion object {
            val REGISTRY: MutableMap<String, Category> = ConcurrentHashMap()
            @JvmField val PARALLEL = register("parallel", "Parallel Hatches", "gui.gtcalcboard.addon_cat.parallel", 100)
            @JvmField val ENERGY_HATCH = register("energy_hatch", "Energy Hatches", "gui.gtcalcboard.addon_cat.energy_hatch", 98)
            @JvmField val HATCH_BUS = register("hatch_bus", "Hatches & Buses", "gui.gtcalcboard.addon_cat.hatch_bus", 96)
            @JvmField val MAINTENANCE = register("maintenance", "Maintenance & Hatches", "gui.gtcalcboard.addon_cat.maintenance", 95)
            @JvmField val COIL = register("coil", "Heating Coils", "gui.gtcalcboard.addon_cat.coil", 90)
            @JvmField val HEATER = register("heater", "Heaters & Burners", "gui.gtcalcboard.addon_cat.heater", 85)
            @JvmField val ROTOR = register("rotor", "Turbine Rotors", "gui.gtcalcboard.addon_cat.rotor", 80)
            @JvmField val MCF_MODULE = register("mcf_module", "MCF Modules", "gui.gtcalcboard.addon_cat.mcf_module", 75)
            @JvmField val BACTERIA_STATS = register("bacteria_stats", "Bacteria Stats", "gui.gtcalcboard.addon_cat.bacteria_stats", 72)
            @JvmField val REFLECTOR = register("reflector", "Fusion Reflectors", "gui.gtcalcboard.addon_cat.reflector", 70)
            @JvmField val THREADING = register("threading", "Threading Helixes", "gui.gtcalcboard.addon_cat.threading", 68)
            @JvmField val MULTIBLOCK_TRAIT = register("multiblock_trait", "Multiblock Traits", "gui.gtcalcboard.addon_cat.trait", 65)
            @JvmField val THERMAL_AUGMENT = register("thermal_augment", "Thermal Augments & Kits", "gui.gtcalcboard.addon_cat.thermal", 60)
            @JvmField val MAGNET = register("magnet", "Magnets & Magnetic Cores", "gui.gtcalcboard.addon_cat.magnet", 50)
            @JvmField val MANUAL_OVERRIDE = register("manual_override", "Recipe Override", "gui.gtcalcboard.addon_cat.manual_override", 5)
            @JvmField val CUSTOM = register("custom", "Custom Modifiers", "gui.gtcalcboard.addon_cat.custom", 0)

            @JvmStatic @Synchronized fun register(id: String, englishName: String, translatableKey: String, priority: Int): Category {
                val cat = Category(id.lowercase(), englishName, translatableKey, priority)
                REGISTRY[cat.id] = cat
                return cat
            }

            @JvmStatic fun get(id: String): Category = REGISTRY.getOrDefault(id.lowercase(), CUSTOM)
            @JvmStatic fun values(): Collection<Category> = Collections.unmodifiableList(ArrayList(REGISTRY.values).apply { sortWith { a, b -> Integer.compare(b.priority, a.priority) } })
        }
    }

    /** Per-category factories, so saved addons load back as the mod's own subclass. */
    object Factories {
        fun interface AddonFactory { fun create(id: String, name: String, description: String, icon: ResourceLocation?, tag: CompoundTag): CoreCatalogAddon? }
        val FACTORIES: MutableMap<Category, AddonFactory> = ConcurrentHashMap()
        @JvmStatic fun register(category: Category, factory: AddonFactory) { FACTORIES[category] = factory }

        /** @return null when there is no factory or it fails */
        @JvmStatic fun create(category: Category, id: String, name: String, description: String, icon: ResourceLocation?, tag: CompoundTag): CoreCatalogAddon? {
            val factory = FACTORIES[category] ?: return null
            return try { factory.create(id, name, description, icon, tag) } catch (ignored: Throwable) { null }
        }
    }

    /** All known addons. A fast pass reads the registries; a slower background pass then scans every recipe output. */
    class Catalog {
        @JvmField val allAddons: MutableList<CoreCatalogAddon> = Collections.synchronizedList(ArrayList())
        val customAddons: MutableList<CoreCatalogAddon> = Collections.synchronizedList(ArrayList())
        @Volatile var isDirty = Toggle.ON
        @Volatile @JvmField var isFastLoaded = Toggle.OFF
        @Volatile @JvmField var isExhaustiveScanRunning = Toggle.OFF
        @Volatile @JvmField var isExhaustiveScanComplete = Toggle.OFF
        @Volatile @JvmField var exhaustiveProgress = 0.0
        @Volatile var exhaustiveFuture: CompletableFuture<Void>? = null
        @Volatile @JvmField var catalogVersion = 0L
        var lastLanguageCode = ""
        var wasRecipeReady = Toggle.OFF
        val isLoading get() = isFastLoaded == Toggle.OFF || isExhaustiveScanRunning == Toggle.ON
        fun markDirty() { isDirty = Toggle.ON }

        @Synchronized fun reset() {
            synchronized(allAddons) {
                allAddons.clear()
                customAddons.clear()
                isFastLoaded = Toggle.OFF
                isExhaustiveScanRunning = Toggle.OFF
                isExhaustiveScanComplete = Toggle.OFF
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
            exhaustiveFuture?.let { if (isExhaustiveScanRunning == Toggle.ON && !it.isDone) return it }
            if (isExhaustiveScanComplete == Toggle.ON && isDirty == Toggle.OFF) return CompletableFuture.completedFuture(null)
            isExhaustiveScanRunning = Toggle.ON
            exhaustiveProgress = 0.0
            return CompletableFuture.supplyAsync({ CoreCatalog.Crawler.crawlExhaustiveRecipesParallel { p -> exhaustiveProgress = p } }, Util.backgroundExecutor()).thenAccept { extraList ->
                if (!extraList.isEmpty()) {
                    synchronized(allAddons) { replaceAll(extraList) }
                }
                isExhaustiveScanRunning = Toggle.OFF
                isExhaustiveScanComplete = Toggle.ON
                exhaustiveProgress = 1.0
                catalogVersion++
                CalcBoardMod.LOGGER.info("[GTCalcBoard] [Catalog] 2-Track indexing complete. Total Addons: {}", allAddons.size)
                net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(CoreModelTypes.Events.CatalogLifecycle.AddonsReady(allAddons.size))
            }.exceptionally {
                isExhaustiveScanRunning = Toggle.OFF
                null
            }.also { exhaustiveFuture = it }
        }

        /** Runs the fast pass now and starts the slow one. Once recipes are loaded, both run again. */
        @Synchronized fun preloadAsync(): CompletableFuture<Void> {
            try {
                if (CoreCatalog.Crawler.isRecipeBakingComplete() && wasRecipeReady == Toggle.OFF) {
                    wasRecipeReady = Toggle.ON
                    isDirty = Toggle.ON
                    isExhaustiveScanComplete = Toggle.OFF
                }
            } catch (ignored: Throwable) {}
            ensureFastLoaded()
            if (isExhaustiveScanComplete == Toggle.OFF && isExhaustiveScanRunning == Toggle.OFF) startExhaustiveScanAsync()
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

        companion object {
            @JvmField var instance: Catalog? = null
            @JvmStatic @Synchronized fun getInstance(): Catalog = instance ?: Catalog().also { instance = it }
            /** The language the names were read in, so a language change reloads them. */
            fun currentLanguage(): String = CoreCatalog.Crawler.levelRecipeProvider.selectedLanguage
        }
    }

    companion object {
        @JvmStatic fun custom(name: String, durationMult: Double, eutMult: Double, parallelMult: Int): CoreCatalogAddon {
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

        @JvmStatic fun isTurbineMachine(node: CoreModelNode) = node.isTurbine
        @JvmStatic fun isCombustionMachine(node: CoreModelNode?) = CoreMods.getAdapterForNode(node).isCombustionMachine(node)
        @JvmStatic fun getRelevantCategories(node: CoreModelNode?) = CoreMods.getAdapterForNode(node).getApplicableAddonCategories(node)
        /** The whole-number fields, saved under their own names. */
        val INT_FIELDS = listOf(CoreCatalogAddon::magneticForce, CoreCatalogAddon::coilTemperature, CoreCatalogAddon::pyrolyseSpeedPercent, CoreCatalogAddon::crackingEnergyPercent, CoreCatalogAddon::chemicalSpeedPercent, CoreCatalogAddon::chemicalEnergyPercent, CoreCatalogAddon::smelterParallel, CoreCatalogAddon::rotorEfficiency, CoreCatalogAddon::rotorPower, CoreCatalogAddon::reflectorTier)

        /** Builds the mod's subclass when a factory is registered for the category. */
        @JvmStatic fun deserializeNBT(tag: CompoundTag): CoreCatalogAddon? {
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
