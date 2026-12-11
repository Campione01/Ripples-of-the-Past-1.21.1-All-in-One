package rotp.addons.kingcrimson.network;

import java.util.UUID;

import rotp.addons.kingcrimson.KingCrimsonAddon;
import rotp.addons.kingcrimson.KingCrimsonConfig;
import rotp.addons.kingcrimson.state.KingCrimsonTemporalState;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record TemporalStateSyncPayload(
        int entityId,
        UUID entityUuid,
        int modeOrdinal,
        long startedAt,
        long expiresAt,
        boolean erasePaused,
        int eraseKindOrdinal,
        boolean swiftErase,
        long erasePresentationId,
        boolean suspensionsOn) implements CustomPacketPayload {
    public static final Type<TemporalStateSyncPayload> TYPE =
            new Type<>(KingCrimsonAddon.id("temporal_state_sync"));
    // The server's Temporary Cancel setting as it last told this client (KC's COMMON config is not synced); the file's
    // own until then.
    private static volatile Boolean toldSuspensionsOn;

    public static final StreamCodec<
            RegistryFriendlyByteBuf,
            TemporalStateSyncPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public TemporalStateSyncPayload decode(
                        RegistryFriendlyByteBuf buffer) {
                    return new TemporalStateSyncPayload(
                            buffer.readVarInt(),
                            buffer.readUUID(),
                            buffer.readVarInt(),
                            buffer.readVarLong(),
                            buffer.readVarLong(),
                            buffer.readBoolean(),
                            buffer.readVarInt(),
                            buffer.readBoolean(),
                            buffer.readVarLong(),
                            buffer.readBoolean());
                }

                @Override
                public void encode(
                        RegistryFriendlyByteBuf buffer,
                        TemporalStateSyncPayload payload) {
                    buffer.writeVarInt(payload.entityId());
                    buffer.writeUUID(payload.entityUuid());
                    buffer.writeVarInt(payload.modeOrdinal());
                    buffer.writeVarLong(payload.startedAt());
                    buffer.writeVarLong(payload.expiresAt());
                    buffer.writeBoolean(payload.erasePaused());
                    buffer.writeVarInt(payload.eraseKindOrdinal());
                    buffer.writeBoolean(payload.swiftErase());
                    buffer.writeVarLong(payload.erasePresentationId());
                    buffer.writeBoolean(payload.suspensionsOn());
                }
            };

    public static TemporalStateSyncPayload from(
            Player player, KingCrimsonTemporalState state) {
        return new TemporalStateSyncPayload(
                player.getId(),
                player.getUUID(),
                state.mode().ordinal(),
                state.startedAt(),
                state.expiresAt(),
                state.isErasePaused(),
                state.eraseKind().ordinal(),
                state.isSwiftErase(),
                state.erasePresentationId(),
                serverSuspensionsOn());
    }

    public static TemporalStateSyncPayload idle(Player player) {
        return new TemporalStateSyncPayload(player.getId(), player.getUUID(),
                KingCrimsonTemporalState.Mode.IDLE.ordinal(), -1L, -1L, false, 0, false, 0L, serverSuspensionsOn());
    }

    public static boolean suspensionsOnAsTold() {
        Boolean told = toldSuspensionsOn;
        return told != null ? told : serverSuspensionsOn();
    }

    public static void forgetToldSettings() {
        toldSuspensionsOn = null;
    }

    private static boolean serverSuspensionsOn() {
        return KingCrimsonConfig.timeEraseSuspensionSettings().maxSuspensions() > 0;
    }

    public static void handle(
            TemporalStateSyncPayload payload,
            IPayloadContext context) {
        toldSuspensionsOn = payload.suspensionsOn();
        Player localPlayer = context.player();
        Entity entity =
                localPlayer.level().getEntity(payload.entityId());
        if (entity instanceof Player player
                && player.getUUID().equals(payload.entityUuid())) {
            KingCrimsonAddon.temporalState(player)
                    .applyClientSnapshot(
                            payload.modeOrdinal(),
                            payload.startedAt(),
                            payload.expiresAt(),
                            payload.erasePaused(),
                            payload.eraseKindOrdinal(),
                            payload.swiftErase(),
                            payload.erasePresentationId());
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
