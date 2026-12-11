package rotp.addons.twoh.client.canonfx.rift;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Where a rift lies on the ground (CANON-FX.md 3.7): only on a flat top, a full solid face with no fluid on it and no
 * leaves, the same height under every corner of the crack. The client's own heightmap; NaN when the chunk is not here.
 */
@OnlyIn(Dist.CLIENT)
final class RiftGround {
    static final double LIFT = 1.0 / 200.0;

    private RiftGround() {}

    /** The top face's height at a column, or NaN. */
    static double top(ClientLevel level, double x, double z) {
        int ix = Mth.floor(x);
        int iz = Mth.floor(z);
        if (!level.getChunkSource().hasChunk(ix >> 4, iz >> 4)) {
            return Double.NaN;
        }
        int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, ix, iz);
        BlockPos pos = new BlockPos(ix, h - 1, iz);
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || !state.getFluidState().isEmpty() || state.is(BlockTags.LEAVES)
                || !state.isFaceSturdy(level, pos, Direction.UP)) {
            return Double.NaN;
        }
        if (!level.getBlockState(pos.above()).getFluidState().isEmpty()) {
            return Double.NaN;
        }
        return h;
    }

    /** A flat crack's height: the same top under its centre and its four corners, or NaN. */
    static double flat(ClientLevel level, double cx, double cz, float length, float width, int rot) {
        float hx = (rot % 2 == 0 ? length : width) * 0.5F - 0.05F;
        float hz = (rot % 2 == 0 ? width : length) * 0.5F - 0.05F;
        double y = top(level, cx, cz);
        if (Double.isNaN(y)) {
            return y;
        }
        double[][] corners = {{-hx, -hz}, {hx, -hz}, {hx, hz}, {-hx, hz}};
        for (double[] c : corners) {
            if (top(level, cx + c[0], cz + c[1]) != y) {
                return Double.NaN;
            }
        }
        return y + LIFT;
    }

    /** The ground under a shard: the top at its column, else none. */
    static double under(ClientLevel level, double x, double z) {
        return top(level, x, z);
    }
}
