package rotp.addons.twoh.client.overwrite.placed;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ReferenceMap;
import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;

/** Puts {@link DrawnCells} into the copies of a chunk that are drawn from. The chunk itself never changes. */
public final class ChunkPaint {
    private ChunkPaint() {}

    /**
     * Paints the game's own copy of a whole chunk.
     *
     * @param sections the states of each section from the lowest up, null for one in which nothing stands; painted ones are replaced
     * @param entities by place
     * @return the block entities to draw with it
     */
    public static Map<BlockPos, BlockEntity> paint(LevelChunk chunk, List<PalettedContainer<BlockState>> sections,
            Map<BlockPos, BlockEntity> entities) {
        List<Part> drawn = DrawnCells.in(chunk, chunk.getMinBuildHeight(), chunk.getMaxBuildHeight() - 1);
        if (drawn.isEmpty()) return entities;
        drawn.stream().collect(Collectors.groupingBy(cell -> chunk.getSectionIndex(cell.pos().getY())))
                .forEach((section, cells) -> sections.set(section, painted(sections.get(section), cells)));
        var seen = new HashMap<>(entities);
        for (Part cell : drawn) {
            BlockEntity picture = LookEntities.make(chunk.getLevel(), cell);
            if (picture == null) seen.remove(cell.pos());
            else seen.put(cell.pos(), picture);
        }
        return seen;
    }

    /**
     * The states of a section with these cells in place of its own. The copy of a container does not do for that: when its palette
     * becomes too small, the one that it was copied from grows.
     *
     * @param states null for a section in which nothing stands
     */
    public static PalettedContainer<BlockState> painted(@Nullable PalettedContainerRO<BlockState> states, List<Part> cells) {
        var painted = new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, Blocks.AIR.defaultBlockState(),
                PalettedContainer.Strategy.SECTION_STATES);
        if (states != null) {
            for (int place = 0; place < LevelChunkSection.SECTION_SIZE; place++) {
                int x = place & 15;
                int y = place >> 8;
                int z = place >> 4 & 15;
                painted.getAndSetUnchecked(x, y, z, states.get(x, y, z));
            }
        }
        for (Part cell : cells) {
            BlockPos pos = cell.pos();
            painted.getAndSetUnchecked(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, cell.state());
        }
        return painted;
    }

    /**
     * The block entities to draw in a section as Sodium has them.
     *
     * @param entities by place in the section, height first, then z and x; null for none
     */
    public static Int2ReferenceMap<BlockEntity> painted(LevelChunk chunk, @Nullable Int2ReferenceMap<BlockEntity> entities, List<Part> cells) {
        var seen = entities == null ? new Int2ReferenceOpenHashMap<BlockEntity>() : new Int2ReferenceOpenHashMap<>(entities);
        for (Part cell : cells) {
            BlockPos pos = cell.pos();
            int place = (pos.getY() & 15) << 8 | (pos.getZ() & 15) << 4 | pos.getX() & 15;
            BlockEntity picture = LookEntities.make(chunk.getLevel(), cell);
            if (picture == null) seen.remove(place);
            else seen.put(place, picture);
        }
        return seen;
    }
}
