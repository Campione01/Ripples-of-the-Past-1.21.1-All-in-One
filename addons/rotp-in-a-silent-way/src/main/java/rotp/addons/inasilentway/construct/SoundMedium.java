package rotp.addons.inasilentway.construct;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import rotp.addons.inasilentway.InASilentWayAddon;

/** The medium carries the last change in amplitude, without multiplying it on every tick. */
public enum SoundMedium {
    AIR(1.0F),
    WATER(1.5F),
    DAMPED(0.65F);

    private static final TagKey<Block> DAMPENERS = TagKey.create(Registries.BLOCK,
            InASilentWayAddon.id("sound_dampeners"));
    private final float damage;

    SoundMedium(float damage) {
        this.damage = damage;
    }

    public float damage() {
        return damage;
    }

    public static SoundMedium at(Level level, BlockPos pos) {
        if (level instanceof ServerLevel server
                ? server.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null
                : !level.hasChunkAt(pos)) {
            return AIR;
        }
        var state = level.getBlockState(pos);
        if (state.is(DAMPENERS)) {
            return DAMPED;
        }
        return state.getFluidState().is(FluidTags.WATER) ? WATER : AIR;
    }
}
