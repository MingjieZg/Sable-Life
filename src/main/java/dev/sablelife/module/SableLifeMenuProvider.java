package dev.sablelife.module;

import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuConstructor;

/** Opens a Sable Life container without briefly returning the client to gameplay. */
public record SableLifeMenuProvider(MenuConstructor constructor, Component title) implements MenuProvider {
    @Override public Component getDisplayName() {
        return title;
    }

    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return constructor.createMenu(id, inventory, player);
    }

    @Override public boolean shouldTriggerClientSideContainerClosingOnOpen() {
        return false;
    }
}
