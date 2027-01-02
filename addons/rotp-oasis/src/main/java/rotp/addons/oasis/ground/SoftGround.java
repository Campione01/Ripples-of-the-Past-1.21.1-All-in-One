package rotp.addons.oasis.ground;

import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import rotp.addons.oasis.OasisAddon;
import rotp.core.api.world.FinishedChunks;

/**
 * Which blocks Oasis can soften, and what of them a box touches. Nothing here changes a block: soft ground is a rule for bodies.
 * All shapes are asked without an entity, so they are the blocks' own and not what a sunk body still feels of them.
 */
public final class SoftGround {
    public static final TagKey<Block> UNSOFTENABLE = TagKey.create(Registries.BLOCK, OasisAddon.id("unsoftenable"));
    /** Contact, not overlap. */
    private static final double SKIN = 1.0E-3;
    private static final int SLICES = 10;
    /** What stays of a floor with air below it. */
    static final double UNDERSIDE_BLOCKS = 1.0 / 16;

    private SoftGround() {}

    /** @param hard the ground its wearer may not change */
    public static boolean isSoft(BlockGetter level, BlockPos pos, BlockState state, Predicate<BlockPos> hard) {
        return !state.isAir()
                && pos.getY() > level.getMinBuildHeight()
                && state.getFluidState().isEmpty()
                && !state.hasBlockEntity()
                && state.getDestroySpeed(level, pos) >= 0
                && !state.is(UNSOFTENABLE)
                && !hard.test(pos);
    }

    /** Whether the box is in soft ground anywhere. Ground that is not there yet is not. */
    public static boolean touches(Level level, AABB box, Predicate<BlockPos> hard) {
        AABB inner = box.deflate(SKIN);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(inner.minX, inner.minY, inner.minZ),
                BlockPos.containing(inner.maxX, inner.maxY, inner.maxZ))) {
            if (!FinishedChunks.isReady(level, pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (!shape.isEmpty() && isSoft(level, pos, state, hard) && meets(shape, pos, inner)) {
                return true;
            }
        }
        return false;
    }

    /** How much of the box's height is in soft ground, 0 to 1. */
    public static double share(Level level, AABB box, Predicate<BlockPos> hard) {
        double slice = box.getYsize() / SLICES;
        int inside = 0;
        for (int i = 0; i < SLICES; i++) {
            double y = box.minY + slice * i;
            if (touches(level, new AABB(box.minX, y, box.minZ, box.maxX, y + slice, box.maxZ), hard)) {
                inside++;
            }
        }
        return (double) inside / SLICES;
    }

    /**
     * The top of the soft ground a body stands on or has sunk into.
     *
     * @param reachUp how far above the feet the surface may lie
     * @return NaN in the air, and where something that stays hard carries the body
     */
    public static double surface(Level level, AABB box, double reachUp, Predicate<BlockPos> hard) {
        double feet = box.minY;
        double best = Double.NaN;
        int minX = Mth.floor(box.minX + SKIN), maxX = Mth.floor(box.maxX - SKIN);
        int minZ = Mth.floor(box.minZ + SKIN), maxZ = Mth.floor(box.maxZ - SKIN);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = Mth.floor(feet + reachUp + SKIN); y >= Mth.floor(feet - 2 * SKIN) - 1; y--) {
                    pos.set(x, y, z);
                    if (!FinishedChunks.isReady(level, pos)) {
                        return Double.NaN;
                    }
                    BlockState state = level.getBlockState(pos);
                    VoxelShape shape = state.getCollisionShape(level, pos);
                    if (shape.isEmpty()) {
                        continue;
                    }
                    double top = y + shape.max(Direction.Axis.Y);
                    if (top > feet + reachUp + 2 * SKIN) {
                        continue;
                    }
                    if (top < feet - 2 * SKIN) {
                        break;
                    }
                    if (!isSoft(level, pos, state, hard)) {
                        return Double.NaN;
                    }
                    best = Double.isNaN(best) ? top : Math.max(best, top);
                    break;
                }
            }
        }
        return best;
    }

    /**
     * How low a thing that lies here can sink through soft ground alone: a floor with air below it keeps its underside, and
     * what stays hard stops it.
     *
     * @param depth how far it would go
     * @return the height, or NaN where nothing carries it or something that stays hard does
     */
    public static double restBelow(Level level, AABB box, double depth, Predicate<BlockPos> hard) {
        double lowest = box.minY - depth;
        double rest = Double.NaN;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = Mth.floor(box.minX + SKIN); x <= Mth.floor(box.maxX - SKIN); x++) {
            for (int z = Mth.floor(box.minZ + SKIN); z <= Mth.floor(box.maxZ - SKIN); z++) {
                double at = box.minY;
                boolean stopped = false;
                // One underside further than it goes: it might be the floor's own.
                for (int y = Mth.floor(box.minY - SKIN); !stopped && at > lowest - UNDERSIDE_BLOCKS; y--) {
                    pos.set(x, y, z);
                    if (!FinishedChunks.isReady(level, pos)) {
                        return Double.NaN;
                    }
                    BlockState state = level.getBlockState(pos);
                    double under = underside(state.getCollisionShape(level, pos), pos, box, at);
                    if (under == at) {
                        // Air below: what is left of this floor carries it.
                        at = at < box.minY ? at + UNDERSIDE_BLOCKS : at;
                        stopped = true;
                    }
                    else if (!isSoft(level, pos, state, hard)) {
                        if (at == box.minY) {
                            return Double.NaN;
                        }
                        stopped = true;
                    }
                    else {
                        at = under;
                    }
                }
                if (at < box.minY) {
                    rest = Double.isNaN(rest) ? Math.max(at, lowest) : Math.max(rest, Math.max(at, lowest));
                }
            }
        }
        return rest;
    }

    // How far down a block goes without a gap below a height in it, under this box; the height itself if there is nothing of it.
    private static double underside(VoxelShape shape, BlockPos pos, AABB box, double from) {
        double at = from;
        boolean lower = !shape.isEmpty();
        while (lower) {
            lower = false;
            for (AABB part : shape.toAabbs()) {
                AABB there = part.move(pos);
                if (there.minX < box.maxX - SKIN && there.maxX > box.minX + SKIN && there.minZ < box.maxZ - SKIN
                        && there.maxZ > box.minZ + SKIN && there.maxY > at - 2 * SKIN && there.minY < at - SKIN) {
                    at = there.minY;
                    lower = true;
                }
            }
        }
        return at;
    }

    /** The block that can be softened under somebody's feet or round them, or null where he has none. */
    @Nullable
    public static BlockState underFoot(Level level, LivingEntity body, Predicate<BlockPos> hard) {
        BlockPos feet = body.blockPosition();
        for (BlockPos pos : new BlockPos[] { feet, body.getOnPos(), feet.below() }) {
            if (FinishedChunks.isReady(level, pos)) {
                BlockState state = level.getBlockState(pos);
                if (!state.getCollisionShape(level, pos).isEmpty()) {
                    return isSoft(level, pos, state, hard) ? state : null;
                }
            }
        }
        return null;
    }

    private static boolean meets(VoxelShape shape, BlockPos pos, AABB box) {
        if (shape == Shapes.block()) {
            return true;
        }
        for (AABB part : shape.toAabbs()) {
            if (part.move(pos).intersects(box)) {
                return true;
            }
        }
        return false;
    }
}
