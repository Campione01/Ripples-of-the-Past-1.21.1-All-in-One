package rotp.addons.twoh.overwrite.past;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import rotp.addons.twoh.TwohConfig;
import rotp.addons.twoh.overwrite.conversion.ConversionService;
import rotp.addons.twoh.overwrite.past.PastCells.Cell;
import rotp.addons.twoh.overwrite.rewind.TwohRewindJournal;
import rotp.addons.twoh.overwrite.undo.Contents;
import rotp.core.api.history.SilentBlocks;
import rotp.core.api.overwrite.Refusal.Code;
import rotp.core.powersystem.standpower.entity.StandEntity;

/** The only way by which blocks come back out of a past, and by which they go again. Server thread. */
final class PastBlocks {
    /** So much of a body may reach into a cell without standing in it. */
    private static final double TOUCH = 1.0E-3;
    /** How far a chest is brought whose own place is taken. */
    private static final int ELSEWHERE_BLOCKS = 8;

    /**
     * @param back what was done the other way round: put in, it takes this back
     * @param elsewhere where those went whose own place was taken
     * @param taken how many places stay as they are, because somebody has built there since or stands in the way
     * @param loose how many could not hold what belongs there
     */
    record Put(PastCells back, Map<BlockPos, BlockPos> elsewhere, int taken, int loose) {
        int kept() {
            return taken + loose;
        }

        /** Where what belongs into this place has come to, or null when it has not come. */
        @Nullable
        BlockPos place(BlockPos own) {
            BlockPos place = elsewhere.getOrDefault(own, own);
            return back.has(place) ? place : null;
        }
    }

    /**
     * @param open the places that can get back what was there; a chest whose own is taken, when there is a free one near it
     * @param taken how many somebody has changed since
     */
    record Look(List<Cell> open, int taken) {}

    private PastBlocks() {}

    /** A door or a bed is one thing in two places. False for the second of them. */
    static boolean isWholeThing(BlockState state) {
        return state.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).filter(DoubleBlockHalf.UPPER::equals).isEmpty()
                && state.getOptionalValue(BlockStateProperties.BED_PART).filter(BedPart.HEAD::equals).isEmpty();
    }

    /** With the places beside it, since blocks hear of what changes next to them. */
    static boolean isReady(ServerLevel level, BlockPos pos) {
        return Direction.Plane.HORIZONTAL.stream().allMatch(side -> isLoaded(level, pos.relative(side)));
    }

    /** The game's own question says yes to a chunk that is still on its way, and reading it then waits for it. */
    static boolean isLoaded(ServerLevel level, BlockPos pos) {
        return chunk(level, pos) != null;
    }

    @Nullable
    private static LevelChunk chunk(ServerLevel level, BlockPos pos) {
        return level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
    }

    /**
     * Whether a new block fits here: into air or grass, and nobody is in the way.
     *
     * @param leaving somebody who will not be there any more
     */
    static boolean hasRoom(ServerLevel level, BlockPos pos, BlockState state, @Nullable Entity leaving) {
        if (!isReady(level, pos) || !level.getWorldBorder().isWithinBounds(pos) || ConversionService.holds(level, pos)) return false;
        BlockState now = level.getBlockState(pos);
        return now.canBeReplaced() && now.getFluidState().isEmpty() && !now.is(BlockTags.FIRE) && !isStoodIn(level, pos, state, leaving);
    }

    /** What {@link #restore} would find here. */
    static Look look(ServerLevel level, PastCells cells) throws PastRefusal {
        var open = new ArrayList<Cell>();
        int taken = 0;
        for (Cell cell : cells.cells()) {
            if (!isReady(level, cell.pos())) throw new PastRefusal(Code.OUT_OF_REACH);
            BlockState now = level.getBlockState(cell.pos());
            if (isThere(level, cell, now)) continue;
            if (isAsLeft(level, cell, now, contents(level, cell.pos())) || holdsThings(cell) && near(level, cell) != null) open.add(cell);
            else taken++;
        }
        return new Look(open, taken);
    }

    /**
     * Puts into each place what was there before, unless somebody has changed the place since it was left or stands in it.
     * Nothing drops, and nothing that comes runs what the game does when a hand places it.
     *
     * @param writer whose write it is, null for an undo
     */
    static Put put(ServerLevel level, PastCells cells, @Nullable UUID writer) {
        return put(level, cells, writer, false);
    }

    /** The same, but nobody stands in the way, see {@link #buried}, and what holds something goes elsewhere when its place is taken. */
    static Put restore(ServerLevel level, PastCells cells, @Nullable UUID writer) {
        return put(level, cells, writer, true);
    }

    private static Put put(ServerLevel level, PastCells cells, @Nullable UUID writer, boolean presses) {
        Map<BlockPos, Cell> done = new LinkedHashMap<>();
        List<Cell> homeless = new ArrayList<>();
        Map<BlockPos, BlockPos> elsewhere = new HashMap<>();
        int taken = 0;
        int loose = 0;
        for (Cell cell : cells.cells()) {
            BlockPos pos = cell.pos();
            if (!isReady(level, pos)) {
                taken++;
                continue;
            }
            BlockState now = level.getBlockState(pos);
            if (isThere(level, cell, now)) continue;
            Optional<CompoundTag> held = contents(level, pos);
            if (!isAsLeft(level, cell, now, held) || !presses && isStoodIn(level, pos, cell.before(), null)) {
                if (presses && holdsThings(cell)) homeless.add(cell);
                else taken++;
            } else if (!set(level, cell, now, held, done)) {
                loose++;
            }
        }
        for (Cell cell : homeless) {
            Cell moved = near(level, cell);
            if (moved == null || !set(level, moved, moved.after(), Optional.empty(), done)) taken++;
            else elsewhere.put(cell.pos(), moved.pos());
        }
        loose += takeOutLoose(level, done);
        done.keySet().forEach(pos -> {
            level.getBlockState(pos).updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
            TwohRewindJournal.recordBlock(level, pos, TwohConfig.value(TwohConfig.REWIND_JOURNAL_MAX_ENTRIES), writer);
        });
        SilentBlocks.wake(level, done.keySet());
        return new Put(new PastCells(cells.dimension(), List.copyOf(done.values())), elsewhere, taken, loose);
    }

    /** Puts one block in and notes the way back. When it cannot come, all is as it was. */
    private static boolean set(ServerLevel level, Cell cell, BlockState now, Optional<CompoundTag> held, Map<BlockPos, Cell> done) {
        if (!set(level, cell.pos(), cell.before(), cell.contents())) {
            set(level, cell.pos(), now, held);
            return false;
        }
        var left = contents(level, cell.pos()).filter(came -> Contents.count(came) != 0);
        done.put(cell.pos(), new Cell(cell.pos(), now, cell.before(), held, left, List.of()));
        return true;
    }

    static boolean isThere(ServerLevel level, Cell cell) {
        return isThere(level, cell, level.getBlockState(cell.pos()));
    }

    /** Whether the very block that was left here is still here, or the place still free, and nobody is in the way of what comes. */
    static boolean canGoBack(ServerLevel level, Cell cell) {
        BlockState now = level.getBlockState(cell.pos());
        return now.canBeReplaced() == cell.after().canBeReplaced() && !isThere(level, cell, now)
                && isAsLeft(level, cell, now, contents(level, cell.pos())) && !isStoodIn(level, cell.pos(), cell.before(), null);
    }

    /** Whether nothing has to be done. Of a block that is to go, it does not matter what grows in its place. */
    private static boolean isThere(ServerLevel level, Cell cell, BlockState now) {
        if (cell.before().isAir()) return now.canBeReplaced() && !now.is(cell.after().getBlock());
        if (now.is(BlockTags.DIRT) && cell.before().is(BlockTags.DIRT) && !cell.after().is(BlockTags.DIRT)) return true;
        return now == cell.before() && (cell.contents().isEmpty() || cell.contents().equals(contents(level, cell.pos())));
    }

    /** Grass grows over earth and dies again by itself, so one kind of soil is as good as another. A chest has to hold the same. */
    private static boolean isAsLeft(ServerLevel level, Cell cell, BlockState now, Optional<CompoundTag> held) {
        if (ConversionService.holds(level, cell.pos())) return false;
        boolean same = now.is(cell.after().getBlock()) || now.is(BlockTags.DIRT) && cell.after().is(BlockTags.DIRT);
        return same ? PastStores.holdSame(held, cell.left(), level.registryAccess()) : now.canBeReplaced();
    }

    private static boolean holdsThings(Cell cell) {
        return Contents.count(cell.contents().orElse(null)) != 0;
    }

    /** The same in the nearest free place, or null when there is none. */
    @Nullable
    private static Cell near(ServerLevel level, Cell cell) {
        BlockState state = cell.before().hasProperty(BlockStateProperties.WATERLOGGED)
                ? cell.before().setValue(BlockStateProperties.WATERLOGGED, false) : cell.before();
        for (BlockPos pos : BlockPos.withinManhattan(cell.pos(), ELSEWHERE_BLOCKS, ELSEWHERE_BLOCKS, ELSEWHERE_BLOCKS)) {
            if (!level.isOutsideBuildHeight(pos) && hasRoom(level, pos, state, null) && state.canSurvive(level, pos)) {
                return new Cell(pos, state, level.getBlockState(pos), cell.contents());
            }
        }
        return null;
    }

    /** Half a door, or a torch without its wall, cannot stay. What hangs on that goes with it. */
    private static int takeOutLoose(ServerLevel level, Map<BlockPos, Cell> done) {
        int gone = 0;
        for (boolean again = true; again;) {
            again = false;
            for (Cell cell : List.copyOf(done.values())) {
                BlockPos pos = cell.pos();
                BlockState state = level.getBlockState(pos);
                BlockState fitting = Block.updateFromNeighbourShapes(state, level, pos);
                if (state.isAir() || fitting == state && state.canSurvive(level, pos)) continue;
                if (fitting.isAir() || !fitting.canSurvive(level, pos)) {
                    set(level, pos, cell.before(), cell.contents());
                    done.remove(pos);
                    gone++;
                    again = true;
                } else {
                    SilentBlocks.set(level, pos, fitting);
                    done.put(pos, new Cell(pos, cell.before(), fitting, cell.contents(), cell.left(), List.of()));
                }
            }
        }
        return gone;
    }

    private static boolean set(ServerLevel level, BlockPos pos, BlockState state, Optional<CompoundTag> contents) {
        return (level.getBlockState(pos) == state || SilentBlocks.set(level, pos, state))
                && (contents.isEmpty() || SilentBlocks.loadBlockEntity(level, pos, contents.get()));
    }

    private static Optional<CompoundTag> contents(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = chunk(level, pos);
        return chunk == null ? Optional.empty() : Optional.ofNullable(chunk.getBlockEntityNbtForSaving(pos, level.registryAccess()));
    }

    /** Whoever stands in what has just come into these places. */
    static Set<LivingEntity> buried(ServerLevel level, PastCells came) {
        var buried = new LinkedHashSet<LivingEntity>();
        for (Cell cell : came.cells()) buried.addAll(standingIn(level, cell.pos(), cell.after(), null));
        return buried;
    }

    private static boolean isStoodIn(ServerLevel level, BlockPos pos, BlockState state, @Nullable Entity leaving) {
        return !standingIn(level, pos, state, leaving).isEmpty();
    }

    private static List<LivingEntity> standingIn(ServerLevel level, BlockPos pos, BlockState state, @Nullable Entity leaving) {
        VoxelShape shape = state.getCollisionShape(level, pos);
        return shape.isEmpty() ? List.of() : level.getEntitiesOfClass(LivingEntity.class, shape.bounds().move(pos).deflate(TOUCH),
                being -> being != leaving && being.isAlive() && !being.isSpectator() && !(being instanceof ArmorStand)
                        && !(being instanceof StandEntity));
    }
}
