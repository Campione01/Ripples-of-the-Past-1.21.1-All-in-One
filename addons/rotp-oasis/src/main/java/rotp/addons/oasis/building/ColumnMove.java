package rotp.addons.oasis.building;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.BaseCoralWallFanBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.MultifaceBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TripWireHookBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;
import rotp.addons.oasis.OasisAddon;
import rotp.addons.oasis.OasisSpec;
import rotp.addons.oasis.ground.HardLand;
import rotp.addons.oasis.ground.SoftBlocks;
import rotp.addons.oasis.ground.SoftGround;
import rotp.core.api.stand.StandProofItems;
import rotp.core.api.world.FinishedChunks;
import rotp.core.subsystems.history.image.Sampler;
import rotp.core.util.mod.LogOnce;

/**
 * One column as it stands in the world now, and its two ways: a row down, and all of it back up. Each is worked out whole before
 * the first block is written, and written without any block dropping, reacting or telling its neighbours.
 */
final class ColumnMove {
    /** Whether the wearer may change a block. */
    @FunctionalInterface
    interface Permission {
        boolean mayChange(BlockPos pos, BlockState state);
    }

    private static final int REFUSED = -1;
    /** For a block that waited for its tick when the ground took it: how long was left is not kept. */
    private static final int LATE_TICKS = 2;
    /** Somebody whose feet are this little above a block stands on it. */
    private static final double STANDS_BLOCKS = 0.01;

    private final ServerLevel level;
    private final LevelChunk chunk;
    private final BlockPos base;
    private final Column column;
    private final int depth;
    private final BlockState[] cells;
    /** Which cells hold a block of the column. In the others there is nothing, or somebody has put something there. */
    private final boolean[] own;

    ColumnMove(ServerLevel level, LevelChunk chunk, BlockPos base, Column column) {
        this.level = level;
        this.chunk = chunk;
        this.base = base;
        this.column = column;
        this.depth = column.depth();
        this.cells = read(chunk, base, column.rows.length);
        this.own = new boolean[cells.length];
        for (int i = column.isHalfGone(depth) ? 1 : 0; i + depth < cells.length; i++) {
            BlockState due = column.rows[i + depth];
            // A block may have become another by itself or by a tool, or somebody has mended the wall: it stays part of it.
            own[i] = !due.isAir() && !cells[i].isAir() && !cells[i].hasBlockEntity()
                    && (cells[i].is(due.getBlock()) || !isNothing(cells[i]) && canMove(pos(i), cells[i]));
        }
    }

    static BlockState[] read(LevelChunk chunk, BlockPos base, int rows) {
        BlockState[] cells = new BlockState[rows];
        for (int i = 0; i < rows; i++) {
            cells[i] = chunk.getBlockState(base.above(i));
        }
        return cells;
    }

    /** What stands here on the ground; null if nothing does, or if all of it hangs from above. */
    @Nullable
    static Column measure(ServerLevel level, LevelChunk chunk, BlockPos base) {
        int top = Math.min(OasisSpec.BUILDING_HEIGHT_BLOCKS, level.getMaxBuildHeight() - base.getY());
        if (top <= 0 || chunk.getHeight(Heightmap.Types.WORLD_SURFACE, base.getX() & 15, base.getZ() & 15) < base.getY()) {
            return null;
        }
        BlockState[] cells = read(chunk, base, top);
        if (!level.isOutsideBuildHeight(base.getY() + top) && !chunk.getBlockState(base.above(top)).isAir()) {
            // It goes on out of the domain's reach, as the wall of a tower or the roof of a cave does. It would be torn.
            while (top > 0 && !cells[top - 1].isAir()) {
                top--;
            }
        }
        while (top > 0 && cells[top - 1].isAir()) {
            top--;
        }
        return top > 0 ? new Column(Arrays.copyOf(cells, top)) : null;
    }

    private BlockPos pos(int cell) {
        return base.above(cell);
    }

    private boolean canMove(BlockPos pos, BlockState state) {
        // A block that somebody has laid down liquefied is known by its place, and would be an ordinary one when it is back.
        return (SoftGround.isSoft(level, pos, state, HardLand.NONE) || isSoundDoor(pos, state)) && !state.is(Sampler.EXEMPT_BLOCKS)
                && !StandProofItems.isProtected(new ItemStack(state.getBlock())) && !isPushedOutSideways(state)
                && !SoftBlocks.isLaid(level, pos);
    }

    // As ground no door and no trapdoor is soft. As a part of a building it goes with the wall it is in.
    private boolean isSoundDoor(BlockPos pos, BlockState state) {
        return (state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS)) && state.getFluidState().isEmpty() && !state.hasBlockEntity()
                && state.getDestroySpeed(level, pos) >= 0;
    }

    // Its other half is in the next column, and that may stay where it is.
    private static boolean isPushedOutSideways(BlockState state) {
        return (state.getBlock() instanceof PistonHeadBlock || state.getBlock() instanceof PistonBaseBlock && state.getValue(PistonBaseBlock.EXTENDED))
                && state.getValue(BlockStateProperties.FACING).getAxis().isHorizontal();
    }

    /** What comes and goes by itself is in nobody's way. */
    private static boolean isNothing(BlockState state) {
        return state.isAir() || state.is(BlockTags.FIRE)
                || state.getBlock() instanceof LiquidBlock && !state.getFluidState().isSource()
                || state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == 1;
    }

    /** Whether somebody with the feet at this height stands on a block of the column. */
    boolean carries(double feetY) {
        int cell = Mth.floor(feetY - STANDS_BLOCKS) - base.getY();
        return cell >= 0 && cell < own.length && own[cell];
    }

    int rows() {
        return cells.length;
    }

    Column column() {
        return column;
    }

    /** The sides on which something in the column has its hold: a torch, a ladder, a lever. */
    Set<Direction> holds() {
        Set<Direction> sides = EnumSet.noneOf(Direction.class);
        for (int i = 0; i < cells.length; i++) {
            for (Direction side : own[i] ? holds(cells[i]) : List.<Direction>of()) {
                BlockPos beside = pos(i).relative(side);
                if (!FinishedChunks.isReady(level, beside) || !level.getBlockState(beside).isAir()) {
                    sides.add(side);
                }
            }
        }
        return sides;
    }

    private static List<Direction> holds(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CocoaBlock) {
            return List.of(state.getValue(CocoaBlock.FACING));
        }
        if (block instanceof WallTorchBlock || block instanceof RedstoneWallTorchBlock || block instanceof LadderBlock
                || block instanceof TripWireHookBlock || block instanceof BaseCoralWallFanBlock
                || block instanceof FaceAttachedHorizontalDirectionalBlock
                        && state.getValue(FaceAttachedHorizontalDirectionalBlock.FACE) == AttachFace.WALL) {
            return List.of(state.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite());
        }
        if (block instanceof AmethystClusterBlock) {
            Direction facing = state.getValue(AmethystClusterBlock.FACING);
            return facing.getAxis().isHorizontal() ? List.of(facing.getOpposite()) : List.of();
        }
        if (block instanceof VineBlock) {
            return Direction.Plane.HORIZONTAL.stream().filter(side -> state.getValue(VineBlock.getPropertyForFace(side))).toList();
        }
        return block instanceof MultifaceBlock ? Direction.Plane.HORIZONTAL.stream().filter(side -> MultifaceBlock.hasFace(state, side)).toList()
                : List.of();
    }

    // ---- down

    /** Whether there is something left of it to go down, and nothing in it has to stay where it is. */
    boolean canLower(Permission permission) {
        // A tall plant whose foot is in the ground, which nobody writes.
        if (depth == 0 && Column.areHalves(chunk.getBlockState(base.below()), cells[0])) {
            return false;
        }
        boolean any = false;
        for (int i = 0; i < cells.length; i++) {
            if (own[i] ? !canMove(pos(i), cells[i]) : !isNothing(cells[i])) {
                return false;
            }
            any |= own[i];
        }
        for (int i = 0; any && i < cells.length; i++) {
            any = !own[i] || permission.mayChange(pos(i), cells[i]);
        }
        return any;
    }

    /** One row down. @return how many blocks were written; 0 if one was refused, and then nothing has changed */
    int lower(long now) {
        // Half a door that stands on the ground goes to pieces as soon as anything stirs beside it.
        boolean wholeDoor = cells.length > 1 && own[0] && own[1] && Column.areHalves(cells[0], cells[1]);
        BlockState[] next = new BlockState[cells.length];
        for (int i = 0; i < cells.length; i++) {
            next[i] = i + 1 < cells.length && own[i + 1] && !(wholeDoor && i == 0) ? cells[i + 1] : own[i] ? Column.AIR : cells[i];
        }
        int written = write(next);
        if (written == REFUSED) {
            return 0;
        }
        column.lost = Column.with(column.lost, depth, !own[0] && !column.rows[depth].isAir());
        column.waiting = Column.with(column.waiting, depth, own[0] && chunk.getBlockTicks().hasScheduledTick(pos(0), cells[0].getBlock()));
        for (int i = 0; i < cells.length; i++) {
            if (own[i]) {
                column.rows[i + depth] = cells[i];
                takeTick(i, wholeDoor && i == 1 ? -1 : i - 1);
            }
        }
        column.moved(now, depth + 1);
        return written;
    }

    // ---- up

    /**
     * All of it back to where it was. What somebody has taken is not given again. What somebody has put there stays where it is,
     * and the block that belongs there drops.
     *
     * @param unsettled gets the places round which something may have lost its hold
     * @return how many blocks were written; 0 if one was refused, and then nothing has changed
     */
    int raise(long now, Collection<BlockPos> unsettled) {
        BlockState[] back = new BlockState[cells.length];
        boolean[] taken = new boolean[cells.length];
        boolean[] homeless = new boolean[cells.length];
        for (int row = 0; row < cells.length; row++) {
            back[row] = row < depth ? column.isLost(row) ? Column.AIR : column.rows[row] : own[row - depth] ? cells[row - depth] : Column.AIR;
            taken[row] = !own[row] && !isNothing(cells[row]);
            homeless[row] = taken[row] && !back[row].isAir();
        }
        joinHalves(back, taken, homeless);
        BlockState[] next = new BlockState[cells.length];
        for (int row = 0; row < cells.length; row++) {
            next[row] = taken[row] ? cells[row] : !back[row].isAir() && !homeless[row] ? back[row] : own[row] ? Column.AIR : cells[row];
        }
        int written = write(next);
        if (written == REFUSED) {
            return 0;
        }
        for (int i = cells.length - 1; i >= 0; i--) {
            if (own[i]) {
                takeTick(i, homeless[i + depth] ? -1 : i + depth);
            }
        }
        for (int row = 0; row < cells.length; row++) {
            if (homeless[row]) {
                drop(pos(row), back[row]);
            }
            else if (row < depth && column.waits(row) && !back[row].isAir()) {
                level.scheduleTick(pos(row), back[row].getBlock(), LATE_TICKS);
            }
            if (taken[row] || homeless[row] || back[row].isAir() && !column.rows[row].isAir()) {
                unsettled.add(pos(row));
            }
            if (row >= depth && own[row - depth]) {
                column.rows[row] = cells[row - depth];
            }
        }
        column.moved(now, 0);
        return written;
    }

    /**
     * Half a door is no door. The upper half went out of the world with the lower one, so it is there again with it, or neither
     * has a place.
     */
    private void joinHalves(BlockState[] back, boolean[] taken, boolean[] homeless) {
        for (int row = 0; row + 1 < back.length; row++) {
            boolean lower = !back[row].isAir() && !homeless[row];
            boolean upper = !back[row + 1].isAir() && !homeless[row + 1];
            if (!Column.areHalves(lower ? back[row] : column.rows[row], upper ? back[row + 1] : column.rows[row + 1]) || lower && upper) {
                continue;
            }
            if (lower || homeless[row]) {
                back[row + 1] = upper ? back[row + 1] : column.rows[row + 1];
                homeless[row] = homeless[row + 1] = !lower || taken[row + 1];
            }
            else {
                homeless[row + 1] |= upper;
            }
        }
    }

    /** As it drops when it is taken off whole: glass is glass, a door is one door. */
    private void drop(BlockPos pos, BlockState state) {
        ItemStack tool = new ItemStack(Items.NETHERITE_PICKAXE);
        tool.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
        for (ItemStack stack : Block.getDrops(state, level, pos, null, null, tool)) {
            Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), stack);
        }
    }

    // ---- both

    /** What a block waits for goes where it goes: a button comes out again, a clock goes on. @param to a cell; below 0 for nowhere */
    private void takeTick(int from, int to) {
        BlockPos pos = pos(from);
        Block block = cells[from].getBlock();
        if (!chunk.getBlockTicks().hasScheduledTick(pos, block) || !(chunk.getBlockTicks() instanceof LevelChunkTicks<Block> ticks)) {
            return;
        }
        ScheduledTick<Block> waiting = ticks.getAll().filter(tick -> tick.type() == block && tick.pos().equals(pos)).findFirst().orElse(null);
        if (waiting == null) {
            return;
        }
        ticks.removeIf(tick -> tick == waiting);
        if (to >= 0) {
            level.scheduleTick(pos(to), block, (int) Math.max(1, waiting.triggerTick() - level.getGameTime()), waiting.priority());
        }
    }

    /** All of them or none. */
    private int write(BlockState[] next) {
        int written = 0;
        for (int i = 0; i < next.length; i++) {
            if (next[i] == cells[i]) {
                continue;
            }
            if (!set(i, next[i])) {
                for (int done = i; done >= 0; done--) {
                    if (chunk.getBlockState(pos(done)) != cells[done]) {
                        set(done, cells[done]);
                    }
                }
                return REFUSED;
            }
            written++;
        }
        return written;
    }

    private boolean set(int cell, BlockState state) {
        try {
            if (SunkenBuildings.write(level, pos(cell), state)) {
                return true;
            }
            LogOnce.error(OasisAddon.LOGGER, state.getBlock(), "A column that sinks or rises stays as it is: {} was refused at {} in place of {}",
                    state, pos(cell), cells[cell]);
        }
        catch (RuntimeException e) {
            LogOnce.error(OasisAddon.LOGGER, state.getBlock(), "A column that sinks or rises stays as it is: {} broke as it was put at {}",
                    state, pos(cell), e);
        }
        return false;
    }
}
