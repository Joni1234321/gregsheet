package com.gregsheet.compat
import com.gregsheet.core.*
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper
import com.gregtechceu.gtceu.api.item.armor.ArmorComponentItem
import com.gregtechceu.gtceu.common.item.armor.IJetpack
import com.mojang.blaze3d.vertex.*
import net.minecraft.Util
import net.minecraft.client.Minecraft
import net.minecraft.client.model.HumanoidModel
import net.minecraft.client.model.geom.*
import net.minecraft.client.model.geom.builders.*
import net.minecraft.client.renderer.*
import net.minecraft.client.renderer.texture.*
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.world.entity.*
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraftforge.common.capabilities.ForgeCapabilities

/**
 * NanoMuscle and QuarkTech suits and jetpacks as they are worn (`MixinArmor`), with the pictures of Greg Pictures: light runs from the core in the chest along
 * their lines, the brighter the more charge there is, and the tanks of a jetpack stand on the back, with flames while it flies.
 */
object CompatGregtechArmor {
    /** How many moments of the light are below each other in its picture. */
    const val MOMENTS = 16

    fun draw(pose: PoseStack, buffers: MultiBufferSource, entity: LivingEntity, slot: EquipmentSlot, light: Int, model: HumanoidModel<*>) {
        val stack = entity.getItemBySlot(slot)
        val armor = stack.item as? ArmorComponentItem ?: return
        val name = armor.getArmorTexture(stack, entity, slot, null)?.substringAfterLast('/')?.removeSuffix(".png") ?: return
        val full = charge(stack)
        val strong = if (full > 0) .4f + .6f * full else 0f
        picture(name)?.let { model.renderToBuffer(pose, Film(buffers, it), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, strong, strong, strong, 1f) }
        val tanks = picture("${name}_pack")?.takeIf { slot == EquipmentSlot.CHEST } ?: return
        pose.pushPose()
        model.body.translateAndRotate(pose)
        Pack.still.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(tanks)), light, OverlayTexture.NO_OVERLAY)
        picture("${name}_pack_light")?.let {
            Pack.still.render(pose, Film(buffers, it), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, strong, strong, strong, 1f)
            if (full > 0 && armor.armorLogic is IJetpack && flies(stack, entity)) {
                Pack.flame.yScale = 1 + .22f * Mth.sin(Util.getMillis() % 100000 / 31f)
                Pack.flame.render(pose, Film(buffers, it), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY)
            }
        }
        pose.popPose()
    }

    /** A picture of the pack, or null without it. A missing one is remembered by the game until the pictures are loaded again. */
    fun picture(name: String): ResourceLocation? =
        id("gregsheet:textures/worn/$name.png")?.takeIf { Minecraft.getInstance().textureManager.getTexture(it) !== MissingTextureAtlasSprite.getTexture() }

    /** From 0 to 1, of energy or of fuel. */
    fun charge(stack: ItemStack): Float {
        GTCapabilityHelper.getElectricItem(stack)?.let { return it.charge.toFloat() / it.maxCharge.coerceAtLeast(1) }
        val tank = stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).resolve().orElse(null) ?: return 0f
        return tank.getFluidInTank(0).amount.toFloat() / tank.getTankCapacity(0).coerceAtLeast(1)
    }

    /** In the air and not falling: hovering it may sink slowly. */
    fun flies(stack: ItemStack, entity: LivingEntity): Boolean {
        val tag = stack.tag ?: return false
        if (entity.onGround() || tag.contains("enabled") && !tag.getBoolean("enabled") || (entity as? Player)?.abilities?.flying == true) return false
        return entity.deltaMovement.y > if (tag.getBoolean("hover")) -.25 else -.05
    }

    /** Adds the light of this moment, of a picture with all of them, to what is drawn already. */
    class Film(val to: VertexConsumer) : VertexConsumer by to {
        constructor(buffers: MultiBufferSource, picture: ResourceLocation) : this(buffers.getBuffer(RenderType.eyes(picture)))
        val moment = Util.getMillis() / 75 % MOMENTS
        override fun uv(u: Float, v: Float) = apply { to.uv(u, (v + moment) / MOMENTS) }
        override fun vertex(x: Double, y: Double, z: Double) = apply { to.vertex(x, y, z) }
        override fun color(red: Int, green: Int, blue: Int, alpha: Int) = apply { to.color(red, green, blue, alpha) }
        override fun overlayCoords(u: Int, v: Int) = apply { to.overlayCoords(u, v) }
        override fun uv2(u: Int, v: Int) = apply { to.uv2(u, v) }
        override fun normal(x: Float, y: Float, z: Float) = apply { to.normal(x, y, z) }
        override fun vertex(
            x: Float, y: Float, z: Float, red: Float, green: Float, blue: Float, alpha: Float, u: Float, v: Float,
            overlay: Int, light: Int, nx: Float, ny: Float, nz: Float
        ) = to.vertex(x, y, z, red, green, blue, alpha, u, (v + moment) / MOMENTS, overlay, light, nx, ny, nz)
    }

    /** Two tanks with something between them, a cap and a nozzle each, and the flames, in the space of the body. `pack()` in `suits.py` draws them. */
    object Pack {
        val still = bake(0f) {
            for (x in listOf(-4.6f, 1.1f)) {
                texOffs(0, 0).addBox(x, 1f, 3f, 3.5f, 8f, 3f)
                texOffs(21, 0).addBox(x + .75f, 0f, 3.5f, 2f, 1f, 2f)
                texOffs(21, 3).addBox(x + .75f, 9f, 3.5f, 2f, 2f, 2f)
            }
            texOffs(13, 0).addBox(-1f, 2f, 3f, 2f, 5f, 2f)
        }
        val flame = bake(11f) { for (x in listOf(-3.85f, 1.85f)) { texOffs(13, 7).addBox(x, 0f, 3.5f, 2f, 6f, 2f) } }

        fun bake(y: Float, boxes: CubeListBuilder.() -> Unit): ModelPart {
            val mesh = MeshDefinition()
            mesh.root.addOrReplaceChild("all", CubeListBuilder.create().apply(boxes), PartPose.offset(0f, y, 0f))
            return LayerDefinition.create(mesh, 32, 16).bakeRoot().getChild("all")
        }
    }
}
