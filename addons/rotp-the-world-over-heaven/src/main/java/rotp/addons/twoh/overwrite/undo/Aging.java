package rotp.addons.twoh.overwrite.undo;

import java.util.Set;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ConcretePowderBlock;
import net.minecraft.world.level.block.NyliumBlock;
import net.minecraft.world.level.block.WeatheringCopper;

/**
 * What blocks turn into with nobody near: grass dies and spreads, a field dries out, coral dies, copper weathers, lava and
 * water harden, a sponge fills.
 */
public final class Aging {
    private static final Set<Block> SOIL = Set.of(Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.MYCELIUM);
    private static final Set<Block> WORKED_SOIL = Set.of(Blocks.FARMLAND, Blocks.DIRT_PATH);
    private static final Set<Block> SPONGES = Set.of(Blocks.SPONGE, Blocks.WET_SPONGE);

    private Aging() {}

    public static boolean turnsInto(Block block, Block later) {
        if (SOIL.contains(later)) return SOIL.contains(block) || WORKED_SOIL.contains(block);
        if (later == Blocks.NETHERRACK) return block instanceof NyliumBlock;
        if (block == Blocks.LAVA) return later == Blocks.OBSIDIAN || later == Blocks.BASALT;
        if (block == Blocks.WATER) return later == Blocks.ICE;
        if (SPONGES.contains(block)) return SPONGES.contains(later);
        if (block instanceof ConcretePowderBlock) {
            return BuiltInRegistries.BLOCK.getKey(block).equals(BuiltInRegistries.BLOCK.getKey(later).withSuffix("_powder"));
        }
        for (var next = WeatheringCopper.getNext(block); next.isPresent(); next = WeatheringCopper.getNext(next.get())) {
            if (next.get() == later) return true;
        }
        // A coral keeps its dead form to itself; the names are all there is to go by.
        return BuiltInRegistries.BLOCK.getKey(later).equals(BuiltInRegistries.BLOCK.getKey(block).withPrefix("dead_"));
    }
}
