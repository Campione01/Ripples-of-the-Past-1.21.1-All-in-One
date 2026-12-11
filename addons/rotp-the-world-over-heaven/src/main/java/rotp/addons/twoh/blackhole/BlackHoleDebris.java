package rotp.addons.twoh.blackhole;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.core.init.ModDataAttachmentTypes;

/** Short-lived visual records. Only the caller's effective hole steps advance the simulation. */
final class BlackHoleDebris {
    static final int CAPACITY = 24;
    static final int LIFETIME = 32;
    private static final double MAX_SPEED = 1;
    private static final int MAX_SUBSTEPS = 4;
    // Matches the disc normal used by the black hole render.
    private static final double DISC_TILT = Math.toRadians(22);

    private final List<Piece> pieces = new ArrayList<>(CAPACITY);

    @Nullable Snapshot spawn(BlockPos origin, BlockState state, long generation, int localId, int age,
            Vec3 centre, float castYaw, int spin, long serverTick) {
        return spawn(origin, state, generation, localId, age, centre, castYaw, spin, serverTick, false);
    }

    @Nullable Snapshot spawn(BlockPos origin, BlockState state, long generation, int localId, int age,
            Vec3 centre, float castYaw, int spin, long serverTick, boolean frozen) {
        if (pieces.size() >= CAPACITY || !BlackHolePhysics.finite(centre) || !Float.isFinite(castYaw)) {
            return null;
        }
        Vec3 position = Vec3.atCenterOf(origin);
        int seed = seed(origin, generation, localId);
        float size = 0.35F + 0.2F * (seed & 255) / 255;
        Vec3 velocity = initialVelocity(position, centre, castYaw, spin, BlackHolePhysics.strength(age), seed);
        Piece piece = new Piece(generation, localId, origin.immutable(), state, serverTick, age,
                position, velocity, seed, size, frozen);
        pieces.add(piece);
        return piece.snapshot();
    }

    private static int seed(BlockPos origin, long generation, int localId) {
        int seed = Long.hashCode(origin.asLong() ^ generation) ^ (localId * 0x9E3779B9);
        seed = (seed ^ (seed >>> 16)) * 0x7FEB352D;
        seed = (seed ^ (seed >>> 15)) * 0x846CA68B;
        return seed ^ (seed >>> 16);
    }

    static Vec3 initialVelocity(Vec3 position, Vec3 centre, float yaw, int spin, double strength, int seed) {
        Vec3 radial = position.subtract(centre);
        double radians = Math.toRadians(yaw);
        Vec3 axis = new Vec3(Math.sin(radians) * Math.sin(DISC_TILT), Math.cos(DISC_TILT),
                -Math.cos(radians) * Math.sin(DISC_TILT));
        Vec3 tangent = axis.cross(radial).normalize();
        if (tangent.lengthSqr() == 0) {
            tangent = axis.cross(new Vec3(1, 0, 0)).normalize();
        }
        double circularSpeed = Math.sqrt(radial.length() * BlackHolePhysics.acceleration(radial, strength).length());
        double launchFraction = 0.35 + 0.30 * ((seed >>> 8) / 16777215.0);
        return BlackHolePhysics.clampLength(tangent.scale(circularSpeed * launchFraction * (spin < 0 ? -1 : 1)), MAX_SPEED);
    }

    List<Change> advance(ServerLevel level, Vec3 centre, double horizonRadius, int effectiveAge) {
        List<Change> changes = null;
        var timeStop = level.getData(ModDataAttachmentTypes.TIME_STOP.get());
        for (Iterator<Piece> iterator = pieces.iterator(); iterator.hasNext();) {
            Piece piece = iterator.next();
            if (effectiveAge <= piece.lastEffectiveAge) {
                continue;
            }
            piece.lastEffectiveAge = effectiveAge;
            BlockPos pos = BlockPos.containing(piece.position);
            boolean wasFrozen = piece.frozen;
            Termination termination;
            if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
                termination = Termination.UNLOADED;
            }
            else {
                piece.frozen = timeStop.isTimeStopped(new ChunkPos(pos));
                termination = piece.frozen ? null : piece.advance(level, centre, horizonRadius, effectiveAge);
            }
            if (termination != null || wasFrozen != piece.frozen) {
                if (changes == null) {
                    changes = new ArrayList<>();
                }
                changes.add(new Change(piece.snapshot(), termination));
            }
            if (termination != null) {
                iterator.remove();
            }
        }
        return changes == null ? List.of() : changes;
    }

    List<Snapshot> snapshot() {
        return pieces.stream().map(Piece::snapshot).toList();
    }

    int size() {
        return pieces.size();
    }

    void clear() {
        pieces.clear();
    }

    enum Termination { CAPTURED, COLLISION, EXPIRED, UNLOADED, BUDGET, INVALID }

    record Snapshot(long generation, int localId, BlockPos origin, BlockState state, long birthTick, int birthAge,
            int ttl, Vec3 position, Vec3 velocity, int seed, float size, int remaining, boolean frozen) {}

    record Change(Snapshot snapshot, @Nullable Termination termination) {
        boolean terminal() {
            return termination != null;
        }
    }

    private static final class Piece {
        private final long generation;
        private final int localId;
        private final BlockPos origin;
        private final BlockState state;
        private final long birthTick;
        private final int birthAge;
        private final int seed;
        private final float size;
        private Vec3 position;
        private Vec3 velocity;
        private int lastEffectiveAge;
        private int remaining = LIFETIME;
        private boolean frozen;

        private Piece(long generation, int localId, BlockPos origin, BlockState state, long birthTick, int birthAge,
                Vec3 position, Vec3 velocity, int seed, float size, boolean frozen) {
            this.generation = generation;
            this.localId = localId;
            this.origin = origin;
            this.state = state;
            this.birthTick = birthTick;
            this.birthAge = birthAge;
            this.position = position;
            this.velocity = velocity;
            this.seed = seed;
            this.size = size;
            this.frozen = frozen;
            lastEffectiveAge = birthAge;
        }

        private Snapshot snapshot() {
            return new Snapshot(generation, localId, origin, state, birthTick, birthAge, LIFETIME,
                    position, velocity, seed, size, remaining, frozen);
        }

        private @Nullable Termination advance(ServerLevel level, Vec3 centre, double horizonRadius, int effectiveAge) {
            if (!BlackHolePhysics.finite(position) || !BlackHolePhysics.finite(velocity)
                    || !BlackHolePhysics.finite(centre) || !Double.isFinite(horizonRadius) || horizonRadius < 0) {
                return Termination.INVALID;
            }
            int substeps = Math.max(1, (int) Math.ceil(MAX_SUBSTEPS
                    * Math.min(MAX_SPEED, velocity.length() + BlackHolePhysics.MAX_ACCELERATION)));
            double dt = 1.0 / substeps;
            double strength = BlackHolePhysics.strength(effectiveAge);
            remaining--;
            for (int i = 0; i < substeps; i++) {
                Vec3 towards = centre.subtract(position);
                double drag = 0.035 + 0.22 / (1 + towards.lengthSqr() * 0.25);
                velocity = BlackHolePhysics.clampLength(velocity.add(BlackHolePhysics.acceleration(towards, strength)
                        .scale(dt)).scale(Math.exp(-drag * dt)), MAX_SPEED);
                Vec3 step = velocity.scale(dt);
                double horizon = BlackHolePhysics.firstHorizon(position, step, centre, horizonRadius);
                var wall = BlackHolePhysics.firstBlock(level, AABB.ofSize(position, size, size, size),
                        step, Math.min(1, horizon));
                if (wall.fraction() <= horizon && wall.obstruction() != BlackHolePhysics.Obstruction.NONE) {
                    position = position.add(step.scale(wall.fraction()));
                    velocity = Vec3.ZERO;
                    return switch (wall.obstruction()) {
                        case BLOCK -> Termination.COLLISION;
                        case UNLOADED -> Termination.UNLOADED;
                        default -> Termination.BUDGET;
                    };
                }
                if (Double.isFinite(horizon)) {
                    position = position.add(step.scale(horizon));
                    return Termination.CAPTURED;
                }
                position = position.add(step);
            }
            return remaining == 0 ? Termination.EXPIRED : null;
        }
    }
}
