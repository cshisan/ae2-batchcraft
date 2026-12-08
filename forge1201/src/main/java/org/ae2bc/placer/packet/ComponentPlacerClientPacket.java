package org.ae2bc.placer.packet;

import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import org.ae2bc.core.placer.DataModel;
import org.ae2bc.core.placer.SelectionStatus;
import org.ae2bc.placer.ComponentPlacerMenu;
import org.jetbrains.annotations.Nullable;

public record ComponentPlacerClientPacket(int containerId, Direction direction,
                                          DataModel model, boolean paired,
                                          @Nullable Component linkError) {
    public static ComponentPlacerClientPacket read(FriendlyByteBuf data) {
        return new ComponentPlacerClientPacket(data.readInt(), data.readEnum(Direction.class), new DataModel(
                data.readBoolean(), data.readShort(), data.readShort(),
                RangeAttrPacket.read(data), RangeAttrPacket.read(data),
                data.readEnum(SelectionStatus.class),
                data.readBoolean(), data.readBoolean(),
                data.readBoolean(), data.readBoolean()
        ), data.readBoolean(), data.readNullable(FriendlyByteBuf::readComponent));
    }

    public void write(FriendlyByteBuf data) {
        data.writeInt(this.containerId);
        data.writeEnum(this.direction);
        data.writeBoolean(this.model.frequencyMode());
        data.writeShort(this.model.frequency());
        data.writeShort(this.model.unitId());
        RangeAttrPacket.write(data, this.model.pos1());
        RangeAttrPacket.write(data, this.model.pos2());
        data.writeEnum(this.model.selection());
        data.writeBoolean(this.model.hasCable());
        data.writeBoolean(this.model.hasPart());
        data.writeBoolean(this.model.hasSelection());
        data.writeBoolean(this.model.aeConnected());
        data.writeBoolean(this.paired);
        data.writeNullable(this.linkError, FriendlyByteBuf::writeComponent);
    }

    public void handleOnClient(Player player) {
        AbstractContainerMenu currentMenu = player.containerMenu;
        if (currentMenu instanceof ComponentPlacerMenu menu && currentMenu.containerId == this.containerId) {
            menu.change(this.direction, this.model, this.paired, this.linkError);
        }
    }
}
