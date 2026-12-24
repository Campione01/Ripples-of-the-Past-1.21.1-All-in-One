package rotp.core.subsystems.history.area;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import rotp.core.api.history.AreaCounts;
import rotp.core.api.history.AreaRules;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.journal.ChunkPage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Puts a plan together: a caller names cell by cell what a place should hold, and this takes up each cell unless
 * something speaks for leaving it as it is. Blocks that stand in two cells come and go whole. Changes nothing.
 */
final class AreaPlanner {
	private final ServerLevel level;
	private final AreaChunks chunks;
	private final AreaRules rules;
	private final Rewinder rewinder;
	private final long gameTime;
	private final int minBuildHeight;
	private final StateTraits traits = new StateTraits();

	private final Long2ObjectLinkedOpenHashMap<ChunkDelta> wanted = new Long2ObjectLinkedOpenHashMap<>();
	/** Cells that differ and stay as they are now. */
	private final LongOpenHashSet left = new LongOpenHashSet();
	/** Cells outside the wanted ones that change with their other part. */
	private final Long2ObjectOpenHashMap<BlockState> along = new Long2ObjectOpenHashMap<>();
	private final ArrayDeque<BlockPos> parts = new ArrayDeque<>();
	private final Map<UUID, EntityImage> beingsBefore = new LinkedHashMap<>();
	private final Map<UUID, EntityImage> beingsAfter = new LinkedHashMap<>();
	/** Those who only come out of something that goes back. */
	private final Map<UUID, EntityImage> letOut = new LinkedHashMap<>();
	private final Set<UUID> revived = new HashSet<>();
	private final Map<EntityType<?>, Integer> creaturesGone = new HashMap<>();
	private final Predicate<BlockPos> asWanted;
	private final BiFunction<BlockPos, List<ItemStack>, CompoundTag> dataOf;
	private final boolean whole;
	private final NotTaken without;
	private final boolean forWrite;
	/** What the wanted blocks will hold, by packed position. */
	private final Long2ObjectOpenHashMap<AreaCopies.Made> made = new Long2ObjectOpenHashMap<>();
	/** Blocks that stay and will hold something else, by packed position. */
	private final Long2ObjectLinkedOpenHashMap<Refill> refills = new Long2ObjectLinkedOpenHashMap<>();
	private int containersLeft;
	int blocksUnknown;
	/** Creatures and things that are gone and do not come back. */
	int beingsLeft;

	/** @param made null for a mere look */
	private record Refill(@Nullable CompoundTag before, CompoundTag after, @Nullable AreaCopies.Made made) {}

	/**
	 * @param rewinder who writes, for the rules about what a rewind leaves alone
	 * @param gameTime the moment of the wanted state, for the same rules
	 * @param asWanted whether a cell the caller does not name holds the wanted state already
	 * @param dataOf   what a block holds in the wanted state, by its position; null for nothing of its own. The list gets
	 *                 what has no place in the block any more
	 * @param whole    whether the place takes on the state with all that is in it and all it was about to do. Otherwise
	 *                 only blocks come: a filled container stays, and one that is still there is not filled again
	 * @param without  what an earlier try of the same write was refused
	 * @param forWrite whether the plan will be written: it then also carries what the blocks hold and are about to do
	 */
	AreaPlanner(AreaChunks chunks, AreaRules rules, Rewinder rewinder, long gameTime, Predicate<BlockPos> asWanted,
			BiFunction<BlockPos, List<ItemStack>, CompoundTag> dataOf, boolean whole, NotTaken without, boolean forWrite) {
		this.level = chunks.level;
		this.chunks = chunks;
		this.rules = rules;
		this.rewinder = rewinder;
		this.gameTime = gameTime;
		this.asWanted = asWanted;
		this.dataOf = dataOf;
		this.whole = whole;
		this.without = without;
		this.forWrite = forWrite;
		this.minBuildHeight = level.getMinBuildHeight();
	}

	// ---- what the caller names

	/** Cells of one chunk come in the order of {@link ChunkPage#pack}; a cell that already holds the state is not named. */
	void want(LevelChunk chunk, BlockPos pos, BlockState now, BlockState becomes) {
		StateTraits.Traits present = traits.of(now);
		StateTraits.Traits coming = traits.of(becomes);
		if (present.untouchable() || coming.untouchable() || isLeftAlone(pos)) {
			leave(pos);
			return;
		}
		boolean stillThere = now.is(becomes.getBlock());
		if (!whole && now.hasBlockEntity() && AreaContents.isFilled(level, chunk, pos, now)) {
			leave(pos);
			containersLeft++;
			return;
		}
		if (becomes.hasBlockEntity() && !canHoldAgain(chunk, pos, stillThere, becomes)) {
			leave(pos);
			return;
		}
		wanted.computeIfAbsent(chunk.getPos().toLong(), key -> new ChunkDelta(chunk.getPos(), minBuildHeight))
				.add(ChunkPage.pack(pos, minBuildHeight), now, becomes);
		if (present.part() || coming.part()) {
			parts.add(pos);
		}
	}

	/**
	 * Whether the block can hold again what it held; that is made ready here. One that is still there and has been
	 * emptied is not filled again, and keeps its state with it: a lectern that says it has a book, and has none, would
	 * never take one.
	 */
	private boolean canHoldAgain(LevelChunk chunk, BlockPos pos, boolean stillThere, BlockState becomes) {
		List<ItemStack> noRoom = new ArrayList<>();
		CompoundTag copy = forWrite || stillThere && !whole ? dataOf.apply(pos, noRoom) : null;
		if (copy == null) {
			return true;
		}
		if (stillThere && !whole && AreaContents.isFilled(copy)) {
			return false;
		}
		if (forWrite) {
			AreaCopies.Made ready = AreaCopies.make(chunk, pos, becomes, copy, noRoom);
			if (ready == null) {
				return false;
			}
			made.put(pos.asLong(), ready);
		}
		return true;
	}

	/** Whether this cell stays as it is now, whatever the wanted state says of it. */
	boolean isLeftAlone(BlockPos pos) {
		return TimeImmunities.exemptFromRewind(level, pos, gameTime, rewinder) || rules.leavesBlock(level, pos)
				|| without.contains(pos);
	}

	/** The cell differs from the wanted state and stays as it is now. */
	void leave(BlockPos pos) {
		left.add(pos.asLong());
	}

	/** Whether the caller has named this cell already. */
	boolean isNamed(BlockPos pos) {
		return left.contains(pos.asLong()) || wantedState(pos) != null;
	}

	/** Whether what the block here holds now goes: it gets something else, or it goes itself. */
	boolean empties(BlockPos pos) {
		return refills.containsKey(pos.asLong()) || isWritten(pos);
	}

	/**
	 * A block that is not named stays and will hold something else, see {@link #whole}.
	 *
	 * @param noRoom see {@link AreaCopies.Made}
	 */
	void refill(LevelChunk chunk, BlockPos pos, @Nullable CompoundTag now, CompoundTag becomes, List<ItemStack> noRoom) {
		BlockState state = chunk.getBlockState(pos);
		if (traits.of(state).untouchable() || isLeftAlone(pos)) {
			leave(pos);
			return;
		}
		AreaCopies.Made ready = forWrite ? AreaCopies.make(chunk, pos, state, becomes, noRoom) : null;
		if (forWrite && ready == null) {
			leave(pos);
			return;
		}
		refills.put(pos.asLong(), new Refill(now, becomes, ready));
	}

	/** A creature or thing that comes back; its spot is in the image. */
	void bring(UUID uuid, EntityImage image) {
		beingsAfter.put(uuid, image);
	}

	/** A creature that is in a block or with a player now and is there no more after the write; it was not here before. */
	void letOut(UUID uuid, EntityImage image) {
		letOut.put(uuid, image);
	}

	/** A creature or thing that goes. */
	void take(Entity entity, EntityImage image) {
		beingsBefore.put(entity.getUUID(), image);
		creaturesGone.merge(entity.getType(), 1, Integer::sum);
	}

	/**
	 * One who is there and becomes what they were.
	 *
	 * @param dying whether it is a body that lies dying: whoever looks on sees somebody come back
	 */
	void exchange(UUID uuid, EntityImage now, EntityImage becomes, boolean dying) {
		beingsBefore.put(uuid, now);
		beingsAfter.put(uuid, becomes);
		if (dying) {
			revived.add(uuid);
		}
	}

	/** Whether anything named so far will change. */
	boolean changesAnything() {
		return !wanted.isEmpty() || !refills.isEmpty() || !beingsBefore.isEmpty() || !beingsAfter.isEmpty();
	}

	// ---- blocks of two parts

	private boolean isWritten(BlockPos pos) {
		return along.containsKey(pos.asLong()) || !left.contains(pos.asLong()) && wantedState(pos) != null;
	}

	/** Whether the cell will hold the wanted state, written or not. */
	private boolean isSettled(BlockPos pos) {
		return !left.contains(pos.asLong()) && asWanted.test(pos) || isWritten(pos);
	}

	@Nullable
	private BlockState wantedState(BlockPos pos) {
		ChunkDelta chunk = wanted.get(ChunkPos.asLong(pos));
		int index = chunk != null ? chunk.indexOf(pos) : -1;
		return index >= 0 ? chunk.after(index) : null;
	}

	private BlockState stateAfter(BlockPos pos) {
		BlockState with = along.get(pos.asLong());
		if (with != null) {
			return with;
		}
		BlockState becomes = left.contains(pos.asLong()) ? null : wantedState(pos);
		return becomes != null ? becomes : chunks.state(pos);
	}

	/**
	 * Goes through every block of two parts that comes or goes until none is left with half of itself: a part beside the
	 * place comes or goes along if it may, otherwise this part stays as it is now. Each cell can only be taken along
	 * once and left once, so this ends.
	 */
	private void keepPartsTogether() {
		BlockPos pos;
		while ((pos = parts.poll()) != null) {
			if (!isWritten(pos)) {
				continue;
			}
			BlockState becomes = stateAfter(pos);
			BlockPos partner = Halves.otherPart(pos, becomes);
			if (partner != null && !isSettled(partner) && !AreaHalves.belong(pos, becomes, partner, stateAfter(partner))) {
				BlockState there = chunks.state(partner);
				if (!there.canBeReplaced() || !takeAlong(partner, there,
						AreaHalves.counterpart(becomes, there.getFluidState()))) {
					keepAsItIs(pos);
					continue;
				}
			}
			BlockState now = chunks.state(pos);
			BlockPos beside = Halves.otherPart(pos, now);
			if (beside != null && !isWritten(beside)) {
				BlockState there = chunks.state(beside);
				if (AreaHalves.belong(pos, now, beside, there) && !AreaHalves.belong(beside, there, pos, becomes)
						&& !takeAlong(beside, there, AreaHalves.without(there))) {
					keepAsItIs(pos);
				}
			}
		}
	}

	private boolean takeAlong(BlockPos pos, BlockState now, BlockState becomes) {
		LevelChunk chunk = level.isOutsideBuildHeight(pos) ? null : chunks.of(pos);
		if (chunk == null || left.contains(pos.asLong()) || traits.of(now).untouchable() || traits.of(becomes).untouchable()
				|| isLeftAlone(pos) || now.hasBlockEntity() && AreaContents.isFilled(level, chunk, pos, now)) {
			return false;
		}
		along.put(pos.asLong(), becomes);
		parts.add(pos);
		return true;
	}

	private void keepAsItIs(BlockPos pos) {
		BlockState becomes = stateAfter(pos);
		along.remove(pos.asLong());
		leave(pos);
		// whoever counted on this cell has to look again
		for (BlockPos partner : new BlockPos[] {Halves.otherPart(pos, becomes), Halves.otherPart(pos, chunks.state(pos))}) {
			if (partner != null) {
				parts.add(partner);
			}
		}
	}

	// ---- the plan

	/** @param ticks what the wanted state was about to do */
	AreaChange finish(DueTicks ticks) {
		return finish(ticks, AreaGifts.Handout.NOTHING, null);
	}

	/**
	 * @param handout see {@link AreaChange#handout}
	 * @param rewind  see {@link AreaChange#rewind}
	 */
	AreaChange finish(DueTicks ticks, AreaGifts.Handout handout, @Nullable AreaChange.Rewind rewind) {
		keepPartsTogether();
		List<ChunkDelta> cells = cells();
		List<AreaCopies.Made> fills = new ArrayList<>();
		Long2ObjectMap<CompoundTag> dataBefore = new Long2ObjectLinkedOpenHashMap<>();
		Long2ObjectMap<CompoundTag> dataAfter = new Long2ObjectLinkedOpenHashMap<>();
		int changed = 0;
		int takenAway = 0;
		for (ChunkDelta chunk : cells) {
			changed += chunk.size();
			for (int index = 0; index < chunk.size(); index++) {
				BlockState was = chunk.before(index);
				BlockState becomes = chunk.after(index);
				if (isEmpty(becomes) && !isEmpty(was)) {
					takenAway++;
				}
				if (!forWrite || !was.hasBlockEntity() && !becomes.hasBlockEntity()) {
					continue;
				}
				BlockPos pos = chunk.pos(index);
				AreaCopies.Made fill = made.get(pos.asLong());
				if (fill != null) {
					fills.add(fill);
					dataAfter.put(pos.asLong(), fill.copy());
				}
				// the same block in another state keeps what it holds unless it gets something else
				if (was.hasBlockEntity() && (fill != null || !was.is(becomes.getBlock()))) {
					CompoundTag copy = AreaCopies.take(chunks.of(pos), pos);
					if (copy != null) {
						dataBefore.put(pos.asLong(), copy);
					}
				}
			}
		}
		int contentsChanged = 0;
		for (Long2ObjectMap.Entry<Refill> entry : refills.long2ObjectEntrySet()) {
			// the other part of a block may have taken this cell along
			if (isNamed(BlockPos.of(entry.getLongKey())) || along.containsKey(entry.getLongKey())) {
				continue;
			}
			Refill refill = entry.getValue();
			contentsChanged++;
			dataAfter.put(entry.getLongKey(), refill.after());
			if (refill.before() != null) {
				dataBefore.put(entry.getLongKey(), refill.before());
			}
			if (refill.made() != null) {
				fills.add(refill.made());
			}
		}
		// a clock may stand as it did then and still be about to tick at another time
		Predicate<BlockPos> written = whole ? this::isSettled : this::isWritten;
		DueTicks ticksBefore = DueTicks.NONE;
		DueTicks ticksAfter = DueTicks.NONE;
		if (forWrite) {
			ticksBefore = DueTicks.read(level, chunks.all(), written);
			ticksAfter = ticks.only(written);
		}
		AreaCounts counts = new AreaCounts(changed, takenAway, contentsChanged, left.size(), containersLeft, blocksUnknown,
				creaturesReturned(), creaturesGone, beingsLeft, rewind != null ? rewind.players().size() : 0);
		beingsAfter.putAll(letOut);
		AreaDelta delta = new AreaDelta(cells, dataBefore, dataAfter, ticksBefore, ticksAfter, beingsBefore, beingsAfter,
				NotUndone.NOTHING);
		return new AreaChange(chunks, delta, List.copyOf(fills), written, this::isSettled, counts, handout, rewind);
	}

	/** Whether there is nothing in a cell but air or a liquid. */
	static boolean isEmpty(BlockState state) {
		return state.isAir() || state.getBlock() instanceof LiquidBlock;
	}

	private List<ChunkDelta> cells() {
		if (left.isEmpty() && along.isEmpty()) {
			return List.copyOf(wanted.values());
		}
		Map<ChunkPos, ChunkDelta.Collector> beside = new LinkedHashMap<>();
		for (Long2ObjectMap.Entry<BlockState> entry : along.long2ObjectEntrySet()) {
			BlockPos pos = BlockPos.of(entry.getLongKey());
			beside.computeIfAbsent(new ChunkPos(pos), chunk -> new ChunkDelta.Collector(chunk, minBuildHeight))
					.add(ChunkPage.pack(pos, minBuildHeight), chunks.state(pos), entry.getValue());
		}
		List<ChunkDelta> cells = new ArrayList<>();
		for (ChunkDelta chunk : wanted.values()) {
			ChunkDelta.Collector with = beside.remove(chunk.chunk);
			ChunkDelta kept = new ChunkDelta(chunk.chunk, minBuildHeight);
			for (int index = 0; index < chunk.size(); index++) {
				long pos = chunk.pos(index).asLong();
				if (left.contains(pos) || along.containsKey(pos)) {
					continue;
				}
				if (with != null) {
					with.add(chunk.cell(index), chunk.before(index), chunk.after(index));
				}
				else {
					kept.add(chunk.cell(index), chunk.before(index), chunk.after(index));
				}
			}
			ChunkDelta result = with != null ? with.sorted() : kept;
			if (result.size() > 0) {
				cells.add(result);
			}
		}
		for (ChunkDelta.Collector alone : beside.values()) {
			cells.add(alone.sorted());
		}
		return List.copyOf(cells);
	}

	private Map<EntityType<?>, Integer> creaturesReturned() {
		Map<EntityType<?>, Integer> byType = new HashMap<>();
		for (Map.Entry<UUID, EntityImage> being : beingsAfter.entrySet()) {
			if (!beingsBefore.containsKey(being.getKey()) || revived.contains(being.getKey())) {
				ResourceLocation id = ResourceLocation.tryParse(being.getValue().data().decode().getString("id"));
				BuiltInRegistries.ENTITY_TYPE.getOptional(id).ifPresent(type -> byType.merge(type, 1, Integer::sum));
			}
		}
		return byType;
	}
}
