package rotp.addons.twoh.overwrite;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.net.OverwriteWire.CrosshairKind;
import rotp.addons.twoh.net.OverwriteWire.CrosshairStatus;
import rotp.addons.twoh.net.OverwriteWire.Operation;
import rotp.addons.twoh.net.OverwriteWire.TargetKind;
import rotp.addons.twoh.overwrite.OverwriteAvailability.Code;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** A server-selected object and the optional adjacent cell selected by the same ray. */
public record OverwriteTargetLock(ResourceKey<Level> dimension, OverwriteReach.Target selection,
                                  @Nullable BlockPos front) {

    /** Capture once at page opening. The page can display a hit outside reach. */
    public static @Nullable OverwriteTargetLock capture(ServerLevel level, Entity caster, @Nullable StandEntity stand) {
        if (caster.level() != level) {
            return null;
        }
        var selection = OverwriteReach.pick(level, caster, stand, 1.0F);
        return selection == null ? null : fromHit(level, selection);
    }

    public static OverwriteTargetLock fromHit(ServerLevel level, OverwriteReach.Target selection) {
        BlockPos front = null;
        if (selection.position() != null && selection.face() != null) {
            BlockPos adjacent = selection.position().relative(selection.face());
            BlockState state = loadedState(level, adjacent);
            if (state != null && state.canBeReplaced()) {
                front = adjacent;
            }
        }
        return new OverwriteTargetLock(level.dimension(), selection, front);
    }

    public boolean initialHitInReach(double reachLimit) {
        return selection.distance() <= reachLimit;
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
        return new Resolution(distance <= reachLimit ? Code.OK : Code.OUT_OF_REACH, distance, position, state, entity);
    }

    private Resolution lost() {
        return new Resolution(Code.TARGET_LOST, selection.distance(), null, null, null);
    }

    public record Resolution(Code code, double distance, @Nullable BlockPos position,
                             @Nullable BlockState state, @Nullable Entity entity) {
        public boolean present() {
            return code != Code.TARGET_LOST;
        }

        public CrosshairStatus status(@Nullable Operation pending) {
            return new CrosshairStatus(distance, present(), pending);
        }
    }
}
