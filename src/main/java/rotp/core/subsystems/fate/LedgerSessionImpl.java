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
import rotp.core.api.fate.FateMomentPresenter;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.LedgerSummary;
import rotp.core.subsystems.timestop.TimeStopState;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * A ledger coming due. Each node waits for its offset; a node whose subject is frozen in a time stop, offline or not
 * in memory waits on for him, the first until he is released, the others while the span lasts. A subject who died for
 * real since the landing has no nodes left: fate does not kill twice.
 */
final class LedgerSessionImpl implements LedgerSession {
	private static final Logger LOGGER = LogUtils.getLogger();
	/** How near a remembered moment must have happened for its phantom to be shown, and how many at once. */
	private static final double PHANTOM_RANGE = 48.0;
	private static final int MAX_PHANTOMS = 8;

	private final FateRuntime runtime;
	private final UUID id = UUID.randomUUID();
	private final Ledger ledger;
	private final List<FateNode> nodes;
	private final ApplyRequest request;
	private final long landing;
	private final Set<UUID> exempt = new HashSet<>();
	private final Set<UUID> dead = new HashSet<>();
	private final List<FateNode> waiting = new ArrayList<>();
	/** Per viewer, the offsets of the nodes whose phantoms he is being shown. */
	private final Map<UUID, List<Integer>> phantoms = new HashMap<>();
	private int next;
	private int nextPhantom;
	private int applied;
	private int voided;
	private int shown;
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
		return new LedgerSummary(nodes.size(), applied, voided, waiting.size(), nodes.size() - next, shown);
	}

	@Override
	public void exempt(UUID subject, ResourceLocation cause) {
		if (!ended && exempt.add(subject)) {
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
		ended = true;
		endCause = cause;
		runtime.refreshFlags();
		LOGGER.debug("Fate ledger: the fate of {} ended by {}: {}", ledger.source(), cause, summary());
	}

	void diedForReal(UUID subject) {
		if (!ended) {
			dead.add(subject);
		}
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
				if (held.contains(node.subject())) {
					waiting.add(node);
				}
				else if (comeDue(node, over)) {
					held.add(node.subject());
				}
			}
		}
		if (next >= nodes.size() && waiting.isEmpty()) {
			ended = true;
			LOGGER.debug("Fate ledger: the fate of {} has come due: {}", ledger.source(), summary());
		}
	}

	/**
	 * @param spanOver the span has passed: who is not there now is not waited for any longer
	 * @return whether the node waits on for its subject
	 */
	private boolean comeDue(FateNode node, boolean spanOver) {
		UUID subject = node.subject();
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
			dead.add(subject);
			voided++;
			return false;
		}
		if (TimeStopState.shouldFreezeOnServer(living)) {
			// held by a time stop: the node comes due at his release, however long the stop
			waiting.add(node);
			return true;
		}
		try {
			FateApplier.bringAbout(runtime, living, node);
			applied++;
		}
		catch (RuntimeException exception) {
			voided++;
			LOGGER.error("Fate ledger: the node {} of {} could not be brought about", node.kind(), subject, exception);
		}
		if (living.isDeadOrDying()) {
			dead.add(subject);
		}
		return false;
	}

	// the one who remembers sees a death or a large injury near him shortly before it comes due, and nothing else
	private void showPhantoms(int offset) {
		FateMomentPresenter presenter = FateRuntime.presenter;
		int lead = request.phantomLeadTicks();
		if (request.rememberedBy().isEmpty() || lead <= 0) {
			return;
		}
		for (List<Integer> active : phantoms.values()) {
			for (Iterator<Integer> iterator = active.iterator(); iterator.hasNext();) {
				if (iterator.next() <= offset) {
					iterator.remove();
				}
			}
		}
		while (nextPhantom < nodes.size() && nodes.get(nextPhantom).offset() <= offset + lead) {
			FateNode node = nodes.get(nextPhantom++);
			FateClip clip = node.clip();
			if (clip == null || node.offset() <= offset || exempt.contains(node.subject()) || dead.contains(node.subject())) {
				continue;
			}
			for (UUID viewerId : request.rememberedBy()) {
				ServerPlayer viewer = runtime.server.getPlayerList().getPlayer(viewerId);
				if (viewer == null) {
					continue;
				}
				FateClip.Pose place = clip.atNode();
				List<Integer> active = phantoms.computeIfAbsent(viewerId, uuid -> new ArrayList<>());
				if (active.size() >= MAX_PHANTOMS || !viewer.level().dimension().equals(clip.dimension())
						|| viewer.distanceToSqr(place.x(), place.y(), place.z()) > PHANTOM_RANGE * PHANTOM_RANGE) {
					continue;
				}
				active.add(node.offset());
				shown++;
				if (presenter != null) {
					try {
						presenter.show(viewer, node, node.offset() - offset);
					}
					catch (RuntimeException exception) {
						LOGGER.error("Fate ledger: the phantom of a moment could not be shown to {}",
								viewer.getGameProfile().getName(), exception);
					}
				}
			}
		}
	}
}
