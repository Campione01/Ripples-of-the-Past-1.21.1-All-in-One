package rotp.addons.twoh.net;

import java.util.Objects;
import java.util.UUID;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

/** The individual overwrite rate, before the core applies the surrounding time flow. */
public record IndividualTimePayload(int entityId, UUID identity, float nominalRate, boolean active, long expiresAt)
        implements CustomPacketPayload {
    public static final String NETWORK_VERSION = "1";
    public static final Type<IndividualTimePayload> TYPE =
            new Type<>(TheWorldOverHeavenAddon.id("individual_time_state"));
    public static final StreamCodec<FriendlyByteBuf, IndividualTimePayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> {
                buf.writeVarInt(payload.entityId());
                buf.writeUUID(payload.identity());
                buf.writeFloat(payload.nominalRate());
                buf.writeBoolean(payload.active());
                buf.writeVarLong(payload.expiresAt());
            },
            buf -> new IndividualTimePayload(buf.readVarInt(), buf.readUUID(), buf.readFloat(), buf.readBoolean(),
                    buf.readVarLong()));

    public IndividualTimePayload {
        Objects.requireNonNull(identity, "identity");
        if (entityId < 0 || !Float.isFinite(nominalRate) || nominalRate < 0.0F || nominalRate > 8.0F || expiresAt < 0L) {
            throw new IllegalArgumentException("Invalid individual time state");
        }
        if (!active && (nominalRate != 1.0F || expiresAt != 0L)) {
            throw new IllegalArgumentException("Cleared individual time state must have normal rate and no expiry");
        }
    }

    public static IndividualTimePayload active(int entityId, UUID identity, float nominalRate, long expiresAt) {
        return new IndividualTimePayload(entityId, identity, nominalRate, true, expiresAt);
    }

    public static IndividualTimePayload cleared(int entityId, UUID identity) {
        return new IndividualTimePayload(entityId, identity, 1.0F, false, 0L);
    }

    @Override
    public Type<IndividualTimePayload> type() {
        return TYPE;
    }
}
