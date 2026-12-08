package org.ae2bc.common.network;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.ae2bc.Ae2bcMod;
import org.ae2bc.client.Ae2bcClient;
import org.ae2bc.ioport.IoPortTransferPacket;
import org.ae2bc.part.general.provider_filter.Pp2mpProviderFilterPacket;
import org.ae2bc.placer.packet.ComponentPlacerClientPacket;
import org.ae2bc.placer.packet.ComponentPlacerServerPacket;

public final class Ae2bcNetwork {
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(Ae2bcMod.MOD_ID, "main"), () -> Ae2bcNetwork.VERSION,
            Ae2bcNetwork.VERSION::equals, Ae2bcNetwork.VERSION::equals);
    private static final String VERSION = "1";

    private Ae2bcNetwork() {
    }

    /* 限定消息方向，并在游戏线程处理菜单和物品状态。 */
    public static void register() {
        Ae2bcNetwork.CHANNEL.messageBuilder(ComponentPlacerClientPacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ComponentPlacerClientPacket::write).decoder(ComponentPlacerClientPacket::read)
                .consumerMainThread((packet, context) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> Ae2bcClient.handlePacket(packet::handleOnClient))).add();
        Ae2bcNetwork.CHANNEL.messageBuilder(Pp2mpProviderFilterPacket.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Pp2mpProviderFilterPacket::write).decoder(Pp2mpProviderFilterPacket::read)
                .consumerMainThread((packet, context) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> Ae2bcClient.handlePacket(packet::handleOnClient))).add();
        Ae2bcNetwork.CHANNEL.messageBuilder(IoPortTransferPacket.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(IoPortTransferPacket::write).decoder(IoPortTransferPacket::read)
                .consumerMainThread((packet, context) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        () -> () -> Ae2bcClient.handlePacket(packet::handleOnClient))).add();
        Ae2bcNetwork.CHANNEL.messageBuilder(ComponentPlacerServerPacket.class, 3, NetworkDirection.PLAY_TO_SERVER)
                .encoder(ComponentPlacerServerPacket::write).decoder(ComponentPlacerServerPacket::read)
                .consumerMainThread((packet, context) -> {
                    ServerPlayer player = context.get().getSender();
                    if (player != null) {
                        packet.handleOnServer(player);
                    }
                }).add();
    }

    public static void sendToPlayer(Player player, Object packet) {
        if (player instanceof ServerPlayer serverPlayer) {
            Ae2bcNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> serverPlayer), packet);
        }
    }
}
