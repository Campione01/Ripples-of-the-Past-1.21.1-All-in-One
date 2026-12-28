package rotp.addons.twoh.client.overwrite.placed;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.mojang.logging.LogUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.LevelChunk;
import rotp.addons.twoh.overwrite.block.ChunkLooks;
import rotp.addons.twoh.overwrite.block.ChunkLooks.Look;
import rotp.addons.twoh.overwrite.conversion.WholeBlock;
import rotp.addons.twoh.overwrite.conversion.WholeBlock.Part;

/**
 * What is drawn where {@link ChunkLooks} has a look: that block in the state of the one that stands there, joined to what is seen
 * beside it. It is worked out whenever the place is drawn, and only for drawing. On the thread of the level; uses nothing of a client.
 */
public final class DrawnCells {
    /** Blocks whose own code cannot do without standing there. */
    private static final Set<Block> UNABLE = ConcurrentHashMap.newKeySet();

    private DrawnCells() {}

    /**
     * Every cell of a chunk in which something else is drawn than what stands there. A door or a bed on a block of one cell has its
     * other half in the free cell where that belongs.
     *
     * @param lowest  the lowest height asked for
     * @param highest the highest one
     */
    public static List<Part> in(LevelChunk chunk, int lowest, int highest) {
        Level level = chunk.getLevel();
        ChunkPos here = chunk.getPos();
        ChunkLooks looks = ChunkLooks.in(chunk);
        var drawn = new ArrayList<Part>();
        looks.each(here, (pos, look) -> {
            if (pos.getY() < lowest || pos.getY() > highest) return;
            BlockState real = chunk.getBlockState(pos);
            if (look.isOn(real)) drawn.add(new Part(pos, joined(level, pos, dressed(real, look))));
        });
        for (LevelChunk near : withThoseBeside(chunk)) {
            ChunkLooks.in(near).each(near.getPos(), (pos, look) -> {
                Part half = WholeBlock.other(pos, look.shown());
                if (half == null || half.pos().getY() < lowest || half.pos().getY() > highest || !here.equals(new ChunkPos(half.pos()))
                        || looks.at(half.pos()) != null || !chunk.getBlockState(half.pos()).isAir()) return;
                BlockState real = near.getBlockState(pos);
                if (look.isOn(real)) drawn.add(WholeBlock.other(pos, dressed(real, look)));
            });
        }
        return drawn;
    }

    private static List<LevelChunk> withThoseBeside(LevelChunk chunk) {
        ChunkPos here = chunk.getPos();
        return Stream.concat(Stream.of(chunk), Direction.Plane.HORIZONTAL.stream()
                .map(side -> chunk.getLevel().getChunkSource().getChunkNow(here.x + side.getStepX(), here.z + side.getStepZ()))
                .filter(near -> near != null)).toList();
    }

    /** What is drawn in this cell while {@code real} is there: that itself where no look lies on it. */
    public static BlockState shown(Level level, BlockPos pos, BlockState real) {
        Look look = look(level, pos, real);
        return look == null ? real : joined(level, pos, dressed(real, look));
    }

    /** The same before it reaches for what is beside it. */
    static BlockState plain(Level level, BlockPos pos, BlockState real) {
        Look look = look(level, pos, real);
        return look == null ? real : dressed(real, look);
    }

    /** The look that lies on what stands here, or null. */
    @Nullable
    static Look look(Level level, BlockPos pos, BlockState real) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()));
        Look look = chunk == null ? null : ChunkLooks.in(chunk).at(pos);
        return look != null && look.isOn(real) ? look : null;
    }

    /** A lit furnace shows a lit one, an open door an open one. */
    private static BlockState dressed(BlockState real, Look look) {
        BlockState shown = look.shown();
        for (Property<?> property : real.getProperties()) {
            if (shown.hasProperty(property) && !ChunkLooks.isWay(property)) shown = ChunkLooks.with(shown, real, property);
        }
        return shown;
    }

    /** A fence reaches for what is drawn beside it. */
    private static BlockState joined(Level level, BlockPos pos, BlockState shown) {
        if (shown.getProperties().isEmpty()) return shown;
        return ask(shown, shown, () -> {
            var view = new DrawnView(level);
            BlockState joined = shown;
            for (Direction side : Direction.values()) {
                BlockPos beside = pos.relative(side);
                BlockState now = joined.updateShape(side, view.getBlockState(beside), view, pos, beside);
                // One that could not stay here has only its picture here.
                if (now.is(shown.getBlock())) joined = now;
            }
            return joined;
        });
    }

    /**
     * Asks a block something in a cell in which it does not stand. One that fails at that is asked nothing more: only its model is
     * drawn from then on.
     */
    static <T> T ask(BlockState shown, @Nullable T otherwise, Supplier<T> question) {
        if (UNABLE.contains(shown.getBlock())) return otherwise;
        try {
            return question.get();
        }
        catch (RuntimeException failure) {
            if (UNABLE.add(shown.getBlock())) {
                LogUtils.getLogger().error("Only the model of {} is drawn where another block looks like it",
                        BuiltInRegistries.BLOCK.getKey(shown.getBlock()), failure);
            }
            return otherwise;
        }
    }
}
