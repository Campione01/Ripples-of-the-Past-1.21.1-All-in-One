package com.cheaptrick.addon.net;

import com.cheaptrick.addon.CheapTrickAddon;
import com.cheaptrick.addon.data.CheapTrickData;
import com.cheaptrick.addon.logic.CheapTrickManager;
import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class CheapTrickNetwork {
    private CheapTrickNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("2");
        registrar.playToClient(CarrierPacket.TYPE, CarrierPacket.CODEC, (packet, context) -> ClientState.receive(packet));
        registrar.playToServer(LookPacket.TYPE, LookPacket.CODEC, (packet, context) -> {
            if (context.player() instanceof ServerPlayer player) {
                CheapTrickManager.chooseLook(player, packet.look());
            }
        });
    }

    public static void sendToAll(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendTo(player);
        }
    }

    public static void sendTo(ServerPlayer player) {
        if (player.connection != null && NetworkRegistry.hasChannel(player.connection, CarrierPacket.TYPE.id())) {
            CheapTrickData data = CheapTrickData.get(player.server);
            PacketDistributor.sendToPlayer(player, new CarrierPacket(data.getCarrier(), data.getLook()));
        }
    }

    /** Who carries it, and the look they picked (empty: the default). */
    public record CarrierPacket(@Nullable UUID carrier, Optional<ResourceLocation> look) implements CustomPacketPayload {
        public static final Type<CarrierPacket> TYPE = new Type<>(CheapTrickAddon.id("main"));
        public static final StreamCodec<FriendlyByteBuf, CarrierPacket> CODEC = StreamCodec.of(
                (buffer, packet) -> {
                    UUID id = packet.carrier();
                    buffer.writeBoolean(id != null);
                    if (id != null) {
                        buffer.writeUUID(id);
                        LookPacket.LOOK.encode(buffer, packet.look());
                    }
                },
                buffer -> buffer.readBoolean() ? new CarrierPacket(buffer.readUUID(), LookPacket.LOOK.decode(buffer))
                        : new CarrierPacket(null, Optional.empty()));

        @Override
        public Type<CarrierPacket> type() {
            return TYPE;
        }
    }

    /** The carrier's client asks for the look picked on its skins tab (empty: the default). */
    public record LookPacket(Optional<ResourceLocation> look) implements CustomPacketPayload {
        static final StreamCodec<ByteBuf, Optional<ResourceLocation>> LOOK = ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs::optional);
        public static final Type<LookPacket> TYPE = new Type<>(CheapTrickAddon.id("look"));
        public static final StreamCodec<ByteBuf, LookPacket> CODEC = LOOK.map(LookPacket::new, LookPacket::look);

        @Override
        public Type<LookPacket> type() {
            return TYPE;
        }
    }
}
