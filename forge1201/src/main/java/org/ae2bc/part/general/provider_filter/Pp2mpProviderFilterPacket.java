package org.ae2bc.part.general.provider_filter;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;

public record Pp2mpProviderFilterPacket(
        int containerId, int binding, boolean synced, Pp2mpProviderFilterConfig config
) {
    /* 资源身份、数量和权限作为同一份状态接收。 */
    public static Pp2mpProviderFilterPacket read(FriendlyByteBuf data) {
        int containerId = data.readVarInt();
        int binding = data.readInt();
        boolean synced = data.readBoolean();
        return new Pp2mpProviderFilterPacket(containerId, binding, synced, Pp2mpProviderFilterConfig.read(data));
    }

    public void write(FriendlyByteBuf data) {
        data.writeVarInt(this.containerId);
        data.writeInt(this.binding);
        data.writeBoolean(this.synced);
        this.config.write(data);
    }

    public void handleOnClient(Player player) {
        if (player.containerMenu instanceof Pp2mpProviderFilterMenu menu && menu.containerId == this.containerId) {
            menu.receive(this);
        }
    }
}
