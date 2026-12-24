package com.gregsheet.compat
import com.gregsheet.core.*
import com.gregtechceu.gtceu.api.GTValues
import net.minecraft.core.*
import net.minecraft.network.chat.Component
import net.minecraft.world.level.block.Block
import snownee.jade.api.*
import snownee.jade.api.config.IPluginConfig
/** Jade, the box about the block you look at. It finds this class by the annotation when the game starts, and leaves it out without GregTech. */
@WailaPlugin("gtceu")
class CompatJade : IWailaPlugin {
    override fun registerClient(registration: IWailaClientRegistration) { registration.registerBlockComponent(PartOf, Block::class.java) }

    /** "MV Electric Blast Furnace · Running 45%": a line for each multiblock the block is in, as walls and hatches can be shared; one line for equal ones. */
    object PartOf : IBlockComponentProvider {
        override fun getUid() = id("gregsheet:multiblocks")!!

        override fun appendTooltip(box: ITooltip, block: BlockAccessor, config: IPluginConfig) {
            (CompatGregtechMultiblocks.Reports.apart + CompatGregtechMultiblocks.Assembled.blocks)
                .filter { (controller, all) -> controller.dimension() == block.level.dimension() && controller.pos() != block.position && block.position in all }
                .keys.sortedBy<GlobalPos, Vec3i> { it.pos() }.mapNotNull { controller ->
                    val report = CompatGregtechMultiblocks.Reports.of(controller) ?: return@mapNotNull null
                    val line = Component.empty()
                    // As GregTech writes a tier, which is drawn as the player's own tier label (ClientGui.TierLabel.InText).
                    if (report.tier != null) { line.append(GTValues.VNF[report.tier.ordinal]).append(" ") }
                    line.append(block.level.getBlockState(controller.pos()).block.name)
                    for (part in report.says) { line.append(" · ").append(part) }
                    line
                }
                .groupingBy { it }.eachCount().forEach { (line, count) -> box.add(if (count > 1) Component.literal("$count× ").append(line) else line) }
        }
    }
}
