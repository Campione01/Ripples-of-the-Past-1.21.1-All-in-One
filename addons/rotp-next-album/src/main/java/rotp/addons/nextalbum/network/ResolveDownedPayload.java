package rotp.addons.nextalbum.network;

import java.util.UUID;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import rotp.addons.nextalbum.NextAlbumIds;
import rotp.addons.nextalbum.state.ResolveDowned;

/** The current Resolve state for a player in one dimension. */
public record ResolveDownedPayload(ResourceLocation dimension, UUID playerId, int entityId,
        boolean downed, long startedAt, int ticksLeft, int duration, int giveUpTicks,
        boolean lockSkills) implements CustomPacketPayload {
    public static final Type<ResolveDownedPayload> TYPE =
            new Type<>(NextAlbumIds.id("resolve_downed"));
    public static final StreamCodec<FriendlyByteBuf, ResolveDownedPayload> STREAM_CODEC =
            StreamCodec.ofMember(ResolveDownedPayload::write, ResolveDownedPayload::new);

    private ResolveDownedPayload(FriendlyByteBuf buffer) {
        this(buffer.readResourceLocation(), buffer.readUUID(), buffer.readVarInt(),
                buffer.readBoolean(), buffer.readVarLong(), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean());
    }

    private void write(FriendlyByteBuf buffer) {
        buffer.writeResourceLocation(dimension);
        buffer.writeUUID(playerId);
        buffer.writeVarInt(entityId);
        buffer.writeBoolean(downed);
        buffer.writeVarLong(startedAt);
        buffer.writeVarInt(ticksLeft);
        buffer.writeVarInt(duration);
        buffer.writeVarInt(giveUpTicks);
        buffer.writeBoolean(lockSkills);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.versioned("2").playToClient(
                TYPE, STREAM_CODEC, ResolveDownedPayload::handle);
        registrar.playToServer(
                ResolveDownedGiveUpPayload.TYPE,
                ResolveDownedGiveUpPayload.STREAM_CODEC,
                ResolveDownedGiveUpPayload::handle);
    }

    private static void handle(
            ResolveDownedPayload payload, IPayloadContext context) {
        Level level = context.player().level();
        if (level.dimension().location().equals(payload.dimension())) {
            ResolveDowned.acceptClientView(level, payload.entityId(), payload.playerId(),
                    payload.downed() ? new ResolveDowned.View(payload.startedAt(),
                            payload.ticksLeft(), payload.duration(), payload.giveUpTicks(),
                            payload.lockSkills()) : null);
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
