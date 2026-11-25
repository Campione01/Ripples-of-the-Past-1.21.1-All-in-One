package rotp.core.network.s2c;

import java.util.Arrays;

import rotp.core.PacketsRegister;
import rotp.core.api.creature.CreatureOutlines;
import rotp.core.client.creature.ClientTargetMarks;
import rotp.core.network.NetworkPayloadValidation;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Beings marked for this client's player alone (CreatureOutlines#markFor: Scout's spotted foes), by network id: outlined
 * in the colour through walls for the ticks.
 */
public record TrTargetMarksPacket(int[] entityIds, int ticks, int rgb) implements CustomPacketPayload {
    private static CustomPacketPayload.Type<TrTargetMarksPacket> type;

    public TrTargetMarksPacket {
        entityIds = entityIds.clone();
        NetworkPayloadValidation.requireOutboundCollectionSize(entityIds.length, CreatureOutlines.MAX_MARKS, "marked beings");
    }

    public static class Handler implements PacketsRegister.PacketCodecHandler<TrTargetMarksPacket> {
        public Handler(ResourceLocation packetId) {
            type = new CustomPacketPayload.Type<>(packetId);
        }

        @Override
        public Type<TrTargetMarksPacket> type() {
            return type;
        }

        @Override
        public StreamCodec<? super RegistryFriendlyByteBuf, TrTargetMarksPacket> reader() {
            return STREAM_CODEC;
        }

        public static final StreamCodec<RegistryFriendlyByteBuf, TrTargetMarksPacket> STREAM_CODEC = StreamCodec.ofMember(
                TrTargetMarksPacket::write, TrTargetMarksPacket::new);

        @Override
        public void handle(TrTargetMarksPacket payload, IPayloadContext context) {
            ClientTargetMarks.add(payload.entityIds, payload.ticks, payload.rgb);
        }
    }

    public TrTargetMarksPacket(RegistryFriendlyByteBuf buf) {
        this(readIds(buf), Math.max(0, Math.min(CreatureOutlines.MAX_MARK_TICKS, buf.readVarInt())), buf.readInt() & 0xFFFFFF);
    }

    private static int[] readIds(RegistryFriendlyByteBuf buf) {
        int count = NetworkPayloadValidation.requireCollectionSize(buf.readVarInt(), CreatureOutlines.MAX_MARKS, "marked beings");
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
        buf.writeVarInt(ticks);
        buf.writeInt(rgb);
    }

    public boolean marks(int entityId) {
        return Arrays.stream(entityIds).anyMatch(id -> id == entityId);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return type;
    }
}
