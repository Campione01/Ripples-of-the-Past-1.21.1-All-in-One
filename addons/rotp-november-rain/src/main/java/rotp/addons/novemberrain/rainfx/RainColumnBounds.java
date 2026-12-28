package rotp.addons.novemberrain.rainfx;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import rotp.addons.novemberrain.NovemberRainZones;
import rotp.core.powersystem.standpower.entity.StandEntity;

/**
 * Where a drawn rain column starts and ends: from the Stand's underside right above it (the cone near the centre, the
 * plate around it, lowered under a roof as the gameplay zone is), down to the first surface, as vanilla's rain splashes
 * find it.
 */
public final class RainColumnBounds {
    /** What the rain lands on: water, a hot surface (vanilla's smoke rule), anything else, or nothing within reach. */
    public record Landing(double y, Kind kind) {
        public enum Kind {
            WATER,
            HOT,
            SOLID,
            NONE
        }
    }

    private static final double FILLED = 0.05D;

    private RainColumnBounds() {}

    /** The exact start of the rain at a point under the Stand, at rest. */
    public static double top(StandEntity stand, double x, double z) {
        return top(stand, x, z, -1.0D);
    }

    /** The exact start of the rain at a point under the Stand, with its body sunk as the light_rain clip has it. */
    public static double top(StandEntity stand, double x, double z, double sinkSeconds) {
        return Math.min(NovemberRainZones.top(stand, x, z), NovemberRainZones.undersideY(stand, x, z, sinkSeconds));
    }

    /** A one-block column's start: the top at the point of its footprint nearest the Stand's centre. */
    public static double columnTop(StandEntity stand, int blockX, int blockZ, double sinkSeconds) {
        return columnTop(stand, blockX, blockZ, blockX + 1.0D, blockZ + 1.0D, sinkSeconds);
    }

    /** A column's start over the footprint [x0, x1] x [z0, z1]: never inside the body, under its own cell's roof. */
    public static double columnTop(StandEntity stand, double x0, double z0, double x1, double z1, double sinkSeconds) {
        double x = Mth.clamp(stand.getX(), x0, x1);
        double z = Mth.clamp(stand.getZ(), z0, z1);
        // the point nearest the Stand can lie on the next cell's edge: the roof is the one over the centre, as the floor
        return Math.min(NovemberRainZones.top(stand, (x0 + x1) * 0.5D, (z0 + z1) * 0.5D),
                NovemberRainZones.undersideY(stand, x, z, sinkSeconds));
    }

    /**
     * The first surface below the top, scanning down to MAX_FALL below the Stand's feet: the higher of the collision
     * shape's top and the fluid's height in the first cell that has either. Null when a block fills the column's start.
     */
    @Nullable
    public static Landing floor(Level level, double x, double z, double top, double standY) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        double fx = x - Mth.floor(x);
        double fz = z - Mth.floor(z);
        int last = Mth.floor(standY - NovemberRainZones.MAX_FALL);
        for (int y = Mth.floor(top); y >= last; y--) {
            pos.set(x, y, z);
            BlockState state = level.getBlockState(pos);
            FluidState fluid = level.getFluidState(pos);
            double shapeTop = state.getCollisionShape(level, pos).max(Direction.Axis.Y, fz, fx);
            double fluidTop = fluid.isEmpty() ? Double.NEGATIVE_INFINITY : fluid.getHeight(level, pos);
            if (shapeTop == Double.NEGATIVE_INFINITY && fluidTop == Double.NEGATIVE_INFINITY) {
                continue;
            }
            double surface = y + Math.max(shapeTop, fluidTop);
            if (surface >= top - FILLED) {
                return null;
            }
            return new Landing(surface, kind(state, fluid));
        }
        return new Landing(standY - NovemberRainZones.MAX_FALL, Landing.Kind.NONE);
    }

    private static Landing.Kind kind(BlockState state, FluidState fluid) {
        if (fluid.is(FluidTags.LAVA) || state.is(Blocks.MAGMA_BLOCK) || CampfireBlock.isLitCampfire(state)) {
            return Landing.Kind.HOT;
        }
        return fluid.isEmpty() ? Landing.Kind.SOLID : Landing.Kind.WATER;
    }
}
