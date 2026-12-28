package rotp.addons.twoh.overwrite.conversion.body;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** What every entity knows of the walking blocks around it. Both sides. */
public interface BodyGuest {
    /** Whether the game lets it feel the blocks it is in. Markers, clouds, fields and whatever else never looks at those is false. */
    boolean twoh$touchesBlocks();

    /** On which walking block it stands, or null. A player is asked for on his own client alone: his server only judges him. */
    @Nullable Ride twoh$ride();

    void twoh$ride(@Nullable Ride ride);

    /** Fire or lava that walks about touches it, so that it catches fire as from the real one. */
    void twoh$burn();

    /**
     * Does this while the entity's place is another one and nothing else about it is, so that a block can be asked about it that
     * takes a cell of the world for its own.
     *
     * @param way   how far its place is shifted meanwhile, in blocks
     * @param cell  that cell
     * @param block what is in that cell meanwhile for an entity that has its feet in it
     */
    void twoh$inCell(Vec3 way, BlockPos cell, BlockState block, Runnable deed);
}
