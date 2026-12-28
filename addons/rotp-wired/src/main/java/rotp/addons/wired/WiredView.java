package rotp.addons.wired;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import rotp.core.api.entity.TargetContacts;

/** Owner-only overhead view. The public Wired attachment separately describes the physical dish. */
public final class WiredView {
    public static final double WIDTH = 0.75;
    public static final double SCALE = WIDTH / WiredViewTerrain.SIZE;
    @ApiStatus.Internal
    public static final float MARKER_LIFT = 0.005F;
    private static final double RADIUS = WiredViewTerrain.SIZE / 2.0;
    private static final int REFRESH = 10;

    private WiredView() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(Packet.TYPE, Packet.CODEC,
                (packet, context) -> packet.accept(context.player()));
    }

    /** Stored on the owning player's nonpersistent WiredData, never on a global client singleton. */
    static final class Stream {
        long revision;
        long terrainRevision;
        long sampledAt;
        int receivedAt;
        @Nullable Frame frame;
    }

    public enum Kind { PLAYER, LIVING, ITEM, PROJECTILE, OTHER, LEFT_HOOK, RIGHT_HOOK }

    /** Positions relative to the exit avoid float cancellation near the world border. */
    public record Mark(Kind kind, float oldX, float oldZ, float x, float z, float width, float yaw) {
        static Mark of(Entity entity, Vec3 exit, Kind kind) {
            float yaw = entity instanceof LivingEntity living ? living.yBodyRot : entity.getYRot();
            return new Mark(kind, (float) (entity.xo - exit.x), (float) (entity.zo - exit.z),
                    (float) (entity.getX() - exit.x), (float) (entity.getZ() - exit.z), entity.getBbWidth(), yaw);
        }

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeEnum(kind);
            buffer.writeFloat(oldX);
            buffer.writeFloat(oldZ);
            buffer.writeFloat(x);
            buffer.writeFloat(z);
            buffer.writeFloat(width);
            buffer.writeFloat(yaw);
        }

        private static Mark read(RegistryFriendlyByteBuf buffer) {
            return new Mark(buffer.readEnum(Kind.class), buffer.readFloat(), buffer.readFloat(),
                    buffer.readFloat(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
        }
    }

    public record Frame(Vec3 surface, Vec3 exit, WiredViewTerrain terrain, List<Mark> marks) {}

    public static void tick(ServerPlayer player, Vec3 surface, Vec3 exit) {
        if (player.connection == null || !player.connection.hasChannel(Packet.TYPE)) return;
        WiredData data = WiredData.of(player);
        Stream stream = data.view;
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        Frame previous = stream.frame;
        boolean refresh = previous == null || !previous.surface.equals(surface)
                || previous.terrain.minX() != WiredViewTerrain.origin(exit.x)
                || previous.terrain.minZ() != WiredViewTerrain.origin(exit.z)
                || now - stream.sampledAt >= REFRESH || now < stream.sampledAt;
        long revision = ++stream.revision;
        if (refresh) {
            stream.sampledAt = now;
            stream.terrainRevision = revision;
        }
        WiredViewTerrain terrain = refresh ? WiredViewTerrain.capture(level, exit) : previous.terrain;
        Frame frame = new Frame(surface, exit, terrain, marks(player, data, exit));
        stream.frame = frame;
        PacketDistributor.sendToPlayer(player, new Packet(level.dimension().location(), player.getUUID(),
                player.getId(), revision, stream.terrainRevision, frame));
    }

    public static void clear(ServerPlayer player) {
        Stream stream = WiredData.of(player).view;
        if (stream.frame == null) return;
        stream.frame = null;
        if (player.connection != null && player.connection.hasChannel(Packet.TYPE)) {
            PacketDistributor.sendToPlayer(player, new Packet(player.level().dimension().location(), player.getUUID(),
                    player.getId(), ++stream.revision, 0, null));
        }
    }

    @Nullable
    public static WiredData tracked(LivingEntity user) {
        return user.hasData(WiredAddon.PORTAL.get()) ? WiredData.of(user) : null;
    }

    @Nullable
    public static Frame current(Player owner) {
        WiredData data = WiredData.of(owner);
        Stream stream = data.view;
        Frame frame = stream.frame;
        if (!owner.level().isClientSide() || !owner.isAlive() || !data.active() || frame == null
                || owner.tickCount - stream.receivedAt > REFRESH || !frame.surface.equals(data.surface())
                || data.exit() == null || frame.exit.distanceToSqr(data.exit()) > 0.01) return null;
        return frame;
    }

    private static List<Mark> marks(ServerPlayer owner, WiredData data, Vec3 exit) {
        List<Mark> marks = new ArrayList<>();
        // Send both hooks explicitly, even when the client does not track their remote entities.
        for (int slot = 0; slot < 2; slot++) {
            WiredHook hook = data.hook(slot);
            if (hook != null && hook.isAlive() && hook.remote()) {
                marks.add(Mark.of(hook, exit, slot == 0 ? Kind.LEFT_HOOK : Kind.RIGHT_HOOK));
            }
        }
        AABB box = new AABB(exit, exit).inflate(RADIUS, 32, RADIUS);
        for (Entity entity : owner.serverLevel().getEntities(owner, box, Entity::isAlive)) {
            if (entity instanceof WiredHook || Math.abs(entity.getX() - exit.x) > RADIUS
                    || Math.abs(entity.getZ() - exit.z) > RADIUS || !visible(owner, entity)) continue;
            Kind kind = entity instanceof Player ? Kind.PLAYER : entity instanceof LivingEntity ? Kind.LIVING
                    : entity instanceof ItemEntity ? Kind.ITEM : entity instanceof Projectile ? Kind.PROJECTILE : Kind.OTHER;
            marks.add(Mark.of(entity, exit, kind));
        }
        return List.copyOf(marks);
    }

    private static boolean visible(LivingEntity owner, Entity entity) {
        if (entity.isSpectator() || (owner instanceof Player player && entity.isInvisibleTo(player))) return false;
        if (!(entity.level() instanceof ServerLevel level)) return false;
        int x = entity.getBlockX();
        int z = entity.getBlockZ();
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        return chunk != null && entity.getBoundingBox().maxY >= chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) + 0.5;
    }

    /** Inverse of the water projection. Only the server resolves the physical target under the pointer. */
    @Nullable
    public static Vec3 aim(LivingEntity user, @Nullable Vec3 surface, @Nullable Vec3 exit) {
        return pick(user, surface, exit).target();
    }

    record Aim(boolean unavailable, @Nullable Vec3 target) {
        static final Aim MISS = new Aim(false, null);
        private static final Aim UNAVAILABLE = new Aim(true, null);
    }

    @Nullable
    private static Vec3 project(LivingEntity user, Vec3 surface, Vec3 exit, float lift) {
        Vec3 eye = user.getEyePosition();
        Vec3 look = user.getLookAngle();
        double plane = surface.y + lift;
        if (eye.y <= plane || look.y > -0.01) return null;
        double distance = (plane - eye.y) / look.y;
        if (!(distance >= 0 && distance <= 6)) return null;
        Vec3 hit = eye.add(look.scale(distance)).subtract(surface);
        if (Math.abs(hit.x) > WIDTH / 2 || Math.abs(hit.z) > WIDTH / 2) return null;
        return exit.add(hit.x / SCALE, 0, hit.z / SCALE);
    }

    static Aim pick(LivingEntity user, @Nullable Vec3 surface, @Nullable Vec3 exit) {
        if (surface == null || exit == null) return Aim.MISS;
        Vec3 point = project(user, surface, exit, WiredPlatterBlock.PROJECTION_LIFT);
        Vec3 marker = project(user, surface, exit, MARKER_LIFT);
        if (point == null && marker == null) return Aim.MISS;
        if (!(user.level() instanceof ServerLevel level)) return new Aim(false, point != null ? point : marker);
        if (marker != null) {
            Vec3 entity = selectEntity(level, user, marker);
            if (entity != null) return new Aim(false, entity);
        }
        if (point == null) return Aim.MISS;

        int x = Mth.floor(point.x);
        int z = Mth.floor(point.z);
        LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return Aim.UNAVAILABLE;
        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        return new Aim(false, new Vec3(point.x, y + 1, point.z));
    }

    @Nullable
    private static Vec3 selectEntity(ServerLevel level, LivingEntity user, Vec3 point) {
        Vec3 target = null;
        double best = Double.POSITIVE_INFINITY;
        AABB box = new AABB(point, point).inflate(0.45, 32, 0.45);
        WiredData data = tracked(user);
        for (Entity entity : TargetContacts.candidates(level, user, box, Entity::isAlive)) {
            Entity body = TargetContacts.owner(entity);
            if (!(body instanceof LivingEntity || entity instanceof ItemEntity)
                    || !body.isAlive() || body.getRootVehicle() == user.getRootVehicle()
                    || (entity != body || body.isMultipartEntity()) && !entity.isPickable()
                    || (data != null && data.session().isBait(body)) || !visible(user, entity)
                    || body != entity && (body.isSpectator() || user instanceof Player player && body.isInvisibleTo(player))) continue;
            Vec3 center = entity.getBoundingBox().getCenter();
            double dx = center.x - point.x;
            double dz = center.z - point.z;
            double error = dx * dx + dz * dz;
            double radius = entity.getBbWidth() * 0.5 + 0.45;
            if (error <= radius * radius && (target == null || error < best || (error == best && center.y > target.y))) {
                best = error;
                target = center;
            }
        }
        return target;
    }

    private record Packet(ResourceLocation dimension, UUID owner, int entityId, long revision,
            long terrainRevision, @Nullable Frame frame) implements CustomPacketPayload {
        static final Type<Packet> TYPE = new Type<>(WiredAddon.id("wired_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, Packet> CODEC =
                StreamCodec.ofMember(Packet::write, Packet::read);

        @Override
        public Type<Packet> type() { return TYPE; }

        private void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeResourceLocation(dimension);
            buffer.writeUUID(owner);
            buffer.writeVarInt(entityId);
            buffer.writeVarLong(revision);
            buffer.writeVarLong(terrainRevision);
            if (frame == null) return;
            buffer.writeVec3(frame.surface);
            buffer.writeVec3(frame.exit);
            if (revision == terrainRevision) frame.terrain.write(buffer);
            buffer.writeVarInt(frame.marks.size());
            for (Mark mark : frame.marks) mark.write(buffer);
        }

        private static Packet read(RegistryFriendlyByteBuf buffer) {
            ResourceLocation dimension = buffer.readResourceLocation();
            UUID owner = buffer.readUUID();
            int id = buffer.readVarInt();
            long revision = buffer.readVarLong();
            long base = buffer.readVarLong();
            if (base == 0) return new Packet(dimension, owner, id, revision, base, null);
            Vec3 surface = buffer.readVec3();
            Vec3 exit = buffer.readVec3();
            WiredViewTerrain terrain = revision == base ? WiredViewTerrain.read(buffer) : null;
            int count = buffer.readVarInt();
            // Each mark has an enum ordinal and six floats. Validate against the actual packet before allocation.
            if (count < 0 || count > buffer.readableBytes() / (1 + 6 * Float.BYTES)) {
                throw new IllegalArgumentException("Invalid Wired projection count");
            }
            List<Mark> marks = new ArrayList<>(count);
            for (int i = 0; i < count; i++) marks.add(Mark.read(buffer));
            return new Packet(dimension, owner, id, revision, base, new Frame(surface, exit, terrain, List.copyOf(marks)));
        }

        private void accept(Player player) {
            if (!player.level().isClientSide() || !dimension.equals(player.level().dimension().location())
                    || player.getId() != entityId || !owner.equals(player.getUUID())) return;
            Stream stream = WiredData.of(player).view;
            if (revision <= stream.revision) return;
            if (frame != null && revision != terrainRevision) {
                if (stream.frame == null || stream.terrainRevision != terrainRevision
                        || !frame.surface.equals(stream.frame.surface)) return;
                stream.frame = new Frame(frame.surface, frame.exit, stream.frame.terrain, frame.marks);
            } else {
                stream.frame = frame;
            }
            stream.revision = revision;
            stream.terrainRevision = terrainRevision;
            stream.receivedAt = player.tickCount;
        }
    }
}
