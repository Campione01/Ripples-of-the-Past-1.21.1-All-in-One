package rotp.addons.twoh.overwrite.conversion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import rotp.addons.twoh.StandProof;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Cell;
import rotp.addons.twoh.overwrite.conversion.ConversionLedger.Entry;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;
import rotp.addons.twoh.overwrite.conversion.portal.PortalForm;
import rotp.addons.twoh.overwrite.undo.PlacedBlocks;
import rotp.core.api.history.SilentBlocks;

/** The blocks of a being that is a block: where they have room, how they come into the world and how they leave it. */
final class VesselBlocks {
    static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final int SEARCH_RANGE = 8;

    private VesselBlocks() {}

    /**
     * The whole block in the cell of somebody's feet, a door with its upper half, a bed with its head; empty when it has no
     * room. Who stands on a path or a slab has his feet in the cell of that block, so then it is the one above.
     *
     * @param patch a small portal instead of one block of it
     */
    static List<Part> roomAt(ServerLevel level, BlockPos feet, BlockState block, boolean patch, Direction facing) {
        return roomAt(level, feet, block, patch, facing, null);
    }

    /** @param being the form somebody has who becomes this instead: his own block is not in the way */
    static List<Part> roomAt(ServerLevel level, BlockPos feet, BlockState block, boolean patch, Direction facing, @Nullable Entry being) {
        Predicate<Part> free = part -> free(level, part, being);
        List<Part> parts = room(level, feet, block, patch, facing, being, free);
        return parts.isEmpty() ? room(level, feet.above(), block, patch, facing, being, free) : parts;
    }

    /**
     * The whole block exactly here, for a being that is a thing by now. The cells of that thing are as free as they were
     * without it, but nobody else may stand in the way.
     */
    static List<Part> room(ServerLevel level, BlockPos pos, BlockState block, boolean patch, Direction facing, Entry being,
            @Nullable Entity body) {
        return room(level, pos, block, patch, facing, being, part -> free(level, part, being)
                && level.isUnobstructed(body, part.state().getCollisionShape(level, part.pos())
                        .move(part.pos().getX(), part.pos().getY(), part.pos().getZ())));
    }

    private static List<Part> room(ServerLevel level, BlockPos pos, BlockState block, boolean patch, Direction facing, @Nullable Entry being,
            Predicate<Part> free) {
        return layouts(pos, block, patch, facing).map(parts -> fitted(level, parts, being, free))
                .filter(parts -> !parts.isEmpty()).findFirst().orElse(List.of());
    }

    private static Stream<List<Part>> layouts(BlockPos pos, BlockState block, boolean patch, Direction facing) {
        PortalForm.Kind portal = PortalForm.Kind.of(block.getBlock());
        return portal == null ? PlacedBlocks.layouts(pos, block, facing) : new PortalForm(portal, patch).standing(pos, facing);
    }

    /** This whole block exactly as it stands, for a being that has no cell yet; empty when it has no room there or no hold. */
    static List<Part> room(ServerLevel level, List<Part> parts) {
        return fitted(level, parts, null, part -> free(level, part, null));
    }

    private static List<Part> fitted(ServerLevel level, List<Part> parts, @Nullable Entry being, Predicate<Part> free) {
        if (!parts.stream().allMatch(free)) return List.of();
        List<Part> fitted = parts.stream().map(part -> new Part(part.pos(),
                PlacedBlocks.fitting(part.state(), without(level, part.pos(), being)))).toList();
        Part foot = fitted.getFirst();
        return foot.state().canSurvive(level, foot.pos()) ? fitted : List.of();
    }

    /** As {@link #room}, else in the nearest cell around that has room for it. */
    static List<Part> nearestRoom(ServerLevel level, BlockPos pos, BlockState block, boolean patch, Direction facing, Entry being,
            @Nullable Entity body) {
        for (BlockPos near : BlockPos.withinManhattan(pos, SEARCH_RANGE, SEARCH_RANGE, SEARCH_RANGE)) {
            List<Part> parts = room(level, near.immutable(), block, patch, facing, being, body);
            if (!parts.isEmpty()) return parts;
        }
        return List.of();
    }

    private static boolean free(ServerLevel level, Part part, @Nullable Entry being) {
        BlockPos pos = part.pos();
        if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) return false;
        Entry other = ConversionLedger.get(level.getServer()).block(level, pos);
        if (other != null && other != being) return false;
        BlockState old = without(level, pos, being);
        return old.getBlock() != part.state().getBlock() && old.canBeReplaced() && !old.hasBlockEntity()
                && !StandProof.protects(new ItemStack(old.getBlock()));
    }

    /** What is in a cell once this being's thing is gone from it. */
    private static BlockState without(ServerLevel level, BlockPos pos, @Nullable Entry being) {
        BlockState now = level.getBlockState(pos);
        if (being == null || ConversionLedger.get(level.getServer()).block(level, pos) != being
                || !being.thing.equals(ConversionResult.block(now))) return now;
        return being.cells.stream().filter(cell -> cell.pos().equals(pos)).map(Cell::stood).findFirst().orElse(now);
    }

    /**
     * Writes all parts or none, without any reaction of the blocks.
     *
     * @param going the blocks these take the place of; they are back if nothing is written
     */
    static List<Cell> make(ServerLevel level, List<Part> parts, List<Cell> going) {
        List<BlockState> gone = going.stream().map(cell -> level.getBlockState(cell.pos())).toList();
        for (Cell cell : going.reversed()) SilentBlocks.set(level, cell.pos(), cell.stood());
        List<Cell> made = new ArrayList<>();
        boolean all = false;
        try {
            for (Part part : parts) {
                made.add(new Cell(part.pos(), level.getBlockState(part.pos())));
                if (!SilentBlocks.set(level, part.pos(), part.state())) return List.of();
            }
            all = true;
        }
        finally {
            if (!all) {
                for (Cell cell : made.reversed()) SilentBlocks.set(level, cell.pos(), cell.stood());
                for (int i = 0; i < gone.size(); i++) SilentBlocks.set(level, going.get(i).pos(), gone.get(i));
            }
        }
        made.forEach(cell -> otherHalf(level, cell, false));
        return made;
    }

    /** A tall plant gives way whole and is back whole. The half that no block came into is no cell of the record. */
    private static void otherHalf(ServerLevel level, Cell cell, boolean back) {
        BlockPos other = otherHalf(cell.pos(), cell.stood());
        if (other == null || !level.isLoaded(other)) return;
        BlockState half = cell.stood().cycle(BlockStateProperties.DOUBLE_BLOCK_HALF);
        BlockState none = half.getFluidState().createLegacyBlock();
        if (level.getBlockState(other) == (back ? none : half)) SilentBlocks.set(level, other, back ? half : none);
    }

    /** The cells of a block that was put here in the ordinary way, over whatever stood there. */
    static List<Cell> cells(ServerLevel level, BlockPos pos, BlockState block) {
        BlockPos other = otherHalf(pos, block);
        Cell first = new Cell(pos, AIR);
        return other != null && level.getBlockState(other).is(block.getBlock()) ? List.of(first, new Cell(other, AIR)) : List.of(first);
    }

    /** The other cell of a bed, a door or a tall plant; null for a block that stands alone. */
    @Nullable
    static BlockPos otherHalf(BlockPos pos, BlockState block) {
        if (block.getBlock() instanceof BedBlock) return pos.relative(BedBlock.getConnectedDirection(block));
        if (!block.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) return null;
        return block.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
    }

    /** The record has to hold the blocks by now: some change on the spot. */
    static void wake(ServerLevel level, List<Cell> cells) {
        PlacedBlocks.wake(level, cells.stream().collect(Collectors.toMap(Cell::pos, Cell::stood)));
    }

    static void wakeAround(ServerLevel level, List<Cell> cells) {
        SilentBlocks.wake(level, cells.stream().map(Cell::pos).toList());
    }

    /** Puts back what stood there before. */
    static void clear(ServerLevel level, List<Cell> cells) {
        for (Cell cell : cells.reversed()) SilentBlocks.set(level, cell.pos(), cell.stood());
        cells.forEach(cell -> otherHalf(level, cell, true));
        wakeAround(level, cells);
    }

    /**
     * The same for a block whose being goes on with it, as if it had never stood here. The store at its foot goes with it unseen;
     * the caller keeps hold of that. What stood here before is only back if the ground still bears it.
     */
    static void liftOff(ServerLevel level, List<Cell> cells) {
        Map<BlockPos, BlockState> before = new LinkedHashMap<>();
        for (Cell cell : cells.reversed()) {
            BlockPos pos = cell.pos();
            before.put(pos, level.getBlockState(pos));
            BlockState next = cell.stood().canSurvive(level, pos) ? cell.stood() : AIR;
            if (cell != cells.getFirst()) VesselContents.leave(level, pos, next);
            if (SilentBlocks.set(level, pos, next)) continue;
            // Something lies in it that the world only gives out in the open.
            VesselContents.leave(level, pos, next);
            level.setBlockAndUpdate(pos, next);
        }
        cells.forEach(cell -> otherHalf(level, cell, true));
        PlacedBlocks.wake(level, before);
        before.forEach((pos, block) -> tellFarther(level, pos, block));
    }

    /** A signal and how full something is are also read through the block beside it. */
    static void tellFarther(ServerLevel level, BlockPos pos, BlockState block) {
        if (block.isSignalSource()) {
            for (Direction side : Direction.values()) level.updateNeighborsAt(pos.relative(side), block.getBlock());
        }
        if (block.hasAnalogOutputSignal()) level.updateNeighbourForOutputSignal(pos, block.getBlock());
    }

    /** What the end of one cell leaves of the others: half a door or a bed does not stay behind. */
    static void clearRest(ServerLevel level, ConversionResult thing, List<Cell> cells) {
        for (Cell cell : cells) {
            if (level.isLoaded(cell.pos()) && thing.equals(ConversionResult.block(level.getBlockState(cell.pos())))) {
                SilentBlocks.set(level, cell.pos(), AIR);
            }
        }
        wakeAround(level, cells);
    }
}
