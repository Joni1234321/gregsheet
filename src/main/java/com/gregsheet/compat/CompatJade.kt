package com.gregsheet.compat
import com.gregsheet.core.*
import net.minecraft.world.level.block.Block
import snownee.jade.api.*
import snownee.jade.api.config.IPluginConfig
/** Jade, the box about the block you look at. It finds this class by the annotation when the game starts, and leaves it out without GregTech. */
@WailaPlugin("gtceu")
class CompatJade : IWailaPlugin {
    override fun registerClient(registration: IWailaClientRegistration) { registration.registerBlockComponent(PartOf, Block::class.java) }

    /** "Part of Electric Blast Furnace": a line for each kind of assembled multiblock the block is in, as walls and hatches can be shared. */
    object PartOf : IBlockComponentProvider {
        override fun getUid() = id("gregsheet:multiblocks")!!

        override fun appendTooltip(box: ITooltip, block: BlockAccessor, config: IPluginConfig) {
            CompatGregtechMultiblocks.Assembled.blocks
                .filter { (controller, all) -> controller.dimension() == block.level.dimension() && controller.pos() != block.position && block.position in all }
                .keys.groupingBy { block.level.getBlockState(it.pos()).block.name.string }.eachCount().toSortedMap()
                .forEach { (name, count) -> box.add(label("jade.part_of", if (count > 1) "$count× $name" else name)) }
        }
    }
}
