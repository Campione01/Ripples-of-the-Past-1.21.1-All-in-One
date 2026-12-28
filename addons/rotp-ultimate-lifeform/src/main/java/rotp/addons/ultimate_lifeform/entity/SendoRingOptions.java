package rotp.addons.ultimate_lifeform.entity;

import rotp.addons.ultimate_lifeform.UltimateLifeformAddon;
import rotp.core.util.functions.MathUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * One spark of a Sendo ring with the axis its wave was sent along. The registered type stays its type, because that is
 * how its provider is found; the axis is only known on the client that draws the wave.
 */
public final class SendoRingOptions extends SimpleParticleType {
    private final Direction.Axis axis;

    public SendoRingOptions(Direction.Axis axis) {
        super(UltimateLifeformAddon.RAINBOW_SENDO.get().getOverrideLimiter());
        this.axis = axis;
    }

    @Override
    public SimpleParticleType getType() {
        return UltimateLifeformAddon.RAINBOW_SENDO.get();
    }

    public Direction.Axis axis() {
        return axis;
    }

    // 1.16 UltimateSendoHamonParticle.render: a spark is seen only where one of the two blocks that meet at its ring
    // has a face there, so a ring breaks off at a hole or an edge
    public static boolean isOnBlockFace(BlockGetter level, Direction.Axis axis, double x, double y, double z) {
        BlockPos beyond = new BlockPos(
                axis == Direction.Axis.X ? MathUtil.round(x) : Mth.floor(x),
                axis == Direction.Axis.Y ? MathUtil.round(y) : Mth.floor(y),
                axis == Direction.Axis.Z ? MathUtil.round(z) : Mth.floor(z));
        Direction back = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE);
        return hasFace(level, beyond, back) || hasFace(level, beyond.relative(back), back.getOpposite());
    }

    private static boolean hasFace(BlockGetter level, BlockPos pos, Direction side) {
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return !shape.isEmpty() && !shape.getFaceShape(side).isEmpty();
    }
}
