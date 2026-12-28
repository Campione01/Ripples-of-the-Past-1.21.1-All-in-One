package rotp.addons.twoh.net;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import rotp.addons.twoh.TheWorldOverHeavenAddon;

public final class ProjectileReleasePayloads {
    private static volatile Consumer<Fx> receiver = ignored -> {};

    private ProjectileReleasePayloads() {}

    public static void setFxReceiver(Consumer<Fx> sink) {
        receiver = Objects.requireNonNull(sink);
    }

    public static void receive(Fx fx) {
        receiver.accept(fx);
    }

    /** The server supplies the shooter, the held entities, the aim and all timing. */
    public record Request(boolean volley) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(TheWorldOverHeavenAddon.id("projectile_release"));
        public static final StreamCodec<FriendlyByteBuf, Request> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Request::volley, Request::new);

        @Override public Type<Request> type() { return TYPE; }
    }

    public enum Phase { HELD, RELEASED, CLEARED }

    /** @param yours whether a held one waits for a press of the player who is told; those that others hold look the same */
    public record Fx(ResourceLocation dimension, int entityId, UUID entityUuid, Vec3 origin, Vec3 velocity, Phase phase,
            boolean yours) implements CustomPacketPayload {
        public static final Type<Fx> TYPE = new Type<>(TheWorldOverHeavenAddon.id("projectile_release_fx"));
        public static final StreamCodec<FriendlyByteBuf, Fx> STREAM_CODEC = StreamCodec.of(
                (buf, fx) -> {
                    buf.writeResourceLocation(fx.dimension);
                    buf.writeVarInt(fx.entityId);
                    buf.writeUUID(fx.entityUuid);
                    buf.writeVec3(fx.origin);
                    buf.writeVec3(fx.velocity);
                    buf.writeEnum(fx.phase);
                    buf.writeBoolean(fx.yours);
                },
                buf -> new Fx(buf.readResourceLocation(), buf.readVarInt(), buf.readUUID(),
                        buf.readVec3(), buf.readVec3(), buf.readEnum(Phase.class), buf.readBoolean()));

        @Override public Type<Fx> type() { return TYPE; }
    }
}
