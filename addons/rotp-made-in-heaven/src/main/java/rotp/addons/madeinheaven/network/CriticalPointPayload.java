package rotp.addons.madeinheaven.network;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.state.UniverseClientState;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** The phase and timing of a critical crossing, on the server's tick clock. */
public record CriticalPointPayload(@Nullable UUID session, Phase phase, int phaseStartTick,
        int elapsedTicks, int durationTicks) implements CustomPacketPayload {
    public enum Phase {
        INACTIVE, COSMIC, WHITE
    }

    public static final CriticalPointPayload INACTIVE = new CriticalPointPayload(null, Phase.INACTIVE, 0, 0, 0);
    public static final Type<CriticalPointPayload> TYPE = new Type<>(MadeInHeavenAddon.id("critical_point"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CriticalPointPayload> STREAM_CODEC =
            StreamCodec.of(CriticalPointPayload::write, CriticalPointPayload::read);

    private static void write(RegistryFriendlyByteBuf buffer, CriticalPointPayload payload) {
        buffer.writeBoolean(payload.session != null);
        if (payload.session != null) {
            buffer.writeUUID(payload.session);
        }
        buffer.writeEnum(payload.phase);
        buffer.writeVarInt(payload.phaseStartTick);
        buffer.writeVarInt(payload.elapsedTicks);
        buffer.writeVarInt(payload.durationTicks);
    }

    private static CriticalPointPayload read(RegistryFriendlyByteBuf buffer) {
        UUID session = buffer.readBoolean() ? buffer.readUUID() : null;
        return new CriticalPointPayload(session, buffer.readEnum(Phase.class), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readVarInt());
    }

    public static void handle(CriticalPointPayload payload, IPayloadContext context) {
        UniverseClientState.applyCriticalPoint(payload);
    }

    @Override
    public Type<CriticalPointPayload> type() {
        return TYPE;
    }
}
