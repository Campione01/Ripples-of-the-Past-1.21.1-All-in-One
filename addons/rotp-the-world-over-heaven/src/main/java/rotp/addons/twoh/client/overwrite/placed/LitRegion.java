package rotp.addons.twoh.client.overwrite.placed;

import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.core.BlockPos;

/** The part of the world from which the game draws a section, with the light that its looks have. Drawn from on other threads. */
public interface LitRegion {
    /** @param light as {@link LookLight#around} gives it; before anything is drawn */
    void twoh$light(Long2IntMap light);

    /** {@link LookLight#NONE} where the light of the world is right. */
    int twoh$light(BlockPos pos);
}
