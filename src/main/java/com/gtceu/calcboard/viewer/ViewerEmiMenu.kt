package com.gtceu.calcboard.viewer
import com.gtceu.calcboard.CalcBoardMod
import net.minecraft.world.entity.player.*
import net.minecraft.world.inventory.*
import net.minecraft.world.item.ItemStack
import net.minecraftforge.common.extensions.IForgeMenuType
import net.minecraftforge.registries.*


class ViewerEmiMenu(containerId: Int, playerInventory: Inventory?) : AbstractContainerMenu(if (Types.BOARD_MENU.isPresent) Types.BOARD_MENU.get() else null,
    containerId) {
    override fun quickMoveStack(player: Player, index: Int): ItemStack = ItemStack.EMPTY
    override fun stillValid(player: Player) = true

    object Types {
        val MENUS: DeferredRegister<MenuType<*>> = DeferredRegister.create(ForgeRegistries.MENU_TYPES, CalcBoardMod.MOD_ID)
        val BOARD_MENU: RegistryObject<MenuType<ViewerEmiMenu>> = MENUS.register("board_menu") {
            IForgeMenuType.create<ViewerEmiMenu> { windowId, inv, _ -> ViewerEmiMenu(windowId, inv) }
        }
    }
}
