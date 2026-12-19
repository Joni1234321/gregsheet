package com.gtceu.calcboard;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class IntegrationEmiMenu extends AbstractContainerMenu {

    public IntegrationEmiMenu(int containerId, Inventory playerInventory) {
        super(Types.BOARD_MENU.isPresent() ? Types.BOARD_MENU.get() : null, containerId);
    }

    public IntegrationEmiMenu() {
        this(0, null);
    }

    public IntegrationEmiMenu(MenuType<?> type, int containerId) {
        super(type, containerId);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    public static final class Types {

        public static final DeferredRegister<MenuType<?>> MENUS =
                DeferredRegister.create(ForgeRegistries.MENU_TYPES, CalcBoard.MOD_ID);

        public static final RegistryObject<MenuType<IntegrationEmiMenu>> BOARD_MENU = MENUS.register("board_menu",
                () -> IForgeMenuType.create((windowId, inv, data) -> new IntegrationEmiMenu(windowId, inv)));

        private Types() {}
    }
}
