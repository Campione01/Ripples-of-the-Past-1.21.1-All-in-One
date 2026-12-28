package rotp.core.api.history;

import rotp.core.api.time.TimeImmunities.Rewinder;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What an area write leaves as it is, on top of what the core leaves alone by itself: whatever a
 * {@link rotp.core.api.time.TimeImmunities} rule exempts from a rewind, Stand-proof things, and, unless the place goes
 * back to a moment of its recent past, every container with something in it.
 *
 * <p>Asked on the server thread while a write is planned, for each block and each creature it would change; a rule must
 * not change the world. A rule that throws makes the plan fail, and nothing is written.</p>
 */
public interface AreaRules {
	/** Nothing beyond the core's own exemptions. */
	AreaRules NONE = new AreaRules() {};

	/**
	 * Who writes, as the {@link rotp.core.api.time.TimeImmunities} rules are told: the same source and owner as the label
	 * of the write. An ability whose writes are {@linkplain AreaHistory#hold held} has to say it, or they are held against
	 * its own next write as well. Not asked for an undo: that is of whoever made the write.
	 */
	default Rewinder rewinder() {
		return Rewinder.UNNAMED;
	}

	/** Whether the block at this position, with what it holds, stays as it is now. */
	default boolean leavesBlock(ServerLevel level, BlockPos pos) {
		return false;
	}

	/**
	 * For {@link AreaHistory#planMoment}, which puts back everybody and everything in the place: whether this player,
	 * creature or thing stays as it is now. What carries them stays with them.
	 */
	default boolean leavesEntity(Entity entity) {
		return false;
	}

	/**
	 * For the undo of a write, which gives back only what is still the write's: whether a block that is no longer what
	 * the write put there has only changed by itself since, as grass that withered or a crop that grew.
	 *
	 * @param written what the write had put at this position
	 * @param now     what is there now, neither the written state nor anything that can be built over
	 */
	default boolean changedByItself(ServerLevel level, BlockPos pos, BlockState written, BlockState now) {
		return false;
	}

	/**
	 * For the undo of a write: whether the owner of its label keeps what the write had handed them. Such a block or thing
	 * then stays as the write has made it. For an undo that they have not asked for themselves.
	 */
	default boolean leavesOwnersBag() {
		return false;
	}
}
