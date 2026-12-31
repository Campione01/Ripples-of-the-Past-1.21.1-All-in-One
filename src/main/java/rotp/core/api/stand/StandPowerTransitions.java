package rotp.core.api.stand;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import org.jetbrains.annotations.ApiStatus;

import rotp.core.core.JojoMod;
import rotp.core.api.power.PowerAbilityScope;
import rotp.core.api.power.PowerEffectImmunity;
import rotp.core.api.power.PowerEffectImmunity.Intent;
import rotp.core.api.power.PowerEffectImmunity.Kind;
import rotp.core.api.power.PowerEffectImmunity.Query;
import rotp.core.api.power.PowerEffectImmunity.Verdict;
import rotp.core.powersystem.PowerClass;
import rotp.core.powersystem.standpower.entity.StandEntity;
import rotp.core.powersystem.standpower.StandInstance;
import rotp.core.powersystem.standpower.StandPower;
import rotp.core.powersystem.standpower.slots.StandSlotScope;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Server-authoritative Stand ownership changes for addons.
 * <p>
 * Item consumption, inventory delivery, drops, projectiles, and animation
 * staging remain the caller's responsibility.
 */
public final class StandPowerTransitions {
	private static final TransitionContext LEGACY_CONTEXT =
			new TransitionContext(
					JojoMod.resLoc("legacy_stand_transition_api"),
					null);
	// the core Stand Disc's context source (ModItems.STAND_DISC id)
	private static final ResourceLocation STAND_DISC_SOURCE = JojoMod.resLoc("stand_disc");
	/**
	 * The source a {@link MutationVeto} is asked with before a creature that turned into another one ({@link
	 * rotp.core.api.creature.CreatureTurnedEvent}) goes on with its Stand: as an insertion for the new body. A veto leaves
	 * that body without it, and the Stand goes with the old one.
	 */
	public static final ResourceLocation TURNING_SOURCE = JojoMod.resLoc("creature_turning");
	private static final Map<ResourceLocation, TransitionVeto> VETOES =
			new LinkedHashMap<>();
	private static final Map<ResourceLocation, MutationVeto>
			MUTATION_VETOES = new LinkedHashMap<>();

	private StandPowerTransitions() {}

	public static Result insert(StandPower power, StandInstance replacement) {
		Objects.requireNonNull(power, "power");
		return insert(
				new StandPowerAccess(power),
				replacement,
				LEGACY_CONTEXT);
	}

	public static Result extract(StandPower power, ResourceLocation expectedCurrent) {
		Objects.requireNonNull(power, "power");
		return extract(new StandPowerAccess(power), expectedCurrent);
	}

	/**
	 * Legacy replace: also resets the Resolve value (levels kept), the leap cooldown and the stamina, as 1.16
	 * clear() + give did. Use the context overload to keep them.
	 */
	public static Result replace(StandPower power, ResourceLocation expectedCurrent, StandInstance replacement) {
		Objects.requireNonNull(power, "power");
		return replace(
				new StandPowerAccess(power),
				expectedCurrent,
				replacement,
				LEGACY_CONTEXT);
	}

	/**
	 * Inserts a Stand through a contextual, server-thread mutation preflight.
	 */
	public static Result insert(
			StandPower power,
			StandInstance replacement,
			TransitionContext context) {
		Objects.requireNonNull(power, "power");
		return insert(
				new StandPowerAccess(power), replacement, context);
	}

	/**
	 * Replaces the expected Stand through a contextual, server-thread mutation
	 * preflight. Keeps the Resolve value, leap cooldown and stamina (an act
	 * change), except for the Stand Disc source, which resets them like the
	 * legacy replace.
	 */
	public static Result replace(
			StandPower power,
			ResourceLocation expectedCurrent,
			StandInstance replacement,
			TransitionContext context) {
		Objects.requireNonNull(power, "power");
		return replace(
				new StandPowerAccess(power),
				expectedCurrent,
				replacement,
				context);
	}

	/**
	 * Removes the current Stand while preserving all persistent progression.
	 */
	public static Result clear(StandPower power, TransitionContext context) {
		Objects.requireNonNull(power, "power");
		return clear(new StandPowerAccess(power), context);
	}

	/**
	 * Removes and returns the exact current Stand while preserving persistent
	 * progression.
	 */
	public static Result extract(
			StandPower power,
			ResourceLocation expectedCurrent,
			TransitionContext context) {
		Objects.requireNonNull(power, "power");
		return extract(new StandPowerAccess(power), expectedCurrent, context);
	}

	/**
	 * Removes the current Stand and all Stand progression/history owned by the
	 * power.
	 */
	public static Result fullReset(
			StandPower power,
			TransitionContext context) {
		Objects.requireNonNull(power, "power");
		return fullReset(new StandPowerAccess(power), context);
	}

	/**
	 * Reserves the current Stand and temporarily installs another without exchanging
	 * the server's original ownership count. A disc used by the caller remains
	 * a disc in its custody. Consume and persist that exact stack in the same
	 * server interaction, and only after an applied result.
	 */
	public static TemporaryLoanResult beginTemporaryLoan(
			StandPower power, StandInstance borrowed, TransitionContext context) {
		Status failure = temporaryLoanContext(power, context);
		if (failure != null) {
			return TemporaryLoanResult.failed(failure);
		}
		if (power.temporaryLoanId() != null) {
			return TemporaryLoanResult.failed(Status.VETOED);
		}
		Optional<StandInstance> current = power.getStandInstance().filter(StandInstance::standExists);
		if (current.isEmpty()) {
			return TemporaryLoanResult.failed(Status.NO_STAND);
		}
		if (borrowed == null || !borrowed.standExists()
				|| current.orElseThrow().getStandId().equals(borrowed.getStandId())) {
			return TemporaryLoanResult.failed(Status.INVALID_REPLACEMENT);
		}
		failure = temporaryLoanVeto(power, context, current, borrowed);
		if (failure != null) {
			return TemporaryLoanResult.failed(failure);
		}
		int originalResolveLevel = power.getResolveLevel();
		boolean originalSkipped = power.wasProgressionSkipped();
		UUID token = UUID.randomUUID();
		power.beginTemporaryLoan(token, borrowed);
		return new TemporaryLoanResult(Status.APPLIED, token, originalResolveLevel, originalSkipped);
	}

	/** Returns the reserved Stand once. Refusal leaves both the loan and the caller's escrow intact. */
	public static Result restoreTemporaryLoan(StandPower power, UUID token, TransitionContext context) {
		Status failure = temporaryLoanContext(power, context);
		if (failure != null) {
			return Result.failed(failure);
		}
		if (token == null || !power.canRestoreTemporaryLoan(token)) {
			return Result.failed(Status.SOURCE_MISMATCH);
		}
		StandInstance original = power.originalStandOfLoan(token);
		if (original == null || !original.standExists()) {
			return Result.failed(Status.INVALID_REPLACEMENT);
		}
		Optional<StandInstance> current = power.getStandInstance().map(StandInstance::copy);
		failure = temporaryLoanVeto(power, context, current, original);
		if (failure != null) {
			return Result.failed(failure);
		}
		power.restoreTemporaryLoan(token);
		return Result.applied(current, Optional.of(original));
	}

	/**
	 * Ends a loan now, for an authority above it such as an operator's command: no token, no veto, whatever happened to
	 * the borrowed Stand. The reserved Stand comes back as on a restore. The disc stays with whoever holds it:
	 * {@link #isTemporaryLoanActive} turning false is that holder's signal to hand it back.
	 */
	public static Result abortTemporaryLoan(StandPower power) {
		Objects.requireNonNull(power, "power");
		StandPowerAccess access = new StandPowerAccess(power);
		if (!access.isServerSide()) {
			return Result.failed(Status.NOT_SERVER_SIDE);
		}
		if (!access.isServerThread()) {
			return Result.failed(Status.NOT_SERVER_THREAD);
		}
		if (!access.hasTemporaryLoan()) {
			return Result.failed(Status.SOURCE_MISMATCH);
		}
		Optional<StandInstance> current = power.getStandInstance().map(StandInstance::copy);
		power.abortTemporaryLoan();
		return Result.applied(current, power.getStandInstance());
	}

	/** False once this token's loan is over, by a restore or by an abort. */
	public static boolean isTemporaryLoanActive(StandPower power, @Nullable UUID token) {
		return token != null && token.equals(Objects.requireNonNull(power, "power").temporaryLoanId());
	}

	@Nullable
	private static Status temporaryLoanContext(StandPower power, @Nullable TransitionContext context) {
		Objects.requireNonNull(power, "power");
		StandPowerAccess access = new StandPowerAccess(power);
		if (!access.isServerSide()) {
			return Status.NOT_SERVER_SIDE;
		}
		if (!access.isServerThread()) {
			return Status.NOT_SERVER_THREAD;
		}
		LivingEntity user = power.getUser();
		return !(user instanceof ServerPlayer) || !user.isAlive() || context == null
				|| context.actor() != null && context.actor() != user ? Status.INVALID_CONTEXT : null;
	}

	@Nullable
	private static Status temporaryLoanVeto(StandPower power, TransitionContext context,
			Optional<StandInstance> current, StandInstance replacement) {
		if (current.isPresent()) {
			Status removal = evaluateVetoes(new TransitionQuery(Operation.EXTRACT,
					context, power.getUser(), current.orElseThrow()));
			if (removal != null) {
				return removal;
			}
		}
		return evaluateMutationVetoes(new MutationQuery(
				current.isPresent() ? MutationOperation.REPLACE : MutationOperation.INSERT,
				context, power.getUser(), current, replacement));
	}

	public record TemporaryLoanResult(Status status, @Nullable UUID token,
			int originalResolveLevel, boolean originalProgressionSkipped) {
		public boolean applied() {
			return status == Status.APPLIED;
		}

		private static TemporaryLoanResult failed(Status status) {
			return new TemporaryLoanResult(status, null, 0, false);
		}
	}

	/**
	 * Registers a deterministic, owner-keyed destructive-transition veto.
	 * Replaying the same owner and stateless callback is a no-op. Callbacks
	 * are preflight-only and must not mutate game state.
	 */
	public static synchronized void registerVeto(
			ResourceLocation owner,
			TransitionVeto veto) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(veto, "veto");
		TransitionVeto existing = VETOES.get(owner);
		if (existing != null) {
			if (sameCallbackShape(existing, veto)) {
				return;
			}
			throw new IllegalStateException(
					"Conflicting Stand power transition veto: " + owner);
		}
		VETOES.put(owner, veto);
	}

	/**
	 * Registers a deterministic, owner-keyed insert/replace veto. Callbacks are
	 * preflight-only and must not mutate game state. Replaying the same owner
	 * and stateless callback is a no-op.
	 */
	public static synchronized void registerMutationVeto(
			ResourceLocation owner,
			MutationVeto veto) {
		Objects.requireNonNull(owner, "owner");
		Objects.requireNonNull(veto, "veto");
		MutationVeto existing = MUTATION_VETOES.get(owner);
		if (existing != null) {
			if (sameCallbackShape(existing, veto)) {
				return;
			}
			throw new IllegalStateException(
					"Conflicting Stand power mutation veto: " + owner);
		}
		MUTATION_VETOES.put(owner, veto);
	}

	static Result insert(PowerAccess power, StandInstance replacement) {
		return insert(power, replacement, LEGACY_CONTEXT);
	}

	static Result insert(
			PowerAccess power,
			StandInstance replacement,
			@Nullable TransitionContext context) {
		Objects.requireNonNull(power, "power");
		if (!power.isServerSide()) {
			return Result.failed(Status.NOT_SERVER_SIDE);
		}
		if (!power.isServerThread()) {
			return Result.failed(Status.NOT_SERVER_THREAD);
		}
		if (context == null || !power.isContextValid(context)) {
			return Result.failed(Status.INVALID_CONTEXT);
		}
		if (refusesPowerEffect(power.getUser(), context, Intent.BENEFICIAL)) {
			return Result.failed(Status.VETOED);
		}
		if (power.hasTemporaryLoan()) {
			return Result.failed(Status.VETOED);
		}
		if (replacement == null || !replacement.standExists()) {
			return Result.failed(Status.INVALID_REPLACEMENT);
		}
		if (power.getStandInstance().isPresent()) {
			return Result.failed(Status.STAND_ALREADY_PRESENT);
		}
		if (power.holdsIdentityInAnotherSlot(replacement)) {
			return Result.failed(Status.INVALID_REPLACEMENT);
		}

		StandInstance committed = replacement.copy();
		Status vetoStatus = evaluateMutationVetoes(
				new MutationQuery(
						MutationOperation.INSERT,
						context,
						power.getUser(),
						Optional.empty(),
						committed,
						power.slot()));
		if (vetoStatus != null) {
			return Result.failed(vetoStatus);
		}
		power.setStandInstance(Optional.of(committed));
		return Result.applied(Optional.empty(), Optional.of(committed));
	}

	static Result extract(PowerAccess power, ResourceLocation expectedCurrent) {
		Objects.requireNonNull(power, "power");
		if (!power.isServerSide()) {
			return Result.failed(Status.NOT_SERVER_SIDE);
		}
		if (!power.isServerThread()) {
			return Result.failed(Status.NOT_SERVER_THREAD);
		}
		if (!power.isContextValid(LEGACY_CONTEXT)) {
			return Result.failed(Status.INVALID_CONTEXT);
		}
		if (power.hasTemporaryLoan()) {
			return Result.failed(Status.VETOED);
		}
		Objects.requireNonNull(expectedCurrent, "expectedCurrent");

		Optional<StandInstance> current = power.getStandInstance();
		if (current.isEmpty()) {
			return Result.failed(Status.NO_STAND);
		}
		StandInstance previous = current.get();
		if (!previous.getStandId().equals(expectedCurrent)) {
			return Result.failed(Status.SOURCE_MISMATCH);
		}

		StandInstance previousSnapshot = previous.copy();
		Status vetoStatus = evaluateVetoes(
				new TransitionQuery(
						Operation.EXTRACT,
						LEGACY_CONTEXT,
						power.getUser(),
						previousSnapshot,
						power.slot()));
		if (vetoStatus != null) {
			return Result.failed(vetoStatus);
		}
		power.setStandInstance(Optional.empty());
		// 1.16 putOutStand/clear: the Resolve value went with the Stand (ResolveCounter.onClearStandType)
		power.resetResolveValue();
		return Result.applied(Optional.of(previousSnapshot), Optional.empty());
	}

	static Result replace(PowerAccess power, ResourceLocation expectedCurrent, StandInstance replacement) {
		return replace(
				power,
				expectedCurrent,
				replacement,
				LEGACY_CONTEXT);
	}

	static Result replace(
			PowerAccess power,
			ResourceLocation expectedCurrent,
			StandInstance replacement,
			@Nullable TransitionContext context) {
		Objects.requireNonNull(power, "power");
		if (!power.isServerSide()) {
			return Result.failed(Status.NOT_SERVER_SIDE);
		}
		if (!power.isServerThread()) {
			return Result.failed(Status.NOT_SERVER_THREAD);
		}
		if (context == null || !power.isContextValid(context)) {
			return Result.failed(Status.INVALID_CONTEXT);
		}
		if (refusesPowerEffect(power.getUser(), context, Intent.HARMFUL)
				|| SaintCorpseHolders.keepsStandFrom(power.getUser(), context.actor())) {
			return Result.failed(Status.VETOED);
		}
		if (power.hasTemporaryLoan()) {
			return Result.failed(Status.VETOED);
		}
		Objects.requireNonNull(expectedCurrent, "expectedCurrent");
		if (replacement == null || !replacement.standExists()) {
			return Result.failed(Status.INVALID_REPLACEMENT);
		}

		Optional<StandInstance> current = power.getStandInstance();
		if (current.isEmpty()) {
			return Result.failed(Status.NO_STAND);
		}
		StandInstance previous = current.get();
		if (!previous.getStandId().equals(expectedCurrent)) {
			return Result.failed(Status.SOURCE_MISMATCH);
		}
		if (power.holdsIdentityInAnotherSlot(replacement)) {
			return Result.failed(Status.INVALID_REPLACEMENT);
		}

		StandInstance previousSnapshot = previous.copy();
		StandInstance committed = replacement.copy();
		Status vetoStatus = evaluateMutationVetoes(
				new MutationQuery(
						MutationOperation.REPLACE,
						context,
						power.getUser(),
						Optional.of(previousSnapshot),
						committed,
						power.slot()));
		if (vetoStatus != null) {
			return Result.failed(vetoStatus);
		}
		// 1.16 StandDiscItem.use ran putOutStand()/clear() then give, so a disc swap resets like the legacy
		// replace (the vetoes above still saw the disc source)
		if (STAND_DISC_SOURCE.equals(context.source())) {
			context = LEGACY_CONTEXT;
		}
		power.setStandInstance(Optional.of(committed));
		// 1.16 evolutions ran clear() then give: the old Stand's Resolve value went with it. Other context
		// callers (Tusk's act change) keep it.
		if (context == LEGACY_CONTEXT) {
			power.resetResolveValue();
			// 1.16 give -> onNewPowerGiven zeroed the leap cooldown; an act change keeps it
			power.resetLeapCooldown();
		}
		return Result.applied(Optional.of(previousSnapshot), Optional.of(committed));
	}

	static Result clear(PowerAccess power, TransitionContext context) {
		return destructiveTransition(
				power, null, context, Operation.CLEAR);
	}

	static Result extract(
			PowerAccess power,
			ResourceLocation expectedCurrent,
			TransitionContext context) {
		return destructiveTransition(
				power, expectedCurrent, context, Operation.EXTRACT);
	}

	static Result fullReset(PowerAccess power, TransitionContext context) {
		return destructiveTransition(
				power, null, context, Operation.FULL_RESET);
	}

	private static Result destructiveTransition(
			PowerAccess power,
			@Nullable ResourceLocation expectedCurrent,
			@Nullable TransitionContext context,
			Operation operation) {
		Objects.requireNonNull(power, "power");
		Objects.requireNonNull(operation, "operation");
		if (!power.isServerSide()) {
			return Result.failed(Status.NOT_SERVER_SIDE);
		}
		if (!power.isServerThread()) {
			return Result.failed(Status.NOT_SERVER_THREAD);
		}
		if (context == null || !power.isContextValid(context)) {
			return Result.failed(Status.INVALID_CONTEXT);
		}
		if (refusesPowerEffect(power.getUser(), context, Intent.HARMFUL)
				|| SaintCorpseHolders.keepsStandFrom(power.getUser(), context.actor())) {
			return Result.failed(Status.VETOED);
		}
		if (power.hasTemporaryLoan()) {
			return Result.failed(Status.VETOED);
		}
		if (operation == Operation.EXTRACT && expectedCurrent == null) {
			return Result.failed(Status.INVALID_SOURCE);
		}
		// an extra slot shares its host's progression: a full reset would clear every slot's
		if (operation == Operation.FULL_RESET && power.slot() > 0) {
			return Result.failed(Status.VETOED);
		}

		Optional<StandInstance> current = power.getStandInstance();
		if (current.isEmpty()) {
			return Result.failed(Status.NO_STAND);
		}
		StandInstance previousSnapshot = current.get().copy();
		if (expectedCurrent != null
				&& !previousSnapshot.getStandId().equals(expectedCurrent)) {
			return Result.failed(Status.SOURCE_MISMATCH);
		}

		TransitionQuery query = new TransitionQuery(
				operation,
				context,
				power.getUser(),
				previousSnapshot,
				power.slot());
		Status vetoStatus = evaluateVetoes(query);
		if (vetoStatus != null) {
			return Result.failed(vetoStatus);
		}

		power.applyDestructiveTransition(operation == Operation.FULL_RESET);
		return Result.applied(
				Optional.of(previousSnapshot), Optional.empty());
	}

	@Nullable
	private static boolean refusesPowerEffect(@Nullable LivingEntity target, TransitionContext context, Intent intent) {
		if (target == null || !PowerEffectImmunity.isProtected(target) || context.actor() == null) {
			return false;
		}
		Entity actor = context.actor();
		LivingEntity source = StandNullificationEvent.standUserOf(actor);
		var scope = PowerAbilityScope.current();
		PowerClass<?> powerClass = scope != null && scope.user() == source ? scope.powerClass()
				: actor instanceof StandEntity ? PowerClass.STAND : null;
		return PowerEffectImmunity.resolve(new Query(target, source, powerClass, context.source(),
				Kind.POWER, intent, false, actor)) != Verdict.PASS;
	}

	/**
	 * Who takes or replaces a Stand, for a veto that asks whose hand it is ({@link SaintCorpseHolders#keepsStandFrom}). The
	 * actor the change names; for one made without a context, which names neither an actor nor a source, the user of the
	 * ability that is running.
	 *
	 * <p>A change with a source of its own and no actor has nobody behind it, also while an ability runs: a user who dies of
	 * one can lose their Stand to a rule of the world in the middle of it.</p>
	 *
	 * @return null when nobody does it. Server thread
	 */
	@Nullable
	public static Entity takerOf(TransitionContext context) {
		if (context.actor() != null || context != LEGACY_CONTEXT) {
			return context.actor();
		}
		PowerAbilityScope.Scope running = PowerAbilityScope.current();
		return running != null ? running.user() : null;
	}

	private static Status evaluateVetoes(TransitionQuery query) {
		List<Map.Entry<ResourceLocation, TransitionVeto>> snapshot;
		synchronized (StandPowerTransitions.class) {
			snapshot = new ArrayList<>(VETOES.entrySet());
		}
		for (Map.Entry<ResourceLocation, TransitionVeto> entry : snapshot) {
			try {
				if (entry.getValue().vetoes(query)) {
					return Status.VETOED;
				}
			}
			catch (RuntimeException exception) {
				JojoMod.getLogger().error(
						"Stand power transition veto {} failed.",
						entry.getKey(),
						exception);
				return Status.PREFLIGHT_FAILED;
			}
		}
		return null;
	}

	/** Whether the body a creature turned into may not have its Stand. A veto that fails does not cost it the Stand. */
	@ApiStatus.Internal
	public static boolean isTurningRefused(StandPower body, StandInstance stand) {
		return evaluateMutationVetoes(new MutationQuery(MutationOperation.INSERT,
				new TransitionContext(TURNING_SOURCE, null), body.getUser(), Optional.empty(), stand)) == Status.VETOED;
	}

	@Nullable
	private static Status evaluateMutationVetoes(
			MutationQuery query) {
		List<Map.Entry<ResourceLocation, MutationVeto>> snapshot;
		synchronized (StandPowerTransitions.class) {
			snapshot =
					new ArrayList<>(MUTATION_VETOES.entrySet());
		}
		for (Map.Entry<ResourceLocation, MutationVeto> entry
				: snapshot) {
			try {
				if (entry.getValue().vetoes(query)) {
					return Status.VETOED;
				}
			}
			catch (RuntimeException exception) {
				JojoMod.getLogger().error(
						"Stand power mutation veto {} failed.",
						entry.getKey(),
						exception);
				return Status.PREFLIGHT_FAILED;
			}
		}
		return null;
	}

	private static boolean sameCallbackShape(
			Object registered, Object candidate) {
		if (registered == candidate) {
			return true;
		}
		Class<?> callbackClass = registered.getClass();
		if (callbackClass != candidate.getClass()
				|| (!callbackClass.isHidden()
						&& !callbackClass.isSynthetic())) {
			return false;
		}
		for (Class<?> type = callbackClass;
				type != null;
				type = type.getSuperclass()) {
			for (Field field : type.getDeclaredFields()) {
				if (!Modifier.isStatic(field.getModifiers())) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * @param source what changes the Stand
	 * @param actor  who does it, null when nobody does (a command, a world rule). Somebody other than the Stand's user, or
	 *               the owner of the creature that has it, cannot take or replace the Stand of a user with the whole Saint's
	 *               Corpse ({@link SaintCorpseHolders}): the result is {@link Status#VETOED}. A caller that takes a Stand for
	 *               somebody without naming them here has to ask there itself.
	 */
	public record TransitionContext(
			ResourceLocation source,
			@Nullable Entity actor) {

		public TransitionContext {
			Objects.requireNonNull(source, "source");
		}
	}

	/** @param slot the target's Stand slot (StandSlots): 0 for its ordinary Stand power */
	public record TransitionQuery(
			Operation operation,
			TransitionContext context,
			@Nullable LivingEntity target,
			StandInstance current,
			int slot) {

		public TransitionQuery {
			Objects.requireNonNull(operation, "operation");
			Objects.requireNonNull(context, "context");
			current = Objects.requireNonNull(current, "current").copy();
		}

		public TransitionQuery(Operation operation, TransitionContext context, @Nullable LivingEntity target,
				StandInstance current) {
			this(operation, context, target, current, 0);
		}

		@Override
		public StandInstance current() {
			return current.copy();
		}
	}

	@FunctionalInterface
	public interface TransitionVeto {
		boolean vetoes(TransitionQuery query);
	}

	/** @param slot the target's Stand slot (StandSlots): 0 for its ordinary Stand power */
	public record MutationQuery(
			MutationOperation operation,
			TransitionContext context,
			@Nullable LivingEntity target,
			Optional<StandInstance> current,
			StandInstance replacement,
			int slot) {

		public MutationQuery {
			Objects.requireNonNull(operation, "operation");
			Objects.requireNonNull(context, "context");
			current = copy(current, "current");
			replacement = Objects.requireNonNull(
					replacement, "replacement").copy();
		}

		public MutationQuery(MutationOperation operation, TransitionContext context, @Nullable LivingEntity target,
				Optional<StandInstance> current, StandInstance replacement) {
			this(operation, context, target, current, replacement, 0);
		}

		@Override
		public Optional<StandInstance> current() {
			return copy(current, "current");
		}

		@Override
		public StandInstance replacement() {
			return replacement.copy();
		}

		private static Optional<StandInstance> copy(
				Optional<StandInstance> stand,
				String name) {
			return Objects.requireNonNull(stand, name)
					.map(StandInstance::copy);
		}
	}

	@FunctionalInterface
	public interface MutationVeto {
		boolean vetoes(MutationQuery query);
	}

	public enum Operation {
		CLEAR,
		EXTRACT,
		FULL_RESET
	}

	public enum MutationOperation {
		INSERT,
		REPLACE
	}

	public record Result(
			Status status,
			Optional<StandInstance> previous,
			Optional<StandInstance> current) {

		public Result {
			Objects.requireNonNull(status, "status");
			previous = copy(previous, "previous");
			current = copy(current, "current");
		}

		private static Result applied(Optional<StandInstance> previous, Optional<StandInstance> current) {
			return new Result(Status.APPLIED, previous, current);
		}

		private static Result failed(Status status) {
			return new Result(status, Optional.empty(), Optional.empty());
		}

		private static Optional<StandInstance> copy(Optional<StandInstance> stand, String name) {
			return Objects.requireNonNull(stand, name).map(StandInstance::copy);
		}

		public boolean applied() {
			return status == Status.APPLIED;
		}

		@Override
		public Optional<StandInstance> previous() {
			return copy(previous, "previous");
		}

		@Override
		public Optional<StandInstance> current() {
			return copy(current, "current");
		}
	}

	public enum Status {
		APPLIED,
		NOT_SERVER_SIDE,
		INVALID_REPLACEMENT,
		NO_STAND,
		STAND_ALREADY_PRESENT,
		SOURCE_MISMATCH,
		NOT_SERVER_THREAD,
		INVALID_CONTEXT,
		INVALID_SOURCE,
		VETOED,
		PREFLIGHT_FAILED
	}

	interface PowerAccess {
		boolean isServerSide();
		default boolean isServerThread() {
			return true;
		}
		default boolean isContextValid(TransitionContext context) {
			return true;
		}
		default boolean hasTemporaryLoan() {
			return false;
		}
		@Nullable
		default LivingEntity getUser() {
			return null;
		}
		Optional<StandInstance> getStandInstance();
		void setStandInstance(Optional<StandInstance> standInstance);
		default void resetResolveValue() {}
		default void resetLeapCooldown() {}
		default void applyDestructiveTransition(boolean fullReset) {
			setStandInstance(Optional.empty());
		}
		/** The Stand slot of the power (StandSlots), 0 for an ordinary one. */
		default int slot() {
			return 0;
		}
		/** Whether another Stand slot of the same host holds a Stand of this one's identity. */
		default boolean holdsIdentityInAnotherSlot(StandInstance stand) {
			return false;
		}
	}

	private record StandPowerAccess(StandPower power) implements PowerAccess {
		@Override
		public boolean isServerSide() {
			var user = power.getUser();
			return user != null && !user.level().isClientSide();
		}

		@Override
		public boolean isServerThread() {
			LivingEntity user = power.getUser();
			return user != null
					&& user.level() instanceof ServerLevel level
					&& level.getServer().isSameThread();
		}

		@Override
		public boolean isContextValid(TransitionContext context) {
			Entity actor = context.actor();
			return actor == null || actor.level() == power.getUser().level();
		}

		@Override
		public LivingEntity getUser() {
			return power.getUser();
		}

		@Override
		public boolean hasTemporaryLoan() {
			return power.temporaryLoanId() != null;
		}

		@Override
		public Optional<StandInstance> getStandInstance() {
			return power.getStandInstance();
		}

		@Override
		public void setStandInstance(Optional<StandInstance> standInstance) {
			inSlot(() -> power.setStandInstance(standInstance));
		}

		@Override
		public void resetResolveValue() {
			power.resolveCounter.resetResolveValue(power);
		}

		@Override
		public void resetLeapCooldown() {
			power.resetLeapCooldownForNewStand();
		}

		@Override
		public void applyDestructiveTransition(boolean fullReset) {
			inSlot(() -> power.applyDestructiveTransition(fullReset));
		}

		@Override
		public int slot() {
			return power.getSlot();
		}

		@Override
		public boolean holdsIdentityInAnotherSlot(StandInstance stand) {
			LivingEntity host = power.getUser();
			if (host == null || StandSlots.extraSlots(host) == 0) {
				return false;
			}
			for (StandPower other : StandSlots.powers(host)) {
				if (other != power && other.getStandInstance()
						.filter(held -> StandUniquenessApi.isSameStand(held.getStandId(), stand.getStandId())).isPresent()) {
					return true;
				}
			}
			return false;
		}

		// a slot's change runs as its code: what the change sets off asks for the host's Stand and gets this slot's
		private void inSlot(Runnable change) {
			if (power.getSlot() > 0) {
				StandSlotScope.run(power.getUser(), power, change);
			}
			else {
				change.run();
			}
		}
	}

	static synchronized List<ResourceLocation> registeredVetoOwners() {
		return List.copyOf(VETOES.keySet());
	}

	static synchronized List<ResourceLocation>
			registeredMutationVetoOwners() {
		return List.copyOf(MUTATION_VETOES.keySet());
	}

	static synchronized void resetVetoesForTests() {
		VETOES.clear();
		MUTATION_VETOES.clear();
	}
}
