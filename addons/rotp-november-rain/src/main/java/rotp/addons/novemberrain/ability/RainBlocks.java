package rotp.addons.novemberrain.ability;

import rotp.core.api.interplay.ElementBlocks;
import rotp.core.api.stand.StandBlockBreaking;
import rotp.core.util.functions.JojoModUtil;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * What ordinary rain does to the blocks it falls on (the area rains and barrage_rain's drops): it shatters a single slab
 * and soaks a dry sponge, nothing else. Only the rain thread digs. Server side only.
 */
public final class RainBlocks {
    /** No vanilla slab is harder; a modded one past it stays whole. */
    public static final float MAX_SLAB_HARDNESS = 6.0F;

    private RainBlocks() {}

    /** A bottom or top slab, not a double one, that is not waterlogged. */
    public static boolean isSingleSlab(BlockState state) {
        return state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.TYPE) != SlabType.DOUBLE
                && state.getFluidState().isEmpty();
    }

    /**
     * Shatters the single slab at pos, with its drop, where the breaker may break it (the core's block-breaking rule and
     * toggle, protected areas, a small body's ranks). True when it broke.
     */
    public static boolean breakSlab(Level level, BlockPos pos, LivingEntity breaker) {
        if (!(level instanceof ServerLevel server)) {
            return false;
        }
        BlockState state = server.getBlockState(pos);
        float hardness = state.getDestroySpeed(server, pos);
        return isSingleSlab(state) && hardness >= 0.0F && hardness <= MAX_SLAB_HARDNESS
                && JojoModUtil.canEntityDestroy(server, pos, state, breaker)
                && StandBlockBreaking.hit(server, pos, breaker)
                && server.destroyBlock(pos, true, breaker);
    }

    /** Soaks a dry sponge at pos (the core's water contact, by its rules). True when it was soaked. */
    public static boolean soakSponge(Level level, BlockPos pos, Entity source) {
        return level.getBlockState(pos).is(Blocks.SPONGE) && ElementBlocks.applyWater(level, pos, source);
    }

    /** One raindrop's hit on a block: a dry sponge is soaked, else a single slab shatters. True when either happened. */
    public static boolean dropHit(Level level, BlockPos pos, Entity source, LivingEntity breaker) {
        return soakSponge(level, pos, source) || breakSlab(level, pos, breaker);
    }
}
