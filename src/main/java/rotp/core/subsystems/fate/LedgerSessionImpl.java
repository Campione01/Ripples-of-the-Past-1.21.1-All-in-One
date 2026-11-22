package rotp.core.subsystems.fate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.FateClip;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.LedgerSummary;
import rotp.core.api.phantom.PhantomMoment;
import rotp.core.api.phantom.PhantomMoments;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * A ledger coming due. Each node waits for its offset; a node whose subject is frozen in a time stop, offline or not
 * in memory waits on for him, the first until he is released, the others while the span lasts. A subject who died for
 * real since the landing has no nodes left: fate does not kill twice.
 *
 * <p>A moment sent to those who remember is taken back when its node will not come: at the session's end by a
 * cause, and for a subject who died for real or was taken out of this fate.</p>
 */
final class LedgerSessionImpl implements LedgerSession {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** How near a remembered moment must have happened for its phantom to be shown. */
	private static final double PHANTOM_RANGE = 48.0;

	/** A moment that comes due within the lead, and whom it was sent to. Kept until its node's time. */
	private static final class Ahead {
		private final FateNode node;
		private final UUID id = UUID.randomUUID();
		private final Set<UUID> sentTo = new HashSet<>(2);
		@Nullable private PhantomMoment moment;

		private Ahead(FateNode node) {
			this.node = node;
		}
	}

	private final FateRuntime runtime;
	private final UUID id = UUID.randomUUID();
	private final Ledger ledger;
	private final List<FateNode> nodes;
	private final ApplyRequest request;
	private final long landing;
	private final Set<UUID> exempt = new HashSet<>();
	private final Set<UUID> dead = new HashSet<>();
	private final List<FateNode> waiting = new ArrayList<>();
	/** The creature a recorded conversion made, to the one this loop's conversion made: its nodes are the new one's. */
	private final Map<UUID, UUID> converted = new HashMap<>();
	private final List<Ahead> ahead = new ArrayList<>();
	private int next;
	private int nextPhantom;
	private int applied;
	private int voided;
	private int shown;
	/** Nodes armed and still awaiting their attack: evasions and carried results. */
	private int guarded;
	private boolean ended;
	@Nullable private ResourceLocation endCause;

	LedgerSessionImpl(FateRuntime runtime, Ledger applied, ApplyRequest request) {
		this.runtime = runtime;
		this.request = request;
		this.landing = runtime.gameTime();
		this.exempt.addAll(request.exempt());
		Ledger tail = request.tail();
		if (tail == null) {
			this.ledger = applied;
		}
		else {
			// what an earlier loop had fated after this loop's cut stays fated
			List<FateNode> spliced = new ArrayList<>(applied.nodes());
			int length = applied.length();
			for (FateNode node : tail.nodes()) {
				if (node.offset() > applied.length()) {
					spliced.add(node);
					length = Math.max(length, node.offset());
				}
			}
			this.ledger = Ledger.of(applied.source(), spliced, Math.max(length, tail.length()), applied.truncated());
		}
		this.nodes = this.ledger.nodes();
	}

	@Override
	public UUID id() {
		return id;
	}

	@Override
	public ResourceLocation source() {
		return ledger.source();
	}

	@Override
	public boolean running() {
		return !ended;
	}

	@Override
	public int offset() {
		return (int) Math.max(0L, runtime.gameTime() - landing);
	}

	@Override
	public Ledger ledger() {
		return ledger;
	}

	@Override
	@Nullable
	public ResourceLocation endCause() {
		return endCause;
	}

	@Override
	public LedgerSummary summary() {
		return new LedgerSummary(nodes.size(), applied, voided, waiting.size() + guarded, nodes.size() - next, shown);
	}

	@Override
	public void exempt(UUID subject, ResourceLocation cause) {
		if (!ended && exempt.add(subject)) {
			runtime.dropGuards(this, subject);
			withdrawMomentsOf(subject);
			LOGGER.debug("Fate ledger: {} is out of the fate of {} ({})", subject, ledger.source(), cause);
		}
	}

	@Override
	public void end(ResourceLocation cause) {
		if (ended) {
			return;
		}
		voided += nodes.size() - next + waiting.size();
		next = nodes.size();
		waiting.clear();
		runtime.dropGuards(this, null);
		// nothing of this fate comes any more: what its viewers were sent goes from their clients at once
		Set<UUID> viewers = new HashSet<>();
		for (Ahead moment : ahead) {
			viewers.addAll(moment.sentTo);
		}
		ahead.clear();
		for (UUID viewerId : viewers) {
			ServerPlayer viewer = runtime.server.getPlayerList().getPlayer(viewerId);
			if (viewer != null) {
				PhantomMoments.withdrawAll(viewer, id);
			}
		}
		ended = true;
		endCause = cause;
		runtime.refreshFlags();
		LOGGER.debug("Fate ledger: the fate of {} ended by {}: {}", ledger.source(), cause, summary());
	}

	void diedForReal(UUID subject) {
		if (!ended) {
			died(subject);
		}
	}

	// none of his nodes comes any more, and the moments of them that were sent are taken back
	private void died(UUID subject) {
		if (dead.add(subject)) {
			runtime.dropGuards(this, subject);
			withdrawMomentsOf(subject);
		}
	}

	private void withdrawMomentsOf(UUID subject) {
		for (Iterator<Ahead> iterator = ahead.iterator(); iterator.hasNext();) {
			Ahead moment = iterator.next();
			if (subject.equals(subjectOf(moment.node))) {
				withdraw(moment);
				iterator.remove();
			}
		}
	}

	private void withdraw(Ahead moment) {
		for (UUID viewerId : moment.sentTo) {
			ServerPlayer viewer = runtime.server.getPlayerList().getPlayer(viewerId);
			if (viewer != null) {
				PhantomMoments.withdraw(viewer, moment.id);
			}
		}
		moment.sentTo.clear();
	}

	// who a node's subject is in this loop
	@Nullable
	private UUID subjectOf(FateNode node) {
		UUID recorded = node.subject();
		return recorded != null ? converted.getOrDefault(recorded, recorded) : null;
	}

	/** At the tick's end. */
	void tick(long now) {
		if (ended) {
			return;
		}
		int offset = (int) (now - landing);
		showPhantoms(offset);
		if (!waiting.isEmpty() || (next < nodes.size() && nodes.get(next).offset() <= offset)) {
			// the nodes that waited come first, and a subject's later nodes stay behind one of his that still waits
			List<FateNode> due = new ArrayList<>(waiting);
			waiting.clear();
			while (next < nodes.size() && nodes.get(next).offset() <= offset) {
				due.add(nodes.get(next++));
			}
			boolean over = offset > ledger.length();
			Set<UUID> held = new HashSet<>();
			for (FateNode node : due) {
				UUID subject = subjectOf(node);
				if (subject != null && held.contains(subject)) {
					waiting.add(node);
				}
				else if (comeDue(node, subject, over)) {
					held.add(subject);
				}
			}
		}
		if (next >= nodes.size() && waiting.isEmpty() && guarded == 0) {
			ended = true;
			ahead.clear();
			LOGGER.debug("Fate ledger: the fate of {} has come due: {}", ledger.source(), summary());
		}
	}

	/**
	 * @param spanOver the span has passed: who is not there now is not waited for any longer
	 * @return whether the node waits on for its subject
	 */
	private boolean comeDue(FateNode node, @Nullable UUID subject, boolean spanOver) {
		if (subject == null) {
			if (bringAbout(node, null)) {
				applied++;
			}
			else {
				voided++;
			}
			return false;
		}
		if (exempt.contains(subject) || dead.contains(subject)) {
			voided++;
			return false;
		}
		Entity found = runtime.find(subject);
		if (!(found instanceof LivingEntity living)) {
			// offline, or a creature that is not in memory: his node waits while the span lasts. A creature that was
			// born after the landing is gone with the rewind and never comes
			if (spanOver) {
				voided++;
				return false;
			}
			waiting.add(node);
			return true;
		}
		if (living.isDeadOrDying()) {
			died(subject);
			voided++;
			return false;
		}
		if (TimeStopState.shouldFreezeOnServer(living)) {
			// held by a time stop: the node comes due at his release, however long the stop
			waiting.add(node);
			return true;
		}
		if (living instanceof ServerPlayer player && (player.isCreative() || player.isSpectator())
				&& (node.kind().equals(FateKinds.DEATH) || node.kind().equals(FateKinds.INJURY))) {
			// he has stepped out of the game: nothing hurts him there, fate neither
			voided++;
			return false;
		}
		if (EvasionGuards.takes(node) || CarriedResults.takes(node)) {
			// a lasting node: it is armed now and settled by the attack it waits for
			guarded++;
			runtime.arm(this, living, node);
			return false;
		}
		if (bringAbout(node, living)) {
			applied++;
		}
		else {
			voided++;
		}
		if (living.isDeadOrDying()) {
			died(subject);
		}
		return false;
	}

	/** An armed node was settled: brought about, evaded, or void. */
	void guardDone(boolean done) {
		guarded--;
		if (done) {
			applied++;
		}
		else {
			voided++;
		}
	}

	/**
	 * A carried node is dealt: after its attacker's blow, or at its window's end in the name of the attacker, who is
	 * there (then he is pushed from its side, as by its blow).
	 */
	boolean bringAboutCarried(FateNode node, LivingEntity subject, @Nullable Entity attacker) {
		if (ended || exempt.contains(subject.getUUID()) || dead.contains(subject.getUUID())) {
			return false;
		}
		if (subject instanceof ServerPlayer player && (player.isCreative() || player.isSpectator())
				&& (node.kind().equals(FateKinds.DEATH) || node.kind().equals(FateKinds.INJURY))) {
			return false;
		}
		boolean dealt = bringAbout(node, subject);
		if (dealt && attacker != null && subject.isAlive() && !node.kind().equals(FateKinds.EFFECT_GAINED)) {
			subject.knockback(0.4, attacker.getX() - subject.getX(), attacker.getZ() - subject.getZ());
			subject.hurtMarked = true;
		}
		if (subject.isDeadOrDying()) {
			died(subject.getUUID());
		}
		return dealt;
	}

	private boolean bringAbout(FateNode node, @Nullable LivingEntity subject) {
		try {
			if (subject == null) {
				return FateApplier.bringAboutScene(runtime, node);
			}
			if (node.kind().equals(FateKinds.BLOCK_USE)) {
				// a place that holds another kind of block now does not take it
				return subject instanceof ServerPlayer player && FateApplier.bringAboutBlockUse(runtime, player, node);
			}
			Mob outcome = FateApplier.bringAbout(runtime, subject, node);
			if (outcome != null && node.kind().equals(FateKinds.CONVERSION) && node.payload().hasUUID("Outcome")) {
				converted.put(node.payload().getUUID("Outcome"), outcome.getUUID());
			}
			return true;
		}
		catch (RuntimeException exception) {
			LOGGER.error("Fate ledger: the node {} of {} could not be brought about", node.kind(), node.subject(), exception);
			return false;
		}
	}

	// Those who remember see a death or a large injury that happened near them before it comes due, and nothing else.
	// A moment is sent once to each of them, when he is in its range for the first time within the lead; his client
	// lets it appear by its own setting and keeps to the nearest few. A moment stays on the list until its node's
	// time, so that it can be taken back.
	private void showPhantoms(int offset) {
		int lead = request.phantomLeadTicks();
		if (request.rememberedBy().isEmpty() || lead <= 0) {
			return;
		}
		while (nextPhantom < nodes.size() && nodes.get(nextPhantom).offset() <= offset + lead) {
			FateNode node = nodes.get(nextPhantom++);
			if (node.clip() != null && node.offset() > offset) {
				ahead.add(new Ahead(node));
			}
		}
		for (Iterator<Ahead> iterator = ahead.iterator(); iterator.hasNext();) {
			Ahead moment = iterator.next();
			FateNode node = moment.node;
			UUID subject = subjectOf(node);
			int left = node.offset() - offset;
			if (left < 1) {
				// its time has come: the phantom goes by itself
				iterator.remove();
				continue;
			}
			if (exempt.contains(subject) || dead.contains(subject)) {
				withdraw(moment);
				iterator.remove();
				continue;
			}
			FateClip clip = node.clip();
			FateClip.Pose place = clip.atNode();
			for (UUID viewerId : request.rememberedBy()) {
				if (moment.sentTo.contains(viewerId)) {
					continue;
				}
				ServerPlayer viewer = runtime.server.getPlayerList().getPlayer(viewerId);
				if (viewer == null || !viewer.level().dimension().equals(clip.dimension())
						|| viewer.distanceToSqr(place.x(), place.y(), place.z()) > PHANTOM_RANGE * PHANTOM_RANGE) {
					continue;
				}
				moment.sentTo.add(viewerId);
				try {
					if (moment.moment == null) {
						moment.moment = clip.moment(runtime.server.registryAccess());
					}
					if (PhantomMoments.show(viewer, moment.moment, PhantomMoments.GOLD, left, moment.id, id)) {
						shown++;
					}
				}
				catch (RuntimeException exception) {
					LOGGER.error("Fate ledger: the phantom of a moment could not be shown to {}",
							viewer.getGameProfile().getName(), exception);
				}
			}
		}
	}
}
