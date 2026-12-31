package rotp.core.subsystems.history.apply;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import javax.annotation.Nullable;

import com.google.common.base.Suppliers;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;

import rotp.core.api.history.BlockCopy;
import rotp.core.api.history.WorldCopies;
import rotp.core.mechanics.standdisc.StandDiscItem;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.subsystems.ServerDuplicateCounter.StandHolders;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.area.SingleStacks;
import rotp.core.subsystems.history.copy.Halves;
import rotp.core.subsystems.history.image.ChunkImage;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.LevelImage;
import rotp.core.subsystems.history.image.SavedImage;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.items.MoveList;
import rotp.core.subsystems.history.items.MoveList.Side;
import rotp.core.subsystems.history.items.Origins;
import rotp.core.subsystems.history.items.ReturnedItems;
import rotp.core.subsystems.history.session.WholeWorldSessionImpl;
import rotp.core.subsystems.uniqueness.CreatureStandRegistry;
import rotp.core.subsystems.uniqueness.CreatureStandRegistry.Row;
import rotp.core.subsystems.uniqueness.CreatureStands;
import rotp.core.subsystems.uniqueness.PlayerStandRegistry;
import rotp.core.subsystems.uniqueness.StandFamilies;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

/**
 * What there is only one of, when the whole world goes back: somebody's Stand, in themselves or on a disc. Whoever the
 * rewind leaves as they are keeps the one they have, and it does not come back with whoever or whatever had it at the
 * mark. First it is told who stays, then it is asked about all that comes back, each once, and at last about what is
 * given back to those who stay. If nobody stays, or whoever does has got no such thing, all comes back as it was and is
 * not even looked at.
 *
 * <p>Under a square most of those who stay are strangers to it: nobody named them and they were never in it. Where
 * several may have one Stand at a time, one they have got since is their own and nobody goes without theirs for it. But
 * whoever a disc was made of since goes without that Stand as long as the disc is out there.</p>
 */
final class KeptStands {
	private static final byte[] DISCS_ID = StandDiscItem.PUT_OUT_TAG.getBytes(StandardCharsets.UTF_8);
	private static final String STACK = "stack";

	private final WholeWorldSessionImpl session;
	private final MinecraftServer server;
	private final MoveList moves;
	@Nullable private final Origins origins;
	@Nullable private final ReturnedItems returned;
	private final HolderLookup.Provider registries;
	/** Whom the caller named, without those added since: who was never in the square, or is proof against the rewind. */
	private final Set<UUID> named;
	private final Set<UUID> untouched;
	/** The record of all discs as it is before the rewind, and as it was at the mark. Under a square the first moves on. */
	private final StandHolders recordNow;
	private final Supplier<StandHolders> recordThen = Suppliers.memoize(this::recordAtTheMark);
	/** The discs on record before the rewind. */
	private final Set<UUID> discsNow;
	/** Who has which Stand before the rewind, those who are away too. */
	private final PlayerStandRegistry.Snapshot holdersNow;
	/** Which creature has which Stand before the rewind, those in unloaded chunks too. */
	private final Map<UUID, Row> creaturesNow;
	/** The beings {@link #stays(Entity)} was told of. */
	private final Set<UUID> beings = new HashSet<>();

	/** The discs that somebody or something that stays has, by id, with the Stand on each. */
	private final Map<UUID, ResourceLocation> discs = new HashMap<>();
	final Map<UUID, ResourceLocation> displacedDiscs = new HashMap<>();
	final Map<UUID, ResourceLocation> returningDiscs = new HashMap<>();
	/** How many Stands of a family those who stay have got since the mark, less those already left out for them. */
	private final Map<ResourceLocation, Integer> got = new HashMap<>();
	/** The same of strangers, where nobody goes without theirs for it. */
	private final Map<ResourceLocation, Integer> gotElsewhere = new HashMap<>();
	/** The families of the Stands that went onto a disc since the mark which is with strangers now, by whose they were. */
	private final Map<Object, Set<ResourceLocation>> onDiscs = new HashMap<>();
	/** The discs of the mark that were used since and come back with nobody. */
	private final Map<UUID, ResourceLocation> usedUp = new HashMap<>();

	/** @param untouched all who neither go back nor come back */
	KeptStands(HistoryRuntime runtime, WholeWorldSessionImpl session, Set<UUID> named, Set<UUID> untouched,
			@Nullable Origins origins, @Nullable ReturnedItems returned) {
		this.untouched = untouched;
		this.returned = returned;
		this.origins = origins;
		this.session = session;
		this.server = runtime.server;
		this.moves = runtime.items.moves.forMark(session);
		this.named = named;
		this.registries = server.registryAccess();
		this.recordNow = StandHolders.get(server);
		this.discsNow = recordNow.standsByDisc().keySet();
		this.holdersNow = PlayerStandRegistry.get(server).snapshot();
		this.creaturesNow = CreatureStandRegistry.get(server).rows();
	}

	/** Empty if the mark has none: then every disc counts as made since. */
	private StandHolders recordAtTheMark() {
		LevelImage overworld = session.levels.get(Level.OVERWORLD);
		SavedImage saved = overworld != null ? overworld.savedData.get(StandHolders.FILE_NAME) : null;
		TagBytes data = session.ofSquare() ? session.standHoldersAtMark() : saved != null ? saved.data() : null;
		return data != null ? StandHolders.load(data.decode(), registries) : new StandHolders();
	}

	// ---- who stays

	/** A player or another being. */
	void stays(Entity entity) {
		UUID uuid = entity.getUUID();
		EntityImage marked = (entity instanceof ServerPlayer ? session.players : session.ledger.marked).get(uuid);
		UUID atMark = session.ledger.turned.get(uuid);
		if (marked == null && atMark != null && untouched.contains(atMark)) {
			// a creature that has turned since and is not there twice had its Stand all along
			marked = session.ledger.marked.get(atMark);
		}
		CompoundTag now = dataOf(entity);
		TagBytes then = marked != null ? marked.data() : null;
		Map<ResourceLocation, Integer> more = new HashMap<>();
		boolean stranger = isStranger(entity);
		beings.add(uuid);
		if (stranger && !(entity instanceof ServerPlayer)) {
			hasGotSince(uuid);
		}
		else if (stranger) {
			// the record knows the Stand of every player, then and now
			add(more, recordNow.getHeld(uuid), 1);
			add(more, recordThen.get().getHeld(uuid), -1);
		}
		else {
			familiesIn(now).forEach(family -> more.merge(family, 1, Integer::sum));
			familiesIn(then != null ? then.decode() : null).forEach(family -> more.merge(family, -1, Integer::sum));
		}
		stays(now, then, more, stranger);
	}

	/** A block with something in it; a double chest is named by one of its halves. */
	void stays(GlobalPos place) {
		ServerLevel level = server.getLevel(place.dimension());
		BlockCopy copy = level != null ? WorldCopies.takeBlock(level, place.pos()) : null;
		if (copy != null) {
			boolean stranger = session.ofSquare() && !session.reaches(place.dimension(), new ChunkPos(place.pos()));
			stays(copy.data(), contentsThen(level, copy.pos()), new HashMap<>(), stranger);
			BlockPos other = Halves.other(copy.pos(), copy.state());
			BlockCopy half = other != null ? WorldCopies.takeBlock(level, other) : null;
			if (half != null) {
				stays(half.data(), contentsThen(level, half.pos()), new HashMap<>(), stranger);
			}
		}
	}

	/**
	 * The creatures that stay although nobody has told {@link #stays(Entity)} of them, in unloaded chunks too: under a square
	 * those that were never in it, or came to be in it and have left.
	 *
	 * @param live by id, everything in memory
	 */
	void othersStay(Map<UUID, Entity> live) {
		creaturesNow.keySet().stream().filter(uuid -> !beings.contains(uuid)
				&& (untouched.contains(uuid) || session.ofSquare() && isOutOfTheSquare(uuid, live.get(uuid)))).forEach(this::hasGotSince);
	}

	private boolean isOutOfTheSquare(UUID creature, @Nullable Entity now) {
		return session.ledger.created.contains(creature) ? EntityWork.isLeftOutThere(session, creature, now)
				: !session.ledger.marked.containsKey(creature) && !session.ledger.turned.containsKey(creature);
	}

	/** What a creature has got since the mark by the record, which knows only true users. Nobody else has that Stand then. */
	private void hasGotSince(UUID creature) {
		if (CreatureStands.count()) {
			Set<ResourceLocation> since = familiesOf(creaturesNow.get(creature));
			since.removeAll(familiesOf(session.creatureStandsAtMark().get(session.ledger.turned.getOrDefault(creature, creature))));
			since.forEach(family -> got.merge(family, 1, Integer::sum));
		}
	}

	private static Set<ResourceLocation> familiesOf(@Nullable Row creature) {
		return creature == null ? new HashSet<>() : creature.stands().stream().filter(stand -> !StandFamilies.isExempt(stand))
				.map(StandFamilies::identityOf).collect(Collectors.toCollection(HashSet::new));
	}

	/** A disc made since that lies out of the square. One of the mark comes back where it was then, whatever lies here. */
	void liesThere(Entity entity) {
		UUID disc = entity instanceof ItemEntity item ? StandDiscItem.discId(item.getItem()) : null;
		StandInstance stand = disc != null ? StandDiscItem.getStandInstance(((ItemEntity) entity).getItem()) : null;
		if (stand != null && (returned == null || !returned.returnsDisc(disc))
				&& isStranger(entity) && !discs.containsKey(disc) && !recordThen.get().isOnRecord(disc)
				&& !wentOnto(disc, stand.getStandId())) {
			hasGot(StandFamilies.identityOf(stand.getStandId()), 1, true);
		}
	}

	/**
	 * Whether it is known whose Stand went onto a disc made since the mark. Then nobody has got one by that. If whoever it
	 * was made of had no such Stand at the mark, they had it from somebody else, and nobody knows from whom.
	 */
	private boolean wentOnto(UUID disc, ResourceLocation stand) {
		ResourceLocation family = StandFamilies.identityOf(stand);
		Side madeOf = moves.firstGiver(session.movesAtMark(), form -> disc.equals(StandDiscItem.discId(form.stack(1))));
		EntityImage then = madeOf == null ? null
				: session.players.getOrDefault(madeOf.who(), session.ledger.marked.get(madeOf.who()));
		boolean wasTheirs = then != null && familiesIn(then.data().decode()).contains(family);
		if (wasTheirs) {
			onDiscs.computeIfAbsent(madeOf.who(), key -> new HashSet<>()).add(family);
		}
		return wasTheirs;
	}

	private boolean isStranger(Entity entity) {
		UUID uuid = entity.getUUID();
		return session.ofSquare() && !named.contains(uuid) && !(entity instanceof ServerPlayer
				? session.playersReached().contains(uuid)
				: session.ledger.marked.containsKey(uuid) || session.ledger.created.contains(uuid));
	}

	@Nullable
	private TagBytes contentsThen(ServerLevel level, BlockPos pos) {
		LevelImage image = session.levels.get(level.dimension());
		ChunkImage chunk = image != null ? image.chunks.get(ChunkPos.asLong(pos)) : null;
		return chunk != null ? chunk.blockEntities.get(pos.asLong()) : null;
	}

	/**
	 * What one of them has now, less what they had at the mark: a Stand that only went onto a disc or came from one of
	 * their own was not got.
	 *
	 * @param now  as saved; null for nothing
	 * @param then likewise
	 * @param more their own Stands now, less those at the mark, by family; the discs come in here
	 */
	private void stays(@Nullable CompoundTag now, @Nullable TagBytes then, Map<ResourceLocation, Integer> more,
			boolean stranger) {
		if (now != null) {
			SingleStacks.discs(now, registries).forEach((disc, stand) -> {
				if (returned != null && returned.returnsDisc(disc)) return;
				if (discs.put(disc, stand) == null && !recordThen.get().isOnRecord(disc)
						&& !(stranger && wentOnto(disc, stand))) {
					add(more, stand, 1);
				}
			});
		}
		if (then != null && then.contains(DISCS_ID)) {
			SingleStacks.discs(then.decode(), registries).forEach((disc, stand) -> {
				if (!recordNow.isOnRecord(disc)) {
					usedUp.put(disc, stand);
					add(more, stand, -1);
				}
			});
		}
		more.forEach((family, count) -> {
			if (count > 0) {
				hasGot(family, count, stranger);
			}
		});
	}

	private void hasGot(ResourceLocation family, int count, boolean stranger) {
		(stranger && !StandUniqueness.isOneAtATime(family) ? gotElsewhere : got).merge(family, count, Integer::sum);
	}

	private static void add(Map<ResourceLocation, Integer> families, @Nullable ResourceLocation stand, int count) {
		if (stand != null) {
			families.merge(StandFamilies.identityOf(stand), count, Integer::sum);
		}
	}

	@Nullable
	private static CompoundTag dataOf(Entity entity) {
		return entity instanceof ServerPlayer player ? EntityImages.savePlayer(player) : EntityImages.save(entity);
	}

	private static Set<ResourceLocation> familiesIn(@Nullable CompoundTag saved) {
		return saved == null ? Set.of()
				: StandUniqueness.savedStands(saved).stream().map(StandFamilies::identityOf).collect(Collectors.toSet());
	}

	// ---- what comes back

	/** A chunk of the mark as it comes back; the same image if nothing was left out. */
	@Nullable
	ChunkImage without(@Nullable ChunkImage marked) {
		ChunkImage then = marked != null && origins != null ? origins.without(marked) : marked;
		ChunkImage comes = then;
		if (then != null && isAnythingKept()) {
			for (Long2ObjectMap.Entry<TagBytes> entry : then.blockEntities.long2ObjectEntrySet()) {
				if (!entry.getValue().contains(DISCS_ID)) {
					continue;
				}
				CompoundTag saved = entry.getValue().decode();
				if (takeDiscsOut(saved)) {
					comes = comes == then ? then.copy() : comes;
					comes.blockEntities.put(entry.getLongKey(), TagBytes.of(saved));
				}
			}
		}
		return comes;
	}

	/**
	 * Somebody of the mark as they come back; the same image if nothing was left out.
	 *
	 * @param now their data before the rewind, for a Stand they still have is theirs; asked only if one of theirs could be
	 *            left out. It gives null if they are gone
	 * @return null for a lying stack that does not come back
	 */
	@Nullable
	EntityImage without(EntityImage marked, Supplier<CompoundTag> now) {
		EntityImage then = origins != null ? origins.without(marked) : marked;
		if (then == null) return null;
		if (!isAnythingKept() || got.isEmpty() && onDiscs.isEmpty() && !then.data().contains(DISCS_ID)) {
			return then;
		}
		CompoundTag saved = then.data().decode();
		Set<ResourceLocation> onDisc = onDiscs.getOrDefault(EntityImages.uuidOf(saved), Set.of());
		boolean stand = familiesIn(saved).stream()
				.anyMatch(family -> onDisc.contains(family) || got.getOrDefault(family, 0) > 0)
				&& StandUniqueness.takeStandsOut(saved, now.get(),
						theirs -> onDisc.contains(StandFamilies.identityOf(theirs)) || leaveOut(theirs));
		if (!takeDiscsOut(saved) && !stand) {
			return then;
		}
		boolean wasTheDisc = EntityType.by(saved).orElse(null) == EntityType.ITEM && !saved.contains("Item");
		return wasTheDisc ? null : new EntityImage(TagBytes.of(saved), then.dimension(), then.vehicle(), then.chunk());
	}

	/** A stack that is given back to whoever had parted with it, without the discs in it that nobody misses. */
	ItemStack without(ItemStack stack) {
		if (stack.getComponentsPatch().isEmpty()) {
			return stack;
		}
		CompoundTag holder = new CompoundTag();
		// the form alone: a count above that of one slot cannot be saved
		holder.put(STACK, stack.copyWithCount(1).save(registries));
		Map<UUID, ResourceLocation> leftOut = SingleStacks.discs(holder, registries);
		leftOut.entrySet().removeIf(disc -> isMissing(disc.getKey(), disc.getValue()));
		if (leftOut.isEmpty()) {
			return stack;
		}
		SingleStacks.takeOutDiscs(holder, registries, (disc, stand) -> leftOut.containsKey(disc));
		return ItemStack.parseOptional(registries, holder.getCompound(STACK)).copyWithCount(stack.getCount());
	}

	/**
	 * Whether a Stand is gone unless this disc is given back: not if somebody who stays has the disc, nor if the Stand
	 * is with its user again in another way. There are to be as many as at the mark, and one at least. A disc that is
	 * missing counts as given back from here on.
	 */
	private boolean isMissing(UUID disc, ResourceLocation stand) {
		if (discs.containsKey(disc)) {
			return false;
		}
		StandHolders record = StandHolders.get(server);
		// one that was on record at the mark and until the rewind was never used, so its Stand is nowhere else
		if (!discsNow.contains(disc) || !recordThen.get().isOnRecord(disc)) {
			ResourceLocation family = StandFamilies.identityOf(stand);
			// the record may name the disc itself, which has come back with nobody
			int others = count(record, family) + count(CreatureStandRegistry.get(server).rows(), family)
					- (record.isOnRecord(disc) ? 1 : 0) - gotElsewhere.getOrDefault(family, 0);
			if (others >= Math.max(count(recordThen.get(), family) + count(session.creatureStandsAtMark(), family), 1)) {
				return false;
			}
		}
		discs.put(disc, stand);
		record.putOnDisc(disc, stand);
		return true;
	}

	/** How many Stands of a family players have and discs keep. */
	private static int count(StandHolders record, ResourceLocation family) {
		return record.counter._serverWideCounter.entrySet().stream()
				.filter(stand -> StandFamilies.identityOf(stand.getKey()).equals(family))
				.mapToInt(stand -> stand.getValue().intValue()).sum();
	}

	private static int count(Map<UUID, Row> creatures, ResourceLocation family) {
		return CreatureStands.count()
				? (int) creatures.values().stream().filter(creature -> familiesOf(creature).contains(family)).count() : 0;
	}

	private boolean isAnythingKept() {
		return !discs.isEmpty() || !got.isEmpty() || !onDiscs.isEmpty();
	}

	private boolean takeDiscsOut(CompoundTag then) {
		return SingleStacks.takeOutDiscs(then, registries, (disc, stand) -> {
			if (discs.containsKey(disc)) {
				return true;
			}
			boolean isUsedUp = !recordNow.isOnRecord(disc) && leaveOut(stand);
			if (isUsedUp) {
				usedUp.put(disc, stand);
			}
			return isUsedUp;
		});
	}

	/** Whether this Stand is left out for one of its family that somebody who stays has got. */
	private boolean leaveOut(ResourceLocation stand) {
		ResourceLocation family = StandFamilies.identityOf(stand);
		int left = got.getOrDefault(family, 0);
		if (left > 0) {
			got.put(family, left - 1);
		}
		return left > 0;
	}

	/**
	 * Makes the record of all discs true of those that did not go back with it. That needs no inverse: a record that
	 * stayed says it already, and one that came back with the saved data goes as a whole if the rewind is taken back.
	 */
	void correctTheRecord() {
		StandHolders record = StandHolders.get(server);
		discs.forEach((disc, stand) -> {
			if (recordNow.isOnRecord(disc)) {
				record.putOnDisc(disc, stand);
			}
		});
		usedUp.forEach(record::takeFromDisc);
	}

	/**
	 * Under a square the record did not go back: takes off it the discs that went with what was taken back, and puts on
	 * it those that came with the mark. Surviving marks also follow discs into storage.
	 *
	 * @param before all that was there and has gone or been replaced, as saved
	 * @param after  all that came in its place, or was as at the mark
	 */
	void moveTheRecord(Supplier<List<CompoundTag>> before, Supplier<List<TagBytes>> after) {
		StandHolders record = StandHolders.get(server);
		Map<UUID, ResourceLocation> then = recordThen.get().standsByDisc();
		if (record.standsByDisc().equals(then)) {
			return;
		}
		Map<UUID, ResourceLocation> back = new HashMap<>(returningDiscs);
		after.get().stream().filter(data -> data.contains(DISCS_ID))
				.forEach(data -> back.putAll(SingleStacks.discs(data.decode(), registries)));
		before.get().forEach(saved -> displacedDiscs.putAll(SingleStacks.discs(saved, registries)));
		displacedDiscs.forEach((disc, stand) -> {
			if (!back.containsKey(disc) && !discs.containsKey(disc)) {
				record.takeFromDisc(disc, stand);
			}
		});
		back.keySet().retainAll(then.keySet());
		back.forEach(record::putOnDisc);
	}

	/** Under a square: somebody who went back and is away has the Stand of the mark again, and the record does not know it. */
	void recordAway(UUID uuid, CompoundTag saved) {
		StandHolders.get(server).setHeld(uuid,
				StandUniqueness.savedStands(saved).isEmpty() ? null : recordThen.get().getHeld(uuid));
	}

	/**
	 * Whoever stays and is away has what they had before the rewind, and the records of the mark do not know it: until
	 * their next login somebody else could get their Stand.
	 */
	void recordThoseAway(Set<UUID> untouched) {
		StandHolders record = StandHolders.get(server);
		for (UUID uuid : untouched) {
			if (server.getPlayerList().getPlayer(uuid) == null) {
				StandUniqueness.keepOffline(server, uuid, holdersNow.holdings().get(uuid));
				record.setHeld(uuid, recordNow.getHeld(uuid));
			}
		}
	}

	/** The same for the creatures' Stands. Under a square their record did not go back. */
	void recordCreatures(Set<UUID> untouched) {
		if (!session.ofSquare()) {
			CreatureStands.recordAnew(server, creaturesNow, untouched);
		}
		CreatureStands.settleThoseBack(server);
	}
}
