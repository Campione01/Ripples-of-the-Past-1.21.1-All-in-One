package rotp.core.network.s2c;

import java.util.Arrays;

import rotp.core.PacketsRegister;
import rotp.core.api.creature.CreatureOrders;
import rotp.core.client.creature.ClientCreatureSquad;
import rotp.core.network.NetworkPayloadValidation;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** This client's player's squad (CreatureSquads), by network id, sent whenever it changes; empty when he has none. */
public record TrCreatureSquadPacket(int[] entityIds) implements CustomPacketPayload {
    private static CustomPacketPayload.Type<TrCreatureSquadPacket> type;

    public TrCreatureSquadPacket {
        entityIds = entityIds.clone();
        NetworkPayloadValidation.requireOutboundCollectionSize(entityIds.length, CreatureOrders.MAX_CREATURES_PER_ORDER,
                "squad members");
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<TrCreatureSquadPacket> {
        public Handler(ResourceLocation packetId) {
            type = new CustomPacketPayload.Type<>(packetId);
        }

        @Override
        public Type<TrCreatureSquadPacket> type() {
            return type;
        }

        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, TrCreatureSquadPacket> reader() {
            return STREAM_CODEC;
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, TrCreatureSquadPacket> STREAM_CODEC = StreamCodec.ofMember(
                TrCreatureSquadPacket::write, TrCreatureSquadPacket::new);

        @Override
        public void handle(TrCreatureSquadPacket payload, IPayloadContext context) {
            ClientCreatureSquad.set(payload.entityIds);
        }
    }

    public TrCreatureSquadPacket(RegistryFriendlyByteBuf buf) {
        this(readIds(buf));
    }

    private static int[] readIds(RegistryFriendlyByteBuf buf) {
        int count = NetworkPayloadValidation.requireCollectionSize(buf.readVarInt(), CreatureOrders.MAX_CREATURES_PER_ORDER,
                "squad members");
        int[] ids = new int[count];
        for (int i = 0; i < count; i++) {
            ids[i] = buf.readVarInt();
        }
        return ids;
    }

    public void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(entityIds.length);
        for (int id : entityIds) {
            buf.writeVarInt(id);
        }
    }

    public boolean has(int entityId) {
        return Arrays.stream(entityIds).anyMatch(id -> id == entityId);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return type;
    }
}
