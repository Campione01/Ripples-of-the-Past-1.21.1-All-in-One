package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.function.LongPredicate;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.HistoryImagePool.SessionImageRefs;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.history.world.InMemoryEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The recent past of one loaded chunk, as a row of moments. What its blocks were is told backwards from now, for most of
 * them never change; what they hold is told forwards from the oldest moment. Creatures and running ticks are kept anew
 * with each moment, equal images once. Server thread only.
 */
final class TrailChunk {
	/** @param pos packed; what it held of a kind before that time and after it, null for nothing */
	interface Changed<T> {
		void in(Trail.Span span, long pos, @Nullable T before, @Nullable T after);
	}

	final LevelChunk chunk;
	/** How far back somebody has asked for, in ticks. */
	long keepTicks;
	private final SessionImageRefs images;
	/** What changed since the newest moment. */
	private final ChunkPage changed = new ChunkPage();
	private final LongOpenHashSet reported = new LongOpenHashSet();
	/** The oldest first. */
	private final List<TrailMoment> moments = new ArrayList<>();
	/** What the blocks held at the oldest moment and what they held at the newest, by packed position. */
	private final Long2ObjectOpenHashMap<TagBytes> oldestData = new Long2ObjectOpenHashMap<>();
	private final Long2ObjectOpenHashMap<TagBytes> newestData = new Long2ObjectOpenHashMap<>();
	/** Which of these tick by themselves. */
	private final LongOpenHashSet ticking = new LongOpenHashSet();
	private long bytes;

	/** Reads what every block of the chunk holds; its first moment follows in the same tick. */
	TrailChunk(LevelChunk chunk, SessionImageRefs images) {
		this.chunk = chunk;
		this.images = images;
		for (BlockPos pos : chunk.getBlockEntitiesPos()) {
			readData(pos.asLong(), oldestData);
		}
	}

	private ServerLevel level() {
		return (ServerLevel) chunk.getLevel();
	}

	/** The journal of the blocks that change from here on; always the same object. */
	ChunkPage changed() {
		return changed;
	}

	/** What the block at this position holds may have changed. */
	void contentsChanged(BlockPos pos) {
		reported.add(pos.asLong());
	}

	/** How many blocks hold something and tick. */
	int machines() {
		return ticking.size();
	}

	/** How many blocks hold something and do not tick. */
	int stores() {
		return newestData.size() - ticking.size();
	}

	/** What it takes in memory, about, without the images. */
	long bytes() {
		return bytes + (oldestData.size() + newestData.size()) * (long) TrailMoment.BYTES_PER_DATA;
	}

	// ---- remembering

	/**
	 * Keeps the present as one more moment.
	 *
	 * @param machines which of the blocks that tick, by packed position, are looked at although they reported no change
	 * @param stores   the same for those that do not tick
	 * @param events   the block events queued in the whole level
	 */
	void remember(long tick, LongPredicate machines, LongPredicate stores, Collection<BlockEventData> events) {
		ServerLevel level = level();
		LongSet toRead = new LongOpenHashSet(reported);
		reported.clear();
		// what they all held at the first moment was read a moment ago
		if (!moments.isEmpty()) {
			for (long known : newestData.keySet()) {
				if ((ticking.contains(known) ? machines : stores).test(known)) {
					toRead.add(known);
				}
			}
		}
		int count = changed.size();
		int[] cells = count == 0 ? TrailMoment.NO_CELLS : new int[count];
		BlockState[] before = count == 0 ? TrailMoment.NO_STATES : new BlockState[count];
		int index = 0;
		for (Int2ObjectMap.Entry<BlockState> entry : changed.entries()) {
			cells[index] = entry.getIntKey();
			before[index++] = entry.getValue();
			BlockPos pos = ChunkPage.unpack(entry.getIntKey(), chunk.getPos(), level.getMinBuildHeight());
			if (entry.getValue().hasBlockEntity() || chunk.getBlockState(pos).hasBlockEntity()) {
				toRead.add(pos.asLong());
			}
		}
		changed.clear();
		Long2ObjectMap<TagBytes> data = toRead.isEmpty() ? Long2ObjectMaps.emptyMap() : new Long2ObjectOpenHashMap<>();
		toRead.forEach(pos -> readData(pos, data));
		TrailMoment moment = new TrailMoment(tick, level.getGameTime(), cells, before,
				data.isEmpty() ? Long2ObjectMaps.emptyMap() : data, beings(level),
				ChunkTicks.read(chunk, level.getGameTime(), events));
		moments.add(moment);
		bytes += moment.bytes();
		while (moments.size() > 1 && moments.get(1).tick <= tick - keepTicks) {
			dropOldest();
		}
	}

	private void readData(long packed, Long2ObjectMap<TagBytes> into) {
		BlockPos pos = BlockPos.of(packed);
		CompoundTag copy = AreaCopies.take(chunk, pos);
		TagBytes now = copy != null ? TagBytes.of(copy) : null;
		TagBytes known = newestData.get(packed);
		if (now == null ? known == null : known != null && now.sameBytes(known)) {
			return;
		}
		if (now == null) {
			newestData.remove(packed);
			ticking.remove(packed);
			into.put(packed, null);
			return;
		}
		TagBytes kept = images.retain(now);
		newestData.put(packed, kept);
		into.put(packed, kept);
		if (ticks(pos)) {
			ticking.add(packed);
		}
		else {
			ticking.remove(packed);
		}
	}

	private boolean ticks(BlockPos pos) {
		BlockEntity block = chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
		return block != null && chunk.getBlockState(pos).getTicker(level(), block.getType()) != null;
	}

	private List<TrailMoment.Being> beings(ServerLevel level) {
		List<TrailMoment.Being> beings = new ArrayList<>();
		InMemoryEntities.forEachInChunk(level, chunk.getPos().toLong(), entity -> {
			TrailMoment.Being being = AreaCopies.takeForMoment(entity);
			if (being != null) {
				EntityImage image = being.image();
				TagBytes kept = images.retain(image.data());
				beings.add(kept == image.data() ? being
						: being.with(new EntityImage(kept, image.dimension(), image.vehicle(), image.chunk())));
			}
		});
		return beings.isEmpty() ? List.of() : beings;
	}

	// ---- forgetting

	/** The tick of its oldest moment. */
	long oldestTick() {
		return moments.getFirst().tick;
	}

	/** The tick of its newest moment, or below zero before the first one. */
	long newestTick() {
		return moments.isEmpty() ? -1L : moments.getLast().tick;
	}

	/** @return false if only one moment is left, which is not dropped */
	boolean dropOldest() {
		if (moments.size() < 2) {
			return false;
		}
		TrailMoment gone = moments.removeFirst();
		gone.beings.forEach(being -> images.release(being.image().data()));
		TrailMoment oldest = moments.getFirst();
		bytes -= gone.bytes() + oldest.bytes();
		for (Long2ObjectMap.Entry<TagBytes> entry : oldest.data().long2ObjectEntrySet()) {
			TagBytes held = entry.getValue() != null ? oldestData.put(entry.getLongKey(), entry.getValue())
					: oldestData.remove(entry.getLongKey());
			if (held != null) {
				images.release(held);
			}
		}
		oldest.becomeOldest();
		bytes += oldest.bytes();
		return true;
	}

	/** Lets go of everything; the chunk is of no use afterwards. */
	void free() {
		for (TrailMoment moment : moments) {
			moment.beings.forEach(being -> images.release(being.image().data()));
			moment.data().values().stream().filter(Objects::nonNull).forEach(images::release);
		}
		oldestData.values().forEach(images::release);
		moments.clear();
		oldestData.clear();
		newestData.clear();
		ticking.clear();
		reported.clear();
		changed.clear();
		bytes = 0L;
	}

	// ---- looking back

	int momentCount() {
		return moments.size();
	}

	TrailMoment moment(int number) {
		return moments.get(number);
	}

	/** The number of the moment at the end of this tick, or below zero. */
	int numberOf(long tick) {
		int low = 0;
		int high = moments.size() - 1;
		while (low <= high) {
			int middle = (low + high) >>> 1;
			long found = moments.get(middle).tick;
			if (found == tick) {
				return middle;
			}
			if (found < tick) {
				low = middle + 1;
			}
			else {
				high = middle - 1;
			}
		}
		return -1;
	}

	/** What the cells held at a moment that have changed since, by packed position; some of them may hold it again now. */
	Int2ObjectMap<BlockState> statesAt(int number) {
		Int2ObjectMap<BlockState> states = new Int2ObjectOpenHashMap<>();
		for (int later = number + 1; later < moments.size(); later++) {
			TrailMoment moment = moments.get(later);
			for (int index = 0; index < moment.cellCount(); index++) {
				states.putIfAbsent(moment.cell(index), moment.before(index));
			}
		}
		for (Int2ObjectMap.Entry<BlockState> entry : changed.entries()) {
			states.putIfAbsent(entry.getIntKey(), entry.getValue());
		}
		return states;
	}

	/**
	 * The blocks that may hold something else now than at a moment: what is known to have changed until the newest moment
	 * and what has reported a change since. A machine that merely ticks may be missing.
	 */
	LongSet mayDiffer(Long2ObjectMap<TagBytes> dataThen) {
		LongSet positions = new LongOpenHashSet(reported);
		for (Long2ObjectMap.Entry<TagBytes> entry : dataThen.long2ObjectEntrySet()) {
			// equal images are one object
			if (newestData.get(entry.getLongKey()) != entry.getValue()) {
				positions.add(entry.getLongKey());
			}
		}
		return positions;
	}

	/**
	 * Visits every change of a cell since a moment, the latest first.
	 *
	 * @param now the tick in progress
	 */
	void cellsSince(int number, long now, Changed<BlockState> visit) {
		Int2ObjectMap<BlockState> later = new Int2ObjectOpenHashMap<>();
		Trail.Span sinceNewest = new Trail.Span(newestTick(), now);
		for (Int2ObjectMap.Entry<BlockState> entry : changed.entries()) {
			visitCell(sinceNewest, entry.getIntKey(), entry.getValue(), later, visit);
		}
		for (int step = moments.size() - 1; step > number; step--) {
			TrailMoment moment = moments.get(step);
			Trail.Span span = new Trail.Span(moments.get(step - 1).tick, moment.tick);
			for (int index = 0; index < moment.cellCount(); index++) {
				visitCell(span, moment.cell(index), moment.before(index), later, visit);
			}
		}
	}

	private void visitCell(Trail.Span span, int cell, BlockState before, Int2ObjectMap<BlockState> later,
			Changed<BlockState> visit) {
		BlockPos pos = ChunkPage.unpack(cell, chunk.getPos(), chunk.getMinBuildHeight());
		BlockState after = later.put(cell, before);
		visit.in(span, pos.asLong(), before, after != null ? after : chunk.getBlockState(pos));
	}

	/**
	 * Visits every change of what a block holds since a moment, the oldest first.
	 *
	 * @return what the blocks held at the newest moment, by packed position
	 */
	Long2ObjectMap<TagBytes> contentsSince(int number, Changed<TagBytes> visit) {
		Long2ObjectMap<TagBytes> data = dataAt(number);
		for (int step = number + 1; step < moments.size(); step++) {
			Trail.Span span = new Trail.Span(moments.get(step - 1).tick, moments.get(step).tick);
			for (Long2ObjectMap.Entry<TagBytes> entry : moments.get(step).data().long2ObjectEntrySet()) {
				TagBytes after = entry.getValue();
				visit.in(span, entry.getLongKey(), after != null ? data.put(entry.getLongKey(), after)
						: data.remove(entry.getLongKey()), after);
			}
		}
		return data;
	}

	/** What the blocks of the chunk held at a moment, by packed position. */
	Long2ObjectMap<TagBytes> dataAt(int number) {
		Long2ObjectMap<TagBytes> data = new Long2ObjectOpenHashMap<>(oldestData);
		for (int step = 1; step <= number; step++) {
			for (Long2ObjectMap.Entry<TagBytes> entry : moments.get(step).data().long2ObjectEntrySet()) {
				if (entry.getValue() != null) {
					data.put(entry.getLongKey(), entry.getValue());
				}
				else {
					data.remove(entry.getLongKey());
				}
			}
		}
		return data;
	}
}
