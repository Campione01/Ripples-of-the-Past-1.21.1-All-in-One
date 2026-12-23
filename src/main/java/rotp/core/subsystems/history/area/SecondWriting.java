package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaRules;
import rotp.core.api.time.TimeImmunities;
import rotp.core.api.time.TimeImmunities.Rewinder;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.history.apply.StandLinks;
import rotp.core.subsystems.history.area.Things.Thing;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.pending.PendingStore;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Makes a write once more after somebody has taken the whole world back to a moment before it: what the write had changed
 * is again what it had made of it, and all else stays as the rewind has left it. What people have done to it since the
 * write went with the rewind, like everything they did.
 *
 * <p>The record of the write knows nothing of what is here now. So one balance is drawn over all that is written: what
 * these blocks, creatures and players hold now, and nobody of them would have any more, stays where it is, or it lies
 * there. What finds no place to lie stays in its block with the block as it is. The balance says yes in doubt: rather is
 * something there twice than not at all. A write that left what the blocks held needs none, and leaves it again.</p>
 */
final class SecondWriting {
	private static final List<String> EXPERIENCE_TAGS = List.of(AreaBooks.EXPERIENCE_POINTS_TAG, "XpLevel", "XpP");

	/**
	 * What the rewind was.
	 *
	 * @param untouched whom it has left as they are
	 * @param players   the players it knew
	 * @param creatures the creatures and things that were there at the moment it went to, loaded now or not
	 */
	record Rewound(Set<UUID> untouched, Set<UUID> players, Set<UUID> creatures) {}

	/**
	 * @param change  what is written now
	 * @param record  what the write has changed as seen from now on, whose undo leads to the world as it is now
	 * @param offline the players who are not here, as they are after the write
	 */
	record Made(AreaChange change, AreaDelta record, Map<UUID, EntityImage> offline) {}

	private final AreaChunks chunks;
	private final ServerLevel level;
	private final HolderLookup.Provider registries;
	private final AreaHeader header;
	private final AreaRecords.Memory memory;
	private final AreaDelta written;
	private final Long2ObjectMap<ChunkDelta> cells;
	private final LongSet reached;
	private final Rewound rewound;
	private final NotTaken without;
	private final long gameTime;
	private final Rewinder writer;
	private final AreaPlanner planner;
	private final AreaStands stands;

	/** Blocks that hold already what the write had put into them, by packed position. */
	private final LongSet sameContents = new LongOpenHashSet();
	/** Who is already as the write had left them, as they are now. */
	private final Map<UUID, EntityImage> sameBeings = new LinkedHashMap<>();
	private final List<AreaChange.PlayerChange> online = new ArrayList<>();
	private final List<AreaChange.PlayerChange> offline = new ArrayList<>();
	private final Set<UUID> standsOut = new LinkedHashSet<>();
	private final List<AreaGifts.Gift> gifts = new ArrayList<>();
	private boolean foundNoPlace;
	private boolean leavesMore;

	private SecondWriting(AreaChunks chunks, AreaRecords.Stored write, AreaDelta written, LongSet reached, Rewound rewound,
			NotTaken without) {
		this.chunks = chunks;
		this.level = chunks.level;
		this.registries = level.registryAccess();
		this.header = write.header;
		this.memory = write.memory();
		this.written = written;
		this.cells = written.byChunk();
		this.reached = reached;
		this.rewound = rewound;
		this.without = without;
		this.gameTime = header.entry().gameTime();
		this.writer = header.writer();
		this.planner = new AreaPlanner(chunks, AreaRules.NONE, writer, gameTime,
				pos -> isReached(pos) && before(cells, pos) != null, this::dataAsWritten, header.whole(), without, true);
		this.stands = new AreaStands(level.getServer(), this::discsHere);
	}

	/**
	 * Changes nothing yet.
	 *
	 * @param chunks  all that the place and the write need
	 * @param written the record of the write
	 * @param reached the chunks of the write that the rewind has taken back, packed
	 * @param without what an earlier try of the same was refused; gets what found no place
	 */
	static Made make(AreaChunks chunks, AreaRecords.Stored write, AreaDelta written, LongSet reached, Rewound rewound,
			NotTaken without) {
		while (true) {
			SecondWriting again = new SecondWriting(chunks, write, written, reached, rewound, without);
			AreaChange change = again.plan();
			if (!again.foundNoPlace) {
				return new Made(change, again.record(change), again.offline.stream()
						.collect(Collectors.toMap(AreaChange.PlayerChange::uuid, AreaChange.PlayerChange::after)));
			}
			if (!again.leavesMore) {
				throw new IllegalStateException("Something finds no place, and nothing is left that could keep it");
			}
		}
	}

	private AreaChange plan() {
		blocks();
		contents();
		beings();
		players();
		AreaGifts.Handout handout = new AreaGifts.Handout(List.of(), gifts, Map.of());
		return header.whole() ? balanced(planner.finish(written.ticksAfter(), handout,
				AreaChange.Rewind.again(gameTime, online, standsOut, memory.kept()))) : planner.finish(written.ticksAfter());
	}

	private boolean isReached(BlockPos pos) {
		return reached.contains(ChunkPos.asLong(pos));
	}

	/** What stood in a cell before it was written; null for a cell that is not among these. */
	@Nullable
	private static BlockState before(Long2ObjectMap<ChunkDelta> cells, BlockPos pos) {
		ChunkDelta part = cells.get(ChunkPos.asLong(pos));
		int index = part != null ? part.indexOf(pos) : -1;
		return index >= 0 ? part.before(index) : null;
	}

	// ---- blocks

	private void blocks() {
		for (ChunkDelta part : written.cells()) {
			if (!reached.contains(part.chunk.toLong())) {
				continue;
			}
			LevelChunk chunk = chunks.at(part.chunk);
			for (int index = 0; index < part.size(); index++) {
				BlockPos pos = part.pos(index);
				if (level.isOutsideBuildHeight(pos)) {
					continue;
				}
				BlockState now = chunk.getBlockState(pos);
				BlockState becomes = part.after(index);
				if (now == becomes || now.isAir() && becomes.isAir()) {
					continue;
				}
				if (keepsItsStore(chunk, pos)) {
					planner.leave(pos);
				}
				else {
					planner.want(chunk, pos, now, becomes);
				}
			}
		}
	}

	/** See {@link UncountedStorage}. */
	private boolean keepsItsStore(LevelChunk chunk, BlockPos pos) {
		if (!header.whole() || !UncountedStorage.isPossible(chunk.getBlockState(pos))) {
			return false;
		}
		CompoundTag present = AreaCopies.take(chunk, pos);
		CompoundTag saved = written.dataAfter().get(pos.asLong());
		return present != null && UncountedStorage.hasChanged(level, chunk, pos, saved, present);
	}

	/** Null if the write had put nothing into it. */
	@Nullable
	private CompoundTag dataAsWritten(BlockPos pos, List<ItemStack> noRoom) {
		CompoundTag saved = written.dataAfter().get(pos.asLong());
		if (saved == null) {
			return null;
		}
		CompoundTag copy = saved.copy();
		stands.takeDiscsOut(copy);
		CompoundTag present = AreaCopies.take(chunks.of(pos), pos);
		StandProofHistory.turnBack(copy, present != null ? present : new CompoundTag(), registries, noRoom);
		return copy;
	}

	/** Blocks that stand here as they stood after the write, and may hold something else. */
	private void contents() {
		for (Long2ObjectMap.Entry<CompoundTag> held : written.dataAfter().long2ObjectEntrySet()) {
			BlockPos pos = BlockPos.of(held.getLongKey());
			if (!isReached(pos) || level.isOutsideBuildHeight(pos) || planner.isNamed(pos)) {
				continue;
			}
			if (!header.whole()) {
				sameContents.add(held.getLongKey());
				continue;
			}
			LevelChunk chunk = chunks.at(new ChunkPos(pos));
			CompoundTag present = AreaCopies.take(chunk, pos);
			// the write had only filled a block that stands here no more: nobody knows which one it was
			if (present == null || !present.getString("id").equals(held.getValue().getString("id"))) {
				continue;
			}
			if (keepsItsStore(chunk, pos)) {
				planner.leave(pos);
				continue;
			}
			List<ItemStack> noRoom = new ArrayList<>();
			CompoundTag becomes = dataAsWritten(pos, noRoom);
			if (becomes.equals(present) && noRoom.isEmpty()) {
				sameContents.add(held.getLongKey());
			}
			else {
				planner.refill(chunk, pos, present, becomes, noRoom);
			}
		}
	}

	// ---- creatures, things and players

	private boolean isLeftAlone(UUID being, long chunk) {
		return !reached.contains(chunk) || rewound.untouched().contains(being) || without.contains(being)
				|| TimeImmunities.exemptFromRewind(level, being, gameTime, writer);
	}

	private void beings() {
		Set<UUID> going = new HashSet<>();
		written.beingsBefore().forEach((uuid, image) -> {
			Entity entity = written.beingsAfter().containsKey(uuid) || isLeftAlone(uuid, image.chunk()) ? null
					: level.getEntity(uuid);
			EntityImage now = entity != null && chunks.of(entity.blockPosition()) != null ? AreaCopies.take(entity) : null;
			if (now != null) {
				planner.take(entity, now);
				going.add(uuid);
			}
		});
		Map<UUID, EntityImage> coming = new LinkedHashMap<>();
		Map<Entity, AreaCopies.Present> goingBack = new LinkedHashMap<>();
		written.beingsAfter().forEach((uuid, image) -> {
			if (isLeftAlone(uuid, image.chunk())) {
				return;
			}
			Entity entity = level.getEntity(uuid);
			if (entity == null) {
				// one who was there then and is not loaded, or is in another dimension, comes back from there
				if (rewound.creatures().contains(uuid) || NotedBeings.find(level.getServer(), uuid) != null) {
					return;
				}
				EntityImage comes = AreaCopies.returning(level, image, other -> going.contains(other.getUUID()),
						copy -> stands.takeOut(copy, null));
				if (comes != null) {
					coming.put(uuid, comes);
				}
				else {
					planner.beingsLeft++;
				}
				return;
			}
			AreaCopies.Present present = chunks.of(entity.blockPosition()) != null ? AreaCopies.compare(entity, image) : null;
			if (present == null) {
				return;
			}
			if (present.asThen() || !header.whole() && entity.isAlive()) {
				sameBeings.put(uuid, present.image());
			}
			else {
				goingBack.put(entity, present);
			}
		});
		Set<UUID> all = new HashSet<>(coming.keySet());
		goingBack.keySet().forEach(entity -> all.add(entity.getUUID()));
		coming.forEach((uuid, image) -> planner.bring(uuid, AreaCopies.seated(level, image, all)));
		goingBack.forEach((entity, present) -> {
			UUID uuid = entity.getUUID();
			EntityImage image = AreaCopies.without(written.beingsAfter().get(uuid),
					copy -> stands.takeOut(copy, present.saved()));
			planner.exchange(uuid, present.image(), AreaCopies.seated(level, image, all), !entity.isAlive());
			noteStand(entity);
		});
	}

	private void noteStand(Entity entity) {
		if (entity instanceof LivingEntity living && StandLinks.isOut(living)) {
			standsOut.add(entity.getUUID());
		}
	}

	/** Who went back with the write goes back to what it had left of them. Who is not here does so when they come. */
	private void players() {
		memory.images().forEach((uuid, image) -> {
			ServerPlayer player = playerWhoGoesBack(uuid);
			EntityImage waiting = player == null && goesBackLater(uuid) ? waitingImage(uuid) : null;
			AreaCopies.Present present = player != null ? AreaCopies.compare(player, image) : null;
			if (present != null && !present.asThen()) {
				List<ItemStack> noRoom = new ArrayList<>();
				online.add(new AreaChange.PlayerChange(uuid, present.image(), asLeft(image, present.saved(), noRoom)));
				noRoom.forEach(stack -> gifts.add(new AreaGifts.Gift(uuid, stack)));
				noteStand(player);
			}
			else if (waiting != null) {
				// what has no room was theirs after the write only: nobody misses it here
				offline.add(new AreaChange.PlayerChange(uuid, waiting,
						asLeft(image, waiting.data().decode(), new ArrayList<>())));
			}
		});
	}

	@Nullable
	private ServerPlayer playerWhoGoesBack(UUID uuid) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(uuid);
		return player != null && isRewound(uuid) && !player.isSpectator()
				&& !TimeImmunities.exemptFromRewind(player, gameTime, writer) ? player : null;
	}

	private boolean goesBackLater(UUID uuid) {
		return level.getServer().getPlayerList().getPlayer(uuid) == null && isRewound(uuid)
				&& !TimeImmunities.exemptFromRewind(level, uuid, gameTime, writer);
	}

	private boolean isRewound(UUID player) {
		return rewound.players().contains(player) && !rewound.untouched().contains(player) && !without.contains(player);
	}

	/** What the rewind has kept for a player who was not here; null for nothing. */
	@Nullable
	private EntityImage waitingImage(UUID player) {
		PendingStore store = PendingStore.existingGlobal(level.getServer());
		return store != null ? store.player(player) : null;
	}

	/** A player as the write had left them, but with the Stand they have now and with no less experience. */
	private EntityImage asLeft(EntityImage image, CompoundTag present, List<ItemStack> noRoom) {
		CompoundTag saved = AreaCopies.withLooseStacks(image, registries, noRoom).data().decode();
		stands.takeDiscsOut(saved);
		// a Stand is where the rewind has put it: it may be somebody else's now
		AttachmentHistory.keepCurrent(saved, present, Stream.of(ModDataAttachmentTypes.STAND_POWER.get(),
				ModDataAttachmentTypes.STAND_SLOTS.get()).map(NeoForgeRegistries.ATTACHMENT_TYPES::getKey).map(String::valueOf)
				.collect(Collectors.toSet()));
		if (present.getInt(AreaBooks.EXPERIENCE_POINTS_TAG) > saved.getInt(AreaBooks.EXPERIENCE_POINTS_TAG)) {
			EXPERIENCE_TAGS.forEach(name -> saved.put(name, present.get(name).copy()));
		}
		return new EntityImage(TagBytes.of(saved), image.dimension(), image.vehicle(), image.chunk());
	}

	/** Every disc that is now in or with something that is written over, by its id. */
	private Set<UUID> discsHere() {
		List<CompoundTag> all = new ArrayList<>();
		for (Map<UUID, EntityImage> beings : List.of(written.beingsBefore(), written.beingsAfter())) {
			beings.forEach((uuid, image) -> {
				Entity entity = isLeftAlone(uuid, image.chunk()) ? null : level.getEntity(uuid);
				all.add(entity != null ? AreaCopies.takeData(entity) : null);
			});
		}
		for (UUID uuid : memory.images().keySet()) {
			ServerPlayer player = playerWhoGoesBack(uuid);
			EntityImage waiting = player == null && goesBackLater(uuid) ? waitingImage(uuid) : null;
			all.add(player != null ? AreaCopies.takeData(player) : waiting != null ? waiting.data().decode() : null);
		}
		for (ChunkPos pos : header.chunks()) {
			LevelChunk chunk = reached.contains(pos.toLong()) ? chunks.at(pos) : null;
			for (BlockPos block : chunk != null ? chunk.getBlockEntitiesPos() : Set.<BlockPos>of()) {
				boolean isWritten = before(cells, block) != null || written.dataAfter().containsKey(block.asLong());
				if (isWritten && !planner.isLeftAlone(block) && !keepsItsStore(chunk, block)) {
					all.add(AreaCopies.take(chunk, block));
				}
			}
		}
		Set<UUID> discs = new HashSet<>();
		for (CompoundTag saved : all) {
			if (saved != null) {
				discs.addAll(SingleStacks.discs(saved, registries).keySet());
			}
		}
		return discs;
	}

	// ---- the balance

	private AreaChange balanced(AreaChange change) {
		Accounts accounts = new Accounts(change, without, header.id() + "/" + header.number());
		bookPlayers(accounts);
		change.delta().cells().forEach(part -> bookBlocks(accounts, part));
		for (long block : accounts.blocks()) {
			accounts.book(accounts.moreIn(block), Things.Holder.CONTAINER,
					(thing, count) -> leaveIf(accounts.keepIn(block, thing, count), () -> without.leave(BlockPos.of(block))));
		}
		bookGoers(accounts, change.delta());
		bookComers(accounts, change.delta());
		accounts.giveUpDiscs();
		accounts.keepTheRest();
		return accounts.balanced(Map.of(), NotUndone.NOTHING);
	}

	/** @param noPlace how many of something found none, so that what has them stays as it is */
	private void leaveIf(long noPlace, Supplier<Boolean> leave) {
		if (noPlace > 0L) {
			foundNoPlace = true;
			leavesMore |= leave.get();
		}
	}

	private void bookPlayers(Accounts accounts) {
		for (AreaChange.PlayerChange player : online) {
			Map<Thing, Long> more = moreWith(accounts, player);
			gifts.stream().filter(gift -> gift.player().equals(player.uuid()))
					.forEach(gift -> accounts.things.add(more, gift.stack(), -1));
			accounts.book(more, Things.Holder.PLAYER, (thing, count) -> accounts.give(player.uuid(), thing, count));
		}
		for (AreaChange.PlayerChange player : offline) {
			ListTag at = player.after().data().decode().getList("Pos", Tag.TAG_DOUBLE);
			Vec3 spot = new Vec3(at.getDouble(0), at.getDouble(1), at.getDouble(2));
			accounts.book(moreWith(accounts, player), Things.Holder.PLAYER,
					(thing, count) -> leaveIf(accounts.layDown(player.uuid().toString(), spot, thing, count),
							() -> without.leave(player.uuid())));
		}
	}

	private static Map<Thing, Long> moreWith(Accounts accounts, AreaChange.PlayerChange player) {
		Map<Thing, Long> more = accounts.things.in(AttachmentHistory.playerSnapshot(player.before().data().decode()));
		accounts.takeOff(more, accounts.things.in(AttachmentHistory.playerSnapshot(player.after().data().decode())));
		return more;
	}

	/** A block that comes pays for nothing, or a wall would vanish into a house that is built of the same stones. */
	private void bookBlocks(Accounts accounts, ChunkDelta part) {
		Map<Thing, Long> more = new LinkedHashMap<>();
		Map<Thing, BlockPos> spots = new HashMap<>();
		for (int index = 0; index < part.size(); index++) {
			BlockPos pos = part.pos(index);
			if (isOwed(pos, part.before(index))) {
				accounts.things.compare(part.before(index), part.after(index), (thing, count) -> {
					if (count > 0L) {
						more.merge(thing, count, Long::sum);
						spots.putIfAbsent(thing, pos);
					}
				});
			}
		}
		accounts.book(more, Things.Holder.CONTAINER, (thing, count) -> leaveIf(
				accounts.layDown(part.chunk.toString(), Vec3.atCenterOf(spots.get(thing)), thing, count),
				() -> leaveAll(accounts, part, thing)));
	}

	/**
	 * Whether somebody would miss a block that goes. If the write had found the very same one here, it knew already whose it
	 * was: it has handed them one, or nobody had set it.
	 */
	private boolean isOwed(BlockPos pos, BlockState now) {
		NotUndone.Held handed = written.notUndone().cells().get(pos.asLong());
		return !AreaPlanner.isEmpty(now) && (now != before(cells, pos) || handed != null && !isStillWith(handed));
	}

	/** Whether the rewind has left them what the write had handed them. */
	private boolean isStillWith(NotUndone.Held handed) {
		return handed.player() != null && rewound.untouched().contains(handed.player());
	}

	private boolean leaveAll(Accounts accounts, ChunkDelta part, Thing thing) {
		boolean more = false;
		for (int index = 0; index < part.size(); index++) {
			if (accounts.things.of(part.before(index)).thing() == thing) {
				more |= without.leave(part.pos(index));
			}
		}
		return more;
	}

	/** Who goes or goes back, with all that is on them, unless the write knew that nobody misses it. */
	private void bookGoers(Accounts accounts, AreaDelta delta) {
		delta.beingsBefore().forEach((uuid, image) -> {
			EntityImage then = delta.beingsAfter().get(uuid);
			NotUndone.Held held = then == null ? written.notUndone().beings().get(uuid) : null;
			if (held != null && held.player() == null) {
				return;
			}
			CompoundTag saved = image.data().decode();
			Map<Thing, Long> more = accounts.things.on(then != null ? AttachmentHistory.entitySnapshot(saved) : saved);
			accounts.takeOff(more, accounts.things.on(then != null ? then.data().decode() : null));
			Entity entity = level.getEntity(uuid);
			if (held != null && !isStillWith(held)) {
				accounts.things.add(more, AreaCopies.asItem(entity), 1);
			}
			accounts.book(more, Things.Holder.CONTAINER, (thing, count) -> leaveIf(
					accounts.layDown(uuid.toString(), entity.position(), thing, count), () -> without.leave(uuid)));
		});
	}

	/** What was in a bag or a chest now may be what lies or stands here after the write. A creature is no such thing. */
	private void bookComers(Accounts accounts, AreaDelta delta) {
		delta.beingsAfter().forEach((uuid, image) -> {
			if (delta.beingsBefore().containsKey(uuid)) {
				return;
			}
			CompoundTag saved = image.data().decode();
			Map<Thing, Long> fewer = new HashMap<>();
			accounts.takeOff(fewer, accounts.things.on(saved));
			if (!AreaCopies.isCreature(level, image)) {
				accounts.things.add(fewer, AreaCopies.asItem(level, saved), -1);
				accounts.book(fewer, Things.Holder.CONTAINER, (thing, count) -> {});
			}
		});
	}

	// ---- the record

	/**
	 * What the write has changed as seen from now on. What it had made already is in it with nothing to undo, for the write
	 * holds it all the same; what stays as it is now has fallen out of it.
	 */
	private AreaDelta record(AreaChange change) {
		AreaDelta delta = change.delta();
		Long2ObjectMap<ChunkDelta> now = delta.byChunk();
		List<ChunkDelta> all = new ArrayList<>();
		for (ChunkDelta part : written.cells()) {
			ChunkDelta both = both(part, now.get(part.chunk.toLong()), change.settled());
			if (both.size() > 0) {
				all.add(both);
			}
		}
		delta.cells().stream().filter(part -> !cells.containsKey(part.chunk.toLong())).forEach(all::add);

		Long2ObjectMap<CompoundTag> dataBefore = new Long2ObjectLinkedOpenHashMap<>(delta.dataBefore());
		Long2ObjectMap<CompoundTag> dataAfter = new Long2ObjectLinkedOpenHashMap<>(delta.dataAfter());
		written.dataBefore().forEach((pos, saved) -> {
			if (!isReached(BlockPos.of(pos))) {
				dataBefore.putIfAbsent(pos.longValue(), saved);
			}
		});
		written.dataAfter().forEach((pos, saved) -> {
			if (!isReached(BlockPos.of(pos)) || sameContents.contains(pos.longValue())) {
				dataAfter.putIfAbsent(pos.longValue(), saved);
			}
		});

		Map<UUID, EntityImage> beingsBefore = new LinkedHashMap<>(delta.beingsBefore());
		Map<UUID, EntityImage> beingsAfter = new LinkedHashMap<>(delta.beingsAfter());
		beingsBefore.putAll(sameBeings);
		sameBeings.keySet().forEach(uuid -> beingsAfter.put(uuid, written.beingsAfter().get(uuid)));
		addUnreached(written.beingsBefore(), beingsBefore);
		addUnreached(written.beingsAfter(), beingsAfter);

		Predicate<BlockPos> unreached = pos -> !isReached(pos);
		return new AreaDelta(List.copyOf(all), dataBefore, dataAfter,
				delta.ticksBefore().and(written.ticksBefore().only(unreached)),
				delta.ticksAfter().and(written.ticksAfter().only(unreached)), beingsBefore, beingsAfter,
				notUndone(now, beingsBefore.keySet()));
	}

	/** A cell that is written now, or else one that the write had written, if it holds that. */
	private ChunkDelta both(ChunkDelta part, @Nullable ChunkDelta now, Predicate<BlockPos> settled) {
		boolean isReached = reached.contains(part.chunk.toLong());
		ChunkDelta both = new ChunkDelta(part.chunk, part.minBuildHeight);
		int next = 0;
		for (int index = 0; index < part.size(); index++) {
			int cell = part.cell(index);
			next = copy(now, next, cell, both);
			if (both.size() > 0 && both.cell(both.size() - 1) == cell) {
				continue;
			}
			if (!isReached) {
				both.add(cell, part.before(index), part.after(index));
			}
			else if (settled.test(part.pos(index))) {
				both.add(cell, part.after(index), part.after(index));
			}
		}
		copy(now, next, Integer.MAX_VALUE, both);
		return both;
	}

	/**
	 * Copies cells from an index on up to a last one.
	 *
	 * @return the index of the first that was not copied
	 */
	private static int copy(@Nullable ChunkDelta from, int index, int last, ChunkDelta into) {
		int next = index;
		while (from != null && next < from.size() && from.cell(next) <= last) {
			into.add(from.cell(next), from.before(next), from.after(next));
			next++;
		}
		return next;
	}

	private void addUnreached(Map<UUID, EntityImage> from, Map<UUID, EntityImage> into) {
		from.forEach((uuid, image) -> {
			if (!reached.contains(image.chunk())) {
				into.putIfAbsent(uuid, image);
			}
		});
	}

	/** What was known of a block that goes holds as long as it is the same one that goes. */
	private NotUndone notUndone(Long2ObjectMap<ChunkDelta> now, Set<UUID> beingsBefore) {
		Long2ObjectMap<NotUndone.Held> stays = new Long2ObjectLinkedOpenHashMap<>();
		written.notUndone().cells().forEach((packed, held) -> {
			BlockPos pos = BlockPos.of(packed);
			if (!isReached(pos) || before(now, pos) != null && before(now, pos) == before(cells, pos)) {
				stays.put(packed.longValue(), held);
			}
		});
		Map<UUID, NotUndone.Held> away = new LinkedHashMap<>(written.notUndone().beings());
		away.keySet().retainAll(beingsBefore);
		return new NotUndone(stays, away);
	}
}
