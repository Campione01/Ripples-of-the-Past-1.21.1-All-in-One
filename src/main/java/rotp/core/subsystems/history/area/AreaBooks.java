package rotp.core.subsystems.history.area;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongPredicate;
import java.util.function.ObjLongConsumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToLongBiFunction;
import java.util.function.ToLongFunction;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.google.common.base.Suppliers;
import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaShape;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.effect.StandEffectInstance;
import rotp.core.subsystems.history.apply.OpenMenus;
import rotp.core.subsystems.history.area.Things.Kind;
import rotp.core.subsystems.history.area.Things.Thing;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.AttachmentHistory;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.uniqueness.StandFamilies;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Settles whose the things are when a place goes back to a moment. Blocks, creatures and players who go back hold again
 * what they held then, and what they hold now beyond that would be gone. So that nothing is lost:
 * <ul>
 * <li>What a player has put into something that goes back is handed to them: a stack in a chest, a block they placed, a
 * boat they set down. Never more than they have parted with there, going by the time ({@link Turnover}).</li>
 * <li>What was made here since goes with what it was made of: the drops of a block or a creature that is back, what
 * somebody who goes back has crafted, what a furnace has smelted.</li>
 * <li>Anything else came from elsewhere. It stays with whoever has it, on top of what they held then, and if that is gone
 * itself, lies where it stood. What somebody who goes back has brought with them is theirs before anybody's claim.</li>
 * </ul>
 * Nothing is taken from anybody who stays: what they have carried out they keep, and the place has it again as well.
 */
final class AreaBooks {
	private static final Logger LOGGER = LogUtils.getLogger();

	/**
	 * Somebody or something that holds other things now than after the write.
	 *
	 * @param more      now minus after the write
	 * @param keepOnTop lets it have so many of a thing after the write as well
	 */
	private record Account(Map<Thing, Long> more, ObjLongConsumer<Thing> keepOnTop) {}

	/**
	 * A way to find again what a player has parted with.
	 *
	 * @param due   how many of a thing they may have back
	 * @param as    which thing it is where it is now; null for none
	 * @param there how many of that there are for them
	 */
	private record Claim(ToLongBiFunction<PlayerLosses, Thing> due, UnaryOperator<Thing> as,
			ToLongBiFunction<PlayerLosses, Thing> there) {}

	private final AreaChange change;
	private final AreaDelta delta;
	private final AreaChange.Rewind rewind;
	private final AreaShape shape;
	private final Trail trail;
	private final List<Trail.Past> past;
	private final long tick;
	private final Map<UUID, ComingsAndGoings.Since> since;
	private final NotTaken without;
	private final Predicate<UUID> isBackAsBefore;
	private final ServerLevel level;
	private final AABB reach;
	private final Things things;
	private final Map<UUID, List<Trail.Sighting>> seen;

	private final Map<UUID, Map<Thing, Long>> ofPlayers = new LinkedHashMap<>();
	/** What the data of players who stay loses with this write, for it is a record of somebody who goes with it. */
	private final Map<UUID, Map<Thing, Long>> ofRecords = new HashMap<>();
	/** What those were made of. */
	private final Map<Thing, Long> sources = new HashMap<>();
	private final List<Account> accounts = new ArrayList<>();
	/** The Stands on the discs that are there after the write. */
	private final Set<ResourceLocation> standsOnDiscs = new HashSet<>();
	/** How many the place has parted with since that no player has come by. */
	private final Map<Kind, Long> goneOtherwise = new HashMap<>();
	/** By what they make, the recipes that somebody can carry out at once and that no crafting table knows. */
	private final Supplier<Map<Item, List<Recipe<?>>>> recipesByHand = Suppliers.memoize(this::recipesByHand);

	private final List<AreaGifts.Gift> gifts;
	/** Of those, what players have back that they had put into the place, with all that is in it. */
	private final Map<UUID, Map<Thing, Long>> handedBack = new LinkedHashMap<>();
	/** Who goes and is there again as who they were, or as what they were made of. */
	private final Set<UUID> backOtherwise = new HashSet<>();
	/** What blocks keep on top, by packed position. */
	private final Long2ObjectMap<List<ItemStack>> onTop = new Long2ObjectLinkedOpenHashMap<>();
	private final Map<UUID, EntityImage> laidDown = new LinkedHashMap<>();
	private long lost;

	/**
	 * @param change         a finished plan
	 * @param past           the chunks of the place, all at the moment of the same tick
	 * @param since          what happened to creatures and things after it
	 * @param without        what an earlier try of the same write was refused
	 * @param isBackAsBefore whether somebody who goes is in the place again all the same, as who they were at the moment
	 */
	AreaBooks(AreaChange change, AreaShape shape, Trail trail, List<Trail.Past> past,
			Map<UUID, ComingsAndGoings.Since> since, NotTaken without, Predicate<UUID> isBackAsBefore) {
		this.change = change;
		this.delta = change.delta();
		this.rewind = change.rewind();
		this.shape = shape;
		this.trail = trail;
		this.past = past;
		this.tick = past.getFirst().moment().tick;
		this.since = since;
		this.without = without;
		this.isBackAsBefore = isBackAsBefore;
		this.level = change.chunks().level;
		this.reach = shape.bounds().inflate(OpenMenus.REACH_BLOCKS);
		this.things = new Things(level.registryAccess());
		this.seen = trail.seenSince(level, tick, true);
		this.gifts = new ArrayList<>(change.handout().stacks());
	}

	/** @return a plan of its own; the given one is not changed */
	AreaChange balance() {
		bookPlayers();
		bookBlocks();
		bookContents();
		bookBeings();
		if (things.all().stream().anyMatch(thing -> thing.kind.gained() > 0L)) {
			giveUpDiscs();
			settle();
		}
		ComingsAndGoings comings = trail.comings();
		NotUndone notUndone = new UndoBooks(things, delta, accounts.stream().map(Account::more).toList(), ofPlayers, handedBack)
				.find(level, comings.buildersAfter(level.dimension(), tick), backOtherwise, made());
		return balanced(new AreaGifts.Handout(List.of(), gifts, experienceFromElsewhere()), notUndone);
	}

	// ---- who holds more now than after the write

	private void bookPlayers() {
		for (AreaChange.PlayerChange player : change.players()) {
			Map<Thing, Long> more = things.in(AttachmentHistory.playerSnapshot(player.before().data().decode()));
			takeOff(more, things.in(player.after().data().decode()));
			ofPlayers.put(player.uuid(), more);
		}
		for (AreaGifts.Gift gift : gifts) {
			things.add(ofPlayers.get(gift.player()), gift.stack(), -1);
		}
		// what they crafted or traded goes, and what they gave for it is theirs again
		for (ComingsAndGoings.Exchange exchange : trail.comings().exchangesAfter(tick)) {
			Map<Thing, Long> more = ofPlayers.get(exchange.player());
			if (more != null) {
				exchange.got().forEach(stack -> things.add(more, stack, -1));
				exchange.given().forEach(stack -> things.add(more, stack, 1));
			}
		}
		ofPlayers.forEach((uuid, more) -> book(more, Things.Holder.PLAYER, (thing, count) -> give(uuid, thing, count)));
	}

	private void bookBlocks() {
		for (ChunkDelta chunk : delta.cells()) {
			for (int index = 0; index < chunk.size(); index++) {
				things.compare(chunk.before(index), chunk.after(index),
						(thing, more) -> things.book(thing, more, Things.Holder.PLACE));
			}
		}
	}

	private void bookContents() {
		Map<BlockPos, AreaCopies.Made> fills = fills();
		LongSet holders = new LongLinkedOpenHashSet(delta.dataBefore().keySet());
		holders.addAll(delta.dataAfter().keySet());
		for (long packed : holders) {
			BlockPos pos = BlockPos.of(packed);
			CompoundTag now = delta.dataBefore().get(packed);
			CompoundTag then = delta.dataAfter().get(packed);
			AreaCopies.Made fill = fills.get(pos);
			Map<Thing, Long> more = things.in(now);
			takeOff(more, things.in(then));
			if (fill != null) {
				fill.noRoom().forEach(stack -> things.add(more, stack, -1));
			}
			boolean stays = fill != null && now != null && now.getString("id").equals(then.getString("id"));
			book(more, hadLoot(then) ? Things.Holder.PLACE : Things.Holder.CONTAINER, (thing, count) -> {
				if (stays) {
					onTop.computeIfAbsent(packed, key -> new ArrayList<>()).addAll(stacks(thing, count));
				}
				else {
					layDown(pos.toShortString(), new Vec3(pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5), thing, count);
				}
			});
		}
	}

	private Map<BlockPos, AreaCopies.Made> fills() {
		Map<BlockPos, AreaCopies.Made> fills = new LinkedHashMap<>();
		change.fills().forEach(fill -> fills.put(fill.pos(), fill));
		return fills;
	}

	/** Nobody had looked into it then: what has come out of it since is no more anybody's than it was. */
	private static boolean hadLoot(@Nullable CompoundTag then) {
		return then != null && then.contains(RandomizableContainer.LOOT_TABLE_TAG, Tag.TAG_STRING);
	}

	private void bookBeings() {
		Map<UUID, StandEffectInstance> records = records();
		Set<UUID> beings = new LinkedHashSet<>(delta.beingsBefore().keySet());
		beings.addAll(delta.beingsAfter().keySet());
		for (UUID uuid : beings) {
			EntityImage before = delta.beingsBefore().get(uuid);
			EntityImage after = delta.beingsAfter().get(uuid);
			CompoundTag now = before != null ? before.data().decode() : null;
			CompoundTag then = after != null ? after.data().decode() : null;
			Entity entity = before != null ? level.getEntity(uuid) : null;
			boolean goesForGood = entity != null && then == null;
			Map<Thing, Long> more = things.on(now != null && then != null ? AttachmentHistory.entitySnapshot(now) : now);
			takeOff(more, things.on(then));
			if (goesForGood && (entity instanceof Projectile
					|| entity instanceof LivingEntity && !(entity instanceof ArmorStand))) {
				Map<Thing, Long> own = things.ownOf(now);
				own.forEach((thing, count) -> more.merge(thing, -count, Long::sum));
				book(own, Things.Holder.PLACE, (thing, count) -> {});
			}
			book(more, hadLoot(then) ? Things.Holder.PLACE : Things.Holder.CONTAINER,
					(thing, count) -> layDown(uuid.toString(), level.getEntity(uuid).position(), thing, count));
			if (goesForGood) {
				ItemStack item = AreaCopies.asItem(entity);
				things.book(things.of(item), item.getCount(), Things.Holder.PLACE);
				StandEffectInstance record = records.get(uuid);
				if (record != null || isBackAsBefore.test(uuid)) {
					backOtherwise.add(uuid);
				}
				// who goes back has no such record then, and the source in their hands
				if (record != null && !ofPlayers.containsKey(record.getStandUser().getUUID())) {
					bookRecord(record);
				}
			}
		}
	}

	/** By whom they are about, what players know of beings they have made out of something. */
	private Map<UUID, StandEffectInstance> records() {
		Map<UUID, StandEffectInstance> records = new HashMap<>();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			StandPower stand = StandPower.get(player);
			if (stand != null) {
				stand.userStandEffects.getEffects().stream()
						.filter(effect -> !effect.isStopped() && effect.getTargetUUID() != null && effect.targetMadeOf() != null)
						.forEach(effect -> records.put(effect.getTargetUUID(), effect));
			}
		}
		return records;
	}

	/** The record goes with the being it is about, and what that was made of is its maker's again. */
	private void bookRecord(StandEffectInstance record) {
		UUID maker = record.getStandUser().getUUID();
		Map<Thing, Long> source = things.in(record.targetMadeOf(), saved -> {
			UUID uuid = EntityImages.uuidOf(saved);
			return uuid != null && delta.beingsAfter().containsKey(uuid) ? ItemStack.EMPTY : AreaCopies.asItem(level, saved);
		});
		source.forEach((thing, count) -> sources.merge(thing, count, Long::sum));
		book(source, Things.Holder.CONTAINER, (thing, count) -> give(maker, thing, count));
		Map<Thing, Long> lost = ofRecords.computeIfAbsent(maker, uuid -> new HashMap<>());
		things.in(record.toNBT()).forEach((thing, count) -> lost.merge(thing, count, Long::sum));
	}

	private void takeOff(Map<Thing, Long> now, Map<Thing, Long> then) {
		then.forEach((thing, count) -> {
			now.merge(thing, -count, Long::sum);
			if (thing.stand != null) {
				standsOnDiscs.add(thing.stand);
			}
		});
	}

	private void book(Map<Thing, Long> more, Things.Holder holder, ObjLongConsumer<Thing> keepOnTop) {
		more.values().removeIf(count -> count == 0L);
		more.forEach((thing, count) -> things.book(thing, count, holder));
		if (holder != Things.Holder.PLACE) {
			accounts.add(new Account(more, keepOnTop));
		}
	}

	/** There is one of each Stand: a disc with one that somebody or another disc has again goes, whoever put it there. */
	private void giveUpDiscs() {
		List<Thing> discs = things.all().stream().filter(thing -> thing.stand != null && thing.kind.gained() > 0L).toList();
		if (discs.isEmpty()) {
			return;
		}
		Set<ResourceLocation> back = new HashSet<>(standsOnDiscs);
		Stream.concat(delta.beingsAfter().values().stream(), change.players().stream().map(AreaChange.PlayerChange::after))
				.forEach(image -> StandUniqueness.takeStandsOut(image.data().decode(), null, stand -> {
					back.add(StandFamilies.identityOf(stand));
					return false;
				}));
		discs.stream().filter(disc -> back.contains(disc.stand)).forEach(disc -> disc.kind.giveUp());
	}

	// ---- what becomes of it

	private void settle() {
		List<PlayerLosses> stayers = losses(false);
		List<PlayerLosses> goers = losses(true);
		List<PlayerLosses> all = Stream.concat(stayers.stream(), goers.stream()).toList();
		tellByTheTime(all);
		goers.forEach(this::keepWhatIsTheirs);
		handBackToEach(all);
		explainByDrops(all);
		explainByRecipes();
		// somebody may have taken as many again as they had put in, but then there would be fewer of them in the world; only
		// of blocks and what was set down, for everything else stays with whoever has it
		handBack(all, claims(PlayerLosses::dueAtMost, (losses, there) -> there.kind.openFixtures()));
		keepTheRest();
	}

	/** @param goBack whether of the players who go back; else of those who stay */
	private List<PlayerLosses> losses(boolean goBack) {
		List<PlayerLosses> all = new ArrayList<>();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			UUID uuid = player.getUUID();
			if (!seen.containsKey(uuid) || ofPlayers.containsKey(uuid) != goBack) {
				continue;
			}
			ComingsAndGoings comings = trail.comings();
			PlayerLosses losses = new PlayerLosses(uuid, looks(player),
					comings.exchangesAfter(tick).stream().filter(exchange -> exchange.player().equals(uuid)).toList(),
					comings.placedAfter(level.dimension(), tick).stream().filter(block -> block.player().equals(uuid)
							&& block.used() != null && shape.contains(BlockPos.of(block.at()))
							&& !isUndone(block.at(), block.tick())).toList(), things);
			if (goBack) {
				losses.goesBack(ofPlayers.get(uuid));
			}
			all.add(losses);
		}
		return all;
	}

	private List<PlayerLosses.Look> looks(ServerPlayer player) {
		List<PlayerLosses.Look> looks = new ArrayList<>();
		LongPredicate isUndone = then -> trail.comings().isUndone(player.getUUID(), then, tick);
		for (Trail.Sighting look : seen.get(player.getUUID())) {
			looks.add(new PlayerLosses.Look(look.tick(), isNear(BlockPos.of(look.being().at())), isUndone.test(look.tick()),
					Suppliers.memoize(() -> things.in(look.being().image().data().decode()))));
		}
		CompoundTag now = AreaCopies.takeData(player);
		if (now != null) {
			Map<Thing, Long> ending = ofRecords.getOrDefault(player.getUUID(), Map.of());
			boolean isHere = player.level() == level && isNear(player.blockPosition());
			long present = trail.tickInProgress();
			looks.add(new PlayerLosses.Look(present, isHere || !ending.isEmpty(), isUndone.test(present), () -> {
				Map<Thing, Long> bag = things.in(AttachmentHistory.playerSnapshot(now));
				ending.forEach((thing, count) -> bag.merge(thing, -count, Long::sum));
				return bag;
			}));
		}
		return looks;
	}

	private boolean isNear(BlockPos pos) {
		return reach.contains(Vec3.atCenterOf(pos));
	}

	/** Finds out by the time what each of them has put into the place and taken out of it, of all that goes or comes back. */
	private void tellByTheTime(List<PlayerLosses> players) {
		Set<Kind> kinds = new HashSet<>();
		players.forEach(losses -> losses.things().forEach(thing -> {
			// a block that stands here has no name, whatever its item was called
			Kind block = Objects.requireNonNullElse(things.plain(thing), thing).kind;
			if (Stream.of(thing.kind, block).anyMatch(kind -> kind.gained() > 0L || kind.missing() > 0L)) {
				kinds.addAll(List.of(thing.kind, block));
			}
		}));
		if (kinds.isEmpty()) {
			return;
		}
		Turnover turnover = new Turnover(kinds, things, shape, delta, past, trail);
		turnover.look(since);
		turnover.now(sources);
		players.forEach(turnover::toHands);
		players.forEach(turnover::tell);
		kinds.forEach(kind -> goneOtherwise.put(kind, turnover.goneOtherwise(kind)));
	}

	// ---- whose it is

	/**
	 * What somebody who goes back has brought here or has come by beside the place is theirs, whoever else has parted with
	 * such things. It stays with them, on top of what they have again.
	 */
	private void keepWhatIsTheirs(PlayerLosses goer) {
		Map<Thing, Long> more = ofPlayers.get(goer.player());
		Map<Kind, Long> theirs = new HashMap<>();
		more.forEach((thing, count) -> theirs.merge(thing.kind, count, Long::sum));
		theirs.replaceAll((kind, count) -> count <= 0L ? count
				: count - Math.max(0L, goer.takenOut(kind)) - madeOfTheirOwn(goer, kind));
		List<Thing> all = new ArrayList<>(more.keySet());
		// a box before what may be in it, and of a kind first what is theirs just as it is
		all.sort(Comparator.comparing((Thing thing) -> !thing.isBox()).thenComparing(thing -> !isTheirsAsItIs(goer, thing, more)));
		Account account = new Account(more, (thing, count) -> give(goer.player(), thing, count));
		for (Thing thing : all) {
			long count = Math.min(theirs.get(thing.kind), Math.min(more.get(thing), thing.gained()));
			if (count > 0L) {
				long full = Math.clamp(thing.inside.entrySet().stream()
						.mapToLong(inner -> theirs.getOrDefault(inner.getKey().kind, 0L) / inner.getValue()).min().orElse(count), 0L, count);
				keep(account, thing, full, true);
				keep(account, thing, count - full, false);
				theirs.merge(thing.kind, -count, Long::sum);
				thing.inside.forEach((inner, each) -> theirs.merge(inner.kind, -full * each, Long::sum));
			}
		}
	}

	/** Whether it neither came out of the place like this, nor is a tool that comes back to them less worn. */
	private static boolean isTheirsAsItIs(PlayerLosses goer, Thing thing, Map<Thing, Long> more) {
		return more.get(thing) > goer.takenOut(thing) && more.entrySet().stream()
				.noneMatch(other -> other.getValue() < 0L && other.getKey().differsInWearOnly(thing));
	}

	/** Some of what an account has stays on top; a box with all that is in it, or as the empty one it is. */
	private void keep(Account account, Thing thing, long count, boolean isFull) {
		if (count > 0L) {
			account.more().merge(thing, -count, Long::sum);
			if (isFull) {
				thing.inside.forEach((inner, each) -> account.more().computeIfPresent(inner, (same, more) -> more - count * each));
			}
			thing.stay(count, isFull);
			account.keepOnTop().accept(isFull ? thing : things.emptied(thing), count);
		}
	}

	/** What two have put in at the same time may be either's: each claims it as if there were nobody else. */
	private void handBackToEach(List<PlayerLosses> players) {
		Map<Thing, Long> gained = new HashMap<>();
		Map<Kind, Long> kindsGained = new HashMap<>();
		things.all().forEach(thing -> {
			gained.put(thing, thing.gained());
			kindsGained.put(thing.kind, thing.kind.gained());
		});
		ToLongBiFunction<PlayerLosses, Thing> ofKind =
				(losses, there) -> kindsGained.getOrDefault(there.kind, 0L) - losses.had(there.kind);
		handBack(players, claims(PlayerLosses::due, ofKind, new Claim(PlayerLosses::dueAsItIs, thing -> thing,
				(losses, there) -> Math.min(ofKind.applyAsLong(losses, there),
						gained.getOrDefault(there, 0L) - losses.had(there)))));
	}

	/** @param first comes before the one for a kind and the one for a named block, which stands or lies here without its name */
	private List<Claim> claims(ToLongBiFunction<PlayerLosses, Thing> due, ToLongBiFunction<PlayerLosses, Thing> there,
			Claim... first) {
		return Stream.concat(Stream.of(first),
				Stream.of(new Claim(due, thing -> thing, there), new Claim(due, things::plain, there))).toList();
	}

	private void handBack(List<PlayerLosses> players, List<Claim> claims) {
		// with a box comes what is in it
		for (boolean isBox : new boolean[] {true, false}) {
			for (Claim claim : claims) {
				for (PlayerLosses losses : players) {
					losses.things().stream().filter(thing -> thing.isBox() == isBox).forEach(thing -> handBack(losses, thing, claim));
				}
			}
		}
	}

	private void handBack(PlayerLosses losses, Thing thing, Claim claim) {
		Thing there = claim.as().apply(thing);
		long count = there != null
				? Math.min(claim.due().applyAsLong(losses, thing), claim.there().applyAsLong(losses, there)) : 0L;
		if (count > 0L) {
			// a box something was taken out of since comes back empty: what was still in it is looked at for itself
			long full = thing.isBox() ? Math.clamp(Math.max(thing.gained(), losses.shortOfAllIn(thing)), 0L, count) : count;
			handBack(losses, thing, thing, full, there.kind);
			if (full < count) {
				handBack(losses, thing, things.emptied(thing), count - full, there.kind);
			}
		}
	}

	private void handBack(PlayerLosses losses, Thing was, Thing comes, long count, Kind here) {
		if (count > 0L) {
			comes.settle(Math.min(count, here.gained()), here);
			losses.comesBack(was, comes, count, here);
			give(losses.player(), comes, count);
			Things.add(handedBack.computeIfAbsent(losses.player(), uuid -> new LinkedHashMap<>()), comes, count);
		}
	}

	// ---- what was made here

	/**
	 * Loose items that came out of blocks and creatures here are no loss: those are back, and whole again. Somebody may have
	 * carried off some of them, or else took what the place now lacks.
	 */
	private void explainByDrops(List<PlayerLosses> players) {
		Map<Long, Long> setByHand = new HashMap<>();
		trail.comings().placedAfter(level.dimension(), tick).stream().filter(block -> !isUndone(block.at(), block.tick()))
				.forEach(block -> setByHand.putIfAbsent(block.at(), block.tick()));
		Map<Kind, Long> dropped = new HashMap<>();
		for (ComingsAndGoings.Event event : made()) {
			BlockPos at = BlockPos.of(event.at());
			// a block that is left alone is not back, and what falls out of one somebody has set there since is that block
			boolean isOfThePlace = shape.contains(at) && (event.from() != null ? isBack(event.from())
					: change.settled().test(at) && event.tick() < setByHand.getOrDefault(event.at(), Long.MAX_VALUE));
			boolean liesOutside = level.getEntity(event.uuid()) != null && !delta.beingsBefore().containsKey(event.uuid());
			Thing thing = isOfThePlace && !liesOutside ? things.of(event.made()) : null;
			if (thing != null) {
				dropped.merge(thing.kind, (long) event.made().getCount(), Long::sum);
			}
		}
		things.all().stream().map(thing -> thing.kind).distinct().forEach(kind -> {
			// what came out of a block or a creature that had it as such is in the books already
			long made = Math.max(0L, dropped.getOrDefault(kind, 0L) - kind.lost());
			long carriedOut = players.stream().mapToLong(losses -> losses.carriedOut(kind)).sum();
			if (made > carriedOut) {
				kind.explain(Math.max(0L, made - carriedOut - goneOtherwise.getOrDefault(kind, 0L)));
			}
			else {
				kind.carriedOut(carriedOut - made);
			}
		});
	}

	/** The loose items that came into being since the moment. Those an earlier write has undone are explained already. */
	private List<ComingsAndGoings.Event> made() {
		return trail.comings().madeAfter(level.dimension(), tick).stream().filter(event -> !isUndone(event.at(), event.tick()))
				.toList();
	}

	private boolean isUndone(long at, long then) {
		return trail.comings().isUndone(level.dimension(), at, then);
	}

	private boolean isBack(UUID being) {
		ComingsAndGoings.Since known = since.get(being);
		return delta.beingsAfter().containsKey(being) || known != null
				&& known.first().what() == ComingsAndGoings.What.BEGAN && shape.contains(BlockPos.of(known.first().at()));
	}

	/** What a machine here has made of things that are back is no loss either. */
	private void explainByRecipes() {
		Set<Item> open = things.all().stream().filter(thing -> thing.kind.openGoods() > 0L).map(Thing::item)
				.collect(Collectors.toSet());
		for (RecipeHolder<?> recipe : open.isEmpty() ? List.<RecipeHolder<?>>of() : level.getRecipeManager().getRecipes()) {
			try {
				explainBy(recipe.value(), open);
			}
			catch (RuntimeException exception) {
				AreaCopies.reportOnce(recipe.id(), "cannot say what it makes of what", exception);
			}
		}
	}

	private void explainBy(Recipe<?> recipe, Set<Item> open) {
		ItemStack result = recipe.getResultItem(level.registryAccess());
		Thing made = open.contains(result.getItem()) ? things.of(result) : null;
		while (made != null && made.kind.openGoods() > 0L) {
			Map<Kind, Long> takes = takes(recipe, Kind::missing);
			if (takes.isEmpty()) {
				return;
			}
			long times = Math.min(Math.ceilDiv(made.kind.openGoods(), result.getCount()), timesUsed(takes, Kind::missing));
			made.kind.explain(times * result.getCount());
			takes.forEach((kind, count) -> kind.usedUp(times * count));
		}
	}

	/**
	 * What a recipe takes each time.
	 *
	 * @param gone how many of a kind are gone
	 * @return empty if something it needs is not
	 */
	private Map<Kind, Long> takes(Recipe<?> recipe, ToLongFunction<Kind> gone) {
		List<Ingredient> needs = recipe.getIngredients().stream().filter(ingredient -> !ingredient.isEmpty()).toList();
		Map<Kind, Long> takes = new HashMap<>();
		for (Ingredient ingredient : needs) {
			things.all().stream()
					.filter(thing -> thing.is(ingredient) && gone.applyAsLong(thing.kind) > takes.getOrDefault(thing.kind, 0L))
					.findFirst().ifPresent(thing -> takes.merge(thing.kind, 1L, Long::sum));
		}
		return takes.values().stream().mapToLong(Long::longValue).sum() < needs.size() ? Map.of() : takes;
	}

	/** How many times it can have been used, by what is gone. */
	private static long timesUsed(Map<Kind, Long> takes, ToLongFunction<Kind> gone) {
		return takes.entrySet().stream().mapToLong(kind -> gone.applyAsLong(kind.getKey()) / kind.getValue()).min().orElse(0L);
	}

	/**
	 * How many of a kind somebody has made of their own things, one for the other in the same second. For what is made at a
	 * crafting table the game says so, and a furnace takes its time, but a stonecutter tells nobody.
	 */
	private long madeOfTheirOwn(PlayerLosses player, Kind kind) {
		long made = 0L;
		for (PlayerLosses.Change change : player.changes(kind)) {
			Map<Kind, Long> gone = change.more() > 0L && !change.isUndone() ? player.goneIn(change.span()) : Map.of();
			if (!gone.isEmpty()) {
				ToLongFunction<Kind> goneThen = used -> gone.getOrDefault(used, 0L);
				made += Math.min(change.more(), recipesByHand.get().getOrDefault(kind.item, List.of()).stream()
						.mapToLong(recipe -> timesUsed(takes(recipe, goneThen), goneThen)
								* recipe.getResultItem(level.registryAccess()).getCount()).max().orElse(0L));
			}
		}
		return made;
	}

	private Map<Item, List<Recipe<?>>> recipesByHand() {
		Map<Item, List<Recipe<?>>> recipes = new HashMap<>();
		for (RecipeHolder<?> recipe : level.getRecipeManager().getRecipes()) {
			if (recipe.value() instanceof CraftingRecipe || recipe.value() instanceof AbstractCookingRecipe) {
				continue;
			}
			try {
				if (recipe.value().getIngredients().stream().anyMatch(ingredient -> !ingredient.isEmpty())) {
					recipes.computeIfAbsent(recipe.value().getResultItem(level.registryAccess()).getItem(), item -> new ArrayList<>())
							.add(recipe.value());
				}
			}
			catch (RuntimeException exception) {
				AreaCopies.reportOnce(recipe.id(), "cannot say what it makes of what", exception);
			}
		}
		return recipes;
	}

	private void keepTheRest() {
		for (boolean isBox : new boolean[] {true, false}) {
			// of a kind rather what is in its very form nowhere else after the write
			keepTheRest(isBox, Thing::openGoods);
			keepTheRest(isBox, thing -> thing.kind.openGoods());
		}
		if (lost > 0L) {
			LOGGER.error("Area history: {} items around {} in {} found no place and are gone", lost,
					shape.centre().toShortString(), level.dimension().location());
		}
	}

	private void keepTheRest(boolean isBox, ToLongFunction<Thing> most) {
		for (Account account : accounts) {
			for (Thing thing : List.copyOf(account.more().keySet())) {
				if (thing.isBox() == isBox) {
					keep(account, thing, Math.min(account.more().get(thing), most.applyAsLong(thing)), true);
				}
			}
		}
	}

	// ---- where it goes

	private static List<ItemStack> stacks(Thing thing, long count) {
		List<ItemStack> stacks = new ArrayList<>();
		for (long left = count; left > 0L; left -= thing.maxStackSize()) {
			stacks.add(thing.stack((int) Math.min(left, thing.maxStackSize())));
		}
		return stacks;
	}

	private void give(UUID player, Thing thing, long count) {
		stacks(thing, count).forEach(stack -> gifts.add(new AreaGifts.Gift(player, stack)));
	}

	/** @param holder what held it; the next try knows a stack that was refused by this */
	private void layDown(String holder, Vec3 spot, Thing thing, long count) {
		int number = 0;
		for (ItemStack stack : stacks(thing, count)) {
			String name = trail.tickInProgress() + "/" + tick + "/" + holder + "/" + thing.form + "/" + number++;
			UUID uuid = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
			EntityImage image = without.contains(uuid) || laidDown.size() == Leftovers.MAX_LAID_STACKS ? null
					: AreaCopies.lying(level, uuid, stack, spot);
			if (image != null) {
				laidDown.put(uuid, image);
			}
			else {
				lost += stack.getCount();
			}
		}
	}

	// ---- experience

	/** Points that players who go back have earned while they were not here. */
	private Map<UUID, Integer> experienceFromElsewhere() {
		Map<UUID, Integer> experience = new LinkedHashMap<>();
		for (AreaChange.PlayerChange player : change.players()) {
			List<Trail.Sighting> looks = seen.getOrDefault(player.uuid(), List.of());
			long points = 0L;
			for (int index = 0; index < looks.size(); index++) {
				boolean isLast = index == looks.size() - 1;
				if (!isInside(looks.get(index)) || !isLast && !isInside(looks.get(index + 1))) {
					points += Math.max(0L, pointsOf(isLast ? player.before() : looks.get(index + 1).being().image())
							- pointsOf(looks.get(index).being().image()));
				}
			}
			if (points > 0L) {
				experience.put(player.uuid(), (int) Math.min(points, Integer.MAX_VALUE));
			}
		}
		return experience;
	}

	private boolean isInside(Trail.Sighting look) {
		return shape.contains(BlockPos.of(look.being().at()));
	}

	private static long pointsOf(EntityImage player) {
		return player.data().decode().getInt("XpTotal");
	}

	// ---- the plan

	private AreaChange balanced(AreaGifts.Handout handout, NotUndone notUndone) {
		Long2ObjectMap<CompoundTag> dataAfter = new Long2ObjectLinkedOpenHashMap<>(delta.dataAfter());
		Map<BlockPos, AreaCopies.Made> fills = new LinkedHashMap<>(fills());
		onTop.forEach((packed, stacks) -> {
			AreaCopies.Made with = AreaCopies.withMore(fills.get(BlockPos.of(packed)), delta.dataBefore().get(packed.longValue()),
					stacks);
			fills.put(with.pos(), with);
			dataAfter.put(packed.longValue(), with.copy());
		});
		Map<UUID, EntityImage> beingsAfter = new LinkedHashMap<>(delta.beingsAfter());
		beingsAfter.putAll(laidDown);
		return new AreaChange(change.chunks(), new AreaDelta(delta.cells(), delta.dataBefore(), dataAfter, delta.ticksBefore(),
				delta.ticksAfter(), delta.beingsBefore(), beingsAfter, notUndone), List.copyOf(fills.values()), change.written(),
				change.settled(), change.counts(), handout, rewind);
	}
}
