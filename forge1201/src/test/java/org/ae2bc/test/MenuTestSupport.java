package org.ae2bc.test;

import appeng.core.sync.packets.GuiDataSyncPacket;
import appeng.menu.AEBaseMenu;
import io.netty.buffer.Unpooled;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.jetbrains.annotations.Nullable;
import org.mockito.Mockito;

import java.lang.reflect.Field;

public final class MenuTestSupport {
    private MenuTestSupport() {
    }

    /* Forge SimpleChannel 直接访问底层连接，补齐菜单测试中的网络边界。 */
    public static Connection connect(ServerPlayer player) {
        Connection connection = Mockito.mock(Connection.class);
        player.connection = Mockito.mock(ServerGamePacketListenerImpl.class);
        try {
            Field field = ServerGamePacketListenerImpl.class.getDeclaredField("connection");
            field.setAccessible(true);
            field.set(player.connection, connection);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
        return connection;
    }

    /* 使用旧版 AE2 实际接收的菜单动作包，保留服务端参数校验。 */
    public static void action(AEBaseMenu menu, String name, @Nullable String json) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeVarInt(menu.containerId);
            buffer.writeUtf(name, 256);
            if (json != null) {
                buffer.writeUtf(json);
            }
            GuiDataSyncPacket packet = new GuiDataSyncPacket(buffer);
            try {
                menu.receiveClientAction(packet);
            } finally {
                packet.getData().release();
            }
        } finally {
            buffer.release();
        }
    }
}
