package rotp.core.subsystems.fate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import rotp.core.api.fate.ApplyRequest;
import rotp.core.api.fate.CauseVisual;
import rotp.core.api.fate.FateClip;
import rotp.core.api.fate.FateKinds;
import rotp.core.api.fate.FateNode;
import rotp.core.api.fate.Ledger;
import rotp.core.api.fate.LedgerRecording;
import rotp.core.api.fate.LedgerRequest;
import rotp.core.api.fate.LedgerSession;
import rotp.core.api.fate.NodeHandler;
import rotp.core.api.fate.SceneHandler;
import rotp.core.api.history.HistoryPreservation;
import rotp.core.api.history.HistorySession;
import rotp.core.subsystems.fate.clip.ClipRing;
import rotp.core.subsystems.history.HistorySettings;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * The fate ledgers of one running server: the recordings being written and the sessions coming due. It holds nothing
 * while neither exists, and every hook reads one flag first. Server thread only.
 */
public final class FateRuntime {
	private static final Logger LOGGER = LogUtils.getLogger();

	@Nullable private static volatile FateRuntime current;
	/** Whether a recording takes nodes right now. Read by the hooks before anything else. */
	public static volatile boolean recording;
	/** Whether a session is coming due: a real death must be heard so that fate does not kill twice. */
	public static volatile boolean running;
	/** Set while a node is brought about: what that does is not a new change, it is the node again. */
	public static boolean applying;
	/** Whether a lasting node waits for an attack: the hooks of attacks read it first. */
	public static volatile boolean guarding;

	static final Map<ResourceLocation, NodeHandler> KINDS = new ConcurrentHashMap<>();
	static final Map<ResourceLocation, SceneHandler> SCENES = new ConcurrentHashMap<>();
	static final Map<ResourceLocation, NodeHandler> ATTACHMENT_HANDLERS = new ConcurrentHashMap<>();
	static final Map<ResourceLocation, CauseVisual> VISUALS = new ConcurrentHashMap<>();
	static final List<String> ADDON_MOD_DATA_DENY = new CopyOnWriteArrayList<>();
	/** The mod family's own attachments hold live state: they take part through a handler, never key by key. */
	static final List<String> BUILT_IN_MOD_DATA_DENY = List.of("jojo_ripples:*", "rotp_*");
	@Nullable static volatile Predicate<String> modDataFilterForTest;

	public final MinecraftServer server;
	final List<LedgerRecordingImpl> recordings = new ArrayList<>();
	final List<LedgerSessionImpl> sessions = new ArrayList<>();
	final ClipRing ring = new ClipRing();
	final Map<UUID, PlayerLook> looks = new HashMap<>();
	final EvasionGuards evasions = new EvasionGuards(this);
	private int barrierEpoch;
	/** The subjects a fate's dodge made evade a hit in this tick. */
	private final java.util.Set<LivingEntity> evadedNow = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
	final CarriedResults carried = new CarriedResults(this);
	private int ticks;

	private FateRuntime(MinecraftServer server) {
		this.server = server;
	}

	// ---- life

	public static void serverStarting(MinecraftServer server) {
		current = new FateRuntime(server);
		resetFlags();
	}

	public static void serverStopped(MinecraftServer server) {
		FateRuntime runtime = current;
		if (runtime != null && runtime.server == server) {
			current = null;
			resetFlags();
		}
	}

	private static void resetFlags() {
		recording = false;
		running = false;
		applying = false;
		guarding = false;
		ClipRing.active = false;
	}

	/** The runtime of the running server, on its thread; null for any other server, thread or time. */
	@Nullable
	public static FateRuntime of(@Nullable MinecraftServer server) {
		FateRuntime runtime = current;
		return runtime != null && runtime.server == server && server.isSameThread() && server.isRunning() ? runtime : null;
	}

	/** For the hooks, which already know their thread. */
	@Nullable
	public static FateRuntime current() {
		return current;
	}

	// ---- registries

	public static void registerNodeKind(ResourceLocation kind, NodeHandler handler) {
		if (KINDS.putIfAbsent(kind, handler) != null) {
			throw new IllegalStateException("The fate node kind " + kind + " is registered already");
		}
	}

	public static void registerSceneKind(ResourceLocation kind, SceneHandler handler) {
		if (SCENES.putIfAbsent(kind, handler) != null) {
			throw new IllegalStateException("The fate scene kind " + kind + " is registered already");
		}
	}

	public static void registerAttachmentHandler(ResourceLocation attachment, NodeHandler handler) {
		if (ATTACHMENT_HANDLERS.putIfAbsent(attachment, handler) != null) {
			throw new IllegalStateException("The fate handler of the attachment " + attachment + " is registered already");
		}
	}

	public static void registerCauseVisual(ResourceLocation cause, CauseVisual visual) {
		VISUALS.put(cause, visual);
	}

	public static void denyModData(String pattern) {
		if (!ADDON_MOD_DATA_DENY.contains(pattern)) {
			ADDON_MOD_DATA_DENY.add(pattern);
		}
	}

	/** For a game test, which has only the core's own attachments to work with: the ones to take; null for the rules. */
	public static void setModDataFilterForTest(@Nullable Predicate<String> taken) {
		modDataFilterForTest = taken;
	}

	/** Whether a data attachment is recorded and set key by key: not denied by the core, an add-on or the server. */
	static boolean patchesModData(String attachment) {
		Predicate<String> forTest = modDataFilterForTest;
		if (forTest != null) {
			return forTest.test(attachment);
		}
		return !HistorySettings.matches(BUILT_IN_MOD_DATA_DENY, attachment)
				&& !HistorySettings.matches(ADDON_MOD_DATA_DENY, attachment)
				&& !HistorySettings.matches(HistorySettings.fateModDataDenyList(), attachment);
	}

	/** Explicit player attachment exclusions also apply when an attachment has its own handler. */
	static boolean excludesPlayerModData(String id) {
		return HistoryPreservation.isPlayerAttachmentKept(id)
				|| HistorySettings.matches(ADDON_MOD_DATA_DENY, id)
				|| HistorySettings.matches(HistorySettings.fateModDataDenyList(), id);
	}

	static boolean excludesPlayerModData(FateNode node) {
		return node.kind().equals(FateKinds.MOD_DATA) && excludesPlayerModData(node.payload().getString("Attachment"));
	}

	// ---- recordings and sessions

	public LedgerRecording record(LedgerRequest request) {
		LedgerRecordingImpl opened = new LedgerRecordingImpl(this, request);
		recordings.add(opened);
		refreshFlags();
		return opened;
	}

	public LedgerSession apply(Ledger ledger, ApplyRequest request) {
		LedgerSessionImpl session = new LedgerSessionImpl(this, ledger, request);
		sessions.add(session);
		refreshFlags();
		return session;
	}

	void closed(LedgerRecordingImpl closed) {
		recordings.remove(closed);
		refreshFlags();
	}

	public List<LedgerSession> sessions() {
		return List.copyOf(sessions);
	}

	public List<LedgerRecording> recordings() {
		return List.copyOf(recordings);
	}

	void refreshFlags() {
		boolean takes = false;
		boolean clips = false;
		for (LedgerRecordingImpl open : recordings) {
			takes |= open.takes();
			clips |= open.takes() && open.detail() == LedgerRecording.Detail.FULL;
		}
		recording = takes;
		if (ClipRing.active && !clips) {
			ring.clear();
		}
		ClipRing.active = clips;
		if (!takes) {
			looks.clear();
		}
		boolean due = false;
		for (LedgerSessionImpl session : sessions) {
			due |= session.running();
		}
		running = due;
		guarding = evasions.any() || carried.any();
	}

	/** A lasting node of a session came due: it waits for its attack from now. */
	void arm(LedgerSessionImpl session, LivingEntity subject, FateNode node) {
		if (EvasionGuards.takes(node)) {
			evasions.arm(session, subject, node, gameTime());
		}
		else {
			carried.arm(session, subject, node, gameTime());
		}
		guarding = true;
	}

	/** A session ended, or its subject is out of it or dead: what of his still waited goes, void. */
	void dropGuards(LedgerSessionImpl session, @Nullable UUID subject) {
		if (guarding) {
			evasions.drop(session, subject);
			carried.drop(session, subject);
			guarding = evasions.any() || carried.any();
		}
	}

	long now() {
		return gameTime();
	}

	/** The runtime of the subject's server, on its thread, while a lasting node waits; null on a client. */
	@Nullable
	public static FateRuntime guardedFor(@Nullable Entity subject) {
		return guarding && subject != null && subject.level() instanceof ServerLevel level ? of(level.getServer()) : null;
	}

	/**
	 * From the hit's start, before any listener: whether a fate's dodge makes it no hit at all. A hit not evaded may take
	 * a capped injury, whose cap its attack then keeps to (CarriedResults).
	 */
	public static boolean evadesIncoming(LivingEntity victim, net.neoforged.neoforge.common.damagesource.DamageContainer container) {
		FateRuntime runtime = guardedFor(victim);
		if (runtime == null || applying || rotp.core.api.fate.FateLedger.isFate(container.getSource())) {
			return false;
		}
		net.minecraft.world.damagesource.DamageSource source = container.getSource();
		long now = runtime.gameTime();
		if (runtime.evasions.evadesHit(victim, source, container, now)) {
			runtime.evadedNow.add(victim);
			markAttacker(victim, source);
			return true;
		}
		runtime.carried.take(victim, source, container, now);
		return false;
	}

	// an evaded blow is no contact (no Thorns, no damage), but he was attacked: his pets and allies know by whom (NH-11)
	// as LivingEntity.hurt names its attacker (R4-04): the anger where the blow would anger, and the kill credit of a player,
	// or of a tamed creature's owning player, for 100 ticks whatever the anger
	private static void markAttacker(LivingEntity victim, net.minecraft.world.damagesource.DamageSource source) {
		Entity entity = source.getEntity();
		if (entity == null || entity == victim) {
			return;
		}
		if (entity instanceof LivingEntity attacker && !source.is(net.minecraft.tags.DamageTypeTags.NO_ANGER)
				&& (!source.is(net.minecraft.world.damagesource.DamageTypes.WIND_CHARGE)
						|| !victim.getType().is(net.minecraft.tags.EntityTypeTags.NO_ANGER_FROM_WIND_CHARGE))) {
			victim.setLastHurtByMob(attacker);
		}
		var credit = (rotp.core.mixin.fate.LivingEntityKillCreditFateAccessor) victim;
		if (entity instanceof net.minecraft.world.entity.player.Player player) {
			credit.rotp$setLastHurtByPlayerTime(100);
			credit.rotp$setLastHurtByPlayer(player);
		}
		else if (entity instanceof net.minecraft.world.entity.TamableAnimal tamed && tamed.isTame()) {
			credit.rotp$setLastHurtByPlayerTime(100);
			credit.rotp$setLastHurtByPlayer(tamed.getOwner() instanceof net.minecraft.world.entity.player.Player owner ? owner : null);
		}
	}

	/** Whether a fate's dodge made this subject evade a hit in this tick. */
	public static boolean evadedThisTick(LivingEntity victim) {
		FateRuntime runtime = guardedFor(victim);
		return runtime != null && runtime.evadedNow.contains(victim);
	}

	/** Whether the blow being taken now carries this subject's fated death (no totem undoes it). */
	public static boolean carriesDeath(LivingEntity victim) {
		FateRuntime runtime = guardedFor(victim);
		return runtime != null && runtime.carried.carriesDeath(victim);
	}

	/** The totem check of the blow that carried this subject's fated death: true once, then the flag is gone. */
	public static boolean takeDeath(LivingEntity victim) {
		FateRuntime runtime = guardedFor(victim);
		return runtime != null && runtime.carried.takeDeath(victim);
	}

	/** The hurt cooldown a blow a carry set leaves (capped, or a carried death); null when no carry set it. */
	@Nullable
	public static Float takeFatedHurt(LivingEntity victim) {
		FateRuntime runtime = guardedFor(victim);
		return runtime != null ? runtime.carried.takeSetHurt(victim) : null;
	}

	/** How many barriers this server has passed: a prediction begun before one decides nothing after it (R3-09). */
	public int barrierEpoch() {
		return barrierEpoch;
	}

	public void resultHeld(LivingEntity victim) {
		carried.held(victim);
	}

	/** Whether a time stop holds this subject now: his windows wait for him. */
	boolean heldByTimeStop(UUID subject) {
		return find(subject) instanceof LivingEntity living && rotp.core.subsystems.timestop.TimeStopState.shouldFreezeOnServer(living);
	}

	/**
	 * A barrier in the world history (Made in Heaven's cut, completion or second reset): a fate that does not reach
	 * across a timeline's end is over, and what of it waited is void.
	 */
	public void barrier(ResourceLocation cause) {
		barrierEpoch++;
		for (LedgerSessionImpl session : List.copyOf(sessions)) {
			if (session.running() && session.voidsAtBarrier()) {
				session.end(cause);
			}
		}
	}

	long gameTime() {
		return server.overworld().getGameTime();
	}

	int ticks() {
		return ticks;
	}

	/** From the tracker's hook. */
	public void clipPacket(Entity entity, net.minecraft.network.protocol.Packet<?> packet) {
		ring.packet(entity, packet);
	}

	public long bytes() {
		long bytes = ring.bytes();
		for (LedgerRecordingImpl open : recordings) {
			bytes += open.bytes();
		}
		return bytes;
	}

	// ---- what the hooks pass on

	/** A node for every recording that follows the subject. */
	void record(LivingEntity subject, FateNode node, boolean wantsClip) {
		FateNode taken = AttackInstances.inHit(node);
		for (LedgerRecordingImpl open : recordings) {
			if (open.takes() && open.follows(subject)) {
				open.add(taken, wantsClip ? subject : null);
			}
		}
	}

	/** A player's use of a block, for every recording that follows him and reaches that place. */
	void recordAt(ServerPlayer player, FateNode node, ResourceKey<Level> dimension, BlockPos pos) {
		for (LedgerRecordingImpl open : recordings) {
			if (open.takes() && open.follows(player) && open.reaches(dimension, pos)) {
				open.add(node, null);
			}
		}
	}

	@Nullable
	CompoundTag attachmentSnapshot(ServerPlayer player) {
		PlayerLook look = looks.get(player.getUUID());
		return look != null ? look.attachmentSnapshot(player) : null;
	}

	/** A node came due on a player: what it changed is not his own change for the next look. */
	void rebase(ServerPlayer player, @Nullable CompoundTag attachmentsBefore) {
		PlayerLook look = looks.get(player.getUUID());
		if (look != null) {
			look.rebase(player, attachmentsBefore);
		}
	}

	/** A typed node of an add-on, for a subject that may not be at hand. */
	public boolean recordTyped(FateNode typed) {
		FateNode node = AttackInstances.inHit(typed);
		boolean taken = false;
		Entity subject = find(node.subject());
		LivingEntity living = subject instanceof LivingEntity found ? found : null;
		if ((living == null || living instanceof ServerPlayer) && excludesPlayerModData(node)) {
			return false;
		}
		for (LedgerRecordingImpl open : recordings) {
			if (open.takes() && (living == null || open.follows(living))) {
				// a death or a large injury written by an add-on gets its clip like one the hooks saw
				open.add(node, living);
				taken = true;
			}
		}
		return taken;
	}

	/** A subject died, and not by a node: his fate in every running session is over. */
	void diedForReal(LivingEntity subject) {
		for (LedgerSessionImpl session : sessions) {
			session.diedForReal(subject.getUUID());
		}
	}

	/** A node came due and happened: it is part of what this loop records, as itself. One that did not happen is not. */
	void reapplied(@Nullable LivingEntity subject, FateNode node) {
		if ((subject == null || subject instanceof ServerPlayer) && excludesPlayerModData(node)) {
			return;
		}
		for (LedgerRecordingImpl open : recordings) {
			if (open.takes() && (subject == null || open.follows(subject))) {
				open.reapplied(node, subject);
			}
		}
	}

	/** How a subject who is in memory stands and moved up to now, for a result that is settled and not dealt. */
	@Nullable
	public FateClip snapshot(UUID subject) {
		return find(subject) instanceof LivingEntity living ? ring.snapshot(living) : null;
	}

	/** A whole-world session's rewind landed: the recordings on it start again from here. */
	public void landed(HistorySession session) {
		// the rewind gave every player the items, wear and levels of the landing: that is no change of his
		looks.clear();
		for (LedgerRecordingImpl open : recordings) {
			if (open.reach() == session) {
				open.restart();
			}
		}
	}

	/** See {@link rotp.core.api.fate.FateLedger#takeBack}. */
	public int takeBack(long since, Predicate<FateNode> undone) {
		return recordings.stream().mapToInt(open -> open.takeBack(since, undone)).sum();
	}

	/** A whole-world session ended: a recording that kept to its reach has none any more. */
	public void sessionClosed(HistorySession session) {
		for (LedgerRecordingImpl open : List.copyOf(recordings)) {
			if (open.reach() == session) {
				open.close();
			}
		}
	}

	/** The player or the creature, wherever it is in memory. */
	@Nullable
	Entity find(UUID uuid) {
		return findIn(server, uuid);
	}

	@Nullable
	static Entity findIn(@Nullable MinecraftServer server, UUID uuid) {
		if (server == null) {
			return null;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(uuid);
		if (player != null) {
			return player;
		}
		for (ServerLevel level : server.getAllLevels()) {
			Entity entity = level.getEntity(uuid);
			if (entity != null) {
				return entity;
			}
		}
		return null;
	}

	static boolean isRealPlayer(Entity entity) {
		return entity instanceof ServerPlayer && !(entity instanceof FakePlayer);
	}

	// ---- the tick's end

	public void tickEnd() {
		ticks++;
		if (recording) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (isRealPlayer(player)) {
					try {
						looks.computeIfAbsent(player.getUUID(), uuid -> new PlayerLook()).look(this, player, ticks);
					}
					catch (RuntimeException exception) {
						LOGGER.error("Fate ledger: the look at {} failed", player.getGameProfile().getName(), exception);
					}
				}
			}
			if (ticks % 200 == 0) {
				looks.keySet().removeIf(uuid -> server.getPlayerList().getPlayer(uuid) == null);
			}
			ring.tick();
			keepToCap();
		}
		if (!sessions.isEmpty()) {
			long now = gameTime();
			for (LedgerSessionImpl session : List.copyOf(sessions)) {
				session.tick(now);
			}
		}
		// a shot a dodge took stays harmless to its subject after the ledger has come due: the guards outlive it
		if (guarding) {
			long now = gameTime();
			evasions.tick(now);
			carried.tick(now);
			guarding = evasions.any() || carried.any();
		}
		// whatever was left open or noted in the tick ends with it, with or without a fate still awaiting
		AttackInstances.endTick();
		if (!evadedNow.isEmpty()) {
			evadedNow.clear();
		}
		if (!sessions.isEmpty() && sessions.removeIf(session -> !session.running())) {
			refreshFlags();
		}
	}

	// detail goes first, then the recording stops; the rewind is not this cap's business
	private void keepToCap() {
		long cap = HistorySettings.fateMaxBytes();
		if (bytes() <= cap) {
			return;
		}
		for (LedgerRecordingImpl open : recordings) {
			if (open.detail() == LedgerRecording.Detail.FULL) {
				open.dropClips();
			}
		}
		refreshFlags();
		if (bytes() <= cap) {
			return;
		}
		for (LedgerRecordingImpl open : recordings) {
			open.stop();
		}
		refreshFlags();
	}

	public void serverStopping() {
		for (LedgerSessionImpl session : List.copyOf(sessions)) {
			session.end(ResourceLocation.fromNamespaceAndPath("jojo_ripples", "server_stopping"));
		}
		for (LedgerRecordingImpl open : List.copyOf(recordings)) {
			open.close();
		}
		sessions.clear();
		evasions.clear();
		carried.clear();
		AttackInstances.clear();
		refreshFlags();
	}
}
