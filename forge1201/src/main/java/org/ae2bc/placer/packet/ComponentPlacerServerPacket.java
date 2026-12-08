package org.ae2bc.placer.packet;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.ae2bc.placer.ComponentPlacerData;
import org.ae2bc.placer.ComponentPlacerItem;

public record ComponentPlacerServerPacket(boolean frequencyMode) {
    public static ComponentPlacerServerPacket read(FriendlyByteBuf buffer) {
        return new ComponentPlacerServerPacket(buffer.readBoolean());
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeBoolean(this.frequencyMode);
    }

    public void handleOnServer(ServerPlayer player) {
        ItemStack stack = ComponentPlacerItem.getHeldPlacer(player);
        if (!stack.isEmpty()) {
            ComponentPlacerData.frequencyMode(stack, this.frequencyMode);
            player.displayClientMessage(Component.translatable(this.frequencyMode
                    ? "message.ae2_batchcraft.component_placer.mode.frequency"
                    : "message.ae2_batchcraft.component_placer.mode.placement"
            ), true);
        }
    }
}
