/*
 * Menu locator flow adapted from AE2 MenuTypeBuilder, Copyright (c) 2021 TeamAppliedEnergistics.
 * LGPL-3.0-or-later; see META-INF/licenses/AE2-NOTICE.txt.
 */
package org.ae2bc.common.menu;

import appeng.menu.AEBaseMenu;
import appeng.menu.MenuOpener;
import appeng.menu.implementations.MenuTypeBuilder;
import appeng.menu.locator.MenuLocator;
import appeng.menu.locator.MenuLocators;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.network.NetworkHooks;

import java.util.Objects;
import java.util.function.Function;

public final class Ae2bcMenuTypeBuilder<M extends AEBaseMenu, H> {
    private final Class<H> hostType;
    private final MenuTypeBuilder.TypedMenuFactory<M, H> factory;
    private Function<H, Component> title = host -> Component.empty();
    private MenuType<M> menuType;

    private Ae2bcMenuTypeBuilder(MenuTypeBuilder.TypedMenuFactory<M, H> factory, Class<H> hostType) {
        this.factory = factory;
        this.hostType = hostType;
    }

    public static <M extends AEBaseMenu, H> Ae2bcMenuTypeBuilder<M, H> create(
            MenuTypeBuilder.MenuFactory<M, H> factory, Class<H> hostType) {
        return new Ae2bcMenuTypeBuilder<>((type, id, inventory, host) -> factory.create(id, inventory, host), hostType);
    }

    public static <M extends AEBaseMenu, H> Ae2bcMenuTypeBuilder<M, H> create(
            MenuTypeBuilder.TypedMenuFactory<M, H> factory, Class<H> hostType) {
        return new Ae2bcMenuTypeBuilder<>(factory, hostType);
    }

    public Ae2bcMenuTypeBuilder<M, H> withMenuTitle(Function<H, Component> title) {
        this.title = title;
        return this;
    }

    /* Forge 注册表统一注册菜单，避免 AE2 15 的 builder 将菜单注册到 ae2 命名空间。 */
    public MenuType<M> buildUnregistered(ResourceLocation id) {
        if (this.menuType != null) {
            throw new IllegalStateException("Menu already built: " + id);
        }
        this.menuType = IForgeMenuType.create(this::fromNetwork);
        MenuOpener.addOpener(this.menuType, this::open);
        return this.menuType;
    }

    private M fromNetwork(int id, Inventory inventory, FriendlyByteBuf buffer) {
        MenuLocator locator = MenuLocators.readFromPacket(buffer);
        H host = Objects.requireNonNull(locator.locate(inventory.player, this.hostType), "Missing menu host");
        M menu = this.factory.create(this.menuType, id, inventory, host);
        menu.setReturnedFromSubScreen(buffer.readBoolean());
        return menu;
    }

    private boolean open(Player player, MenuLocator locator, boolean fromSubMenu) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }
        H host = locator.locate(player, this.hostType);
        if (host == null) {
            return false;
        }
        SimpleMenuProvider provider = new SimpleMenuProvider((id, inventory, menuPlayer) -> {
            M menu = this.factory.create(this.menuType, id, inventory, host);
            menu.setLocator(locator);
            return menu;
        }, this.title.apply(host));
        NetworkHooks.openScreen(serverPlayer, provider, buffer -> {
            MenuLocators.writeToPacket(buffer, locator);
            buffer.writeBoolean(fromSubMenu);
        });
        return true;
    }
}
