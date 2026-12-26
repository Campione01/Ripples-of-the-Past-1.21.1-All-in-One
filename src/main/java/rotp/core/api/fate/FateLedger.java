package rotp.core.api.fate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import rotp.core.subsystems.fate.FateRuntime;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

/**
 * The core's fate ledger: the fate that a rewind leaves behind. From a landing on, a recording keeps what befell
 * creatures and players as change nodes, each at its offset and with its cause. After a rewind to that landing the
 * ledger is applied: each node comes due at its offset and its result is brought about again, wherever its subject is
 * and whatever he does meanwhile. Nothing else recurs: no tracks, and nothing of the environment but a player's use of
 * a block ({@link FateKinds#BLOCK_USE}: an anvil's wear, items moved with a container, a cake's bites, a composter's
 * level, a respawn anchor's charges), which comes with his side of it.
 *
 * <p>It is not the foreseen fate of Epitaph or Made in Heaven: those walk bodies along tracks, this one only settles
 * results.</p>
 *
 * <ul>
 * <li>Qualitative nodes force their result: a death, an effect gained or lost, a Stand change, equipment put on, taken
 * off or broken, a creature's conversion, an add-on's own state ({@link #registerNodeKind}).</li>
 * <li>Quantitative nodes move an amount toward the recorded one, in the recorded direction only: an injury lowers
 * health to the recorded value and never raises it, help raises it and never lowers it, items, wear and levels are
 * taken only as far as the subject has them, and another mod's data gets only the keys the record changed.</li>
 * <li>A node of a subject who is exempt, who died for real since the landing or who does not exist in this loop is
 * void. A node of a subject frozen in a time stop comes due at his release; one of an offline player at his login,
 * while the span lasts.</li>
 * <li>A node counts as brought about only if its result holds afterwards. A death that an answer avoided
 * ({@link rotp.core.subsystems.fate.FateDamageSource#avoid()}), an effect that a rule of another mod turned down (the
 * subject does not carry it at the recorded strength or more) and a removal that a listener cancelled did not happen: no
 * cause is shown for them, the open recordings do not take them, and the session counts them as void. An effect he
 * carries already at that strength or more, or one to be lost that he does not carry, did.</li>
 * <li>The death, the injuries and the effects that one attack declared with {@link #attackInstance()} recorded are one hit
 * ({@link FateKinds#HIT}), and its death decides it: when an answer avoids the death, the hit did not land, and its injuries
 * and effects are void with it. An injury or an effect that is no part of such a hit (it came alone, at another tick, of
 * another attack, or of none that was declared) is brought about whatever becomes of a death; an injury sets the health
 * directly, and no damage event carries it for an answer to meet.</li>
 * <li>A node never deals damage anybody could answer with a rewind: a fated death is dealt by {@link #FATE_DAMAGE},
 * and an injury sets the health directly.</li>
 * <li>The players who remember ({@link ApplyRequest#rememberedBy}) are shown a gold phantom of each fated death and
 * large injury near them before it comes due, through {@code rotp.core.api.phantom.PhantomMoments}.</li>
 * </ul>
 *
 * <p>A ledger lives in memory and in this server process only. With none recorded and none applied every hook costs
 * the read of one flag. Every method must be called on the server thread. Advertised as
 * {@link rotp.core.api.RotpAddonApi#FEATURE_FATE_LEDGER_V1}.</p>
 */
public final class FateLedger {
	/**
	 * The damage type of a fated death. An ability that answers deaths or hits must let it pass: see {@link #isFate}. The one
	 * answer it may give is an avoidance: a holder who is out of the world for the moment (a Time Erase) cancels the hit and
	 * calls {@link rotp.core.subsystems.fate.FateDamageSource#avoid()} on its source, and is then not killed anyway; that
	 * death did not happen, so it is neither shown nor recorded into the open recordings.
	 */
	public static final ResourceKey<DamageType> FATE_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE,
			ResourceLocation.fromNamespaceAndPath("jojo_ripples", "fate"));
	/** Entity types that are never a ledger's subject (an add-on's guardian that only stands for a Stand). */
	public static final TagKey<EntityType<?>> EXEMPT = TagKey.create(Registries.ENTITY_TYPE,
			ResourceLocation.fromNamespaceAndPath("jojo_ripples", "fate_exempt"));

	private FateLedger() {}

	/**
	 * Starts a recording at a landing, which is now: right after the commit of the rewind that landed, in its safe
	 * point. Empty if the server is not running or this is not its thread.
	 */
	public static Optional<LedgerRecording> record(MinecraftServer server, LedgerRequest request) {
		Objects.requireNonNull(request, "request");
		FateRuntime runtime = FateRuntime.of(server);
		return runtime != null ? Optional.of(runtime.record(request)) : Optional.empty();
	}

	/**
	 * Brings a ledger about from now on: call it right after the commit of the rewind to the ledger's landing. The
	 * order at a detonation is {@link LedgerRecording#cut()}, the rewind, then this.
	 */
	public static Optional<LedgerSession> apply(MinecraftServer server, Ledger ledger, ApplyRequest request) {
		Objects.requireNonNull(ledger, "ledger");
		Objects.requireNonNull(request, "request");
		FateRuntime runtime = FateRuntime.of(server);
		return runtime != null ? Optional.of(runtime.apply(ledger, request)) : Optional.empty();
	}

	/** The sessions that are coming due. */
	public static List<LedgerSession> sessions(MinecraftServer server) {
		FateRuntime runtime = FateRuntime.of(server);
		return runtime != null ? runtime.sessions() : List.of();
	}

	/**
	 * Records a node of an add-on's own kind in every open recording that follows the subject: a state its ability put
	 * on somebody (Heaven's Door's book, an acceleration's start). The kind needs a handler ({@link #registerNodeKind}).
	 * Also the way to write a node of a core kind the hooks cannot see: a death that was held and never happened.
	 *
	 * @return whether a recording took it
	 */
	public static boolean node(MinecraftServer server, ResourceLocation kind, UUID subject, CompoundTag payload,
			@Nullable FateCause cause) {
		Objects.requireNonNull(subject, "subject");
		FateRuntime runtime = FateRuntime.of(server);
		return runtime != null && runtime.recordTyped(new FateNode(kind, subject, 0, payload, cause, null));
	}

	/**
	 * After a rewind that took back only some of what has happened since its mark (Gold Experience Requiem's Return to
	 * Zero): what it undid is no fate any more and leaves every open recording. A landing's own rewind needs no such call.
	 *
	 * @param since  the game time of that rewind's mark, {@link rotp.core.api.history.HistorySession#markGameTime}
	 * @param undone asked for each node that was recorded later than that
	 * @return how many nodes the recordings let go of, all together
	 */
	public static int takeBack(MinecraftServer server, long since, Predicate<FateNode> undone) {
		Objects.requireNonNull(undone, "undone");
		FateRuntime runtime = FateRuntime.of(server);
		return runtime != null ? runtime.takeBack(since, undone) : 0;
	}

	/** The handler that brings nodes of an add-on's kind about. Register once, at mod setup. */
	public static void registerNodeKind(ResourceLocation kind, NodeHandler handler) {
		FateRuntime.registerNodeKind(Objects.requireNonNull(kind, "kind"), Objects.requireNonNull(handler, "handler"));
	}

	/**
	 * Takes a data attachment out of the generic record: its changes on players are still recorded as
	 * {@link FateKinds#MOD_DATA} nodes, and this handler brings them about in place of the core setting the changed
	 * keys. For data that holds live state.
	 */
	public static void registerAttachmentHandler(ResourceLocation attachment, NodeHandler handler) {
		FateRuntime.registerAttachmentHandler(Objects.requireNonNull(attachment, "attachment"),
				Objects.requireNonNull(handler, "handler"));
	}

	/**
	 * Keeps data attachments out of the ledger altogether: an id, or a prefix ending in "*". The mod family's own
	 * namespaces ("jojo_ripples:*", "rotp_*") are kept out by the core already, unless a handler is registered.
	 */
	public static void denyModData(String pattern) {
		FateRuntime.denyModData(Objects.requireNonNull(pattern, "pattern"));
	}

	/**
	 * The picture of a cause: looked up by a node's {@link FateCause#visualKey()}, which is the visual it names, else
	 * its ability, else its damage type.
	 */
	public static void registerCauseVisual(ResourceLocation cause, CauseVisual visual) {
		FateRuntime.registerCauseVisual(Objects.requireNonNull(cause, "cause"), Objects.requireNonNull(visual, "visual"));
	}

	/** The handler that brings scene nodes of an add-on's kind about. Register once, at mod setup. */
	public static void registerSceneKind(ResourceLocation kind, SceneHandler handler) {
		FateRuntime.registerSceneKind(Objects.requireNonNull(kind, "kind"), Objects.requireNonNull(handler, "handler"));
	}

	/**
	 * A set of nodes an add-on settles itself instead of having them recorded: results that were decided now and not
	 * dealt, to happen at their moment after a rewind. It is the one fate that crosses a plain rewind (Bites the Dust's
	 * blast settled at the press of its second way: its moment comes round again {@code ChainSession.landingAge()}
	 * ticks after the chain's rewind). Hand the ledger to {@link #apply} after that rewind's commit.
	 *
	 * <p>A death among them is no death that has happened: {@link FateKinds#SETTLED} says which creatures live on after it.</p>
	 *
	 * <p>A node that asks for a clip gets its subject's last 20 ticks up to now and none after. The tracker tells the
	 * ledgers only while one records: a recording opened when the ability starts to charge gives those ticks; without
	 * one the clip holds how the subject stands now.</p>
	 */
	public static Ledger settled(MinecraftServer server, ResourceLocation source, List<SettledNode> nodes) {
		Objects.requireNonNull(source, "source");
		FateRuntime runtime = FateRuntime.of(server);
		List<FateNode> settled = new ArrayList<>(nodes.size());
		int length = 0;
		for (SettledNode node : nodes) {
			FateClip clip = node.takeClip() && node.subject() != null && runtime != null ? runtime.snapshot(node.subject()) : null;
			CompoundTag payload = node.payload();
			if (node.kind().equals(FateKinds.DEATH)) {
				payload = payload.copy();
				payload.putBoolean(FateKinds.SETTLED, true);
			}
			settled.add(new FateNode(node.kind(), node.subject(), node.offset(), payload, node.cause(), clip));
			length = Math.max(length, node.offset());
		}
		return Ledger.of(source, settled, length, false);
	}

	/**
	 * Declares one attack: every hurt dealt on this thread until the scope closes is one attack instance to a fate that
	 * awaits one (a dodge evades all of it; a capped injury caps all of it together; a carried death is finalised on its
	 * first part, and its later parts take nothing more). For an attack an add-on deals in several hurts, such as Bites the
	 * Dust's blast.
	 *
	 * <p>It is also one hit to the ledger: what is recorded of the subjects it reaches while it is open, injuries, effects put on
	 * them or taken from them, and deaths (a death written by hand with {@link #node} among them), carries its number
	 * ({@link FateKinds#HIT}). When the ledger comes due and an answer avoids such a death
	 * ({@link rotp.core.subsystems.fate.FateDamageSource#avoid()}), the injuries and effects of its hit are void with it.</p>
	 */
	public static AttackScope attackInstance() {
		AttackScope scope = new AttackScope();
		rotp.core.subsystems.fate.AttackInstances.enter(scope);
		return scope;
	}

	public static final class AttackScope implements AutoCloseable {
		private AttackScope() {}

		@Override
		public void close() {
			rotp.core.subsystems.fate.AttackInstances.exit(this);
		}
	}

	/**
	 * A listener after fate's (LivingDamageEvent.Pre, LOWEST) held the death of the blow being taken instead of letting it
	 * kill (Bites the Dust): a carried result proposed for that blow happened, as that held death.
	 */
	public static void resultHeld(LivingEntity victim) {
		FateRuntime runtime = FateRuntime.guardedFor(victim);
		if (runtime != null) {
			runtime.resultHeld(victim);
		}
	}

	/**
	 * Whether the blow being taken (inside LivingDamageEvent.Pre) carries a fated death: no totem saves him from it, so a
	 * listener that asks whether one would must answer no (Bites the Dust's hold). Never for an Epitaph ledger: it sets no
	 * carried death.
	 */
	public static boolean carriesDeath(LivingEntity victim) {
		return FateRuntime.carriesDeath(victim);
	}

	/**
	 * How many timeline barriers (Made in Heaven's cut, completion, second reset) this server has passed. What was foreseen
	 * before one is of a timeline that is over: a prediction stamps this at its press and decides no fate when it changed.
	 */
	/**
	 * Whether a fate's dodge made this subject evade a hit in this tick: an ability that pushes or answers a blow it dealt
	 * leaves him alone when the blow was evaded (an evaded blow is no hit at all).
	 */
	public static boolean evadedThisTick(LivingEntity victim) {
		return FateRuntime.evadedThisTick(victim);
	}

	public static int barrierEpoch(MinecraftServer server) {
		FateRuntime runtime = FateRuntime.of(server);
		return runtime != null ? runtime.barrierEpoch() : 0;
	}

	/**
	 * Whether damage is fate's own: nothing may answer it with a trigger, a counter or a rewind. A hit that only a listener
	 * cancels still kills; the way out of it is {@link rotp.core.subsystems.fate.FateDamageSource#avoid()} on the source.
	 */
	public static boolean isFate(DamageSource source) {
		return source.is(FATE_DAMAGE);
	}

	/** Whether a node is being brought about right now: what happens meanwhile is fate's doing. */
	public static boolean isApplying() {
		return FateRuntime.applying;
	}
}
