package rotp.addons.madeinheaven.network;

import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.madeinheaven.MadeInHeavenAddon;
import rotp.addons.madeinheaven.state.TimeAccelerationKind;
import rotp.addons.madeinheaven.state.TimeAccelerationMode;
import rotp.addons.madeinheaven.state.TimeAccelerationState;
import rotp.addons.madeinheaven.state.TimeAccelerationState.ClimbSnapshot;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TimeAccelerationStatePayload(
        @Nullable UUID ownerUuid,
        boolean active,
        int phase,
        TimeAccelerationMode mode,
        TimeAccelerationKind kind,
        boolean allLevels,
        int multiplierLimit,
        @Nullable ClimbSnapshot climb,
        long dayTicksPerTick) implements CustomPacketPayload {
    public static final Type<TimeAccelerationStatePayload> TYPE =
            new Type<>(MadeInHeavenAddon.id(
                    "time_acceleration_state"));
    public static final StreamCodec<
            RegistryFriendlyByteBuf,
            TimeAccelerationStatePayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public TimeAccelerationStatePayload decode(
                        RegistryFriendlyByteBuf buffer) {
                    UUID owner = buffer.readBoolean()
                            ? buffer.readUUID()
                            : null;
                    return new TimeAccelerationStatePayload(
                            owner,
                            buffer.readBoolean(),
                            buffer.readVarInt(),
                            TimeAccelerationMode.byId(
                                    buffer.readVarInt()),
                            TimeAccelerationKind.byId(
                                    buffer.readVarInt()),
                            buffer.readBoolean(),
                            buffer.readVarInt(),
                            buffer.readBoolean() ? new ClimbSnapshot(buffer.readUUID(), buffer.readFloat(),
                                    buffer.readFloat(), buffer.readFloat(), buffer.readBoolean(), buffer.readFloat())
                                    : null,
                            buffer.readVarLong());
                }

                @Override
                public void encode(
                        RegistryFriendlyByteBuf buffer,
                        TimeAccelerationStatePayload payload) {
                    buffer.writeBoolean(
                            payload.ownerUuid() != null);
                    if (payload.ownerUuid() != null) {
                        buffer.writeUUID(payload.ownerUuid());
                    }
                    buffer.writeBoolean(payload.active());
                    buffer.writeVarInt(payload.phase());
                    buffer.writeVarInt(payload.mode().ordinal());
                    buffer.writeVarInt(payload.kind().ordinal());
                    buffer.writeBoolean(payload.allLevels());
                    buffer.writeVarInt(payload.multiplierLimit());
                    ClimbSnapshot climb = payload.climb();
                    buffer.writeBoolean(climb != null);
                    if (climb != null) {
                        buffer.writeUUID(climb.session());
                        buffer.writeFloat(climb.progress());
                        buffer.writeFloat(climb.motionRate());
                        buffer.writeFloat(climb.skyRate());
                        buffer.writeBoolean(climb.thinkingActive());
                        buffer.writeFloat(climb.thoughtRate());
                    }
                    buffer.writeVarLong(payload.dayTicksPerTick());
                }
            };

    public static TimeAccelerationStatePayload from(
            TimeAccelerationState state) {
        return new TimeAccelerationStatePayload(
                state.ownerUuid(),
                state.active(),
                state.phase(),
                state.mode(),
                state.kind(),
                state.allLevels(),
                state.multiplierLimit(),
                state.climbSnapshot(),
                state.dayTicksPerTick());
    }

    public static void handle(
            TimeAccelerationStatePayload payload,
            IPayloadContext context) {
        TimeAccelerationState state = MadeInHeavenAddon.accelerationState(context.player().level());
        state.applyClientSnapshot(
                        payload.ownerUuid(),
                        payload.active(),
                        payload.phase(),
                        payload.mode(),
                        payload.kind(),
                        payload.allLevels(),
                        payload.multiplierLimit());
        state.applyClimbSnapshot(payload.climb());
        state.setClockRate(payload.dayTicksPerTick());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
