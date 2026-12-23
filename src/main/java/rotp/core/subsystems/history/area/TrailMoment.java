package rotp.core.subsystems.history.area;

import java.util.List;
import java.util.UUID;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;

import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.TagBytes;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** One chunk at the end of one tick, as far as {@link TrailChunk} cannot tell it from the moments beside it. */
final class TrailMoment {
	static final int[] NO_CELLS = {};
	static final BlockState[] NO_STATES = {};

	private static final int OWN_BYTES = 96;
	private static final int BYTES_PER_CELL = 8;
	static final int BYTES_PER_DATA = 24;
	private static final int BYTES_PER_BEING = 88;
	private static final int BYTES_PER_TICK = 12;

	/**
	 * A creature, thing or player that stood in the chunk.
	 *
	 * @param at       where they stood, packed; see {@link #standsAt}
	 * @param standOut whether their Stand was out
	 * @param inHand   for a player, what they held outside everything the game saves; see {@link AreaCopies#inHand}
	 */
	record Being(UUID uuid, EntityImage image, long at, boolean isPlayer, boolean standOut, List<ItemStack> inHand) {
		Being with(EntityImage other) {
			return new Being(uuid, other, at, isPlayer, standOut, inHand);
		}
	}

	/** The block that decides whether somebody is in a place: riders are where the one who carries them all stands. */
	static BlockPos standsAt(Entity entity) {
		return entity.getRootVehicle().blockPosition();
	}

	/** In ticks of the trail's own count; it goes on while the game time stands still. */
	final long tick;
	/** The level's game time at the end of that tick, for the rules about what a rewind leaves alone. */
	final long gameTime;
	/** The cells that changed since the moment before, packed, and what each of them held at that moment before. */
	private int[] cells;
	private BlockState[] before;
	/** What the blocks hold whose contents changed since the moment before, by packed position; null for nothing any more. */
	private Long2ObjectMap<TagBytes> data;
	final List<Being> beings;
	final ChunkTicks ticks;

	TrailMoment(long tick, long gameTime, int[] cells, BlockState[] before, Long2ObjectMap<TagBytes> data,
			List<Being> beings, ChunkTicks ticks) {
		this.tick = tick;
		this.gameTime = gameTime;
		this.cells = cells;
		this.before = before;
		this.data = data;
		this.beings = beings;
		this.ticks = ticks;
	}

	int cellCount() {
		return cells.length;
	}

	int cell(int index) {
		return cells[index];
	}

	BlockState before(int index) {
		return before[index];
	}

	Long2ObjectMap<TagBytes> data() {
		return data;
	}

	/** It is the oldest one from now on: nobody goes back from it, and what its blocks hold is kept by the chunk. */
	void becomeOldest() {
		cells = NO_CELLS;
		before = NO_STATES;
		data = Long2ObjectMaps.emptyMap();
	}

	/** What it takes in memory, about, without the images. */
	int bytes() {
		return OWN_BYTES + cells.length * BYTES_PER_CELL + data.size() * BYTES_PER_DATA + beings.size() * BYTES_PER_BEING
				+ ticks.count() * BYTES_PER_TICK;
	}
}
