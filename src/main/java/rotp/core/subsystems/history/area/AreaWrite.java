package rotp.core.subsystems.history.area;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import it.unimi.dsi.fastutil.longs.LongSet;

import rotp.core.api.history.AreaEntry;
import rotp.core.api.history.AreaRefusal;
import rotp.core.api.history.StandHands;
import rotp.core.api.rollback.AtomicRollbackJournal;
import rotp.core.api.time.event.RewindAppliedEvent;
import rotp.core.mixin.history.PlayerListHistoryInvoker;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.StandUtil;
import rotp.core.subsystems.history.HistoryRuntime;
import rotp.core.subsystems.history.apply.EntityWork;
import rotp.core.subsystems.history.apply.PlayerWork;
import rotp.core.subsystems.history.apply.Recovery;
import rotp.core.subsystems.history.apply.StandLinks;
import rotp.core.subsystems.history.copy.Leftovers;
import rotp.core.subsystems.history.image.EntityImage;
import rotp.core.subsystems.history.pending.PendingStore;
import rotp.core.subsystems.timestop.TimeStopState;
import rotp.core.subsystems.uniqueness.CreatureStands;
import rotp.core.subsystems.uniqueness.StandUniqueness;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;

/**
 * One write of a place, within one tick: it happens wholly or not at all. Each step has its inverse; when a step fails,
 * its own inverse and those of all steps before it run backwards, and until the write is kept the caller can have the
 * same done to a write that succeeded.
 *
 * <p>Nothing outside hears of the blocks while it runs. {@link #keep} tells the edge of the place, the clients and the
 * rest once the write stands.</p>
 */
final class AreaWrite {
	private static final Logger LOGGER = LogUtils.getLogger();

	private final HistoryRuntime runtime;
	private final ServerLevel level;
	private final AreaChange change;
	private final AreaDelta delta;
	private final EntityWork.Plan beings = new EntityWork.Plan();
	/** The creatures and things that are there now and go, or go back. */
	private final List<Entity> goers = new ArrayList<>();
	private final AreaClaims claims = new AreaClaims();
	private final AreaBlocks blocks;
	private final AreaTies ties;
	private final AreaRoom room;
	private final AreaGifts gifts;
	@Nullable private final AreaDiscs discs;
	private final List<AtomicRollbackJournal.Entry> steps;
	private final List<AreaChange.PlayerChange> playersReloaded = new ArrayList<>();
	/** What the players who went back have no room for. */
	private final Map<UUID, List<ItemStack>> playersOver = new LinkedHashMap<>();
	/** Players whose Stand was out until this write called it back, with what it held. For creatures {@link #beings} knows. */
	private final Map<UUID, StandHands> standsCalledBack = new LinkedHashMap<>();
	/** What the Stands of the players who went back held then. */
	private final Map<UUID, StandHands> playerHands = new LinkedHashMap<>();
	private long epoch;
	private int applySerial;

	/**
	 * Prepares everything that can be prepared without touching the world; throws if the plan does not fit it any more.
	 *
	 * @param last a step of the caller that belongs to the write and runs when all others are done; null for none
	 */
	AreaWrite(HistoryRuntime runtime, AreaChange change, @Nullable AtomicRollbackJournal.Entry last) {
		this.runtime = runtime;
		this.level = change.chunks().level;
		this.change = change;
		this.delta = change.delta();
		delta.beingsBefore().forEach((uuid, image) -> {
			Entity entity = level.getEntity(uuid);
			if (entity == null) {
				throw new IllegalStateException("Nobody here with the id " + uuid);
			}
			AreaCopies.nameGoing(beings, entity, image, delta.beingsAfter().get(uuid));
			goers.add(entity);
		});
		delta.beingsAfter().forEach((uuid, image) -> {
			if (!delta.beingsBefore().containsKey(uuid)) {
				AreaCopies.nameComing(beings, uuid, image, change.keptOf(uuid));
			}
		});
		List<Entity> exchanged = new ArrayList<>(goers);
		for (AreaChange.PlayerChange player : change.players()) {
			exchanged.add(requirePlayer(player.uuid()));
		}
		this.blocks = new AreaBlocks(change, claims);
		this.ties = new AreaTies(level, exchanged);
		this.room = new AreaRoom(level, delta);
		this.gifts = new AreaGifts(runtime.server, change.handout());
		// no note and no record of a write knows of discs, and an undo brings none back
		this.discs = change.rewind() != null ? new AreaDiscs(runtime.server, change) : null;

		List<AtomicRollbackJournal.Entry> all = new ArrayList<>(List.of(
				AtomicRollbackJournal.entry("area.stands", this::callStandsBack, () -> {}),
				AtomicRollbackJournal.entry("area.claims", this::giveUpClaims, this::undoClaims),
				AtomicRollbackJournal.entry("area.blocks", blocks::apply, blocks::undo),
				AtomicRollbackJournal.entry("area.ticks", () -> exchangeTicks(delta.ticksAfter()),
						() -> exchangeTicks(delta.ticksBefore())),
				AtomicRollbackJournal.entry("area.ties", () -> {}, this::undoTies),
				AtomicRollbackJournal.entry("area.beings", this::exchangeBeings,
						() -> AreaCopies.undoExchange(runtime, beings)),
				AtomicRollbackJournal.entry("area.players", this::reloadPlayers, this::undoPlayers),
				AtomicRollbackJournal.entry("area.renew_ties", ties::renew, () -> {}),
				AtomicRollbackJournal.entry("area.new_claims", this::takeClaims, claims::undoTaken),
				AtomicRollbackJournal.entry("area.room", () -> room.make(this::standsAsThen), room::undo),
				AtomicRollbackJournal.entry("area.gifts", gifts::hand, gifts::undo)));
		if (discs != null) {
			all.add(AtomicRollbackJournal.entry("area.discs", discs::move, discs::undo));
		}
		if (last != null) {
			all.add(last);
		}
		this.steps = List.copyOf(all);
	}

	/**
	 * An {@link Error} on the way is thrown on once everything is taken back: the game comes down with it, and saves the
	 * world as it is then.
	 *
	 * @return {@link AreaRefusal#NONE}, or that it failed and how far the world is as before; {@link NotTaken#add} says
	 *         whether it is worth another try
	 */
	AreaRefusal apply() {
		AtomicRollbackJournal.Outcome outcome = null;
		Error error = null;
		Recovery recovery = new Recovery();
		runtime.beginApply();
		try {
			outcome = AtomicRollbackJournal.apply(steps);
		}
		catch (Error broken) {
			// the journal runs no inverse for an error
			error = broken;
			takeStepsBack(recovery);
		}
		finally {
			runtime.endApply();
		}
		applySerial = runtime.applySerial();
		if (error != null) {
			LOGGER.error("Area write in {} met an error and is taken back", level.dimension().location(), error);
			finishTakingBack(recovery);
			throw error;
		}
		if (outcome.applied()) {
			return AreaRefusal.NONE;
		}
		if (beings.notTaken.isEmpty() && blocks.notTaken().isEmpty()) {
			LOGGER.error("Area write in {} failed and was taken back", level.dimension().location(), outcome.failure());
		}
		else {
			LOGGER.info("Area write in {}: {} creatures or things and {} blocks were not taken; they are left out",
					level.dimension().location(), beings.notTaken.size(), blocks.notTaken().size());
		}
		for (AtomicRollbackJournal.InverseFailure failure : outcome.inverseFailures()) {
			LOGGER.error("Area write: the inverse of {} failed", failure.entryId(), failure.failure());
		}
		boolean restored = callStandsOut();
		if (outcome.fullyRestored() && restored) {
			return AreaRefusal.FAILED;
		}
		// whatever the place holds now, the players around have to see that
		safely("showing the blocks", () -> AreaClients.show(change.chunks(), delta));
		return AreaRefusal.FAILED_IN_PART;
	}

	/** The number under which the write was applied, see {@link HistoryRuntime#applySerial}. */
	int applySerial() {
		return applySerial;
	}

	/** Whether no other write or rewind was applied to the world since. Only then may it be taken back. */
	boolean isLatest() {
		return applySerial == runtime.applySerial();
	}

	/**
	 * Takes a write back that succeeded, exactly.
	 *
	 * @return false if an inverse failed; the log says which
	 */
	boolean takeBack() {
		Recovery recovery = new Recovery();
		runtime.beginApply();
		try {
			takeStepsBack(recovery);
		}
		finally {
			runtime.endApply();
		}
		boolean restored = finishTakingBack(recovery);
		if (recovery.failure() instanceof Error error) {
			throw error;
		}
		return restored;
	}

	/** Every inverse, the last step's first. One whose step has not run finds nothing to take back. */
	private void takeStepsBack(Recovery recovery) {
		for (int index = steps.size() - 1; index >= 0; index--) {
			recovery.attempt(steps.get(index).inverse());
		}
	}

	/** @return whether the world is as it was before the write; the log says what is not */
	private boolean finishTakingBack(Recovery recovery) {
		boolean restored = callStandsOut();
		if (recovery.failure() == null) {
			return restored;
		}
		LOGGER.error("Area write in {} could be taken back only in part", level.dimension().location(), recovery.failure());
		// whatever the place holds now, the players around have to see that
		safely("showing the blocks", () -> AreaClients.show(change.chunks(), delta));
		return false;
	}

	/** After {@link #apply} failed: the creatures and things that were not taken, and whoever rides them. */
	Set<UUID> beingsNotTaken() {
		Set<UUID> all = new LinkedHashSet<>(beings.notTaken.keySet());
		boolean more = !all.isEmpty();
		while (more) {
			more = false;
			for (Map.Entry<UUID, EntityImage> being : delta.beingsAfter().entrySet()) {
				if (all.contains(being.getValue().vehicle())) {
					more |= all.add(being.getKey());
				}
			}
		}
		return all;
	}

	/** After {@link #apply} failed: the cells whose block broke, by packed position. */
	LongSet cellsNotTaken() {
		return blocks.notTaken();
	}

	// ---- the steps

	private void callStandsBack() {
		for (AreaChange.PlayerChange player : change.players()) {
			StandHands held = StandLinks.recall(requirePlayer(player.uuid()));
			if (held != null) {
				standsCalledBack.put(player.uuid(), held);
			}
		}
		goers.forEach(goer -> EntityWork.callStandBack(beings, goer));
	}

	// not one of the inverses: a Stand that is called out joins the level as any other entity, after the exchange
	private boolean callStandsOut() {
		boolean all = true;
		for (Map<UUID, StandHands> users : List.of(standsCalledBack, beings.standsCalledBack)) {
			for (Map.Entry<UUID, StandHands> user : users.entrySet()) {
				all &= safely("calling a Stand out again", () -> callOut(user.getKey()));
				all &= safely("giving a Stand what it held", () -> giveHands(user.getKey(), user.getValue()));
			}
			users.clear();
		}
		return all;
	}

	private void giveHands(UUID uuid, StandHands held) {
		if (level.getEntity(uuid) instanceof LivingEntity user) {
			StandLinks.giveHands(user, held);
		}
		else if (!held.isEmpty()) {
			throw new IllegalStateException("Nobody is here with the id " + uuid + ", whose Stand held " + held.stacks());
		}
	}

	private void callOut(UUID uuid) {
		if (level.getEntity(uuid) instanceof LivingEntity user && user.isAlive()) {
			StandLinks.callOut(user);
		}
	}

	private void giveUpClaims() {
		for (Entity entity : goers) {
			if (entity instanceof Villager villager) {
				claims.giveUp(villager);
			}
		}
	}

	private void undoClaims() {
		Recovery recovery = new Recovery();
		recovery.attempt(claims::undoWrittenOver);
		recovery.attempt(claims::undoGivenUp);
		recovery.throwIfFailed();
	}

	private void takeClaims() {
		for (Entity here : beings.restored()) {
			if (here instanceof Villager villager) {
				claims.take(villager);
			}
		}
	}

	private void exchangeTicks(DueTicks ticks) {
		DueTicks.clear(level, change.chunks().all(), change.written());
		ticks.schedule(level);
	}

	private void exchangeBeings() {
		if (!goers.isEmpty() || !beings.creations.isEmpty()) {
			epoch = PendingStore.global(runtime.server).nextEpoch();
			AreaCopies.exchange(runtime, beings, epoch);
		}
	}

	private void reloadPlayers() {
		for (AreaChange.PlayerChange player : change.players()) {
			playersReloaded.add(player);
			playerHands.put(player.uuid(), AreaCopies.putBack(runtime, requirePlayer(player.uuid()), player.after(),
					playersOver.computeIfAbsent(player.uuid(), uuid -> new ArrayList<>())));
			if (!seat(player.uuid(), player.after())) {
				AreaCopies.reportOnce(EntityType.PLAYER, "was not let back on what it rode and stands beside it", null);
			}
		}
	}

	private void undoPlayers() {
		playersOver.clear();
		playerHands.clear();
		Recovery recovery = new Recovery();
		for (int index = playersReloaded.size() - 1; index >= 0; index--) {
			AreaChange.PlayerChange player = playersReloaded.get(index);
			recovery.attempt(() -> PlayerWork.undo(runtime, requirePlayer(player.uuid()), player.before()));
		}
		recovery.throwIfFailed();
	}

	// what they rode may have been exchanged too, so this waits until the beings are back
	private void undoTies() {
		Recovery recovery = new Recovery();
		for (AreaChange.PlayerChange player : playersReloaded) {
			recovery.attempt(() -> {
				if (!seat(player.uuid(), player.before())) {
					throw new IllegalStateException("Could not seat " + player.uuid());
				}
			});
		}
		playersReloaded.clear();
		recovery.attempt(ties::renew);
		recovery.throwIfFailed();
	}

	/** Whether somebody was put where they stood at a moment, in a place that is again all it was then. */
	private boolean standsAsThen(Entity body) {
		return change.rewind() != null && !change.rewind().isAgain() && change.counts().blocksLeft() == 0
				&& (delta.beingsAfter().containsKey(body.getUUID()) && !change.rewind().letOut().contains(body.getUUID())
						|| playersReloaded.stream().anyMatch(player -> player.uuid().equals(body.getUUID())));
	}

	/** @return false if they are not let on what they ride in the copy; what is gone nobody has to sit on */
	private boolean seat(UUID uuid, EntityImage image) {
		ServerPlayer player = requirePlayer(uuid);
		Entity vehicle = image.vehicle() != null ? player.serverLevel().getEntity(image.vehicle()) : null;
		return vehicle == null || vehicle == player || !vehicle.isAlive() || player.getVehicle() == vehicle
				|| player.startRiding(vehicle, true);
	}

	private ServerPlayer requirePlayer(UUID uuid) {
		ServerPlayer player = runtime.server.getPlayerList().getPlayer(uuid);
		if (player == null) {
			throw new IllegalStateException("No player online with the id " + uuid);
		}
		return player;
	}

	// ---- once it stands

	/**
	 * The write stands from here on: what follows may fail without taking it back.
	 *
	 * @param place whose write it is, and where
	 */
	void keep(AreaEntry place) {
		safely("settling the edge", () -> AreaEdge.settle(level, delta, change.settled()));
		safely("showing the blocks", () -> AreaClients.show(change.chunks(), delta));
		for (ChunkPos chunk : delta.chunks()) {
			safely("telling the machines", () -> level.invalidateCapabilities(chunk));
		}
		PendingStore pending = PendingStore.existingGlobal(runtime.server);
		for (Map.Entry<UUID, EntityImage> being : delta.beingsAfter().entrySet()) {
			if (pending != null) {
				pending.renewTombstone(being.getKey(), epoch);
			}
		}
		safely("laying down what a block does not take", blocks::layLeftovers);
		safely("laying down what an entity no longer takes", beings::layLeftovers);
		playersOver.forEach((uuid, stacks) -> safely("laying down what a player has no room for", () -> {
			ServerPlayer player = requirePlayer(uuid);
			Leftovers.lay(player.serverLevel(), player.position(), stacks);
		}));
		playersOver.clear();
		for (UUID user : change.standsOut()) {
			safely("calling a Stand out again", () -> callOut(user));
		}
		playerHands.forEach((uuid, held) -> safely("giving a Stand what it held", () -> StandLinks.returnHands(
				requirePlayer(uuid), held, standsCalledBack.getOrDefault(uuid, StandHands.EMPTY))));
		// nobody has noted what a creature's Stand held then, so it keeps what it has; what stays of one that is gone is laid
		beings.standsCalledBack.forEach((uuid, held) -> safely("giving a Stand what it held", () -> {
			if (level.getEntity(uuid) instanceof LivingEntity user) {
				StandLinks.giveHands(user, held);
			}
		}));
		if (!playersReloaded.isEmpty()) {
			safely("recording the players' Stands", () -> {
				for (AreaChange.PlayerChange change : playersReloaded) {
					ServerPlayer player = requirePlayer(change.uuid());
					StandPower power = StandPower.get(player);
					StandUtil.trackTakenStand(player, power != null ? power.getPowerType() : null);
					StandUniqueness.sync(player);
				}
			});
		}
		safely("recording the creatures' Stands", () -> CreatureStands.settleThoseBack(level.getServer()));
		AreaChange.Rewind rewind = change.rewind();
		if (rewind != null) {
			beings.restored().stream().filter(back -> rewind.turnedBack().containsKey(back.getUUID()))
					.forEach(back -> runtime.goesOnAs(rewind.turnedBack().get(back.getUUID()), back));
		}
		if (rewind != null && !rewind.isAgain()) {
			safely("telling the abilities of time", () -> RewindAppliedEvent.post(online(place.label().owner()), level,
					rewind.gameTime(), place.shape().bounds(), place.label().source(), rewind.staying(), rewind.staying()));
		}
		List<Entity> placed = beings.restored();
		placed.addAll(room.moved());
		for (AreaChange.PlayerChange player : playersReloaded) {
			placed.add(online(player.uuid()));
		}
		for (Entity entity : placed) {
			if (entity != null && !entity.isRemoved()) {
				safely("holding a body in stopped time", () -> TimeStopState.repinOrReleaseOnServer(entity));
			}
		}
		// after a crash the place is finished from the write's file, which says nothing of the record of discs and of players:
		// what those who stay have put in or carried out since they were saved last would be gone or there twice, and so would
		// what an undo has taken out of a bag
		PlayerList players = runtime.server.getPlayerList();
		for (ServerPlayer player : List.copyOf(players.getPlayers())) {
			if (rewind != null || change.handout().taken().stream().anyMatch(price -> price.player().equals(player.getUUID()))) {
				safely("saving a player", () -> ((PlayerListHistoryInvoker) players).jojo_ripples$save(player));
			}
		}
		if (discs != null && discs.hasMoved()) {
			safely("saving the record of discs", () -> runtime.server.overworld().getDataStorage().save());
		}
	}

	@Nullable
	private ServerPlayer online(@Nullable UUID player) {
		return player != null ? runtime.server.getPlayerList().getPlayer(player) : null;
	}

	private static boolean safely(String what, Runnable step) {
		try {
			step.run();
			return true;
		}
		catch (RuntimeException exception) {
			LOGGER.error("Area write: {} failed", what, exception);
			return false;
		}
	}
}
