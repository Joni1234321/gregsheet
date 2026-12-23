package com.gregsheet.compat
import com.gregsheet.core.*
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.*
/**
 * Which pipe a wire needs for its flow, in the mod picked in the Pipes menu: GregTech pipes (sizes and materials read from the game),
 * Pipez upgrades or AE2 acceleration cards. The numbers were read from the mods in Monifactory; Pipez uses the pack's own config.
 */
object CompatPipes {
    /** step 0-4 is the size or card count (sets wire thickness); count is how many side by side; tag is the short form on the wire label, or null. */
    data class Fit(val step: Int, val count: Int, val text: String, val tag: String?)
    /** Per extracting pipe end, from pipez-server.toml: items every 20 ticks, and fluid mB per tick, times 20. */
    val PIPEZ_ITEMS = doubleArrayOf(16.0, 32.0, 64.0, 128.0, 256.0)
    val PIPEZ_FLUID = doubleArrayOf(1000.0, 2000.0, 5000.0, 10000.0, 20000.0)
    /** An AE2 bus works every 5 ticks: 1, 8, 32, 64 or 96 items for 0-4 cards; 125 mB per item. */
    val AE2_ITEMS = doubleArrayOf(4.0, 32.0, 128.0, 256.0, 384.0)
    val AE2_FLUID = doubleArrayOf(500.0, 4000.0, 16000.0, 32000.0, 48000.0)
    val GT_SIZES = arrayOf("tiny", "small", "normal", "large", "huge")
    /** Tiny to Huge, as on the wire label. */
    val GT_LETTERS = arrayOf("T", "S", "N", "L", "H")
    /** Fluid pipe mB/t and item pipe rate multipliers, smallest to Huge. */
    val GT_FLUID_MULT = intArrayOf(1, 2, 6, 12, 24)
    val GT_ITEM_MULT = doubleArrayOf(0.0, 0.5, 1.0, 2.0, 4.0)
    /** A GregTech pipe material: id like "steel", shown name, and base throughput. */
    data class Material(val id: String, val name: String, val base: Double, val gasProof: Toggle, val cryoProof: Toggle, val maxTemp: Int)
    var fluidPipes: List<Material> = listOf()
    var itemPipes: List<Material> = listOf()
    val CACHE = HashMap<String, Fit?>()

    /** The pipe for this flow per second, or null with Pipes off, for stress, or when the mod has no pipe for it. */
    fun fit(stack: Stack?, rate: Double): Fit? {
        val mod = CoreStorage.settings.pipeMod
        if (mod == PipeMod.OFF || stack == null || stack.isStressUnit || !(rate > 0)) return null
        val key = "$mod|${stack.id}|${stack.isFluid}|${Math.round(rate * 1000)}|${CoreStorage.getGtPipe(stack.type)}"
        if (CACHE.size > 2000) CACHE.clear()
        return CACHE.computeIfAbsent(key) {
            when (mod) {
                PipeMod.PIPEZ -> steps(rate, if (stack.isFluid) PIPEZ_FLUID else PIPEZ_ITEMS, "pipez")
                PipeMod.AE2 -> steps(rate, if (stack.isFluid) AE2_FLUID else AE2_ITEMS, "ae2")
                else -> gregtech(stack, rate)
            }
        }
    }

    fun steps(rate: Double, caps: DoubleArray, mod: String): Fit {
        caps.forEachIndexed { i, cap -> if (rate <= cap + 1e-6) return Fit(i, 1, tr("pipes.$mod.$i"), null) }
        val count = Math.ceil(rate / caps.last() - 1e-6).toInt()
        return Fit(caps.size - 1, count, tr("pipes.$mod.many", count), "×$count")
    }

    enum class Matter { LIQUID, GAS, PLASMA }
    /** What GregTech says this fluid is; another mod's is a gas when it rises. */
    fun matter(stack: Stack): Matter {
        val fluid = if (stack.isFluid) fluid(stack.id) else null
        return Reflect.call(fluid, "getState")?.let { Matter.valueOf(it.toString()) }
            ?: if (fluid?.fluidType?.isLighterThanAir == true) Matter.GAS else Matter.LIQUID
    }
    /** In kelvin. */
    fun temperature(stack: Stack) = (if (stack.isFluid) fluid(stack.id) else null)?.fluidType?.temperature ?: 300

    /**
     * The material picked in the Pipes menu, at its smallest size that carries it; else the weakest material that can, then smaller pipes of stronger
     * materials.
     */
    fun gregtech(stack: Stack, rate: Double): Fit? {
        val gas = matter(stack) != Matter.LIQUID
        val temp = temperature(stack)
        val usable = materials(stack.type).filter {
            !stack.isFluid || ((it.gasProof == ON || !gas) && it.maxTemp >= temp && (it.cryoProof == ON || temp >= 120))
        }
        val pickedId = CoreStorage.getGtPipe(stack.type)
        val picked = materials(stack.type).firstOrNull { it.id == pickedId }
        if (picked != null && usable.contains(picked)) return sized(picked, rate, stack.type)
        if (usable.isEmpty()) return null
        val auto = weakest(usable, rate, stack.type)
        return if (picked == null) auto else Fit(auto.step, auto.count, tr("pipes.gt.cant", picked.name, auto.text), auto.tag)
    }

    /** This material at its smallest size that carries the flow, or as many Huge pipes as it takes. */
    fun sized(m: Material, rate: Double, type: StackType): Fit {
        for (size in smallest(type) until GT_SIZES.size) {
            if (capacity(m, size, type) >= rate - 1e-6) return Fit(size, 1, pipe(size, m), "[" + GT_LETTERS[size] + "]")
        }
        val count = Math.ceil(rate / capacity(m, 4, type) - 1e-6).toInt()
        return Fit(4, count, tr("pipes.gt.many", count, pipe(4, m)), "[${count}×H]")
    }

    fun weakest(usable: List<Material>, rate: Double, type: StackType): Fit {
        val main = usable.firstOrNull { capacity(it, 4, type) >= rate - 1e-6 } ?: return sized(usable.last(), rate, type)
        val fit = sized(main, rate, type)
        val options = arrayListOf(fit.text)
        for (size in fit.step - 1 downTo smallest(type)) {
            if (options.size >= 3) break
            usable.firstOrNull { capacity(it, size, type) >= rate - 1e-6 }?.let { options.add(pipe(size, it)) }
        }
        return Fit(fit.step, 1, options.joinToString(tr("pipes.gt.or")), fit.tag)
    }

    /** Item pipes have no Tiny size. */
    fun smallest(type: StackType) = if (type == StackType.FLUID) 0 else 1
    fun pipe(size: Int, m: Material) = tr("pipes.gt.pipe", tr("pipes.gt." + GT_SIZES[size]), m.name)
    /** Per second: mB for fluid pipes, items for item pipes. */
    fun capacity(m: Material, size: Int, type: StackType) = if (type == StackType.FLUID) m.base * GT_FLUID_MULT[size] * 20 else m.base * GT_ITEM_MULT[size] * 64

    /** Every GregTech fluid or item pipe material, weakest first. */
    fun materials(type: StackType): List<Material> {
        loadGregtech()
        return if (type == StackType.FLUID) fluidPipes else itemPipes
    }

    /** What a Normal pipe of this material carries, as GregTech shows it: mB/t for fluids, items/s for items. */
    fun normalRate(m: Material, type: StackType) = if (type == StackType.FLUID) "${Math.round(m.base * GT_FLUID_MULT[2])} mB/t"
        else "${Math.round(capacity(m, 2, type))}/s"
    /** The id of this material's Normal pipe item. */
    fun pipeId(m: Material, type: StackType): ResourceLocation? = id("gtceu:" + m.id + "_normal_" + (if (type == StackType.FLUID) "fluid" else "item") + "_pipe")
    /** The Normal pipe item of this material, or empty if the pack has none. */
    fun icon(m: Material, type: StackType): ItemStack = item(pipeId(m, type)).let { if (it == null || it === Items.AIR) ItemStack.EMPTY else ItemStack(it) }

    fun registered() =
        Reflect.call(Reflect.getStatic(Reflect.cls("com.gregtechceu.gtceu.api.GTCEuAPI"), "materialManager"), "getRegisteredMaterials") as? Collection<*>
    /** Every GregTech material's name as item names spell it ("iron", "nether_quartz"); empty without GregTech. */
    fun materialNames(): Set<String> = registered().orEmpty().mapTo(HashSet()) { Reflect.call(it, "getName").toString() }

    /** The GregTech material this item or fluid is made of. */
    fun material(stack: Stack): Any? {
        val chemical = Reflect.cls("com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper")
        return if (stack.isFluid) Reflect.callStatic(chemical, "getMaterial", stack.id?.let { fluid(it) })
            else Reflect.call(Reflect.callStatic(chemical, "getMaterialEntry", stack.id?.let { item(it) }), "material")
    }
    /** The chemical formula GregTech's own tooltip shows for this item or fluid ("CaCl₂", "Fe"); empty when it has none. */
    fun formula(stack: Stack) = Reflect.call(material(stack), "getChemicalFormula")?.toString() ?: ""
    fun materialColor(stack: Stack) = Reflect.call(material(stack), "getMaterialRGB") as? Int

    /** What a GregTech cable or wire carries, and the EU each amp loses per block. */
    class Cable(val tier: Voltage, val amps: Int, val loss: Int)
    /** Null for anything but a cable or wire. */
    fun cable(item: Item?): Cable? {
        val block = (item as? BlockItem)?.block
        if (block == null || !Reflect.`is`(Reflect.cls("com.gregtechceu.gtceu.common.block.CableBlock"), block)) return null
        val wire = Reflect.call(block, "createProperties", block.defaultBlockState(), ItemStack(item)) ?: return null
        return Cable(Voltage.getTierForVoltage(Reflect.call(wire, "getVoltage") as Long), Reflect.call(wire, "getAmperage") as Int,
            Reflect.call(wire, "getLossPerBlock") as Int)
    }

    /** Every GregTech material with a fluid or item pipe, weakest first. Read once the game has registered them. */
    fun loadGregtech() {
        if (fluidPipes.isNotEmpty() || itemPipes.isNotEmpty()) return
        val keys = Reflect.cls("com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey")
        val all = registered() ?: return
        val fluidKey = Reflect.getStatic(keys, "FLUID_PIPE")
        val itemKey = Reflect.getStatic(keys, "ITEM_PIPE")
        val fluids = ArrayList<Material>()
        val items = ArrayList<Material>()
        for (material in all) {
            val id = Reflect.call(material, "getName").toString()
            val name = (Reflect.call(material, "getLocalizedName") as? Component)?.string ?: id
            if (Reflect.call(material, "hasProperty", fluidKey) == true) {
                val p = Reflect.call(material, "getProperty", fluidKey)
                val t = Reflect.call(p, "getThroughput")
                val max = Reflect.call(p, "getMaxFluidTemperature")
                if (t is Int && max is Int) {
                    fluids.add(Material(id, name, t.toDouble(), toggle(Reflect.call(p, "isGasProof") == true), toggle(Reflect.call(p, "isCryoProof") == true),
                        max))
                }
            }
            if (Reflect.call(material, "hasProperty", itemKey) == true) {
                (Reflect.call(Reflect.call(material, "getProperty", itemKey), "getTransferRate") as? Float)?.let {
                    items.add(Material(id, name, it.toDouble(), ON, ON, Int.MAX_VALUE))
                }
            }
        }
        fluids.sortBy { it.base }
        items.sortBy { it.base }
        fluidPipes = fluids
        itemPipes = items
    }

}
