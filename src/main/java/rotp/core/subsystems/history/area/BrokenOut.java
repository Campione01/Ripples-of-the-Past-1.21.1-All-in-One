package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.AreaRules;
import rotp.core.api.history.BlockCopy;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.journal.ChunkPage;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

/**
 * Puts blocks back that somebody has broken out of a held write, once others have rewound the place around it. They leave
 * what the write has changed as it is now, the holes in it as well; but what was mined there goes with their rewind, off
 * the ground and out of the bags of those who go back. Whoever does not go back may have it twice then. A container comes
 * back without the items that were in it: those are with whoever the others have left them to.
 */
final class BrokenOut {
	private static final Logger LOGGER = LogUtils.getLogger();

	/**
	 * @param block what the write had put there, or left there and filled
	 * @param data  what it holds when it is back; null for nothing of its own
	 */
	private record Hole(LevelChunk chunk, BlockPos pos, BlockState block, @Nullable CompoundTag data) {}

	private final HistoryRuntime runtime;
	private final AreaRecords records;
	private final HeldWrites held;
	private final Trail trail;

	BrokenOut(HistoryRuntime runtime, AreaRecords records, HeldWrites held, Trail trail) {
		this.runtime = runtime;
		this.records = records;
		this.held = held;
		this.trail = trail;
	}

	/**
	 * To be called at the safe point.
	 *
	 * @param rewindPoint the moment the others went back to, in the level's game time
	 * @param region      what they have taken back
	 * @param stood       the writes in there that stood against them
	 */
	void putBack(ServerLevel level, long rewindPoint, AABB region, Collection<AreaRecords.Stored> stood) {
		List<AreaRecords.Stored> since = records.since(level.dimension(), rewindPoint);
		List<AreaRecords.Stored> standing = since.stream().filter(write -> !AreaRecords.isUndoneAmong(since, write)).toList();
		for (int index = 0; index < standing.size(); index++) {
			AreaRecords.Stored write = standing.get(index);
			List<ChunkPos> loaded = !stood.contains(write) ? List.of() : write.header.chunks().stream()
					.filter(chunk -> meets(region, chunk) && AreaChunks.of(level, List.of(chunk)) != null).toList();
			AreaDelta written = loaded.isEmpty() ? null : records.body(write);
			if (written != null) {
				AreaChunks chunks = AreaChunks.of(level, loaded);
				fill(write.header, written, chunks,
						holes(write, written, chunks, region, standing.subList(index + 1, standing.size())));
			}
		}
	}

	private static boolean meets(AABB region, ChunkPos chunk) {
		return region.minX < chunk.getMaxBlockX() + 1 && region.maxX > chunk.getMinBlockX()
				&& region.minZ < chunk.getMaxBlockZ() + 1 && region.maxZ > chunk.getMinBlockZ();
	}

	/** @param later the writes after this one: where one of them has changed something, it says what belongs there */
	private List<Hole> holes(AreaRecords.Stored write, AreaDelta written, AreaChunks chunks, AABB region,
			List<AreaRecords.Stored> later) {
		ServerLevel level = chunks.level;
		Map<Long, List<ComingsAndGoings.Event>> mined = minedSince(level, write.header.entry().gameTime());
		BiPredicate<LevelChunk, BlockPos> isHole = (chunk, pos) -> AreaPlanner.isEmpty(chunk.getBlockState(pos))
				&& AreaDelta.isIn(region, pos) && later.stream().noneMatch(other -> held.hasChanged(other, level, pos))
				&& !liesAbout(level, mined.getOrDefault(pos.asLong(), List.of()));
		List<Hole> holes = new ArrayList<>();
		for (ChunkDelta part : written.cells()) {
			LevelChunk chunk = chunks.at(part.chunk);
			for (int index = 0; chunk != null && index < part.size(); index++) {
				BlockState block = part.after(index);
				if (canBeMined(block)) {
					BlockPos pos = part.pos(index);
					if (isHole.test(chunk, pos)) {
						holes.add(hole(written, chunk, pos, block));
					}
				}
			}
		}
		for (Long2ObjectMap.Entry<BlockState> refilled : write.refilled().long2ObjectEntrySet()) {
			BlockPos pos = BlockPos.of(refilled.getLongKey());
			LevelChunk chunk = chunks.at(new ChunkPos(pos));
			if (chunk != null && isHole.test(chunk, pos)) {
				holes.add(hole(written, chunk, pos, refilled.getValue()));
			}
		}
		// a planner takes the cells of a chunk from the bottom up
		holes.sort(Comparator.comparingInt(hole -> ChunkPage.pack(hole.pos(), level.getMinBuildHeight())));
		return holes;
	}

	private static Hole hole(AreaDelta written, LevelChunk chunk, BlockPos pos, BlockState block) {
		CompoundTag data = written.dataAfter().get(pos.asLong());
		if (data == null) {
			return new Hole(chunk, pos, block, null);
		}
		BlockCopy empty = AreaCopies.withoutItems(pos, block, data, chunk.getLevel().registryAccess());
		return new Hole(chunk, pos, empty.state(), empty.data());
	}

	/** Fire goes out and a piston comes to rest by themselves. */
	private static boolean canBeMined(BlockState block) {
		return !AreaPlanner.isEmpty(block) && !(block.getBlock() instanceof BaseFireBlock) && !block.is(Blocks.MOVING_PISTON);
	}

	/** By the packed cell they came out of, the loose items that came into being after a write; none where no past is kept. */
	private Map<Long, List<ComingsAndGoings.Event>> minedSince(ServerLevel level, long writtenAt) {
		long tick = trail.tickInProgress() - (level.getGameTime() - writtenAt);
		return trail.comings().madeAfter(level.dimension(), tick).stream().filter(event -> event.from() == null)
				.collect(Collectors.groupingBy(ComingsAndGoings.Event::at));
	}

	/** Whether all of these are still there for somebody to pick up; false if there are none. */
	private static boolean liesAbout(ServerLevel level, List<ComingsAndGoings.Event> mined) {
		return !mined.isEmpty() && mined.stream().allMatch(event -> level.getEntity(event.uuid()) instanceof ItemEntity item
				&& item.isAlive() && ItemStack.isSameItem(item.getItem(), event.made())
				&& item.getItem().getCount() >= event.made().getCount());
	}

	private void fill(AreaHeader header, AreaDelta written, AreaChunks chunks, List<Hole> holes) {
		ServerLevel level = chunks.level;
		Map<BlockPos, CompoundTag> data = new HashMap<>();
		holes.forEach(hole -> data.put(hole.pos(), hole.data()));
		NotTaken without = new NotTaken();
		AreaWrite write;
		AreaRefusal result;
		do {
			// where something else was written since, by whatever means, the planner leaves the hole
			AreaPlanner planner = new AreaPlanner(chunks, AreaRules.NONE, header.writer(), header.entry().gameTime(),
					pos -> false, (pos, noRoom) -> data.get(pos), false, without, true);
			holes.forEach(hole -> planner.want(hole.chunk(), hole.pos(), hole.chunk().getBlockState(hole.pos()), hole.block()));
			AreaChange change = planner.changesAnything() ? planner.finish(written.ticksAfter()) : null;
			if (change == null || change.isEmpty()) {
				return;
			}
			write = new AreaWrite(runtime, change, null);
			result = write.apply();
		}
		while (result == AreaRefusal.FAILED && without.add(write));
		if (result != AreaRefusal.NONE) {
			LOGGER.error("Area write {} around {} in {} stood while others rewound, but the blocks that were broken out of it since"
					+ " could not be put back: {}", header.id(), header.entry().shape().centre().toShortString(),
					level.dimension().location(), result);
			return;
		}
		trail.written(level.dimension(), header.chunks());
		write.keep(header.entry());
	}
}
