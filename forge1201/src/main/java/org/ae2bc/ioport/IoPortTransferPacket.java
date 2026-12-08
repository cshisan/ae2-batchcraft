package org.ae2bc.ioport;

import appeng.api.config.FullnessMode;
import appeng.api.config.OperationMode;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;

public record IoPortTransferPacket(
        int containerId, IoPortTransferData data,
        FullnessMode fullMode, OperationMode operationMode
) {
    public static IoPortTransferPacket read(FriendlyByteBuf buffer) {
        return new IoPortTransferPacket(buffer.readVarInt(), IoPortTransferData.read(buffer),
                buffer.readEnum(FullnessMode.class), buffer.readEnum(OperationMode.class));
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.containerId);
        this.data.write(buffer);
        buffer.writeEnum(this.fullMode);
        buffer.writeEnum(this.operationMode);
    }

    public void handleOnClient(Player player) {
        if (player.containerMenu.containerId == this.containerId
                && player.containerMenu instanceof Ae2bcIoPortMenu menu) {
            menu.applySnapshot(this);
        }
    }
}
