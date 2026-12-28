package rotp.addons.twoh.overwrite.conversion;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;

/**
 * The blocks of mods that stand in several cells without any property of the game that says so. Such a block goes when it is put
 * down alone, although its ground holds it: the cells it looks into are the rest of it, and each takes the state of the block
 * that looks into the same ones. The blocks are asked in a small scene of their own, never in a world. Both sides, any thread.
 */
final class ManyCells {
    /** Blocks that look farther or have more states than this are taken as they are. */
    private static final int MOST_CELLS = 64;
    private static final int MOST_STATES = 4096;
    /** The floor lies right under the block, or there is none and it holds itself. */
    private static final int[] FLOORS_Y = {-1, -MOST_CELLS};
    private static final Map<BlockState, List<Part>> KNOWN = new ConcurrentHashMap<>();

    private ManyCells() {}

    /** All its cells as seen from this one, which comes first at zero; only this one for a block that stands alone. */
    static List<Part> around(BlockState block) {
        List<Part> known = KNOWN.get(block);
        if (known == null) {
            known = find(block);
            KNOWN.put(block, known);
        }
        return known;
    }

    private static List<Part> find(BlockState block) {
        List<Part> alone = List.of(new Part(BlockPos.ZERO, block));
        if (block.isAir() || block.getBlock().getStateDefinition().getPossibleStates().size() > MOST_STATES) return alone;
        try {
            for (int floorY : FLOORS_Y) {
                List<Part> whole = find(block, floorY, false);
                if (whole == null) whole = find(block, floorY, true);
                if (whole != null) return whole;
            }
        }
        catch (RuntimeException | LinkageError failure) {
            // It wants more of a world than there is here. Whatever it does there it does as before.
            LogUtils.getLogger().debug("{} was not asked for its cells", block, failure);
        }
        return alone;
    }

    /** @param oneByOne for a block that goes at the first cell it misses, so that the next one shows only once that is filled */
    @Nullable
    private static List<Part> find(BlockState block, int floorY, boolean oneByOne) {
        Set<BlockPos> cells = missing(BlockPos.ZERO, block, floorY, null, oneByOne);
        if (cells.isEmpty() || cells.size() >= MOST_CELLS) return null;
        cells.add(BlockPos.ZERO);
        List<BlockState> states = new ArrayList<>(block.getBlock().getStateDefinition().getPossibleStates());
        states.sort(Comparator.comparingInt(state -> differences(block, state)));
        Map<BlockPos, BlockState> whole = new LinkedHashMap<>();
        whole.put(BlockPos.ZERO, block);
        for (BlockPos cell : cells.stream().filter(cell -> !cell.equals(BlockPos.ZERO)).sorted().toList()) {
            BlockState fits = states.stream().filter(state -> state != block && looksInto(cells, cell, state, floorY, oneByOne)).findFirst().orElse(null);
            if (fits == null) return null;
            whole.put(cell, fits);
        }
        BlockScene scene = new BlockScene(whole, floorY);
        for (BlockPos cell : whole.keySet()) {
            for (Direction side : Direction.values()) if (!scene.stays(cell, side)) return null;
        }
        return whole.entrySet().stream().map(part -> new Part(part.getKey(), part.getValue())).toList();
    }

    private static boolean looksInto(Set<BlockPos> cells, BlockPos cell, BlockState state, int floorY, boolean oneByOne) {
        Set<BlockPos> others = missing(cell, state, floorY, cells, oneByOne);
        others.add(cell);
        return others.equals(cells);
    }

    /**
     * The empty cells that this block looks into before it goes; none when it stays or its ground does not hold it.
     *
     * @param within looking no longer once it has looked beyond these; null for wherever it looks
     */
    private static Set<BlockPos> missing(BlockPos cell, BlockState block, int floorY, @Nullable Set<BlockPos> within, boolean oneByOne) {
        Map<BlockPos, BlockState> filled = new HashMap<>(Map.of(cell, block));
        BlockScene scene = new BlockScene(filled, floorY);
        Set<BlockPos> missing = new HashSet<>();
        if (!block.canSurvive(scene, cell)) return missing;
        while (askSides(cell, scene, within, missing) && oneByOne && missing.size() < MOST_CELLS) {
            for (BlockPos pos : missing) filled.put(pos, block);
        }
        return missing;
    }

    /** Whether there is a new one among the missing cells, and it is worth asking on. */
    private static boolean askSides(BlockPos cell, BlockScene scene, @Nullable Set<BlockPos> within, Set<BlockPos> missing) {
        int before = missing.size();
        for (Direction side : Direction.values()) {
            scene.lookedInto.clear();
            if (scene.stays(cell, side)) continue;
            // Many only look at the neighbour that they are told of.
            if (scene.lookedInto.isEmpty() && scene.at(cell.relative(side)).isAir()) scene.lookedInto.add(cell.relative(side));
            missing.addAll(scene.lookedInto);
            if (within != null && !within.containsAll(missing)) return false;
        }
        return missing.size() > before;
    }

    /** Its other cells look the same way it does, so a way counts more than anything else. */
    private static int differences(BlockState one, BlockState other) {
        return one.getProperties().stream().filter(property -> !one.getValue(property).equals(other.getValue(property)))
                .mapToInt(property -> Direction.class.isAssignableFrom(property.getValueClass()) ? 2 : 1).sum();
    }
}
