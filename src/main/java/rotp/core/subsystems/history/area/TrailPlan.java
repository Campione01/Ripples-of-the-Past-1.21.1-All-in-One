package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaRules;
import rotp.core.api.history.AreaShape;
import rotp.core.api.time.TimeImmunities;
import rotp.core.init.ModDataAttachmentTypes;
import rotp.core.subsystems.history.apply.HeldByTimeStop;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.image.EntityImages;
import rotp.core.subsystems.history.image.StandProofHistory;
import rotp.core.subsystems.history.image.TagBytes;
import rotp.core.subsystems.history.journal.ChunkPage;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * Takes a place back to a moment of its recent past: everything that is in it now and was in it then goes back, what is
 * gone since comes back, and what was not there yet goes. Who has left it stays where they are, and who came in stays
 * where they stand. What such people had put into something that goes back is handed to them, see {@link AreaBooks}.
 */
final class TrailPlan {
	private static final String DRAGON = EntityType.getKey(EntityType.ENDER_DRAGON).toString();

	private enum Fate {
		GOES_BACK, GOES, STAYS
	}

	private final AreaChunks chunks;
	private final ServerLevel level;
	private final HolderLookup.Provider registries;
	private final AreaShape shape;
	private final List<Trail.Past> past;
	private final Trail trail;
	/** The moment, in the trail's own count. */
	private final long tick;
	/** What happened to creatures and things after the moment. */
	private final Map<UUID, ComingsAndGoings.Since> since;
	private final AreaRules rules;
	private final NotTaken without;
	private final boolean forWrite;
	private final long gameTime;
	private final AreaPlanner planner;
	private final AreaStands stands;
	private final StateTraits traits = new StateTraits();
	private final Lives lives;
	private ShoulderPets pets;
	/** Who came from elsewhere and is in a hive that goes back, as long as they have no place in it again. */
	private Map<Lives.Life, CompoundTag> guests;

	/** What the blocks held then: by chunk, by position, both packed. */
	private final Long2ObjectMap<Long2ObjectMap<TagBytes>> contentsThen = new Long2ObjectOpenHashMap<>();
	/** Who was in the place then, and who is in it now. */
	private final Map<UUID, TrailMoment.Being> then = new LinkedHashMap<>();
	private final Map<UUID, Entity> now = new LinkedHashMap<>();
	private final Map<UUID, Fate> fates = new HashMap<>();
	/** Which blocks {@link #keepsItsStore} was asked about, by packed position. */
	private final Map<Long, Boolean> stores = new HashMap<>();

	private final List<AreaChange.PlayerChange> players = new ArrayList<>();
	private final Set<UUID> standsOut = new LinkedHashSet<>();
	private final Map<UUID, TagBytes> kept = new HashMap<>();
	private final Set<UUID> letOut = new HashSet<>();
	private final Map<UUID, UUID> turnedBack = new HashMap<>();
	private final List<AreaGifts.Gift> gifts = new ArrayList<>();

	private TrailPlan(AreaChunks chunks, AreaShape shape, List<Trail.Past> past, Trail trail, AreaRules rules,
			NotTaken without, boolean forWrite) {
		this.chunks = chunks;
		this.level = chunks.level;
		this.registries = level.registryAccess();
		this.shape = shape;
		this.past = past;
		this.trail = trail;
		this.tick = past.getFirst().moment().tick;
		this.since = trail.comings().after(level.dimension(), tick);
		this.rules = rules;
		this.without = without;
		this.forWrite = forWrite;
		this.gameTime = past.getFirst().moment().gameTime;
		this.planner = new AreaPlanner(chunks, rules, rules.rewinder(), gameTime, shape::contains, this::contentsAsThen, true,
				without, forWrite);
		this.stands = new AreaStands(level.getServer(), this::leaving);
		this.lives = new Lives(trail.comings().changesAfter(level.dimension(), tick), this::belongsHere, this::goesAlong,
				pos -> shape.contains(pos) && !planner.isLeftAlone(pos));
	}

	/**
	 * @param past    the chunks of the place, all at the moment of the same tick
	 * @param trail   where that is remembered
	 * @param without what an earlier try of the same write was refused
	 */
	static AreaChange make(AreaChunks chunks, AreaShape shape, List<Trail.Past> past, Trail trail, AreaRules rules,
			NotTaken without, boolean forWrite) {
		return new TrailPlan(chunks, shape, past, trail, rules, without, forWrite).make();
	}

	private AreaChange make() {
		past.forEach(part -> contentsThen.put(part.chunk().chunk.getPos().toLong(), part.chunk().dataAt(part.number())));
		gather();
		decide();
		guests = lives.guests(this::heldNow);
		past.forEach(this::blocks);
		past.forEach(this::contents);
		beings();
		DueTicks ticks = ChunkTicks.together(past.stream().map(part -> part.moment().ticks).toList(), shape::contains);
		AreaChange change = planner.finish(ticks, new AreaGifts.Handout(List.of(), gifts, Map.of()),
				new AreaChange.Rewind(tick, gameTime, players, standsOut, kept, letOut, staying(), turnedBack, false));
		return forWrite ? new AreaBooks(change, shape, trail, past, since, without, isBackAsBefore(change)).balance() : change;
	}

	/** Whether a creature that goes is in the place again all the same: as who it was, in a hive or on a shoulder. */
	private Predicate<UUID> isBackAsBefore(AreaChange change) {
		Set<UUID> coming = change.delta().beingsAfter().keySet();
		return uuid -> lives.isBackAsBefore(uuid, coming::contains) || pets.comesOnShoulder(uuid);
	}

	// ---- blocks

	private void blocks(Trail.Past part) {
		LevelChunk chunk = part.chunk().chunk;
		Int2ObjectMap<BlockState> states = part.chunk().statesAt(part.number());
		int[] cells = states.keySet().toIntArray();
		Arrays.sort(cells);
		for (int cell : cells) {
			BlockPos pos = ChunkPage.unpack(cell, chunk.getPos(), level.getMinBuildHeight());
			if (!shape.contains(pos)) {
				continue;
			}
			BlockState was = states.get(cell);
			BlockState becomes = traits.of(was).atRest();
			BlockState present = chunk.getBlockState(pos);
			if (present == was || present == becomes || present.isAir() && was.isAir()) {
				continue;
			}
			if (keepsItsStore(chunk, pos)) {
				planner.leave(pos);
				continue;
			}
			planner.want(chunk, pos, present, becomes);
		}
	}

	/** See {@link UncountedStorage}. */
	private boolean keepsItsStore(LevelChunk chunk, BlockPos pos) {
		return UncountedStorage.isPossible(chunk.getBlockState(pos)) && stores.computeIfAbsent(pos.asLong(), packed -> {
			CompoundTag present = AreaCopies.take(chunk, pos);
			TagBytes held = heldThen(pos);
			return present != null && UncountedStorage.hasChanged(level, chunk, pos, held != null ? held.decode() : null, present);
		});
	}

	@Nullable
	private CompoundTag heldNow(BlockPos pos) {
		LevelChunk chunk = chunks.of(pos);
		return chunk != null ? AreaCopies.take(chunk, pos) : null;
	}

	@Nullable
	private TagBytes heldThen(BlockPos pos) {
		Long2ObjectMap<TagBytes> held = contentsThen.get(ChunkPos.asLong(pos));
		return held != null ? held.get(pos.asLong()) : null;
	}

	/** Null if the block held nothing of its own. */
	@Nullable
	private CompoundTag contentsAsThen(BlockPos pos, List<ItemStack> noRoom) {
		TagBytes held = heldThen(pos);
		return held != null ? asThen(pos, held, heldNow(pos), noRoom) : null;
	}

	/** @param noRoom gets what has no place in the block any more, for an item proof against Stands lies there now */
	private CompoundTag asThen(BlockPos pos, TagBytes held, @Nullable CompoundTag present, List<ItemStack> noRoom) {
		CompoundTag copy = held.decode();
		stands.takeDiscsOut(copy);
		StandProofHistory.turnBack(copy, present != null ? present : new CompoundTag(), registries, noRoom);
		lives.settle(pos, copy, guests);
		return copy;
	}

	/** Blocks that are still what they were and hold something else now. */
	private void contents(Trail.Past part) {
		LevelChunk chunk = part.chunk().chunk;
		LongSet positions = part.chunk().mayDiffer(contentsThen.get(chunk.getPos().toLong()));
		if (forWrite) {
			for (BlockPos pos : chunk.getBlockEntitiesPos()) {
				positions.add(pos.asLong());
			}
		}
		for (long packed : positions) {
			BlockPos pos = BlockPos.of(packed);
			TagBytes held = heldThen(pos);
			// something on its way then has arrived since, and is a block without contents again
			if (held == null || !shape.contains(pos) || planner.isNamed(pos) || !chunk.getBlockState(pos).hasBlockEntity()) {
				continue;
			}
			CompoundTag present = AreaCopies.take(chunk, pos);
			if (present != null && TagBytes.of(present).sameBytes(held)) {
				continue;
			}
			if (keepsItsStore(chunk, pos)) {
				planner.leave(pos);
				continue;
			}
			List<ItemStack> noRoom = new ArrayList<>();
			CompoundTag becomes = asThen(pos, held, present, noRoom);
			if (!becomes.equals(present) || !noRoom.isEmpty()) {
				planner.refill(chunk, pos, present, becomes, noRoom);
			}
		}
	}

	// ---- creatures, things and players

	private void gather() {
		for (Trail.Past part : past) {
			for (TrailMoment.Being being : part.moment().beings) {
				if (shape.contains(BlockPos.of(being.at()))) {
					then.put(being.uuid(), being);
				}
			}
		}
		chunks.forEachEntity(entity -> {
			if (EntityImages.concerns(entity) && isInside(entity)) {
				now.put(entity.getUUID(), entity);
			}
		});
		// a player on the death screen is no longer among the entities of the level
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			if (player.level() == level && isInside(player)) {
				now.put(player.getUUID(), player);
			}
		}
	}

	private void beings() {
		Set<UUID> coming = new HashSet<>();
		now.forEach((uuid, entity) -> {
			if (fates.get(uuid) == Fate.GOES_BACK) {
				coming.add(uuid);
			}
		});
		Map<UUID, EntityImage> returning = returning();
		coming.addAll(returning.keySet());
		returning.forEach((uuid, image) -> {
			planner.bring(uuid, AreaCopies.seated(level, image, coming));
			ComingsAndGoings.Since known = since.get(uuid);
			if (known != null && known.last().kept() != null) {
				kept.put(uuid, known.last().kept());
			}
			Lives.Life life = lives.startedAs(uuid);
			if (life != null) {
				turnedBack.put(uuid, life.id());
			}
			callOut(uuid);
		});
		now.forEach((uuid, entity) -> {
			switch (fates.get(uuid)) {
				case GOES_BACK -> goBack(entity, coming);
				case GOES -> {
					EntityImage image = AreaCopies.take(entity);
					if (image != null) {
						planner.take(entity, image);
					}
					else {
						fates.put(uuid, Fate.STAYS);
					}
				}
				case STAYS -> {}
			}
		});
		guests.forEach((bee, entry) -> {
			if (planner.empties(bee.hive())) {
				letOut(bee.id(), Lives.dataOf(entry), frontOf(bee.hive()));
			}
		});
		pets.carried().forEach((uuid, pet) -> {
			if (fates.get(pet.by().getUUID()) == Fate.GOES_BACK && !pets.comesOnShoulder(uuid) && !belongsHere(uuid)) {
				letOut(uuid, pet.data(), pet.by().position());
			}
		});
	}

	/** Somebody who came from elsewhere is in something that goes back without them. */
	private void letOut(UUID uuid, CompoundTag data, Vec3 spot) {
		EntityImage image = without.contains(uuid) ? null : AreaCopies.letOut(level, uuid, data, spot);
		if (image != null) {
			planner.letOut(uuid, image);
			letOut.add(uuid);
		}
		else {
			planner.beingsLeft++;
		}
	}

	private Vec3 frontOf(BlockPos hive) {
		BlockState state = chunks.state(hive);
		return Vec3.atBottomCenterOf(state.hasProperty(BeehiveBlock.FACING)
				? hive.relative(state.getValue(BeehiveBlock.FACING)) : hive.above());
	}

	private boolean isInside(Entity entity) {
		return shape.contains(TrailMoment.standsAt(entity));
	}

	private void decide() {
		// a time stop goes on if whoever keeps it up does not go back, and what it holds stays as it is
		HeldByTimeStop held = HeldByTimeStop.of(level, gameTime, shape.bounds(),
				stopper -> !now.containsKey(stopper.getUUID()) || !then.containsKey(stopper.getUUID()) || isLeftAlone(stopper));
		List<ServerPlayer> online = level.getServer().getPlayerList().getPlayers();
		decide(held, entity -> entity instanceof ServerPlayer);
		pets = new ShoulderPets(online, then.values().stream()
				.filter(being -> being.isPlayer() && fates.get(being.uuid()) == Fate.GOES_BACK).toList());
		decide(held, entity -> !(entity instanceof ServerPlayer));
		for (Map.Entry<UUID, Entity> being : now.entrySet()) {
			if (fates.get(being.getKey()) == Fate.STAYS) {
				for (Entity carrier = being.getValue().getVehicle(); carrier != null; carrier = carrier.getVehicle()) {
					fates.put(carrier.getUUID(), Fate.STAYS);
				}
			}
		}
	}

	private void decide(HeldByTimeStop held, Predicate<Entity> which) {
		now.forEach((uuid, entity) -> {
			if (which.test(entity)) {
				fates.put(uuid, stays(entity, held) ? Fate.STAYS : fateOf(entity));
			}
		});
	}

	private boolean stays(Entity entity, HeldByTimeStop held) {
		if (without.contains(entity.getUUID()) || isLeftAlone(entity) || held.keptUpBy(entity)) {
			return true;
		}
		// what came out of a block in the stopped time does not go on lying beside the block that is back
		boolean isOutOfTheBlocks = (entity instanceof ItemEntity || entity instanceof ExperienceOrb
				|| entity instanceof FallingBlockEntity || entity instanceof PrimedTnt) && fateOf(entity) == Fate.GOES;
		return held.holds(entity) && !isOutOfTheBlocks;
	}

	private boolean isLeftAlone(Entity entity) {
		return entity.isSpectator() || !(entity instanceof ServerPlayer) && entity.getEncodeId() == null
				|| StandProofHistory.isItself(entity) || TimeImmunities.exemptFromRewind(entity, gameTime, rules.rewinder())
				|| rules.leavesEntity(entity);
	}

	private Fate fateOf(Entity entity) {
		UUID uuid = entity.getUUID();
		if (then.containsKey(uuid)) {
			return Fate.GOES_BACK;
		}
		if (entity instanceof ServerPlayer) {
			return Fate.STAYS;
		}
		Lives.Life life = lives.of(uuid);
		boolean goes = life != null ? lives.belongs(life) : belongsHere(uuid) || pets.comesOnShoulder(uuid);
		return goes ? Fate.GOES : Fate.STAYS;
	}

	/** Whether somebody was in the place at the moment, or came into being there since. */
	private boolean belongsHere(UUID uuid) {
		ComingsAndGoings.Since known = since.get(uuid);
		return then.containsKey(uuid) || known != null && known.first().what() == ComingsAndGoings.What.BEGAN
				&& shape.contains(BlockPos.of(known.first().at()));
	}

	private boolean endedHere(UUID uuid) {
		ComingsAndGoings.Since known = since.get(uuid);
		return known != null && known.last().what() == ComingsAndGoings.What.ENDED
				&& shape.contains(BlockPos.of(known.last().at()));
	}

	/** Whether a creature goes with the write, or has ended in the place since the moment. */
	private boolean goesAlong(UUID uuid) {
		return now.containsKey(uuid) ? fates.get(uuid) != Fate.STAYS : endedHere(uuid);
	}

	/** Whether somebody lives on where the write does not reach: they do not come back with somebody else's data. */
	private boolean livesElsewhere(UUID uuid) {
		if (now.containsKey(uuid)) {
			return fates.get(uuid) == Fate.STAYS;
		}
		ShoulderPets.Carried pet = pets.carried(uuid);
		return pet != null ? fates.get(pet.by().getUUID()) != Fate.GOES_BACK
				: NotedBeings.find(level.getServer(), uuid) != null
						|| since.containsKey(uuid) && since.get(uuid).last().what() == ComingsAndGoings.What.LEFT;
	}

	/** The players who go back, and every disc that is in or with something that goes back or goes. */
	private Set<UUID> leaving() {
		Set<UUID> leaving = new HashSet<>();
		now.forEach((uuid, entity) -> {
			CompoundTag saved = fates.get(uuid) != Fate.STAYS ? AreaCopies.takeData(entity) : null;
			if (saved != null) {
				leaving.addAll(SingleStacks.discs(saved, registries).keySet());
				if (entity instanceof ServerPlayer) {
					leaving.add(uuid);
				}
			}
		});
		for (Trail.Past part : past) {
			LevelChunk chunk = part.chunk().chunk;
			for (BlockPos pos : chunk.getBlockEntitiesPos()) {
				boolean stays = !shape.contains(pos) || planner.isLeftAlone(pos)
						|| traits.of(chunk.getBlockState(pos)).untouchable() || keepsItsStore(chunk, pos);
				CompoundTag saved = stays ? null : AreaCopies.take(chunk, pos);
				if (saved != null) {
					leaving.addAll(SingleStacks.discs(saved, registries).keySet());
				}
			}
		}
		return leaving;
	}

	/** Whether somebody who was in the place and is not there now has come to an end or went on as somebody who goes. */
	private boolean comesBack(UUID uuid) {
		if (now.containsKey(uuid) || NotedBeings.find(level.getServer(), uuid) != null
				|| TimeImmunities.exemptFromRewind(level, uuid, gameTime, rules.rewinder())) {
			return false;
		}
		Lives.Life life = lives.startedAs(uuid);
		if (life != null) {
			return !lives.isElsewhere(life);
		}
		return pets.carried(uuid) != null ? !livesElsewhere(uuid) : endedHere(uuid);
	}

	/** Those who are gone since the moment, as they were then. */
	private Map<UUID, EntityImage> returning() {
		Map<UUID, EntityImage> returning = new LinkedHashMap<>();
		then.forEach((uuid, being) -> {
			if (being.isPlayer() || !comesBack(uuid)) {
				return;
			}
			CompoundTag saved = being.image().data().decode();
			// for its fight a dead dragon stays dead, whatever flies there
			if (StandProofHistory.wasItself(saved, registries) || saved.getString("id").equals(DRAGON)) {
				return;
			}
			EntityImage comes = without.contains(uuid) ? null : AreaCopies.returning(level, being.image(),
					entity -> fates.get(entity.getUUID()) == Fate.GOES, copy -> stands.takeOut(copy, null));
			if (comes != null) {
				returning.put(uuid, comes);
			}
			else {
				planner.beingsLeft++;
			}
		});
		return returning;
	}

	private void goBack(Entity entity, Set<UUID> coming) {
		TrailMoment.Being being = then.get(entity.getUUID());
		boolean isPlayer = entity instanceof ServerPlayer;
		// for a mere look only the players are counted, and that anything changes at all
		if (!forWrite && !isPlayer && planner.changesAnything()) {
			return;
		}
		AreaCopies.Present present = AreaCopies.compare(entity, being);
		if (present == null) {
			fates.put(entity.getUUID(), Fate.STAYS);
			return;
		}
		if (present.asThen()) {
			return;
		}
		List<ItemStack> noRoom = new ArrayList<>();
		EntityImage image = isPlayer ? AreaCopies.withLooseStacks(being.image(), registries, noRoom) : being.image();
		if (forWrite) {
			image = AreaCopies.without(image, copy -> stands.takeOut(copy, present.saved())
					| (isPlayer && ShoulderPets.takeOff(copy, this::livesElsewhere)));
		}
		EntityImage becomes = AreaCopies.seated(level, image, coming);
		if (isPlayer) {
			players.add(new AreaChange.PlayerChange(being.uuid(), present.image(), becomes));
			noRoom.forEach(stack -> gifts.add(new AreaGifts.Gift(being.uuid(), stack)));
		}
		else {
			planner.exchange(being.uuid(), present.image(), becomes, !entity.isAlive());
		}
		callOut(being.uuid());
	}

	private void callOut(UUID uuid) {
		if (then.get(uuid).standOut()) {
			standsOut.add(uuid);
		}
	}

	/** Everybody a listener of the rewind could take for one it reached, and who does not go back. */
	private Set<UUID> staying() {
		Set<UUID> staying = new HashSet<>();
		fates.forEach((uuid, fate) -> {
			if (fate == Fate.STAYS) {
				staying.add(uuid);
			}
		});
		level.getServer().getPlayerList().getPlayers().forEach(player -> stays(player.getUUID(), staying));
		if (level.hasData(ModDataAttachmentTypes.TIME_STOP.get())) {
			for (TimeStopState.Instance stop : level.getData(ModDataAttachmentTypes.TIME_STOP.get()).getInstances()) {
				Entity stopper = level.getEntity(stop.userId());
				if (stopper != null) {
					stays(stopper.getUUID(), staying);
				}
			}
		}
		return staying;
	}

	private void stays(UUID uuid, Set<UUID> staying) {
		if (fates.get(uuid) != Fate.GOES_BACK) {
			staying.add(uuid);
		}
	}
}
