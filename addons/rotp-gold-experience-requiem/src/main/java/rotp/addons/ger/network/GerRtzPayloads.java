package rotp.addons.ger.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import rotp.addons.ger.GoldExperienceRequiemAddon;
import rotp.addons.ger.client.GerRtzClientState;
import rotp.addons.ger.client.GerRtzWalkClient;
import rotp.addons.ger.state.GerPlayerState;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class GerRtzPayloads {
    public static final int MAX_TRAIL_ENTITIES = 256;
    public static final int MAX_TRAIL_POINTS = 120;

    private GerRtzPayloads() {}

    public static void register(
            RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("2");
        registrar.playToClient(
                RunningPayload.TYPE,
                RunningPayload.STREAM_CODEC,
                RunningPayload::handle);
        registrar.playToClient(
                StartPayload.TYPE,
                StartPayload.STREAM_CODEC,
                StartPayload::handle);
        registrar.playToClient(
                StopPayload.TYPE,
                StopPayload.STREAM_CODEC,
                StopPayload::handle);
    }

    /**
     * The mark that stands for a player, to that player alone.
     *
     * @param setAt game time; 0 for none, and then the other two are null
     */
    public record RunningPayload(
            UUID owner,
            long setAt,
            @Nullable ChunkPos center,
            @Nullable ResourceKey<Level> level)
            implements CustomPacketPayload {
        public static final Type<RunningPayload> TYPE =
                new Type<>(GoldExperienceRequiemAddon.id(
                        "rtz_running"));
        public static final StreamCodec<
                RegistryFriendlyByteBuf,
                RunningPayload> STREAM_CODEC =
                new StreamCodec<>() {
                    @Override
                    public RunningPayload decode(
                            RegistryFriendlyByteBuf buffer) {
                        UUID owner = buffer.readUUID();
                        long setAt = buffer.readVarLong();
                        return setAt > 0L
                                ? new RunningPayload(
                                        owner,
                                        setAt,
                                        buffer.readChunkPos(),
                                        buffer.readResourceKey(Registries.DIMENSION))
                                : new RunningPayload(owner, 0L, null, null);
                    }

                    @Override
                    public void encode(
                            RegistryFriendlyByteBuf buffer,
                            RunningPayload payload) {
                        buffer.writeUUID(payload.owner());
                        buffer.writeVarLong(payload.setAt());
                        if (payload.setAt() > 0L) {
                            buffer.writeChunkPos(payload.center());
                            buffer.writeResourceKey(payload.level());
                        }
                    }
                };

        public static RunningPayload of(UUID owner, GerPlayerState state) {
            return new RunningPayload(
                    owner,
                    state.returnToZeroSetAt(),
                    state.returnToZeroCenter(),
                    state.returnToZeroLevel());
        }

        private static void handle(
                RunningPayload payload,
                IPayloadContext context) {
            GerRtzClientState.syncRunning(context.player(), payload);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One place of a way, and how the body was turned there, in degrees. */
    public record GhostPose(Vec3 position, float yRot, float xRot) {
        private static final float DEGREES_PER_STEP = 360.0F / 256.0F;

        public static GhostPose of(Entity entity) {
            return new GhostPose(entity.position(), entity.getYRot(), entity.getXRot());
        }

        /** @param share 0 for this one, 1 for the other */
        public GhostPose towards(GhostPose other, float share) {
            return new GhostPose(
                    position.lerp(other.position, share),
                    Mth.rotLerp(share, yRot, other.yRot),
                    Mth.rotLerp(share, xRot, other.xRot));
        }

        /**
         * Where on a way whoever is led along it is. The server, their own client and whoever draws the way ask this one.
         *
         * @param way          at least one pose, see {@link GhostTrail#poses}
         * @param elapsedTicks since the start of the show
         */
        public static GhostPose along(List<GhostPose> way, int walkTicks, float elapsedTicks) {
            if (way.size() == 1 || elapsedTicks >= walkTicks) {
                return way.getLast();
            }
            float place = Math.max(elapsedTicks, 0.0F) * (way.size() - 1) / walkTicks;
            int step = Math.min((int) place, way.size() - 2);
            return way.get(step).towards(way.get(step + 1), place - step);
        }

        public static byte packAngle(float degrees) {
            return (byte) Math.round(Mth.wrapDegrees(degrees) / DEGREES_PER_STEP);
        }

        public static float unpackAngle(byte packed) {
            return packed * DEGREES_PER_STEP;
        }
    }

    /**
     * The way one opponent is led back.
     *
     * @param poses from where they stood at the press to where they stood at the mark, one step as long as the next: the
     *              body passes the pose {@code i} of {@code n} at {@code i * walkTicks / (n - 1)} ticks. A single one for whoever
     *              does not walk.
     */
    public record GhostTrail(
            int entityId, List<GhostPose> poses) {
        public GhostTrail {
            poses = List.copyOf(poses);
            if (poses.size() > MAX_TRAIL_POINTS) {
                throw new IllegalArgumentException(
                        "RTZ ghost trail exceeds donor bound");
            }
        }
    }

    /**
     * The show of a zero, to everybody in its level. Its largest is 256 ways of 120 poses, 14 bytes each: 430 KB, well under
     * the megabyte a packet may have.
     *
     * @param walkTicks how long the way back lasts from the start of the show
     */
    public record StartPayload(
            UUID owner,
            int sourceEntityId,
            int expandTicks,
            int keepTicks,
            int closeTicks,
            int fadeInTicks,
            int fadeOutTicks,
            int elapsedTicks,
            int mode,
            Vec3 center,
            int walkTicks,
            List<GhostTrail> trails)
            implements CustomPacketPayload {
        public static final Type<StartPayload> TYPE =
                new Type<>(GoldExperienceRequiemAddon.id(
                        "rtz_start"));
        public static final StreamCodec<
                RegistryFriendlyByteBuf,
                StartPayload> STREAM_CODEC =
                new StreamCodec<>() {
                    @Override
                    public StartPayload decode(
                            RegistryFriendlyByteBuf buffer) {
                        UUID owner = buffer.readUUID();
                        int sourceEntityId = buffer.readVarInt();
                        int expandTicks = buffer.readVarInt();
                        int keepTicks = buffer.readVarInt();
                        int closeTicks = buffer.readVarInt();
                        int fadeInTicks = buffer.readVarInt();
                        int fadeOutTicks = buffer.readVarInt();
                        int elapsedTicks = buffer.readVarInt();
                        int mode = buffer.readVarInt();
                        Vec3 center = new Vec3(
                                buffer.readDouble(),
                                buffer.readDouble(),
                                buffer.readDouble());
                        int walkTicks = buffer.readVarInt();
                        int trailCount = buffer.readVarInt();
                        if (trailCount < 0
                                || trailCount > MAX_TRAIL_ENTITIES) {
                            throw new IllegalArgumentException(
                                    "Invalid RTZ ghost trail count");
                        }
                        List<GhostTrail> trails =
                                new ArrayList<>(trailCount);
                        for (int trailIndex = 0;
                                trailIndex < trailCount;
                                trailIndex++) {
                            int entityId = buffer.readVarInt();
                            int pointCount = buffer.readVarInt();
                            if (pointCount < 0
                                    || pointCount
                                            > MAX_TRAIL_POINTS) {
                                throw new IllegalArgumentException(
                                        "Invalid RTZ ghost point count");
                            }
                            List<GhostPose> poses =
                                    new ArrayList<>(pointCount);
                            for (int pointIndex = 0;
                                    pointIndex < pointCount;
                                    pointIndex++) {
                                poses.add(new GhostPose(
                                        center.add(
                                                buffer.readFloat(),
                                                buffer.readFloat(),
                                                buffer.readFloat()),
                                        GhostPose.unpackAngle(buffer.readByte()),
                                        GhostPose.unpackAngle(buffer.readByte())));
                            }
                            trails.add(new GhostTrail(
                                    entityId, poses));
                        }
                        return new StartPayload(
                                owner,
                                sourceEntityId,
                                expandTicks,
                                keepTicks,
                                closeTicks,
                                fadeInTicks,
                                fadeOutTicks,
                                elapsedTicks,
                                mode,
                                center,
                                walkTicks,
                                trails);
                    }

                    @Override
                    public void encode(
                            RegistryFriendlyByteBuf buffer,
                            StartPayload payload) {
                        if (payload.trails().size()
                                > MAX_TRAIL_ENTITIES) {
                            throw new IllegalArgumentException(
                                    "RTZ ghost trail payload too large");
                        }
                        buffer.writeUUID(payload.owner());
                        buffer.writeVarInt(payload.sourceEntityId());
                        buffer.writeVarInt(payload.expandTicks());
                        buffer.writeVarInt(payload.keepTicks());
                        buffer.writeVarInt(payload.closeTicks());
                        buffer.writeVarInt(payload.fadeInTicks());
                        buffer.writeVarInt(payload.fadeOutTicks());
                        buffer.writeVarInt(payload.elapsedTicks());
                        buffer.writeVarInt(payload.mode());
                        buffer.writeDouble(payload.center().x);
                        buffer.writeDouble(payload.center().y);
                        buffer.writeDouble(payload.center().z);
                        buffer.writeVarInt(payload.walkTicks());
                        buffer.writeVarInt(payload.trails().size());
                        for (GhostTrail trail : payload.trails()) {
                            buffer.writeVarInt(trail.entityId());
                            buffer.writeVarInt(trail.poses().size());
                            for (GhostPose pose : trail.poses()) {
                                Vec3 fromCenter = pose.position().subtract(payload.center());
                                buffer.writeFloat((float) fromCenter.x);
                                buffer.writeFloat((float) fromCenter.y);
                                buffer.writeFloat((float) fromCenter.z);
                                buffer.writeByte(GhostPose.packAngle(pose.yRot()));
                                buffer.writeByte(GhostPose.packAngle(pose.xRot()));
                            }
                        }
                    }
                };

        public StartPayload {
            if (expandTicks < 0
                    || keepTicks < 1
                    || closeTicks < 0
                    || fadeInTicks < 0
                    || fadeOutTicks < 0
                    || elapsedTicks < 0
                    || walkTicks < 0
                    || mode < 0
                    || mode > 1) {
                throw new IllegalArgumentException(
                        "Invalid RTZ presentation timing");
            }
            trails = List.copyOf(trails);
        }

        private static void handle(
                StartPayload payload,
                IPayloadContext context) {
            GerRtzClientState.start(payload);
            GerRtzWalkClient.start(payload);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record StopPayload(UUID owner)
            implements CustomPacketPayload {
        public static final Type<StopPayload> TYPE =
                new Type<>(GoldExperienceRequiemAddon.id(
                        "rtz_stop"));
        public static final StreamCodec<
                RegistryFriendlyByteBuf,
                StopPayload> STREAM_CODEC =
                new StreamCodec<>() {
                    @Override
                    public StopPayload decode(
                            RegistryFriendlyByteBuf buffer) {
                        return new StopPayload(buffer.readUUID());
                    }

                    @Override
                    public void encode(
                            RegistryFriendlyByteBuf buffer,
                            StopPayload payload) {
                        buffer.writeUUID(payload.owner());
                    }
                };

        private static void handle(
                StopPayload payload,
                IPayloadContext context) {
            GerRtzClientState.stop(payload.owner());
            GerRtzWalkClient.stop(payload.owner());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
