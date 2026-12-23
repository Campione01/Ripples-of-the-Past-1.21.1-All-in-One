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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Takes a place back to a moment of its recent past: everything that is in it now and was in it then goes back, what is
 * gone since comes back, and what was not there yet goes. Who has left it stays where they are, and who came in stays
 * where they stand.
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
	/** What happened to creatures and things after the moment. */
	private final Map<UUID, ComingsAndGoings.Since> since;
	private final AreaRules rules;
	private final NotTaken without;
	private final boolean forWrite;
	private final long gameTime;
	private final AreaPlanner planner;
	private final AreaStands stands;
	private final StateTraits traits = new StateTraits();

	/** What the blocks held then: by chunk, by position, both packed. */
	private final Long2ObjectMap<Long2ObjectMap<TagBytes>> contentsThen = new Long2ObjectOpenHashMap<>();
	/** Who was in the place then, and who is in it now. */
	private final Map<UUID, TrailMoment.Being> then = new LinkedHashMap<>();
	private final Map<UUID, Entity> now = new LinkedHashMap<>();
	private final Map<UUID, Fate> fates = new HashMap<>();

	private final List<AreaChange.PlayerChange> players = new ArrayList<>();
	private final Set<UUID> standsOut = new LinkedHashSet<>();
	private final Map<UUID, TagBytes> kept = new HashMap<>();
	private final List<AreaGifts.Gift> gifts = new ArrayList<>();

	private TrailPlan(AreaChunks chunks, AreaShape shape, List<Trail.Past> past, Map<UUID, ComingsAndGoings.Since> since,
			AreaRules rules, NotTaken without, boolean forWrite) {
		this.chunks = chunks;
		this.level = chunks.level;
		this.registries = level.registryAccess();
		this.shape = shape;
		this.past = past;
		this.since = since;
		this.rules = rules;
		this.without = without;
		this.forWrite = forWrite;
		this.gameTime = past.getFirst().moment().gameTime;
		this.planner = new AreaPlanner(chunks, rules, gameTime, shape::contains, this::contentsAsThen, true, without,
				forWrite);
		this.stands = new AreaStands(level.getServer(), this::leaving);
	}

	/**
	 * @param past    the chunks of the place, all at the moment of the same tick
	 * @param since   what happened to creatures and things after that tick
	 * @param without what an earlier try of the same write was refused
	 */
	static AreaChange make(AreaChunks chunks, AreaShape shape, List<Trail.Past> past,
			Map<UUID, ComingsAndGoings.Since> since, AreaRules rules, NotTaken without, boolean forWrite) {
		return new TrailPlan(chunks, shape, past, since, rules, without, forWrite).make();
	}

	private AreaChange make() {
		past.forEach(part -> contentsThen.put(part.chunk().chunk.getPos().toLong(), part.chunk().dataAt(part.number())));
		gather();
		decide();
		past.forEach(this::blocks);
		past.forEach(this::contents);
		beings();
		DueTicks ticks = ChunkTicks.together(past.stream().map(part -> part.moment().ticks).toList(), shape::contains);
		return planner.finish(ticks, new AreaChange.Rewind(gameTime, players, standsOut, kept, gifts, staying()));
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
			if (heldThen(pos) == TrailChunk.UNREADABLE) {
				planner.leave(pos);
			}
			else {
				planner.want(chunk, pos, present, becomes);
			}
		}
	}

	@Nullable
	private TagBytes heldThen(BlockPos pos) {
		Long2ObjectMap<TagBytes> held = contentsThen.get(ChunkPos.asLong(pos));
		return held != null ? held.get(pos.asLong()) : null;
	}

	/** Null if the block held nothing of its own. */
	@Nullable
	private CompoundTag contentsAsThen(BlockPos pos) {
		TagBytes held = heldThen(pos);
		if (held == null) {
			return null;
		}
		LevelChunk chunk = chunks.of(pos);
		return asThen(held, chunk != null ? AreaCopies.take(chunk, pos) : null);
	}

	private CompoundTag asThen(TagBytes held, @Nullable CompoundTag present) {
		CompoundTag copy = AreaCopies.asThen(held, present, registries);
		stands.takeDiscsOut(copy);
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
			if (held == null || held == TrailChunk.UNREADABLE || !shape.contains(pos) || planner.isNamed(pos)
					|| !chunk.getBlockState(pos).hasBlockEntity()) {
				continue;
			}
			CompoundTag present = AreaCopies.take(chunk, pos);
			if (present == null && chunk.getBlockEntity(pos) != null) {
				// what is in it now could not be given back if the write failed
				planner.leave(pos);
				continue;
			}
			if (present != null && TagBytes.of(present).sameBytes(held)) {
				continue;
			}
			CompoundTag becomes = asThen(held, present);
			if (!becomes.equals(present)) {
				planner.refill(chunk, pos, present, becomes);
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
			TagBytes last = since.get(uuid).last().kept();
			if (last != null) {
				kept.put(uuid, last);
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
	}

	private boolean isInside(Entity entity) {
		return shape.contains(TrailMoment.standsAt(entity));
	}

	private void decide() {
		// a time stop goes on if whoever keeps it up does not go back, and what it holds stays as it is
		HeldByTimeStop held = HeldByTimeStop.of(level, gameTime, shape.bounds(),
				stopper -> !now.containsKey(stopper.getUUID()) || !then.containsKey(stopper.getUUID()) || isLeftAlone(stopper));
		now.forEach((uuid, entity) -> fates.put(uuid, without.contains(uuid) || isLeftAlone(entity) || held.holds(entity)
				|| held.keptUpBy(entity) ? Fate.STAYS : fateOf(entity)));
		for (Map.Entry<UUID, Entity> being : now.entrySet()) {
			if (fates.get(being.getKey()) == Fate.STAYS) {
				for (Entity carrier = being.getValue().getVehicle(); carrier != null; carrier = carrier.getVehicle()) {
					fates.put(carrier.getUUID(), Fate.STAYS);
				}
			}
		}
	}

	private boolean isLeftAlone(Entity entity) {
		return entity.isSpectator() || !(entity instanceof ServerPlayer) && entity.getEncodeId() == null
				|| StandProofHistory.keepDrop(entity) || TimeImmunities.exemptFromRewind(entity, gameTime)
				|| rules.leavesEntity(entity);
	}

	private Fate fateOf(Entity entity) {
		if (then.containsKey(entity.getUUID())) {
			return Fate.GOES_BACK;
		}
		ComingsAndGoings.Since known = since.get(entity.getUUID());
		boolean beganHere = known != null && known.first().what() == ComingsAndGoings.What.BEGAN
				&& shape.contains(BlockPos.of(known.first().at()));
		return beganHere && !StandProofHistory.hasProtectedContents(entity) ? Fate.GOES : Fate.STAYS;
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
				CompoundTag saved = shape.contains(pos) && !planner.isLeftAlone(pos) ? AreaCopies.take(chunk, pos) : null;
				if (saved != null) {
					leaving.addAll(SingleStacks.discs(saved, registries).keySet());
				}
			}
		}
		return leaving;
	}

	/** Those who ended in the place since the moment, as they were then. */
	private Map<UUID, EntityImage> returning() {
		Map<UUID, EntityImage> returning = new LinkedHashMap<>();
		then.forEach((uuid, being) -> {
			ComingsAndGoings.Since known = since.get(uuid);
			if (now.containsKey(uuid) || being.isPlayer() || known == null
					|| known.last().what() != ComingsAndGoings.What.ENDED
					|| !shape.contains(BlockPos.of(known.last().at()))
					|| NotedBeings.find(level.getServer(), uuid) != null
					|| TimeImmunities.exemptFromRewind(level, uuid, gameTime)) {
				return;
			}
			CompoundTag saved = being.image().data().decode();
			// for its fight a dead dragon stays dead, whatever flies there
			if (StandProofHistory.wasProtectedDrop(saved, registries) || saved.getString("id").equals(DRAGON)) {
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
		EntityImage image = isPlayer ? AreaCopies.withInHand(being, registries, noRoom) : being.image();
		if (forWrite) {
			image = AreaCopies.without(image, copy -> stands.takeOut(copy, present.saved()));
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
