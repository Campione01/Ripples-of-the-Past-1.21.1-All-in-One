package rotp.addons.twoh.overwrite;

import java.util.List;
import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.CrosshairStatus;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.StateRow;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.addons.twoh.overwrite.conversion.body.Walkers;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * A server-selected object and the optional adjacent cell selected by the same ray.
 *
 * @param touched the Stand's fist has met it, or it has come of what he wrote there: it was near enough then, and from now
 *                on only where it is counts
 */
public record OverwriteTargetLock(ResourceKey<Level> dimension, OverwriteReach.Target selection,
                                  @Nullable BlockPos front, boolean touched) {
    public OverwriteTargetLock(ResourceKey<Level> dimension, OverwriteReach.Target selection, @Nullable BlockPos front) {
        this(dimension, selection, front, false);
    }

    /** Capture once at page opening. The page can display a hit outside reach. */
    public static @Nullable OverwriteTargetLock capture(ServerLevel level, Entity caster, @Nullable StandEntity stand) {
        if (caster.level() != level) {
            return null;
        }
        var selection = OverwriteReach.pick(level, caster, stand, 1.0F);
        return selection == null ? null : fromHit(level, selection);
    }

    public static OverwriteTargetLock fromHit(ServerLevel level, OverwriteReach.Target selection) {
        return lock(level, selection, false);
    }

    /** What the Stand's fist has met. */
    public static OverwriteTargetLock fromTouch(ServerLevel level, OverwriteReach.Target selection) {
        return lock(level, selection, true);
    }

    private static OverwriteTargetLock lock(ServerLevel level, OverwriteReach.Target selection, boolean touched) {
        // A walking block that has settled is still the being it is.
        LivingEntity being = selection.position() == null ? null : Walkers.settledAt(level, selection.position());
        if (being != null) {
            return new OverwriteTargetLock(level.dimension(), new OverwriteReach.Target(CrosshairKind.ENTITY,
                    BuiltInRegistries.ENTITY_TYPE.getKey(being.getType()), null, null, being.getUUID(), selection.hit(),
                    selection.distance()), null, touched);
        }
        BlockPos front = null;
        if (selection.position() != null && selection.face() != null) {
            BlockPos adjacent = selection.position().relative(selection.face());
            BlockState state = loadedState(level, adjacent);
            if (state != null && state.canBeReplaced()) {
                front = adjacent;
            }
        }
        return new OverwriteTargetLock(level.dimension(), selection, front, touched);
    }

    /** A thing he has just made, locked as if he aimed at it; null without the Stand that reaches for it. */
    public static @Nullable OverwriteTargetLock on(Entity thing, @Nullable StandEntity stand) {
        return stand == null ? null : new OverwriteTargetLock(thing.level().dimension(), new OverwriteReach.Target(
                CrosshairKind.ENTITY, BuiltInRegistries.ENTITY_TYPE.getKey(thing.getType()), null, null, thing.getUUID(),
                thing.position(), OverwriteReach.distance(stand.getBoundingBox(), thing.getBoundingBox())), null, true);
    }

    /** What stands in this cell now, locked as if he aimed at {@code face} of it; null when nothing does. */
    public static @Nullable OverwriteTargetLock on(ServerLevel level, BlockPos position, @Nullable Direction face,
            @Nullable StandEntity stand) {
        var state = loadedState(level, position);
        if (stand == null || state == null || state.isAir()) return null;
        boolean fluid = state.getBlock() instanceof LiquidBlock;
        return fromTouch(level, new OverwriteReach.Target(fluid ? CrosshairKind.FLUID : CrosshairKind.BLOCK,
                fluid ? BuiltInRegistries.FLUID.getKey(state.getFluidState().getType())
                        : BuiltInRegistries.BLOCK.getKey(state.getBlock()), position, face, null, Vec3.atCenterOf(position),
                OverwriteReach.distance(stand.getBoundingBox(), new AABB(position))));
    }

    public boolean initialHitInReach(double reachLimit) {
        return touched || selection.distance() <= reachLimit;
    }

    /** The other block that stands in the locked one's cell by now, locked as that one was; null when there is none. */
    public @Nullable OverwriteTargetLock turned(ServerLevel level, @Nullable StandEntity stand) {
        return selection.position() == null || !dimension.equals(level.dimension())
                || revalidate(level, stand, TargetKind.CROSSHAIR, Double.POSITIVE_INFINITY).present() ? null
                : on(level, selection.position(), selection.face(), stand);
    }

    /** Whether both mean the same entity or the same place, whatever has become of it since. */
    public boolean isSame(OverwriteTargetLock other) {
        return dimension.equals(other.dimension) && Objects.equals(selection.entity(), other.selection.entity())
                && Objects.equals(selection.position(), other.selection.position());
    }

    /** Resolve the selected identity against the current Stand reach. */
    public Resolution revalidate(ServerLevel level, @Nullable StandEntity stand, TargetKind kind, double reachLimit) {
        if (kind != TargetKind.CROSSHAIR && kind != TargetKind.CROSSHAIR_FRONT) {
            throw new IllegalArgumentException("Expected a crosshair target kind");
        }
        if (!dimension.equals(level.dimension())) {
            return lost();
        }

        if (kind == TargetKind.CROSSHAIR && selection.kind() == CrosshairKind.ENTITY) {
            Entity entity = level.getEntity(selection.entity());
            if (entity == null || !entity.isAlive() || entity.level() != level || !level.hasChunkAt(entity.blockPosition())
                    || !selection.type().equals(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()))) {
                return lost();
            }
            return measure(stand, level, reachLimit, entity.getBoundingBox(), null, null, entity);
        }

        BlockPos position = kind == TargetKind.CROSSHAIR_FRONT ? front : selection.position();
        BlockState state = position == null ? null : loadedState(level, position);
        if (state == null) {
            return lost();
        }
        boolean matches = switch (kind) {
            case CROSSHAIR_FRONT -> state.canBeReplaced();
            default -> selection.kind() == CrosshairKind.FLUID
                    ? selection.type().equals(BuiltInRegistries.FLUID.getKey(state.getFluidState().getType()))
                    : selection.type().equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        };
        if (!matches) {
            return lost();
        }
        return measure(stand, level, reachLimit, new AABB(position), position, state, null);
    }

    private static @Nullable BlockState loadedState(ServerLevel level, BlockPos position) {
        if (level.isOutsideBuildHeight(position)) {
            return null;
        }
        var chunk = level.getChunkSource().getChunkNow(position.getX() >> 4, position.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockState(position);
    }

    private Resolution measure(@Nullable StandEntity stand, ServerLevel level, double reachLimit, AABB target,
            @Nullable BlockPos position, @Nullable BlockState state, @Nullable Entity entity) {
        if (stand == null || stand.isRemoved() || stand.level() != level) {
            return new Resolution(Code.DISABLED, selection.distance(), position, state, entity);
        }
        double distance = OverwriteReach.distance(stand.getBoundingBox(), target);
        boolean reached = reachLimit == Double.POSITIVE_INFINITY || OverwriteReach.reaches(stand, target, reachLimit);
        return new Resolution(reached ? Code.OK : Code.OUT_OF_REACH, distance, position, state, entity);
    }

    private Resolution lost() {
        return new Resolution(Code.TARGET_LOST, selection.distance(), null, null, null);
    }

    public record Resolution(Code code, double distance, @Nullable BlockPos position,
                             @Nullable BlockState state, @Nullable Entity entity) {
        public boolean present() {
            return code != Code.TARGET_LOST;
        }

        public CrosshairStatus status(@Nullable Operation pending, List<StateRow> states) {
            return new CrosshairStatus(distance, present(), pending, states);
        }
    }
}
