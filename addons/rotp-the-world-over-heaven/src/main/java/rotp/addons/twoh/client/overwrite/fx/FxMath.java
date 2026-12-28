package rotp.addons.twoh.client.overwrite.fx;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import rotp.addons.twoh.client.WorldCastClip;

/**
 * Timing and geometry for the overwrite's charges, the Aura Armor's blows and the revive.
 * Sizes are in blocks; one model texel is a sixteenth.
 */
public final class FxMath {
    public static final float PX = 1F / 16F;

    public static final int AURA_BLOCKED_TICKS = 6;
    public static final int AURA_REDUCED_TICKS = 4;

    private FxMath() {}

    public static float clamp01(float x) {
        return x < 0 ? 0 : x > 1 ? 1 : x;
    }

    /**
     * How high the ground of a place lies in its block: a slab, a field or water he stands on, or the whole block he aimed at.
     * Soul sand, mud and snow look higher than they carry him.
     */
    public static double ground(BlockGetter level, BlockPos pos) {
        var block = level.getBlockState(pos);
        double fluid = level.getFluidState(pos.above()).isEmpty() ? level.getFluidState(pos).getOwnHeight() : 0;
        double solid = Math.max(block.getCollisionShape(level, pos).max(Direction.Axis.Y),
                block.getVisualShape(level, pos, CollisionContext.empty()).max(Direction.Axis.Y));
        return Math.min(1, Math.max(fluid, solid));
    }

    private static final double RINGS_BLOCKS = 32;

    /**
     * Whether the light of a charge at its target is seen. That of a spoken write goes by the eye that looks, Over Heaven's by
     * him who charges it.
     */
    public static boolean ringsInSight(boolean spoken, Vec3 eye, @Nullable Entity caster, Vec3 ring) {
        Vec3 from = spoken ? eye : caster != null ? caster.position() : null;
        return from != null && from.distanceToSqr(ring) <= RINGS_BLOCKS * RINGS_BLOCKS;
    }

    /**
     * Whether the light of a charge that came {@code age} ticks ago, {@code ticksLeft} before it is full, is dropped although
     * nobody told its end: a client can lose sight of him first.
     */
    public static boolean ringsLost(long age, boolean spoken, int ticksLeft) {
        return age < -40 || age > (spoken ? ticksLeft + WorldCastClip.LATE_TICKS : 1200);
    }

    /** How long a blow on the Aura Armor may still be renewed by the next one. */
    public static int auraTicks(boolean blocked) {
        return blocked ? AURA_BLOCKED_TICKS : AURA_REDUCED_TICKS;
    }

    /** How many cells of about {@code cell} blocks fit along an edge, 1 to 16. */
    public static int cellsAlong(float edge, float cell) {
        return Math.max(1, Math.min(16, (int) Math.ceil(edge / cell - 1e-4F)));
    }
}
