package com.gregsheet.compat
import com.gregsheet.core.*
import com.gregtechceu.gtceu.api.GTValues
import net.minecraft.network.chat.Component
import net.minecraft.world.level.block.Block
import snownee.jade.api.*
import snownee.jade.api.config.IPluginConfig
/** Jade, the box about the block you look at. It finds this class by the annotation when the game starts, and leaves it out without GregTech. */
@WailaPlugin("gtceu")
class CompatJade : IWailaPlugin {
    override fun registerClient(registration: IWailaClientRegistration) { registration.registerBlockComponent(PartOf, Block::class.java) }

    /** "Part of MV Electric Blast Furnace": a line for each kind of assembled multiblock the block is in, as walls and hatches can be shared. */
    object PartOf : IBlockComponentProvider {
        override fun getUid() = id("gregsheet:multiblocks")!!

        override fun appendTooltip(box: ITooltip, block: BlockAccessor, config: IPluginConfig) {
            CompatGregtechMultiblocks.Assembled.blocks
                .filter { (controller, all) -> controller.dimension() == block.level.dimension() && controller.pos() != block.position && block.position in all }
                .keys.groupingBy { block.level.getBlockState(it.pos()).block.name.string to CompatGregtechMultiblocks.Running.tier(it) }.eachCount()
                .toSortedMap(compareBy({ it.first }, { it.second })).forEach { (machine, count) ->
                    val (name, tier) = machine
                    val line = Component.literal(if (count > 1) "$count× " else "")
                    // As GregTech writes a tier, which is drawn as the player's own tier label (ClientGui.TierLabel.InText).
                    if (tier != null) { line.append(GTValues.VNF[tier.ordinal]).append(" ") }
                    box.add(label("jade.part_of", line.append(name)))
                }
        }
    }
}
