package com.cheaptrick.addon.net;

import com.cheaptrick.addon.CheapTrickAddon;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

public final class CheapTrickNetwork {
    private CheapTrickNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(CarrierPacket.TYPE, CarrierPacket.CODEC,
                (packet, context) -> ClientState.receive(packet.carrier()));
    }

    public static void sendToAll(MinecraftServer server, @Nullable UUID carrier) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendTo(player, carrier);
        }
    }

    public static void sendTo(ServerPlayer player, @Nullable UUID carrier) {
        if (player.connection != null && NetworkRegistry.hasChannel(player.connection, CarrierPacket.TYPE.id())) {
            PacketDistributor.sendToPlayer(player, new CarrierPacket(carrier));
        }
    }

    public record CarrierPacket(@Nullable UUID carrier) implements CustomPacketPayload {
        public static final Type<CarrierPacket> TYPE = new Type<>(CheapTrickAddon.id("main"));
        public static final StreamCodec<FriendlyByteBuf, CarrierPacket> CODEC = StreamCodec.of(
                (buffer, packet) -> {
                    UUID id = packet.carrier();
                    buffer.writeBoolean(id != null);
                    if (id != null) {
                        buffer.writeUUID(id);
                    }
                },
                buffer -> new CarrierPacket(buffer.readBoolean() ? buffer.readUUID() : null));

        @Override
        public Type<CarrierPacket> type() {
            return TYPE;
        }
    }
}
