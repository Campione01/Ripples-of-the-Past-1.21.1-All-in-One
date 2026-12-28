package rotp.addons.twoh.client.overwrite.placed;

import java.util.ArrayDeque;
import java.util.stream.IntStream;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.lighting.LightEngine;
import rotp.addons.twoh.overwrite.block.ChunkLooks;

/**
 * The light in cells where a block that lets none through looks like one that does. All that is seen through a wall that looks like
 * glass would be black. It comes in from the cells around and goes on through all such cells that touch, but not out of them: the
 * light of the world stays what it is. On the thread of the level; uses nothing of a client.
 */
public final class LookLight {
    /** For a cell in which the light of the world is right. */
    public static final int NONE = -1;
    /** How far from a section the light is that its blocks are drawn in. */
    private static final int AROUND_BLOCKS = 2;
    /** By cell, as {@link #sky} and {@link #block} read it. Good until something can have changed. */
    private static final Long2IntOpenHashMap KNOWN = light();

    private LookLight() {}

    private static Long2IntOpenHashMap light() {
        var light = new Long2IntOpenHashMap();
        light.defaultReturnValue(NONE);
        return light;
    }

    /** Before each frame: blocks, looks and light only change between two of them. */
    public static void forget() {
        KNOWN.clear();
    }

    public static int sky(int light) {
        return light >> 4;
    }

    public static int block(int light) {
        return light & 15;
    }

    /** {@link #NONE} or what {@link #sky} and {@link #block} read. */
    public static int at(Level level, BlockPos pos) {
        int known = KNOWN.get(pos.asLong());
        if (known != NONE) return known;
        int loss = loss(level, pos);
        if (loss == NONE) return NONE;
        spread(level, pos.immutable(), loss);
        return KNOWN.get(pos.asLong());
    }

    /** All such cells of a chunk in a part of the world. */
    private static Long2IntMap in(LevelChunk chunk, BoundingBox part) {
        var light = light();
        ChunkLooks.in(chunk).each(chunk.getPos(), (pos, look) -> {
            int here = part.isInside(pos) ? at(chunk.getLevel(), pos) : NONE;
            if (here != NONE) light.put(pos.asLong(), here);
        });
        return light;
    }

    private static BoundingBox box(SectionPos section) {
        return new BoundingBox(section.minBlockX(), section.minBlockY(), section.minBlockZ(),
                section.maxBlockX(), section.maxBlockY(), section.maxBlockZ());
    }

    /** All such cells in the light of which the blocks of a section are drawn. */
    public static Long2IntMap around(Level level, SectionPos section) {
        var light = light();
        BoundingBox part = box(section).inflatedBy(AROUND_BLOCKS);
        for (int x = section.x() - 1; x <= section.x() + 1; x++) {
            for (int z = section.z() - 1; z <= section.z() + 1; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk != null) light.putAll(in(chunk, part));
            }
        }
        return light;
    }

    /**
     * Changes the light with which a section is drawn. The layers themselves are the world's and stay as they are.
     *
     * @param layers by {@link LightLayer#ordinal}; null for one that the level does not have
     */
    public static void shine(LevelChunk chunk, SectionPos section, DataLayer[] layers) {
        Long2IntMap light = in(chunk, box(section));
        if (light.isEmpty()) return;
        for (LightLayer layer : LightLayer.values()) {
            if (layers[layer.ordinal()] == null) continue;
            DataLayer own = layers[layer.ordinal()].copy();
            for (var cell : light.long2IntEntrySet()) {
                long pos = cell.getLongKey();
                own.set(BlockPos.getX(pos) & 15, BlockPos.getY(pos) & 15, BlockPos.getZ(pos) & 15,
                        layer == LightLayer.SKY ? sky(cell.getIntValue()) : block(cell.getIntValue()));
            }
            layers[layer.ordinal()] = own;
        }
    }

    /** How much light a cell takes away by its look, or {@link #NONE} if what stands there takes no more. */
    private static int loss(Level level, BlockPos pos) {
        BlockState real = level.getBlockState(pos);
        BlockState shown = DrawnCells.plain(level, pos, real);
        if (shown == real) return NONE;
        int own = real.getLightBlock(level, pos);
        int loss = DrawnCells.ask(shown, own, () -> shown.getLightBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
        return loss < own ? loss : NONE;
    }

    /** Lights this cell and all that hang together with it. */
    private static void spread(Level level, BlockPos start, int startLoss) {
        var losses = light();
        var open = new ArrayDeque<BlockPos>();
        losses.put(start.asLong(), startLoss);
        for (BlockPos cell = start; cell != null; cell = open.poll()) {
            for (Direction side : Direction.values()) {
                BlockPos beside = cell.relative(side);
                int loss = losses.containsKey(beside.asLong()) ? NONE : loss(level, beside);
                if (loss == NONE) continue;
                losses.put(beside.asLong(), loss);
                open.add(beside);
            }
        }
        Long2IntMap sky = lit(level, LightLayer.SKY, losses);
        Long2IntMap block = lit(level, LightLayer.BLOCK, losses);
        losses.keySet().forEach(cell -> KNOWN.put(cell, sky.get(cell) << 4 | block.get(cell)));
    }

    private static Long2IntMap lit(Level level, LightLayer layer, Long2IntMap losses) {
        var lit = light();
        LongArrayList[] byLight = IntStream.rangeClosed(0, LightEngine.MAX_LEVEL).mapToObj(light -> new LongArrayList())
                .toArray(LongArrayList[]::new);
        for (var cell : losses.long2IntEntrySet()) {
            BlockPos pos = BlockPos.of(cell.getLongKey());
            int light = level.getBrightness(layer, pos);
            for (Direction side : Direction.values()) {
                BlockPos beside = pos.relative(side);
                if (!losses.containsKey(beside.asLong())) {
                    light = Math.max(light, left(layer, side, level.getBrightness(layer, beside), cell.getIntValue()));
                }
            }
            lit.put(cell.getLongKey(), light);
            byLight[light].add(cell.getLongKey());
        }
        for (int light = LightEngine.MAX_LEVEL; light > 0; light--) {
            LongArrayList cells = byLight[light];
            // The light of the sky goes straight down undimmed: the list can grow while it is read.
            for (int i = 0; i < cells.size(); i++) {
                long cell = cells.getLong(i);
                if (lit.get(cell) != light) continue;
                for (Direction side : Direction.values()) {
                    long beside = BlockPos.offset(cell, side);
                    int loss = losses.get(beside);
                    int there = loss == NONE ? NONE : left(layer, side.getOpposite(), light, loss);
                    if (loss == NONE || there <= lit.get(beside)) continue;
                    lit.put(beside, there);
                    byLight[there].add(beside);
                }
            }
        }
        return lit;
    }

    /** @param from the side from which this light comes into a cell */
    private static int left(LightLayer layer, Direction from, int light, int loss) {
        return layer == LightLayer.SKY && from == Direction.UP && light == LightEngine.MAX_LEVEL && loss == 0 ? light
                : Math.max(0, light - Math.max(1, loss));
    }
}
