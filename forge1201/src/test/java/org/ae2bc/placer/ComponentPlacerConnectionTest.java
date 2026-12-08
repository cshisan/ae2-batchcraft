package org.ae2bc.placer;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.util.DimensionalBlockPos;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.core.localization.PlayerMessages;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.locator.MenuLocators;
import io.netty.buffer.Unpooled;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import org.ae2bc.registry.ItemRegistry;
import org.ae2bc.test.MenuTestSupport;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

class ComponentPlacerConnectionTest {
    /* 真实右键入口在客户端只能返回交互结果，不能调用服务端菜单打开器。 */
    @Test
    void clientRightClickDoesNotOpenAServerMenuFromEitherHand() {
        ClientLevel level = Mockito.mock(ClientLevel.class);
        Player player = Mockito.mock(Player.class);
        Inventory inventory = new Inventory(player);
        Mockito.when(level.isClientSide()).thenReturn(true);
        Mockito.when(player.level()).thenReturn(level);
        Mockito.when(player.getInventory()).thenReturn(inventory);
        Mockito.when(player.getItemInHand(Mockito.any())).thenAnswer(call -> inventory.getItem(
                call.getArgument(0) == InteractionHand.MAIN_HAND ? inventory.selected : 40));
        ComponentPlacerItem item = ItemRegistry.COMPONENT_PLACER.get();
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = new ItemStack(item);
            inventory.setItem(hand == InteractionHand.MAIN_HAND ? inventory.selected : 40, stack);
            for (boolean frequencyMode : List.of(false, true)) {
                ComponentPlacerData.frequencyMode(stack, frequencyMode);
                InteractionResultHolder<ItemStack> result = stack.use(level, player, hand);
                Assertions.assertEquals(InteractionResult.SUCCESS, result.getResult());
                Assertions.assertSame(stack, result.getObject());
            }
        }
    }

    /* 未联网且没电时仍应由服务端打开本地界面，并保留正确的手持槽位。 */
    @Test
    void serverRightClickOpensTheLocalMenuWithoutLinkOrPowerFromEitherHand() {
        for (InteractionHand hand : InteractionHand.values()) {
            Fixture fixture = new Fixture(false, 0, false);
            int slot = hand == InteractionHand.MAIN_HAND ? 0 : 40;
            fixture.player.getInventory().setItem(0, ItemStack.EMPTY);
            fixture.player.getInventory().setItem(slot, fixture.stack);
            Mockito.when(fixture.player.getItemInHand(hand)).thenReturn(fixture.stack);
            for (boolean frequencyMode : List.of(false, true)) {
                ComponentPlacerData.frequencyMode(fixture.stack, frequencyMode);
                try (MockedStatic<NetworkHooks> hooks = Mockito.mockStatic(
                        NetworkHooks.class, Mockito.withSettings().mockMaker(MockMakers.INLINE))) {
                    hooks.when(() -> NetworkHooks.openScreen(Mockito.eq(fixture.player),
                            Mockito.any(MenuProvider.class), Mockito.<Consumer<FriendlyByteBuf>>any())).thenAnswer(call -> {
                        MenuProvider provider = call.getArgument(1);
                        ComponentPlacerMenu opened = Assertions.assertInstanceOf(ComponentPlacerMenu.class,
                                provider.createMenu(2, fixture.player.getInventory(), fixture.player));
                        Assertions.assertSame(fixture.stack,
                                Assertions.assertInstanceOf(ComponentPlacerMenuHost.class, opened.getTarget()).getItemStack());
                        Consumer<FriendlyByteBuf> writeData = call.getArgument(2);
                        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
                        try {
                            writeData.accept(buffer);
                            Assertions.assertEquals(MenuLocators.forInventorySlot(slot), MenuLocators.readFromPacket(buffer));
                            Assertions.assertFalse(buffer.readBoolean());
                            Assertions.assertFalse(buffer.isReadable());
                        } finally {
                            buffer.release();
                        }
                        return null;
                    });
                    InteractionResultHolder<ItemStack> result = fixture.stack.use(fixture.player.level(), fixture.player, hand);
                    Assertions.assertEquals(InteractionResult.CONSUME, result.getResult());
                    Assertions.assertSame(fixture.stack, result.getObject());
                    hooks.verify(() -> NetworkHooks.openScreen(Mockito.eq(fixture.player),
                            Mockito.any(MenuProvider.class), Mockito.<Consumer<FriendlyByteBuf>>any()));
                    Assertions.assertEquals(0, fixture.item.getAECurrentPower(fixture.stack));
                    Assertions.assertNull(fixture.item.getLinkedPosition(fixture.stack));
                }
            }
        }
    }

    @Test
    void pairedEmptySurvivalBatteryReportsPowerAndRecoversInTheSameBroadcast() {
        Fixture fixture = new Fixture(false, 0, true);
        fixture.menu.broadcastChanges();
        Assertions.assertTrue(fixture.menu.isPaired());
        Assertions.assertFalse(fixture.menu.getModel().aeConnected());
        Assertions.assertEquals(PlayerMessages.DeviceNotPowered.text(), fixture.menu.getLinkError());

        fixture.item.injectAEPower(fixture.stack, 1000, Actionable.MODULATE);
        fixture.menu.broadcastChanges();
        Assertions.assertTrue(fixture.menu.getModel().aeConnected());
        Assertions.assertNull(fixture.menu.getLinkError());
        fixture.menu.broadcastChanges();
        Mockito.verify(fixture.player.connection.connection, Mockito.times(2)).send(
                Mockito.any());
    }

    @Test
    void creativeEmptyBatteryStillRequiresAnActiveInRangeAccessPoint() {
        Fixture fixture = new Fixture(true, 0, true);
        fixture.menu.broadcastChanges();
        Assertions.assertTrue(fixture.menu.getModel().aeConnected());
        Assertions.assertEquals(0, fixture.item.getAECurrentPower(fixture.stack));

        Mockito.when(fixture.accessPoint.isActive()).thenReturn(false);
        fixture.menu.broadcastChanges();
        Assertions.assertFalse(fixture.menu.getModel().aeConnected());
        Assertions.assertEquals(PlayerMessages.OutOfRange.text(), fixture.menu.getLinkError());

        Mockito.when(fixture.accessPoint.isActive()).thenReturn(true);
        Mockito.when(fixture.player.getX()).thenReturn(100.0);
        fixture.menu.broadcastChanges();
        Assertions.assertFalse(fixture.menu.getModel().aeConnected());
        Mockito.verify(fixture.player.connection.connection, Mockito.times(2)).send(
                Mockito.any());
        Assertions.assertEquals(0, fixture.item.getAECurrentPower(fixture.stack));
    }

    @Test
    void missingBindingAndUnloadedTargetHaveDifferentReasons() {
        Fixture fixture = new Fixture(true, 0, false);
        fixture.menu.broadcastChanges();
        Assertions.assertFalse(fixture.menu.isPaired());
        Assertions.assertEquals(PlayerMessages.DeviceNotLinked.text(), fixture.menu.getLinkError());

        WirelessTerminalItem.LINKABLE_HANDLER.link(fixture.stack, GlobalPos.of(Level.OVERWORLD, Fixture.TARGET));
        Mockito.when(fixture.chunks.isPositionTicking(Mockito.anyLong())).thenReturn(false);
        fixture.menu.broadcastChanges();
        Assertions.assertTrue(fixture.menu.isPaired());
        Assertions.assertFalse(fixture.menu.getModel().aeConnected());
        Assertions.assertEquals(PlayerMessages.LinkedNetworkNotFound.text(), fixture.menu.getLinkError());

        Mockito.when(fixture.chunks.isPositionTicking(Mockito.anyLong())).thenReturn(true);
        fixture.menu.broadcastChanges();
        Assertions.assertTrue(fixture.menu.getModel().aeConnected());
        Mockito.verify(fixture.player.connection.connection, Mockito.times(3)).send(
                Mockito.any());
    }

    @Test
    void anotherDimensionDoesNotCountAsAUsableAccessPoint() {
        Fixture fixture = new Fixture(true, 0, true);
        Mockito.when(fixture.accessPoint.getLocation()).thenReturn(
                new DimensionalBlockPos(Mockito.mock(ServerLevel.class), Fixture.TARGET));
        fixture.menu.broadcastChanges();
        Assertions.assertFalse(fixture.menu.getModel().aeConnected());
        Assertions.assertEquals(PlayerMessages.OutOfRange.text(), fixture.menu.getLinkError());
    }

    @Test
    void disconnectedMaterialFailuresExplainTheReasonButSuccessfulLocalPlacementDoesNot() {
        Fixture fixture = new Fixture(false, 0, true);
        try (MockedStatic<PlacementService> placement = Mockito.mockStatic(
                PlacementService.class, Mockito.withSettings().mockMaker(MockMakers.INLINE))) {
            placement.when(() -> PlacementService.place(fixture.player, fixture.host)).thenReturn(
                    new PlacementService.Result(0, 0, 1, 0, ItemStack.EMPTY, 0));
            MenuTestSupport.action(fixture.menu, "execute", null);
            Mockito.verify(fixture.player).displayClientMessage(Component.translatable(
                    "message.ae2_batchcraft.component_placer.network_unavailable", PlayerMessages.DeviceNotPowered.text()), false);

            Mockito.clearInvocations(fixture.player);
            placement.when(() -> PlacementService.place(fixture.player, fixture.host)).thenReturn(
                    new PlacementService.Result(1, 0, 0, 0, ItemStack.EMPTY, 0));
            MenuTestSupport.action(fixture.menu, "execute", null);
            Mockito.verify(fixture.player).displayClientMessage(Component.translatable(
                    "message.ae2_batchcraft.component_placer.result", 1, 0, 0, 0), false);
            Mockito.verify(fixture.player, Mockito.times(1)).displayClientMessage(Mockito.any(), Mockito.eq(false));
        }
    }

    private static final class Fixture {
        private static final BlockPos TARGET = new BlockPos(1, 0, 0);
        private final ComponentPlacerItem item = ItemRegistry.COMPONENT_PLACER.get();
        private final ItemStack stack = new ItemStack(this.item);
        private final ServerPlayer player = Mockito.mock(
                ServerPlayer.class, Mockito.withSettings().mockMaker(MockMakers.INLINE));
        private final ServerChunkCache chunks = Mockito.mock(ServerChunkCache.class);
        private final WirelessAccessPointBlockEntity accessPoint = Mockito.mock(WirelessAccessPointBlockEntity.class);
        private final ComponentPlacerMenuHost host;
        private final ComponentPlacerMenu menu;

        private Fixture(boolean creative, double power, boolean paired) {
            ServerLevel level = Mockito.mock(ServerLevel.class);
            MinecraftServer server = Mockito.mock(MinecraftServer.class);
            IGrid grid = Mockito.mock(IGrid.class);
            Mockito.when(level.dimension()).thenReturn(Level.OVERWORLD);
            Mockito.when(level.getServer()).thenReturn(server);
            Mockito.when(server.getLevel(Level.OVERWORLD)).thenReturn(level);
            Mockito.when(level.getChunkSource()).thenReturn(this.chunks);
            Mockito.when(this.chunks.isPositionTicking(Mockito.anyLong())).thenReturn(true);
            Mockito.when(level.getBlockEntity(Fixture.TARGET)).thenReturn(this.accessPoint);
            Mockito.when(this.accessPoint.getGrid()).thenReturn(grid);
            Mockito.when(grid.getMachines(WirelessAccessPointBlockEntity.class)).thenReturn(Set.of(this.accessPoint));
            Mockito.when(this.accessPoint.getLocation()).thenReturn(new DimensionalBlockPos(level, Fixture.TARGET));
            Mockito.when(this.accessPoint.getRange()).thenReturn(16.0);
            Mockito.when(this.accessPoint.isActive()).thenReturn(true);
            Mockito.when(this.player.level()).thenReturn(level);
            Mockito.when(this.player.getCommandSenderWorld()).thenReturn(level);
            Mockito.when(this.player.isCreative()).thenReturn(creative);
            Mockito.when(this.player.getAbilities()).thenReturn(new Abilities());
            Mockito.when(this.player.getInventory()).thenReturn(new Inventory(this.player));
            MenuTestSupport.connect(this.player);
            if (paired) {
                WirelessTerminalItem.LINKABLE_HANDLER.link(this.stack, GlobalPos.of(Level.OVERWORLD, Fixture.TARGET));
            }
            this.item.injectAEPower(this.stack, power, Actionable.MODULATE);
            this.player.getInventory().setItem(0, this.stack);
            this.host = new ComponentPlacerMenuHost(this.player, 0, this.stack, (player, subMenu) -> {
            });
            this.menu = new ComponentPlacerMenu(1, this.player.getInventory(), this.host);
        }
    }
}
